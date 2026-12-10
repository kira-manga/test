package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.Batch10Support.CASHIER_ACTIONS
import com.ukkera.pos.database.Batch10Support.CASHIER_A_PASSWORD
import com.ukkera.pos.database.Batch10Support.CASHIER_B_PASSWORD
import com.ukkera.pos.database.Batch10Support.READ_ONLY_CATALOG_STOCK_ACTIONS
import com.ukkera.pos.database.Batch10Support.awaitKeyCheckingProcesses
import com.ukkera.pos.database.Batch10Support.captureExternalAttestedPending
import com.ukkera.pos.database.Batch10Support.commitFPagesS0ToS1
import com.ukkera.pos.database.Batch10Support.commitFPagesS1ToS2
import com.ukkera.pos.database.Batch10Support.committed
import com.ukkera.pos.database.Batch10Support.connectWithRetry
import com.ukkera.pos.database.Batch10Support.createPrivateTestRoot
import com.ukkera.pos.database.Batch10Support.currentMasterSequence
import com.ukkera.pos.database.Batch10Support.deleteTree
import com.ukkera.pos.database.Batch10Support.destroyIfAlive
import com.ukkera.pos.database.Batch10Support.effectiveFrom
import com.ukkera.pos.database.Batch10Support.finishClusterProcesses
import com.ukkera.pos.database.Batch10Support.id
import com.ukkera.pos.database.Batch10Support.launchClientProcess
import com.ukkera.pos.database.Batch10Support.loadPersistedReadViews
import com.ukkera.pos.database.Batch10Support.money
import com.ukkera.pos.database.Batch10Support.op
import com.ukkera.pos.database.Batch10Support.openClientBundle
import com.ukkera.pos.database.Batch10Support.pageContainsQuantity
import com.ukkera.pos.database.Batch10Support.qty
import com.ukkera.pos.database.Batch10Support.readOnHandQuantitiesPinned
import com.ukkera.pos.database.Batch10Support.setupFPagesInitialS0
import com.ukkera.pos.database.Batch10Support.signInDirect
import com.ukkera.pos.database.Batch10Support.signInUi
import com.ukkera.pos.database.Batch10Support.skuPageRequest
import com.ukkera.pos.database.Batch10Support.stageRetailCashSale
import com.ukkera.pos.database.Batch10Support.startThreeProcessCluster
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcFailure
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

/**
 * Self-authored three-process, real-TCP production-binding verification for frozen cases
 * `LAN-C05`, `LAN-C06`, `LAN-C07`, and `LAN-C08` (`F-BASE`, `F-RETAIL`, `F-PAGES`) from
 * `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #609 / #223).
 * Frozen design files are untouched.
 */
class FrozenLanC05ToC08ThreeProcessNativeSupportingTest {
    private val clientMain = "com.ukkera.pos.database.FrozenLanC05ToC08ClientMain"

