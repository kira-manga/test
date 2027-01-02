package com.ukkera.pos.app.ui

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money


public data class HumanizedStatus(
    val label: String,
    val caution: Boolean = false,
    val error: Boolean = false,
    val info: Boolean = false,
)

/**
 * Translates raw machine/audit status codes (e.g., OUTCOME_UNKNOWN, SUBMITTED_VARIANCE, LOW_STOCK,
 * AWAITING_INSPECTION) into clear, commercial EN/AR labels with accurate semantic severity so
 * unresolved payments and stock alerts never masquerade as green success badges.
 */
public fun humanizeRecordStatus(raw: String, language: AppLanguage): HumanizedStatus {
    val trimmed = raw.trim()
    val norm = trimmed.uppercase()
    val arabic = language == AppLanguage.ARABIC
    return when {
        norm == "OUTCOME_UNKNOWN" || norm == "PAYMENT_OUTCOME_UNKNOWN" || norm == "UNKNOWN" -> HumanizedStatus(
            label = if (arabic) "نتيجة الدفع غير معروفة" else "Payment outcome unknown",
            error = true,
        )
        norm == "SUBMITTED_VARIANCE" || norm == "OPEN_VARIANCE" || norm == "VARIANCE_AWAITING_REVIEW" -> HumanizedStatus(
            label = if (arabic) "فرق بانتظار المراجعة" else "Variance awaiting review",
            caution = true,
        )
        norm == "AWAITING_INSPECTION" || norm == "PENDING_INSPECTION" -> HumanizedStatus(
            label = if (arabic) "بانتظار الفحص" else "Awaiting inspection",
            caution = true,
        )
        norm == "LOW_STOCK" || norm == "REORDER_NEEDED" -> HumanizedStatus(
            label = if (arabic) "مخزون منخفض" else "Low stock",
            caution = true,
        )
        norm == "OUT_OF_STOCK" || norm == "DEPLETED" -> HumanizedStatus(
            label = if (arabic) "نفد المخزون" else "Out of stock",
            error = true,
        )
        norm == "IN_STOCK" || norm == "AVAILABLE" -> HumanizedStatus(
            label = if (arabic) "متوفر" else "In stock",
        )
        norm == "QUALIFIED" || norm == "ELIGIBLE" -> HumanizedStatus(
            label = if (arabic) "مؤهل للاسترداد" else "Eligible for return",
        )
        norm == "PARTIALLY_RECEIVED" || norm == "PARTIAL" -> HumanizedStatus(
            label = if (arabic) "استلام جزئي" else "Partially received",
            caution = true,
        )
        norm == "STAGED" -> HumanizedStatus(
            label = if (arabic) "محفوظ للإرسال" else "Staged",
            caution = true,
        )
        norm == "DISPATCHED" -> HumanizedStatus(
            label = if (arabic) "تم الإرسال" else "Dispatched",
            info = true,
        )
        norm == "AWAITING_RECEIPT" -> HumanizedStatus(
            label = if (arabic) "بانتظار الاستلام" else "Awaiting receipt",
            caution = true,
        )
        norm == "COUNTING" -> HumanizedStatus(
            label = if (arabic) "قيد الجرد" else "Counting",
            info = true,
        )
        norm == "SUBMITTED_CLOSED" -> HumanizedStatus(
            label = if (arabic) "مُغلق ومُعتمد" else "Submitted & closed",
            info = true,
        )
        norm == "PENDING" || norm == "PENDING_APPROVAL" || norm == "AWAITING_REVIEW" || norm == "QUEUED" -> HumanizedStatus(
            label = if (arabic) "قيد الانتظار" else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            caution = true,
        )
        norm == "PREPARING" || norm == "IN_PROGRESS" -> HumanizedStatus(
            label = if (arabic) "قيد التحضير" else "Preparing",
            info = true,
        )
        norm == "READY" || norm == "READY_FOR_PICKUP" -> HumanizedStatus(
            label = if (arabic) "جاهز" else "Ready",
        )
        norm == "APPLIED" -> HumanizedStatus(
            label = if (arabic) "مُطبّق" else "Applied",
        )
        norm == "RECORDED" -> HumanizedStatus(
            label = if (arabic) "مسجّل" else "Recorded",
        )
        norm == "SERVED" -> HumanizedStatus(
            label = if (arabic) "تم التقديم" else "Served",
        )
        norm == "DRAFT" -> HumanizedStatus(
            label = if (arabic) "مسودة" else "Draft",
            info = true,
        )
        norm == "ARCHIVED" -> HumanizedStatus(
            label = if (arabic) "مؤرشف" else "Archived",
            info = true,
        )
        norm == "FAILED" -> HumanizedStatus(
            label = if (arabic) "فشل" else "Failed",
            error = true,
        )
        norm == "EXPIRED" -> HumanizedStatus(
            label = if (arabic) "منتهي الصلاحية" else "Expired",
            error = true,
        )
        norm == "REJECTED" || norm == "DENIED" -> HumanizedStatus(
            label = if (arabic) "مرفوض" else if (norm == "REJECTED") "Rejected" else "Denied",
            error = true,
        )
        norm == "CANCELLED" || norm == "VOIDED" || norm == "VOID" -> HumanizedStatus(
            label = if (arabic) "ملغى" else when (norm) {
                "CANCELLED" -> "Cancelled"
                "VOID" -> "Void"
                else -> "Voided"
            },
            error = true,
        )
        norm == "REVOKED" -> HumanizedStatus(
            label = if (arabic) "مُلغى الصلاحية" else "Revoked",
            error = true,
        )
        norm == "SUSPENDED" || norm == "BLOCKED" -> HumanizedStatus(
            label = if (arabic) "موقوف" else if (norm == "SUSPENDED") "Suspended" else "Blocked",
            error = true,
        )
        norm == "COMPLETED" || norm == "SETTLED" || norm == "PAID" -> HumanizedStatus(
            label = if (arabic) "مكتمل" else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
        )
        norm == "APPROVED" || norm == "ACTIVE" || norm == "OPEN" -> HumanizedStatus(
            label = if (arabic) when (norm) {
                "APPROVED" -> "معتمد"
                "OPEN" -> "مفتوح"
                else -> "نشط"
            } else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
        )
        norm == "CLOSED" -> HumanizedStatus(
            label = if (arabic) "مغلق" else "Closed",
            info = true,
        )
        else -> {
            val tokens = norm.split('_', ' ', '-').toSet()
            when {
                tokens.any { it in setOf("UNKNOWN", "ERROR", "FAIL", "FAILED", "REJECT", "REJECTED", "DENIED", "DISPUTE", "DISPUTED") } -> HumanizedStatus(
                    label = if (arabic) "\u2066$trimmed\u2069" else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                    error = true,
                )
                tokens.any { it in setOf("VARIANCE", "WARN", "WARNING", "HOLD", "HELD", "LOW", "AWAITING", "PENDING", "UNRESOLVED") } -> HumanizedStatus(
                    label = if (arabic) "\u2066$trimmed\u2069" else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                    caution = true,
                )
                norm.contains('_') && trimmed == norm -> HumanizedStatus(
                    label = if (arabic) "\u2066$trimmed\u2069" else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                )
                else -> HumanizedStatus(label = trimmed)
            }
        }
    }
}

