package com.ukkera.pos.inventory

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.UtcInstant

/**
 * Purchase receiving and quarantine inspection transition engine (#150 / #21).
 *
 * Enforces:
 * - Receiving strictly against approved [PurchaseOrderV1] lines with exact [PurchaseUnitsV1.base]
 *   conversion, cumulative over-receipt refusal, and mandatory quarantine whenever
 *   `poLine.inspectionRequired == true`.
 * - Explicit quarantine inspection decisions (`ACCEPT_RELEASE`, `REJECT_RETURN_TO_SUPPLIER`,
 *   `SCRAP_LOSS`) with single-use evidence IDs, strict quantity conservation
 *   (`released + rejected + scrapped <= quarantined`), and exact accepted-goods payable tracking.
 * - Uninspected quarantined goods and refused/rejected goods are NEVER counted as payable accepted goods.
 */
public enum class ReceivingDisposition {
    RELEASED,
    QUARANTINE,
    REFUSED,
}

public enum class InspectionDecisionKind {
    ACCEPT_RELEASE,
    REJECT_RETURN_TO_SUPPLIER,
    SCRAP_LOSS,
}

public enum class PurchaseOrderReceivingStatus {
    OPEN,
    PARTIALLY_RECEIVED,
    RECEIVED_PENDING_INSPECTION,
    FULLY_INSPECTED,
}

public data class PurchaseReceiptLineInput(
    public val receiptLineId: DomainId,
    public val allocationId: DomainId,
    public val receivedPurchaseQuantity: Quantity,
    public val disposition: ReceivingDisposition,
    public val lotId: DomainId? = null,
    public val serialId: DomainId? = null,
)

public data class PurchaseReceiptTransitionRequest(
    public val receiptId: DomainId,
    public val operationId: OperationId,
    public val orderId: DomainId,
    public val receivedAt: UtcInstant,
    public val lines: List<PurchaseReceiptLineInput>,
)

public data class QuarantineInspectionRequest(
    public val inspectionId: DomainId,
    public val operationId: OperationId,
    public val receiptId: DomainId,
    public val receiptLineId: DomainId,
    public val evidenceId: DomainId,
    public val decision: InspectionDecisionKind,
    public val baseQuantity: Quantity,
    public val inspectedAt: UtcInstant,
    public val reasonCode: String,
)

public data class PurchaseReceiptLineLedger(
    public val receiptId: DomainId,
    public val receiptLineId: DomainId,
    public val allocationId: DomainId,
    public val skuId: DomainId,
    public val baseReceivedQuantity: Quantity,
    public val baseReleasedQuantity: Quantity,
    public val baseQuarantinedRemaining: Quantity,
    public val baseRejectedQuantity: Quantity,
    public val baseScrappedQuantity: Quantity,
    public val baseRefusedAtDockQuantity: Quantity,
)

public data class PurchaseReceivingLedgerState(
    public val order: PurchaseOrderV1,
    public val linesByReceiptLineId: Map<DomainId, PurchaseReceiptLineLedger>,
    public val committedReceiptOpDigests: Map<OperationId, String>,
    public val committedInspectionOpDigests: Map<OperationId, String>,
    public val usedInspectionEvidenceIds: Set<DomainId>,
) {
    public fun receivedBaseTotal(allocationId: DomainId): Long =
        linesByReceiptLineId.values.filter { it.allocationId == allocationId }
            .sumOf { it.baseReceivedQuantity.scaled }

    public fun acceptedBaseTotal(allocationId: DomainId): Long =
        linesByReceiptLineId.values.filter { it.allocationId == allocationId }
            .sumOf { it.baseReleasedQuantity.scaled }

    public fun quarantinedRemainingTotal(): Long =
        linesByReceiptLineId.values.sumOf { it.baseQuarantinedRemaining.scaled }

    public fun hasPendingQuarantine(): Boolean =
        linesByReceiptLineId.values.any { it.baseQuarantinedRemaining.scaled > 0L }

    public fun status(): PurchaseOrderReceivingStatus {
        if (linesByReceiptLineId.isEmpty()) return PurchaseOrderReceivingStatus.OPEN
        val allAllocationsComplete = order.lines.all { poLine ->
            val target = poLine.goods.baseQuantity().scaled
            var accounted = 0L
            var overflow = false
            for (line in linesByReceiptLineId.values) {
                if (line.allocationId == poLine.allocationId) {
                    val next = checkedAddNonNegative(accounted, line.baseReceivedQuantity.scaled)
                    if (next == null) {
                        overflow = true
                        break
                    }
                    accounted = next
                }
            }
            !overflow && accounted == target
        }
        return when {
            !allAllocationsComplete -> PurchaseOrderReceivingStatus.PARTIALLY_RECEIVED
            hasPendingQuarantine() -> PurchaseOrderReceivingStatus.RECEIVED_PENDING_INSPECTION
            else -> PurchaseOrderReceivingStatus.FULLY_INSPECTED
        }
    }

    public companion object {
        public fun initial(order: PurchaseOrderV1): PurchaseReceivingLedgerState =
            PurchaseReceivingLedgerState(order, emptyMap(), emptyMap(), emptyMap(), emptySet())
    }
}

