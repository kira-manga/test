package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.pricing.PriceComponentKind
import com.ukkera.pos.sales.AttemptStatus
import com.ukkera.pos.sales.SalesSnapshotBinding
import com.ukkera.pos.sales.SalesSnapshotCodec
import com.ukkera.pos.sales.SalesSnapshotKind
import com.ukkera.pos.sales.SalesSnapshotLinks
import com.ukkera.pos.sales.Tender
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*

/**
 * Uses actual current Room aggregate/claim/companion readers with explicit financial-claim
 * consistency. These checks do not prove complete retained history or freshness of a restore. There
 * is no mutable report cache, source seeding, fabricated zero document, or repricing. Exactly
 * one bounded key page is hydrated in this borrowed transaction. Do not add page totals and
 * advertise them as a branch total: a later request can observe a different branch revision.
 *
 * Retail and FOOD use distinct durable source sections, not a mixed-kind UUID cursor. A
 * cash-session opening date is NOT a sale posting date. Period reports require an actual
 * durable posting-calendar/index profile; this reader does not invent one from today's clock.
 */
public class LocalBranchReportReadHandler(
    private val stock: LocalStockRepository? = null,
    private val foodRecipes: TransactionFoodRecipeSourceV1? = null,
) : MasterReadHandler {
    override val key: ReadKey = LocalBranchReportReadCodec.QUERY
    override fun normalize(input: StoredBytes): StoredBytes = LocalBranchReportReadCodec.encode(
        localSalesDecode(input, LocalBranchReportQueryV1.serializer(), 2_048))

    // Classification only: prepare/project still require the current actual VIEW/EXPORT grants.
    override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.REPORTS &&
            normalize(normalized) == normalized

    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(context.scope == view.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalBranchReportQueryV1.serializer(), 2_048)
        val food = query.section in setOf(LocalBranchReportSectionV1.FOOD_COLLECTIONS,
            LocalBranchReportSectionV1.FOOD_PAID_SALES, LocalBranchReportSectionV1.FOOD_REFUND_OBLIGATIONS)
        // Missing installed FOOD provenance is unavailable even for an empty key page.
        // The legacy no-argument reader never becomes an accepting FOOD/stock substitute.
        if (food) check(stock != null && foodRecipes != null) { "report.food.sources_not_installed" }
        if (query.section in setOf(LocalBranchReportSectionV1.PAYMENT_CORRECTIONS, LocalBranchReportSectionV1.RETAIL_TENDER_BREAKDOWNS))
            check(stock != null) { "report.payment_correction.sources_not_installed" }
        val existingPrefetcher = findBatchPrefetcher(view)
        val prefetcher: LocalReadBatchPrefetcher?
        val baseView: CommandReadView
        if (existingPrefetcher != null) {
            baseView = view
            prefetcher = existingPrefetcher
        } else if (view is CommerceLoan) {
            baseView = view
            prefetcher = null
        } else {
            val wrapped = branchSummaryBatchReadView(view)
            baseView = wrapped
            prefetcher = wrapped as LocalReadBatchPrefetcher
        }
        val loan = if (baseView is CommerceLoan) baseView else stock?.let { commerceLoan(baseView, it) } ?: baseView
        val sources = if (food) foodReadView(loan) else loan
        val kind = when (query.section) {
            LocalBranchReportSectionV1.CASH_SESSIONS -> CashNonSaleStoreProfile.SESSION_KIND
            LocalBranchReportSectionV1.COLLECTIONS -> LocalSalesStoreProfile.COLLECTION_KIND
            LocalBranchReportSectionV1.PAID_SALES, LocalBranchReportSectionV1.RETAIL_TENDER_BREAKDOWNS -> LocalSalesStoreProfile.SALE_KIND
            LocalBranchReportSectionV1.ACCEPTED_RETURNS -> LocalSalesStoreProfile.RETURN_KIND
            LocalBranchReportSectionV1.SAFE_TRANSFERS -> LocalSalesStoreProfile.TRANSFER_KIND
            LocalBranchReportSectionV1.FOOD_COLLECTIONS -> LocalFoodFinancialProfileV1.COLLECTION
            LocalBranchReportSectionV1.FOOD_PAID_SALES -> LocalFoodFinancialProfileV1.SALE
            LocalBranchReportSectionV1.FOOD_REFUND_OBLIGATIONS -> LocalFoodFinancialProfileV1.REFUND
            LocalBranchReportSectionV1.PAYMENT_CORRECTIONS -> LocalPaymentCorrectionProfileV1.RECORD
            LocalBranchReportSectionV1.CONTAINER_DEPOSITS -> LocalDepositCodec.KIND
            LocalBranchReportSectionV1.TIPS -> LocalTipCodec.KIND
        }
        val rows: List<LocalBranchReportRowV1>
        val nextAfter: DomainId?
        if (query.section == LocalBranchReportSectionV1.RETAIL_TENDER_BREAKDOWNS) {
            rows = listOf(retailTenderBreakdownReportRow(sources, checkNotNull(query.selectedSaleId)))
            nextAfter = null
        } else {
            val page = sources.aggregateKeys(kind, query.after, query.limit)
            check(page.keys.size <= query.limit && page.keys.all { it.kind == kind } &&
                page.keys.map { it.id.value } == page.keys.map { it.id.value }.distinct().sorted() &&
                page.keys.all { query.after == null || it.id.value > query.after.value } &&
                (page.nextAfter == null || page.nextAfter == page.keys.lastOrNull()?.id))
            val pageIds = page.keys.map { it.id }
            if (prefetcher != null && pageIds.isNotEmpty()) {
                prefetchReportPage(prefetcher, sources.scope, query.section, pageIds)
            }
            rows = if (query.section == LocalBranchReportSectionV1.ACCEPTED_RETURNS && sources is CommerceLoan) {
                sources.withReturnStockOriginals { shared ->
                    pageIds.map { reportRow(shared, query.section, it, foodRecipes) }
                }
            } else {
                pageIds.map {
                    if (query.profile == LocalBranchReportProjectionV1.FOOD_REFUND_PAYOUT_V2) foodRefundReportRow(sources, it)
                    else reportRow(sources, query.section, it, foodRecipes)
                }
            }
            nextAfter = page.nextAfter
        }
        val binding = ActionBinding(view.scope.branchId, Revision(0), context.semanticDigest, null, "report.current_documents")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM),
            context.scope, binding)) + if (query.delivery == LocalBranchReportDeliveryV1.EXPORT)
            listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.EXPORT), context.scope, binding))
        else emptyList()
        val result = LocalBranchReportResultV1.Page(query.section, query.delivery, query.after, rows, nextAfter, query.profile, query.selectedSaleId)
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == required.size && authorizations.zip(required).all { (proof, requirement) ->
                    proof.principalKind == PrincipalKind.LOCAL_EMPLOYEE && proof.isBoundTo(requirement, context.actorId)
                })
                if (query.section == LocalBranchReportSectionV1.PAYMENT_CORRECTIONS)
                    requireLocalSalesSource(rows.all { validPaymentCorrectionReportRow(it, observedAt) })
                if (query.section == LocalBranchReportSectionV1.RETAIL_TENDER_BREAKDOWNS)
                    requireLocalSalesSource(rows.all { validRetailTenderBreakdownReportRow(it, observedAt) })
                return localSalesEncode(result, LocalBranchReportResultV1.serializer())
            }
        }
    }
}

