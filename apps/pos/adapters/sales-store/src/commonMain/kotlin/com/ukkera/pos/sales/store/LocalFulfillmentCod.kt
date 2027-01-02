package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Retail & food fulfillment custody, courier COD collection/remittance, and failed delivery /
 * abandoned pickup handling (LF-FULFIL-01/02/03, #31, #174, #175, #177).
 *
 * - Courier COD custody is completely separate from cashier cash drawers; remitting COD never
 *   creates a second sale.
 * - Prepared food on failed delivery / abandoned pickup NEVER auto-restocks.
 */
@Serializable
public enum class LocalFulfillmentChannelV1 { DINE_IN, TAKEAWAY, PAID_PICKUP, DELIVERY }

@Serializable
public enum class LocalFulfillmentStateV1 {
    PENDING_HANDOVER,
    OUT_FOR_DELIVERY,
    SERVED_OR_PICKED_UP,
    DELIVERED,
    DELIVERY_FAILED,
    ABANDONED_PICKUP,
}

@Serializable
public enum class LocalFailedGoodsDispositionV1 {
    PACKAGED_INSPECT_REQUIRED,
    PREPARED_FOOD_WASTE_NO_RESTOCK,
}

@Serializable
public enum class LocalCodCustodyStateV1 {
    NOT_APPLICABLE,
    AWAITING_COURIER_COLLECTION,
    HELD_BY_COURIER,
    REMITTED_TO_BRANCH,
}

@Serializable
public data class LocalDeliveryDestinationV1(
    public val recipientName: String,
    public val contactReference: String,
    public val deliveryAddress: String,
) {
    init {
        require(recipientName.isNotBlank() && recipientName.length <= 80 && recipientName.none { it.isISOControl() })
        require(contactReference.isNotBlank() && contactReference.length <= 48 && contactReference.none { it.isISOControl() })
        require(deliveryAddress.isNotBlank() && deliveryAddress.length <= 160 && deliveryAddress.none { it.isISOControl() })
    }
}

@Serializable
public sealed interface LocalFulfillmentRequestV1 {
    public val fulfillmentId: DomainId

    @Serializable @SerialName("CREATE")
    public data class Create(
        override val fulfillmentId: DomainId,
        public val sourceDocumentId: DomainId,
        public val channel: LocalFulfillmentChannelV1,
        public val preparedFood: Boolean,
        public val totalQuantity: Long,
        public val destination: LocalDeliveryDestinationV1? = null,
        public val pickupOrTableReference: String? = null,
        public val courierActorId: DomainId? = null,
        public val courierCodEnabled: Boolean = false,
        public val codExpectedAmount: Money? = null,
        public val prepaidAmount: Money? = null,
    ) : LocalFulfillmentRequestV1 {
        init {
            require(totalQuantity in 1L..10_000L)
            require(channel != LocalFulfillmentChannelV1.DELIVERY || destination != null)
            require(codExpectedAmount == null || codExpectedAmount.minor > 0L)
            require(prepaidAmount == null || prepaidAmount.minor >= 0L)
            require(pickupOrTableReference == null || pickupOrTableReference.length in 1..48 && pickupOrTableReference.none { it.isISOControl() })
        }
    }

    @Serializable @SerialName("DISPATCH_DELIVERY")
    public data class DispatchDelivery(
        override val fulfillmentId: DomainId,
        public val expectedRevision: Revision,
        public val courierActorId: DomainId,
        public val quantity: Long,
    ) : LocalFulfillmentRequestV1 {
        init { require(quantity in 1L..10_000L) }
    }

    @Serializable @SerialName("COMPLETE_HANDOVER")
    public data class CompleteHandover(
        override val fulfillmentId: DomainId,
        public val expectedRevision: Revision,
        public val quantity: Long,
    ) : LocalFulfillmentRequestV1 {
        init { require(quantity in 1L..10_000L) }
    }

    @Serializable @SerialName("RECORD_FAILURE")
    public data class RecordFailure(
        override val fulfillmentId: DomainId,
        public val expectedRevision: Revision,
        public val abandonedPickup: Boolean,
        public val failedQuantity: Long,
        public val disposition: LocalFailedGoodsDispositionV1,
        public val feeRefundDecision: String,
        public val reason: String,
    ) : LocalFulfillmentRequestV1 {
        init {
            require(failedQuantity in 1L..10_000L)
            require(feeRefundDecision.length in 1..64 && feeRefundDecision.none { it.isISOControl() })
            require(reason.length in 1..128 && reason.none { it.isISOControl() })
        }
    }

    /** Identified courier collects COD cash & gives change in courier's OWN custody (never a cashier drawer). */
    @Serializable @SerialName("COLLECT_COD")
    public data class CollectCod(
        override val fulfillmentId: DomainId,
        public val expectedRevision: Revision,
        public val codCollectionId: DomainId,
        public val cashTendered: Money,
        public val changeGiven: Money,
    ) : LocalFulfillmentRequestV1 {
        init {
            require(cashTendered.currency == changeGiven.currency)
            require(cashTendered.minor > 0L && changeGiven.minor >= 0L && cashTendered.minor > changeGiven.minor)
        }
    }

    /** Courier remits collected COD cash to branch custody; NEVER creates a second sale. */
    @Serializable @SerialName("REMIT_COD")
    public data class RemitCod(
        override val fulfillmentId: DomainId,
        public val expectedRevision: Revision,
        public val remittanceId: DomainId,
        public val receivingCustodyId: DomainId,
        public val remittedAmount: Money,
    ) : LocalFulfillmentRequestV1 {
        init { require(remittedAmount.minor > 0L) }
    }
}

@Serializable
public data class LocalFulfillmentViewV1(
    public val fulfillmentId: DomainId,
    public val revision: Revision,
    public val sourceDocumentId: DomainId,
    public val channel: LocalFulfillmentChannelV1,
    public val preparedFood: Boolean,
    public val state: LocalFulfillmentStateV1,
    public val totalQuantity: Long,
    public val outForDeliveryQuantity: Long,
    public val deliveredOrServedQuantity: Long,
    public val failedQuantity: Long,
    public val destination: LocalDeliveryDestinationV1? = null,
    public val pickupOrTableReference: String? = null,
    public val courierActorId: DomainId? = null,
    public val courierCodEnabled: Boolean,
    public val codExpectedAmount: Money? = null,
    public val prepaidAmount: Money? = null,
    public val codState: LocalCodCustodyStateV1,
    public val codCollectionId: DomainId? = null,
    public val codCashTendered: Money? = null,
    public val codChangeGiven: Money? = null,
    public val codCollectedNet: Money? = null,
    public val codRemittanceId: DomainId? = null,
    public val codReceivingCustodyId: DomainId? = null,
    public val failedDisposition: LocalFailedGoodsDispositionV1? = null,
    public val feeRefundDecision: String? = null,
    public val failureReason: String? = null,
    public val ownerActorId: DomainId,
    public val createdAt: UtcInstant,
    public val lastUpdatedAt: UtcInstant,
)

@Serializable
public enum class LocalFulfillmentRefusalV1 {
    FULFILLMENT_ID_EXISTS,
    NOT_FOUND,
    STALE_REVISION,
    INVALID_TRANSITION,
    QUANTITY_EXCEEDED,
    PREPARED_FOOD_CANNOT_RESTOCK,
    COURIER_COD_DISABLED,
    COURIER_REQUIRED,
    COD_AMOUNT_MISMATCH,
    COD_ALREADY_COLLECTED,
    COD_NOT_COLLECTED,
    COD_ALREADY_REMITTED,
    DUPLICATE_COD_COLLECTION,
    DUPLICATE_COD_REMITTANCE,
}

@Serializable
public sealed interface LocalFulfillmentResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val fulfillment: LocalFulfillmentViewV1) : LocalFulfillmentResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalFulfillmentRefusalV1) : LocalFulfillmentResultV1
}

