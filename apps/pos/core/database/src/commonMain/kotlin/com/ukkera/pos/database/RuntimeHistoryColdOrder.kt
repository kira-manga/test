package com.ukkera.pos.database

import com.ukkera.pos.security.SelfOwnedNativeHistoryDataEntry
import com.ukkera.pos.security.SelfOwnedNativeHistoryDataPartition
import com.ukkera.pos.security.SelfOwnedNativeHistoryWorkspace
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Orders bounded DATA locators. A single run stays in memory; larger inputs spill
 * encrypted runs and merge at most two at a time. The owning reader checks uniqueness. */
internal object RuntimeHistoryColdOrder {
    const val MAX_SCALARS = 16
    const val MAX_TEXT_BYTES = 1024
    const val MAX_LOCATOR_BYTES = 32
    private const val MAX_ENTRY_BYTES = 18 * 1024
    private const val ENTRY_RESERVATION = MAX_ENTRY_BYTES * 6L
    private const val CODEC_RESERVATION = MAX_ENTRY_BYTES * 3L
    internal const val DEFAULT_RUN_ENTRIES = 2048
    private const val RUN_BYTES = 64 * ENTRY_RESERVATION
    private const val RUN_SPILL_HEADROOM_BYTES = 2L * 1024 * 1024
    private const val WRITE_BATCH_COUNT = 512
    private const val WRITE_BATCH_BYTES = 512 * 1024
    private const val WRITE_BATCH_HEADROOM_BYTES = 1L * 1024 * 1024
    private const val READ_BATCH_ENTRIES = 128
    private const val READ_BATCH_BYTES = 512 * 1024
    private val PARTITION = SelfOwnedNativeHistoryDataPartition.DERIVED

    /** Takes ownership of a fresh small locator buffer. Immutable Strings are dropped,
     * not claimed erased; an entry is usable only until its cursor advances or closes. */
    class Entry(order: List<StockSqlScalar>, val payload: ByteArray) {
        private var values = try {
            validateOrder(order); historyCapacityV2(payload.size <= MAX_LOCATOR_BYTES); order.toList()
        } catch (failure: Throwable) { payload.fill(0); throw failure }
        private var cleared = false
        val order: List<StockSqlScalar> get() { historyShapeV2(!cleared); return values }
        fun clear() { payload.fill(0); values = emptyList(); cleared = true }
        override fun toString(): String = "RuntimeHistoryColdOrder.Entry([REDACTED])"
    }

    fun compare(left: List<StockSqlScalar>, right: List<StockSqlScalar>): Int {
        historyShapeV2(left.size == right.size)
        for (at in left.indices) {
            val a = left[at]; val b = right[at]
            val difference = when {
                a is StockSqlScalar.Text && b is StockSqlScalar.Text -> a.value.compareTo(b.value)
                a is StockSqlScalar.Number && b is StockSqlScalar.Number -> a.value.compareTo(b.value)
                else -> malformed()
            }
            if (difference != 0) return difference
        }
        return 0
    }

