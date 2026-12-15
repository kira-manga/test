package com.ukkera.pos.app.gateway.peripherals

import com.ukkera.pos.app.peripherals.EscPosReceiptBuilderV1
import com.ukkera.pos.app.peripherals.LocalDrawerPin
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalReceiptPrintDocument
import com.ukkera.pos.catalog.CasSerialScaleProtocolV1
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.catalog.ScannerFramingConfigV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.catalog.SerialAsciiScannerDecoderV1
import com.ukkera.pos.catalog.ToledoSicsScaleProtocolV1
import com.ukkera.pos.sales.store.EscPosCashDrawerPulseV1
import com.ukkera.pos.sales.store.EscPosDrawerPinV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Outcome of a bounded single-line serial read from an OS serial/USB-CDC peripheral transport. */
public sealed interface LocalSerialReadOutcome {
    public data class Line(public val bytes: ByteArray) : LocalSerialReadOutcome {
        override fun equals(other: Any?): Boolean =
            this === other || (other is Line && bytes.contentEquals(other.bytes))
        override fun hashCode(): Int = bytes.contentHashCode()
    }
    public data class Unavailable(public val reason: String) : LocalSerialReadOutcome
}

/** Platform-native raw byte transport backing [LocalPeripheralHardwareDriverBase]. */
public interface LocalPeripheralByteTransport {
    public suspend fun sendTcp9100(
        host: String,
        port: Int,
        payload: ByteArray,
        connectTimeoutMs: Int,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult

    public suspend fun sendUsb(
        deviceEndpoint: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult

    public suspend fun sendBluetooth(
        deviceAddress: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult

    public suspend fun readSerialLine(
        devicePath: String,
        baudRate: Int,
        timeoutMs: Int,
        pollCommand: ByteArray? = null,
    ): LocalSerialReadOutcome
}

/**
 * Shared multiplatform peripheral hardware gateway coordinating ESC/POS receipt printing,
 * `ESC p` cash-drawer kick pulses, serial barcode scanning, and RS-232/USB-Serial scale polling (#731).
 *
 * Strictly isolated from Master financial authority: hardware faults and uncertain outcomes never
 * mutate committed sales, refunds, or cash custody ledgers.
 */
public class LocalPeripheralHardwareDriverBase(
    override public val capabilities: LocalPeripheralDriverCapabilities,
    private val transport: LocalPeripheralByteTransport,
    initialConfig: LocalPeripheralStationConfig = LocalPeripheralStationConfig(),
) : LocalPeripheralHardwareGateway {

    private val mutableConfig = MutableStateFlow(initialConfig)
    override public val config: StateFlow<LocalPeripheralStationConfig> = mutableConfig.asStateFlow()

    @kotlin.concurrent.Volatile
    private var serialScannerDecoder: SerialAsciiScannerDecoderV1 = buildSerialScannerDecoder(initialConfig)

    override public fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit> {
        val error = config.validate()
        if (error != null) return Result.failure(IllegalArgumentException(error))
        mutableConfig.value = config
        serialScannerDecoder = buildSerialScannerDecoder(config)
        return Result.success(Unit)
    }

    override public suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult {
        val current = mutableConfig.value
        if (!current.printerEnabled) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(
                "Thermal printer is disabled in station peripheral settings.",
            )
        }
        if (document.kickDrawerOnPrint &&
            (!current.drawerEnabled || current.printerProtocol == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS)
        ) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(
                "Receipt requested cash drawer kick, but cash drawer kick is disabled or routed to a kitchen KDS printer.",
            )
        }
        val validationError = current.validate()
        if (validationError != null) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(validationError)
        }
        val payload = EscPosReceiptBuilderV1.encodeReceipt(
            document = document,
            columns = current.printerColumns,
            drawerPin = current.drawerPin,
            drawerOnTimeUnits = current.drawerOnTimeUnits,
            drawerOffTimeUnits = current.drawerOffTimeUnits,
        )
        return dispatchPrinterBytes(current, payload)
    }

