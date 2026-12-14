package com.ukkera.pos.sales.store

import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerFramingConfigV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.types.DomainId
import kotlinx.serialization.Serializable

/**
 * ESC/POS cash-drawer kick pulse encoder (`ESC p m t1 t2`, #301 / #203 / #41).
 *
 * Strictly separate from financial cash custody ledgers: generating or sending a kick pulse
 * never mutates drawer cash balances or committed sales.
 */
@Serializable
public enum class EscPosDrawerPinV1(public val wireByte: Byte) {
    PIN_2(0x00),
    PIN_5(0x01),
}

public object EscPosCashDrawerPulseV1 {
    private const val ESC: Byte = 0x1B
    private const val CMD_P: Byte = 0x70

    /**
     * Encodes the exact 5-byte ESC/POS drawer kick command (`1B 70 m t1 t2`), where
     * `onTimeUnits` and `offTimeUnits` are in 2 ms increments (`1..255` -> `2 ms..510 ms`).
     */
    public fun encode(
        pin: EscPosDrawerPinV1 = EscPosDrawerPinV1.PIN_2,
        onTimeUnits: Int = 25,
        offTimeUnits: Int = 250,
    ): ByteArray {
        require(onTimeUnits in 1..255) { "ESC/POS drawer pulse onTimeUnits must be in 1..255" }
        require(offTimeUnits in 1..255) { "ESC/POS drawer pulse offTimeUnits must be in 1..255" }
        return byteArrayOf(ESC, CMD_P, pin.wireByte, onTimeUnits.toByte(), offTimeUnits.toByte())
    }
}

/**
 * Release-1 supported peripheral capability declaration for a branch station (#301 / #203 / #41).
 *
 * Equipment outside the owner-approved R1 baseline (e.g., direct bank-terminal payment initiation)
 * is never invented or implicitly enabled.
 */
@Serializable
public enum class LocalPrinterProtocolV1 {
    ESC_POS_TCP_9100,
    ESC_POS_USB,
    ESC_POS_BLUETOOTH,
    LAN_KITCHEN_KDS,
}

public data class LocalStationPeripheralProfileV1(
    public val stationId: DomainId,
    public val scannerProtocol: ScannerProtocolV1? = null,
    public val scannerFraming: ScannerFramingConfigV1? = null,
    public val scaleProtocol: ScaleProtocolV1? = null,
    public val printerProtocol: LocalPrinterProtocolV1? = null,
    public val printerTransport: LocalPeripheralTransportV1? = null,
    public val cashDrawerPin: EscPosDrawerPinV1? = null,
) {
    init {
        if (scannerFraming != null) {
            require(scannerProtocol == scannerFraming.protocol) {
                "scannerFraming.protocol (${scannerFraming.protocol}) must match scannerProtocol ($scannerProtocol)"
            }
        }
        if (cashDrawerPin != null) {
            require(
                printerProtocol == LocalPrinterProtocolV1.ESC_POS_TCP_9100 ||
                    printerProtocol == LocalPrinterProtocolV1.ESC_POS_USB ||
                    printerProtocol == LocalPrinterProtocolV1.ESC_POS_BLUETOOTH,
            ) {
                "ESC/POS cash drawer kick requires an ESC/POS printer route"
            }
        }
        if (printerTransport != null) {
            require(printerProtocol != null) {
                "printerTransport ($printerTransport) requires a matching printerProtocol"
            }
            val expectedTransport = when (printerProtocol) {
                LocalPrinterProtocolV1.ESC_POS_TCP_9100, LocalPrinterProtocolV1.LAN_KITCHEN_KDS -> LocalPeripheralTransportV1.LAN
                LocalPrinterProtocolV1.ESC_POS_USB -> LocalPeripheralTransportV1.USB
                LocalPrinterProtocolV1.ESC_POS_BLUETOOTH -> LocalPeripheralTransportV1.BLUETOOTH
            }
            require(printerTransport == expectedTransport) {
                "Printer protocol $printerProtocol requires transport $expectedTransport, got $printerTransport"
            }
        }
    }
}
