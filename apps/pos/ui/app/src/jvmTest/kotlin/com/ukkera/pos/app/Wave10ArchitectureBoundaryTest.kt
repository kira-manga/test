package com.ukkera.pos.app

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wave 10 automated architecture, dependency-boundary, and technical-settings hygiene gate.
 * Prevents dead P2P/crypto dependencies or developer-only network/pairing screens from creeping
 * back into normal POS UI modules.
 */
class Wave10ArchitectureBoundaryTest {

    private fun posRoot(): Path {
        var dir = Path.of("").toAbsolutePath()
        while (dir != null) {
            if (Files.exists(dir.resolve("settings.gradle.kts")) && Files.exists(dir.resolve("ui/app/build.gradle.kts"))) {
                return dir
            }
            dir = dir.parent
        }
        error("Could not locate apps/pos root from ${Path.of("").toAbsolutePath()}")
    }

    @Test
    fun uiModulesHaveZeroP2pKitOrCryptographyOrDatabaseDependencies() {
        val root = posRoot()
        val uiAppGradle = Files.readString(root.resolve("ui/app/build.gradle.kts"))
        assertFalse(uiAppGradle.contains("p2pkit"), ":ui:app must not depend on P2pKit")
        assertFalse(uiAppGradle.contains("plugins.cryptography"), ":ui:app must not apply cryptography plugin")
        assertFalse(uiAppGradle.contains("project(\":core:database\")"), ":ui:app must not depend on :core:database")

        val designSystemGradle = Files.readString(root.resolve("ui/design-system/build.gradle.kts"))
        assertFalse(designSystemGradle.contains("p2pkit"), ":ui:design-system must not depend on P2pKit")
        assertFalse(designSystemGradle.contains("project(\":core:database\")"), ":ui:design-system must not depend on :core:database")
        assertFalse(designSystemGradle.contains("project(\":adapters:"), ":ui:design-system must not depend on adapters")

        // Verify zero dev.p2pkit imports in any ui production source
        val uiSources = listOf(root.resolve("ui/app/src"), root.resolve("ui/design-system/src"))
        for (srcRoot in uiSources) {
            Files.walk(srcRoot).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".kt") && !it.toString().contains("Test") }
                    .forEach { file ->
                        val text = Files.readString(file)
                        assertFalse(text.contains("import dev.p2pkit"), "UI source must not import P2pKit: $file")
                    }
            }
        }
    }

    @Test
    fun iosMainAndSettingsGradleKeepCleanModuleBoundaries() {
        val root = posRoot()
        val settings = Files.readString(root.resolve("settings.gradle.kts"))
        assertFalse(settings.contains(":adapters:local-master-host"), "Orphaned v6 :adapters:local-master-host must stay removed")

        val iosGradle = Files.readString(root.resolve("apps/ios/build.gradle.kts"))
        val iosMainBlock = iosGradle.substringAfter("iosMain.dependencies").substringBefore("iosTest.dependencies")
        assertFalse(iosMainBlock.contains("project(\":core:database\")"), ":apps:ios iosMain must not depend on :core:database")
        assertFalse(iosMainBlock.contains("project(\":adapters:local-rpc\")"), ":apps:ios iosMain must not depend on :adapters:local-rpc")
    }

    @Test
    fun technicalP2pAndManualCryptoPairingScreensAreRemovedFromNormalUserUi() {
        val root = posRoot()
        val setupDir = root.resolve("ui/app/src/commonMain/kotlin/com/ukkera/pos/app/setup")
        assertFalse(Files.exists(setupDir.resolve("LocalSetupLanSection.kt")), "Manual P2P LAN CIDR/NIC/15-workflow screen must stay deleted")
        assertFalse(Files.exists(setupDir.resolve("LocalSetupFreshDevicePairingScreen.kt")), "Manual crypto pairing screen must stay deleted")
        assertFalse(Files.exists(setupDir.resolve("QrCodeView.kt")), "Obsolete QR view must stay deleted")
        assertFalse(Files.exists(setupDir.resolve("LocalSetupModeSelectionScreen.kt")), "Obsolete mode selection screen must stay deleted")

        val appRoute = Files.readString(root.resolve("ui/app/src/commonMain/kotlin/com/ukkera/pos/app/navigation/AppRoute.kt"))
        assertFalse(appRoute.contains("ConnectionSettings"), "Manual IPv4/port ConnectionSettings route must not be exposed in normal user UI")

        val ukkeraApp = Files.readString(root.resolve("ui/app/src/commonMain/kotlin/com/ukkera/pos/app/UkkeraApp.kt"))
        assertFalse(ukkeraApp.contains("ConnectionSettingsScreen"), "Manual ConnectionSettingsScreen must not be exposed in normal user UI")
        assertTrue(ukkeraApp.contains("StationSettingsScreen"), "Hardware StationSettingsScreen must remain available")
    }
}
