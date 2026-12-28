package com.ukkera.pos.security

/**
 * Windows/macOS non-exportable key custody addressed by an alias that the shared core derives from
 * a retained key intent of THIS namespace. Private/secret key material NEVER crosses this seam:
 * only public points, signatures, ciphertexts, tags and key-check values do. Windows supplies CNG
 * (P-256, AES-GCM) plus a DPAPI-protected HMAC secret; macOS supplies Keychain/Secure Enclave keys.
 *
 * Contract: `create*` refuses an alias that already exists (no replacement, no import); lookups
 * return null only for a genuinely absent alias and fail closed on any other native error; every
 * key is owned by the current OS principal and bound to its profile namespace.
 */
internal interface DesktopKeyCustody {
    /** Uncompressed P-256 point (65 bytes) of [alias], or null when absent. */
    fun p256Point(alias: String): ByteArray?
    /** Creates a fresh non-exportable P-256 signing key and returns its uncompressed point. */
    fun createP256(alias: String): ByteArray
    /** ECDSA P-256 / SHA-256 over [message]; raw 64-byte r||s. */
    fun signP256(alias: String, message: ByteArray): ByteArray
    /** Single-lookup uncompressed P-256 point + ECDSA P-256 / SHA-256 signature over [message]. */
    fun signP256WithPoint(alias: String, message: ByteArray): Pair<ByteArray, ByteArray>? {
        val point = p256Point(alias) ?: return null
        return try {
            point to signP256(alias, message)
        } catch (failure: Throwable) {
            point.fill(0)
            throw failure
        }
    }

