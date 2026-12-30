@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.ukkera.pos.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalReceiptPrintDocument
import com.ukkera.pos.app.setup.LocalEntryScreen
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInputs
import com.ukkera.pos.app.setup.LocalSetupMaintenanceOutcome
import com.ukkera.pos.app.setup.LocalSetupMaintenanceView
import com.ukkera.pos.app.setup.LocalSetupNativeView
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.StorageMaintenanceSection
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.Copy
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalPeripheralsSettingsSection
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAccountSummary
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalAdministrationView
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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.max
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cross-platform (Linux / Windows / macOS) UI telemetry, recomposition stability, leak-soak,
 * idle CPU, and 42-screen (21 real-user workspaces x EN LTR + AR RTL) 1280x820 visual screenshot
 * capture suite.
 *
 * Outputs structured JSON telemetry and PNG screenshots under `build/reports/overnight-telemetry/`
 * (or `-Dpos.overnight.telemetryDir=...`) for full cross-platform visual inspection.
 */
class OvernightUiTelemetryAndVisualCaptureTest {

    private fun telemetryDir(): Path {
        val dir = Path.of(System.getProperty("pos.overnight.telemetryDir", "build/reports/overnight-telemetry"))
        Files.createDirectories(dir.resolve("screenshots"))
        return dir
    }

    private fun ComposeUiTest.captureWindowPng(
        screenshotsDir: Path,
        fileName: String,
    ): CapturedScreenshotMeta {
        waitForIdle()
        val startNanos = System.nanoTime()
        val roots = onAllNodes(isRoot())
        val fetched = roots.fetchSemanticsNodes()
        val windowIndex = fetched.indexOfFirst { it.size.width == CAPTURE_WIDTH && it.size.height == CAPTURE_HEIGHT }
            .takeIf { it >= 0 } ?: 0
        val awtImage = roots[windowIndex].captureToImage().toAwtImage()
        val renderMs = (System.nanoTime() - startNanos) / 1_000_000.0
        assertEquals(CAPTURE_WIDTH, awtImage.width, "$fileName width mismatch")
        assertEquals(CAPTURE_HEIGHT, awtImage.height, "$fileName height mismatch")

        val distinctColors = HashSet<Int>()
        var y = 16
        while (y < CAPTURE_HEIGHT) {
            var x = 16
            while (x < CAPTURE_WIDTH) {
                distinctColors.add(awtImage.getRGB(x, y))
                x += 32
            }
            y += 32
        }
        assertTrue(distinctColors.size >= 4, "$fileName looks blank/flat (only ${distinctColors.size} distinct sampled colors)")

        val baos = ByteArrayOutputStream()
        assertTrue(ImageIO.write(awtImage, "png", baos), "PNG encode failed for $fileName")
        val pngBytes = baos.toByteArray()
        assertTrue(pngBytes.size > 4_096, "$fileName PNG unexpectedly small (${pngBytes.size} bytes)")
        assertEquals(0x89.toByte(), pngBytes[0], "$fileName PNG magic[0]")
        assertEquals(0x50.toByte(), pngBytes[1], "$fileName PNG magic[1]")
        assertEquals(0x4E.toByte(), pngBytes[2], "$fileName PNG magic[2]")
        assertEquals(0x47.toByte(), pngBytes[3], "$fileName PNG magic[3]")

        Files.write(screenshotsDir.resolve(fileName), pngBytes)
        return CapturedScreenshotMeta(
            fileName = fileName,
            width = CAPTURE_WIDTH,
            height = CAPTURE_HEIGHT,
            bytes = pngBytes.size,
            distinctSampledColors = distinctColors.size,
            renderMs = renderMs,
        )
    }

    private fun ComposeUiTest.settleUi() {
        waitForIdle()
        Thread.sleep(60)
        waitForIdle()
    }

    private fun capturePng(
        screenshotsDir: Path,
        fileName: String,
        language: AppLanguage,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ): CapturedScreenshotMeta {
        var meta: CapturedScreenshotMeta? = null
        runDesktopComposeUiTest(width = CAPTURE_WIDTH, height = CAPTURE_HEIGHT) {
            setContent {
                CompositionLocalProvider(
                    LocalAppLanguage provides language,
                    LocalLayoutDirection provides language.direction,
                ) {
                    content()
                }
            }
            meta = captureWindowPng(screenshotsDir, fileName)
        }
        return checkNotNull(meta)
    }

    @Test
    fun measureUiTelemetrySoakIdleCpuAndCaptureFortyTwoBilingualScreenshots() {
        val outDir = telemetryDir()
        val screenshotsDir = outDir.resolve("screenshots")
        val platform = PlatformCapabilities(PlatformFamily.DESKTOP)

        // 1. Cold launch to first interactive rendered frame.
        var coldLaunchFirstFrameMs = 0.0
        runDesktopComposeUiTest(width = CAPTURE_WIDTH, height = CAPTURE_HEIGHT) {
            val coldStartNanos = System.nanoTime()
            val coldRuntime = UkkeraRuntime(AppDependencies(platform = platform))
            try {
                setContent { UkkeraApp(coldRuntime) }
                waitForIdle()
                coldLaunchFirstFrameMs = (System.nanoTime() - coldStartNanos) / 1_000_000.0
            } finally {
                runOnUiThread { coldRuntime.close() }
            }
        }

        // 2. 100-cycle navigation latency + 50-cycle cashier add/checkout latency + 100-cycle UI heap/thread soak.
        System.gc()
        Thread.sleep(50)
        val heapBeforeMb = usedHeapMb()
        val threadsBefore = ManagementFactory.getThreadMXBean().threadCount

        val navLatenciesMs = ArrayList<Double>(100)
        val tapRenderLatenciesMs = ArrayList<Double>(50)
        runDesktopComposeUiTest(width = CAPTURE_WIDTH, height = CAPTURE_HEIGHT) {
            val navRuntime = UkkeraRuntime(AppDependencies(platform = platform))
            try {
                runOnUiThread { navRuntime.openTraining(company = false, navRuntime.navigator.token()) }
                setContent { UkkeraApp(navRuntime) }
                waitForIdle()

                val areas = listOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.REPORTS, AppArea.STOCK, AppArea.SETUP)
                for (i in 0 until 100) {
                    val targetArea = areas[i % areas.size]
                    val t0 = System.nanoTime()
                    runOnUiThread { navRuntime.navigate(NavigationAction.SelectArea(targetArea), navRuntime.navigator.token()) }
                    waitForIdle()
                    navLatenciesMs.add((System.nanoTime() - t0) / 1_000_000.0)
                }

                // Switch back to Cashier and run 50 tap-to-render add + review-total + clear cycles.
                runOnUiThread { navRuntime.navigate(NavigationAction.SelectArea(AppArea.CASHIER), navRuntime.navigator.token()) }
                waitForIdle()

                val training = checkNotNull(navRuntime.rootScope.session.training)
                val catalog = TrainingWorkspace.products
                for (i in 0 until 50) {
                    val product = catalog[i % catalog.size]
                    val t0 = System.nanoTime()
                    runOnUiThread { assertTrue(training.add(product.id)) }
                    waitForIdle()
                    runOnUiThread { navRuntime.navigate(NavigationAction.Push(AppRoute.QuotePreview), navRuntime.navigator.token()) }
                    waitForIdle()
                    runOnUiThread {
                        navRuntime.navigate(NavigationAction.Back, navRuntime.navigator.token())
                        training.clear()
                    }
                    waitForIdle()
                    tapRenderLatenciesMs.add((System.nanoTime() - t0) / 1_000_000.0)
                }
            } finally {
                runOnUiThread { navRuntime.close() }
            }
        }

