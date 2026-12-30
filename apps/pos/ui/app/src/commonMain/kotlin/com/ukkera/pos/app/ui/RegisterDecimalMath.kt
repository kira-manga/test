package com.ukkera.pos.app.ui

import com.ukkera.pos.app.*
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.Money

private val ISO_CURRENCY_TOKEN_REGEX: Regex = Regex(
    """(?<![A-Z])(${Currency.entries.joinToString("|") { it.name }})(?![A-Z])""",
)

private val ARABIC_CURRENCY_LABELS_DESC: List<Pair<Currency, String>> = Currency.entries
    .map { it to AppLanguage.ARABIC.currencyLabel(it) }
    .filter { it.second.isNotBlank() }
    .sortedByDescending { it.second.length }

private val TRAILING_PARENTHETICAL_REGEX: Regex = Regex("""\s*\([^)]*\)\s*$""")
private val TRAILING_PER_UNIT_REGEX: Regex = Regex("""\s*/\s*[^\s]+$""")
private val GROUPED_INTEGER_REGEX: Regex = Regex("""^\d{1,3}(,\d{3})+$""")
private val TRAILING_PAREN_GROUP_REGEX: Regex = Regex("""^(.*?)(\s*\([^)]+\))$""")

internal fun formatTenderInputForLocale(
    minor: Long,
    language: AppLanguage,
    currency: Currency = Currency.EGP,
): String {
    val canonical = formatMoneyCanonical(minor, currency)
    return if (language == AppLanguage.ARABIC) {
        language.digits(canonical.replace('.', '٫'))
    } else {
        canonical
    }
}

internal fun hasExplicitCurrencyToken(value: LocalText?): Boolean {
    if (value == null) return false
    val enUpper = value.english.trim().uppercase()
    val arRaw = value.arabic.trim()
    val arUpper = arRaw.uppercase()
    if (enUpper.isNotEmpty() && ISO_CURRENCY_TOKEN_REGEX.containsMatchIn(enUpper)) return true
    if (arUpper.isNotEmpty() && ISO_CURRENCY_TOKEN_REGEX.containsMatchIn(arUpper)) return true
    for ((_, arLabel) in ARABIC_CURRENCY_LABELS_DESC) {
        if (arRaw.contains(arLabel) || value.english.contains(arLabel)) return true
    }
    return false
}

internal fun extractCurrencyFromLocalText(value: LocalText?): Currency {
    if (value == null) return Currency.EGP
    val enRaw = value.english.trim()
    val arRaw = value.arabic.trim()
    if (enRaw.isEmpty() && arRaw.isEmpty()) return Currency.EGP
    val enMatch = ISO_CURRENCY_TOKEN_REGEX.find(enRaw.uppercase())
    if (enMatch != null) {
        Currency.entries.firstOrNull { it.name == enMatch.groupValues[1] }?.let { return it }
    }
    val arIsoMatch = ISO_CURRENCY_TOKEN_REGEX.find(arRaw.uppercase())
    if (arIsoMatch != null) {
        Currency.entries.firstOrNull { it.name == arIsoMatch.groupValues[1] }?.let { return it }
    }
    for ((currency, arLabel) in ARABIC_CURRENCY_LABELS_DESC) {
        if (arRaw.contains(arLabel) || enRaw.contains(arLabel)) {
            return currency
        }
    }
    return Currency.EGP
}

internal fun deriveBasketCurrency(
    cart: List<RegisterCartItem>,
    fallback: Currency = Currency.EGP,
): Currency =
    cart.firstOrNull { hasExplicitCurrencyToken(it.unitPrice) }?.unitPrice?.let(::extractCurrencyFromLocalText)
        ?: cart.firstOrNull { it.unitPrice != null }?.unitPrice?.let(::extractCurrencyFromLocalText)
        ?: fallback

internal fun extractEgpMinorFromLocalText(
    value: LocalText?,
    defaultCurrency: Currency = Currency.EGP,
): Long? {
    val rawNumeric = extractNumericPriceString(value) ?: return null
    val currency = if (hasExplicitCurrencyToken(value)) extractCurrencyFromLocalText(value) else defaultCurrency
    return parseMoneyMinor(rawNumeric, currency)
}

/**
 * Strictly parses a non-negative monetary decimal string into integer minor units for [currency]
 * (`10^currency.fractionDigits`), rejecting excess fractional precision and signed 64-bit overflow
 * uniformly across 2-decimal and 3-decimal ISO currencies.
 */