    /** Creates a fresh non-exportable AES-256-GCM key. */
    fun createAes(alias: String)
    /** Randomized 12-byte IV AES-256-GCM seal with a 128-bit tag; returns (nonce, ciphertext||tag). */
    fun sealAes(alias: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray>
    fun openAes(alias: String, aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray

    /**
     * Live key-proof verification + AES-256-GCM seal in a single custody key lookup.
     * Verifies [proofNonce]/[proofCiphertext] against [proofAad] and [expectedProofPlaintext]
     * using the exact live key before sealing [plaintext]; fails closed on any mismatch.
     */
    fun sealAesVerified(
        alias: String,
        proofAad: ByteArray,
        proofNonce: ByteArray,
        proofCiphertext: ByteArray,
        expectedProofPlaintext: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
    ): Pair<ByteArray, ByteArray> {
        val actual = try { openAes(alias, proofAad, proofNonce, proofCiphertext) }
        catch (failure: SelfOwnedFailureV1) { throw failure }
        catch (_: Exception) { selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        try { if (!JvmP256Primitives.same(expectedProofPlaintext, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        return sealAes(alias, aad, plaintext)
    }

    /**
     * Live key-proof verification + AES-256-GCM open in a single custody key lookup.
     * Verifies [proofNonce]/[proofCiphertext] against [proofAad] and [expectedProofPlaintext]
     * using the exact live key before opening [ciphertext]; fails closed on any mismatch.
     */
    fun openAesVerified(
        alias: String,
        proofAad: ByteArray,
        proofNonce: ByteArray,
        proofCiphertext: ByteArray,
        expectedProofPlaintext: ByteArray,
        aad: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray {
        val actual = try { openAes(alias, proofAad, proofNonce, proofCiphertext) }
        catch (failure: SelfOwnedFailureV1) { throw failure }
        catch (_: Exception) { selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        try { if (!JvmP256Primitives.same(expectedProofPlaintext, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        return openAes(alias, aad, nonce, ciphertext)
    }

    /** Bounded batch variant of [sealAesVerified]: single key lookup and key-proof verification. */
    fun sealAesBatchVerified(
        alias: String,
        proofAad: ByteArray,
        proofNonce: ByteArray,
        proofCiphertext: ByteArray,
        expectedProofPlaintext: ByteArray,
        items: List<Pair<ByteArray, ByteArray>>,
    ): List<Pair<ByteArray, ByteArray>> {
        val output = ArrayList<Pair<ByteArray, ByteArray>>(items.size)
        try {
            for ((aad, plaintext) in items) {
                output += sealAesVerified(alias, proofAad, proofNonce, proofCiphertext, expectedProofPlaintext, aad, plaintext)
            }
            return output
        } catch (failure: Throwable) {
            output.forEach { (nonce, ciphertext) -> nonce.fill(0); ciphertext.fill(0) }
            throw failure
        }
    }

    /** Bounded batch variant of [openAesVerified]: single key lookup and key-proof verification. */
    fun openAesBatchVerified(
        alias: String,
        proofAad: ByteArray,
        proofNonce: ByteArray,
        proofCiphertext: ByteArray,
        expectedProofPlaintext: ByteArray,
        items: List<Triple<ByteArray, ByteArray, ByteArray>>,
    ): List<ByteArray> {
        val output = ArrayList<ByteArray>(items.size)
        try {
            for ((aad, nonce, ciphertext) in items) {
                output += openAesVerified(alias, proofAad, proofNonce, proofCiphertext, expectedProofPlaintext, aad, nonce, ciphertext)
            }
            return output
        } catch (failure: Throwable) {
            output.forEach { it.fill(0) }
            throw failure
        }
    }

    /** Creates a fresh non-exportable HMAC-SHA256 secret. */
    fun createHmac(alias: String)
    fun hmac(alias: String, message: ByteArray): ByteArray

    /**
     * Live key-proof verification + HMAC-SHA256 in a single custody key lookup.
     * Verifies HMAC([proofMessage]) == [expectedProof] with the exact live key before computing
     * HMAC([message]); fails closed on any mismatch.
     */
    fun hmacVerified(
        alias: String,
        proofMessage: ByteArray,
        expectedProof: ByteArray,
        message: ByteArray,
    ): ByteArray {
        val actual = hmac(alias, proofMessage)
        try { if (!JvmP256Primitives.same(expectedProof, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        return hmac(alias, message)
    }

    /**
     * Deterministic 32-byte key-check value of an existing symmetric key (AES or HMAC) or null when
     * absent; it never reveals the key. Platform rule: HMAC over the fixed check label for HMAC
     * secrets; for AES the GCM tag over the fixed check label as AAD with an all-zero IV and empty
     * plaintext (the only all-zero-IV use; seals always use random IVs), hashed to 32 bytes.
     */
    fun symmetricCheck(alias: String): ByteArray?

    /** Kind-specific symmetric check for known AES aliases (avoids probing HMAC). */
    fun symmetricCheckAes(alias: String): ByteArray? = symmetricCheck(alias)

    /** Kind-specific symmetric check for known HMAC aliases (avoids guaranteed-miss AES probe). */
    fun symmetricCheckHmac(alias: String): ByteArray? = symmetricCheck(alias)

    /** Wipes any transient verified symmetric key handles retained during this active lifetime. */
    fun clearTransientSessionMaterial() = Unit

    companion object {
        const val CHECK_LABEL: String = "ukkera.desktop-key-check/v2"
    }
}

/** Alias grammar: profile namespace + retained key ID; never caller-chosen. */
internal object DesktopKeyAliases {
    fun provisioner(profile: SelfOwnedNativeProfileV1, keyId: com.ukkera.pos.types.DomainId): String =
        "ukkera.pos.${profile.targetDirectoryName}.provisioner.${keyId.value}"
    fun head(profile: SelfOwnedNativeProfileV1, keyId: com.ukkera.pos.types.DomainId): String =
        "ukkera.pos.${profile.targetDirectoryName}.head.${keyId.value}"
    fun target(profile: SelfOwnedNativeProfileV1, keyId: com.ukkera.pos.types.DomainId): String =
        "ukkera.pos.${profile.targetDirectoryName}.target.${keyId.value}"
}
