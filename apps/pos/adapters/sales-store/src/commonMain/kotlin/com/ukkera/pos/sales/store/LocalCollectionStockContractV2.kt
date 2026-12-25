package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.LocalStockRelationalInspection
import com.ukkera.pos.pricing.PricingSnapshot
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** New explicit NONPHYSICAL identity. Never relabel a pending v1/v2/physical-v3 request. */
@Serializable
public sealed interface LocalCollectionStockRequestV2 {
    @Serializable @SerialName("CREATE_ORDER")
    public data class CreateOrder(public val orderId: DomainId, public val selection: LocalOrderSelectionV1) : LocalCollectionStockRequestV2
    @Serializable @SerialName("REPLACE_UNLOCKED_ORDER")
    public data class ReplaceUnlockedOrder(public val orderId: DomainId, public val expectedOrderRevision: Revision,
        public val selection: LocalOrderSelectionV1) : LocalCollectionStockRequestV2
    @Serializable @SerialName("CANCEL_ORDER")
    public data class CancelOrder(public val orderId: DomainId, public val expectedOrderRevision: Revision) : LocalCollectionStockRequestV2
    @Serializable @SerialName("OFFER_HANDOFF")
    public data class OfferHandoff(public val orderId: DomainId, public val expectedOrderRevision: Revision,
        public val handoffId: DomainId, public val recipientId: DomainId,
        public val evidence: LocalCashEvidenceV1) : LocalCollectionStockRequestV2
    @Serializable @SerialName("CANCEL_HANDOFF")
    public data class CancelHandoff(public val orderId: DomainId, public val expectedOrderRevision: Revision,
        public val handoffId: DomainId) : LocalCollectionStockRequestV2
    @Serializable @SerialName("ACCEPT_HANDOFF")
    public data class AcceptHandoff(public val orderId: DomainId, public val expectedOrderRevision: Revision,
        public val handoffId: DomainId, public val evidence: LocalCashEvidenceV1) : LocalCollectionStockRequestV2
    @Serializable @SerialName("REASSIGN_ORDER")
    public data class ReassignOrder(public val orderId: DomainId, public val expectedOrderRevision: Revision,
        public val previousOwnerId: DomainId, public val recipientId: DomainId, public val reasonCode: String,
        public val evidence: LocalCashEvidenceV1) : LocalCollectionStockRequestV2
    @Serializable @SerialName("BEGIN")
    public data class Begin(public val orderId: DomainId, public val expectedOrderRevision: Revision,
        public val sessionId: DomainId, public val expectedSessionRevision: Revision, public val collectionId: DomainId,
        public val reservationId: DomainId, public val reservationExpiresAt: UtcInstant? = null) : LocalCollectionStockRequestV2
    @Serializable @SerialName("FINALIZE")
    public data class Finalize(public val orderId: DomainId, public val expectedOrderRevision: Revision,
        public val collectionId: DomainId, public val expectedCollectionRevision: Revision,
        public val reservationRevision: Revision, public val saleId: DomainId, public val issueId: DomainId) : LocalCollectionStockRequestV2
    /**
     * Single-commit ordinary counter checkout: locks collection, attests full counter payment,
     * updates cash session, reserves+issues normalized retail stock, and posts PaidSale +
     * initial ReceiptEntitlement atomically in one master transaction.
     */
    @Serializable @SerialName("ATOMIC_COUNTER_CHECKOUT")
    public data class AtomicCounterCheckout(
        public val orderId: DomainId,
        public val expectedOrderRevision: Revision,
        public val sessionId: DomainId,
        public val expectedSessionRevision: Revision,
        public val collectionId: DomainId,
        public val reservationId: DomainId,
        public val saleId: DomainId,
        public val issueId: DomainId,
        public val payment: LocalAtomicCounterPaymentV2? = null,
        public val reservationExpiresAt: UtcInstant? = null,
    ) : LocalCollectionStockRequestV2
}

/** Immediate full-payable counter tender payload for [LocalCollectionStockRequestV2.AtomicCounterCheckout]. */
@Serializable
public sealed interface LocalAtomicCounterPaymentV2 {
    public val attemptId: DomainId
    public val payerReference: String?

