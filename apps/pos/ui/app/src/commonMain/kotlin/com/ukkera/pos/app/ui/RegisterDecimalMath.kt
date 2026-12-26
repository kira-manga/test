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

internal fun extractCurrencyFromLocalText(value: LocalText?): Currency {
    if (value == null) return Currency.EGP
    val raw = value.english.ifBlank { value.arabic }.trim().uppercase()
    if (raw.isEmpty()) return Currency.EGP
    for (currency in Currency.entries) {
        if (raw.startsWith("${currency.name} ") || raw.endsWith(" ${currency.name}") ||
            raw.startsWith(currency.name) || raw.endsWith(currency.name)
        ) {
            return currency
        }
    }
    for (currency in Currency.entries) {
        val arLabel = AppLanguage.ARABIC.currencyLabel(currency)
        if (arLabel.isNotBlank() && (raw.contains(arLabel) || value.arabic.contains(arLabel))) {
            return currency
        }
    }
    return Currency.EGP
}

internal fun extractEgpMinorFromLocalText(value: LocalText?): Long? {
    val rawNumeric = extractNumericPriceString(value) ?: return null
    val currency = extractCurrencyFromLocalText(value)
    return parseMoneyMinor(rawNumeric, currency)
}

private fun parseMoneyMinor(raw: String, currency: Currency): Long? {
    val scale = currency.fractionDigits
    if (scale == 2) return parseEgpMinor(raw)
    val canonical = parseNonNegativeCanonicalDecimal(raw) ?: return null
    val dot = canonical.indexOf('.')
    val fracLen = if (dot < 0) 0 else canonical.length - dot - 1
    if (fracLen > scale) return null
    val wholeStr = if (dot < 0) canonical else canonical.substring(0, dot)
    val fracStr = if (dot < 0) "" else canonical.substring(dot + 1)
    val paddedFrac = fracStr.padEnd(scale, '0')
    val whole = wholeStr.toLongOrNull() ?: return null
    val factor = pow10(scale)
    if (whole > (Long.MAX_VALUE - factor) / factor) return null
    val frac = if (paddedFrac.isEmpty()) 0L else (paddedFrac.toLongOrNull() ?: return null)
    return whole * factor + frac
}

private fun extractNumericPriceString(value: LocalText?): String? {
    if (value == null) return null
    val raw = value.english.ifBlank { value.arabic }.trim()
    if (raw.isEmpty() || raw == "—" || raw == "-") return null
    var cleaned = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace("\u2066", "")
        .replace("\u2069", "")
        .replace('٫', '.')
        .replace('٬', ',')
        .replace(",", "")
        .trim()
        .uppercase()
    for (currency in Currency.entries) {
        cleaned = cleaned.removePrefix(currency.name).removeSuffix(currency.name).trim()
        val arLabel = AppLanguage.ARABIC.currencyLabel(currency).uppercase()
        if (arLabel.isNotBlank()) {
            cleaned = cleaned.removePrefix(arLabel).removeSuffix(arLabel).trim()
        }
    }
    return cleaned.takeIf { it.isNotEmpty() }
}

/**
 * Computes extended line minor units from exact decimal quantity and an arbitrary-precision
 * `UnitPrice` (supporting >2 decimal places, e.g., `12.345 EGP/kg`), rounding `HALF_UP` to
 * 2-decimal EGP minor units without floating-point arithmetic.
 */
