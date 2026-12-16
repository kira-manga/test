package com.ukkera.pos.catalog

import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Quantity

/**
 * Named release-1 weighing-scale protocols (#203 / #301 / #41):
 * - [EAN13_EMBEDDED_WEIGHT_LABEL] & [EAN13_EMBEDDED_PRICE_LABEL]: Standard prefix 20–29 supermarket labels.
 * - [SERIAL_CAS_CONTINUOUS]: RS-232 / USB-Serial CAS ASCII continuous/poll weight protocol.
 * - [SERIAL_TOLEDO_SICS]: RS-232 / USB-Serial Mettler-Toledo MT-SICS ASCII continuous/poll weight protocol.
 *
 * All weight conversions use exact integer arithmetic (zero floating-point drift) producing canonical
 * 6-decimal kilogram [Quantity] values, and fail closed on motion/unstable, overload, underload,
 * non-positive sale weight, or malformed frames.
 */
public enum class ScaleProtocolV1 {
    EAN13_EMBEDDED_WEIGHT_LABEL,
    EAN13_EMBEDDED_PRICE_LABEL,
    SERIAL_CAS_CONTINUOUS,
    SERIAL_TOLEDO_SICS,
}

public enum class ScaleWeightUnitV1 {
    KILOGRAM,
    GRAM,
    POUND,
    OUNCE,
}

public enum class ScaleStabilityV1 {
    STABLE,
    UNSTABLE_MOTION,
    OVERLOAD,
    UNDERLOAD,
}

public enum class ScaleWeightModeV1 {
    NET,
    GROSS,
}

public data class ScaleReadingV1(
    public val protocol: ScaleProtocolV1,
    public val stability: ScaleStabilityV1,
    public val mode: ScaleWeightModeV1,
    public val unit: ScaleWeightUnitV1,
    public val rawWeightMicroUnits: Long,
    public val canonicalKgQuantity: Quantity,
    public val rawFrameText: String,
)

public enum class ScaleDecodeFailureV1 {
    EMPTY_FRAME,
    FRAME_TOO_LONG,
    INVALID_UTF8,
    MALFORMED_FRAME,
    UNSTABLE_WEIGHT,
    OVERLOAD,
    UNDERLOAD,
    SCALE_NOT_EXECUTABLE,
    NON_POSITIVE_SALE_WEIGHT,
    UNSUPPORTED_UNIT,
}

public sealed interface ScaleDecodeResultV1 {
    public data class StableWeight(public val reading: ScaleReadingV1) : ScaleDecodeResultV1
    public data class Rejected(public val reason: ScaleDecodeFailureV1, public val detail: String) : ScaleDecodeResultV1
}

/**
 * RS-232 / USB-Serial CAS ASCII scale protocol parser (#203 / #301).
 *
 * Standard CAS 18-byte ASCII frame format:
 * `<STATUS>,<MODE>,<SIGN><VALUE><UNIT>\r\n`
 * - STATUS: `ST` (stable), `US` (unstable/motion), `OL` (overload)
 * - MODE: `GS` (gross), `NT` (net)
 * - SIGN: `+` or `-` (or space treated as `+`)
 * - VALUE: decimal weight (spaces allowed between sign and digits)
 * - UNIT: `kg`, `g`, `lb`, `oz` (case-insensitive, spaces trimmed)
 *
 * Example: `ST,GS,+  1.250kg\r\n` or `ST,NT,+ 250.0 g\r\n`
 */
public object CasSerialScaleProtocolV1 {
    public const val MAX_FRAME_BYTES: Int = 64
    public const val POLL_WEIGHT_COMMAND: String = "W"

    public fun parseFrame(
        rawBytes: ByteArray,
        kilogramUnitId: DomainId,
        requirePositiveSaleWeight: Boolean = true,
    ): ScaleDecodeResultV1 {
        val text = decodeCleanFrameText(rawBytes, MAX_FRAME_BYTES)
            ?: return classifyRawFailure(rawBytes, MAX_FRAME_BYTES)
        val parts = text.split(',')
        if (parts.size != 3) {
            return ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.MALFORMED_FRAME,
                "CAS frame must contain exactly 3 comma-separated fields",
            )
        }
        val statusToken = parts[0].trim().uppercase()
        val modeToken = parts[1].trim().uppercase()
        val measurementToken = parts[2].trim()

