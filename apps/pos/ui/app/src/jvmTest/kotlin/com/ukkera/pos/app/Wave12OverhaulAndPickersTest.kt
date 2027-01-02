@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.ukkera.pos.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalReceiptPrintDocument
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionScreen
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionStage
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionView
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissions
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNativeView
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.computePairingMatchCodeV1
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.Copy
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalPeripheralsSettingsSection
import com.ukkera.pos.app.ui.LocalRoleTemplatesSection
import com.ukkera.pos.app.ui.LocalSerialRegistrationEntryDrafts
import com.ukkera.pos.app.ui.LocalSerialRegistrationPublicationCard
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosDatePickerField
import com.ukkera.pos.app.ui.PosDateRange
import com.ukkera.pos.app.ui.PosDateRangePickerField
import com.ukkera.pos.app.ui.PosDateRangePreset
import com.ukkera.pos.app.ui.PosDateTimePickerField
import com.ukkera.pos.app.ui.PosDropdownField
import com.ukkera.pos.app.ui.PosDropdownOption
import com.ukkera.pos.app.ui.PosDurationPickerField
import com.ukkera.pos.app.ui.PosMoneyField
import com.ukkera.pos.app.ui.PosPasswordField
import com.ukkera.pos.app.ui.PosPercentField
import com.ukkera.pos.app.ui.PosPickerOption
import com.ukkera.pos.app.ui.PosSearchablePickerField
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosTimePickerField
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchRoleTemplateDefaultsV1
import com.ukkera.pos.security.BranchRoleTemplateV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAccountSummary
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalAdministrationView
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jetbrains.compose.resources.getString
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Wave 12 comprehensive UI regression suite & multi-viewport bilingual (EN LTR + AR RTL)
 * visual screenshot capture harness.
 *
 * Writes PNG screenshots to `-Dpos.wave12.screenshotDir=...` (default `build/reports/wave12-screenshots`),
 * never into the tracked git worktree.
 */
class Wave12OverhaulAndPickersTest {

    private fun screenshotDir(): Path {
        val configured = System.getProperty("pos.wave12.screenshotDir")
            ?.takeIf { it.isNotBlank() }
            ?: System.getenv("POS_WAVE12_SCREENSHOT_DIR")?.takeIf { it.isNotBlank() }
            ?: "build/reports/wave12-screenshots"
        val dir = Path.of(configured)
        Files.createDirectories(dir)
        return dir
    }

    private fun ComposeUiTest.settleUi() {
        waitForIdle()
        Thread.sleep(60)
        waitForIdle()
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
        assertEquals(0x89.toByte(), pngBytes[0], "$fileName PNG magic[0]")
        assertEquals(0x50.toByte(), pngBytes[1], "$fileName PNG magic[1]")
        assertEquals(0x4E.toByte(), pngBytes[2], "$fileName PNG magic[2]")
        assertEquals(0x47.toByte(), pngBytes[3], "$fileName PNG magic[3]")

        Files.write(dir.resolve(fileName), pngBytes)
    }

    // -----------------------------------------------------------------------
    // Part 1.1 — Material 3 Pickers Interactive Verification (EN + AR)
    // -----------------------------------------------------------------------

    @Test
    fun part1_material3PickersInteractiveVerificationEnAndAr() {
        for (lang in listOf(AppLanguage.ENGLISH, AppLanguage.ARABIC)) {
            val ar = lang == AppLanguage.ARABIC
            var pickedTime: Int? = null
            var pickedDateTime: String? = null
            var pickedRange: PosDateRange? = null
            var pickedZone: String? = null
            var pickedProduct: PosPickerOption<String>? = null
            var pickedDurationMs: Long? = null
            var pickedMoney = ""
            var pickedPercent = ""

            runDesktopComposeUiTest(width = 1100, height = 960) {
                setContent {
                    CompositionLocalProvider(
                        LocalAppLanguage provides lang,
                        LocalLayoutDirection provides lang.direction,
                    ) {
                        PosTheme {
                            var dateIso by remember { mutableStateOf<String?>("2026-12-30") }
                            var timeMin by remember { mutableStateOf<Int?>(240) }
                            var dateTimeIso by remember { mutableStateOf<String?>(null) }
                            var dateRange by remember { mutableStateOf(PosDateRange()) }
                            var selectedZone by remember { mutableStateOf<String?>("Africa/Cairo") }
                            var selectedProd by remember { mutableStateOf<PosPickerOption<String>?>(null) }
                            var durationMs by remember { mutableStateOf<Long?>(60_000L) }
                            var moneyVal by remember { mutableStateOf("125.00") }
                            var percentVal by remember { mutableStateOf("10") }
                            var passwordVal by remember { mutableStateOf("SecretPass#123") }

                            val zoneOptions = remember {
                                listOf(
                                    PosDropdownOption("Africa/Cairo", "Africa/Cairo", "UTC+02:00"),
                                    PosDropdownOption("Asia/Riyadh", "Asia/Riyadh", "UTC+03:00"),
                                    PosDropdownOption("Asia/Dubai", "Asia/Dubai", "UTC+04:00"),
                                )
                            }
                            val productOptions = remember(ar) {
                                listOf(
                                    PosPickerOption("sku-1", "sku-1", if (ar) "إسبريسو" else "Espresso", "55.00 EGP"),
                                    PosPickerOption("sku-2", "sku-2", if (ar) "كابتشينو" else "Cappuccino", "75.00 EGP"),
                                    PosPickerOption("sku-3", "sku-3", if (ar) "كرواسون بالزبدة" else "Butter Croissant", "45.00 EGP"),
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background)
                                    .verticalScroll(rememberScrollState())
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PosDatePickerField(
                                    valueIso = dateIso,
                                    onValueChange = { dateIso = it },
                                    label = if (ar) "تاريخ العمل" else "Business date",
                                    testTag = "w12-date-field",
                                )
                                PosTimePickerField(
                                    minutesSinceMidnight = timeMin,
                                    onValueChange = {
                                        timeMin = it
                                        pickedTime = it
                                    },
                                    label = if (ar) "وقت الإغلاق" else "Cutoff time",
                                    testTag = "w12-time-field",
                                )
                                PosDateTimePickerField(
                                    valueIso = dateTimeIso,
                                    onValueChange = {
                                        dateTimeIso = it
                                        pickedDateTime = it
                                    },
                                    label = if (ar) "صالح من" else "Valid from",
                                    nowEpochMillis = { 1_798_632_000_000L }, // 2026-12-30T12:00:00Z
                                    testTag = "w12-datetime-field",
                                )
                                PosDateRangePickerField(
                                    value = dateRange,
                                    onValueChange = {
                                        dateRange = it
                                        pickedRange = it
                                    },
                                    label = if (ar) "نطاق التقرير" else "Report range",
                                    nowEpochMillis = { 1_798_632_000_000L },
                                    testTag = "w12-daterange-field",
                                )
                                PosDropdownField(
                                    selected = selectedZone,
                                    options = zoneOptions,
                                    onSelect = {
                                        selectedZone = it
                                        pickedZone = it
                                    },
                                    label = if (ar) "المنطقة الزمنية" else "Time zone",
                                    testTag = "w12-dropdown-field",
                                )
                                PosSearchablePickerField(
                                    selected = selectedProd,
                                    options = productOptions,
                                    onSelect = {
                                        selectedProd = it
                                        pickedProduct = it
                                    },
                                    label = if (ar) "اختر منتجاً" else "Select product",
                                    testTag = "w12-searchable-field",
                                )
                                PosDurationPickerField(
                                    millis = durationMs,
                                    onValueChange = {
                                        durationMs = it
                                        pickedDurationMs = it
                                    },
                                    label = if (ar) "مدة الصلاحية" else "Approval validity",
                                    testTag = "w12-duration-field",
                                )
                                PosMoneyField(
                                    value = moneyVal,
                                    onValueChange = {
                                        moneyVal = it
                                        pickedMoney = it
                                    },
                                    label = if (ar) "الحد الأقصى" else "Maximum amount",
                                    currency = Currency.EGP,
                                    quickAmountsMinor = listOf(10_000L, 50_000L),
                                    testTag = "w12-money-field",
                                )
                                PosPercentField(
                                    value = percentVal,
                                    onValueChange = {
                                        percentVal = it
                                        pickedPercent = it
                                    },
                                    label = if (ar) "نسبة الخصم" else "Discount limit",
                                    testTag = "w12-percent-field",
                                )
                                PosPasswordField(
                                    value = passwordVal,
                                    onValueChange = { passwordVal = it },
                                    label = if (ar) "كلمة المرور" else "Password",
                                    testTag = "w12-password-field",
                                )
                            }
                        }
                    }
                }
                waitForIdle()

                val confirmText = if (ar) "تأكيد" else "Confirm"
                val cancelText = if (ar) "إلغاء" else "Cancel"

                // 1. DatePickerField opens Material 3 DatePickerDialog
                onNodeWithTag("w12-date-field").performScrollTo()
                onNodeWithContentDescription(if (ar) "اختيار التاريخ" else "Choose date").performClick()
                waitForIdle()
                onNodeWithText(confirmText).assertIsDisplayed()
                onNodeWithText(cancelText).assertIsDisplayed().performClick()
                waitForIdle()

                // 2. TimePickerField opens Material 3 TimePickerDialog and emits minutes on Confirm
                onNodeWithTag("w12-time-field").performScrollTo()
                onNodeWithContentDescription(if (ar) "اختيار الوقت" else "Choose time").performClick()
                waitForIdle()
                onNodeWithText(if (ar) "إدخال رقمي" else "Keyboard").assertIsDisplayed()
                onNodeWithText(confirmText).performClick()
                waitForIdle()
                assertEquals(240, pickedTime, "PosTimePickerField callback mismatch for $lang")

                // 3. DateTimePickerField "Now" chip emits canonical ISO timestamp
                onNodeWithText(if (ar) "الآن" else "Now").performScrollTo().performClick()
                waitForIdle()
                assertEquals("2026-12-30T12:00:00Z", pickedDateTime, "PosDateTimePickerField Now chip mismatch for $lang")

                // 4. DateRangePickerField preset chip emits LAST_7_DAYS
                val last7Label = if (ar) "آخر ٧ أيام" else "Last 7 days"
                onNodeWithText(last7Label).performScrollTo().performClick()
                waitForIdle()
                assertEquals(PosDateRangePreset.LAST_7_DAYS, pickedRange?.preset)

                // 5. DropdownField opens and selects item
                onNodeWithTag("w12-dropdown-field").performScrollTo().performClick()
                waitForIdle()
                onNodeWithText("Asia/Riyadh").performClick()
                waitForIdle()
                assertEquals("Asia/Riyadh", pickedZone, "PosDropdownField callback mismatch for $lang")

                // 6. SearchablePickerField opens sheet, filters, selects item
                onNodeWithTag("w12-searchable-field").performScrollTo()
                onNodeWithContentDescription(if (ar) "بحث واختيار" else "Search and select").performClick()
                waitForIdle()
                val capName = if (ar) "كابتشينو" else "Cappuccino"
                onNodeWithText(if (ar) "ابحث..." else "Search...").performTextInput(capName)
                waitForIdle()
                onAllNodesWithText(capName).onLast().performClick()
                waitForIdle()
                assertEquals("sku-2", pickedProduct?.id, "PosSearchablePickerField callback mismatch for $lang")

                // 7. DurationPickerField preset chip emits exact millis (5m -> 300_000L)
                val fiveMinLabel = if (ar) "٥ د" else "5m"
                onNodeWithText(fiveMinLabel).performScrollTo().performClick()
                waitForIdle()
                assertEquals(300_000L, pickedDurationMs, "PosDurationPickerField preset mismatch for $lang")

                // 8. MoneyField quick amount chip emits exact major decimal
                val moneyChipLabel = if (ar) "٥٠٠٫٠٠" else "500.00"
                onAllNodesWithText(moneyChipLabel, substring = true).onFirst().performScrollTo().performClick()
                waitForIdle()
                assertEquals("500.00", pickedMoney, "PosMoneyField preset mismatch for $lang")

                // 9. PercentField preset chip emits exact percentage
                val pctChipLabel = if (ar) "١٥٪" else "15%"
                onNodeWithText(pctChipLabel).performScrollTo().performClick()
                waitForIdle()
                assertEquals("15", pickedPercent, "PosPercentField preset mismatch for $lang")

                // 10. PasswordField visibility toggle switches Show -> Hide
                onNodeWithTag("w12-password-field").performScrollTo()
                val showDesc = if (ar) "إظهار كلمة المرور" else "Show password"
                val hideDesc = if (ar) "إخفاء كلمة المرور" else "Hide password"
                onNodeWithContentDescription(showDesc).assertIsDisplayed().performClick()
                waitForIdle()
                onNodeWithContentDescription(hideDesc).assertIsDisplayed()
            }
        }
    }

