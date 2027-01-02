package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.PosStringPair
import com.ukkera.pos.types.DomainId

/**
 * Data-driven policy table mapping each [LocalSessionWorkspaceMode] to its allowed routes,
 * activation gates, workspace compatibility predicate, physical-control eligibility, and
 * localized restricted-mode header/notice copy.
 *
 * Replaces repeated 14-mode boolean cascades in [LocalWorkflowController] and `LocalWorkflowScreens`.
 */
internal class WorkspaceModePolicy(
    val mode: LocalSessionWorkspaceMode,
    val invoiceAction: LocalAction? = null,
    val isNonphysicalOnly: Boolean = false,
    val retainsPhysicalContinuationInert: Boolean = false,
    val requiresPendingLoadedOnAttachmentReview: Boolean = false,
    val initialWorkflow: LocalWorkflow = LocalWorkflow.CHECKOUT,
    val allowsRetailPhysical: Boolean = true,
    val allowsSupplierCash: Boolean = true,
    val routeAllowed: (AppArea, AppRoute) -> Boolean = { _, _ -> true },
    val activationAllowed: (LocalWorkflow, LocalRecordReference?, LocalFoodUiQuery?) -> Boolean = { _, _, _ -> true },
    val workspaceCompatible: (LocalWorkflowController) -> Boolean = { true },
    val headerTitle: PosStringPair? = null,
    val headerSubtitle: PosStringPair? = null,
    val modeNotice: PosStringPair? = null,
) {
    val isInvoiceOnly: Boolean get() = invoiceAction != null

    fun defaultReturnQuery(): LocalReturnUiQuery = LocalReturnUiQuery(
        if (mode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY) {
            LocalReturnSection.RECEIPTS
        } else {
            LocalReturnSection.CASES
        },
    )

    fun defaultPurchasingQuery(reference: LocalRecordReference? = null): LocalPurchasingUiQuery =
        LocalPurchasingUiQuery(
            if (isInvoiceOnly) {
                if (reference?.kind == LocalRecordKind.PURCHASE) LocalPurchasingSection.ORDERS else LocalPurchasingSection.INVOICES
            } else {
                LocalPurchasingSection.SUPPLIERS
            },
        )

    /**
     * Single source of truth for restricted-mode screen incompatibility checks shared between
     * [LocalWorkflowController] and `LocalWorkflowModeGuards`.
     */
    fun screenIncompatibleNotice(controller: LocalWorkflowController, state: LocalWorkspaceState): PosStringPair? = when (mode) {
        LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY ->
            if (!controller.invoiceWorkspaceCompatible()) PosStringPair(
                Res.string.pos_workflow_this_capture_only_connection_cannot_en,
                Res.string.pos_workflow_this_capture_only_connection_cannot_ar,
            ) else null
        LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY ->
            if (!controller.invoiceWorkspaceCompatible()) PosStringPair(
                Res.string.pos_workflow_this_matching_only_connection_cannot_en,
                Res.string.pos_workflow_this_matching_only_connection_cannot_ar,
            ) else null
        LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY ->
            if (!controller.foodTableAssignmentWorkspaceCompatible()) PosStringPair(
                Res.string.pos_workflow_review_this_retained_selection_or_re_en,
                Res.string.pos_workflow_review_this_retained_selection_or_re_ar,
            ) else null
        LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY ->
            if (!controller.foodCheckWorkspaceCompatible()) PosStringPair(
                Res.string.pos_workflow_review_this_retained_selection_or_re_44a97d_en,
                Res.string.pos_workflow_review_this_retained_selection_or_re_44a97d_ar,
            ) else null
        LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY ->
            if (!controller.foodCashFinancialWorkspaceCompatible()) PosStringPair(
                Res.string.pos_workflow_this_financial_only_connection_canno_en,
                Res.string.pos_workflow_this_financial_only_connection_canno_ar,
            ) else null
        LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY ->
            if (!controller.paymentCorrectionWorkspaceCompatible()) PosStringPair(
                Res.string.pos_workflow_review_this_retained_selection_or_re_cbb49b_en,
                Res.string.pos_workflow_review_this_retained_selection_or_re_cbb49b_ar,
            ) else null
        LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY ->
            if (!controller.customerReceiptWorkspaceCompatible()) PosStringPair(
                Res.string.pos_workflow_review_this_retained_selection_or_re_customer_receipt_en,
                Res.string.pos_workflow_review_this_retained_selection_or_re_customer_receipt_ar,
            ) else null
        LocalSessionWorkspaceMode.KITCHEN_ONLY ->
            if (!isKitchenOnlyWorkspaceCompatible(state)) PosStringPair(
                Res.string.pos_workflow_review_this_retained_selection_or_re_969c24_en,
                Res.string.pos_workflow_review_this_retained_selection_or_re_969c24_ar,
            ) else null
        LocalSessionWorkspaceMode.SUPPLIER_ONLY ->
            if (!isSupplierOnlyWorkspaceCompatible(state)) PosStringPair(
                Res.string.pos_workflow_the_retained_selection_or_draft_is_o_en,
                Res.string.pos_workflow_the_retained_selection_or_draft_is_o_ar,
            ) else null
        LocalSessionWorkspaceMode.WAREHOUSE_ONLY ->
            if (!isWarehouseOnlyWorkspaceCompatible(state)) PosStringPair(
                Res.string.pos_workflow_review_this_retained_selection_or_dr_en,
                Res.string.pos_workflow_review_this_retained_selection_or_dr_ar,
            ) else null
        LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY ->
            if (!isStockTransfersOnlyWorkspaceCompatible(state)) PosStringPair(
                Res.string.pos_workflow_review_this_retained_selection_or_re_edb5a2_en,
                Res.string.pos_workflow_review_this_retained_selection_or_re_edb5a2_ar,
            ) else null
        else -> null
    }

    companion object {
        private val policyFiltered = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.POLICY_FILTERED,
        )
        private val authenticationOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.AUTHENTICATION_ONLY,
        )
        private val supplierOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.SUPPLIER_ONLY,
            allowsSupplierCash = false,
            routeAllowed = { area, _ -> area == AppArea.PURCHASING },
            headerTitle = PosStringPair(
                Res.string.pos_workflow_suppliers_en,
                Res.string.pos_workflow_suppliers_ar,
            ),
            modeNotice = PosStringPair(
                Res.string.pos_workflow_supplier_directory_only_each_page_is_en,
                Res.string.pos_workflow_supplier_directory_only_each_page_is_ar,
            ),
        )
        private val warehouseOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.WAREHOUSE_ONLY,
            routeAllowed = { area, _ -> area == AppArea.SETUP },
            headerTitle = PosStringPair(
                Res.string.pos_workflow_warehouses_en,
                Res.string.pos_workflow_warehouses_ar,
            ),
            modeNotice = PosStringPair(
                Res.string.pos_workflow_browse_the_warehouse_directory_creat_en,
                Res.string.pos_workflow_browse_the_warehouse_directory_creat_ar,
            ),
        )
        private val reportsOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.REPORTS_ONLY,
            routeAllowed = { area, _ -> area == AppArea.REPORTS },
        )
        private val stockTransfersOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY,
            routeAllowed = { area, _ -> area == AppArea.STOCK },
            headerTitle = PosStringPair(
                Res.string.pos_workflow_same_branch_stock_transfers_en,
                Res.string.pos_workflow_same_branch_stock_transfers_ar,
            ),
            modeNotice = PosStringPair(
                Res.string.pos_workflow_select_an_item_then_its_exact_positi_en,
                Res.string.pos_workflow_select_an_item_then_its_exact_positi_ar,
            ),
        )
        private val kitchenOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.KITCHEN_ONLY,
            routeAllowed = { area, route ->
                area == AppArea.ORDERS &&
                    route !is AppRoute.Order &&
                    route != AppRoute.Food &&
                    route !is AppRoute.FoodOrder &&
                    route !is AppRoute.FoodHandoff
            },
            activationAllowed = { workflow, reference, food ->
                workflow == LocalWorkflow.KITCHEN &&
                    reference == null &&
                    food?.canAppearIn(LocalWorkflow.KITCHEN) != false
            },
            modeNotice = PosStringPair(
                Res.string.pos_workflow_choose_your_station_and_a_task_revie_en,
                Res.string.pos_workflow_choose_your_station_and_a_task_revie_ar,
            ),
        )
        private val retailOrdersOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY,
            activationAllowed = { workflow, reference, food ->
                workflow in setOf(LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS) &&
                    food == null &&
                    reference?.kind?.let { it in setOf(LocalRecordKind.ORDER, LocalRecordKind.SKU) } != false
            },
        )
        private val paymentCorrectionsOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY,
            isNonphysicalOnly = true,
            allowsRetailPhysical = false,
            routeAllowed = { _, route -> paymentCorrectionUiRoute(route) },
            activationAllowed = { workflow, reference, food ->
                workflow in paymentCorrectionUiWorkflows &&
                    food == null &&
                    reference?.isPaymentCorrectionUiSelection() != false
            },
            workspaceCompatible = { it.paymentCorrectionWorkspaceCompatible() },
            headerTitle = PosStringPair(
                Res.string.pos_workflow_historical_payment_classification_en,
                Res.string.pos_workflow_historical_payment_classification_ar,
            ),
            headerSubtitle = PosStringPair(
                Res.string.pos_workflow_look_up_the_original_sale_select_its_en,
                Res.string.pos_workflow_look_up_the_original_sale_select_its_ar,
            ),
            modeNotice = PosStringPair(
                Res.string.pos_workflow_enter_payment_correction_sale_uuid_t_9c974c_en,
                Res.string.pos_workflow_enter_payment_correction_sale_uuid_t_9c974c_ar,
            ),
        )
        private val customerReceiptsOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY,
            isNonphysicalOnly = true,
            routeAllowed = { _, route -> customerReceiptUiRoute(route) },
            activationAllowed = { workflow, reference, food ->
                workflow in customerReceiptUiWorkflows &&
                    food == null &&
                    reference?.isCustomerReceiptUiSelection() != false
            },
            workspaceCompatible = { it.customerReceiptWorkspaceCompatible() },
        )
        private val foodChecksOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY,
            isNonphysicalOnly = true,
            requiresPendingLoadedOnAttachmentReview = true,
            allowsRetailPhysical = false,
            routeAllowed = { _, route -> foodCheckUiRoute(route) },
            activationAllowed = { workflow, reference, food ->
                workflow == LocalWorkflow.FOOD &&
                    reference == null &&
                    food?.isFoodCheckUiQuery() != false
            },
            workspaceCompatible = { it.foodCheckWorkspaceCompatible() },
            modeNotice = PosStringPair(
                Res.string.pos_workflow_browse_your_own_checks_open_an_empty_en,
                Res.string.pos_workflow_browse_your_own_checks_open_an_empty_ar,
            ),
        )
        private val foodCashFinancialOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY,
            isNonphysicalOnly = true,
            retainsPhysicalContinuationInert = true,
            requiresPendingLoadedOnAttachmentReview = true,
            initialWorkflow = LocalWorkflow.FOOD,
            allowsRetailPhysical = false,
            routeAllowed = { _, route -> foodCashFinancialUiRoute(route) },
            activationAllowed = { workflow, reference, food ->
                workflow == LocalWorkflow.FOOD &&
                    reference == null &&
                    food?.isFoodCashFinancialUiQuery() != false
            },
            workspaceCompatible = { it.foodCashFinancialWorkspaceCompatible() },
            headerTitle = PosStringPair(
                Res.string.pos_workflow_food_collection_accounting_and_origi_en,
                Res.string.pos_workflow_food_collection_accounting_and_origi_ar,
            ),
            modeNotice = PosStringPair(
                Res.string.pos_workflow_use_an_explicitly_selected_new_finan_en,
                Res.string.pos_workflow_use_an_explicitly_selected_new_finan_ar,
            ),
        )
        private val foodTableAssignmentsOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY,
            isNonphysicalOnly = true,
            requiresPendingLoadedOnAttachmentReview = true,
            allowsRetailPhysical = false,
            routeAllowed = { _, route -> foodTableAssignmentUiRoute(route) },
            activationAllowed = { workflow, reference, food ->
                workflow == LocalWorkflow.FOOD &&
                    reference == null &&
                    food?.isFoodTableAssignmentUiQuery() != false
            },
            workspaceCompatible = { it.foodTableAssignmentWorkspaceCompatible() },
            headerTitle = PosStringPair(
                Res.string.pos_workflow_managed_table_assignment_en,
                Res.string.pos_workflow_managed_table_assignment_ar,
            ),
            modeNotice = PosStringPair(
                Res.string.pos_workflow_read_your_own_check_and_its_current_en,
                Res.string.pos_workflow_read_your_own_check_and_its_current_ar,
            ),
        )
        private val invoiceCaptureOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY,
            invoiceAction = LocalAction.SUPPLIER_INVOICE_CAPTURE,
            isNonphysicalOnly = true,
            retainsPhysicalContinuationInert = true,
            requiresPendingLoadedOnAttachmentReview = true,
            initialWorkflow = LocalWorkflow.PURCHASING,
            allowsRetailPhysical = false,
            allowsSupplierCash = false,
            routeAllowed = { area, _ -> area == AppArea.PURCHASING },
            activationAllowed = { workflow, reference, food ->
                workflow == LocalWorkflow.PURCHASING &&
                    food == null &&
                    (reference == null || invoiceUiSections.any { reference.isInvoiceUiSelection(it) })
            },
            workspaceCompatible = { it.invoiceWorkspaceCompatible() },
            headerTitle = PosStringPair(
                Res.string.pos_workflow_supplier_invoice_claim_capture_en,
                Res.string.pos_workflow_supplier_invoice_claim_capture_ar,
            ),
            modeNotice = PosStringPair(
                Res.string.pos_workflow_capture_the_supplier_s_actual_goods_en,
                Res.string.pos_workflow_capture_the_supplier_s_actual_goods_ar,
            ),
        )
        private val invoiceMatchingOnly = WorkspaceModePolicy(
            mode = LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY,
            invoiceAction = LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE,
            isNonphysicalOnly = true,
            retainsPhysicalContinuationInert = true,
            requiresPendingLoadedOnAttachmentReview = true,
            initialWorkflow = LocalWorkflow.PURCHASING,
            allowsRetailPhysical = false,
            allowsSupplierCash = false,
            routeAllowed = { area, _ -> area == AppArea.PURCHASING },
            activationAllowed = { workflow, reference, food ->
                workflow == LocalWorkflow.PURCHASING &&
                    food == null &&
                    (reference == null || invoiceUiSections.any { reference.isInvoiceUiSelection(it) })
            },
            workspaceCompatible = { it.invoiceWorkspaceCompatible() },
            headerTitle = PosStringPair(
                Res.string.pos_workflow_captured_invoice_matching_and_payabl_en,
                Res.string.pos_workflow_captured_invoice_matching_and_payabl_ar,
            ),
            modeNotice = PosStringPair(
                Res.string.pos_workflow_select_a_captured_invoice_and_the_ex_en,
                Res.string.pos_workflow_select_a_captured_invoice_and_the_ex_ar,
            ),
        )

        fun forMode(mode: LocalSessionWorkspaceMode): WorkspaceModePolicy = when (mode) {
            LocalSessionWorkspaceMode.POLICY_FILTERED -> policyFiltered
            LocalSessionWorkspaceMode.AUTHENTICATION_ONLY -> authenticationOnly
            LocalSessionWorkspaceMode.SUPPLIER_ONLY -> supplierOnly
            LocalSessionWorkspaceMode.WAREHOUSE_ONLY -> warehouseOnly
            LocalSessionWorkspaceMode.REPORTS_ONLY -> reportsOnly
            LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY -> stockTransfersOnly
            LocalSessionWorkspaceMode.KITCHEN_ONLY -> kitchenOnly
            LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY -> retailOrdersOnly
            LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY -> paymentCorrectionsOnly
            LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY -> customerReceiptsOnly
            LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY -> foodChecksOnly
            LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY -> foodCashFinancialOnly
            LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY -> foodTableAssignmentsOnly
            LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY -> invoiceCaptureOnly
            LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY -> invoiceMatchingOnly
        }
    }
}

