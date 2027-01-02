package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException

/** Closed storage names. There is no caller-selected table, column, or SQL expression. */
public object StockRelationalKindsV2 {
    public const val ITEM: String = "local.stock.v2.item"
    public const val POSITION: String = "local.stock.v2.position"
    public const val POOL: String = "local.stock.v2.pool"
    public const val RESERVATION: String = "local.stock.v2.reservation"
    public const val ALLOCATION: String = "local.stock.v2.allocation"
    public const val HOLD: String = "local.stock.v2.hold"
    public const val ISSUE: String = "local.stock.v2.issue"
    public const val ISSUE_SLICE: String = "local.stock.v2.issue-slice"
    public const val VALUE_EVENT: String = "local.stock.v2.value-event"
    public const val VALUE_SLICE: String = "local.stock.v2.value-slice"
    public const val VALUE_TARGET: String = "local.stock.v2.value-target"
    public const val TRANSFER_EDGE: String = "local.stock.v2.transfer-edge"
    public const val POSTING: String = "local.stock.v2.posting"
    public const val ACTIVATION: String = "local.stock.v2.activation"
    public val indexed: Set<String> = buildSet {
        addAll(listOf(POSITION, RESERVATION, ALLOCATION, HOLD, ISSUE_SLICE, VALUE_EVENT, VALUE_SLICE,
            VALUE_TARGET, TRANSFER_EDGE))
    }
    public val all: Set<String> = buildSet {
        addAll(indexed)
        addAll(listOf(ITEM, POOL, ISSUE, POSTING, ACTIVATION))
    }
    public fun schema(kind: String): String {
        stockSqlRequireV2(kind in all)
        return "$kind/v2"
    }
}

/** Equality includes the full aggregate identity, exact generation and literal payload digest. */
public data class StockIndexIdentityV2(
    public val key: AggregateKey,
    public val generation: Revision,
    public val producerOperationId: OperationId,
    public val payloadHash: PayloadDigest,
) {
    init { stockSqlRequireV2(generation.value >= 1 && key.kind in StockRelationalKindsV2.indexed) }
}

public sealed interface StockIndexRecordV2 {
    public val identity: StockIndexIdentityV2

    public data class Position(
        override val identity: StockIndexIdentityV2,
        public val skuId: DomainId,
        public val warehouseId: DomainId,
        /** 1 company, 2 supplier. Never a Kotlin enum ordinal. */
        public val ownership: Int,
        public val ownerId: DomainId?,
        /** 1 released, 2 quarantine, 3 rejected-held. */
        public val custody: Int,
        public val lotId: DomainId?,
        public val serialId: DomainId?,
        public val expiryMillis: Long?,
    ) : StockIndexRecordV2 {
        init {
            stockSqlRequireV2(identity.key.kind == StockRelationalKindsV2.POSITION && ownership in 1..2 &&
                (ownership == 1) == (ownerId == null) && custody in 1..3 &&
                (expiryMillis == null || expiryMillis >= 0))
        }
        public val expiryOrder: Long get() = expiryMillis ?: Long.MAX_VALUE
    }

    public data class Allocation(
        override val identity: StockIndexIdentityV2,
        public val reservationId: DomainId,
        public val allocationId: DomainId?,
        public val lineId: DomainId?,
        public val positionId: DomainId?,
        /** Zero for allocation, 1..5 for the fixed hold variants. */
        public val holdReason: Int,
    ) : StockIndexRecordV2 {
        init {
            stockSqlRequireV2(when (identity.key.kind) {
                StockRelationalKindsV2.ALLOCATION -> allocationId == identity.key.id && lineId != null && positionId != null && holdReason == 0
                StockRelationalKindsV2.HOLD -> allocationId == null && lineId == null && holdReason in 1..5
                else -> false
            })
        }
    }

    public data class Reservation(
        override val identity: StockIndexIdentityV2,
        public val orderId: DomainId,
        public val collectionId: DomainId,
        public val originalActorId: DomainId,
        public val status: Int,
        public val exposure: Int,
        public val expiresAtMillis: Long?,
    ) : StockIndexRecordV2 {
        init {
            stockSqlRequireV2(identity.key.kind == StockRelationalKindsV2.RESERVATION && status in 1..4 && exposure in 1..4 &&
                (expiresAtMillis == null || expiresAtMillis >= 0))
        }
        internal val retainsStockClaim: Boolean get() = status == STOCK_RESERVED_STATUS_V2 || status == STOCK_HELD_STATUS_V2
    }

    public data class Value(
        override val identity: StockIndexIdentityV2,
        public val poolId: DomainId,
        public val sourceId: DomainId,
        public val parentEventId: DomainId?,
        public val issueId: DomainId?,
        public val allocationId: DomainId?,
        public val linkedPoolId: DomainId?,
        public val eventOrdinal: Long,
    ) : StockIndexRecordV2 {
        init {
            stockSqlRequireV2(eventOrdinal >= 0 && when (identity.key.kind) {
                StockRelationalKindsV2.VALUE_EVENT -> parentEventId == null && allocationId == null && linkedPoolId == null
                StockRelationalKindsV2.VALUE_SLICE -> parentEventId != null && allocationId != null && linkedPoolId == null
                StockRelationalKindsV2.VALUE_TARGET -> parentEventId != null && allocationId == null && linkedPoolId == null
                StockRelationalKindsV2.TRANSFER_EDGE -> parentEventId != null && linkedPoolId != null && linkedPoolId != poolId
                StockRelationalKindsV2.ISSUE_SLICE -> issueId != null && allocationId != null && linkedPoolId == null
                else -> false
            })
        }
    }
}

