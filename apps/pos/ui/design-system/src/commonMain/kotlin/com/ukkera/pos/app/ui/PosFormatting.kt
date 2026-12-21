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
        norm == "DRAFT" -> HumanizedStatus(
            label = if (arabic) "مسودة" else "Draft",
            info = true,
        )
        norm == "FAILED" || norm == "REJECTED" || norm == "DENIED" || norm == "CANCELLED" || norm == "VOIDED" || norm == "REVOKED" || norm == "SUSPENDED" || norm == "BLOCKED" -> HumanizedStatus(
            label = if (arabic) trimmed else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            error = true,
        )
        norm.contains("UNKNOWN") || norm.contains("ERROR") || norm.contains("FAIL") || norm.contains("REJECT") || norm.contains("DENIED") || norm.contains("DISPUTE") -> HumanizedStatus(
            label = if (arabic) trimmed else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            error = true,
        )
        norm.contains("VARIANCE") || norm.contains("WARN") || norm.contains("HOLD") || norm.contains("LOW") || norm.contains("AWAITING") || norm.contains("PENDING") || norm.contains("UNRESOLVED") -> HumanizedStatus(
            label = if (arabic) trimmed else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            caution = true,
        )
        norm.contains('_') && trimmed == norm -> HumanizedStatus(
            label = trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
        )
        else -> HumanizedStatus(label = trimmed)
    }
}

private val RTL_IDENTIFIER_REGEX = Regex("(?<![\\u2066\\u2067\\u2068])(?:#[A-Za-z0-9][A-Za-z0-9._-]*|UKK1-[A-Za-z0-9._…-]*)(?![\\u2069A-Za-z0-9._-])")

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
        (text.endsWith("\u2069\u00A0EGP") || text.endsWith("\u2069\u00A0ج.م"))

private val RAW_MONEY_REGEX = Regex(
    "^\\s*(?:(EGP|ج\\.م)\\s+)?([+-]?[0-9٠-٩,٬]+(?:[\\.٫][0-9٠-٩]{1,2})?)(?:\\s+(EGP|ج\\.م))?\\s*$"
)

/**
 * Normalizes raw monetary text strings (e.g., `"-25.00 EGP"`, `"1,500.00 ج.م"`, `"165.00 ج.م"`)
 * into the shared grouped locale currency format so Arabic and English screens never mix numeral
 * systems or reverse minus signs. Non-monetary values are returned unchanged (with RTL identifier isolation).
 */
public fun formatLocalizedMoneyText(raw: String, language: AppLanguage): String {
    val cleaned = raw.replace("\u2066", "").replace("\u2069", "").trim()
    val match = RAW_MONEY_REGEX.matchEntire(cleaned) ?: return isolateIdentifiersInRtl(raw, language)
    val hasCurrency = match.groupValues[1].isNotEmpty() || match.groupValues[3].isNotEmpty()
    if (!hasCurrency) return isolateIdentifiersInRtl(raw, language)
    val asciiNum = match.groupValues[2]
        .map { ch ->
            when (ch) {
                in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                '٫' -> '.'
                '٬', ',' -> '\u0000'
                else -> ch
            }
        }
        .filter { it != '\u0000' }
        .joinToString("")
    val neg = asciiNum.startsWith("-")
    val unsigned = asciiNum.removePrefix("-").removePrefix("+")
    val parts = unsigned.split('.')
    if (parts.size > 2) return isolateIdentifiersInRtl(raw, language)
    val whole = parts[0].toLongOrNull() ?: return isolateIdentifiersInRtl(raw, language)
    if (whole > (Long.MAX_VALUE / 100L) - 1L) return isolateIdentifiersInRtl(raw, language)
    val frac = if (parts.size == 2) parts[1].padEnd(2, '0').take(2).toLongOrNull() ?: return isolateIdentifiersInRtl(raw, language) else 0L
    val minor = (whole * 100L + frac).let { if (neg) -it else it }
    return formatMoneyGrouped(Money(Currency.EGP, minor), language)
}
