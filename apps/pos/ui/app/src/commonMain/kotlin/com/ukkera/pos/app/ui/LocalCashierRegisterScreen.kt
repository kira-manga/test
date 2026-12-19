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
    val catalogListState = rememberLazyListState()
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
        val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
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
                        val priceText = "${formatEgpMinorCanonical(decoded.priceMinor)} EGP"
                        pendingWeightScan = null
                        scanBanner = t(
                            "Scale price label decoded (PLU ${decoded.itemCode} · $priceText) — tap the item and verify exact weight/quantity before charging.",
                            "تمت قراءة ملصق سعر الميزان (الصنف ${BilingualRtlFormatting.isolateCode(decoded.itemCode)} · ${BilingualRtlFormatting.isolateCode(priceText)}) — اختر الصنف وتأكد من الوزن/الكمية الدقيقة قبل التحصيل.",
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
        val fontScale = LocalDensity.current.fontScale
        val effectiveWidthDp = availableWidth.value / fontScale.coerceAtLeast(1f)
        val split = effectiveWidthDp >= 740f
        val wideHeader = cashierRegisterUsesWideHeader(availableWidth.value, fontScale)
        val busy = state.working || phase is RegisterPhase.Quoting || phase is RegisterPhase.Committing

        Column(Modifier.fillMaxSize().padding(if (split) 20.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CashierRegisterHeader(
                wideHeader = wideHeader,
                busy = busy,
                onRefresh = { controller.refresh(token) },
                onOpenAdvanced = { openAdvancedWithRecovery(null) },
            )

            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            // Pending recovery alert banner
            if (state.pending.isNotEmpty() || state.pendingProblem != null || state.recoveryRequired) {
                Surface(shape = RoundedCornerShape(14.dp), color = AmberSurface, border = BorderStroke(1.dp, Outline)) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                        Button(onClick = { openAdvancedWithRecovery(null) }, modifier = Modifier.touchTarget()) {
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
                                    onClick = { openAdvancedWithRecovery(currentPhase.operationId) },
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
                                onClear = {
                                    cart = emptyList()
                                    activeDraftOrder = null
                                },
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
                                    onClear = {
                                    cart = emptyList()
                                    activeDraftOrder = null
                                },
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
    var method by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf(confirm.initialMethod) }
    var tenderedText by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf(formatEgpMinorCanonical(confirm.payableMinor)) }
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
                if (!confirm.requiresPayment) {
                    Text(
                        t(
                            "No payment due (0.00 EGP). Confirm to finalize the sale without opening the cash drawer.",
                            "لا يوجد مبلغ مستحق (0.00 ج.م). أكّد لإتمام البيع دون فتح درج النقدية.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                    )
                } else {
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
                            onValueChange = { raw ->
                                val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
                                tenderedText = normalized.filter { ch -> ch in '0'..'9' || ch == '.' }.take(16)
                            },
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
                                    val base = tenderedMinor ?: confirm.payableMinor
                                    val next = (base + addMinor).coerceAtMost(Long.MAX_VALUE / 2L)
                                    tenderedText = formatEgpMinorCanonical(next)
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val commitMethod = if (!confirm.requiresPayment) "NONE" else method
                    val paidMinor = if (commitMethod == "CASH") (tenderedMinor ?: confirm.payableMinor) else confirm.payableMinor
                    onCommit(commitMethod, paidMinor, selectedTenderId, terminal, externalRef)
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
                val displayName = if (language == AppLanguage.ARABIC && !line.nameAr.isNullOrBlank()) line.nameAr else line.nameEn
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${line.quantityText} × $displayName", style = MaterialTheme.typography.bodyMedium)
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
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).trim()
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
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).trim()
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
    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).trim()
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
    val trimmed = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).trim()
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
            Notice(language.text(feedback.message), caution = feedback.caution)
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
) {
    val language = LocalAppLanguage.current
    fun t(en: String, ar: String): String = language.text(LocalText(en, ar))
    val title = t("Cashier register", "شاشة الكاشير")
    val subtitle = t(
        "Tap items or scan barcodes · Master computes exact prices & tax",
        "اضغط على الأصناف أو امسح الباركود · يحسب الرئيسي الأسعار والضريبة بدقة",
    )
    if (wideHeader) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !busy,
                modifier = Modifier.touchTarget(),
            ) { Text(copy(Copy.REFRESH)) }
            OutlinedButton(
                onClick = onOpenAdvanced,
                enabled = !busy,
                modifier = Modifier.touchTarget(),
            ) { Text(t("Advanced / Recovery", "متقدم / الاسترداد")) }
        }
    } else {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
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
                    modifier = Modifier.touchTarget(),
                ) { Text(copy(Copy.REFRESH)) }
                OutlinedButton(
                    onClick = onOpenAdvanced,
                    enabled = !busy,
                    modifier = Modifier.touchTarget(),
                ) { Text(t("Advanced / Recovery", "متقدم / الاسترداد")) }
            }
        }
    }
}