private suspend fun reportRow(view: CommandReadView, section: LocalBranchReportSectionV1, id: DomainId,
    foodRecipes: TransactionFoodRecipeSourceV1?): LocalBranchReportRowV1 =
    when (section) {
        LocalBranchReportSectionV1.CASH_SESSIONS -> {
            val value = LocalSalesStorage.cash(view, id).session.value
            val data = cashView(value)
            LocalBranchReportRowV1(id, value.revision, relatedDocumentId = value.drawerId, cashSessionId = id,
                status = value.status.name, businessDate = data.businessDate,
                pendingCount = data.pendingAttemptIds.size + data.pendingTransferIds.size,
                amounts = listOfNotNull(
                    amount(LocalBranchReportMetricV1.OPENING_FLOAT, data.opening),
                    amount(LocalBranchReportMetricV1.CASH_RECEIVED, data.received),
                    amount(LocalBranchReportMetricV1.CHANGE_GIVEN, data.change),
                    amount(LocalBranchReportMetricV1.CASH_REFUNDS, data.refunds),
                    amount(LocalBranchReportMetricV1.PAY_INS, data.payIns),
                    amount(LocalBranchReportMetricV1.PAY_OUTS, data.payOuts),
                    amount(LocalBranchReportMetricV1.SAFE_DROPS, data.safeDrops),
                    amount(LocalBranchReportMetricV1.EXPECTED_CASH, data.expectedCash),
                    amount(LocalBranchReportMetricV1.RESERVED_CASH_OUT, data.reservedCashOut),
                    amount(LocalBranchReportMetricV1.EXTERNAL_COLLECTIONS, data.externalCollections),
                    amount(LocalBranchReportMetricV1.EXTERNAL_REFUNDS, data.externalRefunds),
                    amount(LocalBranchReportMetricV1.CLOSING_EXPECTED, data.closingExpected),
                    amount(LocalBranchReportMetricV1.ACTUAL_COUNT, data.counted),
                    amount(LocalBranchReportMetricV1.VARIANCE, data.variance),
                    amount(LocalBranchReportMetricV1.RETAINED_FLOAT, data.retainedFloat),
                    amount(LocalBranchReportMetricV1.ACTUAL_SAFE_DELIVERY, data.actualSafeDelivery)))
        }
        LocalBranchReportSectionV1.PAYMENT_CORRECTIONS -> paymentCorrectionReportRow(view, id)
        LocalBranchReportSectionV1.RETAIL_TENDER_BREAKDOWNS -> error("report.retail_tenders.selection_required")
        LocalBranchReportSectionV1.COLLECTIONS -> {
            val value = readCollection(view, id).collection.value
            // Also reject a retained record claim when this current attempt has no payment.
            // No claim absence is converted into an invented zero or a guessed cash movement.
            for (attempt in value.attempts) {
                requireLocalSalesSource(view.claim(LocalSalesStoreProfile.unique("payment_record", attempt.id)) ==
                    if (attempt.payment == null) null else value.id)
            }
            val currency = value.quote.currency
            val payments = value.attempts.mapNotNull { it.payment }
            LocalBranchReportRowV1(id, value.revision, value.orderId, value.cashSessionId, value.status.name,
                pendingCount = value.attempts.count { it.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN) },
                amounts = listOfNotNull(
                    amount(LocalBranchReportMetricV1.LOCKED_PAYABLE, value.quote.payable),
                    amount(LocalBranchReportMetricV1.ACTUAL_COLLECTIONS, value.collected),
                    amount(LocalBranchReportMetricV1.REMAINING_COLLECTION, value.remainingPayable),
                    amount(LocalBranchReportMetricV1.CASH_COLLECTIONS, payments.filter { it.tender == Tender.Cash }.map { it.amount }.sumMoney(currency)),
                    amount(LocalBranchReportMetricV1.EXTERNAL_COLLECTIONS, payments.filter { it.tender is Tender.External }.map { it.amount }.sumMoney(currency))))
        }
        LocalBranchReportSectionV1.PAID_SALES -> {
            // Keep the historical paid/entitlement reader independent of current order/work.
            // Its normalized price-source path already requires the actual permanent sale
            // and entitlement producers in this same installed commerce loan. A damaged
            // normalized entitlement remains unavailable; it is never treated as zero rights.
            val cut = readEntitlement(view, id)
            val sale = cut.sale.value
            LocalBranchReportRowV1(id, cut.sale.stored.domainRevision(), sale.orderId, sale.collectingSessionId, "PAID_DOCUMENT",
                amounts = listOfNotNull(
                    amount(LocalBranchReportMetricV1.PAID_DOCUMENT_TOTAL_BEFORE_DISCOUNTS, sale.quote.beforeDiscountPayable),
                    amount(LocalBranchReportMetricV1.ADVERTISED_DISCOUNT, sale.quote.advertisedDiscount),
                    amount(LocalBranchReportMetricV1.PAID_DOCUMENT_TOTAL, sale.quote.payable)) +
                    componentAmounts(sale.quote.currency, sale.quote.components.map { it.kind to it.posted }))
        }
        LocalBranchReportSectionV1.ACCEPTED_RETURNS -> {
            val saleId = view.claim(LocalSalesStoreProfile.unique("accepted_return", id)) ?: error("report.return.source")
            val claimId = view.claim(LocalSalesStoreProfile.unique("return_claim_source", id)) ?: error("report.return.source")
            val value = readAcceptedReturn(view, saleId, claimId, id).accepted.value
            // Accepted-return decoding validates intrinsic amounts/links, but the legacy and
            // CASE readers do not themselves read these per-attempt financial source claims.
            // The decoded document caps this loop at 64 attempts. Refuse the entire page on
            // a missing/wrong/orphan claim; never present a guessed refund or settled liability.
            for (attempt in value.attempts) {
                requireLocalSalesSource(view.claim(LocalSalesStoreProfile.unique("refund_attempt", attempt.id)) == value.id)
                requireLocalSalesSource(view.claim(LocalSalesStoreProfile.unique("refund_record", attempt.id)) ==
                    if (attempt.refund == null) null else value.id)
            }
            val stockState = readReturnStockState(view, value.id)?.value
            stockState?.let {
                requireLocalSalesSource(
                    it.saleId == value.saleId && it.caseId == value.claimId &&
                        it.portionId == value.portionId && it.acceptedQuantity == value.quantity,
                )
            }
            val stockPosted = stockState?.postedQuantity ?: Quantity(value.quantity.unitId, 0, value.quantity.scale)
            val stockStatus = returnStockStatus(stockPosted, value.quantity)
            val pendingAttempts = value.attempts.count { it.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN) }
            val refundSettled = value.refundStatus == com.ukkera.pos.sales.RefundStatus.SETTLED &&
                value.due.minor == 0L && pendingAttempts == 0
            val completion = returnCompletionStatus(stockStatus, refundSettled)
            LocalBranchReportRowV1(id, value.revision, saleId, status = value.refundStatus.name,
                pendingCount = pendingAttempts,
                amounts = listOfNotNull(
                    amount(LocalBranchReportMetricV1.ACCEPTED_RETURN_AMOUNT, value.originalPayable),
                    amount(LocalBranchReportMetricV1.ACTUAL_REFUNDS, value.refunded),
                    amount(LocalBranchReportMetricV1.REFUND_DUE, value.due),
                    amount(LocalBranchReportMetricV1.CASH_REFUNDS, value.attempts.mapNotNull { it.refund }
                        .filter { it.tender == Tender.Cash }.map { it.amount }.sumMoney(value.originalPayable.currency)),
                    amount(LocalBranchReportMetricV1.EXTERNAL_REFUNDS, value.attempts.mapNotNull { it.refund }
                        .filter { it.tender is Tender.External }.map { it.amount }.sumMoney(value.originalPayable.currency))) +
                    componentAmounts(value.originalPayable.currency, value.components.map { it.kind to it.amount }),
                stockDispositionStatus = stockStatus.name,
                completionStatus = completion.name)
        }
        LocalBranchReportSectionV1.SAFE_TRANSFERS -> {
            val value = LocalSalesStorage.transfer(view, id).value
            val session = LocalSalesStorage.cash(view, value.senderSessionId).session.value
            val safe = LocalSalesStorage.safe(view, value.receivingCustodyId).value
            SalesSnapshotLinks.requireSafeTransfer(value, session)
            check(safe.received.currency == value.amount.currency &&
                view.claim(ClaimKey(LocalSalesStoreProfile.SAFE_RECEIPT_NAMESPACE, id.value)) ==
                (if (value.receipt == null) null else safe.id))
            LocalBranchReportRowV1(id, value.revision, value.receivingCustodyId, value.senderSessionId, value.status.name,
                pendingCount = if (value.receipt == null) 1 else 0,
                amounts = listOfNotNull(amount(LocalBranchReportMetricV1.TRANSFER_AMOUNT, value.amount)))
        }
        LocalBranchReportSectionV1.FOOD_COLLECTIONS, LocalBranchReportSectionV1.FOOD_PAID_SALES,
        LocalBranchReportSectionV1.FOOD_REFUND_OBLIGATIONS ->
            foodReportRow(view, checkNotNull(foodRecipes), section, id)
        LocalBranchReportSectionV1.CONTAINER_DEPOSITS -> {
            val deposit = storedDeposit(view, id).value
            val currency = deposit.amountPerContainer.currency
            val remaining = deposit.containers - deposit.returned
            fun checkedMulMinor(unitMinor: Long, count: Long): Long {
                if (unitMinor == 0L || count == 0L) return 0L
                check(unitMinor > 0L && count > 0L && unitMinor <= Long.MAX_VALUE / count) { "report.deposit.overflow" }
                return unitMinor * count
            }
            val collected = Money(currency, checkedMulMinor(deposit.amountPerContainer.minor, deposit.containers))
            val refunded = Money(currency, checkedMulMinor(deposit.amountPerContainer.minor, deposit.returned))
            val outstanding = Money(currency, checkedMulMinor(deposit.amountPerContainer.minor, remaining))
            val status = when {
                deposit.returned == 0L -> "HELD"
                remaining > 0L -> "PARTIALLY_RETURNED"
                else -> "FULLY_RETURNED"
            }
            LocalBranchReportRowV1(id, deposit.revision, relatedDocumentId = deposit.saleId, cashSessionId = deposit.sessionId,
                status = status, pendingCount = remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), amounts = listOfNotNull(
                    amount(LocalBranchReportMetricV1.DEPOSIT_COLLECTED, collected),
                    amount(LocalBranchReportMetricV1.DEPOSIT_REFUNDED, refunded),
                    amount(LocalBranchReportMetricV1.DEPOSIT_OUTSTANDING, outstanding)))
        }
        LocalBranchReportSectionV1.TIPS -> {
            val tip = storedTip(view, id).value
            LocalBranchReportRowV1(id, Revision(0), relatedDocumentId = tip.saleId, cashSessionId = tip.sessionId,
                status = tip.custodyAccount.name, pendingCount = 0,
                amounts = listOfNotNull(amount(LocalBranchReportMetricV1.TIP_COLLECTED, tip.amount)))
        }
    }

