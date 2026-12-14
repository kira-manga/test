package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.FoodStationDeliveryMode
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*

/**
 * Reproducible local mixed business workload and capacity qualification (#38, #198, #471):
 * - Exercises genuine client-to-durable protected endpoint commands (clothing & supermarket retail
 *   orders/updates/reservations, restaurant food drafts & quoted adds, and warehouse stock transfers)
 *   plus indexed catalog/stock/order/food reads over real Room/SQLite (`TRUNCATE` + `synchronous=FULL`)
 *   and `LocalBranchCommerceRegistry`.
 * - Measures exact nearest-rank p50, p95, p99, max latencies, journal events per transaction, and
 *   same-master cold-restart ready time (`Q-PERF-01`, `Q-PERF-02`, `Q-PERF-07` non-device JVM boundary).
 * - Emits validated machine-readable `LOAD_METRICS_JSON` and writes `build/reports/pos-capacity/`
 *   with explicit separate tracking for physical device hardware (#63/#61) and Central sync (held).
 */
class LocalBusinessWorkloadCapacityNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, count: Long) = Quantity(unit, count, 0)
    private val effectiveFrom = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private suspend fun timedExecute(
        f: FoodRefundResolverNativeFixture,
        creds: LocalGatewayCredentials,
        request: MutationRequest,
        latenciesMs: MutableList<Double>,
        kindBucket: MutableList<Double>? = null,
    ): MutationReply.Recorded {
        val t0 = System.nanoTime()
        val reply = committed(f.executeAs(creds, request))
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
        latenciesMs += elapsedMs
        kindBucket?.add(elapsedMs)
        return reply
    }

    private suspend fun timedRead(
        f: FoodRefundResolverNativeFixture,
        creds: LocalGatewayCredentials,
        request: ReadRequest,
        latenciesMs: MutableList<Double>,
        kindBucket: MutableList<Double>? = null,
    ): StoredBytes {
        val t0 = System.nanoTime()
        val reply = assertIs<ReadReply.Data>(f.readAs(creds, request), request.query.toString())
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
        latenciesMs += elapsedMs
        kindBucket?.add(elapsedMs)
        return reply.payload
    }

    private data class CashierLane(
        val actorId: DomainId,
        val drawerId: DomainId,
        val cashSessionId: DomainId,
        val isSupervisor: Boolean,
    )

    private enum class CapacityDatasetProfile(
        val id: String,
        val retailSkuCount: Int,
        val openRetailOrderCount: Int,
        val openFoodOrderCount: Int,
        val reopenRunawayMs: Double,
    ) {
        SMALL_REGRESSION("P0-local-nondevice-regression-10sku", retailSkuCount = 8, openRetailOrderCount = 10, openFoodOrderCount = 6, reopenRunawayMs = 60_000.0),
        P0_ORIGINAL("P0-single-device-5000sku-100open", retailSkuCount = 4_998, openRetailOrderCount = 80, openFoodOrderCount = 20, reopenRunawayMs = 300_000.0),
        P1_ORDINARY("P1-ordinary-branch-25000sku-500open", retailSkuCount = 24_998, openRetailOrderCount = 400, openFoodOrderCount = 100, reopenRunawayMs = 900_000.0),
        ;

        companion object {
            fun selected(): CapacityDatasetProfile {
                val raw = System.getProperty("pos.capacity.profile")?.trim()?.uppercase().orEmpty()
                return when (raw) {
                    "", "SMALL", "SMALL_REGRESSION" -> SMALL_REGRESSION
                    "P0", "P0_ORIGINAL" -> P0_ORIGINAL
                    "P1", "P1_ORDINARY" -> P1_ORDINARY
                    else -> error("Unsupported pos.capacity.profile=$raw (expected SMALL_REGRESSION, P0_ORIGINAL, or P1_ORDINARY)")
                }
            }
        }
    }

    @Test
    fun localMixedBusinessWorkloadMeasuresPercentilesReconcilesAndSurvivesColdRestart(): Unit = runBlocking {
        val dataset = CapacityDatasetProfile.selected()
        val station = id()
        val f = FoodRefundResolverNativeFixture(station)
        try {
            f.install()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val each = id()
            val whMain = id()
            val whBack = id()
            val drawer = id()
            val cash = id()

            suspend fun publish(p: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
                val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(p)).value
                val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
                return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    f.publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
            }
            suspend fun config(body: LocalConfigurationRequestV1) =
                committed(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(body))))

            // 0. Initialize the fresh empty stock subsystem BEFORE importing a large branch catalog
            //    so the fresh-stock estate commitment reflects an empty branch rather than thousands
            //    of pre-imported catalog rows.
            committed(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.load471.init")))

            // 1. Seed reproducible mixed retail (clothing + supermarket) & food catalog + opening stock.
            val retailSkuBarcodes = LinkedHashMap<DomainId, String>(dataset.retailSkuCount)
            val retailDefs = (1..dataset.retailSkuCount).map { idx ->
                val skuId = id()
                val code = if (idx % 2 == 1) "CLTH-$idx" else "SMKT-$idx"
                val barcode = "622100${idx.toString().padStart(6, '0')}"
                val unitPrice = "${20 + (idx % 20) * 5}.00"
                retailSkuBarcodes[skuId] = barcode
                LocalPublishedSkuV1(
                    company, id(), skuId, id(), Revision(1), Revision(1),
                    LocalNamesV1("Synthetic $code", "صنف $code"), code, listOf(barcode), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, unitPrice), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
            }
            val retailSkus = retailDefs.map { it.skuId }
            val stockedRetailSkus = retailSkus.take(minOf(retailSkus.size, 8))

            val ingredientSku = id()
            val foodOutputSku = id()
            val foodDefs = listOf(ingredientSku, foodOutputSku).map { sku ->
                val isFood = sku == foodOutputSku
                LocalPublishedSkuV1(
                    company, id(), sku, id(), Revision(1), Revision(1),
                    LocalNamesV1(if (isFood) "Synthetic Cafe Plate" else "Synthetic Cafe Ingredient", "صنف مطعم"),
                    if (isFood) "FOOD-PLATE-1" else "FOOD-ING-1", emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, if (isFood) LocalFulfillmentV1.MADE_TO_ORDER else LocalFulfillmentV1.RETAIL,
                    false, !isFood, isFood, true, emptyList(),
                    if (isFood) listOf(
                        LocalPriceV1(
                            id(), Revision(1), "DINE_IN", 0, qty(each, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ) else emptyList(),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
            }
            val allSkuDefs = retailDefs + foodDefs
            if (dataset == CapacityDatasetProfile.SMALL_REGRESSION) {
                for (def in allSkuDefs) {
                    val signed = publish(
                        CompanyBusinessPublicationProposal(
                            company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                            def.publicationId, def.skuId, LocalConfigurationCodec.canonicalPublication(def),
                        ),
                    ).readNativeCompanySku()
                    config(LocalConfigurationRequestV1.InstallCompanySku(signed))
                }
            } else {
                val batchItems = allSkuDefs.map { def ->
                    CompanyCatalogBatchItemProposal(
                        def.publicationId, def.skuId, LocalConfigurationCodec.canonicalPublication(def),
                    )
                }
                val batchOut = assertIs<LocalCompanyAuthorityResult.Value<CompanyCatalogBatchOutput>>(
                    f.publications.publishCatalogBatch(
                        CompanyCatalogBatchProposal(company, id(), batchItems),
                        "head.one",
                        "synthetic-head-pass-2026".toCharArray(),
                    ),
                ).value
                val sigByPub = batchOut.itemSignatures.associateBy { it.publicationId }
                val signedAll = allSkuDefs.map { def ->
                    val sig = sigByPub.getValue(def.publicationId)
                    LocalSignedSkuV1(def, sig.signingKeyId, sig.signatureHex)
                }
                for (chunk in signedAll.chunked(LocalConfigurationBatchProfileV1.MAX_SKUS_PER_BATCH)) {
                    committed(f.execute(LocalConfigurationBatchCodec.command(op(), LocalConfigurationBatchRequestV1(chunk))))
                }
                f.login()
            }
            val totalSkuCount = allSkuDefs.size

            val activity = LocalPublishedCompanyActivityProfileV1(
                company, id(), id(), Revision(1),
                setOf(LocalSalesActivity.RESTAURANT, LocalSalesActivity.CLOTHING, LocalSalesActivity.SUPERMARKET),
            )
            val signedActivity = publish(activity.toNativeCompanyActivityProposal()).readNativeCompanyActivityProfile()
            committed(
                f.execute(
                    LocalBranchActivityCodecV1.activateInitial(
                        op(),
                        LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                    ),
                ),
            )
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whMain, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whBack, LocalNamesV1("Back WH", "المخزن الخلفي"), true)))
            config(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, whMain, true)))
            config(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, whMain, true)))

            val initialStockQty = maxOf(100L, dataset.openRetailOrderCount * 4L + 100L)
            for (sku in stockedRetailSkus + ingredientSku) {
                val basis = id()
                val alloc = id()
                config(
                    LocalConfigurationRequestV1.ApproveReceiving(
                        LocalReceivingApprovalV1(
                            basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                            listOf(LocalApprovedStockLineV1(alloc, sku, whMain, qty(each, initialStockQty), money(100_000), false)),
                        ),
                    ),
                )
                committed(
                    f.execute(
                        LocalStockRelationalCommandsV2.opening(
                            op(),
                            LocalGoodsReceiptRequest(
                                id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
                                listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, whMain, qty(each, initialStockQty), null, null, null, LocalReceiptDisposition.RELEASED, money(100_000))),
                                "synthetic.load471.opening",
                            ),
                        ),
                    ),
                )
            }

            val recipeId = id()
            val choiceId = id()
            val routeKey = id()
            val recipe = LocalPublishedFoodRecipeV1(
                company, id(), recipeId, Revision(1), foodOutputSku, Revision(1), qty(each, 1), qty(each, 1),
                listOf(
                    LocalFoodRecipeChoiceV1(
                        choiceId, LocalNamesV1("Standard", "عادي"), emptyList(),
                        listOf(LocalFoodIngredientDefinitionV1(id(), ingredientSku, Revision(1), qty(each, 1))),
                        listOf(routeKey), foodOutputSku,
                    ),
                ),
                true,
            )
            val signedRecipe = publish(
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.FOOD_RECIPE_V1,
                    recipe.publicationId, recipeId, LocalFoodConfigurationCodecV1.canonicalPublication(recipe),
                ),
            ).readNativeCompanyFoodRecipe()
            committed(f.execute(LocalFoodConfigurationCodecV1.command(op(), LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(station, LocalNamesV1("Kitchen", "مطبخ"), FoodStationDeliveryMode.DISPLAY, true)))))
            committed(f.execute(LocalFoodConfigurationCodecV1.command(op(), LocalFoodConfigurationRequestV1.InstallRecipe(signedRecipe))))
            committed(f.execute(LocalFoodConfigurationCodecV1.command(op(), LocalFoodConfigurationRequestV1.Route(null, LocalFoodRecipeRouteV1(id(), recipeId, Revision(1), LocalSalesActivity.RESTAURANT, LocalSalesChannel.DINE_IN, whMain, listOf(LocalFoodRouteTargetV1(routeKey, station)), true)))))

            val minCashiersProp = System.getProperty("pos.capacity.minCashiers")?.trim()?.toIntOrNull() ?: 1
            val requiredCashiers = maxOf(
                minCashiersProp,
                (dataset.openRetailOrderCount + LocalSalesStoreProfile.MAX_OPEN_WORK - 1) / LocalSalesStoreProfile.MAX_OPEN_WORK,
                (dataset.openFoodOrderCount + LocalSalesStoreProfile.MAX_OPEN_WORK - 1) / LocalSalesStoreProfile.MAX_OPEN_WORK,
            )
            require(requiredCashiers in 1..2) { "Unsupported requiredCashiers=$requiredCashiers (fixture supports 1..2 cashiers)" }

            var lastSessionRefreshNanos = System.nanoTime()
            var supervisorCreds: LocalGatewayCredentials? = null
            if (requiredCashiers >= 2) {
                val cashierActions = setOf(
                    SecurityAction.CASH_OPEN,
                    SecurityAction.CASH_READ,
                    SecurityAction.ORDER_CREATE,
                    SecurityAction.ORDER_EDIT,
                    SecurityAction.ORDER_READ,
                    SecurityAction.COLLECTION_BEGIN,
                    SecurityAction.INVENTORY_QUANTITY_READ,
                    SecurityAction.CATALOG_READ,
                )
                val cashierGrants = cashierActions.map { action ->
                    PermissionGrant(
                        Permission(action, PermissionVerb.PERFORM),
                        f.scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        f.supervisorActor,
                    )
                }
                f.enrollSupervisor(cashierGrants)
                supervisorCreds = f.supervisorCredentials(replaceExisting = true)
            }
            suspend fun refreshSessionsIfNeeded() {
                if (System.nanoTime() - lastSessionRefreshNanos >= 20L * 60L * 1_000_000_000L) {
                    f.login()
                    if (requiredCashiers >= 2) {
                        supervisorCreds = f.supervisorCredentials(replaceExisting = true)
                    }
                    lastSessionRefreshNanos = System.nanoTime()
                }
            }
            fun credsFor(lane: CashierLane): LocalGatewayCredentials =
                if (lane.isSupervisor) checkNotNull(supervisorCreds) else f.credentials

            val cashierLanes = buildList {
                add(CashierLane(f.actor, drawer, cash, isSupervisor = false))
                if (requiredCashiers >= 2) {
                    add(CashierLane(f.supervisorActor, id(), id(), isSupervisor = true))
                }
            }
            for ((laneIdx, lane) in cashierLanes.withIndex()) {
                committed(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(lane.drawerId, "Load test drawer ${laneIdx + 1}", Currency.EGP))))
                committed(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(lane.actorId))))
                committed(
                    f.executeAs(
                        credsFor(lane),
                        LocalSalesCommands.cash(
                            op(),
                            LocalCashRequestV1.Open(
                                lane.cashSessionId, lane.drawerId, Revision(0), Revision(0),
                                BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom),
                            ),
                        ),
                    ),
                )
            }

            val catalogRevision = checkNotNull(
                LocalConfigurationCodec.decodePage(
                    assertIs<ReadReply.Data>(f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU))))).payload,
                ).catalogRevision,
            )
            val foodCatalogRevision = checkNotNull(
                LocalFoodMenuCodecV1.result(
                    assertIs<ReadReply.Data>(f.read(LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload,
                ).catalogRevision,
            )

            // 2. Q-PERF-01: Genuine client-to-durable mixed business commands.
            val commandLatenciesMs = mutableListOf<Double>()
            val retailCreateMs = mutableListOf<Double>()
            val retailReplaceMs = mutableListOf<Double>()
            val retailBeginMs = mutableListOf<Double>()
            val foodDraftMs = mutableListOf<Double>()
            val foodAddMs = mutableListOf<Double>()
            val stockTransferMs = mutableListOf<Double>()
            val retailOrders = mutableListOf<Pair<DomainId, CashierLane>>()
            val foodOrders = mutableListOf<Pair<DomainId, CashierLane>>()
            val reservedPerSku = stockedRetailSkus.associateWith { 0L }.toMutableMap()
            val transferredPerSku = stockedRetailSkus.associateWith { 0L }.toMutableMap()
            var firstMeasuredSeq: Long? = null
            var lastMeasuredSeq = 0L
            val replaceCount = minOf(5, dataset.openRetailOrderCount)

            // Retail orders (clothing + supermarket): CreateOrder -> ReplaceUnlockedOrder -> Begin
            for (i in 0 until dataset.openRetailOrderCount) {
                refreshSessionsIfNeeded()
                val lane = cashierLanes[i % cashierLanes.size]
                val creds = credsFor(lane)
                val sku = stockedRetailSkus[i % stockedRetailSkus.size]
                val act = if (i % 2 == 0) LocalSalesActivity.CLOTHING else LocalSalesActivity.SUPERMARKET
                val orderId = id()
                val sel1 = LocalOrderSelectionV1(act, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision, listOf(LocalOrderLineV1(id(), id(), sku, qty(each, 1))))
                val r1 = timedExecute(f, creds, LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(orderId, sel1)), commandLatenciesMs, retailCreateMs)
                if (firstMeasuredSeq == null) firstMeasuredSeq = r1.sequence.value
                lastMeasuredSeq = r1.sequence.value
                var expectedOrderRev = Revision(0)
                var reservedCount = 1L
                if (i < replaceCount) {
                    val sel2 = LocalOrderSelectionV1(act, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision, listOf(LocalOrderLineV1(id(), id(), sku, qty(each, 2))))
                    val rEdit = timedExecute(f, creds, LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.ReplaceUnlockedOrder(orderId, Revision(0), sel2)), commandLatenciesMs, retailReplaceMs)
                    lastMeasuredSeq = rEdit.sequence.value
                    expectedOrderRev = Revision(1)
                    reservedCount = 2L
                }
                val rBegin = timedExecute(
                    f,
                    creds,
                    LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.Begin(orderId, expectedOrderRev, lane.cashSessionId, Revision(0), id(), id())),
                    commandLatenciesMs,
                    retailBeginMs,
                )
                lastMeasuredSeq = rBegin.sequence.value
                reservedPerSku[sku] = reservedPerSku.getValue(sku) + reservedCount
                retailOrders += orderId to lane
            }

            // Restaurant dine-in orders: CreateDraft + QuotedAdd
            for (i in 0 until dataset.openFoodOrderCount) {
                refreshSessionsIfNeeded()
                val lane = cashierLanes[i % cashierLanes.size]
                val creds = credsFor(lane)
                val foodOrderId = id()
                val rDraft = timedExecute(
                    f,
                    creds,
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(foodOrderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Load Table ${i + 1}")),
                        ),
                    ),
                    commandLatenciesMs,
                    foodDraftMs,
                )
                lastMeasuredSeq = rDraft.sequence.value
                val rAdd = timedExecute(
                    f,
                    creds,
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                foodOrderId, Revision(1), foodCatalogRevision,
                                listOf(LocalFoodPortionSelectionV1(id(), foodOutputSku, recipeId, Revision(1), choiceId, emptyList(), qty(each, 1))),
                            ),
                        ),
                    ),
                    commandLatenciesMs,
                    foodAddMs,
                )
                lastMeasuredSeq = rAdd.sequence.value
                foodOrders += foodOrderId to lane
            }

            // 4 warehouse stock transfers (WH-MAIN -> WH-BACK)
            for (i in 0 until 4) {
                refreshSessionsIfNeeded()
                val sku = stockedRetailSkus[i % stockedRetailSkus.size]
                val qView = LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload,
                )
                val rXfer = timedExecute(
                    f,
                    f.credentials,
                    LocalStockRelationalCommandsV2.transfer(
                        op(),
                        LocalWarehouseTransferRequest(
                            id(), id(), id(),
                            LocalStockPositionRef(sku, whMain, null, StockCustody.RELEASED),
                            whBack, checkNotNull(qView.itemStorageRevision), qty(each, 5), "synthetic.load471.transfer",
                        ),
                    ),
                    commandLatenciesMs,
                    stockTransferMs,
                )
                lastMeasuredSeq = rXfer.sequence.value
                transferredPerSku[sku] = transferredPerSku.getValue(sku) + 5L
            }

            val expectedCommandCount = (dataset.openRetailOrderCount * 2) + replaceCount + (dataset.openFoodOrderCount * 2) + 4
            assertEquals(expectedCommandCount, commandLatenciesMs.size)
            val measuredJournalEvents = (lastMeasuredSeq - checkNotNull(firstMeasuredSeq)) + 1L
            assertTrue(measuredJournalEvents >= expectedCommandCount.toLong())

            // 3a. Q-PERF-02: Indexed local product/SKU lookup timing ONLY (by SKU ID and by barcode).
            val productLookupLatenciesMs = mutableListOf<Double>()
            for (i in 0 until 15) {
                val targetSku = retailSkus[i % retailSkus.size]
                val skuPage = LocalConfigurationCodec.decodePage(
                    timedRead(
                        f,
                        f.credentials,
                        ReadRequest(
                            LocalConfigurationProfile.QUERY,
                            LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, id = targetSku, limit = 1)),
                        ),
                        productLookupLatenciesMs,
                    ),
                )
                assertEquals(listOf(targetSku), skuPage.items.map { it.id })
            }
            for (i in 0 until 15) {
                val targetSku = retailSkus[i % retailSkus.size]
                val targetBarcode = retailSkuBarcodes.getValue(targetSku)
                val skuPage = LocalConfigurationCodec.decodePage(
                    timedRead(
                        f,
                        f.credentials,
                        ReadRequest(
                            LocalConfigurationProfile.QUERY,
                            LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, barcode = targetBarcode, limit = 1)),
                        ),
                        productLookupLatenciesMs,
                    ),
                )
                assertEquals(listOf(targetSku), skuPage.items.map { it.id })
            }
            assertEquals(30, productLookupLatenciesMs.size)

            // 3b. Separate non-lookup operational reads (stock quantities + retail/food order reads).
            val operationalReadLatenciesMs = mutableListOf<Double>()
            val stockReadMs = mutableListOf<Double>()
            val retailReadMs = mutableListOf<Double>()
            val foodReadMs = mutableListOf<Double>()
            for (i in 0 until 20) {
                val sku = stockedRetailSkus[i % stockedRetailSkus.size]
                val qView = LocalStockQueries.decodeQuantities(timedRead(f, f.credentials, LocalStockCommands.quantities(sku), operationalReadLatenciesMs, stockReadMs))
                assertEquals(initialStockQty - transferredPerSku.getValue(sku), qView.rows.single { it.position.warehouseId == whMain }.onHand.scaled)
            }
            for (i in 0 until minOf(10, retailOrders.size)) {
                val (orderId, lane) = retailOrders[i]
                val view = LocalOrderReadCodecV2.decode(timedRead(f, credsFor(lane), LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId)), operationalReadLatenciesMs, retailReadMs))
                assertEquals(orderId, view.orders.single().order.orderId)
            }
            for (i in 0 until minOf(10, foodOrders.size)) {
                val (foodOrderId, lane) = foodOrders[i % foodOrders.size]
                val detail = LocalFoodReadCodecV1.result(timedRead(f, credsFor(lane), LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(foodOrderId)), operationalReadLatenciesMs, foodReadMs)).detail
                assertNotNull(detail)
                assertEquals(money(11_400), detail.originalQuotedTotal)
            }
            fun fmtBucket(name: String, values: List<Double>): String {
                if (values.isEmpty()) return "$name(n=0)"
                val s = LocalCapacityQualificationCodec.summarize(values)
                return "$name(n=${s.count},p50=${"%.1f".format(s.p50Ms)},p95=${"%.1f".format(s.p95Ms)},max=${"%.1f".format(s.maxMs)})"
            }
            println(
                "LOAD_METRICS_BREAKDOWN " + listOf(
                    fmtBucket("retail_create", retailCreateMs),
                    fmtBucket("retail_replace", retailReplaceMs),
                    fmtBucket("retail_begin", retailBeginMs),
                    fmtBucket("food_draft", foodDraftMs),
                    fmtBucket("food_add", foodAddMs),
                    fmtBucket("stock_xfer", stockTransferMs),
                    fmtBucket("stock_read", stockReadMs),
                    fmtBucket("retail_read", retailReadMs),
                    fmtBucket("food_read", foodReadMs),
                ).joinToString(" "),
            )
            val expectedOperationalReads = 20 + minOf(10, retailOrders.size) + minOf(10, foodOrders.size)
            assertEquals(expectedOperationalReads, operationalReadLatenciesMs.size)

            // 4. Same-JVM quiesce + synthetic nextBoot + operational reopen lifecycle measurement
            //    using the qualified O(1) settled-checkpoint operational route (#198 / #280 / #681).
            val reopenStart = System.nanoTime()
            f.reopen(settledCheckpointOperational = true)
            val reopenMs = (System.nanoTime() - reopenStart) / 1_000_000.0
            if (requiredCashiers >= 2) {
                supervisorCreds = f.supervisorCredentials(replaceExisting = true)
            }
            lastSessionRefreshNanos = System.nanoTime()

            // Verify exact reconciliation across every stocked retail SKU, warehouse, food order, and cash drawer after cold restart!
            for (sku in stockedRetailSkus) {
                val qView = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload)
                val mainWh = qView.rows.single { it.position.warehouseId == whMain }
                val expectedTransferred = transferredPerSku.getValue(sku)
                val expectedReserved = reservedPerSku.getValue(sku)
                assertEquals(initialStockQty - expectedTransferred, mainWh.onHand.scaled)
                assertEquals(expectedReserved, mainWh.reserved.scaled)
                assertEquals(initialStockQty - expectedTransferred - expectedReserved, mainWh.available.scaled)
                if (expectedTransferred > 0L) {
                    val backWh = qView.rows.single { it.position.warehouseId == whBack }
                    assertEquals(expectedTransferred, backWh.onHand.scaled)
                }
            }
            for ((foodOrderId, lane) in foodOrders) {
                refreshSessionsIfNeeded()
                val detail = LocalFoodReadCodecV1.result(
                    assertIs<ReadReply.Data>(f.readAs(credsFor(lane), LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(foodOrderId)))).payload,
                ).detail
                assertNotNull(detail)
                assertEquals(money(11_400), detail.originalQuotedTotal)
            }
            for (lane in cashierLanes) {
                assertEquals(money(100_000), f.expectedCash(lane.cashSessionId))
            }

            // 5. Summarize, emit & validate machine-readable JSON report with Q-PERF-02 strictly measuring product lookups.
            val cmdSummary = LocalCapacityQualificationCodec.summarize(commandLatenciesMs)
            val productLookupSummary = LocalCapacityQualificationCodec.summarize(productLookupLatenciesMs)
            val operationalReadSummary = LocalCapacityQualificationCodec.summarize(operationalReadLatenciesMs)
            val restartSummary = LocalCapacityQualificationCodec.summarize(listOf(reopenMs))
            val cmdWithinTarget = cmdSummary.p95Ms <= 500.0 && cmdSummary.p99Ms <= 1_000.0
            val productLookupWithinTarget = productLookupSummary.p95Ms <= 150.0
            // Same-JVM quiesce+reopen on SMALL/P0 is recorded as an un-verdicted lifecycle metric;
            // the Q-PERF-07 <=60s target verdict is reserved for a genuine P1 post-process-launch run.
            val report = LocalCapacityQualificationReport(
                sourceRevision = System.getProperty("pos.source.revision")?.takeIf { it.isNotBlank() } ?: "local-working-tree",
                environment = LocalCapacityEnvironment(
                    osName = System.getProperty("os.name", "unknown"),
                    osArch = System.getProperty("os.arch", "unknown"),
                    runtimeName = "JVM ${System.getProperty("java.version", "unknown")}",
                    buildMode = "jvmTest",
                    executionClass = "non_device_jvm_supporting",
                ),
                loadMetrics = listOf(
                    LocalCapacityMetricEntry(
                        gateId = "Q-PERF-01",
                        boundary = "client_to_durable_local_master_endpoint",
                        workloadMix = mapOf(
                            "retail_create_order" to dataset.openRetailOrderCount,
                            "retail_replace_order" to replaceCount,
                            "retail_begin_collection" to dataset.openRetailOrderCount,
                            "food_create_draft" to dataset.openFoodOrderCount,
                            "food_quoted_add" to dataset.openFoodOrderCount,
                            "stock_warehouse_transfer" to 4,
                        ),
                        datasetProfile = dataset.id,
                        skuCount = totalSkuCount,
                        journalEventsRecorded = measuredJournalEvents,
                        journalEventsPerTransaction = kotlin.math.round((measuredJournalEvents.toDouble() / commandLatenciesMs.size) * 100.0) / 100.0,
                        summary = cmdSummary,
                        provisionalTargetP95Ms = 500.0,
                        provisionalTargetP99Ms = 1_000.0,
                        withinProvisionalTarget = cmdWithinTarget,
                        reconciliationExact = true,
                    ),
                    LocalCapacityMetricEntry(
                        gateId = "Q-PERF-02",
                        boundary = "client_to_durable_indexed_product_lookup",
                        workloadMix = mapOf(
                            "catalog_sku_id_lookup" to 15,
                            "catalog_sku_barcode_lookup" to 15,
                        ),
                        datasetProfile = dataset.id,
                        skuCount = totalSkuCount,
                        journalEventsRecorded = 0L,
                        journalEventsPerTransaction = 0.0,
                        summary = productLookupSummary,
                        provisionalTargetP95Ms = 150.0,
                        provisionalTargetP99Ms = null,
                        withinProvisionalTarget = productLookupWithinTarget,
                        reconciliationExact = true,
                    ),
                    LocalCapacityMetricEntry(
                        gateId = "Q-PERF-02-OPERATIONAL-READS",
                        boundary = "client_to_durable_stock_and_order_reads",
                        workloadMix = mapOf(
                            "stock_quantities_read" to 20,
                            "retail_order_read" to minOf(10, retailOrders.size),
                            "food_order_read" to minOf(10, foodOrders.size),
                        ),
                        datasetProfile = dataset.id,
                        skuCount = totalSkuCount,
                        journalEventsRecorded = 0L,
                        journalEventsPerTransaction = 0.0,
                        summary = operationalReadSummary,
                        provisionalTargetP95Ms = null,
                        provisionalTargetP99Ms = null,
                        withinProvisionalTarget = null,
                        reconciliationExact = true,
                    ),
                    LocalCapacityMetricEntry(
                        gateId = "Q-PERF-07-SAME-JVM-REOPEN",
                        boundary = "same_jvm_quiesce_and_reopen_lifecycle",
                        workloadMix = mapOf("same_jvm_quiesce_reopen_operational" to 1),
                        datasetProfile = dataset.id,
                        skuCount = totalSkuCount,
                        journalEventsRecorded = measuredJournalEvents,
                        journalEventsPerTransaction = null,
                        summary = restartSummary,
                        provisionalTargetP95Ms = null,
                        provisionalTargetP99Ms = null,
                        withinProvisionalTarget = null,
                        reconciliationExact = true,
                    ),
                ),
            )
            val encoded = LocalCapacityQualificationCodec.encode(report)
            val stdoutLine = "${LocalCapacityQualificationCodec.OUTPUT_PREFIX}$encoded"
            println(stdoutLine)
            val reportDir = Path.of("build", "reports", "pos-capacity")
            Files.createDirectories(reportDir)
            val reportFile = reportDir.resolve("local-business-workload-metrics.json")
            Files.writeString(reportFile, encoded)

            // Validate both the persisted JSON file and stdout reporting line are non-empty and schema-valid.
            val decodedFromFile = LocalCapacityQualificationCodec.decode(Files.readString(reportFile))
            val decodedFromStdout = LocalCapacityQualificationCodec.parseAndRequireFromOutput(stdoutLine).single()
            assertEquals(report, decodedFromFile)
            assertEquals(report, decodedFromStdout)
            assertEquals(4, decodedFromFile.loadMetrics.size)
            assertTrue(decodedFromFile.loadMetrics.all { it.reconciliationExact })
            assertEquals(dataset.id, decodedFromFile.loadMetrics.first().datasetProfile)
            assertEquals(null, decodedFromFile.loadMetrics.single { it.gateId == "Q-PERF-02-OPERATIONAL-READS" }.withinProvisionalTarget)
            assertEquals(null, decodedFromFile.loadMetrics.single { it.gateId == "Q-PERF-07-SAME-JVM-REOPEN" }.withinProvisionalTarget)
            System.getProperty("pos.source.revision")?.takeIf { it.isNotBlank() }?.let { expectedRev ->
                assertEquals(expectedRev, decodedFromFile.sourceRevision)
            }
            assertTrue(restartSummary.p95Ms <= dataset.reopenRunawayMs, "Same-JVM quiesce/reopen runaway: ${restartSummary.p95Ms}ms (limit ${dataset.reopenRunawayMs}ms)")
            assertTrue(cmdSummary.p99Ms < 10_000.0, "Q-PERF-01 command p99 runaway regression: ${cmdSummary.p99Ms}ms")
            assertTrue(productLookupSummary.p99Ms < 5_000.0, "Q-PERF-02 lookup p99 runaway regression: ${productLookupSummary.p99Ms}ms")
            assertTrue(operationalReadSummary.p99Ms < 5_000.0, "Q-PERF-02-OPERATIONAL-READS p99 runaway regression: ${operationalReadSummary.p99Ms}ms")
            if (System.getProperty("pos.capacity.enforceProvisionalTargets") == "true") {
                assertTrue(cmdWithinTarget, "Q-PERF-01 provisional local command target exceeded: p95=${cmdSummary.p95Ms}ms (<=500ms), p99=${cmdSummary.p99Ms}ms (<=1000ms)")
                assertTrue(productLookupWithinTarget, "Q-PERF-02 provisional indexed product lookup target exceeded: p95=${productLookupSummary.p95Ms}ms (<=150ms)")
            }
        } finally {
            f.close()
        }
    }
}
