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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalDraftValue
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFoodUiQuery
import com.ukkera.pos.app.canAppearIn
import com.ukkera.pos.app.foodSelectionActions
import com.ukkera.pos.app.foodDraftFields
import com.ukkera.pos.app.foodUnavailableReason
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalInputKind
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalOpeningAllocationPage
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalPricePreviewDraft
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalReturnSection
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalRetailBusy
import com.ukkera.pos.app.LocalScalarValue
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
import com.ukkera.pos.app.LocalWorkspaceState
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
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.launch

internal data class CustomerReceiptLookupParse(
    val saleId: DomainId?,
    val operationId: DomainId?,
    val saleIdInvalid: Boolean,
    val operationIdInvalid: Boolean,
) {
    val selector: String?
        get() = when {
            saleId == null || saleIdInvalid || operationIdInvalid -> null
            operationId == null -> "customer-receipt:${saleId.value}"
            else -> "customer-receipt-event:${saleId.value}:${operationId.value}"
        }
}

internal fun parseCustomerReceiptLookup(saleInput: String, operationInput: String): CustomerReceiptLookupParse {
    val trimmedSale = saleInput.trim()
    val trimmedOp = operationInput.trim()
    val saleId = if (trimmedSale.isEmpty()) null else runCatching { DomainId(trimmedSale) }.getOrNull()
    val opId = if (trimmedOp.isEmpty()) null else runCatching { DomainId(trimmedOp) }.getOrNull()
    return CustomerReceiptLookupParse(
        saleId = saleId,
        operationId = opId,
        saleIdInvalid = trimmedSale.isNotEmpty() && saleId == null,
        operationIdInvalid = trimmedOp.isNotEmpty() && opId == null,
    )
}

internal fun extractCustomerReceiptLookupInputs(search: String): Pair<String, String>? {
    val trimmed = search.trim()
    return when {
        trimmed.startsWith("customer-receipt:") -> trimmed.removePrefix("customer-receipt:") to ""
        trimmed.startsWith("customer-receipt-event:") -> {
            val parts = trimmed.removePrefix("customer-receipt-event:").split(':')
            if (parts.size == 2) parts[0] to parts[1] else null
        }
        else -> null
    }
}

@Composable
internal fun CustomerReceiptLookupFields(
    currentSearch: String,
    enabled: Boolean,
    onLookup: (String) -> Unit,
) {
    val language = LocalAppLanguage.current
    var saleInput by remember { mutableStateOf(extractCustomerReceiptLookupInputs(currentSearch)?.first.orEmpty()) }
    var operationInput by remember { mutableStateOf(extractCustomerReceiptLookupInputs(currentSearch)?.second.orEmpty()) }
    LaunchedEffect(currentSearch) {
        extractCustomerReceiptLookupInputs(currentSearch)?.let { (sale, op) ->
            if (sale != saleInput) saleInput = sale
            if (op != operationInput) operationInput = op
        }
    }
    val parsed = parseCustomerReceiptLookup(saleInput, operationInput)
    val invalidIdMessage = language.text(LocalText(
        "Enter a valid UUID (for example 00000000-0000-4000-8000-000000000001).",
        "أدخل معرف UUID صالحًا (على سبيل المثال 00000000-0000-4000-8000-000000000001)."))
    PosCard(padding = PaddingValues(16.dp)) {
        CardHeading(
            language.text(LocalText(
                "Find original receipt",
                "البحث عن الإيصال الأصلي",
            )),
            language.text(LocalText(
                "Enter a paid sale ID to inspect the original receipt. Read-only lookup; eligibility is verified before any refund is issued.",
                "أدخل معرف بيع مدفوع لمراجعة الإيصال الأصلي. بحث للقراءة فقط؛ يتم التحقق من الأهلية قبل صرف أي مبلغ مسترد.",
            )),
        )
        OutlinedTextField(
            value = saleInput,
            onValueChange = { saleInput = it.take(64) },
            enabled = enabled,
            singleLine = true,
            isError = parsed.saleIdInvalid,
            label = { Text(language.text(LocalText("Sale ID", "معرف البيع"))) },
            supportingText = {
                Text(if (parsed.saleIdInvalid) invalidIdMessage else language.text(LocalText(
                    "Required paid sale UUID.",
                    "معرف البيع المدفوع المطلوب (UUID).")))
            },
            modifier = Modifier.fillMaxWidth().semantics {
                if (parsed.saleIdInvalid) error(invalidIdMessage)
            },
        )
        OutlinedTextField(
            value = operationInput,
            onValueChange = { operationInput = it.take(64) },
            enabled = enabled,
            singleLine = true,
            isError = parsed.operationIdInvalid,
            label = { Text(language.text(LocalText("Original operation ID (optional)", "معرف العملية الأصلية (اختياري)"))) },
            supportingText = {
                Text(if (parsed.operationIdInvalid) invalidIdMessage else language.text(LocalText(
                    "Optional original observation operation UUID.",
                    "معرف عملية الملاحظة الأصلية الاختياري (UUID).")))
            },
            modifier = Modifier.fillMaxWidth().semantics {
                if (parsed.operationIdInvalid) error(invalidIdMessage)
            },
        )
        PosPrimaryButton(
            text = language.text(LocalText("Look up original receipt", "البحث عن الإيصال الأصلي")),
            onClick = { parsed.selector?.let(onLookup) },
            enabled = enabled && parsed.selector != null,
            glyph = Glyph.SEARCH,
        )
    }
}

/** Areas are presentation grouping, never a replacement for the service's per-action policy. */
internal fun localWorkflows(area: AppArea, workspaceMode: LocalSessionWorkspaceMode = LocalSessionWorkspaceMode.POLICY_FILTERED): List<LocalWorkflow> =
    if (workspaceMode == LocalSessionWorkspaceMode.SUPPLIER_ONLY || workspaceMode.invoiceUiAction() != null) {
        if (area == AppArea.PURCHASING) listOf(LocalWorkflow.PURCHASING) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.WAREHOUSE_ONLY) {
        if (area == AppArea.SETUP) listOf(LocalWorkflow.SETUP) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.REPORTS_ONLY) {
        if (area == AppArea.REPORTS) listOf(LocalWorkflow.REPORTS) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY) {
        if (area == AppArea.STOCK) listOf(LocalWorkflow.INVENTORY) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.KITCHEN_ONLY) {
        if (area == AppArea.ORDERS) listOf(LocalWorkflow.KITCHEN) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY ||
        workspaceMode == LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY ||
        workspaceMode == LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY) {
        if (area == AppArea.ORDERS) listOf(LocalWorkflow.FOOD) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY) {
        when (area) {
            AppArea.CASHIER -> listOf(LocalWorkflow.CHECKOUT)
            AppArea.ORDERS -> listOf(LocalWorkflow.ORDERS, LocalWorkflow.RETURNS)
            else -> emptyList()
        }
    } else if (workspaceMode == LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY ||
        workspaceMode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY) {
        when (area) {
            AppArea.CASHIER -> listOf(LocalWorkflow.CHECKOUT)
            AppArea.ORDERS -> listOf(LocalWorkflow.ORDERS)
            else -> emptyList()
        }
    } else when (area) {
    AppArea.CASHIER -> listOf(LocalWorkflow.CHECKOUT)
    AppArea.ORDERS -> listOf(LocalWorkflow.ORDERS, LocalWorkflow.RETURNS, LocalWorkflow.FOOD, LocalWorkflow.KITCHEN, LocalWorkflow.FULFILLMENT, LocalWorkflow.EXCEPTIONS)
    AppArea.DRAWER -> listOf(LocalWorkflow.CASH)
    AppArea.STOCK -> listOf(LocalWorkflow.INVENTORY, LocalWorkflow.RECEIVING)
    AppArea.CATALOG -> listOf(LocalWorkflow.CATALOG)
    AppArea.PURCHASING -> listOf(LocalWorkflow.PURCHASING, LocalWorkflow.RECEIVING)
    AppArea.REPORTS -> listOf(LocalWorkflow.REPORTS)
    AppArea.PEOPLE -> listOf(LocalWorkflow.PEOPLE)
    AppArea.DEVICES -> listOf(LocalWorkflow.DEVICES)
    else -> listOf(LocalWorkflow.SETUP)
}

