package com.ukkera.pos.security

/**
 * Pure-Kotlin canonical NIST P-256 (secp256r1) ASN.1 DER <-> low-S IEEE P1363 (64-byte `r || s`)
 * signature codec shared across JVM, Android, and iOS.
 *
 * Enforces strict minimal DER length encoding, non-negative sign-bit, `0 < r < n`, `0 < s < n`
 * (and `s <= n / 2` for canonical low-S P1363 wire signatures), exact bounds checks, and zeroing
 * of all intermediate scalar buffers in `finally`.
 */
internal object P256LowSCodec {
    private val ORDER = hexToBytes("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551")
    private val HALF_ORDER = hexToBytes("7fffffff800000007fffffffffffffffde737d56d38bcf4279dce5617e3192a8")
    private val ZERO_32 = ByteArray(32)

    /** Returns true iff [sig] is a 64-byte P1363 signature with `0 < r < n` and `0 < s <= n/2`. */
    fun isCanonicalLowSP1363(sig: ByteArray): Boolean {
        if (sig.size != 64) return false
        val r = sig.copyOfRange(0, 32)
        val s = sig.copyOfRange(32, 64)
        return try {
            compareUnsigned(r, ZERO_32) > 0 &&
                compareUnsigned(r, ORDER) < 0 &&
                compareUnsigned(s, ZERO_32) > 0 &&
                compareUnsigned(s, HALF_ORDER) <= 0
        } finally {
            r.fill(0)
            s.fill(0)
        }
    }

    /**
     * Parses strict minimal DER ECDSA-P256 `(r, s)` with positive minimal integers `0 < r < n` and
     * `0 < s < n`, then canonicalizes `s` to low-S (`s <= n/2`) and returns 64-byte `r || s`.
     */
    fun derToLowSP1363(der: ByteArray): ByteArray {
        require(der.size in 8..72 && der[0].toInt() == 0x30 && (der[1].toInt() and 0xff) == der.size - 2) {
            "Invalid ECDSA DER sequence"
        }
        var r32: ByteArray? = null
        var rawS32: ByteArray? = null
        var lowS32: ByteArray? = null
        try {
            val (r, afterR) = readDerScalar32(der, 2)
            r32 = r
            val (s, afterS) = readDerScalar32(der, afterR)
            rawS32 = s
            require(afterS == der.size) { "Trailing bytes in ECDSA DER signature" }
            val canonicalS = if (compareUnsigned(s, HALF_ORDER) > 0) subtractUnsigned(ORDER, s) else s
            lowS32 = canonicalS
            val out = ByteArray(64)
            r.copyInto(out, 0)
            canonicalS.copyInto(out, 32)
            return out
        } finally {
            r32?.fill(0)
            rawS32?.fill(0)
            if (lowS32 !== rawS32) lowS32?.fill(0)
        }
    }

    /**
     * Normalizes a native 64-byte IEEE P1363 signature (`0 < r < n`, `0 < s < n`) to low-S.
     * Parsed wire signatures must reject high-S via [isCanonicalLowSP1363] / [lowSP1363ToDer].
     */
    fun canonicalizeP1363(raw: ByteArray): ByteArray {
        require(raw.size == 64) { "Expected 64-byte P-256 P1363 signature" }
        val r = raw.copyOfRange(0, 32)
        val s = raw.copyOfRange(32, 64)
        var lowS: ByteArray? = null
        try {
            require(
                compareUnsigned(r, ZERO_32) > 0 &&
                    compareUnsigned(r, ORDER) < 0 &&
                    compareUnsigned(s, ZERO_32) > 0 &&
                    compareUnsigned(s, ORDER) < 0,
            ) { "P-256 ECDSA scalar out of range" }
            val canonicalS = if (compareUnsigned(s, HALF_ORDER) > 0) subtractUnsigned(ORDER, s) else s
            lowS = canonicalS
            val out = ByteArray(64)
            r.copyInto(out, 0)
            canonicalS.copyInto(out, 32)
            return out
        } finally {
            r.fill(0)
            s.fill(0)
            if (lowS !== s) lowS?.fill(0)
        }
    }

