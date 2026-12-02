package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Restaurant floor occupancy, guest/seat allocation, and compatible table split/merge with
 * payment-lock race protection (LF-FLOOR-01/02/03, #29, #167, #168, #169).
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

    /** Splits unlocked portions from sourceOrderId into a distinct splitOrderId on the same table. */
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

    /** Merges compatible unlocked sourceOrderId into targetOrderId on this table (or from sourceTableId). */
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
}

@Serializable
public sealed interface LocalFloorTableOpsResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val table: LocalFloorTableStateV1) : LocalFloorTableOpsResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalFloorTableOpsRefusalV1) : LocalFloorTableOpsResultV1
}

@Serializable
public data class LocalFloorTableOpsQueryV1(public val tableId: DomainId)

@Serializable
public sealed interface LocalFloorTableOpsReadResultV1 {
    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalFloorTableOpsReadResultV1
    @Serializable @SerialName("FOUND")
    public data class Found(public val table: LocalFloorTableStateV1) : LocalFloorTableOpsReadResultV1
}

public object LocalFloorTableOpsCodec {
    public val COMMAND: CommandKey = CommandKey("sales.floor-table-ops.write", 1)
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
    public fun read(tableId: DomainId): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(LocalFloorTableOpsQueryV1(tableId), LocalFloorTableOpsQueryV1.serializer(), 512))
    public fun decodeRead(body: StoredBytes): LocalFloorTableOpsReadResultV1 =
        localSalesDecode(body, LocalFloorTableOpsReadResultV1.serializer(), 32_768)

    internal fun result(value: LocalFloorTableOpsResultV1): StoredBytes =
        localSalesEncode(value, LocalFloorTableOpsResultV1.serializer(), 32_768)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("floor_table_ops", id)
}

@Serializable
internal data class FloorTableOpsRecordV1(val scope: LocalSalesScope, val state: LocalFloorTableStateV1)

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
        owner = OwnerConstraint.OwnerPrivate(actorId),
    )
}

