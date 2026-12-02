package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryAnchorRecordV2
import com.ukkera.pos.security.NativeHistoryDeadlineArchiveCopyV1
import com.ukkera.pos.security.NativeHistoryDeadlineArchiveTreeV1
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import kotlin.time.TimeSource

/**
 * HELD, explicit internal qualification profile for the timed native deadline archive. There is no
 * public selector. Absent (null) is the default and leaves every frame, checkpoint and reader
 * exactly as before. [keep] is the retained watermark. A low diagnostic watermark lets a real
 * timed sale fixture exercise the cut without changing any frozen business request.
 */
internal class RuntimeNativeDeadlineArchiveProfileV1 private constructor(val keep: Int) {
    init { require(keep in 0..NativeHistoryDeadlineArchiveCopyV1.MAX_KEEP) }

    override fun toString(): String = "RuntimeNativeDeadlineArchiveProfileV1(keep=$keep)"

    companion object {
        fun heldCopyThenVerify(keep: Int = NativeHistoryDeadlineArchiveCopyV1.DEFAULT_KEEP): RuntimeNativeDeadlineArchiveProfileV1 =
            RuntimeNativeDeadlineArchiveProfileV1(keep)
    }
}

/** The settled native record supplies both cuts. Tests may supply the same calls over synthetic DATA. */
internal interface RuntimeNativeDeadlineArchiveSource {
    fun plan(keep: Int): NativeHistoryDeadlineArchiveCopyV1?
    fun requireReadback(pinnedParent: NativeHistoryRecordedHeadV2, keep: Int, stored: NativeHistoryDeadlineArchiveCopyV1.Stored)
    val retainedCount: Int

    companion object {
        fun of(record: NativeHistoryAnchorRecordV2): RuntimeNativeDeadlineArchiveSource = object : RuntimeNativeDeadlineArchiveSource {
            override fun plan(keep: Int) = NativeHistoryDeadlineArchiveCopyV1.plan(record, keep)
            override fun requireReadback(pinnedParent: NativeHistoryRecordedHeadV2, keep: Int,
                stored: NativeHistoryDeadlineArchiveCopyV1.Stored) =
                NativeHistoryDeadlineArchiveCopyV1.requireReadback(record, pinnedParent, keep, stored)
            override val retainedCount: Int get() = record.finalDeadlineDecisions.size
        }
    }
}

/**
 * Two successive real command cuts over one bounded batch in the authenticated SQLite state tree.
 *
 * - COPY (cut N+1): when the parent root holds no archive and the settled native record retains
 *   more than `keep` decisions, stage the oldest batch (canonical wire per ordinal), every new
 *   accumulator node and a head that pins the native parent the plan was cut against. The
 *   native record keeps every copied decision.
 * - VERIFY (the next eligible cut): read the copied head, rows and nodes back from the
 *   native-pinned parent root after the copy committed. Rebuild the copy cut's parent from
 *   native-pinned history, re-derive the same batch from the current native record and require
 *   the exact readback. Only then does the head advance to VERIFIED.
 * - VERIFIED: no further work. A future drop must start from this state; none exists here.
 *
 * The cut reads only the parent root, before the frame's writer mutates anything. The writer
 * stages the returned changes after every other parent-root read. A failure refuses the frame.
 */
internal object RuntimeNativeDeadlineArchiveCutV1 {
    enum class Outcome { NONE, COPIED, VERIFIED, ALREADY_VERIFIED }

    class Change(val key: RuntimeStateTreeKeyV1, val before: ByteArray?, val after: ByteArray?)

    class Planned(val outcome: Outcome, changes: List<Change>, val report: String) {
        private val staged = changes.toList()
        val changes: List<Change> get() = staged.toList()
    }

    private const val PHASE_COPIED = 1
    private const val PHASE_VERIFIED = 2
    private const val HEAD_DOMAIN = "ukkera.runtime-history/native-deadline-archive/head/v1"
    private const val MAX_HEAD_BYTES = 8_192
    private const val HEAD_FIELD = 0
    private const val ROW_FIELD = NativeHistoryDeadlineArchiveTreeV1.ROW_FIELD
    private const val NODE_FIELD = NativeHistoryDeadlineArchiveTreeV1.NODE_FIELD
    private const val MAX_PEAKS = 63
    private const val MAX_NODES = 2 * NativeHistoryDeadlineArchiveCopyV1.MAX_ROWS

