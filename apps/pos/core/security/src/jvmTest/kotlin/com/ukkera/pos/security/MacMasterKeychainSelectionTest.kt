package com.ukkera.pos.security

import com.sun.jna.Platform
import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacMasterKeychainSelectionTest {
    @Test
    fun selectModePrefersDataProtectionWhenEntitledAndFallsBackOnlyOnMissingEntitlement() {
        assertEquals(
            MacMasterKeychainMode.DATA_PROTECTION,
            MacMasterKeychainSelection.selectMode(MacMasterKeychainSelection.ERR_SEC_SUCCESS),
        )
        assertEquals(
            MacMasterKeychainMode.DATA_PROTECTION,
            MacMasterKeychainSelection.selectMode(MacMasterKeychainSelection.ERR_SEC_ITEM_NOT_FOUND),
        )
        assertEquals(
            MacMasterKeychainMode.LOGIN_KEYCHAIN,
            MacMasterKeychainSelection.selectMode(MacMasterKeychainSelection.ERR_SEC_MISSING_ENTITLEMENT),
        )
    }

    @Test
    fun selectModeCombinedReadAndKeyCreateDetectsMacOsTahoeMissingEntitlementOnKeygen() {
        assertEquals(
            MacMasterKeychainMode.DATA_PROTECTION,
            MacMasterKeychainSelection.selectMode(
                readStatus = MacMasterKeychainSelection.ERR_SEC_ITEM_NOT_FOUND,
                keyCreateStatus = MacMasterKeychainSelection.ERR_SEC_SUCCESS,
            ),
        )
        assertEquals(
            MacMasterKeychainMode.DATA_PROTECTION,
            MacMasterKeychainSelection.selectMode(
                readStatus = MacMasterKeychainSelection.ERR_SEC_SUCCESS,
                keyCreateStatus = MacMasterKeychainSelection.ERR_SEC_SUCCESS,
            ),
        )
        assertEquals(
            MacMasterKeychainMode.LOGIN_KEYCHAIN,
            MacMasterKeychainSelection.selectMode(
                readStatus = MacMasterKeychainSelection.ERR_SEC_ITEM_NOT_FOUND,
                keyCreateStatus = MacMasterKeychainSelection.ERR_SEC_MISSING_ENTITLEMENT,
            ),
        )
        assertEquals(
            MacMasterKeychainMode.LOGIN_KEYCHAIN,
            MacMasterKeychainSelection.selectMode(
                readStatus = MacMasterKeychainSelection.ERR_SEC_MISSING_ENTITLEMENT,
                keyCreateStatus = MacMasterKeychainSelection.ERR_SEC_SUCCESS,
            ),
        )
        for (status in listOf(-25308, -25293, -25291, -50, -1)) {
            assertFailsWith<IllegalStateException>("Keygen status $status must fail closed") {
                MacMasterKeychainSelection.selectMode(
                    readStatus = MacMasterKeychainSelection.ERR_SEC_ITEM_NOT_FOUND,
                    keyCreateStatus = status,
                )
            }
            assertFailsWith<IllegalStateException>("Read status $status must fail closed") {
                MacMasterKeychainSelection.selectMode(
                    readStatus = status,
                    keyCreateStatus = MacMasterKeychainSelection.ERR_SEC_SUCCESS,
                )
            }
        }
    }

    @Test
    fun selectModeFailsClosedOnLockedOrDeniedKeychainErrors() {
        val failingStatuses = listOf(-25308, -25293, -25291, -50, -1)
        for (status in failingStatuses) {
            assertFailsWith<IllegalStateException>("Status $status must fail closed") {
                MacMasterKeychainSelection.selectMode(status)
            }
        }
    }

    @Test
    fun loginDesktopCustodyRefusesHardwareProtectionDowngrade() {
        val fakeStore = object : JvmSecureIdentityStore {
            override fun read(namespace: String): ByteArray? = null
            override fun putIfAbsent(namespace: String, value: ByteArray): ByteArray = value.copyOf()
            override fun delete(namespace: String): Boolean = false
        }
        val secureHardwareFailure = assertFailsWith<SelfOwnedFailureV1> {
            MacLoginDesktopKeyCustody(fakeStore, SelfOwnedKeyProtectionV1.SECURE_HARDWARE)
        }
        assertEquals(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM, secureHardwareFailure.reason)

        val strongBoxFailure = assertFailsWith<SelfOwnedFailureV1> {
            MacLoginDesktopKeyCustody(fakeStore, SelfOwnedKeyProtectionV1.STRONGBOX)
        }
        assertEquals(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM, strongBoxFailure.reason)
    }

    @Test
    fun loginKeychainPrivateKeyAttributeVerificationEnforcesNonExtractablePermanentP256() {
        val valid = MacLoginKeychain.LoginPrivateKeyAttributes(
            isPermanent = true,
            isExtractable = false,
            keySizeInBits = 256,
            isPrivateClass = true,
            isEcPrimeRandom = true,
        )
        MacLoginKeychain.verifyPrivateKeyAttributes(valid)

        assertFailsWith<IllegalStateException> {
            MacLoginKeychain.verifyPrivateKeyAttributes(valid.copy(isExtractable = true))
        }
        assertFailsWith<IllegalStateException> {
            MacLoginKeychain.verifyPrivateKeyAttributes(valid.copy(isExtractable = null))
        }
        assertFailsWith<IllegalStateException> {
            MacLoginKeychain.verifyPrivateKeyAttributes(valid.copy(isPermanent = false))
        }
        assertFailsWith<IllegalStateException> {
            MacLoginKeychain.verifyPrivateKeyAttributes(valid.copy(isPermanent = null))
        }
        assertFailsWith<IllegalStateException> {
            MacLoginKeychain.verifyPrivateKeyAttributes(valid.copy(keySizeInBits = 384))
        }
        assertFailsWith<IllegalStateException> {
            MacLoginKeychain.verifyPrivateKeyAttributes(valid.copy(keySizeInBits = null))
        }
        assertFailsWith<IllegalStateException> {
            MacLoginKeychain.verifyPrivateKeyAttributes(valid.copy(isPrivateClass = false))
        }
        assertFailsWith<IllegalStateException> {
            MacLoginKeychain.verifyPrivateKeyAttributes(valid.copy(isEcPrimeRandom = false))
        }
    }

    @Test
    fun macHostProbesKeychainAndCompletesMasterCustodyRoundTripWithout34018() {
        if (!Platform.isMac()) return
        val mode = MacMasterKeychainSelection.probeMode()
        val store = MacMasterKeychainSelection.openIdentityStore(mode)
        val namespace = "ukkera-pr1-mac-master-test-${UUID.randomUUID()}"
        val payload = "mac-master-roundtrip-${UUID.randomUUID()}".toByteArray(Charsets.UTF_8)
        try {
            assertNull(store.read(namespace))
            assertContentEquals(payload, store.putIfAbsent(namespace, payload))
            assertContentEquals(payload, assertNotNull(store.read(namespace)))
        } finally {
            store.delete(namespace)
        }

        if (mode == MacMasterKeychainMode.LOGIN_KEYCHAIN) {
            val custody = MacLoginDesktopKeyCustody(store, SelfOwnedKeyProtectionV1.OS_ISOLATED)
            val aesAlias = "pr1-aes-${UUID.randomUUID()}"
            val p256Alias = "pr1-p256-${UUID.randomUUID()}"
            val p256Tag = MacDesktopAliasTag(p256Alias).applicationTag()
            try {
                val aad = "aad-v1".toByteArray(Charsets.UTF_8)
                val plaintext = "master-secret-payload".toByteArray(Charsets.UTF_8)
                custody.createAes(aesAlias)
                val (nonce, ciphertext) = custody.sealAes(aesAlias, aad, plaintext)
                assertContentEquals(plaintext, custody.openAes(aesAlias, aad, nonce, ciphertext))

                assertNull(custody.p256Point(p256Alias))
                val point = custody.createP256(p256Alias)
                assertEquals(65, point.size)
                assertContentEquals(point, assertNotNull(custody.p256Point(p256Alias)))
                val message = "mac-master-p256-sign-check".toByteArray(Charsets.UTF_8)
                val sig = custody.signP256(p256Alias, message)
                assertTrue(JvmP256Primitives.verify(point, message, sig))
            } finally {
                runCatching { store.delete("ukkera.desktop-master.aes.v2/$aesAlias") }
                runCatching { MacLoginKeychain.keyDelete(p256Tag) }
                p256Tag.fill(0)
            }
        }
    }
}
