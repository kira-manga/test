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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import com.ukkera.pos.app.resources.*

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

internal sealed interface RegisterPhase {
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
            errorBanner = posLocalText(Res.string.pos_register_sign_in_again_to_continue_en, Res.string.pos_register_sign_in_again_to_continue_ar)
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
                errorBanner = posLocalText(Res.string.pos_register_maximum_16_distinct_lines_per_counte_en, Res.string.pos_register_maximum_16_distinct_lines_per_counte_ar)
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
                        scanBanner = posResolvedText(language, Res.string.pos_register_scale_weight_decoded_plu_kg_en, Res.string.pos_register_scale_weight_decoded_plu_kg_ar, decoded.itemCode, kgText, BilingualRtlFormatting.isolateCode(decoded.itemCode), BilingualRtlFormatting.isolateCode("$kgText kg")) to false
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
                        scanBanner = posResolvedText(language, Res.string.pos_register_scale_price_label_decoded_plu_tap_th_en, Res.string.pos_register_scale_price_label_decoded_plu_tap_th_ar, decoded.itemCode, priceText, BilingualRtlFormatting.isolateCode(decoded.itemCode)) to true
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.Rejected -> {
                        scanBanner = posResolvedText(language, Res.string.pos_register_barcode_rejected_en, Res.string.pos_register_barcode_rejected_ar, decoded.code, decoded.detail, BilingualRtlFormatting.isolateCode(decoded.code)) to true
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
                    errorBanner = posLocalText(Res.string.pos_register_order_total_could_not_be_verified_fr_en, Res.string.pos_register_order_total_could_not_be_verified_fr_ar)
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
                errorBanner = posLocalText(Res.string.pos_register_order_was_created_but_quote_details_en, Res.string.pos_register_order_was_created_but_quote_details_ar, readOrder.problem.name)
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
            errorBanner = posLocalText(Res.string.pos_register_order_creation_is_unavailable_for_th_en, Res.string.pos_register_order_creation_is_unavailable_for_th_ar)
            return
        }
        val invalidItem = cart.firstOrNull { parseCanonicalPositiveDecimal(it.quantity) == null }
        if (invalidItem != null) {
            errorBanner = posLocalText(Res.string.pos_register_enter_a_valid_positive_quantity_for_en, Res.string.pos_register_enter_a_valid_positive_quantity_for_ar, invalidItem.title.english, invalidItem.title.arabic)
            return
        }
        val expectedCatalogRev = createForm.fields
            .filterIsInstance<LocalFormField.Scalar>()
            .firstOrNull { it.field == LocalField.EXPECTED_CATALOG_REVISION }
            ?.initialValue as? LocalScalarValue.Integer
        if (expectedCatalogRev == null) {
            errorBanner = posLocalText(Res.string.pos_register_catalog_revision_is_unavailable_tap_en, Res.string.pos_register_catalog_revision_is_unavailable_tap_ar)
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
                                                reason = posLocalText(Res.string.pos_register_order_update_requires_supervisor_app_en, Res.string.pos_register_order_update_requires_supervisor_app_ar),
                                            )
                                            return@launch
                                        }
                                        is LocalOperationResult.Unresolved -> {
                                            handleSessionProblem(session, submitted.problem)
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = submitted.operationId,
                                                action = LocalAction.ORDER_REPLACE,
                                                preferredMethod = initialMethod,
                                                reason = posLocalText(Res.string.pos_register_order_update_outcome_is_unresolved_c_en, Res.string.pos_register_order_update_outcome_is_unresolved_c_ar, submitted.problem.name),
                                            )
                                            return@launch
                                        }
                                    }
                                }
                                is LocalStageResult.NotStaged -> {
                                    handleSessionProblem(session, staged.problem)
                                    errorBanner = posLocalText(Res.string.pos_register_could_not_update_order_verify_stock_en, Res.string.pos_register_could_not_update_order_verify_stock_ar, staged.problem.name)
                                    phase = RegisterPhase.Building
                                    return@launch
                                }
                                is LocalStageResult.Uncertain -> {
                                    staged.accessProblem?.let { handleSessionProblem(session, it) }
                                    phase = RegisterPhase.NeedsRecovery(
                                        operationId = staged.operationId,
                                        action = LocalAction.ORDER_REPLACE,
                                        preferredMethod = initialMethod,
                                        reason = posLocalText(Res.string.pos_register_order_update_save_status_is_uncertai_en, Res.string.pos_register_order_update_save_status_is_uncertai_ar, (staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name),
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
                                    reason = posLocalText(Res.string.pos_register_order_requires_supervisor_approval_o_en, Res.string.pos_register_order_requires_supervisor_approval_o_ar),
                                )
                            }
                            is LocalOperationResult.Unresolved -> {
                                handleSessionProblem(session, submitted.problem)
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operationId,
                                    action = LocalAction.ORDER_CREATE,
                                    preferredMethod = initialMethod,
                                    reason = posLocalText(Res.string.pos_register_order_outcome_is_unresolved_check_th_en, Res.string.pos_register_order_outcome_is_unresolved_check_th_ar, submitted.problem.name),
                                )
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        handleSessionProblem(session, staged.problem)
                        errorBanner = posLocalText(Res.string.pos_register_could_not_prepare_order_verify_stock_en, Res.string.pos_register_could_not_prepare_order_verify_stock_ar, staged.problem.name)
                        phase = RegisterPhase.Building
                    }
                    is LocalStageResult.Uncertain -> {
                        staged.accessProblem?.let { handleSessionProblem(session, it) }
                        phase = RegisterPhase.NeedsRecovery(
                            operationId = staged.operationId,
                            action = LocalAction.ORDER_CREATE,
                            preferredMethod = initialMethod,
                            reason = posLocalText(Res.string.pos_register_order_save_status_is_uncertain_inspe_en, Res.string.pos_register_order_save_status_is_uncertain_inspe_ar, (staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name),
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
                        reason = posLocalText(Res.string.pos_register_connection_interrupted_after_staging_en, Res.string.pos_register_connection_interrupted_after_staging_ar),
                    )
                } else {
                    errorBanner = posLocalText(Res.string.pos_register_unable_to_reach_the_local_master_en, Res.string.pos_register_unable_to_reach_the_local_master_ar)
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
                                    "EXTERNAL" -> "$totalText (${posResolvedText(language, Res.string.pos_register_card_en, Res.string.pos_register_card_ar)})"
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
                                    reason = posLocalText(Res.string.pos_register_checkout_requires_supervisor_approva_en, Res.string.pos_register_checkout_requires_supervisor_approva_ar),
                                )
                            }
                            is LocalOperationResult.Unresolved -> {
                                handleSessionProblem(session, submitted.problem)
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = submitted.operationId,
                                    action = LocalAction.SALE_FINALIZE,
                                    preferredMethod = effectiveMethod,
                                    reason = posLocalText(Res.string.pos_register_checkout_outcome_is_unresolved_do_no_en, Res.string.pos_register_checkout_outcome_is_unresolved_do_no_ar, submitted.problem.name),
                                )
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        handleSessionProblem(session, staged.problem)
                        errorBanner = posLocalText(Res.string.pos_register_payment_could_not_be_staged_verify_c_en, Res.string.pos_register_payment_could_not_be_staged_verify_c_ar, staged.problem.name)
                        phase = confirm
                    }
                    is LocalStageResult.Uncertain -> {
                        staged.accessProblem?.let { handleSessionProblem(session, it) }
                        phase = RegisterPhase.NeedsRecovery(
                            operationId = staged.operationId,
                            action = LocalAction.SALE_FINALIZE,
                            preferredMethod = effectiveMethod,
                            reason = posLocalText(Res.string.pos_register_payment_save_status_is_uncertain_che_en, Res.string.pos_register_payment_save_status_is_uncertain_che_ar, (staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN).name),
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
                        reason = posLocalText(Res.string.pos_register_connection_interrupted_after_staging_ef54a7_en, Res.string.pos_register_connection_interrupted_after_staging_ef54a7_ar),
                    )
                } else {
                    errorBanner = posLocalText(Res.string.pos_register_unable_to_complete_checkout_on_maste_en, Res.string.pos_register_unable_to_complete_checkout_on_maste_ar)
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

    // Automatic debounced search so cashiers never need to tap a manual Refresh button.
    var lastRegisterAutoSearch by remember(controller) { mutableStateOf(state.search) }
    LaunchedEffect(state.search, phase, state.working, mutationInFlight) {
        if (phase !is RegisterPhase.Building) return@LaunchedEffect
        if (state.search == lastRegisterAutoSearch) return@LaunchedEffect
        if (state.working || mutationInFlight || pendingWeightScan != null) return@LaunchedEffect
        delay(300)
        if (!state.working && !mutationInFlight && pendingWeightScan == null) {
            lastRegisterAutoSearch = state.search
            controller.refresh(token)
        }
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

        val hasPendingRecovery = state.pending.isNotEmpty() || state.pendingProblem != null || state.recoveryRequired

        Column(Modifier.fillMaxSize().padding(if (split && availableWidth >= 800.dp) 20.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CashierRegisterHeader(
                wideHeader = wideHeader,
                busy = busy,
                onRefresh = { controller.refresh(token) },
                onOpenAdvanced = { openAdvancedWithRecovery(null) },
                saleCompleted = phase is RegisterPhase.Completed,
                hasPendingRecovery = hasPendingRecovery,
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
                            state.pending.isNotEmpty() -> posText(Res.string.pos_register_pending_or_unresolved_operation_reta_en, Res.string.pos_register_pending_or_unresolved_operation_reta_ar, state.pending.size, language.digits(state.pending.size.toString()))
                            state.pendingProblem != null -> localProblem(state.pendingProblem)
                            else -> posText(Res.string.pos_register_checking_saved_operations_before_sta_en, Res.string.pos_register_checking_saved_operations_before_sta_ar)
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
                            Text(posText(Res.string.pos_register_resolve_now_en, Res.string.pos_register_resolve_now_ar))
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
                                posText(Res.string.pos_register_open_cash_drawer_required_en, Res.string.pos_register_open_cash_drawer_required_ar),
                                posText(Res.string.pos_register_your_order_was_quoted_but_you_need_a_en, Res.string.pos_register_your_order_was_quoted_but_you_need_a_ar, formatAmountForLocale(currentPhase.payableText, language)),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_register_open_cash_drawer_en, Res.string.pos_register_open_cash_drawer_ar),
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
                            ) { Text(posText(Res.string.pos_register_open_order_in_multi_stage_view_en, Res.string.pos_register_open_order_in_multi_stage_view_ar)) }
                            OutlinedButton(
                                onClick = { phase = RegisterPhase.Building },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) { Text(posText(Res.string.pos_register_back_to_register_en, Res.string.pos_register_back_to_register_ar)) }
                        }
                    }
                }
                is RegisterPhase.NeedsRecovery -> {
                    Surface(shape = RoundedCornerShape(16.dp), color = AmberSurface, border = BorderStroke(1.dp, AmberBorder)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                PosIcon(Glyph.WARNING, tint = AmberText)
                                CardHeading(posText(Res.string.pos_register_verify_operation_outcome_en, Res.string.pos_register_verify_operation_outcome_ar))
                            }
                            Text(language.text(currentPhase.reason), color = AmberText, style = MaterialTheme.typography.bodyMedium)
                            IdentifierText(copy(Copy.OPERATION_ID), currentPhase.operationId.value)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_register_check_outcome_en, Res.string.pos_register_check_outcome_ar),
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
                                ) { Text(posText(Res.string.pos_register_open_full_recovery_view_en, Res.string.pos_register_open_full_recovery_view_ar)) }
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
                                    Box(
                                        Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp),
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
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
                                    Text(posText(Res.string.pos_register_back_to_items_en, Res.string.pos_register_back_to_items_ar))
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
