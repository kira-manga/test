package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalFoodUiQuery
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalReturnSection
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkBusy
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.backTarget
import com.ukkera.pos.app.defaultFoodQuery
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.RouteAccessPolicy
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.policy
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.retailWorkflows
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.MasterBackupSection
import com.ukkera.pos.app.setup.StorageMaintenanceSection
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.types.Currency
import kotlinx.coroutines.launch

private fun UkkeraRuntime.hasStationHardwareSettings(): Boolean =
    navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE &&
        !presentation.value.training &&
        dependencies.compositionMode != LocalSetupCompositionMode.TRAINING &&
        dependencies.peripherals.capabilities.let {
            it.supportsTcpEscPos || it.supportsUsbEscPos || it.supportsBluetoothEscPos ||
                it.supportsSerialScanner || it.supportsSerialScale
        }

private enum class SetupHubTab(val directoryCursor: String? = null) {
    STORE_MODE,
    WAREHOUSES(null),
    PAYMENTS("cfg|local.payment.tender|-"),
    SALES_ROUTES("cfg|local.catalog.sales-route|-"),
    BACKUP,
    GO_LIVE,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalWorkflowScreen(
    runtime: UkkeraRuntime,
    route: AppRoute,
    model: EntryViewModel,
    token: NavigationToken,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)? = null,
    registerSearchShortcut: ((() -> Unit)?) -> Unit = {},
    localSetupController: LocalSetupController? = null,
    onReopenOwnerOnboarding: (() -> Unit)? = null,
) {
    val area = RouteRegistry.area(route)
    val runtimePresentation by runtime.presentation.collectAsState()
    val workspaceMode = runtimePresentation.display?.workspaceMode ?: LocalSessionWorkspaceMode.POLICY_FILTERED
    val modePolicy = workspaceMode.policy
    if (!RouteAccessPolicy.allows(workspaceMode, route)) { LiveUnavailableScreen(area); return }
    // Administration has its own protected endpoint/control journal, never generic business DTOs.
    if (area == AppArea.PEOPLE || area == AppArea.DEVICES) {
        LocalAdministrationScreen(
            runtime = runtime,
            area = area,
            model = model,
            token = token,
            onEmployeePolicyRequest = onEmployeePolicyRequest,
            route = route,
            localSetupController = localSetupController,
        )
        return
    }
    val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
    val workflows = remember(area, workspaceMode, uiHints.allowedWorkflows) {
        localWorkflows(area, workspaceMode, uiHints.allowedWorkflows)
    }
    val owner = remember(route) { WorkflowPresentationOwner(route) }
    val ownerWorkflow = owner.workflow
    val allowedWorkflows = uiHints.allowedWorkflows
    val resolvedInitialWorkflow = when {
        workspaceMode == LocalSessionWorkspaceMode.KITCHEN_ONLY -> LocalWorkflow.KITCHEN
        ownerWorkflow != null && (allowedWorkflows == null || ownerWorkflow in allowedWorkflows) -> ownerWorkflow
        else -> workflows.firstOrNull()
    }
    if (resolvedInitialWorkflow == null) {
        LiveUnavailableScreen(area)
        return
    }
    val active = runtime.navigator.isActiveEntry(token)
    // Only destructive departure, attachment retirement and denial clear entry-owned drafts.
    val controller = model.localWorkflows(runtime, token, runtimePresentation.localAttachment)
    if (controller == null) {
        if (active) {
            PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
        }
        return
    }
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
    val catalogStep = owner.catalogStep
    val initialFood = remember(route) {
        when (route) {
            AppRoute.Food -> LocalFoodUiQuery.MyChecks()
            AppRoute.FoodFloorDirectory -> LocalFoodUiQuery.FloorDirectory()
            is AppRoute.FoodFloorTables -> LocalFoodUiQuery.FloorTables(route.floorId)
            is AppRoute.FoodTable -> LocalFoodUiQuery.TableDefinition(route.tableId)
            is AppRoute.FoodOrder -> LocalFoodUiQuery.Check(route.orderId)
            is AppRoute.FoodStation -> LocalFoodUiQuery.StationLabel(route.stationId)
            is AppRoute.FoodHandoff -> LocalFoodUiQuery.IncomingKnownOrder(route.orderId)
            else -> null
        }
    }
    DisposableEffect(controller, active) {
        if (active) {
            controller.activate(
                if (workspaceMode == LocalSessionWorkspaceMode.KITCHEN_ONLY) LocalWorkflow.KITCHEN
                else if (initialFood != null) LocalWorkflow.FOOD
                else resolvedInitialWorkflow,
                (route as? AppRoute.Order)?.let { LocalRecordReference(LocalRecordKind.ORDER, it.orderId) },
                food = initialFood,
                destination = route,
                publicationOnly = catalogStep != CatalogPublicationStep.NONE,
                catalogParent = if (catalogStep != CatalogPublicationStep.NONE)
                    runtime.rootScope.pausedCatalogParent(runtime.navigator.state.value.activeStack) else null,
            )
        } else catalogGuards.clearAll()
        onDispose { if (!runtime.navigator.isActiveEntry(token)) controller.pauseForBackground() }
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
    val recovery = route == AppRoute.RegisterRecovery
    val areaRoot = RouteRegistry.isAreaRoot(route)
    val fastRegisterEligible = area == AppArea.CASHIER && state.workflow == LocalWorkflow.CHECKOUT &&
        runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
        !recovery && state.reference == null && state.form == null && state.operation == null &&
        state.operationId == null && !state.attachmentReviewRequired && state.actionApproval == null
    if (fastRegisterEligible) {
        val registerController = model.cashierRegister(runtime, controller)
        LocalCashierRegisterScreen(
            runtime = runtime, controller = controller, registerController = registerController,
            state = state, token = token, onOpenAdvanced = { runtime.navigate(NavigationAction.Push(AppRoute.RegisterRecovery), runtime.navigator.token()) },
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
    val catalogDedicatedSubViewOpen = showCatalogPublicationCards && catalogStep != CatalogPublicationStep.NONE
    // Header, then the catalog actions card, then the live-region progress row.
    val searchItemIndex = 1 + (if (showCatalogPublicationCards) 1 else 0) + 1
    val focusSearch: () -> Unit = {
        if (state.form == null && !localBusy && !state.workflow.usesFoodQueries && !catalogDedicatedSubViewOpen) {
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
    val currentFocusSearch by rememberUpdatedState(focusSearch)
    val searchShortcutEnabled = active && state.form == null && !localBusy && !state.workflow.usesFoodQueries && !catalogDedicatedSubViewOpen
    DisposableEffect(registerSearchShortcut, searchShortcutEnabled) {
        registerSearchShortcut(if (searchShortcutEnabled) ({ currentFocusSearch() }) else null)
        onDispose { registerSearchShortcut(null) }
    }
    val searchUiState = rememberWorkflowSearchUiState(runtime, controller, area, state)
    var quickStockInOpen by remember(controller, area) { mutableStateOf(false) }
    var stockPostedBanner by remember(controller, area) { mutableStateOf<LocalText?>(null) }
    var quickAddSupplierOpen by remember(controller, area) { mutableStateOf(false) }
    var supplierCreatedBanner by remember(controller, area) { mutableStateOf<LocalText?>(null) }
    val showQuickStockInEntry = area == AppArea.STOCK &&
        state.workflow == LocalWorkflow.INVENTORY &&
        modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
        state.form == null && !state.formFrozen && state.reference == null
    val supplierCreateForm = state.page?.forms?.firstOrNull { it.action == LocalAction.SUPPLIER_CREATE }
    val showQuickAddSupplierEntry = area == AppArea.PURCHASING &&
        state.workflow == LocalWorkflow.PURCHASING &&
        state.purchasingQuery.section == LocalPurchasingSection.SUPPLIERS &&
        !modePolicy.isInvoiceOnly &&
        state.form == null && !state.formFrozen && state.reference == null &&
        supplierCreateForm != null
    var discardForm by remember(controller, catalogGuards.presentationIdentityKey) { mutableStateOf(false) }
    var review by remember(controller, catalogGuards.presentationIdentityKey) { mutableStateOf<LocalPendingOperation?>(null) }
    // Back closes what is open in this destination first: quick stock-in/supplier modal, the form, then the selected record, sub-section, or food page.
    val formOpen = state.form != null && !state.formFrozen && !state.working
    val recordOpen = state.reference != null && route !is AppRoute.Order && !state.workflow.usesFoodQueries &&
        state.form == null && !state.formFrozen && (state.working || !localBusy) &&
        (state.operationId == null || state.recordedAcknowledged)
    val returnsReceiptsSubView = state.workflow == LocalWorkflow.RETURNS &&
        state.returnQuery.section == LocalReturnSection.RECEIPTS &&
        uiHints.canViewReturnCases &&
        modePolicy.mode != LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY &&
        state.reference == null && state.form == null && !state.formFrozen
    val purchasingDocumentsSubView = state.workflow == LocalWorkflow.PURCHASING &&
        state.purchasingQuery.section == LocalPurchasingSection.DOCUMENTS &&
        !modePolicy.isInvoiceOnly &&
        modePolicy.mode != LocalSessionWorkspaceMode.SUPPLIER_ONLY &&
        state.reference == null && state.form == null && !state.formFrozen
    val inventorySetupSubView = state.workflow == LocalWorkflow.INVENTORY &&
        state.inventorySection == LocalInventorySection.SETUP &&
        state.reference == null && state.form == null && !state.formFrozen
    val foodBack = if (state.workflow.usesFoodQueries && state.form == null && !state.formFrozen &&
        (state.working || !localBusy) && workspaceMode in setOf(
            LocalSessionWorkspaceMode.POLICY_FILTERED, LocalSessionWorkspaceMode.KITCHEN_ONLY)
    ) state.foodQuery.backTarget(initialFood ?: state.workflow.defaultFoodQuery(), state.workflow) else null

    val topBarLanguage = LocalAppLanguage.current
    val currentWorkflowTitle = workflowTitle(state.workflow)
    val activeFormTitle = state.form?.let { topBarLanguage.text(it.descriptor.title) }
    val selectedRecordTitle = state.reference?.let { ref ->
        state.page?.records?.firstOrNull { it.reference == ref }?.title
            ?.let { sanitizeDisplayTitle(topBarLanguage.text(it), "") }
            ?.takeIf { it.isNotBlank() }
    }
    val selectedRecordSubtitle = when {
        modePolicy.mode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY ->
            posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar)
        state.managerOrderContext ->
            posText(Res.string.pos_workflow_clear_target_en, Res.string.pos_workflow_clear_target_ar)
        else -> copy(Copy.ALL_RECORDS)
    }
    val inPlaceTopBarActive = !catalogDedicatedSubViewOpen && state.workflow != LocalWorkflow.CASH && (
        state.form != null ||
            (state.reference != null && route !is AppRoute.Order && !state.workflow.usesFoodQueries) ||
            returnsReceiptsSubView ||
            purchasingDocumentsSubView ||
            inventorySetupSubView
        )
    val inPlaceTopBarTitle = when {
        activeFormTitle != null -> activeFormTitle
        state.reference != null && route !is AppRoute.Order -> selectedRecordTitle ?: currentWorkflowTitle
        returnsReceiptsSubView -> posText(Res.string.pos_w18_returns_find_receipt_title_en, Res.string.pos_w18_returns_find_receipt_title_ar)
        purchasingDocumentsSubView -> purchasingSectionTitle(LocalPurchasingSection.DOCUMENTS)
        inventorySetupSubView -> inventorySectionTitle(LocalInventorySection.SETUP)
        else -> currentWorkflowTitle
    }
    val inPlaceTopBarParent = when {
        activeFormTitle != null -> currentWorkflowTitle
        state.reference != null && route !is AppRoute.Order -> currentWorkflowTitle
        returnsReceiptsSubView -> workflowTitle(LocalWorkflow.RETURNS)
        purchasingDocumentsSubView -> purchasingSectionTitle(LocalPurchasingSection.INVOICES)
        inventorySetupSubView -> workflowTitle(LocalWorkflow.INVENTORY)
        else -> null
    }
    val inPlaceTopBarSubtitle = if (activeFormTitle == null && state.reference != null && route !is AppRoute.Order) {
        selectedRecordSubtitle
    } else {
        null
    }
    RegisterPosTopBarOverride(
        active = inPlaceTopBarActive,
        title = inPlaceTopBarTitle,
        parentTitle = inPlaceTopBarParent,
        subtitle = inPlaceTopBarSubtitle,
        onNavigateUp = {
            if (localBusy || state.formFrozen) return@RegisterPosTopBarOverride
            val activeForm = state.form
            when {
                activeForm != null && activeForm.dirty -> discardForm = true
                activeForm != null -> controller.discardForm(token)
                state.reference != null && route !is AppRoute.Order -> controller.selectRecord(null, token)
                returnsReceiptsSubView -> {
                    searchUiState.pendingReturnReceiptLookup = null
                    controller.selectReturns(state.returnQuery.copy(section = LocalReturnSection.CASES), token)
                }
                purchasingDocumentsSubView -> controller.selectPurchasing(state.purchasingQuery.copy(section = LocalPurchasingSection.INVOICES), token)
                inventorySetupSubView -> controller.selectInventory(LocalInventorySection.QUANTITIES, token)
            }
        },
    )

    WorkspaceBackHandler(
        runtime,
        enabled = quickStockInOpen || quickAddSupplierOpen || formOpen || recordOpen ||
            returnsReceiptsSubView || purchasingDocumentsSubView || inventorySetupSubView || foodBack != null,
    ) {
        when {
            quickStockInOpen -> quickStockInOpen = false
            quickAddSupplierOpen -> quickAddSupplierOpen = false
            foodBack != null -> controller.selectFood(foodBack, token)
            formOpen && state.form?.dirty == true -> discardForm = true
            formOpen -> controller.discardForm(token)
            recordOpen -> controller.selectRecord(null, token)
            returnsReceiptsSubView -> {
                searchUiState.pendingReturnReceiptLookup = null
                controller.selectReturns(state.returnQuery.copy(section = LocalReturnSection.CASES), token)
            }
            purchasingDocumentsSubView -> controller.selectPurchasing(state.purchasingQuery.copy(section = LocalPurchasingSection.INVOICES), token)
            inventorySetupSubView -> controller.selectInventory(LocalInventorySection.QUANTITIES, token)
        }
    }
    fun employeeConfigurationAccessDenied() {
        if (!model.denyLocalConfigurationAccess(controller)) return
        catalogGuards.clearAndSyncDenied(controller)
        review = null; discardForm = false
    }
    val showRetailPhysical = modePolicy.allowsRetailPhysical && !state.managerOrderContext && state.workflow in retailWorkflows
    val retailHasActiveWork = retail.hasActiveWork()
    val showSupplierCash = modePolicy.allowsSupplierCash && uiHints.canManageSupplierCash && state.workflow == LocalWorkflow.PURCHASING
    val supplierHasActiveWork = supplier.hasActiveWork()
    val branchCurrency = runtimePresentation.display?.branchCurrency ?: Currency.EGP
    val hasPendingSyncFeedback = state.recoveryRequired && !state.pendingLoaded && !state.working &&
        (state.page != null || state.readProblem != null || state.pendingProblem != null)
    val hasActiveSavedOperations = state.hasConfirmedRecoveryBlocker ||
        hasPendingSyncFeedback || state.originalLookupProblem != null || state.operation != null
    val isDedicatedSetupHub = area == AppArea.SETUP &&
        modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
        state.workflow == LocalWorkflow.SETUP
    val visibleSetupTabs = remember(uiHints.canOpenSetupClosure) {
        buildList {
            add(SetupHubTab.STORE_MODE)
            add(SetupHubTab.WAREHOUSES)
            add(SetupHubTab.PAYMENTS)
            add(SetupHubTab.SALES_ROUTES)
            add(SetupHubTab.BACKUP)
            if (uiHints.canOpenSetupClosure) add(SetupHubTab.GO_LIVE)
        }
    }
    var setupHubTab by remember(controller) { mutableStateOf(SetupHubTab.STORE_MODE) }
    val activeSetupTab = if (setupHubTab in visibleSetupTabs) setupHubTab else visibleSetupTabs.first()
    val setupShowStoreDirectory = !isDedicatedSetupHub ||
        activeSetupTab in setOf(SetupHubTab.WAREHOUSES, SetupHubTab.PAYMENTS, SetupHubTab.SALES_ROUTES) ||
        state.form != null
    if (state.workflow == LocalWorkflow.CASH) {
        LocalDrawerHubView(
            runtime = runtime,
            runtimePresentation = runtimePresentation,
            controller = controller,
            state = state,
            token = token,
            localBusy = localBusy,
            branchCurrency = branchCurrency,
            hasActiveSavedOperations = hasActiveSavedOperations,
        )
        state.actionApproval?.let { presentation ->
            LocalActionApprovalDialog(presentation, state.working, controller, token)
        }
        return
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed) &&
                state.form == null && !localBusy && !state.workflow.usesFoodQueries && !catalogDedicatedSubViewOpen
            ) { focusSearch(); true } else false
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        val compact = maxWidth < 600.dp
        val contentWidth = minOf(maxWidth, 1100.dp) - (if (compact) 24.dp else 40.dp)
        val gridColumns = if (contentWidth >= 720.dp) 2 else 1
        val initialRead = initialPageLoading(state, controller)
        PosContentTransition(targetState = initialRead && state.form == null && !catalogDedicatedSubViewOpen && state.reference == null) { loading ->
            if (loading) {
                PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
                return@PosContentTransition
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 1100.dp)
                    .fillMaxSize()
                    .then(
                        if (area == AppArea.ORDERS) {
                            Modifier.spotlightAnchor(TrainingAnchorIds.ORDERS_LIST)
                        } else {
                            Modifier
                        },
                    ),
                contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 8.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
            ) {
                if (!catalogDedicatedSubViewOpen) workflowHeaderItem(
                    runtime, runtimePresentation, controller, state, token, area, modePolicy, workflows,
                    compact, localBusy, registerRecovery = recovery,
                    onExitRegisterRecovery = { runtime.navigate(NavigationAction.Back, token) },
                    onRequestDiscardForm = { discardForm = true },
                    searchUiState = searchUiState,
                    areaRoot = areaRoot,
                )
                catalogPublicationItems(
                    runtime, runtimePresentation, model, controller, state, token, catalogGuards, otherBusy,
                    showCatalogPublicationCards, catalogStep, onSelectStep = { step ->
                        val liveToken = runtime.navigator.token()
                        if (step != CatalogPublicationStep.NONE) runtime.navigate(NavigationAction.Push(owner.destination(step)), liveToken)
                        else if (catalogDedicatedSubViewOpen) runtime.navigate(NavigationAction.Back, liveToken)
                    },
                    employeeAccessDenied = ::employeeConfigurationAccessDenied,
                )
                if (isDedicatedSetupHub && state.form == null) {
                    item(key = "setup-hub-tabs") {
                        val setupTabs = visibleSetupTabs.map { tab ->
                            when (tab) {
                                SetupHubTab.STORE_MODE -> PosTabItem(
                                    id = tab.name,
                                    label = posText(Res.string.pos_w18_onb_tab_store_mode_en, Res.string.pos_w18_onb_tab_store_mode_ar),
                                    glyph = Glyph.SETTINGS,
                                )
                                SetupHubTab.WAREHOUSES -> PosTabItem(
                                    id = tab.name,
                                    label = posText(Res.string.pos_w18_onb_tab_warehouses_en, Res.string.pos_w18_onb_tab_warehouses_ar),
                                    glyph = Glyph.BOX,
                                )
                                SetupHubTab.PAYMENTS -> PosTabItem(
                                    id = tab.name,
                                    label = posText(Res.string.pos_w18_onb_tab_payments_en, Res.string.pos_w18_onb_tab_payments_ar),
                                    glyph = Glyph.WALLET,
                                )
                                SetupHubTab.SALES_ROUTES -> PosTabItem(
                                    id = tab.name,
                                    label = posText(Res.string.pos_w18_onb_tab_sales_routes_en, Res.string.pos_w18_onb_tab_sales_routes_ar),
                                    glyph = Glyph.COMPASS,
                                )
                                SetupHubTab.BACKUP -> PosTabItem(
                                    id = tab.name,
                                    label = posText(Res.string.pos_w18_onb_tab_backup_en, Res.string.pos_w18_onb_tab_backup_ar),
                                    glyph = Glyph.SHIELD,
                                )
                                SetupHubTab.GO_LIVE -> PosTabItem(
                                    id = tab.name,
                                    label = posText(Res.string.pos_w18_onb_tab_golive_en, Res.string.pos_w18_onb_tab_golive_ar),
                                    glyph = Glyph.CHECK_CIRCLE,
                                )
                            }
                        }
                        PosTabBar(
                            tabs = setupTabs,
                            selectedIndex = visibleSetupTabs.indexOf(activeSetupTab).coerceAtLeast(0),
                            onSelect = { idx ->
                                val next = visibleSetupTabs.getOrElse(idx) { SetupHubTab.STORE_MODE }
                                setupHubTab = next
                                if (next in setOf(SetupHubTab.WAREHOUSES, SetupHubTab.PAYMENTS, SetupHubTab.SALES_ROUTES) &&
                                    !localBusy && !state.formFrozen
                                ) {
                                    controller.selectSetupConfigurationKind(next.directoryCursor, token)
                                }
                            },
                        )
                    }
                    when (activeSetupTab) {
                        SetupHubTab.STORE_MODE -> item(key = "setup-store-mode-tab") {
                            val setupView = localSetupController?.state?.collectAsState()?.value
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                StoreModeAndOnboardingCard(
                                    localSetupController = localSetupController,
                                    setupView = setupView,
                                    remoteMasterClient = runtimePresentation.remoteMasterClient,
                                    onReopenOwnerOnboarding = onReopenOwnerOnboarding,
                                )
                                LocalBackgroundGraceSettingsCard()
                                if (runtime.hasStationHardwareSettings()) {
                                    PosCard(
                                        padding = PaddingValues(16.dp),
                                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETTINGS_HARDWARE),
                                    ) {
                                        CardHeading(
                                            title = posText(Res.string.pos_w18_onb_station_hw_title_en, Res.string.pos_w18_onb_station_hw_title_ar),
                                            subtitle = posText(Res.string.pos_w18_onb_station_hw_sub_en, Res.string.pos_w18_onb_station_hw_sub_ar),
                                        )
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_w12_b4_setup_station_hardware_en, Res.string.pos_w12_b4_setup_station_hardware_ar),
                                            onClick = { runtime.navigate(NavigationAction.Push(AppRoute.StationSettings(AppArea.SETUP)), token) },
                                            glyph = Glyph.PRINTER,
                                        )
                                    }
                                }
                            }
                        }
                        SetupHubTab.WAREHOUSES -> item(key = "setup-warehouses-header") {
                            val hasWarehouseForm = state.page?.forms.orEmpty().any { it.action == LocalAction.WAREHOUSE_CONFIGURE }
                            PosCard(padding = PaddingValues(16.dp)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CardHeading(
                                        title = posText(Res.string.pos_w18_onb_tab_warehouses_en, Res.string.pos_w18_onb_tab_warehouses_ar),
                                        subtitle = posText(Res.string.pos_w18_onb_warehouses_sub_en, Res.string.pos_w18_onb_warehouses_sub_ar),
                                    )
                                    if (hasWarehouseForm) {
                                        PosPrimaryButton(
                                            text = posText(Res.string.pos_w12_b4_setup_add_warehouse_en, Res.string.pos_w12_b4_setup_add_warehouse_ar),
                                            onClick = { controller.openForm(LocalAction.WAREHOUSE_CONFIGURE, token) },
                                            enabled = state.canStart,
                                            glyph = Glyph.PLUS,
                                        )
                                    }
                                }
                            }
                        }
                        SetupHubTab.PAYMENTS -> item(key = "setup-payments-header") {
                            val hasTenderForm = state.page?.forms.orEmpty().any { it.action == LocalAction.TENDER_CONFIGURE }
                            PosCard(padding = PaddingValues(16.dp)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CardHeading(
                                        title = posText(Res.string.pos_w18_onb_tab_payments_en, Res.string.pos_w18_onb_tab_payments_ar),
                                        subtitle = posText(Res.string.pos_w18_onb_payments_sub_en, Res.string.pos_w18_onb_payments_sub_ar),
                                    )
                                    if (hasTenderForm) {
                                        PosPrimaryButton(
                                            text = posText(Res.string.pos_w12_b4_setup_add_payment_method_en, Res.string.pos_w12_b4_setup_add_payment_method_ar),
                                            onClick = { controller.openForm(LocalAction.TENDER_CONFIGURE, token) },
                                            enabled = state.canStart,
                                            glyph = Glyph.PLUS,
                                        )
                                    }
                                }
                            }
                        }
                        SetupHubTab.SALES_ROUTES -> item(key = "setup-sales-routes-header") {
                            val hasRouteForm = state.page?.forms.orEmpty().any { it.action == LocalAction.SALES_ROUTE_CONFIGURE }
                            PosCard(padding = PaddingValues(16.dp)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CardHeading(
                                        title = posText(Res.string.pos_w18_onb_tab_sales_routes_en, Res.string.pos_w18_onb_tab_sales_routes_ar),
                                        subtitle = posText(Res.string.pos_w18_onb_sales_routes_sub_en, Res.string.pos_w18_onb_sales_routes_sub_ar),
                                    )
                                    if (hasRouteForm) {
                                        PosPrimaryButton(
                                            text = posText(Res.string.pos_w12_b4_setup_add_sales_route_en, Res.string.pos_w12_b4_setup_add_sales_route_ar),
                                            onClick = { controller.openForm(LocalAction.SALES_ROUTE_CONFIGURE, token) },
                                            enabled = state.canStart,
                                            glyph = Glyph.PLUS,
                                        )
                                    }
                                }
                            }
                        }
                        SetupHubTab.BACKUP -> item(key = "setup-backup-storage-tab") {
                            if (localSetupController != null) {
                                val setupView by localSetupController.state.collectAsState()
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    MasterBackupSection(
                                        view = setupView,
                                        controller = localSetupController,
                                        enabled = setupView.work == null,
                                        restore = false,
                                    )
                                    StorageMaintenanceSection(
                                        view = setupView,
                                        controller = localSetupController,
                                        enabled = setupView.work == null,
                                    )
                                }
                            } else if (runtimePresentation.remoteMasterClient) {
                                PosCard(padding = PaddingValues(18.dp)) {
                                    CardHeading(
                                        title = posText(Res.string.pos_w12_b4_setup_backup_remote_title_en, Res.string.pos_w12_b4_setup_backup_remote_title_ar),
                                        subtitle = posText(Res.string.pos_w12_b4_setup_backup_remote_body_en, Res.string.pos_w12_b4_setup_backup_remote_body_ar),
                                    )
                                }
                            } else {
                                PosCard(padding = PaddingValues(18.dp)) {
                                    CardHeading(
                                        title = posText(Res.string.pos_w12_b4_setup_backup_local_title_en, Res.string.pos_w12_b4_setup_backup_local_title_ar),
                                        subtitle = posText(Res.string.pos_w12_b4_setup_backup_local_body_en, Res.string.pos_w12_b4_setup_backup_local_body_ar),
                                    )
                                }
                            }
                        }
                        SetupHubTab.GO_LIVE -> item(key = "setup-go-live-tab") {
                            LocalGoLiveChecklistCards(
                                runtime = runtime,
                                token = token,
                                model = model,
                                onOpenFullSetupClosure = {
                                    runtime.navigate(NavigationAction.Push(AppRoute.SetupClosure), token)
                                },
                            )
                        }
                    }
                }
                if (showQuickStockInEntry) {
                    stockPostedBanner?.let { banner ->
                        item(key = "stock-quick-in-confirmation-banner") {
                            DismissibleSuccessBanner(
                                text = LocalAppLanguage.current.text(banner),
                                onDismiss = { stockPostedBanner = null },
                                modifier = Modifier.testTag("stock-quick-in-confirmation-banner"),
                            )
                        }
                    }
                    item(key = "stock-quick-in-action-bar") {
                        Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.STOCK_QUICK_IN)) {
                            LocalStockQuickActionBar(
                                enabled = !localBusy && state.form == null && !state.formFrozen,
                                onOpenQuickStockIn = { quickStockInOpen = true },
                            )
                        }
                    }
                }
                if (showQuickAddSupplierEntry) {
                    supplierCreatedBanner?.let { banner ->
                        item(key = "purchasing-supplier-added-banner") {
                            DismissibleSuccessBanner(
                                text = LocalAppLanguage.current.text(banner),
                                onDismiss = { supplierCreatedBanner = null },
                                modifier = Modifier.testTag("purchasing-supplier-added-banner"),
                            )
                        }
                    }
                    item(key = "purchasing-quick-add-supplier-bar") {
                        Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.PURCHASING_ADD_SUPPLIER)) {
                            LocalPurchasingAddSupplierBar(
                                enabled = !localBusy && state.form == null && !state.formFrozen,
                                onOpenAddSupplier = { quickAddSupplierOpen = true },
                            )
                        }
                    }
                }
                item { PosFixedProgressSlot(visible = state.working) }
                if (state.working && state.busy in setOf(LocalWorkBusy.STAGING, LocalWorkBusy.SUBMITTING, LocalWorkBusy.ACKNOWLEDGING)) item(key = "local-workflow-loading") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                        Text(copy(when (state.busy) {
                            LocalWorkBusy.STAGING -> Copy.STAGING_OPERATION
                            LocalWorkBusy.SUBMITTING -> Copy.SUBMITTING_OPERATION
                            LocalWorkBusy.ACKNOWLEDGING -> Copy.ACKNOWLEDGING_RESULT
                            else -> workflowLoadingCopy(runtimePresentation.remoteMasterClient)
                        }), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                if (!catalogDedicatedSubViewOpen && setupShowStoreDirectory) {
                    workflowSearchAndFiltersItem(
                        runtime, runtimePresentation, controller, state, token, modePolicy,
                        compact, localBusy, searchFocus, searchUiState, areaRoot,
                        workflows = workflows,
                    )
                }
                if (!catalogDedicatedSubViewOpen || state.readProblem != null) workflowStatusBannerItems(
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
                    LocalSupplierCashPanel(controller.supplierPhysical, state, token, branchCurrency = branchCurrency)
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
                if (!catalogDedicatedSubViewOpen || hasActiveSavedOperations) workflowSavedAndOperationItems(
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
                        gridColumns = gridColumns,
                    )
                } else if (!catalogDedicatedSubViewOpen && setupShowStoreDirectory) {
                    val hideReturnRightsInStoreTab = isDedicatedSetupHub &&
                        state.reference?.kind !in setOf(
                            LocalRecordKind.RETURN_RIGHTS_CURRENT,
                            LocalRecordKind.RETURN_RIGHTS_PUBLICATION,
                        )
                    workflowPageRecordsItems(
                        runtime = runtime,
                        runtimePresentation = runtimePresentation,
                        controller = controller,
                        state = state,
                        token = token,
                        area = area,
                        modePolicy = modePolicy,
                        localBusy = localBusy,
                        recordFilter = if (hideReturnRightsInStoreTab) {
                            { rec ->
                                rec.reference.kind !in setOf(
                                    LocalRecordKind.RETURN_RIGHTS_CURRENT,
                                    LocalRecordKind.RETURN_RIGHTS_PUBLICATION,
                                )
                            }
                        } else null,
                        hideDefaultActionsCard = isDedicatedSetupHub ||
                            (showQuickAddSupplierEntry && state.page?.forms?.all { it.action == LocalAction.SUPPLIER_CREATE } == true),
                        gridColumns = gridColumns,
                    )
                }
                if (!catalogDedicatedSubViewOpen) {
                    workflowIdleFooterItems(
                        controller = controller,
                        state = state,
                        token = token,
                        invoiceOnly = modePolicy.isInvoiceOnly,
                        localBusy = localBusy,
                        showRetailPhysical = showRetailPhysical,
                        retailHasActiveWork = retailHasActiveWork,
                        showSupplierCash = showSupplierCash,
                        supplierHasActiveWork = supplierHasActiveWork,
                        hasActiveSavedOperations = hasActiveSavedOperations,
                        isRegisterRecovery = recovery,
                        branchCurrency = branchCurrency,
                        onOpenPendingDrawer = { runtime.openPendingDrawer() },
                        hideIdleLookupFooter = isDedicatedSetupHub,
                    )
                }
            }
        }
    }
    if (showQuickStockInEntry && quickStockInOpen) {
        val mayStartStockIn = !state.managerOrderReview && !state.working &&
            state.actionApproval == null && !state.attachmentReviewRequired &&
            !state.recoveryRequired && state.form == null && state.formInput == null &&
            !state.purchasingDocuments.hasDraft
        PosModalSheet(
            visible = true,
            onDismissRequest = { quickStockInOpen = false },
            title = posText(
                Res.string.pos_workflow_quick_stock_in_card_title_en,
                Res.string.pos_workflow_quick_stock_in_card_title_ar,
            ),
            subtitle = posText(
                Res.string.pos_workflow_quick_stock_in_card_subtitle_en,
                Res.string.pos_workflow_quick_stock_in_card_subtitle_ar,
            ),
            maxDialogWidth = 620.dp,
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                LocalQuickStockInCard(
                    runtime = runtime,
                    token = token,
                    parentReady = !state.attachmentReviewRequired && !otherBusy &&
                        state.form == null && !state.formFrozen,
                    mayStartNew = mayStartStockIn,
                    onStockPostedDetail = { postedSummary -> stockPostedBanner = postedSummary },
                    onStockPosted = {
                        quickStockInOpen = false
                        if (stockPostedBanner == null) {
                            stockPostedBanner = posLocalText(
                                Res.string.pos_w14_stock_updated_success_en,
                                Res.string.pos_w14_stock_updated_success_ar,
                            )
                        }
                        controller.refresh(runtime.navigator.token())
                    },
                    onPendingRecovery = {
                        controller.refreshPending(runtime.navigator.token())
                        runtime.notifyPendingChanged()
                    },
                    onClose = { quickStockInOpen = false },
                    showHeader = false,
                )
            }
        }
    }
    if (showQuickAddSupplierEntry && quickAddSupplierOpen) {
        PosModalSheet(
            visible = true,
            onDismissRequest = { quickAddSupplierOpen = false },
            title = posText(
                Res.string.pos_w14_purchasing_add_supplier_modal_title_en,
                Res.string.pos_w14_purchasing_add_supplier_modal_title_ar,
            ),
            subtitle = posText(
                Res.string.pos_w14_purchasing_add_supplier_modal_sub_en,
                Res.string.pos_w14_purchasing_add_supplier_modal_sub_ar,
            ),
            maxDialogWidth = 540.dp,
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                LocalQuickAddSupplierForm(
                    runtime = runtime,
                    token = token,
                    preferredFormVersion = supplierCreateForm.version,
                    onSupplierCreated = { createdName ->
                        quickAddSupplierOpen = false
                        supplierCreatedBanner = LocalText(
                            english = posResolvedText(
                                AppLanguage.ENGLISH,
                                Res.string.pos_w14_purchasing_supplier_added_en,
                                Res.string.pos_w14_purchasing_supplier_added_ar,
                                createdName.english,
                            ),
                            arabic = posResolvedText(
                                AppLanguage.ARABIC,
                                Res.string.pos_w14_purchasing_supplier_added_en,
                                Res.string.pos_w14_purchasing_supplier_added_ar,
                                createdName.arabic.ifBlank { createdName.english },
                            ),
                        )
                        controller.refresh(runtime.navigator.token())
                    },
                    onPendingRecovery = {
                        controller.refreshPending(runtime.navigator.token())
                        runtime.notifyPendingChanged()
                    },
                    onClose = { quickAddSupplierOpen = false },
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

internal fun shouldShowInitialPageSkeleton(
    loaded: Boolean,
    state: LocalWorkspaceState,
): Boolean {
    val resolved = state.page != null ||
        state.readProblem != null ||
        state.foodUnavailable != null ||
        state.attachmentReviewRequired ||
        state.operation != null
    if (loaded || resolved) return false
    return state.busy == LocalWorkBusy.NONE || state.busy == LocalWorkBusy.READING
}

/** A refresh clears the authorized page too. Keep the search field and local drafts mounted then. */
@Composable
internal fun initialPageLoading(state: LocalWorkspaceState, owner: Any): Boolean {
    val loaded = remember(owner, state.workflow) { booleanArrayOf(false) }
    val resolved = state.page != null ||
        state.readProblem != null ||
        state.foodUnavailable != null ||
        state.attachmentReviewRequired ||
        state.operation != null
    if (resolved) loaded[0] = true
    return shouldShowInitialPageSkeleton(loaded[0], state)
}