/** Actual original FOOD readers only. Nothing invokes today's recipe/pricing planner, a raw
 * private payment query, physical-money prompt, order command or refund-policy decision. */
private suspend fun foodReportRow(view: CommandReadView, recipes: TransactionFoodRecipeSourceV1,
    section: LocalBranchReportSectionV1, id: DomainId): LocalBranchReportRowV1 = when (section) {
    LocalBranchReportSectionV1.FOOD_COLLECTIONS -> {
        val cut = foodFinancialCollectionCut(view, id, recipes, includeClosed = true)
        val value = cut.value
        requireFoodReportPaymentClaims(view, value)
        value.saleId?.let { requireFoodReportPaid(view, value, it) }
        requireFoodReportCancellation(view, value)
        val payments = value.attempts.mapNotNull { it.payment }
        val currency = value.quote.payable.currency
        LocalBranchReportRowV1(id, value.revision, value.orderId, value.cashSessionId, value.status.name,
            pendingCount = value.attempts.count { it.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN) },
            amounts = listOfNotNull(
                amount(LocalBranchReportMetricV1.LOCKED_PAYABLE, value.quote.payable),
                amount(LocalBranchReportMetricV1.ACTUAL_COLLECTIONS, value.collected),
                amount(LocalBranchReportMetricV1.REMAINING_COLLECTION, value.remaining),
                amount(LocalBranchReportMetricV1.CASH_COLLECTIONS, payments.filter { it.tender == Tender.Cash }.map { it.amount }.sumMoney(currency)),
                amount(LocalBranchReportMetricV1.EXTERNAL_COLLECTIONS, payments.filter { it.tender is Tender.External }.map { it.amount }.sumMoney(currency))),
            storageRevision = cut.row.row.revision)
    }
    LocalBranchReportSectionV1.FOOD_PAID_SALES -> {
        val paid = requiredFoodReportSource(view, LocalFoodFinancialProfileV1.SALE, id)
        val sale = foodFinancialSale(paid.envelope)
        val original = foodFinancialCollectionCut(view, sale.collection.id, recipes, includeClosed = true)
        requireFoodReportPaymentClaims(view, original.value)
        requireFoodReportPaid(view, original.value, id)
        requireFoodReportCancellation(view, original.value)
        val batches = sale.quote.batches.map { it.quote }
        val currency = batches.firstOrNull()?.currency ?: sale.quote.payable.currency
        LocalBranchReportRowV1(id, Revision(paid.envelope.revision.value - 1), sale.orderId,
            sale.collection.cashSessionId, "PAID_DOCUMENT",
            amounts = listOfNotNull(
                amount(LocalBranchReportMetricV1.PAID_DOCUMENT_TOTAL_BEFORE_DISCOUNTS, batches.map { it.beforeDiscountPayable }.sumMoney(currency)),
                amount(LocalBranchReportMetricV1.ADVERTISED_DISCOUNT, batches.map { it.advertisedDiscount }.sumMoney(currency)),
                amount(LocalBranchReportMetricV1.PAID_DOCUMENT_TOTAL, sale.quote.payable)) +
                componentAmounts(currency, batches.flatMap { it.components }.map { it.kind to it.posted }, includeAbsentKinds = false),
            storageRevision = paid.row.revision, finalizedAt = sale.finalizedAt)
    }
    LocalBranchReportSectionV1.FOOD_REFUND_OBLIGATIONS -> {
        val row = requiredFoodReportSource(view, LocalFoodFinancialProfileV1.REFUND, id)
        val value = foodFinancialRefund(row.envelope)
        val original = foodFinancialCollectionCut(view, value.originalCollection.id, recipes, includeClosed = true)
        requireFoodRefundSource(original.value, value)
        requireFoodReportPaymentClaims(view, original.value)
        requireFoodReportCancellation(view, original.value)
        value.saleId?.let { requireFoodReportPaid(view, original.value, it) }
        // Preserve the original absent-profile projection: it never represented payout
        // attempts. Current payout reads explicitly select FOOD_REFUND_PAYOUT_V2 instead;
        // do not silently reinterpret a retained query/export's original format.
        requireLocalSalesSource(value.attempts.isEmpty())
        LocalBranchReportRowV1(id, value.revision, relatedDocumentId = value.originalCollection.id,
            status = value.status.name, amounts = listOfNotNull(
                amount(LocalBranchReportMetricV1.LOCKED_PAYABLE, value.originalQuotedTotal),
                amount(LocalBranchReportMetricV1.CANCELLED_COLLECTION_REFUND_LIABILITY, value.amount),
                amount(LocalBranchReportMetricV1.REFUND_DUE, value.due)),
            storageRevision = row.row.revision, originalPaidDocumentId = value.saleId)
    }
    else -> error("report.food.wrong_source_section")
}

