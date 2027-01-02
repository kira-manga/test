@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.ukkera.pos.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalActionForm
import com.ukkera.pos.app.LocalAdministrationPendingResult
import com.ukkera.pos.app.LocalAdministrationResult
import com.ukkera.pos.app.LocalAdministrationUiGateway
import com.ukkera.pos.app.LocalBranchReportAmount
import com.ukkera.pos.app.LocalBranchReportDocument
import com.ukkera.pos.app.LocalBranchReportPage
import com.ukkera.pos.app.LocalBranchReportQuery
import com.ukkera.pos.app.LocalBranchReportSection
import com.ukkera.pos.app.LocalBranchWholePeriodSummary
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalEmployeePolicyUpdateResult
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalInputKind
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPendingResult
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalReferenceChoice
import com.ukkera.pos.app.LocalReferencePage
import com.ukkera.pos.app.LocalReferenceQuery
import com.ukkera.pos.app.LocalReferenceResult
import com.ukkera.pos.app.LocalRoleTemplateListResult
import com.ukkera.pos.app.LocalRoleTemplateWriteResult
import com.ukkera.pos.app.LocalRoleTemplatesAndPoliciesUiGateway
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionLifecycle
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupLanView
import com.ukkera.pos.app.setup.LocalSetupNativeView
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.training.OwnerOnboardingVisualCard
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.app.training.TrainingCurriculum
import com.ukkera.pos.app.training.TrainingHubTestTags
import com.ukkera.pos.app.training.TrainingModuleId
import com.ukkera.pos.app.training.TrainingVisualKind
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchRoleTemplateDefaultsV1
import com.ukkera.pos.security.BranchRoleTemplateV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAccountSummary
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalAdministrationView
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/**
 * Wave 18 automated unit, Compose UI, and multi-viewport bilingual screenshot suite covering:
 * 1. Master automatic live refresh (`branchChangeSequence` -> `branchDataVersion` -> in-place resume refresh without clearing `page = null`)
 * 2. Owner Onboarding Wizard auto-trigger predicate (Owner on Master vs Cashier / remote Client / Training / completed)
 *    + Solo & Team walkthrough (Steps 1-4) + Settings `StoreModeAndOnboardingCard`
 * 3. Updated 10-module / 39-step / 72-anchor Spotlight Training curriculum & `OwnerOnboardingVisualCard` (EN & AR)
 * 4. High-res multi-viewport bilingual screenshot capture (Desktop 1280x800 + Phone 412x915, EN LTR & AR RTL)
 *    when `-Dpos.captureWave18Screenshots=<dir>` is provided (never commits PNGs to git).
 */
class Wave18OverhaulOnboardingAndScreenshotTest {

    private val desktopW = 1280
    private val desktopH = 800
    private val phoneW = 412
    private val phoneH = 915

    private val orgId = DomainId("18000000-0000-4000-8000-000000000001")
    private val companyId = DomainId("18000000-0000-4000-8000-000000000002")
    private val branchId = DomainId("18000000-0000-4000-8000-000000000003")
    private val actorId = DomainId("18000000-0000-4000-8000-000000000010")
    private val drawerId = DomainId("18000000-0000-4000-8000-000000000020")
    private val safeId = DomainId("18000000-0000-4000-8000-000000000021")
    private val supplierId = DomainId("18000000-0000-4000-8000-000000000030")
    private val sku1Id = DomainId("18000000-0000-4000-8000-000000000041")
    private val cashSessionId = DomainId("18000000-0000-4000-8000-000000000051")
    private val sale1Id = DomainId("18000000-0000-4000-8000-000000000061")
    private val observedAt = UtcInstant.parseCanonical("2026-12-31T14:30:00Z")

    private val uuidRegex = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

    private fun configuredScreenshotDir(): Path? {
        val configured = System.getProperty("pos.captureWave18Screenshots")
            ?.takeIf { it.isNotBlank() }
            ?: System.getenv("POS_WAVE18_SCREENSHOT_DIR")?.takeIf { it.isNotBlank() }
            ?: return null
        val dir = Path.of(configured)
        Files.createDirectories(dir)
        return dir
    }

    private fun ComposeUiTest.settleUi() {
        waitForIdle()
        Thread.sleep(70)
        waitForIdle()
    }

    private fun collectAllVisibleStrings(roots: List<SemanticsNode>): List<String> {
        val out = mutableListOf<String>()
        fun visit(node: SemanticsNode) {
            if (node.config.contains(SemanticsProperties.Text)) {
                node.config[SemanticsProperties.Text].forEach { out += it.text }
            }
            if (node.config.contains(SemanticsProperties.EditableText)) {
                out += node.config[SemanticsProperties.EditableText].text
            }
            if (node.config.contains(SemanticsProperties.ContentDescription)) {
                node.config[SemanticsProperties.ContentDescription].forEach { out += it }
            }
            node.children.forEach(::visit)
        }
        roots.forEach(::visit)
        return out
    }

    private fun ComposeUiTest.assertZeroRawUuids(contextLabel: String) {
        val roots = onAllNodes(isRoot()).fetchSemanticsNodes()
        val allStrings = collectAllVisibleStrings(roots)
        assertTrue(allStrings.isNotEmpty(), "$contextLabel: expected rendered semantics strings")
        val uuidLeaks = allStrings.filter { uuidRegex.containsMatchIn(it) }
        assertTrue(
            uuidLeaks.isEmpty(),
            "$contextLabel: raw UUID leaked into everyday UI: ${uuidLeaks.take(5)}",
        )
    }

    private fun ComposeUiTest.captureVerifiedPngIfEnabled(
        dir: Path?,
        fileName: String,
        expectedWidth: Int,
        expectedHeight: Int,
    ) {
        if (dir == null) return
        waitForIdle()
        val roots = onAllNodes(isRoot())
        val fetched = roots.fetchSemanticsNodes()
        val windowIndex = fetched.indexOfFirst { it.size.width == expectedWidth && it.size.height == expectedHeight }
            .takeIf { it >= 0 } ?: 0
        val awtImage = roots[windowIndex].captureToImage().toAwtImage()
        assertEquals(expectedWidth, awtImage.width, "$fileName width mismatch")
        assertEquals(expectedHeight, awtImage.height, "$fileName height mismatch")

        val distinctColors = HashSet<Int>()
        val step = if (expectedWidth < 500) 16 else 32
        var y = 12
        while (y < expectedHeight) {
            var x = 12
            while (x < expectedWidth) {
                distinctColors.add(awtImage.getRGB(x, y))
                x += step
            }
            y += step
        }
        assertTrue(
            distinctColors.size >= 4,
            "$fileName appears blank or flat (only ${distinctColors.size} distinct sampled colors)",
        )

        val baos = ByteArrayOutputStream()
        assertTrue(ImageIO.write(awtImage, "png", baos), "PNG encoding failed for $fileName")
        val pngBytes = baos.toByteArray()
        assertTrue(pngBytes.size > 4_096, "$fileName PNG unexpectedly small (${pngBytes.size} bytes)")
        Files.write(dir.resolve(fileName), pngBytes)
    }

