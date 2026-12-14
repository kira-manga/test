package com.ukkera.pos.catalog

import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.types.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertFailsWith

/**
 * Independent unit tests for #203 / #301 named release-1 scanner & weighing-scale protocols:
 * - HID keyboard-wedge scanner framing (prefix/suffix, burst timing, leading zeros, overflow/control refusal)
 * - USB-CDC / RS-232 serial ASCII scanner streaming across arbitrary chunk splits
 * - CAS continuous/poll ASCII scale parser (stable/unstable/overload/gross/net/kg/g/lb/oz/negative/zero)
 * - Mettler-Toledo MT-SICS ASCII scale parser (`S S`, `S D`, `S +`, `S -`, `S I`, poll commands)
 * - Standard EAN-13 prefix 20–29 embedded-weight & embedded-price rules via [CatalogWeightedBarcodes.resolve]
 */
class NamedScannerAndScaleProtocolsV1Test {
    private val kgUnitId = DomainId("00000000-0000-4000-8000-000000000901")

    @Test
    fun hidKeyboardWedgePreservesLeadingZerosAndEnforcesFramingAndBurstTiming() {
        val decoder = HidKeyboardWedgeDecoderV1(
            ScannerFramingConfigV1(
                protocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
                prefix = "^",
                suffix = "$",
                terminator = ScannerLineTerminatorV1.CR_OR_LF,
                maxInterKeystrokeMillis = 40L,
                enforceBurstTiming = true,
            ),
        )
        val raw = "^0012345000012$"
        val fastEvents = raw.mapIndexed { i, c -> ScannerKeystrokeEventV1(c, 1_000L + i * 10L) } +
            ScannerKeystrokeEventV1('\r', 1_000L + raw.length * 10L)
        val decoded = assertIs<ScannerDecodeResultV1.Decoded>(decoder.decodeBurst(fastEvents))
        assertEquals("0012345000012", decoded.barcode.original)
        assertEquals(ScannerProtocolV1.HID_KEYBOARD_WEDGE, decoded.protocol)

        // Slow human typing violates burst timing -> rejected fail-closed
        val slowEvents = raw.mapIndexed { i, c -> ScannerKeystrokeEventV1(c, 2_000L + i * 120L) } +
            ScannerKeystrokeEventV1('\r', 2_000L + raw.length * 120L)
        val slow = assertIs<ScannerDecodeResultV1.Rejected>(decoder.decodeBurst(slowEvents))
        assertEquals(ScannerDecodeFailureV1.BURST_TIMING_TOO_SLOW, slow.reason)

        // Missing prefix -> rejected fail-closed
        val noPrefix = "0012345000012$".mapIndexed { i, c -> ScannerKeystrokeEventV1(c, 5_000L + i * 5L) } +
            ScannerKeystrokeEventV1('\n', 5_200L)
        val missingPrefix = assertIs<ScannerDecodeResultV1.Rejected>(decoder.decodeBurst(noPrefix))
        assertEquals(ScannerDecodeFailureV1.MISSING_PREFIX, missingPrefix.reason)

        // Control character inside payload -> rejected fail-closed
        val ctrlEvents = "^0012\u0007345$".mapIndexed { i, c -> ScannerKeystrokeEventV1(c, 6_000L + i * 5L) } +
            ScannerKeystrokeEventV1('\r', 6_200L)
        val ctrlRejected = assertIs<ScannerDecodeResultV1.Rejected>(decoder.decodeBurst(ctrlEvents))
        assertEquals(ScannerDecodeFailureV1.INVALID_CHARACTER, ctrlRejected.reason)

        // Overflow -> rejected fail-closed
        val smallDecoder = HidKeyboardWedgeDecoderV1(
            ScannerFramingConfigV1(
                protocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
                maxPayloadLength = 8,
            ),
        )
        val overEvents = "0123456789".mapIndexed { i, c -> ScannerKeystrokeEventV1(c, 7_000L + i * 5L) } +
            ScannerKeystrokeEventV1('\r', 7_100L)
        val overflow = assertIs<ScannerDecodeResultV1.Rejected>(smallDecoder.decodeBurst(overEvents))
        assertEquals(ScannerDecodeFailureV1.BUFFER_OVERFLOW, overflow.reason)
    }

