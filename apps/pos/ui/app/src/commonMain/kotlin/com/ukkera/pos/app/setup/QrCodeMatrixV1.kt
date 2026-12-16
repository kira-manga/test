package com.ukkera.pos.app.setup

/**
 * Pure Kotlin commonMain ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level M, Versions 1–12).
 * Produces crisp, standard-compliant QR matrices on Android, iOS, and Desktop without external libraries.
 */
public class QrCodeMatrixV1 internal constructor(
    public val version: Int,
    public val size: Int,
    private val modules: BooleanArray,
) {
    public fun isDark(x: Int, y: Int): Boolean {
        require(x in 0 until size && y in 0 until size) { "QR coordinate out of bounds: ($x,$y) for size $size" }
        return modules[y * size + x]
    }

    public companion object {
        private data class VersionSpec(
            val version: Int,
            val totalCodewords: Int,
            val ecPerBlock: Int,
            val g1Blocks: Int,
            val g1Data: Int,
            val g2Blocks: Int,
            val g2Data: Int,
            val alignments: IntArray,
        ) {
            val totalDataCodewords: Int get() = g1Blocks * g1Data + g2Blocks * g2Data
            val charCountBits: Int get() = if (version <= 9) 8 else 16
            val maxByteCapacity: Int get() = ((totalDataCodewords * 8) - 4 - charCountBits) / 8
        }

        // ISO/IEC 18004 Table 9 (ECC Level M) & Table E.1 (Alignment patterns) for Versions 1–12.
        private val SPECS: List<VersionSpec> = listOf(
            VersionSpec(1, 26, 10, 1, 16, 0, 0, intArrayOf()),
            VersionSpec(2, 44, 16, 1, 28, 0, 0, intArrayOf(6, 18)),
            VersionSpec(3, 70, 26, 1, 44, 0, 0, intArrayOf(6, 22)),
            VersionSpec(4, 100, 18, 2, 32, 0, 0, intArrayOf(6, 26)),
            VersionSpec(5, 134, 24, 2, 43, 0, 0, intArrayOf(6, 30)),
            VersionSpec(6, 172, 16, 4, 27, 0, 0, intArrayOf(6, 34)),
            VersionSpec(7, 196, 18, 4, 31, 0, 0, intArrayOf(6, 22, 38)),
            VersionSpec(8, 242, 22, 2, 38, 2, 39, intArrayOf(6, 24, 42)),
            VersionSpec(9, 292, 22, 3, 36, 2, 37, intArrayOf(6, 26, 46)),
            VersionSpec(10, 346, 26, 4, 43, 1, 44, intArrayOf(6, 28, 50)),
            VersionSpec(11, 404, 30, 1, 50, 4, 51, intArrayOf(6, 30, 54)),
            VersionSpec(12, 466, 22, 6, 36, 2, 37, intArrayOf(6, 32, 58)),
        )

        public fun encodeUtf8(content: String): QrCodeMatrixV1 = encodeBytes(content.encodeToByteArray())

        public fun encodeBytes(data: ByteArray): QrCodeMatrixV1 {
            require(data.isNotEmpty()) { "QR payload must not be empty" }
            val spec = SPECS.firstOrNull { data.size <= it.maxByteCapacity }
                ?: throw IllegalArgumentException("QR payload too large (${data.size} bytes; max ${SPECS.last().maxByteCapacity})")
            val dataCodewords = encodeDataCodewords(data, spec)
            val finalCodewords = interleaveAndAddEcc(dataCodewords, spec)
            val size = 17 + 4 * spec.version
            val isFunction = BooleanArray(size * size)
            val base = BooleanArray(size * size)
            drawFunctionPatterns(spec, size, base, isFunction)
            drawCodewords(finalCodewords, size, base, isFunction)

            var bestMask = 0
            var bestPenalty = Int.MAX_VALUE
            var bestModules = BooleanArray(size * size)
            for (mask in 0..7) {
                val candidate = base.copyOf()
                applyMask(mask, size, candidate, isFunction)
                drawFormatBits(mask, size, candidate)
                if (spec.version >= 7) drawVersionBits(spec.version, size, candidate)
                val penalty = penaltyScore(candidate, size)
                if (penalty < bestPenalty) {
                    bestPenalty = penalty
                    bestMask = mask
                    bestModules = candidate
                }
            }
            // Format bits already drawn for bestMask inside loop.
            check(bestMask in 0..7)
            return QrCodeMatrixV1(spec.version, size, bestModules)
        }

        private fun encodeDataCodewords(data: ByteArray, spec: VersionSpec): ByteArray {
            val capacityBits = spec.totalDataCodewords * 8
            val bits = BooleanArray(capacityBits)
            var pos = 0
            fun appendBits(value: Int, count: Int) {
                for (i in count - 1 downTo 0) {
                    bits[pos++] = ((value ushr i) and 1) != 0
                }
            }
            // Byte mode indicator (0100)
            appendBits(0b0100, 4)
            appendBits(data.size, spec.charCountBits)
            for (b in data) appendBits(b.toInt() and 0xFF, 8)
            // Terminator (up to 4 zero bits)
            val terminator = minOf(4, capacityBits - pos)
            pos += terminator
            // Byte boundary alignment
            while (pos % 8 != 0) pos++
            // Pad codewords 0xEC, 0x11 alternating
            val result = ByteArray(spec.totalDataCodewords)
            val writtenBytes = pos / 8
            for (byteIndex in 0 until writtenBytes) {
                var v = 0
                for (bit in 0..7) {
                    v = (v shl 1) or if (bits[byteIndex * 8 + bit]) 1 else 0
                }
                result[byteIndex] = v.toByte()
            }
            var pad = 0xEC
            for (i in writtenBytes until spec.totalDataCodewords) {
                result[i] = pad.toByte()
                pad = if (pad == 0xEC) 0x11 else 0xEC
            }
            return result
        }

        private fun interleaveAndAddEcc(data: ByteArray, spec: VersionSpec): ByteArray {
            val totalBlocks = spec.g1Blocks + spec.g2Blocks
            val dataBlocks = ArrayList<ByteArray>(totalBlocks)
            val eccBlocks = ArrayList<ByteArray>(totalBlocks)
            val generator = reedSolomonGenerator(spec.ecPerBlock)
            var offset = 0
            repeat(spec.g1Blocks) {
                val block = data.copyOfRange(offset, offset + spec.g1Data)
                offset += spec.g1Data
                dataBlocks += block
                eccBlocks += reedSolomonRemainder(block, generator)
            }
            repeat(spec.g2Blocks) {
                val block = data.copyOfRange(offset, offset + spec.g2Data)
                offset += spec.g2Data
                dataBlocks += block
                eccBlocks += reedSolomonRemainder(block, generator)
            }
            val out = ByteArray(spec.totalCodewords)
            var outIdx = 0
            val maxDataLen = maxOf(spec.g1Data, spec.g2Data)
            for (i in 0 until maxDataLen) {
                for (block in dataBlocks) {
                    if (i < block.size) out[outIdx++] = block[i]
                }
            }
            for (i in 0 until spec.ecPerBlock) {
                for (ecc in eccBlocks) {
                    out[outIdx++] = ecc[i]
                }
            }
            check(outIdx == spec.totalCodewords)
            return out
        }

        private fun reedSolomonGenerator(degree: Int): ByteArray {
            val result = ByteArray(degree)
            result[degree - 1] = 1
            var root = 1
            for (i in 0 until degree) {
                for (j in 0 until degree) {
                    result[j] = gfMultiply(result[j].toInt() and 0xFF, root).toByte()
                    if (j + 1 < degree) {
                        result[j] = ((result[j].toInt() and 0xFF) xor (result[j + 1].toInt() and 0xFF)).toByte()
                    }
                }
                root = gfMultiply(root, 0x02)
            }
            return result
        }

        private fun reedSolomonRemainder(data: ByteArray, generator: ByteArray): ByteArray {
            val rem = ByteArray(generator.size)
            for (b in data) {
                val factor = (b.toInt() and 0xFF) xor (rem[0].toInt() and 0xFF)
                for (i in 0 until rem.size - 1) rem[i] = rem[i + 1]
                rem[rem.size - 1] = 0
                for (i in rem.indices) {
                    rem[i] = ((rem[i].toInt() and 0xFF) xor gfMultiply(generator[i].toInt() and 0xFF, factor)).toByte()
                }
            }
            return rem
        }

        private fun gfMultiply(x: Int, y: Int): Int {
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor ((z ushr 7) * 0x11D)
                z = z xor (((y ushr i) and 1) * x)
            }
            return z and 0xFF
        }

        private fun drawFunctionPatterns(spec: VersionSpec, size: Int, modules: BooleanArray, isFunction: BooleanArray) {
            fun setFunc(x: Int, y: Int, dark: Boolean) {
                if (x in 0 until size && y in 0 until size) {
                    modules[y * size + x] = dark
                    isFunction[y * size + x] = true
                }
            }
            // Timing patterns
            for (i in 0 until size) {
                setFunc(6, i, i % 2 == 0)
                setFunc(i, 6, i % 2 == 0)
            }
            // Three finder patterns + separators
            fun drawFinder(cx: Int, cy: Int) {
                for (dy in -4..4) {
                    for (dx in -4..4) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        setFunc(cx + dx, cy + dy, dist != 2 && dist != 4)
                    }
                }
            }
            drawFinder(3, 3)
            drawFinder(size - 4, 3)
            drawFinder(3, size - 4)

            // Alignment patterns
            val pos = spec.alignments
            for (i in pos.indices) {
                for (j in pos.indices) {
                    if ((i == 0 && j == 0) || (i == 0 && j == pos.lastIndex) || (i == pos.lastIndex && j == 0)) continue
                    val cx = pos[i]
                    val cy = pos[j]
                    for (dy in -2..2) {
                        for (dx in -2..2) {
                            setFunc(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
                        }
                    }
                }
            }

            // Reserve format info strips & dark module
            for (i in 0..8) {
                if (i != 6) {
                    isFunction[8 * size + i] = true
                    isFunction[i * size + 8] = true
                }
            }
            for (i in 0..7) {
                isFunction[8 * size + (size - 1 - i)] = true
                isFunction[(size - 1 - i) * size + 8] = true
            }
            setFunc(8, size - 8, true)

            // Reserve version info blocks for V7+
            if (spec.version >= 7) {
                for (i in 0 until 6) {
                    for (j in 0 until 3) {
                        isFunction[i * size + (size - 11 + j)] = true
                        isFunction[(size - 11 + j) * size + i] = true
                    }
                }
            }
        }

        private fun drawCodewords(codewords: ByteArray, size: Int, modules: BooleanArray, isFunction: BooleanArray) {
            var bitIndex = 0
            val totalBits = codewords.size * 8
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) {
                    val y = if (((right + 1) and 2) == 0) size - 1 - vert else vert
                    for (j in 0..1) {
                        val x = right - j
                        if (!isFunction[y * size + x]) {
                            val dark = bitIndex < totalBits &&
                                (((codewords[bitIndex ushr 3].toInt() and 0xFF) ushr (7 - (bitIndex and 7))) and 1) != 0
                            modules[y * size + x] = dark
                            bitIndex++
                        }
                    }
                }
                right -= 2
            }
        }

        private fun applyMask(mask: Int, size: Int, modules: BooleanArray, isFunction: BooleanArray) {
            for (y in 0 until size) {
                for (x in 0 until size) {
                    if (isFunction[y * size + x]) continue
                    val invert = when (mask) {
                        0 -> (x + y) % 2 == 0
                        1 -> y % 2 == 0
                        2 -> x % 3 == 0
                        3 -> (x + y) % 3 == 0
                        4 -> (x / 3 + y / 2) % 2 == 0
                        5 -> (x * y) % 2 + (x * y) % 3 == 0
                        6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                        7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                        else -> false
                    }
                    if (invert) modules[y * size + x] = !modules[y * size + x]
                }
            }
        }

        private fun drawFormatBits(mask: Int, size: Int, modules: BooleanArray) {
            // ECC Level M format indicator is 00 (0)
            val data = (0b00 shl 3) or mask
            var rem = data
            repeat(10) {
                rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
            }
            val bits = ((data shl 10) or rem) xor 0x5412

            // First copy (top-left)
            for (i in 0..5) modules[i * size + 8] = ((bits ushr i) and 1) != 0
            modules[7 * size + 8] = ((bits ushr 6) and 1) != 0
            modules[8 * size + 8] = ((bits ushr 7) and 1) != 0
            modules[8 * size + 7] = ((bits ushr 8) and 1) != 0
            for (i in 9..14) modules[8 * size + (14 - i)] = ((bits ushr i) and 1) != 0

            // Second copy (top-right & bottom-left)
            for (i in 0..7) modules[8 * size + (size - 1 - i)] = ((bits ushr i) and 1) != 0
            for (i in 8..14) modules[(size - 15 + i) * size + 8] = ((bits ushr i) and 1) != 0
            modules[(size - 8) * size + 8] = true
        }

        private fun drawVersionBits(version: Int, size: Int, modules: BooleanArray) {
            var rem = version
            repeat(12) {
                rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            }
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val dark = ((bits ushr i) and 1) != 0
                val a = size - 11 + (i % 3)
                val b = i / 3
                modules[b * size + a] = dark
                modules[a * size + b] = dark
            }
        }

        private fun penaltyScore(modules: BooleanArray, size: Int): Int {
            var penalty = 0
            // Rule 1: Runs of 5+ same-colored modules in rows/columns
            for (y in 0 until size) {
                var runColor = modules[y * size]
                var runLen = 1
                for (x in 1 until size) {
                    val c = modules[y * size + x]
                    if (c == runColor) {
                        runLen++
                        if (runLen == 5) penalty += 3 else if (runLen > 5) penalty += 1
                    } else {
                        runColor = c
                        runLen = 1
                    }
                }
            }
            for (x in 0 until size) {
                var runColor = modules[x]
                var runLen = 1
                for (y in 1 until size) {
                    val c = modules[y * size + x]
                    if (c == runColor) {
                        runLen++
                        if (runLen == 5) penalty += 3 else if (runLen > 5) penalty += 1
                    } else {
                        runColor = c
                        runLen = 1
                    }
                }
            }
            // Rule 2: 2x2 blocks of same color
            for (y in 0 until size - 1) {
                for (x in 0 until size - 1) {
                    val c = modules[y * size + x]
                    if (c == modules[y * size + x + 1] &&
                        c == modules[(y + 1) * size + x] &&
                        c == modules[(y + 1) * size + x + 1]
                    ) penalty += 3
                }
            }
            // Rule 4: Dark/light balance
            var darkCount = 0
            for (m in modules) if (m) darkCount++
            val total = size * size
            val k = (kotlin.math.abs(darkCount * 20 - total * 10) + total - 1) / total - 1
            penalty += maxOf(0, k) * 10
            return penalty
        }
    }
}
