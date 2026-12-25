package com.ukkera.pos.app.ui

import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalReceiptLineItem
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.peripherals.LocalSaleReceiptSummary
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource

internal data class RegisterCartItem(
    val skuRef: LocalRecordReference,
    val title: LocalText,
    val code: String?,
    val quantity: String,
    val quantityScale: Int,
    val unitPrice: LocalText? = null,
)

internal data class ActiveDraftOrder(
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
        val draftCartSignature: List<Pair<DomainId, String>> = emptyList(),
        val draftChannel: String? = null,
        val draftActivity: String? = null,
        val stagedCartSnapshot: List<RegisterCartItem> = emptyList(),
        val stagedConfirm: ConfirmPayment? = null,
        val stagedTenderedMinor: Long? = null,
        val stagedLanguage: AppLanguage = AppLanguage.ENGLISH,
    ) : RegisterPhase
}

private data class InFlightRegisterOperation(
    val operationId: OperationId,
    val action: LocalAction,
    val preferredMethod: String,
    val draftCartSignature: List<Pair<DomainId, String>> = emptyList(),
    val draftChannel: String? = null,
    val draftActivity: String? = null,
    val stagedCartSnapshot: List<RegisterCartItem> = emptyList(),
    val stagedConfirm: RegisterPhase.ConfirmPayment? = null,
    val stagedTenderedMinor: Long? = null,
    val stagedLanguage: AppLanguage = AppLanguage.ENGLISH,
)

internal data class CashierRegisterContinuation(
    val cart: List<RegisterCartItem>,
    val selectedChannel: String,
    val selectedActivity: String?,
    val activeDraftOrder: ActiveDraftOrder?,
    val pendingRecovery: RegisterPhase.NeedsRecovery?,
    val compactTicketOpen: Boolean,
)

internal data class CashierRegisterUiState(
    val cart: List<RegisterCartItem> = emptyList(),
    val selectedChannel: String = "COUNTER",
    val selectedActivity: String? = null,
    val phase: RegisterPhase = RegisterPhase.Building,
    val activeDraftOrder: ActiveDraftOrder? = null,
    val mutationInFlight: Boolean = false,
    val printInFlight: Boolean = false,
    val errorBanner: LocalText? = null,
    val scanBanner: Pair<String, Boolean>? = null,
    val compactTicketOpen: Boolean = false,
)

/**
 * Entry-owned financial checkout state machine for [LocalCashierRegisterScreen].
 *
 * Hosted by [EntryViewModel] on `viewModelScope` so in-flight `ORDER_CREATE`, `ORDER_REPLACE`,
 * `SALE_FINALIZE` (v3 atomic checkout), and recovery lookup coroutines survive recomposition
 * and transient UI disposal instead of cancelling mid-checkout.
 *
 * Security invariant: no client price, tax, or grant is invented. Master computes the exact quote
 * and enforces current permissions, stock reservations, and cash session custody on every commit.
 */
