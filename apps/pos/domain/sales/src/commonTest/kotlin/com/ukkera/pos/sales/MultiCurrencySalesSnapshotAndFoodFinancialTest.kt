package com.ukkera.pos.sales

import com.ukkera.pos.pricing.DiscountLimits
import com.ukkera.pos.pricing.OperationalPricingEngine
import com.ukkera.pos.pricing.PricingRequest
import com.ukkera.pos.pricing.PricingSnapshot
import com.ukkera.pos.pricing.ResolvedPriceLine
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MultiCurrencySalesSnapshotAndFoodFinancialTest {
    private fun multiQuote(
        fixture: SalesFixture,
        currency: Currency,
        unitPriceText: String,
        portions: Int = 1,
        revision: Revision = Revision(5),
    ): PricingSnapshot {
        val tax = TaxSnapshot(fixture.nextId(), Revision(1), "MULTI_TAX", PercentageRate.parse("0"))
        val lines = (0 until portions).map {
            ResolvedPriceLine(
                fixture.nextId(),
                fixture.nextId(),
                Revision(2),
                fixture.quantity(1),
                UnitPrice.parse(currency, unitPriceText),
                TaxInclusion.EXCLUSIVE,
                tax,
                DiscountLimits.none(currency),
            )
        }
        return OperationalPricingEngine.calculate(PricingRequest(fixture.nextId(), revision, currency, lines))
    }

    private suspend fun openMultiCash(fixture: SalesFixture, opening: Money): CashSession {
        val assigned = fixture.assignment()
        val command = fixture.command(
            SecurityAction.CASH_OPEN,
            assigned.drawerId,
            assigned.drawerRevision,
            opening,
            maximum = Money(opening.currency, 100_000_000L),
        )
        return CashSessions.open(
            command,
            assigned,
            assigned.drawerRevision,
            assigned.custodianRevision,
            fixture.nextId(),
            LocalDate(2026, 10, 23),
            CountedCash(opening, fixture.evidence()),
            fixture.nextId(),
        ).value
    }

    @Test
    fun salesSnapshotCodecV6RoundTripsUsdAndKwdAndRejectsEgpAliasing() = runTest {
        for ((currency, priceText, openingMinor, receivedMinor) in listOf(
            Quad(Currency.USD, "25.50", 500_00L, 30_00L),
            Quad(Currency.KWD, "12.750", 500_000L, 15_000L),
        )) {
            val fixture = SalesFixture()
            val quote = multiQuote(fixture, currency, priceText)
            val opening = Money(currency, openingMinor)
            val session = openMultiCash(fixture, opening)

            val sessionBinding = SalesSnapshotBinding(SalesSnapshotKind.CASH_SESSION, session.scope, session.id, session.revision)
            val encodedSession = SalesSnapshotCodec.encodeCashSession(session)
            assertTrue(encodedSession.contains("\"schemaVersion\":${SalesSnapshotCodec.MULTI_CURRENCY_SCHEMA_VERSION}"))
            val decodedSession = SalesSnapshotCodec.decodeCashSession(encodedSession, sessionBinding)
            assertEquals(opening, decodedSession.expectedCash)

            val attemptId = fixture.nextId()
            val intentOp = fixture.nextOperation()
            val recordOp = fixture.nextOperation()
            val received = Money(currency, receivedMinor)
            val change = received - quote.payable
            val evidence = fixture.evidence()
            val outcome = CollectionOutcome.CashReceived(received, change, evidence)
            val payment = PaymentRecord(
                attemptId = attemptId,
                originalOperationId = intentOp,
                recordingOperationId = recordOp,
                collectionId = fixture.nextId(),
                collectorId = fixture.owner,
                cashSessionId = session.id,
                payerReference = null,
                tender = Tender.Cash,
                amount = quote.payable,
                cashReceived = received,
                changeGiven = change,
                attestation = evidence,
                externalEvidence = null,
            )
            val attempt = PaymentAttempt(
                id = attemptId,
                originalOperationId = intentOp,
                originalActorId = fixture.owner,
                originalCashSessionId = session.id,
                payerReference = null,
                tender = Tender.Cash,
                amount = quote.payable,
                status = AttemptStatus.ATTESTED_PAID,
                latestObservation = outcome,
                payment = payment,
            )
            val storedAttempt = StoredPaymentAttempt.from(attempt)
            // Legacy default (allowNonEgp = false) MUST reject non-EGP with MALFORMED
            val failure = assertFailsWith<SalesSnapshotRejectedException> {
                storedAttempt.restore(allowNonEgp = false)
            }
            assertEquals(SalesSnapshotFailure.MALFORMED, failure.failure)
            // V6 (allowNonEgp = true) restores cleanly
            assertEquals(quote.payable, storedAttempt.restore(allowNonEgp = true).amount)

            // Reject v6 aliasing an EGP cash session
            val egpSession = fixture.openCash(egp(100))
            val egpEncoded = SalesSnapshotCodec.encodeCashSession(egpSession)
            assertTrue(egpEncoded.contains("\"schemaVersion\":1"))
            val v6Aliased = egpEncoded.replace("\"schemaVersion\":1", "\"schemaVersion\":6")
            val egpBinding = SalesSnapshotBinding(SalesSnapshotKind.CASH_SESSION, egpSession.scope, egpSession.id, egpSession.revision)
            val aliasFailure = assertFailsWith<SalesSnapshotRejectedException> {
                SalesSnapshotCodec.decodeCashSession(v6Aliased, egpBinding)
            }
            assertEquals(SalesSnapshotFailure.UNSUPPORTED_VERSION, aliasFailure.failure)
        }
    }

    @Test
    fun foodFinancialQuoteAndSnapshotsSupportUsdAndKwdAndRejectMixedCurrencies() = runTest {
        for ((currency, priceText) in listOf(Currency.USD to "14.25", Currency.KWD to "3.500")) {
            val fixture = SalesFixture()
            val snap1 = multiQuote(fixture, currency, priceText, revision = Revision(0))
            val snap2 = multiQuote(fixture, currency, priceText, revision = Revision(0))
            val digest = PayloadDigest("b".repeat(64))
            val batches = listOf(
                FoodPriceBatch(snap1.snapshotId, digest, snap1),
                FoodPriceBatch(snap2.snapshotId, digest, snap2),
            )
            val foodQuote = FoodFinancialQuote(batches)
            assertEquals(currency, foodQuote.currency)
            assertEquals(snap1.payable + snap2.payable, foodQuote.payable)

            // FoodCurrentUnpaidPayable projects non-EGP quotes
            val portions = foodQuote.portionIds.map { portionId ->
                FoodPreparationState(
                    portionId = portionId,
                    revision = Revision(0),
                    status = FoodPreparationStatus.NOT_SENT,
                    fulfillment = FoodFulfillmentStatus.NOT_HANDED_OVER,
                    tasks = emptyList(),
                    reservationId = null,
                    issueId = null,
                    issueRevision = null,
                    sentAt = null,
                    cancellationReasonId = null,
                    cancellationRequestedAt = null,
                    servedAt = null,
                    pickedUpAt = null,
                )
            }
            val projected = FoodCurrentUnpaidPayable.project(
                originalQuotes = listOf(snap1, snap2),
                portions = portions,
                originalQuotedTotal = foodQuote.payable,
                financialCollectionId = null,
                closedByOperationId = null,
            )
            assertEquals(foodQuote.payable, projected)

            // Round-trip FoodFinancialSnapshots with multi-currency profile V2
            val session = openMultiCash(fixture, Money(currency, 1_000_000L))
            val orderId = fixture.nextId()
            val collectionId = fixture.nextId()
            val finPortions = foodQuote.portionIds.map { pid ->
                val batch = foodQuote.batchFor(pid)
                FoodFinancialPortion(
                    portionId = pid,
                    batchId = batch.id,
                    recipeSnapshotId = fixture.nextId(),
                    quantity = batch.quote.lines.single { it.portionId == pid }.quantity,
                    reservationId = fixture.nextId(),
                    stockOrigin = FoodStockOrigin.RESERVED_FOR_COLLECTION,
                )
            }
            val beginCmd = fixture.command(
                SecurityAction.COLLECTION_BEGIN,
                orderId,
                Revision(1),
                foodQuote.payable,
                maximum = Money(currency, 100_000_000L),
            )
            val collection = FoodCollections.begin(
                beginCmd, fixture.scope, orderId, Revision(1), fixture.owner, fixture.owner,
                session, session.revision, collectionId, foodQuote, finPortions,
            )
            val encoded = FoodFinancialSnapshots.encodeCollection(collection)
            assertTrue(encoded.contains(FoodFinancialSnapshots.PROFILE_V1_MULTI_CURRENCY))
            val decoded = FoodFinancialSnapshots.decodeCollection(encoded, fixture.scope, collectionId, collection.revision)
            assertEquals(foodQuote.payable, decoded.quote.payable)
            assertEquals(currency, decoded.quote.currency)

            // Round-trip FoodFinancialFramesV2
            val frame = FoodFinancialFramesV2.encodeCollection(collection)
            val decodedFrame = FoodFinancialFramesV2.decodeCollection(
                frame.document, fixture.scope, collectionId, collection.revision, batches, frame.sources,
            )
            assertEquals(foodQuote.payable, decodedFrame.quote.payable)
            assertNotNull(decodedFrame)
        }

        // Mixed-currency FoodFinancialQuote must be rejected
        val mixedFixture = SalesFixture()
        val usdSnap = multiQuote(mixedFixture, Currency.USD, "10.00")
        val kwdSnap = multiQuote(mixedFixture, Currency.KWD, "5.000")
        val digest = PayloadDigest("c".repeat(64))
        assertFailsWith<SalesRuleViolation> {
            FoodFinancialQuote(
                listOf(
                    FoodPriceBatch(usdSnap.snapshotId, digest, usdSnap),
                    FoodPriceBatch(kwdSnap.snapshotId, digest, kwdSnap),
                )
            )
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
