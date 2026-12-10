package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256

/**
 * 256-bit additive multiset hash (AdHash / MuHash-add over Z / 2^256 Z) for verifying
 * strict 1-to-1 cross-pass bijections during cold history capture without spilling
 * transient observation/mutation tables to the encrypted native workspace.
 *
 * Every element is canonically framed with explicit domain and length prefixes and
 * hashed with SHA-256 before summing its four unsigned 64-bit limbs modulo 2^256
 * alongside an exact element count. Because at least one side of each verified
 * bijection enforces strict key or (sequence, ordinal) uniqueness, matching
 * (count, sum256) fails closed on any missing, extra, duplicated, or altered item.
 */
internal class ColdBijectionHashV2 {
    private var l0: ULong = 0UL
    private var l1: ULong = 0UL
    private var l2: ULong = 0UL
    private var l3: ULong = 0UL
    var count: Long = 0L
        private set

    fun addObservation(tableTag: Int, key: ByteArray, rowId: Long, rowDigest: PayloadDigest) {
        val frame = ByteArray(1 + 4 + 4 + key.size + 8 + DIGEST_HEX_LENGTH)
        try {
            var pos = 0
            frame[pos++] = DOMAIN_OBSERVATION
            pos = putIntBe(frame, pos, tableTag)
            pos = putIntBe(frame, pos, key.size)
            key.copyInto(frame, pos)
            pos += key.size
            pos = putLongBe(frame, pos, rowId)
            putAscii(frame, pos, rowDigest.value)
            accumulate(sha256(frame))
        } finally {
            frame.fill(0)
        }
    }

    fun addMutation(sequence: Long, ordinal: Int, mutationDigest: PayloadDigest) {
        val frame = ByteArray(1 + 8 + 4 + DIGEST_HEX_LENGTH)
        try {
            var pos = 0
            frame[pos++] = DOMAIN_MUTATION
            pos = putLongBe(frame, pos, sequence)
            pos = putIntBe(frame, pos, ordinal)
            putAscii(frame, pos, mutationDigest.value)
            accumulate(sha256(frame))
        } finally {
            frame.fill(0)
        }
    }

    internal fun accumulate(digest: PayloadDigest) {
        val hex = digest.value
        val d0 = hexToULong(hex, 0)
        val d1 = hexToULong(hex, 16)
        val d2 = hexToULong(hex, 32)
        val d3 = hexToULong(hex, 48)
        addLimbs(d0, d1, d2, d3)
    }

    internal fun addLimbs(d0: ULong, d1: ULong, d2: ULong, d3: ULong) {
        val s0 = l0 + d0
        val c0 = if (s0 < l0) 1UL else 0UL
        val t1 = l1 + d1
        val s1 = t1 + c0
        val c1 = if (t1 < l1 || s1 < t1) 1UL else 0UL
        val t2 = l2 + d2
        val s2 = t2 + c1
        val c2 = if (t2 < l2 || s2 < t2) 1UL else 0UL
        val s3 = l3 + d3 + c2
        l0 = s0
        l1 = s1
        l2 = s2
        l3 = s3
        count = historyAddV2(count, 1L, RuntimeHistoryProfileV2.MAX_DATASET_BYTES)
    }

    fun matches(other: ColdBijectionHashV2): Boolean =
        count == other.count && l0 == other.l0 && l1 == other.l1 && l2 == other.l2 && l3 == other.l3

    fun clear() {
        l0 = 0UL
        l1 = 0UL
        l2 = 0UL
        l3 = 0UL
        count = 0L
    }

    private companion object {
        const val DOMAIN_OBSERVATION: Byte = 1
        const val DOMAIN_MUTATION: Byte = 2
        const val DIGEST_HEX_LENGTH = 64

        fun putIntBe(target: ByteArray, offset: Int, value: Int): Int {
            target[offset] = (value ushr 24).toByte()
            target[offset + 1] = (value ushr 16).toByte()
            target[offset + 2] = (value ushr 8).toByte()
            target[offset + 3] = value.toByte()
            return offset + 4
        }

        fun putLongBe(target: ByteArray, offset: Int, value: Long): Int {
            target[offset] = (value ushr 56).toByte()
            target[offset + 1] = (value ushr 48).toByte()
            target[offset + 2] = (value ushr 40).toByte()
            target[offset + 3] = (value ushr 32).toByte()
            target[offset + 4] = (value ushr 24).toByte()
            target[offset + 5] = (value ushr 16).toByte()
            target[offset + 6] = (value ushr 8).toByte()
            target[offset + 7] = value.toByte()
            return offset + 8
        }

        fun putAscii(target: ByteArray, offset: Int, value: String): Int {
            for (i in value.indices) {
                target[offset + i] = value[i].code.toByte()
            }
            return offset + value.length
        }

        fun hexToULong(hex: String, start: Int): ULong {
            var acc = 0UL
            for (i in 0 until 16) {
                val c = hex[start + i].code
                val nibble = if (c <= '9'.code) c - '0'.code else c - 'a'.code + 10
                acc = (acc shl 4) or nibble.toULong()
            }
            return acc
        }
    }
}
