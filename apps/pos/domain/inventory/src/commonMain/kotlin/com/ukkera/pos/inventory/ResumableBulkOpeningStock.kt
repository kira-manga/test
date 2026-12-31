package com.ukkera.pos.inventory

import com.ukkera.pos.types.CanonicalSha256
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import com.ukkera.pos.types.checkedAddNonNegative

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
        get() {
            val currency = committedChunks.firstOrNull()?.committedValue?.currency ?: Currency.EGP
            var total = 0L
            for (chunk in committedChunks) {
                require(chunk.committedValue.currency == currency) {
                    "Committed opening chunks must share a single currency"
                }
                total = checkNotNull(checkedAddNonNegative(total, chunk.committedValue.minor)) {
                    "Committed opening value total overflow"
                }
            }
            return Money(currency, total)
        }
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
        existingStockPools: Set<Pair<DomainId, DomainId>> = emptySet(),
    ): BulkOpeningPlanResult {
        if (ceilings.isEmpty()) {
            return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.UNKNOWN_ALLOCATION_REFERENCE, "At least one approved allocation ceiling is required")
        }
        val batchCurrency = ceilings.first().maximumOwnedValue.currency
        val ceilingById = linkedMapOf<DomainId, OpeningAllocationCeiling>()
        for (c in ceilings) {
            if (ceilingById.put(c.allocationId, c) != null) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.DUPLICATE_ALLOCATION_ID, "Duplicate approved allocation ${c.allocationId}")
            }
            if (c.maximumOwnedValue.currency != batchCurrency) {
                return BulkOpeningPlanResult.Rejected(
                    BulkOpeningFailure.CURRENCY_MISMATCH,
                    "All opening value ceilings must share a single currency ($batchCurrency)",
                )
            }
            if (c.maximumBaseQuantity.scaled < 0L) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.ALLOCATION_QUANTITY_CEILING_EXCEEDED, "Opening quantity ceiling cannot be negative")
            }
            if (c.maximumOwnedValue.minor < 0L) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED, "Opening value ceiling cannot be negative")
            }
        }
        if (!resumeExistingBatch) {
            val blockedSlice = positiveSlices.firstOrNull { slice ->
                slice.skuId in existingStockSkuIds || (slice.skuId to slice.warehouseId) in existingStockPools
            }
            if (blockedSlice != null) {
                return BulkOpeningPlanResult.Rejected(
                    BulkOpeningFailure.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY,
                    "SKU ${blockedSlice.skuId} in warehouse ${blockedSlice.warehouseId} already has stock storage; first-entry opening cannot overwrite existing stock",
                )
            }
            val blockedZero = explicitZeroAllocations
                .mapNotNull { ceilingById[it] }
                .firstOrNull { ceiling ->
                    ceiling.skuId in existingStockSkuIds || (ceiling.skuId to ceiling.warehouseId) in existingStockPools
                }
            if (blockedZero != null) {
                return BulkOpeningPlanResult.Rejected(
                    BulkOpeningFailure.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY,
                    "SKU ${blockedZero.skuId} in warehouse ${blockedZero.warehouseId} already has stock storage; explicit ZERO opening confirmation cannot target existing stock",
                )
            }
        }
        val seenSources = mutableSetOf<DomainId>()
        val seenSerials = mutableSetOf<Pair<DomainId, DomainId>>()
        val qtySumByAlloc = mutableMapOf<DomainId, Long>()
        val valSumByAlloc = mutableMapOf<DomainId, Long>()
        val positiveAllocIds = mutableSetOf<DomainId>()

        for (slice in positiveSlices) {
            if (!seenSources.add(slice.sourceId)) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.DUPLICATE_SOURCE_ID, "Duplicate slice sourceId ${slice.sourceId}")
            }
            val serialId = slice.serialId
            if (serialId != null) {
                if (!seenSerials.add(slice.skuId to serialId)) {
                    return BulkOpeningPlanResult.Rejected(
                        BulkOpeningFailure.DUPLICATE_SOURCE_ID,
                        "Duplicate serialized opening slice for SKU ${slice.skuId} serial $serialId",
                    )
                }
                if (slice.quantity.scale != 0 || slice.quantity.scaled != 1L) {
                    return BulkOpeningPlanResult.Rejected(
                        BulkOpeningFailure.UNIT_OR_SCALE_MISMATCH,
                        "Serialized opening slice for $serialId must have whole unit quantity == 1 (scale 0)",
                    )
                }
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
            if (slice.ownedValue.currency != batchCurrency) {
                return BulkOpeningPlanResult.Rejected(
                    BulkOpeningFailure.CURRENCY_MISMATCH,
                    "Slice owned value currency (${slice.ownedValue.currency}) must match allocation ceiling currency ($batchCurrency)",
                )
            }
            if (slice.ownedValue.minor < 0L) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.NEGATIVE_SLICE_VALUE, "Slice owned value cannot be negative")
            }
            if (slice.allocationId in explicitZeroAllocations) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.CONFLICTING_POSITIVE_AND_ZERO_CONFIRMATION, "Allocation ${slice.allocationId} has both positive slices and ZERO confirmation")
            }
            positiveAllocIds += slice.allocationId
            val nextQty = checkedAddNonNegative(qtySumByAlloc[slice.allocationId] ?: 0L, slice.quantity.scaled)
            if (nextQty == null || nextQty > ceiling.maximumBaseQuantity.scaled) {
                return BulkOpeningPlanResult.Rejected(BulkOpeningFailure.ALLOCATION_QUANTITY_CEILING_EXCEEDED, "Allocation ${slice.allocationId} exceeds approved quantity ceiling")
            }
            qtySumByAlloc[slice.allocationId] = nextQty
            val nextVal = checkedAddNonNegative(valSumByAlloc[slice.allocationId] ?: 0L, slice.ownedValue.minor)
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
                chunkMinor = checkedAddNonNegative(chunkMinor, slice.ownedValue.minor)
                    ?: return BulkOpeningPlanResult.Rejected(
                        BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED,
                        "Opening chunk $index owned value exceeds representable total",
                    )
            }
            batchTotalMinor = checkedAddNonNegative(batchTotalMinor, chunkMinor)
                ?: return BulkOpeningPlanResult.Rejected(
                    BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED,
                    "Opening batch owned value exceeds representable total across chunks",
                )
            val chunkValue = Money(batchCurrency, chunkMinor)
            val chunkDigest = digestChunk(batchId, index, group)
            chunks += BulkOpeningChunkPlan(index, batchId, group, chunkValue, chunkDigest)
        }
        val totalValue = Money(batchCurrency, batchTotalMinor)
        // Verify strict conservation across chunks using checked arithmetic.
        check(chunks.sumOf { it.slices.size } == orderedSlices.size)
        var verifiedMinor = 0L
        for (chunk in chunks) {
            verifiedMinor = checkNotNull(checkedAddNonNegative(verifiedMinor, chunk.chunkTotalValue.minor))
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
        require(
            checkpoint.batchId == plan.batchId &&
                checkpoint.scope == plan.scope &&
                checkpoint.basisId == plan.basisId &&
                checkpoint.basisRevision == plan.basisRevision &&
                checkpoint.planDigest == plan.planDigest &&
                checkpoint.totalChunks == plan.chunks.size &&
                checkpoint.explicitZeroAllocations == plan.explicitZeroAllocations,
        ) {
            "Checkpoint does not match canonical opening batch plan identity/digest"
        }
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

private fun inventorySha256Hex(text: String): String = CanonicalSha256.digestHex(text)
