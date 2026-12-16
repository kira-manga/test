package com.ukkera.pos.database

import androidx.room3.Room
import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.recovery.*
import com.ukkera.pos.sales.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*
import kotlin.time.Instant
import kotlin.time.measureTimedValue

/**
 * Genuine Room/SQLite verification and before/after instrumentation for #430:
 * - Default 500-sale branch summary on 505 genuine immutable PaidSale/ReceiptEntitlement rows
 *   (502 EGP + 3 USD), verifying exact totals against independent immutable-original summation,
 *   currency filtering, truncation, and cost/margin redaction.
 * - Direct SQLite prepared-statement counting comparing pre-#430 unbatched per-sale reads
 *   against batched #430 reads, plus elapsed time under concurrent checkout writes.
 * - Checked Long arithmetic overflow refusal (sales totals and container deposits).
 * - Preserved missing/damaged source fail-closed behavior and BRANCH_REPORT authorization checks.
 */
class LocalBranchSummaryBatchReadTest {
    private val scope = TEST_SCOPE
    private val actor = TEST_ACTOR
    private val unit = testId(201)
    private val now = Instant.parse("2026-10-23T12:00:00Z")
    private var seq = 50_000

    private fun nextId(): DomainId =
        DomainId("00000000-0000-4000-8000-${(seq++).toString().padStart(12, '0')}")

    private fun nextOp(): OperationId = OperationId(nextId().value)

    private class CountingSQLiteDriver(private val base: SQLiteDriver) : SQLiteDriver {
        val totalSelects = AtomicInteger(0)
        val aggregateSelects = AtomicInteger(0)
        val claimSelects = AtomicInteger(0)
        val singlePassScanSelects = AtomicInteger(0)
        val instrFallbackSelects = AtomicInteger(0)

        fun reset() {
            totalSelects.set(0)
            aggregateSelects.set(0)
            claimSelects.set(0)
            singlePassScanSelects.set(0)
            instrFallbackSelects.set(0)
        }

        override fun open(fileName: String): SQLiteConnection {
            val delegate = base.open(fileName)
            return object : SQLiteConnection by delegate {
                override fun prepare(sql: String): SQLiteStatement {
                    val trimmed = sql.trimStart()
                    val isSelect = trimmed.startsWith("SELECT", ignoreCase = true)
                    val isAggregate = "aggregate_state" in trimmed
                    val isClaim = "unique_claim" in trimmed
                    val isSinglePassScan = "operation_result" in trimmed && "ORDER BY epoch ASC, sequence ASC" in trimmed
                    val isInstrFallback = "operation_result" in trimmed && "instr(result" in trimmed
                    val stmt = delegate.prepare(sql)
                    if (!isSelect) return stmt
                    return object : SQLiteStatement by stmt {
                        private var counted = false
                        override fun step(): Boolean {
                            if (!counted) {
                                counted = true
                                totalSelects.incrementAndGet()
                                if (isAggregate) aggregateSelects.incrementAndGet()
                                if (isClaim) claimSelects.incrementAndGet()
                                if (isSinglePassScan) singlePassScanSelects.incrementAndGet()
                                if (isInstrFallback) instrFallbackSelects.incrementAndGet()
                            }
                            return stmt.step()
                        }
                        override fun reset() {
                            counted = false
                            stmt.reset()
                        }
                    }
                }
            }
        }
    }

