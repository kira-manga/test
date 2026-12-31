package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

// ---------------------------------------------------------------------------
// Pure Gregorian Date / Time / Money / Percent / Duration Conversion Helpers
// ---------------------------------------------------------------------------

private const val MILLIS_PER_SECOND: Long = 1_000L
private const val MILLIS_PER_MINUTE: Long = 60_000L
private const val MILLIS_PER_HOUR: Long = 3_600_000L
private const val MILLIS_PER_DAY: Long = 86_400_000L

@Immutable
public data class PosCivilDate(
    val year: Int,
    val month: Int,
    val day: Int,
)

/** Returns current UTC epoch milliseconds using Kotlin stdlib [Clock.System]. */
@OptIn(ExperimentalTime::class)
public fun currentPosEpochMillis(): Long = Clock.System.now().toEpochMilliseconds()

/**
 * Exact proleptic Gregorian days-since-1970-01-01 (Howard Hinnant's civil algorithm).
 * Zero platform or external datetime dependencies; 100% deterministic in `commonMain`.
 */
public fun daysFromCivil(year: Int, month: Int, day: Int): Long {
    val y = year.toLong() - if (month <= 2) 1L else 0L
    val era = if (y >= 0L) y / 400L else (y - 399L) / 400L
    val yoe = y - era * 400L
    val m = month.toLong()
    val doy = (153L * (m + if (m > 2L) -3L else 9L) + 2L) / 5L + day.toLong() - 1L
    val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
    return era * 146_097L + doe - 719_468L
}

/** Exact inverse of [daysFromCivil]: converts days-since-1970-01-01 into [PosCivilDate]. */
public fun civilFromDays(daysSinceEpoch: Long): PosCivilDate {
    val z = daysSinceEpoch + 719_468L
    val era = if (z >= 0L) z / 146_097L else (z - 146_096L) / 146_097L
    val doe = z - era * 146_097L
    val yoe = (doe - doe / 1_460L + doe / 36_524L - doe / 146_096L) / 365L
    val y = yoe + era * 400L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = doy - (153L * mp + 2L) / 5L + 1L
    val m = mp + if (mp < 10L) 3L else -9L
    val finalYear = y + if (m <= 2L) 1L else 0L
    return PosCivilDate(finalYear.toInt(), m.toInt(), d.toInt())
}

private val ISO_DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")
private val ISO_DATETIME_REGEX = Regex(
    "^(\\d{4})-(\\d{2})-(\\d{2})[T ](\\d{2}):(\\d{2})(?::(\\d{2})(?:\\.\\d{1,9})?)?Z?$"
)

/** Parses strict ISO `YYYY-MM-DD` to UTC midnight epoch millis, or `null` if invalid (e.g. non-leap Feb 29). */
public fun isoDateToEpochMillis(isoDate: String): Long? {
    val match = ISO_DATE_REGEX.matchEntire(isoDate.trim()) ?: return null
    val year = match.groupValues[1].toIntOrNull() ?: return null
    val month = match.groupValues[2].toIntOrNull() ?: return null
    val day = match.groupValues[3].toIntOrNull() ?: return null
    if (month !in 1..12 || day !in 1..31) return null
    val days = daysFromCivil(year, month, day)
    val roundTrip = civilFromDays(days)
    if (roundTrip.year != year || roundTrip.month != month || roundTrip.day != day) return null
    return days * MILLIS_PER_DAY
}

/** Converts UTC epoch millis into ISO `YYYY-MM-DD` using floor division so pre-1970 dates stay exact. */
public fun epochMillisToIsoDate(epochMillis: Long): String {
    val days = Math.floorDivCompat(epochMillis, MILLIS_PER_DAY)
    val date = civilFromDays(days)
    return "${pad4(date.year)}-${pad2(date.month)}-${pad2(date.day)}"
}

/** Parses canonical UTC ISO-8601 `YYYY-MM-DDTHH:MM:SSZ` (or `YYYY-MM-DDTHH:MMZ`) to epoch millis. */
public fun isoDateTimeToEpochMillis(isoDateTime: String): Long? {
    val match = ISO_DATETIME_REGEX.matchEntire(isoDateTime.trim()) ?: return null
    val datePart = "${match.groupValues[1]}-${match.groupValues[2]}-${match.groupValues[3]}"
    val dateMillis = isoDateToEpochMillis(datePart) ?: return null
    val hour = match.groupValues[4].toIntOrNull() ?: return null
    val minute = match.groupValues[5].toIntOrNull() ?: return null
    val second = if (match.groupValues[6].isEmpty()) 0 else (match.groupValues[6].toIntOrNull() ?: return null)
    if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
    return dateMillis + hour * MILLIS_PER_HOUR + minute * MILLIS_PER_MINUTE + second * MILLIS_PER_SECOND
}

/** Converts UTC epoch millis to canonical ISO-8601 `YYYY-MM-DDTHH:MM:SSZ`. */
public fun epochMillisToIsoDateTime(epochMillis: Long): String {
    val days = Math.floorDivCompat(epochMillis, MILLIS_PER_DAY)
    val dayRemainder = epochMillis - days * MILLIS_PER_DAY
    val totalSeconds = dayRemainder / MILLIS_PER_SECOND
    val hour = (totalSeconds / 3600L).toInt()
    val minute = ((totalSeconds % 3600L) / 60L).toInt()
    val second = (totalSeconds % 60L).toInt()
    val date = civilFromDays(days)
    return "${pad4(date.year)}-${pad2(date.month)}-${pad2(date.day)}T${pad2(hour)}:${pad2(minute)}:${pad2(second)}Z"
}

private object Math {
    fun floorDivCompat(x: Long, y: Long): Long {
        var r = x / y
        if ((x xor y) < 0L && r * y != x) {
            r--
        }
        return r
    }
}

private fun pad2(v: Int): String = v.toString().padStart(2, '0')
private fun pad4(v: Int): String = if (v < 0) "-${(-v).toString().padStart(4, '0')}" else v.toString().padStart(4, '0')

private val EN_MONTHS = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

private val AR_MONTHS = arrayOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
)

/** Formats ISO `YYYY-MM-DD` for human display in EN or AR (e.g. `15 Apr 2026` / `١٥ أبريل ٢٠٢٦`). */
public fun formatDisplayDate(isoDate: String, language: AppLanguage): String {
    val millis = isoDateToEpochMillis(isoDate) ?: return isoDate
    val civil = civilFromDays(Math.floorDivCompat(millis, MILLIS_PER_DAY))
    val monthName = if (language == AppLanguage.ARABIC) AR_MONTHS[civil.month - 1] else EN_MONTHS[civil.month - 1]
    val dayStr = language.digits(civil.day.toString())
    val yearStr = language.digits(civil.year.toString())
    return "$dayStr $monthName $yearStr"
}

/**
 * Formats [minutesSinceMidnight] (`0..1439`) into localized 12-hour or 24-hour human time.
 * E.g. `240` -> `"04:00 AM"` (EN) or `"\u2066٠٤:٠٠\u2069 ص"` (AR).
 */
