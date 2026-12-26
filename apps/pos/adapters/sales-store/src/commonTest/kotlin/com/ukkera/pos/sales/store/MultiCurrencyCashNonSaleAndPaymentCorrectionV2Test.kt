package com.ukkera.pos.sales.store

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.ProposedOutcome
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.security.AuthorizationDecision
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class MultiCurrencyCashNonSaleAndPaymentCorrectionV2Test {
    @Test
    fun cashNonSaleV2AcceptsUsdAndKwdWhileV1RejectsNonEgp() = runTest {
        val handlerV2 = CashNonSaleMovementHandlerV2()
        assertEquals(CommandKey("sales.cash.move", 2), handlerV2.key)
        assertEquals(CashNonSaleStoreProfile.COMMAND_V2, handlerV2.key)

        for ((currency, openingMinor, moveMinor) in listOf(
            Triple(Currency.USD, 1_000_00L, 125_50L),
            Triple(Currency.KWD, 1_000_000L, 45_750L),
        )) {
            val fixture = CashStoreFixture()
            val opening = Money(currency, openingMinor)
            val moveAmount = Money(currency, moveMinor)

            // V1 codec must reject non-EGP
            val v1Req = CashNonSaleRequestV1(
                fixture.nextId(), Revision(0), fixture.nextId(), NonSaleCashKind.NON_SALE_PAY_IN,
                moveAmount, fixture.nextId(), fixture.occurred, "Multi-currency V1 rejection check",
            )
            assertFailsWith<IllegalArgumentException> {
                CashNonSaleCommandCodec.encode(v1Req)
            }

            // Open a session in the target currency
            val assignments = com.ukkera.pos.sales.CashAssignmentReadSet(
                fixture.scope, fixture.nextId(), Revision(2), null, null, fixture.owner, Revision(4), null,
            )
            val openOp = fixture.nextOperation()
            val openDigest = com.ukkera.pos.security.PayloadDigest("1".repeat(64))
            val openReq = com.ukkera.pos.sales.salesAuthorizationRequirement(
                com.ukkera.pos.security.SecurityAction.CASH_OPEN,
                fixture.scope, assignments.drawerId, assignments.drawerRevision, openOp, openDigest,
                "synthetic.fixture", fixture.owner, opening,
            )
            val openAuth = assertIs<AuthorizationDecision.Allowed>(
                fixture.decision(openReq, fixture.owner, maximum = Money(currency, Long.MAX_VALUE)),
            ).authorization
            val openCmd = com.ukkera.pos.sales.SalesCommand(openOp, openAuth, fixture.now.value, openDigest, "synthetic.fixture")
            val before = com.ukkera.pos.sales.CashSessions.open(
                openCmd, assignments, assignments.drawerRevision, assignments.custodianRevision,
                fixture.nextId(), kotlinx.datetime.LocalDate(2026, 10, 23),
                com.ukkera.pos.sales.CountedCash(opening, com.ukkera.pos.sales.CashierEvidence(fixture.nextId(), fixture.owner, fixture.occurred.value)),
                fixture.nextId(),
            ).value

            val reqV2 = CashNonSaleRequestV2(
                sessionId = before.id,
                expectedDomainRevision = before.revision,
                sourceId = fixture.nextId(),
                kind = NonSaleCashKind.NON_SALE_PAY_IN,
                amount = moveAmount,
                evidenceId = fixture.nextId(),
                occurredAt = fixture.occurred,
                reason = "Multi-currency pay-in (${currency.name})",
            )
            val encodedV2 = CashNonSaleCommandCodecV2.encode(reqV2)
            assertEquals(encodedV2, handlerV2.normalize(encodedV2))

            val ctx = CashNonSaleContext(
                fixture.scope, fixture.owner, fixture.nextOperation(),
                CashNonSaleStoreProfile.COMMAND_V2,
                semanticDigest(fixture.scope, fixture.owner, CashNonSaleStoreProfile.COMMAND_V2, encodedV2),
            )
            val prepared = prepareCashNonSaleV2(encodedV2, ctx, fixture.cut(before))
            val moveAuth = assertIs<AuthorizationDecision.Allowed>(
                fixture.decision(prepared.requirement, fixture.owner, maximum = Money(currency, Long.MAX_VALUE)),
            ).authorization
            val outcome = assertIs<ProposedOutcome.Apply>(prepared.evaluate(moveAuth, fixture.now))
            val decodedResult = assertIs<CashNonSaleResultV1.Applied>(CashNonSaleResultCodecV2.decode(outcome.result))
            assertEquals(opening + moveAmount, decodedResult.expectedCash)
            // V1 result codec must still reject non-EGP Applied results
            assertFailsWith<IllegalArgumentException> {
                CashNonSaleResultCodec.decode(outcome.result)
            }
        }
    }

    @Test
    fun paymentCorrectionV2AcceptsUsdAndKwdWhileV1RejectsNonEgp() {
        val fixture = CashStoreFixture()
        assertEquals(CommandKey("sales.payment-correction.write", 2), LocalPaymentCorrectionCodecV2.COMMAND)
        val evidence = LocalCashEvidenceV1(fixture.nextId(), fixture.occurred)

        for (amount in listOf(Money(Currency.USD, 42_50L), Money(Currency.KWD, 19_250L))) {
            // V1 rejects non-EGP
            assertFailsWith<IllegalArgumentException> {
                LocalPaymentCorrectionRequestV1(
                    saleId = fixture.nextId(),
                    paymentAttemptId = fixture.nextId(),
                    expectedSessionRevision = Revision(1),
                    expectedLatestCorrectionId = null,
                    expectedAmount = amount,
                    correctedTender = LocalTenderSelectionV1.Cash,
                    evidence = evidence,
                    reason = "Misclassified card as cash",
                )
            }

            // V2 accepts all 11 ISO currencies and round-trips canonically
            val reqV2 = LocalPaymentCorrectionRequestV2(
                saleId = fixture.nextId(),
                paymentAttemptId = fixture.nextId(),
                expectedSessionRevision = Revision(1),
                expectedLatestCorrectionId = null,
                expectedAmount = amount,
                correctedTender = LocalTenderSelectionV1.Cash,
                evidence = evidence,
                reason = "Misclassified card as cash",
            )
            val encoded = LocalPaymentCorrectionCodecV2.encode(reqV2)
            assertEquals(encoded, LocalPaymentCorrectionCodecV2.normalize(encoded))
            val decoded = LocalPaymentCorrectionCodecV2.decode(encoded)
            assertEquals(reqV2, decoded)
            assertEquals(amount, decoded.expectedAmount)
        }
    }
}
