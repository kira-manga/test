package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.peripherals.EscPosReceiptBuilderV1
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalDrawerPin
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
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
            saveError = t("Printer port must be a valid integer (1–65535).", "يجب أن يكون منفذ الطابعة رقمًا صحيحًا (1–65535).")
            saveFeedback = null
            return false
        }
        if (parsedBaud == null) {
            saveError = t("Scale baud rate must be a valid integer (e.g. 9600).", "يجب أن يكون معدل البود رقمًا صحيحًا (مثل 9600).")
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
            false
        }
    }

    fun formatActionResult(result: LocalPeripheralActionResult): Pair<String, Boolean> = when (result) {
        is LocalPeripheralActionResult.Acknowledged -> t(
            "Acknowledged by ${result.transportSummary} (${result.bytesTransferred} bytes sent).",
            "تم التأكيد عبر \u2066${result.transportSummary}\u2069 (تم إرسال ${result.bytesTransferred} بايت).",
        ) to false
        is LocalPeripheralActionResult.Uncertain -> t(
            "Uncertain hardware outcome (${result.cause.name}): ${result.detail}. Check the printer/drawer physically before retrying.",
            "نتيجة جهاز غير مؤكدة (\u2066${result.cause.name}\u2069): ${result.detail}. افحص الطابعة أو الدرج فعليًا قبل إعادة المحاولة.",
        ) to true
        is LocalPeripheralActionResult.FailedBeforeDispatch -> t(
            "Failed before dispatch: ${result.reason}",
            "فشل قبل الإرسال: ${result.reason}",
        ) to true
    }

    fun runScanTest() {
        scanCoordinator.updateConfig(draft)
        when (val decoded = scanCoordinator.decodeSubmittedInput(scanTestInput)) {
            is LocalDecodedScanV1.StandardBarcode -> {
                scanTestCaution = false
                scanTestFeedback = t(
                    "Standard barcode decoded (leading zeros preserved): ${decoded.barcode.original}",
                    "تمت قراءة الباركود القياسي (مع حفظ الأصفار الأولى): \u2066${decoded.barcode.original}\u2069",
                )
            }
            is LocalDecodedScanV1.ScaleEmbeddedWeight -> {
                scanTestCaution = false
                val kgText = formatMicroKg(decoded.weightKg.scaled)
                scanTestFeedback = t(
                    "EAN-13 weight label (prefix ${decoded.prefixDigits}): PLU ${decoded.itemCode} · $kgText kg (${decoded.weightGrams} g)",
                    "ملصق وزن EAN-13 (البادئة \u2066${decoded.prefixDigits}\u2069): رمز الصنف \u2066${decoded.itemCode}\u2069 · \u2066$kgText kg\u2069",
                )
            }
            is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                scanTestCaution = false
                scanTestFeedback = t(
                    "EAN-13 price label (prefix ${decoded.prefixDigits}): PLU ${decoded.itemCode} · minor units ${decoded.priceMinor}",
                    "ملصق سعر EAN-13 (البادئة \u2066${decoded.prefixDigits}\u2069): رمز الصنف \u2066${decoded.itemCode}\u2069 · القيمة الصغرى \u2066${decoded.priceMinor}\u2069",
                )
            }
            is LocalDecodedScanV1.Rejected -> {
                scanTestCaution = true
                scanTestFeedback = t(
                    "Scan rejected (${decoded.code}): ${decoded.detail}",
                    "تم رفض المسح (\u2066${decoded.code}\u2069): ${decoded.detail}",
                )
            }
        }
    }

    Surface(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                t("Station peripherals & hardware tests", "الأجهزة الطرفية للمحطة واختبارات العتاد"),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                language.text(caps.transportNotes),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Notice(
                t(
                    "Hardware drivers operate strictly outside Master financial custody: printer or drawer faults never modify committed sales or cash drawer balances.",
                    "تعمل برامج تشغيل الأجهزة الطرفية بمعزل تام عن العهدة المالية للجهاز الرئيسي: لا تؤثر أعطال الطابعة أو الدرج على المبيعات المسجلة أو أرصدة النقدية.",
                ),
            )

            // --- 1. Printer & Cash Drawer ---
            HorizontalDivider(color = Outline)
            Text(
                t("Thermal receipt / kitchen printer & cash drawer", "طابعة الإيصالات / المطبخ الحرارية ودرج النقدية"),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(
                    checked = draft.printerEnabled,
                    onCheckedChange = { checked ->
                        draft = draft.copy(
                            printerEnabled = checked,
                            drawerEnabled = if (!checked) false else draft.drawerEnabled,
                        )
                    },
                )
                Text(t("Enable thermal printer on this station", "تفعيل الطابعة الحرارية على هذه المحطة"))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LocalPrinterTransportProtocol.entries.forEach { proto ->
                    val label = when (proto) {
                        LocalPrinterTransportProtocol.ESC_POS_TCP_9100 -> t("TCP/IP 9100 (ESC/POS)", "شبكة TCP/IP 9100")
                        LocalPrinterTransportProtocol.ESC_POS_USB -> t("USB (ESC/POS)", "USB (ESC/POS)")
                        LocalPrinterTransportProtocol.ESC_POS_BLUETOOTH -> t("Bluetooth SPP", "بلوتوث SPP")
                        LocalPrinterTransportProtocol.LAN_KITCHEN_KDS -> t("LAN Kitchen / KDS", "مطبخ / KDS شبكي")
                    }
                    FilterChip(
                        selected = draft.printerProtocol == proto,
                        onClick = {
                            draft = draft.copy(
                                printerProtocol = proto,
                                drawerEnabled = if (proto == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS) false else draft.drawerEnabled,
                            )
                        },
                        label = { Text(label) },
                        modifier = Modifier.touchTarget(),
                    )
                }
            }
            if (draft.printerProtocol == LocalPrinterTransportProtocol.ESC_POS_TCP_9100 ||
                draft.printerProtocol == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draft.printerHost,
                        onValueChange = { draft = draft.copy(printerHost = it.take(253)) },
                        label = { Text(t("Printer IP / Hostname", "عنوان IP أو اسم الطابعة")) },
                        singleLine = true,
                        modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { portInput = it.filter { ch -> ch.isDigit() }.take(5) },
                        label = { Text(t("Port", "المنفذ")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                OutlinedTextField(
                    value = draft.printerDeviceEndpoint,
                    onValueChange = { draft = draft.copy(printerDeviceEndpoint = it.take(160)) },
                    label = {
                        Text(
                            if (draft.printerProtocol == LocalPrinterTransportProtocol.ESC_POS_USB) {
                                t("USB device path or VID:PID (e.g. /dev/usb/lp0 or 04B8:0202)", "مسار جهاز USB أو VID:PID")
                            } else {
                                t("Bluetooth MAC address (e.g. 00:11:22:33:44:55)", "عنوان MAC للبلوتوث")
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(32, 42, 48).forEach { cols ->
                    FilterChip(
                        selected = draft.printerColumns == cols,
                        onClick = { draft = draft.copy(printerColumns = cols) },
                        label = { Text(t("$cols cols", "$cols عمود")) },
                        modifier = Modifier.touchTarget(),
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(
                    checked = draft.drawerEnabled,
                    enabled = draft.printerEnabled && draft.printerProtocol != LocalPrinterTransportProtocol.LAN_KITCHEN_KDS,
                    onCheckedChange = { draft = draft.copy(drawerEnabled = it) },
                )
                Text(t("Enable RJ-11 cash drawer kick via ESC/POS printer", "تفعيل فتح درج النقدية RJ-11 عبر طابعة ESC/POS"))
            }
            if (draft.drawerEnabled) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocalDrawerPin.entries.forEach { pin ->
                        FilterChip(
                            selected = draft.drawerPin == pin,
                            onClick = { draft = draft.copy(drawerPin = pin) },
                            label = { Text(if (pin == LocalDrawerPin.PIN_2) t("RJ-11 Pin 2", "المنفذ Pin 2") else t("RJ-11 Pin 5", "المنفذ Pin 5")) },
                            modifier = Modifier.touchTarget(),
                        )
                    }
                }
            }

            // --- 2. Barcode Scanner ---
            HorizontalDivider(color = Outline)
            Text(t("Barcode scanner", "ماسح الباركود"), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(
                    checked = draft.scannerEnabled,
                    onCheckedChange = { draft = draft.copy(scannerEnabled = it) },
                )
                Text(t("Enable barcode scanner decoding (preserves leading zeros)", "تفعيل قراءة ماسح الباركود (مع حفظ الأصفار الأولى)"))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScannerProtocolV1.entries.forEach { proto ->
                    FilterChip(
                        selected = draft.scannerProtocol == proto,
                        onClick = { draft = draft.copy(scannerProtocol = proto) },
                        label = {
                            Text(
                                if (proto == ScannerProtocolV1.HID_KEYBOARD_WEDGE) {
                                    t("HID Keyboard Wedge (USB/BT)", "لوحة مفاتيح HID (USB/بلوتوث)")
                                } else {
                                    t("Serial ASCII / USB-CDC", "تسلسلي ASCII / USB-CDC")
                                },
                            )
                        },
                        modifier = Modifier.touchTarget(),
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScannerLineTerminatorV1.entries.forEach { term ->
                    FilterChip(
                        selected = draft.scannerTerminator == term,
                        onClick = { draft = draft.copy(scannerTerminator = term) },
                        label = { Text(term.name) },
                        modifier = Modifier.touchTarget(),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = draft.scannerPrefix,
                    onValueChange = { draft = draft.copy(scannerPrefix = it.take(16)) },
                    label = { Text(t("Optional prefix", "بادئة اختيارية")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.scannerSuffix,
                    onValueChange = { draft = draft.copy(scannerSuffix = it.take(16)) },
                    label = { Text(t("Optional suffix", "لاحقة اختيارية")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            if (draft.scannerProtocol == ScannerProtocolV1.SERIAL_ASCII_CDC) {
                OutlinedTextField(
                    value = draft.scannerSerialDevice,
                    onValueChange = { draft = draft.copy(scannerSerialDevice = it.take(160)) },
                    label = { Text(t("Scanner serial / USB-CDC device path", "مسار منفذ الماسح التسلسلي / USB-CDC")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // --- 3. Weighing Scale ---
            HorizontalDivider(color = Outline)
            Text(t("Weighing scale & EAN-13 20–29 labels", "الميزان وملصقات EAN-13 (بادئة 20–29)"), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(
                    checked = draft.scaleEnabled,
                    onCheckedChange = { draft = draft.copy(scaleEnabled = it) },
                )
                Text(t("Enable scale integration", "تفعيل ربط الميزان"))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScaleProtocolV1.entries.forEach { proto ->
                    val label = when (proto) {
                        ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL -> t("EAN-13 Weight Label", "ملصق وزن EAN-13")
                        ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL -> t("EAN-13 Price Label", "ملصق سعر EAN-13")
                        ScaleProtocolV1.SERIAL_CAS_CONTINUOUS -> t("RS-232 CAS", "ميزان CAS تسلسلي")
                        ScaleProtocolV1.SERIAL_TOLEDO_SICS -> t("Mettler-Toledo SICS", "ميزان Mettler-Toledo SICS")
                    }
                    FilterChip(
                        selected = draft.scaleProtocol == proto,
                        onClick = { draft = draft.copy(scaleProtocol = proto) },
                        label = { Text(label) },
                        modifier = Modifier.touchTarget(),
                    )
                }
            }
            if (draft.scaleProtocol == ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL ||
                draft.scaleProtocol == ScaleProtocolV1.EAN13_EMBEDDED_PRICE_LABEL
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft.scaleLabelPrefix,
                        onValueChange = { draft = draft.copy(scaleLabelPrefix = it.filter { ch -> ch.isDigit() }.take(2)) },
                        label = { Text(t("Prefix (20–29)", "البادئة (20–29)")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Row(Modifier.weight(2f), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = draft.scaleLabelHasInternalCheckDigit,
                            onCheckedChange = { draft = draft.copy(scaleLabelHasInternalCheckDigit = it) },
                        )
                        Text(t("Internal payload check digit", "رقم تحقق داخلي للقيمة"))
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draft.scaleSerialDevice,
                        onValueChange = { draft = draft.copy(scaleSerialDevice = it.take(160)) },
                        label = { Text(t("Scale serial device path", "مسار المنفذ التسلسلي للميزان")) },
                        singleLine = true,
                        modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        value = baudInput,
                        onValueChange = { baudInput = it.filter { ch -> ch.isDigit() }.take(6) },
                        label = { Text(t("Baud", "معدل البود")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // --- Save & Hardware Tests ---
            HorizontalDivider(color = Outline)
            saveError?.let { err ->
                Text(err, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            saveFeedback?.let { msg ->
                Notice(msg)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { applyConfig() },
                    enabled = !busyAction,
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(t("Save peripheral settings", "حفظ إعدادات الأجهزة الطرفية"))
                }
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
                                            hardwareTestFeedback = t(
                                                "Stable scale weight: ${formatMicroKg(read.reading.canonicalKgQuantity.scaled)} kg (${read.reading.protocol.name})",
                                                "وزن مستقر من الميزان: \u2066${formatMicroKg(read.reading.canonicalKgQuantity.scaled)} kg\u2069",
                                            )
                                        }
                                        is LocalLiveScaleReadResult.Rejected -> {
                                            hardwareTestCaution = true
                                            hardwareTestFeedback = t(
                                                "Scale reading rejected (${read.reason.name}): ${read.detail}",
                                                "تم رفض قراءة الميزان (\u2066${read.reason.name}\u2069): ${read.detail}",
                                            )
                                        }
                                        is LocalLiveScaleReadResult.Unavailable -> {
                                            hardwareTestCaution = true
                                            hardwareTestFeedback = t(
                                                "Scale unavailable: ${read.reason}",
                                                "الميزان غير متاح: ${read.reason}",
                                            )
                                        }
                                    }
                                } finally {
                                    busyAction = false
                                }
                            }
                        },
                        enabled = !busyAction,
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(t("Read live scale weight", "قراءة وزن الميزان المباشر"))
                    }
                }
            }
            hardwareTestFeedback?.let { feedback ->
                Notice(feedback, caution = hardwareTestCaution)
            }

            // --- Interactive Scanner & Scale Label Test Box ---
            HorizontalDivider(color = Outline)
            Text(t("Live scanner / EAN-13 scale label test", "اختبار مباشر للماسح وملصقات الوزن EAN-13"), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = scanTestInput,
                onValueChange = { scanTestInput = it.take(160) },
                label = { Text(t("Scan barcode or EAN-13 scale label (Enter to decode)", "امسح الباركود أو ملصق الميزان EAN-13 ثم اضغط Enter")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { runScanTest() }),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = { runScanTest() },
                enabled = scanTestInput.isNotEmpty(),
                modifier = Modifier.touchTarget(),
            ) {
                Text(t("Decode scan input", "فك ترميز المسح"))
            }
            scanTestFeedback?.let { feedback ->
                Notice(feedback, caution = scanTestCaution)
            }
        }
    }
}

internal fun formatMicroKg(microKg: Long): String {
    val whole = microKg / 1_000_000L
    val millis = (microKg % 1_000_000L) / 1_000L
    return "$whole.${millis.toString().padStart(3, '0')}"
}
