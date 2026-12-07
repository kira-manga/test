package com.ukkera.pos.security

/** Fixed DATA namespaces. A partition never denotes a permission or native source selector. */
public enum class SelfOwnedNativeHistoryDataPartition(internal val tag: Int) {
    TRANSCRIPT(1), SEED(2), EVENT(3), MUTATION(4), VERSION(5), COMMAND(6), OBSERVATION(7), DERIVED(8),
}

/**
 * Disposable, source-owned DATA storage. Only the actual native read session can acquire it.
 * Payload interpretation belongs to its consumer; native sources and proofs cannot be
 * reconstructed by this API. Neither its path nor its SQL connection is exposed.
 */
public class SelfOwnedNativeHistoryWorkspace internal constructor(
    internal val controller: SelfOwnedNativeHistoryWorkspaceController,
    public val original: OriginalNativeHistorySnapshot,
) {
    public suspend fun append(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, payload: ByteArray): SelfOwnedNativeHistoryDataRecord =
        controller.append(partition, key, sequence, ordinal, payload)

    /** Atomically insert a bounded group of immutable scratch records under one native
     * custody check on either side. This returns no partial or original-source result. */
    public suspend fun appendBatch(writes: List<SelfOwnedNativeHistoryDataEntry>): Unit = controller.appendBatch(writes)

    /** Compare a bounded group of exact records, each at most one authenticated chunk.
     * Matching uses the same native lookup and payload verification as individual reads. */
    public suspend fun matchesBatch(expected: List<SelfOwnedNativeHistoryDataEntry>): Boolean = controller.matchesBatch(expected)

    /** Select and authenticate one fixed-size, single-chunk DATA value in the same custody
     * task. With no ordinal, the sequence is exclusive, as in [floor]. */
    public suspend fun readSmallPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int?, bytes: Int): ByteArray? =
        controller.readSmallPayload(partition, key, sequence, ordinal, bytes)

    /** Authenticate every exact ordinal in the bounded run under one custody task.
     * A missing record returns no batch. A mismatched record fails verification. */
    public suspend fun readOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, count: Int, bytes: Int): List<ByteArray>? =
        controller.readOrderedSmallPayloads(partition, key, sequence, firstOrdinal, count, bytes)

    /** Authenticate every exact ordinal in the bounded variable-size run under one custody
     * task. A missing record returns no batch. A mismatched size or record fails verification. */
    public suspend fun readOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, expectedBytes: IntArray): List<ByteArray>? =
        controller.readOrderedSmallPayloads(partition, key, sequence, firstOrdinal, expectedBytes)

    /** Read up to [maximumRecords] ordered single-chunk payloads for one exact key starting at
     * ([fromSequence], [fromOrdinal]) inclusive, bounded by [maximumTotalBytes]. */
    public suspend fun readOrderedRangePayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        fromSequence: Long, fromOrdinal: Int, maximumRecords: Int, maximumRecordBytes: Int,
        maximumTotalBytes: Int): List<SelfOwnedNativeHistoryDataPayload> =
        controller.readOrderedRangePayloads(partition, key, fromSequence, fromOrdinal, maximumRecords,
            maximumRecordBytes, maximumTotalBytes)

    public suspend fun exact(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int): SelfOwnedNativeHistoryDataRecord? =
        controller.exact(partition, key, sequence, ordinal)

    /** Greatest (sequence, ordinal) for this exact key with sequence strictly below the cut. */
    public suspend fun floor(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long): SelfOwnedNativeHistoryDataRecord? =
        controller.floor(partition, key, beforeSequenceExclusive)

    /** Authenticate one exact nonempty DATA record and its payload in one native owner task. */
    public suspend fun readExactPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, maximumBytes: Int): SelfOwnedNativeHistoryDataPayload? =
        controller.readExactPayload(partition, key, sequence, ordinal, maximumBytes)

    /** Authenticate each exact (sequence, ordinal) coordinate under one native custody task.
     * Results preserve request order, including missing entries. Clear all plaintext after use. */
    public suspend fun readExactPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequences: LongArray, ordinals: IntArray, maximumBytes: Int): List<SelfOwnedNativeHistoryDataPayload?> =
        controller.readExactPayloads(partition, key, sequences, ordinals, maximumBytes)

    /** Select and authenticate a bounded payload in one custody task. The caller
     * clears the returned plaintext after it has finished reading it. */
    public suspend fun readFloorPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long, maximumBytes: Int): SelfOwnedNativeHistoryDataPayload? =
        controller.readFloorPayload(partition, key, beforeSequenceExclusive, maximumBytes)

    /** Authenticate the selected records under one native custody task. Results follow
     * the supplied cuts. Equal selections share plaintext; clear the whole batch after use. */
    public suspend fun readFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        cuts: LongArray, maximumBytes: Int): List<SelfOwnedNativeHistoryDataPayload?> =
        controller.readFloorPayloads(partition, key, cuts, IntArray(minOf(cuts.size, MAX_RECORD_BATCH_COUNT)) { maximumBytes })

    /** Each cut has its own payload limit within the same total custody-task budget. */
    public suspend fun readFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        cuts: LongArray, maximumBytes: IntArray): List<SelfOwnedNativeHistoryDataPayload?> =
        controller.readFloorPayloads(partition, key, cuts, maximumBytes)

    /** Authenticate each selected key's strict predecessor at the same cut in one native task.
     * Results preserve request order, including missing keys. Clear all plaintext after use. */
    public suspend fun readKeyFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, keys: List<ByteArray>,
        beforeSequenceExclusive: Long, maximumBytes: Int): List<SelfOwnedNativeHistoryDataPayload?> =
        controller.readKeyFloorPayloads(partition, keys, beforeSequenceExclusive, maximumBytes)

    /** Fixed (sequence, ordinal, keyed-key) order, with a high-water fixed at cursor open. */
    public suspend fun openCursor(partition: SelfOwnedNativeHistoryDataPartition,
        key: ByteArray? = null): SelfOwnedNativeHistoryDataCursor = controller.openCursor(partition, key)

    public suspend fun readPayloadChunk(record: SelfOwnedNativeHistoryDataRecord,
        chunkOrdinal: Int): ByteArray = controller.readPayloadChunk(record, chunkOrdinal)

    /** Open a contiguous bounded group of authenticated chunks from one record
     * in one guarded native task. The caller owns the returned bytes. */
    public suspend fun readPayloadBatch(record: SelfOwnedNativeHistoryDataRecord,
        firstOrdinal: Int, chunkCount: Int): ByteArray =
        controller.readPayloadBatch(record, firstOrdinal, chunkCount)

    /** Reclaim only temporary DERIVED DATA for this exact key. A live matching or wildcard
     * DERIVED cursor refuses deletion; original capture partitions are never deletable. */
    public suspend fun discardDerived(key: ByteArray): Unit = controller.discardDerived(key)

    /** Actual watched resource close and owned scratch removal, not an isOpen observation. */
    public suspend fun close(): Unit = controller.close()

    override fun toString(): String = "SelfOwnedNativeHistoryWorkspaceV1([REDACTED])"

    public companion object {
        public const val MAX_KEY_BYTES: Int = 1024
        public const val MAX_PAYLOAD_BYTES: Int = NativeHistoryPhysicalReadProfileV2.MAX_ROW_ARRAY_BYTES
        public const val MAX_CHUNK_BYTES: Int = 65536
        public const val MAX_BATCH_CHUNKS: Int = 8
        public const val MAX_PAGE_RECORDS: Int = 64
        public const val MAX_RECORD_BATCH_COUNT: Int = 2048
        public const val MAX_RECORD_BATCH_BYTES: Int = 4 * 1024 * 1024
    }
}