internal suspend fun requiredFoodReportSource(view: CommandReadView, kind: String, id: DomainId): FoodFinancialRow =
    foodFinancialRead(view, kind, id) ?: error("report.food.original_source_missing")

internal suspend fun requireFoodReportPaid(view: CommandReadView, collection: com.ukkera.pos.sales.FoodCollection, saleId: DomainId) {
    val paid = requiredFoodReportSource(view, LocalFoodFinancialProfileV1.SALE, saleId)
    val rights = requiredFoodReportSource(view, LocalFoodFinancialProfileV1.ENTITLEMENT, saleId)
    requireFoodPaidSource(collection, foodFinancialSale(paid.envelope), foodFinancialEntitlement(rights.envelope))
}

internal suspend fun requireFoodReportPaymentClaims(view: CommandReadView, value: com.ukkera.pos.sales.FoodCollection) {
    for (attempt in value.attempts) {
        requireLocalSalesSource(view.claim(LocalSalesStoreProfile.unique("payment_attempt", attempt.id)) == value.id)
        requireLocalSalesSource(view.claim(LocalSalesStoreProfile.unique("payment_record", attempt.id)) ==
            if (attempt.payment == null) null else value.id)
    }
}

internal suspend fun requireFoodReportCancellation(view: CommandReadView, collection: com.ukkera.pos.sales.FoodCollection) {
    // Read the actual index even when no cancellation is named. An orphan/mismatched
    // liability is not a clean empty link or a successful partial financial observation.
    val index = foodFinancialRead(view, LocalFoodFinancialProfileV1.REFUND_INDEX, collection.orderId)
    val ids = (index?.envelope?.body as? FoodFinancialBodyV1.RefundIndex)?.refundIds.orEmpty()
    requireLocalSalesSource(ids == listOfNotNull(collection.cancellationRefundId))
    for (id in ids) {
        val refund = foodFinancialRefund(requiredFoodReportSource(view, LocalFoodFinancialProfileV1.REFUND, id).envelope)
        requireFoodRefundSource(collection, refund)
    }
}

