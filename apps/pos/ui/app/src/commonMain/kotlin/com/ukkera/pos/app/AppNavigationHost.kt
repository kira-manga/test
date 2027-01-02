package com.ukkera.pos.app

import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.BackCoordinator
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationEntry
import com.ukkera.pos.app.navigation.NavigationState
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.ui.*
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Single authoritative back-navigation dispatcher shared by [UkkeraApp] and [NavigationHost]
 * so `BranchSignIn` exit back to station options behaves identically across header taps,
 * Escape key, and platform back gestures.
 */
internal fun handleAppBackNavigation(
    runtime: UkkeraRuntime,
    state: NavigationState,
    token: NavigationToken,
    hasLocalSetup: Boolean,
    onExitRequest: () -> Unit,
) {
    if (!state.attached || runtime.closed) return
    val isSingleEntryBranchSignIn = hasLocalSetup &&
        state.root == SecurityRoot.BRANCH_SIGN_IN &&
        state.activeStack.size == 1 &&
        state.activeEntry.route == AppRoute.BranchSignIn
    if (isSingleEntryBranchSignIn) {
        if (runtime.navigator.isCurrent(token)) {
            runtime.navigate(NavigationAction.Back, token)
            onExitRequest()
        }
    } else {
        runtime.navigate(NavigationAction.Back, token, onExitRequest)
    }
}

@Composable
internal fun NavigationHost(
    runtime: UkkeraRuntime,
    state: NavigationState,
    exit: () -> Unit,
    onLocalSetupRequest: (() -> Unit)?,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)?,
    onMasterServiceRequest: (() -> Unit)?,
    localSetupController: LocalSetupController? = null,
    onReopenOwnerOnboarding: (() -> Unit)? = null,
    registerCashierSearch: ((() -> Unit)?) -> Unit,
) {
    val rootScope = runtime.rootScope
    val token = runtime.navigator.token()
    DisposableEffect(state.rootGeneration, state.activeEntry.id) {
        PosUiDiagnostics.emit(PosUiDiagnostics.Event.SCREEN_OPEN, state.activeEntry.route)
        onDispose { PosUiDiagnostics.emit(PosUiDiagnostics.Event.SCREEN_CLOSE, state.activeEntry.route) }
    }
    // All stacks remain decorated while only one is displayed: tab switches retain intended VMs.
    val decorated = state.stacks.mapValues { (area, entries) ->
        key(area) {
            rememberDecoratedNavEntries(
                backStack = entries,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(viewModelStoreOwner = rootScope),
                ),
                entryProvider = entryProvider<NavigationEntry> {
                    entry<NavigationEntry>(clazzContentKey = { "${state.rootGeneration}:${it.id}" }) { current ->
                        val title = areaTitle(RouteRegistry.area(current.route))
                        Box(Modifier.fillMaxSize().semantics { paneTitle = title }) {
                            val model = koinViewModel<EntryViewModel>(key = "entry-${current.id}", scope = rootScope.koinScope, parameters = { parametersOf(current.id) })
                            // Nav3 caches entry content by backstack. Observe policy-only revisions
                            // inside that cached content, not merely in its remembered provider.
                            val entryNavigation by runtime.navigator.state.collectAsState()
                            // An outgoing animated entry must NEVER capture the incoming entry's identity.
                            val entryToken = runtime.navigator.token().copy(
                                rootGeneration = entryNavigation.rootGeneration,
                                revision = entryNavigation.revision,
                                structuralRevision = entryNavigation.structuralRevision,
                                entryId = current.id,
                                area = RouteRegistry.area(current.route),
                            )
                            EntryAdapter(
                                runtime,
                                current.route,
                                model,
                                entryToken,
                                exit,
                                onLocalSetupRequest,
                                onEmployeePolicyRequest,
                                onMasterServiceRequest,
                                localSetupController,
                                onReopenOwnerOnboarding,
                                registerCashierSearch,
                            )
                        }
                    }
                },
            )
        }
    }
    val topBarOverrideRegistry = LocalTopBarOverrideRegistry.current
    val preview = BackCoordinator.allowsPredictivePreview(state) && topBarOverrideRegistry?.activeOverride == null
    val sceneStrategies = remember(preview) { listOf(DynamicBackPreviewStrategy(preview)) }
    // Keep one Scene type and one NavDisplay across preview-eligibility changes so the active
    // SaveableStateProvider key is never mounted twice during a leave-confirmation transition,
    // while still stripping Scene.previousEntries whenever predictive back preview is disallowed.
    val handleBack: () -> Unit = {
        val activeOverride = topBarOverrideRegistry?.activeOverride
        if (activeOverride != null) {
            activeOverride.onNavigateUp()
        } else {
            handleAppBackNavigation(
                runtime = runtime,
                state = state,
                token = token,
                hasLocalSetup = onLocalSetupRequest != null,
                onExitRequest = exit,
            )
        }
    }
    // Registered before the destinations: what a screen has open closes before the screen itself.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = !preview && state.attached,
        onBackCompleted = {
            state.confirmation?.let { runtime.cancelLeave(it.id) }
                ?: handleBack()
        },
    )
    NavDisplay(
        entries = decorated.getValue(state.selectedArea),
        modifier = Modifier.fillMaxSize(),
        sceneStrategies = sceneStrategies,
        onBack = handleBack,
    )
}

