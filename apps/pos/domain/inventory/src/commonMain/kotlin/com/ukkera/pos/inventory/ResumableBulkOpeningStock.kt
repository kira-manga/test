package com.ukkera.pos.inventory

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant

/**
 * Resumable bulk opening stock and value batching (#141 / #18).
 *
 * Bridges the 16-positive-physical-slice-per-receipt limit of the protected receiving service by
 * partitioning arbitrarily large counted opening sets into deterministic, ceiling-checked chunks
 * with persistent resumable checkpoints and exact quantity/value conservation:
 * - Every approved allocation must have either >= 1 positive counted slice OR an explicit ZERO
 *   confirmation (omitted allocations are rejected; blank rows never imply zero).
 * - Sum of positive slice quantities and owned values per allocation never exceeds approved ceilings.
 * - Positive slices are partitioned deterministically into chunks of at most [MAX_POSITIVE_SLICES_PER_CHUNK] (16),
 *   each carrying a deterministic digest and stable per-row `sourceId` so retries/resumptions after
 *   crash or disconnect never duplicate already-committed chunks or lose remaining slices.
 * - Value & quantity conservation holds strictly across all chunks and across cold restart/resume.
 */
public data class OpeningAllocationCeiling(
    public val allocationId: DomainId,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val maximumBaseQuantity: Quantity,
    public val maximumOwnedValue: Money,
    public val inspectionRequired: Boolean = false,
)

public data class CountedOpeningSlice(
    public val sourceId: DomainId,
    public val allocationId: DomainId,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val quantity: Quantity,
    public val ownedValue: Money,
    public val lotId: DomainId? = null,
    public val serialId: DomainId? = null,
)

public enum class BulkOpeningFailure {
    WRONG_SCOPE,
    DUPLICATE_ALLOCATION_ID,
    DUPLICATE_SOURCE_ID,
    UNKNOWN_ALLOCATION_REFERENCE,
    UNREVIEWED_ALLOCATION_MISSING_COUNT_OR_ZERO,
    CONFLICTING_POSITIVE_AND_ZERO_CONFIRMATION,
    NON_POSITIVE_SLICE_QUANTITY,
    NEGATIVE_SLICE_VALUE,
    UNIT_OR_SCALE_MISMATCH,
    CURRENCY_MISMATCH,
    ALLOCATION_QUANTITY_CEILING_EXCEEDED,
    ALLOCATION_VALUE_CEILING_EXCEEDED,
    EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY,
    BATCH_DIGEST_MISMATCH_ON_RESUME,
    CHUNK_INDEX_OUT_OF_ORDER,
}

public data class BulkOpeningChunkPlan(
    public val chunkIndex: Int,
    public val batchId: DomainId,
    public val slices: List<CountedOpeningSlice>,
    public val chunkTotalValue: Money,
    public val chunkDigest: String,
)

public data class BulkOpeningPlan(
    public val batchId: DomainId,
    public val scope: InventoryScope,
    public val basisId: DomainId,
    public val basisRevision: Revision,
    public val chunks: List<BulkOpeningChunkPlan>,
    public val explicitZeroAllocations: Set<DomainId>,
    public val totalPositiveSlices: Int,
    public val totalOwnedValue: Money,
    public val planDigest: String,
)

public sealed interface BulkOpeningPlanResult {
    public data class Planned(public val plan: BulkOpeningPlan) : BulkOpeningPlanResult
    public data class Rejected(public val reason: BulkOpeningFailure, public val detail: String) : BulkOpeningPlanResult
}

public data class CommittedOpeningChunkRecord(
    public val chunkIndex: Int,
    public val receiptId: DomainId,
    public val operationId: OperationId,
    public val chunkDigest: String,
    public val committedSourceIds: List<DomainId>,
    public val committedValue: Money,
    public val committedAt: UtcInstant,
)

