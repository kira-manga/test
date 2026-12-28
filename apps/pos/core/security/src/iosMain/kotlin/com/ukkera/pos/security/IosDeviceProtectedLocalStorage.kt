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
) : BatchedDeviceProtectedLocalStorage {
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

    override suspend fun openBatch(
        reference: ProtectedStorageKeyReference,
        selections: List<ProtectedLocalOpenSelection>,
    ): LocalBatchOpenResult {
        if (reference != expectedReference) return LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        val selected = selections.toList()
        if (selected.size !in 1..4) return LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        if (selected.any { sel ->
                sel.sealed.keyReference != reference || sel.sealed.binding != sel.expected ||
                    sel.sealed.formatVersion != ProtectedLocalStorageFormat.FORMAT_VERSION ||
                    sel.sealed.algorithm != ProtectedLocalStorageFormat.ALGORITHM ||
                    sel.sealed.ciphertextAndTagSize !in (1 + ProtectedLocalStorageFormat.TAG_BYTES)..
                        (sel.expected.table.maximumPlaintextBytes + ProtectedLocalStorageFormat.TAG_BYTES)
            }
        ) {
            return LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        }
        if (!requireCurrentLifetime()) return LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        val prepared = ArrayList<Triple<ByteArray, ByteArray, Int>>(selected.size)
        var plaintexts: List<ByteArray>? = null
        return try {
            for (sel in selected) {
                val nonce = sel.sealed.copyNonce()
                val ciphertextAndTag = sel.sealed.copyCiphertextAndTag()
                val combined = ByteArray(nonce.size + ciphertextAndTag.size)
                try {
                    nonce.copyInto(combined, 0)
                    ciphertextAndTag.copyInto(combined, nonce.size)
                } finally {
                    nonce.fill(0)
                    ciphertextAndTag.fill(0)
                }
                val aad = sel.expected.aad(reference)
                prepared += Triple(combined, aad, sel.expected.table.maximumPlaintextBytes)
            }
            val opened = storageKey.openBatch(prepared)
            plaintexts = opened
            if (!requireCurrentLifetime()) return LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
            val results = ArrayList<LocalOpenResult.Opened>(opened.size)
            for (index in opened.indices) {
                selected[index].expected.requirePlaintextSize(opened[index].size)
                results += LocalOpenResult.Opened(opened[index])
            }
            LocalBatchOpenResult.Opened(results)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        } finally {
            prepared.forEach { (combined, aad, _) ->
                combined.fill(0)
                aad.fill(0)
            }
            plaintexts?.forEach { it.fill(0) }
        }
    }

    override suspend fun sealBatch(
        reference: ProtectedStorageKeyReference,
        selections: List<ProtectedLocalSealSelection>,
    ): LocalBatchSealResult {
        if (reference != expectedReference) return LocalBatchSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        val selected = selections.toList()
        if (selected.size !in 1..4) return LocalBatchSealResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        if (!requireCurrentLifetime()) return LocalBatchSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        val prepared = ArrayList<Triple<ByteArray, ByteArray, Int>>(selected.size)
        var sealedEnvelopes: List<ByteArray>? = null
        return try {
            for (sel in selected) {
                val plain = sel.copyPlaintext()
                try {
                    sel.binding.requirePlaintextSize(plain.size)
                } catch (failure: Throwable) {
                    plain.fill(0)
                    throw failure
                }
                val aad = sel.binding.aad(reference)
                prepared += Triple(plain, aad, sel.binding.table.maximumPlaintextBytes)
            }
            val envelopes = storageKey.sealBatch(prepared)
            sealedEnvelopes = envelopes
            if (!requireCurrentLifetime()) return LocalBatchSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
            val records = ArrayList<SealedLocalRecord>(envelopes.size)
            for (index in envelopes.indices) {
                val combined = envelopes[index]
                val expectedLen = ProtectedLocalStorageFormat.NONCE_BYTES +
                    prepared[index].first.size + ProtectedLocalStorageFormat.TAG_BYTES
                check(combined.size == expectedLen) { "Unexpected CryptoKit AES-GCM batch envelope length" }
                val nonce = combined.copyOfRange(0, ProtectedLocalStorageFormat.NONCE_BYTES)
                val ciphertextAndTag = combined.copyOfRange(ProtectedLocalStorageFormat.NONCE_BYTES, combined.size)
                try {
                    records += SealedLocalRecord(selected[index].binding, reference, nonce, ciphertextAndTag)
                } finally {
                    nonce.fill(0)
                    ciphertextAndTag.fill(0)
                }
            }
            LocalBatchSealResult.Sealed(records)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            LocalBatchSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        } finally {
            prepared.forEach { (plain, aad, _) ->
                plain.fill(0)
                aad.fill(0)
            }
            sealedEnvelopes?.forEach { it.fill(0) }
        }
    }

    override fun toString(): String = "IosDeviceProtectedLocalStorage([REDACTED])"
}
