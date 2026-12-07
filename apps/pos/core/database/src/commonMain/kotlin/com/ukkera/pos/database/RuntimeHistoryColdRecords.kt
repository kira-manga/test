package com.ukkera.pos.database

import com.ukkera.pos.security.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Bounded payload and metadata loans over the actual source-owned private workspace.
 * This class exposes DATA only; the original read session stays retained by its caller. */
internal class RuntimeHistoryColdRecords private constructor(
    val session: SelfOwnedNativeHistoryReadSession,
    private val workspace: SelfOwnedNativeHistoryWorkspace,
    val memory: RuntimeHistoryColdMemory,
    internal val profile: RuntimeHistoryColdProfile?,
) {
    private var closed = false
    private val cursors = mutableSetOf<Cursor>()

    private inline fun <T> readWorkspace(op: RuntimeHistoryColdReadOp, block: () -> T): T =
        profile.observeRead(op, block)

    private inline fun <T> writeWorkspace(block: () -> T): T =
        profile.observe(RuntimeHistoryColdIo.WORKSPACE_WRITE, block)

    suspend fun append(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, bytes: ByteArray) {
        active()
        val reservation = bytes.size.toLong() * 2 + CHUNK_RESERVATION
        memory.reserve(reservation)
        try { writeWorkspace { workspace.append(partition, key, sequence, ordinal, bytes) }.clear() }
        finally { memory.release(reservation) }
    }

    suspend fun appendBatch(writes: List<SelfOwnedNativeHistoryDataEntry>) =
        recordBatch(writes) { writeWorkspace { workspace.appendBatch(writes) } }

    suspend fun matchesBatch(expected: List<SelfOwnedNativeHistoryDataEntry>): Boolean =
        recordBatch(expected) { readWorkspace(RuntimeHistoryColdReadOp.MATCHES_BATCH) { workspace.matchesBatch(expected) } }

    private suspend fun <T> recordBatch(entries: List<SelfOwnedNativeHistoryDataEntry>, use: suspend () -> T): T {
        active()
        val bytes = entries.sumOf { it.byteCount }
        historyCapacityV2(entries.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
            bytes <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
        val reservation = bytes * 2 + CHUNK_RESERVATION + entries.size * 256L
        memory.reserve(reservation)
        try { return use() }
        finally { memory.release(reservation) }
    }

    suspend fun exact(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int): SelfOwnedNativeHistoryDataRecord? {
        active(); return readWorkspace(RuntimeHistoryColdReadOp.EXACT) { workspace.exact(partition, key, sequence, ordinal) }
    }

    suspend fun floor(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long): SelfOwnedNativeHistoryDataRecord? {
        active(); return readWorkspace(RuntimeHistoryColdReadOp.FLOOR) { workspace.floor(partition, key, beforeSequenceExclusive) }
    }

    suspend fun <T> withExactPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, maximumBytes: Int, use: suspend (ByteArray) -> T): T? {
        active()
        historyCapacityV2(maximumBytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES)
        val reservation = maximumBytes.toLong() + CHUNK_RESERVATION
        memory.reserve(reservation)
        try {
            val value = readWorkspace(RuntimeHistoryColdReadOp.EXACT_PAYLOAD) { workspace.readExactPayload(partition, key, sequence, ordinal, maximumBytes) } ?: return null
            try {
                historyShapeV2(value.sequence == sequence && value.ordinal == ordinal && value.bytes.size in 1..maximumBytes)
                return use(value.bytes)
            } finally { value.clear() }
        } finally { memory.release(reservation) }
    }

    suspend fun visitExactPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequences: LongArray, ordinals: IntArray, maximumBytes: Int, use: suspend (Int, ByteArray?) -> Unit) {
        active()
        historyCapacityV2(sequences.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
            sequences.size == ordinals.size &&
            maximumBytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES &&
            sequences.size.toLong() * maximumBytes <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
        val reservation = CHUNK_RESERVATION + sequences.size * (maximumBytes.toLong() + 256L)
        memory.reserve(reservation)
        try {
            val values = readWorkspace(RuntimeHistoryColdReadOp.EXACT_PAYLOADS) { workspace.readExactPayloads(partition, key, sequences, ordinals, maximumBytes) }
            try {
                historyShapeV2(values.size == sequences.size)
                for ((index, value) in values.withIndex()) {
                    if (value != null) {
                        historyShapeV2(value.sequence == sequences[index] && value.ordinal == ordinals[index] &&
                            value.bytes.size in 1..maximumBytes)
                    }
                    use(index, value?.bytes)
                }
            } finally { values.forEach { it?.clear() } }
        } finally { memory.release(reservation) }
    }

    suspend fun <T> withFloorPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long, maximumBytes: Int, use: suspend (SelfOwnedNativeHistoryDataPayload?) -> T): T {
        active()
        val reservation = maximumBytes.toLong() + CHUNK_RESERVATION
        memory.reserve(reservation)
        try {
            val value = readWorkspace(RuntimeHistoryColdReadOp.FLOOR_PAYLOAD) { workspace.readFloorPayload(partition, key, beforeSequenceExclusive, maximumBytes) }
            try { return use(value) } finally { value?.clear() }
        } finally { memory.release(reservation) }
    }

    suspend fun visitFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        cuts: LongArray, maximumBytes: IntArray, use: (Int, SelfOwnedNativeHistoryDataPayload?) -> Unit) {
        active()
        val bytes = maximumBytes.sumOf { it.toLong() }
        historyCapacityV2(cuts.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
            cuts.size == maximumBytes.size && maximumBytes.all { it > 0 } &&
            bytes <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
        val reservation = bytes + CHUNK_RESERVATION + 256L * cuts.size
        memory.reserve(reservation)
        try {
            val values = readWorkspace(RuntimeHistoryColdReadOp.FLOOR_PAYLOADS) { workspace.readFloorPayloads(partition, key, cuts, maximumBytes) }
            try {
                historyShapeV2(values.size == cuts.size)
                values.forEachIndexed(use)
            } finally { values.forEach { it?.clear() } }
        } finally { memory.release(reservation) }
    }

    suspend fun visitKeyFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, keys: List<ByteArray>,
        before: Long, bytes: Int, use: suspend (Int, SelfOwnedNativeHistoryDataPayload?) -> Unit) {
        active()
        val inputs = keys.sumOf { it.size.toLong() + bytes }
        historyCapacityV2(keys.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
            bytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES &&
            inputs <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
        val reservation = inputs + CHUNK_RESERVATION + 256L * keys.size
        memory.reserve(reservation)
        try {
            val values = readWorkspace(RuntimeHistoryColdReadOp.KEY_FLOOR_PAYLOADS) { workspace.readKeyFloorPayloads(partition, keys, before, bytes) }
            try {
                historyShapeV2(values.size == keys.size)
                for ((index, value) in values.withIndex()) use(index, value)
            } finally { values.forEach { it?.clear() } }
        } finally { memory.release(reservation) }
    }

    suspend fun discardDerived(key: ByteArray) { active(); writeWorkspace { workspace.discardDerived(key) } }

    suspend fun <T> withSmallPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int?, bytes: Int, use: suspend (ByteArray?) -> T): T {
        active()
        historyCapacityV2(bytes in 0..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES)
        val reservation = bytes.toLong() + CHUNK_RESERVATION
        memory.reserve(reservation)
        try {
            val payload = readWorkspace(RuntimeHistoryColdReadOp.SMALL_PAYLOAD) { workspace.readSmallPayload(partition, key, sequence, ordinal, bytes) }
            try {
                historyShapeV2(payload == null || payload.size == bytes)
                return use(payload)
            } finally { payload?.fill(0) }
        } finally { memory.release(reservation) }
    }

    suspend fun visitOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, count: Int, bytes: Int, use: suspend (Int, ByteArray) -> Unit) {
        active()
        historyCapacityV2(count in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
            bytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES &&
            count.toLong() * bytes <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
        val reservation = CHUNK_RESERVATION + count * (bytes * 2L + 256L)
        memory.reserve(reservation)
        try {
            val values = readWorkspace(RuntimeHistoryColdReadOp.ORDERED_SMALL) { workspace.readOrderedSmallPayloads(partition, key, sequence, firstOrdinal, count, bytes) }
                ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            try {
                historyShapeV2(values.size == count && values.all { it.size == bytes })
                values.forEachIndexed { index, value -> use(firstOrdinal + index, value) }
            } finally { values.forEach { it.fill(0) } }
        } finally { memory.release(reservation) }
    }

    suspend fun visitOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, expectedBytes: IntArray, use: suspend (Int, ByteArray) -> Unit) {
        active()
        val totalBytes = expectedBytes.sumOf { it.toLong() }
        historyCapacityV2(expectedBytes.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
            expectedBytes.all { it in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES } &&
            totalBytes <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
        val reservation = CHUNK_RESERVATION + totalBytes * 2L + expectedBytes.size * 256L
        memory.reserve(reservation)
        try {
            val values = readWorkspace(RuntimeHistoryColdReadOp.ORDERED_VAR) { workspace.readOrderedSmallPayloads(partition, key, sequence, firstOrdinal, expectedBytes) }
                ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            try {
                historyShapeV2(values.size == expectedBytes.size)
                for ((index, value) in values.withIndex()) {
                    historyShapeV2(value.size == expectedBytes[index])
                    use(firstOrdinal + index, value)
                }
            } finally { values.forEach { it.fill(0) } }
        } finally { memory.release(reservation) }
    }

    suspend fun visitOrderedRangePayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        fromSequence: Long, fromOrdinal: Int, maximumRecords: Int, maximumRecordBytes: Int,
        maximumTotalBytes: Int, use: suspend (Long, Int, ByteArray) -> Unit) {
        active()
        historyCapacityV2(fromSequence >= 0L && fromOrdinal >= 0 &&
            maximumRecords in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
            maximumRecordBytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES &&
            maximumTotalBytes in maximumRecordBytes..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
        val reservation = CHUNK_RESERVATION + maximumTotalBytes.toLong() + maximumRecords * 256L
        memory.reserve(reservation)
        try {
            val values = readWorkspace(RuntimeHistoryColdReadOp.RANGE_PAYLOADS) {
                workspace.readOrderedRangePayloads(partition, key, fromSequence, fromOrdinal,
                    maximumRecords, maximumRecordBytes, maximumTotalBytes)
            }
            try {
                for (value in values) use(value.sequence, value.ordinal, value.bytes)
            } finally { values.forEach { it.clear() } }
        } finally { memory.release(reservation) }
    }

    /** The callback must not retain plaintext. Decoding has a separate caller-owned loan. */
    suspend fun <T> withPayload(record: SelfOwnedNativeHistoryDataRecord, use: suspend (ByteArray) -> T): T {
        active()
        historyCapacityV2(record.payloadBytes in 0..SelfOwnedNativeHistoryWorkspace.MAX_PAYLOAD_BYTES)
        val chunkSize = SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES
        val batchChunks = SelfOwnedNativeHistoryWorkspace.MAX_BATCH_CHUNKS
        val wholeBatch = record.chunkCount in 1..batchChunks
        val extra = if (record.chunkCount > batchChunks) chunkSize * batchChunks else 0
        val reservation = record.payloadBytes.toLong() + extra + CHUNK_RESERVATION
        memory.reserve(reservation)
        var bytes: ByteArray? = null
        try {
            if (wholeBatch) {
                val value = readWorkspace(RuntimeHistoryColdReadOp.PAYLOAD_BATCH) { workspace.readPayloadBatch(record, 0, record.chunkCount) }.also { bytes = it }
                historyShapeV2(value.size == record.payloadBytes)
                return use(value)
            }
            val value = ByteArray(record.payloadBytes).also { bytes = it }
            var offset = 0
            var ordinal = 0
            while (ordinal < record.chunkCount) {
                active()
                val count = minOf(batchChunks, record.chunkCount - ordinal)
                val chunk = readWorkspace(RuntimeHistoryColdReadOp.PAYLOAD_BATCH) { workspace.readPayloadBatch(record, ordinal, count) }
                try {
                    historyShapeV2(chunk.size == minOf(chunkSize * count, value.size - offset))
                    chunk.copyInto(value, offset)
                    offset += chunk.size
                    ordinal += count
                } finally { chunk.fill(0) }
            }
            historyShapeV2(offset == value.size)
            return use(value)
        } finally { bytes?.fill(0); memory.release(reservation) }
    }

    suspend fun openCursor(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray? = null): Cursor {
        active(); historyCapacityV2(cursors.size < 64)
        memory.reserve(PAGE_RESERVATION)
        try { return Cursor(readWorkspace(RuntimeHistoryColdReadOp.OPEN_CURSOR) { workspace.openCursor(partition, key) }).also { cursors += it } }
        catch (failure: Throwable) { memory.release(PAGE_RESERVATION); throw failure }
    }

    inner class Cursor internal constructor(private val native: SelfOwnedNativeHistoryDataCursor) {
        private var page = emptyList<SelfOwnedNativeHistoryDataRecord>()
        private var at = 0
        private var ended = false
        private var disposed = false

        /** A record remains valid only until the next call or close. */
        suspend fun next(): SelfOwnedNativeHistoryDataRecord? {
            active(); historyShapeV2(!disposed)
            if (at > 0) page[at - 1].clear()
            if (ended) return null
            if (at == page.size) {
                page.forEach { it.clear() }; page = emptyList(); at = 0
                page = readWorkspace(RuntimeHistoryColdReadOp.NEXT_PAGE) { native.nextPage() }
                historyCapacityV2(page.size <= SelfOwnedNativeHistoryWorkspace.MAX_PAGE_RECORDS)
                if (page.isEmpty()) { ended = true; return null }
            }
            return page[at++]
        }

        suspend fun close() {
            if (disposed) return
            disposed = true
            try { native.close() }
            finally {
                page.forEach { it.clear() }; page = emptyList(); at = 0
                cursors.remove(this); memory.release(PAGE_RESERVATION)
            }
        }

        internal fun discardAfterWorkspaceClose() {
            if (disposed) return
            disposed = true
            page.forEach { it.clear() }; page = emptyList(); at = 0
            cursors.remove(this); memory.release(PAGE_RESERVATION)
        }
    }

    suspend fun close(): Unit = withContext(NonCancellable) {
        if (closed) return@withContext
        // Actual native close also invalidates abandoned cursors. Do not replace it with
        // an isOpen check or a caller assertion when the original source has been denied.
        try { workspace.close(); closed = true }
        finally { cursors.toList().forEach { it.discardAfterWorkspaceClose() } }
    }

    private suspend fun active() { currentCoroutineContext().ensureActive(); historyShapeV2(!closed) }

    companion object {
        private const val CHUNK_RESERVATION = 4L * SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES
        private const val PAGE_RESERVATION = SelfOwnedNativeHistoryWorkspace.MAX_PAGE_RECORDS.toLong() *
            (SelfOwnedNativeHistoryWorkspace.MAX_KEY_BYTES * 3L + 256L)

        suspend fun open(session: SelfOwnedNativeHistoryReadSession,
            memory: RuntimeHistoryColdMemory = RuntimeHistoryColdMemory(),
            profile: RuntimeHistoryColdProfile? = null): RuntimeHistoryColdRecords {
            val workspace = session.openDataWorkspace()
            return try {
                historyShapeV2(workspace.original === session.original)
                RuntimeHistoryColdRecords(session, workspace, memory, profile)
            } catch (failure: Throwable) {
                withContext(NonCancellable) {
                    try { workspace.close() } catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
                }
                throw failure
            }
        }
    }
}
