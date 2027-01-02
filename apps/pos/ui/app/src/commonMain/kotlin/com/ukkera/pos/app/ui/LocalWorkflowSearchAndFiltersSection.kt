package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalBranchReportQuery
import com.ukkera.pos.app.LocalBranchReportSection
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalReturnSection
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.RuntimePresentation
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.WorkspaceModePolicy
import com.ukkera.pos.app.invoiceUiSections
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.app.purchasingFinancialSections
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.delay

private data class ReturnReceiptCandidate(
    val saleId: DomainId,
    val title: String,
    val subtitle: String?,
    val status: String?,
    val searchBlob: String,
)

/** Scroll-surviving search/scanner/filter UI state owned by [LocalWorkflowScreen]. */
internal class WorkflowSearchUiState(
    initialSearch: String,
    val scanCoordinator: LocalScanInputCoordinatorV1,
    private val showCompactSectionsState: MutableState<Boolean>,
    private val showAllPurchasingSectionsState: MutableState<Boolean>,
) {
    var searchEnterHeld by mutableStateOf(false)
    var workflowScanBanner by mutableStateOf<Pair<String, Boolean>?>(null)
    var searchValidationError by mutableStateOf<String?>(null)
    var lastWorkflowAutoSearch by mutableStateOf(initialSearch)
    var pendingReturnReceiptLookup by mutableStateOf<String?>(null)
    var showCompactSections: Boolean
        get() = showCompactSectionsState.value
        set(value) { showCompactSectionsState.value = value }
    var showAllPurchasingSections: Boolean
        get() = showAllPurchasingSectionsState.value
        set(value) { showAllPurchasingSectionsState.value = value }
}

