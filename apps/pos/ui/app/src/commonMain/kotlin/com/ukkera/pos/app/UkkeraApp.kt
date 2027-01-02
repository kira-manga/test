package com.ukkera.pos.app

import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationState
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.RouteAccessPolicy
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.training.TrainingHubSheet
import com.ukkera.pos.app.training.TrainingTourController
import com.ukkera.pos.app.training.buildSpotlightStepUi
import com.ukkera.pos.app.ui.*
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Shared native CMP root. The caller owns and retains [runtime] across ordinary recomposition. */
@Composable
fun UkkeraApp(
    runtime: UkkeraRuntime,
    onExitRequest: () -> Unit = {},
    onLocalSetupRequest: (() -> Unit)? = null,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)? = null,
    onMasterServiceRequest: (() -> Unit)? = null,
    preferredInitialArea: AppArea? = null,
    onPreferredInitialAreaConsumed: () -> Unit = {},
    lanConnectionBanner: LocalLanConnectionBannerState = LocalLanConnectionBannerState(),
    onRetryLanReconnect: (() -> Unit)? = null,
    localSetupController: LocalSetupController? = null,
) {
    val navigation by runtime.navigator.state.collectAsState()
    val presentation by runtime.presentation.collectAsState()
    val setupView = localSetupController?.state?.collectAsState()?.value
    LaunchedEffect(Unit) { installPosNoticeTelemetry() }
    val currentOnPreferredInitialAreaConsumed by rememberUpdatedState(onPreferredInitialAreaConsumed)
    val token = runtime.navigator.token()
    val platformBack = rememberPlatformBack()
    val topBarOverrideRegistry = remember(navigation.rootGeneration) { PosTopBarOverrideRegistry() }
    val goBack: () -> Unit = {
        val activeOverride = topBarOverrideRegistry.activeOverride
        when {
            !navigation.attached -> Unit
            activeOverride != null -> activeOverride.onNavigateUp()
            platformBack != null -> platformBack()
            else -> handleAppBackNavigation(
                runtime = runtime,
                state = navigation,
                token = token,
                hasLocalSetup = onLocalSetupRequest != null,
                onExitRequest = onExitRequest,
            )
        }
    }
    var escapeDown by remember { mutableStateOf(false) }
    var cashierSearchShortcut by remember { mutableStateOf<(() -> Unit)?>(null) }
    var moreSheetOpen by remember(navigation.rootGeneration) { mutableStateOf(false) }
    var onboardingReopenedManually by remember(navigation.rootGeneration) { mutableStateOf(false) }
    var appliedPreferredArea by remember(navigation.rootGeneration, preferredInitialArea) { mutableStateOf(false) }
    val tourController = remember { TrainingTourController() }
    val spotlightRegistry = remember { SpotlightAnchorRegistry() }
    val trainingSurface = presentation.training ||
        runtime.dependencies.compositionMode == LocalSetupCompositionMode.TRAINING
    val allowed = presentation.display?.allowedAreas.orEmpty()
    val isOwnerOrBranchManager = AppArea.SETUP in allowed &&
        AppArea.DRAWER in allowed &&
        (AppArea.PEOPLE in allowed || AppArea.DEVICES in allowed)
    val showAutoOnboarding = navigation.root == SecurityRoot.BRANCH_WORKSPACE &&
        !trainingSurface &&
        !presentation.remoteMasterClient &&
        localSetupController != null &&
        setupView != null &&
        setupView.quickOwnerCustodyAvailable &&
        !setupView.ownerOnboardingCompleted &&
        isOwnerOrBranchManager
    val canReopenOwnerOnboarding = navigation.root == SecurityRoot.BRANCH_WORKSPACE &&
        !trainingSurface &&
        !presentation.remoteMasterClient &&
        localSetupController != null &&
        setupView != null &&
        isOwnerOrBranchManager
    val showOwnerOnboarding = showAutoOnboarding || (onboardingReopenedManually && canReopenOwnerOnboarding)
    LaunchedEffect(
        moreSheetOpen,
        onboardingReopenedManually,
        navigation.confirmation,
        navigation.activeEntry.id,
    ) {
        escapeDown = false
    }
    TrainingTourNavigationSync(
        tourController = tourController,
        runtime = runtime,
        trainingSurface = trainingSurface,
        navigation = navigation,
    )
    DisposableEffect(runtime) {
        runtime.attachHost()
        onDispose { runtime.detachHost() }
    }
    DisposableEffect(spotlightRegistry) {
        onDispose { spotlightRegistry.hostCoordinates = null }
    }
    // Native employee entry has already made the workspace choice. Whenever the root returns to
    // BOOTSTRAP (initial entry, sign-out, lock, or exit training), land directly on BranchSignIn
    // with a visible Back to station options button instead of stranding on WelcomeScreen.
    LaunchedEffect(runtime, navigation.root, navigation.rootGeneration, onLocalSetupRequest != null) {
        if (onLocalSetupRequest != null && navigation.root == SecurityRoot.BOOTSTRAP && !runtime.closed) {
            runtime.openSignIn(company = false, runtime.navigator.token())
        }
    }
    LaunchedEffect(
        runtime,
        navigation.root,
        navigation.rootGeneration,
        navigation.selectedArea == AppArea.SESSION,
        presentation.training,
        presentation.display?.allowedAreas?.isNotEmpty() == true,
    ) {
        if (navigation.root == SecurityRoot.BRANCH_WORKSPACE &&
            !presentation.training &&
            navigation.selectedArea != AppArea.SESSION &&
            presentation.display?.allowedAreas?.isNotEmpty() == true
        ) {
            runtime.notifyPendingChanged()
        }
    }
    LaunchedEffect(navigation.isWorkspace, navigation.rootGeneration, preferredInitialArea) {
        val target = preferredInitialArea
        if (target != null && !appliedPreferredArea && navigation.isWorkspace) {
            appliedPreferredArea = true
            if (target in navigation.stacks && navigation.selectedArea != target) {
                runtime.navigate(NavigationAction.SelectArea(target), runtime.navigator.token())
            }
            currentOnPreferredInitialAreaConsumed()
        }
    }
    // Successful authentication removes its sign-in entry/coroutine scope. Authorization of
    // quarantined routes instead belongs to this new root, canceled on logout or host removal.
    LaunchedEffect(runtime, navigation.rootGeneration) { runtime.restoreAuthenticatedRoutes() }
    LaunchedEffect(runtime, navigation.rootGeneration) { runtime.monitorAuthenticatedSession() }
    CompositionLocalProvider(
        LocalAppLanguage provides presentation.language,
        LocalLayoutDirection provides presentation.language.direction,
        LocalTopBarOverrideRegistry provides topBarOverrideRegistry,
        LocalSpotlightRegistry provides spotlightRegistry,
        LocalOnTrainingAnchorInteracted provides tourController::onAnchorInteracted,
        LocalOwnerOnboardingActive provides showOwnerOnboarding,
    ) {
        PosTheme {
            Surface(
                Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed)) {
                        val focusSearch = cashierSearchShortcut
                        if (navigation.confirmation == null && focusSearch != null) {
                            focusSearch()
                            true
                        } else false
                    } else if (event.key != Key.Escape) false
                    else {
                        if (event.type == KeyEventType.KeyUp) escapeDown = false
                        if (event.type == KeyEventType.KeyDown && !escapeDown) {
                            escapeDown = true
                            val confirmation = navigation.confirmation
                            val currentTour = tourController.state.value
                            if (currentTour.isTourActive) tourController.skipTour()
                            else if (currentTour.hubOpen) tourController.closeHub()
                            else if (onboardingReopenedManually && !showAutoOnboarding) onboardingReopenedManually = false
                            else if (runtime.pendingDrawerOpen.value) runtime.closePendingDrawer()
                            else if (moreSheetOpen) moreSheetOpen = false
                            else if (confirmation != null) runtime.cancelLeave(confirmation.id)
                            else goBack()
                        }
                        true
                    }
                },
                color = CanvasBg,
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val fontScale = LocalDensity.current.fontScale
                    val expanded = usesSidebar(maxWidth.value, fontScale)
                    val rail = usesNavigationRail(maxWidth.value, fontScale)
                    val compactPhone = !expanded && !rail
                    val narrowSidebar = maxWidth < 1040.dp
                    val isCompactBottomBarVisible = compactPhone && navigation.isWorkspace
                    var hostSize by remember { mutableStateOf(IntSize.Zero) }
                    val openTrainingHub: () -> Unit = {
                        tourController.openHub(contextArea = navigation.selectedArea)
                    }
                    val openStationSettings: (() -> Unit)? = if (runtime.stationSettingsAvailable()) {
                        {
                            if (AppArea.DEVICES in navigation.stacks &&
                                RouteAccessPolicy.presents(presentation.display?.workspaceMode, AppRoute.StationHardware)
                            ) {
                                runtime.openDestination(AppRoute.StationHardware, token)
                            } else {
                                runtime.navigate(NavigationAction.Push(AppRoute.StationSettings(navigation.selectedArea)), token)
                            }
                        }
                    } else null
                    Box(
                        Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { coords ->
                                spotlightRegistry.hostCoordinates = coords
                                if (coords.size != hostSize) {
                                    hostSize = coords.size
                                }
                            },
                    ) {
                        Row(Modifier.fillMaxSize()) {
                            if (expanded && navigation.isWorkspace) {
                                Sidebar(runtime, navigation, presentation, token, onExitRequest, trainingSurface, narrowSidebar)
                            } else if (rail && navigation.isWorkspace) {
                                NavigationRailBar(runtime, navigation, token, onExitRequest, trainingSurface)
                            }
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                Header(
                                    runtime = runtime,
                                    state = navigation,
                                    presentation = presentation,
                                    token = token,
                                    hasSideNav = navigation.isWorkspace && (expanded || rail),
                                    exit = onExitRequest,
                                    trainingSurface = trainingSurface,
                                    onOpenPendingDrawer = { runtime.openPendingDrawer() },
                                    onOpenStationHardware = openStationSettings,
                                    onOpenTrainingHub = openTrainingHub,
                                    onBack = goBack,
                                )
                                ConnectionStrip(
                                    runtime, presentation, token, lanConnectionBanner,
                                    onRetryLanReconnect,
                                )
                                if (trainingSurface) PosStatusStrip(
                                    copy(if (presentation.training) Copy.SYNTHETIC_BANNER else Copy.COMPOSITION_TRAINING_BANNER),
                                )
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    // Root reset discards all old protected animations/saveable owners, not an overlay.
                                    if (!runtime.closed) key(navigation.rootGeneration) {
                                        NavigationHost(
                                            runtime,
                                            navigation,
                                            onExitRequest,
                                            onLocalSetupRequest,
                                            onEmployeePolicyRequest,
                                            onMasterServiceRequest,
                                            localSetupController = localSetupController,
                                            onReopenOwnerOnboarding = if (canReopenOwnerOnboarding) {
                                                { onboardingReopenedManually = true }
                                            } else null,
                                        ) {
                                            cashierSearchShortcut = it
                                        }
                                    }
                                }
                                if (isCompactBottomBarVisible) {
                                    CompactBottomBarWithImeGuard(
                                        state = navigation,
                                        hasMoreActions = !trainingSurface && navigation.root == SecurityRoot.BRANCH_WORKSPACE,
                                        onSelect = { area -> runtime.selectPrimaryArea(area, token) },
                                        onOpenMore = { moreSheetOpen = true },
                                    )
                                }
                            }
                        }
                        if (showOwnerOnboarding) {
                            OwnerOnboardingWizardOverlay(
                                runtime = runtime,
                                token = token,
                                presentation = presentation,
                                localSetupController = requireNotNull(localSetupController),
                                setupView = requireNotNull(setupView),
                                canDismissWithoutCompleting = onboardingReopenedManually && !showAutoOnboarding,
                                onDismissWithoutCompleting = { onboardingReopenedManually = false },
                                onOpenTrainingHub = openTrainingHub,
                                onCompleted = {
                                    onboardingReopenedManually = false
                                    if (AppArea.CASHIER in navigation.stacks) {
                                        runtime.selectPrimaryArea(AppArea.CASHIER, runtime.navigator.token())
                                    }
                                },
                            )
                        }
                        TrainingSpotlightOverlayLayer(
                            tourController = tourController,
                            spotlightRegistry = spotlightRegistry,
                            language = presentation.language,
                            viewportSize = hostSize,
                            bottomSafeInset = if (isCompactBottomBarVisible && !showOwnerOnboarding) 76.dp else 0.dp,
                        )
                    }
                    if (moreSheetOpen && compactPhone && navigation.isWorkspace) {
                        CompactMoreWorkspacesDialog(
                            runtime = runtime,
                            state = navigation,
                            presentation = presentation,
                            token = token,
                            onDismiss = { moreSheetOpen = false },
                            onSelect = { area ->
                                moreSheetOpen = false
                                runtime.selectPrimaryArea(area, token)
                            },
                            onOpenStationHardware = openStationSettings?.let { open ->
                                {
                                    moreSheetOpen = false
                                    open()
                                }
                            },
                            onOpenPendingDrawer = {
                                moreSheetOpen = false
                                runtime.openPendingDrawer()
                            },
                            onOpenTrainingHub = {
                                moreSheetOpen = false
                                openTrainingHub()
                            },
                        )
                    }
                    TrainingHubSheetHost(
                        tourController = tourController,
                        trainingSurface = trainingSurface,
                        navigation = navigation,
                        runtime = runtime,
                        token = token,
                    )
                    GlobalPendingSheetHost(
                        runtime = runtime,
                        navigation = navigation,
                        trainingSurface = trainingSurface,
                        token = token,
                    )
                    navigation.confirmation?.let { pending ->
                        AlertDialog(
                            onDismissRequest = { runtime.cancelLeave(pending.id) },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = SurfaceWhite,
                            title = { Text(copy(Copy.DISCARD_TITLE)) },
                            text = { Text(copy(if (trainingSurface) Copy.DISCARD_BODY else Copy.LIVE_DISCARD_BODY)) },
                            confirmButton = {
                                Button(
                                    onClick = { runtime.confirmLeave(pending.id, onExitRequest) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) { Text(copy(Copy.DISCARD_LEAVE)) }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { runtime.cancelLeave(pending.id) },
                                    modifier = Modifier.touchTarget(),
                                ) { Text(copy(Copy.KEEP_WORKING)) }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Focused leaf syncing guided-tour step target areas without recomposing the root shell. */
@Composable
private fun TrainingTourNavigationSync(
    tourController: TrainingTourController,
    runtime: UkkeraRuntime,
    trainingSurface: Boolean,
    navigation: NavigationState,
) {
    val tourState by tourController.state.collectAsState()
    LaunchedEffect(
        tourState.activeStep?.id,
        tourState.isReadOnlyLiveTour,
        trainingSurface,
        navigation.isWorkspace,
        navigation.guard,
    ) {
        val targetArea = tourState.activeStep?.targetArea
        if (navigation.isWorkspace &&
            targetArea != null &&
            targetArea in navigation.stacks &&
            navigation.selectedArea != targetArea &&
            (trainingSurface || (tourState.isReadOnlyLiveTour && navigation.guard == LeaveGuard.CLEAN))
        ) {
            runtime.selectPrimaryArea(targetArea, runtime.navigator.token())
        }
    }
}

/** Focused leaf collecting `tourState` for the spotlight overlay without recomposing workspace screens. */
@Composable
private fun TrainingSpotlightOverlayLayer(
    tourController: TrainingTourController,
    spotlightRegistry: SpotlightAnchorRegistry,
    language: AppLanguage,
    viewportSize: IntSize,
    bottomSafeInset: Dp,
) {
    val tourState by tourController.state.collectAsState()
    val spotlightStepUi = buildSpotlightStepUi(
        state = tourState,
        registry = spotlightRegistry,
        language = language,
    )
    if (spotlightStepUi != null) {
        PosSpotlightOverlay(
            step = spotlightStepUi,
            registry = spotlightRegistry,
            viewportSize = viewportSize,
            onNext = { tourController.nextStep() },
            onBack = { tourController.previousStep() },
            onSkip = { tourController.skipTour() },
            onRestart = { tourController.restartModule() },
            bottomSafeInset = bottomSafeInset,
        )
    }
}

/** Focused leaf collecting `tourState` for the Training Hub modal sheet. */
@Composable
private fun TrainingHubSheetHost(
    tourController: TrainingTourController,
    trainingSurface: Boolean,
    navigation: NavigationState,
    runtime: UkkeraRuntime,
    token: NavigationToken,
) {
    val tourState by tourController.state.collectAsState()
    if (!tourState.hubOpen) return
    TrainingHubSheet(
        visible = true,
        tourState = tourState,
        isLiveWorkspace = !trainingSurface,
        onDismiss = { tourController.closeHub() },
        onStartModule = { id -> tourController.startModule(id, readOnly = !trainingSurface) },
        onStartFullWalkthrough = { tourController.startFullWalkthrough(readOnly = !trainingSurface) },
        onSwitchToSandbox = if (!trainingSurface && (navigation.isWorkspace || navigation.root == SecurityRoot.BOOTSTRAP)) {
            {
                tourController.closeHub()
                if (navigation.isWorkspace) {
                    runtime.lock(token)
                }
                runtime.openTraining(company = false, token = runtime.navigator.token())
                tourController.openHub(contextArea = AppArea.CASHIER)
            }
        } else null,
    )
}

/** Focused leaf collecting `pendingDrawerOpen` & `globalPending` so pending polls never recompose the shell. */
@Composable
private fun GlobalPendingSheetHost(
    runtime: UkkeraRuntime,
    navigation: NavigationState,
    trainingSurface: Boolean,
    token: NavigationToken,
) {
    val pendingDrawerOpen by runtime.pendingDrawerOpen.collectAsState()
    if (!pendingDrawerOpen || navigation.root != SecurityRoot.BRANCH_WORKSPACE || trainingSurface) return
    val globalPending by runtime.globalPending.collectAsState()
    GlobalPendingOperationsSheet(
        state = globalPending,
        onDismiss = { runtime.closePendingDrawer() },
        onRefresh = { runtime.notifyPendingChanged() },
        onSubmitAndClear = { item ->
            item.operationId?.let { runtime.globalPendingCoordinator.submitAndClearWorkflowOp(it) }
        },
        onConfirmAndClear = { item ->
            when (item.queue) {
                GlobalPendingQueue.WORKFLOW ->
                    item.operationId?.let { runtime.globalPendingCoordinator.confirmAndClearWorkflowOp(it) }
                GlobalPendingQueue.ADMINISTRATION ->
                    item.requestId?.let { runtime.globalPendingCoordinator.confirmAndClearAdminOp(it) }
                GlobalPendingQueue.EMPLOYEE_CREATION ->
                    runtime.globalPendingCoordinator.confirmAndClearEmployeeCreationOp()
            }
        },
        onCheckStatus = { item ->
            when (item.queue) {
                GlobalPendingQueue.WORKFLOW ->
                    item.operationId?.let { runtime.globalPendingCoordinator.checkWorkflowOpStatus(it) }
                GlobalPendingQueue.ADMINISTRATION ->
                    item.requestId?.let { runtime.globalPendingCoordinator.checkAdminOpStatus(it) }
                GlobalPendingQueue.EMPLOYEE_CREATION ->
                    runtime.globalPendingCoordinator.checkEmployeeCreationOpStatus()
            }
        },
        onOpenOrigin = { item ->
            runtime.globalPendingCoordinator.openOriginScreen(item, token)
        },
    )
}

/** Text-size-aware breakpoint, independent of platform and locale. */
fun usesSidebar(widthDp: Float, fontScale: Float): Boolean = widthDp / fontScale.coerceAtLeast(1f) >= 840f

/** Tablet / medium breakpoint using an 84dp dark navigation rail. */
fun usesNavigationRail(widthDp: Float, fontScale: Float): Boolean {
    val effective = widthDp / fontScale.coerceAtLeast(1f)
    return effective >= 600f && effective < 840f
}

/**
 * Connection state for the whole workspace. The current screen, its draft and any physical binding
 * stay untouched underneath; retry rechecks the same session and never signs out or pairs again.
 */
@Composable
private fun ConnectionStrip(
    runtime: UkkeraRuntime,
    presentation: RuntimePresentation,
    token: NavigationToken,
    lan: LocalLanConnectionBannerState,
    onRetryLan: (() -> Unit)?,
) {
    val offline = lan.status == LocalLanConnectionBannerStatus.OFFLINE
    val lanReconnecting = lan.status == LocalLanConnectionBannerStatus.RECONNECTING
    val sessionOnly = lan.status == LocalLanConnectionBannerStatus.HIDDEN
    if (sessionOnly && !presentation.sessionReconnecting) return
    val message = when {
        offline -> posText(Res.string.wave_connection_1_en, Res.string.wave_connection_1_ar)
        lanReconnecting -> posText(Res.string.wave_connection_0_en, Res.string.wave_connection_0_ar)
        else -> copy(Copy.SYNC_STATUS_RECONNECTING)
    }
    PosStatusStrip(
        text = message,
        problem = if (offline) PosProblem(code = "POS-NET-002", screen = "workspace.connection",
            severity = ProblemSeverity.WARNING, message = message) else null,
        busy = lanReconnecting || sessionOnly && presentation.refreshingSession,
        modifier = Modifier.testTag("connection-strip"),
    ) {
        val retry: (() -> Unit)? = if (sessionOnly) ({ runtime.retryConnection(token) }) else onRetryLan.takeIf { offline }
        retry?.let {
            TextButton(onClick = it, enabled = !sessionOnly || !presentation.refreshingSession) {
                Text(posText(Res.string.wave_retry_en, Res.string.wave_retry_ar))
            }
        }
    }
}

/** Real station hardware only. Training surfaces never reach a physical printer or drawer. */
private fun UkkeraRuntime.stationSettingsAvailable(): Boolean =
    navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE && !presentation.value.training &&
        dependencies.compositionMode != LocalSetupCompositionMode.TRAINING &&
        dependencies.peripherals.capabilities.let {
            it.supportsTcpEscPos || it.supportsUsbEscPos || it.supportsBluetoothEscPos ||
                it.supportsSerialScanner || it.supportsSerialScale
        }

@Composable
private fun CompactBottomBarWithImeGuard(
    state: NavigationState,
    hasMoreActions: Boolean,
    onSelect: (AppArea) -> Unit,
    onOpenMore: () -> Unit,
) {
    // Reading WindowInsets.ime inside this leaf composable prevents keyboard animation frames
    // from triggering full-tree recomposition across NavigationHost and active screens.
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (!imeVisible) {
        CompactBottomBar(
            state = state,
            hasMoreActions = hasMoreActions,
            onSelect = onSelect,
            onOpenMore = onOpenMore,
        )
    }
}

@Composable
internal fun StationSettingsScreen(runtime: UkkeraRuntime, token: NavigationToken) {
    if (!runtime.stationSettingsAvailable()) { LiveUnavailableScreen(token.area); return }
    val presentation by runtime.presentation.collectAsState()
    var dirty by remember(token.entryId) { mutableStateOf(false) }
    DisposableEffect(runtime, token.entryId, dirty) {
        val guard = if (dirty) runtime.navigator.registerGuard(token.entryId, LeaveGuard.DIRTY) else null
        onDispose { guard?.let(runtime.navigator::removeGuard) }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 1100.dp).fillMaxWidth()) {
            LocalPeripheralsSettingsSection(
                gateway = runtime.dependencies.peripherals,
                branchName = presentation.display?.branchName,
                actorName = presentation.display?.actorName,
                onUnsavedChangesChanged = { dirty = it },
            )
        }
    }
}
