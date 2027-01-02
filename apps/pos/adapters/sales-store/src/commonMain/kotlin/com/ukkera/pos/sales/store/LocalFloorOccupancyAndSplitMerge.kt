package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.InventoryRejection
import com.ukkera.pos.inventory.store.LocalStockHydrationCapacityUnavailable
import com.ukkera.pos.inventory.store.LocalStockRejected
import com.ukkera.pos.inventory.store.LocalStockRelationalCompositeVerifier
import com.ukkera.pos.inventory.store.LocalStockRelationalInspection
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.pricing.StoredPricingSnapshotCodec
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.FoodCollectionStatus
import com.ukkera.pos.sales.FoodFulfillmentStatus
import com.ukkera.pos.sales.FoodPreparationStatus
import com.ukkera.pos.sales.SalesRuleViolation
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Restaurant floor occupancy, guest/seat allocation, and atomic authoritative payable food check
 * split/merge with payment-lock race protection (LF-FLOOR-01/02/03, #29, #167, #168, #169, #431).
 */
@Serializable
public enum class LocalTableOccupancyStateV1 { AVAILABLE, SEATED, DIRTY_CLEANING }

@Serializable
public data class LocalTableSeatEntryV1(
    public val seatNumber: Int,
    public val guestLabel: String,
    public val portionIds: List<DomainId> = emptyList(),
) {
    init {
        require(seatNumber in 1..64)
        require(guestLabel.length in 1..48 && guestLabel.none { it.isISOControl() })
        require(portionIds.size <= 64 && portionIds.distinct().size == portionIds.size)
    }
}

@Serializable
public data class LocalTableCheckRecordV1(
    public val orderId: DomainId,
    public val currency: Currency,
    public val channel: LocalSalesChannel,
    public val portionIds: List<DomainId>,
    public val seats: List<LocalTableSeatEntryV1> = emptyList(),
    public val paymentLocked: Boolean = false,
)

@Serializable
public data class LocalFloorTableStateV1(
    public val tableId: DomainId,
    public val revision: Revision,
    public val floorId: DomainId,
    public val occupancy: LocalTableOccupancyStateV1,
    public val guestCount: Int,
    public val checks: List<LocalTableCheckRecordV1>,
    public val ownerActorId: DomainId,
    public val lastUpdatedAt: UtcInstant,
)

@Serializable
public sealed interface LocalFloorTableOpsRequestV1 {
    public val tableId: DomainId

    @Serializable @SerialName("SEAT_GUESTS")
    public data class SeatGuests(
        override val tableId: DomainId,
        public val expectedRevision: Revision?,
        public val floorId: DomainId,
        public val orderId: DomainId,
        public val currency: Currency,
        public val channel: LocalSalesChannel,
        public val guestCount: Int,
        public val portionIds: List<DomainId>,
        public val seats: List<LocalTableSeatEntryV1> = emptyList(),
    ) : LocalFloorTableOpsRequestV1 {
        init {
            require(guestCount in 1..64)
            require(portionIds.size <= 64 && portionIds.distinct().size == portionIds.size)
        }
    }

    @Serializable @SerialName("ASSIGN_SEAT")
    public data class AssignSeat(
        override val tableId: DomainId,
        public val expectedRevision: Revision,
        public val orderId: DomainId,
        public val seatNumber: Int,
        public val guestLabel: String,
        public val portionId: DomainId,
    ) : LocalFloorTableOpsRequestV1 {
        init {
            require(seatNumber in 1..64)
            require(guestLabel.length in 1..48 && guestLabel.none { it.isISOControl() })
        }
    }

    @Serializable @SerialName("SET_PAYMENT_LOCK")
    public data class SetPaymentLock(
        override val tableId: DomainId,
        public val expectedRevision: Revision,
        public val orderId: DomainId,
        public val locked: Boolean,
    ) : LocalFloorTableOpsRequestV1

    /** Atomically splits unlocked portions from sourceOrderId into a fresh payable targetOrderId on this table. */
    @Serializable @SerialName("SPLIT_CHECK")
    public data class SplitCheck(
        override val tableId: DomainId,
        public val expectedRevision: Revision,
        public val sourceOrderId: DomainId,
        public val targetOrderId: DomainId,
        public val movePortionIds: List<DomainId>,
    ) : LocalFloorTableOpsRequestV1 {
        init {
            require(sourceOrderId != targetOrderId)
            require(movePortionIds.isNotEmpty() && movePortionIds.size <= 64 && movePortionIds.distinct().size == movePortionIds.size)
        }
    }

    /** Atomically merges compatible unlocked payable sourceOrderId into targetOrderId on this table. */
    @Serializable @SerialName("MERGE_CHECKS")
    public data class MergeChecks(
        override val tableId: DomainId,
        public val expectedRevision: Revision,
        public val sourceOrderId: DomainId,
        public val targetOrderId: DomainId,
    ) : LocalFloorTableOpsRequestV1 {
        init { require(sourceOrderId != targetOrderId) }
    }

    @Serializable @SerialName("RELEASE_TABLE")
    public data class ReleaseTable(
        override val tableId: DomainId,
        public val expectedRevision: Revision,
        public val markCleanAvailable: Boolean = false,
    ) : LocalFloorTableOpsRequestV1
}

@Serializable
public enum class LocalFloorTableOpsRefusalV1 {
    TABLE_ALREADY_SEATED,
    NOT_FOUND,
    STALE_REVISION,
    CHECK_NOT_FOUND,
    TARGET_CHECK_ALREADY_EXISTS,
    PAYMENT_LOCKED,
    PORTION_NOT_FOUND,
    CANNOT_LEAVE_EMPTY_SOURCE,
    INCOMPATIBLE_CHECKS,
    ACTIVE_CHECKS_REMAINING,
    CHANNEL_NOT_DINE_IN,
    CHECK_ALREADY_SEATED,
}

@Serializable
public sealed interface LocalFloorTableOpsResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val table: LocalFloorTableStateV1) : LocalFloorTableOpsResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalFloorTableOpsRefusalV1) : LocalFloorTableOpsResultV1
}

@Serializable
public data class LocalFloorTableOpsQueryV1(
    public val tableId: DomainId,
    public val anyOwnerRead: Boolean = false,
)

@Serializable
public sealed interface LocalFloorTableOpsReadResultV1 {
    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalFloorTableOpsReadResultV1
    @Serializable @SerialName("FOUND")
    public data class Found(public val table: LocalFloorTableStateV1) : LocalFloorTableOpsReadResultV1
}

public object LocalFloorTableOpsCodec {
    public val COMMAND: CommandKey = StockStreamingCommandsV2.FLOOR_TABLE_OPS
    public val QUERY: ReadKey = ReadKey("sales.floor-table-ops.read", 1)
    public const val KIND: String = "sales.floor-table-ops"
    public const val SCHEMA: String = "sales.floor-table-ops/v1"

    public fun command(operationId: OperationId, request: LocalFloorTableOpsRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalFloorTableOpsRequestV1): StoredBytes =
        localSalesEncode(request, LocalFloorTableOpsRequestV1.serializer(), 8_192)
    public fun decode(body: StoredBytes): LocalFloorTableOpsRequestV1 =
        localSalesDecode(body, LocalFloorTableOpsRequestV1.serializer(), 8_192)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun decodeResult(body: StoredBytes): LocalFloorTableOpsResultV1 =
        localSalesDecode(body, LocalFloorTableOpsResultV1.serializer(), 32_768)
    public fun read(tableId: DomainId, anyOwnerRead: Boolean = false): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(LocalFloorTableOpsQueryV1(tableId, anyOwnerRead), LocalFloorTableOpsQueryV1.serializer(), 512))
    public fun decodeRead(body: StoredBytes): LocalFloorTableOpsReadResultV1 =
        localSalesDecode(body, LocalFloorTableOpsReadResultV1.serializer(), 32_768)

    internal fun result(value: LocalFloorTableOpsResultV1): StoredBytes =
        localSalesEncode(value, LocalFloorTableOpsResultV1.serializer(), 32_768)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("floor_table_ops", id)
    // Historical PR #524 (bb6b6a7ef) check-assignment sidecar constants — verified strictly on replay only; live writes never emit these.
    internal const val LEGACY_PR524_CHECK_ASSIGNMENT_KIND: String = "sales.floor-check-assignment"
    internal const val LEGACY_PR524_CHECK_ASSIGNMENT_SCHEMA: String = "sales.floor-check-assignment/v1"
    internal fun legacyPr524CheckAssignmentKey(orderId: DomainId): AggregateKey =
        LocalSalesStoreProfile.key(LEGACY_PR524_CHECK_ASSIGNMENT_KIND, orderId)
    internal fun legacyPr524CheckAssignmentClaim(orderId: DomainId): ClaimKey =
        LocalSalesStoreProfile.unique("floor_check_assignment", orderId)
}

@Serializable
internal data class FloorTableOpsRecordV1(val scope: LocalSalesScope, val state: LocalFloorTableStateV1)

@Serializable
internal data class FloorCheckAssignmentRecordV1(
    val scope: LocalSalesScope,
    val orderId: DomainId,
    val tableId: DomainId?,
)

internal data class FloorCheckAssignmentBefore(
    val revision: Revision,
    val state: FloorCheckAssignmentRecordV1,
    val liveRow: StoredAggregate? = null,
    val originalRow: LocalCommerceOriginalRow? = null,
)

internal data class FloorReplayCompatibility(
    val legacyPartialTableProjection: Boolean = false,
    val legacyPre522OptionalOrder: Boolean = false,
    val legacyPr524CheckAssignment: Boolean = false,
    val legacyPr524AssignSeatOrderHydration: Boolean = false,
    val legacySkipOrderLockCheck: Boolean = false,
    val legacySkipTableBindingCheck: Boolean = false,
    val legacyAllowActiveChecksOnRelease: Boolean = false,
)

