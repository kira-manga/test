package com.ukkera.pos.app.peripherals

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.posLocalText
import com.ukkera.pos.catalog.CatalogWeightedBarcodes
import com.ukkera.pos.catalog.HidKeyboardWedgeDecoderV1
import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerDecodeFailureV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.catalog.ScannerFramingConfigV1
import com.ukkera.pos.catalog.ScannerKeystrokeEventV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.catalog.StandardEan13ScaleLabelRulesV1
import com.ukkera.pos.types.Barcode
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Quantity

/**
 * Decoded barcode or EAN-13/GS1 supermarket scale label from HID wedge or serial scanner input (#731).
 *
 * Strictly preserves leading zeros on both raw barcodes and 5-digit scale PLU item codes,
 * verifies EAN-13 check digits (and optional internal payload check digits), and fails closed
 * on malformed frames or zero payloads.
 */
sealed interface LocalDecodedScanV1 {
    /** Plain barcode scan (e.g. EAN-13, UPC-A, Code-128) with leading zeros preserved verbatim. */
    data class StandardBarcode(val barcode: Barcode) : LocalDecodedScanV1

    /**
     * EAN-13 prefix `20..29` embedded-weight scale label (`PP IIIII WWWWW C` or internal check digit).
     * [itemCode] preserves leading zeros verbatim; [weightKg] is canonical 6-decimal kilograms.
     */
    data class ScaleEmbeddedWeight(
        val rawBarcode: Barcode,
        val prefixDigits: String,
        val itemCode: String,
        val weightGrams: Long,
        val weightKg: Quantity,
    ) : LocalDecodedScanV1

    /**
     * EAN-13 prefix `20..29` embedded-price scale label (`PP IIIII PPPPP C` or internal check digit).
     * [itemCode] preserves leading zeros verbatim; [priceMinor] is exact integer minor currency units
     * (must still be cross-checked against active company catalog pricing at Master commit time).
     */
    data class ScaleEmbeddedPrice(
        val rawBarcode: Barcode,
        val prefixDigits: String,
        val itemCode: String,
        val priceMinor: Long,
    ) : LocalDecodedScanV1

    /** Fail-closed decode rejection with diagnostic code and localized user-facing detail. */
    data class Rejected(
        val code: String,
        val detail: String,
        val localizedDetail: LocalText = localizedScanFailureMessage(code),
    ) : LocalDecodedScanV1 {
        fun localizedMessage(language: AppLanguage): String = language.text(localizedDetail)
    }
}

/**
 * Reusable scanner + EAN-13 `20..29` scale label coordinator for Checkout, Catalog, Receiving,
 * Inventory, and the Peripherals Hardware Test screen (#731, #203, #301).
 */
