package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posLocalText
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalDelegatedEmployeeCreationV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class GlobalPendingQueue { WORKFLOW, ADMINISTRATION, EMPLOYEE_CREATION }

enum class GlobalPendingPhase { STAGED, DISPATCH_UNRESOLVED, RECORDED_UNACKNOWLEDGED }

data class GlobalPendingItem(
    val id: String,
    val queue: GlobalPendingQueue,
    val operationId: OperationId? = null,
    val requestId: DomainId? = null,
    val originArea: AppArea,
    val action: LocalAction? = null,
    val phase: GlobalPendingPhase,
    val recordedDecision: LocalRecordedDecision? = null,
    val label: LocalText,
    val summary: List<LocalRecordValue> = emptyList(),
    val submitAllowed: Boolean = false,
    val requiresApproval: Boolean = false,
    val isPhysicalAction: Boolean = false,
    val canOneClickSubmit: Boolean = false,
    val canOneClickConfirm: Boolean = false,
    val canCheckStatus: Boolean = false,
)

data class GlobalPendingState(
    val items: List<GlobalPendingItem> = emptyList(),
    val loading: Boolean = false,
    val busyItemId: String? = null,
    val feedback: LocalText? = null,
    val feedbackError: Boolean = false,
    val hasMoreWorkflowItems: Boolean = false,
    val version: Long = 0L,
) {
    val totalCount: Int get() = items.size
    val hasPending: Boolean get() = items.isNotEmpty()
    val unresolvedCount: Int get() = items.count { it.phase == GlobalPendingPhase.DISPATCH_UNRESOLVED }
    val recordedCount: Int get() = items.count { it.phase == GlobalPendingPhase.RECORDED_UNACKNOWLEDGED }
    val stagedCount: Int get() = items.count { it.phase == GlobalPendingPhase.STAGED }
}

/**
 * Session-scoped aggregator for all 3 local client pending queues:
 * 1. Queue 1 (`session.workflows.pending()`): business workflows & setup closure
 * 2. Queue 2 (`session.administration.pending()`): staff & device administration
 * 3. Queue 3 (`session.administration.employeeCreation.pending()`): delegated employee creation
 *
 * Owned by [UkkeraRuntime] (never per-Nav3-entry) so pending operations are visible and
 * resolvable from any screen while strictly fenced to the active authenticated branch session.
 * Never calls any pending read when the user has zero operational areas (`AppArea.SESSION`).
 */
