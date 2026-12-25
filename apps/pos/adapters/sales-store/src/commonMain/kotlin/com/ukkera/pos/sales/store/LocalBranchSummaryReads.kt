package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.pricing.PriceComponentKind
import com.ukkera.pos.sales.AttemptStatus
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.CollectionOutcome
import com.ukkera.pos.sales.SalesSnapshotBinding
import com.ukkera.pos.sales.SalesSnapshotCodec
import com.ukkera.pos.sales.SalesSnapshotKind
import com.ukkera.pos.sales.Tender
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.Serializable

/**
 * Immutable-source branch summary read (LF-REPORT-01/02/03, #7, #32, #178/#181).
 * Aggregates durable paid sales, accepted returns, cash custody sessions, safe transfers,
 * container deposit liabilities, and active collections in ONE Master read transaction
 * (one branch revision cut). Revenue, tax, charges, cash custody, deposits, and returns
 * are strictly separated and never conflated. Cost/margin fields are redacted unless
 * explicit INVENTORY_COST_READ authority is held.
 *
 * - Default bounded mode (`wholePeriod = false`): scans at most [maxDocumentsPerSection]
 *   documents per section (<= 500) and reports `truncated = true` honestly when more exist (#430).
 * - Whole-period mode (`wholePeriod = true`): scans ALL matching immutable documents across
 *   the entire branch history in bounded 100-document batches (clearing the point cache per
 *   batch so memory stays O(100)) with optional authoritative half-open UTC period bounds
 *   `[periodFromInclusive, periodThroughExclusive)`, returning complete untruncated totals.
 */
@Serializable
public data class LocalBranchSummaryQueryV1(
    public val currency: Currency = Currency.EGP,
    /** Explicit bound per section when wholePeriod == false; if more documents exist, truncated=true is set honestly. */
    public val maxDocumentsPerSection: Int = 500,
    /** When true, scans all pages across every section without truncating at maxDocumentsPerSection. */
    public val wholePeriod: Boolean = false,
    /** Optional inclusive UTC lower bound for authoritative document period membership. */
    public val periodFromInclusive: UtcInstant? = null,
    /** Optional exclusive UTC upper bound for authoritative document period membership. */
    public val periodThroughExclusive: UtcInstant? = null,
) {
    init {
        require(maxDocumentsPerSection in 1..500)
        require(periodFromInclusive == null || periodThroughExclusive == null || periodFromInclusive < periodThroughExclusive)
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
    /** True when computed by scanning every page in whole-period mode (never truncated). */
    public val wholePeriod: Boolean = false,
    /** Echoed inclusive UTC lower bound when a period filter was requested. */
    public val periodFromInclusive: UtcInstant? = null,
    /** Echoed exclusive UTC upper bound when a period filter was requested. */
    public val periodThroughExclusive: UtcInstant? = null,
)

public object LocalBranchSummaryCodec {
    public val QUERY: ReadKey = ReadKey("sales.branch-summary.read", 1)
    public fun read(query: LocalBranchSummaryQueryV1 = LocalBranchSummaryQueryV1()): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(query, LocalBranchSummaryQueryV1.serializer(), 1_024))
    public fun decode(body: StoredBytes): LocalBranchSummaryV1 =
        localSalesDecode(body, LocalBranchSummaryV1.serializer(), 32_768)
}

