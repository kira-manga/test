package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class Wave11Track2UiRegressionTest {

    // ── F-03: Sign-In Account Keyboard Options ──────────────────────────────

    @Test
    fun f03SignInAccountKeyboardDisablesAutoCapitalizationAndAutoCorrect() {
        assertEquals(KeyboardCapitalization.None, SIGN_IN_ACCOUNT_KEYBOARD_OPTIONS.capitalization)
        assertEquals(false, SIGN_IN_ACCOUNT_KEYBOARD_OPTIONS.autoCorrectEnabled)
        assertEquals(ImeAction.Next, SIGN_IN_ACCOUNT_KEYBOARD_OPTIONS.imeAction)
    }

    // ── F-06: Clear Zero-Stock vs Missing-Route Register Error ──────────────

    @Test
    fun f06DistinguishesZeroStockFromMissingSalesRouteAndFallback() = runBlocking {
        val skuId = DomainId.random()
        val routeId = DomainId.random()
        val genericMessage = LocalText(
            "Insufficient stock available to complete this sale. Check warehouse stock and sales stock routes before retrying.",
            "المخزون المتاح غير كافٍ.",
        )

        // 1. Active matching sales route exists -> zero stock on hand (POS-REG-037)
        val gwWithRoute = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.workflow) {
                LocalWorkflow.SETUP -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.SETUP,
                        records = listOf(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.SALES_ROUTE, routeId, Revision(1)),
                                title = LocalText("SUPERMARKET / COUNTER", "سوبر ماركت / كاشير"),
                                status = LocalText("Active", "نشط"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Activity", "النشاط"), LocalText("SUPERMARKET", "SUPERMARKET")),
                                    LocalRecordValue(LocalText("Channel", "القناة"), LocalText("COUNTER", "COUNTER")),
                                ),
                            ),
                        ),
                        forms = emptyList(),
                    ),
                )
                else -> LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }
        }
        val (stockReason, stockText) = diagnoseStockOrRouteRejection(
            workflows = gwWithRoute,
            activityCode = "SUPERMARKET",
            channelCode = "COUNTER",
            cartSkuIds = listOf(skuId),
            baseReason = PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE,
            originalMessage = genericMessage,
        )
        assertEquals(PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK, stockReason)
        assertEquals("POS-REG-037", stockReason.code)
        assertTrue(stockText.english.contains("Stock", ignoreCase = true))

        // 2. No active sales route configured -> missing route (POS-REG-038)
        val gwNoRoutes = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(LocalWorkflowPage(workflow = query.workflow, records = emptyList(), forms = emptyList()))
        }
        val (routeReason, routeText) = diagnoseStockOrRouteRejection(
            workflows = gwNoRoutes,
            activityCode = "SUPERMARKET",
            channelCode = "COUNTER",
            cartSkuIds = listOf(skuId),
            baseReason = PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE,
            originalMessage = genericMessage,
        )
        assertEquals(PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE, routeReason)
        assertEquals("POS-REG-038", routeReason.code)
        assertTrue(routeText.english.contains("Setup", ignoreCase = true))

        // 3. Setup read denied, but SKU inventory read returns empty -> zero stock (POS-REG-037)
        val gwSetupDeniedEmptyStock = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.workflow) {
                LocalWorkflow.SETUP -> LocalReadResult.Unavailable(LocalServiceProblem.DENIED)
                LocalWorkflow.INVENTORY -> LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.INVENTORY, emptyList(), emptyList()))
                else -> LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }
        }
        val (deniedStockReason, _) = diagnoseStockOrRouteRejection(
            workflows = gwSetupDeniedEmptyStock,
            activityCode = "SUPERMARKET",
            channelCode = "COUNTER",
            cartSkuIds = listOf(skuId),
            baseReason = PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE,
            originalMessage = genericMessage,
        )
        assertEquals(PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK, deniedStockReason)

        // 4. Both reads unavailable -> clean generic fallback (POS-REG-031)
        val gwUnavailable = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
        }
        val (fallbackReason, fallbackText) = diagnoseStockOrRouteRejection(
            workflows = gwUnavailable,
            activityCode = "SUPERMARKET",
            channelCode = "COUNTER",
            cartSkuIds = listOf(skuId),
            baseReason = PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE,
            originalMessage = genericMessage,
        )
        assertEquals(PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE, fallbackReason)
        assertEquals("POS-REG-031", fallbackReason.code)
        assertEquals(genericMessage, fallbackText)
    }

    // ── F-07: 1-Click Confirm & Clear on Recorded Pending Operation ─────────

    @Test
    fun f07ConfirmRecordedPendingClearsBlockerAndRefusesUnresolvedOperations() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val recordedOpId = OperationId.random()
            val unresolvedOpId = OperationId.random()
            val ackedIds = mutableListOf<OperationId>()
            val pendingOps = mutableListOf(
                LocalPendingOperation(
                    operationId = recordedOpId,
                    action = LocalAction.STOCK_OPENING,
                    label = LocalText("Opening stock", "مخزون افتتاحي"),
                    phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED,
                    recordedDecision = LocalRecordedDecision.APPLIED,
                ),
                LocalPendingOperation(
                    operationId = unresolvedOpId,
                    action = LocalAction.ORDER_CREATE,
                    label = LocalText("Create order", "إنشاء طلب"),
                    phase = LocalPendingPhase.DISPATCH_UNRESOLVED,
                    recordedDecision = null,
                ),
            )
            val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
                override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                    LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
                override suspend fun pending(cursor: String?): LocalPendingResult =
                    LocalPendingResult.Available(pendingOps.toList(), null)
                override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                    ackedIds += operationId
                    pendingOps.removeAll { it.operationId == operationId }
                    return LocalAcknowledgementResult.Acknowledged(operationId)
                }
            }
            val session = testBranchSession(workflows = workflows)
            val runtime = testSignedInRuntime(session)
            try {
                val token = runtime.navigator.token()
                val model = entryViewModelFor(runtime, token)
                val controller = model.localWorkflows(runtime, token)!!
                controller.activate(LocalWorkflow.ORDERS)
                runCurrent()
                assertTrue(controller.state.value.hasConfirmedRecoveryBlocker)

                // Safety invariant: DISPATCH_UNRESOLVED cannot be 1-click confirmed!
                controller.confirmRecordedPending(unresolvedOpId, token)
                runCurrent()
                assertTrue(ackedIds.isEmpty(), "Must NEVER confirm unresolved pending operation")
                assertEquals(2, controller.state.value.pending.size)

                // Recorded pending operation CAN be confirmed & cleared in 1 click!
                controller.confirmRecordedPending(recordedOpId, token)
                runCurrent()
                assertEquals(listOf(recordedOpId), ackedIds)
                assertEquals(1, controller.state.value.pending.size)
                assertEquals(unresolvedOpId, controller.state.value.pending.single().operationId)

                // If only a recorded op remains, 1-click confirm clears POS-OPS-038 blocker immediately
                pendingOps.clear()
                val secondRecorded = OperationId.random()
                pendingOps += LocalPendingOperation(
                    operationId = secondRecorded,
                    action = LocalAction.STOCK_OPENING,
                    label = LocalText("Opening stock", "مخزون افتتاحي"),
                    phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED,
                    recordedDecision = LocalRecordedDecision.APPLIED,
                )
                controller.refreshPending(runtime.navigator.token())
                runCurrent()
                assertTrue(controller.state.value.hasConfirmedRecoveryBlocker)

                controller.confirmRecordedPending(secondRecorded, runtime.navigator.token())
                runCurrent()
                assertFalse(controller.state.value.hasConfirmedRecoveryBlocker, "POS-OPS-038 must clear immediately after 1-click confirm")
                assertTrue(controller.state.value.pending.isEmpty())
            } finally {
                runtime.close()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun f07SavedOperationCardShowsConfirmButtonOnlyForRecordedPending() = runComposeUiTest {
        var confirmed = 0
        val recordedOp = LocalPendingOperation(
            operationId = OperationId.random(),
            action = LocalAction.STOCK_OPENING,
            label = LocalText("Opening stock", "مخزون افتتاحي"),
            phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED,
            recordedDecision = LocalRecordedDecision.APPLIED,
        )
        val unresolvedOp = LocalPendingOperation(
            operationId = OperationId.random(),
            action = LocalAction.ORDER_CREATE,
            label = LocalText("Create order", "إنشاء طلب"),
            phase = LocalPendingPhase.DISPATCH_UNRESOLVED,
            recordedDecision = null,
        )
        setContent {
            PosTheme {
                androidx.compose.foundation.layout.Column {
                    SavedOperationCard(
                        operation = recordedOp,
                        canWork = true,
                        canReview = false,
                        lookup = {},
                        submit = {},
                        approve = {},
                        confirmRecorded = { confirmed++ },
                    )
                    SavedOperationCard(
                        operation = unresolvedOp,
                        canWork = true,
                        canReview = false,
                        lookup = {},
                        submit = {},
                        approve = {},
                        confirmRecorded = { confirmed++ },
                    )
                }
            }
        }
        onAllNodes(hasTestTag(PosTestTags.SAVED_OP_CONFIRM_CLEAR_BUTTON)).assertCountEquals(1)
        onNode(hasTestTag(PosTestTags.SAVED_OP_CONFIRM_CLEAR_BUTTON)).assertIsDisplayed().performClick()
        assertEquals(1, confirmed)
    }

    // ── F-08: Calm Manual Refresh Does Not Trigger POS-OPS-042 ──────────────

    @Test
    fun f08RefreshActiveWorkspaceReloadsDataWithoutRotatingAttachmentOrSettingReviewRequired() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            var readCount = 0
            var currentCount = 0
            var refreshCount = 0
            val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
                override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                    readCount++
                    return LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
                }
                override suspend fun pending(cursor: String?): LocalPendingResult =
                    LocalPendingResult.Available(emptyList(), null)
            }
            val attachment = LocalSessionAttachmentKey(DomainId.random(), 1L)
            val session = testBranchSession(
                workflows = workflows,
                attachment = attachment,
                onCurrent = { currentCount++ },
                onRefresh = { refreshCount++ },
            )
            val runtime = testSignedInRuntime(session)
            try {
                val token = runtime.navigator.token()
                val model = entryViewModelFor(runtime, token)
                val controller = model.localWorkflows(runtime, token)!!
                controller.activate(LocalWorkflow.ORDERS)
                runCurrent()
                val initialReads = readCount
                assertFalse(controller.state.value.attachmentReviewRequired)

                runtime.refreshActiveWorkspace(token)
                runCurrent()

                assertEquals(1, currentCount, "Calm refresh must call session.current()")
                assertEquals(0, refreshCount, "Calm refresh must NOT rotate credentials via session.refresh()")
                assertTrue(readCount > initialReads, "Calm refresh must reload the active workflow screen")
                assertFalse(controller.state.value.attachmentReviewRequired, "Calm refresh must NOT trigger POS-OPS-042")
                assertEquals(attachment, runtime.presentation.value.localAttachment)
            } finally {
                runtime.close()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    // ── F-09: Remote People & Access Suppresses False POS-NET-02 ────────────

    @Test
    fun f09RemoteMasterOnlyDirectorySuppressesFalseDisconnectOnlyWhenHealthy() {
        assertTrue(
            isRemoteMasterOnlyDirectoryUnavailable(
                remoteMasterClient = true,
                readProblem = LocalServiceProblem.UNAVAILABLE,
                employeeCreationConfigured = true,
                creationLoaded = true,
                creationProblem = null,
                pendingLoaded = true,
                pendingProblem = null,
            ),
        )
        assertTrue(
            isRemoteMasterOnlyDirectoryUnavailable(
                remoteMasterClient = true,
                readProblem = LocalServiceProblem.NOT_CONFIGURED,
                employeeCreationConfigured = false,
                creationLoaded = false,
                creationProblem = null,
                pendingLoaded = false,
                pendingProblem = LocalServiceProblem.NOT_CONFIGURED,
            ),
        )
        assertFalse(
            isRemoteMasterOnlyDirectoryUnavailable(
                remoteMasterClient = true,
                readProblem = LocalServiceProblem.UNAVAILABLE,
                employeeCreationConfigured = true,
                creationLoaded = false,
                creationProblem = LocalServiceProblem.UNAVAILABLE,
                pendingLoaded = true,
                pendingProblem = null,
            ),
        )
        assertFalse(
            isRemoteMasterOnlyDirectoryUnavailable(
                remoteMasterClient = false,
                readProblem = LocalServiceProblem.UNAVAILABLE,
                employeeCreationConfigured = true,
                creationLoaded = true,
                creationProblem = null,
                pendingLoaded = true,
                pendingProblem = null,
            ),
        )
    }

    // ── F-10: Remote Catalog Read-Only Note Never Emits POS-CAT-01 Flicker ──

    @Test
    fun f10RemoteReadOnlyCatalogRendersCalmInfoWithoutCautionOrNoticeCodeFlicker() = runComposeUiTest {
        val displayedCodes = mutableListOf<String?>()
        val prev = PosNoticeTelemetry.onNoticeDisplayed
        PosNoticeTelemetry.onNoticeDisplayed = { code, _, _, _ -> displayedCodes += code }
        try {
            setContent {
                PosTheme {
                    LocalCatalogQuickGuideCard(
                        onOpen = {},
                        enabled = true,
                        canAuthorCatalog = false,
                        available = CatalogAvailableSections(canAuthorCatalog = false),
                    )
                }
            }
            waitForIdle()
            onNode(hasText("Master workstation", substring = true)).assertIsDisplayed()
            assertTrue(displayedCodes.isEmpty(), "Calm info-only catalog note must not emit POS-CAT-01 telemetry flicker, got $displayedCodes")
        } finally {
            PosNoticeTelemetry.onNoticeDisplayed = prev
        }
    }

    // ── F-11: Session Expiry Auto-Retries Cleanup Before Showing POS-ENT-003 ─

    @Test
    fun f11SessionExpiryAutoRetriesStaleCleanupSoPosEnt003DoesNotStack() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            var retryCalls = 0
            var clearOnRetry = true
            val session = testBranchSession()
            val gateway = object : BranchUiGateway {
                override val configured = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(session)
                override suspend fun cleanupStatus(): LocalClientCleanupStatus =
                    LocalClientCleanupStatus(available = true, pendingRevocations = 1)
                override suspend fun retryCleanup(): LocalClientCleanupStatus {
                    retryCalls++
                    return LocalClientCleanupStatus(available = true, pendingRevocations = if (clearOnRetry) 0 else 1)
                }
            }
            val runtime = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            try {
                runtime.openSignIn(company = false, runtime.navigator.token())
                runtime.signIn("owner", "secret".toCharArray(), runtime.navigator.token())
                runCurrent()

                runtime.localSessionEnded(session, LocalServiceProblem.SESSION_ENDED)
                runCurrent()
                assertEquals(SecurityRoot.BOOTSTRAP, runtime.navigator.state.value.root)
                assertEquals(LocalServiceProblem.SESSION_ENDED, runtime.presentation.value.sessionProblem)

                runtime.loadCleanupStatus(runtime.navigator.token())
                runCurrent()
                assertEquals(1, retryCalls, "Expired session must silently trigger 1 background retryCleanup()")
                assertFalse(runtime.presentation.value.cleanupNeedsAttention, "Successful auto-cleanup must NOT stack POS-ENT-003")

                clearOnRetry = false
                runtime.loadCleanupStatus(runtime.navigator.token())
                runCurrent()
                assertEquals(2, retryCalls)
                assertTrue(runtime.presentation.value.cleanupNeedsAttention, "Unresolved cleanup after retry must still show POS-ENT-003")
            } finally {
                runtime.close()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    // ── F-15: No POS-SET-050 Flash While Ack Is In Flight ───────────────────

    @Test
    fun f15SetupClosureDoesNotFlashPosSet050WhileBusy() = runComposeUiTest {
        val setupResult = LocalSetupResultView(
            original = LocalSetupOriginalView(
                DomainId.random(),
                DomainId.random(),
                DomainId.random(),
                DomainId.random(),
                DomainId.random(),
                DomainId.random(),
                1L,
                "a".repeat(64),
                "b".repeat(64),
                "c".repeat(64),
                Revision(1),
                Revision(1),
                UtcInstant.parseCanonical("2026-11-09T12:00:00Z"),
                true,
            ),
            acknowledgement = null,
            goLive = null,
            prerequisites = listOf(
                LocalSetupPrerequisiteView(LocalSetupPrerequisiteKind.REQUIRED_CONFIGURATION, true, "synthetic"),
            ),
        )
        val ackDeferred = CompletableDeferred<LocalSetupMutationResult>()
        val closureGateway = object : LocalSetupClosureUiGateway by UnavailableLocalSetupClosure {
            override fun availability(): LocalSetupClosureAvailability = LocalSetupClosureAvailability.AVAILABLE
            override suspend fun readResult(): LocalSetupReadResult<LocalSetupResultView> =
                LocalSetupReadResult.Available(setupResult)
            override suspend fun readCheckpoints(): LocalSetupReadResult<LocalSetupCheckpointView> =
                LocalSetupReadResult.Available(LocalSetupCheckpointView(null, null, null))
            override suspend fun pending(): LocalSetupReadResult<List<LocalSetupPendingView>> =
                LocalSetupReadResult.Available(emptyList())
            override suspend fun acknowledge(operationId: OperationId): LocalSetupMutationResult =
                ackDeferred.await()
        }
        val session = testBranchSession(
            setupClosure = closureGateway,
            allowedAreas = setOf(AppArea.SETUP),
        )
        val runtime = runBlocking { testSignedInRuntime(session) }
        try {
            val token = runtime.navigator.token()
            val model = entryViewModelFor(runtime, token)
            setContent {
                PosTheme {
                    LocalSetupClosureScreen(runtime = runtime, model = model, token = token)
                }
            }
            waitForIdle()
            val controller = model.setupClosure(runtime, token)!!
            waitUntil(timeoutMillis = 3_000) { !controller.state.value.busy && controller.state.value.result != null }

            // Trigger acknowledge while ackDeferred is suspended -> busy == true and acknowledgeOperation != null
            controller.acknowledge(token)
            waitUntil(timeoutMillis = 3_000) { controller.state.value.busy && controller.state.value.acknowledgeOperation != null }
            onAllNodes(hasText("POS-SET-050", substring = true)).assertCountEquals(0)

            // Complete ack as Unresolved -> busy == false and acknowledgeOperation != null -> NOW POS-SET-050 MUST show!
            val opId = controller.state.value.acknowledgeOperation!!
            ackDeferred.complete(
                LocalSetupMutationResult.Unresolved(opId, LocalServiceProblem.UNAVAILABLE, LocalSetupOperationKind.ACKNOWLEDGE),
            )
            waitUntil(timeoutMillis = 3_000) { !controller.state.value.busy }
            onNode(hasText("POS-SET-050", substring = true)).performScrollTo().assertIsDisplayed()
        } finally {
            runOnUiThread { runtime.close() }
        }
    }

    // ── F-16: Calm Quick Add Product Initial Validation ─────────────────────

    @Test
    fun f16QuickAddDoesNotShowInvalidPriceBeforePriceFieldIsTouched() = runComposeUiTest {
        val companyCatalog = object : LocalCompanyCatalogGateway by UnavailableLocalCompanyCatalog {
            override val configured: Boolean = true
            override val supportsAutoSign: Boolean = true
        }
        val session = testBranchSession(companyCatalog = companyCatalog)
        val runtime = runBlocking { testSignedInRuntime(session) }
        try {
            val token = runtime.navigator.token()
            setContent {
                PosTheme {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    ) {
                        LocalQuickAddProductCard(
                            runtime = runtime,
                            token = token,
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
            waitForIdle()
            onAllNodes(hasText("Enter a valid product name and selling price", substring = true)).assertCountEquals(0)

            // Typing ONLY the product name before touching price: STILL no invalid-price notice!
            val textFields = onAllNodes(hasSetTextAction())
            textFields[0].performTextInput("Mint Tea")
            waitForIdle()
            onAllNodes(hasText("Enter a valid product name and selling price", substring = true)).assertCountEquals(0)

            // Typing an invalid price (-5): NOW invalid-price notice appears!
            textFields[2].performTextInput("-5")
            waitForIdle()
            onNode(hasText("Enter a valid product name and selling price", substring = true)).performScrollTo().assertIsDisplayed()
        } finally {
            runOnUiThread { runtime.close() }
        }
    }

    // ── F-21: Quick Stock In — Helpers, Full Pipeline, Arabic Digits, RBAC ──

    @Test
    fun f21QuickStockInHelpersHandleArabicDigitsWarehouseDefaultCostAndReason() {
        assertEquals("50", normalizeQuickStockQuantity("٥٠", 0))
        assertEquals("12.500", normalizeQuickStockQuantity("١٢٫٥", 3))
        assertEquals("100", normalizeQuickStockQuantity("0100", 0))
        assertNull(normalizeQuickStockQuantity("0", 0))
        assertNull(normalizeQuickStockQuantity("-10", 0))
        assertNull(normalizeQuickStockQuantity("1.5", 0))

        assertEquals("0.00", normalizeQuickStockUnitCost(""))
        assertEquals("25.50", normalizeQuickStockUnitCost("٢٥٫٥"))
        assertNull(normalizeQuickStockUnitCost("-1"))
        assertEquals("1275.00", computeQuickStockTotalValue("50", "25.50"))
        assertEquals("31.88", computeQuickStockTotalValue("1.250", "25.50"))
        assertEquals("0.00", computeQuickStockTotalValue("50", "0.00"))

        assertEquals("quick_stock_in", sanitizeQuickStockReason(""))
        assertEquals("morning_delivery_4", sanitizeQuickStockReason("Morning Delivery #4!"))
        assertEquals("quick_stock_in", sanitizeQuickStockReason("شحنة صباحية"))

        val whOther = LocalRecord(
            LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1)),
            LocalText("Back Storage", "مخزن خلفي"),
            LocalText("Active", "نشط"),
        )
        val whMain = LocalRecord(
            LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1)),
            LocalText("Main Store", "المخزن الرئيسي"),
            LocalText("Active", "نشط"),
        )
        assertEquals(whMain.reference.id, selectDefaultQuickStockWarehouse(listOf(whOther, whMain))?.reference?.id)
    }

    @Test
    fun f21QuickStockInPipelineRunsApproveOpeningAndAckAndHandlesRepeatAndRbacDenial() = runBlocking {
        val skuId = DomainId.random()
        val skuRef = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1))
        val warehouseRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1))
        val supplierRef = LocalRecordReference(LocalRecordKind.SUPPLIER, DomainId.random(), Revision(1))
        val unitId = DomainId.random()

        // 1. First-time SKU -> RECEIVING_APPROVE(OPENING) -> STOCK_OPENING -> Ack
        val stagedActions = mutableListOf<LocalAction>()
        val ackedOps = mutableListOf<OperationId>()
        val firstTimeGateway = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            private var capturedAllocId: DomainId = DomainId.random()
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when {
                query.workflow == LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        LocalWorkflow.CATALOG,
                        listOf(LocalRecord(skuRef, LocalText("Iced Coffee", "قهوة مثلجة"), LocalText("Active", "نشط"))),
                        emptyList(),
                    ),
                )
                query.workflow == LocalWorkflow.INVENTORY && query.inventory == LocalInventorySection.QUANTITIES ->
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.INVENTORY, emptyList(), emptyList()))
                query.workflow == LocalWorkflow.INVENTORY && query.inventory == LocalInventorySection.OPENING -> {
                    val line = LocalInputLine(
                        DomainId.random(),
                        listOf(
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(capturedAllocId)),
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(warehouseRef.id)),
                            LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitId)),
                            LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.TRACKING, LocalScalarValue.Choice("QUANTITY")),
                            LocalScalarInput(LocalField.INSPECTION_REQUIRED, LocalScalarValue.Flag(false)),
                            LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(false)),
                        ),
                    )
                    val form = LocalActionForm(
                        action = LocalAction.STOCK_OPENING,
                        version = 1,
                        title = LocalText("Opening", "افتتاحي"),
                        fields = listOf(
                            LocalFormField.Scalar(LocalField.EXPECTED_BASIS_REVISION, LocalText("Rev", "Rev"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L)),
                            testLinesField(line),
                        ),
                    )
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.INVENTORY, emptyList(), listOf(form)))
                }
                else -> LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedActions += intent.action
                if (intent.action == LocalAction.RECEIVING_APPROVE) {
                    capturedAllocId = intent.lines.first().lineId
                }
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )
            }
            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("Applied", "تم التطبيق"))
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                ackedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
        }
        val firstOutcome = executeQuickStockIn(
            workflows = firstTimeGateway,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "٥٠",
            normalizedUnitCost = "10.00",
            reasonCode = "quick_stock_in",
        )
        val postedFirst = assertIs<QuickStockInOutcome.Posted>(firstOutcome)
        assertEquals("50", postedFirst.quantity)
        assertEquals(QuickStockInPath.OPENING, postedFirst.path)
        assertEquals(listOf(LocalAction.RECEIVING_APPROVE, LocalAction.STOCK_OPENING), stagedActions)
        assertEquals(2, ackedOps.size)

        // 2. Existing stocked SKU + active supplier -> RECEIVING_APPROVE(LOCAL_PURCHASE) -> RECEIPT_POST -> Ack
        val repeatActions = mutableListOf<LocalAction>()
        val repeatAcked = mutableListOf<OperationId>()
        val repeatGateway = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            private var capturedAllocId: DomainId = DomainId.random()
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when {
                query.workflow == LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.CATALOG, listOf(LocalRecord(skuRef, LocalText("Iced Coffee", "قهوة مثلجة"))), emptyList()),
                )
                query.workflow == LocalWorkflow.INVENTORY -> LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.INVENTORY, listOf(LocalRecord(skuRef, LocalText("Stock item", "صنف مخزون"))), emptyList()),
                )
                query.workflow == LocalWorkflow.RECEIVING -> {
                    val line = LocalInputLine(
                        DomainId.random(),
                        listOf(
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(capturedAllocId)),
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(warehouseRef.id)),
                            LocalScalarInput(LocalField.EXPECTED_ITEM_STORAGE_REVISION, LocalScalarValue.Integer(2L)),
                            LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(false)),
                        ),
                    )
                    val form = LocalActionForm(
                        action = LocalAction.RECEIPT_POST,
                        version = 1,
                        title = LocalText("Receive", "استلام"),
                        fields = listOf(
                            LocalFormField.Scalar(LocalField.EXPECTED_BASIS_REVISION, LocalText("Rev", "Rev"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L)),
                            testLinesField(line),
                        ),
                    )
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.RECEIVING, emptyList(), listOf(form)))
                }
                else -> LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }
            override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult =
                LocalReferenceResult.Available(
                    LocalReferencePage(query, listOf(LocalReferenceChoice(supplierRef, LocalText("Main Supplier", "مورد رئيسي")))),
                )
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                repeatActions += intent.action
                if (intent.action == LocalAction.RECEIVING_APPROVE) {
                    capturedAllocId = intent.lines.first().lineId
                }
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )
            }
            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("Applied", "تم التطبيق"))
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                repeatAcked += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
        }
        val repeatOutcome = executeQuickStockIn(
            workflows = repeatGateway,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "25",
            normalizedUnitCost = "0.00",
            reasonCode = "quick_stock_in",
        )
        val postedRepeat = assertIs<QuickStockInOutcome.Posted>(repeatOutcome)
        assertEquals("25", postedRepeat.quantity)
        assertEquals(QuickStockInPath.RECEIPT_POST, postedRepeat.path)
        assertEquals(listOf(LocalAction.RECEIVING_APPROVE, LocalAction.RECEIPT_POST), repeatActions)
        assertEquals(2, repeatAcked.size)

        // 3. RBAC denial on RECEIVING_APPROVE -> cleanly surfaces DENIED problem
        val deniedGateway = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.workflow) {
                LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.CATALOG, listOf(LocalRecord(skuRef, LocalText("Iced Coffee", "قهوة مثلجة"))), emptyList()),
                )
                LocalWorkflow.INVENTORY -> LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.INVENTORY, emptyList(), emptyList()))
                else -> LocalReadResult.Unavailable(LocalServiceProblem.DENIED)
            }
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                LocalStageResult.NotStaged(LocalServiceProblem.DENIED)
        }
        val deniedOutcome = executeQuickStockIn(
            workflows = deniedGateway,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "10",
            normalizedUnitCost = "0.00",
            reasonCode = "quick_stock_in",
        )
        assertEquals(QuickStockInOutcome.Problem(LocalServiceProblem.DENIED), deniedOutcome)
    }

    @Test
    fun f21QuickStockInCardUiAutoSelectsMainStoreAcceptsArabicQtyAndPostsStock() = runComposeUiTest {
        val skuId = DomainId.random()
        val skuRef = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1))
        val otherWhRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1))
        val mainWhRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1))
        val unitId = DomainId.random()
        var postedWarehouseId: DomainId? = null
        var postedCallbacks = 0

        val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            private var capturedAllocId: DomainId = DomainId.random()
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when {
                query.workflow == LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        LocalWorkflow.CATALOG,
                        listOf(
                            LocalRecord(
                                skuRef,
                                LocalText("Espresso Beans", "بن إسبريسو"),
                                LocalText("Active", "نشط"),
                                listOf(LocalRecordValue(LocalText("Code", "الرمز"), LocalText("ESP-01", "ESP-01"))),
                            ),
                        ),
                        emptyList(),
                    ),
                )
                query.workflow == LocalWorkflow.SETUP -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        LocalWorkflow.SETUP,
                        listOf(
                            LocalRecord(otherWhRef, LocalText("Annex", "ملحق"), LocalText("Active", "نشط")),
                            LocalRecord(mainWhRef, LocalText("Main Store", "المخزن الرئيسي"), LocalText("Active", "نشط")),
                        ),
                        emptyList(),
                    ),
                )
                query.workflow == LocalWorkflow.INVENTORY && query.inventory == LocalInventorySection.QUANTITIES ->
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.INVENTORY, emptyList(), emptyList()))
                query.workflow == LocalWorkflow.INVENTORY && query.inventory == LocalInventorySection.OPENING -> {
                    val line = LocalInputLine(
                        DomainId.random(),
                        listOf(
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(capturedAllocId)),
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(mainWhRef.id)),
                            LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitId)),
                            LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.TRACKING, LocalScalarValue.Choice("QUANTITY")),
                            LocalScalarInput(LocalField.INSPECTION_REQUIRED, LocalScalarValue.Flag(false)),
                            LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(false)),
                        ),
                    )
                    val form = LocalActionForm(
                        action = LocalAction.STOCK_OPENING,
                        version = 1,
                        title = LocalText("Opening", "افتتاحي"),
                        fields = listOf(
                            LocalFormField.Scalar(LocalField.EXPECTED_BASIS_REVISION, LocalText("Rev", "Rev"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L)),
                            testLinesField(line),
                        ),
                    )
                    LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.INVENTORY, emptyList(), listOf(form)))
                }
                else -> LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                if (intent.action == LocalAction.RECEIVING_APPROVE) {
                    capturedAllocId = intent.lines.first().lineId
                    postedWarehouseId = (intent.lines.first().values.first { it.field == LocalField.WAREHOUSE_ID }.value as LocalScalarValue.Reference).value.id
                }
                return LocalStageResult.Staged(LocalPendingOperation(intent.operationId, intent.action, LocalText("Stock", "مخزون")))
            }
            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("Applied", "تم التطبيق"))
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                LocalAcknowledgementResult.Acknowledged(operationId)
        }
        val session = testBranchSession(workflows = workflows)
        val runtime = runBlocking { testSignedInRuntime(session) }
        try {
            val token = runtime.navigator.token()
            setContent {
                PosTheme {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    ) {
                        LocalQuickStockInCard(
                            runtime = runtime,
                            token = token,
                            parentReady = true,
                            mayStartNew = true,
                            onStockPosted = { postedCallbacks++ },
                            onPendingRecovery = {},
                            onClose = {},
                        )
                    }
                }
            }
            waitUntil(timeoutMillis = 3_000) {
                onAllNodes(hasText("Espresso Beans · ESP-01")).fetchSemanticsNodes().isNotEmpty()
            }
            onNode(hasTestTag(PosTestTags.QUICK_STOCK_IN_QTY_INPUT)).performScrollTo().performTextInput("٥٠")
            waitForIdle()
            onNode(hasTestTag(PosTestTags.QUICK_STOCK_IN_SUBMIT_BUTTON)).performScrollTo().assertIsEnabled().performClick()
            waitUntil(timeoutMillis = 3_000) { postedCallbacks == 1 }
            assertEquals(mainWhRef.id, postedWarehouseId, "Must auto-select Main Store warehouse by default")
            onNode(hasText("Added 50 of Espresso Beans to Main Store.")).performScrollTo().assertIsDisplayed()
        } finally {
            runOnUiThread { runtime.close() }
        }
    }

    @Test
    fun f05LocalSessionEndedReconcilesInFlightAttachmentRotationAndLocksOutWhenNotCurrent() = runBlocking {
        val ownerId = DomainId.random()
        val gen1 = LocalSessionAttachmentKey(ownerId, 1L)
        val gen2 = LocalSessionAttachmentKey(ownerId, 2L)
        val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(gen1)
        val currentFlag = AtomicBoolean(true)
        val currentCalls = AtomicInteger(0)
        val display = SessionDisplayContext(
            actorId = DomainId.random(),
            companyId = DomainId.random(),
            branchId = DomainId.random(),
            actorName = "Cashier",
            companyName = "Test Co",
            branchName = "Main Branch",
            allowedAreas = setOf(AppArea.CASHIER, AppArea.STOCK),
        )
        val session = object : BranchUiSession {
            override val display = display
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> = attachmentFlow
            override val attachmentKey: LocalSessionAttachmentKey? get() = attachmentFlow.value
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override fun isCurrent(): Boolean = currentFlag.get()
            override suspend fun current(): LocalSessionCheckResult {
                currentCalls.incrementAndGet()
                return if (currentFlag.get()) LocalSessionCheckResult.Current(display, attachmentFlow.value)
                else LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED, attachmentFlow.value)
            }
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() = Unit
        }
        val runtime = testSignedInRuntime(session)
        try {
            assertEquals(SecurityRoot.BRANCH_WORKSPACE, runtime.navigator.state.value.root)
            // 1. Session rotates to gen 2 while an old gen 1 caller fires localSessionEnded(session)
            attachmentFlow.value = gen2
            runtime.localSessionEnded(session, LocalServiceProblem.SESSION_ENDED)
            delay(150)
            assertEquals(
                SecurityRoot.BRANCH_WORKSPACE,
                runtime.navigator.state.value.root,
                "In-flight attachment rotation must reconcile cleanly without locking out live session",
            )
            assertFalse(runtime.presentation.value.locallyLocked)
            assertTrue(currentCalls.get() >= 1)

            // 2. When session is genuinely no longer current, localSessionEnded MUST fail closed immediately
            currentFlag.set(false)
            runtime.localSessionEnded(session, LocalServiceProblem.SESSION_ENDED)
            assertEquals(SecurityRoot.BOOTSTRAP, runtime.navigator.state.value.root)
            assertTrue(runtime.presentation.value.locallyLocked)
        } finally {
            runtime.close()
        }
    }

    @Test
    fun f05AcceptLocalSessionCheckFailsClosedImmediatelyWithoutLoopOnInvariantViolationsWhileCurrent() = runBlocking {
        // Verify principal mismatch, owner/generation rollback, and draft-epoch rollback all fail closed
        // immediately (zero infinite reconciliation loop) even when session.isCurrent() remains true.
        val baseActor = DomainId.random()
        val companyId = DomainId.random()
        val branchId = DomainId.random()
        val ownerId = DomainId.random()
        val baseDisplay = SessionDisplayContext(
            actorId = baseActor,
            companyId = companyId,
            branchId = branchId,
            actorName = "Cashier",
            companyName = "Test Co",
            branchName = "Main Branch",
            allowedAreas = setOf(AppArea.CASHIER, AppArea.STOCK),
            localDraftEpochs = LocalSessionDraftEpochs(general = 5L, cashier = 5L),
        )

        data class ViolationCase(
            val name: String,
            val nextAttachment: LocalSessionAttachmentKey,
            val nextDisplay: SessionDisplayContext,
        )

        val cases = listOf(
            ViolationCase(
                name = "principal_mismatch",
                nextAttachment = LocalSessionAttachmentKey(ownerId, 3L),
                nextDisplay = baseDisplay.copy(actorId = DomainId.random()),
            ),
            ViolationCase(
                name = "foreign_owner_id",
                nextAttachment = LocalSessionAttachmentKey(DomainId.random(), 3L),
                nextDisplay = baseDisplay,
            ),
            ViolationCase(
                name = "generation_rollback",
                nextAttachment = LocalSessionAttachmentKey(ownerId, 1L),
                nextDisplay = baseDisplay,
            ),
            ViolationCase(
                name = "draft_epoch_rollback",
                nextAttachment = LocalSessionAttachmentKey(ownerId, 3L),
                nextDisplay = baseDisplay.copy(localDraftEpochs = LocalSessionDraftEpochs(general = 4L, cashier = 5L)),
            ),
        )

        for (case in cases) {
            val initialAttachment = LocalSessionAttachmentKey(ownerId, 2L)
            val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(initialAttachment)
            val currentCalls = AtomicInteger(0)
            var activeDisplay = baseDisplay
            val session = object : BranchUiSession {
                override val display get() = activeDisplay
                override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> = attachmentFlow
                override val attachmentKey: LocalSessionAttachmentKey? get() = attachmentFlow.value
                override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
                override fun isCurrent(): Boolean = true
                override suspend fun current(): LocalSessionCheckResult {
                    val count = currentCalls.incrementAndGet()
                    assertTrue(count <= 4, "${case.name}: detected infinite reconciliation loop (calls=$count)")
                    return LocalSessionCheckResult.Current(activeDisplay, attachmentFlow.value)
                }
                override suspend fun mayRestore(route: AppRoute): Boolean = true
                override fun close() = Unit
            }
            val runtime = testSignedInRuntime(session)
            try {
                assertEquals(SecurityRoot.BRANCH_WORKSPACE, runtime.navigator.state.value.root)
                activeDisplay = case.nextDisplay
                attachmentFlow.value = case.nextAttachment
                // Also fire external localSessionEnded on non-monotonic / foreign owner cases
                runtime.localSessionEnded(session, LocalServiceProblem.SESSION_ENDED)
                delay(150)
                assertEquals(
                    SecurityRoot.BOOTSTRAP,
                    runtime.navigator.state.value.root,
                    "${case.name}: must fail closed immediately to BOOTSTRAP",
                )
                assertTrue(runtime.presentation.value.locallyLocked, "${case.name}: must set locallyLocked=true")
                assertTrue(currentCalls.get() <= 2, "${case.name}: must not spin on session.current() (calls=${currentCalls.get()})")
            } finally {
                runtime.close()
            }
        }
    }

    @Test
    fun f21QuickStockInRendersLocalizedArabicDeniedCopyWarehouseRefFallbackAndNoWarehouseCode() = runComposeUiTest {
        val skuRef = LocalRecordReference(LocalRecordKind.SKU, DomainId.random(), Revision(1))
        val fallbackWhRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1))
        var returnWarehouses = true
        val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when {
                query.workflow == LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        LocalWorkflow.CATALOG,
                        listOf(LocalRecord(skuRef, LocalText("Matcha Latte", "لاتيه ماتشا"), LocalText("Active", "نشط"))),
                        emptyList(),
                    ),
                )
                // Simulate employee without SETUP read permission: SETUP read is DENIED,
                // so card must fall back to workflows.references(WAREHOUSE)!
                query.workflow == LocalWorkflow.SETUP -> LocalReadResult.Unavailable(LocalServiceProblem.DENIED)
                query.workflow == LocalWorkflow.INVENTORY -> LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.INVENTORY, emptyList(), emptyList()),
                )
                else -> LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }
            override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult =
                if (query.source.kind == LocalRecordKind.WAREHOUSE && returnWarehouses) {
                    LocalReferenceResult.Available(
                        LocalReferencePage(
                            query,
                            listOf(LocalReferenceChoice(fallbackWhRef, LocalText("Main Store", "المخزن الرئيسي"))),
                        ),
                    )
                } else {
                    LocalReferenceResult.Available(LocalReferencePage(query, emptyList()))
                }
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                LocalStageResult.NotStaged(LocalServiceProblem.DENIED)
        }
        val session = testBranchSession(workflows = workflows)
        val runtime = runBlocking { testSignedInRuntime(session) }
        try {
            val token = runtime.navigator.token()
            runOnUiThread { runtime.changeLanguage(AppLanguage.ARABIC) }
            setContent {
                PosTheme {
                    CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ARABIC) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            LocalQuickStockInCard(
                                runtime = runtime,
                                token = token,
                                parentReady = true,
                                mayStartNew = true,
                                onStockPosted = {},
                                onPendingRecovery = {},
                                onClose = {},
                            )
                        }
                    }
                }
            }
            // Wait for product + fallback warehouse reference to load
            waitUntil(timeoutMillis = 3_000) {
                onAllNodes(hasText("المخزن الرئيسي", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            // Submit with quantity -> stage returns DENIED -> must render localized Arabic permission text + POS-STK-004,
            // NEVER "تعذر تحميل المنتجات" and NEVER raw English "denied"!
            onNode(hasTestTag(PosTestTags.QUICK_STOCK_IN_QTY_INPUT)).performScrollTo().performTextInput("10")
            waitForIdle()
            onNode(hasTestTag(PosTestTags.QUICK_STOCK_IN_SUBMIT_BUTTON)).performScrollTo().performClick()
            waitUntil(timeoutMillis = 3_000) {
                onAllNodes(hasText("POS-STK-004", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                onAllNodes(hasText("تعذر تحميل المنتجات", substring = true)).fetchSemanticsNodes().isEmpty(),
                "Submit DENIED must never reuse catalog load failure copy",
            )
            assertTrue(
                onAllNodes(hasText("denied", substring = true, ignoreCase = true)).fetchSemanticsNodes().isEmpty(),
                "Arabic submit error must never interpolate raw English enum name",
            )
        } finally {
            runOnUiThread { runtime.close() }
        }
    }

    @Test
    fun f21QuickStockInNoWarehousesShowsPosStk001NeverPosStk008() = runComposeUiTest {
        val skuRef = LocalRecordReference(LocalRecordKind.SKU, DomainId.random(), Revision(1))
        val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.workflow) {
                LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        LocalWorkflow.CATALOG,
                        listOf(LocalRecord(skuRef, LocalText("Water", "ماء"), LocalText("Active", "نشط"))),
                        emptyList(),
                    ),
                )
                LocalWorkflow.SETUP -> LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.SETUP, emptyList(), emptyList()))
                else -> LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }
            override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult =
                LocalReferenceResult.Available(LocalReferencePage(query, emptyList()))
        }
        val session = testBranchSession(workflows = workflows)
        val runtime = runBlocking { testSignedInRuntime(session) }
        try {
            val token = runtime.navigator.token()
            setContent {
                PosTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        LocalQuickStockInCard(
                            runtime = runtime,
                            token = token,
                            parentReady = true,
                            mayStartNew = true,
                            onStockPosted = {},
                            onPendingRecovery = {},
                            onClose = {},
                        )
                    }
                }
            }
            waitUntil(timeoutMillis = 3_000) {
                onAllNodes(hasText("POS-STK-001", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                onAllNodes(hasText("POS-STK-008", substring = true)).fetchSemanticsNodes().isEmpty(),
                "Missing warehouse must show POS-STK-001, never fall through to POS-STK-008",
            )
        } finally {
            runOnUiThread { runtime.close() }
        }
    }

    // ── Shared Minimal Test Fixtures ────────────────────────────────────────

    private fun testBranchSession(
        workflows: LocalWorkflowGateway = UnavailableLocalWorkflows,
        companyCatalog: LocalCompanyCatalogGateway = UnavailableLocalCompanyCatalog,
        setupClosure: LocalSetupClosureUiGateway = UnavailableLocalSetupClosure,
        attachment: LocalSessionAttachmentKey? = null,
        allowedAreas: Set<AppArea> = setOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.STOCK, AppArea.CATALOG, AppArea.SETUP, AppArea.PEOPLE),
        onCurrent: () -> Unit = {},
        onRefresh: () -> Unit = {},
    ): BranchUiSession {
        val display = SessionDisplayContext(
            actorId = DomainId.random(),
            companyId = DomainId.random(),
            branchId = DomainId.random(),
            actorName = "Owner",
            companyName = "Test Co",
            branchName = "Main Branch",
            allowedAreas = allowedAreas,
        )
        val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        val attachmentFlow = attachment?.let { MutableStateFlow<LocalSessionAttachmentKey?>(it) }
        return object : BranchUiSession {
            override val display: SessionDisplayContext = display
            override val attachmentKey: LocalSessionAttachmentKey? = attachment
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?>? = attachmentFlow
            override val lifecycle: StateFlow<LocalSessionLifecycle> = lifecycleFlow
            override val workflows: LocalWorkflowGateway = workflows
            override val companyCatalog: LocalCompanyCatalogGateway = companyCatalog
            override val setupClosure: LocalSetupClosureUiGateway = setupClosure
            override fun isCurrent(): Boolean = true
            override suspend fun current(): LocalSessionCheckResult {
                onCurrent()
                return LocalSessionCheckResult.Current(display, attachment)
            }
            override suspend fun refresh(): LocalSessionCheckResult {
                onRefresh()
                return LocalSessionCheckResult.Current(display, attachment)
            }
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() = Unit
        }
    }

    private suspend fun testSignedInRuntime(session: BranchUiSession): UkkeraRuntime {
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                        SignInResult.Authenticated(session)
                },
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        )
        runtime.openSignIn(company = false, runtime.navigator.token())
        runtime.signIn("owner", "secret".toCharArray(), runtime.navigator.token())
        return runtime
    }

    private fun testLinesField(line: LocalInputLine): LocalFormField.Lines =
        LocalFormField.Lines(
            field = LocalField.LINES,
            label = LocalText("Lines", "سطور"),
            columns = line.values.map { input ->
                val kind = when (input.value) {
                    is LocalScalarValue.Identifier -> LocalInputKind.IDENTIFIER
                    is LocalScalarValue.Reference -> LocalInputKind.REFERENCE
                    is LocalScalarValue.Integer -> LocalInputKind.INTEGER
                    is LocalScalarValue.Decimal -> LocalInputKind.DECIMAL
                    is LocalScalarValue.Flag -> LocalInputKind.CHECKBOX
                    is LocalScalarValue.Choice -> LocalInputKind.CHOICE
                    else -> LocalInputKind.TEXT
                }
                LocalFormField.Scalar(
                    field = input.field,
                    label = LocalText(input.field.name, input.field.name),
                    kind = kind,
                    choices = (input.value as? LocalScalarValue.Choice)?.let {
                        listOf(LocalChoice(it.code, LocalText(it.code, it.code)))
                    }.orEmpty(),
                    references = (input.value as? LocalScalarValue.Reference)?.let {
                        listOf(LocalReferenceChoice(it.value, LocalText(it.value.id.value, it.value.id.value)))
                    }.orEmpty(),
                )
            },
            initialLines = listOf(line),
        )

    private fun entryViewModelFor(runtime: UkkeraRuntime, token: com.ukkera.pos.app.navigation.NavigationToken): EntryViewModel {
        val root = runtime.rootScope
        val entryId = token.entryId
        val factory = viewModelFactory {
            initializer { root.koinScope.get<EntryViewModel> { parametersOf(entryId) } }
        }
        return ViewModelProvider.create(root.viewModelStore, factory)["entry-$entryId", EntryViewModel::class]
    }
}
