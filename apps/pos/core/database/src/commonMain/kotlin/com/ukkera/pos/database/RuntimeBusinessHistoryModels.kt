package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryPhysicalCellV2
import com.ukkera.pos.security.SelfOwnedNativeHistoryReadSession
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class RuntimeBusinessHistoryJoinOutcome {
    JOINED,
    UNQUALIFIED_FINITE_APPROVAL_ABSENT,
    UNSUPPORTED,
}

/** Private copies of fragment DATA from a complete canonical traversal
 * in this read. Consumers of frames still run the complete ordered parser. */
internal class ColdFragmentCopy(
    val root: JournalRootV2,
    private val store: RuntimeHistoryColdBusinessStore,
    private val reserved: Long,
) {
    private val fragments = ArrayList<ByteArray>()
    private var bytes = 0L

    fun append(payload: ByteArray) {
        historyShapeV2(fragments.size < root.fragmentCount && payload.size <= root.streamBytes - bytes)
        fragments += payload.copyOf()
        bytes += payload.size
    }

    suspend fun replay(consume: suspend (ByteArray) -> Unit) {
        historyShapeV2(fragments.size.toLong() == root.fragmentCount && bytes == root.streamBytes)
        for (fragment in fragments) consume(fragment)
    }

    /** Re-establish the chain of all bytes in the original complete copy. */
    suspend fun requireLiteralStream() {
        val chain = StockFragmentChainV2()
        var ordinal = 0L
        replay { payload ->
            currentCoroutineContext().ensureActive()
            historyShapeV2(ordinal + 1 == root.fragmentCount || payload.size == STOCK_JOURNAL_FRAGMENT_BYTES_V2)
            chain.append(ordinal++, payload)
        }
        val actual = chain.finish()
        historyShapeV2(ordinal == root.fragmentCount && actual.count == root.fragmentCount &&
            actual.bytes == root.streamBytes && actual.commitment == root.commitment)
    }

    fun clear() {
        fragments.forEach { it.fill(0) }
        fragments.clear()
        store.releaseFragmentCopy(reserved)
    }
}

internal class CompletedRetailOriginal(
    private val store: RuntimeHistoryColdBusinessStore,
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedOriginalV2.Legacy,
    private val reserved: Long,
    private val retireEmployeeProof: (() -> Unit)?,
) : RuntimeHistoryColdReplayLoan {
    private var captured: RuntimeBusinessHistoryJoin.CommandCapture? = capture
    private var literal: RetainedOriginalV2.Legacy? = original
    override val session: SelfOwnedNativeHistoryReadSession get() = store.session
    override val capture: RuntimeBusinessHistoryJoin.CommandCapture get() = captured ?: runtimeHistoryMalformed()
    override val original: RetainedOriginalV2 get() = literal ?: runtimeHistoryMalformed()

    override suspend fun settleEarlierLoans() {
        historyShapeV2(captured != null && literal != null)
    }

    override fun retireSettled() {
        val capture = this.capture
        val original = this.original as RetainedOriginalV2.Legacy
        captured = null
        literal = null
        var retireFailure: Throwable? = null
        try {
            try { retireEmployeeProof?.invoke() } catch (caught: Throwable) { retireFailure = caught }
            runtimeHistoryClearLegacyOriginal(original.evidence)
            capture.nativeOriginal?.canonicalRequirement?.bytes()?.fill(0)
            capture.nativeOriginal?.certificate?.bytes()?.fill(0)
            capture.clear()
        } finally {
            store.releaseOwnedCommand(capture.mutations.size)
            store.releaseOwnedBytes(reserved)
        }
        retireFailure?.let { throw it }
    }

    override suspend fun close() {
        if (captured != null) retireSettled()
    }
}

internal class ListCursor<T>(values: List<T>) : RuntimeHistoryColdCursor<T> {
    private var values: List<T>? = values
    private var at = 0

    override suspend fun next(): T? {
        val actual = values ?: runtimeHistoryMalformed()
        return if (at == actual.size) null else actual[at++]
    }

    override suspend fun close() { values = null }
}

internal class RangeClosure(
    private val query: StockQueryV2,
    private val expected: RuntimeHistoryColdCursor<StockIndexRecordV2>,
) {
    private val chain = StockRangeChainV2(query)
    private var ended = false

    suspend fun member(value: StreamedSourceObservationV2.StockMember) {
        historyShapeV2(!ended && value.query == query && value.ordinal == chain.count && value.record == expected.next())
        chain.append(value.record)
    }

    suspend fun end(value: StreamedSourceObservationV2.StockRange) {
        historyShapeV2(!ended && value.query == query && expected.next() == null && chain.finish() == value)
        ended = true
    }

    fun finish() { historyShapeV2(ended) }
    suspend fun close() = expected.close()
}

/** Exact rowid-ordered aggregate/claim membership, followed by canonical original
 * identifiers. A cold estate never reconstructs a plaintext estate/original list;
 * every original is genuinely rejoined only for the current scoped member. */