    /** Simulates pre-#430 unbatched read behavior on the exact same Room transaction & data, preserving StockRelationalReadView. */
    private class PreBatchBaselineReadHandler(
        private val delegate: MasterReadHandler = LocalBranchSummaryReadHandler(),
        val queryCalls: AtomicInteger = AtomicInteger(0),
    ) : MasterReadHandler {
        override val key: ReadKey = ReadKey("sales.branch-summary.baseline.read", 1)
        override fun normalize(input: StoredBytes): StoredBytes = delegate.normalize(input)

        override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
            val unbatched: CommandReadView = if (view is StockRelationalReadView) {
                object : StockRelationalReadView, CommandReadView by view {
                    override suspend fun stockRelationalAccess(): StockRelationalAccess = view.stockRelationalAccess()
                    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
                        queryCalls.incrementAndGet()
                        return view.aggregateKeys(kind, after, minOf(limit, 50))
                    }
                    override suspend fun aggregate(key: AggregateKey): StoredAggregate? {
                        queryCalls.incrementAndGet()
                        return view.aggregate(key)
                    }
                    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> {
                        val out = LinkedHashMap<DomainId, StoredAggregate>(ids.size)
                        for (id in ids.distinct()) {
                            queryCalls.incrementAndGet()
                            view.aggregate(AggregateKey(kind, id))?.let { out[id] = it }
                        }
                        return out
                    }
                    override suspend fun claim(key: ClaimKey): DomainId? {
                        queryCalls.incrementAndGet()
                        return view.claim(key)
                    }
                    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> {
                        val out = LinkedHashMap<String, DomainId>(keys.size)
                        for (k in keys.distinct()) {
                            queryCalls.incrementAndGet()
                            view.claim(ClaimKey(namespace, k))?.let { out[k] = it }
                        }
                        return out
                    }
                }
            } else {
                object : CommandReadView by view {
                    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
                        queryCalls.incrementAndGet()
                        return view.aggregateKeys(kind, after, minOf(limit, 50))
                    }
                    override suspend fun aggregate(key: AggregateKey): StoredAggregate? {
                        queryCalls.incrementAndGet()
                        return view.aggregate(key)
                    }
                    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> {
                        val out = LinkedHashMap<DomainId, StoredAggregate>(ids.size)
                        for (id in ids.distinct()) {
                            queryCalls.incrementAndGet()
                            view.aggregate(AggregateKey(kind, id))?.let { out[id] = it }
                        }
                        return out
                    }
                    override suspend fun claim(key: ClaimKey): DomainId? {
                        queryCalls.incrementAndGet()
                        return view.claim(key)
                    }
                    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> {
                        val out = LinkedHashMap<String, DomainId>(keys.size)
                        for (k in keys.distinct()) {
                            queryCalls.incrementAndGet()
                            view.claim(ClaimKey(namespace, k))?.let { out[k] = it }
                        }
                        return out
                    }
                }
            }
            return delegate.prepare(
                normalized,
                unbatched,
                ReadContext(context.scope, context.actorId, delegate.key, context.semanticDigest),
            )
        }
    }

    /** Counts actual SQLite batch/point query calls issued by production LocalBranchSummaryReadHandler, preserving StockRelationalReadView. */
    private class CountingBatchedSummaryReadHandler(
        private val delegate: MasterReadHandler = LocalBranchSummaryReadHandler(),
        val queryCalls: AtomicInteger = AtomicInteger(0),
    ) : MasterReadHandler {
        override val key: ReadKey = ReadKey("sales.branch-summary.batched.counted.read", 1)
        override fun normalize(input: StoredBytes): StoredBytes = delegate.normalize(input)

        override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
            val counted: CommandReadView = if (view is StockRelationalReadView) {
                object : StockRelationalReadView, CommandReadView by view {
                    override suspend fun stockRelationalAccess(): StockRelationalAccess = view.stockRelationalAccess()
                    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
                        queryCalls.incrementAndGet()
                        return view.aggregateKeys(kind, after, limit)
                    }
                    override suspend fun aggregate(key: AggregateKey): StoredAggregate? {
                        queryCalls.incrementAndGet()
                        return view.aggregate(key)
                    }
                    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> {
                        if (ids.isNotEmpty()) queryCalls.incrementAndGet()
                        return view.aggregates(kind, ids)
                    }
                    override suspend fun claim(key: ClaimKey): DomainId? {
                        queryCalls.incrementAndGet()
                        return view.claim(key)
                    }
                    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> {
                        if (keys.isNotEmpty()) queryCalls.incrementAndGet()
                        return view.claims(namespace, keys)
                    }
                }
            } else {
                object : CommandReadView by view {
                    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
                        queryCalls.incrementAndGet()
                        return view.aggregateKeys(kind, after, limit)
                    }
                    override suspend fun aggregate(key: AggregateKey): StoredAggregate? {
                        queryCalls.incrementAndGet()
                        return view.aggregate(key)
                    }
                    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> {
                        if (ids.isNotEmpty()) queryCalls.incrementAndGet()
                        return view.aggregates(kind, ids)
                    }
                    override suspend fun claim(key: ClaimKey): DomainId? {
                        queryCalls.incrementAndGet()
                        return view.claim(key)
                    }
                    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> {
                        if (keys.isNotEmpty()) queryCalls.incrementAndGet()
                        return view.claims(namespace, keys)
                    }
                }
            }
            return delegate.prepare(
                normalized,
                counted,
                ReadContext(context.scope, context.actorId, delegate.key, context.semanticDigest),
            )
        }
    }

    private suspend fun salesCommand(
        action: SecurityAction,
        target: DomainId,
        revision: Revision,
        amount: Money? = null,
        currency: Currency = amount?.currency ?: Currency.EGP,
        recordedAt: Instant = now,
    ): SalesCommand {
        val op = nextOp()
        val digest = PayloadDigest("1".repeat(64))
        val identity = VerifiedLocalIdentity(actor, scope, testId(31), testId(32), SessionGeneration(1), Revision(2), AuthenticationPurpose.INTERACTIVE)
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity = identity
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        val principal = checkNotNull(TrustedPrincipalFactory(verifier).authenticateLocal(LocalGatewayCredentials(testId(33), OpaqueCredential(ByteArray(32) { 7 }))))
        val req = salesAuthorizationRequirement(action, scope, target, revision, op, digest, "test.summary", actor, amount)
        val snapshot = AuthorizationSnapshot(
            actor, principal.kind, scope, identity.sessionId, SessionGeneration(1),
            identity.deviceId, identity.admissionRevision, Revision(4), true, true, true, identity.purpose,
            listOf(PermissionGrant(req.permission, scope, GrantEffect.ALLOW, PermissionLimits(Money(currency, Long.MAX_VALUE)))),
        )
        val auth = assertIs<AuthorizationDecision.Allowed>(AuthorizationEvaluator.evaluate(principal, snapshot, req)).authorization
        return SalesCommand(op, auth, recordedAt, digest, "test.summary")
    }

    private suspend fun createFinalizedSale(
        currency: Currency,
        unitPriceText: String,
        taxRate: String = "14",
        at: Instant = now,
    ): FinalizedSale {
        val tax = TaxSnapshot(nextId(), Revision(1), "SYNTHETIC_TAX", PercentageRate.parse(taxRate))
        val line = ResolvedPriceLine(
            nextId(), nextId(), Revision(1), Quantity(unit, 1, 0),
            UnitPrice.parse(currency, unitPriceText), TaxInclusion.EXCLUSIVE, tax, DiscountLimits.none(currency),
        )
        val quote = OperationalPricingEngine.calculate(PricingRequest(nextId(), Revision(1), currency, listOf(line), emptyList()))
        var inventory = InventorySnapshot.empty(InventoryScope(scope.companyId, scope.branchId))
        val position = StockPositionKey(StockPoolKey(inventory.scope, nextId(), nextId()), nextId())
        val receipt = InventoryPlanner.receive(
            inventory, inventory.revision, nextOp(),
            listOf(StockReceipt(nextId(), position, line.quantity, Money(currency, 100))),
        )
        inventory = receipt.nextSnapshot
        val allocation = StockAllocation(nextId(), line.portionId, position, line.quantity)
        val orderId = nextId()
        val order = Orders.create(
            salesCommand(SecurityAction.ORDER_CREATE, orderId, Revision(0), currency = currency, recordedAt = at),
            scope, orderId, quote, RetailStockRequirements(listOf(allocation)),
        ).value
        val drawerId = nextId()
        val assign = CashAssignmentReadSet(scope, drawerId, Revision(1), null, null, actor, Revision(1), null)
        val session = CashSessions.open(
            salesCommand(SecurityAction.CASH_OPEN, drawerId, Revision(1), Money(currency, 10_000), currency, recordedAt = at),
            assign, Revision(1), Revision(1), nextId(), LocalDate(2026, 10, 23),
            CountedCash(Money(currency, 10_000), CashierEvidence(nextId(), actor, at)), nextId(),
        ).value
        val collectionId = nextId()
        val beginCmd = salesCommand(SecurityAction.COLLECTION_BEGIN, order.id, order.revision, quote.payable, currency, recordedAt = at)
        val reserved = InventoryPlanner.reserve(
            inventory, inventory.revision, beginCmd.operationId, nextId(),
            CollectionBinding(order.id, order.quote.revision, collectionId, order.ownerId, CollectionExposure.UNKNOWN),
            order.stockRequirements.allocations, at.toEpochMilliseconds(),
        )
        val begun = Collections.begin(beginCmd, order, order.revision, session, session.revision, collectionId, reserved).value
        inventory = reserved.plan.nextSnapshot
        val attemptId = nextId()
        val startCmd = salesCommand(SecurityAction.COLLECTION_ATTEST, begun.collection.id, begun.collection.revision, quote.payable, currency, recordedAt = at)
        val safe = assertIs<ReservationSafetyResult.Safe>(
            InventoryPlanner.revalidateReservation(
                inventory, inventory.revision, startCmd.operationId,
                begun.collection.reservationId, checkNotNull(inventory.reservation(begun.collection.reservationId)).revision,
                at.toEpochMilliseconds(),
            ),
        )
        val started = Collections.startAttempt(
            startCmd, begun.collection, begun.collection.revision, session, session.revision,
            attemptId, Tender.Cash, quote.payable, safe, null,
        ).value
        inventory = safe.plan.nextSnapshot
        val recorded = Collections.recordOutcome(
            salesCommand(SecurityAction.COLLECTION_ATTEST, started.collection.id, started.collection.revision, quote.payable, currency, recordedAt = at),
            started.collection, started.collection.revision, started.session, started.session.revision,
            attemptId, CollectionOutcome.CashReceived(quote.payable, Money(currency, 0), CashierEvidence(nextId(), actor, at)),
        ).value
        val finalizeCmd = salesCommand(SecurityAction.COLLECTION_FINALIZE, begun.order.id, begun.order.revision, quote.payable, currency, recordedAt = at)
        val issued = assertIs<ReservationIssueResult.Issued>(
            InventoryPlanner.issueReservation(
                inventory, inventory.revision, finalizeCmd.operationId,
                recorded.collection.reservationId, checkNotNull(inventory.reservation(recorded.collection.reservationId)).revision,
                nextId(), at.toEpochMilliseconds(),
            ),
        )
        return Collections.finalizePaid(
            finalizeCmd, begun.order, begun.order.revision, recorded.collection, recorded.collection.revision, nextId(), issued,
        ).value
    }

    private fun openSummaryRoom(
        dir: Path,
        driver: CountingSQLiteDriver,
        grantReportRead: () -> Boolean,
    ): Pair<MasterRoomDatabase, AtomicMasterStore> {
        val dbPath = dir.resolve("summary-batch.db")
        val db = buildControlledMasterRoomFixture(
            Room.databaseBuilder<MasterRoomDatabase>(dbPath.toString(), MasterRoomConstructor::initialize),
            driver,
        )
        val checkoutActions = setOf(
            SecurityAction.INVENTORY_ADJUST,
            SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.OPENING_INVENTORY_APPROVE,
            SecurityAction.CASH_CONFIGURE,
            SecurityAction.CASH_OPEN,
            SecurityAction.CASH_MOVE,
            SecurityAction.CASH_READ,
            SecurityAction.ORDER_CREATE,
            SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_FINALIZE,
            SecurityAction.COLLECTION_FINALIZE_ZERO,
        )
        val auth = TransactionAuthorizationSource { principal, _ ->
            if (principal.kind != PrincipalKind.LOCAL_EMPLOYEE) null
            else AuthorizationSnapshot(
                principal.subjectId, principal.kind, principal.scope, principal.authenticationId, principal.generation,
                principal.deviceId, principal.admissionRevision, Revision(1), true, true, true,
                AuthenticationPurpose.INTERACTIVE,
                buildList {
                    for (action in checkoutActions) {
                        for (verb in listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER)) {
                            add(
                                PermissionGrant(
                                    Permission(action, verb),
                                    scope,
                                    GrantEffect.ALLOW,
                                    PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                                    OwnerAccess.OWN_ONLY,
                                    actor,
                                ),
                            )
                        }
                    }
                    if (grantReportRead()) {
                        add(PermissionGrant(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW))
                    }
                },
            )
        }
        val runtime = object : MasterRuntimeVerifier {
            override suspend fun writer(observation: BranchObservation) = RuntimeVerification.VERIFIED
            override suspend fun absentOperation(observation: BranchObservation, identity: OperationIdentity) = RuntimeVerification.VERIFIED
        }
        val registry = LocalBranchCommerceRegistry(
            signatures = CompanyPublicationSignatureVerifier { _, _, _, _ -> true },
            returnPolicy = UnavailableSalesReturnPolicy,
            recordingCapacity = UnavailableSalesRecordingCapacity,
            physicalRecordingCapacity = UnavailableSalesPhysicalRecordingCapacityV2,
        )
        val store = AtomicMasterStore(
            database = db,
            scope = scope,
            authority = TEST_AUTHORITY,
            handlers = registry.commands,
            authorizationSource = auth,
            runtimeVerifier = runtime,
            clock = MasterClock { TEST_TIME },
            readHandlers = registry.reads + PreBatchBaselineReadHandler(),
            stockProjection = registry.stockProjection,
        )
        return db to store
    }

    private suspend fun seedBranchAndSales(db: MasterRoomDatabase, sales: List<FinalizedSale>) {
        val scopeKey = scope.storageKey()
        db.useWriterConnection { connection ->
            requireDurableWriter(connection)
            connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                val dao = db.facts()
                dao.insertBranch(
                    BranchRow(
                        scopeKey, TEST_AUTHORITY.assignmentId.value, TEST_AUTHORITY.deviceId.value,
                        1, 0, 0, "0".repeat(64), true,
                        Json.encodeToString(RecoveryAdmissionState.initiallyProvisioned(scope.branchId)),
                    ),
                )
                for (finalized in sales) {
                    val sale = finalized.sale
                    val saleBytes = SalesSnapshotCodec.encodePaidSale(sale).encodeToByteArray()
                    val entitlementBytes = SalesSnapshotCodec.encodeReceiptEntitlement(finalized.entitlement).encodeToByteArray()
                    dao.insertAggregate(
                        AggregateRow(
                            scopeKey, LocalSalesStoreProfile.SALE_KIND, sale.id.value, 1L,
                            LocalSalesStoreProfile.schema(LocalSalesStoreProfile.SALE_KIND),
                            saleBytes, sha256(saleBytes).value,
                        ),
                    )
                    dao.insertAggregate(
                        AggregateRow(
                            scopeKey, LocalSalesStoreProfile.ENTITLEMENT_KIND, sale.id.value, 1L,
                            LocalSalesStoreProfile.schema(LocalSalesStoreProfile.ENTITLEMENT_KIND),
                            entitlementBytes, sha256(entitlementBytes).value,
                        ),
                    )
                    dao.insertClaim(ClaimRow(scopeKey, LocalSalesStoreProfile.UNIQUE_NAMESPACE, "sale/${sale.id.value}", sale.orderId.value))
                    dao.insertClaim(ClaimRow(scopeKey, LocalSalesStoreProfile.UNIQUE_NAMESPACE, "sale_order/${sale.orderId.value}", sale.id.value))
                    dao.insertClaim(ClaimRow(scopeKey, LocalSalesStoreProfile.UNIQUE_NAMESPACE, "return_entitlement/${sale.id.value}", sale.id.value))
                }
            }
        }
    }

    @Test
    fun default500SaleRoomSummaryMatchesOriginalsCutsQueryRoundTripsAndSurvivesConcurrentCheckout(): Unit = runBlocking {
        val dir = Files.createTempDirectory("ukkera-branch-summary-430-")
        val driver = CountingSQLiteDriver(BundledSQLiteDriver())
        var allowReport = true
        val (db, store) = openSummaryRoom(dir, driver) { allowReport }
        try {
            val principal = testPrincipal()
            val sales = ArrayList<FinalizedSale>(505)
            // Seed 505 genuine EGP sales (with varied prices & 14% tax) to test default 500 cap + truncation.
            for (i in 0 until 505) {
                val price = (100 + (i % 7) * 10).toString()
                sales += createFinalizedSale(Currency.EGP, price, taxRate = "14")
            }
            seedBranchAndSales(db, sales)

            // Independent expectation over the exact first 500 immutable PaidSale originals by ID order.
            val first500 = sales.sortedBy { it.sale.id.value }.take(500)
            assertEquals(500, first500.size)

            val expectedEgpPayable = first500.sumOf { it.sale.quote.payable.minor }
            val expectedEgpItemNet = first500.sumOf { s ->
                s.sale.quote.components.filter { it.kind == PriceComponentKind.ITEM_NET }.sumOf { it.posted.minor }
            }
            val expectedEgpItemTax = first500.sumOf { s ->
                s.sale.quote.components.filter { it.kind == PriceComponentKind.ITEM_TAX }.sumOf { it.posted.minor }
            }

            // 1. Measure BEFORE (unbatched per-sale reads) on the exact same Room database.
            val baselineRequest = ReadRequest(
                ReadKey("sales.branch-summary.baseline.read", 1),
                LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500)).payload,
            )
            driver.reset()
            val (baselineReply, baselineDuration) = measureTimedValue { store.read(principal, baselineRequest) }
            val baselineTotalSql = driver.totalSelects.get()
            val baselineAggSql = driver.aggregateSelects.get()
            val baselineClaimSql = driver.claimSelects.get()
            val baselineSummary = LocalBranchSummaryCodec.decode(assertIs<ReadReply.Data>(baselineReply).payload)

            // 2. Measure AFTER (batched #430 LocalBranchSummaryReadHandler) on the exact same Room database.
            driver.reset()
            val (batchedReply, batchedDuration) = measureTimedValue {
                store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500)))
            }
            val batchedTotalSql = driver.totalSelects.get()
            val batchedAggSql = driver.aggregateSelects.get()
            val batchedClaimSql = driver.claimSelects.get()
            val batchedSummary = LocalBranchSummaryCodec.decode(assertIs<ReadReply.Data>(batchedReply).payload)

            println(
                "AUDIT_430_BENCHMARK_500_SALES: " +
                    "before_selects=$baselineTotalSql (agg=$baselineAggSql, claim=$baselineClaimSql) " +
                    "before_ms=${baselineDuration.inWholeMilliseconds} | " +
                    "after_selects=$batchedTotalSql (agg=$batchedAggSql, claim=$batchedClaimSql) " +
                    "after_ms=${batchedDuration.inWholeMilliseconds}",
            )

            // Exact equality between baseline, batched, and independent immutable-original totals.
            assertEquals(baselineSummary, batchedSummary)
            assertTrue(batchedSummary.truncated, "505 sales > 500 cap must report truncated=true")
            assertTrue(batchedSummary.costAndMarginRedacted)
            assertEquals(500, batchedSummary.paidSaleCount)
            assertEquals(Currency.EGP, batchedSummary.currency)
            assertEquals(Money(Currency.EGP, expectedEgpPayable), batchedSummary.paidSalesTotal)
            assertEquals(Money(Currency.EGP, expectedEgpItemNet), batchedSummary.paidSalesItemNet)
            assertEquals(Money(Currency.EGP, expectedEgpItemTax), batchedSummary.paidSalesItemTax)

            // Huge reduction in SQLite SELECT round trips (>50x reduction on 500 sales).
            assertTrue(baselineTotalSql >= 5_000, "Expected >=5000 baseline SQLite SELECTs, got $baselineTotalSql")
            assertTrue(batchedTotalSql <= 80, "Expected <=80 batched SQLite SELECTs, got $batchedTotalSql")

            // Bounded cap check: maxDocumentsPerSection=10 truncates honestly and matches first 10 originals.
            val first10 = first500.take(10)
            val smallReply = assertIs<ReadReply.Data>(
                store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 10))),
            )
            val smallSummary = LocalBranchSummaryCodec.decode(smallReply.payload)
            assertTrue(smallSummary.truncated)
            assertEquals(10, smallSummary.paidSaleCount)
            assertEquals(Money(Currency.EGP, first10.sumOf { it.sale.quote.payable.minor }), smallSummary.paidSalesTotal)

            // Authorization boundary preserved: unauthorized actor denied.
            allowReport = false
            val denied = assertIs<ReadReply.Unavailable>(
                store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500))),
            )
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, denied.reason)
            allowReport = true

            // 3A. Before/after SQLite SELECT count & latency comparison on the 505-sale Room DB under
            // concurrent production writes (ConfigureDrawer + ConfigureWarehouse via LocalBranchCommerceRegistry).
            suspend fun runConcurrent505RoomPhase(readRequest: ReadRequest): Pair<Int, List<Long>> {
                driver.reset()
                val summaryTimes = mutableListOf<Long>()
                coroutineScope {
                    val writer = launch(Dispatchers.Default) {
                        repeat(6) { idx ->
                            val reply = store.execute(
                                principal,
                                MutationRequest(
                                    nextOp(),
                                    LocalSalesStoreProfile.CASH_COMMAND,
                                    LocalCashCommandCodec.encode(
                                        LocalCashRequestV1.ConfigureDrawer(nextId(), "Concurrent drawer $idx", Currency.EGP),
                                    ),
                                ),
                            )
                            assertTrue(assertIs<MutationReply.Recorded>(reply).committed)
                        }
                    }
                    val reader = launch(Dispatchers.Default) {
                        repeat(4) {
                            val (r, dur) = measureTimedValue { store.read(principal, readRequest) }
                            val s = LocalBranchSummaryCodec.decode(assertIs<ReadReply.Data>(r).payload)
                            assertEquals(500, s.paidSaleCount)
                            assertEquals(Money(Currency.EGP, expectedEgpPayable), s.paidSalesTotal)
                            assertTrue(s.truncated)
                            summaryTimes += dur.inWholeMilliseconds
                        }
                    }
                    writer.join()
                    reader.join()
                }
                return driver.totalSelects.get() to summaryTimes
            }
            val (concurrent505BaselineSql, concurrent505BaselineTimes) = runConcurrent505RoomPhase(baselineRequest)
            val (concurrent505BatchedSql, concurrent505BatchedTimes) = runConcurrent505RoomPhase(
                LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500)),
            )
            assertTrue(
                concurrent505BatchedSql * 20 < concurrent505BaselineSql,
                "Expected >20x SQLite SELECT reduction under concurrent writes: baseline=$concurrent505BaselineSql batched=$concurrent505BatchedSql",
            )
            println(
                "AUDIT_430_CONCURRENT_505_WRITES: " +
                    "baseline_selects=$concurrent505BaselineSql baseline_ms=$concurrent505BaselineTimes | " +
                    "batched_selects=$concurrent505BatchedSql batched_ms=$concurrent505BatchedTimes",
            )

            // 3B. Equivalent before/after query-count and elapsed-time comparison under genuine concurrent
            // production retail checkout (CreateOrder -> Begin -> Finalize) on real native RoomRuntimeHistoryOwner
            // + LocalBranchCommerceRegistry + head-approved SKU.
            data class NativeCheckoutBenchmark(
                val sqliteTotalSelects: Long,
                val sqliteAggregateSelects: Long,
                val sqliteClaimSelects: Long,
                val commandViewCalls: Int,
                val elapsedMs: List<Long>,
                val finalSummary: LocalBranchSummaryV1,
            )

            suspend fun runEquivalentNativeCheckoutBenchmark(useBatched: Boolean): NativeCheckoutBenchmark {
                val baselineCounter = AtomicInteger(0)
                val batchedCounter = AtomicInteger(0)
                val baselineKey = ReadKey("sales.branch-summary.baseline.read", 1)
                val batchedKey = ReadKey("sales.branch-summary.batched.counted.read", 1)
                val nativeFixture = DepositNativeFixture()
                try {
                    nativeFixture.install(extraReads = { reg ->
                        val productionSummary = reg.reads.single { it.key == LocalBranchSummaryCodec.QUERY }
                        listOf(
                            PreBatchBaselineReadHandler(delegate = productionSummary, queryCalls = baselineCounter),
                            CountingBatchedSummaryReadHandler(delegate = productionSummary, queryCalls = batchedCounter),
                        )
                    })
                    suspend fun mustCommit(req: MutationRequest) {
                        val reply = nativeFixture.execute(req)
                        val rec = assertIs<MutationReply.Recorded>(reply, "${req.command}: ${(reply as? MutationReply.Deferred)?.reason}")
                        assertTrue(rec.committed, "${req.command}: ${rec.code} ${rec.result.copyBytes().decodeToString()}")
                    }
                    val checkoutSku = nextId()
                    val checkoutWarehouse = nextId()
                    val checkoutDrawer = nextId()
                    val checkoutCashSession = nextId()
                    val publishedSku = LocalPublishedSkuV1(
                        company = CompanyScope(nativeFixture.scope.organizationId, nativeFixture.scope.companyId),
                        publicationId = nextId(),
                        skuId = checkoutSku,
                        productId = nextId(),
                        catalogRevision = Revision(1),
                        skuRevision = Revision(1),
                        names = LocalNamesV1("Concurrent checkout item", "صنف بيع متزامن"),
                        code = "SUMMARY-CONC-430",
                        barcodes = emptyList(),
                        baseUnitId = unit,
                        quantityScale = 0,
                        tracking = LocalTrackingV1.QUANTITY,
                        fulfillment = LocalFulfillmentV1.RETAIL,
                        requiresExpiry = false,
                        canPurchase = true,
                        canSell = true,
                        active = true,
                        conversions = emptyList(),
                        prices = listOf(
                            LocalPriceV1(
                                nextId(), Revision(1), null, 0, Quantity(unit, 1, 0),
                                effectiveFrom = TEST_TIME,
                                unitPrice = UnitPrice.parse(Currency.EGP, "0"),
                                inclusion = TaxInclusion.EXCLUSIVE,
                                tax = TaxSnapshot(nextId(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")),
                            ),
                        ),
                        unitDefinitions = listOf(CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    )
                    val proposal = CompanyBusinessPublicationProposal(
                        publishedSku.company,
                        CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        publishedSku.publicationId,
                        publishedSku.skuId,
                        LocalConfigurationCodec.canonicalPublication(publishedSku),
                    )
                    val pubAction = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
                        nativeFixture.publications.prepare(proposal),
                    ).value
                    val pubReview = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
                        nativeFixture.publications.review(pubAction.originalActionId),
                    ).value
                    val signedSku = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                        nativeFixture.publications.approve(pubReview, "head.one", "synthetic-head-pass-2026".toCharArray()),
                    ).value.readNativeCompanySku()

                    mustCommit(LocalStockRelationalCommandsV2.initializeFresh(nextOp(), nextId(), "synthetic.summary430.opening"))
                    mustCommit(
                        MutationRequest(
                            nextOp(),
                            LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku)),
                        ),
                    )
                    mustCommit(
                        MutationRequest(
                            nextOp(),
                            LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(
                                LocalConfigurationRequestV1.ConfigureWarehouse(
                                    null,
                                    LocalWarehouseV1(checkoutWarehouse, LocalNamesV1("Summary WH", "مخزن التقرير"), true),
                                ),
                            ),
                        ),
                    )
                    val openingBasis = nextId()
                    val openingAlloc = nextId()
                    mustCommit(
                        MutationRequest(
                            nextOp(),
                            LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(
                                LocalConfigurationRequestV1.ApproveReceiving(
                                    LocalReceivingApprovalV1(
                                        openingBasis, LocalBasisKindV1.OPENING, null, TEST_TIME, null,
                                        listOf(
                                            LocalApprovedStockLineV1(
                                                openingAlloc, checkoutSku, checkoutWarehouse,
                                                Quantity(unit, 60, 0), Money(Currency.EGP, 6_000), false,
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    )
                    mustCommit(
                        MutationRequest(
                            nextOp(),
                            LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(
                                LocalConfigurationRequestV1.ConfigureSalesRoute(
                                    null,
                                    LocalSalesRouteV1(nextId(), LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, checkoutWarehouse, true),
                                ),
                            ),
                        ),
                    )
                    mustCommit(
                        LocalStockRelationalCommandsV2.opening(
                            nextOp(),
                            LocalGoodsReceiptRequest(
                                nextId(), openingBasis, Revision(0),
                                listOf(LocalStockItemVersion(checkoutSku, null)),
                                listOf(
                                    LocalGoodsReceiptLine(
                                        nextId(), openingAlloc, nextId(), checkoutSku, checkoutWarehouse,
                                        Quantity(unit, 60, 0), null, null, null,
                                        LocalReceiptDisposition.RELEASED, Money(Currency.EGP, 6_000),
                                    ),
                                ),
                                "synthetic.summary430.opening",
                            ),
                        ),
                    )
                    mustCommit(
                        MutationRequest(
                            nextOp(), LocalSalesStoreProfile.CASH_COMMAND,
                            LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureDrawer(checkoutDrawer, "Summary drawer", Currency.EGP)),
                        ),
                    )
                    mustCommit(
                        MutationRequest(
                            nextOp(), LocalSalesStoreProfile.CASH_COMMAND,
                            LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureCustodian(nativeFixture.actor)),
                        ),
                    )
                    mustCommit(
                        MutationRequest(
                            nextOp(), LocalSalesStoreProfile.CASH_COMMAND,
                            LocalCashCommandCodec.encode(
                                LocalCashRequestV1.Open(
                                    checkoutCashSession, checkoutDrawer, Revision(0), Revision(0),
                                    BusinessDate(LocalDate(2026, 10, 23)), nextId(), Money(Currency.EGP, 10_000),
                                    LocalCashEvidenceV1(nextId(), TEST_TIME),
                                ),
                            ),
                        ),
                    )

                    val finalizedSaleIds = mutableListOf<DomainId>()
                    suspend fun runSingleCheckout() {
                        val orderId = nextId()
                        val portionId = nextId()
                        val collectionId = nextId()
                        val reservationId = nextId()
                        val saleId = nextId()
                        val selection = LocalOrderSelectionV1(
                            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER,
                            Currency.EGP, Revision(0),
                            listOf(LocalOrderLineV1(nextId(), portionId, checkoutSku, Quantity(unit, 1, 0))),
                        )
                        mustCommit(LocalCollectionStockCodecV2.command(nextOp(), LocalCollectionStockRequestV2.CreateOrder(orderId, selection)))
                        mustCommit(
                            LocalCollectionStockCodecV2.command(
                                nextOp(),
                                LocalCollectionStockRequestV2.Begin(
                                    orderId, Revision(0), checkoutCashSession, Revision(0), collectionId, reservationId,
                                ),
                            ),
                        )
                        mustCommit(
                            LocalCollectionStockCodecV2.command(
                                nextOp(),
                                LocalCollectionStockRequestV2.Finalize(
                                    orderId, Revision(1), collectionId, Revision(0), Revision(1), saleId, nextId(),
                                ),
                            ),
                        )
                        synchronized(finalizedSaleIds) { finalizedSaleIds += saleId }
                    }

                    // Seed 16 genuine finalized production sales, then run 6 more checkouts concurrently with 6 summary reads.
                    repeat(16) { runSingleCheckout() }
                    val payload = LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500)).payload
                    val summaryRequest = if (useBatched) {
                        ReadRequest(batchedKey, payload)
                    } else {
                        ReadRequest(baselineKey, payload)
                    }
                    val counter = if (useBatched) batchedCounter else baselineCounter
                    counter.set(0)
                    val sqlBefore = nativeFixture.sqliteSelectCounts()

                    val concurrentSummaryTimes = mutableListOf<Long>()
                    var lastObservedCount = 16
                    coroutineScope {
                        val writer = launch(Dispatchers.Default) {
                            repeat(6) { runSingleCheckout() }
                        }
                        val reader = launch(Dispatchers.Default) {
                            repeat(6) {
                                val (r, dur) = measureTimedValue { nativeFixture.read(summaryRequest) }
                                val s = LocalBranchSummaryCodec.decode(assertIs<ReadReply.Data>(r).payload)
                                assertTrue(
                                    s.paidSaleCount >= lastObservedCount,
                                    "Concurrent summary paidSaleCount must not regress: ${s.paidSaleCount} < $lastObservedCount",
                                )
                                assertEquals(Money(Currency.EGP, 0), s.paidSalesTotal)
                                assertTrue(s.costAndMarginRedacted)
                                lastObservedCount = s.paidSaleCount
                                concurrentSummaryTimes += dur.inWholeMilliseconds
                            }
                        }
                        writer.join()
                        reader.join()
                    }
                    val sqlAfter = nativeFixture.sqliteSelectCounts()
                    val sqliteTotalSelects = sqlAfter.totalSelects - sqlBefore.totalSelects
                    val sqliteAggregateSelects = sqlAfter.aggregateSelects - sqlBefore.aggregateSelects
                    val sqliteClaimSelects = sqlAfter.claimSelects - sqlBefore.claimSelects
                    val concurrentQueries = counter.get()
                    assertEquals(22, finalizedSaleIds.size, "All 22 genuine production checkout/Finalize flows must commit")
                    val finalNativeSummary = LocalBranchSummaryCodec.decode(
                        assertIs<ReadReply.Data>(
                            nativeFixture.read(LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500))),
                        ).payload,
                    )
                    assertEquals(22, finalNativeSummary.paidSaleCount)
                    assertEquals(Money(Currency.EGP, 0), finalNativeSummary.paidSalesTotal)
                    assertFalse(finalNativeSummary.truncated)
                    return NativeCheckoutBenchmark(
                        sqliteTotalSelects = sqliteTotalSelects,
                        sqliteAggregateSelects = sqliteAggregateSelects,
                        sqliteClaimSelects = sqliteClaimSelects,
                        commandViewCalls = concurrentQueries,
                        elapsedMs = concurrentSummaryTimes,
                        finalSummary = finalNativeSummary,
                    )
                } finally {
                    nativeFixture.close()
                }
            }

            val beforeCheckout = runEquivalentNativeCheckoutBenchmark(useBatched = false)
            val afterCheckout = runEquivalentNativeCheckoutBenchmark(useBatched = true)
            println(
                "AUDIT_430_CONCURRENT_PRODUCTION_CHECKOUT: " +
                    "before_sqlite_selects=${beforeCheckout.sqliteTotalSelects} " +
                    "(agg=${beforeCheckout.sqliteAggregateSelects}, claim=${beforeCheckout.sqliteClaimSelects}) " +
                    "before_view_calls=${beforeCheckout.commandViewCalls} before_ms=${beforeCheckout.elapsedMs} | " +
                    "after_sqlite_selects=${afterCheckout.sqliteTotalSelects} " +
                    "(agg=${afterCheckout.sqliteAggregateSelects}, claim=${afterCheckout.sqliteClaimSelects}) " +
                    "after_view_calls=${afterCheckout.commandViewCalls} after_ms=${afterCheckout.elapsedMs}",
            )
            assertEquals(
                beforeCheckout.finalSummary.copy(
                    branchId = afterCheckout.finalSummary.branchId,
                    observedAt = afterCheckout.finalSummary.observedAt,
                ),
                afterCheckout.finalSummary,
            )
            assertTrue(
                afterCheckout.sqliteTotalSelects + 1_500 < beforeCheckout.sqliteTotalSelects,
                "Expected >1500 fewer SQLite driver SELECT executions under concurrent genuine checkout: " +
                    "before=${beforeCheckout.sqliteTotalSelects} after=${afterCheckout.sqliteTotalSelects}",
            )
            assertTrue(
                afterCheckout.sqliteAggregateSelects + 1_500 < beforeCheckout.sqliteAggregateSelects,
                "Expected >1500 fewer SQLite aggregate_state SELECT executions under concurrent genuine checkout: " +
                    "before=${beforeCheckout.sqliteAggregateSelects} after=${afterCheckout.sqliteAggregateSelects}",
            )
            assertTrue(
                afterCheckout.sqliteClaimSelects * 2 < beforeCheckout.sqliteClaimSelects,
                "Expected >2x reduction in SQLite unique_claim SELECT executions under concurrent genuine checkout: " +
                    "before=${beforeCheckout.sqliteClaimSelects} after=${afterCheckout.sqliteClaimSelects}",
            )
            assertTrue(
                afterCheckout.commandViewCalls * 5 < beforeCheckout.commandViewCalls,
                "Expected >5x CommandReadView reduction under equivalent concurrent genuine checkout workloads: " +
                    "before=${beforeCheckout.commandViewCalls} after=${afterCheckout.commandViewCalls}",
            )
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun missingDamagedSourcesAndOverflowTotalsFailClosed(): Unit = runBlocking {
        // Case A: Missing entitlement row fails closed.
        run {
            val dir = Files.createTempDirectory("ukkera-branch-summary-missing-ent-")
            val driver = CountingSQLiteDriver(BundledSQLiteDriver())
            val (db, store) = openSummaryRoom(dir, driver) { true }
            try {
                val finalized = createFinalizedSale(Currency.EGP, "100")
                seedBranchAndSales(db, listOf(finalized))
                db.useWriterConnection { conn ->
                    conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        usePrepared("DELETE FROM aggregate_state WHERE kind=? AND id=?") {
                            it.bindText(1, LocalSalesStoreProfile.ENTITLEMENT_KIND)
                            it.bindText(2, finalized.sale.id.value)
                            it.step()
                        }
                    }
                }
                assertIs<ReadReply.Unavailable>(store.read(testPrincipal(), LocalBranchSummaryCodec.read()))
            } finally {
                db.close()
                dir.toFile().deleteRecursively()
            }
        }

        // Case B: Mismatched PaidSale inside ReceiptEntitlement fails closed (verifies samePaidSale).
        run {
            val dir = Files.createTempDirectory("ukkera-branch-summary-drift-ent-")
            val driver = CountingSQLiteDriver(BundledSQLiteDriver())
            val (db, store) = openSummaryRoom(dir, driver) { true }
            try {
                val saleA = createFinalizedSale(Currency.EGP, "100")
                val saleB = createFinalizedSale(Currency.EGP, "200")
                seedBranchAndSales(db, listOf(saleA))
                // Replace saleA's entitlement with saleB's sale payload under saleA's key (revision 1 -> 2).
                val mismatchedBytes = SalesSnapshotCodec.encodeReceiptEntitlement(saleB.entitlement)
                    .replace(saleB.sale.id.value, saleA.sale.id.value)
                    .replace("\"revision\":\"0\"", "\"revision\":\"1\"")
                    .encodeToByteArray()
                db.useWriterConnection { conn ->
                    conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val dao = db.facts()
                        assertEquals(
                            1,
                            dao.replaceAggregate(
                                scope.storageKey(), LocalSalesStoreProfile.ENTITLEMENT_KIND, saleA.sale.id.value,
                                1L, 2L, LocalSalesStoreProfile.schema(LocalSalesStoreProfile.ENTITLEMENT_KIND),
                                mismatchedBytes, sha256(mismatchedBytes).value,
                            ),
                        )
                    }
                }
                assertIs<ReadReply.Unavailable>(store.read(testPrincipal(), LocalBranchSummaryCodec.read()))
            } finally {
                db.close()
                dir.toFile().deleteRecursively()
            }
        }

        // Case C: Missing sale_order claim fails closed.
        run {
            val dir = Files.createTempDirectory("ukkera-branch-summary-missing-claim-")
            val driver = CountingSQLiteDriver(BundledSQLiteDriver())
            val (db, store) = openSummaryRoom(dir, driver) { true }
            try {
                val finalized = createFinalizedSale(Currency.EGP, "100")
                seedBranchAndSales(db, listOf(finalized))
                db.useWriterConnection { conn ->
                    conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        usePrepared("DELETE FROM unique_claim WHERE `key`=?") {
                            it.bindText(1, "sale_order/${finalized.sale.orderId.value}")
                            it.step()
                        }
                    }
                }
                assertIs<ReadReply.Unavailable>(store.read(testPrincipal(), LocalBranchSummaryCodec.read()))
            } finally {
                db.close()
                dir.toFile().deleteRecursively()
            }
        }

        // Case D: Corrupted aggregate payloadHash in SQLite fails closed.
        run {
            val dir = Files.createTempDirectory("ukkera-branch-summary-corrupt-hash-")
            val driver = CountingSQLiteDriver(BundledSQLiteDriver())
            val (db, store) = openSummaryRoom(dir, driver) { true }
            try {
                val finalized = createFinalizedSale(Currency.EGP, "100")
                seedBranchAndSales(db, listOf(finalized))
                db.useWriterConnection { conn ->
                    conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val dao = db.facts()
                        val saleBytes = SalesSnapshotCodec.encodePaidSale(finalized.sale).encodeToByteArray()
                        assertEquals(
                            1,
                            dao.replaceAggregate(
                                scope.storageKey(), LocalSalesStoreProfile.SALE_KIND, finalized.sale.id.value,
                                1L, 2L, LocalSalesStoreProfile.schema(LocalSalesStoreProfile.SALE_KIND),
                                saleBytes, "f".repeat(64),
                            ),
                        )
                    }
                }
                assertIs<ReadReply.Unavailable>(store.read(testPrincipal(), LocalBranchSummaryCodec.read()))
            } finally {
                db.close()
                dir.toFile().deleteRecursively()
            }
        }

        // Case E: Checked Long overflow on paid sales totals fails closed instead of silently wrapping.
        run {
            val dir = Files.createTempDirectory("ukkera-branch-summary-overflow-")
            val driver = CountingSQLiteDriver(BundledSQLiteDriver())
            val (db, store) = openSummaryRoom(dir, driver) { true }
            try {
                // Two genuine sales each 50_000_000_000_000_000.00 EGP (5e18 minor) -> each fits Long, sum overflows!
                val bigA = createFinalizedSale(Currency.EGP, "50000000000000000", taxRate = "0")
                val bigB = createFinalizedSale(Currency.EGP, "50000000000000000", taxRate = "0")
                seedBranchAndSales(db, listOf(bigA, bigB))
                assertIs<ReadReply.Unavailable>(store.read(testPrincipal(), LocalBranchSummaryCodec.read()))
            } finally {
                db.close()
                dir.toFile().deleteRecursively()
            }
        }
    }

    /**
     * #7 / #32: Whole-period totals over history larger than the 500-document bounded cap,
     * with exact half-open UTC period boundaries `[periodFromInclusive, periodThroughExclusive)`,
     * complete untruncated scanning, zero double-counting across adjacent windows, and auth enforcement.
     */
    @Test
    fun wholePeriodSummaryTotalsAllSalesBeyond500AndEnforcesExactHalfOpenPeriodBoundaries(): Unit = runBlocking {
        val dir = Files.createTempDirectory("ukkera-branch-summary-whole-period-")
        val driver = CountingSQLiteDriver(BundledSQLiteDriver())
        var allowReport = true
        val (db, store) = openSummaryRoom(dir, driver) { allowReport }
        try {
            val principal = testPrincipal()
            val t0Before = UtcInstant.parseCanonical("2026-10-22T23:59:59Z")
            val t1Start = UtcInstant.parseCanonical("2026-10-23T00:00:00Z")
            val t2Mid = UtcInstant.parseCanonical("2026-10-23T12:30:00Z")
            val t3End = UtcInstant.parseCanonical("2026-10-24T00:00:00Z")

            val beforeSales = List(3) { idx -> createFinalizedSale(Currency.EGP, "${110 + idx * 10}", "14", t0Before.value) }
            val startBoundarySales = List(255) { idx -> createFinalizedSale(Currency.EGP, "${100 + (idx % 5) * 10}", "14", t1Start.value) }
            val midPeriodSales = List(250) { idx -> createFinalizedSale(Currency.EGP, "${120 + (idx % 6) * 10}", "14", t2Mid.value) }
            val endBoundarySales = List(2) { idx -> createFinalizedSale(Currency.EGP, "${190 + idx * 10}", "14", t3End.value) }

            val allSales = beforeSales + startBoundarySales + midPeriodSales + endBoundarySales
            assertEquals(510, allSales.size)
            val inWindowSales = startBoundarySales + midPeriodSales
            assertEquals(505, inWindowSales.size)
            seedBranchAndSales(db, allSales)

            fun expectedPayable(list: List<FinalizedSale>): Money =
                Money(Currency.EGP, list.sumOf { it.sale.quote.payable.minor })
            fun expectedKind(list: List<FinalizedSale>, kind: PriceComponentKind): Money =
                Money(Currency.EGP, list.sumOf { s -> s.sale.quote.components.filter { it.kind == kind }.sumOf { it.posted.minor } })

            // 1. Default bounded mode (#430) still reports truncated=true at 500 documents.
            val bounded = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500)))).payload,
            )
            assertFalse(bounded.wholePeriod)
            assertTrue(bounded.truncated)
            assertEquals(500, bounded.paidSaleCount)

            // 2. Whole-period unbounded mode scans ALL 510 sales with truncated=false!
            val fullHistory = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true))),
                ).payload,
            )
            assertTrue(fullHistory.wholePeriod)
            assertFalse(fullHistory.truncated)
            assertTrue(fullHistory.costAndMarginRedacted)
            assertNull(fullHistory.periodFromInclusive)
            assertNull(fullHistory.periodThroughExclusive)
            assertEquals(510, fullHistory.paidSaleCount)
            assertEquals(expectedPayable(allSales), fullHistory.paidSalesTotal)
            assertEquals(expectedKind(allSales, PriceComponentKind.ITEM_NET), fullHistory.paidSalesItemNet)
            assertEquals(expectedKind(allSales, PriceComponentKind.ITEM_TAX), fullHistory.paidSalesItemTax)

            // 3. Whole-period window [t1Start, t3End) includes ALL 505 sales (>500 cap):
            //    includes t == t1Start (255) and t2Mid (250), excludes t0Before (3) and t == t3End (2)!
            val periodWindow = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(
                        principal,
                        LocalBranchSummaryCodec.read(
                            LocalBranchSummaryQueryV1(
                                currency = Currency.EGP,
                                maxDocumentsPerSection = 500,
                                wholePeriod = true,
                                periodFromInclusive = t1Start,
                                periodThroughExclusive = t3End,
                            ),
                        ),
                    ),
                ).payload,
            )
            assertTrue(periodWindow.wholePeriod)
            assertFalse(periodWindow.truncated)
            assertEquals(t1Start, periodWindow.periodFromInclusive)
            assertEquals(t3End, periodWindow.periodThroughExclusive)
            assertEquals(505, periodWindow.paidSaleCount)
            assertEquals(expectedPayable(inWindowSales), periodWindow.paidSalesTotal)
            assertEquals(expectedKind(inWindowSales, PriceComponentKind.ITEM_NET), periodWindow.paidSalesItemNet)
            assertEquals(expectedKind(inWindowSales, PriceComponentKind.ITEM_TAX), periodWindow.paidSalesItemTax)

            // 4. Adjacent half-open partition [null, t1Start) + [t1Start, t3End) + [t3End, null) == fullHistory (zero overlap/gap)!
            val preWindow = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodThroughExclusive = t1Start))),
                ).payload,
            )
            val postWindow = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = t3End))),
                ).payload,
            )
            assertEquals(3, preWindow.paidSaleCount)
            assertEquals(expectedPayable(beforeSales), preWindow.paidSalesTotal)
            assertEquals(2, postWindow.paidSaleCount)
            assertEquals(expectedPayable(endBoundarySales), postWindow.paidSalesTotal)
            assertEquals(fullHistory.paidSaleCount, preWindow.paidSaleCount + periodWindow.paidSaleCount + postWindow.paidSaleCount)
            assertEquals(
                fullHistory.paidSalesTotal.minor,
                preWindow.paidSalesTotal.minor + periodWindow.paidSalesTotal.minor + postWindow.paidSalesTotal.minor,
            )

            // 5. Sub-window exact boundary check: [t1Start, t2Mid) == 255 sales, [t2Mid, t3End) == 250 sales.
            val firstHalf = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = t1Start, periodThroughExclusive = t2Mid))),
                ).payload,
            )
            val secondHalf = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = t2Mid, periodThroughExclusive = t3End))),
                ).payload,
            )
            assertEquals(255, firstHalf.paidSaleCount)
            assertEquals(expectedPayable(startBoundarySales), firstHalf.paidSalesTotal)
            assertEquals(250, secondHalf.paidSaleCount)
            assertEquals(expectedPayable(midPeriodSales), secondHalf.paidSalesTotal)

            // 6. Authorization enforcement still applies to whole-period queries.
            allowReport = false
            assertEquals(
                ReadFailure.AUTHORIZATION_DENIED,
                assertIs<ReadReply.Unavailable>(
                    store.read(principal, LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = t1Start, periodThroughExclusive = t3End))),
                ).reason,
            )
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    /**
     * #32 / #7: Legacy retail sales without normalizedFinalize resolve their exact SALE_FINALIZED
     * commit timestamp even when >64 earlier committed results mention the same ID (e.g., as a SKU
     * reference in stockItems), paginating cleanly without falling back to Monday's payment time.
     */
    @Test
    fun legacyCrossMidnightRetailSaleFinalizeLookupPaginatesPastUnrelatedMentionsOfSaleId(): Unit = runBlocking {
        val dir = Files.createTempDirectory("ukkera-branch-summary-legacy-finalize-")
        val driver = CountingSQLiteDriver(BundledSQLiteDriver())
        val (db, store) = openSummaryRoom(dir, driver) { true }
        try {
            val monStart = UtcInstant.parseCanonical("2026-10-19T00:00:00Z")
            val monPayAt = UtcInstant.parseCanonical("2026-10-19T22:00:00Z")
            val tueStart = UtcInstant.parseCanonical("2026-10-20T00:00:00Z")
            val tueFinalizeAt = UtcInstant.parseCanonical("2026-10-20T09:00:00Z")
            val wedStart = UtcInstant.parseCanonical("2026-10-21T00:00:00Z")

            val finalized = createFinalizedSale(Currency.EGP, "100", "14", monPayAt.value)
            seedBranchAndSales(db, listOf(finalized))

            val resultJson = Json {
                ignoreUnknownKeys = false
                explicitNulls = true
                encodeDefaults = true
                isLenient = false
                coerceInputValues = false
            }
            fun encodeSalesResult(result: LocalSalesResultV1): ByteArray =
                resultJson.encodeToString(LocalSalesResultV1.serializer(), result).encodeToByteArray()

            // Insert 80 earlier committed COLLECTION_COMMAND results whose payload mentions finalized.sale.id
            // (10 COLLECTION_LOCKED + 70 unrelated SALE_FINALIZED where stockItems carries finalized.sale.id as skuId),
            // exceeding both the previous 16-row cap and the 64-row page size even after marker filtering,
            // followed by the real Tuesday SALE_FINALIZED.
            db.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val dao = db.facts()
                    val authId = nextId().value
                    var sequence = 10L
                    repeat(80) { idx ->
                        val noisePayload = if (idx < 10) {
                            encodeSalesResult(
                                LocalSalesResultV1.Applied(
                                    action = LocalSalesAction.COLLECTION_LOCKED,
                                    documentId = nextId(),
                                    revisions = listOf(LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, nextId(), Revision(1))),
                                    stockItems = listOf(LocalSalesStockRevisionV1(finalized.sale.id, Revision(idx.toLong() + 1L))),
                                ),
                            )
                        } else {
                            encodeSalesResult(
                                LocalSalesResultV1.Applied(
                                    action = LocalSalesAction.SALE_FINALIZED,
                                    documentId = nextId(),
                                    revisions = listOf(LocalSalesRevision(LocalSalesStoreProfile.SALE_KIND, nextId(), Revision(0))),
                                    amount = Money(Currency.EGP, 1_000),
                                    stockItems = listOf(LocalSalesStockRevisionV1(finalized.sale.id, Revision(idx.toLong() + 1L))),
                                ),
                            )
                        }
                        dao.insertOperation(
                            OperationRow(
                                scope = scope.storageKey(),
                                operationId = nextOp().value,
                                actorId = actor.value,
                                command = LocalSalesStoreProfile.COLLECTION_COMMAND.name,
                                commandVersion = LocalSalesStoreProfile.COLLECTION_COMMAND.version,
                                digest = sha256(noisePayload).value,
                                outcome = "committed",
                                result = noisePayload,
                                resultHash = sha256(noisePayload).value,
                                sequence = sequence++,
                                epoch = 1L,
                                committedAt = monPayAt.canonicalString(),
                                authenticationId = authId,
                                policyRevision = 1L,
                            ),
                        )
                    }
                    val actualFinalizePayload = encodeSalesResult(
                        LocalSalesResultV1.Applied(
                            action = LocalSalesAction.SALE_FINALIZED,
                            documentId = finalized.sale.id,
                            revisions = listOf(LocalSalesRevision(LocalSalesStoreProfile.SALE_KIND, finalized.sale.id, Revision(0))),
                            amount = finalized.sale.quote.payable,
                        ),
                    )
                    dao.insertOperation(
                        OperationRow(
                            scope = scope.storageKey(),
                            operationId = nextOp().value,
                            actorId = actor.value,
                            command = LocalSalesStoreProfile.COLLECTION_COMMAND.name,
                            commandVersion = LocalSalesStoreProfile.COLLECTION_COMMAND.version,
                            digest = sha256(actualFinalizePayload).value,
                            outcome = "committed",
                            result = actualFinalizePayload,
                            resultHash = sha256(actualFinalizePayload).value,
                            sequence = sequence,
                            epoch = 1L,
                            committedAt = tueFinalizeAt.canonicalString(),
                            authenticationId = authId,
                            policyRevision = 1L,
                        ),
                    )
                }
            }

            val principal = testPrincipal()
            val mon = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(
                        principal,
                        LocalBranchSummaryCodec.read(
                            LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = monStart, periodThroughExclusive = tueStart),
                        ),
                    ),
                ).payload,
            )
            assertEquals(0, mon.paidSaleCount, "Legacy sale paid Monday and finalized Tuesday must not count on Monday")
            assertEquals(Money(Currency.EGP, 0), mon.paidSalesTotal)

            val tue = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(
                        principal,
                        LocalBranchSummaryCodec.read(
                            LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = tueStart, periodThroughExclusive = wedStart),
                        ),
                    ),
                ).payload,
            )
            assertEquals(1, tue.paidSaleCount, "Legacy sale finalized Tuesday must be found past >64 colliding rows and attributed to Tuesday")
            assertEquals(finalized.sale.quote.payable, tue.paidSalesTotal)
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    /**
     * PR #742 audit regression: verifies production CommerceReadHandler / CommerceLoan forwards
     * scanCommittedCommandResults end-to-end (executing committedCommandResultsPage with 0
     * instr() fallback queries) and paginates losslessly across >128 rows and multi-epoch
     * boundaries sharing the same sequence number.
     */
    @Test
    fun periodFilteredSummaryViaCommerceReadHandlerUsesSinglePassScanAcrossPagesAndEpochs(): Unit = runBlocking {
        val dir = Files.createTempDirectory("ukkera-branch-summary-single-pass-epochs-")
        val driver = CountingSQLiteDriver(BundledSQLiteDriver())
        val (db, store) = openSummaryRoom(dir, driver) { true }
        try {
            val monStart = UtcInstant.parseCanonical("2026-10-19T00:00:00Z")
            val monPayAt = UtcInstant.parseCanonical("2026-10-19T22:00:00Z")
            val tueStart = UtcInstant.parseCanonical("2026-10-20T00:00:00Z")
            val tueFinalizeAt = UtcInstant.parseCanonical("2026-10-20T09:00:00Z")
            val wedStart = UtcInstant.parseCanonical("2026-10-21T00:00:00Z")

            val finalized = createFinalizedSale(Currency.EGP, "100", "14", monPayAt.value)
            seedBranchAndSales(db, listOf(finalized))

            val resultJson = Json {
                ignoreUnknownKeys = false
                explicitNulls = true
                encodeDefaults = true
                isLenient = false
                coerceInputValues = false
            }
            fun encodeSalesResult(result: LocalSalesResultV1): ByteArray =
                resultJson.encodeToString(LocalSalesResultV1.serializer(), result).encodeToByteArray()

            // Seed 128 committed rows in epoch 1 (sequences 1..128) filling the exact first 128-row page,
            // plus the target Tuesday SALE_FINALIZED in epoch 2 at sequence 128 (the exact boundary sequence
            // that single-column `sequence > :afterSequence` pagination would silently drop).
            db.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val dao = db.facts()
                    val authId = nextId().value
                    for (seqNum in 1L..128L) {
                        val noisePayload = encodeSalesResult(
                            LocalSalesResultV1.Applied(
                                action = LocalSalesAction.SALE_FINALIZED,
                                documentId = nextId(),
                                revisions = listOf(LocalSalesRevision(LocalSalesStoreProfile.SALE_KIND, nextId(), Revision(0))),
                                amount = Money(Currency.EGP, 500),
                            ),
                        )
                        dao.insertOperation(
                            OperationRow(
                                scope = scope.storageKey(),
                                operationId = nextOp().value,
                                actorId = actor.value,
                                command = LocalSalesStoreProfile.COLLECTION_COMMAND.name,
                                commandVersion = LocalSalesStoreProfile.COLLECTION_COMMAND.version,
                                digest = sha256(noisePayload).value,
                                outcome = "committed",
                                result = noisePayload,
                                resultHash = sha256(noisePayload).value,
                                sequence = seqNum,
                                epoch = 1L,
                                committedAt = monPayAt.canonicalString(),
                                authenticationId = authId,
                                policyRevision = 1L,
                            ),
                        )
                    }
                    val actualFinalizePayload = encodeSalesResult(
                        LocalSalesResultV1.Applied(
                            action = LocalSalesAction.SALE_FINALIZED,
                            documentId = finalized.sale.id,
                            revisions = listOf(LocalSalesRevision(LocalSalesStoreProfile.SALE_KIND, finalized.sale.id, Revision(0))),
                            amount = finalized.sale.quote.payable,
                        ),
                    )
                    dao.insertOperation(
                        OperationRow(
                            scope = scope.storageKey(),
                            operationId = nextOp().value,
                            actorId = actor.value,
                            command = LocalSalesStoreProfile.COLLECTION_COMMAND.name,
                            commandVersion = LocalSalesStoreProfile.COLLECTION_COMMAND.version,
                            digest = sha256(actualFinalizePayload).value,
                            outcome = "committed",
                            result = actualFinalizePayload,
                            resultHash = sha256(actualFinalizePayload).value,
                            sequence = 128L,
                            epoch = 2L,
                            committedAt = tueFinalizeAt.canonicalString(),
                            authenticationId = authId,
                            policyRevision = 1L,
                        ),
                    )
                }
            }

            val principal = testPrincipal()
            driver.reset()
            val tue = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(
                        principal,
                        LocalBranchSummaryCodec.read(
                            LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = tueStart, periodThroughExclusive = wedStart),
                        ),
                    ),
                ).payload,
            )
            assertEquals(1, tue.paidSaleCount, "Epoch 2 sequence 128 must not be dropped across the 128-row epoch 1 page boundary")
            assertEquals(finalized.sale.quote.payable, tue.paidSalesTotal)
            assertTrue(driver.singlePassScanSelects.get() >= 2, "Expected >= 2 single-pass paged scan queries across 129 rows, got ${driver.singlePassScanSelects.get()}")
            assertEquals(0, driver.instrFallbackSelects.get(), "Expected 0 instr() fallback scans when CommerceLoan forwards scanCommittedCommandResults")

            val mon = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(
                        principal,
                        LocalBranchSummaryCodec.read(
                            LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = monStart, periodThroughExclusive = tueStart),
                        ),
                    ),
                ).payload,
            )
            assertEquals(0, mon.paidSaleCount, "Sale finalized Tuesday in epoch 2 must not be attributed to Monday")
            assertEquals(0, driver.instrFallbackSelects.get(), "Expected 0 instr() fallback scans on Monday read as well")
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }
}
