package com.ukkera.pos.app

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.LocalQuickAddProductCard
import com.ukkera.pos.app.ui.PosContentTransition
import com.ukkera.pos.app.ui.PosFixedProgressSlot
import com.ukkera.pos.app.ui.PosRegisterErrorReason
import com.ukkera.pos.app.ui.PosSkeletonCardList
import com.ukkera.pos.app.ui.PosSkeletonGrid
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosUiNoticeCodes
import com.ukkera.pos.app.ui.classifyOrderRejectionReason
import com.ukkera.pos.app.ui.classifySaleFinalizeRejectionReason
import com.ukkera.pos.app.ui.localWorkflows
import com.ukkera.pos.app.ui.normalizeQuickOpeningQty
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking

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
    fun normalizeQuickOpeningQtyHandlesArabicIndicDigitsAndRejectsInvalidInput() {
        assertEquals("50", com.ukkera.pos.app.ui.normalizeQuickOpeningQty("50", 0))
        assertEquals("50", com.ukkera.pos.app.ui.normalizeQuickOpeningQty("٥٠", 0))
        assertEquals("12.50", com.ukkera.pos.app.ui.normalizeQuickOpeningQty("١٢٫٥", 2))
        assertEquals("12.50", com.ukkera.pos.app.ui.normalizeQuickOpeningQty("12,5", 2))
        assertEquals("7.250", com.ukkera.pos.app.ui.normalizeQuickOpeningQty("۷٫۲۵", 3))
        assertEquals(null, com.ukkera.pos.app.ui.normalizeQuickOpeningQty("0", 0))
        assertEquals(null, com.ukkera.pos.app.ui.normalizeQuickOpeningQty("٠", 0))
        assertEquals(null, com.ukkera.pos.app.ui.normalizeQuickOpeningQty("abc", 0))
        assertEquals(null, com.ukkera.pos.app.ui.normalizeQuickOpeningQty("-5", 0))
        assertEquals(null, com.ukkera.pos.app.ui.normalizeQuickOpeningQty("1.5", 0))
    }

    @Test
    fun stockTransfersOnlyWithoutCostReadHidesCostsTab() = runComposeUiTest {
        val noCostHints = LocalSessionUiHints(
            allowedWorkflows = setOf(LocalWorkflow.INVENTORY),
            canViewInventoryCosts = false,
            canManageInventoryOpening = false,
            canConfigureWarehouse = false,
        )
        setContent {
            PosTheme {
                com.ukkera.pos.app.ui.LocalInventoryQuickControls(
                    section = LocalInventorySection.entries.first(),
                    stockTransfersOnly = true,
                    currentSearch = "",
                    enabled = true,
                    onSelectSection = {},
                    onApplySelector = {},
                    uiHints = noCostHints,
                )
            }
        }
        onAllNodes(hasText("Costs")).assertCountEquals(0)
        onAllNodes(hasText("Cost")).assertCountEquals(0)
    }

    @Test
    fun retailOrdersOnlyWithoutManagerGrantsHidesOrderQuickActions() = runComposeUiTest {
        val restrictedOrderHints = LocalSessionUiHints(
            allowedWorkflows = setOf(LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS),
            canViewOrderManagerReview = false,
            canReassignOrder = false,
            canCorrectPayment = false,
            canRecordCustomerReceipt = false,
        )
        val orderRecord = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.ORDER, DomainId.random()),
            title = LocalText("Order #204", "طلب #204"),
        )
        val saleRecord = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.SALE, DomainId.random()),
            title = LocalText("Sale #309", "بيع #309"),
        )
        setContent {
            PosTheme {
                com.ukkera.pos.app.ui.LocalOrdersRecordQuickActions(
                    record = orderRecord,
                    enabled = true,
                    onApplySelector = {},
                    uiHints = restrictedOrderHints,
                )
                com.ukkera.pos.app.ui.LocalOrdersRecordQuickActions(
                    record = saleRecord,
                    enabled = true,
                    onApplySelector = {},
                    uiHints = restrictedOrderHints,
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

    @Test
    fun orderMoreMenuDispatchesOnlyTheChosenRecordAction() = runComposeUiTest {
        val id = DomainId.random()
        var selector: String? = null
        setContent {
            PosTheme {
                com.ukkera.pos.app.ui.LocalOrdersRecordQuickActions(
                    record = LocalRecord(LocalRecordReference(LocalRecordKind.ORDER, id), LocalText("Order", "طلب")),
                    enabled = true,
                    onApplySelector = { selector = it },
                )
            }
        }
        onAllNodes(hasText("Manager review")).assertCountEquals(0)
        onNode(hasText("More")).performClick()
        onNode(hasText("Manager review")).assertIsDisplayed()
        onNode(hasText("Reassign")).performClick()
        runOnIdle { assertEquals("reassign:" + id.value, selector) }
        onAllNodes(hasText("Reassign")).assertCountEquals(0)
    }

    @Test
    fun progressSlotReservesThreeDpWhenHiddenAndVisible() = runComposeUiTest {
        val visible = mutableStateOf(false)
        setContent { PosTheme { PosFixedProgressSlot(visible.value, Modifier.testTag("slot")) } }
        onNode(hasTestTag("slot")).assertHeightIsEqualTo(3.dp)
        runOnIdle { visible.value = true }
        onNode(hasTestTag("slot")).assertHeightIsEqualTo(3.dp)
        runOnIdle { visible.value = false }
        onNode(hasTestTag("slot")).assertHeightIsEqualTo(3.dp)
    }

    @Test
    fun skeletonAndContentOverlapDuringFadeThenSkeletonLeaves() = runComposeUiTest {
        val loading = mutableStateOf(true)
        setContent {
            PosTheme {
                PosContentTransition(loading.value) { pending ->
                    if (pending) PosSkeletonCardList(rows = 1)
                    else androidx.compose.material3.Text("Ready")
                }
            }
        }
        onNode(hasTestTag("pos_skeleton_card_list")).assertIsDisplayed()
        mainClock.autoAdvance = false
        runOnUiThread { loading.value = false }
        mainClock.advanceTimeBy(80)
        onNode(hasTestTag("pos_skeleton_card_list")).assertExists()
        onNode(hasText("Ready")).assertExists()
        mainClock.advanceTimeBy(500)
        onAllNodes(hasTestTag("pos_skeleton_card_list")).assertCountEquals(0)
        onNode(hasText("Ready")).assertIsDisplayed()
    }

    @Test
    fun administrationShowsSkeletonWhileInitialDirectoryReadIsPending() = runComposeUiTest {
        val session = object : BranchUiSession {
            override val display = SessionDisplayContext(
                DomainId.random(), DomainId.random(), DomainId.random(), "Mona", "Store", "Branch", setOf(AppArea.PEOPLE),
            )
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val administration = object : LocalAdministrationUiGateway by UnavailableLocalAdministration {
                override val configured = true
                override suspend fun pending() = LocalAdministrationPendingResult.Available(null)
                override suspend fun read(query: com.ukkera.pos.security.LocalAdministrationQuery): Nothing = awaitCancellation()
            }
            override fun isCurrent() = true
            override suspend fun current(): Nothing = awaitCancellation()
            override suspend fun refresh() = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute) = true
            override fun close() = Unit
        }
        val gateway = object : BranchUiGateway {
            override val configured = true
            override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
        }
        val runtime = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
        try {
            runtime.openSignIn(false, runtime.navigator.token())
            runBlocking { runtime.signIn("mona", "pass1234".toCharArray(), runtime.navigator.token()) }
            setContent { UkkeraApp(runtime) }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("pos_skeleton_card_list")).fetchSemanticsNodes().isNotEmpty() }
            onNode(hasTestTag("pos_skeleton_card_list")).assertIsDisplayed()
        } finally {
            runOnUiThread { runtime.close() }
        }
    }

    @Test
    fun quickAddProductCardRendersExactErrorNoticeCodeForInvalidStockAndPendingRecovery() = runComposeUiTest {
        assertEquals("POS-CAT-016", PosUiNoticeCodes.CAT_INVALID_INITIAL_STOCK)
        assertEquals("POS-CAT-023", PosUiNoticeCodes.CAT_PENDING_RECOVERY)

        val warehouseRecord = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random()),
            title = LocalText("Main Store", "المخزن الرئيسي"),
        )
        val stubCatalog = object : LocalCompanyCatalogGateway by UnavailableLocalCompanyCatalog {
            override val configured: Boolean = true
            override val supportsAutoSign: Boolean = true
            override suspend fun prepare(draft: LocalCompanySkuDraft): LocalCompanyCatalogReviewResult {
                val preview = LocalCompanySkuPreview(
                    publicationId = DomainId.random(),
                    skuId = draft.skuId,
                    productId = draft.productId,
                    baseUnitId = draft.baseUnitId,
                    catalogRevision = Revision(1L),
                    skuRevision = Revision(1L),
                    englishName = draft.englishName,
                    arabicName = draft.arabicName,
                    code = draft.code,
                    barcodes = draft.barcodes,
                    unitPriceEgp = draft.unitPriceEgp,
                    taxCategory = draft.taxCategory,
                    taxPercent = draft.taxPercent,
                    taxInclusion = draft.taxInclusion,
                    taxPolicyId = draft.taxPolicyId,
                    priceRuleId = draft.priceRuleId,
                    effectiveFrom = UtcInstant(kotlin.time.Instant.fromEpochMilliseconds(1_767_225_600_000L)),
                    canPurchase = draft.canPurchase,
                    quantityScale = draft.quantityScale,
                    tracking = draft.tracking,
                    requiresExpiry = draft.requiresExpiry,
                )
                return LocalCompanyCatalogReviewResult.Completed(
                    LocalCompanyCatalogCompleted(DomainId.random(), preview, "root-fingerprint"),
                )
            }
            override suspend fun stageActivation(originalActionId: DomainId): LocalStageResult =
                LocalStageResult.Uncertain(OperationId.random())
        }
        val stubWorkflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(LocalWorkflowPage(query.workflow, listOf(warehouseRecord), emptyList()))
        }
        val session = object : BranchUiSession {
            override val display = SessionDisplayContext(
                DomainId.random(), DomainId.random(), DomainId.random(), "Mona", "Store", "Branch", setOf(AppArea.CATALOG),
            )
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val workflows: LocalWorkflowGateway = stubWorkflows
            override val companyCatalog: LocalCompanyCatalogGateway = stubCatalog
            override fun isCurrent() = true
            override suspend fun current(): Nothing = awaitCancellation()
            override suspend fun refresh() = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute) = true
            override fun close() = Unit
        }
        val gateway = object : BranchUiGateway {
            override val configured = true
            override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
        }
        val runtime = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
        try {
            runtime.openSignIn(false, runtime.navigator.token())
            runBlocking { runtime.signIn("mona", "pass1234".toCharArray(), runtime.navigator.token()) }
            val activeToken = runtime.navigator.token()
            setContent {
                PosTheme {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    ) {
                        LocalQuickAddProductCard(
                            runtime = runtime,
                            token = activeToken,
                            parentReady = true,
                            mayStartNew = true,
                            guardChanged = { _, _ -> },
                            employeeAccessDenied = {},
                            onPublished = {},
                            onPendingRecovery = {},
                            onClose = {},
                        )
                    }
                }
            }
            waitUntil(timeoutMillis = 5_000) {
                onAllNodes(hasText("Starting stock quantity (optional)")).fetchSemanticsNodes().isNotEmpty()
            }

            // 1) Invalid opening stock must render [POS-CAT-016]
            onNode(hasText("Product name (English)")).performTextInput("Fresh Milk")
            onNode(hasText("Selling price (EGP)")).performTextInput("25")
            onNode(hasText("Starting stock quantity (optional)")).performScrollTo().performTextInput("abc")
            onNode(hasTestTag(PosTestTags.QUICK_ADD_PRODUCT_SUBMIT_BUTTON)).performScrollTo().performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodes(hasText("[POS-CAT-016]")).fetchSemanticsNodes().isNotEmpty()
            }
            onNode(hasText("[POS-CAT-016]")).performScrollTo().assertIsDisplayed()

            // 2) Valid opening stock + uncertain activation stage must render [POS-CAT-023], NOT [POS-CAT-016]
            onNode(hasText("Starting stock quantity (optional)")).performScrollTo().performTextClearance()
            onNode(hasTestTag(PosTestTags.QUICK_ADD_PRODUCT_SUBMIT_BUTTON)).performScrollTo().performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodes(hasText("[POS-CAT-023]")).fetchSemanticsNodes().isNotEmpty()
            }
            onNode(hasText("[POS-CAT-023]")).performScrollTo().assertIsDisplayed()
            onAllNodes(hasText("[POS-CAT-016]")).assertCountEquals(0)
        } finally {
            runOnUiThread { runtime.close() }
        }
    }
}