private val RTL_IDENTIFIER_REGEX = Regex("(?<![\\u2066\\u2067\\u2068])(?:#[A-Za-z0-9](?:[A-Za-z0-9._-]*[A-Za-z0-9…])?|UKK1-[A-Za-z0-9…](?:[A-Za-z0-9._…-]*[A-Za-z0-9…])?)(?![\\u2069A-Za-z0-9])")

/**
 * Isolates code/record identifiers (such as `#1042`, `#S-1038`, `#C-884`, `#RC-19`, `#DEL-88`,
 * `#18`, `UKK1-…`) in LTR isolate spans so RTL Arabic sentences never flip `#S-1038` into `-1038S#`.
 */
public fun isolateIdentifiersInRtl(text: String, language: AppLanguage): String {
    if (language != AppLanguage.ARABIC || text.isEmpty()) return text
    return RTL_IDENTIFIER_REGEX.replace(text) { m -> "\u2066${m.value}\u2069" }
}

private fun groupIntegerDigits(digits: String, separator: Char): String {
    if (digits.length <= 3) return digits
    val sb = StringBuilder(digits.length + digits.length / 3)
    val firstGroup = digits.length % 3
    if (firstGroup > 0) {
        sb.append(digits, 0, firstGroup)
        if (firstGroup < digits.length) sb.append(separator)
    }
    var i = firstGroup
    while (i < digits.length) {
        if (i > firstGroup) sb.append(separator)
        sb.append(digits, i, minOf(i + 3, digits.length))
        i += 3
    }
    return sb.toString()
}