    internal class Head(
        val phase: Int,
        val copiedAt: Long,
        val verifiedAt: Long,
        val keep: Int,
        val parent: NativeHistoryRecordedHeadV2,
        val afterCount: Long,
        val throughChild: Long,
        val rowCount: Int,
        val nodeCount: Int,
        peaks: List<PayloadDigest>,
    ) {
        val peaks: List<PayloadDigest> = peaks.toList()
        init {
            historyShapeV2(phase == PHASE_COPIED || phase == PHASE_VERIFIED)
            historyShapeV2(copiedAt > 2L && (if (phase == PHASE_COPIED) verifiedAt == 0L else verifiedAt > copiedAt))
            historyShapeV2(keep in 0..NativeHistoryDeadlineArchiveCopyV1.MAX_KEEP && parent.historySequence == copiedAt - 1L)
            historyShapeV2(rowCount in 1..NativeHistoryDeadlineArchiveCopyV1.MAX_ROWS && afterCount == rowCount.toLong() &&
                nodeCount in rowCount..MAX_NODES && this.peaks.size == afterCount.countOneBits() && this.peaks.size <= MAX_PEAKS &&
                throughChild in 2L..parent.historySequence)
        }
        fun verified(at: Long): Head = Head(PHASE_VERIFIED, copiedAt, at, keep, parent, afterCount, throughChild, rowCount, nodeCount, peaks)
    }

