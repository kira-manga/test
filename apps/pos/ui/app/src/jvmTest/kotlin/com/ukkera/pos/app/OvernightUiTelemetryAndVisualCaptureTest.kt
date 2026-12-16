@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.ukkera.pos.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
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
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupMaintenanceOutcome
import com.ukkera.pos.app.setup.LocalSetupMaintenanceView
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.StorageMaintenanceSection
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalPeripheralsSettingsSection
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.max
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cross-platform (Linux / Windows / macOS) UI telemetry, recomposition stability, leak-soak,
 * idle CPU, and 12-screen EN (LTR) + AR (RTL) 1280x820 visual screenshot capture suite.
 *
 * Outputs structured JSON telemetry and PNG screenshots under `build/reports/overnight-telemetry/`
 * (or `-Dpos.overnight.telemetryDir=...`) for morning visual inspection and Before-vs-After reporting.
 */
class OvernightUiTelemetryAndVisualCaptureTest {

    private fun telemetryDir(): Path {
        val dir = Path.of(System.getProperty("pos.overnight.telemetryDir", "build/reports/overnight-telemetry"))
        Files.createDirectories(dir.resolve("screenshots"))
        return dir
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
            waitForIdle()
            val startNanos = System.nanoTime()
            val awtImage = onRoot().captureToImage().toAwtImage()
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
            meta = CapturedScreenshotMeta(
                fileName = fileName,
                width = CAPTURE_WIDTH,
                height = CAPTURE_HEIGHT,
                bytes = pngBytes.size,
                distinctSampledColors = distinctColors.size,
                renderMs = renderMs,
            )
        }
        return checkNotNull(meta)
    }

    @Test
    fun measureUiTelemetrySoakIdleCpuAndCaptureTwelveBilingualScreenshots() {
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

        // 4. Capture 12 crisp 1280x820 screenshots across 6 screens in BOTH English (LTR) & Arabic (RTL).
        val captured = ArrayList<CapturedScreenshotMeta>(12)

        // Pair 1: Welcome / Bootstrap entry screen (EN + AR)
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            val rt = UkkeraRuntime(AppDependencies(platform = platform))
            rt.changeLanguage(lang)
            try {
                captured += capturePng(screenshotsDir, "01_welcome_$suffix.png", lang) { UkkeraApp(rt) }
            } finally {
                rt.close()
            }
        }

        // Pair 2: Branch Sign-In screen (EN + AR)
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            val rt = UkkeraRuntime(AppDependencies(platform = platform))
            rt.changeLanguage(lang)
            rt.openSignIn(company = false, rt.navigator.token())
            try {
                captured += capturePng(screenshotsDir, "02_branch_signin_$suffix.png", lang) { UkkeraApp(rt) }
            } finally {
                rt.close()
            }
        }

        // Pair 3: Cashier Checkout workspace with populated cart (EN + AR)
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            val rt = UkkeraRuntime(AppDependencies(platform = platform))
            rt.changeLanguage(lang)
            rt.openTraining(company = false, rt.navigator.token())
            val training = checkNotNull(rt.rootScope.session.training)
            TrainingWorkspace.products.take(3).forEach { training.add(it.id) }
            training.add(TrainingWorkspace.products.first().id)
            try {
                captured += capturePng(screenshotsDir, "03_cashier_cart_$suffix.png", lang) { UkkeraApp(rt) }
            } finally {
                rt.close()
            }
        }

        // Pair 4: Checkout Quote Review / Payment confirmation screen (EN + AR)
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            val rt = UkkeraRuntime(AppDependencies(platform = platform))
            rt.changeLanguage(lang)
            rt.openTraining(company = false, rt.navigator.token())
            val training = checkNotNull(rt.rootScope.session.training)
            TrainingWorkspace.products.take(3).forEach { training.add(it.id) }
            rt.navigate(NavigationAction.Push(AppRoute.QuotePreview), rt.navigator.token())
            try {
                captured += capturePng(screenshotsDir, "04_quote_review_$suffix.png", lang) { UkkeraApp(rt) }
            } finally {
                rt.close()
            }
        }

        // Pair 5: Station Peripherals Settings (Thermal Printer, Cash Drawer, Scanner, Scale) (EN + AR)
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            val gw = TelemetryPeripheralGateway()
            captured += capturePng(screenshotsDir, "05_peripherals_settings_$suffix.png", lang) {
                PosTheme {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
                        LocalPeripheralsSettingsSection(
                            gateway = gw,
                            branchName = "Ukkera Flagship Branch",
                            actorName = "Store Manager",
                        )
                    }
                }
            }
        }

        // Pair 6: Storage Maintenance & Safe History Compaction panel (EN + AR)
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
        for ((lang, suffix) in listOf(AppLanguage.ENGLISH to "en", AppLanguage.ARABIC to "ar")) {
            val setupController = TelemetrySetupController()
            captured += capturePng(screenshotsDir, "06_storage_maintenance_$suffix.png", lang) {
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

        assertEquals(12, captured.size, "Expected 12 bilingual screenshots (6 EN + 6 AR)")
        assertTrue(threadsDelta <= 8, "Unexpected live thread growth across 100-cycle UI soak: delta=$threadsDelta")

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
            captured.forEachIndexed { idx, s ->
                val comma = if (idx == captured.lastIndex) "" else ","
                append("    {\"file\": \"${s.fileName}\", \"width\": ${s.width}, \"height\": ${s.height}, \"bytes\": ${s.bytes}, \"distinctColors\": ${s.distinctSampledColors}, \"renderMs\": ${fmt(s.renderMs)}}$comma\n")
            }
            append("  ]\n")
            append("}\n")
        }
        val reportFile = outDir.resolve("ui-telemetry.json")
        Files.writeString(reportFile, json)
        assertTrue(Files.size(reportFile) > 100L)
    }

    private data class CapturedScreenshotMeta(
        val fileName: String,
        val width: Int,
        val height: Int,
        val bytes: Int,
        val distinctSampledColors: Int,
        val renderMs: Double,
    )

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
