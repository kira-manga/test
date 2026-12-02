package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.pricing.PriceComponentKind
import com.ukkera.pos.sales.AttemptStatus
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.Tender
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.Serializable

/**
 * Immutable-source branch summary read (LF-REPORT-01/02/03, #178/#181).
 * Aggregates durable paid sales, accepted returns, cash custody sessions, safe transfers,
 * container deposit liabilities, and active collections in ONE Master read transaction
 * (one branch revision cut). Revenue, tax, charges, cash custody, deposits, and returns
 * are strictly separated and never conflated. Cost/margin fields are redacted unless
 * explicit INVENTORY_COST_READ authority is held.
 */
@Serializable
public data class LocalBranchSummaryQueryV1(
    public val currency: Currency = Currency.EGP,
    /** Explicit bound per section; if more documents exist, truncated=true is set honestly. */
    public val maxDocumentsPerSection: Int = 500,
) {
    init {
        require(maxDocumentsPerSection in 1..500)
    }
}

@Serializable
public data class LocalBranchSummaryV1(
    public val branchId: DomainId,
    public val currency: Currency,
    public val observedAt: UtcInstant,
    public val truncated: Boolean,
    /** Sensitive cost/margin fields are redacted at serialization unless explicitly authorized. */
    public val costAndMarginRedacted: Boolean = true,
    // Paid Sales (immutable PaidSale documents only)
    public val paidSaleCount: Int,
    public val paidSalesBeforeDiscount: Money,
    public val paidSalesAdvertisedDiscount: Money,
    public val paidSalesTotal: Money,
    public val paidSalesItemNet: Money,
    public val paidSalesItemTax: Money,
    public val paidSalesChargeNet: Money,
    public val paidSalesChargeTax: Money,
    // Accepted Returns & Refunds (strictly separate from gross sales)
    public val acceptedReturnCount: Int,
    public val acceptedReturnAmount: Money,
    public val actualRefunds: Money,
    public val refundDue: Money,
    public val cashRefunds: Money,
    public val externalRefunds: Money,
    // Cash Custody Sessions (strictly separate from sales revenue)
    public val cashSessionCount: Int,
    public val openCashSessionCount: Int,
    public val closedCashSessionCount: Int,
    public val totalExpectedCash: Money,
    public val totalClosingVariance: Money,
    public val totalSafeDrops: Money,
    // Safe Transfers
    public val safeTransferCount: Int,
    public val pendingSafeTransferCount: Int,
    public val totalSafeTransferAmount: Money,
    // Refundable Container Deposits (drawer liability, NEVER revenue)
    public val containerDepositCount: Int,
    public val containerDepositCollected: Money,
    public val containerDepositRefunded: Money,
    public val containerDepositOutstanding: Money,
    // Active / Historical Collections
    public val collectionCount: Int,
    public val collectionsLockedPayable: Money,
    public val collectionsActualCollected: Money,
    public val collectionsRemainingPayable: Money,
    public val unresolvedCollectionAttempts: Int,
)

public object LocalBranchSummaryCodec {
    public val QUERY: ReadKey = ReadKey("sales.branch-summary.read", 1)
    public fun read(query: LocalBranchSummaryQueryV1 = LocalBranchSummaryQueryV1()): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(query, LocalBranchSummaryQueryV1.serializer(), 512))
    public fun decode(body: StoredBytes): LocalBranchSummaryV1 =
        localSalesDecode(body, LocalBranchSummaryV1.serializer(), 32_768)
}