internal class EstateClosure(
    private val owner: RuntimeBusinessHistoryJoin,
    private val captured: RuntimeBusinessHistoryJoin.CommandCapture,
) {
    private val chain = StockEstateChainV2()
    private var terminal: StreamedSourceObservationV2.EstateEnd? = null
    private var phase = 0
    private var rows: RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>? = null
    private var operations: RuntimeHistoryColdCursor<OperationId>? = null
    private var previousRowId: Long? = null
    private var previousOperation: OperationId? = null

    suspend fun member(value: StreamedSourceObservationV2.EstateMember) {
        historyShapeV2(value.ordinal == chain.count)
        withNextActual { actual -> historyShapeV2(actual != null && actual == value.record) }
        chain.append(value.record)
    }

    fun end(value: StreamedSourceObservationV2.EstateEnd) {
        // Canonical estate.end precedes estate.member. Compare only after every
        // actual member and genuine original has reached its complete native EOF.
        historyShapeV2(terminal == null)
        terminal = value
    }

    suspend fun finish() {
        historyShapeV2(terminal != null)
        withNextActual { actual -> historyShapeV2(actual == null) }
        historyShapeV2(chain.finish() == terminal)
    }

    private suspend fun withNextActual(use: suspend (StockEstateRecordV2?) -> Unit) {
        while (phase < 2) {
            val table = if (phase == 0) RuntimeHistoryTableV2.AGGREGATE else RuntimeHistoryTableV2.CLAIM
            val cursor = rows ?: (owner.coldStore?.openBeforeRows(table, captured.header.sequence) ?:
                ListCursor(owner.beforeRows(table, captured.header.sequence))).also { rows = it }
            val mutation = cursor.next()
            if (mutation == null) {
                rows = null; owner.cleanupAfter(null) { cursor.close() }; phase++; previousRowId = null
                continue
            }
            historyShapeV2(mutation.seen && mutation.table == table && mutation.descriptor.sequence < captured.header.sequence &&
                mutation.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
            val rowId = checkNotNull(mutation.descriptor.afterRowId)
            historyShapeV2(previousRowId == null || rowId > checkNotNull(previousRowId)); previousRowId = rowId
            owner.withImage(mutation) { row ->
                if (table == RuntimeHistoryTableV2.AGGREGATE) owner.withAggregate(row) { aggregate ->
                    use(StockEstateRecordV2.Aggregate(aggregate.key, aggregate.revision, aggregate.schema, aggregate.payload, aggregate.digest))
                } else {
                    val claim = row.claim()
                    historyShapeV2(claim.scope == owner.scope.storageKey())
                    use(StockEstateRecordV2.Claim(ClaimKey(claim.namespace, claim.key), DomainId(claim.ownerId)))
                }
            }
            return
        }
        if (phase == 2) {
            val cursor = operations ?: (owner.coldStore?.openEarlierOperations(captured.header.sequence) ?: ListCursor(
                owner.captures.values.filter { it.header.sequence < captured.header.sequence }.sortedBy { it.producer.operationId.value }
                    .map { it.producer.operationId })).also { operations = it }
            val operationId = cursor.next()
            if (operationId == null) {
                operations = null; owner.cleanupAfter(null) { cursor.close() }; phase++
            } else {
                historyShapeV2(previousOperation == null || checkNotNull(previousOperation).value < operationId.value)
                previousOperation = operationId
                owner.withOriginalBefore(captured, operationId) { original ->
                    use(stockEstateOriginalV2(original ?: runtimeHistoryMalformed()))
                }
                return
            }
        }
        use(null)
    }

    suspend fun close() {
        val selectedRows = rows; rows = null
        val selectedOperations = operations; operations = null
        var failure: Throwable? = null
        try { selectedRows?.close() } catch (caught: Throwable) { failure = caught }
        try { selectedOperations?.close() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) checkNotNull(failure).addSuppressed(caught)
        }
        failure?.let { throw it }
    }
}

internal class ColdCurrentFoodCensus {
    val sources = mutableListOf<RuntimeHistoricalAggregateSource>()
    val writers = linkedMapOf<AggregateKey, OperationId>()
    val claims = linkedMapOf<ClaimKey, DomainId>()
    val rowsByWriter = linkedMapOf<OperationId, MutableMap<AggregateKey, StoredAggregate>>()
    val claimsByWriter = linkedMapOf<OperationId, MutableMap<ClaimKey, DomainId>>()

    fun clear() {
        sources.clear(); writers.clear(); claims.clear()
        rowsByWriter.values.forEach { it.clear() }; rowsByWriter.clear()
        claimsByWriter.values.forEach { it.clear() }; claimsByWriter.clear()
    }
}

private val RUNTIME_HISTORY_HEX_DIGITS = "0123456789abcdef".toCharArray()

