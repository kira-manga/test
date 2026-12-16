package com.ukkera.pos.app.ui

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Quantity

/**
 * Arabic RTL mixed-direction bidirectional isolation and bilingual accessibility semantics (#40, #200).
 *
 * All numeric, monetary, barcode, SKU, and identifier tokens embedded inside Arabic RTL copy are
 * wrapped in Unicode Left-to-Right Isolate (`\u2066` LRI .. `\u2069` PDI) so signs, decimals,
 * leading-zero barcodes, and code separators never reorder or mirror.
 */
public object BilingualRtlFormatting {
    public const val LRI: Char = '\u2066'
    public const val PDI: Char = '\u2069'
    public const val MIN_TOUCH_TARGET_DP: Int = 48

    /** Wraps an exact ASCII/numeric code (barcode, SKU, receipt ID, timestamp) in an LTR isolate. */
    public fun isolateCode(raw: String): String = "$LRI$raw$PDI"

    /** Formats an exact [Quantity] with localized digits and unit label without float rounding. */
    public fun formatQuantity(language: AppLanguage, quantity: Quantity, unitLabel: LocalText): String {
        val raw = formatScaledLong(quantity.scaled, quantity.scale, if (language == AppLanguage.ARABIC) '٫' else '.')
        return "$LRI${language.digits(raw)}$PDI ${language.text(unitLabel)}"
    }

    /** Formats a signed monetary delta (`+` / `-`) inside an LTR isolate with localized currency. */
    public fun formatSignedMoney(language: AppLanguage, delta: Money): String {
        val sign = when {
            delta.minor > 0L -> "+"
            delta.minor < 0L -> "-"
            else -> ""
        }
        val decimals = delta.currency.fractionDigits
        val absMinor = if (delta.minor == Long.MIN_VALUE) "9223372036854775808"
        else kotlin.math.abs(delta.minor).toString()
        val numeric = if (decimals <= 0) {
            "$sign$absMinor"
        } else {
            val padded = absMinor.padStart(decimals + 1, '0')
            val decimalSep = if (language == AppLanguage.ARABIC) "٫" else "."
            "$sign${padded.dropLast(decimals)}$decimalSep${padded.takeLast(decimals)}"
        }
        val currency = language.currencyLabel(delta.currency)
        return "$LRI${language.digits(numeric)}$PDI $currency"
    }

    /** Formats a mixed-direction line item with isolated SKU code, exact quantity, and total. */
    public fun formatLineItemSummary(
        language: AppLanguage,
        name: LocalText,
        skuCode: String,
        quantity: Quantity,
        unitLabel: LocalText,
        lineTotal: Money,
    ): String {
        val title = language.text(name).ifBlank { if (language == AppLanguage.ARABIC) name.english else name.arabic }
        val isolatedCode = isolateCode(skuCode)
        val qtyText = formatQuantity(language, quantity, unitLabel)
        val moneyText = language.money(lineTotal)
        return "$title ($isolatedCode) · $qtyText · $moneyText"
    }

    /** Verifies every LRI isolate in [text] is properly balanced with a matching PDI terminator. */
    public fun hasBalancedIsolates(text: String): Boolean {
        var depth = 0
        for (ch in text) {
            when (ch) {
                LRI -> depth++
                PDI -> {
                    depth--
                    if (depth < 0) return false
                }
            }
        }
        return depth == 0
    }

    private fun formatScaledLong(scaled: Long, scale: Int, decimalSeparator: Char): String {
        if (scale == 0) return scaled.toString()
        val neg = scaled < 0L
        val digits = if (scaled == Long.MIN_VALUE) "9223372036854775808"
        else kotlin.math.abs(scaled).toString()
        val padded = digits.padStart(scale + 1, '0')
        val whole = padded.dropLast(scale)
        val frac = padded.takeLast(scale)
        return (if (neg) "-" else "") + whole + decimalSeparator + frac
    }
}

public enum class AccessibleAnnouncementKind {
    VALIDATION_ERROR,
    SESSION_LOCKED,
    OUTPUT_JOB_UNCERTAIN,
    DRAWER_HARDWARE_ALERT,
    TOTALS_UPDATED,
}

public data class AccessibleAnnouncementSpec(
    public val kind: AccessibleAnnouncementKind,
    public val language: AppLanguage,
    public val message: String,
    /** True for assertive interrupts (session lock/uncertain output/errors), false for polite updates. */
    public val assertive: Boolean,
)

public object BilingualAccessibilitySemantics {
    public fun meetsMinimumTouchTarget(widthDp: Int, heightDp: Int): Boolean =
        widthDp >= BilingualRtlFormatting.MIN_TOUCH_TARGET_DP &&
            heightDp >= BilingualRtlFormatting.MIN_TOUCH_TARGET_DP

    public fun announcement(
        kind: AccessibleAnnouncementKind,
        language: AppLanguage,
        detailCode: String? = null,
        amount: Money? = null,
    ): AccessibleAnnouncementSpec {
        val codeSuffix = detailCode?.takeIf { it.isNotBlank() }?.let { " ${BilingualRtlFormatting.isolateCode(it)}" }.orEmpty()
        val amountSuffix = amount?.let { " ${language.money(it)}" }.orEmpty()
        val (text, assertive) = when (kind) {
            AccessibleAnnouncementKind.VALIDATION_ERROR -> LocalText(
                "Invalid input$codeSuffix. Check exact digits and required fields.",
                "قيمة غير صالحة$codeSuffix. راجع الأرقام الدقيقة والحقول المطلوبة.",
            ) to true
            AccessibleAnnouncementKind.SESSION_LOCKED -> LocalText(
                "Session locked. Protected branch data cleared; sign in again to continue.",
                "تم قفل الجلسة. تم مسح بيانات الفرع المحمية؛ سجّل الدخول مجدداً للمتابعة.",
            ) to true
            AccessibleAnnouncementKind.OUTPUT_JOB_UNCERTAIN -> LocalText(
                "Printer or kitchen output uncertain$codeSuffix. Original sale preserved; confirm delivery or issue a marked reprint.",
                "حالة الطباعة أو المطبخ غير مؤكدة$codeSuffix. تم حفظ البيع الأصلي؛ أكّد الاستلام أو أصدر نسخة مطبوعة مميزة.",
            ) to true
            AccessibleAnnouncementKind.DRAWER_HARDWARE_ALERT -> LocalText(
                "Cash drawer hardware notice$codeSuffix. Recorded cash custody totals are unchanged.",
                "تنبيه درج النقود$codeSuffix. أرصدة عهدة النقد المسجلة لم تتغير.",
            ) to true
            AccessibleAnnouncementKind.TOTALS_UPDATED -> LocalText(
                "Order total updated$amountSuffix.",
                "تم تحديث إجمالي الطلب$amountSuffix.",
            ) to false
        }
        return AccessibleAnnouncementSpec(
            kind = kind,
            language = language,
            message = language.text(text),
            assertive = assertive,
        )
    }
}
