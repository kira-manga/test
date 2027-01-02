package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Wave20CashCustodianReconcileTest {

    private val orgId = DomainId("81000000-0000-4000-8000-000000000001")
    private val companyId = DomainId("81000000-0000-4000-8000-000000000002")
    private val branchId = DomainId("81000000-0000-4000-8000-000000000003")
    private val scope = BranchScope(orgId, companyId, branchId)
    private val ownerId = DomainId("81000000-0000-4000-8000-000000000010")
    private val cashierId = DomainId("81000000-0000-4000-8000-000000000020")
    private val disabledCashierId = DomainId("81000000-0000-4000-8000-000000000030")
    private val catalogViewerId = DomainId("81000000-0000-4000-8000-000000000040")

    @Test
    fun reconcileMissingBranchCashCustodiansRecoversUnprovisionedCashierIdempotently(): Unit = runBlocking {
        // Simulate cold restart: in-memory PendingCashCustodianQueue is completely empty!
        PendingCashCustodianQueue.clear(companyId, branchId)

        val configuredCustodians = linkedSetOf(ownerId)
        val stagedActions = mutableListOf<Pair<LocalAction, DomainId?>>()
        val pendingOps = linkedMapOf<OperationId, LocalCommandIntent>()

        val workflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                val forms = listOf(
                    LocalActionForm(LocalAction.CUSTODIAN_CONFIGURE, 1, LocalText("Custodian", "عهدة"), emptyList()),
                    LocalActionForm(LocalAction.DRAWER_CONFIGURE, 1, LocalText("Drawer", "درج"), emptyList()),
                )
                val records = if (query.search == "custodians") {
                    configuredCustodians.map { id ->
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.CUSTODIAN, id, Revision(0)),
                            title = LocalText("Cash handler", "أمين عهدة نقدية"),
                            status = LocalText("Enabled", "مفعّل"),
                            selectable = false,
                        )
                    }
                } else {
                    listOf(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.CUSTODIAN, ownerId, Revision(0)),
                            title = LocalText("Cash shift", "الوردية النقدية"),
                        ),
                    )
                }
                return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CASH, records, forms))
            }

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                pendingOps[intent.operationId] = intent
                val target = (intent.values.firstOrNull { it.field == LocalField.CUSTODIAN_ID }?.value as? LocalScalarValue.Identifier)?.value
                stagedActions += intent.action to target
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult {
                val intent = pendingOps[operationId]
                    ?: return LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
                if (intent.action == LocalAction.CUSTODIAN_CONFIGURE) {
                    val target = (intent.values.firstOrNull { it.field == LocalField.CUSTODIAN_ID }?.value as? LocalScalarValue.Identifier)?.value
                    if (target != null) configuredCustodians += target
                }
                return LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Applied", "تم التطبيق"),
                )
            }

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                pendingOps.remove(operationId)
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }

            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(
                    pendingOps.values.map {
                        LocalPendingOperation(it.operationId, it.action, LocalText(it.action.name, it.action.name))
                    },
                )
        }

        val summaries = listOf(
            summary(ownerId, "owner.main", enabled = true),
            summary(cashierId, "cashier.missed", enabled = true),
            summary(disabledCashierId, "cashier.disabled", enabled = false),
            summary(catalogViewerId, "viewer.only", enabled = true),
        )
        val grantsByActor = mapOf(
            ownerId to listOf(
                PermissionGrant(Permission(SecurityAction.CASH_CONFIGURE, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
                PermissionGrant(Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
            ),
            cashierId to listOf(
                PermissionGrant(Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
            ),
            disabledCashierId to listOf(
                PermissionGrant(Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
            ),
            catalogViewerId to listOf(
                PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW),
            ),
        )
        val admin = FakeAdminGateway(scope, summaries, grantsByActor)

        // First sweep: recovers ONLY enabled cashier.missed (not owner, not disabled, not catalog viewer)
        val firstCount = reconcileMissingBranchCashCustodians(
            administration = admin,
            workflows = workflows,
            companyId = companyId,
            branchId = branchId,
        )
        assertEquals(1, firstCount)
        assertEquals<List<Pair<LocalAction, DomainId?>>>(
            listOf(LocalAction.CUSTODIAN_CONFIGURE to cashierId),
            stagedActions,
        )
        assertTrue(pendingOps.isEmpty(), "Sweep must leave 0 pending operations")
        assertTrue(cashierId in configuredCustodians)

        // Second sweep: strictly idempotent -> 0 new commands staged
        val secondCount = reconcileMissingBranchCashCustodians(
            administration = admin,
            workflows = workflows,
            companyId = companyId,
            branchId = branchId,
        )
        assertEquals(0, secondCount)
        assertEquals(1, stagedActions.size, "Idempotent repeat sweep must stage 0 additional commands")
    }

    @Test
    fun reconcileMissingBranchCashCustodiansSkipsWhenPendingOpsExistOrUnauthorized(): Unit = runBlocking {
        val pendingOp = LocalPendingOperation(OperationId.random(), LocalAction.SALE_FINALIZE, LocalText("Sale", "بيع"))
        var stageCount = 0
        val workflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(
                    LocalWorkflowPage(
                        LocalWorkflow.CASH,
                        emptyList(),
                        listOf(LocalActionForm(LocalAction.CUSTODIAN_CONFIGURE, 1, LocalText("Cust", "عهدة"), emptyList())),
                    ),
                )
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stageCount++
                return LocalStageResult.NotStaged(LocalServiceProblem.RETRY_LATER)
            }
            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                LocalAcknowledgementResult.Acknowledged(operationId)
            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(listOf(pendingOp))
        }
        val admin = FakeAdminGateway(
            scope = scope,
            summaries = listOf(summary(cashierId, "cashier.one", enabled = true)),
            grantsByActor = mapOf(
                cashierId to listOf(PermissionGrant(Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW)),
            ),
        )

        val count = reconcileMissingBranchCashCustodians(admin, workflows)
        assertEquals(0, count)
        assertEquals(0, stageCount, "Must never stage while user has pending operations")
    }

    private fun summary(actorId: DomainId, login: String, enabled: Boolean): LocalAccountSummary = LocalAccountSummary(
        actorId = actorId,
        login = LocalLoginIdentifier(login),
        enabled = enabled,
        credentialPresent = true,
        accountRevision = Revision(1),
        credentialRevision = Revision(1),
        policyRevision = Revision(1),
        configurationRevision = Revision(1),
        activeSessionCount = 0,
    )

    private class FakeAdminGateway(
        private val scope: BranchScope,
        private val summaries: List<LocalAccountSummary>,
        private val grantsByActor: Map<DomainId, List<PermissionGrant>>,
    ) : LocalAdministrationUiGateway {
        override val configured: Boolean = true
        override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult {
            val detail = query.targetId?.let { target ->
                val account = summaries.firstOrNull { it.actorId == target } ?: return LocalAdministrationReadResult.Denied
                LocalAccountAdministrationDetail(
                    account = account,
                    policy = ActivatedLocalPolicy(
                        scope = scope,
                        actorId = target,
                        revision = Revision(1),
                        grants = grantsByActor[target].orEmpty(),
                        sessionPolicy = LocalSessionPolicy(1),
                        throttlePolicy = ThrottlePolicy(),
                    ),
                    tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                    sessions = emptyList(),
                )
            }
            return LocalAdministrationReadResult.Available(
                LocalAdministrationView(
                    scope = scope,
                    directory = query.directory,
                    snapshot = PayloadDigest("3".repeat(64)),
                    accounts = if (query.targetId == null) summaries else listOfNotNull(detail?.account),
                    devices = emptyList(),
                    accountDetail = detail,
                    next = null,
                ),
            )
        }

        override suspend fun pending(): LocalAdministrationPendingResult = LocalAdministrationPendingResult.Available(null)
        override suspend fun prepare(command: LocalAdministrationCommand): LocalAdministrationResult =
            LocalAdministrationResult.NotPrepared(LocalServiceProblem.UNAVAILABLE)
        override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult {
            newPassword?.fill('\u0000')
            return LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        }
        override suspend fun lookup(requestId: DomainId): LocalAdministrationResult =
            LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun cancel(requestId: DomainId): LocalAdministrationResult =
            LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun acknowledge(requestId: DomainId): Boolean = false
    }
}
