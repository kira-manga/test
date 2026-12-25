package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.size
import com.ukkera.pos.app.*
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money

internal fun formatTenderInputForLocale(minor: Long, language: AppLanguage): String {
    val canonical = formatEgpMinorCanonical(minor)
    return if (language == AppLanguage.ARABIC) {
        language.digits(canonical.replace('.', '٫'))
    } else {
        canonical
    }
}

internal fun extractEgpMinorFromLocalText(value: LocalText?): Long? {
    if (value == null) return null
    val raw = value.english.ifBlank { value.arabic }.trim()
    if (raw.isEmpty() || raw == "—" || raw == "-") return null
    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace("\u2066", "")
        .replace("\u2069", "")
        .replace('٫', '.')
        .replace('٬', ',')
        .replace(",", "")
        .trim()
    val numericPart = normalized.uppercase()
        .removePrefix("EGP")
        .removeSuffix("EGP")
        .removePrefix("ج.م")
        .removeSuffix("ج.م")
        .trim()
    return parseEgpMinor(numericPart)
}

internal fun computeExtendedLineMinor(quantityRaw: String, unitMinor: Long): Long? {
    if (unitMinor < 0L) return null
    val canonical = parseCanonicalPositiveDecimal(quantityRaw) ?: return null
    val dot = canonical.indexOf('.')
    val scale = if (dot < 0) 0 else canonical.length - dot - 1
    if (scale > 6) return null
    val factor = pow10(scale)
    val qtyScaled = parseScaled(canonical, scale) ?: return null
    val wholeQty = qtyScaled / factor
    val remQty = qtyScaled % factor
    if (unitMinor > 0L && wholeQty > (Long.MAX_VALUE / 2L) / unitMinor) return null
    val wholeMinor = wholeQty * unitMinor
    val fracMinor = if (remQty == 0L) {
        0L
    } else {
        if (unitMinor > (Long.MAX_VALUE / 2L) / factor) return null
        (remQty * unitMinor + factor / 2L) / factor
    }
    if (wholeMinor > Long.MAX_VALUE - fracMinor) return null
    return wholeMinor + fracMinor
}

internal fun computeProvisionalBasketMinor(cart: List<RegisterCartItem>): Long? {
    if (cart.isEmpty()) return null
    var total = 0L
    for (item in cart) {
        val unitMinor = extractEgpMinorFromLocalText(item.unitPrice) ?: return null
        val lineMinor = computeExtendedLineMinor(item.quantity, unitMinor) ?: return null
        if (total > Long.MAX_VALUE - lineMinor) return null
        total += lineMinor
    }
    return total
}

internal fun formatUnitCalculationForLocale(quantityRaw: String, unitMinor: Long, language: AppLanguage): String {
    val qtyCanonical = parseCanonicalPositiveDecimal(quantityRaw) ?: quantityRaw.trim()
    val groupedWithCurrency = formatMoneyGrouped(Money(Currency.EGP, unitMinor), language)
    val currencyLabel = language.currencyLabel(Currency.EGP)
    val unitAmount = groupedWithCurrency
        .removeSuffix("\u00A0$currencyLabel")
        .removeSuffix(" $currencyLabel")
        .replace("\u2066", "")
        .replace("\u2069", "")
        .trim()
    return if (language == AppLanguage.ARABIC) {
        val qtyDisplay = language.digits(qtyCanonical.replace('.', '٫'))
        "\u2066$qtyDisplay × $unitAmount\u2069"
    } else {
        "$qtyCanonical × $unitAmount"
    }
}

internal fun formatAmountForLocale(raw: String, language: AppLanguage): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed == "—" || trimmed == "-") return trimmed
    val suffixMatch = Regex("""^(.*?)(\s*\([^)]+\))$""").matchEntire(trimmed)
    val base = (suffixMatch?.groupValues?.get(1) ?: trimmed).trim()
    val suffix = suffixMatch?.groupValues?.get(2).orEmpty()

    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(base)
        .replace("\u2066", "")
        .replace("\u2069", "")
        .replace('٫', '.')
        .replace('٬', ',')
        .replace(",", "")
        .trim()
    val isEgp = normalized.endsWith("EGP", ignoreCase = true) ||
        normalized.startsWith("EGP", ignoreCase = true) ||
        normalized.endsWith("ج.م") ||
        normalized.startsWith("ج.م")
    val numericPart = normalized.uppercase()
        .removePrefix("EGP")
        .removeSuffix("EGP")
        .removePrefix("ج.م")
        .removeSuffix("ج.م")
        .trim()
    val minor = parseEgpMinor(numericPart)
    if (minor != null && isEgp) {
        return formatMoneyGrouped(Money(Currency.EGP, minor), language) + suffix
    }
    return if (language == AppLanguage.ARABIC) {
        BilingualRtlFormatting.isolateCode(language.digits(base)) + suffix
    } else {
        trimmed
    }
}

private fun extractAuthoritativeLineAmount(record: LocalRecord): String? {
    val prioritized = record.values.firstOrNull { value ->
        val label = value.label.english.lowercase()
        label.contains("payable") || label.contains("line total") || label == "total" || label == "amount"
    }
    return prioritized?.value?.english?.trim()?.takeIf { it.isNotEmpty() && it != "—" && it != "-" }
}