    @Test
    fun frozenLanC05MissedNotificationRepairWithoutRefreshPreservesPendingWork(): Unit = runBlocking {
        val root = createPrivateTestRoot("pos-lan-c05-")
        var keepLogs = false
        var cluster: Batch10Support.ThreeProcessCluster? = null
        try {
            val c = startThreeProcessCluster(root, clientMain, "LAN-C05", "Frozen LAN-C05", CASHIER_ACTIONS, CASHIER_ACTIONS)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val unit = id(); val wh = id(); val skuA = id(); val skuB = id(); val cardTender = id()
            val supplierId = id(); val drawerA = id(); val drawerB = id(); val cashA = id(); val cashB = id()

            val signedActivity = master.publishSignedActivity(setOf(LocalSalesActivity.CLOTHING))
            val signedSkuA = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuA, id(), Revision(1), Revision(0),
                    LocalNamesV1("Shirt A", "قميص أ"), "SKU-A", listOf("100000000001"), unit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(LocalPriceV1(id(), Revision(1), "COUNTER", 0, qty(unit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")))),
                    unitDefinitions = listOf(CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
            val signedSkuB = master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuB, id(), Revision(1), Revision(0),
                    LocalNamesV1("Jacket B", "جاكيت ب"), "SKU-B", listOf("100000000002"), unit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(LocalPriceV1(id(), Revision(1), "COUNTER", 0, qty(unit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "114"), inclusion = TaxInclusion.INCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")))),
                    unitDefinitions = listOf(CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )

            master.withOwnerClient { ep, creds ->
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.c05.init")))
                committed(ep.execute(creds, LocalBranchActivityCodecV1.activateInitial(op(), LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSkuA)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSkuB)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true))))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Retail Supplier", "مورد"), true))))))
                committed(
                    ep.execute(
                        creds,
                        MutationRequest(
                            op(),
                            LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(
                                LocalConfigurationRequestV1.ConfigureTender(
                                    null,
                                    LocalTenderV1(cardTender, LocalNamesV1("Card Terminal", "جهاز بطاقة"), LocalExternalTenderKindV1.CARD, requiresTerminal = true, requiresReference = true, active = true),
                                ),
                            ),
                        ),
                    ),
                )
                for ((sku, quantity, value) in listOf(
                    Triple(skuA, qty(unit, 12), money(48_000)),
                    Triple(skuB, qty(unit, 10), money(60_000)),
                )) {
                    val basis = id(); val alloc = id()
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc, sku, wh, quantity, value, false))))))))
                    committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)), listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, wh, quantity, null, null, null, LocalReceiptDisposition.RELEASED, value)), "frozen.c05.open"))))
                }
                for ((drawerId, labelDrawer, actor) in listOf(
                    Triple(drawerA, "D-A", c.actorA),
                    Triple(drawerB, "D-B", c.actorB),
                )) {
                    committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerId, labelDrawer, Currency.EGP))))
                    committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(actor))))
                }
            }
            master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashA, drawerA, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 8, 1)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))
            }
            master.withActorClient("cashier.b", CASHIER_B_PASSWORD) { ep, creds ->
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashB, drawerB, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 8, 1)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))
            }

            exchange.putText("c05.fixtures", Json.encodeToString(C05FixturePayload.serializer(), C05FixturePayload(skuA.value, skuB.value, cardTender.value)))
            c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.c05-polling", c.procC1, c.procC2)
            exchange.putText("master.c05-c2-sell", "go")
            awaitKeyCheckingProcesses(exchange, "client2.c05-sold", c.procC1, c.procC2)

            master.withOwnerClient { ep, creds ->
                val basis = id(); val alloc = id()
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc, skuA, wh, qty(unit, 3), money(12_000), false))))))))
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload)
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.receive(op(), LocalGoodsReceiptRequest(id(), basis, Revision(0), listOf(LocalStockItemVersion(skuA, qA.itemStorageRevision)), listOf(LocalGoodsReceiptLine(id(), alloc, id(), skuA, wh, qty(unit, 3), null, null, null, LocalReceiptDisposition.RELEASED, money(12_000))), "frozen.c05.recv3"))))
            }
            exchange.putText("master.c05-recv-committed", "14")

            awaitKeyCheckingProcesses(exchange, "client1.c05-converged-14", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c05-done", c.procC1, c.procC2)

            exchange.putText("clients.release", "release")
            finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
            c.host?.close()

            master.withOwnerClient { ep, creds ->
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload).rows.single()
                val cA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuA))).payload).rows.single()
                val cB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(skuB))).payload).rows.single()
                assertEquals(14L, qA.onHand.scaled)
                assertEquals(56_000L, cA.carryingValue.minor)
                assertEquals(9L, qB.onHand.scaled)
                assertEquals(54_000L, cB.carryingValue.minor)
            }
            master.withActorClient("cashier.b", CASHIER_B_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                val sB = assertIs<LocalCashReadResultV1.OwnCash>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload)).session!!
                assertEquals(122_800L, sB.expectedCash.minor)
            }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                cluster?.let { c ->
                    runCatching { c.host?.close() }
                    runCatching { destroyIfAlive(c.procC1) }
                    runCatching { destroyIfAlive(c.procC2) }
                    runCatching { c.master.close() }
                    c.appScope.cancel()
                }
                if (!keepLogs) runCatching { deleteTree(root) }
            }
        }
    }

    @Test
    fun frozenLanC06DuplicateReorderedPagesAndDroppedPullAreHarmless(): Unit = runBlocking {
        val root = createPrivateTestRoot("pos-lan-c06-")
        var keepLogs = false
        var cluster: Batch10Support.ThreeProcessCluster? = null
        try {
            val c = startThreeProcessCluster(root, clientMain, "LAN-C06", "Frozen LAN-C06", READ_ONLY_CATALOG_STOCK_ACTIONS, READ_ONLY_CATALOG_STOCK_ACTIONS)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val fx = setupFPagesInitialS0(master, "frozen.c06")

            exchange.putText("fpages.fixtures", Json.encodeToString(FPagesFixturePayload.serializer(), FPagesFixturePayload(fx.skuIds.map { it.value }, c.actorA.value)))
            c.startHost()

            awaitKeyCheckingProcesses(exchange, "client2.c06-s0-verified", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client1.c06-s0-held", c.procC1, c.procC2)
            val c1ConnIdx = c.serverGate.lastInboundConnectionIndex.get()
            assertTrue(c1ConnIdx >= 0, "Expected recorded C1 connection index on Master server gate")

            commitFPagesS0ToS1(master, fx, "frozen.c06")
            val s2Seq = commitFPagesS1ToS2(master, fx, "frozen.c06")
            c.serverGate.dropNextOutboundOnConnection(c1ConnIdx)
            exchange.putText("master.c06-s2-committed", s2Seq.value.toString())

            awaitKeyCheckingProcesses(exchange, "client1.c06-done", c.procC1, c.procC2)
            exchange.putText("master.c06-c2-go", "go")
            awaitKeyCheckingProcesses(exchange, "client2.c06-done", c.procC1, c.procC2)

            assertEquals(s2Seq, currentMasterSequence(master, fx.skuIds[2]), "Repeated reads and stale deliveries must cause zero Master business mutations")

            exchange.putText("clients.release", "release")
            finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
            c.host?.close()
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                cluster?.let { c ->
                    runCatching { c.host?.close() }
                    runCatching { destroyIfAlive(c.procC1) }
                    runCatching { destroyIfAlive(c.procC2) }
                    runCatching { c.master.close() }
                    c.appScope.cancel()
                }
                if (!keepLogs) runCatching { deleteTree(root) }
            }
        }
    }

    @Test
    fun frozenLanC07ClientPageAndCursorPersistAtomicallyAcrossKill(): Unit = runBlocking {
        val root = createPrivateTestRoot("pos-lan-c07-")
        var keepLogs = false
        var cluster: Batch10Support.ThreeProcessCluster? = null
        try {
            val c = startThreeProcessCluster(root, clientMain, "LAN-C07", "Frozen LAN-C07", READ_ONLY_CATALOG_STOCK_ACTIONS, READ_ONLY_CATALOG_STOCK_ACTIONS)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val fx = setupFPagesInitialS0(master, "frozen.c07")

            exchange.putText("fpages.fixtures", Json.encodeToString(FPagesFixturePayload.serializer(), FPagesFixturePayload(fx.skuIds.map { it.value }, c.actorA.value)))
            c.startHost()

            val pid1 = exchange.awaitText("client1.pid.initial").toLong()
            awaitKeyCheckingProcesses(exchange, "client2.c07-s0-verified", c.procC1, c.procC2)
            val s0Seq = awaitKeyCheckingProcesses(exchange, "client1.c07-s0-persisted", c.procC1, c.procC2).decodeToString().toLong()
            assertTrue(s0Seq > 0)
            val c1ConnIdx = c.serverGate.lastInboundConnectionIndex.get()
            assertTrue(c1ConnIdx >= 0, "Expected recorded C1 connection index on Master server gate")

            commitFPagesS0ToS1(master, fx, "frozen.c07")
            val s2Seq = commitFPagesS1ToS2(master, fx, "frozen.c07")
            assertTrue(s2Seq.value > s0Seq)

            // Hold Master's outbound TCP reply to C1's incoming S2 read so C1 is genuinely inside
            // its S2 pull/apply path right before ProtectedClientReadViews commits S2, then SIGKILL C1.
            val (heldReplyEntered, heldReplyRelease) = c.serverGate.armHoldNextOutbound(c1ConnIdx)
            exchange.putText("master.c07-s2-committed", "${s0Seq}:${s2Seq.value}")

            withTimeout(60_000L) { heldReplyEntered.await() }
            c.procC1.destroyForcibly()
            assertTrue(c.procC1.waitFor(15, TimeUnit.SECONDS))
            heldReplyRelease.complete(Unit)
            c.serverGate.disarm()

            c.procC1 = launchClientProcess(clientMain, "LAN-C07", "client1", "after-v1-kill", root, "client1-v1.log")
            val pid2 = awaitKeyCheckingProcesses(exchange, "client1.pid.after-v1-kill", c.procC1, c.procC2).decodeToString().toLong()
            assertNotEquals(pid1, pid2)

            awaitKeyCheckingProcesses(exchange, "client1.c07-after-commit-before-ack", c.procC1, c.procC2)
            c.procC1.destroyForcibly()
            assertTrue(c.procC1.waitFor(15, TimeUnit.SECONDS))

            c.procC1 = launchClientProcess(clientMain, "LAN-C07", "client1", "after-v2-kill", root, "client1-v2.log")
            val pid3 = awaitKeyCheckingProcesses(exchange, "client1.pid.after-v2-kill", c.procC1, c.procC2).decodeToString().toLong()
            assertEquals(3, setOf(pid1, pid2, pid3).size)

            awaitKeyCheckingProcesses(exchange, "client1.c07-done", c.procC1, c.procC2)
            exchange.putText("master.c07-c2-go", "go")
            awaitKeyCheckingProcesses(exchange, "client2.c07-done", c.procC1, c.procC2)

            assertEquals(s2Seq, currentMasterSequence(master, fx.skuIds[2]), "Kill/restart read-view recovery must cause zero Master business mutations")

            exchange.putText("clients.release", "release")
            finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
            c.host?.close()
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                cluster?.let { c ->
                    runCatching { c.host?.close() }
                    runCatching { destroyIfAlive(c.procC1) }
                    runCatching { destroyIfAlive(c.procC2) }
                    runCatching { c.master.close() }
                    c.appScope.cancel()
                }
                if (!keepLogs) runCatching { deleteTree(root) }
            }
        }
    }

    @Test
    fun frozenLanC08ExpiredHistoryBeyond4096WindowRequiresExplicitFreshSnapshot(): Unit = runBlocking {
        val root = createPrivateTestRoot("pos-lan-c08-")
        var keepLogs = false
        var cluster: Batch10Support.ThreeProcessCluster? = null
        try {
            val c = startThreeProcessCluster(root, clientMain, "LAN-C08", "Frozen LAN-C08", CASHIER_ACTIONS, READ_ONLY_CATALOG_STOCK_ACTIONS)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val fx = setupFPagesInitialS0(master, "frozen.c08")

            exchange.putText("fpages.fixtures", Json.encodeToString(FPagesFixturePayload.serializer(), FPagesFixturePayload(fx.skuIds.map { it.value })))
            c.startHost()

            val s0Seq = awaitKeyCheckingProcesses(exchange, "client1.c08-s0-saved", c.procC1, c.procC2).decodeToString().toLong()
            awaitKeyCheckingProcesses(exchange, "client2.c08-s0-verified", c.procC1, c.procC2)

            commitFPagesS0ToS1(master, fx, "frozen.c08")
            commitFPagesS1ToS2(master, fx, "frozen.c08")
            val probeSupplier = id()
            master.withOwnerClient { ep, creds ->
                var expectedRev: Revision? = null
                val totalWindowCommits = LOCAL_MASTER_CHANGES_MAX_CURSOR_LAG_V1.toInt() + 1
                for (step in 1..totalWindowCommits) {
                    val rec = committed(
                        ep.execute(
                            creds,
                            MutationRequest(
                                op(),
                                LocalConfigurationProfile.COMMAND,
                                LocalConfigurationCodec.encode(
                                    LocalConfigurationRequestV1.ConfigureSupplier(
                                        expectedRev,
                                        LocalSupplierV1(probeSupplier, LocalNamesV1("Window Probe $step", "فحص نافذة $step"), true),
                                    ),
                                ),
                            ),
                        ),
                    )
                    expectedRev = Revision(step.toLong())
                    assertTrue(rec.sequence.value > 0)
                    if (step % 1000 == 0) {
                        exchange.putText("master.c08.progress.$step", step.toString())
                    }
                }
            }
            exchange.putText("master.c08-window-exceeded", (s0Seq + LOCAL_MASTER_CHANGES_MAX_CURSOR_LAG_V1 + 1L).toString())

            awaitKeyCheckingProcesses(exchange, "client1.c08-done", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c08-done", c.procC1, c.procC2)

            exchange.putText("clients.release", "release")
            finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
            c.host?.close()
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            withContext(NonCancellable) {
                cluster?.let { c ->
                    runCatching { c.host?.close() }
                    runCatching { destroyIfAlive(c.procC1) }
                    runCatching { destroyIfAlive(c.procC2) }
                    runCatching { c.master.close() }
                    c.appScope.cancel()
                }
                if (!keepLogs) runCatching { deleteTree(root) }
            }
        }
    }
}

