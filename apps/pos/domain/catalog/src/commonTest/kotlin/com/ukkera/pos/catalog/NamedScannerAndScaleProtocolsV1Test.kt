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

        // Strict CRLF recovery: missing LF after CR rejects the broken frame without dropping
        // the next scan's leading character or poisoning the buffer on \r\r\n.
        val crlfDecoder = HidKeyboardWedgeDecoderV1(
            ScannerFramingConfigV1(
                protocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
                terminator = ScannerLineTerminatorV1.CRLF,
            ),
        )
        val stream1 = "123\r00456\r\n".mapIndexedNotNull { i, c ->
            crlfDecoder.onKeystroke(ScannerKeystrokeEventV1(c, 8_000L + i * 5L))
        }
        assertEquals(2, stream1.size)
        assertEquals(ScannerDecodeFailureV1.INVALID_CHARACTER, assertIs<ScannerDecodeResultV1.Rejected>(stream1[0]).reason)
        assertEquals("00456", assertIs<ScannerDecodeResultV1.Decoded>(stream1[1]).barcode.original)

        val stream2 = "123\r\r\n00456\r\n".mapIndexedNotNull { i, c ->
            crlfDecoder.onKeystroke(ScannerKeystrokeEventV1(c, 9_000L + i * 5L))
        }
        assertEquals(3, stream2.size)
        assertEquals(ScannerDecodeFailureV1.INVALID_CHARACTER, assertIs<ScannerDecodeResultV1.Rejected>(stream2[0]).reason)
        assertEquals(ScannerDecodeFailureV1.EMPTY_FRAME, assertIs<ScannerDecodeResultV1.Rejected>(stream2[1]).reason)
        assertEquals("00456", assertIs<ScannerDecodeResultV1.Decoded>(stream2[2]).barcode.original)

        // Unicode C1 control char (U+0085) rejected fail-closed
        val c1Events = "0012\u008534".mapIndexed { i, c -> ScannerKeystrokeEventV1(c, 10_000L + i * 5L) } +
            ScannerKeystrokeEventV1('\r', 10_100L) + ScannerKeystrokeEventV1('\n', 10_105L)
        assertEquals(
            ScannerDecodeFailureV1.INVALID_CHARACTER,
            assertIs<ScannerDecodeResultV1.Rejected>(crlfDecoder.decodeBurst(c1Events)).reason,
        )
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

        // Unicode C1 control char (UTF-8 C2 85 = U+0085) rejected fail-closed
        val c1Results = decoder.feed("0012\u008534\r\n".encodeToByteArray())
        assertEquals(1, c1Results.size)
        assertEquals(ScannerDecodeFailureV1.INVALID_CHARACTER, assertIs<ScannerDecodeResultV1.Rejected>(c1Results[0]).reason)

        // Multi-byte UTF-8 prefix/suffix sizes are accounted in bytes so a full maxPayloadLength scan succeeds.
        val utf8Decoder = SerialAsciiScannerDecoderV1(
            ScannerFramingConfigV1(
                protocol = ScannerProtocolV1.SERIAL_ASCII_CDC,
                prefix = "«",
                suffix = "»",
                terminator = ScannerLineTerminatorV1.CRLF,
                maxPayloadLength = 8,
            ),
        )
        val utf8Framed = utf8Decoder.feed("«00123456»\r\n".encodeToByteArray())
        assertEquals(1, utf8Framed.size)
        assertEquals("00123456", assertIs<ScannerDecodeResultV1.Decoded>(utf8Framed[0]).barcode.original)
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

        // Stable oz -> exact integer half-up kg (9.646 oz = 0.27345950006375 kg -> 273,460 micro-kg;
        // 16.000 oz = 1 lb = 0.45359237 kg -> 453,592 micro-kg; 52.739 oz -> 1,495,126 micro-kg)
        val ozEdge = assertIs<ScaleDecodeResultV1.StableWeight>(
            CasSerialScaleProtocolV1.parseFrame("ST,NT,+  9.646oz\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleWeightUnitV1.OUNCE, ozEdge.reading.unit)
        assertEquals(Quantity(kgUnitId, 273_460L, 6), ozEdge.reading.canonicalKgQuantity)
        val ozPound = assertIs<ScaleDecodeResultV1.StableWeight>(
            CasSerialScaleProtocolV1.parseFrame("ST,NT,+ 16.000oz\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(Quantity(kgUnitId, 453_592L, 6), ozPound.reading.canonicalKgQuantity)
        val ozEdge2 = assertIs<ScaleDecodeResultV1.StableWeight>(
            CasSerialScaleProtocolV1.parseFrame("ST,NT,+ 52.739oz\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(Quantity(kgUnitId, 1_495_126L, 6), ozEdge2.reading.canonicalKgQuantity)

        // Embedded control characters / split multi-line frames -> rejected fail-closed as MALFORMED_FRAME
        for (malformed in listOf("ST,GS,+ 1.250\r\nkg\r\n", "ST,\nGS,+1.250 kg\r\n", "ST,GS,+1.250\tkg\r\n")) {
            assertEquals(
                ScaleDecodeFailureV1.MALFORMED_FRAME,
                assertIs<ScaleDecodeResultV1.Rejected>(
                    CasSerialScaleProtocolV1.parseFrame(malformed.encodeToByteArray(), kgUnitId),
                ).reason,
            )
        }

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
        // Embedded newline / tab inside MT-SICS frame -> rejected fail-closed as MALFORMED_FRAME
        assertEquals(
            ScaleDecodeFailureV1.MALFORMED_FRAME,
            assertIs<ScaleDecodeResultV1.Rejected>(
                ToledoSicsScaleProtocolV1.parseFrame("S S 1.250\r\n kg\r\n".encodeToByteArray(), kgUnitId),
            ).reason,
        )
    }

    private fun ean13WithCheckDigit(first12: String): String {
        require(first12.length == 12 && first12.all { it in '0'..'9' })
        var sum = 0
        for (i in 0 until 12) {
            val offsetFromRight = 11 - i
            sum += (first12[i] - '0') * if (offsetFromRight % 2 == 0) 3 else 1
        }
        val check = (10 - sum % 10) % 10
        return first12 + check.toString()
    }

    @Test
    fun standardEan13ScaleLabelRulesEnforcePrefixRangeAndResolveViaCatalogWeightedBarcodes() {
        val ean13Ns = CatalogBarcodeNamespace(cid(860), Code.exact("ean13-scale"), BarcodeFormat.EAN_13)
        val ruleWeightId = cid(861)
        val rulePriceId = cid(862)
        val rulePriceInternalCheckId = cid(863)

        // Prefix outside 20..29 rejected
        assertFailsWith<IllegalArgumentException> {
            StandardEan13ScaleLabelRulesV1.embeddedWeightRule(ruleWeightId, CF.company, ean13Ns.id, "19", CF.kg.id)
        }
        assertFailsWith<IllegalArgumentException> {
            StandardEan13ScaleLabelRulesV1.embeddedPriceRule(rulePriceId, CF.company, ean13Ns.id, "30", Currency.EGP)
        }

        val weightRule = StandardEan13ScaleLabelRulesV1.embeddedWeightRule(ruleWeightId, CF.company, ean13Ns.id, "21", CF.kg.id, payloadScale = 3)
        val priceRule = StandardEan13ScaleLabelRulesV1.embeddedPriceRule(rulePriceId, CF.company, ean13Ns.id, "28", Currency.EGP)
        val priceInternalCheckRule = StandardEan13ScaleLabelRulesV1.embeddedPriceRule(
            rulePriceInternalCheckId, CF.company, ean13Ns.id, "29", Currency.EGP, hasInternalPayloadCheckDigit = true,
        )
        assertEquals(WeightedBarcodePayloadKind.WEIGHT_MILLIKILOGRAMS, weightRule.payloadKind)
        assertEquals(WeightedBarcodePayloadKind.PRICE_MINOR, priceRule.payloadKind)
        assertNull(priceRule.weightUnitId)
        assertEquals(8, priceInternalCheckRule.payloadStart)
        assertEquals(4, priceInternalCheckRule.payloadLength)

        val product = CF.product(cid(870))
        val sku = CatalogSku(
            id = cid(871),
            revision = Revision(1),
            productId = product.id,
            key = Code.exact("00412"), // leading zeros preserved!
            baseUnitId = CF.kg.id,
            quantityScale = 3,
            capabilities = CF.retail.copy(measured = true),
        )
        val catalog = CF.valid(
            CF.definition(
                units = listOf(CF.each, CF.kg),
                products = listOf(product),
                skus = listOf(sku),
                prices = listOf(
                    CF.price(cid(872), target = CatalogPriceTarget.Sku(sku.id), amount = "320", quantity = CatalogPriceQuantityRange(Quantity(CF.kg.id, 0, 3))),
                ),
                namespaces = listOf(ean13Ns),
            ),
        )
        val rules = listOf(weightRule, priceRule, priceInternalCheckRule)

        // 1. Valid EAN-13 embedded weight (prefix 21 + item 00412 + 01250 = 1.250 kg)
        val validWeightScan = Barcode.exact(ean13WithCheckDigit("210041201250"))
        val resolvedWeight = assertIs<WeightedBarcodeResult.Resolved>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, validWeightScan, rules, CF.now),
        ).scan
        assertEquals(sku.id, resolvedWeight.skuId)
        assertEquals("00412", resolvedWeight.itemCode)
        assertEquals(Quantity(CF.kg.id, 1_250L, 3), resolvedWeight.resolvedQuantity?.baseQuantity)

        // 2. Tampered EAN-13 check digit -> rejected fail-closed
        val badCheckDigit = validWeightScan.original.dropLast(1) + (((validWeightScan.original.last() - '0') + 1) % 10)
        val badWeight = assertIs<WeightedBarcodeResult.Rejected>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, Barcode.exact(badCheckDigit), rules, CF.now),
        )
        assertEquals(WeightedBarcodeFailure.INVALID_CHECKSUM_OR_FORMAT, badWeight.reason)

        // 3. Official GS1 General Specifications §7.9.2 (4-digit) & §7.9.3 (5-digit) internal check digit vectors:
        assertEquals(9, CatalogWeightedBarcodes.computeInternalCheckDigit("2875"), "GS1 §7.9.2 4-digit vector '2875' must equal 9")
        assertEquals(7, CatalogWeightedBarcodes.computeInternalCheckDigit("14685"), "GS1 §7.9.3 5-digit vector '14685' must equal 7")
        assertFailsWith<IllegalArgumentException> { CatalogWeightedBarcodes.computeInternalCheckDigit("123") }
        assertFailsWith<IllegalArgumentException> { CatalogWeightedBarcodes.computeInternalCheckDigit("123456") }

        // Valid EAN-13 embedded price WITH internal payload check digit (prefix 29 + item 00412 + C_int + 4500)
        val internalCheck = CatalogWeightedBarcodes.computeInternalCheckDigit("4500")
        val validPriceScan = Barcode.exact(ean13WithCheckDigit("2900412${internalCheck}4500"))
        val resolvedPrice = assertIs<WeightedBarcodeResult.Resolved>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, validPriceScan, rules, CF.now),
        ).scan
        assertEquals(sku.id, resolvedPrice.skuId)
        assertEquals(Money(Currency.EGP, 4_500L), resolvedPrice.embeddedPrice)

        // 4. Tampered internal payload check digit (even with valid outer EAN-13 check digit) -> rejected fail-closed
        val badInternal = (internalCheck + 1) % 10
        val badInternalScan = Barcode.exact(ean13WithCheckDigit("2900412${badInternal}4500"))
        val rejectedInternal = assertIs<WeightedBarcodeResult.Rejected>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, badInternalScan, rules, CF.now),
        )
        assertEquals(WeightedBarcodeFailure.INVALID_CHECKSUM_OR_FORMAT, rejectedInternal.reason)

        // 5. Embedded PRICE_MINOR scales payloadScale < currency.fractionDigits (whole EGP scale=0 -> ×100 piastres)
        //    and rejects payloadScale > currency.fractionDigits!
        val wholeEgpPriceRule = WeightedBarcodeFormatRule(
            id = cid(864), company = CF.company, namespaceId = ean13Ns.id, prefixDigits = "26",
            itemCodeStart = 2, itemCodeLength = 5, payloadStart = 7, payloadLength = 5, payloadScale = 0,
            payloadKind = WeightedBarcodePayloadKind.PRICE_MINOR, currency = Currency.EGP,
        )
        val wholeEgpScan = Barcode.exact(ean13WithCheckDigit("260041200045"))
        val resolvedWholeEgp = assertIs<WeightedBarcodeResult.Resolved>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, wholeEgpScan, listOf(wholeEgpPriceRule), CF.now),
        ).scan
        assertEquals(Money(Currency.EGP, 4_500L), resolvedWholeEgp.embeddedPrice, "payloadScale=0 EGP '00045' must equal 4500 minor piastres")

        val tooFinePriceRule = wholeEgpPriceRule.copy(id = cid(865), prefixDigits = "27", payloadScale = 3)
        val tooFineScan = Barcode.exact(ean13WithCheckDigit("270041204500"))
        val rejectedFine = assertIs<WeightedBarcodeResult.Rejected>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, tooFineScan, listOf(tooFinePriceRule), CF.now),
        )
        assertEquals(WeightedBarcodeFailure.INVALID_CHECKSUM_OR_FORMAT, rejectedFine.reason)
    }
}
