package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.LocalStockHydrationCapacityUnavailable
import com.ukkera.pos.inventory.store.LocalStockRejected
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.FoodFulfillmentStatus
import com.ukkera.pos.sales.FoodPreparationStatus
import com.ukkera.pos.sales.FoodStationDeliveryMode
import com.ukkera.pos.sales.SalesRuleViolation
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Durable kitchen routing acknowledgements and consumed-waste remake linkage
 * (LF-KITCHEN-01/02/03, #30, #170, #171, #172, #173).
 *
 * - Routing ACKs persist durable station receipt/failure/retry telemetry per (order, portion,
 *   station, sendOperation) without ever falsely marking preparation STARTED or granting authority.
 * - Consumed-waste remakes link replacement preparation to a confirmed WASTE_AFTER_START incident
 *   with explicit waste attribution and zero erasure of already-consumed stock.
 */
@Serializable
public enum class LocalKitchenRoutingAckStateV1 {
    QUEUED_FOR_STATION,
    ACKNOWLEDGED_BY_STATION,
    DELIVERY_FAILED_RETRYABLE,
}

@Serializable
public sealed interface LocalKitchenRoutingRequestV1 {
    public val recordId: DomainId

    @Serializable @SerialName("ENQUEUE_ROUTE")
    public data class EnqueueRoute(
        override val recordId: DomainId,
        public val orderId: DomainId,
        public val portionId: DomainId,
        public val stationId: DomainId,
        public val sendOperationId: OperationId,
        public val deliveryMode: FoodStationDeliveryMode,
        public val incrementalSequence: Long,
    ) : LocalKitchenRoutingRequestV1 {
        init { require(incrementalSequence >= 1L) }
    }

    @Serializable @SerialName("ACK_ROUTE")
    public data class AcknowledgeRoute(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val stationDeviceId: DomainId,
        public val ticketReference: String,
    ) : LocalKitchenRoutingRequestV1 {
        init { require(ticketReference.length in 1..64 && ticketReference.none { it.isISOControl() }) }
    }

    @Serializable @SerialName("RECORD_ROUTE_FAILURE")
    public data class RecordRouteFailure(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val failureReason: String,
    ) : LocalKitchenRoutingRequestV1 {
        init { require(failureReason.length in 1..128 && failureReason.none { it.isISOControl() }) }
    }

    /** Links a consumed-waste remake to its original started-and-discarded portion; never erases consumed stock. */
    @Serializable @SerialName("RECORD_REMAKE")
    public data class RecordWasteRemake(
        override val recordId: DomainId,
        public val orderId: DomainId,
        public val originalWastePortionId: DomainId,
        public val replacementPortionId: DomainId,
        public val originalStartedAndDiscarded: Boolean,
        public val chargeCustomer: Boolean = false,
        public val wasteReason: String,
    ) : LocalKitchenRoutingRequestV1 {
        init {
            require(originalWastePortionId != replacementPortionId)
            require(wasteReason.length in 1..128 && wasteReason.none { it.isISOControl() })
        }
    }
}

@Serializable
public data class LocalKitchenRoutingViewV1(
    public val recordId: DomainId,
    public val revision: Revision,
    public val kind: String, // "ROUTING_ACK" or "WASTE_REMAKE"
    public val orderId: DomainId,
    public val portionId: DomainId,
    public val stationId: DomainId? = null,
    public val sendOperationId: OperationId? = null,
    public val deliveryMode: FoodStationDeliveryMode? = null,
    public val incrementalSequence: Long = 0L,
    public val ackState: LocalKitchenRoutingAckStateV1? = null,
    public val acknowledgedByDeviceId: DomainId? = null,
    public val acknowledgedByActorId: DomainId? = null,
    public val ticketReference: String? = null,
    public val failureCount: Long = 0L,
    public val lastFailureReason: String? = null,
    public val replacementPortionId: DomainId? = null,
    public val consumedWastePreserved: Boolean = true,
    public val chargeCustomer: Boolean = false,
    public val wasteReason: String? = null,
    public val recordedByActorId: DomainId,
    public val createdAt: UtcInstant,
    public val lastUpdatedAt: UtcInstant,
)

@Serializable
public enum class LocalKitchenRoutingRefusalV1 {
    RECORD_ID_EXISTS,
    NOT_FOUND,
    STALE_REVISION,
    WRONG_RECORD_KIND,
    ALREADY_ACKNOWLEDGED,
    WASTE_AFTER_START_REQUIRED,
    DUPLICATE_REMAKE_FOR_WASTE,
    ORDER_NOT_FOUND,
    PORTION_NOT_FOUND,
    PORTION_INELIGIBLE,
    STATION_NOT_FOUND,
    CUSTOMER_DOUBLE_CHARGE_FORBIDDEN,
}

@Serializable
public sealed interface LocalKitchenRoutingResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val record: LocalKitchenRoutingViewV1) : LocalKitchenRoutingResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalKitchenRoutingRefusalV1) : LocalKitchenRoutingResultV1
}

