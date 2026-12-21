package com.ukkera.pos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.peripherals.LocalLiveScaleReadResult
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalReceiptPrintDocument
import com.ukkera.pos.app.setup.LocalMasterOperatingNotice
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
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
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Bilingual EN/AR Compose tests verifying the honest iOS foreground-only Master notice,
 * iOS MFi ExternalAccessory hardware notice, and Desktop Bluetooth SPP serial-port hint
 * render cleanly with balanced Unicode LRI/PDI RTL isolates.
 */
class CrossOsReadinessNoticesTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun iosForegroundOnlyMasterNoticeRendersHonestlyInEnglish() {
        compose.setContent {
            LocalMasterOperatingNotice(
                hosting = true,
                language = AppLanguage.ENGLISH,
                iosForegroundOnly = true,
            )
        }
        compose.onNodeWithText("Foreground-only local Master (iOS)", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Employee logout does not stop foreground hosting", substring = true).assertIsDisplayed()
        compose.onNodeWithText("subject to OS power management", substring = true).assertIsDisplayed()
    }

    @Test
    fun iosForegroundOnlyMasterNoticeRendersInArabicWithBalancedRtlIsolates() {
        compose.setContent {
            LocalMasterOperatingNotice(
                hosting = true,
                language = AppLanguage.ARABIC,
                iosForegroundOnly = true,
            )
        }
        compose.onNodeWithText("خادم رئيسي محلي في الواجهة الأمامية فقط", substring = true).assertIsDisplayed()
        compose.onNodeWithText("خروج الموظف لا يوقف الاستضافة", substring = true).assertIsDisplayed()
        assertAllRenderedTextsHaveBalancedIsolates()
    }

    @Test
    fun iosMfiNoticeRendersInArabicWithBalancedRtlIsolates() {
        val iosGateway = stubGateway(
            LocalPeripheralDriverCapabilities(
                platformFamily = PlatformFamily.IOS,
                supportsTcpEscPos = true,
                supportsUsbEscPos = false,
                supportsBluetoothEscPos = false,
                supportsSerialScanner = false,
                supportsSerialScale = false,
                transportNotes = LocalText("iOS notes", "ملاحظات ${BilingualRtlFormatting.isolateCode("iOS")}"),
            ),
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ARABIC,
                LocalLayoutDirection provides AppLanguage.ARABIC.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(1000.dp, 1200.dp)) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            LocalPeripheralsSettingsSection(
                                gateway = iosGateway,
                                branchName = "Test Branch",
                                actorName = "Test Cashier",
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("توافق العتاد على", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        compose.onNodeWithText("Apple MFi ExternalAccessory", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        assertAllRenderedTextsHaveBalancedIsolates()
    }

    @Test
    fun desktopBluetoothSppHintRendersInArabicWithBalancedRtlIsolates() {
        val desktopGateway = stubGateway(
            LocalPeripheralDriverCapabilities(
                platformFamily = PlatformFamily.DESKTOP,
                supportsTcpEscPos = true,
                supportsUsbEscPos = true,
                supportsBluetoothEscPos = true,
                supportsSerialScanner = true,
                supportsSerialScale = true,
                transportNotes = LocalText("Desktop notes", "ملاحظات سطح المكتب"),
            ),
            initialConfig = LocalPeripheralStationConfig(
                printerEnabled = true,
                printerProtocol = LocalPrinterTransportProtocol.ESC_POS_BLUETOOTH,
            ),
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ARABIC,
                LocalLayoutDirection provides AppLanguage.ARABIC.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(1000.dp, 1200.dp)) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            LocalPeripheralsSettingsSection(
                                gateway = desktopGateway,
                                branchName = "Test Branch",
                                actorName = "Test Cashier",
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("/dev/rfcomm0", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        assertAllRenderedTextsHaveBalancedIsolates()
    }

    private fun stubGateway(
        caps: LocalPeripheralDriverCapabilities,
        initialConfig: LocalPeripheralStationConfig = LocalPeripheralStationConfig(),
    ): LocalPeripheralHardwareGateway = object : LocalPeripheralHardwareGateway {
        private val flow = MutableStateFlow(initialConfig)
        override val capabilities: LocalPeripheralDriverCapabilities = caps
        override val config: StateFlow<LocalPeripheralStationConfig> = flow.asStateFlow()
        override fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit> {
            flow.value = config
            return Result.success(Unit)
        }
        override suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult =
            LocalPeripheralActionResult.FailedBeforeDispatch("stub")
        override suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult =
            LocalPeripheralActionResult.FailedBeforeDispatch("stub")
        override suspend fun readLiveScaleWeight(
            kilogramUnitId: DomainId,
            requirePositiveSaleWeight: Boolean,
        ): LocalLiveScaleReadResult =
            LocalLiveScaleReadResult.Unavailable("stub")
        override fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> = emptyList()
        override fun parseSerialScaleFrame(
            frameBytes: ByteArray,
            kilogramUnitId: DomainId,
            requirePositiveSaleWeight: Boolean,
        ): ScaleDecodeResultV1 = ScaleDecodeResultV1.Rejected(
            ScaleDecodeFailureV1.EMPTY_FRAME,
            "stub",
        )
    }

    private fun assertAllRenderedTextsHaveBalancedIsolates() {
        val nodes = compose.onAllNodes(
            SemanticsMatcher("has text") { node ->
                SemanticsProperties.Text in node.config || SemanticsProperties.EditableText in node.config
            },
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty(), "Expected rendered text nodes")
        for (node in nodes) {
            val texts = buildList {
                if (SemanticsProperties.Text in node.config) {
                    node.config[SemanticsProperties.Text].forEach { add(it.text) }
                }
                if (SemanticsProperties.EditableText in node.config) {
                    add(node.config[SemanticsProperties.EditableText].text)
                }
            }
            for (raw in texts) {
                assertTrue(
                    BilingualRtlFormatting.hasBalancedIsolates(raw),
                    "Unbalanced Unicode LRI/PDI isolate in rendered text: $raw",
                )
            }
        }
    }
}