/** Borrowed DATA bytes. The native workspace copies them before executing a batch. */
public class SelfOwnedNativeHistoryDataEntry(
    internal val partition: SelfOwnedNativeHistoryDataPartition,
    internal val key: ByteArray,
    internal val sequence: Long,
    internal val ordinal: Int,
    internal val payload: ByteArray,
) {
    public val byteCount: Long get() = key.size.toLong() + payload.size
    internal fun clear() { key.fill(0); payload.fill(0) }
    override fun toString(): String = "SelfOwnedNativeHistoryDataEntry([REDACTED])"
}

internal fun copyNativeHistoryDataEntries(entries: List<SelfOwnedNativeHistoryDataEntry>,
    maxPayloadBytes: Int = SelfOwnedNativeHistoryWorkspace.MAX_PAYLOAD_BYTES): List<SelfOwnedNativeHistoryDataEntry> {
    require(entries.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT)
    val selected = entries.toList()
    require(selected.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
        selected.sumOf { it.byteCount } <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES &&
        selected.all { it.key.size <= SelfOwnedNativeHistoryWorkspace.MAX_KEY_BYTES &&
            it.payload.size <= maxPayloadBytes && it.sequence >= 0 && it.ordinal >= 0 })
    val owned = ArrayList<SelfOwnedNativeHistoryDataEntry>(selected.size)
    try {
        for (write in selected) {
            val key = write.key.copyOf()
            val payload = try { write.payload.copyOf() } catch (failure: Throwable) { key.fill(0); throw failure }
            owned += SelfOwnedNativeHistoryDataEntry(write.partition, key, write.sequence, write.ordinal, payload)
        }
        return owned
    } catch (failure: Throwable) {
        owned.forEach { it.clear() }
        throw failure
    }
}