    /**
     * Rejects non-canonical / high-S wire signatures and minimally reconstructs ASN.1 DER from a
     * canonical 64-byte low-S IEEE P1363 signature (`0 < r < n`, `0 < s <= n/2`).
     */
    fun lowSP1363ToDer(sig: ByteArray): ByteArray {
        require(sig.size == 64) { "Expected 64-byte P-256 P1363 signature" }
        val r = sig.copyOfRange(0, 32)
        val s = sig.copyOfRange(32, 64)
        var rDer: ByteArray? = null
        var sDer: ByteArray? = null
        try {
            require(
                compareUnsigned(r, ZERO_32) > 0 &&
                    compareUnsigned(r, ORDER) < 0 &&
                    compareUnsigned(s, ZERO_32) > 0 &&
                    compareUnsigned(s, HALF_ORDER) <= 0,
            ) { "Signature is not canonical low-S P-256 P1363" }
            val rd = encodeDerInteger(r)
            rDer = rd
            val sd = encodeDerInteger(s)
            sDer = sd
            val total = rd.size + sd.size
            require(total <= 127)
            val out = ByteArray(2 + total)
            out[0] = 0x30.toByte()
            out[1] = total.toByte()
            rd.copyInto(out, 2)
            sd.copyInto(out, 2 + rd.size)
            return out
        } finally {
            r.fill(0)
            s.fill(0)
            rDer?.fill(0)
            sDer?.fill(0)
        }
    }

    private fun readDerScalar32(der: ByteArray, offset: Int): Pair<ByteArray, Int> {
        require(offset + 2 <= der.size && der[offset].toInt() == 0x02) { "Missing DER integer tag" }
        val length = der[offset + 1].toInt() and 0xff
        val valueStart = offset + 2
        require(length in 1..33 && length <= der.size - valueStart) { "Invalid DER integer length" }
        val first = der[valueStart].toInt() and 0xff
        require(first < 0x80) { "Negative DER integer" }
        if (length > 1 && first == 0) {
            require((der[valueStart + 1].toInt() and 0x80) != 0) { "Non-minimal DER integer padding" }
        }
        val scalarStart = if (length == 33) {
            require(first == 0) { "DER integer exceeds 256 bits" }
            valueStart + 1
        } else {
            valueStart
        }
        val scalarLen = (valueStart + length) - scalarStart
        require(scalarLen in 1..32) { "DER scalar length out of bounds" }
        val out = ByteArray(32)
        try {
            der.copyInto(out, destinationOffset = 32 - scalarLen, startIndex = scalarStart, endIndex = valueStart + length)
            require(compareUnsigned(out, ZERO_32) > 0 && compareUnsigned(out, ORDER) < 0) {
                "DER scalar out of P-256 order range"
            }
            return out to (valueStart + length)
        } catch (failure: Throwable) {
            out.fill(0)
            throw failure
        }
    }

    private fun encodeDerInteger(fixed32: ByteArray): ByteArray {
        var start = 0
        while (start < fixed32.size - 1 && fixed32[start] == 0.toByte()) start += 1
        val needsSignPad = (fixed32[start].toInt() and 0x80) != 0
        val bodyLen = (fixed32.size - start) + if (needsSignPad) 1 else 0
        val out = ByteArray(2 + bodyLen)
        out[0] = 0x02.toByte()
        out[1] = bodyLen.toByte()
        var dst = 2
        if (needsSignPad) out[dst++] = 0
        fixed32.copyInto(out, dst, start, fixed32.size)
        return out
    }

    private fun compareUnsigned(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until 32) {
            val x = a[i].toInt() and 0xff
            val y = b[i].toInt() and 0xff
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun subtractUnsigned(a: ByteArray, b: ByteArray): ByteArray {
        val out = ByteArray(32)
        var borrow = 0
        for (i in 31 downTo 0) {
            val diff = (a[i].toInt() and 0xff) - (b[i].toInt() and 0xff) - borrow
            if (diff < 0) {
                out[i] = (diff + 256).toByte()
                borrow = 1
            } else {
                out[i] = diff.toByte()
                borrow = 0
            }
        }
        if (borrow != 0) {
            out.fill(0)
            throw IllegalArgumentException("Unsigned underflow")
        }
        return out
    }

    internal fun bytesToHex(bytes: ByteArray): String {
        val alphabet = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val v = b.toInt() and 0xff
                append(alphabet[v ushr 4])
                append(alphabet[v and 0x0f])
            }
        }
    }

    internal fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "Odd hex length" }
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = ((hex[i * 2].digitToInt(16) shl 4) or hex[i * 2 + 1].digitToInt(16)).toByte()
        }
        return out
    }
}
