package com.ukkera.pos.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Wave19DesignSystemTest {

    @Test
    fun problemRegistryAcceptsBothTwoDigitAndThreeDigitCodesAndRejectsMalformed() {
        val validCodes = listOf(
            "POS-SYS-01",
            "POS-AUTH-02",
            "POS-CAT-06",
            "POS-CAT-021",
            "POS-STK-001",
            "POS-NET-002",
            "POS-SYNC-01",
        )
        for (code in validCodes) {
            assertTrue(
                PosProblemRegistry.valid(code, "cashier.checkout"),
                "Expected valid code: $code",
            )
        }

        val invalidCodes = listOf(
            "POS-A-01",
            "POS-SYS-1",
            "POS-SYS-1234",
            "ERR-SYS-01",
            "POS-123-01",
            "pos-sys-01",
            "",
        )
        for (code in invalidCodes) {
            assertFalse(
                PosProblemRegistry.valid(code, "cashier.checkout"),
                "Expected invalid code to be rejected: $code",
            )
        }
    }

    @Test
    fun parseIsoInstantMillisSupportsUtcOffsetsFractionalSecondsAndSpaceSeparator() {
        val expectedUtc = isoDateToEpochMillis("2026-04-15")!! + 12 * 3_600_000L + 30 * 60_000L

        // UTC Z
        assertEquals(expectedUtc, parseIsoInstantMillis("2026-04-15T12:30:00Z"))
        assertEquals(expectedUtc, parseIsoInstantMillis("2026-04-15T12:30Z"))
        assertEquals(expectedUtc, parseIsoInstantMillis("2026-04-15 12:30:00Z"))
        assertEquals(expectedUtc, parseIsoInstantMillis("2026-04-15 12:30:00"))

        // Explicit positive and negative offsets (+02:00, +0200, -05:30)
        assertEquals(expectedUtc, parseIsoInstantMillis("2026-04-15T14:30:00+02:00"))
        assertEquals(expectedUtc, parseIsoInstantMillis("2026-04-15T14:30:00+0200"))
        assertEquals(expectedUtc, parseIsoInstantMillis("2026-04-15T07:00:00-05:30"))

        // Fractional seconds (truncated cleanly to ms)
        assertEquals(expectedUtc + 500L, parseIsoInstantMillis("2026-04-15T12:30:00.5Z"))
        assertEquals(expectedUtc + 123L, parseIsoInstantMillis("2026-04-15T14:30:00.123456+02:00"))

        // Pickers delegate to offset-aware parser
        assertEquals(expectedUtc, isoDateTimeToEpochMillis("2026-04-15T14:30:00+02:00"))

        // Reject invalid dates, clock times, and offsets
        assertNull(parseIsoInstantMillis("2026-02-29T12:00:00Z"))
        assertNull(parseIsoInstantMillis("2026-04-15T24:00:00Z"))
        assertNull(parseIsoInstantMillis("2026-04-15T12:60:00Z"))
        assertNull(parseIsoInstantMillis("2026-04-15T12:00:00+25:00"))
        assertNull(parseIsoInstantMillis("not-an-instant"))
    }

    @Test
    fun formatPosDateTimeAndInclusiveRangeRespectOffsetAndNeverShowTomorrowForToday() {
        val instant = "2026-04-15T12:30:00Z"

        // UTC (offset 0)
        assertEquals("15 Apr 2026, 12:30 PM", formatPosDateTime(instant, AppLanguage.ENGLISH))
        assertEquals("١٥ أبريل ٢٠٢٦، \u2066١٢:٣٠\u2069 م", formatPosDateTime(instant, AppLanguage.ARABIC))
        assertEquals("15 April 2026, 12:30 PM", formatPosDateTime(instant, AppLanguage.ENGLISH, style = PosDateTimeStyle.FULL))

        // Cairo UTC+02:00 (offset +120m): 12:30Z -> 02:30 PM
        assertEquals("15 Apr 2026, 02:30 PM", formatPosDateTime(instant, AppLanguage.ENGLISH, utcOffsetMinutes = 120))
        assertEquals("١٥ أبريل ٢٠٢٦، \u2066٠٢:٣٠\u2069 م", formatPosDateTime(instant, AppLanguage.ARABIC, utcOffsetMinutes = 120))
        assertEquals("14:30", formatPosTime(instant, AppLanguage.ENGLISH, utcOffsetMinutes = 120, use24Hour = true))
        assertEquals("\u2066١٤:٣٠\u2069", formatPosTime(instant, AppLanguage.ARABIC, utcOffsetMinutes = 120, use24Hour = true))

        // Offset-bearing input converted into store offset
        assertEquals("15 Apr 2026, 02:30 PM", formatPosDateTime("2026-04-15T14:30:00+02:00", AppLanguage.ENGLISH, utcOffsetMinutes = 120))

        // Half-open exclusive Today range in UTC: [2026-04-15T00:00:00Z, 2026-04-16T00:00:00Z) -> single day!
        assertEquals(
            "15 Apr 2026",
            formatInclusiveDateRange("2026-04-15T00:00:00Z", "2026-04-16T00:00:00Z", AppLanguage.ENGLISH),
        )
        assertEquals(
            "١٥ أبريل ٢٠٢٦",
            formatInclusiveDateRange("2026-04-15T00:00:00Z", "2026-04-16T00:00:00Z", AppLanguage.ARABIC),
        )

        // Half-open exclusive Today range in Cairo (+02:00): [2026-04-14T22:00:00Z, 2026-04-15T22:00:00Z)
        assertEquals(
            "15 Apr 2026",
            formatInclusiveDateRange("2026-04-14T22:00:00Z", "2026-04-15T22:00:00Z", AppLanguage.ENGLISH, utcOffsetMinutes = 120),
        )
        assertEquals(
            "١٥ أبريل ٢٠٢٦",
            formatInclusiveDateRange("2026-04-14T22:00:00Z", "2026-04-15T22:00:00Z", AppLanguage.ARABIC, utcOffsetMinutes = 120),
        )

        // Multi-day half-open exclusive 7-day range
        assertEquals(
            "9 Apr 2026 – 15 Apr 2026",
            formatInclusiveDateRange("2026-04-09T00:00:00Z", "2026-04-16T00:00:00Z", AppLanguage.ENGLISH),
        )
        assertEquals(
            "٩ أبريل ٢٠٢٦ – ١٥ أبريل ٢٠٢٦",
            formatInclusiveDateRange("2026-04-09T00:00:00Z", "2026-04-16T00:00:00Z", AppLanguage.ARABIC),
        )

        // Date-only exclusive range
        assertEquals(
            "15 Apr 2026",
            formatInclusiveDateRange("2026-04-15", "2026-04-16", AppLanguage.ENGLISH),
        )
    }

    @Test
    fun formatStorageBytesAndHumanizeRecordStatusCoverAllWave19Additions() {
        assertEquals("\u2066٠\u2069 بايت", formatStorageBytes(0L, AppLanguage.ARABIC))
        assertEquals("\u2066٥١٢\u2069 بايت", formatStorageBytes(512L, AppLanguage.ARABIC))
        assertEquals("\u2066٢٫٠\u2069 ك.ب", formatStorageBytes(2_048L, AppLanguage.ARABIC))
        assertEquals("\u2066١٫٥\u2069 م.ب", formatStorageBytes(1_572_864L, AppLanguage.ARABIC))
        assertEquals("\u2066٢٫٥\u2069 ج.ب", formatStorageBytes(2_684_354_560L, AppLanguage.ARABIC))

        val statuses = listOf(
            "STAGED",
            "DISPATCHED",
            "APPLIED",
            "RECORDED",
            "SERVED",
            "VOID",
            "EXPIRED",
            "ARCHIVED",
            "AWAITING_RECEIPT",
            "COUNTING",
            "SUBMITTED_CLOSED",
        )
        for (raw in statuses) {
            val ar = humanizeRecordStatus(raw, AppLanguage.ARABIC)
            val en = humanizeRecordStatus(raw, AppLanguage.ENGLISH)
            assertTrue(containsArabicCharacters(ar.label), "Expected Arabic label for $raw, got '${ar.label}'")
            assertFalse(en.label.contains('_'), "Expected humanized English label for $raw, got '${en.label}'")
        }
        assertTrue(humanizeRecordStatus("VOID", AppLanguage.ARABIC).error)
        assertTrue(humanizeRecordStatus("EXPIRED", AppLanguage.ARABIC).error)
        assertTrue(humanizeRecordStatus("STAGED", AppLanguage.ARABIC).caution)
        assertTrue(humanizeRecordStatus("AWAITING_RECEIPT", AppLanguage.ARABIC).caution)
        assertTrue(humanizeRecordStatus("DISPATCHED", AppLanguage.ARABIC).info)
        assertTrue(humanizeRecordStatus("COUNTING", AppLanguage.ARABIC).info)
        assertTrue(humanizeRecordStatus("ARCHIVED", AppLanguage.ARABIC).info)
        assertTrue(humanizeRecordStatus("SUBMITTED_CLOSED", AppLanguage.ARABIC).info)
    }

    @Test
    fun responsiveGridColumnsTopBarOverrideRegistryAndArabicDetectionWork() {
        assertEquals(1, computeResponsiveGridColumns(360f, 280f))
        assertEquals(2, computeResponsiveGridColumns(640f, 280f))
        assertEquals(3, computeResponsiveGridColumns(960f, 280f))
        assertEquals(4, computeResponsiveGridColumns(1440f, 280f, maxColumns = 4))

        val registry = PosTopBarOverrideRegistry()
        assertNull(registry.activeOverride)
        var popped = 0
        registry.register("first", PosTopBarOverride(title = "Order #1042", parentTitle = "Orders", onNavigateUp = { popped += 1 }))
        assertEquals("Order #1042", registry.activeOverride?.title)
        registry.register("second", PosTopBarOverride(title = "Edit Line", parentTitle = "Order #1042", onNavigateUp = { popped += 10 }))
        assertEquals("Edit Line", registry.activeOverride?.title)
        registry.activeOverride?.onNavigateUp?.invoke()
        assertEquals(10, popped)
        registry.unregister("second")
        assertEquals("Order #1042", registry.activeOverride?.title)
        registry.clear()
        assertNull(registry.activeOverride)

        // Broadened Arabic script check covers Extended & Presentation Forms
        assertTrue(containsArabicCharacters("عُكّرة"))
        assertTrue(containsArabicCharacters("\u0750"))
        assertTrue(containsArabicCharacters("\u08A0"))
        assertTrue(containsArabicCharacters("\uFB50"))
        assertTrue(containsArabicCharacters("\uFE8D"))
        assertFalse(containsArabicCharacters("Ukkera POS 123"))
    }
}