internal class GlobalPendingOperationsCoordinator(
    private val scope: CoroutineScope,
    private val activeSession: () -> BranchUiSession?,
    private val isOperationalSession: () -> Boolean,
    private val onSessionMutated: () -> Unit,
    private val onNavigateToOrigin: (AppArea, AppRoute?, NavigationToken) -> Unit,
    private val onBranchDataMutated: () -> Unit = {},
) {
    private val mutableState = MutableStateFlow(GlobalPendingState())
    val state: StateFlow<GlobalPendingState> = mutableState.asStateFlow()

    private val mutableDrawerOpen = MutableStateFlow(false)
    val drawerOpen: StateFlow<Boolean> = mutableDrawerOpen.asStateFlow()

    private var refreshJob: Job? = null
    private var actionJob: Job? = null
    private var sessionEpoch: Long = 0L
    private var retainedEmployeeCreation: LocalDelegatedEmployeeCreationV1? = null

    fun reset() {
        sessionEpoch++
        refreshJob?.cancel()
        refreshJob = null
        actionJob?.cancel()
        actionJob = null
        retainedEmployeeCreation = null
        mutableDrawerOpen.value = false
        mutableState.value = GlobalPendingState()
    }

    fun openDrawer() {
        if (!isOperationalSession()) return
        mutableDrawerOpen.value = true
        mutableState.update { it.copy(feedback = null, feedbackError = false) }
        refreshAll()
    }

    fun closeDrawer() {
        mutableDrawerOpen.value = false
        mutableState.update { it.copy(feedback = null, feedbackError = false) }
    }

    fun clearFeedback() {
        mutableState.update { it.copy(feedback = null, feedbackError = false) }
    }

    fun refreshAll(): Job? {
        val session = activeSession() ?: return null
        if (!isOperationalSession()) return null
        val epoch = sessionEpoch
        val attachment = session.attachmentKey
        refreshJob?.cancel()
        val job = scope.launch {
            mutableState.update { it.copy(loading = true) }
            try {
                if (!stillValid(session, epoch, attachment)) return@launch
                val items = mutableListOf<GlobalPendingItem>()
                var hasMore = false
                var creationOriginal: LocalDelegatedEmployeeCreationV1? = null
                val allowedAreas = session.display.allowedAreas

                // Queue 1: Business workflows & setup closure
                when (val wf = safePendingCall { session.workflows.pending(cursor = null) }) {
                    is LocalPendingResult.Available -> {
                        hasMore = wf.nextCursor != null
                        wf.operations.forEach { op ->
                            items += mapWorkflowPending(op, allowedAreas)
                        }
                    }
                    is LocalPendingResult.Unavailable, null -> Unit
                }
                if (!stillValid(session, epoch, attachment)) return@launch

                // Queue 2: Staff & device administration
                if (session.administration.configured) {
                    when (val admin = safePendingCall { session.administration.pending() }) {
                        is LocalAdministrationPendingResult.Available -> {
                            admin.operation?.let { op ->
                                items += mapAdminPending(op, allowedAreas)
                            }
                        }
                        is LocalAdministrationPendingResult.Unavailable, null -> Unit
                    }
                }
                if (!stillValid(session, epoch, attachment)) return@launch

                // Queue 3: Delegated employee creation
                val creationGw = session.administration.employeeCreation
                if (creationGw.configured) {
                    when (val creation = safePendingCall { creationGw.pending() }) {
                        is LocalEmployeeCreationPendingResult.Available -> {
                            creation.operation?.let { op ->
                                creationOriginal = op.original
                                items += mapEmployeeCreationPending(op)
                            }
                        }
                        is LocalEmployeeCreationPendingResult.Unavailable, null -> Unit
                    }
                }
                if (!stillValid(session, epoch, attachment)) return@launch

                retainedEmployeeCreation = creationOriginal
                mutableState.update {
                    it.copy(
                        items = items,
                        loading = false,
                        hasMoreWorkflowItems = hasMore,
                        version = it.version + 1L,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                PosDiag.warn("ui.global_pending", "refresh_failed", error = failure)
                if (stillValid(session, epoch, attachment)) {
                    mutableState.update { it.copy(loading = false) }
                }
            }
        }
        refreshJob = job
        return job
    }

    /**
     * Submits a STAGED, non-physical Queue 1 operation and immediately auto-acknowledges it ONLY if
     * Master returns an applied terminal outcome, then refreshes the active screen.
     */
    fun submitAndClearWorkflowOp(operationId: OperationId) {
        val item = state.value.items.firstOrNull {
            it.queue == GlobalPendingQueue.WORKFLOW && it.operationId == operationId
        } ?: return
        if (!item.canOneClickSubmit) return
        runItemAction(item.id) { session ->
            val isSetupClosure = item.action in setupClosureActions
            if (isSetupClosure) {
                when (val result = session.setupClosure.resume(operationId)) {
                    is LocalSetupMutationResult.Recorded -> {
                        if (result.committed) {
                            when (session.setupClosure.acknowledgeRecorded(operationId)) {
                                is LocalAcknowledgementResult.Acknowledged -> {
                                    onBranchDataMutated()
                                    onSessionMutated()
                                    setFeedback(
                                        posLocalText(
                                            Res.string.pos_pending_feedback_submitted_cleared_en,
                                            Res.string.pos_pending_feedback_submitted_cleared_ar,
                                        ),
                                        error = false,
                                    )
                                }
                                is LocalAcknowledgementResult.Unresolved -> {
                                    onBranchDataMutated()
                                    setFeedback(
                                        posLocalText(
                                            Res.string.pos_pending_feedback_unavailable_en,
                                            Res.string.pos_pending_feedback_unavailable_ar,
                                        ),
                                        error = true,
                                    )
                                }
                            }
                        } else {
                            setFeedback(
                                posLocalText(
                                    Res.string.pos_w19_shared_pending_feedback_rejected_en,
                                    Res.string.pos_w19_shared_pending_feedback_rejected_ar,
                                ),
                                error = true,
                            )
                        }
                    }
                    is LocalSetupMutationResult.Pending -> setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_still_pending_en,
                            Res.string.pos_pending_feedback_still_pending_ar,
                        ),
                        error = false,
                    )
                    is LocalSetupMutationResult.NotStaged, is LocalSetupMutationResult.Unresolved -> setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_unavailable_en,
                            Res.string.pos_pending_feedback_unavailable_ar,
                        ),
                        error = true,
                    )
                }
            } else {
                when (val result = session.workflows.submit(operationId)) {
                    is LocalOperationResult.Recorded -> {
                        if (result.decision == LocalRecordedDecision.APPLIED) {
                            when (session.workflows.acknowledgeRecorded(operationId)) {
                                is LocalAcknowledgementResult.Acknowledged -> {
                                    onBranchDataMutated()
                                    onSessionMutated()
                                    setFeedback(
                                        posLocalText(
                                            Res.string.pos_pending_feedback_submitted_cleared_en,
                                            Res.string.pos_pending_feedback_submitted_cleared_ar,
                                        ),
                                        error = false,
                                    )
                                }
                                is LocalAcknowledgementResult.Unresolved -> {
                                    onBranchDataMutated()
                                    setFeedback(
                                        posLocalText(
                                            Res.string.pos_pending_feedback_unavailable_en,
                                            Res.string.pos_pending_feedback_unavailable_ar,
                                        ),
                                        error = true,
                                    )
                                }
                            }
                        } else if (result.decision == LocalRecordedDecision.REJECTED) {
                            val rejectionMessage = if (result.message.english.isNotBlank() || result.message.arabic.isNotBlank()) {
                                result.message
                            } else {
                                posLocalText(
                                    Res.string.pos_w19_shared_pending_feedback_rejected_en,
                                    Res.string.pos_w19_shared_pending_feedback_rejected_ar,
                                )
                            }
                            setFeedback(rejectionMessage, error = true)
                        } else {
                            setFeedback(
                                posLocalText(
                                    Res.string.pos_pending_feedback_status_recorded_en,
                                    Res.string.pos_pending_feedback_status_recorded_ar,
                                ),
                                error = false,
                            )
                        }
                    }
                    is LocalOperationResult.Pending -> setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_still_pending_en,
                            Res.string.pos_pending_feedback_still_pending_ar,
                        ),
                        error = false,
                    )
                    is LocalOperationResult.Unresolved -> setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_unavailable_en,
                            Res.string.pos_pending_feedback_unavailable_ar,
                        ),
                        error = true,
                    )
                }
            }
        }
    }

    /** 1-click confirm & clear for RECORDED_UNACKNOWLEDGED Queue 1 operations. */
    fun confirmAndClearWorkflowOp(operationId: OperationId) {
        val item = state.value.items.firstOrNull {
            it.queue == GlobalPendingQueue.WORKFLOW && it.operationId == operationId
        } ?: return
        if (!item.canOneClickConfirm) return
        runItemAction(item.id) { session ->
            val ack = if (item.action in setupClosureActions) {
                session.setupClosure.acknowledgeRecorded(operationId)
            } else {
                session.workflows.acknowledgeRecorded(operationId)
            }
            when (ack) {
                is LocalAcknowledgementResult.Acknowledged -> {
                    onBranchDataMutated()
                    onSessionMutated()
                    setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_cleared_en,
                            Res.string.pos_pending_feedback_cleared_ar,
                        ),
                        error = false,
                    )
                }
                is LocalAcknowledgementResult.Unresolved -> setFeedback(
                    posLocalText(
                        Res.string.pos_pending_feedback_unavailable_en,
                        Res.string.pos_pending_feedback_unavailable_ar,
                    ),
                    error = true,
                )
            }
        }
    }

    /** Looks up DISPATCH_UNRESOLVED Queue 1 outcome on Master without re-submitting. */
    fun checkWorkflowOpStatus(operationId: OperationId) {
        val item = state.value.items.firstOrNull {
            it.queue == GlobalPendingQueue.WORKFLOW && it.operationId == operationId
        } ?: return
        if (!item.canCheckStatus) return
        runItemAction(item.id) { session ->
            if (item.action in setupClosureActions) {
                when (val looked = session.setupClosure.lookup(operationId)) {
                    is LocalSetupMutationResult.Recorded -> {
                        if (looked.committed) {
                            onBranchDataMutated()
                            onSessionMutated()
                            setFeedback(
                                posLocalText(
                                    Res.string.pos_pending_feedback_status_recorded_en,
                                    Res.string.pos_pending_feedback_status_recorded_ar,
                                ),
                                error = false,
                            )
                        } else {
                            setFeedback(
                                posLocalText(
                                    Res.string.pos_w19_shared_pending_feedback_rejected_en,
                                    Res.string.pos_w19_shared_pending_feedback_rejected_ar,
                                ),
                                error = true,
                            )
                        }
                    }
                    is LocalSetupMutationResult.Pending -> setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_still_pending_en,
                            Res.string.pos_pending_feedback_still_pending_ar,
                        ),
                        error = false,
                    )
                    is LocalSetupMutationResult.NotStaged, is LocalSetupMutationResult.Unresolved -> setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_unavailable_en,
                            Res.string.pos_pending_feedback_unavailable_ar,
                        ),
                        error = true,
                    )
                }
            } else {
                when (val looked = session.workflows.lookup(operationId)) {
                    is LocalOperationResult.Recorded -> {
                        if (looked.decision == LocalRecordedDecision.APPLIED) {
                            onBranchDataMutated()
                        }
                        setFeedback(
                            posLocalText(
                                Res.string.pos_pending_feedback_status_recorded_en,
                                Res.string.pos_pending_feedback_status_recorded_ar,
                            ),
                            error = false,
                        )
                    }
                    is LocalOperationResult.Pending -> setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_still_pending_en,
                            Res.string.pos_pending_feedback_still_pending_ar,
                        ),
                        error = false,
                    )
                    is LocalOperationResult.Unresolved -> setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_unavailable_en,
                            Res.string.pos_pending_feedback_unavailable_ar,
                        ),
                        error = true,
                    )
                }
            }
        }
    }

    /** 1-click confirm & clear for terminal Queue 2 administration operations. */
    fun confirmAndClearAdminOp(requestId: DomainId) {
        val item = state.value.items.firstOrNull {
            it.queue == GlobalPendingQueue.ADMINISTRATION && it.requestId == requestId
        } ?: return
        if (!item.canOneClickConfirm) return
        runItemAction(item.id) { session ->
            val ok = session.administration.acknowledge(requestId)
            if (ok) {
                onBranchDataMutated()
                onSessionMutated()
                setFeedback(
                    posLocalText(
                        Res.string.pos_pending_feedback_cleared_en,
                        Res.string.pos_pending_feedback_cleared_ar,
                    ),
                    error = false,
                )
            } else {
                setFeedback(
                    posLocalText(
                        Res.string.pos_pending_feedback_unavailable_en,
                        Res.string.pos_pending_feedback_unavailable_ar,
                    ),
                    error = true,
                )
            }
        }
    }

    /** Looks up DISPATCHED Queue 2 administration operation status. */
    fun checkAdminOpStatus(requestId: DomainId) {
        val item = state.value.items.firstOrNull {
            it.queue == GlobalPendingQueue.ADMINISTRATION && it.requestId == requestId
        } ?: return
        if (!item.canCheckStatus) return
        runItemAction(item.id) { session ->
            when (val res = session.administration.lookup(requestId)) {
                is LocalAdministrationResult.Known -> {
                    if (res.operation.phase == LocalAdministrationPhase.APPLIED) {
                        onBranchDataMutated()
                    }
                    if (res.operation.terminal) {
                        setFeedback(
                            posLocalText(
                                Res.string.pos_pending_feedback_status_recorded_en,
                                Res.string.pos_pending_feedback_status_recorded_ar,
                            ),
                            error = false,
                        )
                    } else {
                        setFeedback(
                            posLocalText(
                                Res.string.pos_pending_feedback_still_pending_en,
                                Res.string.pos_pending_feedback_still_pending_ar,
                            ),
                            error = false,
                        )
                    }
                }
                is LocalAdministrationResult.Unresolved, is LocalAdministrationResult.NotPrepared -> setFeedback(
                    posLocalText(
                        Res.string.pos_pending_feedback_unavailable_en,
                        Res.string.pos_pending_feedback_unavailable_ar,
                    ),
                    error = true,
                )
            }
        }
    }

    /** 1-click confirm & clear for terminal Queue 3 employee creation operations. */
    fun confirmAndClearEmployeeCreationOp() {
        val original = retainedEmployeeCreation ?: return
        val item = state.value.items.firstOrNull {
            it.queue == GlobalPendingQueue.EMPLOYEE_CREATION && it.requestId == original.requestId
        } ?: return
        if (!item.canOneClickConfirm) return
        runItemAction(item.id) { session ->
            when (session.administration.employeeCreation.acknowledge(original)) {
                LocalEmployeeCreationControlResult.AcknowledgedTerminal,
                LocalEmployeeCreationControlResult.NoLocalOriginal,
                LocalEmployeeCreationControlResult.RemovedPrepared -> {
                    onBranchDataMutated()
                    onSessionMutated()
                    setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_cleared_en,
                            Res.string.pos_pending_feedback_cleared_ar,
                        ),
                        error = false,
                    )
                }
                else -> setFeedback(
                    posLocalText(
                        Res.string.pos_pending_feedback_unavailable_en,
                        Res.string.pos_pending_feedback_unavailable_ar,
                    ),
                    error = true,
                )
            }
        }
    }

    /** Looks up DISPATCHED Queue 3 employee creation status. */
    fun checkEmployeeCreationOpStatus() {
        val original = retainedEmployeeCreation ?: return
        val item = state.value.items.firstOrNull {
            it.queue == GlobalPendingQueue.EMPLOYEE_CREATION && it.requestId == original.requestId
        } ?: return
        if (!item.canCheckStatus) return
        runItemAction(item.id) { session ->
            when (val res = session.administration.employeeCreation.lookup(original)) {
                is LocalEmployeeCreationRecoveryResult.Known -> {
                    if (res.operation.phase == LocalEmployeeCreationPhase.APPLIED) {
                        onBranchDataMutated()
                    }
                    setFeedback(
                        posLocalText(
                            Res.string.pos_pending_feedback_status_recorded_en,
                            Res.string.pos_pending_feedback_status_recorded_ar,
                        ),
                        error = false,
                    )
                }
                is LocalEmployeeCreationRecoveryResult.NotObserved -> setFeedback(
                    posLocalText(
                        Res.string.pos_pending_feedback_still_pending_en,
                        Res.string.pos_pending_feedback_still_pending_ar,
                    ),
                    error = false,
                )
                else -> setFeedback(
                    posLocalText(
                        Res.string.pos_pending_feedback_unavailable_en,
                        Res.string.pos_pending_feedback_unavailable_ar,
                    ),
                    error = true,
                )
            }
        }
    }

    /** Closes the pending drawer and navigates directly to the operation's origin workspace/route. */
    fun openOriginScreen(item: GlobalPendingItem, token: NavigationToken) {
        closeDrawer()
        val destinationRoute: AppRoute? = when {
            item.action in setupClosureActions -> AppRoute.SetupClosure
            item.action in checkoutPhysicalActions -> AppRoute.RegisterRecovery
            else -> null
        }
        onNavigateToOrigin(item.originArea, destinationRoute, token)
    }

    private fun tryAcquireBusyItem(itemId: String): Boolean {
        while (true) {
            val current = mutableState.value
            if (current.busyItemId != null) return false
            val next = current.copy(busyItemId = itemId, feedback = null, feedbackError = false)
            if (mutableState.compareAndSet(current, next)) return true
        }
    }

    private fun runItemAction(itemId: String, block: suspend (BranchUiSession) -> Unit) {
        val session = activeSession() ?: return
        if (!isOperationalSession()) return
        if (actionJob?.isActive == true) return
        if (!tryAcquireBusyItem(itemId)) return
        val epoch = sessionEpoch
        val attachment = session.attachmentKey
        val launched = try {
            scope.launch {
                try {
                    if (!stillValid(session, epoch, attachment)) return@launch
                    block(session)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    PosDiag.warn("ui.global_pending", "action_failed", fields = mapOf("itemId" to itemId), error = failure)
                    if (stillValid(session, epoch, attachment)) {
                        setFeedback(
                            posLocalText(
                                Res.string.pos_pending_feedback_unavailable_en,
                                Res.string.pos_pending_feedback_unavailable_ar,
                            ),
                            error = true,
                        )
                    }
                } finally {
                    mutableState.update { cur -> if (cur.busyItemId == itemId) cur.copy(busyItemId = null) else cur }
                    if (stillValid(session, epoch, attachment)) {
                        refreshAll()
                    }
                }
            }
        } catch (failure: Throwable) {
            mutableState.update { cur -> if (cur.busyItemId == itemId) cur.copy(busyItemId = null) else cur }
            throw failure
        }
        actionJob = launched
    }

    private fun setFeedback(message: LocalText, error: Boolean) {
        mutableState.update { it.copy(feedback = message, feedbackError = error) }
    }

    private fun stillValid(session: BranchUiSession, epoch: Long, attachment: LocalSessionAttachmentKey?): Boolean =
        epoch == sessionEpoch &&
            activeSession() === session &&
            isOperationalSession() &&
            session.attachmentKey == attachment &&
            runCatching { session.isCurrent() }.getOrDefault(false)

    private suspend fun <T> safePendingCall(block: suspend () -> T): T? =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("ui.global_pending", "pending_read_failed", error = failure)
            null
        }
}