internal suspend fun readFloorTableState(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalFloorTableStateV1>? =
    readFloorTableStateFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readFloorTableState(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalFloorTableStateV1>? =
    readFloorTableStateFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readFloorTableStateFrom(
    scope: BranchScope,
    id: DomainId,
    readAgg: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalFloorTableStateV1>? {
    val row = readAgg(LocalFloorTableOpsCodec.key(id))
    val claim = readClaim(LocalFloorTableOpsCodec.idClaim(id))
    requireLocalSalesSource((row == null) == (claim == null))
    if (row == null) return null
    requireLocalSalesSource(row.schema == LocalFloorTableOpsCodec.SCHEMA && claim == id)
    val rec = decodeLocalSalesSource(row.payload, FloorTableOpsRecordV1.serializer(), 32_768)
    requireLocalSalesSource(rec.scope.value() == scope && rec.state.tableId == id && rec.state.revision == row.domainRevision())
    return LocalSalesRow(row, rec.state)
}

internal fun floorTableOpsAuthorizationRequirement(
    scope: BranchScope,
    request: LocalFloorTableOpsRequestV1,
    actorId: DomainId,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
    ownerId: DomainId = actorId,
): AuthorizationRequirement {
    val (revision, reason) = when (request) {
        is LocalFloorTableOpsRequestV1.SeatGuests -> (request.expectedRevision ?: Revision(0)) to "floor.table.seat"
        is LocalFloorTableOpsRequestV1.AssignSeat -> request.expectedRevision to "floor.seat.assign"
        is LocalFloorTableOpsRequestV1.SetPaymentLock -> request.expectedRevision to "floor.table.payment_lock"
        is LocalFloorTableOpsRequestV1.SplitCheck -> request.expectedRevision to "floor.check.split"
        is LocalFloorTableOpsRequestV1.MergeChecks -> request.expectedRevision to "floor.table.merge"
        is LocalFloorTableOpsRequestV1.ReleaseTable -> request.expectedRevision to "floor.table.release"
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.tableId, revision, semanticDigest, operationId, reason),
        owner = OwnerConstraint.OwnerPrivate(ownerId),
    )
}

internal fun floorTableOpsResources(tableId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> =
    setOf(
        RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, tableId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
    )

internal data class FloorFoodBefore(
    val key: AggregateKey,
    val revision: Revision,
    val schema: String,
    val digest: PayloadDigest,
    val envelope: FoodEnvelopeV1,
    val liveRow: StoredAggregate? = null,
    val originalRow: LocalCommerceOriginalRow? = null,
)

internal data class FloorTableBefore(
    val revision: Revision,
    val state: LocalFloorTableStateV1,
    val liveRow: StoredAggregate? = null,
    val originalRow: LocalCommerceOriginalRow? = null,
)

internal interface FloorTableOpsAccess {
    val scope: BranchScope
    suspend fun readTable(tableId: DomainId): FloorTableBefore?
    suspend fun findActiveTableHoldingCheck(orderId: DomainId): DomainId?
    /** Authoritative `sales.food.table.binding` table ID, if any; prevents split-brain seating. */
    suspend fun readAuthoritativeTableBinding(orderId: DomainId): DomainId? = null
    suspend fun readLegacyPr524CheckAssignment(orderId: DomainId): FloorCheckAssignmentBefore? = null
    suspend fun readFood(kind: String, id: DomainId): FloorFoodBefore?
    suspend fun readFoodCollectionStatus(collectionId: DomainId): FoodCollectionStatus? = null
    suspend fun readClaim(claim: ClaimKey): DomainId?
}

internal data class FloorPlannedWrite(
    val key: AggregateKey,
    val schema: String,
    val payload: StoredBytes,
    val beforeLive: StoredAggregate?,
    val beforeOriginal: LocalCommerceOriginalRow?,
)

internal sealed interface FloorTableOpsPlan {
    data class Apply(
        val table: LocalFloorTableStateV1,
        val writes: List<FloorPlannedWrite>,
        val claims: List<ClaimChange>,
        val resources: Set<RecoveryResourceKey>,
    ) : FloorTableOpsPlan {
        val resultBytes: StoredBytes get() = LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Recorded(table))
    }

    data class Reject(val reason: LocalFloorTableOpsRefusalV1) : FloorTableOpsPlan {
        val code: String get() = "sales.floor-table-ops.refused"
        val resultBytes: StoredBytes get() = LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Refused(reason))
    }
}

private fun floorSplitBatchId(operationId: OperationId, originalBatchId: DomainId): DomainId =
    foodId("floor-split-batch", "${operationId.value}/${originalBatchId.value}")

internal suspend fun floorRequiredOwnerId(
    request: LocalFloorTableOpsRequestV1,
    actorId: DomainId,
    observeTable: suspend (DomainId) -> LocalFloorTableStateV1?,
    observeOrder: suspend (DomainId) -> FoodBodyV1.Order?,
): DomainId {
    val table = observeTable(request.tableId)
    return when (request) {
        is LocalFloorTableOpsRequestV1.SeatGuests -> {
            val ord = observeOrder(request.orderId)
            when {
                ord != null && ord.ownerId != actorId -> ord.ownerId
                table != null && table.occupancy != LocalTableOccupancyStateV1.AVAILABLE && table.ownerActorId != actorId -> table.ownerActorId
                else -> actorId
            }
        }
        is LocalFloorTableOpsRequestV1.SplitCheck -> {
            val src = observeOrder(request.sourceOrderId)
            when {
                src != null && src.ownerId != actorId -> src.ownerId
                table != null && table.ownerActorId != actorId -> table.ownerActorId
                else -> actorId
            }
        }
        is LocalFloorTableOpsRequestV1.MergeChecks -> {
            val src = observeOrder(request.sourceOrderId)
            val tgt = observeOrder(request.targetOrderId)
            when {
                src != null && src.ownerId != actorId -> src.ownerId
                tgt != null && tgt.ownerId != actorId -> tgt.ownerId
                table != null && table.ownerActorId != actorId -> table.ownerActorId
                else -> actorId
            }
        }
        is LocalFloorTableOpsRequestV1.AssignSeat,
        is LocalFloorTableOpsRequestV1.SetPaymentLock,
        is LocalFloorTableOpsRequestV1.ReleaseTable -> {
            if (table != null && table.ownerActorId != actorId) table.ownerActorId else actorId
        }
    }
}

/**
 * Resolves the required owner for retained-result RPC lookup. Once a table is released and
 * re-seated by a different employee, the live table's current owner belongs to a later seating
 * and must not block the original actor from acknowledging their own prior check operation.
 * Cross-owner check operations still require ANY_OWNER via the referenced check owner(s).
 */
internal suspend fun floorRetainedResultOwnerId(
    request: LocalFloorTableOpsRequestV1,
    actorId: DomainId,
    observeTable: suspend (DomainId) -> LocalFloorTableStateV1?,
    observeOrder: suspend (DomainId) -> FoodBodyV1.Order?,
): DomainId = when (request) {
    is LocalFloorTableOpsRequestV1.SeatGuests ->
        observeOrder(request.orderId)?.ownerId?.takeIf { it != actorId } ?: actorId
    is LocalFloorTableOpsRequestV1.AssignSeat ->
        observeOrder(request.orderId)?.ownerId?.takeIf { it != actorId } ?: actorId
    is LocalFloorTableOpsRequestV1.SetPaymentLock ->
        observeOrder(request.orderId)?.ownerId?.takeIf { it != actorId } ?: actorId
    is LocalFloorTableOpsRequestV1.SplitCheck ->
        observeOrder(request.sourceOrderId)?.ownerId?.takeIf { it != actorId } ?: actorId
    is LocalFloorTableOpsRequestV1.MergeChecks -> {
        val src = observeOrder(request.sourceOrderId)
        val tgt = observeOrder(request.targetOrderId)
        when {
            src != null && src.ownerId != actorId -> src.ownerId
            tgt != null && tgt.ownerId != actorId -> tgt.ownerId
            else -> actorId
        }
    }
    is LocalFloorTableOpsRequestV1.ReleaseTable -> {
        val table = observeTable(request.tableId)
        if (table != null && table.revision == request.expectedRevision.next() && table.ownerActorId != actorId) {
            table.ownerActorId
        } else {
            actorId
        }
    }
}

private fun floorAuthResource(actorId: DomainId): RecoveryResourceKey =
    RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId)

private fun foodWritePlan(
    scope: BranchScope,
    operationId: OperationId,
    kind: String,
    id: DomainId,
    body: FoodBodyV1,
    before: FloorFoodBefore?,
    schema: String = foodStockSchema(kind),
): FloorPlannedWrite {
    val rev = before?.revision?.next() ?: Revision(1)
    val env = FoodEnvelopeV1(scope, kind, id, rev, operationId, body)
    val bytes = foodStoredEnvelopeBytes(env, schema)
    return FloorPlannedWrite(
        key = LocalFoodProfileV1.key(kind, id),
        schema = schema,
        payload = bytes,
        beforeLive = before?.liveRow,
        beforeOriginal = before?.originalRow,
    )
}

private fun tableWritePlan(
    scope: BranchScope,
    next: LocalFloorTableStateV1,
    before: FloorTableBefore?,
): FloorPlannedWrite = FloorPlannedWrite(
    key = LocalFloorTableOpsCodec.key(next.tableId),
    schema = LocalFloorTableOpsCodec.SCHEMA,
    payload = localSalesEncode(FloorTableOpsRecordV1(LocalSalesScope.from(scope), next), FloorTableOpsRecordV1.serializer(), 32_768),
    beforeLive = before?.liveRow,
    beforeOriginal = before?.originalRow,
)

private fun legacyPr524CheckAssignmentWritePlan(
    scope: BranchScope,
    orderId: DomainId,
    tableId: DomainId?,
    before: FloorCheckAssignmentBefore?,
): FloorPlannedWrite = FloorPlannedWrite(
    key = LocalFloorTableOpsCodec.legacyPr524CheckAssignmentKey(orderId),
    schema = LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_SCHEMA,
    payload = localSalesEncode(
        FloorCheckAssignmentRecordV1(LocalSalesScope.from(scope), orderId, tableId),
        FloorCheckAssignmentRecordV1.serializer(),
        1_024,
    ),
    beforeLive = before?.liveRow,
    beforeOriginal = before?.originalRow,
)

private fun portionSelection(body: FoodBodyV1): LocalFoodPortionSelectionV1 = when (body) {
    is FoodBodyV1.Portion -> body.selection
    is FoodBodyV1.QuotedPortion -> body.selection
    else -> error("food.floor.portion_required")
}

private fun portionQuotationId(portionRow: FloorFoodBefore): DomainId? = when (val body = portionRow.envelope.body) {
    is FoodBodyV1.QuotedPortion -> body.quotationId
    is FoodBodyV1.Portion -> LocalFoodQuotationProfileV1.quotationId(portionRow.envelope.id, body.recipe.publicationId)
    else -> null
}

private fun isActiveStationPortion(body: FoodBodyV1): Boolean {
    val portion = body as? FoodBodyV1.Portion ?: return false
    val prep = portion.preparation
    return prep.tasks.isNotEmpty() &&
        prep.fulfillment == FoodFulfillmentStatus.NOT_HANDED_OVER &&
        prep.status !in setOf(FoodPreparationStatus.CANCELLED_BEFORE_START, FoodPreparationStatus.WASTE_AFTER_START)
}

private fun isSupportedMovablePortion(body: FoodBodyV1): Boolean = when (body) {
    is FoodBodyV1.QuotedPortion -> true
    is FoodBodyV1.Portion -> body.originalIssue == null &&
        body.financialCollectionId == null &&
        body.preparation.tasks.none { it.cancellationConfirmationId != null }
    else -> false
}

private suspend fun planMovedStationIndexes(
    access: FloorTableOpsAccess,
    scope: BranchScope,
    operationId: OperationId,
    movedPortions: List<FloorFoodBefore>,
    targetOrderId: DomainId,
    writes: MutableList<FloorPlannedWrite>,
    resources: MutableSet<RecoveryResourceKey>,
) {
    val movedPortionIdsByStation = linkedMapOf<DomainId, MutableSet<DomainId>>()
    for (pRow in movedPortions) {
        if (!isActiveStationPortion(pRow.envelope.body)) continue
        val portion = pRow.envelope.body as FoodBodyV1.Portion
        for (task in portion.preparation.tasks) {
            movedPortionIdsByStation.getOrPut(task.stationId) { linkedSetOf() } += pRow.envelope.id
        }
    }
    for ((stationId, movedIds) in movedPortionIdsByStation) {
        val stationRow = access.readFood(LocalFoodProfileV1.STATION_INDEX, stationId) ?: continue
        val stationBody = stationRow.envelope.body as FoodBodyV1.StationIndex
        val updatedTasks = stationBody.tasks.map { loc ->
            if (loc.portionId in movedIds) loc.copy(orderId = targetOrderId) else loc
        }
        writes += foodWritePlan(scope, operationId, LocalFoodProfileV1.STATION_INDEX, stationId, FoodBodyV1.StationIndex(updatedTasks), stationRow)
        resources += orderResource(stationId)
    }
}