internal fun parseMoneyMinor(raw: String, currency: Currency = Currency.EGP): Long? {
    val scale = currency.fractionDigits
    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace("\u2066", "")
        .replace("\u2069", "")
        .replace('٫', '.')
        .replace('٬', ',')
        .trim()
    if (normalized.isEmpty() || normalized == "." || normalized.startsWith("-") || normalized.startsWith("+")) {
        return null
    }
    val parts = normalized.split('.')
    if (parts.size > 2) return null
    val wholeRaw = parts[0]
    val fracRaw = if (parts.size == 2) parts[1] else ""
    if (wholeRaw.isEmpty() && fracRaw.isEmpty()) return null
    val wholeUngrouped = if (wholeRaw.contains(',')) {
        if (!GROUPED_INTEGER_REGEX.matches(wholeRaw)) return null
        wholeRaw.replace(",", "")
    } else {
        wholeRaw
    }
    if (wholeUngrouped.any { it !in '0'..'9' }) return null
    if (fracRaw.any { it !in '0'..'9' }) return null
    val wholeClean = wholeUngrouped.trimStart('0').ifEmpty { "0" }
    val fracClean = fracRaw.trimEnd('0')
    if (fracClean.length > scale) return null
    val canonical = if (fracClean.isEmpty()) wholeClean else "$wholeClean.$fracClean"
    return try {
        ExactDecimal.parse(canonical, maxFractionDigits = scale).toScaledLongExact(scale)
    } catch (_: Exception) {
        null
    }
}

private fun extractNumericPriceString(value: LocalText?): String? {
    if (value == null) return null
    val raw = value.english.ifBlank { value.arabic }.trim()
    if (raw.isEmpty() || raw == "—" || raw == "-") return null
    var cleaned = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace("\u2066", "")
        .replace("\u2069", "")
        .replace('\u00A0', ' ')
        .replace('٫', '.')
        .replace('٬', ',')
        .trim()
    cleaned = TRAILING_PARENTHETICAL_REGEX.replace(cleaned, "").trim()
    cleaned = TRAILING_PER_UNIT_REGEX.replace(cleaned, "").trim()
    cleaned = cleaned.uppercase()
    for (currency in Currency.entries) {
        cleaned = cleaned.removePrefix(currency.name).removeSuffix(currency.name).trim()
    }
    for ((_, arLabel) in ARABIC_CURRENCY_LABELS_DESC) {
        val labelUpper = arLabel.uppercase()
        cleaned = cleaned.removePrefix(labelUpper).removeSuffix(labelUpper).trim()
    }
    cleaned = TRAILING_PER_UNIT_REGEX.replace(cleaned, "").trim()
    return cleaned.takeIf { it.isNotEmpty() }
}

/**
 * Computes extended line minor units from exact decimal quantity and an arbitrary-precision
 * `UnitPrice` (supporting up to 8 fractional digits, e.g., `12.345 KWD` or `12.345 EGP/kg`),
 * using exact [ExactDecimal] / [com.ukkera.pos.types.ExactRational] multiplication and a single
 * `HALF_UP` rounding to `currency.fractionDigits` with zero floating-point arithmetic.
 */
internal fun computeExtendedLineMinorFromUnitPrice(
    quantityRaw: String,
    unitPrice: LocalText?,
    currency: Currency = extractCurrencyFromLocalText(unitPrice),
): Long? {
    val priceStr = extractNumericPriceString(unitPrice) ?: return null
    val priceCanonical = parseNonNegativeCanonicalDecimal(priceStr) ?: return null
    val qtyCanonical = parseCanonicalPositiveDecimal(quantityRaw) ?: return null
    val priceDot = priceCanonical.indexOf('.')
    val priceScale = if (priceDot < 0) 0 else priceCanonical.length - priceDot - 1
    if (priceScale > 8) return null
    val qtyDot = qtyCanonical.indexOf('.')
    val qtyScale = if (qtyDot < 0) 0 else qtyCanonical.length - qtyDot - 1
    if (qtyScale > 6) return null
    return try {
        val priceDec = ExactDecimal.parse(priceCanonical, maxFractionDigits = 8)
        val qtyDec = ExactDecimal.parse(qtyCanonical, maxFractionDigits = 6)
        (qtyDec.toFraction() * priceDec.toFraction()).roundHalfUp(currency.fractionDigits)
    } catch (_: Exception) {
        null
    }
}

private fun parseNonNegativeCanonicalDecimal(raw: String): String? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .replace('٬', ',')
        .trim()
    if (trimmed.isEmpty() || trimmed == "." || trimmed.startsWith("-") || trimmed.startsWith("+")) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    val wholeRaw = parts[0]
    val fracStr = if (parts.size == 2) parts[1] else ""
    if (wholeRaw.isEmpty() && fracStr.isEmpty()) return null
    val wholeUngrouped = if (wholeRaw.contains(',')) {
        if (!GROUPED_INTEGER_REGEX.matches(wholeRaw)) return null
        wholeRaw.replace(",", "")
    } else {
        wholeRaw
    }
    if (wholeUngrouped.any { it !in '0'..'9' }) return null
    val wholeStr = wholeUngrouped.trimStart('0').ifEmpty { "0" }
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
    return try {
        val qtyDec = ExactDecimal.parse(canonical, maxFractionDigits = 6)
        val unitDec = ExactDecimal.parse(unitMinor.toString(), maxFractionDigits = 0)
        (qtyDec.toFraction() * unitDec.toFraction()).roundHalfUp(0)
    } catch (_: Exception) {
        null
    }
}