private val setupClosureActions: Set<LocalAction> = setOf(
    LocalAction.SETUP_RESULT_ACKNOWLEDGE,
    LocalAction.SETUP_BUSINESS_GO_LIVE,
    LocalAction.SETUP_CONFIGURATION_RECORD,
    LocalAction.SETUP_CATALOG_IMPORT_ROW,
    LocalAction.SETUP_CATALOG_IMPORT_COMPLETE,
    LocalAction.SETUP_OPENING_STOCK_ROW,
    LocalAction.SETUP_OPENING_FLOAT_ROW,
    LocalAction.SETUP_OPENING_COMPLETE,
)

private val checkoutPhysicalActions: Set<LocalAction> = setOf(
    LocalAction.RETAIL_PAYMENT_START,
    LocalAction.RETAIL_PAYMENT_APPLY,
    LocalAction.RETAIL_PAYMENT_RESOLUTION,
    LocalAction.PAYMENT_ATTEST,
)

private val physicalPendingActions: Set<LocalAction> = setOf(
    LocalAction.RETAIL_COLLECTION_BEGIN,
    LocalAction.RETAIL_PAYMENT_START, LocalAction.RETAIL_PAYMENT_APPLY, LocalAction.RETAIL_PAYMENT_RESOLUTION,
    LocalAction.RETAIL_REFUND_START, LocalAction.RETAIL_REFUND_APPLY, LocalAction.RETAIL_REFUND_RESOLUTION,
    LocalAction.RETAIL_SUPERVISOR_REVIEW, LocalAction.RETAIL_SUPERVISOR_APPLY,
    LocalAction.FOOD_PAYMENT_START, LocalAction.FOOD_PAYMENT_APPLY, LocalAction.FOOD_PAYMENT_RESOLUTION,
    LocalAction.FOOD_PAYMENT_RESOLUTION_APPLY,
    LocalAction.FOOD_SUPERVISOR_REVIEW, LocalAction.FOOD_SUPERVISOR_APPLY,
    LocalAction.FOOD_REFUND_START, LocalAction.FOOD_REFUND_APPLY, LocalAction.FOOD_REFUND_RESOLUTION,
    LocalAction.FOOD_REFUND_RESOLUTION_APPLY,
    LocalAction.FOOD_REFUND_SUPERVISOR_REVIEW, LocalAction.FOOD_REFUND_SUPERVISOR_APPLY,
    LocalAction.SUPPLIER_CASH_START, LocalAction.SUPPLIER_CASH_APPLY, LocalAction.SUPPLIER_CASH_RESOLUTION,
    LocalAction.SUPPLIER_CASH_RESOLUTION_APPLY,
    LocalAction.SUPPLIER_CASH_SUPERVISOR_REVIEW, LocalAction.SUPPLIER_CASH_SUPERVISOR_APPLY,
    LocalAction.PAYMENT_ATTEST,
)

