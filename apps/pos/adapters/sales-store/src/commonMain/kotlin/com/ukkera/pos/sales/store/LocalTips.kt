package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.LocalStockHydrationCapacityUnavailable
import com.ukkera.pos.inventory.store.LocalStockRejected
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Voluntary tips with explicit separate custody/accounting (LF-PRICE-06, #155).
 * Recorded as an immutable custody document linked to an existing paid sale and OPEN cash
 * session; never treated as item revenue, tax base, or automatic employee entitlement.
 */
@Serializable
public enum class LocalTipTenderKindV1 { CASH, EXTERNAL }

@Serializable
public enum class LocalTipCustodyAccountV1 { BRANCH_TIP_POOL, SEPARATE_CUSTODY_HOLD }

@Serializable
public sealed interface LocalTipRequestV1 {
    @Serializable @SerialName("RECORD")
    public data class Record(
        public val tipId: DomainId,
        public val saleId: DomainId,
        public val sessionId: DomainId,
        public val expectedSessionRevision: Revision,
        public val tenderKind: LocalTipTenderKindV1,
        public val custodyAccount: LocalTipCustodyAccountV1,
        public val amount: Money,
        public val evidence: LocalCashEvidenceV1,
        public val reference: String? = null,
    ) : LocalTipRequestV1 {
        init {
            require(amount.minor > 0L) { "sales.tip.amount" }
            reference?.let { require(it.isNotBlank() && it.length <= 128) { "sales.tip.reference" } }
        }
    }
}

@Serializable
public data class LocalTipViewV1(
    public val tipId: DomainId,
    public val saleId: DomainId,
    public val sessionId: DomainId,
    public val collectorId: DomainId,
    public val tenderKind: LocalTipTenderKindV1,
    public val custodyAccount: LocalTipCustodyAccountV1,
    public val amount: Money,
    public val evidence: LocalCashActorEvidenceV1,
    public val reference: String?,
    public val operationId: OperationId,
    public val recordedAt: UtcInstant,
)

@Serializable
public enum class LocalTipRefusalV1 {
    NOT_AVAILABLE, STALE, DUPLICATE, NOT_CUSTODIAN, SESSION_NOT_OPEN, CURRENCY_MISMATCH, CAPACITY_REQUIRED,
}

@Serializable
public sealed interface LocalTipResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val tip: LocalTipViewV1) : LocalTipResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalTipRefusalV1) : LocalTipResultV1
}

@Serializable
public sealed interface LocalTipQueryV1 {
    @Serializable @SerialName("SALE")
    public data class Sale(public val saleId: DomainId) : LocalTipQueryV1
    @Serializable @SerialName("TIP")
    public data class Tip(public val tipId: DomainId) : LocalTipQueryV1
}

@Serializable
public sealed interface LocalTipPageV1 {
    @Serializable @SerialName("NOT_AVAILABLE")
    public data object NotAvailable : LocalTipPageV1
    @Serializable @SerialName("SALE")
    public data class Sale(public val saleId: DomainId, public val tips: List<LocalTipViewV1>) : LocalTipPageV1
    @Serializable @SerialName("TIP")
    public data class Tip(public val tip: LocalTipViewV1) : LocalTipPageV1
}

public object LocalTipCodec {
    public val COMMAND: CommandKey = CommandKey("sales.tip.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.tip.read", 1)
    public const val KIND: String = "sales.tip"
    public const val SALE_INDEX_KIND: String = "sales.tip-sale"
    public const val MAX_PER_SALE: Int = 32
    public fun encode(value: LocalTipRequestV1): StoredBytes = localSalesEncode(value, LocalTipRequestV1.serializer(), 4_096)
    public fun decode(value: StoredBytes): LocalTipRequestV1 = localSalesDecode(value, LocalTipRequestV1.serializer(), 4_096)
    public fun normalize(value: StoredBytes): StoredBytes = encode(decode(value))
    public fun request(value: LocalTipQueryV1): ReadRequest = ReadRequest(QUERY, localSalesEncode(value, LocalTipQueryV1.serializer(), 1_024))
    public fun result(value: StoredBytes): LocalTipResultV1 = localSalesDecode(value, LocalTipResultV1.serializer(), 16_384)
    public fun page(value: StoredBytes): LocalTipPageV1 = localSalesDecode(value, LocalTipPageV1.serializer())
    internal fun result(value: LocalTipResultV1): StoredBytes = localSalesEncode(value, LocalTipResultV1.serializer(), 16_384)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun saleKey(saleId: DomainId): AggregateKey = LocalSalesStoreProfile.key(SALE_INDEX_KIND, saleId)
    internal fun claim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("tip", id)
}

