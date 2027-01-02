package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.NavigationToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Shared controller collaborators passed to cohesive workflow coordinators. */
internal class WorkflowCoordinatorContext(
    val runtime: UkkeraRuntime,
    val session: BranchUiSession,
    val gateway: LocalWorkflowGateway,
    val owner: NavigationToken,
    val scope: CoroutineScope,
    val mutableState: MutableStateFlow<LocalWorkspaceState>,
    val isCurrent: () -> Boolean,
    val isActivationCurrent: (Long) -> Boolean,
    val isTicketCurrent: (WorkflowRequestTicket) -> Boolean,
    val currentActivation: () -> Long,
    val currentWork: () -> Job?,
    val acceptsEntry: (NavigationToken) -> Boolean,
    val accepts: (NavigationToken) -> Boolean,
    val acceptsEdit: (NavigationToken) -> Boolean,
    val blocksParentWork: () -> Boolean,
    val syncGuard: () -> Unit,
    val permissionFailure: (LocalServiceProblem) -> Unit,
    val readUnavailable: (LocalServiceProblem) -> Unit,
    val deactivatePhysical: () -> Unit,
    val activateRetailPhysical: (LocalWorkflow, LocalRecordReference?, LocalFoodUiQuery) -> Unit,
    val activateSupplierPhysical: () -> Unit,
    val load: (String?, Boolean) -> Unit,
    val currentQuery: (String?) -> LocalWorkflowQuery,
    val runWork: (LocalWorkBusy, CharArray?, suspend (WorkflowRequestTicket) -> Unit) -> Unit,
    val isFastRegisterPausingBackgroundPoll: () -> Boolean = { false },
) {
    val state: LocalWorkspaceState get() = mutableState.value
    val fastRegisterPausesBackgroundPoll: Boolean get() = isFastRegisterPausingBackgroundPoll()
    val modePolicy: WorkspaceModePolicy get() = session.display.workspaceMode.policy
    val invoiceAction: LocalAction? get() = modePolicy.invoiceAction
    val invoiceOnly: Boolean get() = modePolicy.isInvoiceOnly
    val invoiceMatchingOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY
    val paymentCorrectionsOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY
    val customerReceiptsOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY
    val foodChecksOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY
    val foodCashFinancialOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY
    val foodTableAssignmentsOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY
    val documentaryOnly: Boolean get() = paymentCorrectionsOnly || customerReceiptsOnly
    val nonphysicalOnly: Boolean get() = modePolicy.isNonphysicalOnly
}

/**
 * Cohesive internal coordinator owned by [LocalWorkflowController] for read-query selection,
 * protected page/pending loading, live read subscriptions, deferred read adoption, automatic
 * restart throttling, and deep defensive page snapshotting.
 */