internal fun resolveAuthoritativeReceiptLineAmounts(
    cart: List<RegisterCartItem>,
    lineRecords: List<LocalRecord>,
): List<String>? {
    if (cart.isEmpty()) return null
    val genuine = lineRecords.filter { it.reference.kind != LocalRecordKind.ORDER }
    if (genuine.size < cart.size) return null
    val usedIndices = mutableSetOf<Int>()
    val resolved = ArrayList<String>(cart.size)
    for ((cartIdx, item) in cart.withIndex()) {
        val matchedIdx = genuine.indices.firstOrNull { idx ->
            idx !in usedIndices && (
                genuine[idx].reference.id == item.skuRef.id ||
                    genuine[idx].reference.parentId == item.skuRef.id
                )
        } ?: genuine.indices.firstOrNull { idx ->
            idx !in usedIndices && (
                genuine[idx].title.english.equals(item.title.english, ignoreCase = true) ||
                    (item.title.arabic.isNotBlank() && genuine[idx].title.arabic.equals(item.title.arabic, ignoreCase = true))
                )
        } ?: if (genuine.size == cart.size && cartIdx !in usedIndices) cartIdx else null
        if (matchedIdx == null) return null
        val amount = extractAuthoritativeLineAmount(genuine[matchedIdx]) ?: return null
        usedIndices += matchedIdx
        resolved += amount
    }
    return resolved
}

internal fun parseEgpMinor(raw: String): Long? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .replace('٬', ',')
        .replace(",", "")
        .trim()
    if (trimmed.isEmpty() || trimmed == "." || trimmed.startsWith("-")) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    if (parts[0].isEmpty() && (parts.size < 2 || parts[1].isEmpty())) return null
    val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
    if (whole < 0L || whole > Long.MAX_VALUE / 100L - 1L) return null
    val frac = if (parts.size == 2) parts[1] else ""
    if (frac.length > 2 || frac.any { it !in '0'..'9' }) return null
    val minorPart = when (frac.length) {
        0 -> 0L
        1 -> (frac[0] - '0') * 10L
        else -> frac.toLong()
    }
    return whole * 100L + minorPart
}

internal fun formatEgpMinorCanonical(minor: Long): String {
    val safe = minor.coerceAtLeast(0L)
    val whole = safe / 100L
    val cents = (safe % 100L).toString().padStart(2, '0')
    return "$whole.$cents"
}

internal fun parseCanonicalPositiveDecimal(raw: String): String? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .trim()
    if (trimmed.isEmpty() || trimmed == ".") return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    if (parts[0].isEmpty() && (parts.size < 2 || parts[1].isEmpty())) return null
    val wholeStr = parts[0].trimStart('0').ifEmpty { "0" }
    if (wholeStr.any { it !in '0'..'9' }) return null
    val fracStr = if (parts.size == 2) parts[1] else ""
    if (fracStr.any { it !in '0'..'9' }) return null
    if (wholeStr == "0" && fracStr.all { it == '0' }) return null
    val trimmedFrac = fracStr.trimEnd('0')
    return if (trimmedFrac.isEmpty()) wholeStr else "$wholeStr.$trimmedFrac"
}

internal fun normalizeCanonicalDecimal(raw: String, scale: Int): String? {
    val canonical = parseCanonicalPositiveDecimal(raw) ?: return null
    val s = maxOf(scale, fractionalDigits(canonical))
    if (s > 6) return null
    val scaled = parseScaled(canonical, s) ?: return null
    return if (scaled <= 0L) null else formatScaled(scaled, s)
}

private fun fractionalDigits(raw: String): Int {
    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .trim()
    val dot = normalized.indexOf('.')
    if (dot < 0) return 0
    return normalized.substring(dot + 1).trimEnd('0').length
}

internal fun addCanonicalDecimals(a: String, b: String, scale: Int): String? {
    val s = maxOf(scale, fractionalDigits(a), fractionalDigits(b))
    if (s < 0 || s > 6) return null
    val va = parseScaled(a, s) ?: return null
    val vb = parseScaled(b, s) ?: return null
    if (va > Long.MAX_VALUE - vb) return null
    val sum = va + vb
    return if (sum <= 0L) null else formatScaled(sum, s)
}

internal fun stepCanonicalDecimal(current: String, step: Int, scale: Int): String? {
    val s = maxOf(scale, fractionalDigits(current))
    if (s < 0 || s > 6) return null
    val factor = pow10(s)
    val cur = parseScaled(current, s) ?: return null
    val stepLong = step.toLong()
    if (stepLong > 0L && stepLong > Long.MAX_VALUE / factor) return null
    if (stepLong < 0L && stepLong < Long.MIN_VALUE / factor) return null
    val delta = stepLong * factor
    if (delta > 0L && cur > Long.MAX_VALUE - delta) return null
    val next = cur + delta
    return if (next <= 0L) null else formatScaled(next, s)
}

private fun pow10(exp: Int): Long {
    var result = 1L
    repeat(exp) { result *= 10L }
    return result
}

private fun parseScaled(raw: String, scale: Int): Long? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .trim()
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
    if (whole < 0L) return null
    val fracRaw = if (parts.size == 2) parts[1] else ""
    if (fracRaw.any { it !in '0'..'9' }) return null
    val padded = fracRaw.take(scale).padEnd(scale, '0')
    val frac = if (scale == 0) 0L else (padded.toLongOrNull() ?: return null)
    val factor = pow10(scale)
    if (whole > (Long.MAX_VALUE - frac) / factor) return null
    return whole * factor + frac
}

private fun formatScaled(scaled: Long, scale: Int): String {
    if (scale == 0) return scaled.toString()
    val factor = pow10(scale)
    val whole = scaled / factor
    val frac = (scaled % factor).toString().padStart(scale, '0').trimEnd('0')
    return if (frac.isEmpty()) whole.toString() else "$whole.$frac"
}