@Serializable
internal data class TipRecordV1(val scope: LocalSalesScope, val tip: LocalTipViewV1)

@Serializable
internal data class TipSaleIndexV1(val scope: LocalSalesScope, val saleId: DomainId, val tipIds: List<DomainId>)

internal suspend fun storedTip(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalTipViewV1> {
    val row = LocalSalesStorage.required(view, LocalTipCodec.key(id))
    requireLocalSalesSource(row.schema == LocalSalesStoreProfile.schema(LocalTipCodec.KIND) && row.revision == Revision(1))
    val record = decodeLocalSalesSource(row.payload, TipRecordV1.serializer())
    val tip = record.tip
    requireLocalSalesSource(record.scope.value() == view.scope && tip.tipId == id &&
        tip.amount.minor > 0L && view.claim(LocalTipCodec.claim(id)) == tip.saleId)
    requireLocalSalesSource(id in (tipSaleIndex(view, tip.saleId)?.value?.tipIds ?: emptyList()))
    return LocalSalesRow(row, tip)
}

internal suspend fun tipSaleIndex(view: BusinessFactRead, saleId: DomainId): LocalSalesRow<TipSaleIndexV1>? {
    val row = view.aggregate(LocalTipCodec.saleKey(saleId)) ?: return null
    requireLocalSalesSource(row.schema == LocalSalesStoreProfile.schema(LocalTipCodec.SALE_INDEX_KIND))
    val value = decodeLocalSalesSource(row.payload, TipSaleIndexV1.serializer())
    requireLocalSalesSource(value.scope.value() == view.scope && value.saleId == saleId &&
        value.tipIds.size in 1..LocalTipCodec.MAX_PER_SALE && value.tipIds.distinct().size == value.tipIds.size)
    return LocalSalesRow(row, value)
}

internal fun tipRefused(reason: LocalTipRefusalV1): ProposedOutcome.Reject =
    ProposedOutcome.Reject("sales.tip.refused", LocalTipCodec.result(LocalTipResultV1.Refused(reason)))

private fun tipRuleRefusal(rule: SalesRule): LocalTipRefusalV1 = when (rule) {
    SalesRule.REVISION_CONFLICT -> LocalTipRefusalV1.STALE
    SalesRule.DUPLICATE_SOURCE_ALLOCATION -> LocalTipRefusalV1.DUPLICATE
    SalesRule.OWNER_REQUIRED -> LocalTipRefusalV1.NOT_CUSTODIAN
    SalesRule.INVALID_STATE -> LocalTipRefusalV1.SESSION_NOT_OPEN
    SalesRule.INVALID_AMOUNT -> LocalTipRefusalV1.CURRENCY_MISMATCH
    SalesRule.PAYLOAD_TOO_LARGE -> LocalTipRefusalV1.CAPACITY_REQUIRED
    else -> LocalTipRefusalV1.NOT_AVAILABLE
}

private fun tipUnavailableRefusal(reason: LocalSalesUnavailable): LocalTipRefusalV1 = when (reason) {
    LocalSalesUnavailable.CAPACITY_REQUIRED, LocalSalesUnavailable.REVISION_EXHAUSTED -> LocalTipRefusalV1.CAPACITY_REQUIRED
    else -> LocalTipRefusalV1.NOT_AVAILABLE
}

/**
 * Master-enforced voluntary tip recording. Enforces CURRENT owner-private CASH_MOVE grant bound
 * to the collector's OPEN cash session and positive tip amount; keeps tips strictly separated from
 * item revenue, taxes, charges and automatic employee entitlement.
 */
public class LocalTipHandler : MasterCommandHandler {
    override public val key: CommandKey get() = LocalTipCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalTipCodec.KIND, LocalTipCodec.SALE_INDEX_KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalTipCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest) { "sales.context.invalid" }
        return when (val request = LocalTipCodec.decode(normalized)) {
            is LocalTipRequestV1.Record -> record(request, view, context)
        }
    }

    private suspend fun record(request: LocalTipRequestV1.Record, view: CommandReadView, context: CommandContext): PreparedMutation {
        fun unavailablePrepared(reason: LocalTipRefusalV1 = LocalTipRefusalV1.NOT_AVAILABLE): PreparedMutation =
            LocalSalesPrepared(context, SecurityAction.CASH_MOVE, request.sessionId, request.expectedSessionRevision,
                context.originalActorId, "sales.tip.unavailable",
                resources = setOf(cashResource(request.sessionId), entitlementResource(request.saleId)),
                mapRule = { tipRefused(tipRuleRefusal(it)) },
                mapUnavailable = { tipRefused(tipUnavailableRefusal(it)) }) { _, _ ->
                tipRefused(reason)
            }

        val retailSaleKey = LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, request.saleId)
        val hasRetailSale = view.aggregate(retailSaleKey) != null
        val foodSaleObserved = if (!hasRetailSale) {
            try { foodFinancialObserve(view, LocalFoodFinancialProfileV1.SALE, request.saleId) }
            catch (_: LocalSalesSourceUnavailable) { null }
            catch (_: FoodCapacityExceeded) { return unavailablePrepared(LocalTipRefusalV1.CAPACITY_REQUIRED) }
        } else null
        if ((!hasRetailSale && foodSaleObserved == null) || !localSalesSourcePresent(view, CashNonSaleStoreProfile.sessionKey(request.sessionId),
                listOf(LocalSalesStoreProfile.unique("cash_session", request.sessionId)))) {
            return unavailablePrepared()
        }
        val cut = try { LocalSalesStorage.cash(view, request.sessionId) }
            catch (_: LocalSalesSourceUnavailable) { return unavailablePrepared() }
        val paidSaleId: DomainId
        val paidCurrency: Currency
        try {
            if (hasRetailSale) {
                val sale = readReturnSaleSource(view, request.saleId)
                paidSaleId = sale.sale.value.id
                paidCurrency = sale.sale.value.quote.currency
            } else {
                val foodSale = foodFinancialSale(checkNotNull(foodSaleObserved).second)
                paidSaleId = foodSale.id
                paidCurrency = foodSale.quote.payable.currency
            }
        } catch (_: LocalSalesSourceUnavailable) {
            return unavailablePrepared()
        } catch (_: FoodCapacityExceeded) {
            return unavailablePrepared(LocalTipRefusalV1.CAPACITY_REQUIRED)
        } catch (_: LocalStockHydrationCapacityUnavailable) {
            return unavailablePrepared(LocalTipRefusalV1.CAPACITY_REQUIRED)
        } catch (rejected: LocalStockRejected) {
            if (rejected.failure.isStorageCorruption()) throw rejected
            return unavailablePrepared()
        }
        val session = cut.session.value
        val index = try { tipSaleIndex(view, paidSaleId) }
            catch (_: LocalSalesSourceUnavailable) { return unavailablePrepared() }
        val duplicate = claimed(view, listOf(LocalTipCodec.claim(request.tipId))) ||
            view.aggregate(LocalTipCodec.key(request.tipId)) != null
        val scope = LocalSalesScope.from(context.scope)
        return LocalSalesPrepared(context, SecurityAction.CASH_MOVE, session.id, request.expectedSessionRevision,
            session.custodianId, "sales.tip.record", request.amount,
            cashResources(cut) + setOf(entitlementResource(paidSaleId), entitlementResource(request.tipId)),
            setOf(RecoveryResourceKind.CASH_CUSTODY),
            mapRule = { tipRefused(tipRuleRefusal(it)) },
            mapUnavailable = { tipRefused(tipUnavailableRefusal(it)) }) { _, now ->
            when {
                duplicate -> tipRefused(LocalTipRefusalV1.DUPLICATE)
                session.revision != request.expectedSessionRevision -> tipRefused(LocalTipRefusalV1.STALE)
                session.custodianId != context.originalActorId -> tipRefused(LocalTipRefusalV1.NOT_CUSTODIAN)
                session.status != CashSessionStatus.OPEN -> tipRefused(LocalTipRefusalV1.SESSION_NOT_OPEN)
                session.expectedCash.currency != request.amount.currency || paidCurrency != request.amount.currency ->
                    tipRefused(LocalTipRefusalV1.CURRENCY_MISMATCH)
                (index?.value?.tipIds?.size ?: 0) >= LocalTipCodec.MAX_PER_SALE -> tipRefused(LocalTipRefusalV1.CAPACITY_REQUIRED)
                else -> {
                    val tip = LocalTipViewV1(
                        request.tipId, paidSaleId, session.id, context.originalActorId,
                        request.tenderKind, request.custodyAccount, request.amount,
                        LocalCashActorEvidenceV1(request.evidence.evidenceId, context.originalActorId, request.evidence.occurredAt),
                        request.reference, context.operationId, now,
                    )
                    val nextIndex = TipSaleIndexV1(scope, paidSaleId, index?.value?.tipIds.orEmpty() + tip.tipId)
                    ProposedOutcome.Apply(
                        LocalTipCodec.result(LocalTipResultV1.Recorded(tip)),
                        listOf(
                            rootWrite(LocalTipCodec.KIND, tip.tipId, TipRecordV1(scope, tip), TipRecordV1.serializer(), null),
                            rootWrite(LocalTipCodec.SALE_INDEX_KIND, paidSaleId, nextIndex, TipSaleIndexV1.serializer(), index?.stored),
                        ),
                        listOf(ClaimChange.Acquire(LocalTipCodec.claim(tip.tipId), paidSaleId)),
                    )
                }
            }
        }
    }
}

