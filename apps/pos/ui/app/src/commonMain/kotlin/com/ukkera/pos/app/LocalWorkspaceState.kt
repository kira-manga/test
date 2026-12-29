package com.ukkera.pos.app

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId

internal enum class LocalWorkBusy { NONE, READING, FOOD_PREVIEW, REFERENCES, STAGING, SUBMITTING, LOOKUP, ORIGINAL_LOOKUP, PENDING, ACKNOWLEDGING, REPORT_EXPORT, REPORT_EXPORT_LOOKUP, ATTACHMENT_REVIEW,
    DOCUMENT_IMPORT, DOCUMENT_SAVE, DOCUMENT_SOURCES, DOCUMENT_TRANSFER, DOCUMENT_DOWNLOAD, DOCUMENT_MEDIA_PREVIEW, DOCUMENT_COMPLETION_RETRY, ACTION_APPROVAL_PREVIEW, ACTION_APPROVAL_ISSUE, ACTION_APPROVAL_LOOKUP, ACTION_APPROVAL_RETIRE, ACTION_APPROVAL_REPLACE }

internal val approvalWorkKinds = setOf(LocalWorkBusy.ACTION_APPROVAL_PREVIEW, LocalWorkBusy.ACTION_APPROVAL_ISSUE, LocalWorkBusy.ACTION_APPROVAL_LOOKUP,
    LocalWorkBusy.ACTION_APPROVAL_RETIRE, LocalWorkBusy.ACTION_APPROVAL_REPLACE)

internal val documentaryWorkKinds = setOf(LocalWorkBusy.DOCUMENT_IMPORT, LocalWorkBusy.DOCUMENT_SAVE,
    LocalWorkBusy.DOCUMENT_SOURCES, LocalWorkBusy.DOCUMENT_TRANSFER, LocalWorkBusy.DOCUMENT_DOWNLOAD, LocalWorkBusy.DOCUMENT_MEDIA_PREVIEW, LocalWorkBusy.DOCUMENT_COMPLETION_RETRY)

/** Ephemeral read controls, bound only to metadata returned by an authorized SKU read. */
internal data class LocalPricePreviewDraft(
    val controls: LocalPriceReadControls,
    val quantity: String = "",
    val channel: String? = null,
    val issue: LocalField? = null,
)

/** Only explicit zero decisions and a page coordinate supplement the entered physical slices.
 * No missing row/read or deleted slice is converted into a zero count. */
internal data class LocalOpeningCountDraft(
    val zeroAllocations: Set<DomainId> = emptySet(),
    val lineOffset: Int = 0,
    val sourceProblem: LocalServiceProblem? = null,
) {
    init { require(zeroAllocations.size <= LocalOpeningAllocationPage.MAX_ALLOCATIONS && lineOffset >= 0) }
}

internal data class LocalOpeningCountProgress(
    val totalAllocations: Int,
    val zeroAllocations: Int,
    val positiveAllocations: Int,
    val unfinishedAllocations: Int,
    val positiveSlices: Int,
    val canSave: Boolean,
)

/** Original-result knowledge only; no previously returned summary, record or FOOD projection. */
internal data class LocalOperationReadContinuation(val recorded: Boolean, val problem: LocalServiceProblem? = null)

internal val connectivityReadProblems: Set<LocalServiceProblem> = setOf(
    LocalServiceProblem.UNAVAILABLE,
    LocalServiceProblem.STORAGE_UNCERTAIN,
    LocalServiceProblem.RETRY_LATER,
    LocalServiceProblem.SESSION_ENDED,
)

