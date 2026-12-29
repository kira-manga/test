package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.*
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.*
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class Wave9Nav3AndRoleAccessTest {
    private fun display(vararg areas: AppArea) = TrainingWorkspace.display(company = false).copy(allowedAreas = areas.toSet())

    @Test fun inventoryCannotOpenOrdersThroughAnyPresentationShortcut() {
        val nav = AppNavigator()
        nav.replaceRoot(SecurityRoot.BRANCH_WORKSPACE, display(AppArea.STOCK))
        assertEquals(setOf(AppArea.STOCK), nav.state.value.stacks.keys)
        for (action in listOf(NavigationAction.SelectArea(AppArea.ORDERS),
            NavigationAction.Push(AppRoute.Orders), NavigationAction.Push(AppRoute.Kitchen))) {
            assertEquals(NavigationResult.IGNORED, nav.navigate(action, nav.token()))
        }
        assertEquals(AppRoute.Stock, nav.state.value.activeEntry.route)
    }

    @Test fun taskDestinationsHaveIndependentIdentityAndPopToTheirOwner() {
        val routes = listOf(AppRoute.QuickAddProduct, AppRoute.DetailedProduct, AppRoute.PricePolicy,
            AppRoute.FoodConfiguration, AppRoute.ReturnRights, AppRoute.CatalogRelease, AppRoute.SerialRegistration,
            AppRoute.RoleTemplates, AppRoute.StationHardware, AppRoute.SetupConfiguration, AppRoute.SetupCatalogImport,
            AppRoute.SetupOpening, AppRoute.RegisterRecovery, AppRoute.OrderExceptions, AppRoute.ManagerDashboard)
        for (route in routes) {
            val nav = AppNavigator()
            nav.replaceRoot(SecurityRoot.BRANCH_WORKSPACE, display(RouteRegistry.area(route)))
            if (RouteRegistry.area(route) == AppArea.SETUP) {
                assertEquals(NavigationResult.CHANGED, nav.navigate(NavigationAction.Push(AppRoute.SetupClosure), nav.token()))
            }
            val parent = nav.state.value.activeEntry
            assertEquals(NavigationResult.CHANGED, nav.navigate(NavigationAction.Push(route), nav.token()))
            assertFalse(RouteRegistry.restorable(route))
            assertNotEquals(parent.id, nav.state.value.activeEntry.id)
            assertEquals(NavigationResult.CHANGED, nav.navigate(NavigationAction.Back, nav.token()))
            assertEquals(parent, nav.state.value.activeEntry)
        }
    }

    @Test fun pauseRetainsParentAndGuardChangesDoNotInvalidateAnInitialRead() {
        val paused = mutableListOf<Long>()
        val retired = mutableListOf<Long>()
        val nav = AppNavigator(beforeEntryDeparture = { retired.add(it) }, beforeEntryPause = { paused.add(it) })
        nav.replaceRoot(SecurityRoot.BRANCH_WORKSPACE, display(AppArea.CATALOG, AppArea.PEOPLE))
        retired.clear()
        val parent = nav.token()
        nav.registerGuard(parent.entryId, LeaveGuard.CLEAN)
        assertFalse(nav.isCurrent(parent))
        assertTrue(nav.isStructurallyCurrent(parent))
        nav.navigate(NavigationAction.Push(AppRoute.DetailedProduct), nav.token())
        val child = nav.token()
        nav.navigate(NavigationAction.SelectArea(AppArea.PEOPLE), child)
        assertFalse(nav.isStructurallyCurrent(child))
        assertTrue(retired.isEmpty())
        assertEquals(listOf(parent.entryId, child.entryId), paused)
        nav.navigate(NavigationAction.SelectArea(AppArea.CATALOG), nav.token())
        assertEquals(child.entryId, nav.token().entryId)
        nav.navigate(NavigationAction.Back, nav.token())
        assertEquals(listOf(child.entryId), retired)
    }

    @Test fun siblingDestinationsReplaceEachOtherAndBackReturnsToTheAreaRoot() {
        val runtime = UkkeraRuntime(AppDependencies(platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
        try {
            val nav = runtime.navigator
            nav.replaceRoot(SecurityRoot.BRANCH_WORKSPACE, display(AppArea.ORDERS, AppArea.REPORTS))
            val root = nav.state.value.stacks.getValue(AppArea.ORDERS).single()
            val siblings = listOf(AppRoute.OrderExceptions, AppRoute.Returns, AppRoute.Food, AppRoute.Kitchen, AppRoute.Fulfillment)
            // More moves than the bounded history could hold if each one were stacked.
            repeat(4) {
                for (route in siblings) {
                    runtime.openDestination(route, nav.token())
                    assertEquals(listOf(AppRoute.Orders, route), nav.state.value.activeStack.map { it.route })
                }
            }
            runtime.navigate(NavigationAction.Back, nav.token())
            assertEquals(root, nav.state.value.activeEntry)
            // From another area the destination still opens above that area's own first screen.
            runtime.navigate(NavigationAction.SelectArea(AppArea.REPORTS), nav.token())
            val stale = nav.token()
            runtime.openDestination(AppRoute.OrderExceptions, stale)
            assertEquals(listOf(AppRoute.Orders, AppRoute.OrderExceptions), nav.state.value.activeStack.map { it.route })
            runtime.openDestination(AppRoute.Returns, stale)
            assertEquals(AppRoute.OrderExceptions, nav.state.value.activeEntry.route)
            // An unsaved draft is asked about before a sibling may replace it.
            nav.registerGuard(nav.state.value.activeEntry.id, LeaveGuard.DIRTY)
            runtime.openDestination(AppRoute.Returns, nav.token())
            assertNotNull(nav.state.value.confirmation)
            assertEquals(AppRoute.OrderExceptions, nav.state.value.activeEntry.route)
        } finally {
            runtime.close()
        }
    }

    @Test fun deviceUtilitiesOpenInEveryModeWithoutGrantingAnyWorkspaceRoute() {
        for (mode in LocalSessionWorkspaceMode.entries) {
            for (area in AppArea.entries) {
                assertTrue(RouteAccessPolicy.presents(mode, AppRoute.ConnectionSettings(area)), "$mode $area")
                assertTrue(RouteAccessPolicy.presents(mode, AppRoute.StationSettings(area)), "$mode $area")
            }
            assertFalse(RouteRegistry.restorable(AppRoute.ConnectionSettings(AppArea.ORDERS)))
            assertFalse(RouteRegistry.restorable(AppRoute.StationSettings(AppArea.ORDERS)))
        }
        assertFalse(RouteAccessPolicy.presents(LocalSessionWorkspaceMode.KITCHEN_ONLY, AppRoute.Catalog))
        assertFalse(RouteRegistry.allows(SecurityRoot.BRANCH_SIGN_IN, AppRoute.StationSettings(AppArea.SIGN_IN)))
    }

    @Test fun anUnsavedDraftSurvivesConnectionSettingsButStillGuardsSignOut() {
        val retired = mutableListOf<Long>()
        val nav = AppNavigator(beforeEntryPause = {}, beforeEntryDeparture = { retired.add(it) })
        nav.replaceRoot(SecurityRoot.BRANCH_WORKSPACE, display(AppArea.CATALOG))
        retired.clear()
        val draft = nav.state.value.activeEntry
        // A draft that cannot outlive its screen is always asked about.
        nav.registerGuard(draft.id, LeaveGuard.DIRTY)
        assertEquals(NavigationResult.CONFIRM_DISCARD,
            nav.navigate(NavigationAction.Push(AppRoute.ConnectionSettings(AppArea.CATALOG)), nav.token()))
        nav.cancelLeave(nav.state.value.confirmation!!.id)
        nav.registerGuard(draft.id, LeaveGuard.DIRTY, survivesPause = true)
        // Only a device utility may open over it without a prompt.
        assertEquals(NavigationResult.CONFIRM_DISCARD, nav.navigate(NavigationAction.Push(AppRoute.QuickAddProduct), nav.token()))
        nav.cancelLeave(nav.state.value.confirmation!!.id)
        assertEquals(NavigationResult.CHANGED,
            nav.navigate(NavigationAction.Push(AppRoute.ConnectionSettings(AppArea.CATALOG)), nav.token()))
        assertTrue(retired.isEmpty())
        // The waiting draft still blocks a silent sign-out from the utility.
        assertEquals(NavigationResult.CONFIRM_DISCARD, nav.navigate(NavigationAction.ExitWorkspace, nav.token()))
        nav.cancelLeave(nav.state.value.confirmation!!.id)
        assertEquals(NavigationResult.CHANGED, nav.navigate(NavigationAction.Back, nav.token()))
        assertEquals(draft, nav.state.value.activeEntry)
        assertEquals(LeaveGuard.DIRTY, nav.state.value.guard)
    }

    @Test fun publicationDoesNotReportAStartBlockBeforeStatusArrives() {
        assertEquals(PublicationStatusState.Idle, publicationStatusState(false, false, false, false))
        assertEquals(PublicationStatusState.Loading, publicationStatusState(false, true, false, true))
        assertEquals(PublicationStatusState.Ready, publicationStatusState(false, true, true, false))
        assertEquals(PublicationStatusState.Blocked, publicationStatusState(true, true, true, false))
        assertEquals(PublicationStatusState.Failed, publicationStatusState(false, true, false, false))
        for (step in CatalogPublicationStep.entries) {
            val owner = WorkflowPresentationOwner(AppRoute.Catalog)
            assertEquals(step, WorkflowPresentationOwner(owner.destination(step)).catalogStep)
        }
    }

    @Test fun publicationNavigationAndLanguageDoNotIssueDirectoryOrSessionReads() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var reads = 0
        var checks = 0
        val directory = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                reads++
                return LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
            }
            override suspend fun stage(intent: LocalCommandIntent) = error("No stage")
            override suspend fun submit(operationId: OperationId) = error("No submit")
            override suspend fun acknowledgeRecorded(operationId: OperationId) = error("No ACK")
            override suspend fun lookup(operationId: OperationId) = error("No lookup")
            override suspend fun pending(cursor: String?) = LocalPendingResult.Available(emptyList())
        }
        val currentDisplay = display(AppArea.CATALOG)
        val session = object : BranchUiSession {
            override val display = currentDisplay
            override val workflows = directory
            override fun isCurrent() = true
            override suspend fun current(): LocalSessionCheckResult {
                checks++
                return LocalSessionCheckResult.Current(display)
            }
            override suspend fun mayRestore(route: AppRoute) = false
            override fun close() = Unit
        }
        val gateway = object : BranchUiGateway {
            override val configured = true
            override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
        }
        val runtime = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
        try {
            runtime.openSignIn(false, runtime.navigator.token())
            runtime.signIn("staff", "test-only".toCharArray(), runtime.navigator.token())
            runCurrent()
            val parent = LocalWorkflowController(runtime, session, runtime.navigator.token(), backgroundScope)
            parent.activate(LocalWorkflow.CATALOG)
            runCurrent()
            assertEquals(1, reads)
            val before = checks
            parent.pauseForBackground()
            runtime.navigate(NavigationAction.Push(AppRoute.DetailedProduct), runtime.navigator.token())
            val child = LocalWorkflowController(runtime, session, runtime.navigator.token(), backgroundScope)
            child.activate(LocalWorkflow.CATALOG, publicationOnly = true, destination = AppRoute.DetailedProduct, catalogParent = parent)
            runtime.changeLanguage(AppLanguage.ARABIC)
            runCurrent()
            child.close()
            runtime.navigate(NavigationAction.Back, runtime.navigator.token())
            parent.activate(LocalWorkflow.CATALOG)
            runCurrent()
            assertEquals(1, reads)
            assertEquals(before, checks)
            parent.close()
        } finally {
            runtime.close()
            Dispatchers.resetMain()
        }
    }
}