public enum class PurchaseTransitionFailure {
    ORDER_MISMATCH,
    EMPTY_LINES,
    OUTSIDE_ORDER_VALIDITY_WINDOW,
    UNKNOWN_ALLOCATION_LINE,
    DUPLICATE_RECEIPT_LINE_ID,
    INSPECTION_REQUIRED_MUST_QUARANTINE,
    UNIT_OR_QUANTITY_INVALID,
    OVER_RECEIPT_EXCEEDS_ORDER_QUANTITY,
    RECEIPT_LINE_NOT_FOUND,
    INSUFFICIENT_QUARANTINED_QUANTITY,
    DUPLICATE_INSPECTION_EVIDENCE,
    CONFLICTING_RETRY_DIGEST,
    UNINSPECTED_OR_UNACCEPTED_GOODS_NOT_PAYABLE,
}

public sealed interface PurchaseTransitionResult {
    public data class Applied(
        public val state: PurchaseReceivingLedgerState,
        public val idempotentReplay: Boolean,
    ) : PurchaseTransitionResult

    public data class Rejected(
        public val reason: PurchaseTransitionFailure,
        public val detail: String,
    ) : PurchaseTransitionResult
}

public object PurchaseReceivingInspectionEngine {
    /** Records a purchase delivery receipt against [state.order] with mandatory inspection quarantine. */
    public fun receive(
        state: PurchaseReceivingLedgerState,
        request: PurchaseReceiptTransitionRequest,
    ): PurchaseTransitionResult {
        if (request.orderId != state.order.id) {
            return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.ORDER_MISMATCH, "Receipt orderId does not match ledger order")
        }
        if (request.lines.isEmpty()) {
            return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.EMPTY_LINES, "Receipt requires at least one line")
        }
        val digest = receiptDigest(request)
        val existingDigest = state.committedReceiptOpDigests[request.operationId]
        if (existingDigest != null) {
            return if (existingDigest == digest) PurchaseTransitionResult.Applied(state, idempotentReplay = true)
            else PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.CONFLICTING_RETRY_DIGEST, "Operation ${request.operationId} already committed with different receipt payload")
        }
        if (request.receivedAt < state.order.validFrom || (state.order.validUntil != null && request.receivedAt >= state.order.validUntil)) {
            return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.OUTSIDE_ORDER_VALIDITY_WINDOW, "Receipt timestamp ${request.receivedAt} outside PO validity window")
        }
        val lineMap = state.linesByReceiptLineId.toMutableMap()
        val pendingByAlloc = mutableMapOf<DomainId, Long>()
        for (line in request.lines) {
            if (line.receiptLineId in lineMap) {
                return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.DUPLICATE_RECEIPT_LINE_ID, "Duplicate receiptLineId ${line.receiptLineId}")
            }
            val poLine = state.order.lines.singleOrNull { it.allocationId == line.allocationId }
                ?: return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.UNKNOWN_ALLOCATION_LINE, "Unknown PO allocation ${line.allocationId}")
            if (poLine.inspectionRequired && line.disposition == ReceivingDisposition.RELEASED) {
                return PurchaseTransitionResult.Rejected(
                    PurchaseTransitionFailure.INSPECTION_REQUIRED_MUST_QUARANTINE,
                    "Allocation ${line.allocationId} requires inspection; direct RELEASED receipt is forbidden",
                )
            }
            val baseQty = try {
                poLine.goods.units.base(line.receivedPurchaseQuantity)
            } catch (_: Exception) {
                return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.UNIT_OR_QUANTITY_INVALID, "Invalid purchase unit/quantity on ${line.receiptLineId}")
            }
            if (baseQty.scaled <= 0L) {
                return PurchaseTransitionResult.Rejected(
                    PurchaseTransitionFailure.UNIT_OR_QUANTITY_INVALID,
                    "Invalid purchase unit/quantity on ${line.receiptLineId}",
                )
            }
            val zero = Quantity(baseQty.unitId, 0L, baseQty.scale)
            var priorReceived = 0L
            for (existingLine in state.linesByReceiptLineId.values) {
                if (existingLine.allocationId == line.allocationId) {
                    priorReceived = checkedAddNonNegative(priorReceived, existingLine.baseReceivedQuantity.scaled)
                        ?: return PurchaseTransitionResult.Rejected(
                            PurchaseTransitionFailure.OVER_RECEIPT_EXCEEDS_ORDER_QUANTITY,
                            "Received quantity exceeds representable total for allocation ${line.allocationId}",
                        )
                }
            }
            val pending = pendingByAlloc[line.allocationId] ?: 0L
            val already = checkedAddNonNegative(priorReceived, pending)
                ?: return PurchaseTransitionResult.Rejected(
                    PurchaseTransitionFailure.OVER_RECEIPT_EXCEEDS_ORDER_QUANTITY,
                    "Received quantity exceeds representable total for allocation ${line.allocationId}",
                )
            val orderedMax = poLine.goods.baseQuantity().scaled
            // Dock-refused goods do NOT consume accepted/received delivery ceiling; released & quarantined do.
            val countsTowardReceipt = line.disposition != ReceivingDisposition.REFUSED
            if (countsTowardReceipt) {
                if (already > orderedMax || baseQty.scaled > orderedMax - already) {
                    return PurchaseTransitionResult.Rejected(
                        PurchaseTransitionFailure.OVER_RECEIPT_EXCEEDS_ORDER_QUANTITY,
                        "Received quantity exceeds ordered maximum for allocation ${line.allocationId}",
                    )
                }
                pendingByAlloc[line.allocationId] = pending + baseQty.scaled
            }
            lineMap[line.receiptLineId] = PurchaseReceiptLineLedger(
                receiptId = request.receiptId,
                receiptLineId = line.receiptLineId,
                allocationId = line.allocationId,
                skuId = poLine.goods.skuId,
                baseReceivedQuantity = if (countsTowardReceipt) baseQty else zero,
                baseReleasedQuantity = if (line.disposition == ReceivingDisposition.RELEASED) baseQty else zero,
                baseQuarantinedRemaining = if (line.disposition == ReceivingDisposition.QUARANTINE) baseQty else zero,
                baseRejectedQuantity = zero,
                baseScrappedQuantity = zero,
                baseRefusedAtDockQuantity = if (line.disposition == ReceivingDisposition.REFUSED) baseQty else zero,
            )
        }
        return PurchaseTransitionResult.Applied(
            state.copy(
                linesByReceiptLineId = lineMap.toMap(),
                committedReceiptOpDigests = state.committedReceiptOpDigests + (request.operationId to digest),
            ),
            idempotentReplay = false,
        )
    }

    /** Executes one partial or full quarantine inspection transition with single-use evidence enforcement. */
    public fun inspect(
        state: PurchaseReceivingLedgerState,
        request: QuarantineInspectionRequest,
    ): PurchaseTransitionResult {
        val digest = inspectionDigest(request)
        val existingDigest = state.committedInspectionOpDigests[request.operationId]
        if (existingDigest != null) {
            return if (existingDigest == digest) PurchaseTransitionResult.Applied(state, idempotentReplay = true)
            else PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.CONFLICTING_RETRY_DIGEST, "Inspection operation ${request.operationId} already committed with different payload")
        }
        if (request.evidenceId in state.usedInspectionEvidenceIds) {
            return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.DUPLICATE_INSPECTION_EVIDENCE, "Inspection evidence ${request.evidenceId} is strictly single-use")
        }
        val current = state.linesByReceiptLineId[request.receiptLineId]
            ?: return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.RECEIPT_LINE_NOT_FOUND, "Receipt line ${request.receiptLineId} not found")
        if (current.receiptId != request.receiptId) {
            return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.RECEIPT_LINE_NOT_FOUND, "Receipt line ${request.receiptLineId} does not belong to receipt ${request.receiptId}")
        }
        if (request.baseQuantity.unitId != current.baseQuarantinedRemaining.unitId ||
            request.baseQuantity.scale != current.baseQuarantinedRemaining.scale ||
            request.baseQuantity.scaled <= 0L) {
            return PurchaseTransitionResult.Rejected(PurchaseTransitionFailure.UNIT_OR_QUANTITY_INVALID, "Inspection quantity must be positive in line base unit/scale")
        }
        if (request.baseQuantity.scaled > current.baseQuarantinedRemaining.scaled) {
            return PurchaseTransitionResult.Rejected(
                PurchaseTransitionFailure.INSUFFICIENT_QUARANTINED_QUANTITY,
                "Requested inspection quantity (${request.baseQuantity.scaled}) exceeds remaining quarantine (${current.baseQuarantinedRemaining.scaled})",
            )
        }
        val nextQuarantined = current.baseQuarantinedRemaining - request.baseQuantity
        val updated = when (request.decision) {
            InspectionDecisionKind.ACCEPT_RELEASE ->
                current.copy(baseQuarantinedRemaining = nextQuarantined, baseReleasedQuantity = current.baseReleasedQuantity + request.baseQuantity)
            InspectionDecisionKind.REJECT_RETURN_TO_SUPPLIER ->
                current.copy(baseQuarantinedRemaining = nextQuarantined, baseRejectedQuantity = current.baseRejectedQuantity + request.baseQuantity)
            InspectionDecisionKind.SCRAP_LOSS ->
                current.copy(baseQuarantinedRemaining = nextQuarantined, baseScrappedQuantity = current.baseScrappedQuantity + request.baseQuantity)
        }
        // Strict conservation invariant on every line
        check(
            updated.baseReleasedQuantity.scaled + updated.baseQuarantinedRemaining.scaled +
                updated.baseRejectedQuantity.scaled + updated.baseScrappedQuantity.scaled == updated.baseReceivedQuantity.scaled,
        ) { "Inspection quantity conservation violated" }

        return PurchaseTransitionResult.Applied(
            state.copy(
                linesByReceiptLineId = state.linesByReceiptLineId + (request.receiptLineId to updated),
                committedInspectionOpDigests = state.committedInspectionOpDigests + (request.operationId to digest),
                usedInspectionEvidenceIds = state.usedInspectionEvidenceIds + request.evidenceId,
            ),
            idempotentReplay = false,
        )
    }

    /**
     * Computes strictly eligible payable quantity/value from accepted (released) goods only.
     * Quarantined, rejected, scrapped, or dock-refused quantities NEVER become payable.
     */
    public fun eligiblePayableForInvoice(
        state: PurchaseReceivingLedgerState,
        invoice: PurchaseInvoiceV1,
    ): Result<Money> {
        val discrepancies = purchaseDiscrepancies(state.order, invoice)
        if (PurchaseDiscrepancyV1.CHARGE_MATCH_REQUIRED in discrepancies) {
            return Result.failure(IllegalStateException("Unresolved purchase charges block payable eligibility"))
        }
        if (discrepancies.isNotEmpty()) {
            return Result.failure(IllegalStateException("Invoice discrepancies block payable eligibility: $discrepancies"))
        }
        var eligibleMinor = 0L
        for (invLine in invoice.lines) {
            val invBase = invLine.goods.baseQuantity().scaled
            val accepted = state.acceptedBaseTotal(invLine.allocationId)
            if (invBase > accepted) {
                return Result.failure(IllegalStateException("Invoiced quantity ($invBase) exceeds accepted released quantity ($accepted) for allocation ${invLine.allocationId}"))
            }
            eligibleMinor = checkedAddNonNegative(eligibleMinor, invLine.goods.total().minor)
                ?: return Result.failure(IllegalStateException("Eligible payable total overflows representable money limit"))
        }
        return Result.success(Money(Currency.EGP, eligibleMinor))
    }

    private fun receiptDigest(r: PurchaseReceiptTransitionRequest): String {
        val sb = StringBuilder()
        sb.append(r.receiptId.value).append('|').append(r.orderId.value).append('|').append(r.receivedAt.canonicalString())
        for (l in r.lines) {
            sb.append('\n').append(l.receiptLineId.value).append(',').append(l.allocationId.value)
                .append(',').append(l.receivedPurchaseQuantity.unitId.value)
                .append(':').append(l.receivedPurchaseQuantity.scaled).append(':').append(l.receivedPurchaseQuantity.scale)
                .append(',').append(l.disposition.name)
                .append(',').append(l.lotId?.value ?: "")
                .append(',').append(l.serialId?.value ?: "")
        }
        return purchasingInventorySha256Hex(sb.toString())
    }

    private fun inspectionDigest(r: QuarantineInspectionRequest): String {
        val text = "${r.inspectionId.value}|${r.receiptId.value}|${r.receiptLineId.value}|${r.evidenceId.value}|" +
            "${r.decision.name}|${r.baseQuantity.unitId.value}:${r.baseQuantity.scaled}:${r.baseQuantity.scale}|" +
            "${r.inspectedAt.canonicalString()}|${r.reasonCode}"
        return purchasingInventorySha256Hex(text)
    }
}

private fun checkedAddNonNegative(a: Long, b: Long): Long? {
    if (a < 0L || b < 0L || a > Long.MAX_VALUE - b) return null
    return a + b
}

internal fun purchasingInventorySha256Hex(text: String): String {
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