private fun amount(metric: LocalBranchReportMetricV1, value: Money?): LocalBranchReportAmountV1? =
    value?.let { LocalBranchReportAmountV1(metric, it) }

/** Per-document bounded validated partitions, never an unbounded cumulative report sum. */
private fun List<Money>.sumMoney(currency: Currency): Money = fold(Money(currency, 0)) { total, value -> total + value }

private fun componentAmounts(currency: Currency, components: List<Pair<PriceComponentKind, Money>>,
    includeAbsentKinds: Boolean = true): List<LocalBranchReportAmountV1> =
    PriceComponentKind.entries.filter { includeAbsentKinds || components.any { component -> component.first == it } }.map { kind ->
        val metric = when (kind) {
            PriceComponentKind.ITEM_NET -> LocalBranchReportMetricV1.ITEM_NET
            PriceComponentKind.ITEM_TAX -> LocalBranchReportMetricV1.ITEM_TAX
            PriceComponentKind.CHARGE_NET -> LocalBranchReportMetricV1.CHARGE_NET
            PriceComponentKind.CHARGE_TAX -> LocalBranchReportMetricV1.CHARGE_TAX
        }
        LocalBranchReportAmountV1(metric, components.filter { it.first == kind }.map { it.second }.sumMoney(currency))
    }