    // -----------------------------------------------------------------------
    // Part 1.2 — Global Pending Operations Badge & Drawer Across Breakpoints
    // -----------------------------------------------------------------------

    @Test
    fun part1_globalPendingBadgeAndDrawerResolveInOneClickAcrossBreakpoints() {
        val platform = PlatformCapabilities(PlatformFamily.DESKTOP)

        // Full 1-click resolution lifecycle on Desktop (1366 x 768)
        runDesktopComposeUiTest(width = 1366, height = 768) {
            val env = buildFakeEnvironment(isArabic = false, includePendingOps = true)
            val rt = UkkeraRuntime(
                AppDependencies(
                    branchGateway = env.branchGateway,
                    platform = platform,
                    peripherals = env.peripherals,
                ),
            )
            try {
                runOnUiThread {
                    rt.changeLanguage(AppLanguage.ENGLISH)
                    rt.openSignIn(company = false, rt.navigator.token())
                }
                setContent { UkkeraApp(rt) }
                signInAsManager(isEn = true)

                // Badge appears with 3 pending items
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("global-pending-badge").fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithText("3 pending").assertIsDisplayed()

                // Open adaptive side drawer
                onNodeWithTag("global-pending-badge").performClick()
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithTag("global-pending-drawer").fetchSemanticsNodes().isNotEmpty()
                }
                settleUi()

                // Resolve STAGED Queue 1 item in 1 click ("Submit & clear")
                onAllNodesWithText("Submit & clear").onFirst().performClick()
                waitUntil(timeoutMillis = 8_000) { rt.globalPending.value.totalCount == 2 }
                settleUi()

                // Resolve RECORDED Queue 1 item + APPLIED Queue 2 item in 1 click each ("Confirm & clear")
                onAllNodesWithText("Confirm & clear").onFirst().performClick()
                waitUntil(timeoutMillis = 8_000) { rt.globalPending.value.totalCount == 1 }
                settleUi()

                onAllNodesWithText("Confirm & clear").onFirst().performClick()
                waitUntil(timeoutMillis = 8_000) { rt.globalPending.value.totalCount == 0 }
                settleUi()

                onNodeWithText("All caught up", substring = true).assertIsDisplayed()
                onNodeWithContentDescription("Close").performClick()
                waitForIdle()

                // Badge completely hidden when count drops to 0
                onNodeWithTag("global-pending-badge").assertDoesNotExist()
            } finally {
                runOnUiThread { rt.close() }
            }
        }

        // Verify badge & adaptive drawer/sheet open cleanly on Tablet (800x1280) and Phone (390x844)
        for ((w, h) in listOf(800 to 1280, 390 to 844)) {
            runDesktopComposeUiTest(width = w, height = h) {
                val env = buildFakeEnvironment(isArabic = false, includePendingOps = true)
                val rt = UkkeraRuntime(
                    AppDependencies(
                        branchGateway = env.branchGateway,
                        platform = platform,
                        peripherals = env.peripherals,
                    ),
                )
                try {
                    runOnUiThread {
                        rt.changeLanguage(AppLanguage.ENGLISH)
                        rt.openSignIn(company = false, rt.navigator.token())
                    }
                    setContent { UkkeraApp(rt) }
                    signInAsManager(isEn = true)

                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("global-pending-badge").fetchSemanticsNodes().isNotEmpty()
                    }
                    onNodeWithTag("global-pending-badge").performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("global-pending-drawer").fetchSemanticsNodes().isNotEmpty()
                    }
                    onNodeWithText("Pending actions").assertIsDisplayed()
                } finally {
                    runOnUiThread { rt.close() }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Part 1.3 — Bug Fixes (#2, #3, #5, #16, #18), Role Templates & Peripherals
    // -----------------------------------------------------------------------

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun part1_bugFixesRoleTemplatesAndPeripheralsRegression() {
        // Bug #16: LocalFoodBackNavigation pops TableDefinition -> FloorTables (and preserves assignment)
        val floorId = DomainId.random()
        val tableId = DomainId.random()
        val orderId = DomainId.random()
        val assignment = LocalFoodUiTableTarget(orderId, Revision(2), null)
        assertEquals(
            LocalFoodUiQuery.FloorTables(floorId, assignment = assignment),
            LocalFoodUiQuery.TableDefinition(tableId, assignment = assignment)
                .backTarget(LocalFoodUiQuery.FloorDirectory(), LocalWorkflow.FOOD, floorId = floorId),
        )
        assertEquals(
            LocalFoodUiQuery.FloorDirectory(assignment = assignment),
            LocalFoodUiQuery.TableDefinition(tableId, assignment = assignment)
                .backTarget(LocalFoodUiQuery.FloorDirectory(), LocalWorkflow.FOOD, floorId = null),
        )

        // Bug #5: BranchReportCoordinator.inspectSaleTenderBreakdown does not drop click while working == true
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                val slowPaidSales = CompletableDeferred<LocalReadResult>()
                val targetSaleId = DomainId.random()
                val tenderCalls = AtomicInteger(0)
                val observedAt = UtcInstant.parseCanonical("2026-12-30T12:00:00Z")
                val reportGateway = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
                    override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                        val br = query.branchReport
                        if (query.workflow == LocalWorkflow.REPORTS && br != null) {
                            if (br.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS) {
                                tenderCalls.incrementAndGet()
                                return LocalReadResult.Available(
                                    LocalWorkflowPage(
                                        workflow = LocalWorkflow.REPORTS,
                                        records = emptyList(),
                                        forms = emptyList(),
                                        branchReport = LocalBranchReportPage(
                                            section = LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS,
                                            after = null,
                                            nextAfter = null,
                                            branchRevision = Revision(12),
                                            observedAt = observedAt,
                                            actorId = ACTOR_ID,
                                            companyId = COMPANY_ID,
                                            branchId = BRANCH_ID,
                                            documents = listOf(
                                                LocalBranchReportDocument(
                                                    id = targetSaleId,
                                                    revision = Revision(1),
                                                    status = LocalText("PAID", "مدفوع"),
                                                    relatedDocumentId = null,
                                                    cashSessionId = null,
                                                    cashSessionBusinessDate = null,
                                                    pendingCount = 0,
                                                    amounts = listOf(
                                                        LocalBranchReportAmount(
                                                            LocalText("Total", "الإجمالي"),
                                                            Money(Currency.EGP, 17_500L),
                                                        ),
                                                    ),
                                                ),
                                            ),
                                            selectedSaleId = br.selectedSaleId,
                                        ),
                                    ),
                                )
                            }
                            return slowPaidSales.await()
                        }
                        return LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
                    }
                }
                val display = SessionDisplayContext(
                    actorId = ACTOR_ID,
                    companyId = COMPANY_ID,
                    branchId = BRANCH_ID,
                    actorName = "Mona",
                    companyName = "Ukkera",
                    branchName = "Cairo",
                    allowedAreas = setOf(AppArea.REPORTS),
                )
                val session = object : BranchUiSession {
                    override val display = display
                    override val workflows = reportGateway
                    override val lifecycle: StateFlow<LocalSessionLifecycle> = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
                    override fun isCurrent() = true
                    override suspend fun mayRestore(route: AppRoute) = true
                    override fun close() = Unit
                }
                val gw = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
                }
                val rt = UkkeraRuntime(AppDependencies(branchGateway = gw, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
                try {
                    rt.openSignIn(company = false, rt.navigator.token())
                    rt.signIn("mona", "pass1234".toCharArray(), rt.navigator.token())
                    runCurrent()
                    val token = rt.navigator.token()
                    val controller = LocalWorkflowController(rt, session, token, this)
                    controller.activate(LocalWorkflow.REPORTS, destination = AppRoute.Reports)
                    runCurrent()

                    // Verify initial read is still in-flight (working == true)
                    assertTrue(controller.state.value.working, "Expected initial report read to be in-flight")

                    // Bug #5 regression: inspectSaleTenderBreakdown must cancel the in-flight read and load tender breakdown
                    controller.selectReportSale(targetSaleId, token)
                    runCurrent()

                    assertEquals(LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS, controller.state.value.branchReportQuery.section)
                    assertEquals(targetSaleId, controller.state.value.branchReportQuery.selectedSaleId)
                    assertEquals(1, tenderCalls.get(), "Tender breakdown read should have been executed without dropping click")
                    assertEquals(targetSaleId, controller.state.value.page?.branchReport?.selectedSaleId)
                    controller.close()
                } finally {
                    rt.close()
                }
            } finally {
                Dispatchers.resetMain()
            }
        }

