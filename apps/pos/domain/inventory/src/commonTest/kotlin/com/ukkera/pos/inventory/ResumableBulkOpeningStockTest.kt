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

class ResumableBulkOpeningStockTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private val scope = InventoryScope(id(2), id(3))
    private val unit = id(10)
    private val wh = id(20)
    private val basis = id(30)
    private val skuA = id(100)
    private val skuB = id(101)
    private val at = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")

    @Test
    fun bulkOpeningPartitionsInto16SliceChunksResumesAfterCrashAndConservesExactValue() {
        val allocPositive = OpeningAllocationCeiling(id(200), skuA, wh, Quantity(unit, 100, 0), Money(Currency.EGP, 500_000))
        val allocZero = OpeningAllocationCeiling(id(201), skuB, wh, Quantity(unit, 50, 0), Money(Currency.EGP, 100_000))

        // 40 positive physical slices -> exceeds single-receipt 16-slice limit -> 3 deterministic chunks (16 + 16 + 8)
        val slices = (1..40).map { i ->
            CountedOpeningSlice(
                sourceId = id(1000 + i),
                allocationId = allocPositive.allocationId,
                skuId = skuA,
                warehouseId = wh,
                quantity = Quantity(unit, 2, 0),
                ownedValue = Money(Currency.EGP, 1_250),
                lotId = id(2000 + i),
            )
        }

        // Omitting allocZero without explicit ZERO confirmation is rejected
        val missingZero = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(id(50), scope, basis, Revision(1), listOf(allocPositive, allocZero), slices, emptySet()),
        )
        assertEquals(BulkOpeningFailure.UNREVIEWED_ALLOCATION_MISSING_COUNT_OR_ZERO, missingZero.reason)

        // First-entry protection: SKU with existing stock storage cannot be overwritten
        val existingConflict = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(id(50), scope, basis, Revision(1), listOf(allocPositive, allocZero), slices, setOf(allocZero.allocationId), existingStockSkuIds = setOf(skuA)),
        )
        assertEquals(BulkOpeningFailure.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY, existingConflict.reason)

        // Valid plan with explicit ZERO confirmation on allocZero
        val plan = assertIs<BulkOpeningPlanResult.Planned>(
            ResumableBulkOpeningPlanner.plan(id(50), scope, basis, Revision(1), listOf(allocPositive, allocZero), slices, setOf(allocZero.allocationId)),
        ).plan
        assertEquals(3, plan.chunks.size)
        assertEquals(listOf(16, 16, 8), plan.chunks.map { it.slices.size })
        assertEquals(40, plan.totalPositiveSlices)
        assertEquals(Money(Currency.EGP, 50_000), plan.totalOwnedValue)

        // Execute chunk 0, then simulate crash/restart and resume from checkpoint
        var cp = ResumableBulkOpeningPlanner.initialCheckpoint(plan)
        val firstNext = assertIs<BulkOpeningResumeResult.NextChunkReady>(ResumableBulkOpeningPlanner.nextChunkToCommit(plan, cp))
        assertEquals(0, firstNext.chunk.chunkIndex)
        val rec0 = CommittedOpeningChunkRecord(0, id(3000), OperationId(id(4000).value), firstNext.chunk.chunkDigest, firstNext.chunk.slices.map { it.sourceId }, firstNext.chunk.chunkTotalValue, at)
        cp = ResumableBulkOpeningPlanner.recordChunkCommitted(plan, cp, rec0)
        assertFalse(cp.isComplete)

        // Idempotent retry of already-committed chunk 0 is a no-op (zero duplicates!)
        val afterDup0 = ResumableBulkOpeningPlanner.recordChunkCommitted(plan, cp, rec0)
        assertEquals(cp, afterDup0)

        // Resume after crash: skips chunk 0, hands out chunk 1 then chunk 2
        val resumed1 = assertIs<BulkOpeningResumeResult.NextChunkReady>(ResumableBulkOpeningPlanner.nextChunkToCommit(plan, cp))
        assertEquals(1, resumed1.chunk.chunkIndex)
        assertEquals(1, resumed1.alreadyCommittedCount)
        assertEquals(2, resumed1.remainingCount)
        cp = ResumableBulkOpeningPlanner.recordChunkCommitted(
            plan, cp,
            CommittedOpeningChunkRecord(1, id(3001), OperationId(id(4001).value), resumed1.chunk.chunkDigest, resumed1.chunk.slices.map { it.sourceId }, resumed1.chunk.chunkTotalValue, at),
        )

        val resumed2 = assertIs<BulkOpeningResumeResult.NextChunkReady>(ResumableBulkOpeningPlanner.nextChunkToCommit(plan, cp))
        assertEquals(2, resumed2.chunk.chunkIndex)
        cp = ResumableBulkOpeningPlanner.recordChunkCommitted(
            plan, cp,
            CommittedOpeningChunkRecord(2, id(3002), OperationId(id(4002).value), resumed2.chunk.chunkDigest, resumed2.chunk.slices.map { it.sourceId }, resumed2.chunk.chunkTotalValue, at),
        )
        assertTrue(cp.isComplete)
        assertIs<BulkOpeningResumeResult.AlreadyComplete>(ResumableBulkOpeningPlanner.nextChunkToCommit(plan, cp))
        assertEquals(40, cp.totalCommittedSlices)
        assertEquals(40, cp.committedChunks.flatMap { it.committedSourceIds }.distinct().size)
        assertEquals(plan.totalOwnedValue, cp.totalCommittedValue)

        // Resuming with a tampered plan (different slice value) fails closed
        val tamperedSlices = slices.dropLast(1) + slices.last().copy(ownedValue = Money(Currency.EGP, 9_999))
        val tamperedPlan = assertIs<BulkOpeningPlanResult.Planned>(
            ResumableBulkOpeningPlanner.plan(id(50), scope, basis, Revision(1), listOf(allocPositive, allocZero), tamperedSlices, setOf(allocZero.allocationId)),
        ).plan
        val mismatch = assertIs<BulkOpeningResumeResult.Rejected>(ResumableBulkOpeningPlanner.nextChunkToCommit(tamperedPlan, cp))
        assertEquals(BulkOpeningFailure.BATCH_DIGEST_MISMATCH_ON_RESUME, mismatch.reason)
    }
}