internal fun computeExtendedLineMinorFromUnitPrice(quantityRaw: String, unitPrice: LocalText?): Long? {
    val priceStr = extractNumericPriceString(unitPrice) ?: return null
    val priceCanonical = parseNonNegativeCanonicalDecimal(priceStr) ?: return null
    val qtyCanonical = parseCanonicalPositiveDecimal(quantityRaw) ?: return null
    val priceDot = priceCanonical.indexOf('.')
    val priceScale = if (priceDot < 0) 0 else priceCanonical.length - priceDot - 1
    if (priceScale > 6) return null
    val qtyDot = qtyCanonical.indexOf('.')
    val qtyScale = if (qtyDot < 0) 0 else qtyCanonical.length - qtyDot - 1
    if (qtyScale > 6) return null
    if (priceScale <= 2) {
        val unitMinor = parseEgpMinor(priceCanonical) ?: return null
        return computeExtendedLineMinor(qtyCanonical, unitMinor)
    }
    val priceScaled = parseScaled(priceCanonical, priceScale) ?: return null
    val qtyScaled = parseScaled(qtyCanonical, qtyScale) ?: return null
    // Product is scaled by 10^(priceScale + qtyScale); target is scale 2 (minor units).
    // Compute exact (qtyScaled * priceScaled) / 10^(priceScale + qtyScale - 2) with HALF_UP.
    val totalExtraScale = priceScale + qtyScale - 2
    if (totalExtraScale <= 0) {
        val mult = pow10(-totalExtraScale)
        if (priceScaled > 0L && qtyScaled > (Long.MAX_VALUE / 2L) / priceScaled) return null
        val prod = qtyScaled * priceScaled
        if (mult > 1L && prod > (Long.MAX_VALUE / 2L) / mult) return null
        return prod * mult
    }
    val priceFactor = pow10(priceScale)
    val qtyFactor = pow10(qtyScale)
    val wholeQty = qtyScaled / qtyFactor
    val remQty = qtyScaled % qtyFactor
    val wholePrice = priceScaled / priceFactor
    val remPrice = priceScaled % priceFactor
    // Decompose into whole*whole + whole*rem + rem*whole + rem*rem to avoid Long overflow.
    if (wholePrice > 0L && wholeQty > (Long.MAX_VALUE / 4L) / wholePrice) return null
    val termWW = wholeQty * wholePrice
    if (termWW > (Long.MAX_VALUE / 4L) / 100L) return null
    var minorTotal = termWW * 100L
    // Use Big-integer-free exact fraction accumulation scaled to common denominator priceFactor * qtyFactor
    // when small enough, otherwise split exact whole + remainder in 10^totalExtraScale.
    val extraDiv = if (totalExtraScale <= 12) pow10(totalExtraScale) else return null
    if (priceScaled > 0L && qtyScaled <= (Long.MAX_VALUE - extraDiv / 2L) / priceScaled) {
        return (qtyScaled * priceScaled + extraDiv / 2L) / extraDiv
    }
    // High-magnitude fallback: wholeQty * (remPrice / priceFactor) + remQty * (priceScaled / priceFactor) / qtyFactor
    val termWRemNum = if (remPrice == 0L) 0L else {
        if (wholeQty > (Long.MAX_VALUE / 4L) / remPrice) return null
        wholeQty * remPrice
    }
    val priceToMinorDiv = pow10(priceScale - 2)
    val wholeQtyRemMinor = (termWRemNum + priceToMinorDiv / 2L) / priceToMinorDiv
    val unitMinorApprox = (priceScaled + priceToMinorDiv / 2L) / priceToMinorDiv
    val remQtyMinor = if (remQty == 0L) 0L else {
        if (unitMinorApprox > (Long.MAX_VALUE / 4L) / qtyFactor) return null
        (remQty * unitMinorApprox + qtyFactor / 2L) / qtyFactor
    }
    if (minorTotal > Long.MAX_VALUE - wholeQtyRemMinor) return null
    minorTotal += wholeQtyRemMinor
    if (minorTotal > Long.MAX_VALUE - remQtyMinor) return null
    return minorTotal + remQtyMinor
}

private fun parseNonNegativeCanonicalDecimal(raw: String): String? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .trim()
    if (trimmed.isEmpty() || trimmed == "." || trimmed.startsWith("-") || trimmed.startsWith("+")) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    if (parts[0].isEmpty() && (parts.size < 2 || parts[1].isEmpty())) return null
    if (parts[0].any { it !in '0'..'9' }) return null
    val wholeStr = parts[0].trimStart('0').ifEmpty { "0" }
    val fracStr = if (parts.size == 2) parts[1] else ""
    if (fracStr.any { it !in '0'..'9' }) return null
    val trimmedFrac = fracStr.trimEnd('0')
    return if (trimmedFrac.isEmpty()) wholeStr else "$wholeStr.$trimmedFrac"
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
        val lineMinor = computeExtendedLineMinorFromUnitPrice(item.quantity, item.unitPrice) ?: return null
        if (total > Long.MAX_VALUE - lineMinor) return null
        total += lineMinor
    }
    return total
}