        // 3. Idle recomposition stability (must be 0 idle recompositions) + 3-second idle CPU check.
        val recompositions = AtomicInteger(0)
        var idleRecompositionDelta = -1
        var idleCpuPercent = 0.0
        runDesktopComposeUiTest(width = CAPTURE_WIDTH, height = CAPTURE_HEIGHT) {
            val idleRuntime = UkkeraRuntime(AppDependencies(platform = platform))
            try {
                runOnUiThread { idleRuntime.openTraining(company = false, idleRuntime.navigator.token()) }
                setContent {
                    SideEffect { recompositions.incrementAndGet() }
                    UkkeraApp(idleRuntime)
                }
                waitForIdle()
                val countBeforeIdle = recompositions.get()
                val cpuBeforeNanos = processCpuTimeNanos()
                val wallBeforeNanos = System.nanoTime()
                for (tick in 1..10) {
                    Thread.sleep(300)
                    waitForIdle()
                }
                val wallDeltaNanos = max(1L, System.nanoTime() - wallBeforeNanos)
                val cpuDeltaNanos = max(0L, processCpuTimeNanos() - cpuBeforeNanos)
                val processors = max(1, Runtime.getRuntime().availableProcessors())
                idleCpuPercent = (cpuDeltaNanos.toDouble() / wallDeltaNanos.toDouble()) * 100.0 / processors.toDouble()
                idleRecompositionDelta = recompositions.get() - countBeforeIdle
            } finally {
                runOnUiThread { idleRuntime.close() }
            }
        }
        assertEquals(0, idleRecompositionDelta, "Expected 0 idle recompositions when no state changes occur")

        System.gc()
        Thread.sleep(50)
        val heapAfterMb = usedHeapMb()
        val threadsAfter = ManagementFactory.getThreadMXBean().threadCount
        val heapDeltaMb = heapAfterMb - heapBeforeMb
        val threadsDelta = threadsAfter - threadsBefore

        // 4. Capture 42 crisp 1280x820 screenshots across all 21 real-user workspaces in EN (LTR) + AR (RTL).
        val captured = ArrayList<CapturedScreenshotMeta>(42)
        val languages = listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")

        // Pair 01: Welcome / Bootstrap entry screen
        for ((lang, suffix) in languages) {
            val rt = UkkeraRuntime(AppDependencies(platform = platform))
            rt.changeLanguage(lang)
            try {
                captured += capturePng(screenshotsDir, "01_welcome_$suffix.png", lang) { UkkeraApp(rt) }
            } finally {
                rt.close()
            }
        }

        // Pair 02: Branch Sign-In screen
        for ((lang, suffix) in languages) {
            val rt = UkkeraRuntime(AppDependencies(platform = platform))
            rt.changeLanguage(lang)
            rt.openSignIn(company = false, rt.navigator.token())
            try {
                captured += capturePng(screenshotsDir, "02_branch_signin_$suffix.png", lang) { UkkeraApp(rt, onLocalSetupRequest = {}) }
            } finally {
                rt.close()
            }
        }