internal val LocalSessionWorkspaceMode.policy: WorkspaceModePolicy
    get() = WorkspaceModePolicy.forMode(this)

internal fun isPaymentCorrectionWorkspaceCompatible(
    state: LocalWorkspaceState,
    originalAction: LocalAction?,
    frozen: LocalCommandIntent?,
): Boolean = state.isPaymentCorrectionUiWorkspace() &&
    originalAction?.let { it == LocalAction.PAYMENT_CLASSIFICATION_CORRECT } != false &&
    frozen?.let { it.action == LocalAction.PAYMENT_CLASSIFICATION_CORRECT && it.formVersion == 1 &&
        it.lineField == null && it.lines.isEmpty() } != false

internal fun isInvoiceWorkspaceCompatible(
    invoiceAction: LocalAction?,
    state: LocalWorkspaceState,
    originalAction: LocalAction?,
    frozen: LocalCommandIntent?,
    hasRetainedPhysical: Boolean,
): Boolean {
    val action = invoiceAction ?: return true
    return state.workflow == LocalWorkflow.PURCHASING && state.purchasingQuery.section in invoiceUiSections &&
        state.reference?.isInvoiceUiSelection(state.purchasingQuery.section) != false &&
        state.form?.isInvoiceUiDraft(action, state.reference) != false &&
        state.formInput?.isInvoiceUiInput(action, state.reference) != false &&
        state.referencePicker?.source?.kind?.let { action == LocalAction.SUPPLIER_INVOICE_CAPTURE &&
            it in setOf(LocalRecordKind.SUPPLIER, LocalRecordKind.SKU) } != false &&
        state.page?.isInvoiceUiPage(state.purchasingQuery.section, action, state.reference) != false &&
        state.pending.all { it.isInvoiceUiPending(action) } &&
        state.operation?.isInvoiceUiResult(action) != false && state.actionApproval == null && !state.purchasingDocuments.hasDraft &&
        state.openingCounts == null && state.priceDraft == null && state.pricePreview == null && state.foodPricePreview == null &&
        originalAction?.let { it == action } != false &&
        frozen?.let { it.isInvoiceUiIntent(action) && it.operationId == state.operationId && it.action == originalAction } != false &&
        !hasRetainedPhysical
}

