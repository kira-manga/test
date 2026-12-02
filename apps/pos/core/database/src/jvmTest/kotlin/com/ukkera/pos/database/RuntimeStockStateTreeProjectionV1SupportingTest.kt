package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Isolated source-only supporting tests for [RuntimeStockStateTreeProjectionV1] and
 * [StockStateTreeCutCaptureV1] against [RuntimeStateTreeV1].
 *
 * Uses an in-memory [RuntimeStateTreeNodeStoreV1] only; does not modify or activate
 * SQLite/Room schemas, native frames, or current-read optimizations.
 */
class RuntimeStockStateTreeProjectionV1SupportingTest {
    private val scope = BranchScope(id(1), id(2), id(3))

    private class MemoryNodeStore : RuntimeStateTreeNodeStoreV1 {
        val nodes = LinkedHashMap<PayloadDigest, ByteArray>()
        var readCount: Int = 0

        override suspend fun readNode(digest: PayloadDigest): ByteArray? {
            readCount++
            return nodes[digest]?.copyOf()
        }

        override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray) {
            nodes[digest] = bytes.copyOf()
        }

        override suspend fun removeNode(digest: PayloadDigest) {
            nodes.remove(digest)
        }
    }

    @Test
    fun canonicalRecordValueAndDigestCoverAllFieldsAndRejectTamper() {
        val records = listOf(
            position(recordId = id(10), skuId = id(20), warehouseId = id(30), expiryMillis = 5_000L, lotId = id(40), serialId = id(41)),
            position(recordId = id(11), skuId = id(20), warehouseId = id(30), expiryMillis = null, lotId = null, serialId = null, ownership = 2, ownerId = id(42)),
            reservation(recordId = id(50), orderId = id(60), collectionId = id(70), status = STOCK_RESERVED_STATUS_V2, expiresAtMillis = 9_999L),
            allocation(recordId = id(80), reservationId = id(50), lineId = id(81), positionId = id(10)),
            hold(recordId = id(82), reservationId = id(50), positionId = null, holdReason = 2),
        )
        for (record in records) {
            val encoded = RuntimeStockStateTreeProjectionV1.encodeValue(record)
            assertEquals(record, RuntimeStockStateTreeProjectionV1.decodeValue(encoded))
            assertEquals(
                RuntimeStockStateTreeProjectionV1.recordDigest(record),
                RuntimeStockStateTreeProjectionV1.recordDigest(RuntimeStockStateTreeProjectionV1.decodeValue(encoded)),
            )
            // Trailing byte fails closed.
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                RuntimeStockStateTreeProjectionV1.decodeValue(encoded + byteArrayOf(0))
            }
            // Bit flip in identity payloadHash or payload fails closed or alters decoded value/digest.
            val mutated = encoded.copyOf()
            mutated[mutated.lastIndex] = (mutated[mutated.lastIndex].toInt() xor 0xFF).toByte()
            val changed = runCatching { RuntimeStockStateTreeProjectionV1.decodeValue(mutated) }.getOrNull()
            assertTrue(changed == null || changed != record)
        }
        val gen1 = position(recordId = id(10), skuId = id(20), warehouseId = id(30), generation = 1L)
        val gen2 = position(recordId = id(10), skuId = id(20), warehouseId = id(30), generation = 2L)
        assertNotEquals(
            RuntimeStockStateTreeProjectionV1.recordDigest(gen1),
            RuntimeStockStateTreeProjectionV1.recordDigest(gen2),
        )
    }

    @Test
    fun positionsOrderingAndPaginationMatchRuntimeStockSelectAtExactBoundaries(): Unit = runBlocking {
        val store = MemoryNodeStore()
        val sku = id(100)
        val wh = id(101)
        val rows = listOf(
            position(recordId = id(14), skuId = sku, warehouseId = wh, expiryMillis = null, lotId = null, serialId = null),
            position(recordId = id(11), skuId = sku, warehouseId = wh, expiryMillis = 0L, lotId = id(201), serialId = null),
            position(recordId = id(12), skuId = sku, warehouseId = wh, expiryMillis = 0L, lotId = null, serialId = id(202)),
            position(recordId = id(13), skuId = sku, warehouseId = wh, expiryMillis = 500L, lotId = id(200), serialId = id(203)),
        )
        val capture = StockStateTreeCutCaptureV1(scope)
        for (row in rows) capture.captureRecord(null, row)
        val root = RuntimeStateTreeV1.applyMutations(
            RuntimeStateTreeRootV1.EMPTY,
            capture.planMutations(RuntimeStateTreeRootV1.EMPTY, store),
            store,
        ).newRoot

        val query = StockQueryV2.Positions(sku, wh)
        val expected = runtimeStockSelect(query, rows)
        assertEquals(4, expected.size)

        // Exact-multiple pagination (pageSize = 2 for 4 records -> page1(2), page2(2) + cursor, page3(0) EOF).
        val p1 = RuntimeStockStateTreeProjectionV1.scanPage(root, query, null, store, pageSize = 2)
        assertEquals(expected.subList(0, 2), p1.records)
        assertTrue(p1.hasMore)
        assertEquals(runtimeStockOrder(query, expected[1]), p1.nextOrder)
        RuntimeStockStateTreeProjectionV1.authenticatePage(root, query, null, p1.records, actualHasNext = true, store, pageSize = 2)

        val p2 = RuntimeStockStateTreeProjectionV1.scanPage(root, query, p1.nextOrder, store, pageSize = 2)
        assertEquals(expected.subList(2, 4), p2.records)
        assertFalse(p2.hasMore)
        assertEquals(runtimeStockOrder(query, expected[3]), p2.nextOrder)
        RuntimeStockStateTreeProjectionV1.authenticatePage(root, query, p1.nextOrder, p2.records, actualHasNext = true, store, pageSize = 2)

        val p3 = RuntimeStockStateTreeProjectionV1.scanPage(root, query, p2.nextOrder, store, pageSize = 2)
        assertTrue(p3.records.isEmpty())
        assertFalse(p3.hasMore)
        assertNull(p3.nextOrder)
        RuntimeStockStateTreeProjectionV1.authenticatePage(root, query, p2.nextOrder, emptyList(), actualHasNext = false, store, pageSize = 2)

        // Early EOF / omitted row / extra row / reordered row all fail closed.
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeStockStateTreeProjectionV1.authenticatePage(root, query, null, expected.subList(0, 1), actualHasNext = false, store, pageSize = 2)
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeStockStateTreeProjectionV1.authenticatePage(root, query, null, listOf(expected[1], expected[0]), actualHasNext = true, store, pageSize = 2)
        }
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(root, query, expected, store)
    }

    @Test
    fun reservationStatusTransitionsAndAllocationsUpdateAtomicallyAndDistinguishAbsentFromInactive() = runBlocking {
        val store = MemoryNodeStore()
        val posA = id(301)
        val posB = id(302)
        val res1Id = id(401)
        val res2Id = id(402)
        val resInactiveId = id(403)
        val order1 = id(501)
        val col1 = id(601)

        val res1Active = reservation(recordId = res1Id, orderId = order1, collectionId = col1, status = STOCK_RESERVED_STATUS_V2)
        val res2Active = reservation(recordId = res2Id, orderId = order1, collectionId = col1, status = STOCK_HELD_STATUS_V2)
        val resInactive = reservation(recordId = resInactiveId, orderId = id(502), collectionId = id(602), status = 3)
        val a1 = allocation(recordId = id(701), reservationId = res1Id, lineId = id(711), positionId = posA)
        val a2 = allocation(recordId = id(702), reservationId = res1Id, lineId = id(712), positionId = posB)
        val h1 = hold(recordId = id(703), reservationId = res1Id, positionId = null, holdReason = 1)
        val b1 = allocation(recordId = id(704), reservationId = res2Id, lineId = id(714), positionId = posA)
        val inactiveAlloc = allocation(recordId = id(705), reservationId = resInactiveId, lineId = id(715), positionId = posA)

        // Commit 1: insert reservations + allocations atomically at the same cut.
        val c1 = StockStateTreeCutCaptureV1(scope).apply {
            captureRecord(null, res1Active)
            captureRecord(null, res2Active)
            captureRecord(null, resInactive)
            captureRecord(null, a1)
            captureRecord(null, a2)
            captureRecord(null, h1)
            captureRecord(null, b1)
            // Allocation under present INACTIVE owner succeeds and is excluded from ReservingPositionMembers.
            captureRecord(null, inactiveAlloc)
        }
        val root1 = RuntimeStateTreeV1.applyMutations(
            RuntimeStateTreeRootV1.EMPTY,
            c1.planMutations(RuntimeStateTreeRootV1.EMPTY, store),
            store,
        ).newRoot

        // Absent owner MUST fail closed (distinct from present inactive owner above).
        val orphanCapture = StockStateTreeCutCaptureV1(scope).apply {
            captureRecord(null, allocation(recordId = id(799), reservationId = id(999), lineId = id(798), positionId = posA))
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            orphanCapture.planMutations(root1, store)
        }

        // Verify all groups at cut 1.
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(
            root1, StockQueryV2.OrderReservations(order1),
            runtimeStockSelect(StockQueryV2.OrderReservations(order1), listOf(res1Active, res2Active)),
            store,
        )
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(
            root1, StockQueryV2.CollectionReservations(col1),
            runtimeStockSelect(StockQueryV2.CollectionReservations(col1), listOf(res1Active, res2Active)),
            store,
        )
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(
            root1, StockQueryV2.ReservationMembers(res1Id),
            runtimeStockSelect(StockQueryV2.ReservationMembers(res1Id), listOf(a1, a2, h1)),
            store,
        )
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(
            root1, StockQueryV2.ReservingPositionMembers(posA),
            runtimeStockSelect(StockQueryV2.ReservingPositionMembers(posA), listOf(res1Active, res2Active, resInactive, a1, b1, inactiveAlloc)),
            store,
        )
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(
            root1, StockQueryV2.ReservingPositionMembers(posB),
            listOf(a2),
            store,
        )

        // Commit 2: finalize res1 (status 1 -> 3) WITHOUT touching a1/a2/h1.
        // Both posA and posB lose ONLY res1's active memberships; posA retains res2's b1.
        val res1Finalized = res1Active.copy(
            identity = res1Active.identity.copy(generation = Revision(2)),
            status = 3,
        )
        val c2 = StockStateTreeCutCaptureV1(scope).apply {
            captureRecord(res1Active, res1Finalized)
        }
        val root2 = RuntimeStateTreeV1.applyMutations(root1, c2.planMutations(root1, store), store).newRoot
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(root2, StockQueryV2.ReservingPositionMembers(posA), listOf(b1), store)
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(root2, StockQueryV2.ReservingPositionMembers(posB), emptyList(), store)
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(
            root2, StockQueryV2.ReservationMembers(res1Id),
            runtimeStockSelect(StockQueryV2.ReservationMembers(res1Id), listOf(a1, a2, h1)),
            store,
        )

        // Commit 3: reopen res1 (status 3 -> 1) restores active memberships on posA and posB;
        // canonical root matches direct build of the exact same state.
        val res1Reopened = res1Finalized.copy(
            identity = res1Finalized.identity.copy(generation = Revision(3)),
            status = STOCK_RESERVED_STATUS_V2,
        )
        val c3 = StockStateTreeCutCaptureV1(scope).apply {
            captureRecord(res1Finalized, res1Reopened)
        }
        val root3 = RuntimeStateTreeV1.applyMutations(root2, c3.planMutations(root2, store), store).newRoot
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(
            root3, StockQueryV2.ReservingPositionMembers(posA),
            runtimeStockSelect(StockQueryV2.ReservingPositionMembers(posA), listOf(res1Reopened, res2Active, resInactive, a1, b1, inactiveAlloc)),
            store,
        )
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(root3, StockQueryV2.ReservingPositionMembers(posB), listOf(a2), store)

        val freshStore = MemoryNodeStore()
        val freshCapture = StockStateTreeCutCaptureV1(scope).apply {
            captureRecord(null, res1Reopened)
            captureRecord(null, res2Active)
            captureRecord(null, resInactive)
            captureRecord(null, a1)
            captureRecord(null, a2)
            captureRecord(null, h1)
            captureRecord(null, b1)
            captureRecord(null, inactiveAlloc)
        }
        val freshRoot = RuntimeStateTreeV1.applyMutations(
            RuntimeStateTreeRootV1.EMPTY,
            freshCapture.planMutations(RuntimeStateTreeRootV1.EMPTY, freshStore),
            freshStore,
        ).newRoot
        assertEquals(freshRoot, root3)

        // Renewal / HELD -> RESERVED without flipping retainsStockClaim needs zero tree reads to plan.
        val res2Renewed = res2Active.copy(
            identity = res2Active.identity.copy(generation = Revision(2)),
            status = STOCK_RESERVED_STATUS_V2,
            expiresAtMillis = 50_000L,
        )
        val renewalCapture = StockStateTreeCutCaptureV1(scope).apply { captureRecord(res2Active, res2Renewed) }
        store.readCount = 0
        val renewalMutations = renewalCapture.planMutations(root3, store)
        assertEquals(0, store.readCount)
        assertEquals(3, renewalMutations.size)

        // Commit 4: same-cut status flip (res1 RESERVED -> FINALIZED) + simultaneous allocation
        // revision (a1 gen 1 -> 2) + res2 HELD -> RESERVED renewal.
        val res1Finalized2 = res1Reopened.copy(identity = res1Reopened.identity.copy(generation = Revision(4)), status = 3)
        val a1Gen2 = a1.copy(identity = a1.identity.copy(generation = Revision(2)))
        val c4 = StockStateTreeCutCaptureV1(scope).apply {
            captureRecord(res1Reopened, res1Finalized2)
            captureRecord(a1, a1Gen2)
            captureRecord(res2Active, res2Renewed)
        }
        val root4 = RuntimeStateTreeV1.applyMutations(root3, c4.planMutations(root3, store), store).newRoot
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(root4, StockQueryV2.ReservingPositionMembers(posA), listOf(b1), store)
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(root4, StockQueryV2.ReservingPositionMembers(posB), emptyList(), store)
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(
            root4, StockQueryV2.ReservationMembers(res1Id),
            runtimeStockSelect(StockQueryV2.ReservationMembers(res1Id), listOf(a1Gen2, a2, h1)),
            store,
        )
        assertEquals(ReservationClaimStateV1.Active(res2Renewed), RuntimeStockStateTreeProjectionV1.resolveReservationOwner(root4, res2Id, store))
        assertEquals(ReservationClaimStateV1.Inactive(res1Finalized2), RuntimeStockStateTreeProjectionV1.resolveReservationOwner(root4, res1Id, store))
        assertEquals(ReservationClaimStateV1.Absent, RuntimeStockStateTreeProjectionV1.resolveReservationOwner(root4, id(999), store))

        // derivedEntries distinguishes absent (fail-closed) vs inactive (ReservationMembers only) vs active (both).
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeStockStateTreeProjectionV1.derivedEntries(a1, ReservationClaimStateV1.Absent)
        }
        assertEquals(1, RuntimeStockStateTreeProjectionV1.derivedEntries(a1, ReservationClaimStateV1.Inactive(res1Finalized2)).size)
        assertEquals(2, RuntimeStockStateTreeProjectionV1.derivedEntries(a1, ReservationClaimStateV1.Active(res1Reopened)).size)
        assertEquals(1, RuntimeStockStateTreeProjectionV1.derivedEntries(h1, ReservationClaimStateV1.Active(res1Reopened)).size)
    }

    @Test
    fun positionSortCoordinateChangeReKeysAtomically(): Unit = runBlocking {
        val store = MemoryNodeStore()
        val sku = id(110)
        val wh = id(111)
        val p1 = position(recordId = id(120), skuId = sku, warehouseId = wh, expiryMillis = 100L)
        val p2 = position(recordId = id(121), skuId = sku, warehouseId = wh, expiryMillis = 500L)
        val c1 = StockStateTreeCutCaptureV1(scope).apply {
            captureRecord(null, p1)
            captureRecord(null, p2)
        }
        val root1 = RuntimeStateTreeV1.applyMutations(
            RuntimeStateTreeRootV1.EMPTY,
            c1.planMutations(RuntimeStateTreeRootV1.EMPTY, store),
            store,
        ).newRoot

        // Update p1 expiryMillis 100 -> null (expiryOrder 100 -> Long.MAX_VALUE), moving it after p2.
        val p1Moved = p1.copy(identity = p1.identity.copy(generation = Revision(2)), expiryMillis = null)
        val c2 = StockStateTreeCutCaptureV1(scope).apply { captureRecord(p1, p1Moved) }
        val root2 = RuntimeStateTreeV1.applyMutations(root1, c2.planMutations(root1, store), store).newRoot
        val query = StockQueryV2.Positions(sku, wh)
        RuntimeStockStateTreeProjectionV1.authenticateCompleteQuery(root2, query, listOf(p2, p1Moved), store)
    }

    private fun position(
        recordId: DomainId,
        skuId: DomainId,
        warehouseId: DomainId,
        expiryMillis: Long? = null,
        lotId: DomainId? = null,
        serialId: DomainId? = null,
        ownership: Int = 1,
        ownerId: DomainId? = null,
        generation: Long = 1L,
    ) = StockIndexRecordV2.Position(
        identity = StockIndexIdentityV2(
            AggregateKey(StockRelationalKindsV2.POSITION, recordId),
            Revision(generation),
            OperationId(id(900).value),
            digest('a'),
        ),
        skuId = skuId,
        warehouseId = warehouseId,
        ownership = ownership,
        ownerId = ownerId,
        custody = 1,
        lotId = lotId,
        serialId = serialId,
        expiryMillis = expiryMillis,
    )

    private fun reservation(
        recordId: DomainId,
        orderId: DomainId,
        collectionId: DomainId,
        status: Int,
        expiresAtMillis: Long? = null,
        generation: Long = 1L,
    ) = StockIndexRecordV2.Reservation(
        identity = StockIndexIdentityV2(
            AggregateKey(StockRelationalKindsV2.RESERVATION, recordId),
            Revision(generation),
            OperationId(id(901).value),
            digest('b'),
        ),
        orderId = orderId,
        collectionId = collectionId,
        originalActorId = id(902),
        status = status,
        exposure = 1,
        expiresAtMillis = expiresAtMillis,
    )

    private fun allocation(
        recordId: DomainId,
        reservationId: DomainId,
        lineId: DomainId,
        positionId: DomainId,
        generation: Long = 1L,
    ) = StockIndexRecordV2.Allocation(
        identity = StockIndexIdentityV2(
            AggregateKey(StockRelationalKindsV2.ALLOCATION, recordId),
            Revision(generation),
            OperationId(id(903).value),
            digest('c'),
        ),
        reservationId = reservationId,
        allocationId = recordId,
        lineId = lineId,
        positionId = positionId,
        holdReason = 0,
    )

    private fun hold(
        recordId: DomainId,
        reservationId: DomainId,
        positionId: DomainId?,
        holdReason: Int,
        generation: Long = 1L,
    ) = StockIndexRecordV2.Allocation(
        identity = StockIndexIdentityV2(
            AggregateKey(StockRelationalKindsV2.HOLD, recordId),
            Revision(generation),
            OperationId(id(904).value),
            digest('d'),
        ),
        reservationId = reservationId,
        allocationId = null,
        lineId = null,
        positionId = positionId,
        holdReason = holdReason,
    )

    private fun id(value: Int): DomainId =
        DomainId("00000000-0000-4000-8000-${value.toString().padStart(12, '0')}")

    private fun digest(ch: Char): PayloadDigest = PayloadDigest(ch.toString().repeat(64))
}