internal fun isPhysicalPendingAction(action: LocalAction): Boolean = action in physicalPendingActions

internal fun originAreaForWorkflow(workflow: LocalWorkflow, allowedAreas: Set<AppArea>): AppArea {
    val preferred = when (workflow) {
        LocalWorkflow.CHECKOUT -> AppArea.CASHIER
        LocalWorkflow.ORDERS, LocalWorkflow.KITCHEN, LocalWorkflow.FULFILLMENT,
        LocalWorkflow.EXCEPTIONS, LocalWorkflow.FOOD, LocalWorkflow.RETURNS -> AppArea.ORDERS
        LocalWorkflow.CASH -> AppArea.DRAWER
        LocalWorkflow.CATALOG -> AppArea.CATALOG
        LocalWorkflow.RECEIVING, LocalWorkflow.INVENTORY -> AppArea.STOCK
        LocalWorkflow.PURCHASING -> AppArea.PURCHASING
        LocalWorkflow.REPORTS -> AppArea.REPORTS
        LocalWorkflow.PEOPLE -> AppArea.PEOPLE
        LocalWorkflow.DEVICES -> if (AppArea.PEOPLE in allowedAreas) AppArea.PEOPLE else AppArea.DEVICES
        LocalWorkflow.SETUP -> AppArea.SETUP
    }
    return if (preferred in allowedAreas) preferred else allowedAreas.firstOrNull() ?: preferred
}

