package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Implementation-authored supporting tests for the isolated deadline proof format. */
class NativeHistoryDeadlineArchiveV1SupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString().padStart(12, '0'))
    private fun digest(label: String) = sha256(label.encodeToByteArray())
    private val scope = BranchScope(id(1), id(2), id(3))
    private val allocation = digest("installation")
    private val genesis = digest("genesis")
    private val deadline = UtcInstant.parseCanonical("2026-08-01T08:01:00Z")
    private val finalWall = UtcInstant.parseCanonical("2026-08-01T08:00:00Z")

    private fun decision(sequence: Long, genesis: PayloadDigest = this.genesis): NativeHistoryFinalDeadlineDecision {
        val head = NativeHistoryRecordedHeadV2(sequence, digest("event-$sequence"), genesis, 1L, sequence - 1L,
            digest("command-$sequence"), digest("role"), digest("recovery"))
        val op = id(sequence.toInt() + 10)
        return NativeHistoryFinalDeadlineDecision(scope, allocation, head, digest("intent-$sequence"),
            NativeHistoryFinalDeadlineDeclaration(op, op, digest("request-$sequence"), deadline), finalWall)
    }

    private fun leaf(ordinal: Long, decision: NativeHistoryFinalDeadlineDecision): PayloadDigest =
        NativeDecisionArchiveAccumulatorV1.leaf(1, ordinal, SelfOwnedNativeHistoryWireV2.encodeArchivedDeadlineDecision(decision))

    @Test fun absenceRequiresAdjacentNativeDecisionsIncludingTheFirst() {
        val first = decision(4)
        val second = decision(9)
        val archive = NativeHistoryDeadlineArchiveV1.empty(scope, allocation, genesis).append(first).append(second)
        val left = NativeHistoryDeadlineArchiveV1.Proof(0L, first, listOf(leaf(1L, second)))
        val right = NativeHistoryDeadlineArchiveV1.Proof(1L, second, listOf(leaf(0L, first)))
        assertEquals(9L, archive.throughChild)
        assertTrue(archive.includes(left))
        assertTrue(archive.includes(right))
        assertTrue(archive.provesAbsence(2L, null, left))
        assertTrue(archive.provesAbsence(5L, left, right))
        assertFalse(archive.provesAbsence(5L, null, right))
        assertFalse(archive.provesAbsence(4L, left, right))
        assertFalse(archive.provesAbsence(9L, left, right))
        assertFalse(archive.provesAbsence(10L, left, right))
        assertFalse(archive.provesAbsence(5L, left, NativeHistoryDeadlineArchiveV1.Proof(0L, second, right.siblings)))
    }

    @Test fun wireBindsNativeScopeGenesisAndActualFinalWall() {
        val original = decision(4)
        val empty = NativeHistoryDeadlineArchiveV1.empty(scope, allocation, genesis)
        val archive = empty.append(original)
        assertFailsWith<IllegalArgumentException> { archive.append(decision(6, digest("another genesis"))) }
        assertFailsWith<IllegalArgumentException> { archive.append(decision(4)) }
        assertFailsWith<IllegalArgumentException> { archive.append(original.copy(originalAllocationDigest = digest("another allocation"))) }
        val changedWall = original.copy(finalWall = UtcInstant.parseCanonical("2026-08-01T08:00:01Z"))
        assertTrue(archive.includes(NativeHistoryDeadlineArchiveV1.Proof(0, original, emptyList())))
        assertFalse(archive.includes(NativeHistoryDeadlineArchiveV1.Proof(0, changedWall, emptyList())))
    }

    @Test fun handoffCopiesOnlyABoundedPrefixAndRequiresItsExactReadback() {
        val decisions = (2L..131L).map(::decision)
        val parent = decision(132).child
        val empty = NativeHistoryDeadlineArchiveV1.empty(scope, allocation, genesis)
        assertEquals(null, empty.prepareHandoff(parent, decisions))
        val batch = checkNotNull(empty.prepareHandoff(parent, decisions, keep = 1))
        assertEquals(decisions.take(128), batch.rows.map { it.decision })
        assertEquals((0L until 128L).toList(), batch.rows.map { it.ordinal })
        assertEquals(0L, batch.before.commitments.count)
        assertEquals(128L, batch.after.commitments.count)
        assertEquals(129L, batch.after.throughChild)
        assertEquals(255, batch.nodes.size)
        batch.requireReadback(parent, batch.rows, batch.nodes)
        assertFailsWith<IllegalArgumentException> { batch.requireReadback(parent, batch.rows.drop(1), batch.nodes) }
        assertFailsWith<IllegalArgumentException> { batch.requireReadback(parent, batch.rows, emptyMap()) }
        assertFailsWith<IllegalArgumentException> { batch.requireReadback(decision(133).child, batch.rows, batch.nodes) }
        assertFailsWith<IllegalArgumentException> { empty.prepareHandoff(decision(3).child, decisions, keep = 1) }

        val tail = checkNotNull(batch.after.prepareHandoff(parent, decisions.drop(128), keep = 1))
        assertEquals(listOf(NativeHistoryDeadlineArchiveV1.ArchivedDecision(128L, decisions[128])), tail.rows)
        assertEquals(130L, tail.after.throughChild)
        assertEquals(129L, tail.after.commitments.count)
        assertEquals(1, tail.nodes.size)
    }

    @Test fun storageSearchRequiresNativeInclusionOrAnAuthenticatedGap(): Unit = runTest {
        val decisions = (1..128).map { decision(2L + 3L * it) }
        val batch = checkNotNull(
            NativeHistoryDeadlineArchiveV1.empty(scope, allocation, genesis)
                .prepareHandoff(decisions.last().child, decisions, keep = 0),
        )
        val head = batch.after
        val nodes = batch.nodes
        var rowReads = 0
        var proofReads = 0
        suspend fun find(
            child: Long,
            row: (Long) -> NativeHistoryFinalDeadlineDecision? = { decisions.getOrNull(it.toInt()) },
            node: (NativeDecisionArchiveAccumulatorV1.Coordinate) -> PayloadDigest? = nodes::get,
        ): NativeHistoryFinalDeadlineDecision? {
            rowReads = 0
            proofReads = 0
            return head.decisionThrough(
                child,
                readDecision = { ordinal ->
                    rowReads++
                    row(ordinal)
                },
                readNode = { coordinate ->
                    proofReads++
                    node(coordinate)
                },
            )
        }
        for (selected in listOf(decisions.first(), decisions[63], decisions.last())) {
            assertEquals(selected, find(selected.child.historySequence))
            assertTrue(rowReads <= 9 && proofReads == 7)
        }
        assertEquals(null, find(2))
        assertTrue(rowReads <= 9 && proofReads == 7)
        assertEquals(null, find(decisions[63].child.historySequence + 1))
        assertTrue(rowReads <= 10 && proofReads == 14)

        assertFailsWith<IllegalArgumentException> { find(head.throughChild + 1) }
        assertFailsWith<IllegalArgumentException> { find(2, row = { null }) }
        assertFailsWith<IllegalArgumentException> { find(5, node = { null }) }
        assertFailsWith<IllegalArgumentException> { find(6, node = { digest("unrelated subtree") }) }
        assertFailsWith<IllegalArgumentException> { find(5, row = { ordinal ->
            if (ordinal == 0L) decisions.first().copy(finalWall = UtcInstant.parseCanonical("2026-08-01T08:00:01Z"))
            else decisions.getOrNull(ordinal.toInt())
        }) }
        assertFailsWith<IllegalArgumentException> { find(6, row = { ordinal ->
            // Forged search input cannot turn the adjacent native decisions into a gap.
            if (ordinal == 0L) decisions[1] else decisions.getOrNull(ordinal.toInt())
        }) }
    }
}
