package com.ukkera.pos.app.ui

public enum class PosDateTimeStyle {
    COMPACT,
    FULL,
    DATE_ONLY,
    TIME_ONLY,
}

private const val DT_MILLIS_PER_SECOND: Long = 1_000L
private const val DT_MILLIS_PER_MINUTE: Long = 60_000L
private const val DT_MILLIS_PER_HOUR: Long = 3_600_000L
private const val DT_MILLIS_PER_DAY: Long = 86_400_000L

private val STRICT_ISO_DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

private val FLEXIBLE_ISO_INSTANT_REGEX = Regex(
    "^(\\d{4})-(\\d{2})-(\\d{2})[Tt ](\\d{2}):(\\d{2})(?::(\\d{2})(?:\\.(\\d{1,9}))?)?(?:([Zz])|([+-])(\\d{2})(?::?(\\d{2}))?)?$",
)

private val EN_MONTHS_SHORT = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

private val EN_MONTHS_FULL = arrayOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

private val AR_MONTHS_FULL = arrayOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
)

private fun dtFloorDiv(x: Long, y: Long): Long {
    var r = x / y
    if ((x xor y) < 0L && r * y != x) {
        r--
    }
    return r
}

private fun formatCivilDate(civil: PosCivilDate, language: AppLanguage, fullMonth: Boolean = false): String {
    val monthName = when (language) {
        AppLanguage.ARABIC -> AR_MONTHS_FULL[civil.month - 1]
        AppLanguage.ENGLISH -> if (fullMonth) EN_MONTHS_FULL[civil.month - 1] else EN_MONTHS_SHORT[civil.month - 1]
    }
    val dayStr = language.digits(civil.day.toString())
    val yearStr = language.digits(civil.year.toString())
    return "$dayStr $monthName $yearStr"
}

/**
 * Parses an ISO-8601 instant string into UTC epoch milliseconds.
 *
 * Supports:
 * - `Z` / `z` UTC designator
 * - Explicit `+HH:MM`, `-HH:MM`, `+HHMM`, `-HHMM`, `+HH`, `-HH` timezone offsets
 * - Optional fractional seconds (1–9 digits, truncated to milliseconds)
 * - `T`, `t`, or space separator between date and time
 * - Omitted seconds (`YYYY-MM-DDTHH:MMZ`) or omitted zone (interpreted as UTC)
 *
 * Rejects impossible calendar dates (e.g. non-leap Feb 29), invalid clock times, and invalid offsets.
 */
public fun parseIsoInstantMillis(raw: String): Long? {
    val trimmed = raw.trim()
    val match = FLEXIBLE_ISO_INSTANT_REGEX.matchEntire(trimmed) ?: return null
    val datePart = "${match.groupValues[1]}-${match.groupValues[2]}-${match.groupValues[3]}"
    val dateMillis = isoDateToEpochMillis(datePart) ?: return null
    val hour = match.groupValues[4].toIntOrNull() ?: return null
    val minute = match.groupValues[5].toIntOrNull() ?: return null
    val secondStr = match.groupValues[6]
    val second = if (secondStr.isEmpty()) 0 else (secondStr.toIntOrNull() ?: return null)
    if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null

    val fracStr = match.groupValues[7]
    val subMillis = if (fracStr.isEmpty()) {
        0L
    } else {
        fracStr.take(3).padEnd(3, '0').toLongOrNull() ?: return null
    }

    val offsetSignStr = match.groupValues[9]
    val offsetMillis = if (offsetSignStr.isEmpty()) {
        0L
    } else {
        val sign = if (offsetSignStr == "-") -1L else 1L
        val offHours = match.groupValues[10].toIntOrNull() ?: return null
        val offMinutesStr = match.groupValues[11]
        val offMinutes = if (offMinutesStr.isEmpty()) 0 else (offMinutesStr.toIntOrNull() ?: return null)
        if (offHours !in 0..18 || offMinutes !in 0..59 || (offHours == 18 && offMinutes > 0)) return null
        sign * (offHours * DT_MILLIS_PER_HOUR + offMinutes * DT_MILLIS_PER_MINUTE)
    }

    val localMillis = dateMillis +
        hour * DT_MILLIS_PER_HOUR +
        minute * DT_MILLIS_PER_MINUTE +
        second * DT_MILLIS_PER_SECOND +
        subMillis
    return localMillis - offsetMillis
}