private fun mapWorkflowPending(op: LocalPendingOperation, allowedAreas: Set<AppArea>): GlobalPendingItem {
    val phase = when (op.phase) {
        LocalPendingPhase.STAGED -> GlobalPendingPhase.STAGED
        LocalPendingPhase.DISPATCH_UNRESOLVED -> GlobalPendingPhase.DISPATCH_UNRESOLVED
        LocalPendingPhase.RECORDED_UNACKNOWLEDGED -> GlobalPendingPhase.RECORDED_UNACKNOWLEDGED
    }
    val physical = isPhysicalPendingAction(op.action)
    val approval = op.actionApproval
    val requiresApproval = approval != null && approval.phase != LocalActionApprovalPhase.ATTACHED
    val isSetupClosure = op.action in setupClosureActions
    return GlobalPendingItem(
        id = "wf:${op.operationId.value}",
        queue = GlobalPendingQueue.WORKFLOW,
        operationId = op.operationId,
        originArea = originAreaForWorkflow(op.action.workflow, allowedAreas),
        action = op.action,
        phase = phase,
        recordedDecision = op.recordedDecision,
        label = op.label,
        summary = op.listSummary(),
        submitAllowed = op.submitAllowed,
        requiresApproval = requiresApproval,
        isPhysicalAction = physical,
        canOneClickSubmit = phase in setOf(GlobalPendingPhase.STAGED, GlobalPendingPhase.DISPATCH_UNRESOLVED) &&
            !physical && !requiresApproval && (op.submitAllowed || isSetupClosure),
        canOneClickConfirm = phase == GlobalPendingPhase.RECORDED_UNACKNOWLEDGED,
        canCheckStatus = phase == GlobalPendingPhase.DISPATCH_UNRESOLVED,
    )
}

