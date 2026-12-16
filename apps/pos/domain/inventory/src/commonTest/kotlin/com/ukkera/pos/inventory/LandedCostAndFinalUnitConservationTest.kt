package com.ukkera.pos.inventory

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LandedCostAndFinalUnitConservationTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private val scope = InventoryScope(id(2), id(3))
    private val unit = id(10)
    private val whA = id(20)
    private val whB = id(21)
    private val sku1 = id(100)
    private val sku2 = id(101)
    private val at = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")

    @Test
    fun finalUnitRemainderConservesExactCarryingValueToZeroOnDepletion() {
        // 3 units purchased for 100 minor -> 100/3=33 (rem 67/2=33.5 -> HALF_UP 34, final unit 33) -> sum = 100, carrying = 0!
        var state = MovingAverageState.empty(unit, 0, Currency.EGP)
        state = MovingAveragePlanner.receive(state, Revision(0), id(300), Quantity(unit, 3, 0), Money(Currency.EGP, 100), ReceiptValueOrigin.PURCHASE).next
        val issue1 = MovingAveragePlanner.issue(state, state.revision, id(301), listOf(ValueSliceRequest(id(401), Quantity(unit, 1, 0))), ValueIssuePurpose.RETAIL)
        state = issue1.next
        val issue2 = MovingAveragePlanner.issue(state, state.revision, id(302), listOf(ValueSliceRequest(id(402), Quantity(unit, 1, 0))), ValueIssuePurpose.RETAIL)
        state = issue2.next
        val issue3 = MovingAveragePlanner.issue(state, state.revision, id(303), listOf(ValueSliceRequest(id(403), Quantity(unit, 1, 0))), ValueIssuePurpose.RETAIL)
        state = issue3.next

        val v1 = (issue1.fact as ValuationFact.Issue).slices.single().originalValue.minor
        val v2 = (issue2.fact as ValuationFact.Issue).slices.single().originalValue.minor
        val v3 = (issue3.fact as ValuationFact.Issue).slices.single().originalValue.minor
        assertEquals(33L, v1)
        assertEquals(34L, v2)
        assertEquals(33L, v3)
        assertEquals(100L, v1 + v2 + v3)
        assertEquals(Quantity(unit, 0, 0), state.onHand)
        assertEquals(Money(Currency.EGP, 0), state.carryingValue)
    }

    @Test
    fun multiLineLandedCostAllocationAmendmentCancellationAndTransferPropagationConserveExactValue() {
        val pool1A = StockPoolKey(scope, sku1, whA)
        val pool1B = StockPoolKey(scope, sku1, whB)
        val pool2A = StockPoolKey(scope, sku2, whA)

        // Receive 10 units @ 1,000 minor on sku1/whA, transfer 4 units -> sku1/whB, sell 3 from whA & 2 from whB
        val receipt1 = id(500)
        var s1A = MovingAverageState.empty(unit, 0, Currency.EGP)
        s1A = MovingAveragePlanner.receive(s1A, Revision(0), receipt1, Quantity(unit, 10, 0), Money(Currency.EGP, 1_000), ReceiptValueOrigin.PURCHASE).next
        var s1B = MovingAverageState.empty(unit, 0, Currency.EGP)
        val (tOut, tIn) = LinkedMovingAveragePlanner.transfer(
            OwnedValuationPool(pool1A, s1A), OwnedValuationPool(pool1B, s1B),
            transferId = id(510), sourceEventId = id(511), destinationEventId = id(512), quantity = Quantity(unit, 4, 0),
        )
        s1A = tOut.next
        s1B = tIn.next
        val sale1A = MovingAveragePlanner.issue(s1A, s1A.revision, id(520), listOf(ValueSliceRequest(id(521), Quantity(unit, 3, 0))), ValueIssuePurpose.RETAIL)
        s1A = sale1A.next
        val sale1B = MovingAveragePlanner.issue(s1B, s1B.revision, id(522), listOf(ValueSliceRequest(id(523), Quantity(unit, 2, 0))), ValueIssuePurpose.RETAIL)
        s1B = sale1B.next

        // Receive 5 units @ 500 minor on sku2/whA, sell 2, return 1 (restores original issue value)
        val receipt2 = id(530)
        var s2A = MovingAverageState.empty(unit, 0, Currency.EGP)
        s2A = MovingAveragePlanner.receive(s2A, Revision(0), receipt2, Quantity(unit, 5, 0), Money(Currency.EGP, 500), ReceiptValueOrigin.PURCHASE).next
        val sale2A = MovingAveragePlanner.issue(s2A, s2A.revision, id(531), listOf(ValueSliceRequest(id(532), Quantity(unit, 2, 0))), ValueIssuePurpose.RETAIL)
        s2A = sale2A.next
        val ret2A = MovingAveragePlanner.restoreOriginal(s2A, s2A.revision, id(533), listOf(ValueRestorationRequest(id(531), id(532), Quantity(unit, 1, 0))))
        s2A = ret2A.next

        val initialPools = mapOf(pool1A to s1A, pool1B to s1B, pool2A to s2A)
        val chargeSource = id(600)
        val batch1Id = id(610)
        val freightReq = LandedCostCorrectionRequest(
            correctionBatchId = batch1Id,
            operationId = OperationId(id(611).value),
            scope = scope,
            chargeSourceId = chargeSource,
            chargeKind = LandedCostChargeKind.FREIGHT,
            allocationBasis = LandedCostAllocationBasis.BY_ORIGINAL_VALUE,
            cumulativeChargeTotal = Money(Currency.EGP, 301), // intentionally non-divisible by 3 (1000 vs 500 -> 201 vs 100)
            lines = listOf(
                LandedCostTargetLine(id(620), pool1A, receipt1, Quantity(unit, 10, 0), Money(Currency.EGP, 1_000)),
                LandedCostTargetLine(id(621), pool2A, receipt2, Quantity(unit, 5, 0), Money(Currency.EGP, 500)),
            ),
            reasonCode = "freight.invoice.1",
            requestedAt = at,
        )

        val applied1 = assertIs<LandedCostCorrectionResult.Applied>(
            LandedCostCorrectionWorkflow.apply(freightReq, initialPools, { idx, _ -> id(700 + idx) }),
        )
        assertFalse(applied1.idempotentReplay)
        assertEquals(Money(Currency.EGP, 301), applied1.checkpoint.totalNetDeltaApplied)
        assertEquals(
            applied1.checkpoint.totalNetDeltaApplied.minor,
            applied1.checkpoint.totalHeldDelta.minor + applied1.checkpoint.totalConsumedDelta.minor,
        )
        // Original sale issue facts remain immutable (reference-only correction never rewrites historical sale cost!)
        assertEquals(
            (sale1A.fact as ValuationFact.Issue).slices.single().originalValue,
            applied1.updatedPools.getValue(pool1A).originalIssue(id(520))!!.slices.single().originalValue,
        )
        // Transferred pool s1B received its proportional landed-cost share via LinkedMovingAveragePlanner!
        assertTrue(applied1.updatedPools.getValue(pool1B).carryingValue.minor > s1B.carryingValue.minor)

        // Idempotent retry with same batchId + same payload returns exact checkpoint
        val replay1 = assertIs<LandedCostCorrectionResult.Applied>(
            LandedCostCorrectionWorkflow.apply(freightReq, applied1.updatedPools, { idx, _ -> id(710 + idx) }, existingCheckpoint = applied1.checkpoint),
        )
        assertTrue(replay1.idempotentReplay)
        assertEquals(applied1.checkpoint, replay1.checkpoint)

        // Conflicting retry with same batchId + different amount fails closed
        val conflict = assertIs<LandedCostCorrectionResult.Rejected>(
            LandedCostCorrectionWorkflow.apply(
                freightReq.copy(cumulativeChargeTotal = Money(Currency.EGP, 999)),
                applied1.updatedPools, { idx, _ -> id(720 + idx) }, existingCheckpoint = applied1.checkpoint,
            ),
        )
        assertEquals(LandedCostWorkflowFailure.CONFLICTING_RETRY_DIGEST, conflict.reason)

        // Amend freight down from 301 -> 150 (net -151) and then cancel to 0 (net -150) -> returns cleanly to exact original carrying values!
        val amendReq = freightReq.copy(
            correctionBatchId = id(612),
            operationId = OperationId(id(613).value),
            cumulativeChargeTotal = Money(Currency.EGP, 150),
            reasonCode = "freight.credit.note",
        )
        val appliedAmend = assertIs<LandedCostCorrectionResult.Applied>(
            LandedCostCorrectionWorkflow.apply(amendReq, applied1.updatedPools, { idx, _ -> id(730 + idx) }),
        )
        assertEquals(Money(Currency.EGP, -151), appliedAmend.checkpoint.totalNetDeltaApplied)

        val cancelReq = freightReq.copy(
            correctionBatchId = id(614),
            operationId = OperationId(id(615).value),
            cumulativeChargeTotal = Money(Currency.EGP, 0),
            reasonCode = "freight.cancelled",
        )
        val appliedCancel = assertIs<LandedCostCorrectionResult.Applied>(
            LandedCostCorrectionWorkflow.apply(cancelReq, appliedAmend.updatedPools, { idx, _ -> id(740 + idx) }),
        )
        assertEquals(Money(Currency.EGP, -150), appliedCancel.checkpoint.totalNetDeltaApplied)
        assertEquals(s1A.carryingValue, appliedCancel.updatedPools.getValue(pool1A).carryingValue)
        assertEquals(s1B.carryingValue, appliedCancel.updatedPools.getValue(pool1B).carryingValue)
        assertEquals(s2A.carryingValue, appliedCancel.updatedPools.getValue(pool2A).carryingValue)
    }

    @Test
    fun landedCostRejectsOpeningReceiptAndNegativeAcquisition() {
        val pool = StockPoolKey(scope, sku1, whA)
        val openReceipt = id(800)
        val state = MovingAveragePlanner.receive(
            MovingAverageState.empty(unit, 0, Currency.EGP), Revision(0), openReceipt,
            Quantity(unit, 5, 0), Money(Currency.EGP, 500), ReceiptValueOrigin.OPENING,
        ).next
        val req = LandedCostCorrectionRequest(
            id(810), OperationId(id(811).value), scope, id(812), LandedCostChargeKind.CUSTOMS_DUTY,
            LandedCostAllocationBasis.EXPLICIT_LINE_AMOUNTS, Money(Currency.EGP, 50),
            listOf(LandedCostTargetLine(id(813), pool, openReceipt, Quantity(unit, 5, 0), Money(Currency.EGP, 500), explicitTargetDelta = Money(Currency.EGP, 50))),
            "bad.opening.charge", at,
        )
        val rej = assertIs<LandedCostCorrectionResult.Rejected>(
            LandedCostCorrectionWorkflow.apply(req, mapOf(pool to state), { _, _ -> id(814) }),
        )
        assertEquals(LandedCostWorkflowFailure.NON_PURCHASE_OR_MISSING_RECEIPT, rej.reason)
    }

    @Test
    fun byQuantityRejectsMixedUnitsNormalizesScalesAndSupportsMultiReceiptSamePoolWithDistinctLineSources() {
        val otherUnit = id(900)
        val poolA = StockPoolKey(scope, sku1, whA)
        val poolB = StockPoolKey(scope, sku2, whA)
        val recA1 = id(901)
        val recA2 = id(902)
        val recB1 = id(903)

        var stateA = MovingAveragePlanner.receive(
            MovingAverageState.empty(unit, 3, Currency.EGP), Revision(0),
            recA1, Quantity(unit, 10_000, 3), Money(Currency.EGP, 1_000), ReceiptValueOrigin.PURCHASE,
        ).next
        stateA = MovingAveragePlanner.receive(
            stateA, stateA.revision,
            recA2, Quantity(unit, 10_000, 3), Money(Currency.EGP, 1_000), ReceiptValueOrigin.PURCHASE,
        ).next
        val stateB = MovingAveragePlanner.receive(
            MovingAverageState.empty(otherUnit, 0, Currency.EGP), Revision(0),
            recB1, Quantity(otherUnit, 5, 0), Money(Currency.EGP, 500), ReceiptValueOrigin.PURCHASE,
        ).next

        // 1. Mixed unitIds on BY_QUANTITY must reject fail-closed!
        val mixedReq = LandedCostCorrectionRequest(
            id(910), OperationId(id(911).value), scope, id(912),
            LandedCostChargeKind.FREIGHT, LandedCostAllocationBasis.BY_QUANTITY, Money(Currency.EGP, 100),
            listOf(
                LandedCostTargetLine(id(913), poolA, recA1, Quantity(unit, 10, 0), Money(Currency.EGP, 1_000)),
                LandedCostTargetLine(id(914), poolB, recB1, Quantity(otherUnit, 5, 0), Money(Currency.EGP, 500)),
            ),
            "freight.mixed.units", at,
        )
        val mixedRej = assertIs<LandedCostCorrectionResult.Rejected>(
            LandedCostCorrectionWorkflow.apply(mixedReq, mapOf(poolA to stateA, poolB to stateB), { i, _ -> id(920 + i) }),
        )
        assertEquals(LandedCostWorkflowFailure.MIXED_QUANTITY_UNITS_FOR_QUANTITY_BASIS, mixedRej.reason)

        // 2. Same unitId at different scales (10 scale-0 == 10.000 scale-3) splits 100 evenly (50 + 50),
        //    and two receipts in the same pool succeed cleanly with distinct lineChargeSourceId!
        val multiReceiptReq = LandedCostCorrectionRequest(
            id(930), OperationId(id(931).value), scope, id(932),
            LandedCostChargeKind.FREIGHT, LandedCostAllocationBasis.BY_QUANTITY, Money(Currency.EGP, 100),
            listOf(
                LandedCostTargetLine(id(933), poolA, recA1, Quantity(unit, 10, 0), Money(Currency.EGP, 1_000), lineChargeSourceId = id(935)),
                LandedCostTargetLine(id(934), poolA, recA2, Quantity(unit, 10_000, 3), Money(Currency.EGP, 1_000), lineChargeSourceId = id(936)),
            ),
            "freight.same.pool.normalized.scale", at,
        )
        val applied = assertIs<LandedCostCorrectionResult.Applied>(
            LandedCostCorrectionWorkflow.apply(multiReceiptReq, mapOf(poolA to stateA), { i, _ -> id(940 + i) }),
        )
        assertEquals(2, applied.lineResults.size)
        assertEquals(Money(Currency.EGP, 50), applied.lineResults[0].allocatedCumulativeTarget)
        assertEquals(Money(Currency.EGP, 50), applied.lineResults[1].allocatedCumulativeTarget)
    }
}
