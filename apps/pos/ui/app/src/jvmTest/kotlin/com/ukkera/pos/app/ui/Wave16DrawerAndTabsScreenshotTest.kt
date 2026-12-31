@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.ukkera.pos.app.ui

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalActionForm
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
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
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
 * Wave 16 visual verification & regression test for the modernized segmented-pill [PosTabBar]
 * and redesigned 1-click Cash Drawer Hub ([LocalDrawerHubView]).
 *
 * Renders the full [UkkeraApp] shell across Desktop (1280x800) and Phone (412x915) viewports
 * in English LTR and Arabic RTL, writes 6 verified PNGs, and asserts that ZERO raw UUIDs,
 * ZERO "عهدتك التشغيلية", and ZERO "EXPECTED_WORK_REVISION" leak into the rendered Drawer UI.
 */
class Wave16DrawerAndTabsScreenshotTest {

    private val desktopW = 1280
    private val desktopH = 800
    private val phoneW = 412
    private val phoneH = 915

    private val actorId = DomainId("11111111-2222-4333-8444-555555555555")
    private val companyId = DomainId("22222222-3333-4444-8555-666666666666")
    private val branchId = DomainId("33333333-4444-4555-8666-777777777777")
    private val drawer1Id = DomainId("44444444-5555-4666-8777-888888888888")
    private val drawer2Id = DomainId("55555555-6666-4777-8888-999999999999")
    private val sessionId = DomainId("66666666-7777-4888-8999-aaaaaaaaaaaa")
    private val safeId = DomainId("77777777-8888-4999-8aaa-bbbbbbbbbbbb")

    private val uuidRegex = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

    private fun screenshotDir(): Pair<Path, Boolean> {
        val configured = System.getProperty("pos.wave16.screenshotDir")
            ?.takeIf { it.isNotBlank() }
            ?: System.getenv("POS_WAVE16_SCREENSHOT_DIR")?.takeIf { it.isNotBlank() }
        return if (configured != null) {
            val dir = Path.of(configured)
            Files.createDirectories(dir)
            dir to false
        } else {
            Files.createTempDirectory("ukkera-wave16-screenshots") to true
        }
    }

