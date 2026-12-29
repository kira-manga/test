package com.ukkera.pos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.PosRegisterErrorReason
import com.ukkera.pos.app.ui.PosSkeletonCardList
import com.ukkera.pos.app.ui.PosSkeletonGrid
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.classifyOrderRejectionReason
import com.ukkera.pos.app.ui.classifySaleFinalizeRejectionReason
import com.ukkera.pos.app.ui.localWorkflows
import com.ukkera.pos.app.ui.normalizeQuickOpeningQty
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Wave10Phase2FlowAndRoleRegressionTest {

    @Test
    fun initialPendingLoadDoesNotTriggerConfirmedRecoveryBlocker() {
        val initial = LocalWorkspaceState(workflow = LocalWorkflow.ORDERS, pendingLoaded = false)
        assertTrue(initial.recoveryRequired, "Fail-closed mutation guard must remain true before pending loads")
        assertFalse(initial.hasConfirmedRecoveryBlocker, "Initial load must NOT flash POS-OPS-038 warning")

        val withProblem = initial.copy(pendingProblem = LocalServiceProblem.UNAVAILABLE)
        assertTrue(withProblem.hasConfirmedRecoveryBlocker)

        val withUnackedOp = initial.copy(pendingLoaded = true, operationId = OperationId.random(), recordedAcknowledged = false)
        assertTrue(withUnackedOp.hasConfirmedRecoveryBlocker)
    }

    @Test
    fun roleHintsHideUnauthorizedWorkflowsUpfrontForCashier() {
        val cashierWorkflows = setOf(LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS, LocalWorkflow.CASH, LocalWorkflow.CATALOG)
        val ordersArea = localWorkflows(AppArea.ORDERS, LocalSessionWorkspaceMode.POLICY_FILTERED, cashierWorkflows)
        assertEquals(listOf(LocalWorkflow.ORDERS), ordersArea, "Cashier must not see RETURNS, FOOD, KITCHEN, FULFILLMENT, or EXCEPTIONS")

        val stockArea = localWorkflows(AppArea.STOCK, LocalSessionWorkspaceMode.POLICY_FILTERED, setOf(LocalWorkflow.INVENTORY))
        assertEquals(listOf(LocalWorkflow.INVENTORY), stockArea, "Stock without receiving grant must hide RECEIVING")
    }

    @Test
    fun registerErrorReasonsHaveUniqueCodesAndClassifyStockVsRoute() {
        val codes = PosRegisterErrorReason.entries.map { it.code }
        assertEquals(codes.size, codes.distinct().size, "Every PosRegisterErrorReason must have a unique POS-REG-### code")
        codes.forEach { code ->
            assertTrue(Regex("^POS-REG-\\d{3}$").matches(code), "Invalid code format: $code")
        }
        assertEquals(
            PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE,
            classifyOrderRejectionReason(
                LocalText("Insufficient stock available. Check warehouse stock and sales stock routes.", "نقص مخزون"),
                PosRegisterErrorReason.ORDER_CREATE_REJECTED,
            ),
        )
        assertEquals(
            PosRegisterErrorReason.SALE_INSUFFICIENT_STOCK,
            classifySaleFinalizeRejectionReason(
                LocalText("Insufficient stock available to complete this sale.", "نقص مخزون"),
            ),
        )
    }

    @Test
    fun quickOpeningQuantityValidationAcceptsPositiveValuesOnly() {
        assertNull(normalizeQuickOpeningQty("", 0))
        assertNull(normalizeQuickOpeningQty("0", 0))
        assertNull(normalizeQuickOpeningQty("-5", 0))
        assertNull(normalizeQuickOpeningQty("1.5", 0))
        assertEquals("50", normalizeQuickOpeningQty("050", 0))
        assertEquals("12.500", normalizeQuickOpeningQty("12.5", 3))
        assertNull(normalizeQuickOpeningQty("12.5001", 3))
    }

    @Test
    fun setupScreenAutoResumesLockedEntryWithoutShowingResumeSetupButton() = runComposeUiTest {
        var resumeCalls = 0
        val flow = MutableStateFlow(LocalSetupView(phase = LocalSetupPhase.CHOOSE_ROUTE, locked = true))
        val stub = object : LocalSetupController {
            override val state: StateFlow<LocalSetupView> = flow
            override fun resumePresentation() {
                resumeCalls++
                flow.value = flow.value.copy(locked = false)
            }
            override fun lockPresentation() {
                flow.value = flow.value.copy(locked = true)
            }
            override fun chooseNewLocalCompany() = Unit
            override fun inspectOriginalCompany() = Unit
            override fun resumeOriginalCompany() = Unit
            override fun inspectOriginalInstallation() = Unit
            override fun prepareNewLocalCompany(input: com.ukkera.pos.app.setup.LocalSetupNewCompanyInput) = Unit
            override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
                installerSecret.fill('\u0000'); headSecret.fill('\u0000')
            }
            override fun prepareOriginalBranch(branchName: String) = Unit
            override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) { installerSecret.fill('\u0000') }
            override fun prepareOriginalNativeTarget() = Unit
            override fun openOriginalFirstAccount() = Unit
            override fun prepareFirstAccount(input: com.ukkera.pos.app.setup.LocalSetupFirstAccountInput) = Unit
            override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
                headSecret.fill('\u0000'); employeePassword.fill('\u0000')
            }
            override fun resumeOriginalInstallationAcknowledgement() = Unit
            override fun refreshOriginalStatus() = Unit
        }
        setContent {
            LocalSetupScreen(controller = stub, language = AppLanguage.ENGLISH, onLanguageChange = {})
        }
        waitForIdle()
        assertEquals(1, resumeCalls, "Entering locked LocalSetupScreen must auto-resume presentation")
        onAllNodes(hasText("Resume setup")).assertCountEquals(0)
        onAllNodes(hasText("Setup paused")).assertCountEquals(0)
    }

    @Test
    fun ordersRecordQuickActionsHideUnauthorizedButtonsForCashier() = runComposeUiTest {
        val cashierHints = LocalSessionUiHints(
            canViewOrderManagerReview = false,
            canReassignOrder = false,
            canCorrectPayment = false,
            canRecordCustomerReceipt = false,
        )
        val orderRecord = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.ORDER, DomainId.random()),
            title = LocalText("Order #101", "طلب #101"),
        )
        val saleRecord = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.SALE, DomainId.random()),
            title = LocalText("Sale #201", "بيع #201"),
        )
        setContent {
            PosTheme {
                com.ukkera.pos.app.ui.LocalOrdersRecordQuickActions(
                    record = orderRecord,
                    enabled = true,
                    onApplySelector = {},
                    uiHints = cashierHints,
                )
                com.ukkera.pos.app.ui.LocalOrdersRecordQuickActions(
                    record = saleRecord,
                    enabled = true,
                    onApplySelector = {},
                    uiHints = cashierHints,
                )
            }
        }
        onAllNodes(hasText("Manager review")).assertCountEquals(0)
        onAllNodes(hasText("Reassign")).assertCountEquals(0)
        onAllNodes(hasText("Payment correction")).assertCountEquals(0)
        onAllNodes(hasText("Goods receipt")).assertCountEquals(0)
    }

    @Test
    fun loadingSkeletonsRenderCleanly() = runComposeUiTest {
        setContent {
            PosTheme {
                PosSkeletonCardList(rows = 3)
                PosSkeletonGrid(columns = 2, rows = 2)
            }
        }
        onNode(hasTestTag("pos_skeleton_card_list")).assertIsDisplayed()
        onNode(hasTestTag("pos_skeleton_grid")).assertIsDisplayed()
    }
}
