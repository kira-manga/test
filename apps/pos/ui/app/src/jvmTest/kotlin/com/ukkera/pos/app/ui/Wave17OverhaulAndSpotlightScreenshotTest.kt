@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.ukkera.pos.app.ui

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalActionForm
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalChoice
import com.ukkera.pos.app.LocalCommandIntent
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
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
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
import com.ukkera.pos.app.training.TrainingHubTestTags
import com.ukkera.pos.app.training.TrainingModuleId
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wave 17 visual verification & semantic regression suite for:
 * - Cash Drawer `Safes & Setup` tab (full replacement for legacy Advanced forms)
 * - Cash Drawer `Shift History` manager review cards (`Approve Shift` + `Add Note`, zero UUIDs)
 * - Cashier `CLOSING_BLOCKED` amber banner + 1-tap `Go to Cash Drawer` & Pay disabled
 * - Interactive Spotlight Guided Training Hub (10 modules + Single-Device vs Multi-Device guide)
 * - Spotlight visual diagrams, cutout highlight + floating What/Action/Why coach cards in EN/AR
 * - Phone cutout spotlight clearing the compact bottom navigation bar
 * - Interactive click-through inside Practice Sandbox vs blocked click in Live Read-Only mode
 */
class Wave17OverhaulAndSpotlightScreenshotTest {

    private val desktopW = 1280
    private val desktopH = 800
    private val phoneW = 412
    private val phoneH = 915

    private val actorId = DomainId("11111111-2222-4333-8444-555555555555")
    private val companyId = DomainId("22222222-3333-4444-8555-666666666666")
    private val branchId = DomainId("33333333-4444-4555-8666-777777777777")
    private val drawer1Id = DomainId("44444444-5555-4666-8777-888888888888")
    private val drawer2Id = DomainId("55555555-6666-4777-8888-999999999999")
    private val sessionOpenId = DomainId("66666666-7777-4888-8999-aaaaaaaaaaaa")
    private val sessionClosed1Id = DomainId("66666666-7777-4888-8999-aaaaaaaaaa01")
    private val sessionClosed2Id = DomainId("66666666-7777-4888-8999-aaaaaaaaaa02")
    private val safeId = DomainId("77777777-8888-4999-8aaa-bbbbbbbbbbbb")
    private val sku1Id = DomainId("88888888-9999-4aaa-8bbb-ccccccccccc1")
    private val sku2Id = DomainId("88888888-9999-4aaa-8bbb-ccccccccccc2")

    private val uuidRegex = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

    private fun screenshotDir(): Pair<Path, Boolean> {
        val configured = System.getProperty("pos.w17.screenshotDir")
            ?.takeIf { it.isNotBlank() }
            ?: System.getenv("POS_W17_SCREENSHOT_DIR")?.takeIf { it.isNotBlank() }
        return if (configured != null) {
            val dir = Path.of(configured)
            Files.createDirectories(dir)
            dir to false
        } else {
            Files.createTempDirectory("ukkera-wave17-screenshots") to true
        }
    }

    private fun ComposeUiTest.settleUi() {
        waitForIdle()
        Thread.sleep(80)
        waitForIdle()
    }

    private fun collectAllVisibleStrings(roots: List<SemanticsNode>): List<String> {
        val out = mutableListOf<String>()
        fun visit(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            node.config.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
            node.children.forEach(::visit)
        }
        roots.forEach(::visit)
        return out
    }

    private fun <T> androidx.compose.ui.semantics.SemanticsConfiguration.getOrNull(
        key: androidx.compose.ui.semantics.SemanticsPropertyKey<T>,
    ): T? = if (contains(key)) this[key] else null

    private fun ComposeUiTest.assertZeroRawUuids(contextLabel: String) {
        val roots = onAllNodes(isRoot()).fetchSemanticsNodes()
        val allStrings = collectAllVisibleStrings(roots)
        assertTrue(allStrings.isNotEmpty(), "$contextLabel: expected rendered semantics strings")
        val uuidLeaks = allStrings.filter { uuidRegex.containsMatchIn(it) }
        assertTrue(
            uuidLeaks.isEmpty(),
            "$contextLabel: raw UUID leaked into UI: ${uuidLeaks.take(5)}",
        )
    }

