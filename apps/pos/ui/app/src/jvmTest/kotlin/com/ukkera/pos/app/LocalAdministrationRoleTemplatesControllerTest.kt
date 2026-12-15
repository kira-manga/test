package com.ukkera.pos.app

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.koin.core.parameter.parametersOf

/**
 * Controller tests for Wave 3a (#730) Branch-Manager role templates & live employee policy editor:
 * - Loads role templates on activation, creates/archives templates, and refreshes the list.
 * - Composes and applies a role template live to a selected employee while preserving
 *   throttlePolicy & employeeCreationConfiguration, then refreshes the employee detail.
 * - Refuses self-escalation (`targetActorId == operatorId`) without invoking the gateway.
 * - Preserves directory view on non-escalation refusal (`DENIED` from `updateEmployeePolicy`),
 *   clears templates on directory `DENIED`, and clears templates on attachment retirement.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LocalAdministrationRoleTemplatesControllerTest {
    private val orgId = DomainId("76000000-0000-4000-8000-000000000001")
    private val companyId = DomainId("76000000-0000-4000-8000-000000000002")
    private val branchId = DomainId("76000000-0000-4000-8000-000000000003")
    private val scope = BranchScope(orgId, companyId, branchId)
    private val operatorId = DomainId("76000000-0000-4000-8000-000000000010")
    private val targetId = DomainId("76000000-0000-4000-8000-000000000020")
    private val snapshotDigest = PayloadDigest("2".repeat(64))

    @Test
    fun createArchiveAndApplyRoleTemplateLiveUpdatesSelectedEmployee() = runTest {
        val rolePort = FakeRoleTemplatesPort()
        val adminGateway = FakeAdminGateway(scope, targetId, snapshotDigest, rolePort)
        withController(adminGateway) { runtime, controller ->
            fun currentToken(): NavigationToken = runtime.navigator.token()
            assertTrue(controller.roleTemplatesConfigured)
            assertTrue(controller.state.value.roleTemplates.loaded)
            assertEquals(1, controller.state.value.roleTemplates.templates.size)

            // Save a new template.
            val newId = DomainId.random()
            val customTemplate = BranchRoleTemplateV1(
                templateId = newId,
                displayName = "Floor Cashier",
                revision = Revision(1),
                grants = listOf(
                    BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                    BranchRoleGrantTemplateV1(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                ),
                maximumConcurrentSessions = 2,
            )
            controller.saveRoleTemplate(currentToken(), customTemplate, expectedRevision = null)
            runCurrent()
            assertEquals(newId, controller.state.value.roleTemplates.lastSavedTemplateId)
            assertEquals(2, controller.state.value.roleTemplates.templates.size)

            // Open target employee and apply the new template live.
            controller.changeTarget(targetId.value, currentToken())
            controller.selectExactTarget(currentToken())
            runCurrent()
            val displayed = assertNotNull(controller.state.value.view)
            assertNotNull(displayed.accountDetail)
            val beforeRev = displayed.accountDetail!!.policy.revision

            controller.applyRoleTemplateToSelectedEmployee(
                token = currentToken(),
                displayed = displayed,
                template = customTemplate,
                revokedPermissions = setOf(Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM)),
            )
            runCurrent()
            val lastUpdated = assertNotNull(rolePort.lastUpdatedPolicy)
            assertEquals(targetId, lastUpdated.actorId)
            assertEquals(beforeRev.next(), lastUpdated.revision)
            assertEquals(
                listOf(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM)),
                lastUpdated.grants.map { it.permission },
            )
            assertEquals(beforeRev.next(), controller.state.value.roleTemplates.lastPolicyUpdateRevision)
            assertEquals(beforeRev.next(), controller.state.value.view?.accountDetail?.policy?.revision)

            // Archive the template and confirm it leaves the active list.
            controller.archiveRoleTemplate(currentToken(), newId, Revision(1))
            runCurrent()
            assertFalse(controller.state.value.roleTemplates.templates.any { it.templateId == newId })

            // Non-escalation refusal surfaces DENIED without nuking the selected employee view.
            rolePort.updateProblem = LocalServiceProblem.DENIED
            val currentView = assertNotNull(controller.state.value.view)
            controller.applyRoleTemplateToSelectedEmployee(
                token = currentToken(),
                displayed = currentView,
                template = rolePort.templates.first(),
            )
            runCurrent()
            assertEquals(LocalServiceProblem.DENIED, controller.state.value.roleTemplates.problem)
            assertNotNull(controller.state.value.view)

            // Revoked LOCAL_ACCOUNT_ADMINISTRATION on template operations MUST immediately wipe view & cached templates.
            rolePort.listProblem = LocalServiceProblem.DENIED
            controller.refreshRoleTemplates(currentToken(), includeArchived = false)
            runCurrent()
            assertNull(controller.state.value.view)
            assertFalse(controller.state.value.roleTemplates.loaded)
            assertTrue(controller.state.value.roleTemplates.templates.isEmpty())
            assertEquals(LocalServiceProblem.DENIED, controller.state.value.roleTemplates.problem)

            // Attachment retirement clears loaded template presentation.
            val retired = assertNotNull(controller.retireForAttachment())
            assertFalse(retired.roleTemplates.loaded)
            assertTrue(retired.roleTemplates.templates.isEmpty())
        }
    }

    @Test
    fun selfEscalationIsIgnoredAndDirectoryDenialClearsRoleTemplates() = runTest {
        val rolePort = FakeRoleTemplatesPort()
        val adminGateway = FakeAdminGateway(scope, operatorId, snapshotDigest, rolePort)
        withController(adminGateway) { runtime, controller ->
            val token = runtime.navigator.token()
            controller.changeTarget(operatorId.value, token)
            controller.selectExactTarget(token)
            runCurrent()
            val selfView = assertNotNull(controller.state.value.view)
            controller.applyRoleTemplateToSelectedEmployee(token, selfView, rolePort.templates.first())
            runCurrent()
            assertNull(rolePort.lastUpdatedPolicy, "Self-escalation must never invoke updateEmployeePolicy")

            // Directory DENIED clears role templates presentation.
            adminGateway.readDenied = true
            controller.refresh(token)
            runCurrent()
            assertTrue(controller.state.value.roleTemplates.templates.isEmpty())
            assertEquals(LocalServiceProblem.DENIED, controller.state.value.roleTemplates.problem)
        }
    }

    private suspend fun TestScope.withController(
        gateway: LocalAdministrationUiGateway,
        block: suspend TestScope.(UkkeraRuntime, LocalAdministrationController) -> Unit,
    ) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val session = object : BranchUiSession {
            private var active = true
            override val administration: LocalAdministrationUiGateway = gateway
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val display = SessionDisplayContext(
                operatorId, companyId, branchId, "Branch Manager", "Test Co", "Main Branch",
                setOf(AppArea.PEOPLE, AppArea.CASHIER),
            )
            override fun isCurrent() = active
            override suspend fun current(): LocalSessionCheckResult =
                if (active) LocalSessionCheckResult.Current(display)
                else LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED)
            override suspend fun mayRestore(route: AppRoute) = false
            override fun close() { active = false }
        }
        val runtime = UkkeraRuntime(
            AppDependencies(
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                        SignInResult.Authenticated(session)
                },
            ),
        )
        try {
            runtime.openSignIn(false, runtime.navigator.token())
            runtime.signIn("manager", "synthetic".toCharArray(), runtime.navigator.token())
            runCurrent()
            val token = runtime.navigator.token()
            val root = runtime.rootScope
            val entryId = runtime.navigator.state.value.activeEntry.id
            val provider = ViewModelProvider.create(
                root.viewModelStore,
                factory = viewModelFactory { initializer { root.koinScope.get<EntryViewModel> { parametersOf(entryId) } } },
            )
            val entry = provider["entry-$entryId", EntryViewModel::class]
            val controller = assertNotNull(entry.localAdministration(runtime, token))
            controller.activate(LocalAdministrationDirectory.ACCOUNTS)
            runCurrent()
            block(runtime, controller)
        } finally {
            runtime.close()
            Dispatchers.resetMain()
        }
    }

    private class FakeRoleTemplatesPort : LocalRoleTemplatesAndPoliciesUiGateway {
        override val configured: Boolean = true
        val templates = mutableListOf(
            BranchRoleTemplateV1(
                templateId = DomainId("76000000-0000-4000-8000-000000000100"),
                displayName = "Starter Cashier",
                revision = Revision(1),
                grants = listOf(BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM)),
            ),
        )
        var lastUpdatedPolicy: ActivatedLocalPolicy? = null
        var listProblem: LocalServiceProblem? = null
        var updateProblem: LocalServiceProblem? = null
        var onPolicyApplied: ((ActivatedLocalPolicy) -> Unit)? = null

        override suspend fun listTemplates(includeArchived: Boolean, after: DomainId?, limit: Int): LocalRoleTemplateListResult {
            listProblem?.let { return LocalRoleTemplateListResult.Unavailable(it) }
            return LocalRoleTemplateListResult.Available(templates.filter { includeArchived || !it.archived })
        }

        override suspend fun upsertTemplate(
            operationId: OperationId,
            template: BranchRoleTemplateV1,
            expectedRevision: Revision?,
        ): LocalRoleTemplateWriteResult {
            templates.removeAll { it.templateId == template.templateId }
            templates += template
            return LocalRoleTemplateWriteResult.Saved(template)
        }

        override suspend fun archiveTemplate(
            operationId: OperationId,
            templateId: DomainId,
            expectedRevision: Revision,
        ): LocalRoleTemplateWriteResult {
            val idx = templates.indexOfFirst { it.templateId == templateId }
            if (idx < 0) return LocalRoleTemplateWriteResult.Rejected("role_template.revision_conflict")
            val archived = templates[idx].copy(revision = expectedRevision.next(), archived = true)
            templates[idx] = archived
            return LocalRoleTemplateWriteResult.Saved(archived)
        }

        override suspend fun updateEmployeePolicy(
            requestId: DomainId,
            nextPolicy: ActivatedLocalPolicy,
        ): LocalEmployeePolicyUpdateResult {
            updateProblem?.let { return LocalEmployeePolicyUpdateResult.Unavailable(it) }
            lastUpdatedPolicy = nextPolicy
            onPolicyApplied?.invoke(nextPolicy)
            return LocalEmployeePolicyUpdateResult.Applied(requestId, nextPolicy.revision)
        }
    }

    private class FakeAdminGateway(
        private val scope: BranchScope,
        private val employeeId: DomainId,
        private val digest: PayloadDigest,
        override val roleTemplatesAndPolicies: FakeRoleTemplatesPort,
    ) : LocalAdministrationUiGateway {
        override val configured: Boolean = true
        var readDenied: Boolean = false
        private var currentPolicy = ActivatedLocalPolicy(
            scope = scope,
            actorId = employeeId,
            revision = Revision(1),
            grants = emptyList(),
            sessionPolicy = LocalSessionPolicy(1),
            throttlePolicy = ThrottlePolicy(),
            approvalPolicy = null,
        )

        init {
            roleTemplatesAndPolicies.onPolicyApplied = { next -> currentPolicy = next }
        }

        override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult {
            if (readDenied) return LocalAdministrationReadResult.Denied
            val summary = LocalAccountSummary(
                actorId = employeeId,
                login = LocalLoginIdentifier("cashier.one"),
                enabled = true,
                credentialPresent = true,
                accountRevision = Revision(1),
                credentialRevision = Revision(1),
                policyRevision = currentPolicy.revision,
                configurationRevision = Revision(1),
                activeSessionCount = 0,
            )
            val detail = if (query.targetId == employeeId) {
                LocalAccountAdministrationDetail(
                    account = summary,
                    policy = currentPolicy,
                    tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                    sessions = emptyList(),
                )
            } else null
            return LocalAdministrationReadResult.Available(
                LocalAdministrationView(
                    scope = scope,
                    directory = query.directory,
                    snapshot = digest,
                    accounts = listOf(summary),
                    devices = emptyList(),
                    accountDetail = detail,
                    next = null,
                ),
            )
        }

        override suspend fun pending(): LocalAdministrationPendingResult = LocalAdministrationPendingResult.Available(null)
        override suspend fun prepare(command: LocalAdministrationCommand) = LocalAdministrationResult.NotPrepared(LocalServiceProblem.DENIED)
        override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult {
            newPassword?.fill('\u0000')
            return LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        }
        override suspend fun lookup(requestId: DomainId) = LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        override suspend fun cancel(requestId: DomainId) = LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        override suspend fun acknowledge(requestId: DomainId): Boolean = false
    }
}