public class LocalBranchSummaryReadHandler(
    private val foodRecipes: TransactionFoodRecipeSourceV1? = null,
) : MasterReadHandler {
    override public val key: ReadKey = LocalBranchSummaryCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalBranchSummaryQueryV1.serializer(), 1_024),
            LocalBranchSummaryQueryV1.serializer(), 1_024)
    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        (profile == LocalMasterRpcWorkflowProfile.REPORTS || profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalBranchSummaryQueryV1.serializer(), 1_024)
        val cur = query.currency
        val hasPeriodFilter = query.periodFromInclusive != null || query.periodThroughExclusive != null
        var truncated = false

        fun inPeriod(timestamp: UtcInstant?): Boolean {
            if (!hasPeriodFilter) return true
            if (timestamp == null) return false
            val from = query.periodFromInclusive
            val through = query.periodThroughExclusive
            if (from != null && timestamp < from) return false
            if (through != null && timestamp >= through) return false
            return true
        }

        val existingPrefetcher = findBatchPrefetcher(view)
        val readView: CommandReadView
        val prefetcher: LocalReadBatchPrefetcher
        if (existingPrefetcher != null) {
            readView = view
            prefetcher = existingPrefetcher
        } else {
            val wrapped = branchSummaryBatchReadView(view)
            readView = wrapped
            prefetcher = wrapped as LocalReadBatchPrefetcher
        }

        suspend fun scanPages(kind: String, visitPage: suspend (List<DomainId>) -> Unit) {
            var after: DomainId? = null
            var seen = 0
            while (query.wholePeriod || seen < query.maxDocumentsPerSection) {
                val batch = if (query.wholePeriod) BRANCH_SUMMARY_BATCH_SIZE
                    else minOf(BRANCH_SUMMARY_BATCH_SIZE, query.maxDocumentsPerSection - seen)
                val page = readView.aggregateKeys(kind, after, batch)
                val pageIds = page.keys.map { it.id }
                if (pageIds.isNotEmpty()) {
                    if (query.wholePeriod) prefetcher.clearBatch()
                    visitPage(pageIds)
                    seen += pageIds.size
                }
                val next = page.nextAfter ?: return
                if (!query.wholePeriod && seen >= query.maxDocumentsPerSection) {
                    truncated = true
                    return
                }
                after = next
            }
        }

        suspend fun scanAllPages(kind: String, visitPage: suspend (List<DomainId>) -> Unit) {
            var after: DomainId? = null
            while (true) {
                val page = readView.aggregateKeys(kind, after, BRANCH_SUMMARY_BATCH_SIZE)
                val pageIds = page.keys.map { it.id }
                if (pageIds.isNotEmpty()) {
                    prefetcher.clearBatch()
                    visitPage(pageIds)
                }
                after = page.nextAfter ?: return
            }
        }

        suspend fun prefetchSales(saleIds: List<DomainId>) {
            if (saleIds.isEmpty()) return
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.SALE_KIND, saleIds)
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.ENTITLEMENT_KIND, saleIds)
            val orderIds = ArrayList<DomainId>(saleIds.size)
            val priceSourceIds = ArrayList<DomainId>(saleIds.size)
            val returnPolicyIds = ArrayList<DomainId>(saleIds.size)
            val salePriceRefBySaleId = LinkedHashMap<DomainId, DomainId>(saleIds.size)
            for (saleId in saleIds) {
                val saleRow = prefetcher.cachedAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, saleId)) ?: continue
                val sale = runCatching {
                    SalesSnapshotCodec.decodePaidSale(
                        saleRow.text(),
                        SalesSnapshotBinding(SalesSnapshotKind.PAID_SALE, readView.scope, saleId, saleRow.domainRevision()),
                    )
                }.getOrNull() ?: continue
                orderIds += sale.orderId
                sale.priceSourceReference?.id?.let { priceId ->
                    priceSourceIds += priceId
                    salePriceRefBySaleId[saleId] = priceId
                }
                sale.returnPolicySourceReference?.id?.let { returnPolicyIds += it }
            }
            val claimKeys = ArrayList<ClaimKey>(saleIds.size * 2 + orderIds.size)
            for (saleId in saleIds) {
                claimKeys += LocalSalesStoreProfile.unique("sale", saleId)
                claimKeys += LocalSalesStoreProfile.unique("return_entitlement", saleId)
            }
            for (orderId in orderIds) {
                claimKeys += LocalSalesStoreProfile.unique("sale_order", orderId)
            }
            prefetcher.prefetchClaimKeys(claimKeys)
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.PRICE_SOURCES_KIND, priceSourceIds)
            prefetcher.prefetchAggregates(LocalSalesReturnPolicyCaptureCodecV2.KIND, returnPolicyIds)

            val normalizedSaleIds = ArrayList<DomainId>()
            for ((saleId, priceId) in salePriceRefBySaleId) {
                val priceRow = prefetcher.cachedAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.PRICE_SOURCES_KIND, priceId)) ?: continue
                val normalized = runCatching {
                    decodeLocalSalesSource(priceRow.payload, LocalSalesPriceSourcesV2.serializer()).normalizedStock
                }.getOrDefault(false)
                if (normalized) normalizedSaleIds += saleId
            }
            if (normalizedSaleIds.isNotEmpty()) {
                val linkIds = ArrayList<DomainId>(normalizedSaleIds.size * 2)
                val locatorClaims = ArrayList<ClaimKey>(normalizedSaleIds.size)
                for (saleId in normalizedSaleIds) {
                    linkIds += commerceLinkKey(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, saleId)).id
                    linkIds += commerceLinkKey(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ENTITLEMENT_KIND, saleId)).id
                    locatorClaims += LocalReturnEntitlementProvenanceProfile.locatorClaim(saleId)
                }
                prefetcher.prefetchAggregates(COMMERCE_STOCK_LINK_KIND_V2, linkIds)
                prefetcher.prefetchAggregates(LocalReturnEntitlementProvenanceProfile.LOCATOR, normalizedSaleIds)
                prefetcher.prefetchClaimKeys(locatorClaims)
            }
        }

        suspend fun prefetchCashSessions(sessionIds: List<DomainId>) {
            if (sessionIds.isEmpty()) return
            prefetcher.prefetchAggregates(CashNonSaleStoreProfile.SESSION_KIND, sessionIds)
            val openingSourceIds = ArrayList<DomainId>(sessionIds.size)
            val drawerIds = ArrayList<DomainId>(sessionIds.size)
            val custodianIds = ArrayList<DomainId>(sessionIds.size)
            for (sessionId in sessionIds) {
                val row = prefetcher.cachedAggregate(CashNonSaleStoreProfile.sessionKey(sessionId)) ?: continue
                val session = runCatching {
                    SalesSnapshotCodec.decodeCashSession(
                        row.text(),
                        SalesSnapshotBinding(SalesSnapshotKind.CASH_SESSION, readView.scope, sessionId, row.domainRevision()),
                    )
                }.getOrNull() ?: continue
                openingSourceIds += session.openingSourceId
                drawerIds += session.drawerId
                custodianIds += session.custodianId
            }
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.DRAWER_KIND, drawerIds)
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.CUSTODIAN_KIND, custodianIds)
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.WORK_KIND, custodianIds)
            val claims = ArrayList<ClaimKey>(sessionIds.size * 2 + drawerIds.size * 2 + custodianIds.size * 2)
            for (sessionId in sessionIds) claims += LocalSalesStoreProfile.unique("cash_session", sessionId)
            for (openingId in openingSourceIds) claims += LocalSalesStoreProfile.unique("opening_source", openingId)
            for (drawerId in drawerIds) {
                claims += configuredClaim(LocalSalesStoreProfile.DRAWER_KIND, drawerId)
                claims += LocalSalesStoreProfile.activeDrawer(drawerId)
            }
            for (custodianId in custodianIds) {
                claims += configuredClaim(LocalSalesStoreProfile.CUSTODIAN_KIND, custodianId)
                claims += LocalSalesStoreProfile.activeCustodian(custodianId)
            }
            prefetcher.prefetchClaimKeys(claims)
        }

        val throughBound = query.periodThroughExclusive
        fun asOfPeriodEnd(timestamp: UtcInstant): Boolean = throughBound == null || timestamp < throughBound

        fun decodeRetailTimelineResult(result: StoredBytes): LocalSalesResultV1? {
            val primary = runCatching { LocalSalesResultCodec.decode(result) }
            if (primary.isSuccess) return primary.getOrNull()
            // "sales.collection.write" also carries v2 observation and v3 journal-first results.
            val isKnownAlternate = runCatching { LocalObservationResultCodecV2.decode(result) }.isSuccess ||
                runCatching { LocalFinancialResultCodecV3.decode(result) }.isSuccess
            if (isKnownAlternate) return null
            PosDiag.warn(
                component = "LocalBranchSummaryReads",
                event = "corrupt_retail_command_result",
                message = "Failed to decode committed retail collection command result during timeline scan",
                fields = mapOf("resultBytes" to result.size.toString()),
                error = primary.exceptionOrNull(),
            )
            throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
        }

        // Single-pass index of retail SALE_FINALIZED & COLLECTION_LOCKED timestamps (replaces O(N*M) instr() BLOB scans).
        var retailTimelineScanned = false
        var retailTimelineSupported = false
        val retailSaleFinalizedMap = HashMap<DomainId, UtcInstant>()
        val retailCollectionLockedMap = HashMap<DomainId, UtcInstant>()
        suspend fun ensureRetailTimelineScanned() {
            if (retailTimelineScanned) return
            retailTimelineScanned = true
            retailTimelineSupported = readView.scanCommittedCommandResults(RETAIL_COLLECTION_BEGIN_COMMANDS) { ev ->
                val decoded = decodeRetailTimelineResult(ev.result)
                if (decoded is LocalSalesResultV1.Applied) {
                    val docId = decoded.documentId
                    when (decoded.action) {
                        LocalSalesAction.SALE_FINALIZED ->
                            if (docId !in retailSaleFinalizedMap) retailSaleFinalizedMap[docId] = ev.committedAt
                        LocalSalesAction.COLLECTION_LOCKED ->
                            if (docId !in retailCollectionLockedMap) retailCollectionLockedMap[docId] = ev.committedAt
                        else -> Unit
                    }
                }
            }
        }

        suspend fun retailSaleFinalizedTime(saleId: DomainId, fallback: suspend () -> UtcInstant): UtcInstant {
            ensureRetailTimelineScanned()
            if (retailTimelineSupported) return retailSaleFinalizedMap[saleId] ?: fallback()
            val matched = readView.firstCommittedCommandResultForDocument(
                RETAIL_COLLECTION_BEGIN_COMMANDS,
                saleId,
                requiredMarker = LocalSalesAction.SALE_FINALIZED.name,
            ) { ev ->
                val decoded = decodeRetailTimelineResult(ev.result)
                decoded is LocalSalesResultV1.Applied &&
                    decoded.action == LocalSalesAction.SALE_FINALIZED &&
                    decoded.documentId == saleId
            }
            return matched?.committedAt ?: fallback()
        }

        var paidSaleCount = 0
        var beforeDiscount = 0L; var discount = 0L; var paidTotal = 0L
        var itemNet = 0L; var itemTax = 0L; var chargeNet = 0L; var chargeTax = 0L
        scanPages(LocalSalesStoreProfile.SALE_KIND) { pageIds ->
            prefetchSales(pageIds)
            for (id in pageIds) {
                val saleCut = readReturnSaleSource(readView, id)
                val sale = readEntitlement(readView, id).sale.value
                if (sale.quote.currency != cur) continue
                if (hasPeriodFilter) {
                    val saleTime = saleCut.normalizedFinalize?.identity?.recordedAt
                        ?: retailSaleFinalizedTime(id) {
                            sale.payments.maxOfOrNull { UtcInstant(it.attestation.occurredAt) }
                                ?: UtcInstant(LocalSalesStorage.cash(readView, sale.collectingSessionId).session.value.opening.evidence.occurredAt)
                        }
                    if (!inPeriod(saleTime)) continue
                }
                paidSaleCount++
                beforeDiscount = checkedAdd(beforeDiscount, sale.quote.beforeDiscountPayable.minor)
                discount = checkedAdd(discount, sale.quote.advertisedDiscount.minor)
                paidTotal = checkedAdd(paidTotal, sale.quote.payable.minor)
                for (c in sale.quote.components) {
                    when (c.kind) {
                        PriceComponentKind.ITEM_NET -> itemNet = checkedAdd(itemNet, c.posted.minor)
                        PriceComponentKind.ITEM_TAX -> itemTax = checkedAdd(itemTax, c.posted.minor)
                        PriceComponentKind.CHARGE_NET -> chargeNet = checkedAdd(chargeNet, c.posted.minor)
                        PriceComponentKind.CHARGE_TAX -> chargeTax = checkedAdd(chargeTax, c.posted.minor)
                    }
                }
            }
        }
        scanPages(LocalFoodFinancialProfileV1.SALE) { pageIds ->
            val recipes = checkNotNull(foodRecipes) { "report.summary.food_recipes_unavailable" }
            prefetcher.prefetchAggregates(LocalFoodFinancialProfileV1.SALE, pageIds)
            for (id in pageIds) {
                val paid = requiredFoodReportSource(readView, LocalFoodFinancialProfileV1.SALE, id)
                val sale = foodFinancialSale(paid.envelope)
                val original = foodFinancialCollectionCut(readView, sale.collection.id, recipes, includeClosed = true)
                requireFoodReportPaymentClaims(readView, original.value)
                requireFoodReportPaid(readView, original.value, id)
                requireFoodReportCancellation(readView, original.value)
                if (sale.quote.payable.currency != cur) continue
                if (hasPeriodFilter && !inPeriod(sale.finalizedAt)) continue
                paidSaleCount++
                val batches = sale.quote.batches.map { it.quote }
                for (batch in batches) {
                    beforeDiscount = checkedAdd(beforeDiscount, batch.beforeDiscountPayable.minor)
                    discount = checkedAdd(discount, batch.advertisedDiscount.minor)
                    for (c in batch.components) {
                        when (c.kind) {
                            PriceComponentKind.ITEM_NET -> itemNet = checkedAdd(itemNet, c.posted.minor)
                            PriceComponentKind.ITEM_TAX -> itemTax = checkedAdd(itemTax, c.posted.minor)
                            PriceComponentKind.CHARGE_NET -> chargeNet = checkedAdd(chargeNet, c.posted.minor)
                            PriceComponentKind.CHARGE_TAX -> chargeTax = checkedAdd(chargeTax, c.posted.minor)
                        }
                    }
                }
                paidTotal = checkedAdd(paidTotal, sale.quote.payable.minor)
            }
        }

        var returnCount = 0
        var returnAmount = 0L; var actualRefunds = 0L; var refundDue = 0L
        var cashRefunds = 0L; var externalRefunds = 0L
        scanPages(LocalSalesStoreProfile.RETURN_KIND) { pageIds ->
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.RETURN_KIND, pageIds)
            val sourceClaims = ArrayList<ClaimKey>(pageIds.size * 2)
            for (id in pageIds) {
                sourceClaims += LocalSalesStoreProfile.unique("accepted_return", id)
                sourceClaims += LocalSalesStoreProfile.unique("return_claim_source", id)
            }
            prefetcher.prefetchClaimKeys(sourceClaims)
            val saleIds = ArrayList<DomainId>(pageIds.size)
            val claimIds = ArrayList<DomainId>(pageIds.size)
            for (id in pageIds) {
                prefetcher.cachedClaim(LocalSalesStoreProfile.unique("accepted_return", id))?.let { saleIds += it }
                prefetcher.cachedClaim(LocalSalesStoreProfile.unique("return_claim_source", id))?.let { claimIds += it }
            }
            if (claimIds.isNotEmpty()) {
                prefetcher.prefetchAggregates(LocalSalesStoreProfile.RETURN_CLAIM_KIND, claimIds)
                prefetcher.prefetchAggregates(LocalSalesStoreProfile.RETURN_INTAKE_KIND, claimIds)
                prefetcher.prefetchAggregates(LocalReturnCaseProfileV1.CASE, claimIds)
                val claimLookups = ArrayList<ClaimKey>(claimIds.size * 5)
                for (claimId in claimIds) {
                    claimLookups += LocalReturnCaseProfileV1.source("claim", claimId)
                    claimLookups += LocalReturnCaseProfileV1.source("case", claimId)
                    claimLookups += LocalSalesStoreProfile.unique("return_intake", claimId)
                    claimLookups += LocalSalesStoreProfile.unique("return_claim", claimId)
                    claimLookups += LocalSalesStoreProfile.unique("claim_acceptance", claimId)
                }
                prefetcher.prefetchClaimKeys(claimLookups)
            }
            prefetchSales(saleIds)
            for (id in pageIds) {
                val saleId = readView.claim(LocalSalesStoreProfile.unique("accepted_return", id)) ?: error("report.summary.return.source")
                val claimId = readView.claim(LocalSalesStoreProfile.unique("return_claim_source", id)) ?: error("report.summary.return.source")
                val ret = readAcceptedReturn(readView, saleId, claimId, id).accepted.value
                if (ret.originalPayable.currency != cur) continue
                if (!hasPeriodFilter) {
                    returnCount++
                    returnAmount = checkedAdd(returnAmount, ret.originalPayable.minor)
                    actualRefunds = checkedAdd(actualRefunds, ret.refunded.minor)
                    refundDue = checkedAdd(refundDue, ret.due.minor)
                    for (a in ret.attempts) {
                        val r = a.refund ?: continue
                        if (r.tender == Tender.Cash) cashRefunds = checkedAdd(cashRefunds, r.amount.minor)
                        else if (r.tender is Tender.External) externalRefunds = checkedAdd(externalRefunds, r.amount.minor)
                    }
                } else {
                    val acceptedAt = UtcInstant(ret.inspectionEvidence.occurredAt)
                    if (inPeriod(acceptedAt)) {
                        returnCount++
                        returnAmount = checkedAdd(returnAmount, ret.originalPayable.minor)
                    }
                    var refundedAsOfEnd = 0L
                    for (a in ret.attempts) {
                        val r = a.refund ?: continue
                        val refundAt = UtcInstant(r.attestation.occurredAt)
                        if (inPeriod(refundAt)) {
                            actualRefunds = checkedAdd(actualRefunds, r.amount.minor)
                            if (r.tender == Tender.Cash) cashRefunds = checkedAdd(cashRefunds, r.amount.minor)
                            else if (r.tender is Tender.External) externalRefunds = checkedAdd(externalRefunds, r.amount.minor)
                        }
                        if (asOfPeriodEnd(refundAt)) {
                            refundedAsOfEnd = checkedAdd(refundedAsOfEnd, r.amount.minor)
                        }
                    }
                    if (asOfPeriodEnd(acceptedAt)) {
                        val dueAsOfEnd = checkedSub(ret.originalPayable.minor, refundedAsOfEnd)
                        requireLocalSalesSource(dueAsOfEnd >= 0L)
                        refundDue = checkedAdd(refundDue, dueAsOfEnd)
                    }
                }
            }
        }
        scanPages(LocalFoodFinancialProfileV1.REFUND) { pageIds ->
            val recipes = checkNotNull(foodRecipes) { "report.summary.food_recipes_unavailable" }
            prefetcher.prefetchAggregates(LocalFoodFinancialProfileV1.REFUND, pageIds)
            for (id in pageIds) {
                val row = requiredFoodReportSource(readView, LocalFoodFinancialProfileV1.REFUND, id)
                val value = foodFinancialRefund(row.envelope)
                val original = foodFinancialCollectionCut(readView, value.originalCollection.id, recipes, includeClosed = true)
                requireFoodRefundSource(original.value, value)
                requireFoodReportPaymentClaims(readView, original.value)
                requireFoodReportCancellation(readView, original.value)
                value.saleId?.let { requireFoodReportPaid(readView, original.value, it) }
                if (value.amount.currency != cur) continue
                if (!hasPeriodFilter) {
                    returnCount++
                    returnAmount = checkedAdd(returnAmount, value.amount.minor)
                    actualRefunds = checkedAdd(actualRefunds, value.refunded.minor)
                    refundDue = checkedAdd(refundDue, value.due.minor)
                    for (a in value.attempts) {
                        val r = a.refund ?: continue
                        if (r.tender == Tender.Cash) cashRefunds = checkedAdd(cashRefunds, r.amount.minor)
                        else if (r.tender is Tender.External) externalRefunds = checkedAdd(externalRefunds, r.amount.minor)
                    }
                } else {
                    if (inPeriod(value.acceptedAt)) {
                        returnCount++
                        returnAmount = checkedAdd(returnAmount, value.amount.minor)
                    }
                    var refundedAsOfEnd = 0L
                    for (a in value.attempts) {
                        val r = a.refund ?: continue
                        val refundAt = UtcInstant(r.attestation.occurredAt)
                        if (inPeriod(refundAt)) {
                            actualRefunds = checkedAdd(actualRefunds, r.amount.minor)
                            if (r.tender == Tender.Cash) cashRefunds = checkedAdd(cashRefunds, r.amount.minor)
                            else if (r.tender is Tender.External) externalRefunds = checkedAdd(externalRefunds, r.amount.minor)
                        }
                        if (asOfPeriodEnd(refundAt)) {
                            refundedAsOfEnd = checkedAdd(refundedAsOfEnd, r.amount.minor)
                        }
                    }
                    if (asOfPeriodEnd(value.acceptedAt)) {
                        val dueAsOfEnd = checkedSub(value.amount.minor, refundedAsOfEnd)
                        requireLocalSalesSource(dueAsOfEnd >= 0L)
                        refundDue = checkedAdd(refundDue, dueAsOfEnd)
                    }
                }
            }
        }

        val movementDeltaBySession = HashMap<DomainId, Long>()
        if (hasPeriodFilter && throughBound != null) {
            val standardCashFactSchema = LocalSalesStoreProfile.schema(LocalSalesStoreProfile.MOVEMENT_KIND)
            scanAllPages(LocalSalesStoreProfile.MOVEMENT_KIND) { pageIds ->
                prefetcher.prefetchAggregates(LocalSalesStoreProfile.MOVEMENT_KIND, pageIds)
                for (id in pageIds) {
                    val row = readView.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.MOVEMENT_KIND, id))
                        ?: error("report.summary.cash_movement.source")
                    requireLocalSalesSource(row.revision == Revision(1))
                    when (row.schema) {
                        standardCashFactSchema -> {
                            val fact = decodeLocalSalesSource(row.payload, LocalCashMovementFact.serializer())
                            requireLocalSalesSource(fact.scope == LocalSalesScope.from(readView.scope) && fact.sourceId == id)
                            if (fact.delta.currency == cur && asOfPeriodEnd(fact.evidence.occurredAt)) {
                                movementDeltaBySession[fact.sessionId] = checkedAdd(movementDeltaBySession[fact.sessionId] ?: 0L, fact.delta.minor)
                            }
                        }
                        "sales.food.cash-fact/v1" -> {
                            val fact = decodeLocalSalesSource(row.payload, FoodPaymentCashMovementFactV1.serializer())
                            requireLocalSalesSource(fact.scope == readView.scope && fact.sourceId == id && fact.kind == "CUSTOMER_RECEIPT")
                            if (fact.amount.currency == cur && asOfPeriodEnd(fact.evidence.occurredAt)) {
                                movementDeltaBySession[fact.sessionId] = checkedAdd(movementDeltaBySession[fact.sessionId] ?: 0L, fact.amount.minor)
                            }
                        }
                        else -> throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
                    }
                }
            }
            scanAllPages(CashNonSaleStoreProfile.MOVEMENT_KIND) { pageIds ->
                prefetcher.prefetchAggregates(CashNonSaleStoreProfile.MOVEMENT_KIND, pageIds)
                for (id in pageIds) {
                    val row = readView.aggregate(AggregateKey(CashNonSaleStoreProfile.MOVEMENT_KIND, id))
                        ?: error("report.summary.cash_movement.source")
                    val proj = CashNonSaleMovementCodec.decode(row.payload, readView.scope, id, row.revision)
                    if (proj.delta.currency == cur && asOfPeriodEnd(proj.occurredAt)) {
                        movementDeltaBySession[proj.sessionId] = checkedAdd(movementDeltaBySession[proj.sessionId] ?: 0L, proj.delta.minor)
                    }
                }
            }
        }

        var cashCount = 0; var openCash = 0; var closedCash = 0
        var expectedCash = 0L; var closingVariance = 0L; var safeDrops = 0L
        scanPages(CashNonSaleStoreProfile.SESSION_KIND) { pageIds ->
            prefetchCashSessions(pageIds)
            for (id in pageIds) {
                val session = LocalSalesStorage.cash(readView, id).session.value
                if (session.expectedCash.currency != cur) continue
                val data = cashView(session)
                if (!hasPeriodFilter) {
                    cashCount++
                    when (session.status) {
                        CashSessionStatus.OPEN -> openCash++
                        CashSessionStatus.SUBMITTED_CLOSED, CashSessionStatus.REVIEWED -> closedCash++
                        CashSessionStatus.CLOSING -> Unit
                    }
                    expectedCash = checkedAdd(expectedCash, data.expectedCash.minor)
                    closingVariance = checkedAdd(closingVariance, data.variance?.minor ?: 0L)
                    safeDrops = checkedAdd(safeDrops, data.safeDrops.minor)
                } else {
                    val openedAt = UtcInstant(session.opening.evidence.occurredAt)
                    val closedAt = session.closeReport?.count?.evidence?.occurredAt?.let(::UtcInstant)
                    if (inPeriod(openedAt)) {
                        cashCount++
                    }
                    if (asOfPeriodEnd(openedAt) && (closedAt == null || !asOfPeriodEnd(closedAt))) {
                        openCash++
                    }
                    if (closedAt != null && inPeriod(closedAt)) {
                        closedCash++
                        closingVariance = checkedAdd(closingVariance, data.variance?.minor ?: 0L)
                    }
                    val activeInPeriod = asOfPeriodEnd(openedAt) &&
                        (closedAt == null || query.periodFromInclusive == null || closedAt >= query.periodFromInclusive)
                    if (activeInPeriod) {
                        val sessionExpected = if (throughBound == null) data.expectedCash.minor
                        else checkedAdd(session.opening.amount.minor, movementDeltaBySession[id] ?: 0L)
                        expectedCash = checkedAdd(expectedCash, sessionExpected)
                    }
                }
            }
        }

        var transferCount = 0; var pendingTransfers = 0; var transferAmount = 0L
        scanPages(LocalSalesStoreProfile.TRANSFER_KIND) { pageIds ->
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.TRANSFER_KIND, pageIds)
            prefetcher.prefetchClaimKeys(pageIds.map { LocalSalesStoreProfile.unique("safe_transfer", it) })
            for (id in pageIds) {
                val tr = LocalSalesStorage.transfer(readView, id).value
                if (tr.amount.currency != cur) continue
                if (!hasPeriodFilter) {
                    transferCount++
                    if (tr.receipt == null) pendingTransfers++
                    transferAmount = checkedAdd(transferAmount, tr.amount.minor)
                } else {
                    val sentAt = UtcInstant(tr.sentEvidence.occurredAt)
                    if (inPeriod(sentAt)) {
                        transferCount++
                        transferAmount = checkedAdd(transferAmount, tr.amount.minor)
                        if (!tr.closingDisposition) {
                            safeDrops = checkedAdd(safeDrops, tr.amount.minor)
                        }
                    }
                    val receivedAt = tr.receipt?.occurredAt?.let(::UtcInstant)
                    if (asOfPeriodEnd(sentAt) && (receivedAt == null || !asOfPeriodEnd(receivedAt))) {
                        pendingTransfers++
                    }
                }
            }
        }

        var depCount = 0; var depCollected = 0L; var depRefunded = 0L; var depOutstanding = 0L
        scanPages(LocalDepositCodec.KIND) { pageIds ->
            prefetcher.prefetchAggregates(LocalDepositCodec.KIND, pageIds)
            val saleIds = ArrayList<DomainId>(pageIds.size)
            val claims = ArrayList<ClaimKey>(pageIds.size * 2)
            for (id in pageIds) {
                claims += LocalDepositCodec.claim(id)
                val row = prefetcher.cachedAggregate(LocalDepositCodec.key(id)) ?: continue
                val deposit = runCatching { decodeLocalSalesSource(row.payload, DepositRecordV1.serializer()).view }.getOrNull() ?: continue
                saleIds += deposit.saleId
                claims += LocalDepositCodec.portionClaim(deposit.portionId)
                for (refund in deposit.refunds) claims += LocalDepositCodec.refundClaim(refund.refundId)
            }
            prefetcher.prefetchAggregates(LocalDepositCodec.SALE_INDEX_KIND, saleIds)
            prefetcher.prefetchClaimKeys(claims)
            for (id in pageIds) {
                val dep = storedDeposit(readView, id).value
                if (dep.amountPerContainer.currency != cur) continue
                val col = checkedMul(dep.amountPerContainer.minor, dep.containers)
                if (!hasPeriodFilter) {
                    depCount++
                    val ref = checkedMul(dep.amountPerContainer.minor, dep.returned)
                    depCollected = checkedAdd(depCollected, col)
                    depRefunded = checkedAdd(depRefunded, ref)
                    depOutstanding = checkedAdd(depOutstanding, checkedSub(col, ref))
                } else {
                    if (inPeriod(dep.collectedAt)) {
                        depCount++
                        depCollected = checkedAdd(depCollected, col)
                    }
                    var refundedAsOfEnd = 0L
                    for (refund in dep.refunds) {
                        val expectedRefundMinor = checkedMul(dep.amountPerContainer.minor, refund.containers)
                        requireLocalSalesSource(refund.amount.currency == cur && refund.amount.minor == expectedRefundMinor)
                        if (inPeriod(refund.recordedAt)) {
                            depRefunded = checkedAdd(depRefunded, refund.amount.minor)
                        }
                        if (asOfPeriodEnd(refund.recordedAt)) {
                            refundedAsOfEnd = checkedAdd(refundedAsOfEnd, refund.amount.minor)
                        }
                    }
                    if (asOfPeriodEnd(dep.collectedAt)) {
                        val outstandingAsOfEnd = checkedSub(col, refundedAsOfEnd)
                        requireLocalSalesSource(outstandingAsOfEnd >= 0L)
                        depOutstanding = checkedAdd(depOutstanding, outstandingAsOfEnd)
                    }
                }
            }
        }

        fun attemptTimestamp(attempt: com.ukkera.pos.sales.PaymentAttempt): UtcInstant? =
            (attempt.payment?.attestation?.occurredAt ?: when (val obs = attempt.latestObservation) {
                is CollectionOutcome.CashReceived -> obs.evidence.occurredAt
                is CollectionOutcome.ExternalAttested -> obs.evidence.attestation.occurredAt
                is CollectionOutcome.NotPaid -> obs.evidence.occurredAt
                is CollectionOutcome.Unknown -> obs.evidence.occurredAt
                null -> null
            })?.let(::UtcInstant)

        fun decodeFoodTimelineResult(result: StoredBytes): LocalFoodFinancialResultV1? {
            val primary = runCatching { LocalFoodFinancialCodecV1.result(result) }
            if (primary.isSuccess) return primary.getOrNull()
            // "stock.food.write" also carries non-financial food order/preparation results.
            val isKnownAlternate = runCatching {
                localSalesDecode(result, LocalFoodResultV1.serializer())
            }.isSuccess
            if (isKnownAlternate) return null
            PosDiag.warn(
                component = "LocalBranchSummaryReads",
                event = "corrupt_food_command_result",
                message = "Failed to decode committed food command result during timeline scan",
                fields = mapOf("resultBytes" to result.size.toString()),
                error = primary.exceptionOrNull(),
            )
            throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
        }

        var foodTimelineScanned = false
        var foodTimelineSupported = false
        val foodCollectionLockedMap = HashMap<DomainId, UtcInstant>()
        suspend fun ensureFoodTimelineScanned() {
            if (foodTimelineScanned) return
            foodTimelineScanned = true
            foodTimelineSupported = readView.scanCommittedCommandResults(FOOD_COLLECTION_BEGIN_COMMANDS) { ev ->
                val decoded = decodeFoodTimelineResult(ev.result)
                val docId = decoded?.documentId
                if (decoded != null && decoded.code == "food.collection.locked" && docId != null && docId !in foodCollectionLockedMap) {
                    foodCollectionLockedMap[docId] = ev.committedAt
                }
            }
        }

        suspend fun retailCollectionLockTime(collectionId: DomainId, sessionOpenedAt: UtcInstant): UtcInstant {
            ensureRetailTimelineScanned()
            if (retailTimelineSupported) return retailCollectionLockedMap[collectionId] ?: sessionOpenedAt
            val matched = readView.firstCommittedCommandResultForDocument(
                RETAIL_COLLECTION_BEGIN_COMMANDS,
                collectionId,
                requiredMarker = LocalSalesAction.COLLECTION_LOCKED.name,
            ) { ev ->
                val decoded = decodeRetailTimelineResult(ev.result)
                decoded is LocalSalesResultV1.Applied &&
                    decoded.action == LocalSalesAction.COLLECTION_LOCKED &&
                    decoded.documentId == collectionId
            }
            return matched?.committedAt ?: sessionOpenedAt
        }

        suspend fun foodCollectionLockTime(collectionId: DomainId, sessionOpenedAt: UtcInstant): UtcInstant {
            ensureFoodTimelineScanned()
            if (foodTimelineSupported) return foodCollectionLockedMap[collectionId] ?: sessionOpenedAt
            val matched = readView.firstCommittedCommandResultForDocument(
                FOOD_COLLECTION_BEGIN_COMMANDS,
                collectionId,
                requiredMarker = "food.collection.locked",
            ) { ev ->
                val decoded = decodeFoodTimelineResult(ev.result)
                decoded != null && decoded.code == "food.collection.locked" && decoded.documentId == collectionId
            }
            return matched?.committedAt ?: sessionOpenedAt
        }

        var colCount = 0; var lockedPayable = 0L; var actualCollected = 0L; var remainingPayable = 0L; var unresolvedAttempts = 0
        scanPages(LocalSalesStoreProfile.COLLECTION_KIND) { pageIds ->
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.COLLECTION_KIND, pageIds)
            val orderIds = ArrayList<DomainId>(pageIds.size)
            val sessionIds = ArrayList<DomainId>(pageIds.size)
            val claimKeys = ArrayList<ClaimKey>(pageIds.size * 3)
            val linkIds = ArrayList<DomainId>(pageIds.size * 2)
            for (id in pageIds) {
                claimKeys += LocalSalesStoreProfile.unique("collection", id)
                val row = prefetcher.cachedAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.COLLECTION_KIND, id)) ?: continue
                val col = runCatching {
                    SalesSnapshotCodec.decodeHistoricalCollection(
                        row.text(),
                        SalesSnapshotBinding(SalesSnapshotKind.COLLECTION, readView.scope, id, row.domainRevision()),
                    )
                }.getOrNull() ?: continue
                orderIds += col.orderId
                sessionIds += col.cashSessionId
                claimKeys += LocalSalesStoreProfile.unique("order", col.orderId)
                for (attempt in col.attempts) {
                    claimKeys += LocalSalesStoreProfile.unique("payment_attempt", attempt.id)
                    if (attempt.payment != null) claimKeys += LocalSalesStoreProfile.unique("payment_record", attempt.id)
                }
                if (col.stockRequirements.normalized) {
                    linkIds += commerceLinkKey(LocalSalesStoreProfile.key(LocalSalesStoreProfile.COLLECTION_KIND, id)).id
                }
            }
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.ORDER_KIND, orderIds)
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.ORDER_CONTEXT_KIND, orderIds)
            prefetchCashSessions(sessionIds)
            val ownerIds = ArrayList<DomainId>(orderIds.size)
            val priceSourceIds = ArrayList<DomainId>(orderIds.size)
            val returnPolicyIds = ArrayList<DomainId>(orderIds.size)
            for (orderId in orderIds) {
                val orderRow = prefetcher.cachedAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_KIND, orderId)) ?: continue
                val order = runCatching {
                    SalesSnapshotCodec.decodeOrder(
                        orderRow.text(),
                        SalesSnapshotBinding(SalesSnapshotKind.ORDER, readView.scope, orderId, orderRow.domainRevision()),
                    )
                }.getOrNull() ?: continue
                ownerIds += order.ownerId
                order.priceSourceReference?.id?.let { priceSourceIds += it }
                order.returnPolicySourceReference?.id?.let { returnPolicyIds += it }
                if (order.stockRequirements.normalized) {
                    linkIds += commerceLinkKey(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_KIND, orderId)).id
                }
            }
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.WORK_KIND, ownerIds)
            for (ownerId in ownerIds) claimKeys += configuredClaim(LocalSalesStoreProfile.CUSTODIAN_KIND, ownerId)
            prefetcher.prefetchClaimKeys(claimKeys)
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.PRICE_SOURCES_KIND, priceSourceIds)
            prefetcher.prefetchAggregates(LocalSalesReturnPolicyCaptureCodecV2.KIND, returnPolicyIds)
            prefetcher.prefetchAggregates(COMMERCE_STOCK_LINK_KIND_V2, linkIds)
            val pageCollections = pageIds.map { id -> id to readCollection(readView, id) }
            val attemptStartedAt = if (hasPeriodFilter) {
                readView.committedOperationsRecordedAt(
                    pageCollections.flatMap { (_, cut) -> cut.collection.value.attempts.map { it.originalOperationId } },
                )
            } else emptyMap()
            for ((id, colCut) in pageCollections) {
                val col = colCut.collection.value
                if (col.quote.currency != cur) continue
                if (!hasPeriodFilter) {
                    colCount++
                    lockedPayable = checkedAdd(lockedPayable, col.quote.payable.minor)
                    actualCollected = checkedAdd(actualCollected, col.collected.minor)
                    remainingPayable = checkedAdd(remainingPayable, col.remainingPayable.minor)
                    unresolvedAttempts += col.attempts.count { it.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN) }
                } else {
                    val sessionOpenedAt = UtcInstant(colCut.cash.session.value.opening.evidence.occurredAt)
                    val lockTime = retailCollectionLockTime(id, sessionOpenedAt)
                    if (inPeriod(lockTime)) {
                        colCount++
                        lockedPayable = checkedAdd(lockedPayable, col.quote.payable.minor)
                    }
                    var collectedAsOfEnd = 0L
                    for (attempt in col.attempts) {
                        val payment = attempt.payment
                        val startedAt = attemptStartedAt[attempt.originalOperationId]
                        if (payment != null) {
                            val paidAt = UtcInstant(payment.attestation.occurredAt)
                            if (inPeriod(paidAt)) {
                                actualCollected = checkedAdd(actualCollected, payment.amount.minor)
                            }
                            if (asOfPeriodEnd(paidAt)) {
                                collectedAsOfEnd = checkedAdd(collectedAsOfEnd, payment.amount.minor)
                            }
                            if (startedAt != null && asOfPeriodEnd(startedAt) && !asOfPeriodEnd(paidAt)) {
                                unresolvedAttempts++
                            }
                        } else if (attempt.status == AttemptStatus.NOT_PAID) {
                            val resolvedAt = attemptTimestamp(attempt)
                            if (startedAt != null && asOfPeriodEnd(startedAt) && (resolvedAt == null || !asOfPeriodEnd(resolvedAt))) {
                                unresolvedAttempts++
                            }
                        } else if (attempt.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN)) {
                            val unresolvedSince = startedAt ?: attemptTimestamp(attempt) ?: lockTime
                            if (asOfPeriodEnd(unresolvedSince)) {
                                unresolvedAttempts++
                            }
                        }
                    }
                    if (asOfPeriodEnd(lockTime)) {
                        val remAsOfEnd = checkedSub(col.quote.payable.minor, collectedAsOfEnd)
                        requireLocalSalesSource(remAsOfEnd >= 0L)
                        remainingPayable = checkedAdd(remainingPayable, remAsOfEnd)
                    }
                }
            }
        }
        scanPages(LocalFoodFinancialProfileV1.COLLECTION) { pageIds ->
            val recipes = checkNotNull(foodRecipes) { "report.summary.food_recipes_unavailable" }
            prefetcher.prefetchAggregates(LocalFoodFinancialProfileV1.COLLECTION, pageIds)
            val pageFoodCollections = pageIds.map { id ->
                val cut = foodFinancialCollectionCut(readView, id, recipes, includeClosed = true)
                val col = cut.value
                requireFoodReportPaymentClaims(readView, col)
                col.saleId?.let { requireFoodReportPaid(readView, col, it) }
                requireFoodReportCancellation(readView, col)
                id to col
            }
            if (hasPeriodFilter) {
                prefetchCashSessions(pageFoodCollections.map { (_, col) -> col.cashSessionId })
            }
            val attemptStartedAt = if (hasPeriodFilter) {
                readView.committedOperationsRecordedAt(
                    pageFoodCollections.flatMap { (_, col) -> col.attempts.map { it.originalOperationId } },
                )
            } else emptyMap()
            for ((id, col) in pageFoodCollections) {
                if (col.quote.payable.currency != cur) continue
                if (!hasPeriodFilter) {
                    colCount++
                    lockedPayable = checkedAdd(lockedPayable, col.quote.payable.minor)
                    actualCollected = checkedAdd(actualCollected, col.collected.minor)
                    remainingPayable = checkedAdd(remainingPayable, col.remaining.minor)
                    unresolvedAttempts += col.attempts.count { it.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN) }
                } else {
                    val sessionOpenedAt = UtcInstant(LocalSalesStorage.cash(readView, col.cashSessionId).session.value.opening.evidence.occurredAt)
                    val lockTime = foodCollectionLockTime(id, sessionOpenedAt)
                    if (inPeriod(lockTime)) {
                        colCount++
                        lockedPayable = checkedAdd(lockedPayable, col.quote.payable.minor)
                    }
                    var collectedAsOfEnd = 0L
                    for (attempt in col.attempts) {
                        val payment = attempt.payment
                        val startedAt = attemptStartedAt[attempt.originalOperationId]
                        if (payment != null) {
                            val paidAt = UtcInstant(payment.attestation.occurredAt)
                            if (inPeriod(paidAt)) {
                                actualCollected = checkedAdd(actualCollected, payment.amount.minor)
                            }
                            if (asOfPeriodEnd(paidAt)) {
                                collectedAsOfEnd = checkedAdd(collectedAsOfEnd, payment.amount.minor)
                            }
                            if (startedAt != null && asOfPeriodEnd(startedAt) && !asOfPeriodEnd(paidAt)) {
                                unresolvedAttempts++
                            }
                        } else if (attempt.status == AttemptStatus.NOT_PAID) {
                            val resolvedAt = attemptTimestamp(attempt)
                            if (startedAt != null && asOfPeriodEnd(startedAt) && (resolvedAt == null || !asOfPeriodEnd(resolvedAt))) {
                                unresolvedAttempts++
                            }
                        } else if (attempt.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN)) {
                            val unresolvedSince = startedAt ?: attemptTimestamp(attempt) ?: lockTime
                            if (asOfPeriodEnd(unresolvedSince)) {
                                unresolvedAttempts++
                            }
                        }
                    }
                    val cancelledAt = col.cancellationRefundId?.let { refundId ->
                        foodFinancialRefund(requiredFoodReportSource(readView, LocalFoodFinancialProfileV1.REFUND, refundId).envelope).acceptedAt
                    }
                    if (asOfPeriodEnd(lockTime) && (cancelledAt == null || !asOfPeriodEnd(cancelledAt))) {
                        val remAsOfEnd = checkedSub(col.quote.payable.minor, collectedAsOfEnd)
                        requireLocalSalesSource(remAsOfEnd >= 0L)
                        remainingPayable = checkedAdd(remainingPayable, remAsOfEnd)
                    }
                }
            }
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
                    // Deterministic across RPC auth-check & execution cuts on the same branch revision;
                    // ReadReply.Data.observedAt carries the authoritative live observation timestamp.
                    observedAt = UtcInstant.parseCanonical("1970-01-01T00:00:00Z"),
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
                    wholePeriod = query.wholePeriod,
                    periodFromInclusive = query.periodFromInclusive,
                    periodThroughExclusive = query.periodThroughExclusive,
                )
                return localSalesEncode(summary, LocalBranchSummaryV1.serializer(), 32_768)
            }
        }
    }
}