private fun mapAdminPending(op: LocalAdministrationPending, allowedAreas: Set<AppArea>): GlobalPendingItem {
    val phase = when (op.phase) {
        LocalAdministrationPhase.PREPARED -> GlobalPendingPhase.STAGED
        LocalAdministrationPhase.DISPATCHED -> GlobalPendingPhase.DISPATCH_UNRESOLVED
        LocalAdministrationPhase.APPLIED, LocalAdministrationPhase.CANCELLED -> GlobalPendingPhase.RECORDED_UNACKNOWLEDGED
    }
    val area = if (op.command.action == LocalAdministrationAction.REVOKE_DEVICE && AppArea.PEOPLE !in allowedAreas && AppArea.DEVICES in allowedAreas) {
        AppArea.DEVICES
    } else if (AppArea.PEOPLE in allowedAreas) {
        AppArea.PEOPLE
    } else {
        AppArea.DEVICES
    }
    return GlobalPendingItem(
        id = "adm:${op.command.requestId.value}",
        queue = GlobalPendingQueue.ADMINISTRATION,
        requestId = op.command.requestId,
        originArea = area,
        phase = phase,
        recordedDecision = if (op.phase == LocalAdministrationPhase.APPLIED) LocalRecordedDecision.APPLIED
        else if (op.phase == LocalAdministrationPhase.CANCELLED) LocalRecordedDecision.REJECTED else null,
        label = posLocalText(
            Res.string.pos_pending_queue_admin_label_en,
            Res.string.pos_pending_queue_admin_label_ar,
        ),
        canOneClickConfirm = op.terminal,
        canCheckStatus = op.phase == LocalAdministrationPhase.DISPATCHED,
    )
}

