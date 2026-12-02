package com.ukkera.pos.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * NON-INDEPENDENT supporting test (self-authored with the accumulator, POS #280 decision
 * archival, isolated). Proof paths come from a separate naive whole-range construction, never
 * from the accumulator under test.
 */
class NativeDecisionArchiveAccumulatorV1SupportingTest {

    @Test fun everyOrdinalProvesExactlyItsOwnLeafAndPositionAtEveryCount() {
        val leaves = (0L until 70L).map { NativeDecisionArchiveAccumulatorV1.leaf(1, it, byteArrayOf(it.toByte(), 3)) }
        var accumulator = NativeDecisionArchiveAccumulatorV1.EMPTY
        val nodes = mutableMapOf<NativeDecisionArchiveAccumulatorV1.Coordinate, PayloadDigest>()
        for (count in 1..leaves.size) {
            accumulator = accumulator.append(leaves[count - 1]) { coordinate, digest ->
                check(nodes.put(coordinate, digest) == null)
            }
            assertEquals(count.toLong(), accumulator.count)
            assertEquals(count.countOneBits(), accumulator.peaks.size)
            assertEquals(accumulator, NativeDecisionArchiveAccumulatorV1.restore(accumulator.count, accumulator.peaks))
            for (ordinal in 0 until count) {
                val siblings = naiveSiblings(leaves.take(count), ordinal)
                val storedSiblings = accumulator.siblingCoordinates(ordinal.toLong()).map(nodes::getValue)
                assertEquals(siblings, storedSiblings)
                assertTrue(accumulator.includes(ordinal.toLong(), leaves[ordinal], siblings))
                // Wrong position, wrong leaf, or a changed or truncated path never proves membership.
                if (count > 1) assertFalse(accumulator.includes(((ordinal + 1) % count).toLong(), leaves[ordinal], siblings))
                assertFalse(accumulator.includes(ordinal.toLong(), leaves[(ordinal + 1) % leaves.size], siblings))
                if (siblings.isNotEmpty()) {
                    assertFalse(accumulator.includes(ordinal.toLong(), leaves[ordinal], siblings.dropLast(1)))
                    assertFalse(accumulator.includes(ordinal.toLong(), leaves[ordinal],
                        listOf(sha256(byteArrayOf(9))) + siblings.drop(1)))
                }
            }
            assertFalse(accumulator.includes(count.toLong(), leaves[0], emptyList()))
            assertFalse(accumulator.includes(-1, leaves[0], emptyList()))
        }
    }

    @Test fun leafCommitsToKindOrdinalAndExactWire() {
        val base = NativeDecisionArchiveAccumulatorV1.leaf(1, 5, byteArrayOf(1, 2))
        assertNotEquals(base, NativeDecisionArchiveAccumulatorV1.leaf(2, 5, byteArrayOf(1, 2)))
        assertNotEquals(base, NativeDecisionArchiveAccumulatorV1.leaf(1, 6, byteArrayOf(1, 2)))
        assertNotEquals(base, NativeDecisionArchiveAccumulatorV1.leaf(1, 5, byteArrayOf(1, 2, 0)))
        assertEquals(base, NativeDecisionArchiveAccumulatorV1.leaf(1, 5, byteArrayOf(1, 2)))
    }

    /** Independent construction: perfect subtrees over the binary decomposition of the count. */
    private fun naiveSiblings(leaves: List<PayloadDigest>, ordinal: Int): List<PayloadDigest> {
        var offset = 0
        for (height in 30 downTo 0) {
            val size = 1 shl height
            if ((leaves.size and size) == 0) continue
            if (ordinal < offset + size) {
                var level = leaves.subList(offset, offset + size)
                var local = ordinal - offset
                val path = ArrayList<PayloadDigest>()
                while (level.size > 1) {
                    path += level[local xor 1]
                    level = level.chunked(2) { (left, right) -> naiveNode(left, right) }
                    local = local shr 1
                }
                return path
            }
            offset += size
        }
        error("ordinal outside range")
    }

    private fun naiveNode(left: PayloadDigest, right: PayloadDigest): PayloadDigest =
        sha256("ukkera.native-decision-archive/node/v1".encodeToByteArray() + hex(left) + hex(right))

    private fun hex(value: PayloadDigest): ByteArray =
        ByteArray(32) { value.value.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
