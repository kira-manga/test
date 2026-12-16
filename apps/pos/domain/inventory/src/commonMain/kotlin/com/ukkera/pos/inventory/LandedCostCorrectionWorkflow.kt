package com.ukkera.pos.inventory

import com.ukkera.pos.types.AllocationWeight
import com.ukkera.pos.types.CanonicalSha256
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import com.ukkera.pos.types.allocateByLargestRemainder

/**
 * Landed-cost and posted-correction workflow (#147, #148 / #20).
 *
 * Allocates late acquisition charges (freight, customs, insurance, brokerage, handling) across
 * eligible local PURCHASE receipt lines using exact largest-remainder conservation, and propagates
 * reference-only cost corrections through [MovingAveragePlanner.adjustReceiptCost] (single pool)
 * or [LinkedMovingAveragePlanner.correct] (same-branch multi-warehouse transfer lineage) without
 * altering historical sale prices, revenue, or supplier payables.
 */
public enum class LandedCostChargeKind {
    FREIGHT,
    CUSTOMS_DUTY,
    INSURANCE,
    BROKERAGE,
    HANDLING,
}

public enum class LandedCostAllocationBasis {
    BY_ORIGINAL_VALUE,
    BY_QUANTITY,
    BY_WEIGHT,
    EXPLICIT_LINE_AMOUNTS,
}

public data class LandedCostTargetLine(
    public val lineId: DomainId,
    public val poolKey: StockPoolKey,
    public val receiptId: DomainId,
    public val originalReceiptQuantity: Quantity,
    public val originalReceiptValue: Money,
    public val weightMinor: Long? = null,
    public val explicitTargetDelta: Money? = null,
    /**
     * Optional per-line acquisition charge source ID when one landed-cost batch allocates across
     * multiple distinct receipts within the same [StockPoolKey]. Defaults to [LandedCostCorrectionRequest.chargeSourceId].
     */
    public val lineChargeSourceId: DomainId? = null,
)

public data class LandedCostCorrectionRequest(
    public val correctionBatchId: DomainId,
    public val operationId: OperationId,
    public val scope: InventoryScope,
    public val chargeSourceId: DomainId,
    public val chargeKind: LandedCostChargeKind,
    public val allocationBasis: LandedCostAllocationBasis,
    /** Cumulative desired charge total for [chargeSourceId]; 0 cancels a prior charge cleanly. */
    public val cumulativeChargeTotal: Money,
    public val lines: List<LandedCostTargetLine>,
    public val reasonCode: String,
    public val requestedAt: UtcInstant,
)

public enum class LandedCostWorkflowFailure {
    WRONG_SCOPE,
    EMPTY_LINES,
    DUPLICATE_LINE_OR_POOL,
    CURRENCY_MISMATCH,
    INVALID_EXPLICIT_ALLOCATION_SUM,
    MISSING_WEIGHT_FOR_WEIGHT_BASIS,
    MIXED_QUANTITY_UNITS_FOR_QUANTITY_BASIS,
    ZERO_ALLOCATION_WEIGHT_TOTAL,
    NON_PURCHASE_OR_MISSING_RECEIPT,
    NEGATIVE_RESULTING_ACQUISITION,
    SOURCE_RECEIPT_REASSIGNMENT_FORBIDDEN,
    CONFLICTING_RETRY_DIGEST,
    VALUATION_REJECTION,
}

public data class LandedCostLineResult(
    public val lineId: DomainId,
    public val sourcePool: StockPoolKey,
    public val receiptId: DomainId,
    public val allocatedCumulativeTarget: Money,
    public val netDeltaApplied: Money,
    public val heldInventoryDelta: Money,
    public val consumedCogsVarianceDelta: Money,
    public val affectedPools: List<Pair<StockPoolKey, ValuationPlan>>,
)