/** Authenticated scratch payload with its exact selected sequence and ordinal. */
public class SelfOwnedNativeHistoryDataPayload internal constructor(
    public val sequence: Long,
    public val ordinal: Int,
    public val bytes: ByteArray,
) {
    public fun clear() { bytes.fill(0) }
    override fun toString(): String = "SelfOwnedNativeHistoryDataPayload([REDACTED])"
}

/** Immutable metadata for one authenticated DATA record, never a historical capability. */
public class SelfOwnedNativeHistoryDataRecord internal constructor(
    internal val controller: SelfOwnedNativeHistoryWorkspaceController,
    internal val recordId: Long,
    public val partition: SelfOwnedNativeHistoryDataPartition,
    public val sequence: Long,
    public val ordinal: Int,
    public val payloadBytes: Int,
    internal val keyToken: ByteArray,
    key: ByteArray,
) {
    private val key = key.copyOf()
    private var cleared = false
    public val chunkCount: Int get() = (payloadBytes + SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES - 1) /
        SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES
    public fun keyBytes(): ByteArray { check(!cleared); return key.copyOf() }
    /** Clears bounded metadata plaintext when the consumer is finished with this record. */
    public fun clear() { key.fill(0); cleared = true }
    internal fun matchesKey(other: ByteArray): Boolean = !cleared && key.contentEquals(other)
    override fun toString(): String = "SelfOwnedNativeHistoryDataRecordV1([REDACTED])"
}

/** Forward-only cursor over DATA, not over a selectable/reopenable original source. */
public class SelfOwnedNativeHistoryDataCursor internal constructor(
    internal val controller: SelfOwnedNativeHistoryWorkspaceController,
    internal val partition: SelfOwnedNativeHistoryDataPartition,
    internal val highWater: Long,
    internal val keyToken: ByteArray?,
    internal val exactKey: ByteArray?,
) {
    internal var lastSequence: Long = -1
    internal var lastOrdinal: Int = -1
    internal var lastKeyToken: ByteArray? = null
    internal var ended: Boolean = false
    internal var closed: Boolean = false
    /** At most 64 metadata records. Empty means this fixed snapshot reached EOF. */
    public suspend fun nextPage(): List<SelfOwnedNativeHistoryDataRecord> = controller.nextPage(this)
    public suspend fun close(): Unit = controller.closeCursor(this)
    internal fun clear() {
        exactKey?.fill(0); keyToken?.fill(0); lastKeyToken?.fill(0); lastKeyToken = null
    }
    override fun toString(): String = "SelfOwnedNativeHistoryDataCursorV1([REDACTED])"
}

