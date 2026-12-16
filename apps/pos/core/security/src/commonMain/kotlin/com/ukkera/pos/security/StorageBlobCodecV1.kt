package com.ukkera.pos.security

/**
 * Pure-Kotlin, bit-for-bit deterministic LZ4 storage-blob codec (`commonMain`) shared across
 * `:core:security`, `:core:database`, and `:adapters:recovery-store` (#693 / #727 / #728).
 *
 * Self-delimiting wire layout for [encodeIfSmaller] / [decode]:
 * - bytes `0..7`: 8-byte magic `"UKZ4\u0001\u0000\u0000\u0000"` (`55 4B 5A 34 01 00 00 00`)
 * - bytes `8..11`: 4-byte big-endian unsigned uncompressed length (`1..maxOutputBytes`)
 * - bytes `12..end`: [compressBlock] output
 *
 * Guarantees:
 * - Identical compressed output across JVM, Android, and iOS ARM64/Simulator (zero native zlib drift).
 * - Only emits wrapped form when strictly smaller than [plain], so stored blobs never exceed the
 *   uncompressed column/frame bound.
 * - Fail-closed bounded decompression rejecting truncated headers, oversized/zero/mismatched
 *   lengths, non-shrinking wrappers, out-of-range offsets, output overflows, and trailing bytes.
 */
public object StorageBlobCodecV1 {
    private val MAGIC = byteArrayOf(0x55, 0x4B, 0x5A, 0x34, 0x01, 0x00, 0x00, 0x00)
    private const val HEADER_BYTES = 12
    private const val HASH_LOG = 12
    private const val HASH_SIZE = 1 shl HASH_LOG
    private const val HASH_SHIFT = 32 - HASH_LOG
    private const val HASH_MULT = -1640531535 // 2654435761u (Knuth multiplicative hash)
    private const val MIN_MATCH = 4
    private const val MAX_DISTANCE = 65_535
    private const val LAST_LITERALS = 5
    private const val MF_LIMIT = 12

    public fun isCompressed(stored: ByteArray): Boolean {
        if (stored.size <= HEADER_BYTES) return false
        for (i in MAGIC.indices) {
            if (stored[i] != MAGIC[i]) return false
        }
        return true
    }

    public fun encodeIfSmaller(plain: ByteArray, minInputBytes: Int = 64): ByteArray {
        if (plain.size < minInputBytes) return plain
        val compressed = compressBlock(plain)
        val total = HEADER_BYTES + compressed.size
        if (total >= plain.size) {
            compressed.fill(0)
            return plain
        }
        val out = ByteArray(total)
        MAGIC.copyInto(out, 0)
        val rawLen = plain.size
        out[8] = (rawLen ushr 24).toByte()
        out[9] = (rawLen ushr 16).toByte()
        out[10] = (rawLen ushr 8).toByte()
        out[11] = rawLen.toByte()
        compressed.copyInto(out, HEADER_BYTES)
        compressed.fill(0)
        return out
    }

    public fun decode(
        stored: ByteArray,
        maxOutputBytes: Int,
        expectedLength: Int? = null,
    ): ByteArray {
        // encodeIfSmaller only emits a wrapped blob strictly smaller than plain; when expectedLength
        // matches stored.size, the blob is unconditionally raw even if its leading bytes match MAGIC.
        if (expectedLength != null && stored.size == expectedLength) return stored
        if (!isCompressed(stored)) return stored
        val uncompressedLength = readUncompressedLength(stored)
        requireValid(uncompressedLength in 1..maxOutputBytes)
        if (expectedLength != null) requireValid(uncompressedLength == expectedLength)
        requireValid(stored.size < uncompressedLength)
        val body = stored.copyOfRange(HEADER_BYTES, stored.size)
        return try {
            decompressBlock(body, uncompressedLength, maxOutputBytes)
        } finally {
            body.fill(0)
        }
    }

