package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

/**
 * Three-way authenticated holder status for a `STOCK_ALLOCATION` / `HOLD` row's owning
 * reservation at one cut.
 *
 * Callers MUST distinguish [Absent] (orphan — fail closed) from [Inactive] (present
 * reservation whose [StockIndexRecordV2.Reservation.retainsStockClaim] is `false`) and
 * [Active] (present reservation retaining stock claim).
 */
internal sealed interface ReservationClaimStateV1 {
    data object Absent : ReservationClaimStateV1
    data class Inactive(val reservation: StockIndexRecordV2.Reservation) : ReservationClaimStateV1
    data class Active(val reservation: StockIndexRecordV2.Reservation) : ReservationClaimStateV1

    val reservationOrNull: StockIndexRecordV2.Reservation?
        get() = when (this) {
            Absent -> null
            is Inactive -> reservation
            is Active -> reservation
        }

    companion object {
        fun of(reservation: StockIndexRecordV2.Reservation?): ReservationClaimStateV1 = when {
            reservation == null -> Absent
            reservation.retainsStockClaim -> Active(reservation)
            else -> Inactive(reservation)
        }
    }
}

/** One exact derived StateTree entry exposed for a single supported stock selector group. */
internal data class StockStateTreeProjectedEntryV1(
    val query: StockQueryV2,
    val key: RuntimeStateTreeKeyV1,
    val record: StockIndexRecordV2,
)

/** One authenticated tree page matching [StockRelationalDao.page] cursor semantics. */
internal data class StockStateTreePageV1(
    val records: List<StockIndexRecordV2>,
    val nextOrder: List<StockSqlScalar>?,
    val hasMore: Boolean,
    val scan: RuntimeStateTreeScanResultV1,
)

/**
 * Canonical ordered key/value and prefix projection of stock checkout selectors into
 * [RuntimeStateTreeV1] (POS #280).
 *
 * ## Supported query groups (matching [StockRelationalDao] bindings and [runtimeStockOrder])
 * - [StockQueryV2.Positions] (`STOCK_POSITIONS = 0x11`):
 *   `(skuId, warehouseId | expiryOrder: int64, lotId, serialId, recordId)`
 * - [StockQueryV2.ReservationMembers] (`STOCK_RESERVATION_MEMBERS = 0x16`):
 *   `(reservationId | recordKind, lineId, recordId)`
 * - [StockQueryV2.ReservingPositionMembers] (`STOCK_RESERVING_POSITION_MEMBERS = 0x15`):
 *   `(positionId | recordKind, recordId)` — populated ONLY for members with non-null
 *   `positionId` whose owning reservation is present with `retainsStockClaim == true`.
 * - [StockQueryV2.OrderReservations] (`STOCK_ORDER_RESERVATIONS = 0x18`):
 *   `(orderId | recordId)`
 * - [StockQueryV2.CollectionReservations] (`STOCK_COLLECTION_RESERVATIONS = 0x19`):
 *   `(collectionId | recordId)`
 * - [StockQueryV2.AllReservations] (`STOCK_ALL_RESERVATIONS = 0x17`):
 *   `(| recordId)` — also serves as the O(1) authenticated reservation holder point key so
 *   allocation transitions verify owner presence and `retainsStockClaim` without scanning
 *   unrelated rows.
 *
 * ## Atomic native-writer protocol (same cut, no independent cache)
 * 1. During one native frame (`RoomRuntimeHistoryFrame`), forward every captured stock index
 *    `before`/`after` [RuntimeHistoryRowViewV2] to a single frame-scoped
 *    [StockStateTreeCutCaptureV1]. Do NOT flush derived stock mutations mid-frame before all
 *    captures in the frame have been collected and `stockChanges.requireComplete()` has passed,
 *    because a reservation status transition and its allocation writes may appear at arbitrary
 *    capture ordinals within the same commit.
 * 2. Call [StockStateTreeCutCaptureV1.planMutations] once against `parentRoot` and the frame's
 *    [RuntimeStateTreeNodeStoreV1]:
 *    - **Positions**: emit exact `Put.insert` / `Put.update` / `Delete.of` (or `Delete.of` +
 *      `Put.insert` when sort coordinates such as `expiryOrder`/`lotId`/`serialId` change).
 *    - **Reservations**: emit direct updates for `AllReservations`, `OrderReservations`, and
 *      `CollectionReservations`. Only when an existing reservation flips `retainsStockClaim`
 *      (`true <-> false`) or is deleted does the planner scan ONLY that single reservation's
 *      authenticated `STOCK_RESERVATION_MEMBERS(reservationId)` prefix in `parentRoot`
 *      (bounded by [MAX_RESERVATION_MEMBERS_PER_TRANSITION], avoiding any scan of unrelated
 *      reservations or positions). Untouched positioned members receive `Delete.of` (on
 *      `true -> false`) or `Put.insert` (on `false -> true`); members also touched in the same
 *      frame are skipped here and reconciled once under step 3. Deleting a reservation with any
 *      surviving member fails closed.
 *    - **Allocations / Holds**: emit `ReservationMembers` transitions. For
 *      `ReservingPositionMembers`, resolve BEFORE and AFTER owner state from the frame's net
 *      reservation changes or a single O(1) point lookup at `STOCK_ALL_RESERVATIONS(resId)` in
 *      `parentRoot` (never scanning unrelated rows). An [ReservationClaimStateV1.Absent] owner
 *      for any non-null BEFORE or AFTER allocation fails closed, strictly distinguishing an
 *      orphan from a valid [ReservationClaimStateV1.Inactive] reservation.
 * 3. Every emitted [RuntimeStateTreeMutationV1] carries its exact `expectedBefore` value or
 *    absence so [RuntimeStateTreeV1.applyMutations] authenticates every touched path against
 *    `parentRoot` atomically in the same SQLite transaction before writing new nodes or
 *    deleting obsoleted nodes.
 *
 * This file defines pure mapping, planning, and verification helpers only; it does not
 * activate any current-read optimization path.
 */
