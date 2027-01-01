package com.ukkera.pos.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.peripherals.EscPosReceiptBuilderV1
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalDrawerPin
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPeripheralUncertainCause
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.catalog.StandardEan13ScaleLabelRulesV1
import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PERIPHERAL_PAPER_WIDTH_COLUMNS = listOf(32, 42, 48)
private val PERIPHERAL_TCP_PROTOCOLS = setOf(
    LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
    LocalPrinterTransportProtocol.LAN_KITCHEN_KDS,
)
private val PERIPHERAL_ENDPOINT_PROTOCOLS = setOf(
    LocalPrinterTransportProtocol.ESC_POS_USB,
    LocalPrinterTransportProtocol.ESC_POS_BLUETOOTH,
)
private val PERIPHERAL_EAN13_SCALE_PROTOCOLS = setOf(
    ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL,
    ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL,
)
private val PERIPHERAL_SERIAL_SCALE_PROTOCOLS = setOf(
    ScaleProtocolV1.SERIAL_CAS_CONTINUOUS,
    ScaleProtocolV1.SERIAL_TOLEDO_SICS,
)
private val PERIPHERAL_VALID_SCALE_BAUD_RATES = listOf(1200, 2400, 4800, 9600, 19200, 38400, 57600, 115200)
private val PERIPHERAL_STANDARD_SCALE_PREFIXES = StandardEan13ScaleLabelRulesV1.STANDARD_PREFIXES.sorted()

