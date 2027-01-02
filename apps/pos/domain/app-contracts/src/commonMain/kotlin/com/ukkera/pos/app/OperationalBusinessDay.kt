package com.ukkera.pos.app

import com.ukkera.pos.types.UtcInstant
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * Pure multiplatform operational business-day resolution for fixed UTC offsets and overnight
 * shift cutoffs (e.g., `cutoffMinute = 240` for a 04:00 AM daily business-day rollover).
 *
 * Pure deterministic calculation only: never reads wall clocks or grants fiscal authority.
 */
object OperationalBusinessDay {
    const val MIN_UTC_OFFSET_MINUTES: Int = -18 * 60
    const val MAX_UTC_OFFSET_MINUTES: Int = 18 * 60
    const val MINUTES_PER_DAY: Int = 24 * 60

    /**
     * Resolves the operational [LocalDate] for [instant] under the branch's [utcOffsetMinutes]
     * and daily rollover [cutoffMinute] (minutes since local midnight, in `0 until 1440`).
     *
     * Example: with `utcOffsetMinutes = 120` (UTC+2) and `cutoffMinute = 240` (04:00 AM local),
     * `2026-06-15 03:59:59+02:00` (`2026-06-15T01:59:59Z`) resolves to `2026-06-14`, while
     * `2026-06-15 04:00:00+02:00` (`2026-06-15T02:00:00Z`) resolves to `2026-06-15`.
     */
    fun resolveBusinessDate(
        instant: UtcInstant,
        utcOffsetMinutes: Int,
        cutoffMinute: Int = 0,
    ): LocalDate {
        requireBounds(utcOffsetMinutes, cutoffMinute)
        val shifted = instant.value + (utcOffsetMinutes - cutoffMinute).minutes
        return shifted.toLocalDateTime(TimeZone.UTC).date
    }

    /**
     * Returns the half-open UTC interval `[startInclusive, endExclusive)` covering the entire
     * operational business day [date] for the given [utcOffsetMinutes] and [cutoffMinute].
     */
    fun businessDayUtcWindow(
        date: LocalDate,
        utcOffsetMinutes: Int,
        cutoffMinute: Int = 0,
    ): Pair<UtcInstant, UtcInstant> {
        requireBounds(utcOffsetMinutes, cutoffMinute)
        val utcMidnight = LocalDateTime(date, LocalTime(0, 0)).toInstant(TimeZone.UTC)
        val start = utcMidnight + (cutoffMinute - utcOffsetMinutes).minutes
        val end = start + 24.hours
        return UtcInstant(start) to UtcInstant(end)
    }

    private fun requireBounds(utcOffsetMinutes: Int, cutoffMinute: Int) {
        require(utcOffsetMinutes in MIN_UTC_OFFSET_MINUTES..MAX_UTC_OFFSET_MINUTES) {
            "utcOffsetMinutes must be in $MIN_UTC_OFFSET_MINUTES..$MAX_UTC_OFFSET_MINUTES"
        }
        require(cutoffMinute in 0 until MINUTES_PER_DAY) {
            "cutoffMinute must be in 0 until $MINUTES_PER_DAY"
        }
    }
}