        // Pair 03: Setup First Account with human-friendly defaults (minutes/hours, advanced toggle)
        val nativeSetupView = LocalSetupNativeView(
            branchName = "Ukkera Flagship Branch",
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
        for ((lang, suffix) in languages) {
            captured += capturePng(screenshotsDir, "03_setup_first_account_$suffix.png", lang) {
                PosTheme {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
                        Column(
                            modifier = Modifier.fillMaxSize().widthIn(max = 960.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            LocalSetupFirstAccountInputs(
                                native = nativeSetupView,
                                headLogin = "company.head",
                                enabled = true,
                                prepare = {},
                            )
                        }
                    }
                }
            }
        }

        // Pair 04: Guided LAN Pairing invite verification screen (EN + AR)
        val lanInvite = LocalLanPairingInviteV1(
            scope = BranchScope(ORG_ID, COMPANY_ID, BRANCH_ID),
            hostAddress = "192.168.1.42",
            hostPort = 18443,
            pairingToken = "a1b2c3d4e5f60718293a4b5c6d7e8f90",
        )
        for ((lang, suffix) in languages) {
            captured += capturePng(screenshotsDir, "04_qr_lan_pairing_$suffix.png", lang) {
                PosTheme {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(28.dp)) {
                        Column(
                            modifier = Modifier.fillMaxSize().widthIn(max = 880.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            com.ukkera.pos.app.ui.PosCard {
                                com.ukkera.pos.app.setup.GuidedPairingInviteCard(
                                    identityReceivedOnLan = true,
                                    matchCode = com.ukkera.pos.app.setup.computePairingMatchCodeV1(
                                        scope = lanInvite.scope,
                                        sessionTag = lanInvite.pairingToken,
                                        deviceId = DomainId("00000000-0000-4000-8000-000000000902"),
                                        materialDigestHex = "ab".repeat(32),
                                    ),
                                    manualHostPortHint = lanInvite.hostAddress + ":" + lanInvite.hostPort,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Pairs 05..19: Live signed-in UkkeraApp workspaces (all 10 nav areas + scroll cue + every real-user workflow)
        for ((lang, suffix) in languages) {
            val isEn = lang == AppLanguage.ENGLISH
            val peripherals = TelemetryPeripheralGateway()
            val workflows = VisualCaptureWorkflowGateway(isArabic = !isEn)
            val adminGateway = VisualCaptureAdminGateway()
            val displayContext = SessionDisplayContext(
                actorId = ACTOR_ID,
                companyId = COMPANY_ID,
                branchId = BRANCH_ID,
                actorName = if (isEn) "Mona (Branch Manager)" else "منى (مديرة الفرع)",
                companyName = if (isEn) "Ukkera Retail" else "عُكّرة للتجزئة",
                branchName = if (isEn) "Cairo Flagship Branch" else "فرع القاهرة الرئيسي",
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
                override val display = displayContext
                override val workflows: LocalWorkflowGateway = workflows
                override val administration: LocalAdministrationUiGateway = adminGateway
                override val lifecycle: StateFlow<LocalSessionLifecycle> = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
                override fun isCurrent(): Boolean = true
                override suspend fun current(): LocalSessionCheckResult = awaitCancellation()
                override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
                override suspend fun mayRestore(route: AppRoute): Boolean = true
                override fun close() {}
            }
            val branchGateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(session)
            }

            runDesktopComposeUiTest(width = CAPTURE_WIDTH, height = CAPTURE_HEIGHT) {
                val rt = UkkeraRuntime(
                    AppDependencies(
                        branchGateway = branchGateway,
                        platform = platform,
                        peripherals = peripherals,
                    ),
                )
                try {
                    runOnUiThread {
                        rt.changeLanguage(lang)
                        rt.openSignIn(company = false, rt.navigator.token())
                    }
                    setContent { UkkeraApp(rt) }
                    waitForIdle()

                    val accountLabel = runBlocking { getString(if (isEn) Copy.ACCOUNT.en else Copy.ACCOUNT.ar) }
                    val passwordLabel = runBlocking { getString(if (isEn) Copy.PASSWORD.en else Copy.PASSWORD.ar) }
                    val signInLabel = runBlocking { getString(if (isEn) Copy.SIGN_IN.en else Copy.SIGN_IN.ar) }
                    onNodeWithText(accountLabel).performTextInput("mona.cashier")
                    onNodeWithText(passwordLabel).performTextInput("pass1234")
                    onNodeWithText(signInLabel).performClick()

                    // Pair 05: Fast Live Touch Cashier Register + populated cart + nav-rail scroll cue
                    val espressoLabel = if (isEn) "Espresso" else "إسبريسو"
                    val cappuccinoLabel = if (isEn) "Cappuccino" else "كابتشينو"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(espressoLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(cappuccinoLabel).onFirst().performClick()
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "05_cashier_fast_register_$suffix.png")

                    // Pair 06: Fast Cashier Pay Cash Confirmation modal (Master total + +50 quick tender + live change)
                    val payCashLabel = if (isEn) "Pay Cash" else "الدفع نقدًا"
                    val confirmPayLabel = if (isEn) "Confirm payment" else "تأكيد الدفع"
                    onNodeWithText(payCashLabel).performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(confirmPayLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    onNodeWithText(if (isEn) "+50" else "+٥٠").performClick()
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "06_cashier_pay_cash_modal_$suffix.png")

                    // Pair 07: Fast Cashier Completed Sale Instant Receipt Card + Reprint
                    val completeSaleLabel = if (isEn) "Complete sale" else "إتمام البيع"
                    val saleCompletedLabel = if (isEn) "Sale completed" else "تم البيع بنجاح"
                    onNodeWithText(completeSaleLabel).performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(saleCompletedLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "07_cashier_completed_receipt_$suffix.png")

                    // Pair 08: Orders Clickable Quick Controls + Reprint row
                    runOnUiThread {
                        rt.navigate(NavigationAction.SelectArea(AppArea.ORDERS), rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.ORDERS }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "08_orders_quick_controls_$suffix.png")

                    // Pair 09: Supervisor Exceptions & Reconciliation workspace with bilingual filter chips
                    val exceptionsChip = runBlocking { getString(if (isEn) Copy.EXCEPTIONS.en else Copy.EXCEPTIONS.ar) }
                    onNodeWithText(if (isEn) "Views" else "العروض").performClick()
                    onNodeWithText(exceptionsChip).performClick()
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.EXCEPTIONS }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "09_supervisor_exceptions_$suffix.png")

                    // Pair 15: Returns & Original Receipt Lookup (in Orders area)
                    val returnsChip = if (isEn) "Returns & refunds" else "المرتجعات والاسترداد"
                    onNodeWithText(returnsChip).performClick()
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.RETURNS }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "15_returns_$suffix.png")

                    // Pair 16: Food & Dining checks/floor (in Orders area)
                    val foodChip = if (isEn) "Food service" else "خدمة المطعم والمقهى"
                    onNodeWithText(foodChip).performClick()
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.FOOD }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "16_food_dining_$suffix.png")

                    // Pair 17: Kitchen Display (KDS) populated station ticket board (in Orders area)
                    runOnUiThread { rt.openDestination(AppRoute.Kitchen, rt.navigator.token()) }
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.KITCHEN }
                    settleUi()
                    val openStationBtn = if (isEn) "Open station queue" else "فتح طابور المحطة"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(openStationBtn, substring = false).fetchSemanticsNodes().isNotEmpty()
                    }
                    onAllNodesWithText(openStationBtn, substring = false).onFirst().performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        workflows.lastFoodQuery.get() is LocalFoodUiQuery.StationTasks
                    }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "17_kitchen_kds_$suffix.png")

