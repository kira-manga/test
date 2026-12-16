package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalReceiptLineItem
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.peripherals.LocalSaleReceiptSummary
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock

internal data class RegisterCartItem(
    val skuRef: LocalRecordReference,
    val title: LocalText,
    val code: String?,
    val quantity: String,
    val quantityScale: Int,
)

private sealed interface RegisterPhase {
    data object Building : RegisterPhase
    data object Quoting : RegisterPhase
    data class ConfirmPayment(
        val orderId: DomainId,
        val orderRecord: LocalRecord?,
        val lineRecords: List<LocalRecord>,
        val atomicForm: LocalActionForm,
        val payableMinor: Long,
        val initialMethod: String,
    ) : RegisterPhase
    data object Committing : RegisterPhase
    data class Completed(
        val receipt: LocalSaleReceiptSummary,
        val reprintCount: Int,
        val hardwareStatus: LocalReceiptDispatchStatus?,
        val hardwareBusy: Boolean = false,
    ) : RegisterPhase
    data class NeedsCashSession(
        val orderId: DomainId,
        val payableText: String,
    ) : RegisterPhase
    data class NeedsRecovery(
        val operationId: OperationId,
        val reason: LocalText,
        val checking: Boolean = false,
    ) : RegisterPhase
}

/**
 * Fast, touch-friendly live POS Register backed directly by [LocalWorkflowController],
 * `ORDER_CREATE`, `AtomicCounterCheckout` (`SALE_FINALIZE` v3), and [LocalSaleReceiptPrinter].
 *
 * Security invariant: no client price, tax, or grant is invented. Master computes the exact quote
 * and enforces current permissions, stock reservations, and cash session custody on every commit.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCashierRegisterScreen(
    runtime: UkkeraRuntime,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    onOpenAdvanced: () -> Unit,
    registerSearchShortcut: ((() -> Unit)?) -> Unit = {},
) {
    val language = LocalAppLanguage.current
    val runtimePresentation by runtime.presentation.collectAsState()
    val peripheralConfig by runtime.dependencies.peripherals.config.collectAsState()
    val scope = rememberCoroutineScope()
    val searchFocus = remember(controller) { FocusRequester() }
    val catalogListState = rememberLazyListState()
    val scanCoordinator = remember { LocalScanInputCoordinatorV1(peripheralConfig) }
    LaunchedEffect(peripheralConfig) { scanCoordinator.updateConfig(peripheralConfig) }

    var cart by remember(controller) { mutableStateOf<List<RegisterCartItem>>(emptyList()) }
    var selectedChannel by remember(controller) { mutableStateOf("COUNTER") }
    var selectedActivity by remember(controller) { mutableStateOf<String?>(null) }
    var phase by remember(controller) { mutableStateOf<RegisterPhase>(RegisterPhase.Building) }
    var errorBanner by remember(controller) { mutableStateOf<LocalText?>(null) }
    var scanBanner by remember(controller) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var searchEnterHeld by remember(controller) { mutableStateOf(false) }
    var pendingWeightScan by remember(controller) { mutableStateOf<Pair<String, String>?>(null) }
    var compactTicketOpen by remember(controller) { mutableStateOf(false) }

    val page = state.page
    val skus = remember(page) {
        page?.records?.filter { it.reference.kind == LocalRecordKind.SKU && it.selectable }.orEmpty()
    }
    val orderCreateForm = remember(page) {
        page?.forms?.firstOrNull { it.action == LocalAction.ORDER_CREATE }
    }
    val activityChoices = remember(orderCreateForm) {
        orderCreateForm?.fields
            ?.filterIsInstance<LocalFormField.Scalar>()
            ?.firstOrNull { it.field == LocalField.ACTIVITY }
            ?.choices
            .orEmpty()
    }
    val channelChoices = remember(orderCreateForm) {
        orderCreateForm?.fields
            ?.filterIsInstance<LocalFormField.Scalar>()
            ?.firstOrNull { it.field == LocalField.CHANNEL }
            ?.choices
            .orEmpty()
    }
    LaunchedEffect(activityChoices) {
        if (selectedActivity == null && activityChoices.isNotEmpty()) {
            selectedActivity = activityChoices.first().code
        }
    }
    LaunchedEffect(channelChoices) {
        if (channelChoices.isNotEmpty() && channelChoices.none { it.code == selectedChannel }) {
            selectedChannel = channelChoices.first().code
        }
    }

    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))

    fun skuPrecision(record: LocalRecord): Int =
        record.values.firstOrNull { it.label.english.contains("precision", ignoreCase = true) }
            ?.value?.english?.trim()?.toIntOrNull()?.coerceIn(0, 6) ?: 0

    fun addSkuToCart(record: LocalRecord, explicitQty: String? = null) {
        if (phase !is RegisterPhase.Building) return
        errorBanner = null
        val scale = skuPrecision(record)
        val delta = explicitQty ?: "1"
        val existingIdx = cart.indexOfFirst { it.skuRef.id == record.reference.id }
        cart = if (existingIdx >= 0) {
            val current = cart[existingIdx]
            val nextQty = addCanonicalDecimals(current.quantity, delta, maxOf(current.quantityScale, scale))
            cart.toMutableList().also { it[existingIdx] = current.copy(quantity = nextQty) }
        } else {
            if (cart.size >= 16) {
                errorBanner = LocalText(
                    "Maximum 16 distinct lines per counter order. Complete this sale first.",
                    "الحد الأقصى 16 صنفًا مختلفًا في الطلب الواحد. أتمّ هذا البيع أولًا.",
                )
                return
            }
            cart + RegisterCartItem(
                skuRef = record.reference,
                title = record.title,
                code = record.status?.english?.takeIf { it.isNotBlank() },
                quantity = normalizeCanonicalDecimal(delta, scale),
                quantityScale = scale,
            )
        }
    }

    // Complete deferred weighed/scanned barcode auto-add after a barcode refresh returns a unique SKU.
    LaunchedEffect(skus, pendingWeightScan) {
        val pending = pendingWeightScan ?: return@LaunchedEffect
        val (targetCode, qtyText) = pending
        val matched = skus.singleOrNull()
            ?: skus.firstOrNull { it.status?.english.equals(targetCode, ignoreCase = true) }
        if (matched != null) {
            addSkuToCart(matched, explicitQty = qtyText)
            pendingWeightScan = null
            controller.changeSearch("", token)
            controller.refresh(token)
        }
    }

    fun updateItemQty(skuId: DomainId, deltaStep: Int) {
        if (phase !is RegisterPhase.Building) return
        val idx = cart.indexOfFirst { it.skuRef.id == skuId }
        if (idx < 0) return
        val item = cart[idx]
        val next = stepCanonicalDecimal(item.quantity, deltaStep, item.quantityScale)
        cart = if (next == null) {
            cart.filterIndexed { i, _ -> i != idx }
        } else {
            cart.toMutableList().also { it[idx] = item.copy(quantity = next) }
        }
    }

    fun editItemQty(skuId: DomainId, raw: String) {
        if (phase !is RegisterPhase.Building) return
        val cleaned = raw.filter { it in '0'..'9' || it == '.' }.take(16)
        val idx = cart.indexOfFirst { it.skuRef.id == skuId }
        if (idx < 0) return
        cart = cart.toMutableList().also { it[idx] = it[idx].copy(quantity = cleaned) }
    }

    fun removeItem(skuId: DomainId) {
        if (phase !is RegisterPhase.Building) return
        cart = cart.filterNot { it.skuRef.id == skuId }
    }

    val submitScanOrSearch: () -> Unit = {
        val raw = state.search.trim()
        if (raw.isEmpty()) {
            scanBanner = null
            pendingWeightScan = null
            controller.refresh(token)
        } else if (peripheralConfig.scannerEnabled) {
            scanCoordinator.updateConfig(peripheralConfig)
            val looksLikeScaleOrFramed =
                (peripheralConfig.scannerPrefix.isNotEmpty() && raw.startsWith(peripheralConfig.scannerPrefix)) ||
                (peripheralConfig.scannerSuffix.isNotEmpty() && raw.endsWith(peripheralConfig.scannerSuffix)) ||
                (raw.length == 13 && raw.all { it in '0'..'9' || it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' })
            if (looksLikeScaleOrFramed) {
                when (val decoded = scanCoordinator.decodeSubmittedInput(raw)) {
                    is LocalDecodedScanV1.StandardBarcode -> {
                        val barcode = decoded.barcode.original
                        scanBanner = null
                        val localMatch = skus.firstOrNull { it.status?.english.equals(barcode, ignoreCase = true) }
                        if (localMatch != null) {
                            addSkuToCart(localMatch)
                            controller.changeSearch("", token)
                        } else {
                            pendingWeightScan = barcode to "1"
                            controller.changeSearch(barcode, token)
                            controller.refresh(token)
                        }
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedWeight -> {
                        val kgText = formatMicroKg(decoded.weightKg.scaled)
                        scanBanner = t(
                            "Scale weight decoded: PLU ${decoded.itemCode} · $kgText kg",
                            "تمت قراءة وزن الميزان: الصنف ${BilingualRtlFormatting.isolateCode(decoded.itemCode)} · ${BilingualRtlFormatting.isolateCode("$kgText kg")}",
                        ) to false
                        val localMatch = skus.firstOrNull { it.status?.english.equals(decoded.itemCode, ignoreCase = true) }
                        if (localMatch != null) {
                            addSkuToCart(localMatch, explicitQty = kgText)
                            controller.changeSearch("", token)
                        } else {
                            pendingWeightScan = decoded.itemCode to kgText
                            controller.changeSearch(decoded.itemCode, token)
                            controller.refresh(token)
                        }
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                        scanBanner = t(
                            "Scale price label decoded: PLU ${decoded.itemCode}",
                            "تمت قراءة ملصق سعر الميزان: الصنف ${BilingualRtlFormatting.isolateCode(decoded.itemCode)}",
                        ) to false
                        pendingWeightScan = decoded.itemCode to "1"
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.Rejected -> {
                        scanBanner = t(
                            "Barcode rejected (${decoded.code}): ${decoded.detail}",
                            "تم رفض الباركود (${BilingualRtlFormatting.isolateCode(decoded.code)}): ${decoded.detail}",
                        ) to true
                    }
                }
            } else {
                scanBanner = null
                val exactLocal = skus.firstOrNull { it.status?.english.equals(raw, ignoreCase = true) }
                if (exactLocal != null) {
                    addSkuToCart(exactLocal)
                    controller.changeSearch("", token)
                } else {
                    controller.refresh(token)
                }
            }
        } else {
            scanBanner = null
            controller.refresh(token)
        }
    }

    fun startQuoteAndPay(initialMethod: String) {
        if (phase !is RegisterPhase.Building) return
        if (cart.isEmpty()) return
        val session = runtime.localSessionFor(token)
        if (session == null) {
            errorBanner = LocalText("Sign in again to continue.", "سجّل الدخول مجددًا للمتابعة.")
            return
        }
        val createForm = orderCreateForm
        if (createForm == null) {
            errorBanner = LocalText(
                "Order creation is unavailable for this account or catalog revision. Refresh or check permissions.",
                "إنشاء الطلبات غير متاح لهذا الحساب أو مراجعة الكتالوج. حدّث الصفحة أو راجع الصلاحيات.",
            )
            return
        }
        val invalidItem = cart.firstOrNull { parseCanonicalPositiveDecimal(it.quantity) == null }
        if (invalidItem != null) {
            errorBanner = LocalText(
                "Enter a valid positive quantity for ${invalidItem.title.english}.",
                "أدخل كمية موجبة صالحة للصنف ${invalidItem.title.arabic}.",
            )
            return
        }
        val expectedCatalogRev = createForm.fields
            .filterIsInstance<LocalFormField.Scalar>()
            .firstOrNull { it.field == LocalField.EXPECTED_CATALOG_REVISION }
            ?.initialValue as? LocalScalarValue.Integer
        if (expectedCatalogRev == null) {
            errorBanner = LocalText("Catalog revision is unavailable. Tap Refresh.", "مراجعة الكتالوج غير متاحة. اضغط تحديث.")
            return
        }
        val activityCode = selectedActivity ?: activityChoices.firstOrNull()?.code ?: "RETAIL"
        val channelCode = selectedChannel.ifBlank { channelChoices.firstOrNull()?.code ?: "COUNTER" }
        val orderId = DomainId.random()
        val lines = cart.map { item ->
            val qtyCanonical = parseCanonicalPositiveDecimal(item.quantity)!!
            LocalInputLine(
                lineId = DomainId.random(),
                values = listOf(
                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(item.skuRef)),
                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyCanonical)),
                ),
            )
        }
        val createIntent = LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.ORDER_CREATE,
            formVersion = createForm.version,
            reference = null,
            values = listOf(
                LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderId)),
                LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, expectedCatalogRev),
                LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(activityCode)),
                LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(channelCode)),
            ),
            lineField = LocalField.LINES,
            lines = lines,
        )

        errorBanner = null
        phase = RegisterPhase.Quoting
        scope.launch {
            try {
                when (val staged = session.workflows.stage(createIntent)) {
                    is LocalStageResult.Staged -> {
                        when (val submitted = session.workflows.submit(staged.operation.operationId)) {
                            is LocalOperationResult.Recorded -> {
                                runCatching { session.workflows.acknowledgeRecorded(submitted.operationId) }
                                if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                    errorBanner = submitted.message
                                    phase = RegisterPhase.Building
                                    return@launch
                                }
                                val createdOrderId = submitted.result?.reference?.id ?: orderId
                                val readOrder = session.workflows.read(
                                    LocalWorkflowQuery(
                                        workflow = LocalWorkflow.CHECKOUT,
                                        reference = LocalRecordReference(LocalRecordKind.ORDER, createdOrderId),
                                    ),
                                )
                                when (readOrder) {
                                    is LocalReadResult.Available -> {
                                        val orderPage = readOrder.page
                                        val atomicForm = orderPage.forms.firstOrNull {
                                            it.action == LocalAction.SALE_FINALIZE && it.version == 3
                                        }
                                        val orderRecord = orderPage.records.firstOrNull {
                                            it.reference.kind == LocalRecordKind.ORDER
                                        }
                                        val lineRecords = orderPage.records.filter {
                                            it.reference.kind == LocalRecordKind.ORDER_LINE
                                        }
                                        if (atomicForm == null) {
                                            val payableText = orderRecord?.values
                                                ?.firstOrNull { it.label.english.contains("payable", ignoreCase = true) || it.label.english.contains("total", ignoreCase = true) }
                                                ?.value?.english ?: "—"
                                            phase = RegisterPhase.NeedsCashSession(createdOrderId, payableText)
                                            return@launch
                                        }
                                        val amountStr = (atomicForm.fields
                                            .filterIsInstance<LocalFormField.Scalar>()
                                            .firstOrNull { it.field == LocalField.AMOUNT }
                                            ?.initialValue as? LocalScalarValue.Decimal)?.canonical ?: "0.00"
                                        val payableMinor = parseEgpMinor(amountStr) ?: 0L
                                        val hasExternal = atomicForm.fields
                                            .filterIsInstance<LocalFormField.Scalar>()
                                            .firstOrNull { it.field == LocalField.PAYMENT_METHOD }
                                            ?.choices?.any { it.code == "EXTERNAL" } == true
                                        val effectiveMethod = if (initialMethod == "EXTERNAL" && !hasExternal) "CASH" else initialMethod
                                        phase = RegisterPhase.ConfirmPayment(
                                            orderId = createdOrderId,
                                            orderRecord = orderRecord,
                                            lineRecords = lineRecords,
                                            atomicForm = atomicForm,
                                            payableMinor = payableMinor,
                                            initialMethod = effectiveMethod,
                                        )
                                    }
                                    is LocalReadResult.Unavailable -> {
                                        errorBanner = LocalText(
                                            "Order was created, but quote details could not be read (${readOrder.problem.name}). Check Orders.",
                                            "تم إنشاء الطلب لكن تعذرت قراءة تفاصيل عرض السعر (${readOrder.problem.name}). راجع الطلبات.",
                                        )
                                        phase = RegisterPhase.Building
                                    }
                                }
                            }
                            is LocalOperationResult.Pending -> {
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operation.operationId,
                                    reason = LocalText(
                                        "Order requires supervisor approval or confirmation before checkout.",
                                        "يتطلب الطلب موافقة مشرف أو تأكيدًا قبل إتمام البيع.",
                                    ),
                                )
                            }
                            is LocalOperationResult.Unresolved -> {
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operationId,
                                    reason = LocalText(
                                        "Order outcome is unresolved (${submitted.problem.name}). Check the original outcome before retrying.",
                                        "نتيجة الطلب غير محسومة (${submitted.problem.name}). تحقق من النتيجة الأصلية قبل إعادة المحاولة.",
                                    ),
                                )
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        errorBanner = LocalText(
                            "Could not prepare order (${staged.problem.name}). Verify stock, pricing, and permissions.",
                            "تعذر تجهيز الطلب (${staged.problem.name}). تحقق من المخزون والأسعار والصلاحيات.",
                        )
                        phase = RegisterPhase.Building
                    }
                    is LocalStageResult.Uncertain -> {
                        phase = RegisterPhase.NeedsRecovery(
                            operationId = staged.operationId,
                            reason = LocalText(
                                "Order save status is uncertain (${(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name}). Inspect the saved operation before retrying.",
                                "حالة حفظ الطلب غير مؤكدة (${(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name}). افحص العملية المحفوظة قبل إعادة المحاولة.",
                            ),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                errorBanner = LocalText("Unable to reach the local Master.", "تعذر الاتصال بالجهاز الرئيسي المحلي.")
                phase = RegisterPhase.Building
            }
        }
    }

    fun commitAtomicCheckout(
        confirm: RegisterPhase.ConfirmPayment,
        methodCode: String,
        tenderedMinor: Long,
        selectedTenderId: String?,
        terminal: String,
        externalRef: String,
    ) {
        val session = runtime.localSessionFor(token) ?: return
        val scalars = confirm.atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
        val values = mutableListOf<LocalScalarInput>()
        val nowIso = UtcInstant(Clock.System.now()).canonicalString()
        for (field in scalars) {
            when (field.field) {
                LocalField.PAYMENT_METHOD -> values += LocalScalarInput(field.field, LocalScalarValue.Choice(methodCode))
                LocalField.TENDERED_AMOUNT -> {
                    val amountVal = if (methodCode == "CASH") formatEgpMinorCanonical(tenderedMinor)
                    else formatEgpMinorCanonical(confirm.payableMinor)
                    values += LocalScalarInput(field.field, LocalScalarValue.Decimal(amountVal))
                }
                LocalField.TENDER_ID -> if (methodCode == "EXTERNAL" && !selectedTenderId.isNullOrBlank()) {
                    values += LocalScalarInput(field.field, LocalScalarValue.Choice(selectedTenderId))
                }
                LocalField.PAYMENT_TERMINAL -> if (methodCode == "EXTERNAL" && terminal.isNotBlank()) {
                    values += LocalScalarInput(field.field, LocalScalarValue.Text(terminal.trim().take(128)))
                }
                LocalField.EXTERNAL_REFERENCE -> if (methodCode == "EXTERNAL" && externalRef.isNotBlank()) {
                    values += LocalScalarInput(field.field, LocalScalarValue.Text(externalRef.trim().take(128)))
                }
                LocalField.OCCURRED_AT -> values += LocalScalarInput(field.field, LocalScalarValue.Text(nowIso))
                else -> field.initialValue?.let { initVal ->
                    values += LocalScalarInput(field.field, initVal)
                }
            }
        }
        val saleIdFromForm = (scalars.firstOrNull { it.field == LocalField.SALE_ID }?.initialValue as? LocalScalarValue.Identifier)?.value
        val intent = LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.SALE_FINALIZE,
            formVersion = confirm.atomicForm.version,
            reference = LocalRecordReference(LocalRecordKind.ORDER, confirm.orderId),
            values = values,
        )
        val cartSnapshot = cart.toList()
        phase = RegisterPhase.Committing
        errorBanner = null

        scope.launch {
            try {
                when (val staged = session.workflows.stage(intent)) {
                    is LocalStageResult.Staged -> {
                        when (val submitted = session.workflows.submit(staged.operation.operationId)) {
                            is LocalOperationResult.Recorded -> {
                                runCatching { session.workflows.acknowledgeRecorded(submitted.operationId) }
                                if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                    errorBanner = submitted.message
                                    phase = confirm
                                    return@launch
                                }
                                val changeMinor = if (methodCode == "CASH") (tenderedMinor - confirm.payableMinor).coerceAtLeast(0L) else 0L
                                val receiptLines = cartSnapshot.mapIndexed { idx, item ->
                                    val masterLineAmount = confirm.lineRecords.getOrNull(idx)
                                        ?.values?.firstOrNull { it.label.english.contains("payable", ignoreCase = true) }
                                        ?.value?.english
                                        ?: ""
                                    LocalReceiptLineItem(
                                        nameEn = item.title.english,
                                        nameAr = item.title.arabic.takeIf { it != item.title.english },
                                        quantityText = item.quantity,
                                        amountText = masterLineAmount.ifBlank { "—" },
                                    )
                                }
                                val totalText = "${formatEgpMinorCanonical(confirm.payableMinor)} EGP"
                                val paidText = if (methodCode == "CASH") {
                                    "${formatEgpMinorCanonical(tenderedMinor)} EGP"
                                } else {
                                    "$totalText (${t("Card", "بطاقة")})"
                                }
                                val changeText = if (methodCode == "CASH" && changeMinor > 0L) {
                                    "${formatEgpMinorCanonical(changeMinor)} EGP"
                                } else null
                                val committedSaleId = submitted.result?.reference?.id ?: saleIdFromForm
                                val receiptSummary = LocalSaleReceiptSummary(
                                    saleId = committedSaleId,
                                    orderId = confirm.orderId,
                                    receiptNumber = LocalSaleReceiptPrinter.shortReceiptNumber(committedSaleId, confirm.orderId),
                                    branchNameEn = runtimePresentation.display?.branchName ?: "Ukkera POS",
                                    cashierName = runtimePresentation.display?.actorName ?: "Cashier",
                                    timestampUtc = nowIso,
                                    lines = receiptLines,
                                    subtotalText = totalText,
                                    totalText = totalText,
                                    paymentMethodCode = methodCode,
                                    paidText = paidText,
                                    changeText = changeText,
                                )
                                cart = emptyList()
                                compactTicketOpen = false
                                phase = RegisterPhase.Completed(
                                    receipt = receiptSummary,
                                    reprintCount = 0,
                                    hardwareStatus = null,
                                    hardwareBusy = true,
                                )
                                val hwStatus = withContext(Dispatchers.Default) {
                                    LocalSaleReceiptPrinter.dispatchSaleReceipt(
                                        gateway = runtime.dependencies.peripherals,
                                        summary = receiptSummary,
                                        isReprint = false,
                                        reprintSequence = 0,
                                    )
                                }
                                val currentPhase = phase
                                if (currentPhase is RegisterPhase.Completed && currentPhase.receipt == receiptSummary) {
                                    phase = currentPhase.copy(hardwareStatus = hwStatus, hardwareBusy = false)
                                }
                            }
                            is LocalOperationResult.Pending -> {
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operation.operationId,
                                    reason = LocalText(
                                        "Checkout requires supervisor approval or confirmation before completion.",
                                        "يتطلب إتمام البيع موافقة مشرف أو تأكيدًا قبل الإنهاء.",
                                    ),
                                )
                            }
                            is LocalOperationResult.Unresolved -> {
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operationId,
                                    reason = LocalText(
                                        "Checkout outcome is unresolved (${submitted.problem.name}). Do not charge the customer again — check outcome first.",
                                        "نتيجة البيع غير محسومة (${submitted.problem.name}). لا تحصّل المبلغ مجددًا — تحقق من النتيجة أولًا.",
                                    ),
                                )
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        errorBanner = LocalText(
                            "Payment could not be staged (${staged.problem.name}). Verify cash drawer status and permissions.",
                            "تعذر تجهيز الدفع (${staged.problem.name}). تحقق من حالة درج النقدية والصلاحيات.",
                        )
                        phase = confirm
                    }
                    is LocalStageResult.Uncertain -> {
                        phase = RegisterPhase.NeedsRecovery(
                            operationId = staged.operationId,
                            reason = LocalText(
                                "Payment save status is uncertain (${(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name}). Check original outcome before retrying.",
                                "حالة حفظ الدفع غير مؤكدة (${(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name}). تحقق من النتيجة الأصلية قبل إعادة المحاولة.",
                            ),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                errorBanner = LocalText("Unable to complete checkout on Master.", "تعذر إتمام البيع على الجهاز الرئيسي.")
                phase = confirm
            }
        }
    }

    fun reprintCompletedReceipt(completed: RegisterPhase.Completed) {
        if (completed.hardwareBusy) return
        val nextSeq = completed.reprintCount + 1
        phase = completed.copy(reprintCount = nextSeq, hardwareBusy = true)
        scope.launch {
            val status = withContext(Dispatchers.Default) {
                LocalSaleReceiptPrinter.dispatchSaleReceipt(
                    gateway = runtime.dependencies.peripherals,
                    summary = completed.receipt,
                    isReprint = true,
                    reprintSequence = nextSeq,
                )
            }
            val current = phase
            if (current is RegisterPhase.Completed && current.receipt == completed.receipt) {
                phase = current.copy(hardwareStatus = status, hardwareBusy = false)
            }
        }
    }

    fun checkRecoveryOutcome(recovery: RegisterPhase.NeedsRecovery) {
        if (recovery.checking) return
        val session = runtime.localSessionFor(token) ?: return
        phase = recovery.copy(checking = true)
        scope.launch {
            when (val looked = runCatching { session.workflows.lookup(recovery.operationId) }.getOrNull()) {
                is LocalOperationResult.Recorded -> {
                    runCatching { session.workflows.acknowledgeRecorded(looked.operationId) }
                    if (looked.decision == LocalRecordedDecision.APPLIED) {
                        val summary = looked.result?.let { rec ->
                            LocalSaleReceiptPrinter.buildReceiptSummaryFromRecord(
                                record = rec,
                                branchName = runtimePresentation.display?.branchName,
                                cashierName = runtimePresentation.display?.actorName,
                            )
                        }
                        if (summary != null) {
                            cart = emptyList()
                            phase = RegisterPhase.Completed(summary, reprintCount = 0, hardwareStatus = null)
                        } else {
                            errorBanner = looked.message
                            phase = RegisterPhase.Building
                        }
                    } else {
                        errorBanner = looked.message
                        phase = RegisterPhase.Building
                    }
                }
                else -> {
                    phase = recovery.copy(checking = false)
                    onOpenAdvanced()
                }
            }
        }
    }

    val focusSearch: () -> Unit = {
        scope.launch {
            runCatching {
                catalogListState.scrollToItem(0)
                searchFocus.requestFocus()
            }
        }
    }
    DisposableEffect(registerSearchShortcut) {
        registerSearchShortcut(focusSearch)
        onDispose { registerSearchShortcut(null) }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed)) {
                    focusSearch()
                    true
                } else false
            },
    ) {
        val availableWidth = maxWidth
        val split = availableWidth.value / LocalDensity.current.fontScale >= 740f
        val busy = state.working || phase is RegisterPhase.Quoting || phase is RegisterPhase.Committing

        Column(Modifier.fillMaxSize().padding(if (split) 20.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header row
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t("Cashier register", "شاشة الكاشير"), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        t("Tap items or scan barcodes · Master computes exact prices & tax", "اضغط على الأصناف أو امسح الباركود · يحسب الرئيسي الأسعار والضريبة بدقة"),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
                OutlinedButton(
                    onClick = { controller.refresh(token) },
                    enabled = !busy,
                    modifier = Modifier.touchTarget(),
                ) { Text(copy(Copy.REFRESH)) }
                OutlinedButton(
                    onClick = onOpenAdvanced,
                    enabled = !busy,
                    modifier = Modifier.touchTarget(),
                ) { Text(t("Advanced / Recovery", "متقدم / الاسترداد")) }
            }

            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            // Pending recovery alert banner
            if (state.recoveryRequired || state.pending.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(14.dp), color = AmberSurface, border = BorderStroke(1.dp, Outline)) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            t(
                                "Pending or unresolved operation retained (${state.pending.size}). Resolve before starting new sales.",
                                "توجد عملية معلقة أو غير محسومة (${language.digits(state.pending.size.toString())}). احسمها قبل بدء مبيعات جديدة.",
                            ),
                            color = AmberText,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = onOpenAdvanced, modifier = Modifier.touchTarget()) {
                            Text(t("Resolve now", "حسم الآن"))
                        }
                    }
                }
            }

            state.readProblem?.let { problem ->
                Notice(localProblem(problem), caution = true)
            }
            errorBanner?.let { err ->
                Notice(
                    language.text(err),
                    caution = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
            scanBanner?.let { (msg, caution) ->
                Notice(
                    msg,
                    caution = caution,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            // Completed receipt card or cash-session prompt or main register
            when (val currentPhase = phase) {
                is RegisterPhase.Completed -> {
                    RegisterCompletedReceiptCard(
                        completed = currentPhase,
                        onReprint = { reprintCompletedReceipt(currentPhase) },
                        onNewSale = {
                            phase = RegisterPhase.Building
                            errorBanner = null
                            scanBanner = null
                            controller.refresh(token)
                        },
                    )
                }
                is RegisterPhase.NeedsCashSession -> {
                    Surface(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Outline)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeading(
                                t("Open cash drawer required", "يلزم فتح وردية درج النقدية"),
                                t(
                                    "Your order was quoted (${currentPhase.payableText}), but you need an open cash shift to complete payment.",
                                    "تم تسعير الطلب (${BilingualRtlFormatting.isolateCode(currentPhase.payableText)})، لكن يلزم فتح وردية درج النقدية لإتمام الدفع.",
                                ),
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        phase = RegisterPhase.Building
                                        runtime.navigate(NavigationAction.SelectArea(AppArea.DRAWER), token)
                                    },
                                    modifier = Modifier.touchTarget(),
                                ) { Text(t("Open Cash Drawer", "فتح درج النقدية")) }
                                OutlinedButton(
                                    onClick = {
                                        phase = RegisterPhase.Building
                                        controller.selectRecord(LocalRecordReference(LocalRecordKind.ORDER, currentPhase.orderId), token)
                                        onOpenAdvanced()
                                    },
                                    modifier = Modifier.touchTarget(),
                                ) { Text(t("Open order in multi-stage view", "فتح الطلب في العرض المتقدم")) }
                                OutlinedButton(
                                    onClick = { phase = RegisterPhase.Building },
                                    modifier = Modifier.touchTarget(),
                                ) { Text(t("Back to register", "العودة للكاشير")) }
                            }
                        }
                    }
                }
                is RegisterPhase.NeedsRecovery -> {
                    Surface(shape = RoundedCornerShape(16.dp), color = AmberSurface, border = BorderStroke(1.dp, Outline)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeading(t("Verify operation outcome", "التحقق من نتيجة العملية"))
                            Text(language.text(currentPhase.reason), color = AmberText)
                            IdentifierText(copy(Copy.OPERATION_ID), currentPhase.operationId.value)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { checkRecoveryOutcome(currentPhase) },
                                    enabled = !currentPhase.checking,
                                    modifier = Modifier.touchTarget(),
                                ) { Text(t("Check outcome", "فحص النتيجة")) }
                                OutlinedButton(
                                    onClick = onOpenAdvanced,
                                    enabled = !currentPhase.checking,
                                    modifier = Modifier.touchTarget(),
                                ) { Text(t("Open full recovery view", "فتح عرض الاسترداد الكامل")) }
                            }
                        }
                    }
                }
                else -> {
                    if (split) {
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            // Left: Search & Product Grid
                            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                RegisterSearchField(
                                    query = state.search,
                                    enabled = !busy,
                                    focusRequester = searchFocus,
                                    onChange = { controller.changeSearch(it, token) },
                                    enterHeld = searchEnterHeld,
                                    setEnterHeld = { searchEnterHeld = it },
                                    onSubmit = submitScanOrSearch,
                                )
                                if (skus.isEmpty()) {
                                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                t("No products found in this catalog page.", "لم يُعثر على منتجات في هذه الصفحة."),
                                                color = Muted,
                                            )
                                            OutlinedButton(
                                                onClick = { runtime.navigate(NavigationAction.SelectArea(AppArea.CATALOG), token) },
                                                modifier = Modifier.touchTarget(),
                                            ) { Text(t("Add products in Catalog", "إضافة منتجات من الكتالوج")) }
                                        }
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Adaptive((172 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp),
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        items(skus, key = { it.reference.id.value }) { sku ->
                                            val inCart = cart.firstOrNull { it.skuRef.id == sku.reference.id }?.quantity
                                            RegisterProductTile(sku, inCart, enabled = !busy) { addSkuToCart(sku) }
                                        }
                                    }
                                    if (page?.nextCursor != null) {
                                        OutlinedButton(
                                            onClick = { controller.refresh(token, nextPage = true) },
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) { Text(copy(Copy.NEXT_PAGE)) }
                                    }
                                }
                            }
                            // Right: Live Ticket & Pay Panel
                            RegisterTicketPanel(
                                cart = cart,
                                channel = selectedChannel,
                                channels = channelChoices,
                                busy = busy,
                                canSell = orderCreateForm != null && !state.recoveryRequired,
                                onSelectChannel = { selectedChannel = it },
                                onStepQty = ::updateItemQty,
                                onEditQty = ::editItemQty,
                                onRemove = ::removeItem,
                                onClear = { cart = emptyList() },
                                onPayCash = { startQuoteAndPay("CASH") },
                                onPayCard = { startQuoteAndPay("EXTERNAL") },
                                modifier = Modifier.width(if (availableWidth >= 920.dp) 370.dp else 320.dp).fillMaxHeight(),
                            )
                        }
                    } else {
                        // Compact phone layout
                        if (compactTicketOpen) {
                            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { compactTicketOpen = false },
                                    modifier = Modifier.touchTarget(),
                                ) { Text(t("Back to items", "العودة للأصناف")) }
                                RegisterTicketPanel(
                                    cart = cart,
                                    channel = selectedChannel,
                                    channels = channelChoices,
                                    busy = busy,
                                    canSell = orderCreateForm != null && !state.recoveryRequired,
                                    onSelectChannel = { selectedChannel = it },
                                    onStepQty = ::updateItemQty,
                                    onEditQty = ::editItemQty,
                                    onRemove = ::removeItem,
                                    onClear = { cart = emptyList() },
                                    onPayCash = { startQuoteAndPay("CASH") },
                                    onPayCard = { startQuoteAndPay("EXTERNAL") },
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                        } else {
                            LazyColumn(
                                state = catalogListState,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                item(key = "reg-search") {
                                    RegisterSearchField(
                                        query = state.search,
                                        enabled = !busy,
                                        focusRequester = searchFocus,
                                        onChange = { controller.changeSearch(it, token) },
                                        enterHeld = searchEnterHeld,
                                        setEnterHeld = { searchEnterHeld = it },
                                        onSubmit = submitScanOrSearch,
                                    )
                                }
                                if (skus.isEmpty()) {
                                    item(key = "reg-empty") {
                                        Text(t("No products found.", "لا توجد منتجات."), color = Muted)
                                    }
                                }
                                items(skus, key = { it.reference.id.value }) { sku ->
                                    val inCart = cart.firstOrNull { it.skuRef.id == sku.reference.id }?.quantity
                                    RegisterProductTile(sku, inCart, enabled = !busy) { addSkuToCart(sku) }
                                }
                                if (page?.nextCursor != null) {
                                    item(key = "reg-next") {
                                        OutlinedButton(
                                            onClick = { controller.refresh(token, nextPage = true) },
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) { Text(copy(Copy.NEXT_PAGE)) }
                                    }
                                }
                            }
                            Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
                                Row(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        t(
                                            "${cart.size} item(s) in ticket",
                                            "${language.digits(cart.size.toString())} صنف في الفاتورة",
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        onClick = { compactTicketOpen = true },
                                        enabled = cart.isNotEmpty() && !busy,
                                        modifier = Modifier.touchTarget(),
                                    ) { Text(t("Review & Pay", "مراجعة ودفع")) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Payment Confirmation Modal
    val confirmPhase = phase as? RegisterPhase.ConfirmPayment
    if (confirmPhase != null) {
        RegisterPaymentConfirmationDialog(
            confirm = confirmPhase,
            onDismiss = { phase = RegisterPhase.Building },
            onCommit = { method, tenderedMinor, tenderId, terminal, extRef ->
                commitAtomicCheckout(confirmPhase, method, tenderedMinor, tenderId, terminal, extRef)
            },
        )
    }
}

@Composable
private fun RegisterSearchField(
    query: String,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onChange: (String) -> Unit,
    enterHeld: Boolean,
    setEnterHeld: (Boolean) -> Unit,
    onSubmit: () -> Unit,
) {
    val language = LocalAppLanguage.current
    OutlinedTextField(
        value = query,
        onValueChange = { onChange(it.take(128)) },
        enabled = enabled,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        label = { Text(copy(Copy.LOCAL_SEARCH)) },
        placeholder = {
            Text(
                language.text(
                    LocalText(
                        "Scan barcode / scale label or search SKU (Ctrl+K)",
                        "امسح الباركود أو ملصق الميزان أو ابحث عن صنف",
                    ),
                ),
            )
        },
        leadingIcon = { PosIcon(Glyph.SEARCH) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { if (!it.isFocused) setEnterHeld(false) }
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                    when (event.type) {
                        KeyEventType.KeyDown -> {
                            if (!enterHeld) {
                                setEnterHeld(true)
                                onSubmit()
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            setEnterHeld(false)
                            true
                        }
                        else -> false
                    }
                } else false
            },
    )
}

@Composable
private fun RegisterProductTile(
    sku: LocalRecord,
    quantityInCart: String?,
    enabled: Boolean,
    onAdd: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val name = language.text(sku.title)
    val code = sku.status?.let(language::text).orEmpty()
    val addDesc = copy(Copy.ADD_ITEM, name)
    Surface(
        onClick = onAdd,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (quantityInCart != null) 2.dp else 1.dp, if (quantityInCart != null) Forest else Outline),
        modifier = Modifier.fillMaxWidth().visibleKeyboardFocus().semantics {
            role = Role.Button
            contentDescription = addDesc
        },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            if (code.isNotBlank()) {
                Text(
                    BilingualRtlFormatting.isolateCode(code),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                if (quantityInCart != null) {
                    StatusPill(
                        language.text(
                            LocalText("In ticket: $quantityInCart", "في الفاتورة: ${language.digits(quantityInCart)}"),
                        ),
                    )
                } else {
                    Text(language.text(LocalText("Tap to add", "اضغط للإضافة")), style = MaterialTheme.typography.labelMedium, color = Muted)
                }
                PosIcon(Glyph.PLUS, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegisterTicketPanel(
    cart: List<RegisterCartItem>,
    channel: String,
    channels: List<LocalChoice>,
    busy: Boolean,
    canSell: Boolean,
    onSelectChannel: (String) -> Unit,
    onStepQty: (DomainId, Int) -> Unit,
    onEditQty: (DomainId, String) -> Unit,
    onRemove: (DomainId) -> Unit,
    onClear: () -> Unit,
    onPayCash: () -> Unit,
    onPayCard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))

    Surface(modifier = modifier, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(t("Current ticket", "الفاتورة الحالية"), style = MaterialTheme.typography.titleLarge)
                if (cart.isNotEmpty()) {
                    TextButton(onClick = onClear, enabled = !busy, modifier = Modifier.touchTarget()) {
                        Text(t("Clear", "مسح"))
                    }
                }
            }
            if (channels.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(channels, key = { it.code }) { choice ->
                        FilterChip(
                            selected = channel == choice.code,
                            enabled = !busy,
                            onClick = { onSelectChannel(choice.code) },
                            label = { Text(language.text(choice.label)) },
                            modifier = Modifier.touchTarget(),
                        )
                    }
                }
            }
            HorizontalDivider(color = Outline)
            if (cart.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        t("Tap a product or scan a barcode to start a sale.", "اضغط على منتج أو امسح باركود لبدء البيع."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                    )
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(cart, key = { it.skuRef.id.value }) { item ->
                        Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Outline)) {
                            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        language.text(item.title),
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = { onRemove(item.skuRef.id) },
                                        enabled = !busy,
                                    ) { Text(t("Remove", "حذف")) }
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedButton(
                                        onClick = { onStepQty(item.skuRef.id, -1) },
                                        enabled = !busy,
                                        modifier = Modifier.touchTarget(),
                                    ) { Text("−") }
                                    OutlinedTextField(
                                        value = item.quantity,
                                        onValueChange = { onEditQty(item.skuRef.id, it) },
                                        enabled = !busy,
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedButton(
                                        onClick = { onStepQty(item.skuRef.id, +1) },
                                        enabled = !busy,
                                        modifier = Modifier.touchTarget(),
                                    ) { Text("+") }
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = Outline)
            Text(
                t(
                    "Master calculates exact authoritative totals & taxes on payment review.",
                    "يحسب الجهاز الرئيسي الإجمالي والضريبة بدقة عند مراجعة الدفع.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Button(
                onClick = onPayCash,
                enabled = cart.isNotEmpty() && !busy && canSell,
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(t("Pay Cash", "الدفع نقدًا"), fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onPayCard,
                enabled = cart.isNotEmpty() && !busy && canSell,
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(t("Pay Card / External", "الدفع بالبطاقة / خارجي"))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegisterPaymentConfirmationDialog(
    confirm: RegisterPhase.ConfirmPayment,
    onDismiss: () -> Unit,
    onCommit: (methodCode: String, tenderedMinor: Long, tenderId: String?, terminal: String, extRef: String) -> Unit,
) {
    val language = LocalAppLanguage.current
    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))

    val scalars = remember(confirm.atomicForm) {
        confirm.atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
    }
    val methods = remember(scalars) {
        scalars.firstOrNull { it.field == LocalField.PAYMENT_METHOD }?.choices
            ?: listOf(LocalChoice("CASH", LocalText("Cash", "نقدًا")))
    }
    val externalTenders = remember(scalars) {
        scalars.firstOrNull { it.field == LocalField.TENDER_ID }?.choices.orEmpty()
    }
    var method by remember(confirm.orderId) { mutableStateOf(confirm.initialMethod) }
    var tenderedText by remember(confirm.orderId) { mutableStateOf(formatEgpMinorCanonical(confirm.payableMinor)) }
    var selectedTenderId by remember(confirm.orderId) { mutableStateOf(externalTenders.firstOrNull()?.code) }
    var terminal by remember(confirm.orderId) { mutableStateOf("") }
    var externalRef by remember(confirm.orderId) { mutableStateOf("") }

    val tenderedMinor = parseEgpMinor(tenderedText)
    val cashSufficient = method != "CASH" || (tenderedMinor != null && tenderedMinor >= confirm.payableMinor)
    val externalReady = method != "EXTERNAL" || !selectedTenderId.isNullOrBlank()
    val changeMinor = if (method == "CASH" && tenderedMinor != null && tenderedMinor > confirm.payableMinor) {
        tenderedMinor - confirm.payableMinor
    } else 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Confirm payment", "تأكيد الدفع")) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(shape = RoundedCornerShape(12.dp), color = Mint, border = BorderStroke(1.dp, Outline)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t("Total due", "الإجمالي المستحق"), style = MaterialTheme.typography.labelLarge, color = Forest)
                        Text(
                            language.money(Money(Currency.EGP, confirm.payableMinor)),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Forest,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (methods.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        methods.forEach { choice ->
                            FilterChip(
                                selected = method == choice.code,
                                onClick = { method = choice.code },
                                label = { Text(language.text(choice.label)) },
                                modifier = Modifier.touchTarget(),
                            )
                        }
                    }
                }
                if (method == "CASH") {
                    OutlinedTextField(
                        value = tenderedText,
                        onValueChange = { tenderedText = it.filter { ch -> ch in '0'..'9' || ch == '.' }.take(16) },
                        singleLine = true,
                        isError = !cashSufficient,
                        label = { Text(t("Cash received (EGP)", "المبلغ المستلم نقدًا (جنيه)")) },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { tenderedText = formatEgpMinorCanonical(confirm.payableMinor) }) {
                            Text(t("Exact", "المبلغ الدقيق"))
                        }
                        listOf(5000L to "+50", 10000L to "+100", 20000L to "+200").forEach { (addMinor, label) ->
                            OutlinedButton(onClick = {
                                val next = ((confirm.payableMinor + addMinor - 1) / addMinor) * addMinor
                                tenderedText = formatEgpMinorCanonical(maxOf(confirm.payableMinor, next))
                            }) { Text(label) }
                        }
                    }
                    if (cashSufficient && changeMinor > 0L) {
                        TotalRow(
                            t("Change due", "الباقي للعميل"),
                            language.money(Money(Currency.EGP, changeMinor)),
                            prominent = true,
                        )
                    }
                } else {
                    Text(t("Select card / external tender", "اختر وسيلة الدفع الخارجية / البطاقة"), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        externalTenders.forEach { choice ->
                            FilterChip(
                                selected = selectedTenderId == choice.code,
                                onClick = { selectedTenderId = choice.code },
                                label = { Text(language.text(choice.label)) },
                                modifier = Modifier.touchTarget(),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = terminal,
                        onValueChange = { terminal = it.take(128) },
                        singleLine = true,
                        label = { Text(t("Terminal ID (optional)", "رقم جهاز الدفع (اختياري)")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = externalRef,
                        onValueChange = { externalRef = it.take(128) },
                        singleLine = true,
                        label = { Text(t("Approval / reference # (optional)", "رقم الموافقة / المرجع (اختياري)")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val paidMinor = if (method == "CASH") (tenderedMinor ?: confirm.payableMinor) else confirm.payableMinor
                    onCommit(method, paidMinor, selectedTenderId, terminal, externalRef)
                },
                enabled = cashSufficient && externalReady,
                modifier = Modifier.touchTarget(),
            ) { Text(t("Complete sale", "إتمام البيع")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.touchTarget()) {
                Text(copy(Copy.CLOSE))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegisterCompletedReceiptCard(
    completed: RegisterPhase.Completed,
    onReprint: () -> Unit,
    onNewSale: () -> Unit,
) {
    val language = LocalAppLanguage.current
    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))
    val receipt = completed.receipt

    Surface(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Outline)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusPill(t("Sale completed", "تم البيع بنجاح"))
            SectionHeading(
                t("Receipt ${receipt.receiptNumber}", "إيصال ${BilingualRtlFormatting.isolateCode(receipt.receiptNumber)}"),
                "${receipt.branchNameEn} · ${receipt.cashierName}",
            )
            TotalRow(t("Total", "الإجمالي"), receipt.totalText, prominent = true)
            receipt.paidText?.let { TotalRow(t("Paid", "المدفوع"), it) }
            receipt.changeText?.let { TotalRow(t("Change", "الباقي"), it, prominent = true) }
            HorizontalDivider(color = Outline)
            receipt.lines.forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${line.quantityText} × ${line.nameEn}", style = MaterialTheme.typography.bodyMedium)
                    Text(line.amountText, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (completed.hardwareBusy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(t("Sending receipt to thermal printer…", "جارٍ إرسال الإيصال إلى الطابعة الحرارية…"), style = MaterialTheme.typography.bodySmall)
            }
            completed.hardwareStatus?.let { hw ->
                Notice(language.text(hw.message), caution = hw.caution)
            }
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onNewSale,
                    modifier = Modifier.touchTarget(),
                ) { Text(t("New sale", "بيع جديد")) }
                OutlinedButton(
                    onClick = onReprint,
                    enabled = !completed.hardwareBusy,
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(
                        if (completed.reprintCount == 0) t("Reprint receipt", "إعادة طباعة الإيصال")
                        else t("Reprint receipt (#${completed.reprintCount + 1})", "إعادة طباعة الإيصال (#${completed.reprintCount + 1})"),
                    )
                }
            }
        }
    }
}

// --- Pure exact-decimal helpers (ZERO floating-point math) ---

internal fun parseEgpMinor(raw: String): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
    if (whole < 0L || whole > Long.MAX_VALUE / 100L - 1L) return null
    val frac = if (parts.size == 2) parts[1] else ""
    if (frac.length > 2 || frac.any { it !in '0'..'9' }) return null
    val minorPart = when (frac.length) {
        0 -> 0L
        1 -> (frac[0] - '0') * 10L
        else -> frac.toLong()
    }
    return whole * 100L + minorPart
}

internal fun formatEgpMinorCanonical(minor: Long): String {
    val safe = minor.coerceAtLeast(0L)
    val whole = safe / 100L
    val cents = (safe % 100L).toString().padStart(2, '0')
    return "$whole.$cents"
}

internal fun parseCanonicalPositiveDecimal(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    val wholeStr = parts[0].trimStart('0').ifEmpty { "0" }
    if (wholeStr.any { it !in '0'..'9' }) return null
    val fracStr = if (parts.size == 2) parts[1] else ""
    if (fracStr.any { it !in '0'..'9' }) return null
    if (wholeStr == "0" && fracStr.all { it == '0' }) return null
    val trimmedFrac = fracStr.trimEnd('0')
    return if (trimmedFrac.isEmpty()) wholeStr else "$wholeStr.$trimmedFrac"
}

internal fun normalizeCanonicalDecimal(raw: String, scale: Int): String =
    parseCanonicalPositiveDecimal(raw) ?: "1"

internal fun addCanonicalDecimals(a: String, b: String, scale: Int): String {
    val s = scale.coerceIn(0, 6)
    val factor = pow10(s)
    val va = parseScaled(a, s) ?: factor
    val vb = parseScaled(b, s) ?: factor
    return formatScaled(va + vb, s)
}

internal fun stepCanonicalDecimal(current: String, step: Int, scale: Int): String? {
    val s = scale.coerceIn(0, 6)
    val factor = pow10(s)
    val cur = parseScaled(current, s) ?: factor
    val next = cur + step.toLong() * factor
    return if (next <= 0L) null else formatScaled(next, s)
}

private fun pow10(exp: Int): Long {
    var result = 1L
    repeat(exp) { result *= 10L }
    return result
}

private fun parseScaled(raw: String, scale: Int): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
    val fracRaw = if (parts.size == 2) parts[1] else ""
    if (fracRaw.any { it !in '0'..'9' }) return null
    val padded = fracRaw.take(scale).padEnd(scale, '0')
    val frac = if (scale == 0) 0L else (padded.toLongOrNull() ?: return null)
    return whole * pow10(scale) + frac
}

private fun formatScaled(scaled: Long, scale: Int): String {
    if (scale == 0) return scaled.toString()
    val factor = pow10(scale)
    val whole = scaled / factor
    val frac = (scaled % factor).toString().padStart(scale, '0').trimEnd('0')
    return if (frac.isEmpty()) whole.toString() else "$whole.$frac"
}

/** Inline marked-reprint action for completed paid sales in Orders or Advanced Checkout. */
@Composable
internal fun SaleReprintActionRow(
    record: LocalRecord,
    branchName: String?,
    actorName: String?,
    peripherals: com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var reprintCount by remember(record.reference.id) { mutableIntStateOf(0) }
    var busy by remember(record.reference.id) { mutableStateOf(false) }
    var status by remember(record.reference.id) { mutableStateOf<LocalReceiptDispatchStatus?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                if (busy) return@OutlinedButton
                busy = true
                val nextSeq = reprintCount + 1
                reprintCount = nextSeq
                scope.launch {
                    val summary = LocalSaleReceiptPrinter.buildReceiptSummaryFromRecord(
                        record = record,
                        branchName = branchName,
                        cashierName = actorName,
                    )
                    status = withContext(Dispatchers.Default) {
                        LocalSaleReceiptPrinter.dispatchSaleReceipt(
                            gateway = peripherals,
                            summary = summary,
                            isReprint = true,
                            reprintSequence = nextSeq,
                        )
                    }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.touchTarget(),
        ) {
            Text(
                language.text(
                    if (reprintCount == 0) LocalText("Reprint receipt", "إعادة طباعة الإيصال")
                    else LocalText("Reprint receipt (#${reprintCount + 1})", "إعادة طباعة الإيصال (#${reprintCount + 1})"),
                ),
            )
        }
        status?.let { feedback ->
            Notice(language.text(feedback.message), caution = feedback.caution)
        }
    }
}
