package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.LocalFoodUiQuery
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalWorkBusy
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.policy
import com.ukkera.pos.app.retailWorkflows
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import kotlinx.coroutines.launch

@Composable
internal fun LocalWorkflowScreen(
    runtime: UkkeraRuntime,
    route: AppRoute,
    model: EntryViewModel,
    token: NavigationToken,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)? = null,
    registerSearchShortcut: ((() -> Unit)?) -> Unit = {},
) {
    val area = RouteRegistry.area(route)
    val runtimePresentation by runtime.presentation.collectAsState()
    val workspaceMode = runtimePresentation.display?.workspaceMode ?: LocalSessionWorkspaceMode.POLICY_FILTERED
    val modePolicy = workspaceMode.policy
    if (!modePolicy.routeAllowed(area, route)) { LiveUnavailableScreen(area); return }
    // Administration has its own protected endpoint/control journal, never generic business DTOs.
    if (area == AppArea.PEOPLE || area == AppArea.DEVICES) {
        LocalAdministrationScreen(runtime, area, model, token, onEmployeePolicyRequest)
        return
    }
    val workflows = localWorkflows(area, workspaceMode)
    val active = runtime.navigator.isActiveEntry(token)
    DisposableEffect(runtime, model, active) {
        if (!active) model.clearLocalConfigurationDrafts()
        onDispose { if (!runtime.navigator.isActiveEntry(token)) model.clearLocalConfigurationDrafts() }
    }
    val controller = model.localWorkflows(runtime, token, runtimePresentation.localAttachment)
    if (controller == null) { LiveUnavailableScreen(area); return }
    val state by controller.state.collectAsState()
    if (workspaceMode == LocalSessionWorkspaceMode.REPORTS_ONLY) {
        ReportsOnlyWorkflowScreen(runtime, runtimePresentation, controller, state, active, token)
        return
    }
    val retail by controller.retailPhysical.state.collectAsState()
    val supplier by controller.supplierPhysical.state.collectAsState()
    val catalogGuards = rememberCatalogPublicationGuardState(controller, model, area)
    val otherBusy = state.working || state.actionApproval != null || retail.working || retail.instruction != null || retail.preview != null ||
        supplier.working || supplier.instruction != null || supplier.preview != null
    val localBusy = otherBusy || catalogGuards.anyBusy || state.attachmentReviewRequired ||
        state.purchasingDocuments.hasDraft || state.actionApproval != null
    val initialFood = when (route) {
        AppRoute.Food -> LocalFoodUiQuery.MyChecks()
        is AppRoute.FoodOrder -> LocalFoodUiQuery.Check(route.orderId)
        is AppRoute.FoodStation -> LocalFoodUiQuery.StationLabel(route.stationId)
        is AppRoute.FoodHandoff -> LocalFoodUiQuery.IncomingKnownOrder(route.orderId)
        else -> null
    }
    DisposableEffect(controller, active) {
        if (active) {
            val requestedWorkflow = runtime.consumePendingWorkflowFor(area)?.takeIf { it in workflows }
            controller.activate(
                if (workspaceMode == LocalSessionWorkspaceMode.KITCHEN_ONLY) LocalWorkflow.KITCHEN
                else if (initialFood != null) LocalWorkflow.FOOD
                else requestedWorkflow ?: workflows.first(),
                (route as? AppRoute.Order)?.let { LocalRecordReference(LocalRecordKind.ORDER, it.orderId) },
                food = initialFood,
            )
        } else catalogGuards.clearAll()
        onDispose { controller.deactivate() }
    }
    LaunchedEffect(controller, active, area) {
        if (active && workspaceMode != LocalSessionWorkspaceMode.KITCHEN_ONLY && initialFood == null) {
            val requestedWorkflow = runtime.consumePendingWorkflowFor(area)?.takeIf { it in workflows }
            if (requestedWorkflow != null && state.workflow != requestedWorkflow) {
                controller.selectWorkflow(requestedWorkflow, token)
            }
        }
    }
    // Reattach dirty guards even when the editor's lazy-list item is currently offscreen.
    SideEffect { if (active) catalogGuards.syncGuardsTo(controller) }
    // Outgoing Nav3 animation entries neither display retained private data nor capture callbacks.
    if (!active) return
    modePolicy.screenIncompatibleNotice(controller, state)?.let { notice ->
        IncompatibleWorkspaceGuardScreen(runtime, token, posText(notice))
        return
    }
    if (area == AppArea.REPORTS) {
        ReportsAreaWorkflowScreen(runtime, runtimePresentation, controller, state, token)
        return
    }
    var advancedCheckoutMode by rememberSaveable(area, token.entryId) { mutableStateOf(false) }
    val fastRegisterEligible = area == AppArea.CASHIER && state.workflow == LocalWorkflow.CHECKOUT &&
        runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
        !advancedCheckoutMode && state.reference == null && state.form == null && state.operation == null &&
        state.operationId == null && !state.attachmentReviewRequired && state.actionApproval == null
    if (fastRegisterEligible) {
        val registerController = model.cashierRegister(runtime, controller)
        LocalCashierRegisterScreen(
            runtime = runtime, controller = controller, registerController = registerController,
            state = state, token = token, onOpenAdvanced = { advancedCheckoutMode = true },
            registerSearchShortcut = registerSearchShortcut,
        )
        return
    }
    val searchFocus = remember(controller) { FocusRequester() }
    val listState = rememberLazyListState()
    val shortcutScope = rememberCoroutineScope()
    CashDrawerKickEffect(runtime, controller, state)
    val showCatalogPublicationCards = area == AppArea.CATALOG && state.reference?.kind !in setOf(
        LocalRecordKind.RETURN_RIGHTS_CURRENT, LocalRecordKind.RETURN_RIGHTS_PUBLICATION)
    var catalogStep by remember(controller, area) { mutableStateOf(CatalogPublicationStep.NONE) }
    val searchItemIndex = 1 + catalogGuards.visibleCardsCount(showCatalogPublicationCards, catalogStep) + (if (state.working) 1 else 0)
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
    val searchUiState = rememberWorkflowSearchUiState(runtime, controller, area, state)
    var discardForm by remember(controller, catalogGuards.presentationIdentityKey) { mutableStateOf(false) }
    var review by remember(controller, catalogGuards.presentationIdentityKey) { mutableStateOf<LocalPendingOperation?>(null) }
    fun employeeConfigurationAccessDenied() {
        if (!model.denyLocalConfigurationAccess(controller)) return
        catalogGuards.clearAndSyncDenied(controller)
        review = null; discardForm = false
    }
    val showRetailPhysical = modePolicy.allowsRetailPhysical && !state.managerOrderContext && state.workflow in retailWorkflows
    val retailHasActiveWork = retail.hasActiveWork()
    val showSupplierCash = modePolicy.allowsSupplierCash && state.workflow == LocalWorkflow.PURCHASING
    val supplierHasActiveWork = supplier.hasActiveWork()
    val hasActiveSavedOperations = state.pending.isNotEmpty() || (!state.working && state.recoveryRequired) ||
        state.pendingProblem != null || state.originalLookupProblem != null || state.operation != null

    BoxWithConstraints(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed) &&
                state.form == null && !localBusy && !state.workflow.usesFoodQueries
            ) { focusSearch(); true } else false
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        val compact = maxWidth < 600.dp
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        ) {
            workflowHeaderItem(
                runtime, runtimePresentation, controller, state, token, area, modePolicy, workflows,
                compact, localBusy, advancedCheckoutMode,
                onExitAdvancedCheckout = { advancedCheckoutMode = false },
                onRequestDiscardForm = { discardForm = true },
                searchUiState = searchUiState,
            )
            catalogPublicationItems(
                runtime, model, controller, state, token, catalogGuards, otherBusy,
                showCatalogPublicationCards, catalogStep, onSelectStep = { catalogStep = it },
                employeeAccessDenied = ::employeeConfigurationAccessDenied,
            )
            // When the user opens a dedicated Catalog authoring sub-tab (Add Product, Pricing,
            // Kitchen, etc.), give it a clean full-screen workspace instead of stacking the
            // product search/list below it.
            val catalogDedicatedSubViewOpen = showCatalogPublicationCards && catalogStep != CatalogPublicationStep.NONE
            if (state.working) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(copy(when (state.busy) {
                        LocalWorkBusy.STAGING -> Copy.STAGING_OPERATION
                        LocalWorkBusy.SUBMITTING -> Copy.SUBMITTING_OPERATION
                        LocalWorkBusy.ACKNOWLEDGING -> Copy.ACKNOWLEDGING_RESULT
                        else -> workflowLoadingCopy(runtimePresentation.remoteMasterClient)
                    }), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!catalogDedicatedSubViewOpen) {
                workflowSearchAndFiltersItem(
                    runtime, runtimePresentation, controller, state, token, modePolicy,
                    compact, localBusy, searchFocus, searchUiState,
                )
            }
            workflowStatusBannerItems(
                controller,
                state,
                token,
                localBusy,
                remoteMasterClient = runtimePresentation.remoteMasterClient,
            )
            if (showRetailPhysical && retailHasActiveWork) item(key = "retail-physical-active") {
                LocalRetailPhysicalScreen(controller.retailPhysical, state, token) { controller.openRetailCollection(token) }
            }
            if (showSupplierCash && supplierHasActiveWork) item(key = "supplier-cash-payout-recovery-active") {
                LocalSupplierCashPanel(controller.supplierPhysical, state, token)
            }
            if (!modePolicy.isInvoiceOnly && workspaceMode != LocalSessionWorkspaceMode.SUPPLIER_ONLY &&
                state.workflow == LocalWorkflow.PURCHASING && state.purchasingQuery.section == LocalPurchasingSection.DOCUMENTS
            ) item(key = "purchasing-document-intake") {
                LocalPurchasingDocumentCard(
                    controller,
                    state,
                    token,
                    remoteMasterClient = runtimePresentation.remoteMasterClient,
                )
            }
            if (state.form == null && !state.formFrozen) state.priceDraft?.takeIf { it.controls == state.page?.priceControls }?.let { draft -> item {
                PricePreviewControls(draft, enabled = !localBusy,
                    changeQuantity = { controller.changePriceQuantity(it, token) },
                    changeChannel = { controller.changePriceChannel(it, token) }, preview = { controller.previewPrice(token) })
            } }
            workflowSavedAndOperationItems(
                runtime, runtimePresentation, controller, state, token, modePolicy.isInvoiceOnly,
                localBusy, hasActiveSavedOperations, onReviewOperation = { review = it },
            )
            if (state.workflow.usesFoodQueries) localFoodContent(
                state,
                controller,
                token,
                sessionProblem = runtimePresentation.sessionProblem,
            )
            val form = state.form
            if (form != null) {
                workflowFormEditorItems(
                    form,
                    state,
                    controller,
                    token,
                    localBusy,
                    onRequestDiscardForm = { discardForm = true },
                    remoteMasterClient = runtimePresentation.remoteMasterClient,
                )
            } else if (!catalogDedicatedSubViewOpen) {
                workflowPageRecordsItems(runtime, runtimePresentation, controller, state, token, area, modePolicy, localBusy)
            }
            if (!catalogDedicatedSubViewOpen) {
                workflowIdleFooterItems(
                    controller, state, token, modePolicy.isInvoiceOnly, localBusy,
                    showRetailPhysical, retailHasActiveWork, showSupplierCash, supplierHasActiveWork, hasActiveSavedOperations,
                )
            }
        }
    }
    state.actionApproval?.let { presentation -> LocalActionApprovalDialog(presentation, state.working, controller, token) }
    state.referencePicker?.let { picker ->
        LocalReferencePickerDialog(
            picker,
            state.working,
            controller,
            token,
            remoteMasterClient = runtimePresentation.remoteMasterClient,
        )
    }
    if (discardForm) DiscardFormDialog(
        onConfirm = { discardForm = false; controller.discardForm(token) },
        onDismiss = { discardForm = false },
    )
    review?.let { operation ->
        ReviewSavedOperationDialog(
            operation = operation, localBusy = localBusy,
            onConfirmSubmit = { review = null; controller.submit(operation.operationId, token) },
            onDismiss = { review = null },
        )
    }
}