/** Internal actual-resource seam. There is deliberately no accepting default implementation. */
internal interface SelfOwnedNativeHistoryWorkspaceController {
    suspend fun append(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, payload: ByteArray): SelfOwnedNativeHistoryDataRecord
    suspend fun appendBatch(writes: List<SelfOwnedNativeHistoryDataEntry>)
    suspend fun matchesBatch(expected: List<SelfOwnedNativeHistoryDataEntry>): Boolean
    suspend fun readSmallPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int?, bytes: Int): ByteArray?
    suspend fun readOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, count: Int, bytes: Int): List<ByteArray>?
    suspend fun readOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, expectedBytes: IntArray): List<ByteArray>?
    suspend fun readOrderedRangePayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        fromSequence: Long, fromOrdinal: Int, maximumRecords: Int, maximumRecordBytes: Int,
        maximumTotalBytes: Int): List<SelfOwnedNativeHistoryDataPayload>
    suspend fun exact(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int): SelfOwnedNativeHistoryDataRecord?
    suspend fun floor(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long): SelfOwnedNativeHistoryDataRecord?
    suspend fun readExactPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, maximumBytes: Int): SelfOwnedNativeHistoryDataPayload?
    suspend fun readExactPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequences: LongArray, ordinals: IntArray, maximumBytes: Int): List<SelfOwnedNativeHistoryDataPayload?>
    suspend fun readFloorPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long, maximumBytes: Int): SelfOwnedNativeHistoryDataPayload?
    suspend fun readFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        cuts: LongArray, maximumBytes: IntArray): List<SelfOwnedNativeHistoryDataPayload?>
    suspend fun readKeyFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, keys: List<ByteArray>,
        beforeSequenceExclusive: Long, maximumBytes: Int): List<SelfOwnedNativeHistoryDataPayload?>
    suspend fun openCursor(partition: SelfOwnedNativeHistoryDataPartition,
        key: ByteArray?): SelfOwnedNativeHistoryDataCursor
    suspend fun nextPage(cursor: SelfOwnedNativeHistoryDataCursor): List<SelfOwnedNativeHistoryDataRecord>
    suspend fun closeCursor(cursor: SelfOwnedNativeHistoryDataCursor)
    suspend fun readPayloadChunk(record: SelfOwnedNativeHistoryDataRecord, chunkOrdinal: Int): ByteArray
    suspend fun readPayloadBatch(record: SelfOwnedNativeHistoryDataRecord, firstOrdinal: Int, chunkCount: Int): ByteArray
    suspend fun discardDerived(key: ByteArray)
    suspend fun close()
}

/** Assemble checked plaintext within the owner's already guarded native task.
 * Each chunk is authenticated independently and no partial result survives failure. */
internal inline fun assembleNativeHistoryPayloadBatch(payloadBytes: Int, firstOrdinal: Int, chunkCount: Int,
    read: (Int) -> ByteArray): ByteArray {
    val chunkSize = SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES
    val size = minOf(payloadBytes - firstOrdinal * chunkSize, chunkCount * chunkSize)
    val result = ByteArray(size)
    var offset = 0
    try {
        for (ordinal in firstOrdinal until firstOrdinal + chunkCount) {
            val bytes = read(ordinal)
            try {
                check(bytes.size == minOf(chunkSize, size - offset))
                bytes.copyInto(result, offset)
                offset += bytes.size
            } finally { bytes.fill(0) }
        }
        check(offset == size)
        return result
    } catch (failure: Throwable) {
        result.fill(0)
        throw failure
    }
}

internal fun validNativeHistorySmallPayloadRun(sequence: Long, firstOrdinal: Int, count: Int, bytes: Int): Boolean =
    sequence >= 0L && firstOrdinal >= 0 && count in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
        firstOrdinal <= Int.MAX_VALUE - (count - 1) && bytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES &&
        count.toLong() * bytes <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES

internal fun validNativeHistoryVariableSmallPayloadRun(sequence: Long, firstOrdinal: Int, expectedBytes: IntArray): Boolean =
    sequence >= 0L && firstOrdinal >= 0 &&
        expectedBytes.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
        firstOrdinal <= Int.MAX_VALUE - (expectedBytes.size - 1) &&
        expectedBytes.all { it in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES } &&
        expectedBytes.sumOf { it.toLong() } <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES

internal fun validNativeHistoryExactPayloads(sequences: LongArray, ordinals: IntArray, maximumBytes: Int): Boolean =
    sequences.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
        sequences.size == ordinals.size &&
        maximumBytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES &&
        sequences.size.toLong() * maximumBytes <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES &&
        sequences.all { it >= 0L } && ordinals.all { it >= 0 }

internal fun validNativeHistoryOrderedRangePayloads(fromSequence: Long, fromOrdinal: Int,
    maximumRecords: Int, maximumRecordBytes: Int, maximumTotalBytes: Int): Boolean =
    fromSequence >= 0L && fromOrdinal >= 0 &&
        maximumRecords in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
        maximumRecordBytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES &&
        maximumTotalBytes in maximumRecordBytes..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES

/** Each result is the exact existing native single-chunk read, including authentication. */
internal inline fun collectNativeHistorySmallPayloadRun(firstOrdinal: Int, count: Int,
    read: (Int) -> ByteArray?): List<ByteArray>? {
    val result = ArrayList<ByteArray>(count)
    var complete = false
    try {
        repeat(count) { result += read(firstOrdinal + it) ?: return null }
        complete = true
        return result
    } finally { if (!complete) result.forEach { it.fill(0) } }
}

internal inline fun collectNativeHistoryExactPayloads(count: Int,
    read: (Int) -> SelfOwnedNativeHistoryDataPayload?): List<SelfOwnedNativeHistoryDataPayload?> {
    val result = ArrayList<SelfOwnedNativeHistoryDataPayload?>(count)
    try {
        repeat(count) { result += read(it) }
        return result
    } catch (failure: Throwable) {
        result.forEach { it?.clear() }
        throw failure
    }
}

internal fun validNativeHistoryKeyFloors(keys: List<ByteArray>, before: Long, maximumBytes: Int): Boolean =
    before > 0L && maximumBytes in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES &&
        keys.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
        keys.all { it.size <= SelfOwnedNativeHistoryWorkspace.MAX_KEY_BYTES } &&
        keys.sumOf { it.size.toLong() + maximumBytes } <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES

internal inline fun collectNativeHistoryKeyFloorPayloads(keys: List<ByteArray>,
    read: (ByteArray) -> SelfOwnedNativeHistoryDataPayload?): List<SelfOwnedNativeHistoryDataPayload?> {
    val result = ArrayList<SelfOwnedNativeHistoryDataPayload?>(keys.size)
    try {
        for (key in keys) result += read(key)
        return result
    } catch (failure: Throwable) {
        result.forEach { it?.clear() }
        throw failure
    }
}

internal fun validNativeHistoryFloorCuts(cuts: LongArray, maximumBytes: IntArray): Boolean =
        cuts.size in 1..SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT &&
        cuts.size == maximumBytes.size &&
        maximumBytes.all { it in 1..SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES * SelfOwnedNativeHistoryWorkspace.MAX_BATCH_CHUNKS } &&
        maximumBytes.sumOf { it.toLong() } <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES &&
        cuts.all { it > 0L }

internal inline fun collectNativeHistoryFloorPayloads(cuts: LongArray, maximumBytes: IntArray,
    select: (Long) -> SelfOwnedNativeHistoryDataRecord?,
    read: (SelfOwnedNativeHistoryDataRecord, Int) -> SelfOwnedNativeHistoryDataPayload): List<SelfOwnedNativeHistoryDataPayload?> {
    val payloads = mutableMapOf<Long, SelfOwnedNativeHistoryDataPayload>()
    var complete = false
    try {
        return cuts.mapIndexed { index, cut ->
            val record = select(cut) ?: return@mapIndexed null
            try {
                // Each floor lookup authenticates the descriptor and exact key.
                // The same immutable authenticated record needs only one chunk read.
                val limit = maximumBytes[index]
                if (record.payloadBytes !in 1..limit) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                val payload = payloads.getOrPut(record.recordId) { read(record, limit) }
                if (payload.sequence != record.sequence || payload.ordinal != record.ordinal ||
                    payload.bytes.size != record.payloadBytes) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                payload
            } finally { record.clear() }
        }.also { complete = true }
    } finally { if (!complete) payloads.values.forEach { it.clear() } }
}