public data class LandedCostCorrectionCheckpoint(
    public val correctionBatchId: DomainId,
    public val operationId: OperationId,
    public val chargeSourceId: DomainId,
    public val planDigest: String,
    public val cumulativeChargeTotal: Money,
    public val totalNetDeltaApplied: Money,
    public val totalHeldDelta: Money,
    public val totalConsumedDelta: Money,
    public val committedAt: UtcInstant,
)

public sealed interface LandedCostCorrectionResult {
    public data class Applied(
        public val checkpoint: LandedCostCorrectionCheckpoint,
        public val lineResults: List<LandedCostLineResult>,
        public val updatedPools: Map<StockPoolKey, MovingAverageState>,
        public val idempotentReplay: Boolean,
    ) : LandedCostCorrectionResult

    public data class Rejected(
        public val reason: LandedCostWorkflowFailure,
        public val detail: String,
    ) : LandedCostCorrectionResult
}

public object LandedCostCorrectionWorkflow {
    /** Public bridge for linked multi-warehouse transfer valuation planning (paired with landed-cost correction). */
    public fun transferOwnedPools(
        source: OwnedValuationPool,
        destination: OwnedValuationPool,
        transferId: DomainId,
        sourceEventId: DomainId,
        destinationEventId: DomainId,
        quantity: Quantity,
    ): Pair<ValuationPlan, ValuationPlan> =
        LinkedMovingAveragePlanner.transfer(source, destination, transferId, sourceEventId, destinationEventId, quantity)

