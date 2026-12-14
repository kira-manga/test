package com.ukkera.pos.sales.store

import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerFramingConfigV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Verifies ESC/POS cash-drawer kick pulse wire encoding and release-1 station peripheral
 * protocol capability constraints (#203 / #301 / #41).
 */
class LocalPeripheralProtocolRegistryV1Test {
    private val stationId = DomainId("00000000-0000-4000-8000-000000000501")

    @Test
    fun escPosDrawerPulseEncodesExactWireBytesAndValidatesBounds() {
        assertContentEquals(
            byteArrayOf(0x1B, 0x70, 0x00, 0x19, 0xFA.toByte()),
            EscPosCashDrawerPulseV1.encode(EscPosDrawerPinV1.PIN_2, onTimeUnits = 25, offTimeUnits = 250),
        )
        assertContentEquals(
            byteArrayOf(0x1B, 0x70, 0x01, 0x32, 0x64),
            EscPosCashDrawerPulseV1.encode(EscPosDrawerPinV1.PIN_5, onTimeUnits = 50, offTimeUnits = 100),
        )
        assertFailsWith<IllegalArgumentException> { EscPosCashDrawerPulseV1.encode(onTimeUnits = 0) }
        assertFailsWith<IllegalArgumentException> { EscPosCashDrawerPulseV1.encode(offTimeUnits = 256) }
    }

    @Test
    fun stationProfileEnforcesTransportProtocolAndDrawerBindingInvariants() {
        val valid = LocalStationPeripheralProfileV1(
            stationId = stationId,
            scannerProtocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
            scannerFraming = ScannerFramingConfigV1(ScannerProtocolV1.HID_KEYBOARD_WEDGE),
            scaleProtocol = ScaleProtocolV1.SERIAL_TOLEDO_SICS,
            printerProtocol = LocalPrinterProtocolV1.ESC_POS_TCP_9100,
            printerTransport = LocalPeripheralTransportV1.LAN,
            cashDrawerPin = EscPosDrawerPinV1.PIN_2,
        )
        assertEquals(ScannerProtocolV1.HID_KEYBOARD_WEDGE, valid.scannerProtocol)
        assertEquals(ScaleProtocolV1.SERIAL_TOLEDO_SICS, valid.scaleProtocol)

        // Mismatched scanner framing protocol rejected
        assertFailsWith<IllegalArgumentException> {
            LocalStationPeripheralProfileV1(
                stationId = stationId,
                scannerProtocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
                scannerFraming = ScannerFramingConfigV1(ScannerProtocolV1.SERIAL_ASCII_CDC),
            )
        }
        // Cash drawer kick without ESC/POS printer rejected (e.g., KDS screen)
        assertFailsWith<IllegalArgumentException> {
            LocalStationPeripheralProfileV1(
                stationId = stationId,
                printerProtocol = LocalPrinterProtocolV1.LAN_KITCHEN_KDS,
                printerTransport = LocalPeripheralTransportV1.LAN,
                cashDrawerPin = EscPosDrawerPinV1.PIN_2,
            )
        }
        // Mismatched printer transport rejected
        assertFailsWith<IllegalArgumentException> {
            LocalStationPeripheralProfileV1(
                stationId = stationId,
                printerProtocol = LocalPrinterProtocolV1.ESC_POS_USB,
                printerTransport = LocalPeripheralTransportV1.LAN,
            )
        }
        // Orphaned printerTransport without printerProtocol rejected fail-closed
        assertFailsWith<IllegalArgumentException> {
            LocalStationPeripheralProfileV1(
                stationId = stationId,
                printerProtocol = null,
                printerTransport = LocalPeripheralTransportV1.LAN,
            )
        }
    }
}