internal fun isFoodCheckWorkspaceCompatible(
    foodChecksOnly: Boolean,
    state: LocalWorkspaceState,
    originalAction: LocalAction?,
    frozen: LocalCommandIntent?,
): Boolean = !foodChecksOnly || state.isFoodCheckUiWorkspace() &&
    originalAction?.let { it in foodCheckUiActions } != false &&
    frozen?.let { it.isFoodCheckUiIntent() && it.operationId == state.operationId && it.action == originalAction } != false &&
    state.operation?.isFoodCheckUiResult(originalAction, frozen) != false

internal fun isFoodCashFinancialWorkspaceCompatible(
    foodCashFinancialOnly: Boolean,
    state: LocalWorkspaceState,
    originalAction: LocalAction?,
    frozen: LocalCommandIntent?,
    actorId: DomainId,
    hasRetainedPhysical: Boolean,
): Boolean = !foodCashFinancialOnly ||
    state.isFoodCashFinancialUiWorkspace() && originalAction?.let { it in foodCashFinancialUiActions } != false &&
        frozen?.let { it.isFoodCashFinancialUiIntent() && it.operationId == state.operationId && it.action == originalAction } != false &&
        state.operation?.isFoodCashFinancialUiResult(originalAction, frozen) != false &&
        (state.operation as? LocalOperationResult.Recorded)?.foodCashFinancial?.originalActorId?.let {
            it == actorId
        } != false && !hasRetainedPhysical

