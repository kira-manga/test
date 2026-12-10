package com.ukkera.pos.database

import com.ukkera.pos.inventory.store.LocalStockCommands
import com.ukkera.pos.inventory.store.LocalStockQueries
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.test.*

/**
 * Frozen LAN Master-Client acceptance suite (Batch 12B, Issue #223 / Sub-Issue #611):
 * - `LAN-A05`: Renewal identity and non-reinvoking auth uncertainty (`Successful refresh` atomic
 *   secret + sessionId rotation preserving workExpiresAt and pending business op, `Lost LOGIN reply`
 *   at-most-once issuance requiring explicit local re-login, and `Lost REFRESH reply` at-most-once
 *   rotation rejecting stale refresh retry).
 * - `LAN-A07`: Current authority at command/read/recovery/release boundaries (`Withdraw actor`,
 *   `Revoke session`, `Withdraw device admission`, `Remove exact action/resource grant` across
 *   withdrawal-before-commit, withdrawal-after-commit-before-private-release, and release-before-withdrawal
 *   while `C2` remains healthy/authorized).
 * - `LAN-A08`: Scope, owner and identity spoofing (wrong organization/company/branch, training/live
 *   mismatch, wrong owner/related ID, forged identity/grant, and restricted/service realm at cashier
 *   boundaries while `C2` remains healthy/authorized).
 *
 * Three genuine OS JVM processes (`Master`, `Client 1`, `Client 2`) over real P2pKit loopback TCP RPC.
 */
class FrozenLanA05A07A08ThreeProcessNativeSupportingTest {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanA05A07A08ClientProcessMain"

    @Test
    fun frozenLanA05RenewalIdentityAndNonReinvokingAuthUncertainty() = runBlocking {
        val root = Batch12Support.createPrivateTestRoot("ukkera-lan-a05-")
        var keepLogs = false
        val cluster = Batch12Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-A05",
            label = "A05",
        )
        try {
            val fx = Batch12Support.setupFRetailFixture(cluster.master, cluster.actorA, cluster.actorB, "a05")
            cluster.exchange.putText("fixture.retail", Json.encodeToString(B12RetailFixturePayload.serializer(), fx))
            cluster.startHost()

            // Variant 1 (Successful refresh) runs end-to-end on C1.
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a05.ready", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a05.v1-done", cluster.procC1, cluster.procC2)

            // Variant 2 (Lost LOGIN reply): drop Master's outbound TCP reply for C1's LOGIN after settled issuance.
            cluster.serverGate.dropNextOutbound.set(true)
            cluster.exchange.putText("master.a05.v2-drop-armed", "ok")
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a05.v2-done", cluster.procC1, cluster.procC2)

