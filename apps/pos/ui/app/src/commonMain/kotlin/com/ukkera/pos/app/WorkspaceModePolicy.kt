package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.PosStringPair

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

    companion object {
        private val byMode: Map<LocalSessionWorkspaceMode, WorkspaceModePolicy> = listOf(
            WorkspaceModePolicy(
                mode = LocalSessionWorkspaceMode.POLICY_FILTERED,
            ),
            WorkspaceModePolicy(
                mode = LocalSessionWorkspaceMode.AUTHENTICATION_ONLY,
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
                mode = LocalSessionWorkspaceMode.REPORTS_ONLY,
                routeAllowed = { area, _ -> area == AppArea.REPORTS },
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
                mode = LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY,
                activationAllowed = { workflow, reference, food ->
                    workflow in setOf(LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS) &&
                        food == null &&
                        reference?.kind?.let { it in setOf(LocalRecordKind.ORDER, LocalRecordKind.SKU) } != false
                },
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
                mode = LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY,
                isNonphysicalOnly = true,
                routeAllowed = { _, route -> customerReceiptUiRoute(route) },
                activationAllowed = { workflow, reference, food ->
                    workflow in customerReceiptUiWorkflows &&
                        food == null &&
                        reference?.isCustomerReceiptUiSelection() != false
                },
                workspaceCompatible = { it.customerReceiptWorkspaceCompatible() },
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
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
            ),
            WorkspaceModePolicy(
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
            ),
        ).associateBy { it.mode }

        fun forMode(mode: LocalSessionWorkspaceMode): WorkspaceModePolicy =
            byMode.getValue(mode)
    }
}

internal val LocalSessionWorkspaceMode.policy: WorkspaceModePolicy
    get() = WorkspaceModePolicy.forMode(this)
