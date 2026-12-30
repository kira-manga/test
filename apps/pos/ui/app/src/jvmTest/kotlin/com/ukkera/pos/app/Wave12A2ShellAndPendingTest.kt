package com.ukkera.pos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.LiveUnavailableScreen
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave12A2ShellAndPendingTest {
    @get:Rule val compose = createComposeRule()
    private var runtime: UkkeraRuntime? = null

    @After fun tearDown() {
        runtime?.let { app -> compose.runOnUiThread { app.close() } }
    }

    @Test
    fun setupClosureIsNotRestorableAndVisibleChromeAreasConsolidateToNine() {
        assertFalse(RouteRegistry.restorable(AppRoute.SetupClosure))

        val allTen = RouteRegistry.areas(SecurityRoot.BRANCH_WORKSPACE)
        val chrome = visibleChromeAreas(allTen)
        assertEquals(9, chrome.size, "Owner chrome should consolidate PEOPLE + DEVICES into 9 primary areas")
        assertTrue(AppArea.PEOPLE in chrome)
        assertFalse(AppArea.DEVICES in chrome)

        val devicesOnly = visibleChromeAreas(listOf(AppArea.CASHIER, AppArea.DEVICES))
        assertEquals(listOf(AppArea.CASHIER, AppArea.DEVICES), devicesOnly)
    }

    @Test
    fun selectPrimaryAreaResetsStaleSetupClosureWhileRespectingDirtyGuard() {
        val app = UkkeraRuntime(AppDependencies(platform = PlatformCapabilities(PlatformFamily.DESKTOP))).also { runtime = it }
        app.navigator.replaceRoot(
            SecurityRoot.BRANCH_WORKSPACE,
            TrainingWorkspace.display(company = false).copy(allowedAreas = setOf(AppArea.CASHIER, AppArea.SETUP)),
        )
        app.selectPrimaryArea(AppArea.SETUP, app.navigator.token())
        app.navigate(NavigationAction.Push(AppRoute.SetupClosure), app.navigator.token())
        assertEquals(AppRoute.SetupClosure, app.navigator.state.value.activeEntry.route)

        // Switch away to Cashier, then click Settings primary tab -> must land cleanly on Setup root, not SetupClosure.
        app.selectPrimaryArea(AppArea.CASHIER, app.navigator.token())
        assertEquals(AppRoute.Cashier, app.navigator.state.value.activeEntry.route)
        app.selectPrimaryArea(AppArea.SETUP, app.navigator.token())
        assertEquals(AppRoute.Setup, app.navigator.state.value.activeEntry.route)

        // Dirty guard on active screen must still prompt before leaving.
        app.navigator.registerGuard(app.navigator.state.value.activeEntry.id, LeaveGuard.DIRTY)
        app.selectPrimaryArea(AppArea.CASHIER, app.navigator.token())
        assertNotNull(app.navigator.state.value.confirmation)
        assertEquals(AppArea.SETUP, app.navigator.state.value.selectedArea)
    }

    @Test
    fun globalPendingCoordinatorAggregatesQueuesAndResolvesInOneClick() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val stagedOp = OperationId.random()
            val recordedOp = OperationId.random()
            val adminReq = DomainId.random()
            val wfPending = mutableListOf(
                LocalPendingOperation(
                    operationId = stagedOp,
                    action = LocalAction.STOCK_OPENING,
                    label = LocalText("Opening stock", "مخزون افتتاحي"),
                    submitAllowed = true,
                    phase = LocalPendingPhase.STAGED,
                ),
                LocalPendingOperation(
                    operationId = recordedOp,
                    action = LocalAction.WAREHOUSE_CONFIGURE,
                    label = LocalText("Warehouse update", "تحديث المخزن"),
                    submitAllowed = false,
                    phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED,
                    recordedDecision = LocalRecordedDecision.APPLIED,
                ),
            )
            var adminPending: LocalAdministrationPending? = LocalAdministrationPending(
                command = LocalAdministrationCommand(adminReq, LocalAdministrationAction.DISABLE_ACCOUNT, DomainId.random(), Revision(1)),
                phase = LocalAdministrationPhase.APPLIED,
                cancellationRequested = false,
                receipt = null,
            )

            val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
                override suspend fun pending(cursor: String?) = LocalPendingResult.Available(wfPending.toList())
                override suspend fun submit(operationId: OperationId): LocalOperationResult {
                    return LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("Saved", "تم"))
                }
                override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                    wfPending.removeAll { it.operationId == operationId }
                    return LocalAcknowledgementResult.Acknowledged(operationId)
                }
            }
            val admin = object : LocalAdministrationUiGateway {
                override val configured = true
                override suspend fun read(query: LocalAdministrationQuery) = LocalAdministrationReadResult.Unavailable
                override suspend fun pending() = LocalAdministrationPendingResult.Available(adminPending)
                override suspend fun prepare(command: LocalAdministrationCommand) = LocalAdministrationResult.NotPrepared(LocalServiceProblem.NOT_IMPLEMENTED)
                override suspend fun submit(requestId: DomainId, newPassword: CharArray?) = LocalAdministrationResult.Unresolved(requestId)
                override suspend fun lookup(requestId: DomainId) = LocalAdministrationResult.Unresolved(requestId)
                override suspend fun cancel(requestId: DomainId) = LocalAdministrationResult.Unresolved(requestId)
                override suspend fun acknowledge(requestId: DomainId): Boolean {
                    if (adminPending?.command?.requestId == requestId) {
                        adminPending = null
                        return true
                    }
                    return false
                }
            }
            val display = TrainingWorkspace.display(company = false).copy(
                allowedAreas = setOf(AppArea.CASHIER, AppArea.STOCK, AppArea.SETUP, AppArea.PEOPLE),
            )
            val session = object : BranchUiSession {
                override val display = display
                override val workflows = workflows
                override val administration = admin
                override fun isCurrent() = true
                override suspend fun mayRestore(route: AppRoute) = true
                override fun close() = Unit
            }
            val gateway = object : BranchUiGateway {
                override val configured = true
                override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
            }
            val app = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            try {
                app.openSignIn(company = false, app.navigator.token())
                app.signIn("owner", "test-pass".toCharArray(), app.navigator.token())
                app.notifyPendingChanged()
                runCurrent()

                val initial = app.globalPending.value
                assertEquals(3, initial.totalCount)
                assertEquals(1, initial.stagedCount)
                assertEquals(2, initial.recordedCount)

                // 1-click submit & clear STAGED Queue 1 op
                app.globalPendingCoordinator.submitAndClearWorkflowOp(stagedOp)
                runCurrent()
                assertEquals(2, app.globalPending.value.totalCount)

                // 1-click confirm & clear RECORDED Queue 1 op
                app.globalPendingCoordinator.confirmAndClearWorkflowOp(recordedOp)
                runCurrent()
                assertEquals(1, app.globalPending.value.totalCount)

                // 1-click confirm & clear terminal Queue 2 admin op
                app.globalPendingCoordinator.confirmAndClearAdminOp(adminReq)
                runCurrent()
                assertEquals(0, app.globalPending.value.totalCount)

                // Sign-out immediately clears globalPending
                app.signOut()
                assertFalse(app.globalPending.value.hasPending)
            } finally {
                app.close()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun postSignOutWithLocalSetupHostReturnsToBranchSignInWithBackToStationOptions() {
        var exitCalls = 0
        val session = object : BranchUiSession {
            override val display = TrainingWorkspace.display(company = false)
            override fun isCurrent() = true
            override suspend fun mayRestore(route: AppRoute) = false
            override fun close() = Unit
        }
        val gateway = object : BranchUiGateway {
            override val configured = true
            override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
        }
        val app = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            .also { runtime = it }
        compose.setContent {
            Box(Modifier.size(1200.dp, 800.dp)) {
                UkkeraApp(
                    runtime = app,
                    onExitRequest = { exitCalls++ },
                    onLocalSetupRequest = {},
                )
            }
        }
        compose.waitForIdle()
        assertEquals(SecurityRoot.BRANCH_SIGN_IN, app.navigator.state.value.root)
        compose.onNodeWithTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT).performTextInput("owner")
        compose.onNodeWithTag(PosTestTags.SIGN_IN_PASSWORD_INPUT).performTextInput("synthetic-pw")
        compose.onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).performClick()
        compose.waitForIdle()
        assertEquals(SecurityRoot.BRANCH_WORKSPACE, app.navigator.state.value.root)

        // Lock / Sign out must land directly on BranchSignIn (not WelcomeScreen) with working Back controls!
        compose.onNodeWithTag("nav-sign-out").performClick()
        compose.waitForIdle()
        assertEquals(SecurityRoot.BRANCH_SIGN_IN, app.navigator.state.value.root)
        // Top-bar header-back on SignInScreen must invoke onExitRequest instead of bouncing back to SignIn.
        compose.onNodeWithTag("header-back").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, exitCalls)
        // In-card Back to station options button must also invoke onExitRequest.
        compose.onNodeWithTag("sign-in-back-to-station").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(2, exitCalls)
    }

    @Test
    fun signInPreservesPasswordOnRetryLaterAndShowsDeviceMoveContextually() {
        var nextFailure = SignInFailure.RETRY_LATER
        val gateway = object : BranchUiGateway {
            override val configured = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Rejected(nextFailure)
            }
        }
        val app = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            .also { runtime = it }
        app.openSignIn(company = false, app.navigator.token())
        compose.setContent { UkkeraApp(app) }

        compose.onNodeWithTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT).performTextInput("owner")
        compose.onNodeWithTag(PosTestTags.SIGN_IN_PASSWORD_INPUT).performTextInput("my-secret")
        compose.onNodeWithTag("sign-in-password-toggle").assertIsDisplayed().performClick()
        compose.onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).performClick()
        compose.waitForIdle()
        // Password preserved after RETRY_LATER -> Submit button remains enabled immediately!
        compose.onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).assertIsEnabled()

        // Non-retryable DEVICE_MOVE_REQUIRED clears password and both the error notice and checkbox use aligned phrasing
        nextFailure = SignInFailure.DEVICE_MOVE_REQUIRED
        compose.onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).assertIsNotEnabled()
        compose.onAllNodesWithText("Replace this account’s other sessions", substring = true).assertCountEquals(2)
        val checkboxRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        compose.onNode(checkboxRole and hasText("Replace this account’s other sessions", substring = true)).assertIsDisplayed()
    }

    @Test
    fun liveUnavailableScreenDoesNotMentionTrainingMode() {
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
            ) {
                PosTheme {
                    LiveUnavailableScreen(AppArea.CATALOG)
                }
            }
        }
        compose.onNodeWithText("training mode", substring = true, ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithText("Unavailable").assertIsDisplayed()
    }
}
