package com.ukkera.pos.app.gateway.peripherals

import com.ukkera.pos.app.peripherals.EscPosReceiptBuilderV1
import com.ukkera.pos.app.peripherals.LocalDrawerPin
import com.ukkera.pos.app.gateway.setup.LocalSetupMonitor
import com.ukkera.pos.app.gateway.setup.withSetupLock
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
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.catalog.SerialAsciiScannerDecoderV1
import com.ukkera.pos.catalog.ToledoSicsScaleProtocolV1
import com.ukkera.pos.sales.store.EscPosCashDrawerPulseV1
import com.ukkera.pos.sales.store.EscPosDrawerPinV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
 * Station-local owner-only persistence seam for [LocalPeripheralStationConfig].
 * Never stores credentials, tokens, or business state, and never grants Master financial authority.
 * Must be omitted (`null`) in `TRAINING` mode so synthetic training never reads or mutates live hardware settings.
 */
public interface LocalPeripheralStationConfigStore {
    public fun load(): LocalPeripheralStationConfig?
    public fun save(config: LocalPeripheralStationConfig): Result<Unit>
}

/** Bounded JSON v1 codec for persisting [LocalPeripheralStationConfig] across restarts. */
public object LocalPeripheralStationConfigCodecV1 {
    public const val FILE_NAME: String = "peripheral-station-config.v1.json"
    public const val DIR_NAME: String = "station-peripherals"
    public const val MAX_BYTES: Int = 16 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class WireConfigV1(
        val version: Int = 1,
        val printerEnabled: Boolean = false,
        val printerProtocol: String = LocalPrinterTransportProtocol.ESC_POS_TCP_9100.name,
        val printerHost: String = "",
        val printerPort: Int = 9100,
        val printerDeviceEndpoint: String = "",
        val printerColumns: Int = 42,
        val printerConnectTimeoutMs: Int = 3_000,
        val printerWriteTimeoutMs: Int = 5_000,
        val drawerEnabled: Boolean = false,
        val drawerPin: String = LocalDrawerPin.PIN_2.name,
        val drawerOnTimeUnits: Int = 25,
        val drawerOffTimeUnits: Int = 250,
        val scannerEnabled: Boolean = true,
        val scannerProtocol: String = ScannerProtocolV1.HID_KEYBOARD_WEDGE.name,
        val scannerTerminator: String = ScannerLineTerminatorV1.CR_OR_LF.name,
        val scannerPrefix: String = "",
        val scannerSuffix: String = "",
        val scannerEnforceBurstTiming: Boolean = false,
        val scannerMaxInterKeystrokeMillis: Long = 80L,
        val scannerSerialDevice: String = "",
        val scaleEnabled: Boolean = true,
        val scaleProtocol: String = ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL.name,
        val scaleLabelPrefix: String = "20",
        val scaleLabelHasInternalCheckDigit: Boolean = false,
        val scaleSerialDevice: String = "",
        val scaleBaudRate: Int = 9600,
    )

    public fun encodeBytes(config: LocalPeripheralStationConfig): ByteArray {
        require(config.validate() == null) { config.validate() ?: "Invalid peripheral station config" }
        val wire = WireConfigV1(
            printerEnabled = config.printerEnabled,
            printerProtocol = config.printerProtocol.name,
            printerHost = config.printerHost,
            printerPort = config.printerPort,
            printerDeviceEndpoint = config.printerDeviceEndpoint,
            printerColumns = config.printerColumns,
            printerConnectTimeoutMs = config.printerConnectTimeoutMs,
            printerWriteTimeoutMs = config.printerWriteTimeoutMs,
            drawerEnabled = config.drawerEnabled,
            drawerPin = config.drawerPin.name,
            drawerOnTimeUnits = config.drawerOnTimeUnits,
            drawerOffTimeUnits = config.drawerOffTimeUnits,
            scannerEnabled = config.scannerEnabled,
            scannerProtocol = config.scannerProtocol.name,
            scannerTerminator = config.scannerTerminator.name,
            scannerPrefix = config.scannerPrefix,
            scannerSuffix = config.scannerSuffix,
            scannerEnforceBurstTiming = config.scannerEnforceBurstTiming,
            scannerMaxInterKeystrokeMillis = config.scannerMaxInterKeystrokeMillis,
            scannerSerialDevice = config.scannerSerialDevice,
            scaleEnabled = config.scaleEnabled,
            scaleProtocol = config.scaleProtocol.name,
            scaleLabelPrefix = config.scaleLabelPrefix,
            scaleLabelHasInternalCheckDigit = config.scaleLabelHasInternalCheckDigit,
            scaleSerialDevice = config.scaleSerialDevice,
            scaleBaudRate = config.scaleBaudRate,
        )
        val encoded = json.encodeToString(WireConfigV1.serializer(), wire).encodeToByteArray()
        require(encoded.size in 1..MAX_BYTES) { "Peripheral station config exceeds $MAX_BYTES bytes" }
        return encoded
    }

