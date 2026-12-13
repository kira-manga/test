package com.ukkera.pos.database

/**
 * Pure-Kotlin, bit-for-bit deterministic LZ4-block codec (`commonMain`) for bounded
 * binary storage records (#693).
 *
 * Guarantees:
 * - Identical compressed output across JVM, Android, iOS ARM64, and iOS Simulator (zero
 *   native zlib version/level drift, preserving exact byte-for-byte cold-reopen parity).
 * - Fail-closed bounded decompression: rejects negative/oversized expected lengths,
 *   truncated tokens/lengths/offsets, out-of-range back-references, output overflows,
 *   trailing unconsumed input bytes, and final length mismatches.
 * - Zero external dependencies and O(N) single-pass compression with a fixed 16 KiB hash table.
 */
internal object DeterministicBlockCodecV1 {
    private const val HASH_LOG = 12
    private const val HASH_SIZE = 1 shl HASH_LOG
    private const val HASH_SHIFT = 32 - HASH_LOG
    private const val HASH_MULT = -1640531535 // 2654435761u (Knuth multiplicative hash)
    private const val MIN_MATCH = 4
    private const val MAX_DISTANCE = 65_535
    private const val LAST_LITERALS = 5
    private const val MF_LIMIT = 12

    internal fun compress(input: ByteArray): ByteArray {
        val n = input.size
        if (n == 0) return ByteArray(0)
        // Worst-case LZ4 block size: input + overhead for literal length bytes.
        var out = ByteArray(n + (n ushr 8) + 16)
        var outPos = 0

        fun ensureCapacity(needed: Int) {
            if (outPos + needed <= out.size) return
            var newSize = out.size * 2
            while (newSize < outPos + needed) newSize *= 2
            out = out.copyOf(newSize)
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

        if (n < MF_LIMIT) {
            emitFinalLiterals(0)
            return out.copyOf(outPos)
        }

        val hashTable = IntArray(HASH_SIZE) { -1 }
        val mflimit = n - MF_LIMIT
        val matchLimit = n - LAST_LITERALS
        var anchor = 0
        var ip = 0
        hashTable[hash4(input, 0)] = 0
        ip = 1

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

            // Extend match backwards into unencoded literals if possible.
            while (ip > anchor && ref > 0 && input[ip - 1] == input[ref - 1]) {
                ip--
                ref--
            }

            // Encode literals + match.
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
        return out.copyOf(outPos)
    }

    internal fun decompress(input: ByteArray, expectedLength: Int, maxOutputBytes: Int): ByteArray {
        stockSqlRequireV2(maxOutputBytes >= 0 && expectedLength in 0..maxOutputBytes)
        if (expectedLength == 0) {
            stockSqlRequireV2(input.isEmpty())
            return ByteArray(0)
        }
        stockSqlRequireV2(input.isNotEmpty())
        val out = ByteArray(expectedLength)
        var inPos = 0
        var outPos = 0
        val inLen = input.size
        try {
            while (inPos < inLen) {
                stockSqlRequireV2(outPos < expectedLength)
                val token = input[inPos++].toInt() and 0xFF
                var litLen = token ushr 4
                val remainingOut = expectedLength - outPos
                stockSqlRequireV2(litLen <= remainingOut)
                if (litLen == 15) {
                    while (true) {
                        stockSqlRequireV2(inPos < inLen)
                        val add = input[inPos++].toInt() and 0xFF
                        stockSqlRequireV2(add <= remainingOut - litLen)
                        litLen += add
                        if (add != 255) break
                    }
                }
                stockSqlRequireV2(litLen <= inLen - inPos && litLen <= remainingOut)
                if (litLen > 0) {
                    input.copyInto(out, outPos, inPos, inPos + litLen)
                    inPos += litLen
                    outPos += litLen
                }
                if (inPos == inLen) {
                    // Valid canonical LZ4 block ends immediately after a non-empty final literal sequence.
                    stockSqlRequireV2((token and 0x0F) == 0 && litLen > 0)
                    break
                }
                stockSqlRequireV2(inLen - inPos >= 2)
                val offset = (input[inPos].toInt() and 0xFF) or ((input[inPos + 1].toInt() and 0xFF) shl 8)
                inPos += 2
                stockSqlRequireV2(offset in 1..outPos)

                var matchLen = (token and 0x0F) + MIN_MATCH
                val remainingMatchOut = expectedLength - outPos
                stockSqlRequireV2(matchLen <= remainingMatchOut)
                if ((token and 0x0F) == 15) {
                    while (true) {
                        stockSqlRequireV2(inPos < inLen)
                        val add = input[inPos++].toInt() and 0xFF
                        stockSqlRequireV2(add <= remainingMatchOut - matchLen)
                        matchLen += add
                        if (add != 255) break
                    }
                }
                stockSqlRequireV2(matchLen <= remainingMatchOut)
                var ref = outPos - offset
                repeat(matchLen) {
                    out[outPos++] = out[ref++]
                }
            }
            stockSqlRequireV2(inPos == inLen && outPos == expectedLength)
            return out
        } catch (failure: Throwable) {
            out.fill(0)
            throw failure
        }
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