        val stability = when (statusToken) {
            "ST" -> ScaleStabilityV1.STABLE
            "US" -> return ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.UNSTABLE_WEIGHT,
                "CAS scale reports unstable/motion reading (US)",
            )
            "OL" -> return ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.OVERLOAD,
                "CAS scale reports overload (OL)",
            )
            else -> return ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.MALFORMED_FRAME,
                "Unknown CAS status token '$statusToken'",
            )
        }
        val mode = when (modeToken) {
            "GS" -> ScaleWeightModeV1.GROSS
            "NT" -> ScaleWeightModeV1.NET
            else -> return ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.MALFORMED_FRAME,
                "Unknown CAS weight mode '$modeToken'",
            )
        }
        return parseSignedMeasurement(
            protocol = ScaleProtocolV1.SERIAL_CAS_CONTINUOUS,
            stability = stability,
            mode = mode,
            measurementToken = measurementToken,
            rawFrameText = text,
            kilogramUnitId = kilogramUnitId,
            requirePositiveSaleWeight = requirePositiveSaleWeight,
        )
    }
}

/**
 * RS-232 / USB-Serial Mettler-Toledo MT-SICS ASCII scale protocol parser (#203 / #301).
 *
 * Standard MT-SICS response frames:
 * - `S S     1.250 kg\r\n` (stable net weight)
 * - `S D     1.250 kg\r\n` (dynamic/unstable weight -> rejected fail-closed)
 * - `S +\r\n` (overload -> rejected fail-closed)
 * - `S -\r\n` (underload -> rejected fail-closed)
 * - `S I\r\n` / `S L\r\n` (not executable / syntax error -> rejected fail-closed)
 */
public object ToledoSicsScaleProtocolV1 {
    public const val MAX_FRAME_BYTES: Int = 64
    public const val POLL_STABLE_COMMAND: String = "S\r\n"
    public const val POLL_IMMEDIATE_COMMAND: String = "SI\r\n"
    public const val ZERO_COMMAND: String = "Z\r\n"
    public const val TARE_COMMAND: String = "T\r\n"

    public fun parseFrame(
        rawBytes: ByteArray,
        kilogramUnitId: DomainId,
        requirePositiveSaleWeight: Boolean = true,
    ): ScaleDecodeResultV1 {
        val text = decodeCleanFrameText(rawBytes, MAX_FRAME_BYTES)
            ?: return classifyRawFailure(rawBytes, MAX_FRAME_BYTES)
        val tokens = text.split(' ').filter { it.isNotEmpty() }
        if (tokens.size < 2 || (tokens[0] != "S" && tokens[0] != "SI")) {
            return ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.MALFORMED_FRAME,
                "MT-SICS frame must begin with command echo 'S' or 'SI'",
            )
        }
        return when (tokens[1]) {
            "+" -> ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.OVERLOAD,
                "MT-SICS scale reports overload (S +)",
            )
            "-" -> ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.UNDERLOAD,
                "MT-SICS scale reports underload (S -)",
            )
            "I", "L" -> ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE,
                "MT-SICS scale command not executable (${tokens[0]} ${tokens[1]})",
            )
            "D" -> ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.UNSTABLE_WEIGHT,
                "MT-SICS scale reports dynamic/unstable weight (${tokens[0]} D)",
            )
            "S" -> {
                if (tokens.size != 4) {
                    return ScaleDecodeResultV1.Rejected(
                        ScaleDecodeFailureV1.MALFORMED_FRAME,
                        "MT-SICS stable frame must be 'S S <value> <unit>'",
                    )
                }
                parseSignedMeasurement(
                    protocol = ScaleProtocolV1.SERIAL_TOLEDO_SICS,
                    stability = ScaleStabilityV1.STABLE,
                    mode = ScaleWeightModeV1.NET,
                    measurementToken = "${tokens[2]} ${tokens[3]}",
                    rawFrameText = text,
                    kilogramUnitId = kilogramUnitId,
                    requirePositiveSaleWeight = requirePositiveSaleWeight,
                )
            }
            else -> ScaleDecodeResultV1.Rejected(
                ScaleDecodeFailureV1.MALFORMED_FRAME,
                "Unknown MT-SICS status token '${tokens[1]}'",
            )
        }
    }
}