    override public suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult {
        val current = mutableConfig.value
        if (!current.drawerEnabled) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(
                "Cash drawer kick is disabled in station peripheral settings.",
            )
        }
        if (!current.printerEnabled || current.printerProtocol == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(
                "ESC/POS cash drawer kick requires an enabled ESC/POS receipt printer.",
            )
        }
        if (purpose.isBlank() || purpose.length > 256) {
            return LocalPeripheralActionResult.FailedBeforeDispatch("Drawer kick purpose must be non-blank (<= 256 chars).")
        }
        val validationError = current.validate()
        if (validationError != null) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(validationError)
        }
        val pin = when (current.drawerPin) {
            LocalDrawerPin.PIN_2 -> EscPosDrawerPinV1.PIN_2
            LocalDrawerPin.PIN_5 -> EscPosDrawerPinV1.PIN_5
        }
        val pulse = EscPosCashDrawerPulseV1.encode(
            pin = pin,
            onTimeUnits = current.drawerOnTimeUnits,
            offTimeUnits = current.drawerOffTimeUnits,
        )
        return dispatchPrinterBytes(current, pulse)
    }

    override public suspend fun readLiveScaleWeight(
        kilogramUnitId: DomainId,
        requirePositiveSaleWeight: Boolean,
    ): LocalLiveScaleReadResult {
        val current = mutableConfig.value
        if (!current.scaleEnabled) {
            return LocalLiveScaleReadResult.Unavailable("Weighing scale is disabled in station peripheral settings.")
        }
        val pollCommand = when (current.scaleProtocol) {
            ScaleProtocolV1.SERIAL_CAS_CONTINUOUS -> CasSerialScaleProtocolV1.POLL_WEIGHT_COMMAND.encodeToByteArray()
            ScaleProtocolV1.SERIAL_TOLEDO_SICS -> ToledoSicsScaleProtocolV1.POLL_STABLE_COMMAND.encodeToByteArray()
            ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL,
            ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL -> return LocalLiveScaleReadResult.Unavailable(
                "Configured scale protocol ${current.scaleProtocol.name} uses printed EAN-13 barcode labels rather than live RS-232 polling.",
            )
        }
        val device = current.scaleSerialDevice.trim()
        if (device.isEmpty()) {
            return LocalLiveScaleReadResult.Unavailable("No serial device path configured for weighing scale.")
        }
        return when (val raw = transport.readSerialLine(device, current.scaleBaudRate, timeoutMs = 2_000, pollCommand = pollCommand)) {
            is LocalSerialReadOutcome.Unavailable -> LocalLiveScaleReadResult.Unavailable(raw.reason)
            is LocalSerialReadOutcome.Line -> when (val parsed = parseSerialScaleFrame(raw.bytes, kilogramUnitId, requirePositiveSaleWeight)) {
                is ScaleDecodeResultV1.StableWeight -> LocalLiveScaleReadResult.StableWeight(parsed.reading)
                is ScaleDecodeResultV1.Rejected -> LocalLiveScaleReadResult.Rejected(parsed.reason, parsed.detail)
            }
        }
    }

    override public suspend fun readSerialScannerLine(): ScannerDecodeResultV1? {
        val current = mutableConfig.value
        if (!current.scannerEnabled || current.scannerProtocol != ScannerProtocolV1.SERIAL_ASCII_CDC) return null
        val device = current.scannerSerialDevice.trim()
        if (device.isEmpty()) return null
        return when (val raw = transport.readSerialLine(device, baudRate = 9600, timeoutMs = 2_000, pollCommand = null)) {
            is LocalSerialReadOutcome.Unavailable -> null
            is LocalSerialReadOutcome.Line -> decodeSerialScannerChunk(raw.bytes).firstOrNull()
        }
    }

    override public fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> =
        serialScannerDecoder.feed(chunk)

    override public fun parseSerialScaleFrame(
        frameBytes: ByteArray,
        kilogramUnitId: DomainId,
        requirePositiveSaleWeight: Boolean,
    ): ScaleDecodeResultV1 = when (mutableConfig.value.scaleProtocol) {
        ScaleProtocolV1.SERIAL_CAS_CONTINUOUS ->
            CasSerialScaleProtocolV1.parseFrame(frameBytes, kilogramUnitId, requirePositiveSaleWeight)
        ScaleProtocolV1.SERIAL_TOLEDO_SICS ->
            ToledoSicsScaleProtocolV1.parseFrame(frameBytes, kilogramUnitId, requirePositiveSaleWeight)
        ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL,
        ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL -> ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE,
            "Current station scale protocol is EAN-13 label mode, not serial CAS/MT-SICS.",
        )
    }

    private suspend fun dispatchPrinterBytes(
        config: LocalPeripheralStationConfig,
        payload: ByteArray,
    ): LocalPeripheralActionResult = when (config.printerProtocol) {
        LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
        LocalPrinterTransportProtocol.LAN_KITCHEN_KDS -> transport.sendTcp9100(
            host = config.printerHost.trim(),
            port = config.printerPort,
            payload = payload,
            connectTimeoutMs = config.printerConnectTimeoutMs,
            writeTimeoutMs = config.printerWriteTimeoutMs,
        )
        LocalPrinterTransportProtocol.ESC_POS_USB -> transport.sendUsb(
            deviceEndpoint = config.printerDeviceEndpoint.trim(),
            payload = payload,
            writeTimeoutMs = config.printerWriteTimeoutMs,
        )
        LocalPrinterTransportProtocol.ESC_POS_BLUETOOTH -> transport.sendBluetooth(
            deviceAddress = config.printerDeviceEndpoint.trim(),
            payload = payload,
            writeTimeoutMs = config.printerWriteTimeoutMs,
        )
    }

    private companion object {
        fun buildSerialScannerDecoder(config: LocalPeripheralStationConfig): SerialAsciiScannerDecoderV1 =
            SerialAsciiScannerDecoderV1(
                ScannerFramingConfigV1(
                    protocol = ScannerProtocolV1.SERIAL_ASCII_CDC,
                    prefix = config.scannerPrefix,
                    suffix = config.scannerSuffix,
                    terminator = config.scannerTerminator,
                    maxPayloadLength = 128,
                    maxInterKeystrokeMillis = config.scannerMaxInterKeystrokeMillis.coerceIn(1L, 5_000L),
                    enforceBurstTiming = false,
                ),
            )
    }
}