@Composable
internal fun localProblem(problem: LocalServiceProblem): String = when (problem) {
    LocalServiceProblem.NOT_CONFIGURED -> copy(Copy.LOCAL_NOT_CONFIGURED)
    LocalServiceProblem.NOT_IMPLEMENTED -> copy(Copy.LOCAL_NOT_IMPLEMENTED)
    LocalServiceProblem.DENIED -> copy(Copy.LOCAL_DENIED)
    LocalServiceProblem.SESSION_ENDED -> copy(Copy.LOCAL_SESSION_ENDED)
    LocalServiceProblem.UNAVAILABLE -> copy(Copy.LOCAL_UNAVAILABLE)
    LocalServiceProblem.STORAGE_UNCERTAIN -> copy(Copy.LOCAL_STORAGE_UNCERTAIN)
    LocalServiceProblem.INVALID_INPUT -> copy(Copy.LOCAL_INVALID_INPUT)
    LocalServiceProblem.RETRY_LATER -> copy(Copy.LOCAL_RETRY_LATER)
    LocalServiceProblem.RETURN_CAPACITY_REQUIRED -> LocalAppLanguage.current.text(LocalText(
        "The complete return record does not fit this read. No claim, entitlement or refund was shown as absent or zero.",
        "لا يتسع هذا الفحص لسجل المرتجع الكامل. لم تُعرض المطالبة أو الاستحقاق أو المبالغ المستردة كغائبة أو صفرية."))
    LocalServiceProblem.RETURN_RESTART_REQUIRED -> LocalAppLanguage.current.text(LocalText(
        "The return history or entitlement changed. Refresh from the first page; no different revisions were combined.",
        "تغير سجل المرتجع أو الاستحقاق. حدّث القراءة من الصفحة الأولى؛ لم تُدمج مراجعات مختلفة."))
    LocalServiceProblem.PURCHASING_CAPACITY_REQUIRED -> LocalAppLanguage.current.text(LocalText(
        "The complete purchasing history does not fit this read. Nothing was shown as empty, zero or matched. A bounded history/paging extension is required.",
        "لا يتسع هذا الفحص لسجل الشراء الكامل. لم تُعرض البيانات كفارغة أو صفرية أو مطابقة. يلزم دعم قراءة السجل على أجزاء محدودة."))
    LocalServiceProblem.PURCHASING_MATCH_SOURCE_UNAVAILABLE -> LocalAppLanguage.current.text(LocalText(
        "The invoice match source is unavailable. Retry the saved request when the source is available.",
        "مصدر مطابقة الفاتورة غير متاح. أعد محاولة الطلب المحفوظ عند توفر المصدر."))
    LocalServiceProblem.FOOD_TARGET_UNAVAILABLE, LocalServiceProblem.FOOD_CAPACITY_REQUIRED,
    LocalServiceProblem.FOOD_NOT_PRECOLLECTION, LocalServiceProblem.FOOD_PAYMENT_UNRESOLVED -> LocalAppLanguage.current.text(foodUnavailableText(checkNotNull(foodUnavailableReason(problem))))
    LocalServiceProblem.REPORT_RESTART_REQUIRED -> LocalAppLanguage.current.text(LocalText(
        "The branch read revision changed. This page was discarded; restart from the first page. No pages were combined.",
        "تغيرت مراجعة قراءة الفرع. أُهملت هذه الصفحة؛ ابدأ من الصفحة الأولى. لم تُدمج الصفحات."))
    LocalServiceProblem.CASH_RESTART_REQUIRED -> LocalAppLanguage.current.text(LocalText(
        "The cash-session revision changed. Refresh from the first page before continuing; no count or revision was guessed or combined.",
        "تغيرت مراجعة الجلسة النقدية. حدّث القراءة من الصفحة الأولى قبل المتابعة؛ لم يُفترض أو يُدمج عد أو مراجعة."))
    LocalServiceProblem.READ_RESTART_REQUIRED -> LocalAppLanguage.current.text(LocalText(
        "The shared data changed. The view is restarting from its first page.",
        "تغيرت البيانات المشتركة. يُعاد فتح العرض من صفحته الأولى."))
    LocalServiceProblem.READ_CAPACITY_REQUIRED -> LocalAppLanguage.current.text(LocalText(
        "The complete view exceeds the supported read capacity. Narrow the selection; no partial view was accepted.",
        "يتجاوز العرض الكامل سعة القراءة المدعومة. حدد اختيارًا أضيق؛ لم يُقبل عرض جزئي."))
}

