package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** DATA retained from one complete forward-only native traversal. Each fixed reusable
 * census is consumed and crossmatched in capture; its real boundary remains in the
 * transcript. Replay uses the same original session and completes the original checks. */
internal class RuntimeHistoryColdTranscript internal constructor(val records: RuntimeHistoryColdRecords) {
    val session: SelfOwnedNativeHistoryReadSession get() = records.session
    private val scope = session.original.record.allocation.coordinates.scope
    private var captured = false
    private var disposed = false
    private var count = 0L
    val itemCount: Long get() { historyShapeV2(captured && !disposed); return count }
    private val cursors = mutableSetOf<Cursor>()
    internal val indexData = RuntimeHistoryColdIndexStore(records, HOT_INDEX_MAX_BYTES, HOT_INDEX_HEADROOM_BYTES)
    // Keep AGGREGATE/CLAIM version locators separate from journal/operation/audit
    // locators so large business lineages do not force unrelated tables to spill.
    internal val aggregateIndexData = RuntimeHistoryColdIndexStore(
        records,
        AGGREGATE_INDEX_MAX_BYTES,
        AGGREGATE_INDEX_HEADROOM_BYTES,
    )
    // The independently matched command and event locators are small and hot.
    // A large version/stock census must not force those locators to disk.
    internal val directoryData = RuntimeHistoryColdIndexStore(records, HOT_INDEX_MAX_BYTES, HOT_INDEX_HEADROOM_BYTES)
    // First stock keys and their membership selectors are small compared with
    // all version locators. Keep them in a separate bounded index.
    internal val stockSelectorData = RuntimeHistoryColdIndexStore(records, STOCK_SELECTOR_MAX_BYTES, HOT_INDEX_HEADROOM_BYTES)
    internal val receiptIndexData = RuntimeHistoryColdIndexStore(records, HOT_INDEX_MAX_BYTES, HOT_INDEX_HEADROOM_BYTES)
    // Exact command match bytes do not evict the small, hot BEFORE locators.
    internal val matchedVersions = RuntimeHistoryColdIndexStore(records, MATCHED_VERSIONS_MAX_INDEX_BYTES)
    internal val reservationTimeline = RuntimeHistoryColdReservationTimeline(records.memory)
    private val joinedStreamedWriters = mutableMapOf<Long, RetainedCommandIdentityV2>()
    private val joinedOperations = ArrayList<JoinedOperation>(JOINED_WRITE_BATCH)
    private val pages = linkedMapOf<Long, PackedPage>()
    private var cachedBytes = 0L
    private var readingPage: PackedPage? = null
    private var loadingBatch: Set<Long>? = null
    internal var reclaimMatchedCache: ((Long) -> Long)? = null
    internal var matchedCacheBytes: (() -> Long)? = null
    // A long sequential traversal may evict large pages that contain rows
    // repeatedly selected by exact BEFORE/original references. Keep their small
    // canonical encodings separately inside the same read-cache budget.
    private val points = linkedMapOf<Long, PackedPoint>()
    private var pointBytes = 0L
    private var decodingPoint: PackedPoint? = null
    private class PageHint(val first: Long, val count: Int, val bytes: Int) {
        val afterLast: Long get() = first + count
    }
    private val pageHints = mutableListOf<PageHint>()
    private val firstJournalSequences = mutableMapOf<OperationId, Long>()
    private var completeJournalSequences = true

    init {
        records.memory.reclaimReadCache = { needed ->
            // Reclaim stale sequential pages first, then hot individual points and
            // matched-version payloads. Optional lookup indexes (joinedStreamedWriters,
            // firstJournalSequences) are preserved across speculative headroom checks
            // and only reclaimed by hard reserve() after settled idle originals retire.
            var released = evictPagesOnly(needed)
            if (needed > released) {
                released += evictPointsOnly(needed - released)
            }
            if (needed > released) {
                reclaimMatchedCache?.let { released += it(needed - released) }
            }
        }
        records.memory.reclaimOptionalLookups = { needed ->
            if (retainedOriginalReadProfileEnabled()) {
                reportRetainedOriginalReadProfile("POS_COLD_RECLAIM_OPT needed=$needed owned=${records.memory.retainedBytes} " +
                    "hints=${pageHints.size} jseq=${firstJournalSequences.size} writers=${joinedStreamedWriters.size} " +
                    "timeline=${reservationTimeline.retainedBytes}")
            }
            var released = clearJoinedStreamedWriters()
            if (needed > released && firstJournalSequences.isNotEmpty()) {
                val journalBytes = firstJournalSequences.size * JOURNAL_SEQUENCE_BYTES
                completeJournalSequences = false
                clearJournalSequences()
                released += journalBytes
            }
            if (needed > released && pageHints.isNotEmpty()) {
                val hintBytes = pageHints.size * PAGE_HINT_BYTES
                records.memory.release(hintBytes)
                pageHints.clear()
                released += hintBytes
            }
            if (needed > released && reservationTimeline.retainedBytes > 0L) {
                val timelineBytes = reservationTimeline.retainedBytes
                reservationTimeline.clear()
                released += timelineBytes
            }
        }
        records.memory.onCapacityRefusal = { requested ->
            val sumIdx = indexData.retainedBytes + aggregateIndexData.retainedBytes +
                directoryData.retainedBytes + stockSelectorData.retainedBytes +
                receiptIndexData.retainedBytes + matchedVersions.retainedBytes
            val mcache = matchedCacheBytes?.invoke() ?: 0L
            val opt = pageHints.size * PAGE_HINT_BYTES +
                firstJournalSequences.size * JOURNAL_SEQUENCE_BYTES +
                reservationTimeline.retainedBytes +
                joinedStreamedWriters.size * JOINED_STREAMED_WRITER_BYTES
            val summary = "POS_COLD_CAPACITY requested=$requested owned=${records.memory.retainedBytes} " +
                "sumIdx=$sumIdx idx=${indexData.retainedBytes} agg=${aggregateIndexData.retainedBytes} " +
                "dir=${directoryData.retainedBytes} stock=${stockSelectorData.retainedBytes} " +
                "rcpt=${receiptIndexData.retainedBytes} matched=${matchedVersions.retainedBytes} " +
                "pages=$cachedBytes points=$pointBytes mcache=$mcache opt=$opt " +
                "scanRet=${records.memory.scanRetainedBytes} scanTrav=${records.memory.scanTraversalBytes} " +
                "join=${records.memory.joinRetainedBytes} target=${records.memory.replayTargetBytes} " +
                "active=${records.memory.activeOriginalsCount()} idle=${records.memory.idleOriginalsCount()} " +
                "cmds=${records.memory.retainedCommands} vers=${records.memory.retainedVersions}"
            if (retainedOriginalReadProfileEnabled()) reportRetainedOriginalReadProfile(summary)
            else println(summary)
        }
    }

