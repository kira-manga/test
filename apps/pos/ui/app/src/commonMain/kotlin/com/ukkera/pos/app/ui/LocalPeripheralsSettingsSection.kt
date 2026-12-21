package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.peripherals.EscPosReceiptBuilderV1
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalDrawerPin
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralUncertainCause
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import kotlinx.coroutines.launch

/**
 * Bilingual English + Arabic RTL Station Peripherals Settings & Hardware Test section (#731).
 *
 * Configures local ESC/POS thermal printer (TCP/IP 9100, USB, Bluetooth, LAN KDS), RJ-11 cash
 * drawer kick pin, HID keyboard-wedge / serial barcode scanner framing, and EAN-13 20..29 /
 * RS-232 CAS & Mettler-Toledo SICS weighing scales, and lets operators run isolated hardware tests.
 *
 * Hardware tests and faults NEVER alter committed sales, refunds, or cash custody ledgers.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalPeripheralsSettingsSection(
    gateway: LocalPeripheralHardwareGateway,
    branchName: String?,
    actorName: String?,
) {
    val language = LocalAppLanguage.current
    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))

    val currentConfig by gateway.config.collectAsState()
    val caps = gateway.capabilities
    val scope = rememberCoroutineScope()

    var draft by remember { mutableStateOf(currentConfig) }
    var portInput by remember { mutableStateOf(currentConfig.printerPort.toString()) }
    var baudInput by remember { mutableStateOf(currentConfig.scaleBaudRate.toString()) }
    var saveFeedback by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var busyAction by remember { mutableStateOf(false) }
    var hardwareTestFeedback by remember { mutableStateOf<String?>(null) }
    var hardwareTestCaution by remember { mutableStateOf(false) }

    var scanTestInput by remember { mutableStateOf("") }
    var scanTestFeedback by remember { mutableStateOf<String?>(null) }
    var scanTestCaution by remember { mutableStateOf(false) }
    var scanTestEnterHeld by remember { mutableStateOf(false) }
    val ltrTextStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)

    val showIosMfiNotice = caps.platformFamily == PlatformFamily.IOS &&
        (!caps.supportsUsbEscPos || !caps.supportsBluetoothEscPos)

    LaunchedEffect(currentConfig) {
        draft = currentConfig
        portInput = currentConfig.printerPort.toString()
        baudInput = currentConfig.scaleBaudRate.toString()
    }

    val scanCoordinator = remember { LocalScanInputCoordinatorV1(currentConfig) }
    LaunchedEffect(draft) { scanCoordinator.updateConfig(draft) }

    fun applyConfig(): Boolean {
        val parsedPort = portInput.trim().toIntOrNull()
        val parsedBaud = baudInput.trim().toIntOrNull()
        if (parsedPort == null) {
            saveError = t(
                "Printer port must be a valid integer (1–65535).",
                "يجب أن يكون منفذ الطابعة رقمًا صحيحًا (${BilingualRtlFormatting.isolateCode("1–65535")}).",
            )
            saveFeedback = null
            return false
        }
        if (parsedBaud == null) {
            saveError = t(
                "Scale baud rate must be a valid integer (e.g. 9600).",
                "يجب أن يكون معدل البود رقمًا صحيحًا (مثل ${BilingualRtlFormatting.isolateCode("9600")}).",
            )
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
            scaleBaudRate = parsedBaud,
        )
        val result = gateway.updateConfig(candidate)
        return if (result.isSuccess) {
            draft = candidate
            saveError = null
            saveFeedback = t("Station peripheral settings saved.", "تم حفظ إعدادات الأجهزة الطرفية للمحطة.")
            true
        } else {
            saveError = result.exceptionOrNull()?.message ?: t("Invalid peripheral configuration.", "إعدادات الأجهزة الطرفية غير صالحة.")
            saveFeedback = null
            hardwareTestFeedback = null
            false
        }
    }

    fun uncertainCauseLabel(cause: LocalPeripheralUncertainCause): String = when (cause) {
        LocalPeripheralUncertainCause.PAPER_OUT -> t("Paper out", "نفاد الورق")
        LocalPeripheralUncertainCause.CUTTER_FAULT -> t("Cutter fault", "عطل القاطع")
        LocalPeripheralUncertainCause.DISCONNECTED -> t("Device disconnected", "انقطع اتصال الجهاز")
        LocalPeripheralUncertainCause.LOST_RESPONSE -> t("No confirmation after dispatch", "لم يصل تأكيد بعد الإرسال")
    }

    fun scaleFailureLabel(reason: ScaleDecodeFailureV1): String = when (reason) {
        ScaleDecodeFailureV1.EMPTY_FRAME -> t("Empty scale frame", "إطار ميزان فارغ")
        ScaleDecodeFailureV1.FRAME_TOO_LONG -> t("Scale frame too long", "إطار الميزان طويل جدًا")
        ScaleDecodeFailureV1.INVALID_UTF8 -> t("Invalid scale encoding", "ترميز ميزان غير صالح")
        ScaleDecodeFailureV1.MALFORMED_FRAME -> t("Malformed scale reading", "قراءة ميزان غير مفهومة")
        ScaleDecodeFailureV1.UNSTABLE_WEIGHT -> t("Weight not yet stable", "الوزن غير مستقر بعد")
        ScaleDecodeFailureV1.OVERLOAD -> t("Scale overload", "حمل زائد على الميزان")
        ScaleDecodeFailureV1.UNDERLOAD -> t("Scale underload", "حمل أقل من الصفر")
        ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE -> t("Scale busy or not ready", "الميزان غير جاهز")
        ScaleDecodeFailureV1.NON_POSITIVE_SALE_WEIGHT -> t("Weight must be greater than zero", "يجب أن يكون الوزن أكبر من الصفر")
        ScaleDecodeFailureV1.UNSUPPORTED_UNIT -> t("Unsupported weight unit", "وحدة وزن غير مدعومة")
    }

    fun formatActionResult(result: LocalPeripheralActionResult): Pair<String, Boolean> = when (result) {
        is LocalPeripheralActionResult.Acknowledged -> t(
            "Acknowledged by ${result.transportSummary} (${result.bytesTransferred} bytes sent).",
            "تم التأكيد عبر ${BilingualRtlFormatting.isolateCode(result.transportSummary)} (تم إرسال ${BilingualRtlFormatting.isolateCode(result.bytesTransferred.toString())} بايت).",
        ) to false
        is LocalPeripheralActionResult.Uncertain -> t(
            "Uncertain hardware outcome (${uncertainCauseLabel(result.cause)}): ${result.detail}. Check the printer/drawer physically before retrying.",
            "نتيجة جهاز غير مؤكدة (${uncertainCauseLabel(result.cause)}): ${BilingualRtlFormatting.isolateCode(result.detail)}. افحص الطابعة أو الدرج فعليًا قبل إعادة المحاولة.",
        ) to true
        is LocalPeripheralActionResult.FailedBeforeDispatch -> t(
            "Failed before dispatch: ${result.reason}",
            "فشل قبل الإرسال: ${BilingualRtlFormatting.isolateCode(result.reason)}",
        ) to true
    }

    fun runScanTest() {
        scanCoordinator.updateConfig(draft)
        when (val decoded = scanCoordinator.decodeSubmittedInput(scanTestInput)) {
            is LocalDecodedScanV1.StandardBarcode -> {
                scanTestCaution = false
                scanTestFeedback = t(
                    "Standard barcode decoded (leading zeros preserved): ${decoded.barcode.original}",
                    "تمت قراءة الباركود القياسي (مع حفظ الأصفار الأولى): ${BilingualRtlFormatting.isolateCode(decoded.barcode.original)}",
                )
            }
            is LocalDecodedScanV1.ScaleEmbeddedWeight -> {
                scanTestCaution = false
                val kgText = formatMicroKg(decoded.weightKg.scaled)
                scanTestFeedback = t(
                    "EAN-13 weight label (prefix ${decoded.prefixDigits}): PLU ${decoded.itemCode} · $kgText kg (${decoded.weightGrams} g)",
                    "ملصق وزن ${BilingualRtlFormatting.isolateCode("EAN-13")} (البادئة ${BilingualRtlFormatting.isolateCode(decoded.prefixDigits)}): رمز الصنف ${BilingualRtlFormatting.isolateCode(decoded.itemCode)} · ${BilingualRtlFormatting.isolateCode("$kgText kg")}",
                )
            }
            is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                scanTestCaution = false
                scanTestFeedback = t(
                    "EAN-13 price label (prefix ${decoded.prefixDigits}): PLU ${decoded.itemCode} · minor units ${decoded.priceMinor}",
                    "ملصق سعر ${BilingualRtlFormatting.isolateCode("EAN-13")} (البادئة ${BilingualRtlFormatting.isolateCode(decoded.prefixDigits)}): رمز الصنف ${BilingualRtlFormatting.isolateCode(decoded.itemCode)} · القيمة الصغرى ${BilingualRtlFormatting.isolateCode(decoded.priceMinor.toString())}",
                )
            }
            is LocalDecodedScanV1.Rejected -> {
                scanTestCaution = true
                scanTestFeedback = t(
                    "Scan rejected (${decoded.code}): ${decoded.detail}",
                    "تم رفض المسح (${BilingualRtlFormatting.isolateCode(decoded.code)}): ${BilingualRtlFormatting.isolateCode(decoded.detail)}",
                )
            }
        }
    }

    PosCard(padding = PaddingValues(16.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CardHeading(
                title = t("Station peripherals & hardware tests", "الأجهزة الطرفية للمحطة واختبارات العتاد"),
                subtitle = t(
                    "Connect receipt printers, cash drawers, barcode scanners, and weighing scales for this station.",
                    "إعداد طابعات الإيصالات ودرج النقدية وماسحات الباركود والموازين لهذه المحطة.",
                ),
            )
            StatusPill(
                text = t("Hardware tests only", "اختبارات العتاد فقط"),
                info = true,
            )
        }

        if (!showIosMfiNotice) {
            ExpandableDetailsSection(
                title = t("Supported drivers & protocols", "برامج التشغيل والبروتوكولات المدعومة"),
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
                title = t("iOS hardware compatibility", "توافق العتاد على $ios"),
                subtitle = t(
                    "LAN TCP/IP 9100 printers, HID scanners & EAN-13 scales",
                    "طابعات $tcp وماسحات $hid وملصقات $ean13",
                ),
                initiallyExpanded = false,
            ) {
                Notice(
                    t(
                        "iOS hardware note: use LAN TCP/IP 9100 ESC/POS printers, HID USB/Bluetooth barcode scanners, and EAN-13 scale labels. Direct USB/Bluetooth raw thermal printing requires Apple MFi ExternalAccessory bridges.",
                        "ملاحظة عتاد $ios: استخدم طابعات الشبكة $tcp وماسحات $hid وملصقات الميزان $ean13. تتطلب الطباعة الحرارية المباشرة ملحقات $mfi المعتمدة.",
                    ),
                    info = true,
                )
            }
        }

        // --- 1. Thermal Printer & Cash Drawer ---
        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    t("Thermal receipt / kitchen printer & cash drawer", "طابعة الإيصالات / المطبخ الحرارية ودرج النقدية"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (draft.printerEnabled) t("Enabled", "مفعّلة") else t("Off", "متوقفة"),
                    caution = !draft.printerEnabled,
                )
            }
            PeripheralCheckRow(
                label = t("Enable thermal printer on this station", "تفعيل الطابعة الحرارية على هذه المحطة"),
                checked = draft.printerEnabled,
                enabled = !busyAction,
                onCheckedChange = { checked ->
                    draft = draft.copy(
                        printerEnabled = checked,
                        drawerEnabled = if (!checked) false else draft.drawerEnabled,
                    )
                },
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    t("Printer connection", "اتصال الطابعة"),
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
                            LocalPrinterTransportProtocol.ESC_POS_TCP_9100 -> t("TCP/IP 9100 (ESC/POS)", "شبكة ${BilingualRtlFormatting.isolateCode("TCP/IP 9100")}")
                            LocalPrinterTransportProtocol.ESC_POS_USB -> t("USB (ESC/POS)", BilingualRtlFormatting.isolateCode("USB (ESC/POS)"))
                            LocalPrinterTransportProtocol.ESC_POS_BLUETOOTH -> t("Bluetooth SPP", "بلوتوث ${BilingualRtlFormatting.isolateCode("SPP")}")
                            LocalPrinterTransportProtocol.LAN_KITCHEN_KDS -> t("LAN Kitchen / KDS", "مطبخ / ${BilingualRtlFormatting.isolateCode("KDS")} شبكي")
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draft.printerHost,
                        onValueChange = { draft = draft.copy(printerHost = it.take(253)) },
                        enabled = !busyAction,
                        label = { Text(t("Printer IP / Hostname", "عنوان ${BilingualRtlFormatting.isolateCode("IP")} أو اسم الطابعة")) },
                        singleLine = true,
                        textStyle = ltrTextStyle,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { portInput = it.filter { ch -> ch.isDigit() }.take(5) },
                        enabled = !busyAction,
                        label = { Text(t("Port", "المنفذ")) },
                        singleLine = true,
                        textStyle = ltrTextStyle,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false),
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                OutlinedTextField(
                    value = draft.printerDeviceEndpoint,
                    onValueChange = { draft = draft.copy(printerDeviceEndpoint = it.take(160)) },
                    enabled = !busyAction,
                    label = {
                        Text(
                            if (draft.printerProtocol == LocalPrinterTransportProtocol.ESC_POS_USB) {
                                t(
                                    "USB device path or VID:PID (e.g. /dev/usb/lp0 or 04B8:0202)",
                                    "مسار جهاز ${BilingualRtlFormatting.isolateCode("USB")} أو ${BilingualRtlFormatting.isolateCode("VID:PID")}",
                                )
                            } else if (caps.platformFamily == PlatformFamily.DESKTOP) {
                                val spp = BilingualRtlFormatting.isolateCode("SPP")
                                val rfcomm0 = BilingualRtlFormatting.isolateCode("/dev/rfcomm0")
                                val macCu = BilingualRtlFormatting.isolateCode("/dev/cu.*")
                                val com3 = BilingualRtlFormatting.isolateCode("COM3")
                                t(
                                    "Bluetooth SPP OS serial port (e.g. /dev/rfcomm0, /dev/cu.*, or COM3)",
                                    "منفذ بلوتوث $spp التسلسلي (مثل $rfcomm0 أو $macCu أو $com3)",
                                )
                            } else {
                                t(
                                    "Bluetooth MAC address (e.g. 00:11:22:33:44:55)",
                                    "عنوان ${BilingualRtlFormatting.isolateCode("MAC")} للبلوتوث",
                                )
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
                    t("Paper width", "عرض الورق"),
                    style = MaterialTheme.typography.labelMedium,
                    color = Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(32, 42, 48).forEach { cols ->
                        val label = when (cols) {
                            32 -> t("58 mm (32 cols)", "${BilingualRtlFormatting.isolateCode("58 mm")} (${BilingualRtlFormatting.isolateCode("32")} عمود)")
                            42 -> t("80 mm (42 cols)", "${BilingualRtlFormatting.isolateCode("80 mm")} (${BilingualRtlFormatting.isolateCode("42")} عمود)")
                            else -> t("80 mm wide (48 cols)", "${BilingualRtlFormatting.isolateCode("80 mm")} عريض (${BilingualRtlFormatting.isolateCode("48")} عمود)")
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
                label = t("Enable RJ-11 cash drawer kick via ESC/POS printer", "تفعيل فتح درج النقدية ${BilingualRtlFormatting.isolateCode("RJ-11")} عبر طابعة ${BilingualRtlFormatting.isolateCode("ESC/POS")}"),
                checked = draft.drawerEnabled,
                enabled = !busyAction && draft.printerEnabled && draft.printerProtocol != LocalPrinterTransportProtocol.LAN_KITCHEN_KDS,
                onCheckedChange = { draft = draft.copy(drawerEnabled = it) },
            )
            if (draft.drawerEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        t("Drawer pin", "منفذ الدرج"),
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
                                    t("RJ-11 Pin 2", "الطرف ٢")
                                } else {
                                    t("RJ-11 Pin 5", "الطرف ٥")
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            }
        }

        // --- 2. Barcode Scanner ---
        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    t("Barcode scanner", "ماسح الباركود"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (draft.scannerEnabled) t("Enabled", "مفعّل") else t("Off", "متوقف"),
                    caution = !draft.scannerEnabled,
                )
            }
            PeripheralCheckRow(
                label = t("Enable barcode scanner decoding (preserves leading zeros)", "تفعيل قراءة ماسح الباركود (مع حفظ الأصفار الأولى)"),
                checked = draft.scannerEnabled,
                enabled = !busyAction,
                onCheckedChange = { draft = draft.copy(scannerEnabled = it) },
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    t("Scanner connection", "اتصال الماسح"),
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
                                t("HID Keyboard Wedge (USB/BT)", "لوحة مفاتيح ${BilingualRtlFormatting.isolateCode("HID")} (${BilingualRtlFormatting.isolateCode("USB")}/بلوتوث)")
                            } else {
                                t("Serial ASCII / USB-CDC", "تسلسلي ${BilingualRtlFormatting.isolateCode("ASCII / USB-CDC")}")
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    t("Scan terminator", "نهاية المسح"),
                    style = MaterialTheme.typography.labelMedium,
                    color = Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScannerLineTerminatorV1.entries.forEach { term ->
                        val termLabel = when (term) {
                            ScannerLineTerminatorV1.CR -> t("CR (Enter)", "${BilingualRtlFormatting.isolateCode("CR")} (إدخال)")
                            ScannerLineTerminatorV1.LF -> t("LF (Newline)", "${BilingualRtlFormatting.isolateCode("LF")} (سطر جديد)")
                            ScannerLineTerminatorV1.CRLF -> t("CR+LF", BilingualRtlFormatting.isolateCode("CR+LF"))
                            ScannerLineTerminatorV1.CR_OR_LF -> t("CR or LF (auto)", "${BilingualRtlFormatting.isolateCode("CR / LF")} (تلقائي)")
                            ScannerLineTerminatorV1.TAB -> t("Tab", "${BilingualRtlFormatting.isolateCode("Tab")} (جدولة)")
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = draft.scannerPrefix,
                    onValueChange = { draft = draft.copy(scannerPrefix = it.take(16)) },
                    enabled = !busyAction,
                    label = { Text(t("Optional prefix", "بادئة اختيارية")) },
                    singleLine = true,
                    textStyle = ltrTextStyle,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.scannerSuffix,
                    onValueChange = { draft = draft.copy(scannerSuffix = it.take(16)) },
                    enabled = !busyAction,
                    label = { Text(t("Optional suffix", "لاحقة اختيارية")) },
                    singleLine = true,
                    textStyle = ltrTextStyle,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.weight(1f),
                )
            }
            if (draft.scannerProtocol == ScannerProtocolV1.SERIAL_ASCII_CDC) {
                OutlinedTextField(
                    value = draft.scannerSerialDevice,
                    onValueChange = { draft = draft.copy(scannerSerialDevice = it.take(160)) },
                    enabled = !busyAction,
                    label = { Text(t("Scanner serial / USB-CDC device path", "مسار منفذ الماسح التسلسلي / ${BilingualRtlFormatting.isolateCode("USB-CDC")}")) },
                    singleLine = true,
                    textStyle = ltrTextStyle,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // --- 3. Weighing Scale ---
        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    t(
                        "Weighing scale & EAN-13 20–29 labels",
                        "الميزان وملصقات ${BilingualRtlFormatting.isolateCode("EAN-13")} (بادئة ${BilingualRtlFormatting.isolateCode("20–29")})",
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (draft.scaleEnabled) t("Enabled", "مفعّل") else t("Off", "متوقف"),
                    caution = !draft.scaleEnabled,
                )
            }
            PeripheralCheckRow(
                label = t("Enable scale integration", "تفعيل ربط الميزان"),
                checked = draft.scaleEnabled,
                enabled = !busyAction,
                onCheckedChange = { draft = draft.copy(scaleEnabled = it) },
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    t("Scale mode", "وضع الميزان"),
                    style = MaterialTheme.typography.labelMedium,
                    color = Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScaleProtocolV1.entries.forEach { proto ->
                        val supported = proto == ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL ||
                            proto == ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL ||
                            caps.supportsSerialScale
                        val label = when (proto) {
                            ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL -> t("EAN-13 Weight Label", "ملصق وزن ${BilingualRtlFormatting.isolateCode("EAN-13")}")
                            ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL -> t("EAN-13 Price Label", "ملصق سعر ${BilingualRtlFormatting.isolateCode("EAN-13")}")
                            ScaleProtocolV1.SERIAL_CAS_CONTINUOUS -> t("RS-232 CAS", "ميزان ${BilingualRtlFormatting.isolateCode("CAS")} تسلسلي")
                            ScaleProtocolV1.SERIAL_TOLEDO_SICS -> t("Mettler-Toledo SICS", "ميزان ${BilingualRtlFormatting.isolateCode("Mettler-Toledo SICS")}")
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
            if (draft.scaleProtocol == ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL ||
                draft.scaleProtocol == ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = draft.scaleLabelPrefix,
                        onValueChange = { draft = draft.copy(scaleLabelPrefix = it.filter { ch -> ch.isDigit() }.take(2)) },
                        enabled = !busyAction,
                        label = { Text(t("Prefix (20–29)", "البادئة (${BilingualRtlFormatting.isolateCode("20–29")})")) },
                        singleLine = true,
                        textStyle = ltrTextStyle,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false),
                        modifier = Modifier.weight(1f),
                    )
                    PeripheralCheckRow(
                        label = t("Internal payload check digit", "رقم تحقق داخلي للقيمة"),
                        checked = draft.scaleLabelHasInternalCheckDigit,
                        enabled = !busyAction,
                        onCheckedChange = { draft = draft.copy(scaleLabelHasInternalCheckDigit = it) },
                        modifier = Modifier.weight(2f),
                    )
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draft.scaleSerialDevice,
                        onValueChange = { draft = draft.copy(scaleSerialDevice = it.take(160)) },
                        enabled = !busyAction,
                        label = { Text(t("Scale serial device path", "مسار المنفذ التسلسلي للميزان")) },
                        singleLine = true,
                        textStyle = ltrTextStyle,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        value = baudInput,
                        onValueChange = { baudInput = it.filter { ch -> ch.isDigit() }.take(6) },
                        enabled = !busyAction,
                        label = { Text(t("Baud", "معدل البود")) },
                        singleLine = true,
                        textStyle = ltrTextStyle,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // --- 4. Save & Hardware Tests ---
        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
            Text(
                t("Save & hardware tests", "الحفظ واختبارات العتاد"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            if (busyAction) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            saveError?.let { err ->
                Notice(
                    err,
                    caution = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
            saveFeedback?.let { msg ->
                Notice(
                    msg,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = t("Save peripheral settings", "حفظ إعدادات الأجهزة الطرفية"),
                    glyph = Glyph.CHECK,
                    onClick = { applyConfig() },
                    enabled = !busyAction,
                )
                OutlinedButton(
                    onClick = {
                        if (!applyConfig()) return@OutlinedButton
                        busyAction = true
                        hardwareTestFeedback = null
                        scope.launch {
                            try {
                                val doc = EscPosReceiptBuilderV1.sampleBilingualTestReceipt(
                                    branchNameEn = branchName.orEmpty().ifBlank { "Ukkera POS Branch" },
                                    cashierName = actorName.orEmpty().ifBlank { "Station Test" },
                                )
                                val (msg, caution) = formatActionResult(gateway.printReceipt(doc))
                                hardwareTestFeedback = msg
                                hardwareTestCaution = caution
                            } finally {
                                busyAction = false
                            }
                        }
                    },
                    enabled = !busyAction && draft.printerEnabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(t("Print bilingual test receipt", "طباعة إيصال اختبار ثنائي اللغة"))
                }
                OutlinedButton(
                    onClick = {
                        if (!applyConfig()) return@OutlinedButton
                        busyAction = true
                        hardwareTestFeedback = null
                        scope.launch {
                            try {
                                val (msg, caution) = formatActionResult(
                                    gateway.kickCashDrawer("Hardware test pulse (no cash movement)"),
                                )
                                hardwareTestFeedback = msg
                                hardwareTestCaution = caution
                            } finally {
                                busyAction = false
                            }
                        }
                    },
                    enabled = !busyAction && draft.drawerEnabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(t("Test cash drawer kick", "اختبار فتح درج النقدية"))
                }
                if (draft.scaleEnabled && (draft.scaleProtocol == ScaleProtocolV1.SERIAL_CAS_CONTINUOUS ||
                        draft.scaleProtocol == ScaleProtocolV1.SERIAL_TOLEDO_SICS)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (!applyConfig()) return@OutlinedButton
                            busyAction = true
                            hardwareTestFeedback = null
                            scope.launch {
                                try {
                                    when (val read = gateway.readLiveScaleWeight(LocalScanInputCoordinatorV1.DEFAULT_KILOGRAM_UNIT_ID)) {
                                        is LocalLiveScaleReadResult.StableWeight -> {
                                            hardwareTestCaution = false
                                            val kgText = formatMicroKg(read.reading.canonicalKgQuantity.scaled)
                                            hardwareTestFeedback = t(
                                                "Stable scale weight: $kgText kg (${read.reading.protocol.name})",
                                                "وزن مستقر من الميزان: ${BilingualRtlFormatting.isolateCode("$kgText kg")}",
                                            )
                                        }
                                        is LocalLiveScaleReadResult.Rejected -> {
                                            hardwareTestCaution = true
                                            hardwareTestFeedback = t(
                                                "Scale reading rejected (${scaleFailureLabel(read.reason)}): ${read.detail}",
                                                "تم رفض قراءة الميزان (${scaleFailureLabel(read.reason)}): ${BilingualRtlFormatting.isolateCode(read.detail)}",
                                            )
                                        }
                                        is LocalLiveScaleReadResult.Unavailable -> {
                                            hardwareTestCaution = true
                                            hardwareTestFeedback = t(
                                                "Scale unavailable: ${read.reason}",
                                                "الميزان غير متاح: ${BilingualRtlFormatting.isolateCode(read.reason)}",
                                            )
                                        }
                                    }
                                } finally {
                                    busyAction = false
                                }
                            }
                        },
                        enabled = !busyAction,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(t("Read live scale weight", "قراءة وزن الميزان المباشر"))
                    }
                }
            }
            hardwareTestFeedback?.let { feedback ->
                Notice(
                    feedback,
                    caution = hardwareTestCaution,
                    modifier = Modifier.semantics {
                        liveRegion = if (hardwareTestCaution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                    },
                )
            }

            // Interactive Scanner & Scale Label Test Box
            Text(
                t(
                    "Live scanner / EAN-13 scale label test",
                    "اختبار مباشر للماسح وملصقات الوزن ${BilingualRtlFormatting.isolateCode("EAN-13")}",
                ),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            OutlinedTextField(
                value = scanTestInput,
                onValueChange = { scanTestInput = it.take(160) },
                label = {
                    Text(
                        t(
                            "Scan barcode or EAN-13 scale label (Enter to decode)",
                            "امسح الباركود أو ملصق الميزان ${BilingualRtlFormatting.isolateCode("EAN-13")} ثم اضغط ${BilingualRtlFormatting.isolateCode("Enter")}",
                        ),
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
            OutlinedButton(
                onClick = { runScanTest() },
                enabled = scanTestInput.isNotEmpty(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(t("Decode scan input", "فك ترميز المسح"))
            }
            scanTestFeedback?.let { feedback ->
                Notice(
                    feedback,
                    caution = scanTestCaution,
                    modifier = Modifier.semantics {
                        liveRegion = if (scanTestCaution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                    },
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
    Row(
        modifier = modifier
            .touchTarget()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, modifier = Modifier.weight(1f))
    }
}

internal fun formatMicroKg(microKg: Long): String {
    val whole = microKg / 1_000_000L
    val millis = (microKg % 1_000_000L) / 1_000L
    return "$whole.${millis.toString().padStart(3, '0')}"
}