public class LocalBranchSummaryReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalBranchSummaryCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalBranchSummaryQueryV1.serializer(), 512),
            LocalBranchSummaryQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalBranchSummaryQueryV1.serializer(), 512)
        val cur = query.currency
        var truncated = false

        suspend fun scan(kind: String, visit: suspend (DomainId) -> Unit) {
            var after: DomainId? = null
            var seen = 0
            while (seen < query.maxDocumentsPerSection) {
                val batch = minOf(50, query.maxDocumentsPerSection - seen)
                val page = view.aggregateKeys(kind, after, batch)
                for (k in page.keys) {
                    visit(k.id)
                    seen++
                }
                val next = page.nextAfter ?: return
                if (seen >= query.maxDocumentsPerSection) {
                    truncated = true
                    return
                }
                after = next
            }
        }

        var paidSaleCount = 0
        var beforeDiscount = 0L; var discount = 0L; var paidTotal = 0L
        var itemNet = 0L; var itemTax = 0L; var chargeNet = 0L; var chargeTax = 0L
        scan(LocalSalesStoreProfile.SALE_KIND) { id ->
            val sale = readEntitlement(view, id).sale.value
            if (sale.quote.currency != cur) return@scan
            paidSaleCount++
            beforeDiscount += sale.quote.beforeDiscountPayable.minor
            discount += sale.quote.advertisedDiscount.minor
            paidTotal += sale.quote.payable.minor
            for (c in sale.quote.components) {
                when (c.kind) {
                    PriceComponentKind.ITEM_NET -> itemNet += c.posted.minor
                    PriceComponentKind.ITEM_TAX -> itemTax += c.posted.minor
                    PriceComponentKind.CHARGE_NET -> chargeNet += c.posted.minor
                    PriceComponentKind.CHARGE_TAX -> chargeTax += c.posted.minor
                }
            }
        }

        var returnCount = 0
        var returnAmount = 0L; var actualRefunds = 0L; var refundDue = 0L
        var cashRefunds = 0L; var externalRefunds = 0L
        scan(LocalSalesStoreProfile.RETURN_KIND) { id ->
            val saleId = view.claim(LocalSalesStoreProfile.unique("accepted_return", id)) ?: error("report.summary.return.source")
            val claimId = view.claim(LocalSalesStoreProfile.unique("return_claim_source", id)) ?: error("report.summary.return.source")
            val ret = readAcceptedReturn(view, saleId, claimId, id).accepted.value
            if (ret.originalPayable.currency != cur) return@scan
            returnCount++
            returnAmount += ret.originalPayable.minor
            actualRefunds += ret.refunded.minor
            refundDue += ret.due.minor
            for (a in ret.attempts) {
                val r = a.refund ?: continue
                if (r.tender == Tender.Cash) cashRefunds += r.amount.minor
                else if (r.tender is Tender.External) externalRefunds += r.amount.minor
            }
        }

        var cashCount = 0; var openCash = 0; var closedCash = 0
        var expectedCash = 0L; var closingVariance = 0L; var safeDrops = 0L
        scan(CashNonSaleStoreProfile.SESSION_KIND) { id ->
            val session = LocalSalesStorage.cash(view, id).session.value
            if (session.expectedCash.currency != cur) return@scan
            val data = cashView(session)
            cashCount++
            when (session.status) {
                CashSessionStatus.OPEN -> openCash++
                CashSessionStatus.SUBMITTED_CLOSED, CashSessionStatus.REVIEWED -> closedCash++
                CashSessionStatus.CLOSING -> Unit
            }
            expectedCash += data.expectedCash.minor
            closingVariance += data.variance?.minor ?: 0L
            safeDrops += data.safeDrops.minor
        }

        var transferCount = 0; var pendingTransfers = 0; var transferAmount = 0L
        scan(LocalSalesStoreProfile.TRANSFER_KIND) { id ->
            val tr = LocalSalesStorage.transfer(view, id).value
            if (tr.amount.currency != cur) return@scan
            transferCount++
            if (tr.receipt == null) pendingTransfers++
            transferAmount += tr.amount.minor
        }

        var depCount = 0; var depCollected = 0L; var depRefunded = 0L; var depOutstanding = 0L
        scan(LocalDepositCodec.KIND) { id ->
            val dep = storedDeposit(view, id).value
            if (dep.amountPerContainer.currency != cur) return@scan
            depCount++
            val col = dep.amountPerContainer.minor * dep.containers
            val ref = dep.amountPerContainer.minor * dep.returned
            depCollected += col
            depRefunded += ref
            depOutstanding += (col - ref)
        }

        var colCount = 0; var lockedPayable = 0L; var actualCollected = 0L; var remainingPayable = 0L; var unresolvedAttempts = 0
        scan(LocalSalesStoreProfile.COLLECTION_KIND) { id ->
            val col = readCollection(view, id).collection.value
            if (col.quote.currency != cur) return@scan
            colCount++
            lockedPayable += col.quote.payable.minor
            actualCollected += col.collected.minor
            remainingPayable += col.remainingPayable.minor
            unresolvedAttempts += col.attempts.count { it.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN) }
        }

        val binding = ActionBinding(view.scope.branchId, Revision(0), context.semanticDigest, null, "report.summary")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM), context.scope, binding))
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                val summary = LocalBranchSummaryV1(
                    branchId = view.scope.branchId,
                    currency = cur,
                    observedAt = observedAt,
                    truncated = truncated,
                    costAndMarginRedacted = true,
                    paidSaleCount = paidSaleCount,
                    paidSalesBeforeDiscount = Money(cur, beforeDiscount),
                    paidSalesAdvertisedDiscount = Money(cur, discount),
                    paidSalesTotal = Money(cur, paidTotal),
                    paidSalesItemNet = Money(cur, itemNet),
                    paidSalesItemTax = Money(cur, itemTax),
                    paidSalesChargeNet = Money(cur, chargeNet),
                    paidSalesChargeTax = Money(cur, chargeTax),
                    acceptedReturnCount = returnCount,
                    acceptedReturnAmount = Money(cur, returnAmount),
                    actualRefunds = Money(cur, actualRefunds),
                    refundDue = Money(cur, refundDue),
                    cashRefunds = Money(cur, cashRefunds),
                    externalRefunds = Money(cur, externalRefunds),
                    cashSessionCount = cashCount,
                    openCashSessionCount = openCash,
                    closedCashSessionCount = closedCash,
                    totalExpectedCash = Money(cur, expectedCash),
                    totalClosingVariance = Money(cur, closingVariance),
                    totalSafeDrops = Money(cur, safeDrops),
                    safeTransferCount = transferCount,
                    pendingSafeTransferCount = pendingTransfers,
                    totalSafeTransferAmount = Money(cur, transferAmount),
                    containerDepositCount = depCount,
                    containerDepositCollected = Money(cur, depCollected),
                    containerDepositRefunded = Money(cur, depRefunded),
                    containerDepositOutstanding = Money(cur, depOutstanding),
                    collectionCount = colCount,
                    collectionsLockedPayable = Money(cur, lockedPayable),
                    collectionsActualCollected = Money(cur, actualCollected),
                    collectionsRemainingPayable = Money(cur, remainingPayable),
                    unresolvedCollectionAttempts = unresolvedAttempts,
                )
                return localSalesEncode(summary, LocalBranchSummaryV1.serializer(), 32_768)
            }
        }
    }
}
