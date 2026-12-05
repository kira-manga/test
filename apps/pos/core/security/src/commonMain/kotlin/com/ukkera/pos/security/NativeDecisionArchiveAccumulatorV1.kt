package com.ukkera.pos.security

/**
 * Bounded append-only commitment (Merkle mountain range) over one decision kind's complete
 * native sequence, in native append order. ISOLATED: not yet part of any native record format;
 * nothing deletes or reads decisions through it.
 *
 * The native custody owner holds only [count] and at most 63 [peaks], recomputes every append
 * from its own decision copies, and never accepts peaks derived by core or SQLite. Every leaf
 * commits to its kind, its exact ordinal and the canonical decision wire, so an inclusion proof
 * authenticates both the bytes and their position; two proven adjacent ordinals authenticate
 * that nothing lies between them in the native sequence.
 */
public class NativeDecisionArchiveAccumulatorV1 private constructor(
    public val count: Long,
    peaks: List<PayloadDigest>,
) {
    private val ownedPeaks = peaks.toList()
    public val peaks: List<PayloadDigest> get() = ownedPeaks.toList()

    init {
        require(count in 0..MAX_COUNT && ownedPeaks.size == count.countOneBits())
    }

    public fun append(leaf: PayloadDigest): NativeDecisionArchiveAccumulatorV1 = append(leaf) { _, _ -> }

    /** Emits each new complete subtree at its stable level and global index. */
    internal fun append(leaf: PayloadDigest, store: (Coordinate, PayloadDigest) -> Unit): NativeDecisionArchiveAccumulatorV1 {
        require(count < MAX_COUNT)
        val next = ownedPeaks.toMutableList()
        var current = leaf
        var height = 0
        store(Coordinate(height, count), current)
        while ((count ushr height) and 1L == 1L) {
            current = node(next.removeAt(next.lastIndex), current)
            height++
            store(Coordinate(height, count ushr height), current)
        }
        next += current
        return NativeDecisionArchiveAccumulatorV1(count + 1, next)
    }

    /** Coordinates alone grant no presence. The proof is verified against the native peaks. */
    internal fun siblingCoordinates(ordinal: Long): List<Coordinate> {
        val peak = requireNotNull(peakFor(ordinal))
        return List(peak.height) { height -> Coordinate(height, (ordinal ushr height) xor 1L) }
    }

    /** A malformed proof is false, never evidence of absence. */
    public fun includes(ordinal: Long, leaf: PayloadDigest, siblings: List<PayloadDigest>): Boolean {
        val peak = peakFor(ordinal) ?: return false
        if (siblings.size != peak.height) return false
        var current = leaf
        for ((height, sibling) in siblings.withIndex()) {
            current = if ((ordinal ushr height) and 1L == 0L) node(current, sibling) else node(sibling, current)
        }
        return current == peak.digest
    }

    private fun peakFor(ordinal: Long): Peak? {
        if (ordinal !in 0 until count) return null
        var offset = 0L
        var peakIndex = 0
        for (height in 62 downTo 0) {
            if ((count ushr height) and 1L == 0L) continue
            val size = 1L shl height
            if (ordinal < offset + size) return Peak(height, ownedPeaks[peakIndex])
            offset += size
            peakIndex++
        }
        error("Missing native archive peak")
    }

    internal data class Coordinate(val height: Int, val index: Long)
    private data class Peak(val height: Int, val digest: PayloadDigest)

    override fun equals(other: Any?): Boolean =
        other is NativeDecisionArchiveAccumulatorV1 && count == other.count && ownedPeaks == other.ownedPeaks

    override fun hashCode(): Int = 31 * count.hashCode() + ownedPeaks.hashCode()

    override fun toString(): String = "NativeDecisionArchiveAccumulatorV1(count=$count)"

    public companion object {
        public const val MAX_COUNT: Long = (1L shl 62) - 1
        private const val LEAF_DOMAIN = "ukkera.native-decision-archive/leaf/v1"
        private const val NODE_DOMAIN = "ukkera.native-decision-archive/node/v1"

        public val EMPTY: NativeDecisionArchiveAccumulatorV1 = NativeDecisionArchiveAccumulatorV1(0, emptyList())

        /** Restores a natively held accumulator; shape is checked, content is the holder's own. */
        public fun restore(count: Long, peaks: List<PayloadDigest>): NativeDecisionArchiveAccumulatorV1 =
            NativeDecisionArchiveAccumulatorV1(count, peaks)

        /** Leaf commitment to (kind, ordinal, canonical decision wire). */
        public fun leaf(kindTag: Int, ordinal: Long, decisionWire: ByteArray): PayloadDigest {
            require(kindTag in 1..255 && ordinal in 0 until MAX_COUNT)
            val domain = LEAF_DOMAIN.encodeToByteArray()
            val out = ByteArray(4 + domain.size + 1 + 8 + 4 + decisionWire.size)
            var at = 0
            fun int(value: Int) { for (shift in 24 downTo 0 step 8) out[at++] = (value ushr shift).toByte() }
            int(domain.size); domain.copyInto(out, at); at += domain.size
            out[at++] = kindTag.toByte()
            for (shift in 56 downTo 0 step 8) out[at++] = (ordinal ushr shift).toByte()
            int(decisionWire.size); decisionWire.copyInto(out, at); at += decisionWire.size
            return try { sha256(out) } finally { out.fill(0) }
        }

        private fun node(left: PayloadDigest, right: PayloadDigest): PayloadDigest {
            val domain = NODE_DOMAIN.encodeToByteArray()
            val out = ByteArray(domain.size + 64)
            domain.copyInto(out)
            rawDigest(left).copyInto(out, domain.size)
            rawDigest(right).copyInto(out, domain.size + 32)
            return sha256(out)
        }

        private fun rawDigest(value: PayloadDigest): ByteArray =
            ByteArray(32) { index ->
                val hi = archiveHexNibble(value.value[index * 2])
                val lo = archiveHexNibble(value.value[index * 2 + 1])
                ((hi shl 4) or lo).toByte()
            }

        private fun archiveHexNibble(c: Char): Int = when (c) {
            in '0'..'9' -> c.code - '0'.code
            in 'a'..'f' -> c.code - 'a'.code + 10
            in 'A'..'F' -> c.code - 'A'.code + 10
            else -> throw NumberFormatException("Invalid hex char: $c")
        }
    }
}
