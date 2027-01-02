package com.ukkera.pos.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Rule

/**
 * Supporting (self-authored) check: Back on something opened inside an area root returns to the
 * list. It must not leave the workspace, which at an area root would end the employee's session.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceDetailBackUiTest {
    @get:Rule val compose = createComposeRule()
    private var runtime: UkkeraRuntime? = null
    private var exits = 0
    private val hostBack = DirectNavigationEventInput()
    private val host = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher(onBackCompletedFallback = { exits++ })
            .also { it.addInput(hostBack) }
    }

    private val company = DomainId("76000000-0000-4000-8000-000000000002")
    private val branch = DomainId("76000000-0000-4000-8000-000000000003")
    private val scope = BranchScope(DomainId("76000000-0000-4000-8000-000000000001"), company, branch)
    private val manager = DomainId("76000000-0000-4000-8000-000000000010")
    private val employee = DomainId("76000000-0000-4000-8000-000000000020")
    private val item = DomainId("76000000-0000-4000-8000-000000000030")

    @After fun closeRuntime() {
        runtime?.let { value -> compose.runOnUiThread { value.close() } }
    }

    @Test fun everyBackFromAnOpenEmployeeReturnsToTheEmployeeList() {
        open(AppArea.PEOPLE, AppRoute.People)
        val list = "cashier.one"
        openEmployee(list)
        // The host's own Back (Android, iOS, or an Escape no focused control consumed).
        compose.runOnIdle { hostBack.backCompleted() }
        backAtEmployeeList(list)

        openEmployee(list)
        compose.onNodeWithTag("header-back").performClick()
        backAtEmployeeList(list)
    }

    @Test fun backFromASelectedRecordReturnsToTheRecords() {
        open(AppArea.STOCK, AppRoute.Stock)
        val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasText("Synthetic flour"))
        compose.onAllNodesWithText("Synthetic flour").onFirst().performClick()
        compose.waitUntil(5_000) { tagShown("header-back") }
        press(Key.Escape)
        compose.waitUntil(5_000) { !tagShown("header-back") }
        assertStillWorking(AppRoute.Stock)
    }

    private fun openEmployee(login: String) {
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(login))
        compose.onAllNodesWithText(login).onFirst().performClick()
        compose.waitUntil(5_000) { tagShown("header-back") }
        compose.onNodeWithTag("header-back").assertIsDisplayed()
    }

    private fun backAtEmployeeList(login: String) {
        compose.waitUntil(5_000) { !tagShown("header-back") && shown(login) }
        assertStillWorking(AppRoute.People)
    }

    private fun assertStillWorking(route: AppRoute) = compose.runOnIdle {
        val state = runtime!!.navigator.state.value
        assertEquals(SecurityRoot.BRANCH_WORKSPACE, state.root)
        assertEquals(route, state.activeEntry.route)
        assertEquals(0, exits)
    }

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun tagShown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun press(key: Key) = compose.onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(key) }

    private fun open(area: AppArea, route: AppRoute) {
        val session = object : BranchUiSession {
            override val administration: LocalAdministrationUiGateway = Directory()
            override val workflows: LocalWorkflowGateway = Records()
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val display = SessionDisplayContext(manager, company, branch, "Branch Manager", "Test Co", "Main Branch", setOf(area))
            override fun isCurrent() = true
            override suspend fun current(): LocalSessionCheckResult = awaitCancellation()
            override suspend fun mayRestore(route: AppRoute) = false
            override fun close() = Unit
        }
        val app = UkkeraRuntime(AppDependencies(
            platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            branchGateway = object : BranchUiGateway {
                override val configured = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(session)
            },
        )).also { runtime = it }
        compose.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides host) {
                UkkeraApp(app, onExitRequest = { exits++ })
            }
        }
        compose.runOnIdle {
            app.openSignIn(false, app.navigator.token())
            CoroutineScope(Dispatchers.Unconfined).launch {
                app.signIn("manager", "synthetic".toCharArray(), app.navigator.token())
            }
        }
        compose.waitUntil(5_000) { app.navigator.state.value.isWorkspace }
        assertStillWorking(route)
    }

    private inner class Directory : LocalAdministrationUiGateway {
        override val configured = true
        private val summary = LocalAccountSummary(
            actorId = employee, login = LocalLoginIdentifier("cashier.one"), enabled = true, credentialPresent = true,
            accountRevision = Revision(1), credentialRevision = Revision(1), policyRevision = Revision(1),
            configurationRevision = Revision(1), activeSessionCount = 0,
        )

        override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult =
            LocalAdministrationReadResult.Available(LocalAdministrationView(
                scope = scope, directory = query.directory, snapshot = PayloadDigest("2".repeat(64)),
                accounts = listOf(summary), devices = emptyList(),
                accountDetail = if (query.targetId != employee) null else LocalAccountAdministrationDetail(
                    account = summary,
                    policy = ActivatedLocalPolicy(scope, employee, Revision(1), emptyList(), LocalSessionPolicy(1), ThrottlePolicy(), null),
                    tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), sessions = emptyList(),
                ),
                next = null,
            ))
        override suspend fun pending() = LocalAdministrationPendingResult.Available(null)
        override suspend fun prepare(command: LocalAdministrationCommand) = error("Back must not prepare a change")
        override suspend fun submit(requestId: DomainId, newPassword: CharArray?) = error("Back must not submit a change")
        override suspend fun lookup(requestId: DomainId) = error("unused")
        override suspend fun cancel(requestId: DomainId) = error("Back must not cancel a change")
        override suspend fun acknowledge(requestId: DomainId) = error("unused")
    }

    private inner class Records : LocalWorkflowGateway {
        override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = LocalReadResult.Available(LocalWorkflowPage(
            workflow = query.workflow,
            records = listOf(LocalRecord(LocalRecordReference(LocalRecordKind.SKU, item, Revision(1)), LocalText("Synthetic flour", "دقيق تجريبي"))),
            forms = emptyList(),
        ))
        override suspend fun stage(intent: LocalCommandIntent): LocalStageResult = error("Back must not save a request")
        override suspend fun submit(operationId: OperationId): LocalOperationResult = error("Back must not send a request")
        override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult = error("unused")
        override suspend fun lookup(operationId: OperationId): LocalOperationResult = error("unused")
        override suspend fun pending(cursor: String?): LocalPendingResult = LocalPendingResult.Available(emptyList())
    }
}