class LocalScanInputCoordinatorV1(
    private var stationConfig: LocalPeripheralStationConfig = LocalPeripheralStationConfig(),
    private val kilogramUnitId: DomainId = DEFAULT_KILOGRAM_UNIT_ID,
) {
    private var wedgeDecoder: HidKeyboardWedgeDecoderV1 = buildWedgeDecoder(stationConfig)

    fun updateConfig(config: LocalPeripheralStationConfig) {
        if (config != stationConfig) {
            stationConfig = config
            wedgeDecoder = buildWedgeDecoder(config)
        }
    }

    fun resetWedgeBuffer() {
        wedgeDecoder.reset()
    }

    /**
     * Feeds a single HID keyboard-wedge keystroke. Returns `null` while accumulating characters,
     * or a terminal [LocalDecodedScanV1] when the configured terminator completes the burst.
     */
    fun onHidKeystroke(char: Char, timestampMillis: Long): LocalDecodedScanV1? {
        val normalizedChar = normalizeDigitChar(char)
        val result = wedgeDecoder.onKeystroke(ScannerKeystrokeEventV1(normalizedChar, timestampMillis))
            ?: return null
        return interpretScannerResult(result)
    }

    /**
     * Decodes a submitted barcode or scale-label string (e.g. from a search/scan field on Enter)
     * honoring the station's configured scanner prefix/suffix framing and EAN-13 `20..29` scale rule.
     */
    fun decodeSubmittedInput(rawInput: String): LocalDecodedScanV1 {
        val normalized = normalizeArabicIndicDigits(rawInput)
        val trimmed = normalized.trimEnd('\r', '\n', '\t')
        if (trimmed.isEmpty()) {
            val localized = posLocalText(
                Res.string.pos_w19_shared_scan_empty_en,
                Res.string.pos_w19_shared_scan_empty_ar,
            )
            return LocalDecodedScanV1.Rejected("EMPTY_FRAME", localized.english, localized)
        }
        val framing = stationConfig.toScannerFramingConfig().copy(
            protocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
            enforceBurstTiming = false,
        )
        val singleShot = HidKeyboardWedgeDecoderV1(framing)
        val events = buildList(trimmed.length + 2) {
            trimmed.forEachIndexed { idx, ch ->
                add(ScannerKeystrokeEventV1(ch, idx.toLong() + 1L))
            }
            when (framing.terminator) {
                com.ukkera.pos.catalog.ScannerLineTerminatorV1.CR ->
                    add(ScannerKeystrokeEventV1('\r', trimmed.length + 2L))
                com.ukkera.pos.catalog.ScannerLineTerminatorV1.LF,
                com.ukkera.pos.catalog.ScannerLineTerminatorV1.CR_OR_LF ->
                    add(ScannerKeystrokeEventV1('\n', trimmed.length + 2L))
                com.ukkera.pos.catalog.ScannerLineTerminatorV1.CRLF -> {
                    add(ScannerKeystrokeEventV1('\r', trimmed.length + 2L))
                    add(ScannerKeystrokeEventV1('\n', trimmed.length + 3L))
                }
                com.ukkera.pos.catalog.ScannerLineTerminatorV1.TAB ->
                    add(ScannerKeystrokeEventV1('\t', trimmed.length + 2L))
            }
        }
        return interpretScannerResult(singleShot.decodeBurst(events))
    }

    /** Interprets a completed [ScannerDecodeResultV1] (HID wedge or Serial ASCII) into a barcode or scale label. */
    fun interpretScannerResult(result: ScannerDecodeResultV1): LocalDecodedScanV1 = when (result) {
        is ScannerDecodeResultV1.Rejected -> {
            val localized = localizedScannerDecodeFailure(result.reason)
            LocalDecodedScanV1.Rejected(result.reason.name, localized.english, localized)
        }
        is ScannerDecodeResultV1.Decoded -> interpretBarcode(result.barcode)
    }

    /**
     * Classifies an already-extracted [Barcode]: if scale labels are enabled and the barcode is a
     * 13-digit numeric code matching the station's configured prefix in `20..29`, strictly validates
     * its EAN-13 check digit (and optional internal payload check digit) and extracts exact PLU + weight/price.
     */
    fun interpretBarcode(barcode: Barcode): LocalDecodedScanV1 {
        val text = barcode.original
        val scaleEnabled = stationConfig.scaleEnabled
        val protocol = stationConfig.scaleProtocol
        val isEan13ScaleProtocol = protocol == ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL ||
            protocol == ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL

        if (scaleEnabled && isEan13ScaleProtocol &&
            text.length == 13 &&
            text.all { it in '0'..'9' } &&
            stationConfig.scaleLabelPrefix in StandardEan13ScaleLabelRulesV1.STANDARD_PREFIXES &&
            text.startsWith(stationConfig.scaleLabelPrefix)
        ) {
            val isolatedBarcode = BilingualRtlFormatting.isolateCode(barcode.original)
            if (!isValidEan13CheckDigit(text)) {
                val localized = posLocalText(
                    Res.string.pos_w19_shared_scan_invalid_ean13_en,
                    Res.string.pos_w19_shared_scan_invalid_ean13_ar,
                    isolatedBarcode,
                )
                return LocalDecodedScanV1.Rejected(
                    "INVALID_EAN13_CHECK_DIGIT",
                    localized.english,
                    localized,
                )
            }
            val itemCode = text.substring(2, 7)
            val payloadStart = if (stationConfig.scaleLabelHasInternalCheckDigit) 8 else 7
            val payloadLength = if (stationConfig.scaleLabelHasInternalCheckDigit) 4 else 5
            val payloadDigits = text.substring(payloadStart, payloadStart + payloadLength)
            if (stationConfig.scaleLabelHasInternalCheckDigit) {
                val expectedInternal = CatalogWeightedBarcodes.computeInternalCheckDigit(payloadDigits)
                val actualInternal = text[7] - '0'
                if (actualInternal != expectedInternal) {
                    val localized = posLocalText(
                        Res.string.pos_w19_shared_scan_invalid_internal_check_en,
                        Res.string.pos_w19_shared_scan_invalid_internal_check_ar,
                        isolatedBarcode,
                    )
                    return LocalDecodedScanV1.Rejected(
                        "INVALID_INTERNAL_CHECK_DIGIT",
                        localized.english,
                        localized,
                    )
                }
            }
            val payloadLong = payloadDigits.toLongOrNull() ?: 0L
            if (payloadLong <= 0L) {
                val localized = posLocalText(
                    Res.string.pos_w19_shared_scan_zero_scale_payload_en,
                    Res.string.pos_w19_shared_scan_zero_scale_payload_ar,
                    isolatedBarcode,
                )
                return LocalDecodedScanV1.Rejected(
                    "ZERO_SCALE_PAYLOAD",
                    localized.english,
                    localized,
                )
            }
            return when (protocol) {
                ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL -> {
                    // 5-digit grams -> micro-kilograms (1 g = 1,000 micro-kg = 0.001000 kg)
                    val microKg = payloadLong * 1_000L
                    LocalDecodedScanV1.ScaleEmbeddedWeight(
                        rawBarcode = barcode,
                        prefixDigits = stationConfig.scaleLabelPrefix,
                        itemCode = itemCode,
                        weightGrams = payloadLong,
                        weightKg = Quantity(kilogramUnitId, microKg, 6),
                    )
                }
                ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL -> LocalDecodedScanV1.ScaleEmbeddedPrice(
                    rawBarcode = barcode,
                    prefixDigits = stationConfig.scaleLabelPrefix,
                    itemCode = itemCode,
                    priceMinor = payloadLong,
                )
                ScaleProtocolV1.SERIAL_CAS_CONTINUOUS,
                ScaleProtocolV1.SERIAL_TOLEDO_SICS -> LocalDecodedScanV1.StandardBarcode(barcode)
            }
        }
        return LocalDecodedScanV1.StandardBarcode(barcode)
    }

    companion object {
        val DEFAULT_KILOGRAM_UNIT_ID: DomainId = DomainId("00000000-0000-4000-8000-000000000001")

        private fun buildWedgeDecoder(config: LocalPeripheralStationConfig): HidKeyboardWedgeDecoderV1 =
            HidKeyboardWedgeDecoderV1(
                ScannerFramingConfigV1(
                    protocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
                    prefix = config.scannerPrefix,
                    suffix = config.scannerSuffix,
                    terminator = config.scannerTerminator,
                    maxPayloadLength = 128,
                    maxInterKeystrokeMillis = config.scannerMaxInterKeystrokeMillis.coerceIn(1L, 5_000L),
                    enforceBurstTiming = config.scannerEnforceBurstTiming,
                ),
            )

        /** Computes the standard GS1 EAN-13 check digit for a 12-digit numeric prefix. */
        fun computeEan13CheckDigit(first12Digits: String): Int {
            require(first12Digits.length == 12 && first12Digits.all { it in '0'..'9' }) {
                "EAN-13 check digit requires exactly 12 ASCII digits"
            }
            var sum = 0
            for (i in 0 until 12) {
                val digit = first12Digits[i] - '0'
                sum += if (i % 2 == 0) digit else digit * 3
            }
            return (10 - (sum % 10)) % 10
        }

        fun isValidEan13CheckDigit(ean13: String): Boolean {
            if (ean13.length != 13 || !ean13.all { it in '0'..'9' }) return false
            return (ean13[12] - '0') == computeEan13CheckDigit(ean13.substring(0, 12))
        }

        fun normalizeArabicIndicDigits(raw: String): String = buildString(raw.length) {
            for (ch in raw) append(normalizeDigitChar(ch))
        }

        private fun normalizeDigitChar(ch: Char): Char = when (ch) {
            in '\u0660'..'\u0669' -> ('0'.code + (ch.code - '\u0660'.code)).toChar()
            in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - '\u06F0'.code)).toChar()
            '\u066B' -> '.' // Arabic decimal separator (٫)
            else -> ch
        }
    }
}

