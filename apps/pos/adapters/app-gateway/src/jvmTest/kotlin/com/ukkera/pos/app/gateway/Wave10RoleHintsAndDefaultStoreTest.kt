package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPendingResult
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionEndResult
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.setup.provisionDefaultStoreDefaultsOnGateway
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wave 10 Round 2 regressions for:
 * - P1-2: strict role-based UI hints computed from ActivatedLocalPolicy.grants across EVERY
 *   workspace mode (not just POLICY_FILTERED).
 * - P2-3: default "Main Store" warehouse + active sales routes provisioning.
 */
class Wave10RoleHintsAndDefaultStoreTest {
    private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
    private val actorId = DomainId.random()
    private val labels = LocalBranchDisplayLabels(scope, "Synthetic Co", "Main Branch")

    private fun policyWith(vararg actions: Pair<SecurityAction, PermissionVerb>): ActivatedLocalPolicy =
        ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = Revision(1),
            grants = actions.map { (action, verb) ->
                PermissionGrant(
                    scope = scope,
                    permission = Permission(action, verb),
                    effect = GrantEffect.ALLOW,
                    namedSubjectId = actorId,
                )
            },
            sessionPolicy = LocalSessionPolicy(),
            throttlePolicy = ThrottlePolicy(),
        )

    @Test
    fun stockTransfersOnlyWithoutCostReadHidesCostsFlag() {
        val policy = policyWith(
            SecurityAction.INVENTORY_QUANTITY_READ to PermissionVerb.PERFORM,
            SecurityAction.INVENTORY_ADJUST to PermissionVerb.PERFORM,
        )
        val ctx = display(
            policy = policy,
            login = LocalLoginIdentifier("stock.clerk"),
            labels = labels,
            administrationAvailable = false,
            workspaceMode = LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY,
        )
        assertTrue(AppArea.STOCK in ctx.allowedAreas)
        assertFalse(ctx.uiHints.canViewInventoryCosts, "STOCK_TRANSFERS_ONLY without INVENTORY_COST_READ must hide costs")
        assertTrue(ctx.uiHints.canManageInventoryOpening)
        assertFalse(ctx.uiHints.canConfigureWarehouse)
        assertFalse(ctx.uiHints.canReassignOrder)
    }

    @Test
    fun invoiceCaptureAndMatchingWithoutCostReadHideCostsFlag() {
        val policy = policyWith(
            SecurityAction.PURCHASING_READ to PermissionVerb.PERFORM,
            SecurityAction.PURCHASING_INVOICE_CAPTURE to PermissionVerb.PERFORM,
            SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE to PermissionVerb.PERFORM,
        )
        for (mode in listOf(
            LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY,
            LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY,
        )) {
            val ctx = display(
                policy = policy,
                login = LocalLoginIdentifier("ap.clerk"),
                labels = labels,
                administrationAvailable = false,
                workspaceMode = mode,
            )
            assertTrue(AppArea.PURCHASING in ctx.allowedAreas)
            assertFalse(ctx.uiHints.canViewInventoryCosts, "$mode without INVENTORY_COST_READ must hide Include costs")
            assertFalse(ctx.uiHints.canManageSupplierCash)
            assertFalse(ctx.uiHints.canViewOrderManagerReview)
        }
    }

    @Test
    fun retailOrdersOnlyWithoutManagerGrantsHidesManagerAndCorrectionActions() {
        val policy = policyWith(
            SecurityAction.CATALOG_READ to PermissionVerb.PERFORM,
            SecurityAction.ORDER_READ to PermissionVerb.PERFORM,
            SecurityAction.ORDER_CREATE to PermissionVerb.PERFORM,
            SecurityAction.ORDER_EDIT to PermissionVerb.PERFORM,
        )
        val ctx = display(
            policy = policy,
            login = LocalLoginIdentifier("retail.cashier"),
            labels = labels,
            administrationAvailable = false,
            workspaceMode = LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY,
        )
        assertTrue(AppArea.CASHIER in ctx.allowedAreas)
        assertTrue(AppArea.ORDERS in ctx.allowedAreas)
        assertFalse(ctx.uiHints.canViewOrderManagerReview)
        assertFalse(ctx.uiHints.canReassignOrder)
        assertFalse(ctx.uiHints.canCorrectPayment)
        assertFalse(ctx.uiHints.canRecordCustomerReceipt)
        assertEquals(setOf(LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS), ctx.uiHints.allowedWorkflows)
    }

    @Test
    fun restrictedModeWithExplicitCostGrantEnablesCostsFlag() {
        val policy = policyWith(
            SecurityAction.INVENTORY_QUANTITY_READ to PermissionVerb.PERFORM,
            SecurityAction.INVENTORY_COST_READ to PermissionVerb.PERFORM,
        )
        val ctx = display(
            policy = policy,
            login = LocalLoginIdentifier("inventory.auditor"),
            labels = labels,
            administrationAvailable = false,
            workspaceMode = LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY,
        )
        assertTrue(ctx.uiHints.canViewInventoryCosts)
    }

    @Test
    fun defaultStoreProvisioningCreatesActiveMainStoreWarehouseAndSalesRoutes() = runBlocking {
        val stagedIntents = linkedMapOf<OperationId, LocalCommandIntent>()
        val committedWarehouses = mutableListOf<LocalRecord>()
        val committedRoutes = mutableListOf<Pair<String, String>>()
        val ackedOps = mutableSetOf<OperationId>()
        var loggedOut = false

        val workflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.cursor) {
                null, "cfg|local.catalog.warehouse|-" -> LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.SETUP, committedWarehouses.toList(), emptyList()))
                "cfg|local.catalog.sales-route|-" -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        LocalWorkflow.SETUP,
                        committedRoutes.map { (a, c) ->
                            LocalRecord(LocalRecordReference(LocalRecordKind.SALES_ROUTE, DomainId.random()), LocalText("$a/$c", "$a/$c"))
                        },
                        emptyList(),
                    ),
                )
                else -> LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
            }
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedIntents[intent.operationId] = intent
                return LocalStageResult.Staged(LocalPendingOperation(intent.operationId, intent.action, LocalText("staged", "مجهز"), emptyList()))
            }
            override suspend fun submit(operationId: OperationId): LocalOperationResult {
                val intent = stagedIntents.getValue(operationId)
                return when (intent.action) {
                    LocalAction.WAREHOUSE_CONFIGURE -> {
                        val wid = (intent.values.first { it.field == LocalField.WAREHOUSE_ID }.value as LocalScalarValue.Identifier).value
                        val nameEn = (intent.values.first { it.field == LocalField.NAME_ENGLISH }.value as LocalScalarValue.Text).value
                        val nameAr = (intent.values.first { it.field == LocalField.NAME_ARABIC }.value as LocalScalarValue.Text).value
                        val active = (intent.values.first { it.field == LocalField.ACTIVE }.value as LocalScalarValue.Flag).value
                        assertEquals("Main Store", nameEn)
                        assertEquals("المخزن الرئيسي", nameAr)
                        assertTrue(active, "Default Main Store warehouse must be ACTIVE")
                        val rec = LocalRecord(LocalRecordReference(LocalRecordKind.WAREHOUSE, wid), LocalText(nameEn, nameAr))
                        committedWarehouses += rec
                        LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("created", "تم"), rec)
                    }
                    LocalAction.SALES_ROUTE_CONFIGURE -> {
                        val act = (intent.values.first { it.field == LocalField.ACTIVITY }.value as LocalScalarValue.Choice).code
                        val ch = (intent.values.first { it.field == LocalField.CHANNEL }.value as LocalScalarValue.Choice).code
                        val active = (intent.values.first { it.field == LocalField.ACTIVE }.value as LocalScalarValue.Flag).value
                        assertTrue(active, "Default sales route ($act/$ch) must be ACTIVE")
                        committedRoutes += (act to ch)
                        LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("routed", "تم"))
                    }
                    else -> error("Unexpected action ${intent.action}")
                }
            }
            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Pending(LocalPendingOperation(operationId, LocalAction.WAREHOUSE_CONFIGURE, LocalText("pending", "معلق"), emptyList()))
            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(emptyList())
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                ackedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
        }

        val displayCtx = SessionDisplayContext(
            actorId = actorId,
            companyId = scope.companyId,
            branchId = scope.branchId,
            actorName = "owner",
            companyName = "Synthetic Co",
            branchName = "Main Branch",
            allowedAreas = setOf(AppArea.SETUP, AppArea.CASHIER),
        )
        val session = object : BranchUiSession {
            override val display: SessionDisplayContext = displayCtx
            override val workflows: LocalWorkflowGateway = workflows
            override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(displayCtx)
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override suspend fun logout(): LocalSessionEndResult {
                loggedOut = true
                return LocalSessionEndResult.REVOKED
            }
            override fun close() = Unit
        }
        val gateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                SignInResult.Authenticated(session)
        }

        provisionDefaultStoreDefaultsOnGateway(
            gateway = gateway,
            ownerLogin = "owner",
            ownerPassword = "synthetic-owner-pass".toCharArray(),
            businessType = LocalBusinessType.RESTAURANT,
        )

        assertEquals(1, committedWarehouses.size, "Must create Main Store warehouse once")
        assertEquals(4, committedRoutes.size, "Restaurant must provision 4 business-type-scoped routes (COUNTER, DINE_IN, TAKEAWAY, DELIVERY)")
        assertTrue(("RESTAURANT" to "DINE_IN") in committedRoutes)
        assertTrue(("RESTAURANT" to "COUNTER") in committedRoutes)
        assertTrue(committedRoutes.all { (act, _) -> act == "RESTAURANT" }, "Must not provision unrelated business-type routes")
        assertEquals(5, ackedOps.size, "Every warehouse and route operation must be acknowledged")
        assertTrue(loggedOut, "Temporary owner provisioning session must be logged out")

        // Second run must be idempotent (no duplicate warehouse or routes created)
        provisionDefaultStoreDefaultsOnGateway(
            gateway = gateway,
            ownerLogin = "owner",
            ownerPassword = "synthetic-owner-pass".toCharArray(),
            businessType = LocalBusinessType.RESTAURANT,
        )
        assertEquals(1, committedWarehouses.size)
        assertEquals(4, committedRoutes.size)
    }
}
