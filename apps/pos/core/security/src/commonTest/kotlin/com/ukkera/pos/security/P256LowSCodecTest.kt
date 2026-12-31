package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class P256LowSCodecTest {
    private val orderHex = "ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551"
    private val halfOrderHex = "7fffffff800000007fffffffffffffffde737d56d38bcf4279dce5617e3192a8"
    private val halfOrderPlusOneHex = "7fffffff800000007fffffffffffffffde737d56d38bcf4279dce5617e3192a9"
    private val orderMinusOneHex = "ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632550"
    private val oneHex = "0000000000000000000000000000000000000000000000000000000000000001"
    private val highBitRHex = "8000000000000000000000000000000000000000000000000000000000000007"
    private val zeroHex = "0000000000000000000000000000000000000000000000000000000000000000"

    @Test
    fun canonicalLowSP1363RoundTripsWithMinimalDer() {
        val sig = P256LowSCodec.hexToBytes(highBitRHex + halfOrderHex)
        assertTrue(P256LowSCodec.isCanonicalLowSP1363(sig))
        val der = P256LowSCodec.lowSP1363ToDer(sig)
        // R has MSB=1 so DER INTEGER length is 33 with leading 0x00; S has MSB=0 so length is 32.
        assertEquals(0x30.toByte(), der[0])
        assertEquals((der.size - 2).toByte(), der[1])
        assertEquals(0x02.toByte(), der[2])
        assertEquals(33.toByte(), der[3])
        assertEquals(0x00.toByte(), der[4])
        val back = P256LowSCodec.derToLowSP1363(der)
        assertContentEquals(sig, back)
    }

    @Test
    fun smallScalarsEncodeMinimallyAndRoundTrip() {
        val sig = P256LowSCodec.hexToBytes(oneHex + oneHex)
        assertTrue(P256LowSCodec.isCanonicalLowSP1363(sig))
        val der = P256LowSCodec.lowSP1363ToDer(sig)
        assertContentEquals(byteArrayOf(0x30, 0x06, 0x02, 0x01, 0x01, 0x02, 0x01, 0x01), der)
        assertContentEquals(sig, P256LowSCodec.derToLowSP1363(der))
    }

    @Test
    fun highSScalarsAreCanonicalizedFromDerAndP1363ButRejectedByWireToDer() {
        val highS = P256LowSCodec.hexToBytes(oneHex + orderMinusOneHex)
        assertFalse(P256LowSCodec.isCanonicalLowSP1363(highS))
        assertFailsWith<IllegalArgumentException> { P256LowSCodec.lowSP1363ToDer(highS) }

        val canonical = P256LowSCodec.canonicalizeP1363(highS)
        assertTrue(P256LowSCodec.isCanonicalLowSP1363(canonical))
        assertContentEquals(P256LowSCodec.hexToBytes(oneHex + oneHex), canonical)

        // Half order + 1 canonicalizes to half order.
        val halfPlusOne = P256LowSCodec.hexToBytes(highBitRHex + halfOrderPlusOneHex)
        assertFalse(P256LowSCodec.isCanonicalLowSP1363(halfPlusOne))
        val canonicalHalf = P256LowSCodec.canonicalizeP1363(halfPlusOne)
        assertContentEquals(P256LowSCodec.hexToBytes(highBitRHex + halfOrderHex), canonicalHalf)

        // DER carrying S = n - 1 canonicalizes to S = 1.
        val sOrderMinusOne = P256LowSCodec.hexToBytes(orderMinusOneHex)
        val derHighS = byteArrayOf(0x30, 38, 0x02, 0x01, 0x01, 0x02, 33, 0x00) + sOrderMinusOne
        assertContentEquals(P256LowSCodec.hexToBytes(oneHex + oneHex), P256LowSCodec.derToLowSP1363(derHighS))
    }

    @Test
    fun rejectsMalformedNonMinimalAndOutOfRangeDerAndP1363() {
        // Zero scalars and >= order scalars rejected
        assertFalse(P256LowSCodec.isCanonicalLowSP1363(P256LowSCodec.hexToBytes(zeroHex + oneHex)))
        assertFalse(P256LowSCodec.isCanonicalLowSP1363(P256LowSCodec.hexToBytes(oneHex + zeroHex)))
        assertFalse(P256LowSCodec.isCanonicalLowSP1363(P256LowSCodec.hexToBytes(orderHex + oneHex)))
        assertFailsWith<IllegalArgumentException> {
            P256LowSCodec.canonicalizeP1363(P256LowSCodec.hexToBytes(orderHex + oneHex))
        }
        assertFailsWith<IllegalArgumentException> {
            P256LowSCodec.canonicalizeP1363(P256LowSCodec.hexToBytes(oneHex + orderHex))
        }

        // Negative DER integer (MSB set without leading 0x00)
        assertFailsWith<IllegalArgumentException> {
            P256LowSCodec.derToLowSP1363(byteArrayOf(0x30, 0x06, 0x02, 0x01, 0x80.toByte(), 0x02, 0x01, 0x01))
        }
        // Non-minimal leading 0x00 when next byte MSB is 0
        assertFailsWith<IllegalArgumentException> {
            P256LowSCodec.derToLowSP1363(byteArrayOf(0x30, 0x07, 0x02, 0x02, 0x00, 0x7f, 0x02, 0x01, 0x01))
        }
        // Trailing bytes after sequence
        assertFailsWith<IllegalArgumentException> {
            P256LowSCodec.derToLowSP1363(byteArrayOf(0x30, 0x06, 0x02, 0x01, 0x01, 0x02, 0x01, 0x01, 0x00))
        }
        // Non-minimal long-form sequence length (0x81 0x06)
        assertFailsWith<IllegalArgumentException> {
            P256LowSCodec.derToLowSP1363(byteArrayOf(0x30, 0x81.toByte(), 0x06, 0x02, 0x01, 0x01, 0x02, 0x01, 0x01))
        }
        // Scalar equal to order n in DER
        val nBytes = P256LowSCodec.hexToBytes(orderHex)
        assertFailsWith<IllegalArgumentException> {
            P256LowSCodec.derToLowSP1363(byteArrayOf(0x30, 38, 0x02, 33, 0x00) + nBytes + byteArrayOf(0x02, 0x01, 0x01))
        }
        // Scalar equal to 0 in DER
        assertFailsWith<IllegalArgumentException> {
            P256LowSCodec.derToLowSP1363(byteArrayOf(0x30, 0x06, 0x02, 0x01, 0x00, 0x02, 0x01, 0x01))
        }
    }

    @Test
    fun pureKotlinBootIdDerivationsAreCanonicalUuidV8() {
        val installation = DomainId("00000000-0000-4000-8000-000000000301")
        assertEquals(DomainId("191cc8ac-51a8-8031-8020-e10942e067ff"), SelfOwnedBootMark.androidBootId(installation, 0))
        assertEquals(DomainId("885b3449-918b-8093-b24a-c1112da87dd6"), SelfOwnedBootMark.androidBootId(installation, 42))
        val desktopId = SelfOwnedBootMark.desktopSessionBootId(installation, "11111111-2222-4333-8444-555555555555")
        assertEquals('8', desktopId.value[14])
        assertTrue(desktopId.value[19] in setOf('8', '9', 'a', 'b'))
    }
}
