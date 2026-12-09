package com.ukkera.pos.database

import com.ukkera.pos.security.SelfOwnedNativeHistoryDataPartition
import com.ukkera.pos.security.SelfOwnedNativeHistoryDataRecord
import com.ukkera.pos.security.SelfOwnedNativeHistoryDataEntry
import com.ukkera.pos.security.SelfOwnedNativeHistoryWorkspace
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Derived DATA from the authenticated transcript. The index is populated once, then
 * read in place until the original read is closed. Larger indexes use the same ordered
 * keys in the owned workspace. Neither representation stores authority or a close token. */
internal class RuntimeHistoryColdIndexStore(
    private val records: RuntimeHistoryColdRecords,
    private val maxIndexBytes: Long = MAX_INDEX_BYTES,
    private val memoryHeadroomBytes: Long = MEMORY_HEADROOM_BYTES,
) {
    init {
        historyShapeV2(maxIndexBytes in 1L..RuntimeHistoryColdMemory.MAX_BYTES &&
            memoryHeadroomBytes in 0L..RuntimeHistoryColdMemory.MAX_BYTES)
    }
    private class Key(val partition: SelfOwnedNativeHistoryDataPartition, val bytes: ByteArray) {
        override fun equals(other: Any?): Boolean =
            other is Key && partition == other.partition && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = 31 * partition.hashCode() + bytes.contentHashCode()
    }

    private class Comparison(partition: SelfOwnedNativeHistoryDataPartition, private val key: ByteArray,
        sequence: Long, ordinal: Int, private val payload: ByteArray) {
        val entry = SelfOwnedNativeHistoryDataEntry(partition, key, sequence, ordinal, payload)
        fun clear() { key.fill(0); payload.fill(0) }
    }

    private val entries = mutableMapOf<Key, MutableList<Record>>()
    private var reservation = 0L
    private var pendingRecords = 0
    private var pendingBytes = 0L
    private val comparisons = mutableListOf<Comparison>()
    private var comparisonBytes = 0L
    private var comparisonReservation = 0L
    private var spilled = false
    private var sealed = false
    private var closed = false
    private var activeInMemoryCursors = 0
    internal var onSpillBufferPressure: (suspend (Long) -> Unit)? = null
    internal var onBeforeSpill: (suspend (Long, RuntimeHistoryColdIndexStore) -> Unit)? = null
    val isClosed: Boolean get() = closed
    val isSpilled: Boolean get() = spilled
    val retainedBytes: Long get() = reservation + comparisonReservation

    suspend fun flushSpilledBuffers() {
        if (closed || !spilled) return
        if (comparisons.isNotEmpty()) verifyComparisons()
        if (entries.isNotEmpty()) flushEntries()
    }

    suspend fun spillNow() {
        if (closed || sealed || spilled || entries.isEmpty()) return
        flushEntries()
        spilled = true
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_HISTORY_INDEX_SPILL_RETURNED)
    }

    /** Losslessly spill an already-sealed in-memory index to the encrypted workspace when
     * later replay or current-FOOD join phases need memory headroom and no in-memory cursor
     * is currently iterating over this store. */
    suspend fun spillSealed() {
        if (closed || !sealed || spilled || entries.isEmpty() || activeInMemoryCursors > 0) return
        active()
        flushEntries()
        spilled = true
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_HISTORY_INDEX_SPILL_RETURNED)
    }

    internal class Record private constructor(
        val sequence: Long,
        val ordinal: Int,
        internal val bytes: ByteArray?,
        internal val native: SelfOwnedNativeHistoryDataRecord?,
    ) {
        val payloadBytes: Int get() = bytes?.size ?: checkNotNull(native).payloadBytes
        fun clear() { native?.clear() }

        companion object {
            fun memory(sequence: Long, ordinal: Int, bytes: ByteArray) = Record(sequence, ordinal, bytes, null)
            fun native(record: SelfOwnedNativeHistoryDataRecord) = Record(record.sequence, record.ordinal, null, record)
            fun compare(record: Record, sequence: Long, ordinal: Int): Int =
                record.sequence.compareTo(sequence).takeIf { it != 0 } ?: record.ordinal.compareTo(ordinal)
        }
    }

    suspend fun append(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, bytes: ByteArray) {
        active()
        historyShapeV2(!sealed && sequence >= 0 && ordinal >= 0)
        historyCapacityV2(key.size <= SelfOwnedNativeHistoryWorkspace.MAX_KEY_BYTES &&
            bytes.size <= SelfOwnedNativeHistoryWorkspace.MAX_PAYLOAD_BYTES)
        val isNewKey = Key(partition, key) !in entries
        val cost = (if (isNewKey) NEW_KEY_OVERHEAD + key.size else 0L) + ENTRY_OVERHEAD + bytes.size
        if (!spilled) {
            // Account for collection entries and a retained copy of the key and payload,
            // while preserving mandatory capture/write-batch headroom inside MAX_BYTES.
            if (cost <= maxIndexBytes - reservation) {
                if (records.memory.tryMakeRoom(cost, memoryHeadroomBytes)) {
                    remember(partition, key, sequence, ordinal, bytes, cost)
                    return
                }
                // Reclaim transient capture stores and lower-priority spilled buffers before
                // permanently spilling a store that still fits within its own budget.
                onBeforeSpill?.invoke(memoryHeadroomBytes + cost + SPILL_RECLAIM_HYSTERESIS_BYTES, this)
                if (!spilled && cost <= maxIndexBytes - reservation &&
                    records.memory.tryMakeRoom(cost, memoryHeadroomBytes)) {
                    remember(partition, key, sequence, ordinal, bytes, cost)
                    return
                }
            }
            if (!spilled) {
                flushEntries()
                spilled = true
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_HISTORY_INDEX_SPILL_RETURNED)
            }
        }
        val byteCount = key.size.toLong() + bytes.size
        val spilledCost = (if (Key(partition, key) !in entries) NEW_KEY_OVERHEAD + key.size else 0L) + ENTRY_OVERHEAD + bytes.size
        if (pendingRecords == SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT ||
            pendingBytes + byteCount > SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES ||
            !records.memory.tryMakeRoom(spilledCost, SPILL_BUFFER_HEADROOM_BYTES)) {
            flushEntries()
            if (!records.memory.tryMakeRoom(spilledCost, SPILL_BUFFER_HEADROOM_BYTES)) {
                onSpillBufferPressure?.invoke(SPILL_BUFFER_HEADROOM_BYTES + spilledCost + SPILL_RECLAIM_HYSTERESIS_BYTES)
            }
        }
        if (byteCount > SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES) {
            records.append(partition, key, sequence, ordinal, bytes)
            return
        }
        val bufferedCost = (if (Key(partition, key) !in entries) NEW_KEY_OVERHEAD + key.size else 0L) + ENTRY_OVERHEAD + bytes.size
        remember(partition, key, sequence, ordinal, bytes, bufferedCost)
        pendingRecords++
        pendingBytes += byteCount
    }

    private fun remember(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, bytes: ByteArray, cost: Long) {
        val reference = Key(partition, key)
        val existing = entries[reference]
        val insertion = existing?.binarySearch { Record.compare(it, sequence, ordinal) } ?: -1
        historyShapeV2(insertion < 0)
        records.memory.reserve(cost)
        reservation += cost
        val bucket = existing ?: mutableListOf<Record>().also { entries[Key(partition, key.copyOf())] = it }
        bucket.add(-(insertion + 1), Record.memory(sequence, ordinal, bytes.copyOf()))
    }

    private suspend fun flushEntries() {
        // Before publication there are no cursors. A failed spill terminates the
        // scan, so a partially written native index never participates in replay.
        if (entries.isEmpty()) return
        val writes = ArrayList<SelfOwnedNativeHistoryDataEntry>()
        var bytes = 0L
        suspend fun flush() {
            if (writes.isEmpty()) return
            records.appendBatch(writes)
            writes.clear()
            bytes = 0
        }
        try {
            for ((key, bucket) in entries) for (entry in bucket) {
                val payload = checkNotNull(entry.bytes)
                val write = SelfOwnedNativeHistoryDataEntry(key.partition, key.bytes, entry.sequence, entry.ordinal, payload)
                if (writes.size == SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT ||
                    bytes + write.byteCount > SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES) flush()
                if (write.byteCount > SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
                    records.append(key.partition, key.bytes, entry.sequence, entry.ordinal, payload)
                else {
                    writes += write
                    bytes += write.byteCount
                }
            }
            flush()
            clearEntries()
        } catch (failure: Throwable) {
            close()
            throw failure
        } finally { writes.clear() }
    }

    suspend fun seal() {
        active()
        historyShapeV2(!sealed)
        if (spilled) flushEntries()
        verifyComparisons()
        sealed = true
    }

    /** Native census and lineage comparisons are DATA checks made during capture.
     * No replay may use the completed index until every deferred check passes. */
    suspend fun requireMatch(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, expected: ByteArray) {
        active()
        historyShapeV2(!sealed && sequence >= 0 && ordinal >= 0)
        historyCapacityV2(key.size <= SelfOwnedNativeHistoryWorkspace.MAX_KEY_BYTES &&
            expected.size <= SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES)
        if (!spilled) {
            val actual = exact(partition, key, sequence, ordinal)
            historyShapeV2(actual?.bytes?.contentEquals(expected) == true)
            return
        }
        val bytes = key.size.toLong() + expected.size
        val cost = bytes + INDEX_RECORD_OVERHEAD
        if (comparisons.size == SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT ||
            comparisonBytes + bytes > SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES ||
            !records.memory.tryMakeRoom(cost, SPILL_BUFFER_HEADROOM_BYTES)) {
            verifyComparisons()
            if (!records.memory.tryMakeRoom(cost, SPILL_BUFFER_HEADROOM_BYTES)) {
                onSpillBufferPressure?.invoke(SPILL_BUFFER_HEADROOM_BYTES + cost + SPILL_RECLAIM_HYSTERESIS_BYTES)
            }
        }
        records.memory.reserve(cost)
        try {
            val ownedKey = key.copyOf()
            val ownedPayload = try { expected.copyOf() } catch (failure: Throwable) { ownedKey.fill(0); throw failure }
            try { comparisons += Comparison(partition, ownedKey, sequence, ordinal, ownedPayload) }
            catch (failure: Throwable) { ownedKey.fill(0); ownedPayload.fill(0); throw failure }
            comparisonBytes += bytes
            comparisonReservation += cost
        } catch (failure: Throwable) { records.memory.release(cost); throw failure }
    }

    suspend fun verifyComparisons() {
        active()
        if (comparisons.isEmpty()) return
        try {
            flushEntries()
            historyShapeV2(records.matchesBatch(comparisons.map { it.entry }))
        } catch (failure: Throwable) {
            close()
            throw failure
        } finally { clearComparisons() }
    }

    suspend fun exact(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int): Record? {
        active()
        if (spilled) {
            flushBeforeLookup(partition, key)
            return records.exact(partition, key, sequence, ordinal)?.let(Record::native)
        }
        val bucket = entries[Key(partition, key)] ?: return null
        val index = bucket.binarySearch { Record.compare(it, sequence, ordinal) }
        return if (index >= 0) bucket[index] else null
    }

    suspend fun floor(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long): Record? {
        active()
        if (spilled) {
            flushBeforeLookup(partition, key)
            return records.floor(partition, key, beforeSequenceExclusive)?.let(Record::native)
        }
        val bucket = entries[Key(partition, key)] ?: return null
        val index = bucket.binarySearch { Record.compare(it, beforeSequenceExclusive, 0) }
        return bucket.getOrNull((if (index >= 0) index else -(index + 1)) - 1)
    }

    private suspend fun flushBeforeLookup(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray) {
        // A native lookup sees all pending writes for its exact key. Unrelated
        // derived keys can remain batched until they are requested or sealed.
        if (Key(partition, key) in entries) flushEntries()
    }

    suspend fun <T> withSmallPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int?, bytes: Int, use: suspend (ByteArray?) -> T): T {
        active()
        if (spilled) {
            flushBeforeLookup(partition, key)
            return records.withSmallPayload(partition, key, sequence, ordinal, bytes, use)
        }
        val record = if (ordinal == null) floor(partition, key, sequence) else exact(partition, key, sequence, ordinal)
        if (record == null) return use(null)
        historyShapeV2(record.payloadBytes == bytes)
        return withPayload(record, use)
    }

    suspend fun <T> withExactPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, maximumBytes: Int, use: suspend (ByteArray) -> T): T? {
        active()
        historyShapeV2(sealed)
        if (spilled) return records.withExactPayload(partition, key, sequence, ordinal, maximumBytes, use)
        val record = exact(partition, key, sequence, ordinal) ?: return null
        historyCapacityV2(record.payloadBytes in 1..maximumBytes)
        return withPayload(record, use)
    }

    suspend fun visitExactPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequences: LongArray, ordinals: IntArray, maximumBytes: Int, use: suspend (Int, ByteArray?) -> Unit) {
        active()
        historyShapeV2(sealed && sequences.size == ordinals.size)
        if (sequences.isEmpty()) return
        if (spilled) {
            records.visitExactPayloads(partition, key, sequences, ordinals, maximumBytes, use)
        } else {
            activeInMemoryCursors++
            try {
                for (index in sequences.indices) {
                    val record = exact(partition, key, sequences[index], ordinals[index])
                    if (record == null) {
                        use(index, null)
                    } else {
                        historyCapacityV2(record.payloadBytes in 1..maximumBytes)
                        withPayload(record) { use(index, it) }
                    }
                }
            } finally { activeInMemoryCursors-- }
        }
    }

    suspend fun <T> withFixedFloorPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        before: Long, bytes: Int, use: (Long, Int, ByteArray) -> T): T? {
        active()
        historyShapeV2(sealed)
        if (spilled) return records.withFloorPayload(partition, key, before, bytes) { record ->
            record?.let {
                historyShapeV2(it.bytes.size == bytes && it.sequence < before)
                use(it.sequence, it.ordinal, it.bytes)
            }
        }
        val record = floor(partition, key, before) ?: return null
        historyShapeV2(record.payloadBytes == bytes && record.sequence < before)
        return withPayload(record) { use(record.sequence, record.ordinal, it) }
    }

    suspend fun visitFixedKeyFloors(partition: SelfOwnedNativeHistoryDataPartition, keys: List<ByteArray>,
        before: Long, bytes: Int, use: suspend (Int, Long, Int, ByteArray) -> Unit) {
        active()
        historyShapeV2(sealed)
        if (keys.isEmpty()) return
        if (spilled) {
            records.visitKeyFloorPayloads(partition, keys, before, bytes) { index, value ->
                if (value != null) {
                    historyShapeV2(value.bytes.size == bytes && value.sequence < before)
                    use(index, value.sequence, value.ordinal, value.bytes)
                }
            }
        } else {
            activeInMemoryCursors++
            try {
                for ((index, key) in keys.withIndex()) {
                    val record = floor(partition, key, before) ?: continue
                    historyShapeV2(record.payloadBytes == bytes && record.sequence < before)
                    withPayload(record) { use(index, record.sequence, record.ordinal, it) }
                }
            } finally { activeInMemoryCursors-- }
        }
    }

    suspend fun visitOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, count: Int, bytes: Int, use: suspend (Int, ByteArray) -> Unit) {
        active()
        historyShapeV2(sealed)
        if (spilled) {
            records.visitOrderedSmallPayloads(partition, key, sequence, firstOrdinal, count, bytes, use)
        } else {
            activeInMemoryCursors++
            try {
                repeat(count) { index ->
                    val ordinal = firstOrdinal + index
                    withSmallPayload(partition, key, sequence, ordinal, bytes) { use(ordinal, checkNotNull(it)) }
                }
            } finally { activeInMemoryCursors-- }
        }
    }

    suspend fun visitOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, expectedBytes: IntArray, use: suspend (Int, ByteArray) -> Unit) {
        active()
        historyShapeV2(sealed)
        if (spilled) {
            records.visitOrderedSmallPayloads(partition, key, sequence, firstOrdinal, expectedBytes, use)
        } else {
            activeInMemoryCursors++
            try {
                for (index in expectedBytes.indices) {
                    val ordinal = firstOrdinal + index
                    withSmallPayload(partition, key, sequence, ordinal, expectedBytes[index]) { use(ordinal, checkNotNull(it)) }
                }
            } finally { activeInMemoryCursors-- }
        }
    }

    suspend fun visitOrderedRangePayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        fromSequence: Long, fromOrdinal: Int, maximumRecords: Int, maximumRecordBytes: Int,
        maximumTotalBytes: Int, use: suspend (Long, Int, ByteArray) -> Unit) {
        active()
        historyShapeV2(sealed)
        if (!spilled) return
        records.visitOrderedRangePayloads(partition, key, fromSequence, fromOrdinal,
            maximumRecords, maximumRecordBytes, maximumTotalBytes, use)
    }

    /** An optional read-ahead from the sealed in-memory index. Spilled data
     * stays on its exact guarded read path. This supplies no comparison proof. */
    suspend fun visitMemoryPrefix(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        firstSequence: Long, afterLastSequence: Long, limit: Int, visit: suspend (Record) -> Unit) {
        active()
        historyShapeV2(sealed && firstSequence < afterLastSequence && limit > 0)
        if (spilled) return
        val bucket = entries[Key(partition, key)] ?: return
        val start = bucket.binarySearch { Record.compare(it, firstSequence, 0) }
        val first = if (start < 0) -(start + 1) else start
        activeInMemoryCursors++
        try {
            for (index in first until minOf(bucket.size, first + limit)) {
                currentCoroutineContext().ensureActive()
                val entry = bucket[index]
                if (entry.sequence >= afterLastSequence) break
                visit(entry)
            }
        } finally { activeInMemoryCursors-- }
    }

    suspend fun openCursor(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray): RuntimeHistoryColdCursor<Record> {
        active()
        historyShapeV2(sealed)
        if (spilled) {
            val cursor = records.openCursor(partition, key)
            return object : RuntimeHistoryColdCursor<Record> {
                override suspend fun next(): Record? = cursor.next()?.let(Record::native)
                override suspend fun close() = cursor.close()
            }
        }
        val iterator = (entries[Key(partition, key)] ?: emptyList()).iterator()
        activeInMemoryCursors++
        return object : RuntimeHistoryColdCursor<Record> {
            private var closed = false
            override suspend fun next(): Record? {
                active()
                historyShapeV2(!closed)
                return if (iterator.hasNext()) iterator.next() else null
            }
            override suspend fun close() {
                if (!closed) {
                    closed = true
                    activeInMemoryCursors--
                }
            }
        }
    }

    suspend fun <T> withPayload(entry: Record, use: suspend (ByteArray) -> T): T {
        active()
        entry.native?.let { return records.withPayload(it, use) }
        activeInMemoryCursors++
        try {
            val bytes = checkNotNull(entry.bytes)
            val cost = bytes.size + 32L
            records.memory.reserve(cost)
            try {
                val copy = bytes.copyOf()
                try { return use(copy) } finally { copy.fill(0) }
            } finally { records.memory.release(cost) }
        } finally { activeInMemoryCursors-- }
    }

    fun close() {
        closed = true
        onSpillBufferPressure = null
        onBeforeSpill = null
        clearEntries()
        clearComparisons()
    }

    private fun clearComparisons() {
        comparisons.forEach(Comparison::clear)
        comparisons.clear()
        records.memory.release(comparisonReservation)
        comparisonBytes = 0
        comparisonReservation = 0
    }

    private fun clearEntries() {
        for ((key, bucket) in entries) {
            key.bytes.fill(0)
            bucket.forEach { it.bytes?.fill(0) }
        }
        entries.clear()
        records.memory.release(reservation)
        reservation = 0
        pendingRecords = 0
        pendingBytes = 0L
    }

    private suspend fun active() {
        currentCoroutineContext().ensureActive()
        historyShapeV2(!closed)
    }

    private companion object {
        const val MAX_INDEX_BYTES = 8L * 1024 * 1024
        const val MEMORY_HEADROOM_BYTES = 32L * 1024 * 1024
        const val SPILL_BUFFER_HEADROOM_BYTES = 20L * 1024 * 1024
        const val SPILL_RECLAIM_HYSTERESIS_BYTES = 4L * 1024 * 1024
        const val NEW_KEY_OVERHEAD = 256L
        const val ENTRY_OVERHEAD = 64L
        const val INDEX_RECORD_OVERHEAD = NEW_KEY_OVERHEAD + ENTRY_OVERHEAD
    }
}
