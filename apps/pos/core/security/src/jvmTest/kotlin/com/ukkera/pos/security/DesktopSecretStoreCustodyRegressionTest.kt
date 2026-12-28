package com.ukkera.pos.security

import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Direct regression coverage for [DesktopSecretStoreCustody] (shared base class of
 * [WindowsDesktopKeyCustody], [MacDesktopKeyCustody], and [MacLoginDesktopKeyCustody]).
 *
 * Linux JVM CI runs [LinuxDesktopKeyCustody] for full Master suites, so this test directly
 * exercises [DesktopSecretStoreCustody] on a single thread to catch SunJCE AES-GCM Cipher
 * IV-reuse regressions on fixed-IV [DesktopSecretStoreCustody.symmetricCheckAes] calls.
 */
class DesktopSecretStoreCustodyRegressionTest {
    private class InMemoryIdentityStore : JvmSecureIdentityStore {
        private val map = ConcurrentHashMap<String, ByteArray>()

        override fun read(namespace: String): ByteArray? = map[namespace]?.copyOf()

        override fun putIfAbsent(namespace: String, value: ByteArray): ByteArray {
            val copy = value.copyOf()
            val prev = map.putIfAbsent(namespace, copy)
            return (prev ?: copy).copyOf()
        }

        override fun delete(namespace: String): Boolean {
            val removed = map.remove(namespace) ?: return false
            removed.fill(0)
            return true
        }
    }

    private class TestDesktopSecretStoreCustody(
        store: JvmSecureIdentityStore,
    ) : DesktopSecretStoreCustody(store) {
        override fun p256Point(alias: String): ByteArray? = null
        override fun createP256(alias: String): ByteArray = error("unused")
        override fun signP256(alias: String, message: ByteArray): ByteArray = error("unused")
    }

    @Test
    fun repeatedSymmetricCheckAesOnSameThreadDoesNotThrowGcmIvReuse() {
        val store = InMemoryIdentityStore()
        val custody = TestDesktopSecretStoreCustody(store)
        val alias = "ukkera.pos.live.provisioner.test-registry"

        assertNull(custody.symmetricCheckAes(alias))
        custody.createAes(alias)

        // Mirrors DesktopProvisionerKeysV2.prepareOriginalKeys() -> createOriginal(REGISTRY)
        // followed immediately by assertAllOriginalKeys() on the exact same worker thread.
        val first = assertNotNull(custody.symmetricCheckAes(alias))
        val second = assertNotNull(custody.symmetricCheckAes(alias))
        val third = assertNotNull(custody.symmetricCheck(alias))
        assertEquals(32, first.size)
        assertContentEquals(first, second)
        assertContentEquals(first, third)
        assertNull(custody.symmetricCheckHmac(alias))
    }

    @Test
    fun repeatedSymmetricCheckHmacAndVerifiedOpsAndClearTransientWorkOnSameThread() {
        val store = InMemoryIdentityStore()
        val custody = TestDesktopSecretStoreCustody(store)
        val aesAlias = "ukkera.pos.live.target.aes"
        val hmacAlias = "ukkera.pos.live.provisioner.pepper"

        custody.createAes(aesAlias)
        custody.createHmac(hmacAlias)

        val hmac1 = assertNotNull(custody.symmetricCheckHmac(hmacAlias))
        val hmac2 = assertNotNull(custody.symmetricCheckHmac(hmacAlias))
        assertContentEquals(hmac1, hmac2)
        assertNull(custody.symmetricCheckAes(hmacAlias))

        val proofAad = "proof-aad".encodeToByteArray()
        val proofPlain = "proof-plain".encodeToByteArray()
        val (proofNonce, proofCipher) = custody.sealAes(aesAlias, proofAad, proofPlain)

        val aad = "row-aad".encodeToByteArray()
        val payload = "row-payload".encodeToByteArray()
        val (nonce, cipher) = custody.sealAesVerified(aesAlias, proofAad, proofNonce, proofCipher, proofPlain, aad, payload)
        val opened = custody.openAesVerified(aesAlias, proofAad, proofNonce, proofCipher, proofPlain, aad, nonce, cipher)
        assertContentEquals(payload, opened)

        // Wrong proof must still fail closed even when verifiedSecrets cache is warm.
        assertFailsWith<SelfOwnedFailureV1> {
            custody.openAesVerified(
                aesAlias,
                proofAad,
                proofNonce,
                proofCipher,
                "wrong-plain".encodeToByteArray(),
                aad,
                nonce,
                cipher,
            )
        }

        // After a failed AES-GCM decryption, subsequent symmetricCheckAes & seal/open on same thread still succeed.
        assertNotNull(custody.symmetricCheckAes(aesAlias))
        val batchSealed = custody.sealAesBatchVerified(
            aesAlias,
            proofAad,
            proofNonce,
            proofCipher,
            proofPlain,
            listOf(aad to payload, "aad-2".encodeToByteArray() to "payload-2".encodeToByteArray()),
        )
        val batchOpened = custody.openAesBatchVerified(
            aesAlias,
            proofAad,
            proofNonce,
            proofCipher,
            proofPlain,
            listOf(
                Triple(aad, batchSealed[0].first, batchSealed[0].second),
                Triple("aad-2".encodeToByteArray(), batchSealed[1].first, batchSealed[1].second),
            ),
        )
        assertContentEquals(payload, batchOpened[0])
        assertContentEquals("payload-2".encodeToByteArray(), batchOpened[1])

        // HMAC verified path + wipe + reload.
        val proofMsg = "hmac-proof".encodeToByteArray()
        val expectedMac = custody.hmac(hmacAlias, proofMsg)
        val msg = "tag-message".encodeToByteArray()
        val tag1 = custody.hmacVerified(hmacAlias, proofMsg, expectedMac, msg)
        custody.clearTransientSessionMaterial()
        val tag2 = custody.hmacVerified(hmacAlias, proofMsg, expectedMac, msg)
        assertContentEquals(tag1, tag2)
        val reopened = custody.openAesVerified(aesAlias, proofAad, proofNonce, proofCipher, proofPlain, aad, nonce, cipher)
        assertContentEquals(payload, reopened)
    }
}