private const val BRANCH_SUMMARY_BATCH_SIZE: Int = 100
private val RETAIL_COLLECTION_BEGIN_COMMANDS: Set<String> = setOf(
    StockStreamingCommandsV2.COLLECTION.name,
    LocalSalesStoreProfile.COLLECTION_COMMAND.name,
)
private val FOOD_COLLECTION_BEGIN_COMMANDS: Set<String> = setOf(
    StockStreamingCommandsV2.FOOD.name,
    LocalFoodFinancialProfileV1.COMMAND.name,
)

internal interface LocalReadBatchPrefetcher {
    suspend fun prefetchAggregates(kind: String, ids: Collection<DomainId>)
    suspend fun prefetchClaims(namespace: String, keys: Collection<String>)
    suspend fun prefetchClaimKeys(keys: Collection<ClaimKey>) {
        if (keys.isEmpty()) return
        for ((namespace, group) in keys.groupBy({ it.namespace }, { it.key })) {
            prefetchClaims(namespace, group)
        }
    }
    fun cachedAggregate(key: AggregateKey): StoredAggregate?
    fun cachedClaim(key: ClaimKey): DomainId?
    fun clearBatch()
}

internal fun branchSummaryBatchReadView(delegate: CommandReadView): CommandReadView = when (delegate) {
    is LocalReadBatchPrefetcher -> delegate
    is StockRelationalReadView -> StockRelationalBatchReadView(delegate)
    else -> PlainBatchReadView(delegate)
}

