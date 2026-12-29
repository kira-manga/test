package com.ukkera.pos.security

import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies the Wave 9 AEAD-authenticated `.heads.v2` sidecar in [DesktopMasterClientJournalCustody]:
 * 1. Ordinary head rotations (like Windows Master LOGIN) execute ZERO `JvmSecureIdentityStore`
 *    writes/deletes (`RegFlushKey` churn eliminated).
 * 2. Heads survive full custody reopen via AES-256-GCM AEAD verification.
 * 3. Legacy registry head slots seamlessly migrate once into `.heads.v2` and clean up old slots.
 * 4. Prefixes without a data key (e.g. discovery index parity pins) retain legacy registry fallback.
 */
class Wave9DesktopClientJournalHeadsSidecarTest {
    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    private val base: Path = Files.createTempDirectory(
        Path.of(System.getProperty("user.home")),
        ".wave9-desktop-heads-",
        ownerOnly,
    )

    @AfterTest
    fun cleanup() {
        base.toFile().deleteRecursively()
    }

    private fun testBinding(): SelfOwnedNativeInstalledTargetBindingV1 =
        NativeProvisionerV2Fixture.binding(NativeProvisionerV2Fixture.macIdentity)

    private class CountingIdentityStore(private val delegate: JvmSecureIdentityStore) : JvmSecureIdentityStore {
        val reads = AtomicInteger(0)
        val puts = AtomicInteger(0)
        val deletes = AtomicInteger(0)

        override fun read(namespace: String): ByteArray? {
            reads.incrementAndGet()
            return delegate.read(namespace)
        }

        override fun putIfAbsent(namespace: String, value: ByteArray): ByteArray {
            puts.incrementAndGet()
            return delegate.putIfAbsent(namespace, value)
        }

        override fun delete(namespace: String): Boolean {
            deletes.incrementAndGet()
            return delegate.delete(namespace)
        }
    }

    private class CountingTestOs(
        private val delegate: LinuxTestOs,
        val countingStore: CountingIdentityStore,
        val failSealAes: AtomicBoolean = AtomicBoolean(false),
    ) : DesktopOriginalOs by delegate {
        override val custody: DesktopKeyCustody = object : DesktopKeyCustody by delegate.custody {
            override fun sealAes(alias: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
                if (failSealAes.get()) error("simulated sidecar persistence failure")
                return delegate.custody.sealAes(alias, aad, plaintext)
            }
        }
        override fun openSdkIdentityStore(profile: SelfOwnedNativeProfileV1): JvmSecureIdentityStore = countingStore
    }

    private fun headName(prefix: String, journalId: DomainId, sequence: Long, fillChar: Char): String {
        val seqHex = sequence.toString(16).padStart(16, '0')
        val digestHex = fillChar.toString().repeat(64)
        return "$prefix${journalId.value}/$seqHex/$digestHex"
    }

    @Test
    fun headRotationsUseAeadSidecarWithZeroRegistryWritesAndSurviveReopen() {
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val linuxOs = LinuxTestOs(base, testBinding())
        val countingStore = CountingIdentityStore(linuxOs.openSdkIdentityStore(profile))
        val os = CountingTestOs(linuxOs, countingStore)

        val custody = DesktopMasterClientJournalCustody.of(os, profile)
        val journalId = DomainId.random()
        val prefix = "ukkera.client-journal/v1/${journalId.value}/"
        val dataKey = "$prefix${DomainId.random().value}"

        custody.createKey(dataKey)
        assertEquals(1, countingStore.puts.get(), "Data key creation must write exactly one registry slot")
        assertEquals(0, countingStore.deletes.get())

        val putsAfterDataKey = countingStore.puts.get()
        val deletesAfterDataKey = countingStore.deletes.get()

        var previousHead: String? = null
        for (seq in 1L..20L) {
            val nextHead = headName(prefix, journalId, seq, ('a' + (seq % 6).toInt()))
            custody.createKey(nextHead)
            if (previousHead != null) {
                custody.deleteKey(previousHead)
            }
            assertTrue(custody.keyExists(nextHead))
            if (previousHead != null) assertFalse(custody.keyExists(previousHead))
            previousHead = nextHead
        }

        assertEquals(putsAfterDataKey, countingStore.puts.get(), "Head rotations must not touch DPAPI/Keychain registry (0 RegFlushKey)")
        assertEquals(deletesAfterDataKey, countingStore.deletes.get(), "Head deletions must not touch DPAPI/Keychain registry (0 RegFlushKey)")

        // Reopen a fresh custody instance and verify persisted head survives AEAD verification.
        val reopened = DesktopMasterClientJournalCustody.of(os, profile)
        val expectedHead = requireNotNull(previousHead)
        assertTrue(reopened.keyExists(dataKey))
        assertTrue(reopened.keyExists(expectedHead))
        assertEquals(listOf(dataKey, expectedHead).sorted(), reopened.keyNames(prefix))
    }