/** Literal complete-estate members. Only the owner can append their source frames.
 * Originals remain the actual full retained pair/stream, not a new hash-only history store. */
public sealed interface StockEstateRecordV2 {
    public data class Aggregate(public val key: AggregateKey, public val generation: Revision,
        public val schema: String, public val payload: StoredBytes, public val payloadHash: PayloadDigest) : StockEstateRecordV2 {
        init { requireProtocolName(schema); stockSqlRequireV2(generation.value >= 1 && com.ukkera.pos.security.sha256(payload.copyBytes()) == payloadHash) }
    }
    public data class Claim(public val key: ClaimKey, public val ownerId: DomainId) : StockEstateRecordV2
    public data class Original(public val operationId: OperationId, public val format: Int,
        public val journalHash: PayloadDigest) : StockEstateRecordV2 {
        init { stockSqlRequireV2(format == 1 || format == 2) }
    }
}

/** Installed typed stock codec, not decoded from a request and not an authorization port. */
public fun interface StockCanonicalProjectionV2 {
    /** Decode/canonicalize the actual aggregate; null is legal ONLY for a non-indexed kind. */
    public fun project(scope: BranchScope, aggregate: StoredAggregate): StockIndexRecordV2?
    /** Traced interactive Start gate only: true solely for an exact canonical opening setup
     * request (fresh initialization or opening receipt) of [operationId]. The default and any
     * decode failure are false, which keeps the original typed producer walk. */
    public fun recordedStartOpeningSetupWriter(normalized: StoredBytes, operationId: OperationId): Boolean = false

    /** Canonical ordinary receiving shape eligible for the same-cut source cross-check. */
    public fun recordedStartDirectReceivingWriter(normalized: StoredBytes, operationId: OperationId): Boolean = false
}

/** Traced interactive Start only; not an authority, a grant or a typed producer pass. */
internal fun interface RecordedStartStockWritersV1 {
    fun classify(writer: RetainedStreamedCommand): RecordedStartStockWriterV1
}

internal enum class RecordedStartStockWriterV1 { OPENING, DIRECT_RECEIVING, UNSUPPORTED }

/** Native qualification and the all-table physical schema census remain the kernel's duties. */
internal class StockRelationalProjection(private val codec: StockCanonicalProjectionV2) {
    val recordedStartStockWriters: RecordedStartStockWritersV1 = RecordedStartStockWritersV1 { writer ->
        val producer = writer.identity.producer
        when {
            producer.command != StockStreamingCommandsV2.STOCK -> RecordedStartStockWriterV1.UNSUPPORTED
            codec.recordedStartOpeningSetupWriter(writer.normalized, producer.operationId) -> RecordedStartStockWriterV1.OPENING
            codec.recordedStartDirectReceivingWriter(writer.normalized, producer.operationId) -> RecordedStartStockWriterV1.DIRECT_RECEIVING
            else -> RecordedStartStockWriterV1.UNSUPPORTED
        }
    }
    fun project(scope: BranchScope, row: StoredAggregate): StockIndexRecordV2? {
        val projected = codec.project(scope, row)
        stockSqlRequireV2((row.key.kind in StockRelationalKindsV2.indexed) == (projected != null))
        if (projected != null) stockSqlRequireV2(projected.identity.key == row.key &&
            projected.identity.generation == row.revision && projected.identity.payloadHash == row.digest)
        return projected
    }

    /**
     * Complete BOTH directions in bounded pages. No selector filter can hide a malformed member,
     * orphan, missing row, wrong generation or changed coordinate. This is loan-local derived-row
     * validation, not a history/absence/frontier certificate. The actual owner's physical census
     * additionally covers unsupported scopes, schema objects and every other persistent table.
     */
    suspend fun census(dao: StockRelationalDao) {
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STOCK_ESTATE_CENSUS_ENTERED)
        // BEFORE any scope/kind WHERE: malformed aliases in any physical stock selector fail.
        val indexes = dao.validatedIndexCount()
        var aggregates = 0L
        for (kind in StockRelationalKindsV2.indexed.sorted()) {
            var after: DomainId? = null
            do {
                val aggregateRows = dao.aggregatePage(kind, after)
                val indexRows = dao.indexPageByKind(kind, after)
                stockSqlRequireV2(aggregateRows.size == indexRows.size)
                for (i in aggregateRows.indices) {
                    val projected = project(dao.scope, aggregateRows[i]) ?: stockSqlUnavailableV2()
                    stockSqlRequireV2(indexRows[i] == projected)
                    aggregates = stockCheckedAddV2(aggregates, 1)
                }
                after = if (aggregateRows.size == STOCK_SQL_PAGE_V2) aggregateRows.last().key.id else null
            } while (after != null)
        }
        // Each distinct aggregate matched exactly one selector. Equal counts also reject
        // any selector without a matching aggregate, including one in the wrong table.
        stockSqlRequireV2(aggregates == indexes)
    }
}