internal fun findBatchPrefetcher(view: CommandReadView): LocalReadBatchPrefetcher? = when (view) {
    is LocalReadBatchPrefetcher -> view
    is CommerceLoan -> findBatchPrefetcher(view.handoffBorrowedView())
    else -> null
}

private class BatchPointCache(private val delegate: CommandReadView) : LocalReadBatchPrefetcher {
    private val aggregateCache = HashMap<AggregateKey, StoredAggregate?>()
    private val claimCache = HashMap<ClaimKey, DomainId?>()

    suspend fun aggregate(key: AggregateKey): StoredAggregate? {
        if (aggregateCache.containsKey(key)) return aggregateCache[key]
        val row = delegate.aggregate(key)
        aggregateCache[key] = row
        return row
    }

    suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> {
        if (ids.isEmpty()) return emptyMap()
        val uniqueIds = ids.distinct()
        val missing = uniqueIds.filter { !aggregateCache.containsKey(AggregateKey(kind, it)) }
        for (chunk in missing.chunked(BRANCH_SUMMARY_BATCH_SIZE)) {
            val fetched = delegate.aggregates(kind, chunk)
            for (id in chunk) {
                aggregateCache[AggregateKey(kind, id)] = fetched[id]
            }
        }
        val out = LinkedHashMap<DomainId, StoredAggregate>(uniqueIds.size)
        for (id in uniqueIds) {
            aggregateCache[AggregateKey(kind, id)]?.let { out[id] = it }
        }
        return out
    }

