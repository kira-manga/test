package com.ukkera.pos.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PosFormattingTest {

    @Test
    fun formatLocalizedMoneyTextDoesNotInflateCommaDecimals100x() {
        // European comma-decimal string "12,50 EGP" must NOT be silently stripped to "1,250.00 EGP" (100x inflation).
        val ungroupedCommaDecimal = formatLocalizedMoneyText("12,50 EGP", AppLanguage.ENGLISH)
        assertEquals("12,50 EGP", ungroupedCommaDecimal)

        // Valid thousands-grouped amount formats cleanly.
        val validGrouped = formatLocalizedMoneyText("1,250.50 EGP", AppLanguage.ENGLISH)
        assertTrue(isFormattedGroupedMoney(validGrouped))
        assertTrue(validGrouped.contains("1,250.50"))
    }

    @Test
    fun formatLocalizedMoneyTextPreservesPlusSignAndRejectsDualCurrency() {
        val positiveVariance = formatLocalizedMoneyText("+25.00 EGP", AppLanguage.ENGLISH)
        assertTrue(positiveVariance.contains("+25.00"), "Expected '+' sign preserved, got: $positiveVariance")

        val dualCurrency = formatLocalizedMoneyText("EGP 10.00 ج.م", AppLanguage.ENGLISH)
        assertEquals("EGP 10.00 ج.م", dualCurrency)

        val bareNumber = formatLocalizedMoneyText("10.00", AppLanguage.ENGLISH)
        assertEquals("10.00", bareNumber)
    }

    @Test
    fun humanizeRecordStatusTranslatesArabicAndUsesExactTokenSeverity() {
        assertEquals("مغلق", humanizeRecordStatus("CLOSED", AppLanguage.ARABIC).label)
        assertEquals("مُلغى الصلاحية", humanizeRecordStatus("REVOKED", AppLanguage.ARABIC).label)
        assertEquals("موقوف", humanizeRecordStatus("SUSPENDED", AppLanguage.ARABIC).label)
        assertEquals("ملغى", humanizeRecordStatus("VOIDED", AppLanguage.ARABIC).label)

        // Substring "LOW" inside "FOLLOW_UP" or "HOLD" inside "THRESHOLD_OK" must NOT trigger caution/error.
        val followUp = humanizeRecordStatus("FOLLOW_UP", AppLanguage.ENGLISH)
        assertFalse(followUp.caution)
        assertFalse(followUp.error)

        val thresholdOk = humanizeRecordStatus("THRESHOLD_OK", AppLanguage.ENGLISH)
        assertFalse(thresholdOk.caution)
        assertFalse(thresholdOk.error)
    }

    @Test
    fun isolateIdentifiersInRtlPreservesTrailingSentencePunctuation() {
        val arabicSentence = "الطلب #1042."
        val isolated = isolateIdentifiersInRtl(arabicSentence, AppLanguage.ARABIC)
        assertEquals("الطلب \u2066#1042\u2069.", isolated)
    }

    @Test
    fun formatFixedDecimalAndStorageBytesAndAsciiDigitsWorkAcrossScales() {
        assertEquals("100", formatFixedDecimal(100L, 0))
        assertEquals("12.50", formatFixedDecimal(1250L, 2))
        assertEquals("12.345", formatFixedDecimal(12345L, 3))
        assertEquals("-0.005", formatFixedDecimal(-5L, 3))
        assertEquals("-92233720368547758.08", formatFixedDecimal(Long.MIN_VALUE, 2))

        assertEquals("512 B", formatStorageBytes(512L, AppLanguage.ENGLISH))
        assertEquals("2.0 KB", formatStorageBytes(2_048L, AppLanguage.ENGLISH))
        assertEquals("1.5 MB", formatStorageBytes(1_572_864L, AppLanguage.ENGLISH))
        assertEquals("\u2066٥١٢\u2069 بايت", formatStorageBytes(512L, AppLanguage.ARABIC))
        assertEquals("\u2066٢٫٠\u2069 ك.ب", formatStorageBytes(2_048L, AppLanguage.ARABIC))
        assertEquals("\u2066١٫٥\u2069 م.ب", formatStorageBytes(1_572_864L, AppLanguage.ARABIC))
        assertEquals("\u2066١٫٠\u2069 ج.ب", formatStorageBytes(1_073_741_824L, AppLanguage.ARABIC))

        assertEquals("9100", normalizeAsciiDigits("٩١٠٠"))
        assertEquals("12345", normalizeAsciiDigits("۱۲۳۴۵"))
    }
}