/**
 * Standard supermarket EAN-13/GS1 embedded-weight and embedded-price label rule builders (#203 / #301).
 *
 * Uses explicit company-scoped [WeightedBarcodeFormatRule] definitions in prefix range `20`–`29`
 * (never guessing unregistered prefixes) and resolves through [CatalogWeightedBarcodes.resolve].
 */
public object StandardEan13ScaleLabelRulesV1 {
    public val STANDARD_PREFIXES: Set<String> = (20..29).map { it.toString() }.toSet()

    /**
     * Standard 13-digit supermarket embedded-weight label:
     * `PP IIIII WWWWW C` (2-digit prefix in `20..29`, 5-digit PLU/item code preserving leading zeros,
     * 5-digit weight in grams -> 3-decimal kg when `weightUnitId` is kg with `payloadScale = 3`,
     * or integer grams with `payloadScale = 0`, followed by EAN-13 check digit `C`).
     */
    public fun embeddedWeightRule(
        ruleId: DomainId,
        company: CompanyScope,
        namespaceId: DomainId,
        prefixDigits: String,
        weightUnitId: DomainId,
        payloadScale: Int = 3,
        hasInternalPayloadCheckDigit: Boolean = false,
    ): WeightedBarcodeFormatRule {
        require(prefixDigits in STANDARD_PREFIXES) {
            "Standard supermarket EAN-13 scale prefix must be in 20..29, got '$prefixDigits'"
        }
        val payloadStart = if (hasInternalPayloadCheckDigit) 8 else 7
        val payloadLength = if (hasInternalPayloadCheckDigit) 4 else 5
        return WeightedBarcodeFormatRule(
            id = ruleId,
            company = company,
            namespaceId = namespaceId,
            prefixDigits = prefixDigits,
            itemCodeStart = 2,
            itemCodeLength = 5,
            payloadStart = payloadStart,
            payloadLength = payloadLength,
            payloadScale = payloadScale,
            payloadKind = if (payloadScale == 0) WeightedBarcodePayloadKind.WEIGHT_GRAMS
            else WeightedBarcodePayloadKind.WEIGHT_MILLIKILOGRAMS,
            weightUnitId = weightUnitId,
            currency = null,
            hasInternalPayloadCheckDigit = hasInternalPayloadCheckDigit,
        )
    }

    /**
     * Standard 13-digit supermarket embedded-price label:
     * `PP IIIII PPPPP C` (2-digit prefix in `20..29`, 5-digit item code, 5-digit price in minor units,
     * followed by EAN-13 check digit `C`). Always cross-checked against active company pricing.
     */
    public fun embeddedPriceRule(
        ruleId: DomainId,
        company: CompanyScope,
        namespaceId: DomainId,
        prefixDigits: String,
        currency: Currency,
        hasInternalPayloadCheckDigit: Boolean = false,
        payloadScale: Int = currency.fractionDigits,
    ): WeightedBarcodeFormatRule {
        require(prefixDigits in STANDARD_PREFIXES) {
            "Standard supermarket EAN-13 price-label prefix must be in 20..29, got '$prefixDigits'"
        }
        val payloadStart = if (hasInternalPayloadCheckDigit) 8 else 7
        val payloadLength = if (hasInternalPayloadCheckDigit) 4 else 5
        return WeightedBarcodeFormatRule(
            id = ruleId,
            company = company,
            namespaceId = namespaceId,
            prefixDigits = prefixDigits,
            itemCodeStart = 2,
            itemCodeLength = 5,
            payloadStart = payloadStart,
            payloadLength = payloadLength,
            payloadScale = payloadScale,
            payloadKind = WeightedBarcodePayloadKind.PRICE_MINOR,
            weightUnitId = null,
            currency = currency,
            hasInternalPayloadCheckDigit = hasInternalPayloadCheckDigit,
        )
    }
}

