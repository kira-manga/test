package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryRecordedHeadV2

/** Earlier native heads witnessed by this owner. An anchor makes a prefix independently
 * verifiable after later commits. It contains no selected row, original result or grant. */
internal class RuntimeHistorySourceAnchors {
    private val heads = arrayOfNulls<NativeHistoryRecordedHeadV2>(RuntimeBusinessHistoryJoin.MAX_COMMANDS)

    fun remember(head: NativeHistoryRecordedHeadV2) {
        val sequence = head.commandSequence
        if (sequence in 1L..heads.size.toLong()) {
            val index = sequence.toInt() - 1
            val previous = heads[index]
            historyShapeV2(previous == null || previous.commandEpoch < head.commandEpoch || previous == head)
            heads[index] = head
        }
    }

    fun select(original: RetainedCommandEvidence, current: NativeHistoryRecordedHeadV2): NativeHistoryRecordedHeadV2? {
        val sequence = original.sequence.value
        if (sequence !in 1L..heads.size.toLong()) return null
        return heads[sequence.toInt() - 1]?.takeIf { head ->
            head.commandEpoch == original.authorityEpoch.value && head.commandEpoch == current.commandEpoch &&
                head.commandDigest == original.journalHash && head.installationGenesisDigest == current.installationGenesisDigest &&
                head.historySequence < current.historySequence && head.commandSequence <= current.commandSequence
        }
    }
}
