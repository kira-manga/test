package com.ukkera.pos.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PosPickersAndHelpersTest {

    @Test
    fun isoDateAndEpochMillisRoundTripAcrossEpochLeapYearsAnd2026() {
        // Unix epoch
        assertEquals(0L, isoDateToEpochMillis("1970-01-01"))
        assertEquals("1970-01-01", epochMillisToIsoDate(0L))

        // Day before Unix epoch (floor division must not round toward zero)
        assertEquals(-86_400_000L, isoDateToEpochMillis("1969-12-31"))
        assertEquals("1969-12-31", epochMillisToIsoDate(-86_400_000L))
        assertEquals("1969-12-31", epochMillisToIsoDate(-1L))

        // Leap years (2000 divisible by 400, 2024 divisible by 4)
        val feb29_2000 = isoDateToEpochMillis("2000-02-29")
        assertNotNull(feb29_2000)
        assertEquals("2000-02-29", epochMillisToIsoDate(feb29_2000))

        val feb29_2024 = isoDateToEpochMillis("2024-02-29")
        assertNotNull(feb29_2024)
        assertEquals("2024-02-29", epochMillisToIsoDate(feb29_2024))
        assertEquals("2024-03-01", epochMillisToIsoDate(feb29_2024 + 86_400_000L))

        // Non-leap years must reject Feb 29
        assertNull(isoDateToEpochMillis("1900-02-29"))
        assertNull(isoDateToEpochMillis("2026-02-29"))
        assertNull(isoDateToEpochMillis("2026-13-01"))
        assertNull(isoDateToEpochMillis("2026-04-31"))
        assertNull(isoDateToEpochMillis("not-a-date"))

        // 2026 reference dates
        val dec30_2026 = isoDateToEpochMillis("2026-12-30")
        assertNotNull(dec30_2026)
        assertEquals("2026-12-30", epochMillisToIsoDate(dec30_2026))
        assertEquals("30 Dec 2026", formatDisplayDate("2026-12-30", AppLanguage.ENGLISH))
        assertEquals("٣٠ ديسمبر ٢٠٢٦", formatDisplayDate("2026-12-30", AppLanguage.ARABIC))
    }

    @Test
    fun isoDateTimeRoundTripsAndResolvesDateRangePresets() {
        val iso = "2026-07-15T14:35:00Z"
        val millis = isoDateTimeToEpochMillis(iso)
        assertNotNull(millis)
        assertEquals(iso, epochMillisToIsoDateTime(millis))

        assertEquals("15 Jul 2026, 02:35 PM", formatDisplayDateTime(iso, AppLanguage.ENGLISH))
        assertEquals("١٥ يوليو ٢٠٢٦، \u2066٠٢:٣٥\u2069 م", formatDisplayDateTime(iso, AppLanguage.ARABIC))

        // Accepts omitted seconds as well
        assertEquals(millis, isoDateTimeToEpochMillis("2026-07-15T14:35Z"))
        assertNull(isoDateTimeToEpochMillis("2026-07-15T25:00:00Z"))

        // Date range presets
        val todayRange = resolveDateRangePreset(PosDateRangePreset.TODAY, millis)
        assertEquals("2026-07-15", todayRange.startDateIso)
        assertEquals("2026-07-15", todayRange.endDateIso)
        assertEquals("2026-07-15T00:00:00Z" to "2026-07-15T23:59:59Z", todayRange.toUtcInstantRange())

        val last7 = resolveDateRangePreset(PosDateRangePreset.LAST_7_DAYS, millis)
        assertEquals("2026-07-09", last7.startDateIso)
        assertEquals("2026-07-15", last7.endDateIso)

        val last30 = resolveDateRangePreset(PosDateRangePreset.LAST_30_DAYS, millis)
        assertEquals("2026-06-16", last30.startDateIso)
        assertEquals("2026-07-15", last30.endDateIso)

        val allTime = resolveDateRangePreset(PosDateRangePreset.ALL_TIME, millis)
        assertNull(allTime.startDateIso)
        assertNull(allTime.endDateIso)
    }

    @Test
    fun formatMinutesSinceMidnightHandles12hAnd24hInEnglishAndArabic() {
        assertEquals("12:00 AM", formatMinutesSinceMidnight(0, AppLanguage.ENGLISH))
        assertEquals("\u2066١٢:٠٠\u2069 ص", formatMinutesSinceMidnight(0, AppLanguage.ARABIC))

        assertEquals("04:00 AM", formatMinutesSinceMidnight(240, AppLanguage.ENGLISH))
        assertEquals("\u2066٠٤:٠٠\u2069 ص", formatMinutesSinceMidnight(240, AppLanguage.ARABIC))

        assertEquals("12:00 PM", formatMinutesSinceMidnight(720, AppLanguage.ENGLISH))
        assertEquals("\u2066١٢:٠٠\u2069 م", formatMinutesSinceMidnight(720, AppLanguage.ARABIC))

        assertEquals("03:45 PM", formatMinutesSinceMidnight(15 * 60 + 45, AppLanguage.ENGLISH))
        assertEquals("\u2066٠٣:٤٥\u2069 م", formatMinutesSinceMidnight(15 * 60 + 45, AppLanguage.ARABIC))

        assertEquals("23:59", formatMinutesSinceMidnight(1439, AppLanguage.ENGLISH, use24Hour = true))
        assertEquals("\u2066٢٣:٥٩\u2069", formatMinutesSinceMidnight(1439, AppLanguage.ARABIC, use24Hour = true))
    }

    @Test
    fun majorAndMinorUnitsExactArithmeticIncludingArabicDigitsAndExtremeLongs() {
        assertEquals(1250L, majorToMinorUnits("12.50"))
        assertEquals(1250L, majorToMinorUnits("12.5"))
        assertEquals(1200L, majorToMinorUnits("12"))
        assertEquals(5L, majorToMinorUnits("0.05"))
        assertEquals(-1025L, majorToMinorUnits("-10.25"))
        assertEquals(1250L, majorToMinorUnits("١٢٫٥٠"))
        assertEquals(12345L, majorToMinorUnits("12.345", fractionDigits = 3))
        assertEquals(500L, majorToMinorUnits("500", fractionDigits = 0))

        // Reject invalid precision or garbage
        assertNull(majorToMinorUnits(""))
        assertNull(majorToMinorUnits("."))
        assertNull(majorToMinorUnits("12.345", fractionDigits = 2))
        assertNull(majorToMinorUnits("12.5", fractionDigits = 0))
        assertNull(majorToMinorUnits("12.3.4"))
        assertNull(majorToMinorUnits("abc"))

        // Inverse formatting
        assertEquals("12.50", minorUnitsToMajor(1250L))
        assertEquals("0.05", minorUnitsToMajor(5L))
        assertEquals("-10.25", minorUnitsToMajor(-1025L))
        assertEquals("0.00", minorUnitsToMajor(0L))
        assertEquals("500", minorUnitsToMajor(500L, fractionDigits = 0))
        assertEquals("-92233720368547758.08", minorUnitsToMajor(Long.MIN_VALUE, fractionDigits = 2))
    }

    @Test
    fun percentAndBasisPointsConversionsRoundTripCleanly() {
        assertEquals(0, percentToBasisPoints("0"))
        assertEquals(500, percentToBasisPoints("5"))
        assertEquals(1450, percentToBasisPoints("14.5"))
        assertEquals(1425, percentToBasisPoints("14.25%"))
        assertEquals(1450, percentToBasisPoints("١٤٫٥٪"))
        assertEquals(10_000, percentToBasisPoints("100"))
        assertNull(percentToBasisPoints("14.255"))
        assertNull(percentToBasisPoints("invalid"))

        assertEquals("0", basisPointsToPercent(0))
        assertEquals("5", basisPointsToPercent(500))
        assertEquals("14.5", basisPointsToPercent(1450))
        assertEquals("14.25", basisPointsToPercent(1425))
        assertEquals("100", basisPointsToPercent(10_000))

        for (bps in listOf(0, 1, 50, 500, 1400, 1450, 1425, 2500, 10_000)) {
            assertEquals(bps, percentToBasisPoints(basisPointsToPercent(bps)))
        }
    }

    @Test
    fun durationConversionsAndFormattingCoverAllPresets() {
        assertEquals(30_000L, durationToMillis(30, PosDurationUnit.SECONDS))
        assertEquals(300_000L, durationToMillis(5, PosDurationUnit.MINUTES))
        assertEquals(28_800_000L, durationToMillis(8, PosDurationUnit.HOURS))
        assertNull(durationToMillis(-1, PosDurationUnit.SECONDS))
        assertNull(durationToMillis(Long.MAX_VALUE, PosDurationUnit.HOURS))

        assertEquals(PosDurationValue(30, PosDurationUnit.SECONDS), millisToDurationValue(30_000L))
        assertEquals(PosDurationValue(5, PosDurationUnit.MINUTES), millisToDurationValue(300_000L))
        assertEquals(PosDurationValue(8, PosDurationUnit.HOURS), millisToDurationValue(28_800_000L))

        assertEquals("30s", formatDurationHuman(30_000L, AppLanguage.ENGLISH))
        assertEquals("٣٠ ث", formatDurationHuman(30_000L, AppLanguage.ARABIC))
        assertEquals("2m", formatDurationHuman(120_000L, AppLanguage.ENGLISH))
        assertEquals("٢ د", formatDurationHuman(120_000L, AppLanguage.ARABIC))
        assertEquals("1h", formatDurationHuman(3_600_000L, AppLanguage.ENGLISH))
        assertEquals("١ س", formatDurationHuman(3_600_000L, AppLanguage.ARABIC))
        assertEquals("1m 30s", formatDurationHuman(90_000L, AppLanguage.ENGLISH))
        assertEquals("١ د ٣٠ ث", formatDurationHuman(90_000L, AppLanguage.ARABIC))
        assertEquals(8, DEFAULT_DURATION_PRESETS_MILLIS.size)
    }

    @Test
    fun pendingBadgeAndIconsCoverAllRequiredEntries() {
        assertEquals("3 pending", formatPendingBadgeLabel(3, AppLanguage.ENGLISH))
        assertEquals("٣ معلّقة", formatPendingBadgeLabel(3, AppLanguage.ARABIC))
        assertEquals("0 pending", formatPendingBadgeLabel(-5, AppLanguage.ENGLISH))

        assertFalse(PosPendingItemStatus.READY_TO_SUBMIT.isUrgent())
        assertFalse(PosPendingItemStatus.NEEDS_APPROVAL.isUrgent())
        assertFalse(PosPendingItemStatus.NEEDS_CONFIRMATION.isUrgent())
        assertTrue(PosPendingItemStatus.UNCERTAIN.isUrgent())
        assertTrue(PosPendingItemStatus.PHYSICAL_RECOVERY.isUrgent())

        for (status in PosPendingItemStatus.entries) {
            assertTrue(status.defaultLabel(AppLanguage.ENGLISH).isNotBlank())
            assertTrue(status.defaultLabel(AppLanguage.ARABIC).isNotBlank())
            assertTrue(status.defaultPrimaryActionLabel(AppLanguage.ENGLISH).isNotBlank())
            assertTrue(status.defaultPrimaryActionLabel(AppLanguage.ARABIC).isNotBlank())
        }

        val requiredNewGlyphs = setOf(
            Glyph.CALENDAR,
            Glyph.CLOCK,
            Glyph.CLOSE,
            Glyph.FILTER,
            Glyph.TRASH,
            Glyph.EDIT,
            Glyph.PENDING,
            Glyph.EYE,
            Glyph.EYE_OFF,
            Glyph.ARROW_DROP_DOWN,
            Glyph.COPY,
            Glyph.UPLOAD,
            Glyph.DOWNLOAD,
            Glyph.CHECK_CIRCLE,
        )
        assertTrue(Glyph.entries.containsAll(requiredNewGlyphs))
        // All 25 original glyphs + 14 Wave 12 glyphs (plus later additions)
        assertTrue(Glyph.entries.size >= 39)
    }
}
