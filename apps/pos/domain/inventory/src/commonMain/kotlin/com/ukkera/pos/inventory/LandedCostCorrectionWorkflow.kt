package com.ukkera.pos.inventory

import com.ukkera.pos.types.AllocationWeight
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
                val sum = request.lines.sumOf { checkNotNull(it.explicitTargetDelta).minor }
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
                val weights = mutableListOf<AllocationWeight>()
                for (line in request.lines) {
                    val w = when (request.allocationBasis) {
                        LandedCostAllocationBasis.BY_ORIGINAL_VALUE -> line.originalReceiptValue.minor
                        LandedCostAllocationBasis.BY_QUANTITY -> line.originalReceiptQuantity.scaled
                        LandedCostAllocationBasis.BY_WEIGHT -> line.weightMinor
                            ?: return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.MISSING_WEIGHT_FOR_WEIGHT_BASIS, "Line ${line.lineId} missing weightMinor")
                        LandedCostAllocationBasis.EXPLICIT_LINE_AMOUNTS -> error("unreachable")
                    }
                    if (w < 0L) {
                        return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.ZERO_ALLOCATION_WEIGHT_TOTAL, "Negative allocation weight on ${line.lineId}")
                    }
                    weights += AllocationWeight(line.lineId.value, w)
                }
                if (weights.sumOf { it.weight } <= 0L) {
                    return LandedCostCorrectionResult.Rejected(LandedCostWorkflowFailure.ZERO_ALLOCATION_WEIGHT_TOTAL, "Total allocation weight must be strictly positive")
                }
                val shares = allocateByLargestRemainder(request.cumulativeChargeTotal, weights)
                request.lines.associate { line ->
                    line.lineId to shares.single { it.key == line.lineId.value }.amount
                }
            }
        }
        // Conservation guarantee at allocation step
        check(allocatedTargets.values.sumOf { it.minor } == request.cumulativeChargeTotal.minor) {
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
            val priorTarget = state.costTargets.singleOrNull { it.sourceId == request.chargeSourceId }
            if (priorTarget != null && priorTarget.receiptId != line.receiptId) {
                return LandedCostCorrectionResult.Rejected(
                    LandedCostWorkflowFailure.SOURCE_RECEIPT_REASSIGNMENT_FORBIDDEN,
                    "Acquisition charge source ${request.chargeSourceId} cannot move from ${priorTarget.receiptId} to ${line.receiptId}",
                )
            }
            val netDelta = Money(currency, targetDelta.minor - (priorTarget?.targetDelta?.minor ?: 0L))
            val adjId = adjustmentIdForLine(index, line.lineId)
            val plans: List<Pair<StockPoolKey, ValuationPlan>> = try {
                val related = workingPools.entries
                    .filter { it.key.scope == line.poolKey.scope && it.key.skuId == line.poolKey.skuId }
                    .map { OwnedValuationPool(it.key, it.value) }
                val hasTransfers = related.any { it.value.hasTransferLineage }
                if (hasTransfers) {
                    LinkedMovingAveragePlanner.correct(related, line.poolKey, adjId, request.chargeSourceId, line.receiptId, targetDelta)
                } else {
                    listOf(line.poolKey to MovingAveragePlanner.adjustReceiptCost(state, state.revision, adjId, request.chargeSourceId, line.receiptId, targetDelta))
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
                    lineHeld += adj.heldDelta.minor
                    lineConsumed += adj.consumedDelta.minor
                }
            }
            // Exact conservation check per line: heldDelta + consumedDelta == netDelta (transfers cancel out!)
            check(lineHeld + lineConsumed == netDelta.minor) {
                "Landed-cost conservation violated on line ${line.lineId}: held($lineHeld) + consumed($lineConsumed) != net(${netDelta.minor})"
            }
            totalNet += netDelta.minor
            totalHeld += lineHeld
            totalConsumed += lineConsumed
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
        check(totalHeld + totalConsumed == totalNet) { "Total landed-cost batch value not conserved" }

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
                    .append(',').append(l.originalReceiptQuantity.scaled).append(',').append(l.originalReceiptValue.minor)
                    .append(',').append(l.weightMinor ?: "").append(',').append(l.explicitTargetDelta?.minor ?: "")
            }
        }
        return inventorySha256Hex(canonical)
    }
}

private fun inventorySha256Hex(text: String): String {
    val input = text.encodeToByteArray()
    val k = intArrayOf(
        0x428a2f98, 0x71374491, -0x4a3f0431, -0x164a245b, 0x3956c25b, 0x59f111f1, -0x6dc07d5c, -0x54e3a12b,
        -0x27f85568, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, -0x7f214e02, -0x6423f959, -0x3e640e8c,
        -0x1b64963f, -0x1041b87a, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        -0x67c1aeae, -0x57ce3993, -0x4ffcd838, -0x40a68039, -0x391ff40d, -0x2a586eb9, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, -0x7e3d36d2, -0x6d8dd37b,
        -0x5d40175f, -0x57e599b5, -0x3db47490, -0x3893ae5d, -0x2e6d17e7, -0x2966f9dc, -0x0bf1ca7b, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, -0x7b3787ec, -0x7338fdf8, -0x6f410006, -0x5baf9315, -0x41065c09, -0x398e870e,
    )
    var h0 = 0x6a09e667; var h1 = -0x4498517b; var h2 = 0x3c6ef372; var h3 = -0x5ab00ac6
    var h4 = 0x510e527f; var h5 = -0x64fa9774; var h6 = 0x1f83d9ab; var h7 = 0x5be0cd19
    val bitLen = input.size.toLong() * 8L
    val padLen = ((56 - (input.size + 1) % 64) + 64) % 64
    val msg = ByteArray(input.size + 1 + padLen + 8)
    input.copyInto(msg)
    msg[input.size] = 0x80.toByte()
    for (i in 0 until 8) msg[msg.size - 8 + i] = ((bitLen ushr ((7 - i) * 8)) and 0xffL).toByte()
    val w = IntArray(64)
    var off = 0
    while (off < msg.size) {
        for (i in 0 until 16) {
            val j = off + i * 4
            w[i] = ((msg[j].toInt() and 0xff) shl 24) or ((msg[j + 1].toInt() and 0xff) shl 16) or
                ((msg[j + 2].toInt() and 0xff) shl 8) or (msg[j + 3].toInt() and 0xff)
        }
        for (i in 16 until 64) {
            val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
            val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = h0; var b = h1; var c = h2; var d = h3; var e = h4; var f = h5; var g = h6; var h = h7
        for (i in 0 until 64) {
            val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
            val ch = (e and f) xor (e.inv() and g)
            val t1 = h + s1 + ch + k[i] + w[i]
            val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
            val maj = (a and b) xor (a and c) xor (b and c)
            val t2 = s0 + maj
            h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
        }
        h0 += a; h1 += b; h2 += c; h3 += d; h4 += e; h5 += f; h6 += g; h7 += h
        off += 64
    }
    val hex = "0123456789abcdef"
    val out = CharArray(64)
    val hs = intArrayOf(h0, h1, h2, h3, h4, h5, h6, h7)
    for (i in 0 until 8) {
        val v = hs[i]
        for (n in 0 until 8) out[i * 8 + n] = hex[(v ushr ((7 - n) * 4)) and 0xf]
    }
    return out.concatToString()
}