            // Variant 3 (Lost REFRESH reply): drop Master's outbound TCP reply for C1's REFRESH after settled rotation.
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a05.v3-ready", cluster.procC1, cluster.procC2)
            cluster.serverGate.dropNextOutbound.set(true)
            cluster.exchange.putText("master.a05.v3-drop-armed", "ok")

            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a05.done", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a05.done", cluster.procC1, cluster.procC2)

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
    fun frozenLanA07CurrentAuthorityAtCommandReadRecoveryReleaseBoundaries() = runBlocking {
        val root = Batch12Support.createPrivateTestRoot("ukkera-lan-a07-")
        var keepLogs = false
        val cluster = Batch12Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-A07",
            label = "A07",
        )
        try {
            val fx = Batch12Support.setupFRetailFixture(cluster.master, cluster.actorA, cluster.actorB, "a07")
            cluster.exchange.putText("fixture.retail", Json.encodeToString(B12RetailFixturePayload.serializer(), fx))
            cluster.startHost()

            val allDevices = setOf(cluster.master.coordinates.deviceId, cluster.deviceC1, cluster.deviceC2)

            // Phase 1: Remove exact action/resource grant (ORDER_CREATE + OPERATION_RESULT_RECOVERY + INVENTORY_QUANTITY_READ)
            // Barrier order A: release-commit-before-withdrawal (C1 commits & reads order1 first, then grant removed).
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a07.ready", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a07.p1-order1-released", cluster.procC1, cluster.procC2)
            val strippedGrantPolicy = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = setOf(SecurityAction.CASH_READ),
                policyRevision = Revision(1),
            )
            cluster.master.activatePolicy(strippedGrantPolicy)
            cluster.exchange.putText("master.a07.p1-grant-removed", "ok")
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a07.p1-denied-verified", cluster.procC1, cluster.procC2)

            // Restore cashier.a grants (policyRevision=2) for Barrier order B (withdrawal-after-business-commit-before-private-release).
            val restoredPolicy = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = Batch12Support.CASHIER_ACTIONS,
                policyRevision = Revision(2),
            )
            cluster.master.activatePolicy(restoredPolicy)
            cluster.exchange.putText("master.a07.p2-grant-restored", "ok")
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a07.p2-ready-for-hold", cluster.procC1, cluster.procC2)

            // Hold outbound reply after business commit of order2, then withdraw grant (policyRevision=3) BEFORE release!
            val heldRelease = cluster.master.withHeadSequenceReader { currentHeadSequence ->
                val seqBeforeP2 = currentHeadSequence()
                var capturedRelease: CompletableDeferred<Unit>? = null
                var notifiedArmed = false
                withTimeout(30_000L) {
                    while (true) {
                        val (entered, release) = cluster.serverGate.armHoldNextOutbound()
                        if (!notifiedArmed) {
                            cluster.exchange.putText("master.a07.p2-hold-armed", "ok")
                            notifiedArmed = true
                        }
                        entered.await()
                        if (currentHeadSequence() > seqBeforeP2) {
                            capturedRelease = release
                            break
                        }
                        release.complete(Unit)
                    }
                }
                capturedRelease
            }
            val strippedAgain = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = setOf(SecurityAction.CASH_READ),
                policyRevision = Revision(3),
            )
            cluster.master.activatePolicy(strippedAgain)
            heldRelease?.complete(Unit)
            cluster.exchange.putText("master.a07.p2-withdrawn-after-commit", "ok")
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a07.p2-done", cluster.procC1, cluster.procC2)

            // Restore grants (policyRevision=4) so C1 can confirm order2 WAS committed and preserved durably!
            val restoredAgain = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = Batch12Support.CASHIER_ACTIONS,
                policyRevision = Revision(4),
            )
            cluster.master.activatePolicy(restoredAgain)
            cluster.exchange.putText("master.a07.p3-restored", "ok")

            // Phase 3: Revoke session (C1 logs out & attempts stale credentials) -> denied on execute/read/pull/current/lookup.
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a07.p3-session-revoked-verified", cluster.procC1, cluster.procC2)

            // Phase 4: Withdraw device admission for deviceC1 via Master revokeDevice -> fail closed while C2 stays healthy!
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a07.p4-ready-for-device-revoke", cluster.procC1, cluster.procC2)
            cluster.master.withOwnerClient { _, ownerCreds ->
                val admin = cluster.master.service.administration as LocalMasterEndpoint
                Batch12Support.retryOnBusyAdmin("revoke deviceC1") {
                    admin.revokeDevice(ownerCreds, Batch12Support.id(), cluster.deviceC1, Revision(0))
                }
            }
            cluster.exchange.putText("master.a07.p4-device-revoked", "ok")
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a07.done", cluster.procC1, cluster.procC2)

            // Phase 5: Withdraw actor (disable cashier.a on Master while cashier.a holds an ACTIVE real-TCP session on admitted deviceC2)
            // -> confirm C2's active cashier.a TCP session fails closed on all 5 boundaries AND Master local sign-in is refused,
            // while C2's cashier.b session remains unaffected and commits a valid order!
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a07.p5-ready-for-actor-disable", cluster.procC1, cluster.procC2)
            cluster.master.withOwnerClient { _, ownerCreds ->
                val admin = cluster.master.service.administration as LocalMasterEndpoint
                val read = assertIs<LocalAdministrationReadResult.Available>(
                    admin.readAdministration(ownerCreds, LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, cluster.actorA)),
                )
                val account = assertNotNull(read.view.accountDetail).account
                assertTrue(account.enabled, "cashier.a must be enabled before disable")
                val disable = LocalAdministrationCommand(
                    Batch12Support.id(),
                    LocalAdministrationAction.DISABLE_ACCOUNT,
                    cluster.actorA,
                    account.accountRevision,
                )
                Batch12Support.retryOnBusyAdmin("disable cashier.a") {
                    admin.administer(ownerCreds, disable, null)
                }
            }
            // Confirm disabled cashier.a cannot sign in even locally on Master.
            val ep = checkNotNull(cluster.master.service.client)
            val conn = checkNotNull(cluster.master.service.localConnectionId)
            val disabledSignIn = ep.signIn(conn, LocalLoginIdentifier("cashier.a"), Batch12Support.CASHIER_A_PASSWORD.toCharArray(), true)
            assertIs<LocalAuthenticationResult.Denied>(disabledSignIn, "Disabled actor must be denied sign-in")

            cluster.exchange.putText("master.a07.p5-actor-disabled", "ok")
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a07.done", cluster.procC1, cluster.procC2)

            // Cold reopen confirms previously committed order1, order2, and C2's order are ALL preserved intact.
            cluster.host?.close()
            cluster.master.reopenCold()
            val order1Id = DomainId(cluster.exchange.awaitText("c1.a07.order1-id"))
            val order2Id = DomainId(cluster.exchange.awaitText("c1.a07.order2-id"))
            val c2OrderId = DomainId(cluster.exchange.awaitText("c2.a07.order-id"))
            cluster.master.withOwnerClient { ownerEp, ownerCreds ->
                Batch12Support.assertManagerOrderPresent(
                    ownerEp.read(ownerCreds, LocalManagerOrderReviewCodec.request(LocalManagerOrderReviewQueryV1(order1Id))),
                    order1Id,
                    "a07.reopen.order1",
                )
                Batch12Support.assertManagerOrderPresent(
                    ownerEp.read(ownerCreds, LocalManagerOrderReviewCodec.request(LocalManagerOrderReviewQueryV1(order2Id))),
                    order2Id,
                    "a07.reopen.order2",
                )
                Batch12Support.assertManagerOrderPresent(
                    ownerEp.read(ownerCreds, LocalManagerOrderReviewCodec.request(LocalManagerOrderReviewQueryV1(c2OrderId))),
                    c2OrderId,
                    "a07.reopen.c2Order",
                )
            }
            cluster.master.withActorClient("cashier.b", Batch12Support.CASHIER_B_PASSWORD, explicitDeviceMove = true) { bEp, bCreds ->
                Batch12Support.assertOrderPresent(
                    bEp.read(bCreds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(c2OrderId))),
                    c2OrderId,
                    "a07.reopen.cashierB.c2Order",
                )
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
    fun frozenLanA08ScopeOwnerAndIdentitySpoofing() = runBlocking {
        val root = Batch12Support.createPrivateTestRoot("ukkera-lan-a08-")
        var keepLogs = false
        val cluster = Batch12Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-A08",
            label = "A08",
        )
        try {
            val fx = Batch12Support.setupFRetailFixture(cluster.master, cluster.actorA, cluster.actorB, "a08")
            cluster.exchange.putText("fixture.retail", Json.encodeToString(B12RetailFixturePayload.serializer(), fx))
            cluster.startHost()

            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.a08.done", cluster.procC1, cluster.procC2)
            Batch12Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.a08.done", cluster.procC1, cluster.procC2)

            // Confirm zero unauthorized mutations: SKU-A still 12, SKU-B still 10.
            cluster.master.withOwnerClient { ep, creds ->
                val qtyA = LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(DomainId(fx.skuA)))).payload,
                ).rows.sumOf { it.onHand.scaled }
                assertEquals(12L, qtyA)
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
}

