package com.ukkera.pos.security.desktopmasterv2

import com.ukkera.pos.security.AndroidOwnedInstallationWork
import com.ukkera.pos.security.AndroidProvisionerProcessLease
import com.ukkera.pos.security.DesktopKeyCustody
import com.ukkera.pos.security.DesktopOriginalOs
import com.ukkera.pos.security.DesktopSelfOwnedOriginalPlatform
import com.ukkera.pos.security.LocalCompanyFoundingFactsV1
import com.ukkera.pos.security.LocalCompanyHeadLifetimeV1
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.SelfOwnedCompanyFactsV1
import com.ukkera.pos.security.SelfOwnedDesktopProvisionerV2
import com.ukkera.pos.security.SelfOwnedFailureV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.SelfOwnedProvisionerRegistryStoreV2
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as NativeFixture
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.Assume.assumeTrue

/** Self-authored check of the actual desktop provisioner over a software-backed test provider. */
class DesktopOriginalProtectionSupportingTest {
    @Test fun unprovedDesktopHardwarePoliciesRefuseBeforeAnyKeyOrCompanyIntent() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        val root = Files.createTempDirectory("pos-native-protection-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        println("Native protection SOFTWARE originals retained at " + root)
        val genuine = LinuxTestOs(root, NativeFixture.binding(NativeFixture.macIdentity))
        var created = 0
        val actual = object : DesktopOriginalOs by genuine {
            override val custody: DesktopKeyCustody = object : DesktopKeyCustody by genuine.custody {
                override fun createP256(alias: String): ByteArray {
                    created++
                    return genuine.custody.createP256(alias)
                }

                override fun createAes(alias: String) {
                    created++
                    genuine.custody.createAes(alias)
                }

                override fun createHmac(alias: String) {
                    created++
                    genuine.custody.createHmac(alias)
                }
            }
        }
        val platform = DesktopSelfOwnedOriginalPlatform(actual)
        val profile = SelfOwnedNativeProfileV1.LIVE
        val work = AndroidOwnedInstallationWork(checkNotNull(AndroidProvisionerProcessLease.acquire(profile)), platform.process)
        try {
            val environment = platform.captureEnvironment(work, profile, preparation = true)
            val registry = assertIs<SelfOwnedProvisionerRegistryStoreV2>(platform.provisionerRegistry(environment, work))
            registry.openNative()
            try {
                val keys = platform.provisionerKeys(environment, registry, work)
                val provisioner = SelfOwnedDesktopProvisionerV2(environment, registry, keys, work)
                for (protection in listOf(SelfOwnedKeyProtectionV1.SECURE_HARDWARE, SelfOwnedKeyProtectionV1.STRONGBOX)) {
                    val refusal = assertFailsWith<SelfOwnedFailureV1> { provisioner.prepareNewCompanyAndHead(founding(protection)) }
                    assertEquals(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM, refusal.reason)
                    assertEquals(0, created)
                    assertNull(registry.bootstrapRecordV2())
                    assertNull(registry.companyBootstrapRecordV2())
                }
                provisioner.prepareNewCompanyAndHead(founding(SelfOwnedKeyProtectionV1.OS_ISOLATED))
                assertEquals(7, created)
                val company = assertNotNull(registry.companyBootstrapRecordV2())
                assertEquals(SelfOwnedKeyProtectionV1.OS_ISOLATED, company.original.facts.protection)
            } finally { registry.closeNative() }
        } finally { withTimeout(30_000L) { work.requestClose { }.await() } }
    }

    private fun founding(protection: SelfOwnedKeyProtectionV1): LocalCompanyFoundingFactsV1 =
        LocalCompanyFoundingFactsV1(SelfOwnedCompanyFactsV1("Synthetic Company", "Synthetic Installer", "installer.one", protection),
            "Synthetic Head", "head.one", LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE, LocalCompanyHeadPurposeV1.entries.toSet())
}
