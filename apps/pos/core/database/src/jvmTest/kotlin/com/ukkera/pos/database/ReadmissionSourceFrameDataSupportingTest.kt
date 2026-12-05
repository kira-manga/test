package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Self-authored, NOT independent; NDR-READ-FRAME-DATA v1.0.0.
 * Pure marker DATA only. No native source, currentness or authority is constructed. */
class ReadmissionSourceFrameDataSupportingTest {
    private val frame = DomainId("00000000-0000-4000-8000-000000000601")
    private val other = DomainId("00000000-0000-4000-8000-000000000602")
    private val parent = NativeHistoryRecordedHeadV2(7, PayloadDigest("1".repeat(64)), PayloadDigest("2".repeat(64)),
        1, 2, PayloadDigest("3".repeat(64)), PayloadDigest("4".repeat(64)), PayloadDigest("5".repeat(64)))
    private val original = PayloadDigest("6".repeat(64))
    private fun text(s: String) = NativeHistoryPhysicalCellV2.Text(s.encodeToByteArray())
    private fun number(n: Long) = NativeHistoryPhysicalCellV2.Integer(n)
    private fun row(index: Int = -1, replacement: NativeHistoryPhysicalCellV2? = null, rowId: Long = 1): RuntimeHistoryRowViewV2 {
        val cells = mutableListOf<NativeHistoryPhysicalCellV2>(number(1), text(frame.value), text(frame.value),
            number(RuntimeWritePurposeV2.PROVISIONING.tag.toLong()), number(2), number(7), text(parent.historyDigest.value),
            number(8), text(original.value))
        if (index >= 0) { cells[index].let { if (it is NativeHistoryPhysicalCellV2.Text) it.clear() }; cells[index] = checkNotNull(replacement) }
        return RuntimeHistoryRowViewV2(NativeHistoryPhysicalRowV2(NativeHistoryTableV2.WRITE_FRAME, rowId, cells))
    }

    @Test fun onlyTheExactDeclaredLiveReadMarkerMatches() {
        val value = row()
        try { requireReadmissionSourceFrameV1(value, frame, parent, original) } finally { value.clear() }
    }

    @Test fun foreignFramesWrongParentsEffectsPurposesAndMalformedFieldsRefuse() {
        val variants = listOf(0 to number(2), 1 to text(other.value), 2 to text(other.value),
            3 to number(RuntimeWritePurposeV2.COMMAND_APPLY.tag.toLong()), 4 to number(1),
            5 to number(6), 6 to text("a".repeat(64)), 7 to number(9), 8 to text("b".repeat(64)))
        for ((index, replacement) in variants) {
            val value = row(index, replacement)
            try { assertFailsWith<RuntimeHistoryFormatRejectedV2> { requireReadmissionSourceFrameV1(value, frame, parent, original) } }
            finally { value.clear() }
        }
        for (value in listOf(row(rowId = 2), row(0, text("1")))) {
            try { assertFailsWith<RuntimeHistoryFormatRejectedV2> { requireReadmissionSourceFrameV1(value, frame, parent, original) } }
            finally { value.clear() }
        }
        val value = row()
        try {
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { requireReadmissionSourceFrameV1(value, other, parent, original) }
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { requireReadmissionSourceFrameV1(value, frame, parent.copy(historySequence = 6), original) }
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { requireReadmissionSourceFrameV1(value, frame, parent, PayloadDigest("7".repeat(64))) }
        } finally { value.clear() }
    }
}