private fun stripSingleTrailingLineTerminator(raw: String): String = when {
    raw.endsWith("\r\n") -> raw.substring(0, raw.length - 2)
    raw.endsWith("\n") || raw.endsWith("\r") -> raw.substring(0, raw.length - 1)
    else -> raw
}

private fun decodeCleanFrameText(rawBytes: ByteArray, maxBytes: Int): String? {
    if (rawBytes.isEmpty() || rawBytes.size > maxBytes) return null
    val raw = try {
        rawBytes.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        return null
    }
    val singleLine = stripSingleTrailingLineTerminator(raw)
    // Fail closed on any interior control character (\r, \n, \t, C0/DEL/C1) to prevent split multi-line frames.
    if (singleLine.any { it.code < 0x20 || it.code == 0x7F || it.code in 0x80..0x9F }) return null
    val trimmed = singleLine.trim(' ')
    return trimmed.ifEmpty { null }
}

private fun classifyRawFailure(rawBytes: ByteArray, maxBytes: Int): ScaleDecodeResultV1.Rejected {
    if (rawBytes.isEmpty()) {
        return ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.EMPTY_FRAME, "Empty scale frame")
    }
    if (rawBytes.size > maxBytes) {
        return ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.FRAME_TOO_LONG,
            "Scale frame size ${rawBytes.size} exceeds max $maxBytes bytes",
        )
    }
    return try {
        val singleLine = stripSingleTrailingLineTerminator(rawBytes.decodeToString(throwOnInvalidSequence = true))
        if (singleLine.any { it.code < 0x20 || it.code == 0x7F || it.code in 0x80..0x9F }) {
            ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.MALFORMED_FRAME, "Scale frame contains embedded control character")
        } else if (singleLine.trim(' ').isEmpty()) {
            ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.EMPTY_FRAME, "Whitespace-only scale frame")
        } else {
            ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.MALFORMED_FRAME, "Malformed scale frame")
        }
    } catch (_: CharacterCodingException) {
        ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.INVALID_UTF8, "Scale frame contains invalid UTF-8 bytes")
    }
}

private fun parseSignedMeasurement(
    protocol: ScaleProtocolV1,
    stability: ScaleStabilityV1,
    mode: ScaleWeightModeV1,
    measurementToken: String,
    rawFrameText: String,
    kilogramUnitId: DomainId,
    requirePositiveSaleWeight: Boolean,
): ScaleDecodeResultV1 {
    var s = measurementToken.trim()
    if (s.isEmpty()) {
        return ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.MALFORMED_FRAME, "Missing weight value")
    }
    val negative = when (s[0]) {
        '-' -> { s = s.substring(1).trim(); true }
        '+' -> { s = s.substring(1).trim(); false }
        else -> false
    }
    // Split numeric prefix from alphabetic unit suffix
    var numEnd = 0
    while (numEnd < s.length && (s[numEnd] in '0'..'9' || s[numEnd] == '.')) {
        numEnd++
    }
    val numericPart = s.substring(0, numEnd)
    val unitPart = s.substring(numEnd).trim().lowercase()
    if (numericPart.isEmpty() || numericPart.count { it == '.' } > 1 || numericPart == ".") {
        return ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.MALFORMED_FRAME,
            "Invalid numeric weight '$numericPart'",
        )
    }
    val unit = when (unitPart) {
        "kg" -> ScaleWeightUnitV1.KILOGRAM
        "g" -> ScaleWeightUnitV1.GRAM
        "lb", "lbs" -> ScaleWeightUnitV1.POUND
        "oz" -> ScaleWeightUnitV1.OUNCE
        else -> return ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.UNSUPPORTED_UNIT,
            "Unsupported scale unit '$unitPart'",
        )
    }
    val microUnits = parseToMicroUnits(numericPart)
        ?: return ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.MALFORMED_FRAME,
            "Weight '$numericPart' exceeds supported precision or range",
        )
    val signedMicroUnits = if (negative) -microUnits else microUnits
    if (signedMicroUnits < 0L) {
        return ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.UNDERLOAD,
            "Scale reported negative weight ($rawFrameText)",
        )
    }
    if (requirePositiveSaleWeight && signedMicroUnits == 0L) {
        return ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.NON_POSITIVE_SALE_WEIGHT,
            "Scale reported zero weight for sale",
        )
    }
    val canonicalMicroKg = convertToMicroKilograms(signedMicroUnits, unit)
        ?: return ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.OVERLOAD,
            "Converted weight exceeds bounded kilogram range",
        )
    if (requirePositiveSaleWeight && canonicalMicroKg <= 0L) {
        return ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.NON_POSITIVE_SALE_WEIGHT,
            "Converted kilogram weight rounds to zero",
        )
    }
    val kgQuantity = Quantity(kilogramUnitId, canonicalMicroKg, 6)
    return ScaleDecodeResultV1.StableWeight(
        ScaleReadingV1(
            protocol = protocol,
            stability = stability,
            mode = mode,
            unit = unit,
            rawWeightMicroUnits = signedMicroUnits,
            canonicalKgQuantity = kgQuantity,
            rawFrameText = rawFrameText,
        ),
    )
}