/**
 * Bilingual English + Arabic RTL Station Peripherals Settings & Hardware Test section (#731).
 *
 * Organized into 3 clean tabs (`Printer & Drawer` | `Barcode Scanner` | `Weighing Scale`)
 * where disabled peripherals collapse to a single toggle + 1-line summary.
 *
 * Hardware tests and faults NEVER alter committed sales, refunds, or cash custody ledgers.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun LocalPeripheralsSettingsSection(
    gateway: LocalPeripheralHardwareGateway,
    branchName: String?,
    actorName: String?,
    onUnsavedChangesChanged: (Boolean) -> Unit = {},
) {
    val language = LocalAppLanguage.current
    val focusManager = LocalFocusManager.current

    val currentConfig by gateway.config.collectAsState()
    val caps = gateway.capabilities
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var lastSyncedConfig by remember { mutableStateOf(currentConfig) }
    var draft by remember { mutableStateOf(currentConfig) }
    var portInput by remember { mutableStateOf(currentConfig.printerPort.toString()) }
    var saveFeedback by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var busyAction by remember { mutableStateOf(false) }
    var hardwareTestFeedback by remember { mutableStateOf<String?>(null) }
    var hardwareTestCaution by remember { mutableStateOf(false) }
    var hardwareFeedbackSeq by remember { mutableIntStateOf(0) }

    var scanTestInput by remember { mutableStateOf("") }
    var scanTestFeedback by remember { mutableStateOf<String?>(null) }
    var scanTestCaution by remember { mutableStateOf(false) }
    var scanFeedbackSeq by remember { mutableIntStateOf(0) }
    var scanTestEnterHeld by remember { mutableStateOf(false) }
    val hardwareFeedbackRequester = remember { BringIntoViewRequester() }
    val scanFeedbackRequester = remember { BringIntoViewRequester() }
    val ltrTextStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)

    LaunchedEffect(hardwareFeedbackSeq) {
        if (hardwareFeedbackSeq > 0 && hardwareTestFeedback != null) {
            delay(60)
            hardwareFeedbackRequester.bringIntoView()
        }
    }
    LaunchedEffect(scanFeedbackSeq) {
        if (scanFeedbackSeq > 0 && scanTestFeedback != null) {
            delay(60)
            scanFeedbackRequester.bringIntoView()
        }
    }

    val showIosMfiNotice = caps.platformFamily == PlatformFamily.IOS &&
        (!caps.supportsUsbEscPos || !caps.supportsBluetoothEscPos)

    val hasUnsavedEdits = draft != lastSyncedConfig ||
        portInput != lastSyncedConfig.printerPort.toString()

    // Preserve unsaved operator edits against background gateway.config emissions.
    LaunchedEffect(currentConfig) {
        if (!hasUnsavedEdits) {
            draft = currentConfig
            portInput = currentConfig.printerPort.toString()
            lastSyncedConfig = currentConfig
        }
    }

    val currentOnUnsavedChangesChanged by rememberUpdatedState(onUnsavedChangesChanged)
    LaunchedEffect(hasUnsavedEdits) {
        currentOnUnsavedChangesChanged(hasUnsavedEdits)
    }
    DisposableEffect(Unit) {
        onDispose {
            currentOnUnsavedChangesChanged(false)
        }
    }

    val scanCoordinator = remember { LocalScanInputCoordinatorV1(currentConfig) }
    LaunchedEffect(draft) { scanCoordinator.updateConfig(draft) }

    fun applyConfig(): Boolean {
        val parsedPort = normalizeAsciiDigits(portInput.trim()).toIntOrNull()
        if (parsedPort == null) {
            saveError = posResolvedText(language, Res.string.pos_platform_printer_port_must_be_a_valid_integer_en, Res.string.pos_platform_printer_port_must_be_a_valid_integer_ar)
            saveFeedback = null
            return false
        }
        val candidate = draft.copy(
            printerHost = draft.printerHost.trim(),
            printerPort = parsedPort,
            printerDeviceEndpoint = draft.printerDeviceEndpoint.trim(),
            scannerSerialDevice = draft.scannerSerialDevice.trim(),
            scaleLabelPrefix = draft.scaleLabelPrefix.trim(),
            scaleSerialDevice = draft.scaleSerialDevice.trim(),
        )
        fun localizedValidationError(cfg: LocalPeripheralStationConfig): String? = when {
            cfg.printerPort !in 1..65_535 -> posResolvedText(language, Res.string.pos_platform_val_printer_port_range_en, Res.string.pos_platform_val_printer_port_range_ar)
            cfg.printerEnabled && cfg.printerProtocol in PERIPHERAL_TCP_PROTOCOLS &&
                (cfg.printerHost.isEmpty() || cfg.printerHost.length > 253) -> posResolvedText(language, Res.string.pos_platform_val_printer_host_required_en, Res.string.pos_platform_val_printer_host_required_ar)
            cfg.printerEnabled && cfg.printerProtocol in PERIPHERAL_ENDPOINT_PROTOCOLS &&
                (cfg.printerDeviceEndpoint.isEmpty() || cfg.printerDeviceEndpoint.length > 160) -> posResolvedText(language, Res.string.pos_platform_val_printer_endpoint_required_en, Res.string.pos_platform_val_printer_endpoint_required_ar)
            cfg.drawerEnabled && (!cfg.printerEnabled || cfg.printerProtocol == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS) -> posResolvedText(language, Res.string.pos_platform_val_drawer_requires_printer_en, Res.string.pos_platform_val_drawer_requires_printer_ar)
            cfg.scannerEnabled && cfg.scannerProtocol == ScannerProtocolV1.SERIAL_ASCII_CDC && cfg.scannerSerialDevice.isEmpty() -> posResolvedText(language, Res.string.pos_platform_val_scanner_serial_required_en, Res.string.pos_platform_val_scanner_serial_required_ar)
            cfg.scaleEnabled && cfg.scaleProtocol in PERIPHERAL_EAN13_SCALE_PROTOCOLS &&
                cfg.scaleLabelPrefix !in StandardEan13ScaleLabelRulesV1.STANDARD_PREFIXES -> posResolvedText(language, Res.string.pos_platform_val_scale_prefix_range_en, Res.string.pos_platform_val_scale_prefix_range_ar)
            cfg.scaleEnabled && cfg.scaleProtocol in PERIPHERAL_SERIAL_SCALE_PROTOCOLS &&
                cfg.scaleSerialDevice.isEmpty() -> posResolvedText(language, Res.string.pos_platform_val_scale_serial_required_en, Res.string.pos_platform_val_scale_serial_required_ar)
            cfg.scaleBaudRate !in PERIPHERAL_VALID_SCALE_BAUD_RATES -> posResolvedText(language, Res.string.pos_platform_val_scale_baud_range_en, Res.string.pos_platform_val_scale_baud_range_ar)
            else -> null
        }
        val result = gateway.updateConfig(candidate)
        return if (result.isSuccess) {
            draft = candidate
            portInput = candidate.printerPort.toString()
            lastSyncedConfig = candidate
            saveError = null
            saveFeedback = posResolvedText(language, Res.string.pos_platform_station_peripheral_settings_saved_en, Res.string.pos_platform_station_peripheral_settings_saved_ar)
            true
        } else {
            PosDiag.warn(
                component = "PeripheralsSettings",
                event = "config_save_rejected",
                message = result.exceptionOrNull()?.message ?: "Invalid peripheral configuration",
                error = result.exceptionOrNull(),
            )
            saveError = localizedValidationError(candidate)
                ?: posResolvedText(language, Res.string.pos_platform_invalid_peripheral_configuration_en, Res.string.pos_platform_invalid_peripheral_configuration_ar)
            saveFeedback = null
            hardwareTestFeedback = null
            false
        }
    }

    fun uncertainCauseLabel(cause: LocalPeripheralUncertainCause): String = when (cause) {
        LocalPeripheralUncertainCause.PAPER_OUT -> posResolvedText(language, Res.string.pos_platform_paper_out_en, Res.string.pos_platform_paper_out_ar)
        LocalPeripheralUncertainCause.CUTTER_FAULT -> posResolvedText(language, Res.string.pos_platform_cutter_fault_en, Res.string.pos_platform_cutter_fault_ar)
        LocalPeripheralUncertainCause.DISCONNECTED -> posResolvedText(language, Res.string.pos_platform_device_disconnected_en, Res.string.pos_platform_device_disconnected_ar)
        LocalPeripheralUncertainCause.LOST_RESPONSE -> posResolvedText(language, Res.string.pos_platform_no_confirmation_after_dispatch_en, Res.string.pos_platform_no_confirmation_after_dispatch_ar)
    }

    fun scaleFailureLabel(reason: ScaleDecodeFailureV1): String = when (reason) {
        ScaleDecodeFailureV1.EMPTY_FRAME -> posResolvedText(language, Res.string.pos_platform_empty_scale_frame_en, Res.string.pos_platform_empty_scale_frame_ar)
        ScaleDecodeFailureV1.FRAME_TOO_LONG -> posResolvedText(language, Res.string.pos_platform_scale_frame_too_long_en, Res.string.pos_platform_scale_frame_too_long_ar)
        ScaleDecodeFailureV1.INVALID_UTF8 -> posResolvedText(language, Res.string.pos_platform_invalid_scale_encoding_en, Res.string.pos_platform_invalid_scale_encoding_ar)
        ScaleDecodeFailureV1.MALFORMED_FRAME -> posResolvedText(language, Res.string.pos_platform_malformed_scale_reading_en, Res.string.pos_platform_malformed_scale_reading_ar)
        ScaleDecodeFailureV1.UNSTABLE_WEIGHT -> posResolvedText(language, Res.string.pos_platform_weight_not_yet_stable_en, Res.string.pos_platform_weight_not_yet_stable_ar)
        ScaleDecodeFailureV1.OVERLOAD -> posResolvedText(language, Res.string.pos_platform_scale_overload_en, Res.string.pos_platform_scale_overload_ar)
        ScaleDecodeFailureV1.UNDERLOAD -> posResolvedText(language, Res.string.pos_platform_scale_underload_en, Res.string.pos_platform_scale_underload_ar)
        ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE -> posResolvedText(language, Res.string.pos_platform_scale_busy_or_not_ready_en, Res.string.pos_platform_scale_busy_or_not_ready_ar)
        ScaleDecodeFailureV1.NON_POSITIVE_SALE_WEIGHT -> posResolvedText(language, Res.string.pos_platform_weight_must_be_greater_than_zero_en, Res.string.pos_platform_weight_must_be_greater_than_zero_ar)
        ScaleDecodeFailureV1.UNSUPPORTED_UNIT -> posResolvedText(language, Res.string.pos_platform_unsupported_weight_unit_en, Res.string.pos_platform_unsupported_weight_unit_ar)
    }

    fun formatActionResult(result: LocalPeripheralActionResult): Pair<String, Boolean> = when (result) {
        is LocalPeripheralActionResult.Acknowledged -> posResolvedText(language, Res.string.pos_platform_acknowledged_by_bytes_sent_en, Res.string.pos_platform_acknowledged_by_bytes_sent_ar, result.transportSummary, result.bytesTransferred, BilingualRtlFormatting.isolateCode(result.transportSummary), BilingualRtlFormatting.isolateCode(result.bytesTransferred.toString())) to false
        is LocalPeripheralActionResult.Uncertain -> {
            PosDiag.warn(
                component = "PeripheralsSettings",
                event = "hardware_test_uncertain",
                message = result.detail,
                fields = mapOf("cause" to result.cause.name),
            )
            posResolvedText(
                language,
                Res.string.pos_platform_uncertain_hardware_outcome_localized_en,
                Res.string.pos_platform_uncertain_hardware_outcome_localized_ar,
                uncertainCauseLabel(result.cause),
            ) to true
        }
        is LocalPeripheralActionResult.FailedBeforeDispatch -> {
            PosDiag.warn(
                component = "PeripheralsSettings",
                event = "hardware_test_failed_before_dispatch",
                message = result.reason,
            )
            posResolvedText(
                language,
                Res.string.pos_platform_failed_before_dispatch_localized_en,
                Res.string.pos_platform_failed_before_dispatch_localized_ar,
            ) to true
        }
    }

    fun runTestPrint() {
        focusManager.clearFocus()
        if (!applyConfig()) return
        busyAction = true
        hardwareTestFeedback = null
        scope.launch {
            try {
                val doc = EscPosReceiptBuilderV1.sampleBilingualTestReceipt(
                    branchNameEn = branchName.orEmpty().ifBlank { "Ukkera POS Branch" },
                    cashierName = actorName.orEmpty().ifBlank { "Station Test" },
                    timestampUtc = EscPosReceiptBuilderV1.formatReceiptUtcTimestamp(),
                )
                val (msg, caution) = formatActionResult(gateway.printReceipt(doc))
                hardwareTestFeedback = msg
                hardwareTestCaution = caution
                hardwareFeedbackSeq++
            } finally {
                busyAction = false
            }
        }
    }

    fun runTestDrawerKick() {
        focusManager.clearFocus()
        if (!applyConfig()) return
        busyAction = true
        hardwareTestFeedback = null
        scope.launch {
            try {
                val (msg, caution) = formatActionResult(
                    gateway.kickCashDrawer("Hardware test pulse (no cash movement)"),
                )
                hardwareTestFeedback = msg
                hardwareTestCaution = caution
                hardwareFeedbackSeq++
            } finally {
                busyAction = false
            }
        }
    }

    fun runTestLiveScale() {
        focusManager.clearFocus()
        if (!applyConfig()) return
        busyAction = true
        hardwareTestFeedback = null
        scope.launch {
            try {
                when (val read = gateway.readLiveScaleWeight(LocalScanInputCoordinatorV1.DEFAULT_KILOGRAM_UNIT_ID)) {
                    is LocalLiveScaleReadResult.StableWeight -> {
                        hardwareTestCaution = false
                        val kgText = formatMicroKg(read.reading.canonicalKgQuantity.scaled)
                        hardwareTestFeedback = posResolvedText(language, Res.string.pos_platform_stable_scale_weight_kg_en, Res.string.pos_platform_stable_scale_weight_kg_ar, kgText, read.reading.protocol.name, BilingualRtlFormatting.isolateCode("$kgText kg"))
                    }
                    is LocalLiveScaleReadResult.Rejected -> {
                        hardwareTestCaution = true
                        hardwareTestFeedback = posResolvedText(language, Res.string.pos_platform_scale_reading_rejected_en, Res.string.pos_platform_scale_reading_rejected_ar, scaleFailureLabel(read.reason), read.detail, BilingualRtlFormatting.isolateCode(read.detail))
                    }
                    is LocalLiveScaleReadResult.Unavailable -> {
                        hardwareTestCaution = true
                        hardwareTestFeedback = posResolvedText(language, Res.string.pos_platform_scale_unavailable_en, Res.string.pos_platform_scale_unavailable_ar, read.reason, BilingualRtlFormatting.isolateCode(read.reason))
                    }
                }
                hardwareFeedbackSeq++
            } finally {
                busyAction = false
            }
        }
    }

    fun runScanTest() {
        focusManager.clearFocus()
        scanCoordinator.updateConfig(draft)
        when (val decoded = scanCoordinator.decodeSubmittedInput(scanTestInput)) {
            is LocalDecodedScanV1.StandardBarcode -> {
                scanTestCaution = false
                scanTestFeedback = posResolvedText(language, Res.string.pos_platform_standard_barcode_decoded_leading_zer_en, Res.string.pos_platform_standard_barcode_decoded_leading_zer_ar, decoded.barcode.original, BilingualRtlFormatting.isolateCode(decoded.barcode.original))
            }
            is LocalDecodedScanV1.ScaleEmbeddedWeight -> {
                scanTestCaution = false
                val kgText = formatMicroKg(decoded.weightKg.scaled)
                scanTestFeedback = posResolvedText(language, Res.string.pos_platform_ean_13_weight_label_prefix_plu_kg_g_en, Res.string.pos_platform_ean_13_weight_label_prefix_plu_kg_g_ar, decoded.prefixDigits, decoded.itemCode, kgText, decoded.weightGrams, BilingualRtlFormatting.isolateCode(decoded.prefixDigits), BilingualRtlFormatting.isolateCode(decoded.itemCode), BilingualRtlFormatting.isolateCode("$kgText kg"))
            }
            is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                scanTestCaution = false
                scanTestFeedback = posResolvedText(language, Res.string.pos_platform_ean_13_price_label_prefix_plu_minor_en, Res.string.pos_platform_ean_13_price_label_prefix_plu_minor_ar, decoded.prefixDigits, decoded.itemCode, decoded.priceMinor, BilingualRtlFormatting.isolateCode(decoded.prefixDigits), BilingualRtlFormatting.isolateCode(decoded.itemCode), BilingualRtlFormatting.isolateCode(decoded.priceMinor.toString()))
            }
            is LocalDecodedScanV1.Rejected -> {
                scanTestCaution = true
                scanTestFeedback = posResolvedText(language, Res.string.pos_platform_scan_rejected_en, Res.string.pos_platform_scan_rejected_ar, decoded.code, decoded.detail, BilingualRtlFormatting.isolateCode(decoded.code), BilingualRtlFormatting.isolateCode(decoded.detail))
            }
        }
        scanFeedbackSeq++
    }

    val tabs = listOf(
        PosTabItem(
            id = "printer",
            label = posText(Res.string.pos_w12_b1_periph_tab_printer_en, Res.string.pos_w12_b1_periph_tab_printer_ar),
            glyph = Glyph.PRINTER,
        ),
        PosTabItem(
            id = "scanner",
            label = posText(Res.string.pos_w12_b1_periph_tab_scanner_en, Res.string.pos_w12_b1_periph_tab_scanner_ar),
            glyph = Glyph.SEARCH,
        ),
        PosTabItem(
            id = "scale",
            label = posText(Res.string.pos_w12_b1_periph_tab_scale_en, Res.string.pos_w12_b1_periph_tab_scale_ar),
            glyph = Glyph.SETTINGS,
        ),
    )

    val scalePrefixOptions = remember(language) {
        PERIPHERAL_STANDARD_SCALE_PREFIXES.map { prefix ->
            val displayPrefix = if (language == AppLanguage.ARABIC) BilingualRtlFormatting.isolateCode(prefix) else prefix
            PosDropdownOption(
                value = prefix,
                label = posResolvedText(language, Res.string.pos_w12_b1_periph_prefix_option_en, Res.string.pos_w12_b1_periph_prefix_option_ar, displayPrefix),
            )
        }
    }

    val scaleBaudOptions = remember(language) {
        PERIPHERAL_VALID_SCALE_BAUD_RATES.map { baud ->
            val displayBaud = if (language == AppLanguage.ARABIC) BilingualRtlFormatting.isolateCode(baud.toString()) else baud.toString()
            PosDropdownOption(
                value = baud,
                label = posResolvedText(language, Res.string.pos_w12_b1_periph_baud_option_en, Res.string.pos_w12_b1_periph_baud_option_ar, displayBaud),
            )
        }
    }

    PosCard(
        modifier = Modifier
            .testTag(PosTestTags.PERIPHERALS_SECTION)
            .spotlightAnchor(TrainingAnchorIds.SETTINGS_HARDWARE),
        padding = PaddingValues(16.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CardHeading(
                title = posText(Res.string.pos_platform_station_peripherals_hardware_tests_en, Res.string.pos_platform_station_peripherals_hardware_tests_ar),
                subtitle = posText(Res.string.pos_platform_connect_receipt_printers_cash_drawer_en, Res.string.pos_platform_connect_receipt_printers_cash_drawer_ar),
            )
            StatusPill(
                text = posText(Res.string.pos_platform_hardware_tests_only_en, Res.string.pos_platform_hardware_tests_only_ar),
                info = true,
            )
        }

        if (!showIosMfiNotice) {
            ExpandableDetailsSection(
                title = posText(Res.string.pos_platform_supported_drivers_protocols_en, Res.string.pos_platform_supported_drivers_protocols_ar),
                initiallyExpanded = false,
            ) {
                Text(
                    language.text(caps.transportNotes),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }

        if (showIosMfiNotice) {
            val ios = BilingualRtlFormatting.isolateCode("iOS")
            val tcp = BilingualRtlFormatting.isolateCode("TCP/IP 9100")
            val hid = BilingualRtlFormatting.isolateCode("HID")
            val ean13 = BilingualRtlFormatting.isolateCode("EAN-13")
            val mfi = BilingualRtlFormatting.isolateCode("Apple MFi ExternalAccessory")
            ExpandableDetailsSection(
                title = posText(Res.string.pos_platform_ios_hardware_compatibility_en, Res.string.pos_platform_ios_hardware_compatibility_ar, ios),
                subtitle = posText(Res.string.pos_platform_lan_tcp_ip_9100_printers_hid_scanner_en, Res.string.pos_platform_lan_tcp_ip_9100_printers_hid_scanner_ar, tcp, hid, ean13),
                initiallyExpanded = false,
            ) {
                Notice(
                    posText(Res.string.pos_platform_ios_hardware_note_use_lan_tcp_ip_910_en, Res.string.pos_platform_ios_hardware_note_use_lan_tcp_ip_910_ar, ios, tcp, hid, ean13, mfi),
                    info = true,
                )
            }
        }

        PosTabBar(
            tabs = tabs,
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it },
            scrollable = false,
        )

        PosFixedProgressSlot(visible = busyAction)
        saveError?.let { err ->
            Notice(
                err,
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                code = "POS-HW-003",
                screen = "peripherals.settings.section",
            )
        }
        saveFeedback?.let { msg ->
            Notice(
                msg,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        hardwareTestFeedback?.let { feedback ->
            Notice(
                feedback,
                caution = hardwareTestCaution,
                modifier = Modifier
                    .bringIntoViewRequester(hardwareFeedbackRequester)
                    .semantics {
                        liveRegion = if (hardwareTestCaution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                    },
                code = "POS-HW-002",
                screen = "peripherals.settings.section",
            )
        }

        when (selectedTab) {
            0 -> {
                // --- Tab 1: Thermal Printer & Cash Drawer ---
                PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            posText(Res.string.pos_platform_thermal_receipt_kitchen_printer_cash_en, Res.string.pos_platform_thermal_receipt_kitchen_printer_cash_ar),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(
                            text = if (draft.printerEnabled) posText(Res.string.pos_platform_enabled_en, Res.string.pos_platform_enabled_ar) else posText(Res.string.pos_platform_off_en, Res.string.pos_platform_off_ar),
                            caution = !draft.printerEnabled,
                        )
                    }
                    PeripheralCheckRow(
                        label = posText(Res.string.pos_platform_enable_thermal_printer_on_this_stati_en, Res.string.pos_platform_enable_thermal_printer_on_this_stati_ar),
                        checked = draft.printerEnabled,
                        enabled = !busyAction,
                        onCheckedChange = { checked ->
                            draft = draft.copy(
                                printerEnabled = checked,
                                drawerEnabled = if (!checked) false else draft.drawerEnabled,
                            )
                        },
                    )
                    if (!draft.printerEnabled) {
                        Text(
                            posText(Res.string.pos_w12_b1_periph_printer_off_summary_en, Res.string.pos_w12_b1_periph_printer_off_summary_ar),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                posText(Res.string.pos_platform_printer_connection_en, Res.string.pos_platform_printer_connection_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                LocalPrinterTransportProtocol.entries.forEach { proto ->
                                    val supported = when (proto) {
                                        LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
                                        LocalPrinterTransportProtocol.LAN_KITCHEN_KDS,
                                        -> caps.supportsTcpEscPos
                                        LocalPrinterTransportProtocol.ESC_POS_USB -> caps.supportsUsbEscPos
                                        LocalPrinterTransportProtocol.ESC_POS_BLUETOOTH -> caps.supportsBluetoothEscPos
                                    }
                                    val label = when (proto) {
                                        LocalPrinterTransportProtocol.ESC_POS_TCP_9100 -> posResolvedText(language, Res.string.pos_platform_tcp_ip_9100_esc_pos_en, Res.string.pos_platform_tcp_ip_9100_esc_pos_ar)
                                        LocalPrinterTransportProtocol.ESC_POS_USB -> posText(Res.string.pos_platform_usb_esc_pos_en, Res.string.pos_platform_usb_esc_pos_ar)
                                        LocalPrinterTransportProtocol.ESC_POS_BLUETOOTH -> posResolvedText(language, Res.string.pos_platform_bluetooth_spp_en, Res.string.pos_platform_bluetooth_spp_ar)
                                        LocalPrinterTransportProtocol.LAN_KITCHEN_KDS -> posResolvedText(language, Res.string.pos_platform_lan_kitchen_kds_en, Res.string.pos_platform_lan_kitchen_kds_ar)
                                    }
                                    PosChip(
                                        selected = draft.printerProtocol == proto,
                                        enabled = !busyAction && (supported || draft.printerProtocol == proto),
                                        onClick = {
                                            draft = draft.copy(
                                                printerProtocol = proto,
                                                drawerEnabled = if (proto == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS) false else draft.drawerEnabled,
                                            )
                                        },
                                        label = label,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                        }
                        if (draft.printerProtocol == LocalPrinterTransportProtocol.ESC_POS_TCP_9100 ||
                            draft.printerProtocol == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS
                        ) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val stackFields = maxWidth < 460.dp
                                val hostField: @Composable (Modifier) -> Unit = { mod ->
                                    OutlinedTextField(
                                        value = draft.printerHost,
                                        onValueChange = { draft = draft.copy(printerHost = it.take(253)) },
                                        enabled = !busyAction,
                                        label = { Text(posText(Res.string.pos_platform_printer_ip_hostname_en, Res.string.pos_platform_printer_ip_hostname_ar)) },
                                        singleLine = true,
                                        textStyle = ltrTextStyle,
                                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                                        modifier = mod,
                                    )
                                }
                                val portField: @Composable (Modifier) -> Unit = { mod ->
                                    OutlinedTextField(
                                        value = portInput,
                                        onValueChange = { portInput = it.filter { ch -> ch.isDigit() }.take(5) },
                                        enabled = !busyAction,
                                        label = { Text(posText(Res.string.pos_platform_port_en, Res.string.pos_platform_port_ar)) },
                                        singleLine = true,
                                        textStyle = ltrTextStyle,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false),
                                        modifier = mod,
                                    )
                                }
                                if (stackFields) {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        hostField(Modifier.fillMaxWidth())
                                        portField(Modifier.fillMaxWidth())
                                    }
                                } else {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        hostField(Modifier.weight(2f))
                                        portField(Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = draft.printerDeviceEndpoint,
                                onValueChange = { draft = draft.copy(printerDeviceEndpoint = it.take(160)) },
                                enabled = !busyAction,
                                label = {
                                    Text(
                                        if (draft.printerProtocol == LocalPrinterTransportProtocol.ESC_POS_USB) {
                                            posText(Res.string.pos_platform_usb_device_path_or_vid_pid_e_g_dev_u_en, Res.string.pos_platform_usb_device_path_or_vid_pid_e_g_dev_u_ar)
                                        } else if (caps.platformFamily == PlatformFamily.DESKTOP) {
                                            val spp = BilingualRtlFormatting.isolateCode("SPP")
                                            val rfcomm0 = BilingualRtlFormatting.isolateCode("/dev/rfcomm0")
                                            val macCu = BilingualRtlFormatting.isolateCode("/dev/cu.*")
                                            val com3 = BilingualRtlFormatting.isolateCode("COM3")
                                            posText(Res.string.pos_platform_bluetooth_spp_os_serial_port_e_g_dev_en, Res.string.pos_platform_bluetooth_spp_os_serial_port_e_g_dev_ar, spp, rfcomm0, macCu, com3)
                                        } else {
                                            posText(Res.string.pos_platform_bluetooth_mac_address_e_g_00_11_22_3_en, Res.string.pos_platform_bluetooth_mac_address_e_g_00_11_22_3_ar)
                                        },
                                    )
                                },
                                supportingText = {
                                    Text(
                                        if (draft.printerProtocol == LocalPrinterTransportProtocol.ESC_POS_USB) {
                                            posText(Res.string.pos_w17_hw_path_helper_usb_en, Res.string.pos_w17_hw_path_helper_usb_ar)
                                        } else {
                                            posText(Res.string.pos_w17_hw_path_helper_bt_en, Res.string.pos_w17_hw_path_helper_bt_ar)
                                        },
                                    )
                                },
                                singleLine = true,
                                textStyle = ltrTextStyle,
                                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                posText(Res.string.pos_platform_paper_width_en, Res.string.pos_platform_paper_width_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PERIPHERAL_PAPER_WIDTH_COLUMNS.forEach { cols ->
                                    val label = when (cols) {
                                        32 -> posResolvedText(language, Res.string.pos_platform_s_58_mm_32_cols_en, Res.string.pos_platform_s_58_mm_32_cols_ar)
                                        42 -> posResolvedText(language, Res.string.pos_platform_s_80_mm_42_cols_en, Res.string.pos_platform_s_80_mm_42_cols_ar)
                                        else -> posResolvedText(language, Res.string.pos_platform_s_80_mm_wide_48_cols_en, Res.string.pos_platform_s_80_mm_wide_48_cols_ar)
                                    }
                                    PosChip(
                                        selected = draft.printerColumns == cols,
                                        enabled = !busyAction,
                                        onClick = { draft = draft.copy(printerColumns = cols) },
                                        label = label,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                        }

                        PeripheralCheckRow(
                            label = posText(Res.string.pos_platform_enable_rj_11_cash_drawer_kick_via_es_en, Res.string.pos_platform_enable_rj_11_cash_drawer_kick_via_es_ar),
                            checked = draft.drawerEnabled,
                            enabled = !busyAction && draft.printerEnabled && draft.printerProtocol != LocalPrinterTransportProtocol.LAN_KITCHEN_KDS,
                            onCheckedChange = { draft = draft.copy(drawerEnabled = it) },
                        )
                        if (draft.drawerEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    posText(Res.string.pos_platform_drawer_pin_en, Res.string.pos_platform_drawer_pin_ar),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Muted,
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LocalDrawerPin.entries.forEach { pin ->
                                        PosChip(
                                            selected = draft.drawerPin == pin,
                                            enabled = !busyAction,
                                            onClick = { draft = draft.copy(drawerPin = pin) },
                                            label = if (pin == LocalDrawerPin.PIN_2) {
                                                posResolvedText(language, Res.string.pos_platform_rj_11_pin_2_en, Res.string.pos_platform_rj_11_pin_2_ar)
                                            } else {
                                                posResolvedText(language, Res.string.pos_platform_rj_11_pin_5_en, Res.string.pos_platform_rj_11_pin_5_ar)
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_platform_save_peripheral_settings_en, Res.string.pos_platform_save_peripheral_settings_ar),
                            glyph = Glyph.CHECK,
                            onClick = { applyConfig() },
                            enabled = !busyAction,
                            modifier = Modifier.testTag(PosTestTags.PERIPHERALS_SAVE_BUTTON),
                        )
                        if (draft.printerEnabled) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_hw_test_print_btn_en, Res.string.pos_w17_hw_test_print_btn_ar),
                                onClick = ::runTestPrint,
                                enabled = !busyAction && draft.printerEnabled,
                                glyph = Glyph.PRINTER,
                                modifier = Modifier.testTag(PosTestTags.PERIPHERALS_TEST_PRINT_BUTTON),
                            )
                            if (draft.drawerEnabled) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_w17_hw_test_drawer_btn_en, Res.string.pos_w17_hw_test_drawer_btn_ar),
                                    onClick = ::runTestDrawerKick,
                                    enabled = !busyAction && draft.drawerEnabled,
                                    glyph = Glyph.WALLET,
                                    modifier = Modifier.testTag(PosTestTags.PERIPHERALS_TEST_DRAWER_BUTTON),
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                // --- Tab 2: Barcode Scanner ---
                PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            posText(Res.string.pos_platform_barcode_scanner_en, Res.string.pos_platform_barcode_scanner_ar),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(
                            text = if (draft.scannerEnabled) posText(Res.string.pos_admin_enabled_en, Res.string.pos_admin_enabled_ar) else posText(Res.string.pos_platform_off_f0264a_en, Res.string.pos_platform_off_f0264a_ar),
                            caution = !draft.scannerEnabled,
                        )
                    }
                    PeripheralCheckRow(
                        label = posText(Res.string.pos_platform_enable_barcode_scanner_decoding_pres_en, Res.string.pos_platform_enable_barcode_scanner_decoding_pres_ar),
                        checked = draft.scannerEnabled,
                        enabled = !busyAction,
                        onCheckedChange = { draft = draft.copy(scannerEnabled = it) },
                    )
                    if (!draft.scannerEnabled) {
                        Text(
                            posText(Res.string.pos_w12_b1_periph_scanner_off_summary_en, Res.string.pos_w12_b1_periph_scanner_off_summary_ar),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                posText(Res.string.pos_platform_scanner_connection_en, Res.string.pos_platform_scanner_connection_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ScannerProtocolV1.entries.forEach { proto ->
                                    val supported = proto == ScannerProtocolV1.HID_KEYBOARD_WEDGE || caps.supportsSerialScanner
                                    PosChip(
                                        selected = draft.scannerProtocol == proto,
                                        enabled = !busyAction && (supported || draft.scannerProtocol == proto),
                                        onClick = { draft = draft.copy(scannerProtocol = proto) },
                                        label = if (proto == ScannerProtocolV1.HID_KEYBOARD_WEDGE) {
                                            posResolvedText(language, Res.string.pos_w17_hw_scanner_hid_en, Res.string.pos_w17_hw_scanner_hid_ar)
                                        } else {
                                            posResolvedText(language, Res.string.pos_w17_hw_scanner_usb_en, Res.string.pos_w17_hw_scanner_usb_ar)
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                posText(Res.string.pos_platform_scan_terminator_en, Res.string.pos_platform_scan_terminator_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ScannerLineTerminatorV1.entries.forEach { term ->
                                    val termLabel = when (term) {
                                        ScannerLineTerminatorV1.CR -> posResolvedText(language, Res.string.pos_platform_cr_enter_en, Res.string.pos_platform_cr_enter_ar)
                                        ScannerLineTerminatorV1.LF -> posResolvedText(language, Res.string.pos_platform_lf_newline_en, Res.string.pos_platform_lf_newline_ar)
                                        ScannerLineTerminatorV1.CRLF -> posText(Res.string.pos_platform_cr_lf_en, Res.string.pos_platform_cr_lf_ar)
                                        ScannerLineTerminatorV1.CR_OR_LF -> posResolvedText(language, Res.string.pos_platform_cr_or_lf_auto_en, Res.string.pos_platform_cr_or_lf_auto_ar)
                                        ScannerLineTerminatorV1.TAB -> posResolvedText(language, Res.string.pos_platform_tab_en, Res.string.pos_platform_tab_ar)
                                    }
                                    PosChip(
                                        selected = draft.scannerTerminator == term,
                                        enabled = !busyAction,
                                        onClick = { draft = draft.copy(scannerTerminator = term) },
                                        label = termLabel,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                        }
                        if (draft.scannerProtocol == ScannerProtocolV1.SERIAL_ASCII_CDC) {
                            OutlinedTextField(
                                value = draft.scannerSerialDevice,
                                onValueChange = { draft = draft.copy(scannerSerialDevice = it.take(160)) },
                                enabled = !busyAction,
                                label = { Text(posText(Res.string.pos_platform_scanner_serial_usb_cdc_device_path_en, Res.string.pos_platform_scanner_serial_usb_cdc_device_path_ar)) },
                                supportingText = { Text(posText(Res.string.pos_w17_hw_path_helper_serial_en, Res.string.pos_w17_hw_path_helper_serial_ar)) },
                                singleLine = true,
                                textStyle = ltrTextStyle,
                                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        ExpandableDetailsSection(
                            title = posText(Res.string.pos_w12_b1_periph_scanner_advanced_en, Res.string.pos_w12_b1_periph_scanner_advanced_ar),
                            subtitle = posText(Res.string.pos_w12_b1_periph_scanner_advanced_sub_en, Res.string.pos_w12_b1_periph_scanner_advanced_sub_ar),
                            initiallyExpanded = false,
                        ) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val stackFields = maxWidth < 460.dp
                                val prefixField: @Composable (Modifier) -> Unit = { mod ->
                                    OutlinedTextField(
                                        value = draft.scannerPrefix,
                                        onValueChange = { draft = draft.copy(scannerPrefix = it.take(16)) },
                                        enabled = !busyAction,
                                        label = { Text(posText(Res.string.pos_platform_optional_prefix_en, Res.string.pos_platform_optional_prefix_ar)) },
                                        singleLine = true,
                                        textStyle = ltrTextStyle,
                                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                                        modifier = mod,
                                    )
                                }
                                val suffixField: @Composable (Modifier) -> Unit = { mod ->
                                    OutlinedTextField(
                                        value = draft.scannerSuffix,
                                        onValueChange = { draft = draft.copy(scannerSuffix = it.take(16)) },
                                        enabled = !busyAction,
                                        label = { Text(posText(Res.string.pos_platform_optional_suffix_en, Res.string.pos_platform_optional_suffix_ar)) },
                                        singleLine = true,
                                        textStyle = ltrTextStyle,
                                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                                        modifier = mod,
                                    )
                                }
                                if (stackFields) {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        prefixField(Modifier.fillMaxWidth())
                                        suffixField(Modifier.fillMaxWidth())
                                    }
                                } else {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        prefixField(Modifier.weight(1f))
                                        suffixField(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_platform_save_peripheral_settings_en, Res.string.pos_platform_save_peripheral_settings_ar),
                            glyph = Glyph.CHECK,
                            onClick = { applyConfig() },
                            enabled = !busyAction,
                            modifier = Modifier.testTag(PosTestTags.PERIPHERALS_SAVE_BUTTON),
                        )
                    }
                }
            }

            else -> {
                // --- Tab 3: Weighing Scale ---
                PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            posText(Res.string.pos_w17_hw_scale_card_title_en, Res.string.pos_w17_hw_scale_card_title_ar),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(
                            text = if (draft.scaleEnabled) posText(Res.string.pos_admin_enabled_en, Res.string.pos_admin_enabled_ar) else posText(Res.string.pos_platform_off_f0264a_en, Res.string.pos_platform_off_f0264a_ar),
                            caution = !draft.scaleEnabled,
                        )
                    }
                    PeripheralCheckRow(
                        label = posText(Res.string.pos_platform_enable_scale_integration_en, Res.string.pos_platform_enable_scale_integration_ar),
                        checked = draft.scaleEnabled,
                        enabled = !busyAction,
                        onCheckedChange = { draft = draft.copy(scaleEnabled = it) },
                    )
                    if (!draft.scaleEnabled) {
                        Text(
                            posText(Res.string.pos_w12_b1_periph_scale_off_summary_en, Res.string.pos_w12_b1_periph_scale_off_summary_ar),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                posText(Res.string.pos_platform_scale_mode_en, Res.string.pos_platform_scale_mode_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ScaleProtocolV1.entries.forEach { proto ->
                                    val supported = proto == ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL ||
                                        proto == ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL ||
                                        caps.supportsSerialScale
                                    val label = when (proto) {
                                        ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL -> posResolvedText(language, Res.string.pos_w17_hw_scale_weight_barcode_en, Res.string.pos_w17_hw_scale_weight_barcode_ar)
                                        ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL -> posResolvedText(language, Res.string.pos_w17_hw_scale_price_barcode_en, Res.string.pos_w17_hw_scale_price_barcode_ar)
                                        ScaleProtocolV1.SERIAL_CAS_CONTINUOUS -> posResolvedText(language, Res.string.pos_w17_hw_scale_cas_en, Res.string.pos_w17_hw_scale_cas_ar)
                                        ScaleProtocolV1.SERIAL_TOLEDO_SICS -> posResolvedText(language, Res.string.pos_w17_hw_scale_toledo_en, Res.string.pos_w17_hw_scale_toledo_ar)
                                    }
                                    PosChip(
                                        selected = draft.scaleProtocol == proto,
                                        enabled = !busyAction && (supported || draft.scaleProtocol == proto),
                                        onClick = { draft = draft.copy(scaleProtocol = proto) },
                                        label = label,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                        }
                        if (draft.scaleProtocol in PERIPHERAL_EAN13_SCALE_PROTOCOLS) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val stackFields = maxWidth < 460.dp
                                val eanPrefixField: @Composable (Modifier) -> Unit = { mod ->
                                    PosDropdownField(
                                        selected = draft.scaleLabelPrefix,
                                        options = scalePrefixOptions,
                                        onSelect = { draft = draft.copy(scaleLabelPrefix = it) },
                                        label = posText(Res.string.pos_platform_prefix_short_en, Res.string.pos_platform_prefix_short_ar),
                                        supportingText = posText(Res.string.pos_platform_prefix_range_hint_en, Res.string.pos_platform_prefix_range_hint_ar),
                                        enabled = !busyAction,
                                        searchableThreshold = 20,
                                        modifier = mod,
                                    )
                                }
                                val checkDigitRow: @Composable (Modifier) -> Unit = { mod ->
                                    PeripheralCheckRow(
                                        label = posText(Res.string.pos_platform_internal_payload_check_digit_en, Res.string.pos_platform_internal_payload_check_digit_ar),
                                        checked = draft.scaleLabelHasInternalCheckDigit,
                                        enabled = !busyAction,
                                        onCheckedChange = { draft = draft.copy(scaleLabelHasInternalCheckDigit = it) },
                                        modifier = mod,
                                    )
                                }
                                if (stackFields) {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        eanPrefixField(Modifier.fillMaxWidth())
                                        checkDigitRow(Modifier.fillMaxWidth())
                                    }
                                } else {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        eanPrefixField(Modifier.weight(1f))
                                        checkDigitRow(Modifier.weight(2f))
                                    }
                                }
                            }
                        } else {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val stackFields = maxWidth < 460.dp
                                val scalePathField: @Composable (Modifier) -> Unit = { mod ->
                                    OutlinedTextField(
                                        value = draft.scaleSerialDevice,
                                        onValueChange = { draft = draft.copy(scaleSerialDevice = it.take(160)) },
                                        enabled = !busyAction,
                                        label = { Text(posText(Res.string.pos_platform_scale_serial_device_path_en, Res.string.pos_platform_scale_serial_device_path_ar)) },
                                        supportingText = { Text(posText(Res.string.pos_w17_hw_path_helper_serial_en, Res.string.pos_w17_hw_path_helper_serial_ar)) },
                                        singleLine = true,
                                        textStyle = ltrTextStyle,
                                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                                        modifier = mod,
                                    )
                                }
                                val baudField: @Composable (Modifier) -> Unit = { mod ->
                                    PosDropdownField(
                                        selected = draft.scaleBaudRate,
                                        options = scaleBaudOptions,
                                        onSelect = { draft = draft.copy(scaleBaudRate = it) },
                                        label = posText(Res.string.pos_platform_baud_en, Res.string.pos_platform_baud_ar),
                                        enabled = !busyAction,
                                        searchableThreshold = 20,
                                        modifier = mod,
                                    )
                                }
                                if (stackFields) {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        scalePathField(Modifier.fillMaxWidth())
                                        baudField(Modifier.fillMaxWidth())
                                    }
                                } else {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        scalePathField(Modifier.weight(2f))
                                        baudField(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_platform_save_peripheral_settings_en, Res.string.pos_platform_save_peripheral_settings_ar),
                            glyph = Glyph.CHECK,
                            onClick = { applyConfig() },
                            enabled = !busyAction,
                            modifier = Modifier.testTag(PosTestTags.PERIPHERALS_SAVE_BUTTON),
                        )
                        if (draft.scaleEnabled && draft.scaleProtocol in PERIPHERAL_SERIAL_SCALE_PROTOCOLS) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_hw_test_scale_btn_en, Res.string.pos_w17_hw_test_scale_btn_ar),
                                onClick = ::runTestLiveScale,
                                enabled = !busyAction,
                                glyph = Glyph.REFRESH,
                            )
                        }
                    }
                }
            }
        }

        // --- Compact Shared Live Scanner & EAN-13 Scale Label Test ---
        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
            Text(
                posText(Res.string.pos_platform_live_scanner_ean_13_scale_label_test_en, Res.string.pos_platform_live_scanner_ean_13_scale_label_test_ar),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            OutlinedTextField(
                value = scanTestInput,
                onValueChange = { scanTestInput = it.take(160) },
                label = {
                    Text(
                        posText(Res.string.pos_platform_barcode_ean13_short_en, Res.string.pos_platform_barcode_ean13_short_ar),
                    )
                },
                supportingText = {
                    Text(
                        posText(Res.string.pos_platform_press_enter_to_decode_en, Res.string.pos_platform_press_enter_to_decode_ar),
                    )
                },
                singleLine = true,
                textStyle = ltrTextStyle,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { runScanTest() }),
                modifier = Modifier.fillMaxWidth()
                    .onFocusChanged { if (!it.isFocused) scanTestEnterHeld = false }
                    .onPreviewKeyEvent { event ->
                        if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                            when (event.type) {
                                KeyEventType.KeyDown -> {
                                    if (!scanTestEnterHeld) {
                                        scanTestEnterHeld = true
                                        runScanTest()
                                    }
                                    true
                                }
                                KeyEventType.KeyUp -> {
                                    scanTestEnterHeld = false
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    },
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_hw_decode_test_btn_en, Res.string.pos_w17_hw_decode_test_btn_ar),
                onClick = { runScanTest() },
                enabled = scanTestInput.isNotEmpty(),
                glyph = Glyph.SEARCH,
                modifier = Modifier.testTag("peripherals-decode-test-button"),
            )
            scanTestFeedback?.let { feedback ->
                Notice(
                    feedback,
                    caution = scanTestCaution,
                    modifier = Modifier
                        .bringIntoViewRequester(scanFeedbackRequester)
                        .semantics {
                            liveRegion = if (scanTestCaution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                        },
                    code = "POS-HW-001",
                    screen = "peripherals.settings.section",
                )
            }
        }
    }
}

@Composable
private fun PeripheralCheckRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    PosCheckboxRow(
        label = label,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
    )
}

internal fun formatMicroKg(microKg: Long): String = formatFixedDecimal(microKg / 1_000L, 3)