    fun headKey(): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.NATIVE_DEADLINE_ARCHIVE) { int32(HEAD_FIELD) }

    fun rowKey(ordinal: Long): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyV1.adoptVerified(NativeHistoryDeadlineArchiveTreeV1.rowKey(ordinal))

    fun nodeKey(height: Int, index: Long): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyV1.adoptVerified(NativeHistoryDeadlineArchiveTreeV1.nodeKey(height, index))

    private fun prefix(field: Int): RuntimeStateTreePrefixV1 =
        RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.NATIVE_DEADLINE_ARCHIVE) { int32(field) }

    /**
     * [pinnedCopyParent] rebuilds the copy cut's parent head from native-pinned history for the
     * given copy sequence. It never reads the stored head.
     */
    suspend fun prepare(
        profile: RuntimeNativeDeadlineArchiveProfileV1,
        sequence: Long,
        parent: NativeHistoryRecordedHeadV2,
        parentRoot: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
        source: RuntimeNativeDeadlineArchiveSource,
        pinnedCopyParent: suspend (copiedAt: Long) -> NativeHistoryRecordedHeadV2,
    ): Planned {
        historyShapeV2(sequence == parent.historySequence + 1L)
        val started = TimeSource.Monotonic.markNow()
        val headBytes = when (val point = RuntimeStateTreeV1.get(parentRoot, headKey(), nodes)) {
            RuntimeStateTreePointResultV1.Absent -> null
            is RuntimeStateTreePointResultV1.Present -> point.entry.copyValue()
        }
        if (headBytes == null) {
            val plan = source.plan(profile.keep)
            if (plan == null) return Planned(Outcome.NONE, emptyList(),
                report("NONE", sequence, null, source.retainedCount, profile.keep, 0, 0, started))
            historyShapeV2(plan.parent == parent)
            val rows = plan.rows()
            val planNodes = plan.nodes()
            try {
                historyShapeV2(rows.isNotEmpty() && planNodes.size in rows.size..MAX_NODES)
                rows.forEachIndexed { at, row -> historyShapeV2(row.ordinal == at.toLong()) }
                val head = Head(PHASE_COPIED, sequence, 0L, profile.keep, parent, plan.afterCount, plan.throughChild,
                    rows.size, planNodes.size, plan.peaks)
                val changes = ArrayList<Change>(1 + rows.size + planNodes.size)
                changes += Change(headKey(), null, encodeHead(head))
                for (row in rows) changes += Change(rowKey(row.ordinal), null, NativeHistoryDeadlineArchiveTreeV1.encodeRow(row))
                for (node in planNodes) changes += Change(nodeKey(node.height, node.index), null, node.digest.value.encodeToByteArray())
                return Planned(Outcome.COPIED, changes,
                    report("COPY", sequence, head, source.retainedCount, profile.keep, rows.size, planNodes.size, started))
            } finally { rows.forEach { it.clear() } }
        }
        val head = try { decodeHead(headBytes) } finally { headBytes.fill(0) }
        if (head.phase == PHASE_VERIFIED) return Planned(Outcome.ALREADY_VERIFIED, emptyList(),
            report("HELD_VERIFIED", sequence, head, source.retainedCount, profile.keep, 0, 0, started))
        historyShapeV2(head.copiedAt < sequence)
        // Native-pinned first: the stored head never selects its own parent.
        val pinned = pinnedCopyParent(head.copiedAt)
        historyShapeV2(pinned == head.parent)
        val rows = readRows(parentRoot, nodes, head.rowCount)
        try {
            val stored = NativeHistoryDeadlineArchiveCopyV1.Stored(head.parent, rows, readNodes(parentRoot, nodes, head.nodeCount),
                head.afterCount, head.throughChild, head.peaks)
            source.requireReadback(pinned, head.keep, stored)
        } finally { rows.forEach { it.clear() } }
        val before = encodeHead(head)
        val verified = head.verified(sequence)
        return Planned(Outcome.VERIFIED, listOf(Change(headKey(), before, encodeHead(verified))),
            report("VERIFY", sequence, verified, source.retainedCount, profile.keep, head.rowCount, head.nodeCount, started))
    }

    private suspend fun readRows(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1,
        count: Int): List<NativeHistoryDeadlineArchiveCopyV1.Row> {
        val rows = ArrayList<NativeHistoryDeadlineArchiveCopyV1.Row>(count)
        try {
            val scanned = RuntimeStateTreeV1.scanPrefix(root, prefix(ROW_FIELD), RuntimeStateTreeScanLimitsV1(count + 1), nodes) { entry ->
                val fields = RuntimeStateTreeKeyDecoderV1.decode(entry.key).fields
                historyShapeV2(fields.size == 2 && fields[0] == RuntimeStateTreeKeyFieldV1.Int64(ROW_FIELD.toLong()))
                val ordinal = (fields[1] as? RuntimeStateTreeKeyFieldV1.Int64)?.value
                historyShapeV2(ordinal == rows.size.toLong())
                val bytes = entry.copyValue()
                try { rows += NativeHistoryDeadlineArchiveTreeV1.decodeRow(checkNotNull(ordinal), bytes) }
                finally { bytes.fill(0) }
            }
            historyShapeV2(scanned.entryCount == count && !scanned.hasMore && rows.size == count)
            return rows
        } catch (failure: Throwable) { rows.forEach { it.clear() }; throw failure }
    }

    private suspend fun readNodes(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1,
        count: Int): List<NativeHistoryDeadlineArchiveCopyV1.Node> {
        val out = ArrayList<NativeHistoryDeadlineArchiveCopyV1.Node>(count)
        val scanned = RuntimeStateTreeV1.scanPrefix(root, prefix(NODE_FIELD), RuntimeStateTreeScanLimitsV1(count + 1), nodes) { entry ->
            val fields = RuntimeStateTreeKeyDecoderV1.decode(entry.key).fields
            historyShapeV2(fields.size == 3 && fields[0] == RuntimeStateTreeKeyFieldV1.Int64(NODE_FIELD.toLong()))
            val height = (fields[1] as? RuntimeStateTreeKeyFieldV1.Int64)?.value
            val index = (fields[2] as? RuntimeStateTreeKeyFieldV1.Int64)?.value
            historyShapeV2(height != null && height in 0L..62L && index != null && index >= 0L)
            out += NativeHistoryDeadlineArchiveCopyV1.Node(checkNotNull(height).toInt(), checkNotNull(index),
                PayloadDigest(historyUtf8V2(entry.unsafeValue())))
        }
        historyShapeV2(scanned.entryCount == count && !scanned.hasMore && out.size == count)
        return out
    }

    internal fun encodeHead(head: Head): ByteArray = HistoryBinaryWriterV2(MAX_HEAD_BYTES).run {
        text(HEAD_DOMAIN, 64)
        byte(head.phase); long(head.copiedAt); long(head.verifiedAt); int(head.keep)
        val parent = head.parent
        long(parent.historySequence); digest(parent.historyDigest); digest(parent.installationGenesisDigest)
        long(parent.commandEpoch); long(parent.commandSequence); digest(parent.commandDigest)
        digest(parent.roleCommitment); digest(parent.recoveryCommitment)
        long(head.afterCount); long(head.throughChild); int(head.rowCount); int(head.nodeCount)
        int(head.peaks.size); head.peaks.forEach { digest(it) }
        finish()
    }

    internal fun decodeHead(bytes: ByteArray): Head {
        val reader = HistoryBinaryReaderV2(bytes, MAX_HEAD_BYTES)
        try {
            historyShapeV2(reader.text(64) == HEAD_DOMAIN)
            val phase = reader.byte(); val copiedAt = reader.long(); val verifiedAt = reader.long(); val keep = reader.int()
            val parent = NativeHistoryRecordedHeadV2(reader.long(), reader.digest(), reader.digest(), reader.long(), reader.long(),
                reader.digest(), reader.digest(), reader.digest())
            val afterCount = reader.long(); val throughChild = reader.long(); val rowCount = reader.int(); val nodeCount = reader.int()
            val peakCount = reader.int(); historyShapeV2(peakCount in 0..MAX_PEAKS)
            val peaks = List(peakCount) { reader.digest() }
            reader.end()
            val head = Head(phase, copiedAt, verifiedAt, keep, parent, afterCount, throughChild, rowCount, nodeCount, peaks)
            val canonical = encodeHead(head)
            try { historyShapeV2(canonical.contentEquals(bytes)) } finally { canonical.fill(0) }
            return head
        } finally { reader.clear() }
    }

    private fun report(cut: String, sequence: Long, head: Head?, retained: Int, keep: Int, rows: Int, nodes: Int,
        started: TimeSource.Monotonic.ValueTimeMark): String =
        "POS_NATIVE_DEADLINE_ARCHIVE cut=$cut sequence=$sequence copiedAt=${head?.copiedAt ?: 0} " +
            "verifiedAt=${head?.verifiedAt ?: 0} parent=${head?.parent?.historySequence ?: 0} retained=$retained keep=$keep " +
            "rows=$rows nodes=$nodes afterCount=${head?.afterCount ?: 0} throughChild=${head?.throughChild ?: 0} " +
            "prepareUs=${started.elapsedNow().inWholeMicroseconds}"
}