/** Formats [Money] with locale-consistent thousands grouping, decimal mark, and bidi isolation. */
public fun formatMoneyGrouped(value: Money, language: AppLanguage): String {
    val decimals = value.currency.fractionDigits
    val signed = value.minor.toString()
    val negative = value.minor < 0L
    val rawMagnitude = signed.removePrefix("-")
    val groupSep = if (language == AppLanguage.ARABIC) '٬' else ','
    val decSep = if (language == AppLanguage.ARABIC) '٫' else '.'
    val amount = if (decimals <= 0) {
        (if (negative) "-" else "") + groupIntegerDigits(rawMagnitude, groupSep)
    } else {
        val padded = rawMagnitude.padStart(decimals + 1, '0')
        val whole = groupIntegerDigits(padded.dropLast(decimals), groupSep)
        val frac = padded.takeLast(decimals)
        (if (negative) "-" else "") + whole + decSep + frac
    }
    val currencyLabel = language.currencyLabel(value.currency)
    return "\u2066${language.digits(amount)}\u2069\u00A0$currencyLabel"
}

/** True when [text] was produced by [formatMoneyGrouped] (LRI-isolated amount + NBSP + currency). */
public fun isFormattedGroupedMoney(text: String): Boolean =
    text.startsWith("\u2066") &&
        Currency.entries.any { currency ->
            text.endsWith("\u2069\u00A0${AppLanguage.ENGLISH.currencyLabel(currency)}") ||
                text.endsWith("\u2069\u00A0${AppLanguage.ARABIC.currencyLabel(currency)}")
        }

private val CURRENCY_BY_TOKEN: Map<String, Currency> = buildMap {
    for (currency in Currency.entries) {
        put(AppLanguage.ENGLISH.currencyLabel(currency), currency)
        put(AppLanguage.ARABIC.currencyLabel(currency), currency)
    }
}

private val CURRENCY_TOKEN_PATTERN: String = CURRENCY_BY_TOKEN.keys
    .sortedByDescending { it.length }
    .joinToString("|") { Regex.escape(it) }

private val RAW_MONEY_REGEX = Regex(
    "^\\s*(?:($CURRENCY_TOKEN_PATTERN)\\s+)?([+-]?(?:[0-9٠-٩]{1,3}(?:[,٬][0-9٠-٩]{3})+|[0-9٠-٩]+)(?:[\\.٫][0-9٠-٩]{1,3})?)(?:\\s+($CURRENCY_TOKEN_PATTERN))?\\s*$"
)

/**
 * Normalizes raw monetary text strings (e.g., `"-25.00 EGP"`, `"1,500.00 ج.م"`, `"12.345 KWD"`)
 * into the shared grouped locale currency format so Arabic and English screens never mix numeral
 * systems or reverse minus signs. Non-monetary values are returned unchanged (with RTL identifier isolation).
 */
