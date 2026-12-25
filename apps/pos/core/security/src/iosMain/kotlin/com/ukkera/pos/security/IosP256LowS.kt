package com.ukkera.pos.security

/**
 * Shared iOS native-custody P-256 DER <-> canonical low-S IEEE P1363 (64-byte) signature helpers
 * and hex/Base utilities used by iOS self-owned provisioner, target, and Master receipt custody
 * (#447, #436).
 */
internal object IosP256LowS {
    private val ORDER = hexToBytes("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551")
    private val HALF_ORDER = hexToBytes("7fffffff800000007fffffffffffffffde737d56d38bcf4279dce5617e3192a8")
    private val ZERO_32 = ByteArray(32)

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

    fun derToLowSP1363(der: ByteArray): ByteArray {
        require(der.size >= 8 && der[0] == 0x30.toByte()) { "Invalid ECDSA DER sequence" }
        var pos = 1
        val seqLen = readDerLength(der, pos)
        pos = seqLen.second
        require(pos + seqLen.first == der.size) { "Truncated ECDSA DER sequence" }
        require(der[pos] == 0x02.toByte()) { "Missing DER integer R" }
        pos += 1
        val rLen = readDerLength(der, pos)
        pos = rLen.second
        val rBytes = der.copyOfRange(pos, pos + rLen.first)
        pos += rLen.first
        require(der[pos] == 0x02.toByte()) { "Missing DER integer S" }
        pos += 1
        val sLen = readDerLength(der, pos)
        pos = sLen.second
        val sBytes = der.copyOfRange(pos, pos + sLen.first)
        pos += sLen.first
        require(pos == der.size) { "Trailing bytes in ECDSA DER signature" }

        val r32 = toFixed32(rBytes)
        val rawS32 = toFixed32(sBytes)
        val lowS32 = if (compareUnsigned(rawS32, HALF_ORDER) > 0) subtractUnsigned(ORDER, rawS32) else rawS32
        val out = ByteArray(64)
        r32.copyInto(out, 0)
        lowS32.copyInto(out, 32)
        rBytes.fill(0); sBytes.fill(0); r32.fill(0); rawS32.fill(0)
        if (lowS32 !== rawS32) lowS32.fill(0)
        return out
    }

    fun p1363ToDer(sig: ByteArray): ByteArray {
        require(sig.size == 64) { "Expected 64-byte P-256 P1363 signature" }
        val rDer = encodeDerInteger(sig.copyOfRange(0, 32))
        val sDer = encodeDerInteger(sig.copyOfRange(32, 64))
        val total = rDer.size + sDer.size
        require(total <= 127)
        val out = ByteArray(2 + total)
        out[0] = 0x30.toByte()
        out[1] = total.toByte()
        rDer.copyInto(out, 2)
        sDer.copyInto(out, 2 + rDer.size)
        return out
    }

    private fun readDerLength(bytes: ByteArray, offset: Int): Pair<Int, Int> {
        val first = bytes[offset].toInt() and 0xff
        if (first < 0x80) return first to (offset + 1)
        val count = first and 0x7f
        require(count in 1..2) { "Unsupported DER length encoding" }
        var len = 0
        for (i in 0 until count) {
            len = (len shl 8) or (bytes[offset + 1 + i].toInt() and 0xff)
        }
        return len to (offset + 1 + count)
    }

    private fun toFixed32(integer: ByteArray): ByteArray {
        var start = 0
        while (start < integer.size && integer[start] == 0.toByte()) start += 1
        val len = integer.size - start
        require(len in 1..32) { "P-256 ECDSA component out of range ($len bytes)" }
        val out = ByteArray(32)
        integer.copyInto(out, destinationOffset = 32 - len, startIndex = start, endIndex = integer.size)
        return out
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
        require(borrow == 0)
        return out
    }

    fun bytesToHex(bytes: ByteArray): String {
        val alphabet = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val v = b.toInt() and 0xff
                append(alphabet[v ushr 4])
                append(alphabet[v and 0x0f])
            }
        }
    }

    fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "Odd hex length" }
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = ((hex[i * 2].digitToInt(16) shl 4) or hex[i * 2 + 1].digitToInt(16)).toByte()
        }
        return out
    }
}

internal fun signIosCustodyDocumentP1363(key: IosSelfOwnedSigningKey, domain: String, payload: ByteArray): ByteArray {
    val der = when (domain) {
        SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN -> key.signBindingBody(payload)
        SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN -> key.signJournalRecord(payload)
        SelfOwnedIosNativeProfileV1.SDK_ASSOCIATION_DOMAIN -> key.signSdkAssociation(payload)
        else -> error("Unsupported iOS signing domain")
    }
    val p1363 = IosP256LowS.derToLowSP1363(der)
    check(key.verifyDomainSeparated(domain, payload, IosP256LowS.p1363ToDer(p1363))) {
        "iOS low-S signature self-verification failed"
    }
    return p1363
}
