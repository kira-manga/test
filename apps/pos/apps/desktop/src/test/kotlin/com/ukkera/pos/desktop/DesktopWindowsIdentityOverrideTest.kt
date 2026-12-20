package com.ukkera.pos.desktop

import com.ukkera.pos.security.LocalTrainingCompositionSlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopWindowsIdentityOverrideTest {
    @Test
    fun defaultsToTestIdentityWhenNoPropertiesProvided() {
        val pkg = DesktopWindowsPackageIdentity.current { null }
        val svc = DesktopWindowsServiceIdentity.current { null }
        assertEquals(DesktopWindowsPackageIdentity.TEST, pkg)
        assertEquals(DesktopWindowsServiceIdentity.TEST, svc)
        assertTrue(pkg.isTestIdentity)
        assertTrue(svc.isTestIdentity)
    }

    @Test
    fun resolvesCustomReleaseIdentityWhenAllPropertiesProvided() {
        val props = mapOf(
            DesktopWindowsPackageIdentity.PROP_PACKAGE_NAME to "Ukkera.POS.Commercial",
            DesktopWindowsPackageIdentity.PROP_PUBLISHER to "CN=Ukkera Commercial Ltd",
            DesktopWindowsPackageIdentity.PROP_APPLICATION_ID to "UkkeraPOS",
            DesktopWindowsServiceIdentity.PROP_SERVICE_NAME to "UkkeraPOSMaster",
        )
        val pkg = DesktopWindowsPackageIdentity.current { props[it] }
        val svc = DesktopWindowsServiceIdentity.current { props[it] }
        assertFalse(pkg.isTestIdentity)
        assertFalse(svc.isTestIdentity)
        assertEquals("Ukkera.POS.Commercial", pkg.packageName)
        assertEquals("UkkeraPOSMaster", svc.serviceName)
        assertEquals("S-1-5-19", svc.accountSid)
        assertEquals(pkg, svc.packageIdentity)
    }

    @Test
    fun failsClosedOnPartialBlankOrInvalidOverrides() {
        assertFailsWith<IllegalArgumentException> {
            DesktopWindowsPackageIdentity.current { key ->
                if (key == DesktopWindowsPackageIdentity.PROP_PACKAGE_NAME) "Ukkera.POS.Partial" else null
            }
        }
        // Explicitly injected blank properties must fail closed, never fall back to TEST.
        assertFailsWith<IllegalArgumentException> {
            DesktopWindowsPackageIdentity.current { "" }
        }
        // Service name alone without explicit package properties must fail closed.
        assertFailsWith<IllegalArgumentException> {
            DesktopWindowsServiceIdentity.current { key ->
                if (key == DesktopWindowsServiceIdentity.PROP_SERVICE_NAME) "UkkeraPOSMaster" else null
            }
        }
        val pkgOnly = mapOf(
            DesktopWindowsPackageIdentity.PROP_PACKAGE_NAME to "Ukkera.POS.Commercial",
            DesktopWindowsPackageIdentity.PROP_PUBLISHER to "CN=Ukkera Commercial Ltd",
            DesktopWindowsPackageIdentity.PROP_APPLICATION_ID to "UkkeraPOS",
        )
        assertFailsWith<IllegalArgumentException> {
            DesktopWindowsServiceIdentity.current { pkgOnly[it] }
        }
        // Disallowed characters in serviceName must fail closed.
        assertFailsWith<IllegalArgumentException> {
            DesktopWindowsServiceIdentity.current { key ->
                if (key == DesktopWindowsServiceIdentity.PROP_SERVICE_NAME) "Bad Service Name" else pkgOnly[key]
            }
        }
    }

    @Test
    fun macConsoleDirectoryFitsWellWithinDarwinSunPathLimit() {
        val normalizedHome = System.getProperty("user.home").replace('\\', '/').trimEnd('/')
        for (slot in listOf(null, LocalTrainingCompositionSlot.TRAINING_1, LocalTrainingCompositionSlot.TRAINING_2)) {
            val dir = DesktopMasterServiceHost.macConsoleDirectory(slot)
            val normalizedSocket = dir.resolve("setup.sock").toString().replace('\\', '/')
            assertTrue(
                normalizedSocket.endsWith("/Library/Caches/ukkera-pos-ipc/m${desktopMasterConsoleSuffix(slot)}/setup.sock"),
                "Unexpected macOS console path: $normalizedSocket",
            )
            // Fixed suffix after /Users/<username> is <= 54 bytes (leaving 49 bytes for username under 104-byte Darwin sun_path).
            val suffixAfterHome = normalizedSocket.removePrefix(normalizedHome)
            assertTrue(suffixAfterHome.toByteArray(Charsets.UTF_8).size <= 54, "Suffix too long: $suffixAfterHome")
        }
    }
}
