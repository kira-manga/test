package com.ukkera.pos.app.peripherals

import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Multiplatform unit tests for Wave 3b ESC/POS builder, HID keyboard-wedge scanner,
 * EAN-13 20..29 supermarket scale label decoding, and station peripheral config validation (#731).
 */
class LocalPeripheralContractsAndScannerTest {

    @Test
    fun hidWedgePreservesLeadingZerosAndStripsConfiguredPrefixSuffix() {
        val config = LocalPeripheralStationConfig(
            scannerEnabled = true,
            scannerProtocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
            scannerTerminator = ScannerLineTerminatorV1.CR_OR_LF,
            scannerPrefix = "]",
            scannerSuffix = "#",
            scannerEnforceBurstTiming = true,
            scannerMaxInterKeystrokeMillis = 60L,
        )
        val coordinator = LocalScanInputCoordinatorV1(config)

        val chars = "]0009182736#\r"
        var terminal: LocalDecodedScanV1? = null
        chars.forEachIndexed { idx, ch ->
            val res = coordinator.onHidKeystroke(ch, timestampMillis = 1_000L + idx * 15L)
            if (idx < chars.lastIndex) assertNull(res) else terminal = res
        }
        val decoded = assertIs<LocalDecodedScanV1.StandardBarcode>(terminal)
        assertEquals("0009182736", decoded.barcode.original)

        // Slow manual typing rejected when enforceBurstTiming = true
        coordinator.resetWedgeBuffer()
        assertNull(coordinator.onHidKeystroke(']', 2_000L))
        assertNull(coordinator.onHidKeystroke('0', 2_250L))
        assertNull(coordinator.onHidKeystroke('#', 2_500L))
        val slowRejected = assertIs<LocalDecodedScanV1.Rejected>(coordinator.onHidKeystroke('\r', 2_510L))
        assertEquals("BURST_TIMING_TOO_SLOW", slowRejected.code)
    }

    @Test
    fun ean13Prefix20EmbeddedWeightAndPrefix24EmbeddedPriceDecodeExactAndRejectBadCheckDigits() {
        // Weight label: prefix 20, PLU 00412, weight 01250 grams (1.250 kg)
        val weightBody12 = "200041201250"
        val weightCheck = LocalScanInputCoordinatorV1.computeEan13CheckDigit(weightBody12)
        val weightEan13 = "$weightBody12$weightCheck"

        val weightCoordinator = LocalScanInputCoordinatorV1(
            LocalPeripheralStationConfig(
                scaleEnabled = true,
                scaleProtocol = ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL,
                scaleLabelPrefix = "20",
            ),
        )
        val decodedWeight = assertIs<LocalDecodedScanV1.ScaleEmbeddedWeight>(
            weightCoordinator.decodeSubmittedInput(weightEan13),
        )
        assertEquals("20", decodedWeight.prefixDigits)
        assertEquals("00412", decodedWeight.itemCode)
        assertEquals(1_250L, decodedWeight.weightGrams)
        assertEquals(1_250_000L, decodedWeight.weightKg.scaled)
        assertEquals(6, decodedWeight.weightKg.scale)

        // Bad check digit -> fail closed!
        val badWeightCheck = (weightCheck + 1) % 10
        val badRejected = assertIs<LocalDecodedScanV1.Rejected>(
            weightCoordinator.decodeSubmittedInput("$weightBody12$badWeightCheck"),
        )
        assertEquals("INVALID_EAN13_CHECK_DIGIT", badRejected.code)

        // Zero weight payload -> fail closed!
        val zeroBody12 = "200041200000"
        val zeroEan13 = "$zeroBody12${LocalScanInputCoordinatorV1.computeEan13CheckDigit(zeroBody12)}"
        val zeroRejected = assertIs<LocalDecodedScanV1.Rejected>(
            weightCoordinator.decodeSubmittedInput(zeroEan13),
        )
        assertEquals("ZERO_SCALE_PAYLOAD", zeroRejected.code)

        // Non-scale EAN-13 (prefix 62) -> decoded as StandardBarcode verbatim
        val regular12 = "622115500123"
        val regularEan13 = "$regular12${LocalScanInputCoordinatorV1.computeEan13CheckDigit(regular12)}"
        val regularDecoded = assertIs<LocalDecodedScanV1.StandardBarcode>(
            weightCoordinator.decodeSubmittedInput(regularEan13),
        )
        assertEquals(regularEan13, regularDecoded.barcode.original)

        // Price label: prefix 24, PLU 00789, price 04550 minor units
        val priceBody12 = "240078904550"
        val priceEan13 = "$priceBody12${LocalScanInputCoordinatorV1.computeEan13CheckDigit(priceBody12)}"
        val priceCoordinator = LocalScanInputCoordinatorV1(
            LocalPeripheralStationConfig(
                scaleEnabled = true,
                scaleProtocol = ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL,
                scaleLabelPrefix = "24",
            ),
        )
        val decodedPrice = assertIs<LocalDecodedScanV1.ScaleEmbeddedPrice>(
            priceCoordinator.decodeSubmittedInput(priceEan13),
        )
        assertEquals("24", decodedPrice.prefixDigits)
        assertEquals("00789", decodedPrice.itemCode)
        assertEquals(4_550L, decodedPrice.priceMinor)
    }

    @Test
    fun escPosReceiptBuilderIncludesOptionalDrawerKickAndConfigValidationCatchesBadInputs() {
        val sample = EscPosReceiptBuilderV1.sampleBilingualTestReceipt("Main Store").copy(kickDrawerOnPrint = true)
        val bytes = EscPosReceiptBuilderV1.encodeReceipt(
            document = sample,
            columns = 42,
            drawerPin = LocalDrawerPin.PIN_5,
            drawerOnTimeUnits = 25,
            drawerOffTimeUnits = 250,
        )
        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals(0x40.toByte(), bytes[1])
        assertContentEquals(
            byteArrayOf(0x1B, 0x70, 0x01, 25.toByte(), 250.toByte()),
            bytes.copyOfRange(bytes.size - 5, bytes.size),
        )

        // Validation guards
        assertNotNull(
            LocalPeripheralStationConfig(printerEnabled = true, printerHost = "").validate(),
        )
        assertNotNull(
            LocalPeripheralStationConfig(printerEnabled = true, printerHost = "192.168.1.50", printerPort = 0).validate(),
        )
        assertNotNull(
            LocalPeripheralStationConfig(drawerEnabled = true, printerEnabled = false).validate(),
        )
        assertNotNull(
            LocalPeripheralStationConfig(scaleEnabled = true, scaleLabelPrefix = "19").validate(),
        )
        assertNull(
            LocalPeripheralStationConfig(
                printerEnabled = true,
                printerHost = "192.168.1.50",
                printerPort = 9100,
                drawerEnabled = true,
                scaleEnabled = true,
                scaleLabelPrefix = "22",
            ).validate(),
        )

        // UnavailableLocalPeripheralHardware MUST stay immutable and fail closed on updateConfig
        val before = UnavailableLocalPeripheralHardware.config.value
        val rejected = UnavailableLocalPeripheralHardware.updateConfig(
            LocalPeripheralStationConfig(printerEnabled = true, printerHost = "127.0.0.1"),
        )
        assertTrue(rejected.isFailure)
        assertEquals(before, UnavailableLocalPeripheralHardware.config.value)
    }
}