public fun formatMinutesSinceMidnight(
    minutesSinceMidnight: Int,
    language: AppLanguage,
    use24Hour: Boolean = false,
): String {
    val clamped = ((minutesSinceMidnight % 1440) + 1440) % 1440
    val hour24 = clamped / 60
    val minute = clamped % 60
    if (use24Hour) {
        val raw = "${pad2(hour24)}:${pad2(minute)}"
        return if (language == AppLanguage.ARABIC) "\u2066${language.digits(raw)}\u2069" else raw
    }
    val isPm = hour24 >= 12
    val hour12 = when (val h = hour24 % 12) {
        0 -> 12
        else -> h
    }
    val timeDigits = "${pad2(hour12)}:${pad2(minute)}"
    return if (language == AppLanguage.ARABIC) {
        val period = if (isPm) "م" else "ص"
        "\u2066${language.digits(timeDigits)}\u2069 $period"
    } else {
        val period = if (isPm) "PM" else "AM"
        "$timeDigits $period"
    }
}

/** Formats canonical ISO-8601 date-time string into localized human date + time. */
public fun formatDisplayDateTime(
    isoDateTime: String,
    language: AppLanguage,
    use24Hour: Boolean = false,
): String {
    val millis = isoDateTimeToEpochMillis(isoDateTime) ?: return isoDateTime
    return formatDisplayDateTime(millis, language, use24Hour)
}

/** Formats UTC epoch millis into localized human date + time. */
public fun formatDisplayDateTime(
    epochMillis: Long,
    language: AppLanguage,
    use24Hour: Boolean = false,
): String {
    val isoDate = epochMillisToIsoDate(epochMillis)
    val days = Math.floorDivCompat(epochMillis, MILLIS_PER_DAY)
    val remainderMillis = epochMillis - days * MILLIS_PER_DAY
    val minutes = (remainderMillis / MILLIS_PER_MINUTE).toInt()
    val dateLabel = formatDisplayDate(isoDate, language)
    val timeLabel = formatMinutesSinceMidnight(minutes, language, use24Hour)
    val separator = when (language) {
        AppLanguage.ARABIC -> "، "
        AppLanguage.ENGLISH -> ", "
    }
    return "$dateLabel$separator$timeLabel"
}