internal fun formatUnitCalculationForLocale(
    quantityRaw: String,
    unitMinor: Long,
    language: AppLanguage,
    currency: Currency = Currency.EGP,
): String {
    val qtyCanonical = parseCanonicalPositiveDecimal(quantityRaw) ?: quantityRaw.trim()
    val groupedWithCurrency = formatMoneyGrouped(Money(currency, unitMinor), language)
    val currencyLabel = language.currencyLabel(currency)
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
    if (trimmed.isEmpty() || trimmed == "." || trimmed.startsWith("-") || trimmed.startsWith("+")) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    if (parts[0].isEmpty() && (parts.size < 2 || parts[1].isEmpty())) return null
    if (parts[0].any { it !in '0'..'9' }) return null
    val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
    if (whole < 0L || whole > Long.MAX_VALUE / 100L - 2L) return null
    val frac = if (parts.size == 2) parts[1] else ""
    if (frac.any { it !in '0'..'9' }) return null
    val baseMinor = when (frac.length) {
        0 -> 0L
        1 -> (frac[0] - '0') * 10L
        else -> (frac[0] - '0') * 10L + (frac[1] - '0')
    }
    val roundUp = frac.length > 2 && frac[2] >= '5'
    val minorTotal = whole * 100L + baseMinor + if (roundUp) 1L else 0L
    return minorTotal
}

internal fun formatEgpMinorCanonical(minor: Long): String {
    val safe = minor.coerceAtLeast(0L)
    val whole = safe / 100L
    val cents = (safe % 100L).toString().padStart(2, '0')
    return "$whole.$cents"
}

/**
 * Strictly parses a positive decimal with at most 2 fractional digits into hundredths
 * (EGP minor units or percentage basis points) without silent rounding.
 */
internal fun parseStrictTwoDecimalPositiveScaled(raw: String): Long? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .replace('٬', ',')
        .replace(",", "")
        .trim()
    if (trimmed.isEmpty() || trimmed == "." || trimmed.startsWith("-") || trimmed.startsWith("+")) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    if (parts[0].isEmpty() && (parts.size < 2 || parts[1].isEmpty())) return null
    if (parts[0].any { it !in '0'..'9' }) return null
    val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
    if (whole < 0L || whole > Long.MAX_VALUE / 100L - 1L) return null
    val frac = if (parts.size == 2) parts[1] else ""
    if (frac.any { it !in '0'..'9' }) return null
    val trimmedFrac = frac.trimEnd('0')
    if (trimmedFrac.length > 2) return null
    val fracScaled = when (trimmedFrac.length) {
        0 -> 0L
        1 -> (trimmedFrac[0] - '0') * 10L
        else -> (trimmedFrac[0] - '0') * 10L + (trimmedFrac[1] - '0')
    }
    val total = whole * 100L + fracScaled
    return total.takeIf { it > 0L }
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

internal fun stepCanonicalDecimalFractional(
    current: String,
    deltaStep: Int,
    scale: Int,
    stepSize: String,
): String? {
    val s = maxOf(scale, fractionalDigits(current), fractionalDigits(stepSize))
    if (s < 0 || s > 6) return null
    val cur = parseScaled(current, s) ?: return null
    val unitStep = parseScaled(stepSize, s) ?: return null
    if (unitStep <= 0L) return null
    val stepLong = deltaStep.toLong()
    if (stepLong > 0L && stepLong > Long.MAX_VALUE / unitStep) return null
    if (stepLong < 0L && stepLong < Long.MIN_VALUE / unitStep) return null
    val delta = stepLong * unitStep
    if (delta > 0L && cur > Long.MAX_VALUE - delta) return null
    val next = cur + delta
    return if (next <= 0L) null else formatScaled(next, s)
}

private fun pow10(exp: Int): Long {
    var result = 1L
    repeat(exp) { result *= 10L }
    return result
}

internal fun parseScaled(raw: String, scale: Int): Long? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .trim()
    if (trimmed.isEmpty() || trimmed == "." || trimmed.startsWith("-") || trimmed.startsWith("+")) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    if (parts[0].isEmpty() && (parts.size < 2 || parts[1].isEmpty())) return null
    if (parts[0].any { it !in '0'..'9' }) return null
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