/**
 * Independent OS JVM client entry point for `LAN-C05`, `LAN-C06`, `LAN-C07`, and `LAN-C08`.
 */
object FrozenLanC05ToC08ClientMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 5) { "Expected 5 args: caseId role phase rootDir exchangeDir" }
        val caseId = args[0]
        val role = args[1]
        val phase = args[2]
        val root = Path.of(args[3])
        val exchangeDir = Path.of(args[4])
        runBlocking {
            val exchange = LanFixtureExchange(exchangeDir, 360_000L)
            val bundle = openClientBundle(caseId, role, phase, root, exchange)
            try {
                when (caseId) {
                    "LAN-C05" -> handleC05(role, bundle, exchange)
                    "LAN-C06" -> handleC06(role, bundle, exchange)
                    "LAN-C07" -> handleC07(role, phase, bundle, exchange)
                    "LAN-C08" -> handleC08(role, bundle, exchange)
                    else -> error("Unknown caseId: $caseId")
                }
            } finally {
                bundle.close()
            }
        }
    }

    private suspend fun handleC05(role: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(C05FixturePayload.serializer(), exchange.awaitText("c05.fixtures"))
        val skuA = DomainId(fx.skuA)
        val skuB = DomainId(fx.skuB)
        val cardTender = DomainId(fx.cardTender)

        if (role == "client2") {
            val ui2 = signInUi(b.gateway, "cashier.b", CASHIER_B_PASSWORD)
            try {
                exchange.awaitText("master.c05-c2-sell")
                val staged = stageRetailCashSale(ui2, listOf(skuA to "1", skuB to "1"), 22_800L)
                val rec = assertIs<LocalOperationResult.Recorded>(ui2.workflows.submit(staged.finalizeOpId))
                assertEquals(LocalRecordedDecision.APPLIED, rec.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(staged.finalizeOpId))
                exchange.putText("client2.c05-sold", staged.saleId.value)
                exchange.awaitText("master.c05-recv-committed")
                val skuAQuery = LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))
                val skuBQuery = LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuB))
                val c2PageA = assertIs<LocalReadResult.Available>(ui2.workflows.read(skuAQuery)).page
                val c2PageB = assertIs<LocalReadResult.Available>(ui2.workflows.read(skuBQuery)).page
                assertTrue(pageContainsQuantity(c2PageA, "14"), "C2 must observe final SKU-A=14")
                assertTrue(pageContainsQuantity(c2PageB, "9"), "C2 must observe final SKU-B=9")
                exchange.putText("client2.c05-done", "done")
                exchange.await("clients.release")
                assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
            } finally {
                ui2.close()
            }
            return
        }

        val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD)
        val uiExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "lan-c05-ui").apply { isDaemon = true }
        }
        val uiDispatcher = uiExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(uiDispatcher)
        val controllerScope = CoroutineScope(SupervisorJob() + uiDispatcher)
        var appRuntime: UkkeraRuntime? = null
        var controller: LocalWorkflowController? = null
        try {
            // 1. Genuine captured synthetic ExternalAttested physical observation in LocalRetailPhysicalGateway
            //    (reaches SQL_ORIGINAL_PENDING without Apply/Finalize; zero stock issue or cash delta).
            val capturedExternal = captureExternalAttestedPending(
                ui1, listOf(skuA to "1"), cardTender, 11_400L, "TERM-C05", "REF-C05",
            )

            // 2. Genuine open edited dirty form inside production LocalWorkflowController
            //    (opened while pending() is empty so state.canStart is true, then held open across live updates).
            val borrowedSession = object : BranchUiSession by ui1 {
                override fun close() = Unit
            }
            val signInGateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(borrowedSession)
            }
            val rt = UkkeraRuntime(
                AppDependencies(
                    branchGateway = signInGateway,
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                ),
            )
            appRuntime = rt
            val editedLineId: DomainId = withContext(uiDispatcher) {
                rt.openSignIn(false, rt.navigator.token())
                rt.signIn(borrowedSession.display.actorName, charArrayOf('x'), rt.navigator.token())
                val ctrl = LocalWorkflowController(rt, borrowedSession, rt.navigator.token(), controllerScope)
                controller = ctrl
                ctrl.activate(LocalWorkflow.CHECKOUT)
                withTimeout(60_000L) { ctrl.state.first { it.canStart } }
                val token = rt.navigator.token()
                ctrl.openForm(LocalAction.ORDER_CREATE, token)
                var form = checkNotNull(ctrl.state.value.form) { "Expected open ORDER_CREATE form" }
                if (form.lines.isEmpty()) {
                    ctrl.addLine(token)
                    form = checkNotNull(ctrl.state.value.form)
                }
                val lineId = form.lines.first().lineId
                ctrl.edit(LocalField.QUANTITY, LocalDraftValue("2"), token, lineId)
                val afterEdit = checkNotNull(ctrl.state.value.form)
                assertTrue(afterEdit.dirty, "Expected edited ORDER_CREATE form to be marked dirty")
                assertEquals("2", afterEdit.lines.first().values[LocalField.QUANTITY]?.text)
                lineId
            }

            // 3. Genuine unresolved staged original in ui1.workflows.pending() (never submitted/acknowledged).
            val checkoutPage = assertIs<LocalReadResult.Available>(ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
            val createForm = checkoutPage.forms.single { it.action == LocalAction.ORDER_CREATE }
            val catRev = (createForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
            val skuARef = checkoutPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference
            val unresolvedOpId = OperationId.random()
            val pendingOrderId = DomainId.random()
            assertIs<LocalStageResult.Staged>(
                ui1.workflows.stage(
                    LocalCommandIntent(
                        unresolvedOpId, LocalAction.ORDER_CREATE, createForm.version, null,
                        listOf(
                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(pendingOrderId)),
                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catRev)),
                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                        ),
                        LocalField.LINES,
                        listOf(
                            LocalInputLine(
                                DomainId.random(),
                                listOf(
                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuARef)),
                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            assertTrue(assertIs<LocalPendingResult.Available>(ui1.workflows.pending()).operations.any { it.operationId == unresolvedOpId })

            val skuAQuery = LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuA))
            val skuBQuery = LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuB))
            val initialPage = assertIs<LocalReadResult.Available>(ui1.workflows.read(skuAQuery)).page
            assertTrue(pageContainsQuantity(initialPage, "12"))

            val liveViews = assertIs<LocalWorkflowLiveViews>(ui1.workflows)
            exchange.putText("client1.c05-polling", "polling")

            val convergedPage = withTimeout(180_000L) {
                liveViews.readUpdates(skuAQuery).first { update ->
                    update is LocalWorkflowReadUpdate.Available && pageContainsQuantity(update.page, "14")
                }
            }
            assertIs<LocalWorkflowReadUpdate.Available>(convergedPage)
            val c1PageB = assertIs<LocalReadResult.Available>(ui1.workflows.read(skuBQuery)).page
            assertTrue(pageContainsQuantity(c1PageB, "9"), "C1 must observe final SKU-B=9")

            // Verify all three genuine production states survived incoming replacement projection untouched:
            // (a) Production LocalWorkflowController edited dirty form preserved verbatim
            withContext(uiDispatcher) {
                val retainedForm = checkNotNull(checkNotNull(controller).state.value.form) {
                    "Incoming live replacement must preserve open edited LocalWorkflowController form"
                }
                assertTrue(retainedForm.dirty)
                assertEquals("2", retainedForm.lines.single { it.lineId == editedLineId }.values[LocalField.QUANTITY]?.text)
            }
            // (b) Production LocalRetailPhysicalGateway captured ExternalAttested observation still SQL_ORIGINAL_PENDING
            val recoveredPhysical = assertIs<LocalRetailPhysicalReply.Progress>(
                ui1.retailPhysical.recover(capturedExternal.recordingOpId),
            ).value
            assertEquals(LocalRetailDurableState.SQL_ORIGINAL_PENDING, recoveredPhysical.state)
            // (c) Production staged unresolved ORDER_CREATE still pending and unsubmitted
            val pendingAfter = assertIs<LocalPendingResult.Available>(ui1.workflows.pending()).operations
            assertTrue(pendingAfter.any { it.operationId == unresolvedOpId })
            val lookupUnresolved = ui1.workflows.lookup(unresolvedOpId)
            assertFalse(lookupUnresolved is LocalOperationResult.Recorded)

            exchange.putText("client1.c05-converged-14", "14")
            exchange.await("clients.release")
            assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    withContext(uiDispatcher) {
                        controller?.close()
                        appRuntime?.close()
                    }
                }
                controllerScope.cancel()
                Dispatchers.resetMain()
                uiDispatcher.close()
                uiExecutor.shutdownNow()
                ui1.close()
            }
        }
    }

    private suspend fun handleC06(role: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(FPagesFixturePayload.serializer(), exchange.awaitText("fpages.fixtures"))
        val skuIds = fx.skuIds.map { DomainId(it) }
        val actorA = DomainId(fx.actorA)
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val pw = if (role == "client1") CASHIER_A_PASSWORD else CASHIER_B_PASSWORD
        val allSkus = skuPageRequest(after = null, limit = 10)

        if (role == "client2") {
            val (creds, tokens) = signInDirect(b.lanBusiness, login, pw)
            try {
                val s0Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus),
                )
                assertEquals((1..7).map { "LAN-P-0$it" }, LocalConfigurationCodec.decodePage(s0Snap.data.payload).items.map { it.code })
                exchange.putText("client2.c06-s0-verified", "ok")
                exchange.awaitText("master.c06-c2-go")
                val s2Pull = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s0Snap.cursor),
                )
                assertEquals(
                    listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"),
                    LocalConfigurationCodec.decodePage(s2Pull.data.payload).items.filter { it.active == true }.map { it.code },
                )
                val (s2Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
                assertEquals(39L, s2Qty.values.sum())
                exchange.putText("client2.c06-done", "done")
                exchange.await("clients.release")
                b.lanBusiness.logout(creds)
            } finally {
                tokens.destroy()
            }
            return
        }

        // Wait for C2 to finish S0 and go quiet so Master's serverGate captures C1's exact connection index.
        exchange.awaitText("client2.c06-s0-verified")
        val sku02Req = LocalStockCommands.quantities(skuIds[2])
        val sku02Query = LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuIds[2]))
        val (creds, tokens) = signInDirect(b.lanBusiness, login, pw)
        try {
            val s0Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus),
            )
            assertEquals((1..7).map { "LAN-P-0$it" }, LocalConfigurationCodec.decodePage(s0Snap.data.payload).items.map { it.code })
            val s0Sku02Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, sku02Req),
            )
            assertEquals(2L, LocalStockQueries.decodeQuantities(s0Sku02Snap.data.payload).rows.single().onHand.scaled)
            val heldOldS0Bytes = LocalMasterProjectionCacheV1.encode(s0Sku02Snap)
            exchange.putText("client1.c06-s0-held", "held")
            val expectedS2Seq = exchange.awaitText("master.c06-s2-committed").toLong()

            // Master armed serverGate.dropNextOutboundOnConnection(c1ConnIdx): drop the ACTUAL Master-to-Client pull response.
            val droppedPull = runCatching {
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s0Snap.cursor)
            }
            if (droppedPull.isSuccess) {
                assertIs<LocalMasterChangesReplyV1.Unavailable>(droppedPull.getOrThrow())
            } else {
                val ex = droppedPull.exceptionOrNull()
                assertTrue(
                    ex is RpcFailure || ex is IllegalStateException,
                    "Expected RpcFailure or IllegalStateException on Master-to-Client dropped pull response, got $ex",
                )
            }

            // Reconnect and verify automatic live Client repair via LocalWorkflowLiveViews without manual Refresh.
            b.rpc.recoverTransport()
            connectWithRetry(b.rpc, RpcEndpoint(b.localAddress, b.tcpPort))
            val recoveredDir = b.rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            b.rebindGateway(recoveredDir)
            val recoveredCreds = LocalGatewayCredentials(recoveredDir.connectionId, tokens.access)

            // Duplicate pulls from S0 must return identical coherent S2 without side effects.
            val s2First = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                recoveredDir.pull(recoveredCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s0Snap.cursor),
            )
            val s2Dup = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                recoveredDir.pull(recoveredCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s0Snap.cursor),
            )
            assertEquals(expectedS2Seq, s2First.cursor.sequence.value)
            assertEquals(s2First.cursor, s2Dup.cursor)
            assertEquals(s2First.cursor.projectionDigest, s2Dup.cursor.projectionDigest)

            // Exercise real LocalWorkflowReadViewCoordinator + real on-disk ProtectedClientReadViews:
            // 1. Live UI read/repair converges to S2 and persists atomic S2 in ProtectedClientReadViews.
            val ui1 = signInUi(b.gateway, login, pw)
            try {
                val liveViews = assertIs<LocalWorkflowLiveViews>(ui1.workflows)
                val repaired = withTimeout(60_000L) {
                    liveViews.readUpdates(sku02Query).first { it is LocalWorkflowReadUpdate.Available && pageContainsQuantity(it.page, "7") }
                }
                assertIs<LocalWorkflowReadUpdate.Available>(repaired)

                // 2. Deliver duplicate S2 and the ACTUAL held stale S0 snapshot through LocalWorkflowReadViewCoordinator
                //    backed by C1's real on-disk ProtectedClientReadViews; stale S0 must fail closed and NEVER overwrite S2.
                val actorJournal = checkNotNull(
                    checkNotNull(b.journals.actorIntentSource(b.rpc)).current(LocalClientIdentity(b.scope, actorA, b.deviceId)),
                )
                val readViewStore = checkNotNull(actorJournal.readViews)
                val sessionView = assertIs<LocalSessionViewResult.Current>(recoveredDir.current(recoveredCreds)).view
                var leaseCurrent = true
                val leaseCreds = LocalGatewayCredentials(recoveredDir.connectionId, tokens.access.useBytes(::OpaqueCredential))
                val lease = LocalWorkflowCredentialLease(leaseCreds) { leaseCurrent }
                try {
                    val access = GatewayAccess(recoveredDir, lease, sessionView, LocalWorkflowInstallation.remoteBusiness())
                    val decodedOldS0 = LocalMasterProjectionCacheV1.decode(heldOldS0Bytes)
                    assertTrue(decodedOldS0.cursor.sequence.value < expectedS2Seq)
                    val s2Sku02Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        recoveredDir.snapshot(recoveredCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, sku02Req),
                    )
                    assertEquals(expectedS2Seq, s2Sku02Snap.cursor.sequence.value)

                    var injectedPull: LocalMasterChangesReplyV1? = null
                    var injectedBatch: List<LocalMasterChangesReplyV1.Snapshot>? = null
                    val coordinatorClient = object : LocalMasterChangesClient, LocalMasterChangesBatchClient {
                        override suspend fun snapshot(
                            credentials: LocalGatewayCredentials,
                            profile: LocalMasterRpcWorkflowProfile,
                            selection: ReadRequest,
                            expectedCut: LocalMasterChangeCursorV1?,
                        ): LocalMasterChangesReplyV1 = recoveredDir.snapshot(credentials, profile, selection, expectedCut)

                        override suspend fun pull(
                            credentials: LocalGatewayCredentials,
                            profile: LocalMasterRpcWorkflowProfile,
                            selection: ReadRequest,
                            cursor: LocalMasterChangeCursorV1,
                        ): LocalMasterChangesReplyV1 =
                            injectedPull ?: recoveredDir.pull(credentials, profile, selection, cursor)

                        override suspend fun snapshotBatch(
                            credentials: LocalGatewayCredentials,
                            profile: LocalMasterRpcWorkflowProfile,
                            selections: List<ReadRequest>,
                        ): LocalMasterChangesBatchReplyV1 =
                            injectedBatch?.let { LocalMasterChangesBatchReplyV1.Snapshot(it) }
                                ?: recoveredDir.snapshotBatch(credentials, profile, selections)
                    }
                    val coordinator = LocalWorkflowReadViewCoordinator(
                        coordinatorClient, readViewStore, LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    )
                    val renderSku02: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage = { reading, selected ->
                        val data = reading.read(sku02Req)
                        assertEquals(7L, LocalStockQueries.decodeQuantities(data.payload).rows.single().onHand.scaled)
                        LocalWorkflowPage(selected.workflow, emptyList(), emptyList())
                    }

                    // Commit genuine S2 in ProtectedClientReadViews via coordinator.
                    coordinator.read(access, sku02Query, renderSku02)
                    val persistedS2 = checkNotNull(assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(readViewStore.load()).value)
                    assertEquals(expectedS2Seq, persistedS2.pages.single().snapshot().cursor.sequence.value)

                    // Duplicate S2 delivery on poll is harmless and preserves exact S2.
                    injectedPull = s2Sku02Snap
                    assertIs<LocalWorkflowReadUpdate.Available>(coordinator.poll(access, sku02Query, renderSku02) { true })
                    assertEquals(
                        expectedS2Seq,
                        checkNotNull(assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(readViewStore.load()).value)
                            .pages.single().snapshot().cursor.sequence.value,
                    )

                    // Delivering the held stale S0 snapshot on pull MUST fail closed and NEVER overwrite S2 on disk.
                    injectedPull = decodedOldS0
                    val stalePullFailure = assertFailsWith<GatewayFailure> {
                        coordinator.poll(access, sku02Query, renderSku02) { true }
                    }
                    assertEquals(LocalServiceProblem.STORAGE_UNCERTAIN, stalePullFailure.problem)
                    assertEquals(
                        expectedS2Seq,
                        checkNotNull(assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(readViewStore.load()).value)
                            .pages.single().snapshot().cursor.sequence.value,
                    )

                    // Delivering the held stale S0 snapshot on snapshotBatch MUST also fail closed and NEVER overwrite S2.
                    injectedPull = null
                    injectedBatch = listOf(decodedOldS0)
                    val staleBatchFailure = assertFailsWith<GatewayFailure> {
                        coordinator.read(access, sku02Query, renderSku02)
                    }
                    assertEquals(LocalServiceProblem.STORAGE_UNCERTAIN, staleBatchFailure.problem)
                    assertEquals(
                        expectedS2Seq,
                        checkNotNull(assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(readViewStore.load()).value)
                            .pages.single().snapshot().cursor.sequence.value,
                    )

                    // Retired audience cannot accept a stale or delayed response.
                    injectedBatch = null
                    injectedPull = decodedOldS0
                    leaseCurrent = false
                    val retiredFailure = assertFailsWith<GatewayFailure> {
                        coordinator.poll(access, sku02Query, renderSku02) { true }
                    }
                    assertEquals(LocalServiceProblem.SESSION_ENDED, retiredFailure.problem)
                    assertEquals(
                        expectedS2Seq,
                        checkNotNull(assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(readViewStore.load()).value)
                            .pages.single().snapshot().cursor.sequence.value,
                    )
                } finally {
                    lease.destroy()
                }
                assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
            } finally {
                ui1.close()
            }

            // Preserved S2 progress on Master pull + fail-closed invalid sequence/context checks.
            val unchangedAtS2 = assertIs<LocalMasterChangesReplyV1.Unchanged>(
                recoveredDir.pull(recoveredCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s2First.cursor),
            )
            assertEquals(s2First.cursor, unchangedAtS2.cursor)

            val badSeq = recoveredDir.pull(
                recoveredCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus,
                s2First.cursor.copy(sequence = JournalSequence(s2First.cursor.sequence.value + 10)),
            )
            assertEquals(LocalMasterChangesFailureV1.MALFORMED_REQUEST, assertIs<LocalMasterChangesReplyV1.Unavailable>(badSeq).reason)
            val wrongActor = recoveredDir.pull(
                recoveredCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus,
                s2First.cursor.copy(actorId = DomainId.random()),
            )
            assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, assertIs<LocalMasterChangesReplyV1.Unavailable>(wrongActor).reason)

            val (s2Qty, s2Cut) = readOnHandQuantitiesPinned(recoveredDir, recoveredCreds, skuIds)
            assertEquals(7L, s2Qty[skuIds[2]])
            assertEquals(0L, s2Qty[skuIds[4]])
            assertEquals(39L, s2Qty.values.sum())
            assertEquals(s2First.cursor.sequence, s2Cut.sequence)

            exchange.putText("client1.c06-done", "done")
            exchange.await("clients.release")
            recoveredDir.logout(recoveredCreds)
        } finally {
            tokens.destroy()
        }
    }

    private suspend fun handleC07(role: String, phase: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(FPagesFixturePayload.serializer(), exchange.awaitText("fpages.fixtures"))
        val skuIds = fx.skuIds.map { DomainId(it) }
        val actorA = DomainId(fx.actorA)

        if (role == "client2") {
            val (creds, tokens) = signInDirect(b.lanBusiness, "cashier.b", CASHIER_B_PASSWORD)
            try {
                val (s0Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds.subList(1, 8))
                assertEquals(28L, s0Qty.values.sum())
                exchange.putText("client2.c07-s0-verified", "ok")
                exchange.awaitText("master.c07-c2-go")
                val (s2Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
                assertEquals(39L, s2Qty.values.sum())
                exchange.putText("client2.c07-done", "done")
                exchange.await("clients.release")
                b.lanBusiness.logout(creds)
            } finally {
                tokens.destroy()
            }
            return
        }

        val catalogQuery = LocalWorkflowQuery(LocalWorkflow.CATALOG)
        val sku02Req = LocalStockCommands.quantities(skuIds[2])
        val sku02Query = LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuIds[2]))
        fun extractPersistedSku02(batch: StoredClientReadViewBatchV1): LocalMasterChangesReplyV1.Snapshot =
            batch.pages.single {
                val sel = it.selection()
                sel.query == sku02Req.query && sel.payload == sku02Req.payload
            }.snapshot()

        when (phase) {
            "initial" -> {
                // Wait for C2 to finish S0 and go quiet so Master captures C1's exact connection index.
                exchange.awaitText("client2.c07-s0-verified")
                val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD)
                try {
                    val s0Page = assertIs<LocalReadResult.Available>(ui1.workflows.read(catalogQuery)).page
                    assertEquals(7, s0Page.records.size)
                    val s0Sku02 = assertIs<LocalReadResult.Available>(ui1.workflows.read(sku02Query)).page
                    assertTrue(pageContainsQuantity(s0Sku02, "2"))
                    val diskS0 = checkNotNull(loadPersistedReadViews(b, actorA)) {
                        "Expected persisted S0 read-view batch on disk"
                    }
                    val s0Snap = extractPersistedSku02(diskS0)
                    assertEquals(2L, LocalStockQueries.decodeQuantities(s0Snap.data.payload).rows.single().onHand.scaled)
                    exchange.putText("client1.c07-s0-persisted", s0Snap.cursor.sequence.value.toString())

                    // Master commits S2 and arms holdNextOutbound on C1's connection. Initiate an ACTUAL
                    // S2 read; Master holds the S2 reply mid-flight and SIGKILLs C1 before local S2 commit.
                    exchange.awaitText("master.c07-s2-committed")
                    ui1.workflows.read(sku02Query)
                    delay(60_000L)
                } finally {
                    ui1.close()
                }
            }

            "after-v1-kill" -> {
                val (s0Seq, s2Seq) = exchange.awaitText("master.c07-s2-committed").split(":").map { it.toLong() }
                val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = true)
                try {
                    // Inspect on-disk ProtectedClientReadViews BEFORE any live read: coherent S0 must survive intact.
                    val diskAfterV1 = checkNotNull(loadPersistedReadViews(b, actorA)) {
                        "Expected prior durable S0 read-view batch to survive pre-commit SIGKILL on disk"
                    }
                    val v1Snap = extractPersistedSku02(diskAfterV1)
                    assertEquals(s0Seq, v1Snap.cursor.sequence.value, "Pre-commit SIGKILL must preserve exact S0 cursor sequence")
                    assertEquals(2L, LocalStockQueries.decodeQuantities(v1Snap.data.payload).rows.single().onHand.scaled, "Pre-commit SIGKILL must preserve exact S0 page quantity")

                    // Now commit atomic S2 page+cursor to ProtectedClientReadViews, verify on disk, then await V2 SIGKILL before ACK.
                    val s2Sku02 = assertIs<LocalReadResult.Available>(ui1.workflows.read(sku02Query)).page
                    assertTrue(pageContainsQuantity(s2Sku02, "7"))
                    val diskS2 = checkNotNull(loadPersistedReadViews(b, actorA)) {
                        "Expected committed S2 read-view batch on disk"
                    }
                    val s2Snap = extractPersistedSku02(diskS2)
                    assertEquals(s2Seq, s2Snap.cursor.sequence.value, "Committed S2 batch must persist exact S2 cursor sequence")
                    assertEquals(7L, LocalStockQueries.decodeQuantities(s2Snap.data.payload).rows.single().onHand.scaled, "Committed S2 batch must persist exact S2 page quantity")
                    exchange.putText("client1.c07-after-commit-before-ack", "ready-for-sigkill-v2")
                    delay(60_000L)
                } finally {
                    ui1.close()
                }
            }

            "after-v2-kill" -> {
                val (_, s2Seq) = exchange.awaitText("master.c07-s2-committed").split(":").map { it.toLong() }
                val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = true)
                try {
                    // Inspect on-disk ProtectedClientReadViews BEFORE any live read: atomic S2 page+cursor must survive SIGKILL together.
                    val diskAfterV2 = checkNotNull(loadPersistedReadViews(b, actorA)) {
                        "Expected committed S2 read-view batch to survive post-commit SIGKILL on disk"
                    }
                    val v2Snap = extractPersistedSku02(diskAfterV2)
                    assertEquals(s2Seq, v2Snap.cursor.sequence.value, "Post-commit SIGKILL must preserve exact atomic S2 cursor sequence")
                    assertEquals(7L, LocalStockQueries.decodeQuantities(v2Snap.data.payload).rows.single().onHand.scaled, "Post-commit SIGKILL must preserve exact atomic S2 page quantity")

                    val s2Sku02 = assertIs<LocalReadResult.Available>(ui1.workflows.read(sku02Query)).page
                    assertTrue(pageContainsQuantity(s2Sku02, "7"))
                    assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
                } finally {
                    ui1.close()
                }
                val (creds, tokens) = signInDirect(b.lanBusiness, "cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = true)
                try {
                    val s2Page = LocalConfigurationCodec.decodePage(
                        assertIs<LocalMasterChangesReplyV1.Snapshot>(
                            b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuPageRequest(limit = 10)),
                        ).data.payload,
                    )
                    assertEquals(
                        listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"),
                        s2Page.items.filter { it.active == true }.map { it.code },
                    )
                    val (s2Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
                    assertEquals(7L, s2Qty[skuIds[2]])
                    assertEquals(0L, s2Qty[skuIds[4]])
                    assertEquals(39L, s2Qty.values.sum())
                    exchange.putText("client1.c07-done", "done")
                    exchange.await("clients.release")
                    b.lanBusiness.logout(creds)
                } finally {
                    tokens.destroy()
                }
            }
            else -> error("Unknown phase: $phase")
        }
    }

    private suspend fun handleC08(role: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(FPagesFixturePayload.serializer(), exchange.awaitText("fpages.fixtures"))
        val skuIds = fx.skuIds.map { DomainId(it) }

        if (role == "client2") {
            val (creds, tokens) = signInDirect(b.lanBusiness, "cashier.b", CASHIER_B_PASSWORD)
            try {
                val (s0Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds.subList(1, 8))
                assertEquals(28L, s0Qty.values.sum())
                exchange.putText("client2.c08-s0-verified", "ok")
                for (m in listOf(1000, 2000, 3000, 4000)) {
                    exchange.awaitText("master.c08.progress.$m")
                }
                exchange.awaitText("master.c08-window-exceeded")
                val (s2Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
                assertEquals(39L, s2Qty.values.sum())
                exchange.putText("client2.c08-done", "done")
                exchange.await("clients.release")
                b.lanBusiness.logout(creds)
            } finally {
                tokens.destroy()
            }
            return
        }

        val pendingOpId = OperationId.random()
        run {
            val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD)
            try {
                val checkout = assertIs<LocalReadResult.Available>(ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                val form = checkout.forms.single { it.action == LocalAction.ORDER_CREATE }
                val catRev = (form.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
                val ref01 = checkout.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuIds[1] }.reference
                assertIs<LocalStageResult.Staged>(
                    ui1.workflows.stage(
                        LocalCommandIntent(
                            pendingOpId, LocalAction.ORDER_CREATE, form.version, null,
                            listOf(
                                LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(DomainId.random())),
                                LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catRev)),
                                LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                                LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                            ),
                            LocalField.LINES,
                            listOf(
                                LocalInputLine(
                                    DomainId.random(),
                                    listOf(
                                        LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref01)),
                                        LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
                assertTrue(assertIs<LocalPendingResult.Available>(ui1.workflows.pending()).operations.any { it.operationId == pendingOpId })
                assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
            } finally {
                ui1.close()
            }
        }

        val (creds, tokens) = signInDirect(b.lanBusiness, "cashier.a", CASHIER_A_PASSWORD)
        try {
            val allSkus = skuPageRequest(after = null, limit = 10)
            val s0Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus),
            )
            assertEquals((1..7).map { "LAN-P-0$it" }, LocalConfigurationCodec.decodePage(s0Snap.data.payload).items.map { it.code })
            exchange.putText("client1.c08-s0-saved", s0Snap.cursor.sequence.value.toString())

            for (m in listOf(1000, 2000, 3000, 4000)) {
                exchange.awaitText("master.c08.progress.$m")
            }
            val expectedMinSeq = exchange.awaitText("master.c08-window-exceeded").toLong()

            val expiredPull = b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s0Snap.cursor)
            assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, assertIs<LocalMasterChangesReplyV1.Unavailable>(expiredPull).reason)

            val freshSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, expectedCut = null),
            )
            assertTrue(
                freshSnap.cursor.sequence.value >= expectedMinSeq &&
                    freshSnap.cursor.sequence.value - s0Snap.cursor.sequence.value > LOCAL_MASTER_CHANGES_MAX_CURSOR_LAG_V1,
            )
            assertEquals(
                listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"),
                LocalConfigurationCodec.decodePage(freshSnap.data.payload).items.filter { it.active == true }.map { it.code },
            )
            val (s2Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
            assertEquals(7L, s2Qty[skuIds[2]])
            assertEquals(0L, s2Qty[skuIds[4]])
            assertEquals(39L, s2Qty.values.sum())
            b.lanBusiness.logout(creds)
        } finally {
            tokens.destroy()
        }

        val uiVerify = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD)
        try {
            assertTrue(assertIs<LocalPendingResult.Available>(uiVerify.workflows.pending()).operations.any { it.operationId == pendingOpId })
            exchange.putText("client1.c08-done", "done")
            exchange.await("clients.release")
            assertEquals(LocalSessionEndResult.REVOKED, uiVerify.logout())
        } finally {
            uiVerify.close()
        }
    }
}