internal fun floorTableOpsResources(tableId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> =
    setOf(
        RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, tableId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
    )

internal fun proposeFloorTableOps(
    scope: BranchScope,
    actorId: DomainId,
    request: LocalFloorTableOpsRequestV1,
    current: LocalSalesRow<LocalFloorTableStateV1>?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalFloorTableOpsRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject("sales.floor-table-ops.refused",
            LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Refused(reason)))
    fun write(next: LocalFloorTableStateV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalFloorTableOpsCodec.key(next.tableId),
            before?.revision,
            LocalFloorTableOpsCodec.SCHEMA,
            localSalesEncode(FloorTableOpsRecordV1(LocalSalesScope.from(scope), next), FloorTableOpsRecordV1.serializer(), 32_768),
        )
    return when (request) {
        is LocalFloorTableOpsRequestV1.SeatGuests -> {
            if (request.channel != LocalSalesChannel.DINE_IN) return refuse(LocalFloorTableOpsRefusalV1.CHANNEL_NOT_DINE_IN)
            val checkRec = LocalTableCheckRecordV1(request.orderId, request.currency, request.channel, request.portionIds, request.seats, false)
            if (current == null) {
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
                ProposedOutcome.Apply(
                    LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Recorded(created)),
                    listOf(write(created, null)),
                    listOf(ClaimChange.Acquire(LocalFloorTableOpsCodec.idClaim(created.tableId), created.tableId)),
                )
            } else {
                val st = current.value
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
                        ProposedOutcome.Apply(
                            LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Recorded(next)),
                            listOf(write(next, current.stored)),
                            emptyList(),
                        )
                    }
                }
            }
        }
        is LocalFloorTableOpsRequestV1.AssignSeat -> {
            val st = current?.value ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val chk = st.checks.singleOrNull { it.orderId == request.orderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (chk.paymentLocked) return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            if (request.portionId !in chk.portionIds) return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
            val stripped = chk.seats.map { s -> s.copy(portionIds = s.portionIds.filterNot { it == request.portionId }) }
            val existingSeat = stripped.singleOrNull { it.seatNumber == request.seatNumber }
            val nextSeats = if (existingSeat != null) {
                stripped.map { s -> if (s.seatNumber == request.seatNumber) s.copy(guestLabel = request.guestLabel, portionIds = s.portionIds + request.portionId) else s }
            } else {
                (stripped + LocalTableSeatEntryV1(request.seatNumber, request.guestLabel, listOf(request.portionId))).sortedBy { it.seatNumber }
            }
            val next = st.copy(
                revision = st.revision.next(),
                checks = st.checks.map { if (it.orderId == chk.orderId) it.copy(seats = nextSeats) else it },
                lastUpdatedAt = recordedAt,
            )
            ProposedOutcome.Apply(LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Recorded(next)), listOf(write(next, current.stored)), emptyList())
        }
        is LocalFloorTableOpsRequestV1.SetPaymentLock -> {
            val st = current?.value ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val chk = st.checks.singleOrNull { it.orderId == request.orderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            val next = st.copy(
                revision = st.revision.next(),
                checks = st.checks.map { if (it.orderId == chk.orderId) it.copy(paymentLocked = request.locked) else it },
                lastUpdatedAt = recordedAt,
            )
            ProposedOutcome.Apply(LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Recorded(next)), listOf(write(next, current.stored)), emptyList())
        }
        is LocalFloorTableOpsRequestV1.SplitCheck -> {
            val st = current?.value ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val src = st.checks.singleOrNull { it.orderId == request.sourceOrderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (st.checks.any { it.orderId == request.targetOrderId }) return refuse(LocalFloorTableOpsRefusalV1.TARGET_CHECK_ALREADY_EXISTS)
            if (src.paymentLocked) return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            if (!request.movePortionIds.all { it in src.portionIds }) return refuse(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND)
            val moveSet = request.movePortionIds.toSet()
            val remaining = src.portionIds.filterNot { it in moveSet }
            if (remaining.isEmpty()) return refuse(LocalFloorTableOpsRefusalV1.CANNOT_LEAVE_EMPTY_SOURCE)
            val srcSeats = src.seats.mapNotNull { s ->
                val kept = s.portionIds.filterNot { it in moveSet }
                if (kept.isEmpty()) null else s.copy(portionIds = kept)
            }
            val tgtSeats = src.seats.mapNotNull { s ->
                val moved = s.portionIds.filter { it in moveSet }
                if (moved.isEmpty()) null else s.copy(portionIds = moved)
            }
            val updatedSrc = src.copy(portionIds = remaining, seats = srcSeats)
            val newTgt = LocalTableCheckRecordV1(request.targetOrderId, src.currency, src.channel, request.movePortionIds, tgtSeats, false)
            val next = st.copy(
                revision = st.revision.next(),
                checks = st.checks.map { if (it.orderId == src.orderId) updatedSrc else it } + newTgt,
                lastUpdatedAt = recordedAt,
            )
            ProposedOutcome.Apply(LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Recorded(next)), listOf(write(next, current.stored)), emptyList())
        }
        is LocalFloorTableOpsRequestV1.MergeChecks -> {
            val st = current?.value ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            val src = st.checks.singleOrNull { it.orderId == request.sourceOrderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            val tgt = st.checks.singleOrNull { it.orderId == request.targetOrderId } ?: return refuse(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND)
            if (src.paymentLocked || tgt.paymentLocked) return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            if (src.currency != tgt.currency || src.channel != tgt.channel) return refuse(LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS)
            val combinedPortions = (tgt.portionIds + src.portionIds).distinct()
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
            ProposedOutcome.Apply(LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Recorded(next)), listOf(write(next, current.stored)), emptyList())
        }
        is LocalFloorTableOpsRequestV1.ReleaseTable -> {
            val st = current?.value ?: return refuse(LocalFloorTableOpsRefusalV1.NOT_FOUND)
            if (st.revision != request.expectedRevision) return refuse(LocalFloorTableOpsRefusalV1.STALE_REVISION)
            if (st.checks.any { it.paymentLocked }) return refuse(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED)
            val nextOcc = if (request.markCleanAvailable) LocalTableOccupancyStateV1.AVAILABLE else LocalTableOccupancyStateV1.DIRTY_CLEANING
            val next = st.copy(
                revision = st.revision.next(),
                occupancy = nextOcc,
                guestCount = 0,
                checks = emptyList(),
                lastUpdatedAt = recordedAt,
            )
            ProposedOutcome.Apply(LocalFloorTableOpsCodec.result(LocalFloorTableOpsResultV1.Recorded(next)), listOf(write(next, current.stored)), emptyList())
        }
    }
}

public class LocalFloorTableOpsHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalFloorTableOpsCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalFloorTableOpsCodec.KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalFloorTableOpsCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalFloorTableOpsCodec.decode(normalized)
        val current = readFloorTableState(view, request.tableId)
        val req = floorTableOpsAuthorizationRequirement(context.scope, request, context.originalActorId, context.operationId, context.semanticDigest)
        val resources = floorTableOpsResources(request.tableId, context.originalActorId)
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return proposeFloorTableOps(context.scope, context.originalActorId, request, current, recordedAt)
            }
        }
    }
}

public class LocalFloorTableOpsReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalFloorTableOpsCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalFloorTableOpsQueryV1.serializer(), 512),
            LocalFloorTableOpsQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalFloorTableOpsQueryV1.serializer(), 512)
        val found = readFloorTableState(view, query.tableId)?.value
        val result: LocalFloorTableOpsReadResultV1 = if (found == null) LocalFloorTableOpsReadResultV1.NotFound
            else LocalFloorTableOpsReadResultV1.Found(found)
        val binding = ActionBinding(query.tableId, Revision(0), context.semanticDigest, null, "floor.table.read")
        val required = listOf(AuthorizationRequirement(
            Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM),
            context.scope, binding, owner = OwnerConstraint.OwnerPrivate(context.actorId),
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