    /** Observe only actual, matched JOURNAL AFTER images from the native
     * lineage. Even if a later version removed the ID, its earlier image
     * still participates in an exact BEFORE absence check. */
    fun recordJournalSequence(operation: OperationId, sequence: Long) {
        historyShapeV2(!captured && !disposed && sequence > 0L)
        if (!completeJournalSequences) return
        val first = firstJournalSequences[operation]
        if (first != null) {
            if (sequence < first) firstJournalSequences[operation] = sequence
            return
        }
        if (firstJournalSequences.size == MAX_JOURNAL_OPERATIONS ||
            !records.memory.tryMakeRoom(JOURNAL_SEQUENCE_BYTES, OPTIONAL_CACHE_HEADROOM_BYTES)) {
            completeJournalSequences = false
            clearJournalSequences()
            return
        }
        records.memory.reserve(JOURNAL_SEQUENCE_BYTES)
        try { firstJournalSequences[operation] = sequence }
        catch (failure: Throwable) { records.memory.release(JOURNAL_SEQUENCE_BYTES); throw failure }
    }

    fun hasJournalOperationBefore(operation: OperationId, before: Long): Boolean? {
        historyShapeV2(captured && !disposed && before > 0L)
        if (!completeJournalSequences) return null
        val first = firstJournalSequences[operation] ?: return false
        return first < before
    }

    private fun clearJournalSequences() {
        records.memory.release(firstJournalSequences.size * JOURNAL_SEQUENCE_BYTES)
        firstJournalSequences.clear()
    }