internal fun computeProvisionalBasketMinor(
    cart: List<RegisterCartItem>,
    currency: Currency = deriveBasketCurrency(cart),
): Long? {
    if (cart.isEmpty()) return null
    var total = 0L
    for (item in cart) {
        val lineMinor = computeExtendedLineMinorFromUnitPrice(item.quantity, item.unitPrice, currency) ?: return null
        if (total > Long.MAX_VALUE - lineMinor) return null
        total += lineMinor
    }
    return total
}

internal fun aggregateCartQtyBySkuId(cart: List<RegisterCartItem>): Map<DomainId, String> {
    if (cart.isEmpty()) return emptyMap()
    val grouped = LinkedHashMap<DomainId, MutableList<RegisterCartItem>>()
    for (item in cart) {
        grouped.getOrPut(item.skuRef.id) { mutableListOf() }.add(item)
    }
    return grouped.mapValues { (_, items) ->
        if (items.size == 1) {
            items[0].quantity
        } else if (items.all { it.serialTracked }) {
            items.size.toString()
        } else {
            var acc: String? = null
            var maxScale = 0
            for (entry in items) {
                maxScale = maxOf(maxScale, entry.quantityScale)
                val parsed = parseCanonicalPositiveDecimal(entry.quantity)
                if (parsed == null) {
                    acc = null
                    break
                }
                acc = if (acc == null) parsed else addCanonicalDecimals(acc, parsed, maxScale)
            }
            acc ?: items.size.toString()
        }
    }
}

internal fun formatDiscountSummaryForLocale(
    mode: RegisterDiscountMode,
    rawInput: String,
    currency: Currency,
    language: AppLanguage,
): String {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty() || mode == RegisterDiscountMode.NONE) return ""
    return when (mode) {
        RegisterDiscountMode.PERCENT -> if (language == AppLanguage.ARABIC) {
            BilingualRtlFormatting.isolateCode("${language.digits(trimmed.replace('.', '٫'))}%")
        } else {
            "$trimmed%"
        }
        RegisterDiscountMode.FIXED -> if (language == AppLanguage.ARABIC) {
            "${BilingualRtlFormatting.isolateCode(language.digits(trimmed.replace('.', '٫')))} ${language.currencyLabel(currency)}"
        } else {
            "$trimmed ${language.currencyLabel(currency)}"
        }
        RegisterDiscountMode.NONE -> ""
    }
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
    val suffixMatch = TRAILING_PAREN_GROUP_REGEX.matchEntire(trimmed)
    val base = (suffixMatch?.groupValues?.get(1) ?: trimmed).trim()
    val suffix = suffixMatch?.groupValues?.get(2).orEmpty()
    val normalizedBase = base.replace('\u00A0', ' ')

    val formatted = formatLocalizedMoneyText(normalizedBase, language)
    if (isFormattedGroupedMoney(formatted)) {
        return formatted + suffix
    }
    val upperFormatted = formatLocalizedMoneyText(normalizedBase.uppercase(), language)
    if (isFormattedGroupedMoney(upperFormatted)) {
        return upperFormatted + suffix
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

private fun extractRecordLineId(record: LocalRecord): String? =
    record.values.firstOrNull { value ->
        val label = value.label.english.lowercase()
        label.contains("line id") || label == "line_id" || label == "portion id" || label == "portion_id"
    }?.value?.english?.trim()?.takeIf { it.isNotEmpty() }

private fun extractRecordSkuId(record: LocalRecord): String? =
    record.values.firstOrNull { value ->
        val label = value.label.english.lowercase()
        label == "sku" || label == "sku id" || label == "sku_id"
    }?.value?.english?.trim()?.takeIf { it.isNotEmpty() }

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
                genuine[idx].reference.id == item.lineKey ||
                    extractRecordLineId(genuine[idx]) == item.lineKey.value
                )
        } ?: genuine.indices.firstOrNull { idx ->
            idx !in usedIndices && (
                genuine[idx].reference.id == item.skuRef.id ||
                    genuine[idx].reference.parentId == item.skuRef.id ||
                    extractRecordSkuId(genuine[idx]) == item.skuRef.id.value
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

internal fun parseEgpMinor(raw: String): Long? = parseMoneyMinor(raw, Currency.EGP)

internal fun formatMoneyCanonical(minor: Long, currency: Currency = Currency.EGP): String {
    val safe = minor.coerceAtLeast(0L)
    val scale = currency.fractionDigits
    if (scale <= 0) return safe.toString()
    val factor = pow10(scale)
    val whole = safe / factor
    val frac = (safe % factor).toString().padStart(scale, '0')
    return "$whole.$frac"
}

internal fun formatEgpMinorCanonical(minor: Long): String = formatMoneyCanonical(minor, Currency.EGP)

/**
 * Strictly parses a positive decimal with at most 2 fractional digits into hundredths
 * (EGP minor units or percentage basis points) without silent rounding.
 */
internal fun parseStrictTwoDecimalPositiveScaled(raw: String): Long? =
    parseMoneyMinor(raw, Currency.EGP)?.takeIf { it > 0L }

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

internal fun pow10(exp: Int): Long {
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
