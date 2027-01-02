package com.ukkera.pos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPeripheralUncertainCause
import com.ukkera.pos.app.peripherals.LocalReceiptPrintDocument
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupMaintenanceOutcome
import com.ukkera.pos.app.setup.LocalSetupMaintenanceView
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.StorageMaintenanceSection
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalPeripheralsSettingsSection
import com.ukkera.pos.app.ui.LocalRoleTemplatesSection
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.RecordValues
import com.ukkera.pos.app.ui.formatLocalizedMoneyText
import com.ukkera.pos.app.ui.isFormattedGroupedMoney
import com.ukkera.pos.app.ui.isolateIdentifiersInRtl
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.security.BranchRoleGrantTemplateV1
import com.ukkera.pos.security.BranchRoleTemplateV1
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Wave 4+5 (#732) rendered Compose UI polish & Arabic RTL accessibility regressions:
 * - Verifies Station Peripherals settings & hardware test flows in English (LTR) and Arabic (RTL).
 * - Verifies live EAN-13 20..29 weight-label decoding and leading-zero barcode preservation in EN & AR.
 * - Verifies StorageMaintenanceSection button enablement, bilingual protection notice, and RTL isolates.
 * - Verifies every rendered Arabic RTL text node maintains balanced Unicode LRI/PDI isolates.
 */
class Wave4UiPolishAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun peripheralsSectionSupportsBilingualConfigPrintAndEan13ScaleDecodeWithBalancedRtlIsolates() {
        val gateway = FakePeripheralGateway()
        val language = mutableStateOf(AppLanguage.ENGLISH)

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides language.value,
                LocalLayoutDirection provides language.value.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(960.dp, 900.dp)) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            LocalPeripheralsSettingsSection(
                                gateway = gateway,
                                branchName = "Downtown Branch",
                                actorName = "Manager",
                            )
                        }
                    }
                }
            }
        }

        // Toggle printer on, enter host, save, and print bilingual test receipt in English.
        compose.onNodeWithText("Enable thermal printer on this station").performScrollTo().performClick()
        compose.onNodeWithText("Printer IP / Hostname").performScrollTo().performTextInput("127.0.0.1")
        compose.onNodeWithText("Save peripheral settings").performScrollTo().performClick()
        compose.onNodeWithText("Station peripheral settings saved.").performScrollTo().assertIsDisplayed()

        compose.onNodeWithTag(PosTestTags.PERIPHERALS_TEST_PRINT_BUTTON).performScrollTo().performClick()
        compose.onNode(hasText("Acknowledged by TCP 127.0.0.1:9100", substring = true)).performScrollTo().assertIsDisplayed()

        // Decode an EAN-13 prefix-20 embedded-weight label (PLU 12345, 1.250 kg, check digit 9).
        compose.onNodeWithText("Barcode / EAN-13")
            .performScrollTo()
            .performTextInput("2012345012509")
        compose.onNodeWithTag("peripherals-decode-test-button").performScrollTo().performClick()
        compose.onNode(hasText("PLU 12345 · 1.250 kg", substring = true)).performScrollTo().assertIsDisplayed()

        // Switch to Arabic RTL and verify uncertain hardware outcome & balanced BiDi isolates.
        gateway.nextPrintResult = LocalPeripheralActionResult.Uncertain(
            cause = LocalPeripheralUncertainCause.PAPER_OUT,
            detail = "PRINTER_NO_PAPER",
        )
        compose.runOnIdle { language.value = AppLanguage.ARABIC }
        compose.onNodeWithTag(PosTestTags.PERIPHERALS_TEST_PRINT_BUTTON).performScrollTo().performClick()
        compose.onNode(hasText("نفاد الورق", substring = true)).performScrollTo().assertIsDisplayed()

        compose.onNodeWithTag("peripherals-decode-test-button").performScrollTo().performClick()
        compose.onNode(hasText("١.٢٥٠ كجم", substring = true)).performScrollTo().assertIsDisplayed()

        assertAllRenderedTextsHaveBalancedIsolates()
    }

    @Test
    fun storageMaintenanceSectionHonorsUnsupportedPrunerAndBalancedRtlInBothLanguages() {
        val controller = RecordingSetupController()
        val language = mutableStateOf(AppLanguage.ENGLISH)
        val view = LocalSetupView(
            phase = LocalSetupPhase.INSTALLATION_RETAINED,
            storageMaintenance = LocalSetupMaintenanceView(
                retentionDays = 90,
                minimumCursorLagPositions = 4_096L,
                minimumCursorLagBytes = 4_194_304L,
                headSequence = 12_500L,
                effectiveProtectedFloor = 8_404L,
                eligibleOperationCount = 420L,
                eligibleRawBytes = 65_536L,
                hasActiveHolds = true,
                openOperationalRecordCount = 3,
                outcome = LocalSetupMaintenanceOutcome.COMPACTED,
                compactedOperations = 250L,
                clientArchivePruneSupported = false,
            ),
        )

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides language.value,
                LocalLayoutDirection provides language.value.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(420.dp, 820.dp)) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            StorageMaintenanceSection(view = view, controller = controller, enabled = true)
                        }
                    }
                }
            }
        }

        // English portrait layout: prune button is disabled when unsupported; status/compaction work.
        compose.onNodeWithText("Remove archive copies older than 90 days").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Check storage status").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithText("Free up space").performScrollTo().assertIsEnabled().performClick()
        assertEquals(1, controller.refreshCalls)
        assertEquals(1, controller.compactCalls)
        compose.onNode(hasText("active holds=yes, open operational records=3", substring = true)).performScrollTo().assertIsDisplayed()

        // Arabic RTL portrait layout: localized "نعم" (never raw "true") and balanced LRI/PDI isolates.
        compose.runOnIdle { language.value = AppLanguage.ARABIC }
        compose.onNodeWithText("حذف نسخ الأرشيف المحلية الأقدم من ${BilingualRtlFormatting.isolateCode("90")} يومًا")
            .performScrollTo()
            .assertIsNotEnabled()
        compose.onNode(hasText("تعليقات نشطة=نعم", substring = true)).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("تم ختم وحفظ أرشيف", substring = true)).performScrollTo().assertIsDisplayed()

        assertAllRenderedTextsHaveBalancedIsolates()
    }

    @Test
    fun roleTemplatesSectionRendersStarterEditorAndBilingualChipsWithBalancedRtlIsolates() {
        val operatorId = DomainId("76000000-0000-4000-8000-000000000010")
        val companyId = DomainId("76000000-0000-4000-8000-000000000002")
        val branchId = DomainId("76000000-0000-4000-8000-000000000003")
        val session = object : BranchUiSession {
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val display = SessionDisplayContext(
                operatorId, companyId, branchId, "Branch Manager", "Test Co", "Main Branch",
                setOf(AppArea.PEOPLE),
            )
            override fun isCurrent(): Boolean = true
            override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute): Boolean = false
            override fun close() {}
        }
        val runtime = UkkeraRuntime(AppDependencies(platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
        val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val token = runtime.navigator.token()
        val controller = LocalAdministrationController(runtime, session, token, controllerScope)
        val sampleTemplate = BranchRoleTemplateV1(
            templateId = DomainId("76000000-0000-4000-8000-000000000101"),
            displayName = "Shift Lead",
            revision = Revision(2),
            grants = listOf(BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM)),
            maximumConcurrentSessions = 2,
        )
        val workspace = LocalAdministrationWorkspace(
            roleTemplates = LocalRoleTemplatesWorkspace(
                loaded = true,
                templates = listOf(sampleTemplate),
                rejectedCode = "ROLE_TEMPLATE_REVISION_CONFLICT",
                lastSavedTemplateId = sampleTemplate.templateId,
            ),
        )
        val language = mutableStateOf(AppLanguage.ENGLISH)

        try {
            compose.setContent {
                CompositionLocalProvider(
                    LocalAppLanguage provides language.value,
                    LocalLayoutDirection provides language.value.direction,
                ) {
                    PosTheme {
                        Box(Modifier.size(960.dp, 900.dp)) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                LocalRoleTemplatesSection(controller = controller, state = workspace, token = token)
                            }
                        }
                    }
                }
            }

            // English: revision-conflict guidance + starter template editor opens with human-readable chips.
            compose.onNode(hasText("modified elsewhere", substring = true)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Start from Cashier").performScrollTo().performClick()
            compose.onAllNodesWithText("Perform").onFirst().performScrollTo().assertIsDisplayed()
            compose.onAllNodesWithText("Allow").onFirst().performScrollTo().assertIsDisplayed()

            // Arabic RTL: human-readable Arabic chips, revision-conflict copy, and balanced LRI/PDI isolates.
            compose.runOnIdle { language.value = AppLanguage.ARABIC }
            compose.onNode(hasText("تم تعديل قالب الدور من جلسة أخرى", substring = true)).performScrollTo().assertIsDisplayed()
            compose.onAllNodesWithText("تنفيذ").onFirst().performScrollTo().assertIsDisplayed()
            compose.onAllNodesWithText("سماح").onFirst().performScrollTo().assertIsDisplayed()
            compose.onAllNodesWithText("خاص فقط").onFirst().performScrollTo().assertIsDisplayed()

            assertAllRenderedTextsHaveBalancedIsolates()
        } finally {
            controllerScope.cancel()
            compose.runOnUiThread { runtime.close() }
        }
    }

    @Test
    fun recordValuesLocalizesGatewayLiteralMoneyAndGuardsOverflowAndIsolates() {
        // Production gateway moneyText() produces literal LocalText where english == arabic (e.g., "1500.00 EGP").
        val values = listOf(
            LocalRecordValue(LocalText("Total", "الإجمالي"), LocalText("1500.00 EGP", "1500.00 EGP")),
            LocalRecordValue(LocalText("Variance", "الفرق"), LocalText("-25.00 EGP", "-25.00 EGP")),
            LocalRecordValue(LocalText("Reference", "المرجع"), LocalText("#S-1038", "#S-1038")),
        )
        val language = mutableStateOf(AppLanguage.ENGLISH)

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides language.value,
                LocalLayoutDirection provides language.value.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(640.dp, 400.dp)) {
                        RecordValues(values)
                    }
                }
            }
        }

        // English: thousands grouping + NBSP currency + untouched literal reference code.
        compose.onNodeWithText("\u20661,500.00\u2069\u00A0EGP").assertIsDisplayed()
        compose.onNodeWithText("\u2066-25.00\u2069\u00A0EGP").assertIsDisplayed()
        compose.onNode(hasText("#S-1038", substring = true)).assertIsDisplayed()

        // Arabic RTL: Arabic-Indic grouped digits + ج.م currency for literal gateway moneyText().
        compose.runOnIdle { language.value = AppLanguage.ARABIC }
        compose.onNodeWithText("\u2066١٬٥٠٠٫٠٠\u2069\u00A0ج.م").assertIsDisplayed()
        compose.onNodeWithText("\u2066-٢٥٫٠٠\u2069\u00A0ج.م").assertIsDisplayed()
        assertAllRenderedTextsHaveBalancedIsolates()

        // Helper invariants: NBSP recognition, overflow guard, and no partial-token RTL backtracking.
        assertTrue(isFormattedGroupedMoney(formatLocalizedMoneyText("1500.00 EGP", AppLanguage.ARABIC)))
        val overflowInput = "999999999999999999.00 EGP"
        assertEquals(overflowInput, formatLocalizedMoneyText(overflowInput, AppLanguage.ENGLISH))
        assertEquals(
            "\u2066Order #1042\u2069",
            isolateIdentifiersInRtl("\u2066Order #1042\u2069", AppLanguage.ARABIC),
        )
    }

    private fun assertAllRenderedTextsHaveBalancedIsolates() {
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty(), "Expected rendered text nodes")
        for (node in nodes) {
            val texts = node.config[SemanticsProperties.Text]
            for (annotated in texts) {
                assertTrue(
                    BilingualRtlFormatting.hasBalancedIsolates(annotated.text),
                    "Unbalanced Unicode LRI/PDI isolates in rendered text: ${annotated.text}",
                )
            }
        }
    }

    private class FakePeripheralGateway : LocalPeripheralHardwareGateway {
        private val state = MutableStateFlow(LocalPeripheralStationConfig())
        var nextPrintResult: LocalPeripheralActionResult =
            LocalPeripheralActionResult.Acknowledged("TCP 127.0.0.1:9100", 256)

        override val capabilities = LocalPeripheralDriverCapabilities(
            platformFamily = PlatformFamily.DESKTOP,
            supportsTcpEscPos = true,
            supportsUsbEscPos = true,
            supportsBluetoothEscPos = false,
            supportsSerialScanner = true,
            supportsSerialScale = true,
            transportNotes = LocalText("Synthetic test peripheral driver.", "برنامج تشغيل طرفي تجريبي."),
        )
        override val config: StateFlow<LocalPeripheralStationConfig> = state.asStateFlow()

        override fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit> {
            val err = config.validate()
            if (err != null) return Result.failure(IllegalArgumentException(err))
            state.value = config
            return Result.success(Unit)
        }

        override suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult = nextPrintResult

        override suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult =
            LocalPeripheralActionResult.Acknowledged("TCP 127.0.0.1:9100", 5)

        override suspend fun readLiveScaleWeight(
            kilogramUnitId: DomainId,
            requirePositiveSaleWeight: Boolean,
        ): LocalLiveScaleReadResult = LocalLiveScaleReadResult.Unavailable("No serial scale attached.")

        override fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> = emptyList()

        override fun parseSerialScaleFrame(
            frameBytes: ByteArray,
            kilogramUnitId: DomainId,
            requirePositiveSaleWeight: Boolean,
        ): ScaleDecodeResultV1 = ScaleDecodeResultV1.Rejected(ScaleDecodeFailureV1.SCALE_NOT_EXECUTABLE, "Not attached")
    }

    private class RecordingSetupController : LocalSetupController {
        override val state: StateFlow<LocalSetupView> = MutableStateFlow(LocalSetupView())
        var refreshCalls = 0
        var compactCalls = 0
        var pruneCalls = 0

        override fun refreshStorageMaintenance() { refreshCalls++ }
        override fun runStorageCompactionNow() { compactCalls++ }
        override fun pruneClientArchiveNow() { pruneCalls++ }
        override fun chooseNewLocalCompany() {}
        override fun inspectOriginalCompany() {}
        override fun resumeOriginalCompany() {}
        override fun inspectOriginalInstallation() {}
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) {}
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
            installerSecret.fill('\u0000'); headSecret.fill('\u0000')
        }
        override fun prepareOriginalBranch(branchName: String) {}
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) { installerSecret.fill('\u0000') }
        override fun prepareOriginalNativeTarget() {}
        override fun openOriginalFirstAccount() {}
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) {}
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
            headSecret.fill('\u0000'); employeePassword.fill('\u0000')
        }
        override fun resumeOriginalInstallationAcknowledgement() {}
        override fun refreshOriginalStatus() {}
        override fun lockPresentation() {}
        override fun resumePresentation() {}
    }
}