internal fun isFoodTableAssignmentWorkspaceCompatible(
    foodTableAssignmentsOnly: Boolean,
    state: LocalWorkspaceState,
    originalAction: LocalAction?,
    frozen: LocalCommandIntent?,
): Boolean = !foodTableAssignmentsOnly ||
    state.isFoodTableAssignmentUiWorkspace() && originalAction?.let { it == LocalAction.FOOD_ASSIGN_TABLE } != false &&
        frozen?.let { it.isFoodTableAssignmentUiIntent() && it.operationId == state.operationId && it.action == originalAction } != false &&
        state.operation?.let { result ->
            val operationId = when (result) {
                is LocalOperationResult.Pending -> result.operation.operationId
                is LocalOperationResult.Recorded -> result.operationId
                is LocalOperationResult.Unresolved -> result.operationId
            }
            operationId == state.operationId && result.isFoodTableAssignmentUiResult(originalAction, frozen) &&
                (result !is LocalOperationResult.Recorded || originalAction == LocalAction.FOOD_ASSIGN_TABLE)
        } != false

internal fun isCustomerReceiptWorkspaceCompatible(
    customerReceiptsOnly: Boolean,
    state: LocalWorkspaceState,
    originalAction: LocalAction?,
    frozen: LocalCommandIntent?,
): Boolean = !customerReceiptsOnly ||
    state.isCustomerReceiptUiWorkspace() &&
        originalAction?.let { it == LocalAction.RETAIL_CUSTOMER_RECEIPT } != false &&
        frozen?.let { it.action == LocalAction.RETAIL_CUSTOMER_RECEIPT && it.formVersion in 1..2 &&
            it.reference?.isCustomerReceiptUiSelection() == true && it.arrivalEvidence == null &&
            (if (it.formVersion == 1) it.lineField == null && it.lines.isEmpty() else it.lineField == LocalField.LINES) } != false