public sealed interface StockQueryV2 {
    /** Administrative safety sweep, never interpreted as a selected-checkout cut. */
    public data object AllPositions : StockQueryV2
    public data object AllReservations : StockQueryV2
    public data class SkuPositions(public val skuId: DomainId) : StockQueryV2
    public data class Positions(public val skuId: DomainId, public val warehouseId: DomainId) : StockQueryV2
    public data class LotPositions(public val skuId: DomainId, public val lotId: DomainId) : StockQueryV2
    public data class PositionMembers(public val positionId: DomainId) : StockQueryV2
    /** Allocation and positioned hold rows owned by a reserved or held reservation at the same cut. */
    public data class ReservingPositionMembers(public val positionId: DomainId) : StockQueryV2
    public data class ReservationMembers(public val reservationId: DomainId) : StockQueryV2
    public data class OrderReservations(public val orderId: DomainId) : StockQueryV2
    public data class CollectionReservations(public val collectionId: DomainId) : StockQueryV2
    public data class PoolValues(public val poolId: DomainId) : StockQueryV2
    public data class SourceValues(public val sourceId: DomainId) : StockQueryV2
    public data class IssueValues(public val issueId: DomainId) : StockQueryV2
    public data class LinkedValues(public val linkedPoolId: DomainId) : StockQueryV2
}

/** Opaque continuation bound to the actual connection, query, invocation and BODY phase. */
public class StockPageCursor internal constructor(
    internal val loan: StockSqlLoan,
    internal val query: StockQueryV2,
    internal val order: List<StockSqlScalar>,
)

public class StockIndexPage internal constructor(
    records: List<StockIndexRecordV2>,
    public val next: StockPageCursor?,
) {
    private val values: List<StockIndexRecordV2> = records.toList()
    public val records: List<StockIndexRecordV2> get() = values.toList()
}

/** Implemented only by the actual TransactionView (or a forwarding owner-preserving wrapper). */
public interface StockRelationalReadView : CommandReadView {
    public suspend fun stockRelationalAccess(): StockRelationalAccess
}

public suspend fun CommandReadView.requireStockRelational(): StockRelationalAccess =
    (this as? StockRelationalReadView)?.stockRelationalAccess() ?: stockSqlUnavailableV2()

private val checkoutStockPointKinds = setOf(StockRelationalKindsV2.ITEM, StockRelationalKindsV2.POSITION,
    StockRelationalKindsV2.RESERVATION, StockRelationalKindsV2.ALLOCATION, StockRelationalKindsV2.HOLD)
private const val CHECKOUT_COLLECTION_KIND = "sales.collection"
private const val CHECKOUT_COLLECTION_PRODUCER_LINK_KIND = "sales.stock.producer_link"

// The ordinary Return case writer reuses the immutable paid input it has already selected.
internal val RETURN_CASE_WRITER = CommandKey("sales.return.case.write", 1)

internal enum class CheckoutReadScope { STOCK_RESERVATION, PAYMENT_COLLECTION }