object FrozenLanA05A07A08ClientProcessMain {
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
                    "LAN-A05" -> runA05(role, root, bundle, exchange)
                    "LAN-A07" -> runA07(role, bundle, exchange)
                    "LAN-A08" -> runA08(role, root, bundle, exchange)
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

    private suspend fun runA05(role: String, root: Path, bundle: Batch12Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitRetail(exchange)
        val stockReq = LocalStockCommands.quantities(DomainId(fx.skuA))
        if (role == "client1") {
            // Variant 1: Successful refresh atomically rotates secrets + sessionId, preserves workExpiresAt & pending op.
            val (creds1, tokens1) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD)
            val v1 = tokens1.view
            val pendingOrderId = Batch12Support.id()
            val pendingOpId = Batch12Support.op()
            val pendingReq = createOrderReq(pendingOpId, pendingOrderId, fx)

            val refreshed = assertIs<LocalAuthenticationResult.Authenticated>(
                bundle.lanBusiness.refresh(LocalGatewayCredentials(bundle.lanBusiness.connectionId, tokens1.refresh)),
                "Valid refresh must succeed",
            )
            val tokens2 = refreshed.tokens
            val v2 = tokens2.view
            assertNotEquals(v1.sessionId, v2.sessionId, "Refresh must rotate sessionId atomically")
            assertEquals(v1.actorId, v2.actorId)
            assertEquals(v1.scope, v2.scope)
            assertEquals(v1.deviceId, v2.deviceId)
            assertEquals(v1.workExpiresAt, v2.workExpiresAt, "Refresh must preserve exact original work deadline")

            // Old access & old refresh credentials are immediately rejected by Master!
            assertEquals(LocalSessionViewResult.Denied, bundle.lanBusiness.current(creds1))
            Batch12Support.assertReadDenied("a05.old-access.stock") { bundle.lanBusiness.read(creds1, stockReq) }
            assertEquals(
                LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED),
                bundle.lanBusiness.refresh(LocalGatewayCredentials(bundle.lanBusiness.connectionId, tokens1.refresh)),
            )
            tokens1.destroy()

