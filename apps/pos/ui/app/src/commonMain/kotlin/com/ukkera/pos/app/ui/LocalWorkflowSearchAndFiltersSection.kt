package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalReturnSection
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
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
import com.ukkera.pos.app.resources.*
import kotlinx.coroutines.delay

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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeading(
                modePolicy.headerTitle?.let { posText(it) }
                    ?: (if (areaRoot) null else destinationSectionTitle(state)) ?: workflowTitle(state.workflow),
                modePolicy.headerSubtitle?.let { posText(it) },
            )
            if (area == AppArea.CASHIER && registerRecovery && policyFiltered) {
                OutlinedButton(
                    onClick = {
                        if (state.reference != null) controller.selectRecord(null, token)
                        onExitRegisterRecovery()
                    },
                    enabled = !localBusy && state.form == null,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_workflow_back_to_fast_register_en, Res.string.pos_workflow_back_to_fast_register_ar))
                }
            }
            val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
            if (area == AppArea.SETUP && !warehouseOnly && uiHints.canOpenSetupClosure) OutlinedButton(
                onClick = { runtime.navigate(NavigationAction.Push(AppRoute.SetupClosure), token) },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(posText(Res.string.pos_setup_installed_setup_acknowledgement_chec_en, Res.string.pos_setup_installed_setup_acknowledgement_chec_ar))
            }
            modePolicy.modeNotice?.let { Notice(posText(it)) }
            if (state.attachmentReviewRequired) {
                Notice(
                    language.text(
                        if (state.workflow == LocalWorkflow.PURCHASING && state.purchasingQuery.section == LocalPurchasingSection.DOCUMENTS)
                            posLocalText(Res.string.pos_workflow_session_renewed_private_unsaved_docu_en, Res.string.pos_workflow_session_renewed_private_unsaved_docu_ar)
                        else posLocalText(Res.string.pos_workflow_session_renewed_your_draft_and_origi_en, Res.string.pos_workflow_session_renewed_your_draft_and_origi_ar),
                    ),
                    caution = true, code = "POS-OPS-042", screen = "workflow.search.and.filters.section")
                OutlinedButton(
                    onClick = { controller.reviewAttachment(token) },
                    enabled = !state.working,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_workflow_reload_current_access_and_saved_requ_en, Res.string.pos_workflow_reload_current_access_and_saved_requ_ar))
                }
                state.formInput?.let { input ->
                    if (state.readProblem == LocalServiceProblem.INVALID_INPUT) Notice(
                        posResolvedText(language, Res.string.pos_workflow_the_current_form_or_its_source_rows_en, Res.string.pos_workflow_the_current_form_or_its_source_rows_ar),
                        caution = true, code = "POS-OPS-041", screen = "workflow.search.and.filters.section")
                    OutlinedButton(
                        onClick = {
                            if (input.dirty) onRequestDiscardForm() else controller.discardForm(token)
                        },
                        enabled = !state.working && state.operationId == null,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(posResolvedText(language, Res.string.pos_workflow_discard_unsaved_input_en, Res.string.pos_workflow_discard_unsaved_input_ar))
                    }
                }
            }
            // Links to the area's other screens, never tabs: the heading already names this one and
            // Back returns to the first. Restricted modes keep their in-place selection.
            val destinations = when {
                !policyFiltered -> if (workflows.size > 1) workflows else emptyList()
                else -> workflows.filter { it != state.workflow && (areaRoot || it != workflows.first()) }
            }
            if (state.workflow == LocalWorkflow.ORDERS && policyFiltered) {
                LocalOrdersQuickControls(
                    currentSearch = state.search,
                    enabled = !localBusy && state.form == null && !state.formFrozen,
                    onApplySelector = { controller.applyQuickSelector(it, token) },
                    uiHints = uiHints,
                    views = if (destinations.isEmpty()) null else ({
                        Box {
                            var expanded by remember { mutableStateOf(false) }
                            PosChip(
                                selected = expanded,
                                enabled = !localBusy && state.form == null && !state.formFrozen,
                                onClick = { expanded = true },
                                label = posText(Res.string.pos_workflow_views_dropdown_en, Res.string.pos_workflow_views_dropdown_ar),
                                leadingGlyph = Glyph.CHEVRON_DOWN,
                            )
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                destinations.forEach { destination ->
                                    DropdownMenuItem(
                                        text = { Text(workflowTitle(destination)) },
                                        enabled = !localBusy && state.form == null && !state.formFrozen,
                                        onClick = {
                                            expanded = false
                                            openWorkflow(destination)
                                        },
                                    )
                                }
                            }
                        }
                    }),
                )
            } else if (destinations.isNotEmpty() && !(policyFiltered && state.workflow == LocalWorkflow.FOOD)) {
                if (compact) PosChip(
                    selected = searchUiState.showCompactSections,
                    enabled = !localBusy && state.form == null && !state.formFrozen,
                    onClick = { searchUiState.showCompactSections = !searchUiState.showCompactSections },
                    label = posText(Res.string.pos_workflow_more_filters_sections_en, Res.string.pos_workflow_more_filters_sections_ar),
                    leadingGlyph = if (searchUiState.showCompactSections) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                )
                if (destinations.isNotEmpty() && (!compact || searchUiState.showCompactSections)) Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    destinations.forEach { workflow ->
                        val enabled = !localBusy && state.form == null && !state.formFrozen
                        val open = {
                            searchUiState.showCompactSections = false
                            openWorkflow(workflow)
                        }
                        PosChip(
                            selected = !policyFiltered && state.workflow == workflow,
                            enabled = enabled,
                            onClick = open,
                            label = workflowTitle(workflow),
                        )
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
) {
    val language = LocalAppLanguage.current
    val peripheralConfig by runtime.dependencies.peripherals.config.collectAsState()
    val supplierOnly = modePolicy.mode == LocalSessionWorkspaceMode.SUPPLIER_ONLY
    val invoiceOnly = modePolicy.isInvoiceOnly
    val invoiceCaptureOnly = modePolicy.mode == LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY
    val invoiceMatchingOnly = modePolicy.mode == LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY
    val stockTransfersOnly = modePolicy.mode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY
    val paymentCorrectionsOnly = modePolicy.mode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY
    val customerReceiptsOnly = modePolicy.mode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY
    val showSections = modePolicy.mode != LocalSessionWorkspaceMode.POLICY_FILTERED || areaRoot

    val requiresSaleUuidLookup =
        (state.workflow == LocalWorkflow.RETURNS && state.returnQuery.section == LocalReturnSection.RECEIPTS) ||
            customerReceiptsOnly || paymentCorrectionsOnly
    var pickingSaleForCorrection by remember(state.workflow, paymentCorrectionsOnly) { mutableStateOf(false) }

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

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.workflow == LocalWorkflow.CASH) {
            val hasOpenCashSession = state.page?.records?.any {
                it.reference.kind == LocalRecordKind.CASH_SESSION &&
                    it.status?.english.equals("OPEN", ignoreCase = true)
            } == true
            val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
            LocalCashControls(
                query = state.cashQuery,
                enabled = !localBusy && !state.formFrozen,
                select = {
                    if (modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED && it.section != state.cashQuery.section)
                        runtime.navigate(NavigationAction.Push(AppRoute.CashSection(it.section, it.closeToSafe, it.showCounts)), token)
                    else controller.selectCash(it, token)
                },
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
        if (state.workflow == LocalWorkflow.RETURNS) {
            val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
            val returnSections = if (customerReceiptsOnly) {
                listOf(LocalReturnSection.RECEIPTS)
            } else {
                buildList {
                    if (uiHints.canViewReturnCases) add(LocalReturnSection.CASES)
                    if (uiHints.canViewReturnReceipts) add(LocalReturnSection.RECEIPTS)
                }.ifEmpty { listOf(state.returnQuery.section) }
            }
            if (returnSections.size > 1 || customerReceiptsOnly) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                returnSections.forEach { section ->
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
            Text(
                language.text(
                    if (customerReceiptsOnly)
                        posLocalText(Res.string.pos_workflow_inspect_original_counter_receipt_rec_en, Res.string.pos_workflow_inspect_original_counter_receipt_rec_ar)
                    else if (state.returnQuery.section == LocalReturnSection.RECEIPTS)
                        posLocalText(Res.string.pos_workflow_enter_the_original_sale_id_below_to_en, Res.string.pos_workflow_enter_the_original_sale_id_below_to_ar)
                    else posLocalText(Res.string.pos_workflow_eligibility_is_verified_before_any_r_en, Res.string.pos_workflow_eligibility_is_verified_before_any_r_ar),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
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
            val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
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
            LocalInventoryQuickControls(
                section = state.inventorySection,
                stockTransfersOnly = stockTransfersOnly,
                currentSearch = state.search,
                enabled = !localBusy && !state.formFrozen,
                onSelectSection = {
                    if (modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED && state.reference == null) {
                        if (it != state.inventorySection) runtime.navigate(NavigationAction.Push(AppRoute.StockSection(it)), token)
                    }
                    else controller.selectInventory(it, token)
                },
                onApplySelector = { selector -> controller.applyQuickSelector(selector, token) },
                showSections = showSections,
                uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL,
            )
        }
        if (state.workflow == LocalWorkflow.PURCHASING) {
            val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
            fun openPurchasing(section: LocalPurchasingSection) {
                if (section == state.purchasingQuery.section) return
                if (modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED)
                    runtime.navigate(NavigationAction.Push(AppRoute.PurchaseSection(section, state.purchasingQuery.includeCosts)), token)
                else controller.selectPurchasing(state.purchasingQuery.copy(section = section), token)
            }
            val purchasingSections = when {
                invoiceOnly -> invoiceUiSections
                supplierOnly -> listOf(LocalPurchasingSection.SUPPLIERS)
                else -> LocalPurchasingSection.entries.filter { section ->
                    when (section) {
                        LocalPurchasingSection.DOCUMENTS -> uiHints.canViewPurchasingDocuments
                        else -> true
                    }
                }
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
            val purchasingSectionLabel: @Composable (LocalPurchasingSection) -> String = { section ->
                when {
                    section == LocalPurchasingSection.ORDERS && invoiceCaptureOnly ->
                        posText(Res.string.pos_workflow_existing_po_context_en, Res.string.pos_workflow_existing_po_context_ar)
                    section == LocalPurchasingSection.ORDERS && invoiceMatchingOnly ->
                        posText(Res.string.pos_workflow_purchase_orders_read_only_en, Res.string.pos_workflow_purchase_orders_read_only_ar)
                    else -> purchasingSectionTitle(section)
                }
            }
            if (showSections) FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                primaryPurchasingSections.forEach { section ->
                    PosChip(
                        selected = state.purchasingQuery.section == section,
                        enabled = !localBusy && !state.formFrozen,
                        onClick = { openPurchasing(section) },
                        label = purchasingSectionLabel(section),
                    )
                }
                if (secondaryPurchasingSections.isNotEmpty()) {
                    val remainingCount = secondaryPurchasingSections.size
                    PosChip(
                        selected = searchUiState.showAllPurchasingSections,
                        enabled = !localBusy && !state.formFrozen,
                        onClick = { searchUiState.showAllPurchasingSections = !searchUiState.showAllPurchasingSections },
                        label = if (searchUiState.showAllPurchasingSections) {
                            posText(Res.string.pos_workflow_fewer_purchasing_en, Res.string.pos_workflow_fewer_purchasing_ar)
                        } else {
                            posText(Res.string.pos_workflow_more_purchasing_en, Res.string.pos_workflow_more_purchasing_ar, remainingCount, language.digits(remainingCount.toString()))
                        },
                        leadingGlyph = if (searchUiState.showAllPurchasingSections) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                    )
                }
            }
            if (showSections && searchUiState.showAllPurchasingSections && secondaryPurchasingSections.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    secondaryPurchasingSections.forEach { section ->
                        PosChip(
                            selected = state.purchasingQuery.section == section,
                            enabled = !localBusy && !state.formFrozen,
                            onClick = { openPurchasing(section) },
                            label = purchasingSectionLabel(section),
                        )
                    }
                }
            }
            if (!supplierOnly && uiHints.canViewInventoryCosts) {
                Surface(
                    color = SurfaceSubtle,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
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
        val isCashIdLookup = state.workflow == LocalWorkflow.CASH && state.cashQuery.section != LocalCashSection.MY_CASH
        val isReturnsWorkflow = state.workflow == LocalWorkflow.RETURNS
        val isExceptionsWorkflow = state.workflow == LocalWorkflow.EXCEPTIONS
        val needsExplicitLookup = paymentCorrectionsOnly || customerReceiptsOnly ||
            isCashIdLookup || isReturnsWorkflow || isExceptionsWorkflow ||
            state.search.contains(':') || state.search.startsWith("arrival2")
        // Automatic debounced search for free-text browsing workflows only; ID-lookup workflows
        // (RETURNS, non-MY_CASH CASH, EXCEPTIONS, prefixed selectors) wait for explicit submit/Refresh
        // so typing a UUID never flashes premature INVALID_INPUT errors.
        LaunchedEffect(state.search, state.workflow, state.cashQuery.section, needsExplicitLookup, localBusy, state.formFrozen) {
            if (state.search == searchUiState.lastWorkflowAutoSearch) return@LaunchedEffect
            if (needsExplicitLookup) {
                searchUiState.lastWorkflowAutoSearch = state.search
                return@LaunchedEffect
            }
            if (localBusy || state.formFrozen || state.form != null) return@LaunchedEffect
            delay(350)
            if (!localBusy && !state.formFrozen && state.form == null) {
                searchUiState.lastWorkflowAutoSearch = state.search
                controller.refresh(token)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = state.search,
                onValueChange = {
                    searchUiState.searchValidationError = null
                    if (requiresSaleUuidLookup) searchUiState.workflowScanBanner = null
                    controller.changeSearch(it, token)
                },
                enabled = !localBusy && !state.formFrozen && !(state.workflow == LocalWorkflow.INVENTORY &&
                    state.inventorySection == LocalInventorySection.SETUP),
                isError = searchUiState.searchValidationError != null,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SurfaceWhite,
                    unfocusedContainerColor = SurfaceWhite,
                    disabledContainerColor = SurfaceSubtle,
                    focusedBorderColor = PrimaryEmerald,
                    unfocusedBorderColor = InputOutline,
                    disabledBorderColor = Outline,
                ),
                label = { Text(searchLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                placeholder = { Text(searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { PosIcon(Glyph.SEARCH) },
                supportingText = searchUiState.searchValidationError?.let { err ->
                    { Text(err) }
                } ?: if (invoiceMatchingOnly) ({
                    Text(posText(Res.string.pos_workflow_select_a_captured_invoice_before_mat_en, Res.string.pos_workflow_select_a_captured_invoice_before_mat_ar))
                }) else if (invoiceCaptureOnly) ({
                    Text(posText(Res.string.pos_workflow_browse_invoices_to_capture_without_a_en, Res.string.pos_workflow_browse_invoices_to_capture_without_a_ar))
                }) else if (customerReceiptsOnly) ({
                    Text(posText(Res.string.pos_workflow_find_by_sale_reference_en, Res.string.pos_workflow_find_by_sale_reference_ar))
                }) else if (paymentCorrectionsOnly) ({
                    Text(posText(Res.string.pos_workflow_find_by_sale_reference_en, Res.string.pos_workflow_find_by_sale_reference_ar))
                }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitWorkflowSearch() }),
                modifier = Modifier.weight(1f).testTag(PosTestTags.WORKFLOW_SEARCH_INPUT).focusRequester(searchFocus)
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
            if (needsExplicitLookup) {
                if (paymentCorrectionsOnly) {
                    OutlinedButton(
                        onClick = { pickingSaleForCorrection = true },
                        enabled = !localBusy && !state.formFrozen,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(Glyph.SEARCH, tint = Muted, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(posText(Res.string.pos_workflow_pick_sale_en, Res.string.pos_workflow_pick_sale_ar))
                    }
                }
                OutlinedButton(
                    onClick = { submitWorkflowSearch() },
                    enabled = !localBusy && !state.formFrozen,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    PosIcon(Glyph.REFRESH, tint = Muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(copy(Copy.REFRESH))
                }
            } else if (!compact) {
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
            if (!compact && state.reference != null) {
                OutlinedButton(
                    onClick = { controller.selectRecord(null, token) },
                    enabled = !localBusy && !state.formFrozen,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(
                        if (paymentCorrectionsOnly) posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar)
                        else if (state.managerOrderContext) posText(Res.string.pos_workflow_clear_target_en, Res.string.pos_workflow_clear_target_ar)
                        else copy(Copy.ALL_RECORDS),
                    )
                }
            }
        }
        if (pickingSaleForCorrection && paymentCorrectionsOnly) {
            var saleCursor by remember { mutableStateOf<String?>(null) }
            var salePage by remember(saleCursor) { mutableStateOf<LocalWorkflowController.ReceivingChoices?>(null) }
            LaunchedEffect(saleCursor) {
                salePage = try {
                    controller.lookupChoices(LocalRecordKind.SALE, saleCursor, token)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    LocalWorkflowController.ReceivingChoices(problem = LocalServiceProblem.UNAVAILABLE)
                }
            }
            AlertDialog(
                onDismissRequest = { pickingSaleForCorrection = false },
                title = { Text(posText(Res.string.pos_workflow_pick_sale_en, Res.string.pos_workflow_pick_sale_ar)) },
                text = {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        item { PosFixedProgressSlot(visible = salePage == null) }
                        salePage?.problem?.let { problem ->
                            item { Notice(localProblem(problem), caution = true, code = "POS-OPS-988", screen = "payment.corrections.picker") }
                        }
                        if (salePage?.problem == null && salePage?.choices?.isEmpty() == true) {
                            item { Text(posText(Res.string.pos_workflow_try_adjusting_your_search_filter_or_en, Res.string.pos_workflow_try_adjusting_your_search_filter_or_ar)) }
                        }
                        items(salePage?.choices.orEmpty()) { choice ->
                            TextButton(
                                enabled = !localBusy && !state.formFrozen,
                                onClick = {
                                    pickingSaleForCorrection = false
                                    controller.applyQuickSelector("payment-correction:${choice.reference.id.value}", token)
                                },
                            ) { Text(language.text(choice.label)) }
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pickingSaleForCorrection = false }) { Text(posText(Res.string.back_en, Res.string.back_ar)) }
                },
                confirmButton = {
                    salePage?.next?.let { next ->
                        TextButton(onClick = { saleCursor = next }) { Text(foodCopy(FoodCopy.NEXT)) }
                    }
                },
            )
        }
        if (compact && state.reference != null) {
            OutlinedButton(
                onClick = { controller.selectRecord(null, token) },
                enabled = !localBusy && !state.formFrozen,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(
                    if (paymentCorrectionsOnly) posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar)
                    else if (state.managerOrderContext) posText(Res.string.pos_workflow_clear_target_en, Res.string.pos_workflow_clear_target_ar)
                    else copy(Copy.ALL_RECORDS),
                )
            }
        }
        searchUiState.workflowScanBanner?.let { (message, caution) ->
            Notice(
                message,
                caution = caution,
                modifier = Modifier.semantics {
                    liveRegion = if (caution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                }, code = "POS-OPS-040", screen = "workflow.search.and.filters.section")
        }
    }
}
