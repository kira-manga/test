package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Cohesive internal coordinator owned by [LocalWorkflowController] for action-approval
 * review, issuance, lookup, retirement, replacement, and held-retirement reconciliation.
 */
internal class WorkflowActionApprovalCoordinator(
    private val context: WorkflowCoordinatorContext,
    private val currentFrozen: () -> LocalCommandIntent?,
    private val currentOriginalAction: () -> LocalAction?,
    private val setOriginalAction: (LocalAction?) -> Unit,
) {
    var epoch: Long = 0L
        private set
    private var heldLookup: Job? = null

    fun incrementEpoch() {
        epoch++
    }

    fun cancelHeldLookup() {
        heldLookup?.cancel()
        heldLookup = null
    }

    fun onSessionInactive() {
        epoch++
        heldLookup?.cancel()
        heldLookup = null
    }

    fun onRetireWorkFinished(ticketActivation: Long) {
        heldLookup?.cancel()
        heldLookup = null
        if (context.isActivationCurrent(ticketActivation)) {
            context.mutableState.update { it.copy(actionApprovalLookupWorking = false) }
        }
    }

    /** The saved original is selected before any separate approver authentication. */
    fun review(operationId: OperationId, token: NavigationToken) {
        val state = context.state
        if (state.managerOrderReview || !context.accepts(token) || state.working ||
            context.session.lifecycle?.value != LocalSessionLifecycle.ACTIVE ||
            state.form?.dirty == true && !state.formFrozen ||
            currentFrozen()?.let { it.operationId != operationId } == true) return
        val saved = (state.operation as? LocalOperationResult.Pending)?.operation?.takeIf { it.operationId == operationId }
            ?: state.pending.singleOrNull { it.operationId == operationId } ?: return
        val approval = saved.actionApproval ?: return
        if (saved.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED || saved.action !in localArrivalActionsV2) return
        epoch++
        setOriginalAction(saved.action)
        context.mutableState.update { it.copy(operationId = operationId, operation = LocalOperationResult.Pending(saved),
            operationRead = null, recordedAcknowledged = false, acknowledgementProblem = null,
            actionApproval = LocalActionApprovalPresentation(operationId)) }
        val lookup = approval.phase !in setOf(LocalActionApprovalPhase.PREVIEW_REQUIRED, LocalActionApprovalPhase.READY_TO_CONFIRM)
        context.runWork(if (lookup) LocalWorkBusy.ACTION_APPROVAL_LOOKUP else LocalWorkBusy.ACTION_APPROVAL_PREVIEW, null) { ticket ->
            val result = if (lookup) context.gateway.lookupActionApproval(operationId) else context.gateway.previewActionApproval(operationId)
            currentCoroutineContext().ensureActive()
            if (context.isTicketCurrent(ticket)) applyActionApproval(operationId, saved.action, result)
        }
    }

    private fun acceptsActionApproval(token: NavigationToken, allowRetiring: Boolean = false): Boolean =
        context.acceptsEntry(token) &&
            !context.state.attachmentReviewRequired && !context.blocksParentWork() &&
            !context.state.purchasingDocuments.hasDraft &&
            context.session.lifecycle?.value == LocalSessionLifecycle.ACTIVE &&
            (!context.state.working || allowRetiring && context.state.busy == LocalWorkBusy.ACTION_APPROVAL_RETIRE) &&
            context.state.actionApproval != null

    fun confirm(confirmed: Boolean, token: NavigationToken) {
        if (!acceptsActionApproval(token)) return
        val presentation = context.state.actionApproval ?: return
        if (!presentation.canConfirm || presentation.passwordEntry) return
        context.mutableState.update { cur -> cur.copy(actionApproval = presentation.copy(
            confirmedDigest = presentation.approval?.review?.confirmationDigest.takeIf { confirmed })) }
        context.syncGuard()
    }

    fun openPassword(token: NavigationToken) {
        if (!acceptsActionApproval(token)) return
        val presentation = context.state.actionApproval ?: return
        if (!presentation.confirmed) return
        context.mutableState.update { it.copy(actionApproval = presentation.copy(passwordEntry = true)) }
        context.syncGuard()
    }

    fun closePassword(token: NavigationToken) {
        if (!acceptsActionApproval(token)) return
        context.mutableState.update { it.copy(actionApproval = it.actionApproval?.copy(passwordEntry = false)) }
        context.syncGuard()
    }

    /** A known no-issuance refusal may be reviewed again; an unknown issuance may not. */
    fun refresh(token: NavigationToken) {
        if (!acceptsActionApproval(token)) return
        val presentation = context.state.actionApproval ?: return
        if (presentation.lookupRequired || presentation.approval?.phase !in setOf(
                null, LocalActionApprovalPhase.PREVIEW_REQUIRED, LocalActionApprovalPhase.READY_TO_CONFIRM,
                LocalActionApprovalPhase.REFUSED)) return
        val action = currentOriginalAction() ?: return
        context.mutableState.update { it.copy(actionApproval = presentation.copy(passwordEntry = false,
            confirmedDigest = null, problem = null)) }
        context.runWork(LocalWorkBusy.ACTION_APPROVAL_PREVIEW, null) { ticket ->
            val result = context.gateway.previewActionApproval(presentation.operationId)
            currentCoroutineContext().ensureActive()
            if (context.isTicketCurrent(ticket)) applyActionApproval(presentation.operationId, action, result)
        }
    }

    /** Caller and queued-job copies are cleared, including cancellation before the lazy job starts. */
    fun issue(login: String, password: CharArray, token: NavigationToken) {
        var owned: CharArray? = null
        try {
            if (!acceptsActionApproval(token)) return
            val presentation = context.state.actionApproval ?: return
            val review = presentation.approval?.review ?: return
            if (!presentation.passwordEntry || !presentation.confirmed || password.size !in 4..1024 ||
                login.length !in 1..128) return
            owned = password.copyOf()
            val input = owned
            context.mutableState.update { it.copy(actionApproval = presentation.copy(passwordEntry = false,
                confirmedDigest = null, lookupRequired = true, problem = null)) }
            context.runWork(LocalWorkBusy.ACTION_APPROVAL_ISSUE, input) { ticket ->
                val result = context.gateway.issueActionApproval(presentation.operationId, review.confirmationDigest, login, input)
                currentCoroutineContext().ensureActive()
                if (context.isTicketCurrent(ticket)) applyActionApproval(presentation.operationId, review.action, result)
            }
            owned = null
        } finally { password.fill('\u0000'); owned?.fill('\u0000') }
    }

    /** Reconciles only the saved approval ID; never enters a new manager session or reissues. */
    fun lookup(operationId: OperationId, token: NavigationToken) {
        if (context.state.busy == LocalWorkBusy.ACTION_APPROVAL_RETIRE) {
            lookupHeld(operationId, token)
            return
        }
        if (!acceptsActionApproval(token)) return
        val presentation = context.state.actionApproval?.takeIf { it.operationId == operationId } ?: return
        val action = currentOriginalAction() ?: return
        context.mutableState.update { it.copy(actionApproval = presentation.copy(passwordEntry = false,
            confirmedDigest = null, problem = null)) }
        context.runWork(LocalWorkBusy.ACTION_APPROVAL_LOOKUP, null) { ticket ->
            val result = context.gateway.lookupActionApproval(operationId)
            currentCoroutineContext().ensureActive()
            if (context.isTicketCurrent(ticket)) applyActionApproval(operationId, action, result)
        }
    }

    /** Separate explicit cancellation; never restarts an unknown issuance or business operation. */
    fun retire(token: NavigationToken) {
        requestRetirement(LocalActionApprovalPhase.ATTACHED, token)
    }

    /** A separate user request after received durable no-admission, never an automatic retry. */
    fun retryRetirement(token: NavigationToken) {
        requestRetirement(LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED, token)
    }

    private fun requestRetirement(phase: LocalActionApprovalPhase, token: NavigationToken) {
        if (context.state.busy == LocalWorkBusy.ACTION_APPROVAL_RETIRE) {
            context.state.actionApproval?.operationId?.let { lookupHeld(it, token) }
            return
        }
        if (!acceptsActionApproval(token)) return
        val presentation = context.state.actionApproval ?: return
        if (presentation.lookupRequired || presentation.approval?.phase != phase ||
            phase == LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED && !presentation.canRetryRetirement) return
        val action = currentOriginalAction() ?: return
        context.mutableState.update { current ->
            val cachedOp = current.operation
            // Suppress the known-stale continuation hint even if this dialog is later closed
            // after a lost/refused reply. Only a fresh authoritative lookup may restore it.
            val held = if (cachedOp is LocalOperationResult.Pending &&
                cachedOp.operation.operationId == presentation.operationId)
                cachedOp.copy(operation = cachedOp.operation.copy(submitAllowed = false)) else cachedOp
            current.copy(
                operation = held,
                pending = current.pending.map {
                    if (it.operationId == presentation.operationId) it.copy(submitAllowed = false) else it
                },
                actionApproval = presentation.copy(
                    passwordEntry = false,
                    confirmedDigest = null,
                    lookupRequired = true,
                    problem = null,
                ),
            )
        }
        context.runWork(LocalWorkBusy.ACTION_APPROVAL_RETIRE, null) { ticket ->
            val result = context.gateway.retireActionApproval(presentation.operationId)
            currentCoroutineContext().ensureActive()
            if (context.isTicketCurrent(ticket)) applyActionApproval(presentation.operationId, action, result)
        }
    }

    /** A separate protected read while the original retirement response is held. */
    fun canLookupDuringRetirement(token: NavigationToken): Boolean =
        acceptsActionApproval(token, allowRetiring = true) && context.state.busy == LocalWorkBusy.ACTION_APPROVAL_RETIRE &&
            context.state.actionApproval?.lookupRequired == true && !context.state.actionApprovalLookupWorking

    private fun lookupHeld(operationId: OperationId, token: NavigationToken) {
        if (!canLookupDuringRetirement(token) || heldLookup != null) return
        val presentation = context.state.actionApproval?.takeIf { it.operationId == operationId } ?: return
        val primary = context.currentWork() ?: return
        val action = currentOriginalAction() ?: return
        val ticket = WorkflowRequestTicket(context.currentActivation(), context.runtime.navigator.token(), approvalEpoch = epoch)
        fun deliveryCurrent(): Boolean = context.isTicketCurrent(ticket) && context.currentWork() === primary &&
            context.state.busy == LocalWorkBusy.ACTION_APPROVAL_RETIRE &&
            context.state.actionApproval?.let { it.operationId == operationId && it.lookupRequired } == true
        context.mutableState.update { it.copy(actionApprovalLookupWorking = true,
            actionApproval = presentation.copy(passwordEntry = false, confirmedDigest = null, problem = null)) }
        val job = context.scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (!deliveryCurrent()) return@launch
                // The gateway acquires its own current credential lease; the primary's
                // suspended authorization snapshot is never borrowed by this read.
                val result = context.gateway.lookupActionApproval(operationId)
                currentCoroutineContext().ensureActive()
                if (deliveryCurrent()) applyActionApproval(operationId, action, result)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("ui.approval", "deliveryCurrent_failed", error = failure)
                if (deliveryCurrent()) applyActionApproval(operationId, action,
                    LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE))
            } finally {
                if (heldLookup === currentCoroutineContext()[Job]) {
                    heldLookup = null
                    if (context.isActivationCurrent(ticket.activation))
                        context.mutableState.update { it.copy(actionApprovalLookupWorking = false) }
                }
            }
        }
        heldLookup = job
        job.start()
    }

    /** Opens a fresh review only after authentic retirement; old original evidence is kept. */
    fun beginReplacement(token: NavigationToken) {
        if (!acceptsActionApproval(token)) return
        val presentation = context.state.actionApproval ?: return
        if (presentation.lookupRequired || presentation.approval?.phase != LocalActionApprovalPhase.RETIRED) return
        val action = currentOriginalAction() ?: return
        context.mutableState.update { it.copy(actionApproval = presentation.copy(passwordEntry = false,
            confirmedDigest = null, problem = null)) }
        context.runWork(LocalWorkBusy.ACTION_APPROVAL_REPLACE, null) { ticket ->
            val result = context.gateway.beginActionApprovalReplacement(presentation.operationId)
            currentCoroutineContext().ensureActive()
            if (context.isTicketCurrent(ticket)) applyActionApproval(presentation.operationId, action, result)
        }
    }

    fun close(token: NavigationToken) {
        if (!context.acceptsEntry(token) || context.state.working || context.state.actionApproval == null) return
        epoch++
        context.mutableState.update { it.copy(actionApproval = null, actionApprovalLookupWorking = false) }
        context.syncGuard()
    }

    fun displayCurrent(token: NavigationToken): Boolean = context.acceptsEntry(token) &&
        !context.state.attachmentReviewRequired && context.session.lifecycle?.value == LocalSessionLifecycle.ACTIVE

    private fun applyActionApproval(expected: OperationId, action: LocalAction, result: LocalActionApprovalResult) {
        when (result) {
            is LocalActionApprovalResult.Available -> {
                val operation = result.operation
                val approval = operation.actionApproval
                val review = approval?.review
                if (operation.operationId != expected || operation.action != action || approval == null ||
                    review != null && (review.operationId != expected || review.action != action ||
                        review.requestorId != context.session.display.actorId)) {
                    workFailed(context.state.busy)
                    return
                }
                context.mutableState.update { cur -> cur.copy(operation = LocalOperationResult.Pending(operation),
                    pending = cur.pending.map { if (it.operationId == expected) operation else it },
                    actionApproval = LocalActionApprovalPresentation(expected, approval,
                        lookupRequired = approval.phase in setOf(LocalActionApprovalPhase.ISSUE_UNRESOLVED, LocalActionApprovalPhase.RETIRE_UNRESOLVED))) }
            }
            is LocalActionApprovalResult.Unavailable -> {
                val problem = if (result.operationId == expected) result.problem else LocalServiceProblem.STORAGE_UNCERTAIN
                context.mutableState.update { it.copy(actionApproval = it.actionApproval?.copy(
                    passwordEntry = false, confirmedDigest = null, problem = problem)) }
                context.permissionFailure(problem)
            }
        }
    }

    fun workFailed(kind: LocalWorkBusy) {
        val completed = context.state.actionApproval?.approval?.phase in setOf(LocalActionApprovalPhase.CONSUMED,
            LocalActionApprovalPhase.RETIRED, LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED)
        context.mutableState.update { state ->
            state.copy(
                actionApproval = state.actionApproval?.let { current ->
                    current.copy(
                        passwordEntry = false,
                        confirmedDigest = null,
                        problem = LocalServiceProblem.UNAVAILABLE,
                        lookupRequired = current.lookupRequired || !completed &&
                            kind in setOf(LocalWorkBusy.ACTION_APPROVAL_ISSUE, LocalWorkBusy.ACTION_APPROVAL_RETIRE),
                    )
                },
            )
        }
    }
}
