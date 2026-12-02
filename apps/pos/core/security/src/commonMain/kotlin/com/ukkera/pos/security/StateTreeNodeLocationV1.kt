package com.ukkera.pos.security

/** Stable SQL address for an incoming edge of the authenticated Patricia tree. */
public object StateTreeNodeLocationV1 {
    public const val MAX_BYTES: Int = StateTreePointProofV1.MAX_KEY_BYTES + 1

    public fun root(): ByteArray = byteArrayOf(0)

    /** Preserve the packed prefix for locality. A trailing marker distinguishes odd from even
     * nibble counts, so a path ending in zero cannot alias its parent location. */
    public fun child(prefix: ByteArray, splitNibble: Int, direction: Int): ByteArray {
        require(splitNibble in 0 until StateTreePointProofV1.MAX_KEY_BYTES * 2 && direction in 0..15)
        require(prefix.size == (splitNibble + 1) / 2)
        val packed = (splitNibble + 2) / 2
        val result = prefix.copyOf(packed + 1)
        if (splitNibble % 2 == 0) {
            result[packed - 1] = (direction shl 4).toByte()
            result[packed] = 1
        } else {
            result[packed - 1] = (result[packed - 1].toInt() or direction).toByte()
            result[packed] = 2
        }
        return result
    }
}