    // -----------------------------------------------------------------------
    // 1. Master Automatic Live Refresh
    // -----------------------------------------------------------------------

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun masterBranchChangeSequenceIncrementsBranchDataVersionAndRefreshesPausedTabInPlace() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val branchChangeSeq = MutableStateFlow(0L)
            val readCount = AtomicInteger(0)
            val secondReadGate = CompletableDeferred<Unit>()
            val sku1 = DomainId("18000000-0000-4000-8000-000000009001")

            val workflows = object : LocalWorkflowGateway {
                override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                    val call = readCount.incrementAndGet()
                    if (call == 2) {
                        secondReadGate.await()
                    }
                    val label = if (call == 1) "Arabica Beans — 10 kg" else "Arabica Beans — 25 kg"
                    return LocalReadResult.Available(
                        LocalWorkflowPage(
                            workflow = query.workflow,
                            records = listOf(
                                LocalRecord(
                                    reference = LocalRecordReference(LocalRecordKind.SKU, sku1, Revision(call.toLong())),
                                    title = LocalText(label, label),
                                    status = LocalText("IN_STOCK", "متوفر"),
                                ),
                            ),
                            forms = emptyList(),
                        ),
                    )
                }

                override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                    LocalStageResult.NotStaged(LocalServiceProblem.NOT_IMPLEMENTED)

                override suspend fun submit(operationId: OperationId): LocalOperationResult =
                    LocalOperationResult.Unresolved(operationId, LocalServiceProblem.NOT_IMPLEMENTED)

                override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                    LocalAcknowledgementResult.Acknowledged(operationId)

                override suspend fun pending(cursor: String?): LocalPendingResult =
                    LocalPendingResult.Available(emptyList(), null)

