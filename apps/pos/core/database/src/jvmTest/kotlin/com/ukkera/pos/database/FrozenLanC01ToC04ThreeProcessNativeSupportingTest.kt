package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.Batch10Support.CASHIER_ACTIONS
import com.ukkera.pos.database.Batch10Support.CASHIER_A_PASSWORD
import com.ukkera.pos.database.Batch10Support.CASHIER_B_PASSWORD
import com.ukkera.pos.database.Batch10Support.READ_ONLY_CATALOG_STOCK_ACTIONS
import com.ukkera.pos.database.Batch10Support.awaitKeyCheckingProcesses
import com.ukkera.pos.database.Batch10Support.commitFPagesS0ToS1
import com.ukkera.pos.database.Batch10Support.commitFPagesS1ToS2
import com.ukkera.pos.database.Batch10Support.committed
import com.ukkera.pos.database.Batch10Support.createPrivateTestRoot
import com.ukkera.pos.database.Batch10Support.deleteTree
import com.ukkera.pos.database.Batch10Support.destroyIfAlive
import com.ukkera.pos.database.Batch10Support.effectiveFrom
import com.ukkera.pos.database.Batch10Support.finishClusterProcesses
import com.ukkera.pos.database.Batch10Support.id
import com.ukkera.pos.database.Batch10Support.money
import com.ukkera.pos.database.Batch10Support.op
import com.ukkera.pos.database.Batch10Support.openClientBundle
import com.ukkera.pos.database.Batch10Support.qty
import com.ukkera.pos.database.Batch10Support.readAllSkuPagesPinned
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
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.test.*

/**
 * Self-authored three-process, real-TCP production-binding verification for frozen cases
 * `LAN-C01`, `LAN-C02`, `LAN-C03`, and `LAN-C04` (`F-BASE`, `F-RETAIL`, `F-PAGES`) from
 * `qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json` (under #609 / #223).
 * Frozen design files are untouched.
 */
class FrozenLanC01ToC04ThreeProcessNativeSupportingTest {
    private val clientMain = "com.ukkera.pos.database.FrozenLanC01ToC04ClientMain"