@Serializable
public data class LocalKitchenRoutingQueryV1(public val recordId: DomainId)

@Serializable
public sealed interface LocalKitchenRoutingReadResultV1 {
    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalKitchenRoutingReadResultV1
    @Serializable @SerialName("FOUND")
    public data class Found(public val record: LocalKitchenRoutingViewV1) : LocalKitchenRoutingReadResultV1
}

public object LocalKitchenRoutingCodec {
    public val COMMAND: CommandKey = CommandKey("sales.kitchen-routing.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.kitchen-routing.read", 1)
    public const val KIND: String = "sales.kitchen-routing"
    public const val SCHEMA: String = "sales.kitchen-routing/v1"

    public fun command(operationId: OperationId, request: LocalKitchenRoutingRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalKitchenRoutingRequestV1): StoredBytes =
        localSalesEncode(request, LocalKitchenRoutingRequestV1.serializer(), 4_096)
    public fun decode(body: StoredBytes): LocalKitchenRoutingRequestV1 =
        localSalesDecode(body, LocalKitchenRoutingRequestV1.serializer(), 4_096)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun decodeResult(body: StoredBytes): LocalKitchenRoutingResultV1 =
        localSalesDecode(body, LocalKitchenRoutingResultV1.serializer(), 16_384)
    public fun read(recordId: DomainId): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(LocalKitchenRoutingQueryV1(recordId), LocalKitchenRoutingQueryV1.serializer(), 512))
    public fun decodeRead(body: StoredBytes): LocalKitchenRoutingReadResultV1 =
        localSalesDecode(body, LocalKitchenRoutingReadResultV1.serializer(), 16_384)

    internal fun result(value: LocalKitchenRoutingResultV1): StoredBytes =
        localSalesEncode(value, LocalKitchenRoutingResultV1.serializer(), 16_384)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("kitchen_routing", id)
    internal fun wasteRemakeClaim(originalWastePortionId: DomainId): ClaimKey =
        LocalSalesStoreProfile.unique("kitchen_waste_remake", originalWastePortionId)
    internal fun replacementRemakeClaim(replacementPortionId: DomainId): ClaimKey =
        LocalSalesStoreProfile.unique("kitchen_replacement_remake", replacementPortionId)
}

internal const val KITCHEN_STATION_CONFIG_KIND: String = "local.food.station"

/** Live or historical food order/portion/station facts used for referential validation. */
internal data class KitchenRoutingReferentialContext(
    val order: FoodBodyV1.Order? = null,
    val portion: FoodBodyV1? = null,
    val stationConfiguredOrIndexed: Boolean = false,
    val replacementPortion: FoodBodyV1? = null,
    val existingReplacementClaimOwner: DomainId? = null,
)

@Serializable
internal data class KitchenRoutingRecordV1(val scope: LocalSalesScope, val view: LocalKitchenRoutingViewV1)