                override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                    LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            }

            val display = SessionDisplayContext(
                actorId = actorId,
                companyId = companyId,
                branchId = branchId,
                actorName = "Nadia (Owner)",
                companyName = "Ukkera Roasters",
                branchName = "Maadi Flagship",
                branchCurrency = Currency.EGP,
                allowedAreas = setOf(AppArea.CASHIER, AppArea.STOCK, AppArea.ORDERS),
            )
            val session = object : BranchUiSession {
                override val display = display
                override val workflows = workflows
                override val lifecycle: StateFlow<LocalSessionLifecycle> = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
                override val branchChangeSequence: StateFlow<Long> = branchChangeSeq.asStateFlow()
                override fun isCurrent(): Boolean = true
                override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
                override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
                override suspend fun mayRestore(route: AppRoute): Boolean = true
                override fun close() = Unit
            }
            val branchGateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
            }
            val runtime = UkkeraRuntime(
                AppDependencies(
                    branchGateway = branchGateway,
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                ),
            )
            val monitorJob = launch {
                // Start after sign-in completes below
                awaitCancellation()
            }
            monitorJob.cancel()

            try {
                runtime.openSignIn(company = false, runtime.navigator.token())
                runtime.signIn("nadia", "Ukkera#2026".toCharArray(), runtime.navigator.token())
                runCurrent()
                assertEquals(SecurityRoot.BRANCH_WORKSPACE, runtime.navigator.state.value.root)

                val sessionMonitor = launch { runtime.monitorAuthenticatedSession() }
                runCurrent()

                runtime.selectPrimaryArea(AppArea.STOCK, runtime.navigator.token())
                runCurrent()
                val stockToken = runtime.navigator.token()
                val controller = LocalWorkflowController(runtime, session, stockToken, this)
                controller.activate(LocalWorkflow.INVENTORY, destination = AppRoute.Stock)
                runCurrent()

                assertEquals(1, readCount.get(), "Expected initial Stock read")
                assertEquals(
                    "Arabica Beans — 10 kg",
                    controller.state.value.page?.records?.singleOrNull()?.title?.english,
                )

                // Pause Stock tab as if user switched to another workspace tab
                controller.pauseForBackground()
                val versionBeforeMutation = runtime.branchDataVersion.value

                // Master commits a mutation on another device/tab -> branchChangeSequence advances
                branchChangeSeq.value = 1L
                runCurrent()
                assertTrue(
                    runtime.branchDataVersion.value > versionBeforeMutation,
                    "UkkeraRuntime.branchDataVersion must increment when session.branchChangeSequence emits",
                )

                // Resume the paused Stock tab: in-place refresh starts WITHOUT clearing page = null!
                controller.activate(LocalWorkflow.INVENTORY, destination = AppRoute.Stock)
                runCurrent()

                assertEquals(2, readCount.get(), "Paused stale tab must trigger an automatic in-place refresh on resume")
                val retainedDuringRefresh = controller.state.value.page
                assertNotNull(
                    retainedDuringRefresh,
                    "In-place refresh MUST keep existing page visible (not clear page = null)",
                )
                assertEquals(
                    "Arabica Beans — 10 kg",
                    retainedDuringRefresh.records.single().title.english,
                )

                // Complete read #2 -> updated page seamlessly replaces the retained page
                secondReadGate.complete(Unit)
                runCurrent()
                assertEquals(
                    "Arabica Beans — 25 kg",
                    controller.state.value.page?.records?.singleOrNull()?.title?.english,
                )

                controller.close()
                sessionMonitor.cancel()
            } finally {
                runtime.close()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    // -----------------------------------------------------------------------
    // 2. Owner Onboarding Auto-Trigger Predicate + Solo/Team Walkthrough + Settings Card
    // -----------------------------------------------------------------------

    @Test
    fun ownerOnboardingAutoTriggerPredicateMatrix() {
        val ownerAreas = setOf(
            AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK,
            AppArea.CATALOG, AppArea.PURCHASING, AppArea.REPORTS, AppArea.PEOPLE,
            AppArea.DEVICES, AppArea.SETUP,
        )
        val cashierAreas = setOf(AppArea.CASHIER, AppArea.DRAWER, AppArea.ORDERS)

        // Case 1: Fresh Owner on Master -> MUST auto-trigger wizard
        renderLiveApp(
            width = desktopW,
            height = desktopH,
            language = AppLanguage.ENGLISH,
            allowedAreas = ownerAreas,
            remoteMasterClient = false,
            setupView = freshMasterSetupView(ownerOnboardingCompleted = false),
        ) { _, _ ->
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("owner-onboarding-wizard-overlay").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("owner-onboarding-wizard-overlay").assertIsDisplayed()
            onNodeWithTag("onboarding-step-mode").assertIsDisplayed()
        }

        // Case 2: Cashier on Master -> MUST NOT auto-trigger wizard
        renderLiveApp(
            width = desktopW,
            height = desktopH,
            language = AppLanguage.ENGLISH,
            allowedAreas = cashierAreas,
            remoteMasterClient = false,
            setupView = freshMasterSetupView(ownerOnboardingCompleted = false),
        ) { _, _ ->
            settleUi()
            onNodeWithTag("owner-onboarding-wizard-overlay").assertDoesNotExist()
        }

        // Case 3: Remote Client -> MUST NOT auto-trigger wizard
        renderLiveApp(
            width = desktopW,
            height = desktopH,
            language = AppLanguage.ENGLISH,
            allowedAreas = ownerAreas,
            remoteMasterClient = true,
            setupView = freshMasterSetupView(ownerOnboardingCompleted = false),
        ) { _, _ ->
            settleUi()
            onNodeWithTag("owner-onboarding-wizard-overlay").assertDoesNotExist()
        }

        // Case 4: Training Sandbox -> MUST NOT auto-trigger wizard
        runDesktopComposeUiTest(width = desktopW, height = desktopH) {
            val setupCtrl = Wave18FakeSetupController(freshMasterSetupView(ownerOnboardingCompleted = false))
            val runtime = UkkeraRuntime(AppDependencies(platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            try {
                runOnUiThread {
                    runtime.changeLanguage(AppLanguage.ENGLISH)
                    runtime.openTraining(company = false, token = runtime.navigator.token())
                }
                setContent { UkkeraApp(runtime, localSetupController = setupCtrl) }
                waitUntil(timeoutMillis = 8_000) { runtime.navigator.state.value.isWorkspace }
                settleUi()
                onNodeWithTag("owner-onboarding-wizard-overlay").assertDoesNotExist()
            } finally {
                runOnUiThread { runtime.close() }
            }
        }

        // Case 5: Already-completed store -> MUST NOT auto-trigger wizard
        renderLiveApp(
            width = desktopW,
            height = desktopH,
            language = AppLanguage.ENGLISH,
            allowedAreas = ownerAreas,
            remoteMasterClient = false,
            setupView = freshMasterSetupView(ownerOnboardingCompleted = true),
        ) { _, _ ->
            settleUi()
            onNodeWithTag("owner-onboarding-wizard-overlay").assertDoesNotExist()
        }
    }

    @Test
    fun ownerOnboardingWizardWalkthroughTeamAndSoloAndSettingsStoreModeCard() {
        val ownerAreas = setOf(
            AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK,
            AppArea.CATALOG, AppArea.PURCHASING, AppArea.REPORTS, AppArea.PEOPLE,
            AppArea.DEVICES, AppArea.SETUP,
        )

        // Part A: Team Mode 4-step walkthrough -> completes onboarding -> verifies Settings StoreModeAndOnboardingCard & Re-open!
        renderLiveApp(
            width = desktopW,
            height = desktopH,
            language = AppLanguage.ENGLISH,
            allowedAreas = ownerAreas,
            remoteMasterClient = false,
            setupView = freshMasterSetupView(
                mode = LocalBranchOperatingMode.SOLO,
                ownerOnboardingCompleted = false,
            ),
            includeInitialSupplier = false,
        ) { runtime, setupCtrl ->
            // Step 1: Solo vs Team Mode
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("onboarding-step-mode").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("onboarding-mode-solo").assertIsDisplayed()
            onNodeWithTag("onboarding-mode-team").assertIsDisplayed().performClick()
            onNodeWithTag("onboarding-step1-continue").performScrollTo().performClick()

            // Step 2: Cash Safe & Drawer
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("onboarding-step-cash").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(LocalBranchOperatingMode.TEAM, setupCtrl.state.value.branchOperatingMode)
            onNodeWithText("Also set up a Store Safe for cash drops").performScrollTo().performClick()
            settleUi()
            onNodeWithText("Store Safe Name").performScrollTo().assertIsDisplayed()
            onNodeWithTag("onboarding-step2-verify").performScrollTo().performClick()

            // Step 3: Initial Supplier (empty initially -> 1-tap Create Default Supplier -> Continue)
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("onboarding-step-supplier").fetchSemanticsNodes().isNotEmpty()
            }
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("onboarding-create-default-supplier").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("onboarding-create-default-supplier").performScrollTo().performClick()
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithText("Supplier Ready").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("onboarding-step3-continue").performScrollTo().performClick()

            // Step 4: Team Setup (Team Mode only)
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("onboarding-step-team").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("onboarding-pair-device-btn").performScrollTo().assertIsDisplayed()
            onNodeWithTag("onboarding-finish-btn").performScrollTo().performClick()

            waitUntil(timeoutMillis = 8_000) {
                setupCtrl.state.value.ownerOnboardingCompleted &&
                    onAllNodesWithTag("owner-onboarding-wizard-overlay").fetchSemanticsNodes().isEmpty()
            }
            assertEquals(LocalBranchOperatingMode.TEAM, setupCtrl.completedMode)

            // Navigate to Settings -> verify StoreModeAndOnboardingCard (switch Solo <-> Team + Re-open Wizard)
            runOnUiThread { runtime.selectPrimaryArea(AppArea.SETUP, runtime.navigator.token()) }
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("settings-store-mode-card").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("settings-mode-solo").performScrollTo().performClick()
            settleUi()
            assertEquals(LocalBranchOperatingMode.SOLO, setupCtrl.state.value.branchOperatingMode)
            onNodeWithTag("settings-mode-team").performScrollTo().performClick()
            settleUi()
            assertEquals(LocalBranchOperatingMode.TEAM, setupCtrl.state.value.branchOperatingMode)

            // Re-open Owner Onboarding Wizard from Settings card
            onNodeWithTag("settings-reopen-onboarding-btn").performScrollTo().performClick()
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("owner-onboarding-wizard-overlay").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("onboarding-close-btn").assertIsDisplayed().performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithTag("owner-onboarding-wizard-overlay").fetchSemanticsNodes().isEmpty()
            }
        }

        // Part B: Solo Mode 3-step walkthrough finishes directly from Step 3 without Step 4
        renderLiveApp(
            width = desktopW,
            height = desktopH,
            language = AppLanguage.ENGLISH,
            allowedAreas = ownerAreas,
            remoteMasterClient = false,
            setupView = freshMasterSetupView(
                mode = LocalBranchOperatingMode.TEAM,
                ownerOnboardingCompleted = false,
            ),
            includeInitialSupplier = true,
        ) { _, setupCtrl ->
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("onboarding-step-mode").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("onboarding-mode-solo").performClick()
            onNodeWithTag("onboarding-step1-continue").performScrollTo().performClick()

            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("onboarding-step-cash").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("onboarding-step2-verify").performScrollTo().performClick()

            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("onboarding-step-supplier").fetchSemanticsNodes().isNotEmpty() &&
                    onAllNodesWithText("Finish & Open Cashier").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("onboarding-step3-continue").performScrollTo().performClick()
            waitUntil(timeoutMillis = 8_000) {
                setupCtrl.state.value.ownerOnboardingCompleted &&
                    onAllNodesWithTag("owner-onboarding-wizard-overlay").fetchSemanticsNodes().isEmpty()
            }
            assertEquals(LocalBranchOperatingMode.SOLO, setupCtrl.completedMode)
        }
    }

    // -----------------------------------------------------------------------
    // 3. Updated 10-Module / 39-Step / 72-Anchor Spotlight Training Curriculum
    // -----------------------------------------------------------------------

    @Test
    fun spotlightTrainingCurriculumHasTenModulesThirtyNineStepsSeventyTwoAnchorsAndRendersOnboardingCard() {
        // Verify 72 unique canonical TrainingAnchorIds
        assertEquals(72, TrainingAnchorIds.all.size, "Expected exactly 72 canonical TrainingAnchorIds")
        TrainingAnchorIds.all.forEach { anchor ->
            assertTrue(anchor.isNotBlank(), "Anchor ID must not be blank")
            assertTrue(anchor.startsWith("training."), "Anchor ID must use 'training.' namespace: $anchor")
        }

        // Verify 10 modules & 39 unique steps with valid anchorId / fallbackAnchorIds
        val modules = TrainingCurriculum.modules
        assertEquals(10, modules.size, "Expected 10 Guided Training modules")
        assertEquals((1..10).toList(), modules.map { it.number }, "Module numbers must be 1..10")

        val allSteps = modules.flatMap { it.steps }
        assertEquals(39, allSteps.size, "Expected exactly 39 Spotlight training steps across 10 modules")
        assertEquals(
            39,
            allSteps.map { it.id }.toSet().size,
            "All 39 training step IDs must be unique",
        )

        allSteps.forEach { step ->
            step.anchorId?.let { primary ->
                assertTrue(
                    primary in TrainingAnchorIds.all,
                    "Step ${step.id} has unknown primary anchorId=$primary",
                )
            }
            step.fallbackAnchorIds.forEach { fb ->
                assertTrue(
                    fb in TrainingAnchorIds.all,
                    "Step ${step.id} has unknown fallbackAnchorId=$fb",
                )
            }
        }

        // Verify M01 Step 4 uses OWNER_ONBOARDING_FLOW visual diagram
        val m01OnboardingStep = TrainingCurriculum.moduleById(TrainingModuleId.M01_GETTING_STARTED)
            .steps
            .firstOrNull { it.id == "m01_s04_owner_onboarding" }
        assertNotNull(m01OnboardingStep, "M01 must contain m01_s04_owner_onboarding step")
        assertEquals(TrainingVisualKind.OWNER_ONBOARDING_FLOW, m01OnboardingStep.visualKind)

        // Render OwnerOnboardingVisualCard cleanly in EN (LTR) & AR (RTL)
        for (lang in listOf(AppLanguage.ENGLISH, AppLanguage.ARABIC)) {
            val ar = lang == AppLanguage.ARABIC
            runDesktopComposeUiTest(width = 760, height = 420) {
                setContent {
                    CompositionLocalProvider(
                        LocalAppLanguage provides lang,
                        LocalLayoutDirection provides lang.direction,
                    ) {
                        PosTheme {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background)
                                    .padding(20.dp),
                            ) {
                                OwnerOnboardingVisualCard(modifier = Modifier.widthIn(max = 680.dp))
                            }
                        }
                    }
                }
                waitForIdle()
                onNodeWithText(if (ar) "الوضع الفردي أو الفريق" else "Solo or Team Mode").assertIsDisplayed()
                onNodeWithText(if (ar) "درج النقدية والخزنة" else "Cash Drawer & Safe").assertIsDisplayed()
                onNodeWithText(if (ar) "المورد الافتراضي" else "Default Supplier").assertIsDisplayed()
                onNodeWithText(if (ar) "ربط الأجهزة (الفريق)" else "Pair Devices (Team)").assertIsDisplayed()
            }
        }
    }

    // -----------------------------------------------------------------------
    // 4. High-Res Multi-Viewport Bilingual Screenshot Capture (Desktop 1280x800 + Phone 412x915)
    // -----------------------------------------------------------------------

    @Test
    fun captureWave18MultiViewportBilingualScreenshotsWhenEnabled() {
        val dir = configuredScreenshotDir()
        val ownerAreas = setOf(
            AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK,
            AppArea.CATALOG, AppArea.PURCHASING, AppArea.REPORTS, AppArea.PEOPLE,
            AppArea.DEVICES, AppArea.SETUP,
        )

        // 1 & 2. Onboarding Step 1 (Solo vs Team) — Desktop 1280x800 & Phone 412x915, EN LTR & AR RTL
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            renderLiveApp(
                width = desktopW,
                height = desktopH,
                language = lang,
                allowedAreas = ownerAreas,
                remoteMasterClient = false,
                setupView = freshMasterSetupView(mode = LocalBranchOperatingMode.TEAM, ownerOnboardingCompleted = false),
            ) { _, _ ->
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("onboarding-step-mode").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                assertZeroRawUuids("desktop_onboarding_step1_mode_$suffix")
                captureVerifiedPngIfEnabled(dir, "desktop_onboarding_step1_mode_$suffix.png", desktopW, desktopH)
            }

            renderLiveApp(
                width = phoneW,
                height = phoneH,
                language = lang,
                allowedAreas = ownerAreas,
                remoteMasterClient = false,
                setupView = freshMasterSetupView(mode = LocalBranchOperatingMode.TEAM, ownerOnboardingCompleted = false),
            ) { _, _ ->
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("onboarding-step-mode").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                assertZeroRawUuids("phone_onboarding_step1_mode_$suffix")
                captureVerifiedPngIfEnabled(dir, "phone_onboarding_step1_mode_$suffix.png", phoneW, phoneH)
            }
        }

        // 3. Settings -> Store Mode & Onboarding Card (Desktop 1280x800, EN & AR)
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            renderLiveApp(
                width = desktopW,
                height = desktopH,
                language = lang,
                allowedAreas = ownerAreas,
                remoteMasterClient = false,
                setupView = freshMasterSetupView(mode = LocalBranchOperatingMode.TEAM, ownerOnboardingCompleted = true),
            ) { runtime, _ ->
                runOnUiThread { runtime.selectPrimaryArea(AppArea.SETUP, runtime.navigator.token()) }
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("settings-store-mode-card").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                assertZeroRawUuids("desktop_settings_store_mode_$suffix")
                captureVerifiedPngIfEnabled(dir, "desktop_settings_store_mode_$suffix.png", desktopW, desktopH)
            }
        }

        // 4, 5, 6, 7. Flattened Admin 4-tabs, Flattened Reports Overview + Info Details Dialog, Flattened Purchasing (Desktop 1280x800 EN)
        renderLiveApp(
            width = desktopW,
            height = desktopH,
            language = AppLanguage.ENGLISH,
            allowedAreas = ownerAreas,
            remoteMasterClient = false,
            setupView = freshMasterSetupView(mode = LocalBranchOperatingMode.TEAM, ownerOnboardingCompleted = true),
        ) { runtime, _ ->
            // 4. desktop_admin_flat_4tabs_en.png — Staff | Role Templates | Devices | Hardware (zero nested tabs)
            runOnUiThread { runtime.selectPrimaryArea(AppArea.PEOPLE, runtime.navigator.token()) }
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithText("Branch employees").fetchSemanticsNodes().isNotEmpty() &&
                    onAllNodesWithText("Hardware").fetchSemanticsNodes().isNotEmpty()
            }
            settleUi()
            onAllNodesWithText("Staff").onFirst().assertIsDisplayed()
            onAllNodesWithText("Role Templates").onFirst().assertIsDisplayed()
            onAllNodesWithText("Devices").onFirst().assertIsDisplayed()
            onAllNodesWithText("Hardware").onFirst().assertIsDisplayed()
            assertZeroRawUuids("desktop_admin_flat_4tabs_en")
            captureVerifiedPngIfEnabled(dir, "desktop_admin_flat_4tabs_en.png", desktopW, desktopH)

            // 6. desktop_purchasing_flat_en.png — single flat PosTabBar (Suppliers | Orders | Invoices | Payables)
            runOnUiThread { runtime.selectPrimaryArea(AppArea.PURCHASING, runtime.navigator.token()) }
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithText("Nile Roasters Co.").fetchSemanticsNodes().isNotEmpty()
            }
            settleUi()
            onAllNodesWithText("Suppliers").onFirst().assertIsDisplayed()
            onAllNodesWithText("Orders").onFirst().assertIsDisplayed()
            onAllNodesWithText("Invoices").onFirst().assertIsDisplayed()
            onAllNodesWithText("Payables").onFirst().assertIsDisplayed()
            assertZeroRawUuids("desktop_purchasing_flat_en")
            captureVerifiedPngIfEnabled(dir, "desktop_purchasing_flat_en.png", desktopW, desktopH)

            // 5. desktop_reports_flat_overview_en.png — Manager KPIs folded in on Overview + compact inline dropdown verified on Sales & Payments
            runOnUiThread { runtime.selectPrimaryArea(AppArea.REPORTS, runtime.navigator.token()) }
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithText("Overview").fetchSemanticsNodes().isNotEmpty()
            }
            onAllNodesWithText("Overview").onFirst().performClick()
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("reports-header-info-btn").fetchSemanticsNodes().isNotEmpty() &&
                    onAllNodesWithText("33,050.00", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            settleUi()
            assertZeroRawUuids("desktop_reports_flat_overview_en")
            captureVerifiedPngIfEnabled(dir, "desktop_reports_flat_overview_en.png", desktopW, desktopH)

            // Verify compact inline dropdown on Sales & Payments tab
            onAllNodesWithText("Sales & Payments").onFirst().performClick()
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("reports-view-dropdown").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("reports-view-dropdown").assertIsDisplayed()

            // Return to Overview and tap PosInfoDetailsButton (ⓘ) -> clean PosTechnicalDetailsDialog
            onAllNodesWithText("Overview").onFirst().performClick()
            waitUntil(timeoutMillis = 8_000) {
                onAllNodesWithTag("reports-header-info-btn").fetchSemanticsNodes().isNotEmpty()
            }
            settleUi()
            onNodeWithTag("reports-header-info-btn").performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("Copy").fetchSemanticsNodes().isNotEmpty()
            }
            settleUi()
            captureVerifiedPngIfEnabled(dir, "desktop_info_details_dialog_en.png", desktopW, desktopH)
        }

        // 8. desktop_spotlight_m01_onboarding_en.png & _ar.png — M01 Step 4 OwnerOnboardingVisualCard inside Spotlight
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            val ar = lang == AppLanguage.ARABIC
            runDesktopComposeUiTest(width = desktopW, height = desktopH) {
                val runtime = UkkeraRuntime(AppDependencies(platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
                try {
                    runOnUiThread {
                        runtime.changeLanguage(lang)
                        runtime.openTraining(company = false, token = runtime.navigator.token())
                    }
                    setContent { UkkeraApp(runtime) }
                    waitUntil(timeoutMillis = 8_000) { runtime.navigator.state.value.isWorkspace }
                    settleUi()

                    onNodeWithTag(PosTestTags.TOP_BAR_TRAINING_HELP_BUTTON).performClick()
                    waitUntil(timeoutMillis = 5_000) {
                        onAllNodesWithTag(TrainingHubTestTags.HUB_SHEET).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    onNodeWithTag(TrainingHubTestTags.moduleStartButton(TrainingModuleId.M01_GETTING_STARTED))
                        .performScrollTo()
                        .performClick()
                    waitUntil(timeoutMillis = 5_000) {
                        onAllNodesWithTag("spotlight-card").fetchSemanticsNodes().isNotEmpty()
                    }
                    // Step 1 -> Step 2 -> Step 3 -> Step 4 (m01_s04_owner_onboarding with OwnerOnboardingVisualCard)
                    repeat(3) {
                        onNodeWithTag("spotlight-next").performClick()
                        settleUi()
                    }
                    val step1NodeText = if (ar) "الوضع الفردي أو الفريق" else "Solo or Team Mode"
                    waitUntil(timeoutMillis = 5_000) {
                        onAllNodesWithText(step1NodeText).fetchSemanticsNodes().isNotEmpty()
                    }
                    onNodeWithText(step1NodeText).performScrollTo().assertIsDisplayed()
                    captureVerifiedPngIfEnabled(dir, "desktop_spotlight_m01_onboarding_$suffix.png", desktopW, desktopH)
                } finally {
                    runOnUiThread { runtime.close() }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Helpers & Synthetic Fakes
    // -----------------------------------------------------------------------

    private fun freshMasterSetupView(
        mode: LocalBranchOperatingMode = LocalBranchOperatingMode.TEAM,
        ownerOnboardingCompleted: Boolean = false,
    ): LocalSetupView = LocalSetupView(
        phase = LocalSetupPhase.INSTALLATION_RETAINED,
        native = LocalSetupNativeView(
            branchName = "Maadi Flagship Branch",
            organizationId = orgId,
            companyId = companyId,
            branchId = branchId,
            allocationId = DomainId("18000000-0000-4000-8000-000000000104"),
            installationId = DomainId("18000000-0000-4000-8000-000000000105"),
            deviceId = DomainId("18000000-0000-4000-8000-000000000106"),
            firstActorId = actorId,
            targetFingerprint = "sha256:9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
            nativeBindingDigest = "0123456789abcdef".repeat(4),
            protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
        ),
        lan = LocalSetupLanView(
            status = if (mode == LocalBranchOperatingMode.TEAM) LocalSetupLanStatus.LISTENING else LocalSetupLanStatus.NOT_ATTACHED,
        ),
        quickOwnerCustodyAvailable = true,
        branchOperatingMode = mode,
        ownerOnboardingCompleted = ownerOnboardingCompleted,
    )

    private fun renderLiveApp(
        width: Int,
        height: Int,
        language: AppLanguage,
        allowedAreas: Set<AppArea>,
        remoteMasterClient: Boolean,
        setupView: LocalSetupView,
        includeInitialSupplier: Boolean = true,
        block: ComposeUiTest.(UkkeraRuntime, Wave18FakeSetupController) -> Unit,
    ) {
        val isArabic = language == AppLanguage.ARABIC
        val workflows = Wave18FakeWorkflowGateway(
            actorId = actorId,
            companyId = companyId,
            branchId = branchId,
            drawerId = drawerId,
            safeId = safeId,
            supplierId = supplierId,
            sku1Id = sku1Id,
            cashSessionId = cashSessionId,
            sale1Id = sale1Id,
            observedAt = observedAt,
            includeInitialSupplier = includeInitialSupplier,
        )
        val adminGateway = Wave18FakeAdminGateway(orgId, companyId, branchId, actorId)
        val setupCtrl = Wave18FakeSetupController(setupView)
        val display = SessionDisplayContext(
            actorId = actorId,
            companyId = companyId,
            branchId = branchId,
            actorName = if (isArabic) "نادية منصور (المالكة)" else "Nadia Mansour (Owner)",
            companyName = if (isArabic) "عُكّرة للقهوة" else "Ukkera Coffee",
            branchName = if (isArabic) "فرع المعادي الرئيسي" else "Maadi Flagship Branch",
            branchCurrency = Currency.EGP,
            allowedAreas = allowedAreas,
        )
        val session = object : BranchUiSession {
            override val display = display
            override val isRemoteMasterClient: Boolean = remoteMasterClient
            override val workflows: LocalWorkflowGateway = workflows
            override val administration: LocalAdministrationUiGateway = adminGateway
            override val lifecycle: StateFlow<LocalSessionLifecycle> = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override fun isCurrent(): Boolean = true
            override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() = Unit
        }
        val branchGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
        }
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = branchGateway,
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        )
        runDesktopComposeUiTest(width = width, height = height) {
            try {
                runOnUiThread {
                    runtime.changeLanguage(language)
                    runtime.openSignIn(company = false, token = runtime.navigator.token())
                }
                setContent {
                    UkkeraApp(
                        runtime = runtime,
                        onLocalSetupRequest = {},
                        localSetupController = setupCtrl,
                    )
                }
                waitForIdle()
                onNodeWithTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT).performTextInput("nadia")
                onNodeWithTag(PosTestTags.SIGN_IN_PASSWORD_INPUT).performTextInput("Ukkera#2026")
                onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).performClick()
                waitUntil(timeoutMillis = 8_000) {
                    runtime.presentation.value.display != null
                }
                settleUi()
                block(runtime, setupCtrl)
            } finally {
                runOnUiThread { runtime.close() }
            }
        }
    }

    private class Wave18FakeSetupController(initial: LocalSetupView) : LocalSetupController {
        private val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<LocalSetupView> = mutableState.asStateFlow()
        var completedMode: LocalBranchOperatingMode? = null
            private set

        override fun setBranchOperatingMode(mode: LocalBranchOperatingMode) {
            mutableState.update { view ->
                view.copy(
                    branchOperatingMode = mode,
                    lan = view.lan.copy(
                        status = if (mode == LocalBranchOperatingMode.TEAM) {
                            LocalSetupLanStatus.LISTENING
                        } else {
                            LocalSetupLanStatus.NOT_ATTACHED
                        },
                    ),
                )
            }
        }

        override fun completeOwnerOnboarding(mode: LocalBranchOperatingMode?) {
            val nextMode = mode ?: mutableState.value.branchOperatingMode
            completedMode = nextMode
            mutableState.update { view ->
                view.copy(
                    branchOperatingMode = nextMode,
                    ownerOnboardingCompleted = true,
                    lan = view.lan.copy(
                        status = if (nextMode == LocalBranchOperatingMode.TEAM) {
                            LocalSetupLanStatus.LISTENING
                        } else {
                            LocalSetupLanStatus.NOT_ATTACHED
                        },
                    ),
                )
            }
        }

        override fun chooseNewLocalCompany() {}
        override fun inspectOriginalCompany() {}
        override fun resumeOriginalCompany() {}
        override fun inspectOriginalInstallation() {}
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) {}
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
            installerSecret.fill('\u0000')
            headSecret.fill('\u0000')
        }
        override fun prepareOriginalBranch(branchName: String) {}
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) {
            installerSecret.fill('\u0000')
        }
        override fun prepareOriginalNativeTarget() {}
        override fun openOriginalFirstAccount() {}
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) {}
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
            headSecret.fill('\u0000')
            employeePassword.fill('\u0000')
        }
        override fun resumeOriginalInstallationAcknowledgement() {}
        override fun refreshOriginalStatus() {}
        override fun lockPresentation() {}
        override fun resumePresentation() {}
    }

    private class Wave18FakeAdminGateway(
        orgId: DomainId,
        companyId: DomainId,
        branchId: DomainId,
        private val actorId: DomainId,
    ) : LocalAdministrationUiGateway {
        override val configured: Boolean = true
        private val scope = BranchScope(orgId, companyId, branchId)
        private val snapshot = PayloadDigest("0123456789abcdef".repeat(4))
        private val templates = listOf(
            BranchRoleTemplateDefaultsV1.cashierTemplate(
                DomainId("18000000-0000-4000-8000-000000007001"),
                currency = Currency.EGP,
            ),
            BranchRoleTemplateDefaultsV1.branchManagerTemplate(
                DomainId("18000000-0000-4000-8000-000000007002"),
                currency = Currency.EGP,
            ),
        )

        override val roleTemplatesAndPolicies: LocalRoleTemplatesAndPoliciesUiGateway =
            object : LocalRoleTemplatesAndPoliciesUiGateway {
                override val configured: Boolean = true
                override suspend fun listTemplates(includeArchived: Boolean, after: DomainId?, limit: Int) =
                    LocalRoleTemplateListResult.Available(templates)
                override suspend fun upsertTemplate(operationId: OperationId, template: BranchRoleTemplateV1, expectedRevision: Revision?) =
                    LocalRoleTemplateWriteResult.Saved(template)
                override suspend fun archiveTemplate(operationId: OperationId, templateId: DomainId, expectedRevision: Revision) =
                    LocalRoleTemplateWriteResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED)
                override suspend fun updateEmployeePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy) =
                    LocalEmployeePolicyUpdateResult.Applied(requestId, nextPolicy.revision)
            }

        override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult =
            LocalAdministrationReadResult.Available(
                LocalAdministrationView(
                    scope = scope,
                    directory = query.directory,
                    snapshot = snapshot,
                    accounts = if (query.directory == LocalAdministrationDirectory.ACCOUNTS) listOf(
                        LocalAccountSummary(
                            actorId = actorId,
                            login = LocalLoginIdentifier("nadia.owner"),
                            enabled = true,
                            credentialPresent = true,
                            accountRevision = Revision(2),
                            credentialRevision = Revision(1),
                            policyRevision = Revision(3),
                            configurationRevision = Revision(4),
                            activeSessionCount = 1,
                        ),
                        LocalAccountSummary(
                            actorId = DomainId("18000000-0000-4000-8000-000000000011"),
                            login = LocalLoginIdentifier("omar.cashier"),
                            enabled = true,
                            credentialPresent = true,
                            accountRevision = Revision(1),
                            credentialRevision = Revision(1),
                            policyRevision = Revision(1),
                            configurationRevision = Revision(4),
                            activeSessionCount = 1,
                        ),
                    ) else emptyList(),
                    devices = if (query.directory == LocalAdministrationDirectory.DEVICES) listOf(
                        LocalDeviceAdmission(
                            scope = scope,
                            deviceId = DomainId("18000000-0000-4000-8000-000000000106"),
                            revision = Revision(1),
                            admitted = true,
                            publicKeyIdentifier = "key-main-counter",
                            publicFingerprint = "ab".repeat(32),
                            capabilities = setOf("LOCAL_MASTER_COHOST"),
                        ),
                    ) else emptyList(),
                    accountDetail = null,
                    next = null,
                ),
            )

        override suspend fun pending(): LocalAdministrationPendingResult = LocalAdministrationPendingResult.Available(null)
        override suspend fun prepare(command: LocalAdministrationCommand) = LocalAdministrationResult.NotPrepared(LocalServiceProblem.DENIED)
        override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult {
            newPassword?.fill('\u0000')
            return LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        }
        override suspend fun lookup(requestId: DomainId) = LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun cancel(requestId: DomainId) = LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun acknowledge(requestId: DomainId): Boolean = true
    }

    private class Wave18FakeWorkflowGateway(
        private val actorId: DomainId,
        private val companyId: DomainId,
        private val branchId: DomainId,
        private val drawerId: DomainId,
        private val safeId: DomainId,
        private val supplierId: DomainId,
        private val sku1Id: DomainId,
        private val cashSessionId: DomainId,
        private val sale1Id: DomainId,
        private val observedAt: UtcInstant,
        includeInitialSupplier: Boolean,
    ) : LocalWorkflowGateway {
        private var safeConfigured = false
        private val suppliers = mutableListOf<LocalRecord>().apply {
            if (includeInitialSupplier) {
                add(
                    LocalRecord(
                        reference = LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId, Revision(1)),
                        title = LocalText("Nile Roasters Co.", "شركة محامص النيل"),
                        status = LocalText("Active", "نشط"),
                        values = listOf(
                            LocalRecordValue(LocalText("Terms", "الشروط"), LocalText("Net 30 days", "صافي ٣٠ يوماً")),
                        ),
                    ),
                )
            }
        }
        private val stagedIntents = mutableMapOf<OperationId, LocalCommandIntent>()
        val lastReportSection = AtomicReference<LocalBranchReportSection?>(null)

        override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.workflow) {
            LocalWorkflow.CASH -> {
                val records = buildList {
                    add(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(0)),
                            title = LocalText("Your cash", "عهدتك"),
                        ),
                    )
                    add(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.DRAWER, drawerId, Revision(0)),
                            title = LocalText("Main Counter", "الكاشير الرئيسي"),
                        ),
                    )
                    if (safeConfigured) {
                        add(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.SAFE, safeId, Revision(0)),
                                title = LocalText("Main Safe", "الخزنة الرئيسية"),
                                status = LocalText("ACTIVE", "نشطة"),
                            ),
                        )
                    }
                }
                val forms = listOf(
                    LocalActionForm(LocalAction.CUSTODIAN_CONFIGURE, 1, LocalText("Configure cash handler", "إعداد مسؤول النقدية"), emptyList()),
                    LocalActionForm(LocalAction.DRAWER_CONFIGURE, 1, LocalText("Configure drawer", "إعداد درج"), emptyList()),
                    LocalActionForm(
                        LocalAction.SAFE_CONFIGURE,
                        1,
                        LocalText("Configure safe", "إعداد خزنة"),
                        listOf(
                            LocalFormField.Scalar(
                                LocalField.CUSTODIAN_ID,
                                LocalText("Custodian", "الموظف"),
                                LocalInputKind.IDENTIFIER,
                                initialValue = LocalScalarValue.Identifier(actorId),
                            ),
                        ),
                    ),
                )
                LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CASH, records, forms))
            }

            LocalWorkflow.PURCHASING -> LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.PURCHASING,
                    records = suppliers.toList(),
                    forms = listOf(
                        LocalActionForm(
                            action = LocalAction.SUPPLIER_CREATE,
                            version = 1,
                            title = LocalText("Add supplier", "إضافة مورد"),
                            fields = emptyList(),
                        ),
                    ),
                ),
            )

            LocalWorkflow.CHECKOUT -> LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.CHECKOUT,
                    records = listOf(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.SKU, sku1Id, Revision(1)),
                            title = LocalText("Spanish Latte", "سبانيش لاتيه"),
                            status = LocalText("SKU-LATTE-01", "SKU-LATTE-01"),
                            selectable = true,
                            values = listOf(
                                LocalRecordValue(LocalText("Selling price", "سعر البيع"), LocalText("85.00 EGP", "85.00 ج.م")),
                                LocalRecordValue(LocalText("Category", "التصنيف"), LocalText("Coffee", "قهوة")),
                            ),
                        ),
                    ),
                    forms = emptyList(),
                ),
            )

            LocalWorkflow.REPORTS -> {
                val rq = query.branchReport ?: LocalBranchReportQuery(LocalBranchReportSection.CASH_SESSIONS)
                lastReportSection.set(rq.section)
                val reportPage = if (rq.section == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY) {
                    LocalBranchReportPage(
                        section = LocalBranchReportSection.WHOLE_PERIOD_SUMMARY,
                        after = null,
                        nextAfter = null,
                        branchRevision = Revision(48),
                        observedAt = observedAt,
                        actorId = actorId,
                        companyId = companyId,
                        branchId = branchId,
                        documents = emptyList(),
                        wholePeriodSummary = LocalBranchWholePeriodSummary(
                            currency = Currency.EGP,
                            wholePeriod = true,
                            truncated = false,
                            costAndMarginRedacted = true,
                            periodFromInclusive = rq.periodFromInclusive,
                            periodThroughExclusive = rq.periodThroughExclusive,
                            paidSaleCount = 128,
                            paidSalesBeforeDiscount = Money(Currency.EGP, 3_420_000L),
                            paidSalesAdvertisedDiscount = Money(Currency.EGP, 115_000L),
                            paidSalesTotal = Money(Currency.EGP, 3_305_000L),
                            paidSalesItemNet = Money(Currency.EGP, 2_899_123L),
                            paidSalesItemTax = Money(Currency.EGP, 405_877L),
                            paidSalesChargeNet = Money(Currency.EGP, 0L),
                            paidSalesChargeTax = Money(Currency.EGP, 0L),
                            acceptedReturnCount = 3,
                            acceptedReturnAmount = Money(Currency.EGP, 28_500L),
                            actualRefunds = Money(Currency.EGP, 28_500L),
                            refundDue = Money(Currency.EGP, 0L),
                            cashRefunds = Money(Currency.EGP, 19_000L),
                            externalRefunds = Money(Currency.EGP, 9_500L),
                            cashSessionCount = 2,
                            openCashSessionCount = 1,
                            closedCashSessionCount = 1,
                            totalExpectedCash = Money(Currency.EGP, 1_945_000L),
                            totalClosingVariance = Money(Currency.EGP, 0L),
                            totalSafeDrops = Money(Currency.EGP, 1_200_000L),
                            safeTransferCount = 1,
                            pendingSafeTransferCount = 0,
                            totalSafeTransferAmount = Money(Currency.EGP, 1_200_000L),
                            containerDepositCount = 0,
                            containerDepositCollected = Money(Currency.EGP, 0L),
                            containerDepositRefunded = Money(Currency.EGP, 0L),
                            containerDepositOutstanding = Money(Currency.EGP, 0L),
                            collectionCount = 128,
                            collectionsLockedPayable = Money(Currency.EGP, 3_305_000L),
                            collectionsActualCollected = Money(Currency.EGP, 3_305_000L),
                            collectionsRemainingPayable = Money(Currency.EGP, 0L),
                            unresolvedCollectionAttempts = 0,
                        ),
                    )
                } else {
                    LocalBranchReportPage(
                        section = rq.section,
                        after = null,
                        nextAfter = null,
                        branchRevision = Revision(48),
                        observedAt = observedAt,
                        actorId = actorId,
                        companyId = companyId,
                        branchId = branchId,
                        documents = listOf(
                            LocalBranchReportDocument(
                                id = if (rq.section == LocalBranchReportSection.PAID_SALES) sale1Id else cashSessionId,
                                revision = Revision(1),
                                status = LocalText("PAID", "مدفوع"),
                                relatedDocumentId = null,
                                cashSessionId = cashSessionId,
                                cashSessionBusinessDate = null,
                                pendingCount = 0,
                                amounts = listOf(
                                    LocalBranchReportAmount(
                                        LocalText("Total", "الإجمالي"),
                                        Money(Currency.EGP, 25_000L),
                                    ),
                                ),
                            ),
                        ),
                    )
                }
                LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.REPORTS, emptyList(), emptyList(), branchReport = reportPage))
            }

            else -> LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
        }

        override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult =
            if (query.source.kind == LocalRecordKind.SUPPLIER) {
                LocalReferenceResult.Available(
                    LocalReferencePage(
                        query = query,
                        choices = suppliers.map { LocalReferenceChoice(it.reference, it.title) },
                        nextAfter = null,
                    ),
                )
            } else {
                LocalReferenceResult.Available(LocalReferencePage(query, emptyList(), null))
            }

        override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
            stagedIntents[intent.operationId] = intent
            return LocalStageResult.Staged(
                LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
            )
        }

        override suspend fun submit(operationId: OperationId): LocalOperationResult {
            val intent = stagedIntents[operationId]
            when (intent?.action) {
                LocalAction.SAFE_CONFIGURE -> safeConfigured = true
                LocalAction.SUPPLIER_CREATE -> {
                    val enName = (intent.values.firstOrNull { it.field == LocalField.NAME_ENGLISH }?.value as? LocalScalarValue.Text)?.value
                        ?: "General Supplier"
                    val arName = (intent.values.firstOrNull { it.field == LocalField.NAME_ARABIC }?.value as? LocalScalarValue.Text)?.value
                        ?: "مورد عام"
                    suppliers += LocalRecord(
                        reference = LocalRecordReference(LocalRecordKind.SUPPLIER, DomainId.random(), Revision(1)),
                        title = LocalText(enName, arName),
                        status = LocalText("Active", "نشط"),
                    )
                }
                else -> Unit
            }
            return LocalOperationResult.Recorded(
                operationId = operationId,
                decision = LocalRecordedDecision.APPLIED,
                message = LocalText("Recorded", "تم التسجيل"),
                result = null,
                replayed = false,
            )
        }

        override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
            LocalAcknowledgementResult.Acknowledged(operationId)

        override suspend fun pending(cursor: String?): LocalPendingResult =
            LocalPendingResult.Available(emptyList(), null)

        override suspend fun lookup(operationId: OperationId): LocalOperationResult =
            LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
    }
}
