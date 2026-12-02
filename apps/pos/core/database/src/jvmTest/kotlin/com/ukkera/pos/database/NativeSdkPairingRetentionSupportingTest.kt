package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopClientTargetKey
import com.ukkera.pos.security.DesktopClientTargetPlatform
import com.ukkera.pos.security.DesktopDevicePairingTarget
import com.ukkera.pos.security.DesktopKeyCustody
import com.ukkera.pos.security.DevicePairingTargetFiles
import com.ukkera.pos.security.DevicePairingTargetSdkOwner
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingTargetPhase
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.SelfOwnedCompositionNames
import com.ukkera.pos.security.SelfOwnedFailureV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedInstalledIdentityTargetV2
import com.ukkera.pos.security.desktopSdkOwner
import com.ukkera.pos.security.selfOwnedEncode
import com.ukkera.pos.types.DomainId
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Self-authored NATIVE-SDK-PAIRING-RETENTION v1.0.1. Real SDK/native storage with Linux software keys. */
class NativeSdkPairingRetentionSupportingTest {
    @Test fun unknownSdkMetadataSigningKeepsTheOriginalAcquisitionAcrossReopen() {
        assumeTrue(System.getProperty("os.name") == "Linux")
        val root = Files.createTempDirectory("pos-native-sdk-unknown-")
        println("SDK retention SOFTWARE originals at $root")
        val native = LanLinuxClientTargetPlatform(root)
        val platform = ObservedTarget(native)
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val appId = LocalMasterSdkProfileV1.appId(scope)
        val name = "Synthetic SDK retention Client"
        val unknown = DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")).use { target ->
            val prepared = target.original()
            platform.loseNextSignature(DevicePairingTargetFiles.SDK_SIGNING_INTENT, DevicePairingTargetFiles.SDK_READY)
            refuses(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) { target.acquireSdkIdentity(appId, name) }
            target.original().also {
                assertEquals(LocalDevicePairingTargetPhase.SDK_METADATA_SIGNING_INTENT, it.phase)
                assertEquals(prepared.originalPreparationId, it.originalPreparationId)
                assertEquals(prepared.deviceId, it.deviceId)
                assertEquals(prepared.keyId, it.keyId)
                assertNotNull(it.originalSdkAcquisitionId)
            }
        }
        val intent = platform.read(DevicePairingTargetFiles.SDK_SIGNING_INTENT)
        DesktopDevicePairingTarget.openExisting(platform).use { target ->
            assertEquals(unknown, target.original())
            refuses(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) { target.recoverSdkIdentity() }
            refuses(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) { target.acquireSdkIdentity(appId, name) }
            refuses(SelfOwnedInstallationFailureV1.CONFLICT) { target.acquireSdkIdentity(appId, "Changed Client") }
            val otherApp = LocalMasterSdkProfileV1.appId(scope.copy(branchId = DomainId.random()))
            refuses(SelfOwnedInstallationFailureV1.CONFLICT) { target.acquireSdkIdentity(otherApp, name) }
            assertEquals(unknown, target.original())
        }
        assertContentEquals(intent, platform.read(DevicePairingTargetFiles.SDK_SIGNING_INTENT))
        assertFalse(platform.exists(DevicePairingTargetFiles.SDK_READY))
        assertEquals(1, platform.keyCreates)
        assertEquals(1, platform.sdkOwners)
        assertEquals(1, platform.sdkCloses)
        assertEquals(2, platform.signatures)
    }

    @Test fun unknownPossessionKeepsTheExactChallengeAndNeverSignsAgain() = nativeMaster("unknown-possession") { f ->
        val platform = ObservedTarget(clientOs(f.root, "client"))
        val before = f.data()
        lateinit var prepared: LocalDevicePairingAction
        val unknown = DesktopDevicePairingTarget.prepareNew(platform, f.master.coordinates.scope, setOf("POS_CLIENT")).use { target ->
            val sdk = target.acquireSdkIdentity(f.masterSdk.appId, "Synthetic possession Client")
            prepared = f.original().prepareSdkBoundDevicePairing(DomainId.random(), sdk).value()
            platform.loseNextSignature(DevicePairingTargetFiles.RESPONSE_INTENT, DevicePairingTargetFiles.COMPLETE)
            refuses(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) { target.respond(prepared.challenge) }
            target.original().also {
                assertEquals(LocalDevicePairingTargetPhase.RESPONSE_SIGNING_INTENT, it.phase)
                assertEquals(prepared.originalActionId, it.originalPairingActionId)
                assertEquals(prepared.challenge.challengeDigest, it.challengeDigest)
                assertEquals(sdk.descriptorDigest, it.sdkIdentityDigest)
            }
        }
        val intent = platform.read(DevicePairingTargetFiles.RESPONSE_INTENT)
        val foreign = f.target("other")
        val foreignSdk = foreign.acquireSdkIdentity(f.masterSdk.appId, "Different possession Client")
        val other = f.original().prepareSdkBoundDevicePairing(DomainId.random(), foreignSdk).value()
        DesktopDevicePairingTarget.openExisting(platform).use { target ->
            assertEquals(unknown, target.original())
            refuses(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) { target.recoverPossession(prepared.originalActionId) }
            refuses(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) { target.respond(prepared.challenge) }
            refuses(SelfOwnedInstallationFailureV1.CONFLICT) { target.respond(other.challenge) }
            assertEquals(unknown, target.original())
        }
        assertContentEquals(intent, platform.read(DevicePairingTargetFiles.RESPONSE_INTENT))
        assertFalse(platform.exists(DevicePairingTargetFiles.COMPLETE))
        assertEquals(1, platform.keyCreates)
        assertEquals(1, platform.sdkOwners)
        assertEquals(3, platform.signatures)
        assertEquals(LocalDevicePairingPhase.PREPARED, f.original().reviewDevicePairing(prepared.originalActionId).value().phase)
        assertIs<LocalCompanyAuthorityResult.Unavailable>(f.original().recoverDevicePairingApproval(prepared.originalActionId))
        assertEquals(before.originalRecordDigest, f.data().originalRecordDigest)
    }

    @Test fun foreignSdkReconstructionClosesAndTheCompletedOriginalRecoversExactly() = nativeMaster("sdk-reconstruction") { f ->
        val originalNative = clientOs(f.root, "client")
        val platform = ObservedTarget(originalNative)
        val name = "Same visible Client name"
        val scope = f.master.coordinates.scope
        val sdk = DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")).use {
            it.acquireSdkIdentity(f.masterSdk.appId, name)
        }
        val foreignNative = clientOs(f.root, "other")
        val foreignSdk = DesktopDevicePairingTarget.prepareNew(foreignNative, scope, setOf("POS_CLIENT")).use {
            it.acquireSdkIdentity(f.masterSdk.appId, name)
        }
        assertNotEquals(sdk.fingerprint, foreignSdk.fingerprint)
        val original = f.original()
        val action = original.prepareSdkBoundDevicePairing(DomainId.random(), sdk).value()
        val before = f.data()
        val changed = ObservedTarget(originalNative, foreignNative)
        DesktopDevicePairingTarget.openExisting(changed).use { target ->
            assertContentEquals(sdk.copyWireBytes(), target.recoverSdkIdentity().copyWireBytes())
            refuses(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) { target.respond(action.challenge) }
            assertEquals(LocalDevicePairingTargetPhase.SDK_READY, target.original().phase)
        }
        assertEquals(1, changed.sdkOwners)
        assertEquals(1, changed.sdkCloses)
        assertEquals(0, changed.signatures)
        assertEquals(0, changed.keyCreates)
        assertFalse(changed.exists(DevicePairingTargetFiles.RESPONSE_INTENT))
        assertEquals(before.originalRecordDigest, f.data().originalRecordDigest)

        val possession = DesktopDevicePairingTarget.openExisting(platform).use { it.respond(action.challenge) }
        val prove = original.proveDevicePairingTarget(action, possession).value()
        val approval = original.approveDevicePairing(prove, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()).value()
        val certificate = approval.copyAuthorityCertificate()
        val root = approval.copyRootAnnouncement()
        DesktopDevicePairingTarget.openExisting(platform).use { target ->
            assertEquals(LocalDevicePairingTargetPhase.RESPONSE_COMPLETED, target.original().phase)
            assertContentEquals(action.challenge.copyWireBytes(), target.recoverChallenge(action.originalActionId).copyWireBytes())
            assertContentEquals(possession.copyWireBytes(), target.recoverPossession(action.originalActionId).copyWireBytes())
            assertContentEquals(possession.copyWireBytes(), target.respond(action.challenge).copyWireBytes())
        }
        assertEquals(4, platform.signatures)
        assertEquals(2, platform.sdkOwners)
        assertEquals(2, platform.sdkCloses)
        assertEquals(1, platform.keyCreates)
        assertEquals(before.originalRecordDigest, f.data().originalRecordDigest)
        f.cold(emptyList(), before) { reopened ->
            val recovered = reopened.recoverDevicePairingApproval(action.originalActionId).value()
            assertContentEquals(certificate, recovered.copyAuthorityCertificate())
            assertContentEquals(root, recovered.copyRootAnnouncement())
            assertEquals(action.originalActionId, recovered.originalActionId)
        }
    }

    @Test fun unknownNamedHeadEndorsementCannotBeRepeatedAfterColdReopen() {
        val observer = HeadEndorsementObserver()
        nativeMasterRun("unknown-head", observer::wrap) { f ->
            val target = f.target("client")
            val sdk = target.acquireSdkIdentity(f.masterSdk.appId, "Synthetic approved Client")
            val original = f.original()
            val action = original.prepareSdkBoundDevicePairing(DomainId.random(), sdk).value()
            val possession = target.respond(action.challenge)
            val proof = original.proveDevicePairingTarget(action, possession).value()
            val before = f.data()
            assertIs<LocalCompanyAuthorityResult.Unavailable>(
                original.approveDevicePairing(proof, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()))
            assertEquals(1, observer.signatures)
            assertIs<LocalCompanyAuthorityResult.Unavailable>(original.reviewDevicePairing(action.originalActionId))

            lateinit var intent: LocalDevicePairingAction
            f.cold(emptyList(), before) { reopened ->
                intent = reopened.reviewDevicePairing(action.originalActionId).value()
                assertEquals(LocalDevicePairingPhase.SIGNING_INTENT, intent.phase)
                assertContentEquals(action.challenge.copyWireBytes(), intent.challenge.copyWireBytes())
                assertContentEquals(possession.copyWireBytes(), assertNotNull(intent.possession).copyWireBytes())
                assertNotNull(intent.record.approvedHead)
                assertIs<LocalCompanyAuthorityResult.Unavailable>(reopened.recoverDevicePairingApproval(action.originalActionId))
                assertIs<LocalCompanyAuthorityResult.Unavailable>(
                    reopened.approveDevicePairing(intent, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()))
            }
            // A refused retry of unknown work can retire that lifetime, too.
            f.cold(emptyList(), before) { reopened ->
                assertEquals(intent.record, reopened.reviewDevicePairing(action.originalActionId).value().record)
                val refs: List<LocalDevicePairingReference> = reopened.retainedDevicePairings().value()
                assertEquals(action.originalActionId, refs.single().originalActionId)
                assertEquals(LocalDevicePairingPhase.SIGNING_INTENT, refs.single().phase)
                assertIs<LocalCompanyAuthorityResult.Unavailable>(
                    reopened.prepareSdkBoundDevicePairing(DomainId.random(), sdk))
            }
            f.cold(emptyList(), before) { reopened ->
                assertEquals(intent.record, reopened.reviewDevicePairing(action.originalActionId).value().record)
                assertEquals(listOf(action.originalActionId), reopened.retainedDevicePairings().value().map { it.originalActionId })
            }
            assertEquals(1, observer.signatures)
        }
    }

    private class ObservedTarget(
        private val genuine: LanLinuxClientTargetPlatform,
        private val otherSdk: LanLinuxClientTargetPlatform? = null,
    ) : DesktopClientTargetPlatform by genuine {
        var signatures = 0
            private set
        var keyCreates = 0
            private set
        var sdkOwners = 0
            private set
        var sdkCloses = 0
            private set
        private var beforeDiscard: (() -> Unit)? = null

        private fun recordPath(name: String): Path =
            parentDirectory().resolve(SelfOwnedCompositionNames.devicePairingTargetDirectory(slot)).resolve(name)

        fun read(name: String): ByteArray = Files.readAllBytes(recordPath(name))
        fun exists(name: String): Boolean = Files.isRegularFile(recordPath(name))

        fun loseNextSignature(intent: String, completed: String) {
            check(beforeDiscard == null)
            beforeDiscard = {
                assertTrue(exists(intent))
                assertFalse(exists(completed))
            }
        }

        override fun createKey(preparationId: DomainId, keyId: DomainId): DesktopClientTargetKey {
            keyCreates++
            return observe(genuine.createKey(preparationId, keyId))
        }

        override fun openKey(preparationId: DomainId, keyId: DomainId, originalPoint: ByteArray): DesktopClientTargetKey =
            observe(genuine.openKey(preparationId, keyId, originalPoint))

        private fun observe(key: DesktopClientTargetKey): DesktopClientTargetKey = object : DesktopClientTargetKey by key {
            override fun sign(message: ByteArray): ByteArray {
                val signature = key.sign(message)
                signatures++
                val discard = beforeDiscard ?: return signature
                beforeDiscard = null
                try { discard() } finally { signature.fill(0) }
                throw SelfOwnedFailureV1(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }

        override fun newSdkOwner(installed: SelfOwnedInstalledIdentityTargetV2): DevicePairingTargetSdkOwner {
            val owner = otherSdk?.let { desktopSdkOwner(installed, it::identityStore) } ?: genuine.newSdkOwner(installed)
            sdkOwners++
            return object : DevicePairingTargetSdkOwner by owner {
                override fun close() { owner.close(); sdkCloses++ }
            }
        }
    }

    private class HeadEndorsementObserver {
        private val prefix = selfOwnedEncode("original-root-head-approved-one-device-pairing/v2") {}
        var signatures = 0
            private set

        fun wrap(custody: DesktopKeyCustody): DesktopKeyCustody = object : DesktopKeyCustody by custody {
            override fun signP256(alias: String, message: ByteArray): ByteArray {
                val signature = custody.signP256(alias, message)
                if (message.size < prefix.size || prefix.indices.any { prefix[it] != message[it] }) return signature
                signatures++
                signature.fill(0)
                throw SelfOwnedFailureV1(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }
    }

    private fun nativeMaster(label: String, body: suspend (DeviceReadmissionNativeEffectsSupportingTest.Fixture) -> Unit) =
        nativeMasterRun(label, { it }, body)

    private fun clientOs(root: Path, role: String) =
        LanLinuxClientTargetPlatform(LanProcessNativeSupport.privateDirectory(root.resolve(role)))

    private fun nativeMasterRun(label: String, wrapCustody: (DesktopKeyCustody) -> DesktopKeyCustody,
        body: suspend (DeviceReadmissionNativeEffectsSupportingTest.Fixture) -> Unit,
    ) = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(180_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture(label, wrapCustody)
            try {
                fixture.install()
                body(fixture)
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    private fun refuses(expected: SelfOwnedInstallationFailureV1, action: () -> Unit) =
        assertEquals(expected, assertFailsWith<SelfOwnedFailureV1>(block = action).reason)

    private inline fun <reified T> LocalCompanyAuthorityResult<T>.value(): T =
        assertIs<LocalCompanyAuthorityResult.Value<T>>(this).value

    private companion object {
        const val HEAD_LOGIN = "head.one"
        const val HEAD_PASSWORD = "synthetic-head-pass-2026"
    }
}