    public fun compressBlock(input: ByteArray): ByteArray {
        val n = input.size
        if (n == 0) return ByteArray(0)
        var out = ByteArray(n + (n ushr 8) + 16)
        var outPos = 0

        fun ensureCapacity(needed: Int) {
            if (outPos + needed <= out.size) return
            var newSize = out.size * 2
            while (newSize < outPos + needed) newSize *= 2
            val previous = out
            val grown = previous.copyOf(newSize)
            previous.fill(0)
            out = grown
        }

        fun writeVarLen(length: Int) {
            var rem = length
            while (rem >= 255) {
                ensureCapacity(1)
                out[outPos++] = 255.toByte()
                rem -= 255
            }
            ensureCapacity(1)
            out[outPos++] = rem.toByte()
        }

        fun emitFinalLiterals(anchor: Int) {
            val litLen = n - anchor
            val token = if (litLen >= 15) 0xF0 else (litLen shl 4)
            ensureCapacity(1 + (litLen / 255) + 1 + litLen)
            out[outPos++] = token.toByte()
            if (litLen >= 15) writeVarLen(litLen - 15)
            input.copyInto(out, outPos, anchor, n)
            outPos += litLen
        }

        return try {
            if (n < MF_LIMIT) {
                emitFinalLiterals(0)
                return out.copyOf(outPos)
            }

            val hashTable = IntArray(HASH_SIZE) { -1 }
            val mflimit = n - MF_LIMIT
            val matchLimit = n - LAST_LITERALS
            var anchor = 0
            hashTable[hash4(input, 0)] = 0
            var ip = 1

            while (ip <= mflimit) {
                var ref = -1
                var step = 1
                var searchMatchNb = 1 shl 6
                while (ip <= mflimit) {
                    val h = hash4(input, ip)
                    val candidate = hashTable[h]
                    hashTable[h] = ip
                    if (candidate >= 0 && ip - candidate <= MAX_DISTANCE && equals4(input, candidate, ip)) {
                        ref = candidate
                        break
                    }
                    val nextIp = ip + step
                    if (nextIp > mflimit) {
                        ip = nextIp
                        break
                    }
                    ip = nextIp
                    searchMatchNb++
                    step = searchMatchNb ushr 6
                }
                if (ref < 0) break

                while (ip > anchor && ref > 0 && input[ip - 1] == input[ref - 1]) {
                    ip--
                    ref--
                }

                val litLen = ip - anchor
                val offset = ip - ref
                var matchEnd = ip + MIN_MATCH
                var refEnd = ref + MIN_MATCH
                while (matchEnd < matchLimit && input[matchEnd] == input[refEnd]) {
                    matchEnd++
                    refEnd++
                }
                val matchLen = matchEnd - ip - MIN_MATCH

                val tokenLit = if (litLen >= 15) 15 else litLen
                val tokenMatch = if (matchLen >= 15) 15 else matchLen
                ensureCapacity(1 + (litLen / 255) + 1 + litLen + 2 + (matchLen / 255) + 1)
                out[outPos++] = ((tokenLit shl 4) or tokenMatch).toByte()
                if (litLen >= 15) writeVarLen(litLen - 15)
                if (litLen > 0) {
                    input.copyInto(out, outPos, anchor, ip)
                    outPos += litLen
                }
                out[outPos++] = (offset and 0xFF).toByte()
                out[outPos++] = ((offset ushr 8) and 0xFF).toByte()
                if (matchLen >= 15) writeVarLen(matchLen - 15)

                ip = matchEnd
                anchor = ip
                if (ip <= mflimit) {
                    hashTable[hash4(input, ip - 2)] = ip - 2
                }
            }

            emitFinalLiterals(anchor)
            out.copyOf(outPos)
        } finally {
            out.fill(0)
        }
    }

    public fun decompressBlock(input: ByteArray, expectedLength: Int, maxOutputBytes: Int): ByteArray {
        requireValid(maxOutputBytes >= 0 && expectedLength in 0..maxOutputBytes)
        if (expectedLength == 0) {
            requireValid(input.isEmpty())
            return ByteArray(0)
        }
        requireValid(input.isNotEmpty())
        val out = ByteArray(expectedLength)
        var inPos = 0
        var outPos = 0
        val inLen = input.size
        try {
            while (inPos < inLen) {
                requireValid(outPos < expectedLength)
                val token = input[inPos++].toInt() and 0xFF
                var litLen = token ushr 4
                val remainingOut = expectedLength - outPos
                requireValid(litLen <= remainingOut)
                if (litLen == 15) {
                    while (true) {
                        requireValid(inPos < inLen)
                        val add = input[inPos++].toInt() and 0xFF
                        requireValid(add <= remainingOut - litLen)
                        litLen += add
                        if (add != 255) break
                    }
                }
                requireValid(litLen <= inLen - inPos && litLen <= remainingOut)
                if (litLen > 0) {
                    input.copyInto(out, outPos, inPos, inPos + litLen)
                    inPos += litLen
                    outPos += litLen
                }
                if (inPos == inLen) {
                    requireValid((token and 0x0F) == 0 && litLen > 0)
                    break
                }
                requireValid(inLen - inPos >= 2)
                val offset = (input[inPos].toInt() and 0xFF) or ((input[inPos + 1].toInt() and 0xFF) shl 8)
                inPos += 2
                requireValid(offset in 1..outPos)

                var matchLen = (token and 0x0F) + MIN_MATCH
                val remainingMatchOut = expectedLength - outPos
                requireValid(matchLen <= remainingMatchOut)
                if ((token and 0x0F) == 15) {
                    while (true) {
                        requireValid(inPos < inLen)
                        val add = input[inPos++].toInt() and 0xFF
                        requireValid(add <= remainingMatchOut - matchLen)
                        matchLen += add
                        if (add != 255) break
                    }
                }
                requireValid(matchLen <= remainingMatchOut)
                var ref = outPos - offset
                repeat(matchLen) {
                    out[outPos++] = out[ref++]
                }
            }
            requireValid(inPos == inLen && outPos == expectedLength)
            return out
        } catch (failure: Throwable) {
            out.fill(0)
            throw failure
        }
    }

    private fun readUncompressedLength(stored: ByteArray): Int =
        ((stored[8].toInt() and 0xFF) shl 24) or
            ((stored[9].toInt() and 0xFF) shl 16) or
            ((stored[10].toInt() and 0xFF) shl 8) or
            (stored[11].toInt() and 0xFF)

    private fun requireValid(condition: Boolean) {
        if (!condition) throw IllegalStateException("Storage blob LZ4 codec validation failed")
    }

    private fun hash4(bytes: ByteArray, index: Int): Int {
        val v = (bytes[index].toInt() and 0xFF) or
            ((bytes[index + 1].toInt() and 0xFF) shl 8) or
            ((bytes[index + 2].toInt() and 0xFF) shl 16) or
            ((bytes[index + 3].toInt() and 0xFF) shl 24)
        return (v * HASH_MULT) ushr HASH_SHIFT
    }

    private fun equals4(bytes: ByteArray, a: Int, b: Int): Boolean =
        bytes[a] == bytes[b] &&
            bytes[a + 1] == bytes[b + 1] &&
            bytes[a + 2] == bytes[b + 2] &&
            bytes[a + 3] == bytes[b + 3]
}
