package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.inventory.store.LocalStockCommands
import com.ukkera.pos.inventory.store.LocalStockQueries
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcEndpoint
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*

/**
 * Frozen LAN Master-Client acceptance suite (Batch 12A, Issue #223 / Sub-Issue #611):
 * - `LAN-A01`: Admitted-only and unauthenticated access inventory (unadmitted peer refusal,
 *   admission-only forged/missing bearer refusal across all published protected procedures,
 *   invalid/revoked bearer refusal, and narrow `KITCHEN` service isolation).
 * - `LAN-A02`: Independent simultaneous offline employee sessions (three OS processes `M`/`C1`/`C2`,
 *   simultaneous `cashier.a` on `C1` + `cashier.b` on `C2`, durable encrypted custody + fresh Master
 *   `current` check before interactive publication, independent concurrent workflows, spoofed
 *   `connectionId` / wrong credential owner refusal).
 * - `LAN-A03`: Exact physical lifetime and fresh binding on reconnect (physical connection `L1`
 *   closed mid-flight while reply held -> retired `L1` never delivers delayed `Recorded` or revives,
 *   same-key successor `L2` allocates a distinct `connectionId` and refuses `L1`'s `connectionId`
 *   across `current`/`read`, `L1` cleanup leaves `L2` and `C2` healthy, and fresh `L2` auth issues a
 *   distinct `sessionId`, revokes `L1`'s bearer, and recovers original durable op via `lookup` with
 *   zero duplicate execution).
 * - `LAN-A04`: Persistent account and account-device throttles (exact `F-THROTTLE` `freeFailures=1`,
 *   `initialDelayMillis=1000`, `maximumDelayMillis=4000`, `attemptTimeoutMillis=5000`,
 *   `failure_delays_ms=[0,1000,2000,4000,4000]` verified in-process via `ThrottleReducer` including
 *   pre-deadline `DELAYED`, `VERIFIER_UNAVAILABLE`, `attemptTimeoutMillis`, rollback `CLOCK_UNPROVEN`,
 *   and zero-credit new boot; plus live 3-process real-TCP scaled `liveThrottle` `initialDelayMillis=5000` /
 *   `maximumDelayMillis=20000` across Master cold restart after failure #4 and `C1 -> C2` device switch).
 *
 * Three genuine OS JVM processes (`Master`, `Client 1`, `Client 2`) over real P2pKit loopback TCP RPC.
 */
class FrozenLanA01A02A03A04ThreeProcessNativeSupportingTest {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanA01A02A03A04ClientProcessMain"

    @Test
    fun frozenLanA01AdmittedOnlyAndUnauthenticatedAccessInventory() = runBlocking {
        val root = Batch12Support.createPrivateTestRoot("ukkera-lan-a01-")
        var keepLogs = false
        val cluster = Batch12Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-A01",
            label = "A01",
        )
        try {
            val fx = Batch12Support.setupFRetailFixture(cluster.master, cluster.actorA, cluster.actorB, "a01")
            cluster.exchange.putText("fixture.retail", Json.encodeToString(B12RetailFixturePayload.serializer(), fx))
            cluster.startHost()

            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a01.done", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a01.done", cluster.procC1, cluster.procC2)

