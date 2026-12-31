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
    private val expectedScope: BranchScope? = null,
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
        if (expectedScope != null && binding.key.scope != expectedScope) {
            return LocalSealResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        }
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
        if (reference != expectedReference) {
            return LocalOpenResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        }
        if ((expectedScope != null && expected.key.scope != expectedScope) ||
            sealed.keyReference != reference ||
            sealed.binding != expected ||
            sealed.formatVersion != ProtectedLocalStorageFormat.FORMAT_VERSION ||
            sealed.algorithm != ProtectedLocalStorageFormat.ALGORITHM ||
            sealed.ciphertextAndTagSize !in (1 + ProtectedLocalStorageFormat.TAG_BYTES)..
                (expected.table.maximumPlaintextBytes + ProtectedLocalStorageFormat.TAG_BYTES)
        ) {
            return LocalOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        }
        if (!requireCurrentLifetime()) return LocalOpenResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        var nonce: ByteArray? = null
        var ciphertextAndTag: ByteArray? = null
        var combined: ByteArray? = null
        var aad: ByteArray? = null
        return try {
            val n = sealed.copyNonce().also { nonce = it }
            if (n.size != ProtectedLocalStorageFormat.NONCE_BYTES) {
                return LocalOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
            }
            val ct = sealed.copyCiphertextAndTag().also { ciphertextAndTag = it }
            val joined = ByteArray(n.size + ct.size).also { combined = it }
            n.copyInto(joined, 0)
            ct.copyInto(joined, n.size)
            val expectedAad = expected.aad(reference).also { aad = it }
            val plaintext = storageKey.open(joined, expectedAad)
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
            nonce?.fill(0)
            ciphertextAndTag?.fill(0)
            combined?.fill(0)
            aad?.fill(0)
        }
    }

    override suspend fun openBatch(
        reference: ProtectedStorageKeyReference,
        selections: List<ProtectedLocalOpenSelection>,
    ): LocalBatchOpenResult {
        if (reference != expectedReference) return LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        val selected = selections.toList()
        if (selected.size !in 1..4) return LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        val batchScope = selected.first().expected.key.scope
        if ((expectedScope != null && batchScope != expectedScope) ||
            selected.any { sel ->
                sel.expected.key.scope != batchScope ||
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
                var ciphertextAndTag: ByteArray? = null
                var combined: ByteArray? = null
                var aad: ByteArray? = null
                try {
                    if (nonce.size != ProtectedLocalStorageFormat.NONCE_BYTES) {
                        return LocalBatchOpenResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
                    }
                    val ct = sel.sealed.copyCiphertextAndTag().also { ciphertextAndTag = it }
                    val joined = ByteArray(nonce.size + ct.size).also { combined = it }
                    nonce.copyInto(joined, 0)
                    ct.copyInto(joined, nonce.size)
                    val expectedAad = sel.expected.aad(reference).also { aad = it }
                    prepared += Triple(joined, expectedAad, sel.expected.table.maximumPlaintextBytes)
                    combined = null
                    aad = null
                } finally {
                    nonce.fill(0)
                    ciphertextAndTag?.fill(0)
                    combined?.fill(0)
                    aad?.fill(0)
                }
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
        val batchScope = selected.first().binding.key.scope
        if ((expectedScope != null && batchScope != expectedScope) ||
            selected.any { sel ->
                sel.binding.key.scope != batchScope ||
                    sel.size !in 1..sel.binding.table.maximumPlaintextBytes
            }
        ) {
            return LocalBatchSealResult.Unavailable(ProtectedKeyFailure.CORRUPT_PROTECTED_STATE)
        }
        if (!requireCurrentLifetime()) return LocalBatchSealResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
        val prepared = ArrayList<Triple<ByteArray, ByteArray, Int>>(selected.size)
        var sealedEnvelopes: List<ByteArray>? = null
        return try {
            for (sel in selected) {
                var plain: ByteArray? = sel.copyPlaintext()
                var aad: ByteArray? = null
                try {
                    val p = checkNotNull(plain)
                    sel.binding.requirePlaintextSize(p.size)
                    val expectedAad = sel.binding.aad(reference).also { aad = it }
                    prepared += Triple(p, expectedAad, sel.binding.table.maximumPlaintextBytes)
                    plain = null
                    aad = null
                } finally {
                    plain?.fill(0)
                    aad?.fill(0)
                }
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
