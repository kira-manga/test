package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/** One complete source-owned DATA transcript and its index. Earlier originals are
 * rejoined by a separate chronological scanner, not reconstructed from a joined flag.
 * Every loan retains its genuine business/authorization owner until the caller closes it. */
internal class RuntimeHistoryColdReplay(
    val transcript: RuntimeHistoryColdTranscript,
    val index: RuntimeHistoryColdIndex,
    private val producer: RuntimeHistoryBusinessProducer,
    private val stockCodec: StockCanonicalProjectionV2,
    val readmissionSource: NativeDeviceReadmissionHistoryReadV1? = null,
) : RuntimeHistoryColdOriginalRejoin {
    val session: SelfOwnedNativeHistoryReadSession get() = transcript.session

    init { historyShapeV2(index.session === session && (readmissionSource == null || readmissionSource.session === session)) }

    class CheckedCensus(val first: Long, val passEnd: Long, val rows: Long, val encodedBytes: Long,
        val receiptEvents: Long)

    private val checkedCensus = mutableMapOf<RuntimeHistoryTableV2, CheckedCensus>()

    // The enclosing scanner supplies these positions only after consuming each
    // complete table and its boundary from this same sealed native transcript.
    // Earlier-original replays share only the checked, unprotected census
    // ranges (full startup still enforces food/stock census writer closure).
    fun recordCensus(table: RuntimeHistoryTableV2, first: Long, passEnd: Long, rows: Long, encodedBytes: Long,
        receiptEvents: Long, foodCensusHeld: Boolean) {
        val aggregate = table == RuntimeHistoryTableV2.AGGREGATE
        val businessRows = aggregate || table == RuntimeHistoryTableV2.CLAIM
        if (!reusesFixedCensus(table) && !businessRows) return
        historyShapeV2(first in 1..passEnd && passEnd <= transcript.itemCount && rows == passEnd - first &&
            encodedBytes >= 0L && (!aggregate || receiptEvents in 0L..rows) && table !in checkedCensus)
        checkedCensus[table] = CheckedCensus(first, passEnd, rows, encodedBytes, if (aggregate) receiptEvents else 0L)
    }

    fun census(table: RuntimeHistoryTableV2): CheckedCensus? = checkedCensus[table]

    override suspend fun byOperation(requestingJoin: RuntimeBusinessHistoryJoin,
        before: RuntimeBusinessHistoryJoin.CommandCapture, operationId: OperationId): RuntimeHistoryColdOriginalLoan? {
        requestingJoin.requireColdRejoinRequest(before)
        val sequence = index.sequenceForOperation(operationId) ?: return null
        if (sequence >= before.header.sequence) return null
        val loan = bySequence(requestingJoin, before, sequence) ?: malformed()
        return try {
            historyShapeV2(loan.capture.producer.operationId == operationId)
            loan
        } catch (failure: Throwable) { closeAfter(failure) { loan.close() }; throw failure }
    }

    override suspend fun bySequence(requestingJoin: RuntimeBusinessHistoryJoin,
        before: RuntimeBusinessHistoryJoin.CommandCapture, sequence: Long): RuntimeHistoryColdOriginalLoan? {
        requestingJoin.requireColdRejoinRequest(before)
        historyShapeV2(sequence > 1L && sequence < before.header.sequence && before.scope ==
            session.original.record.allocation.coordinates.scope)
        return acquireOriginal(sequence) { header, _ ->
            historyShapeV2(header.commandEpoch == before.header.commandEpoch &&
                header.assignmentId == before.header.assignmentId && header.scope == before.header.scope)
        }
    }

    override suspend fun byCurrentFoodSequence(requestingJoin: RuntimeBusinessHistoryJoin,
        sequence: Long): RuntimeHistoryColdOriginalLoan? {
        val head = requestingJoin.requireColdCurrentFoodRejoin(this, session)
        historyShapeV2(sequence > 1L && sequence <= head.historySequence)
        val coordinates = session.original.record.allocation.coordinates
        return acquireOriginal(sequence) { header, eventDigest ->
            historyShapeV2(header.scope == coordinates.scope.storageKey() &&
                header.assignmentId == coordinates.assignmentId && header.commandEpoch == head.commandEpoch &&
                header.installationGenesisDigest == head.installationGenesisDigest &&
                header.commandSequence <= head.commandSequence)
            if (sequence == head.historySequence) historyShapeV2(
                NativeHistoryRecordedHeadV2(header.sequence, eventDigest, header.installationGenesisDigest,
                    header.commandEpoch, header.commandSequence, header.commandDigest,
                    header.roleCommitment, header.recoveryCommitment) == head)
        }
    }

    private class SharedOriginal(val owner: RuntimeHistoryColdReplayLoan, val context: CoroutineContext) {
        var borrowers = 0
    }
    private val activeOriginals = mutableMapOf<Long, SharedOriginal>()
    // These are live proof owners from this one read. Each idle owner has
    // released its earlier loans. The shared byte, command and version budget
    // retires the oldest idle owner when a new reservation needs its space.
    private val idleOriginals = linkedMapOf<Long, SharedOriginal>()
    private var mainScanHighSequence = 0L
    private var directReplayDepth = 0
    private var chronologicalReplayDepth = 0

    init {
        val memory = transcript.records.memory
        historyShapeV2(memory.reclaimIdleOriginal == null)
        memory.reclaimIdleOriginal = ::retireOldestIdleOriginal
        memory.activeOriginalsCount = { activeOriginals.size }
        memory.idleOriginalsCount = { idleOriginals.size }
    }

    // Callers must first prove that their requesting command is still active
    // and that this sequence belongs to their exact earlier cut. Only a fully
    // joined, still-live owner in this same native read can be borrowed again.
    private suspend fun acquireOriginal(sequence: Long,
        requireSource: (RuntimeHistoryEventHeaderV2, PayloadDigest) -> Unit): RuntimeHistoryColdOriginalLoan? {
        val context = currentCoroutineContext()
        activeOriginals[sequence]?.let { active ->
            if (active.context == context) {
                val capture = active.owner.capture
                historyShapeV2(active.owner.session === session && capture.joined && capture.header.sequence == sequence)
                requireSource(capture.header, capture.eventDigest)
                return borrowFrom(sequence, active, activeOriginals, idleOriginals)
            }
            retireIdleOriginal(sequence, active)
        }
        val range = index.eventRange(sequence) ?: return null
        val target = readTarget(range)
        var failure: Throwable? = null
        val owner = try {
            historyShapeV2(target.header.sequence == sequence)
            requireSource(target.header, target.eventDigest)
            val useDirect = directReplayDepth < MAX_DIRECT_REPLAY_DEPTH ||
                (sequence <= SMALL_DIRECT_REPLAY_SEQUENCE && directReplayDepth < MAX_SMALL_DIRECT_REPLAY_DEPTH)
            if (useDirect) {
                directReplayDepth++
                try {
                    RuntimeHistoryScanner.replayEarlierOrdinary(this, producer, stockCodec, target)
                } finally {
                    directReplayDepth--
                }
            } else {
                historyCapacityV2(chronologicalReplayDepth < MAX_CHRONOLOGICAL_REPLAY_DEPTH)
                chronologicalReplayDepth++
                try {
                    RuntimeHistoryScanner.replayEarlierChronological(this, producer, stockCodec, target)
                } finally {
                    chronologicalReplayDepth--
                }
            }
        } catch (caught: Throwable) {
            failure = caught
            throw caught
        } finally {
            if (failure != null) closeAfter(failure) { target.close() }
        }
        return try {
            historyShapeV2(owner.session === session && owner.capture.joined &&
                owner.capture.header.sequence == sequence && sequence !in activeOriginals)
            val shared = SharedOriginal(owner, context)
            activeOriginals[sequence] = shared
            borrowFrom(sequence, shared, activeOriginals, idleOriginals)
        } catch (caught: Throwable) {
            if (activeOriginals[sequence]?.owner === owner) activeOriginals.remove(sequence)
            closeAfter(caught) { owner.close() }
            throw caught
        }
    }

    private fun borrowFrom(sequence: Long, shared: SharedOriginal,
        activeMap: MutableMap<Long, SharedOriginal>,
        idleMap: LinkedHashMap<Long, SharedOriginal>): RuntimeHistoryColdOriginalLoan {
        historyShapeV2(activeMap[sequence] === shared)
        historyCapacityV2(shared.borrowers < Int.MAX_VALUE)
        idleMap.remove(sequence)
        val borrower = object : RuntimeHistoryColdOriginalLoan {
            private var closed = false
            private fun active(): RuntimeHistoryColdOriginalLoan {
                historyShapeV2(!closed && activeMap[sequence] === shared)
                return shared.owner
            }

            override val session: SelfOwnedNativeHistoryReadSession get() = active().session
            override val capture: RuntimeBusinessHistoryJoin.CommandCapture get() = active().capture
            override val original: RetainedOriginalV2 get() = active().original

            override suspend fun close(): Unit = withContext(NonCancellable) {
                if (closed) return@withContext
                historyShapeV2(activeMap[sequence] === shared && shared.borrowers > 0)
                closed = true
                shared.borrowers--
                if (shared.borrowers == 0) {
                    try { shared.owner.settleEarlierLoans() }
                    catch (failure: Throwable) {
                        activeMap.remove(sequence)
                        closeAfter(failure) { shared.owner.close() }
                        throw failure
                    }
                    idleMap[sequence] = shared
                }
            }
        }
        shared.borrowers++
        return borrower
    }

    /** Scoped sliding window for one chronological earlier-target warmup scanner.
     * Local retained originals keep proofs owned by that warmup scanner and are
     * completely retired before the warmup scanner hands back its target loan. */
    internal inner class WarmupScope : RuntimeHistoryColdOriginalRejoin {
        private val localActive = mutableMapOf<Long, SharedOriginal>()
        private val localIdle = linkedMapOf<Long, SharedOriginal>()
        private var previousReclaim: (() -> Boolean)? = null
        private var installed = false

        fun install() {
            historyShapeV2(!installed)
            val memory = transcript.records.memory
            previousReclaim = memory.reclaimIdleOriginal
            memory.reclaimIdleOriginal = ::reclaimFromWarmupOrOuter
            installed = true
        }

        private fun reclaimFromWarmupOrOuter(): Boolean =
            retireOldestLocalIdle() || (previousReclaim?.invoke() == true)

        override suspend fun byOperation(requestingJoin: RuntimeBusinessHistoryJoin,
            before: RuntimeBusinessHistoryJoin.CommandCapture, operationId: OperationId): RuntimeHistoryColdOriginalLoan? {
            requestingJoin.requireColdRejoinRequest(before)
            val sequence = index.sequenceForOperation(operationId) ?: return null
            if (sequence >= before.header.sequence) return null
            val loan = bySequence(requestingJoin, before, sequence) ?: malformed()
            return try {
                historyShapeV2(loan.capture.producer.operationId == operationId)
                loan
            } catch (failure: Throwable) { closeAfter(failure) { loan.close() }; throw failure }
        }

        override suspend fun bySequence(requestingJoin: RuntimeBusinessHistoryJoin,
            before: RuntimeBusinessHistoryJoin.CommandCapture, sequence: Long): RuntimeHistoryColdOriginalLoan? {
            requestingJoin.requireColdRejoinRequest(before)
            historyShapeV2(sequence > 1L && sequence < before.header.sequence && before.scope ==
                session.original.record.allocation.coordinates.scope)
            val context = currentCoroutineContext()
            localActive[sequence]?.let { active ->
                if (active.context == context) {
                    val capture = active.owner.capture
                    historyShapeV2(active.owner.session === session && capture.joined && capture.header.sequence == sequence)
                    historyShapeV2(capture.header.commandEpoch == before.header.commandEpoch &&
                        capture.header.assignmentId == before.header.assignmentId && capture.header.scope == before.header.scope)
                    return borrowFrom(sequence, active, localActive, localIdle)
                }
                retireLocalIdle(sequence, active)
            }
            return this@RuntimeHistoryColdReplay.bySequence(requestingJoin, before, sequence)
        }

        override suspend fun byCurrentFoodSequence(requestingJoin: RuntimeBusinessHistoryJoin,
            sequence: Long): RuntimeHistoryColdOriginalLoan? =
            this@RuntimeHistoryColdReplay.byCurrentFoodSequence(requestingJoin, sequence)

        suspend fun retainCompletedRetailOriginal(owner: RuntimeHistoryColdReplayLoan, selfContained: Boolean = false) {
            if (selfContained) {
                val sequence = owner.capture.header.sequence
                if (sequence in activeOriginals) {
                    owner.close()
                    return
                }
                retainWarmupPromotedOriginal(owner)
                return
            }
            var retained = false
            var failure: Throwable? = null
            try {
                val context = currentCoroutineContext()
                val capture = owner.capture
                val sequence = capture.header.sequence
                historyShapeV2(owner.session === session && capture.joined &&
                    sequence > 1L && sequence !in localActive && sequence !in localIdle)
                val shared = SharedOriginal(owner, context)
                localActive[sequence] = shared
                localIdle[sequence] = shared
                while (localIdle.size > MAX_WARMUP_IDLE_ORIGINALS && retireOldestLocalIdle()) {
                    // Keep the warmup window compact so nested memory stays bounded.
                }
                retained = true
            } catch (caught: Throwable) { failure = caught; throw caught }
            finally { if (!retained) closeAfter(failure) { owner.close() } }
        }

        private fun retireLocalIdle(sequence: Long, shared: SharedOriginal) {
            historyShapeV2(shared.borrowers == 0 && localIdle[sequence] === shared && localActive[sequence] === shared)
            localIdle.remove(sequence)
            localActive.remove(sequence)
            shared.owner.retireSettled()
        }

        private fun retireOldestLocalIdle(): Boolean {
            val entry = localIdle.entries.firstOrNull() ?: return false
            retireLocalIdle(entry.key, entry.value)
            return true
        }

        fun closeLocalLoans() {
            var failure: Throwable? = null
            if (installed) {
                transcript.records.memory.reclaimIdleOriginal = previousReclaim
                previousReclaim = null
                installed = false
            }
            for ((sequence, shared) in localIdle.toList()) {
                try { retireLocalIdle(sequence, shared) }
                catch (caught: Throwable) {
                    if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
                }
            }
            failure?.let { throw it }
            historyShapeV2(localActive.isEmpty())
        }
    }

    private suspend fun retainWarmupPromotedOriginal(owner: RuntimeHistoryColdReplayLoan) {
        var retained = false
        var failure: Throwable? = null
        try {
            val context = currentCoroutineContext()
            val capture = owner.capture
            val sequence = capture.header.sequence
            historyShapeV2(owner.session === session && capture.joined &&
                sequence > 1L && sequence !in activeOriginals && sequence !in idleOriginals)
            val shared = SharedOriginal(owner, context)
            activeOriginals[sequence] = shared
            idleOriginals[sequence] = shared
            while (idleOriginals.size > MAX_IDLE_ORIGINALS && retireOldestWarmupEvictable()) {
                // Evict stale entries outside the outer scan's protected head window first
                // so sweeping an old prefix never evicts the live outer scan head.
            }
            retained = true
        } catch (caught: Throwable) { failure = caught; throw caught }
        finally { if (!retained) closeAfter(failure) { owner.close() } }
    }

    suspend fun retainCompletedRetailOriginal(owner: RuntimeHistoryColdReplayLoan) {
        var retained = false
        var failure: Throwable? = null
        try {
            val context = currentCoroutineContext()
            val capture = owner.capture
            val sequence = capture.header.sequence
            historyShapeV2(owner.session === session && capture.joined &&
                sequence > 1L && sequence !in activeOriginals && sequence !in idleOriginals)
            if (sequence > mainScanHighSequence) mainScanHighSequence = sequence
            val shared = SharedOriginal(owner, context)
            activeOriginals[sequence] = shared
            idleOriginals[sequence] = shared
            while (idleOriginals.size > MAX_IDLE_ORIGINALS && retireOldestIdleOriginal()) {
                // Keep a bounded sliding window of newest verified originals so read cache
                // is never starved while recent food/stock owners survive traversal passes.
            }
            retained = true
        } catch (caught: Throwable) { failure = caught; throw caught }
        finally { if (!retained) closeAfter(failure) { owner.close() } }
    }

    private fun retireIdleOriginal(sequence: Long, shared: SharedOriginal) {
        historyShapeV2(shared.borrowers == 0 && idleOriginals[sequence] === shared && activeOriginals[sequence] === shared)
        idleOriginals.remove(sequence)
        activeOriginals.remove(sequence)
        shared.owner.retireSettled()
    }

    private fun retireOldestWarmupEvictable(): Boolean {
        val protectedMin = mainScanHighSequence - PROTECTED_MAIN_HEAD_WINDOW
        val victim = idleOriginals.entries.firstOrNull { it.key <= protectedMin }
            ?: idleOriginals.entries.firstOrNull()
            ?: return false
        retireIdleOriginal(victim.key, victim.value)
        return true
    }

    private fun retireOldestIdleOriginal(): Boolean = retireOldestWarmupEvictable()

    fun closeOriginalLoans() {
        transcript.records.memory.reclaimIdleOriginal = null
        transcript.records.memory.activeOriginalsCount = { 0 }
        transcript.records.memory.idleOriginalsCount = { 0 }
        var failure: Throwable? = null
        for ((sequence, shared) in idleOriginals.toList()) {
            try { retireIdleOriginal(sequence, shared) }
            catch (caught: Throwable) {
                if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
            }
        }
        failure?.let { throw it }
        historyShapeV2(activeOriginals.isEmpty())
    }

    /** Decoded target coordinates only. The later scanner consumes the actual C1,
     * native enrollment seeds and chronological authorization events before using it. */
    private suspend fun readTarget(range: RuntimeHistoryColdIndex.EventRange): RuntimeHistoryColdReplayTarget {
        val event = transcript.withItem(range.first) { item ->
            historyShapeV2(item.metadata.pass == NativeHistoryReadPassV2.EVENTS)
            ((item as? RuntimeHistoryReadItem.Row)?.row ?: malformed()).event()
        }
        val header = try { RuntimeHistoryCodecV2.decodeHeader(event.header) }
        finally { event.header.fill(0) }
        if (header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY) unavailable()
        val memory = transcript.records.memory
        var ownedBytes = RuntimeHistoryColdScanMemory.eventBytes(header)
        memory.reserve(ownedBytes)
        memory.replayTargetBytes += ownedBytes
        var retained = false
        var capsule: RuntimeHistoryCapsule? = null
        var nativeOriginal: RuntimeNativeOriginalImportEvidenceV1? = null
        var cursor: RuntimeHistoryColdTranscript.Cursor? = null
        var failure: Throwable? = null
        try {
            val actual = RuntimeHistoryCapsule(header).also { capsule = it }
            val rows = transcript.openCursor(range.first + 1, range.afterLast).also { cursor = it }
            while (true) {
                val item = rows.next() ?: break
                if (item is RuntimeHistoryReadItem.Row && item.metadata.pass == NativeHistoryReadPassV2.EVENT_CHUNKS) {
                    val chunk = item.row.chunk()
                    try { actual.append(chunk) } finally { chunk.bytes.fill(0) }
                }
            }
            actual.finish()
            val evidence = when {
                RuntimeCommandAuthorizationEvidenceCodec.hasProfile(actual.facts) ->
                    RuntimeCommandAuthorizationEvidenceCodec.decode(actual.facts).also {
                        if (it.actionApprovalId != null) unavailable()
                    }
                RuntimeNativeOriginalImportEvidenceCodec.hasProfile(actual.facts) -> {
                    val decoded = RuntimeNativeOriginalImportEvidenceCodec.decode(actual.facts)
                    nativeOriginal = decoded
                    if (!RuntimeBusinessHistoryJoin.supportsColdNativeOriginal(decoded)) unavailable()
                    null
                }
                else -> unavailable()
            }
            // Dispose input loans before transferring the target reservation. If
            // cursor cleanup fails, no unreachable target may retain that budget.
            rows.close(); cursor = null
            actual.clear(); capsule = null
            // Only the header and parsed evidence survive the target read. Keep
            // their charge while the earlier scanner owns its own working copy.
            val targetBytes = RuntimeHistoryColdScanMemory.earlierTargetBytes(header)
            historyShapeV2(targetBytes <= ownedBytes)
            memory.release(ownedBytes - targetBytes)
            memory.replayTargetBytes -= (ownedBytes - targetBytes)
            ownedBytes = targetBytes
            return RuntimeHistoryColdReplayTarget(header, PayloadDigest(event.eventDigest), evidence, range.afterLast,
                memory, ownedBytes, nativeOriginal).also { retained = true }
        } catch (caught: Throwable) { failure = caught; throw caught }
        finally {
            try { closeAfter(failure) { cursor?.close() } }
            finally {
                capsule?.clear()
                if (!retained) {
                    nativeOriginal?.canonicalRequirement?.bytes()?.fill(0)
                    nativeOriginal?.certificate?.bytes()?.fill(0)
                    memory.release(ownedBytes)
                    memory.replayTargetBytes -= ownedBytes
                }
            }
        }
    }

    private suspend fun closeAfter(primary: Throwable?, close: suspend () -> Unit) = withContext(NonCancellable) {
        try { close() } catch (failure: Throwable) {
            if (primary == null) throw failure
            if (primary !== failure) primary.addSuppressed(failure)
        }
    }

    private fun malformed(): Nothing = throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
    private fun unavailable(): Nothing = throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.UNRESOLVED_PROTOCOL)

    internal companion object {
        private const val MAX_IDLE_ORIGINALS = 240
        private const val PROTECTED_MAIN_HEAD_WINDOW = 192L
        private const val MAX_WARMUP_IDLE_ORIGINALS = 64
        private const val MAX_DIRECT_REPLAY_DEPTH = 3
        private const val SMALL_DIRECT_REPLAY_SEQUENCE = 32L
        private const val MAX_SMALL_DIRECT_REPLAY_DEPTH = 6
        private const val MAX_CHRONOLOGICAL_REPLAY_DEPTH = 16
        private val REUSABLE_CENSUS = setOf(RuntimeHistoryTableV2.OPERATION, RuntimeHistoryTableV2.JOURNAL, RuntimeHistoryTableV2.AUDIT,
            RuntimeHistoryTableV2.OUTBOX, RuntimeHistoryTableV2.JOURNAL_FRAGMENT, RuntimeHistoryTableV2.EVENT,
            RuntimeHistoryTableV2.ROW_VERSION, RuntimeHistoryTableV2.ROW_TIP, RuntimeHistoryTableV2.CHUNK,
            RuntimeHistoryTableV2.STATE_NODE, RuntimeHistoryTableV2.ORDINARY_COMMIT_WITNESS)
        fun reusesFixedCensus(table: RuntimeHistoryTableV2): Boolean = table in REUSABLE_CENSUS
    }
}