@Composable
private fun workflowTitle(workflow: LocalWorkflow): String = when (workflow) {
    LocalWorkflow.CHECKOUT -> copy(Copy.CASHIER)
    LocalWorkflow.ORDERS -> copy(Copy.ORDERS)
    LocalWorkflow.CASH -> copy(Copy.DRAWER)
    LocalWorkflow.CATALOG -> copy(Copy.CATALOG)
    LocalWorkflow.RECEIVING -> copy(Copy.RECEIVING)
    LocalWorkflow.INVENTORY -> copy(Copy.STOCK)
    LocalWorkflow.PURCHASING -> copy(Copy.PURCHASING)
    LocalWorkflow.KITCHEN -> copy(Copy.KITCHEN_WORKFLOW)
    LocalWorkflow.FULFILLMENT -> copy(Copy.FULFILLMENT)
    LocalWorkflow.EXCEPTIONS -> copy(Copy.EXCEPTIONS)
    LocalWorkflow.REPORTS -> copy(Copy.REPORTS)
    LocalWorkflow.PEOPLE -> copy(Copy.PEOPLE)
    LocalWorkflow.DEVICES -> copy(Copy.DEVICES)
    LocalWorkflow.SETUP -> copy(Copy.SETUP)
    LocalWorkflow.FOOD -> foodCopy(FoodCopy.TITLE)
    LocalWorkflow.RETURNS -> LocalAppLanguage.current.text(LocalText("Returns & refunds", "المرتجعات والاسترداد"))
}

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
                Notice(LocalAppLanguage.current.text(LocalText(
                    "This reports-only connection cannot continue an unrelated retained selection or operation. Review it through its compatible original workflow; its evidence has not been replaced or acknowledged.",
                    "لا يمكن لاتصال التقارير فقط متابعة اختيار أو عملية محفوظة غير مرتبطة بالتقارير. راجعها عبر مسارها الأصلي المتوافق؛ لم يُستبدل دليلها أو يُؤكد استلام نتيجتها.")), caution = true)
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
    val companyHasDraft = companyCatalogDraft || model.companyCatalogDrafts.hasDraft
    val foodHasDraft = foodConfigurationDraft || model.foodConfigurationDrafts.hasDraft
    val returnRightsHasDraft = returnRightsDraft || model.returnRightsDrafts.hasDraft
    val pricePolicyHasDraft = pricePolicyDraft || model.pricePolicyDrafts.hasDraft
    val catalogReleaseHasDraft = catalogReleaseDraft || model.catalogReleaseDrafts.hasDraft
    val companyCatalogBusy = companyHasDraft || companyCatalogWorking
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
            controller.companyCatalogGuard(companyHasDraft, companyCatalogWorking)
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
            Notice(LocalAppLanguage.current.text(if (invoiceMatchingOnly) LocalText(
                "This matching-only connection cannot continue the retained selection, draft or other original work. Review it through its compatible original workflow. Its original identity and evidence remain retained; nothing was submitted or acknowledged here.",
                "لا يمكن لاتصال المطابقة فقط متابعة الاختيار أو المسودة المحفوظة أو العمل الأصلي الآخر. راجعه عبر مساره الأصلي المتوافق. تبقى هويته وأدلته الأصلية محفوظة؛ ولم يُرسل شيء أو يُؤكد استلام نتيجة هنا.") else LocalText(
                "This capture-only connection cannot continue the retained selection, draft or other original work. Review it through its compatible original workflow. Its original identity and evidence remain retained; nothing was submitted or acknowledged here.",
                "لا يمكن لاتصال الحفظ فقط متابعة الاختيار أو المسودة المحفوظة أو العمل الأصلي الآخر. راجعه عبر مساره الأصلي المتوافق. تبقى هويته وأدلته الأصلية محفوظة؛ ولم يُرسل شيء أو يُؤكد استلام نتيجة هنا.")), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (foodTableAssignmentsOnly && !controller.foodTableAssignmentWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(LocalAppLanguage.current.text(LocalText(
                "Review this retained selection or request through its compatible original workflow. This table-assignment connection cannot continue it. Its original evidence remains retained.",
                "راجع هذا الاختيار أو الطلب المحفوظ عبر مساره الأصلي المتوافق. لا يمكن لاتصال تعيين الطاولات هذا متابعته. يبقى دليله الأصلي محفوظًا.")), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (foodChecksOnly && !controller.foodCheckWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(LocalAppLanguage.current.text(LocalText(
                "Review this retained selection or request through its compatible original workflow. This food-check connection cannot continue it. Its original evidence remains retained.",
                "راجع هذا الاختيار أو الطلب المحفوظ عبر مساره الأصلي المتوافق. لا يمكن لاتصال طلبات الطعام هذا متابعته. يبقى دليله الأصلي محفوظًا.")), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (foodCashFinancialOnly && !controller.foodCashFinancialWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(LocalAppLanguage.current.text(LocalText(
                "This financial-only connection cannot continue the retained selection, physical action or incompatible original request. Review it through its compatible original workflow. Its original identity and evidence remain retained; nothing was submitted or acknowledged here.",
                "لا يمكن لاتصال الإجراءات المالية فقط متابعة الاختيار المحفوظ أو الإجراء الفعلي أو الطلب الأصلي غير المتوافق. راجعه عبر مساره الأصلي المتوافق. تبقى هويته وأدلته الأصلية محفوظة؛ ولم يُرسل شيء أو يُؤكد استلام نتيجة هنا.")), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (paymentCorrectionsOnly && !controller.paymentCorrectionWorkspaceCompatible()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notice(LocalAppLanguage.current.text(LocalText(
                "Review this retained selection or request through its compatible original workflow. This historical payment correction connection cannot continue it. Its original evidence remains retained.",
                "راجع هذا الاختيار أو الطلب المحفوظ عبر مساره الأصلي المتوافق. لا يمكن لاتصال تصحيح تصنيف المدفوعات التاريخية هذا متابعته. يبقى دليله الأصلي محفوظًا.")), caution = true)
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
            Notice(LocalAppLanguage.current.text(LocalText(
                "Review this retained selection or request through its compatible original workflow. This kitchen connection cannot continue it. Its original evidence remains retained.",
                "راجع هذا الاختيار أو الطلب المحفوظ عبر مساره الأصلي المتوافق. لا يمكن لاتصال المطبخ هذا متابعته. يبقى دليله الأصلي محفوظًا.")), caution = true)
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
            Notice(LocalAppLanguage.current.text(LocalText(
                "The retained selection or draft is outside this supplier-only connection. It cannot be continued here; its evidence has not been replaced or acknowledged. Use a compatible original workflow to review it.",
                "الاختيار أو المسودة المحفوظة خارج نطاق اتصال الموردين فقط. لا يمكن متابعتها هنا؛ لم يُستبدل دليلها أو يُؤكد استلام نتيجتها. استخدم المسار الأصلي المتوافق لمراجعتها.")), caution = true)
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
            Notice(LocalAppLanguage.current.text(LocalText(
                "Review this retained selection or draft through its compatible original workflow. This warehouse connection cannot continue it. Its original evidence remains retained.",
                "راجع هذا الاختيار أو المسودة المحفوظة عبر مسارها الأصلي المتوافق. لا يمكن لاتصال المخازن هذا متابعتها. يبقى دليلها الأصلي محفوظًا.")), caution = true)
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
            Notice(LocalAppLanguage.current.text(LocalText(
                "Review this retained selection or request through its compatible original workflow. This stock-transfer connection cannot continue it. Its original evidence remains retained.",
                "راجع هذا الاختيار أو الطلب المحفوظ عبر مساره الأصلي المتوافق. لا يمكن لاتصال نقل المخزون هذا متابعته. يبقى دليله الأصلي محفوظًا.")), caution = true)
            LocalSessionAccessScreen(runtime, token)
        }
        return
    }
    if (area == AppArea.REPORTS) {
        if (state.workflow == LocalWorkflow.REPORTS) LocalBranchReportScreen(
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
            cancelExport = { controller.cancelBranchReportExport(token) })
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
    val showCompanyCatalogCard = showCatalogPublicationCards && (companyCatalogBusy || catalogStep == CatalogPublicationStep.PRODUCT_SKU || catalogStep == CatalogPublicationStep.ALL)
    val showFoodConfigCard = showCatalogPublicationCards && (foodConfigurationBusy || catalogStep == CatalogPublicationStep.FOOD_CONFIG || catalogStep == CatalogPublicationStep.ALL)
    val showReturnRightsCard = showCatalogPublicationCards && (returnRightsBusy || catalogStep == CatalogPublicationStep.RETURN_RIGHTS || catalogStep == CatalogPublicationStep.ALL)
    val showPricePolicyCard = showCatalogPublicationCards && (pricePolicyBusy || catalogStep == CatalogPublicationStep.PRICE_POLICY || catalogStep == CatalogPublicationStep.ALL)
    val showCatalogReleaseCard = showCatalogPublicationCards && (catalogReleaseBusy || catalogStep == CatalogPublicationStep.CATALOG_RELEASE || catalogStep == CatalogPublicationStep.ALL)
    val showSerialRegistrationCard = showCatalogPublicationCards && (serialRegistrationBusy || catalogStep == CatalogPublicationStep.SERIAL_REGISTRATION || catalogStep == CatalogPublicationStep.ALL)
    val visibleCatalogCardsCount = (if (showCatalogPublicationCards) 1 else 0) +
        listOf(showCompanyCatalogCard, showFoodConfigCard, showReturnRightsCard, showPricePolicyCard, showCatalogReleaseCard, showSerialRegistrationCard).count { it }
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
                        workflowScanBanner = language.text(LocalText(
                            "Scale weight label decoded: PLU ${decoded.itemCode} · $kgText kg (${decoded.weightGrams} g)",
                            "تمت قراءة ملصق وزن الميزان: رمز الصنف \u2066${decoded.itemCode}\u2069 · \u2066$kgText kg\u2069",
                        )) to false
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                        workflowScanBanner = language.text(LocalText(
                            "Scale price label decoded: PLU ${decoded.itemCode} · minor units ${decoded.priceMinor}",
                            "تمت قراءة ملصق سعر الميزان: رمز الصنف \u2066${decoded.itemCode}\u2069 · \u2066${decoded.priceMinor}\u2069",
                        )) to false
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.Rejected -> {
                        workflowScanBanner = language.text(LocalText(
                            "Barcode / scale label rejected (${decoded.code}): ${decoded.detail}",
                            "تم رفض الباركود أو ملصق الميزان (\u2066${decoded.code}\u2069): ${decoded.detail}",
                        )) to true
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
        state.recoveryRequired ||
        state.pendingProblem != null ||
        state.originalLookupProblem != null ||
        state.operation != null
    val savedOperationsBody: @Composable ColumnScope.() -> Unit = {
        if (state.recoveryRequired) Notice(copy(Copy.RECOVERY_BLOCKS_NEW), caution = true)
        state.pendingProblem?.let { Notice(localProblem(it), caution = true) }
        if (invoiceOnly && state.pendingProblem != null) Notice(language.text(LocalText(
            "Saved-history availability is unresolved. Other original work must be recovered through its compatible workflow; this profile does not discard it or report an empty successful scan.",
            "توفر السجل المحفوظ غير محسوم. يجب استرداد العمل الأصلي الآخر عبر مساره المتوافق؛ ولا يتجاهله هذا النمط أو يعرض فحصًا ناجحًا فارغًا.")), caution = true)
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
            label = { Text(language.text(LocalText("Original operation ID", "معرّف العملية الأصلية"))) },
            enabled = !localBusy, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { controller.lookupOriginal(token) },
            enabled = !localBusy && state.canLookupOriginal,
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(language.text(LocalText("Look up original result", "استرجاع النتيجة الأصلية")))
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
        val compact = maxWidth < 520.dp
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = if (compact) 16.dp else 20.dp, vertical = if (compact) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeading(when {
                        invoiceMatchingOnly -> language.text(LocalText("Captured invoice matching and payable recognition", "مطابقة الفاتورة المحفوظة وإثبات المستحق"))
                        invoiceCaptureOnly -> language.text(LocalText("Supplier invoice claim capture", "حفظ مطالبة فاتورة المورد"))
                        supplierOnly -> language.text(LocalText("Suppliers", "الموردون"))
                        warehouseOnly -> language.text(LocalText("Warehouses", "المخازن"))
                        stockTransfersOnly -> language.text(LocalText("Same-branch stock transfers", "نقل المخزون داخل الفرع"))
                        paymentCorrectionsOnly -> language.text(LocalText("Historical payment classification", "تصنيف المدفوعات التاريخية"))
                        foodCashFinancialOnly -> language.text(LocalText("Food collection accounting and original recovery", "محاسبة تحصيل الطعام واسترداد النتائج الأصلية"))
                        foodTableAssignmentsOnly -> language.text(LocalText("Managed table assignment", "تعيين الطاولة المُدارة"))
                        else -> workflowTitle(state.workflow)
                    }, if (paymentCorrectionsOnly) language.text(LocalText(
                        "Look up the original sale, select its payment and review linked historical classifications.",
                        "ابحث عن البيع الأصلي واختر دفعه وراجع التصنيفات التاريخية المرتبطة.")) else null)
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
                            Text(language.text(LocalText("Back to fast register", "العودة إلى الكاشير السريع")))
                        }
                    }
                    if (area == AppArea.SETUP && !warehouseOnly) OutlinedButton(
                        onClick = { runtime.navigate(NavigationAction.Push(AppRoute.SetupClosure), token) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(language.text(LocalText(
                            "Installed setup acknowledgement, checkpoints and go-live",
                            "تأكيد الإعداد المثبت ونقاط التحقق وبدء العمل")))
                    }
                    if (paymentCorrectionsOnly) Notice(language.text(LocalText(
                        "Enter payment-correction:SALE_UUID, then select the original payment to review its history. The correction records a historical classification with exact original identifiers, amount, reason and evidence. Save and submit separately, then recover and acknowledge the original result. Current Master permission is required for every read and operation.",
                        "أدخل payment-correction:SALE_UUID ثم اختر الدفع الأصلي لمراجعة سجله. يسجل التصحيح تصنيفًا تاريخيًا بالمعرفات والمبلغ والسبب والإثبات الأصلية الدقيقة. احفظ وأرسل في خطوتين منفصلتين ثم استرد النتيجة الأصلية وأكد استلامها. تتطلب كل قراءة وعملية إذنًا حاليًا من الجهاز الرئيسي.")))
                    if (supplierOnly) Notice(language.text(LocalText(
                        "Supplier directory only. Each page is a fresh current read; changes, original recovery and acknowledgement require their own current Master authorization. Other purchasing and physical workflows are unavailable on this connection.",
                        "دليل الموردين فقط. كل صفحة قراءة حالية جديدة؛ ويتطلب التعديل واستعادة العملية الأصلية وتأكيد استلام النتيجة إذنًا ساريًا خاصًا من الجهاز الرئيسي. لا تتوفر مسارات الشراء الأخرى أو الإجراءات الفعلية على هذا الاتصال.")))
                    if (invoiceCaptureOnly) Notice(language.text(LocalText(
                        "Capture the supplier's actual goods, amounts and literal references. An existing purchase order is optional context. Review and save, then submit separately; recover and acknowledge the same original result. Captured claims remain unmatched and unapproved and create no receipt, stock, recognized payable or payment. Reads, costs, capture and recovery each require current Master permission. Other purchasing, configuration and physical workflows are unavailable on this connection.",
                        "احفظ بضاعة المورد ومبالغه ومراجعه النصية الفعلية. أمر الشراء الموجود سياق اختياري. راجع واحفظ ثم أرسل في خطوة منفصلة؛ واستعد النتيجة الأصلية نفسها وأكد استلامها. تبقى المطالبة غير مطابقة وغير معتمدة ولا تنشئ استلامًا أو مخزونًا أو مستحقًا معترفًا به أو دفعًا. تتطلب القراءة والتكلفة والحفظ والاسترداد إذنًا حاليًا من الجهاز الرئيسي لكل منها. لا تتوفر مسارات الشراء الأخرى أو الإعداد أو الإجراءات الفعلية على هذا الاتصال.")))
                    if (invoiceMatchingOnly) Notice(language.text(LocalText(
                        "Select a captured invoice and the exact accepted goods from its approved purchase order and receipt. Review and save the original request, then submit separately; recover and acknowledge the same original result. Matching authority is checked against the full original supplier claim, not only this slice. Reads, costs, matching and recovery each need current Master permission. This does not alter the original claim, approve discrepancies, move stock or pay the supplier. Capture, legacy matching, credit, settlement, configuration and physical workflows are unavailable on this connection.",
                        "اختر فاتورة محفوظة والبضاعة المقبولة الدقيقة من أمر شرائها المعتمد والاستلام. راجع الطلب الأصلي واحفظه ثم أرسله في خطوة منفصلة؛ واستعد نتيجته الأصلية نفسها وأكد استلامها. تُفحص صلاحية المطابقة مقابل مطالبة المورد الأصلية كاملة، لا هذا الجزء فقط. تتطلب القراءة والتكلفة والمطابقة والاسترداد إذنًا حاليًا من الجهاز الرئيسي لكل منها. لا يغير ذلك المطالبة الأصلية ولا يعتمد فروقًا ولا ينقل مخزونًا ولا يدفع للمورد. لا يتوفر على هذا الاتصال الحفظ أو المطابقة القديمة أو إشعارات الدائن أو التسوية أو الإعداد أو الإجراءات الفعلية.")))
                    if (warehouseOnly) Notice(language.text(LocalText(
                        "Browse the warehouse directory, create a warehouse or rename the selected warehouse. Each page and operation requires current Master permission. Recover and acknowledge the saved original result before starting another change. Warehouse retirement requires a separate procedure.",
                        "تصفح دليل المخازن وأنشئ مخزنًا أو أعد تسمية المخزن المختار. تتطلب كل صفحة وعملية إذنًا ساريًا من الجهاز الرئيسي. استعد النتيجة الأصلية المحفوظة وأكد استلامها قبل بدء تعديل آخر. يتطلب إيقاف المخزن إجراءً منفصلًا.")))
                    if (stockTransfersOnly) Notice(language.text(LocalText(
                        "Select an item, then its exact position and an active destination warehouse. Review quantity and reason before saving the immutable transfer. Recover and acknowledge its original result before starting another transfer. Costs and value history require separate permission.",
                        "اختر صنفًا ثم موضعه الدقيق ومخزنًا وجهة نشطًا. راجع الكمية والسبب قبل حفظ طلب النقل غير القابل للتعديل. استعد نتيجته الأصلية وأكد استلامها قبل بدء نقل آخر. تتطلب التكاليف وتاريخ القيمة صلاحية منفصلة.")))
                    if (kitchenOnly) Notice(language.text(LocalText(
                        "Choose your station and a task. Review Start or Ready, then separately Stage and Submit the original request. Recover and acknowledge its original result before starting another operation. Station discovery and task access require separate current Master permissions.",
                        "اختر محطتك ومهمة. راجع بدء التحضير أو الجاهزية، ثم احفظ الطلب الأصلي وأرسله في خطوتين منفصلتين. استعد نتيجته الأصلية وأكد استلامها قبل بدء عملية أخرى. يتطلب اكتشاف المحطات والوصول إلى المهام صلاحيات حالية مستقلة من الجهاز الرئيسي.")))
                    if (foodChecksOnly) Notice(language.text(LocalText(
                        "Browse your own checks, open an empty unpaid draft and add quoted menu selections to the selected check. Review and save before a separate submission; recover and acknowledge the saved original result. Draft/Add can remain available when kitchen sending is unavailable, subject to current Master permission and source checks. Saving does not reserve or issue stock, start kitchen work or take payment.",
                        "تصفح طلباتك وافتح مسودة فارغة غير مدفوعة وأضف اختيارات القائمة بعرض سعر إلى الطلب المختار. راجع الطلب واحفظه قبل إرساله في خطوة منفصلة، ثم استعد نتيجته الأصلية المحفوظة وأكد استلامها. قد تتاح المسودة والإضافة عند تعذر الإرسال للمطبخ، وفقًا للإذن الحالي وفحص المصادر من الجهاز الرئيسي. لا يحجز الحفظ مخزونًا أو يصرفه ولا يبدأ عمل المطبخ أو يستلم مدفوعات.")))
                    if (foodCashFinancialOnly) Notice(language.text(LocalText(
                        "Use an explicitly selected new financial connection to begin a collection, apply an already retained native payment original, or finalize exact paid coverage. Review and save before separate Submit; recover and acknowledge the same original result. Current Master order, stock discovery, payment-original, monetary and receipt permissions remain independent. This does not upgrade a FOOD_CHECKS connection or provide a fresh physical cash instruction.",
                        "استخدم اتصالًا ماليًا جديدًا مختارًا صراحةً لبدء تحصيل أو تطبيق واقعة دفع أصلية محفوظة بالفعل من المصدر الأصلي أو إتمام التغطية المدفوعة الدقيقة. راجع واحفظ قبل الإرسال المنفصل، ثم استعد النتيجة الأصلية نفسها وأكد استلامها. تبقى صلاحيات الطلب واكتشاف المخزون وواقعة الدفع الأصلية والإجراءات المالية والإيصال الحالية من الجهاز الرئيسي مستقلة. لا يرقي هذا اتصال FOOD_CHECKS ولا يوفر تعليمات لتحصيل نقدي فعلي جديد.")))
                    if (foodTableAssignmentsOnly) Notice(language.text(LocalText(
                        "Read your own check and its current managed table assignment, then choose an active destination. Review and save the exact assignment before submitting separately. Recover and acknowledge its original result before starting another change. Check reads, directory reads, assignment and recovery each require current Master permission.",
                        "اقرأ طلبك وتعيين طاولته المُدارة الحالي، ثم اختر وجهة مفعّلة. راجع التعيين الدقيق واحفظه قبل الإرسال في خطوة منفصلة. استعد نتيجته الأصلية وأكد استلامها قبل بدء تعديل آخر. تتطلب قراءة الطلب والدليل والتعيين والاسترداد صلاحيات حالية من الجهاز الرئيسي لكل منها.")))
                    if (state.attachmentReviewRequired) {
                        Notice(language.text(if (state.workflow == LocalWorkflow.PURCHASING && state.purchasingQuery.section == LocalPurchasingSection.DOCUMENTS) LocalText(
                            "Session renewed. Private unsaved document form and file data were cleared. Durable saved sources remain with the original actor. Reload current access, then explicitly resume the same saved source; no transfer was started automatically.",
                            "جُددت الجلسة ومُسحت بيانات النموذج والملف الخاصة غير المحفوظة. تبقى المصادر المحفوظة بشكل دائم مع الموظف الأصلي. أعد قراءة الصلاحيات الحالية ثم استأنف المصدر المحفوظ نفسه صراحةً؛ لم يبدأ أي نقل تلقائيًا.") else LocalText(
                            "Session renewed. Your draft and original request IDs were kept, but old instructions and read results were retired. Reload current access, review the draft, then explicitly continue the SAME saved request. Nothing was submitted automatically.",
                            "جُددت الجلسة وحُفظت المسودة ومعرفات الطلبات الأصلية، لكن انتهت التعليمات ونتائج القراءة القديمة. أعد قراءة الصلاحيات الحالية وراجع المسودة، ثم تابع الطلب المحفوظ نفسه صراحةً. لم يُرسل أي طلب تلقائيًا.")), caution = true)
                        OutlinedButton(onClick = { controller.reviewAttachment(token) }, enabled = !state.working,
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(language.text(LocalText("Reload current access and saved requests", "إعادة قراءة الصلاحيات الحالية والطلبات المحفوظة")))
                        }
                        state.formInput?.let { input ->
                            if (state.readProblem == LocalServiceProblem.INVALID_INPUT) Notice(language.text(LocalText(
                                "The current form or its source rows cannot be safely rebound. Your editable unsaved input and original line IDs were kept separately; old read-only values will not be reused. Reload compatible current data, or explicitly discard this input.",
                                "لا يمكن ربط النموذج الحالي أو أسطر مصادره بأمان. حُفظت المدخلات القابلة للتحرير ومعرفات الأسطر الأصلية منفصلةً؛ ولن تُستخدم القيم القديمة للقراءة فقط. أعد قراءة بيانات حالية متوافقة، أو احذف هذه المدخلات صراحةً.")), caution = true)
                            OutlinedButton(onClick = {
                                if (input.dirty) discardForm = true else controller.discardForm(token)
                            }, enabled = !state.working && state.operationId == null, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                                Text(language.text(LocalText("Discard unsaved input", "حذف المدخلات غير المحفوظة")))
                            }
                        }
                    }
                    if (workflows.size > 1) {
                        if (compact) {
                            val activeCompactBadge = if (state.workflow == LocalWorkflow.ORDERS &&
                                runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED
                            ) {
                                language.text(when {
                                    state.search.startsWith("handoff:") -> LocalText("Incoming handoff", "تسليم وارد")
                                    state.search.startsWith("manager:") -> LocalText("Manager review", "مراجعة المدير")
                                    state.search.startsWith("reassign:") -> LocalText("Reassign order", "إعادة إسناد طلب")
                                    state.search.startsWith("payment-correction:") -> LocalText("Payment correction", "تصحيح الدفع")
                                    state.search.startsWith("customer-receipt:") -> LocalText("Goods receipt", "استلام البضاعة")
                                    else -> LocalText("My open orders", "طلباتي المفتوحة")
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
                                    label = language.text(LocalText("More filters & sections", "الأقسام والفلاتر")),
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
                                        LocalReturnSection.CASES -> LocalText("My returns", "مرتجعاتي")
                                        LocalReturnSection.RECEIPTS -> if (customerReceiptsOnly)
                                            LocalText("Original goods-receipt observations", "ملاحظات استلام البضاعة الأصلية")
                                        else LocalText("Find receipt", "البحث عن إيصال")
                                    }),
                                )
                            }
                        }
                        Text(language.text(if (customerReceiptsOnly)
                            LocalText("Inspect original counter receipt records by paid sale ID below. Read-only evidence; eligibility is verified before any refund is issued.",
                                "اعرض سجلات استلام البضاعة الأصلية بمعرف البيع المدفوع أدناه. دليل للقراءة فقط؛ يتم التحقق من الأهلية قبل صرف أي مبلغ مسترد.")
                        else if (state.returnQuery.section == LocalReturnSection.RECEIPTS)
                            LocalText("Enter the original sale ID below to review receipt details. Eligibility is verified before any refund is issued.",
                                "أدخل معرف البيع الأصلي أدناه لمراجعة تفاصيل الإيصال. يتم التحقق من الأهلية قبل صرف أي مبلغ مسترد.")
                        else LocalText("Eligibility is verified before any refund is issued.",
                            "يتم التحقق من الأهلية قبل صرف أي مبلغ مسترد.")),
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
                                LocalPurchasingSection.SUPPLIERS -> LocalText("Suppliers", "الموردون")
                                LocalPurchasingSection.RECEIVING_ALLOWANCES -> LocalText("Allowances", "سماح الاستلام")
                                LocalPurchasingSection.REQUISITIONS -> LocalText("Requisitions", "طلبات الشراء")
                                LocalPurchasingSection.ORDERS -> if (invoiceCaptureOnly)
                                    LocalText("Existing PO context", "سياق أمر شراء موجود")
                                else if (invoiceMatchingOnly) LocalText("Purchase orders (read only)", "أوامر الشراء (قراءة فقط)")
                                else LocalText("Purchase orders", "أوامر الشراء")
                                LocalPurchasingSection.INVOICES -> LocalText("Supplier invoices", "فواتير الموردين")
                                LocalPurchasingSection.PAYABLES -> LocalText("Payables", "المستحقات")
                                LocalPurchasingSection.NON_CASH_SETTLEMENTS -> LocalText("Bank & cheques", "شيكات وتحويلات")
                                LocalPurchasingSection.ADVANCES -> LocalText("Advances", "الدفعات المقدمة")
                                LocalPurchasingSection.OPENING_OBLIGATIONS -> LocalText("Opening debt", "ديون افتتاحية")
                                LocalPurchasingSection.SUPPLIER_RETURNS -> LocalText("Supplier returns", "مرتجعات الموردين")
                                LocalPurchasingSection.DOCUMENTS -> LocalText("Original supplier documents", "مستندات المورد الأصلية")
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
                                        language.text(LocalText("Fewer purchasing", "أدوات أقل"))
                                    } else {
                                        language.text(LocalText(
                                            "More purchasing ($remainingCount)",
                                            "أدوات مشتريات أخرى (${language.digits(remainingCount.toString())})",
                                        ))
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
                                        language.text(LocalText("Display filter", "خيار العرض")),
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
                                        label = language.text(LocalText("Include costs", "عرض التكلفة")),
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
                                "" to LocalText("All exceptions", "جميع الاستثناءات"),
                                "cash" to LocalText("Cash & variances", "النقدية والفروقات"),
                                "payments" to LocalText("Payments & refunds", "المدفوعات والمرتجعات"),
                                "orders" to LocalText("Orders & claims", "الطلبات والمطالبات"),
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
                        LocalWorkflow.CASH -> language.text(LocalText("Search drawers, shifts or sessions", "ابحث عن درج أو وردية أو جلسة"))
                        LocalWorkflow.RECEIVING -> language.text(LocalText("Search deliveries, suppliers or serials", "ابحث عن تسليم أو مورد أو رقم تسلسلي"))
                        LocalWorkflow.RETURNS -> language.text(LocalText("Search by receipt or return number", "ابحث برقم الإيصال أو الإرجاع"))
                        LocalWorkflow.INVENTORY -> language.text(LocalText("Search stock, SKU or warehouse", "ابحث عن مخزون أو صنف أو مخزن"))
                        LocalWorkflow.PURCHASING -> language.text(LocalText("Search suppliers, POs or invoices", "ابحث عن مورد أو أمر شراء أو فاتورة"))
                        LocalWorkflow.EXCEPTIONS -> language.text(LocalText("Search exceptions, variances or IDs", "ابحث عن استثناء أو فارق أو معرّف"))
                        else -> copy(Copy.LOCAL_SEARCH)
                    }
                    val searchPlaceholder = language.text(when (state.workflow) {
                        LocalWorkflow.ORDERS -> LocalText("Order number or customer", "رقم الطلب أو العميل")
                        LocalWorkflow.RETURNS -> LocalText("Receipt or return number", "رقم الإيصال أو الإرجاع")
                        LocalWorkflow.RECEIVING -> LocalText("Delivery or serial number", "رقم التسليم أو الرقم التسلسلي")
                        LocalWorkflow.PURCHASING -> LocalText("Supplier name or invoice", "اسم المورد أو الفاتورة")
                        LocalWorkflow.INVENTORY -> LocalText("Item name, barcode, or SKU", "اسم الصنف أو الباركود أو الرمز")
                        LocalWorkflow.CATALOG -> LocalText("Product name or barcode", "اسم المنتج أو الباركود")
                        LocalWorkflow.CASH -> LocalText("Shift or register ID", "معرف الوردية أو الصندوق")
                        LocalWorkflow.EXCEPTIONS -> LocalText("Exception ID, status, or amount", "معرف الاستثناء أو الحالة أو المبلغ")
                        LocalWorkflow.CHECKOUT -> LocalText("Product barcode or order number", "باركود المنتج أو رقم الطلب")
                        else -> LocalText("Search records", "بحث في السجلات")
                    })
                    val refreshText = copy(Copy.REFRESH)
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
                                Text(language.text(LocalText(
                                    "Select a captured invoice before matching its remaining goods. Purchase orders provide read-only context.",
                                    "اختر فاتورة محفوظة قبل مطابقة البضاعة المتبقية بها. توفر أوامر الشراء سياقًا للقراءة فقط.")))
                            }) else if (invoiceCaptureOnly) ({
                                Text(language.text(LocalText(
                                    "Browse invoices to capture without a selected PO, or select an existing purchase order as context.",
                                    "تصفح الفواتير للحفظ دون أمر شراء مختار، أو اختر أمر شراء موجودًا كسياق.")))
                            }) else if (customerReceiptsOnly) ({
                                Text(language.text(LocalText(
                                    "Enter customer-receipt:SALE_UUID or customer-receipt-event:SALE_UUID:ORIGINAL_OPERATION_UUID, then Refresh.",
                                    "أدخل customer-receipt:SALE_UUID أو customer-receipt-event:SALE_UUID:ORIGINAL_OPERATION_UUID ثم حدّث.")))
                            }) else if (paymentCorrectionsOnly) ({
                                Text(language.text(LocalText(
                                    "Enter payment-correction:SALE_UUID, then choose Refresh.",
                                    "أدخل payment-correction:SALE_UUID ثم اختر تحديث.")))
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
                        if (compact) {
                            OutlinedButton(
                                onClick = { controller.refresh(token) },
                                enabled = !localBusy && !state.formFrozen,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, InputOutline),
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier
                                    .size(48.dp)
                                    .semantics { contentDescription = refreshText },
                            ) {
                                PosIcon(
                                    Glyph.REFRESH,
                                    tint = if (!localBusy && !state.formFrozen) TextPrimary else Muted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { controller.refresh(token) },
                                enabled = !localBusy && !state.formFrozen,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                PosIcon(Glyph.REFRESH, tint = Muted, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(refreshText)
                            }
                            if (state.reference != null) {
                                OutlinedButton(
                                    onClick = { controller.selectRecord(null, token) },
                                    enabled = !localBusy && !state.formFrozen,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(if (paymentCorrectionsOnly) language.text(LocalText("Clear selection", "مسح الاختيار"))
                                        else if (state.managerOrderContext) language.text(LocalText("Clear target", "مسح الهدف"))
                                        else copy(Copy.ALL_RECORDS))
                                }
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
                            Text(if (paymentCorrectionsOnly) language.text(LocalText("Clear selection", "مسح الاختيار"))
                                else if (state.managerOrderContext) language.text(LocalText("Clear target", "مسح الهدف"))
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
                Notice(language.text(LocalText(
                    "Shared updates are ready. Your current form or operation will be kept until you finish it.",
                    "التحديثات المشتركة جاهزة. سيُحتفظ بالنموذج أو العملية الحالية حتى تنتهي منها.")), caution = true)
            }
            state.readProblem?.let { problem -> item {
                val foodReason = state.foodUnavailable
                Notice(if (state.workflow.usesFoodQueries && foodReason != null) language.text(foodUnavailableText(foodReason))
                    else localProblem(problem), caution = true)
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
                        Notice(if (read?.recorded == true) language.text(LocalText(
                            "The original outcome was recorded earlier. Read its details with current access. An unavailable read does not undo that outcome or repeat the operation.",
                            "سُجلت النتيجة الأصلية سابقًا. اقرأ تفاصيلها بالصلاحيات الحالية. تعذر القراءة لا يلغي تلك النتيجة ولا يكرر العملية."))
                        else copy(Copy.OPERATION_UNKNOWN), caution = true,
                            modifier = Modifier.semantics { liveRegion = if (read?.recorded == true) LiveRegionMode.Polite else LiveRegionMode.Assertive })
                        IdentifierText(copy(Copy.OPERATION_ID), result.operationId.value)
                        if (read != null && !read.recorded) Notice(language.text(LocalText(
                            "Read the original request with current access before continuing. Earlier details were cleared; no payment, refund or acknowledgement was repeated.",
                            "اقرأ الطلب الأصلي بالصلاحيات الحالية قبل المتابعة. مُسحت التفاصيل السابقة؛ ولم يتكرر دفع أو رد مبلغ أو إقرار.")), caution = true)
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
                        SectionHeading(language.text(LocalText("Count every allocation", "عدّ كل تخصيص")))
                        Text(language.text(LocalText("Unsaved counts stay only in this screen; leaving or locking clears them. Saved requests keep their original identity for recovery.",
                            "تبقى الكميات غير المحفوظة في هذه الشاشة فقط؛ تُمسح عند مغادرتها أو قفلها. تحتفظ الطلبات المحفوظة بهويتها الأصلية لاسترجاع نتيجتها.")), style = MaterialTheme.typography.bodySmall)
                        state.openingCountProgress?.let { progress ->
                            Text(language.text(LocalText(
                                "Counts reviewed: ${progress.totalAllocations - progress.unfinishedAllocations}/${progress.totalAllocations}; actual ZERO: ${progress.zeroAllocations}; positive physical slices: ${progress.positiveSlices}.",
                                "التخصيصات المعدودة المراجعة: ${progress.totalAllocations - progress.unfinishedAllocations}/${progress.totalAllocations}؛ الصفر الفعلي: ${progress.zeroAllocations}؛ الأجزاء الفعلية الموجبة: ${progress.positiveSlices}.")))
                            if (progress.positiveSlices > LocalOpeningAllocationPage.MAX_POSITIVE_LINES) Notice(language.text(LocalText(
                                "This count has more than 16 positive physical slices. Posting is unavailable and your draft is kept. Do not hide positive stock or use another receipt to complete this first entry. Larger receiving is still required.",
                                "يحتوي هذا العد على أكثر من 16 جزءًا فعليًا موجبًا. الترحيل غير متاح وتبقى مسودتك محفوظة هنا. لا تخف مخزونًا موجبًا ولا تستخدم إيصالًا آخر لإكمال هذا القيد الأول. يبقى الاستلام الأكبر مطلوبًا.")), caution = true)
                            else if (progress.unfinishedAllocations > 0) Text(language.text(LocalText(
                                "${progress.unfinishedAllocations} allocations still need all actual counts or an explicit ZERO count. A blank count or removed slice is not zero.",
                                "لا يزال ${progress.unfinishedAllocations} تخصيصًا يحتاج جميع كمياته الفعلية أو عدًا صفريًا صريحًا. العد الفارغ أو الجزء المحذوف ليس صفرًا.")))
                            else if (progress.positiveSlices == 0) Notice(language.text(LocalText(
                                "Every allocation was counted ZERO. There is no positive stock to post; no stock item is initialized. Your count review remains here.",
                                "عُدّت كل التخصيصات صفرًا. لا يوجد مخزون موجب لترحيله؛ لا تتم تهيئة سجل مخزون. تبقى مراجعة عدك هنا.")), caution = true)
                        }
                        openingCounts?.sourceProblem?.let { problem ->
                            Notice(localProblem(problem), caution = true)
                            Text(language.text(LocalText("Your counts are kept. Read the allocation page again before saving; unavailable information is not zero stock.",
                                "تبقى كمياتك المعدودة هنا. أعد قراءة صفحة التخصيص قبل الحفظ؛ المعلومات غير المتاحة ليست مخزونًا صفريًا.")))
                        }
                        Text(language.text(LocalText(
                            "Approved quantities and values below are ceilings, not actual counts. Count each allocation even if you need several pages. Later opening and bulk/resumable import remain unfinished.",
                            "الكميات والقيم المعتمدة أدناه حدود وليست عدًا فعليًا. عدّ كل تخصيص ولو احتجت عدة صفحات. يبقى الافتتاحي اللاحق والاستيراد الكبير القابل للاستئناف غير مكتملين.")))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { controller.readOpeningAllocations(token) }, enabled = !localBusy && !state.formFrozen,
                                modifier = Modifier.touchTarget()) { Text(language.text(LocalText("First allocation page / retry", "أول صفحة تخصيصات / إعادة القراءة"))) }
                            OutlinedButton(onClick = { controller.readOpeningAllocations(token, nextPage = true) },
                                enabled = !localBusy && !state.formFrozen && openingSource.nextCursor != null,
                                modifier = Modifier.touchTarget()) { Text(language.text(LocalText("Next allocations", "التخصيصات التالية"))) }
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
                                zero -> LocalText("Actual count: ZERO", "العد الفعلي: صفر")
                                hasSlices -> LocalText("Count entry started. Complete every actual physical slice and owned value below.", "بدأ إدخال العد. أكمل كل جزء فعلي وقيمته المملوكة أدناه.")
                                else -> LocalText("Actual count not entered yet", "لم يُدخل العد الفعلي بعد")
                            }), style = MaterialTheme.typography.bodySmall, color = Muted)
                            OutlinedButton(onClick = { controller.countOpeningAllocation(row.allocationId, token) },
                                enabled = editable && !hasSlices && group != null && form.lines.size < group.maximumLines,
                                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(language.text(LocalText("Count stock here", "عدّ المخزون هنا"))) }
                            ConfirmRow(language.text(LocalText("I physically counted ZERO stock for this allocation", "عددت فعليًا مخزون هذا التخصيص وكان صفرًا")),
                                zero, editable && !hasSlices) { controller.confirmOpeningZero(row.allocationId, it, token) }
                            if (hasSlices) Text(language.text(LocalText(
                                "Remove all its physical slices first if correcting this allocation to ZERO, then explicitly confirm the zero count. Removing them alone does not record zero.",
                                "إذا صححت هذا التخصيص إلى صفر، احذف جميع أجزائه أولًا ثم أكد العد الصفري صراحةً. حذفها وحده لا يسجل صفرًا.")), style = MaterialTheme.typography.bodySmall, color = Muted)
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
                                    shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text((if (openingSource != null) language.text(LocalText(
                                        "Remove physical slice", "حذف الجزء الفعلي")) else copy(Copy.REMOVE_LINE)) + " · " + number) }
                                if (group.allowDuplicateLines) OutlinedButton(onClick = { controller.duplicateLine(line.lineId, token) },
                                    enabled = !localBusy && !state.formFrozen && form.lines.size < group.maximumLines,
                                    shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text((if (openingSource != null) language.text(LocalText(
                                        "Add another physical slice", "إضافة جزء فعلي آخر")) else copy(Copy.DUPLICATE_LINE)) + " · " + number) }
                            }
                        }
                    }
                    if (openingSource != null && form.lines.isNotEmpty()) item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { controller.pageOpeningSlices(token, nextPage = false) },
                                enabled = !localBusy && !state.formFrozen && lineOffset != 0,
                                modifier = Modifier.touchTarget()) { Text(language.text(LocalText("First counted slices", "أول الأجزاء المعدودة"))) }
                            OutlinedButton(onClick = { controller.pageOpeningSlices(token, nextPage = true) },
                                enabled = !localBusy && !state.formFrozen && lineOffset + visibleLines.size < form.lines.size,
                                modifier = Modifier.touchTarget()) { Text(language.text(LocalText("Next counted slices", "الأجزاء المعدودة التالية"))) }
                        }
                        if (form.lines.size >= group.maximumLines) Notice(language.text(LocalText(
                            "This draft has reached its entry limit; existing counts are kept. Do not leave positive stock out to fit the form. Larger receiving remains required.",
                            "بلغت المسودة حد إدخالها؛ تبقى الكميات الحالية هنا. لا تستبعد مخزونًا موجبًا ليتسع النموذج. يبقى الاستلام الأكبر مطلوبًا.")), caution = true)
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
                                SectionHeading(language.text(LocalText(
                                    if (rights.historical) "Historical return-rights policy" else "Current return-rights policy",
                                    if (rights.historical) "سياسة حقوق مرتجعات تاريخية" else "سياسة حقوق المرتجعات الحالية")))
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
                                    title = language.text(LocalText("Look up an original sale", "ابحث عن بيع أصلي")),
                                    subtitle = language.text(LocalText(
                                        "Enter payment-correction:SALE_UUID and choose Refresh to read the original payment and linked history.",
                                        "أدخل payment-correction:SALE_UUID واختر تحديث لقراءة الدفع الأصلي والسجل المرتبط.",
                                    )),
                                )
                            } else {
                                PosEmptyState(
                                    glyph = areaGlyph(area),
                                    title = copy(Copy.NO_RECORDS),
                                    subtitle = language.text(LocalText(
                                        "Try adjusting your search filter or refreshing the view.",
                                        "جرّب تعديل الفلتر أو تحديث العرض.",
                                    )),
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
                                        LocalText("Inspect", "فحص")
                                    LocalWorkflow.EXCEPTIONS, LocalWorkflow.RETURNS, LocalWorkflow.ORDERS ->
                                        LocalText("Review", "مراجعة")
                                    else -> LocalText("Open", "فتح")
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
                                        CardHeading(language.text(LocalText("Original pricing snapshot", "لقطة التسعير الأصلية")))
                                        Notice(language.text(LocalText(
                                            "Exact amounts are stored ratios, not newly rounded prices. Discount allocations explain already-discounted postings; do not deduct them again. Original human-readable item selections, previous collectors, cash custody and unresolved-payment facts are not supplied. This is not reassignment eligibility or fiscal certification.",
                                            "المبالغ الدقيقة نسب محفوظة وليست أسعارًا مقربة من جديد. توزيعات الخصم تفسر مبالغ مرحّلة بعد الخصم؛ لا تخصمها مرة أخرى. لا تتوفر أوصاف اختيار الأصناف الأصلية أو المحصلون السابقون أو عهدة النقد أو حقائق الدفع غير المحسوم. ليست هذه أهلية لنقل المسؤولية أو اعتمادًا ضريبيًا.")))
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
                                    CardHeading(language.text(LocalText("Recorded pricing components", "مكوّنات التسعير المسجلة")))
                                    Notice(language.text(if (details.components.isEmpty()) LocalText(
                                        "Component allocations were not supplied. Do not infer a zero net amount or tax, or a complete original quote.",
                                        "لم تُزوَّد توزيعات المكوّنات. لا تستنتج أن الصافي أو الضريبة صفر، أو أن عرض السعر الأصلي كامل.")
                                    else if (details.originalQuote != null) LocalText(
                                        "Original posted component amounts after discounts, with their stored tax policy and exact allocation. No fresh repricing or additional deduction is performed.",
                                        "مبالغ المكوّنات الأصلية المرحّلة بعد الخصم، مع سياسة الضريبة والتوزيع الدقيق المحفوظين. لا إعادة تسعير جديدة ولا خصم إضافي.")
                                    else LocalText(
                                        "These are the original posted component amounts after discounts. Do not subtract the advertised discount again. Original names, unit prices and merchandise-net discount allocations are not supplied.",
                                        "هذه مبالغ المكوّنات الأصلية المرحّلة بعد الخصم. لا تخصم الخصم المعلن مرة أخرى. لا تتوفر الأسماء الأصلية أو أسعار الوحدات أو توزيعات الخصم على صافي الأصناف.")))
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
                    subtitle = language.text(LocalText(
                        "Check or look up a saved operation by ID",
                        "فحص أو استعلام عن عملية محفوظة بالمعرف",
                    )),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PricePreviewControls(draft: LocalPricePreviewDraft, enabled: Boolean, changeQuantity: (String) -> Unit,
                                 changeChannel: (String) -> Unit, preview: () -> Unit) {
    val language = LocalAppLanguage.current
    PosCard(padding = PaddingValues(18.dp)) {
        CardHeading(
            language.text(LocalText("Read-only price preview", "معاينة السعر للقراءة فقط")),
            language.text(LocalText(
                "Choose a channel and exact quantity, then Preview. Editing these controls does not change the last displayed result. No quote or stock is locked.",
                "اختر القناة والكمية الدقيقة ثم اضغط معاينة. تعديل هذه المدخلات لا يغير آخر نتيجة معروضة. لا يُثبت عرض سعر أو مخزون.",
            )),
        )
        IdentifierText(language.text(LocalText("SKU", "الصنف")), draft.controls.skuId.value)
        IdentifierText(language.text(LocalText("Base unit · quantity scale", "الوحدة الأساسية · دقة الكمية")),
            "${draft.controls.unitId.value} · ${draft.controls.quantityScale}")
        val quantityError = if (draft.issue == LocalField.QUANTITY) copy(Copy.INPUT_INVALID) else null
        OutlinedTextField(value = draft.quantity, onValueChange = { if (it.length <= 32) changeQuantity(it) },
            enabled = enabled, singleLine = true, isError = quantityError != null,
            label = { Text(language.text(LocalText("Exact quantity", "الكمية الدقيقة"))) },
            supportingText = { quantityError?.let { Text(it) } },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { preview() }),
            modifier = Modifier.fillMaxWidth().semantics { quantityError?.let { error(it) } })
        Text(language.text(LocalText("Channel", "القناة")), style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("COUNTER" to LocalText("Counter", "الكاونتر"), "DINE_IN" to LocalText("Dine in", "داخل المكان"),
                "TAKEAWAY" to LocalText("Takeaway", "سفري"), "DELIVERY" to LocalText("Delivery", "توصيل")).forEach { (code, label) ->
                PosChip(
                    selected = draft.channel == code,
                    enabled = enabled,
                    onClick = { changeChannel(code) },
                    label = language.text(label),
                )
            }
        }
        if (draft.issue == LocalField.CHANNEL) Text(copy(Copy.INPUT_INVALID), color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        PosPrimaryButton(
            text = language.text(LocalText("Preview current price", "معاينة السعر الحالي")),
            onClick = preview,
            enabled = enabled,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedOperationCard(operation: LocalPendingOperation, canWork: Boolean, canReview: Boolean, lookup: () -> Unit, submit: () -> Unit, approve: () -> Unit) {
    val language = LocalAppLanguage.current
    PosCard(padding = PaddingValues(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(language.text(operation.label), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
            operation.recordedDecision?.let { decision ->
                StatusPill(
                    text = recordedStatus(decision),
                    error = decision == LocalRecordedDecision.REJECTED,
                    caution = decision == LocalRecordedDecision.RECORDED_ONLY,
                )
            }
        }
        IdentifierText(copy(Copy.OPERATION_ID), operation.operationId.value)
        Notice(copy(when (operation.phase) {
            LocalPendingPhase.STAGED -> Copy.SAVED_NOT_SUBMITTED
            LocalPendingPhase.DISPATCH_UNRESOLVED -> Copy.OPERATION_UNKNOWN
            LocalPendingPhase.RECORDED_UNACKNOWLEDGED -> Copy.RESULT_AWAITING_ACK
        }), caution = operation.phase == LocalPendingPhase.DISPATCH_UNRESOLVED)
        RecordValues(operation.listSummary())
        if (!canReview && operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED)
            Text(copy(Copy.SAVED_REVIEW_UNAVAILABLE), style = MaterialTheme.typography.bodySmall, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = lookup, enabled = canWork, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(copy(Copy.CHECK_OUTCOME)) }
            if (operation.actionApproval != null && operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED)
                OutlinedButton(onClick = approve, enabled = canWork && operation.summary.isNotEmpty(), shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(language.text(LocalText("Review original approval", "مراجعة الموافقة الأصلية")))
                }
            if (operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED)
                PosPrimaryButton(text = copy(Copy.SAVED_SUBMIT), onClick = submit, enabled = canWork && canReview)
        }
    }
}

@Composable
private fun recordedStatus(decision: LocalRecordedDecision): String = when (decision) {
    LocalRecordedDecision.APPLIED -> copy(Copy.RECORDED_APPLIED)
    LocalRecordedDecision.REJECTED -> copy(Copy.RECORDED_REJECTED)
    LocalRecordedDecision.RECORDED_ONLY -> LocalAppLanguage.current.text(LocalText(
        "Recorded — review the exact workflow state; not payment success", "سُجلت — راجع حالة سير العمل الدقيقة؛ هذا ليس نجاح دفع"))
}

@Composable
internal fun IdentifierText(label: String, identifier: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        SelectionContainer {
            Text(
                identifier,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    textDirection = TextDirection.Ltr,
                ),
            )
        }
    }
}

@Composable
private fun RecordContents(record: LocalRecord, selected: Boolean = false, actionHint: String? = null) {
    val language = LocalAppLanguage.current
    val rawTitle = language.text(record.title)
    val polishedTitle = if (language == AppLanguage.ARABIC) {
        rawTitle
            .replace("المطالبة بمرتجع", "طلب إرجاع")
            .replace("مطالبة مرتجع", "طلب إرجاع")
    } else {
        rawTitle
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                isolateIdentifiersInRtl(polishedTitle, language),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            record.status?.let { status ->
                val humanized = humanizeRecordStatus(status.english, language)
                val pillLabel = if (language == AppLanguage.ARABIC &&
                    humanized.label.equals(status.english.trim(), ignoreCase = true) &&
                    status.arabic.isNotBlank()
                ) {
                    status.arabic
                } else {
                    humanized.label
                }
                StatusPill(
                    text = pillLabel,
                    caution = humanized.caution,
                    error = humanized.error,
                    info = humanized.info,
                )
            }
        }
        RecordValues(record.values)
        if (selected || actionHint != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosIcon(Glyph.CHECK, tint = PrimaryEmerald, modifier = Modifier.size(16.dp))
                        Text(
                            language.text(LocalText("Selected", "محدد")),
                            style = MaterialTheme.typography.labelMedium,
                            color = OnMint,
                        )
                    }
                } else if (actionHint != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            actionHint,
                            style = MaterialTheme.typography.labelLarge,
                            color = PrimaryEmerald,
                        )
                        PosIcon(Glyph.CHEVRON_RIGHT, tint = PrimaryEmerald, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

private val signedNumericPattern = Regex("""(?<![A-Za-z0-9_\u2066\u2067\u2068])[+\-\u2212]\s*[\d\u0660-\u0669\u06F0-\u06F9][0-9\u0660-\u0669\u06F0-\u06F9.,\u066B\u066C]*(?![\u2069])""")
private val decimalDotBetweenDigitsPattern = Regex("""(\d)\.(\d)""")
private val isoDateOrUuidPattern = Regex("""\d{4}-\d{2}-\d{2}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-""")

@Composable
internal fun RecordValues(values: List<LocalRecordValue>) {
    if (values.isEmpty()) return
    val language = LocalAppLanguage.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 520.dp && values.size >= 2) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                values.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        pair.forEach { entry ->
                            RecordValueCell(entry, language, Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                values.forEach { entry ->
                    RecordValueCell(entry, language, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun RecordValueCell(entry: LocalRecordValue, language: AppLanguage, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val displayLabel = if (entry.label.english.equals("Refund ceiling", ignoreCase = true)) {
            language.text(LocalText("Maximum refund", "الحد الأقصى للاسترداد"))
        } else {
            language.text(entry.label)
        }
        Text(displayLabel, style = MaterialTheme.typography.labelMedium, color = Muted)
        val literal = entry.value.english == entry.value.arabic
        val rawValue = language.text(entry.value)
        val polishedValue = if (!literal && language == AppLanguage.ARABIC) {
            rawValue
                .replace("المطالبة بمرتجع", "طلب إرجاع")
                .replace("مطالبة مرتجع", "طلب إرجاع")
        } else {
            rawValue
        }
        val formatted = formatLocalizedMoneyText(polishedValue, language)
        val isFormattedMoney = isFormattedGroupedMoney(formatted)
        val localizedFormatted = if (!literal &&
            !isFormattedMoney &&
            language == AppLanguage.ARABIC &&
            formatted.any { it in '\u0600'..'\u06FF' } &&
            '#' !in formatted &&
            ':' !in formatted &&
            !formatted.any { it in 'A'..'Z' || it in 'a'..'z' } &&
            !isoDateOrUuidPattern.containsMatchIn(formatted) &&
            formatted.any { it in '0'..'9' }
        ) {
            language.digits(decimalDotBetweenDigitsPattern.replace(formatted, "$1\u066B$2"))
        } else {
            formatted
        }
        val trimmedValue = localizedFormatted.trimStart()
        val startsSignedNumeric = trimmedValue.isNotEmpty() &&
            (trimmedValue[0] == '-' || trimmedValue[0] == '+' || trimmedValue[0] == '\u2212') &&
            trimmedValue.any { it.isDigit() || it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' }
        val displayValue = when {
            isFormattedMoney -> formatted
            literal -> BilingualRtlFormatting.isolateCode(rawValue)
            language == AppLanguage.ARABIC && startsSignedNumeric -> BilingualRtlFormatting.isolateCode(localizedFormatted)
            language == AppLanguage.ARABIC && signedNumericPattern.containsMatchIn(localizedFormatted) ->
                signedNumericPattern.replace(localizedFormatted) { match -> BilingualRtlFormatting.isolateCode(match.value) }
            else -> localizedFormatted
        }
        // Display isolation only. Exact identifiers and serial codes are never normalized.
        Text(
            displayValue,
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium.let { if (literal && !isFormattedMoney) it.copy(textDirection = TextDirection.Ltr) else it },
        )
    }
}

@Composable
internal fun ConfirmRow(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    ConfirmRow(label, checked, enabled, validationError = null, change)
}

@Composable
private fun ConfirmRow(label: String, checked: Boolean, enabled: Boolean, validationError: String?,
    change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().touchTarget().semantics { validationError?.let { error(it) } }
        .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ScalarEditor(field: LocalFormField.Scalar, input: LocalDraftValue, enabled: Boolean, isError: Boolean,
    chooseReference: () -> Unit, change: (LocalDraftValue) -> Unit) {
    val language = LocalAppLanguage.current
    val focusManager = LocalFocusManager.current
    val focus = remember(field.field) { FocusRequester() }
    val editable = enabled && !field.readOnly
    var choosing by remember(field.field) { mutableStateOf(false) }
    LaunchedEffect(enabled, field.readOnly) { if (!editable) choosing = false }
    val label = language.text(field.label)
    val validationError = if (isError) copy(Copy.INPUT_INVALID) else null
    when (field.kind) {
        LocalInputKind.CHECKBOX -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ConfirmRow(label, (input.selected as? LocalScalarValue.Flag)?.value ?: false, editable, validationError) {
                change(LocalDraftValue(selected = LocalScalarValue.Flag(it)))
            }
            validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            field.help?.let { Text(language.text(it), style = MaterialTheme.typography.bodySmall, color = Muted) }
        }
        LocalInputKind.CHOICE, LocalInputKind.REFERENCE, LocalInputKind.MULTI_CHOICE, LocalInputKind.MULTI_REFERENCE -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label + if (field.required) " *" else "", style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { if (field.referenceSource != null) chooseReference() else choosing = true }, enabled = editable,
                    modifier = Modifier.fillMaxWidth().touchTarget().semantics {
                        contentDescription = label
                        validationError?.let { error(it) }
                    }) {
                    val chosen = selectedLabels(field, input).map(language::text)
                    Text(if (chosen.isEmpty()) copy(Copy.CHOOSE_VALUE) else chosen.joinToString(" · "))
                }
                validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                field.help?.let { Text(language.text(it), style = MaterialTheme.typography.bodySmall, color = Muted) }
                if (field.referenceSource != null && !field.required && input.selected != null)
                    TextButton(onClick = { change(LocalDraftValue()) }, enabled = editable, modifier = Modifier.touchTarget()) {
                        Text(language.text(LocalText("Clear selection", "مسح الاختيار")))
                    }
            }
            if (choosing) ScalarSelectionDialog(field, input, close = { choosing = false }, change = change)
        }
        else -> {
            LaunchedEffect(isError) { if (isError && editable) focus.requestFocus() }
            val numeric = field.kind in setOf(LocalInputKind.INTEGER, LocalInputKind.DECIMAL, LocalInputKind.DATE, LocalInputKind.IDENTIFIER)
            val technical = numeric || field.field == LocalField.SERIAL_CODE
            OutlinedTextField(value = input.text, onValueChange = { if (it.length <= field.maximumCharacters) change(LocalDraftValue(it)) },
                enabled = enabled, readOnly = field.readOnly, label = { Text(label + if (field.required) " *" else "") },
                singleLine = field.kind != LocalInputKind.MULTILINE, minLines = if (field.kind == LocalInputKind.MULTILINE) 3 else 1,
                isError = isError, supportingText = {
                    if (validationError != null) Text(validationError)
                    else field.help?.let { Text(language.text(it)) } ?: if (!field.required) Text(copy(Copy.OPTIONAL)) else Unit
                },
                textStyle = MaterialTheme.typography.bodyLarge.let { if (technical) it.copy(textDirection = TextDirection.Ltr) else it },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = if (field.field == LocalField.SERIAL_CODE) false else null, keyboardType = when (field.kind) {
                    LocalInputKind.DECIMAL -> KeyboardType.Decimal
                    LocalInputKind.INTEGER -> KeyboardType.Number
                    else -> KeyboardType.Text
                }, imeAction = if (field.kind == LocalInputKind.MULTILINE) ImeAction.Default else ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { validationError?.let { error(it) } })
        }
    }
}

private fun selectedLabels(field: LocalFormField.Scalar, input: LocalDraftValue) = when (val selected = input.selected) {
    is LocalScalarValue.Choice -> field.choices.filter { it.code == selected.code }.map { it.label }
    is LocalScalarValue.Reference -> field.references.filter { it.reference == selected.value }.map { it.label }.ifEmpty {
        listOf(input.referenceLabel ?: LocalText("\u2066${selected.value.id.value}\u2069", "\u2066${selected.value.id.value}\u2069"))
    }
    is LocalScalarValue.Choices -> field.choices.filter { it.code in selected.codes }.map { it.label }
    is LocalScalarValue.References -> if (field.field == LocalField.ARRIVAL_ORIGINAL_DOCUMENTS)
        selected.values.mapNotNull { reference -> field.references.singleOrNull { it.reference == reference }?.label }
    else field.references.filter { it.reference in selected.values }.map { it.label }
    else -> emptyList()
}

@Composable
private fun ScalarSelectionDialog(field: LocalFormField.Scalar, input: LocalDraftValue, close: () -> Unit, change: (LocalDraftValue) -> Unit) {
    val language = LocalAppLanguage.current
    var search by remember(field.field) { mutableStateOf("") }
    val multiple = field.kind == LocalInputKind.MULTI_CHOICE || field.kind == LocalInputKind.MULTI_REFERENCE
    val filteredChoices = remember(field.choices, search, language) {
        field.choices.filter { language.text(it.label).contains(search, ignoreCase = true) }
    }
    val filteredReferences = remember(field.references, search, language) {
        field.references.filter { language.text(it.label).contains(search, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = close,
        shape = RoundedCornerShape(20.dp),
        containerColor = SurfaceWhite,
        title = { Text(language.text(field.label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = search, onValueChange = { if (it.length <= 256) search = it }, singleLine = true,
                    label = { Text(copy(Copy.SELECTION_SEARCH)) }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filteredChoices, key = { "choice-${it.code}" }) { choice ->
                        val selected = when (val value = input.selected) {
                            is LocalScalarValue.Choice -> value.code == choice.code
                            is LocalScalarValue.Choices -> choice.code in value.codes
                            else -> false
                        }
                        FilterChip(
                            selected = selected,
                            shape = RoundedCornerShape(10.dp),
                            colors = posFilterChipColors(),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = Outline,
                                selectedBorderColor = PrimaryEmerald,
                                borderWidth = 1.dp,
                                selectedBorderWidth = 1.5.dp,
                            ),
                            modifier = Modifier.fillMaxWidth().touchTarget(),
                            label = { Text(language.text(choice.label)) },
                            onClick = {
                                if (multiple) {
                                    val before = (input.selected as? LocalScalarValue.Choices)?.codes.orEmpty()
                                    val next = if (selected) before - choice.code else before + choice.code
                                    if (next.size <= 32) change(LocalDraftValue(selected = LocalScalarValue.Choices(next)))
                                } else { change(LocalDraftValue(selected = LocalScalarValue.Choice(choice.code))); close() }
                            },
                        )
                    }
                    items(filteredReferences,
                        key = { "reference-${it.reference.kind}-${it.reference.id.value}-${it.reference.revision?.value}" }) { choice ->
                        val selected = when (val value = input.selected) {
                            is LocalScalarValue.Reference -> value.value == choice.reference
                            is LocalScalarValue.References -> choice.reference in value.values
                            else -> false
                        }
                        FilterChip(
                            selected = selected,
                            shape = RoundedCornerShape(10.dp),
                            colors = posFilterChipColors(),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = Outline,
                                selectedBorderColor = PrimaryEmerald,
                                borderWidth = 1.dp,
                                selectedBorderWidth = 1.5.dp,
                            ),
                            modifier = Modifier.fillMaxWidth().touchTarget(),
                            label = { Text(language.text(choice.label)) },
                            onClick = {
                                if (multiple) {
                                    val before = (input.selected as? LocalScalarValue.References)?.values.orEmpty()
                                    val next = if (selected) before - choice.reference else before + choice.reference
                                    if (next.size <= 32) change(LocalDraftValue(selected = LocalScalarValue.References(next)))
                                } else { change(LocalDraftValue(selected = LocalScalarValue.Reference(choice.reference))); close() }
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close, modifier = Modifier.touchTarget()) { Text(copy(Copy.DONE_SELECTION)) } },
        dismissButton = { if (!field.required) TextButton(onClick = { change(LocalDraftValue()); close() },
            modifier = Modifier.touchTarget()) { Text(copy(Copy.CLEAR_SELECTION)) } },
    )
}
