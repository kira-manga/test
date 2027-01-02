package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update

internal val routineAutoCompleteActions: Set<LocalAction> = setOf(
    LocalAction.WAREHOUSE_CONFIGURE,
    LocalAction.TENDER_CONFIGURE,
    LocalAction.SALES_ROUTE_CONFIGURE,
    LocalAction.SUPPLIER_CREATE,
    LocalAction.SUPPLIER_UPDATE,
    LocalAction.COUNT_CAPTURE,
    LocalAction.COUNT_POST,
    LocalAction.WAREHOUSE_TRANSFER,
    LocalAction.TRANSFER_SEND,
    LocalAction.TRANSFER_RECEIVE,
    LocalAction.ORDER_CANCEL,
    LocalAction.ORDER_OFFER_HANDOFF,
    LocalAction.ORDER_ACCEPT_HANDOFF,
    LocalAction.ORDER_CANCEL_HANDOFF,
    LocalAction.PURCHASE_REQUISITION_SUBMIT,
    LocalAction.PURCHASE_REQUISITION_REVIEW,
    LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE,
    LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER,
    LocalAction.PURCHASE_APPROVE,
    LocalAction.PURCHASE_CREATE,
    LocalAction.PURCHASE_CANCEL,
    LocalAction.RECEIVING_APPROVE,
    LocalAction.RECEIPT_POST,
    LocalAction.PRICE_SET,
    LocalAction.PRICE_RESET,
    LocalAction.DRAWER_CONFIGURE,
    LocalAction.CUSTODIAN_CONFIGURE,
    LocalAction.SAFE_CONFIGURE,
)

internal fun LocalFormDraft.supportsRoutineAutoComplete(): Boolean =
    descriptor.action in routineAutoCompleteActions &&
        descriptor.openingAllocations == null &&
        descriptor.arrivalEvidence == null &&
        descriptor.reservedOperationId == null

/**
 * Cohesive internal coordinator owned by [LocalWorkflowController] for durable operation
 * staging, replay, submission, original/active lookup, acknowledgement, follow-up resolution,
 * and strict result-identity matching.
 */