internal data class LocalWorkspaceState(
    val workflow: LocalWorkflow = LocalWorkflow.CHECKOUT,
    val search: String = "",
    val reference: LocalRecordReference? = null,
    val page: LocalWorkflowPage? = null,
    val priceDraft: LocalPricePreviewDraft? = null,
    /** Last explicitly submitted read; an edited draft never silently replaces this query. */
    val pricePreview: LocalPricePreviewQuery? = null,
    val foodPricePreview: LocalFoodPricePreview? = null,
    val foodPricePreviewProblem: LocalServiceProblem? = null,
    val branchReportQuery: LocalBranchReportQuery = LocalBranchReportQuery(LocalBranchReportSection.CASH_SESSIONS),
    val branchReportExport: LocalBranchReportExportPresentation = LocalBranchReportExportPresentation(),
    val foodQuery: LocalFoodUiQuery = workflow.defaultFoodQuery(),
    /** A read selector only; never a retained task projection or an authority grant. */
    val kitchenBoardOrigin: LocalFoodUiQuery.StationTasks? = null,
    val foodUnavailable: LocalFoodUnavailable? = null,
    val purchasingQuery: LocalPurchasingUiQuery = LocalPurchasingUiQuery(),
    val purchasingDocuments: LocalPurchasingDocumentPresentation = LocalPurchasingDocumentPresentation(),
    val returnQuery: LocalReturnUiQuery = LocalReturnUiQuery(),
    val cashQuery: LocalCashUiQuery = LocalCashUiQuery(),
    val inventorySection: LocalInventorySection = LocalInventorySection.QUANTITIES,
    val readProblem: LocalServiceProblem? = null,
    val reconnectingFromOffline: Boolean = false,
    val busy: LocalWorkBusy = LocalWorkBusy.NONE,
    val pending: List<LocalPendingOperation> = emptyList(),
    val pendingLoaded: Boolean = false,
    val pendingProblem: LocalServiceProblem? = null,
    val pendingCursor: String? = null,
    val pendingPageIsFirst: Boolean = true,
    /** Ephemeral read input only; never a staged identity, saved continuation or authority. */
    val originalLookupInput: String = "",
    val originalLookupProblem: LocalServiceProblem? = null,
    val form: LocalFormDraft? = null,
    val formInput: LocalFormInputContinuation? = null,
    val openingCounts: LocalOpeningCountDraft? = null,
    val referencePicker: LocalReferencePickerState? = null,
    val issue: LocalInputIssue? = null,
    val stageProblem: LocalServiceProblem? = null,
    val operationId: OperationId? = null,
    val operation: LocalOperationResult? = null,
    val operationRead: LocalOperationReadContinuation? = null,
    val stageUncertain: Boolean = false,
    val recordedAcknowledged: Boolean = false,
    val acknowledgementProblem: LocalServiceProblem? = null,
    val attachmentReviewRequired: Boolean = false,
    val actionApproval: LocalActionApprovalPresentation? = null,
    val actionApprovalLookupWorking: Boolean = false,
    val liveUpdatesDeferred: Boolean = false,
) {
    val working: Boolean get() = busy != LocalWorkBusy.NONE
    val managerOrderReview: Boolean get() = workflow.isManagerOrderReview(search)
    val managerOrderContext: Boolean get() = workflow.isManagerOrderContext(search)
    val recoveryRequired: Boolean get() = !pendingLoaded || pendingProblem != null || pending.isNotEmpty() ||
        pendingCursor != null || !pendingPageIsFirst || operationId != null && !recordedAcknowledged
    /** True only when an actual unresolved/pending operation or pending-read failure exists (never routine initial loading). */
    val hasConfirmedRecoveryBlocker: Boolean get() =
        pendingProblem != null || pending.isNotEmpty() || pendingCursor != null ||
            !pendingPageIsFirst || (operationId != null && !recordedAcknowledged)
    val canStart: Boolean get() = !managerOrderReview && !working && actionApproval == null && !attachmentReviewRequired && !recoveryRequired && page != null && form == null && formInput == null && !purchasingDocuments.hasDraft
    val formFrozen: Boolean get() = operationId != null && operation !is LocalOperationResult.Recorded
    val canLookupOriginal: Boolean get() = !managerOrderReview && !working && actionApproval == null &&
        !attachmentReviewRequired && form == null && formInput == null && !purchasingDocuments.hasDraft &&
        (operationId == null || recordedAcknowledged)
    val openingCountProgress: LocalOpeningCountProgress? get() = countedOpeningProgress(form, openingCounts)
    val openingCanSave: Boolean get() = openingCountProgress?.canSave != false && issue?.tooLarge != true
}