internal class WorkflowLiveReadCoordinator(
    private val context: WorkflowCoordinatorContext,
    private val stateFlow: StateFlow<LocalWorkspaceState>,
    private val retailPhysical: LocalRetailPhysicalController,
    private val supplierPhysical: LocalSupplierCashController,
    private val applyFoodPage: (LocalWorkflowQuery, LocalWorkflowPage) -> Unit,
    private val refreshFood: (NavigationToken, Boolean) -> Unit,
    private val nextBranchReportPage: (NavigationToken) -> Unit,
    private val restartBranchReport: (NavigationToken) -> Unit,
    private val clearPurchasingDocuments: () -> Unit,
    private val documentaryCurrent: () -> Boolean,
    private val readPurchasingDocumentSources: suspend (WorkflowRequestTicket) -> Unit,
    private val currentFrozen: () -> LocalCommandIntent?,
    private val invoiceWorkspaceCompatible: () -> Boolean,
    private val foodCheckWorkspaceCompatible: () -> Boolean,
    private val customerReceiptWorkspaceCompatible: () -> Boolean,
) {
    private data class LiveReadSelection(val generation: Long, val query: LocalWorkflowQuery)

    private var liveReadUpdates: Job? = null
    private val liveReadSelection = MutableStateFlow<LiveReadSelection?>(null)
    private var liveReadGeneration = 0L
    private var visibleReadQuery: LocalWorkflowQuery? = null
    private var deferredReadUpdate: Pair<LocalWorkflowQuery, LocalWorkflowReadUpdate>? = null
    private var deferredBranchVersionRefresh: Boolean = false
    private var consecutiveRestartRequiredCount = 0
    private var acceptedBranchDataVersion: Long = -1L

    fun isStaleFor(version: Long): Boolean = acceptedBranchDataVersion in 0L until version

    fun recordAcceptedVersion(version: Long) {
        acceptedBranchDataVersion = version
    }

    fun startLiveReadUpdates(activationEpoch: Long) {
        val views = context.gateway as? LocalWorkflowLiveViews
        liveReadUpdates?.cancel()
        liveReadUpdates = context.scope.launch {
            coroutineScope {
                // A deferred replacement must be adopted once its form/native owner releases
                // the workspace, even if no further network notification arrives.
                launch { stateFlow.collect { applyDeferredReadUpdate() } }
                // Immediately refresh the visible active tab whenever any Master mutation bumps
                // runtime.branchDataVersion, or defer cleanly while a form/draft owns the workspace.
                launch {
                    context.runtime.branchDataVersion.drop(1).collect { version ->
                        currentCoroutineContext().ensureActive()
                        if (!context.isActivationCurrent(activationEpoch) ||
                            !context.runtime.navigator.isActiveEntry(context.owner)
                        ) return@collect
                        if (!isStaleFor(version)) return@collect
                        if (canAdoptLiveRead()) {
                            refreshInPlace()
                        } else {
                            deferredBranchVersionRefresh = true
                            if (!context.state.liveUpdatesDeferred) {
                                context.mutableState.update { it.copy(liveUpdatesDeferred = true) }
                            }
                        }
                    }
                }
                if (views != null) {
                    liveReadSelection.collectLatest { selection ->
                        if (selection == null) return@collectLatest
                        val query = selection.query
                        views.readUpdates(query, pollingAllowed = {
                            when (query.workflow) {
                                LocalWorkflow.ORDERS, LocalWorkflow.CHECKOUT -> checkoutCanPoll()
                                else -> !context.state.working && !context.blocksParentWork() &&
                                    context.state.form == null && context.state.formInput == null &&
                                    !context.state.formFrozen
                            }
                        }).collect { update ->
                            currentCoroutineContext().ensureActive()
                            if (!context.isActivationCurrent(activationEpoch) ||
                                !context.runtime.navigator.isActiveEntry(context.owner) ||
                                liveReadSelection.value != selection
                            ) return@collect
                            when (update) {
                                is LocalWorkflowReadUpdate.Unavailable -> {
                                    deferredReadUpdate = null
                                    deferredBranchVersionRefresh = false
                                    // Preserve entered forms and original recovery/physical state.
                                    // An unavailable projection never becomes an empty/zero record.
                                    context.mutableState.update { it.copy(page = null, readProblem = update.problem,
                                        foodPricePreview = null, foodPricePreviewProblem = null, liveUpdatesDeferred = false) }
                                    context.permissionFailure(update.problem)
                                }
                                else -> {
                                    val owned = when (update) {
                                        is LocalWorkflowReadUpdate.Available -> LocalWorkflowReadUpdate.Available(snapshotPage(update.page))
                                        else -> update
                                    }
                                    deferredReadUpdate = query to owned
                                    if (!applyDeferredReadUpdate() && !context.state.liveUpdatesDeferred)
                                        context.mutableState.update { it.copy(liveUpdatesDeferred = true) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkoutCanPoll(): Boolean {
        if (context.fastRegisterPausesBackgroundPoll) return false
        val checkout = context.state
        val payment = retailPhysical.state.value
        return !checkout.working && checkout.form == null && checkout.formInput == null &&
            !payment.working && payment.preview == null && payment.instruction == null &&
            payment.selected?.let { !it.dispatched && !it.recorded } != true
    }

    fun canAdoptLiveRead(): Boolean = context.isCurrent() && context.runtime.navigator.isActiveEntry(context.owner) &&
        context.session.lifecycle?.value?.let { it == LocalSessionLifecycle.ACTIVE } != false && !context.state.working &&
        !context.state.attachmentReviewRequired && !context.blocksParentWork() &&
        context.state.actionApproval == null &&
        context.state.form == null && context.state.formInput == null && !context.state.formFrozen &&
        context.state.referencePicker == null && !context.state.purchasingDocuments.hasDraft

    /** Returns false only when a genuine current owner requires deferral. */
    fun applyDeferredReadUpdate(): Boolean {
        val retained = deferredReadUpdate
        if (retained == null) {
            if (!deferredBranchVersionRefresh) return true
            if (!context.isCurrent()) return true
            if (!canAdoptLiveRead()) return false
            deferredBranchVersionRefresh = false
            if (isStaleFor(context.runtime.branchDataVersion.value)) {
                refreshInPlace()
            } else if (context.state.liveUpdatesDeferred) {
                context.mutableState.update { it.copy(liveUpdatesDeferred = false) }
            }
            return true
        }
        if (!context.isCurrent() || liveReadSelection.value?.query != retained.first) return true
        if (!canAdoptLiveRead()) return false
        deferredReadUpdate = null // Linearize before applyPage invokes child guard callbacks.
        deferredBranchVersionRefresh = false
        if (context.state.liveUpdatesDeferred) {
            context.mutableState.update { it.copy(liveUpdatesDeferred = false) }
        }
        when (val update = retained.second) {
            is LocalWorkflowReadUpdate.Available -> {
                consecutiveRestartRequiredCount = 0
                applyPage(retained.first, update.page)
            }
            LocalWorkflowReadUpdate.RestartRequired -> {
                if (consecutiveRestartRequiredCount >= MAX_AUTOMATIC_RESTART_RETRIES) {
                    visibleReadQuery = null
                    liveReadSelection.value = null
                    context.readUnavailable(LocalServiceProblem.READ_RESTART_REQUIRED)
                } else {
                    consecutiveRestartRequiredCount++
                    val root = retained.first.rootReadSelection()
                    liveReadSelection.value = null
                    context.mutableState.update {
                        it.copy(
                            branchReportQuery = root.branchReport ?: it.branchReportQuery,
                            foodQuery = root.food ?: it.foodQuery,
                            page = null,
                            readProblem = null,
                        )
                    }
                    load(null, automaticRestart = true) // Protected read only; never stages, submits, acknowledges or acts physically.
                }
            }
            is LocalWorkflowReadUpdate.Unavailable -> Unit // Applied immediately above, never deferred.
        }
        return true
    }

    fun onSessionInactive() {
        liveReadSelection.value = null
        deferredReadUpdate = null
        deferredBranchVersionRefresh = false
    }

    fun cancelUpdates() {
        liveReadUpdates?.cancel()
        liveReadUpdates = null
    }

    fun resetOnDeactivate() {
        liveReadSelection.value = null
        visibleReadQuery = null
        deferredReadUpdate = null
        deferredBranchVersionRefresh = false
        consecutiveRestartRequiredCount = 0
        acceptedBranchDataVersion = -1L
    }

    fun clearOnDenied() {
        visibleReadQuery = null
        liveReadSelection.value = null
        deferredReadUpdate = null
        deferredBranchVersionRefresh = false
    }

    fun onPageAccepted(query: LocalWorkflowQuery) {
        deferredReadUpdate = null
        deferredBranchVersionRefresh = false
        visibleReadQuery = query
        acceptedBranchDataVersion = context.runtime.branchDataVersion.value
    }

    fun onReadingWorkCompleted() {
        if (context.gateway is LocalWorkflowLiveViews &&
            context.session.lifecycle?.value?.let { it == LocalSessionLifecycle.ACTIVE } != false
        ) {
            liveReadSelection.value = visibleReadQuery?.let { LiveReadSelection(++liveReadGeneration, it) }
        }
    }

    fun changeSearch(value: String, token: NavigationToken) {
        val state = context.state
        if (state.workflow == LocalWorkflow.REPORTS || state.workflow.usesFoodQueries) return
        if (state.workflow == LocalWorkflow.INVENTORY && state.inventorySection == LocalInventorySection.SETUP) return
        if (context.accepts(token) && !state.working && state.form == null && !state.formFrozen && value.length <= 256) {
            supplierPhysical.deactivate()
            val wasManagerContext = state.managerOrderContext
            val receiptSelectorChanged = value != state.search &&
                (value.startsWith("customer-receipt:") || value.startsWith("customer-receipt-event:") ||
                    state.search.startsWith("customer-receipt:") || state.search.startsWith("customer-receipt-event:"))
            val managerSelectorChanged = value != state.search &&
                (wasManagerContext || state.workflow.isManagerOrderContext(value))
            val transferSelectorChanged = context.session.display.workspaceMode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY &&
                value != state.search && (value.startsWith("sku:") || value.startsWith("transfer:"))
            val correctionSelectorChanged = context.paymentCorrectionsOnly && value != state.search
            if (state.workflow == LocalWorkflow.CASH || managerSelectorChanged || receiptSelectorChanged || correctionSelectorChanged) {
                retailPhysical.deactivate()
            }
            context.mutableState.update { cur -> cur.copy(search = value,
                reference = if (cur.workflow == LocalWorkflow.CASH || cur.workflow == LocalWorkflow.EXCEPTIONS || managerSelectorChanged || receiptSelectorChanged || transferSelectorChanged || correctionSelectorChanged)
                    null else cur.reference,
                page = cur.page.takeUnless { managerSelectorChanged || receiptSelectorChanged || transferSelectorChanged || correctionSelectorChanged },
                priceDraft = cur.priceDraft.takeUnless { managerSelectorChanged || receiptSelectorChanged },
                pricePreview = cur.pricePreview.takeUnless { managerSelectorChanged || receiptSelectorChanged },
                readProblem = cur.readProblem.takeUnless { managerSelectorChanged || receiptSelectorChanged || correctionSelectorChanged }) }
            if (wasManagerContext && !context.state.managerOrderContext)
                context.activateRetailPhysical(context.state.workflow, context.state.reference, context.state.foodQuery)
        }
    }

    /**
     * Atomically applies a quick-control lookup selector, clearing any previously selected
     * record reference and stale page before issuing a fresh Master-authorized read.
     */
    fun applyQuickSelector(value: String, token: NavigationToken) {
        val state = context.state
        if (state.workflow == LocalWorkflow.REPORTS || state.workflow.usesFoodQueries) return
        if (state.workflow == LocalWorkflow.INVENTORY &&
            state.inventorySection !in setOf(LocalInventorySection.QUANTITIES, LocalInventorySection.COSTS)
        ) return
        if (context.paymentCorrectionsOnly && value.isNotEmpty() && !value.startsWith("payment-correction:")) return
        if (context.customerReceiptsOnly && value.isNotEmpty() &&
            !value.startsWith("customer-receipt:") && !value.startsWith("customer-receipt-event:")
        ) return
        if (!context.accepts(token) || state.working || state.form != null || state.formFrozen || value.length > 256) return
        context.deactivatePhysical()
        context.mutableState.update { it.copy(
            search = value, reference = null, page = null, priceDraft = null, pricePreview = null, readProblem = null,
            reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
        ) }
        if (context.state.workflow != LocalWorkflow.CASH && !context.state.managerOrderContext &&
            !value.startsWith("customer-receipt:") && !value.startsWith("customer-receipt-event:") && !value.startsWith("payment-correction:")
        ) {
            context.activateRetailPhysical(context.state.workflow, null, context.state.foodQuery)
        }
        load(null)
    }

    fun selectWorkflow(workflow: LocalWorkflow, token: NavigationToken) {
        val state = context.state
        if (!context.modePolicy.activationAllowed(workflow, null, null)) return
        if (context.session.display.workspaceMode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY && workflow != LocalWorkflow.INVENTORY) return
        if (!context.accepts(token) || state.working || state.form != null || state.formFrozen || workflow == state.workflow) return
        context.deactivatePhysical()
        clearPurchasingDocuments()
        context.mutableState.update { it.copy(workflow = workflow, search = "", reference = null, operation = null, operationId = null,
            page = null, readProblem = null,
            reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
            originalLookupInput = "", originalLookupProblem = null,
            priceDraft = null, pricePreview = null, foodPricePreview = null, foodPricePreviewProblem = null, branchReportQuery = LocalBranchReportQuery(LocalBranchReportSection.CASH_SESSIONS),
            foodQuery = workflow.defaultFoodQuery(), kitchenBoardOrigin = null, foodUnavailable = null, purchasingQuery = LocalPurchasingUiQuery(), returnQuery = context.modePolicy.defaultReturnQuery(),
            cashQuery = LocalCashUiQuery(), inventorySection = LocalInventorySection.QUANTITIES) }
        context.activateRetailPhysical(workflow, null, context.state.foodQuery)
        context.activateSupplierPhysical()
        load()
    }

    fun refresh(token: NavigationToken, nextPage: Boolean = false) {
        val state = context.state
        if (state.workflow.usesFoodQueries) { refreshFood(token, nextPage); return }
        if (state.workflow == LocalWorkflow.REPORTS) {
            if (nextPage) nextBranchReportPage(token) else restartBranchReport(token)
            return
        }
        if (!context.accepts(token) || state.working || state.form != null || state.formFrozen) return
        val cursor = if (nextPage) state.page?.nextCursor ?: return else null
        load(cursor)
    }

    fun selectPurchasing(query: LocalPurchasingUiQuery, token: NavigationToken) {
        val state = context.state
        if (context.invoiceOnly && query.section !in invoiceUiSections) return
        if (state.workflow != LocalWorkflow.PURCHASING || !context.accepts(token) || state.working ||
            state.form != null || state.formFrozen) return
        val changedSection = query.section != state.purchasingQuery.section
        context.deactivatePhysical()
        if (changedSection) clearPurchasingDocuments()
        context.mutableState.update { cur -> cur.copy(purchasingQuery = query,
            search = if (changedSection) "" else cur.search, reference = if (changedSection) null else cur.reference,
            page = cur.page.takeUnless { context.invoiceOnly && changedSection }) }
        context.activateSupplierPhysical()
        load()
    }

    fun selectCash(query: LocalCashUiQuery, token: NavigationToken) {
        val state = context.state
        if (state.workflow != LocalWorkflow.CASH || !context.accepts(token) || state.working ||
            state.form != null || state.formFrozen) return
        val changedSection = query.section != state.cashQuery.section
        supplierPhysical.deactivate()
        context.mutableState.update { it.copy(cashQuery = query,
            search = if (changedSection) "" else it.search, reference = if (changedSection) null else it.reference) }
        load()
    }

    fun selectInventory(section: LocalInventorySection, token: NavigationToken) {
        val state = context.state
        if (context.session.display.workspaceMode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY &&
            section !in setOf(LocalInventorySection.QUANTITIES, LocalInventorySection.COSTS)) return
        if (state.workflow != LocalWorkflow.INVENTORY || !context.accepts(token) || state.working ||
            state.form != null || state.formFrozen) return
        val reference = state.reference
        val quantityOrCost = setOf(LocalInventorySection.QUANTITIES, LocalInventorySection.COSTS)
        val sku = if (state.inventorySection in quantityOrCost && section in quantityOrCost) when (reference?.kind) {
            LocalRecordKind.SKU -> reference.id
            LocalRecordKind.STOCK_CUT -> reference.parentId
            else -> null
        } else null
        val transfer = if (context.session.display.workspaceMode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY &&
            state.inventorySection in quantityOrCost && section in quantityOrCost) {
            reference?.takeIf { it.kind == LocalRecordKind.TRANSFER } ?: state.page?.records?.singleOrNull {
                it.reference.kind == LocalRecordKind.TRANSFER && it.reference.parentId == null && it.reference.revision == null &&
                    state.search == "transfer:${it.reference.id.value}"
            }?.reference
        } else null
        supplierPhysical.deactivate()
        context.mutableState.update { cur -> cur.copy(inventorySection = section, search = "",
            reference = transfer ?: sku?.let { LocalRecordReference(LocalRecordKind.SKU, it) }) }
        load()
    }

    fun browseCashSafes(token: NavigationToken) {
        val state = context.state
        if (state.workflow != LocalWorkflow.CASH || !context.accepts(token) || state.working ||
            state.form != null || state.formFrozen) return
        supplierPhysical.deactivate()
        context.mutableState.update { it.copy(cashQuery = it.cashQuery.copy(section = LocalCashSection.MY_CASH, showCounts = false),
            search = "safes", reference = null) }
        load()
    }

    fun selectRecord(reference: LocalRecordReference?, token: NavigationToken) {
        val state = context.state
        if (context.invoiceOnly && (reference?.isInvoiceUiSelection(state.purchasingQuery.section) == false ||
                state.operationId != null && !state.recordedAcknowledged || currentFrozen() != null)) return
        if (context.customerReceiptsOnly && reference?.isCustomerReceiptUiSelection() == false) return
        if (context.paymentCorrectionsOnly && reference?.isPaymentCorrectionUiSelection() == false) return
        if (state.managerOrderContext) {
            val unresolved = state.operation as? LocalOperationResult.Unresolved
            val frozenClear = unresolved != null && unresolved.operationId == state.operationId
            if (reference != null || !context.accepts(token) || state.working || state.form != null ||
                state.formFrozen && !frozenClear) return
            context.deactivatePhysical()
            context.mutableState.update { it.copy(reference = null) }
            load()
            return
        }
        if (state.workflow == LocalWorkflow.REPORTS || state.workflow.usesFoodQueries) return
        if (!context.accepts(token) || state.working || state.form != null || state.formFrozen) return
        if (reference != null && state.page?.records?.none { it.reference == reference && it.selectable } != false) return
        context.deactivatePhysical()
        val returnSection = if (reference?.kind in setOf(LocalRecordKind.SALE, LocalRecordKind.RETURN_RECEIPT_PORTION, LocalRecordKind.DEPOSIT))
            LocalReturnSection.RECEIPTS else if (reference?.kind in setOf(LocalRecordKind.RETURN_CASE, LocalRecordKind.RETURN_CASE_HISTORY,
                LocalRecordKind.RETURN_FINANCE, LocalRecordKind.RETURN_STOCK))
            LocalReturnSection.CASES else state.returnQuery.section
        context.mutableState.update { cur -> cur.copy(reference = reference, operation = null, operationId = null, priceDraft = null, pricePreview = null, foodPricePreview = null, foodPricePreviewProblem = null,
            page = cur.page.takeUnless { context.documentaryOnly || context.invoiceMatchingOnly },
            returnQuery = cur.returnQuery.copy(section = returnSection),
            search = if (context.documentaryOnly || cur.workflow == LocalWorkflow.CASH ||
                context.session.display.workspaceMode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY) "" else cur.search,
            cashQuery = if (cur.workflow == LocalWorkflow.CASH) cur.cashQuery.copy(section = when (reference?.kind) {
                LocalRecordKind.CASH_SESSION -> if (cur.cashQuery.section == LocalCashSection.CLOSED_REVIEW) LocalCashSection.CLOSED_REVIEW else LocalCashSection.OWN_SESSION
                LocalRecordKind.TRANSFER -> LocalCashSection.TRANSFER
                else -> LocalCashSection.MY_CASH
            }, showCounts = false) else cur.cashQuery) }
        context.activateRetailPhysical(context.state.workflow, reference, context.state.foodQuery)
        context.activateSupplierPhysical()
        load()
    }

    fun selectReturns(query: LocalReturnUiQuery, token: NavigationToken) {
        val state = context.state
        if (context.customerReceiptsOnly && query.section != LocalReturnSection.RECEIPTS) return
        if (state.workflow != LocalWorkflow.RETURNS || !context.accepts(token) || state.working ||
            state.form != null || state.formFrozen) return
        context.deactivatePhysical()
        context.mutableState.update { it.copy(returnQuery = query, search = "", reference = null) }
        context.activateRetailPhysical(context.state.workflow, null, context.state.foodQuery)
        context.activateSupplierPhysical()
        load()
    }

    /** Only a gateway-validated progress target opens this existing collection/finalization page. */
    fun openRetailCollection(token: NavigationToken) {
        val state = context.state
        if (context.nonphysicalOnly) return
        if (state.managerOrderContext || !context.accepts(token) || state.working || state.form != null || state.formFrozen ||
            state.workflow !in retailWorkflows || state.workflow == LocalWorkflow.RETURNS) return
        val id = retailPhysical.collectionToOpen(token) ?: return
        val food = retailPhysical.collectionSubjectToOpen(token) == LocalPaymentSubject.FOOD
        val reference = if (food) null else LocalRecordReference(LocalRecordKind.COLLECTION, id)
        val workflow = if (food) LocalWorkflow.FOOD else if (state.workflow == LocalWorkflow.EXCEPTIONS) LocalWorkflow.ORDERS else state.workflow
        context.deactivatePhysical()
        context.mutableState.update { it.copy(workflow = workflow, reference = reference, search = "", operationId = null, operation = null,
            page = null, readProblem = null,
            reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
            foodUnavailable = null,
            foodQuery = if (food) LocalFoodUiQuery.Collection(id) else it.foodQuery, priceDraft = null, pricePreview = null) }
        context.activateRetailPhysical(workflow, reference, context.state.foodQuery)
        context.activateSupplierPhysical()
        load()
    }

    fun refreshPending(token: NavigationToken, nextPage: Boolean = false) {
        val state = context.state
        if (state.managerOrderReview || !context.accepts(token) || state.working || state.form?.dirty == true && !state.formFrozen) return
        val cursor = if (nextPage) state.pendingCursor ?: return else null
        readPending(cursor)
    }

    fun readPending(cursor: String?) {
        context.mutableState.update { it.copy(pendingProblem = null) }
        context.runWork(LocalWorkBusy.PENDING, null) { ticket ->
            val result = context.gateway.pending(cursor)
            currentCoroutineContext().ensureActive()
            if (context.isTicketCurrent(ticket)) applyPending(result, cursor)
        }
    }

    /** Refresh and post-acknowledgement reads must preserve the same section selectors. */
    fun currentQuery(cursor: String? = null): LocalWorkflowQuery {
        val current = context.state
        return LocalWorkflowQuery(current.workflow, current.search, current.reference, cursor, current.pricePreview,
            branchReport = current.branchReportQuery.takeIf { current.workflow == LocalWorkflow.REPORTS },
            food = current.foodQuery.takeIf { current.workflow.usesFoodQueries },
            purchasing = current.purchasingQuery.takeIf { current.workflow == LocalWorkflow.PURCHASING },
            returns = current.returnQuery.takeIf { current.workflow == LocalWorkflow.RETURNS },
            cash = current.cashQuery.takeIf { current.workflow == LocalWorkflow.CASH },
            inventory = current.inventorySection.takeIf { current.workflow == LocalWorkflow.INVENTORY })
    }

    fun load(cursor: String? = null, automaticRestart: Boolean = false) {
        if (!invoiceWorkspaceCompatible()) return
        if (!foodCheckWorkspaceCompatible()) return // Preserve unrelated retained originals without invoking this profile.
        if (!automaticRestart) consecutiveRestartRequiredCount = 0
        val query = currentQuery(cursor)
        val sameWorkflowRefresh = visibleReadQuery?.workflow == query.workflow &&
            query.workflow != LocalWorkflow.REPORTS &&
            !query.workflow.isManagerOrderReview(query.search)
        liveReadSelection.value = null // Fence an old selector before any read can suspend.
        visibleReadQuery = query
        deferredReadUpdate = null
        deferredBranchVersionRefresh = false
        if (!customerReceiptWorkspaceCompatible()) { context.readUnavailable(LocalServiceProblem.INVALID_INPUT); return }
        if (context.paymentCorrectionsOnly && !query.isPaymentCorrectionUiQuery()) { context.readUnavailable(LocalServiceProblem.INVALID_INPUT); return }
        supplierPhysical.deactivate()
        if (query.workflow.isManagerOrderContext(query.search)) retailPhysical.deactivate()
        context.mutableState.update { it.copy(page = null, foodPricePreview = null, foodPricePreviewProblem = null, readProblem = null,
            reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
            form = null, openingCounts = null, referencePicker = null, issue = null,
            stageProblem = null,
            pending = if (sameWorkflowRefresh) it.pending else emptyList(),
            pendingLoaded = if (sameWorkflowRefresh) it.pendingLoaded else false,
            pendingProblem = null,
            pendingCursor = if (sameWorkflowRefresh) it.pendingCursor else null,
            pendingPageIsFirst = if (sameWorkflowRefresh) it.pendingPageIsFirst else true,
            foodUnavailable = null, liveUpdatesDeferred = false) }
        val reportQuery = query.branchReport
        if (query.workflow == LocalWorkflow.REPORTS && reportQuery?.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS &&
            reportQuery.selectedSaleId == null) {
            context.mutableState.update { it.copy(reconnectingFromOffline = false) }
            context.syncGuard()
            return
        }
        executeProtectedRead(query)
    }

    /**
     * Re-fetches fresh `pending()` + `read(query)` under [LocalWorkBusy.READING] WITHOUT clearing
     * `page = null` (eliminating skeleton flash on tab resume), atomically swapping the page via
     * [applyPage] and clearing `page = null` ONLY on [LocalReadResult.Unavailable].
     */
    fun refreshInPlace() {
        if (!invoiceWorkspaceCompatible()) return
        if (!foodCheckWorkspaceCompatible()) return
        if (!customerReceiptWorkspaceCompatible()) { context.readUnavailable(LocalServiceProblem.INVALID_INPUT); return }
        if (context.state.working || context.blocksParentWork()) return
        if (context.state.workflow == LocalWorkflow.REPORTS &&
            (context.state.branchReportQuery.after != null || context.state.branchReportQuery.expectedBranchRevision != null)
        ) {
            context.mutableState.update {
                it.copy(branchReportQuery = it.branchReportQuery.copy(after = null, expectedBranchRevision = null))
            }
        }
        val query = currentQuery(null)
        if (context.paymentCorrectionsOnly && !query.isPaymentCorrectionUiQuery()) {
            context.readUnavailable(LocalServiceProblem.INVALID_INPUT)
            return
        }
        val reportQuery = query.branchReport
        if (query.workflow == LocalWorkflow.REPORTS && reportQuery?.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS &&
            reportQuery.selectedSaleId == null
        ) {
            return
        }
        consecutiveRestartRequiredCount = 0
        liveReadSelection.value = null // Fence an old selector before any read can suspend.
        visibleReadQuery = query
        deferredReadUpdate = null
        deferredBranchVersionRefresh = false
        if (context.state.readProblem != null || context.state.liveUpdatesDeferred || context.state.pendingProblem != null) {
            context.mutableState.update {
                it.copy(
                    readProblem = null,
                    reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
                    pendingProblem = null,
                    liveUpdatesDeferred = false,
                )
            }
        }
        executeProtectedRead(query)
    }

    private fun executeProtectedRead(query: LocalWorkflowQuery) {
        context.runWork(LocalWorkBusy.READING, null) { ticket ->
            if (query.workflow != LocalWorkflow.REPORTS && !query.workflow.isManagerOrderReview(query.search)) {
                val pending = try { context.gateway.pending() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
                currentCoroutineContext().ensureActive()
                if (!context.isTicketCurrent(ticket)) return@runWork
                applyPending(pending, null)
            }
            if (!context.isTicketCurrent(ticket)) return@runWork
            val result = try { context.gateway.read(query) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket)) return@runWork
            when (result) {
                is LocalReadResult.Available -> {
                    consecutiveRestartRequiredCount = 0
                    applyPage(query, result.page)
                }
                is LocalReadResult.Unavailable -> {
                    if (result.problem == LocalServiceProblem.READ_RESTART_REQUIRED) {
                        if (consecutiveRestartRequiredCount < MAX_AUTOMATIC_RESTART_RETRIES) {
                            deferredReadUpdate = query to LocalWorkflowReadUpdate.RestartRequired
                        } else {
                            visibleReadQuery = null
                            liveReadSelection.value = null
                        }
                    }
                    context.readUnavailable(result.problem)
                }
            }
            if (context.isTicketCurrent(ticket) && documentaryCurrent()) readPurchasingDocumentSources(ticket)
        }
    }

    fun applyPage(query: LocalWorkflowQuery, page: LocalWorkflowPage) {
        if (context.invoiceAction?.let { action -> query.workflow != LocalWorkflow.PURCHASING ||
                query.purchasing?.section?.let { page.isInvoiceUiPage(it, action, query.reference) } != true } == true) {
            context.readUnavailable(LocalServiceProblem.UNAVAILABLE)
            return
        }
        if (context.paymentCorrectionsOnly && !page.matchesPaymentCorrectionUiPage(query)) {
            context.readUnavailable(LocalServiceProblem.UNAVAILABLE)
            return
        }
        if (query.workflow.usesFoodQueries) { applyFoodPage(query, page); return }
        if (query.workflow == LocalWorkflow.REPORTS) { applyBranchReportPage(query, page); return }
        val controls = page.priceControls
        val preview = query.pricePreview
        page.returnRights?.let { rights ->
            val display = context.session.display
            if (rights.selection != query.reference || rights.companyId != display.companyId || rights.branchId != display.branchId) {
                context.readUnavailable(LocalServiceProblem.UNAVAILABLE)
                return
            }
        }
        if (page.workflow != query.workflow || controls != null && (
                query.reference?.let { it.kind != LocalRecordKind.SKU || it.id != controls.skuId } == true ||
                query.reference == null && page.records.none { it.reference.kind == LocalRecordKind.SKU && it.reference.id == controls.skuId }) ||
            preview != null && controls?.skuId != preview.skuId) {
            context.readUnavailable(LocalServiceProblem.UNAVAILABLE)
            return
        }
        if (query.workflow.isManagerOrderReview(query.search) && (page.forms.isNotEmpty() ||
                page.records.any { it.selectable } || page.nextCursor != null || page.priceControls != null)) {
            context.readUnavailable(LocalServiceProblem.UNAVAILABLE)
            return
        }
        if (query.workflow.isManagerOrderContext(query.search) && !query.workflow.isManagerOrderReview(query.search) &&
            (page.records.size > 1 || page.records.any { it.selectable || it.reference.kind != LocalRecordKind.ORDER ||
                it.reference.id.value != query.search.removePrefix("reassign:") } || page.nextCursor != null || page.priceControls != null ||
                page.managerQuoteDetails != null || page.forms.size > 1 || page.forms.any { form ->
                    !form.matchesManagerReassignment(query.search) || page.records.singleOrNull()?.reference?.revision?.value !=
                        (form.fields.filterIsInstance<LocalFormField.Scalar>().singleOrNull { it.field == LocalField.EXPECTED_REVISION }
                            ?.initialValue as? LocalScalarValue.Integer)?.value
                })) {
            context.readUnavailable(LocalServiceProblem.UNAVAILABLE)
            return
        }
        val quoteDetails = page.managerQuoteDetails
        if (quoteDetails != null && (!query.workflow.isManagerOrderReview(query.search) ||
                quoteDetails.orderId.value != query.search.removePrefix("manager:"))) {
            context.readUnavailable(LocalServiceProblem.UNAVAILABLE)
            return
        }
        val draft = controls?.let { metadata ->
            context.state.priceDraft?.takeIf { it.controls == metadata }?.copy(issue = null)
                ?: LocalPricePreviewDraft(metadata, preview?.quantity?.canonical.orEmpty(), preview?.channel)
        }
        val snapshot = snapshotPage(page)
        onPageAccepted(query)
        val cur = context.state
        val pageUnchanged = cur.page == snapshot && cur.readProblem == null &&
            !cur.reconnectingFromOffline && cur.priceDraft == draft && !cur.liveUpdatesDeferred
        if (!pageUnchanged) {
            context.mutableState.update {
                it.copy(
                    page = snapshot,
                    readProblem = null,
                    reconnectingFromOffline = false,
                    priceDraft = draft,
                    liveUpdatesDeferred = false,
                )
            }
            context.activateSupplierPhysical()
        }
    }

    private fun applyBranchReportPage(query: LocalWorkflowQuery, page: LocalWorkflowPage) {
        val selection = query.branchReport
        val report = page.branchReport
        val display = context.session.display
        if (page.workflow != LocalWorkflow.REPORTS || selection == null || report == null ||
            page.records.isNotEmpty() || page.forms.isNotEmpty() || page.nextCursor != null || page.priceControls != null ||
            selection != context.state.branchReportQuery || report.section != selection.section || report.after != selection.after ||
            report.selectedSaleId != selection.selectedSaleId ||
            selection.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS &&
                (report.after != null || report.nextAfter != null || report.documents.size != 1 ||
                    report.documents.single().id != selection.selectedSaleId) ||
            report.actorId != display.actorId || report.companyId != display.companyId || report.branchId != display.branchId) {
            context.readUnavailable(LocalServiceProblem.UNAVAILABLE)
            return
        }
        if (selection.expectedBranchRevision != null && report.branchRevision != selection.expectedBranchRevision) {
            context.readUnavailable(LocalServiceProblem.REPORT_RESTART_REQUIRED)
            return
        }
        val snapshot = snapshotPage(page)
        onPageAccepted(query)
        val cur = context.state
        if (cur.page != snapshot || cur.readProblem != null || cur.reconnectingFromOffline || cur.liveUpdatesDeferred) {
            context.mutableState.update {
                it.copy(page = snapshot, readProblem = null, reconnectingFromOffline = false, liveUpdatesDeferred = false)
            }
        }
    }

    fun applyPending(result: LocalPendingResult, cursor: String?) {
        if (result is LocalPendingResult.Available &&
            context.invoiceAction?.let { action -> result.operations.any { !it.isInvoiceUiPending(action) } } == true) {
            applyPending(LocalPendingResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED), cursor)
            return
        }
        if (context.foodTableAssignmentsOnly && result is LocalPendingResult.Available &&
            result.operations.any { !it.isFoodTableAssignmentUiPending() }) {
            applyPending(LocalPendingResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN), cursor)
            return
        }
        if (context.foodCashFinancialOnly && result is LocalPendingResult.Available &&
            result.operations.any { !it.isFoodCashFinancialUiPending() }) {
            applyPending(LocalPendingResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN), cursor)
            return
        }
        if (context.foodChecksOnly && result is LocalPendingResult.Available && result.operations.any { !it.isFoodCheckUiPending() }) {
            applyPending(LocalPendingResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN), cursor)
            return
        }
        if (context.paymentCorrectionsOnly && result is LocalPendingResult.Available &&
            result.operations.any { it.action != LocalAction.PAYMENT_CLASSIFICATION_CORRECT }) {
            applyPending(LocalPendingResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN), cursor)
            return
        }
        when (result) {
            is LocalPendingResult.Available -> {
                val ops = result.operations.map { it.copy(summary = it.summary.toList()) }
                val isFirst = cursor == null
                val cur = context.state
                if (cur.pending != ops || !cur.pendingLoaded || cur.pendingProblem != null ||
                    cur.pendingCursor != result.nextCursor || cur.pendingPageIsFirst != isFirst
                ) {
                    context.mutableState.update {
                        it.copy(
                            pending = ops, pendingLoaded = true, pendingProblem = null,
                            pendingCursor = result.nextCursor, pendingPageIsFirst = isFirst,
                        )
                    }
                }
            }
            is LocalPendingResult.Unavailable -> {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "ui.workflow",
                    event = "pending_unavailable",
                    fields = mapOf(
                        "workflow" to context.state.workflow.name,
                        "problem" to result.problem.name,
                        "code" to com.ukkera.pos.app.ui.PosUiNoticeCodes.codeFor(result.problem, remoteMasterClient = context.session.isRemoteMasterClient),
                    ),
                )
                context.mutableState.update { it.copy(pending = emptyList(), pendingLoaded = false,
                    pendingProblem = result.problem, pendingCursor = null) }
                context.permissionFailure(result.problem)
            }
        }
    }

    private companion object {
        private const val MAX_AUTOMATIC_RESTART_RETRIES = 2
    }
}

internal fun snapshotOpeningAllocations(page: LocalOpeningAllocationPage): LocalOpeningAllocationPage = page.copy(
    allocationIds = page.allocationIds.toList(), rows = page.rows.map { row ->
        row.copy(record = row.record.copy(values = row.record.values.toList()),
            initialLine = LocalInputLine(row.initialLine.lineId, row.initialLine.values))
    })

internal fun snapshotPage(page: LocalWorkflowPage): LocalWorkflowPage = page.copy(
    records = page.records.map { it.copy(values = it.values.toList()) },
    returnRights = page.returnRights?.let { rights -> rights.copy(attribution = rights.attribution.toList(),
        rules = rights.rules.map { it.copy(values = it.values.toList()) }) },
    managerQuoteDetails = page.managerQuoteDetails?.let { details ->
        details.copy(components = details.components.map { it.copy(values = it.values.toList()) },
            originalQuote = details.originalQuote?.let { original -> original.copy(values = original.values.toList(),
                sections = original.sections.map { it.copy(values = it.values.toList()) }) })
    },
    food = page.food?.snapshotFood(),
    branchReport = page.branchReport?.let { report ->
        report.copy(documents = report.documents.map { document ->
            document.copy(amounts = document.amounts.toList(), retailTenderBreakdown = document.retailTenderBreakdown?.let { detail ->
                detail.copy(payments = detail.payments.toList(), originalBuckets = detail.originalBuckets.toList(),
                    reconciledBuckets = detail.reconciledBuckets.toList())
            })
        })
    },
    openingAllocations = page.openingAllocations?.let(::snapshotOpeningAllocations),
    forms = page.forms.map { form -> form.copy(openingAllocations = form.openingAllocations?.let(::snapshotOpeningAllocations),
        fields = form.fields.map { field -> when (field) {
        is LocalFormField.Scalar -> field.copy(choices = field.choices.toList(), references = field.references.toList())
        is LocalFormField.Lines -> field.copy(columns = field.columns.map { it.copy(choices = it.choices.toList(), references = it.references.toList()) },
            initialLines = field.initialLines.toList())
    } }) },
)