/** Parses an unsigned decimal string (up to 6 fractional digits) into exact 10^-6 micro-units. */
private fun parseToMicroUnits(numeric: String): Long? {
    val dot = numeric.indexOf('.')
    val wholeText = if (dot < 0) numeric else numeric.substring(0, dot).ifEmpty { "0" }
    val fracText = if (dot < 0) "" else numeric.substring(dot + 1)
    if (fracText.length > 6) return null
    val whole = wholeText.toLongOrNull() ?: return null
    if (whole > 1_000_000L) return null
    val fracPadded = fracText.padEnd(6, '0')
    val frac = fracPadded.toLongOrNull() ?: return null
    return whole * 1_000_000L + frac
}

/**
 * Exact integer conversion from micro-units of [unit] to micro-kilograms (10^-6 kg), half-up.
 * - kg: 1 : 1
 * - g:  1 / 1,000
 * - lb: 0.45359237 kg (exact international avoirdupois pound)
 * - oz: 0.028349523125 kg (1/16 lb)
 */
private fun convertToMicroKilograms(microUnits: Long, unit: ScaleWeightUnitV1): Long? {
    if (microUnits < 0L) return null
    return when (unit) {
        ScaleWeightUnitV1.KILOGRAM -> microUnits
        ScaleWeightUnitV1.GRAM -> (microUnits + 500L) / 1_000L
        ScaleWeightUnitV1.POUND -> {
            // microUnits * 45_359_237 / 100_000_000 (split to prevent Long overflow)
            val whole = microUnits / 1_000_000L
            val rem = microUnits % 1_000_000L
            val part1 = whole * 453_592L // exact 453592.37 per whole lb
            val frac1 = whole * 37L // in 10^-2 micro-kg
            val part2Num = rem * 45_359_237L + frac1 * 1_000_000L
            part1 + (part2Num + 50_000_000L) / 100_000_000L
        }
        ScaleWeightUnitV1.OUNCE -> {
            // 1 oz = 1/16 lb = 28,349.523125 micro-kg per oz = 226,796,185 / 8,000 micro-kg per oz.
            // Exact half-up scaling: multiply numerator & denominator by 8 (max <= 4.41e15 << Long.MAX_VALUE).
            val whole = microUnits / 1_000_000L
            val rem = microUnits % 1_000_000L
            val part1 = whole * 28_349L
            val frac1 = whole * 523_125L // in 10^-6 micro-kg
            val part2Num = rem * 226_796_185L + frac1 * 8_000L
            part1 + (part2Num + 4_000_000_000L) / 8_000_000_000L
        }
    }
}