internal fun LocalWorkspaceState.retiredOperationRead(problem: LocalServiceProblem? = null): LocalOperationReadContinuation? =
    operationId?.takeUnless { recordedAcknowledged }?.let { id ->
        LocalOperationReadContinuation((operation as? LocalOperationResult.Recorded)?.operationId == id || operationRead?.recorded == true, problem)
    }

/** Refusal-only UI binding. The Master independently authorizes the current target. */
internal fun LocalActionForm.matchesManagerReassignment(search: String): Boolean {
    if (!search.startsWith("reassign:") || action != LocalAction.ORDER_REASSIGN || version != 2 ||
        fields.any { it !is LocalFormField.Scalar }) return false
    val scalars = fields.filterIsInstance<LocalFormField.Scalar>()
    fun fixed(field: LocalField): LocalScalarValue? = scalars.singleOrNull { it.field == field }
        ?.takeIf { it.required && it.readOnly }?.initialValue
    return (fixed(LocalField.ORDER_ID) as? LocalScalarValue.Identifier)?.value?.value == search.removePrefix("reassign:") &&
        fixed(LocalField.PREVIOUS_OWNER_ID) is LocalScalarValue.Identifier &&
        (fixed(LocalField.EXPECTED_REVISION) as? LocalScalarValue.Integer)?.value?.let { it >= 0 } == true
}

/** SAME-entry data only. No gateway, credentials, native preparation, instruction or file lease. */
internal data class LocalWorkflowContinuation(
    val workspace: LocalWorkspaceState,
    val frozen: LocalCommandIntent?,
    val originalAction: LocalAction?,
    val retail: LocalRetailDraftContinuation?,
    val supplier: LocalSupplierDraftContinuation?,
)

/**
 * Bounded continuity after report/cost-only changes. These workflows expose no cost/margin
 * inputs. Keep original recovery IDs/bodies and permitted entered data, not returned results,
 * unrelated editors, read controls, cursors, confirmations or physical action capabilities.
 */
internal fun LocalWorkflowContinuation.cashierPolicyContinuation(): LocalWorkflowContinuation? {
    if (workspace.workflow !in setOf(LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS) ||
        originalAction?.canAppearIn(workspace.workflow) == false) return null
    val recover = workspace.operationId?.takeUnless { workspace.recordedAcknowledged }
    return copy(workspace = workspace.copy(page = null, priceDraft = null, pricePreview = null, foodPricePreview = null, foodPricePreviewProblem = null,
        branchReportQuery = LocalBranchReportQuery(LocalBranchReportSection.CASH_SESSIONS),
        branchReportExport = LocalBranchReportExportPresentation(), foodQuery = LocalFoodUiQuery.MyChecks(),
        kitchenBoardOrigin = null, foodUnavailable = null, purchasingQuery = LocalPurchasingUiQuery(),
        purchasingDocuments = LocalPurchasingDocumentPresentation(), actionApproval = null, actionApprovalLookupWorking = false, returnQuery = LocalReturnUiQuery(),
        cashQuery = LocalCashUiQuery(), inventorySection = LocalInventorySection.QUANTITIES,
        reconnectingFromOffline = false,
        pending = emptyList(), pendingLoaded = false, pendingCursor = null, pendingPageIsFirst = true,
        referencePicker = null, openingCounts = null, form = null, originalLookupInput = "", originalLookupProblem = null,
        formInput = (workspace.formInput ?: workspace.form?.inputContinuation()).takeIf { recover == null },
        operationId = recover,
        operation = recover?.let { LocalOperationResult.Unresolved(it, LocalServiceProblem.UNAVAILABLE) },
        operationRead = workspace.retiredOperationRead(),
        recordedAcknowledged = false, attachmentReviewRequired = true),
        frozen = frozen.takeIf { recover != null }, originalAction = originalAction.takeIf { recover != null },
        retail = retail?.takeIf { it.workflow == workspace.workflow }?.let {
            it.copy(foodCollectionId = null, foodRefundId = null,
                observation = it.observation.copy(selected = null, confirmed = false))
        }, supplier = null)
}
