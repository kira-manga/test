package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.UtcInstant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

private val ENGLISH_MONTHS = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

private val ARABIC_MONTHS = arrayOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
)

/** Converts ASCII digits 0-9 to Arabic-Indic digits ٠-٩ for clean Arabic display. */
internal fun toArabicIndicDigits(value: String): String = buildString(value.length) {
    for (ch in value) {
        if (ch in '0'..'9') append(('٠'.code + (ch - '0')).toChar()) else append(ch)
    }
}

/**
 * Formats a [UtcInstant] into clean human-readable bilingual English and Arabic text
 * (e.g. EN `"15 Apr 2026, 2:30 PM"`, AR `"١٥ أبريل ٢٠٢٦، ٠٢:٣٠ م"`), without raw ISO
 * `T`/`Z` tokens or raw `"UTC"` suffixes.
 */
internal fun formatInstantText(instant: UtcInstant, timeZone: TimeZone = TimeZone.UTC): LocalText {
    val ldt = instant.value.toLocalDateTime(timeZone)
    val monthIdx = (ldt.month.number - 1).coerceIn(0, 11)
    val day = ldt.day
    val year = ldt.year
    val hour24 = ldt.hour
    val hour12 = when (val h = hour24 % 12) {
        0 -> 12
        else -> h
    }
    val minute = ldt.minute.toString().padStart(2, '0')
    val enPeriod = if (hour24 < 12) "AM" else "PM"
    val arPeriod = if (hour24 < 12) "ص" else "م"

    val english = "$day ${ENGLISH_MONTHS[monthIdx]} $year, $hour12:$minute $enPeriod"
    val arDay = toArabicIndicDigits(day.toString())
    val arYear = toArabicIndicDigits(year.toString())
    val arHour = toArabicIndicDigits(hour12.toString().padStart(2, '0'))
    val arMinute = toArabicIndicDigits(minute)
    val arabic = "$arDay ${ARABIC_MONTHS[monthIdx]} $arYear، $arHour:$arMinute $arPeriod"
    return LocalText(english, arabic)
}

/**
 * Formats a [LocalDate] into clean human-readable bilingual English and Arabic text
 * (e.g. EN `"15 Apr 2026"`, AR `"١٥ أبريل ٢٠٢٦"`).
 */
internal fun formatBusinessDateText(date: LocalDate): LocalText {
    val monthIdx = (date.month.number - 1).coerceIn(0, 11)
    val day = date.day
    val year = date.year
    val english = "$day ${ENGLISH_MONTHS[monthIdx]} $year"
    val arabic = "${toArabicIndicDigits(day.toString())} ${ARABIC_MONTHS[monthIdx]} ${toArabicIndicDigits(year.toString())}"
    return LocalText(english, arabic)
}

/**
 * Formats a [BusinessDate] into clean human-readable bilingual English and Arabic text
 * (e.g. EN `"15 Apr 2026"`, AR `"١٥ أبريل ٢٠٢٦"`).
 */
internal fun formatBusinessDateText(date: BusinessDate): LocalText = formatBusinessDateText(date.value)