/** Normalizes Arabic-Indic (`٠-٩`), Eastern Arabic-Indic (`۰-۹`), and Arabic decimal (`٫`) into ASCII. */
public fun normalizeNumericInput(raw: String): String {
    val sb = StringBuilder(raw.length)
    for (ch in raw.trim()) {
        when (ch) {
            in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
            in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
            '٫' -> sb.append('.')
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

/**
 * Exact non-floating-point conversion from major currency string (e.g. `"12.50"`, `"١٢٫٥"`)
 * into minor units (e.g. `1250L` when [fractionDigits] == 2). Returns `null` on invalid or overflowing input.
 */
public fun majorToMinorUnits(input: String, fractionDigits: Int = 2): Long? {
    require(fractionDigits in 0..6) { "fractionDigits must be in 0..6" }
    val normalized = normalizeNumericInput(input)
    if (normalized.isEmpty()) return null
    val negative = normalized.startsWith("-")
    val unsigned = when {
        normalized.startsWith("-") || normalized.startsWith("+") -> normalized.substring(1)
        else -> normalized
    }
    if (unsigned.isEmpty() || unsigned == ".") return null
    val parts = unsigned.split('.')
    if (parts.size > 2) return null
    val wholePart = parts[0]
    val fracPart = if (parts.size == 2) parts[1] else ""
    if (wholePart.isEmpty() && fracPart.isEmpty()) return null
    if (wholePart.any { it !in '0'..'9' } || fracPart.any { it !in '0'..'9' }) return null
    if (fractionDigits == 0 && parts.size == 2) return null
    if (fracPart.length > fractionDigits) return null

    val whole = if (wholePart.isEmpty()) 0L else (wholePart.toLongOrNull() ?: return null)
    var scale = 1L
    repeat(fractionDigits) { scale *= 10L }
    if (whole > Long.MAX_VALUE / scale) return null
    val wholeScaled = whole * scale
    val frac = if (fractionDigits == 0) {
        0L
    } else {
        fracPart.padEnd(fractionDigits, '0').toLongOrNull() ?: return null
    }
    if (wholeScaled > Long.MAX_VALUE - frac) return null
    val magnitude = wholeScaled + frac
    return if (negative) -magnitude else magnitude
}

/** Exact non-floating-point conversion from minor currency units to canonical decimal string (e.g. `1250L -> "12.50"`). */
public fun minorUnitsToMajor(minorUnits: Long, fractionDigits: Int = 2): String {
    require(fractionDigits in 0..6) { "fractionDigits must be in 0..6" }
    val signed = minorUnits.toString()
    val negative = minorUnits < 0L
    val magnitude = signed.removePrefix("-")
    if (fractionDigits == 0) return signed
    val padded = magnitude.padStart(fractionDigits + 1, '0')
    val whole = padded.dropLast(fractionDigits)
    val frac = padded.takeLast(fractionDigits)
    return (if (negative) "-" else "") + "$whole.$frac"
}

/**
 * Converts a percentage string (e.g. `"14.5"`, `"14.25%"`, `"١٥"`) to integer basis points
 * (`1% == 100 bps`). Returns `null` for invalid inputs or more than 2 decimal places.
 */
public fun percentToBasisPoints(input: String): Int? {
    val cleaned = normalizeNumericInput(input)
        .removeSuffix("%")
        .removeSuffix("٪")
        .trim()
    val minor = majorToMinorUnits(cleaned, fractionDigits = 2) ?: return null
    if (minor < Int.MIN_VALUE.toLong() || minor > Int.MAX_VALUE.toLong()) return null
    return minor.toInt()
}

/** Formats basis points to a clean decimal percentage string without trailing `.00` (`1400 -> "14"`, `1450 -> "14.5"`, `1425 -> "14.25"`). */
public fun basisPointsToPercent(basisPoints: Int): String {
    val raw = minorUnitsToMajor(basisPoints.toLong(), fractionDigits = 2)
    return when {
        raw.endsWith(".00") -> raw.dropLast(3)
        raw.endsWith("0") -> raw.dropLast(1)
        else -> raw
    }
}

public enum class PosDurationUnit(public val millisPerUnit: Long) {
    SECONDS(MILLIS_PER_SECOND),
    MINUTES(MILLIS_PER_MINUTE),
    HOURS(MILLIS_PER_HOUR),
}

@Immutable
public data class PosDurationValue(
    val amount: Long,
    val unit: PosDurationUnit,
)

public val DEFAULT_DURATION_PRESETS_MILLIS: List<Long> = listOf(
    30_000L,      // 30s
    60_000L,      // 1m
    120_000L,     // 2m
    300_000L,     // 5m
    900_000L,     // 15m
    3_600_000L,   // 1h
    28_800_000L,  // 8h
    43_200_000L,  // 12h
)

/** Overflow-safe conversion of a non-negative duration amount + unit into milliseconds. */
public fun durationToMillis(amount: Long, unit: PosDurationUnit): Long? {
    if (amount < 0L) return null
    if (amount > Long.MAX_VALUE / unit.millisPerUnit) return null
    return amount * unit.millisPerUnit
}

/** Decomposes [millis] into the cleanest human [PosDurationValue] (hours -> minutes -> seconds). */
public fun millisToDurationValue(millis: Long): PosDurationValue {
    if (millis <= 0L) return PosDurationValue(0L, PosDurationUnit.SECONDS)
    return when {
        millis % MILLIS_PER_HOUR == 0L -> PosDurationValue(millis / MILLIS_PER_HOUR, PosDurationUnit.HOURS)
        millis % MILLIS_PER_MINUTE == 0L -> PosDurationValue(millis / MILLIS_PER_MINUTE, PosDurationUnit.MINUTES)
        else -> PosDurationValue(millis / MILLIS_PER_SECOND, PosDurationUnit.SECONDS)
    }
}

/** Human-friendly localized duration label (`30s`, `2m`, `1h`, `1m 30s` / `٣٠ ث`, `٢ د`, `١ س`). */
public fun formatDurationHuman(millis: Long, language: AppLanguage): String {
    val ar = language == AppLanguage.ARABIC
    val totalSeconds = (millis.coerceAtLeast(0L)) / MILLIS_PER_SECOND
    if (totalSeconds == 0L) {
        return if (ar) "${language.digits("0")} ث" else "0s"
    }
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val parts = buildList {
        if (hours > 0L) add(if (ar) "${language.digits(hours.toString())} س" else "${hours}h")
        if (minutes > 0L) add(if (ar) "${language.digits(minutes.toString())} د" else "${minutes}m")
        if (seconds > 0L) add(if (ar) "${language.digits(seconds.toString())} ث" else "${seconds}s")
    }
    return parts.joinToString(" ")
}

public enum class PosDateRangePreset {
    ALL_TIME,
    TODAY,
    LAST_7_DAYS,
    LAST_30_DAYS,
    CUSTOM,
}

@Immutable
public data class PosDateRange(
    val startDateIso: String? = null,
    val endDateIso: String? = null,
    val preset: PosDateRangePreset = PosDateRangePreset.ALL_TIME,
) {
    /** Converts ISO date boundaries into UTC instant boundaries (`T00:00:00Z` .. `T23:59:59Z`). */
    public fun toUtcInstantRange(): Pair<String?, String?> =
        startDateIso?.let { "${it}T00:00:00Z" } to endDateIso?.let { "${it}T23:59:59Z" }
}

/** Computes concrete ISO start/end dates for a [PosDateRangePreset] relative to [nowEpochMillis]. */
public fun resolveDateRangePreset(preset: PosDateRangePreset, nowEpochMillis: Long): PosDateRange {
    val todayDays = Math.floorDivCompat(nowEpochMillis, MILLIS_PER_DAY)
    val todayIso = epochMillisToIsoDate(todayDays * MILLIS_PER_DAY)
    return when (preset) {
        PosDateRangePreset.ALL_TIME -> PosDateRange(null, null, PosDateRangePreset.ALL_TIME)
        PosDateRangePreset.TODAY -> PosDateRange(todayIso, todayIso, PosDateRangePreset.TODAY)
        PosDateRangePreset.LAST_7_DAYS -> PosDateRange(
            startDateIso = epochMillisToIsoDate((todayDays - 6L) * MILLIS_PER_DAY),
            endDateIso = todayIso,
            preset = PosDateRangePreset.LAST_7_DAYS,
        )
        PosDateRangePreset.LAST_30_DAYS -> PosDateRange(
            startDateIso = epochMillisToIsoDate((todayDays - 29L) * MILLIS_PER_DAY),
            endDateIso = todayIso,
            preset = PosDateRangePreset.LAST_30_DAYS,
        )
        PosDateRangePreset.CUSTOM -> PosDateRange(todayIso, todayIso, PosDateRangePreset.CUSTOM)
    }
}

// ---------------------------------------------------------------------------
// Clickable Read-Only Field Helper
// ---------------------------------------------------------------------------

@Composable
private fun rememberFieldClickInteractionSource(
    enabled: Boolean,
    onClick: () -> Unit,
): MutableInteractionSource {
    val interactionSource = remember { MutableInteractionSource() }
    val currentOnClick by rememberUpdatedState(onClick)
    LaunchedEffect(interactionSource, enabled) {
        if (!enabled) return@LaunchedEffect
        interactionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) {
                currentOnClick()
            }
        }
    }
    return interactionSource
}

/** Shared currency dropdown options (`CODE — Localized Label`) for setup, roles, and financial forms. */
public fun currencyDropdownOptions(language: AppLanguage): List<PosDropdownOption<Currency>> =
    Currency.entries.map { cur ->
        val localized = language.currencyLabel(cur)
        val displayLabel = if (localized.equals(cur.name, ignoreCase = true)) cur.name else "${cur.name} — $localized"
        PosDropdownOption(value = cur, label = displayLabel)
    }

// ---------------------------------------------------------------------------
// 1. PosDatePickerField
// ---------------------------------------------------------------------------

/**
 * Read-only Material 3 date selector field accepting and emitting ISO `YYYY-MM-DD`.
 * Opens a Material 3 [DatePickerDialog] + [DatePicker].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun PosDatePickerField(
    valueIso: String?,
    onValueChange: (String?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    clearable: Boolean = false,
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    var showDialog by remember { mutableStateOf(false) }

    val displayValue = remember(valueIso, language) {
        valueIso?.takeIf { it.isNotBlank() }?.let { formatDisplayDate(it, language) }.orEmpty()
    }
    val interactionSource = rememberFieldClickInteractionSource(enabled) { showDialog = true }

    OutlinedTextField(
        value = displayValue,
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
        supportingText = when {
            !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
            !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
            else -> null
        },
        isError = !errorText.isNullOrBlank(),
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (clearable && !valueIso.isNullOrBlank() && enabled) {
                    IconButton(
                        onClick = { onValueChange(null) },
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(
                            glyph = Glyph.CLOSE,
                            description = if (ar) "مسح التاريخ" else "Clear date",
                            tint = tokens.text.secondary,
                            size = 18.dp,
                        )
                    }
                }
                IconButton(
                    onClick = { if (enabled) showDialog = true },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) {
                    PosIcon(
                        glyph = Glyph.CALENDAR,
                        description = if (ar) "اختيار التاريخ" else "Choose date",
                        tint = if (enabled) tokens.brand.action else tokens.text.disabled,
                        size = 20.dp,
                    )
                }
            }
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(tokens.radius.xl),
        modifier = modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
    )

    if (showDialog) {
        val initialMillis = remember(valueIso) {
            valueIso?.let(::isoDateToEpochMillis)
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = state.selectedDateMillis
                        if (selected != null) {
                            onValueChange(epochMillisToIsoDate(selected))
                        }
                        showDialog = false
                    },
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(if (ar) "تأكيد" else "Confirm")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDialog = false },
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(if (ar) "إلغاء" else "Cancel")
                }
            },
        ) {
            DatePicker(state = state)
        }
    }
}

// ---------------------------------------------------------------------------
// 2. PosTimePickerField
// ---------------------------------------------------------------------------

/**
 * Read-only Material 3 time selector field accepting and emitting `minutesSinceMidnight` (`0..1439`).
 * Opens a Material 3 [TimePickerDialog] with dial [TimePicker] and keyboard [TimeInput] toggle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun PosTimePickerField(
    minutesSinceMidnight: Int?,
    onValueChange: (Int?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    clearable: Boolean = false,
    is24Hour: Boolean = false,
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    var showDialog by remember { mutableStateOf(false) }

    val displayValue = remember(minutesSinceMidnight, language, is24Hour) {
        minutesSinceMidnight?.let { formatMinutesSinceMidnight(it, language, use24Hour = is24Hour) }.orEmpty()
    }
    val interactionSource = rememberFieldClickInteractionSource(enabled) { showDialog = true }

    OutlinedTextField(
        value = displayValue,
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
        supportingText = when {
            !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
            !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
            else -> null
        },
        isError = !errorText.isNullOrBlank(),
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (clearable && minutesSinceMidnight != null && enabled) {
                    IconButton(
                        onClick = { onValueChange(null) },
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(
                            glyph = Glyph.CLOSE,
                            description = if (ar) "مسح الوقت" else "Clear time",
                            tint = tokens.text.secondary,
                            size = 18.dp,
                        )
                    }
                }
                IconButton(
                    onClick = { if (enabled) showDialog = true },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) {
                    PosIcon(
                        glyph = Glyph.CLOCK,
                        description = if (ar) "اختيار الوقت" else "Choose time",
                        tint = if (enabled) tokens.brand.action else tokens.text.disabled,
                        size = 20.dp,
                    )
                }
            }
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(tokens.radius.xl),
        modifier = modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
    )

    if (showDialog) {
        PosTimePickerModal(
            initialMinutes = minutesSinceMidnight ?: (9 * 60),
            is24Hour = is24Hour,
            title = label,
            onDismiss = { showDialog = false },
            onConfirm = { pickedMinutes ->
                onValueChange(pickedMinutes)
                showDialog = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PosTimePickerModal(
    initialMinutes: Int,
    is24Hour: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    val clamped = ((initialMinutes % 1440) + 1440) % 1440
    val timeState = rememberTimePickerState(
        initialHour = clamped / 60,
        initialMinute = clamped % 60,
        is24Hour = is24Hour,
    )
    var keyboardMode by remember { mutableStateOf(false) }

    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text.primary,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        },
        modeToggleButton = {
            TextButton(
                onClick = { keyboardMode = !keyboardMode },
                modifier = Modifier.touchTarget(),
            ) {
                Text(
                    text = if (keyboardMode) {
                        if (ar) "عرض الساعة" else "Dial"
                    } else {
                        if (ar) "إدخال رقمي" else "Keyboard"
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(timeState.hour * 60 + timeState.minute) },
                modifier = Modifier.touchTarget(),
            ) {
                Text(if (ar) "تأكيد" else "Confirm")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.touchTarget(),
            ) {
                Text(if (ar) "إلغاء" else "Cancel")
            }
        },
    ) {
        if (keyboardMode) {
            TimeInput(state = timeState)
        } else {
            TimePicker(state = timeState)
        }
    }
}

// ---------------------------------------------------------------------------
// 3. PosDateTimePickerField & PosEpochMillisDateTimePickerField
// ---------------------------------------------------------------------------

/**
 * Combined Date + Time picker field accepting and emitting canonical UTC ISO-8601 `YYYY-MM-DDTHH:MM:SSZ`.
 * Includes optional `Now` and `No expiry` quick preset chips and never requires raw ISO entry.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
public fun PosDateTimePickerField(
    valueIso: String?,
    onValueChange: (String?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    allowNoExpiry: Boolean = false,
    showNowChip: Boolean = true,
    is24Hour: Boolean = false,
    nowEpochMillis: () -> Long = { currentPosEpochMillis() },
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC

    var showDateStep by remember { mutableStateOf(false) }
    var showTimeStep by remember { mutableStateOf(false) }
    var pendingDateMillis by remember { mutableLongStateOf(0L) }

    val parsedMillis = remember(valueIso) { valueIso?.let(::isoDateTimeToEpochMillis) }
    val displayValue = remember(valueIso, parsedMillis, allowNoExpiry, language, is24Hour) {
        when {
            parsedMillis != null -> formatDisplayDateTime(parsedMillis, language, use24Hour = is24Hour)
            valueIso.isNullOrBlank() && allowNoExpiry -> if (ar) "بدون انتهاء" else "No expiry"
            else -> valueIso.orEmpty()
        }
    }
    val interactionSource = rememberFieldClickInteractionSource(enabled) { showDateStep = true }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        OutlinedTextField(
            value = displayValue,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
            supportingText = when {
                !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
                !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
                else -> null
            },
            isError = !errorText.isNullOrBlank(),
            trailingIcon = {
                IconButton(
                    onClick = { if (enabled) showDateStep = true },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) {
                    PosIcon(
                        glyph = Glyph.CALENDAR,
                        description = if (ar) "اختيار التاريخ والوقت" else "Choose date and time",
                        tint = if (enabled) tokens.brand.action else tokens.text.disabled,
                        size = 20.dp,
                    )
                }
            },
            interactionSource = interactionSource,
            shape = RoundedCornerShape(tokens.radius.xl),
            modifier = Modifier
                .fillMaxWidth()
                .let { if (testTag != null) it.testTag(testTag) else it },
        )

        if (enabled && (showNowChip || allowNoExpiry)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.space1),
            ) {
                if (showNowChip) {
                    PosChip(
                        selected = false,
                        onClick = {
                            val now = nowEpochMillis()
                            // Align seconds cleanly to 00
                            val aligned = now - (now % MILLIS_PER_MINUTE)
                            onValueChange(epochMillisToIsoDateTime(aligned))
                        },
                        label = if (ar) "الآن" else "Now",
                        leadingGlyph = Glyph.CLOCK,
                    )
                }
                if (allowNoExpiry) {
                    PosChip(
                        selected = valueIso.isNullOrBlank(),
                        onClick = { onValueChange(null) },
                        label = if (ar) "بدون انتهاء" else "No expiry",
                    )
                }
            }
        }
    }

    if (showDateStep) {
        val initialDateMillis = remember(parsedMillis) {
            val base = parsedMillis ?: nowEpochMillis()
            Math.floorDivCompat(base, MILLIS_PER_DAY) * MILLIS_PER_DAY
        }
        val dateState = rememberDatePickerState(initialSelectedDateMillis = initialDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDateStep = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pickedDate = dateState.selectedDateMillis ?: initialDateMillis
                        pendingDateMillis = Math.floorDivCompat(pickedDate, MILLIS_PER_DAY) * MILLIS_PER_DAY
                        showDateStep = false
                        showTimeStep = true
                    },
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(if (ar) "التالي: الوقت" else "Next: Time")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDateStep = false },
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(if (ar) "إلغاء" else "Cancel")
                }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimeStep) {
        val existingMinutes = remember(parsedMillis) {
            val base = parsedMillis ?: nowEpochMillis()
            val dayStart = Math.floorDivCompat(base, MILLIS_PER_DAY) * MILLIS_PER_DAY
            ((base - dayStart) / MILLIS_PER_MINUTE).toInt()
        }
        PosTimePickerModal(
            initialMinutes = existingMinutes,
            is24Hour = is24Hour,
            title = if (ar) "اختر الوقت" else "Select time",
            onDismiss = { showTimeStep = false },
            onConfirm = { pickedMinutes ->
                val combinedMillis = pendingDateMillis + pickedMinutes * MILLIS_PER_MINUTE
                onValueChange(epochMillisToIsoDateTime(combinedMillis))
                showTimeStep = false
            },
        )
    }
}

/** Epoch-millisecond overload of [PosDateTimePickerField] so callers never ask users to enter 13-digit timestamps. */
@Composable
public fun PosEpochMillisDateTimePickerField(
    valueEpochMillis: Long?,
    onValueChange: (Long?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    allowNoExpiry: Boolean = false,
    showNowChip: Boolean = true,
    is24Hour: Boolean = false,
    nowEpochMillis: () -> Long = { currentPosEpochMillis() },
    testTag: String? = null,
) {
    val isoValue = remember(valueEpochMillis) {
        valueEpochMillis?.let(::epochMillisToIsoDateTime)
    }
    PosDateTimePickerField(
        valueIso = isoValue,
        onValueChange = { nextIso ->
            onValueChange(nextIso?.let(::isoDateTimeToEpochMillis))
        },
        label = label,
        modifier = modifier,
        placeholder = placeholder,
        supportingText = supportingText,
        errorText = errorText,
        enabled = enabled,
        allowNoExpiry = allowNoExpiry,
        showNowChip = showNowChip,
        is24Hour = is24Hour,
        nowEpochMillis = nowEpochMillis,
        testTag = testTag,
    )
}

// ---------------------------------------------------------------------------
// 4. PosDateRangePickerField
// ---------------------------------------------------------------------------

/**
 * Top-bar-ready date range selector combining quick preset chips (`All time`, `Today`, `Last 7 days`,
 * `Last 30 days`, `Custom range`) with Material 3 [DatePickerDialog] + [DateRangePicker].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
public fun PosDateRangePickerField(
    value: PosDateRange,
    onValueChange: (PosDateRange) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    enabled: Boolean = true,
    nowEpochMillis: () -> Long = { currentPosEpochMillis() },
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    var showCustomDialog by remember { mutableStateOf(false) }

    val customLabel = remember(value, language) {
        if (value.preset == PosDateRangePreset.CUSTOM && !value.startDateIso.isNullOrBlank()) {
            val start = formatDisplayDate(value.startDateIso, language)
            val end = value.endDateIso?.takeIf { it.isNotBlank() }?.let { formatDisplayDate(it, language) }
            if (end != null && end != start) "$start – $end" else start
        } else {
            if (ar) "نطاق مخصص" else "Custom range"
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tokens.text.secondary,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.space1),
        ) {
            PosChip(
                selected = value.preset == PosDateRangePreset.ALL_TIME,
                onClick = { onValueChange(resolveDateRangePreset(PosDateRangePreset.ALL_TIME, nowEpochMillis())) },
                label = if (ar) "كل الأوقات" else "All time",
                enabled = enabled,
            )
            PosChip(
                selected = value.preset == PosDateRangePreset.TODAY,
                onClick = { onValueChange(resolveDateRangePreset(PosDateRangePreset.TODAY, nowEpochMillis())) },
                label = if (ar) "اليوم" else "Today",
                enabled = enabled,
            )
            PosChip(
                selected = value.preset == PosDateRangePreset.LAST_7_DAYS,
                onClick = { onValueChange(resolveDateRangePreset(PosDateRangePreset.LAST_7_DAYS, nowEpochMillis())) },
                label = if (ar) "آخر ${language.digits("7")} أيام" else "Last 7 days",
                enabled = enabled,
            )
            PosChip(
                selected = value.preset == PosDateRangePreset.LAST_30_DAYS,
                onClick = { onValueChange(resolveDateRangePreset(PosDateRangePreset.LAST_30_DAYS, nowEpochMillis())) },
                label = if (ar) "آخر ${language.digits("30")} يوماً" else "Last 30 days",
                enabled = enabled,
            )
            PosChip(
                selected = value.preset == PosDateRangePreset.CUSTOM,
                onClick = { showCustomDialog = true },
                label = customLabel,
                leadingGlyph = Glyph.CALENDAR,
                enabled = enabled,
            )
        }
    }

    if (showCustomDialog) {
        val rangeState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = value.startDateIso?.let(::isoDateToEpochMillis),
            initialSelectedEndDateMillis = value.endDateIso?.let(::isoDateToEpochMillis),
        )
        DatePickerDialog(
            onDismissRequest = { showCustomDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val startMillis = rangeState.selectedStartDateMillis
                        val endMillis = rangeState.selectedEndDateMillis ?: startMillis
                        if (startMillis != null && endMillis != null) {
                            onValueChange(
                                PosDateRange(
                                    startDateIso = epochMillisToIsoDate(startMillis),
                                    endDateIso = epochMillisToIsoDate(endMillis),
                                    preset = PosDateRangePreset.CUSTOM,
                                ),
                            )
                        }
                        showCustomDialog = false
                    },
                    enabled = rangeState.selectedStartDateMillis != null,
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(if (ar) "تطبيق" else "Apply")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCustomDialog = false },
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(if (ar) "إلغاء" else "Cancel")
                }
            },
        ) {
            DateRangePicker(
                state = rangeState,
                modifier = Modifier.heightIn(max = 500.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 5. PosDropdownField<T>
// ---------------------------------------------------------------------------

@Immutable
public data class PosDropdownOption<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null,
    val badge: String? = null,
    val enabled: Boolean = true,
)

/**
 * Material 3 [ExposedDropdownMenuBox] selector with automatic inline search filter
 * when `options.size > [searchableThreshold]` (default 8).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun <T> PosDropdownField(
    selected: T?,
    options: List<PosDropdownOption<T>>,
    onSelect: (T) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    searchableThreshold: Int = 8,
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC

    var expanded by remember { mutableStateOf(false) }
    var filterQuery by remember(expanded) { mutableStateOf("") }

    val selectedOption = remember(selected, options) { options.firstOrNull { it.value == selected } }
    val showSearch = options.size > searchableThreshold
    val filteredOptions = remember(options, filterQuery, showSearch) {
        if (!showSearch || filterQuery.isBlank()) {
            options
        } else {
            val q = filterQuery.trim()
            options.filter { opt ->
                opt.label.contains(q, ignoreCase = true) ||
                    (opt.subtitle?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { next -> if (enabled) expanded = next },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = selectedOption?.label.orEmpty(),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
            supportingText = when {
                !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
                !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
                else -> null
            },
            isError = !errorText.isNullOrBlank(),
            trailingIcon = {
                PosIcon(
                    glyph = Glyph.ARROW_DROP_DOWN,
                    tint = if (enabled) tokens.text.secondary else tokens.text.disabled,
                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                    size = 20.dp,
                )
            },
            shape = RoundedCornerShape(tokens.radius.xl),
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth()
                .let { if (testTag != null) it.testTag(testTag) else it },
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = tokens.surface.raised,
        ) {
            if (showSearch) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    singleLine = true,
                    placeholder = { Text(if (ar) "بحث..." else "Search...") },
                    leadingIcon = { PosIcon(Glyph.SEARCH, tint = tokens.text.secondary, size = 18.dp) },
                    shape = RoundedCornerShape(tokens.radius.lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                HorizontalDivider(color = tokens.border.subtle)
            }
            if (filteredOptions.isEmpty()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (ar) "لا توجد نتائج مطابقة" else "No matching options",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.text.secondary,
                        )
                    },
                    onClick = {},
                    enabled = false,
                )
            } else {
                filteredOptions.forEach { option ->
                    val isSelected = option.value == selected
                    DropdownMenuItem(
                        enabled = option.enabled,
                        onClick = {
                            onSelect(option.value)
                            expanded = false
                        },
                        text = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) tokens.brand.action else tokens.text.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!option.subtitle.isNullOrBlank()) {
                                        Text(
                                            text = option.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.text.secondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!option.badge.isNullOrBlank()) {
                                    StatusPill(text = option.badge, info = true)
                                }
                            }
                        },
                        trailingIcon = if (isSelected) {
                            { PosIcon(Glyph.CHECK, tint = tokens.brand.action, size = 18.dp) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 6. PosSearchablePickerSheet<T> & PosSearchablePickerField<T>
// ---------------------------------------------------------------------------

@Immutable
public data class PosPickerOption<T>(
    val id: String,
    val value: T,
    val title: String,
    val subtitle: String? = null,
    val badge: String? = null,
    val enabled: Boolean = true,
)

/**
 * Adaptive searchable picker sheet (`ModalBottomSheet` on compact `< 600.dp`, centered `Dialog` on wide `>= 600.dp`).
 * Supports single-select and multi-select, live local or remote search, loading state, empty state, and pagination.
 */
@Composable
public fun <T> PosSearchablePickerSheet(
    visible: Boolean,
    title: String,
    options: List<PosPickerOption<T>>,
    selectedIds: Set<String>,
    onOptionClick: (PosPickerOption<T>) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    multiSelect: Boolean = false,
    onConfirmMultiSelect: (() -> Unit)? = null,
    query: String? = null,
    onQueryChange: ((String) -> Unit)? = null,
    searchPlaceholder: String? = null,
    loading: Boolean = false,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    emptyTitle: String? = null,
    emptySubtitle: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    var localQuery by remember(visible) { mutableStateOf("") }
    val activeQuery = query ?: localQuery
    val handleQueryChange: (String) -> Unit = onQueryChange ?: { localQuery = it }

    val displayedOptions = remember(options, activeQuery, onQueryChange) {
        if (onQueryChange != null || activeQuery.isBlank()) {
            options
        } else {
            val q = activeQuery.trim()
            options.filter { opt ->
                opt.title.contains(q, ignoreCase = true) ||
                    (opt.subtitle?.contains(q, ignoreCase = true) == true) ||
                    (opt.badge?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    PosModalSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        footer = if (multiSelect) {
            {
                PosSecondaryButton(
                    text = if (ar) "إلغاء" else "Cancel",
                    onClick = onDismissRequest,
                )
                PosPrimaryButton(
                    text = if (ar) {
                        "تأكيد (${language.digits(selectedIds.size.toString())})"
                    } else {
                        "Done (${selectedIds.size})"
                    },
                    onClick = {
                        onConfirmMultiSelect?.invoke()
                        onDismissRequest()
                    },
                )
            }
        } else {
            null
        },
    ) {
        OutlinedTextField(
            value = activeQuery,
            onValueChange = handleQueryChange,
            singleLine = true,
            placeholder = {
                Text(
                    searchPlaceholder ?: if (ar) "ابحث..." else "Search...",
                    color = tokens.text.muted,
                )
            },
            leadingIcon = { PosIcon(Glyph.SEARCH, tint = tokens.text.secondary, size = 18.dp) },
            trailingIcon = if (activeQuery.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { handleQueryChange("") },
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(
                            glyph = Glyph.CLOSE,
                            description = if (ar) "مسح البحث" else "Clear search",
                            tint = tokens.text.secondary,
                            size = 18.dp,
                        )
                    }
                }
            } else {
                null
            },
            shape = RoundedCornerShape(tokens.radius.xl),
            modifier = Modifier.fillMaxWidth(),
        )

        if (loading && displayedOptions.isEmpty()) {
            PosSkeletonCardList(rows = 3)
        } else if (displayedOptions.isEmpty()) {
            PosEmptyState(
                glyph = Glyph.SEARCH,
                title = emptyTitle ?: if (ar) "لا توجد نتائج" else "No matching items",
                subtitle = emptySubtitle ?: if (ar) "جرّب كلمة بحث أخرى." else "Try a different search term.",
            )
        } else {
            PosFixedProgressSlot(visible = loading)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
            ) {
                items(
                    items = displayedOptions,
                    key = { it.id },
                    contentType = { "picker-option" },
                ) { option ->
                    val isSelected = option.id in selectedIds
                    Surface(
                        onClick = {
                            if (option.enabled) {
                                onOptionClick(option)
                                if (!multiSelect) onDismissRequest()
                            }
                        },
                        enabled = option.enabled,
                        shape = RoundedCornerShape(tokens.radius.xl),
                        color = if (isSelected) tokens.brand.container else tokens.surface.card,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) tokens.brand.action else tokens.border.default,
                        ),
                        modifier = Modifier.fillMaxWidth().touchTarget(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                        ) {
                            if (multiSelect) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = null,
                                    enabled = option.enabled,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) tokens.brand.onContainer else tokens.text.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!option.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = option.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.text.secondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (!option.badge.isNullOrBlank()) {
                                StatusPill(text = option.badge, info = true)
                            }
                            if (!multiSelect && isSelected) {
                                PosIcon(Glyph.CHECK, tint = tokens.brand.action, size = 18.dp)
                            }
                        }
                    }
                }

                if (hasMore && onLoadMore != null) {
                    item(key = "load-more", contentType = "load-more") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = tokens.spacing.space2),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (loadingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp,
                                    color = tokens.brand.action,
                                )
                            } else {
                                PosSecondaryButton(
                                    text = if (ar) "تحميل المزيد" else "Load more",
                                    onClick = onLoadMore,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clickable single-select field that opens [PosSearchablePickerSheet].
 */
@Composable
public fun <T> PosSearchablePickerField(
    selected: PosPickerOption<T>?,
    options: List<PosPickerOption<T>>,
    onSelect: (PosPickerOption<T>?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    sheetTitle: String = label,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    clearable: Boolean = false,
    query: String? = null,
    onQueryChange: ((String) -> Unit)? = null,
    loading: Boolean = false,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    var open by remember { mutableStateOf(false) }

    val interactionSource = rememberFieldClickInteractionSource(enabled) { open = true }

    OutlinedTextField(
        value = selected?.title.orEmpty(),
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
        supportingText = when {
            !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
            !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
            else -> null
        },
        isError = !errorText.isNullOrBlank(),
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (clearable && selected != null && enabled) {
                    IconButton(
                        onClick = { onSelect(null) },
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(
                            glyph = Glyph.CLOSE,
                            description = if (ar) "مسح الاختيار" else "Clear selection",
                            tint = tokens.text.secondary,
                            size = 18.dp,
                        )
                    }
                }
                IconButton(
                    onClick = { if (enabled) open = true },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) {
                    PosIcon(
                        glyph = Glyph.SEARCH,
                        description = if (ar) "بحث واختيار" else "Search and select",
                        tint = if (enabled) tokens.brand.action else tokens.text.disabled,
                        size = 19.dp,
                    )
                }
            }
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(tokens.radius.xl),
        modifier = modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
    )

    PosSearchablePickerSheet(
        visible = open,
        title = sheetTitle,
        options = options,
        selectedIds = selected?.let { setOf(it.id) } ?: emptySet(),
        onOptionClick = { onSelect(it) },
        onDismissRequest = { open = false },
        multiSelect = false,
        query = query,
        onQueryChange = onQueryChange,
        loading = loading,
        hasMore = hasMore,
        loadingMore = loadingMore,
        onLoadMore = onLoadMore,
    )
}

/**
 * Clickable multi-select field that opens [PosSearchablePickerSheet] in multi-select mode.
 */
@Composable
public fun <T> PosMultiSearchablePickerField(
    selectedIds: Set<String>,
    options: List<PosPickerOption<T>>,
    onSelectionChange: (Set<String>) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    sheetTitle: String = label,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    query: String? = null,
    onQueryChange: ((String) -> Unit)? = null,
    loading: Boolean = false,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    var open by remember { mutableStateOf(false) }
    var draftSelectedIds by remember(open, selectedIds) { mutableStateOf(selectedIds) }
    val knownLabels = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(options) {
        options.forEach { opt -> knownLabels[opt.id] = opt.title }
    }

    val summaryText = remember(selectedIds, options, knownLabels.size, language) {
        val labelById = buildMap {
            putAll(knownLabels)
            options.forEach { put(it.id, it.title) }
        }
        val chosenLabels = selectedIds.mapNotNull { labelById[it] }
        when {
            selectedIds.isEmpty() -> ""
            chosenLabels.isEmpty() -> if (ar) {
                "تم اختيار ${language.digits(selectedIds.size.toString())}"
            } else {
                "${selectedIds.size} selected"
            }
            selectedIds.size <= 2 && chosenLabels.size == selectedIds.size ->
                chosenLabels.joinToString(if (ar) "، " else ", ")
            else -> if (ar) {
                "${chosenLabels.first()} + ${language.digits((selectedIds.size - 1).toString())}"
            } else {
                "${chosenLabels.first()} +${selectedIds.size - 1}"
            }
        }
    }
    val interactionSource = rememberFieldClickInteractionSource(enabled) {
        draftSelectedIds = selectedIds
        open = true
    }

    OutlinedTextField(
        value = summaryText,
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
        supportingText = when {
            !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
            !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
            else -> null
        },
        isError = !errorText.isNullOrBlank(),
        trailingIcon = {
            IconButton(
                onClick = {
                    if (enabled) {
                        draftSelectedIds = selectedIds
                        open = true
                    }
                },
                enabled = enabled,
                modifier = Modifier.touchTarget(),
            ) {
                PosIcon(
                    glyph = Glyph.SEARCH,
                    description = if (ar) "اختيار عناصر" else "Select items",
                    tint = if (enabled) tokens.brand.action else tokens.text.disabled,
                    size = 19.dp,
                )
            }
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(tokens.radius.xl),
        modifier = modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
    )

    PosSearchablePickerSheet(
        visible = open,
        title = sheetTitle,
        options = options,
        selectedIds = draftSelectedIds,
        onOptionClick = { opt ->
            knownLabels[opt.id] = opt.title
            draftSelectedIds = if (opt.id in draftSelectedIds) draftSelectedIds - opt.id else draftSelectedIds + opt.id
        },
        onConfirmMultiSelect = {
            onSelectionChange(draftSelectedIds)
        },
        onDismissRequest = {
            draftSelectedIds = selectedIds
            open = false
        },
        multiSelect = true,
        query = query,
        onQueryChange = onQueryChange,
        loading = loading,
        hasMore = hasMore,
        loadingMore = loadingMore,
        onLoadMore = onLoadMore,
    )
}

// ---------------------------------------------------------------------------
// 7. PosMoneyField
// ---------------------------------------------------------------------------

/**
 * Clean decimal currency input with currency pill, Arabic-Indic digit support,
 * and optional quick-amount preset chips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun PosMoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    currency: Currency,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    quickAmountsMinor: List<Long> = emptyList(),
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val currencyLabel = language.currencyLabel(currency)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { raw ->
                val filtered = raw.filter { ch ->
                    ch in '0'..'9' || ch in '٠'..'٩' || ch in '۰'..'۹' ||
                        ch == '.' || ch == '٫' || ch == '-'
                }
                onValueChange(filtered)
            },
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
            supportingText = when {
                !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
                !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
                else -> null
            },
            isError = !errorText.isNullOrBlank(),
            trailingIcon = {
                Surface(
                    color = tokens.surface.sunken,
                    shape = RoundedCornerShape(tokens.radius.pill),
                    border = BorderStroke(1.dp, tokens.border.default),
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Text(
                        text = currencyLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.text.secondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(tokens.radius.xl),
            modifier = Modifier
                .fillMaxWidth()
                .let { if (testTag != null) it.testTag(testTag) else it },
        )

        if (quickAmountsMinor.isNotEmpty() && enabled) {
            val currentMinor = remember(value, currency) {
                majorToMinorUnits(value, currency.fractionDigits)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.space1),
            ) {
                quickAmountsMinor.forEach { presetMinor ->
                    PosChip(
                        selected = currentMinor == presetMinor,
                        onClick = { onValueChange(minorUnitsToMajor(presetMinor, currency.fractionDigits)) },
                        label = formatMoneyGrouped(Money(currency, presetMinor), language),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 8. PosPercentField
// ---------------------------------------------------------------------------

/**
 * Clean decimal percentage input with `%` pill suffix and optional quick preset chips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun PosPercentField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    presets: List<Int> = listOf(5, 10, 15, 20, 25),
    showPresets: Boolean = true,
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val percentSymbol = when (language) {
        AppLanguage.ARABIC -> "٪"
        AppLanguage.ENGLISH -> "%"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { raw ->
                val filtered = raw.filter { ch ->
                    ch in '0'..'9' || ch in '٠'..'٩' || ch in '۰'..'۹' ||
                        ch == '.' || ch == '٫'
                }
                onValueChange(filtered)
            },
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
            supportingText = when {
                !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
                !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
                else -> null
            },
            isError = !errorText.isNullOrBlank(),
            trailingIcon = {
                Surface(
                    color = tokens.surface.sunken,
                    shape = RoundedCornerShape(tokens.radius.pill),
                    border = BorderStroke(1.dp, tokens.border.default),
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Text(
                        text = percentSymbol,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.text.secondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(tokens.radius.xl),
            modifier = Modifier
                .fillMaxWidth()
                .let { if (testTag != null) it.testTag(testTag) else it },
        )

        if (showPresets && presets.isNotEmpty() && enabled) {
            val currentBps = remember(value) { percentToBasisPoints(value) }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.space1),
            ) {
                presets.forEach { presetPct ->
                    PosChip(
                        selected = currentBps == presetPct * 100,
                        onClick = { onValueChange(presetPct.toString()) },
                        label = "${language.digits(presetPct.toString())}$percentSymbol",
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 9. PosDurationPickerField
// ---------------------------------------------------------------------------

/**
 * Human-friendly duration selector converting `millis: Long?` to/from quick preset chips
 * (`30s`, `1m`, `2m`, `5m`, `15m`, `1h`, `8h`, `12h`) and custom amount + unit segmented selector.
 * Never exposes raw millisecond inputs to store users.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun PosDurationPickerField(
    millis: Long?,
    onValueChange: (Long?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    presetsMillis: List<Long> = DEFAULT_DURATION_PRESETS_MILLIS,
    allowClear: Boolean = false,
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC

    val initialDecomposed = remember { millis?.let(::millisToDurationValue) }
    var selectedUnit by remember {
        mutableStateOf(initialDecomposed?.unit ?: PosDurationUnit.MINUTES)
    }
    var amountText by remember {
        mutableStateOf(initialDecomposed?.amount?.toString().orEmpty())
    }
    LaunchedEffect(millis) {
        if (millis == null) {
            amountText = ""
        } else {
            val currentTypedMs = amountText.toLongOrNull()?.let { durationToMillis(it, selectedUnit) }
            if (currentTypedMs != millis) {
                val next = millisToDurationValue(millis)
                selectedUnit = next.unit
                amountText = next.amount.toString()
            }
        }
    }

    val unitOptions = remember(ar) {
        listOf(
            PosSegmentOption(PosDurationUnit.SECONDS, if (ar) "ث" else "Sec"),
            PosSegmentOption(PosDurationUnit.MINUTES, if (ar) "د" else "Min"),
            PosSegmentOption(PosDurationUnit.HOURS, if (ar) "س" else "Hr"),
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = tokens.text.primary,
            )
            if (millis != null) {
                StatusPill(text = formatDurationHuman(millis, language), info = true)
            }
        }

        if (presetsMillis.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.space1),
            ) {
                presetsMillis.forEach { presetMs ->
                    PosChip(
                        selected = millis == presetMs,
                        onClick = { onValueChange(presetMs) },
                        label = formatDurationHuman(presetMs, language),
                        enabled = enabled,
                    )
                }
                if (allowClear && millis != null) {
                    PosChip(
                        selected = false,
                        onClick = { onValueChange(null) },
                        label = if (ar) "مسح" else "Clear",
                        enabled = enabled,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
        ) {
            OutlinedTextField(
                value = amountText,
                onValueChange = { raw ->
                    val ascii = normalizeNumericInput(raw).filter { it in '0'..'9' }
                    amountText = ascii
                    val parsed = ascii.toLongOrNull()
                    if (parsed == null) {
                        if (allowClear) onValueChange(null)
                    } else {
                        durationToMillis(parsed, selectedUnit)?.let(onValueChange)
                    }
                },
                enabled = enabled,
                singleLine = true,
                label = { Text(if (ar) "القيمة" else "Value") },
                isError = !errorText.isNullOrBlank(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(tokens.radius.xl),
                modifier = Modifier.weight(0.38f),
            )
            val effectiveUnitOptions = remember(unitOptions, enabled) {
                unitOptions.map { it.copy(enabled = enabled) }
            }
            PosSegmentedControl(
                options = effectiveUnitOptions,
                selected = selectedUnit,
                onSelect = { nextUnit ->
                    selectedUnit = nextUnit
                    val parsed = amountText.toLongOrNull()
                    if (parsed != null) {
                        durationToMillis(parsed, nextUnit)?.let(onValueChange)
                    }
                },
                modifier = Modifier.weight(0.62f),
            )
        }

        if (!errorText.isNullOrBlank()) {
            Text(errorText, style = MaterialTheme.typography.bodySmall, color = tokens.status.danger.text)
        } else if (!supportingText.isNullOrBlank()) {
            Text(supportingText, style = MaterialTheme.typography.bodySmall, color = tokens.text.secondary)
        }
    }
}

// ---------------------------------------------------------------------------
// 10. PosQuantityStepper
// ---------------------------------------------------------------------------

/**
 * Clean `−` / numeric input / `+` stepper with min/max clamping and optional quick preset chips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun PosQuantityStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    min: Int = 0,
    max: Int = Int.MAX_VALUE,
    step: Int = 1,
    enabled: Boolean = true,
    quickPresets: List<Int> = emptyList(),
    testTag: String? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    val safeStep = step.coerceAtLeast(1)
    var localValue by remember(value) { mutableIntStateOf(value) }
    var textValue by remember(value) { mutableStateOf(value.toString()) }

    fun commit(next: Int) {
        val clamped = next.coerceIn(min, max)
        localValue = clamped
        textValue = clamped.toString()
        onValueChange(clamped)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tokens.text.secondary,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
        ) {
            PosTopBarIconButton(
                glyph = Glyph.MINUS,
                contentDescription = if (ar) "إنقاص الكمية" else "Decrease quantity",
                onClick = { commit(localValue - safeStep) },
                enabled = enabled && localValue > min,
            )
            OutlinedTextField(
                value = textValue,
                onValueChange = { raw ->
                    val normalized = normalizeNumericInput(raw)
                    val filtered = if (min < 0) {
                        normalized.filterIndexed { idx, ch -> ch in '0'..'9' || (idx == 0 && ch == '-') }
                    } else {
                        normalized.filter { it in '0'..'9' }
                    }
                    textValue = filtered
                    val parsed = filtered.toIntOrNull()
                    if (parsed != null) {
                        val clamped = parsed.coerceIn(min, max)
                        localValue = clamped
                        if (parsed > max) {
                            textValue = clamped.toString()
                        }
                        onValueChange(clamped)
                    } else if (filtered.isEmpty()) {
                        textValue = ""
                    } else if (min >= 0) {
                        // Overflow beyond Int.MAX_VALUE clamps immediately to max.
                        localValue = max
                        textValue = max.toString()
                        onValueChange(max)
                    }
                },
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    textAlign = TextAlign.Center,
                    fontFeatureSettings = "tnum",
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(tokens.radius.xl),
                modifier = Modifier.weight(1f),
            )
            PosTopBarIconButton(
                glyph = Glyph.PLUS,
                contentDescription = if (ar) "زيادة الكمية" else "Increase quantity",
                onClick = { commit(localValue + safeStep) },
                enabled = enabled && localValue < max,
                emphasized = enabled && localValue < max,
            )
        }

        if (quickPresets.isNotEmpty() && enabled) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.space1),
            ) {
                quickPresets.forEach { preset ->
                    val clampedPreset = preset.coerceIn(min, max)
                    PosChip(
                        selected = localValue == clampedPreset,
                        onClick = { commit(clampedPreset) },
                        label = language.digits(clampedPreset.toString()),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 11. PosPasswordField
// ---------------------------------------------------------------------------

/**
 * Clean password [OutlinedTextField] with working [Glyph.EYE] / [Glyph.EYE_OFF] visibility toggle.
 */
@Composable
public fun PosPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    testTag: String? = null,
    isError: Boolean = !errorText.isNullOrBlank(),
    maxLength: Int? = null,
    imeAction: ImeAction = ImeAction.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    toggleTestTag: String? = null,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
    externalLabel: Boolean = false,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val ar = language == AppLanguage.ARABIC
    var passwordVisible by remember { mutableStateOf(false) }

    val field: @Composable () -> Unit = {
        OutlinedTextField(
            value = value,
            onValueChange = { next ->
                if (maxLength == null || next.length <= maxLength) onValueChange(next)
            },
            enabled = enabled,
            singleLine = true,
            label = if (externalLabel) null else ({ Text(label) }),
            placeholder = if (externalLabel) {
                { Text(placeholder ?: label, color = tokens.text.muted) }
            } else {
                placeholder?.let { { Text(it, color = tokens.text.muted) } }
            },
            supportingText = when {
                !errorText.isNullOrBlank() -> { { Text(errorText, color = tokens.status.danger.text) } }
                !supportingText.isNullOrBlank() -> { { Text(supportingText, color = tokens.text.secondary) } }
                else -> null
            },
            isError = isError,
            colors = colors,
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = imeAction,
            ),
            keyboardActions = keyboardActions,
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    enabled = enabled,
                    modifier = Modifier
                        .touchTarget()
                        .let { if (toggleTestTag != null) it.testTag(toggleTestTag) else it },
                ) {
                    PosIcon(
                        glyph = if (passwordVisible) Glyph.EYE_OFF else Glyph.EYE,
                        description = if (passwordVisible) {
                            if (ar) "إخفاء كلمة المرور" else "Hide password"
                        } else {
                            if (ar) "إظهار كلمة المرور" else "Show password"
                        },
                        tint = if (enabled) tokens.text.secondary else tokens.text.disabled,
                        size = 20.dp,
                    )
                }
            },
            shape = RoundedCornerShape(tokens.radius.xl),
            modifier = modifier
                .fillMaxWidth()
                .let { if (testTag != null) it.testTag(testTag) else it },
        )
    }
    if (externalLabel) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = tokens.text.secondary)
            field()
        }
    } else {
        field()
    }
}