/** Durable checkpoint persisted after every committed chunk so resume survives crashes/restarts. */
public data class ResumableOpeningCheckpoint(
    public val batchId: DomainId,
    public val scope: InventoryScope,
    public val basisId: DomainId,
    public val basisRevision: Revision,
    public val planDigest: String,
    public val totalChunks: Int,
    public val committedChunks: List<CommittedOpeningChunkRecord>,
    public val explicitZeroAllocations: Set<DomainId>,
) {
    public val isComplete: Boolean get() = committedChunks.size == totalChunks
    public val nextChunkIndex: Int get() = committedChunks.size
    public val totalCommittedSlices: Int get() = committedChunks.sumOf { it.committedSourceIds.size }
    public val totalCommittedValue: Money
        get() = Money(Currency.EGP, committedChunks.sumOf { it.committedValue.minor })
}

public sealed interface BulkOpeningResumeResult {
    public data class NextChunkReady(
        public val chunk: BulkOpeningChunkPlan,
        public val alreadyCommittedCount: Int,
        public val remainingCount: Int,
    ) : BulkOpeningResumeResult

    public data class AlreadyComplete(public val checkpoint: ResumableOpeningCheckpoint) : BulkOpeningResumeResult
    public data class Rejected(public val reason: BulkOpeningFailure, public val detail: String) : BulkOpeningResumeResult
}

public object ResumableBulkOpeningPlanner {
    public const val MAX_POSITIVE_SLICES_PER_CHUNK: Int = 16