internal fun isReportsOnlyWorkspaceCompatible(state: LocalWorkspaceState): Boolean =
    !(state.workflow != LocalWorkflow.REPORTS || state.search.isNotEmpty() || state.reference != null ||
        state.form != null || state.formInput != null || state.referencePicker != null || state.openingCounts != null ||
        state.priceDraft != null || state.pricePreview != null || state.foodPricePreview != null ||
        state.operation != null || state.operationId != null || state.pending.isNotEmpty() || state.pendingCursor != null ||
        state.actionApproval != null || state.purchasingDocuments.hasDraft ||
        state.page?.let { page -> page.workflow != LocalWorkflow.REPORTS || page.branchReport == null ||
            page.records.isNotEmpty() || page.forms.isNotEmpty() || page.nextCursor != null ||
            page.priceControls != null || page.food != null || page.openingAllocations != null ||
            page.managerQuoteDetails != null || page.returnRights != null } == true)

internal fun isKitchenOnlyWorkspaceCompatible(state: LocalWorkspaceState): Boolean {
    val kitchenActions = setOf(LocalAction.FOOD_STATION_START, LocalAction.FOOD_STATION_READY)
    return !(state.workflow != LocalWorkflow.KITCHEN || !state.foodQuery.canAppearIn(LocalWorkflow.KITCHEN) ||
        state.search.isNotEmpty() || state.reference != null ||
        state.form?.descriptor?.let { it.action !in kitchenActions || it.version != 1 } == true ||
        state.formInput?.let { it.action !in kitchenActions || it.version != 1 } == true ||
        state.page?.let { page ->
            val pageFood = page.food
            page.workflow != LocalWorkflow.KITCHEN || pageFood == null ||
                !pageFood.query.canAppearIn(LocalWorkflow.KITCHEN) || page.records.isNotEmpty() || page.nextCursor != null ||
                page.forms.any { it.action !in kitchenActions || it.version != 1 } || page.priceControls != null ||
                page.returnRights != null || page.branchReport != null || page.openingAllocations != null ||
                page.managerQuoteDetails != null
        } == true ||
        state.pending.any { it.action !in kitchenActions } ||
        (state.operation as? LocalOperationResult.Pending)?.operation?.action?.let { it !in kitchenActions } == true ||
        (state.operation as? LocalOperationResult.Recorded)?.let { rec ->
            val recFood = rec.food
            recFood == null || recFood.followUp?.canAppearIn(LocalWorkflow.KITCHEN) == false || rec.result != null || rec.returnStock != null
        } == true ||
        state.referencePicker != null || state.openingCounts != null || state.priceDraft != null ||
        state.pricePreview != null || state.foodPricePreview != null || state.actionApproval != null ||
        state.purchasingDocuments.hasDraft)
}