/** A bounded owned DATA target, not a historical authorization or native read proof.
 * Ordinary and native-original facts remain distinct. The latter can be authorized
 * only by the scanner's genuinely rejoined earlier Start and original native sources. */
internal class RuntimeHistoryColdReplayTarget(
    val header: RuntimeHistoryEventHeaderV2,
    val eventDigest: PayloadDigest,
    val evidence: RuntimeCommandAuthorizationEvidenceV1?,
    val afterLast: Long,
    private val memory: RuntimeHistoryColdMemory,
    private val bytes: Long,
    val nativeOriginal: RuntimeNativeOriginalImportEvidenceV1? = null,
) {
    private var closed = false

    init { historyShapeV2((evidence == null) != (nativeOriginal == null)) }

    fun select(header: RuntimeHistoryEventHeaderV2, digest: PayloadDigest,
        decoded: RuntimeCommandAuthorizationEvidenceV1): RuntimeCommandAuthorizationEvidenceV1 {
        historyShapeV2(!closed && nativeOriginal == null && this.header == header && eventDigest == digest && evidence == decoded)
        return checkNotNull(evidence)
    }

    /** Compare exact inert facts without fabricating an employee authorization object.
     * The caller retains its own decoded bytes; closing this target cannot clear a
     * scanner event or its independently copied command capture. */
    fun selectNative(header: RuntimeHistoryEventHeaderV2, digest: PayloadDigest,
        decoded: RuntimeNativeOriginalImportEvidenceV1): RuntimeNativeOriginalImportEvidenceV1 {
        val selected = nativeOriginal
        historyShapeV2(!closed && evidence == null && selected != null && this.header == header && eventDigest == digest)
        checkNotNull(selected)
        historyShapeV2(selected.scope == decoded.scope && selected.producer == decoded.producer &&
            selected.canonicalRequirement == decoded.canonicalRequirement && selected.certificate == decoded.certificate &&
            selected.provenance == decoded.provenance && selected.nativeRecordDigest == decoded.nativeRecordDigest &&
            selected.capturedChanges == decoded.capturedChanges)
        return decoded
    }

    fun close() {
        if (closed) return
        closed = true
        nativeOriginal?.canonicalRequirement?.bytes()?.fill(0)
        nativeOriginal?.certificate?.bytes()?.fill(0)
        memory.release(bytes)
        memory.replayTargetBytes -= bytes
    }
}
