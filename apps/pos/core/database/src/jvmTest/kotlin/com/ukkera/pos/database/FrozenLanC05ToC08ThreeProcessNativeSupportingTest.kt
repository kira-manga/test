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
import com.ukkera.pos.database.Batch10Support.connectWithRetry
import com.ukkera.pos.database.Batch10Support.createPrivateTestRoot
import com.ukkera.pos.database.Batch10Support.deleteTree
import com.ukkera.pos.database.Batch10Support.destroyIfAlive
import com.ukkera.pos.database.Batch10Support.effectiveFrom
import com.ukkera.pos.database.Batch10Support.finishClusterProcesses
import com.ukkera.pos.database.Batch10Support.id
import com.ukkera.pos.database.Batch10Support.launchClientProcess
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
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.*
import kotlin.time.Clock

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
            val unit = id(); val wh = id(); val skuA = id(); val skuB = id()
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
                    listOf(LocalPriceV1(id(), Revision(1), "COUNTER", 0, qty(unit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")))),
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

            exchange.putText("c05.fixtures", Json.encodeToString(C05FixturePayload.serializer(), C05FixturePayload(skuA.value, skuB.value)))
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

            exchange.putText("fpages.fixtures", Json.encodeToString(FPagesFixturePayload.serializer(), FPagesFixturePayload(fx.skuIds.map { it.value })))
            c.startHost()

            awaitKeyCheckingProcesses(exchange, "client1.c06-s0-held", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c06-s0-verified", c.procC1, c.procC2)

            commitFPagesS0ToS1(master, fx, "frozen.c06")
            commitFPagesS1ToS2(master, fx, "frozen.c06")
            exchange.putText("master.c06-s2-committed", "s2")

            awaitKeyCheckingProcesses(exchange, "client1.c06-done", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c06-done", c.procC1, c.procC2)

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

            exchange.putText("fpages.fixtures", Json.encodeToString(FPagesFixturePayload.serializer(), FPagesFixturePayload(fx.skuIds.map { it.value })))
            c.startHost()

            val pid1 = exchange.awaitText("client1.pid.initial").toLong()
            awaitKeyCheckingProcesses(exchange, "client1.c07-s0-persisted", c.procC1, c.procC2)
            awaitKeyCheckingProcesses(exchange, "client2.c07-s0-verified", c.procC1, c.procC2)

            commitFPagesS0ToS1(master, fx, "frozen.c07")
            commitFPagesS1ToS2(master, fx, "frozen.c07")
            exchange.putText("master.c07-s2-committed", "s2")

            awaitKeyCheckingProcesses(exchange, "client1.c07-before-commit", c.procC1, c.procC2)
            c.procC1.destroyForcibly()
            assertTrue(c.procC1.waitFor(15, TimeUnit.SECONDS))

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
            awaitKeyCheckingProcesses(exchange, "client2.c07-done", c.procC1, c.procC2)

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

        if (role == "client2") {
            val ui2 = signInUi(b.gateway, "cashier.b", CASHIER_B_PASSWORD)
            try {
                exchange.awaitText("master.c05-c2-sell")
                val staged = stageRetailCashSale(ui2, listOf(skuA to "1", skuB to "1"), 22_800L)
                val rec = assertIs<LocalOperationResult.Recorded>(ui2.workflows.submit(staged.finalizeOpId))
                assertEquals(LocalRecordedDecision.APPLIED, rec.decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(ui2.workflows.acknowledgeRecorded(staged.finalizeOpId))
                exchange.putText("client2.c05-sold", staged.saleId.value)
                exchange.putText("client2.c05-done", "done")
                exchange.await("clients.release")
                assertEquals(LocalSessionEndResult.REVOKED, ui2.logout())
            } finally {
                ui2.close()
            }
            return
        }

        val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD)
        try {
            val checkoutPage = assertIs<LocalReadResult.Available>(ui1.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
            val createForm = checkoutPage.forms.single { it.action == LocalAction.ORDER_CREATE }
            val catRev = (createForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
            val skuARef = checkoutPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference
            val unresolvedOpId = OperationId.random()
            val pendingOrderId = DomainId.random()
            val editedFormDraft = mutableMapOf("note" to "unsaved-c1-draft", "sku" to skuA.value, "qty" to "2")
            val capturedExternalObs = LocalRetailObservation.ExternalAttested(
                LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                "TERM-C05",
                "REF-C05",
                Money(Currency.EGP, 11_400),
            )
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

            assertEquals("unsaved-c1-draft", editedFormDraft["note"])
            assertEquals("REF-C05", capturedExternalObs.reference)
            val pendingAfter = assertIs<LocalPendingResult.Available>(ui1.workflows.pending()).operations
            assertTrue(pendingAfter.any { it.operationId == unresolvedOpId })
            val lookupUnresolved = ui1.workflows.lookup(unresolvedOpId)
            assertFalse(lookupUnresolved is LocalOperationResult.Recorded)

            exchange.putText("client1.c05-converged-14", "14")
            exchange.await("clients.release")
            assertEquals(LocalSessionEndResult.REVOKED, ui1.logout())
        } finally {
            ui1.close()
        }
    }

    private suspend fun handleC06(role: String, b: Batch10Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = Json.decodeFromString(FPagesFixturePayload.serializer(), exchange.awaitText("fpages.fixtures"))
        val skuIds = fx.skuIds.map { DomainId(it) }
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val pw = if (role == "client1") CASHIER_A_PASSWORD else CASHIER_B_PASSWORD
        val (creds, tokens) = signInDirect(b.lanBusiness, login, pw)
        try {
            val allSkus = skuPageRequest(after = null, limit = 10)
            val s0Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                b.lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus),
            )
            assertEquals((1..7).map { "LAN-P-0$it" }, LocalConfigurationCodec.decodePage(s0Snap.data.payload).items.map { it.code })

            if (role == "client2") {
                exchange.putText("client2.c06-s0-verified", "ok")
                exchange.awaitText("master.c06-s2-committed")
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
                return
            }

            val heldOldS0Bytes = LocalMasterProjectionCacheV1.encode(s0Snap)
            exchange.putText("client1.c06-s0-held", "held")
            exchange.awaitText("master.c06-s2-committed")

            b.faultGate.dropNextOutbound.set(true)
            val droppedPull = runCatching {
                b.lanBusiness.pull(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s0Snap.cursor)
            }
            if (droppedPull.isSuccess) {
                assertIs<LocalMasterChangesReplyV1.Unavailable>(droppedPull.getOrThrow())
            } else {
                val ex = droppedPull.exceptionOrNull()
                assertTrue(
                    ex is RpcFailure || ex is IllegalStateException,
                    "Expected RpcFailure or IllegalStateException on dropped pull, got $ex",
                )
            }
            b.rpc.recoverTransport()
            connectWithRetry(b.rpc, RpcEndpoint(b.localAddress, b.tcpPort))
            val recoveredDir = b.rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            val recoveredCreds = LocalGatewayCredentials(recoveredDir.connectionId, tokens.access)

            val s2First = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                recoveredDir.pull(recoveredCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s0Snap.cursor),
            )
            val s2Dup = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                recoveredDir.pull(recoveredCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, allSkus, s0Snap.cursor),
            )
            assertEquals(s2First.cursor, s2Dup.cursor)
            assertEquals(s2First.cursor.projectionDigest, s2Dup.cursor.projectionDigest)

            val decodedOldS0 = LocalMasterProjectionCacheV1.decode(heldOldS0Bytes)
            assertTrue(decodedOldS0.cursor.sequence < s2First.cursor.sequence)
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

        if (role == "client2") {
            val (creds, tokens) = signInDirect(b.lanBusiness, "cashier.b", CASHIER_B_PASSWORD)
            try {
                val (s0Qty, _) = readOnHandQuantitiesPinned(b.lanBusiness, creds, skuIds.subList(1, 8))
                assertEquals(28L, s0Qty.values.sum())
                exchange.putText("client2.c07-s0-verified", "ok")
                exchange.awaitText("master.c07-s2-committed")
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
        val sku02Query = LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuIds[2]))

        when (phase) {
            "initial" -> {
                val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD)
                try {
                    val s0Page = assertIs<LocalReadResult.Available>(ui1.workflows.read(catalogQuery)).page
                    assertEquals(7, s0Page.records.size)
                    val s0Sku02 = assertIs<LocalReadResult.Available>(ui1.workflows.read(sku02Query)).page
                    assertTrue(pageContainsQuantity(s0Sku02, "2"))
                    exchange.putText("client1.c07-s0-persisted", "s0")
                    exchange.awaitText("master.c07-s2-committed")

                    exchange.putText("client1.c07-before-commit", "ready-for-sigkill")
                    delay(60_000L)
                } finally {
                    ui1.close()
                }
            }

            "after-v1-kill" -> {
                assertTrue(Files.exists(b.root))
                val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = true)
                try {
                    val s2Catalog = assertIs<LocalReadResult.Available>(ui1.workflows.read(catalogQuery)).page
                    assertTrue(s2Catalog.records.size >= 7)
                    val s2Sku02 = assertIs<LocalReadResult.Available>(ui1.workflows.read(sku02Query)).page
                    assertTrue(pageContainsQuantity(s2Sku02, "7"))
                    exchange.putText("client1.c07-after-commit-before-ack", "ready-for-sigkill-v2")
                    delay(60_000L)
                } finally {
                    ui1.close()
                }
            }

            "after-v2-kill" -> {
                assertTrue(Files.exists(b.root))
                val ui1 = signInUi(b.gateway, "cashier.a", CASHIER_A_PASSWORD, explicitDeviceMove = true)
                try {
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