internal class WorkflowOperationLifecycleCoordinator(
    private val context: WorkflowCoordinatorContext,
    private val parseFields: (List<LocalFormField.Scalar>, Map<LocalField, LocalDraftValue>, DomainId?) -> List<LocalScalarInput>?,
    private val applyPending: (LocalPendingResult, String?) -> Unit,
    private val applyPage: (LocalWorkflowQuery, LocalWorkflowPage) -> Unit,
    private val recordedFoodFollowUp: (LocalOperationResult.Recorded) -> LocalFoodUiQuery?,
) {
    var frozen: LocalCommandIntent? = null
    var originalAction: LocalAction? = null

    private fun buildValidatedIntent(token: NavigationToken, requireConfirmation: Boolean): LocalCommandIntent? {
        val state = context.state
        if (state.managerOrderReview || !context.accepts(token) || state.working || state.recoveryRequired || frozen != null || state.referencePicker != null) return null
        val form = state.form ?: return null
        if (state.managerOrderContext && !form.descriptor.matchesManagerReassignment(state.search)) return null
        if (!state.managerOrderContext && form.descriptor.action == LocalAction.ORDER_REASSIGN) return null
        if (form.descriptor.openingAllocations != null && !state.openingCanSave) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(LocalField.CONFIRMED)) }
            return null
        }
        if (requireConfirmation && form.descriptor.confirmation != null && !form.confirmed) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(LocalField.CONFIRMED)) }
            return null
        }
        form.foodDeliveryInputIssue()?.let { issue ->
            context.mutableState.update { it.copy(issue = issue) }
            return null
        }
        val values = (parseFields(form.foodDraftFields(), form.values, null) ?: return null).toMutableList()
        if (form.descriptor.openingAllocations != null) {
            // The saved input digest binds the complete-count confirmation. Omitted zero IDs
            // are determined by the exact approved group and these positive rows, not a new wire.
            values += LocalScalarInput(LocalField.CONFIRMED, LocalScalarValue.Flag(true))
        }
        val lineField = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull()
        if (form.descriptor.action in foodSelectionActions && form.foodServingCount()?.let { it in 1..8 } != true) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(LocalField.FOOD_SERVING_COUNT)) }
            return null
        }
        val lines = mutableListOf<LocalInputLine>()
        if (lineField != null) {
            if (form.lines.size !in lineField.minimumLines..lineField.maximumLines) return null
            for (line in form.lines) {
                val parsed = parseFields(lineField.columns, line.values, line.lineId) ?: return null
                val identities = if (form.descriptor.action in foodSelectionActions) {
                    try { line.foodPortionIdentityInput() }
                    catch (_: IllegalArgumentException) {
                        context.mutableState.update { it.copy(issue = LocalInputIssue(LocalField.FOOD_SERVING_COUNT, line.lineId)) }
                        return null
                    }
                } else null
                lines += LocalInputLine(line.lineId, parsed + listOfNotNull(identities))
            }
        }
        val evidence = try { localArrivalEvidenceInputV2(form.descriptor, values) }
        catch (failure: LocalArrivalSelectionInputFailure) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(failure.field)) }
            return null
        }
        val intent = try { LocalCommandIntent(form.descriptor.reservedOperationId ?: OperationId.random(), form.descriptor.action, form.descriptor.version,
            state.reference, values, lineField?.field, lines, arrivalEvidence = evidence) }
        catch (_: IllegalArgumentException) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(tooLarge = true)) }
            return null
        }
        if (context.invoiceAction?.let { !intent.isInvoiceUiIntent(it) } == true) {
            context.mutableState.update { it.copy(stageProblem = LocalServiceProblem.INVALID_INPUT) }
            return null
        }
        if (context.foodCashFinancialOnly && !intent.isFoodCashFinancialUiIntent()) {
            context.mutableState.update { it.copy(stageProblem = LocalServiceProblem.INVALID_INPUT) }
            return null
        }
        if (context.foodChecksOnly && !intent.isFoodCheckUiIntent()) {
            context.mutableState.update { it.copy(stageProblem = LocalServiceProblem.INVALID_INPUT) }
            return null
        }
        if (context.foodTableAssignmentsOnly && !intent.isFoodTableAssignmentUiIntent()) {
            context.mutableState.update { it.copy(stageProblem = LocalServiceProblem.INVALID_INPUT) }
            return null
        }
        return intent
    }

    /** First mint an identity, freeze input, and durably stage. This NEVER submits a mutation. */
    fun stage(token: NavigationToken) {
        val intent = buildValidatedIntent(token, requireConfirmation = true) ?: return
        frozen = intent
        originalAction = intent.action
        context.mutableState.update { it.copy(operationId = intent.operationId, issue = null, stageProblem = null,
            operation = null, operationRead = null, recordedAcknowledged = false, acknowledgementProblem = null) }
        stageFrozen()
    }

    /**
     * 1-click Save for routine non-forensic forms: runs genuine durable
     * `stage() -> submit() -> acknowledgeRecorded()` automatically. If the Master returns
     * Pending (e.g. approval required), Uncertain, Unresolved, or Rejected, preserves the
     * exact operation and surfaces it in the Global Pending Operations Drawer.
     */
    fun stageSubmitAndAcknowledge(token: NavigationToken) {
        val form = context.state.form ?: return
        if (!form.supportsRoutineAutoComplete()) {
            stage(token)
            return
        }
        val intent = buildValidatedIntent(token, requireConfirmation = false) ?: return
        frozen = intent
        originalAction = intent.action
        context.mutableState.update { it.copy(operationId = intent.operationId, issue = null, stageProblem = null,
            operation = null, operationRead = null, recordedAcknowledged = false, acknowledgementProblem = null) }
        context.runWork(LocalWorkBusy.STAGING, null) { ticket ->
            val staged = context.gateway.stage(intent)
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket)) return@runWork
            val pendingOp = when (staged) {
                is LocalStageResult.Staged -> {
                    if (staged.operation.operationId != intent.operationId || staged.operation.action != intent.action ||
                        context.invoiceAction?.let { !staged.operation.isInvoiceUiPending(it) } == true ||
                        context.foodCashFinancialOnly && !staged.operation.isFoodCashFinancialUiPending() ||
                        context.foodChecksOnly && !staged.operation.isFoodCheckUiPending() ||
                        context.foodTableAssignmentsOnly && !staged.operation.isFoodTableAssignmentUiPending()
                    ) {
                        unresolved(intent.operationId)
                        notifyPendingIfCurrent()
                        return@runWork
                    }
                    val copy = staged.operation.copy(summary = staged.operation.summary.toList())
                    context.mutableState.update {
                        it.copy(operation = LocalOperationResult.Pending(copy), stageUncertain = false, pendingLoaded = false)
                    }
                    copy
                }
                is LocalStageResult.NotStaged -> {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "workflow.lifecycle",
                        event = "auto_stage_rejected",
                        fields = mapOf("action" to intent.action.name, "problem" to staged.problem.name, "code" to com.ukkera.pos.app.ui.PosUiNoticeCodes.codeFor(staged.problem)),
                    )
                    frozen = null
                    context.mutableState.update { cur ->
                        cur.copy(operationId = null, operation = null, stageUncertain = false,
                            stageProblem = staged.problem, issue = staged.field?.let { LocalInputIssue(it) })
                    }
                    context.permissionFailure(staged.problem)
                    return@runWork
                }
                is LocalStageResult.Uncertain -> {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "workflow.lifecycle",
                        event = "auto_stage_uncertain",
                        fields = mapOf("action" to intent.action.name, "opPrefix" to intent.operationId.value.take(8)),
                    )
                    unresolved(intent.operationId, staging = true)
                    notifyPendingIfCurrent()
                    return@runWork
                }
            }
            // If supervisor approval is required or direct submission is not allowed, stop here
            // cleanly so the staged operation stays visible in the Global Pending Drawer.
            if (!pendingOp.submitAllowed || pendingOp.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED || pendingOp.actionApproval != null) {
                notifyPendingIfCurrent()
                return@runWork
            }
            context.mutableState.update { it.copy(busy = LocalWorkBusy.SUBMITTING) }
            val submitted = context.gateway.submit(intent.operationId)
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket)) return@runWork
            applyOperation(intent.operationId, submitted)
            val recorded = (context.state.operation as? LocalOperationResult.Recorded)
                ?.takeIf { it.operationId == intent.operationId && it.decision == LocalRecordedDecision.APPLIED }
            if (recorded == null) {
                val ended = (submitted as? LocalOperationResult.Unresolved)?.problem in setOf(LocalServiceProblem.DENIED, LocalServiceProblem.SESSION_ENDED)
                if (!ended) notifyPendingIfCurrent()
                return@runWork
            }
            context.runtime.notifyBranchDataMutated()
            context.mutableState.update { it.copy(busy = LocalWorkBusy.ACKNOWLEDGING) }
            val acknowledgement = context.gateway.acknowledgeRecorded(intent.operationId)
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket)) return@runWork
            when (acknowledgement) {
                is LocalAcknowledgementResult.Acknowledged -> {
                    if (acknowledgement.operationId != intent.operationId) {
                        acknowledgementUnavailable(LocalServiceProblem.UNAVAILABLE)
                        notifyPendingIfCurrent()
                        return@runWork
                    }
                    context.mutableState.update {
                        it.copy(
                            operationId = null,
                            operation = null,
                            operationRead = null,
                            recordedAcknowledged = false,
                            acknowledgementProblem = null,
                            pending = emptyList(),
                            pendingLoaded = false,
                            pendingCursor = null,
                            pendingPageIsFirst = true,
                        )
                    }
                    applyRecordedFollowUpNavigation(recorded)
                    val pending = try { context.gateway.pending() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("workflow.lifecycle", "auto_ack_pending_failed", error = failure)
                        LocalPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
                    }
                    currentCoroutineContext().ensureActive()
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    applyPending(pending, null)
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    val query = context.currentQuery(null)
                    val read = try { context.gateway.read(query) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("workflow.lifecycle", "auto_ack_read_failed", error = failure)
                        LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
                    }
                    currentCoroutineContext().ensureActive()
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    when (read) {
                        is LocalReadResult.Available -> applyPage(query, read.page)
                        is LocalReadResult.Unavailable -> context.readUnavailable(read.problem)
                    }
                    notifyPendingIfCurrent()
                }
                is LocalAcknowledgementResult.Unresolved -> {
                    acknowledgementUnavailable(
                        if (acknowledgement.operationId == intent.operationId) acknowledgement.problem else LocalServiceProblem.UNAVAILABLE,
                    )
                    notifyPendingIfCurrent()
                }
            }
        }
    }

    private fun notifyPendingIfCurrent() {
        if (context.isCurrent()) context.runtime.notifyPendingChanged()
    }

    /** Uncertain staging can only replay the EXACT frozen body/ID; no editable retry path. */
    fun retryStage(token: NavigationToken) {
        val state = context.state
        if (!state.managerOrderReview && context.accepts(token) && !state.working && state.stageUncertain && state.operationRead == null && frozen != null) stageFrozen()
    }

    private fun stageFrozen() {
        val intent = frozen ?: return
        if (context.invoiceAction?.let { !intent.isInvoiceUiIntent(it) } == true) return
        if (context.foodCashFinancialOnly && !intent.isFoodCashFinancialUiIntent()) return
        if (context.foodChecksOnly && !intent.isFoodCheckUiIntent()) return
        if (context.foodTableAssignmentsOnly && !intent.isFoodTableAssignmentUiIntent()) return
        context.runWork(LocalWorkBusy.STAGING, null) { ticket ->
            val result = context.gateway.stage(intent)
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket)) return@runWork
            when (result) {
                is LocalStageResult.Staged -> {
                    if (result.operation.operationId != intent.operationId || result.operation.action != intent.action ||
                        context.invoiceAction?.let { !result.operation.isInvoiceUiPending(it) } == true ||
                        context.foodCashFinancialOnly && !result.operation.isFoodCashFinancialUiPending() ||
                        context.foodChecksOnly && !result.operation.isFoodCheckUiPending() ||
                        context.foodTableAssignmentsOnly && !result.operation.isFoodTableAssignmentUiPending()) unresolved(intent.operationId)
                    else {
                        context.mutableState.update { it.copy(operation = LocalOperationResult.Pending(result.operation.copy(summary = result.operation.summary.toList())),
                            stageUncertain = false, pendingLoaded = false) }
                        notifyPendingIfCurrent()
                    }
                }
                is LocalStageResult.NotStaged -> {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "workflow.lifecycle",
                        event = "stage_rejected",
                        fields = mapOf("action" to intent.action.name, "problem" to result.problem.name, "code" to com.ukkera.pos.app.ui.PosUiNoticeCodes.codeFor(result.problem)),
                    )
                    frozen = null // Only this explicit no-dispatch/no-staging contract permits editing.
                    context.mutableState.update { cur -> cur.copy(operationId = null, operation = null, stageUncertain = false,
                        stageProblem = result.problem, issue = result.field?.let { LocalInputIssue(it) }) }
                    context.permissionFailure(result.problem)
                }
                is LocalStageResult.Uncertain -> {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "workflow.lifecycle",
                        event = "stage_uncertain",
                        fields = mapOf("action" to intent.action.name, "opPrefix" to intent.operationId.value.take(8)),
                    )
                    // Even a mismatched reply cannot redirect recovery to its supplied identity.
                    unresolved(intent.operationId, staging = true)
                    notifyPendingIfCurrent()
                }
            }
        }
    }

    fun submit(operationId: OperationId, token: NavigationToken) {
        val state = context.state
        if (state.managerOrderReview || !context.accepts(token) || state.working || state.form?.dirty == true && !state.formFrozen) return
        if (frozen != null && frozen?.operationId != operationId) return
        val currentOperation = state.operation
        if (state.operationId == operationId && currentOperation is LocalOperationResult.Unresolved) return
        val saved = (currentOperation as? LocalOperationResult.Pending)?.operation?.takeIf { it.operationId == operationId }
            ?: state.pending.firstOrNull { it.operationId == operationId } ?: return
        if (context.invoiceAction?.let { !saved.isInvoiceUiPending(it) } == true) return
        if (context.foodCashFinancialOnly && !saved.isFoodCashFinancialUiPending()) return
        if (!saved.submitAllowed || saved.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED ||
            saved.summary.isEmpty() && frozen?.operationId != operationId) return
        originalAction = saved.action
        context.mutableState.update { it.copy(operationId = operationId, operation = LocalOperationResult.Pending(saved),
            operationRead = null, recordedAcknowledged = false, acknowledgementProblem = null) }
        context.runWork(LocalWorkBusy.SUBMITTING, null) { ticket ->
            val result = context.gateway.submit(operationId)
            currentCoroutineContext().ensureActive()
            if (context.isTicketCurrent(ticket)) {
                applyOperation(operationId, result)
                if (result is LocalOperationResult.Recorded && result.decision == LocalRecordedDecision.APPLIED) {
                    context.runtime.notifyBranchDataMutated()
                }
                val ended = (result as? LocalOperationResult.Unresolved)?.problem in setOf(LocalServiceProblem.DENIED, LocalServiceProblem.SESSION_ENDED)
                if (!ended) notifyPendingIfCurrent()
            }
        }
    }

    /** Editing read input neither selects an original nor acknowledges the displayed result. */
    fun changeOriginalOperationId(value: String, token: NavigationToken) {
        if (!context.acceptsEdit(token) || context.state.working || value.length > 64) return
        context.mutableState.update { it.copy(originalLookupInput = value, originalLookupProblem = null) }
    }

    /** Read an archived original without staging an intent or replacing unresolved work. */
    fun lookupOriginal(token: NavigationToken) {
        if (!context.accepts(token) || !context.state.canLookupOriginal || frozen != null) return
        // Only an acknowledged selection can reach this point. Clear it before even parsing
        // the new input: an old result is not completion of this new protected read.
        originalAction = null
        context.mutableState.update { it.copy(operationId = null, operation = null, operationRead = null,
            recordedAcknowledged = false, acknowledgementProblem = null, originalLookupProblem = null) }
        val id = try { OperationId(context.state.originalLookupInput.trim()) }
        catch (_: IllegalArgumentException) {
            originalLookupUnavailable(LocalServiceProblem.INVALID_INPUT)
            return
        }
        context.runWork(LocalWorkBusy.ORIGINAL_LOOKUP, null) { ticket ->
            val result = context.gateway.lookup(id)
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket)) return@runWork
            val recorded = result as? LocalOperationResult.Recorded
            val action = recorded?.originalAction
            if (recorded == null || action == null || !originalLookupActionCompatible(action) ||
                !matchesOperation(id, recorded, action)) {
                originalLookupUnavailable((result as? LocalOperationResult.Unresolved)
                    ?.takeIf { it.operationId == id }?.problem ?: LocalServiceProblem.UNAVAILABLE)
                return@runWork
            }
            // The current gateway supplied the action from its validated saved request.
            // Never infer it from a supplier's current record, label or caller-entered ID.
            originalAction = action
            context.mutableState.update { it.copy(operationId = id) }
            applyOperation(id, recorded)
        }
    }

    private fun originalLookupActionCompatible(action: LocalAction): Boolean = action.canAppearIn(context.state.workflow) &&
        when (context.session.display.workspaceMode) {
            LocalSessionWorkspaceMode.POLICY_FILTERED -> true
            LocalSessionWorkspaceMode.SUPPLIER_ONLY -> action in setOf(LocalAction.SUPPLIER_CREATE, LocalAction.SUPPLIER_UPDATE)
            LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY -> action == LocalAction.SUPPLIER_INVOICE_CAPTURE
            LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY -> action == LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE
            LocalSessionWorkspaceMode.WAREHOUSE_ONLY -> action == LocalAction.WAREHOUSE_CONFIGURE
            LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY -> action == LocalAction.WAREHOUSE_TRANSFER
            LocalSessionWorkspaceMode.KITCHEN_ONLY -> action in setOf(LocalAction.FOOD_STATION_START, LocalAction.FOOD_STATION_READY)
            LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY -> action in setOf(LocalAction.ORDER_CREATE, LocalAction.ORDER_REPLACE, LocalAction.ORDER_REASSIGN)
            LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY -> action == LocalAction.PAYMENT_CLASSIFICATION_CORRECT
            LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY -> action == LocalAction.RETAIL_CUSTOMER_RECEIPT
            LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY -> action in foodCheckUiActions
            LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY -> action in foodCashFinancialUiActions
            LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY -> action == LocalAction.FOOD_ASSIGN_TABLE
            LocalSessionWorkspaceMode.AUTHENTICATION_ONLY, LocalSessionWorkspaceMode.REPORTS_ONLY -> false
        }

    fun originalLookupUnavailable(problem: LocalServiceProblem) {
        // A failed read of caller-entered text is not a new durable pending operation.
        // Existing journal history remains discoverable through its ordinary recovery path.
        context.mutableState.update { it.copy(originalLookupProblem = problem) }
        context.permissionFailure(problem)
    }

    fun lookup(operationId: OperationId, token: NavigationToken) {
        val state = context.state
        if (state.managerOrderReview || !context.accepts(token) || state.working || state.form?.dirty == true && !state.formFrozen) return
        if (frozen != null && frozen?.operationId != operationId) return
        if (state.operationId != operationId && state.pending.none { it.operationId == operationId }) return
        if (state.operationId != operationId) originalAction = state.pending.firstOrNull { it.operationId == operationId }?.action
        context.mutableState.update { cur -> cur.copy(operationId = operationId,
            operationRead = cur.operationRead?.takeIf { cur.operationId == operationId }?.copy(problem = null),
            recordedAcknowledged = false, acknowledgementProblem = null) }
        context.runWork(LocalWorkBusy.LOOKUP, null) { ticket ->
            val result = context.gateway.lookup(operationId)
            currentCoroutineContext().ensureActive()
            if (context.isTicketCurrent(ticket)) {
                applyOperation(operationId, result)
                if (result is LocalOperationResult.Recorded && result.decision == LocalRecordedDecision.APPLIED) {
                    context.runtime.notifyBranchDataMutated()
                }
            }
        }
    }

    /**
     * 1-click confirmation for an already-terminal recorded pending operation shown in the
     * pending blocker list. Never touches STAGED or DISPATCH_UNRESOLVED operations.
     */
    fun confirmRecordedPending(operationId: OperationId, token: NavigationToken) {
        val state = context.state
        if (state.managerOrderReview || !context.accepts(token) || state.working) return
        val pendingOp = state.pending.firstOrNull { it.operationId == operationId }
            ?: (state.operation as? LocalOperationResult.Pending)?.operation?.takeIf { it.operationId == operationId }
            ?: return
        if (pendingOp.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED || pendingOp.recordedDecision == null) return
        context.mutableState.update { it.copy(acknowledgementProblem = null) }
        context.runWork(LocalWorkBusy.ACKNOWLEDGING, null) { ticket ->
            val acknowledgement = context.gateway.acknowledgeRecorded(operationId)
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket)) return@runWork
            when (acknowledgement) {
                is LocalAcknowledgementResult.Acknowledged -> {
                    if (acknowledgement.operationId != operationId) {
                        acknowledgementUnavailable(LocalServiceProblem.UNAVAILABLE)
                        return@runWork
                    }
                    context.mutableState.update { cur ->
                        val clearedSelected = cur.operationId == operationId
                        cur.copy(
                            operationId = if (clearedSelected) null else cur.operationId,
                            operation = if (clearedSelected) null else cur.operation,
                            operationRead = if (clearedSelected) null else cur.operationRead,
                            recordedAcknowledged = if (clearedSelected) false else cur.recordedAcknowledged,
                            acknowledgementProblem = null,
                            pending = emptyList(),
                            pendingLoaded = false,
                            pendingCursor = null,
                            pendingPageIsFirst = true,
                        )
                    }
                    if (pendingOp.recordedDecision == LocalRecordedDecision.APPLIED) {
                        context.runtime.notifyBranchDataMutated()
                    }
                    val pending = try { context.gateway.pending() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("workflow.lifecycle", "post_confirm_pending_failed", error = failure)
                        LocalPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
                    }
                    currentCoroutineContext().ensureActive()
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    applyPending(pending, null)
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    val query = context.currentQuery(null)
                    val read = try { context.gateway.read(query) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("workflow.lifecycle", "post_confirm_read_failed", error = failure)
                        LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
                    }
                    currentCoroutineContext().ensureActive()
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    when (read) {
                        is LocalReadResult.Available -> applyPage(query, read.page)
                        is LocalReadResult.Unavailable -> context.readUnavailable(read.problem)
                    }
                    notifyPendingIfCurrent()
                }
                is LocalAcknowledgementResult.Unresolved -> {
                    acknowledgementUnavailable(acknowledgement.problem)
                    notifyPendingIfCurrent()
                }
            }
        }
    }

    private fun applyRecordedFollowUpNavigation(recorded: LocalOperationResult.Recorded) {
        recordedFollowUp(recorded)?.let { reference ->
            context.deactivatePhysical()
            val purchasingSection = when (reference.kind) {
                LocalRecordKind.PURCHASE_REQUISITION -> LocalPurchasingSection.REQUISITIONS
                LocalRecordKind.PURCHASE -> LocalPurchasingSection.ORDERS
                LocalRecordKind.PURCHASE_INVOICE -> LocalPurchasingSection.INVOICES
                LocalRecordKind.OPENING_SUPPLIER_OBLIGATION -> LocalPurchasingSection.OPENING_OBLIGATIONS
                LocalRecordKind.SUPPLIER_RETURN -> LocalPurchasingSection.SUPPLIER_RETURNS
                else -> context.state.purchasingQuery.section
            }
            context.mutableState.update { cur -> cur.copy(reference = reference, search = "", pricePreview = null, priceDraft = null, foodPricePreview = null, foodPricePreviewProblem = null,
                purchasingQuery = cur.purchasingQuery.copy(section = purchasingSection),
                returnQuery = if (reference.kind in setOf(LocalRecordKind.RETURN_CASE, LocalRecordKind.RETURN_STOCK))
                    LocalReturnUiQuery() else cur.returnQuery,
                cashQuery = if (cur.workflow == LocalWorkflow.CASH) cur.cashQuery.copy(section = when {
                    originalAction in setOf(LocalAction.CASH_REVIEW_CLOSE, LocalAction.CASH_ADD_CLOSE_NOTE) -> LocalCashSection.CLOSED_REVIEW
                    reference.kind == LocalRecordKind.TRANSFER -> LocalCashSection.TRANSFER
                    reference.kind == LocalRecordKind.CASH_SESSION -> LocalCashSection.OWN_SESSION
                    else -> LocalCashSection.MY_CASH
                }, showCounts = false) else cur.cashQuery) }
            context.activateRetailPhysical(context.state.workflow, reference, context.state.foodQuery)
            context.activateSupplierPhysical()
        }
        recordedFoodFollowUp(recorded)?.let { food ->
            context.deactivatePhysical()
            context.mutableState.update { it.copy(foodQuery = food, reference = null, search = "",
                page = null, readProblem = null, pricePreview = null, priceDraft = null, foodPricePreview = null, foodPricePreviewProblem = null, foodUnavailable = null) }
            context.activateRetailPhysical(context.state.workflow, null, food)
            context.activateSupplierPhysical()
        }
    }

    /** Explicit acknowledgement of the currently displayed result, never a financial mutation. */
    fun acknowledgeRecorded(operationId: OperationId, token: NavigationToken) {
        val state = context.state
        if (state.managerOrderReview || !context.accepts(token) || state.working || state.recordedAcknowledged) return
        val recorded = state.operation as? LocalOperationResult.Recorded ?: return
        if (state.operationId != operationId || recorded.operationId != operationId) return
        if (context.foodCashFinancialOnly && !matchesOperation(operationId, recorded, originalAction)) return
        context.mutableState.update { it.copy(acknowledgementProblem = null) }
        context.runWork(LocalWorkBusy.ACKNOWLEDGING, null) { ticket ->
            val acknowledgement = context.gateway.acknowledgeRecorded(operationId)
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket)) return@runWork
            when (acknowledgement) {
                is LocalAcknowledgementResult.Acknowledged -> {
                    if (acknowledgement.operationId != operationId) {
                        acknowledgementUnavailable(LocalServiceProblem.UNAVAILABLE)
                        return@runWork
                    }
                    context.mutableState.update { it.copy(recordedAcknowledged = true, acknowledgementProblem = null,
                        pending = emptyList(), pendingLoaded = false, pendingCursor = null, pendingPageIsFirst = true) }
                    if (recorded.decision == LocalRecordedDecision.APPLIED) {
                        context.runtime.notifyBranchDataMutated()
                    }
                    applyRecordedFollowUpNavigation(recorded)
                    val pending = try { context.gateway.pending() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("workflow.lifecycle", "post_ack_pending_failed", error = failure)
                        LocalPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
                    }
                    currentCoroutineContext().ensureActive()
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    applyPending(pending, null)
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    val query = context.currentQuery(null)
                    val read = try { context.gateway.read(query) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("workflow.lifecycle", "post_ack_read_failed", error = failure)
                        LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
                    }
                    currentCoroutineContext().ensureActive()
                    if (!context.isTicketCurrent(ticket)) return@runWork
                    when (read) {
                        is LocalReadResult.Available -> applyPage(query, read.page)
                        is LocalReadResult.Unavailable -> context.readUnavailable(read.problem)
                    }
                    notifyPendingIfCurrent()
                }
                is LocalAcknowledgementResult.Unresolved -> {
                    acknowledgementUnavailable(
                        if (acknowledgement.operationId == operationId) acknowledgement.problem else LocalServiceProblem.UNAVAILABLE)
                    notifyPendingIfCurrent()
                }
            }
        }
    }

    /** Only the exact recorded reference is adopted, and only after explicit durable acknowledgement. */
    private fun recordedFollowUp(recorded: LocalOperationResult.Recorded): LocalRecordReference? {
        val state = context.state
        if (originalAction == LocalAction.RETURN_STOCK_POST) return recordedReturnStockFollowUp(recorded)
        if (originalAction == LocalAction.RETAIL_CUSTOMER_RECEIPT && recorded.decision == LocalRecordedDecision.RECORDED_ONLY) {
            val reference = recorded.result?.takeIf { it.selectable }?.reference ?: return null
            return reference.takeIf { state.workflow in setOf(LocalWorkflow.ORDERS, LocalWorkflow.CHECKOUT) &&
                it.kind == LocalRecordKind.CUSTOMER_RECEIPT_EVENT && it.parentId != null && it.revision == null &&
                it.id.value == recorded.operationId.value }
        }
        if (recorded.decision != LocalRecordedDecision.APPLIED) return null
        val record = recorded.result?.takeIf { it.selectable } ?: return null
        val reference = record.reference
        val valid = when (originalAction) {
            LocalAction.PAYMENT_CLASSIFICATION_CORRECT -> state.workflow in setOf(LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS) &&
                reference.kind == LocalRecordKind.PAYMENT_CORRECTION_HISTORY && reference.parentId != null && reference.revision == null
            LocalAction.CASH_OPEN, LocalAction.CASH_BEGIN_CLOSE, LocalAction.CASH_CANCEL_CLOSE, LocalAction.CASH_SUBMIT_CLOSE,
            LocalAction.CASH_REVIEW_CLOSE, LocalAction.CASH_ADD_CLOSE_NOTE, LocalAction.CASH_NON_SALE, LocalAction.CASH_RECORD_COUNT,
            LocalAction.CASH_SUBMIT_COUNTED -> state.workflow == LocalWorkflow.CASH &&
                reference.kind == LocalRecordKind.CASH_SESSION && reference.parentId == null && reference.revision != null
            LocalAction.CASH_DROP_TO_SAFE, LocalAction.CASH_RECEIVE_SAFE, LocalAction.CASH_DELIVER_COUNTED -> state.workflow == LocalWorkflow.CASH &&
                reference.kind == LocalRecordKind.TRANSFER && reference.parentId == null && reference.revision != null
            LocalAction.DRAWER_CONFIGURE, LocalAction.CUSTODIAN_CONFIGURE, LocalAction.SAFE_CONFIGURE ->
                state.workflow == LocalWorkflow.CASH && reference.parentId == null && reference.revision != null &&
                    reference.kind == when (originalAction) {
                        LocalAction.DRAWER_CONFIGURE -> LocalRecordKind.DRAWER
                        LocalAction.CUSTODIAN_CONFIGURE -> LocalRecordKind.CUSTODIAN
                        else -> LocalRecordKind.SAFE
                    }
            LocalAction.RETURN_CASE_RECORD, LocalAction.RETURN_CASE_RECEIPT, LocalAction.RETURN_CASE_QUALIFY, LocalAction.RETURN_CASE_ACCEPT ->
                state.workflow == LocalWorkflow.RETURNS && reference.kind == LocalRecordKind.RETURN_CASE &&
                    reference.parentId == null && reference.revision == null
            LocalAction.RECEIVING_APPROVE -> state.workflow == LocalWorkflow.INVENTORY &&
                state.inventorySection == LocalInventorySection.OPENING &&
                reference.kind == LocalRecordKind.RECEIVING_BASIS && reference.parentId == null && reference.revision != null
            LocalAction.OPENING_BULK_PLAN, LocalAction.OPENING_BULK_RECORD_CHUNK -> state.workflow == LocalWorkflow.INVENTORY &&
                state.inventorySection == LocalInventorySection.OPENING &&
                reference.kind == LocalRecordKind.OPENING_BULK_BATCH && reference.revision != null
            LocalAction.OPENING_BULK_COMMIT_NEXT_CHUNK -> state.workflow == LocalWorkflow.INVENTORY &&
                state.inventorySection == LocalInventorySection.OPENING &&
                reference.kind == LocalRecordKind.RECEIPT && reference.parentId == null && reference.revision == null
            LocalAction.PURCHASE_REQUISITION_SUBMIT, LocalAction.PURCHASE_REQUISITION_REVIEW,
            LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER -> state.workflow == LocalWorkflow.PURCHASING &&
                reference.kind == LocalRecordKind.PURCHASE_REQUISITION && reference.parentId == null && reference.revision == null
            LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE -> state.workflow == LocalWorkflow.PURCHASING &&
                reference.kind == LocalRecordKind.REORDER_PLANNING_RULE && reference.parentId == null && reference.revision == null
            LocalAction.PURCHASE_APPROVE -> state.workflow == LocalWorkflow.PURCHASING &&
                reference.kind == LocalRecordKind.PURCHASE && reference.parentId == null && reference.revision == null
            LocalAction.SUPPLIER_INVOICE_RECORD, LocalAction.SUPPLIER_INVOICE_CAPTURE,
            LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE -> state.workflow == LocalWorkflow.PURCHASING &&
                reference.kind == LocalRecordKind.PURCHASE_INVOICE && reference.parentId == null && reference.revision == null
            LocalAction.SUPPLIER_OPENING_RECORD -> state.workflow == LocalWorkflow.PURCHASING &&
                reference.kind == LocalRecordKind.OPENING_SUPPLIER_OBLIGATION && reference.parentId == null && reference.revision == null
            LocalAction.SUPPLIER_RETURN_DISPATCH, LocalAction.SUPPLIER_RETURN_CLAIM_AGREE,
            LocalAction.SUPPLIER_RETURN_REPLACEMENT -> state.workflow == LocalWorkflow.PURCHASING &&
                reference.kind == LocalRecordKind.SUPPLIER_RETURN && reference.parentId == null && reference.revision == null
            LocalAction.PRICE_SET, LocalAction.PRICE_RESET -> state.workflow == LocalWorkflow.CATALOG &&
                reference.kind == LocalRecordKind.PRICE_RULE && reference.parentId != null
            LocalAction.PRICE_POLICY_RECEIVE, LocalAction.PRICE_POLICY_ACTIVATE -> state.workflow == LocalWorkflow.CATALOG &&
                reference.kind == LocalRecordKind.PRICE_POLICY_PUBLICATION && reference.parentId == null && reference.revision == null
            LocalAction.SERIAL_REGISTRATION_ACTIVATE -> state.workflow == LocalWorkflow.CATALOG &&
                reference.kind == LocalRecordKind.SERIAL_REGISTRATION_PUBLICATION && reference.parentId == null && reference.revision == null
            LocalAction.CATALOG_RELEASE_ACTIVATE -> state.workflow == LocalWorkflow.CATALOG &&
                reference.kind == LocalRecordKind.CATALOG_RELEASE_PUBLICATION && reference.parentId == null && reference.revision == null
            LocalAction.PRICE_HISTORY_INDEX -> state.workflow == LocalWorkflow.CATALOG &&
                reference.kind == LocalRecordKind.PRICE_HISTORY_INDEX && reference.parentId == null && reference.revision == null &&
                reference.id == context.session.display.branchId
            LocalAction.COUNT_APPROVE_SURPLUS -> state.workflow == LocalWorkflow.INVENTORY &&
                reference.kind == LocalRecordKind.COUNT_SURPLUS_BASIS && reference.parentId != null && reference.revision != null
            LocalAction.COUNT_CAPTURE, LocalAction.COUNT_POST -> state.workflow == LocalWorkflow.INVENTORY && reference.kind == LocalRecordKind.COUNT
            LocalAction.WAREHOUSE_TRANSFER -> state.workflow == LocalWorkflow.INVENTORY &&
                reference.kind == LocalRecordKind.TRANSFER && reference.parentId == null && reference.revision == null
            LocalAction.ARRIVAL_RECORD, LocalAction.ARRIVAL_QUALIFY, LocalAction.ARRIVAL_REJECT, LocalAction.ARRIVAL_DISPATCH ->
                state.workflow == LocalWorkflow.RECEIVING && reference.kind in setOf(LocalRecordKind.ARRIVAL, LocalRecordKind.ARRIVAL_V2) &&
                    reference.revision != null && reference.parentId == null
            LocalAction.RECEIPT_POST, LocalAction.STOCK_OPENING -> state.workflow in setOf(LocalWorkflow.RECEIVING, LocalWorkflow.INVENTORY) &&
                reference.kind == LocalRecordKind.RECEIPT
            // Inspection returns an inspection ID, not a receipt ID. Re-read the current original
            // receipt/line when retained; never infer a receipt from display text after cold recovery.
            else -> false
        }
        return reference.takeIf { valid }
    }

    private fun recordedReturnStockFollowUp(recorded: LocalOperationResult.Recorded): LocalRecordReference? {
        if (context.state.workflow != LocalWorkflow.RETURNS) return null
        val reference = recordedReturnStockReference(recorded) ?: return null
        return reference.takeIf { context.state.reference?.let { current -> current != reference } != true }
    }

    private fun recordedReturnStockReference(
        recorded: LocalOperationResult.Recorded,
        action: LocalAction? = originalAction,
        expected: OperationId? = context.state.operationId,
    ): LocalRecordReference? {
        if (action != LocalAction.RETURN_STOCK_POST || recorded.decision != LocalRecordedDecision.APPLIED ||
            recorded.operationId != expected) return null
        // Recovery receives this binding only from strict gateway admission of the saved
        // original stock request and exact committed result. Generic display IDs are insufficient.
        val stock = recorded.returnStock ?: return null
        if (stock.operationId != recorded.operationId) return null
        val reference = LocalRecordReference(LocalRecordKind.RETURN_STOCK, stock.returnId, parentId = stock.caseId)
        if (recorded.result?.takeIf { it.selectable }?.reference != reference) return null
        frozen?.let { original ->
            if (original.action != LocalAction.RETURN_STOCK_POST || original.operationId != stock.operationId ||
                original.reference?.let { it != reference } == true) return null
            fun id(field: LocalField): DomainId? =
                (original.values.singleOrNull { it.field == field }?.value as? LocalScalarValue.Identifier)?.value
            val expectedRevision = (original.values.singleOrNull { it.field == LocalField.EXPECTED_DISPOSITION_REVISION }
                ?.value as? LocalScalarValue.Integer)?.value
            if (id(LocalField.SALE_ID) != stock.saleId || id(LocalField.CASE_ID) != stock.caseId ||
                id(LocalField.RETURN_ID) != stock.returnId || id(LocalField.RESTORATION_ID) != stock.restorationId ||
                expectedRevision != stock.expectedDispositionRevision.value) return null
        }
        return reference
    }

    fun acknowledgementUnavailable(problem: LocalServiceProblem) {
        // Keep the known Recorded outcome and any known acknowledgement. A failed follow-up
        // read is not an unknown business outcome or an instruction to acknowledge again.
        context.mutableState.update {
            if (it.recordedAcknowledged) it.copy(page = null, readProblem = problem, pendingLoaded = false)
            else it.copy(acknowledgementProblem = problem, pendingLoaded = false)
        }
        context.permissionFailure(problem)
    }

    fun applyOperation(expected: OperationId, result: LocalOperationResult) {
        val state = context.state
        val retained = (state.operation as? LocalOperationResult.Recorded)?.takeIf { it.operationId == expected }
        val retired = state.operationRead?.takeIf { state.operationId == expected && it.recorded }
        if (retired != null && result !is LocalOperationResult.Recorded) {
            // A failed protected reread does not undo the earlier known durable result. Keep
            // only its original identity/knowledge, never restore the old returned details.
            val problem = (result as? LocalOperationResult.Unresolved)?.problem ?: LocalServiceProblem.UNAVAILABLE
            context.mutableState.update { it.copy(operation = LocalOperationResult.Unresolved(expected, problem),
                operationRead = retired.copy(problem = problem), pendingLoaded = false) }
            context.permissionFailure(problem)
            return
        }
        if (retained != null && result !is LocalOperationResult.Recorded) {
            // A later failed read cannot undo a known durable result or suggest repeating money.
            acknowledgementUnavailable((result as? LocalOperationResult.Unresolved)?.problem ?: LocalServiceProblem.UNAVAILABLE)
            return
        }
        if (!matchesOperation(expected, result, originalAction)) {
            unresolved(expected)
            return
        }
        when (result) {
            is LocalOperationResult.Recorded -> {
                frozen = null
                context.mutableState.update { cur -> cur.copy(operation = result.copy(result = result.result?.let { it.copy(values = it.values.toList()) },
                    food = result.food?.let { it.copy(portions = it.portions.toList()) }),
                    form = null, formInput = null, openingCounts = null, issue = null, page = null, priceDraft = null, pricePreview = null, foodPricePreview = null, foodPricePreviewProblem = null,
                    operationRead = null, stageUncertain = false,
                    recordedAcknowledged = false, acknowledgementProblem = null,
                    pending = cur.pending.map { if (it.operationId == expected) it.copy(
                        phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED, recordedDecision = result.decision, submitAllowed = false) else it },
                    pendingLoaded = false) }
            }
            is LocalOperationResult.Pending -> context.mutableState.update { it.copy(
                operation = result.copy(operation = result.operation.copy(summary = result.operation.summary.toList())),
                operationRead = null, stageUncertain = false) }
            is LocalOperationResult.Unresolved -> {
                context.mutableState.update { it.copy(operation = result, operationRead = null) }
                context.permissionFailure(result.problem)
            }
        }
    }

    fun matchesOperation(expected: OperationId, result: LocalOperationResult, action: LocalAction?): Boolean {
        val actual = when (result) {
            is LocalOperationResult.Recorded -> result.operationId
            is LocalOperationResult.Pending -> result.operation.operationId
            is LocalOperationResult.Unresolved -> result.operationId
        }
        if (actual != expected || result is LocalOperationResult.Pending && action != null && result.operation.action != action ||
            result is LocalOperationResult.Recorded && result.originalAction != null && result.originalAction != action ||
            context.invoiceAction?.let { expectedAction -> action != expectedAction ||
                !result.isInvoiceUiResult(expectedAction, requireOriginalAction = true) } == true ||
            context.paymentCorrectionsOnly && !result.isPaymentCorrectionUiResult() ||
            context.foodChecksOnly && !result.isFoodCheckUiResult(action, frozen) ||
            context.foodCashFinancialOnly && (action !in foodCashFinancialUiActions || !result.isFoodCashFinancialUiResult(action, frozen) ||
                result is LocalOperationResult.Recorded && result.foodCashFinancial?.originalActorId != context.session.display.actorId) ||
            context.foodTableAssignmentsOnly && (action != LocalAction.FOOD_ASSIGN_TABLE || !result.isFoodTableAssignmentUiResult(action, frozen))) return false
        if (result is LocalOperationResult.Recorded &&
            (result.returnStock != null && action != LocalAction.RETURN_STOCK_POST ||
                action == LocalAction.RETURN_STOCK_POST && result.decision == LocalRecordedDecision.APPLIED &&
                recordedReturnStockReference(result, action, expected) == null)) return false
        // Match still-frozen input before releasing it. Cold recovery instead uses the
        // gateway's validated immutable saved-request/result binding.
        return true
    }

    fun unresolved(id: OperationId, staging: Boolean = false) {
        val state = context.state
        state.operationRead?.takeIf { it.recorded && state.operationId == id }?.let { retired ->
            context.mutableState.update { it.copy(operation = LocalOperationResult.Unresolved(id, LocalServiceProblem.UNAVAILABLE),
                operationRead = retired.copy(problem = LocalServiceProblem.UNAVAILABLE), pendingLoaded = false) }
            return
        }
        if ((state.operation as? LocalOperationResult.Recorded)?.operationId == id) {
            acknowledgementUnavailable(LocalServiceProblem.UNAVAILABLE)
            return
        }
        context.mutableState.update { it.copy(operationId = id,
            operation = LocalOperationResult.Unresolved(id, LocalServiceProblem.UNAVAILABLE), operationRead = null,
            stageUncertain = it.stageUncertain || staging, pendingLoaded = false) }
    }
}