@Composable
internal fun rememberWorkflowSearchUiState(
    runtime: UkkeraRuntime,
    controller: LocalWorkflowController,
    area: AppArea,
    state: LocalWorkspaceState,
): WorkflowSearchUiState {
    val peripheralConfig by runtime.dependencies.peripherals.config.collectAsState()
    val scanCoordinator = remember { LocalScanInputCoordinatorV1(peripheralConfig) }
    LaunchedEffect(peripheralConfig) { scanCoordinator.updateConfig(peripheralConfig) }
    val showCompactSections = remember(controller, area, state.workflow) { mutableStateOf(false) }
    val showAllPurchasingSections = remember(controller) { mutableStateOf(false) }
    return remember(controller, state.workflow, showCompactSections, showAllPurchasingSections) {
        WorkflowSearchUiState(state.search, scanCoordinator, showCompactSections, showAllPurchasingSections)
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.workflowHeaderItem(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    area: AppArea,
    modePolicy: WorkspaceModePolicy,
    workflows: List<LocalWorkflow>,
    compact: Boolean,
    localBusy: Boolean,
    registerRecovery: Boolean,
    onExitRegisterRecovery: () -> Unit,
    onRequestDiscardForm: () -> Unit,
    searchUiState: WorkflowSearchUiState,
    areaRoot: Boolean,
) {
    fun openWorkflow(workflow: LocalWorkflow) {
        val target = when (workflow) {
            LocalWorkflow.FOOD -> AppRoute.Food
            LocalWorkflow.KITCHEN -> AppRoute.Kitchen
            LocalWorkflow.FULFILLMENT -> AppRoute.Fulfillment
            LocalWorkflow.EXCEPTIONS -> AppRoute.OrderExceptions
            LocalWorkflow.RETURNS -> AppRoute.Returns
            LocalWorkflow.RECEIVING -> if (area == AppArea.STOCK) AppRoute.StockReceiving else AppRoute.PurchasingReceiving
            else -> null
        }
        if (modePolicy.mode != LocalSessionWorkspaceMode.POLICY_FILTERED) controller.selectWorkflow(workflow, token)
        else if (target == null) runtime.navigate(NavigationAction.SelectArea(area), token)
        else runtime.openDestination(target, token)
    }
    val warehouseOnly = modePolicy.mode == LocalSessionWorkspaceMode.WAREHOUSE_ONLY
    val policyFiltered = modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED
    item {
        val language = LocalAppLanguage.current
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading(
                modePolicy.headerTitle?.let { posText(it) }
                    ?: (if (areaRoot) null else destinationSectionTitle(state)) ?: workflowTitle(state.workflow),
                modePolicy.headerSubtitle?.let { posText(it) },
            )
            if (area == AppArea.CASHIER && registerRecovery && policyFiltered) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_workflow_back_to_fast_register_en, Res.string.pos_workflow_back_to_fast_register_ar),
                    onClick = {
                        if (state.reference != null) controller.selectRecord(null, token)
                        onExitRegisterRecovery()
                    },
                    enabled = !localBusy && state.form == null,
                    glyph = Glyph.BACK,
                )
            }
            val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
            if (area == AppArea.SETUP && !policyFiltered && !warehouseOnly && uiHints.canOpenSetupClosure) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_installed_setup_acknowledgement_chec_en, Res.string.pos_setup_installed_setup_acknowledgement_chec_ar),
                    onClick = { runtime.navigate(NavigationAction.Push(AppRoute.SetupClosure), token) },
                    glyph = Glyph.SETTINGS,
                )
            }
            modePolicy.modeNotice?.let { Notice(posText(it), info = true) }
            if (state.attachmentReviewRequired) {
                Notice(
                    language.text(
                        if (state.workflow == LocalWorkflow.PURCHASING && state.purchasingQuery.section == LocalPurchasingSection.DOCUMENTS)
                            posLocalText(Res.string.pos_workflow_session_renewed_private_unsaved_docu_en, Res.string.pos_workflow_session_renewed_private_unsaved_docu_ar)
                        else posLocalText(Res.string.pos_workflow_session_renewed_your_draft_and_origi_en, Res.string.pos_workflow_session_renewed_your_draft_and_origi_ar),
                    ),
                    caution = true,
                    code = "POS-OPS-042",
                    screen = "workflow.search.and.filters.section",
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_workflow_reload_current_access_and_saved_requ_en, Res.string.pos_workflow_reload_current_access_and_saved_requ_ar),
                        onClick = { controller.reviewAttachment(token) },
                        enabled = !state.working,
                        glyph = Glyph.REFRESH,
                    )
                    state.formInput?.let { input ->
                        PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_workflow_discard_unsaved_input_en, Res.string.pos_workflow_discard_unsaved_input_ar),
                            onClick = {
                                if (input.dirty) onRequestDiscardForm() else controller.discardForm(token)
                            },
                            enabled = !state.working && state.operationId == null,
                            glyph = Glyph.TRASH,
                        )
                    }
                }
                if (state.formInput != null && state.readProblem == LocalServiceProblem.INVALID_INPUT) {
                    Notice(
                        posResolvedText(language, Res.string.pos_workflow_the_current_form_or_its_source_rows_en, Res.string.pos_workflow_the_current_form_or_its_source_rows_ar),
                        caution = true,
                        code = "POS-OPS-041",
                        screen = "workflow.search.and.filters.section",
                    )
                }
            }
            val destinations = remember(policyFiltered, workflows, state.workflow, areaRoot) {
                when {
                    !policyFiltered -> if (workflows.size > 1) workflows else emptyList()
                    else -> workflows.filter { it != state.workflow && (areaRoot || it != workflows.first()) }
                }
            }
            val ordersHubTabs = area == AppArea.ORDERS && policyFiltered && workflows.size > 1 && state.form == null && !state.formFrozen
            val embeddedReceivingArea = policyFiltered && (
                (area == AppArea.STOCK && state.workflow == LocalWorkflow.INVENTORY) ||
                    (area == AppArea.PURCHASING && state.workflow == LocalWorkflow.PURCHASING)
                )
            if (ordersHubTabs) {
                val tabItems = workflows.map { wf ->
                    PosTabItem(
                        id = wf.name,
                        label = when (wf) {
                            LocalWorkflow.ORDERS -> posText(Res.string.pos_w12_b4_orders_tab_orders_en, Res.string.pos_w12_b4_orders_tab_orders_ar)
                            LocalWorkflow.RETURNS -> posText(Res.string.pos_w12_b4_orders_tab_returns_en, Res.string.pos_w12_b4_orders_tab_returns_ar)
                            LocalWorkflow.FOOD -> posText(Res.string.pos_w12_b4_orders_tab_dining_en, Res.string.pos_w12_b4_orders_tab_dining_ar)
                            LocalWorkflow.KITCHEN -> posText(Res.string.pos_w12_b4_orders_tab_kitchen_en, Res.string.pos_w12_b4_orders_tab_kitchen_ar)
                            LocalWorkflow.FULFILLMENT -> posText(Res.string.pos_w12_b4_orders_tab_fulfillment_en, Res.string.pos_w12_b4_orders_tab_fulfillment_ar)
                            LocalWorkflow.EXCEPTIONS -> posText(Res.string.pos_w12_b4_orders_tab_exceptions_en, Res.string.pos_w12_b4_orders_tab_exceptions_ar)
                            else -> workflowTitle(wf)
                        },
                    )
                }
                val selectedIdx = workflows.indexOf(state.workflow).coerceAtLeast(0)
                PosTabBar(
                    tabs = tabItems,
                    selectedIndex = selectedIdx,
                    onSelect = { idx ->
                        if (localBusy) return@PosTabBar
                        val target = workflows.getOrNull(idx) ?: return@PosTabBar
                        if (target != state.workflow) openWorkflow(target)
                    },
                )
            } else if (!embeddedReceivingArea && destinations.isNotEmpty() && !(policyFiltered && (state.workflow == LocalWorkflow.FOOD || state.workflow == LocalWorkflow.ORDERS))) {
                if (compact) {
                    PosChip(
                        selected = searchUiState.showCompactSections,
                        enabled = !localBusy && state.form == null && !state.formFrozen,
                        onClick = { searchUiState.showCompactSections = !searchUiState.showCompactSections },
                        label = posText(Res.string.pos_workflow_more_filters_sections_en, Res.string.pos_workflow_more_filters_sections_ar),
                        leadingGlyph = if (searchUiState.showCompactSections) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                    )
                }
                if (destinations.isNotEmpty() && (!compact || searchUiState.showCompactSections)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        destinations.forEach { workflow ->
                            val enabled = !localBusy && state.form == null && !state.formFrozen
                            PosChip(
                                selected = !policyFiltered && state.workflow == workflow,
                                enabled = enabled,
                                onClick = {
                                    searchUiState.showCompactSections = false
                                    openWorkflow(workflow)
                                },
                                label = workflowTitle(workflow),
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.workflowSearchAndFiltersItem(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    modePolicy: WorkspaceModePolicy,
    compact: Boolean,
    localBusy: Boolean,
    searchFocus: FocusRequester,
    searchUiState: WorkflowSearchUiState,
    areaRoot: Boolean,
    workflows: List<LocalWorkflow> = emptyList(),
) {
    if (state.form == null && !state.workflow.usesFoodQueries) item(key = "local-workflow-search") {
        WorkflowSearchAndFiltersSection(
            runtime = runtime,
            runtimePresentation = runtimePresentation,
            controller = controller,
            state = state,
            token = token,
            modePolicy = modePolicy,
            compact = compact,
            localBusy = localBusy,
            searchFocus = searchFocus,
            searchUiState = searchUiState,
            areaRoot = areaRoot,
            workflows = workflows,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkflowSearchAndFiltersSection(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    modePolicy: WorkspaceModePolicy,
    compact: Boolean,
    localBusy: Boolean,
    searchFocus: FocusRequester,
    searchUiState: WorkflowSearchUiState,
    areaRoot: Boolean,
    workflows: List<LocalWorkflow> = emptyList(),
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val peripheralConfig by runtime.dependencies.peripherals.config.collectAsState()
    val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
    val supplierOnly = modePolicy.mode == LocalSessionWorkspaceMode.SUPPLIER_ONLY
    val invoiceOnly = modePolicy.isInvoiceOnly
    val invoiceCaptureOnly = modePolicy.mode == LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY
    val invoiceMatchingOnly = modePolicy.mode == LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY
    val stockTransfersOnly = modePolicy.mode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY
    val paymentCorrectionsOnly = modePolicy.mode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY
    val customerReceiptsOnly = modePolicy.mode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY
    val showSections = state.reference == null

    val requiresSaleUuidLookup =
        (state.workflow == LocalWorkflow.RETURNS && state.returnQuery.section == LocalReturnSection.RECEIPTS) ||
            customerReceiptsOnly || paymentCorrectionsOnly

    fun looksLikeUuid(input: String): Boolean {
        val s = input.trim()
        if (s.length != 36) return false
        for (i in 0 until 36) {
            val ch = s[i]
            if (i == 8 || i == 13 || i == 18 || i == 23) {
                if (ch != '-') return false
            } else {
                val hex = ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'
                if (!hex) return false
            }
        }
        return true
    }

    LaunchedEffect(
        searchUiState.pendingReturnReceiptLookup,
        state.workflow,
        state.returnQuery.section,
        state.working,
        localBusy,
        state.form,
        state.formFrozen,
    ) {
        val pending = searchUiState.pendingReturnReceiptLookup ?: return@LaunchedEffect
        if (state.workflow != LocalWorkflow.RETURNS) {
            searchUiState.pendingReturnReceiptLookup = null
            return@LaunchedEffect
        }
        if (state.returnQuery.section == LocalReturnSection.RECEIPTS &&
            !state.working && !localBusy && state.form == null && !state.formFrozen
        ) {
            searchUiState.pendingReturnReceiptLookup = null
            searchUiState.searchValidationError = null
            searchUiState.workflowScanBanner = null
            searchUiState.lastWorkflowAutoSearch = pending
            controller.applyQuickSelector(pending, token)
        }
    }

    val submitWorkflowSearch: () -> Unit = {
        val raw = state.search
        val trimmed = raw.trim()
        val isScanWorkflow = state.workflow in setOf(
            LocalWorkflow.CHECKOUT,
            LocalWorkflow.CATALOG,
            LocalWorkflow.RECEIVING,
            LocalWorkflow.INVENTORY,
        )
        val isStructuredSelector = raw.contains(':') || raw.startsWith("arrival2")
        if (requiresSaleUuidLookup && trimmed.isNotEmpty() && !isStructuredSelector && !looksLikeUuid(trimmed)) {
            val errMsg = posResolvedText(language, Res.string.pos_workflow_check_sale_reference_try_again_en, Res.string.pos_workflow_check_sale_reference_try_again_ar)
            searchUiState.searchValidationError = errMsg
            searchUiState.workflowScanBanner = errMsg to true
            searchUiState.lastWorkflowAutoSearch = raw
        } else if (paymentCorrectionsOnly && trimmed.isNotEmpty() && !isStructuredSelector && looksLikeUuid(trimmed)) {
            searchUiState.searchValidationError = null
            searchUiState.workflowScanBanner = null
            val selector = "payment-correction:${trimmed.lowercase()}"
            searchUiState.lastWorkflowAutoSearch = selector
            controller.applyQuickSelector(selector, token)
        } else if (customerReceiptsOnly && trimmed.isNotEmpty() && !isStructuredSelector && looksLikeUuid(trimmed)) {
            searchUiState.searchValidationError = null
            searchUiState.workflowScanBanner = null
            val selector = "customer-receipt:${trimmed.lowercase()}"
            searchUiState.lastWorkflowAutoSearch = selector
            controller.applyQuickSelector(selector, token)
        } else if (isScanWorkflow && peripheralConfig.scannerEnabled && raw.isNotBlank() && !isStructuredSelector) {
            searchUiState.searchValidationError = null
            searchUiState.scanCoordinator.updateConfig(peripheralConfig)
            val looksLikeScaleOrFramed =
                (peripheralConfig.scannerPrefix.isNotEmpty() && raw.startsWith(peripheralConfig.scannerPrefix)) ||
                    (peripheralConfig.scannerSuffix.isNotEmpty() && raw.endsWith(peripheralConfig.scannerSuffix)) ||
                    (raw.trim().length == 13 && raw.trim().all { it in '0'..'9' || it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' })
            if (looksLikeScaleOrFramed) {
                when (val decoded = searchUiState.scanCoordinator.decodeSubmittedInput(raw)) {
                    is LocalDecodedScanV1.StandardBarcode -> {
                        searchUiState.workflowScanBanner = null
                        searchUiState.lastWorkflowAutoSearch = decoded.barcode.original
                        if (decoded.barcode.original != raw) controller.changeSearch(decoded.barcode.original, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedWeight -> {
                        val kgText = formatMicroKg(decoded.weightKg.scaled)
                        searchUiState.workflowScanBanner = posResolvedText(
                            language,
                            Res.string.pos_workflow_scale_weight_label_decoded_plu_kg_g_en,
                            Res.string.pos_workflow_scale_weight_label_decoded_plu_kg_g_ar,
                            BilingualRtlFormatting.isolateCode(decoded.itemCode),
                            BilingualRtlFormatting.isolateCode(kgText),
                            BilingualRtlFormatting.isolateCode(decoded.weightGrams.toString()),
                        ) to false
                        searchUiState.lastWorkflowAutoSearch = decoded.itemCode
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                        searchUiState.workflowScanBanner = posResolvedText(
                            language,
                            Res.string.pos_workflow_scale_price_label_decoded_plu_minor_en,
                            Res.string.pos_workflow_scale_price_label_decoded_plu_minor_ar,
                            BilingualRtlFormatting.isolateCode(decoded.itemCode),
                            BilingualRtlFormatting.isolateCode(decoded.priceMinor.toString()),
                        ) to false
                        searchUiState.lastWorkflowAutoSearch = decoded.itemCode
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.Rejected -> {
                        searchUiState.lastWorkflowAutoSearch = raw
                        searchUiState.workflowScanBanner = posResolvedText(
                            language,
                            Res.string.pos_workflow_barcode_scale_label_rejected_en,
                            Res.string.pos_workflow_barcode_scale_label_rejected_ar,
                            BilingualRtlFormatting.isolateCode(decoded.code),
                            BilingualRtlFormatting.isolateCode(decoded.detail),
                        ) to true
                    }
                }
            } else {
                searchUiState.workflowScanBanner = null
                searchUiState.lastWorkflowAutoSearch = raw
                controller.refresh(token)
            }
        } else {
            searchUiState.searchValidationError = null
            searchUiState.workflowScanBanner = null
            searchUiState.lastWorkflowAutoSearch = raw
            controller.refresh(token)
        }
    }

    // Shared Purchasing helper lambda + sections so both the single PosTabBar and inline search-row controls use it.
    fun openPurchasingSection(section: LocalPurchasingSection) {
        if (section == state.purchasingQuery.section) return
        val nextIncludeCosts = if (!supplierOnly && !invoiceOnly &&
            uiHints.canViewInventoryCosts && section in purchasingFinancialSections
        ) {
            true
        } else {
            state.purchasingQuery.includeCosts
        }
        controller.selectPurchasing(state.purchasingQuery.copy(section = section, includeCosts = nextIncludeCosts), token)
    }
    val purchasingSections = remember(invoiceOnly, supplierOnly, uiHints.canViewPurchasingDocuments) {
        when {
            invoiceOnly -> invoiceUiSections
            supplierOnly -> listOf(LocalPurchasingSection.SUPPLIERS)
            else -> LocalPurchasingSection.entries.filter { section ->
                when (section) {
                    LocalPurchasingSection.DOCUMENTS -> uiHints.canViewPurchasingDocuments
                    else -> true
                }
            }
        }
    }
    val purchasingSectionLabel: @Composable (LocalPurchasingSection) -> String = { section ->
        when {
            section == LocalPurchasingSection.ORDERS && invoiceCaptureOnly ->
                posText(Res.string.pos_workflow_existing_po_context_en, Res.string.pos_workflow_existing_po_context_ar)
            section == LocalPurchasingSection.ORDERS && invoiceMatchingOnly ->
                posText(Res.string.pos_workflow_purchase_orders_read_only_en, Res.string.pos_workflow_purchase_orders_read_only_ar)
            else -> purchasingSectionTitle(section)
        }
    }
    val purchasingNicheSections = remember(purchasingSections) {
        listOf(
            LocalPurchasingSection.REQUISITIONS,
            LocalPurchasingSection.RECEIVING_ALLOWANCES,
            LocalPurchasingSection.NON_CASH_SETTLEMENTS,
            LocalPurchasingSection.ADVANCES,
            LocalPurchasingSection.OPENING_OBLIGATIONS,
            LocalPurchasingSection.SUPPLIER_RETURNS,
        ).filter { it in purchasingSections }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.workflow == LocalWorkflow.CASH) {
            val hasOpenCashSession = remember(state.page) {
                state.page?.records?.any {
                    it.reference.kind == LocalRecordKind.CASH_SESSION &&
                        it.status?.english.equals("OPEN", ignoreCase = true)
                } == true
            }
            LocalCashControls(
                query = state.cashQuery,
                enabled = !localBusy && !state.formFrozen,
                select = { controller.selectCash(it, token) },
                destinations = { controller.browseCashSafes(token) },
                peripherals = runtime.dependencies.peripherals,
                canKickDrawer = hasOpenCashSession,
                verifySessionCurrent = { runtime.localSessionFor(token)?.isCurrent() == true },
                compact = compact,
                showSections = showSections,
                canViewClosedReview = uiHints.canViewCashClosedReview,
                canViewSafeAndTransfers = uiHints.canViewCashSafeAndTransfers,
            )
        }

        // Returns: unified list + primary "+ Start Return" CTA opening 1-step Find Receipt modal (ZERO Level-2 PosTabBar).
        if (state.workflow == LocalWorkflow.RETURNS) {
            var findReceiptSheetOpen by remember { mutableStateOf(false) }
            var receiptRefInput by remember(findReceiptSheetOpen) { mutableStateOf("") }

            if (customerReceiptsOnly) {
                Text(
                    posText(
                        Res.string.pos_workflow_inspect_original_counter_receipt_rec_en,
                        Res.string.pos_workflow_inspect_original_counter_receipt_rec_ar,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                )
            } else {
                val viewingReceipts = state.returnQuery.section == LocalReturnSection.RECEIPTS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .spotlightAnchor(TrainingAnchorIds.ORDERS_RETURNS),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (viewingReceipts) {
                            posText(Res.string.pos_w18_returns_viewing_receipt_hint_en, Res.string.pos_w18_returns_viewing_receipt_hint_ar)
                        } else {
                            posText(Res.string.pos_workflow_eligibility_is_verified_before_any_r_en, Res.string.pos_workflow_eligibility_is_verified_before_any_r_ar)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary,
                        modifier = Modifier.weight(1f),
                    )
                    if (viewingReceipts && uiHints.canViewReturnCases) {
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w18_returns_back_to_list_en, Res.string.pos_w18_returns_back_to_list_ar),
                            onClick = {
                                searchUiState.pendingReturnReceiptLookup = null
                                controller.selectReturns(state.returnQuery.copy(section = LocalReturnSection.CASES), token)
                            },
                            enabled = !localBusy && !state.formFrozen,
                            glyph = Glyph.BACK,
                        )
                    }
                    if (uiHints.canViewReturnReceipts) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w18_returns_start_return_en, Res.string.pos_w18_returns_start_return_ar),
                            onClick = { findReceiptSheetOpen = true },
                            enabled = !localBusy && !state.formFrozen,
                            glyph = Glyph.PLUS,
                        )
                    }
                }
                if (findReceiptSheetOpen) {
                    var sessionCandidates by remember(findReceiptSheetOpen) { mutableStateOf<List<ReturnReceiptCandidate>>(emptyList()) }
                    var loadingRecentReceipts by remember(findReceiptSheetOpen) { mutableStateOf(false) }

                    val pageCandidates = remember(state.page?.records, language) {
                        val collected = LinkedHashMap<DomainId, ReturnReceiptCandidate>()
                        var seq = 1
                        state.page?.records.orEmpty().forEach { record ->
                            val candidateSaleId = when (record.reference.kind) {
                                LocalRecordKind.SALE -> record.reference.id
                                LocalRecordKind.RETURN_RECEIPT_PORTION -> record.reference.parentId ?: record.reference.id
                                else -> record.reference.parentId
                            } ?: return@forEach
                            if (candidateSaleId !in collected) {
                                val fallback = posResolvedText(
                                    language,
                                    Res.string.pos_w18_returns_recent_sale_fallback_en,
                                    Res.string.pos_w18_returns_recent_sale_fallback_ar,
                                    language.digits(seq.toString()),
                                )
                                seq++
                                val cleanTitle = sanitizeDisplayTitle(language.text(record.title), fallback)
                                val sub = record.values.firstOrNull { !isTechnicalRecordValue(it) }?.let { v ->
                                    "${language.text(v.label)}: ${language.text(v.value)}"
                                }
                                val statusText = record.status?.let { language.text(it) }
                                collected[candidateSaleId] = ReturnReceiptCandidate(
                                    saleId = candidateSaleId,
                                    title = cleanTitle,
                                    subtitle = sub,
                                    status = statusText,
                                    searchBlob = listOfNotNull(
                                        cleanTitle,
                                        sub,
                                        statusText,
                                        candidateSaleId.value,
                                    ).joinToString(" "),
                                )
                            }
                        }
                        collected.values.toList()
                    }

                    LaunchedEffect(findReceiptSheetOpen) {
                        val session = runtime.localSessionFor(token)
                        if (session == null || !session.isCurrent()) {
                            sessionCandidates = emptyList()
                            return@LaunchedEffect
                        }
                        loadingRecentReceipts = true
                        try {
                            val collected = LinkedHashMap<DomainId, ReturnReceiptCandidate>()
                            var seq = 1
                            val ordersRead = runCatching {
                                session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS))
                            }.getOrNull()
                            if (ordersRead is LocalReadResult.Available) {
                                ordersRead.page.records
                                    .filter { it.reference.kind == LocalRecordKind.SALE }
                                    .forEach { record ->
                                        if (record.reference.id !in collected) {
                                            val fallback = posResolvedText(
                                                language,
                                                Res.string.pos_w18_returns_recent_sale_fallback_en,
                                                Res.string.pos_w18_returns_recent_sale_fallback_ar,
                                                language.digits(seq.toString()),
                                            )
                                            seq++
                                            val cleanTitle = sanitizeDisplayTitle(language.text(record.title), fallback)
                                            val sub = record.values.firstOrNull { !isTechnicalRecordValue(it) }?.let { v ->
                                                "${language.text(v.label)}: ${language.text(v.value)}"
                                            }
                                            val statusText = record.status?.let { language.text(it) }
                                            collected[record.reference.id] = ReturnReceiptCandidate(
                                                saleId = record.reference.id,
                                                title = cleanTitle,
                                                subtitle = sub,
                                                status = statusText,
                                                searchBlob = listOfNotNull(
                                                    cleanTitle,
                                                    sub,
                                                    statusText,
                                                    record.reference.id.value,
                                                ).joinToString(" "),
                                            )
                                        }
                                    }
                            }
                            if (collected.size < 12) {
                                val paidSalesRead = runCatching {
                                    session.workflows.read(
                                        LocalWorkflowQuery(
                                            LocalWorkflow.REPORTS,
                                            branchReport = LocalBranchReportQuery(LocalBranchReportSection.PAID_SALES),
                                        ),
                                    )
                                }.getOrNull()
                                if (paidSalesRead is LocalReadResult.Available) {
                                    paidSalesRead.page.branchReport?.documents.orEmpty().forEach { doc ->
                                        if (doc.id !in collected) {
                                            val title = posResolvedText(
                                                language,
                                                Res.string.pos_w18_returns_recent_sale_fallback_en,
                                                Res.string.pos_w18_returns_recent_sale_fallback_ar,
                                                language.digits(seq.toString()),
                                            )
                                            seq++
                                            val amountText = doc.amounts.firstOrNull()?.let { formatMoneyGrouped(it.amount, language) }
                                            val statusText = language.text(doc.status)
                                            collected[doc.id] = ReturnReceiptCandidate(
                                                saleId = doc.id,
                                                title = title,
                                                subtitle = amountText,
                                                status = statusText,
                                                searchBlob = listOfNotNull(
                                                    title,
                                                    amountText,
                                                    statusText,
                                                    doc.id.value,
                                                ).joinToString(" "),
                                            )
                                        }
                                    }
                                }
                            }
                            sessionCandidates = collected.values.take(25)
                        } finally {
                            loadingRecentReceipts = false
                        }
                    }

                    val allCandidates = remember(pageCandidates, sessionCandidates) {
                        val merged = LinkedHashMap<DomainId, ReturnReceiptCandidate>()
                        pageCandidates.forEach { merged[it.saleId] = it }
                        sessionCandidates.forEach { if (it.saleId !in merged) merged[it.saleId] = it }
                        merged.values.toList()
                    }
                    val trimmedRef = receiptRefInput.trim()
                    val validRef = runCatching { DomainId(trimmedRef) }.getOrNull()?.value
                    val filteredCandidates = remember(allCandidates, trimmedRef) {
                        if (trimmedRef.isEmpty()) allCandidates
                        else allCandidates.filter { it.searchBlob.contains(trimmedRef, ignoreCase = true) }
                    }
                    val submitReceiptRef: (String) -> Unit = { targetRef ->
                        findReceiptSheetOpen = false
                        searchUiState.searchValidationError = null
                        searchUiState.workflowScanBanner = null
                        if (state.returnQuery.section == LocalReturnSection.RECEIPTS) {
                            searchUiState.lastWorkflowAutoSearch = targetRef
                            controller.applyQuickSelector(targetRef, token)
                        } else {
                            searchUiState.pendingReturnReceiptLookup = targetRef
                            controller.selectReturns(state.returnQuery.copy(section = LocalReturnSection.RECEIPTS), token)
                        }
                    }
                    val submitReceiptLookup: () -> Unit = {
                        when {
                            validRef != null -> submitReceiptRef(validRef)
                            filteredCandidates.size == 1 -> submitReceiptRef(filteredCandidates.single().saleId.value)
                        }
                    }
                    PosModalSheet(
                        visible = true,
                        onDismissRequest = { findReceiptSheetOpen = false },
                        title = posText(Res.string.pos_w18_returns_find_receipt_title_en, Res.string.pos_w18_returns_find_receipt_title_ar),
                        subtitle = posText(Res.string.pos_w18_returns_find_receipt_subtitle_en, Res.string.pos_w18_returns_find_receipt_subtitle_ar),
                        maxDialogWidth = 560.dp,
                        footer = {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_form_discard_close_en, Res.string.pos_w17_form_discard_close_ar),
                                onClick = { findReceiptSheetOpen = false },
                            )
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w18_returns_receipt_lookup_action_en, Res.string.pos_w18_returns_receipt_lookup_action_ar),
                                onClick = submitReceiptLookup,
                                enabled = !localBusy && !state.formFrozen && (validRef != null || filteredCandidates.size == 1),
                                glyph = Glyph.SEARCH,
                            )
                        },
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = receiptRefInput,
                                onValueChange = { receiptRefInput = it.take(64) },
                                enabled = !localBusy && !state.formFrozen,
                                singleLine = true,
                                shape = RoundedCornerShape(tokens.radius.xl),
                                leadingIcon = { PosIcon(Glyph.SEARCH, tint = tokens.text.secondary, size = 18.dp) },
                                trailingIcon = if (receiptRefInput.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { receiptRefInput = "" }) {
                                            PosIcon(Glyph.CLOSE, tint = tokens.text.secondary, size = 18.dp)
                                        }
                                    }
                                } else null,
                                isError = receiptRefInput.isNotBlank() && validRef == null && filteredCandidates.isEmpty() && allCandidates.isEmpty(),
                                label = {
                                    Text(posText(Res.string.pos_w18_returns_receipt_input_label_en, Res.string.pos_w18_returns_receipt_input_label_ar))
                                },
                                placeholder = {
                                    Text(
                                        posText(
                                            Res.string.pos_w18_returns_recent_search_placeholder_en,
                                            Res.string.pos_w18_returns_recent_search_placeholder_ar,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                supportingText = {
                                    Text(
                                        if (receiptRefInput.isNotBlank() && validRef == null && allCandidates.isEmpty()) {
                                            posText(Res.string.pos_w17_lookup_invalid_reference_en, Res.string.pos_w17_lookup_invalid_reference_ar)
                                        } else if (allCandidates.isNotEmpty()) {
                                            posText(Res.string.pos_w18_returns_recent_tap_hint_en, Res.string.pos_w18_returns_recent_tap_hint_ar)
                                        } else {
                                            posText(Res.string.pos_w18_returns_receipt_input_helper_en, Res.string.pos_w18_returns_receipt_input_helper_ar)
                                        },
                                    )
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submitReceiptLookup() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (loadingRecentReceipts && allCandidates.isEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = tokens.brand.action,
                                    )
                                    Text(
                                        posText(Res.string.pos_w18_returns_recent_loading_en, Res.string.pos_w18_returns_recent_loading_ar),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.text.secondary,
                                    )
                                }
                            } else if (allCandidates.isNotEmpty()) {
                                Text(
                                    posText(Res.string.pos_w18_returns_recent_receipts_heading_en, Res.string.pos_w18_returns_recent_receipts_heading_ar),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.text.secondary,
                                )
                                if (filteredCandidates.isEmpty()) {
                                    Text(
                                        posText(Res.string.pos_w18_returns_recent_no_match_en, Res.string.pos_w18_returns_recent_no_match_ar),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.text.secondary,
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 260.dp)
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        filteredCandidates.forEach { candidate ->
                                            Surface(
                                                onClick = { submitReceiptRef(candidate.saleId.value) },
                                                enabled = !localBusy && !state.formFrozen,
                                                color = tokens.surface.card,
                                                shape = RoundedCornerShape(tokens.radius.xl),
                                                border = BorderStroke(1.dp, tokens.border.default),
                                                modifier = Modifier.fillMaxWidth().visibleKeyboardFocus(),
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Surface(color = tokens.brand.container, shape = RoundedCornerShape(10.dp)) {
                                                        PosIcon(
                                                            Glyph.ORDER,
                                                            tint = tokens.brand.action,
                                                            modifier = Modifier.padding(8.dp).size(16.dp),
                                                        )
                                                    }
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                                    ) {
                                                        Text(
                                                            text = candidate.title,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = tokens.text.primary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        candidate.subtitle?.let { sub ->
                                                            Text(
                                                                text = sub,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = tokens.text.secondary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                    candidate.status?.let { st ->
                                                        StatusPill(text = st, info = true)
                                                    }
                                                    PosIcon(Glyph.CHEVRON_RIGHT, tint = tokens.text.secondary, size = 16.dp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (customerReceiptsOnly) {
            CustomerReceiptLookupFields(
                currentSearch = state.search,
                enabled = !localBusy && !state.formFrozen,
                onLookup = { selector ->
                    controller.changeSearch(selector, token)
                    controller.refresh(token)
                },
            )
        }
        if (state.workflow == LocalWorkflow.RECEIVING) {
            LocalReceivingQuickControls(
                currentSearch = state.search,
                enabled = !localBusy && !state.formFrozen,
                onApplySelector = { selector -> controller.applyQuickSelector(selector, token) },
                canReceiveDelivery = uiHints.canReceiveDelivery,
                canViewDocuments = uiHints.canViewPurchasingDocuments,
                loadChoices = { kind, cursor, supplier -> controller.receivingChoices(kind, cursor, supplier, token) },
            )
        }
        if (state.workflow == LocalWorkflow.INVENTORY) {
            val openStockReceiving: (() -> Unit)? = if (modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
                LocalWorkflow.RECEIVING in workflows
            ) {
                { runtime.openDestination(AppRoute.StockReceiving, token) }
            } else null
            LocalInventoryQuickControls(
                section = state.inventorySection,
                stockTransfersOnly = stockTransfersOnly,
                currentSearch = state.search,
                enabled = !localBusy && !state.formFrozen,
                onSelectSection = { controller.selectInventory(it, token) },
                onApplySelector = { selector -> controller.applyQuickSelector(selector, token) },
                showSections = showSections,
                uiHints = uiHints,
                onOpenReceiving = openStockReceiving,
            )
        }

        // Purchasing: ONLY ONE flat Level-1 PosTabBar (ZERO Level-2 chip bar, ZERO Level-3 sunken display filter bar).
        if (state.workflow == LocalWorkflow.PURCHASING && showSections) {
            if (!supplierOnly && !invoiceOnly) {
                val primaryTabs = listOf(
                    PosTabItem("suppliers", posText(Res.string.pos_w12_b4_purchasing_tab_suppliers_en, Res.string.pos_w12_b4_purchasing_tab_suppliers_ar)),
                    PosTabItem("orders", posText(Res.string.pos_w18_purchasing_tab_orders_en, Res.string.pos_w18_purchasing_tab_orders_ar)),
                    PosTabItem("invoices", posText(Res.string.pos_w18_purchasing_tab_invoices_en, Res.string.pos_w18_purchasing_tab_invoices_ar)),
                    PosTabItem("payables", posText(Res.string.pos_w18_purchasing_tab_payables_en, Res.string.pos_w18_purchasing_tab_payables_ar)),
                )
                val activeSection = state.purchasingQuery.section
                val selectedPrimaryIndex = when (activeSection) {
                    LocalPurchasingSection.SUPPLIERS -> 0
                    LocalPurchasingSection.ORDERS -> 1
                    LocalPurchasingSection.INVOICES, LocalPurchasingSection.DOCUMENTS -> 2
                    LocalPurchasingSection.PAYABLES -> 3
                    else -> 0
                }
                PosTabBar(
                    tabs = primaryTabs,
                    selectedIndex = selectedPrimaryIndex,
                    onSelect = { idx ->
                        if (localBusy || state.formFrozen) return@PosTabBar
                        when (idx) {
                            0 -> openPurchasingSection(LocalPurchasingSection.SUPPLIERS)
                            1 -> openPurchasingSection(LocalPurchasingSection.ORDERS)
                            2 -> openPurchasingSection(LocalPurchasingSection.INVOICES)
                            3 -> openPurchasingSection(LocalPurchasingSection.PAYABLES)
                        }
                    },
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.PURCHASING_TABS),
                )
            } else if (purchasingSections.size > 1) {
                val tabs = purchasingSections.map { sec ->
                    PosTabItem(id = sec.name, label = purchasingSectionLabel(sec))
                }
                PosTabBar(
                    tabs = tabs,
                    selectedIndex = purchasingSections.indexOf(state.purchasingQuery.section).coerceAtLeast(0),
                    onSelect = { idx ->
                        if (localBusy || state.formFrozen) return@PosTabBar
                        purchasingSections.getOrNull(idx)?.let(::openPurchasingSection)
                    },
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.PURCHASING_TABS),
                )
            }
        }

        val searchLabel = if (requiresSaleUuidLookup) copy(Copy.LOCAL_SEARCH) else when (state.workflow) {
            LocalWorkflow.CASH -> posText(Res.string.pos_workflow_search_drawers_or_shifts_en, Res.string.pos_workflow_search_drawers_or_shifts_ar)
            LocalWorkflow.RECEIVING -> posText(Res.string.pos_workflow_search_deliveries_suppliers_or_seria_en, Res.string.pos_workflow_search_deliveries_suppliers_or_seria_ar)
            LocalWorkflow.RETURNS -> posText(Res.string.pos_workflow_search_by_receipt_or_return_number_en, Res.string.pos_workflow_search_by_receipt_or_return_number_ar)
            LocalWorkflow.INVENTORY -> posText(Res.string.pos_workflow_search_stock_sku_or_warehouse_en, Res.string.pos_workflow_search_stock_sku_or_warehouse_ar)
            LocalWorkflow.PURCHASING -> posText(Res.string.pos_workflow_search_suppliers_pos_or_invoices_en, Res.string.pos_workflow_search_suppliers_pos_or_invoices_ar)
            LocalWorkflow.EXCEPTIONS -> posText(Res.string.pos_workflow_search_exceptions_variances_or_ids_en, Res.string.pos_workflow_search_exceptions_variances_or_ids_ar)
            LocalWorkflow.CATALOG -> posText(Res.string.pos_workflow_search_catalog_products_en, Res.string.pos_workflow_search_catalog_products_ar)
            LocalWorkflow.ORDERS -> posText(Res.string.pos_workflow_search_orders_en, Res.string.pos_workflow_search_orders_ar)
            LocalWorkflow.CHECKOUT -> posText(Res.string.pos_workflow_search_checkout_en, Res.string.pos_workflow_search_checkout_ar)
            LocalWorkflow.SETUP -> posText(Res.string.pos_w12_b4_search_setup_label_en, Res.string.pos_w12_b4_search_setup_label_ar)
            else -> copy(Copy.LOCAL_SEARCH)
        }
        val searchPlaceholder = language.text(
            when (state.workflow) {
                LocalWorkflow.ORDERS -> posLocalText(Res.string.pos_workflow_order_number_or_customer_en, Res.string.pos_workflow_order_number_or_customer_ar)
                LocalWorkflow.RETURNS -> posLocalText(Res.string.pos_workflow_receipt_or_return_number_en, Res.string.pos_workflow_receipt_or_return_number_ar)
                LocalWorkflow.RECEIVING -> posLocalText(Res.string.pos_workflow_delivery_or_serial_number_en, Res.string.pos_workflow_delivery_or_serial_number_ar)
                LocalWorkflow.PURCHASING -> posLocalText(Res.string.pos_workflow_supplier_name_or_invoice_en, Res.string.pos_workflow_supplier_name_or_invoice_ar)
                LocalWorkflow.INVENTORY -> posLocalText(Res.string.pos_workflow_item_name_barcode_or_sku_en, Res.string.pos_workflow_item_name_barcode_or_sku_ar)
                LocalWorkflow.CATALOG -> posLocalText(Res.string.pos_workflow_product_name_or_barcode_en, Res.string.pos_workflow_product_name_or_barcode_ar)
                LocalWorkflow.CASH -> posLocalText(Res.string.pos_workflow_shift_or_register_id_en, Res.string.pos_workflow_shift_or_register_id_ar)
                LocalWorkflow.EXCEPTIONS -> posLocalText(Res.string.pos_workflow_exception_id_status_or_amount_en, Res.string.pos_workflow_exception_id_status_or_amount_ar)
                LocalWorkflow.CHECKOUT -> posLocalText(Res.string.pos_workflow_product_barcode_or_order_number_en, Res.string.pos_workflow_product_barcode_or_order_number_ar)
                LocalWorkflow.SETUP -> posLocalText(Res.string.pos_w12_b4_search_setup_placeholder_en, Res.string.pos_w12_b4_search_setup_placeholder_ar)
                else -> posLocalText(Res.string.pos_workflow_search_records_en, Res.string.pos_workflow_search_records_ar)
            },
        )
        val isCashIdLookup = state.workflow == LocalWorkflow.CASH && state.cashQuery.section != LocalCashSection.MY_CASH
        val isReturnsWorkflow = state.workflow == LocalWorkflow.RETURNS
        val isExceptionsWorkflow = state.workflow == LocalWorkflow.EXCEPTIONS
        val needsExplicitLookup = paymentCorrectionsOnly || customerReceiptsOnly ||
            isCashIdLookup || isReturnsWorkflow || isExceptionsWorkflow ||
            state.search.contains(':') || state.search.startsWith("arrival2")
        val hasOpenForm = state.form != null
        LaunchedEffect(state.search, state.workflow, state.cashQuery.section, needsExplicitLookup, localBusy, state.formFrozen, hasOpenForm) {
            if (state.search == searchUiState.lastWorkflowAutoSearch) return@LaunchedEffect
            if (needsExplicitLookup) {
                searchUiState.lastWorkflowAutoSearch = state.search
                return@LaunchedEffect
            }
            if (localBusy || state.formFrozen || hasOpenForm) return@LaunchedEffect
            delay(350)
            searchUiState.lastWorkflowAutoSearch = state.search
            controller.refresh(token)
        }
        val searchEnabled = !localBusy && !state.formFrozen && !(state.workflow == LocalWorkflow.INVENTORY &&
            state.inventorySection == LocalInventorySection.SETUP)

        val searchInputField: @Composable (Modifier) -> Unit = { fieldModifier ->
            OutlinedTextField(
                value = state.search,
                onValueChange = {
                    searchUiState.searchValidationError = null
                    if (requiresSaleUuidLookup) searchUiState.workflowScanBanner = null
                    controller.changeSearch(it, token)
                },
                enabled = searchEnabled,
                isError = searchUiState.searchValidationError != null,
                singleLine = true,
                shape = RoundedCornerShape(tokens.radius.xl),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = tokens.surface.card,
                    unfocusedContainerColor = tokens.surface.card,
                    disabledContainerColor = tokens.surface.sunken,
                    focusedBorderColor = tokens.brand.action,
                    unfocusedBorderColor = tokens.border.default,
                    disabledBorderColor = tokens.border.subtle,
                ),
                label = { Text(searchLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                placeholder = { Text(searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis, color = tokens.text.muted) },
                leadingIcon = { PosIcon(Glyph.SEARCH, tint = tokens.text.secondary, size = 18.dp) },
                trailingIcon = if (state.search.isNotEmpty() && searchEnabled) {
                    {
                        IconButton(
                            onClick = {
                                searchUiState.searchValidationError = null
                                searchUiState.workflowScanBanner = null
                                val wasStructured = state.search.contains(':') || state.search.startsWith("arrival2")
                                if (wasStructured && state.workflow in setOf(LocalWorkflow.ORDERS, LocalWorkflow.INVENTORY, LocalWorkflow.RECEIVING)) {
                                    controller.applyQuickSelector("", token)
                                } else {
                                    controller.changeSearch("", token)
                                    if (needsExplicitLookup) controller.refresh(token)
                                }
                            },
                            modifier = Modifier.touchTarget(),
                        ) {
                            PosIcon(
                                glyph = Glyph.CLOSE,
                                description = posText(Res.string.pos_w17_records_clear_search_en, Res.string.pos_w17_records_clear_search_ar),
                                tint = tokens.text.secondary,
                                size = 18.dp,
                            )
                        }
                    }
                } else null,
                supportingText = searchUiState.searchValidationError?.let { err ->
                    { Text(err, color = tokens.status.danger.text) }
                } ?: if (invoiceMatchingOnly) ({
                    Text(posText(Res.string.pos_workflow_select_a_captured_invoice_before_mat_en, Res.string.pos_workflow_select_a_captured_invoice_before_mat_ar))
                }) else if (invoiceCaptureOnly) ({
                    Text(posText(Res.string.pos_workflow_browse_invoices_to_capture_without_a_en, Res.string.pos_workflow_browse_invoices_to_capture_without_a_ar))
                }) else if (customerReceiptsOnly || paymentCorrectionsOnly) ({
                    Text(posText(Res.string.pos_workflow_find_by_sale_reference_en, Res.string.pos_workflow_find_by_sale_reference_ar))
                }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitWorkflowSearch() }),
                modifier = fieldModifier
                    .then(
                        if (state.workflow == LocalWorkflow.INVENTORY) {
                            Modifier.spotlightAnchor(TrainingAnchorIds.STOCK_SEARCH)
                        } else {
                            Modifier
                        },
                    )
                    .testTag(PosTestTags.WORKFLOW_SEARCH_INPUT).focusRequester(searchFocus)
                    .onFocusChanged { if (!it.isFocused) searchUiState.searchEnterHeld = false }
                    .onPreviewKeyEvent { event ->
                        if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                            when (event.type) {
                                KeyEventType.KeyDown -> {
                                    if (!searchUiState.searchEnterHeld) {
                                        searchUiState.searchEnterHeld = true
                                        submitWorkflowSearch()
                                    }
                                    true
                                }
                                KeyEventType.KeyUp -> {
                                    searchUiState.searchEnterHeld = false
                                    true
                                }
                                else -> false
                            }
                        } else false
                    },
            )
        }

        // Inline Exceptions category dropdown (replaces deleted Level-2 PosTabBar)
        val exceptionsFilterDropdown: (@Composable (Modifier) -> Unit)? = if (state.workflow == LocalWorkflow.EXCEPTIONS) {
            { ddModifier ->
                val activeExceptionFilter = state.search.trim().lowercase()
                val options = listOf(
                    PosDropdownOption("", posText(Res.string.pos_workflow_all_exceptions_en, Res.string.pos_workflow_all_exceptions_ar)),
                    PosDropdownOption("cash", posText(Res.string.pos_workflow_cash_variances_en, Res.string.pos_workflow_cash_variances_ar)),
                    PosDropdownOption("payments", posText(Res.string.pos_workflow_payments_refunds_en, Res.string.pos_workflow_payments_refunds_ar)),
                    PosDropdownOption("orders", posText(Res.string.pos_workflow_orders_claims_en, Res.string.pos_workflow_orders_claims_ar)),
                )
                val selectedCode = when (activeExceptionFilter) {
                    "", "all" -> ""
                    "cash", "payments", "orders" -> activeExceptionFilter
                    else -> null
                }
                PosDropdownField(
                    selected = selectedCode,
                    options = options,
                    onSelect = { code ->
                        controller.changeSearch(code, token)
                        controller.refresh(token)
                    },
                    label = posText(Res.string.pos_w18_exceptions_filter_label_en, Res.string.pos_w18_exceptions_filter_label_ar),
                    placeholder = posText(Res.string.pos_workflow_all_exceptions_en, Res.string.pos_workflow_all_exceptions_ar),
                    enabled = !localBusy && !state.formFrozen,
                    modifier = ddModifier,
                )
            }
        } else null

        // Inline Receiving filter dropdown (replaces deleted Level-2 PosTabBar)
        val receivingFilterDropdown: (@Composable (Modifier) -> Unit)? = if (state.workflow == LocalWorkflow.RECEIVING) {
            { ddModifier ->
                val options = listOf(
                    PosDropdownOption(
                        ReceivingLookupMode.ALL_DELIVERIES,
                        posText(Res.string.pos_workflow_all_deliveries_en, Res.string.pos_workflow_all_deliveries_ar),
                    ),
                    PosDropdownOption(
                        ReceivingLookupMode.UNPRICED_ARRIVALS,
                        posText(Res.string.pos_workflow_unpriced_arrivals_en, Res.string.pos_workflow_unpriced_arrivals_ar),
                    ),
                )
                val selectedMode = when {
                    state.search == "arrivals2" -> ReceivingLookupMode.UNPRICED_ARRIVALS
                    state.search.isBlank() -> ReceivingLookupMode.ALL_DELIVERIES
                    else -> null
                }
                PosDropdownField(
                    selected = selectedMode,
                    options = options,
                    onSelect = { chosen ->
                        controller.applyQuickSelector(
                            if (chosen == ReceivingLookupMode.UNPRICED_ARRIVALS) "arrivals2" else "",
                            token,
                        )
                    },
                    label = posText(Res.string.pos_w18_receiving_filter_label_en, Res.string.pos_w18_receiving_filter_label_ar),
                    placeholder = posText(Res.string.pos_workflow_all_deliveries_en, Res.string.pos_workflow_all_deliveries_ar),
                    enabled = !localBusy && !state.formFrozen,
                    modifier = ddModifier,
                )
            }
        } else null

        // Inline Purchasing controls (inside search row — ZERO stacked Level-2/Level-3 bars)
        val purchasingInlineControls: (@Composable () -> Unit)? = if (state.workflow == LocalWorkflow.PURCHASING) {
            {
                val activeSection = state.purchasingQuery.section
                val controlsEnabled = !localBusy && !state.formFrozen
                if (!supplierOnly && !invoiceOnly && activeSection == LocalPurchasingSection.ORDERS && LocalWorkflow.RECEIVING in workflows) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_workflow_receive_delivery_en, Res.string.pos_workflow_receive_delivery_ar),
                        onClick = { runtime.openDestination(AppRoute.PurchasingReceiving, token) },
                        enabled = controlsEnabled,
                        glyph = Glyph.TRUCK,
                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.PURCHASING_RECEIVING),
                    )
                }
                if (!supplierOnly && !invoiceOnly && activeSection == LocalPurchasingSection.INVOICES && uiHints.canViewPurchasingDocuments) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w18_purchasing_upload_document_en, Res.string.pos_w18_purchasing_upload_document_ar),
                        onClick = { openPurchasingSection(LocalPurchasingSection.DOCUMENTS) },
                        enabled = controlsEnabled,
                        glyph = Glyph.UPLOAD,
                    )
                } else if (!supplierOnly && !invoiceOnly && activeSection == LocalPurchasingSection.DOCUMENTS) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w18_purchasing_back_to_invoices_en, Res.string.pos_w18_purchasing_back_to_invoices_ar),
                        onClick = { openPurchasingSection(LocalPurchasingSection.INVOICES) },
                        enabled = controlsEnabled,
                        glyph = Glyph.BACK,
                    )
                }
                if (!supplierOnly && uiHints.canViewInventoryCosts) {
                    PosChip(
                        selected = state.purchasingQuery.includeCosts,
                        enabled = controlsEnabled,
                        onClick = {
                            controller.selectPurchasing(
                                state.purchasingQuery.copy(includeCosts = !state.purchasingQuery.includeCosts),
                                token,
                            )
                        },
                        label = posText(Res.string.pos_workflow_include_costs_en, Res.string.pos_workflow_include_costs_ar),
                    )
                }
                val moreMenuSections = remember(purchasingNicheSections, uiHints.canViewPurchasingDocuments) {
                    buildList {
                        if (uiHints.canViewPurchasingDocuments) add(LocalPurchasingSection.DOCUMENTS)
                        addAll(purchasingNicheSections)
                    }
                }
                if (showSections && !supplierOnly && !invoiceOnly && moreMenuSections.isNotEmpty()) {
                    Box {
                        var moreExpanded by remember { mutableStateOf(false) }
                        val inNiche = activeSection in purchasingNicheSections
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w12_b4_purchasing_more_en, Res.string.pos_w12_b4_purchasing_more_ar),
                            onClick = { moreExpanded = true },
                            enabled = controlsEnabled,
                            glyph = Glyph.CHEVRON_DOWN,
                        )
                        DropdownMenu(
                            expanded = moreExpanded,
                            onDismissRequest = { moreExpanded = false },
                        ) {
                            moreMenuSections.forEach { section ->
                                val isCurrent = activeSection == section
                                DropdownMenuItem(
                                    text = { Text(purchasingSectionLabel(section)) },
                                    trailingIcon = if (isCurrent) ({
                                        PosIcon(Glyph.CHECK, tint = tokens.brand.action, size = 16.dp)
                                    }) else null,
                                    enabled = controlsEnabled,
                                    onClick = {
                                        moreExpanded = false
                                        openPurchasingSection(section)
                                    },
                                )
                            }
                            if (inNiche) {
                                DropdownMenuItem(
                                    text = { Text(posText(Res.string.pos_w12_b4_purchasing_tab_suppliers_en, Res.string.pos_w12_b4_purchasing_tab_suppliers_ar)) },
                                    enabled = controlsEnabled,
                                    onClick = {
                                        moreExpanded = false
                                        openPurchasingSection(LocalPurchasingSection.SUPPLIERS)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        } else null

        val trailingLookupTrigger: @Composable () -> Unit = {
            when (state.workflow) {
                LocalWorkflow.ORDERS -> LocalOrdersLookupTriggerAndSheet(
                    currentSearch = state.search,
                    enabled = !localBusy && !state.formFrozen,
                    onApplySelector = { controller.applyQuickSelector(it, token) },
                    uiHints = uiHints,
                )
                LocalWorkflow.INVENTORY -> LocalInventoryLookupTriggerAndSheet(
                    section = state.inventorySection,
                    stockTransfersOnly = stockTransfersOnly,
                    currentSearch = state.search,
                    enabled = !localBusy && !state.formFrozen,
                    showSections = showSections,
                    uiHints = uiHints,
                    onSelectSection = { controller.selectInventory(it, token) },
                    onApplySelector = { controller.applyQuickSelector(it, token) },
                )
                LocalWorkflow.RECEIVING -> LocalReceivingLookupTriggerAndSheet(
                    currentSearch = state.search,
                    enabled = !localBusy && !state.formFrozen,
                    onApplySelector = { controller.applyQuickSelector(it, token) },
                )
                else -> Unit
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val inlineRowWide = !compact && maxWidth >= 680.dp
            val showLiveSyncOnRow = !compact && !needsExplicitLookup &&
                (state.workflow != LocalWorkflow.PURCHASING || maxWidth >= 980.dp)
            if (inlineRowWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    searchInputField(Modifier.weight(1f))
                    exceptionsFilterDropdown?.invoke(Modifier.width(210.dp))
                    receivingFilterDropdown?.invoke(Modifier.width(210.dp))
                    purchasingInlineControls?.invoke()
                    trailingLookupTrigger()
                    if (needsExplicitLookup) {
                        PosSecondaryButton(
                            text = copy(Copy.REFRESH),
                            onClick = { submitWorkflowSearch() },
                            enabled = !localBusy && !state.formFrozen,
                            glyph = Glyph.REFRESH,
                        )
                    } else if (showLiveSyncOnRow) {
                        LiveSyncStatusPill(
                            readProblem = state.readProblem,
                            sessionProblem = runtimePresentation.sessionProblem,
                            working = state.working,
                            onlineText = posText(
                                Res.string.pos_workflow_live_auto_sync_en,
                                Res.string.pos_workflow_live_auto_sync_ar,
                            ),
                            wasOffline = state.reconnectingFromOffline,
                        )
                    }
                    if (state.reference != null) {
                        PosSecondaryButton(
                            text = if (paymentCorrectionsOnly) posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar)
                            else if (state.managerOrderContext) posText(Res.string.pos_workflow_clear_target_en, Res.string.pos_workflow_clear_target_ar)
                            else copy(Copy.ALL_RECORDS),
                            onClick = { controller.selectRecord(null, token) },
                            enabled = !localBusy && !state.formFrozen,
                            glyph = Glyph.CLOSE,
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        searchInputField(Modifier.weight(1f))
                        trailingLookupTrigger()
                        if (needsExplicitLookup) {
                            PosSecondaryButton(
                                text = copy(Copy.REFRESH),
                                onClick = { submitWorkflowSearch() },
                                enabled = !localBusy && !state.formFrozen,
                                glyph = Glyph.REFRESH,
                            )
                        }
                    }
                    exceptionsFilterDropdown?.invoke(Modifier.fillMaxWidth())
                    receivingFilterDropdown?.invoke(Modifier.fillMaxWidth())
                    if (purchasingInlineControls != null || state.reference != null) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            purchasingInlineControls?.invoke()
                            if (state.reference != null) {
                                PosSecondaryButton(
                                    text = if (paymentCorrectionsOnly) posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar)
                                    else if (state.managerOrderContext) posText(Res.string.pos_workflow_clear_target_en, Res.string.pos_workflow_clear_target_ar)
                                    else copy(Copy.ALL_RECORDS),
                                    onClick = { controller.selectRecord(null, token) },
                                    enabled = !localBusy && !state.formFrozen,
                                    glyph = Glyph.CLOSE,
                                )
                            }
                        }
                    }
                }
            }
        }
        searchUiState.workflowScanBanner?.let { (message, caution) ->
            Notice(
                message,
                caution = caution,
                modifier = Modifier.semantics {
                    liveRegion = if (caution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                },
                code = "POS-OPS-040",
                screen = "workflow.search.and.filters.section",
            )
        }
    }
}