    /**
     * Validates all counted slices & explicit ZERO confirmations against [ceilings], enforces
     * quantity/value ceilings and conservation, and partitions positive slices into deterministic
     * chunks of at most 16 slices.
     */
    public fun plan(
        batchId: DomainId,
        scope: InventoryScope,
        basisId: DomainId,
        basisRevision: Revision,
        ceilings: List<OpeningAllocationCeiling>,
        positiveSlices: List<CountedOpeningSlice>,
        explicitZeroAllocations: Set<DomainId>,
        existingStockSkuIds: Set<DomainId> = emptySet(),
        resumeExistingBatch: Boolean = false,
    ): BulkOpeningPlanResult {
        if (ceilings.isEmpty()) {
            return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.UNKNOWN_ALLOCATION_REFERENCE, "At least one approved allocation ceiling is required")
        }
        val ceilingById = linkedMapOf<DomainId, OpeningAllocationCeiling>()
        for (c in ceilings) {
            if (ceilingById.put(c.allocationId, c) != null) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.DUPLICATE_ALLOCATION_ID, "Duplicate approved allocation ${c.allocationId}")
            }
            if (c.maximumOwnedValue.currency != Currency.EGP) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.CURRENCY_MISMATCH, "Opening value ceilings must be EGP")
            }
            if (c.maximumBaseQuantity.scaled < 0L) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.ALLOCATION_QUANTITY_CEILING_EXCEEDED, "Opening quantity ceiling cannot be negative")
            }
            if (c.maximumOwnedValue.minor < 0L) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED, "Opening value ceiling cannot be negative")
            }
        }
        if (!resumeExistingBatch) {
            val blockedSku = positiveSlices.firstOrNull { it.skuId in existingStockSkuIds }
            if (blockedSku != null) {
                return BulkOpeningPlanResult.Rejected(
                    BulkOpeningFailure.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY,
                    "SKU ${blockedSku.skuId} already has stock storage; first-entry opening cannot overwrite existing stock",
                )
            }
        }
        val seenSources = mutableSetOf<DomainId>()
        val qtySumByAlloc = mutableMapOf<DomainId, Long>()
        val valSumByAlloc = mutableMapOf<DomainId, Long>()
        val positiveAllocIds = mutableSetOf<DomainId>()

        for (slice in positiveSlices) {
            if (!seenSources.add(slice.sourceId)) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.DUPLICATE_SOURCE_ID, "Duplicate slice sourceId ${slice.sourceId}")
            }
            val ceiling = ceilingById[slice.allocationId]
                ?: return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.UNKNOWN_ALLOCATION_REFERENCE, "Slice references unknown allocation ${slice.allocationId}")
            if (slice.skuId != ceiling.skuId || slice.warehouseId != ceiling.warehouseId) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.UNKNOWN_ALLOCATION_REFERENCE, "Slice SKU/warehouse does not match allocation ${slice.allocationId}")
            }
            if (slice.quantity.scaled <= 0L) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.NON_POSITIVE_SLICE_QUANTITY, "Positive opening slice must have quantity > 0")
            }
            if (slice.quantity.unitId != ceiling.maximumBaseQuantity.unitId || slice.quantity.scale != ceiling.maximumBaseQuantity.scale) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.UNIT_OR_SCALE_MISMATCH, "Slice quantity unit/scale does not match allocation ceiling")
            }
            if (slice.ownedValue.currency != Currency.EGP) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.CURRENCY_MISMATCH, "Slice owned value must be EGP")
            }
            if (slice.ownedValue.minor < 0L) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.NEGATIVE_SLICE_VALUE, "Slice owned value cannot be negative")
            }
            if (slice.allocationId in explicitZeroAllocations) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.CONFLICTING_POSITIVE_AND_ZERO_CONFIRMATION, "Allocation ${slice.allocationId} has both positive slices and ZERO confirmation")
            }
            positiveAllocIds += slice.allocationId
            val nextQty = checkedAddOpeningNonNegative(qtySumByAlloc[slice.allocationId] ?: 0L, slice.quantity.scaled)
            if (nextQty == null || nextQty > ceiling.maximumBaseQuantity.scaled) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.ALLOCATION_QUANTITY_CEILING_EXCEEDED, "Allocation ${slice.allocationId} exceeds approved quantity ceiling")
            }
            qtySumByAlloc[slice.allocationId] = nextQty
            val nextVal = checkedAddOpeningNonNegative(valSumByAlloc[slice.allocationId] ?: 0L, slice.ownedValue.minor)
            if (nextVal == null || nextVal > ceiling.maximumOwnedValue.minor) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED, "Allocation ${slice.allocationId} exceeds approved owned-value ceiling")
            }
            valSumByAlloc[slice.allocationId] = nextVal
        }
        for (zeroId in explicitZeroAllocations) {
            if (zeroId !in ceilingById) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.UNKNOWN_ALLOCATION_REFERENCE, "Explicit ZERO confirmation references unknown allocation $zeroId")
            }
        }
        for (allocId in ceilingById.keys) {
            if (allocId !in positiveAllocIds && allocId !in explicitZeroAllocations) {
                return BulkOpeningPlanResult.Rejected(
                    BulkOpeningFailure.UNREVIEWED_ALLOCATION_MISSING_COUNT_OR_ZERO,
                    "Allocation $allocId has neither positive counted slices nor explicit ZERO confirmation",
                )
            }
        }

        val orderedSlices = positiveSlices.sortedWith(compareBy({ it.allocationId.value }, { it.sourceId.value }))
        val chunks = mutableListOf<BulkOpeningChunkPlan>()
        var batchTotalMinor = 0L
        for ((index, group) in orderedSlices.chunked(MAX_POSITIVE_SLICES_PER_CHUNK).withIndex()) {
            var chunkMinor = 0L
            for (slice in group) {
                chunkMinor = checkedAddOpeningNonNegative(chunkMinor, slice.ownedValue.minor)
                    ?: return BulkOpeningPlanResult.Rejected(
                        BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED,
                        "Opening chunk $index owned value exceeds representable total",
                    )
            }
            batchTotalMinor = checkedAddOpeningNonNegative(batchTotalMinor, chunkMinor)
                ?: return BulkOpeningPlanResult.Rejected(
                    BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED,
                    "Opening batch owned value exceeds representable total across chunks",
                )
            val chunkValue = Money(Currency.EGP, chunkMinor)
            val chunkDigest = digestChunk(batchId, index, group)
            chunks += BulkOpeningChunkPlan(index, batchId, group, chunkValue, chunkDigest)
        }
        val totalValue = Money(Currency.EGP, batchTotalMinor)
        // Verify strict conservation across chunks using checked arithmetic.
        check(chunks.sumOf { it.slices.size } == orderedSlices.size)
        var verifiedMinor = 0L
        for (chunk in chunks) {
            verifiedMinor = checkNotNull(checkedAddOpeningNonNegative(verifiedMinor, chunk.chunkTotalValue.minor))
        }
        check(verifiedMinor == totalValue.minor)
        val planDigest = digestPlan(batchId, scope, basisId, basisRevision, chunks, explicitZeroAllocations)
        return BulkOpeningPlanResult.Planned(
            BulkOpeningPlan(batchId, scope, basisId, basisRevision, chunks, explicitZeroAllocations, orderedSlices.size, totalValue, planDigest),
        )
    }

    /** Creates an initial empty checkpoint before chunk 0 is committed. */
    public fun initialCheckpoint(plan: BulkOpeningPlan): ResumableOpeningCheckpoint =
        ResumableOpeningCheckpoint(
            batchId = plan.batchId,
            scope = plan.scope,
            basisId = plan.basisId,
            basisRevision = plan.basisRevision,
            planDigest = plan.planDigest,
            totalChunks = plan.chunks.size,
            committedChunks = emptyList(),
            explicitZeroAllocations = plan.explicitZeroAllocations,
        )

    /**
     * Determines the next uncommitted chunk to execute on initial run or crash/restart resumption.
     * Verifies that the persisted [checkpoint] matches [plan.planDigest] and that every previously
     * committed chunk's digest matches the deterministic plan.
     */
    public fun nextChunkToCommit(plan: BulkOpeningPlan, checkpoint: ResumableOpeningCheckpoint): BulkOpeningResumeResult {
        if (checkpoint.batchId != plan.batchId || checkpoint.scope != plan.scope ||
            checkpoint.basisId != plan.basisId || checkpoint.basisRevision != plan.basisRevision ||
            checkpoint.planDigest != plan.planDigest || checkpoint.totalChunks != plan.chunks.size ||
            checkpoint.explicitZeroAllocations != plan.explicitZeroAllocations) {
            return BulkOpeningResumeResult.Rejected(
                BulkOpeningFailure.BATCH_DIGEST_MISMATCH_ON_RESUME,
                "Resumed checkpoint does not match canonical opening batch plan digest",
            )
        }
        if (checkpoint.committedChunks.size > plan.chunks.size) {
            return BulkOpeningResumeResult.Rejected(
                BulkOpeningFailure.CHUNK_INDEX_OUT_OF_ORDER,
                "Resumed checkpoint has ${checkpoint.committedChunks.size} committed chunks, exceeding plan size ${plan.chunks.size}",
            )
        }
        for ((idx, committed) in checkpoint.committedChunks.withIndex()) {
            if (committed.chunkIndex != idx) {
                return BulkOpeningResumeResult.Rejected(
                    BulkOpeningFailure.CHUNK_INDEX_OUT_OF_ORDER,
                    "Committed chunk at position $idx has mismatched index ${committed.chunkIndex}",
                )
            }
            val expectedChunk = plan.chunks[idx]
            if (committed.chunkDigest != expectedChunk.chunkDigest ||
                committed.committedValue != expectedChunk.chunkTotalValue ||
                committed.committedSourceIds != expectedChunk.slices.map { it.sourceId }) {
                return BulkOpeningResumeResult.Rejected(
                    BulkOpeningFailure.BATCH_DIGEST_MISMATCH_ON_RESUME,
                    "Committed chunk $idx does not match planned digest, value, or source IDs during resume verification",
                )
            }
        }
        if (checkpoint.isComplete) return BulkOpeningResumeResult.AlreadyComplete(checkpoint)
        val next = plan.chunks[checkpoint.nextChunkIndex]
        return BulkOpeningResumeResult.NextChunkReady(
            chunk = next,
            alreadyCommittedCount = checkpoint.committedChunks.size,
            remainingCount = plan.chunks.size - checkpoint.committedChunks.size,
        )
    }

    /**
     * Records one committed chunk onto [checkpoint] idempotently.
     * Re-recording the exact same already-committed chunk (same index, digest, receiptId, operationId,
     * value, and source IDs) is an idempotent no-op; out-of-order or conflicting commits fail closed.
     */
    public fun recordChunkCommitted(
        plan: BulkOpeningPlan,
        checkpoint: ResumableOpeningCheckpoint,
        record: CommittedOpeningChunkRecord,
    ): ResumableOpeningCheckpoint {
        require(checkpoint.committedChunks.size <= plan.chunks.size) {
            "Checkpoint committed chunk count (${checkpoint.committedChunks.size}) exceeds plan size (${plan.chunks.size})"
        }
        val existing = checkpoint.committedChunks.getOrNull(record.chunkIndex)
        if (existing != null) {
            require(
                existing.chunkDigest == record.chunkDigest &&
                    existing.receiptId == record.receiptId &&
                    existing.operationId == record.operationId &&
                    existing.committedValue == record.committedValue &&
                    existing.committedSourceIds == record.committedSourceIds,
            ) {
                "Conflicting duplicate commit for chunk ${record.chunkIndex}"
            }
            return checkpoint
        }
        require(record.chunkIndex == checkpoint.nextChunkIndex && record.chunkIndex in plan.chunks.indices) {
            "Expected next chunk ${checkpoint.nextChunkIndex} within 0..${plan.chunks.lastIndex}, got ${record.chunkIndex}"
        }
        val expectedChunk = plan.chunks[record.chunkIndex]
        require(record.chunkDigest == expectedChunk.chunkDigest && record.committedValue == expectedChunk.chunkTotalValue &&
            record.committedSourceIds == expectedChunk.slices.map { it.sourceId }) {
            "Committed chunk ${record.chunkIndex} does not match planned slices/value/digest"
        }
        return checkpoint.copy(committedChunks = checkpoint.committedChunks + record)
    }

    private fun digestChunk(batchId: DomainId, index: Int, slices: List<CountedOpeningSlice>): String {
        val canonical = buildString {
            append(batchId.value).append('|').append(index)
            for (s in slices) {
                append('\n').append(s.sourceId.value).append(',').append(s.allocationId.value)
                    .append(',').append(s.skuId.value).append(',').append(s.warehouseId.value)
                    .append(',').append(s.quantity.unitId.value).append(':').append(s.quantity.scaled).append(':').append(s.quantity.scale)
                    .append(',').append(s.ownedValue.minor)
                    .append(',').append(s.lotId?.value ?: "").append(',').append(s.serialId?.value ?: "")
            }
        }
        return inventorySha256Hex(canonical)
    }

    private fun digestPlan(
        batchId: DomainId,
        scope: InventoryScope,
        basisId: DomainId,
        basisRevision: Revision,
        chunks: List<BulkOpeningChunkPlan>,
        zeros: Set<DomainId>,
    ): String {
        val canonical = buildString {
            append(batchId.value).append('|').append(scope.companyId.value).append('|').append(scope.branchId.value).append('|')
                .append(basisId.value).append('|').append(basisRevision.value)
            for (c in chunks) append('\n').append(c.chunkIndex).append(':').append(c.chunkDigest)
            for (z in zeros.map { it.value }.sorted()) append("\nZ:").append(z)
        }
        return inventorySha256Hex(canonical)
    }
}

private fun checkedAddOpeningNonNegative(a: Long, b: Long): Long? {
    if (a < 0L || b < 0L || a > Long.MAX_VALUE - b) return null
    return a + b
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