            // Confirm zero unauthorized business mutations occurred on Master.
            cluster.master.withOwnerClient { ep, creds ->
                val qtyA = LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(DomainId(fx.skuA)))).payload,
                ).rows.sumOf { it.onHand.scaled }
                assertEquals(12L, qtyA, "LAN-A01 must perform zero unauthorized stock mutations")
            }

            Batch12Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch12Support.destroyIfAlive(cluster.procC1)
            Batch12Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch12Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanA02IndependentSimultaneousOfflineEmployeeSessions() = runBlocking {
        val root = Batch12Support.createPrivateTestRoot("ukkera-lan-a02-")
        var keepLogs = false
        val cluster = Batch12Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-A02",
            label = "A02",
        )
        try {
            val fx = Batch12Support.setupFRetailFixture(cluster.master, cluster.actorA, cluster.actorB, "a02")
            cluster.exchange.putText("fixture.retail", Json.encodeToString(B12RetailFixturePayload.serializer(), fx))
            cluster.startHost()

            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "client1.a02.done", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "client2.a02.done", cluster.procC1, cluster.procC2)

            // Confirm both C1 and C2 orders exist independently with exact OWN_ONLY owners after cold reopen.
            cluster.host?.close()
            cluster.master.reopenCold()
            val c1OrderId = DomainId(cluster.exchange.awaitText("client1.a02.order-id"))
            val c2OrderId = DomainId(cluster.exchange.awaitText("client2.a02.order-id"))
            assertNotEquals(c1OrderId, c2OrderId)
            cluster.master.withActorClient("cashier.a", Batch12Support.CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                Batch12Support.assertOrderPresent(ep.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(c1OrderId))), c1OrderId, "a02.reopen.c1Order")
                val cross = ep.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(c2OrderId)))
                Batch12Support.assertOrderHidden(cross, "cashier.a must not read cashier.b's private order")
            }

            Batch12Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch12Support.destroyIfAlive(cluster.procC1)
            Batch12Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch12Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanA03ExactPhysicalLifetimeAndFreshBindingOnReconnect() = runBlocking {
        val root = Batch12Support.createPrivateTestRoot("ukkera-lan-a03-")
        var keepLogs = false
        val cluster = Batch12Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-A03",
            label = "A03",
        )
        try {
            val fx = Batch12Support.setupFRetailFixture(cluster.master, cluster.actorA, cluster.actorB, "a03")
            cluster.exchange.putText("fixture.retail", Json.encodeToString(B12RetailFixturePayload.serializer(), fx))
            cluster.startHost()

            // Hold Master's outbound TCP reply for C1's CreateOrder on L1 AFTER business commit so C1 can close L1 mid-flight.
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a03.ready", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a03.ready-for-l1-hold", cluster.procC1, cluster.procC2)
            val heldRelease = cluster.master.withHeadSequenceReader { currentHeadSequence ->
                val seqBeforeL1 = currentHeadSequence()
                var capturedRelease: CompletableDeferred<Unit>? = null
                var notifiedArmed = false
                withTimeout(30_000L) {
                    while (true) {
                        val (entered, release) = cluster.serverGate.armHoldNextOutbound()
                        if (!notifiedArmed) {
                            cluster.exchange.putText("master.a03.hold-armed", "ok")
                            notifiedArmed = true
                        }
                        entered.await()
                        if (currentHeadSequence() > seqBeforeL1) {
                            capturedRelease = release
                            break
                        }
                        // Pre-commit transport frame (e.g., RPC ACK/keepalive): release and re-arm for the post-commit reply.
                        release.complete(Unit)
                    }
                }
                capturedRelease
            }
            cluster.exchange.putText("master.a03.reply-held", "ok")
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a03.l1-closed", cluster.procC1, cluster.procC2)
            heldRelease?.complete(Unit)

            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a03.done", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a03.done", cluster.procC1, cluster.procC2)

            // Verify cold Master reopen preserves exact committed order without duplicate.
            cluster.host?.close()
            cluster.master.reopenCold()
            val orderId = DomainId(cluster.exchange.awaitText("c1.a03.order-id"))
            cluster.master.withActorClient("cashier.a", Batch12Support.CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                Batch12Support.assertOrderPresent(ep.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId))), orderId, "a03.reopen.order")
            }

            Batch12Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch12Support.destroyIfAlive(cluster.procC1)
            Batch12Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch12Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanA04PersistentAccountAndAccountDeviceThrottles() = runBlocking {
        // 1. Exact F-THROTTLE millisecond-boundary, verifier-unavailability, attempt-timeout,
        //    same-boot rollback, and new-boot verification directly on ThrottleReducer.
        val fThrottle = ThrottlePolicy(
            freeFailures = 1,
            initialDelayMillis = 1_000L,
            maximumDelayMillis = 4_000L,
            attemptTimeoutMillis = 5_000L,
        )
        val scope = BranchScope(Batch12Support.id(), Batch12Support.id(), Batch12Support.id())
        val actor = Batch12Support.id()
        val key = ThrottleKey(scope, actor, ThrottleDimension.Account)
        val boot1 = Batch12Support.id()
        val boot2 = Batch12Support.id()
        var t = 10_000L
        var state = PersistentThrottleState(
            key = key,
            revision = Revision(0),
            failures = 0,
            remainingDelayMillis = 0L,
            lastObservation = MonotonicMoment(boot1, t),
            activeAttempt = null,
        )
        val expectedDelays = listOf(0L, 1_000L, 2_000L, 4_000L, 4_000L)
        for ((idx, expectedDelay) in expectedDelays.withIndex()) {
            val attemptId = Batch12Support.id()
            val r = assertIs<ThrottleTransition.Reserved>(
                ThrottleReducer.begin(state, attemptId, MonotonicMoment(boot1, t), fThrottle),
                "Attempt #${idx + 1} should reserve at t=$t",
            )
            state = r.state
            val c = assertIs<ThrottleCompletionTransition.Completed>(
                ThrottleReducer.complete(state, attemptId, CredentialAttemptOutcome.MISMATCH, MonotonicMoment(boot1, t), fThrottle),
            )
            state = c.state
            assertEquals(expectedDelay, state.remainingDelayMillis, "Failure #${idx + 1} delay mismatch")
            if (expectedDelay > 0L) {
                // Probe 1 ms BEFORE deadline -> DELAYED
                val before = assertIs<ThrottleTransition.Blocked>(
                    ThrottleReducer.begin(state, Batch12Support.id(), MonotonicMoment(boot1, t + expectedDelay - 1L), fThrottle),
                )
                assertEquals(ThrottleDenial.DELAYED, before.reason)
                t += expectedDelay
            }
        }
        // New boot credits NO wall time: remainingDelayMillis stays 4000 ms even with large elapsed value on boot2.
        val afterNewBoot = assertIs<ThrottleTransition.Blocked>(
            ThrottleReducer.begin(state, Batch12Support.id(), MonotonicMoment(boot2, 999_999L), fThrottle),
        )
        assertEquals(ThrottleDenial.DELAYED, afterNewBoot.reason)
        assertEquals(4_000L, afterNewBoot.state.remainingDelayMillis)

        // Same-boot monotonic rollback fails closed with CLOCK_UNPROVEN.
        val rollback = assertIs<ThrottleTransition.Blocked>(
            ThrottleReducer.begin(state, Batch12Support.id(), MonotonicMoment(boot1, state.lastObservation.elapsedMillis - 1L), fThrottle),
        )
        assertEquals(ThrottleDenial.CLOCK_UNPROVEN, rollback.reason)

        // Verifier unavailability imposes >= initialDelayMillis (1000 ms) without incrementing failures.
        var freshState = PersistentThrottleState(key, Revision(0), 0, MonotonicMoment(boot1, 10_000L), 0L, null)
        val unavailAttempt = Batch12Support.id()
        freshState = assertIs<ThrottleTransition.Reserved>(
            ThrottleReducer.begin(freshState, unavailAttempt, MonotonicMoment(boot1, 10_000L), fThrottle),
        ).state
        freshState = assertIs<ThrottleCompletionTransition.Completed>(
            ThrottleReducer.complete(freshState, unavailAttempt, CredentialAttemptOutcome.VERIFIER_UNAVAILABLE, MonotonicMoment(boot1, 10_000L), fThrottle),
        ).state
        assertEquals(0, freshState.failures, "VERIFIER_UNAVAILABLE must not falsely record password mismatch")
        assertTrue(freshState.remainingDelayMillis >= fThrottle.initialDelayMillis)

        // Outstanding attempt timeout (attemptTimeoutMillis = 5000 ms): blocked at +4999, counts as failure at +5000.
        var toState = PersistentThrottleState(key, Revision(0), 0, MonotonicMoment(boot1, 20_000L), 0L, null)
        toState = assertIs<ThrottleTransition.Reserved>(
            ThrottleReducer.begin(toState, Batch12Support.id(), MonotonicMoment(boot1, 20_000L), fThrottle),
        ).state
        val inProg = assertIs<ThrottleTransition.Blocked>(
            ThrottleReducer.begin(toState, Batch12Support.id(), MonotonicMoment(boot1, 24_999L), fThrottle),
        )
        assertEquals(ThrottleDenial.ATTEMPT_IN_PROGRESS, inProg.reason)
        val timedOut = assertIs<ThrottleTransition.Blocked>(
            ThrottleReducer.begin(toState, Batch12Support.id(), MonotonicMoment(boot1, 25_000L), fThrottle),
        )
        assertEquals(ThrottleDenial.DELAYED, timedOut.reason)
        assertEquals(1, timedOut.state.failures, "Timed-out reserved attempt must count as a failure, not a free guess")

        // 2. Live 3-process real-TCP verification with cold-restart-safe backoff margins (same shape as F-THROTTLE:
        //    freeFailures=1, 0 -> 5s -> 10s -> 20s -> 20s cap) so cold Master restart + reconnect (~5-8s) lands cleanly
        //    inside the active persisted backoff window on C2.
        val liveThrottle = ThrottlePolicy(
            freeFailures = 1,
            initialDelayMillis = 5_000L,
            maximumDelayMillis = 20_000L,
            attemptTimeoutMillis = 5_000L,
        )
        val root = Batch12Support.createPrivateTestRoot("ukkera-lan-a04-")
        var keepLogs = false
        val cluster = Batch12Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-A04",
            label = "A04",
            throttlePolicyA = liveThrottle,
        )
        try {
            cluster.startHost()

            // C1 executes wrong #1 (0ms), wrong #2 (5s + probe before deadline), wrong #3 (10s), wrong #4 (20s).
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a04.after-4-failures", cluster.procC1, cluster.procC2)

            // Cold-restart Master right after failure #4 -> switch to C2 (different admitted device for cashier.a).
            cluster.host?.close()
            cluster.master.reopenCold()
            cluster.restartHost() // publishes master.port.2
            cluster.exchange.putText("master.a04.restarted", "master.port.2")

            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a04.done", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a04.done", cluster.procC1, cluster.procC2)

            Batch12Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch12Support.destroyIfAlive(cluster.procC1)
            Batch12Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch12Support.deleteTree(root)
        }
    }
}

