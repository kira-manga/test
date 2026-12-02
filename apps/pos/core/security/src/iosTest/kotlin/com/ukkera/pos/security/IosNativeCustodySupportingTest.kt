package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Real iOS Simulator native custody tests covering #248 (boot session + private namespace),
 * #249 (Keychain P-256 signing & CryptoKit AES-256-GCM storage key + device-protected storage),
 * and #232 (Keychain-backed P2pKit Ed25519 SDK identity store).
 *
 * Runs exclusively in the real `iosSimulatorArm64Test` binary on macOS/Xcode; uses zero mocks.
 */
class IosNativeCustodySupportingTest {
    private fun syntheticAppIdentity(): SelfOwnedIosActiveAppIdentityV2 =
        SelfOwnedIosActiveAppIdentityV2(
            bundleIdentifier = "com.ukkera.pos.local",
            appIdGroup = "TEAM123456.com.ukkera.pos.local",
        )

    private fun freshNamespaceTag(): SelfOwnedIosCompositionNamespaceV1 =
        SelfOwnedIosCompositionNamespaceV1.Training(DomainId.random())

    @Test
    fun iosOriginalBootSessionIsMonotonicAndConsistent() {
        val boot = IosOriginalBootSession.observe()
        val first = boot.elapsedMillis()
        val second = boot.elapsedMillis()
        assertTrue(boot.identity.bootSessionId.isNotBlank())
        assertTrue(boot.identity.bootEpochSeconds > 0L)
        assertTrue(first >= 0L)
        assertTrue(second >= first, "Monotonic elapsed clock must never go backwards")
    }

    @Test
    fun iosPrivateNamespaceCreateReopenAtomicReplaceAndFailClosedOnMissing() {
        val expected = syntheticAppIdentity()
        val missingSlot = freshNamespaceTag()
        // openExisting MUST fail closed on an absent target — never silently create.
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedOriginalNamespace.openExisting(expected, missingSlot)
        }

        val slot = freshNamespaceTag()
        val created = IosSelfOwnedOriginalNamespace.createNew(expected, slot)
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
                IosSelfOwnedOriginalNamespace.createNew(expected, slot)
            }
        } finally {
            created.close()
        }

        // Cold reopen preserves exact inodes, volume, backup-exclusion, and written files.
        val reopened = IosSelfOwnedOriginalNamespace.openExisting(expected, slot)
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
    fun iosKeychainStorageKeyAndDeviceProtectedLocalStorageSealOpenAndRejectTamper() {
        val keyId = DomainId.random()
        val storageRef = ProtectedStorageKeyReference(keyId)
        val service = "com.ukkera.pos.test.storage.${DomainId.random().value}"
        val account = "key-${keyId.value}"

        // openExisting MUST fail closed when key does not exist in Keychain.
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedStorageKey.openExisting(keyId, service, account, appIdGroup = null)
        }

        val created = IosSelfOwnedStorageKey.createNew(keyId, service, account, appIdGroup = null)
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

            // ProtectedLocalStorage adapter binds to exact key reference and active lifetime.
            val protectedStorage = IosDeviceProtectedLocalStorage(
                expectedReference = storageRef,
                storageKey = created,
                requireCurrentLifetime = { true },
            )
            val sealedRecord = protectedStorage.seal(storageRef, plaintext, aad)
            assertEquals(storageRef, sealedRecord.keyReference)
            assertContentEquals(plaintext, protectedStorage.open(sealedRecord, aad))
            assertFailsWith<IllegalArgumentException> {
                protectedStorage.seal(ProtectedStorageKeyReference(DomainId.random()), plaintext, aad)
            }
        } finally {
            created.close()
        }

        // Reopen existing Keychain key across cold lifecycle and decrypt original envelope.
        val reopened = IosSelfOwnedStorageKey.openExisting(keyId, service, account, appIdGroup = null)
        try {
            assertContentEquals(plaintext, reopened.open(envelope, aad))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun iosKeychainSigningKeySignsVerifiesAndSurvivesReopen() {
        val keyId = DomainId.random()
        val tag = "com.ukkera.pos.test.sign.${keyId.value}"

        assertFailsWith<IllegalStateException> {
            IosSelfOwnedSigningKey.openExisting(keyId, tag, appIdGroup = null)
        }

        val created = IosSelfOwnedSigningKey.createNew(keyId, tag, appIdGroup = null)
        val message = "ukkera-ios-signing-payload-v1".encodeToByteArray()
        val pubDer: ByteArray
        val sig: ByteArray
        try {
            pubDer = created.publicKeySpkiDer()
            assertTrue(pubDer.size > 32)
            sig = created.sign(message)
            assertTrue(sig.isNotEmpty())
            assertTrue(IosSelfOwnedSigningKey.verifySignature(pubDer, message, sig))
            assertFalse(IosSelfOwnedSigningKey.verifySignature(pubDer, "tampered".encodeToByteArray(), sig))
        } finally {
            created.close()
        }

        val reopened = IosSelfOwnedSigningKey.openExisting(keyId, tag, appIdGroup = null)
        try {
            assertContentEquals(pubDer, reopened.publicKeySpkiDer())
            val sig2 = reopened.sign(message)
            assertTrue(IosSelfOwnedSigningKey.verifySignature(pubDer, message, sig2))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun iosKeychainSdkIdentityStoreCreatesReopensAndFailsClosedWhenMissing() {
        val service = "com.ukkera.pos.test.sdk.${DomainId.random().value}"
        val account = "peer-${DomainId.random().value}"

        assertFailsWith<IllegalStateException> {
            IosKeychainSdkIdentityStore.openExisting(service, account, appIdGroup = null)
        }

        val created = IosKeychainSdkIdentityStore.createNew(service, account, appIdGroup = null)
        val peerId = created.peerIdHex()
        val pubHex = created.publicKeyHex()
        assertTrue(peerId.length == 64)
        assertTrue(pubHex.length == 64)
        assertNotEquals("0".repeat(64), peerId)

        val reopened = IosKeychainSdkIdentityStore.openExisting(service, account, appIdGroup = null)
        assertEquals(peerId, reopened.peerIdHex())
        assertEquals(pubHex, reopened.publicKeyHex())
    }
}