    public fun decodeBytes(bytes: ByteArray): LocalPeripheralStationConfig? {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        val wire = runCatching {
            json.decodeFromString(WireConfigV1.serializer(), bytes.decodeToString(throwOnInvalidSequence = true))
        }.getOrNull() ?: return null
        if (wire.version != 1) return null
        val printerProtocol = runCatching { LocalPrinterTransportProtocol.valueOf(wire.printerProtocol) }.getOrNull() ?: return null
        val drawerPin = runCatching { LocalDrawerPin.valueOf(wire.drawerPin) }.getOrNull() ?: return null
        val scannerProtocol = runCatching { ScannerProtocolV1.valueOf(wire.scannerProtocol) }.getOrNull() ?: return null
        val scannerTerminator = runCatching { ScannerLineTerminatorV1.valueOf(wire.scannerTerminator) }.getOrNull() ?: return null
        val scaleProtocol = runCatching { ScaleProtocolV1.valueOf(wire.scaleProtocol) }.getOrNull() ?: return null
        val config = LocalPeripheralStationConfig(
            printerEnabled = wire.printerEnabled,
            printerProtocol = printerProtocol,
            printerHost = wire.printerHost,
            printerPort = wire.printerPort,
            printerDeviceEndpoint = wire.printerDeviceEndpoint,
            printerColumns = wire.printerColumns,
            printerConnectTimeoutMs = wire.printerConnectTimeoutMs,
            printerWriteTimeoutMs = wire.printerWriteTimeoutMs,
            drawerEnabled = wire.drawerEnabled,
            drawerPin = drawerPin,
            drawerOnTimeUnits = wire.drawerOnTimeUnits,
            drawerOffTimeUnits = wire.drawerOffTimeUnits,
            scannerEnabled = wire.scannerEnabled,
            scannerProtocol = scannerProtocol,
            scannerTerminator = scannerTerminator,
            scannerPrefix = wire.scannerPrefix,
            scannerSuffix = wire.scannerSuffix,
            scannerEnforceBurstTiming = wire.scannerEnforceBurstTiming,
            scannerMaxInterKeystrokeMillis = wire.scannerMaxInterKeystrokeMillis,
            scannerSerialDevice = wire.scannerSerialDevice,
            scaleEnabled = wire.scaleEnabled,
            scaleProtocol = scaleProtocol,
            scaleLabelPrefix = wire.scaleLabelPrefix,
            scaleLabelHasInternalCheckDigit = wire.scaleLabelHasInternalCheckDigit,
            scaleSerialDevice = wire.scaleSerialDevice,
            scaleBaudRate = wire.scaleBaudRate,
        )
        return config.takeIf { it.validate() == null }
    }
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
    private val configStore: LocalPeripheralStationConfigStore? = null,
    private val defaultScannerBaudRate: Int = 9600,
) : LocalPeripheralHardwareGateway {

    private val effectiveInitialConfig: LocalPeripheralStationConfig =
        runCatching { configStore?.load() }.getOrNull()
            ?.takeIf { it.validate() == null }
            ?: initialConfig

    private val configMonitor = LocalSetupMonitor()
    private val scannerMonitor = LocalSetupMonitor()
    private val mutableConfig = MutableStateFlow(effectiveInitialConfig)
    override public val config: StateFlow<LocalPeripheralStationConfig> = mutableConfig.asStateFlow()

    private var serialScannerDecoder: SerialAsciiScannerDecoderV1 = buildSerialScannerDecoder(effectiveInitialConfig)

    override public fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit> = withSetupLock(configMonitor) {
        val error = config.validate()
        if (error != null) return@withSetupLock Result.failure(IllegalArgumentException(error))
        if (configStore != null) {
            val persisted = configStore.save(config)
            if (persisted.isFailure) return@withSetupLock persisted
        }
        mutableConfig.value = config
        withSetupLock(scannerMonitor) {
            serialScannerDecoder = buildSerialScannerDecoder(config)
        }
        Result.success(Unit)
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
        val (device, baudRate) = parseSerialDeviceAndBaud(current.scannerSerialDevice, defaultScannerBaudRate)
        if (device.isEmpty()) return null
        return when (val raw = transport.readSerialLine(device, baudRate = baudRate, timeoutMs = 2_000, pollCommand = null)) {
            is LocalSerialReadOutcome.Unavailable -> null
            is LocalSerialReadOutcome.Line -> {
                if (raw.bytes.isEmpty()) return null
                val framed = ensureSerialTerminator(raw.bytes, current.scannerTerminator)
                decodeSerialScannerChunk(framed).firstOrNull()
            }
        }
    }

    override public fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> =
        withSetupLock(scannerMonitor) {
            serialScannerDecoder.feed(chunk)
        }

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
        fun parseSerialDeviceAndBaud(raw: String, fallbackBaud: Int): Pair<String, Int> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return "" to fallbackBaud
            val atIndex = trimmed.lastIndexOf('@')
            if (atIndex > 0 && atIndex < trimmed.lastIndex) {
                val parsedBaud = trimmed.substring(atIndex + 1).toIntOrNull()
                if (parsedBaud != null && parsedBaud in 300..921_600) {
                    return trimmed.substring(0, atIndex).trim() to parsedBaud
                }
            }
            return trimmed to fallbackBaud
        }

        fun ensureSerialTerminator(bytes: ByteArray, terminator: ScannerLineTerminatorV1): ByteArray {
            val last = bytes.last().toInt() and 0xFF
            val hasTerminator = when (terminator) {
                ScannerLineTerminatorV1.CR -> last == 0x0D
                ScannerLineTerminatorV1.LF -> last == 0x0A
                ScannerLineTerminatorV1.TAB -> last == 0x09
                ScannerLineTerminatorV1.CR_OR_LF -> last == 0x0D || last == 0x0A
                ScannerLineTerminatorV1.CRLF ->
                    bytes.size >= 2 && (bytes[bytes.lastIndex - 1].toInt() and 0xFF) == 0x0D && last == 0x0A
            }
            if (hasTerminator) return bytes
            val suffix = when (terminator) {
                ScannerLineTerminatorV1.CR -> byteArrayOf(0x0D)
                ScannerLineTerminatorV1.LF,
                ScannerLineTerminatorV1.CR_OR_LF -> byteArrayOf(0x0A)
                ScannerLineTerminatorV1.TAB -> byteArrayOf(0x09)
                ScannerLineTerminatorV1.CRLF -> byteArrayOf(0x0D, 0x0A)
            }
            return bytes + suffix
        }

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