private data class DynamicBackPreviewStrategy(private val allowPreview: Boolean) : SceneStrategy<NavigationEntry> {
    override fun SceneStrategyScope<NavigationEntry>.calculateScene(entries: List<NavEntry<NavigationEntry>>): Scene<NavigationEntry> =
        PosNavScene(entries.last(), if (allowPreview) entries.dropLast(1) else emptyList())
}

private data class PosNavScene(
    val entry: NavEntry<NavigationEntry>,
    override val previousEntries: List<NavEntry<NavigationEntry>>,
) : Scene<NavigationEntry> {
    override val key: Any get() = entry.contentKey
    override val entries: List<NavEntry<NavigationEntry>> = listOf(entry)
    override val content: @Composable () -> Unit = { entry.Content() }
}

@Composable
private fun EntryAdapter(
    runtime: UkkeraRuntime,
    route: AppRoute,
    model: EntryViewModel,
    token: NavigationToken,
    exit: () -> Unit,
    onLocalSetupRequest: (() -> Unit)?,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)?,
    onMasterServiceRequest: (() -> Unit)?,
    localSetupController: LocalSetupController?,
    onReopenOwnerOnboarding: (() -> Unit)?,
    registerCashierSearch: ((() -> Unit)?) -> Unit,
) {
    val entryState by model.state.collectAsState()
    val training = runtime.rootScope.session.training
    if (route is AppRoute.StationUtility) {
        if (runtime.navigator.isActiveEntry(token)) when (route) {
            is AppRoute.StationSettings -> StationSettingsScreen(runtime, token)
        }
        return
    }
    if (route == AppRoute.SessionAccess) {
        LocalSessionAccessScreen(runtime, token)
        return
    }
    if (training == null && runtime.navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE) {
        if (route == AppRoute.SetupClosure || route is AppRoute.Task && RouteRegistry.area(route) == AppArea.SETUP) {
            LocalSetupClosureScreen(runtime, token, model, route)
            return
        }
        LocalWorkflowScreen(
            runtime,
            route,
            model,
            token,
            onEmployeePolicyRequest,
            registerSearchShortcut = registerCashierSearch,
            localSetupController = localSetupController,
            onReopenOwnerOnboarding = onReopenOwnerOnboarding,
        )
        return
    }
    when (route) {
        is AppRoute.StationUtility -> Unit
        is AppRoute.Task -> LiveUnavailableScreen(RouteRegistry.area(route))
        AppRoute.Start -> WelcomeScreen(runtime, token, onLocalSetupRequest)
        AppRoute.BranchSignIn -> SignInScreen(
            runtime,
            token,
            company = false,
            onLocalSetupRequest = onLocalSetupRequest,
            onMasterServiceRequest = onMasterServiceRequest,
            onBackToEntry = if (onLocalSetupRequest != null) exit else null,
        )
        AppRoute.LocalEnrollment -> EnrollmentScreen(runtime, token)
        AppRoute.CompanySignIn -> SignInScreen(runtime, token, company = true)
        AppRoute.SessionAccess -> Unit // Status is handled before any business-controller access.
        AppRoute.Cashier -> if (training != null) CashierScreen(
            training,
            entryState,
            model::change,
            review = { runtime.navigate(NavigationAction.Push(AppRoute.QuotePreview), token) },
            registerSearchShortcut = registerCashierSearch,
        ) else LiveUnavailableScreen(AppArea.CASHIER)
        AppRoute.QuotePreview -> if (training != null) QuoteScreen(
            training,
            back = { runtime.navigate(NavigationAction.Back, token, exit) },
        ) else LiveUnavailableScreen(AppArea.CASHIER)
        AppRoute.Orders -> if (training != null) OrdersScreen { id -> runtime.navigate(NavigationAction.Push(AppRoute.Order(id)), token) } else LiveUnavailableScreen(AppArea.ORDERS)
        is AppRoute.Order -> if (training != null) OrderDetailScreen(route.orderId) else LiveUnavailableScreen(AppArea.ORDERS)
        AppRoute.Food, is AppRoute.FoodOrder, is AppRoute.FoodStation, is AppRoute.FoodHandoff -> FoodUnavailableTraining()
        AppRoute.Drawer -> if (training != null) DrawerScreen(entryState, model::change) else LiveUnavailableScreen(AppArea.DRAWER)
        AppRoute.Stock -> if (training != null) StockScreen(training, entryState, model::change) else LiveUnavailableScreen(AppArea.STOCK)
        AppRoute.Reports -> ReportsScreen()
        AppRoute.Setup -> SetupScreen(runtime.dependencies.platform) { step -> runtime.navigate(NavigationAction.Push(AppRoute.SetupStep(step)), token) }
        is AppRoute.SetupStep -> SetupStepScreen(route.step, training != null, entryState, model::change)
        AppRoute.SetupClosure -> LiveUnavailableScreen(AppArea.SETUP)
        AppRoute.Catalog, AppRoute.People, AppRoute.Purchasing, AppRoute.Devices, AppRoute.CompanySettings ->
            CompanyScreen(RouteRegistry.area(route), training)
    }
}
