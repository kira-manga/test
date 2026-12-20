package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.LeaveGuard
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
    val unitPrice: LocalText? = null,
)

private data class PendingScanAutoAdd(
    val targetCode: String,
    val qtyText: String,
    val previousPage: LocalWorkflowPage?,
)

private data class ActiveDraftOrder(
    val orderId: DomainId,
    val cartSignature: List<Pair<DomainId, String>>,
    val channel: String,
    val activity: String,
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
        val requiresPayment: Boolean = true,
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
        val action: LocalAction,
        val preferredMethod: String = "CASH",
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
    val catalogGridState = rememberLazyGridState()
    val scanCoordinator = remember { LocalScanInputCoordinatorV1(peripheralConfig) }
    LaunchedEffect(peripheralConfig) { scanCoordinator.updateConfig(peripheralConfig) }

    var cart by remember(controller) { mutableStateOf<List<RegisterCartItem>>(emptyList()) }
    var selectedChannel by remember(controller) { mutableStateOf("COUNTER") }
    var selectedActivity by remember(controller) { mutableStateOf<String?>(null) }
    var phase by remember(controller) { mutableStateOf<RegisterPhase>(RegisterPhase.Building) }
    var activeDraftOrder by remember(controller) { mutableStateOf<ActiveDraftOrder?>(null) }
    var mutationInFlight by remember(controller) { mutableStateOf(false) }
    var errorBanner by remember(controller) { mutableStateOf<LocalText?>(null) }
    var scanBanner by remember(controller) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var searchEnterHeld by remember(controller) { mutableStateOf(false) }
    var pendingWeightScan by remember(controller) { mutableStateOf<PendingScanAutoAdd?>(null) }
    var compactTicketOpen by remember(controller) { mutableStateOf(false) }

    LaunchedEffect(phase, cart.size) {
        val guard = when {
            phase is RegisterPhase.Quoting || phase is RegisterPhase.Committing || phase is RegisterPhase.NeedsRecovery ->
                LeaveGuard.CRITICAL
            phase is RegisterPhase.ConfirmPayment || cart.isNotEmpty() -> LeaveGuard.DIRTY
            else -> LeaveGuard.CLEAN
        }
        controller.updateFastRegisterLeaveGuard(guard)
    }
    DisposableEffect(controller) {
        onDispose { controller.updateFastRegisterLeaveGuard(LeaveGuard.CLEAN) }
    }

    fun openAdvancedWithRecovery(operationId: OperationId? = null) {
        controller.updateFastRegisterLeaveGuard(LeaveGuard.CLEAN)
        controller.refreshPending(token)
        if (operationId != null) {
            controller.lookup(operationId, token)
        }
        onOpenAdvanced()
    }

    fun requireActiveSession(): BranchUiSession? {
        val session = runtime.localSessionFor(token)
        if (session == null || !runtime.ownsLocalEntry(session, token) || !session.isCurrent()) {
            errorBanner = LocalText("Sign in again to continue.", "سجّل الدخول مجددًا للمتابعة.")
            return null
        }
        return session
    }

    fun handleSessionProblem(session: BranchUiSession, problem: LocalServiceProblem) {
        if (problem == LocalServiceProblem.SESSION_ENDED) {
            runtime.localSessionEnded(session)
        }
    }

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
                unitPrice = extractSkuSellingPriceValue(record),
            )
        }
    }

    // Complete deferred weighed/scanned barcode auto-add ONLY after a fresh page arrives for targetCode.
    LaunchedEffect(page, state.working, state.search, pendingWeightScan) {
        val pending = pendingWeightScan ?: return@LaunchedEffect
        if (state.working) return@LaunchedEffect
        if (page == null || page === pending.previousPage) return@LaunchedEffect
        if (!state.search.trim().equals(pending.targetCode, ignoreCase = true)) {
            pendingWeightScan = null
            return@LaunchedEffect
        }
        val matched = skus.firstOrNull { sku ->
            sku.status?.english.equals(pending.targetCode, ignoreCase = true) ||
                sku.values.any { it.value.english.equals(pending.targetCode, ignoreCase = true) }
        } ?: skus.singleOrNull()
        if (matched != null) {
            addSkuToCart(matched, explicitQty = pending.qtyText)
            pendingWeightScan = null
            controller.changeSearch("", token)
            controller.refresh(token)
        } else {
            pendingWeightScan = null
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
        val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).replace('٫', '.')
        val cleaned = normalized.filter { it in '0'..'9' || it == '.' }.take(16)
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
                            pendingWeightScan = PendingScanAutoAdd(barcode, "1", page)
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
                            pendingWeightScan = PendingScanAutoAdd(decoded.itemCode, kgText, page)
                            controller.changeSearch(decoded.itemCode, token)
                            controller.refresh(token)
                        }
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                        val priceText = formatMoneyGrouped(Money(Currency.EGP, decoded.priceMinor), language)
                        pendingWeightScan = null
                        scanBanner = t(
                            "Scale price label decoded (PLU ${decoded.itemCode} · $priceText) — tap the item and verify exact weight/quantity before charging.",
                            "تمت قراءة ملصق سعر الميزان (الصنف ${BilingualRtlFormatting.isolateCode(decoded.itemCode)} · $priceText) — اختر الصنف وتأكد من الوزن/الكمية الدقيقة قبل التحصيل.",
                        ) to true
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

    suspend fun readOrderAndEnterPayment(
        session: BranchUiSession,
        targetOrderId: DomainId,
        preferredMethod: String,
    ) {
        val readOrder = session.workflows.read(
            LocalWorkflowQuery(
                workflow = LocalWorkflow.CHECKOUT,
                reference = LocalRecordReference(LocalRecordKind.ORDER, targetOrderId),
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
                    phase = RegisterPhase.NeedsCashSession(targetOrderId, payableText)
                    return
                }
                val atomicScalars = atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
                val amountStr = (atomicScalars
                    .firstOrNull { it.field == LocalField.AMOUNT }
                    ?.initialValue as? LocalScalarValue.Decimal)?.canonical
                val payableMinor = amountStr?.let(::parseEgpMinor)
                if (payableMinor == null) {
                    errorBanner = LocalText(
                        "Order total could not be verified from Master. Open Advanced / Orders to review.",
                        "تعذر التحقق من إجمالي الطلب من الجهاز الرئيسي. افتح المتقدم / الطلبات للمراجعة.",
                    )
                    phase = RegisterPhase.Building
                    return
                }
                val paymentMethodField = atomicScalars.firstOrNull { it.field == LocalField.PAYMENT_METHOD }
                val requiresPayment = payableMinor > 0L && paymentMethodField != null
                val hasExternal = paymentMethodField?.choices?.any { it.code == "EXTERNAL" } == true
                val effectiveMethod = when {
                    !requiresPayment -> "NONE"
                    preferredMethod == "EXTERNAL" && !hasExternal -> "CASH"
                    else -> preferredMethod
                }
                phase = RegisterPhase.ConfirmPayment(
                    orderId = targetOrderId,
                    orderRecord = orderRecord,
                    lineRecords = lineRecords,
                    atomicForm = atomicForm,
                    payableMinor = payableMinor,
                    initialMethod = effectiveMethod,
                    requiresPayment = requiresPayment,
                )
            }
            is LocalReadResult.Unavailable -> {
                handleSessionProblem(session, readOrder.problem)
                errorBanner = LocalText(
                    "Order was created, but quote details could not be read (${readOrder.problem.name}). Check Orders.",
                    "تم إنشاء الطلب لكن تعذرت قراءة تفاصيل عرض السعر (${readOrder.problem.name}). راجع الطلبات.",
                )
                phase = RegisterPhase.Building
            }
        }
    }

    fun startQuoteAndPay(initialMethod: String) {
        if (phase !is RegisterPhase.Building || mutationInFlight || state.recoveryRequired || state.working) return
        if (cart.isEmpty()) return
        val session = requireActiveSession() ?: return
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
        val cartSignature = cart.map { it.skuRef.id to parseCanonicalPositiveDecimal(it.quantity)!! }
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

        mutationInFlight = true
        errorBanner = null
        phase = RegisterPhase.Quoting
        scope.launch {
            var stagedOpId: OperationId? = null
            var stagedAction = LocalAction.ORDER_CREATE
            try {
                // Reuse or replace active unlocked draft order instead of orphaning duplicate orders on Master.
                val existingDraft = activeDraftOrder
                if (existingDraft != null && existingDraft.channel == channelCode && existingDraft.activity == activityCode) {
                    if (existingDraft.cartSignature == cartSignature) {
                        readOrderAndEnterPayment(session, existingDraft.orderId, initialMethod)
                        return@launch
                    }
                    val existingRead = session.workflows.read(
                        LocalWorkflowQuery(
                            workflow = LocalWorkflow.CHECKOUT,
                            reference = LocalRecordReference(LocalRecordKind.ORDER, existingDraft.orderId),
                        ),
                    )
                    if (existingRead is LocalReadResult.Unavailable) {
                        handleSessionProblem(session, existingRead.problem)
                        if (existingRead.problem == LocalServiceProblem.SESSION_ENDED) {
                            phase = RegisterPhase.Building
                            return@launch
                        }
                        activeDraftOrder = null
                    } else if (existingRead is LocalReadResult.Available) {
                        val replaceForm = existingRead.page.forms.firstOrNull { it.action == LocalAction.ORDER_REPLACE }
                        if (replaceForm != null) {
                            stagedAction = LocalAction.ORDER_REPLACE
                            val replaceValues = replaceForm.fields
                                .filterIsInstance<LocalFormField.Scalar>()
                                .mapNotNull { f -> f.initialValue?.let { LocalScalarInput(f.field, it) } }
                            val replaceIntent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = LocalAction.ORDER_REPLACE,
                                formVersion = replaceForm.version,
                                reference = LocalRecordReference(LocalRecordKind.ORDER, existingDraft.orderId),
                                values = replaceValues,
                                lineField = LocalField.LINES,
                                lines = lines,
                            )
                            when (val staged = session.workflows.stage(replaceIntent)) {
                                is LocalStageResult.Staged -> {
                                    stagedOpId = staged.operation.operationId
                                    when (val submitted = session.workflows.submit(stagedOpId)) {
                                        is LocalOperationResult.Recorded -> {
                                            try {
                                                session.workflows.acknowledgeRecorded(submitted.operationId)
                                            } catch (c: CancellationException) {
                                                throw c
                                            } catch (_: Exception) {}
                                            if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                                errorBanner = submitted.message
                                                phase = RegisterPhase.Building
                                                return@launch
                                            }
                                            activeDraftOrder = ActiveDraftOrder(existingDraft.orderId, cartSignature, channelCode, activityCode)
                                            readOrderAndEnterPayment(session, existingDraft.orderId, initialMethod)
                                            return@launch
                                        }
                                        is LocalOperationResult.Pending -> {
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = submitted.operation.operationId,
                                                action = LocalAction.ORDER_REPLACE,
                                                preferredMethod = initialMethod,
                                                reason = LocalText(
                                                    "Order update requires supervisor approval or confirmation before checkout.",
                                                    "يتطلب تحديث الطلب موافقة مشرف أو تأكيدًا قبل إتمام البيع.",
                                                ),
                                            )
                                            return@launch
                                        }
                                        is LocalOperationResult.Unresolved -> {
                                            handleSessionProblem(session, submitted.problem)
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = submitted.operationId,
                                                action = LocalAction.ORDER_REPLACE,
                                                preferredMethod = initialMethod,
                                                reason = LocalText(
                                                    "Order update outcome is unresolved (${submitted.problem.name}). Check original outcome before retrying.",
                                                    "نتيجة تحديث الطلب غير محسومة (${submitted.problem.name}). تحقق من النتيجة الأصلية قبل إعادة المحاولة.",
                                                ),
                                            )
                                            return@launch
                                        }
                                    }
                                }
                                is LocalStageResult.NotStaged -> {
                                    handleSessionProblem(session, staged.problem)
                                    errorBanner = LocalText(
                                        "Could not update order (${staged.problem.name}). Verify stock, pricing, and permissions.",
                                        "تعذر تحديث الطلب (${staged.problem.name}). تحقق من المخزون والأسعار والصلاحيات.",
                                    )
                                    phase = RegisterPhase.Building
                                    return@launch
                                }
                                is LocalStageResult.Uncertain -> {
                                    staged.accessProblem?.let { handleSessionProblem(session, it) }
                                    phase = RegisterPhase.NeedsRecovery(
                                        operationId = staged.operationId,
                                        action = LocalAction.ORDER_REPLACE,
                                        preferredMethod = initialMethod,
                                        reason = LocalText(
                                            "Order update save status is uncertain (${(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name}). Inspect the saved operation before retrying.",
                                            "حالة حفظ تحديث الطلب غير مؤكدة (${(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name}). افحص العملية المحفوظة قبل إعادة المحاولة.",
                                        ),
                                    )
                                    return@launch
                                }
                            }
                        } else {
                            activeDraftOrder = null
                        }
                    }
                }

                val orderId = DomainId.random()
                stagedAction = LocalAction.ORDER_CREATE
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
                when (val staged = session.workflows.stage(createIntent)) {
                    is LocalStageResult.Staged -> {
                        stagedOpId = staged.operation.operationId
                        when (val submitted = session.workflows.submit(stagedOpId)) {
                            is LocalOperationResult.Recorded -> {
                                try {
                                    session.workflows.acknowledgeRecorded(submitted.operationId)
                                } catch (c: CancellationException) {
                                    throw c
                                } catch (_: Exception) {}
                                if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                    errorBanner = submitted.message
                                    phase = RegisterPhase.Building
                                    return@launch
                                }
                                val createdOrderId = submitted.result?.reference?.id ?: orderId
                                activeDraftOrder = ActiveDraftOrder(createdOrderId, cartSignature, channelCode, activityCode)
                                readOrderAndEnterPayment(session, createdOrderId, initialMethod)
                            }
                            is LocalOperationResult.Pending -> {
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operation.operationId,
                                    action = LocalAction.ORDER_CREATE,
                                    preferredMethod = initialMethod,
                                    reason = LocalText(
                                        "Order requires supervisor approval or confirmation before checkout.",
                                        "يتطلب الطلب موافقة مشرف أو تأكيدًا قبل إتمام البيع.",
                                    ),
                                )
                            }
                            is LocalOperationResult.Unresolved -> {
                                handleSessionProblem(session, submitted.problem)
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operationId,
                                    action = LocalAction.ORDER_CREATE,
                                    preferredMethod = initialMethod,
                                    reason = LocalText(
                                        "Order outcome is unresolved (${submitted.problem.name}). Check the original outcome before retrying.",
                                        "نتيجة الطلب غير محسومة (${submitted.problem.name}). تحقق من النتيجة الأصلية قبل إعادة المحاولة.",
                                    ),
                                )
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        handleSessionProblem(session, staged.problem)
                        errorBanner = LocalText(
                            "Could not prepare order (${staged.problem.name}). Verify stock, pricing, and permissions.",
                            "تعذر تجهيز الطلب (${staged.problem.name}). تحقق من المخزون والأسعار والصلاحيات.",
                        )
                        phase = RegisterPhase.Building
                    }
                    is LocalStageResult.Uncertain -> {
                        staged.accessProblem?.let { handleSessionProblem(session, it) }
                        phase = RegisterPhase.NeedsRecovery(
                            operationId = staged.operationId,
                            action = LocalAction.ORDER_CREATE,
                            preferredMethod = initialMethod,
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
                val retained = stagedOpId
                if (retained != null) {
                    phase = RegisterPhase.NeedsRecovery(
                        operationId = retained,
                        action = stagedAction,
                        preferredMethod = initialMethod,
                        reason = LocalText(
                            "Connection interrupted after staging the order. Check the original operation outcome before retrying.",
                            "انقطع الاتصال بعد تجهيز الطلب. تحقق من نتيجة العملية الأصلية قبل إعادة المحاولة.",
                        ),
                    )
                } else {
                    errorBanner = LocalText("Unable to reach the local Master.", "تعذر الاتصال بالجهاز الرئيسي المحلي.")
                    phase = RegisterPhase.Building
                }
            } finally {
                mutationInFlight = false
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
        if (phase !is RegisterPhase.ConfirmPayment || mutationInFlight) return
        val session = requireActiveSession() ?: return
        val effectiveMethod = if (!confirm.requiresPayment || confirm.payableMinor == 0L) "NONE" else methodCode
        val scalars = confirm.atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
        val values = mutableListOf<LocalScalarInput>()
        val nowIso = UtcInstant(Clock.System.now()).canonicalString()
        for (field in scalars) {
            when (field.field) {
                LocalField.PAYMENT_METHOD -> if (effectiveMethod != "NONE") {
                    values += LocalScalarInput(field.field, LocalScalarValue.Choice(effectiveMethod))
                }
                LocalField.TENDERED_AMOUNT -> if (effectiveMethod != "NONE") {
                    val amountVal = if (effectiveMethod == "CASH") formatEgpMinorCanonical(tenderedMinor)
                    else formatEgpMinorCanonical(confirm.payableMinor)
                    values += LocalScalarInput(field.field, LocalScalarValue.Decimal(amountVal))
                }
                LocalField.TENDER_ID -> if (effectiveMethod == "EXTERNAL" && !selectedTenderId.isNullOrBlank()) {
                    values += LocalScalarInput(field.field, LocalScalarValue.Choice(selectedTenderId))
                }
                LocalField.PAYMENT_TERMINAL -> if (effectiveMethod == "EXTERNAL" && terminal.isNotBlank()) {
                    values += LocalScalarInput(field.field, LocalScalarValue.Text(terminal.trim().take(128)))
                }
                LocalField.EXTERNAL_REFERENCE -> if (effectiveMethod == "EXTERNAL" && externalRef.isNotBlank()) {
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
        mutationInFlight = true
        phase = RegisterPhase.Committing
        errorBanner = null

        scope.launch {
            var stagedOpId: OperationId? = null
            try {
                when (val staged = session.workflows.stage(intent)) {
                    is LocalStageResult.Staged -> {
                        stagedOpId = staged.operation.operationId
                        when (val submitted = session.workflows.submit(stagedOpId)) {
                            is LocalOperationResult.Recorded -> {
                                try {
                                    session.workflows.acknowledgeRecorded(submitted.operationId)
                                } catch (c: CancellationException) {
                                    throw c
                                } catch (_: Exception) {}
                                if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                    errorBanner = submitted.message
                                    phase = confirm
                                    return@launch
                                }
                                val changeMinor = if (effectiveMethod == "CASH") (tenderedMinor - confirm.payableMinor).coerceAtLeast(0L) else 0L
                                val authoritativeLineAmounts = resolveAuthoritativeReceiptLineAmounts(
                                    cart = cartSnapshot,
                                    lineRecords = confirm.lineRecords,
                                )
                                val receiptLines = cartSnapshot.mapIndexed { idx, item ->
                                    LocalReceiptLineItem(
                                        nameEn = item.title.english,
                                        nameAr = item.title.arabic.takeIf { it != item.title.english },
                                        quantityText = item.quantity,
                                        amountText = authoritativeLineAmounts?.getOrNull(idx).orEmpty(),
                                    )
                                }
                                val totalText = "${formatEgpMinorCanonical(confirm.payableMinor)} EGP"
                                val orderSubtotal = confirm.orderRecord?.values?.firstOrNull { v ->
                                    val lbl = v.label.english.lowercase()
                                    lbl.contains("before discount") || lbl.contains("subtotal") || lbl.contains("item net")
                                }?.value?.english?.takeIf { it.isNotBlank() } ?: totalText
                                val orderTax = confirm.orderRecord?.values?.firstOrNull { v ->
                                    v.label.english.contains("tax", ignoreCase = true)
                                }?.value?.english?.takeIf { it.isNotBlank() }
                                val paidText = when (effectiveMethod) {
                                    "CASH" -> "${formatEgpMinorCanonical(tenderedMinor)} EGP"
                                    "EXTERNAL" -> "$totalText (${t("Card", "بطاقة")})"
                                    else -> null
                                }
                                val changeText = if (effectiveMethod == "CASH" && changeMinor > 0L) {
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
                                    subtotalText = orderSubtotal,
                                    taxText = orderTax,
                                    totalText = totalText,
                                    paymentMethodCode = effectiveMethod,
                                    paidText = paidText,
                                    changeText = changeText,
                                )
                                activeDraftOrder = null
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
                                    action = LocalAction.SALE_FINALIZE,
                                    preferredMethod = effectiveMethod,
                                    reason = LocalText(
                                        "Checkout requires supervisor approval or confirmation before completion.",
                                        "يتطلب إتمام البيع موافقة مشرف أو تأكيدًا قبل الإنهاء.",
                                    ),
                                )
                            }
                            is LocalOperationResult.Unresolved -> {
                                handleSessionProblem(session, submitted.problem)
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operationId,
                                    action = LocalAction.SALE_FINALIZE,
                                    preferredMethod = effectiveMethod,
                                    reason = LocalText(
                                        "Checkout outcome is unresolved (${submitted.problem.name}). Do not charge the customer again — check outcome first.",
                                        "نتيجة البيع غير محسومة (${submitted.problem.name}). لا تحصّل المبلغ مجددًا — تحقق من النتيجة أولًا.",
                                    ),
                                )
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        handleSessionProblem(session, staged.problem)
                        errorBanner = LocalText(
                            "Payment could not be staged (${staged.problem.name}). Verify cash drawer status and permissions.",
                            "تعذر تجهيز الدفع (${staged.problem.name}). تحقق من حالة درج النقدية والصلاحيات.",
                        )
                        phase = confirm
                    }
                    is LocalStageResult.Uncertain -> {
                        staged.accessProblem?.let { handleSessionProblem(session, it) }
                        phase = RegisterPhase.NeedsRecovery(
                            operationId = staged.operationId,
                            action = LocalAction.SALE_FINALIZE,
                            preferredMethod = effectiveMethod,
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
                val retained = stagedOpId
                if (retained != null) {
                    phase = RegisterPhase.NeedsRecovery(
                        operationId = retained,
                        action = LocalAction.SALE_FINALIZE,
                        preferredMethod = effectiveMethod,
                        reason = LocalText(
                            "Connection interrupted after staging checkout. Do not charge the customer again — check original outcome first.",
                            "انقطع الاتصال بعد تجهيز الدفع. لا تحصّل المبلغ مجددًا — تحقق من النتيجة الأصلية أولًا.",
                        ),
                    )
                } else {
                    errorBanner = LocalText("Unable to complete checkout on Master.", "تعذر إتمام البيع على الجهاز الرئيسي.")
                    phase = confirm
                }
            } finally {
                mutationInFlight = false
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
        if (recovery.checking || mutationInFlight) return
        val session = requireActiveSession() ?: return
        mutationInFlight = true
        phase = recovery.copy(checking = true)
        scope.launch {
            try {
                val looked = try {
                    session.workflows.lookup(recovery.operationId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                when (looked) {
                    is LocalOperationResult.Recorded -> {
                        try {
                            session.workflows.acknowledgeRecorded(looked.operationId)
                        } catch (c: CancellationException) {
                            throw c
                        } catch (_: Exception) {}
                        val effectiveAction = looked.originalAction ?: recovery.action
                        if (looked.decision == LocalRecordedDecision.APPLIED &&
                            effectiveAction == LocalAction.SALE_FINALIZE &&
                            looked.result?.reference?.kind == LocalRecordKind.SALE) {
                            val summary = LocalSaleReceiptPrinter.buildReceiptSummaryFromRecord(
                                record = looked.result,
                                branchName = runtimePresentation.display?.branchName,
                                cashierName = runtimePresentation.display?.actorName,
                            )
                            activeDraftOrder = null
                            cart = emptyList()
                            phase = RegisterPhase.Completed(summary, reprintCount = 0, hardwareStatus = null)
                        } else if (looked.decision == LocalRecordedDecision.APPLIED &&
                            effectiveAction in setOf(LocalAction.ORDER_CREATE, LocalAction.ORDER_REPLACE)) {
                            val recoveredOrderId = looked.result?.reference?.id
                            if (recoveredOrderId != null) {
                                readOrderAndEnterPayment(session, recoveredOrderId, recovery.preferredMethod)
                            } else {
                                phase = recovery.copy(checking = false)
                                openAdvancedWithRecovery(recovery.operationId)
                            }
                        } else if (looked.decision != LocalRecordedDecision.APPLIED) {
                            errorBanner = looked.message
                            phase = RegisterPhase.Building
                        } else {
                            phase = recovery.copy(checking = false)
                            openAdvancedWithRecovery(recovery.operationId)
                        }
                    }
                    is LocalOperationResult.Unresolved -> {
                        handleSessionProblem(session, looked.problem)
                        phase = recovery.copy(checking = false)
                        openAdvancedWithRecovery(recovery.operationId)
                    }
                    else -> {
                        phase = recovery.copy(checking = false)
                        openAdvancedWithRecovery(recovery.operationId)
                    }
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    val focusSearch: () -> Unit = {
        scope.launch {
            runCatching {
                catalogGridState.scrollToItem(0)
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
        val fontScale = LocalDensity.current.fontScale
        val effectiveWidthDp = availableWidth.value / fontScale.coerceAtLeast(1f)
        val split = effectiveWidthDp >= 650f
        val wideHeader = cashierRegisterUsesWideHeader(availableWidth.value, fontScale)
        val busy = state.working || phase is RegisterPhase.Quoting || phase is RegisterPhase.Committing

        Column(Modifier.fillMaxSize().padding(if (split && availableWidth >= 800.dp) 20.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CashierRegisterHeader(
                wideHeader = wideHeader,
                busy = busy,
                onRefresh = { controller.refresh(token) },
                onOpenAdvanced = { openAdvancedWithRecovery(null) },
                saleCompleted = phase is RegisterPhase.Completed,
            )

            if (busy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = PrimaryEmerald,
                    trackColor = Mint,
                )
            }

            // Pending recovery alert banner
            if (state.pending.isNotEmpty() || state.pendingProblem != null || state.recoveryRequired) {
                Surface(shape = RoundedCornerShape(14.dp), color = AmberSurface, border = BorderStroke(1.dp, AmberBorder)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosIcon(Glyph.WARNING, tint = AmberText)
                        val bannerText = when {
                            state.pending.isNotEmpty() -> t(
                                "Pending or unresolved operation retained (${state.pending.size}). Resolve before starting new sales.",
                                "توجد عملية معلقة أو غير محسومة (${language.digits(state.pending.size.toString())}). احسمها قبل بدء مبيعات جديدة.",
                            )
                            state.pendingProblem != null -> localProblem(state.pendingProblem)
                            else -> t(
                                "Checking saved operations before starting new sales…",
                                "جارٍ التحقق من العمليات المحفوظة قبل بدء مبيعات جديدة…",
                            )
                        }
                        Text(
                            bannerText,
                            color = AmberText,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { openAdvancedWithRecovery(null) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Forest, contentColor = Color.White),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(t("Resolve now", "حسم الآن"))
                        }
                    }
                }
            }

            // Only show top readProblem notice if products are still displayed or another phase is active;
            // when the catalog grid itself is empty on Building, the service-status PosEmptyState renders it cleanly without contradiction.
            if (state.readProblem != null && (skus.isNotEmpty() || phase !is RegisterPhase.Building)) {
                Notice(localProblem(state.readProblem), caution = true)
            }
            errorBanner?.let { err ->
                Notice(
                    language.text(err),
                    error = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
            scanBanner?.let { (msg, caution) ->
                Notice(
                    msg,
                    caution = caution,
                    info = !caution,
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
                    PosCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(color = AmberSurface, shape = CircleShape) {
                                PosIcon(Glyph.WALLET, tint = AmberText, modifier = Modifier.padding(12.dp).size(24.dp))
                            }
                            CardHeading(
                                t("Open cash drawer required", "يلزم فتح وردية درج النقدية"),
                                t(
                                    "Your order was quoted (${formatAmountForLocale(currentPhase.payableText, language)}), but you need an open cash shift to complete payment.",
                                    "تم تسعير الطلب (${formatAmountForLocale(currentPhase.payableText, language)})، لكن يلزم فتح وردية درج النقدية لإتمام الدفع.",
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PosPrimaryButton(
                                text = t("Open Cash Drawer", "فتح درج النقدية"),
                                onClick = {
                                    phase = RegisterPhase.Building
                                    runtime.navigate(NavigationAction.SelectArea(AppArea.DRAWER), token)
                                },
                                glyph = Glyph.WALLET,
                            )
                            OutlinedButton(
                                onClick = {
                                    phase = RegisterPhase.Building
                                    controller.selectRecord(LocalRecordReference(LocalRecordKind.ORDER, currentPhase.orderId), token)
                                    onOpenAdvanced()
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) { Text(t("Open order in multi-stage view", "فتح الطلب في العرض المتقدم")) }
                            OutlinedButton(
                                onClick = { phase = RegisterPhase.Building },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) { Text(t("Back to register", "العودة للكاشير")) }
                        }
                    }
                }
                is RegisterPhase.NeedsRecovery -> {
                    Surface(shape = RoundedCornerShape(16.dp), color = AmberSurface, border = BorderStroke(1.dp, AmberBorder)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                PosIcon(Glyph.WARNING, tint = AmberText)
                                CardHeading(t("Verify operation outcome", "التحقق من نتيجة العملية"))
                            }
                            Text(language.text(currentPhase.reason), color = AmberText, style = MaterialTheme.typography.bodyMedium)
                            IdentifierText(copy(Copy.OPERATION_ID), currentPhase.operationId.value)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PosPrimaryButton(
                                    text = t("Check outcome", "فحص النتيجة"),
                                    onClick = { checkRecoveryOutcome(currentPhase) },
                                    enabled = !currentPhase.checking,
                                    glyph = Glyph.REFRESH,
                                )
                                OutlinedButton(
                                    onClick = { openAdvancedWithRecovery(currentPhase.operationId) },
                                    enabled = !currentPhase.checking,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextPrimary),
                                    modifier = Modifier.touchTarget(),
                                ) { Text(t("Open full recovery view", "فتح عرض الاسترداد الكامل")) }
                            }
                        }
                    }
                }
                else -> {
                    if (split) {
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            // Left: Search & Product Grid
                            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                        RegisterCatalogEmptyOrUnavailableState(
                                            readProblem = state.readProblem,
                                            searchQuery = state.search,
                                            onRefresh = { controller.refresh(token) },
                                            onClearSearch = {
                                                controller.changeSearch("", token)
                                                controller.refresh(token)
                                            },
                                            onOpenCatalog = { runtime.navigate(NavigationAction.SelectArea(AppArea.CATALOG), token) },
                                            modifier = Modifier.widthIn(max = 460.dp),
                                        )
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Adaptive((168 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp),
                                        state = catalogGridState,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite),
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
                                onClear = {
                                    cart = emptyList()
                                    // Retain the unlocked draft order ID with an invalidated signature so the next
                                    // checkout reuses it via ORDER_REPLACE instead of orphaning an unpaid sales.order.
                                    activeDraftOrder = activeDraftOrder?.copy(cartSignature = emptyList())
                                },
                                onPayCash = { startQuoteAndPay("CASH") },
                                onPayCard = { startQuoteAndPay("EXTERNAL") },
                                modifier = Modifier
                                    .width(
                                        when {
                                            availableWidth >= 1040.dp -> 384.dp
                                            availableWidth >= 920.dp -> 360.dp
                                            availableWidth >= 740.dp -> 320.dp
                                            else -> 300.dp
                                        },
                                    )
                                    .fillMaxHeight(),
                            )
                        }
                    } else {
                        // Compact phone layout
                        if (compactTicketOpen) {
                            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { compactTicketOpen = false },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextPrimary),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    PosIcon(Glyph.BACK, tint = TextPrimary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(t("Back to items", "العودة للأصناف"))
                                }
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
                                    onClear = {
                                        cart = emptyList()
                                        activeDraftOrder = activeDraftOrder?.copy(cartSignature = emptyList())
                                    },
                                    onPayCash = { startQuoteAndPay("CASH") },
                                    onPayCard = { startQuoteAndPay("EXTERNAL") },
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(if (effectiveWidthDp < 260f) 1 else 2),
                                state = catalogGridState,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                item(key = "reg-search", span = { GridItemSpan(maxLineSpan) }) {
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
                                    item(key = "reg-empty", span = { GridItemSpan(maxLineSpan) }) {
                                        RegisterCatalogEmptyOrUnavailableState(
                                            readProblem = state.readProblem,
                                            searchQuery = state.search,
                                            onRefresh = { controller.refresh(token) },
                                            onClearSearch = {
                                                controller.changeSearch("", token)
                                                controller.refresh(token)
                                            },
                                            onOpenCatalog = { runtime.navigate(NavigationAction.SelectArea(AppArea.CATALOG), token) },
                                        )
                                    }
                                }
                                items(skus, key = { it.reference.id.value }) { sku ->
                                    val inCart = cart.firstOrNull { it.skuRef.id == sku.reference.id }?.quantity
                                    RegisterProductTile(sku, inCart, enabled = !busy) { addSkuToCart(sku) }
                                }
                                if (page?.nextCursor != null) {
                                    item(key = "reg-next", span = { GridItemSpan(maxLineSpan) }) {
                                        OutlinedButton(
                                            onClick = { controller.refresh(token, nextPage = true) },
                                            enabled = !busy,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite),
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) { Text(copy(Copy.NEXT_PAGE)) }
                                    }
                                }
                            }
                            CompactRegisterCheckoutBar(
                                itemCount = registerCartUnitCount(cart),
                                provisionalSubtotalMinor = remember(cart) { computeProvisionalBasketMinor(cart) },
                                busy = busy,
                                onReview = { compactTicketOpen = true },
                            )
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
private fun RegisterCatalogEmptyOrUnavailableState(
    readProblem: LocalServiceProblem?,
    searchQuery: String,
    onRefresh: () -> Unit,
    onClearSearch: () -> Unit,
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))
    when {
        readProblem != null -> PosEmptyState(
            glyph = Glyph.WARNING,
            title = t("Catalog unavailable", "الكتالوج غير متاح"),
            subtitle = localProblem(readProblem),
            actionLabel = copy(Copy.REFRESH),
            onAction = onRefresh,
            modifier = modifier,
        )
        searchQuery.isNotBlank() -> PosEmptyState(
            glyph = Glyph.SEARCH,
            title = t("No matching items", "لا توجد أصناف مطابقة"),
            subtitle = t(
                "Try a different name, SKU code, or clear your search.",
                "جرّب اسمًا أو رمزًا آخر أو امسح البحث.",
            ),
            actionLabel = t("Clear search", "مسح البحث"),
            onAction = onClearSearch,
            modifier = modifier,
        )
        else -> PosEmptyState(
            glyph = Glyph.GRID,
            title = t("No products in catalog yet", "لا توجد منتجات في الكتالوج بعد"),
            subtitle = t(
                "Add items in Catalog & prices to start selling.",
                "أضف الأصناف من الكتالوج والأسعار لبدء البيع.",
            ),
            actionLabel = t("Open Catalog", "فتح الكتالوج"),
            onAction = onOpenCatalog,
            modifier = modifier,
        )
    }
}

private fun registerCartUnitCount(cart: List<RegisterCartItem>): Int =
    cart.sumOf { item ->
        val canonical = parseCanonicalPositiveDecimal(item.quantity)
        if (canonical != null && !canonical.contains('.')) {
            canonical.toIntOrNull()?.coerceIn(1, 99_999) ?: 1
        } else {
            1
        }
    }

private fun registerTicketCountLabel(count: Int, language: AppLanguage): String =
    if (language == AppLanguage.ARABIC) {
        when {
            count <= 0 -> "الفاتورة فارغة"
            count == 1 -> "صنف واحد"
            count == 2 -> "صنفان"
            count % 100 in 3..10 -> "${language.digits(count.toString())} أصناف"
            else -> "${language.digits(count.toString())} صنفًا"
        }
    } else {
        when (count) {
            0 -> "Cart is empty"
            1 -> "1 item"
            else -> "$count items"
        }
    }

@Composable
private fun CompactRegisterCheckoutBar(
    itemCount: Int,
    provisionalSubtotalMinor: Long?,
    busy: Boolean,
    onReview: () -> Unit,
) {
    val language = LocalAppLanguage.current
    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))
    val hasItems = itemCount > 0
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        color = if (hasItems) Forest else SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = if (hasItems) null else BorderStroke(1.dp, Outline),
        shadowElevation = if (hasItems) 4.dp else 1.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = if (hasItems) PrimaryEmerald else SurfaceSubtle,
                shape = CircleShape,
            ) {
                PosIcon(
                    Glyph.BAG,
                    tint = if (hasItems) Color.White else Muted,
                    modifier = Modifier.padding(9.dp).size(18.dp),
                )
            }
            if (hasItems && provisionalSubtotalMinor != null) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        registerTicketCountLabel(itemCount, language),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFA7F3D0),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        formatMoneyGrouped(Money(Currency.EGP, provisionalSubtotalMinor), language),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    registerTicketCountLabel(itemCount, language),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (hasItems) Color.White else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            PosPrimaryButton(
                text = t("Review & Pay", "مراجعة ودفع"),
                onClick = onReview,
                enabled = hasItems && !busy,
                modifier = Modifier.widthIn(min = 136.dp),
            )
        }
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
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SurfaceWhite,
            unfocusedContainerColor = SurfaceWhite,
            disabledContainerColor = SurfaceSubtle,
            focusedBorderColor = PrimaryEmerald,
            unfocusedBorderColor = Outline,
        ),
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
        leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted) },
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

private val registerTileAccents: List<Pair<Color, Color>> = listOf(
    Color(0xFFEDE0D4) to Color(0xFF5C3A21), // Warm Espresso Roast
    Color(0xFFFEF3C7) to Color(0xFF92400E), // Warm Caramel Amber
    Color(0xFFFFE4E6) to Color(0xFF9F1239), // Bakery Terracotta Rose
    Color(0xFFE0F2FE) to Color(0xFF0369A1), // Fresh Citrus Sky
    Color(0xFFD1FAE5) to Color(0xFF065F46), // Botanical Emerald
    Color(0xFFCCFBF1) to Color(0xFF0F766E), // Crisp Teal
)

private fun registerTileAccent(titleEn: String, code: String): Pair<Color, Color> {
    val norm = titleEn.lowercase()
    return when {
        norm.contains("espresso") || norm.contains("turkish") || norm.contains("americano") ->
            registerTileAccents[0]
        norm.contains("cappuccino") || norm.contains("latte") || norm.contains("mocha") || norm.contains("coffee") ->
            registerTileAccents[1]
        norm.contains("croissant") || norm.contains("pastry") || norm.contains("cake") || norm.contains("bread") || norm.contains("bakery") ->
            registerTileAccents[2]
        norm.contains("juice") || norm.contains("orange") || norm.contains("water") || norm.contains("soda") || norm.contains("drink") ->
            registerTileAccents[3]
        norm.contains("tea") || norm.contains("mint") || norm.contains("salad") || norm.contains("fresh") ->
            registerTileAccents[4]
        else -> {
            val seed = titleEn.ifBlank { code }
            var hash = 0
            for (ch in seed) hash = 31 * hash + ch.code
            val index = (hash and 0x7FFFFFFF) % registerTileAccents.size
            registerTileAccents[index]
        }
    }
}

private fun extractSkuSellingPriceValue(sku: LocalRecord): LocalText? {
    val byLabel = sku.values.firstOrNull { entry ->
        val en = entry.label.english.lowercase()
        val ar = entry.label.arabic
        en.contains("price") || en.contains("rate") || ar.contains("السعر") || ar.contains("سعر")
    }
    val matched = byLabel ?: sku.values.firstOrNull { entry ->
        entry.value.english.contains("EGP", ignoreCase = true) || entry.value.arabic.contains("ج.م")
    }
    return matched?.value?.takeIf { value ->
        val raw = value.english.ifBlank { value.arabic }.trim()
        raw.isNotEmpty() && raw != "—" && raw != "-"
    }
}

private fun extractSkuSellingPrice(sku: LocalRecord, language: AppLanguage): String? {
    val value = extractSkuSellingPriceValue(sku) ?: return null
    val raw = language.text(value).ifBlank { value.english }.trim()
    return formatAmountForLocale(raw, language)
}

private fun registerTileInitials(name: String, code: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val firstWord = words.firstOrNull()
    if (firstWord != null) {
        val firstChar = firstWord.first()
        if (firstChar.code in 0x0600..0x06FF) {
            return firstChar.toString()
        }
        val secondChar = words.getOrNull(1)?.firstOrNull() ?: firstWord.getOrNull(1)
        return buildString {
            append(firstChar.uppercaseChar())
            if (secondChar != null && secondChar.isLetterOrDigit()) append(secondChar.uppercaseChar())
        }
    }
    return code.trim().take(2).uppercase().ifEmpty { "•" }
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
    val priceDisplay = remember(sku, language) { extractSkuSellingPrice(sku, language) }
    val addDesc = copy(Copy.ADD_ITEM, name)
    val inCart = quantityInCart != null
    val (badgeBg, badgeFg) = remember(sku.reference.id, code, sku.title.english) {
        registerTileAccent(sku.title.english, code)
    }
    val initials = remember(name, code) { registerTileInitials(name, code) }

    Surface(
        onClick = onAdd,
        enabled = enabled,
        color = if (inCart) Color(0xFFECFDF5) else SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (inCart) 2.dp else 1.dp, if (inCart) PrimaryEmerald else Outline),
        shadowElevation = if (inCart) 2.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 136.dp)
            .visibleKeyboardFocus()
            .semantics {
                role = Role.Button
                contentDescription = addDesc
            },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = badgeBg, shape = RoundedCornerShape(10.dp)) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Text(
                            initials,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            maxLines = 1,
                        )
                    }
                }
                if (quantityInCart != null) {
                    Surface(color = PrimaryEmerald, shape = RoundedCornerShape(999.dp)) {
                        Text(
                            if (language == AppLanguage.ARABIC) {
                                "${BilingualRtlFormatting.isolateCode(language.digits(quantityInCart.replace('.', '٫')))}×"
                            } else {
                                "×$quantityInCart"
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                } else {
                    Surface(color = SurfaceSubtle, shape = CircleShape) {
                        PosIcon(
                            Glyph.PLUS,
                            tint = PrimaryEmerald,
                            modifier = Modifier.padding(7.dp).size(16.dp),
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!priceDisplay.isNullOrBlank()) {
                    Text(
                        priceDisplay,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = PrimaryEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (code.isNotBlank()) {
                    Text(
                        BilingualRtlFormatting.isolateCode(code),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Normal,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (inCart) {
                        language.text(LocalText("In ticket", "في الفاتورة"))
                    } else {
                        language.text(LocalText("Tap to add", "اضغط للإضافة"))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (inCart) OnMint else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (inCart) {
                    PosIcon(Glyph.PLUS, tint = PrimaryEmerald, modifier = Modifier.size(16.dp))
                }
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

    Surface(
        modifier = modifier,
        color = SurfaceWhite,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    t("Current ticket", "الفاتورة الحالية"),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (cart.isNotEmpty()) {
                    StatusPill(registerTicketCountLabel(registerCartUnitCount(cart), language))
                    TextButton(
                        onClick = onClear,
                        enabled = !busy,
                        colors = ButtonDefaults.textButtonColors(contentColor = ErrorText),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(t("Clear", "مسح"))
                    }
                }
            }
            if (channels.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(channels, key = { it.code }) { choice ->
                        PosChip(
                            selected = channel == choice.code,
                            enabled = !busy,
                            onClick = { onSelectChannel(choice.code) },
                            label = language.text(choice.label),
                        )
                    }
                }
            }
            HorizontalDivider(color = Outline)
            if (cart.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(color = SurfaceSubtle, shape = CircleShape) {
                        PosIcon(Glyph.BAG, tint = Muted, modifier = Modifier.padding(16.dp).size(28.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        t("Ticket is empty", "الفاتورة فارغة"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        t("Tap a product or scan a barcode to start a sale.", "اضغط على منتج أو امسح باركود لبدء البيع."),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(cart, key = { it.skuRef.id.value }) { item ->
                        val unitMinor = remember(item.unitPrice) { extractEgpMinorFromLocalText(item.unitPrice) }
                        val extendedLineMinor = remember(item.quantity, unitMinor) {
                            unitMinor?.let { computeExtendedLineMinor(item.quantity, it) }
                        }
                        val unitCalcText = remember(item.quantity, unitMinor, extendedLineMinor, language) {
                            if (unitMinor != null && extendedLineMinor != null) {
                                formatUnitCalculationForLocale(item.quantity, unitMinor, language)
                            } else {
                                null
                            }
                        }
                        val extendedLineText = remember(extendedLineMinor, item.unitPrice, language) {
                            when {
                                extendedLineMinor != null -> formatMoneyGrouped(Money(Currency.EGP, extendedLineMinor), language)
                                item.unitPrice != null -> {
                                    val raw = language.text(item.unitPrice).ifBlank { item.unitPrice.english }.trim()
                                    formatAmountForLocale(raw, language)
                                }
                                else -> null
                            }
                        }
                        val qtyFieldDisplay = remember(item.quantity, language) {
                            if (language == AppLanguage.ARABIC) {
                                language.digits(item.quantity.replace('.', '٫'))
                            } else {
                                item.quantity
                            }
                        }
                        Surface(
                            color = SurfaceSubtle,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Outline),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            language.text(item.title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (unitCalcText != null) {
                                            Text(
                                                unitCalcText,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                color = Muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (!extendedLineText.isNullOrBlank()) {
                                        Text(
                                            extendedLineText,
                                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryEmerald,
                                            textAlign = TextAlign.End,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        color = SurfaceWhite,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Outline),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                onClick = { onStepQty(item.skuRef.id, -1) },
                                                enabled = !busy,
                                                shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
                                                colors = ButtonDefaults.textButtonColors(contentColor = TextPrimary),
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier.size(48.dp).visibleKeyboardFocus(),
                                            ) { Text("−", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                                            Box(Modifier.width(1.dp).height(24.dp).background(Outline))
                                            BasicTextField(
                                                value = qtyFieldDisplay,
                                                onValueChange = { onEditQty(item.skuRef.id, it) },
                                                enabled = !busy,
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.titleSmall.copy(
                                                    color = TextPrimary,
                                                    textDirection = TextDirection.Ltr,
                                                    textAlign = TextAlign.Center,
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                cursorBrush = SolidColor(PrimaryEmerald),
                                                decorationBox = { innerTextField ->
                                                    Box(
                                                        modifier = Modifier.widthIn(min = 42.dp, max = 64.dp).height(48.dp).padding(horizontal = 4.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        innerTextField()
                                                    }
                                                },
                                            )
                                            Box(Modifier.width(1.dp).height(24.dp).background(Outline))
                                            TextButton(
                                                onClick = { onStepQty(item.skuRef.id, +1) },
                                                enabled = !busy,
                                                shape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp),
                                                colors = ButtonDefaults.textButtonColors(contentColor = PrimaryEmerald),
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier.size(48.dp).visibleKeyboardFocus(),
                                            ) { Text("+", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(
                                        onClick = { onRemove(item.skuRef.id) },
                                        enabled = !busy,
                                        colors = ButtonDefaults.textButtonColors(contentColor = Muted),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) { Text(t("Remove", "حذف"), style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }
                }
            }
            val provisionalSubtotalMinor = remember(cart) { computeProvisionalBasketMinor(cart) }
            HorizontalDivider(color = Outline)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (provisionalSubtotalMinor != null) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            t("Estimated subtotal", "المجموع التقديري"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            formatMoneyGrouped(Money(Currency.EGP, provisionalSubtotalMinor), language),
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    t(
                        "Final total & tax confirmed at review.",
                        "يُؤكّد الإجمالي النهائي والضريبة عند المراجعة.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val payEnabled = cart.isNotEmpty() && !busy && canSell
            Button(
                onClick = onPayCash,
                enabled = payEnabled,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryEmerald,
                    contentColor = Color.White,
                    disabledContainerColor = Color(0xFFCBD5E1),
                    disabledContentColor = Color(0xFF64748B),
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).touchTarget(),
            ) {
                PosIcon(
                    Glyph.WALLET,
                    tint = if (payEnabled) Color.White else Color(0xFF64748B),
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    t("Pay Cash", "الدفع نقدًا"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            OutlinedButton(
                onClick = onPayCard,
                enabled = payEnabled,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (payEnabled) PrimaryEmerald else Outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SurfaceWhite,
                    contentColor = PrimaryEmerald,
                    disabledContentColor = Muted,
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).touchTarget(),
            ) {
                Text(
                    t("Pay Card / External", "الدفع بالبطاقة أو بوسيلة أخرى"),
                    style = MaterialTheme.typography.labelLarge,
                )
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
    var method by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf(confirm.initialMethod) }
    var tenderedText by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod, language) {
        mutableStateOf(formatTenderInputForLocale(confirm.payableMinor, language))
    }
    var selectedTenderId by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf(externalTenders.firstOrNull()?.code) }
    var terminal by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf("") }
    var externalRef by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf("") }

    val tenderedMinor = parseEgpMinor(tenderedText)
    val cashSufficient = !confirm.requiresPayment || method != "CASH" || (tenderedMinor != null && tenderedMinor >= confirm.payableMinor)
    val externalReady = !confirm.requiresPayment || method != "EXTERNAL" || !selectedTenderId.isNullOrBlank()
    val changeMinor = if (confirm.requiresPayment && method == "CASH" && tenderedMinor != null && tenderedMinor > confirm.payableMinor) {
        tenderedMinor - confirm.payableMinor
    } else 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                t("Confirm payment", "تأكيد الدفع"),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFECFDF5),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t("Total due", "الإجمالي المستحق"), style = MaterialTheme.typography.labelMedium, color = OnMint)
                        Text(
                            formatMoneyGrouped(Money(Currency.EGP, confirm.payableMinor), language),
                            style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                            color = Forest,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (!confirm.requiresPayment) {
                    Notice(
                        t(
                            "No payment due (${formatMoneyGrouped(Money(Currency.EGP, 0L), language)}). Confirm to finalize the sale without opening the cash drawer.",
                            "لا يوجد مبلغ مستحق (${formatMoneyGrouped(Money(Currency.EGP, 0L), language)}). أكّد لإتمام البيع دون فتح درج النقدية.",
                        ),
                    )
                } else {
                    if (methods.size > 1) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            methods.forEach { choice ->
                                PosChip(
                                    selected = method == choice.code,
                                    onClick = { method = choice.code },
                                    label = language.text(choice.label),
                                )
                            }
                        }
                    }
                    if (method == "CASH") {
                        val cashSupportingText: (@Composable () -> Unit)? = if (!cashSufficient) {
                            @Composable {
                                Text(
                                    t(
                                        "Enter at least ${formatMoneyGrouped(Money(Currency.EGP, confirm.payableMinor), language)}",
                                        "أدخل ${formatMoneyGrouped(Money(Currency.EGP, confirm.payableMinor), language)} على الأقل",
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = ErrorText,
                                )
                            }
                        } else if (language == AppLanguage.ARABIC && tenderedMinor != null) {
                            @Composable {
                                Text(
                                    "المستلم: ${formatMoneyGrouped(Money(Currency.EGP, tenderedMinor), language)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = Muted,
                                )
                            }
                        } else {
                            null
                        }
                        OutlinedTextField(
                            value = tenderedText,
                            onValueChange = { raw ->
                                tenderedText = raw.filter { ch ->
                                    ch in '0'..'9' || ch in '\u0660'..'\u0669' || ch in '\u06F0'..'\u06F9' || ch == '.' || ch == '٫'
                                }.take(16)
                            },
                            singleLine = true,
                            isError = !cashSufficient,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceWhite,
                                unfocusedContainerColor = SurfaceWhite,
                                focusedBorderColor = PrimaryEmerald,
                                unfocusedBorderColor = Outline,
                            ),
                            label = { Text(t("Cash received (EGP)", "المبلغ المستلم نقدًا (جنيه)")) },
                            supportingText = cashSupportingText,
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                textDirection = TextDirection.Ltr,
                                fontFeatureSettings = "tnum",
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { tenderedText = formatTenderInputForLocale(confirm.payableMinor, language) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Outline),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceSubtle, contentColor = TextPrimary),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(
                                    t("Exact", "المبلغ بالضبط"),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                            listOf(
                                1000L to (if (language == AppLanguage.ARABIC) "+١٠" else "+10"),
                                2000L to (if (language == AppLanguage.ARABIC) "+٢٠" else "+20"),
                                5000L to (if (language == AppLanguage.ARABIC) "+٥٠" else "+50"),
                                10000L to (if (language == AppLanguage.ARABIC) "+١٠٠" else "+100"),
                            ).forEach { (addMinor, label) ->
                                OutlinedButton(
                                    onClick = {
                                        val base = tenderedMinor ?: confirm.payableMinor
                                        val next = (base + addMinor).coerceAtMost(Long.MAX_VALUE / 2L)
                                        tenderedText = formatTenderInputForLocale(next, language)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Outline),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = PrimaryEmerald),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    // Explicit LTR direction prevents RTL reordering (+50 -> 50+) while keeping exact "+50" text semantics.
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            textDirection = TextDirection.Ltr,
                                            fontFeatureSettings = "tnum",
                                        ),
                                    )
                                }
                            }
                        }
                        if (cashSufficient && changeMinor > 0L) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Mint,
                                border = BorderStroke(1.5.dp, PrimaryEmerald),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        t("Change due", "الباقي للعميل"),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = OnMint,
                                    )
                                    Text(
                                        formatMoneyGrouped(Money(Currency.EGP, changeMinor), language),
                                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Forest,
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            t("Select card / external tender", "اختر البطاقة أو وسيلة الدفع الأخرى"),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            externalTenders.forEach { choice ->
                                PosChip(
                                    selected = selectedTenderId == choice.code,
                                    onClick = { selectedTenderId = choice.code },
                                    label = language.text(choice.label),
                                )
                            }
                        }
                        OutlinedTextField(
                            value = terminal,
                            onValueChange = { terminal = it.take(128) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text(t("Terminal ID (optional)", "رقم جهاز الدفع (اختياري)")) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = externalRef,
                            onValueChange = { externalRef = it.take(128) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text(t("Approval / reference # (optional)", "رقم الموافقة / المرجع (اختياري)")) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            PosPrimaryButton(
                text = t("Complete sale", "إتمام البيع"),
                onClick = {
                    val commitMethod = if (!confirm.requiresPayment) "NONE" else method
                    val paidMinor = if (commitMethod == "CASH") (tenderedMinor ?: confirm.payableMinor) else confirm.payableMinor
                    onCommit(commitMethod, paidMinor, selectedTenderId, terminal, externalRef)
                },
                enabled = cashSufficient && externalReady,
                glyph = Glyph.CHECK,
                modifier = Modifier.heightIn(min = 52.dp),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.touchTarget()) {
                Text(copy(Copy.CLOSE), color = Muted)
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

    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 2.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Mint, shape = CircleShape) {
                    PosIcon(Glyph.CHECK, tint = PrimaryEmerald, modifier = Modifier.padding(14.dp).size(28.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPill(t("Sale completed", "تم البيع بنجاح"))
                    CardHeading(
                        t("Receipt ${receipt.receiptNumber}", "إيصال ${BilingualRtlFormatting.isolateCode(receipt.receiptNumber)}"),
                        "${receipt.branchNameEn} · ${receipt.cashierName}",
                    )
                }
            }
            Surface(
                color = Color(0xFFECFDF5),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(t("Total", "الإجمالي"), style = MaterialTheme.typography.titleMedium, color = OnMint)
                        Text(
                            formatAmountForLocale(receipt.totalText, language),
                            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = Forest,
                        )
                    }
                    receipt.paidText?.let { TotalRow(t("Paid", "المدفوع"), formatAmountForLocale(it, language)) }
                    receipt.changeText?.let { TotalRow(t("Change", "الباقي"), formatAmountForLocale(it, language), prominent = true) }
                }
            }
            if (receipt.lines.isNotEmpty()) {
                val showLineAmounts = receipt.lines.all { line ->
                    val trimmed = line.amountText.trim()
                    trimmed.isNotEmpty() && trimmed != "—" && trimmed != "-"
                }
                Surface(
                    color = SurfaceSubtle,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Outline),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        receipt.lines.forEachIndexed { idx, line ->
                            val displayName = if (language == AppLanguage.ARABIC && !line.nameAr.isNullOrBlank()) line.nameAr else line.nameEn
                            val qtyDisplay = if (language == AppLanguage.ARABIC) {
                                BilingualRtlFormatting.isolateCode(language.digits(line.quantityText.replace('.', '٫')))
                            } else {
                                line.quantityText
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "$qtyDisplay × $displayName",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                if (showLineAmounts) {
                                    Text(
                                        formatAmountForLocale(line.amountText, language),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary,
                                    )
                                }
                            }
                            if (idx < receipt.lines.lastIndex) {
                                HorizontalDivider(color = Outline)
                            }
                        }
                    }
                }
            }
            if (completed.hardwareBusy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = PrimaryEmerald,
                    trackColor = Mint,
                )
                Text(
                    t("Sending receipt to thermal printer…", "جارٍ إرسال الإيصال إلى الطابعة الحرارية…"),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
            completed.hardwareStatus?.let { hw ->
                val noticeText = when (hw) {
                    is LocalReceiptDispatchStatus.Dispatched -> when {
                        completed.reprintCount > 0 -> t(
                            "Receipt copy #${completed.reprintCount} printed",
                            "تمت طباعة نسخة الإيصال #${language.digits(completed.reprintCount.toString())}",
                        )
                        hw.message.english.contains("drawer", ignoreCase = true) -> t(
                            "Receipt printed & cash drawer opened",
                            "تمت طباعة الإيصال وفتح درج النقدية",
                        )
                        else -> t("Receipt printed", "تمت طباعة الإيصال")
                    }
                    is LocalReceiptDispatchStatus.NotConfigured,
                    is LocalReceiptDispatchStatus.HardwareFault,
                    -> language.text(hw.message)
                }
                Notice(noticeText, caution = hw.caution)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = t("New sale", "بيع جديد"),
                    onClick = onNewSale,
                    glyph = Glyph.PLUS,
                    modifier = Modifier.heightIn(min = 52.dp),
                )
                OutlinedButton(
                    onClick = onReprint,
                    enabled = !completed.hardwareBusy,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Outline),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextPrimary),
                    modifier = Modifier.heightIn(min = 52.dp).touchTarget(),
                ) {
                    PosIcon(Glyph.PRINTER, tint = Muted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (completed.reprintCount == 0) t("Reprint receipt", "إعادة طباعة الإيصال")
                        else t("Reprint receipt (#${completed.reprintCount + 1})", "إعادة طباعة الإيصال (#${completed.reprintCount + 1})"),
                    )
                }
            }
        }
    }
}

// --- Pure exact-decimal & receipt formatting helpers (ZERO floating-point math) ---

private fun formatTenderInputForLocale(minor: Long, language: AppLanguage): String {
    val canonical = formatEgpMinorCanonical(minor)
    return if (language == AppLanguage.ARABIC) {
        language.digits(canonical.replace('.', '٫'))
    } else {
        canonical
    }
}

private fun extractEgpMinorFromLocalText(value: LocalText?): Long? {
    if (value == null) return null
    val raw = value.english.ifBlank { value.arabic }.trim()
    if (raw.isEmpty() || raw == "—" || raw == "-") return null
    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace("\u2066", "")
        .replace("\u2069", "")
        .replace('٫', '.')
        .replace('٬', ',')
        .replace(",", "")
        .trim()
    val numericPart = normalized.uppercase()
        .removePrefix("EGP")
        .removeSuffix("EGP")
        .removePrefix("ج.م")
        .removeSuffix("ج.م")
        .trim()
    return parseEgpMinor(numericPart)
}

private fun computeExtendedLineMinor(quantityRaw: String, unitMinor: Long): Long? {
    if (unitMinor < 0L) return null
    val canonical = parseCanonicalPositiveDecimal(quantityRaw) ?: return null
    val dot = canonical.indexOf('.')
    val scale = if (dot < 0) 0 else canonical.length - dot - 1
    if (scale > 6) return null
    val factor = pow10(scale)
    val qtyScaled = parseScaled(canonical, scale) ?: return null
    val wholeQty = qtyScaled / factor
    val remQty = qtyScaled % factor
    if (unitMinor > 0L && wholeQty > (Long.MAX_VALUE / 2L) / unitMinor) return null
    val wholeMinor = wholeQty * unitMinor
    val fracMinor = if (remQty == 0L) {
        0L
    } else {
        if (unitMinor > (Long.MAX_VALUE / 2L) / factor) return null
        (remQty * unitMinor + factor / 2L) / factor
    }
    if (wholeMinor > Long.MAX_VALUE - fracMinor) return null
    return wholeMinor + fracMinor
}

private fun computeProvisionalBasketMinor(cart: List<RegisterCartItem>): Long? {
    if (cart.isEmpty()) return null
    var total = 0L
    for (item in cart) {
        val unitMinor = extractEgpMinorFromLocalText(item.unitPrice) ?: return null
        val lineMinor = computeExtendedLineMinor(item.quantity, unitMinor) ?: return null
        if (total > Long.MAX_VALUE - lineMinor) return null
        total += lineMinor
    }
    return total
}

private fun formatUnitCalculationForLocale(quantityRaw: String, unitMinor: Long, language: AppLanguage): String {
    val qtyCanonical = parseCanonicalPositiveDecimal(quantityRaw) ?: quantityRaw.trim()
    val groupedWithCurrency = formatMoneyGrouped(Money(Currency.EGP, unitMinor), language)
    val currencyLabel = language.currencyLabel(Currency.EGP)
    val unitAmount = groupedWithCurrency
        .removeSuffix("\u00A0$currencyLabel")
        .removeSuffix(" $currencyLabel")
        .replace("\u2066", "")
        .replace("\u2069", "")
        .trim()
    return if (language == AppLanguage.ARABIC) {
        val qtyDisplay = language.digits(qtyCanonical.replace('.', '٫'))
        "\u2066$qtyDisplay × $unitAmount\u2069"
    } else {
        "$qtyCanonical × $unitAmount"
    }
}

private fun formatAmountForLocale(raw: String, language: AppLanguage): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed == "—" || trimmed == "-") return trimmed
    val suffixMatch = Regex("""^(.*?)(\s*\([^)]+\))$""").matchEntire(trimmed)
    val base = (suffixMatch?.groupValues?.get(1) ?: trimmed).trim()
    val suffix = suffixMatch?.groupValues?.get(2).orEmpty()

    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(base)
        .replace("\u2066", "")
        .replace("\u2069", "")
        .replace('٫', '.')
        .replace('٬', ',')
        .replace(",", "")
        .trim()
    val isEgp = normalized.endsWith("EGP", ignoreCase = true) ||
        normalized.startsWith("EGP", ignoreCase = true) ||
        normalized.endsWith("ج.م") ||
        normalized.startsWith("ج.م")
    val numericPart = normalized.uppercase()
        .removePrefix("EGP")
        .removeSuffix("EGP")
        .removePrefix("ج.م")
        .removeSuffix("ج.م")
        .trim()
    val minor = parseEgpMinor(numericPart)
    if (minor != null && isEgp) {
        return formatMoneyGrouped(Money(Currency.EGP, minor), language) + suffix
    }
    return if (language == AppLanguage.ARABIC) {
        BilingualRtlFormatting.isolateCode(language.digits(base)) + suffix
    } else {
        trimmed
    }
}

private fun extractAuthoritativeLineAmount(record: LocalRecord): String? {
    val prioritized = record.values.firstOrNull { value ->
        val label = value.label.english.lowercase()
        label.contains("payable") || label.contains("line total") || label == "total" || label == "amount"
    }
    return prioritized?.value?.english?.trim()?.takeIf { it.isNotEmpty() && it != "—" && it != "-" }
}

private fun resolveAuthoritativeReceiptLineAmounts(
    cart: List<RegisterCartItem>,
    lineRecords: List<LocalRecord>,
): List<String>? {
    if (cart.isEmpty()) return null
    val genuine = lineRecords.filter { it.reference.kind != LocalRecordKind.ORDER }
    if (genuine.size < cart.size) return null
    val usedIndices = mutableSetOf<Int>()
    val resolved = ArrayList<String>(cart.size)
    for ((cartIdx, item) in cart.withIndex()) {
        val matchedIdx = genuine.indices.firstOrNull { idx ->
            idx !in usedIndices && (
                genuine[idx].reference.id == item.skuRef.id ||
                    genuine[idx].reference.parentId == item.skuRef.id
                )
        } ?: genuine.indices.firstOrNull { idx ->
            idx !in usedIndices && (
                genuine[idx].title.english.equals(item.title.english, ignoreCase = true) ||
                    (item.title.arabic.isNotBlank() && genuine[idx].title.arabic.equals(item.title.arabic, ignoreCase = true))
                )
        } ?: if (genuine.size == cart.size && cartIdx !in usedIndices) cartIdx else null
        if (matchedIdx == null) return null
        val amount = extractAuthoritativeLineAmount(genuine[matchedIdx]) ?: return null
        usedIndices += matchedIdx
        resolved += amount
    }
    return resolved
}

internal fun parseEgpMinor(raw: String): Long? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .replace('٬', ',')
        .replace(",", "")
        .trim()
    if (trimmed.isEmpty() || trimmed.startsWith("-")) return null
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
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .trim()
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

private fun fractionalDigits(raw: String): Int {
    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .trim()
    val dot = normalized.indexOf('.')
    if (dot < 0) return 0
    return normalized.substring(dot + 1).trimEnd('0').length
}

internal fun addCanonicalDecimals(a: String, b: String, scale: Int): String {
    val s = maxOf(scale, fractionalDigits(a), fractionalDigits(b)).coerceIn(0, 6)
    val factor = pow10(s)
    val va = parseScaled(a, s) ?: factor
    val vb = parseScaled(b, s) ?: factor
    val sum = if (va > Long.MAX_VALUE - vb) Long.MAX_VALUE else va + vb
    return formatScaled(sum, s)
}

internal fun stepCanonicalDecimal(current: String, step: Int, scale: Int): String? {
    val s = maxOf(scale, fractionalDigits(current)).coerceIn(0, 6)
    val factor = pow10(s)
    val cur = parseScaled(current, s) ?: factor
    val delta = step.toLong() * factor
    val next = if (delta > 0L && cur > Long.MAX_VALUE - delta) Long.MAX_VALUE else cur + delta
    return if (next <= 0L) null else formatScaled(next, s)
}

private fun pow10(exp: Int): Long {
    var result = 1L
    repeat(exp) { result *= 10L }
    return result
}

private fun parseScaled(raw: String, scale: Int): Long? {
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace('٫', '.')
        .trim()
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
    if (whole < 0L) return null
    val fracRaw = if (parts.size == 2) parts[1] else ""
    if (fracRaw.any { it !in '0'..'9' }) return null
    val padded = fracRaw.take(scale).padEnd(scale, '0')
    val frac = if (scale == 0) 0L else (padded.toLongOrNull() ?: return null)
    val factor = pow10(scale)
    if (whole > (Long.MAX_VALUE - frac) / factor) return null
    return whole * factor + frac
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
            val noticeText = when (feedback) {
                is LocalReceiptDispatchStatus.Dispatched -> language.text(
                    LocalText("Receipt printed", "تمت طباعة الإيصال"),
                )
                is LocalReceiptDispatchStatus.NotConfigured,
                is LocalReceiptDispatchStatus.HardwareFault,
                -> language.text(feedback.message)
            }
            Notice(noticeText, caution = feedback.caution)
        }
    }
}

internal const val CASHIER_HEADER_WIDE_BREAKPOINT_DP: Float = 640f

internal fun cashierRegisterUsesWideHeader(availableWidthDp: Float, fontScale: Float): Boolean =
    availableWidthDp / fontScale.coerceAtLeast(1f) >= CASHIER_HEADER_WIDE_BREAKPOINT_DP

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CashierRegisterHeader(
    wideHeader: Boolean,
    busy: Boolean,
    onRefresh: () -> Unit,
    onOpenAdvanced: () -> Unit,
    saleCompleted: Boolean = false,
) {
    val language = LocalAppLanguage.current
    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))
    val title = t("Cashier register", "شاشة الكاشير")
    val subtitle = if (saleCompleted) {
        t(
            "Sale recorded · ready for next customer",
            "تم تسجيل البيع · جاهز للعميل التالي",
        )
    } else {
        t(
            "Tap items or scan a barcode",
            "اضغط على الأصناف أو امسح الباركود",
        )
    }
    val actionShape = RoundedCornerShape(10.dp)
    val actionPadding = if (wideHeader) {
        PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    } else {
        PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    }
    val actionColors = ButtonDefaults.outlinedButtonColors(
        containerColor = SurfaceWhite,
        contentColor = TextPrimary,
        disabledContainerColor = SurfaceSubtle,
        disabledContentColor = Muted,
    )
    if (wideHeader) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !busy,
                shape = actionShape,
                border = BorderStroke(1.dp, Outline),
                colors = actionColors,
                contentPadding = actionPadding,
                modifier = Modifier.touchTarget(),
            ) {
                PosIcon(Glyph.REFRESH, tint = if (busy) Muted else PrimaryEmerald, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(copy(Copy.REFRESH), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onOpenAdvanced,
                enabled = !busy,
                shape = actionShape,
                border = BorderStroke(1.dp, Outline),
                colors = actionColors,
                contentPadding = actionPadding,
                modifier = Modifier.touchTarget(),
            ) {
                PosIcon(Glyph.SETTINGS, tint = Muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("Advanced / Recovery", "متقدم / الاسترداد"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    } else {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !busy,
                    shape = actionShape,
                    border = BorderStroke(1.dp, Outline),
                    colors = actionColors,
                    contentPadding = actionPadding,
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(copy(Copy.REFRESH), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onOpenAdvanced,
                    enabled = !busy,
                    shape = actionShape,
                    border = BorderStroke(1.dp, Outline),
                    colors = actionColors,
                    contentPadding = actionPadding,
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(t("Advanced / Recovery", "متقدم / الاسترداد"), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