internal fun isSupplierOnlyWorkspaceCompatible(state: LocalWorkspaceState): Boolean =
    !(state.workflow != LocalWorkflow.PURCHASING ||
        state.purchasingQuery.section != LocalPurchasingSection.SUPPLIERS || state.purchasingQuery.includeCosts ||
        state.reference?.let { it.kind != LocalRecordKind.SUPPLIER || it.parentId != null } == true ||
        state.form?.descriptor?.let { it.action !in setOf(LocalAction.SUPPLIER_CREATE, LocalAction.SUPPLIER_UPDATE) || it.version != 1 } == true ||
        state.formInput?.let { it.action !in setOf(LocalAction.SUPPLIER_CREATE, LocalAction.SUPPLIER_UPDATE) || it.version != 1 } == true ||
        state.actionApproval != null || state.purchasingDocuments.hasDraft)

internal fun isWarehouseOnlyWorkspaceCompatible(state: LocalWorkspaceState): Boolean =
    !(state.workflow != LocalWorkflow.SETUP ||
        state.reference?.let { it.kind != LocalRecordKind.WAREHOUSE || it.parentId != null } == true ||
        state.form?.descriptor?.let { it.action != LocalAction.WAREHOUSE_CONFIGURE || it.version != 1 } == true ||
        state.formInput?.let { it.action != LocalAction.WAREHOUSE_CONFIGURE || it.version != 1 } == true ||
        state.page?.let { page -> page.workflow != LocalWorkflow.SETUP ||
            page.records.any { it.reference.kind != LocalRecordKind.WAREHOUSE || it.reference.parentId != null } ||
            page.forms.any { it.action != LocalAction.WAREHOUSE_CONFIGURE || it.version != 1 } || page.returnRights != null ||
            page.priceControls != null || page.food != null || page.openingAllocations != null ||
            page.branchReport != null || page.managerQuoteDetails != null } == true ||
        state.pending.any { it.action != LocalAction.WAREHOUSE_CONFIGURE } ||
        state.referencePicker?.source?.kind?.let { it != LocalRecordKind.WAREHOUSE } == true ||
        state.actionApproval != null || state.purchasingDocuments.hasDraft)