    suspend fun claim(key: ClaimKey): DomainId? {
        if (claimCache.containsKey(key)) return claimCache[key]
        val owner = delegate.claim(key)
        claimCache[key] = owner
        return owner
    }

    suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> {
        if (keys.isEmpty()) return emptyMap()
        val uniqueKeys = keys.distinct()
        val missing = uniqueKeys.filter { !claimCache.containsKey(ClaimKey(namespace, it)) }
        for (chunk in missing.chunked(BRANCH_SUMMARY_BATCH_SIZE)) {
            val fetched = delegate.claims(namespace, chunk)
            for (k in chunk) {
                claimCache[ClaimKey(namespace, k)] = fetched[k]
            }
        }
        val out = LinkedHashMap<String, DomainId>(uniqueKeys.size)
        for (k in uniqueKeys) {
            claimCache[ClaimKey(namespace, k)]?.let { out[k] = it }
        }
        return out
    }

    override suspend fun prefetchAggregates(kind: String, ids: Collection<DomainId>) {
        if (ids.isEmpty()) return
        aggregates(kind, ids.toList())
    }

    override suspend fun prefetchClaims(namespace: String, keys: Collection<String>) {
        if (keys.isEmpty()) return
        claims(namespace, keys.toList())
    }

    override fun cachedAggregate(key: AggregateKey): StoredAggregate? = aggregateCache[key]
    override fun cachedClaim(key: ClaimKey): DomainId? = claimCache[key]
    override fun clearBatch() {
        aggregateCache.clear()
        claimCache.clear()
    }
}

