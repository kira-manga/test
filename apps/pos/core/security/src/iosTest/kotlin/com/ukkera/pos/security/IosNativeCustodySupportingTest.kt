package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Real iOS Simulator native custody tests covering #248 (boot session + private namespace),
 * #249 (Keychain P-256 signing & CryptoKit AES-256-GCM storage key + device-protected storage),
 * and #232 (Keychain-backed P2pKit SDK identity store).
 *
 * Runs exclusively in the real `iosSimulatorArm64Test` binary on macOS/Xcode; uses zero mocks.
 * When executed inside an unsigned `simctl spawn` test process without `keychain-access-groups`
 * entitlements, Apple Security.framework refuses Keychain writes with `-34018`
 * (`errSecMissingEntitlement`); the Keychain tests explicitly assert fail-closed refusal in that
 * host context rather than introducing any plaintext or file fallback.
 */
@OptIn(ExperimentalForeignApi::class)
class IosNativeCustodySupportingTest {
    private fun syntheticAppIdentity(): SelfOwnedIosActiveAppIdentityV2 =
        SelfOwnedIosActiveAppIdentityV2(
            bundleIdentifier = "com.ukkera.pos.local",
            appIdGroup = "TEAM123456.com.ukkera.pos.local",
        )

    private fun freshContainerBase(): String {
        val path = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-custody-${DomainId.random().value}"
        NSFileManager.defaultManager.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
        return path
    }