        // Bug #2: Setup Closure "Generate reference" produces valid DomainId / OperationId UUIDs
        runDesktopComposeUiTest(width = 1100, height = 900) {
            val env = buildFakeEnvironment(isArabic = false, includePendingOps = false)
            val rt = UkkeraRuntime(
                AppDependencies(
                    branchGateway = env.branchGateway,
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                    peripherals = env.peripherals,
                ),
            )
            try {
                runOnUiThread {
                    rt.changeLanguage(AppLanguage.ENGLISH)
                    rt.openSignIn(company = false, rt.navigator.token())
                }
                setContent { UkkeraApp(rt) }
                signInAsManager(isEn = true)
                waitUntil(timeoutMillis = 8_000) { rt.navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE }
                runOnUiThread {
                    rt.selectPrimaryArea(AppArea.SETUP, rt.navigator.token())
                    rt.navigate(NavigationAction.Push(AppRoute.SetupCatalogImport), rt.navigator.token())
                }
                waitUntil(timeoutMillis = 8_000) {
                    onAllNodesWithText("Advanced migration manifest", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithText("Advanced migration manifest", substring = true).performClick()
                waitForIdle()
                onNodeWithText("Generate reference").performScrollTo().performClick()
                waitForIdle()

                val sourceText = onNodeWithText("Source reference", substring = true)
                    .fetchSemanticsNode()
                    .config[SemanticsProperties.EditableText]
                    .text
                val opText = onNodeWithText("Saved catalog request ID", substring = true)
                    .fetchSemanticsNode()
                    .config[SemanticsProperties.EditableText]
                    .text
                // Both must parse as canonical DomainId / OperationId UUIDs
                assertEquals(sourceText, DomainId(sourceText).value)
                assertEquals(opText, OperationId(opText).value)
            } finally {
                runOnUiThread { rt.close() }
            }
        }

        // Bug #3: Device Admission pairing match code matches computePairingMatchCodeV1
        runDesktopComposeUiTest(width = 1100, height = 900) {
            val actionId = DomainId("00000000-0000-4000-8000-000000004401")
            val reqId = DomainId("00000000-0000-4000-8000-000000004402")
            val devId = DomainId("00000000-0000-4000-8000-000000004403")
            val keyId = DomainId("00000000-0000-4000-8000-000000004404")
            val challengeDigest = "cd".repeat(32)
            val expectedCode = computePairingMatchCodeV1(
                scope = BranchScope(ORG_ID, COMPANY_ID, BRANCH_ID),
                sessionTag = actionId.value,
                deviceId = devId,
                materialDigestHex = challengeDigest,
            )
            val admissionView = LocalSetupView(
                phase = LocalSetupPhase.DEVICE_ADMISSION,
                native = sampleNativeSetupView(),
                deviceAdmissions = LocalSetupDeviceAdmissions(),
                deviceAdmission = LocalSetupDeviceAdmissionView(
                    reviewId = DomainId.random(),
                    originalActionId = actionId,
                    originalRequestId = reqId,
                    deviceId = devId,
                    keyId = keyId,
                    stage = LocalSetupDeviceAdmissionStage.HEAD_REVIEW,
                    nativePhase = LocalDevicePairingPhase.TARGET_PROVED,
                    companyName = "Ukkera Retail",
                    challengeDigest = challengeDigest,
                ),
            )
            val setupCtrl = FakeSetupController(admissionView)
            setContent {
                LocalSetupDeviceAdmissionScreen(
                    controller = setupCtrl,
                    view = admissionView,
                    language = AppLanguage.ENGLISH,
                    onLanguageChange = {},
                    modifier = Modifier.fillMaxSize(),
                    onBack = {},
                )
            }
            waitForIdle()
            onNodeWithText(expectedCode, substring = true).assertIsDisplayed()
        }

        // Bug #18: LocalSerialRegistrationPublicationCard on unconfigured client renders a clear notice
        runDesktopComposeUiTest(width = 960, height = 640) {
            val env = buildFakeEnvironment(isArabic = false, includePendingOps = false, serialConfigured = false)
            val rt = UkkeraRuntime(
                AppDependencies(
                    branchGateway = env.branchGateway,
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                    peripherals = env.peripherals,
                ),
            )
            try {
                runBlocking {
                    rt.changeLanguage(AppLanguage.ENGLISH)
                    rt.openSignIn(company = false, rt.navigator.token())
                    rt.signIn("mona.cashier", "pass1234".toCharArray(), rt.navigator.token())
                }
                waitUntil(timeoutMillis = 8_000) { rt.navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE }
                val drafts = LocalSerialRegistrationEntryDrafts()
                setContent {
                    CompositionLocalProvider(
                        LocalAppLanguage provides AppLanguage.ENGLISH,
                        LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
                    ) {
                        PosTheme {
                            LocalSerialRegistrationPublicationCard(
                                runtime = rt,
                                token = rt.navigator.token(),
                                drafts = drafts,
                                parentReady = true,
                                mayStartNew = true,
                                employeeAccessDenied = {},
                                guardChanged = { _, _ -> },
                                activationStaged = {},
                            )
                        }
                    }
                }
                waitForIdle()
                onNodeWithText("Serial number registration is not configured on this workstation.").assertIsDisplayed()
            } finally {
                runOnUiThread { rt.close() }
            }
        }

        // Role Templates: human labels + major-unit / percent / duration controls
        runDesktopComposeUiTest(width = 1100, height = 960) {
            val env = buildFakeEnvironment(isArabic = false, includePendingOps = false)
            val rt = UkkeraRuntime(
                AppDependencies(
                    branchGateway = env.branchGateway,
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                    peripherals = env.peripherals,
                ),
            )
            val ctrlScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                runBlocking {
                    rt.changeLanguage(AppLanguage.ENGLISH)
                    rt.openSignIn(company = false, rt.navigator.token())
                    rt.signIn("mona.cashier", "pass1234".toCharArray(), rt.navigator.token())
                }
                waitUntil(timeoutMillis = 8_000) { rt.navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE }
                runOnUiThread { rt.selectPrimaryArea(AppArea.PEOPLE, rt.navigator.token()) }
                val token = rt.navigator.token()
                val adminCtrl = LocalAdministrationController(rt, env.session, token, ctrlScope)
                setContent {
                    CompositionLocalProvider(
                        LocalAppLanguage provides AppLanguage.ENGLISH,
                        LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
                    ) {
                        PosTheme {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp),
                            ) {
                                LocalRoleTemplatesSection(
                                    controller = adminCtrl,
                                    state = LocalAdministrationWorkspace(
                                        roleTemplates = LocalRoleTemplatesWorkspace(
                                            loaded = true,
                                            templates = env.adminGateway.templates,
                                        ),
                                    ),
                                    token = token,
                                )
                            }
                        }
                    }
                }
                waitForIdle()
                onNodeWithText("New custom template").performClick()
                waitForIdle()
                // Human-readable permission labels (never raw SecurityAction enum strings)
                onAllNodesWithText("Create & ring up sales")
                    .filterToOne(hasClickAction())
                    .performScrollTo()
                    .assertIsDisplayed()
                onNodeWithText("ORDER_CREATE").assertDoesNotExist()
                // Duration control + quantity stepper visible
                onNodeWithText("Approval validity", substring = true).performScrollTo().assertIsDisplayed()
                onNodeWithText("Max concurrent sessions", substring = true).performScrollTo().assertIsDisplayed()
                // Select a limit-bearing permission ("Discount" -> AMOUNT_AND_PERCENTAGE)
                onAllNodesWithText("Discount")
                    .filterToOne(hasClickAction())
                    .performScrollTo()
                    .performClick()
                waitForIdle()
                onNodeWithText("Maximum amount", substring = true).performScrollTo().assertIsDisplayed()
                onNodeWithText("Maximum percentage", substring = true).performScrollTo().assertIsDisplayed()
                adminCtrl.close()
            } finally {
                ctrlScope.cancel()
                runOnUiThread { rt.close() }
            }
        }

        // Peripherals: 3 tabs + collapsed OFF sections
        runDesktopComposeUiTest(width = 1100, height = 860) {
            val gw = FakePeripheralGateway(
                initialConfig = LocalPeripheralStationConfig(
                    printerEnabled = false,
                    drawerEnabled = false,
                    scannerEnabled = false,
                    scaleEnabled = false,
                ),
            )
            setContent {
                CompositionLocalProvider(
                    LocalAppLanguage provides AppLanguage.ENGLISH,
                    LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
                ) {
                    PosTheme {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                        ) {
                            LocalPeripheralsSettingsSection(
                                gateway = gw,
                                branchName = "Cairo Flagship Branch",
                                actorName = "Mona (Branch Manager)",
                            )
                        }
                    }
                }
            }
            waitForIdle()
            onNodeWithText("Printer & Drawer").performScrollTo().assertIsDisplayed()
            onNodeWithText("Barcode Scanner").performScrollTo().assertIsDisplayed()
            onNodeWithText("Weighing Scale").performScrollTo().assertIsDisplayed()
            // Printer OFF collapses connection inputs
            onNodeWithText("Printer IP / Hostname").assertDoesNotExist()
            // Toggling Printer ON expands connection inputs
            onNodeWithText("Enable thermal printer on this station").performScrollTo().performClick()
            waitForIdle()
            onNodeWithText("Printer IP / Hostname").performScrollTo().assertIsDisplayed()
        }
    }

    // -----------------------------------------------------------------------
    // Part 2A — Desktop (1366 x 768) Bilingual Screenshots (13 pairs = 26 PNGs)
    // -----------------------------------------------------------------------

    @Test
    fun part2_captureDesktopBilingualScreenshots() {
        val dir = screenshotDir()
        val platform = PlatformCapabilities(PlatformFamily.DESKTOP)
        val languages = listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")

        for ((lang, suffix) in languages) {
            val isEn = lang == AppLanguage.ENGLISH
            val env = buildFakeEnvironment(isArabic = !isEn, includePendingOps = true)

            runDesktopComposeUiTest(width = DESKTOP_W, height = DESKTOP_H) {
                val rt = UkkeraRuntime(
                    AppDependencies(
                        branchGateway = env.branchGateway,
                        platform = platform,
                        peripherals = env.peripherals,
                    ),
                )
                try {
                    runOnUiThread {
                        rt.changeLanguage(lang)
                        rt.openSignIn(company = false, rt.navigator.token())
                    }
                    setContent { UkkeraApp(rt, onLocalSetupRequest = {}) }
                    waitForIdle()

                    // 1. desktop_01_signin_{en,ar}.png — Sign-In screen with password visibility toggle
                    onNodeWithTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT).performTextInput("mona.cashier")
                    onNodeWithTag(PosTestTags.SIGN_IN_PASSWORD_INPUT).performTextInput("Ukkera#2026")
                    onNodeWithTag("sign-in-password-toggle").assertIsDisplayed().performClick()
                    settleUi()
                    captureVerifiedPng(dir, "desktop_01_signin_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // Sign in to live workspace
                    onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).performClick()
                    val espressoLabel = if (isEn) "Espresso" else "إسبريسو"
                    val cappuccinoLabel = if (isEn) "Cappuccino" else "كابتشينو"
                    val croissantLabel = if (isEn) "Butter Croissant" else "كرواسون بالزبدة"
                    waitUntil(timeoutMillis = 10_000) {
                        onAllNodesWithText(espressoLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("global-pending-badge").fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()

                    // Populate cart for realistic register view (categories Coffee / Bakery / Drinks appear automatically)
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(cappuccinoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(croissantLabel).onFirst().performClick()
                    settleUi()

                    // 2. desktop_02_cashier_register_{en,ar}.png — Full 9-area Sidebar + Live Cashier Register + Pending Badge
                    captureVerifiedPng(dir, "desktop_02_cashier_register_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // 4. desktop_04_global_pending_drawer_{en,ar}.png — Global Pending Operations side drawer open
                    onNodeWithTag("global-pending-badge").performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("global-pending-drawer").fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_04_global_pending_drawer_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // Resolve pending operations via 1-click actions so Cashier checkout is unblocked
                    val submitClearLabel = if (isEn) "Submit & clear" else "إرسال وإنهاء"
                    val confirmClearLabel = if (isEn) "Confirm & clear" else "تأكيد وإنهاء"
                    onAllNodesWithText(submitClearLabel).onFirst().performClick()
                    waitUntil(timeoutMillis = 8_000) { rt.globalPending.value.totalCount == 2 }
                    settleUi()
                    onAllNodesWithText(confirmClearLabel).onFirst().performClick()
                    waitUntil(timeoutMillis = 8_000) { rt.globalPending.value.totalCount == 1 }
                    settleUi()
                    onAllNodesWithText(confirmClearLabel).onFirst().performClick()
                    waitUntil(timeoutMillis = 8_000) { rt.globalPending.value.totalCount == 0 }
                    settleUi()
                    runOnUiThread { rt.closePendingDrawer() }
                    settleUi()

                    // 3. desktop_03_cashier_split_payment_{en,ar}.png — RegisterPaymentConfirmationDialog (Cash / Card / Split + Terminal dropdown)
                    val payCashLabel = if (isEn) "Pay Cash" else "الدفع نقدًا"
                    val confirmPayTitle = if (isEn) "Confirm payment" else "تأكيد الدفع"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(payCashLabel).fetchSemanticsNodes().isNotEmpty()
                    }
                    onNodeWithText(payCashLabel).performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(confirmPayTitle, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    val cardChipLabel = if (isEn) "Card" else "بطاقة"
                    onAllNodesWithText(cardChipLabel).onFirst().performClick()
                    settleUi()
                    captureVerifiedPng(dir, "desktop_03_cashier_split_payment_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // Dismiss payment confirmation dialog
                    val closeLabel = runBlocking { getString(if (isEn) Copy.CLOSE.en else Copy.CLOSE.ar) }
                    onNodeWithText(closeLabel).performClick()
                    settleUi()

                    // 5. desktop_05_orders_kds_floor_{en,ar}.png — Orders PosTabBar + Kitchen (KDS) 1-tap bump queue
                    runOnUiThread {
                        rt.selectPrimaryArea(AppArea.ORDERS, rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    waitUntil(timeoutMillis = 8_000) { env.workflows.lastReadWorkflow.get() == LocalWorkflow.ORDERS }
                    runOnUiThread { rt.openDestination(AppRoute.Kitchen, rt.navigator.token()) }
                    waitUntil(timeoutMillis = 8_000) { env.workflows.lastReadWorkflow.get() == LocalWorkflow.KITCHEN }
                    settleUi()
                    val stationCardLabel = if (isEn) "Hot Grill Station" else "محطة الشواية الساخنة"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(stationCardLabel).fetchSemanticsNodes().isNotEmpty()
                    }
                    onAllNodesWithText(stationCardLabel).onFirst().performClick()
                    waitUntil(timeoutMillis = 8_000) { env.workflows.lastFoodQuery.get() is LocalFoodUiQuery.StationTasks }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_05_orders_kds_floor_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // 6. desktop_06_catalog_quick_add_{en,ar}.png — Unified Quick Add Product (7 unit chips + collapsed More options)
                    runOnUiThread {
                        rt.selectPrimaryArea(AppArea.CATALOG, rt.navigator.token())
                        rt.navigate(NavigationAction.Push(AppRoute.QuickAddProduct), rt.navigator.token())
                    }
                    val quickAddTitle = if (isEn) "Add Product" else "إضافة منتج"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(quickAddTitle, substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_06_catalog_quick_add_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // 7. desktop_07_stock_quick_stock_in_{en,ar}.png — Stock 4-tab bar + Quick Stock In modal with PosSearchablePickerField
                    runOnUiThread {
                        rt.selectPrimaryArea(AppArea.STOCK, rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag(PosTestTags.QUICK_STOCK_IN_OPEN_BUTTON).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    onNodeWithTag(PosTestTags.QUICK_STOCK_IN_OPEN_BUTTON).performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithContentDescription(if (isEn) "Search and select" else "بحث واختيار").fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_07_stock_quick_stock_in_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // 8. desktop_08_purchasing_tabs_{en,ar}.png — Purchasing 4-tab bar
                    runOnUiThread {
                        rt.selectPrimaryArea(AppArea.PURCHASING, rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    waitUntil(timeoutMillis = 8_000) { env.workflows.lastReadWorkflow.get() == LocalWorkflow.PURCHASING }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_08_purchasing_tabs_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // 9. desktop_09_reports_dashboard_daterange_{en,ar}.png — 4-tab Reports + Manager Dashboard + PosDateRangePickerField
                    runOnUiThread {
                        rt.selectPrimaryArea(AppArea.REPORTS, rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    waitUntil(timeoutMillis = 8_000) { env.workflows.lastReadWorkflow.get() == LocalWorkflow.REPORTS }
                    settleUi()
                    val overviewTab = if (isEn) "Overview" else "نظرة عامة"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(overviewTab).fetchSemanticsNodes().isNotEmpty()
                    }
                    onAllNodesWithText(overviewTab).onFirst().performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        env.workflows.lastReportSection.get() == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
                    }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_09_reports_dashboard_daterange_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // 10. desktop_10_staff_devices_roles_{en,ar}.png — Unified 3-tab Staff & Devices + Role Templates
                    runOnUiThread {
                        rt.selectPrimaryArea(AppArea.PEOPLE, rt.navigator.token())
                        rt.openDestination(AppRoute.RoleTemplates, rt.navigator.token())
                    }
                    val roleTitle = if (isEn) "Role templates" else "قوالب الأدوار"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(roleTitle, substring = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_10_staff_devices_roles_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // 11. desktop_11_settings_setup_closure_{en,ar}.png — Verify Wave 18 flattened Settings Hub tabs, then capture Setup Closure Configuration
                    runOnUiThread { rt.selectPrimaryArea(AppArea.SETUP, rt.navigator.token()) }
                    val storeModeTab = if (isEn) "Store Mode" else "وضع المتجر"
                    val warehousesTab = if (isEn) "Warehouses" else "المخازن"
                    val backupTab = if (isEn) "Backup" else "النسخ الاحتياطي"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(storeModeTab).fetchSemanticsNodes().isNotEmpty()
                    }
                    onNodeWithText(warehousesTab).assertIsDisplayed()
                    onNodeWithText(backupTab).assertIsDisplayed()
                    runOnUiThread { rt.navigate(NavigationAction.Push(AppRoute.SetupConfiguration), rt.navigator.token()) }
                    val cairoLabel = if (isEn) "Cairo" else "القاهرة"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(cairoLabel, substring = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_11_settings_setup_closure_$suffix.png", DESKTOP_W, DESKTOP_H)

                    // 12. desktop_12_peripherals_tabs_{en,ar}.png — 3-tab Station Peripherals inside Desktop shell
                    runOnUiThread {
                        rt.selectPrimaryArea(AppArea.PEOPLE, rt.navigator.token())
                        rt.openDestination(AppRoute.StationHardware, rt.navigator.token())
                    }
                    val printerTab = if (isEn) "Printer & Drawer" else "الطابعة والدرج"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(printerTab).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "desktop_12_peripherals_tabs_$suffix.png", DESKTOP_W, DESKTOP_H)
                } finally {
                    runOnUiThread { rt.close() }
                }
            }

            // 13. desktop_13_pickers_open_dialog_{en,ar}.png — Material 3 DatePickerDialog live open state over pickers gallery
            runDesktopComposeUiTest(width = DESKTOP_W, height = DESKTOP_H) {
                setContent {
                    CompositionLocalProvider(
                        LocalAppLanguage provides lang,
                        LocalLayoutDirection provides lang.direction,
                    ) {
                        PosTheme {
                            PickersShowcaseScene(isArabic = !isEn)
                        }
                    }
                }
                waitForIdle()
                onNodeWithContentDescription(if (isEn) "Choose date" else "اختيار التاريخ").performClick()
                settleUi()
                captureVerifiedPng(dir, "desktop_13_pickers_open_dialog_$suffix.png", DESKTOP_W, DESKTOP_H)
            }
        }
    }

    // -----------------------------------------------------------------------
    // Part 2B — Tablet (800 x 1280) & Phone (390 x 844) Bilingual Screenshots
    //           (3 Tablet pairs + 4 Phone pairs = 14 PNGs)
    // -----------------------------------------------------------------------

    @Test
    fun part2_captureTabletAndPhoneBilingualScreenshots() {
        val dir = screenshotDir()
        val platform = PlatformCapabilities(PlatformFamily.DESKTOP)
        val languages = listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")

        for ((lang, suffix) in languages) {
            val isEn = lang == AppLanguage.ENGLISH
            val espressoLabel = if (isEn) "Espresso" else "إسبريسو"
            val cappuccinoLabel = if (isEn) "Cappuccino" else "كابتشينو"

            // --- Tablet (800 x 1280) ---
            runDesktopComposeUiTest(width = TABLET_W, height = TABLET_H) {
                val env = buildFakeEnvironment(isArabic = !isEn, includePendingOps = true)
                val rt = UkkeraRuntime(
                    AppDependencies(
                        branchGateway = env.branchGateway,
                        platform = platform,
                        peripherals = env.peripherals,
                    ),
                )
                try {
                    runOnUiThread {
                        rt.changeLanguage(lang)
                        rt.openSignIn(company = false, rt.navigator.token())
                    }
                    setContent { UkkeraApp(rt) }
                    signInAsManager(isEn = isEn)

                    waitUntil(timeoutMillis = 10_000) {
                        onAllNodesWithText(espressoLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("global-pending-badge").fetchSemanticsNodes().isNotEmpty()
                    }
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(cappuccinoLabel).onFirst().performClick()
                    settleUi()

                    // 14. tablet_01_cashier_rail_{en,ar}.png
                    captureVerifiedPng(dir, "tablet_01_cashier_rail_$suffix.png", TABLET_W, TABLET_H)

                    // 15. tablet_02_pending_drawer_{en,ar}.png
                    onNodeWithTag("global-pending-badge").performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("global-pending-drawer").fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "tablet_02_pending_drawer_$suffix.png", TABLET_W, TABLET_H)

                    runOnUiThread { rt.closePendingDrawer() }
                    settleUi()

                    // 16. tablet_03_settings_hub_{en,ar}.png
                    runOnUiThread {
                        rt.selectPrimaryArea(AppArea.SETUP, rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    val storeModeTab = if (isEn) "Store Mode" else "وضع المتجر"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(storeModeTab).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "tablet_03_settings_hub_$suffix.png", TABLET_W, TABLET_H)
                } finally {
                    runOnUiThread { rt.close() }
                }
            }

            // --- Phone (390 x 844) ---
            runDesktopComposeUiTest(width = PHONE_W, height = PHONE_H) {
                val env = buildFakeEnvironment(isArabic = !isEn, includePendingOps = true)
                val rt = UkkeraRuntime(
                    AppDependencies(
                        branchGateway = env.branchGateway,
                        platform = platform,
                        peripherals = env.peripherals,
                    ),
                )
                try {
                    runOnUiThread {
                        rt.changeLanguage(lang)
                        rt.openSignIn(company = false, rt.navigator.token())
                    }
                    setContent { UkkeraApp(rt) }
                    signInAsManager(isEn = isEn)

                    waitUntil(timeoutMillis = 10_000) {
                        onAllNodesWithText(espressoLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("global-pending-badge").fetchSemanticsNodes().isNotEmpty()
                    }
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    settleUi()

                    // 17. phone_01_cashier_bottom_bar_{en,ar}.png
                    captureVerifiedPng(dir, "phone_01_cashier_bottom_bar_$suffix.png", PHONE_W, PHONE_H)

                    // 18. phone_02_more_bottom_sheet_{en,ar}.png
                    onNodeWithTag("nav-bottom-more").performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("nav-more-sheet").fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "phone_02_more_bottom_sheet_$suffix.png", PHONE_W, PHONE_H)

                    // 19. phone_03_pending_bottom_sheet_{en,ar}.png
                    onNodeWithTag("nav-more-pending-ops").performScrollTo().performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithTag("global-pending-drawer").fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captureVerifiedPng(dir, "phone_03_pending_bottom_sheet_$suffix.png", PHONE_W, PHONE_H)
                } finally {
                    runOnUiThread { rt.close() }
                }
            }

            // 20. phone_04_pickers_phone_{en,ar}.png
            runDesktopComposeUiTest(width = PHONE_W, height = PHONE_H) {
                setContent {
                    CompositionLocalProvider(
                        LocalAppLanguage provides lang,
                        LocalLayoutDirection provides lang.direction,
                    ) {
                        PosTheme {
                            PickersShowcaseScene(isArabic = !isEn)
                        }
                    }
                }
                settleUi()
                captureVerifiedPng(dir, "phone_04_pickers_phone_$suffix.png", PHONE_W, PHONE_H)
            }
        }
    }

    // -----------------------------------------------------------------------
    // Shared Test Helpers & Realistic Synthetic Fakes
    // -----------------------------------------------------------------------

    private fun ComposeUiTest.signInAsManager(isEn: Boolean) {
        waitForIdle()
        onNodeWithTag(PosTestTags.SIGN_IN_ACCOUNT_INPUT).performScrollTo().performTextInput("mona.cashier")
        onNodeWithTag(PosTestTags.SIGN_IN_PASSWORD_INPUT).performScrollTo().performTextInput("pass1234")
        onNodeWithTag(PosTestTags.SIGN_IN_SUBMIT_BUTTON).performScrollTo().performClick()
        waitForIdle()
        // Keep compiler happy about isEn parameter documenting locale intent
        assertNotNull(isEn)
    }

    @androidx.compose.runtime.Composable
    private fun PickersShowcaseScene(isArabic: Boolean) {
        var dateIso by remember { mutableStateOf<String?>("2026-12-30") }
        var timeMin by remember { mutableStateOf<Int?>(240) }
        var selectedZone by remember { mutableStateOf<String?>("Africa/Cairo") }
        val prodOpt = remember(isArabic) {
            PosPickerOption("sku-1", "sku-1", if (isArabic) "إسبريسو — جرعة واحدة" else "Espresso — Single Shot", "55.00 EGP")
        }
        var selectedProd by remember(isArabic) { mutableStateOf<PosPickerOption<String>?>(prodOpt) }
        var durationMs by remember { mutableStateOf<Long?>(300_000L) }
        var moneyVal by remember { mutableStateOf("250.00") }
        var percentVal by remember { mutableStateOf("15") }

        val zoneOptions = remember {
            listOf(
                PosDropdownOption("Africa/Cairo", "Africa/Cairo", "UTC+02:00 / Cairo"),
                PosDropdownOption("Asia/Riyadh", "Asia/Riyadh", "UTC+03:00 / Riyadh"),
                PosDropdownOption("Asia/Dubai", "Asia/Dubai", "UTC+04:00 / Dubai"),
            )
        }
        val productOptions = remember(isArabic) {
            listOf(
                prodOpt,
                PosPickerOption("sku-2", "sku-2", if (isArabic) "كابتشينو — عادي" else "Cappuccino — Regular", "75.00 EGP"),
                PosPickerOption("sku-3", "sku-3", if (isArabic) "كرواسون بالزبدة" else "Butter Croissant", "45.00 EGP"),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 920.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionHeading(
                    title = if (isArabic) "عناصر الاختيار الحديثة" else "Material 3 Store Pickers",
                    subtitle = if (isArabic) "التاريخ والوقت والقوائم والبحث والمدد بدون إدخال رموز تقنية" else "Date, time, dropdown, searchable catalog, and duration controls",
                )
                PosCard {
                    PosDatePickerField(
                        valueIso = dateIso,
                        onValueChange = { dateIso = it },
                        label = if (isArabic) "تاريخ التقرير" else "Report date",
                    )
                    PosTimePickerField(
                        minutesSinceMidnight = timeMin,
                        onValueChange = { timeMin = it },
                        label = if (isArabic) "وقت إغلاق يوم العمل" else "Business-day cutoff time",
                    )
                    PosDropdownField(
                        selected = selectedZone,
                        options = zoneOptions,
                        onSelect = { selectedZone = it },
                        label = if (isArabic) "المنطقة الزمنية للفرع" else "Branch time zone",
                    )
                    PosSearchablePickerField(
                        selected = selectedProd,
                        options = productOptions,
                        onSelect = { selectedProd = it },
                        label = if (isArabic) "المنتج" else "Product",
                    )
                    PosDurationPickerField(
                        millis = durationMs,
                        onValueChange = { durationMs = it },
                        label = if (isArabic) "مدة صلاحية الموافقة" else "Approval validity",
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PosMoneyField(
                            value = moneyVal,
                            onValueChange = { moneyVal = it },
                            label = if (isArabic) "السقف النقدي" else "Max amount",
                            currency = Currency.EGP,
                            modifier = Modifier.weight(1f),
                        )
                        PosPercentField(
                            value = percentVal,
                            onValueChange = { percentVal = it },
                            label = if (isArabic) "أقصى خصم" else "Max discount",
                            showPresets = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    private data class FakeEnvironment(
        val workflows: FakeWave12WorkflowGateway,
        val adminGateway: FakeWave12AdminGateway,
        val peripherals: FakePeripheralGateway,
        val session: BranchUiSession,
        val branchGateway: BranchUiGateway,
    )

    private fun buildFakeEnvironment(
        isArabic: Boolean,
        includePendingOps: Boolean,
        serialConfigured: Boolean = true,
    ): FakeEnvironment {
        val workflows = FakeWave12WorkflowGateway(isArabic = isArabic, includePendingOps = includePendingOps)
        val adminGateway = FakeWave12AdminGateway(includePendingOp = includePendingOps)
        val setupClosure = FakeSetupClosureGateway()
        val companyCatalog = FakeCompanyCatalogGateway(serialConfigured = serialConfigured)
        val peripherals = FakePeripheralGateway()
        val display = SessionDisplayContext(
            actorId = ACTOR_ID,
            companyId = COMPANY_ID,
            branchId = BRANCH_ID,
            actorName = if (isArabic) "منى (مديرة الفرع)" else "Mona (Branch Manager)",
            companyName = if (isArabic) "عُكّرة للتجزئة" else "Ukkera Retail",
            branchName = if (isArabic) "فرع القاهرة الرئيسي" else "Cairo Flagship Branch",
            allowedAreas = setOf(
                AppArea.CASHIER,
                AppArea.ORDERS,
                AppArea.DRAWER,
                AppArea.STOCK,
                AppArea.CATALOG,
                AppArea.PURCHASING,
                AppArea.REPORTS,
                AppArea.PEOPLE,
                AppArea.DEVICES,
                AppArea.SETUP,
            ),
        )
        val session = object : BranchUiSession {
            override val display = display
            override val workflows: LocalWorkflowGateway = workflows
            override val administration: LocalAdministrationUiGateway = adminGateway
            override val companyCatalog: LocalCompanyCatalogGateway = companyCatalog
            override val setupClosure: LocalSetupClosureUiGateway = setupClosure
            override val lifecycle: StateFlow<LocalSessionLifecycle> = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override fun isCurrent(): Boolean = true
            override suspend fun current(): LocalSessionCheckResult = awaitCancellation()
            override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() = Unit
        }
        val branchGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                SignInResult.Authenticated(session)
        }
        return FakeEnvironment(workflows, adminGateway, peripherals, session, branchGateway)
    }

    private class FakeCompanyCatalogGateway(
        private val serialConfigured: Boolean,
    ) : LocalCompanyCatalogGateway {
        override val configured: Boolean = true
        override val supportsAutoSign: Boolean = true
        override val serialRegistrations: LocalSerialRegistrationPublicationGateway =
            if (serialConfigured) {
                object : LocalSerialRegistrationPublicationGateway by UnavailableLocalSerialRegistrationPublication {
                    override val configured: Boolean = true
                }
            } else {
                UnavailableLocalSerialRegistrationPublication
            }

        override suspend fun status(): LocalCompanyCatalogStatusResult =
            LocalCompanyCatalogStatusResult.Available(
                LocalCompanyCatalogStatus(
                    references = emptyList(),
                    mayPrepareNewItem = true,
                    masterObservedAt = UtcInstant.parseCanonical("2026-12-30T09:00:00Z"),
                    catalogCut = Revision(1),
                ),
            )

        override suspend fun prepare(draft: LocalCompanySkuDraft): LocalCompanyCatalogReviewResult =
            LocalCompanyCatalogReviewResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED)

        override suspend fun review(originalActionId: DomainId): LocalCompanyCatalogReviewResult =
            LocalCompanyCatalogReviewResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED)

        override suspend fun approve(
            review: LocalCompanyCatalogReview,
            headLogin: String,
            headSecret: CharArray,
        ): LocalCompanyCatalogApprovalResult {
            headSecret.fill('\u0000')
            return LocalCompanyCatalogApprovalResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED)
        }

        override suspend fun completed(originalActionId: DomainId): LocalCompanyCatalogApprovalResult =
            LocalCompanyCatalogApprovalResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED)

        override suspend fun stageActivation(originalActionId: DomainId): LocalStageResult =
            LocalStageResult.NotStaged(LocalServiceProblem.NOT_IMPLEMENTED)
    }

    private class FakeSetupClosureGateway : LocalSetupClosureUiGateway {
        private val observedAt = UtcInstant.parseCanonical("2026-12-30T09:00:00Z")
        override fun availability(): LocalSetupClosureAvailability = LocalSetupClosureAvailability.AVAILABLE

        override suspend fun readResult(): LocalSetupReadResult<LocalSetupResultView> =
            LocalSetupReadResult.Available(
                LocalSetupResultView(
                    original = LocalSetupOriginalView(
                        installationId = DomainId("00000000-0000-4000-8000-000000000105"),
                        assignmentId = DomainId("00000000-0000-4000-8000-000000000104"),
                        deviceId = DomainId("00000000-0000-4000-8000-000000000106"),
                        firstActorId = ACTOR_ID,
                        originalRequestId = DomainId("00000000-0000-4000-8000-000000000107"),
                        issuedAttemptId = DomainId("00000000-0000-4000-8000-000000000108"),
                        attemptSequence = 1L,
                        definitionDigest = "a1".repeat(32),
                        genesisDigest = "b2".repeat(32),
                        receiptDigest = "c3".repeat(32),
                        installationAuthorityEpoch = Revision(1),
                        currentAuthorityEpoch = Revision(1),
                        installedAt = observedAt,
                        nativeSettlement = true,
                    ),
                    acknowledgement = null,
                    goLive = null,
                    prerequisites = listOf(
                        LocalSetupPrerequisiteView(LocalSetupPrerequisiteKind.NATIVE_INSTALLATION_SETTLEMENT, true, "settled"),
                        LocalSetupPrerequisiteView(LocalSetupPrerequisiteKind.REQUIRED_CONFIGURATION, false, "pending"),
                        LocalSetupPrerequisiteView(LocalSetupPrerequisiteKind.CATALOG_IMPORT_SETTLEMENT, false, "pending"),
                        LocalSetupPrerequisiteView(LocalSetupPrerequisiteKind.OPENING_SETTLEMENT, false, "pending"),
                    ),
                ),
            )

        override suspend fun readCheckpoints(): LocalSetupReadResult<LocalSetupCheckpointView> =
            LocalSetupReadResult.Available(
                LocalSetupCheckpointView(
                    configuration = null,
                    catalogImport = null,
                    opening = null,
                    retainedRowsLoaded = true,
                ),
            )

        override suspend fun pending(): LocalSetupReadResult<List<LocalSetupPendingView>> =
            LocalSetupReadResult.Available(emptyList())

        override suspend fun acknowledge(operationId: OperationId) = LocalSetupMutationResult.NotStaged(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun goLive(operationId: OperationId) = LocalSetupMutationResult.NotStaged(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun configure(operationId: OperationId, input: LocalSetupConfigurationInput) = LocalSetupMutationResult.NotStaged(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun recordCatalogRow(operationId: OperationId, row: LocalSetupCatalogRow) = LocalSetupMutationResult.NotStaged(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun completeCatalogImport(operationId: OperationId, input: LocalSetupCatalogCompletionInput) = LocalSetupMutationResult.NotStaged(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun recordOpeningStockRow(operationId: OperationId, row: LocalSetupOpeningStockRow) = LocalSetupMutationResult.NotStaged(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun recordOpeningFloatRow(operationId: OperationId, row: LocalSetupOpeningFloatRow) = LocalSetupMutationResult.NotStaged(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun completeOpening(operationId: OperationId, input: LocalSetupOpeningCompletionInput) = LocalSetupMutationResult.NotStaged(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun lookup(operationId: OperationId) = LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun resume(operationId: OperationId) = LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun acknowledgeRecorded(operationId: OperationId) = LocalAcknowledgementResult.Acknowledged(operationId)
        override fun catalogManifestPreview(rows: List<LocalSetupCatalogRow>) = LocalSetupManifestPreview(rows.size, null)
        override fun openingManifestPreview(stock: List<LocalSetupOpeningStockRow>, float: List<LocalSetupOpeningFloatRow>) =
            LocalSetupOpeningManifestPreview(LocalSetupManifestPreview(stock.size, null), LocalSetupManifestPreview(float.size, null))
    }

    private class FakeWave12AdminGateway(
        includePendingOp: Boolean,
    ) : LocalAdministrationUiGateway {
        override val configured: Boolean = true
        private val scope = BranchScope(ORG_ID, COMPANY_ID, BRANCH_ID)
        private val snapshot = PayloadDigest("0123456789abcdef".repeat(4))
        val templates: List<BranchRoleTemplateV1> = listOf(
            BranchRoleTemplateDefaultsV1.cashierTemplate(
                DomainId("00000000-0000-4000-8000-000000007001"),
                currency = Currency.EGP,
            ),
            BranchRoleTemplateDefaultsV1.branchManagerTemplate(
                DomainId("00000000-0000-4000-8000-000000007002"),
                currency = Currency.EGP,
            ),
        )
        private var pendingAdmin: LocalAdministrationPending? = if (includePendingOp) {
            LocalAdministrationPending(
                command = LocalAdministrationCommand(
                    requestId = DomainId("00000000-0000-4000-8000-000000008001"),
                    action = LocalAdministrationAction.DISABLE_ACCOUNT,
                    targetId = DomainId("00000000-0000-4000-8000-000000000904"),
                    expectedRevision = Revision(2),
                ),
                phase = LocalAdministrationPhase.APPLIED,
                cancellationRequested = false,
                receipt = null,
            )
        } else null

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
                            actorId = ACTOR_ID,
                            login = LocalLoginIdentifier("mona.cashier"),
                            enabled = true,
                            credentialPresent = true,
                            accountRevision = Revision(3),
                            credentialRevision = Revision(2),
                            policyRevision = Revision(4),
                            configurationRevision = Revision(5),
                            activeSessionCount = 1,
                        ),
                        LocalAccountSummary(
                            actorId = DomainId("00000000-0000-4000-8000-000000000904"),
                            login = LocalLoginIdentifier("omar.supervisor"),
                            enabled = true,
                            credentialPresent = true,
                            accountRevision = Revision(2),
                            credentialRevision = Revision(1),
                            policyRevision = Revision(3),
                            configurationRevision = Revision(5),
                            activeSessionCount = 1,
                        ),
                    ) else emptyList(),
                    devices = if (query.directory == LocalAdministrationDirectory.DEVICES) listOf(
                        LocalDeviceAdmission(
                            scope = scope,
                            deviceId = DomainId("00000000-0000-4000-8000-000000000106"),
                            revision = Revision(1),
                            admitted = true,
                            publicKeyIdentifier = "key-counter-1",
                            publicFingerprint = "ab".repeat(32),
                            capabilities = setOf("LOCAL_MASTER_COHOST"),
                        ),
                    ) else emptyList(),
                    accountDetail = null,
                    next = null,
                ),
            )

        override suspend fun pending(): LocalAdministrationPendingResult =
            LocalAdministrationPendingResult.Available(pendingAdmin)

        override suspend fun prepare(command: LocalAdministrationCommand) =
            LocalAdministrationResult.NotPrepared(LocalServiceProblem.DENIED)

        override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult {
            newPassword?.fill('\u0000')
            return LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        }

        override suspend fun lookup(requestId: DomainId) =
            LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)

        override suspend fun cancel(requestId: DomainId) =
            LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)

        override suspend fun acknowledge(requestId: DomainId): Boolean {
            if (pendingAdmin?.command?.requestId == requestId) {
                pendingAdmin = null
                return true
            }
            return false
        }
    }

    private class FakeWave12WorkflowGateway(
        private val isArabic: Boolean,
        includePendingOps: Boolean,
    ) : LocalWorkflowGateway {
        val lastReadWorkflow = AtomicReference<LocalWorkflow?>(null)
        val lastReportSection = AtomicReference<LocalBranchReportSection?>(null)
        val lastFoodQuery = AtomicReference<LocalFoodUiQuery?>(null)

        private val unitId = DomainId("00000000-0000-4000-8000-000000001000")
        private val sku1 = DomainId("00000000-0000-4000-8000-000000001001")
        private val sku2 = DomainId("00000000-0000-4000-8000-000000001002")
        private val sku3 = DomainId("00000000-0000-4000-8000-000000001003")
        private val sku4 = DomainId("00000000-0000-4000-8000-000000001004")
        private val warehouseId = DomainId("00000000-0000-4000-8000-000000001009")
        private val orderId = DomainId("00000000-0000-4000-8000-000000001010")
        private val saleId = DomainId("00000000-0000-4000-8000-000000001011")
        private val cashSessionId = DomainId("00000000-0000-4000-8000-000000001012")
        private val supplierId1 = DomainId("00000000-0000-4000-8000-000000001041")
        private val supplierId2 = DomainId("00000000-0000-4000-8000-000000001042")
        private val observedAt = UtcInstant.parseCanonical("2026-12-30T14:30:00Z")
        private val stagedByOp = mutableMapOf<OperationId, LocalCommandIntent>()

        private val pendingQueue = mutableListOf<LocalPendingOperation>().apply {
            if (includePendingOps) {
                add(
                    LocalPendingOperation(
                        operationId = OperationId("00000000-0000-4000-8000-000000009001"),
                        action = LocalAction.STOCK_OPENING,
                        label = LocalText("Opening stock — Arabica Beans (25 kg)", "مخزون افتتاحي — حبوب أرابيكا (٢٥ كجم)"),
                        submitAllowed = true,
                        phase = LocalPendingPhase.STAGED,
                    ),
                )
                add(
                    LocalPendingOperation(
                        operationId = OperationId("00000000-0000-4000-8000-000000009002"),
                        action = LocalAction.WAREHOUSE_CONFIGURE,
                        label = LocalText("Warehouse update — Main Store", "تحديث المخزن — المخزن الرئيسي"),
                        submitAllowed = false,
                        phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED,
                        recordedDecision = LocalRecordedDecision.APPLIED,
                    ),
                )
            }
        }

        override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
            lastReadWorkflow.set(query.workflow)
            query.branchReport?.section?.let { lastReportSection.set(it) }
            query.food?.let { lastFoodQuery.set(it) }
            return when (query.workflow) {
                LocalWorkflow.CHECKOUT -> checkoutPage(query)
                LocalWorkflow.ORDERS -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.ORDERS,
                        records = listOf(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(2)),
                                title = LocalText("Order #1042 — Counter", "طلب #1042 — كاونتر"),
                                status = LocalText("OPEN", "مفتوح"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Payable", "المستحق"), LocalText("175.00 EGP", "175.00 ج.م")),
                                    LocalRecordValue(LocalText("Items", "الأصناف"), LocalText("3 items", "٣ أصناف")),
                                ),
                            ),
                        ),
                        forms = emptyList(),
                    ),
                )
                LocalWorkflow.KITCHEN -> kitchenPage(query.food)
                LocalWorkflow.CATALOG -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.CATALOG,
                        records = sampleSkuRecords(),
                        forms = emptyList(),
                    ),
                )
                LocalWorkflow.INVENTORY -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.INVENTORY,
                        records = listOf(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.SKU, sku1, Revision(5)),
                                title = LocalText("Arabica Espresso Beans (1 kg)", "حبوب إسبريسو أرابيكا (1 كجم)"),
                                status = LocalText("IN_STOCK", "متوفر"),
                                values = listOf(
                                    LocalRecordValue(LocalText("On hand", "المتاح"), LocalText("24.500 kg", "٢٤٫٥٠٠ كجم")),
                                    LocalRecordValue(LocalText("Warehouse", "المخزن"), LocalText("Main Store", "المخزن الرئيسي")),
                                ),
                            ),
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.SKU, sku2, Revision(2)),
                                title = LocalText("Fresh Whole Milk (1 L)", "حليب كامل الدسم طازج (1 لتر)"),
                                status = LocalText("LOW_STOCK", "مخزون منخفض"),
                                values = listOf(
                                    LocalRecordValue(LocalText("On hand", "المتاح"), LocalText("8 units", "٨ عبوات")),
                                    LocalRecordValue(LocalText("Reorder point", "حد إعادة الطلب"), LocalText("15 units", "١٥ عبوة")),
                                ),
                            ),
                        ),
                        forms = emptyList(),
                    ),
                )
                LocalWorkflow.PURCHASING -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.PURCHASING,
                        records = listOf(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId1, Revision(2)),
                                title = LocalText("Nile Roasters Co.", "شركة محامص النيل"),
                                status = LocalText("APPROVED", "معتمد"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Terms", "الشروط"), LocalText("Net 30 days", "صافي ٣٠ يومًا")),
                                    LocalRecordValue(LocalText("Open POs", "أوامر مفتوحة"), LocalText("2 orders", "أمران")),
                                ),
                            ),
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId2, Revision(1)),
                                title = LocalText("Delta Dairy Farms", "مزارع ألبان الدلتا"),
                                status = LocalText("APPROVED", "معتمد"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Terms", "الشروط"), LocalText("Cash on delivery", "الدفع عند الاستلام")),
                                    LocalRecordValue(LocalText("Open POs", "أوامر مفتوحة"), LocalText("1 order", "أمر واحد")),
                                ),
                            ),
                        ),
                        forms = emptyList(),
                    ),
                )
                LocalWorkflow.SETUP -> LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.SETUP,
                        records = listOf(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.WAREHOUSE, warehouseId, Revision(1)),
                                title = LocalText("Main Store Warehouse", "المخزن الرئيسي للفرع"),
                                status = LocalText("ACTIVE", "نشط"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Type", "النوع"), LocalText("Sales & Receiving", "بيع واستلام")),
                                ),
                            ),
                        ),
                        forms = listOf(
                            LocalActionForm(
                                action = LocalAction.WAREHOUSE_CONFIGURE,
                                version = 1,
                                title = LocalText("Configure warehouse", "إعداد المخزن"),
                                fields = emptyList(),
                            ),
                        ),
                    ),
                )
                LocalWorkflow.REPORTS -> reportPage(query.branchReport ?: LocalBranchReportQuery(LocalBranchReportSection.CASH_SESSIONS))
                else -> LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
            }
        }

        override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult =
            when (query.source.kind) {
                LocalRecordKind.SKU -> LocalReferenceResult.Available(
                    LocalReferencePage(
                        query = query,
                        choices = sampleSkuRecords().map { LocalReferenceChoice(it.reference, it.title) },
                        nextAfter = null,
                    ),
                )
                LocalRecordKind.WAREHOUSE -> LocalReferenceResult.Available(
                    LocalReferencePage(
                        query = query,
                        choices = listOf(
                            LocalReferenceChoice(
                                LocalRecordReference(LocalRecordKind.WAREHOUSE, warehouseId, Revision(1)),
                                LocalText("Main Store Warehouse", "المخزن الرئيسي للفرع"),
                            ),
                        ),
                        nextAfter = null,
                    ),
                )
                LocalRecordKind.SUPPLIER -> LocalReferenceResult.Available(
                    LocalReferencePage(
                        query = query,
                        choices = listOf(
                            LocalReferenceChoice(
                                LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId1, Revision(2)),
                                LocalText("Nile Roasters Co.", "شركة محامص النيل"),
                            ),
                            LocalReferenceChoice(
                                LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId2, Revision(1)),
                                LocalText("Delta Dairy Farms", "مزارع ألبان الدلتا"),
                            ),
                        ),
                        nextAfter = null,
                    ),
                )
                else -> LocalReferenceResult.Available(LocalReferencePage(query, emptyList(), null))
            }

        private fun sampleSkuRecords(): List<LocalRecord> = listOf(
            LocalRecord(
                reference = LocalRecordReference(LocalRecordKind.SKU, sku1, Revision(1)),
                title = LocalText("Espresso", "إسبريسو"),
                status = LocalText("6221000000014", "6221000000014"),
                values = listOf(
                    LocalRecordValue(LocalText("Price", "السعر"), LocalText("55.00 EGP", "55.00 ج.م")),
                    LocalRecordValue(LocalText("Quantity precision", "دقة الكمية"), LocalText("0", "0")),
                ),
            ),
            LocalRecord(
                reference = LocalRecordReference(LocalRecordKind.SKU, sku2, Revision(1)),
                title = LocalText("Cappuccino", "كابتشينو"),
                status = LocalText("6221000000021", "6221000000021"),
                values = listOf(
                    LocalRecordValue(LocalText("Price", "السعر"), LocalText("75.00 EGP", "75.00 ج.م")),
                    LocalRecordValue(LocalText("Quantity precision", "دقة الكمية"), LocalText("0", "0")),
                ),
            ),
            LocalRecord(
                reference = LocalRecordReference(LocalRecordKind.SKU, sku3, Revision(1)),
                title = LocalText("Butter Croissant", "كرواسون بالزبدة"),
                status = LocalText("6221000000038", "6221000000038"),
                values = listOf(
                    LocalRecordValue(LocalText("Price", "السعر"), LocalText("45.00 EGP", "45.00 ج.م")),
                    LocalRecordValue(LocalText("Quantity precision", "دقة الكمية"), LocalText("0", "0")),
                ),
            ),
            LocalRecord(
                reference = LocalRecordReference(LocalRecordKind.SKU, sku4, Revision(1)),
                title = LocalText("Fresh Orange Juice", "عصير برتقال طازج"),
                status = LocalText("6221000000045", "6221000000045"),
                values = listOf(
                    LocalRecordValue(LocalText("Price", "السعر"), LocalText("60.00 EGP", "60.00 ج.م")),
                    LocalRecordValue(LocalText("Quantity precision", "دقة الكمية"), LocalText("0", "0")),
                ),
            ),
        )

        private fun checkoutPage(query: LocalWorkflowQuery): LocalReadResult {
            if (query.reference?.kind == LocalRecordKind.ORDER) {
                val payable = "175.00"
                val atomicForm = LocalActionForm(
                    action = LocalAction.SALE_FINALIZE,
                    version = 3,
                    title = LocalText("Atomic counter checkout", "إتمام البيع الفوري"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(orderId), readOnly = true),
                        LocalFormField.Scalar(LocalField.EXPECTED_ORDER_REVISION, LocalText("Rev", "مراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
                        LocalFormField.Scalar(LocalField.SESSION_ID, LocalText("Session", "الجلسة"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(cashSessionId), readOnly = true),
                        LocalFormField.Scalar(LocalField.EXPECTED_SESSION_REVISION, LocalText("Session rev", "مراجعة الجلسة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
                        LocalFormField.Scalar(LocalField.AMOUNT, LocalText("Total", "الإجمالي"), LocalInputKind.DECIMAL, initialValue = LocalScalarValue.Decimal(payable), readOnly = true),
                        LocalFormField.Scalar(LocalField.COLLECTION_ID, LocalText("Collection", "التحصيل"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true),
                        LocalFormField.Scalar(LocalField.RESERVATION_ID, LocalText("Reservation", "الحجز"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true),
                        LocalFormField.Scalar(LocalField.SALE_ID, LocalText("Sale", "البيع"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(saleId), readOnly = true),
                        LocalFormField.Scalar(LocalField.STOCK_ISSUE_ID, LocalText("Stock issue", "الصرف"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true),
                        LocalFormField.Scalar(LocalField.PAYMENT_ID, LocalText("Payment", "الدفع"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true),
                        LocalFormField.Scalar(
                            LocalField.PAYMENT_METHOD,
                            LocalText("Method", "الوسيلة"),
                            LocalInputKind.CHOICE,
                            choices = listOf(
                                LocalChoice("CASH", LocalText("Cash", "نقدًا")),
                                LocalChoice("EXTERNAL", LocalText("Card", "بطاقة")),
                            ),
                            initialValue = LocalScalarValue.Choice("CASH"),
                        ),
                        LocalFormField.Scalar(
                            LocalField.TENDER_ID,
                            LocalText("Card tender", "بطاقة"),
                            LocalInputKind.CHOICE,
                            choices = listOf(
                                LocalChoice("visa", LocalText("Visa / Mastercard", "فيزا / ماستركارد"), requiresTerminal = true),
                                LocalChoice("meeza", LocalText("Meeza / Debit", "ميزة / خصم"), requiresTerminal = false),
                            ),
                            initialValue = LocalScalarValue.Choice("visa"),
                        ),
                        LocalFormField.Scalar(LocalField.PAYMENT_TERMINAL, LocalText("Terminal", "الجهاز"), LocalInputKind.TEXT, required = false),
                        LocalFormField.Scalar(LocalField.EXTERNAL_REFERENCE, LocalText("Reference", "المرجع"), LocalInputKind.TEXT, required = false),
                        LocalFormField.Scalar(LocalField.TENDERED_AMOUNT, LocalText("Tendered", "المدفوع"), LocalInputKind.DECIMAL, initialValue = LocalScalarValue.Decimal(payable)),
                        LocalFormField.Scalar(LocalField.EVIDENCE_ID, LocalText("Evidence", "الإثبات"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true),
                        LocalFormField.Scalar(LocalField.OCCURRED_AT, LocalText("At", "الوقت"), LocalInputKind.TEXT),
                    ),
                )
                return LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.CHECKOUT,
                        records = listOf(
                            LocalRecord(LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(1)), LocalText("Order #1042", "طلب #1042")),
                        ),
                        forms = listOf(atomicForm),
                    ),
                )
            }
            val createForm = LocalActionForm(
                action = LocalAction.ORDER_CREATE,
                version = 2,
                title = LocalText("Create order", "إنشاء طلب"),
                fields = listOf(
                    LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(orderId)),
                    LocalFormField.Scalar(LocalField.EXPECTED_CATALOG_REVISION, LocalText("Catalog rev", "مراجعة الكتالوج"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
                    LocalFormField.Scalar(LocalField.ACTIVITY, LocalText("Activity", "النشاط"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("RETAIL", LocalText("Retail", "تجزئة"))), initialValue = LocalScalarValue.Choice("RETAIL")),
                    LocalFormField.Scalar(LocalField.CHANNEL, LocalText("Channel", "القناة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر"))), initialValue = LocalScalarValue.Choice("COUNTER")),
                    LocalFormField.Lines(
                        LocalField.LINES,
                        LocalText("Lines", "الأسطر"),
                        listOf(
                            LocalFormField.Scalar(LocalField.SKU_ID, LocalText("SKU", "الصنف"), LocalInputKind.REFERENCE),
                            LocalFormField.Scalar(LocalField.QUANTITY, LocalText("Qty", "الكمية"), LocalInputKind.DECIMAL),
                        ),
                    ),
                ),
            )
            return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CHECKOUT, sampleSkuRecords(), listOf(createForm)))
        }

        private fun kitchenPage(foodQuery: LocalFoodUiQuery?): LocalReadResult {
            val foodPage = if (foodQuery is LocalFoodUiQuery.StationTasks) {
                LocalFoodUiPage(
                    query = foodQuery,
                    companyId = COMPANY_ID,
                    branchId = BRANCH_ID,
                    actorId = ACTOR_ID,
                    branchRevision = Revision(14),
                    observedAt = observedAt,
                    body = LocalFoodUiBody.Tasks(
                        listOf(
                            LocalFoodUiTask(
                                orderId = DomainId("00000000-0000-4000-8000-000000001061"),
                                orderStorageRevision = Revision(2),
                                portionId = DomainId("00000000-0000-4000-8000-000000001081"),
                                preparationDomainRevision = Revision(1),
                                taskId = DomainId("00000000-0000-4000-8000-000000001091"),
                                stationId = foodQuery.stationId,
                                description = if (isArabic) "شيش طاووق مشوي على الفحم" else "Chargrilled Chicken Shish Plate",
                                quantity = Quantity(unitId, 2L, 0),
                                itemNote = if (isArabic) "بدون بصل · صلصة ثوم إضافية" else "No onions · extra garlic sauce",
                                serviceReference = if (isArabic) "طاولة ٤" else "Table 4",
                                taskState = LocalFoodTaskState.QUEUED,
                                preparation = LocalFoodPreparation.QUEUED,
                                deliveryMode = LocalFoodDeliveryMode.DISPLAY,
                                seatNote = if (isArabic) "مقعد النافذة" else "Window booth",
                            ),
                            LocalFoodUiTask(
                                orderId = DomainId("00000000-0000-4000-8000-000000001062"),
                                orderStorageRevision = Revision(1),
                                portionId = DomainId("00000000-0000-4000-8000-000000001082"),
                                preparationDomainRevision = Revision(2),
                                taskId = DomainId("00000000-0000-4000-8000-000000001092"),
                                stationId = foodQuery.stationId,
                                description = if (isArabic) "برجر لحم أنجوس مزدوج" else "Double Angus Smash Burger",
                                quantity = Quantity(unitId, 1L, 0),
                                itemNote = if (isArabic) "استواء متوسط · بطاطس مقرمشة" else "Medium well · crispy fries",
                                serviceReference = if (isArabic) "طاولة ٧" else "Table 7",
                                taskState = LocalFoodTaskState.STARTED,
                                preparation = LocalFoodPreparation.PREPARING,
                                deliveryMode = LocalFoodDeliveryMode.DISPLAY,
                            ),
                            LocalFoodUiTask(
                                orderId = DomainId("00000000-0000-4000-8000-000000001063"),
                                orderStorageRevision = Revision(3),
                                portionId = DomainId("00000000-0000-4000-8000-000000001083"),
                                preparationDomainRevision = Revision(3),
                                taskId = DomainId("00000000-0000-4000-8000-000000001093"),
                                stationId = foodQuery.stationId,
                                description = if (isArabic) "سلطة سيزر بالدجاج المشوي" else "Grilled Chicken Caesar Salad",
                                quantity = Quantity(unitId, 1L, 0),
                                itemNote = if (isArabic) "الصلصة على الجانب" else "Dressing on the side",
                                serviceReference = if (isArabic) "سفري #١٨" else "Takeaway #18",
                                taskState = LocalFoodTaskState.READY,
                                preparation = LocalFoodPreparation.READY,
                                deliveryMode = LocalFoodDeliveryMode.DISPLAY,
                            ),
                        ),
                    ),
                )
            } else {
                LocalFoodUiPage(
                    query = LocalFoodUiQuery.ConfiguredStations(),
                    companyId = COMPANY_ID,
                    branchId = BRANCH_ID,
                    actorId = ACTOR_ID,
                    branchRevision = Revision(14),
                    observedAt = observedAt,
                    body = LocalFoodUiBody.Stations(
                        listOf(
                            LocalFoodUiStation(
                                stationId = DomainId("00000000-0000-4000-8000-000000001071"),
                                names = LocalText("Hot Grill Station", "محطة الشواية الساخنة"),
                                active = true,
                                deliveryMode = LocalFoodDeliveryMode.DISPLAY,
                                configurationStorageRevision = Revision(3),
                            ),
                            LocalFoodUiStation(
                                stationId = DomainId("00000000-0000-4000-8000-000000001072"),
                                names = LocalText("Barista & Espresso Bar", "ركن الباريستا والإسبريسو"),
                                active = true,
                                deliveryMode = LocalFoodDeliveryMode.DISPLAY,
                                configurationStorageRevision = Revision(3),
                            ),
                        ),
                    ),
                )
            }
            return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.KITCHEN, emptyList(), emptyList(), food = foodPage))
        }

        private fun reportPage(reportQuery: LocalBranchReportQuery): LocalReadResult {
            val page = if (reportQuery.section == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY) {
                LocalBranchReportPage(
                    section = LocalBranchReportSection.WHOLE_PERIOD_SUMMARY,
                    after = null,
                    nextAfter = null,
                    branchRevision = Revision(48),
                    observedAt = observedAt,
                    actorId = ACTOR_ID,
                    companyId = COMPANY_ID,
                    branchId = BRANCH_ID,
                    documents = emptyList(),
                    wholePeriodSummary = LocalBranchWholePeriodSummary(
                        currency = Currency.EGP,
                        wholePeriod = true,
                        truncated = false,
                        costAndMarginRedacted = true,
                        periodFromInclusive = reportQuery.periodFromInclusive,
                        periodThroughExclusive = reportQuery.periodThroughExclusive,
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
                        containerDepositCount = 4,
                        containerDepositCollected = Money(Currency.EGP, 8_000L),
                        containerDepositRefunded = Money(Currency.EGP, 6_000L),
                        containerDepositOutstanding = Money(Currency.EGP, 2_000L),
                        collectionCount = 128,
                        collectionsLockedPayable = Money(Currency.EGP, 3_305_000L),
                        collectionsActualCollected = Money(Currency.EGP, 3_305_000L),
                        collectionsRemainingPayable = Money(Currency.EGP, 0L),
                        unresolvedCollectionAttempts = 0,
                    ),
                )
            } else {
                LocalBranchReportPage(
                    section = reportQuery.section,
                    after = null,
                    nextAfter = null,
                    branchRevision = Revision(48),
                    observedAt = observedAt,
                    actorId = ACTOR_ID,
                    companyId = COMPANY_ID,
                    branchId = BRANCH_ID,
                    documents = listOf(
                        LocalBranchReportDocument(
                            id = cashSessionId,
                            revision = Revision(1),
                            status = LocalText("OPEN", "مفتوحة"),
                            relatedDocumentId = null,
                            cashSessionId = cashSessionId,
                            cashSessionBusinessDate = null,
                            pendingCount = 0,
                            amounts = listOf(
                                LocalBranchReportAmount(LocalText("Expected cash", "النقدية المتوقعة"), Money(Currency.EGP, 428_000L)),
                            ),
                        ),
                    ),
                )
            }
            return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.REPORTS, emptyList(), emptyList(), branchReport = page))
        }

        override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
            stagedByOp[intent.operationId] = intent
            return LocalStageResult.Staged(
                LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name), submitAllowed = true),
            )
        }

        override suspend fun submit(operationId: OperationId): LocalOperationResult {
            val action = stagedByOp[operationId]?.action ?: LocalAction.ORDER_CREATE
            val ref = if (action == LocalAction.ORDER_CREATE || action == LocalAction.ORDER_REPLACE) {
                LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(1))
            } else {
                LocalRecordReference(LocalRecordKind.SALE, saleId, Revision(1))
            }
            return LocalOperationResult.Recorded(
                operationId = operationId,
                decision = LocalRecordedDecision.APPLIED,
                message = LocalText("Committed", "تم الحفظ"),
                result = LocalRecord(ref, LocalText("Recorded", "مسجل")),
                originalAction = action,
            )
        }

        override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
            pendingQueue.removeAll { it.operationId == operationId }
            return LocalAcknowledgementResult.Acknowledged(operationId)
        }

        override suspend fun lookup(operationId: OperationId): LocalOperationResult =
            LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)

        override suspend fun pending(cursor: String?): LocalPendingResult =
            LocalPendingResult.Available(pendingQueue.toList())
    }

    private class FakePeripheralGateway(
        initialConfig: LocalPeripheralStationConfig = LocalPeripheralStationConfig(
            printerEnabled = true,
            printerHost = "192.168.1.50",
            printerPort = 9100,
            drawerEnabled = true,
            scannerEnabled = true,
            scaleEnabled = true,
        ),
    ) : LocalPeripheralHardwareGateway {
        private val mutableConfig = MutableStateFlow(initialConfig)
        override val capabilities = LocalPeripheralDriverCapabilities(
            platformFamily = PlatformFamily.DESKTOP,
            supportsTcpEscPos = true,
            supportsUsbEscPos = true,
            supportsBluetoothEscPos = false,
            supportsSerialScanner = true,
            supportsSerialScale = true,
            transportNotes = LocalText(
                "Desktop native drivers: TCP/IP 9100 ESC/POS, USB/Serial ESC/POS, HID scanner, EAN-13 & RS-232 scales.",
                "برامج تشغيل سطح المكتب: طابعات الشبكة TCP/IP 9100، وطابعات USB، وماسح HID، وموازين EAN-13 وRS-232.",
            ),
        )
        override val config: StateFlow<LocalPeripheralStationConfig> = mutableConfig.asStateFlow()

        override fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit> {
            val err = config.validate()
            if (err != null) return Result.failure(IllegalArgumentException(err))
            mutableConfig.value = config
            return Result.success(Unit)
        }

        override suspend fun printReceipt(document: LocalReceiptPrintDocument) =
            LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.50:9100", 384)

        override suspend fun kickCashDrawer(purpose: String) =
            LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.50:9100", 5)

        override suspend fun readLiveScaleWeight(kilogramUnitId: DomainId, requirePositiveSaleWeight: Boolean) =
            LocalLiveScaleReadResult.Unavailable("No physical scale attached in test")

        override fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> = emptyList()

        override fun parseSerialScaleFrame(frameBytes: ByteArray, kilogramUnitId: DomainId, requirePositiveSaleWeight: Boolean) =
            ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE, "Not attached")
    }

    private class FakeSetupController(initial: LocalSetupView = LocalSetupView()) : LocalSetupController {
        override val state: StateFlow<LocalSetupView> = MutableStateFlow(initial)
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

    private fun sampleNativeSetupView() = LocalSetupNativeView(
        branchName = "Cairo Flagship Branch",
        organizationId = ORG_ID,
        companyId = COMPANY_ID,
        branchId = BRANCH_ID,
        allocationId = DomainId("00000000-0000-4000-8000-000000000104"),
        installationId = DomainId("00000000-0000-4000-8000-000000000105"),
        deviceId = DomainId("00000000-0000-4000-8000-000000000106"),
        firstActorId = ACTOR_ID,
        targetFingerprint = "sha256:9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
        nativeBindingDigest = "0123456789abcdef".repeat(4),
        protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
    )

    private companion object {
        const val DESKTOP_W = 1366
        const val DESKTOP_H = 768
        const val TABLET_W = 800
        const val TABLET_H = 1280
        const val PHONE_W = 390
        const val PHONE_H = 844

        val ORG_ID = DomainId("00000000-0000-4000-8000-000000000101")
        val COMPANY_ID = DomainId("00000000-0000-4000-8000-000000000102")
        val BRANCH_ID = DomainId("00000000-0000-4000-8000-000000000103")
        val ACTOR_ID = DomainId("00000000-0000-4000-8000-000000000901")
    }
}