    private fun ComposeUiTest.settleUi() {
        waitForIdle()
        Thread.sleep(60)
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

    private fun ComposeUiTest.assertZeroRawUuidsOrJargon(contextLabel: String) {
        val roots = onAllNodes(isRoot()).fetchSemanticsNodes()
        val allStrings = collectAllVisibleStrings(roots)
        assertTrue(allStrings.isNotEmpty(), "$contextLabel: expected rendered semantics strings")
        val uuidLeaks = allStrings.filter { uuidRegex.containsMatchIn(it) }
        assertTrue(
            uuidLeaks.isEmpty(),
            "$contextLabel: raw UUID leaked into Drawer UI: ${uuidLeaks.take(5)}",
        )
        val jargonLeaks = allStrings.filter {
            it.contains("عهدتك التشغيلية") ||
                it.contains("EXPECTED_WORK_REVISION") ||
                it.contains("Expected work revision", ignoreCase = true)
        }
        assertTrue(
            jargonLeaks.isEmpty(),
            "$contextLabel: banned custody/revision jargon leaked into Drawer UI: ${jargonLeaks.take(5)}",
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

    /**
     * Builds a realistic backend Cash workflow page containing the exact raw custodian record
     * ("Your cash handling / عهدتك التشغيلية" + "Expected work revision"), raw drawer UUID,
     * and full forms so the test proves [LocalDrawerHubView] filters out all raw noise.
     */
    private fun openShiftCashPage(): LocalWorkflowPage {
        val safeChoice = LocalReferenceChoice(
            reference = LocalRecordReference(LocalRecordKind.SAFE, safeId, Revision(0)),
            label = LocalText("Back Office Safe", "خزنة المكتب الرئيسي"),
        )
        return LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(2)),
                    title = LocalText("Your cash handling", "عهدتك التشغيلية"),
                    values = listOf(
                        LocalRecordValue(LocalText("Expected work revision", "مراجعة العمل المتوقعة"), LocalText("4", "4")),
                        LocalRecordValue(LocalText("Unsettled orders", "الطلبات غير المسواة"), LocalText("0", "0")),
                    ),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.DRAWER, drawer1Id, Revision(1)),
                    title = LocalText("Main Counter", "الكاشير الرئيسي"),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.CASH_SESSION, sessionId, Revision(3)),
                    title = LocalText("Your cash session", "جلستك النقدية"),
                    status = LocalText("OPEN", "OPEN"),
                    values = listOf(
                        LocalRecordValue(LocalText("Drawer", "الدرج"), LocalText(drawer1Id.value, drawer1Id.value)),
                        LocalRecordValue(LocalText("Branch business date", "تاريخ العمل بالفرع"), LocalText("2026-12-31", "2026-12-31")),
                        LocalRecordValue(LocalText("Expected cash", "النقدية المتوقعة"), LocalText("1,450.00 EGP", "1,450.00 EGP")),
                        LocalRecordValue(LocalText("Opening cash", "النقدية الافتتاحية"), LocalText("500.00 EGP", "500.00 EGP")),
                        LocalRecordValue(LocalText("Customer cash received", "النقدية المستلمة من العملاء"), LocalText("950.00 EGP", "950.00 EGP")),
                        LocalRecordValue(LocalText("Pending safe-transfer receipts", "استلامات تحويل الخزنة قيد المتابعة"), LocalText("0", "0")),
                    ),
                ),
            ),
            forms = listOf(
                LocalActionForm(
                    action = LocalAction.CASH_NON_SALE,
                    version = 1,
                    title = LocalText("Record a non-sale cash movement", "تسجيل حركة نقدية غير بيعية"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.SESSION_ID, LocalText("Session ID", "معرف الجلسة"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(sessionId)),
                        LocalFormField.Scalar(LocalField.EXPECTED_REVISION, LocalText("Expected revision", "المراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(3L)),
                        LocalFormField.Scalar(LocalField.SOURCE_ID, LocalText("Source ID", "معرف المصدر"), LocalInputKind.IDENTIFIER),
                        LocalFormField.Scalar(
                            LocalField.MODE,
                            LocalText("Kind", "النوع"),
                            LocalInputKind.CHOICE,
                            choices = listOf(
                                LocalChoice("NON_SALE_PAY_IN", LocalText("Non-sale pay-in", "إيداع غير بيعي")),
                                LocalChoice("OPERATING_EXPENSE", LocalText("Operating expense", "مصروف تشغيلي")),
                            ),
                        ),
                        LocalFormField.Scalar(LocalField.AMOUNT, LocalText("Amount", "المبلغ"), LocalInputKind.DECIMAL),
                        LocalFormField.Scalar(LocalField.EVIDENCE_ID, LocalText("Evidence ID", "معرف الإثبات"), LocalInputKind.IDENTIFIER),
                        LocalFormField.Scalar(LocalField.OCCURRED_AT, LocalText("Occurred at", "الوقت"), LocalInputKind.TEXT),
                        LocalFormField.Scalar(LocalField.REASON, LocalText("Reason", "السبب"), LocalInputKind.MULTILINE),
                    ),
                ),
                LocalActionForm(
                    action = LocalAction.CASH_BEGIN_CLOSE,
                    version = 1,
                    title = LocalText("Begin cash close", "بدء إغلاق الجلسة النقدية"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.SESSION_ID, LocalText("Session ID", "معرف الجلسة"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(sessionId)),
                        LocalFormField.Scalar(LocalField.EXPECTED_REVISION, LocalText("Expected revision", "المراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(3L)),
                        LocalFormField.Scalar(LocalField.EXPECTED_WORK_REVISION, LocalText("EXPECTED_WORK_REVISION", "EXPECTED_WORK_REVISION"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(4L)),
                    ),
                ),
                LocalActionForm(
                    action = LocalAction.CASH_DROP_TO_SAFE,
                    version = 1,
                    title = LocalText("Record cash transfer to safe", "تسجيل تحويل النقدية إلى الخزنة"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.SESSION_ID, LocalText("Session ID", "معرف الجلسة"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(sessionId)),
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
            ),
            notice = LocalText(
                "Showing 0 of 0 pending transfers. Use transfer:ID for lookup.",
                "تُعرض 0 من 0 تحويلات قيد المتابعة.",
            ),
        )
    }

    private fun noShiftReadyCashPage(): LocalWorkflowPage {
        val drawer1Choice = LocalReferenceChoice(
            reference = LocalRecordReference(LocalRecordKind.DRAWER, drawer1Id, Revision(0)),
            label = LocalText("Main Counter", "الكاشير الرئيسي"),
        )
        val drawer2Choice = LocalReferenceChoice(
            reference = LocalRecordReference(LocalRecordKind.DRAWER, drawer2Id, Revision(0)),
            label = LocalText("Counter 2", "كاشير ٢"),
        )
        return LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(1)),
                    title = LocalText("Your cash handling", "عهدتك التشغيلية"),
                    values = listOf(
                        LocalRecordValue(LocalText("Expected work revision", "مراجعة العمل المتوقعة"), LocalText("1", "1")),
                    ),
                ),
                LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, drawer1Id, Revision(0)), LocalText("Main Counter", "الكاشير الرئيسي")),
                LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, drawer2Id, Revision(0)), LocalText("Counter 2", "كاشير ٢")),
            ),
            forms = listOf(
                LocalActionForm(
                    action = LocalAction.CASH_OPEN,
                    version = 1,
                    title = LocalText("Open cash shift", "فتح وردية نقدية"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.SESSION_ID, LocalText("Session ID", "معرف الجلسة"), LocalInputKind.IDENTIFIER),
                        LocalFormField.Scalar(
                            LocalField.DRAWER_ID,
                            LocalText("Drawer", "الدرج"),
                            LocalInputKind.REFERENCE,
                            references = listOf(drawer1Choice, drawer2Choice),
                        ),
                        LocalFormField.Scalar(
                            LocalField.EXPECTED_CUSTODIAN_REVISION,
                            LocalText("Custodian rev", "مراجعة"),
                            LocalInputKind.INTEGER,
                            initialValue = LocalScalarValue.Integer(1L),
                            readOnly = true,
                        ),
                        LocalFormField.Scalar(
                            LocalField.OPENING_FLOAT,
                            LocalText("Opening float", "النقدية الافتتاحية"),
                            LocalInputKind.DECIMAL,
                            help = LocalText("Amount in EGP", "المبلغ بعملة EGP"),
                        ),
                    ),
                ),
                LocalActionForm(
                    action = LocalAction.DRAWER_CONFIGURE,
                    version = 1,
                    title = LocalText("Configure drawer", "إعداد درج"),
                    fields = emptyList(),
                ),
            ),
        )
    }

    private fun createCashRuntime(
        pageProvider: () -> LocalWorkflowPage,
    ): UkkeraRuntime {
        val fakeWorkflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(
                    if (query.workflow == LocalWorkflow.CASH) {
                        pageProvider()
                    } else {
                        LocalWorkflowPage(query.workflow, emptyList(), emptyList())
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

    private fun renderDrawerScene(
        width: Int,
        height: Int,
        language: AppLanguage,
        pageProvider: () -> LocalWorkflowPage,
        afterLoad: ComposeUiTest.() -> Unit,
    ) {
        val runtime = createCashRuntime(pageProvider)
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
                    runtime.navigate(NavigationAction.SelectArea(AppArea.DRAWER), runtime.navigator.token())
                }
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("drawer-hub-tabs").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                afterLoad()
            } finally {
                runOnUiThread { runtime.close() }
            }
        }
    }

    @Test
    fun renderAllSixWave16DrawerAndSegmentedTabScreenshotsAndVerifyCleanUi() {
        val (dir, isTemp) = screenshotDir()
        try {
            // 1. desktop_drawer_open_shift_en.png (1280x800, EN LTR)
            renderDrawerScene(desktopW, desktopH, AppLanguage.ENGLISH, ::openShiftCashPage) {
                onNodeWithTag("drawer-open-shift-hero").assertIsDisplayed()
                onNodeWithText("My Shift").assertIsDisplayed()
                onNodeWithText("Shift History").assertIsDisplayed()
                onNodeWithText("Cash In").assertIsDisplayed()
                onNodeWithText("Cash Out").assertIsDisplayed()
                onNodeWithText("Close Shift").assertIsDisplayed()
                assertZeroRawUuidsOrJargon("desktop_drawer_open_shift_en")
                captureVerifiedPng(dir, "desktop_drawer_open_shift_en.png", desktopW, desktopH)

                // Verify switching to Shift History tab cleanly shows empty state without raw UUIDs
                onNodeWithText("Shift History").performClick()
                settleUi()
                onNodeWithText("No closed shifts to display").assertIsDisplayed()
                assertZeroRawUuidsOrJargon("desktop_drawer_shift_history_en")
            }

            // 2. desktop_drawer_open_shift_ar.png (1280x800, AR RTL)
            renderDrawerScene(desktopW, desktopH, AppLanguage.ARABIC, ::openShiftCashPage) {
                onNodeWithTag("drawer-open-shift-hero").assertIsDisplayed()
                onNodeWithText("الوردية الحالية").assertIsDisplayed()
                onNodeWithText("سجل الورديات").assertIsDisplayed()
                onNodeWithText("إيداع نقدي").assertIsDisplayed()
                assertZeroRawUuidsOrJargon("desktop_drawer_open_shift_ar")
                captureVerifiedPng(dir, "desktop_drawer_open_shift_ar.png", desktopW, desktopH)
            }

            // 3. desktop_drawer_no_shift_en.png (1280x800, EN LTR)
            renderDrawerScene(desktopW, desktopH, AppLanguage.ENGLISH, ::noShiftReadyCashPage) {
                onNodeWithTag("cash-quick-open-shift-card").assertIsDisplayed()
                onNodeWithText("Ready to start your shift").assertIsDisplayed()
                onNodeWithText("Main Counter").assertIsDisplayed()
                onNodeWithText("Counter 2").assertIsDisplayed()
                onNodeWithText("Open Shift").assertIsDisplayed()
                assertZeroRawUuidsOrJargon("desktop_drawer_no_shift_en")
                captureVerifiedPng(dir, "desktop_drawer_no_shift_en.png", desktopW, desktopH)
            }

            // 4. phone_drawer_open_shift_en.png (412x915, EN LTR)
            renderDrawerScene(phoneW, phoneH, AppLanguage.ENGLISH, ::openShiftCashPage) {
                onNodeWithTag("drawer-open-shift-hero").assertIsDisplayed()
                onNodeWithText("My Shift").assertIsDisplayed()
                assertZeroRawUuidsOrJargon("phone_drawer_open_shift_en")
                captureVerifiedPng(dir, "phone_drawer_open_shift_en.png", phoneW, phoneH)
            }

            // 5 & 6. phone_drawer_open_shift_ar.png + phone_drawer_cash_in_modal_ar.png (412x915, AR RTL)
            renderDrawerScene(phoneW, phoneH, AppLanguage.ARABIC, ::openShiftCashPage) {
                onNodeWithTag("drawer-open-shift-hero").assertIsDisplayed()
                onNodeWithText("الوردية الحالية").assertIsDisplayed()
                assertZeroRawUuidsOrJargon("phone_drawer_open_shift_ar")
                captureVerifiedPng(dir, "phone_drawer_open_shift_ar.png", phoneW, phoneH)

                // Open the 1-click Cash In modal in Arabic RTL
                onNodeWithTag("drawer-action-cash-in").performClick()
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithTag("drawer-cash-move-amount-input").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()
                onNodeWithTag("drawer-cash-move-save-cta").assertIsDisplayed()
                assertZeroRawUuidsOrJargon("phone_drawer_cash_in_modal_ar")
                captureVerifiedPng(dir, "phone_drawer_cash_in_modal_ar.png", phoneW, phoneH)
            }

            // Verify all 6 PNG files were created cleanly
            val expectedFiles = listOf(
                "desktop_drawer_open_shift_en.png",
                "desktop_drawer_open_shift_ar.png",
                "desktop_drawer_no_shift_en.png",
                "phone_drawer_open_shift_en.png",
                "phone_drawer_open_shift_ar.png",
                "phone_drawer_cash_in_modal_ar.png",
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