private class PlainBatchReadView(
    private val delegate: CommandReadView,
    private val cache: BatchPointCache = BatchPointCache(delegate),
) : CommandReadView by delegate, LocalReadBatchPrefetcher by cache {
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = cache.aggregate(key)
    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = cache.aggregates(kind, ids)
    override suspend fun claim(key: ClaimKey): DomainId? = cache.claim(key)
    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = cache.claims(namespace, keys)
}

private class StockRelationalBatchReadView(
    private val delegate: StockRelationalReadView,
    private val cache: BatchPointCache = BatchPointCache(delegate),
) : StockRelationalReadView, CommandReadView by delegate, LocalReadBatchPrefetcher by cache {
    override suspend fun stockRelationalAccess(): StockRelationalAccess = delegate.stockRelationalAccess()
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = cache.aggregate(key)
    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = cache.aggregates(kind, ids)
    override suspend fun claim(key: ClaimKey): DomainId? = cache.claim(key)
    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = cache.claims(namespace, keys)
}

private fun checkedAdd(a: Long, b: Long): Long {
    val sum = a + b
    if (((a xor sum) and (b xor sum)) < 0L) {
        throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
    }
    return sum
}

private fun checkedSub(a: Long, b: Long): Long {
    val diff = a - b
    if (((a xor b) and (a xor diff)) < 0L) {
        throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
    }
    return diff
}

private fun checkedMul(a: Long, b: Long): Long {
    if ((a == Long.MIN_VALUE && b == -1L) || (b == Long.MIN_VALUE && a == -1L)) {
        throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
    }
    val product = a * b
    if (a != 0L && product / a != b) {
        throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
    }
    return product
}
