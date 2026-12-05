package com.ukkera.pos.sales

import com.ukkera.pos.pricing.PricingProfiles
import com.ukkera.pos.pricing.StoredPricingSnapshotCodec
import com.ukkera.pos.pricing.warmPricingCheckoutCodecs
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.concurrent.Volatile
import kotlinx.datetime.LocalDate

@Volatile
private var salesSnapshotCodecsWarmed: Boolean = false

/**
 * Pure in-memory JVM warmup exercising SalesSnapshotCodec + StoredPricingSnapshotCodec serializers
 * across all retail checkout aggregate types once per process. Zero IO, zero state or authority.
 */
public fun warmSalesSnapshotCodecs() {
    if (salesSnapshotCodecsWarmed) return
    salesSnapshotCodecsWarmed = true
    val quoteJson = warmPricingCheckoutCodecs()
    val id1 = DomainId("019ad62c-d830-7000-8000-000000000301")
    val id2 = DomainId("019ad62c-d830-7000-8000-000000000302")
    val id3 = DomainId("019ad62c-d830-7000-8000-000000000303")
    val id4 = DomainId("019ad62c-d830-7000-8000-000000000304")
    val id5 = DomainId("019ad62c-d830-7000-8000-000000000305")
    val op1 = OperationId(id1.value)
    val op2 = OperationId(id2.value)
    val scope = BranchScope(id1, id2, id3)
    val at = UtcInstant.parseCanonical("2026-08-01T08:00:00Z")
    val zero = Money(Currency.EGP, 0)
    val paid = Money(Currency.EGP, 11_400)
    val evidence = StoredCashierEvidence(id4, id5, at)
    val cashSession = StoredCashSession(
        drawerId = id1,
        custodianId = id5,
        businessDate = BusinessDate(LocalDate(2026, 8, 1)),
        opening = StoredCountedCash(Money(Currency.EGP, 100_000), evidence),
        openingSourceId = id2,
        totals = StoredCashTotals(paid, zero, zero, zero, zero, zero, zero, zero),
        expectedCash = Money(Currency.EGP, 111_400),
        reservedCashOut = zero,
        cashLedgerRevision = Revision(1),
        status = CashSessionStatus.OPEN.name,
        pendingAttemptIds = emptyList(),
        pendingTransferIds = emptyList(),
        closingCut = null,
        closeReport = null,
        review = null,
    )
    val decodedQuote = StoredPricingSnapshotCodec.decode(quoteJson)
    val qLine = decodedQuote.lines.single()
    val demand = listOf(RetailStockDemandV2(qLine.portionId, id3, id4, qLine.quantity))
    val order = StoredOrder(
        originalCreatorId = id5,
        ownerId = id5,
        quote = quoteJson,
        stockRequirements = null,
        handoff = null,
        collectionId = id1,
        paidSaleId = id2,
        normalizedStock = demand,
    )
    val payment = StoredPaymentRecord(
        attemptId = id3,
        originalOperationId = op1,
        recordingOperationId = op2,
        collectionId = id1,
        collectorId = id5,
        cashSessionId = id4,
        payerReference = null,
        tender = StoredTender.from(Tender.Cash),
        amount = paid,
        cashReceived = paid,
        changeGiven = zero,
        attestation = evidence,
        externalEvidence = null,
    )
    val attempt = StoredPaymentAttempt(
        id = id3,
        originalOperationId = op1,
        originalActorId = id5,
        originalCashSessionId = id4,
        payerReference = null,
        tender = StoredTender.from(Tender.Cash),
        amount = paid,
        status = AttemptStatus.ATTESTED_PAID.name,
        latestObservation = StoredCollectionOutcome.CashReceived(paid, zero, evidence),
        payment = payment,
    )
    val collection = StoredCollection(
        orderId = id2,
        lockedOrderRevision = Revision(1),
        originalCreatorId = id5,
        collectorId = id5,
        cashSessionId = id4,
        quote = quoteJson,
        stockRequirements = null,
        reservationId = id3,
        attempts = listOf(attempt),
        saleId = id1,
        normalizedStock = demand,
    )
    val shareRows = decodedQuote.components.map { comp ->
        StoredComponentTenderRow(comp.key, listOf(StoredTenderShare(id3, comp.posted)))
    }
    val paidSale = StoredPaidSale(
        orderId = id2,
        originalCreatorId = id5,
        collectorId = id5,
        collectingSessionId = id4,
        quote = quoteJson,
        stockIssueId = id3,
        payments = listOf(payment),
        originalTenderAllocations = shareRows,
    )
    val entitlement = StoredReceiptEntitlement(
        sale = paidSale,
        returnProfile = PricingProfiles.STORED_RETURN_V1,
        cursors = listOf(StoredConsumedQuantity(qLine.portionId, Quantity(qLine.quantity.unitId, 0, qLine.quantity.scale))),
        remainingComponentTenders = shareRows,
    )
    val cashBinding = SalesSnapshotBinding(SalesSnapshotKind.CASH_SESSION, scope, id4, Revision(1))
    val orderBinding = SalesSnapshotBinding(SalesSnapshotKind.ORDER, scope, id2, Revision(1))
    val colBinding = SalesSnapshotBinding(SalesSnapshotKind.COLLECTION, scope, id1, Revision(2))
    val saleBinding = SalesSnapshotBinding(SalesSnapshotKind.PAID_SALE, scope, id1, Revision(0))
    val entBinding = SalesSnapshotBinding(SalesSnapshotKind.RECEIPT_ENTITLEMENT, scope, id1, Revision(0))
    val cashEncoded = encodeSnapshot(cashBinding, cashSession, StoredCashSession.serializer())
    val orderEncoded = encodeSnapshot(orderBinding, order, StoredOrder.serializer(), SalesSnapshotCodec.NORMALIZED_STOCK_SCHEMA_VERSION)
    val colEncoded = encodeSnapshot(colBinding, collection, StoredCollection.serializer(), SalesSnapshotCodec.NORMALIZED_STOCK_SCHEMA_VERSION)
    val saleEncoded = encodeSnapshot(saleBinding, paidSale, StoredPaidSale.serializer())
    val entEncoded = encodeSnapshot(entBinding, entitlement, StoredReceiptEntitlement.serializer())
    repeat(256) {
        val cs = SalesSnapshotCodec.decodeCashSession(cashEncoded, cashBinding)
        SalesSnapshotCodec.encodeCashSession(cs)
        val ord = SalesSnapshotCodec.decodeOrder(orderEncoded, orderBinding)
        SalesSnapshotCodec.encodeOrder(ord)
        val col = SalesSnapshotCodec.decodeHistoricalCollection(colEncoded, colBinding)
        SalesSnapshotCodec.encodeCollection(col)
        val sale = SalesSnapshotCodec.decodePaidSale(saleEncoded, saleBinding)
        SalesSnapshotCodec.encodePaidSale(sale)
        val ent = SalesSnapshotCodec.decodeReceiptEntitlement(entEncoded, entBinding)
        SalesSnapshotCodec.encodeReceiptEntitlement(ent)
    }
}