/** No public constructor, alternate DAO, pool lookup, SQL string, accepting flag, or writer. */
public class StockRelationalAccess internal constructor(
    internal val loan: StockSqlLoan,
    codec: StockCanonicalProjectionV2,
    private val checkoutStateSource: (suspend (CheckoutReadScope) -> RuntimeHistoryCheckoutState?)?,
    private val recordedPaymentStockSource: (suspend (RetainedCommandEvidence,
        Map<AggregateKey, StreamedProducerIdentityV2>, RecordedStartStockWritersV1?) -> RetainedCommandEvidence?)? = null,
) {
    internal constructor(loan: StockSqlLoan, codec: StockCanonicalProjectionV2) : this(loan, codec, null)

    private var checkoutState: RuntimeHistoryCheckoutState? = null
    private var nativeRecordedPaymentStart: RetainedCommandEvidence? = null
    private var planCheckpoint: RuntimeHistoryCheckoutState? = null
    private var directReceivingOperation: OperationId? = null
    private var directCollectionOperation: OperationId? = null
    private var preparationCheckpoint: RuntimeHistoryCheckoutState? = null
    private var cashierRecordedPaymentRead = false
    private var acceptedReturnReader: DomainId? = null
    private var retailReturnPreparation = false
    // Held settled-writer issue cut; selected only by an explicit trusted composition profile.
    private var retailReturnIssueCut = false
    // Rooted owners only, LAST fallback: the kernel's guarded unmutated-parent commit-phase
    // state, or native retail Capture's own empty-capture cut. Never an exhaustive-owner input.
    private var commitPhaseCheckpoint: RuntimeHistoryCheckoutState? = null
    private var recordedInteractiveRetailStart: PhysicalRecordingCommittedStart? = null
    private val dao: StockRelationalDao = StockRelationalDao(loan)
    internal val projection: StockRelationalProjection = StockRelationalProjection(codec)
    private var censusComplete: Boolean = false
    private var censusing: Boolean = false
    public val scope: BranchScope get() = loan.scope
    public val originals: RetainedOriginalReader = RetainedOriginalReader(loan) {
        retainedOriginalCheckpoint() ?: run { requireRootedFallbackAbsent(); null }
    }

    private fun retainedOriginalCheckpoint(): RuntimeHistoryCheckoutState? =
        planCheckpoint ?: checkoutState ?: preparationCheckpoint ?: commitPhaseCheckpoint

    /** Authenticate the literal result pair during preflight or lookup before a stock
     * preparation is otherwise bound. The temporary proof ends with this selected read. */
    internal suspend fun readKernelOriginal(operationId: OperationId,
        checkpoint: suspend () -> RuntimeHistoryCheckoutState?): RetainedOriginalV2? {
        if (!loan.owner.rootedBusinessReadsRequired || retainedOriginalCheckpoint() != null)
            return originals.read(operationId)
        val selected = checkpoint() ?: stockSqlUnavailableV2()
        bindPreparationCheckpoint(selected)
        return try {
            originals.read(operationId).also { verifyCheckout { selected.requireCut() } }
        } finally {
            preparationCheckpoint = null
        }
    }

    /** A settled-checkpoint-admitted owner never audited this SQLite file. The census and
     * every unproved stock row, claim, page or retained pair are DATA only there: refuse. */
    private fun requireRootedFallbackAbsent() {
        if (loan.owner.rootedBusinessReadsRequired) { loan.poison(); stockSqlUnavailableV2() }
    }

    public suspend fun page(query: StockQueryV2, after: StockPageCursor? = null): StockIndexPage {
        loan.requireBody()
        if (after != null) stockSqlRequireV2(after.loan === loan && after.query == query)
        val state = (checkoutState ?: planCheckpoint ?: preparationCheckpoint ?: commitPhaseCheckpoint)?.takeIf {
            RuntimeStockStateTreeProjectionV1.supports(query)
        }
        if (state == null) requireCensus() else traceCensusDependencies()
        loan.physicalTrace?.stockPageStart(query, after)
        loan.readCapture?.pageStart(query, after)
        return try {
            val page = if (state != null && query is StockQueryV2.ReservingPositionMembers) {
                verifyCheckout { reservingPositionPage(state, query, after) }
            } else {
                dao.page(query, after).also { if (state != null) verifyCheckout { state.requirePage(query, after, it) } }
            }
            loan.physicalTrace?.stockPageEnd(query, page.next)
            loan.readCapture?.pageEnd(query, page)
            page
        } catch (failure: Throwable) { loan.physicalTrace?.fail(); throw failure }
    }

    private suspend fun reservingPositionPage(state: RuntimeHistoryCheckoutState,
        query: StockQueryV2.ReservingPositionMembers, after: StockPageCursor?): StockIndexPage {
        // The settled root is the complete membership proof. Using a SQL position
        // scan to enumerate it also walks the inactive reservations for every old sale.
        val page = state.reservingPositionPage(query, after)
        val owners = mutableSetOf<DomainId>()
        for (record in page.records) {
            val member = record as? StockIndexRecordV2.Allocation ?: stockSqlUnavailableV2()
            stockSqlRequireV2(dao.index(member.identity.key) == member)
            if (owners.add(member.reservationId)) {
                val key = AggregateKey(StockRelationalKindsV2.RESERVATION, member.reservationId)
                val row = readAggregate(key, state) ?: stockSqlUnavailableV2()
                val owner = projection.project(scope, row) as? StockIndexRecordV2.Reservation ?: stockSqlUnavailableV2()
                stockSqlRequireV2(owner.retainsStockClaim)
            }
        }
        return StockIndexPage(page.records, page.nextOrder?.let { StockPageCursor(loan, query, it) })
    }

    public suspend fun aggregate(key: AggregateKey): StoredAggregate? {
        loan.requireBody()
        val state = planCheckpoint ?: checkoutState?.takeIf { hasVerifiedCheckoutPoint(key) ||
            key.kind == StockRelationalKindsV2.ACTIVATION } ?: preparationCheckpoint ?: commitPhaseCheckpoint
        if (state == null) requireCensus() else traceCensusDependencies()
        loan.physicalTrace?.add(PhysicalReadDependency.Aggregate(key))
        return readAggregate(key, state).also { loan.readCapture?.aggregate(key, it) }
    }

    public suspend fun claim(key: ClaimKey): DomainId? {
        loan.requireBody()
        loan.physicalTrace?.add(PhysicalReadDependency.Claim(key))
        return readClaim(key, checkoutState ?: planCheckpoint ?: preparationCheckpoint ?: commitPhaseCheckpoint).also {
            loan.readCapture?.append(StreamedSourceObservationV2.Claim(key, it))
        }
    }

    internal suspend fun bindPlanCheckpoint(state: RuntimeHistoryCheckoutState) {
        loan.requireBody()
        stockSqlRequireV2(checkoutState == null && planCheckpoint == null && preparationCheckpoint == null &&
            loan.physicalTrace == null && loan.readCapture == null)
        verifyCheckout { state.requireCut() }
        planCheckpoint = state
    }

    internal suspend fun bindDirectReceivingPlan(operationId: OperationId) {
        loan.requireBody()
        if (planCheckpoint == null) return
        val command = checkNotNull(loan.commandContext)
        stockSqlRequireV2(directReceivingOperation == null && command.operationId == operationId &&
            command.key == StockStreamingCommandsV2.STOCK && !command.actionApprovalRequested)
        directReceivingOperation = operationId
    }

    internal suspend fun bindDirectCollectionPlan(operationId: OperationId) {
        loan.requireBody()
        if (planCheckpoint == null) return
        val command = checkNotNull(loan.commandContext)
        stockSqlRequireV2(directCollectionOperation == null && command.operationId == operationId &&
            command.key == StockStreamingCommandsV2.COLLECTION && !command.actionApprovalRequested)
        directCollectionOperation = operationId
    }

    /** Authenticate point and fixed-range reads during retail payment and receipt
     * preparation. Producer verification and write-plan admission have separate gates. */
    internal suspend fun bindPreparationCheckpoint(state: RuntimeHistoryCheckoutState, retailReturn: Boolean = false,
        retailReturnIssueCut: Boolean = false) {
        loan.requireBody()
        stockSqlRequireV2(checkoutState == null && planCheckpoint == null && preparationCheckpoint == null &&
            !retailReturnPreparation && !this.retailReturnIssueCut && (!retailReturnIssueCut || retailReturn))
        if (retailReturn) {
            val command = checkNotNull(loan.commandContext)
            stockSqlRequireV2(command.key == StockStreamingCommandsV2.RETURN && !command.actionApprovalRequested &&
                loan.physicalTrace == null && loan.readCapture == null)
        }
        verifyCheckout { state.requireCut() }
        preparationCheckpoint = state
        retailReturnPreparation = retailReturn
        this.retailReturnIssueCut = retailReturnIssueCut
    }

    /** Rooted owners only: the kernel commit phase (after preparation finished) or native retail
     * Capture. Never an exhaustive-owner input; unsupported queries and census still refuse. */
    internal fun bindCommitPhaseCheckpoint(state: RuntimeHistoryCheckoutState) {
        stockSqlRequireV2(loan.owner.rootedBusinessReadsRequired && checkoutState == null &&
            preparationCheckpoint == null && commitPhaseCheckpoint == null)
        commitPhaseCheckpoint = state
    }

    internal fun finishCommitPhaseCheckpoint() { commitPhaseCheckpoint = null }

    internal fun bindRecordedInteractiveRetailStart(start: PhysicalRecordingCommittedStart) {
        val domain = when (start.startKind) {
            PhysicalRecordingStartKind.PAYMENT -> NativeOriginalDomain.RETAIL_PAYMENT_V3
            PhysicalRecordingStartKind.REFUND -> NativeOriginalDomain.RETAIL_REFUND_V3
        }
        stockSqlRequireV2(loan.physicalTrace != null && loan.readCapture == null && loan.commandContext == null &&
            recordedInteractiveRetailStart == null && start.scope == scope &&
            start.command == domain.command && start.domainProfile == domain.domainProfile)
        if (preparationCheckpoint != null) recordedInteractiveRetailStart = start
    }

    internal suspend fun bindCashierRecordedPaymentRead() {
        loan.requireBody()
        stockSqlRequireV2(checkoutState == null && planCheckpoint == null &&
            loan.commandContext == null && loan.physicalTrace == null && loan.readCapture == null &&
            !cashierRecordedPaymentRead)
        val selected = preparationCheckpoint
        if (selected == null) {
            if (loan.owner.retailCashierPreview) stockSqlUnavailableV2()
            return
        }
        verifyCheckout { selected.requireCut() }
        cashierRecordedPaymentRead = true
    }

    internal suspend fun finishPreparationCheckpoint() {
        cashierRecordedPaymentRead = false
        acceptedReturnReader = null
        recordedInteractiveRetailStart = null
        val selected = preparationCheckpoint ?: return
        loan.requireBody()
        stockSqlRequireV2(checkoutState == null)
        verifyCheckout {
            selected.requireCut()
            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STOCK_PREPARATION_CHECKPOINT_VERIFIED)
        }
        preparationCheckpoint = null
        retailReturnPreparation = false
        retailReturnIssueCut = false
    }

    /** Reset per-selection read-cut flags between selections inside one readChangesBatch frame. */
    internal fun clearBatchReadSelectionCuts() {
        cashierRecordedPaymentRead = false
        acceptedReturnReader = null
    }

    /** Allows an ordinary read-only stock cost query to prove the pool's exact retained
     * valuation predecessor instead of replaying every historical event when a settled
     * preparation checkpoint and ordinary cashier/recorded-payment read cut are active. */
    public suspend fun requireSettledReadPoolCut(): Boolean {
        loan.requireBody()
        if (!cashierRecordedPaymentRead) return false
        val state = preparationCheckpoint ?: return false
        stockSqlRequireV2(checkoutState == null && planCheckpoint == null &&
            loan.commandContext == null && loan.physicalTrace == null && loan.readCapture == null)
        verifyCheckout { state.requireCut() }
        return true
    }

    internal suspend fun revalidateCapturedPage(query: StockQueryV2, after: StockPageCursor?): StockIndexPage {
        loan.requireBody()
        // commitPhaseCheckpoint is set only on rooted owners, so exhaustive owners are unchanged.
        val state = preparationCheckpoint ?: commitPhaseCheckpoint
        return if (state != null && query is StockQueryV2.ReservingPositionMembers) {
            verifyCheckout { reservingPositionPage(state, query, after) }
        } else {
            val rooted = if (loan.owner.rootedBusinessReadsRequired) state?.takeIf {
                RuntimeStockStateTreeProjectionV1.supports(query)
            } else null
            if (loan.owner.rootedBusinessReadsRequired && rooted == null) requireRootedFallbackAbsent()
            dao.page(query, after).also { page -> if (rooted != null) verifyCheckout { rooted.requirePage(query, after, page) } }
        }
    }

    /** Allows an ordinary Return to use a rooted current stock point and its
     * exact selected original while the actual read-only preparation cut is active. */
    public suspend fun requireReturnPreparationCut(): Boolean {
        loan.requireBody()
        if (!retailReturnPreparation) return false
        val state = checkNotNull(preparationCheckpoint)
        stockSqlRequireV2(loan.physicalTrace == null && loan.readCapture == null)
        verifyCheckout { state.requireCut() }
        return true
    }

    /** Exact pre-mutation plan cut for the installed ordinary receipt command. */
    public suspend fun requireDirectReceivingPlanCut(): Boolean {
        loan.requireBody()
        val receiving = directReceivingOperation ?: return false
        val command = checkNotNull(loan.commandContext)
        stockSqlRequireV2(command.operationId == receiving && command.key == StockStreamingCommandsV2.STOCK &&
            !command.actionApprovalRequested && loan.physicalTrace == null && loan.readCapture == null)
        verifyCheckout { checkNotNull(planCheckpoint).requireCut() }
        return true
    }

    /** Exact pre-mutation plan cut for the installed ordinary collection command when its
     * settled plan checkpoint is active and recovery holds are absent. Point rows still prove
     * against both the settled checkpoint and their literal producer write in SQLite. */
    public suspend fun requireDirectCollectionPlanCut(): Boolean {
        loan.requireBody()
        val collection = directCollectionOperation ?: return false
        val command = checkNotNull(loan.commandContext)
        stockSqlRequireV2(command.operationId == collection && command.key == StockStreamingCommandsV2.COLLECTION &&
            !command.actionApprovalRequested && loan.physicalTrace == null && loan.readCapture == null)
        verifyCheckout { checkNotNull(planCheckpoint).requireCut() }
        return true
    }

    /** Held SETTLED_WRITER_CUT_HELD profile only: the same active ordinary Return preparation
     * cut, additionally selected by the trusted composition. False keeps full issue history. */
    public suspend fun requireReturnIssueCut(): Boolean = retailReturnIssueCut && requireReturnPreparationCut()

    private fun currentPlanCheckpoint(): RuntimeHistoryCheckoutState? =
        planCheckpoint ?: preparationCheckpoint?.takeIf { retailReturnPreparation }

    internal suspend fun requirePlanCut(): Boolean {
        loan.requireBody()
        val state = currentPlanCheckpoint() ?: return false
        verifyCheckout { state.requireCut() }
        return true
    }

    internal suspend fun planAggregate(key: AggregateKey): StoredAggregate? = readAggregate(key, currentPlanCheckpoint())

    internal suspend fun planClaim(key: ClaimKey): DomainId? = readClaim(key, currentPlanCheckpoint())

    internal suspend fun verifyCurrentAggregate(key: AggregateKey, actual: StoredAggregate?): Boolean {
        val state = planCheckpoint ?: preparationCheckpoint ?: return false
        verifyCheckout { state.requireAggregate(key, actual) }
        return true
    }

    internal suspend fun verifyCurrentClaim(key: ClaimKey, actual: DomainId?): Boolean {
        val state = planCheckpoint ?: preparationCheckpoint ?: return false
        verifyCheckout { state.requireClaim(key, actual) }
        return true
    }

    /** Legacy evidence read through CommandReadView uses the same parent as the
     * stock reader. Compare the pair before decoding uses either member. */
    internal suspend fun verifyCurrentRetainedPair(operationId: OperationId, operation: OperationRow?, journal: JournalRow?): Boolean {
        val state = planCheckpoint ?: checkoutState ?: preparationCheckpoint ?: return false
        verifyCheckout { state.requireRetainedOriginal(operationId, operation, journal) }
        return true
    }

    internal suspend fun verifyCurrentAggregateKeys(kind: String, after: DomainId?, limit: Int, page: AggregateKeyPage): Boolean {
        val state = planCheckpoint ?: checkoutState ?: preparationCheckpoint ?: return false
        verifyCheckout { state.requireAggregateKeys(kind, after, limit, page) }
        return true
    }

    internal suspend fun verifyCurrentClaimKeys(namespace: String, prefix: String, after: String?, limit: Int, page: ClaimKeyPage): Boolean {
        val state = planCheckpoint ?: checkoutState ?: preparationCheckpoint ?: return false
        verifyCheckout { state.requireClaimKeys(namespace, prefix, after, limit, page) }
        return true
    }

    private suspend fun readAggregate(key: AggregateKey, state: RuntimeHistoryCheckoutState?): StoredAggregate? {
        if (state == null) requireRootedFallbackAbsent()
        return dao.aggregate(key).also { actual ->
            if (state != null) verifyCheckout {
                state.requireAggregate(key, actual)
                if (key.kind in StockRelationalKindsV2.indexed)
                    stockSqlRequireV2(dao.index(key) == actual?.let { row -> projection.project(scope, row) })
            }
        }
    }

    private suspend fun readClaim(key: ClaimKey, state: RuntimeHistoryCheckoutState?): DomainId? {
        if (state == null) requireRootedFallbackAbsent()
        return dao.claim(key).also { actual ->
            if (state != null) verifyCheckout { state.requireClaim(key, actual) }
        }
    }

    public suspend fun keys(kind: String, after: DomainId? = null): List<AggregateKey> {
        loan.requireBody()
        stockSqlRequireV2(kind in StockRelationalKindsV2.all)
        val state = planCheckpoint ?: checkoutState ?: preparationCheckpoint ?: commitPhaseCheckpoint
        if (state == null) requireCensus() else traceCensusDependencies()
        stockSqlRequireV2(loan.readCapture?.collecting != true)
        loan.physicalTrace?.stockKeysStart(kind, after)
        val page = dao.aggregateKeyPage(kind, after)
        if (state != null) verifyCheckout {
            state.requireAggregateKeys(kind, after, STOCK_SQL_PAGE_V2, page)
        }
        loan.physicalTrace?.stockKeysEnd(kind, if (page.keys.size == STOCK_SQL_PAGE_V2) page.keys.last().id else null)
        return page.keys
    }

    /** Actual fixed-query traversal, including the genuine terminal page. No supplied EOF flag. */
    public suspend fun completeRange(query: StockQueryV2, consume: suspend (StockIndexRecordV2) -> Unit) {
        var cursor: StockPageCursor? = null
        do {
            val page = page(query, cursor)
            for (row in page.records) consume(row)
            cursor = page.next
        } while (cursor != null)
    }

    /** Only the exact native owner may select the optional checkout path. The
     * callback still reads actual SQLite and must close every selected range. */
    public suspend fun <T : Any> withVerifiedCheckoutStock(use: suspend () -> T): T? {
        loan.requireBody()
        stockSqlRequireV2(checkoutState == null)
        val source = checkoutStateSource ?: return null
        val selected = verifyCheckout { source(CheckoutReadScope.STOCK_RESERVATION) } ?: return null
        checkoutState = selected
        try {
            val result = use()
            loan.requireBody()
            verifyCheckout { selected.requireCut() }
            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.CHECKOUT_STOCK_VERIFIED)
            return result
        } finally { checkoutState = null }
    }

    /** A point read made inside withVerifiedCheckoutStock joins the actual row
     * to its already verified generation and exact payload before it returns. */
    public fun hasVerifiedCheckoutPoint(key: AggregateKey): Boolean =
        checkoutState != null && key.kind in checkoutStockPointKinds

    /** Confirm the exact Collection and producer link selected by this writer against
     * its committed cut. These additional reads neither capture sources nor grant
     * payment authority. The caller still qualifies the exact selected original. */
    public suspend fun authenticateCheckoutCollection(collection: StoredAggregate, link: StoredAggregate): Boolean {
        loan.requireBody()
        val source = checkoutStateSource ?: return false
        try {
            val selected = source(CheckoutReadScope.PAYMENT_COLLECTION) ?: return false
            stockSqlRequireV2(collection.key.kind == CHECKOUT_COLLECTION_KIND &&
                link.key.kind == CHECKOUT_COLLECTION_PRODUCER_LINK_KIND)
            for (row in listOf(collection, link)) {
                val current = dao.aggregate(row.key) ?: stockSqlUnavailableV2()
                stockSqlRequireV2(current.revision == row.revision && current.schema == row.schema &&
                    current.digest == row.digest && current.payload == row.payload)
                selected.requireAggregate(row.key, current)
            }
            selected.requireCut()
            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.CHECKOUT_COLLECTION_VERIFIED)
            return true
        } catch (failure: Throwable) { loan.poison(); throw failure }
    }

    private inline fun <T> verifyCheckout(check: () -> T): T {
        try { return check() } catch (failure: Throwable) { loan.poison(); throw failure }
    }

    public suspend fun beginReadEvidence(context: CommandContext): StockReadCapture {
        loan.requireBody()
        stockSqlRequireV2(loan.commandContext === context && context.scope == scope && loan.readCapture == null && loan.physicalTrace == null)
        return StockReadCapture(this, context).also { loan.readCapture = it }
    }

    public suspend fun isCapturingReadEvidence(): Boolean {
        loan.requireBody()
        return loan.readCapture?.collecting == true
    }

    internal fun bindNativeRecordedPaymentStart(original: RetainedCommandEvidence) {
        stockSqlRequireV2(nativeRecordedPaymentStart == null && loan.commandContext == null &&
            original.scope == scope && original.committed && original.nativeOriginalProvenance == null &&
            original.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command)
        nativeRecordedPaymentStart = original
    }

    internal suspend fun bindAcceptedReturnPaymentRead(actor: DomainId) {
        loan.requireBody()
        stockSqlRequireV2(acceptedReturnReader == null && loan.commandContext == null &&
            loan.physicalTrace == null && loan.readCapture == null)
        val selected = preparationCheckpoint ?: return
        verifyCheckout { selected.requireCut() }
        acceptedReturnReader = actor
    }

    /** Historical stock inputs to an earlier paid attempt. The current command
     * still reads its own live inputs and records their dependencies. */
    public suspend fun recordedPaymentStock(original: RetainedCommandEvidence,
        stockProducers: () -> Map<AggregateKey, StreamedProducerIdentityV2>): RetainedCommandEvidence? {
        loan.requireBody()
        if (loan.readCapture != null) return null
        val read = recordedPaymentStockSource ?: return null
        val context = loan.commandContext
        if (cashierRecordedPaymentRead) {
            stockSqlRequireV2(context == null && loan.physicalTrace == null)
            val state = preparationCheckpoint ?: stockSqlUnavailableV2()
            return verifyCheckout {
                state.requireCut()
                val evidence = read(original, stockProducers(), null)
                state.requireCut()
                evidence
            }
        }
        val refundReader = acceptedReturnReader
        if (context == null && loan.physicalTrace == null && refundReader == null) {
            val start = nativeRecordedPaymentStart ?: return null
            if (start.operationId != original.operationId) return null
            return try {
                stockSqlRequireV2(start.journalHash == original.journalHash &&
                    start.authorityEpoch == original.authorityEpoch && start.sequence == original.sequence &&
                    start.assignmentId == original.assignmentId)
                read(start, stockProducers(), null)
            } catch (denied: PhysicalRecordingFinalDenied) {
                // This exact native invocation still takes the owner's actual rollback path.
                throw denied
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                loan.poison()
                throw failure
            }
        }
        if (context?.actionApprovalRequested == true) return null
        val preparingRefund = loan.physicalTrace == null && context?.key == NativeOriginalDomain.RETAIL_REFUND_V3.command
        val refundActor = if (preparingRefund) checkNotNull(context).originalActorId else refundReader
        // A refund uses its own earlier committed payment. The reader also checks the
        // payment's assignment and epoch against this exact native cut.
        if (refundActor != null && (original.command != NativeOriginalDomain.RETAIL_PAYMENT_V3.command ||
                original.nativeOriginalProvenance != null || !original.committed || original.scope != (context?.scope ?: scope) ||
                original.originalActorId != refundActor || original.operationId == context?.operationId))
            return null
        val state = (if (refundReader != null) {
            stockSqlRequireV2(context == null && loan.physicalTrace == null)
            preparationCheckpoint
        } else if (loan.physicalTrace == null) {
            val command = checkNotNull(context)
            when (command.key) {
                StockStreamingCommandsV2.COLLECTION -> planCheckpoint
                RuntimeRetailCustomerReceiptMembershipProfile.COMMAND, RETURN_CASE_WRITER, StockStreamingCommandsV2.RETURN ->
                    preparationCheckpoint
                NativeOriginalDomain.RETAIL_PAYMENT_V3.command -> {
                    // ApplyObservation is the only ordinary retail payment operation.
                    // Start and the money recording commands always select physical participants.
                    if (command.physicalParticipants != null) return null
                    preparationCheckpoint
                }
                NativeOriginalDomain.RETAIL_REFUND_V3.command -> preparationCheckpoint
                else -> null
            }
        } else {
            val start = recordedInteractiveRetailStart ?: return null
            val refund = start.startKind == PhysicalRecordingStartKind.REFUND
            if (refund) {
                // Qualify stock from the selected earlier payment under this same actor
                // and authority. The refund's own accepted case, cash and tender remain live.
                if (original.operationId == start.operationId ||
                    original.command != NativeOriginalDomain.RETAIL_PAYMENT_V3.command ||
                    original.originalActorId != start.originalActorId || original.scope != start.scope ||
                    original.assignmentId != start.authority.assignmentId || original.authorityEpoch != start.authority.epoch ||
                    original.sequence >= start.sequence) return null
            } else {
                if (start.operationId != original.operationId) return null
                stockSqlRequireV2(start.command == original.command && start.originalActorId == original.originalActorId &&
                    start.semanticDigest == original.semanticDigest && start.sequence == original.sequence &&
                    start.journalHash == original.journalHash && start.resultDigest == original.resultHash &&
                    start.recordedAt == original.recordedAt)
            }
            stockSqlRequireV2(start.deliveryCurrent() && original.committed && original.nativeOriginalProvenance == null &&
                start.scope == original.scope && start.authority.assignmentId == original.assignmentId &&
                start.authority.epoch == original.authorityEpoch)
            preparationCheckpoint
        }) ?: return null
        return verifyCheckout {
            state.requireCut()
            // Refund preparation, instruction publication and accepted-return reads
            // require the descriptor that checks the selected historical stock writers.
            val evidence = read(original, stockProducers(),
                if (loan.physicalTrace != null || refundActor != null) projection.recordedStartStockWriters else null)
            state.requireCut()
            if ((loan.physicalTrace != null || refundActor != null) && retainedOriginalReadProfileEnabled()) {
                try {
                    val site = when {
                        refundReader != null -> "POS_ACCEPTED_RETURN_PAYMENT_SELECTION"
                        preparingRefund -> "POS_REFUND_PREPARATION_PAYMENT_SELECTION"
                        recordedInteractiveRetailStart?.startKind == PhysicalRecordingStartKind.REFUND ->
                            "POS_INTERACTIVE_REFUND_PAYMENT_SELECTION"
                        else -> "POS_INTERACTIVE_START_SELECTION"
                    }
                    reportRetainedOriginalReadProfile("$site selected=${evidence != null}")
                } catch (_: Throwable) { /* Profiling cannot affect authorization. */ }
            }
            evidence
        }
    }

    internal suspend fun validateReadEvidence(plan: ProposedOutcome.Apply) {
        loan.requireBody()
        val evidence = plan.changes.any { it.key.kind == StockReadEvidenceV1.KIND }
        if (evidence) (loan.readCapture ?: stockSqlUnavailableV2()).validate(plan, dao)
        else stockSqlRequireV2(loan.readCapture?.collecting != true && loan.readCapture?.hasEvidence != true)
    }

    /** Complete same-owner current + permanent-claim + retained estate, to real EOF.
     * No caller key list, predicate, completeness boolean, cursor or selected-SKU loader. */
    internal suspend fun estate(consume: suspend (StockEstateRecordV2) -> Unit) {
        loan.requireBody()
        try {
            requireCensus()
            dao.estateCurrent(consume)
            originals.estate(consume)
            loan.requireBody()
        } catch (failure: Throwable) { loan.poison(); throw failure }
    }

    internal suspend fun requireCensus() {
        loan.requireBody()
        // Consistency of raw rows is not their authenticity; never a rooted substitute.
        requireRootedFallbackAbsent()
        if (censusComplete) return
        stockSqlRequireV2(!censusing)
        censusing = true
        try {
            // The complete derived census depends conservatively on EVERY normalized kind.
            // Selected point/claim/original reads are additionally traced below.
            traceCensusDependencies()
            projection.census(dao)
            loan.requireBody()
            censusComplete = true
        } catch (failure: Throwable) {
            loan.poison()
            throw failure
        } finally { censusing = false }
    }

    private fun traceCensusDependencies() {
        val trace = loan.physicalTrace ?: return
        for (kind in StockRelationalKindsV2.all) trace.add(PhysicalReadDependency.Range(kind))
    }
}

// Fixed reservation status tags shared by the typed projection and its SQL selector.
internal const val STOCK_RESERVED_STATUS_V2: Int = 1
internal const val STOCK_HELD_STATUS_V2: Int = 2
internal const val STOCK_SQL_PAGE_V2: Int = 128
internal fun stockSqlUnavailableV2(): Nothing = throw CurrentPointIntegrityViolation("Stock v2 storage unavailable")
internal fun stockSqlRequireV2(condition: Boolean) { if (!condition) stockSqlUnavailableV2() }
internal fun stockCheckedAddV2(left: Long, right: Long): Long {
    stockSqlRequireV2(left >= 0 && right >= 0 && right <= Long.MAX_VALUE - left)
    return left + right
}