internal fun isStockTransfersOnlyWorkspaceCompatible(state: LocalWorkspaceState): Boolean =
    !(state.workflow != LocalWorkflow.INVENTORY ||
        state.inventorySection !in setOf(LocalInventorySection.QUANTITIES, LocalInventorySection.COSTS) ||
        state.reference?.let { reference -> when (reference.kind) {
            LocalRecordKind.SKU, LocalRecordKind.TRANSFER -> reference.parentId != null || reference.revision != null
            LocalRecordKind.STOCK_CUT -> reference.parentId == null || reference.revision != null
            else -> true
        } } == true ||
        state.form?.descriptor?.let { it.action != LocalAction.WAREHOUSE_TRANSFER || it.version != 1 } == true ||
        state.formInput?.let { it.action != LocalAction.WAREHOUSE_TRANSFER || it.version != 1 } == true ||
        state.page?.let { page -> page.workflow != LocalWorkflow.INVENTORY ||
            page.forms.any { it.action != LocalAction.WAREHOUSE_TRANSFER || it.version != 1 } ||
            page.records.any { record -> record.reference.kind !in setOf(LocalRecordKind.SKU, LocalRecordKind.STOCK_CUT,
                LocalRecordKind.TRANSFER, LocalRecordKind.STOCK_VALUE_POOL) &&
                !(record.reference.kind == LocalRecordKind.RECEIPT_LINE && !record.selectable && record.reference.parentId != null) } ||
            page.returnRights != null || page.priceControls != null || page.food != null || page.openingAllocations != null ||
            page.branchReport != null || page.managerQuoteDetails != null } == true ||
        state.pending.any { it.action != LocalAction.WAREHOUSE_TRANSFER } ||
        (state.operation as? LocalOperationResult.Pending)?.operation?.action?.let { it != LocalAction.WAREHOUSE_TRANSFER } == true ||
        (state.operation as? LocalOperationResult.Recorded)?.result?.reference?.kind?.let { it != LocalRecordKind.TRANSFER } == true ||
        state.referencePicker?.source?.let { it.kind != LocalRecordKind.WAREHOUSE || it.excludedId == null } == true ||
        state.actionApproval != null || state.purchasingDocuments.hasDraft || state.openingCounts != null)