@Serializable
public data class LocalFulfillmentQueryV1(public val fulfillmentId: DomainId)

@Serializable
public sealed interface LocalFulfillmentReadResultV1 {
    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalFulfillmentReadResultV1
    @Serializable @SerialName("FOUND")
    public data class Found(public val fulfillment: LocalFulfillmentViewV1) : LocalFulfillmentReadResultV1
}

public object LocalFulfillmentCodec {
    public val COMMAND: CommandKey = CommandKey("sales.fulfillment-cod.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.fulfillment-cod.read", 1)
    public const val KIND: String = "sales.fulfillment-cod"
    public const val SCHEMA: String = "sales.fulfillment-cod/v1"

    public fun command(operationId: OperationId, request: LocalFulfillmentRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalFulfillmentRequestV1): StoredBytes =
        localSalesEncode(request, LocalFulfillmentRequestV1.serializer(), 4_096)
    public fun decode(body: StoredBytes): LocalFulfillmentRequestV1 =
        localSalesDecode(body, LocalFulfillmentRequestV1.serializer(), 4_096)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun decodeResult(body: StoredBytes): LocalFulfillmentResultV1 =
        localSalesDecode(body, LocalFulfillmentResultV1.serializer(), 16_384)
    public fun read(fulfillmentId: DomainId): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(LocalFulfillmentQueryV1(fulfillmentId), LocalFulfillmentQueryV1.serializer(), 512))
    public fun decodeRead(body: StoredBytes): LocalFulfillmentReadResultV1 =
        localSalesDecode(body, LocalFulfillmentReadResultV1.serializer(), 16_384)

    internal fun result(value: LocalFulfillmentResultV1): StoredBytes =
        localSalesEncode(value, LocalFulfillmentResultV1.serializer(), 16_384)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("fulfillment_cod", id)
    internal fun codCollectionClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("fulfillment_cod_collection", id)
    internal fun codRemittanceClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("fulfillment_cod_remittance", id)
}

