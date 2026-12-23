package com.ukkera.pos.app.ui

import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalDraftValue
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFoodUiQuery
import com.ukkera.pos.app.canAppearIn
import com.ukkera.pos.app.foodSelectionActions
import com.ukkera.pos.app.foodDraftFields
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalOpeningAllocationPage
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalReturnSection
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalRetailBusy
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalSupplierBusy
import com.ukkera.pos.app.invoiceUiAction
import com.ukkera.pos.app.invoiceUiSections
import com.ukkera.pos.app.isInvoiceUiForm
import com.ukkera.pos.app.paymentCorrectionUiRoute
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkBusy
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.retailWorkflows
import com.ukkera.pos.app.customerReceiptUiRoute
import com.ukkera.pos.app.foodCheckUiRoute
import com.ukkera.pos.app.foodCashFinancialUiRoute
import com.ukkera.pos.app.foodTableAssignmentUiRoute
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.launch
import com.ukkera.pos.app.resources.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalWorkflowScreen(runtime: UkkeraRuntime, route: AppRoute, model: EntryViewModel, token: NavigationToken,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)? = null,
    registerSearchShortcut: ((() -> Unit)?) -> Unit = {}) {
    val area = RouteRegistry.area(route)
    val runtimePresentation by runtime.presentation.collectAsState()
    val supplierOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.SUPPLIER_ONLY
    val invoiceAction = runtimePresentation.display?.workspaceMode?.invoiceUiAction()
    val invoiceOnly = invoiceAction != null
    val invoiceCaptureOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY
    val invoiceMatchingOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY
    val warehouseOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.WAREHOUSE_ONLY
    val reportsOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.REPORTS_ONLY
    val stockTransfersOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY
    val kitchenOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.KITCHEN_ONLY
    val foodChecksOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY
    val foodCashFinancialOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY
    val foodTableAssignmentsOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY
    val paymentCorrectionsOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY
    val customerReceiptsOnly = runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY
    if ((supplierOnly || invoiceOnly) && area != AppArea.PURCHASING || warehouseOnly && area != AppArea.SETUP || reportsOnly && area != AppArea.REPORTS ||
        stockTransfersOnly && area != AppArea.STOCK || kitchenOnly && (area != AppArea.ORDERS ||
            route is AppRoute.Order || route == AppRoute.Food || route is AppRoute.FoodOrder || route is AppRoute.FoodHandoff) ||
        paymentCorrectionsOnly && !paymentCorrectionUiRoute(route) ||
        customerReceiptsOnly && !customerReceiptUiRoute(route) || foodChecksOnly && !foodCheckUiRoute(route) ||
        foodCashFinancialOnly && !foodCashFinancialUiRoute(route) ||
        foodTableAssignmentsOnly && !foodTableAssignmentUiRoute(route)) {
        LiveUnavailableScreen(area); return
    }
    // Administration has its own protected endpoint/control journal, never generic business DTOs.
    if (area == AppArea.PEOPLE || area == AppArea.DEVICES) {
        LocalAdministrationScreen(runtime, area, model, token, onEmployeePolicyRequest)
        return
    }
    val workflows = localWorkflows(area, runtimePresentation.display?.workspaceMode ?: LocalSessionWorkspaceMode.POLICY_FILTERED)
    val active = runtime.navigator.isActiveEntry(token)
    // The navigator clears synchronously on real departure, even if away/back coalesces.
    // Disposal is only a fallback; a lazy-list removal is not an entry departure.
    DisposableEffect(runtime, model, active) {
        if (!active) model.clearLocalConfigurationDrafts()
        onDispose { if (!runtime.navigator.isActiveEntry(token)) model.clearLocalConfigurationDrafts() }
    }
    // Observe the accepted key without replacing navigation/entry owners or their safe drafts.
    val controller = model.localWorkflows(runtime, token, runtimePresentation.localAttachment)
    if (controller == null) { LiveUnavailableScreen(area); return }
    val state by controller.state.collectAsState()
    if (reportsOnly) {
        // The same current-document controller/screen, without entering generic editors,
        // publication drafts, physical controls or unrelated pending-operation UI.
        DisposableEffect(controller, active) {
            if (active) controller.activate(LocalWorkflow.REPORTS)
            onDispose { controller.deactivate() }
        }
        if (!active) return
        if (state.workflow != LocalWorkflow.REPORTS || state.search.isNotEmpty() || state.reference != null ||
            state.form != null || state.formInput != null || state.referencePicker != null || state.openingCounts != null ||
            state.priceDraft != null || state.pricePreview != null || state.foodPricePreview != null ||
            state.operation != null || state.operationId != null || state.pending.isNotEmpty() || state.pendingCursor != null ||
            state.actionApproval != null || state.purchasingDocuments.hasDraft ||
            state.page?.let { page -> page.workflow != LocalWorkflow.REPORTS || page.branchReport == null ||
                page.records.isNotEmpty() || page.forms.isNotEmpty() || page.nextCursor != null ||
                page.priceControls != null || page.food != null || page.openingAllocations != null ||
                page.managerQuoteDetails != null || page.returnRights != null } == true) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Notice(posText(Res.string.pos_workflow_this_reports_only_connection_cannot_en, Res.string.pos_workflow_this_reports_only_connection_cannot_ar), caution = true)
                LocalSessionAccessScreen(runtime, token)
            }
            return
        }
        LocalBranchReportScreen(state, controller.reportDisplayCurrent(token),
            selectSection = { controller.selectBranchReportSection(it, token) },
            selectReportSale = { controller.selectReportSale(it, token) },
            selectReportPeriod = { from, through -> controller.selectReportPeriod(from, through, token) },
            restart = { controller.restartBranchReport(token) },
            next = { controller.nextBranchReportPage(token) },
            retry = { controller.retryBranchReport(token) },
            filesBound = controller.reportFilesBound(),
            export = { controller.exportBranchReport(token, it) },
            exportHistory = { controller.branchReportExportHistory(token, it) },
            recoverExport = { controller.recoverBranchReportExport(it, token) },
            cancelExport = { controller.cancelBranchReportExport(token) })
        return
    }
    val retail by controller.retailPhysical.state.collectAsState()
    val supplier by controller.supplierPhysical.state.collectAsState()
    val companyPresentation = model.companyCatalogDrafts.lifetime.identity
    val foodPresentation = model.foodConfigurationDrafts.lifetime.identity
    val returnRightsPresentation = model.returnRightsDrafts.lifetime.identity
    val pricePolicyPresentation = model.pricePolicyDrafts.lifetime.identity
    val serialRegistrationPresentation = model.serialRegistrationDrafts.lifetime.identity
    var serialRegistrationDraft by remember(controller, serialRegistrationPresentation) { mutableStateOf(false) }
    var serialRegistrationWorking by remember(controller, serialRegistrationPresentation) { mutableStateOf(false) }
    val catalogReleasePresentation = model.catalogReleaseDrafts.lifetime.identity
    var companyCatalogDraft by remember(controller, companyPresentation) { mutableStateOf(false) }
    var companyCatalogWorking by remember(controller, companyPresentation) { mutableStateOf(false) }
    var quickAddDraft by remember(controller, area) { mutableStateOf(false) }
    var quickAddWorking by remember(controller, area) { mutableStateOf(false) }
    var foodConfigurationDraft by remember(controller, foodPresentation) { mutableStateOf(false) }
    var foodConfigurationWorking by remember(controller, foodPresentation) { mutableStateOf(false) }
    var returnRightsDraft by remember(controller, returnRightsPresentation) { mutableStateOf(false) }
    var returnRightsWorking by remember(controller, returnRightsPresentation) { mutableStateOf(false) }
    var pricePolicyDraft by remember(controller, pricePolicyPresentation) { mutableStateOf(false) }
    var pricePolicyWorking by remember(controller, pricePolicyPresentation) { mutableStateOf(false) }
    var catalogReleaseDraft by remember(controller, catalogReleasePresentation) { mutableStateOf(false) }
    var catalogReleaseWorking by remember(controller, catalogReleasePresentation) { mutableStateOf(false) }
    val serialRegistrationHasDraft = serialRegistrationDraft || model.serialRegistrationDrafts.hasDraft
    val serialRegistrationBusy = serialRegistrationHasDraft || serialRegistrationWorking
    val companyHasDraft = companyCatalogDraft || quickAddDraft || model.companyCatalogDrafts.hasDraft
    val foodHasDraft = foodConfigurationDraft || model.foodConfigurationDrafts.hasDraft
    val returnRightsHasDraft = returnRightsDraft || model.returnRightsDrafts.hasDraft
    val pricePolicyHasDraft = pricePolicyDraft || model.pricePolicyDrafts.hasDraft
    val catalogReleaseHasDraft = catalogReleaseDraft || model.catalogReleaseDrafts.hasDraft
    val companyCatalogBusy = companyHasDraft || companyCatalogWorking || quickAddWorking
    val foodConfigurationBusy = foodHasDraft || foodConfigurationWorking
    val returnRightsBusy = returnRightsHasDraft || returnRightsWorking
    val pricePolicyBusy = pricePolicyHasDraft || pricePolicyWorking
    val catalogReleaseBusy = catalogReleaseHasDraft || catalogReleaseWorking
    val otherBusy = state.working || state.actionApproval != null || retail.working || retail.instruction != null || retail.preview != null ||
        supplier.working || supplier.instruction != null || supplier.preview != null
    val localBusy = otherBusy || companyCatalogBusy || foodConfigurationBusy || returnRightsBusy || pricePolicyBusy || catalogReleaseBusy || serialRegistrationBusy ||
        state.attachmentReviewRequired || state.purchasingDocuments.hasDraft || state.actionApproval != null
    val initialFood = when (route) {
        AppRoute.Food -> LocalFoodUiQuery.MyChecks()
        is AppRoute.FoodOrder -> LocalFoodUiQuery.Check(route.orderId)
        is AppRoute.FoodStation -> LocalFoodUiQuery.StationLabel(route.stationId)
        is AppRoute.FoodHandoff -> LocalFoodUiQuery.IncomingKnownOrder(route.orderId)
        else -> null
    }
    DisposableEffect(controller, active) {
        if (active) controller.activate(if (kitchenOnly) LocalWorkflow.KITCHEN else if (initialFood != null) LocalWorkflow.FOOD else workflows.first(),
            (route as? AppRoute.Order)?.let { LocalRecordReference(LocalRecordKind.ORDER, it.orderId) }, food = initialFood)
        else {
            companyCatalogDraft = false; companyCatalogWorking = false
            foodConfigurationDraft = false; foodConfigurationWorking = false
            returnRightsDraft = false; returnRightsWorking = false
            pricePolicyDraft = false; pricePolicyWorking = false
            catalogReleaseDraft = false; catalogReleaseWorking = false
            serialRegistrationDraft = false; serialRegistrationWorking = false
        }
        onDispose { controller.deactivate() }
    }
    // Reattach dirty guards even when the editor's lazy-list item is currently offscreen.
    SideEffect {
        if (active) {
            controller.companyCatalogGuard(companyHasDraft, companyCatalogWorking || quickAddWorking)
            controller.foodConfigurationGuard(foodHasDraft, foodConfigurationWorking)
            controller.returnRightsGuard(returnRightsHasDraft, returnRightsWorking)
            controller.pricePolicyGuard(pricePolicyHasDraft, pricePolicyWorking)
            controller.catalogReleaseGuard(catalogReleaseHasDraft, catalogReleaseWorking)
            controller.serialRegistrationGuard(serialRegistrationHasDraft, serialRegistrationWorking)
        }
    }
    // Outgoing Nav3 animation entries neither display retained private data nor capture callbacks.
    if (!active) return
    if (invoiceOnly && !controller.invoiceWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(LocalAppLanguage.current.text(if (invoiceMatchingOnly) posLocalText(Res.string.pos_workflow_this_matching_only_connection_cannot_en, Res.string.pos_workflow_this_matching_only_connection_cannot_ar) else posLocalText(Res.string.pos_workflow_this_capture_only_connection_cannot_en, Res.string.pos_workflow_this_capture_only_connection_cannot_ar)), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (foodTableAssignmentsOnly && !controller.foodTableAssignmentWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(posText(Res.string.pos_workflow_review_this_retained_selection_or_re_en, Res.string.pos_workflow_review_this_retained_selection_or_re_ar), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (foodChecksOnly && !controller.foodCheckWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(posText(Res.string.pos_workflow_review_this_retained_selection_or_re_44a97d_en, Res.string.pos_workflow_review_this_retained_selection_or_re_44a97d_ar), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (foodCashFinancialOnly && !controller.foodCashFinancialWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(posText(Res.string.pos_workflow_this_financial_only_connection_canno_en, Res.string.pos_workflow_this_financial_only_connection_canno_ar), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (paymentCorrectionsOnly && !controller.paymentCorrectionWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(posText(Res.string.pos_workflow_review_this_retained_selection_or_re_cbb49b_en, Res.string.pos_workflow_review_this_retained_selection_or_re_cbb49b_ar), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    val kitchenActions = setOf(LocalAction.FOOD_STATION_START, LocalAction.FOOD_STATION_READY)
    if (kitchenOnly && (state.workflow != LocalWorkflow.KITCHEN || !state.foodQuery.canAppearIn(LocalWorkflow.KITCHEN) ||
            state.search.isNotEmpty() || state.reference != null ||
            state.form?.descriptor?.let { it.action !in kitchenActions || it.version != 1 } == true ||
            state.formInput?.let { it.action !in kitchenActions || it.version != 1 } == true ||
            state.page?.let { page -> page.workflow != LocalWorkflow.KITCHEN || page.food == null ||
                !page.food.query.canAppearIn(LocalWorkflow.KITCHEN) || page.records.isNotEmpty() || page.nextCursor != null ||
                page.forms.any { it.action !in kitchenActions || it.version != 1 } || page.priceControls != null ||
                page.returnRights != null || page.branchReport != null || page.openingAllocations != null ||
                page.managerQuoteDetails != null } == true ||
            state.pending.any { it.action !in kitchenActions } ||
            (state.operation as? LocalOperationResult.Pending)?.operation?.action?.let { it !in kitchenActions } == true ||
            (state.operation as? LocalOperationResult.Recorded)?.let { it.food == null ||
                it.food.followUp?.canAppearIn(LocalWorkflow.KITCHEN) == false || it.result != null || it.returnStock != null } == true ||
            state.referencePicker != null || state.openingCounts != null || state.priceDraft != null ||
            state.pricePreview != null || state.foodPricePreview != null || state.actionApproval != null ||
            state.purchasingDocuments.hasDraft)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(posText(Res.string.pos_workflow_review_this_retained_selection_or_re_969c24_en, Res.string.pos_workflow_review_this_retained_selection_or_re_969c24_ar), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (supplierOnly && (state.workflow != LocalWorkflow.PURCHASING ||
            state.purchasingQuery.section != LocalPurchasingSection.SUPPLIERS || state.purchasingQuery.includeCosts ||
            state.reference?.let { it.kind != LocalRecordKind.SUPPLIER || it.parentId != null } == true ||
            state.form?.descriptor?.let { it.action !in setOf(LocalAction.SUPPLIER_CREATE, LocalAction.SUPPLIER_UPDATE) || it.version != 1 } == true ||
            state.formInput?.let { it.action !in setOf(LocalAction.SUPPLIER_CREATE, LocalAction.SUPPLIER_UPDATE) || it.version != 1 } == true ||
            state.actionApproval != null || state.purchasingDocuments.hasDraft)) {
        // Do not reinterpret a retained unrelated editor/selection as a new supplier request.
        // Its input and durable originals remain with their owners; no replacement is minted.
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(posText(Res.string.pos_workflow_the_retained_selection_or_draft_is_o_en, Res.string.pos_workflow_the_retained_selection_or_draft_is_o_ar), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (warehouseOnly && (state.workflow != LocalWorkflow.SETUP ||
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
            state.actionApproval != null || state.purchasingDocuments.hasDraft)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(posText(Res.string.pos_workflow_review_this_retained_selection_or_dr_en, Res.string.pos_workflow_review_this_retained_selection_or_dr_ar), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (stockTransfersOnly && (state.workflow != LocalWorkflow.INVENTORY ||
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
            state.actionApproval != null || state.purchasingDocuments.hasDraft || state.openingCounts != null)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(posText(Res.string.pos_workflow_review_this_retained_selection_or_re_edb5a2_en, Res.string.pos_workflow_review_this_retained_selection_or_re_edb5a2_ar), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (area == AppArea.REPORTS) {
        if (state.workflow == LocalWorkflow.REPORTS) {
            val session = runtime.localSessionFor(token)
            val display = runtimePresentation.display
            val dashboardContext = if (session != null && display != null) {
                ManagerDashboardContext(
                    branchName = display.branchName ?: display.companyName ?: "",
                    companyName = display.companyName,
                    actorName = display.actorName,
                    allowedAreas = display.allowedAreas,
                    administration = session.administration,
                    onNavigateArea = { targetArea ->
                        runtime.navigate(NavigationAction.SelectArea(targetArea), token)
                    },
                )
            } else {
                null
            }
            LocalBranchReportScreen(
                state, controller.reportDisplayCurrent(token),
                selectSection = { controller.selectBranchReportSection(it, token) },
                selectReportSale = { controller.selectReportSale(it, token) },
                selectReportPeriod = { from, through -> controller.selectReportPeriod(from, through, token) },
                restart = { controller.restartBranchReport(token) },
                next = { controller.nextBranchReportPage(token) },
                retry = { controller.retryBranchReport(token) },
                filesBound = controller.reportFilesBound(),
                export = { controller.exportBranchReport(token, it) },
                exportHistory = { controller.branchReportExportHistory(token, it) },
                recoverExport = { controller.recoverBranchReportExport(it, token) },
                cancelExport = { controller.cancelBranchReportExport(token) },
                dashboardContext = dashboardContext,
            )
        }
        return
    }
    val language = LocalAppLanguage.current
    var advancedCheckoutMode by remember(controller) { mutableStateOf(false) }
    val fastRegisterEligible = area == AppArea.CASHIER &&
        state.workflow == LocalWorkflow.CHECKOUT &&
        runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
        !advancedCheckoutMode &&
        state.reference == null &&
        state.form == null &&
        state.operation == null &&
        state.operationId == null &&
        !state.attachmentReviewRequired &&
        state.actionApproval == null
    if (fastRegisterEligible) {
        LocalCashierRegisterScreen(
            runtime = runtime,
            controller = controller,
            state = state,
            token = token,
            onOpenAdvanced = { advancedCheckoutMode = true },
            registerSearchShortcut = registerSearchShortcut,
        )
        return
    }
    val searchFocus = remember(controller) { FocusRequester() }
    val listState = rememberLazyListState()
    val shortcutScope = rememberCoroutineScope()
    val kickedCashOperations = remember(controller) { mutableSetOf<OperationId>() }
    val recordedCashOp = state.operation as? LocalOperationResult.Recorded
    LaunchedEffect(recordedCashOp?.operationId, recordedCashOp?.decision, recordedCashOp?.replayed, state.recordedAcknowledged, state.workflow) {
        val op = recordedCashOp ?: return@LaunchedEffect
        val drawerKickActions = setOf(
            LocalAction.CASH_OPEN,
            LocalAction.CASH_NON_SALE,
            LocalAction.CASH_DROP_TO_SAFE,
            LocalAction.CASH_RECEIVE_SAFE_FLOAT,
        )
        val opAction = op.originalAction
        if (state.workflow == LocalWorkflow.CASH &&
            op.decision == LocalRecordedDecision.APPLIED &&
            !op.replayed &&
            !state.recordedAcknowledged &&
            opAction != null &&
            opAction in drawerKickActions &&
            op.operationId !in kickedCashOperations) {
            val cfg = runtime.dependencies.peripherals.config.value
            if (cfg.printerEnabled && cfg.drawerEnabled &&
                cfg.printerProtocol != LocalPrinterTransportProtocol.LAN_KITCHEN_KDS) {
                kickedCashOperations.add(op.operationId)
                withContext(Dispatchers.Default) {
                    LocalSaleReceiptPrinter.dispatchDrawerKick(
                        runtime.dependencies.peripherals,
                        "Cash workflow recorded (${opAction.name}: ${op.operationId.value.take(8)})",
                    )
                }
            }
        }
    }
    val showCatalogPublicationCards = area == AppArea.CATALOG && state.reference?.kind !in setOf(
        LocalRecordKind.RETURN_RIGHTS_CURRENT, LocalRecordKind.RETURN_RIGHTS_PUBLICATION)
    var catalogStep by remember(controller, area) { mutableStateOf(CatalogPublicationStep.NONE) }
    val showQuickAddProductCard = showCatalogPublicationCards && (quickAddDraft || quickAddWorking || catalogStep == CatalogPublicationStep.QUICK_ADD)
    val showCompanyCatalogCard = showCatalogPublicationCards && (companyCatalogBusy || catalogStep == CatalogPublicationStep.PRODUCT_SKU || catalogStep == CatalogPublicationStep.ALL)
    val showFoodConfigCard = showCatalogPublicationCards && (foodConfigurationBusy || catalogStep == CatalogPublicationStep.FOOD_CONFIG || catalogStep == CatalogPublicationStep.ALL)
    val showReturnRightsCard = showCatalogPublicationCards && (returnRightsBusy || catalogStep == CatalogPublicationStep.RETURN_RIGHTS || catalogStep == CatalogPublicationStep.ALL)
    val showPricePolicyCard = showCatalogPublicationCards && (pricePolicyBusy || catalogStep == CatalogPublicationStep.PRICE_POLICY || catalogStep == CatalogPublicationStep.ALL)
    val showCatalogReleaseCard = showCatalogPublicationCards && (catalogReleaseBusy || catalogStep == CatalogPublicationStep.CATALOG_RELEASE || catalogStep == CatalogPublicationStep.ALL)
    val showSerialRegistrationCard = showCatalogPublicationCards && (serialRegistrationBusy || catalogStep == CatalogPublicationStep.SERIAL_REGISTRATION || catalogStep == CatalogPublicationStep.ALL)
    val visibleCatalogCardsCount = (if (showCatalogPublicationCards) 1 else 0) +
        listOf(showQuickAddProductCard, showCompanyCatalogCard, showFoodConfigCard, showReturnRightsCard, showPricePolicyCard, showCatalogReleaseCard, showSerialRegistrationCard).count { it }
    val searchItemIndex = 1 + visibleCatalogCardsCount + (if (state.working) 1 else 0)
    val focusSearch: () -> Unit = {
        if (state.form == null && !localBusy && !state.workflow.usesFoodQueries) {
            if (listState.layoutInfo.visibleItemsInfo.any { it.key == "local-workflow-search" }) {
                runCatching { searchFocus.requestFocus() }
            } else {
                shortcutScope.launch {
                    listState.scrollToItem(searchItemIndex)
                    runCatching { searchFocus.requestFocus() }
                }
            }
        }
    }
    DisposableEffect(registerSearchShortcut, active, state.form == null, localBusy, state.workflow.usesFoodQueries, searchItemIndex) {
        val enabled = active && state.form == null && !localBusy && !state.workflow.usesFoodQueries
        registerSearchShortcut(if (enabled) focusSearch else null)
        onDispose { registerSearchShortcut(null) }
    }
    var searchEnterHeld by remember(controller, state.workflow) { mutableStateOf(false) }
    val peripheralConfig by runtime.dependencies.peripherals.config.collectAsState()
    val scanCoordinator = remember { LocalScanInputCoordinatorV1(peripheralConfig) }
    LaunchedEffect(peripheralConfig) { scanCoordinator.updateConfig(peripheralConfig) }
    var workflowScanBanner by remember(controller, state.workflow) { mutableStateOf<Pair<String, Boolean>?>(null) }
    val submitWorkflowSearch: () -> Unit = {
        val raw = state.search
        val isScanWorkflow = state.workflow in setOf(
            LocalWorkflow.CHECKOUT,
            LocalWorkflow.CATALOG,
            LocalWorkflow.RECEIVING,
            LocalWorkflow.INVENTORY,
        )
        val isStructuredSelector = raw.contains(':') || raw.startsWith("arrival2")
        if (isScanWorkflow && peripheralConfig.scannerEnabled && raw.isNotBlank() && !isStructuredSelector) {
            scanCoordinator.updateConfig(peripheralConfig)
            val looksLikeScaleOrFramed =
                (peripheralConfig.scannerPrefix.isNotEmpty() && raw.startsWith(peripheralConfig.scannerPrefix)) ||
                (peripheralConfig.scannerSuffix.isNotEmpty() && raw.endsWith(peripheralConfig.scannerSuffix)) ||
                (raw.trim().length == 13 && raw.trim().all { it in '0'..'9' || it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' })
            if (looksLikeScaleOrFramed) {
                when (val decoded = scanCoordinator.decodeSubmittedInput(raw)) {
                    is LocalDecodedScanV1.StandardBarcode -> {
                        workflowScanBanner = null
                        if (decoded.barcode.original != raw) controller.changeSearch(decoded.barcode.original, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedWeight -> {
                        val kgText = formatMicroKg(decoded.weightKg.scaled)
                        workflowScanBanner = posResolvedText(language, Res.string.pos_workflow_scale_weight_label_decoded_plu_kg_g_en, Res.string.pos_workflow_scale_weight_label_decoded_plu_kg_g_ar, decoded.itemCode, kgText, decoded.weightGrams) to false
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                        workflowScanBanner = posResolvedText(language, Res.string.pos_workflow_scale_price_label_decoded_plu_minor_en, Res.string.pos_workflow_scale_price_label_decoded_plu_minor_ar, decoded.itemCode, decoded.priceMinor) to false
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.Rejected -> {
                        workflowScanBanner = posResolvedText(language, Res.string.pos_workflow_barcode_scale_label_rejected_en, Res.string.pos_workflow_barcode_scale_label_rejected_ar, decoded.code, decoded.detail) to true
                    }
                }
            } else {
                workflowScanBanner = null
                controller.refresh(token)
            }
        } else {
            workflowScanBanner = null
            controller.refresh(token)
        }
    }
    var discardForm by remember(controller, companyPresentation, foodPresentation, returnRightsPresentation, pricePolicyPresentation, catalogReleasePresentation) { mutableStateOf(false) }
    var review by remember(controller, companyPresentation, foodPresentation, returnRightsPresentation, pricePolicyPresentation, catalogReleasePresentation) { mutableStateOf<LocalPendingOperation?>(null) }
    fun employeeConfigurationAccessDenied() {
        if (!model.denyLocalConfigurationAccess(controller)) return
        companyCatalogDraft = false; companyCatalogWorking = false
        foodConfigurationDraft = false; foodConfigurationWorking = false
        returnRightsDraft = false; returnRightsWorking = false
        pricePolicyDraft = false; pricePolicyWorking = false
        catalogReleaseDraft = false; catalogReleaseWorking = false
        serialRegistrationDraft = false; serialRegistrationWorking = false
        controller.companyCatalogGuard(false, false)
        controller.foodConfigurationGuard(false, false)
        controller.returnRightsGuard(false, false)
        controller.pricePolicyGuard(false, false)
        controller.catalogReleaseGuard(false, false)
        controller.serialRegistrationGuard(false, false)
        review = null; discardForm = false
    }
    // Generic DENIED clears holders synchronously through the entry owner. Their identities
    // reset transient presentation above; no delayed effect can clear a replacement entry.
    val showRetailPhysical = !invoiceOnly && !paymentCorrectionsOnly && !foodChecksOnly &&
        !foodCashFinancialOnly && !foodTableAssignmentsOnly && !state.managerOrderContext &&
        state.workflow in retailWorkflows
    val retailHasActiveWork = retail.instruction != null ||
        retail.busy == LocalRetailBusy.STARTING ||
        retail.working ||
        retail.problem != null ||
        retail.inputProblem ||
        retail.notice != null ||
        retail.capture != null ||
        retail.preview != null ||
        retail.saved.isNotEmpty() ||
        retail.selected != null ||
        retail.progress != null ||
        retail.payment != null ||
        retail.duesLoaded ||
        retail.pendingLoaded ||
        retail.facts.isNotEmpty() ||
        retail.review != null
    val showSupplierCash = !invoiceOnly && !supplierOnly && state.workflow == LocalWorkflow.PURCHASING
    val supplierHasActiveWork = supplier.instruction != null ||
        supplier.busy == LocalSupplierBusy.STARTING ||
        supplier.working ||
        supplier.problem != null ||
        supplier.inputProblem ||
        supplier.notice != null ||
        supplier.capture != null ||
        supplier.preview != null ||
        supplier.saved.isNotEmpty() ||
        supplier.selected != null ||
        supplier.progress != null ||
        supplier.pendingLoaded ||
        supplier.facts.isNotEmpty()
    val hasActiveSavedOperations = state.pending.isNotEmpty() ||
        (!state.working && state.recoveryRequired) ||
        state.pendingProblem != null ||
        state.originalLookupProblem != null ||
        state.operation != null
    val savedOperationsBody: @Composable ColumnScope.() -> Unit = {
        if (state.recoveryRequired) Notice(copy(Copy.RECOVERY_BLOCKS_NEW), caution = true)
        state.pendingProblem?.let { Notice(localProblem(it), caution = true) }
        if (invoiceOnly && state.pendingProblem != null) Notice(posText(Res.string.pos_workflow_saved_history_availability_is_unreso_en, Res.string.pos_workflow_saved_history_availability_is_unreso_ar), caution = true)
        if (state.pendingLoaded && state.pending.isEmpty() && state.pendingCursor == null && state.pendingPageIsFirst)
            Text(copy(Copy.NO_PENDING), style = MaterialTheme.typography.bodySmall, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { controller.refreshPending(token) },
                enabled = !localBusy && (state.form == null || state.formFrozen),
                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(copy(if (state.pendingPageIsFirst) Copy.PENDING_REFRESH else Copy.PENDING_FIRST))
            }
            if (state.pendingCursor != null) OutlinedButton(onClick = { controller.refreshPending(token, nextPage = true) },
                enabled = !localBusy && (state.form == null || state.formFrozen),
                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(copy(Copy.PENDING_NEXT))
            }
        }
        OutlinedTextField(value = state.originalLookupInput,
            onValueChange = { controller.changeOriginalOperationId(it, token) },
            label = { Text(posText(Res.string.pos_workflow_original_operation_id_en, Res.string.pos_workflow_original_operation_id_ar)) },
            enabled = !localBusy, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { controller.lookupOriginal(token) },
            enabled = !localBusy && state.canLookupOriginal,
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_workflow_look_up_original_result_en, Res.string.pos_workflow_look_up_original_result_ar))
        }
        state.originalLookupProblem?.let { Notice(localProblem(it), caution = true) }
    }
    var showCompactSections by remember(controller, area, state.workflow) { mutableStateOf(false) }
    var showAllPurchasingSections by remember(controller) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed) && state.form == null &&
            !localBusy && !state.workflow.usesFoodQueries) {
            focusSearch()
            true
        } else false
    }, contentAlignment = Alignment.TopCenter) {
        val compact = maxWidth < 600.dp
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeading(when {
                        invoiceMatchingOnly -> posText(Res.string.pos_workflow_captured_invoice_matching_and_payabl_en, Res.string.pos_workflow_captured_invoice_matching_and_payabl_ar)
                        invoiceCaptureOnly -> posText(Res.string.pos_workflow_supplier_invoice_claim_capture_en, Res.string.pos_workflow_supplier_invoice_claim_capture_ar)
                        supplierOnly -> posText(Res.string.pos_workflow_suppliers_en, Res.string.pos_workflow_suppliers_ar)
                        warehouseOnly -> posText(Res.string.pos_workflow_warehouses_en, Res.string.pos_workflow_warehouses_ar)
                        stockTransfersOnly -> posText(Res.string.pos_workflow_same_branch_stock_transfers_en, Res.string.pos_workflow_same_branch_stock_transfers_ar)
                        paymentCorrectionsOnly -> posText(Res.string.pos_workflow_historical_payment_classification_en, Res.string.pos_workflow_historical_payment_classification_ar)
                        foodCashFinancialOnly -> posText(Res.string.pos_workflow_food_collection_accounting_and_origi_en, Res.string.pos_workflow_food_collection_accounting_and_origi_ar)
                        foodTableAssignmentsOnly -> posText(Res.string.pos_workflow_managed_table_assignment_en, Res.string.pos_workflow_managed_table_assignment_ar)
                        else -> workflowTitle(state.workflow)
                    }, if (paymentCorrectionsOnly) posText(Res.string.pos_workflow_look_up_the_original_sale_select_its_en, Res.string.pos_workflow_look_up_the_original_sale_select_its_ar) else null)
                    if (area == AppArea.CASHIER && advancedCheckoutMode &&
                        runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED) {
                        OutlinedButton(
                            onClick = {
                                if (state.reference != null) controller.selectRecord(null, token)
                                advancedCheckoutMode = false
                            },
                            enabled = !localBusy && state.form == null,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(posText(Res.string.pos_workflow_back_to_fast_register_en, Res.string.pos_workflow_back_to_fast_register_ar))
                        }
                    }
                    if (area == AppArea.SETUP && !warehouseOnly) OutlinedButton(
                        onClick = { runtime.navigate(NavigationAction.Push(AppRoute.SetupClosure), token) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(posText(Res.string.pos_setup_installed_setup_acknowledgement_chec_en, Res.string.pos_setup_installed_setup_acknowledgement_chec_ar))
                    }
                    if (paymentCorrectionsOnly) Notice(posText(Res.string.pos_workflow_enter_payment_correction_sale_uuid_t_9c974c_en, Res.string.pos_workflow_enter_payment_correction_sale_uuid_t_9c974c_ar))
                    if (supplierOnly) Notice(posText(Res.string.pos_workflow_supplier_directory_only_each_page_is_en, Res.string.pos_workflow_supplier_directory_only_each_page_is_ar))
                    if (invoiceCaptureOnly) Notice(posText(Res.string.pos_workflow_capture_the_supplier_s_actual_goods_en, Res.string.pos_workflow_capture_the_supplier_s_actual_goods_ar))
                    if (invoiceMatchingOnly) Notice(posText(Res.string.pos_workflow_select_a_captured_invoice_and_the_ex_en, Res.string.pos_workflow_select_a_captured_invoice_and_the_ex_ar))
                    if (warehouseOnly) Notice(posText(Res.string.pos_workflow_browse_the_warehouse_directory_creat_en, Res.string.pos_workflow_browse_the_warehouse_directory_creat_ar))
                    if (stockTransfersOnly) Notice(posText(Res.string.pos_workflow_select_an_item_then_its_exact_positi_en, Res.string.pos_workflow_select_an_item_then_its_exact_positi_ar))
                    if (kitchenOnly) Notice(posText(Res.string.pos_workflow_choose_your_station_and_a_task_revie_en, Res.string.pos_workflow_choose_your_station_and_a_task_revie_ar))
                    if (foodChecksOnly) Notice(posText(Res.string.pos_workflow_browse_your_own_checks_open_an_empty_en, Res.string.pos_workflow_browse_your_own_checks_open_an_empty_ar))
                    if (foodCashFinancialOnly) Notice(posText(Res.string.pos_workflow_use_an_explicitly_selected_new_finan_en, Res.string.pos_workflow_use_an_explicitly_selected_new_finan_ar))
                    if (foodTableAssignmentsOnly) Notice(posText(Res.string.pos_workflow_read_your_own_check_and_its_current_en, Res.string.pos_workflow_read_your_own_check_and_its_current_ar))
                    if (state.attachmentReviewRequired) {
                        Notice(language.text(if (state.workflow == LocalWorkflow.PURCHASING && state.purchasingQuery.section == LocalPurchasingSection.DOCUMENTS) posLocalText(Res.string.pos_workflow_session_renewed_private_unsaved_docu_en, Res.string.pos_workflow_session_renewed_private_unsaved_docu_ar) else posLocalText(Res.string.pos_workflow_session_renewed_your_draft_and_origi_en, Res.string.pos_workflow_session_renewed_your_draft_and_origi_ar)), caution = true)
                        OutlinedButton(onClick = { controller.reviewAttachment(token) }, enabled = !state.working,
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(posText(Res.string.pos_workflow_reload_current_access_and_saved_requ_en, Res.string.pos_workflow_reload_current_access_and_saved_requ_ar))
                        }
                        state.formInput?.let { input ->
                            if (state.readProblem == LocalServiceProblem.INVALID_INPUT) Notice(posResolvedText(language, Res.string.pos_workflow_the_current_form_or_its_source_rows_en, Res.string.pos_workflow_the_current_form_or_its_source_rows_ar), caution = true)
                            OutlinedButton(onClick = {
                                if (input.dirty) discardForm = true else controller.discardForm(token)
                            }, enabled = !state.working && state.operationId == null, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                                Text(posResolvedText(language, Res.string.pos_workflow_discard_unsaved_input_en, Res.string.pos_workflow_discard_unsaved_input_ar))
                            }
                        }
                    }
                    if (workflows.size > 1) {
                        if (compact) {
                            val activeCompactBadge = if (state.workflow == LocalWorkflow.ORDERS &&
                                runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED
                            ) {
                                language.text(when {
                                    state.search.startsWith("handoff:") -> posLocalText(Res.string.pos_workflow_incoming_handoff_en, Res.string.pos_workflow_incoming_handoff_ar)
                                    state.search.startsWith("manager:") -> posLocalText(Res.string.pos_workflow_manager_review_en, Res.string.pos_workflow_manager_review_ar)
                                    state.search.startsWith("reassign:") -> posLocalText(Res.string.pos_workflow_reassign_order_en, Res.string.pos_workflow_reassign_order_ar)
                                    state.search.startsWith("payment-correction:") -> posLocalText(Res.string.pos_workflow_payment_correction_en, Res.string.pos_workflow_payment_correction_ar)
                                    state.search.startsWith("customer-receipt:") -> posLocalText(Res.string.pos_workflow_goods_receipt_en, Res.string.pos_workflow_goods_receipt_ar)
                                    else -> posLocalText(Res.string.pos_workflow_my_open_orders_en, Res.string.pos_workflow_my_open_orders_ar)
                                })
                            } else {
                                workflowTitle(state.workflow)
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                PosChip(
                                    selected = true,
                                    enabled = !localBusy && state.form == null && !state.formFrozen,
                                    onClick = { showCompactSections = !showCompactSections },
                                    label = activeCompactBadge,
                                )
                                PosChip(
                                    selected = showCompactSections,
                                    enabled = !localBusy && state.form == null && !state.formFrozen,
                                    onClick = { showCompactSections = !showCompactSections },
                                    label = posText(Res.string.pos_workflow_more_filters_sections_en, Res.string.pos_workflow_more_filters_sections_ar),
                                    leadingGlyph = if (showCompactSections) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                                )
                            }
                            if (showCompactSections) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    workflows.forEach { workflow ->
                                        PosChip(
                                            selected = state.workflow == workflow,
                                            enabled = !localBusy && state.form == null && !state.formFrozen,
                                            onClick = {
                                                showCompactSections = false
                                                controller.selectWorkflow(workflow, token)
                                            },
                                            label = workflowTitle(workflow),
                                        )
                                    }
                                }
                            }
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                workflows.forEach { workflow ->
                                    PosChip(
                                        selected = state.workflow == workflow,
                                        enabled = !localBusy && state.form == null && !state.formFrozen,
                                        onClick = { controller.selectWorkflow(workflow, token) },
                                        label = workflowTitle(workflow),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (showCatalogPublicationCards) item(key = "catalog-quick-guide-stepper") {
                LocalCatalogQuickGuideCard(
                    selectedStep = catalogStep,
                    onSelectStep = { catalogStep = it },
                    enabled = !state.working && state.form == null && !state.formFrozen,
                )
            }
            if (showQuickAddProductCard) item(key = "quick-add-product-card") {
                LocalQuickAddProductCard(
                    runtime = runtime,
                    token = token,
                    parentReady = !state.attachmentReviewRequired && !otherBusy && !serialRegistrationBusy && !companyCatalogBusy && !foodConfigurationBusy && !returnRightsBusy && !pricePolicyBusy && !catalogReleaseBusy && state.form == null && !state.formFrozen,
                    mayStartNew = state.canStart,
                    guardChanged = { draft, working ->
                        quickAddDraft = draft
                        quickAddWorking = working
                        controller.companyCatalogGuard(draft || model.companyCatalogDrafts.hasDraft, working)
                    },
                    employeeAccessDenied = ::employeeConfigurationAccessDenied,
                    onPublished = { activeToken ->
                        controller.refresh(activeToken)
                    },
                    onPendingRecovery = { activeToken ->
                        controller.refreshConfigurationPending(activeToken)
                    },
                    onClose = {
                        quickAddDraft = false
                        catalogStep = CatalogPublicationStep.NONE
                    },
                )
            }
            if (showCompanyCatalogCard) item(key = "native-company-catalog-publication") {
                LocalCompanyCatalogPublicationCard(runtime, token, model.companyCatalogDrafts,
                    parentReady = !state.attachmentReviewRequired && !otherBusy && !serialRegistrationBusy && !foodConfigurationBusy && !returnRightsBusy && !pricePolicyBusy && !catalogReleaseBusy && state.form == null && !state.formFrozen,
                    mayStartNew = state.canStart,
                    employeeAccessDenied = ::employeeConfigurationAccessDenied,
                    guardChanged = { draft, working ->
                        companyCatalogDraft = draft
                        companyCatalogWorking = working
                        controller.companyCatalogGuard(draft || model.companyCatalogDrafts.hasDraft, working)
                    },
                    activationStaged = { controller.refreshConfigurationPending(it) })
            }
            if (showFoodConfigCard) item(key = "native-company-food-configuration") {
                LocalFoodConfigurationCard(runtime, token, model.foodConfigurationDrafts,
                    parentReady = !state.attachmentReviewRequired && !otherBusy && !serialRegistrationBusy && !companyCatalogBusy && !returnRightsBusy && !pricePolicyBusy && !catalogReleaseBusy && state.form == null && !state.formFrozen,
                    mayStartNew = state.canStart,
                    employeeAccessDenied = ::employeeConfigurationAccessDenied,
                    guardChanged = { draft, working ->
                        foodConfigurationDraft = draft
                        foodConfigurationWorking = working
                        controller.foodConfigurationGuard(draft || model.foodConfigurationDrafts.hasDraft, working)
                    }, activationStaged = { controller.refreshConfigurationPending(it) })
            }
            if (showReturnRightsCard) item(key = "native-company-return-rights") {
                LocalReturnRightsPublicationCard(runtime, token, model.returnRightsDrafts,
                    parentReady = !state.attachmentReviewRequired && !otherBusy && !serialRegistrationBusy && !companyCatalogBusy && !foodConfigurationBusy && !pricePolicyBusy && !catalogReleaseBusy && state.form == null && !state.formFrozen,
                    mayStartNew = state.canStart,
                    employeeAccessDenied = ::employeeConfigurationAccessDenied,
                    guardChanged = { draft, working ->
                        returnRightsDraft = draft
                        returnRightsWorking = working
                        controller.returnRightsGuard(draft || model.returnRightsDrafts.hasDraft, working)
                    }, activationStaged = { controller.refreshConfigurationPending(it) })
            }
            if (showPricePolicyCard) item(key = "native-company-price-policy") {
                LocalPricePolicyPublicationCard(runtime, token, model.pricePolicyDrafts,
                    parentReady = !state.attachmentReviewRequired && !otherBusy && !serialRegistrationBusy && !companyCatalogBusy && !foodConfigurationBusy && !returnRightsBusy && !catalogReleaseBusy && state.form == null && !state.formFrozen,
                    mayStartNew = state.canStart,
                    employeeAccessDenied = ::employeeConfigurationAccessDenied,
                    guardChanged = { draft, working ->
                        pricePolicyDraft = draft
                        pricePolicyWorking = working
                        controller.pricePolicyGuard(draft || model.pricePolicyDrafts.hasDraft, working)
                    }, receiptStaged = { controller.refreshConfigurationPending(it) })
            }
            if (showCatalogReleaseCard) item(key = "native-company-catalog-release") {
                LocalCatalogReleasePublicationCard(runtime, token, model.catalogReleaseDrafts,
                    parentReady = !state.attachmentReviewRequired && !otherBusy && !serialRegistrationBusy && !companyCatalogBusy && !foodConfigurationBusy && !returnRightsBusy && !pricePolicyBusy && state.form == null && !state.formFrozen,
                    mayStartNew = state.canStart,
                    employeeAccessDenied = ::employeeConfigurationAccessDenied,
                    guardChanged = { draft, working ->
                        catalogReleaseDraft = draft
                        catalogReleaseWorking = working
                        controller.catalogReleaseGuard(draft || model.catalogReleaseDrafts.hasDraft, working)
                    }, activationStaged = { controller.refreshConfigurationPending(it) })
            }
            if (showSerialRegistrationCard) item(key = "native-company-serial-registration") {
                LocalSerialRegistrationPublicationCard(runtime, token, model.serialRegistrationDrafts,
                    parentReady = !state.attachmentReviewRequired && !otherBusy && !companyCatalogBusy && !foodConfigurationBusy && !returnRightsBusy && !pricePolicyBusy && !catalogReleaseBusy && state.form == null && !state.formFrozen,
                    mayStartNew = state.canStart,
                    employeeAccessDenied = ::employeeConfigurationAccessDenied,
                    guardChanged = { draft, working ->
                        serialRegistrationDraft = draft; serialRegistrationWorking = working
                        controller.serialRegistrationGuard(draft || model.serialRegistrationDrafts.hasDraft, working)
                    }, activationStaged = { controller.refreshConfigurationPending(it) })
            }
            if (state.working) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(copy(when (state.busy) {
                        LocalWorkBusy.STAGING -> Copy.STAGING_OPERATION
                        LocalWorkBusy.SUBMITTING -> Copy.SUBMITTING_OPERATION
                        LocalWorkBusy.ACKNOWLEDGING -> Copy.ACKNOWLEDGING_RESULT
                        else -> Copy.LOADING_LOCAL
                    }), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (state.form == null && !state.workflow.usesFoodQueries) item(key = "local-workflow-search") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.workflow == LocalWorkflow.CASH) {
                        val hasOpenCashSession = state.page?.records?.any {
                            it.reference.kind == LocalRecordKind.CASH_SESSION &&
                                it.status?.english.equals("OPEN", ignoreCase = true)
                        } == true
                        LocalCashControls(
                            query = state.cashQuery,
                            enabled = !localBusy && !state.formFrozen,
                            select = { controller.selectCash(it, token) },
                            destinations = { controller.browseCashSafes(token) },
                            peripherals = runtime.dependencies.peripherals,
                            canKickDrawer = hasOpenCashSession,
                            verifySessionCurrent = { runtime.localSessionFor(token)?.isCurrent() == true },
                            compact = compact,
                        )
                    }
                    if (state.workflow == LocalWorkflow.RETURNS) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            (if (customerReceiptsOnly) listOf(LocalReturnSection.RECEIPTS) else LocalReturnSection.entries).forEach { section ->
                                PosChip(
                                    selected = state.returnQuery.section == section,
                                    enabled = !localBusy && !state.formFrozen,
                                    onClick = { controller.selectReturns(state.returnQuery.copy(section = section), token) },
                                    label = language.text(when (section) {
                                        LocalReturnSection.CASES -> posLocalText(Res.string.pos_workflow_my_returns_en, Res.string.pos_workflow_my_returns_ar)
                                        LocalReturnSection.RECEIPTS -> if (customerReceiptsOnly)
                                            posLocalText(Res.string.pos_workflow_original_goods_receipt_observations_en, Res.string.pos_workflow_original_goods_receipt_observations_ar)
                                        else posLocalText(Res.string.pos_workflow_find_receipt_en, Res.string.pos_workflow_find_receipt_ar)
                                    }),
                                )
                            }
                        }
                        Text(language.text(if (customerReceiptsOnly)
                            posLocalText(Res.string.pos_workflow_inspect_original_counter_receipt_rec_en, Res.string.pos_workflow_inspect_original_counter_receipt_rec_ar)
                        else if (state.returnQuery.section == LocalReturnSection.RECEIPTS)
                            posLocalText(Res.string.pos_workflow_enter_the_original_sale_id_below_to_en, Res.string.pos_workflow_enter_the_original_sale_id_below_to_ar)
                        else posLocalText(Res.string.pos_workflow_eligibility_is_verified_before_any_r_en, Res.string.pos_workflow_eligibility_is_verified_before_any_r_ar)),
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    if (customerReceiptsOnly || (state.workflow == LocalWorkflow.RETURNS && state.returnQuery.section == LocalReturnSection.RECEIPTS)) {
                        CustomerReceiptLookupFields(
                            currentSearch = state.search,
                            enabled = !localBusy && !state.formFrozen,
                            onLookup = { selector ->
                                controller.changeSearch(selector, token)
                                controller.refresh(token)
                            },
                        )
                    }
                    if (state.workflow == LocalWorkflow.ORDERS &&
                        runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED
                    ) {
                        val hasActiveOrderSelector = state.search.startsWith("handoff:") ||
                            state.search.startsWith("manager:") ||
                            state.search.startsWith("reassign:") ||
                            state.search.startsWith("payment-correction:") ||
                            state.search.startsWith("customer-receipt:")
                        if (!compact || showCompactSections || hasActiveOrderSelector) {
                            LocalOrdersQuickControls(
                                currentSearch = state.search,
                                enabled = !localBusy && !state.formFrozen,
                                onApplySelector = { selector -> controller.applyQuickSelector(selector, token) },
                            )
                        }
                    }
                    if (state.workflow == LocalWorkflow.RECEIVING) {
                        LocalReceivingQuickControls(
                            currentSearch = state.search,
                            enabled = !localBusy && !state.formFrozen,
                            onApplySelector = { selector -> controller.applyQuickSelector(selector, token) },
                        )
                    }
                    if (state.workflow == LocalWorkflow.INVENTORY) {
                        LocalInventoryQuickControls(
                            section = state.inventorySection,
                            stockTransfersOnly = stockTransfersOnly,
                            currentSearch = state.search,
                            enabled = !localBusy && !state.formFrozen,
                            onSelectSection = { controller.selectInventory(it, token) },
                            onApplySelector = { selector -> controller.applyQuickSelector(selector, token) },
                        )
                    }
                    if (state.workflow == LocalWorkflow.PURCHASING) {
                        val purchasingSections = when {
                            invoiceOnly -> invoiceUiSections
                            supplierOnly -> listOf(LocalPurchasingSection.SUPPLIERS)
                            else -> LocalPurchasingSection.entries
                        }
                        val primaryPurchasingBase = listOf(
                            LocalPurchasingSection.SUPPLIERS,
                            LocalPurchasingSection.ORDERS,
                            LocalPurchasingSection.INVOICES,
                            LocalPurchasingSection.PAYABLES,
                        )
                        val primaryPurchasingSections = buildList {
                            primaryPurchasingBase.forEach { if (it in purchasingSections) add(it) }
                            if (state.purchasingQuery.section in purchasingSections && state.purchasingQuery.section !in this) {
                                add(state.purchasingQuery.section)
                            }
                        }
                        val secondaryPurchasingSections = purchasingSections.filter { it !in primaryPurchasingSections }
                        val purchasingSectionLabel: (LocalPurchasingSection) -> String = { section ->
                            language.text(when (section) {
                                LocalPurchasingSection.SUPPLIERS -> posLocalText(Res.string.pos_workflow_suppliers_en, Res.string.pos_workflow_suppliers_ar)
                                LocalPurchasingSection.RECEIVING_ALLOWANCES -> posLocalText(Res.string.pos_workflow_allowances_en, Res.string.pos_workflow_allowances_ar)
                                LocalPurchasingSection.REQUISITIONS -> posLocalText(Res.string.pos_workflow_requisitions_en, Res.string.pos_workflow_requisitions_ar)
                                LocalPurchasingSection.ORDERS -> if (invoiceCaptureOnly)
                                    posLocalText(Res.string.pos_workflow_existing_po_context_en, Res.string.pos_workflow_existing_po_context_ar)
                                else if (invoiceMatchingOnly) posLocalText(Res.string.pos_workflow_purchase_orders_read_only_en, Res.string.pos_workflow_purchase_orders_read_only_ar)
                                else posLocalText(Res.string.pos_workflow_purchase_orders_en, Res.string.pos_workflow_purchase_orders_ar)
                                LocalPurchasingSection.INVOICES -> posLocalText(Res.string.pos_workflow_supplier_invoices_en, Res.string.pos_workflow_supplier_invoices_ar)
                                LocalPurchasingSection.PAYABLES -> posLocalText(Res.string.pos_workflow_payables_en, Res.string.pos_workflow_payables_ar)
                                LocalPurchasingSection.NON_CASH_SETTLEMENTS -> posLocalText(Res.string.pos_workflow_bank_cheques_en, Res.string.pos_workflow_bank_cheques_ar)
                                LocalPurchasingSection.ADVANCES -> posLocalText(Res.string.pos_workflow_advances_en, Res.string.pos_workflow_advances_ar)
                                LocalPurchasingSection.OPENING_OBLIGATIONS -> posLocalText(Res.string.pos_workflow_opening_debt_en, Res.string.pos_workflow_opening_debt_ar)
                                LocalPurchasingSection.SUPPLIER_RETURNS -> posLocalText(Res.string.pos_workflow_supplier_returns_en, Res.string.pos_workflow_supplier_returns_ar)
                                LocalPurchasingSection.DOCUMENTS -> posLocalText(Res.string.pos_workflow_original_supplier_documents_en, Res.string.pos_workflow_original_supplier_documents_ar)
                            })
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            primaryPurchasingSections.forEach { section ->
                                PosChip(
                                    selected = state.purchasingQuery.section == section,
                                    enabled = !localBusy && !state.formFrozen,
                                    onClick = { controller.selectPurchasing(state.purchasingQuery.copy(section = section), token) },
                                    label = purchasingSectionLabel(section),
                                )
                            }
                            if (secondaryPurchasingSections.isNotEmpty()) {
                                val remainingCount = secondaryPurchasingSections.size
                                PosChip(
                                    selected = showAllPurchasingSections,
                                    enabled = !localBusy && !state.formFrozen,
                                    onClick = { showAllPurchasingSections = !showAllPurchasingSections },
                                    label = if (showAllPurchasingSections) {
                                        posText(Res.string.pos_workflow_fewer_purchasing_en, Res.string.pos_workflow_fewer_purchasing_ar)
                                    } else {
                                        posText(Res.string.pos_workflow_more_purchasing_en, Res.string.pos_workflow_more_purchasing_ar, remainingCount, language.digits(remainingCount.toString()))
                                    },
                                    leadingGlyph = if (showAllPurchasingSections) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                                )
                            }
                        }
                        if (showAllPurchasingSections && secondaryPurchasingSections.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                secondaryPurchasingSections.forEach { section ->
                                    PosChip(
                                        selected = state.purchasingQuery.section == section,
                                        enabled = !localBusy && !state.formFrozen,
                                        onClick = { controller.selectPurchasing(state.purchasingQuery.copy(section = section), token) },
                                        label = purchasingSectionLabel(section),
                                    )
                                }
                            }
                        }
                        if (!supplierOnly) {
                            Surface(
                                color = SurfaceSubtle,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        posText(Res.string.pos_workflow_display_filter_en, Res.string.pos_workflow_display_filter_ar),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Muted,
                                    )
                                    PosChip(
                                        selected = state.purchasingQuery.includeCosts,
                                        enabled = !localBusy && !state.formFrozen,
                                        onClick = {
                                            controller.selectPurchasing(
                                                state.purchasingQuery.copy(includeCosts = !state.purchasingQuery.includeCosts),
                                                token,
                                            )
                                        },
                                        label = posText(Res.string.pos_workflow_include_costs_en, Res.string.pos_workflow_include_costs_ar),
                                    )
                                }
                            }
                        }
                    }
                    if (state.workflow == LocalWorkflow.EXCEPTIONS) {
                        val activeExceptionFilter = state.search.trim().lowercase()
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val filters = listOf(
                                "" to posLocalText(Res.string.pos_workflow_all_exceptions_en, Res.string.pos_workflow_all_exceptions_ar),
                                "cash" to posLocalText(Res.string.pos_workflow_cash_variances_en, Res.string.pos_workflow_cash_variances_ar),
                                "payments" to posLocalText(Res.string.pos_workflow_payments_refunds_en, Res.string.pos_workflow_payments_refunds_ar),
                                "orders" to posLocalText(Res.string.pos_workflow_orders_claims_en, Res.string.pos_workflow_orders_claims_ar),
                            )
                            filters.forEach { (code, label) ->
                                PosChip(
                                    selected = activeExceptionFilter == code || (code.isEmpty() && activeExceptionFilter == "all"),
                                    enabled = !localBusy && !state.formFrozen,
                                    onClick = {
                                        controller.changeSearch(code, token)
                                        controller.refresh(token)
                                    },
                                    label = language.text(label),
                                )
                            }
                        }
                    }
                    val searchLabel = when (state.workflow) {
                        LocalWorkflow.CASH -> posText(Res.string.pos_workflow_search_drawers_or_shifts_en, Res.string.pos_workflow_search_drawers_or_shifts_ar)
                        LocalWorkflow.RECEIVING -> posText(Res.string.pos_workflow_search_deliveries_suppliers_or_seria_en, Res.string.pos_workflow_search_deliveries_suppliers_or_seria_ar)
                        LocalWorkflow.RETURNS -> posText(Res.string.pos_workflow_search_by_receipt_or_return_number_en, Res.string.pos_workflow_search_by_receipt_or_return_number_ar)
                        LocalWorkflow.INVENTORY -> posText(Res.string.pos_workflow_search_stock_sku_or_warehouse_en, Res.string.pos_workflow_search_stock_sku_or_warehouse_ar)
                        LocalWorkflow.PURCHASING -> posText(Res.string.pos_workflow_search_suppliers_pos_or_invoices_en, Res.string.pos_workflow_search_suppliers_pos_or_invoices_ar)
                        LocalWorkflow.EXCEPTIONS -> posText(Res.string.pos_workflow_search_exceptions_variances_or_ids_en, Res.string.pos_workflow_search_exceptions_variances_or_ids_ar)
                        else -> copy(Copy.LOCAL_SEARCH)
                    }
                    val searchPlaceholder = language.text(when (state.workflow) {
                        LocalWorkflow.ORDERS -> posLocalText(Res.string.pos_workflow_order_number_or_customer_en, Res.string.pos_workflow_order_number_or_customer_ar)
                        LocalWorkflow.RETURNS -> posLocalText(Res.string.pos_workflow_receipt_or_return_number_en, Res.string.pos_workflow_receipt_or_return_number_ar)
                        LocalWorkflow.RECEIVING -> posLocalText(Res.string.pos_workflow_delivery_or_serial_number_en, Res.string.pos_workflow_delivery_or_serial_number_ar)
                        LocalWorkflow.PURCHASING -> posLocalText(Res.string.pos_workflow_supplier_name_or_invoice_en, Res.string.pos_workflow_supplier_name_or_invoice_ar)
                        LocalWorkflow.INVENTORY -> posLocalText(Res.string.pos_workflow_item_name_barcode_or_sku_en, Res.string.pos_workflow_item_name_barcode_or_sku_ar)
                        LocalWorkflow.CATALOG -> posLocalText(Res.string.pos_workflow_product_name_or_barcode_en, Res.string.pos_workflow_product_name_or_barcode_ar)
                        LocalWorkflow.CASH -> posLocalText(Res.string.pos_workflow_shift_or_register_id_en, Res.string.pos_workflow_shift_or_register_id_ar)
                        LocalWorkflow.EXCEPTIONS -> posLocalText(Res.string.pos_workflow_exception_id_status_or_amount_en, Res.string.pos_workflow_exception_id_status_or_amount_ar)
                        LocalWorkflow.CHECKOUT -> posLocalText(Res.string.pos_workflow_product_barcode_or_order_number_en, Res.string.pos_workflow_product_barcode_or_order_number_ar)
                        else -> posLocalText(Res.string.pos_workflow_search_records_en, Res.string.pos_workflow_search_records_ar)
                    })
                    // Automatic debounced search so staff never need to click a manual Refresh button.
                    var lastWorkflowAutoSearch by remember(controller, state.workflow) { mutableStateOf(state.search) }
                    LaunchedEffect(state.search, state.workflow, localBusy, state.formFrozen) {
                        if (state.search == lastWorkflowAutoSearch) return@LaunchedEffect
                        if (state.search.contains(':') || state.search.startsWith("arrival2")) {
                            lastWorkflowAutoSearch = state.search
                            return@LaunchedEffect
                        }
                        if (localBusy || state.formFrozen || state.form != null) return@LaunchedEffect
                        delay(350)
                        if (!localBusy && !state.formFrozen && state.form == null) {
                            lastWorkflowAutoSearch = state.search
                            controller.refresh(token)
                        }
                    }
                    val needsExplicitLookup = paymentCorrectionsOnly || customerReceiptsOnly ||
                        state.search.contains(':') || state.search.startsWith("arrival2")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(value = state.search, onValueChange = { controller.changeSearch(it, token) },
                            enabled = !localBusy && !state.formFrozen && !(state.workflow == LocalWorkflow.INVENTORY &&
                                state.inventorySection == LocalInventorySection.SETUP), singleLine = true,
                            label = { Text(searchLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            placeholder = { Text(searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { PosIcon(Glyph.SEARCH) },
                            supportingText = if (invoiceMatchingOnly) ({
                                Text(posText(Res.string.pos_workflow_select_a_captured_invoice_before_mat_en, Res.string.pos_workflow_select_a_captured_invoice_before_mat_ar))
                            }) else if (invoiceCaptureOnly) ({
                                Text(posText(Res.string.pos_workflow_browse_invoices_to_capture_without_a_en, Res.string.pos_workflow_browse_invoices_to_capture_without_a_ar))
                            }) else if (customerReceiptsOnly) ({
                                Text(posText(Res.string.pos_workflow_enter_customer_receipt_sale_uuid_or_en, Res.string.pos_workflow_enter_customer_receipt_sale_uuid_or_ar))
                            }) else if (paymentCorrectionsOnly) ({
                                Text(posText(Res.string.pos_workflow_enter_payment_correction_sale_uuid_t_6f45d9_en, Res.string.pos_workflow_enter_payment_correction_sale_uuid_t_6f45d9_ar))
                            }) else null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submitWorkflowSearch() }),
                            modifier = Modifier.weight(1f).focusRequester(searchFocus)
                                .onFocusChanged { if (!it.isFocused) searchEnterHeld = false }
                                .onPreviewKeyEvent { event ->
                                if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                                    when (event.type) {
                                        KeyEventType.KeyDown -> {
                                            if (!searchEnterHeld) {
                                                searchEnterHeld = true
                                                submitWorkflowSearch()
                                            }
                                            true
                                        }
                                        KeyEventType.KeyUp -> {
                                            searchEnterHeld = false
                                            true
                                        }
                                        else -> false
                                    }
                                } else false
                            })
                        if (needsExplicitLookup) {
                            OutlinedButton(
                                onClick = { controller.refresh(token) },
                                enabled = !localBusy && !state.formFrozen,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                PosIcon(Glyph.REFRESH, tint = Muted, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(copy(Copy.REFRESH))
                            }
                        } else if (!compact) {
                            StatusPill(
                                text = posText(
                                    Res.string.pos_workflow_live_auto_sync_en,
                                    Res.string.pos_workflow_live_auto_sync_ar,
                                ),
                            )
                        }
                        if (!compact && state.reference != null) {
                            OutlinedButton(
                                onClick = { controller.selectRecord(null, token) },
                                enabled = !localBusy && !state.formFrozen,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(if (paymentCorrectionsOnly) posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar)
                                    else if (state.managerOrderContext) posText(Res.string.pos_workflow_clear_target_en, Res.string.pos_workflow_clear_target_ar)
                                    else copy(Copy.ALL_RECORDS))
                            }
                        }
                    }
                    if (compact && state.reference != null) {
                        OutlinedButton(
                            onClick = { controller.selectRecord(null, token) },
                            enabled = !localBusy && !state.formFrozen,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(if (paymentCorrectionsOnly) posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar)
                                else if (state.managerOrderContext) posText(Res.string.pos_workflow_clear_target_en, Res.string.pos_workflow_clear_target_ar)
                                else copy(Copy.ALL_RECORDS))
                        }
                    }
                    workflowScanBanner?.let { (message, caution) ->
                        Notice(
                            message,
                            caution = caution,
                            modifier = Modifier.semantics {
                                liveRegion = if (caution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                            },
                        )
                    }
                }
            }
            if (state.liveUpdatesDeferred) item {
                Notice(posText(Res.string.pos_workflow_shared_updates_are_ready_your_curren_en, Res.string.pos_workflow_shared_updates_are_ready_your_curren_ar), caution = true)
            }
            state.readProblem?.let { problem -> item {
                val foodReason = state.foodUnavailable
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Notice(if (state.workflow.usesFoodQueries && foodReason != null) language.text(foodUnavailableText(foodReason))
                        else localProblem(problem), caution = true)
                    OutlinedButton(
                        onClick = { controller.refresh(token) },
                        enabled = !localBusy && !state.formFrozen,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(posText(Res.string.pos_workflow_retry_en, Res.string.pos_workflow_retry_ar))
                    }
                }
            } }
            state.page?.notice?.let { notice -> item {
                Surface(
                    color = SurfaceSubtle,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosIcon(Glyph.INFO, tint = Muted, modifier = Modifier.size(16.dp))
                        Text(isolateIdentifiersInRtl(language.text(notice), language), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            } }
            if (showRetailPhysical && retailHasActiveWork) item(key = "retail-physical-active") {
                LocalRetailPhysicalScreen(controller.retailPhysical, state, token) { controller.openRetailCollection(token) }
            }
            if (showSupplierCash && supplierHasActiveWork) item(key = "supplier-cash-payout-recovery-active") {
                LocalSupplierCashPanel(controller.supplierPhysical, state, token)
            }
            if (!invoiceOnly && !supplierOnly && state.workflow == LocalWorkflow.PURCHASING && state.purchasingQuery.section == LocalPurchasingSection.DOCUMENTS) item(key = "purchasing-document-intake") {
                LocalPurchasingDocumentCard(controller, state, token)
            }
            if (state.form == null && !state.formFrozen) state.priceDraft?.takeIf { it.controls == state.page?.priceControls }?.let { draft -> item {
                PricePreviewControls(draft, enabled = !localBusy,
                    changeQuantity = { controller.changePriceQuantity(it, token) },
                    changeChannel = { controller.changePriceChannel(it, token) }, preview = { controller.previewPrice(token) })
            } }
            if (!state.managerOrderReview && hasActiveSavedOperations) item(key = "workflow-saved-operations-active") {
                PosCard(padding = PaddingValues(18.dp)) {
                    CardHeading(copy(Copy.PENDING_OPERATIONS))
                    savedOperationsBody()
                }
            }
            items(state.pending.filterNot { state.managerOrderReview || it.operationId == state.operationId }, key = { "pending-${it.operationId.value}" }) { operation ->
                SavedOperationCard(operation, canWork = !localBusy && state.form == null && !state.formFrozen,
                    canReview = operation.submitAllowed && operation.summary.isNotEmpty(),
                    lookup = { controller.lookup(operation.operationId, token) }, submit = { review = operation },
                    approve = { controller.reviewActionApproval(operation.operationId, token) })
            }
            state.operation?.takeUnless { state.managerOrderReview }?.let { result -> item {
                when (result) {
                    is LocalOperationResult.Pending -> SavedOperationCard(result.operation, canWork = !localBusy,
                        canReview = result.operation.submitAllowed && (result.operation.summary.isNotEmpty() || state.form != null),
                        lookup = { controller.lookup(result.operation.operationId, token) }, submit = { review = result.operation },
                        approve = { controller.reviewActionApproval(result.operation.operationId, token) })
                    is LocalOperationResult.Unresolved -> PosCard(padding = PaddingValues(18.dp)) {
                        val read = state.operationRead?.takeIf { state.operationId == result.operationId }
                        Notice(if (read?.recorded == true) posText(Res.string.pos_workflow_the_original_outcome_was_recorded_ea_en, Res.string.pos_workflow_the_original_outcome_was_recorded_ea_ar)
                        else copy(Copy.OPERATION_UNKNOWN), caution = true,
                            modifier = Modifier.semantics { liveRegion = if (read?.recorded == true) LiveRegionMode.Polite else LiveRegionMode.Assertive })
                        IdentifierText(copy(Copy.OPERATION_ID), result.operationId.value)
                        if (read != null && !read.recorded) Notice(posText(Res.string.pos_workflow_read_the_original_request_with_curre_en, Res.string.pos_workflow_read_the_original_request_with_curre_ar), caution = true)
                        if (read == null) Notice(localProblem(result.problem), caution = true)
                        else read.problem?.let { Notice(localProblem(it), caution = true) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PosPrimaryButton(text = copy(Copy.CHECK_OUTCOME), onClick = { controller.lookup(result.operationId, token) }, enabled = !localBusy)
                            if (state.stageUncertain && read == null) OutlinedButton(onClick = { controller.retryStage(token) }, enabled = !localBusy,
                                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(copy(Copy.SAME_ID_STAGE)) }
                        }
                    }
                    is LocalOperationResult.Recorded -> PosCard(padding = PaddingValues(18.dp)) {
                        StatusPill(
                            text = recordedStatus(result.decision),
                            error = result.decision == LocalRecordedDecision.REJECTED,
                            caution = result.decision == LocalRecordedDecision.RECORDED_ONLY,
                        )
                        Text(language.text(result.message), style = MaterialTheme.typography.bodyLarge, color = TextPrimary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        IdentifierText(copy(Copy.OPERATION_ID), result.operationId.value)
                        if (result.replayed) Text(copy(Copy.RECORDED_REPLAY), style = MaterialTheme.typography.bodySmall, color = Muted)
                        result.result?.let { recorded ->
                            RecordContents(recorded)
                            if (result.decision == LocalRecordedDecision.APPLIED &&
                                recorded.reference.kind == LocalRecordKind.SALE) {
                                SaleReprintActionRow(
                                    record = recorded,
                                    branchName = runtimePresentation.display?.branchName,
                                    actorName = runtimePresentation.display?.actorName,
                                    peripherals = runtime.dependencies.peripherals,
                                )
                            }
                        }
                        result.food?.let { FoodRecordedDetails(it) }
                        Text(copy(Copy.DURABLE_NOTE), style = MaterialTheme.typography.bodySmall, color = Muted)
                        if (state.recordedAcknowledged) Text(copy(Copy.RESULT_ACKNOWLEDGED), style = MaterialTheme.typography.bodySmall, color = Muted)
                        else {
                            Notice(copy(Copy.RESULT_AWAITING_ACK))
                            state.acknowledgementProblem?.let {
                                Notice(copy(Copy.RESULT_ACK_UNKNOWN), caution = true)
                                Text(localProblem(it), style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                            PosPrimaryButton(
                                text = copy(Copy.ACKNOWLEDGE_RESULT),
                                onClick = { controller.acknowledgeRecorded(result.operationId, token) },
                                enabled = !localBusy,
                            )
                        }
                    }
                }
            } }
            if (state.workflow.usesFoodQueries) localFoodContent(state, controller, token)
            val form = state.form
            if (form != null) {
                val foodForm = form.descriptor.action.workflow == LocalWorkflow.FOOD
                val scalars = form.foodDraftFields()
                val group = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull()
                val openingSource = form.descriptor.openingAllocations
                val openingCounts = state.openingCounts
                item {
                    SectionHeading(language.text(form.descriptor.title))
                    Notice(copy(when {
                        !state.formFrozen -> Copy.FORM_EDIT_HELP
                        state.busy == LocalWorkBusy.STAGING -> Copy.STAGING_OPERATION
                        state.operation is LocalOperationResult.Pending -> Copy.SAVED_NOT_SUBMITTED
                        else -> Copy.OPERATION_UNKNOWN
                    }))
                    form.descriptor.explanation?.let { Text(language.text(it), Modifier.padding(top = 8.dp)) }
                }
                if (foodForm) item { FoodDraftDetails(scalars, form.values) }
                items(scalars.filterNot { foodForm && it.readOnly }, key = { "field-${it.field.name}" }) { field ->
                    ScalarEditor(field, form.values[field.field] ?: LocalDraftValue(), !localBusy && !state.formFrozen,
                        isError = state.issue?.field == field.field && state.issue?.lineId == null,
                        chooseReference = { controller.openReferencePicker(field.field, token) },
                        change = { controller.edit(field.field, it, token) })
                }
                if (openingSource != null) {
                    item {
                        SectionHeading(posText(Res.string.pos_workflow_count_every_allocation_en, Res.string.pos_workflow_count_every_allocation_ar))
                        Text(posText(Res.string.pos_workflow_unsaved_counts_stay_only_in_this_scr_en, Res.string.pos_workflow_unsaved_counts_stay_only_in_this_scr_ar), style = MaterialTheme.typography.bodySmall)
                        state.openingCountProgress?.let { progress ->
                            Text(posResolvedText(language, Res.string.pos_workflow_counts_reviewed_actual_zero_positive_en, Res.string.pos_workflow_counts_reviewed_actual_zero_positive_ar, progress.totalAllocations - progress.unfinishedAllocations, progress.totalAllocations, progress.zeroAllocations, progress.positiveSlices))
                            if (progress.positiveSlices > LocalOpeningAllocationPage.MAX_POSITIVE_LINES) Notice(posResolvedText(language, Res.string.pos_workflow_this_count_has_more_than_16_positive_en, Res.string.pos_workflow_this_count_has_more_than_16_positive_ar), caution = true)
                            else if (progress.unfinishedAllocations > 0) Text(posResolvedText(language, Res.string.pos_workflow_allocations_still_need_all_actual_co_en, Res.string.pos_workflow_allocations_still_need_all_actual_co_ar, progress.unfinishedAllocations))
                            else if (progress.positiveSlices == 0) Notice(posResolvedText(language, Res.string.pos_workflow_every_allocation_was_counted_zero_th_en, Res.string.pos_workflow_every_allocation_was_counted_zero_th_ar), caution = true)
                        }
                        openingCounts?.sourceProblem?.let { problem ->
                            Notice(localProblem(problem), caution = true)
                            Text(posResolvedText(language, Res.string.pos_workflow_your_counts_are_kept_read_the_alloca_en, Res.string.pos_workflow_your_counts_are_kept_read_the_alloca_ar))
                        }
                        Text(posText(Res.string.pos_workflow_approved_quantities_and_values_below_en, Res.string.pos_workflow_approved_quantities_and_values_below_ar))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { controller.readOpeningAllocations(token) }, enabled = !localBusy && !state.formFrozen,
                                modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_first_allocation_page_retry_en, Res.string.pos_workflow_first_allocation_page_retry_ar)) }
                            OutlinedButton(onClick = { controller.readOpeningAllocations(token, nextPage = true) },
                                enabled = !localBusy && !state.formFrozen && openingSource.nextCursor != null,
                                modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_next_allocations_en, Res.string.pos_workflow_next_allocations_ar)) }
                        }
                    }
                    val sliceAllocationIds = form.lines.mapNotNull { it.values[LocalField.ALLOCATION_ID]?.text }.toSet()
                    items(openingSource.rows, key = { "opening-allocation-${it.allocationId.value}" }) { row ->
                        val hasSlices = row.allocationId.value in sliceAllocationIds
                        val zero = openingCounts?.zeroAllocations?.contains(row.allocationId) == true
                        val editable = !localBusy && !state.formFrozen && openingCounts?.sourceProblem == null
                        PosCard(padding = PaddingValues(18.dp)) {
                            RecordContents(row.record)
                            Text(language.text(when {
                                zero -> posLocalText(Res.string.pos_workflow_actual_count_zero_en, Res.string.pos_workflow_actual_count_zero_ar)
                                hasSlices -> posLocalText(Res.string.pos_workflow_count_entry_started_complete_every_a_en, Res.string.pos_workflow_count_entry_started_complete_every_a_ar)
                                else -> posLocalText(Res.string.pos_workflow_actual_count_not_entered_yet_en, Res.string.pos_workflow_actual_count_not_entered_yet_ar)
                            }), style = MaterialTheme.typography.bodySmall, color = Muted)
                            OutlinedButton(onClick = { controller.countOpeningAllocation(row.allocationId, token) },
                                enabled = editable && !hasSlices && group != null && form.lines.size < group.maximumLines,
                                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_count_stock_here_en, Res.string.pos_workflow_count_stock_here_ar)) }
                            ConfirmRow(posText(Res.string.pos_workflow_i_physically_counted_zero_stock_for_en, Res.string.pos_workflow_i_physically_counted_zero_stock_for_ar),
                                zero, editable && !hasSlices) { controller.confirmOpeningZero(row.allocationId, it, token) }
                            if (hasSlices) Text(posText(Res.string.pos_workflow_remove_all_its_physical_slices_first_en, Res.string.pos_workflow_remove_all_its_physical_slices_first_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
                if (group != null) {
                    item { Text(language.text(group.label), style = MaterialTheme.typography.titleMedium, color = TextPrimary) }
                    val lineOffset = if (openingSource != null) openingCounts?.lineOffset ?: 0 else 0
                    val visibleLines = if (openingSource != null) form.lines.drop(lineOffset).take(LocalOpeningAllocationPage.PAGE_SIZE) else form.lines
                    itemsIndexed(visibleLines, key = { _, it -> "line-${it.lineId.value}" }) { index, line ->
                        PosCard(padding = PaddingValues(18.dp)) {
                            val number = language.digits((lineOffset + index + 1).toString())
                            Text(copy(Copy.LINE_NUMBER, number), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            if (foodForm) {
                                FoodDraftSelectionHeader(line)
                                FoodDraftDetails(group.columns, line.values, line.lineId)
                            }
                            group.columns.filterNot { foodForm && it.readOnly }.forEach { field -> key(field.field) {
                                ScalarEditor(field, line.values[field.field] ?: LocalDraftValue(), !localBusy && !state.formFrozen,
                                    isError = state.issue?.field == field.field && state.issue?.lineId == line.lineId,
                                    chooseReference = { controller.openReferencePicker(field.field, token, line.lineId) },
                                    change = { controller.edit(field.field, it, token, line.lineId) })
                            } }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { controller.removeLine(line.lineId, token) },
                                    enabled = !localBusy && !state.formFrozen && form.lines.size > group.minimumLines,
                                    shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text((if (openingSource != null) posText(Res.string.pos_workflow_remove_physical_slice_en, Res.string.pos_workflow_remove_physical_slice_ar) else copy(Copy.REMOVE_LINE)) + " · " + number) }
                                if (group.allowDuplicateLines) OutlinedButton(onClick = { controller.duplicateLine(line.lineId, token) },
                                    enabled = !localBusy && !state.formFrozen && form.lines.size < group.maximumLines,
                                    shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text((if (openingSource != null) posText(Res.string.pos_workflow_add_another_physical_slice_en, Res.string.pos_workflow_add_another_physical_slice_ar) else copy(Copy.DUPLICATE_LINE)) + " · " + number) }
                            }
                        }
                    }
                    if (openingSource != null && form.lines.isNotEmpty()) item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { controller.pageOpeningSlices(token, nextPage = false) },
                                enabled = !localBusy && !state.formFrozen && lineOffset != 0,
                                modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_first_counted_slices_en, Res.string.pos_workflow_first_counted_slices_ar)) }
                            OutlinedButton(onClick = { controller.pageOpeningSlices(token, nextPage = true) },
                                enabled = !localBusy && !state.formFrozen && lineOffset + visibleLines.size < form.lines.size,
                                modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_next_counted_slices_en, Res.string.pos_workflow_next_counted_slices_ar)) }
                        }
                        if (form.lines.size >= group.maximumLines) Notice(posText(Res.string.pos_workflow_this_draft_has_reached_its_entry_lim_en, Res.string.pos_workflow_this_draft_has_reached_its_entry_lim_ar), caution = true)
                    }
                    if (group.allowBlankLines) item { OutlinedButton(onClick = { controller.addLine(token) },
                        enabled = !localBusy && !state.formFrozen && form.lines.size < group.maximumLines,
                        modifier = Modifier.touchTarget()) { Text(copy(Copy.ADD_LINE)) } }
                }
                if (form.descriptor.action in foodSelectionActions && !state.formFrozen) item("food-price-preview") {
                    val displayCurrent = controller.foodPreviewDisplayCurrent(token)
                    LocalFoodPricePreviewPanel(state.foodPricePreview.takeIf { displayCurrent },
                        state.foodPricePreviewProblem.takeIf { displayCurrent },
                        enabled = displayCurrent && !localBusy && !state.recoveryRequired) { controller.previewFood(token) }
                }
                form.descriptor.confirmation?.let { confirmation -> item {
                    ConfirmRow(language.text(confirmation), form.confirmed,
                        !localBusy && !state.formFrozen && (openingSource == null || state.openingCanSave)) { controller.confirmForm(it, token) }
                } }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        state.issue?.let { issue -> Notice(copy(when {
                            issue.tooLarge -> Copy.INPUT_TOO_LARGE
                            issue.field == LocalField.CONFIRMED -> Copy.CONFIRMATION_REQUIRED
                            else -> Copy.INPUT_INVALID
                        }), caution = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) }
                        state.stageProblem?.let { Notice(localProblem(it), caution = true) }
                        if (!state.formFrozen) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { controller.stage(token) },
                                enabled = !localBusy && !state.recoveryRequired && (openingSource == null || state.openingCanSave),
                                modifier = Modifier.touchTarget()) { Text(copy(Copy.STAGE_OPERATION)) }
                            OutlinedButton(onClick = {
                                if (form.dirty) discardForm = true else controller.discardForm(token)
                            }, enabled = !localBusy, modifier = Modifier.touchTarget()) { Text(copy(Copy.CLOSE)) }
                        }
                    }
                }
            } else {
                state.page?.let { page ->
                    val availableForms = page.forms.filterNot { it.action in foodSelectionActions }
                        .filter { form -> invoiceAction?.let { form.isInvoiceUiForm(it, state.reference) } != false }
                    page.returnRights?.let { rights ->
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SectionHeading((if (rights.historical) posText(Res.string.pos_workflow_historical_return_rights_policy_en, Res.string.pos_workflow_historical_return_rights_policy_ar) else posText(Res.string.pos_workflow_current_return_rights_policy_en, Res.string.pos_workflow_current_return_rights_policy_ar)))
                                RecordValues(rights.attribution)
                                Text(language.text(rights.continuingRights))
                            }
                        }
                        items(rights.rules, key = { "rights-${it.categoryCode}-${it.reasonCode}" }) { rule ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                RecordValues(rule.values)
                            }
                        }
                    }
                    if (availableForms.isNotEmpty()) item {
                        PosCard(padding = PaddingValues(16.dp)) {
                            CardHeading(copy(Copy.LOCAL_ACTIONS))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                availableForms.forEach { form ->
                                    Button(
                                        onClick = { controller.openForm(form.action, token) },
                                        enabled = state.canStart,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) { Text(language.text(form.title)) }
                                }
                            }
                        }
                    }
                    if (!page.workflow.usesFoodQueries) {
                        if (state.readProblem == null && !state.working && page.records.isEmpty()) item {
                            if (paymentCorrectionsOnly) {
                                PosEmptyState(
                                    glyph = Glyph.SEARCH,
                                    title = posText(Res.string.pos_workflow_look_up_an_original_sale_en, Res.string.pos_workflow_look_up_an_original_sale_ar),
                                    subtitle = posText(Res.string.pos_workflow_enter_payment_correction_sale_uuid_a_en, Res.string.pos_workflow_enter_payment_correction_sale_uuid_a_ar),
                                )
                            } else {
                                PosEmptyState(
                                    glyph = areaGlyph(area),
                                    title = copy(Copy.NO_RECORDS),
                                    subtitle = posText(Res.string.pos_workflow_try_adjusting_your_search_filter_or_en, Res.string.pos_workflow_try_adjusting_your_search_filter_or_ar),
                                    actionLabel = copy(Copy.REFRESH),
                                    onAction = if (!localBusy && !state.formFrozen) ({ controller.refresh(token) }) else null,
                                )
                            }
                        }
                        itemsIndexed(page.records, key = { index, it ->
                            if (state.workflow == LocalWorkflow.EXCEPTIONS) "exc-$index-${it.reference.kind}-${it.reference.id.value}"
                            else "record-${it.reference.kind}-${it.reference.id.value}"
                        }) { _, record ->
                            val isSelected = state.reference == record.reference
                            val actionHint = if (record.selectable) {
                                language.text(when (state.workflow) {
                                    LocalWorkflow.RECEIVING, LocalWorkflow.INVENTORY, LocalWorkflow.CASH ->
                                        posLocalText(Res.string.pos_workflow_inspect_en, Res.string.pos_workflow_inspect_ar)
                                    LocalWorkflow.EXCEPTIONS, LocalWorkflow.RETURNS, LocalWorkflow.ORDERS ->
                                        posLocalText(Res.string.pos_workflow_review_en, Res.string.pos_workflow_review_ar)
                                    else -> posLocalText(Res.string.pos_admin_open_en, Res.string.pos_admin_open_ar)
                                })
                            } else null
                            Surface(
                                onClick = { controller.selectRecord(record.reference, token) },
                                enabled = record.selectable && !localBusy && !state.formFrozen,
                                color = if (isSelected) Color(0xFFECFDF5) else SurfaceWhite,
                                shadowElevation = if (isSelected) 2.dp else 1.dp,
                                modifier = Modifier.fillMaxWidth().visibleKeyboardFocus(),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) PrimaryEmerald else Outline,
                                ),
                            ) {
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    RecordContents(record, selected = isSelected, actionHint = actionHint)
                                    val showOrdersQuickActions = state.workflow == LocalWorkflow.ORDERS &&
                                        runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
                                        !state.managerOrderContext
                                    val showReprint = state.workflow in setOf(LocalWorkflow.ORDERS, LocalWorkflow.CHECKOUT) &&
                                        record.reference.kind == LocalRecordKind.SALE
                                    if (showOrdersQuickActions) {
                                        LocalOrdersRecordQuickActions(
                                            record = record,
                                            enabled = !localBusy && !state.formFrozen,
                                            onApplySelector = { selector -> controller.applyQuickSelector(selector, token) },
                                            saleTrailingAction = if (showReprint) ({
                                                SaleReprintActionRow(
                                                    record = record,
                                                    branchName = runtimePresentation.display?.branchName,
                                                    actorName = runtimePresentation.display?.actorName,
                                                    peripherals = runtime.dependencies.peripherals,
                                                )
                                            }) else null,
                                        )
                                    } else if (showReprint) {
                                        SaleReprintActionRow(
                                            record = record,
                                            branchName = runtimePresentation.display?.branchName,
                                            actorName = runtimePresentation.display?.actorName,
                                            peripherals = runtime.dependencies.peripherals,
                                        )
                                    }
                                }
                            }
                        }
                        if (state.managerOrderReview) page.managerQuoteDetails?.let { details ->
                            details.originalQuote?.let { original ->
                                item(key = "manager-original-quote") {
                                    PosCard(padding = PaddingValues(18.dp)) {
                                        CardHeading(posText(Res.string.pos_workflow_original_pricing_snapshot_en, Res.string.pos_workflow_original_pricing_snapshot_ar))
                                        Notice(posText(Res.string.pos_workflow_exact_amounts_are_stored_ratios_not_en, Res.string.pos_workflow_exact_amounts_are_stored_ratios_not_ar))
                                        RecordValues(original.values)
                                    }
                                }
                                items(original.sections, key = { "manager-original-${it.key}" }) { section ->
                                    PosCard(padding = PaddingValues(18.dp)) {
                                        CardHeading(language.text(section.title))
                                        RecordValues(section.values)
                                    }
                                }
                            }
                            item(key = "manager-quote-components") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CardHeading(posText(Res.string.pos_workflow_recorded_pricing_components_en, Res.string.pos_workflow_recorded_pricing_components_ar))
                                    Notice(language.text(if (details.components.isEmpty()) posLocalText(Res.string.pos_workflow_component_allocations_were_not_suppl_en, Res.string.pos_workflow_component_allocations_were_not_suppl_ar)
                                    else if (details.originalQuote != null) posLocalText(Res.string.pos_workflow_original_posted_component_amounts_af_en, Res.string.pos_workflow_original_posted_component_amounts_af_ar)
                                    else posLocalText(Res.string.pos_workflow_these_are_the_original_posted_compon_en, Res.string.pos_workflow_these_are_the_original_posted_compon_ar)))
                                }
                            }
                            items(details.components, key = { "manager-component-${it.key}" }) { component ->
                                // No clickable Surface, selectable target, form or operation is attached.
                                PosCard(padding = PaddingValues(18.dp)) {
                                    RecordValues(component.values)
                                }
                            }
                        }
                        if (page.nextCursor != null) item { OutlinedButton(onClick = { controller.refresh(token, nextPage = true) },
                            enabled = !localBusy && !state.formFrozen, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(copy(Copy.NEXT_PAGE)) } }
                    }
                }
            }
            if (showRetailPhysical && !retailHasActiveWork) item(key = "retail-physical-idle") {
                LocalRetailPhysicalScreen(controller.retailPhysical, state, token) { controller.openRetailCollection(token) }
            }
            if (showSupplierCash && !supplierHasActiveWork) item(key = "supplier-cash-payout-recovery-idle") {
                LocalSupplierCashPanel(controller.supplierPhysical, state, token)
            }
            if (!state.managerOrderReview && !hasActiveSavedOperations) item(key = "workflow-saved-operations-idle") {
                ExpandableDetailsSection(
                    title = copy(Copy.PENDING_OPERATIONS),
                    subtitle = posText(Res.string.pos_workflow_check_or_look_up_a_saved_operation_b_en, Res.string.pos_workflow_check_or_look_up_a_saved_operation_b_ar),
                    initiallyExpanded = false,
                    tag = "workflow-saved-operations-disclosure",
                    content = savedOperationsBody,
                )
            }
        }
    }
    state.actionApproval?.let { presentation -> LocalActionApprovalDialog(presentation, state.working, controller, token) }
    state.referencePicker?.let { picker -> LocalReferencePickerDialog(picker, state.working, controller, token) }
    if (discardForm) AlertDialog(
        onDismissRequest = { discardForm = false },
        shape = RoundedCornerShape(20.dp),
        containerColor = SurfaceWhite,
        title = { Text(copy(Copy.DISCARD_TITLE)) },
        text = { Text(copy(Copy.DISCARD_BODY)) },
        confirmButton = { TextButton(onClick = { discardForm = false; controller.discardForm(token) }, modifier = Modifier.touchTarget()) { Text(copy(Copy.DISCARD_LEAVE)) } },
        dismissButton = { TextButton(onClick = { discardForm = false }, modifier = Modifier.touchTarget()) { Text(copy(Copy.KEEP_WORKING)) } },
    )
    review?.let { operation -> AlertDialog(
        onDismissRequest = { review = null },
        shape = RoundedCornerShape(20.dp),
        containerColor = SurfaceWhite,
        title = { Text(copy(Copy.REVIEW_SAVED)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(language.text(operation.label), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            IdentifierText(copy(Copy.OPERATION_ID), operation.operationId.value)
            RecordValues(operation.summary)
            Text(copy(Copy.NO_RECOLLECT), style = MaterialTheme.typography.bodySmall, color = Muted)
        } },
        confirmButton = { TextButton(onClick = { review = null; controller.submit(operation.operationId, token) },
            enabled = !localBusy, modifier = Modifier.touchTarget()) { Text(copy(Copy.CONFIRM_SUBMIT)) } },
        dismissButton = { TextButton(onClick = { review = null }, modifier = Modifier.touchTarget()) { Text(copy(Copy.CLOSE)) } },
    ) }
}
