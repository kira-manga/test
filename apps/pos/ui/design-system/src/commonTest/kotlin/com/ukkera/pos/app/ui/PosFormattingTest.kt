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
}
