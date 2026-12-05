package com.ukkera.pos.security

/**
 * HELD internal-qualification view of one bounded [NativeHistoryDeadlineArchiveV1] handoff: the
 * oldest retained native deadline decisions beyond a watermark, their stable ordinals and every
 * new accumulator node, derived only from a settled native record. It is a copy plan, not a
 * retention change. Nothing here drops, rewrites or reorders [NativeHistoryAnchorRecordV2]'s
 * final deadline decisions, and no deadline reader consults the copy. Protected-final (approved
 * use) decisions are a separate kind and are never part of this batch.
 */
public class NativeHistoryDeadlineArchiveCopyV1 private constructor(
    private val handoff: NativeHistoryDeadlineArchiveV1.Handoff,
) {
    /** The native parent the plan was cut against. */
    public val parent: NativeHistoryRecordedHeadV2 get() = handoff.parent
    public val afterCount: Long get() = handoff.after.commitments.count
    public val throughChild: Long get() = handoff.after.throughChild
    public val peaks: List<PayloadDigest> get() = handoff.after.commitments.peaks

    /** Canonical archived wire of every copied decision, in ordinal order. */
    public fun rows(): List<Row> = handoff.rows.map { archived ->
        val wire = SelfOwnedNativeHistoryWireV2.encodeArchivedDeadlineDecision(archived.decision)
        try { Row(archived.ordinal, wire) } finally { wire.fill(0) }
    }

    /** Every newly complete accumulator subtree, at its stable coordinate. */
    public fun nodes(): List<Node> = handoff.nodes.map { (coordinate, digest) -> Node(coordinate.height, coordinate.index, digest) }

    public class Row(public val ordinal: Long, wire: ByteArray) {
        private val bytes = wire.copyOf()
        init { require(ordinal >= 0 && bytes.size in 1..MAX_ROW_WIRE_BYTES) }
        public fun copyWire(): ByteArray = bytes.copyOf()
        public fun clear() { bytes.fill(0) }
        override fun toString(): String = "NativeHistoryDeadlineArchiveCopyV1.Row([REDACTED])"
    }

    public data class Node(public val height: Int, public val index: Long, public val digest: PayloadDigest) {
        init { require(height in 0..62 && index >= 0) }
    }

    /** What core read back from its own authenticated store; untrusted until [requireReadback].
     * [parent] is the copy cut's parent as stored with the batch. */
    public class Stored(
        public val parent: NativeHistoryRecordedHeadV2,
        rows: List<Row>,
        nodes: List<Node>,
        public val afterCount: Long,
        public val throughChild: Long,
        peaks: List<PayloadDigest>,
    ) {
        public val rows: List<Row> = rows.toList()
        public val nodes: List<Node> = nodes.toList()
        public val peaks: List<PayloadDigest> = peaks.toList()
    }

    public companion object {
        public const val DEFAULT_KEEP: Int = NativeHistoryDeadlineArchiveV1.RETAINED_WATERMARK
        public const val MAX_ROWS: Int = NativeHistoryDeadlineArchiveV1.MAX_HANDOFF_DECISIONS
        public const val MAX_KEEP: Int = SelfOwnedNativeHistoryWireV2.MAX_FINAL_DEADLINE_DECISIONS
        public val MAX_ROW_WIRE_BYTES: Int = NativeHistoryFinalDecisionCapacity.MAX_DECISION_BYTES.toInt()

        /** First cut. Null when no more than [keep] decisions are retained. */
        public fun plan(record: NativeHistoryAnchorRecordV2, keep: Int): NativeHistoryDeadlineArchiveCopyV1? {
            require(record.pending == null)
            val parent = requireNotNull(record.parent)
            return plan(record.allocation.coordinates.scope, record.allocation.digest, parent, record.finalDeadlineDecisions, keep)
        }

        /**
         * Second cut. Re-derives the same bounded batch from the CURRENT settled native record,
         * against [pinnedParent], which the caller rebuilds from native-pinned history and not
         * from the stored copy; the stored parent must equal it. The retained list may only have
         * grown since the first cut, so the same oldest prefix is selected again. Any parent,
         * row, ordinal, node, peak, count or child-sequence difference refuses.
         */
        public fun requireReadback(
            record: NativeHistoryAnchorRecordV2,
            pinnedParent: NativeHistoryRecordedHeadV2,
            keep: Int,
            stored: Stored,
        ) {
            require(record.pending == null && record.parent != null)
            requireReadback(record.allocation.coordinates.scope, record.allocation.digest, record.finalDeadlineDecisions,
                pinnedParent, keep, stored)
        }

        internal fun plan(
            scope: BranchScope,
            allocation: PayloadDigest,
            parent: NativeHistoryRecordedHeadV2,
            retained: List<NativeHistoryFinalDeadlineDecision>,
            keep: Int,
        ): NativeHistoryDeadlineArchiveCopyV1? {
            require(keep in 0..MAX_KEEP)
            return NativeHistoryDeadlineArchiveV1.empty(scope, allocation, parent.installationGenesisDigest)
                .prepareHandoff(parent, retained, keep)?.let(::NativeHistoryDeadlineArchiveCopyV1)
        }

        internal fun requireReadback(
            scope: BranchScope,
            allocation: PayloadDigest,
            retained: List<NativeHistoryFinalDeadlineDecision>,
            pinnedParent: NativeHistoryRecordedHeadV2,
            keep: Int,
            stored: Stored,
        ) {
            require(keep in 0..MAX_KEEP && stored.rows.size in 1..MAX_ROWS)
            // The append-only native list is ordered by child sequence. Recover the original
            // input length from the pinned cut, independently of the stored copy's row count.
            val last = retained.binarySearchBy(pinnedParent.historySequence) { it.child.historySequence }
            val retainedAtCopy = retained.subList(0, if (last >= 0) last + 1 else -last - 1)
            val handoff = requireNotNull(NativeHistoryDeadlineArchiveV1.empty(scope, allocation, pinnedParent.installationGenesisDigest)
                .prepareHandoff(pinnedParent, retainedAtCopy, keep))
            val rows = stored.rows.map { row ->
                val wire = row.copyWire()
                try { NativeHistoryDeadlineArchiveV1.ArchivedDecision(row.ordinal, SelfOwnedNativeHistoryWireV2.decodeArchivedDeadlineDecision(wire)) }
                finally { wire.fill(0) }
            }
            val nodes = stored.nodes.associate { NativeDecisionArchiveAccumulatorV1.Coordinate(it.height, it.index) to it.digest }
            require(nodes.size == stored.nodes.size)
            handoff.requireReadback(stored.parent, rows, nodes)
            require(handoff.after.commitments.count == stored.afterCount && handoff.after.throughChild == stored.throughChild &&
                handoff.after.commitments.peaks == stored.peaks)
        }
    }
}