    @Serializable @SerialName("CASH")
    public data class Cash(
        override val attemptId: DomainId,
        public val received: Money,
        public val change: Money,
        public val evidence: LocalCashEvidenceV1,
        override val payerReference: String? = null,
    ) : LocalAtomicCounterPaymentV2

    @Serializable @SerialName("EXTERNAL")
    public data class External(
        override val attemptId: DomainId,
        public val tenderId: DomainId,
        public val tenderPolicyRevision: Revision,
        public val evidence: LocalCashEvidenceV1,
        public val terminal: String? = null,
        public val reference: String? = null,
        override val payerReference: String? = null,
    ) : LocalAtomicCounterPaymentV2
}

internal data class LocalFinalizedSaleIdentityV2(
    val orderId: DomainId,
    val collectionId: DomainId,
    val saleId: DomainId,
    val issueId: DomainId,
)

internal fun LocalCollectionStockRequestV2.finalizedSaleIdentity(): LocalFinalizedSaleIdentityV2? = when (this) {
    is LocalCollectionStockRequestV2.Finalize -> LocalFinalizedSaleIdentityV2(orderId, collectionId, saleId, issueId)
    is LocalCollectionStockRequestV2.AtomicCounterCheckout -> LocalFinalizedSaleIdentityV2(orderId, collectionId, saleId, issueId)
    else -> null
}

public object LocalCollectionStockCodecV2 {
    public val COMMAND: CommandKey = StockStreamingCommandsV2.COLLECTION
    public fun encode(request: LocalCollectionStockRequestV2): StoredBytes {
        when (request) {
            is LocalCollectionStockRequestV2.CreateOrder -> validateNormalizedSelection(request.selection)
            is LocalCollectionStockRequestV2.ReplaceUnlockedOrder -> {
                require(request.expectedOrderRevision.value >= 0)
                validateNormalizedSelection(request.selection)
            }
            is LocalCollectionStockRequestV2.CancelOrder -> require(request.expectedOrderRevision.value >= 0)
            is LocalCollectionStockRequestV2.OfferHandoff -> require(request.expectedOrderRevision.value >= 0)
            is LocalCollectionStockRequestV2.CancelHandoff -> require(request.expectedOrderRevision.value >= 0)
            is LocalCollectionStockRequestV2.AcceptHandoff -> require(request.expectedOrderRevision.value >= 0)
            is LocalCollectionStockRequestV2.ReassignOrder -> {
                require(request.expectedOrderRevision.value >= 0)
                require(request.reasonCode.length in 1..128 && request.reasonCode.all { it.isLetterOrDigit() || it in "._-" }) {
                    "sales.reassignment.reason.invalid"
                }
            }
            is LocalCollectionStockRequestV2.Begin -> require(request.expectedOrderRevision.value >= 0 && request.expectedSessionRevision.value >= 0)
            is LocalCollectionStockRequestV2.Finalize -> require(request.expectedOrderRevision.value >= 0 &&
                request.expectedCollectionRevision.value >= 0 && request.reservationRevision.value >= 1)
            is LocalCollectionStockRequestV2.AtomicCounterCheckout -> {
                require(request.expectedOrderRevision.value >= 0 && request.expectedSessionRevision.value >= 0)
                request.payment?.let { payment ->
                    require(payment.payerReference == null || payment.payerReference!!.isNotBlank() && payment.payerReference!!.length <= 128)
                    when (payment) {
                        is LocalAtomicCounterPaymentV2.Cash -> {
                            require(payment.received.minor > 0 && payment.change.minor >= 0 && payment.received.currency == payment.change.currency)
                        }
                        is LocalAtomicCounterPaymentV2.External -> {
                            require(payment.tenderPolicyRevision.value >= 0)
                            require(payment.terminal == null || payment.terminal.isNotBlank() && payment.terminal.length <= 128)
                            require(payment.reference == null || payment.reference.isNotBlank() && payment.reference.length <= 128)
                        }
                    }
                }
            }
        }
        return localSalesEncode(request, LocalCollectionStockRequestV2.serializer(), 1_048_576)
    }
    public fun decode(body: StoredBytes): LocalCollectionStockRequestV2 =
        localSalesDecode(body, LocalCollectionStockRequestV2.serializer(), 1_048_576)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun command(operationId: OperationId, request: LocalCollectionStockRequestV2): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
}

