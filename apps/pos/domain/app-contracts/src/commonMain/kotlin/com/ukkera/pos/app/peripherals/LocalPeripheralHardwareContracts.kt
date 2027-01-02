package com.ukkera.pos.app.peripherals

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScaleReadingV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.catalog.ScannerFramingConfigV1
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.catalog.StandardEan13ScaleLabelRulesV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Station printer transport protocol for Release-1 hardware bindings (#731, #202, #301).
 * Hardware transport state is strictly separate from Master financial authority.
 */
enum class LocalPrinterTransportProtocol {
    ESC_POS_TCP_9100,
    ESC_POS_USB,
    ESC_POS_BLUETOOTH,
    LAN_KITCHEN_KDS,
}

/** ESC/POS RJ-11 cash-drawer solenoid pin selector (`ESC p m t1 t2`). */
enum class LocalDrawerPin(val wireByte: Byte) {
    PIN_2(0x00),
    PIN_5(0x01),
}

/** Uncertain hardware delivery cause after bytes may have reached the device (#202). */
enum class LocalPeripheralUncertainCause {
    PAPER_OUT,
    CUTTER_FAULT,
    DISCONNECTED,
    LOST_RESPONSE,
}

/** Bounded receipt line item for bilingual English/Arabic ESC/POS formatting. */
data class LocalReceiptLineItem(
    val nameEn: String,
    val nameAr: String? = null,
    val quantityText: String,
    val amountText: String,
)

/**
 * Immutable printable receipt document for thermal ESC/POS output.
 * Hardware output never mutates committed sales, refunds, or cash custody ledgers.
 */
data class LocalReceiptPrintDocument(
    val branchNameEn: String,
    val branchNameAr: String? = null,
    val receiptNumber: String,
    val timestampUtc: String,
    val cashierName: String,
    val lines: List<LocalReceiptLineItem>,
    val subtotalText: String,
    val taxText: String? = null,
    val totalText: String,
    val paidText: String? = null,
    val changeText: String? = null,
    val isReprint: Boolean = false,
    val reprintSequence: Int = 0,
    val copyBannerText: String? = null,
    val footerNoteEn: String? = null,
    val footerNoteAr: String? = null,
    val kickDrawerOnPrint: Boolean = false,
    val timestampLocal: String? = null,
) {
    init {
        require(branchNameEn.isNotBlank() && branchNameEn.length <= 128)
        require(receiptNumber.isNotBlank() && receiptNumber.length <= 64)
        require(lines.size <= 500)
        if (isReprint) require(reprintSequence >= 1) { "Marked reprint requires reprintSequence >= 1" }
    }
}

/** Typed validation failure codes for [LocalPeripheralStationConfig] so UI can map to localized resources. */
enum class LocalPeripheralConfigError {
    INVALID_PRINTER_PORT,
    INVALID_PRINTER_COLUMNS,
    INVALID_PRINTER_CONNECT_TIMEOUT,
    INVALID_PRINTER_WRITE_TIMEOUT,
    MISSING_PRINTER_HOST,
    MISSING_PRINTER_ENDPOINT,
    INVALID_DRAWER_PULSE_TIMING,
    DRAWER_REQUIRES_ESC_POS_PRINTER,
    INVALID_SCANNER_AFFIX_LENGTH,
    INVALID_SCANNER_BURST_DELAY,
    MISSING_SCANNER_SERIAL_DEVICE,
    INVALID_SCALE_LABEL_PREFIX,
    MISSING_SCALE_SERIAL_DEVICE,
    INVALID_SCALE_BAUD_RATE;

    fun englishMessage(): String = when (this) {
        INVALID_PRINTER_PORT -> "Printer TCP port must be between 1 and 65535."
        INVALID_PRINTER_COLUMNS -> "Printer line width must be between 24 and 64 columns."
        INVALID_PRINTER_CONNECT_TIMEOUT -> "Printer connect timeout must be between 250 and 15000 ms."
        INVALID_PRINTER_WRITE_TIMEOUT -> "Printer write timeout must be between 250 and 30000 ms."
        MISSING_PRINTER_HOST -> "Enter a valid printer IP address or hostname."
        MISSING_PRINTER_ENDPOINT -> "Enter a valid USB device path/VID:PID, desktop Bluetooth SPP serial port, or Bluetooth MAC address."
        INVALID_DRAWER_PULSE_TIMING -> "Cash drawer pulse timing units must be between 1 and 255."
        DRAWER_REQUIRES_ESC_POS_PRINTER -> "ESC/POS cash drawer kick requires an enabled ESC/POS receipt printer."
        INVALID_SCANNER_AFFIX_LENGTH -> "Scanner prefix and suffix must each be at most 16 characters."
        INVALID_SCANNER_BURST_DELAY -> "Scanner max inter-keystroke delay must be between 1 and 5000 ms."
        MISSING_SCANNER_SERIAL_DEVICE -> "Enter a serial/USB-CDC device path for the serial barcode scanner."
        INVALID_SCALE_LABEL_PREFIX -> "EAN-13 scale label prefix must be between 20 and 29."
        MISSING_SCALE_SERIAL_DEVICE -> "Enter a serial device path for the weighing scale."
        INVALID_SCALE_BAUD_RATE -> "Scale baud rate must be a standard RS-232 rate (e.g. 9600)."
    }
}

/** Station-local peripheral driver settings (printer, cash drawer, scanner, scale). */
data class LocalPeripheralStationConfig(
    val printerEnabled: Boolean = false,
    val printerProtocol: LocalPrinterTransportProtocol = LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
    val printerHost: String = "",
    val printerPort: Int = 9100,
    val printerDeviceEndpoint: String = "",
    val printerColumns: Int = 42,
    val printerConnectTimeoutMs: Int = 3_000,
    val printerWriteTimeoutMs: Int = 5_000,
    val drawerEnabled: Boolean = false,
    val drawerPin: LocalDrawerPin = LocalDrawerPin.PIN_2,
    val drawerOnTimeUnits: Int = 25,
    val drawerOffTimeUnits: Int = 250,
    val scannerEnabled: Boolean = true,
    val scannerProtocol: ScannerProtocolV1 = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
    val scannerTerminator: ScannerLineTerminatorV1 = ScannerLineTerminatorV1.CR_OR_LF,
    val scannerPrefix: String = "",
    val scannerSuffix: String = "",
    val scannerEnforceBurstTiming: Boolean = false,
    val scannerMaxInterKeystrokeMillis: Long = 80L,
    val scannerSerialDevice: String = "",
    val scaleEnabled: Boolean = true,
    val scaleProtocol: ScaleProtocolV1 = ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL,
    val scaleLabelPrefix: String = "20",
    val scaleLabelHasInternalCheckDigit: Boolean = false,
    val scaleSerialDevice: String = "",
    val scaleBaudRate: Int = 9600,
) {
    fun toScannerFramingConfig(): ScannerFramingConfigV1 = ScannerFramingConfigV1(
        protocol = scannerProtocol,
        prefix = scannerPrefix,
        suffix = scannerSuffix,
        terminator = scannerTerminator,
        maxPayloadLength = 128,
        maxInterKeystrokeMillis = scannerMaxInterKeystrokeMillis.coerceIn(1L, 5_000L),
        enforceBurstTiming = scannerEnforceBurstTiming,
    )

    /** Returns `null` when valid, or a typed [LocalPeripheralConfigError] when invalid. */
    fun validateTyped(): LocalPeripheralConfigError? {
        if (printerPort !in 1..65_535) return LocalPeripheralConfigError.INVALID_PRINTER_PORT
        if (printerColumns !in 24..64) return LocalPeripheralConfigError.INVALID_PRINTER_COLUMNS
        if (printerConnectTimeoutMs !in 250..15_000) return LocalPeripheralConfigError.INVALID_PRINTER_CONNECT_TIMEOUT
        if (printerWriteTimeoutMs !in 250..30_000) return LocalPeripheralConfigError.INVALID_PRINTER_WRITE_TIMEOUT
        if (printerEnabled) {
            when (printerProtocol) {
                LocalPrinterTransportProtocol.ESC_POS_TCP_9100, LocalPrinterTransportProtocol.LAN_KITCHEN_KDS ->
                    if (printerHost.trim().isEmpty() || printerHost.length > 253) {
                        return LocalPeripheralConfigError.MISSING_PRINTER_HOST
                    }
                LocalPrinterTransportProtocol.ESC_POS_USB, LocalPrinterTransportProtocol.ESC_POS_BLUETOOTH ->
                    if (printerDeviceEndpoint.trim().isEmpty() || printerDeviceEndpoint.length > 160) {
                        return LocalPeripheralConfigError.MISSING_PRINTER_ENDPOINT
                    }
            }
        }
        if (drawerOnTimeUnits !in 1..255 || drawerOffTimeUnits !in 1..255) {
            return LocalPeripheralConfigError.INVALID_DRAWER_PULSE_TIMING
        }
        if (drawerEnabled && (!printerEnabled || printerProtocol == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS)) {
            return LocalPeripheralConfigError.DRAWER_REQUIRES_ESC_POS_PRINTER
        }
        if (scannerPrefix.length > 16 || scannerSuffix.length > 16) {
            return LocalPeripheralConfigError.INVALID_SCANNER_AFFIX_LENGTH
        }
        if (scannerMaxInterKeystrokeMillis !in 1L..5_000L) {
            return LocalPeripheralConfigError.INVALID_SCANNER_BURST_DELAY
        }
        if (scannerEnabled && scannerProtocol == ScannerProtocolV1.SERIAL_ASCII_CDC && scannerSerialDevice.trim().isEmpty()) {
            return LocalPeripheralConfigError.MISSING_SCANNER_SERIAL_DEVICE
        }
        if (scaleEnabled) {
            when (scaleProtocol) {
                ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL, ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL ->
                    if (scaleLabelPrefix !in StandardEan13ScaleLabelRulesV1.STANDARD_PREFIXES) {
                        return LocalPeripheralConfigError.INVALID_SCALE_LABEL_PREFIX
                    }
                ScaleProtocolV1.SERIAL_CAS_CONTINUOUS, ScaleProtocolV1.SERIAL_TOLEDO_SICS -> {
                    if (scaleSerialDevice.trim().isEmpty()) {
                        return LocalPeripheralConfigError.MISSING_SCALE_SERIAL_DEVICE
                    }
                    if (scaleBaudRate !in setOf(1200, 2400, 4800, 9600, 19200, 38400, 57600, 115200)) {
                        return LocalPeripheralConfigError.INVALID_SCALE_BAUD_RATE
                    }
                }
            }
        }
        return null
    }

    /** Returns `null` when valid, or an actionable English error string when invalid. */
    fun validate(): String? = validateTyped()?.englishMessage()
}

/** Outcome of a real hardware printer or cash-drawer dispatch attempt. */
sealed interface LocalPeripheralActionResult {
    data class Acknowledged(val transportSummary: String, val bytesTransferred: Int) : LocalPeripheralActionResult
    data class Uncertain(val cause: LocalPeripheralUncertainCause, val detail: String) : LocalPeripheralActionResult
    data class FailedBeforeDispatch(val reason: String) : LocalPeripheralActionResult
}

/** Outcome of a live serial scale weight read attempt. */
sealed interface LocalLiveScaleReadResult {
    data class StableWeight(val reading: ScaleReadingV1) : LocalLiveScaleReadResult
    data class Rejected(val reason: ScaleDecodeFailureV1, val detail: String) : LocalLiveScaleReadResult
    data class Unavailable(val reason: String) : LocalLiveScaleReadResult
}

/** Static host capability summary for the Peripherals settings screen. */
data class LocalPeripheralDriverCapabilities(
    val platformFamily: PlatformFamily,
    val supportsTcpEscPos: Boolean,
    val supportsUsbEscPos: Boolean,
    val supportsBluetoothEscPos: Boolean,
    val supportsSerialScanner: Boolean,
    val supportsSerialScale: Boolean,
    val transportNotes: LocalText,
)

/**
 * Native peripheral hardware seam injected via [com.ukkera.pos.app.AppDependencies].
 *
 * Implementations provide genuine OS socket/USB/Bluetooth/serial drivers. Hardware failures or
 * uncertainties remain strictly separate from committed sales, refunds, and cash custody ledgers.
 */
interface LocalPeripheralHardwareGateway {
    val capabilities: LocalPeripheralDriverCapabilities
    val config: StateFlow<LocalPeripheralStationConfig>

    fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit>
    suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult
    suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult
    suspend fun readLiveScaleWeight(
        kilogramUnitId: DomainId,
        requirePositiveSaleWeight: Boolean = true,
    ): LocalLiveScaleReadResult

    suspend fun readSerialScannerLine(): ScannerDecodeResultV1? = null
    fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1>
    fun parseSerialScaleFrame(
        frameBytes: ByteArray,
        kilogramUnitId: DomainId,
        requirePositiveSaleWeight: Boolean = true,
    ): ScaleDecodeResultV1
}

/** Fail-closed default when no native peripheral driver is wired (e.g., training or headless tests). */
object UnavailableLocalPeripheralHardware : LocalPeripheralHardwareGateway {
    private val immutableConfig = MutableStateFlow(LocalPeripheralStationConfig()).asStateFlow()
    override val capabilities: LocalPeripheralDriverCapabilities
        get() = LocalPeripheralDriverCapabilities(
            platformFamily = PlatformFamily.DESKTOP,
            supportsTcpEscPos = false,
            supportsUsbEscPos = false,
            supportsBluetoothEscPos = false,
            supportsSerialScanner = false,
            supportsSerialScale = false,
            transportNotes = LocalText(
                english = "Native peripheral drivers are not attached on this device.",
                arabic = "تعريفات الملحقات غير متصلة على هذا الجهاز.",
            ),
        )
    override val config: StateFlow<LocalPeripheralStationConfig> = immutableConfig

    override fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit> =
        Result.failure(
            IllegalStateException("Native peripheral drivers are not attached on this composition."),
        )

    override suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult =
        LocalPeripheralActionResult.FailedBeforeDispatch("Native printer transport is not attached on this host.")

    override suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult =
        LocalPeripheralActionResult.FailedBeforeDispatch("Native cash drawer transport is not attached on this host.")

    override suspend fun readLiveScaleWeight(
        kilogramUnitId: DomainId,
        requirePositiveSaleWeight: Boolean,
    ): LocalLiveScaleReadResult =
        LocalLiveScaleReadResult.Unavailable("Native serial scale transport is not attached on this host.")

    override fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> = emptyList()

    override fun parseSerialScaleFrame(
        frameBytes: ByteArray,
        kilogramUnitId: DomainId,
        requirePositiveSaleWeight: Boolean,
    ): ScaleDecodeResultV1 = ScaleDecodeResultV1.Rejected(
        ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE,
        "Native serial scale parser is not attached on this host.",
    )
}