internal suspend fun readKitchenRouting(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalKitchenRoutingViewV1>? =
    readKitchenRoutingFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readKitchenRouting(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalKitchenRoutingViewV1>? =
    readKitchenRoutingFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readKitchenRoutingFrom(
    scope: BranchScope,
    id: DomainId,
    readAgg: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalKitchenRoutingViewV1>? {
    val row = readAgg(LocalKitchenRoutingCodec.key(id))
    val claim = readClaim(LocalKitchenRoutingCodec.idClaim(id))
    requireLocalSalesSource((row == null) == (claim == null))
    if (row == null) return null
    requireLocalSalesSource(row.schema == LocalKitchenRoutingCodec.SCHEMA && claim == id)
    val rec = decodeLocalSalesSource(row.payload, KitchenRoutingRecordV1.serializer(), 16_384)
    requireLocalSalesSource(rec.scope.value() == scope && rec.view.recordId == id && rec.view.revision == row.domainRevision())
    return LocalSalesRow(row, rec.view)
}

internal suspend fun kitchenRoutingRequiredOwnerId(
    request: LocalKitchenRoutingRequestV1,
    actorId: DomainId,
    current: LocalKitchenRoutingViewV1?,
    observeOrder: suspend (DomainId) -> FoodBodyV1.Order?,
): DomainId = when (request) {
    is LocalKitchenRoutingRequestV1.EnqueueRoute ->
        observeOrder(request.orderId)?.ownerId ?: current?.recordedByActorId ?: actorId
    is LocalKitchenRoutingRequestV1.RecordWasteRemake ->
        observeOrder(request.orderId)?.ownerId ?: current?.recordedByActorId ?: actorId
    is LocalKitchenRoutingRequestV1.AcknowledgeRoute,
    is LocalKitchenRoutingRequestV1.RecordRouteFailure ->
        current?.let { observeOrder(it.orderId)?.ownerId ?: it.recordedByActorId } ?: actorId
}

internal fun kitchenRoutingAuthorizationRequirement(
    scope: BranchScope,
    request: LocalKitchenRoutingRequestV1,
    actorId: DomainId,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
    ownerId: DomainId = actorId,
): AuthorizationRequirement {
    val (revision, reason) = when (request) {
        is LocalKitchenRoutingRequestV1.EnqueueRoute -> Revision(0) to "kitchen.routing.enqueue"
        is LocalKitchenRoutingRequestV1.AcknowledgeRoute -> request.expectedRevision to "kitchen.routing.ack"
        is LocalKitchenRoutingRequestV1.RecordRouteFailure -> request.expectedRevision to "kitchen.routing.fail"
        is LocalKitchenRoutingRequestV1.RecordWasteRemake -> Revision(0) to "kitchen.remake.record"
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.recordId, revision, semanticDigest, operationId, reason),
        owner = OwnerConstraint.OwnerPrivate(ownerId),
    )
}

internal fun kitchenRoutingResources(recordId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> =
    setOf(
        RecoveryResourceKey(RecoveryResourceKind.KITCHEN_CUSTODY, recordId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
    )

internal fun proposeKitchenRouting(
    scope: BranchScope,
    actorId: DomainId,
    request: LocalKitchenRoutingRequestV1,
    current: LocalSalesRow<LocalKitchenRoutingViewV1>?,
    existingRemakeOwner: DomainId?,
    recordedAt: UtcInstant,
    originalWastePortion: FoodBodyV1? = null,
    legacyUncheckedPortionReplay: Boolean = false,
    referential: KitchenRoutingReferentialContext? = null,
    legacyOmitReplacementClaim: Boolean = false,
): ProposedOutcome {
    fun refuse(reason: LocalKitchenRoutingRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject("sales.kitchen-routing.refused",
            LocalKitchenRoutingCodec.result(LocalKitchenRoutingResultV1.Refused(reason)))
    fun write(next: LocalKitchenRoutingViewV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalKitchenRoutingCodec.key(next.recordId),
            before?.revision,
            LocalKitchenRoutingCodec.SCHEMA,
            localSalesEncode(KitchenRoutingRecordV1(LocalSalesScope.from(scope), next), KitchenRoutingRecordV1.serializer(), 16_384),
        )
    return when (request) {
        is LocalKitchenRoutingRequestV1.EnqueueRoute -> {
            if (current != null) return refuse(LocalKitchenRoutingRefusalV1.RECORD_ID_EXISTS)
            if (referential != null && !legacyUncheckedPortionReplay) {
                val order = referential.order
                if (order == null || order.closedByOperationId != null) {
                    return refuse(LocalKitchenRoutingRefusalV1.ORDER_NOT_FOUND)
                }
                val portionBody = referential.portion
                val (portionOrderId, preparation, routes) = when (portionBody) {
                    is FoodBodyV1.Portion -> Triple(portionBody.orderId, portionBody.preparation, portionBody.recipe.routes)
                    is FoodBodyV1.QuotedPortion -> Triple(portionBody.orderId, portionBody.preparation, null)
                    else -> return refuse(LocalKitchenRoutingRefusalV1.PORTION_NOT_FOUND)
                }
                if (portionOrderId != request.orderId || request.portionId !in order.portionIds) {
                    return refuse(LocalKitchenRoutingRefusalV1.PORTION_NOT_FOUND)
                }
                if (preparation.status in setOf(FoodPreparationStatus.CANCELLED_BEFORE_START, FoodPreparationStatus.WASTE_AFTER_START) ||
                    preparation.fulfillment != FoodFulfillmentStatus.NOT_HANDED_OVER
                ) {
                    return refuse(LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE)
                }
                val stationValid = if (routes != null) {
                    routes.any { it.stationId == request.stationId || it.routeKey == request.stationId }
                } else {
                    referential.stationConfiguredOrIndexed
                }
                if (!stationValid) {
                    return refuse(LocalKitchenRoutingRefusalV1.STATION_NOT_FOUND)
                }
            }
            val created = LocalKitchenRoutingViewV1(
                recordId = request.recordId,
                revision = Revision(0),
                kind = "ROUTING_ACK",
                orderId = request.orderId,
                portionId = request.portionId,
                stationId = request.stationId,
                sendOperationId = request.sendOperationId,
                deliveryMode = request.deliveryMode,
                incrementalSequence = request.incrementalSequence,
                ackState = LocalKitchenRoutingAckStateV1.QUEUED_FOR_STATION,
                recordedByActorId = actorId,
                createdAt = recordedAt,
                lastUpdatedAt = recordedAt,
            )
            ProposedOutcome.Apply(
                LocalKitchenRoutingCodec.result(LocalKitchenRoutingResultV1.Recorded(created)),
                listOf(write(created, null)),
                listOf(ClaimChange.Acquire(LocalKitchenRoutingCodec.idClaim(created.recordId), created.recordId)),
            )
        }
        is LocalKitchenRoutingRequestV1.AcknowledgeRoute -> {
            if (current == null) return refuse(LocalKitchenRoutingRefusalV1.NOT_FOUND)
            val v = current.value
            when {
                v.kind != "ROUTING_ACK" -> refuse(LocalKitchenRoutingRefusalV1.WRONG_RECORD_KIND)
                v.revision != request.expectedRevision -> refuse(LocalKitchenRoutingRefusalV1.STALE_REVISION)
                v.ackState == LocalKitchenRoutingAckStateV1.ACKNOWLEDGED_BY_STATION -> refuse(LocalKitchenRoutingRefusalV1.ALREADY_ACKNOWLEDGED)
                else -> {
                    val next = v.copy(
                        revision = v.revision.next(),
                        ackState = LocalKitchenRoutingAckStateV1.ACKNOWLEDGED_BY_STATION,
                        acknowledgedByDeviceId = request.stationDeviceId,
                        acknowledgedByActorId = actorId,
                        ticketReference = request.ticketReference,
                        lastUpdatedAt = recordedAt,
                    )
                    ProposedOutcome.Apply(
                        LocalKitchenRoutingCodec.result(LocalKitchenRoutingResultV1.Recorded(next)),
                        listOf(write(next, current.stored)),
                        emptyList(),
                    )
                }
            }
        }
        is LocalKitchenRoutingRequestV1.RecordRouteFailure -> {
            if (current == null) return refuse(LocalKitchenRoutingRefusalV1.NOT_FOUND)
            val v = current.value
            when {
                v.kind != "ROUTING_ACK" -> refuse(LocalKitchenRoutingRefusalV1.WRONG_RECORD_KIND)
                v.revision != request.expectedRevision -> refuse(LocalKitchenRoutingRefusalV1.STALE_REVISION)
                v.ackState == LocalKitchenRoutingAckStateV1.ACKNOWLEDGED_BY_STATION -> refuse(LocalKitchenRoutingRefusalV1.ALREADY_ACKNOWLEDGED)
                else -> {
                    val next = v.copy(
                        revision = v.revision.next(),
                        ackState = LocalKitchenRoutingAckStateV1.DELIVERY_FAILED_RETRYABLE,
                        failureCount = v.failureCount + 1L,
                        lastFailureReason = request.failureReason,
                        lastUpdatedAt = recordedAt,
                    )
                    ProposedOutcome.Apply(
                        LocalKitchenRoutingCodec.result(LocalKitchenRoutingResultV1.Recorded(next)),
                        listOf(write(next, current.stored)),
                        emptyList(),
                    )
                }
            }
        }
        is LocalKitchenRoutingRequestV1.RecordWasteRemake -> {
            if (current != null) return refuse(LocalKitchenRoutingRefusalV1.RECORD_ID_EXISTS)
            if (request.chargeCustomer && !legacyUncheckedPortionReplay) {
                return refuse(LocalKitchenRoutingRefusalV1.CUSTOMER_DOUBLE_CHARGE_FORBIDDEN)
            }
            val effectivePortion = originalWastePortion ?: referential?.portion
            if (referential != null && !legacyUncheckedPortionReplay) {
                val order = referential.order
                if (order == null || order.closedByOperationId != null) {
                    return refuse(LocalKitchenRoutingRefusalV1.ORDER_NOT_FOUND)
                }
                if (effectivePortion == null || request.originalWastePortionId !in order.portionIds) {
                    return refuse(LocalKitchenRoutingRefusalV1.PORTION_NOT_FOUND)
                }
                val replacement = referential.replacementPortion
                if (replacement != null) {
                    val (repOrderId, repPrep) = when (replacement) {
                        is FoodBodyV1.Portion -> replacement.orderId to replacement.preparation
                        is FoodBodyV1.QuotedPortion -> replacement.orderId to replacement.preparation
                        else -> return refuse(LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE)
                    }
                    if (repOrderId != request.orderId ||
                        repPrep.status in setOf(FoodPreparationStatus.CANCELLED_BEFORE_START, FoodPreparationStatus.WASTE_AFTER_START)
                    ) {
                        return refuse(LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE)
                    }
                }
            }
            val wasteAfterStartConfirmed = when (effectivePortion) {
                is FoodBodyV1.Portion ->
                    effectivePortion.orderId == request.orderId &&
                        effectivePortion.preparation.status == FoodPreparationStatus.WASTE_AFTER_START &&
                        request.originalStartedAndDiscarded
                is FoodBodyV1.QuotedPortion ->
                    effectivePortion.orderId == request.orderId &&
                        effectivePortion.preparation.status == FoodPreparationStatus.WASTE_AFTER_START &&
                        request.originalStartedAndDiscarded
                null -> legacyUncheckedPortionReplay && request.originalStartedAndDiscarded
                else -> false
            }
            val duplicateReplacement = referential?.existingReplacementClaimOwner != null
            when {
                !wasteAfterStartConfirmed -> refuse(LocalKitchenRoutingRefusalV1.WASTE_AFTER_START_REQUIRED)
                existingRemakeOwner != null || duplicateReplacement -> refuse(LocalKitchenRoutingRefusalV1.DUPLICATE_REMAKE_FOR_WASTE)
                else -> {
                    val created = LocalKitchenRoutingViewV1(
                        recordId = request.recordId,
                        revision = Revision(0),
                        kind = "WASTE_REMAKE",
                        orderId = request.orderId,
                        portionId = request.originalWastePortionId,
                        replacementPortionId = request.replacementPortionId,
                        consumedWastePreserved = true,
                        chargeCustomer = if (legacyUncheckedPortionReplay) request.chargeCustomer else false,
                        wasteReason = request.wasteReason,
                        recordedByActorId = actorId,
                        createdAt = recordedAt,
                        lastUpdatedAt = recordedAt,
                    )
                    val claims = buildList {
                        add(ClaimChange.Acquire(LocalKitchenRoutingCodec.idClaim(created.recordId), created.recordId))
                        add(ClaimChange.Acquire(LocalKitchenRoutingCodec.wasteRemakeClaim(request.originalWastePortionId), created.recordId))
                        if (!legacyOmitReplacementClaim) {
                            add(ClaimChange.Acquire(LocalKitchenRoutingCodec.replacementRemakeClaim(request.replacementPortionId), created.recordId))
                        }
                    }
                    ProposedOutcome.Apply(
                        LocalKitchenRoutingCodec.result(LocalKitchenRoutingResultV1.Recorded(created)),
                        listOf(write(created, null)),
                        claims,
                    )
                }
            }
        }
    }
}

public class LocalKitchenRoutingHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalKitchenRoutingCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalKitchenRoutingCodec.KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalKitchenRoutingCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalKitchenRoutingCodec.decode(normalized)
        fun refuseOutcome(reason: LocalKitchenRoutingRefusalV1): ProposedOutcome.Reject =
            ProposedOutcome.Reject(
                "sales.kitchen-routing.refused",
                LocalKitchenRoutingCodec.result(LocalKitchenRoutingResultV1.Refused(reason)),
            )
        val resources = kitchenRoutingResources(request.recordId, context.originalActorId)
        val current: LocalSalesRow<LocalKitchenRoutingViewV1>?
        val existingRemakeOwner: DomainId?
        val originalWastePortion: FoodBodyV1?
        val referential: KitchenRoutingReferentialContext?
        val requiredOwner: DomainId
        try {
            current = readKitchenRouting(view, request.recordId)
            existingRemakeOwner = if (request is LocalKitchenRoutingRequestV1.RecordWasteRemake)
                view.claim(LocalKitchenRoutingCodec.wasteRemakeClaim(request.originalWastePortionId)) else null
            originalWastePortion = if (request is LocalKitchenRoutingRequestV1.RecordWasteRemake)
                foodObserveRow(view, LocalFoodProfileV1.PORTION, request.originalWastePortionId)?.envelope?.body else null
            referential = when (request) {
                is LocalKitchenRoutingRequestV1.EnqueueRoute -> {
                    val orderRow = foodObserveRow(view, LocalFoodProfileV1.ORDER, request.orderId)
                    val order = orderRow?.takeIf { it.row.schema != LocalFoodMergedProfileV1.ORDER_SCHEMA }?.envelope?.body as? FoodBodyV1.Order
                    val portion = foodObserveRow(view, LocalFoodProfileV1.PORTION, request.portionId)?.envelope?.body
                    val stationConfigured = view.aggregate(AggregateKey(KITCHEN_STATION_CONFIG_KIND, request.stationId)) != null
                    val stationIndexed = foodObserveRow(view, LocalFoodProfileV1.STATION_INDEX, request.stationId) != null
                    KitchenRoutingReferentialContext(
                        order = order,
                        portion = portion,
                        stationConfiguredOrIndexed = stationConfigured || stationIndexed,
                    )
                }
                is LocalKitchenRoutingRequestV1.RecordWasteRemake -> {
                    val orderRow = foodObserveRow(view, LocalFoodProfileV1.ORDER, request.orderId)
                    val order = orderRow?.takeIf { it.row.schema != LocalFoodMergedProfileV1.ORDER_SCHEMA }?.envelope?.body as? FoodBodyV1.Order
                    val replacementPortion = foodObserveRow(view, LocalFoodProfileV1.PORTION, request.replacementPortionId)?.envelope?.body
                    val existingReplacementOwner = view.claim(LocalKitchenRoutingCodec.replacementRemakeClaim(request.replacementPortionId))
                    KitchenRoutingReferentialContext(
                        order = order,
                        portion = originalWastePortion,
                        replacementPortion = replacementPortion,
                        existingReplacementClaimOwner = existingReplacementOwner,
                    )
                }
                else -> null
            }
            requiredOwner = kitchenRoutingRequiredOwnerId(
                request = request,
                actorId = context.originalActorId,
                current = current?.value,
                observeOrder = { orderId -> foodObserveRow(view, LocalFoodProfileV1.ORDER, orderId)?.envelope?.body as? FoodBodyV1.Order },
            )
        } catch (_: LocalSalesSourceUnavailable) {
            val req = kitchenRoutingAuthorizationRequirement(context.scope, request, context.originalActorId, context.operationId, context.semanticDigest)
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    refuseOutcome(LocalKitchenRoutingRefusalV1.NOT_FOUND)
            }
        } catch (_: FoodCapacityExceeded) {
            val req = kitchenRoutingAuthorizationRequirement(context.scope, request, context.originalActorId, context.operationId, context.semanticDigest)
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    refuseOutcome(LocalKitchenRoutingRefusalV1.NOT_FOUND)
            }
        } catch (_: LocalStockHydrationCapacityUnavailable) {
            val req = kitchenRoutingAuthorizationRequirement(context.scope, request, context.originalActorId, context.operationId, context.semanticDigest)
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    refuseOutcome(LocalKitchenRoutingRefusalV1.NOT_FOUND)
            }
        } catch (rejected: LocalStockRejected) {
            if (rejected.failure.isStorageCorruption()) throw rejected
            val req = kitchenRoutingAuthorizationRequirement(context.scope, request, context.originalActorId, context.operationId, context.semanticDigest)
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    refuseOutcome(LocalKitchenRoutingRefusalV1.NOT_FOUND)
            }
        }
        val req = kitchenRoutingAuthorizationRequirement(
            context.scope, request, context.originalActorId, context.operationId, context.semanticDigest, requiredOwner,
        )
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return try {
                    proposeKitchenRouting(
                        context.scope, context.originalActorId, request, current, existingRemakeOwner, recordedAt,
                        originalWastePortion = originalWastePortion,
                        referential = referential,
                    )
                } catch (_: LocalSalesWireCapacityExceeded) {
                    refuseOutcome(LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE)
                } catch (_: LocalSalesCapacityExceeded) {
                    refuseOutcome(LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE)
                } catch (_: SalesRuleViolation) {
                    refuseOutcome(LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE)
                } catch (_: ArithmeticException) {
                    refuseOutcome(LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE)
                }
            }
        }
    }
}

public class LocalKitchenRoutingReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalKitchenRoutingCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalKitchenRoutingQueryV1.serializer(), 512),
            LocalKitchenRoutingQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalKitchenRoutingQueryV1.serializer(), 512)
        val found = readKitchenRouting(view, query.recordId)?.value
        val ownerId = found?.let { rec ->
            (foodObserveRow(view, LocalFoodProfileV1.ORDER, rec.orderId)?.envelope?.body as? FoodBodyV1.Order)?.ownerId
                ?: rec.recordedByActorId
        } ?: context.actorId
        val result: LocalKitchenRoutingReadResultV1 = if (found == null) LocalKitchenRoutingReadResultV1.NotFound
            else LocalKitchenRoutingReadResultV1.Found(found)
        val binding = ActionBinding(query.recordId, Revision(0), context.semanticDigest, null, "kitchen.routing.read")
        val required = listOf(AuthorizationRequirement(
            Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM),
            context.scope, binding, owner = OwnerConstraint.OwnerPrivate(ownerId),
        ))
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(result, LocalKitchenRoutingReadResultV1.serializer(), 16_384)
            }
        }
    }
}