    /** Input entries transfer ownership to this helper. The producer must release any
     * preceding hydrated input before producing the next locator; no input estate is kept. */
    suspend fun open(records: RuntimeHistoryColdRecords, sortId: Long,
        maxRunEntries: Int = DEFAULT_RUN_ENTRIES,
        input: suspend () -> Entry?): RuntimeHistoryColdCursor<Entry> {
        historyShapeV2(sortId >= 0 && maxRunEntries in 1..DEFAULT_RUN_ENTRIES)
        val sort = Sort(records, sortId, maxRunEntries)
        return try { sort.build(input); sort.result() }
        catch (failure: Throwable) {
            try { sort.discard() } catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    private class Loan(val entry: Entry, val position: Long, private val memory: RuntimeHistoryColdMemory,
        private val reservation: Long = ENTRY_RESERVATION) {
        private var closed = false
        fun close() {
            if (closed) return
            closed = true
            try { entry.clear() } finally { memory.release(reservation) }
        }
    }

    private fun retainedBytes(entry: Entry): Long {
        // The input reservation covers validation, temporary codecs and copies.
        // A retained locator owns only its small object graph and scalar values.
        return 1024L + entry.payload.size + entry.order.sumOf {
            128L + if (it is StockSqlScalar.Text) it.value.length * 4L else 0L
        }
    }

    private class Sort(private val records: RuntimeHistoryColdRecords, private val id: Long,
        private val maxRunEntries: Int) {
        private var level = 0
        private var runs = 0L
        private var pendingLevel: Int? = null
        private var pendingRuns = 0L
        private var count = 0L
        private var kinds: List<Boolean>? = null
        private val readers = mutableSetOf<RunReader>()
        private var memoryRun: List<Loan>? = null

        private fun key(atLevel: Int, run: Long): ByteArray =
            "runtime-order/v1/$id/$atLevel/$run".encodeToByteArray()

        private fun shape(entry: Entry) {
            val actual = entry.order.map { it is StockSqlScalar.Text }
            val expected = kinds
            if (expected == null) kinds = actual else historyShapeV2(actual == expected)
        }

        suspend fun build(input: suspend () -> Entry?) {
            val buffer = mutableListOf<Loan>()
            var bufferBytes = 0L
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (buffer.isNotEmpty() && !records.memory.tryMakeRoom(ENTRY_RESERVATION, RUN_SPILL_HEADROOM_BYTES)) {
                        flush(buffer)
                        bufferBytes = 0L
                    }
                    records.memory.reserve(ENTRY_RESERVATION)
                    var reservation = ENTRY_RESERVATION
                    var entry: Entry? = null
                    var transferred = false
                    try {
                        entry = input() ?: break
                        shape(entry)
                        historyShapeV2(count < Long.MAX_VALUE)
                        val retained = retainedBytes(entry)
                        historyCapacityV2(retained in 1..ENTRY_RESERVATION)
                        count++
                        records.memory.release(ENTRY_RESERVATION - retained)
                        reservation = retained
                        buffer += Loan(entry, count, records.memory, retained)
                        bufferBytes += retained
                        transferred = true
                    } finally {
                        if (!transferred) { entry?.clear(); records.memory.release(reservation) }
                    }
                    if (buffer.size == maxRunEntries || bufferBytes > RUN_BYTES - ENTRY_RESERVATION) {
                        flush(buffer)
                        bufferBytes = 0L
                    }
                }
                if (runs == 0L && buffer.isNotEmpty()) {
                    buffer.sortWith(Comparator { a, b -> compareLoans(a, b) })
                    memoryRun = buffer.toList()
                    buffer.clear()
                } else if (buffer.isNotEmpty()) flush(buffer)
            } finally { buffer.forEach { it.close() }; buffer.clear() }
            while (runs > 1) {
                historyShapeV2(level < 63)
                pendingLevel = level + 1; pendingRuns = 0
                var first = 1L
                while (true) {
                    val second = if (first < runs) first + 1 else null
                    pendingRuns++ // Includes a partially written run in failure cleanup.
                    merge(first, second, pendingRuns)
                    if (second == null || second == runs) break
                    first = second + 1
                }
                level = checkNotNull(pendingLevel); runs = pendingRuns
                pendingLevel = null; pendingRuns = 0
            }
        }

        private inner class WriteBatch(private val key: ByteArray) {
            private val entries = ArrayList<SelfOwnedNativeHistoryDataEntry>()
            private val ownedPayloads = ArrayList<ByteArray>()
            private var batchBytes = 0L
            private var reservedBytes = 0L

            suspend fun add(sequence: Long, payload: ByteArray) {
                var owned = true
                try {
                    val entryBytes = key.size.toLong() + payload.size
                    val entryReserve = entryBytes + 128L
                    if (entries.isNotEmpty() && (entries.size == WRITE_BATCH_COUNT ||
                            entries.size == SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT ||
                            batchBytes + entryBytes > WRITE_BATCH_BYTES ||
                            batchBytes + entryBytes > SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES ||
                            !records.memory.tryMakeRoom(entryReserve, WRITE_BATCH_HEADROOM_BYTES))) {
                        flush()
                    }
                    val entry = SelfOwnedNativeHistoryDataEntry(PARTITION, key, sequence, 0, payload)
                    records.memory.reserve(entryReserve)
                    entries += entry
                    ownedPayloads += payload
                    owned = false
                    batchBytes += entryBytes
                    reservedBytes += entryReserve
                } finally {
                    if (owned) payload.fill(0)
                }
            }

            suspend fun flush() {
                if (entries.isEmpty()) return
                try {
                    records.appendBatch(entries)
                } finally {
                    clear()
                }
            }

            fun clear() {
                // Only clear owned entry payloads; the shared key belongs to the caller's finally block.
                for (bytes in ownedPayloads) bytes.fill(0)
                ownedPayloads.clear()
                entries.clear()
                batchBytes = 0L
                if (reservedBytes > 0L) {
                    records.memory.release(reservedBytes)
                    reservedBytes = 0L
                }
            }
        }

        private suspend fun flush(buffer: MutableList<Loan>) {
            buffer.sortWith(Comparator { a, b -> compareLoans(a, b) })
            historyShapeV2(runs < Long.MAX_VALUE)
            val runKey = key(level, ++runs)
            val batch = WriteBatch(runKey)
            try {
                batch.add(0L, encodeHeader(buffer.size.toLong()))
                for ((at, value) in buffer.withIndex()) batch.add(at + 1L, encodeLoan(value))
                batch.flush()
            } finally {
                batch.clear()
                runKey.fill(0)
                buffer.forEach { it.close() }
                buffer.clear()
            }
        }

        private suspend fun merge(first: Long, second: Long?, output: Long) {
            val leftKey = key(level, first)
            val rightKey = second?.let { key(level, it) }
            val outputKey = key(checkNotNull(pendingLevel), output)
            val batch = WriteBatch(outputKey)
            try {
                val left = openRun(leftKey)
                val right = rightKey?.let { openRun(it) }
                var a = left.nextLoan(); var b = right?.nextLoan()
                var written = 0L
                while (a != null || b != null) {
                    currentCoroutineContext().ensureActive()
                    val takeLeft = b == null || a != null && compareLoans(a, b) <= 0
                    val chosen = checkNotNull(if (takeLeft) a else b)
                    historyShapeV2(written < Long.MAX_VALUE)
                    batch.add(++written, encodeLoan(chosen))
                    if (takeLeft) a = left.nextLoan() else b = checkNotNull(right).nextLoan()
                }
                batch.add(0L, encodeHeader(written))
                batch.flush()
                left.close(); right?.close()
                records.discardDerived(leftKey)
                if (rightKey != null) records.discardDerived(rightKey)
            } finally { batch.clear(); leftKey.fill(0); rightKey?.fill(0); outputKey.fill(0) }
        }

        private fun encodeLoan(loan: Loan): ByteArray {
            records.memory.reserve(CODEC_RESERVATION)
            val out = try { HistoryBinaryWriterV2(MAX_ENTRY_BYTES) }
                catch (failure: Throwable) { records.memory.release(CODEC_RESERVATION); throw failure }
            return try {
                out.int(1); out.long(loan.position); out.int(loan.entry.order.size)
                for (scalar in loan.entry.order) when (scalar) {
                    is StockSqlScalar.Number -> { out.byte(0); out.long(scalar.value) }
                    is StockSqlScalar.Text -> {
                        out.byte(1)
                        val bytes = textBytes(scalar.value)
                        try { out.bytes(bytes, MAX_TEXT_BYTES) } finally { bytes.fill(0) }
                    }
                }
                out.bytes(loan.entry.payload, MAX_LOCATOR_BYTES)
                out.finish()
            } finally { out.clear(); records.memory.release(CODEC_RESERVATION) }
        }

        private fun encodeHeader(entries: Long): ByteArray {
            historyShapeV2(entries in 1..count)
            records.memory.reserve(CODEC_RESERVATION)
            val out = try { HistoryBinaryWriterV2(12) }
                catch (failure: Throwable) { records.memory.release(CODEC_RESERVATION); throw failure }
            return try {
                out.int(1); out.long(entries)
                out.finish()
            } finally { out.clear(); records.memory.release(CODEC_RESERVATION) }
        }

        private suspend fun openRun(key: ByteArray): RunReader {
            historyCapacityV2(readers.size < 2)
            val expected = records.withSmallPayload(PARTITION, key, 0L, 0, 12) { bytes ->
                val raw = bytes ?: malformed()
                val input = HistoryBinaryReaderV2(raw, 12)
                try {
                    historyShapeV2(input.int() == 1)
                    input.long().also { historyShapeV2(it in 1..count); input.end() }
                } finally { input.clear() }
            }
            return RunReader(key.copyOf(), expected).also { readers += it }
        }

        private inner class RunReader(private val runKey: ByteArray, val expected: Long) {
            private var seen = 0L
            private var loaded = 0L
            private var nextSequence = 1L
            private var exhausted = false
            private var current: Loan? = null
            private val buffered = ArrayDeque<Loan>()
            private var closed = false
            private var failed = false

            private suspend fun refill() {
                var received = 0
                try {
                    records.visitOrderedRangePayloads(PARTITION, runKey, nextSequence, 0,
                        READ_BATCH_ENTRIES, MAX_ENTRY_BYTES, READ_BATCH_BYTES) { seq, ord, bytes ->
                        received++
                        historyShapeV2(loaded < expected && seq == nextSequence && ord == 0)
                        historyCapacityV2(bytes.size <= MAX_ENTRY_BYTES)
                        records.memory.reserve(ENTRY_RESERVATION)
                        var reservation = ENTRY_RESERVATION
                        var entry: Entry? = null
                        var transferred = false
                        try {
                            val input = HistoryBinaryReaderV2(bytes, MAX_ENTRY_BYTES)
                            val position: Long
                            val value: Entry
                            try {
                                historyShapeV2(input.int() == 1)
                                position = input.long(); historyShapeV2(position in 1..count)
                                val size = input.int(); historyShapeV2(size in 0..MAX_SCALARS)
                                val order = List(size) { when (input.byte()) {
                                    0 -> StockSqlScalar.Number(input.long())
                                    1 -> {
                                        val text = input.bytes(MAX_TEXT_BYTES)
                                        try { StockSqlScalar.Text(decodeText(text)) } finally { text.fill(0) }
                                    }
                                    else -> malformed()
                                } }
                                val payload = input.bytes(MAX_LOCATOR_BYTES)
                                try {
                                    input.end()
                                    value = Entry(order, payload).also { entry = it; shape(it) }
                                } catch (failure: Throwable) { payload.fill(0); throw failure }
                            } finally { input.clear() }
                            val retained = retainedBytes(value)
                            historyCapacityV2(retained in 1..ENTRY_RESERVATION)
                            records.memory.release(ENTRY_RESERVATION - retained)
                            reservation = retained
                            buffered.addLast(Loan(value, position, records.memory, retained))
                            loaded++
                            nextSequence = seq + 1L
                            transferred = true
                        } finally {
                            if (!transferred) { entry?.clear(); records.memory.release(reservation) }
                        }
                    }
                    if (received == 0) exhausted = true
                } catch (failure: Throwable) {
                    while (buffered.isNotEmpty()) buffered.removeFirst().close()
                    throw failure
                }
            }

            suspend fun nextLoan(): Loan? {
                historyShapeV2(!closed && !failed)
                current?.close(); current = null
                return try {
                    if (buffered.isEmpty() && !exhausted) refill()
                    if (buffered.isEmpty()) {
                        historyShapeV2(seen == expected)
                        return null
                    }
                    val loan = buffered.removeFirst()
                    current = loan
                    seen++
                    loan
                } catch (failure: Throwable) { failed = true; throw failure }
            }

            suspend fun close(): Unit = withContext(NonCancellable) {
                if (closed) return@withContext
                closed = true
                try {
                    current?.close()
                    while (buffered.isNotEmpty()) buffered.removeFirst().close()
                } finally {
                    current = null
                    runKey.fill(0)
                    readers.remove(this@RunReader)
                }
            }
        }

        suspend fun result(): RuntimeHistoryColdCursor<Entry> {
            val reader = if (runs == 0L) null else {
                val runKey = key(level, 1)
                try { openRun(runKey).also { historyShapeV2(it.expected == count) } } finally { runKey.fill(0) }
            }
            return object : RuntimeHistoryColdCursor<Entry> {
                private var closed = false
                private var disposing = false
                private var offset = 0
                override suspend fun next(): Entry? {
                    currentCoroutineContext().ensureActive(); historyShapeV2(!closed && !disposing)
                    val buffered = memoryRun ?: return reader?.nextLoan()?.entry
                    if (offset > 0) buffered[offset - 1].close()
                    if (offset == buffered.size) return null
                    return buffered[offset++].entry
                }
                override suspend fun close() {
                    if (closed) return
                    disposing = true
                    discard()
                    closed = true
                }
            }
        }

        suspend fun discard(): Unit = withContext(NonCancellable) {
            memoryRun?.forEach { it.close() }
            memoryRun = null
            var failure: Throwable? = null
            for (reader in readers.toList()) try { reader.close() } catch (caught: Throwable) {
                if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
            }
            // If guarded cleanup is unavailable, the owning workspace's actual terminal
            // close must reclaim the scratch. Never turn a cleanup error into success.
            failure?.let { throw it }
            discardLevel(level, runs)
            pendingLevel?.let { discardLevel(it, pendingRuns) }
            runs = 0; pendingLevel = null; pendingRuns = 0; kinds = null
        }

        private suspend fun discardLevel(atLevel: Int, entries: Long) {
            var run = 1L
            while (run <= entries) {
                val runKey = key(atLevel, run)
                try { records.discardDerived(runKey) } finally { runKey.fill(0) }
                if (run == entries) break
                run++
            }
        }
    }

    private fun compareLoans(left: Loan, right: Loan): Int =
        compare(left.entry.order, right.entry.order).let { if (it == 0) left.position.compareTo(right.position) else it }

    private fun validateOrder(order: List<StockSqlScalar>) {
        historyCapacityV2(order.size <= MAX_SCALARS)
        for (scalar in order) if (scalar is StockSqlScalar.Text) textBytes(scalar.value).fill(0)
    }

    private fun textBytes(value: String): ByteArray {
        historyCapacityV2(value.length <= MAX_TEXT_BYTES)
        val bytes = try { value.encodeToByteArray(throwOnInvalidSequence = true) } catch (_: Exception) { malformed() }
        if (bytes.size > MAX_TEXT_BYTES) { bytes.fill(0); historyCapacityV2(false) }
        return bytes
    }

    private fun decodeText(bytes: ByteArray): String =
        try { bytes.decodeToString(throwOnInvalidSequence = true) } catch (_: Exception) { malformed() }

    private fun malformed(): Nothing = throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
}