/**
 * Actual trusted catalogue port, not a caller snapshot/capability flag. Both methods are
 * mandatory: current reads use the real loan; retained reads consume exact literal sources,
 * never a fabricated CommandReadView or historical AuthorizedAction.
 */
public interface TransactionCommerceStockAuthority {
    /** Same actual loan; resource aliases and unit/active checks come from the real catalogue. */
    public suspend fun observeReservationAuthority(view: CommandReadView,
        lines: List<com.ukkera.pos.inventory.store.LocalStockAllocationRequest>): Set<RecoveryResourceKey>
    /** Revalidates the exact Line authority against literal signed SKU/current warehouse sources. */
    public suspend fun requireOriginalReservationAuthority(sources: LocalCommerceOriginalSources,
        line: com.ukkera.pos.inventory.store.LocalStockDemandLine): Set<RecoveryResourceKey>
}
public interface TransactionSalesStockQuoteSource : TransactionCommerceStockAuthority {
    public suspend fun currentNormalized(view: CommandReadView, selection: LocalOrderSelectionV1): PreparedSalesQuote?
    public suspend fun requireOriginalNormalized(sources: LocalCommerceOriginalSources,
        selection: LocalOrderSelectionV1, actual: LocalSalesQuotedOrder): Set<RecoveryResourceKey>
}

/** A literal retained row, deliberately not a current StoredAggregate or an authorization. */
public data class LocalCommerceOriginalRow(public val key: AggregateKey, public val generation: Revision,
    public val schema: String, public val payload: StoredBytes, public val digest: com.ukkera.pos.security.PayloadDigest)

/**
 * Per-ID access to complete original nonstock observations. Payloads are not all hydrated;
 * every query traverses the owner's retained stream to EOF and requires explicit presence or
 * absence. This does not reread today's catalogue or mint a substitute original transaction.
 */
/** Read-only original DATA from an actual retained stream or active core-native BEFORE.
 * It cannot prepare a command, mint authority, accept callbacks or substitute current rows. */
public interface LocalCommerceOriginalRead {
    public val scope: com.ukkera.pos.security.BranchScope
    public val recordedAt: UtcInstant
    public suspend fun aggregate(key: AggregateKey): LocalCommerceOriginalRow?
    public suspend fun claim(key: ClaimKey): DomainId?
    public suspend fun original(operationId: OperationId): RetainedOriginalV2?
}

/** Only an active core-created historical command can supply this source. Every present
 * row is matched to its already whole-joined earlier native original by the core owner. */
public fun nativeCommerceBeforeSources(command: RuntimeHistoricalCommand): LocalCommerceOriginalRead =
    object : LocalCommerceOriginalRead {
        override val scope get() = command.scope
        override val recordedAt get() = command.recordedAt
        override suspend fun aggregate(key: AggregateKey): LocalCommerceOriginalRow? {
            check(key.kind !in StockRelationalKindsV2.all)
            val source = command.aggregateSource(key) ?: return null
            val row = source.row
            check(row.key == key && row.revision.value >= 1 && com.ukkera.pos.security.sha256(row.payload.copyBytes()) == row.digest)
            return LocalCommerceOriginalRow(row.key, row.revision, row.schema, row.payload, row.digest)
        }
        override suspend fun claim(key: ClaimKey): DomainId? = command.claim(key)
        override suspend fun original(operationId: OperationId): RetainedOriginalV2? = command.earlierOriginal(operationId)
    }

/** Separate closed native-source port. No current quote or accepting unavailable default. */
public interface HistoricalNormalizedCommerceSource {
    public suspend fun quoteBefore(command: RuntimeHistoricalCommand, selection: LocalOrderSelectionV1,
        quoteId: DomainId, quoteRevision: Revision): LocalSalesQuotedOrder
    public suspend fun reservationBefore(command: RuntimeHistoricalCommand,
        lines: List<com.ukkera.pos.inventory.store.LocalStockAllocationRequest>): List<com.ukkera.pos.inventory.store.LocalStockHistoricalAllocationDefinition>
}

