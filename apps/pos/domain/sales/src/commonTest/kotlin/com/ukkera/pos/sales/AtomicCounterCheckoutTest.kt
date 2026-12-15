package com.ukkera.pos.sales

import com.ukkera.pos.inventory.CollectionBinding
import com.ukkera.pos.inventory.CollectionExposure
import com.ukkera.pos.inventory.InventoryReservationHeader
import com.ukkera.pos.inventory.ReservationStatus
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class AtomicCounterCheckoutTest {

    private suspend fun normalizedOrder(f: SalesFixture, price: String = "100"): OwnedOrder {
        val quote = f.quote(price = price)
        val demands = quote.lines.map { RetailStockDemandV2(it.portionId, f.nextId(), f.nextId(), it.quantity) }
        val orderId = f.nextId()
        val ref = SalesPriceSourceReference(f.nextId(), PayloadDigest("2".repeat(64)))
        return Orders.create(
            f.command(SecurityAction.ORDER_CREATE, orderId, Revision(0)),
            f.scope, orderId, quote, RetailStockRequirements.normalized(demands), ref,
        ).value
    }

    private fun issuedHeader(
        reservationId: DomainId,
        order: OwnedOrder,
        collectionId: DomainId,
        issueId: DomainId,
    ): InventoryReservationHeader = InventoryReservationHeader(
        id = reservationId,
        binding = CollectionBinding(order.id, order.quote.revision, collectionId, order.ownerId, CollectionExposure.UNKNOWN),
        revision = Revision(2),
        status = ReservationStatus.ISSUED,
        expiresAtEpochMillis = null,
        allocationCount = order.quote.lines.size.toLong(),
        holdCount = 0L,
        issueId = issueId,
    )

    @Test
    fun cashAtomicCounterCheckoutCommitsAndRoundTripsSnapshots() = runTest {
        val f = SalesFixture()
        val order = normalizedOrder(f, "100")
        val session = f.openCash(egp(500))
        val collectionId = f.nextId()
        val reservationId = f.nextId()
        val saleId = f.nextId()
        val issueId = f.nextId()
        val attemptId = f.nextId()
        val cmd = f.command(SecurityAction.COLLECTION_FINALIZE, order.id, order.revision, order.quote.payable)
        val issued = issuedHeader(reservationId, order, collectionId, issueId)
        val payment = AtomicCounterPayment(
            attemptId = attemptId,
            tender = Tender.Cash,
            outcome = CollectionOutcome.CashReceived(egp(120), egp(20), f.evidence()),
        )

        val transition = Collections.atomicCounterCheckout(
            cmd, order, order.revision, session, session.revision,
            collectionId, reservationId, saleId, issueId, issued, payment,
        )
        val result = transition.value
        assertEquals(Revision(1), result.order.revision)
        assertEquals(collectionId, result.order.collectionId)
        assertEquals(saleId, result.order.paidSaleId)
        assertEquals(Revision(0), result.collection.revision)
        assertEquals(Revision(1), result.collection.lockedOrderRevision)
        assertEquals(CollectionStatus.FINALIZED_PAID, result.collection.status)
        assertEquals(egp(600), result.session.expectedCash)
        assertEquals(egp(120), result.session.totals.received)
        assertEquals(egp(20), result.session.totals.change)
        assertEquals(Revision(1), result.session.cashLedgerRevision)
        assertNotNull(result.payment)
        assertNotNull(result.movement)
        assertEquals(saleId, result.sale.id)
        assertEquals(1, result.sale.payments.size)

        SalesSnapshotLinks.requireCollection(result.collection, result.order, result.session)
        val decodedCollection = SalesSnapshotCodec.decodeHistoricalCollection(
            SalesSnapshotCodec.encodeCollection(result.collection),
            SalesSnapshotBinding(SalesSnapshotKind.COLLECTION, f.scope, collectionId, Revision(0)),
        )
        assertEquals(CollectionStatus.FINALIZED_PAID, decodedCollection.status)
        val decodedOrder = SalesSnapshotCodec.decodeOrder(
            SalesSnapshotCodec.encodeOrder(result.order),
            SalesSnapshotBinding(SalesSnapshotKind.ORDER, f.scope, order.id, Revision(1)),
        )
        val decodedCash = SalesSnapshotCodec.decodeCashSession(
            SalesSnapshotCodec.encodeCashSession(result.session),
            SalesSnapshotBinding(SalesSnapshotKind.CASH_SESSION, f.scope, session.id, Revision(1)),
        )
        SalesSnapshotLinks.requireCollection(decodedCollection, decodedOrder, decodedCash)
    }

    @Test
    fun externalTenderAtomicCounterCheckoutUpdatesExternalTotalsWithoutCashMovement() = runTest {
        val f = SalesFixture()
        val order = normalizedOrder(f, "75")
        val session = f.openCash(egp(500))
        val collectionId = f.nextId()
        val reservationId = f.nextId()
        val saleId = f.nextId()
        val issueId = f.nextId()
        val attemptId = f.nextId()
        val cmd = f.command(SecurityAction.COLLECTION_FINALIZE, order.id, order.revision, order.quote.payable)
        val issued = issuedHeader(reservationId, order, collectionId, issueId)
        val payment = AtomicCounterPayment(
            attemptId = attemptId,
            tender = f.external(),
            outcome = CollectionOutcome.ExternalAttested(f.externalEvidence()),
        )

        val result = Collections.atomicCounterCheckout(
            cmd, order, order.revision, session, session.revision,
            collectionId, reservationId, saleId, issueId, issued, payment,
        ).value

        assertEquals(egp(500), result.session.expectedCash)
        assertEquals(egp(75), result.session.totals.externalCollections)
        assertEquals(Revision(0), result.session.cashLedgerRevision)
        assertNull(result.movement)
        assertNotNull(result.payment)
        SalesSnapshotLinks.requireCollection(result.collection, result.order, result.session)
    }

    @Test
    fun zeroPayableAtomicCounterCheckoutLeavesCashSessionUnchanged() = runTest {
        val f = SalesFixture()
        val order = normalizedOrder(f, "0")
        val session = f.openCash(egp(500))
        val collectionId = f.nextId()
        val reservationId = f.nextId()
        val saleId = f.nextId()
        val issueId = f.nextId()
        val cmd = f.command(SecurityAction.COLLECTION_FINALIZE_ZERO, order.id, order.revision, order.quote.payable)
        val issued = issuedHeader(reservationId, order, collectionId, issueId)

        val result = Collections.atomicCounterCheckout(
            cmd, order, order.revision, session, session.revision,
            collectionId, reservationId, saleId, issueId, issued, null,
        ).value

        assertSame(session, result.session)
        assertNull(result.payment)
        assertNull(result.movement)
        assertEquals(0, result.collection.attempts.size)
        assertEquals(CollectionStatus.FINALIZED_PAID, result.collection.status)
        SalesSnapshotLinks.requireCollection(result.collection, result.order, result.session)
    }

    @Test
    fun invalidPaymentAndUnresolvedOutcomesReject() = runTest {
        val f = SalesFixture()
        val order = normalizedOrder(f, "100")
        val session = f.openCash(egp(500))
        val collectionId = f.nextId()
        val reservationId = f.nextId()
        val saleId = f.nextId()
        val issueId = f.nextId()
        val cmd = f.command(SecurityAction.COLLECTION_FINALIZE, order.id, order.revision, order.quote.payable)
        val issued = issuedHeader(reservationId, order, collectionId, issueId)

        assertRule(SalesRule.INSUFFICIENT_COVERAGE) {
            Collections.atomicCounterCheckout(
                cmd, order, order.revision, session, session.revision,
                collectionId, reservationId, saleId, issueId, issued, null,
            )
        }
        assertRule(SalesRule.INVALID_AMOUNT) {
            Collections.atomicCounterCheckout(
                cmd, order, order.revision, session, session.revision,
                collectionId, reservationId, saleId, issueId, issued,
                AtomicCounterPayment(f.nextId(), Tender.Cash, CollectionOutcome.CashReceived(egp(100), egp(10), f.evidence())),
            )
        }
        assertRule(SalesRule.INSUFFICIENT_COVERAGE) {
            Collections.atomicCounterCheckout(
                cmd, order, order.revision, session, session.revision,
                collectionId, reservationId, saleId, issueId, issued,
                AtomicCounterPayment(f.nextId(), Tender.Cash, CollectionOutcome.Unknown(f.evidence())),
            )
        }
        assertRule(SalesRule.REFERENCE_REQUIRED) {
            Collections.atomicCounterCheckout(
                cmd, order, order.revision, session, session.revision,
                collectionId, reservationId, saleId, issueId, issued,
                AtomicCounterPayment(f.nextId(), f.external(), CollectionOutcome.ExternalAttested(ExternalTenderEvidence(f.evidence(), null, null))),
            )
        }
    }
}