private fun mapEmployeeCreationPending(op: LocalEmployeeCreationPending): GlobalPendingItem {
    val phase = when (op.phase) {
        LocalEmployeeCreationPhase.PREPARED -> GlobalPendingPhase.STAGED
        LocalEmployeeCreationPhase.DISPATCHED -> GlobalPendingPhase.DISPATCH_UNRESOLVED
        LocalEmployeeCreationPhase.APPLIED,
        LocalEmployeeCreationPhase.IDENTITY_CONFLICT,
        LocalEmployeeCreationPhase.CANCELLED -> GlobalPendingPhase.RECORDED_UNACKNOWLEDGED
    }
    return GlobalPendingItem(
        id = "emp:${op.original.requestId.value}",
        queue = GlobalPendingQueue.EMPLOYEE_CREATION,
        requestId = op.original.requestId,
        originArea = AppArea.PEOPLE,
        phase = phase,
        recordedDecision = when (op.phase) {
            LocalEmployeeCreationPhase.APPLIED -> LocalRecordedDecision.APPLIED
            LocalEmployeeCreationPhase.IDENTITY_CONFLICT, LocalEmployeeCreationPhase.CANCELLED -> LocalRecordedDecision.REJECTED
            else -> null
        },
        label = posLocalText(
            Res.string.pos_pending_queue_employee_creation_label_en,
            Res.string.pos_pending_queue_employee_creation_label_ar,
        ),
        canOneClickConfirm = op.terminal,
        canCheckStatus = op.phase == LocalEmployeeCreationPhase.DISPATCHED,
    )
}