@Serializable
internal data class FulfillmentRecordV1(val scope: LocalSalesScope, val view: LocalFulfillmentViewV1)

internal suspend fun readFulfillment(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalFulfillmentViewV1>? =
    readFulfillmentFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readFulfillment(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalFulfillmentViewV1>? =
    readFulfillmentFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readFulfillmentFrom(
    scope: BranchScope,
    id: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claimLookup: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalFulfillmentViewV1>? {
    val row = aggregate(LocalFulfillmentCodec.key(id))
    val claim = claimLookup(LocalFulfillmentCodec.idClaim(id))
    if (row == null) {
        requireLocalSalesSource(claim == null)
        return null
    }
    requireLocalSalesSource(row.schema == LocalFulfillmentCodec.SCHEMA && claim == id)
    val record = decodeLocalSalesSource(row.payload, FulfillmentRecordV1.serializer(), 16_384)
    requireLocalSalesSource(record.scope.value() == scope && record.view.fulfillmentId == id && record.view.revision == row.domainRevision())
    return LocalSalesRow(row, record.view)
}

internal fun fulfillmentAuthorizationRequirement(
    scope: BranchScope,
    request: LocalFulfillmentRequestV1,
    actorId: DomainId,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
    current: LocalFulfillmentViewV1? = null,
): AuthorizationRequirement {
    val (rev, reason) = when (request) {
        is LocalFulfillmentRequestV1.Create -> Revision(0) to "fulfillment.create"
        is LocalFulfillmentRequestV1.DispatchDelivery -> request.expectedRevision to "fulfillment.dispatch"
        is LocalFulfillmentRequestV1.CompleteHandover -> request.expectedRevision to "fulfillment.complete"
        is LocalFulfillmentRequestV1.RecordFailure -> request.expectedRevision to "fulfillment.fail"
        is LocalFulfillmentRequestV1.CollectCod -> request.expectedRevision to "fulfillment.cod.collect"
        is LocalFulfillmentRequestV1.RemitCod -> request.expectedRevision to "fulfillment.cod.remit"
    }
    val requiredOwner = when (request) {
        is LocalFulfillmentRequestV1.Create -> actorId
        is LocalFulfillmentRequestV1.CollectCod, is LocalFulfillmentRequestV1.RemitCod ->
            current?.courierActorId ?: current?.ownerActorId ?: actorId
        is LocalFulfillmentRequestV1.DispatchDelivery,
        is LocalFulfillmentRequestV1.CompleteHandover,
        is LocalFulfillmentRequestV1.RecordFailure -> current?.ownerActorId ?: actorId
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.DELIVERY_ASSIGNMENT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.fulfillmentId, rev, semanticDigest, operationId, reason),
        owner = OwnerConstraint.OwnerPrivate(requiredOwner),
    )
}

internal fun fulfillmentResources(fulfillmentId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> =
    setOf(
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, fulfillmentId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
    )

internal fun proposeFulfillment(
    scope: BranchScope,
    actorId: DomainId,
    request: LocalFulfillmentRequestV1,
    current: LocalSalesRow<LocalFulfillmentViewV1>?,
    recordedAt: UtcInstant,
    codReferenceAlreadyClaimed: Boolean = false,
): ProposedOutcome {
    fun refuse(reason: LocalFulfillmentRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject("sales.fulfillment-cod.refused",
            LocalFulfillmentCodec.result(LocalFulfillmentResultV1.Refused(reason)))
    fun write(next: LocalFulfillmentViewV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalFulfillmentCodec.key(next.fulfillmentId),
            before?.revision,
            LocalFulfillmentCodec.SCHEMA,
            localSalesEncode(FulfillmentRecordV1(LocalSalesScope.from(scope), next), FulfillmentRecordV1.serializer(), 16_384),
        )

    return when (request) {
        is LocalFulfillmentRequestV1.Create -> when {
            current != null -> refuse(LocalFulfillmentRefusalV1.FULFILLMENT_ID_EXISTS)
            request.codExpectedAmount != null && !request.courierCodEnabled ->
                refuse(LocalFulfillmentRefusalV1.COURIER_COD_DISABLED)
            else -> {
                val created = LocalFulfillmentViewV1(
                    fulfillmentId = request.fulfillmentId,
                    revision = Revision(0),
                    sourceDocumentId = request.sourceDocumentId,
                    channel = request.channel,
                    preparedFood = request.preparedFood,
                    state = LocalFulfillmentStateV1.PENDING_HANDOVER,
                    totalQuantity = request.totalQuantity,
                    outForDeliveryQuantity = 0L,
                    deliveredOrServedQuantity = 0L,
                    failedQuantity = 0L,
                    destination = request.destination,
                    pickupOrTableReference = request.pickupOrTableReference,
                    courierActorId = request.courierActorId,
                    courierCodEnabled = request.courierCodEnabled,
                    codExpectedAmount = request.codExpectedAmount,
                    prepaidAmount = request.prepaidAmount,
                    codState = if (request.codExpectedAmount != null) LocalCodCustodyStateV1.AWAITING_COURIER_COLLECTION
                    else LocalCodCustodyStateV1.NOT_APPLICABLE,
                    ownerActorId = actorId,
                    createdAt = recordedAt,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalFulfillmentCodec.result(LocalFulfillmentResultV1.Recorded(created)),
                    listOf(write(created, null)),
                    listOf(ClaimChange.Acquire(LocalFulfillmentCodec.idClaim(created.fulfillmentId), created.fulfillmentId)),
                )
            }
        }
        is LocalFulfillmentRequestV1.DispatchDelivery -> when {
            current == null -> refuse(LocalFulfillmentRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalFulfillmentRefusalV1.STALE_REVISION)
            current.value.channel != LocalFulfillmentChannelV1.DELIVERY ||
                current.value.state !in setOf(LocalFulfillmentStateV1.PENDING_HANDOVER, LocalFulfillmentStateV1.OUT_FOR_DELIVERY) ->
                refuse(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
            current.value.outForDeliveryQuantity + current.value.deliveredOrServedQuantity + current.value.failedQuantity + request.quantity > current.value.totalQuantity ->
                refuse(LocalFulfillmentRefusalV1.QUANTITY_EXCEEDED)
            else -> {
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    state = LocalFulfillmentStateV1.OUT_FOR_DELIVERY,
                    courierActorId = request.courierActorId,
                    outForDeliveryQuantity = current.value.outForDeliveryQuantity + request.quantity,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalFulfillmentCodec.result(LocalFulfillmentResultV1.Recorded(updated)),
                    listOf(write(updated, current.stored)),
                    emptyList(),
                )
            }
        }
        is LocalFulfillmentRequestV1.CompleteHandover -> when {
            current == null -> refuse(LocalFulfillmentRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalFulfillmentRefusalV1.STALE_REVISION)
            current.value.state !in setOf(LocalFulfillmentStateV1.PENDING_HANDOVER, LocalFulfillmentStateV1.OUT_FOR_DELIVERY) ->
                refuse(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
            current.value.channel == LocalFulfillmentChannelV1.DELIVERY && request.quantity > current.value.outForDeliveryQuantity ->
                refuse(LocalFulfillmentRefusalV1.QUANTITY_EXCEEDED)
            current.value.channel != LocalFulfillmentChannelV1.DELIVERY &&
                current.value.deliveredOrServedQuantity + current.value.failedQuantity + request.quantity > current.value.totalQuantity ->
                refuse(LocalFulfillmentRefusalV1.QUANTITY_EXCEEDED)
            else -> {
                val nextDelivered = current.value.deliveredOrServedQuantity + request.quantity
                val nextOut = if (current.value.channel == LocalFulfillmentChannelV1.DELIVERY)
                    current.value.outForDeliveryQuantity - request.quantity else current.value.outForDeliveryQuantity
                val nextState = when {
                    nextDelivered + current.value.failedQuantity == current.value.totalQuantity ->
                        if (current.value.channel == LocalFulfillmentChannelV1.DELIVERY)
                            LocalFulfillmentStateV1.DELIVERED else LocalFulfillmentStateV1.SERVED_OR_PICKED_UP
                    nextOut > 0L -> LocalFulfillmentStateV1.OUT_FOR_DELIVERY
                    else -> LocalFulfillmentStateV1.PENDING_HANDOVER
                }
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    state = nextState,
                    outForDeliveryQuantity = nextOut,
                    deliveredOrServedQuantity = nextDelivered,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalFulfillmentCodec.result(LocalFulfillmentResultV1.Recorded(updated)),
                    listOf(write(updated, current.stored)),
                    emptyList(),
                )
            }
        }
        is LocalFulfillmentRequestV1.RecordFailure -> when {
            current == null -> refuse(LocalFulfillmentRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalFulfillmentRefusalV1.STALE_REVISION)
            current.value.state !in setOf(LocalFulfillmentStateV1.PENDING_HANDOVER, LocalFulfillmentStateV1.OUT_FOR_DELIVERY) ->
                refuse(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
            request.abandonedPickup && current.value.channel == LocalFulfillmentChannelV1.DELIVERY ->
                refuse(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
            !request.abandonedPickup && current.value.channel != LocalFulfillmentChannelV1.DELIVERY ->
                refuse(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
            !request.abandonedPickup && current.value.outForDeliveryQuantity <= 0L ->
                refuse(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
            current.value.preparedFood && request.disposition != LocalFailedGoodsDispositionV1.PREPARED_FOOD_WASTE_NO_RESTOCK ->
                refuse(LocalFulfillmentRefusalV1.PREPARED_FOOD_CANNOT_RESTOCK)
            current.value.outForDeliveryQuantity > 0L && request.failedQuantity > current.value.outForDeliveryQuantity ->
                refuse(LocalFulfillmentRefusalV1.QUANTITY_EXCEEDED)
            checkedAddNonNegative(current.value.failedQuantity, request.failedQuantity)
                ?.let { checkedAddNonNegative(current.value.deliveredOrServedQuantity, it) }
                ?.let { it <= current.value.totalQuantity } != true ->
                refuse(LocalFulfillmentRefusalV1.QUANTITY_EXCEEDED)
            else -> {
                val nextFailed = current.value.failedQuantity + request.failedQuantity
                val nextOut = (current.value.outForDeliveryQuantity - request.failedQuantity).coerceAtLeast(0L)
                val nextState = when {
                    current.value.deliveredOrServedQuantity + nextFailed == current.value.totalQuantity ->
                        if (request.abandonedPickup) LocalFulfillmentStateV1.ABANDONED_PICKUP else LocalFulfillmentStateV1.DELIVERY_FAILED
                    nextOut > 0L -> LocalFulfillmentStateV1.OUT_FOR_DELIVERY
                    else -> LocalFulfillmentStateV1.PENDING_HANDOVER
                }
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    state = nextState,
                    outForDeliveryQuantity = nextOut,
                    failedQuantity = nextFailed,
                    failedDisposition = request.disposition,
                    feeRefundDecision = request.feeRefundDecision,
                    failureReason = request.reason,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalFulfillmentCodec.result(LocalFulfillmentResultV1.Recorded(updated)),
                    listOf(write(updated, current.stored)),
                    emptyList(),
                )
            }
        }
        is LocalFulfillmentRequestV1.CollectCod -> when {
            current == null -> refuse(LocalFulfillmentRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalFulfillmentRefusalV1.STALE_REVISION)
            current.value.state !in setOf(LocalFulfillmentStateV1.OUT_FOR_DELIVERY, LocalFulfillmentStateV1.DELIVERED) ->
                refuse(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
            !current.value.courierCodEnabled || current.value.codExpectedAmount == null ->
                refuse(LocalFulfillmentRefusalV1.COURIER_COD_DISABLED)
            current.value.courierActorId == null -> refuse(LocalFulfillmentRefusalV1.COURIER_REQUIRED)
            current.value.codState != LocalCodCustodyStateV1.AWAITING_COURIER_COLLECTION ->
                refuse(LocalFulfillmentRefusalV1.COD_ALREADY_COLLECTED)
            codReferenceAlreadyClaimed -> refuse(LocalFulfillmentRefusalV1.DUPLICATE_COD_COLLECTION)
            request.cashTendered.currency != current.value.codExpectedAmount.currency ||
                (request.cashTendered.minor - request.changeGiven.minor) != current.value.codExpectedAmount.minor ->
                refuse(LocalFulfillmentRefusalV1.COD_AMOUNT_MISMATCH)
            else -> {
                val net = Money(request.cashTendered.currency, request.cashTendered.minor - request.changeGiven.minor)
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    codState = LocalCodCustodyStateV1.HELD_BY_COURIER,
                    codCollectionId = request.codCollectionId,
                    codCashTendered = request.cashTendered,
                    codChangeGiven = request.changeGiven,
                    codCollectedNet = net,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalFulfillmentCodec.result(LocalFulfillmentResultV1.Recorded(updated)),
                    listOf(write(updated, current.stored)),
                    listOf(ClaimChange.Acquire(LocalFulfillmentCodec.codCollectionClaim(request.codCollectionId), current.value.fulfillmentId)),
                )
            }
        }
        is LocalFulfillmentRequestV1.RemitCod -> when {
            current == null -> refuse(LocalFulfillmentRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalFulfillmentRefusalV1.STALE_REVISION)
            current.value.codState == LocalCodCustodyStateV1.REMITTED_TO_BRANCH ->
                refuse(LocalFulfillmentRefusalV1.COD_ALREADY_REMITTED)
            current.value.codState != LocalCodCustodyStateV1.HELD_BY_COURIER || current.value.codCollectedNet == null ->
                refuse(LocalFulfillmentRefusalV1.COD_NOT_COLLECTED)
            codReferenceAlreadyClaimed -> refuse(LocalFulfillmentRefusalV1.DUPLICATE_COD_REMITTANCE)
            request.remittedAmount != current.value.codCollectedNet ->
                refuse(LocalFulfillmentRefusalV1.COD_AMOUNT_MISMATCH)
            else -> {
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    codState = LocalCodCustodyStateV1.REMITTED_TO_BRANCH,
                    codRemittanceId = request.remittanceId,
                    codReceivingCustodyId = request.receivingCustodyId,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalFulfillmentCodec.result(LocalFulfillmentResultV1.Recorded(updated)),
                    listOf(write(updated, current.stored)),
                    listOf(ClaimChange.Acquire(LocalFulfillmentCodec.codRemittanceClaim(request.remittanceId), current.value.fulfillmentId)),
                )
            }
        }
    }
}

public class LocalFulfillmentHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalFulfillmentCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalFulfillmentCodec.KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalFulfillmentCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalFulfillmentCodec.decode(normalized)
        fun refuseOutcome(reason: LocalFulfillmentRefusalV1): ProposedOutcome.Reject =
            ProposedOutcome.Reject("sales.fulfillment-cod.refused",
                LocalFulfillmentCodec.result(LocalFulfillmentResultV1.Refused(reason)))
        val res = fulfillmentResources(request.fulfillmentId, context.originalActorId)
        val current = try { readFulfillment(view, request.fulfillmentId) }
            catch (_: LocalSalesSourceUnavailable) {
                val req = fulfillmentAuthorizationRequirement(context.scope, request, context.originalActorId, context.operationId, context.semanticDigest, null)
                return object : PreparedMutation() {
                    override val requirement: AuthorizationRequirement = req
                    override val affectedResources: Set<RecoveryResourceKey> = res
                    override val allowsActionApproval: Boolean = false
                    override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                        refuseOutcome(LocalFulfillmentRefusalV1.NOT_FOUND)
                }
            }
        val codClaimUsed = when (request) {
            is LocalFulfillmentRequestV1.CollectCod -> view.claim(LocalFulfillmentCodec.codCollectionClaim(request.codCollectionId)) != null
            is LocalFulfillmentRequestV1.RemitCod -> view.claim(LocalFulfillmentCodec.codRemittanceClaim(request.remittanceId)) != null
            else -> false
        }
        val req = fulfillmentAuthorizationRequirement(
            context.scope, request, context.originalActorId, context.operationId, context.semanticDigest, current?.value,
        )
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = res
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return try {
                    proposeFulfillment(context.scope, context.originalActorId, request, current, recordedAt, codClaimUsed)
                } catch (_: LocalSalesWireCapacityExceeded) {
                    refuseOutcome(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
                } catch (_: LocalSalesCapacityExceeded) {
                    refuseOutcome(LocalFulfillmentRefusalV1.INVALID_TRANSITION)
                } catch (_: ArithmeticException) {
                    refuseOutcome(LocalFulfillmentRefusalV1.QUANTITY_EXCEEDED)
                }
            }
        }
    }
}

public class LocalFulfillmentReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalFulfillmentCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalFulfillmentQueryV1.serializer(), 512),
            LocalFulfillmentQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalFulfillmentQueryV1.serializer(), 512)
        val found = readFulfillment(view, query.fulfillmentId)?.value
        val binding = ActionBinding(query.fulfillmentId, Revision(0), context.semanticDigest, null, "fulfillment.read")
        val required = listOf(AuthorizationRequirement(
            Permission(SecurityAction.DELIVERY_ASSIGNMENT, PermissionVerb.PERFORM),
            context.scope, binding, owner = OwnerConstraint.OwnerPrivate(found?.ownerActorId ?: context.actorId),
        ))
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                val res = found?.let { LocalFulfillmentReadResultV1.Found(it) } ?: LocalFulfillmentReadResultV1.NotFound
                return localSalesEncode(res, LocalFulfillmentReadResultV1.serializer(), 16_384)
            }
        }
    }
}