public class LocalTipReadHandler : MasterReadHandler {
    override public val key: ReadKey get() = LocalTipCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalTipQueryV1.serializer(), 1_024), LocalTipQueryV1.serializer(), 1_024)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead =
        when (val query = localSalesDecode(normalized, LocalTipQueryV1.serializer(), 1_024)) {
            is LocalTipQueryV1.Sale -> {
                val saleExists = view.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, query.saleId)) != null ||
                    view.aggregate(AggregateKey(LocalFoodFinancialProfileV1.SALE, query.saleId)) != null
                if (!saleExists) {
                    localSalesRead(context, SecurityAction.RETURN_RECEIPT_LOOKUP, query.saleId, Revision(0),
                        context.actorId, "sales.tip.read.unavailable", LocalTipPageV1.NotAvailable, LocalTipPageV1.serializer())
                } else {
                    val ids = tipSaleIndex(view, query.saleId)?.value?.tipIds.orEmpty()
                    val tips = ids.map { storedTip(view, it).value }
                    localSalesRead(context, SecurityAction.RETURN_RECEIPT_LOOKUP, query.saleId, Revision(0),
                        context.actorId, "sales.tip.read.sale", LocalTipPageV1.Sale(query.saleId, tips), LocalTipPageV1.serializer())
                }
            }
            is LocalTipQueryV1.Tip -> {
                if (view.aggregate(LocalTipCodec.key(query.tipId)) == null) {
                    localSalesRead(context, SecurityAction.CASH_READ, query.tipId, Revision(0),
                        context.actorId, "sales.tip.read.unavailable", LocalTipPageV1.NotAvailable, LocalTipPageV1.serializer())
                } else {
                    val tip = storedTip(view, query.tipId).value
                    localSalesRead(context, SecurityAction.CASH_READ, query.tipId, Revision(0),
                        context.actorId, "sales.tip.read.tip", LocalTipPageV1.Tip(tip), LocalTipPageV1.serializer())
                }
            }
        }
}