internal object RuntimeStockStateTreeProjectionV1 {
    const val FORMAT: Int = 1
    const val MAX_RECORD_VALUE_BYTES: Int = 1_024
    const val MAX_RESERVATION_MEMBERS_PER_TRANSITION: Int = 16_384

    private const val RECORD_DOMAIN: String = "ukkera.runtime-state-tree/stock-index-record/v1"
    private const val VARIANT_POSITION: Int = 1
    private const val VARIANT_ALLOCATION: Int = 2
    private const val VARIANT_RESERVATION: Int = 3
    private const val VARIANT_VALUE: Int = 4

    val PROFILE: PayloadDigest =
        sha256("ukkera.runtime-state-tree/stock-selector-projection/v2".encodeToByteArray())

    val projectedTables: Set<RuntimeHistoryTableV2> = setOf(
        RuntimeHistoryTableV2.STOCK_POSITION,
        RuntimeHistoryTableV2.STOCK_ALLOCATION,
        RuntimeHistoryTableV2.STOCK_RESERVATION,
        RuntimeHistoryTableV2.STOCK_VALUE,
    )

    fun isProjectedTable(table: RuntimeHistoryTableV2): Boolean = table in projectedTables

    fun supports(query: StockQueryV2): Boolean = when (query) {
        is StockQueryV2.Positions,
        is StockQueryV2.SkuPositions,
        is StockQueryV2.IssueValues,
        is StockQueryV2.ReservationMembers,
        is StockQueryV2.ReservingPositionMembers,
        is StockQueryV2.OrderReservations,
        is StockQueryV2.CollectionReservations,
        StockQueryV2.AllReservations,
        -> true
        else -> false
    }

    fun namespaceOf(query: StockQueryV2): Int = when (query) {
        is StockQueryV2.Positions -> RuntimeStateTreeNamespaceV1.STOCK_POSITIONS
        is StockQueryV2.SkuPositions -> RuntimeStateTreeNamespaceV1.STOCK_SKU_POSITIONS
        is StockQueryV2.IssueValues -> RuntimeStateTreeNamespaceV1.STOCK_ISSUE_VALUES
        is StockQueryV2.ReservationMembers -> RuntimeStateTreeNamespaceV1.STOCK_RESERVATION_MEMBERS
        is StockQueryV2.ReservingPositionMembers -> RuntimeStateTreeNamespaceV1.STOCK_RESERVING_POSITION_MEMBERS
        is StockQueryV2.OrderReservations -> RuntimeStateTreeNamespaceV1.STOCK_ORDER_RESERVATIONS
        is StockQueryV2.CollectionReservations -> RuntimeStateTreeNamespaceV1.STOCK_COLLECTION_RESERVATIONS
        StockQueryV2.AllReservations -> RuntimeStateTreeNamespaceV1.STOCK_ALL_RESERVATIONS
        else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
    }