object FrozenLanA01A02A03A04ClientProcessMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 5) { "Expected 5 args, got ${args.toList()}" }
        val caseId = args[0]
        val role = args[1]
        val phase = args[2]
        val root = Path.of(args[3])
        val exchange = LanFixtureExchange(Path.of(args[4]), 360_000L)
        runBlocking {
            val bundle = Batch12Support.openClientBundle(caseId, role, phase, root, exchange)
            try {
                when (caseId) {
                    "LAN-A01" -> runA01(role, root, bundle, exchange)
                    "LAN-A02" -> runA02(role, bundle, exchange)
                    "LAN-A03" -> runA03(role, root, bundle, exchange)
                    "LAN-A04" -> runA04(role, root, bundle, exchange)
                    else -> error("Unknown caseId=$caseId")
                }
            } finally {
                bundle.close()
            }
        }
    }

    private suspend fun awaitRetail(exchange: LanFixtureExchange): B12RetailFixturePayload =
        Json.decodeFromString(B12RetailFixturePayload.serializer(), exchange.awaitText("fixture.retail"))

    private fun createOrderReq(opId: OperationId, orderId: DomainId, fx: B12RetailFixturePayload): MutationRequest =
        LocalCollectionStockCodecV2.command(
            opId,
            LocalCollectionStockRequestV2.CreateOrder(
                orderId,
                LocalOrderSelectionV1(
                    LocalSalesActivity.SUPERMARKET,
                    LocalSalesChannel.COUNTER,
                    Currency.EGP,
                    Revision(fx.catalogRevision),
                    listOf(LocalOrderLineV1(Batch12Support.id(), Batch12Support.id(), DomainId(fx.skuA), Batch12Support.qty(DomainId(fx.eachUnit), 1))),
                ),
            ),
        )

    private suspend fun runA01(role: String, root: Path, bundle: Batch12Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitRetail(exchange)
        val skuReq = Batch12Support.skuPageRequest(limit = 5)
        val stockReq = LocalStockCommands.quantities(DomainId(fx.skuA))
        val costReq = LocalStockCommands.costs(DomainId(fx.skuA))
        val ownOrdersReq = LocalOrderReadCodecV2.request(LocalOrderQueryV1.OwnOrders())
        val mutReq = createOrderReq(Batch12Support.op(), Batch12Support.id(), fx)
        val dummyLookup = OperationIdentity(bundle.scope.branchId, mutReq.operationId, DomainId(fx.actorA), 1, "0".repeat(64))

        if (role == "client1") {
            // Variant 1 (No admission): unadmitted fresh peer target cannot pass Master peer admission.
            val rogueRoot = LanProcessNativeSupport.privateDirectory(root.resolve("unadmitted-peer"))
            val rogueRawPlatform = LanLinuxClientTargetPlatform(rogueRoot)
            val roguePlatform = LanPaymentPhysicalNativeSupport.platform(rogueRawPlatform, rogueRoot)
            val rawRogueTarget = DesktopDevicePairingTarget.prepareNew(roguePlatform, bundle.scope, setOf("POS_CLIENT"))
            val rogueTarget = DesktopClientTargetHandle(rawRogueTarget)
            val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
            rogueTarget.acquireSdkIdentity(masterSdk.appId, "Rogue Unadmitted Peer")
            // Unadmitted target has no approved master transfer -> cannot construct valid operational client.
            assertFailsWith<Exception> {
                rawRogueTarget.recoverApprovedMaster(Batch12Support.id())
            }

            // Variant 2 (Admission only): admitted C1 with forged/unissued 52-byte bearer fails closed across ALL procedures.
            val forgedBearer = OpaqueCredential(ByteArray(52) { 0x33 })
            val forgedCreds = LocalGatewayCredentials(bundle.lanBusiness.connectionId, forgedBearer)
            Batch12Support.assertReadDenied("a01.forged.sku") { bundle.lanBusiness.read(forgedCreds, skuReq) }
            Batch12Support.assertReadDenied("a01.forged.stock") { bundle.lanBusiness.read(forgedCreds, stockReq) }
            Batch12Support.assertReadDenied("a01.forged.cost") { bundle.lanBusiness.read(forgedCreds, costReq) }
            Batch12Support.assertChangesDenied("a01.forged.snapshot") { bundle.lanBusiness.snapshot(forgedCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null) }
            Batch12Support.assertChangesBatchDenied("a01.forged.snapshotBatch") { bundle.lanBusiness.snapshotBatch(forgedCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, listOf(skuReq)) }
            Batch12Support.assertMutationDenied("a01.forged.execute") { bundle.lanBusiness.execute(forgedCreds, mutReq) }
            Batch12Support.assertLookupDenied("a01.forged.lookup") { bundle.lanBusiness.lookup(forgedCreds, dummyLookup) }
            assertEquals(LocalSessionViewResult.Denied, bundle.lanBusiness.current(forgedCreds))
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), bundle.lanBusiness.refresh(forgedCreds))
            assertEquals(LocalSignOutResult.Denied, bundle.lanBusiness.logout(forgedCreds))
            forgedBearer.destroy()

            // Variant 3 (Invalid / revoked bearer): sign in, capture bearer, logout, verify all procedures refuse.
            val (credsA, tokensA) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD)
            val snapBeforeLogout = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
            )
            assertEquals(LocalSignOutResult.Revoked, bundle.lanBusiness.logout(credsA))
            Batch12Support.assertReadDenied("a01.revoked.stock") { bundle.lanBusiness.read(credsA, stockReq) }
            Batch12Support.assertChangesDenied("a01.revoked.pull") { bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, snapBeforeLogout.cursor) }
            Batch12Support.assertMutationDenied("a01.revoked.execute") { bundle.lanBusiness.execute(credsA, mutReq) }
            Batch12Support.assertLookupDenied("a01.revoked.lookup") { bundle.lanBusiness.lookup(credsA, dummyLookup) }
            assertEquals(LocalSessionViewResult.Denied, bundle.lanBusiness.current(credsA))
            tokensA.destroy()

            // Variant 4 (Narrow KDS service): KITCHEN profile cannot access cashier/cost/order/cash procedures.
            bundle.close()
            val kdsBundle = Batch12Support.openClientBundle("LAN-A01", role, "kds", root, exchange, profile = LocalMasterRpcWorkflowProfile.KITCHEN)
            try {
                val kdsClient = kdsBundle.lanBusiness
                val (kdsCreds, kdsTokens) = Batch12Support.signInDirect(kdsClient, "cashier.a", Batch12Support.CASHIER_A_PASSWORD)
                try {
                    Batch12Support.assertReadRefused("a01.kds.sku") { kdsClient.read(kdsCreds, skuReq) }
                    Batch12Support.assertReadRefused("a01.kds.stock") { kdsClient.read(kdsCreds, stockReq) }
                    Batch12Support.assertReadRefused("a01.kds.cost") { kdsClient.read(kdsCreds, costReq) }
                    Batch12Support.assertReadRefused("a01.kds.ownOrders") { kdsClient.read(kdsCreds, ownOrdersReq) }
                    Batch12Support.assertMutationRefused("a01.kds.execute") { kdsClient.execute(kdsCreds, mutReq) }
                    Batch12Support.assertChangesDenied("a01.kds.snapshot.sku") { kdsClient.snapshot(kdsCreds, LocalMasterRpcWorkflowProfile.KITCHEN, skuReq, null) }
                    Batch12Support.assertChangesBatchDenied("a01.kds.snapshotBatch.sku") { kdsClient.snapshotBatch(kdsCreds, LocalMasterRpcWorkflowProfile.KITCHEN, listOf(skuReq)) }
                } finally {
                    runCatching { kdsClient.logout(kdsCreds) }
                    kdsTokens.destroy()
                }
            } finally {
                kdsBundle.close()
            }
            exchange.putText("c1.a01.done", "ok")
        } else {
            // C2 verifies healthy authorized cashier remains unaffected.
            val (credsB, tokensB) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch12Support.CASHIER_B_PASSWORD)
            try {
                assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(credsB))
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsB, stockReq))
                Batch12Support.assertReadDenied("a01.c2.cost") { bundle.lanBusiness.read(credsB, costReq) }
                exchange.putText("c2.a01.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runA02(role: String, bundle: Batch12Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitRetail(exchange)
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val password = if (role == "client1") Batch12Support.CASHIER_A_PASSWORD else Batch12Support.CASHIER_B_PASSWORD
        val expectedActor = DomainId(if (role == "client1") fx.actorA else fx.actorB)

        // 1. Sign in via genuine LocalEndpointBranchGateway (durably retains credentials in encrypted custody
        //    AND performs fresh Master Current check before publishing interactive BranchUiSession).
        val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            checkNotNull(bundle.gateway).signIn(login, password.toCharArray(), false),
            "Gateway sign-in failed for $login",
        )
        val uiSession = signedIn.session
        assertEquals(bundle.scope.branchId, uiSession.display.branchId)
        assertEquals(expectedActor, uiSession.display.actorId)
        assertIs<LocalSessionCheckResult.Current>(uiSession.current())

        // 2. Verify simultaneous active session barrier: both C1 and C2 hold independent live sessions.
        exchange.putText("$role.a02.signed-in", "${uiSession.display.actorId.value}:${bundle.deviceId.value}")
        val otherRole = if (role == "client1") "client2" else "client1"
        val otherParts = exchange.awaitText("$otherRole.a02.signed-in").split(":")
        assertNotEquals<String>(uiSession.display.actorId.value, otherParts[0], "C1 and C2 must hold distinct actor sessions")
        assertNotEquals<String>(bundle.deviceId.value, otherParts[1], "C1 and C2 must hold distinct device identities")

        // 3. Sign out gateway and test direct session + spoofed connectionId + wrong credential owner + concurrent orders.
        assertEquals(LocalSessionEndResult.REVOKED, uiSession.logout())
        uiSession.close()
        val (creds, tokens) = Batch12Support.signInDirect(bundle.lanBusiness, login, password)
        try {
            val view = assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(creds)).view
            assertEquals(expectedActor, view.actorId)
            assertEquals(bundle.scope, view.scope)
            assertEquals(bundle.deviceId, view.deviceId)

            // Share sessionId & access token bytes (hex) across exchange to prove distinct session IDs and wrong-owner refusal.
            val tokenHex = tokens.access.useBytes { bytes -> bytes.joinToString("") { "%02x".format(it) } }
            exchange.putText("$role.a02.session-id", view.sessionId.value)
            exchange.putText("$role.a02.token-hex", tokenHex)

            val otherSessionId = exchange.awaitText("$otherRole.a02.session-id")
            assertNotEquals(view.sessionId.value, otherSessionId, "Simultaneous sessions must have distinct session IDs")

            // Wrong credential owner: presenting other device's authentic token on THIS connection MUST fail closed!
            val otherTokenHex = exchange.awaitText("$otherRole.a02.token-hex")
            val otherTokenBytes = ByteArray(otherTokenHex.length / 2) { idx ->
                otherTokenHex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
            val stolenCred = OpaqueCredential(otherTokenBytes)
            assertEquals(LocalSessionViewResult.Denied, bundle.lanBusiness.current(LocalGatewayCredentials(bundle.lanBusiness.connectionId, stolenCred)))
            Batch12Support.assertReadDenied("a02.stolen.stock") {
                bundle.lanBusiness.read(LocalGatewayCredentials(bundle.lanBusiness.connectionId, stolenCred), LocalStockCommands.quantities(DomainId(fx.skuA)))
            }
            stolenCred.destroy()

            // Caller-supplied spoofed connectionId MUST fail closed!
            val spoofedCurrent = bundle.lanBusiness.current(LocalGatewayCredentials(Batch12Support.id(), tokens.access))
            assertTrue(
                spoofedCurrent == LocalSessionViewResult.Denied || spoofedCurrent == LocalSessionViewResult.Unavailable,
                "Spoofed connectionId must fail closed, got $spoofedCurrent",
            )

            // Perform own permitted workflow concurrently while the other employee remains connected.
            val myOrderId = Batch12Support.id()
            Batch12Support.committed(bundle.lanBusiness.execute(creds, createOrderReq(Batch12Support.op(), myOrderId, fx)))
            exchange.putText("$role.a02.order-id", myOrderId.value)
            val otherOrderId = DomainId(exchange.awaitText("$otherRole.a02.order-id"))

            // Own order readable; other employee's order denied/hidden (OWN_ONLY).
            Batch12Support.assertOrderPresent(bundle.lanBusiness.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(myOrderId))), myOrderId, "a02.ownOrder")
            Batch12Support.assertOrderHidden(
                bundle.lanBusiness.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(otherOrderId))),
                "$login must NOT read $otherRole's private order",
            )
            exchange.putText("$role.a02.done", "ok")
        } finally {
            runCatching { bundle.lanBusiness.logout(creds) }
            tokens.destroy()
        }
    }

    private suspend fun runA03(role: String, root: Path, bundle: Batch12Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitRetail(exchange)
        if (role == "client1") {
            val (credsL1, tokensL1) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD)
            val l1SessionId = tokensL1.view.sessionId
            val l1ConnId = bundle.lanBusiness.connectionId
            val orderId = Batch12Support.id()
            val opId = Batch12Support.op()
            val req = createOrderReq(opId, orderId, fx)
            val reqDigest = semanticDigest(bundle.scope, DomainId(fx.actorA), req.command, req.payload)
            exchange.putText("c1.a03.order-id", orderId.value)

            // Hold Master's reply on L1, then close/retire physical connection L1 mid-flight.
            exchange.putText("c1.a03.ready-for-l1-hold", "ok")
            exchange.awaitText("master.a03.hold-armed")
            val l1ExecJob = CoroutineScope(Dispatchers.Default).async {
                runCatching { bundle.lanBusiness.execute(credsL1, req) }
            }
            exchange.awaitText("master.a03.reply-held")
            bundle.rpc.close()
            assertFalse(bundle.lanBusiness.isCurrent(), "Retired L1 directory must not remain current")
            val retiredProbe = runCatching { bundle.lanBusiness.current(credsL1) }
            assertTrue(
                retiredProbe.isFailure || retiredProbe.getOrNull() != LocalSessionViewResult.Current(tokensL1.view),
                "Retired L1 handle must fail closed, got $retiredProbe",
            )
            exchange.putText("c1.a03.l1-closed", "ok")
            val l1ExecResult = withTimeout(15_000L) { l1ExecJob.await() }
            assertFalse(
                l1ExecResult.getOrNull() is MutationReply.Recorded,
                "Delayed L1 reply must never deliver Recorded through retired L1 handle, got $l1ExecResult",
            )

            // Reopen same-key successor physical connection L2 in same process.
            val l1AccessCopy = credsL1.bearer.useBytes { OpaqueCredential(it) }
            tokensL1.destroy()
            bundle.close()

            val bundleL2 = Batch12Support.openClientBundle("LAN-A03", role, "l2", root, exchange)
            try {
                val l2ConnId = bundleL2.lanBusiness.connectionId
                assertNotEquals(l1ConnId, l2ConnId, "Successor physical connection L2 must have a fresh connectionId")

                // Attempting to adopt L1's old connectionId on L2 MUST fail closed across both current and read!
                val adoptOldConn = bundleL2.lanBusiness.current(LocalGatewayCredentials(l1ConnId, l1AccessCopy))
                assertTrue(
                    adoptOldConn == LocalSessionViewResult.Denied || adoptOldConn == LocalSessionViewResult.Unavailable,
                    "L1 connectionId adoption on current() must fail closed, got $adoptOldConn",
                )
                Batch12Support.assertReadDenied("a03.adopt-l1-conn-id-on-l2") {
                    bundleL2.lanBusiness.read(LocalGatewayCredentials(l1ConnId, l1AccessCopy), LocalStockCommands.quantities(DomainId(fx.skuA)))
                }

                // Fresh authentication on L2 issues a distinct sessionId, supersedes/revokes L1's bearer on L2, and recovers exact durable opId via lookup (zero duplicate!).
                val (credsL2, tokensL2) = Batch12Support.signInDirect(bundleL2.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD, explicitDeviceMove = true)
                try {
                    assertNotEquals(l1SessionId, tokensL2.view.sessionId, "Fresh L2 auth must issue a distinct sessionId")
                    assertEquals(LocalSessionViewResult.Denied, bundleL2.lanBusiness.current(LocalGatewayCredentials(l2ConnId, l1AccessCopy)))
                    Batch12Support.assertReadDenied("a03.post-relogin.l1-token-on-l2") {
                        bundleL2.lanBusiness.read(LocalGatewayCredentials(l2ConnId, l1AccessCopy), LocalStockCommands.quantities(DomainId(fx.skuA)))
                    }
                    l1AccessCopy.destroy()

                    val found = assertIs<LookupReply.Found>(
                        bundleL2.lanBusiness.lookup(
                            credsL2,
                            OperationIdentity(bundleL2.scope.branchId, opId, DomainId(fx.actorA), 1, reqDigest.value),
                        ),
                        "Fresh L2 auth must recover committed L1 original operation via lookup",
                    )
                    assertTrue(found.result.committed)
                    Batch12Support.assertOrderPresent(bundleL2.lanBusiness.read(credsL2, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId))), orderId, "a03.l2.order")
                } finally {
                    runCatching { bundleL2.lanBusiness.logout(credsL2) }
                    tokensL2.destroy()
                }
            } finally {
                bundleL2.close()
            }
            exchange.putText("c1.a03.done", "ok")
        } else {
            // C2 stays continuously connected and unaffected by L1 teardown/cleanup.
            val (credsB, tokensB) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch12Support.CASHIER_B_PASSWORD)
            try {
                exchange.putText("c2.a03.ready", "ok")
                exchange.awaitText("c1.a03.done")
                assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(credsB))
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsB, LocalStockCommands.quantities(DomainId(fx.skuA))))
                exchange.putText("c2.a03.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runA04(role: String, root: Path, bundle: Batch12Support.ClientBundle, exchange: LanFixtureExchange) {
        suspend fun tryLogin(client: com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient, password: String): LocalAuthenticationResult {
            val pw = password.toCharArray()
            return try {
                client.signIn(client.connectionId, LocalLoginIdentifier("cashier.a"), pw, false)
            } finally {
                pw.fill('\u0000')
            }
        }
        if (role == "client1") {
            // Failure #1 (freeFailures=1 -> 0 ms delay)
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), tryLogin(bundle.lanBusiness, "Wrong#1"))
            // Failure #2 immediately (no sleep! proves 0 ms after failure #1; imposes 5000 ms delay)
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), tryLogin(bundle.lanBusiness, "Wrong#2"))
            // Probe immediately BEFORE 5000 ms deadline even with CORRECT password -> THROTTLED!
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.THROTTLED), tryLogin(bundle.lanBusiness, Batch12Support.CASHIER_A_PASSWORD))
            // Wait past 5000 ms -> Failure #3 (imposes 10000 ms delay)
            delay(5_250L)
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), tryLogin(bundle.lanBusiness, "Wrong#3"))
            // Probe past 5000 ms (before 10000 ms) -> STILL THROTTLED!
            delay(5_250L)
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.THROTTLED), tryLogin(bundle.lanBusiness, Batch12Support.CASHIER_A_PASSWORD))
            delay(5_100L)
            // Failure #4 -> imposes 20000 ms cap delay; cold-restart Master immediately after!
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), tryLogin(bundle.lanBusiness, "Wrong#4"))
            val f4DoneMs = System.currentTimeMillis()
            exchange.putText("c1.a04.after-4-failures", f4DoneMs.toString())

            bundle.close()
            val portKey = exchange.awaitText("master.a04.restarted")
            // Wait for C2 to verify throttle persistence across cold restart + device switch and execute failure #5.
            val f5DoneMs = exchange.awaitText("c2.a04.after-5-failures").toLong()

            // Reconnect C1 on restarted Master -> probe before 20000 ms cap -> THROTTLED, then wait past cap & sign in!
            val b2 = Batch12Support.openClientBundle("LAN-A04", role, "after-restart", root, exchange, portKey = portKey)
            try {
                assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.THROTTLED), tryLogin(b2.lanBusiness, Batch12Support.CASHIER_A_PASSWORD))
                val waitAfterF5 = maxOf(500L, 20_500L - (System.currentTimeMillis() - f5DoneMs))
                delay(waitAfterF5)
                val ok = assertIs<LocalAuthenticationResult.Authenticated>(tryLogin(b2.lanBusiness, Batch12Support.CASHIER_A_PASSWORD))
                assertEquals(LocalSignOutResult.Revoked, b2.lanBusiness.logout(LocalGatewayCredentials(b2.lanBusiness.connectionId, ok.tokens.access)))
                ok.tokens.destroy()

                // Verify throttle cleared cleanly: immediate wrong attempt returns AUTHENTICATION_REFUSED (not THROTTLED).
                assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), tryLogin(b2.lanBusiness, "Wrong#Reset"))
                exchange.putText("c1.a04.done", "ok")
            } finally {
                b2.close()
            }
        } else {
            // C2 waits for Master cold restart after C1's 4th failure, then connects on restarted Master.
            val f4DoneMs = exchange.awaitText("c1.a04.after-4-failures").toLong()
            val portKey = exchange.awaitText("master.a04.restarted")
            bundle.close()
            val b2 = Batch12Support.openClientBundle("LAN-A04", role, "after-restart", root, exchange, portKey = portKey)
            try {
                // Immediately after cold restart on DIFFERENT device C2: MUST STILL BE THROTTLED (20000 ms delay preserved)!
                assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.THROTTLED), tryLogin(b2.lanBusiness, Batch12Support.CASHIER_A_PASSWORD))
                val waitAfterF4 = maxOf(500L, 20_500L - (System.currentTimeMillis() - f4DoneMs))
                delay(waitAfterF4)
                // Failure #5 on C2 -> capped at 20000 ms delay!
                assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), tryLogin(b2.lanBusiness, "Wrong#5"))
                val f5DoneMs = System.currentTimeMillis()
                exchange.putText("c2.a04.after-5-failures", f5DoneMs.toString())
                exchange.awaitText("c1.a04.done")
                exchange.putText("c2.a04.done", "ok")
            } finally {
                b2.close()
            }
        }
    }
}