public fun formatLocalizedMoneyText(raw: String, language: AppLanguage): String {
    val cleaned = raw.replace("\u2066", "").replace("\u2069", "").trim()
    val match = RAW_MONEY_REGEX.matchEntire(cleaned) ?: return isolateIdentifiersInRtl(raw, language)
    val prefixToken = match.groupValues[1]
    val suffixToken = match.groupValues[3]
    val prefixCurrency = prefixToken.isNotEmpty()
    val suffixCurrency = suffixToken.isNotEmpty()
    // Require exactly one currency designator (prefix XOR suffix), never both or neither.
    if (prefixCurrency == suffixCurrency) return isolateIdentifiersInRtl(raw, language)
    val currency = CURRENCY_BY_TOKEN[if (prefixCurrency) prefixToken else suffixToken]
        ?: return isolateIdentifiersInRtl(raw, language)
    val decimals = currency.fractionDigits
    val numText = match.groupValues[2]
    val sb = StringBuilder(numText.length)
    for (ch in numText) {
        when (ch) {
            in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
            '٫' -> sb.append('.')
            '٬', ',' -> Unit
            else -> sb.append(ch)
        }
    }
    val asciiNum = sb.toString()
    val neg = asciiNum.startsWith("-")
    val pos = asciiNum.startsWith("+")
    val unsigned = asciiNum.removePrefix("-").removePrefix("+")
    val parts = unsigned.split('.')
    if (parts.size > 2) return isolateIdentifiersInRtl(raw, language)
    if (parts.size == 2 && parts[1].length > decimals) return isolateIdentifiersInRtl(raw, language)
    val whole = parts[0].toLongOrNull() ?: return isolateIdentifiersInRtl(raw, language)
    var scale = 1L
    repeat(decimals) { scale *= 10L }
    if (whole > (Long.MAX_VALUE / scale) - 1L) return isolateIdentifiersInRtl(raw, language)
    val frac = if (parts.size == 2 && decimals > 0) {
        parts[1].padEnd(decimals, '0').take(decimals).toLongOrNull() ?: return isolateIdentifiersInRtl(raw, language)
    } else 0L
    val minor = (whole * scale + frac).let { if (neg) -it else it }
    val formatted = formatMoneyGrouped(Money(currency, minor), language)
    return if (pos && !neg && minor > 0L) formatted.replaceFirst("\u2066", "\u2066+") else formatted
}

/**
 * Exact non-floating-point fixed-decimal formatting for any signed scaled integer (`scale in 0..6`).
 * Handles [Long.MIN_VALUE] safely without overflow.
 */
public fun formatFixedDecimal(scaled: Long, scale: Int): String {
    require(scale in 0..6) { "scale must be in 0..6" }
    val signed = scaled.toString()
    if (scale == 0) return signed
    val negative = scaled < 0L
    val magnitude = signed.removePrefix("-").padStart(scale + 1, '0')
    val whole = magnitude.dropLast(scale)
    val frac = magnitude.takeLast(scale)
    return (if (negative) "-" else "") + "$whole.$frac"
}

/** Formats a non-negative byte count into a localized human-readable storage label (B/KB/MB/GB or بايت/ك.ب/م.ب/ج.ب). */
public fun formatStorageBytes(bytes: Long, language: AppLanguage): String {
    val safe = bytes.coerceAtLeast(0L)
    val arabic = language == AppLanguage.ARABIC
    val decSep = if (arabic) '٫' else '.'
    val (numberText, unit) = when {
        safe >= 1_073_741_824L -> {
            val tenths = (safe * 10L + 536_870_912L) / 1_073_741_824L
            "${tenths / 10}$decSep${tenths % 10}" to (if (arabic) "ج.ب" else "GB")
        }
        safe >= 1_048_576L -> {
            val tenths = (safe * 10L + 524_288L) / 1_048_576L
            "${tenths / 10}$decSep${tenths % 10}" to (if (arabic) "م.ب" else "MB")
        }
        safe >= 1_024L -> {
            val tenths = (safe * 10L + 512L) / 1_024L
            "${tenths / 10}$decSep${tenths % 10}" to (if (arabic) "ك.ب" else "KB")
        }
        else -> safe.toString() to (if (arabic) "بايت" else "B")
    }
    val localizedNumber = language.digits(numberText)
    return if (arabic) "\u2066$localizedNumber\u2069 $unit" else "$localizedNumber $unit"
}

/** Normalizes Arabic-Indic (`٠-٩`) and Eastern Arabic-Indic (`۰-۹`) digits into ASCII `'0'..'9'`. */
public fun normalizeAsciiDigits(raw: String): String {
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        when (ch) {
            in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
            in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}
