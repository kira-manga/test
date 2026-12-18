package com.ukkera.pos.app.setup

import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedLinuxServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedLinuxUiIdentityV2
import com.ukkera.pos.security.SelfOwnedMacServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedMacUiIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsPackagedAppIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsPackagedServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsServiceIdentityV2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalSetupInstalledIdentityFieldsTest {
    private val digest64 = "a".repeat(64)

    @Test
    fun desktopSdkIdentityNeverInvokesAndroidNativeApplicationAccessor() {
        val desktopTargets = listOf(
            SelfOwnedLinuxUiIdentityV2("com.ukkera.pos.desktop.linux.ui", 1000),
            SelfOwnedWindowsPackagedAppIdentityV2(
                "Ukkera.POS.Test_n9kkbga0qmnm6",
                "Ukkera.POS.Test_n9kkbga0qmnm6!UkkeraPOS",
            ),
            SelfOwnedMacUiIdentityV2("com.ukkera.pos.local.desktop", "ABCDE12345", digest64),
            SelfOwnedIosActiveAppIdentityV2("com.ukkera.pos.ios", "ABCDE12345.com.ukkera.pos.ios"),
        )
        for (target in desktopTargets) {
            val fields = sdkIdentityInstalledApplicationFields(
                installedApplication = target,
                readAndroidFields = { error("Desktop SDK identity has no Android application") },
            )
            assertTrue(fields.isNotEmpty(), "Expected review fields for ${target.kind}")
            assertEquals(target.kind.name, fields.first().value)
            assertTrue(fields.all { it.englishLabel.isNotBlank() && it.arabicLabel.isNotBlank() && it.value.isNotBlank() })
        }
    }

    @Test
    fun androidSdkIdentityReadsAndroidApplicationFields() {
        val fields = sdkIdentityInstalledApplicationFields(
            installedApplication = null,
            readAndroidFields = {
                androidInstalledApplicationFields(
                    applicationId = "com.ukkera.pos.local.testing",
                    applicationUid = 10234,
                    apkSignerSha256 = "b".repeat(64),
                    androidIdCommitment = "c".repeat(64),
                )
            },
        )
        assertEquals(4, fields.size)
        assertEquals("com.ukkera.pos.local.testing", fields[0].value)
        assertEquals("10234", fields[1].value)
        assertEquals("b".repeat(64), fields[2].value)
        assertEquals("c".repeat(64), fields[3].value)
    }

    @Test
    fun allEightInstalledIdentityVariantsFormatWithAndWithoutMasterPrefix() {
        val variants = listOf(
            SelfOwnedWindowsPackagedAppIdentityV2(
                "Ukkera.POS.Test_n9kkbga0qmnm6",
                "Ukkera.POS.Test_n9kkbga0qmnm6!UkkeraPOS",
            ),
            SelfOwnedWindowsPackagedServiceIdentityV2(
                "Ukkera.POS.Test_n9kkbga0qmnm6",
                "Ukkera.POS.Test_n9kkbga0qmnm6!UkkeraPOS",
                "S-1-5-80-1-2-3-4-5",
                "S-1-5-19",
            ),
            SelfOwnedWindowsServiceIdentityV2("S-1-5-80-1-2-3-4-5", "S-1-5-19"),
            SelfOwnedMacUiIdentityV2("com.ukkera.pos.local.desktop", "ABCDE12345", digest64),
            SelfOwnedMacServiceIdentityV2("com.ukkera.pos.local.desktop", "ABCDE12345", digest64),
            SelfOwnedIosActiveAppIdentityV2("com.ukkera.pos.ios", "ABCDE12345.com.ukkera.pos.ios"),
            SelfOwnedLinuxUiIdentityV2("com.ukkera.pos.desktop.linux.ui", 1000),
            SelfOwnedLinuxServiceIdentityV2("com.ukkera.pos.desktop.linux.service", 1000),
        )
        for (variant in variants) {
            val plain = installedIdentityTargetFields(variant, masterPrefix = false)
            val master = installedIdentityTargetFields(variant, masterPrefix = true)
            assertEquals(plain.size, master.size)
            assertTrue(master.all { it.englishLabel.startsWith("Master ") })
            assertTrue(master.all { it.arabicLabel.endsWith(" للجهاز الرئيسي") })
        }
    }
}