    /** Authoritative O(1) point key for a reservation in [RuntimeStateTreeNamespaceV1.STOCK_ALL_RESERVATIONS]. */
    fun reservationOwnerKey(reservationId: DomainId): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.STOCK_ALL_RESERVATIONS) {
            text(reservationId.value)
        }

    /** Canonical prefix matching all keys belonging to [query]'s bound coordinate group. */
    fun queryPrefix(query: StockQueryV2): RuntimeStateTreePrefixV1 =
        RuntimeStateTreeKeyEncoderV1.tuplePrefix(namespaceOf(query)) {
            appendQueryBinding(query)
        }

    /**
     * Exact ordered StateTree key for [record] under [query], reusing [runtimeStockOrder]
     * (and its coordinate check) so key order matches [StockRelationalDao] byte-for-byte.
     */
    fun entryKey(query: StockQueryV2, record: StockIndexRecordV2): RuntimeStateTreeKeyV1 {
        historyShapeV2(supports(query))
        return cursorKey(query, runtimeStockOrder(query, record))
    }

    /** Exact StateTree key corresponding to a [StockRelationalDao] / [StockPageCursor] order tuple. */
    fun cursorKey(query: StockQueryV2, order: List<StockSqlScalar>): RuntimeStateTreeKeyV1 {
        validateOrderTuple(query, order)
        return RuntimeStateTreeKeyEncoderV1.key(namespaceOf(query)) {
            appendQueryBinding(query)
            appendOrderScalars(order)
        }
    }

    /**
     * Exact half-open tree range `[prefix, nextPrefix)` or `(cursorKey, nextPrefix)` matching
     * [StockRelationalDao.page] at pagination boundaries.
     */
    fun pageRange(query: StockQueryV2, afterOrder: List<StockSqlScalar>? = null): RuntimeStateTreeRangeV1 {
        val prefix = queryPrefix(query)
        return if (afterOrder == null) prefix.toRange() else prefix.toRangeAfter(cursorKey(query, afterOrder))
    }

    fun pageRange(query: StockQueryV2, after: StockPageCursor?): RuntimeStateTreeRangeV1 {
        if (after != null) historyShapeV2(after.query == query)
        return pageRange(query, after?.order)
    }

    /**
     * Canonical binary encoding of [record], committing to full [StockIndexIdentityV2]
     * (`recordKind`, `recordId`, `aggregateGeneration`, `producerOperationId`, `payloadHash`)
     * and every typed field selected by stock index queries.
     */
    fun encodeValue(record: StockIndexRecordV2): ByteArray {
        val out = HistoryBinaryWriterV2(MAX_RECORD_VALUE_BYTES)
        return try {
            out.text(RECORD_DOMAIN, 64)
            out.int(FORMAT)
            val identity = record.identity
            val variant = when (record) {
                is StockIndexRecordV2.Position -> VARIANT_POSITION
                is StockIndexRecordV2.Allocation -> VARIANT_ALLOCATION
                is StockIndexRecordV2.Reservation -> VARIANT_RESERVATION
                is StockIndexRecordV2.Value -> VARIANT_VALUE
            }
            out.byte(variant)
            out.text(identity.key.kind, 96)
            out.id(identity.key.id)
            out.long(identity.generation.value)
            out.text(identity.producerOperationId.value, 36)
            out.digest(identity.payloadHash)
            when (record) {
                is StockIndexRecordV2.Position -> {
                    out.id(record.skuId)
                    out.id(record.warehouseId)
                    out.int(record.ownership)
                    out.optionalId(record.ownerId)
                    out.int(record.custody)
                    out.optionalId(record.lotId)
                    out.optionalId(record.serialId)
                    out.optionalLong(record.expiryMillis)
                    out.long(record.expiryOrder)
                }
                is StockIndexRecordV2.Allocation -> {
                    out.id(record.reservationId)
                    out.optionalId(record.allocationId)
                    out.optionalId(record.lineId)
                    out.optionalId(record.positionId)
                    out.int(record.holdReason)
                }
                is StockIndexRecordV2.Reservation -> {
                    out.id(record.orderId)
                    out.id(record.collectionId)
                    out.id(record.originalActorId)
                    out.int(record.status)
                    out.int(record.exposure)
                    out.optionalLong(record.expiresAtMillis)
                }
                is StockIndexRecordV2.Value -> {
                    out.id(record.poolId)
                    out.id(record.sourceId)
                    out.optionalId(record.parentEventId)
                    out.optionalId(record.issueId)
                    out.optionalId(record.allocationId)
                    out.optionalId(record.linkedPoolId)
                    out.long(record.eventOrdinal)
                }
            }
            out.finish()
        } finally {
            out.clear()
        }
    }

    /** Decode and strictly validate one canonical [StockIndexRecordV2] leaf value. */
    fun decodeValue(bytes: ByteArray): StockIndexRecordV2 {
        val input = HistoryBinaryReaderV2(bytes, MAX_RECORD_VALUE_BYTES)
        return try {
            historyShapeV2(input.text(64) == RECORD_DOMAIN && input.int() == FORMAT)
            val variant = input.byte()
            val kind = input.text(96)
            requireProtocolName(kind)
            historyShapeV2(kind in StockRelationalKindsV2.indexed)
            val id = input.id()
            val generation = input.long()
            historyShapeV2(generation >= 1L)
            val producerOperationId = OperationId(input.id().value)
            val payloadHash = input.digest()
            val identity = StockIndexIdentityV2(AggregateKey(kind, id), Revision(generation), producerOperationId, payloadHash)
            val record: StockIndexRecordV2 = try {
                when (variant) {
                    VARIANT_POSITION -> {
                        val skuId = input.id()
                        val warehouseId = input.id()
                        val ownership = input.int()
                        val ownerId = input.optionalId()
                        val custody = input.int()
                        val lotId = input.optionalId()
                        val serialId = input.optionalId()
                        val expiryMillis = input.optionalLong()
                        val expiryOrder = input.long()
                        StockIndexRecordV2.Position(
                            identity = identity,
                            skuId = skuId,
                            warehouseId = warehouseId,
                            ownership = ownership,
                            ownerId = ownerId,
                            custody = custody,
                            lotId = lotId,
                            serialId = serialId,
                            expiryMillis = expiryMillis,
                        ).also { historyShapeV2(it.expiryOrder == expiryOrder) }
                    }
                    VARIANT_ALLOCATION -> StockIndexRecordV2.Allocation(
                        identity = identity,
                        reservationId = input.id(),
                        allocationId = input.optionalId(),
                        lineId = input.optionalId(),
                        positionId = input.optionalId(),
                        holdReason = input.int(),
                    )
                    VARIANT_RESERVATION -> StockIndexRecordV2.Reservation(
                        identity = identity,
                        orderId = input.id(),
                        collectionId = input.id(),
                        originalActorId = input.id(),
                        status = input.int(),
                        exposure = input.int(),
                        expiresAtMillis = input.optionalLong(),
                    )
                    VARIANT_VALUE -> StockIndexRecordV2.Value(
                        identity = identity,
                        poolId = input.id(),
                        sourceId = input.id(),
                        parentEventId = input.optionalId(),
                        issueId = input.optionalId(),
                        allocationId = input.optionalId(),
                        linkedPoolId = input.optionalId(),
                        eventOrdinal = input.long(),
                    )
                    else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                }
            } catch (rejected: RuntimeHistoryFormatRejectedV2) {
                throw rejected
            } catch (_: IllegalArgumentException) {
                throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            } catch (_: IllegalStateException) {
                throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            }
            input.end()
            record
        } finally {
            input.clear()
        }
    }

    /** Canonical SHA-256 commitment over all fields and aggregate identity of [record]. */
    fun recordDigest(record: StockIndexRecordV2): PayloadDigest {
        val encoded = encodeValue(record)
        return try {
            sha256(encoded)
        } finally {
            encoded.fill(0)
        }
    }

    /**
     * Decode one captured stock index row for [scope], returning `null` for non-projected tables.
     * Reuses [RuntimeHistoryRowViewV2.runtimeStockIndex] without any separate column parser.
     */
    fun decodeCapturedRow(scope: BranchScope, row: RuntimeHistoryRowViewV2): StockIndexRecordV2? {
        if (!isProjectedTable(row.table)) return null
        historyShapeV2(row.text("scope") == scope.storageKey())
        return row.runtimeStockIndex()
    }

    /**
     * Expose every exact derived per-query StateTree key for [record] with no cache state.
     *
     * For [StockIndexRecordV2.Allocation], [reservationOwner] MUST be supplied and MUST NOT be
     * [ReservationClaimStateV1.Absent]; [StockQueryV2.ReservingPositionMembers] is emitted only
     * when `record.positionId != null` and `reservationOwner` is [ReservationClaimStateV1.Active].
     */
    fun derivedEntries(
        record: StockIndexRecordV2,
        reservationOwner: ReservationClaimStateV1? = null,
    ): List<StockStateTreeProjectedEntryV1> = when (record) {
        is StockIndexRecordV2.Position -> {
            listOf(StockQueryV2.Positions(record.skuId, record.warehouseId), StockQueryV2.SkuPositions(record.skuId))
                .map { query -> StockStateTreeProjectedEntryV1(query, entryKey(query, record), record) }
        }
        is StockIndexRecordV2.Reservation -> {
            val allQuery = StockQueryV2.AllReservations
            val orderQuery = StockQueryV2.OrderReservations(record.orderId)
            val collectionQuery = StockQueryV2.CollectionReservations(record.collectionId)
            listOf(
                StockStateTreeProjectedEntryV1(allQuery, entryKey(allQuery, record), record),
                StockStateTreeProjectedEntryV1(orderQuery, entryKey(orderQuery, record), record),
                StockStateTreeProjectedEntryV1(collectionQuery, entryKey(collectionQuery, record), record),
            )
        }
        is StockIndexRecordV2.Allocation -> {
            val holder = reservationOwner?.reservationOrNull
            historyShapeV2(holder != null && holder.identity.key.id == record.reservationId)
            val membersQuery = StockQueryV2.ReservationMembers(record.reservationId)
            val membersEntry = StockStateTreeProjectedEntryV1(membersQuery, entryKey(membersQuery, record), record)
            val posId = record.positionId
            if (posId != null && reservationOwner is ReservationClaimStateV1.Active) {
                val reservingQuery = StockQueryV2.ReservingPositionMembers(posId)
                listOf(
                    membersEntry,
                    StockStateTreeProjectedEntryV1(reservingQuery, entryKey(reservingQuery, record), record),
                )
            } else {
                listOf(membersEntry)
            }
        }
        is StockIndexRecordV2.Value -> record.issueId?.let { issueId ->
            val query = StockQueryV2.IssueValues(issueId)
            listOf(StockStateTreeProjectedEntryV1(query, entryKey(query, record), record))
        }.orEmpty()
    }

    /**
     * Authenticate one reservation's presence and `retainsStockClaim` at [root] via a single
     * O(1) point lookup in `STOCK_ALL_RESERVATIONS`.
     */
    suspend fun resolveReservationOwner(
        root: RuntimeStateTreeRootV1,
        reservationId: DomainId,
        store: RuntimeStateTreeNodeStoreV1,
    ): ReservationClaimStateV1 = when (val result = readHistoryStatePoint(root, reservationOwnerKey(reservationId), store)) {
        RuntimeStateTreePointResultV1.Absent -> ReservationClaimStateV1.Absent
        is RuntimeStateTreePointResultV1.Present -> {
            val raw = result.entry.copyValue()
            val reservation = try {
                decodeValue(raw) as? StockIndexRecordV2.Reservation
                    ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            } finally {
                raw.fill(0)
            }
            historyShapeV2(reservation.identity.key.id == reservationId)
            ReservationClaimStateV1.of(reservation)
        }
    }

    /**
     * Read one authenticated page of [query] from [root] matching [StockRelationalDao.page]
     * ordering and cursor boundaries (`nextOrder` non-null iff `records.size == pageSize`).
     */
    suspend fun scanPage(
        root: RuntimeStateTreeRootV1,
        query: StockQueryV2,
        afterOrder: List<StockSqlScalar>?,
        store: RuntimeStateTreeNodeStoreV1,
        pageSize: Int = STOCK_SQL_PAGE_V2,
    ): StockStateTreePageV1 {
        historyShapeV2(supports(query) && pageSize in 1..STOCK_SQL_PAGE_V2)
        val range = pageRange(query, afterOrder)
        val records = ArrayList<StockIndexRecordV2>(minOf(pageSize, 16))
        val scan = RuntimeStateTreeV1.scanRange(
            root = root,
            range = range,
            limits = RuntimeStateTreeScanLimitsV1(maxEntries = pageSize, failIfTruncated = false),
            store = store,
        ) { entry ->
            val record = decodeAndVerifyEntry(query, entry)
            records.add(record)
        }
        val nextOrder = if (records.size == pageSize) runtimeStockOrder(query, records.last()) else null
        return StockStateTreePageV1(records, nextOrder, scan.hasMore, scan)
    }

    /**
     * Verify that one SQLite page (`actualRecords`, `actualHasNext`) matches the authenticated
     * StateTree at [root] 1-to-1 in exact order, values, and pagination EOF boundaries.
     *
     * Note on exact-multiple pages: [StockRelationalDao.page] emits a non-null cursor whenever
     * `records.size == pageSize` (SQLite `LIMIT pageSize` does not peek row `pageSize + 1`).
     * Accordingly, when `actualRecords.size < pageSize` (including the trailing empty page after
     * an exact-multiple page), both `actualHasNext` and `scan.hasMore` MUST be `false` (proving
     * complete EOF). When `actualRecords.size == pageSize`, `actualHasNext` MUST be `true` and
     * every item in the page must match 1-to-1; the follow-up page with that cursor proves EOF.
     */
    suspend fun authenticatePage(
        root: RuntimeStateTreeRootV1,
        query: StockQueryV2,
        afterOrder: List<StockSqlScalar>?,
        actualRecords: List<StockIndexRecordV2>,
        actualHasNext: Boolean,
        store: RuntimeStateTreeNodeStoreV1,
        pageSize: Int = STOCK_SQL_PAGE_V2,
    ): RuntimeStateTreeScanResultV1 {
        historyShapeV2(supports(query) && pageSize in 1..STOCK_SQL_PAGE_V2 && actualRecords.size <= pageSize)
        historyShapeV2((actualRecords.size == pageSize) == actualHasNext)
        val range = pageRange(query, afterOrder)
        var index = 0
        val scan = RuntimeStateTreeV1.scanRange(
            root = root,
            range = range,
            limits = RuntimeStateTreeScanLimitsV1(maxEntries = pageSize, failIfTruncated = false),
            store = store,
        ) { entry ->
            historyShapeV2(index < actualRecords.size)
            val expected = actualRecords[index]
            val decoded = decodeAndVerifyEntry(query, entry)
            historyShapeV2(decoded == expected)
            index++
        }
        historyShapeV2(index == actualRecords.size)
        if (!actualHasNext) historyShapeV2(!scan.hasMore)
        return scan
    }

    /** Verify a complete unpaginated query result against [root], failing closed if truncated. */
    suspend fun authenticateCompleteQuery(
        root: RuntimeStateTreeRootV1,
        query: StockQueryV2,
        actualRecords: List<StockIndexRecordV2>,
        store: RuntimeStateTreeNodeStoreV1,
        maxEntries: Int = MAX_RESERVATION_MEMBERS_PER_TRANSITION,
    ): RuntimeStateTreeScanResultV1 {
        historyShapeV2(supports(query) && maxEntries >= 1)
        var index = 0
        val scan = RuntimeStateTreeV1.scanRange(
            root = root,
            range = queryPrefix(query).toRange(),
            limits = RuntimeStateTreeScanLimitsV1(maxEntries = maxEntries, failIfTruncated = true),
            store = store,
        ) { entry ->
            historyShapeV2(index < actualRecords.size)
            val expected = actualRecords[index]
            val decoded = decodeAndVerifyEntry(query, entry)
            historyShapeV2(decoded == expected)
            index++
        }
        historyShapeV2(index == actualRecords.size && !scan.hasMore)
        return scan
    }

    internal fun decodeAndVerifyEntry(query: StockQueryV2, entry: RuntimeStateTreeEntryV1): StockIndexRecordV2 {
        val raw = entry.copyValue()
        val decoded = try {
            decodeValue(raw)
        } finally {
            raw.fill(0)
        }
        historyShapeV2(entry.key == entryKey(query, decoded))
        return decoded
    }

    private fun RuntimeStateTreeKeyBuilderV1.appendQueryBinding(query: StockQueryV2) {
        when (query) {
            is StockQueryV2.Positions -> {
                text(query.skuId.value)
                text(query.warehouseId.value)
            }
            is StockQueryV2.SkuPositions -> text(query.skuId.value)
            is StockQueryV2.IssueValues -> text(query.issueId.value)
            is StockQueryV2.ReservationMembers -> text(query.reservationId.value)
            is StockQueryV2.ReservingPositionMembers -> text(query.positionId.value)
            is StockQueryV2.OrderReservations -> text(query.orderId.value)
            is StockQueryV2.CollectionReservations -> text(query.collectionId.value)
            StockQueryV2.AllReservations -> Unit
            else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
    }

    private fun RuntimeStateTreeKeyBuilderV1.appendOrderScalars(order: List<StockSqlScalar>) {
        for (scalar in order) {
            when (scalar) {
                is StockSqlScalar.Number -> int64(scalar.value)
                is StockSqlScalar.Text -> text(scalar.value)
            }
        }
    }

    private fun validateOrderTuple(query: StockQueryV2, order: List<StockSqlScalar>) {
        fun requireUuid(scalar: StockSqlScalar) {
            val text = (scalar as? StockSqlScalar.Text)?.value
                ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            historyIdV2(text)
        }
        fun requireOptionalUuid(scalar: StockSqlScalar) {
            val text = (scalar as? StockSqlScalar.Text)?.value
                ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            if (text.isNotEmpty()) historyIdV2(text)
        }
        fun requireAllocationKind(scalar: StockSqlScalar): String {
            val kind = (scalar as? StockSqlScalar.Text)?.value
                ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            historyShapeV2(kind == StockRelationalKindsV2.ALLOCATION || kind == StockRelationalKindsV2.HOLD)
            return kind
        }
        when (query) {
            is StockQueryV2.Positions -> {
                historyShapeV2(order.size == 4)
                val expiryOrder = (order[0] as? StockSqlScalar.Number)?.value
                    ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                historyShapeV2(expiryOrder >= 0L)
                requireOptionalUuid(order[1])
                requireOptionalUuid(order[2])
                requireUuid(order[3])
            }
            is StockQueryV2.SkuPositions -> {
                historyShapeV2(order.size == 2)
                requireUuid(order[0])
                requireUuid(order[1])
            }
            is StockQueryV2.IssueValues -> {
                historyShapeV2(order.size == 3)
                requireOptionalUuid(order[0])
                val kind = (order[1] as? StockSqlScalar.Text)?.value
                historyShapeV2(kind in setOf(StockRelationalKindsV2.ISSUE_SLICE, StockRelationalKindsV2.VALUE_EVENT,
                    StockRelationalKindsV2.VALUE_SLICE, StockRelationalKindsV2.VALUE_TARGET, StockRelationalKindsV2.TRANSFER_EDGE))
                requireUuid(order[2])
            }
            is StockQueryV2.ReservationMembers -> {
                historyShapeV2(order.size == 3)
                val kind = requireAllocationKind(order[0])
                val lineId = (order[1] as? StockSqlScalar.Text)?.value
                    ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                if (kind == StockRelationalKindsV2.ALLOCATION) historyIdV2(lineId) else historyShapeV2(lineId.isEmpty())
                requireUuid(order[2])
            }
            is StockQueryV2.ReservingPositionMembers -> {
                historyShapeV2(order.size == 2)
                requireAllocationKind(order[0])
                requireUuid(order[1])
            }
            is StockQueryV2.OrderReservations,
            is StockQueryV2.CollectionReservations,
            StockQueryV2.AllReservations,
            -> {
                historyShapeV2(order.size == 1)
                requireUuid(order[0])
            }
            else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
    }

    private fun HistoryBinaryWriterV2.optionalId(value: DomainId?) {
        byte(if (value == null) 0 else 1)
        value?.let { id(it) }
    }

    private fun HistoryBinaryReaderV2.optionalId(): DomainId? = when (byte()) {
        0 -> null
        1 -> id()
        else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
    }
}

/**
 * Single-frame, cache-free capture mapper that collects net stock index row changes within
 * one native transaction frame and plans the complete, duplicate-free, expected-before-checked
 * [RuntimeStateTreeMutationV1] batch against `parentRoot`.
 *
 * Discard after [planMutations] returns; never retain across commits or reuse as a read cache.
 */
internal class StockStateTreeCutCaptureV1(private val scope: BranchScope) {
    private class NetChange<T : StockIndexRecordV2>(
        val before: T?,
        var after: T?,
        val firstInserted: T? = if (before == null) after else null,
    )

    private val positions = LinkedHashMap<AggregateKey, NetChange<StockIndexRecordV2.Position>>()
    private val values = LinkedHashMap<AggregateKey, NetChange<StockIndexRecordV2.Value>>()
    private val allocations = LinkedHashMap<AggregateKey, NetChange<StockIndexRecordV2.Allocation>>()
    private val reservations = LinkedHashMap<DomainId, NetChange<StockIndexRecordV2.Reservation>>()

    val isEmpty: Boolean
        get() = positions.isEmpty() && values.isEmpty() && allocations.isEmpty() && reservations.isEmpty()

    /** Capture one physical selector row transition before any derived view is applied. */
    fun capture(before: RuntimeHistoryRowViewV2?, after: RuntimeHistoryRowViewV2?) {
        val sample = after ?: before ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        if (!RuntimeStockStateTreeProjectionV1.isProjectedTable(sample.table)) {
            if (before != null && after != null) historyShapeV2(before.table == after.table)
            return
        }
        if (before != null && after != null) historyShapeV2(before.table == after.table)
        val beforeRecord = before?.let { RuntimeStockStateTreeProjectionV1.decodeCapturedRow(scope, it) }
        val afterRecord = after?.let { RuntimeStockStateTreeProjectionV1.decodeCapturedRow(scope, it) }
        captureRecord(beforeRecord, afterRecord)
    }

    /** Typed capture overload for unit checks and direct record transitions. */
    fun captureRecord(before: StockIndexRecordV2?, after: StockIndexRecordV2?) {
        historyShapeV2(before != null || after != null)
        if (before != null && after != null) {
            historyShapeV2(before.identity.key == after.identity.key && before::class == after::class)
        }
        when (val sample = after ?: before) {
            is StockIndexRecordV2.Position -> merge(positions, sample.identity.key, before as StockIndexRecordV2.Position?, after as StockIndexRecordV2.Position?)
            is StockIndexRecordV2.Allocation -> merge(allocations, sample.identity.key, before as StockIndexRecordV2.Allocation?, after as StockIndexRecordV2.Allocation?)
            is StockIndexRecordV2.Reservation -> merge(reservations, sample.identity.key.id, before as StockIndexRecordV2.Reservation?, after as StockIndexRecordV2.Reservation?)
            is StockIndexRecordV2.Value -> merge(values, sample.identity.key, before as StockIndexRecordV2.Value?, after as StockIndexRecordV2.Value?)
            null -> error("Stock index row missing")
        }
    }

    /**
     * Plan all derived stock StateTree mutations atomically against [parentRoot].
     *
     * Reads from [store] ONLY:
     * - One O(1) point lookup per untouched owning reservation referenced by a touched allocation.
     * - One bounded prefix scan over `STOCK_RESERVATION_MEMBERS(reservationId)` per reservation
     *   whose `retainsStockClaim` flipped or that was deleted.
     * Never scans unrelated reservations, positions, or estate rows.
     */
    suspend fun planMutations(
        parentRoot: RuntimeStateTreeRootV1,
        store: RuntimeStateTreeNodeStoreV1,
        maxMembersPerReservationFlip: Int = RuntimeStockStateTreeProjectionV1.MAX_RESERVATION_MEMBERS_PER_TRANSITION,
    ): List<RuntimeStateTreeMutationV1> {
        historyShapeV2(maxMembersPerReservationFlip >= 1)
        if (isEmpty) return emptyList()

        val planned = LinkedHashMap<RuntimeStateTreeKeyV1, RuntimeStateTreeMutationV1>()
        fun addMutation(mutation: RuntimeStateTreeMutationV1) {
            historyShapeV2(planned.put(mutation.key, mutation) == null)
        }

        fun emitTransition(
            beforeKey: RuntimeStateTreeKeyV1?,
            beforeValue: ByteArray?,
            afterKey: RuntimeStateTreeKeyV1?,
            afterValue: ByteArray?,
        ) {
            when {
                beforeKey == null && afterKey == null -> Unit
                beforeKey == null && afterKey != null ->
                    addMutation(RuntimeStateTreeMutationV1.Put.insert(afterKey, checkNotNull(afterValue)))
                beforeKey != null && afterKey == null ->
                    addMutation(RuntimeStateTreeMutationV1.Delete.of(beforeKey, checkNotNull(beforeValue)))
                beforeKey == afterKey ->
                    addMutation(
                        RuntimeStateTreeMutationV1.Put.update(
                            checkNotNull(afterKey),
                            checkNotNull(beforeValue),
                            checkNotNull(afterValue),
                        ),
                    )
                else -> {
                    addMutation(RuntimeStateTreeMutationV1.Delete.of(checkNotNull(beforeKey), checkNotNull(beforeValue)))
                    addMutation(RuntimeStateTreeMutationV1.Put.insert(checkNotNull(afterKey), checkNotNull(afterValue)))
                }
            }
        }

        // Position and issue ranges depend only on the selected row.
        suspend fun emitDirectChange(change: NetChange<out StockIndexRecordV2>) {
            val before = change.before
            val after = change.after
            if (before == null && after == null) {
                for (entry in RuntimeStockStateTreeProjectionV1.derivedEntries(checkNotNull(change.firstInserted))) {
                    historyShapeV2(readHistoryStatePoint(parentRoot, entry.key, store) == RuntimeStateTreePointResultV1.Absent)
                }
                return
            }
            val beforeEntries = before?.let { RuntimeStockStateTreeProjectionV1.derivedEntries(it) }.orEmpty().associateBy { it.query }
            val afterEntries = after?.let { RuntimeStockStateTreeProjectionV1.derivedEntries(it) }.orEmpty().associateBy { it.query }
            val beforeBytes = before?.let(RuntimeStockStateTreeProjectionV1::encodeValue)
            val afterBytes = after?.let(RuntimeStockStateTreeProjectionV1::encodeValue)
            try {
                for (query in beforeEntries.keys + afterEntries.keys) {
                    emitTransition(beforeEntries[query]?.key, beforeBytes, afterEntries[query]?.key, afterBytes)
                }
            } finally {
                beforeBytes?.fill(0)
                afterBytes?.fill(0)
            }
        }
        for (change in positions.values) emitDirectChange(change)
        for (change in values.values) emitDirectChange(change)

        // 2. Reservations (`STOCK_ALL_RESERVATIONS`, `STOCK_ORDER_RESERVATIONS`, `STOCK_COLLECTION_RESERVATIONS`)
        //    plus bounded same-reservation member propagation on `retainsStockClaim` flip or delete.
        for ((reservationId, change) in reservations) {
            val before = change.before
            val after = change.after
            if (before == null && after == null) {
                val transient = checkNotNull(change.firstInserted)
                for (entry in RuntimeStockStateTreeProjectionV1.derivedEntries(transient)) {
                    historyShapeV2(readHistoryStatePoint(parentRoot, entry.key, store) == RuntimeStateTreePointResultV1.Absent)
                }
                continue
            }
            val beforeBytes = before?.let(RuntimeStockStateTreeProjectionV1::encodeValue)
            val afterBytes = after?.let(RuntimeStockStateTreeProjectionV1::encodeValue)
            try {
                emitTransition(
                    before?.let { RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.AllReservations, it) },
                    beforeBytes,
                    after?.let { RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.AllReservations, it) },
                    afterBytes,
                )
                emitTransition(
                    before?.let { RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.OrderReservations(it.orderId), it) },
                    beforeBytes,
                    after?.let { RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.OrderReservations(it.orderId), it) },
                    afterBytes,
                )
                emitTransition(
                    before?.let { RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.CollectionReservations(it.collectionId), it) },
                    beforeBytes,
                    after?.let { RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.CollectionReservations(it.collectionId), it) },
                    afterBytes,
                )
            } finally {
                beforeBytes?.fill(0)
                afterBytes?.fill(0)
            }

            val wasActive = before?.retainsStockClaim == true
            val isActive = after?.retainsStockClaim == true
            if (before != null && (wasActive != isActive || after == null)) {
                val membersQuery = StockQueryV2.ReservationMembers(reservationId)
                RuntimeStateTreeV1.scanRange(
                    root = parentRoot,
                    range = RuntimeStockStateTreeProjectionV1.queryPrefix(membersQuery).toRange(),
                    limits = RuntimeStateTreeScanLimitsV1(
                        maxEntries = maxMembersPerReservationFlip,
                        failIfTruncated = true,
                    ),
                    store = store,
                ) { entry ->
                    val member = RuntimeStockStateTreeProjectionV1.decodeAndVerifyEntry(membersQuery, entry)
                        as? StockIndexRecordV2.Allocation
                        ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                    // Members modified in this same frame are reconciled once in step 3 below.
                    if (member.identity.key in allocations) return@scanRange
                    // Deleting a reservation while any allocation still points to it would create an orphan.
                    if (after == null) throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                    val posId = member.positionId ?: return@scanRange
                    val reservingKey = RuntimeStockStateTreeProjectionV1.entryKey(
                        StockQueryV2.ReservingPositionMembers(posId),
                        member,
                    )
                    val memberBytes = RuntimeStockStateTreeProjectionV1.encodeValue(member)
                    try {
                        if (wasActive && !isActive) {
                            addMutation(RuntimeStateTreeMutationV1.Delete.of(reservingKey, memberBytes))
                        } else if (!wasActive && isActive) {
                            addMutation(RuntimeStateTreeMutationV1.Put.insert(reservingKey, memberBytes))
                        }
                    } finally {
                        memberBytes.fill(0)
                    }
                }
            }
        }

        // 3. Allocations & Holds (`STOCK_RESERVATION_MEMBERS` and `STOCK_RESERVING_POSITION_MEMBERS`)
        //    Memoize untouched owner lookups strictly within this single planMutations call.
        val untouchedOwners = HashMap<DomainId, ReservationClaimStateV1>()
        suspend fun untouchedOwner(reservationId: DomainId): ReservationClaimStateV1 =
            untouchedOwners[reservationId] ?: RuntimeStockStateTreeProjectionV1
                .resolveReservationOwner(parentRoot, reservationId, store)
                .also { untouchedOwners[reservationId] = it }

        suspend fun ownerBefore(reservationId: DomainId): ReservationClaimStateV1 =
            reservations[reservationId]?.let { ReservationClaimStateV1.of(it.before) }
                ?: untouchedOwner(reservationId)

        suspend fun ownerAfter(reservationId: DomainId): ReservationClaimStateV1 =
            reservations[reservationId]?.let { ReservationClaimStateV1.of(it.after) }
                ?: untouchedOwner(reservationId)

        for (change in allocations.values) {
            val before = change.before
            val after = change.after
            if (before == null && after == null) {
                val transient = checkNotNull(change.firstInserted)
                val memberKey = RuntimeStockStateTreeProjectionV1.entryKey(
                    StockQueryV2.ReservationMembers(transient.reservationId),
                    transient,
                )
                historyShapeV2(readHistoryStatePoint(parentRoot, memberKey, store) == RuntimeStateTreePointResultV1.Absent)
                transient.positionId?.let { posId ->
                    val reservingKey = RuntimeStockStateTreeProjectionV1.entryKey(
                        StockQueryV2.ReservingPositionMembers(posId),
                        transient,
                    )
                    historyShapeV2(readHistoryStatePoint(parentRoot, reservingKey, store) == RuntimeStateTreePointResultV1.Absent)
                }
                continue
            }

            val beforeOwner = before?.let { ownerBefore(it.reservationId) }
            val afterOwner = after?.let { ownerAfter(it.reservationId) }
            // Fail closed on absent owner; inactive present owner is valid and excluded from ReservingPositionMembers.
            if (before != null) historyShapeV2(beforeOwner != null && beforeOwner !is ReservationClaimStateV1.Absent)
            if (after != null) historyShapeV2(afterOwner != null && afterOwner !is ReservationClaimStateV1.Absent)

            val beforeBytes = before?.let(RuntimeStockStateTreeProjectionV1::encodeValue)
            val afterBytes = after?.let(RuntimeStockStateTreeProjectionV1::encodeValue)
            try {
                emitTransition(
                    before?.let { RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.ReservationMembers(it.reservationId), it) },
                    beforeBytes,
                    after?.let { RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.ReservationMembers(it.reservationId), it) },
                    afterBytes,
                )
                val beforePosId = before?.positionId
                val afterPosId = after?.positionId
                val beforeReservingKey = if (before != null && beforePosId != null && beforeOwner is ReservationClaimStateV1.Active) {
                    RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.ReservingPositionMembers(beforePosId), before)
                } else null
                val afterReservingKey = if (after != null && afterPosId != null && afterOwner is ReservationClaimStateV1.Active) {
                    RuntimeStockStateTreeProjectionV1.entryKey(StockQueryV2.ReservingPositionMembers(afterPosId), after)
                } else null
                emitTransition(beforeReservingKey, beforeBytes, afterReservingKey, afterBytes)
            } finally {
                beforeBytes?.fill(0)
                afterBytes?.fill(0)
            }
        }

        return planned.values.sortedBy { it.key }
    }

    private fun <K, T : StockIndexRecordV2> merge(
        map: MutableMap<K, NetChange<T>>,
        key: K,
        before: T?,
        after: T?,
    ) {
        val existing = map[key]
        if (existing == null) {
            map[key] = NetChange(before, after)
        } else {
            historyShapeV2(existing.after == before)
            existing.after = after
        }
    }
}