    private fun ComposeUiTest.captureVerifiedPng(
        dir: Path,
        fileName: String,
        expectedWidth: Int,
        expectedHeight: Int,
    ) {
        waitForIdle()
        val roots = onAllNodes(isRoot())
        val fetched = roots.fetchSemanticsNodes()
        val windowIndex = fetched.indexOfFirst { it.size.width == expectedWidth && it.size.height == expectedHeight }
            .takeIf { it >= 0 } ?: 0
        val awtImage = roots[windowIndex].captureToImage().toAwtImage()
        assertEquals(expectedWidth, awtImage.width, "$fileName width mismatch")
        assertEquals(expectedHeight, awtImage.height, "$fileName height mismatch")

        val baos = ByteArrayOutputStream()
        assertTrue(ImageIO.write(awtImage, "png", baos), "PNG encoding failed for $fileName")
        val pngBytes = baos.toByteArray()
        assertTrue(pngBytes.size > 4_096, "$fileName PNG unexpectedly small (${pngBytes.size} bytes)")
        Files.write(dir.resolve(fileName), pngBytes)
    }

    private fun buildLiveGateway(cashierShiftClosing: Boolean = false): LocalWorkflowGateway {
        val safeChoice = LocalReferenceChoice(
            reference = LocalRecordReference(LocalRecordKind.SAFE, safeId, Revision(1)),
            label = LocalText("Back Office Safe", "خزنة المكتب الرئيسي"),
        )
        val openShiftPage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.DRAWER, drawer1Id, Revision(1)),
                    title = LocalText("Main Counter", "الكاشير الرئيسي"),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.DRAWER, drawer2Id, Revision(1)),
                    title = LocalText("Counter 2", "كاشير ٢"),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.CASH_SESSION, sessionOpenId, Revision(3)),
                    title = LocalText("Your cash session", "جلستك النقدية"),
                    status = LocalText("OPEN", "OPEN"),
                    values = listOf(
                        LocalRecordValue(LocalText("Drawer", "الدرج"), LocalText(drawer1Id.value, drawer1Id.value)),
                        LocalRecordValue(LocalText("Branch business date", "تاريخ العمل بالفرع"), LocalText("2026-12-31", "2026-12-31")),
                        LocalRecordValue(LocalText("Expected cash", "النقدية المتوقعة"), LocalText("1,450.00 EGP", "1,450.00 EGP")),
                        LocalRecordValue(LocalText("Opening cash", "النقدية الافتتاحية"), LocalText("500.00 EGP", "500.00 EGP")),
                        LocalRecordValue(LocalText("Customer cash received", "النقدية المستلمة من العملاء"), LocalText("950.00 EGP", "950.00 EGP")),
                    ),
                ),
            ),
            forms = listOf(
                LocalActionForm(
                    action = LocalAction.CASH_DROP_TO_SAFE,
                    version = 1,
                    title = LocalText("Record cash transfer to safe", "تسجيل تحويل النقدية إلى الخزنة"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.SESSION_ID, LocalText("Session ID", "معرف الجلسة"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(sessionOpenId)),
                        LocalFormField.Scalar(LocalField.EXPECTED_REVISION, LocalText("Expected revision", "المراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(3L)),
                        LocalFormField.Scalar(LocalField.RECEIVING_CUSTODY_ID, LocalText("Safe", "الخزنة"), LocalInputKind.REFERENCE, references = listOf(safeChoice)),
                    ),
                ),
                LocalActionForm(
                    action = LocalAction.DRAWER_CONFIGURE,
                    version = 1,
                    title = LocalText("Configure drawer", "إعداد درج"),
                    fields = emptyList(),
                ),
                LocalActionForm(
                    action = LocalAction.SAFE_CONFIGURE,
                    version = 1,
                    title = LocalText("Configure safe", "إعداد خزنة"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.CUSTODIAN_ID, LocalText("Custodian", "الموظف"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(actorId)),
                    ),
                ),
                LocalActionForm(
                    action = LocalAction.CUSTODIAN_CONFIGURE,
                    version = 1,
                    title = LocalText("Configure cash handler", "إعداد مسؤول النقدية"),
                    fields = emptyList(),
                ),
            ),
        )

        val safesListPage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.DRAWER, drawer1Id, Revision(1)),
                    title = LocalText("Main Counter", "الكاشير الرئيسي"),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.DRAWER, drawer2Id, Revision(1)),
                    title = LocalText("Counter 2", "كاشير ٢"),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.SAFE, safeId, Revision(2)),
                    title = LocalText("Back Office Safe", "خزنة المكتب الرئيسي"),
                    status = LocalText("ACTIVE", "ACTIVE"),
                ),
            ),
            forms = listOf(
                LocalActionForm(LocalAction.DRAWER_CONFIGURE, 1, LocalText("Configure drawer", "إعداد درج"), emptyList()),
                LocalActionForm(LocalAction.SAFE_CONFIGURE, 1, LocalText("Configure safe", "إعداد خزنة"), emptyList()),
                LocalActionForm(LocalAction.CUSTODIAN_CONFIGURE, 1, LocalText("Configure cash handler", "إعداد مسؤول النقدية"), emptyList()),
            ),
        )

        val safeBalancePage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.SAFE, safeId, Revision(2)),
                    title = LocalText("Back Office Safe", "خزنة المكتب الرئيسي"),
                    status = LocalText("ACTIVE", "ACTIVE"),
                    values = listOf(
                        LocalRecordValue(LocalText("Available in safe", "المتاح في الخزنة"), LocalText("5,200.00 EGP", "5,200.00 EGP")),
                        LocalRecordValue(LocalText("Recorded received", "المستلم المسجل"), LocalText("6,000.00 EGP", "6,000.00 EGP")),
                    ),
                ),
            ),
            forms = listOf(
                LocalActionForm(
                    action = LocalAction.CASH_ISSUE_SAFE_FLOAT,
                    version = 1,
                    title = LocalText("Issue float", "صرف مبلغ افتتاحي"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.CUSTODY_ID, LocalText("Safe", "الخزنة"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(safeId)),
                    ),
                ),
            ),
        )

        val closedReviewPage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.CASH_SESSION, sessionClosed1Id, Revision(4)),
                    title = LocalText("Main Counter", "الكاشير الرئيسي"),
                    status = LocalText("SUBMITTED_CLOSED", "SUBMITTED_CLOSED"),
                    selectable = true,
                    values = listOf(
                        LocalRecordValue(LocalText("Drawer", "الدرج"), LocalText("Main Counter", "الكاشير الرئيسي")),
                        LocalRecordValue(LocalText("Branch business date", "تاريخ العمل بالفرع"), LocalText("2026-12-30", "2026-12-30")),
                        LocalRecordValue(LocalText("Expected cash", "النقدية المتوقعة"), LocalText("1,450.00 EGP", "1,450.00 EGP")),
                        LocalRecordValue(LocalText("Counted cash", "النقدية المعدودة"), LocalText("1,430.00 EGP", "1,430.00 EGP")),
                        LocalRecordValue(LocalText("Recorded variance", "الفرق المسجل"), LocalText("-20.00 EGP", "-20.00 EGP")),
                        LocalRecordValue(LocalText("Variance reason", "سبب الفرق"), LocalText("Paid courier for urgent milk delivery", "دفع لمندوب التوصيل لاستلام الحليب")),
                    ),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.CASH_SESSION, sessionClosed2Id, Revision(5)),
                    title = LocalText("Counter 2", "كاشير ٢"),
                    status = LocalText("REVIEWED", "REVIEWED"),
                    selectable = true,
                    values = listOf(
                        LocalRecordValue(LocalText("Drawer", "الدرج"), LocalText("Counter 2", "كاشير ٢")),
                        LocalRecordValue(LocalText("Branch business date", "تاريخ العمل بالفرع"), LocalText("2026-12-29", "2026-12-29")),
                        LocalRecordValue(LocalText("Expected cash", "النقدية المتوقعة"), LocalText("980.00 EGP", "980.00 EGP")),
                        LocalRecordValue(LocalText("Counted cash", "النقدية المعدودة"), LocalText("980.00 EGP", "980.00 EGP")),
                        LocalRecordValue(LocalText("Recorded variance", "الفرق المسجل"), LocalText("0.00 EGP", "0.00 EGP")),
                    ),
                ),
            ),
            forms = emptyList(),
        )

        val checkoutPage = LocalWorkflowPage(
            workflow = LocalWorkflow.CHECKOUT,
            records = buildList {
                if (cashierShiftClosing) {
                    add(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.CASH_SESSION, sessionOpenId, Revision(4)),
                            title = LocalText("Your cash session", "جلستك النقدية"),
                            status = LocalText("CLOSING", "CLOSING"),
                        ),
                    )
                }
                add(
                    LocalRecord(
                        reference = LocalRecordReference(LocalRecordKind.SKU, sku1Id, Revision(1)),
                        title = LocalText("Spanish Latte", "سبانيش لاتيه"),
                        status = LocalText("SKU-LATTE-01", "SKU-LATTE-01"),
                        selectable = true,
                        values = listOf(
                            LocalRecordValue(LocalText("Selling price", "سعر البيع"), LocalText("85.00 EGP", "85.00 EGP")),
                            LocalRecordValue(LocalText("Category", "التصنيف"), LocalText("Coffee", "قهوة")),
                        ),
                    ),
                )
                add(
                    LocalRecord(
                        reference = LocalRecordReference(LocalRecordKind.SKU, sku2Id, Revision(1)),
                        title = LocalText("Butter Croissant", "كرواسون زبدة"),
                        status = LocalText("SKU-CROI-02", "SKU-CROI-02"),
                        selectable = true,
                        values = listOf(
                            LocalRecordValue(LocalText("Selling price", "سعر البيع"), LocalText("55.00 EGP", "55.00 EGP")),
                            LocalRecordValue(LocalText("Category", "التصنيف"), LocalText("Bakery", "مخبوزات")),
                        ),
                    ),
                )
            },
            forms = listOf(
                LocalActionForm(
                    action = LocalAction.ORDER_CREATE,
                    version = 1,
                    title = LocalText("Create order", "إنشاء طلب"),
                    fields = listOf(
                        LocalFormField.Scalar(
                            LocalField.ACTIVITY,
                            LocalText("Activity", "النشاط"),
                            LocalInputKind.CHOICE,
                            initialValue = LocalScalarValue.Choice("COUNTER_SALE"),
                            choices = listOf(LocalChoice("COUNTER_SALE", LocalText("Counter Sale", "بيع مباشر"))),
                        ),
                        LocalFormField.Scalar(
                            LocalField.CHANNEL,
                            LocalText("Channel", "القناة"),
                            LocalInputKind.CHOICE,
                            initialValue = LocalScalarValue.Choice("IN_STORE"),
                            choices = listOf(LocalChoice("IN_STORE", LocalText("In-Store", "داخل المتجر"))),
                        ),
                    ),
                ),
            ),
        )

        return object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(
                    when (query.workflow) {
                        LocalWorkflow.CASH -> when {
                            query.cash?.section == LocalCashSection.CLOSED_REVIEW -> closedReviewPage
                            query.cash?.section == LocalCashSection.SAFE_BALANCE -> safeBalancePage
                            query.search.equals("safes", ignoreCase = true) -> safesListPage
                            else -> openShiftPage
                        }
                        LocalWorkflow.CHECKOUT -> checkoutPage
                        else -> LocalWorkflowPage(query.workflow, emptyList(), emptyList())
                    },
                )

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Recorded", "تم التسجيل"),
                    result = null,
                    replayed = false,
                )

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                LocalAcknowledgementResult.Acknowledged(operationId)

            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(emptyList(), null)

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        }
    }

    private fun createLiveRuntime(cashierShiftClosing: Boolean = false): UkkeraRuntime {
        val fakeWorkflows = buildLiveGateway(cashierShiftClosing = cashierShiftClosing)
        val display = SessionDisplayContext(
            actorId = actorId,
            companyId = companyId,
            branchId = branchId,
            actorName = "Nadia Mansour",
            companyName = "Ukkera Coffee",
            branchName = "Maadi Branch",
            branchCurrency = Currency.EGP,
            allowedAreas = setOf(AppArea.CASHIER, AppArea.DRAWER, AppArea.ORDERS, AppArea.REPORTS),
        )
        val session = object : BranchUiSession {
            override val display = display
            override val workflows = fakeWorkflows
            override fun isCurrent(): Boolean = true
            override suspend fun current() = LocalSessionCheckResult.Current(display)
            override suspend fun refresh() = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() {}
        }
        val gateway = object : BranchUiGateway {
            override val configured = true
            override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
        }
        return UkkeraRuntime(
            AppDependencies(
                branchGateway = gateway,
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        )
    }

    private fun createSandboxRuntime(): UkkeraRuntime =
        UkkeraRuntime(
            AppDependencies(
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        )

    private fun renderSignedInLiveScene(
        width: Int,
        height: Int,
        language: AppLanguage,
        initialArea: AppArea,
        cashierShiftClosing: Boolean = false,
        block: ComposeUiTest.(UkkeraRuntime) -> Unit,
    ) {
        val runtime = createLiveRuntime(cashierShiftClosing = cashierShiftClosing)
        runDesktopComposeUiTest(width = width, height = height) {
            try {
                runOnUiThread {
                    runtime.changeLanguage(language)
                    runtime.openSignIn(company = false, token = runtime.navigator.token())
                }
                setContent { UkkeraApp(runtime, onLocalSetupRequest = {}) }
                waitForIdle()
                onNodeWithTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT).performTextInput("nadia")
                onNodeWithTag(PosTestTags.SIGN_IN_PASSWORD_INPUT).performTextInput("Ukkera#2026")
                onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).performClick()
                waitUntil(timeoutMillis = 8_000) {
                    runtime.presentation.value.display != null
                }
                runOnUiThread {
                    runtime.navigate(NavigationAction.SelectArea(initialArea), runtime.navigator.token())
                }
                settleUi()
                block(runtime)
            } finally {
                runOnUiThread { runtime.close() }
            }
        }
    }

    private fun renderSandboxScene(
        width: Int,
        height: Int,
        language: AppLanguage,
        initialArea: AppArea,
        block: ComposeUiTest.(UkkeraRuntime) -> Unit,
    ) {
        val runtime = createSandboxRuntime()
        runDesktopComposeUiTest(width = width, height = height) {
            try {
                runOnUiThread {
                    runtime.changeLanguage(language)
                    runtime.openTraining(company = false, token = runtime.navigator.token())
                }
                setContent { UkkeraApp(runtime) }
                waitUntil(timeoutMillis = 8_000) {
                    runtime.navigator.state.value.isWorkspace
                }
                runOnUiThread {
                    runtime.selectPrimaryArea(initialArea, runtime.navigator.token())
                }
                settleUi()
                block(runtime)
            } finally {
                runOnUiThread { runtime.close() }
            }
        }
    }

    @Test
    fun captureAllElevenWave17ScreenshotsAndVerifySpotlightAndOverhaulSemantics() {
        val (dir, isTemp) = screenshotDir()
        try {
            // 1 & 3. Desktop Drawer: Safes & Setup (EN) + Shift History Manager Reviews (EN)
            renderSignedInLiveScene(desktopW, desktopH, AppLanguage.ENGLISH, AppArea.DRAWER) {
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("drawer-hub-tabs").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()

                // Switch to Safes & Setup tab
                onNodeWithText("Safes & Setup").performClick()
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithText("Drawers & Safes").fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithText("Back Office Safe").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("Counter Drawers").assertIsDisplayed()
                onNodeWithText("Branch Safes").assertIsDisplayed()
                onNodeWithText("Back Office Safe").assertIsDisplayed()
                onNodeWithText("Safe Transfers, Floats & Setup").assertIsDisplayed()
                assertZeroRawUuids("desktop_drawer_safes_tab_en")
                captureVerifiedPng(dir, "desktop_drawer_safes_tab_en.png", desktopW, desktopH)

                // Switch to Shift History tab -> Manager Pending Shift Reviews
                onNodeWithText("Shift History").performClick()
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithText("Closed Shifts & Manager Reviews").fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithTag("drawer-approve-shift-${sessionClosed1Id.value}").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("Closed Shifts & Manager Reviews").assertIsDisplayed()
                onNodeWithText("Needs Review").assertIsDisplayed()
                onNodeWithTag("drawer-approve-shift-${sessionClosed1Id.value}").assertIsDisplayed()
                onNodeWithTag("drawer-add-note-${sessionClosed1Id.value}").assertIsDisplayed()
                onNodeWithText("Approve Shift").assertIsDisplayed()
                assertZeroRawUuids("desktop_drawer_shift_reviews_en")
                captureVerifiedPng(dir, "desktop_drawer_shift_reviews_en.png", desktopW, desktopH)
            }

            // 2. Desktop Drawer: Safes & Setup (AR RTL)
            renderSignedInLiveScene(desktopW, desktopH, AppLanguage.ARABIC, AppArea.DRAWER) {
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("drawer-hub-tabs").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("الخزن والإعداد").performClick()
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithText("الأدراج والخزن").fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithText("خزنة المكتب الرئيسي").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("أدراج الكاشير").assertIsDisplayed()
                onNodeWithText("خزن الفرع").assertIsDisplayed()
                assertZeroRawUuids("desktop_drawer_safes_tab_ar")
                captureVerifiedPng(dir, "desktop_drawer_safes_tab_ar.png", desktopW, desktopH)
            }

            // 4. Desktop Cashier: CLOSING_BLOCKED amber banner + 1-tap Go to Cash Drawer & Pay disabled
            renderSignedInLiveScene(
                width = desktopW,
                height = desktopH,
                language = AppLanguage.ENGLISH,
                initialArea = AppArea.CASHIER,
                cashierShiftClosing = true,
            ) { runtime ->
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("register-shift-closing-banner").fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithText("Spanish Latte").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                // Add an item to cart and verify Pay Cash stays disabled while shift is closing
                onNodeWithText("Spanish Latte").performClick()
                settleUi()
                onNodeWithTag("register-shift-closing-banner").assertIsDisplayed()
                onNodeWithTag("register-go-to-drawer-cta").assertIsDisplayed()
                onNodeWithText("Go to Cash Drawer").assertIsDisplayed()
                onNodeWithTag(PosTestTags.REGISTER_PAY_CASH_BUTTON).assertIsNotEnabled()
                assertZeroRawUuids("desktop_cashier_closing_banner_en")
                captureVerifiedPng(dir, "desktop_cashier_closing_banner_en.png", desktopW, desktopH)

                // Verify 1-tap Go to Cash Drawer actually switches to DRAWER
                onNodeWithTag("register-go-to-drawer-cta").performClick()
                waitUntil(timeoutMillis = 5_000) {
                    runtime.navigator.state.value.selectedArea == AppArea.DRAWER
                }
                assertEquals(AppArea.DRAWER, runtime.navigator.state.value.selectedArea)

                // Also verify Read-Only Live Spotlight blocks pointer taps on underlying controls!
                onNodeWithTag(PosTestTags.TOP_BAR_TRAINING_HELP_BUTTON).performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag(TrainingHubTestTags.HUB_SHEET).fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithTag(TrainingHubTestTags.HUB_LIVE_BANNER).assertIsDisplayed()
                onNodeWithTag(TrainingHubTestTags.moduleStartButton(TrainingModuleId.M03_SIGN_IN_NAVIGATION)).performScrollTo().performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("spotlight-card").fetchSemanticsNodes().isNotEmpty()
                }
                // Advance to Step 3 (SHELL_TOP_LANGUAGE) where interactiveInSandbox = true,
                // but in LIVE workspace readOnly = true must BLOCK clicks!
                onNodeWithTag("spotlight-next").performClick()
                settleUi()
                onNodeWithTag("spotlight-next").performClick()
                settleUi()
                val langBounds = onNodeWithTag("header-language").getUnclippedBoundsInRoot()
                assertEquals(AppLanguage.ENGLISH, runtime.presentation.value.language)
                onAllNodes(isRoot())[0].performTouchInput {
                    click(
                        androidx.compose.ui.geometry.Offset(
                            x = (langBounds.left + langBounds.right).toPx() / 2f,
                            y = (langBounds.top + langBounds.bottom).toPx() / 2f,
                        ),
                    )
                }
                settleUi()
                assertEquals(
                    AppLanguage.ENGLISH,
                    runtime.presentation.value.language,
                    "Live read-only spotlight MUST block taps on underlying workspace controls",
                )
            }

            // 5, 7 & 8. Desktop Training Hub (EN), Module 1 Visual Card (EN), Cashier Cutout Spotlight (EN) + Sandbox Click-Through
            renderSandboxScene(desktopW, desktopH, AppLanguage.ENGLISH, AppArea.CASHIER) { runtime ->
                // Open Training Hub from top bar
                onNodeWithTag(PosTestTags.TOP_BAR_TRAINING_HELP_BUTTON).performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag(TrainingHubTestTags.HUB_SHEET).fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("Guided Training").assertIsDisplayed()
                onNodeWithTag(TrainingHubTestTags.HUB_FULL_TOUR_BUTTON).assertIsDisplayed()
                onNodeWithTag(TrainingHubTestTags.HUB_MODES_GUIDE).assertExists()
                TrainingModuleId.entries.forEach { moduleId ->
                    onNodeWithTag(TrainingHubTestTags.moduleCard(moduleId)).assertExists()
                }
                assertZeroRawUuids("desktop_training_hub_en")
                captureVerifiedPng(dir, "desktop_training_hub_en.png", desktopW, desktopH)

                // Start Module 1 -> SingleVsMultiDeviceVisualCard
                onNodeWithTag(TrainingHubTestTags.moduleStartButton(TrainingModuleId.M01_GETTING_STARTED)).performScrollTo().performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("spotlight-card").fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithText("Single-Device Store").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("Single-Device Store").assertIsDisplayed()
                onNodeWithText("Multi-Device Store").assertIsDisplayed()
                onNodeWithText("What it is").assertIsDisplayed()
                onNodeWithText("What you're doing").assertIsDisplayed()
                onNodeWithText("Why it matters").assertIsDisplayed()
                captureVerifiedPng(dir, "desktop_spotlight_module1_modes_en.png", desktopW, desktopH)

                // Skip Module 1, open Training Hub, start Module 6 (Cashier Cutout Spotlight)
                onNodeWithTag("spotlight-skip").performClick()
                settleUi()
                onNodeWithTag(PosTestTags.TOP_BAR_TRAINING_HELP_BUTTON).performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag(TrainingHubTestTags.HUB_SHEET).fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithTag(TrainingHubTestTags.moduleStartButton(TrainingModuleId.M06_SELLING_AND_CHECKOUT)).performScrollTo().performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("spotlight-overlay").fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithTag("spotlight-card").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("What it is").assertIsDisplayed()
                onNodeWithText("What you're doing").assertIsDisplayed()
                onNodeWithText("Why it matters").assertIsDisplayed()
                captureVerifiedPng(dir, "desktop_spotlight_cashier_en.png", desktopW, desktopH)

                // Verify interactive click-through in Practice Sandbox on Module 3 Step 3 (SHELL_TOP_LANGUAGE)
                onNodeWithTag("spotlight-skip").performClick()
                settleUi()
                onNodeWithTag(PosTestTags.TOP_BAR_TRAINING_HELP_BUTTON).performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag(TrainingHubTestTags.HUB_SHEET).fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithTag(TrainingHubTestTags.moduleStartButton(TrainingModuleId.M03_SIGN_IN_NAVIGATION)).performScrollTo().performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("spotlight-card").fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithTag("spotlight-next").performClick()
                settleUi()
                onNodeWithTag("spotlight-next").performClick()
                settleUi()
                val langBounds = onNodeWithTag("header-language").getUnclippedBoundsInRoot()
                assertEquals(AppLanguage.ENGLISH, runtime.presentation.value.language)
                onAllNodes(isRoot())[0].performTouchInput {
                    click(
                        androidx.compose.ui.geometry.Offset(
                            x = (langBounds.left + langBounds.right).toPx() / 2f,
                            y = (langBounds.top + langBounds.bottom).toPx() / 2f,
                        ),
                    )
                }
                waitUntil(timeoutMillis = 5_000) {
                    runtime.presentation.value.language == AppLanguage.ARABIC
                }
                assertEquals(
                    AppLanguage.ARABIC,
                    runtime.presentation.value.language,
                    "Practice Sandbox interactive spotlight step MUST pass clicks through the cutout hole",
                )
            }

            // 6 & 9. Desktop Training Hub (AR RTL) + Cashier Cutout Spotlight (AR RTL)
            renderSandboxScene(desktopW, desktopH, AppLanguage.ARABIC, AppArea.CASHIER) {
                onNodeWithTag(PosTestTags.TOP_BAR_TRAINING_HELP_BUTTON).performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag(TrainingHubTestTags.HUB_SHEET).fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("التدريب التفاعلي").assertIsDisplayed()
                TrainingModuleId.entries.forEach { moduleId ->
                    onNodeWithTag(TrainingHubTestTags.moduleCard(moduleId)).assertExists()
                }
                assertZeroRawUuids("desktop_training_hub_ar")
                captureVerifiedPng(dir, "desktop_training_hub_ar.png", desktopW, desktopH)

                onNodeWithTag(TrainingHubTestTags.moduleStartButton(TrainingModuleId.M06_SELLING_AND_CHECKOUT)).performScrollTo().performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("spotlight-overlay").fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithTag("spotlight-card").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithText("ما هذا العنصر").assertIsDisplayed()
                onNodeWithText("ماذا تفعل هنا").assertExists()
                onNodeWithText("لماذا هذا مهم").assertExists()
                captureVerifiedPng(dir, "desktop_spotlight_cashier_ar.png", desktopW, desktopH)
            }

            // 10. Phone Cutout Spotlight on Drawer clearing bottom bar (412x915 EN)
            renderSignedInLiveScene(phoneW, phoneH, AppLanguage.ENGLISH, AppArea.DRAWER) {
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("drawer-hub-tabs").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithTag(PosTestTags.TOP_BAR_TRAINING_HELP_BUTTON).performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag(TrainingHubTestTags.HUB_SHEET).fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithTag(TrainingHubTestTags.moduleStartButton(TrainingModuleId.M05_CASH_DRAWER_SHIFT)).performScrollTo().performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("spotlight-card").fetchSemanticsNodes().isNotEmpty()
                }
                // Advance to Step 3 (DRAWER_HERO on open shift) so cutout highlights Drawer hero on phone
                onNodeWithTag("spotlight-next").performClick()
                settleUi()
                onNodeWithTag("spotlight-next").performClick()
                settleUi()
                onNodeWithTag("spotlight-overlay").assertIsDisplayed()
                onNodeWithTag("spotlight-card").assertIsDisplayed()
                val cardBounds = onNodeWithTag("spotlight-card").getUnclippedBoundsInRoot()
                assertTrue(
                    cardBounds.bottom.value <= (phoneH - 60f),
                    "Phone spotlight card bottom (${cardBounds.bottom}) must clear compact bottom bar",
                )
                captureVerifiedPng(dir, "phone_spotlight_drawer_en.png", phoneW, phoneH)
            }

            // 11. Phone Cutout Spotlight on Drawer clearing bottom bar (412x915 AR RTL)
            renderSignedInLiveScene(phoneW, phoneH, AppLanguage.ARABIC, AppArea.DRAWER) {
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("drawer-hub-tabs").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithTag(PosTestTags.TOP_BAR_TRAINING_HELP_BUTTON).performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag(TrainingHubTestTags.HUB_SHEET).fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithTag(TrainingHubTestTags.moduleStartButton(TrainingModuleId.M05_CASH_DRAWER_SHIFT)).performScrollTo().performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("spotlight-card").fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithTag("spotlight-next").performClick()
                settleUi()
                onNodeWithTag("spotlight-next").performClick()
                settleUi()
                onNodeWithTag("spotlight-overlay").assertIsDisplayed()
                onNodeWithTag("spotlight-card").assertIsDisplayed()
                onNodeWithText("ما هذا العنصر").assertIsDisplayed()
                onNodeWithText("ماذا تفعل هنا").assertExists()
                onNodeWithText("لماذا هذا مهم").assertExists()
                val cardBounds = onNodeWithTag("spotlight-card").getUnclippedBoundsInRoot()
                assertTrue(
                    cardBounds.bottom.value <= (phoneH - 60f),
                    "Phone AR spotlight card bottom (${cardBounds.bottom}) must clear compact bottom bar",
                )
                captureVerifiedPng(dir, "phone_spotlight_drawer_ar.png", phoneW, phoneH)
            }

            // Verify all 11 PNG files exist and are non-trivial
            val expectedFiles = listOf(
                "desktop_drawer_safes_tab_en.png",
                "desktop_drawer_safes_tab_ar.png",
                "desktop_drawer_shift_reviews_en.png",
                "desktop_cashier_closing_banner_en.png",
                "desktop_training_hub_en.png",
                "desktop_training_hub_ar.png",
                "desktop_spotlight_module1_modes_en.png",
                "desktop_spotlight_cashier_en.png",
                "desktop_spotlight_cashier_ar.png",
                "phone_spotlight_drawer_en.png",
                "phone_spotlight_drawer_ar.png",
            )
            expectedFiles.forEach { name ->
                val p = dir.resolve(name)
                assertTrue(Files.isRegularFile(p), "Expected screenshot file $p")
                assertFalse(Files.size(p) < 4_096, "Screenshot file $p unexpectedly small")
            }
        } finally {
            if (isTemp) {
                dir.toFile().deleteRecursively()
            }
        }
    }
}
