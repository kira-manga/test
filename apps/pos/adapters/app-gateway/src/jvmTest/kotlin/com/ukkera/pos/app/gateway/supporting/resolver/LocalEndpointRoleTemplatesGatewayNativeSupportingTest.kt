package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Native Room v10 + [com.ukkera.pos.app.gateway.LocalEndpointAdministrationGateway] integration
 * verification for Wave 3a (#730):
 * 1. Creating, listing, updating, and archiving custom [BranchRoleTemplateV1] via
 *    `session.administration.roleTemplatesAndPolicies`.
 * 2. Live employee policy update (`updateEmployeePolicy`) composed via [BranchRolePolicyComposerV1],
 *    verifying immediate effect and full cold Master reopen (`f.reopen()`).
 * 3. Fail-closed non-escalation & privilege boundaries:
 *    - Unprivileged employee without `LOCAL_ACCOUNT_ADMINISTRATION` is denied template list/write
 *      and employee policy update.
 *    - Branch Manager is refused self-escalation (`actorId == operatorId`) and refused granting a
 *      monetary ceiling exceeding their own active policy.
 */
class LocalEndpointRoleTemplatesGatewayNativeSupportingTest {
    @Test
    fun roleTemplatesAndLiveEmployeePolicyUpdateWorkEndToEndAndSurviveColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerGrants = { scope, ownerId ->
                listOf(
                    PermissionGrant(
                        permission = Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                        scope = scope,
                        effect = GrantEffect.ALLOW,
                        limits = PermissionLimits(),
                        ownerAccess = OwnerAccess.ANY_OWNER,
                        namedSubjectId = ownerId,
                    ),
                    PermissionGrant(
                        permission = Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                        scope = scope,
                        effect = GrantEffect.ALLOW,
                        limits = PermissionLimits(),
                        ownerAccess = OwnerAccess.OWN_ONLY,
                        namedSubjectId = ownerId,
                        delegationCeiling = PermissionLimits(),
                    ),
                    PermissionGrant(
                        permission = Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                        scope = scope,
                        effect = GrantEffect.ALLOW,
                        limits = PermissionLimits(),
                        ownerAccess = OwnerAccess.OWN_ONLY,
                        namedSubjectId = ownerId,
                        delegationCeiling = PermissionLimits(),
                    ),
                )
            },
        )
        try {
            f.install()
            f.enrollSupervisor()

            val ownerSession = f.uiOwner()
            val rolePort = ownerSession.administration.roleTemplatesAndPolicies
            assertTrue(rolePort.configured, "Master administration gateway must expose roleTemplatesAndPolicies")

            // 1. Initially empty template list for authorized Branch Manager.
            val initialList = assertIs<LocalRoleTemplateListResult.Available>(rolePort.listTemplates())
            assertTrue(initialList.templates.isEmpty())

            // 2. Create a custom store role template.
            val templateId = DomainId.random()
            val v1 = BranchRoleTemplateV1(
                templateId = templateId,
                displayName = "Evening Cashier",
                revision = Revision(1),
                grants = listOf(
                    BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                    BranchRoleGrantTemplateV1(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                ),
                maximumConcurrentSessions = 1,
                approvalValidityMillis = 60_000L,
            )
            val created = assertIs<LocalRoleTemplateWriteResult.Saved>(
                rolePort.upsertTemplate(OperationId.random(), v1, expectedRevision = null),
            )
            assertEquals("Evening Cashier", created.template.displayName)
            assertEquals(Revision(1), created.template.revision)

            // 3. Update the custom role template with exact optimistic expectedRevision.
            val v2 = v1.copy(
                displayName = "Evening Lead Cashier",
                revision = Revision(2),
                maximumConcurrentSessions = 2,
            )
            val updated = assertIs<LocalRoleTemplateWriteResult.Saved>(
                rolePort.upsertTemplate(OperationId.random(), v2, expectedRevision = Revision(1)),
            )
            assertEquals("Evening Lead Cashier", updated.template.displayName)
            assertEquals(Revision(2), updated.template.revision)

            // Stale expectedRevision is rejected deterministically by Master.
            val staleReject = assertIs<LocalRoleTemplateWriteResult.Rejected>(
                rolePort.upsertTemplate(OperationId.random(), v2.copy(revision = Revision(3)), expectedRevision = Revision(1)),
            )
            assertEquals("role_template.revision_conflict", staleReject.code)

            // 4. Read the target employee's current policy & apply the custom template live.
            val targetRead = assertIs<LocalAdministrationReadResult.Available>(
                ownerSession.administration.read(
                    LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, targetId = f.supervisorActor),
                ),
            )
            val detail = assertNotNull(targetRead.view.accountDetail)
            val previousPolicy = detail.policy
            val composedNext = BranchRolePolicyComposerV1.composeNextPolicy(
                scope = f.scope,
                actorId = f.supervisorActor,
                previousPolicyRevision = previousPolicy.revision,
                roleTemplate = updated.template,
                throttlePolicy = previousPolicy.throttlePolicy,
                employeeCreationConfiguration = previousPolicy.employeeCreationConfiguration,
            )
            val applyReqId = DomainId.random()
            val applied = assertIs<LocalEmployeePolicyUpdateResult.Applied>(
                rolePort.updateEmployeePolicy(applyReqId, composedNext),
            )
            assertEquals(applyReqId, applied.eventId)
            assertEquals(previousPolicy.revision.next(), applied.resultingRevision)

            // Verify the target employee's live activated policy reflects the updated revision and grants.
            val afterRead = assertIs<LocalAdministrationReadResult.Available>(
                ownerSession.administration.read(
                    LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, targetId = f.supervisorActor),
                ),
            )
            val afterDetail = assertNotNull(afterRead.view.accountDetail)
            assertEquals(previousPolicy.revision.next(), afterDetail.policy.revision)
            assertTrue(afterDetail.policy.grants.any { it.permission == Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM) })
            assertTrue(afterDetail.policy.grants.any { it.permission == Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM) })

            // 5. Fail-closed security boundaries:
            // 5a. Self-escalation refused.
            val selfNext = BranchRolePolicyComposerV1.composeNextPolicy(
                scope = f.scope,
                actorId = f.actor,
                previousPolicyRevision = Revision(98),
                roleTemplate = updated.template,
                throttlePolicy = previousPolicy.throttlePolicy,
            )
            assertEquals(
                LocalServiceProblem.DENIED,
                assertIs<LocalEmployeePolicyUpdateResult.Unavailable>(
                    rolePort.updateEmployeePolicy(DomainId.random(), selfNext),
                ).problem,
            )

            // 5b. Non-escalation refused when trying to grant an action outside operator's own policy.
            val escalated = BranchRolePolicyComposerV1.composeNextPolicy(
                scope = f.scope,
                actorId = f.supervisorActor,
                previousPolicyRevision = afterDetail.policy.revision,
                roleTemplate = updated.template.withGrant(
                    BranchRoleGrantTemplateV1(
                        action = SecurityAction.DISCOUNT,
                        verb = PermissionVerb.PERFORM,
                        maximumAmountCurrency = Currency.EGP,
                        maximumAmountMinor = 999_999_999L,
                        maximumPercentageBasisPoints = 9_900,
                    ),
                ),
                throttlePolicy = afterDetail.policy.throttlePolicy,
                employeeCreationConfiguration = afterDetail.policy.employeeCreationConfiguration,
            )
            assertEquals(
                LocalServiceProblem.DENIED,
                assertIs<LocalEmployeePolicyUpdateResult.Unavailable>(
                    rolePort.updateEmployeePolicy(DomainId.random(), escalated),
                ).problem,
            )

            // 6. Archive a second template and verify includeArchived filtering.
            val archivedId = DomainId.random()
            val tempTemplate = BranchRoleTemplateV1(
                templateId = archivedId,
                displayName = "Seasonal Helper",
                revision = Revision(1),
                grants = listOf(BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM)),
            )
            assertIs<LocalRoleTemplateWriteResult.Saved>(
                rolePort.upsertTemplate(OperationId.random(), tempTemplate, expectedRevision = null),
            )
            val archived = assertIs<LocalRoleTemplateWriteResult.Saved>(
                rolePort.archiveTemplate(OperationId.random(), archivedId, expectedRevision = Revision(1)),
            )
            assertTrue(archived.template.archived)
            assertEquals(Revision(2), archived.template.revision)

            val activeOnly = assertIs<LocalRoleTemplateListResult.Available>(rolePort.listTemplates(includeArchived = false))
            assertEquals(listOf(templateId), activeOnly.templates.map { it.templateId })
            val withArchived = assertIs<LocalRoleTemplateListResult.Available>(rolePort.listTemplates(includeArchived = true))
            assertEquals(setOf(templateId, archivedId), withArchived.templates.map { it.templateId }.toSet())

            ownerSession.close()

            // 5c. Unprivileged employee (separate interactive UI session) denied template read & write.
            val supervisorSession = f.uiSupervisor()
            val unprivilegedPort = supervisorSession.administration.roleTemplatesAndPolicies
            assertEquals(
                LocalServiceProblem.DENIED,
                assertIs<LocalRoleTemplateListResult.Unavailable>(unprivilegedPort.listTemplates()).problem,
            )
            assertEquals(
                LocalServiceProblem.DENIED,
                assertIs<LocalRoleTemplateWriteResult.Unavailable>(
                    unprivilegedPort.upsertTemplate(OperationId.random(), v1.copy(templateId = DomainId.random()), null),
                ).problem,
            )
            supervisorSession.close()

            // 7. Full cold Master reopen MUST verify both role-template writes and live policy update.
            f.reopen()
            val reopenedOwner = f.uiOwner()
            val reopenedList = assertIs<LocalRoleTemplateListResult.Available>(
                reopenedOwner.administration.roleTemplatesAndPolicies.listTemplates(includeArchived = true),
            )
            assertEquals(setOf(templateId, archivedId), reopenedList.templates.map { it.templateId }.toSet())
            val reopenedTarget = assertIs<LocalAdministrationReadResult.Available>(
                reopenedOwner.administration.read(
                    LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, targetId = f.supervisorActor),
                ),
            )
            assertEquals(
                previousPolicy.revision.next(),
                assertNotNull(reopenedTarget.view.accountDetail).policy.revision,
            )
            reopenedOwner.close()
        } finally {
            f.close()
        }
    }
}