    @Test
    fun frozenLanC01ConsistentInitialSnapshotCutAcrossRelatedAggregates(): Unit = runBlocking {
        val root = createPrivateTestRoot("pos-lan-c01-")
        var keepLogs = false
        var cluster: Batch10Support.ThreeProcessCluster? = null
        try {
            // Note: CASHIER_ACTIONS omits INVENTORY_COST_READ so stock.costs is denied fail-closed.
            val c = startThreeProcessCluster(root, clientMain, "LAN-C01", "Frozen LAN-C01", CASHIER_ACTIONS, CASHIER_ACTIONS)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
            val unit = id(); val wh = id(); val skuA = id(); val skuB = id()
            val drawerA = id(); val drawerB = id(); val cashA = id(); val cashB = id()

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
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "frozen.c01.init")))
                committed(ep.execute(creds, LocalBranchActivityCodecV1.activateInitial(op(), LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSkuA)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSkuB)))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true))))))
                for ((sku, quantity, value) in listOf(
                    Triple(skuA, qty(unit, 12), money(48_000)),
                    Triple(skuB, qty(unit, 10), money(60_000)),
                )) {
                    val basis = id(); val alloc = id()
                    committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc, sku, wh, quantity, value, false))))))))
                    committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)), listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, wh, quantity, null, null, null, LocalReceiptDisposition.RELEASED, value)), "frozen.c01.open"))))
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

            exchange.putText(
                "c01.fixtures",
                Json.encodeToString(C01FixturePayload.serializer(), C01FixturePayload(skuA.value, skuB.value, cashA.value, cashB.value)),
            )
            c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.c01-ready", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c01-staged", c.procC1, c.procC2)
            exchange.putText("c01.barrier-go", "go")

            awaitKeyCheckingProcesses(exchange, "client1.c01-done", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c01-done", c.procC1, c.procC2)

            exchange.putText("clients.release", "release")
            finishClusterProcesses(root, c.procC1, c.procC2) { keepLogs = true }
            c.host?.close()

            master.withOwnerClient { ep, creds ->
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuA))).payload).rows.single()
                val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(skuB))).payload).rows.single()
                assertEquals(11L, qA.onHand.scaled)
                assertEquals(9L, qB.onHand.scaled)
            }
            master.withActorClient("cashier.b", CASHIER_B_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                val sB = assertIs<LocalCashReadResultV1.OwnCash>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload)).session!!
                assertEquals(122_800L, sB.expectedCash.minor)
            }
            master.withActorClient("cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                val sA = assertIs<LocalCashReadResultV1.OwnCash>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload)).session!!
                assertEquals(100_000L, sA.expectedCash.minor)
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
    fun frozenLanC02PagedSnapshotCannotMixCutsDuringConcurrentWrites(): Unit = runBlocking {
        val root = createPrivateTestRoot("pos-lan-c02-")
        var keepLogs = false
        var cluster: Batch10Support.ThreeProcessCluster? = null
        try {
            val c = startThreeProcessCluster(root, clientMain, "LAN-C02", "Frozen LAN-C02", READ_ONLY_CATALOG_STOCK_ACTIONS, READ_ONLY_CATALOG_STOCK_ACTIONS)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val fx = setupFPagesInitialS0(master, "frozen.c02")

            exchange.putText("fpages.fixtures", Json.encodeToString(FPagesFixturePayload.serializer(), FPagesFixturePayload(fx.skuIds.map { it.value })))
            c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.c02-page1-s0-fixed", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c02-s0-verified", c.procC1, c.procC2)

            commitFPagesS0ToS1(master, fx, "frozen.c02")
            exchange.putText("master.c02-s1-committed", "s1")

            awaitKeyCheckingProcesses(exchange, "client1.c02-page1-s1-fixed", c.procC1, c.procC2)

            commitFPagesS1ToS2(master, fx, "frozen.c02")
            exchange.putText("master.c02-s2-committed", "s2")

            awaitKeyCheckingProcesses(exchange, "client1.c02-done", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c02-done", c.procC1, c.procC2)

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
    fun frozenLanC03StableOrderExactBoundedPagesAndExplicitContinuation(): Unit = runBlocking {
        val root = createPrivateTestRoot("pos-lan-c03-")
        var keepLogs = false
        var cluster: Batch10Support.ThreeProcessCluster? = null
        try {
            val c = startThreeProcessCluster(root, clientMain, "LAN-C03", "Frozen LAN-C03", READ_ONLY_CATALOG_STOCK_ACTIONS, READ_ONLY_CATALOG_STOCK_ACTIONS)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val fx = setupFPagesInitialS0(master, "frozen.c03")

            exchange.putText("fpages.fixtures", Json.encodeToString(FPagesFixturePayload.serializer(), FPagesFixturePayload(fx.skuIds.map { it.value })))
            c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.c03-done", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c03-done", c.procC1, c.procC2)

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
    fun frozenLanC04PostCutPullIncludesRemovalsAndCannotSkipProgress(): Unit = runBlocking {
        val root = createPrivateTestRoot("pos-lan-c04-")
        var keepLogs = false
        var cluster: Batch10Support.ThreeProcessCluster? = null
        try {
            val c = startThreeProcessCluster(root, clientMain, "LAN-C04", "Frozen LAN-C04", READ_ONLY_CATALOG_STOCK_ACTIONS, READ_ONLY_CATALOG_STOCK_ACTIONS)
            cluster = c
            val master = c.master
            val exchange = c.exchange
            val fx = setupFPagesInitialS0(master, "frozen.c04")

            exchange.putText("fpages.fixtures", Json.encodeToString(FPagesFixturePayload.serializer(), FPagesFixturePayload(fx.skuIds.map { it.value })))
            c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.c04-s0-saved", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c04-s0-saved", c.procC1, c.procC2)

            commitFPagesS0ToS1(master, fx, "frozen.c04")
            commitFPagesS1ToS2(master, fx, "frozen.c04")
            exchange.putText("master.c04-s2-committed", "s2")

            awaitKeyCheckingProcesses(exchange, "client1.c04-done", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c04-done", c.procC1, c.procC2)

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
 * Independent OS JVM client entry point for `LAN-C01`, `LAN-C02`, `LAN-C03`, and `LAN-C04`.
 */
object FrozenLanC01ToC04ClientMain {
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
                    "LAN-C01" -> handleC01(role, bundle, exchange)
                    "LAN-C02" -> handleC02(role, bundle, exchange)
                    "LAN-C03" -> handleC03(role, bundle, exchange)
                    "LAN-C04" -> handleC04(role, bundle, exchange)
                    else -> error("Unknown caseId: $caseId")
                }
            } finally {
                bundle.close()
            }
        }
    }

    private suspend fun handleC01(role: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(C01FixturePayload.serializer(), exchange.awaitText("c01.fixtures"))
        val skuA = DomainId(fx.skuA)
        val skuB = DomainId(fx.skuB)
        val cashA = DomainId(fx.cashA)
        val cashB = DomainId(fx.cashB)

        if (role == "client2") {
            // Observe the origin drawer (cashB: 100,000 -> 122,800) coherently with SKU-A/SKU-B/PaidSale
            // across the controlled barrier using a concurrent direct observer session (maxSessions = 2).
            val saleId = DomainId.random()
            val (obsCreds, obsTokens) = signInDirect(b.lanBusiness, "cashier.b", CASHIER_B_PASSWORD)
            val ui2 = signInUi(b.gateway, "cashier.b", CASHIER_B_PASSWORD)
            try {
                val originSelectors = listOf(
                    LocalStockCommands.quantities(skuA),
                    LocalStockCommands.quantities(skuB),
                    LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)),
                    LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)),
                )
                val originInitial = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(
                    b.lanBusiness.snapshotBatch(obsCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, originSelectors),
                )
                val initC0 = originInitial.snapshots[0].cursor
                originInitial.snapshots.forEach { snap ->
                    assertEquals(initC0.branchRevision, snap.cursor.branchRevision)
                    assertEquals(initC0.sequence, snap.cursor.sequence)
                    assertEquals(initC0.journalHash, snap.cursor.journalHash)
                    assertEquals(originInitial.snapshots[0].data.observedAt, snap.data.observedAt)
                }
                val preOriginSkuACursor = originInitial.snapshots[0].cursor
                val preOriginCashCursor = originInitial.snapshots[3].cursor
                assertEquals(12L, LocalStockQueries.decodeQuantities(originInitial.snapshots[0].data.payload).rows.single().onHand.scaled)
                assertEquals(10L, LocalStockQueries.decodeQuantities(originInitial.snapshots[1].data.payload).rows.single().onHand.scaled)
                assertFalse(LocalCollectionReadCodec.decode(originInitial.snapshots[2].data.payload) is LocalCollectionReadResultV1.PaidSale)
                assertEquals(100_000L, assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(originInitial.snapshots[3].data.payload)).session.expectedCash.minor)

                // Stage ORDER_CREATE + BeginCollection + physical Payment/Apply + SALE_FINALIZE
                // BEFORE releasing the controlled barrier so physical cash recording does not
                // starve concurrent snapshotBatch polling on client2's shared RPC connection.
                val staged = stageRetailCashSale(ui2, listOf(skuA to "1", skuB to "1"), 22_800L, saleIdOverride = saleId)
                assertEquals(saleId, staged.saleId)

                exchange.putText("client2.c01-staged", staged.saleId.value)
                exchange.awaitText("c01.barrier-go")

                coroutineScope {
                    var writerDone = false
                    val writer = async {
                        delay(150)
                        val rec = assertIs<LocalOperationResult.Recorded>(ui2.workflows.submit(staged.finalizeOpId))
                        assertEquals(LocalRecordedDecision.APPLIED, rec.decision)
                        assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(staged.finalizeOpId))
                        writerDone = true
                        staged
                    }
                    var sawOriginAfter = false
                    var lastStatus = "none"
                    var retries = 0
                    try {
                        withTimeout(120_000L) {
                            while (!sawOriginAfter) {
                                val reply = try {
                                    b.lanBusiness.snapshotBatch(obsCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, originSelectors)
                                } catch (rpc: RpcFailure) {
                                    if (rpc.kind == RpcFailureKind.Unauthorized || rpc.kind == RpcFailureKind.DeadlineExceeded) {
                                        retries++
                                        lastStatus = "rpc:${rpc.kind}"
                                        delay(200)
                                        continue
                                    }
                                    throw rpc
                                }
                                if (reply is LocalMasterChangesBatchReplyV1.Unavailable) {
                                    assertTrue(
                                        reply.reason == LocalMasterChangesFailureV1.STORAGE_UNCERTAIN ||
                                            reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED ||
                                            reply.reason == LocalMasterChangesFailureV1.SERVICE_BUSY,
                                        "Unexpected non-transient origin batch refusal: ${reply.reason}",
                                    )
                                    retries++
                                    lastStatus = "unavail:${reply.reason}"
                                    delay(200)
                                    continue
                                }
                                val batch = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(reply)
                                val c0 = batch.snapshots[0].cursor
                                batch.snapshots.forEach { snap ->
                                    assertEquals(c0.branchRevision, snap.cursor.branchRevision)
                                    assertEquals(c0.sequence, snap.cursor.sequence)
                                    assertEquals(c0.journalHash, snap.cursor.journalHash)
                                    assertEquals(batch.snapshots[0].data.observedAt, snap.data.observedAt)
                                }
                                val onHandA = LocalStockQueries.decodeQuantities(batch.snapshots[0].data.payload).rows.single().onHand.scaled
                                val onHandB = LocalStockQueries.decodeQuantities(batch.snapshots[1].data.payload).rows.single().onHand.scaled
                                val paidResult = LocalCollectionReadCodec.decode(batch.snapshots[2].data.payload)
                                val originCash = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(batch.snapshots[3].data.payload)).session.expectedCash.minor
                                lastStatus = "snap(A=$onHandA,B=$onHandB,paid=${paidResult is LocalCollectionReadResultV1.PaidSale},cash=$originCash)"
                                if (paidResult is LocalCollectionReadResultV1.PaidSale) {
                                    assertEquals(11L, onHandA)
                                    assertEquals(9L, onHandB)
                                    assertEquals(22_800L, paidResult.value.payable.minor)
                                    assertEquals(122_800L, originCash, "Post-sale coherent cut must show origin cash 122,800")
                                    sawOriginAfter = true
                                } else {
                                    assertEquals(12L, onHandA)
                                    assertEquals(10L, onHandB)
                                    assertEquals(122_800L, originCash, "Pre-finalization cut after cash receipt must show origin cash 122,800")
                                }
                                if (!sawOriginAfter) delay(200)
                            }
                        }
                    } catch (timeout: TimeoutCancellationException) {
                        throw AssertionError("C01 client2 timed out waiting for PaidSale (writerDone=$writerDone retries=$retries lastStatus=$lastStatus)", timeout)
                    }
                    writer.await()
                }
                val pulledOriginSkuA = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    b.lanBusiness.pull(obsCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuA), preOriginSkuACursor),
                )
                assertEquals(11L, LocalStockQueries.decodeQuantities(pulledOriginSkuA.data.payload).rows.single().onHand.scaled)
                val pulledCashB = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    b.lanBusiness.pull(obsCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB)), preOriginCashCursor),
                )
                assertEquals(122_800L, assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(pulledCashB.data.payload)).session.expectedCash.minor)

                exchange.putText("client2.c01-sale-committed", saleId.value)
                exchange.putText("client2.c01-done", "done")
                exchange.await("clients.release")
                assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
                b.lanBusiness.logout(obsCreds)
            } finally {
                ui2.close()
                obsTokens.destroy()
            }
            return
        }

        val (creds, tokens) = signInDirect(b.lanBusiness, "cashier.a", CASHIER_A_PASSWORD)
        try {
            val wrongProfile = b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.KITCHEN, LocalStockCommands.quantities(skuA))
            assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, assertIs<LocalMasterChangesReplyV1.Unavailable>(wrongProfile).reason)

            val deniedCostResult = runCatching {
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.costs(skuA))
            }
            if (deniedCostResult.isFailure) {
                val rpc = assertIs<RpcFailure>(deniedCostResult.exceptionOrNull())
                assertEquals(RpcFailureKind.Unauthorized, rpc.kind, "Expected Unauthorized RPC refusal for cost snapshot")
            } else {
                assertEquals(
                    LocalMasterChangesFailureV1.AUTHORIZATION_DENIED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(deniedCostResult.getOrThrow()).reason,
                )
            }

            val otherCashSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashB))),
            )
            assertIs<LocalCashReadResultV1.NotAvailable>(LocalCashReadCodec.decode(otherCashSnap.data.payload))

            val qBefore1 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuA)),
            )
            val qBefore2 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuA)),
            )
            assertEquals(qBefore1.cursor.branchRevision, qBefore2.cursor.branchRevision)
            assertEquals(qBefore1.cursor.sequence, qBefore2.cursor.sequence)

            val saleId = DomainId(exchange.awaitText("client2.c01-staged"))
            val relatedSelectors = listOf(
                LocalStockCommands.quantities(skuA),
                LocalStockCommands.quantities(skuB),
                LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)),
                LocalCashReadCodec.request(LocalCashQueryV1.Session(cashA)),
            )
            val initialBatch = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(
                b.lanBusiness.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, relatedSelectors),
            )
            val preSaleSkuACursor = initialBatch.snapshots[0].cursor
            val preSalePaidCursor = initialBatch.snapshots[2].cursor
            assertEquals(12L, LocalStockQueries.decodeQuantities(initialBatch.snapshots[0].data.payload).rows.single().onHand.scaled)
            assertEquals(10L, LocalStockQueries.decodeQuantities(initialBatch.snapshots[1].data.payload).rows.single().onHand.scaled)
            assertFalse(LocalCollectionReadCodec.decode(initialBatch.snapshots[2].data.payload) is LocalCollectionReadResultV1.PaidSale)
            assertEquals(100_000L, assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(initialBatch.snapshots[3].data.payload)).session.expectedCash.minor)

            exchange.putText("client1.c01-ready", "ready")
            exchange.awaitText("c01.barrier-go")

            var sawAfterSale = false
            var observations = 0
            withTimeout(120_000L) {
                while (!sawAfterSale) {
                    val reply = try {
                        b.lanBusiness.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, relatedSelectors)
                    } catch (rpc: RpcFailure) {
                        if (rpc.kind == RpcFailureKind.Unauthorized || rpc.kind == RpcFailureKind.DeadlineExceeded) {
                            delay(250)
                            continue
                        }
                        throw rpc
                    }
                    if (reply is LocalMasterChangesBatchReplyV1.Unavailable) {
                        assertTrue(
                            reply.reason == LocalMasterChangesFailureV1.STORAGE_UNCERTAIN ||
                                reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED ||
                                reply.reason == LocalMasterChangesFailureV1.SERVICE_BUSY,
                            "Unexpected non-transient batch refusal: ${reply.reason}",
                        )
                        delay(250)
                        continue
                    }
                    val batch = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(reply, "Unexpected batch reply: $reply")
                    observations++
                    val c0 = batch.snapshots[0].cursor
                    batch.snapshots.forEach { snap ->
                        assertEquals(c0.branchRevision, snap.cursor.branchRevision)
                        assertEquals(c0.sequence, snap.cursor.sequence)
                        assertEquals(c0.journalHash, snap.cursor.journalHash)
                        assertEquals(batch.snapshots[0].data.observedAt, snap.data.observedAt)
                    }
                    val onHandA = LocalStockQueries.decodeQuantities(batch.snapshots[0].data.payload).rows.single().onHand.scaled
                    val onHandB = LocalStockQueries.decodeQuantities(batch.snapshots[1].data.payload).rows.single().onHand.scaled
                    val paidResult = LocalCollectionReadCodec.decode(batch.snapshots[2].data.payload)
                    val ownCash = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(batch.snapshots[3].data.payload)).session.expectedCash.minor
                    assertEquals(100_000L, ownCash)

                    if (paidResult is LocalCollectionReadResultV1.PaidSale) {
                        assertEquals(11L, onHandA)
                        assertEquals(9L, onHandB)
                        assertEquals(22_800L, paidResult.value.payable.minor)
                        sawAfterSale = true
                    } else {
                        assertEquals(12L, onHandA)
                        assertEquals(10L, onHandB)
                    }
                    if (!sawAfterSale) delay(250)
                }
            }
            assertTrue(observations >= 1)
            exchange.awaitText("client2.c01-sale-committed")

            val pulledA = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuA), preSaleSkuACursor),
            )
            assertEquals(11L, LocalStockQueries.decodeQuantities(pulledA.data.payload).rows.single().onHand.scaled)
            val pulledSale = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)), preSalePaidCursor),
            )
            assertEquals(22_800L, assertIs<LocalCollectionReadResultV1.PaidSale>(LocalCollectionReadCodec.decode(pulledSale.data.payload)).value.payable.minor)
            val unchanged = assertIs<LocalMasterChangesReplyV1.Unchanged>(
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuA), pulledA.cursor),
            )
            assertEquals(pulledA.cursor, unchanged.cursor)

            exchange.putText("client1.c01-done", "done")
            exchange.await("clients.release")
            b.lanBusiness.logout(creds)
        } finally {
            tokens.destroy()
        }
    }

    private suspend fun handleC02(role: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(FPagesFixturePayload.serializer(), exchange.awaitText("fpages.fixtures"))
        val skuIds = fx.skuIds.map { DomainId(it) }
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val pw = if (role == "client1") CASHIER_A_PASSWORD else CASHIER_B_PASSWORD
        val (creds, tokens) = signInDirect(b.lanBusiness, login, pw)
        try {
            if (role == "client2") {
                val s0 = readAllSkuPagesPinned(b.lanBusiness, creds, limit = 3)
                assertEquals(listOf(3, 3, 1), s0.pageSizes)
                assertEquals((1..7).map { "LAN-P-0$it" }, s0.items.map { it.code })
                val (s0Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds.subList(1, 8))
                assertEquals(28L, s0Qty.values.sum())
                exchange.putText("client2.c02-s0-verified", s0.cut.sequence.value.toString())

                exchange.awaitText("master.c02-s2-committed")
                val s2 = readAllSkuPagesPinned(b.lanBusiness, creds, limit = 3)
                assertEquals(listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"), s2.items.filter { it.active == true }.map { it.code })
                val (s2Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
                assertEquals(7L, s2Qty[skuIds[2]])
                assertEquals(0L, s2Qty[skuIds[4]])
                assertEquals(39L, s2Qty.values.sum())
                exchange.putText("client2.c02-done", "done")
                exchange.await("clients.release")
                b.lanBusiness.logout(creds)
                return
            }

            val s0 = readAllSkuPagesPinned(b.lanBusiness, creds, limit = 3)
            assertEquals(listOf(3, 3, 1), s0.pageSizes)
            assertEquals((1..7).map { "LAN-P-0$it" }, s0.items.map { it.code })
            val (s0Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds.subList(1, 8))
            assertEquals(28L, s0Qty.values.sum())

            val page1S0 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuPageRequest(after = null, limit = 3), expectedCut = null),
            )
            val page1Decoded = LocalConfigurationCodec.decodePage(page1S0.data.payload)
            assertEquals(listOf("LAN-P-01", "LAN-P-02", "LAN-P-03"), page1Decoded.items.map { it.code })
            val nextAfterS0 = checkNotNull(page1Decoded.nextAfter)
            assertEquals(s0.cut.sequence, page1S0.cursor.sequence)

            exchange.putText("client1.c02-page1-s0-fixed", "fixed")
            exchange.awaitText("master.c02-s1-committed")

            val stalePage2 = b.lanBusiness.snapshot(
                creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                skuPageRequest(after = nextAfterS0, limit = 3),
                expectedCut = page1S0.cursor,
            )
            assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, assertIs<LocalMasterChangesReplyV1.Unavailable>(stalePage2).reason)

            val s1 = readAllSkuPagesPinned(b.lanBusiness, creds, limit = 3)
            assertEquals(listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"), s1.items.filter { it.active == true }.map { it.code })
            assertEquals(false, s1.items.single { it.code == "LAN-P-04" }.active)
            val (s1Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
            assertEquals(10L, s1Qty[skuIds[0]])
            assertEquals(0L, s1Qty[skuIds[4]])
            assertEquals(34L, s1Qty.values.sum())

            val pulledS1Page1 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuPageRequest(after = null, limit = 3), page1S0.cursor),
            )
            assertEquals(listOf("LAN-P-00", "LAN-P-01", "LAN-P-02"), LocalConfigurationCodec.decodePage(pulledS1Page1.data.payload).items.map { it.code })
            assertEquals(s1.cut.sequence, pulledS1Page1.cursor.sequence)

            val page1S1 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuPageRequest(after = null, limit = 3), expectedCut = null),
            )
            val nextAfterS1 = checkNotNull(LocalConfigurationCodec.decodePage(page1S1.data.payload).nextAfter)
            exchange.putText("client1.c02-page1-s1-fixed", "fixed")
            exchange.awaitText("master.c02-s2-committed")

            val stalePage2S1 = b.lanBusiness.snapshot(
                creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                skuPageRequest(after = nextAfterS1, limit = 3),
                expectedCut = page1S1.cursor,
            )
            assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, assertIs<LocalMasterChangesReplyV1.Unavailable>(stalePage2S1).reason)

            val s2 = readAllSkuPagesPinned(b.lanBusiness, creds, limit = 3)
            assertEquals(listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"), s2.items.filter { it.active == true }.map { it.code })
            val (s2Qty, s2CutAfter) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
            assertEquals(7L, s2Qty[skuIds[2]])
            assertEquals(0L, s2Qty[skuIds[4]])
            assertEquals(39L, s2Qty.values.sum())
            assertEquals(s2.cut.sequence, s2CutAfter.sequence)

            exchange.putText("client1.c02-done", "done")
            exchange.await("clients.release")
            b.lanBusiness.logout(creds)
        } finally {
            tokens.destroy()
        }
    }

    private suspend fun handleC03(role: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(FPagesFixturePayload.serializer(), exchange.awaitText("fpages.fixtures"))
        val skuIds = fx.skuIds.map { DomainId(it) }
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val pw = if (role == "client1") CASHIER_A_PASSWORD else CASHIER_B_PASSWORD
        val (creds, tokens) = signInDirect(b.lanBusiness, login, pw)
        try {
            val s0 = readAllSkuPagesPinned(b.lanBusiness, creds, limit = 3)
            assertEquals(listOf(3, 3, 1), s0.pageSizes)
            assertEquals(listOf("LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-04", "LAN-P-05", "LAN-P-06", "LAN-P-07"), s0.items.map { it.code })
            assertEquals(listOf("same", "مشترك", "same", "مشترك", "same", "مشترك", "same"), s0.items.map { it.names?.english })
            assertEquals(listOf("same", "مشترك", "same", "مشترك", "same", "مشترك", "same"), s0.items.map { it.names?.arabic })
            assertTrue(s0.pageBytes.all { it in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_PROJECTION_BYTES_V1 })

            val (quantities, qCut) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds.subList(1, 8))
            assertEquals(28L, quantities.values.sum())
            assertEquals(s0.cut.sequence, qCut.sequence)

            val page2Req = skuPageRequest(after = skuIds[3], limit = 3)
            val p2First = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, page2Req, expectedCut = s0.cut),
            )
            val p2Repeat = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, page2Req, expectedCut = s0.cut),
            )
            assertEquals(p2First.cursor.projectionDigest, p2Repeat.cursor.projectionDigest)
            assertEquals(listOf("LAN-P-04", "LAN-P-05", "LAN-P-06"), LocalConfigurationCodec.decodePage(p2Repeat.data.payload).items.map { it.code })

            val exactIdSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(
                    creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, id = skuIds[4], limit = 1))),
                    expectedCut = s0.cut,
                ),
            )
            val exactDetail = assertIs<LocalConfigurationDetailV1.Sku>(LocalConfigurationCodec.decodePage(exactIdSnap.data.payload).detail)
            assertEquals("LAN-P-04", exactDetail.code)
            assertEquals("مشترك", exactDetail.names.arabic)

            val barcodeSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(
                    creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, limit = 1, barcode = "622000000004"))),
                    expectedCut = s0.cut,
                ),
            )
            val barcodeDetail = assertIs<LocalConfigurationDetailV1.Sku>(LocalConfigurationCodec.decodePage(barcodeSnap.data.payload).detail)
            assertEquals(skuIds[4], barcodeDetail.skuId)
            assertEquals("LAN-P-04", barcodeDetail.code)

            val unknownQuery = b.lanBusiness.snapshot(
                creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                ReadRequest(ReadKey("pos.unknown.selector", 1), StoredBytes("{}".encodeToByteArray())),
            )
            assertEquals(LocalMasterChangesFailureV1.UNKNOWN_QUERY, assertIs<LocalMasterChangesReplyV1.Unavailable>(unknownQuery).reason)

            val malformedPayload = b.lanBusiness.snapshot(
                creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                ReadRequest(LocalConfigurationProfile.QUERY, StoredBytes("{\"bad\":true}".encodeToByteArray())),
            )
            assertEquals(LocalMasterChangesFailureV1.MALFORMED_REQUEST, assertIs<LocalMasterChangesReplyV1.Unavailable>(malformedPayload).reason)

            exchange.putText("$role.c03-done", "done")
            exchange.await("clients.release")
            b.lanBusiness.logout(creds)
        } finally {
            tokens.destroy()
        }
    }

    private suspend fun handleC04(role: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(FPagesFixturePayload.serializer(), exchange.awaitText("fpages.fixtures"))
        val skuIds = fx.skuIds.map { DomainId(it) }
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val pw = if (role == "client1") CASHIER_A_PASSWORD else CASHIER_B_PASSWORD
        val (creds, tokens) = signInDirect(b.lanBusiness, login, pw)
        try {
            val allSkusSelector = skuPageRequest(after = null, limit = 10)
            val s0Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkusSelector),
            )
            assertEquals((1..7).map { "LAN-P-0$it" }, LocalConfigurationCodec.decodePage(s0Snap.data.payload).items.map { it.code })
            val s0Sku02Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuIds[2]), expectedCut = s0Snap.cursor),
            )
            assertEquals(2L, LocalStockQueries.decodeQuantities(s0Sku02Snap.data.payload).rows.single().onHand.scaled)
            val s0Sku04Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuIds[4]), expectedCut = s0Snap.cursor),
            )
            assertEquals(4L, LocalStockQueries.decodeQuantities(s0Sku04Snap.data.payload).rows.single().onHand.scaled)

            exchange.putText("$role.c04-s0-saved", s0Snap.cursor.sequence.value.toString())
            exchange.awaitText("master.c04-s2-committed")

            val futureCursor = s0Snap.cursor.copy(
                branchRevision = Revision(s0Snap.cursor.branchRevision.value + 999),
                sequence = JournalSequence(s0Snap.cursor.sequence.value + 999),
            )
            val forgedFuture = b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkusSelector, futureCursor)
            assertEquals(LocalMasterChangesFailureV1.MALFORMED_REQUEST, assertIs<LocalMasterChangesReplyV1.Unavailable>(forgedFuture).reason)

            assertFailsWith<IllegalArgumentException> {
                LocalMasterProjectionCacheV1.rehydrate(
                    s0Snap.data.payload,
                    s0Snap.cursor.branchRevision,
                    s0Snap.data.observedAt,
                    s0Snap.cursor.copy(projectionDigest = PayloadDigest("0".repeat(64))),
                )
            }

            val pulledSkus = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkusSelector, s0Snap.cursor),
            )
            val s2Page = LocalConfigurationCodec.decodePage(pulledSkus.data.payload)
            assertEquals(
                listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"),
                s2Page.items.filter { it.active == true }.map { it.code },
            )
            assertEquals(false, s2Page.items.single { it.code == "LAN-P-04" }.active)

            val pulledSku02 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuIds[2]), s0Sku02Snap.cursor),
            )
            assertEquals(7L, LocalStockQueries.decodeQuantities(pulledSku02.data.payload).rows.single().onHand.scaled)

            val pulledSku04 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, LocalStockCommands.quantities(skuIds[4]), s0Sku04Snap.cursor),
            )
            assertEquals(0L, LocalStockQueries.decodeQuantities(pulledSku04.data.payload).rows.sumOf { it.onHand.scaled })

            val (s2Qty, s2Cut) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds)
            assertEquals(39L, s2Qty.values.sum())
            assertEquals(pulledSkus.cursor.sequence, s2Cut.sequence)
            val unchanged = assertIs<LocalMasterChangesReplyV1.Unchanged>(
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkusSelector, pulledSkus.cursor),
            )
            assertEquals(pulledSkus.cursor, unchanged.cursor)

            exchange.putText("$role.c04-done", "done")
            exchange.await("clients.release")
            b.lanBusiness.logout(creds)
        } finally {
            tokens.destroy()
        }
    }
}