internal fun runtimeHistoryToken(table: RuntimeHistoryTableV2, bytes: ByteArray): String {
    val prefix = table.tag.toString()
    val chars = CharArray(prefix.length + 1 + bytes.size * 2)
    for (i in prefix.indices) chars[i] = prefix[i]
    var out = prefix.length
    chars[out++] = ':'
    for (b in bytes) {
        val value = b.toInt() and 0xff
        chars[out++] = RUNTIME_HISTORY_HEX_DIGITS[value ushr 4]
        chars[out++] = RUNTIME_HISTORY_HEX_DIGITS[value and 0x0f]
    }
    return chars.concatToString()
}

internal fun runtimeHistoryTokenKey(table: RuntimeHistoryTableV2, value: String): ByteArray {
    val prefix = table.tag.toString() + ':'
    historyShapeV2(value.startsWith(prefix) && (value.length - prefix.length) % 2 == 0)
    val bytes = ByteArray((value.length - prefix.length) / 2)
    for (index in bytes.indices) {
        val start = prefix.length + index * 2
        val high = value[start].digitToIntOrNull(16) ?: runtimeHistoryMalformed()
        val low = value[start + 1].digitToIntOrNull(16) ?: runtimeHistoryMalformed()
        bytes[index] = ((high shl 4) or low).toByte()
    }
    return bytes
}

internal fun runtimeHistoryKeyToken(table: RuntimeHistoryTableV2, vararg values: String): String {
    val cells = values.map { text ->
        val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
        try { NativeHistoryPhysicalCellV2.Text(bytes) } finally { bytes.fill(0) }
    }
    return try {
        val bytes = RuntimeHistoryRowCodecV2.encodeKey(table, cells)
        try { runtimeHistoryToken(table, bytes) } finally { bytes.fill(0) }
    } finally { cells.forEach { it.clear() } }
}

internal fun runtimeHistoryAggregateToken(scope: BranchScope, key: AggregateKey): String =
    runtimeHistoryKeyToken(RuntimeHistoryTableV2.AGGREGATE, scope.storageKey(), key.kind, key.id.value)

internal fun runtimeHistoryClaimToken(scope: BranchScope, key: ClaimKey): String =
    runtimeHistoryKeyToken(RuntimeHistoryTableV2.CLAIM, scope.storageKey(), key.namespace, key.key)

internal fun runtimeHistoryOrdinalToken(scope: BranchScope, table: RuntimeHistoryTableV2, operation: OperationId, ordinal: Long): String {
    val scopeBytes = scope.storageKey().encodeToByteArray()
    val operationBytes = operation.value.encodeToByteArray()
    val scopeCell = NativeHistoryPhysicalCellV2.Text(scopeBytes)
    val operationCell = NativeHistoryPhysicalCellV2.Text(operationBytes)
    try {
        val bytes = RuntimeHistoryRowCodecV2.encodeKey(table,
            listOf(scopeCell, operationCell, NativeHistoryPhysicalCellV2.Integer(ordinal)))
        try { return runtimeHistoryToken(table, bytes) } finally { bytes.fill(0) }
    } finally {
        scopeCell.clear(); operationCell.clear()
        scopeBytes.fill(0); operationBytes.fill(0)
    }
}

internal fun runtimeHistoryProducerIdentity(original: RetainedOriginalV2): StreamedProducerIdentityV2 = when (original) {
    is RetainedOriginalV2.Legacy -> with(original.evidence) { StreamedProducerIdentityV2(operationId, command, originalActorId, semanticDigest) }
    is RetainedOriginalV2.Streamed -> original.evidence.identity.producer
}

internal fun runtimeHistoryRecordedAt(original: RetainedOriginalV2): UtcInstant = when (original) {
    is RetainedOriginalV2.Legacy -> original.evidence.recordedAt
    is RetainedOriginalV2.Streamed -> original.evidence.identity.recordedAt
}

internal fun runtimeHistoryClearLegacyOriginal(evidence: RetainedCommandEvidence) {
    evidence.normalized.bytes().fill(0)
    evidence.result.bytes().fill(0)
    for (write in evidence.aggregateWrites) write.payload.bytes().fill(0)
    for (job in evidence.jobs) job.body.bytes().fill(0)
}

internal fun runtimeHistoryFramedText(values: List<String>): ByteArray {
    val fields = values.map { it.encodeToByteArray(throwOnInvalidSequence = true) }
    return try { frame(fields) } finally { fields.forEach { it.fill(0) } }
}

internal fun runtimeHistoryFields(bytes: ByteArray): List<ByteArray> {
    val values = mutableListOf<ByteArray>(); var at = 0
    try {
        while (at < bytes.size) {
            historyShapeV2(bytes.size - at >= 4 && values.size < 1024)
            var size = 0L
            repeat(4) { size = (size shl 8) or (bytes[at++].toLong() and 255) }
            historyShapeV2(size <= bytes.size - at)
            val end = at + size.toInt(); values += bytes.copyOfRange(at, end); at = end
        }
        return values
    } catch (failure: Throwable) { values.forEach { it.fill(0) }; throw failure }
}

internal fun runtimeHistoryMalformed(): Nothing =
    throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)

internal fun runtimeHistoryUnavailable(): Nothing =
    throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.UNRESOLVED_PROTOCOL)
