package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.GuardHandle
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.PurchasingEvidencePurposeV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal val purchasingFinancialSections: Set<LocalPurchasingSection> = setOf(
    LocalPurchasingSection.PAYABLES,
    LocalPurchasingSection.ADVANCES,
    LocalPurchasingSection.NON_CASH_SETTLEMENTS,
    LocalPurchasingSection.OPENING_OBLIGATIONS,
    LocalPurchasingSection.INVOICES,
)

internal enum class ConfigurationCardKind {
    COMPANY_CATALOG,
    FOOD_CONFIGURATION,
    RETURN_RIGHTS,
    PRICE_POLICY,
    SERIAL_REGISTRATION,
    CATALOG_RELEASE,
}

internal data class ConfigurationCardGuardState(
    val draft: Boolean = false,
    val working: Boolean = false,
)

/**
 * Entry/actor-owned presentation, not an application service. No financial effects, transport
 * credentials, result journal or synthetic success live here. Every operation goes through the
 * current session's actual gateway, which owns durable staging and original-actor recovery.
 */
internal class LocalWorkflowController(
    private val runtime: UkkeraRuntime,
    private val session: BranchUiSession,
    private val owner: NavigationToken,
    private val scope: CoroutineScope,
    private var continuation: LocalWorkflowContinuation? = null,
    private val employeeAccessDenied: (LocalWorkflowController) -> Unit = {},
) {
    private val attachmentKey = session.attachmentKey
    private val gateway = session.workflows
    internal val companyCatalogGateway: LocalCompanyCatalogGateway get() = session.companyCatalog
    private val modePolicy: WorkspaceModePolicy get() = session.display.workspaceMode.policy
    private val invoiceAction: LocalAction? get() = modePolicy.invoiceAction
    private val invoiceCaptureOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY
    private val invoiceMatchingOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY
    private val paymentCorrectionsOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY
    private val customerReceiptsOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY
    val foodChecksOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY
    val foodCashFinancialOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY
    val foodTableAssignmentsOnly: Boolean get() = session.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY
    private val nonphysicalOnly: Boolean get() = modePolicy.isNonphysicalOnly
    // Keep unsupported physical data inert across attachment retirement; never restore a
    // physical controller or replace its original identity through a SQL-only profile.
    private val retainedPhysicalRetail = continuation?.retail.takeIf { modePolicy.retainsPhysicalContinuationInert }
    private val retainedPhysicalSupplier = continuation?.supplier.takeIf { modePolicy.retainsPhysicalContinuationInert }
    // An incompatible retained continuation survives transient UI deactivation, not close.
    private var inertNonphysicalContinuation: LocalWorkflowContinuation? = null
    // First composition must see the retained workflow, not a temporary CHECKOUT screen.
    private val mutableState = MutableStateFlow(continuation?.workspace?.copy(purchasingDocuments = LocalPurchasingDocumentPresentation(),
        originalLookupInput = "", originalLookupProblem = null) ?: LocalWorkspaceState(
            workflow = modePolicy.initialWorkflow,
            purchasingQuery = modePolicy.defaultPurchasingQuery()))
    val state: StateFlow<LocalWorkspaceState> = mutableState.asStateFlow()
    private var active = false
    private var paused = false
    private var closed = false
    private var activation = 0L
    private var work: Job? = null
    private var foodPreviewLifecycle: Job? = null
    private var guard: GuardHandle? = null
    private var guardKind = LeaveGuard.CLEAN
    private var fastRegisterLeaveGuard = LeaveGuard.CLEAN
    internal var fastRegisterPausesBackgroundPoll: Boolean = false
    private var guardSurvivesPause = false
    private var editorBeforeGuard: Long? = null
    private var editorAfterGuard: Long? = null
    private val configurationCardGuards = mutableMapOf<ConfigurationCardKind, ConfigurationCardGuardState>()
    private val configurationAnyWorking: Boolean get() = configurationCardGuards.values.any { it.working }
    private val configurationAnyDraft: Boolean get() = configurationCardGuards.values.any { it.draft }
    private val configurationOwnsDraft: Boolean get() = configurationAnyDraft || configurationAnyWorking
    val retailPhysical: LocalRetailPhysicalController = LocalRetailPhysicalController(runtime, session, owner, scope,
        parentAvailable = { physicalParentReady() && !supplierPhysical.blocksParentWork },
        guardChanged = { syncGuard() })
    val supplierPhysical: LocalSupplierCashController = LocalSupplierCashController(runtime, session, owner, scope,
        parentAvailable = { physicalParentReady() && !retailPhysical.blocksParentWork },
        guardChanged = { syncGuard() })
    private val coordinatorContext = WorkflowCoordinatorContext(
        runtime = runtime, session = session, gateway = gateway, owner = owner, scope = scope,
        mutableState = mutableState,
        isCurrent = { current() }, isActivationCurrent = { current(it) }, isTicketCurrent = { current(it) },
        currentActivation = { activation }, currentWork = { work },
        acceptsEntry = { acceptsEntry(it) }, accepts = { accepts(it) }, acceptsEdit = { acceptsEdit(it) },
        blocksParentWork = { configurationOwnsDraft || retailPhysical.blocksParentWork || supplierPhysical.blocksParentWork },
        syncGuard = { syncGuard() }, permissionFailure = { permissionFailure(it) }, readUnavailable = { readUnavailable(it) },
        deactivatePhysical = { supplierPhysical.deactivate(); retailPhysical.deactivate() },
        activateRetailPhysical = { wf, ref, fq -> activateRetailPhysical(wf, ref, fq) },
        activateSupplierPhysical = { activateSupplierPhysical() },
        load = { cursor, automaticRestart -> liveReads.load(cursor, automaticRestart) },
        currentQuery = { liveReads.currentQuery(it) },
        runWork = { kind, secret, block -> run(kind, secret, block) },
        isFastRegisterPausingBackgroundPoll = { fastRegisterPausesBackgroundPoll },
    )
    private val purchasingDocuments: PurchasingDocumentCoordinator = PurchasingDocumentCoordinator(
        runtime = runtime, session = session, gateway = gateway, mutableState = mutableState,
        isControllerCurrent = { current() }, isTicketCurrent = { current(it) },
        acceptsEntry = { acceptsEntry(it) }, sameEntryBeforeGuard = { sameEntryBeforeGuard(it) },
        blocksDocumentaryActions = {
            state.value.actionApproval != null || state.value.attachmentReviewRequired || configurationOwnsDraft ||
                retailPhysical.blocksParentWork || supplierPhysical.blocksParentWork ||
                state.value.working || state.value.form != null || state.value.formInput != null
        },
        syncGuard = { syncGuard() }, runWork = { kind, block -> run(kind, block = block) },
        permissionFailure = { permissionFailure(it) }, applyPending = { pending, cursor -> liveReads.applyPending(pending, cursor) },
        currentQuery = { liveReads.currentQuery() }, applyPage = { query, page -> liveReads.applyPage(query, page) },
        readUnavailable = { readUnavailable(it) }, loadScopedMedia = { loadScopedMedia(it) },
    )
    private val branchReports: BranchReportCoordinator = BranchReportCoordinator(
        runtime = runtime, session = session, gateway = gateway, scope = scope, mutableState = mutableState,
        accepts = { accepts(it) }, isTicketCurrent = { current(it) },
        isActiveAndOpen = { ticket -> !closed && active && ticket == activation },
        load = { liveReads.load() }, runWork = { kind, block -> run(kind, block = block) },
        cancelActiveWork = {
            work?.cancel()
            work = null
            mutableState.update { it.copy(busy = LocalWorkBusy.NONE) }
        },
    )
    private val liveReads: WorkflowLiveReadCoordinator = WorkflowLiveReadCoordinator(
        context = coordinatorContext, stateFlow = state, retailPhysical = retailPhysical, supplierPhysical = supplierPhysical,
        applyFoodPage = { query, page -> food.applyFoodPage(query, page) },
        refreshFood = { token, nextPage -> food.refreshFood(token, nextPage) },
        nextBranchReportPage = { branchReports.nextPage(it) }, restartBranchReport = { branchReports.restart(it) },
        clearPurchasingDocuments = { purchasingDocuments.clearAll() },
        documentaryCurrent = { purchasingDocuments.documentaryCurrent() },
        readPurchasingDocumentSources = { purchasingDocuments.readSources(it) },
        currentFrozen = { operations.frozen },
        invoiceWorkspaceCompatible = { invoiceWorkspaceCompatible() },
        foodCheckWorkspaceCompatible = { foodCheckWorkspaceCompatible() },
        customerReceiptWorkspaceCompatible = { customerReceiptWorkspaceCompatible() },
    )
    private val operations: WorkflowOperationLifecycleCoordinator = WorkflowOperationLifecycleCoordinator(
        context = coordinatorContext,
        parseFields = { fields, values, lineId -> formEditor.parseFields(fields, values, lineId) },
        applyPending = { pending, cursor -> liveReads.applyPending(pending, cursor) },
        applyPage = { query, page -> liveReads.applyPage(query, page) },
        recordedFoodFollowUp = { food.recordedFoodFollowUp(it) },
    )
    private val actionApprovals: WorkflowActionApprovalCoordinator = WorkflowActionApprovalCoordinator(
        context = coordinatorContext, currentFrozen = { operations.frozen },
        currentOriginalAction = { operations.originalAction }, setOriginalAction = { operations.originalAction = it },
    )
    private val food: WorkflowFoodCoordinator = WorkflowFoodCoordinator(
        context = coordinatorContext, reviewAttachment = { reviewAttachment(it) },
        restoreInputUnavailable = { formEditor.restoreInputUnavailable(it) },
        beginForm = { formEditor.beginForm(it) }, applyDraft = { formEditor.applyDraft(it) },
        clearFrozen = { operations.frozen = null },
        parseFields = { fields, values, lineId -> formEditor.parseFields(fields, values, lineId) },
        onPageAccepted = { liveReads.onPageAccepted(it) }, currentOriginalAction = { operations.originalAction },
        matchesOperation = { expected, result, action -> operations.matchesOperation(expected, result, action) },
    )
    private val formEditor: WorkflowFormEditorCoordinator = WorkflowFormEditorCoordinator(
        context = coordinatorContext, currentFrozen = { operations.frozen }, clearFrozen = { operations.frozen = null },
        selectFood = { query, token -> food.selectFood(query, token) }, returnKitchenBoard = { food.returnKitchenBoard(it) },
        restoreFoodInputForm = { input, query, page, source, ticket -> food.restoreFoodInputForm(input, query, page, source, ticket) },
        cancelActiveWork = { work?.cancel() }, deactivateSupplierPhysical = { supplierPhysical.deactivate() },
    )

    private fun physicalParentReady(): Boolean = !nonphysicalOnly && current() && !state.value.managerOrderContext && !state.value.attachmentReviewRequired && !configurationOwnsDraft && !state.value.working && state.value.actionApproval == null &&
        state.value.form == null && !state.value.formFrozen && !state.value.purchasingDocuments.hasDraft

    private fun activateRetailPhysical(workflow: LocalWorkflow, reference: LocalRecordReference?, food: LocalFoodUiQuery) {
        if (!nonphysicalOnly) retailPhysical.activate(workflow, reference, food)
    }

    private fun activateSupplierPhysical() {
        if (nonphysicalOnly) return
        val current = state.value
        val selected = current.page?.records?.singleOrNull { it.reference == current.reference && it.selectable }
        val freshPayoutAllowed = if (current.reference?.kind == LocalRecordKind.PURCHASE_INVOICE)
            selected?.invoiceEntryKind == LocalInvoiceEntryKind.ORDER_LINKED_V1 else true
        supplierPhysical.activate(current.workflow, current.reference, current.purchasingQuery, selected?.supplierId, freshPayoutAllowed)
    }

    // Reuse only a clean presentation from the same attached session. Never copy pending
    // operations, forms, approvals or credentials into a second controller.
    private fun catalogPageFor(child: LocalWorkflowController): LocalWorkflowPage? {
        if (closed || !active || !paused || session !== child.session || attachmentKey != child.attachmentKey ||
            owner.rootGeneration != child.owner.rootGeneration || owner.area != child.owner.area) return null
        val view = state.value
        return view.page.takeIf { view.workflow == LocalWorkflow.CATALOG && view.canStart &&
            view.readProblem == null && !view.liveUpdatesDeferred && !configurationOwnsDraft }
    }

    fun invalidateCatalogPage() {
        if (paused && state.value.workflow == LocalWorkflow.CATALOG) mutableState.update { it.copy(page = null) }
    }

    fun activate(workflow: LocalWorkflow, reference: LocalRecordReference? = null, food: LocalFoodUiQuery? = null, publicationOnly: Boolean = false, destination: AppRoute? = null, catalogParent: LocalWorkflowController? = null) {
        if (!modePolicy.activationAllowed(workflow, reference, food)) return
        if (closed || !runtime.ownsLocalAttachment(session, owner, attachmentKey)) return
        if (active) {
            if (!paused) return
            paused = false
            if (publicationOnly && workflow == LocalWorkflow.CATALOG && state.value.page != null &&
                !liveReads.isStaleFor(runtime.branchDataVersion.value)
            ) return
            if (modePolicy.workspaceCompatible(this)) {
                if (!nonphysicalOnly && !state.value.managerOrderContext) {
                    activateRetailPhysical(state.value.workflow, state.value.reference, state.value.foodQuery)
                }
                activateSupplierPhysical()
                syncGuard()
                if (!state.value.attachmentReviewRequired) {
                    if (state.value.page == null) {
                        liveReads.load()
                    } else if (
                        liveReads.isStaleFor(runtime.branchDataVersion.value) &&
                        state.value.form == null &&
                        state.value.formInput == null &&
                        !state.value.formFrozen &&
                        state.value.actionApproval == null &&
                        !state.value.purchasingDocuments.hasDraft &&
                        !configurationOwnsDraft &&
                        !retailPhysical.blocksParentWork &&
                        !supplierPhysical.blocksParentWork
                    ) {
                        liveReads.refreshInPlace()
                    }
                }
                liveReads.startLiveReadUpdates(activation)
            }
            return
        }
        supplierPhysical.deactivate()
        retailPhysical.deactivate()
        active = true
        paused = false
        activation++
        val resumed = continuation ?: inertNonphysicalContinuation
        continuation = null
        mutableState.value = resumed?.workspace?.copy(purchasingDocuments = LocalPurchasingDocumentPresentation(),
            originalLookupInput = "", originalLookupProblem = null) ?: LocalWorkspaceState(workflow = workflow, reference = reference,
            foodQuery = food ?: workflow.defaultFoodQuery(),
            purchasingQuery = (destination as? AppRoute.PurchaseSection)?.let {
                val autoCosts = it.includeCosts || (modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
                    session.display.uiHints.canViewInventoryCosts && it.section in purchasingFinancialSections)
                LocalPurchasingUiQuery(it.section, autoCosts)
            } ?: modePolicy.defaultPurchasingQuery(reference),
            inventorySection = (destination as? AppRoute.StockSection)?.section ?: LocalInventorySection.QUANTITIES,
            cashQuery = (destination as? AppRoute.CashSection)?.let { LocalCashUiQuery(it.section, it.closeToSafe, it.showCounts) }
                ?: LocalCashUiQuery(),
            branchReportQuery = LocalBranchReportQuery((destination as? AppRoute.ReportSection)?.section
                ?: if (destination == AppRoute.ManagerDashboard) LocalBranchReportSection.WHOLE_PERIOD_SUMMARY else LocalBranchReportSection.CASH_SESSIONS),
            returnQuery = modePolicy.defaultReturnQuery())
        operations.frozen = resumed?.frozen
        operations.originalAction = resumed?.originalAction
        if (!modePolicy.workspaceCompatible(this)) {
            if (modePolicy.retainsPhysicalContinuationInert) inertNonphysicalContinuation = resumed
            syncGuard()
            return
        }
        if (!nonphysicalOnly && !state.value.managerOrderContext) {
            activateRetailPhysical(state.value.workflow, state.value.reference, state.value.foodQuery)
            resumed?.retail?.let(retailPhysical::restoreDraft)
        }
        activateSupplierPhysical()
        if (!nonphysicalOnly) resumed?.supplier?.let(supplierPhysical::restoreDraft)
        session.lifecycle?.let { lifecycle ->
            foodPreviewLifecycle = scope.launch {
                lifecycle.collect { state ->
                    if (state != LocalSessionLifecycle.ACTIVE) {
                        liveReads.onSessionInactive()
                        this@LocalWorkflowController.food.onSessionInactive()
                        if (this@LocalWorkflowController.state.value.busy in documentaryWorkKinds ||
                            this@LocalWorkflowController.state.value.busy in approvalWorkKinds) work?.cancel()
                        actionApprovals.onSessionInactive()
                        purchasingDocuments.clearAll()
                        mutableState.update { cur ->
                            cur.copy(
                                page = null, foodPricePreview = null, foodPricePreviewProblem = null,
                                referencePicker = cur.referencePicker?.copy(page = null),
                                actionApproval = null, actionApprovalLookupWorking = false,
                                originalLookupInput = "", originalLookupProblem = null, liveUpdatesDeferred = false,
                            )
                        }
                        (gateway as? LocalWorkflowLiveViews)?.invalidateReadViews()
                    }
                }
            }
        }
        if (state.value.workflow == LocalWorkflow.REPORTS) {
            val lifecycle = session.lifecycle
            if (lifecycle == null) {
                mutableState.update { it.copy(readProblem = LocalServiceProblem.NOT_CONFIGURED) }
                return
            }
            branchReports.watchLifecycle(lifecycle, activation)
        }
        syncGuard()
        if (publicationOnly && workflow == LocalWorkflow.CATALOG && resumed == null) {
            val inherited = catalogParent?.catalogPageFor(this)
            if (inherited != null) {
                liveReads.recordAcceptedVersion(runtime.branchDataVersion.value)
                mutableState.update { it.copy(page = inherited, pendingLoaded = catalogParent.state.value.pendingLoaded) }
                return
            }
        }
        liveReads.startLiveReadUpdates(activation)
        if (!state.value.attachmentReviewRequired) liveReads.load()
    }

    fun retireForAttachment(): LocalWorkflowContinuation? {
        if (closed) { close(); return null }
        if (!active) return (continuation ?: inertNonphysicalContinuation)?.let { it.copy(workspace = it.workspace.copy(purchasingDocuments = LocalPurchasingDocumentPresentation(), actionApproval = null, actionApprovalLookupWorking = false,
            originalLookupInput = "", originalLookupProblem = null)) }.also { close() }
        val before = state.value
        val id = before.operationId.takeUnless { before.recordedAcknowledged }
        val input = (before.formInput ?: before.form?.inputContinuation()).takeIf { id == null }
        val snapshot = before.copy(page = null, foodPricePreview = null, foodPricePreviewProblem = null, priceDraft = before.priceDraft?.copy(issue = null),
            branchReportQuery = before.branchReportQuery.copy(after = null, expectedBranchRevision = null),
            branchReportExport = LocalBranchReportExportPresentation(),
            purchasingDocuments = LocalPurchasingDocumentPresentation(), actionApproval = null, actionApprovalLookupWorking = false,
            foodUnavailable = null, readProblem = null, reconnectingFromOffline = false, busy = LocalWorkBusy.NONE,
            pending = emptyList(), pendingLoaded = false, pendingProblem = null,
            pendingCursor = null, pendingPageIsFirst = true, referencePicker = null, originalLookupInput = "", originalLookupProblem = null,
            foodQuery = if (input?.action == LocalAction.FOOD_OFFER_HANDOFF && before.foodQuery is LocalFoodUiQuery.Recipients)
                before.foodQuery.copy(after = null) else before.foodQuery,
            form = null, formInput = input, issue = null, stageProblem = null,
            operationId = id, operation = id?.let { LocalOperationResult.Unresolved(it, LocalServiceProblem.UNAVAILABLE) },
            operationRead = before.retiredOperationRead(),
            stageUncertain = before.stageUncertain || before.busy == LocalWorkBusy.STAGING,
            acknowledgementProblem = if (before.busy == LocalWorkBusy.ACKNOWLEDGING)
                LocalServiceProblem.STORAGE_UNCERTAIN else before.acknowledgementProblem,
            attachmentReviewRequired = before.workflow != LocalWorkflow.REPORTS)
        val retained = LocalWorkflowContinuation(snapshot, operations.frozen.takeIf { id != null }, operations.originalAction.takeIf { id != null },
            retainedPhysicalRetail ?: retailPhysical.snapshotDraft(), retainedPhysicalSupplier ?: supplierPhysical.snapshotDraft())
        close()
        return retained
    }

    /** Explicit protected reread; no old projection, confirmation or response grants new work. */
    fun reviewAttachment(token: NavigationToken) {
        if (!acceptsEntry(token) || !state.value.attachmentReviewRequired || state.value.working || configurationAnyWorking) return
        val query = liveReads.currentQuery()
        if (paymentCorrectionsOnly && !query.isPaymentCorrectionUiQuery()) {
            readUnavailable(LocalServiceProblem.INVALID_INPUT)
            return
        }
        mutableState.update { it.copy(page = null, readProblem = null,
            reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
            pendingProblem = null) }
        run(LocalWorkBusy.ATTACHMENT_REVIEW) { ticket ->
            if (!query.workflow.isManagerOrderReview(query.search)) {
                val pending = gateway.pending()
                currentCoroutineContext().ensureActive()
                if (!current(ticket)) return@run
                liveReads.applyPending(pending, null)
                if (!current(ticket) || pending !is LocalPendingResult.Available ||
                    modePolicy.requiresPendingLoadedOnAttachmentReview && (!state.value.pendingLoaded || state.value.pendingProblem != null)) return@run
            }
            val result = gateway.read(query)
            currentCoroutineContext().ensureActive()
            if (!current(ticket)) return@run
            when (result) {
                is LocalReadResult.Available -> {
                    val supplierDraft = supplierPhysical.snapshotDraft()
                    liveReads.applyPage(query, result.page)
                    supplierDraft?.let(supplierPhysical::restoreDraft)
                    if (state.value.page != null && state.value.readProblem == null && formEditor.restoreFormInput(query, ticket) && current(ticket)) {
                        mutableState.update { it.copy(attachmentReviewRequired = false) }
                        if (purchasingDocuments.documentaryCurrent()) purchasingDocuments.readSources(ticket)
                    }
                }
                is LocalReadResult.Unavailable -> {
                    mutableState.update { it.copy(readProblem = result.problem) }
                    permissionFailure(result.problem)
                }
            }
        }
    }

    /**
     * Non-destructive pause for tab switches or child pushes where this entry stays on a stack.
     * Stops background polling and physical bindings without erasing drafts, form state, or pages.
     */
    fun pauseForBackground() {
        if (closed || !active || paused) return
        val cleanup = LocalSessionCleanup()
        paused = true
        cleanup.attempt { supplierPhysical.deactivate() }
        cleanup.attempt { retailPhysical.deactivate() }
        cleanup.attempt { liveReads.cancelUpdates() }
        if (state.value.busy in setOf(LocalWorkBusy.READING, LocalWorkBusy.PENDING, LocalWorkBusy.REFERENCES, LocalWorkBusy.FOOD_PREVIEW)) {
            cleanup.attempt { work?.cancel(); work = null }
            mutableState.update { it.copy(busy = LocalWorkBusy.NONE) }
        }
        cleanup.throwIfFailed()
    }

    /** Leaving destroys private editor/read material. The gateway's durable queue is not erased. */
    fun deactivate() {
        val cleanup = LocalSessionCleanup()
        actionApprovals.incrementEpoch()
        cleanup.attempt { supplierPhysical.deactivate() }
        cleanup.attempt { retailPhysical.deactivate() }
        cleanup.attempt { branchReports.endExportLifetimeForCleanup() }
        cleanup.attempt { purchasingDocuments.clearAll() }
        active = false
        paused = false
        activation++
        cleanup.attempt { runtime.documentFiles.retireUnavailable() }
        cleanup.attempt { work?.cancel(); work = null }
        cleanup.attempt { actionApprovals.cancelHeldLookup() }
        cleanup.attempt { branchReports.cancelLifecycleWatch() }
        cleanup.attempt { foodPreviewLifecycle?.cancel(); foodPreviewLifecycle = null }
        cleanup.attempt { liveReads.cancelUpdates() }
        liveReads.resetOnDeactivate()
        operations.frozen = null
        operations.originalAction = null
        continuation = null
        editorBeforeGuard = null
        editorAfterGuard = null
        fastRegisterLeaveGuard = LeaveGuard.CLEAN
        fastRegisterPausesBackgroundPoll = false
        configurationCardGuards.clear()
        mutableState.value = LocalWorkspaceState()
        cleanup.attempt { removeGuard() }
        cleanup.throwIfFailed()
    }

    fun close() { try { deactivate() } finally { inertNonphysicalContinuation = null; closed = true } }

    /** Production controller entry point for session-scoped UI media (#40, #199). */
    suspend fun loadScopedMedia(mediaKey: String): ScopedMediaAsset? {
        if (!current() || !runtime.navigator.isActiveEntry(owner)) return null
        val epoch = activation
        val asset = runtime.loadScopedMedia(mediaKey) ?: return null
        if (!current(epoch) || !runtime.navigator.isActiveEntry(owner)) {
            asset.wipe()
            return null
        }
        return asset
    }

    private fun updateConfigurationCardGuard(kind: ConfigurationCardKind, draft: Boolean, working: Boolean) {
        if (!current() || state.value.workflow != LocalWorkflow.CATALOG) return
        configurationCardGuards[kind] = ConfigurationCardGuardState(draft, working)
        syncGuard()
    }

    fun companyCatalogGuard(draft: Boolean, working: Boolean) = updateConfigurationCardGuard(ConfigurationCardKind.COMPANY_CATALOG, draft, working)
    fun foodConfigurationGuard(draft: Boolean, working: Boolean) = updateConfigurationCardGuard(ConfigurationCardKind.FOOD_CONFIGURATION, draft, working)
    fun returnRightsGuard(draft: Boolean, working: Boolean) = updateConfigurationCardGuard(ConfigurationCardKind.RETURN_RIGHTS, draft, working)
    fun pricePolicyGuard(draft: Boolean, working: Boolean) = updateConfigurationCardGuard(ConfigurationCardKind.PRICE_POLICY, draft, working)
    fun serialRegistrationGuard(draft: Boolean, working: Boolean) = updateConfigurationCardGuard(ConfigurationCardKind.SERIAL_REGISTRATION, draft, working)
    fun catalogReleaseGuard(draft: Boolean, working: Boolean) = updateConfigurationCardGuard(ConfigurationCardKind.CATALOG_RELEASE, draft, working)

    /** Dedicated setup completion refreshes ONLY saved operations, even while its card unwinds. */
    fun refreshConfigurationPending(token: NavigationToken) {
        if (state.value.workflow != LocalWorkflow.CATALOG || !acceptsEntry(token) || retailPhysical.blocksParentWork || supplierPhysical.blocksParentWork ||
            state.value.working || state.value.actionApproval != null || state.value.form != null) return
        liveReads.readPending(null)
    }

    private fun current(ticket: Long = activation): Boolean = !closed && active && ticket == activation &&
        runtime.ownsLocalAttachment(session, owner, attachmentKey)

    private fun current(request: WorkflowRequestTicket): Boolean = current(request.activation) &&
        runtime.navigator.isStructurallyCurrent(request.navigation) &&
        (request.documentEpoch == null || request.documentEpoch == purchasingDocuments.epoch && session.lifecycle?.value == LocalSessionLifecycle.ACTIVE) &&
        (request.approvalEpoch == null || request.approvalEpoch == actionApprovals.epoch && session.lifecycle?.value == LocalSessionLifecycle.ACTIVE)

    private val hasRetainedPhysical: Boolean get() = retainedPhysicalRetail != null || retainedPhysicalSupplier != null
    fun paymentCorrectionWorkspaceCompatible(): Boolean = isPaymentCorrectionWorkspaceCompatible(state.value, operations.originalAction, operations.frozen)
    fun invoiceCaptureWorkspaceCompatible(): Boolean = !invoiceCaptureOnly || invoiceWorkspaceCompatible()
    fun invoiceMatchingWorkspaceCompatible(): Boolean = !invoiceMatchingOnly || invoiceWorkspaceCompatible()
    fun invoiceWorkspaceCompatible(): Boolean = isInvoiceWorkspaceCompatible(invoiceAction, state.value, operations.originalAction, operations.frozen, hasRetainedPhysical)
    fun foodCheckWorkspaceCompatible(): Boolean = isFoodCheckWorkspaceCompatible(foodChecksOnly, state.value, operations.originalAction, operations.frozen)
    fun foodCashFinancialWorkspaceCompatible(): Boolean = isFoodCashFinancialWorkspaceCompatible(foodCashFinancialOnly, state.value, operations.originalAction, operations.frozen, session.display.actorId, hasRetainedPhysical)
    fun foodTableAssignmentWorkspaceCompatible(): Boolean = isFoodTableAssignmentWorkspaceCompatible(foodTableAssignmentsOnly, state.value, operations.originalAction, operations.frozen)
    fun customerReceiptWorkspaceCompatible(): Boolean = isCustomerReceiptWorkspaceCompatible(customerReceiptsOnly, state.value, operations.originalAction, operations.frozen)

    private fun acceptsEntry(token: NavigationToken): Boolean = modePolicy.workspaceCompatible(this) &&
        current() && runtime.navigator.isCurrent(token) &&
        token.rootGeneration == owner.rootGeneration && token.entryId == owner.entryId && token.area == owner.area

    private fun accepts(token: NavigationToken): Boolean = state.value.actionApproval == null && !state.value.attachmentReviewRequired && !configurationOwnsDraft && !retailPhysical.blocksParentWork && !supplierPhysical.blocksParentWork &&
        !state.value.purchasingDocuments.hasDraft && acceptsEntry(token)

    private fun sameEntryBeforeGuard(token: NavigationToken): Boolean = modePolicy.workspaceCompatible(this) && current() &&
        token.rootGeneration == owner.rootGeneration && token.entryId == owner.entryId && token.area == owner.area &&
        token.revision == editorBeforeGuard && runtime.navigator.state.value.revision == editorAfterGuard

    private fun acceptsEdit(token: NavigationToken): Boolean = accepts(token) || state.value.actionApproval == null && !state.value.attachmentReviewRequired && !configurationOwnsDraft && !retailPhysical.blocksParentWork && !supplierPhysical.blocksParentWork &&
        !state.value.purchasingDocuments.hasDraft && sameEntryBeforeGuard(token)

    // Read-query & live-read delegates
    fun changeSearch(value: String, token: NavigationToken) = liveReads.changeSearch(value, token)
    fun applyQuickSelector(value: String, token: NavigationToken) = liveReads.applyQuickSelector(value, token)
    fun selectWorkflow(workflow: LocalWorkflow, token: NavigationToken) = liveReads.selectWorkflow(workflow, token)
    fun refresh(token: NavigationToken, nextPage: Boolean = false) = liveReads.refresh(token, nextPage)
    fun selectPurchasing(query: LocalPurchasingUiQuery, token: NavigationToken) {
        val changedSection = query.section != state.value.purchasingQuery.section
        val effectiveQuery = if (changedSection &&
            modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
            session.display.uiHints.canViewInventoryCosts &&
            query.section in purchasingFinancialSections
        ) {
            query.copy(includeCosts = true)
        } else {
            query
        }
        liveReads.selectPurchasing(effectiveQuery, token)
    }
    fun selectSetupConfigurationKind(kindCursor: String?, token: NavigationToken) {
        val cur = state.value
        if (cur.workflow != LocalWorkflow.SETUP || !accepts(token) || cur.working || cur.form != null || cur.formFrozen) return
        mutableState.update { it.copy(reference = null, search = "") }
        liveReads.load(kindCursor)
    }
    fun selectCash(query: LocalCashUiQuery, token: NavigationToken) = liveReads.selectCash(query, token)
    fun selectInventory(section: LocalInventorySection, token: NavigationToken) = liveReads.selectInventory(section, token)
    fun browseCashSafes(token: NavigationToken) = liveReads.browseCashSafes(token)
    fun selectRecord(reference: LocalRecordReference?, token: NavigationToken) = liveReads.selectRecord(reference, token)
    fun selectReturns(query: LocalReturnUiQuery, token: NavigationToken) = liveReads.selectReturns(query, token)
    fun openRetailCollection(token: NavigationToken) = liveReads.openRetailCollection(token)
    fun refreshPending(token: NavigationToken, nextPage: Boolean = false) = liveReads.refreshPending(token, nextPage)

    // Purchasing documents delegates
    fun purchasingDocumentDisplayCurrent(token: NavigationToken): Boolean = purchasingDocuments.displayCurrent(token)
    fun purchasingDocumentFilesBound(): Boolean = purchasingDocuments.filesBound()
    fun purchasingDocumentReady(token: NavigationToken): Boolean = purchasingDocuments.ready(token)
    fun openPurchasingDocument(kind: LocalPurchasingDocumentKind, token: NavigationToken) = purchasingDocuments.open(kind, token)
    fun editPurchasingDocument(field: LocalPurchasingDocumentField, value: String, token: NavigationToken) = purchasingDocuments.edit(field, value, token)
    fun newPurchasingDocumentId(token: NavigationToken) = purchasingDocuments.newId(token)
    fun choosePurchasingDocumentPurpose(purpose: PurchasingEvidencePurposeV1, token: NavigationToken) = purchasingDocuments.choosePurpose(purpose, token)
    fun importPurchasingDocument(token: NavigationToken) = purchasingDocuments.importFile(token)
    fun savePurchasingDocument(token: NavigationToken) = purchasingDocuments.save(token)
    fun discardPurchasingDocument(token: NavigationToken) = purchasingDocuments.discard(token)
    fun refreshPurchasingDocumentSources(token: NavigationToken) = purchasingDocuments.refreshSources(token)
    fun transferPurchasingDocument(documentId: DomainId, token: NavigationToken) = purchasingDocuments.transfer(documentId, token)
    fun reviewPurchasingDocumentCompletion(documentId: DomainId, token: NavigationToken) = purchasingDocuments.reviewCompletion(documentId, token)
    fun editPurchasingDocumentCompletionRevision(value: String, token: NavigationToken) = purchasingDocuments.editCompletionRevision(value, token)
    fun savePurchasingDocumentCompletionRetry(token: NavigationToken) = purchasingDocuments.saveCompletionRetry(token)
    fun purchasingDocumentDownloadTargets(token: NavigationToken): List<LocalRecord> = purchasingDocuments.downloadTargets(token)
    fun downloadPurchasingDocument(documentId: DomainId, token: NavigationToken) = purchasingDocuments.download(documentId, token)
    fun previewPurchasingDocumentMedia(documentId: DomainId, token: NavigationToken) = purchasingDocuments.previewMedia(documentId, token)
    fun clearPurchasingDocumentPreview(token: NavigationToken) = purchasingDocuments.clearPreview(token)
    internal fun activePurchasingDocumentPreviewBytes(documentId: DomainId, token: NavigationToken): ByteArray? = purchasingDocuments.activePreviewBytes(documentId, token)
    internal fun activePurchasingDocumentPreviewThumbnail(documentId: DomainId, token: NavigationToken): DecodedScopedMediaThumbnail? = purchasingDocuments.activePreviewThumbnail(documentId, token)

    // Food workflow delegates
    fun browseFood(query: LocalFoodUiQuery, token: NavigationToken) {
        val route = when (query) {
            is LocalFoodUiQuery.FloorDirectory -> if (query.assignment == null && query.after == null) AppRoute.FoodFloorDirectory else null
            is LocalFoodUiQuery.FloorTables -> if (query.assignment == null && query.after == null) AppRoute.FoodFloorTables(query.floorId) else null
            is LocalFoodUiQuery.TableDefinition -> if (query.assignment == null) AppRoute.FoodTable(query.tableId) else null
            is LocalFoodUiQuery.Check -> if (query.afterPortionId == null) AppRoute.FoodOrder(query.orderId) else null
            else -> null
        }
        if (route != null && modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
            state.value.workflow == LocalWorkflow.FOOD && runtime.navigator.state.value.activeEntry.route != route
        ) runtime.navigate(NavigationAction.Push(route), token) else selectFood(query, token)
    }

    fun selectFood(query: LocalFoodUiQuery, token: NavigationToken) = food.selectFood(query, token)
    fun openFoodMenu(token: NavigationToken) = food.openFoodMenu(token)
    fun chooseKitchenTask(selected: LocalFoodUiTask, action: LocalAction, token: NavigationToken) = food.chooseKitchenTask(selected, action, token)
    fun returnKitchenBoard(token: NavigationToken) = food.returnKitchenBoard(token)
    fun chooseFood(
        recipeId: DomainId,
        choiceId: DomainId,
        token: NavigationToken,
        servingCount: Int = 1,
        itemNote: String = "",
        seatNote: String = "",
        course: Int? = null,
        held: Boolean = false,
    ) = food.chooseFood(recipeId, choiceId, token, servingCount, itemNote, seatNote, course, held)
    fun openFoodFireCourseForm(course: Int?, token: NavigationToken) = food.openFoodFireCourseForm(course, token)
    fun openFoodSplitLineForm(sourceLineId: DomainId, token: NavigationToken) = food.openFoodSplitLineForm(sourceLineId, token)
    fun chooseFoodRecipient(recipientId: DomainId, token: NavigationToken) = food.chooseFoodRecipient(recipientId, token)
    fun foodPreviewDisplayCurrent(token: NavigationToken): Boolean = food.previewDisplayCurrent(token)
    fun previewFood(token: NavigationToken) = food.previewFood(token)

    // Branch report delegates
    fun reportDisplayCurrent(token: NavigationToken): Boolean = branchReports.displayCurrent(token)
    fun selectBranchReportSection(section: LocalBranchReportSection, token: NavigationToken) = branchReports.selectSection(section, token)
    fun selectReportSale(saleId: DomainId, token: NavigationToken) = branchReports.selectSale(saleId, token)
    fun selectReportPeriod(periodFromInclusive: UtcInstant?, periodThroughExclusive: UtcInstant?, token: NavigationToken) = branchReports.selectPeriod(periodFromInclusive, periodThroughExclusive, token)
    fun restartBranchReport(token: NavigationToken) = branchReports.restart(token)
    fun nextBranchReportPage(token: NavigationToken) = branchReports.nextPage(token)
    fun retryBranchReport(token: NavigationToken) = branchReports.retry(token)
    fun reportFilesBound(): Boolean = branchReports.filesBound()
    fun exportBranchReport(token: NavigationToken, coverage: LocalBranchReportExportCoverage? = null) = branchReports.export(token, coverage)
    fun branchReportExportHistory(token: NavigationToken, nextPage: Boolean = false) = branchReports.exportHistory(token, nextPage)
    fun recoverBranchReportExport(exportId: DomainId, token: NavigationToken) = branchReports.recoverExport(exportId, token)
    fun cancelBranchReportExport(token: NavigationToken) = branchReports.cancelExport(token)

    // Form editor & price preview delegates
    fun changePriceQuantity(value: String, token: NavigationToken) = formEditor.changePriceQuantity(value, token)
    fun changePriceChannel(channel: String, token: NavigationToken) = formEditor.changePriceChannel(channel, token)
    fun previewPrice(token: NavigationToken) = formEditor.previewPrice(token)
    fun openForm(action: LocalAction, token: NavigationToken) = formEditor.openForm(action, token)
    fun discardForm(token: NavigationToken) = formEditor.discardForm(token)
    fun readOpeningAllocations(token: NavigationToken, nextPage: Boolean = false) = formEditor.readOpeningAllocations(token, nextPage)
    fun countOpeningAllocation(allocationId: DomainId, token: NavigationToken) = formEditor.countOpeningAllocation(allocationId, token)
    fun confirmOpeningZero(allocationId: DomainId, zero: Boolean, token: NavigationToken) = formEditor.confirmOpeningZero(allocationId, zero, token)
    fun pageOpeningSlices(token: NavigationToken, nextPage: Boolean) = formEditor.pageOpeningSlices(token, nextPage)
    /** Receiving has no draft form until the operator selects the arrival sources. */
    suspend fun receivingChoices(kind: LocalRecordKind, cursor: String?, supplier: DomainId?, token: NavigationToken): ReceivingChoices {
        val ticket = activation
        fun available(): Boolean = current(ticket) && accepts(token) &&
            state.value.workflow == LocalWorkflow.RECEIVING && state.value.form == null &&
            !state.value.formFrozen && session.display.uiHints.canReceiveDelivery
        val unavailable = ReceivingChoices(problem = LocalServiceProblem.UNAVAILABLE)
        if (!available()) return unavailable
        val result = try {
            if (kind == LocalRecordKind.PURCHASING_DOCUMENT) {
                if (!session.display.uiHints.canViewPurchasingDocuments || supplier == null) return unavailable
                val query = LocalWorkflowQuery(
                    workflow = LocalWorkflow.PURCHASING, cursor = cursor, search = supplier.value,
                    purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.DOCUMENTS),
                )
                when (val read = gateway.read(query)) {
                    is LocalReadResult.Unavailable -> ReceivingChoices(problem = read.problem)
                    is LocalReadResult.Available -> {
                        if (read.page.workflow != query.workflow) return unavailable
                        ReceivingChoices(
                            read.page.records.filter { it.reference.kind == kind && it.supplierId == supplier && it.reference.parentId == null }
                                .map { LocalReferenceChoice(it.reference, it.title) },
                            read.page.nextCursor,
                        )
                    }
                }
            } else {
                val query = LocalReferenceQuery(LocalReferenceSource(kind), after = cursor?.let { DomainId(it) })
                when (val read = gateway.references(query)) {
                    is LocalReferenceResult.Unavailable -> ReceivingChoices(problem = read.problem)
                    is LocalReferenceResult.Available -> {
                        if (read.page.query != query) return unavailable
                        ReceivingChoices(read.page.choices, read.page.nextAfter?.value)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            unavailable
        }
        currentCoroutineContext().ensureActive()
        return if (available()) result else unavailable
    }

    data class ReceivingChoices(
        val choices: List<LocalReferenceChoice> = emptyList(),
        val next: String? = null,
        val problem: LocalServiceProblem? = null,
    )

    fun openReferencePicker(field: LocalField, token: NavigationToken, lineId: DomainId? = null) = formEditor.openReferencePicker(field, token, lineId)
    fun closeReferencePicker(token: NavigationToken) = formEditor.closeReferencePicker(token)
    fun changeReferenceId(value: String, token: NavigationToken) = formEditor.changeReferenceId(value, token)
    fun referencePage(token: NavigationToken, next: Boolean = false, exact: Boolean = false) = formEditor.referencePage(token, next, exact)
    fun chooseReference(choice: LocalReferenceChoice, token: NavigationToken) = formEditor.chooseReference(choice, token)
    fun edit(field: LocalField, value: LocalDraftValue, token: NavigationToken, lineId: DomainId? = null) = formEditor.edit(field, value, token, lineId)
    fun addLine(token: NavigationToken) = formEditor.addLine(token)
    fun duplicateLine(lineId: DomainId, token: NavigationToken) = formEditor.duplicateLine(lineId, token)
    fun removeLine(lineId: DomainId, token: NavigationToken) = formEditor.removeLine(lineId, token)
    fun confirmForm(confirmed: Boolean, token: NavigationToken) = formEditor.confirmForm(confirmed, token)

    // Action approval delegates
    fun reviewActionApproval(operationId: OperationId, token: NavigationToken) = actionApprovals.review(operationId, token)
    fun confirmActionApproval(confirmed: Boolean, token: NavigationToken) = actionApprovals.confirm(confirmed, token)
    fun openActionApproverPassword(token: NavigationToken) = actionApprovals.openPassword(token)
    fun closeActionApproverPassword(token: NavigationToken) = actionApprovals.closePassword(token)
    fun refreshActionApproval(token: NavigationToken) = actionApprovals.refresh(token)
    fun issueActionApproval(login: String, password: CharArray, token: NavigationToken) = actionApprovals.issue(login, password, token)
    fun lookupActionApproval(operationId: OperationId, token: NavigationToken) = actionApprovals.lookup(operationId, token)
    fun retireActionApproval(token: NavigationToken) = actionApprovals.retire(token)
    fun retryActionApprovalRetirement(token: NavigationToken) = actionApprovals.retryRetirement(token)
    fun canLookupActionApprovalDuringRetirement(token: NavigationToken): Boolean = actionApprovals.canLookupDuringRetirement(token)
    fun beginActionApprovalReplacement(token: NavigationToken) = actionApprovals.beginReplacement(token)
    fun closeActionApproval(token: NavigationToken) = actionApprovals.close(token)
    fun actionApprovalDisplayCurrent(token: NavigationToken): Boolean = actionApprovals.displayCurrent(token)

    // Operation lifecycle delegates
    fun stage(token: NavigationToken) = operations.stage(token)
    fun stageSubmitAndAcknowledge(token: NavigationToken) = operations.stageSubmitAndAcknowledge(token)
    fun retryStage(token: NavigationToken) = operations.retryStage(token)
    fun submit(operationId: OperationId, token: NavigationToken) = operations.submit(operationId, token)
    fun changeOriginalOperationId(value: String, token: NavigationToken) = operations.changeOriginalOperationId(value, token)
    fun lookupOriginal(token: NavigationToken) = operations.lookupOriginal(token)
    fun lookup(operationId: OperationId, token: NavigationToken) = operations.lookup(operationId, token)
    fun acknowledgeRecorded(operationId: OperationId, token: NavigationToken) = operations.acknowledgeRecorded(operationId, token)
    fun confirmRecordedPending(operationId: OperationId, token: NavigationToken) = operations.confirmRecordedPending(operationId, token)

    private fun readUnavailable(problem: LocalServiceProblem) {
        com.ukkera.pos.diagnostics.PosDiag.warn(
            component = "ui.workflow",
            event = "read_unavailable",
            fields = mapOf(
                "workflow" to state.value.workflow.name,
                "problem" to problem.name,
                "code" to com.ukkera.pos.app.ui.PosUiNoticeCodes.codeFor(problem, remoteMasterClient = session.isRemoteMasterClient),
            ),
        )
        if (problem == LocalServiceProblem.DENIED) { permissionFailure(problem); return }
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { supplierPhysical.deactivate() }
        mutableState.update { cur -> cur.copy(page = null, form = null, foodPricePreview = null, foodPricePreviewProblem = null, openingCounts = null, referencePicker = null, actionApproval = null, actionApprovalLookupWorking = false, readProblem = problem, reconnectingFromOffline = false,
            foodUnavailable = foodUnavailableReason(problem).takeIf { cur.workflow.usesFoodQueries }) }
        cleanup.attempt { permissionFailure(problem) }
        if (!cleanup.failed && problem != LocalServiceProblem.SESSION_ENDED && problem != LocalServiceProblem.DENIED)
            activateSupplierPhysical()
        cleanup.throwIfFailed()
    }

    private fun permissionFailure(problem: LocalServiceProblem) {
        if (!current()) return
        if (problem == LocalServiceProblem.SESSION_ENDED) runtime.localSessionEnded(session)
        else if (problem == LocalServiceProblem.DENIED) {
            liveReads.clearOnDenied()
            val cleanup = LocalSessionCleanup()
            cleanup.attempt { supplierPhysical.deactivate() }
            cleanup.attempt { retailPhysical.deactivate() }
            cleanup.attempt { purchasingDocuments.clearAll() }
            configurationCardGuards.clear()
            val originalId = state.value.operationId.takeUnless { state.value.recordedAcknowledged }
            val resultRead = state.value.retiredOperationRead(problem)
            operations.frozen = operations.frozen?.takeIf { it.operationId == originalId }
            operations.originalAction = operations.originalAction.takeIf { originalId != null }
            mutableState.update { cur -> cur.copy(page = null, form = null, formInput = null, openingCounts = null, referencePicker = null, actionApproval = null, actionApprovalLookupWorking = false, search = "", reference = null,
                priceDraft = null, pricePreview = null, foodPricePreview = null, foodPricePreviewProblem = null,
                foodQuery = cur.workflow.defaultFoodQuery(), kitchenBoardOrigin = null, foodUnavailable = null,
                branchReportQuery = cur.branchReportQuery.copy(after = null, expectedBranchRevision = null),
                branchReportExport = LocalBranchReportExportPresentation(),
                pending = emptyList(), pendingLoaded = false, pendingCursor = null, readProblem = problem, reconnectingFromOffline = false, liveUpdatesDeferred = false,
                originalLookupInput = "", originalLookupProblem = null,
                operationId = originalId, operation = originalId?.let { LocalOperationResult.Unresolved(it, problem) },
                operationRead = resultRead) }
            cleanup.attempt { employeeAccessDenied(this) }
            if (cleanup.failed) cleanup.attempt { runtime.localSessionEnded(session, LocalServiceProblem.STORAGE_UNCERTAIN) }
            cleanup.throwIfFailed()
            activateRetailPhysical(state.value.workflow, null, state.value.foodQuery)
        }
    }

    private fun discardStaleNavigation(kind: LocalWorkBusy) {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { supplierPhysical.deactivate() }
        cleanup.attempt { retailPhysical.deactivate() }
        cleanup.attempt { purchasingDocuments.clearAll() }
        val problem = state.value.readProblem?.takeIf { it == LocalServiceProblem.DENIED } ?: LocalServiceProblem.UNAVAILABLE
        val unresolvedId = state.value.operationId.takeUnless { state.value.recordedAcknowledged }
        val resultRead = state.value.retiredOperationRead(LocalServiceProblem.UNAVAILABLE)
        mutableState.update { cur -> cur.copy(page = null, form = null, formInput = null, openingCounts = null, referencePicker = null, actionApproval = null, actionApprovalLookupWorking = false, search = "", reference = null,
            priceDraft = null, pricePreview = null, foodPricePreview = null, foodPricePreviewProblem = null,
            foodQuery = cur.workflow.defaultFoodQuery(), kitchenBoardOrigin = null, foodUnavailable = null,
            branchReportQuery = cur.branchReportQuery.copy(after = null, expectedBranchRevision = null),
            branchReportExport = LocalBranchReportExportPresentation(),
            pending = emptyList(), pendingLoaded = false, pendingCursor = null, readProblem = problem, reconnectingFromOffline = false,
            originalLookupInput = "", originalLookupProblem = null,
            operationId = unresolvedId,
            operation = unresolvedId?.let { LocalOperationResult.Unresolved(it, LocalServiceProblem.UNAVAILABLE) },
            operationRead = resultRead) }
        if (cleanup.failed) cleanup.attempt { runtime.localSessionEnded(session, LocalServiceProblem.STORAGE_UNCERTAIN) }
        cleanup.throwIfFailed()
        activateRetailPhysical(state.value.workflow, null, state.value.foodQuery)
        activateSupplierPhysical()
        if (unresolvedId != null) operations.unresolved(unresolvedId, staging = kind == LocalWorkBusy.STAGING)
    }

    private fun run(kind: LocalWorkBusy, secret: CharArray? = null, block: suspend (WorkflowRequestTicket) -> Unit) {
        if (!current() || state.value.working || retailPhysical.blocksParentWork || supplierPhysical.blocksParentWork) { secret?.fill('\u0000'); return }
        mutableState.update { it.copy(busy = kind) }
        syncGuard()
        val ticket = WorkflowRequestTicket(activation, runtime.navigator.token(), purchasingDocuments.epoch.takeIf { kind in documentaryWorkKinds },
            actionApprovals.epoch.takeIf { kind in approvalWorkKinds })
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try { if (current(ticket)) block(ticket) }
            catch (cancelled: CancellationException) {
                if (current(ticket) && kind in approvalWorkKinds) actionApprovals.workFailed(kind)
                if (current(ticket) && kind in documentaryWorkKinds) purchasingDocuments.workFailed(kind, cancelled = true)
                if (current(ticket) && kind in setOf(LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP))
                    branchReports.applyExportResult(LocalBranchReportExportResult.Unavailable(fileProblem = LocalBranchReportFileProblem.RECOVERY_REQUIRED))
                if (current(ticket) && kind == LocalWorkBusy.ACKNOWLEDGING) operations.acknowledgementUnavailable(LocalServiceProblem.UNAVAILABLE)
                if (current(ticket) && kind == LocalWorkBusy.ORIGINAL_LOOKUP) operations.originalLookupUnavailable(LocalServiceProblem.UNAVAILABLE)
                if (current(ticket) && kind in setOf(LocalWorkBusy.STAGING, LocalWorkBusy.SUBMITTING, LocalWorkBusy.LOOKUP))
                    state.value.operationId?.let { operations.unresolved(it, staging = kind == LocalWorkBusy.STAGING) }
                throw cancelled
            } catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "workflow.controller",
                    event = "work_failed",
                    fields = mapOf("kind" to kind.name, "workflow" to state.value.workflow.name),
                    error = failure,
                )
                if (current(ticket)) when (kind) {
                    in approvalWorkKinds -> actionApprovals.workFailed(kind)
                    in documentaryWorkKinds -> purchasingDocuments.workFailed(kind)
                    LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP ->
                        branchReports.applyExportResult(LocalBranchReportExportResult.Unavailable(serviceProblem = LocalServiceProblem.UNAVAILABLE,
                            fileProblem = LocalBranchReportFileProblem.RECOVERY_REQUIRED))
                    LocalWorkBusy.STAGING, LocalWorkBusy.SUBMITTING, LocalWorkBusy.LOOKUP ->
                        state.value.operationId?.let { operations.unresolved(it, staging = kind == LocalWorkBusy.STAGING) }
                    LocalWorkBusy.PENDING -> liveReads.applyPending(LocalPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE), null)
                    LocalWorkBusy.ORIGINAL_LOOKUP -> operations.originalLookupUnavailable(LocalServiceProblem.UNAVAILABLE)
                    LocalWorkBusy.REFERENCES -> formEditor.referenceUnavailable(LocalServiceProblem.UNAVAILABLE)
                    LocalWorkBusy.FOOD_PREVIEW -> food.previewUnavailable(LocalServiceProblem.UNAVAILABLE)
                    LocalWorkBusy.ACKNOWLEDGING -> operations.acknowledgementUnavailable(LocalServiceProblem.UNAVAILABLE)
                    LocalWorkBusy.ATTACHMENT_REVIEW -> mutableState.update { it.copy(
                        page = null, readProblem = LocalServiceProblem.UNAVAILABLE, pendingLoaded = false) }
                    else -> if (kind == LocalWorkBusy.READING && state.value.form?.descriptor?.openingAllocations != null)
                        formEditor.openingReadUnavailable(LocalServiceProblem.UNAVAILABLE)
                    else readUnavailable(LocalServiceProblem.UNAVAILABLE)
                }
            } finally {
                val isCurrentWork = work === currentCoroutineContext()[Job]
                if (kind == LocalWorkBusy.ACTION_APPROVAL_RETIRE && isCurrentWork) {
                    actionApprovals.onRetireWorkFinished(ticket.activation)
                }
                if (current(ticket.activation) && isCurrentWork) {
                    if (!runtime.navigator.isStructurallyCurrent(ticket.navigation)) {
                        if (kind !in setOf(LocalWorkBusy.READING, LocalWorkBusy.PENDING, LocalWorkBusy.REFERENCES, LocalWorkBusy.FOOD_PREVIEW)) {
                            discardStaleNavigation(kind)
                        }
                    }
                    mutableState.update { it.copy(busy = LocalWorkBusy.NONE,
                        reconnectingFromOffline = if (kind == LocalWorkBusy.READING || kind == LocalWorkBusy.ATTACHMENT_REVIEW) false else it.reconnectingFromOffline,
                        purchasingDocuments = it.purchasingDocuments.copy(workingDocumentId = null)) }
                    work = null
                    if (kind == LocalWorkBusy.READING) liveReads.onReadingWorkCompleted()
                    syncGuard()
                }
            }
        }
        job.invokeOnCompletion { secret?.fill('\u0000') }
        work = job
        job.start()
    }

    fun updateFastRegisterLeaveGuard(desired: LeaveGuard) {
        if (fastRegisterLeaveGuard == desired) return
        fastRegisterLeaveGuard = desired
        syncGuard()
    }

    private fun syncGuard() {
        if (!current()) return
        val desired = when {
            fastRegisterLeaveGuard == LeaveGuard.CRITICAL -> LeaveGuard.CRITICAL
            configurationAnyWorking -> LeaveGuard.CRITICAL
            retailPhysical.leaveGuard == LeaveGuard.CRITICAL || supplierPhysical.leaveGuard == LeaveGuard.CRITICAL -> LeaveGuard.CRITICAL
            state.value.busy in setOf(LocalWorkBusy.STAGING, LocalWorkBusy.SUBMITTING, LocalWorkBusy.ACKNOWLEDGING,
                LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP, LocalWorkBusy.DOCUMENT_IMPORT,
                LocalWorkBusy.DOCUMENT_SAVE, LocalWorkBusy.DOCUMENT_TRANSFER, LocalWorkBusy.DOCUMENT_DOWNLOAD,
                LocalWorkBusy.DOCUMENT_COMPLETION_RETRY, LocalWorkBusy.ACTION_APPROVAL_ISSUE, LocalWorkBusy.ACTION_APPROVAL_RETIRE) -> LeaveGuard.CRITICAL
            fastRegisterLeaveGuard == LeaveGuard.DIRTY -> LeaveGuard.DIRTY
            retailPhysical.leaveGuard == LeaveGuard.DIRTY || supplierPhysical.leaveGuard == LeaveGuard.DIRTY -> LeaveGuard.DIRTY
            configurationAnyDraft -> LeaveGuard.DIRTY
            state.value.actionApproval?.let { it.passwordEntry || it.confirmed } == true -> LeaveGuard.DIRTY
            state.value.purchasingDocuments.hasDraft -> LeaveGuard.DIRTY
            (state.value.form?.dirty == true || state.value.formInput?.dirty == true) && !state.value.formFrozen -> LeaveGuard.DIRTY
            else -> LeaveGuard.CLEAN
        }
        // Physical captures, publication cards, documents and approvals do not outlive a pause.
        val survivesPause = desired == LeaveGuard.DIRTY && !configurationAnyDraft &&
            retailPhysical.leaveGuard == LeaveGuard.CLEAN && supplierPhysical.leaveGuard == LeaveGuard.CLEAN &&
            state.value.actionApproval == null && !state.value.purchasingDocuments.hasDraft
        if (desired == guardKind && survivesPause == guardSurvivesPause) { liveReads.applyDeferredReadUpdate(); return }
        editorBeforeGuard = runtime.navigator.state.value.revision
        if (desired == LeaveGuard.CLEAN) removeGuard()
        else {
            guard = runtime.navigator.registerGuard(owner.entryId, desired, survivesPause)
            guardKind = if (guard != null) desired else LeaveGuard.CLEAN
            guardSurvivesPause = guard != null && survivesPause
        }
        editorAfterGuard = runtime.navigator.state.value.revision
        liveReads.applyDeferredReadUpdate()
    }

    private fun removeGuard() {
        guard?.let(runtime.navigator::removeGuard)
        guard = null
        guardKind = LeaveGuard.CLEAN
        guardSurvivesPause = false
    }
}
