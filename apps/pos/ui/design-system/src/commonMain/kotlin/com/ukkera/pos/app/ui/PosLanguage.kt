package com.ukkera.pos.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.LayoutDirection
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money

/** Bilingual text contract resolved by [AppLanguage] without coupling the design system to app domain models. */
public interface LocalizedText {
    public val english: String
    public val arabic: String
}

public enum class AppLanguage(public val code: String, public val direction: LayoutDirection) {
    ENGLISH("en", LayoutDirection.Ltr),
    ARABIC("ar", LayoutDirection.Rtl);

    public fun toggle(): AppLanguage = if (this == ENGLISH) ARABIC else ENGLISH

    public fun text(value: LocalizedText): String = if (this == ARABIC) value.arabic else value.english

    public fun digits(value: String): String =
        if (this == ENGLISH) value else value.map { if (it in '0'..'9') '٠' + (it - '0') else it }.joinToString("")

    /** Exact, non-floating-point formatting, including Long.MIN_VALUE. LTR isolation for money. */
    public fun money(value: Money): String {
        val decimals = value.currency.fractionDigits
        val signed = value.minor.toString()
        val rawMagnitude = signed.removePrefix("-")
        val amount = if (decimals <= 0) {
            (if (value.minor < 0) "-" else "") + rawMagnitude
        } else {
            val padded = rawMagnitude.padStart(decimals + 1, '0')
            (if (value.minor < 0) "-" else "") + padded.dropLast(decimals) +
                (if (this == ARABIC) "٫" else ".") + padded.takeLast(decimals)
        }
        val currencyLabel = currencyLabel(value.currency)
        return "\u2066${digits(amount)}\u2069 $currencyLabel"
    }

    public fun currencyLabel(currency: Currency): String =
        if (this == ARABIC) {
            when (currency) {
                Currency.EGP -> "ج.م"
                Currency.USD -> "دولار"
                Currency.EUR -> "يورو"
                Currency.GBP -> "جنيه إسترليني"
                Currency.SAR -> "ر.س"
                Currency.AED -> "د.إ"
                Currency.QAR -> "ر.ق"
                Currency.KWD -> "د.ك"
                Currency.BHD -> "د.ب"
                Currency.OMR -> "ر.ع"
                Currency.JOD -> "د.أ"
            }
        } else {
            currency.name
        }
}

public val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }

public enum class ArabicCardinal { ZERO, ONE, TWO, FEW, MANY, OTHER }

/** Arabic integer cardinal rules; tied to app language, never the device's unrelated locale. */
public fun arabicCardinal(count: Int): ArabicCardinal {
    require(count >= 0)
    return when {
        count == 0 -> ArabicCardinal.ZERO
        count == 1 -> ArabicCardinal.ONE
        count == 2 -> ArabicCardinal.TWO
        count % 100 in 3..10 -> ArabicCardinal.FEW
        count % 100 in 11..99 -> ArabicCardinal.MANY
        else -> ArabicCardinal.OTHER
    }
}