    @Test
    fun legacyRegistryHeadsMigrateCleanlyOnFirstOpen() {
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val linuxOs = LinuxTestOs(base, testBinding())
        val countingStore = CountingIdentityStore(linuxOs.openSdkIdentityStore(profile))
        val os = CountingTestOs(linuxOs, countingStore)

        val custody = DesktopMasterClientJournalCustody.of(os, profile)
        val journalId = DomainId.random()
        val prefix = "ukkera.client-journal/v1/${journalId.value}/"
        val dataKey = "$prefix${DomainId.random().value}"
        val legacyHead = headName(prefix, journalId, 1L, 'b')

        // Seed data key normally, then simulate a pre-Wave-9 legacy head stored in the registry.
        custody.createKey(dataKey)
        val prefixHash = java.util.HexFormat.of().formatHex(
            java.security.MessageDigest.getInstance("SHA-256").digest(prefix.encodeToByteArray()),
        )
        val legacySlot = "ukkera.desktop-master.client-journal-index.training-1.v2/$prefixHash/head-1"
        countingStore.putIfAbsent(legacySlot, legacyHead.encodeToByteArray())

        // Reopen: reading keyNames migrates legacy head into `.heads.v2` and removes legacy slot.
        val reopened = DesktopMasterClientJournalCustody.of(os, profile)
        assertEquals(listOf(dataKey, legacyHead).sorted(), reopened.keyNames(prefix))
        assertTrue(reopened.keyExists(legacyHead))
        assertEquals(null, countingStore.read(legacySlot), "Legacy registry head slot should be cleaned up after migration")
    }

    @Test
    fun prefixWithoutDataSlotFallsBackToRegistryForHeadParityPins() {
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val linuxOs = LinuxTestOs(base, testBinding())
        val countingStore = CountingIdentityStore(linuxOs.openSdkIdentityStore(profile))
        val os = CountingTestOs(linuxOs, countingStore)

        val custody = DesktopMasterClientJournalCustody.of(os, profile)
        val pinId = DomainId.random()
        val prefix = "ukkera.physical-discovery-pin/v1/${pinId.value}/"
        val head1 = headName(prefix, pinId, 1L, 'c')
        val head2 = headName(prefix, pinId, 2L, 'd')

        custody.createKey(head1)
        assertTrue(custody.keyExists(head1))
        custody.createKey(head2)
        custody.deleteKey(head1)
        assertFalse(custody.keyExists(head1))
        assertTrue(custody.keyExists(head2))
        assertEquals(listOf(head2), custody.keyNames(prefix))
    }

    @Test
    fun failedSidecarPersistenceDoesNotPoisonInMemoryHeadsCache() {
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val linuxOs = LinuxTestOs(base, testBinding())
        val countingStore = CountingIdentityStore(linuxOs.openSdkIdentityStore(profile))
        val os = CountingTestOs(linuxOs, countingStore)

        val custody = DesktopMasterClientJournalCustody.of(os, profile)
        val journalId = DomainId.random()
        val prefix = "ukkera.client-journal/v1/${journalId.value}/"
        val dataKey = "$prefix${DomainId.random().value}"
        val head1 = headName(prefix, journalId, 1L, 'd')
        val head2 = headName(prefix, journalId, 2L, 'e')

        custody.createKey(dataKey)
        custody.createKey(head1)
        assertTrue(custody.keyExists(head1))

        // Simulate persistence failure on createKey(head2): cache must NOT report head2 as present.
        os.failSealAes.set(true)
        assertFailsWith<IllegalStateException> { custody.createKey(head2) }
        os.failSealAes.set(false)
        assertTrue(custody.keyExists(head1))
        assertFalse(custody.keyExists(head2), "Failed createKey must not poison headsCache")

        // Simulate persistence failure on deleteKey(head1): cache must STILL report head1 as present.
        os.failSealAes.set(true)
        assertFailsWith<IllegalStateException> { custody.deleteKey(head1) }
        os.failSealAes.set(false)
        assertTrue(custody.keyExists(head1), "Failed deleteKey must not poison headsCache")
    }
}
