package com.ukkera.pos.rpc

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.LocalMasterKitchenRpcKeysV1
import com.ukkera.pos.database.LocalMasterLanBusinessRpcKeysV1
import com.ukkera.pos.database.LocalMasterReportRpcKeysV1
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.ReadKey
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcTrustPurpose
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalRpcCommonHelpersTest {
    // --- RpcCallbackGate ---

    @Test
    fun callbackGateEnforcesConcurrencyLimitAndReleasesOnExit() = runTest {
        val gate = RpcCallbackGate(maxCallbacks = 2, isRetired = { false })
        val hold1 = CompletableDeferred<Unit>()
        val hold2 = CompletableDeferred<Unit>()
        val entered1 = CompletableDeferred<Unit>()
        val entered2 = CompletableDeferred<Unit>()

        val job1 = async {
            gate.withCallback(refuse = { "refused" }) {
                entered1.complete(Unit)
                hold1.await()
                "ok1"
            }
        }
        val job2 = async {
            gate.withCallback(refuse = { "refused" }) {
                entered2.complete(Unit)
                hold2.await()
                "ok2"
            }
        }
        entered1.await()
        entered2.await()

        val third = gate.withCallback(refuse = { "refused" }) { "ok3" }
        assertEquals("refused", third)

        hold1.complete(Unit)
        assertEquals("ok1", job1.await())

        val fourth = gate.withCallback(refuse = { "refused" }) { "ok4" }
        assertEquals("ok4", fourth)

        hold2.complete(Unit)
        assertEquals("ok2", job2.await())
    }

    @Test
    fun callbackGateAwaitDrainedWaitsForInFlightAndRejectsNewWork() = runTest {
        val gate = RpcCallbackGate(maxCallbacks = 4, isRetired = { false })
        val hold = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()

        val active = async {
            gate.withCallback(refuse = { "refused" }) {
                entered.complete(Unit)
                hold.await()
                "done"
            }
        }
        entered.await()

        gate.markRetired()
        assertEquals("refused", gate.withCallback(refuse = { "refused" }) { "should-not-run" })

        val drainJob = launch { gate.awaitDrained() }
        runCurrent()
        assertFalse(drainJob.isCompleted)

        hold.complete(Unit)
        assertEquals("done", active.await())
        drainJob.join()
        assertTrue(drainJob.isCompleted)
    }

    @Test
    fun callbackGateRunsCleanupOnFailureAndStillDrainsCleanly() = runTest {
        var recordedCleanupError: Throwable? = null
        val gate = RpcCallbackGate(
            maxCallbacks = 1,
            isRetired = { false },
            onCleanupFailure = { recordedCleanupError = it },
        )
        var cleanupRan = false
        val thrown = assertFailsWith<IllegalStateException> {
            gate.withCallback(
                refuse = { "refused" },
                cleanup = {
                    cleanupRan = true
                    throw IllegalStateException("cleanup-boom")
                },
            ) {
                "ok"
            }
        }
        assertTrue(cleanupRan)
        assertEquals("cleanup-boom", thrown.message)
        assertEquals("cleanup-boom", recordedCleanupError?.message)
        // Slot must be released and inFlight decremented despite cleanup failure.
        assertEquals("next", gate.withCallback(refuse = { "refused" }) { "next" })
        gate.awaitDrained()
    }

    // --- LocalRpcTrustRefreshLoop ---

    @Test
    fun trustRefreshLoopReloadsRetriesWithBackoffAndWakesEarlyOnNewInvalidation() = runTest {
        val invalidations = Channel<Unit>(Channel.UNLIMITED)
        var reloadAttempts = 0
        val succeeded = CompletableDeferred<Unit>()
        var fatalError: Throwable? = null

        val loopJob = launch {
            LocalRpcTrustRefreshLoop.run(
                scope = this,
                invalidations = invalidations.receiveAsFlow(),
                diagComponent = "test.rpc.host",
                backoffMillis = { attempt -> attempt * 1_000L },
                reload = {
                    reloadAttempts++
                    if (reloadAttempts < 3) {
                        throw IllegalStateException("transient-$reloadAttempts")
                    }
                    succeeded.complete(Unit)
                },
                onFatalRetire = { fatalError = it },
            )
        }
        runCurrent()

        invalidations.send(Unit)
        runCurrent()
        assertEquals(1, reloadAttempts)

        // Advance past attempt 1 backoff (1_000ms) -> attempt 2 fails and enters 2_000ms backoff.
        advanceTimeBy(1_001L)
        runCurrent()
        assertEquals(2, reloadAttempts)

        // Send a fresh invalidation mid-backoff -> wakes immediately before 2_000ms elapses.
        advanceTimeBy(100L)
        invalidations.send(Unit)
        runCurrent()
        assertEquals(3, reloadAttempts)
        assertTrue(succeeded.isCompleted)
        assertNull(fatalError)

        invalidations.close()
        loopJob.join()
    }

    @Test
    fun trustRefreshLoopRetiresFatallyWhenShouldRetryIsFalseOrCollectorFails() = runTest {
        // Case 1: shouldRetryOnError returns false
        val invalidations1 = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        var fatal1: Throwable? = null
        val job1 = launch {
            LocalRpcTrustRefreshLoop.run(
                scope = this,
                invalidations = invalidations1,
                diagComponent = "test.rpc.host",
                shouldRetryOnError = { false },
                reload = { throw IllegalStateException("non-retryable") },
                onFatalRetire = { fatal1 = it },
            )
        }
        runCurrent()
        invalidations1.tryEmit(Unit)
        advanceUntilIdle()
        job1.join()
        assertEquals("non-retryable", fatal1?.message)

        // Case 2: collector flow throws
        var fatal2: Throwable? = null
        val job2 = launch {
            LocalRpcTrustRefreshLoop.run(
                scope = this,
                invalidations = flow { throw IllegalStateException("collector-boom") },
                diagComponent = "test.rpc.host",
                reload = {},
                onFatalRetire = { fatal2 = it },
            )
        }
        advanceUntilIdle()
        job2.join()
        assertEquals("collector-boom", fatal2?.message)
    }

    @Test
    fun trustRefreshLoopHandlesLivenessTicksForContinueStopAndFailRetire() = runTest {
        val ticks = ArrayDeque(
            listOf(
                LocalRpcTrustRefreshLoop.LivenessOutcome.CONTINUE,
                LocalRpcTrustRefreshLoop.LivenessOutcome.STOP,
            ),
        )
        var fatalOnStop: Throwable? = null
        val stopJob = launch {
            LocalRpcTrustRefreshLoop.run(
                scope = this,
                invalidations = MutableSharedFlow(),
                diagComponent = "test.rpc.host",
                livenessIntervalMs = 500L,
                onLivenessTick = { ticks.removeFirst() },
                reload = {},
                onFatalRetire = { fatalOnStop = it },
            )
        }
        advanceTimeBy(1_200L)
        stopJob.join()
        assertNull(fatalOnStop)

        var fatalOnRetire: Throwable? = null
        val retireJob = launch {
            LocalRpcTrustRefreshLoop.run(
                scope = this,
                invalidations = MutableSharedFlow(),
                diagComponent = "test.rpc.host",
                livenessIntervalMs = 500L,
                onLivenessTick = { LocalRpcTrustRefreshLoop.LivenessOutcome.FAIL_RETIRE },
                reload = {},
                onFatalRetire = { fatalOnRetire = it },
            )
        }
        advanceTimeBy(600L)
        retireJob.join()
        assertNotNull(fatalOnRetire)
    }

    // --- LocalRpcProfileDescriptor ---

    @Test
    fun profileDescriptorCoversAllProfilesAndValidatesRestrictedKeysUniformly() {
        assertEquals(LocalMasterRpcWorkflowProfile.entries.size, LocalRpcProfileDescriptor.all.size)
        val unknownQuery = ReadKey("unknown.invalid.query", 1)
        val unknownCommand = CommandKey("unknown.invalid.command", 1)

        // Restricted profiles reject unknown queries and commands uniformly.
        val restricted = LocalMasterRpcWorkflowProfile.entries.filter {
            it != LocalMasterRpcWorkflowProfile.SUPPLIERS && it != LocalMasterRpcWorkflowProfile.WAREHOUSES
        }
        assertEquals(12, restricted.size)
        for (profile in restricted) {
            val descriptor = LocalRpcProfileDescriptor.forProfile(profile)
            assertFalse(descriptor.acceptsQuery(unknownQuery), "Profile $profile must reject unknown query")
            assertFalse(descriptor.acceptsCommand(unknownCommand), "Profile $profile must reject unknown command")
        }

        // Cross-check valid keys for representative profiles.
        val reports = LocalRpcProfileDescriptor.forProfile(LocalMasterRpcWorkflowProfile.REPORTS)
        val lanBusiness = LocalRpcProfileDescriptor.forProfile(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
        val kitchen = LocalRpcProfileDescriptor.forProfile(LocalMasterRpcWorkflowProfile.KITCHEN)
        val reportQuery = ReadKey("local.branch.report.summary.read", 1)
        assertEquals(LocalMasterReportRpcKeysV1.accepts(reportQuery), reports.acceptsQuery(reportQuery))
        assertEquals(LocalMasterLanBusinessRpcKeysV1.accepts(ReadKey("sales.cash.read", 1)), lanBusiness.acceptsQuery(ReadKey("sales.cash.read", 1)))
        assertEquals(LocalMasterKitchenRpcKeysV1.accepts(unknownQuery), kitchen.acceptsQuery(unknownQuery))
        assertTrue(lanBusiness.supportsBatchChanges)
        assertFalse(reports.supportsBatchChanges)
    }

    // --- LocalRpcPinnedTrustStore ---

    @Test
    fun pinnedTrustStoreEnforcesAppIdPurposeAndImmutability() = runTest {
        val appId = AppId("com.ukkera.pos.test")
        val pin = PeerFingerprint("p2f1-" + "a".repeat(52))
        val otherPin = PeerFingerprint("p2f1-" + "b".repeat(51) + "a")
        val store = LocalRpcPinnedTrustStore(
            expectedAppId = appId,
            allowedPurposes = setOf(RpcTrustPurpose.HostClients),
            fingerprintsProvider = { setOf(pin) },
            label = "Test RPC",
        )

        assertEquals(setOf(pin), store.load(appId, RpcTrustPurpose.HostClients))
        store.replace(appId, RpcTrustPurpose.HostClients, setOf(pin))

        assertFailsWith<IllegalArgumentException> {
            store.load(AppId("com.ukkera.pos.other"), RpcTrustPurpose.HostClients)
        }
        assertFailsWith<IllegalArgumentException> {
            store.load(appId, RpcTrustPurpose.SelectedHosts)
        }
        assertFailsWith<IllegalArgumentException> {
            store.replace(appId, RpcTrustPurpose.HostClients, setOf(otherPin))
        }
    }
}
