package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/**
 * NON-INDEPENDENT supporting tests, written by the same author as the held deadline archive copy
 * facade (#280). They are not frozen or independent acceptance evidence. Synthetic DATA only.
 */
class NativeHistoryDeadlineArchiveCopyV1SupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString().padStart(12, '0'))
    private fun digest(label: String) = sha256(label.encodeToByteArray())
    private val scope = BranchScope(id(1), id(2), id(3))
    private val allocation = digest("installation")
    private val genesis = digest("genesis")
    private val deadline = UtcInstant.parseCanonical("2026-08-01T08:01:00Z")
    private val finalWall = UtcInstant.parseCanonical("2026-08-01T08:00:00Z")

    private fun head(sequence: Long) = NativeHistoryRecordedHeadV2(sequence, digest("event-$sequence"), genesis, 1L,
        sequence - 1L, digest("command-$sequence"), digest("role"), digest("recovery"))

    private fun decision(sequence: Long): NativeHistoryFinalDeadlineDecision {
        val op = id(sequence.toInt() + 10)
        return NativeHistoryFinalDeadlineDecision(scope, allocation, head(sequence), digest("intent-$sequence"),
            NativeHistoryFinalDeadlineDeclaration(op, op, digest("request-$sequence"), deadline), finalWall)
    }

    private fun stored(plan: NativeHistoryDeadlineArchiveCopyV1,
        rows: List<NativeHistoryDeadlineArchiveCopyV1.Row> = plan.rows(),
        nodes: List<NativeHistoryDeadlineArchiveCopyV1.Node> = plan.nodes(),
        afterCount: Long = plan.afterCount, throughChild: Long = plan.throughChild,
        peaks: List<PayloadDigest> = plan.peaks) =
        NativeHistoryDeadlineArchiveCopyV1.Stored(plan.parent, rows, nodes, afterCount, throughChild, peaks)

    @Test fun archivedWireRoundTripsCanonicallyAndRefusesTrailingBytes() {
        val wire = SelfOwnedNativeHistoryWireV2.encodeArchivedDeadlineDecision(decision(4))
        assertEquals(decision(4), SelfOwnedNativeHistoryWireV2.decodeArchivedDeadlineDecision(wire))
        assertFails { SelfOwnedNativeHistoryWireV2.decodeArchivedDeadlineDecision(wire + byteArrayOf(0)) }
        assertFails { SelfOwnedNativeHistoryWireV2.decodeArchivedDeadlineDecision(ByteArray(0)) }
    }

    @Test fun planCopiesTheOldestDecisionsBeyondTheWatermarkAndKeepsTheirOrder() {
        // A low diagnostic watermark: three retained timed decisions, one kept.
        val retained = listOf(decision(3), decision(4), decision(5))
        val parent = head(6)
        assertNull(NativeHistoryDeadlineArchiveCopyV1.plan(scope, allocation, parent, retained, keep = 3))
        val plan = checkNotNull(NativeHistoryDeadlineArchiveCopyV1.plan(scope, allocation, parent, retained, keep = 1))
        assertEquals(parent, plan.parent)
        assertEquals(listOf(0L, 1L), plan.rows().map { it.ordinal })
        assertContentEquals(SelfOwnedNativeHistoryWireV2.encodeArchivedDeadlineDecision(decision(3)), plan.rows()[0].copyWire())
        assertEquals(2L, plan.afterCount)
        assertEquals(4L, plan.throughChild)
        assertEquals(1, plan.peaks.size)
        assertEquals(3, plan.nodes().size) // two leaves and their parent
        assertFails { NativeHistoryDeadlineArchiveCopyV1.plan(scope, allocation, parent, retained, keep = -1) }
    }

    @Test fun readbackReDerivesTheSameBatchAfterTheRetainedListGrew() {
        val first = listOf(decision(3), decision(4), decision(5))
        val parent = head(6)
        val plan = checkNotNull(NativeHistoryDeadlineArchiveCopyV1.plan(scope, allocation, parent, first, keep = 1))
        val grown = first + listOf(decision(7), decision(8), decision(9))
        NativeHistoryDeadlineArchiveCopyV1.requireReadback(scope, allocation, grown, parent, 1, stored(plan))
        NativeHistoryDeadlineArchiveCopyV1.requireReadback(scope, allocation, first, parent, 1, stored(plan))
    }

    @Test fun readbackRefusesEveryDifferenceFromTheNativeDerivedBatch() {
        val retained = listOf(decision(3), decision(4), decision(5), decision(7))
        val parent = head(8)
        val plan = checkNotNull(NativeHistoryDeadlineArchiveCopyV1.plan(scope, allocation, parent, retained, keep = 1))
        val rows = plan.rows()
        val nodes = plan.nodes()
        fun refuses(stored: NativeHistoryDeadlineArchiveCopyV1.Stored, keep: Int = 1,
            pinned: NativeHistoryRecordedHeadV2 = parent, native: List<NativeHistoryFinalDeadlineDecision> = retained) =
            assertFails { NativeHistoryDeadlineArchiveCopyV1.requireReadback(scope, allocation, native, pinned, keep, stored) }

        refuses(stored(plan), pinned = head(9))
        refuses(stored(plan), pinned = parent.copy(roleCommitment = digest("another role")))
        refuses(stored(plan, rows = rows.drop(1)))
        val shorter = checkNotNull(NativeHistoryDeadlineArchiveCopyV1.plan(scope, allocation, parent, retained, keep = 2))
        refuses(stored(shorter)) // Valid older prefix under a different policy is insufficient.
        refuses(stored(plan, rows = rows.reversed()))
        refuses(stored(plan, rows = rows.mapIndexed { at, row -> NativeHistoryDeadlineArchiveCopyV1.Row(at + 1L, row.copyWire()) }))
        val changed = SelfOwnedNativeHistoryWireV2.encodeArchivedDeadlineDecision(
            decision(3).copy(finalWall = UtcInstant.parseCanonical("2026-08-01T08:00:01Z")))
        refuses(stored(plan, rows = listOf(NativeHistoryDeadlineArchiveCopyV1.Row(0L, changed)) + rows.drop(1)))
        refuses(stored(plan, nodes = nodes.drop(1)))
        refuses(stored(plan, nodes = nodes + nodes.first()))
        refuses(stored(plan, nodes = nodes.map { it.copy(digest = digest("forged")) }))
        refuses(stored(plan, afterCount = plan.afterCount + 1))
        refuses(stored(plan, throughChild = plan.throughChild + 1))
        refuses(stored(plan, peaks = listOf(digest("forged peak"))))
        // A larger watermark than the copy cut used, or a native drop, cannot select the same batch.
        refuses(stored(plan), keep = 2)
        refuses(stored(plan), native = retained.drop(1))
    }
}
