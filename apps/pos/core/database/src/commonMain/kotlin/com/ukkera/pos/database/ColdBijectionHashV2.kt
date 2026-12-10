package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256

/**
 * Generates a fresh 256-bit (32-byte) CSPRNG per-capture salt for keying
 * [ColdBijectionHashV2]. The caller must wipe the returned array once copied.
 */
internal expect fun coldBijectionRandomSalt(): ByteArray

/**
 * Keyed 256-bit additive multiset hash (AdHash / MuHash-add over Z / 2^256 Z) for
 * verifying strict 1-to-1 cross-pass bijections during cold history capture without
 * spilling transient observation/mutation tables to the encrypted native workspace.
 *
 * Every element is canonically framed with an explicit domain tag, a per-capture
 * 256-bit CSPRNG [sessionSalt], and length-prefixed fields before SHA-256 hashing and
 * summing its four unsigned 64-bit limbs modulo 2^256 alongside an exact element count.
 * Keying every capture with an unpredictable 256-bit salt prevents offline generalized
 * birthday (Wagner k-tree) collisions against static on-disk SQLite rows, while
 * matching (salt, count, sum256) fails closed on any missing, extra, duplicated, or
 * altered item and on post-[clear] reuse.
 */
internal class ColdBijectionHashV2(sessionSalt: ByteArray) {
    private val salt: ByteArray
    private var cleared: Boolean = false
    private var l0: ULong = 0UL
    private var l1: ULong = 0UL
    private var l2: ULong = 0UL
    private var l3: ULong = 0UL
    var count: Long = 0L
        private set

    init {
        historyShapeV2(sessionSalt.size == SALT_BYTES)
        salt = sessionSalt.copyOf()
    }

    fun addObservation(tableTag: Int, key: ByteArray, rowId: Long, rowDigest: PayloadDigest) {
        historyShapeV2(!cleared && rowDigest.value.length == DIGEST_HEX_LENGTH)
        val frame = ByteArray(1 + SALT_BYTES + 4 + 4 + key.size + 8 + DIGEST_HEX_LENGTH)
        try {
            var pos = 0
            frame[pos++] = DOMAIN_OBSERVATION
            salt.copyInto(frame, pos)
            pos += SALT_BYTES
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
        historyShapeV2(!cleared && mutationDigest.value.length == DIGEST_HEX_LENGTH)
        val frame = ByteArray(1 + SALT_BYTES + 8 + 4 + DIGEST_HEX_LENGTH)
        try {
            var pos = 0
            frame[pos++] = DOMAIN_MUTATION
            salt.copyInto(frame, pos)
            pos += SALT_BYTES
            pos = putLongBe(frame, pos, sequence)
            pos = putIntBe(frame, pos, ordinal)
            putAscii(frame, pos, mutationDigest.value)
            accumulate(sha256(frame))
        } finally {
            frame.fill(0)
        }
    }

    internal fun accumulate(digest: PayloadDigest) {
        historyShapeV2(!cleared && digest.value.length == DIGEST_HEX_LENGTH)
        val hex = digest.value
        val d0 = hexToULong(hex, 0)
        val d1 = hexToULong(hex, 16)
        val d2 = hexToULong(hex, 32)
        val d3 = hexToULong(hex, 48)
        addLimbs(d0, d1, d2, d3)
    }

    internal fun addLimbs(d0: ULong, d1: ULong, d2: ULong, d3: ULong) {
        historyShapeV2(!cleared)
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
        !cleared && !other.cleared &&
            constantTimeEquals(salt, other.salt) &&
            count == other.count &&
            l0 == other.l0 && l1 == other.l1 && l2 == other.l2 && l3 == other.l3

    fun clear() {
        cleared = true
        salt.fill(0)
        l0 = 0UL
        l1 = 0UL
        l2 = 0UL
        l3 = 0UL
        count = 0L
    }

    internal companion object {
        const val SALT_BYTES = 32
        private const val DOMAIN_OBSERVATION: Byte = 1
        private const val DOMAIN_MUTATION: Byte = 2
        private const val DIGEST_HEX_LENGTH = 64

        private fun putIntBe(target: ByteArray, offset: Int, value: Int): Int {
            target[offset] = (value ushr 24).toByte()
            target[offset + 1] = (value ushr 16).toByte()
            target[offset + 2] = (value ushr 8).toByte()
            target[offset + 3] = value.toByte()
            return offset + 4
        }

        private fun putLongBe(target: ByteArray, offset: Int, value: Long): Int {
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

        private fun putAscii(target: ByteArray, offset: Int, value: String): Int {
            for (i in value.indices) {
                target[offset + i] = value[i].code.toByte()
            }
            return offset + value.length
        }

        private fun hexToULong(hex: String, start: Int): ULong {
            var acc = 0UL
            for (i in 0 until 16) {
                val nibble = when (val c = hex[start + i].code) {
                    in '0'.code..'9'.code -> c - '0'.code
                    in 'a'.code..'f'.code -> c - 'a'.code + 10
                    else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                }
                acc = (acc shl 4) or nibble.toULong()
            }
            return acc
        }

        private fun constantTimeEquals(left: ByteArray, right: ByteArray): Boolean {
            if (left.size != right.size) return false
            var diff = 0
            for (i in left.indices) {
                diff = diff or ((left[i].toInt() and 0xff) xor (right[i].toInt() and 0xff))
            }
            return diff == 0
        }
    }
}
