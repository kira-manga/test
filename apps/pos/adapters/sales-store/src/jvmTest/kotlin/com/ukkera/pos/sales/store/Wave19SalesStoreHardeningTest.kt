package com.ukkera.pos.sales.store

import androidx.room3.Room
import androidx.sqlite.SQLiteDriver
import com.ukkera.pos.catalog.StockTracking
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.recovery.*
import com.ukkera.pos.sales.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Instant

/**
 * Wave 19A store-level hardening & P1 real-world POS regression verification:
 * 1. `atomicCounterCheckout` with an unstocked SKU (`STOCK_MISSING`) returns clean
 *    `LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED)` and NEVER throws
 *    `LocalStockRejected` or returns `Deferred(STORAGE_UNCERTAIN)`.
 * 2. `LocalFoodStockHandler.pickup` (`PaidPickup`) with an unknown `portionId` returns clean
 *    rejection (`food.stock.invalid_state`) with zero `NoSuchElementException`, AND
 *    `LocalTipHandler` + `LocalTipReadHandler` support `LocalFoodFinancialProfileV1.SALE` fallback.
 * 3. `LocalPeripheralOutputJobs` (`TriggerDrawerKick`) with 70 Arabic 256-char reasons stays
 *    strictly within 32 KiB and succeeds cleanly for all 70 kicks.
 * 4. `LocalPaymentCorrectionHandler` on `Tender.ExchangeOffset` (and unavailable sources) returns
 *    `LocalPaymentCorrectionResultV1.Refused` (NEVER `LocalSalesResultV1.Rejected`), AND
 *    `LocalCashCloseNoteHandler` returns `LocalCashCloseNoteResultV1.Refused`.
 * 5. `LocalCashCloseListReads` surfaces newly closed unreviewed `SUBMITTED_CLOSED` shifts cleanly
 *    beyond 500 lifetime shifts, AND managers without a custodian record can read
 *    `LocalCashQueryV1.Drawers`.
 * 6. `LocalBranchReportExportFileV1` accepts `LocalBranchReportSectionCsvV2.EXTENDED_MAX_BYTES`,
 *    and `LocalDestinationQueueHandler` converts cursor wire-capacity overflow into clean
 *    `QUEUE_BACKPRESSURE_LIMIT` refusal.
 */
class Wave19SalesStoreHardeningTest {
    private fun id(n: Int): DomainId =
        DomainId("019ad919-b190-7000-8000-${n.toString().padStart(12, '0')}")

    private fun lowId(n: Int): DomainId =
        DomainId("019ad919-0000-7000-8000-${n.toString().padStart(12, '0')}")

    private fun highId(n: Int): DomainId =
        DomainId("019ad919-ffff-7000-8000-${n.toString().padStart(12, '0')}")

    private val scope = BranchScope(id(1), id(2), id(3))
    private val scopeKey = "${scope.organizationId.value}/${scope.companyId.value}/${scope.branchId.value}"
    private val authority = AuthorityIdentity(id(4), id(5), Revision(1))
    private val managerId = id(10)
    private val cashierId = id(11)
    private val at = UtcInstant(Instant.parse("2026-12-31T12:00:00Z"))
    private val expiresAt = UtcInstant(Instant.parse("2026-12-31T13:00:00Z"))

    private fun sqliteDriver(): SQLiteDriver =
        Class.forName("androidx.sqlite.driver.bundled.BundledSQLiteDriver")
            .getDeclaredConstructor().newInstance() as SQLiteDriver

    private suspend fun openDatabase(prefix: String): Pair<MasterRoomDatabase, Path> {
        val dir = Files.createTempDirectory(prefix)
        val db = buildDurableRoom(
            Room.databaseBuilder<MasterRoomDatabase>(
                name = dir.resolve("master.db").toString(),
                factory = MasterRoomConstructor::initialize,
            ),
            sqliteDriver(),
        )
        db.facts().insertBranch(
            BranchRow(
                scope = scopeKey,
                assignmentId = authority.assignmentId.value,
                deviceId = authority.deviceId.value,
                epoch = authority.epoch.value,
                revision = 0L,
                sequence = 0L,
                journalHash = "0".repeat(64),
                writable = true,
                recoveryJson = RoomBranchInstallationStorage.recoveryJson(scope),
            ),
        )
        return db to dir
    }

    private fun closeDatabase(db: MasterRoomDatabase, dir: Path) {
        db.close()
        dir.toFile().deleteRecursively()
    }

    private suspend fun principalFor(actor: DomainId): LocalEmployeePrincipal {
        val identity = VerifiedLocalIdentity(
            actor, scope, id(900 + actor.value.hashCode().and(0x3f)), id(950),
            SessionGeneration(1), Revision(2), AuthenticationPurpose.INTERACTIVE,
        )
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity = identity
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        return checkNotNull(
            TrustedPrincipalFactory(verifier).authenticateLocal(
                LocalGatewayCredentials(id(999), OpaqueCredential(ByteArray(32) { 7 })),
            ),
        )
    }