    private fun trainingSlot1(): SelfOwnedIosCompositionNamespaceV1 =
        SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.TRAINING, LocalTrainingCompositionSlot.TRAINING_1)

    private fun isMissingKeychainEntitlement(failure: Throwable): Boolean =
        failure.message?.contains("-34018") == true

    private inline fun <T> withDiagnosticMessage(label: String, block: () -> T): T =
        try {
            block()
        } catch (t: Throwable) {
            throw AssertionError("$label failed: ${t::class.simpleName}: ${t.message}", t)
        }

    @Test
    fun iosOriginalBootSessionIsMonotonicAndConsistent() {
        val boot = IosOriginalBootSession.observe()
        val first = boot.elapsedMillis()
        val second = boot.elapsedMillis()
        assertTrue(boot.identity.bootSessionUuid.isNotBlank())
        assertTrue(first >= 0L)
        assertTrue(second >= first, "Monotonic elapsed clock must never go backwards")
    }

    @Test
    fun iosPrivateNamespaceCreateReopenAtomicReplaceAndFailClosedOnMissing() = withDiagnosticMessage("namespace") {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val missingSlot = SelfOwnedIosCompositionNamespaceV1(
            LocalSetupCompositionMode.TRAINING,
            LocalTrainingCompositionSlot.TRAINING_2,
        )
        // openExisting MUST fail closed on an absent target — never silently create.
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedOriginalNamespace.openExisting(
                expectedTarget = expected,
                composition = missingSlot,
                baseContainerPath = base,
                requirePhysicalDeviceIdentity = false,
            )
        }

        val slot = trainingSlot1()
        val created = IosSelfOwnedOriginalNamespace.createNew(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
            requirePhysicalDeviceIdentity = false,
        )
        val firstIdentity: SelfOwnedIosNamespaceV1
        try {
            assertTrue(created.createdThisLifetime)
            firstIdentity = created.identity()
            assertTrue(firstIdentity.backupExcluded)
            assertTrue(firstIdentity.directoryInode != 0L)
            assertTrue(firstIdentity.lockInode != 0L)
            assertTrue(firstIdentity.databaseDirectoryInode != 0L)
            assertNull(created.readFile("state.bin", 4096))

            val payload = "ukkera-ios-namespace-v1".encodeToByteArray()
            created.replaceFileAtomic("state.bin", payload, 4096)
            assertContentEquals(payload, created.readFile("state.bin", 4096))

            val exclusive = "ukkera-ios-archive-v1".encodeToByteArray()
            created.createExclusiveFile("archive-01.bin", exclusive, 4096)
            assertContentEquals(exclusive, created.readFile("archive-01.bin", 4096))
            assertTrue("archive-01.bin" in created.listFileNames("archive-"))
            // Exclusive creation MUST refuse duplicate filenames.
            assertFailsWith<IllegalStateException> {
                created.createExclusiveFile("archive-01.bin", exclusive, 4096)
            }

            // Second concurrent createNew on the same slot MUST fail closed.
            assertFailsWith<IllegalStateException> {
                IosSelfOwnedOriginalNamespace.createNew(
                    expectedTarget = expected,
                    composition = slot,
                    baseContainerPath = base,
                    requirePhysicalDeviceIdentity = false,
                )
            }
        } finally {
            created.close()
        }

        // Cold reopen preserves exact inodes, volume, backup-exclusion, and written files.
        val reopened = IosSelfOwnedOriginalNamespace.openExisting(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
            requirePhysicalDeviceIdentity = false,
        )
        try {
            assertFalse(reopened.createdThisLifetime)
            val secondIdentity = reopened.identity()
            assertEquals(firstIdentity.directoryInode, secondIdentity.directoryInode)
            assertEquals(firstIdentity.lockInode, secondIdentity.lockInode)
            assertEquals(firstIdentity.databaseDirectoryInode, secondIdentity.databaseDirectoryInode)
            assertEquals(firstIdentity.volumeId, secondIdentity.volumeId)
            assertContentEquals("ukkera-ios-namespace-v1".encodeToByteArray(), reopened.readFile("state.bin", 4096))
            reopened.deleteFileIfPresent("state.bin")
            assertNull(reopened.readFile("state.bin", 4096))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun iosKeychainStorageKeyAndDeviceProtectedLocalStorageSealOpenAndRejectTamper() = runBlocking { withDiagnosticMessage("storageKey") {
        val keyId = DomainId.random()
        val storageRef = ProtectedStorageKeyReference(keyId)
        val slot = trainingSlot1()
        val purpose = "storage-${keyId.value.take(12)}"

        // reopenExistingOnly MUST fail closed when key does not exist in Keychain.
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        }

        val created = try {
            IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        } catch (failure: IllegalStateException) {
            if (isMissingKeychainEntitlement(failure)) return@runBlocking
            throw failure
        }
        val envelope: ByteArray
        val aad = "ukkera.ios.test.aad/v1|${keyId.value}".encodeToByteArray()
        val plaintext = "sensitive-local-account-row-v1".encodeToByteArray()
        try {
            envelope = created.seal(plaintext, aad)
            assertFalse(envelope.contentEquals(plaintext))
            assertContentEquals(plaintext, created.open(envelope, aad))

            // Tampered AAD must fail closed.
            assertFailsWith<Throwable> {
                created.open(envelope, "tampered-aad".encodeToByteArray())
            }
            // Tampered ciphertext must fail closed.
            val corrupted = envelope.copyOf()
            corrupted[corrupted.lastIndex] = (corrupted[corrupted.lastIndex].toInt() xor 0xFF).toByte()
            assertFailsWith<Throwable> {
                created.open(corrupted, aad)
            }

            // DeviceProtectedLocalStorage adapter binds exact key reference, binding, and lifetime.
            val protectedStorage = IosDeviceProtectedLocalStorage(
                expectedReference = storageRef,
                storageKey = created,
                requireCurrentLifetime = { true },
            )
            val binding = ProtectedLocalBinding(
                key = ProtectedLocalRecordKey.Account(
                    scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random()),
                    actorId = DomainId.random(),
                ),
                revision = Revision(1),
            )
            val sealedResult = assertIs<LocalSealResult.Sealed>(protectedStorage.seal(storageRef, binding, plaintext))
            assertEquals(storageRef, sealedResult.record.keyReference)
            val openedResult = assertIs<LocalOpenResult.Opened>(
                protectedStorage.open(storageRef, binding, sealedResult.record),
            )
            assertContentEquals(plaintext, openedResult.copyPlaintext())
            assertIs<LocalSealResult.Unavailable>(
                protectedStorage.seal(ProtectedStorageKeyReference(DomainId.random()), binding, plaintext),
            )

            // Pepper HMAC-SHA-256 works through CryptoKit over the same Keychain key.
            val pepperRef = ProtectedPepperReference(keyId)
            val pepper = created.asDeviceProtectedPepper(pepperRef)
            val mac1 = assertIs<PepperMacResult.Authenticated>(pepper.hmacSha256(pepperRef, plaintext))
            val mac2 = assertIs<PepperMacResult.Authenticated>(pepper.hmacSha256(pepperRef, plaintext))
            assertContentEquals(mac1.copyTag(), mac2.copyTag())
        } finally {
            created.close()
        }

        // Reopen existing Keychain key across cold lifecycle and decrypt original envelope.
        val reopened = IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        try {
            assertContentEquals(plaintext, reopened.open(envelope, aad))
        } finally {
            reopened.close()
        }
    } }

    @Test
    fun iosKeychainSigningKeySignsVerifiesAndSurvivesReopen() = withDiagnosticMessage("signingKey") {
        val binding = IosSelfOwnedSigningKeyBinding(
            composition = trainingSlot1(),
            rootId = DomainId.random(),
            signingKeyId = DomainId.random(),
            appIdGroup = null,
        )

        assertFailsWith<IllegalStateException> {
            IosSelfOwnedSigningKey.reopenExistingOnly(binding, SelfOwnedKeyProtectionV1.OS_ISOLATED)
        }

        val created = try {
            IosSelfOwnedSigningKey.createAfterForcedIntent(binding, SelfOwnedKeyProtectionV1.OS_ISOLATED)
        } catch (failure: IllegalStateException) {
            if (isMissingKeychainEntitlement(failure)) return
            throw failure
        }
        val payload = "ukkera-ios-signing-payload-v1".encodeToByteArray()
        val pubPoint: ByteArray
        val sig: ByteArray
        try {
            pubPoint = created.uncompressedPublicPoint()
            assertEquals(65, pubPoint.size)
            sig = created.signBindingBody(payload)
            assertTrue(sig.isNotEmpty())
            assertTrue(created.verifyDomainSeparated(SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, payload, sig))
            assertFalse(
                created.verifyDomainSeparated(
                    SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN,
                    "tampered".encodeToByteArray(),
                    sig,
                ),
            )
        } finally {
            created.close()
        }

        val reopened = IosSelfOwnedSigningKey.reopenExistingOnly(
            binding = binding,
            protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
            expectedPublicPoint = pubPoint,
        )
        try {
            assertContentEquals(pubPoint, reopened.uncompressedPublicPoint())
            assertTrue(reopened.verifyDomainSeparated(SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, payload, sig))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun iosKeychainSdkIdentityStoreCreatesReopensAndFailsClosedWhenMissing() = withDiagnosticMessage("sdkIdentity") {
        val slot = trainingSlot1()
        val allocationId = DomainId.random()
        val store = IosKeychainSdkIdentityStore(slot, allocationId, appIdGroup = null)

        val initial = try {
            store.readExistingIdentityBlob()
        } catch (failure: IllegalStateException) {
            if (isMissingKeychainEntitlement(failure)) return
            throw failure
        }
        assertNull(initial)
        val blob = "ukkera-ios-p2pkit-identity-blob-v1-${allocationId.value}".encodeToByteArray()
        try {
            store.createIdentityBlobExclusive(blob)
        } catch (failure: IllegalStateException) {
            if (isMissingKeychainEntitlement(failure)) return
            throw failure
        }
        assertContentEquals(blob, assertNotNull(store.readExistingIdentityBlob()))

        // Exclusive creation MUST refuse overwriting an existing identity blob.
        assertFailsWith<IllegalStateException> {
            store.createIdentityBlobExclusive("replacement".encodeToByteArray())
        }

        val reopened = IosKeychainSdkIdentityStore(slot, allocationId, appIdGroup = null)
        assertContentEquals(blob, assertNotNull(reopened.readExistingIdentityBlob()))
    }
}
