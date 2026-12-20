package com.ukkera.pos.app.peripherals

import kotlin.test.Test
import kotlin.test.assertEquals

class LocalScanInputArabicDecimalTest {
    @Test
    fun normalizesArabicIndicPersianDigitsAndArabicDecimalSeparator() {
        assertEquals("12.50", LocalScanInputCoordinatorV1.normalizeArabicIndicDigits("١٢٫٥٠"))
        assertEquals("0.75", LocalScanInputCoordinatorV1.normalizeArabicIndicDigits("٠٫٧٥"))
        assertEquals("987.654", LocalScanInputCoordinatorV1.normalizeArabicIndicDigits("۹۸۷٫۶۵۴"))
        assertEquals("123.45", LocalScanInputCoordinatorV1.normalizeArabicIndicDigits("123.45"))
        assertEquals("6221000012345", LocalScanInputCoordinatorV1.normalizeArabicIndicDigits("٦٢٢١٠٠٠٠١٢٣٤٥"))
    }
}