public class LocalCommerceOriginalSources internal constructor(public val original: RetainedStreamedCommand,
    private val stock: LocalStockRelationalInspection? = null) : LocalCommerceOriginalRead {
    internal suspend fun frames(consume: suspend (RetainedCommandFrameV2) -> Unit) {
        val inspection = stock
        if (inspection == null) original.frames(consume) else inspection.commerceProducerFrames(original, consume)
    }
    override public val scope: com.ukkera.pos.security.BranchScope get() = original.identity.scope
    override public val recordedAt: UtcInstant get() = original.identity.recordedAt
    internal val consumed: MutableSet<AggregateKey> = mutableSetOf()
    internal val consumedClaims: MutableSet<ClaimKey> = mutableSetOf()
    private suspend fun observation(key: AggregateKey): StreamedSourceObservationV2 {
        check(key.kind !in StockRelationalKindsV2.all)
        stock?.let { inspection ->
            return checkNotNull(inspection.commerceAggregateObservation(original, key)) {
                "sales.stock.original_observation_missing"
            }
        }
        var found: StreamedSourceObservationV2? = null
        original.observeReadSite(RetainedOriginalReadSite.COMMERCE_KEY_SCAN)
        frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value
            val observedKey = when (source) {
                is StreamedSourceObservationV2.Current -> source.key
                is StreamedSourceObservationV2.Aggregate -> source.key
                is StreamedSourceObservationV2.CurrentAbsent -> source.key
                else -> null
            }
            if (observedKey == key) {
                check(found == null)
                found = source
            }
        }
        return checkNotNull(found) { "sales.stock.original_observation_missing" }
    }
    private fun row(key: AggregateKey, source: StreamedSourceObservationV2): LocalCommerceOriginalRow? {
        val row = when (source) {
            is StreamedSourceObservationV2.Current ->
                LocalCommerceOriginalRow(key, source.generation, source.schema, source.payload, source.payloadHash)
            is StreamedSourceObservationV2.Aggregate ->
                LocalCommerceOriginalRow(key, source.generation, source.schema, source.payload, source.payloadHash)
            is StreamedSourceObservationV2.CurrentAbsent -> null
            else -> error("sales.stock.original_observation_missing")
        }
        consumed += key
        row?.let { check(it.generation.value >= 1 && com.ukkera.pos.security.sha256(it.payload.copyBytes()) == it.digest) }
        return row
    }
    override public suspend fun aggregate(key: AggregateKey): LocalCommerceOriginalRow? = row(key, observation(key))

    /** Commerce-owned current rows require actual producer provenance, never a Current shortcut. */
    internal suspend fun aggregateOriginal(key: AggregateKey, operationId: OperationId? = null): LocalCommerceOriginalRow? {
        val source = observation(key)
        val row = row(key, source) ?: return null
        check(source is StreamedSourceObservationV2.Aggregate &&
            (operationId == null || source.producer.operationId == operationId)) {
            "sales.stock.commerce_original_source_required"
        }
        return row
    }
    override public suspend fun claim(key: ClaimKey): DomainId? {
        stock?.let { inspection ->
            val owner = inspection.commerceClaimObservation(original, key)
            consumedClaims += key
            return owner
        }
        var found = false; var owner: DomainId? = null
        original.observeReadSite(RetainedOriginalReadSite.COMMERCE_KEY_SCAN)
        frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Claim
            if (source?.key == key) { check(!found); found = true; owner = source.ownerId }
        }
        check(found) { "sales.stock.original_claim_missing" }; consumedClaims += key
        return owner
    }
    override public suspend fun original(operationId: OperationId): RetainedOriginalV2? = original.original(operationId)
}

/** Trusted current source adapters may contribute aliases; the whole producer verifies exact union. */
public interface LocalCommerceResourceCollector {
    public suspend fun observeRecoveryResources(resources: Set<RecoveryResourceKey>)
}
