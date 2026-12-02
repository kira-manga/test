package com.ukkera.pos.security

/** A deadline prefix whose commitments are derived from the native owner's retained decisions. */
internal class NativeHistoryDeadlineArchiveV1 private constructor(
    val scope: BranchScope,
    val allocation: PayloadDigest,
    val genesis: PayloadDigest,
    val throughChild: Long,
    val commitments: NativeDecisionArchiveAccumulatorV1,
) {
    init {
        require(if (commitments.count == 0L) throughChild == 0L
            else throughChild > 1L && commitments.count <= throughChild - 1L)
    }

    /** The overlay can supply proofs, but cannot supply the native prefix being extended. */
    fun append(decision: NativeHistoryFinalDeadlineDecision): NativeHistoryDeadlineArchiveV1 = append(decision) { _, _ -> }

    private fun append(
        decision: NativeHistoryFinalDeadlineDecision,
        emitNode: (NativeDecisionArchiveAccumulatorV1.Coordinate, PayloadDigest) -> Unit,
    ): NativeHistoryDeadlineArchiveV1 {
        require(decision.scope == scope && decision.originalAllocationDigest == allocation &&
            decision.child.installationGenesisDigest == genesis && decision.child.historySequence > throughChild)
        return NativeHistoryDeadlineArchiveV1(scope, allocation, genesis, decision.child.historySequence,
            commitments.append(leaf(commitments.count, decision), emitNode))
    }

    /** The oldest settled decisions that can be copied out before the next native record force. */
    fun prepareHandoff(
        parent: NativeHistoryRecordedHeadV2,
        retained: List<NativeHistoryFinalDeadlineDecision>,
        keep: Int = RETAINED_WATERMARK,
    ): Handoff? {
        require(keep in 0..SelfOwnedNativeHistoryWireV2.MAX_FINAL_DEADLINE_DECISIONS)
        require(parent.installationGenesisDigest == genesis && parent.historySequence >= throughChild)
        require(retained.size <= SelfOwnedNativeHistoryWireV2.MAX_FINAL_DEADLINE_DECISIONS)
        if (retained.size <= keep) return null
        val count = minOf(retained.size - keep, MAX_HANDOFF_DECISIONS)
        val rows = ArrayList<ArchivedDecision>(count)
        val nodes = LinkedHashMap<NativeDecisionArchiveAccumulatorV1.Coordinate, PayloadDigest>()
        var next = this
        for (decision in retained.take(count)) {
            require(decision.child.historySequence <= parent.historySequence)
            rows += ArchivedDecision(next.commitments.count, decision)
            next = next.append(decision) { coordinate, digest -> check(nodes.put(coordinate, digest) == null) }
        }
        return Handoff(parent, this, next, rows, nodes)
    }

    fun includes(proof: Proof): Boolean {
        val decision = proof.decision
        return proof.ordinal in 0 until commitments.count &&
            decision.scope == scope && decision.originalAllocationDigest == allocation &&
            decision.child.installationGenesisDigest == genesis && decision.child.historySequence <= throughChild &&
            commitments.includes(proof.ordinal, leaf(proof.ordinal, decision), proof.siblings)
    }

    /** Adjacent included leaves prove a gap in the native prefix's child-sequence order. */
    fun provesAbsence(childSequence: Long, before: Proof?, after: Proof): Boolean {
        if (childSequence !in 2L..throughChild || after.decision.child.historySequence <= childSequence ||
            !includes(after)) return false
        if (before == null) return after.ordinal == 0L
        return before.decision.child.historySequence < childSequence &&
            includes(before) && before.ordinal + 1L == after.ordinal
    }

    /**
     * Finds a child inside the native archive cut. Storage supplies the ordinal search inputs.
     * Only an included matching leaf or two included adjacent bounds can determine the result.
     * Unavailable or inconsistent proof data throws before it can be treated as absence.
     */
    suspend fun decisionThrough(
        childSequence: Long,
        readDecision: suspend (ordinal: Long) -> NativeHistoryFinalDeadlineDecision?,
        readNode: suspend (NativeDecisionArchiveAccumulatorV1.Coordinate) -> PayloadDigest?,
    ): NativeHistoryFinalDeadlineDecision? {
        require(childSequence in 2L..throughChild)
        var first = 0L
        var end = commitments.count
        while (first < end) {
            val middle = first + (end - first) / 2
            val decision = requireNotNull(readDecision(middle))
            if (decision.child.historySequence < childSequence) first = middle + 1L else end = middle
        }
        require(first < commitments.count)
        suspend fun readProof(ordinal: Long): Proof {
            val decision = requireNotNull(readDecision(ordinal))
            val coordinates = commitments.siblingCoordinates(ordinal)
            val siblings = coordinates.map { requireNotNull(readNode(it)) }
            return Proof(ordinal, decision, siblings)
        }
        val after = readProof(first)
        if (after.decision.child.historySequence == childSequence) {
            require(includes(after))
            return after.decision
        }
        val before = if (first == 0L) null else readProof(first - 1L)
        require(provesAbsence(childSequence, before, after))
        return null
    }

    private fun leaf(ordinal: Long, decision: NativeHistoryFinalDeadlineDecision): PayloadDigest {
        val bytes = SelfOwnedNativeHistoryWireV2.encodeArchivedDeadlineDecision(decision)
        return try { NativeDecisionArchiveAccumulatorV1.leaf(DEADLINE_KIND, ordinal, bytes) }
        finally { bytes.fill(0) }
    }

    class Proof(val ordinal: Long, val decision: NativeHistoryFinalDeadlineDecision, siblings: List<PayloadDigest>) {
        init { require(siblings.size <= 62) }
        val siblings: List<PayloadDigest> = siblings.toList()
    }

    data class ArchivedDecision(val ordinal: Long, val decision: NativeHistoryFinalDeadlineDecision)

    /** A copy plan derived from retained native DATA. A durable handoff must re-read this exact
     * batch after an actual SQLite commit and match it to the same native pending parent. */
    class Handoff internal constructor(
        val parent: NativeHistoryRecordedHeadV2,
        val before: NativeHistoryDeadlineArchiveV1,
        val after: NativeHistoryDeadlineArchiveV1,
        rows: List<ArchivedDecision>,
        nodes: Map<NativeDecisionArchiveAccumulatorV1.Coordinate, PayloadDigest>,
    ) {
        private val chosenRows = rows.toList()
        private val chosenNodes = nodes.toMap()
        val rows: List<ArchivedDecision> get() = chosenRows.toList()
        val nodes: Map<NativeDecisionArchiveAccumulatorV1.Coordinate, PayloadDigest> get() = chosenNodes.toMap()

        fun requireReadback(
            selectedParent: NativeHistoryRecordedHeadV2,
            storedRows: List<ArchivedDecision>,
            storedNodes: Map<NativeDecisionArchiveAccumulatorV1.Coordinate, PayloadDigest>,
        ) {
            require(selectedParent == parent && storedRows == chosenRows && storedNodes == chosenNodes)
        }
    }

    companion object {
        private const val DEADLINE_KIND = 1
        const val RETAINED_WATERMARK = 256
        const val MAX_HANDOFF_DECISIONS = 128

        fun empty(scope: BranchScope, allocation: PayloadDigest, genesis: PayloadDigest): NativeHistoryDeadlineArchiveV1 =
            NativeHistoryDeadlineArchiveV1(scope, allocation, genesis, 0L, NativeDecisionArchiveAccumulatorV1.EMPTY)
    }
}
