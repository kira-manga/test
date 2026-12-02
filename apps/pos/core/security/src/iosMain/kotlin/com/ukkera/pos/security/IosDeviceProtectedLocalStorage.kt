package com.ukkera.pos.security

import kotlin.coroutines.cancellation.CancellationException

/**
 * Genuine iPhone/iPad [DeviceProtectedLocalStorage] backed by [IosSelfOwnedStorageKey]
 * (Apple Data Protection Keychain AES-256-GCM + CryptoKit with explicit AAD) (E3-029 / #249).
 *
 * Enforces exact binding equality (`sealed.binding == expected`), configured key reference
 * matching (`sealed.keyReference == reference`), per-table plaintext bounds, fresh 12-byte
 * nonces, and fail-closed error sanitization. Never falls back to plaintext or adjacent keys.
 */
public class IosDeviceProtectedLocalStorage(
    private val expectedReference: ProtectedStorageKeyReference,
    private val storageKey: IosSelfOwnedStorageKey,
    private val requireCurrentLifetime: () -> Boolean,
    override val protectionStatus: KeyProtectionStatus = KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT,
) : DeviceProtectedLocalStorage {
    init {
        require(expectedReference.keyId == storageKey.keyId) {
            "iOS storage key reference must match the bound Keychain key ID"
        }
    }

    override suspend fun seal(
        reference: ProtectedStorageKeyReference,
        binding: ProtectedLocalBinding,
        plaintext: ByteArray,
    ): LocalSealResult {
        if (reference != expectedReference) return LocalSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        if (!requireCurrentLifetime()) return LocalSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        return try {
            binding.requirePlaintextSize(plaintext.size)
            val aad = binding.aad(reference)
            val combined = try {
                storageKey.seal(plaintext, aad)
            } finally {
                aad.fill(0)
            }
            try {
                check(combined.size == ProtectedLocalStorageFormat.NONCE_BYTES + plaintext.size + ProtectedLocalStorageFormat.TAG_BYTES) {
                    "Unexpected CryptoKit AES-GCM envelope length"
                }
                val nonce = combined.copyOfRange(0, ProtectedLocalStorageFormat.NONCE_BYTES)
                val ciphertextAndTag = combined.copyOfRange(ProtectedLocalStorageFormat.NONCE_BYTES, combined.size)
                try {
                    if (!requireCurrentLifetime()) return LocalSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
                    LocalSealResult.Sealed(SealedLocalRecord(binding, reference, nonce, ciphertextAndTag))
                } finally {
                    nonce.fill(0)
                    ciphertextAndTag.fill(0)
                }
            } finally {
                combined.fill(0)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            LocalSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        } catch (_: Exception) {
            LocalSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        }
    }

    override suspend fun open(
        reference: ProtectedStorageKeyReference,
        expected: ProtectedLocalBinding,
        sealed: SealedLocalRecord,
    ): LocalOpenResult {
        if (reference != expectedReference || sealed.keyReference != reference || sealed.binding != expected) {
            return LocalOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        }
        if (!requireCurrentLifetime()) return LocalOpenResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        val nonce = sealed.copyNonce()
        val ciphertextAndTag = sealed.copyCiphertextAndTag()
        val combined = ByteArray(nonce.size + ciphertextAndTag.size)
        val aad = expected.aad(reference)
        return try {
            nonce.copyInto(combined, 0)
            ciphertextAndTag.copyInto(combined, nonce.size)
            val plaintext = storageKey.open(combined, aad)
            try {
                if (!requireCurrentLifetime()) return LocalOpenResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
                expected.requirePlaintextSize(plaintext.size)
                LocalOpenResult.Opened(plaintext)
            } finally {
                plaintext.fill(0)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            LocalOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        } finally {
            nonce.fill(0)
            ciphertextAndTag.fill(0)
            combined.fill(0)
            aad.fill(0)
        }
    }

    override fun toString(): String = "IosDeviceProtectedLocalStorage([REDACTED])"
}
