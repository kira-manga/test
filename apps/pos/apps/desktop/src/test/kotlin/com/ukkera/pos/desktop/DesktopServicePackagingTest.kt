package com.ukkera.pos.desktop

import java.io.File
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Service-mode packaging checks (14 November 2026). NOT independent: written by the same author
 * as the packaging change, by explicit owner instruction. Real launchd/SCM behavior is verified
 * only on the owner's Mac and Windows machines (docs/pos/desktop/MANUAL-TESTING.md).
 */
class DesktopServicePackagingTest {
    private val packaging = File(System.getProperty("ukkera.desktop.packaging.dir"))

    @Test
    fun windowsMasterServiceStartsAutomaticallyUnderTheExpectedAccount() {
        val text = File(packaging, "windows/AppxManifest.xml.template").readText()
        assertTrue("StartupType=\"auto\"" in text)
        assertTrue("StartAccount=\"localService\"" in text)
        assertEquals("S-1-5-19", DesktopWindowsServiceIdentity.TEST.target().serviceAccountSid)
    }

    @Test
    fun launchAgentRendersServiceModeOfTheBundledLauncher() {
        val launcher = Path.of("/Applications/UkkeraPOS.app/Contents/MacOS/UkkeraPOS")
        val plist = DesktopMacServiceAgent.render(launcher, Path.of("/Users/a&b/Library/Logs/com.ukkera.pos.master"))
        assertTrue("<string>com.ukkera.pos.master</string>" in plist)
        assertTrue("<string>$launcher</string>\n    <string>--service</string>" in plist)
        assertTrue("<string>/Users/a&amp;b/Library/Logs/com.ukkera.pos.master/master.err.log</string>" in plist)
        assertTrue("<key>RunAtLoad</key>\n  <true/>" in plist)
        assertTrue("<key>Umask</key>\n  <integer>63</integer>" in plist)
        assertTrue("<key>SoftResourceLimits</key>\n  <dict>\n    <key>NumberOfFiles</key>\n    <integer>4096</integer>\n  </dict>" in plist)
        assertTrue("<key>HardResourceLimits</key>\n  <dict>\n    <key>NumberOfFiles</key>\n    <integer>8192</integer>\n  </dict>" in plist)
        assertTrue('@' !in plist.substringAfter("<plist"))
    }

    @Test
    fun launcherMustBeAnInstalledAppBundle() {
        val ok = { _: Path -> true }
        assertEquals(Path.of("/Applications/UkkeraPOS.app/Contents/MacOS/UkkeraPOS"),
            DesktopMacServiceAgent.bundledLauncher("/Applications/UkkeraPOS.app/Contents/MacOS/UkkeraPOS", null, ok))
        listOf(
            "/usr/bin/java",
            "relative/UkkeraPOS.app/Contents/MacOS/UkkeraPOS",
            "/Volumes/UkkeraPOS/UkkeraPOS.app/Contents/MacOS/UkkeraPOS",
            "/private/var/folders/x/AppTranslocation/y/d/UkkeraPOS.app/Contents/MacOS/UkkeraPOS",
        ).forEach { path ->
            assertFailsWith<IllegalStateException>(path) { DesktopMacServiceAgent.bundledLauncher(path, null, ok) }
        }
        assertFailsWith<IllegalStateException> {
            DesktopMacServiceAgent.bundledLauncher("/Applications/UkkeraPOS.app/Contents/MacOS/UkkeraPOS", null) { false }
        }
    }

    @Test
    fun macServiceIdentityRequiresOwnerSigningInputs() {
        assertTrue(DesktopMacServiceIdentity.configured(null, "e".repeat(64)).isFailure)
        assertTrue(DesktopMacServiceIdentity.configured("ABCDE12345", null).isFailure)
        assertTrue(DesktopMacServiceIdentity.configured("bad", "e".repeat(64)).isFailure)
        val identity = DesktopMacServiceIdentity.configured("ABCDE12345", "e".repeat(64)).getOrThrow()
        assertEquals("com.ukkera.pos.local.desktop", identity.signingIdentifier)
    }

    @Test
    fun desktopBuildSupportsExplicitBundledRuntimeJdkForWindowsLanCompatibility() {
        val activeCode = File(packaging.parentFile, "build.gradle.kts").readLines()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        assertTrue("JvmTarget.JVM_17" in activeCode)
        assertTrue("options.release.set(17)" in activeCode)
        assertTrue("providers.gradleProperty(\"ukkera.desktop.runtimeJavaHome\")" in activeCode)
        assertTrue("providers.environmentVariable(\"UKKERA_DESKTOP_RUNTIME_JAVA_HOME\")" in activeCode)
        assertTrue("runtimeDir.isAbsolute" in activeCode)
        assertTrue("runtimeDir.resolve(\"release\").isFile" in activeCode)
        assertTrue("\"bin/jpackage.exe\"" in activeCode)
        assertTrue("\"bin/jpackage\"" in activeCode)
        assertTrue("javaHome =" in activeCode)

        val currentJdk = File(System.getProperty("java.home"))
        assertTrue(currentJdk.isAbsolute && currentJdk.isDirectory)
        assertTrue(currentJdk.resolve("release").isFile)
    }

    @Test
    fun desktopBuildConfiguresLinuxDebFontsWindowsMsixAndMacDeveloperIdSigning() {
        val activeCode = File(packaging.parentFile, "build.gradle.kts").readLines()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        // Linux .deb packaging & fonts-noto-core dependency
        assertTrue("TargetFormat.Deb" in activeCode)
        assertTrue("debPackageVersion =" in activeCode)
        assertTrue("appCategory = \"Office\"" in activeCode)
        assertTrue("\"--linux-package-deps\", \"fonts-noto-core\"" in activeCode)
        // Windows MSIX identity forwarding & packageMsix task
        assertTrue("\"packageName\", \"publisher\", \"applicationId\", \"serviceName\", \"accountSid\"" in activeCode)
        assertTrue("tasks.register<Exec>(\"packageMsix\")" in activeCode)
        assertTrue("scripts/pos/desktop/package-msix.ps1" in activeCode)
        // macOS Developer ID signing properties & ephemeral P12 helper script
        assertTrue("compose.desktop.mac.sign" in activeCode)
        assertTrue("ukkera.mac.signing.enabled" in activeCode)
        assertTrue("compose.desktop.mac.signing.identity" in activeCode)
        assertTrue("compose.desktop.mac.signing.keychain" in activeCode)
        assertTrue("exclude(\"*.sh\")" in activeCode)

        val p12Script = File(packaging, "macos/sign-with-p12.sh")
        assertTrue(p12Script.isFile)
        val scriptText = p12Script.readText()
        assertTrue("umask 077" in scriptText)
        assertTrue("trap cleanup EXIT" in scriptText)
        assertTrue("POS_MAC_CERT_P12_PATH" in scriptText)
        assertTrue("POS_MAC_CERT_P12_BASE64" in scriptText)
        assertTrue("POS_MAC_CERT_P12_PASSWORD" in scriptText)
        assertTrue("set-key-partition-list" in scriptText)
    }
}
