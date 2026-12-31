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

    @Test
    fun bulkOpeningEnforcesCheckedCeilingsWithinAndAcrossChunks() {
        val alloc1 = OpeningAllocationCeiling(id(500), skuA, wh, Quantity(unit, Long.MAX_VALUE, 0), Money(Currency.EGP, Long.MAX_VALUE))
        val alloc2 = OpeningAllocationCeiling(id(501), skuB, wh, Quantity(unit, Long.MAX_VALUE, 0), Money(Currency.EGP, Long.MAX_VALUE))

        // Exact boundary within one allocation succeeds.
        val exactPlan = assertIs<BulkOpeningPlanResult.Planned>(
            ResumableBulkOpeningPlanner.plan(
                id(510), scope, basis, Revision(1), listOf(alloc1),
                listOf(
                    CountedOpeningSlice(id(511), alloc1.allocationId, skuA, wh, Quantity(unit, Long.MAX_VALUE - 1L, 0), Money(Currency.EGP, Long.MAX_VALUE - 1L)),
                    CountedOpeningSlice(id(512), alloc1.allocationId, skuA, wh, Quantity(unit, 1L, 0), Money(Currency.EGP, 1L)),
                ),
                emptySet(),
            ),
        ).plan
        assertEquals(Money(Currency.EGP, Long.MAX_VALUE), exactPlan.totalOwnedValue)

        // Per-allocation quantity overflow (Long.MAX_VALUE + 1) refuses without producing a plan.
        val qtyOverflow = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                id(510), scope, basis, Revision(1), listOf(alloc1),
                listOf(
                    CountedOpeningSlice(id(511), alloc1.allocationId, skuA, wh, Quantity(unit, Long.MAX_VALUE, 0), Money(Currency.EGP, 1L)),
                    CountedOpeningSlice(id(512), alloc1.allocationId, skuA, wh, Quantity(unit, 1L, 0), Money(Currency.EGP, 1L)),
                ),
                emptySet(),
            ),
        )
        assertEquals(BulkOpeningFailure.ALLOCATION_QUANTITY_CEILING_EXCEEDED, qtyOverflow.reason)

        // Per-allocation value overflow (Long.MAX_VALUE + 1) refuses without producing a plan.
        val valOverflow = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                id(510), scope, basis, Revision(1), listOf(alloc1),
                listOf(
                    CountedOpeningSlice(id(511), alloc1.allocationId, skuA, wh, Quantity(unit, 1L, 0), Money(Currency.EGP, Long.MAX_VALUE)),
                    CountedOpeningSlice(id(512), alloc1.allocationId, skuA, wh, Quantity(unit, 1L, 0), Money(Currency.EGP, 1L)),
                ),
                emptySet(),
            ),
        )
        assertEquals(BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED, valOverflow.reason)

        // Within-chunk value overflow across two distinct allocations each within their own ceiling.
        val chunkOverflow = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                id(510), scope, basis, Revision(1), listOf(alloc1, alloc2),
                listOf(
                    CountedOpeningSlice(id(511), alloc1.allocationId, skuA, wh, Quantity(unit, 1L, 0), Money(Currency.EGP, Long.MAX_VALUE)),
                    CountedOpeningSlice(id(512), alloc2.allocationId, skuB, wh, Quantity(unit, 1L, 0), Money(Currency.EGP, 1L)),
                ),
                emptySet(),
            ),
        )
        assertEquals(BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED, chunkOverflow.reason)

        // Across-chunk batch value overflow (chunk 0 has 16 slices summing to Long.MAX_VALUE; chunk 1 adds 1).
        val chunk0Slices = (1..16).map { idx ->
            val minor = if (idx == 1) Long.MAX_VALUE - 15L else 1L
            CountedOpeningSlice(id(600 + idx), alloc1.allocationId, skuA, wh, Quantity(unit, 1L, 0), Money(Currency.EGP, minor))
        }
        val chunk1Slice = CountedOpeningSlice(id(650), alloc2.allocationId, skuB, wh, Quantity(unit, 1L, 0), Money(Currency.EGP, 1L))
        val batchOverflow = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                id(510), scope, basis, Revision(1), listOf(alloc1, alloc2),
                chunk0Slices + chunk1Slice,
                emptySet(),
            ),
        )
        assertEquals(BulkOpeningFailure.ALLOCATION_VALUE_CEILING_EXCEEDED, batchOverflow.reason)
    }

    @Test
    fun bulkOpeningResumeValidatesCommittedSourceIdsValuesAndPrefixLength() {
        val alloc1 = OpeningAllocationCeiling(id(700), skuA, wh, Quantity(unit, 100, 0), Money(Currency.EGP, 100_000))
        // 1-chunk plan (complete resume checks)
        val oneChunkPlan = assertIs<BulkOpeningPlanResult.Planned>(
            ResumableBulkOpeningPlanner.plan(
                id(710), scope, basis, Revision(1), listOf(alloc1),
                listOf(CountedOpeningSlice(id(711), alloc1.allocationId, skuA, wh, Quantity(unit, 5, 0), Money(Currency.EGP, 500))),
                emptySet(),
            ),
        ).plan
        val chunk0 = oneChunkPlan.chunks.single()
        val validRec0 = CommittedOpeningChunkRecord(
            chunkIndex = 0,
            receiptId = id(720),
            operationId = OperationId(id(721).value),
            chunkDigest = chunk0.chunkDigest,
            committedSourceIds = chunk0.slices.map { it.sourceId },
            committedValue = chunk0.chunkTotalValue,
            committedAt = at,
        )
        val validCompleteCp = ResumableBulkOpeningPlanner.recordChunkCommitted(
            oneChunkPlan,
            ResumableBulkOpeningPlanner.initialCheckpoint(oneChunkPlan),
            validRec0,
        )
        assertIs<BulkOpeningResumeResult.AlreadyComplete>(ResumableBulkOpeningPlanner.nextChunkToCommit(oneChunkPlan, validCompleteCp))

        // Tampered committedValue with matching chunkIndex & chunkDigest MUST reject.
        val badValueCp = validCompleteCp.copy(committedChunks = listOf(validRec0.copy(committedValue = Money(Currency.EGP, 1))))
        assertEquals(
            BulkOpeningFailure.BATCH_DIGEST_MISMATCH_ON_RESUME,
            assertIs<BulkOpeningResumeResult.Rejected>(ResumableBulkOpeningPlanner.nextChunkToCommit(oneChunkPlan, badValueCp)).reason,
        )

        // Emptied committedSourceIds with matching chunkIndex & chunkDigest MUST reject.
        val emptySourcesCp = validCompleteCp.copy(committedChunks = listOf(validRec0.copy(committedSourceIds = emptyList())))
        assertEquals(
            BulkOpeningFailure.BATCH_DIGEST_MISMATCH_ON_RESUME,
            assertIs<BulkOpeningResumeResult.Rejected>(ResumableBulkOpeningPlanner.nextChunkToCommit(oneChunkPlan, emptySourcesCp)).reason,
        )

        // Appending an extra sequential record past plan.chunks.size MUST return typed rejection (no IndexOutOfBoundsException!).
        val extraRecordCp = validCompleteCp.copy(committedChunks = listOf(validRec0, validRec0.copy(chunkIndex = 1)))
        assertEquals(
            BulkOpeningFailure.CHUNK_INDEX_OUT_OF_ORDER,
            assertIs<BulkOpeningResumeResult.Rejected>(ResumableBulkOpeningPlanner.nextChunkToCommit(oneChunkPlan, extraRecordCp)).reason,
        )

        // Partial 2-chunk resume (17 slices -> chunks 0 and 1): tampering chunk 0 value or sources MUST reject!
        val twoChunkSlices = (1..17).map { i ->
            CountedOpeningSlice(id(800 + i), alloc1.allocationId, skuA, wh, Quantity(unit, 1, 0), Money(Currency.EGP, 100))
        }
        val twoChunkPlan = assertIs<BulkOpeningPlanResult.Planned>(
            ResumableBulkOpeningPlanner.plan(id(750), scope, basis, Revision(1), listOf(alloc1), twoChunkSlices, emptySet()),
        ).plan
        assertEquals(2, twoChunkPlan.chunks.size)
        val pChunk0 = twoChunkPlan.chunks[0]
        val pRec0 = CommittedOpeningChunkRecord(
            0, id(751), OperationId(id(752).value), pChunk0.chunkDigest, pChunk0.slices.map { it.sourceId }, pChunk0.chunkTotalValue, at,
        )
        val partialCp = ResumableBulkOpeningPlanner.recordChunkCommitted(
            twoChunkPlan,
            ResumableBulkOpeningPlanner.initialCheckpoint(twoChunkPlan),
            pRec0,
        )
        assertEquals(1, assertIs<BulkOpeningResumeResult.NextChunkReady>(ResumableBulkOpeningPlanner.nextChunkToCommit(twoChunkPlan, partialCp)).chunk.chunkIndex)
        assertEquals(
            BulkOpeningFailure.BATCH_DIGEST_MISMATCH_ON_RESUME,
            assertIs<BulkOpeningResumeResult.Rejected>(
                ResumableBulkOpeningPlanner.nextChunkToCommit(
                    twoChunkPlan,
                    partialCp.copy(committedChunks = listOf(pRec0.copy(committedValue = Money(Currency.EGP, 999)))),
                ),
            ).reason,
        )
        assertEquals(
            BulkOpeningFailure.BATCH_DIGEST_MISMATCH_ON_RESUME,
            assertIs<BulkOpeningResumeResult.Rejected>(
                ResumableBulkOpeningPlanner.nextChunkToCommit(
                    twoChunkPlan,
                    partialCp.copy(committedChunks = listOf(pRec0.copy(committedSourceIds = pRec0.committedSourceIds.dropLast(1)))),
                ),
            ).reason,
        )
    }

    @Test
    fun bulkOpeningSupportsWarehouseScopedExistingPoolsAndEnforcesSerializedSliceInvariants() {
        val wh2 = id(901)
        val allocWh2 = OpeningAllocationCeiling(id(902), skuA, wh2, Quantity(unit, 5, 0), Money(Currency.EGP, 5_000))
        // Existing stock for skuA in warehouse `wh` MUST NOT block first-entry opening for skuA in `wh2`!
        val okWh2 = ResumableBulkOpeningPlanner.plan(
            batchId = id(903),
            scope = scope,
            basisId = basis,
            basisRevision = Revision(1),
            ceilings = listOf(allocWh2),
            positiveSlices = listOf(CountedOpeningSlice(id(904), allocWh2.allocationId, skuA, wh2, Quantity(unit, 2, 0), Money(Currency.EGP, 2_000))),
            explicitZeroAllocations = emptySet(),
            existingStockPools = setOf(skuA to wh),
        )
        assertIs<BulkOpeningPlanResult.Planned>(okWh2)

        // Existing stock for (skuA, wh2) MUST block first-entry opening in wh2!
        val blockedWh2 = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                batchId = id(905),
                scope = scope,
                basisId = basis,
                basisRevision = Revision(1),
                ceilings = listOf(allocWh2),
                positiveSlices = listOf(CountedOpeningSlice(id(906), allocWh2.allocationId, skuA, wh2, Quantity(unit, 2, 0), Money(Currency.EGP, 2_000))),
                explicitZeroAllocations = emptySet(),
                existingStockPools = setOf(skuA to wh2),
            ),
        )
        assertEquals(BulkOpeningFailure.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY, blockedWh2.reason)

        // Explicit ZERO confirmation on an existing stock pool MUST also fail closed!
        val blockedZeroPool = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                batchId = id(907),
                scope = scope,
                basisId = basis,
                basisRevision = Revision(1),
                ceilings = listOf(allocWh2),
                positiveSlices = emptyList(),
                explicitZeroAllocations = setOf(allocWh2.allocationId),
                existingStockPools = setOf(skuA to wh2),
            ),
        )
        assertEquals(BulkOpeningFailure.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY, blockedZeroPool.reason)

        // Serialized slices must have quantity == 1 and unique serialId across slices!
        val serial1 = id(910)
        val dupSerial = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                batchId = id(911), scope = scope, basisId = basis, basisRevision = Revision(1),
                ceilings = listOf(allocWh2),
                positiveSlices = listOf(
                    CountedOpeningSlice(id(912), allocWh2.allocationId, skuA, wh2, Quantity(unit, 1, 0), Money(Currency.EGP, 1_000), serialId = serial1),
                    CountedOpeningSlice(id(913), allocWh2.allocationId, skuA, wh2, Quantity(unit, 1, 0), Money(Currency.EGP, 1_000), serialId = serial1),
                ),
                explicitZeroAllocations = emptySet(),
            ),
        )
        assertEquals(BulkOpeningFailure.DUPLICATE_SOURCE_ID, dupSerial.reason)

        val nonUnitSerial = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                batchId = id(914), scope = scope, basisId = basis, basisRevision = Revision(1),
                ceilings = listOf(allocWh2),
                positiveSlices = listOf(
                    CountedOpeningSlice(id(915), allocWh2.allocationId, skuA, wh2, Quantity(unit, 2, 0), Money(Currency.EGP, 2_000), serialId = serial1),
                ),
                explicitZeroAllocations = emptySet(),
            ),
        )
        assertEquals(BulkOpeningFailure.UNIT_OR_SCALE_MISMATCH, nonUnitSerial.reason)
    }

    @Test
    fun bulkOpeningSupportsNonEgpCurrenciesAndRejectsMixedCurrencyCeilingsOrSlices() {
        for ((idx, pair) in listOf(Currency.USD to 1_250L, Currency.KWD to 3_750L).withIndex()) {
            val (currency, sliceMinor) = pair
            val allocPos = OpeningAllocationCeiling(
                id(950 + idx * 10), skuA, wh, Quantity(unit, 50, 0), Money(currency, sliceMinor * 25L),
            )
            val allocZero = OpeningAllocationCeiling(
                id(951 + idx * 10), skuB, wh, Quantity(unit, 10, 0), Money(currency, sliceMinor * 5L),
            )
            val slices = (1..20).map { i ->
                CountedOpeningSlice(
                    sourceId = id(9600 + idx * 100 + i),
                    allocationId = allocPos.allocationId,
                    skuId = skuA,
                    warehouseId = wh,
                    quantity = Quantity(unit, 1, 0),
                    ownedValue = Money(currency, sliceMinor),
                )
            }

            val plan = assertIs<BulkOpeningPlanResult.Planned>(
                ResumableBulkOpeningPlanner.plan(
                    id(952 + idx * 10), scope, basis, Revision(1),
                    listOf(allocPos, allocZero), slices, setOf(allocZero.allocationId),
                ),
            ).plan
            assertEquals(2, plan.chunks.size)
            assertEquals(Money(currency, sliceMinor * 16L), plan.chunks[0].chunkTotalValue)
            assertEquals(Money(currency, sliceMinor * 4L), plan.chunks[1].chunkTotalValue)
            assertEquals(Money(currency, sliceMinor * 20L), plan.totalOwnedValue)

            var cp = ResumableBulkOpeningPlanner.initialCheckpoint(plan)
            for (chunk in plan.chunks) {
                val ready = assertIs<BulkOpeningResumeResult.NextChunkReady>(
                    ResumableBulkOpeningPlanner.nextChunkToCommit(plan, cp),
                )
                cp = ResumableBulkOpeningPlanner.recordChunkCommitted(
                    plan,
                    cp,
                    CommittedOpeningChunkRecord(
                        chunkIndex = ready.chunk.chunkIndex,
                        receiptId = id(9700 + idx * 10 + ready.chunk.chunkIndex),
                        operationId = OperationId(id(9800 + idx * 10 + ready.chunk.chunkIndex).value),
                        chunkDigest = ready.chunk.chunkDigest,
                        committedSourceIds = ready.chunk.slices.map { it.sourceId },
                        committedValue = ready.chunk.chunkTotalValue,
                        committedAt = at,
                    ),
                )
            }
            assertTrue(cp.isComplete)
            assertEquals(Money(currency, sliceMinor * 20L), cp.totalCommittedValue)
        }

        // Mixed-currency ceilings must be rejected with CURRENCY_MISMATCH.
        val usdCeiling = OpeningAllocationCeiling(id(990), skuA, wh, Quantity(unit, 10, 0), Money(Currency.USD, 10_000L))
        val kwdCeiling = OpeningAllocationCeiling(id(991), skuB, wh, Quantity(unit, 10, 0), Money(Currency.KWD, 10_000L))
        val mixedCeilings = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                id(992), scope, basis, Revision(1),
                listOf(usdCeiling, kwdCeiling),
                listOf(CountedOpeningSlice(id(993), usdCeiling.allocationId, skuA, wh, Quantity(unit, 1, 0), Money(Currency.USD, 500L))),
                setOf(kwdCeiling.allocationId),
            ),
        )
        assertEquals(BulkOpeningFailure.CURRENCY_MISMATCH, mixedCeilings.reason)

        // Slice currency mismatching ceiling currency must be rejected with CURRENCY_MISMATCH.
        val mismatchedSlice = assertIs<BulkOpeningPlanResult.Rejected>(
            ResumableBulkOpeningPlanner.plan(
                id(994), scope, basis, Revision(1),
                listOf(usdCeiling),
                listOf(CountedOpeningSlice(id(995), usdCeiling.allocationId, skuA, wh, Quantity(unit, 1, 0), Money(Currency.EGP, 500L))),
                emptySet(),
            ),
        )
        assertEquals(BulkOpeningFailure.CURRENCY_MISMATCH, mismatchedSlice.reason)
    }
}