internal class LocalCashierRegisterController(
    private val runtime: UkkeraRuntime,
    internal val workflowController: LocalWorkflowController,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    continuation: CashierRegisterContinuation? = null,
) {
    private val mutableState = MutableStateFlow(
        if (continuation != null) {
            CashierRegisterUiState(
                cart = continuation.cart,
                selectedChannel = continuation.selectedChannel,
                selectedActivity = continuation.selectedActivity,
                phase = continuation.pendingRecovery?.copy(checking = false) ?: RegisterPhase.Building,
                activeDraftOrder = continuation.activeDraftOrder,
                compactTicketOpen = continuation.compactTicketOpen,
            )
        } else {
            CashierRegisterUiState()
        },
    )
    val state: StateFlow<CashierRegisterUiState> = mutableState.asStateFlow()
    private var activeJob: Job? = null
    private var printJob: Job? = null
    private var reprintJob: Job? = null
    private var inFlightOperation: InFlightRegisterOperation? = null
    private var closed: Boolean = false

    private fun posLocalTextWithLocalizedArg(
        en: StringResource,
        ar: StringResource,
        arg: LocalText,
    ): LocalText = LocalText(
        english = posResolvedText(AppLanguage.ENGLISH, en, ar, arg.english),
        arabic = posResolvedText(AppLanguage.ARABIC, en, ar, arg.arabic),
    )

    private fun computeLeaveGuard(state: CashierRegisterUiState): LeaveGuard = when {
        state.phase is RegisterPhase.Quoting ||
            state.phase is RegisterPhase.Committing ||
            state.phase is RegisterPhase.NeedsRecovery -> LeaveGuard.CRITICAL
        state.phase is RegisterPhase.ConfirmPayment || state.cart.isNotEmpty() -> LeaveGuard.DIRTY
        else -> LeaveGuard.CLEAN
    }

    fun syncLeaveGuard() {
        if (closed) return
        workflowController.updateFastRegisterLeaveGuard(computeLeaveGuard(mutableState.value))
    }

    private fun updateState(transform: (CashierRegisterUiState) -> CashierRegisterUiState) {
        if (closed) return
        val next = mutableState.updateAndGetCompat(transform)
        workflowController.updateFastRegisterLeaveGuard(computeLeaveGuard(next))
    }

    private inline fun MutableStateFlow<CashierRegisterUiState>.updateAndGetCompat(
        transform: (CashierRegisterUiState) -> CashierRegisterUiState,
    ): CashierRegisterUiState {
        var result: CashierRegisterUiState = value
        update { current ->
            transform(current).also { result = it }
        }
        return result
    }

    fun retireForAttachment(): CashierRegisterContinuation {
        val snap = mutableState.value
        val inFlight = inFlightOperation
        inFlightOperation = null
        close()
        val preservedRecovery = (snap.phase as? RegisterPhase.NeedsRecovery)?.copy(checking = false)
            ?: if ((snap.phase is RegisterPhase.Quoting || snap.phase is RegisterPhase.Committing) && inFlight != null) {
                RegisterPhase.NeedsRecovery(
                    operationId = inFlight.operationId,
                    action = inFlight.action,
                    preferredMethod = inFlight.preferredMethod,
                    reason = posLocalText(
                        Res.string.pos_register_session_renewed_in_flight_en,
                        Res.string.pos_register_session_renewed_in_flight_ar,
                    ),
                    draftCartSignature = inFlight.draftCartSignature,
                    draftChannel = inFlight.draftChannel,
                    draftActivity = inFlight.draftActivity,
                    stagedCartSnapshot = inFlight.stagedCartSnapshot,
                    stagedConfirm = inFlight.stagedConfirm,
                    stagedTenderedMinor = inFlight.stagedTenderedMinor,
                    stagedLanguage = inFlight.stagedLanguage,
                )
            } else {
                null
            }
        return CashierRegisterContinuation(
            cart = snap.cart,
            selectedChannel = snap.selectedChannel,
            selectedActivity = snap.selectedActivity,
            activeDraftOrder = snap.activeDraftOrder,
            pendingRecovery = preservedRecovery,
            compactTicketOpen = snap.compactTicketOpen,
        )
    }

    fun close() {
        closed = true
        activeJob?.cancel()
        activeJob = null
        printJob?.cancel()
        printJob = null
        reprintJob?.cancel()
        reprintJob = null
        workflowController.updateFastRegisterLeaveGuard(LeaveGuard.CLEAN)
    }

    fun syncChoices(activityChoices: List<LocalChoice>, channelChoices: List<LocalChoice>) {
        updateState { current ->
            val nextActivity = if (current.selectedActivity == null && activityChoices.isNotEmpty()) {
                activityChoices.first().code
            } else {
                current.selectedActivity
            }
            val nextChannel = if (channelChoices.isNotEmpty() && channelChoices.none { it.code == current.selectedChannel }) {
                channelChoices.first().code
            } else {
                current.selectedChannel
            }
            if (nextActivity == current.selectedActivity && nextChannel == current.selectedChannel) {
                current
            } else {
                current.copy(selectedActivity = nextActivity, selectedChannel = nextChannel)
            }
        }
    }

    fun selectChannel(channel: String) {
        updateState { it.copy(selectedChannel = channel) }
    }

    fun setCompactTicketOpen(open: Boolean) {
        updateState { it.copy(compactTicketOpen = open) }
    }

    fun setScanBanner(banner: Pair<String, Boolean>?) {
        updateState { it.copy(scanBanner = banner) }
    }

    fun returnToBuilding() {
        updateState { it.copy(phase = RegisterPhase.Building) }
    }

    /** Temporarily clears the fast-register leave guard before an intentional area switch (e.g. opening Cash Drawer). */
    fun clearLeaveGuardForNavigation() {
        if (closed) return
        workflowController.updateFastRegisterLeaveGuard(LeaveGuard.CLEAN)
    }

    fun startNewSale(token: NavigationToken) {
        updateState {
            it.copy(
                phase = RegisterPhase.Building,
                errorBanner = null,
                scanBanner = null,
            )
        }
        workflowController.refresh(token)
    }

    fun clearCart() {
        updateState { current ->
            // Retain the unlocked draft order ID with an invalidated signature so the next
            // checkout reuses it via ORDER_REPLACE instead of orphaning an unpaid sales.order.
            current.copy(
                cart = emptyList(),
                activeDraftOrder = current.activeDraftOrder?.copy(cartSignature = emptyList()),
            )
        }
    }

    fun openAdvancedWithRecovery(
        token: NavigationToken,
        operationId: OperationId? = null,
        onOpenAdvanced: () -> Unit,
    ) {
        workflowController.updateFastRegisterLeaveGuard(LeaveGuard.CLEAN)
        workflowController.refreshPending(token)
        if (operationId != null) {
            workflowController.lookup(operationId, token)
        }
        onOpenAdvanced()
    }

    private fun skuPrecision(record: LocalRecord): Int =
        record.values.firstOrNull { it.label.english.contains("precision", ignoreCase = true) }
            ?.value?.english?.trim()?.toIntOrNull()?.coerceIn(0, 6) ?: 0

    fun addSkuToCart(record: LocalRecord, explicitQty: String? = null) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building) return@updateState current
            val scale = skuPrecision(record)
            val delta = explicitQty ?: "1"
            val existingIdx = current.cart.indexOfFirst { it.skuRef.id == record.reference.id }
            if (existingIdx >= 0) {
                val item = current.cart[existingIdx]
                val nextQty = addCanonicalDecimals(item.quantity, delta, maxOf(item.quantityScale, scale))
                if (nextQty == null) {
                    return@updateState current.copy(
                        errorBanner = posLocalText(
                            Res.string.pos_register_invalid_quantity_overflow_en,
                            Res.string.pos_register_invalid_quantity_overflow_ar,
                        ),
                    )
                }
                val updated = current.cart.toMutableList().also { it[existingIdx] = item.copy(quantity = nextQty) }
                current.copy(cart = updated, errorBanner = null)
            } else {
                if (current.cart.size >= 256) {
                    return@updateState current.copy(
                        errorBanner = posLocalText(
                            Res.string.pos_register_maximum_256_distinct_lines_per_counte_en,
                            Res.string.pos_register_maximum_256_distinct_lines_per_counte_ar,
                        ),
                    )
                }
                val normalizedQty = normalizeCanonicalDecimal(delta, scale)
                if (normalizedQty == null) {
                    return@updateState current.copy(
                        errorBanner = posLocalText(
                            Res.string.pos_register_invalid_quantity_overflow_en,
                            Res.string.pos_register_invalid_quantity_overflow_ar,
                        ),
                    )
                }
                current.copy(
                    errorBanner = null,
                    cart = current.cart + RegisterCartItem(
                        skuRef = record.reference,
                        title = record.title,
                        code = record.status?.english?.takeIf { it.isNotBlank() },
                        quantity = normalizedQty,
                        quantityScale = scale,
                        unitPrice = extractSkuSellingPriceValue(record),
                    ),
                )
            }
        }
    }

    fun updateItemQty(skuId: DomainId, deltaStep: Int) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building) return@updateState current
            val idx = current.cart.indexOfFirst { it.skuRef.id == skuId }
            if (idx < 0) return@updateState current
            val item = current.cart[idx]
            val next = if (item.quantityScale >= 2) {
                stepCanonicalDecimalFractional(item.quantity, deltaStep, item.quantityScale, "0.25")
            } else {
                stepCanonicalDecimal(item.quantity, deltaStep, item.quantityScale)
            }
            if (next == null && deltaStep > 0) {
                return@updateState current.copy(
                    errorBanner = posLocalText(
                        Res.string.pos_register_invalid_quantity_overflow_en,
                        Res.string.pos_register_invalid_quantity_overflow_ar,
                    ),
                )
            }
            val updated = if (next == null) {
                current.cart.filterIndexed { i, _ -> i != idx }
            } else {
                current.cart.toMutableList().also { it[idx] = item.copy(quantity = next) }
            }
            current.copy(cart = updated, errorBanner = null)
        }
    }

    fun editItemQty(skuId: DomainId, raw: String) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building) return@updateState current
            val idx = current.cart.indexOfFirst { it.skuRef.id == skuId }
            if (idx < 0) return@updateState current
            val allowDecimal = current.cart[idx].quantityScale > 0
            val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).replace('٫', '.')
            var seenDot = false
            val cleaned = buildString(normalized.length.coerceAtMost(16)) {
                for (ch in normalized) {
                    if (length >= 16) break
                    when {
                        ch in '0'..'9' -> append(ch)
                        ch == '.' && allowDecimal && !seenDot -> {
                            seenDot = true
                            append(ch)
                        }
                    }
                }
            }
            val updated = current.cart.toMutableList().also { it[idx] = it[idx].copy(quantity = cleaned) }
            current.copy(cart = updated)
        }
    }

    fun removeItem(skuId: DomainId) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building) return@updateState current
            current.copy(cart = current.cart.filterNot { it.skuRef.id == skuId })
        }
    }

    private fun requireActiveSession(token: NavigationToken): BranchUiSession? {
        val session = runtime.localSessionFor(token)
        if (session == null || !runtime.ownsLocalEntry(session, token) || !session.isCurrent()) {
            updateState {
                it.copy(
                    errorBanner = posLocalText(
                        Res.string.pos_register_sign_in_again_to_continue_en,
                        Res.string.pos_register_sign_in_again_to_continue_ar,
                    ),
                )
            }
            return null
        }
        return session
    }

    private fun handleSessionProblem(session: BranchUiSession, problem: LocalServiceProblem) {
        if (problem == LocalServiceProblem.SESSION_ENDED) {
            runtime.localSessionEnded(session)
        }
    }

    private suspend fun acknowledgeRecordedWithRetry(
        session: BranchUiSession,
        operationId: OperationId,
        contextLabel: String,
    ): LocalServiceProblem? {
        var lastProblem: LocalServiceProblem = LocalServiceProblem.UNAVAILABLE
        repeat(2) { attempt ->
            try {
                when (val ack = session.workflows.acknowledgeRecorded(operationId)) {
                    is LocalAcknowledgementResult.Acknowledged -> return null
                    is LocalAcknowledgementResult.Unresolved -> {
                        lastProblem = ack.problem
                        handleSessionProblem(session, ack.problem)
                        PosDiag.warn(
                            component = "CashierRegister",
                            event = "acknowledge_recorded_unresolved",
                            message = "Acknowledge unresolved for $contextLabel (attempt ${attempt + 1})",
                            fields = mapOf("operationId" to operationId.value, "problem" to ack.problem.name),
                        )
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (ackError: Exception) {
                lastProblem = LocalServiceProblem.UNAVAILABLE
                PosDiag.warn(
                    component = "CashierRegister",
                    event = "acknowledge_recorded_failed",
                    message = "Failed to acknowledge $contextLabel (attempt ${attempt + 1})",
                    fields = mapOf("operationId" to operationId.value),
                    error = ackError,
                )
            }
            if (attempt == 0) delay(200)
        }
        return lastProblem
    }

    private suspend fun readOrderAndEnterPayment(
        session: BranchUiSession,
        targetOrderId: DomainId,
        preferredMethod: String,
        preservedErrorBanner: LocalText? = null,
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
                        ?.firstOrNull {
                            it.label.english.contains("payable", ignoreCase = true) ||
                                it.label.english.contains("total", ignoreCase = true)
                        }
                        ?.value?.english ?: "—"
                    updateState { it.copy(phase = RegisterPhase.NeedsCashSession(targetOrderId, payableText)) }
                    return
                }
                val atomicScalars = atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
                val amountStr = (atomicScalars
                    .firstOrNull { it.field == LocalField.AMOUNT }
                    ?.initialValue as? LocalScalarValue.Decimal)?.canonical
                val payableMinor = amountStr?.let(::parseEgpMinor)
                if (payableMinor == null) {
                    updateState {
                        it.copy(
                            errorBanner = posLocalText(
                                Res.string.pos_register_order_total_could_not_be_verified_fr_en,
                                Res.string.pos_register_order_total_could_not_be_verified_fr_ar,
                            ),
                            phase = RegisterPhase.Building,
                        )
                    }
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
                updateState {
                    it.copy(
                        errorBanner = preservedErrorBanner,
                        phase = RegisterPhase.ConfirmPayment(
                            orderId = targetOrderId,
                            orderRecord = orderRecord,
                            lineRecords = lineRecords,
                            atomicForm = atomicForm,
                            payableMinor = payableMinor,
                            initialMethod = effectiveMethod,
                            requiresPayment = requiresPayment,
                        ),
                    )
                }
            }
            is LocalReadResult.Unavailable -> {
                handleSessionProblem(session, readOrder.problem)
                updateState {
                    it.copy(
                        errorBanner = posLocalTextWithLocalizedArg(
                            Res.string.pos_register_order_was_created_but_quote_details_en,
                            Res.string.pos_register_order_was_created_but_quote_details_ar,
                            localizedProblemText(readOrder.problem),
                        ),
                        phase = RegisterPhase.Building,
                    )
                }
            }
        }
    }

    fun startQuoteAndPay(
        token: NavigationToken,
        orderCreateForm: LocalActionForm?,
        activityChoices: List<LocalChoice>,
        channelChoices: List<LocalChoice>,
        workflowRecoveryRequired: Boolean,
        workflowWorking: Boolean,
        initialMethod: String,
    ) {
        val snap = mutableState.value
        if (closed || snap.phase !is RegisterPhase.Building || snap.mutationInFlight || workflowRecoveryRequired || workflowWorking) return
        if (snap.cart.isEmpty()) return
        val session = requireActiveSession(token) ?: return
        if (orderCreateForm == null) {
            updateState {
                it.copy(
                    errorBanner = posLocalText(
                        Res.string.pos_register_order_creation_is_unavailable_for_th_en,
                        Res.string.pos_register_order_creation_is_unavailable_for_th_ar,
                    ),
                )
            }
            return
        }
        val invalidItem = snap.cart.firstOrNull { parseCanonicalPositiveDecimal(it.quantity) == null }
        if (invalidItem != null) {
            updateState {
                it.copy(
                    errorBanner = posLocalText(
                        Res.string.pos_register_enter_a_valid_positive_quantity_for_en,
                        Res.string.pos_register_enter_a_valid_positive_quantity_for_ar,
                        invalidItem.title.english,
                        invalidItem.title.arabic,
                    ),
                )
            }
            return
        }
        val expectedCatalogRev = orderCreateForm.fields
            .filterIsInstance<LocalFormField.Scalar>()
            .firstOrNull { it.field == LocalField.EXPECTED_CATALOG_REVISION }
            ?.initialValue as? LocalScalarValue.Integer
        if (expectedCatalogRev == null) {
            updateState {
                it.copy(
                    errorBanner = posLocalText(
                        Res.string.pos_register_catalog_revision_is_unavailable_tap_en,
                        Res.string.pos_register_catalog_revision_is_unavailable_tap_ar,
                    ),
                )
            }
            return
        }
        val activityCode = snap.selectedActivity ?: activityChoices.firstOrNull()?.code ?: "RETAIL"
        val channelCode = snap.selectedChannel.ifBlank { channelChoices.firstOrNull()?.code ?: "COUNTER" }
        val cartSignature = snap.cart.map { it.skuRef.id to parseCanonicalPositiveDecimal(it.quantity)!! }
        val lines = snap.cart.map { item ->
            val qtyCanonical = parseCanonicalPositiveDecimal(item.quantity)!!
            LocalInputLine(
                lineId = DomainId.random(),
                values = listOf(
                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(item.skuRef)),
                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyCanonical)),
                ),
            )
        }

        updateState { it.copy(mutationInFlight = true, errorBanner = null, phase = RegisterPhase.Quoting) }
        activeJob = scope.launch {
            var stagedOpId: OperationId? = null
            var stagedAction = LocalAction.ORDER_CREATE
            try {
                // Reuse or replace active unlocked draft order instead of orphaning duplicate orders on Master.
                val existingDraft = mutableState.value.activeDraftOrder
                if (existingDraft != null) {
                    val sameMeta = existingDraft.channel == channelCode && existingDraft.activity == activityCode
                    if (sameMeta && existingDraft.cartSignature == cartSignature) {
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
                            updateState { it.copy(phase = RegisterPhase.Building) }
                            return@launch
                        }
                        updateState { it.copy(activeDraftOrder = null) }
                    } else if (existingRead is LocalReadResult.Available) {
                        val replaceForm = existingRead.page.forms.firstOrNull { it.action == LocalAction.ORDER_REPLACE }
                        val replaceScalars = replaceForm?.fields?.filterIsInstance<LocalFormField.Scalar>().orEmpty()
                        val supportsChannelSwitch = sameMeta || (
                            replaceForm != null &&
                                (existingDraft.channel == channelCode || replaceScalars.any { it.field == LocalField.CHANNEL }) &&
                                (existingDraft.activity == activityCode || replaceScalars.any { it.field == LocalField.ACTIVITY })
                            )
                        if (replaceForm != null && supportsChannelSwitch) {
                            stagedAction = LocalAction.ORDER_REPLACE
                            val replaceValues = replaceScalars.mapNotNull { f ->
                                when (f.field) {
                                    LocalField.CHANNEL -> LocalScalarInput(f.field, LocalScalarValue.Choice(channelCode))
                                    LocalField.ACTIVITY -> LocalScalarInput(f.field, LocalScalarValue.Choice(activityCode))
                                    else -> f.initialValue?.let { LocalScalarInput(f.field, it) }
                                }
                            }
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
                                    inFlightOperation = InFlightRegisterOperation(
                                        operationId = stagedOpId,
                                        action = LocalAction.ORDER_REPLACE,
                                        preferredMethod = initialMethod,
                                        draftCartSignature = cartSignature,
                                        draftChannel = channelCode,
                                        draftActivity = activityCode,
                                    )
                                    when (val submitted = session.workflows.submit(stagedOpId)) {
                                        is LocalOperationResult.Recorded -> {
                                            val ackProblem = acknowledgeRecordedWithRetry(
                                                session,
                                                submitted.operationId,
                                                "ORDER_REPLACE",
                                            )
                                            if (ackProblem != null) {
                                                updateState {
                                                    it.copy(
                                                        phase = RegisterPhase.NeedsRecovery(
                                                            operationId = submitted.operationId,
                                                            action = LocalAction.ORDER_REPLACE,
                                                            preferredMethod = initialMethod,
                                                            reason = posLocalTextWithLocalizedArg(
                                                                Res.string.pos_register_ack_unresolved_en,
                                                                Res.string.pos_register_ack_unresolved_ar,
                                                                localizedProblemText(ackProblem),
                                                            ),
                                                            draftCartSignature = cartSignature,
                                                            draftChannel = channelCode,
                                                            draftActivity = activityCode,
                                                        ),
                                                    )
                                                }
                                                return@launch
                                            }
                                            if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                                updateState { it.copy(errorBanner = submitted.message, phase = RegisterPhase.Building) }
                                                return@launch
                                            }
                                            updateState {
                                                it.copy(
                                                    activeDraftOrder = ActiveDraftOrder(
                                                        existingDraft.orderId,
                                                        cartSignature,
                                                        channelCode,
                                                        activityCode,
                                                    ),
                                                )
                                            }
                                            readOrderAndEnterPayment(session, existingDraft.orderId, initialMethod)
                                            return@launch
                                        }
                                        is LocalOperationResult.Pending -> {
                                            updateState {
                                                it.copy(
                                                    phase = RegisterPhase.NeedsRecovery(
                                                        operationId = submitted.operation.operationId,
                                                        action = LocalAction.ORDER_REPLACE,
                                                        preferredMethod = initialMethod,
                                                        reason = posLocalText(
                                                            Res.string.pos_register_order_update_requires_supervisor_app_en,
                                                            Res.string.pos_register_order_update_requires_supervisor_app_ar,
                                                        ),
                                                        draftCartSignature = cartSignature,
                                                        draftChannel = channelCode,
                                                        draftActivity = activityCode,
                                                    ),
                                                )
                                            }
                                            return@launch
                                        }
                                        is LocalOperationResult.Unresolved -> {
                                            handleSessionProblem(session, submitted.problem)
                                            updateState {
                                                it.copy(
                                                    phase = RegisterPhase.NeedsRecovery(
                                                        operationId = submitted.operationId,
                                                        action = LocalAction.ORDER_REPLACE,
                                                        preferredMethod = initialMethod,
                                                        reason = posLocalTextWithLocalizedArg(
                                                            Res.string.pos_register_order_update_outcome_is_unresolved_c_en,
                                                            Res.string.pos_register_order_update_outcome_is_unresolved_c_ar,
                                                            localizedProblemText(submitted.problem),
                                                        ),
                                                        draftCartSignature = cartSignature,
                                                        draftChannel = channelCode,
                                                        draftActivity = activityCode,
                                                    ),
                                                )
                                            }
                                            return@launch
                                        }
                                    }
                                }
                                is LocalStageResult.NotStaged -> {
                                    handleSessionProblem(session, staged.problem)
                                    updateState {
                                        it.copy(
                                            errorBanner = posLocalTextWithLocalizedArg(
                                                Res.string.pos_register_could_not_update_order_verify_stock_en,
                                                Res.string.pos_register_could_not_update_order_verify_stock_ar,
                                                localizedProblemText(staged.problem),
                                            ),
                                            phase = RegisterPhase.Building,
                                        )
                                    }
                                    return@launch
                                }
                                is LocalStageResult.Uncertain -> {
                                    staged.accessProblem?.let { handleSessionProblem(session, it) }
                                    updateState {
                                        it.copy(
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = staged.operationId,
                                                action = LocalAction.ORDER_REPLACE,
                                                preferredMethod = initialMethod,
                                                reason = posLocalTextWithLocalizedArg(
                                                    Res.string.pos_register_order_update_save_status_is_uncertai_en,
                                                    Res.string.pos_register_order_update_save_status_is_uncertai_ar,
                                                    localizedProblemText(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN),
                                                ),
                                                draftCartSignature = cartSignature,
                                                draftChannel = channelCode,
                                                draftActivity = activityCode,
                                            ),
                                        )
                                    }
                                    return@launch
                                }
                            }
                        } else if (!sameMeta) {
                            // Channel/activity changed and ORDER_REPLACE does not mutate channel/activity:
                            // cancel the existing draft order before creating a new one so it is never orphaned.
                            val cancelled = tryCancelDraftOrder(session, existingDraft.orderId)
                            if (cancelled) {
                                updateState { it.copy(activeDraftOrder = null) }
                            } else {
                                updateState {
                                    it.copy(
                                        selectedChannel = existingDraft.channel,
                                        selectedActivity = existingDraft.activity,
                                        errorBanner = posLocalText(
                                            Res.string.pos_register_channel_switch_active_draft_en,
                                            Res.string.pos_register_channel_switch_active_draft_ar,
                                        ),
                                        phase = RegisterPhase.Building,
                                    )
                                }
                                return@launch
                            }
                        } else {
                            updateState { it.copy(activeDraftOrder = null) }
                        }
                    }
                }

                val orderId = DomainId.random()
                stagedAction = LocalAction.ORDER_CREATE
                val createIntent = LocalCommandIntent(
                    operationId = OperationId.random(),
                    action = LocalAction.ORDER_CREATE,
                    formVersion = orderCreateForm.version,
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
                        inFlightOperation = InFlightRegisterOperation(
                            operationId = stagedOpId,
                            action = LocalAction.ORDER_CREATE,
                            preferredMethod = initialMethod,
                            draftCartSignature = cartSignature,
                            draftChannel = channelCode,
                            draftActivity = activityCode,
                        )
                        when (val submitted = session.workflows.submit(stagedOpId)) {
                            is LocalOperationResult.Recorded -> {
                                val ackProblem = acknowledgeRecordedWithRetry(
                                    session,
                                    submitted.operationId,
                                    "ORDER_CREATE",
                                )
                                if (ackProblem != null) {
                                    updateState {
                                        it.copy(
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = submitted.operationId,
                                                action = LocalAction.ORDER_CREATE,
                                                preferredMethod = initialMethod,
                                                reason = posLocalTextWithLocalizedArg(
                                                    Res.string.pos_register_ack_unresolved_en,
                                                    Res.string.pos_register_ack_unresolved_ar,
                                                    localizedProblemText(ackProblem),
                                                ),
                                                draftCartSignature = cartSignature,
                                                draftChannel = channelCode,
                                                draftActivity = activityCode,
                                            ),
                                        )
                                    }
                                    return@launch
                                }
                                if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                    updateState { it.copy(errorBanner = submitted.message, phase = RegisterPhase.Building) }
                                    return@launch
                                }
                                val createdOrderId = submitted.result?.reference?.id ?: orderId
                                updateState {
                                    it.copy(
                                        activeDraftOrder = ActiveDraftOrder(
                                            createdOrderId,
                                            cartSignature,
                                            channelCode,
                                            activityCode,
                                        ),
                                    )
                                }
                                readOrderAndEnterPayment(session, createdOrderId, initialMethod)
                            }
                            is LocalOperationResult.Pending -> {
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operation.operationId,
                                            action = LocalAction.ORDER_CREATE,
                                            preferredMethod = initialMethod,
                                            reason = posLocalText(
                                                Res.string.pos_register_order_requires_supervisor_approval_o_en,
                                                Res.string.pos_register_order_requires_supervisor_approval_o_ar,
                                            ),
                                            draftCartSignature = cartSignature,
                                            draftChannel = channelCode,
                                            draftActivity = activityCode,
                                        ),
                                    )
                                }
                            }
                            is LocalOperationResult.Unresolved -> {
                                handleSessionProblem(session, submitted.problem)
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operationId,
                                            action = LocalAction.ORDER_CREATE,
                                            preferredMethod = initialMethod,
                                            reason = posLocalTextWithLocalizedArg(
                                                Res.string.pos_register_order_outcome_is_unresolved_check_th_en,
                                                Res.string.pos_register_order_outcome_is_unresolved_check_th_ar,
                                                localizedProblemText(submitted.problem),
                                            ),
                                            draftCartSignature = cartSignature,
                                            draftChannel = channelCode,
                                            draftActivity = activityCode,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        handleSessionProblem(session, staged.problem)
                        updateState {
                            it.copy(
                                errorBanner = posLocalTextWithLocalizedArg(
                                    Res.string.pos_register_could_not_prepare_order_verify_stock_en,
                                    Res.string.pos_register_could_not_prepare_order_verify_stock_ar,
                                    localizedProblemText(staged.problem),
                                ),
                                phase = RegisterPhase.Building,
                            )
                        }
                    }
                    is LocalStageResult.Uncertain -> {
                        staged.accessProblem?.let { handleSessionProblem(session, it) }
                        updateState {
                            it.copy(
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = staged.operationId,
                                    action = LocalAction.ORDER_CREATE,
                                    preferredMethod = initialMethod,
                                    reason = posLocalTextWithLocalizedArg(
                                        Res.string.pos_register_order_save_status_is_uncertain_inspe_en,
                                        Res.string.pos_register_order_save_status_is_uncertain_inspe_ar,
                                        localizedProblemText(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN),
                                    ),
                                    draftCartSignature = cartSignature,
                                    draftChannel = channelCode,
                                    draftActivity = activityCode,
                                ),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val retained = stagedOpId
                if (retained != null) {
                    updateState {
                        it.copy(
                            phase = RegisterPhase.NeedsRecovery(
                                operationId = retained,
                                action = stagedAction,
                                preferredMethod = initialMethod,
                                reason = posLocalText(
                                    Res.string.pos_register_connection_interrupted_after_staging_en,
                                    Res.string.pos_register_connection_interrupted_after_staging_ar,
                                ),
                                draftCartSignature = cartSignature,
                                draftChannel = channelCode,
                                draftActivity = activityCode,
                            ),
                        )
                    }
                } else {
                    updateState {
                        it.copy(
                            errorBanner = posLocalText(
                                Res.string.pos_register_unable_to_reach_the_local_master_en,
                                Res.string.pos_register_unable_to_reach_the_local_master_ar,
                            ),
                            phase = RegisterPhase.Building,
                        )
                    }
                }
            } finally {
                inFlightOperation = null
                updateState { it.copy(mutationInFlight = false) }
            }
        }
    }

    private suspend fun tryCancelDraftOrder(session: BranchUiSession, orderId: DomainId): Boolean {
        val read = session.workflows.read(
            LocalWorkflowQuery(
                workflow = LocalWorkflow.ORDERS,
                reference = LocalRecordReference(LocalRecordKind.ORDER, orderId),
            ),
        )
        if (read !is LocalReadResult.Available) {
            if (read is LocalReadResult.Unavailable) handleSessionProblem(session, read.problem)
            return false
        }
        val cancelForm = read.page.forms.firstOrNull { it.action == LocalAction.ORDER_CANCEL } ?: return false
        val cancelValues = cancelForm.fields
            .filterIsInstance<LocalFormField.Scalar>()
            .mapNotNull { f -> f.initialValue?.let { LocalScalarInput(f.field, it) } }
        val cancelIntent = LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.ORDER_CANCEL,
            formVersion = cancelForm.version,
            reference = LocalRecordReference(LocalRecordKind.ORDER, orderId),
            values = cancelValues,
        )
        val staged = session.workflows.stage(cancelIntent) as? LocalStageResult.Staged ?: return false
        val submitted = session.workflows.submit(staged.operation.operationId)
        if (submitted is LocalOperationResult.Recorded) {
            val ackProblem = acknowledgeRecordedWithRetry(
                session,
                submitted.operationId,
                "ORDER_CANCEL",
            )
            if (ackProblem != null) {
                updateState {
                    it.copy(
                        phase = RegisterPhase.NeedsRecovery(
                            operationId = submitted.operationId,
                            action = LocalAction.ORDER_CANCEL,
                            reason = posLocalTextWithLocalizedArg(
                                Res.string.pos_register_ack_unresolved_en,
                                Res.string.pos_register_ack_unresolved_ar,
                                localizedProblemText(ackProblem),
                            ),
                        ),
                    )
                }
                return false
            }
            return submitted.decision == LocalRecordedDecision.APPLIED
        }
        return false
    }

    fun commitAtomicCheckout(
        token: NavigationToken,
        confirm: RegisterPhase.ConfirmPayment,
        methodCode: String,
        tenderedMinor: Long,
        selectedTenderId: String?,
        terminal: String,
        externalRef: String,
        language: AppLanguage,
    ) {
        val snap = mutableState.value
        if (closed || snap.phase !is RegisterPhase.ConfirmPayment || snap.mutationInFlight) return
        val session = requireActiveSession(token) ?: return
        val effectiveMethod = if (!confirm.requiresPayment || confirm.payableMinor == 0L) "NONE" else methodCode
        val scalars = confirm.atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
        val values = mutableListOf<LocalScalarInput>()
        val nowIso = UtcInstant(clock.now()).canonicalString()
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
        val cartSnapshot = snap.cart.toList()
        updateState { it.copy(mutationInFlight = true, phase = RegisterPhase.Committing, errorBanner = null) }

        activeJob = scope.launch {
            var stagedOpId: OperationId? = null
            try {
                when (val staged = session.workflows.stage(intent)) {
                    is LocalStageResult.Staged -> {
                        stagedOpId = staged.operation.operationId
                        inFlightOperation = InFlightRegisterOperation(
                            operationId = stagedOpId,
                            action = LocalAction.SALE_FINALIZE,
                            preferredMethod = effectiveMethod,
                            stagedCartSnapshot = cartSnapshot,
                            stagedConfirm = confirm,
                            stagedTenderedMinor = tenderedMinor,
                            stagedLanguage = language,
                        )
                        when (val submitted = session.workflows.submit(stagedOpId)) {
                            is LocalOperationResult.Recorded -> {
                                val ackProblem = acknowledgeRecordedWithRetry(
                                    session,
                                    submitted.operationId,
                                    "SALE_FINALIZE",
                                )
                                if (ackProblem != null) {
                                    updateState {
                                        it.copy(
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = submitted.operationId,
                                                action = LocalAction.SALE_FINALIZE,
                                                preferredMethod = effectiveMethod,
                                                reason = posLocalTextWithLocalizedArg(
                                                    Res.string.pos_register_ack_unresolved_en,
                                                    Res.string.pos_register_ack_unresolved_ar,
                                                    localizedProblemText(ackProblem),
                                                ),
                                                stagedCartSnapshot = cartSnapshot,
                                                stagedConfirm = confirm,
                                                stagedTenderedMinor = tenderedMinor,
                                                stagedLanguage = language,
                                            ),
                                        )
                                    }
                                    return@launch
                                }
                                if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                    val isRevisionConflict =
                                        submitted.message.english.contains("revision", ignoreCase = true) ||
                                            submitted.message.english.contains("conflict", ignoreCase = true) ||
                                            submitted.message.english.contains("stale", ignoreCase = true) ||
                                            submitted.message.english.contains("changed", ignoreCase = true)
                                    if (isRevisionConflict) {
                                        readOrderAndEnterPayment(
                                            session = session,
                                            targetOrderId = confirm.orderId,
                                            preferredMethod = effectiveMethod,
                                            preservedErrorBanner = submitted.message,
                                        )
                                    } else {
                                        updateState { it.copy(errorBanner = submitted.message, phase = confirm) }
                                    }
                                    return@launch
                                }
                                val receiptSummary = buildReceiptSummary(
                                    confirm = confirm,
                                    cartSnapshot = cartSnapshot,
                                    effectiveMethod = effectiveMethod,
                                    tenderedMinor = tenderedMinor,
                                    committedSaleId = submitted.result?.reference?.id ?: saleIdFromForm,
                                    nowIso = nowIso,
                                    language = language,
                                )
                                enterCompletedAndDispatchReceipt(receiptSummary)
                            }
                            is LocalOperationResult.Pending -> {
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operation.operationId,
                                            action = LocalAction.SALE_FINALIZE,
                                            preferredMethod = effectiveMethod,
                                            reason = posLocalText(
                                                Res.string.pos_register_checkout_requires_supervisor_approva_en,
                                                Res.string.pos_register_checkout_requires_supervisor_approva_ar,
                                            ),
                                            stagedCartSnapshot = cartSnapshot,
                                            stagedConfirm = confirm,
                                            stagedTenderedMinor = tenderedMinor,
                                            stagedLanguage = language,
                                        ),
                                    )
                                }
                            }
                            is LocalOperationResult.Unresolved -> {
                                handleSessionProblem(session, submitted.problem)
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operationId,
                                            action = LocalAction.SALE_FINALIZE,
                                            preferredMethod = effectiveMethod,
                                            reason = posLocalTextWithLocalizedArg(
                                                Res.string.pos_register_checkout_outcome_is_unresolved_do_no_en,
                                                Res.string.pos_register_checkout_outcome_is_unresolved_do_no_ar,
                                                localizedProblemText(submitted.problem),
                                            ),
                                            stagedCartSnapshot = cartSnapshot,
                                            stagedConfirm = confirm,
                                            stagedTenderedMinor = tenderedMinor,
                                            stagedLanguage = language,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        handleSessionProblem(session, staged.problem)
                        updateState {
                            it.copy(
                                errorBanner = posLocalTextWithLocalizedArg(
                                    Res.string.pos_register_payment_could_not_be_staged_verify_c_en,
                                    Res.string.pos_register_payment_could_not_be_staged_verify_c_ar,
                                    localizedProblemText(staged.problem),
                                ),
                                phase = confirm,
                            )
                        }
                    }
                    is LocalStageResult.Uncertain -> {
                        staged.accessProblem?.let { handleSessionProblem(session, it) }
                        updateState {
                            it.copy(
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = staged.operationId,
                                    action = LocalAction.SALE_FINALIZE,
                                    preferredMethod = effectiveMethod,
                                    reason = posLocalTextWithLocalizedArg(
                                        Res.string.pos_register_payment_save_status_is_uncertain_che_en,
                                        Res.string.pos_register_payment_save_status_is_uncertain_che_ar,
                                        localizedProblemText(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN),
                                    ),
                                    stagedCartSnapshot = cartSnapshot,
                                    stagedConfirm = confirm,
                                    stagedTenderedMinor = tenderedMinor,
                                    stagedLanguage = language,
                                ),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val retained = stagedOpId
                if (retained != null) {
                    updateState {
                        it.copy(
                            phase = RegisterPhase.NeedsRecovery(
                                operationId = retained,
                                action = LocalAction.SALE_FINALIZE,
                                preferredMethod = effectiveMethod,
                                reason = posLocalText(
                                    Res.string.pos_register_connection_interrupted_after_staging_ef54a7_en,
                                    Res.string.pos_register_connection_interrupted_after_staging_ef54a7_ar,
                                ),
                                stagedCartSnapshot = cartSnapshot,
                                stagedConfirm = confirm,
                                stagedTenderedMinor = tenderedMinor,
                                stagedLanguage = language,
                            ),
                        )
                    }
                } else {
                    updateState {
                        it.copy(
                            errorBanner = posLocalText(
                                Res.string.pos_register_unable_to_complete_checkout_on_maste_en,
                                Res.string.pos_register_unable_to_complete_checkout_on_maste_ar,
                            ),
                            phase = confirm,
                        )
                    }
                }
            } finally {
                inFlightOperation = null
                updateState { it.copy(mutationInFlight = false) }
            }
        }
    }

    private fun enterCompletedAndDispatchReceipt(receiptSummary: LocalSaleReceiptSummary) {
        // Master commit is complete: release mutationInFlight immediately so a
        // slow or unreachable receipt printer NEVER blocks the next customer.
        updateState {
            it.copy(
                mutationInFlight = false,
                printInFlight = true,
                activeDraftOrder = null,
                cart = emptyList(),
                compactTicketOpen = false,
                phase = RegisterPhase.Completed(
                    receipt = receiptSummary,
                    reprintCount = 0,
                    hardwareStatus = null,
                    hardwareBusy = true,
                ),
            )
        }
        printJob?.cancel()
        lateinit var launched: Job
        launched = scope.launch(start = CoroutineStart.LAZY) {
            var hwStatus: LocalReceiptDispatchStatus? = null
            try {
                hwStatus = withContext(Dispatchers.Default) {
                    LocalSaleReceiptPrinter.dispatchSaleReceipt(
                        gateway = runtime.dependencies.peripherals,
                        summary = receiptSummary,
                        isReprint = false,
                        reprintSequence = 0,
                    )
                }
            } finally {
                val isLatest = printJob === launched
                if (isLatest) {
                    printJob = null
                }
                val otherPrintActive = reprintJob?.isActive == true
                updateState { current ->
                    val currentPhase = current.phase
                    val updatedPhase = if (currentPhase is RegisterPhase.Completed && currentPhase.receipt == receiptSummary) {
                        currentPhase.copy(hardwareStatus = hwStatus ?: currentPhase.hardwareStatus, hardwareBusy = false)
                    } else {
                        currentPhase
                    }
                    current.copy(
                        printInFlight = if (isLatest) otherPrintActive else current.printInFlight,
                        phase = updatedPhase,
                    )
                }
            }
        }
        printJob = launched
        launched.start()
    }

    private fun buildReceiptSummary(
        confirm: RegisterPhase.ConfirmPayment,
        cartSnapshot: List<RegisterCartItem>,
        effectiveMethod: String,
        tenderedMinor: Long,
        committedSaleId: DomainId?,
        nowIso: String,
        language: AppLanguage,
    ): LocalSaleReceiptSummary {
        val display = runtime.presentation.value.display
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
        } else {
            null
        }
        return LocalSaleReceiptSummary(
            saleId = committedSaleId,
            orderId = confirm.orderId,
            receiptNumber = LocalSaleReceiptPrinter.shortReceiptNumber(committedSaleId, confirm.orderId),
            branchNameEn = display?.branchName ?: "Ukkera POS",
            cashierName = display?.actorName ?: "Cashier",
            timestampUtc = nowIso,
            lines = receiptLines,
            subtotalText = orderSubtotal,
            taxText = orderTax,
            totalText = totalText,
            paymentMethodCode = effectiveMethod,
            paidText = paidText,
            changeText = changeText,
        )
    }

    fun reprintCompletedReceipt(completed: RegisterPhase.Completed) {
        if (closed || completed.hardwareBusy || reprintJob?.isActive == true) return
        val nextSeq = completed.reprintCount + 1
        updateState {
            it.copy(
                printInFlight = true,
                phase = completed.copy(hardwareBusy = true),
            )
        }
        lateinit var launched: Job
        launched = scope.launch(start = CoroutineStart.LAZY) {
            var status: LocalReceiptDispatchStatus? = null
            try {
                status = withContext(Dispatchers.Default) {
                    LocalSaleReceiptPrinter.dispatchSaleReceipt(
                        gateway = runtime.dependencies.peripherals,
                        summary = completed.receipt,
                        isReprint = true,
                        reprintSequence = nextSeq,
                    )
                }
            } finally {
                val isLatest = reprintJob === launched
                if (isLatest) {
                    reprintJob = null
                }
                val otherPrintActive = printJob?.isActive == true
                val dispatched = status
                updateState { current ->
                    val currentPhase = current.phase
                    val updatedPhase = if (currentPhase is RegisterPhase.Completed && currentPhase.receipt == completed.receipt) {
                        val updatedCount = if (dispatched is LocalReceiptDispatchStatus.Dispatched) nextSeq else currentPhase.reprintCount
                        currentPhase.copy(
                            reprintCount = updatedCount,
                            hardwareStatus = dispatched ?: currentPhase.hardwareStatus,
                            hardwareBusy = false,
                        )
                    } else {
                        currentPhase
                    }
                    current.copy(
                        printInFlight = if (isLatest) otherPrintActive else current.printInFlight,
                        phase = updatedPhase,
                    )
                }
            }
        }
        reprintJob = launched
        launched.start()
    }

    fun checkRecoveryOutcome(
        token: NavigationToken,
        recovery: RegisterPhase.NeedsRecovery,
        onOpenAdvanced: () -> Unit,
    ) {
        if (closed || recovery.checking || mutableState.value.mutationInFlight) return
        val session = requireActiveSession(token) ?: return
        updateState { it.copy(mutationInFlight = true, phase = recovery.copy(checking = true)) }
        activeJob = scope.launch {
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
                        val ackProblem = acknowledgeRecordedWithRetry(
                            session,
                            looked.operationId,
                            "RECOVERY_LOOKUP",
                        )
                        if (ackProblem != null) {
                            updateState {
                                it.copy(
                                    phase = recovery.copy(
                                        checking = false,
                                        reason = posLocalTextWithLocalizedArg(
                                            Res.string.pos_register_ack_unresolved_en,
                                            Res.string.pos_register_ack_unresolved_ar,
                                            localizedProblemText(ackProblem),
                                        ),
                                    ),
                                )
                            }
                            return@launch
                        }
                        val effectiveAction = looked.originalAction ?: recovery.action
                        if (looked.decision == LocalRecordedDecision.APPLIED &&
                            effectiveAction == LocalAction.SALE_FINALIZE &&
                            looked.result?.reference?.kind == LocalRecordKind.SALE
                        ) {
                            val summary = if (recovery.stagedConfirm != null && recovery.stagedCartSnapshot.isNotEmpty()) {
                                buildReceiptSummary(
                                    confirm = recovery.stagedConfirm,
                                    cartSnapshot = recovery.stagedCartSnapshot,
                                    effectiveMethod = recovery.preferredMethod,
                                    tenderedMinor = recovery.stagedTenderedMinor ?: recovery.stagedConfirm.payableMinor,
                                    committedSaleId = looked.result.reference.id,
                                    nowIso = UtcInstant(clock.now()).canonicalString(),
                                    language = recovery.stagedLanguage,
                                )
                            } else {
                                val display = runtime.presentation.value.display
                                val fallbackLines = recovery.stagedCartSnapshot.map { item ->
                                    val extended = computeExtendedLineMinorFromUnitPrice(item.quantity, item.unitPrice)
                                    LocalReceiptLineItem(
                                        nameEn = item.title.english,
                                        nameAr = item.title.arabic.takeIf { it != item.title.english },
                                        quantityText = item.quantity,
                                        amountText = extended?.let { "${formatEgpMinorCanonical(it)} EGP" }.orEmpty(),
                                    )
                                }
                                val paidText = if (recovery.preferredMethod == "CASH" && recovery.stagedTenderedMinor != null) {
                                    "${formatEgpMinorCanonical(recovery.stagedTenderedMinor)} EGP"
                                } else null
                                LocalSaleReceiptPrinter.buildReceiptSummaryFromRecord(
                                    record = looked.result,
                                    branchName = display?.branchName,
                                    cashierName = display?.actorName,
                                    fallbackLines = fallbackLines,
                                    paymentMethodCode = recovery.preferredMethod,
                                    paidText = paidText,
                                )
                            }
                            enterCompletedAndDispatchReceipt(summary)
                        } else if (looked.decision == LocalRecordedDecision.APPLIED &&
                            effectiveAction in setOf(LocalAction.ORDER_CREATE, LocalAction.ORDER_REPLACE)
                        ) {
                            val recoveredOrderId = looked.result?.reference?.id
                            if (recoveredOrderId != null) {
                                updateState { current ->
                                    val signature = recovery.draftCartSignature.ifEmpty {
                                        current.cart.mapNotNull { item ->
                                            parseCanonicalPositiveDecimal(item.quantity)?.let { item.skuRef.id to it }
                                        }
                                    }
                                    val ch = recovery.draftChannel ?: current.selectedChannel.ifBlank { "COUNTER" }
                                    val act = recovery.draftActivity ?: current.selectedActivity ?: "RETAIL"
                                    current.copy(
                                        activeDraftOrder = ActiveDraftOrder(
                                            orderId = recoveredOrderId,
                                            cartSignature = signature,
                                            channel = ch,
                                            activity = act,
                                        ),
                                    )
                                }
                                readOrderAndEnterPayment(session, recoveredOrderId, recovery.preferredMethod)
                            } else {
                                updateState { it.copy(phase = recovery.copy(checking = false)) }
                                openAdvancedWithRecovery(token, recovery.operationId, onOpenAdvanced)
                            }
                        } else if (looked.decision != LocalRecordedDecision.APPLIED) {
                            updateState { it.copy(errorBanner = looked.message, phase = RegisterPhase.Building) }
                        } else {
                            updateState { it.copy(phase = recovery.copy(checking = false)) }
                            openAdvancedWithRecovery(token, recovery.operationId, onOpenAdvanced)
                        }
                    }
                    is LocalOperationResult.Unresolved -> {
                        handleSessionProblem(session, looked.problem)
                        updateState { it.copy(phase = recovery.copy(checking = false)) }
                        openAdvancedWithRecovery(token, recovery.operationId, onOpenAdvanced)
                    }
                    else -> {
                        updateState { it.copy(phase = recovery.copy(checking = false)) }
                        openAdvancedWithRecovery(token, recovery.operationId, onOpenAdvanced)
                    }
                }
            } finally {
                updateState { it.copy(mutationInFlight = false) }
            }
        }
    }
}