/**
 * Batch-prefetches aggregates and claims for one bounded report page inside the same read-only
 * transaction so `reportRow(...)` avoids N+1 SQLite point lookups while preserving every
 * authoritative validation, claim check, and fail-closed refusal.
 */
private suspend fun prefetchReportPage(
    prefetcher: LocalReadBatchPrefetcher,
    scope: BranchScope,
    section: LocalBranchReportSectionV1,
    pageIds: List<DomainId>,
) {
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
                    SalesSnapshotBinding(SalesSnapshotKind.CASH_SESSION, scope, sessionId, row.domainRevision()),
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
                    SalesSnapshotBinding(SalesSnapshotKind.PAID_SALE, scope, saleId, saleRow.domainRevision()),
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
        for (orderId in orderIds) claimKeys += LocalSalesStoreProfile.unique("sale_order", orderId)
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

    when (section) {
        LocalBranchReportSectionV1.CASH_SESSIONS -> prefetchCashSessions(pageIds)
        LocalBranchReportSectionV1.PAID_SALES -> prefetchSales(pageIds)
        LocalBranchReportSectionV1.COLLECTIONS -> {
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
                        SalesSnapshotBinding(SalesSnapshotKind.COLLECTION, scope, id, row.domainRevision()),
                    )
                }.getOrNull() ?: continue
                orderIds += col.orderId
                sessionIds += col.cashSessionId
                claimKeys += LocalSalesStoreProfile.unique("order", col.orderId)
                for (attempt in col.attempts) {
                    claimKeys += LocalSalesStoreProfile.unique("payment_attempt", attempt.id)
                    claimKeys += LocalSalesStoreProfile.unique("payment_record", attempt.id)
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
                        SalesSnapshotBinding(SalesSnapshotKind.ORDER, scope, orderId, orderRow.domainRevision()),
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
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.PRICE_SOURCES_KIND, priceSourceIds)
            prefetcher.prefetchAggregates(LocalSalesReturnPolicyCaptureCodecV2.KIND, returnPolicyIds)
            prefetcher.prefetchAggregates(COMMERCE_STOCK_LINK_KIND_V2, linkIds)
            prefetcher.prefetchClaimKeys(claimKeys)
        }
        LocalBranchReportSectionV1.ACCEPTED_RETURNS -> {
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
        }
        LocalBranchReportSectionV1.SAFE_TRANSFERS -> {
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.TRANSFER_KIND, pageIds)
            val claims = ArrayList<ClaimKey>(pageIds.size * 2)
            for (id in pageIds) {
                claims += LocalSalesStoreProfile.unique("safe_transfer", id)
                claims += ClaimKey(LocalSalesStoreProfile.SAFE_RECEIPT_NAMESPACE, id.value)
            }
            prefetcher.prefetchClaimKeys(claims)
            val sessionIds = ArrayList<DomainId>(pageIds.size)
            val safeIds = ArrayList<DomainId>(pageIds.size)
            for (id in pageIds) {
                val row = prefetcher.cachedAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.TRANSFER_KIND, id)) ?: continue
                val transfer = runCatching {
                    SalesSnapshotCodec.decodeSafeTransfer(
                        row.text(),
                        SalesSnapshotBinding(SalesSnapshotKind.SAFE_TRANSFER, scope, id, row.domainRevision()),
                    )
                }.getOrNull() ?: continue
                sessionIds += transfer.senderSessionId
                safeIds += transfer.receivingCustodyId
            }
            prefetchCashSessions(sessionIds)
            prefetcher.prefetchAggregates(LocalSalesStoreProfile.SAFE_KIND, safeIds)
            prefetcher.prefetchClaimKeys(safeIds.map { configuredClaim(LocalSalesStoreProfile.SAFE_KIND, it) })
        }
        LocalBranchReportSectionV1.CONTAINER_DEPOSITS -> {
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
        }
        LocalBranchReportSectionV1.TIPS -> {
            prefetcher.prefetchAggregates(LocalTipCodec.KIND, pageIds)
            val saleIds = ArrayList<DomainId>(pageIds.size)
            val claims = ArrayList<ClaimKey>(pageIds.size)
            for (id in pageIds) {
                claims += LocalTipCodec.claim(id)
                val row = prefetcher.cachedAggregate(LocalTipCodec.key(id)) ?: continue
                val tip = runCatching { decodeLocalSalesSource(row.payload, TipRecordV1.serializer()).tip }.getOrNull() ?: continue
                saleIds += tip.saleId
            }
            prefetcher.prefetchAggregates(LocalTipCodec.SALE_INDEX_KIND, saleIds)
            prefetcher.prefetchClaimKeys(claims)
        }
        LocalBranchReportSectionV1.FOOD_COLLECTIONS ->
            prefetcher.prefetchAggregates(LocalFoodFinancialProfileV1.COLLECTION, pageIds)
        LocalBranchReportSectionV1.FOOD_PAID_SALES ->
            prefetcher.prefetchAggregates(LocalFoodFinancialProfileV1.SALE, pageIds)
        LocalBranchReportSectionV1.FOOD_REFUND_OBLIGATIONS ->
            prefetcher.prefetchAggregates(LocalFoodFinancialProfileV1.REFUND, pageIds)
        LocalBranchReportSectionV1.PAYMENT_CORRECTIONS ->
            prefetcher.prefetchAggregates(LocalPaymentCorrectionProfileV1.RECORD, pageIds)
        LocalBranchReportSectionV1.RETAIL_TENDER_BREAKDOWNS -> Unit
    }
}