/** Formats UTC [epochMillis] shifted by [utcOffsetMinutes] into a localized human date (e.g. `15 Apr 2026` / `١٥ أبريل ٢٠٢٦`). */
public fun formatPosDate(
    epochMillis: Long,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String {
    val shifted = epochMillis + utcOffsetMinutes.toLong() * DT_MILLIS_PER_MINUTE
    val days = dtFloorDiv(shifted, DT_MILLIS_PER_DAY)
    return formatCivilDate(civilFromDays(days), language, fullMonth = false)
}

/**
 * Formats a pure ISO date (`YYYY-MM-DD`) or ISO instant string into a localized human date.
 * Date-only inputs preserve their exact civil date; instant inputs are shifted by [utcOffsetMinutes].
 */
public fun formatPosDate(
    isoDateOrInstant: String,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String {
    val trimmed = isoDateOrInstant.trim()
    if (STRICT_ISO_DATE_REGEX.matches(trimmed)) {
        val millis = isoDateToEpochMillis(trimmed) ?: return isolateIdentifiersInRtl(isoDateOrInstant, language)
        val days = dtFloorDiv(millis, DT_MILLIS_PER_DAY)
        return formatCivilDate(civilFromDays(days), language, fullMonth = false)
    }
    val millis = parseIsoInstantMillis(trimmed) ?: return isolateIdentifiersInRtl(isoDateOrInstant, language)
    return formatPosDate(millis, language, utcOffsetMinutes)
}

/** Formats UTC [epochMillis] shifted by [utcOffsetMinutes] into a localized 12-hour or 24-hour time string. */
public fun formatPosTime(
    epochMillis: Long,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
): String {
    val shifted = epochMillis + utcOffsetMinutes.toLong() * DT_MILLIS_PER_MINUTE
    val days = dtFloorDiv(shifted, DT_MILLIS_PER_DAY)
    val remainderMillis = shifted - days * DT_MILLIS_PER_DAY
    val minutes = (remainderMillis / DT_MILLIS_PER_MINUTE).toInt()
    return formatMinutesSinceMidnight(minutes, language, use24Hour = use24Hour)
}

/** Formats an ISO-8601 instant string shifted by [utcOffsetMinutes] into a localized time string. */
public fun formatPosTime(
    isoDateTime: String,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
): String {
    val millis = parseIsoInstantMillis(isoDateTime) ?: return isolateIdentifiersInRtl(isoDateTime, language)
    return formatPosTime(millis, language, utcOffsetMinutes, use24Hour)
}

/** Formats UTC [epochMillis] shifted by [utcOffsetMinutes] into localized human date and/or time. */
public fun formatPosDateTime(
    epochMillis: Long,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
    style: PosDateTimeStyle = PosDateTimeStyle.COMPACT,
): String = when (style) {
    PosDateTimeStyle.DATE_ONLY -> formatPosDate(epochMillis, language, utcOffsetMinutes)
    PosDateTimeStyle.TIME_ONLY -> formatPosTime(epochMillis, language, utcOffsetMinutes, use24Hour)
    PosDateTimeStyle.COMPACT, PosDateTimeStyle.FULL -> {
        val shifted = epochMillis + utcOffsetMinutes.toLong() * DT_MILLIS_PER_MINUTE
        val days = dtFloorDiv(shifted, DT_MILLIS_PER_DAY)
        val remainderMillis = shifted - days * DT_MILLIS_PER_DAY
        val minutes = (remainderMillis / DT_MILLIS_PER_MINUTE).toInt()
        val dateLabel = formatCivilDate(
            civil = civilFromDays(days),
            language = language,
            fullMonth = style == PosDateTimeStyle.FULL,
        )
        val timeLabel = formatMinutesSinceMidnight(minutes, language, use24Hour = use24Hour)
        val separator = when (language) {
            AppLanguage.ARABIC -> "، "
            AppLanguage.ENGLISH -> ", "
        }
        "$dateLabel$separator$timeLabel"
    }
}

/** Formats an ISO date (`YYYY-MM-DD`) or offset-aware ISO-8601 instant string into localized date/time. */
public fun formatPosDateTime(
    isoOrDate: String,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
    style: PosDateTimeStyle = PosDateTimeStyle.COMPACT,
): String {
    val trimmed = isoOrDate.trim()
    if (STRICT_ISO_DATE_REGEX.matches(trimmed)) {
        val millis = isoDateToEpochMillis(trimmed) ?: return isolateIdentifiersInRtl(isoOrDate, language)
        val days = dtFloorDiv(millis, DT_MILLIS_PER_DAY)
        return formatCivilDate(civilFromDays(days), language, fullMonth = style == PosDateTimeStyle.FULL)
    }
    val millis = parseIsoInstantMillis(trimmed) ?: return isolateIdentifiersInRtl(isoOrDate, language)
    return formatPosDateTime(millis, language, utcOffsetMinutes, use24Hour, style)
}

/**
 * Formats a half-open report/filter period `[fromIso, throughExclusiveIso)` as a human-friendly
 * inclusive date or date range.
 *
 * Subtracts 1 millisecond (for instant bounds) or 1 day (for pure ISO date bounds) from the
 * exclusive upper bound so single-day periods such as Today (`2026-04-15T00:00:00Z` .. `2026-04-16T00:00:00Z`)
 * render cleanly as `"15 Apr 2026"` / `"١٥ أبريل ٢٠٢٦"`, never displaying tomorrow's date.
 */
public fun formatInclusiveDateRange(
    fromIso: String?,
    throughExclusiveIso: String?,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String {
    val offsetMillis = utcOffsetMinutes.toLong() * DT_MILLIS_PER_MINUTE
    val fromTrimmed = fromIso?.trim()?.takeIf { it.isNotEmpty() }
    val throughTrimmed = throughExclusiveIso?.trim()?.takeIf { it.isNotEmpty() }
    if (fromTrimmed == null && throughTrimmed == null) return ""

    val fromDay: Long? = fromTrimmed?.let { raw ->
        if (STRICT_ISO_DATE_REGEX.matches(raw)) {
            isoDateToEpochMillis(raw)?.let { dtFloorDiv(it, DT_MILLIS_PER_DAY) }
        } else {
            parseIsoInstantMillis(raw)?.let { dtFloorDiv(it + offsetMillis, DT_MILLIS_PER_DAY) }
        }
    }

    val throughInclusiveDay: Long? = throughTrimmed?.let { raw ->
        if (STRICT_ISO_DATE_REGEX.matches(raw)) {
            isoDateToEpochMillis(raw)?.let { dtFloorDiv(it, DT_MILLIS_PER_DAY) - 1L }
        } else {
            parseIsoInstantMillis(raw)?.let { dtFloorDiv(it + offsetMillis - 1L, DT_MILLIS_PER_DAY) }
        }
    }

    return when {
        fromDay != null && throughInclusiveDay != null -> {
            val clampedEnd = if (throughInclusiveDay < fromDay) fromDay else throughInclusiveDay
            val startLabel = formatCivilDate(civilFromDays(fromDay), language)
            if (clampedEnd == fromDay) {
                startLabel
            } else {
                val endLabel = formatCivilDate(civilFromDays(clampedEnd), language)
                "$startLabel – $endLabel"
            }
        }
        fromDay != null -> {
            val startLabel = formatCivilDate(civilFromDays(fromDay), language)
            val prefix = when (language) {
                AppLanguage.ARABIC -> "من"
                AppLanguage.ENGLISH -> "From"
            }
            "$prefix $startLabel"
        }
        throughInclusiveDay != null -> {
            val endLabel = formatCivilDate(civilFromDays(throughInclusiveDay), language)
            val prefix = when (language) {
                AppLanguage.ARABIC -> "حتى"
                AppLanguage.ENGLISH -> "Until"
            }
            "$prefix $endLabel"
        }
        else -> {
            val fallback = listOfNotNull(fromTrimmed, throughTrimmed).joinToString(" – ")
            isolateIdentifiersInRtl(fallback, language)
        }
    }
}