                    // Pair 10: Cash Drawer with "Open cash drawer (No Sale)"
                    runOnUiThread { rt.navigate(NavigationAction.SelectArea(AppArea.DRAWER), rt.navigator.token()) }
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.CASH }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "10_cash_drawer_controls_$suffix.png")

                    // Pair 11: Catalog Guided 3-Step Stepper
                    runOnUiThread { rt.navigate(NavigationAction.SelectArea(AppArea.CATALOG), rt.navigator.token()) }
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.CATALOG }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "11_catalog_guided_stepper_$suffix.png")

                    // Pair 13: Inventory Clickable Quick Lookup (default in Stock area)
                    runOnUiThread { rt.navigate(NavigationAction.SelectArea(AppArea.STOCK), rt.navigator.token()) }
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.INVENTORY }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "13_inventory_quick_lookup_$suffix.png")

                    // Pair 12: Receiving Clickable Quick Controls (Receiving chip in Stock area)
                    val receivingChip = runBlocking { getString(if (isEn) Copy.RECEIVING.en else Copy.RECEIVING.ar) }
                    onNodeWithText(receivingChip).performClick()
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.RECEIVING }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "12_receiving_quick_controls_$suffix.png")

                    // Pair 14: Purchasing Suppliers & POs
                    runOnUiThread { rt.navigate(NavigationAction.SelectArea(AppArea.PURCHASING), rt.navigator.token()) }
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.PURCHASING }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "14_purchasing_$suffix.png")

                    // Pair 18: Local Branch Reports with UTC Period Presets + Whole-period summary totals
                    runOnUiThread {
                        rt.navigate(NavigationAction.SelectArea(AppArea.REPORTS), rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.REPORTS }
                    settleUi()
                    val wholePeriodChip = if (isEn) "Whole-period summary" else "ملخص الفترة الكاملة"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(wholePeriodChip, substring = false).fetchSemanticsNodes().isNotEmpty()
                    }
                    onAllNodesWithText(wholePeriodChip, substring = false).onFirst().performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        workflows.lastReportSection.get() == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
                    }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "18_reports_utc_presets_$suffix.png")

                    // Pair 19: People / Employee Management directory
                    runOnUiThread { rt.navigate(NavigationAction.SelectArea(AppArea.PEOPLE), rt.navigator.token()) }
                    waitUntil(timeoutMillis = 8_000) { adminGateway.readCount.get() > 0 }
                    settleUi()
                    captured += captureWindowPng(screenshotsDir, "19_people_employees_$suffix.png")
                } finally {
                    runOnUiThread { rt.close() }
                }
            }
        }

        // Pair 20: Station Peripherals Settings (Thermal Printer, Cash Drawer, Scanner, Scale)
        for ((lang, suffix) in languages) {
            val gw = TelemetryPeripheralGateway()
            captured += capturePng(screenshotsDir, "20_peripherals_settings_$suffix.png", lang) {
                PosTheme {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
                        Column(
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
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
        }

        // Pair 21: Storage Maintenance & Safe History Compaction panel
        val maintenanceView = LocalSetupView(
            phase = LocalSetupPhase.INSTALLATION_RETAINED,
            storageMaintenance = LocalSetupMaintenanceView(
                retentionDays = 90,
                minimumCursorLagPositions = 4_096L,
                minimumCursorLagBytes = 4_194_304L,
                headSequence = 24_800L,
                effectiveProtectedFloor = 20_704L,
                eligibleOperationCount = 1_450L,
                eligibleRawBytes = 4_850_000L,
                hasActiveHolds = false,
                openOperationalRecordCount = 2,
                outcome = LocalSetupMaintenanceOutcome.COMPACTED,
                compactedOperations = 1_200L,
                clientArchivePruneSupported = true,
            ),
        )
        for ((lang, suffix) in languages) {
            val setupController = TelemetrySetupController()
            captured += capturePng(screenshotsDir, "21_storage_maintenance_$suffix.png", lang) {
                PosTheme {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
                        Column(Modifier.fillMaxSize()) {
                            StorageMaintenanceSection(
                                view = maintenanceView,
                                controller = setupController,
                                enabled = true,
                            )
                        }
                    }
                }
            }
        }

        assertEquals(42, captured.size, "Expected 42 bilingual screenshots (21 EN + 21 AR)")
        assertTrue(threadsDelta <= 8, "Unexpected live thread growth across 100-cycle UI soak: delta=$threadsDelta")

        val sortedCaptured = captured.sortedBy { it.fileName }
        val json = buildString {
            append("{\n")
            append("  \"os\": \"${escapeJson(System.getProperty("os.name").orEmpty())}\",\n")
            append("  \"arch\": \"${escapeJson(System.getProperty("os.arch").orEmpty())}\",\n")
            append("  \"javaVersion\": \"${escapeJson(System.getProperty("java.version").orEmpty())}\",\n")
            append("  \"coldLaunchFirstFrameMs\": ${fmt(coldLaunchFirstFrameMs)},\n")
            append("  \"navigation100CyclesMs\": {\n")
            append("    \"p50\": ${fmt(percentile(navLatenciesMs, 50.0))},\n")
            append("    \"p95\": ${fmt(percentile(navLatenciesMs, 95.0))},\n")
            append("    \"p99\": ${fmt(percentile(navLatenciesMs, 99.0))},\n")
            append("    \"max\": ${fmt(navLatenciesMs.max())}\n")
            append("  },\n")
            append("  \"tapToRender50CyclesMs\": {\n")
            append("    \"p50\": ${fmt(percentile(tapRenderLatenciesMs, 50.0))},\n")
            append("    \"p95\": ${fmt(percentile(tapRenderLatenciesMs, 95.0))},\n")
            append("    \"max\": ${fmt(tapRenderLatenciesMs.max())}\n")
            append("  },\n")
            append("  \"idleRecompositionCount3s\": $idleRecompositionDelta,\n")
            append("  \"idleCpuPercent3s\": ${fmt(idleCpuPercent)},\n")
            append("  \"soakMemoryMb\": {\n")
            append("    \"before\": ${fmt(heapBeforeMb)},\n")
            append("    \"after\": ${fmt(heapAfterMb)},\n")
            append("    \"delta\": ${fmt(heapDeltaMb)}\n")
            append("  },\n")
            append("  \"soakThreads\": {\n")
            append("    \"before\": $threadsBefore,\n")
            append("    \"after\": $threadsAfter,\n")
            append("    \"delta\": $threadsDelta\n")
            append("  },\n")
            append("  \"screenshots\": [\n")
            sortedCaptured.forEachIndexed { idx, s ->
                val comma = if (idx == sortedCaptured.lastIndex) "" else ","
                append("    {\"file\": \"${s.fileName}\", \"width\": ${s.width}, \"height\": ${s.height}, \"bytes\": ${s.bytes}, \"distinctColors\": ${s.distinctSampledColors}, \"renderMs\": ${fmt(s.renderMs)}}$comma\n")
            }
            append("  ]\n")
            append("}\n")
        }
        val reportFile = outDir.resolve("ui-telemetry.json")
        Files.writeString(reportFile, json)
        assertTrue(Files.size(reportFile) > 100L)
    }

    private fun ComposeUiTest.captureSizedWindowPng(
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
        assertTrue(ImageIO.write(awtImage, "png", baos), "PNG encode failed for $fileName")
        Files.write(dir.resolve(fileName), baos.toByteArray())
    }

    @Test
    fun captureMultiViewportResponsiveScreenshots() {
        val outDir = telemetryDir()
        val viewportsDir = outDir.resolve("screenshots").resolve("viewports")
        Files.createDirectories(viewportsDir)
        val platform = PlatformCapabilities(PlatformFamily.DESKTOP)
        val languages = listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")

        for ((lang, suffix) in languages) {
            val isEn = lang == AppLanguage.ENGLISH
            // 1. Compact Phone (390x844): Entry, Welcome, Live Cashier + Bottom Nav, More Sheet, Orders, Cash Drawer, People
            runDesktopComposeUiTest(width = 390, height = 844) {
                setContent {
                    LocalEntryScreen(
                        language = lang,
                        onLanguageChange = {},
                        onSetup = {},
                        onEmployee = {},
                        onDemo = {},
                    )
                }
                settleUi()
                captureSizedWindowPng(viewportsDir, "phone_390_01_entry_$suffix.png", 390, 844)
            }

            runDesktopComposeUiTest(width = 390, height = 844) {
                val rt = UkkeraRuntime(AppDependencies(platform = platform))
                try {
                    runOnUiThread { rt.changeLanguage(lang) }
                    setContent { UkkeraApp(rt, onLocalSetupRequest = {}) }
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "phone_390_02_welcome_$suffix.png", 390, 844)
                } finally {
                    runOnUiThread { rt.close() }
                }
            }

            val workflows = VisualCaptureWorkflowGateway(isArabic = !isEn)
            val adminGateway = VisualCaptureAdminGateway()
            val peripherals = TelemetryPeripheralGateway()
            val displayContext = SessionDisplayContext(
                actorId = ACTOR_ID,
                companyId = COMPANY_ID,
                branchId = BRANCH_ID,
                actorName = if (isEn) "Mona (Manager)" else "منى (مديرة الفرع)",
                companyName = if (isEn) "Ukkera Retail" else "عُكّرة للتجزئة",
                branchName = if (isEn) "Cairo Flagship" else "فرع القاهرة",
                allowedAreas = setOf(
                    AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK,
                    AppArea.CATALOG, AppArea.PURCHASING, AppArea.REPORTS, AppArea.PEOPLE,
                    AppArea.DEVICES, AppArea.SETUP,
                ),
            )
            val session = object : BranchUiSession {
                override val display = displayContext
                override val workflows: LocalWorkflowGateway = workflows
                override val administration: LocalAdministrationUiGateway = adminGateway
                override val lifecycle: StateFlow<LocalSessionLifecycle> = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
                override fun isCurrent(): Boolean = true
                override suspend fun current(): LocalSessionCheckResult = awaitCancellation()
                override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
                override suspend fun mayRestore(route: AppRoute): Boolean = true
                override fun close() {}
            }
            val branchGateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    SignInResult.Authenticated(session)
            }

            runDesktopComposeUiTest(width = 390, height = 844) {
                val rt = UkkeraRuntime(AppDependencies(branchGateway = branchGateway, platform = platform, peripherals = peripherals))
                try {
                    runOnUiThread {
                        rt.changeLanguage(lang)
                        rt.openSignIn(company = false, rt.navigator.token())
                    }
                    setContent { UkkeraApp(rt) }
                    waitForIdle()
                    val accountLabel = runBlocking { getString(if (isEn) Copy.ACCOUNT.en else Copy.ACCOUNT.ar) }
                    val passwordLabel = runBlocking { getString(if (isEn) Copy.PASSWORD.en else Copy.PASSWORD.ar) }
                    val signInLabel = runBlocking { getString(if (isEn) Copy.SIGN_IN.en else Copy.SIGN_IN.ar) }
                    onNodeWithText(accountLabel).performScrollTo().performTextInput("mona.cashier")
                    onNodeWithText(passwordLabel).performScrollTo().performTextInput("pass1234")
                    onNodeWithText(signInLabel).performScrollTo().performClick()

                    val espressoLabel = if (isEn) "Espresso" else "إسبريسو"
                    waitUntil(timeoutMillis = 12_000) {
                        onAllNodesWithText(espressoLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "phone_390_03_cashier_$suffix.png", 390, 844)

                    onNodeWithTag("nav-bottom-more").performClick()
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "phone_390_04_more_sheet_$suffix.png", 390, 844)
                    val closeLabel = runBlocking { getString(if (isEn) Copy.CLOSE.en else Copy.CLOSE.ar) }
                    onNodeWithText(closeLabel).performClick()
                    settleUi()

                    runOnUiThread {
                        rt.navigate(NavigationAction.SelectArea(AppArea.ORDERS), rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    waitUntil(timeoutMillis = 12_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.ORDERS }
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "phone_390_05_orders_$suffix.png", 390, 844)

                    runOnUiThread { rt.navigate(NavigationAction.SelectArea(AppArea.DRAWER), rt.navigator.token()) }
                    waitUntil(timeoutMillis = 12_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.CASH }
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "phone_390_06_drawer_$suffix.png", 390, 844)

                    runOnUiThread { rt.navigate(NavigationAction.SelectArea(AppArea.PEOPLE), rt.navigator.token()) }
                    waitUntil(timeoutMillis = 12_000) { adminGateway.readCount.get() > 0 }
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "phone_390_07_people_$suffix.png", 390, 844)
                } finally {
                    runOnUiThread { rt.close() }
                }
            }

            // 2. Tablet (768x1024): Navigation Rail + Split Register + Reports KPIs
            runDesktopComposeUiTest(width = 768, height = 1024) {
                val rt = UkkeraRuntime(AppDependencies(branchGateway = branchGateway, platform = platform, peripherals = peripherals))
                try {
                    runOnUiThread {
                        rt.changeLanguage(lang)
                        rt.openSignIn(company = false, rt.navigator.token())
                    }
                    setContent { UkkeraApp(rt) }
                    waitForIdle()
                    val accountLabel = runBlocking { getString(if (isEn) Copy.ACCOUNT.en else Copy.ACCOUNT.ar) }
                    val passwordLabel = runBlocking { getString(if (isEn) Copy.PASSWORD.en else Copy.PASSWORD.ar) }
                    val signInLabel = runBlocking { getString(if (isEn) Copy.SIGN_IN.en else Copy.SIGN_IN.ar) }
                    onNodeWithText(accountLabel).performScrollTo().performTextInput("mona.cashier")
                    onNodeWithText(passwordLabel).performScrollTo().performTextInput("pass1234")
                    onNodeWithText(signInLabel).performScrollTo().performClick()

                    val espressoLabel = if (isEn) "Espresso" else "إسبريسو"
                    val cappuccinoLabel = if (isEn) "Cappuccino" else "كابتشينو"
                    waitUntil(timeoutMillis = 12_000) {
                        onAllNodesWithText(espressoLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(cappuccinoLabel).onFirst().performClick()
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "tablet_768_01_cashier_$suffix.png", 768, 1024)

                    runOnUiThread {
                        rt.navigate(NavigationAction.SelectArea(AppArea.REPORTS), rt.navigator.token())
                        rt.navigator.state.value.confirmation?.let { rt.confirmLeave(it.id) }
                    }
                    waitUntil(timeoutMillis = 8_000) { workflows.lastReadWorkflow.get() == LocalWorkflow.REPORTS }
                    settleUi()
                    val wholePeriodChip = if (isEn) "Whole-period summary" else "ملخص الفترة الكاملة"
                    waitUntil(timeoutMillis = 8_000) {
                        onAllNodesWithText(wholePeriodChip, substring = false).fetchSemanticsNodes().isNotEmpty()
                    }
                    onAllNodesWithText(wholePeriodChip, substring = false).onFirst().performClick()
                    waitUntil(timeoutMillis = 8_000) {
                        workflows.lastReportSection.get() == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
                    }
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "tablet_768_02_reports_$suffix.png", 768, 1024)
                } finally {
                    runOnUiThread { rt.close() }
                }
            }

            // 3. Laptop 768p (1366x768): Grouped Dark Sidebar + Cashier Register + Setup Wizard
            runDesktopComposeUiTest(width = 1366, height = 768) {
                val rt = UkkeraRuntime(AppDependencies(branchGateway = branchGateway, platform = platform, peripherals = peripherals))
                try {
                    runOnUiThread {
                        rt.changeLanguage(lang)
                        rt.openSignIn(company = false, rt.navigator.token())
                    }
                    setContent { UkkeraApp(rt) }
                    waitForIdle()
                    val accountLabel = runBlocking { getString(if (isEn) Copy.ACCOUNT.en else Copy.ACCOUNT.ar) }
                    val passwordLabel = runBlocking { getString(if (isEn) Copy.PASSWORD.en else Copy.PASSWORD.ar) }
                    val signInLabel = runBlocking { getString(if (isEn) Copy.SIGN_IN.en else Copy.SIGN_IN.ar) }
                    onNodeWithText(accountLabel).performScrollTo().performTextInput("mona.cashier")
                    onNodeWithText(passwordLabel).performScrollTo().performTextInput("pass1234")
                    onNodeWithText(signInLabel).performScrollTo().performClick()

                    val espressoLabel = if (isEn) "Espresso" else "إسبريسو"
                    val cappuccinoLabel = if (isEn) "Cappuccino" else "كابتشينو"
                    waitUntil(timeoutMillis = 12_000) {
                        onAllNodesWithText(espressoLabel, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    settleUi()
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(espressoLabel).onFirst().performClick()
                    waitForIdle()
                    onAllNodesWithText(cappuccinoLabel).onFirst().performClick()
                    settleUi()
                    captureSizedWindowPng(viewportsDir, "desktop_1366_01_cashier_$suffix.png", 1366, 768)
                } finally {
                    runOnUiThread { rt.close() }
                }
            }

            runDesktopComposeUiTest(width = 1366, height = 768) {
                val setupCtrl = TelemetrySetupController()
                setContent {
                    LocalSetupScreen(
                        controller = setupCtrl,
                        language = lang,
                        onLanguageChange = {},
                        onBack = {},
                    )
                }
                settleUi()
                captureSizedWindowPng(viewportsDir, "desktop_1366_02_setup_$suffix.png", 1366, 768)
            }
        }
    }

    private data class CapturedScreenshotMeta(
        val fileName: String,
        val width: Int,
        val height: Int,
        val bytes: Int,
        val distinctSampledColors: Int,
        val renderMs: Double,
    )

    private class VisualCaptureAdminGateway : LocalAdministrationUiGateway {
        override val configured: Boolean = true
        val readCount = AtomicInteger(0)
        private val scope = BranchScope(ORG_ID, COMPANY_ID, BRANCH_ID)
        private val snapshot = PayloadDigest("0123456789abcdef".repeat(4))

        override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult {
            readCount.incrementAndGet()
            return LocalAdministrationReadResult.Available(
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
                    devices = emptyList(),
                    accountDetail = null,
                    next = null,
                ),
            )
        }

        override suspend fun pending(): LocalAdministrationPendingResult = LocalAdministrationPendingResult.Available(null)
        override suspend fun prepare(command: LocalAdministrationCommand): LocalAdministrationResult =
            LocalAdministrationResult.NotPrepared(LocalServiceProblem.DENIED)
        override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult {
            newPassword?.fill('\u0000')
            return LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.DENIED)
        }
        override suspend fun lookup(requestId: DomainId): LocalAdministrationResult =
            LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun cancel(requestId: DomainId): LocalAdministrationResult =
            LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)
        override suspend fun acknowledge(requestId: DomainId): Boolean = true
    }

    private class VisualCaptureWorkflowGateway(private val isArabic: Boolean = false) : LocalWorkflowGateway {
        val lastReadWorkflow = AtomicReference<LocalWorkflow?>(null)
        val lastReportSection = AtomicReference<LocalBranchReportSection?>(null)
        val lastFoodQuery = AtomicReference<LocalFoodUiQuery?>(null)
        private val unitId = DomainId("00000000-0000-4000-8000-000000001000")
        private val sku1 = DomainId("00000000-0000-4000-8000-000000001001")
        private val sku2 = DomainId("00000000-0000-4000-8000-000000001002")
        private val sku3 = DomainId("00000000-0000-4000-8000-000000001003")
        private val sku4 = DomainId("00000000-0000-4000-8000-000000001004")
        private val orderId = DomainId("00000000-0000-4000-8000-000000001010")
        private val saleId = DomainId("00000000-0000-4000-8000-000000001011")
        private val cashSessionId = DomainId("00000000-0000-4000-8000-000000001012")
        private val stagedByOp = mutableMapOf<OperationId, LocalCommandIntent>()
        private val observedAt = UtcInstant.parseCanonical("2026-12-16T14:30:00Z")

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
                                LocalRecordValue(LocalText("Payable", "المستحق"), LocalText("165.00 EGP", "165.00 ج.م")),
                                LocalRecordValue(LocalText("Items", "الأصناف"), LocalText("3 items", "٣ أصناف")),
                            ),
                        ),
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.SALE, saleId, Revision(1)),
                            title = LocalText("Sale #S-1041 — Paid Cash", "بيع #S-1041 — مدفوع نقدًا"),
                            status = LocalText("PAID", "مدفوع"),
                            values = listOf(
                                LocalRecordValue(LocalText("Total", "الإجمالي"), LocalText("240.00 EGP", "240.00 ج.م")),
                                LocalRecordValue(LocalText("Tender", "الوسيلة"), LocalText("Cash", "نقدًا")),
                            ),
                        ),
                    ),
                    forms = emptyList(),
                ),
            )
            LocalWorkflow.EXCEPTIONS -> LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.EXCEPTIONS,
                    records = listOf(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.CASH_SESSION, cashSessionId, Revision(3)),
                            title = LocalText("Cash variance — Register #1", "فارق نقدي — نقطة بيع #1"),
                            status = LocalText("SUBMITTED_VARIANCE", "إغلاق بفارق"),
                            values = listOf(
                                LocalRecordValue(LocalText("Variance", "الفارق"), LocalText("-25.00 EGP", "-25.00 ج.م")),
                                LocalRecordValue(LocalText("Category", "التصنيف"), LocalText("Cash & variances", "النقدية والفروقات")),
                            ),
                        ),
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.COLLECTION, DomainId("00000000-0000-4000-8000-000000001021"), Revision(2)),
                            title = LocalText("Unresolved card attempt — #C-884", "محاولة بطاقة غير محسومة — #C-884"),
                            status = LocalText("OUTCOME_UNKNOWN", "نتيجة غير مؤكدة"),
                            values = listOf(
                                LocalRecordValue(LocalText("Amount", "المبلغ"), LocalText("420.00 EGP", "420.00 ج.م")),
                                LocalRecordValue(LocalText("Category", "التصنيف"), LocalText("Payments & refunds", "المدفوعات والمرتجعات")),
                            ),
                        ),
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.RETURN_CASE, DomainId("00000000-0000-4000-8000-000000001022"), Revision(1)),
                            title = LocalText("Pending refund obligation — #RC-19", "التزام استرداد معلق — #RC-19"),
                            status = LocalText("REFUND_PENDING", "بانتظار الاسترداد"),
                            values = listOf(
                                LocalRecordValue(LocalText("Refund due", "المبلغ المسترد"), LocalText("95.00 EGP", "95.00 ج.م")),
                                LocalRecordValue(LocalText("Category", "التصنيف"), LocalText("Orders & claims", "الطلبات والمطالبات")),
                            ),
                        ),
                    ),
                    forms = emptyList(),
                ),
            )
            LocalWorkflow.CASH -> LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.CASH,
                    records = listOf(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.CASH_SESSION, cashSessionId, Revision(1)),
                            title = LocalText("Drawer #1 — Morning Shift", "درج #1 — الوردية الصباحية"),
                            status = LocalText("OPEN", "مفتوحة"),
                            values = listOf(
                                LocalRecordValue(LocalText("Opening float", "عهدة الافتتاح"), LocalText("1,500.00 EGP", "1,500.00 ج.م")),
                                LocalRecordValue(LocalText("Expected cash", "النقدية المتوقعة"), LocalText("4,280.00 EGP", "4,280.00 ج.م")),
                            ),
                        ),
                    ),
                    forms = emptyList(),
                ),
            )
            LocalWorkflow.CATALOG -> LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.CATALOG,
                    records = listOf(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.SKU, sku1, Revision(4)),
                            title = LocalText("Espresso — Single Shot", "إسبريسو — جرعة واحدة"),
                            status = LocalText("ACTIVE", "نشط"),
                            values = listOf(
                                LocalRecordValue(LocalText("Barcode", "الباركود"), LocalText("6221000000014", "6221000000014")),
                                LocalRecordValue(LocalText("Selling price", "سعر البيع"), LocalText("55.00 EGP", "55.00 ج.م")),
                            ),
                        ),
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.SKU, sku2, Revision(3)),
                            title = LocalText("Cappuccino — Regular", "كابتشينو — عادي"),
                            status = LocalText("ACTIVE", "نشط"),
                            values = listOf(
                                LocalRecordValue(LocalText("Barcode", "الباركود"), LocalText("6221000000021", "6221000000021")),
                                LocalRecordValue(LocalText("Selling price", "سعر البيع"), LocalText("75.00 EGP", "75.00 ج.م")),
                            ),
                        ),
                    ),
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
            LocalWorkflow.RECEIVING -> LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.RECEIVING,
                    records = listOf(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.ARRIVAL_V2, DomainId("00000000-0000-4000-8000-000000001031"), Revision(1)),
                            title = LocalText("Delivery #DEL-88 — Nile Roasters", "تسليم #DEL-88 — محامص النيل"),
                            status = LocalText("AWAITING_INSPECTION", "بانتظار الفحص"),
                            values = listOf(
                                LocalRecordValue(LocalText("Lines", "الأسطر"), LocalText("6 cartons", "٦ كراتين")),
                                LocalRecordValue(LocalText("Dock", "الرصيف"), LocalText("Branch Receiving Bay", "بوابة استلام الفرع")),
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
                            reference = LocalRecordReference(LocalRecordKind.SUPPLIER, DomainId("00000000-0000-4000-8000-000000001041"), Revision(2)),
                            title = LocalText("Nile Roasters Co.", "شركة محامص النيل"),
                            status = LocalText("APPROVED", "معتمد"),
                            values = listOf(
                                LocalRecordValue(LocalText("Terms", "الشروط"), LocalText("Net 30 days", "صافي 30 يومًا")),
                                LocalRecordValue(LocalText("Open POs", "أوامر مفتوحة"), LocalText("2 orders", "أمران")),
                            ),
                        ),
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.SUPPLIER, DomainId("00000000-0000-4000-8000-000000001042"), Revision(1)),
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
            LocalWorkflow.RETURNS -> LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.RETURNS,
                    records = listOf(
                        LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.RETURN_CASE, DomainId("00000000-0000-4000-8000-000000001051"), Revision(1)),
                            title = LocalText("Return Claim #RC-19 — Size Exchange", "مطالبة مرتجع #RC-19 — استبدال مقاس"),
                            status = LocalText("QUALIFIED", "مؤهلة"),
                            values = listOf(
                                LocalRecordValue(LocalText("Original sale", "البيع الأصلي"), LocalText("Sale #S-1038", "بيع #S-1038")),
                                LocalRecordValue(LocalText("Refund ceiling", "سقف الاسترداد"), LocalText("95.00 EGP", "95.00 ج.م")),
                            ),
                        ),
                    ),
                    forms = emptyList(),
                ),
            )
            LocalWorkflow.FOOD -> LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.FOOD,
                    records = emptyList(),
                    forms = emptyList(),
                    food = LocalFoodUiPage(
                        query = LocalFoodUiQuery.MyChecks(),
                        companyId = COMPANY_ID,
                        branchId = BRANCH_ID,
                        actorId = ACTOR_ID,
                        branchRevision = Revision(14),
                        observedAt = observedAt,
                        body = LocalFoodUiBody.Checks(
                            listOf(
                                LocalFoodUiCheck(
                                    orderId = DomainId("00000000-0000-4000-8000-000000001061"),
                                    ownerId = ACTOR_ID,
                                    orderStorageRevision = Revision(2),
                                    activity = "RESTAURANT",
                                    service = LocalFoodUiService(
                                        "DINE_IN",
                                        if (isArabic) "طاولة 4" else "Table 4",
                                        if (isArabic) "جلسة النافذة · 3 ضيوف" else "Window booth · 3 guests",
                                    ),
                                    portionCount = 4,
                                    handoffId = null,
                                    recipientId = null,
                                ),
                                LocalFoodUiCheck(
                                    orderId = DomainId("00000000-0000-4000-8000-000000001062"),
                                    ownerId = ACTOR_ID,
                                    orderStorageRevision = Revision(1),
                                    activity = "CAFE",
                                    service = LocalFoodUiService(
                                        "TAKEAWAY",
                                        if (isArabic) "مقهى #18" else "Cafe #18",
                                        if (isArabic) "حليب شوفان ساخن جدًا" else "Extra hot oat milk",
                                    ),
                                    portionCount = 2,
                                    handoffId = null,
                                    recipientId = null,
                                ),
                            ),
                        ),
                    ),
                ),
            )
            LocalWorkflow.KITCHEN -> {
                val foodQuery = query.food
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
                                    serviceReference = if (isArabic) "طاولة 4" else "Table 4",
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
                                    serviceReference = if (isArabic) "طاولة 7" else "Table 7",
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
                                    serviceReference = if (isArabic) "سفري #18" else "Takeaway #18",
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
                LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.KITCHEN,
                        records = emptyList(),
                        forms = emptyList(),
                        food = foodPage,
                    ),
                )
            }
            LocalWorkflow.REPORTS -> reportPage(query.branchReport ?: LocalBranchReportQuery(LocalBranchReportSection.CASH_SESSIONS))
            else -> LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
            }
        }

        private fun checkoutPage(query: LocalWorkflowQuery): LocalReadResult {
            if (query.reference?.kind == LocalRecordKind.ORDER) {
                val payable = "185.00"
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
                        LocalFormField.Scalar(LocalField.PAYMENT_METHOD, LocalText("Method", "الوسيلة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("CASH", LocalText("Cash", "نقدًا"))), initialValue = LocalScalarValue.Choice("CASH")),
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
                            LocalRecord(
                                LocalRecordReference(LocalRecordKind.ORDER_LINE, DomainId("00000000-0000-4000-8000-000000001101")),
                                LocalText("Espresso", "إسبريسو"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Unit price", "سعر الوحدة"), LocalText("55.00 EGP", "55.00 ج.م")),
                                    LocalRecordValue(LocalText("Line total", "إجمالي السطر"), LocalText("110.00 EGP", "110.00 ج.م")),
                                ),
                                selectable = false,
                            ),
                            LocalRecord(
                                LocalRecordReference(LocalRecordKind.ORDER_LINE, DomainId("00000000-0000-4000-8000-000000001102")),
                                LocalText("Cappuccino", "كابتشينو"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Unit price", "سعر الوحدة"), LocalText("75.00 EGP", "75.00 ج.م")),
                                    LocalRecordValue(LocalText("Line total", "إجمالي السطر"), LocalText("75.00 EGP", "75.00 ج.م")),
                                ),
                                selectable = false,
                            ),
                        ),
                        forms = listOf(atomicForm),
                    ),
                )
            }
            val skus = listOf(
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
            return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CHECKOUT, skus, listOf(createForm)))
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
            return LocalReadResult.Available(
                LocalWorkflowPage(
                    workflow = LocalWorkflow.REPORTS,
                    records = emptyList(),
                    forms = emptyList(),
                    branchReport = page,
                ),
            )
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

        override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
            LocalAcknowledgementResult.Acknowledged(operationId)

        override suspend fun lookup(operationId: OperationId): LocalOperationResult =
            LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)

        override suspend fun pending(cursor: String?) = LocalPendingResult.Available(emptyList())
    }

    private class TelemetryPeripheralGateway : LocalPeripheralHardwareGateway {
        private val mutableConfig = MutableStateFlow(
            LocalPeripheralStationConfig(
                printerEnabled = true,
                printerHost = "192.168.1.50",
                printerPort = 9100,
                drawerEnabled = true,
                scannerEnabled = true,
                scaleEnabled = true,
            ),
        )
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

        override suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult =
            LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.50:9100", 384)

        override suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult =
            LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.50:9100", 5)

        override suspend fun readLiveScaleWeight(
            kilogramUnitId: DomainId,
            requirePositiveSaleWeight: Boolean,
        ): LocalLiveScaleReadResult =
            LocalLiveScaleReadResult.Unavailable("No physical scale attached in headless telemetry test")

        override fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> = emptyList()

        override fun parseSerialScaleFrame(
            frameBytes: ByteArray,
            kilogramUnitId: DomainId,
            requirePositiveSaleWeight: Boolean,
        ): ScaleDecodeResultV1 =
            ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE, "Not attached")
    }

    private class TelemetrySetupController : LocalSetupController {
        override val state: StateFlow<LocalSetupView> = MutableStateFlow(LocalSetupView())
        override fun refreshStorageMaintenance() {}
        override fun runStorageCompactionNow() {}
        override fun pruneClientArchiveNow() {}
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

    private companion object {
        const val CAPTURE_WIDTH = 1280
        const val CAPTURE_HEIGHT = 820
        val ORG_ID = DomainId("00000000-0000-4000-8000-000000000101")
        val COMPANY_ID = DomainId("00000000-0000-4000-8000-000000000102")
        val BRANCH_ID = DomainId("00000000-0000-4000-8000-000000000103")
        val ACTOR_ID = DomainId("00000000-0000-4000-8000-000000000901")

        fun usedHeapMb(): Double {
            val rt = Runtime.getRuntime()
            return (rt.totalMemory() - rt.freeMemory()).toDouble() / (1024.0 * 1024.0)
        }

        fun processCpuTimeNanos(): Long {
            val bean = ManagementFactory.getOperatingSystemMXBean()
            return if (bean is com.sun.management.OperatingSystemMXBean) bean.processCpuTime else 0L
        }

        fun percentile(values: List<Double>, p: Double): Double {
            if (values.isEmpty()) return 0.0
            val sorted = values.sorted()
            val idx = (ceil((p / 100.0) * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)
            return sorted[idx]
        }

        fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

        fun escapeJson(s: String): String =
            s.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}