private fun localizedScannerDecodeFailure(reason: ScannerDecodeFailureV1): LocalText = when (reason) {
    ScannerDecodeFailureV1.EMPTY_FRAME -> posLocalText(
        Res.string.pos_w19_shared_scan_empty_en,
        Res.string.pos_w19_shared_scan_empty_ar,
    )
    ScannerDecodeFailureV1.FRAME_TOO_LONG -> posLocalText(
        Res.string.pos_w19_shared_scan_frame_too_long_en,
        Res.string.pos_w19_shared_scan_frame_too_long_ar,
    )
    ScannerDecodeFailureV1.MISSING_PREFIX -> posLocalText(
        Res.string.pos_w19_shared_scan_missing_prefix_en,
        Res.string.pos_w19_shared_scan_missing_prefix_ar,
    )
    ScannerDecodeFailureV1.MISSING_SUFFIX -> posLocalText(
        Res.string.pos_w19_shared_scan_missing_suffix_en,
        Res.string.pos_w19_shared_scan_missing_suffix_ar,
    )
    ScannerDecodeFailureV1.INVALID_CHARACTER -> posLocalText(
        Res.string.pos_w19_shared_scan_invalid_char_en,
        Res.string.pos_w19_shared_scan_invalid_char_ar,
    )
    ScannerDecodeFailureV1.INVALID_UTF8 -> posLocalText(
        Res.string.pos_w19_shared_scan_invalid_utf8_en,
        Res.string.pos_w19_shared_scan_invalid_utf8_ar,
    )
    ScannerDecodeFailureV1.BURST_TIMING_TOO_SLOW -> posLocalText(
        Res.string.pos_w19_shared_scan_burst_too_slow_en,
        Res.string.pos_w19_shared_scan_burst_too_slow_ar,
    )
    ScannerDecodeFailureV1.BUFFER_OVERFLOW -> posLocalText(
        Res.string.pos_w19_shared_scan_buffer_overflow_en,
        Res.string.pos_w19_shared_scan_buffer_overflow_ar,
    )
}

internal fun localizedScanFailureMessage(code: String): LocalText {
    val reason = ScannerDecodeFailureV1.entries.firstOrNull { it.name == code }
    if (reason != null) return localizedScannerDecodeFailure(reason)
    return posLocalText(
        Res.string.pos_w19_shared_scan_generic_rejected_en,
        Res.string.pos_w19_shared_scan_generic_rejected_ar,
    )
}