    private fun allowAllAuth(): TransactionAuthorizationSource = TransactionAuthorizationSource { rawPrincipal, _ ->
        val p = rawPrincipal as LocalEmployeePrincipal
        AuthorizationSnapshot(
            p.actorId, p.kind, scope, p.sessionId, p.sessionGeneration,
            p.deviceId, p.admissionRevision, Revision(3), true, true, true, AuthenticationPurpose.INTERACTIVE,
            SecurityAction.entries.map { action ->
                val limits = when (action.requiredLimits) {
                    RequiredLimits.NONE -> PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(Currency.EGP))
                    RequiredLimits.AMOUNT -> PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(Currency.EGP))
                    RequiredLimits.AMOUNT_AND_PERCENTAGE -> PermissionLimits(
                        maximumAmount = Money(Currency.EGP, 10_000_000L),
                        maximumPercentageBasisPoints = 10_000,
                    )
                }
                PermissionGrant(
                    Permission(action, PermissionVerb.PERFORM),
                    scope,
                    GrantEffect.ALLOW,
                    limits,
                    if (action.ownerPrivate) OwnerAccess.OWN_ONLY else OwnerAccess.ANY_OWNER,
                )
            } + PermissionGrant(
                Permission(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER),
                scope,
                GrantEffect.ALLOW,
                PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(Currency.EGP)),
                OwnerAccess.ANY_OWNER,
            ),
        )
    }

    private val verifiedRuntime = object : MasterRuntimeVerifier {
        override suspend fun writer(observation: BranchObservation): RuntimeVerification = RuntimeVerification.VERIFIED
        override suspend fun absentOperation(observation: BranchObservation, identity: OperationIdentity): RuntimeVerification =
            RuntimeVerification.VERIFIED
    }

    private fun testStockAuthority(
        skuId: DomainId,
        productId: DomainId,
        unitId: DomainId,
        warehouseId: DomainId,
        basisId: DomainId,
        allocationId: DomainId,
        policyId: DomainId,
        stamp: LocalStockSourceStamp,
    ): LocalStockRelationalAuthorityReader {
        val itemAuth = LocalStockItemAuthority(
            scope = scope,
            skuId = skuId,
            productId = productId,
            catalogRevision = Revision(1),
            skuRevision = Revision(1),
            baseUnitId = unitId,
            quantityScale = 0,
            tracking = StockTracking.QUANTITY,
            requiresExpiry = false,
            canPurchase = true,
            active = true,
            conversions = emptyList(),
            sources = listOf(stamp),
        )
        val warehouseAuth = LocalStockWarehouseAuthority(scope, warehouseId, active = true, sources = listOf(stamp))
        val basisAuth = LocalStockReceivingBasis(
            scope = scope,
            basisId = basisId,
            revision = Revision(1),
            kind = LocalStockBasisKind.OPENING,
            supplierId = null,
            approvedBy = managerId,
            policyId = policyId,
            validFrom = UtcInstant(Instant.parse("2026-01-01T00:00:00Z")),
            validUntil = null,
            lines = listOf(
                LocalStockApprovedLine(
                    allocationId = allocationId,
                    skuId = skuId,
                    warehouseId = warehouseId,
                    maximumBaseQuantity = Quantity(unitId, 100, 0),
                    maximumOwnedValue = Money(Currency.EGP, 100_000L),
                    inspectionRequired = false,
                ),
            ),
            sources = listOf(stamp),
        )
        return object : LocalStockRelationalAuthorityReader {
            override suspend fun item(view: CommandReadView, skuId: DomainId): LocalStockItemAuthority? {
                if (skuId != itemAuth.skuId) return null
                view.aggregate(stamp.key)
                return itemAuth
            }
            override suspend fun warehouse(view: CommandReadView, warehouseId: DomainId): LocalStockWarehouseAuthority? {
                if (warehouseId != warehouseAuth.warehouseId) return null
                view.aggregate(stamp.key)
                return warehouseAuth
            }
            override suspend fun receivingBasis(view: CommandReadView, basisId: DomainId): LocalStockReceivingBasis? = null
            override suspend fun openingBasis(view: CommandReadView, basisId: DomainId): LocalStockReceivingBasis? {
                if (basisId != basisAuth.basisId) return null
                view.aggregate(stamp.key)
                return basisAuth
            }
            override suspend fun currentPurchaseOrder(view: CommandReadView, orderId: DomainId): LocalStockApprovedPurchaseOrderV1? = null
            override suspend fun retainedItem(original: RetainedStreamedCommand, skuId: DomainId): LocalStockItemAuthority = itemAuth
            override suspend fun retainedWarehouse(original: RetainedStreamedCommand, warehouseId: DomainId): LocalStockWarehouseAuthority = warehouseAuth
            override suspend fun retainedBasis(original: RetainedStreamedCommand, basisId: DomainId): LocalStockReceivingBasis = basisAuth
            override suspend fun retainedSerialRegistration(original: RetainedStreamedCommand, serialId: DomainId): LocalStockSerialRegistration? = null
            override suspend fun retainedCountSurplus(original: RetainedStreamedCommand, basisId: DomainId): LocalCountSurplusBasis = error("unused")
            override suspend fun retainedPurchaseOrder(original: RetainedStreamedCommand, orderId: DomainId): LocalStockApprovedPurchaseOrderV1 = error("unused")
            override fun receivingClaims(basis: LocalStockReceivingBasis, purchase: LocalStockApprovedPurchaseOrderV1?): List<StreamedSourceObservationV2.Claim> = emptyList()
        }
    }

    private val rawReadKey = ReadKey("test.wave19.raw", 1)

    private fun rawReadHandler(): MasterReadHandler = object : MasterReadHandler {
        override val key: ReadKey = rawReadKey
        override fun normalize(input: StoredBytes): StoredBytes = input
        override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
            val parts = normalized.copyBytes().decodeToString().split("|")
            val row = checkNotNull(view.aggregate(AggregateKey(parts[0], DomainId(parts[1]))))
            val req = AuthorizationRequirement(
                Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM),
                context.scope,
                ActionBinding(context.actorId, Revision(0), context.semanticDigest, null, "test.raw.read"),
                owner = OwnerConstraint.OwnerPrivate(context.actorId),
            )
            return object : PreparedRead() {
                override val requirements: List<AuthorizationRequirement> = listOf(req)
                override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes = row.payload
            }
        }
    }

    private suspend fun readDecompressedPayload(store: AtomicMasterStore, actor: LocalEmployeePrincipal, kind: String, id: DomainId): String {
        val reply = assertIs<ReadReply.Data>(
            store.read(actor, ReadRequest(rawReadKey, StoredBytes("$kind|${id.value}".encodeToByteArray()))),
        )
        return reply.payload.copyBytes().decodeToString()
    }

    private suspend fun execCash(store: AtomicMasterStore, actor: LocalEmployeePrincipal, req: LocalCashRequestV1): LocalSalesResultV1 {
        val raw = store.execute(actor, LocalSalesCommands.cash(OperationId.random(), req))
        val reply = assertIs<MutationReply.Recorded>(raw, "execCash($req) got $raw (reason=${(raw as? MutationReply.Deferred)?.reason})")
        return LocalSalesResultCodec.decode(reply.result)
    }

    @Test
    fun atomicCounterCheckoutWithUnstockedSkuReturnsCleanStockRequiredAndNeverThrowsLocalStockRejected() = runTest {
        val (db, dir) = openDatabase("wave19-atomic-unstocked-")
        try {
            val unitId = id(200)
            val skuId = id(201)
            val warehouseId = id(202)
            val portionId = id(203)
            val taxId = id(204)
            val pubId = id(205)
            val priceRuleId = id(206)
            val drawerId = id(210)
            val sessionId = id(211)
            val orderId = id(212)

            val stampKey = AggregateKey("test.wave19.atomic.auth", id(299))
            val stampPayload = StoredBytes("{\"wave19\":true}".encodeToByteArray())
            val stampDigest = sha256(stampPayload.copyBytes())
            db.facts().insertAggregate(
                AggregateRow(
                    scope = scopeKey,
                    kind = stampKey.kind,
                    id = stampKey.id.value,
                    revision = 1L,
                    schema = "test.wave19.atomic.auth/v1",
                    payload = stampPayload.copyBytes(),
                    payloadHash = stampDigest.value,
                ),
            )
            val stamp = LocalStockSourceStamp(stampKey, Revision(1), stampDigest)
            val stockAuthority = testStockAuthority(
                skuId = skuId,
                productId = id(207),
                unitId = unitId,
                warehouseId = warehouseId,
                basisId = id(208),
                allocationId = id(209),
                policyId = id(298),
                stamp = stamp,
            )

            val quoteSource = object : TransactionSalesStockQuoteSource {
                override suspend fun currentNormalized(view: CommandReadView, selection: LocalOrderSelectionV1): PreparedSalesQuote {
                    val line = selection.lines.single()
                    val unitPrice = UnitPrice.parse(Currency.EGP, "50.00")
                    return object : PreparedSalesQuote {
                        override val scope: BranchScope = this@Wave19SalesStoreHardeningTest.scope
                        override val recoveryResources: Set<RecoveryResourceKey> = emptySet()
                        override fun quote(quoteId: DomainId, quoteRevision: Revision, at: UtcInstant): LocalSalesQuotedOrder {
                            val pricing = OperationalPricingEngine.calculate(
                                PricingRequest(
                                    snapshotId = quoteId,
                                    revision = quoteRevision,
                                    currency = Currency.EGP,
                                    lines = listOf(
                                        ResolvedPriceLine(
                                            lineId = line.lineId,
                                            portionId = line.portionId,
                                            priceRevision = selection.expectedCatalogRevision,
                                            quantity = line.quantity,
                                            unitPrice = unitPrice,
                                            inclusion = TaxInclusion.INCLUSIVE,
                                            tax = TaxSnapshot(taxId, Revision(0), "VAT0", PercentageRate.parse("0")),
                                        ),
                                    ),
                                ),
                            )
                            val priceSource = LocalSalesPriceSourceV2(
                                scope = scope,
                                lineId = line.lineId,
                                portionId = line.portionId,
                                skuId = skuId,
                                companyPublicationId = pubId,
                                companyPriceRuleId = priceRuleId,
                                companyPriceRevision = Revision(1),
                                companyPriceDigest = sha256("wave19-price".encodeToByteArray()),
                                companyUnitPrice = unitPrice,
                                effectiveUnitPrice = unitPrice,
                                policyEntryId = null,
                                policyEntryRevision = null,
                                policyPublicationId = null,
                                policyEntryDigest = null,
                                branchOverrideEventId = null,
                                branchOverrideRevision = null,
                            )
                            return LocalSalesQuotedOrder(
                                quote = pricing,
                                stockRequirements = RetailStockRequirements.normalized(
                                    listOf(RetailStockDemandV2(line.portionId, skuId, warehouseId, line.quantity)),
                                ),
                                priceSourceProfile = LocalSalesPriceSourceProfile.LOCAL_RETAIL_COMPANY_BRANCH_V2,
                                priceSources = listOf(priceSource),
                            )
                        }
                    }
                }
                override suspend fun requireOriginalNormalized(
                    sources: LocalCommerceOriginalSources, selection: LocalOrderSelectionV1, actual: LocalSalesQuotedOrder,
                ): Set<RecoveryResourceKey> = emptySet()
                override suspend fun observeReservationAuthority(
                    view: CommandReadView, lines: List<LocalStockAllocationRequest>,
                ): Set<RecoveryResourceKey> = emptySet()
                override suspend fun requireOriginalReservationAuthority(
                    sources: LocalCommerceOriginalSources, line: LocalStockDemandLine,
                ): Set<RecoveryResourceKey> = emptySet()
            }

            val stock = LocalStockRepository(
                relationalCompositeVerifiers = listOf(
                    LocalCollectionCompositeVerifier.normalized(quoteSource, UnavailableHistoricalSalesTenderPolicySourceV1),
                ),
                relationalAuthority = stockAuthority,
            )
            val store = AtomicMasterStore(
                database = db,
                scope = scope,
                authority = authority,
                handlers = LocalStockRelationalServices(stock, stockAuthority).commands + listOf(
                    LocalCashHandler(),
                    LocalCollectionStockHandler(stock, stockAuthority, quoteSource),
                ),
                authorizationSource = allowAllAuth(),
                runtimeVerifier = verifiedRuntime,
                clock = MasterClock { at },
                stockProjection = LocalStockRelationalCodecV2,
            )
            val cashier = principalFor(cashierId)

            val initReply = assertIs<MutationReply.Recorded>(
                store.execute(cashier, LocalStockRelationalCommandsV2.initializeFresh(OperationId.random(), id(901), "init.fresh")),
            )
            assertTrue(initReply.committed)

            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashier, LocalCashRequestV1.ConfigureDrawer(drawerId, "Counter 1", Currency.EGP)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashier, LocalCashRequestV1.ConfigureCustodian(cashierId)))
            assertIs<LocalSalesResultV1.Applied>(
                execCash(
                    store,
                    cashier,
                    LocalCashRequestV1.Open(
                        sessionId, drawerId, Revision(0), Revision(0),
                        BusinessDate(LocalDate(2026, 12, 31)), id(220),
                        Money(Currency.EGP, 10_000L), LocalCashEvidenceV1(id(221), at),
                    ),
                ),
            )

            // Create retail order referencing an UNSTOCKED SKU (never received in LocalStockRepository).
            val selection = LocalOrderSelectionV1(
                activity = LocalSalesActivity.SUPERMARKET,
                channel = LocalSalesChannel.COUNTER,
                currency = Currency.EGP,
                expectedCatalogRevision = Revision(1),
                lines = listOf(LocalOrderLineV1(id(230), portionId, skuId, Quantity(unitId, 1, 0))),
            )
            val createReply = assertIs<MutationReply.Recorded>(
                store.execute(
                    cashier,
                    MutationRequest(
                        OperationId.random(),
                        StockStreamingCommandsV2.COLLECTION,
                        LocalCollectionStockCodecV2.encode(LocalCollectionStockRequestV2.CreateOrder(orderId, selection)),
                    ),
                ),
            )
            assertTrue(createReply.committed, "CreateOrder should commit")

            // Execute atomicCounterCheckout -> LocalStockRepository throws LocalStockRejected(STOCK_MISSING).
            // Must cleanly reject with LocalSalesUnavailable.STOCK_REQUIRED, NEVER STORAGE_UNCERTAIN or uncaught throw!
            val checkoutReply = store.execute(
                cashier,
                MutationRequest(
                    OperationId.random(),
                    StockStreamingCommandsV2.COLLECTION,
                    LocalCollectionStockCodecV2.encode(
                        LocalCollectionStockRequestV2.AtomicCounterCheckout(
                            orderId = orderId,
                            expectedOrderRevision = Revision(0),
                            sessionId = sessionId,
                            expectedSessionRevision = Revision(0),
                            collectionId = id(240),
                            reservationId = id(241),
                            saleId = id(242),
                            issueId = id(243),
                            reservationExpiresAt = expiresAt,
                            payment = LocalAtomicCounterPaymentV2.Cash(
                                attemptId = id(244),
                                received = Money(Currency.EGP, 5_000L),
                                change = Money(Currency.EGP, 0L),
                                evidence = LocalCashEvidenceV1(id(245), at),
                            ),
                        ),
                    ),
                ),
            )
            val recorded = assertIs<MutationReply.Recorded>(
                checkoutReply,
                "Expected clean Recorded rejection for STOCK_MISSING, got $checkoutReply",
            )
            assertFalse(recorded.committed)
            assertEquals("sales.stock.unavailable", recorded.code)
            assertEquals(
                LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED),
                LocalSalesResultCodec.decode(recorded.result),
            )
        } finally {
            closeDatabase(db, dir)
        }
    }

    @Test
    fun foodStockPickupWithUnknownPortionIdReturnsCleanRejectionAndFoodSaleSupportsTips() = runTest {
        val (db, dir) = openDatabase("wave19-food-pickup-")
        try {
            val unitId = id(300)
            val productId = id(301)
            val ingredientSkuId = id(302)
            val warehouseId = id(303)
            val basisId = id(304)
            val allocationId = id(305)
            val recipeId = id(306)
            val pubId = id(307)
            val routeVersionId = id(308)
            val stationId = id(309)
            val routeKeyId = id(310)
            val choiceId = id(311)
            val taxId = id(312)
            val priceRuleId = id(313)
            val drawerId = id(320)
            val sessionId = id(321)
            val orderId = id(322)
            val realPortionId = id(323)
            val unknownPortionId = id(324)
            val collectionId = id(325)
            val saleId = id(326)
            val tipId = id(327)

            // Seed one genuine AggregateRow stamp for the stock authority reader so opening stock commits cleanly.
            val stampKey = AggregateKey("test.wave19.authority", id(399))
            val stampPayload = StoredBytes("{\"wave19\":true}".encodeToByteArray())
            val stampDigest = sha256(stampPayload.copyBytes())
            db.facts().insertAggregate(
                AggregateRow(
                    scope = scopeKey,
                    kind = stampKey.kind,
                    id = stampKey.id.value,
                    revision = 1L,
                    schema = "test.wave19.authority/v1",
                    payload = stampPayload.copyBytes(),
                    payloadHash = stampDigest.value,
                ),
            )
            val stamp = LocalStockSourceStamp(stampKey, Revision(1), stampDigest)

            val stockAuthority = testStockAuthority(
                skuId = ingredientSkuId,
                productId = productId,
                unitId = unitId,
                warehouseId = warehouseId,
                basisId = basisId,
                allocationId = allocationId,
                policyId = id(398),
                stamp = stamp,
            )

            val foodSource = object : TransactionFoodStockSource {
                override suspend fun prepareActivity(view: CommandReadView, activity: LocalSalesActivity): PreparedFoodActivityAdmission =
                    PreparedFoodActivityAdmission(sourceEnabled = true, recoveryResources = emptySet())
                override suspend fun requireOriginalActivity(sources: LocalCommerceOriginalSources, activity: LocalSalesActivity): Set<RecoveryResourceKey> =
                    emptySet()
                override suspend fun requireOriginalHistorical(sources: LocalCommerceOriginalSources, snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey> =
                    emptySet()
                override suspend fun requireOriginalCurrentForSend(sources: LocalCommerceOriginalSources, snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey> =
                    emptySet()
                override suspend fun requireOriginalQuote(
                    sources: LocalCommerceOriginalSources, activity: LocalSalesActivity, service: LocalFoodServiceV1,
                    catalogRevision: Revision, selections: List<LocalFoodPortionSelectionV1>, quoted: LocalFoodQuotedBatchV1,
                ): Set<RecoveryResourceKey> = emptySet()
                override fun requireLegacyRecipe(snapshot: LocalFoodRecipeSnapshotV1, scope: BranchScope) = Unit
                override suspend fun prepareSelectionPreview(
                    view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
                    catalogRevision: Revision, portions: List<LocalFoodPortionSelectionV1>,
                ): PreparedFoodSelectionPreviewV1? = null
                override suspend fun prepare(
                    view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
                    catalogRevision: Revision, portions: List<LocalFoodPortionSelectionV1>,
                ): PreparedFoodRecipeBatchV1 {
                    val sel = portions.single()
                    val zeroPrice = UnitPrice.parse(Currency.EGP, "0.00")
                    val snapshotId = LocalFoodProfileV1.recipeSnapshotId(sel.portionId, pubId, routeVersionId)
                    val snapshot = LocalFoodRecipeSnapshotV1(
                        snapshotId = snapshotId,
                        portionId = sel.portionId,
                        routeVersionId = routeVersionId,
                        activity = activity,
                        channel = service.channel,
                        recipeId = recipeId,
                        recipeRevision = Revision(1),
                        publicationId = pubId,
                        outputSkuId = ingredientSkuId,
                        outputSkuRevision = Revision(1),
                        choiceId = choiceId,
                        modifierIds = emptyList(),
                        description = "House Coffee Sample",
                        yieldQuantity = Quantity(unitId, 1, 0),
                        portionQuantity = sel.quantity,
                        pricingSkuId = ingredientSkuId,
                        ingredients = listOf(
                            LocalFoodIngredientV1(
                                componentId = id(330),
                                skuId = ingredientSkuId,
                                skuRevision = Revision(1),
                                quantityPerYield = Quantity(unitId, 1, 0),
                                requiredBaseQuantity = Quantity(unitId, 1, 0),
                            ),
                        ),
                        warehouseId = warehouseId,
                        routes = listOf(LocalFoodStationRouteV1(routeKeyId, stationId, Revision(1), FoodStationDeliveryMode.DISPLAY)),
                        signedPublication = "{\"wave19\":true}",
                        sources = listOf(
                            LocalFoodSourceReferenceV1(
                                kind = "catalog.recipe",
                                id = recipeId,
                                revision = Revision(1),
                                digest = sha256("wave19-recipe".encodeToByteArray()),
                                authorizedBy = managerId,
                            ),
                        ),
                    )
                    return object : PreparedFoodRecipeBatchV1 {
                        override val scope: BranchScope = this@Wave19SalesStoreHardeningTest.scope
                        override val recoveryResources: Set<RecoveryResourceKey> = emptySet()
                        override fun quote(batchId: DomainId, at: UtcInstant): LocalFoodQuotedBatchV1 {
                            val pricing = OperationalPricingEngine.calculate(
                                PricingRequest(
                                    snapshotId = batchId,
                                    revision = Revision(0),
                                    currency = Currency.EGP,
                                    lines = listOf(
                                        ResolvedPriceLine(
                                            lineId = sel.portionId,
                                            portionId = sel.portionId,
                                            priceRevision = catalogRevision,
                                            quantity = sel.quantity,
                                            unitPrice = zeroPrice,
                                            inclusion = TaxInclusion.INCLUSIVE,
                                            tax = TaxSnapshot(taxId, Revision(0), "VAT0", PercentageRate.parse("0")),
                                        ),
                                    ),
                                ),
                            )
                            val priceSource = LocalSalesPriceSourceV2(
                                scope = scope,
                                lineId = sel.portionId,
                                portionId = sel.portionId,
                                skuId = ingredientSkuId,
                                companyPublicationId = pubId,
                                companyPriceRuleId = priceRuleId,
                                companyPriceRevision = Revision(1),
                                companyPriceDigest = sha256("wave19-food-price".encodeToByteArray()),
                                companyUnitPrice = zeroPrice,
                                effectiveUnitPrice = zeroPrice,
                                policyEntryId = null,
                                policyEntryRevision = null,
                                policyPublicationId = null,
                                policyEntryDigest = null,
                                branchOverrideEventId = null,
                                branchOverrideRevision = null,
                            )
                            return LocalFoodQuotedBatchV1(pricing, listOf(snapshot), listOf(priceSource))
                        }
                    }
                }
                override suspend fun currentForSend(view: CommandReadView, snapshot: LocalFoodRecipeSnapshotV1): Boolean = true
                override suspend fun requireHistorical(view: CommandReadView, snapshot: LocalFoodRecipeSnapshotV1) = Unit
                override suspend fun prepareKitchenExecution(
                    view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
                    snapshots: List<LocalFoodRecipeSnapshotV1>,
                ): PreparedMutationAdmissionRestriction? = null
                override suspend fun observeReservationAuthority(
                    view: CommandReadView, lines: List<LocalStockAllocationRequest>,
                ): Set<RecoveryResourceKey> = emptySet()
                override suspend fun requireOriginalReservationAuthority(
                    sources: LocalCommerceOriginalSources, line: LocalStockDemandLine,
                ): Set<RecoveryResourceKey> = emptySet()
            }

            val stock = LocalStockRepository(
                relationalCompositeVerifiers = listOf(LocalFoodStockServices.producer(foodSource)),
                relationalAuthority = stockAuthority,
            )
            val store = AtomicMasterStore(
                database = db,
                scope = scope,
                authority = authority,
                handlers = LocalStockRelationalServices(stock, stockAuthority).commands + listOf(
                    LocalCashHandler(),
                    LocalFoodStockHandler(stock, stockAuthority, foodSource),
                    LocalTipHandler(),
                ),
                readHandlers = listOf(LocalTipReadHandler()),
                authorizationSource = allowAllAuth(),
                runtimeVerifier = verifiedRuntime,
                clock = MasterClock { at },
                stockProjection = LocalStockRelationalCodecV2,
            )
            val cashier = principalFor(cashierId)

            // 1. Initialize relational stock and post opening stock for ingredientSkuId.
            assertTrue(
                assertIs<MutationReply.Recorded>(
                    store.execute(cashier, LocalStockRelationalCommandsV2.initializeFresh(OperationId.random(), id(902), "init.fresh")),
                ).committed,
            )
            val rawOpenStock = store.execute(
                cashier,
                LocalStockRelationalCommandsV2.opening(
                    OperationId.random(),
                    LocalGoodsReceiptRequest(
                        receiptId = id(340),
                        basisId = basisId,
                        expectedBasisRevision = Revision(1),
                        items = listOf(LocalStockItemVersion(ingredientSkuId, null)),
                        lines = listOf(
                            LocalGoodsReceiptLine(
                                lineId = id(341),
                                allocationId = allocationId,
                                sourceId = id(342),
                                skuId = ingredientSkuId,
                                warehouseId = warehouseId,
                                quantity = Quantity(unitId, 10, 0),
                                conversion = null,
                                lotId = null,
                                expiresAt = null,
                                disposition = LocalReceiptDisposition.RELEASED,
                                originalValue = Money(Currency.EGP, 1_000L),
                            ),
                        ),
                        reasonCode = "opening.seed",
                    ),
                ),
            )
            val openStockReply = assertIs<MutationReply.Recorded>(
                rawOpenStock,
                "Opening stock got $rawOpenStock (reason=${(rawOpenStock as? MutationReply.Deferred)?.reason})",
            )
            assertTrue(openStockReply.committed, "Opening stock must commit")

            // 2. Configure cash drawer/custodian and open session.
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashier, LocalCashRequestV1.ConfigureDrawer(drawerId, "Cafe Counter", Currency.EGP)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashier, LocalCashRequestV1.ConfigureCustodian(cashierId)))
            assertIs<LocalSalesResultV1.Applied>(
                execCash(
                    store,
                    cashier,
                    LocalCashRequestV1.Open(
                        sessionId, drawerId, Revision(0), Revision(0),
                        BusinessDate(LocalDate(2026, 12, 31)), id(345),
                        Money(Currency.EGP, 5_000L), LocalCashEvidenceV1(id(346), at),
                    ),
                ),
            )

            // 3. Create COUNTER food order -> Add 1 zero-payable portion -> BeginCollection -> FinalizePaid.
            val draftReply = assertIs<MutationReply.Recorded>(
                store.execute(
                    cashier,
                    LocalFoodStockCodecV2.command(
                        OperationId.random(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderId, LocalSalesActivity.CAFE, LocalFoodServiceV1(LocalSalesChannel.COUNTER, "Counter 1")),
                        ),
                    ),
                ),
            )
            assertTrue(draftReply.committed, "CreateDraft must commit")

            val rawAdd = store.execute(
                cashier,
                LocalFoodStockCodecV2.command(
                    OperationId.random(),
                    LocalFoodStockRequestV2.ActivityProtectedAdd(
                        LocalFoodRequestV1.Add(
                            orderId = orderId,
                            expectedOrderRevision = Revision(1),
                            expectedCatalogRevision = Revision(1),
                            portions = listOf(
                                LocalFoodPortionSelectionV1(
                                    portionId = realPortionId,
                                    itemId = ingredientSkuId,
                                    recipeId = recipeId,
                                    expectedRecipeRevision = Revision(1),
                                    choiceId = choiceId,
                                    modifierIds = emptyList(),
                                    quantity = Quantity(unitId, 1, 0),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val addReply = assertIs<MutationReply.Recorded>(
                rawAdd,
                "ActivityProtectedAdd got $rawAdd (reason=${(rawAdd as? MutationReply.Deferred)?.reason})",
            )
            assertTrue(addReply.committed, "ActivityProtectedAdd must commit")

            val beginReply = assertIs<MutationReply.Recorded>(
                store.execute(
                    cashier,
                    LocalFoodStockCodecV2.command(
                        OperationId.random(),
                        LocalFoodStockRequestV2.Financial(
                            LocalFoodFinancialRequestV1.BeginCollection(
                                orderId = orderId,
                                expectedOrderRevision = Revision(2),
                                collectionId = collectionId,
                                sessionId = sessionId,
                                expectedSessionRevision = Revision(0),
                            ),
                        ),
                    ),
                ),
            )
            assertTrue(beginReply.committed, "BeginCollection must commit")

            val rawFinalize = store.execute(
                cashier,
                LocalFoodStockCodecV2.command(
                    OperationId.random(),
                    LocalFoodStockRequestV2.Financial(
                        LocalFoodFinancialRequestV1.FinalizePaid(
                            collectionId = collectionId,
                            expectedCollectionRevision = Revision(0),
                            saleId = saleId,
                        ),
                    ),
                ),
            )
            val finalizeReply = assertIs<MutationReply.Recorded>(
                rawFinalize,
                "FinalizePaid got $rawFinalize (reason=${(rawFinalize as? MutationReply.Deferred)?.reason})",
            )
            assertTrue(finalizeReply.committed, "FinalizePaid (zero-payable) must commit, got code=${finalizeReply.code}")

            // 4. PaidPickup with UNKNOWN portionId -> clean Deferred(CURRENT_SOURCE_UNAVAILABLE) refusal,
            //    NEVER STORAGE_UNCERTAIN and ZERO NoSuchElementException!
            val pickupReply = store.execute(
                cashier,
                LocalFoodStockCodecV2.command(
                    OperationId.random(),
                    LocalFoodStockRequestV2.Financial(
                        LocalFoodFinancialRequestV1.PaidPickup(
                            orderId = orderId,
                            expectedOrderRevision = Revision(3),
                            collectionId = collectionId,
                            portionId = unknownPortionId,
                            expectedPortionRevision = Revision(1),
                        ),
                    ),
                ),
            )
            when (pickupReply) {
                is MutationReply.Deferred -> assertEquals(
                    DeferredReason.CURRENT_SOURCE_UNAVAILABLE,
                    pickupReply.reason,
                    "PaidPickup with unknown portionId must cleanly refuse (CURRENT_SOURCE_UNAVAILABLE), NEVER STORAGE_UNCERTAIN",
                )
                is MutationReply.Recorded -> {
                    assertFalse(pickupReply.committed)
                    assertEquals("food.stock.rule.invalid_state", pickupReply.code)
                }
                else -> fail("Unexpected PaidPickup reply: $pickupReply")
            }

            // 5. P1 LocalTips food-sale fallback: record & read tip against the finalized FOOD saleId!
            val tipReply = assertIs<MutationReply.Recorded>(
                store.execute(
                    cashier,
                    MutationRequest(
                        OperationId.random(),
                        LocalTipCodec.COMMAND,
                        LocalTipCodec.encode(
                            LocalTipRequestV1.Record(
                                tipId = tipId,
                                saleId = saleId,
                                sessionId = sessionId,
                                expectedSessionRevision = Revision(0),
                                tenderKind = LocalTipTenderKindV1.CASH,
                                custodyAccount = LocalTipCustodyAccountV1.BRANCH_TIP_POOL,
                                amount = Money(Currency.EGP, 500L),
                                evidence = LocalCashEvidenceV1(id(349), at),
                                reference = "Cafe table tip",
                            ),
                        ),
                    ),
                ),
            )
            assertTrue(tipReply.committed, "Tip on food sale must commit")
            val tipResult = assertIs<LocalTipResultV1.Recorded>(LocalTipCodec.result(tipReply.result))
            assertEquals(saleId, tipResult.tip.saleId)

            val readTipReply = assertIs<ReadReply.Data>(store.read(cashier, LocalTipCodec.request(LocalTipQueryV1.Sale(saleId))))
            val tipPage = assertIs<LocalTipPageV1.Sale>(LocalTipCodec.page(readTipReply.payload))
            assertEquals(listOf(tipId), tipPage.tips.map { it.tipId })
        } finally {
            closeDatabase(db, dir)
        }
    }

    @Test
    fun peripheralDrawerKickWith70Arabic256CharReasonsStaysWithin32KiBAndSucceeds() = runTest {
        val (db, dir) = openDatabase("wave19-drawer-arabic-")
        try {
            val store = AtomicMasterStore(
                database = db,
                scope = scope,
                authority = authority,
                handlers = listOf(LocalPeripheralOutputHandler()),
                readHandlers = listOf(LocalPeripheralOutputReadHandler()),
                authorizationSource = allowAllAuth(),
                runtimeVerifier = verifiedRuntime,
                clock = MasterClock { at },
            )
            val cashier = principalFor(cashierId)
            val routeId = id(401)
            val drawerId = id(402)

            val routeReply = assertIs<MutationReply.Recorded>(
                store.execute(
                    cashier,
                    LocalPeripheralOutputCodec.command(
                        OperationId.random(),
                        LocalPeripheralOutputRequestV1.ConfigureRoute(
                            routeId = routeId,
                            expectedRevision = null,
                            role = LocalPeripheralRoleV1.CASH_DRAWER_BRIDGE,
                            transport = LocalPeripheralTransportV1.USB,
                            osCapabilityProfile = "desktop-escpos",
                            stationCode = "POS-1",
                            ownerDeviceId = authority.deviceId,
                            active = true,
                        ),
                    ),
                ),
            )
            assertTrue(routeReply.committed)

            var expectedRev: Revision? = null
            var lastDrawer: LocalDrawerHardwareAuditViewV1? = null
            for (i in 1..70) {
                // 256-character Arabic reason (~490 UTF-8 bytes per event; 64 events would exceed 32 KiB!).
                val arabicReason = ("سبب فتح الدرج النقدي للمراجعة اليومية رقم $i — " + "أ".repeat(256)).take(256)
                assertEquals(256, arabicReason.length)
                assertTrue(arabicReason.encodeToByteArray().size > 450)

                val kickReply = store.execute(
                    cashier,
                    LocalPeripheralOutputCodec.command(
                        OperationId.random(),
                        LocalPeripheralOutputRequestV1.TriggerDrawerKick(
                            drawerId = drawerId,
                            expectedRevision = expectedRev,
                            routeId = routeId,
                            assignedCustodianId = cashierId,
                            eventId = id(1000 + i),
                            purpose = LocalDrawerKickPurposeV1.CASH_SALE_CHANGE,
                            outcome = LocalDrawerHardwareOutcomeV1.OPENED,
                            reason = arabicReason,
                        ),
                    ),
                )
                val recorded = assertIs<MutationReply.Recorded>(
                    kickReply,
                    "Kick #$i must commit cleanly within 32 KiB, got $kickReply",
                )
                assertTrue(recorded.committed, "Kick #$i must commit")
                assertTrue(recorded.result.size <= 32_768, "Kick #$i reply exceeded 32 KiB: ${recorded.result.size}")
                val result = assertIs<LocalPeripheralOutputResultV1.DrawerRecorded>(
                    LocalPeripheralOutputCodec.decodeResult(recorded.result),
                )
                assertEquals(i, result.drawer.openCount)
                assertEquals(i, result.drawer.events.last().sequence)
                expectedRev = result.drawer.revision
                lastDrawer = result.drawer
            }

            val finalDrawer = checkNotNull(lastDrawer)
            assertEquals(70, finalDrawer.openCount)
            assertEquals(70, finalDrawer.events.last().sequence)
            assertTrue(finalDrawer.events.size < 64, "UTF-8 byte budget trimming must keep fewer than 64 256-char Arabic events")

            val readReply = assertIs<ReadReply.Data>(store.read(cashier, LocalPeripheralOutputCodec.read(drawerId)))
            val readDrawer = assertIs<LocalPeripheralOutputReadResultV1.Drawer>(
                LocalPeripheralOutputCodec.decodeRead(readReply.payload),
            ).drawer
            assertEquals(70, readDrawer.openCount)
            assertEquals(70, readDrawer.events.last().sequence)
        } finally {
            closeDatabase(db, dir)
        }
    }

    @Test
    fun paymentCorrectionOnExchangeOffsetReturnsTypedRefusedNeverLocalSalesResultRejected() = runTest {
        val (db, dir) = openDatabase("wave19-payment-corr-")
        try {
            val unitId = id(500)
            val productId = id(501)
            val skuId = id(502)
            val warehouseId = id(503)
            val basisId = id(504)
            val allocationId = id(505)
            val portionId = id(506)
            val taxId = id(507)
            val pubId = id(508)
            val priceRuleId = id(509)
            val drawerId = id(510)
            val sessionId = id(511)
            val orderId = id(512)
            val saleId = id(513)
            val attemptId = id(514)
            val exchangeId = id(515)
            val returnId = id(516)

            // Seed 1 genuine authority stamp + opening stock so we obtain a real PaidSale & closed CashSession.
            val stampKey = AggregateKey("test.wave19.corr.auth", id(599))
            val stampPayload = StoredBytes("{\"wave19\":true}".encodeToByteArray())
            val stampDigest = sha256(stampPayload.copyBytes())
            db.facts().insertAggregate(
                AggregateRow(
                    scope = scopeKey,
                    kind = stampKey.kind,
                    id = stampKey.id.value,
                    revision = 1L,
                    schema = "test.wave19.corr.auth/v1",
                    payload = stampPayload.copyBytes(),
                    payloadHash = stampDigest.value,
                ),
            )
            val stamp = LocalStockSourceStamp(stampKey, Revision(1), stampDigest)
            val stockAuthority = testStockAuthority(
                skuId = skuId,
                productId = productId,
                unitId = unitId,
                warehouseId = warehouseId,
                basisId = basisId,
                allocationId = allocationId,
                policyId = id(598),
                stamp = stamp,
            )
            val quoteSource = object : TransactionSalesStockQuoteSource {
                override suspend fun currentNormalized(view: CommandReadView, selection: LocalOrderSelectionV1): PreparedSalesQuote {
                    val line = selection.lines.single()
                    val unitPrice = UnitPrice.parse(Currency.EGP, "15.00")
                    return object : PreparedSalesQuote {
                        override val scope: BranchScope = this@Wave19SalesStoreHardeningTest.scope
                        override val recoveryResources: Set<RecoveryResourceKey> = emptySet()
                        override fun quote(quoteId: DomainId, quoteRevision: Revision, at: UtcInstant): LocalSalesQuotedOrder {
                            val pricing = OperationalPricingEngine.calculate(
                                PricingRequest(
                                    snapshotId = quoteId,
                                    revision = quoteRevision,
                                    currency = Currency.EGP,
                                    lines = listOf(
                                        ResolvedPriceLine(
                                            lineId = line.lineId,
                                            portionId = line.portionId,
                                            priceRevision = selection.expectedCatalogRevision,
                                            quantity = line.quantity,
                                            unitPrice = unitPrice,
                                            inclusion = TaxInclusion.INCLUSIVE,
                                            tax = TaxSnapshot(taxId, Revision(0), "VAT0", PercentageRate.parse("0")),
                                        ),
                                    ),
                                ),
                            )
                            val priceSource = LocalSalesPriceSourceV2(
                                scope, line.lineId, line.portionId, skuId, pubId, priceRuleId, Revision(1),
                                sha256("wave19-corr-price".encodeToByteArray()), unitPrice, unitPrice,
                                null, null, null, null, null, null,
                            )
                            return LocalSalesQuotedOrder(
                                pricing,
                                RetailStockRequirements.normalized(listOf(RetailStockDemandV2(line.portionId, skuId, warehouseId, line.quantity))),
                                LocalSalesPriceSourceProfile.LOCAL_RETAIL_COMPANY_BRANCH_V2,
                                listOf(priceSource),
                            )
                        }
                    }
                }
                override suspend fun requireOriginalNormalized(sources: LocalCommerceOriginalSources, selection: LocalOrderSelectionV1, actual: LocalSalesQuotedOrder) = emptySet<RecoveryResourceKey>()
                override suspend fun observeReservationAuthority(view: CommandReadView, lines: List<LocalStockAllocationRequest>) = emptySet<RecoveryResourceKey>()
                override suspend fun requireOriginalReservationAuthority(sources: LocalCommerceOriginalSources, line: LocalStockDemandLine) = emptySet<RecoveryResourceKey>()
            }

            val stock = LocalStockRepository(
                relationalCompositeVerifiers = listOf(
                    LocalCollectionCompositeVerifier.normalized(quoteSource, UnavailableHistoricalSalesTenderPolicySourceV1),
                ),
                relationalAuthority = stockAuthority,
            )
            val store = AtomicMasterStore(
                database = db,
                scope = scope,
                authority = authority,
                handlers = LocalStockRelationalServices(stock, stockAuthority).commands + listOf(
                    LocalCashHandler(),
                    LocalCollectionStockHandler(stock, stockAuthority, quoteSource),
                    LocalPaymentCorrectionHandler(stock),
                    LocalPaymentCorrectionHandlerV2(stock),
                    LocalCashCloseNoteHandler(),
                ),
                readHandlers = listOf(rawReadHandler()),
                authorizationSource = allowAllAuth(),
                runtimeVerifier = verifiedRuntime,
                clock = MasterClock { at },
                stockProjection = LocalStockRelationalCodecV2,
            )
            val manager = principalFor(managerId)
            val cashier = principalFor(cashierId)

            assertTrue(assertIs<MutationReply.Recorded>(store.execute(cashier, LocalStockRelationalCommandsV2.initializeFresh(OperationId.random(), id(903), "init.fresh"))).committed)
            val rawOpenCorr = store.execute(
                cashier,
                LocalStockRelationalCommandsV2.opening(
                    OperationId.random(),
                    LocalGoodsReceiptRequest(
                        id(540), basisId, Revision(1),
                        listOf(LocalStockItemVersion(skuId, null)),
                        listOf(LocalGoodsReceiptLine(id(541), allocationId, id(542), skuId, warehouseId, Quantity(unitId, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, Money(Currency.EGP, 1_000L))),
                        "opening.seed",
                    ),
                ),
            )
            assertTrue(
                assertIs<MutationReply.Recorded>(
                    rawOpenCorr,
                    "Opening stock (corr) got $rawOpenCorr (reason=${(rawOpenCorr as? MutationReply.Deferred)?.reason})",
                ).committed,
            )
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashier, LocalCashRequestV1.ConfigureDrawer(drawerId, "Counter Corr", Currency.EGP)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashier, LocalCashRequestV1.ConfigureCustodian(cashierId)))
            assertIs<LocalSalesResultV1.Applied>(
                execCash(store, cashier, LocalCashRequestV1.Open(sessionId, drawerId, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 12, 31)), id(543), Money(Currency.EGP, 0L), LocalCashEvidenceV1(id(544), at))),
            )

            val selection = LocalOrderSelectionV1(
                LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
                listOf(LocalOrderLineV1(id(545), portionId, skuId, Quantity(unitId, 1, 0))),
            )
            assertTrue(
                assertIs<MutationReply.Recorded>(
                    store.execute(cashier, MutationRequest(OperationId.random(), StockStreamingCommandsV2.COLLECTION, LocalCollectionStockCodecV2.encode(LocalCollectionStockRequestV2.CreateOrder(orderId, selection)))),
                ).committed,
            )
            assertTrue(
                assertIs<MutationReply.Recorded>(
                    store.execute(
                        cashier,
                        MutationRequest(
                            OperationId.random(),
                            StockStreamingCommandsV2.COLLECTION,
                            LocalCollectionStockCodecV2.encode(
                                LocalCollectionStockRequestV2.AtomicCounterCheckout(
                                    orderId = orderId,
                                    expectedOrderRevision = Revision(0),
                                    sessionId = sessionId,
                                    expectedSessionRevision = Revision(0),
                                    collectionId = id(546),
                                    reservationId = id(547),
                                    saleId = saleId,
                                    issueId = id(548),
                                    payment = LocalAtomicCounterPaymentV2.Cash(attemptId, Money(Currency.EGP, 1_500L), Money(Currency.EGP, 0L), LocalCashEvidenceV1(id(549), at)),
                                    reservationExpiresAt = expiresAt,
                                ),
                            ),
                        ),
                    ),
                ).committed,
            )
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashier, LocalCashRequestV1.BeginClosing(sessionId, Revision(1), Revision(2))))
            assertIs<LocalSalesResultV1.Applied>(
                execCash(store, cashier, LocalCashRequestV1.SubmitClose(sessionId, Revision(2), Money(Currency.EGP, 1_500L), LocalCashEvidenceV1(id(550), at), Money(Currency.EGP, 1_500L))),
            )

            // 1. Decode genuine PaidSale and substitute Tender.ExchangeOffset into its payment to verify pre-refusal!
            val saleRow = checkNotNull(db.facts().aggregate(scopeKey, LocalSalesStoreProfile.SALE_KIND, saleId.value))
            val sessionRow = checkNotNull(db.facts().aggregate(scopeKey, CashNonSaleStoreProfile.SESSION_KIND, sessionId.value))
            val sessionJson = readDecompressedPayload(store, cashier, CashNonSaleStoreProfile.SESSION_KIND, sessionId)
            val saleJson = readDecompressedPayload(store, cashier, LocalSalesStoreProfile.SALE_KIND, saleId)
            val closedSession = SalesSnapshotCodec.decodeCashSession(
                sessionJson,
                SalesSnapshotBinding(SalesSnapshotKind.CASH_SESSION, scope, sessionId, Revision(sessionRow.revision - 1L)),
            )
            val exchangeOffsetJson = saleJson
                .replace(
                    "\"tender\":{\"type\":\"CASH\"}",
                    "\"tender\":{\"type\":\"EXCHANGE_OFFSET\",\"exchangeId\":\"${exchangeId.value}\",\"returnId\":\"${returnId.value}\",\"source\":{\"type\":\"CASH\"}}",
                )
                .replace(Regex("\"cashReceived\":\\{[^}]+\\}"), "\"cashReceived\":null")
                .replace(Regex("\"changeGiven\":\\{[^}]+\\}"), "\"changeGiven\":null")
            assertNotEquals(saleJson, exchangeOffsetJson, "Must substitute CASH tender with EXCHANGE_OFFSET in canonical snapshot JSON")
            val offsetSale = SalesSnapshotCodec.decodePaidSale(
                exchangeOffsetJson,
                SalesSnapshotBinding(SalesSnapshotKind.PAID_SALE, scope, saleId, Revision(0)),
            )
            val offsetPayment = offsetSale.payments.single()
            assertIs<Tender.ExchangeOffset>(offsetPayment.tender)

            val request = LocalPaymentCorrectionRequestV1(
                saleId = saleId,
                paymentAttemptId = attemptId,
                expectedSessionRevision = closedSession.revision,
                expectedLatestCorrectionId = null,
                expectedAmount = Money(Currency.EGP, 1_500L),
                correctedTender = LocalTenderSelectionV1.Cash,
                evidence = LocalCashEvidenceV1(id(551), at),
                reason = "Attempted exchange offset correction",
            )
            val refusal = paymentCorrectionFirstRefusalInput(
                request = request.toInput(),
                source = LocalPaymentCorrectionSaleCut(
                    original = LocalReturnSaleCut(
                        sale = LocalSalesRow(
                            StoredAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, saleId), Revision(saleRow.revision), saleRow.schema, StoredBytes(saleRow.payload), PayloadDigest(saleRow.payloadHash)),
                            offsetSale,
                        ),
                        priceSources = null,
                        returnPolicyCapture = null,
                    ),
                    session = closedSession,
                ),
                payment = offsetPayment,
                head = null,
                duplicate = false,
                tender = LocalPaymentCorrectionTenderCut(Tender.Cash),
            )
            assertEquals(LocalPaymentCorrectionRefusalV1.TENDER_NOT_AVAILABLE, refusal)
            val refusedOutcome = paymentCorrectionRefused(checkNotNull(refusal))
            assertEquals(LocalPaymentCorrectionProfileV1.REFUSAL, refusedOutcome.code)
            assertEquals(
                LocalPaymentCorrectionResultV1.Refused(LocalPaymentCorrectionRefusalV1.TENDER_NOT_AVAILABLE),
                LocalPaymentCorrectionCodec.result(refusedOutcome.result),
            )

            // 2. End-to-end store execution of LocalPaymentCorrectionHandler V1 & LocalCashCloseNoteHandler:
            //    Refusals MUST decode via their own wire codec and NEVER persist LocalSalesResultV1.Rejected.
            val missingSaleRequest = request.copy(saleId = id(589))
            val v1Reply = assertIs<MutationReply.Recorded>(
                store.execute(
                    manager,
                    MutationRequest(
                        OperationId.random(),
                        LocalPaymentCorrectionCodec.COMMAND,
                        LocalPaymentCorrectionCodec.encode(missingSaleRequest),
                    ),
                ),
            )
            assertFalse(v1Reply.committed)
            assertEquals(LocalPaymentCorrectionProfileV1.REFUSAL, v1Reply.code)
            assertEquals(
                LocalPaymentCorrectionResultV1.Refused(LocalPaymentCorrectionRefusalV1.SOURCE_NOT_AVAILABLE),
                LocalPaymentCorrectionCodec.result(v1Reply.result),
            )

            val noteReply = assertIs<MutationReply.Recorded>(
                store.execute(
                    manager,
                    MutationRequest(
                        OperationId.random(),
                        LocalCashCloseNoteCodec.COMMAND,
                        LocalCashCloseNoteCodec.encode(
                            LocalCashCloseNoteRequestV1(
                                sessionId = id(590),
                                expectedSessionRevision = Revision(2),
                                expectedLatestNoteId = null,
                                evidence = LocalCashEvidenceV1(id(591), at),
                                reason = "Missing shift note refusal test",
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(noteReply.committed)
            assertEquals("cash.close.note.refused", noteReply.code)
            assertEquals(
                LocalCashCloseNoteResultV1.Refused(LocalCashCloseNoteRefusalV1.SESSION_NOT_AVAILABLE),
                LocalCashCloseNoteCodec.result(noteReply.result),
            )
        } finally {
            closeDatabase(db, dir)
        }
    }

    @Test
    fun cashCloseListReadSurfacesUnreviewedShiftsBeyond500LifetimeShiftsAndManagerCanReadDrawersWithoutCustodianRecord() = runTest {
        val (db, dir) = openDatabase("wave19-cash-close-500-")
        try {
            val store = AtomicMasterStore(
                database = db,
                scope = scope,
                authority = authority,
                handlers = listOf(LocalCashHandler()),
                readHandlers = listOf(LocalCashReadHandler(), LocalCashCloseListReadHandler(), rawReadHandler()),
                authorizationSource = allowAllAuth(),
                runtimeVerifier = verifiedRuntime,
                clock = MasterClock { at },
            )
            val manager = principalFor(managerId)
            val cashier = principalFor(cashierId)

            val drawer1 = id(601)
            val drawer2 = id(602)
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureDrawer(drawer1, "Main Counter", Currency.EGP)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureDrawer(drawer2, "Express Counter", Currency.EGP)))
            // Intentionally configure ONLY cashier as custodian — NOT manager!
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureCustodian(cashierId)))

            // P1: Manager with CASH_READ (but no custodian record) can read LocalCashQueryV1.Drawers cleanly.
            val drawersReply = assertIs<ReadReply.Data>(
                store.read(manager, LocalCashReadCodec.request(LocalCashQueryV1.Drawers())),
            )
            val drawersResult = assertIs<LocalCashReadResultV1.Drawers>(LocalCashReadCodec.decode(drawersReply.payload))
            assertEquals(setOf(drawer1, drawer2), drawersResult.drawers.map { it.id }.toSet())

            // Close and review ONE genuine shift to serve as a schema-authentic template for 510 historical REVIEWED shifts.
            val zero = Money(Currency.EGP, 0L)
            val templateId = lowId(1)
            assertIs<LocalSalesResultV1.Applied>(
                execCash(store, cashier, LocalCashRequestV1.Open(templateId, drawer1, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 1, 1)), lowId(10_001), zero, LocalCashEvidenceV1(lowId(20_001), at))),
            )
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashier, LocalCashRequestV1.BeginClosing(templateId, Revision(0), Revision(0))))
            assertIs<LocalSalesResultV1.Applied>(
                execCash(store, cashier, LocalCashRequestV1.SubmitClose(templateId, Revision(1), zero, LocalCashEvidenceV1(lowId(30_001), at), zero)),
            )
            assertIs<LocalSalesResultV1.Applied>(
                execCash(store, manager, LocalCashRequestV1.Review(templateId, Revision(2), LocalCashEvidenceV1(lowId(40_001), at), "Reviewed historical #1")),
            )

            // Clone the schema-authentic REVIEWED row for IDs lowId(2)..lowId(510) (all sort BEFORE highId(1..3)!).
            val templateRow = checkNotNull(db.facts().aggregate(scopeKey, CashNonSaleStoreProfile.SESSION_KIND, templateId.value))
            val templateJson = readDecompressedPayload(store, manager, CashNonSaleStoreProfile.SESSION_KIND, templateId)
            val templateOpenSourceId = lowId(10_001)
            for (i in 2..510) {
                val sid = lowId(i)
                val openSrcId = lowId(10_000 + i)
                val clonedBytes = templateJson
                    .replace(templateId.value, sid.value)
                    .replace(templateOpenSourceId.value, openSrcId.value)
                    .encodeToByteArray()
                val clonedHash = sha256(clonedBytes).value
                db.facts().insertAggregate(
                    AggregateRow(
                        scope = scopeKey,
                        kind = CashNonSaleStoreProfile.SESSION_KIND,
                        id = sid.value,
                        revision = 1L,
                        schema = templateRow.schema,
                        payload = clonedBytes,
                        payloadHash = clonedHash,
                    ),
                )
                for (rev in 1L until templateRow.revision) {
                    db.facts().replaceAggregate(
                        scope = scopeKey,
                        kind = CashNonSaleStoreProfile.SESSION_KIND,
                        id = sid.value,
                        expectedRevision = rev,
                        nextRevision = rev + 1L,
                        schema = templateRow.schema,
                        payload = clonedBytes,
                        hash = clonedHash,
                    )
                }
                val sessionClaim = LocalSalesStoreProfile.unique("cash_session", sid)
                val openClaim = LocalSalesStoreProfile.unique("opening_source", openSrcId)
                db.facts().insertClaim(ClaimRow(scopeKey, sessionClaim.namespace, sessionClaim.key, sid.value))
                db.facts().insertClaim(ClaimRow(scopeKey, openClaim.namespace, openClaim.key, sid.value))
            }

            // Now close 3 real unreviewed SUBMITTED_CLOSED shifts via LocalCashHandler with high UUIDs (019ad919-ffff-...)
            // that sort AFTER all 510 historical shifts!
            val newShiftIds = listOf(highId(1), highId(2), highId(3))
            var drawerRev = Revision(0)
            var custRev = Revision(2) // cashier already had 1 shift opened & closed on drawer1 (rev 0 -> 1 -> 2)
            for ((idx, sid) in newShiftIds.withIndex()) {
                assertIs<LocalSalesResultV1.Applied>(
                    execCash(
                        store,
                        cashier,
                        LocalCashRequestV1.Open(
                            sid, drawer2, drawerRev, custRev,
                            BusinessDate(LocalDate(2026, 12, 29 + idx)),
                            highId(100 + idx), zero, LocalCashEvidenceV1(highId(200 + idx), at),
                        ),
                    ),
                )
                assertIs<LocalSalesResultV1.Applied>(
                    execCash(store, cashier, LocalCashRequestV1.BeginClosing(sid, Revision(0), Revision(0))),
                )
                assertIs<LocalSalesResultV1.Applied>(
                    execCash(
                        store,
                        cashier,
                        LocalCashRequestV1.SubmitClose(sid, Revision(1), zero, LocalCashEvidenceV1(highId(300 + idx), at), zero),
                    ),
                )
                drawerRev = Revision(drawerRev.value + 2)
                custRev = Revision(custRev.value + 2)
            }

            // Unreviewed-only query MUST return all 3 newly closed shifts despite > 500 lifetime shifts!
            val unreviewedReply = assertIs<ReadReply.Data>(
                store.read(manager, LocalCashCloseListReadCodec.request(LocalCashCloseListQueryV1(includeReviewed = false))),
            )
            val unreviewed = LocalCashCloseListReadCodec.decode(unreviewedReply.payload)
            assertEquals(
                newShiftIds.reversed(),
                unreviewed.items.map { it.sessionId },
                "All 3 unreviewed shifts after 510 reviewed shifts must surface newest-first",
            )
            assertTrue(unreviewed.items.all { !it.reviewed && it.status == "SUBMITTED_CLOSED" })

            // includeReviewed = true MUST still put all 3 unreviewed shifts first!
            val allReply = assertIs<ReadReply.Data>(
                store.read(manager, LocalCashCloseListReadCodec.request(LocalCashCloseListQueryV1(includeReviewed = true, limit = 5))),
            )
            val all = LocalCashCloseListReadCodec.decode(allReply.payload)
            assertEquals(newShiftIds.reversed(), all.items.take(3).map { it.sessionId })
            assertTrue(all.items[3].reviewed)
            assertNotNull(all.nextAfter)
        } finally {
            closeDatabase(db, dir)
        }
    }

    @Test
    fun branchReportExportFileV1AcceptsExtendedMaxBytesAndDestinationQueueHandlesWireCapacityCleanly() {
        val v1File = LocalBranchReportExportFileV1(
            sourceBranchRevision = Revision(12),
            sourceObservedAt = at,
            contentDigest = sha256("wave19-export-64kb".encodeToByteArray()),
            byteCount = LocalBranchReportSectionCsvV2.MAX_BYTES,
        )
        assertEquals(65_536, v1File.byteCount)
        assertFailsWith<IllegalArgumentException> {
            LocalBranchReportExportFileV1(
                sourceBranchRevision = Revision(12),
                sourceObservedAt = at,
                contentDigest = sha256("wave19-export-64kb-plus-1".encodeToByteArray()),
                byteCount = LocalBranchReportSectionCsvV2.MAX_BYTES + 1,
            )
        }
        val extendedFile = LocalBranchReportExportFileV1(
            sourceBranchRevision = Revision(12),
            sourceObservedAt = at,
            contentDigest = sha256("wave19-export-4mb".encodeToByteArray()),
            byteCount = LocalBranchReportSectionCsvV2.EXTENDED_MAX_BYTES,
            extendedCoverage = true,
        )
        assertEquals(4_194_304, extendedFile.byteCount)

        // Build an oversized cursor (well above 16 KiB) and verify proposeDestinationQueue refuses cleanly
        // with QUEUE_BACKPRESSURE_LIMIT instead of throwing LocalSalesWireCapacityExceeded.
        val hugeEntries = (1..400).map { seq ->
            DestinationCursorEntryV1(seq.toLong(), id(7000 + seq), LocalDestinationJobStateV1.QUEUED)
        }
        val oversizedCursor = DestinationCursorRecordV1(
            scope = LocalSalesScope.from(scope),
            destination = LocalOutboxDestinationV1.LOCAL_PRINTER,
            revision = Revision(400),
            lastEnqueuedSequence = 400L,
            contiguousAckedSequence = 0L,
            entries = hugeEntries,
        )
        val cursorRow = LocalSalesRow(
            StoredAggregate(
                LocalDestinationQueueCodec.cursorKey(LocalOutboxDestinationV1.LOCAL_PRINTER),
                Revision(401),
                LocalSalesStoreProfile.schema(LocalDestinationQueueCodec.CURSOR_KIND),
                StoredBytes(ByteArray(1)),
                sha256(ByteArray(1)),
            ),
            oversizedCursor,
        )
        val outcome = proposeDestinationQueue(
            scope = scope,
            request = LocalDestinationQueueRequestV1.Enqueue(
                jobId = id(7999),
                destination = LocalOutboxDestinationV1.LOCAL_PRINTER,
                sourceDocumentId = id(7998),
                idempotencyKey = "wave19-cap-check",
                payloadDigest = sha256("payload".encodeToByteArray()),
                maxPendingDepth = 10_000,
            ),
            existingJob = null,
            cursor = cursorRow,
            existingIdemOwner = null,
            recordedAt = at,
        )
        val reject = assertIs<ProposedOutcome.Reject>(outcome)
        assertEquals(
            LocalDestinationQueueResultV1.Refused(LocalDestinationQueueRefusalV1.QUEUE_BACKPRESSURE_LIMIT),
            LocalDestinationQueueCodec.decodeResult(reject.result),
        )
    }
}