    /**
     * Computes exact deterministic largest-remainder allocation of [request.cumulativeChargeTotal]
     * across [request.lines], then propagates every line's cumulative target through
     * [MovingAveragePlanner] / [LinkedMovingAveragePlanner] while verifying exact conservation:
     * `sum(heldDelta) + sum(consumedDelta) == sum(netDeltaApplied)`.
     */
    public fun apply(
        request: LandedCostCorrectionRequest,
        pools: Map<StockPoolKey, MovingAverageState>,
        adjustmentIdForLine: (lineIndex: Int, lineId: DomainId) -> DomainId,
        existingCheckpoint: LandedCostCorrectionCheckpoint? = null,
    ): LandedCostCorrectionResult {
        if (request.lines.isEmpty()) {
            return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.EMPTY_LINES, "Landed-cost correction requires at least one receipt line")
        }
        val digest = computeDigest(request)
        if (existingCheckpoint != null && existingCheckpoint.correctionBatchId == request.correctionBatchId) {
            if (existingCheckpoint.planDigest != digest || existingCheckpoint.chargeSourceId != request.chargeSourceId) {
                return LandedCostCorrectionResult.Rejected(
                    LandedCostWorkflowFailure.CONFLICTING_RETRY_DIGEST,
                    "Correction batch ${request.correctionBatchId} already committed with a different payload digest",
                )
            }
            return LandedCostCorrectionResult.Applied(existingCheckpoint, emptyList(), pools, idempotentReplay = true)
        }
        if (request.lines.any { it.poolKey.scope != request.scope }) {
            return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.WRONG_SCOPE, "All target lines must belong to branch scope ${request.scope}")
        }
        if (request.lines.map { it.lineId }.distinct().size != request.lines.size ||
            request.lines.map { it.poolKey to it.receiptId }.distinct().size != request.lines.size) {
            return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.DUPLICATE_LINE_OR_POOL, "Duplicate lineId or (pool, receipt) target in landed-cost batch")
        }
        val currency = request.cumulativeChargeTotal.currency
        if (request.lines.any { it.originalReceiptValue.currency != currency }) {
            return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.CURRENCY_MISMATCH, "Line currency must match landed-cost charge currency $currency")
        }

        val allocatedTargets: Map<DomainId, Money> = when (request.allocationBasis) {
            LandedCostAllocationBasis.EXPLICIT_LINE_AMOUNTS -> {
                if (request.lines.any { it.explicitTargetDelta == null || it.explicitTargetDelta.currency != currency }) {
                    return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.CURRENCY_MISMATCH, "Every line needs an explicitTargetDelta in $currency")
                }
                var sum = 0L
                for (line in request.lines) {
                    sum = checkedAddSigned(sum, checkNotNull(line.explicitTargetDelta).minor)
                        ?: return LandedCostCorrectionResult.Rejected(
                            LandedCostWorkflowFailure.INVALID_EXPLICIT_ALLOCATION_SUM,
                            "Explicit line targets sum overflows signed 64-bit bounds",
                        )
                }
                if (sum != request.cumulativeChargeTotal.minor) {
                    return LandedCostCorrectionResult.Rejected(
                        LandedCostWorkflowFailure.INVALID_EXPLICIT_ALLOCATION_SUM,
                        "Explicit line targets sum ($sum) != cumulativeChargeTotal (${request.cumulativeChargeTotal.minor})",
                    )
                }
                request.lines.associate { it.lineId to checkNotNull(it.explicitTargetDelta) }
            }
            LandedCostAllocationBasis.BY_ORIGINAL_VALUE,
            LandedCostAllocationBasis.BY_QUANTITY,
            LandedCostAllocationBasis.BY_WEIGHT -> {
                val quantityMaxScale = if (request.allocationBasis == LandedCostAllocationBasis.BY_QUANTITY) {
                    val unitIds = request.lines.map { it.originalReceiptQuantity.unitId }.distinct()
                    if (unitIds.size > 1) {
                        return LandedCostCorrectionResult.Rejected(
                            LandedCostWorkflowFailure.MIXED_QUANTITY_UNITS_FOR_QUANTITY_BASIS,
                            "BY_QUANTITY landed-cost allocation requires all lines to share the same unitId",
                        )
                    }
                    request.lines.maxOf { it.originalReceiptQuantity.scale }
                } else {
                    0
                }
                val weights = mutableListOf<AllocationWeight>()
                var weightTotal = 0L
                for (line in request.lines) {
                    val w = when (request.allocationBasis) {
                        LandedCostAllocationBasis.BY_ORIGINAL_VALUE -> line.originalReceiptValue.minor
                        LandedCostAllocationBasis.BY_QUANTITY -> {
                            scaleUpChecked(
                                line.originalReceiptQuantity.scaled,
                                quantityMaxScale - line.originalReceiptQuantity.scale,
                            ) ?: return LandedCostCorrectionResult.Rejected(
                                LandedCostWorkflowFailure.VALUATION_REJECTION,
                                "Normalized quantity weight overflows signed 64-bit bounds on ${line.lineId}",
                            )
                        }
                        LandedCostAllocationBasis.BY_WEIGHT -> line.weightMinor
                            ?: return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.MISSING_WEIGHT_FOR_WEIGHT_BASIS, "Line ${line.lineId} missing weightMinor")
                        LandedCostAllocationBasis.EXPLICIT_LINE_AMOUNTS -> error("unreachable")
                    }
                    if (w < 0L) {
                        return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.ZERO_ALLOCATION_WEIGHT_TOTAL, "Negative allocation weight on ${line.lineId}")
                    }
                    weightTotal = checkedAddSigned(weightTotal, w)
                        ?: return LandedCostCorrectionResult.Rejected(
                            LandedCostWorkflowFailure.VALUATION_REJECTION,
                            "Total allocation weight overflows signed 64-bit bounds",
                        )
                    weights += AllocationWeight(line.lineId.value, w)
                }
                if (weightTotal <= 0L) {
                    return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.ZERO_ALLOCATION_WEIGHT_TOTAL, "Total allocation weight must be strictly positive")
                }
                val shares = allocateByLargestRemainder(request.cumulativeChargeTotal, weights)
                request.lines.associate { line ->
                    line.lineId to shares.single { it.key == line.lineId.value }.amount
                }
            }
        }
        // Conservation guarantee at allocation step
        var allocatedSum = 0L
        for (target in allocatedTargets.values) {
            allocatedSum = checkNotNull(checkedAddSigned(allocatedSum, target.minor)) {
                "Landed-cost allocation sum overflowed signed 64-bit bounds"
            }
        }
        check(allocatedSum == request.cumulativeChargeTotal.minor) {
            "Landed-cost allocation failed minor-unit conservation"
        }

        val workingPools = pools.toMutableMap()
        val lineResults = mutableListOf<LandedCostLineResult>()
        var totalNet = 0L
        var totalHeld = 0L
        var totalConsumed = 0L

        for ((index, line) in request.lines.withIndex()) {
            val state = workingPools[line.poolKey]
                ?: return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.NON_PURCHASE_OR_MISSING_RECEIPT, "Valuation pool ${line.poolKey} missing")
            val targetDelta = allocatedTargets.getValue(line.lineId)
            val effectiveSourceId = line.lineChargeSourceId ?: request.chargeSourceId
            val priorTarget = state.costTargets.singleOrNull { it.sourceId == effectiveSourceId }
            if (priorTarget != null && priorTarget.receiptId != line.receiptId) {
                return LandedCostCorrectionResult.Rejected(
                    LandedCostWorkflowFailure.SOURCE_RECEIPT_REASSIGNMENT_FORBIDDEN,
                    "Acquisition charge source $effectiveSourceId cannot move from ${priorTarget.receiptId} to ${line.receiptId}",
                )
            }
            val netDelta = Money(
                currency,
                checkedSubtractSigned(targetDelta.minor, priorTarget?.targetDelta?.minor ?: 0L)
                    ?: return LandedCostCorrectionResult.Rejected(
                        LandedCostWorkflowFailure.VALUATION_REJECTION,
                        "Net delta overflows signed 64-bit bounds on ${line.lineId}",
                    ),
            )
            val adjId = adjustmentIdForLine(index, line.lineId)
            val plans: List<Pair<StockPoolKey, ValuationPlan>> = try {
                val related = workingPools.entries
                    .filter { it.key.scope == line.poolKey.scope && it.key.skuId == line.poolKey.skuId }
                    .map { OwnedValuationPool(it.key, it.value) }
                val hasTransfers = related.any { it.value.hasTransferLineage }
                if (hasTransfers) {
                    LinkedMovingAveragePlanner.correct(related, line.poolKey, adjId, effectiveSourceId, line.receiptId, targetDelta)
                } else {
                    listOf(line.poolKey to MovingAveragePlanner.adjustReceiptCost(state, state.revision, adjId, effectiveSourceId, line.receiptId, targetDelta))
                }
            } catch (rej: InventoryRejection) {
                val mapped = when (rej.failure) {
                    InventoryFailure.NEGATIVE_VALUE -> LandedCostWorkflowFailure.NEGATIVE_RESULTING_ACQUISITION
                    InventoryFailure.INVALID_ORIGINAL_ALLOCATION, InventoryFailure.UNSUPPORTED_LINEAGE ->
                        LandedCostWorkflowFailure.NON_PURCHASE_OR_MISSING_RECEIPT
                    else -> LandedCostWorkflowFailure.VALUATION_REJECTION
                }
                return LandedCostCorrectionResult.Rejected(mapped, rej.message ?: rej.failure.name)
            }

            var lineHeld = 0L
            var lineConsumed = 0L
            for ((poolKey, plan) in plans) {
                workingPools[poolKey] = plan.next
                val adj = plan.linkedAdjustment
                if (adj != null) {
                    lineHeld = checkNotNull(checkedAddSigned(lineHeld, adj.heldDelta.minor)) { "Line held delta overflow" }
                    lineConsumed = checkNotNull(checkedAddSigned(lineConsumed, adj.consumedDelta.minor)) { "Line consumed delta overflow" }
                }
            }
            // Exact conservation check per line: heldDelta + consumedDelta == netDelta (transfers cancel out!)
            val lineTotal = checkNotNull(checkedAddSigned(lineHeld, lineConsumed)) { "Line conservation sum overflow" }
            check(lineTotal == netDelta.minor) {
                "Landed-cost conservation violated on line ${line.lineId}: held($lineHeld) + consumed($lineConsumed) != net(${netDelta.minor})"
            }
            totalNet = checkNotNull(checkedAddSigned(totalNet, netDelta.minor)) { "Total net delta overflow" }
            totalHeld = checkNotNull(checkedAddSigned(totalHeld, lineHeld)) { "Total held delta overflow" }
            totalConsumed = checkNotNull(checkedAddSigned(totalConsumed, lineConsumed)) { "Total consumed delta overflow" }
            lineResults += LandedCostLineResult(
                lineId = line.lineId,
                sourcePool = line.poolKey,
                receiptId = line.receiptId,
                allocatedCumulativeTarget = targetDelta,
                netDeltaApplied = netDelta,
                heldInventoryDelta = Money(currency, lineHeld),
                consumedCogsVarianceDelta = Money(currency, lineConsumed),
                affectedPools = plans,
            )
        }
        check(checkNotNull(checkedAddSigned(totalHeld, totalConsumed)) { "Batch conservation sum overflow" } == totalNet) {
            "Total landed-cost batch value not conserved"
        }

        val checkpoint = LandedCostCorrectionCheckpoint(
            correctionBatchId = request.correctionBatchId,
            operationId = request.operationId,
            chargeSourceId = request.chargeSourceId,
            planDigest = digest,
            cumulativeChargeTotal = request.cumulativeChargeTotal,
            totalNetDeltaApplied = Money(currency, totalNet),
            totalHeldDelta = Money(currency, totalHeld),
            totalConsumedDelta = Money(currency, totalConsumed),
            committedAt = request.requestedAt,
        )
        return LandedCostCorrectionResult.Applied(checkpoint, lineResults, workingPools.toMap(), idempotentReplay = false)
    }

    private fun computeDigest(req: LandedCostCorrectionRequest): String {
        val canonical = buildString {
            append(req.correctionBatchId.value).append('|').append(req.chargeSourceId.value)
                .append('|').append(req.chargeKind.name).append('|').append(req.allocationBasis.name)
                .append('|').append(req.cumulativeChargeTotal.currency.name).append(':').append(req.cumulativeChargeTotal.minor)
                .append('|').append(req.reasonCode)
            for (l in req.lines) {
                append('\n').append(l.lineId.value).append(',').append(l.poolKey.skuId.value)
                    .append(',').append(l.poolKey.warehouseId.value).append(',').append(l.receiptId.value)
                    .append(',').append(l.originalReceiptQuantity.unitId.value)
                    .append(':').append(l.originalReceiptQuantity.scaled).append(':').append(l.originalReceiptQuantity.scale)
                    .append(',').append(l.originalReceiptValue.minor)
                    .append(',').append(l.weightMinor ?: "").append(',').append(l.explicitTargetDelta?.minor ?: "")
                    .append(',').append(l.lineChargeSourceId?.value ?: "")
            }
        }
        return CanonicalSha256.digestHex(canonical)
    }

    private fun checkedAddSigned(a: Long, b: Long): Long? {
        val r = a + b
        return if (((a xor r) and (b xor r)) < 0L) null else r
    }

    private fun checkedSubtractSigned(a: Long, b: Long): Long? {
        val r = a - b
        return if (((a xor b) and (a xor r)) < 0L) null else r
    }

    private fun scaleUpChecked(value: Long, deltaScale: Int): Long? {
        var r = value
        repeat(deltaScale) {
            if (r > Long.MAX_VALUE / 10L || r < Long.MIN_VALUE / 10L) return null
            r *= 10L
        }
        return r
    }
}