    private suspend fun capture(dao: RuntimeHistoryDao, index: RuntimeHistoryColdIndex,
        profile: RuntimeHistoryColdProfile?,
        observeCensus: suspend (RuntimeHistoryReadItem, Long) -> Unit) {
        historyShapeV2(!captured && count == 0L)
        records.memory.reserve(CAPTURE_PAGE_RESERVATION)
        val page = CapturePage()
        var censusEnded = false
        index.flushCapturePage = { page.writePending() }
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                // Reserve before the native preflight, not after reading the row.
                var loopReservation = CAPTURE_RESERVATION
                if (loopReservation > RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes &&
                    !records.memory.tryMakeRoom(loopReservation, 0L)
                ) {
                    page.writePending()
                    if (loopReservation > RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes) {
                        index.reclaimCaptureMemory(loopReservation + CAPTURE_RECLAIM_HYSTERESIS_BYTES)
                    }
                }
                records.memory.reserve(loopReservation)
                try {
                    val item = dao.next() ?: break
                    try {
                        val next = historyAddV2(count, 1, RuntimeHistoryProfileV2.MAX_DATASET_BYTES)
                        if (item.metadata.pass == NativeHistoryReadPassV2.CENSUS) {
                            historyShapeV2(!censusEnded)
                            observeCensus(item, next)
                        } else censusEnded = true
                        val rowBytes = (item as? RuntimeHistoryReadItem.Row)
                            ?.let { RuntimeHistoryRowCodecV2.encode(it.row.physical) }
                        val actualSize = (item as? RuntimeHistoryReadItem.Plaintext)?.bytes?.size ?: rowBytes?.size ?: 0
                        val actualReservation = minOf(CAPTURE_RESERVATION, actualSize.toLong() * 2L + 65_536L)
                        if (actualReservation < loopReservation) {
                            records.memory.release(loopReservation - actualReservation)
                            loopReservation = actualReservation
                        }
                        try {
                            index.observeCapturedItem(item, next, rowBytes)
                            // Both replay paths already advance across these completely
                            // consumed census rows. Preserve their verified counts, digest
                            // crossmatch and logical positions without a second body copy.
                            val omitCensusBody = item.metadata.pass == NativeHistoryReadPassV2.CENSUS &&
                                item is RuntimeHistoryReadItem.Row && item.row.table.protectedTable == null &&
                                RuntimeHistoryColdReplay.reusesFixedCensus(item.row.table)
                            if (!omitCensusBody) {
                                val metadata = RuntimeHistoryColdMetadataCodec.encodeCaptured(item, scope)
                                try {
                                    page.append(next, metadata, (item as? RuntimeHistoryReadItem.Plaintext)?.bytes ?: rowBytes,
                                        item.metadata.pass in LINEAGE_PASSES)
                                    // Replay interleaves independently checked command pairs
                                    // and lineage images with a different native stream.
                                    // Retain small canonical rows within the same read budget.
                                    if (item.metadata.pass in POINT_PASSES && item is RuntimeHistoryReadItem.Row &&
                                        item.row.table.protectedTable == null) {
                                        rememberPoint(next, PackedEntry(metadata, checkNotNull(rowBytes)))
                                    }
                                } finally { metadata.fill(0) }
                            }
                        } finally { rowBytes?.fill(0) }
                        count = next
                        if (item.metadata.kind == NativeHistoryRowKindV2.PASS_END) {
                            item.metadata.table?.let { profile?.completed(RuntimeHistoryColdPhase.CAPTURE, item.metadata.pass, it) }
                        }
                    } finally { item.clear() }
                } finally { records.memory.release(loopReservation) }
            }
            page.finish()
        } finally {
            index.flushCapturePage = null
            page.clear()
            records.memory.release(CAPTURE_PAGE_RESERVATION)
        }
        // This is captured DATA EOF only. It is not semantic closure or native-close proof.
        captured = true
    }

    // Only the disposable DATA transcript is packed. Each row has the same metadata and
    // payload, and the real reader is still consumed in full, once, within its own loan.
    private class PendingPage(val first: Long, val count: Int, val bytes: ByteArray)

    private inner class CapturePage {
        private val output = HistoryBinaryWriterV2(PAGE_BYTES)
        private val pending = ArrayList<PendingPage>()
        private var pendingReservation = 0L
        private var first = 0L
        private var entries = 0
        private var size = 0
        private var lineagePage = false

        suspend fun append(position: Long, metadata: ByteArray, payload: ByteArray?, lineage: Boolean) {
            val bytes = 5 + metadata.size + (payload?.let { 4 + it.size } ?: 0)
            if (bytes > PAGE_BYTES) {
                // An individually supported large row keeps the original exact representation.
                flush()
                writePending()
                records.append(PARTITION, METADATA_KEY, position, 0, metadata)
                checkNotNull(payload)
                records.append(PARTITION, PAYLOAD_KEY, position, 0, payload)
                return
            }
            // Historical BEFORE and AFTER lookups select isolated images out of
            // key order. Keep those pages within one native chunk when possible.
            // Sequential passes still use the larger page.
            val limit = if (lineage) maxOf(bytes, LINEAGE_PAGE_BYTES) else PAGE_BYTES
            if (entries != 0 && (position != first + entries || entries == PAGE_ITEMS || lineage != lineagePage ||
                    bytes > limit - size)) flush()
            if (entries == 0) {
                first = position
                lineagePage = lineage
            }
            historyShapeV2(position == first + entries)
            output.bytes(metadata, RuntimeHistoryColdMetadataCodec.MAX_BYTES)
            output.byte(if (payload == null) 0 else 1)
            if (payload != null) output.bytes(payload, PAGE_BYTES)
            entries++
            size += bytes
        }

        private suspend fun flush() {
            if (entries == 0) return
            val reserved = size + PAGE_ENTRY_RESERVATION
            if (reserved > PAGE_WRITE_BATCH_BYTES - pendingReservation || pending.size == PAGE_WRITE_BATCH_RECORDS)
                writePending()
            records.memory.reserve(reserved)
            pendingReservation += reserved
            val packed = output.finish()
            try {
                historyShapeV2(packed.size == size)
                pending += PendingPage(first, entries, packed)
            } catch (failure: Throwable) { packed.fill(0); throw failure }
            entries = 0
            size = 0
        }

        suspend fun writePending() {
            if (pending.isEmpty()) return
            // Publish the same ordered immutable page entries in one native
            // scratch transaction and custody task. Partial publication is unusable.
            try {
                records.appendBatch(pending.map { page ->
                    SelfOwnedNativeHistoryDataEntry(PARTITION, PAGE_KEY, page.first, page.count, page.bytes)
                })
                for (page in pending) {
                    if (pageHints.size == MAX_PAGE_HINTS ||
                        !records.memory.tryMakeRoom(PAGE_HINT_BYTES, PAGE_HINT_HEADROOM_BYTES)) continue
                    historyShapeV2((pageHints.lastOrNull()?.afterLast ?: 0) <= page.first)
                    records.memory.reserve(PAGE_HINT_BYTES)
                    try { pageHints += PageHint(page.first, page.count, page.bytes.size) }
                    catch (failure: Throwable) { records.memory.release(PAGE_HINT_BYTES); throw failure }
                }
            }
            finally { clearPending() }
        }

        suspend fun finish() {
            flush()
            writePending()
        }

        private fun clearPending() {
            try {
                pending.forEach { it.bytes.fill(0) }
                pending.clear()
            } finally {
                records.memory.release(pendingReservation)
                pendingReservation = 0L
            }
        }

        fun clear() {
            try { clearPending() } finally { output.clear() }
        }
    }

    suspend fun openCursor(first: Long = 1, afterLast: Long = itemCount + 1): Cursor {
        historyShapeV2(captured && !disposed && first >= 1 && first <= afterLast && afterLast <= count + 1)
        historyCapacityV2(cursors.size < 64)
        return Cursor(first, afterLast).also { cursors += it }
    }

    inner class Cursor internal constructor(private var next: Long, private val end: Long) :
        RuntimeHistoryColdCursor<RuntimeHistoryReadItem> {
        private var current: Loan? = null
        private var closed = false
        val nextPosition: Long get() = next

        override suspend fun next(): RuntimeHistoryReadItem? {
            currentCoroutineContext().ensureActive()
            historyShapeV2(!closed && !disposed && captured)
            current?.close(); current = null
            if (next == end) return null
            val loan = read(next, cursorEnd = end)
            current = loan; next++
            return loan.item
        }

        override suspend fun close() {
            if (closed) return
            closed = true
            current?.close()
            current = null
            cursors.remove(this)
        }
    }

    private inner class Loan(val item: RuntimeHistoryReadItem, private val reservation: Long) {
        private var closed = false
        fun close() {
            if (closed) return
            closed = true
            try { item.clear() } finally { records.memory.release(reservation) }
        }
    }

    suspend fun <T> withItem(position: Long, use: suspend (RuntimeHistoryReadItem) -> T): T {
        val loan = read(position, retainPoint = true)
        return try { use(loan.item) } finally { loan.close() }
    }

    private class JoinedOperation(val sequence: Long, val bytes: ByteArray)

    /** Same-capture DATA from the fully joined chronological producer. A later
     * protected source still compares its independent native mutation and image. */
    fun retainJoinedStreamedWriter(sequence: Long, identity: RetainedCommandIdentityV2) {
        historyShapeV2(captured && !disposed && sequence > 1L)
        if (joinedStreamedWriters.size == MAX_JOINED_STREAMED_WRITERS ||
            !records.memory.tryMakeRoom(JOINED_STREAMED_WRITER_BYTES, 2L * 1024 * 1024)) return
        historyShapeV2(sequence !in joinedStreamedWriters)
        records.memory.reserve(JOINED_STREAMED_WRITER_BYTES)
        try { joinedStreamedWriters[sequence] = identity }
        catch (failure: Throwable) { records.memory.release(JOINED_STREAMED_WRITER_BYTES); throw failure }
    }

    /** Full writer proof comes only from the chronological join on this capture.
     * A transient page allocation may retire its fast lookup. The exact earlier
     * coordinates remain available in this capture's authenticated workspace. */
    suspend fun matchesJoinedStreamedWriter(sequence: Long, header: RuntimeHistoryEventHeaderV2,
        producer: StreamedProducerIdentityV2): Boolean {
        currentCoroutineContext().ensureActive()
        historyShapeV2(captured && !disposed && sequence > 1L && sequence < header.sequence &&
            header.scope == scope.storageKey())
        joinedStreamedWriters[sequence]?.let { value ->
            return value.producer == producer && value.scope == scope && value.assignmentId == header.assignmentId &&
                value.authorityEpoch.value == header.commandEpoch && value.sequence.value < header.commandSequence
        }
        val pending = joinedOperations.firstOrNull { it.sequence == sequence }
        if (pending != null) return matchesJoinedWriterRecord(pending.bytes, header, producer)
        return records.withExactPayload(SelfOwnedNativeHistoryDataPartition.COMMAND, JOINED,
            sequence, 0, JOINED_RECORD_BYTES) { bytes ->
            matchesJoinedWriterRecord(bytes, header, producer)
        } ?: false
    }

    private fun matchesJoinedWriterRecord(bytes: ByteArray, header: RuntimeHistoryEventHeaderV2,
        producer: StreamedProducerIdentityV2): Boolean =
        readJoinedOperation(bytes) { id, writer ->
            writer != null && writer.producer.operationId == id && writer.producer == producer &&
                writer.assignmentId == header.assignmentId && writer.epoch == header.commandEpoch &&
                writer.commandSequence < header.commandSequence
        }

    fun joinedOperationId(bytes: ByteArray): OperationId = readJoinedOperation(bytes) { id, _ -> id }

    private data class JoinedWriter(val producer: StreamedProducerIdentityV2,
        val assignmentId: DomainId, val epoch: Long, val commandSequence: Long)

    private inline fun <T> readJoinedOperation(bytes: ByteArray, use: (OperationId, JoinedWriter?) -> T): T {
        val input = HistoryBinaryReaderV2(bytes, JOINED_RECORD_BYTES)
        try {
            val id = OperationId(input.text(36))
            val writer = when (input.byte()) {
                0 -> null
                1 -> {
                    val actor = input.id()
                    val command = CommandKey(input.text(96), input.int())
                    val digest = input.digest()
                    JoinedWriter(StreamedProducerIdentityV2(id, command, actor, digest), input.id(),
                        input.long(), input.long()).also { historyShapeV2(it.epoch >= 0L && it.commandSequence >= 1L) }
                }
                else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            }
            input.end()
            return use(id, writer)
        } finally { input.clear() }
    }

    private fun clearJoinedStreamedWriters(): Long {
        val bytes = joinedStreamedWriters.size * JOINED_STREAMED_WRITER_BYTES
        joinedStreamedWriters.clear()
        records.memory.release(bytes)
        return bytes
    }

    suspend fun appendJoinedOperation(sequence: Long, operationId: OperationId, streamed: RetainedCommandIdentityV2?) {
        currentCoroutineContext().ensureActive()
        historyShapeV2(captured && !disposed && joinedOperations.size < JOINED_WRITE_BATCH &&
            (joinedOperations.lastOrNull()?.sequence ?: 0L) < sequence)
        records.memory.reserve(JOINED_ENTRY_RESERVATION)
        var bytes: ByteArray? = null
        try {
            val output = HistoryBinaryWriterV2(JOINED_RECORD_BYTES)
            try {
                output.text(operationId.value, 36)
                output.byte(if (streamed == null) 0 else 1)
                if (streamed != null) {
                    historyShapeV2(streamed.scope == scope && streamed.producer.operationId == operationId)
                    output.id(streamed.producer.originalActorId)
                    output.text(streamed.producer.command.name, 96)
                    output.int(streamed.producer.command.version)
                    output.digest(streamed.producer.semanticDigest)
                    output.id(streamed.assignmentId)
                    output.long(streamed.authorityEpoch.value)
                    output.long(streamed.sequence.value)
                }
                val encoded = output.finish().also { bytes = it }
                joinedOperations += JoinedOperation(sequence, encoded)
            } finally { output.clear() }
        } catch (failure: Throwable) {
            bytes?.fill(0)
            records.memory.release(JOINED_ENTRY_RESERVATION)
            throw failure
        }
        if (joinedOperations.size == JOINED_WRITE_BATCH) flushJoinedOperations()
    }

    suspend fun flushJoinedOperations() {
        if (joinedOperations.isEmpty()) return
        try {
            records.appendBatch(joinedOperations.map { operation ->
                SelfOwnedNativeHistoryDataEntry(SelfOwnedNativeHistoryDataPartition.COMMAND, JOINED,
                    operation.sequence, 0, operation.bytes)
            })
        } finally { clearJoinedOperations() }
    }

    suspend fun openJoinedOperations(): RuntimeHistoryColdRecords.Cursor {
        flushJoinedOperations()
        return records.openCursor(SelfOwnedNativeHistoryDataPartition.COMMAND, JOINED)
    }

    suspend fun visitJoinedOperations(fromSequence: Long, maximumRecords: Int,
        use: suspend (Long, OperationId) -> Unit) {
        historyShapeV2(captured && !disposed)
        flushJoinedOperations()
        records.visitOrderedRangePayloads(SelfOwnedNativeHistoryDataPartition.COMMAND, JOINED,
            fromSequence, 0, maximumRecords, JOINED_RECORD_BYTES, JOINED_READ_BATCH_BYTES) { seq, ord, bytes ->
            historyShapeV2(ord == 0)
            use(seq, joinedOperationId(bytes))
        }
    }

    private fun clearJoinedOperations() {
        joinedOperations.forEach { it.bytes.fill(0) }
        records.memory.release(JOINED_ENTRY_RESERVATION * joinedOperations.size)
        joinedOperations.clear()
    }

    private class PackedEntry(val metadata: ByteArray, val payload: ByteArray?) {
        fun clear() { metadata.fill(0); payload?.fill(0) }
    }

    private class PackedPoint(val entry: PackedEntry, val bytes: Long)

    private class PackedPage(val first: Long, private val entries: List<PackedEntry>, val bytes: Long) {
        fun contains(position: Long): Boolean = position >= first && position - first < entries.size
        fun entry(position: Long): PackedEntry = entries[(position - first).toInt()]
        fun clear() { entries.forEach(PackedEntry::clear) }
    }

    private fun evictPagesOnly(requiredBytes: Long): Long {
        var remaining = requiredBytes
        var released = 0L
        val protected = loadingBatch
        val iterator = pages.values.iterator()
        while (remaining > 0L && iterator.hasNext()) {
            val page = iterator.next()
            if (page !== readingPage && (protected == null || page.first !in protected)) {
                iterator.remove()
                page.clear()
                cachedBytes -= page.bytes
                remaining -= page.bytes
                released += page.bytes
                records.memory.release(page.bytes)
            }
        }
        return released
    }

    private fun evictPointsOnly(requiredBytes: Long): Long {
        var remaining = requiredBytes
        var released = 0L
        val indexed = points.values.iterator()
        while (remaining > 0L && indexed.hasNext()) {
            val point = indexed.next()
            if (point !== decodingPoint) {
                indexed.remove()
                retirePoint(point)
                remaining -= point.bytes
                released += point.bytes
            }
        }
        return released
    }

    private fun evictPages(requiredBytes: Long = Long.MAX_VALUE): Long {
        var remaining = requiredBytes
        var released = evictPagesOnly(remaining)
        remaining -= released
        if (remaining > 0L) released += evictPointsOnly(remaining)
        return released
    }

    private fun retirePoint(point: PackedPoint) {
        point.entry.clear()
        pointBytes -= point.bytes
        records.memory.release(point.bytes)
    }

    private fun rememberPoint(position: Long, entry: PackedEntry) {
        val bytes = entry.metadata.size.toLong() + (entry.payload?.size ?: 0) + 256L
        if (!shouldCacheColdPoint(captured, bytes, records.memory.retainedBytes)) {
            if (!captured || bytes > MAX_POINT_ENTRY_BYTES) return
            val freeBytes = RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes
            evictPagesOnly(bytes - freeBytes)
            if (!shouldCacheColdPoint(captured, bytes, records.memory.retainedBytes)) return
        }
        while (bytes > MAX_POINT_CACHE_BYTES - pointBytes) {
            val oldest = points.entries.first()
            points.remove(oldest.key)
            retirePoint(oldest.value)
        }
        val excess = cachedBytes + pointBytes + bytes - MAX_READ_CACHE_BYTES
        if (excess > 0) evictPages(excess)
        historyShapeV2(position !in points && cachedBytes + pointBytes + bytes <= MAX_READ_CACHE_BYTES)
        records.memory.reserve(bytes)
        var metadata: ByteArray? = null
        var payload: ByteArray? = null
        try {
            val encoded = entry.metadata.copyOf().also { metadata = it }
            payload = entry.payload?.copyOf()
            points[position] = PackedPoint(PackedEntry(encoded, payload), bytes)
            pointBytes += bytes
        } catch (failure: Throwable) {
            metadata?.fill(0)
            payload?.fill(0)
            records.memory.release(bytes)
            throw failure
        }
    }

    private fun cachedPage(position: Long): PackedPage? {
        val hintIdx = pageHintAt(position)
        val cached = if (hintIdx >= 0) {
            pages[pageHints[hintIdx].first]?.takeIf { it.contains(position) }
        } else {
            pages.values.firstOrNull { it.contains(position) }
        }
        if (cached != null) {
            pages.remove(cached.first)
            pages[cached.first] = cached
        }
        return cached
    }

    /** Read ahead selected exact positions within this original. Each consumer
     * still opens and checks its row. */
    suspend fun prefetchItems(positions: LongArray, size: Int) {
        currentCoroutineContext().ensureActive()
        historyShapeV2(captured && !disposed && readingPage == null && decodingPoint == null &&
            size in 1..minOf(positions.size, PAGE_PREFETCH_POSITIONS))
        val misses = LongArray(size)
        var missingCount = 0
        for (index in 0 until size) {
            val position = positions[index]
            historyShapeV2(position in 1..count)
            if (position in points) continue
            val page = cachedPage(position)
            if (page != null) retainPagePoint(position, page)
            else misses[missingCount++] = position
        }
        warmPages(misses, missingCount)
    }

    /** Read ahead contiguous pages for sequential random-access callers (such as
     * event-ordered journal/operation reads) when the target position is not yet cached. */
    suspend fun warmSequential(position: Long) {
        currentCoroutineContext().ensureActive()
        historyShapeV2(captured && !disposed && readingPage == null && decodingPoint == null && position in 1..count)
        if (position in points || cachedPage(position) != null) return
        warmCursor(position, count + 1L)
    }

    private fun pageHintAt(position: Long): Int {
        val index = pageHints.binarySearch { it.first.compareTo(position) }
        val floor = if (index < 0) -index - 2 else index
        return if (floor >= 0 && position < pageHints[floor].afterLast) floor else -1
    }

    private suspend fun warmCursor(position: Long, end: Long) {
        val start = pageHintAt(position)
        if (start < 0) return // Large standalone records and uncached hints use exact reads.
        // Bound read-ahead batch by actual remaining cold-memory headroom so visitFloorPayloads
        // + pageAt never over-commits RuntimeHistoryColdMemory.MAX_BYTES under large catalogs.
        val reserveGuard = 3L * PAGE_BYTES + 1024L * 1024L
        var reclaimable = cachedBytes + pointBytes + (matchedCacheBytes?.invoke() ?: 0L)
        var nonCacheBytes = maxOf(0L, records.memory.retainedBytes - reclaimable)
        var memoryHeadroom = RuntimeHistoryColdMemory.MAX_BYTES - nonCacheBytes - reserveGuard
        if (memoryHeadroom < 8L * PAGE_BYTES) {
            records.memory.tryReclaimIdleOriginals(8L * PAGE_BYTES + reserveGuard)
            reclaimable = cachedBytes + pointBytes + (matchedCacheBytes?.invoke() ?: 0L)
            nonCacheBytes = maxOf(0L, records.memory.retainedBytes - reclaimable)
            memoryHeadroom = RuntimeHistoryColdMemory.MAX_BYTES - nonCacheBytes - reserveGuard
        }
        if (memoryHeadroom < 2L * PAGE_BYTES) return
        val limit = SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT
        val hints = ArrayList<PageHint>()
        var nextPage = pageHints[start].first
        var availableBytes = minOf(SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES.toLong(), memoryHeadroom / 2L).toInt()
        var availableCache = minOf(MAX_PAGE_CACHE_BYTES, memoryHeadroom / 2L)
        for (index in start until minOf(start + limit, pageHints.size)) {
            val hint = pageHints[index]
            if (hint.first != nextPage) break
            if (hint.first !in pages) {
                val retained = retainedPageBytes(hint.bytes, hint.count)
                if (hint.bytes > availableBytes || retained > availableCache) break
                availableBytes -= hint.bytes
                availableCache -= retained
                hints += hint
            }
            nextPage = hint.afterLast
        }
        if (hints.size < 2) return
        val cuts = LongArray(hints.size) { hints[it].first + 1 }
        val sizes = IntArray(hints.size) { hints[it].bytes }
        val batchSet = HashSet<Long>(hints.size * 2)
        for (hint in hints) batchSet += hint.first
        loadingBatch = batchSet
        try {
            records.visitFloorPayloads(PARTITION, PAGE_KEY, cuts, sizes) { index, record ->
                val hint = hints[index]
                historyShapeV2(record != null && record.sequence == hint.first && record.ordinal == hint.count &&
                    record.bytes.size == hint.bytes)
                historyShapeV2(pageAt(hint.first, record) != null)
            }
        } finally { loadingBatch = null }
    }

    private suspend fun warmPages(positions: LongArray, size: Int) {
        if (size == 0) return
        // Several exact BEFORE and AFTER locators can address one authenticated page.
        // Pack the distinct pages by their captured sizes. Unknown hints keep the
        // original maximum allowance and exact floor lookup.
        val groups = linkedMapOf<Long, MutableList<Long>>()
        for (index in 0 until size) {
            val position = positions[index]
            val first = pageHints.getOrNull(pageHintAt(position))?.first ?: position
            groups.getOrPut(first) { mutableListOf() } += position
        }
        val pageStarts = groups.keys.toList()
        val hints = pageStarts.map { pageHints.getOrNull(pageHintAt(it)) }
        var offset = 0
        while (offset < pageStarts.size) {
            val reserveGuard = 3L * PAGE_BYTES + 1024L * 1024L
            var reclaimable = cachedBytes + pointBytes + (matchedCacheBytes?.invoke() ?: 0L)
            var nonCacheBytes = maxOf(0L, records.memory.retainedBytes - reclaimable)
            var memoryHeadroom = RuntimeHistoryColdMemory.MAX_BYTES - nonCacheBytes - reserveGuard
            if (memoryHeadroom < 8L * PAGE_BYTES) {
                records.memory.tryReclaimIdleOriginals(8L * PAGE_BYTES + reserveGuard)
                reclaimable = cachedBytes + pointBytes + (matchedCacheBytes?.invoke() ?: 0L)
                nonCacheBytes = maxOf(0L, records.memory.retainedBytes - reclaimable)
                memoryHeadroom = RuntimeHistoryColdMemory.MAX_BYTES - nonCacheBytes - reserveGuard
            }
            val batchBudget = minOf(
                SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES.toLong(),
                maxOf(PAGE_BYTES.toLong(), memoryHeadroom / 2L),
            ).toInt()
            val limit = minOf(pageStarts.size, offset + SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT)
            var end = offset
            var remaining = batchBudget
            while (end < limit) {
                val bytes = hints[end]?.bytes ?: PAGE_BYTES
                if (bytes > remaining && end > offset) break
                remaining -= bytes
                end++
                if (remaining <= 0) break
            }
            historyCapacityV2(end > offset)
            val cuts = LongArray(end - offset) { pageStarts[offset + it] + 1 }
            val sizes = IntArray(end - offset) { hints[offset + it]?.bytes ?: PAGE_BYTES }
            val batchSet = HashSet<Long>((end - offset) * 2)
            for (i in offset until end) batchSet += pageStarts[i]
            loadingBatch = batchSet
            try {
                records.visitFloorPayloads(PARTITION, PAGE_KEY, cuts, sizes) { index, record ->
                    val first = cuts[index] - 1
                    hints[offset + index]?.let { hint ->
                        historyShapeV2(record != null && record.sequence == hint.first && record.ordinal == hint.count &&
                            record.bytes.size == hint.bytes)
                    }
                    pageAt(first, record)?.let { page ->
                        for (position in groups.getValue(first)) {
                            historyShapeV2(page.contains(position))
                            if (position !in points) retainPagePoint(position, page)
                        }
                    }
                }
            } finally { loadingBatch = null }
            offset = end
        }
    }

    private fun retainPagePoint(position: Long, page: PackedPage) {
        readingPage = page
        try { rememberPoint(position, page.entry(position)) } finally { readingPage = null }
    }

    private suspend fun readPage(position: Long): PackedPage? {
        cachedPage(position)?.let { return it }
        if (captured && !disposed) {
            val needed = PAGE_BYTES * 3L
            if (RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes < needed) {
                ensurePostCaptureHeadroom(needed)
            }
        }
        return records.withFloorPayload(PARTITION, PAGE_KEY, position + 1, PAGE_BYTES) { pageAt(position, it) }
    }

    /** Losslessly release sealed hot-index memory into the owned encrypted workspace when
     * replay or current-FOOD pinning needs headroom inside MAX_BYTES. */
    suspend fun ensurePostCaptureHeadroom(requiredFreeBytes: Long) {
        if (!captured || disposed) return
        val freeNow = RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes
        if (freeNow >= requiredFreeBytes) return
        records.memory.reclaimReadCache?.invoke(requiredFreeBytes - freeNow)
        if (RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes >= requiredFreeBytes) return
        for (store in listOf(matchedVersions, receiptIndexData, stockSelectorData, indexData, directoryData, aggregateIndexData)) {
            if (RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes >= requiredFreeBytes) break
            store.spillSealed()
        }
    }

    private fun retainedPageBytes(bytes: Int, count: Int): Long = bytes + 96L * count + 512L

    private fun pageAt(position: Long, record: SelfOwnedNativeHistoryDataPayload?): PackedPage? {
        if (record == null) return null
        historyShapeV2(record.sequence in 1..position && record.ordinal in 1..PAGE_ITEMS &&
            record.ordinal - 1 <= count - record.sequence)
        if (position - record.sequence >= record.ordinal) return null
        cachedPage(position)?.let { page ->
            historyShapeV2(page.first == record.sequence)
            return page
        }
        historyCapacityV2(record.bytes.size in 1..PAGE_BYTES)
        val retained = retainedPageBytes(record.bytes.size, record.ordinal)
        val pageExcess = cachedBytes + retained - MAX_PAGE_CACHE_BYTES
        if (pageExcess > 0L) evictPagesOnly(pageExcess)
        val excess = cachedBytes + pointBytes + retained - MAX_READ_CACHE_BYTES
        if (excess > 0L) evictPages(excess)
        // Stored payload + entry overhead and the reader's temporary copy.
        val readerBytes = record.bytes.size.toLong()
        records.memory.reserve(retained + readerBytes)
        val entries = ArrayList<PackedEntry>(record.ordinal)
        var transferred = false
        try {
            val input = HistoryBinaryReaderV2(record.bytes, PAGE_BYTES)
            try {
                repeat(record.ordinal) {
                    val metadata = input.bytes(RuntimeHistoryColdMetadataCodec.MAX_BYTES)
                    try {
                        val payload = when (input.byte()) {
                            0 -> null
                            1 -> input.bytes(PAGE_BYTES)
                            else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                        }
                        entries.add(PackedEntry(metadata, payload))
                    } catch (failure: Throwable) { metadata.fill(0); throw failure }
                }
                input.end()
            } finally { input.clear() }
            historyShapeV2(record.sequence !in pages)
            val page = PackedPage(record.sequence, entries, retained)
            pages[record.sequence] = page
            cachedBytes += retained
            transferred = true
            return page
        } finally {
            records.memory.release(readerBytes)
            if (!transferred) {
                entries.forEach(PackedEntry::clear)
                records.memory.release(retained)
            }
        }
    }

    private suspend fun read(position: Long, retainPoint: Boolean = false, cursorEnd: Long? = null): Loan {
        currentCoroutineContext().ensureActive()
        historyShapeV2(captured && !disposed && position in 1..count && readingPage == null && decodingPoint == null)
        val point = points.remove(position)
        if (point != null) {
            points[position] = point
            decodingPoint = point
            try { return decodeEntry(point.entry) } finally { decodingPoint = null }
        }
        var page = cachedPage(position)
        if (page == null) {
            if (cursorEnd != null) warmCursor(position, cursorEnd)
            page = readPage(position)
        }
        if (page != null) {
            readingPage = page
            try {
                val entry = page.entry(position)
                if (retainPoint) rememberPoint(position, entry)
                return decodeEntry(entry)
            } finally { readingPage = null }
        }

        val meta = checkNotNull(records.exact(PARTITION, METADATA_KEY, position, 0))
        try {
            historyCapacityV2(meta.payloadBytes <= RuntimeHistoryColdMetadataCodec.MAX_BYTES)
            val payload = records.exact(PARTITION, PAYLOAD_KEY, position, 0)
            try {
                return decodedLoan(meta.payloadBytes.toLong(), payload?.payloadBytes) {
                    val value = records.withPayload(meta) { RuntimeHistoryColdMetadataCodec.decode(it, scope) }
                    if (payload == null) decode(value, null)
                    else records.withPayload(payload) { decode(value, it) }
                }
            } finally { payload?.clear() }
        } finally { meta.clear() }
    }

    private fun decodeEntry(entry: PackedEntry): Loan =
        decodedLoan(entry.metadata.size.toLong(), entry.payload?.size) {
            decode(RuntimeHistoryColdMetadataCodec.decode(entry.metadata, scope), entry.payload)
        }

    private inline fun decodedLoan(metadataBytes: Long, payloadBytes: Int?, body: () -> RuntimeHistoryReadItem): Loan {
        val reservation = metadataBytes * 4L + 4096L + (payloadBytes ?: 0) * 5L
        records.memory.reserve(reservation)
        return try { Loan(body(), reservation) }
        catch (failure: Throwable) { records.memory.release(reservation); throw failure }
    }

    private fun decode(value: RuntimeHistoryColdMetadataCodec.Decoded, bytes: ByteArray?): RuntimeHistoryReadItem {
        if (value.metadata.kind in BOUNDARIES) {
            historyShapeV2(bytes == null)
            return RuntimeHistoryReadItem.Boundary(value.metadata)
        }
        return decodeItem(value, checkNotNull(bytes))
    }

    private fun decodeItem(decoded: RuntimeHistoryColdMetadataCodec.Decoded, bytes: ByteArray): RuntimeHistoryReadItem {
        val m = decoded.metadata
        if (m.kind == NativeHistoryRowKindV2.PLAINTEXT) {
            historyShapeV2(m.cells.single().byteCount == bytes.size.toLong())
            checkNotNull(m.protectedBinding).requirePlaintextSize(bytes.size)
            return RuntimeHistoryReadItem.Plaintext(m, bytes.copyOf())
        }
        historyShapeV2(m.kind == NativeHistoryRowKindV2.PHYSICAL || m.kind == NativeHistoryRowKindV2.IMAGE)
        val row = RuntimeHistoryRowViewV2.fromEncoded(bytes, hashCanonicalImage = m.kind == NativeHistoryRowKindV2.IMAGE)
        val physical = row.physical
        return try {
            historyShapeV2(physical.table == m.table && physical.rowId == m.rowId)
            if (m.kind == NativeHistoryRowKindV2.IMAGE) historyShapeV2(decoded.encodedBytes == bytes.size.toLong())
            else {
                val cells = physical.cells
                historyShapeV2(RuntimeHistoryRowCodecV2.preflight(physical.table, m.cells) == decoded.encodedBytes &&
                    m.cells.size == cells.size)
                cells.forEachIndexed { index, cell ->
                    val actual = m.cells[index]
                    when (cell) {
                        NativeHistoryPhysicalCellV2.Null -> historyShapeV2(actual.type == RuntimeSqliteTypeV2.NULL)
                        is NativeHistoryPhysicalCellV2.Integer -> historyShapeV2(actual.type == RuntimeSqliteTypeV2.INTEGER &&
                            actual.integerValue == cell.value)
                        is NativeHistoryPhysicalCellV2.Text -> historyShapeV2(actual.type == RuntimeSqliteTypeV2.TEXT &&
                            actual.byteCount == cell.byteCount.toLong())
                        is NativeHistoryPhysicalCellV2.Blob -> historyShapeV2(actual.type == RuntimeSqliteTypeV2.BLOB &&
                            actual.byteCount == cell.byteCount.toLong())
                    }
                }
            }
            RuntimeHistoryReadItem.Row(m, row, decoded.encodedBytes)
        } catch (failure: Throwable) { row.clear(); throw failure }
    }

    suspend fun close(): Unit = withContext(NonCancellable) {
        if (disposed) return@withContext
        disposed = true
        var failure: Throwable? = null
        for (cursor in cursors.toList()) try { cursor.close() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        }
        records.memory.reclaimReadCache = null
        records.memory.reclaimOptionalLookups = null
        records.memory.onCapacityRefusal = null
        reclaimMatchedCache?.invoke(Long.MAX_VALUE)
        reclaimMatchedCache = null
        matchedCacheBytes = null
        loadingBatch = null
        reservationTimeline.clear()
        clearJoinedStreamedWriters()
        records.memory.release(pageHints.size * PAGE_HINT_BYTES)
        pageHints.clear()
        clearJournalSequences()
        try { evictPages() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        }
        try { clearJoinedOperations() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        }
        for (index in listOf(indexData, aggregateIndexData, directoryData, stockSelectorData, receiptIndexData, matchedVersions)) {
            try { index.close() } catch (caught: Throwable) {
                if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
            }
        }
        try { records.close() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        }
        failure?.let { throw it }
    }

    companion object {
        private val PARTITION = SelfOwnedNativeHistoryDataPartition.TRANSCRIPT
        private val PAGE_KEY = "page/v1".encodeToByteArray()
        private const val PAGE_ITEMS = 512
        private const val PAGE_BYTES = 512 * 1024
        private const val LINEAGE_PAGE_BYTES = SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES
        const val PAGE_READ_BATCH = SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES / LINEAGE_PAGE_BYTES
        const val PAGE_PREFETCH_POSITIONS = SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT
        private const val MAX_PAGE_HINTS = 32_768
        private const val PAGE_HINT_BYTES = 64L
        private const val MAX_JOURNAL_OPERATIONS = 131_072
        private const val MAX_JOINED_STREAMED_WRITERS = 4_096
        private const val JOINED_STREAMED_WRITER_BYTES = 768L
        private const val JOURNAL_SEQUENCE_BYTES = 128L
        private const val PAGE_ENTRY_RESERVATION = 256L
        private const val PAGE_WRITE_BATCH_BYTES = 3L * 1024 * 1024
        private const val PAGE_WRITE_BATCH_RECORDS = 256
        private val LINEAGE_PASSES = setOf(NativeHistoryReadPassV2.LINEAGE, NativeHistoryReadPassV2.LINEAGE_EVENT,
            NativeHistoryReadPassV2.LINEAGE_EVENT_CHUNKS, NativeHistoryReadPassV2.LINEAGE_IMAGE,
            NativeHistoryReadPassV2.LINEAGE_TIP, NativeHistoryReadPassV2.LINEAGE_CURRENT)
        private val POINT_PASSES = setOf(NativeHistoryReadPassV2.LINEAGE_IMAGE, NativeHistoryReadPassV2.COMMANDS,
            NativeHistoryReadPassV2.COMMAND_OPERATION)
        private const val JOINED_WRITE_BATCH = 64
        private const val JOINED_RECORD_BYTES = 384
        private const val JOINED_READ_BATCH_BYTES = 256 * 1024
        private const val JOINED_ENTRY_RESERVATION = 256L + JOINED_RECORD_BYTES * 2L
        private val JOINED = "joined/v2".encodeToByteArray()
        private const val CAPTURE_PAGE_RESERVATION = 3L * PAGE_BYTES
        private const val AGGREGATE_INDEX_MAX_BYTES = 14L * 1024 * 1024
        private const val AGGREGATE_INDEX_HEADROOM_BYTES = 32L * 1024 * 1024
        private const val STOCK_SELECTOR_MAX_BYTES = 8L * 1024 * 1024
        private const val HOT_INDEX_MAX_BYTES = 4L * 1024 * 1024
        private const val HOT_INDEX_HEADROOM_BYTES = 16L * 1024 * 1024
        private const val MATCHED_VERSIONS_MAX_INDEX_BYTES = 8L * 1024 * 1024
        private const val OPTIONAL_CACHE_HEADROOM_BYTES = 8L * 1024 * 1024
        private const val PAGE_HINT_HEADROOM_BYTES = 1L * 1024 * 1024
        private const val MAX_READ_CACHE_BYTES = 36L * 1024 * 1024
        private const val MAX_PAGE_CACHE_BYTES = 16L * 1024 * 1024
        private const val MAX_POINT_CACHE_BYTES = 20L * 1024 * 1024
        // Include the 48 KiB journal fragment and its physical row framing.
        // The total budget above still bounds how many points can be retained.
        private const val MAX_POINT_ENTRY_BYTES = 64L * 1024
        private val METADATA_KEY = "metadata/v1".encodeToByteArray()
        private val PAYLOAD_KEY = "payload/v1".encodeToByteArray()
        private val BOUNDARIES = setOf(NativeHistoryRowKindV2.GROUP_END, NativeHistoryRowKindV2.PASS_END)
        private const val CAPTURE_RESERVATION = RuntimeHistoryProfileV2.MAX_ROW_BYTES * 5L
        internal const val CAPTURE_RECLAIM_HYSTERESIS_BYTES = 4L * 1024 * 1024
        internal const val CAPTURE_POINT_HEADROOM_BYTES = CAPTURE_RESERVATION + CAPTURE_RECLAIM_HYSTERESIS_BYTES

        internal fun shouldCacheColdPoint(
            captured: Boolean,
            entryBytes: Long,
            retainedBytes: Long,
            maxMemoryBytes: Long = RuntimeHistoryColdMemory.MAX_BYTES,
        ): Boolean {
            if (entryBytes <= 0L || entryBytes > MAX_POINT_ENTRY_BYTES) return false
            val headroom = if (!captured) CAPTURE_POINT_HEADROOM_BYTES else 0L
            return entryBytes <= maxMemoryBytes - headroom - retainedBytes
        }

        /** Called after the genuine native schema pass; consumes the remaining original
         * row traversal once. Failure disposes this scratch, never retries a native source. */
        suspend fun captureIndexed(session: SelfOwnedNativeHistoryReadSession,
            memory: RuntimeHistoryColdMemory,
            receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier?,
            profile: RuntimeHistoryColdProfile?,
            observeCensus: suspend (RuntimeHistoryReadItem, Long) -> Unit): Pair<RuntimeHistoryColdTranscript, RuntimeHistoryColdIndex> {
            val records = RuntimeHistoryColdRecords.open(session, memory, profile)
            val transcript = RuntimeHistoryColdTranscript(records)
            val index = RuntimeHistoryColdIndex(transcript, receiptClassifier)
            return try {
                profile?.reset()
                transcript.capture(RuntimeHistoryDao(session, profile), index, profile, observeCensus)
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_HISTORY_TRANSCRIPT_CAPTURED)
                index.finishCapture()
                if (retainedOriginalReadProfileEnabled()) {
                    reportRetainedOriginalReadProfile("POS_COLD_INDEX_SUMMARY owned=${memory.retainedBytes} " +
                        "idx=${transcript.indexData.isSpilled}/${transcript.indexData.retainedBytes} " +
                        "agg=${transcript.aggregateIndexData.isSpilled}/${transcript.aggregateIndexData.retainedBytes} " +
                        "dir=${transcript.directoryData.isSpilled}/${transcript.directoryData.retainedBytes} " +
                        "stock=${transcript.stockSelectorData.isSpilled}/${transcript.stockSelectorData.retainedBytes} " +
                        "rcpt=${transcript.receiptIndexData.isSpilled}/${transcript.receiptIndexData.retainedBytes} " +
                        "matched=${transcript.matchedVersions.isSpilled}/${transcript.matchedVersions.retainedBytes} " +
                        "hints=${transcript.pageHints.size} timeline=${transcript.reservationTimeline.retainedBytes}")
                }
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_HISTORY_INDEX_BUILT)
                transcript to index
            } catch (failure: Throwable) {
                index.clearPartialCapture()
                try { transcript.close() } catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
                throw failure
            }
        }
    }
}