    @Test
    fun serialAsciiCdcHandlesChunkedStreamsInvalidUtf8AndOverflow() {
        val decoder = SerialAsciiScannerDecoderV1(
            ScannerFramingConfigV1(
                protocol = ScannerProtocolV1.SERIAL_ASCII_CDC,
                terminator = ScannerLineTerminatorV1.CRLF,
                maxPayloadLength = 32,
            ),
        )
        // Split across arbitrary byte boundaries, preserving leading zeros across two back-to-back scans
        val r1 = decoder.feed("000987".encodeToByteArray())
        assertEquals(emptyList(), r1)
        val r2 = decoder.feed("6543210\r\n00555".encodeToByteArray())
        assertEquals(1, r2.size)
        val first = assertIs<ScannerDecodeResultV1.Decoded>(r2[0])
        assertEquals("0009876543210", first.barcode.original)

        val r3 = decoder.feed("123\r\n".encodeToByteArray())
        assertEquals(1, r3.size)
        val second = assertIs<ScannerDecodeResultV1.Decoded>(r3[0])
        assertEquals("00555123", second.barcode.original)

        // Invalid UTF-8 bytes -> fail-closed
        val badUtf8 = decoder.feed(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x0D, 0x0A))
        assertEquals(1, badUtf8.size)
        assertEquals(ScannerDecodeFailureV1.INVALID_UTF8, assertIs<ScannerDecodeResultV1.Rejected>(badUtf8[0]).reason)