internal suspend fun planFloorTableOps(
    access: FloorTableOpsAccess,
    actorId: DomainId,
    operationId: OperationId,
    request: LocalFloorTableOpsRequestV1,
    recordedAt: UtcInstant,
    replay: FloorReplayCompatibility = FloorReplayCompatibility(),
): FloorTableOpsPlan {
    val scope = access.scope
    val current = access.readTable(request.tableId)
    val baseResources = floorTableOpsResources(request.tableId, actorId)
    fun refuse(reason: LocalFloorTableOpsRefusalV1): FloorTableOpsPlan.Reject = FloorTableOpsPlan.Reject(reason)

    return when (request) {
        is LocalFloorTableOpsRequestV1.SeatGuests -> {
            if (request.channel != LocalSalesChannel.DINE_IN) return refuse(LocalFloorTableOpsRefusalV1.CHANNEL_NOT_DINE_IN)
            if (replay.legacyPre522OptionalOrder) {
                // Historical replay ONLY for pre-#522 (4d008b2369dd) SeatGuests commits/rejections,
                // where SeatGuests observed the optional Food order and could commit a table check
                // without an existing Food order (emitting no orderResource when order was absent).
                val existingOrder = access.readFood(LocalFoodProfileV1.ORDER, request.orderId)
                val extraResources = linkedSetOf<RecoveryResourceKey>()
                if (existingOrder != null) {
                    if (existingOrder.schema in setOf(LocalFoodDraftProfileV1.ORDER_SCHEMA, LocalFoodMergedProfileV1.ORDER_SCHEMA)) {
                        return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
                    }
                    val orderBody = existingOrder.envelope.body as FoodBodyV1.Order
                    if (orderBody.closedByOperationId != null) return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
                    if (orderBody.service.channel != LocalSalesChannel.DINE_IN) return refuse(LocalFloorTableOpsRefusalV1.CHANNEL_NOT_DINE_IN)
                    if (!request.portionIds.all { it in orderBody.portionIds }) return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
                    extraResources += orderResource(request.orderId)
                }
                val checkRec = LocalTableCheckRecordV1(request.orderId, request.currency, request.channel, request.portionIds, request.seats, false)
                return if (current == null) {
                    if (request.expectedRevision != null) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
                    val created = LocalFloorTableStateV1(
                        tableId = request.tableId,
                        revision = Revision(0),
                        floorId = request.floorId,
                        occupancy = LocalTableOccupancyStateV1.SEATED,
                        guestCount = request.guestCount,
                        checks = listOf(checkRec),
                        ownerActorId = actorId,
                        lastUpdatedAt = recordedAt,
                    )
                    FloorTableOpsPlan.Apply(
                        table = created,
                        writes = listOf(tableWritePlan(scope, created, null)),
                        claims = listOf(ClaimChange.Acquire(LocalFloorTableOpsCodec.idClaim(created.tableId), created.tableId)),
                        resources = baseResources + extraResources,
                    )
                } else {
                    val st = current.state
                    when {
                        request.expectedRevision != st.revision -> refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
                        st.occupancy == LocalTableOccupancyStateV1.SEATED -> refuse(LocalFloorTableOpsRefusalV1.TABLE_ALREADY_SEATED)
                        else -> {
                            val next = st.copy(
                                revision = st.revision.next(),
                                floorId = request.floorId,
                                occupancy = LocalTableOccupancyStateV1.SEATED,
                                guestCount = request.guestCount,
                                checks = listOf(checkRec),
                                ownerActorId = actorId,
                                lastUpdatedAt = recordedAt,
                            )
                            FloorTableOpsPlan.Apply(
                                table = next,
                                writes = listOf(tableWritePlan(scope, next, current)),
                                claims = emptyList(),
                                resources = baseResources + extraResources,
                            )
                        }
                    }
                }
            }
            if (current == null) {
                if (request.expectedRevision != null) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            } else {
                val st = current.state
                if (request.expectedRevision != st.revision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
                if (st.occupancy == LocalTableOccupancyStateV1.SEATED) return refuse(LocalFloorTableOpsRefusalV1.TABLE_ALREADY_SEATED)
            }
            val existingOrder = access.readFood(LocalFoodProfileV1.ORDER, request.orderId)
                ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (existingOrder.schema == LocalFoodMergedProfileV1.ORDER_SCHEMA) {
                return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            }
            val orderBody = existingOrder.envelope.body as FoodBodyV1.Order
            if (orderBody.closedByOperationId != null) return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (orderBody.service.channel != LocalSalesChannel.DINE_IN) return refuse(LocalFloorTableOpsRefusalV1.CHANNEL_NOT_DINE_IN)
            if (orderBody.originalQuotedTotal.currency != request.currency) return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            val legacyAssignment = if (replay.legacyPr524CheckAssignment) {
                access.readLegacyPr524CheckAssignment(request.orderId).also { existing ->
                    if (existing != null && existing.state.tableId != null) {
                        return refuse(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED)
                    }
                }
            } else if (!replay.legacyPartialTableProjection) {
                // Enforce one active table per check against BOTH authoritative floor table rows
                // AND `sales.food.table.binding` so seating can never create split-brain dual state.
                if (!replay.legacySkipTableBindingCheck) {
                    val boundTable = access.readAuthoritativeTableBinding(request.orderId)
                    if (boundTable != null && boundTable != request.tableId) {
                        return refuse(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED)
                    }
                }
                if (access.findActiveTableHoldingCheck(request.orderId) != null) {
                    return refuse(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED)
                }
                null
            } else {
                null
            }
            // Any explicitly supplied portion IDs must exist on the order; empty open DINE_IN draft
            // checks (portionIds.isEmpty()) may be seated while SplitCheck stays guarded on >= 2 portions.
            if (!request.portionIds.all { it in orderBody.portionIds }) {
                return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
            }
            val resolvedPortions = if (replay.legacyPartialTableProjection) {
                request.portionIds
            } else {
                orderBody.portionIds
            }
            if (!request.seats.all { s -> s.portionIds.all { it in resolvedPortions } }) {
                return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
            }
            val extraResources = setOf(orderResource(request.orderId))
            val checkRec = LocalTableCheckRecordV1(request.orderId, request.currency, request.channel, resolvedPortions, request.seats, false)
            val legacyWrites = if (replay.legacyPr524CheckAssignment) {
                listOf(legacyPr524CheckAssignmentWritePlan(scope, request.orderId, request.tableId, legacyAssignment))
            } else emptyList()
            val legacyClaims = if (replay.legacyPr524CheckAssignment && legacyAssignment == null) {
                listOf(ClaimChange.Acquire(LocalFloorTableOpsCodec.legacyPr524CheckAssignmentClaim(request.orderId), request.orderId))
            } else emptyList()
            if (current == null) {
                val created = LocalFloorTableStateV1(
                    tableId = request.tableId,
                    revision = Revision(0),
                    floorId = request.floorId,
                    occupancy = LocalTableOccupancyStateV1.SEATED,
                    guestCount = request.guestCount,
                    checks = listOf(checkRec),
                    ownerActorId = actorId,
                    lastUpdatedAt = recordedAt,
                )
                FloorTableOpsPlan.Apply(
                    table = created,
                    writes = listOf(tableWritePlan(scope, created, null)) + legacyWrites,
                    claims = listOf(ClaimChange.Acquire(LocalFloorTableOpsCodec.idClaim(created.tableId), created.tableId)) + legacyClaims,
                    resources = baseResources + extraResources,
                )
            } else {
                val st = current.state
                val next = st.copy(
                    revision = st.revision.next(),
                    floorId = request.floorId,
                    occupancy = LocalTableOccupancyStateV1.SEATED,
                    guestCount = request.guestCount,
                    checks = listOf(checkRec),
                    ownerActorId = actorId,
                    lastUpdatedAt = recordedAt,
                )
                FloorTableOpsPlan.Apply(
                    table = next,
                    writes = listOf(tableWritePlan(scope, next, current)) + legacyWrites,
                    claims = legacyClaims,
                    resources = baseResources + extraResources,
                )
            }
        }
        is LocalFloorTableOpsRequestV1.AssignSeat -> {
            val st = current?.state ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val chk = st.checks.singleOrNull { it.orderId == request.orderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (chk.paymentLocked) return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            val (livePortions, extra) = if (replay.legacySkipOrderLockCheck) {
                if (request.portionId in chk.portionIds) {
                    chk.portionIds to emptySet()
                } else if (replay.legacyPartialTableProjection) {
                    return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
                } else {
                    val orderRow = access.readFood(LocalFoodProfileV1.ORDER, request.orderId)
                    val orderBody = orderRow?.envelope?.body as? FoodBodyV1.Order
                    if (orderBody == null || orderBody.closedByOperationId != null || request.portionId !in orderBody.portionIds) {
                        return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
                    }
                    orderBody.portionIds to setOf(orderResource(request.orderId))
                }
            } else {
                val orderRow = access.readFood(LocalFoodProfileV1.ORDER, request.orderId)
                val orderBody = orderRow?.envelope?.body as? FoodBodyV1.Order
                if (orderBody != null && orderBody.financialCollectionId != null && orderBody.closedByOperationId == null) {
                    return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
                }
                val hydrated = if (orderBody != null && orderBody.closedByOperationId == null) orderBody.portionIds else chk.portionIds
                if (request.portionId !in hydrated) return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
                hydrated to (if (orderRow != null) setOf(orderResource(request.orderId)) else emptySet())
            }
            val stripped = chk.seats.map { s -> s.copy(portionIds = s.portionIds.filterNot { it == request.portionId }) }
            val existingSeat = stripped.singleOrNull { it.seatNumber == request.seatNumber }
            val nextSeats = if (existingSeat != null) {
                stripped.map { s -> if (s.seatNumber == request.seatNumber) s.copy(guestLabel = request.guestLabel, portionIds = s.portionIds + request.portionId) else s }
            } else {
                (stripped + LocalTableSeatEntryV1(request.seatNumber, request.guestLabel, listOf(request.portionId))).sortedBy { it.seatNumber }
            }
            val next = st.copy(
                revision = st.revision.next(),
                checks = st.checks.map { if (it.orderId == chk.orderId) it.copy(portionIds = livePortions, seats = nextSeats) else it },
                lastUpdatedAt = recordedAt,
            )
            FloorTableOpsPlan.Apply(next, listOf(tableWritePlan(scope, next, current)), emptyList(), baseResources + extra)
        }
        is LocalFloorTableOpsRequestV1.SetPaymentLock -> {
            val st = current?.state ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val chk = st.checks.singleOrNull { it.orderId == request.orderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            val extra = if (replay.legacySkipOrderLockCheck) {
                emptySet()
            } else {
                val orderRow = access.readFood(LocalFoodProfileV1.ORDER, request.orderId)
                val orderBody = orderRow?.envelope?.body as? FoodBodyV1.Order
                if (orderBody != null && orderBody.financialCollectionId != null && orderBody.closedByOperationId == null) {
                    val colStatus = access.readFoodCollectionStatus(orderBody.financialCollectionId)
                    if (colStatus != FoodCollectionStatus.FINALIZED_PAID || request.locked) {
                        return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
                    }
                }
                if (orderRow != null) setOf(orderResource(request.orderId)) else emptySet()
            }
            val next = st.copy(
                revision = st.revision.next(),
                checks = st.checks.map { if (it.orderId == chk.orderId) it.copy(paymentLocked = request.locked) else it },
                lastUpdatedAt = recordedAt,
            )
            FloorTableOpsPlan.Apply(next, listOf(tableWritePlan(scope, next, current)), emptyList(), baseResources + extra)
        }
        is LocalFloorTableOpsRequestV1.SplitCheck -> {
            val st = current?.state ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val src = st.checks.singleOrNull { it.orderId == request.sourceOrderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (st.checks.any { it.orderId == request.targetOrderId }) return refuse(LocalFloorTableOpsRefusalV1.TARGET_CHECK_ALREADY_EXISTS)
            if (src.paymentLocked) return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            val moveSet = request.movePortionIds.toSet()
            if (replay.legacyPartialTableProjection) {
                if (!request.movePortionIds.all { it in src.portionIds }) {
                    return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
                }
                if (src.portionIds.filterNot { it in moveSet }.isEmpty()) {
                    return refuse(LocalFloorTableOpsRefusalV1.CANNOT_LEAVE_EMPTY_SOURCE)
                }
            }

            // Authoritative payable food order validation — validate against the live Food order portions
            // so portions added after seating are always splittable and projection-only splits never occur!
            val existingTarget = access.readFood(LocalFoodProfileV1.ORDER, request.targetOrderId)
            if (existingTarget != null) return refuse(LocalFloorTableOpsRefusalV1.TARGET_CHECK_ALREADY_EXISTS)
            val legacyTargetAssignment = if (replay.legacyPr524CheckAssignment) {
                access.readLegacyPr524CheckAssignment(request.targetOrderId).also { existing ->
                    if (existing != null && existing.state.tableId != null) {
                        return refuse(LocalFloorTableOpsRefusalV1.TARGET_CHECK_ALREADY_EXISTS)
                    }
                }
            } else null
            val sourceOrderRow = access.readFood(LocalFoodProfileV1.ORDER, request.sourceOrderId)
                ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (sourceOrderRow.schema in setOf(LocalFoodDraftProfileV1.ORDER_SCHEMA, LocalFoodMergedProfileV1.ORDER_SCHEMA)) {
                return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            }
            val sourceOrder = sourceOrderRow.envelope.body as FoodBodyV1.Order
            if (sourceOrder.closedByOperationId != null) return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (sourceOrder.financialCollectionId != null) return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            if (sourceOrder.handoff != null) return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            if (sourceOrder.service.channel != LocalSalesChannel.DINE_IN) return refuse(LocalFloorTableOpsRefusalV1.CHANNEL_NOT_DINE_IN)
            if (!request.movePortionIds.all { it in sourceOrder.portionIds }) return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
            val remainingOrderPortions = sourceOrder.portionIds.filterNot { it in moveSet }
            val movedOrderPortions = sourceOrder.portionIds.filter { it in moveSet }
            if (remainingOrderPortions.isEmpty() || movedOrderPortions.isEmpty()) {
                return refuse(LocalFloorTableOpsRefusalV1.CANNOT_LEAVE_EMPTY_SOURCE)
            }
            val ownerIndexRow = access.readFood(LocalFoodProfileV1.OWNER_INDEX, sourceOrder.ownerId)
                ?: return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            val ownerIndex = ownerIndexRow.envelope.body as FoodBodyV1.OwnerIndex
            if (request.sourceOrderId !in ownerIndex.orderIds || request.targetOrderId in ownerIndex.orderIds ||
                ownerIndex.orderIds.size >= LocalFoodProfileV1.MAX_ACTIVE_INDEX
            ) {
                return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            }

            val portionsById = linkedMapOf<DomainId, FloorFoodBefore>()
            for (pid in sourceOrder.portionIds) {
                val pRow = access.readFood(LocalFoodProfileV1.PORTION, pid) ?: return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
                if (!isSupportedMovablePortion(pRow.envelope.body)) return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                portionsById[pid] = pRow
            }
            val batchesById = linkedMapOf<DomainId, FloorFoodBefore>()
            for (bid in sourceOrder.batchIds) {
                val bRow = access.readFood(LocalFoodProfileV1.PRICE_BATCH, bid) ?: return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                batchesById[bid] = bRow
            }

            val writes = mutableListOf<FloorPlannedWrite>()
            val claims = mutableListOf<ClaimChange>()
            val resources = linkedSetOf<RecoveryResourceKey>().apply {
                addAll(baseResources)
                add(orderResource(request.sourceOrderId))
                add(orderResource(request.targetOrderId))
                add(orderResource(sourceOrder.ownerId))
                add(floorAuthResource(sourceOrder.ownerId))
            }

            val sourceBatchIds = mutableListOf<DomainId>()
            val targetBatchIds = mutableListOf<DomainId>()
            val sourceCurrency = sourceOrder.originalQuotedTotal.currency
            var sourceTotal = Money(sourceCurrency, 0L)
            var targetTotal = Money(sourceCurrency, 0L)

            for (bid in sourceOrder.batchIds) {
                val batchRow = batchesById.getValue(bid)
                val batchBody = batchRow.envelope.body as FoodBodyV1.PriceBatch
                val quote = StoredPricingSnapshotCodec.decode(batchBody.quote)
                val memberIds = quote.lines.map { it.portionId }
                val keptIds = memberIds.filterNot { it in moveSet }
                val movedIds = memberIds.filter { it in moveSet }
                resources += orderResource(bid)

                if (movedIds.isEmpty()) {
                    sourceBatchIds += bid
                    sourceTotal += quote.payable
                    continue
                }

                // Read any RecipeQuotation sidecars for every member of this affected batch.
                val quotationsByPortion = linkedMapOf<DomainId, FloorFoodBefore>()
                for (pid in memberIds) {
                    val pRow = portionsById.getValue(pid)
                    val qid = portionQuotationId(pRow)
                    if (qid != null) {
                        val qRow = access.readFood(FoodQuotationStorageV1.RECIPE_QUOTATION, qid)
                        if (qRow != null) {
                            quotationsByPortion[pid] = qRow
                            resources += orderResource(qid)
                        }
                    }
                }
                val hasQuotations = quotationsByPortion.size == memberIds.size
                if (quotationsByPortion.isNotEmpty() && !hasQuotations) {
                    return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                }

                if (keptIds.isEmpty()) {
                    // Whole batch moves intact to targetOrderId (zero repricing!).
                    writes += foodWritePlan(
                        scope, operationId, LocalFoodProfileV1.PRICE_BATCH, bid,
                        batchBody.copy(
                            orderId = request.targetOrderId,
                            floorSplitQuotedOrigin = hasQuotations,
                            floorReassignmentCount = (batchBody.floorReassignmentCount ?: 0) + 1,
                        ),
                        batchRow,
                    )
                    for (pid in movedIds) {
                        val pRow = portionsById.getValue(pid)
                        val updatedPortion = when (val b = pRow.envelope.body) {
                            is FoodBodyV1.Portion -> b.copy(
                                orderId = request.targetOrderId,
                                floorReassignmentCount = (b.floorReassignmentCount ?: 0) + 1,
                            )
                            is FoodBodyV1.QuotedPortion -> b.copy(
                                orderId = request.targetOrderId,
                                floorReassignmentCount = (b.floorReassignmentCount ?: 0) + 1,
                            )
                            else -> return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                        }
                        writes += foodWritePlan(scope, operationId, LocalFoodProfileV1.PORTION, pid, updatedPortion, pRow, pRow.schema)
                        resources += orderResource(pid)
                        quotationsByPortion[pid]?.let { qRow ->
                            val qBody = qRow.envelope.body as FoodBodyV1.RecipeQuotation
                            writes += foodWritePlan(
                                scope, operationId, FoodQuotationStorageV1.RECIPE_QUOTATION, qRow.envelope.id,
                                qBody.copy(
                                    orderId = request.targetOrderId,
                                    floorReassignmentCount = (qBody.floorReassignmentCount ?: 0) + 1,
                                ),
                                qRow, FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA,
                            )
                        }
                    }
                    targetBatchIds += bid
                    targetTotal += quote.payable
                } else {
                    // Split batch into kept (on sourceOrderId) and moved (fresh targetBatchId on targetOrderId).
                    val batchMoveSet = movedIds.toSet()
                    val keptLineIds = quote.lines.filter { it.portionId !in batchMoveSet }.map { it.lineId }.toSet()
                    val movedLineIds = quote.lines.filter { it.portionId in batchMoveSet }.map { it.lineId }.toSet()
                    if ((keptLineIds intersect movedLineIds).isNotEmpty()) {
                        return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                    }
                    val keptSelections = keptIds.map { portionSelection(portionsById.getValue(it).envelope.body) }
                    val movedSelections = movedIds.map { portionSelection(portionsById.getValue(it).envelope.body) }
                    if (runCatching { LocalFoodSelectionGroups.group(keptSelections); LocalFoodSelectionGroups.group(movedSelections) }.isFailure) {
                        return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                    }
                    val movedBatchId = floorSplitBatchId(operationId, bid)
                    if (access.readFood(LocalFoodProfileV1.PRICE_BATCH, movedBatchId) != null) {
                        return refuse(LocalFloorTableOpsRefusalV1.TARGET_CHECK_ALREADY_EXISTS)
                    }
                    val splitPair = StoredPricingSnapshotCodec.splitByPortions(quote, batchMoveSet, movedBatchId)
                        ?: return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                    val (keptQuote, movedQuote) = splitPair
                    check(keptQuote.payable + movedQuote.payable == quote.payable)
                    val keptSources = batchBody.sources.filterNot { it.portionId in batchMoveSet }
                    val movedSources = batchBody.sources.filter { it.portionId in batchMoveSet }

                    writes += foodWritePlan(
                        scope, operationId, LocalFoodProfileV1.PRICE_BATCH, bid,
                        FoodBodyV1.PriceBatch(
                            request.sourceOrderId,
                            StoredPricingSnapshotCodec.encode(keptQuote),
                            keptSources,
                            hasQuotations,
                            floorReassignmentCount = (batchBody.floorReassignmentCount ?: 0) + 1,
                        ),
                        batchRow,
                    )
                    writes += foodWritePlan(
                        scope, operationId, LocalFoodProfileV1.PRICE_BATCH, movedBatchId,
                        FoodBodyV1.PriceBatch(request.targetOrderId, StoredPricingSnapshotCodec.encode(movedQuote), movedSources, hasQuotations),
                        null,
                    )
                    claims += ClaimChange.Acquire(LocalFoodProfileV1.claim(LocalFoodProfileV1.PRICE_BATCH, movedBatchId), movedBatchId)
                    resources += orderResource(movedBatchId)

                    // Update kept QuotedPortion + RecipeQuotation so operationId stays aligned with the split batch.
                    for (pid in keptIds) {
                        val pRow = portionsById.getValue(pid)
                        if (hasQuotations) {
                            quotationsByPortion.getValue(pid).let { qRow ->
                                val qBody = qRow.envelope.body as FoodBodyV1.RecipeQuotation
                                writes += foodWritePlan(
                                    scope, operationId, FoodQuotationStorageV1.RECIPE_QUOTATION, qRow.envelope.id,
                                    qBody.copy(
                                        orderId = request.sourceOrderId,
                                        priceBatchId = bid,
                                        floorReassignmentCount = (qBody.floorReassignmentCount ?: 0) + 1,
                                    ),
                                    qRow, FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA,
                                )
                            }
                            if (pRow.envelope.body is FoodBodyV1.QuotedPortion) {
                                writes += foodWritePlan(
                                    scope, operationId, LocalFoodProfileV1.PORTION, pid,
                                    pRow.envelope.body.copy(
                                        floorReassignmentCount = (pRow.envelope.body.floorReassignmentCount ?: 0) + 1,
                                    ),
                                    pRow, pRow.schema,
                                )
                                resources += orderResource(pid)
                            }
                        }
                    }
                    for (pid in movedIds) {
                        val pRow = portionsById.getValue(pid)
                        val updatedPortion = when (val b = pRow.envelope.body) {
                            is FoodBodyV1.Portion -> b.copy(
                                orderId = request.targetOrderId,
                                priceBatchId = movedBatchId,
                                floorReassignmentCount = (b.floorReassignmentCount ?: 0) + 1,
                            )
                            is FoodBodyV1.QuotedPortion -> b.copy(
                                orderId = request.targetOrderId,
                                priceBatchId = movedBatchId,
                                floorReassignmentCount = (b.floorReassignmentCount ?: 0) + 1,
                            )
                            else -> return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                        }
                        writes += foodWritePlan(scope, operationId, LocalFoodProfileV1.PORTION, pid, updatedPortion, pRow, pRow.schema)
                        resources += orderResource(pid)
                        quotationsByPortion[pid]?.let { qRow ->
                            val qBody = qRow.envelope.body as FoodBodyV1.RecipeQuotation
                            writes += foodWritePlan(
                                scope, operationId, FoodQuotationStorageV1.RECIPE_QUOTATION, qRow.envelope.id,
                                qBody.copy(
                                    orderId = request.targetOrderId,
                                    priceBatchId = movedBatchId,
                                    floorReassignmentCount = (qBody.floorReassignmentCount ?: 0) + 1,
                                ),
                                qRow, FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA,
                            )
                        }
                    }
                    sourceBatchIds += bid
                    targetBatchIds += movedBatchId
                    sourceTotal += keptQuote.payable
                    targetTotal += movedQuote.payable
                }
            }
            check(sourceTotal + targetTotal == sourceOrder.originalQuotedTotal)

            // Update StationIndex locators for any already-sent moved portions.
            planMovedStationIndexes(
                access, scope, operationId, movedOrderPortions.map { portionsById.getValue(it) },
                request.targetOrderId, writes, resources,
            )

            // Write updated source order, brand-new payable target order, owner index, and floor table atomically.
            writes += foodWritePlan(
                scope, operationId, LocalFoodProfileV1.ORDER, request.sourceOrderId,
                sourceOrder.copy(portionIds = remainingOrderPortions, batchIds = sourceBatchIds, originalQuotedTotal = sourceTotal),
                sourceOrderRow,
            )
            val newTargetOrder = FoodBodyV1.Order(
                creatorId = sourceOrder.creatorId,
                ownerId = sourceOrder.ownerId,
                activity = sourceOrder.activity,
                service = sourceOrder.service,
                portionIds = movedOrderPortions,
                batchIds = targetBatchIds,
                originalQuotedTotal = targetTotal,
                handoff = null,
                financialCollectionId = null,
                closedByOperationId = null,
                deliveryDetails = null,
            )
            writes += foodWritePlan(scope, operationId, LocalFoodProfileV1.ORDER, request.targetOrderId, newTargetOrder, null)
            claims += ClaimChange.Acquire(LocalFoodProfileV1.claim(LocalFoodProfileV1.ORDER, request.targetOrderId), request.targetOrderId)
            writes += foodWritePlan(
                scope, operationId, LocalFoodProfileV1.OWNER_INDEX, sourceOrder.ownerId,
                FoodBodyV1.OwnerIndex(ownerIndex.orderIds + request.targetOrderId), ownerIndexRow,
            )

            val srcSeats = src.seats.mapNotNull { s ->
                val kept = s.portionIds.filterNot { it in moveSet }
                if (kept.isEmpty()) null else s.copy(portionIds = kept)
            }
            val tgtSeats = src.seats.mapNotNull { s ->
                val moved = s.portionIds.filter { it in moveSet }
                if (moved.isEmpty()) null else s.copy(portionIds = moved)
            }
            val (updatedSrcPortions, newTgtPortions) = if (replay.legacyPartialTableProjection) {
                if (!request.movePortionIds.all { it in src.portionIds }) {
                    return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
                }
                val remainingTablePortions = src.portionIds.filterNot { it in moveSet }
                if (remainingTablePortions.isEmpty()) {
                    return refuse(LocalFloorTableOpsRefusalV1.CANNOT_LEAVE_EMPTY_SOURCE)
                }
                remainingTablePortions to request.movePortionIds
            } else {
                remainingOrderPortions to movedOrderPortions
            }
            val updatedSrc = src.copy(portionIds = updatedSrcPortions, seats = srcSeats)
            val newTgt = LocalTableCheckRecordV1(request.targetOrderId, src.currency, src.channel, newTgtPortions, tgtSeats, false)
            val next = st.copy(
                revision = st.revision.next(),
                checks = st.checks.map { if (it.orderId == src.orderId) updatedSrc else it } + newTgt,
                lastUpdatedAt = recordedAt,
            )
            writes += tableWritePlan(scope, next, current)
            if (replay.legacyPr524CheckAssignment) {
                writes += legacyPr524CheckAssignmentWritePlan(scope, request.targetOrderId, request.tableId, legacyTargetAssignment)
                if (legacyTargetAssignment == null) {
                    claims += ClaimChange.Acquire(LocalFloorTableOpsCodec.legacyPr524CheckAssignmentClaim(request.targetOrderId), request.targetOrderId)
                }
            }
            FloorTableOpsPlan.Apply(next, writes, claims, resources)
        }
        is LocalFloorTableOpsRequestV1.MergeChecks -> {
            val st = current?.state ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val src = st.checks.singleOrNull { it.orderId == request.sourceOrderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            val tgt = st.checks.singleOrNull { it.orderId == request.targetOrderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (src.paymentLocked || tgt.paymentLocked) return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            if (src.currency != tgt.currency || src.channel != tgt.channel) return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)

            // Authoritative payable food order join for BOTH source and target checks!
            val sourceOrderRow = access.readFood(LocalFoodProfileV1.ORDER, request.sourceOrderId)
                ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            val targetOrderRow = access.readFood(LocalFoodProfileV1.ORDER, request.targetOrderId)
                ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (sourceOrderRow.schema in setOf(LocalFoodDraftProfileV1.ORDER_SCHEMA, LocalFoodMergedProfileV1.ORDER_SCHEMA) ||
                targetOrderRow.schema in setOf(LocalFoodDraftProfileV1.ORDER_SCHEMA, LocalFoodMergedProfileV1.ORDER_SCHEMA)
            ) {
                return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            }
            val sourceOrder = sourceOrderRow.envelope.body as FoodBodyV1.Order
            val targetOrder = targetOrderRow.envelope.body as FoodBodyV1.Order
            if (sourceOrder.closedByOperationId != null || targetOrder.closedByOperationId != null) {
                return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            }
            if (sourceOrder.financialCollectionId != null || targetOrder.financialCollectionId != null) {
                return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            }
            if (sourceOrder.handoff != null || targetOrder.handoff != null) {
                return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            }
            if (sourceOrder.activity != targetOrder.activity ||
                sourceOrder.service.channel != LocalSalesChannel.DINE_IN ||
                targetOrder.service.channel != LocalSalesChannel.DINE_IN ||
                sourceOrder.originalQuotedTotal.currency != targetOrder.originalQuotedTotal.currency ||
                (sourceOrder.portionIds.toSet() intersect targetOrder.portionIds.toSet()).isNotEmpty() ||
                (sourceOrder.batchIds.toSet() intersect targetOrder.batchIds.toSet()).isNotEmpty() ||
                sourceOrder.portionIds.size + targetOrder.portionIds.size > LocalFoodProfileV1.MAX_ORDER_PORTIONS ||
                sourceOrder.batchIds.size + targetOrder.batchIds.size > LocalFoodProfileV1.MAX_ORDER_PORTIONS
            ) {
                return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            }

            val sourceOwnerIndexRow = access.readFood(LocalFoodProfileV1.OWNER_INDEX, sourceOrder.ownerId)
                ?: return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            val sourceOwnerIndex = sourceOwnerIndexRow.envelope.body as FoodBodyV1.OwnerIndex
            if (request.sourceOrderId !in sourceOwnerIndex.orderIds) {
                return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            }

            val sourcePortions = linkedMapOf<DomainId, FloorFoodBefore>()
            for (pid in sourceOrder.portionIds) {
                val pRow = access.readFood(LocalFoodProfileV1.PORTION, pid) ?: return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
                if (!isSupportedMovablePortion(pRow.envelope.body)) return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                sourcePortions[pid] = pRow
            }
            val sourceBatches = linkedMapOf<DomainId, FloorFoodBefore>()
            for (bid in sourceOrder.batchIds) {
                val bRow = access.readFood(LocalFoodProfileV1.PRICE_BATCH, bid) ?: return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                sourceBatches[bid] = bRow
            }

            val writes = mutableListOf<FloorPlannedWrite>()
            val resources = linkedSetOf<RecoveryResourceKey>().apply {
                addAll(baseResources)
                add(orderResource(request.sourceOrderId))
                add(orderResource(request.targetOrderId))
                add(orderResource(sourceOrder.ownerId))
                add(floorAuthResource(sourceOrder.ownerId))
                add(orderResource(targetOrder.ownerId))
                add(floorAuthResource(targetOrder.ownerId))
            }

            for (bid in sourceOrder.batchIds) {
                val batchRow = sourceBatches.getValue(bid)
                val batchBody = batchRow.envelope.body as FoodBodyV1.PriceBatch
                val quote = StoredPricingSnapshotCodec.decode(batchBody.quote)
                val memberIds = quote.lines.map { it.portionId }
                val quotationsByPortion = linkedMapOf<DomainId, FloorFoodBefore>()
                for (pid in memberIds) {
                    val pRow = sourcePortions.getValue(pid)
                    val qid = portionQuotationId(pRow)
                    if (qid != null) {
                        val qRow = access.readFood(FoodQuotationStorageV1.RECIPE_QUOTATION, qid)
                        if (qRow != null) {
                            quotationsByPortion[pid] = qRow
                            resources += orderResource(qid)
                        }
                    }
                }
                val hasQuotations = quotationsByPortion.size == memberIds.size
                if (quotationsByPortion.isNotEmpty() && !hasQuotations) {
                    return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                }
                writes += foodWritePlan(
                    scope, operationId, LocalFoodProfileV1.PRICE_BATCH, bid,
                    batchBody.copy(
                        orderId = request.targetOrderId,
                        floorSplitQuotedOrigin = hasQuotations,
                        floorReassignmentCount = (batchBody.floorReassignmentCount ?: 0) + 1,
                    ),
                    batchRow,
                )
                resources += orderResource(bid)
                for (pid in memberIds) {
                    val pRow = sourcePortions.getValue(pid)
                    val updatedPortion = when (val b = pRow.envelope.body) {
                        is FoodBodyV1.Portion -> b.copy(
                            orderId = request.targetOrderId,
                            floorReassignmentCount = (b.floorReassignmentCount ?: 0) + 1,
                        )
                        is FoodBodyV1.QuotedPortion -> b.copy(
                            orderId = request.targetOrderId,
                            floorReassignmentCount = (b.floorReassignmentCount ?: 0) + 1,
                        )
                        else -> return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                    }
                    writes += foodWritePlan(scope, operationId, LocalFoodProfileV1.PORTION, pid, updatedPortion, pRow, pRow.schema)
                    resources += orderResource(pid)
                    quotationsByPortion[pid]?.let { qRow ->
                        val qBody = qRow.envelope.body as FoodBodyV1.RecipeQuotation
                        writes += foodWritePlan(
                            scope, operationId, FoodQuotationStorageV1.RECIPE_QUOTATION, qRow.envelope.id,
                            qBody.copy(
                                orderId = request.targetOrderId,
                                floorReassignmentCount = (qBody.floorReassignmentCount ?: 0) + 1,
                            ),
                            qRow, FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA,
                        )
                    }
                }
            }

            // Update StationIndex locators for any already-sent portions moving from sourceOrder -> targetOrder.
            planMovedStationIndexes(
                access, scope, operationId, sourceOrder.portionIds.map { sourcePortions.getValue(it) },
                request.targetOrderId, writes, resources,
            )

            // Atomically close merged-out sourceOrder (LocalFoodMergedProfileV1.ORDER_SCHEMA) and grow targetOrder.
            writes += foodWritePlan(
                scope, operationId, LocalFoodProfileV1.ORDER, request.sourceOrderId,
                sourceOrder.copy(
                    portionIds = emptyList(),
                    batchIds = emptyList(),
                    originalQuotedTotal = Money(sourceOrder.originalQuotedTotal.currency, 0L),
                    closedByOperationId = operationId,
                ),
                sourceOrderRow,
                LocalFoodMergedProfileV1.ORDER_SCHEMA,
            )
            writes += foodWritePlan(
                scope, operationId, LocalFoodProfileV1.ORDER, request.targetOrderId,
                targetOrder.copy(
                    portionIds = targetOrder.portionIds + sourceOrder.portionIds,
                    batchIds = targetOrder.batchIds + sourceOrder.batchIds,
                    originalQuotedTotal = targetOrder.originalQuotedTotal + sourceOrder.originalQuotedTotal,
                ),
                targetOrderRow,
            )
            writes += foodWritePlan(
                scope, operationId, LocalFoodProfileV1.OWNER_INDEX, sourceOrder.ownerId,
                FoodBodyV1.OwnerIndex(sourceOwnerIndex.orderIds - request.sourceOrderId),
                sourceOwnerIndexRow,
            )

            val combinedPortions = if (replay.legacyPartialTableProjection) {
                (tgt.portionIds + src.portionIds).distinct()
            } else {
                (targetOrder.portionIds + sourceOrder.portionIds).distinct()
            }
            val mergedSeatMap = linkedMapOf<Int, LocalTableSeatEntryV1>()
            for (s in tgt.seats + src.seats) {
                val prev = mergedSeatMap[s.seatNumber]
                mergedSeatMap[s.seatNumber] = if (prev == null) s else prev.copy(portionIds = (prev.portionIds + s.portionIds).distinct())
            }
            val mergedTgt = tgt.copy(portionIds = combinedPortions, seats = mergedSeatMap.values.sortedBy { it.seatNumber })
            val next = st.copy(
                revision = st.revision.next(),
                checks = st.checks.filterNot { it.orderId == src.orderId }.map { if (it.orderId == tgt.orderId) mergedTgt else it },
                lastUpdatedAt = recordedAt,
            )
            writes += tableWritePlan(scope, next, current)
            if (replay.legacyPr524CheckAssignment) {
                val srcAssignment = access.readLegacyPr524CheckAssignment(request.sourceOrderId)
                if (srcAssignment != null && srcAssignment.state.tableId == request.tableId) {
                    writes += legacyPr524CheckAssignmentWritePlan(scope, request.sourceOrderId, null, srcAssignment)
                }
            }
            FloorTableOpsPlan.Apply(next, writes, emptyList(), resources)
        }
        is LocalFloorTableOpsRequestV1.ReleaseTable -> {
            val st = current?.state ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val extraResources = linkedSetOf<RecoveryResourceKey>()
            val legacyReleaseWrites = mutableListOf<FloorPlannedWrite>()
            for (chk in st.checks) {
                val orderRow = access.readFood(LocalFoodProfileV1.ORDER, chk.orderId)
                if (orderRow != null) {
                    extraResources += orderResource(chk.orderId)
                    val body = orderRow.envelope.body as FoodBodyV1.Order
                    val colStatus = body.financialCollectionId?.let { access.readFoodCollectionStatus(it) }
                    val isSettled = body.closedByOperationId != null || colStatus == FoodCollectionStatus.FINALIZED_PAID
                    if (!isSettled) {
                        if (chk.paymentLocked || body.financialCollectionId != null) {
                            return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
                        }
                        if (!replay.legacyAllowActiveChecksOnRelease) {
                            return refuse(LocalFloorTableOpsRefusalV1.ACTIVE_CHECKS_REMAINING)
                        }
                    }
                } else if (chk.paymentLocked) {
                    return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
                }
                // Note: if `orderRow == null` and not paymentLocked, the check is a legacy pre-#522 optional-order seat
                // with no authoritative food-order aggregate; allow release so pre-#522 tables are never bricked.
                if (replay.legacyPr524CheckAssignment) {
                    val chkAssign = access.readLegacyPr524CheckAssignment(chk.orderId)
                    if (chkAssign != null && chkAssign.state.tableId == request.tableId) {
                        extraResources += orderResource(chk.orderId)
                        legacyReleaseWrites += legacyPr524CheckAssignmentWritePlan(scope, chk.orderId, null, chkAssign)
                    }
                }
            }
            val nextOcc = if (request.markCleanAvailable) LocalTableOccupancyStateV1.AVAILABLE else LocalTableOccupancyStateV1.DIRTY_CLEANING
            val next = st.copy(
                revision = st.revision.next(),
                occupancy = nextOcc,
                guestCount = 0,
                checks = emptyList(),
                lastUpdatedAt = recordedAt,
            )
            FloorTableOpsPlan.Apply(next, listOf(tableWritePlan(scope, next, current)) + legacyReleaseWrites, emptyList(), baseResources + extraResources)
        }
    }
}

private class LiveFloorTableOpsAccess(
    private val loan: CommandReadView,
    private val rawView: CommandReadView,
) : FloorTableOpsAccess {
    override val scope: BranchScope get() = loan.scope
    override suspend fun readTable(tableId: DomainId): FloorTableBefore? {
        val row = readFloorTableState(loan, tableId) ?: return null
        return FloorTableBefore(row.stored.revision, row.value, liveRow = row.stored)
    }
    override suspend fun findActiveTableHoldingCheck(orderId: DomainId): DomainId? {
        var after: DomainId? = null
        while (true) {
            val page = rawView.aggregateKeys(LocalFloorTableOpsCodec.KIND, after, limit = 100)
            if (page.keys.isEmpty()) return null
            val ids = page.keys.map { it.id }
            val rows = rawView.aggregates(LocalFloorTableOpsCodec.KIND, ids)
            for (id in ids) {
                val row = rows[id] ?: continue
                val claim = rawView.claim(LocalFloorTableOpsCodec.idClaim(id))
                requireLocalSalesSource(row.schema == LocalFloorTableOpsCodec.SCHEMA && claim == id)
                val rec = decodeLocalSalesSource(row.payload, FloorTableOpsRecordV1.serializer(), 32_768)
                requireLocalSalesSource(rec.scope.value() == scope && rec.state.tableId == id && rec.state.revision == row.domainRevision())
                if (rec.state.checks.any { it.orderId == orderId }) {
                    return id
                }
            }
            after = page.nextAfter ?: return null
        }
    }
    override suspend fun readAuthoritativeTableBinding(orderId: DomainId): DomainId? {
        val row = loan.aggregate(foodTableAssignmentBindingKey(orderId)) ?: return null
        return foodTableAssignmentRecord(scope, row).binding.tableId
    }
    override suspend fun readLegacyPr524CheckAssignment(orderId: DomainId): FloorCheckAssignmentBefore? {
        val row = loan.aggregate(LocalFloorTableOpsCodec.legacyPr524CheckAssignmentKey(orderId))
        val claim = loan.claim(LocalFloorTableOpsCodec.legacyPr524CheckAssignmentClaim(orderId))
        requireLocalSalesSource((row == null) == (claim == null))
        if (row == null) return null
        requireLocalSalesSource(row.schema == LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_SCHEMA && claim == orderId)
        val rec = decodeLocalSalesSource(row.payload, FloorCheckAssignmentRecordV1.serializer(), 1_024)
        requireLocalSalesSource(rec.scope.value() == scope && rec.orderId == orderId)
        return FloorCheckAssignmentBefore(row.revision, rec, liveRow = row)
    }
    override suspend fun readFood(kind: String, id: DomainId): FloorFoodBefore? {
        val row = foodRead(loan, kind, id) ?: return null
        return FloorFoodBefore(row.row.key, row.row.revision, row.row.schema, row.row.digest, row.envelope, liveRow = row.row)
    }
    override suspend fun readFoodCollectionStatus(collectionId: DomainId): FoodCollectionStatus? {
        val row = foodFinancialRead(loan, LocalFoodFinancialProfileV1.COLLECTION, collectionId) ?: return null
        return foodFinancialCollection(row.envelope).status
    }
    override suspend fun readClaim(claim: ClaimKey): DomainId? = loan.claim(claim)
}

private class ProofFloorTableOpsAccess(private val proof: CommerceProof) : FloorTableOpsAccess {
    override val scope: BranchScope get() = proof.sources.scope
    private val foodCache = mutableMapOf<AggregateKey, FloorFoodBefore?>()
    override suspend fun readTable(tableId: DomainId): FloorTableBefore? {
        val key = LocalFloorTableOpsCodec.key(tableId)
        val row = proof.sources.aggregate(key)
        val claim = proof.sources.claim(LocalFloorTableOpsCodec.idClaim(tableId))
        requireLocalSalesSource((row == null) == (claim == null))
        if (row == null) return null
        requireLocalSalesSource(row.schema == LocalFloorTableOpsCodec.SCHEMA && claim == tableId)
        val rec = decodeLocalSalesSource(row.payload, FloorTableOpsRecordV1.serializer(), 32_768)
        requireLocalSalesSource(rec.scope.value() == scope && rec.state.tableId == tableId && rec.state.revision == Revision(row.generation.value - 1))
        return FloorTableBefore(row.generation, rec.state, originalRow = row)
    }
    override suspend fun findActiveTableHoldingCheck(orderId: DomainId): DomainId? = null
    override suspend fun readAuthoritativeTableBinding(orderId: DomainId): DomainId? {
        val key = foodTableAssignmentBindingKey(orderId)
        val row = proof.sources.aggregate(key) ?: return null
        requireLocalSalesSource(row.schema == LocalFoodTableAssignmentProfileV1.schema(LocalFoodTableAssignmentProfileV1.BINDING))
        val rec = decodeLocalSalesSource(row.payload, FoodTableAssignmentRecordV1.serializer(), LocalFoodTableAssignmentProfileV1.MAX_RECORD_BYTES)
        requireLocalSalesSource(rec.scope == scope && rec.request.orderId == orderId)
        return rec.binding.tableId
    }
    override suspend fun readLegacyPr524CheckAssignment(orderId: DomainId): FloorCheckAssignmentBefore? {
        val key = LocalFloorTableOpsCodec.legacyPr524CheckAssignmentKey(orderId)
        val row = proof.sources.aggregate(key)
        val claim = proof.sources.claim(LocalFloorTableOpsCodec.legacyPr524CheckAssignmentClaim(orderId))
        requireLocalSalesSource((row == null) == (claim == null))
        if (row == null) return null
        requireLocalSalesSource(row.schema == LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_SCHEMA && claim == orderId)
        val rec = decodeLocalSalesSource(row.payload, FloorCheckAssignmentRecordV1.serializer(), 1_024)
        requireLocalSalesSource(rec.scope.value() == scope && rec.orderId == orderId)
        return FloorCheckAssignmentBefore(row.generation, rec, originalRow = row)
    }
    override suspend fun readFood(kind: String, id: DomainId): FloorFoodBefore? {
        val key = LocalFoodProfileV1.key(kind, id)
        if (key in foodCache) return foodCache[key]
        val row = proof.sources.aggregateOriginal(key)
        val claim = proof.sources.claim(LocalFoodProfileV1.claim(kind, id))
        if (row == null) {
            check(claim == null) { "food.floor.claim_without_document" }
            foodCache[key] = null
            return null
        }
        check(claim == id && foodStreamedSchema(kind, row.schema))
        val value = foodStoredEnvelope(row.schema, row.payload)
        check(value.scope == scope && value.kind == kind && value.id == id && value.revision == row.generation)
        proof.sources.aggregateOriginal(key, value.operationId)
        return FloorFoodBefore(key, row.generation, row.schema, row.digest, value, originalRow = row).also { foodCache[key] = it }
    }
    override suspend fun readFoodCollectionStatus(collectionId: DomainId): FoodCollectionStatus? {
        val kind = LocalFoodFinancialProfileV1.COLLECTION
        val key = AggregateKey(kind, collectionId)
        val row = proof.sources.aggregateOriginal(key)
        val owner = proof.sources.claim(foodSourceClaim(key))
        if (row == null) {
            check(owner == null)
            return null
        }
        check(owner == collectionId)
        val value = when (row.schema) {
            foodStockSchema(kind) -> {
                val root = foodStockDocument(row.payload)
                val source = (proof.sources.original(root.operationId) as? RetainedOriginalV2.Streamed)?.evidence
                    ?: error("food.floor.collection_original_missing")
                foodStockReadDocument(source, row.payload)
            }
            foodFinancialSchemaV2(kind) -> {
                val root = foodFinancialRootV2(row.payload)
                val source = (proof.sources.original(root.operationId) as? RetainedOriginalV2.Legacy)?.evidence
                    ?: error("food.floor.collection_legacy_bundle_missing")
                if (isFoodPaymentFinancialProducer(source)) {
                    FoodFinancialBundleReaderV2(source, foodPaymentStoredEvent(source).framing, allowStockInputs = true).document(row.payload)
                } else if (isPaidFoodHandoffProducer(source)) {
                    FoodFinancialBundleReaderV2(source, paidFoodHandoffEvent(source).framing, allowStockInputs = true).document(row.payload)
                } else {
                    val event = foodFinancialStoredEvent(source)
                    FoodFinancialBundleReaderV2(source, checkNotNull(event.framing)).document(row.payload)
                }
            }
            LocalFoodFinancialProfileV1.schema(kind) -> foodFinancialEnvelope(row.payload)
            else -> error("food.floor.collection_document_schema")
        }
        check(value.scope == scope && value.kind == kind && value.id == collectionId && value.revision == row.generation)
        proof.sources.aggregateOriginal(key, value.operationId)
        return foodFinancialCollection(value).status
    }
    override suspend fun readClaim(claim: ClaimKey): DomainId? = proof.sources.claim(claim)
}

internal class HistoricalRejectedFloorTableOpsAccess(private val command: RuntimeHistoricalCommand) : FloorTableOpsAccess {
    override val scope: BranchScope get() = command.scope
    override suspend fun readTable(tableId: DomainId): FloorTableBefore? {
        val row = readFloorTableState(command, tableId) ?: return null
        return FloorTableBefore(row.stored.revision, row.value, liveRow = row.stored)
    }
    override suspend fun findActiveTableHoldingCheck(orderId: DomainId): DomainId? {
        for (row in command.aggregates(LocalFloorTableOpsCodec.KIND)) {
            val id = row.key.id
            val claim = command.claim(LocalFloorTableOpsCodec.idClaim(id))
            requireLocalSalesSource(row.schema == LocalFloorTableOpsCodec.SCHEMA && claim == id)
            val rec = decodeLocalSalesSource(row.payload, FloorTableOpsRecordV1.serializer(), 32_768)
            requireLocalSalesSource(rec.scope.value() == scope && rec.state.tableId == id && rec.state.revision == row.domainRevision())
            if (rec.state.checks.any { it.orderId == orderId }) {
                return id
            }
        }
        return null
    }
    override suspend fun readFood(kind: String, id: DomainId): FloorFoodBefore? {
        val key = LocalFoodProfileV1.key(kind, id)
        val row = command.aggregateSource(key)?.row
        val claim = command.claim(LocalFoodProfileV1.claim(kind, id))
        if (row == null) {
            check(claim == null) { "food.floor.rejected_claim_without_document" }
            return null
        }
        check(claim == id && (row.schema == LocalFoodProfileV1.schema(kind) || foodStreamedSchema(kind, row.schema)))
        val value = foodStoredEnvelope(row.schema, row.payload)
        check(value.scope == scope && value.kind == kind && value.id == id && value.revision == row.revision)
        return FloorFoodBefore(key, row.revision, row.schema, row.digest, value, liveRow = row)
    }
    override suspend fun readFoodCollectionStatus(collectionId: DomainId): FoodCollectionStatus? {
        val kind = LocalFoodFinancialProfileV1.COLLECTION
        val key = AggregateKey(kind, collectionId)
        val row = command.aggregateSource(key)?.row
        val owner = command.claim(foodSourceClaim(key))
        if (row == null) {
            check(owner == null)
            return null
        }
        check(owner == collectionId)
        val value = when (row.schema) {
            foodStockSchema(kind) -> {
                val root = foodStockDocument(row.payload)
                val source = (command.earlierOriginal(root.operationId) as? RetainedOriginalV2.Streamed)?.evidence
                    ?: error("food.floor.rejected_collection_original_missing")
                foodStockReadDocument(source, row.payload)
            }
            foodFinancialSchemaV2(kind) -> {
                val root = foodFinancialRootV2(row.payload)
                val source = (command.earlierOriginal(root.operationId) as? RetainedOriginalV2.Legacy)?.evidence
                    ?: error("food.floor.rejected_collection_legacy_bundle_missing")
                if (isFoodPaymentFinancialProducer(source)) {
                    FoodFinancialBundleReaderV2(source, foodPaymentStoredEvent(source).framing, allowStockInputs = true).document(row.payload)
                } else if (isPaidFoodHandoffProducer(source)) {
                    FoodFinancialBundleReaderV2(source, paidFoodHandoffEvent(source).framing, allowStockInputs = true).document(row.payload)
                } else {
                    val event = foodFinancialStoredEvent(source)
                    FoodFinancialBundleReaderV2(source, checkNotNull(event.framing)).document(row.payload)
                }
            }
            LocalFoodFinancialProfileV1.schema(kind) -> foodFinancialEnvelope(row.payload)
            else -> error("food.floor.rejected_collection_document_schema")
        }
        check(value.scope == scope && value.kind == kind && value.id == collectionId && value.revision == row.revision)
        return foodFinancialCollection(value).status
    }
    override suspend fun readClaim(claim: ClaimKey): DomainId? = command.claim(claim)
}

private object FloorNoStockAuthority : com.ukkera.pos.inventory.store.LocalStockAuthorityReader {
    override suspend fun item(view: CommandReadView, skuId: DomainId) = error("floor.table.no_stock_authority")
    override suspend fun warehouse(view: CommandReadView, warehouseId: DomainId) = error("floor.table.no_stock_authority")
    override suspend fun receivingBasis(view: CommandReadView, basisId: DomainId) = error("floor.table.no_stock_authority")
    override suspend fun openingBasis(view: CommandReadView, basisId: DomainId) = error("floor.table.no_stock_authority")
}

public class LocalFloorTableOpsHandler internal constructor(
    private val stock: LocalStockRepository,
    private val historicalWriteMode: FloorReplayCompatibility,
) :
    MasterStreamingCommandHandler,
    LocalMasterRpcRetainedResultSourceAccessProvider {
    public constructor(stock: LocalStockRepository) : this(stock, FloorReplayCompatibility())

    override public val key: CommandKey = LocalFloorTableOpsCodec.COMMAND
    override public val writableKinds: Set<String> = buildSet {
        add(StockRelationalKindsV2.POSTING)
        add(LocalFloorTableOpsCodec.KIND)
        if (historicalWriteMode.legacyPr524CheckAssignment) {
            add(LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_KIND)
        }
        add(LocalFoodProfileV1.ORDER)
        add(LocalFoodProfileV1.PORTION)
        add(LocalFoodProfileV1.PRICE_BATCH)
        add(LocalFoodProfileV1.OWNER_INDEX)
        add(LocalFoodProfileV1.STATION_INDEX)
        add(FoodQuotationStorageV1.RECIPE_QUOTATION)
    }
    override public val claimNamespaces: Set<String> = setOf(
        LocalSalesStoreProfile.UNIQUE_NAMESPACE,
        LocalFoodProfileV1.CLAIM,
    )
    override public fun normalize(input: StoredBytes): StoredBytes = LocalFloorTableOpsCodec.normalize(input)
    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { LocalFloorTableOpsCodec.normalize(normalized) == normalized }.getOrDefault(false)

    override public suspend fun rpcRetainedResultRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
        view: CommandReadView,
        context: CommandContext,
    ): List<AuthorizationRequirement>? {
        if (!supportsRpcWorkflow(profile, normalized) || context.key != key ||
            semanticDigest(context.scope, context.originalActorId, key, normalized) != context.semanticDigest
        ) return null
        val request = LocalFloorTableOpsCodec.decode(normalized)
        val requiredOwner = floorRetainedResultOwnerId(
            request = request,
            actorId = context.originalActorId,
            observeTable = { tableId -> readFloorTableState(view, tableId)?.value },
            observeOrder = { orderId -> foodObserveRow(view, LocalFoodProfileV1.ORDER, orderId)?.envelope?.body as? FoodBodyV1.Order },
        )
        return listOf(
            floorTableOpsAuthorizationRequirement(
                context.scope,
                request,
                context.originalActorId,
                context.operationId,
                context.semanticDigest,
                requiredOwner,
            ),
        )
    }

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedStreamingMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalFloorTableOpsCodec.decode(normalized)
        val requiredOwner = try {
            floorRequiredOwnerId(
                request = request,
                actorId = context.originalActorId,
                observeTable = { tableId -> readFloorTableState(view, tableId)?.value },
                observeOrder = { orderId -> foodObserveRow(view, LocalFoodProfileV1.ORDER, orderId)?.envelope?.body as? FoodBodyV1.Order },
            )
        } catch (_: LocalSalesSourceUnavailable) {
            context.originalActorId
        } catch (_: FoodCapacityExceeded) {
            context.originalActorId
        } catch (_: LocalStockHydrationCapacityUnavailable) {
            context.originalActorId
        }
        val req = floorTableOpsAuthorizationRequirement(
            context.scope, request, context.originalActorId, context.operationId, context.semanticDigest, requiredOwner,
        )
        val resources = floorTableOpsResources(request.tableId, context.originalActorId)
        return object : PreparedStreamingMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val allowsActionApproval: Boolean = false
            override fun supportsRecordedRejection(rejection: StreamedMutationDecision.Reject): Boolean =
                rejection.code == "sales.floor-table-ops.refused"
            override suspend fun propose(
                authorization: AuthorizedAction,
                recordedAt: UtcInstant,
                sink: StreamedCommandSink,
            ): StreamedMutationDecision {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                fun refuse(reason: LocalFloorTableOpsRefusalV1): StreamedMutationDecision.Reject =
                    StreamedMutationDecision.Reject(
                        "sales.floor-table-ops.refused",
                        LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Refused(reason)),
                    )
                return try {
                    sink.requireContext(view.requireStockRelational(), context)
                    val loan = FoodReadView(CommerceLoan(view, stock, sink))
                    val inventory = stock.streamRelational(loan, context, sink, FloorNoStockAuthority, recordedAt)
                    val plan = planFloorTableOps(
                        LiveFloorTableOpsAccess(loan, view),
                        context.originalActorId,
                        context.operationId,
                        request,
                        recordedAt,
                        replay = historicalWriteMode,
                    )
                    when (plan) {
                        is FloorTableOpsPlan.Reject -> StreamedMutationDecision.Reject(plan.code, plan.resultBytes)
                        is FloorTableOpsPlan.Apply -> {
                            val writes = CommerceWrites(loan, context, sink)
                            for (w in plan.writes) {
                                writes.put(AggregateChange(w.key, w.beforeLive?.revision, w.schema, w.payload), w.beforeLive)
                            }
                            for (c in plan.claims) writes.claim(c)
                            writes.resources(plan.resources)
                            emitCommerceRowResources(sink)
                            inventory.finish(plan.resultBytes)
                        }
                    }
                } catch (_: LocalSalesSourceUnavailable) {
                    refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
                } catch (_: FoodCapacityExceeded) {
                    refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                } catch (_: LocalStockHydrationCapacityUnavailable) {
                    refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                } catch (_: LocalSalesWireCapacityExceeded) {
                    refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                } catch (_: LocalSalesCapacityExceeded) {
                    refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                } catch (_: SalesRuleViolation) {
                    refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                } catch (_: InventoryRejection) {
                    refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                } catch (rejected: LocalStockRejected) {
                    if (rejected.failure.isStorageCorruption()) throw rejected
                    refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                } catch (_: ArithmeticException) {
                    refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
                }
            }
        }
    }
}

/** Cold-restart & live-read composite verifier for streamed floor-table + payable food check split/merge (#431). */
public class LocalFloorTableOpsCompositeVerifier : LocalStockRelationalCompositeVerifier {
    override public val commands: Set<CommandKey> = setOf(LocalFloorTableOpsCodec.COMMAND)

    override public suspend fun requireOriginalSource(
        original: RetainedOriginalV2,
        observation: StreamedSourceObservationV2.Aggregate,
    ) {
        check(observation.key.kind in LocalFoodProfileV1.kinds - setOf(LocalFoodProfileV1.EVENT, LocalFoodProfileV1.BEFORE) ||
            observation.key.kind == FoodQuotationStorageV1.RECIPE_QUOTATION ||
            observation.key.kind == LocalFloorTableOpsCodec.KIND ||
            observation.key.kind == LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_KIND)
        val streamed = original as? RetainedOriginalV2.Streamed ?: error("sales.floor.streamed_original_required")
        check(streamed.evidence.identity.producer.command in StockStreamingCommandsV2.foodWriters)
    }

    override public suspend fun requireComplete(original: RetainedStreamedCommand, stock: LocalStockRelationalInspection) {
        val producer = original.identity.producer
        check(producer.command == LocalFloorTableOpsCodec.COMMAND &&
            stock.operationId == producer.operationId &&
            stock.scope == original.identity.scope &&
            stock.recordedAt == original.identity.recordedAt &&
            LocalFloorTableOpsCodec.normalize(original.normalized) == original.normalized &&
            semanticDigest(original.identity.scope, producer.originalActorId, producer.command, original.normalized) == producer.semanticDigest)
        val proof = CommerceProof(original, stock)
        proof.load()
        var hasPr524AssignmentFrames = false
        var hasOrderSourceFrame = false
        var hasTableBindingSourceFrame = false
        proof.sources.frames { frame ->
            when (frame) {
                is RetainedCommandFrameV2.Write -> {
                    check(frame.value.key.kind !in (StockRelationalKindsV2.all - StockRelationalKindsV2.POSTING))
                    if (frame.value.key.kind == LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_KIND) {
                        hasPr524AssignmentFrames = true
                    }
                }
                is RetainedCommandFrameV2.Claim -> {
                    check(frame.value.key.namespace !in com.ukkera.pos.inventory.store.LocalStockStoreProfile.inventoryClaimNamespaces)
                    if (frame.value.key.namespace == LocalSalesStoreProfile.UNIQUE_NAMESPACE &&
                        frame.value.key.key.startsWith("floor_check_assignment:")
                    ) {
                        hasPr524AssignmentFrames = true
                    }
                }
                is RetainedCommandFrameV2.Source -> when (val s = frame.value) {
                    is StreamedSourceObservationV2.Current -> {
                        if (s.key.kind == LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_KIND) hasPr524AssignmentFrames = true
                        if (s.key.kind == LocalFoodProfileV1.ORDER) hasOrderSourceFrame = true
                        if (s.key.kind == LocalFoodTableAssignmentProfileV1.BINDING) hasTableBindingSourceFrame = true
                    }
                    is StreamedSourceObservationV2.CurrentAbsent -> {
                        if (s.key.kind == LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_KIND) hasPr524AssignmentFrames = true
                        if (s.key.kind == LocalFoodProfileV1.ORDER) hasOrderSourceFrame = true
                        if (s.key.kind == LocalFoodTableAssignmentProfileV1.BINDING) hasTableBindingSourceFrame = true
                    }
                    is StreamedSourceObservationV2.Aggregate -> {
                        if (s.key.kind == LocalFloorTableOpsCodec.LEGACY_PR524_CHECK_ASSIGNMENT_KIND) hasPr524AssignmentFrames = true
                        if (s.key.kind == LocalFoodProfileV1.ORDER) hasOrderSourceFrame = true
                        if (s.key.kind == LocalFoodTableAssignmentProfileV1.BINDING) hasTableBindingSourceFrame = true
                    }
                    is StreamedSourceObservationV2.Claim ->
                        if (s.key.namespace == LocalSalesStoreProfile.UNIQUE_NAMESPACE &&
                            s.key.key.startsWith("floor_check_assignment:")
                        ) hasPr524AssignmentFrames = true
                    else -> Unit
                }
                else -> Unit
            }
        }
        val request = LocalFloorTableOpsCodec.decode(original.normalized)
        val skipOrderLockOnLegacyReplay = !hasOrderSourceFrame &&
            (request is LocalFloorTableOpsRequestV1.AssignSeat || request is LocalFloorTableOpsRequestV1.SetPaymentLock)
        val skipTableBindingOnLegacyReplay = !hasPr524AssignmentFrames && !hasTableBindingSourceFrame &&
            request is LocalFloorTableOpsRequestV1.SeatGuests
        val primaryPlan = planFloorTableOps(
            ProofFloorTableOpsAccess(proof),
            producer.originalActorId,
            producer.operationId,
            request,
            original.identity.recordedAt,
            replay = FloorReplayCompatibility(
                legacyPr524CheckAssignment = hasPr524AssignmentFrames,
                legacyPr524AssignSeatOrderHydration = request is LocalFloorTableOpsRequestV1.AssignSeat && hasOrderSourceFrame,
                legacySkipOrderLockCheck = skipOrderLockOnLegacyReplay,
                legacySkipTableBindingCheck = skipTableBindingOnLegacyReplay,
            ),
        )
        val plan = if (!hasPr524AssignmentFrames &&
            !hasTableBindingSourceFrame &&
            (request is LocalFloorTableOpsRequestV1.SeatGuests ||
                request is LocalFloorTableOpsRequestV1.SplitCheck ||
                request is LocalFloorTableOpsRequestV1.MergeChecks) &&
            (primaryPlan !is FloorTableOpsPlan.Apply || primaryPlan.resultBytes != original.result)
        ) {
            planFloorTableOps(
                ProofFloorTableOpsAccess(proof),
                producer.originalActorId,
                producer.operationId,
                request,
                original.identity.recordedAt,
                replay = FloorReplayCompatibility(
                    legacyPartialTableProjection = true,
                    legacyPre522OptionalOrder = request is LocalFloorTableOpsRequestV1.SeatGuests,
                ),
            )
        } else if (request is LocalFloorTableOpsRequestV1.ReleaseTable &&
            (primaryPlan !is FloorTableOpsPlan.Apply || primaryPlan.resultBytes != original.result)
        ) {
            planFloorTableOps(
                ProofFloorTableOpsAccess(proof),
                producer.originalActorId,
                producer.operationId,
                request,
                original.identity.recordedAt,
                replay = FloorReplayCompatibility(
                    legacyPr524CheckAssignment = hasPr524AssignmentFrames,
                    legacyAllowActiveChecksOnRelease = true,
                ),
            )
        } else {
            primaryPlan
        }
        val applied = plan as? FloorTableOpsPlan.Apply ?: error("sales.floor.committed_plan_rejected")
        for (w in applied.writes) {
            proof.account(w.key, w.payload, w.schema, w.beforeOriginal)
        }
        proof.finish(applied.resultBytes, applied.claims)
        proof.requireSourceComplement(stock)
        stock.requireResources(applied.resources + commerceRowResources(proof.sources))
    }
}

public class LocalFloorTableOpsReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalFloorTableOpsCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalFloorTableOpsQueryV1.serializer(), 512),
            LocalFloorTableOpsQueryV1.serializer(), 512)
    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalFloorTableOpsQueryV1.serializer(), 512)
        val found = readFloorTableState(view, query.tableId)?.value
        // Released AVAILABLE tables carry zero private checks/guests and expose their current
        // revision so any authorized employee can re-seat the table cleanly without STALE_REVISION.
        // Non-AVAILABLE (SEATED/DIRTY_CLEANING) tables bind OwnerPrivate(found.ownerActorId) so
        // the owner (OWN_ONLY) and Cashiers/Managers/Bussers (ANY_OWNER) can read them cleanly.
        val isOpenAvailable = found != null &&
            found.occupancy == LocalTableOccupancyStateV1.AVAILABLE &&
            found.checks.isEmpty()
        val isOwnOrAvailable = found != null && (found.ownerActorId == context.actorId || isOpenAvailable)
        val visible = when {
            found == null -> null
            isOpenAvailable -> found.copy(ownerActorId = context.actorId)
            found.ownerActorId == context.actorId -> found
            query.anyOwnerRead -> found
            else -> null
        }
        // Hydrate active checks with live Food order portionIds and filter out checks whose
        // authoritative `sales.food.table.binding` has transferred to another table (no split-brain).
        val hydrated = visible?.let { tbl ->
            if (tbl.checks.isEmpty()) tbl else tbl.copy(
                checks = tbl.checks.mapNotNull { chk ->
                    val bindingRow = view.aggregate(foodTableAssignmentBindingKey(chk.orderId))
                    val boundTableId = bindingRow?.let { foodTableAssignmentRecord(view.scope, it).binding.tableId }
                    if (boundTableId != null && boundTableId != query.tableId) return@mapNotNull null
                    val liveOrder = foodObserveRow(view, LocalFoodProfileV1.ORDER, chk.orderId)?.envelope?.body as? FoodBodyV1.Order
                    if (liveOrder != null && liveOrder.closedByOperationId == null) chk.copy(portionIds = liveOrder.portionIds) else chk
                },
            )
        }
        val result: LocalFloorTableOpsReadResultV1 = if (hydrated == null) LocalFloorTableOpsReadResultV1.NotFound
            else LocalFloorTableOpsReadResultV1.Found(hydrated)
        val requiredOwner = if (found != null && !isOwnOrAvailable && query.anyOwnerRead) found.ownerActorId else context.actorId
        val binding = ActionBinding(query.tableId, Revision(0), context.semanticDigest, null, "floor.table.read")
        val required = listOf(AuthorizationRequirement(
            Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM),
            context.scope, binding, owner = OwnerConstraint.OwnerPrivate(requiredOwner),
        ))
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(result, LocalFloorTableOpsReadResultV1.serializer(), 32_768)
            }
        }
    }
}
