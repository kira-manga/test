package com.ukkera.pos.database

import com.ukkera.pos.database.independent.dra09officialrpc.Dra09OfficialRpcFixture
import com.ukkera.pos.database.independent.dra09officialrpc.withDra09Fixture
import com.ukkera.pos.database.independent.dra09officialrpc.writeDurableMarker
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcHostCallState
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Separately versioned reply-retention addendum test authorized by
 * `qa/pos/requirements/OWNER-RPC-RETENTION-ADDENDUM.md` (#88).
 *
 * Preserves the original frozen `Dra09OfficialRpcBridgeSupportingTest` and
 * `Dra09TcpNamespaceSupportingTest` under `independent/dra09officialrpc` strictly untouched, while wiring
 * official P2pKit Host/Client + Noise + `callWithAcceptance` to a real Room v10 `AtomicMasterStore`
 * (`StoreFixture`) to verify:
 * 1. Quiescent Host reply-body retention when Receipt is withheld (past transient send-allowance
 *    release, e.g. the `1,038 B` / `109,550 B` shared diagnostic counter deltas), fail-closed
 *    lookup for absent & revoked actors, zero re-execution on recovery, and genuine cold Room v10
 *    Master reopen preservation.
 * 2. Exact Receipt-triggered release of the cached 4,096-byte reply body isolated strictly AFTER
 *    transient send allowances have already quiesced.
 * 3. Concurrent acknowledged / withheld / failed-acceptance isolation using a quiescence barrier
 *    proving the acknowledged call's 4,096-byte body releases while both unacknowledged 4,096-byte
 *    bodies remain retained and recoverable from durable Room v10 state with zero re-execution.
 */
class Dra09ReplyRetentionAddendumV2SupportingTest {
    private class ControlledAcceptanceFailure : Exception("DR-A09-V2 controlled acceptance failure")

    private val replyBodyBytes: Int = 4_096
    private val recorderEntryAllowanceBytes: Long = 4_096L
    private val bodyAccountingToleranceBytes: Long = 1_024L

    /**
     * Issues one tiny acknowledged fail-closed `lookup` on an unknown operation so that P2pKit's
     * persistent session/transport leases (~230 KiB) are fully initialized and quiescent before
     * sampling the connected-Host [retainedPayloadBytes] baseline (leaving `executeCount == 0`
     * and zero rows written to `master.db`).
     */
    private suspend fun warmConnectedHostBaselineBytes(fixture: Dra09OfficialRpcFixture): Long {
        val warmupOp = OperationId.random()
        val reply = fixture.bridge.lookup(
            fixture.credentials,
            storeIdentity(fixture, fixture.request(warmupOp)),
            fixture.actor,
        )
        assertIs<LookupReply.AbsentAtCurrentWriter>(reply)
        fixture.awaitCompleted(1)
        return awaitQuiescentRetainedPayloadBytes(fixture)
    }

    private fun expectedPayload(opId: OperationId): ByteArray {
        val seed = opId.value.hashCode() and 0xFF
        return ByteArray(replyBodyBytes) { ((it + seed) % 251).toByte() }
    }

    private fun dra09StoreHandler(): MasterCommandHandler = object : MasterCommandHandler {
        override val key = CommandKey("dr.a09.command", 1)
        override val writableKinds = setOf("dr.a09.record")
        override val claimNamespaces = emptySet<String>()
        override fun normalize(input: StoredBytes): StoredBytes = input
        override suspend fun prepare(
            normalized: StoredBytes,
            view: CommandReadView,
            context: CommandContext,
        ): PreparedMutation {
            val docId = DomainId(context.operationId.value)
            val resultPayload = StoredBytes(expectedPayload(context.operationId))
            return object : PreparedMutation() {
                override val requirement = AuthorizationRequirement(
                    Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
                    view.scope,
                    ActionBinding(docId, Revision(0), context.semanticDigest, context.operationId, "dr.a09.command"),
                )
                override val affectedResources = setOf(
                    RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
                    RecoveryResourceKey(RecoveryResourceKind.STOCK, docId),
                )
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    ProposedOutcome.Apply(
                        resultPayload,
                        listOf(AggregateChange(AggregateKey("dr.a09.record", docId), null, "dr.a09/v1", normalized)),
                    )
            }
        }
    }

    private fun toWireRecorded(r: MutationReply.Recorded): LocalMasterRpcRecordedV1 = LocalMasterRpcRecordedV1(
        operationId = r.operationId,
        originalActorId = r.originalActorId,
        committed = r.committed,
        code = r.code,
        result = r.result,
        authorityEpoch = r.authorityEpoch,
        sequence = r.sequence,
        recordedAt = r.recordedAt,
        replayed = r.replayed,
    )

    private fun wireStoreBackedHandlers(
        fixture: Dra09OfficialRpcFixture,
        storeRef: AtomicReference<AtomicMasterStore>,
        principal: LocalEmployeePrincipal,
    ) {
        val storeMutex = Mutex()
        fixture.executeResponse.set { wireReq ->
            val reply = runBlocking { storeMutex.withLock { storeRef.get().execute(principal, wireReq.request) } }
            val value = when (reply) {
                is MutationReply.Recorded -> LocalMasterRpcExecuteValueV1.Recorded(toWireRecorded(reply))
                is MutationReply.Deferred -> LocalMasterRpcExecuteValueV1.Deferred(reply.operationId, reply.reason)
                is MutationReply.IdentityConflict -> LocalMasterRpcExecuteValueV1.IdentityConflict(reply.operationId)
            }
            LocalMasterRpcExecuteResponseV1(fixture.actor, value)
        }
        fixture.lookupResponse.set { wireLookup ->
            // Bind lookup to the real Room v10 AtomicMasterStore (never a vacuous unconditional mock).
            val storeIdentity = wireLookup.identity.copy(branchId = TEST_SCOPE.branchId)
            val reply = runBlocking { storeMutex.withLock { storeRef.get().lookup(principal, storeIdentity) } }
            val value = when (reply) {
                is LookupReply.Found -> LocalMasterRpcLookupValueV1.Found(toWireRecorded(reply.result))
                is LookupReply.AbsentAtCurrentWriter -> LocalMasterRpcLookupValueV1.AbsentAtCurrentWriter(reply.operationId)
                is LookupReply.Deferred -> LocalMasterRpcLookupValueV1.Deferred(reply.operationId, reply.reason)
                is LookupReply.IdentityConflict -> LocalMasterRpcLookupValueV1.IdentityConflict(reply.operationId)
            }
            LocalMasterRpcLookupResponseV1(fixture.actor, value)
        }
    }

    private fun storeIdentity(fixture: Dra09OfficialRpcFixture, req: MutationRequest): OperationIdentity =
        OperationIdentity(
            branchId = fixture.scope.branchId,
            operationId = req.operationId,
            originalActorId = fixture.actor,
            semanticDigestVersion = 1,
            semanticSha256 = semanticDigest(TEST_SCOPE, fixture.actor, req.command, req.payload).value,
        )

    private suspend fun awaitQuiescentRetainedPayloadBytes(
        fixture: Dra09OfficialRpcFixture,
        stableMillis: Long = 300L,
        timeoutMillis: Long = 6_000L,
    ): Long = withTimeout(timeoutMillis) {
        var last = fixture.host.diagnostics.value.retainedPayloadBytes
        var stableFor = 0L
        val step = 50L
        while (stableFor < stableMillis) {
            delay(step)
            val now = fixture.host.diagnostics.value.retainedPayloadBytes
            if (now == last) {
                stableFor += step
            } else {
                last = now
                stableFor = 0L
            }
        }
        last
    }

    @Test
    fun withheldReceiptRetainsTerminalReplyAndSurvivesFailClosedLookupAndColdReopen() = runBlocking {
        val storeFixture = StoreFixture()
        val dbPath = storeFixture.path
        val handler = dra09StoreHandler()
        var reopenedFixture: StoreFixture? = null
        try {
            storeFixture.seed()
            val store = AtomicMasterStore(
                storeFixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(handler),
                storeFixture.auth, storeFixture.runtime, MasterClock { storeFixture.clockValue },
            )
            val storeRef = AtomicReference(store)

            withDra09Fixture { fixture ->
                val principal = testPrincipal(actor = fixture.actor, scope = TEST_SCOPE)
                wireStoreBackedHandlers(fixture, storeRef, principal)
                val baselineBytes = warmConnectedHostBaselineBytes(fixture)

                val opId = OperationId.random()
                val req = fixture.request(opId)
                val result = fixture.bridge.execute(fixture.credentials, req, fixture.actor)
                val recorded = assertIs<MutationReply.Recorded>(result)
                assertEquals(opId, recorded.operationId)
                assertTrue(recorded.committed)
                assertFalse(recorded.replayed)
                assertContentEquals(expectedPayload(opId), recorded.result.copyBytes())
                assertEquals(1, fixture.executeCount.get())
                assertEquals(1L, storeFixture.count("operation_result"))
                fixture.awaitCompleted(2)

                // Wait for asynchronous temporary writer/protocol send allowances to quiesce.
                // Subtracting the warmed connected-Host baseline (~234 KiB) isolates this call's
                // permanent 4,096 B recorder entry PLUS its cached serialized reply body (~15.5 KiB),
                // failing if the reply body were missing or prematurely evicted.
                val quiescentRetained = awaitQuiescentRetainedPayloadBytes(fixture)
                val addedAboveBaseline = quiescentRetained - baselineBytes
                assertTrue(
                    addedAboveBaseline >= recorderEntryAllowanceBytes + replyBodyBytes.toLong(),
                    "Expected retained bytes above connected baseline >= ${recorderEntryAllowanceBytes + replyBodyBytes} B " +
                        "(baseline=$baselineBytes, quiescent=$quiescentRetained, added=$addedAboveBaseline)",
                )
                assertEquals(2, fixture.host.requests.value.entries.size)
                assertTrue(fixture.host.requests.value.entries.all { it.state == RpcHostCallState.Succeeded })
                assertFalse(Files.exists(fixture.marker))

                // Hold well past send-allowance release window: quiescent retained bytes stay strictly constant.
                delay(1_500L)
                assertEquals(
                    quiescentRetained,
                    fixture.host.diagnostics.value.retainedPayloadBytes,
                    "Quiescent retained terminal reply bytes must remain constant while Receipt is withheld",
                )
                assertEquals(1, fixture.executeCount.get())

                // Fail-closed lookup #1: unknown OperationId MUST return AbsentAtCurrentWriter (never Found).
                val unknownOp = OperationId.random()
                val unknownLookup = fixture.bridge.lookup(
                    fixture.credentials,
                    storeIdentity(fixture, fixture.request(unknownOp)),
                    fixture.actor,
                )
                val absent = assertIs<LookupReply.AbsentAtCurrentWriter>(unknownLookup)
                assertEquals(unknownOp, absent.operationId)

                // Fail-closed lookup #2: revoked actor MUST be denied AUTHORIZATION_DENIED (never Found).
                storeFixture.setAuth("revoked")
                val deniedLookup = fixture.bridge.lookup(
                    fixture.credentials,
                    storeIdentity(fixture, req),
                    fixture.actor,
                )
                val deferred = assertIs<LookupReply.Deferred>(deniedLookup)
                assertEquals(DeferredReason.AUTHORIZATION_DENIED, deferred.reason)
                storeFixture.setAuth("enabled")

                // Live durable lookup recovers exact committed result with zero re-execution.
                var recovered: MutationReply.Recorded? = null
                val lookup = fixture.bridge.lookup(fixture.credentials, storeIdentity(fixture, req), fixture.actor) { rec ->
                    recovered = rec
                    writeDurableMarker(fixture.marker, rec.operationId.value)
                }
                val found = assertIs<LookupReply.Found>(lookup)
                assertEquals(opId, found.result.operationId)
                assertEquals(recorded.sequence, found.result.sequence)
                assertTrue(found.result.replayed)
                assertContentEquals(expectedPayload(opId), found.result.result.copyBytes())
                assertEquals(opId, assertNotNull(recovered).operationId)
                assertEquals(opId.value, Files.readString(fixture.marker))
                assertEquals(1, fixture.executeCount.get(), "Lookup recovery must never re-execute the original mutation")

                // Genuine cold Room v10 Master reopen: close original DB, open fresh StoreFixture on same master.db,
                // and verify committed opId recovers identically while unknownOp still returns AbsentAtCurrentWriter!
                storeFixture.close()
                val reopened = StoreFixture(path = dbPath)
                reopenedFixture = reopened
                val reopenedStore = AtomicMasterStore(
                    reopened.database, TEST_SCOPE, TEST_AUTHORITY, listOf(handler),
                    reopened.auth, reopened.runtime, MasterClock { reopened.clockValue },
                )
                storeRef.set(reopenedStore)

                val postReopenLookup = assertIs<LookupReply.Found>(
                    fixture.bridge.lookup(fixture.credentials, storeIdentity(fixture, req), fixture.actor),
                )
                assertEquals(opId, postReopenLookup.result.operationId)
                assertEquals(recorded.sequence, postReopenLookup.result.sequence)
                assertTrue(postReopenLookup.result.replayed)
                assertContentEquals(expectedPayload(opId), postReopenLookup.result.result.copyBytes())
                assertIs<LookupReply.AbsentAtCurrentWriter>(
                    fixture.bridge.lookup(fixture.credentials, storeIdentity(fixture, fixture.request(unknownOp)), fixture.actor),
                )
                assertEquals(1, fixture.executeCount.get())
            }
        } finally {
            reopenedFixture?.close()
            storeFixture.close()
        }
    }

    @Test
    fun durableAcceptanceAcknowledgmentReleasesCachedReplyBodyAfterSendAllowanceQuiescence() = runBlocking {
        val storeFixture = StoreFixture()
        val handler = dra09StoreHandler()
        try {
            storeFixture.seed()
            val store = AtomicMasterStore(
                storeFixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(handler),
                storeFixture.auth, storeFixture.runtime, MasterClock { storeFixture.clockValue },
            )
            val storeRef = AtomicReference(store)

            withDra09Fixture { fixture ->
                val principal = testPrincipal(actor = fixture.actor, scope = TEST_SCOPE)
                wireStoreBackedHandlers(fixture, storeRef, principal)
                val baselineBytes = warmConnectedHostBaselineBytes(fixture)

                val opId = OperationId.random()
                var quiescentBeforeReceipt = 0L
                val result = fixture.bridge.execute(fixture.credentials, fixture.request(opId), fixture.actor) { rec ->
                    // Wait for ALL transient send allowances to quiesce BEFORE returning (while Receipt is still withheld)
                    // so the subsequent byte drop isolates Receipt-triggered release of the cached serialized reply body.
                    fixture.awaitRetainedPayload()
                    quiescentBeforeReceipt = awaitQuiescentRetainedPayloadBytes(fixture)
                    val addedBeforeReceipt = quiescentBeforeReceipt - baselineBytes
                    assertTrue(
                        addedBeforeReceipt >= recorderEntryAllowanceBytes + replyBodyBytes.toLong(),
                        "Expected cached reply body + recorder allowance above baseline >= " +
                            "${recorderEntryAllowanceBytes + replyBodyBytes} B before Receipt " +
                            "(baseline=$baselineBytes, before=$quiescentBeforeReceipt, added=$addedBeforeReceipt)",
                    )
                    assertFalse(Files.exists(fixture.marker))
                    writeDurableMarker(fixture.marker, rec.operationId.value)
                }
                val recorded = assertIs<MutationReply.Recorded>(result)
                assertEquals(opId, recorded.operationId)
                assertContentEquals(expectedPayload(opId), recorded.result.copyBytes())
                assertEquals(opId.value, Files.readString(fixture.marker))

                // After durable acceptance completes, official P2pKit Receipt must release the full cached reply body,
                // leaving only the permanent 4,096 B RpcHostRequestRecorder entry above baselineBytes.
                withTimeout(5_000L) {
                    fixture.host.diagnostics.first { it.retainedPayloadBytes <= quiescentBeforeReceipt - replyBodyBytes.toLong() }
                }
                val afterAck = awaitQuiescentRetainedPayloadBytes(fixture)
                val releasedBytes = quiescentBeforeReceipt - afterAck
                val expectedBodyBytes = (quiescentBeforeReceipt - baselineBytes) - recorderEntryAllowanceBytes
                assertTrue(
                    releasedBytes >= replyBodyBytes.toLong() && abs(releasedBytes - expectedBodyBytes) <= bodyAccountingToleranceBytes,
                    "Expected Receipt to release the single cached reply body (~$expectedBodyBytes B) leaving only the " +
                        "$recorderEntryAllowanceBytes B recorder entry above baseline " +
                        "(baseline=$baselineBytes, before=$quiescentBeforeReceipt, after=$afterAck, released=$releasedBytes)",
                )
                assertTrue(
                    abs((afterAck - baselineBytes) - recorderEntryAllowanceBytes) <= bodyAccountingToleranceBytes,
                    "Expected post-Receipt residual above baseline to match recorder entry allowance " +
                        "($recorderEntryAllowanceBytes B ± $bodyAccountingToleranceBytes B), got ${afterAck - baselineBytes} B",
                )
                assertEquals(2L, fixture.host.diagnostics.value.completedCalls)
                assertEquals(2L, fixture.host.requests.value.totals.succeeded)
                assertEquals(1, fixture.executeCount.get())
                assertEquals(1L, storeFixture.count("operation_result"))
            }
        } finally {
            storeFixture.close()
        }
    }

    @Test
    fun concurrentAcknowledgedWithheldAndFailedAcceptanceIsolateExactBodyReleaseAndRetention() = runBlocking {
        val storeFixture = StoreFixture()
        val handler = dra09StoreHandler()
        try {
            storeFixture.seed()
            val store = AtomicMasterStore(
                storeFixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(handler),
                storeFixture.auth, storeFixture.runtime, MasterClock { storeFixture.clockValue },
            )
            val storeRef = AtomicReference(store)

            withDra09Fixture { fixture ->
                val principal = testPrincipal(actor = fixture.actor, scope = TEST_SCOPE)
                wireStoreBackedHandlers(fixture, storeRef, principal)
                val baselineBytes = warmConnectedHostBaselineBytes(fixture)

                val ackedOp = OperationId.random()
                val withheldOp = OperationId.random()
                val failedOp = OperationId.random()
                val ackReq = fixture.request(ackedOp)
                val withheldReq = fixture.request(withheldOp)
                val failedReq = fixture.request(failedOp)
                val controlledFailure = ControlledAcceptanceFailure()

                val ackEnteredCallback = CompletableDeferred<Unit>()
                val releaseAckReceipt = CompletableDeferred<Unit>()

                val ackJob = async(Dispatchers.Default) {
                    fixture.bridge.execute(fixture.credentials, ackReq, fixture.actor) { rec ->
                        writeDurableMarker(fixture.marker, rec.operationId.value)
                        ackEnteredCallback.complete(Unit)
                        // Hold Receipt until all 3 concurrent replies are complete & quiescent on Host.
                        releaseAckReceipt.await()
                    }
                }
                val withheldJob = async(Dispatchers.Default) {
                    fixture.bridge.execute(fixture.credentials, withheldReq, fixture.actor)
                }
                val failedJob = async(Dispatchers.Default) {
                    runCatching {
                        fixture.bridge.execute(fixture.credentials, failedReq, fixture.actor) {
                            throw controlledFailure
                        }
                    }
                }

                // Wait for all 3 concurrent executions to complete on Host while Receipt is withheld for all 3.
                ackEnteredCallback.await()
                val withheldRes = assertIs<MutationReply.Recorded>(withheldJob.await())
                val failedRes = failedJob.await()
                assertEquals(withheldOp, withheldRes.operationId)
                assertSame(controlledFailure, failedRes.exceptionOrNull())
                assertEquals(3, fixture.executeCount.get())
                fixture.awaitCompleted(4)

                // Measure settled quiescent bytes above connected baseline + 3 permanent recorder entries.
                val quiescentAllThree = awaitQuiescentRetainedPayloadBytes(fixture)
                val allThreeBodiesAboveRecorder = (quiescentAllThree - baselineBytes) - 3L * recorderEntryAllowanceBytes
                assertTrue(
                    allThreeBodiesAboveRecorder >= 3L * replyBodyBytes.toLong(),
                    "Expected all 3 serialized reply bodies retained above baseline + 3 recorder entries " +
                        "(>= ${3L * replyBodyBytes} B), got $allThreeBodiesAboveRecorder B " +
                        "(baseline=$baselineBytes, all3=$quiescentAllThree)",
                )
                val expectedSingleBodyBytes = allThreeBodiesAboveRecorder / 3L

                // Release ONLY ackJob's durable acceptance Receipt!
                releaseAckReceipt.complete(Unit)
                val ackRes = assertIs<MutationReply.Recorded>(ackJob.await())
                assertEquals(ackedOp, ackRes.operationId)

                // Wait for Receipt to release ackJob's single reply body and settle.
                withTimeout(5_000L) {
                    fixture.host.diagnostics.first { it.retainedPayloadBytes <= quiescentAllThree - replyBodyBytes.toLong() }
                }
                val quiescentTwoRemaining = awaitQuiescentRetainedPayloadBytes(fixture)
                val ackReleasedDelta = quiescentAllThree - quiescentTwoRemaining
                val remainingTwoBodiesAboveRecorder = (quiescentTwoRemaining - baselineBytes) - 3L * recorderEntryAllowanceBytes
                // Lower AND upper bound on ackReleasedDelta rules out 0-, 2-, or 3-body eviction!
                assertTrue(
                    ackReleasedDelta >= replyBodyBytes.toLong() &&
                        abs(ackReleasedDelta - expectedSingleBodyBytes) <= bodyAccountingToleranceBytes,
                    "Expected ackJob Receipt to release exactly 1 reply body (~$expectedSingleBodyBytes B ± $bodyAccountingToleranceBytes B), " +
                        "got delta=$ackReleasedDelta B (baseline=$baselineBytes, all3=$quiescentAllThree, remaining2=$quiescentTwoRemaining)",
                )
                // Remaining bytes above baseline + 3 recorder entries must match 2 remaining serialized reply bodies!
                assertTrue(
                    remainingTwoBodiesAboveRecorder >= 2L * replyBodyBytes.toLong() &&
                        abs(remainingTwoBodiesAboveRecorder - 2L * ackReleasedDelta) <= bodyAccountingToleranceBytes,
                    "Expected BOTH unacknowledged serialized reply bodies (~${2L * ackReleasedDelta} B) to remain retained above baseline + 3 recorder entries, " +
                        "got $remainingTwoBodiesAboveRecorder B (baseline=$baselineBytes, remaining2=$quiescentTwoRemaining)",
                )

                // Hold 1,000 ms to confirm neither unacknowledged reply body is prematurely evicted.
                delay(1_000L)
                assertEquals(
                    quiescentTwoRemaining,
                    fixture.host.diagnostics.value.retainedPayloadBytes,
                    "Both unacknowledged concurrent reply bodies must stay strictly constant across hold",
                )

                // Both withheld and failed-acceptance operations recover exact payloads from real Room v10 store
                // with zero re-execution, while an unknown OperationId fails closed as AbsentAtCurrentWriter.
                val lookups = listOf(withheldReq, failedReq).map { req ->
                    async {
                        fixture.bridge.lookup(fixture.credentials, storeIdentity(fixture, req), fixture.actor) { rec ->
                            assertEquals(req.operationId, rec.operationId)
                        }
                    }
                }.awaitAll()
                lookups.forEachIndexed { idx, reply ->
                    val expectedOp = if (idx == 0) withheldOp else failedOp
                    val found = assertIs<LookupReply.Found>(reply)
                    assertEquals(expectedOp, found.result.operationId)
                    assertTrue(found.result.replayed)
                    assertContentEquals(expectedPayload(expectedOp), found.result.result.copyBytes())
                }
                assertIs<LookupReply.AbsentAtCurrentWriter>(
                    fixture.bridge.lookup(
                        fixture.credentials,
                        storeIdentity(fixture, fixture.request(OperationId.random())),
                        fixture.actor,
                    ),
                )
                assertEquals(3L, storeFixture.count("operation_result"))
                assertEquals(3, fixture.executeCount.get(), "Lookup recovery must never re-execute any concurrent original")
            }
        } finally {
            storeFixture.close()
        }
    }
}