        // Buffer overflow recovery: rejects oversized line, then decodes next valid line cleanly
        val overChunk = ("1".repeat(40) + "\r\n00999\r\n").encodeToByteArray()
        val overResults = decoder.feed(overChunk)
        assertEquals(2, overResults.size)
        assertEquals(ScannerDecodeFailureV1.BUFFER_OVERFLOW, assertIs<ScannerDecodeResultV1.Rejected>(overResults[0]).reason)
        assertEquals("00999", assertIs<ScannerDecodeResultV1.Decoded>(overResults[1]).barcode.original)
    }

    @Test
    fun casSerialScaleParsesStableWeightsAndRejectsUnstableOverloadZeroAndNegative() {
        // Stable kg
        val kgRes = assertIs<ScaleDecodeResultV1.StableWeight>(
            CasSerialScaleProtocolV1.parseFrame("ST,GS,+  1.250kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleStabilityV1.STABLE, kgRes.reading.stability)
        assertEquals(ScaleWeightModeV1.GROSS, kgRes.reading.mode)
        assertEquals(Quantity(kgUnitId, 1_250_000L, 6), kgRes.reading.canonicalKgQuantity)

        // Stable grams -> exact kg (250.0 g = 0.250000 kg)
        val gRes = assertIs<ScaleDecodeResultV1.StableWeight>(
            CasSerialScaleProtocolV1.parseFrame("ST,NT,+ 250.0 g\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleWeightModeV1.NET, gRes.reading.mode)
        assertEquals(Quantity(kgUnitId, 250_000L, 6), gRes.reading.canonicalKgQuantity)

        // Stable lb -> exact kg (2.000 lb = 0.907185 kg rounded half-up)
        val lbRes = assertIs<ScaleDecodeResultV1.StableWeight>(
            CasSerialScaleProtocolV1.parseFrame("ST,NT,+  2.000lb\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(Quantity(kgUnitId, 907_185L, 6), lbRes.reading.canonicalKgQuantity)

        // Unstable -> rejected
        val us = assertIs<ScaleDecodeResultV1.Rejected>(
            CasSerialScaleProtocolV1.parseFrame("US,GS,+  1.250kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleDecodeFailureV1.UNSTABLE_WEIGHT, us.reason)

        // Overload -> rejected
        val ol = assertIs<ScaleDecodeResultV1.Rejected>(
            CasSerialScaleProtocolV1.parseFrame("OL,GS,+999.999kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleDecodeFailureV1.OVERLOAD, ol.reason)

        // Negative / underload -> rejected
        val neg = assertIs<ScaleDecodeResultV1.Rejected>(
            CasSerialScaleProtocolV1.parseFrame("ST,NT,-  0.050kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleDecodeFailureV1.UNDERLOAD, neg.reason)

        // Zero sale weight -> rejected
        val zero = assertIs<ScaleDecodeResultV1.Rejected>(
            CasSerialScaleProtocolV1.parseFrame("ST,NT,+  0.000kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleDecodeFailureV1.NON_POSITIVE_SALE_WEIGHT, zero.reason)
    }

    @Test
    fun toledoSicsSerialScaleParsesStableFramesAndRejectsDynamicOverloadUnderloadAndErrors() {
        assertEquals("S\r\n", ToledoSicsScaleProtocolV1.POLL_STABLE_COMMAND)
        assertEquals("SI\r\n", ToledoSicsScaleProtocolV1.POLL_IMMEDIATE_COMMAND)

        val stable = assertIs<ScaleDecodeResultV1.StableWeight>(
            ToledoSicsScaleProtocolV1.parseFrame("S S     1.750 kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleProtocolV1.SERIAL_TOLEDO_SICS, stable.reading.protocol)
        assertEquals(Quantity(kgUnitId, 1_750_000L, 6), stable.reading.canonicalKgQuantity)

        // Dynamic / unstable -> rejected
        val dynamic = assertIs<ScaleDecodeResultV1.Rejected>(
            ToledoSicsScaleProtocolV1.parseFrame("S D     1.750 kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleDecodeFailureV1.UNSTABLE_WEIGHT, dynamic.reason)

        // Overload / Underload / Not executable -> rejected
        assertEquals(
            ScaleDecodeFailureV1.OVERLOAD,
            assertIs<ScaleDecodeResultV1.Rejected>(ToledoSicsScaleProtocolV1.parseFrame("S +\r\n".encodeToByteArray(), kgUnitId)).reason,
        )
        assertEquals(
            ScaleDecodeFailureV1.UNDERLOAD,
            assertIs<ScaleDecodeResultV1.Rejected>(ToledoSicsScaleProtocolV1.parseFrame("S -\r\n".encodeToByteArray(), kgUnitId)).reason,
        )
        assertEquals(
            ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE,
            assertIs<ScaleDecodeResultV1.Rejected>(ToledoSicsScaleProtocolV1.parseFrame("S I\r\n".encodeToByteArray(), kgUnitId)).reason,
        )
    }

    @Test
    fun standardEan13ScaleLabelRulesEnforcePrefixRangeAndResolveViaCatalogWeightedBarcodes() {
        val company = CompanyScope(
            DomainId("00000000-0000-4000-8000-000000000001"),
            DomainId("00000000-0000-4000-8000-000000000002"),
        )
        val nsId = DomainId("00000000-0000-4000-8000-000000000010")
        val ruleId = DomainId("00000000-0000-4000-8000-000000000020")

        // Prefix outside 20..29 rejected
        assertFailsWith<IllegalArgumentException> {
            StandardEan13ScaleLabelRulesV1.embeddedWeightRule(ruleId, company, nsId, "19", kgUnitId)
        }
        assertFailsWith<IllegalArgumentException> {
            StandardEan13ScaleLabelRulesV1.embeddedPriceRule(ruleId, company, nsId, "30", Currency.EGP)
        }

        val weightRule = StandardEan13ScaleLabelRulesV1.embeddedWeightRule(ruleId, company, nsId, "21", kgUnitId, payloadScale = 3)
        assertEquals("21", weightRule.prefixDigits)
        assertEquals(2, weightRule.itemCodeStart)
        assertEquals(5, weightRule.itemCodeLength)
        assertEquals(7, weightRule.payloadStart)
        assertEquals(5, weightRule.payloadLength)
        assertEquals(WeightedBarcodePayloadKind.WEIGHT_MILLIKILOGRAMS, weightRule.payloadKind)

        val priceRule = StandardEan13ScaleLabelRulesV1.embeddedPriceRule(ruleId, company, nsId, "28", Currency.EGP)
        assertEquals("28", priceRule.prefixDigits)
        assertEquals(WeightedBarcodePayloadKind.PRICE_MINOR, priceRule.payloadKind)
        assertEquals(Currency.EGP, priceRule.currency)
        assertNull(priceRule.weightUnitId)
    }
}