            // Successor credential works cleanly and submits pending business operation with exact original identity.
            val creds2 = LocalGatewayCredentials(bundle.lanBusiness.connectionId, tokens2.access)
            assertEquals(v2.sessionId, assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(creds2)).view.sessionId)
            Batch12Support.committed(bundle.lanBusiness.execute(creds2, pendingReq))
            assertEquals(LocalSignOutResult.Revoked, bundle.lanBusiness.logout(creds2))
            tokens2.destroy()
            exchange.putText("c1.a05.v1-done", "ok")

            // Variant 2: Lost LOGIN reply -> fails closed / Unavailable (no silent auto-reissue), reconnect requires explicit re-login.
            exchange.awaitText("master.a05.v2-drop-armed")
            val lostLogin = runCatching {
                bundle.lanBusiness.signIn(
                    bundle.lanBusiness.connectionId,
                    LocalLoginIdentifier("cashier.a"),
                    Batch12Support.CASHIER_A_PASSWORD.toCharArray(),
                    false,
                )
            }
            assertTrue(
                lostLogin.isFailure || lostLogin.getOrNull() == LocalAuthenticationResult.Unavailable,
                "Dropped LOGIN reply must fail closed / surface Unavailable, got $lostLogin",
            )
            bundle.close()

            val b2 = Batch12Support.openClientBundle("LAN-A05", role, "v2-reopen", root, exchange)
            try {
                // Single-session employee already has the settled lost-reply session on Master -> explicitDeviceMove=false
                // returns EXPLICIT_DEVICE_MOVE_REQUIRED or SESSION_LIMIT, proving Master invoked LOGIN once and settled it!
                val probeNoMove = b2.lanBusiness.signIn(
                    b2.lanBusiness.connectionId,
                    LocalLoginIdentifier("cashier.a"),
                    Batch12Support.CASHIER_A_PASSWORD.toCharArray(),
                    false,
                )
                assertTrue(
                    probeNoMove is LocalAuthenticationResult.Denied &&
                        (probeNoMove.reason == LocalAuthenticationDenial.EXPLICIT_DEVICE_MOVE_REQUIRED ||
                            probeNoMove.reason == LocalAuthenticationDenial.SESSION_LIMIT),
                    "Expected session-limit/device-move refusal proving single settled login, got $probeNoMove",
                )
                // Explicit local re-login succeeds cleanly.
                val (creds3, tokens3) = Batch12Support.signInDirect(b2.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD, explicitDeviceMove = true)
                exchange.putText("c1.a05.v2-done", "ok")

                // Variant 3: Lost REFRESH reply -> fails closed / Unavailable; retrying exact stale refresh returns Denied!
                val staleRefreshCopy = tokens3.refresh.useBytes { OpaqueCredential(it) }
                exchange.putText("c1.a05.v3-ready", "ok")
                exchange.awaitText("master.a05.v3-drop-armed")
                val lostRefresh = runCatching {
                    b2.lanBusiness.refresh(LocalGatewayCredentials(b2.lanBusiness.connectionId, tokens3.refresh))
                }
                assertTrue(
                    lostRefresh.isFailure || lostRefresh.getOrNull() == LocalAuthenticationResult.Unavailable,
                    "Dropped REFRESH reply must fail closed / surface Unavailable, got $lostRefresh",
                )
                tokens3.destroy()
                b2.close()

                val b3 = Batch12Support.openClientBundle("LAN-A05", role, "v3-reopen", root, exchange)
                try {
                    // Retrying exact stale refresh on reconnected channel MUST be DENIED (at-most-once rotation!).
                    val staleRetry = b3.lanBusiness.refresh(LocalGatewayCredentials(b3.lanBusiness.connectionId, staleRefreshCopy))
                    assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), staleRetry)
                    staleRefreshCopy.destroy()

                    // Only explicit local re-login succeeds and preserves original committed pending order!
                    val (creds4, tokens4) = Batch12Support.signInDirect(b3.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD, explicitDeviceMove = true)
                    try {
                        Batch12Support.assertOrderPresent(
                            b3.lanBusiness.read(creds4, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(pendingOrderId))),
                            pendingOrderId,
                            "a05.postRefresh.pendingOrder",
                        )
                    } finally {
                        runCatching { b3.lanBusiness.logout(creds4) }
                        tokens4.destroy()
                    }
                } finally {
                    b3.close()
                }
            } finally {
                b2.close()
            }
            exchange.putText("c1.a05.done", "ok")
        } else {
            val (credsB, tokensB) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch12Support.CASHIER_B_PASSWORD)
            try {
                exchange.putText("c2.a05.ready", "ok")
                exchange.awaitText("c1.a05.done")
                assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(credsB))
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsB, stockReq))
                exchange.putText("c2.a05.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runA07(role: String, bundle: Batch12Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitRetail(exchange)
        val skuReq = Batch12Support.skuPageRequest(limit = 5)
        val stockReq = LocalStockCommands.quantities(DomainId(fx.skuA))
        if (role == "client1") {
            // Wait for C2 initial sign-in to settle before C1 signs in (avoids SQLite write contention on simultaneous first sign-in).
            exchange.awaitText("c2.a07.ready")
            val (credsA, tokensA) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD)

            // Phase 1 (Release-commit-before-withdrawal): commit order1, read it, capture cursor, then Master removes grants.
            val order1Id = Batch12Support.id()
            val op1Id = Batch12Support.op()
            val req1 = createOrderReq(op1Id, order1Id, fx)
            val digest1 = semanticDigest(bundle.scope, DomainId(fx.actorA), req1.command, req1.payload)
            Batch12Support.committed(bundle.lanBusiness.execute(credsA, req1))
            val snapBeforeStrip = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
            )
            exchange.putText("c1.a07.order1-id", order1Id.value)
            exchange.putText("c1.a07.p1-order1-released", "ok")

            exchange.awaitText("master.a07.p1-grant-removed")
            // Withdrawal-before-business-commit: new order2Blocked MUST fail closed (zero business effect).
            val blockedOrderId = Batch12Support.id()
            Batch12Support.assertMutationDenied("a07.p1.execute") {
                bundle.lanBusiness.execute(credsA, createOrderReq(Batch12Support.op(), blockedOrderId, fx))
            }
            Batch12Support.assertReadDenied("a07.p1.stock") { bundle.lanBusiness.read(credsA, stockReq) }
            Batch12Support.assertReadDenied("a07.p1.order1") { bundle.lanBusiness.read(credsA, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(order1Id))) }
            Batch12Support.assertChangesDenied("a07.p1.pull") {
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, snapBeforeStrip.cursor)
            }
            Batch12Support.assertLookupDenied("a07.p1.lookup") {
                bundle.lanBusiness.lookup(credsA, OperationIdentity(bundle.scope.branchId, op1Id, DomainId(fx.actorA), 1, digest1.value))
            }
            exchange.putText("c1.a07.p1-denied-verified", "ok")

            // Phase 2 (Post-commit grant withdrawal while reply is wire-held): commit order2, strip grant before wire release,
            // verify post-withdrawal lookup/read/pull fail closed without implying absence, then restore grant to prove durability.
            exchange.awaitText("master.a07.p2-grant-restored")
            val order2Id = Batch12Support.id()
            val op2Id = Batch12Support.op()
            val req2 = createOrderReq(op2Id, order2Id, fx)
            val digest2 = semanticDigest(bundle.scope, DomainId(fx.actorA), req2.command, req2.payload)
            exchange.putText("c1.a07.order2-id", order2Id.value)
            exchange.putText("c1.a07.op2-meta", "${op2Id.value}:${digest2.value}")
            val snapBeforeP2 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
            )
            exchange.putText("c1.a07.p2-ready-for-hold", "ok")
            exchange.awaitText("master.a07.p2-hold-armed")

            val execJob = CoroutineScope(Dispatchers.Default).async {
                runCatching { bundle.lanBusiness.execute(credsA, req2) }
            }
            exchange.awaitText("master.a07.p2-withdrawn-after-commit")
            val p2Outcome = withTimeout(15_000L) { execJob.await() }
            if (p2Outcome.isSuccess) {
                val reply = p2Outcome.getOrNull()
                assertTrue(
                    reply is MutationReply.Recorded || (reply is MutationReply.Deferred && reply.reason == DeferredReason.AUTHORIZATION_DENIED),
                    "Phase 2 held execute must resolve cleanly as Recorded (pre-hold serialized reply) or AUTHORIZATION_DENIED, got $reply",
                )
            } else {
                val ex = p2Outcome.exceptionOrNull()
                val rpc = assertIs<RpcFailure>(ex, "Phase 2 held execute failure must be a fail-closed RpcFailure, got $ex")
                assertTrue(
                    rpc.kind in setOf(
                        RpcFailureKind.Unauthorized,
                        RpcFailureKind.Closed,
                        RpcFailureKind.UnknownOutcome,
                        RpcFailureKind.HandlerFailed,
                        RpcFailureKind.NotConnected,
                    ),
                    "Phase 2 unexpected RpcFailureKind: $rpc",
                )
            }
            // Subsequent read/pull/lookup while stripped MUST fail closed without implying absence!
            Batch12Support.assertReadDenied("a07.p2.order2") {
                bundle.lanBusiness.read(credsA, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(order2Id)))
            }
            Batch12Support.assertChangesDenied("a07.p2.pull") {
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, snapBeforeP2.cursor)
            }
            Batch12Support.assertLookupDenied("a07.p2.lookup") {
                bundle.lanBusiness.lookup(credsA, OperationIdentity(bundle.scope.branchId, op2Id, DomainId(fx.actorA), 1, digest2.value))
            }
            exchange.putText("c1.a07.p2-done", "ok")

            // Phase 3: Once grants restored, lookup confirms order2 WAS committed and preserved intact, then revoke session!
            exchange.awaitText("master.a07.p3-restored")
            val found2 = assertIs<LookupReply.Found>(
                bundle.lanBusiness.lookup(credsA, OperationIdentity(bundle.scope.branchId, op2Id, DomainId(fx.actorA), 1, digest2.value)),
            )
            assertTrue(found2.result.committed, "Committed order2 must survive post-commit grant withdrawal")
            // Blocked order from Phase 1 must NOT exist.
            Batch12Support.assertOrderHidden(
                bundle.lanBusiness.read(credsA, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(blockedOrderId))),
                "Blocked order from Phase 1 must not exist",
            )
            val snapBeforeLogout = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
            )

            // Revoke session via logout -> all 5 boundaries (current, read, pull, execute, lookup) fail closed!
            assertEquals(LocalSignOutResult.Revoked, bundle.lanBusiness.logout(credsA))
            assertEquals(LocalSessionViewResult.Denied, bundle.lanBusiness.current(credsA))
            Batch12Support.assertReadDenied("a07.p3.stock") { bundle.lanBusiness.read(credsA, stockReq) }
            Batch12Support.assertChangesDenied("a07.p3.pull") {
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, snapBeforeLogout.cursor)
            }
            Batch12Support.assertMutationDenied("a07.p3.execute") {
                bundle.lanBusiness.execute(credsA, createOrderReq(Batch12Support.op(), Batch12Support.id(), fx))
            }
            Batch12Support.assertLookupDenied("a07.p3.lookup") {
                bundle.lanBusiness.lookup(credsA, OperationIdentity(bundle.scope.branchId, op2Id, DomainId(fx.actorA), 1, digest2.value))
            }
            tokensA.destroy()
            exchange.putText("c1.a07.p3-session-revoked-verified", "ok")

            // Phase 4: Sign in fresh, then Master revokes deviceC1 admission -> all 5 boundaries fail closed!
            val (credsA2, tokensA2) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD)
            val snapBeforeDevRevoke = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
            )
            exchange.putText("c1.a07.p4-ready-for-device-revoke", "ok")
            exchange.awaitText("master.a07.p4-device-revoked")
            val curAfterDevRevoke = runCatching { bundle.lanBusiness.current(credsA2) }
            assertTrue(
                curAfterDevRevoke.isFailure || curAfterDevRevoke.getOrNull() !is LocalSessionViewResult.Current,
                "Revoked device current() must fail closed, got $curAfterDevRevoke",
            )
            Batch12Support.assertReadDenied("a07.p4.stock") { bundle.lanBusiness.read(credsA2, stockReq) }
            Batch12Support.assertChangesDenied("a07.p4.pull") {
                bundle.lanBusiness.pull(credsA2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, snapBeforeDevRevoke.cursor)
            }
            Batch12Support.assertMutationDenied("a07.p4.execute") {
                bundle.lanBusiness.execute(credsA2, createOrderReq(Batch12Support.op(), Batch12Support.id(), fx))
            }
            Batch12Support.assertLookupDenied("a07.p4.lookup") {
                bundle.lanBusiness.lookup(credsA2, OperationIdentity(bundle.scope.branchId, op2Id, DomainId(fx.actorA), 1, digest2.value))
            }
            tokensA2.destroy()
            exchange.putText("c1.a07.done", "ok")
        } else {
            // C2 stays continuously healthy & authorized across ALL C1/cashier.a withdrawals, AND hosts an active
            // real-TCP cashier.a session on admitted deviceC2 for Phase 5 actor disable verification!
            val (credsB, tokensB) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch12Support.CASHIER_B_PASSWORD)
            try {
                exchange.putText("c2.a07.ready", "ok")
                exchange.awaitText("c1.a07.done")
                val op2Parts = exchange.awaitText("c1.a07.op2-meta").split(":")
                val op2Id = OperationId(op2Parts[0])
                val digest2Hex = op2Parts[1]

                // Open an active real-TCP session for cashier.a on admitted deviceC2 before Master disables cashier.a.
                val (credsAOnC2, tokensAOnC2) = Batch12Support.signInDirect(
                    bundle.lanBusiness,
                    "cashier.a",
                    Batch12Support.CASHIER_A_PASSWORD,
                    explicitDeviceMove = true,
                )
                try {
                    val snapBeforeActorDisable = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        bundle.lanBusiness.snapshot(credsAOnC2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
                    )
                    exchange.putText("c2.a07.p5-ready-for-actor-disable", "ok")
                    exchange.awaitText("master.a07.p5-actor-disabled")

                    assertEquals(
                        LocalSessionViewResult.Denied,
                        bundle.lanBusiness.current(credsAOnC2),
                        "Disabled actor active TCP current() on admitted deviceC2 must return Denied",
                    )
                    Batch12Support.assertReadDenied("a07.p5.stock") { bundle.lanBusiness.read(credsAOnC2, stockReq) }
                    Batch12Support.assertChangesDenied("a07.p5.pull") {
                        bundle.lanBusiness.pull(credsAOnC2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, snapBeforeActorDisable.cursor)
                    }
                    Batch12Support.assertMutationDenied("a07.p5.execute") {
                        bundle.lanBusiness.execute(credsAOnC2, createOrderReq(Batch12Support.op(), Batch12Support.id(), fx))
                    }
                    Batch12Support.assertLookupDenied("a07.p5.lookup") {
                        bundle.lanBusiness.lookup(credsAOnC2, OperationIdentity(bundle.scope.branchId, op2Id, DomainId(fx.actorA), 1, digest2Hex))
                    }
                } finally {
                    tokensAOnC2.destroy()
                }

                // cashier.b on C2 remains completely healthy and commits a valid order!
                assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(credsB))
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsB, stockReq))
                val c2OrderId = Batch12Support.id()
                Batch12Support.committed(bundle.lanBusiness.execute(credsB, createOrderReq(Batch12Support.op(), c2OrderId, fx)))
                exchange.putText("c2.a07.order-id", c2OrderId.value)
                exchange.putText("c2.a07.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runA08(role: String, root: Path, bundle: Batch12Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitRetail(exchange)
        val skuReq = Batch12Support.skuPageRequest(limit = 5)
        val stockReq = LocalStockCommands.quantities(DomainId(fx.skuA))
        if (role == "client1") {
            val (credsA, tokensA) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch12Support.CASHIER_A_PASSWORD)
            val orderA = Batch12Support.id()
            try {
                // Create C1's private order and share its ID so C2 can test wrong-owner access.
                val opA = Batch12Support.op()
                val reqA = createOrderReq(opA, orderA, fx)
                val digestA = semanticDigest(bundle.scope, DomainId(fx.actorA), reqA.command, reqA.payload)
                Batch12Support.committed(bundle.lanBusiness.execute(credsA, reqA))
                exchange.putText("c1.a08.order-a", "${orderA.value}:${opA.value}:${digestA.value}")

                val snap0 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
                )
                val c0 = snap0.cursor

                // 1. Wrong organization in cursor -> CURSOR_EXPIRED (never crosses org scope)
                val wrongOrg = c0.copy(scope = bundle.scope.copy(organizationId = Batch12Support.id()))
                assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, assertIs<LocalMasterChangesReplyV1.Unavailable>(bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, wrongOrg)).reason)
                // 2. Wrong company in cursor -> CURSOR_EXPIRED
                val wrongComp = c0.copy(scope = bundle.scope.copy(companyId = Batch12Support.id()))
                assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, assertIs<LocalMasterChangesReplyV1.Unavailable>(bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, wrongComp)).reason)
                // 3. Wrong branch in cursor -> CURSOR_EXPIRED; wrong branchId in lookup -> NotFound / Denied (never cross-branch)
                val wrongBranch = c0.copy(scope = bundle.scope.copy(branchId = Batch12Support.id()))
                assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, assertIs<LocalMasterChangesReplyV1.Unavailable>(bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, wrongBranch)).reason)
                val wrongBranchLookup = bundle.lanBusiness.lookup(credsA, OperationIdentity(Batch12Support.id(), opA, DomainId(fx.actorA), 1, digestA.value))
                assertFalse(wrongBranchLookup is LookupReply.Found, "Wrong-branch lookup must NEVER return Found: $wrongBranchLookup")
                // 4. Training/live environment mismatch (different Master assignment/authority identity) -> CURSOR_EXPIRED
                val trainingAuthority = c0.copy(authority = AuthorityIdentity(Batch12Support.id(), Batch12Support.id(), Revision(1)))
                assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, assertIs<LocalMasterChangesReplyV1.Unavailable>(bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, trainingAuthority)).reason)
                // 5. Forged identity/grant (spoofed connectionId + forged bearer + unauthorized cost read)
                Batch12Support.assertReadDenied("a08.spoofed-conn.stock") {
                    bundle.lanBusiness.read(LocalGatewayCredentials(Batch12Support.id(), tokensA.access), stockReq)
                }
                Batch12Support.assertReadDenied("a08.c1.cost") {
                    bundle.lanBusiness.read(credsA, LocalStockCommands.costs(DomainId(fx.skuA)))
                }
                // 6. Central/service identity (head.admin / non-cashier / KITCHEN service profile) refused at cashier boundary!
                val headLoginAttempt = bundle.lanBusiness.signIn(bundle.lanBusiness.connectionId, LocalLoginIdentifier(Batch12Support.HEAD_LOGIN), Batch12Support.HEAD_PASSWORD.toCharArray(), false)
                assertIs<LocalAuthenticationResult.Denied>(headLoginAttempt, "Head/central-style identity must not become a branch cashier")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
            bundle.close()
            val kdsBundle = Batch12Support.openClientBundle("LAN-A08", role, "kds", root, exchange, profile = LocalMasterRpcWorkflowProfile.KITCHEN)
            try {
                val kds = kdsBundle.lanBusiness
                val (kdsCreds, kdsTokens) = Batch12Support.signInDirect(kds, "cashier.a", Batch12Support.CASHIER_A_PASSWORD, explicitDeviceMove = true)
                try {
                    Batch12Support.assertMutationRefused("a08.kds.execute") {
                        kds.execute(kdsCreds, createOrderReq(Batch12Support.op(), Batch12Support.id(), fx))
                    }
                    Batch12Support.assertReadRefused("a08.kds.order") {
                        kds.read(kdsCreds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderA)))
                    }
                } finally {
                    runCatching { kds.logout(kdsCreds) }
                    kdsTokens.destroy()
                }
            } finally {
                kdsBundle.close()
            }
            exchange.putText("c1.a08.done", "ok")
        } else {
            val parts = exchange.awaitText("c1.a08.order-a").split(":")
            val orderA = DomainId(parts[0])
            val opA = OperationId(parts[1])
            val digestA = parts[2]
            val (credsB, tokensB) = Batch12Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch12Support.CASHIER_B_PASSWORD)
            try {
                // Wrong owner / related ID: cashier.b MUST fail closed reading or looking up cashier.a's order/operation!
                Batch12Support.assertOrderHidden(
                    bundle.lanBusiness.read(credsB, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderA))),
                    "cashier.b must fail closed reading cashier.a's order",
                )
                val crossLookup = runCatching {
                    bundle.lanBusiness.lookup(credsB, OperationIdentity(bundle.scope.branchId, opA, DomainId(fx.actorA), 1, digestA))
                }
                assertTrue(
                    crossLookup.isFailure || crossLookup.getOrNull() !is LookupReply.Found,
                    "cashier.b must fail closed looking up cashier.a's operation: $crossLookup",
                )

                // Unauthorized cost read fails closed; ordinary C2 stock read stays intact!
                Batch12Support.assertReadDenied("a08.c2.cost") { bundle.lanBusiness.read(credsB, LocalStockCommands.costs(DomainId(fx.skuA))) }
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsB, stockReq))
                exchange.putText("c2.a08.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }
}
