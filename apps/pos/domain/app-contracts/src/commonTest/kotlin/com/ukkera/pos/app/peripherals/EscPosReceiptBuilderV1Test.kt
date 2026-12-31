package com.ukkera.pos.app.peripherals

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EscPosReceiptBuilderV1Test {
    @Test
    fun sampleBilingualTestReceiptEncodesInPc864WithZeroQuestionMarkFallbacks() {
        val sample = EscPosReceiptBuilderV1.sampleBilingualTestReceipt(branchNameEn = "Main Store")
        val bytes = EscPosReceiptBuilderV1.encodeReceipt(
            document = sample,
            columns = 42,
            encodingMode = EscPosEncodingMode.PC864_ARABIC_SHAPED,
        )
        assertTrue(bytes.isNotEmpty())
        assertFalse(
            bytes.any { it == 0x3F.toByte() },
            "PC864 encoding of sampleBilingualTestReceipt must never emit literal '?' (0x3F) fallback bytes",
        )
    }

    @Test
    fun arabicDiacriticsAreSkippedDuringContextualJoiningAndStrippedForPc864() {
        // "عُكرة" has damma (\u064F) between ع and ك: ع must join as initial (\uFECB),
        // ك as medial (\uFEDC), ر as final (\uFEAE), ة as isolated (\uFE93), reversed for visual LTR.
        val shaped = EscPosReceiptBuilderV1.shapeArabicForThermal("عُكرة")
        assertEquals("\uFE93\uFEAE\uFEDC\uFECB", shaped)
        val pc864 = EscPosReceiptBuilderV1.encodePc864Line("فرع عُكرة لنقاط البيع")
        assertFalse(pc864.any { it == 0x3F.toByte() })

        // Lam + fatha + Alef still forms the Lam-Alef ligature cleanly.
        val lamAlef = EscPosReceiptBuilderV1.shapeArabicForThermal("لَا")
        assertEquals("\uFEFB", lamAlef)
    }

    @Test
    fun arabicPunctuationMapsToExactPc864CodePoints() {
        val comma = EscPosReceiptBuilderV1.encodePc864Line("\u060C")
        val semicolon = EscPosReceiptBuilderV1.encodePc864Line("\u061B")
        val question = EscPosReceiptBuilderV1.encodePc864Line("\u061F")
        assertContentEquals(byteArrayOf(0xAC.toByte()), comma)
        assertContentEquals(byteArrayOf(0xBB.toByte()), semicolon)
        assertContentEquals(byteArrayOf(0xBF.toByte()), question)
    }
}
