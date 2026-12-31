package com.ukkera.pos.security

import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Symmetric desktop custody over an OS-protected secret store (macOS data-protection Keychain or
 * Windows DPAPI for the service account). A 32-byte secret per alias is created once (atomic
 * put-if-absent, existing aliases are never replaced) and is used only transiently inside this
 * process; it never crosses the [DesktopKeyCustody] seam. Security class: SOFTWARE.
 */
internal abstract class DesktopSecretStoreCustody(private val store: JvmSecureIdentityStore) : DesktopKeyCustody {
    private val random = SecureRandom()
    /**
     * Bounded, wipe-on-deny/close cache of already proof-verified immutable symmetric secrets for
     * this active lifetime (`openAesVerified`/`sealAesVerified`/`hmacVerified` only). Eliminates
     * repeated DPAPI/Keychain IPC + lock-file ACL checks on every Room row decrypt/encrypt (#901).
     */
    private val cacheGate = Any()
    private val clearGeneration = AtomicLong(0L)
    private val verifiedSecrets = ConcurrentHashMap<String, ByteArray>()

    override fun clearTransientSessionMaterial() {
        synchronized(cacheGate) {
            clearGeneration.incrementAndGet()
            val keys = verifiedSecrets.keys.toList()
            for (k in keys) {
                verifiedSecrets.remove(k)?.let { arr -> synchronized(arr) { arr.fill(0) } }
            }
        }
        try { threadHmacSha256.get()?.reset() } catch (_: Exception) { /* best effort cleanup */ }
        threadHmacSha256.remove()
        try { threadSha256.get()?.reset() } catch (_: Exception) { /* best effort cleanup */ }
        threadSha256.remove()
    }

    override fun createAes(alias: String) = create(AES, alias)
    override fun createHmac(alias: String) = create(HMAC, alias)

    override fun sealAes(alias: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> = use(AES, alias) { secret ->
        sealWithKey(SecretKeySpec(secret, "AES"), aad, plaintext)
    }

    override fun openAes(alias: String, aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray = use(AES, alias) { secret ->
        openWithKey(SecretKeySpec(secret, "AES"), aad, nonce, ciphertext, SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    override fun sealAesVerified(
        alias: String,
        proofAad: ByteArray,
        proofNonce: ByteArray,
        proofCiphertext: ByteArray,
        expectedProofPlaintext: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
    ): Pair<ByteArray, ByteArray> = useVerified(AES, alias) { secret ->
        val key = SecretKeySpec(secret, "AES")
        val actual = openWithKey(key, proofAad, proofNonce, proofCiphertext, SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        try { if (!JvmP256Primitives.same(expectedProofPlaintext, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        sealWithKey(key, aad, plaintext)
    }

    override fun openAesVerified(
        alias: String,
        proofAad: ByteArray,
        proofNonce: ByteArray,
        proofCiphertext: ByteArray,
        expectedProofPlaintext: ByteArray,
        aad: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray = useVerified(AES, alias) { secret ->
        val key = SecretKeySpec(secret, "AES")
        val actual = openWithKey(key, proofAad, proofNonce, proofCiphertext, SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        try { if (!JvmP256Primitives.same(expectedProofPlaintext, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        openWithKey(key, aad, nonce, ciphertext, SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    override fun sealAesBatchVerified(
        alias: String,
        proofAad: ByteArray,
        proofNonce: ByteArray,
        proofCiphertext: ByteArray,
        expectedProofPlaintext: ByteArray,
        items: List<Pair<ByteArray, ByteArray>>,
    ): List<Pair<ByteArray, ByteArray>> = useVerified(AES, alias) { secret ->
        val key = SecretKeySpec(secret, "AES")
        val actual = openWithKey(key, proofAad, proofNonce, proofCiphertext, SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        try { if (!JvmP256Primitives.same(expectedProofPlaintext, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        val output = ArrayList<Pair<ByteArray, ByteArray>>(items.size)
        try {
            for ((aad, plaintext) in items) output += sealWithKey(key, aad, plaintext)
            output
        } catch (failure: Throwable) {
            output.forEach { (nonce, ciphertext) -> nonce.fill(0); ciphertext.fill(0) }
            throw failure
        }
    }

    override fun openAesBatchVerified(
        alias: String,
        proofAad: ByteArray,
        proofNonce: ByteArray,
        proofCiphertext: ByteArray,
        expectedProofPlaintext: ByteArray,
        items: List<Triple<ByteArray, ByteArray, ByteArray>>,
    ): List<ByteArray> = useVerified(AES, alias) { secret ->
        val key = SecretKeySpec(secret, "AES")
        val actual = openWithKey(key, proofAad, proofNonce, proofCiphertext, SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        try { if (!JvmP256Primitives.same(expectedProofPlaintext, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        val output = ArrayList<ByteArray>(items.size)
        try {
            for ((aad, nonce, ciphertext) in items) {
                output += openWithKey(key, aad, nonce, ciphertext, SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            output
        } catch (failure: Throwable) {
            output.forEach { it.fill(0) }
            throw failure
        }
    }

    override fun hmac(alias: String, message: ByteArray): ByteArray = use(HMAC, alias) { secret -> mac(secret, message) }

    override fun hmacVerified(
        alias: String,
        proofMessage: ByteArray,
        expectedProof: ByteArray,
        message: ByteArray,
    ): ByteArray = useVerified(HMAC, alias) { secret ->
        val mac = hmacSha256()
        try {
            mac.init(SecretKeySpec(secret, "HmacSHA256"))
            val actual = mac.doFinal(proofMessage)
            try { if (!JvmP256Primitives.same(expectedProof, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
            finally { actual.fill(0) }
            mac.doFinal(message)
        } finally {
            mac.reset()
        }
    }

    /**
     * Proof-verified AES-256-GCM seal using the V2 key-check value ([DesktopKeyCustody.CHECK_LABEL]).
     * Once verified against [expectedCheckValue], the immutable secret is cached in [verifiedSecrets]
     * for this active lifetime (wiped on [clearTransientSessionMaterial]), avoiding repeated DPAPI
     * / Keychain IPC on every registry or ledger seal.
     */
    internal fun sealAesWithCheckProof(
        alias: String,
        expectedCheckValue: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
    ): Pair<ByteArray, ByteArray> = useVerified(AES, alias) { secret ->
        val key = SecretKeySpec(secret, "AES")
        val actual = aesCheckValue(key)
        try { if (!JvmP256Primitives.same(expectedCheckValue, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        sealWithKey(key, aad, plaintext)
    }

    /** Proof-verified AES-256-GCM open counterpart of [sealAesWithCheckProof]. */
    internal fun openAesWithCheckProof(
        alias: String,
        expectedCheckValue: ByteArray,
        aad: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray = useVerified(AES, alias) { secret ->
        val key = SecretKeySpec(secret, "AES")
        val actual = aesCheckValue(key)
        try { if (!JvmP256Primitives.same(expectedCheckValue, actual)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
        finally { actual.fill(0) }
        openWithKey(key, aad, nonce, ciphertext, SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    private fun aesCheckValue(key: SecretKeySpec): ByteArray {
        val label = DesktopKeyCustody.CHECK_LABEL.toByteArray(Charsets.US_ASCII)
        // Must use a fresh Cipher instance: SunJCE GaloisCounterMode refuses re-initializing
        // the same Cipher in ENCRYPT_MODE with the same (key, zero-IV) pair on the same thread.
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, ByteArray(12)))
        cipher.updateAAD(label)
        val tag = cipher.doFinal()
        return try { sha256().apply { reset() }.digest(tag) } finally { tag.fill(0) }
    }

    private fun sealWithKey(key: SecretKeySpec, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val nonce = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        return nonce to cipher.doFinal(plaintext)
    }

    private fun openWithKey(
        key: SecretKeySpec,
        aad: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
        authFailure: SelfOwnedInstallationFailureV1,
    ): ByteArray {
        desktopKnown(nonce.size == 12 && ciphertext.size >= 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        return try { cipher.doFinal(ciphertext) } catch (_: java.security.GeneralSecurityException) {
            selfOwnedFail(authFailure)
        }
    }

    override fun symmetricCheck(alias: String): ByteArray? =
        symmetricCheckAes(alias) ?: symmetricCheckHmac(alias)

    override fun symmetricCheckAes(alias: String): ByteArray? {
        read(AES, alias)?.let { secret ->
            try { return aesCheckValue(SecretKeySpec(secret, "AES")) }
            finally { secret.fill(0) }
        }
        return null
    }

    /**
     * Computes the AES key-check value and caches the underlying immutable secret in
     * [verifiedSecrets] ONLY when `SHA-256(checkValue)` matches [expectedProofDigest].
     */
    internal fun symmetricCheckAesVerified(alias: String, expectedProofDigest: ByteArray): ByteArray? {
        val cacheKey = namespace(AES, alias)
        val genBefore = clearGeneration.get()
        val cached = verifiedSecrets[cacheKey]
        if (cached != null) {
            val copy = synchronized(cached) { cached.copyOf() }
            if (copy.size == 32 && copy.any { it != 0.toByte() }) {
                return try { aesCheckValue(SecretKeySpec(copy, "AES")) } finally { copy.fill(0) }
            }
            copy.fill(0)
        }
        val secret = read(AES, alias) ?: return null
        try {
            val check = aesCheckValue(SecretKeySpec(secret, "AES"))
            val digest = sha256().apply { reset() }.digest(check)
            try {
                if (JvmP256Primitives.same(expectedProofDigest, digest)) {
                    cacheVerifiedSecret(cacheKey, genBefore, secret)
                }
            } finally { digest.fill(0) }
            return check
        } finally { secret.fill(0) }
    }

    override fun symmetricCheckHmac(alias: String): ByteArray? {
        val label = DesktopKeyCustody.CHECK_LABEL.toByteArray(Charsets.US_ASCII)
        read(HMAC, alias)?.let { secret -> try { return mac(secret, label) } finally { secret.fill(0) } }
        return null
    }

    /**
     * Computes the HMAC key-check value and caches the underlying immutable secret in
     * [verifiedSecrets] ONLY when `SHA-256(checkValue)` matches [expectedProofDigest].
     */
    internal fun symmetricCheckHmacVerified(alias: String, expectedProofDigest: ByteArray): ByteArray? {
        val label = DesktopKeyCustody.CHECK_LABEL.toByteArray(Charsets.US_ASCII)
        val cacheKey = namespace(HMAC, alias)
        val genBefore = clearGeneration.get()
        val cached = verifiedSecrets[cacheKey]
        if (cached != null) {
            val copy = synchronized(cached) { cached.copyOf() }
            if (copy.size == 32 && copy.any { it != 0.toByte() }) {
                return try { mac(copy, label) } finally { copy.fill(0) }
            }
            copy.fill(0)
        }
        val secret = read(HMAC, alias) ?: return null
        try {
            val check = mac(secret, label)
            val digest = sha256().apply { reset() }.digest(check)
            try {
                if (JvmP256Primitives.same(expectedProofDigest, digest)) {
                    cacheVerifiedSecret(cacheKey, genBefore, secret)
                }
            } finally { digest.fill(0) }
            return check
        } finally { secret.fill(0) }
    }

    private fun mac(secret: ByteArray, message: ByteArray): ByteArray {
        val mac = hmacSha256()
        return try {
            mac.init(SecretKeySpec(secret, "HmacSHA256"))
            mac.doFinal(message)
        } finally {
            mac.reset()
        }
    }

    private fun namespace(kind: String, alias: String): String {
        desktopKnown(alias.length in 1..200 && alias.all { it.code in 0x21..0x7e })
        return "ukkera.desktop-master.$kind.v2/$alias"
    }

    private fun read(kind: String, alias: String): ByteArray? = store.read(namespace(kind, alias))?.also {
        if (it.size != 32) { it.fill(0); selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
    }

    private fun create(kind: String, alias: String) {
        // Each alias names exactly one key kind; an existing alias of either kind is never replaced.
        if (store.read(namespace(AES, alias))?.also { it.fill(0) } != null ||
            store.read(namespace(HMAC, alias))?.also { it.fill(0) } != null) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        val secret = ByteArray(32).also(random::nextBytes)
        try {
            val kept = store.putIfAbsent(namespace(kind, alias), secret)
            try { if (!MessageDigest.isEqual(kept, secret)) selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN) }
            finally { kept.fill(0) }
        } finally { secret.fill(0) }
    }

    private inline fun <T> use(kind: String, alias: String, block: (ByteArray) -> T): T {
        val cacheKey = namespace(kind, alias)
        val cached = verifiedSecrets[cacheKey]
        if (cached != null) {
            val copy = synchronized(cached) { cached.copyOf() }
            if (copy.size == 32 && copy.any { it != 0.toByte() }) {
                return try { block(copy) } finally { copy.fill(0) }
            }
            copy.fill(0)
        }
        val secret = read(kind, alias) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        try { return block(secret) } finally { secret.fill(0) }
    }

    private fun cacheVerifiedSecret(cacheKey: String, genBefore: Long, secret: ByteArray) {
        synchronized(cacheGate) {
            if (clearGeneration.get() == genBefore && verifiedSecrets.size < 16) {
                val retained = secret.copyOf()
                val existing = verifiedSecrets.putIfAbsent(cacheKey, retained)
                if (existing != null) retained.fill(0)
            }
        }
    }

    private inline fun <T> useVerified(kind: String, alias: String, block: (ByteArray) -> T): T {
        val cacheKey = namespace(kind, alias)
        val genBefore = clearGeneration.get()
        val cached = verifiedSecrets[cacheKey]
        if (cached != null) {
            val copy = synchronized(cached) { cached.copyOf() }
            if (copy.size == 32 && copy.any { it != 0.toByte() }) {
                return try { block(copy) } finally { copy.fill(0) }
            }
            copy.fill(0)
        }
        val secret = read(kind, alias) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        try {
            val result = block(secret)
            cacheVerifiedSecret(cacheKey, genBefore, secret)
            return result
        } finally {
            secret.fill(0)
        }
    }

    private companion object {
        const val AES = "aes"
        const val HMAC = "hmac"
        val threadHmacSha256: ThreadLocal<Mac?> = ThreadLocal()
        val threadSha256: ThreadLocal<MessageDigest?> = ThreadLocal()
        fun hmacSha256(): Mac = threadHmacSha256.get() ?: Mac.getInstance("HmacSHA256").also(threadHmacSha256::set)
        fun sha256(): MessageDigest = threadSha256.get() ?: MessageDigest.getInstance("SHA-256").also(threadSha256::set)
    }
}

/** macOS: P-256 in the data-protection Keychain (non-extractable), symmetric secrets in Keychain items. */
internal class MacDesktopKeyCustody(store: JvmSecureIdentityStore, private val protection: SelfOwnedKeyProtectionV1) :
    DesktopSecretStoreCustody(store) {
    override fun p256Point(alias: String): ByteArray? =
        MacSelfOwnedSigningKey.readDesktopPublicPointIfExists(MacDesktopAliasTag(alias), protection)
    override fun createP256(alias: String): ByteArray =
        MacSelfOwnedSigningKey.createAfterForcedIntent(MacDesktopAliasTag(alias), protection).use { it.copyPublicPoint() }
    override fun signP256(alias: String, message: ByteArray): ByteArray =
        MacSelfOwnedSigningKey.signDesktopOnce(MacDesktopAliasTag(alias), protection, message)
    override fun signP256WithPoint(alias: String, message: ByteArray): Pair<ByteArray, ByteArray> =
        MacSelfOwnedSigningKey.signDesktopWithPointOnce(MacDesktopAliasTag(alias), protection, message)
    override fun toString(): String = "MacDesktopKeyCustody([REDACTED])"
}

/**
 * macOS login-Keychain Master custody for signed/test/pilot builds without an Apple provisioning
 * profile (`-34018` on Data Protection Keychain). Supports [SelfOwnedKeyProtectionV1.OS_ISOLATED]
 * only; never downgrades hardware-key requests. P-256 keys remain non-extractable.
 */
internal class MacLoginDesktopKeyCustody(
    store: JvmSecureIdentityStore,
    private val protection: SelfOwnedKeyProtectionV1,
) : DesktopSecretStoreCustody(store) {
    init {
        if (protection != SelfOwnedKeyProtectionV1.OS_ISOLATED) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
    }

    override fun p256Point(alias: String): ByteArray? = withTag(alias) { tag ->
        val key = MacLoginKeychain.keyFind(tag) ?: return@withTag null
        try {
            MacLoginKeychain.publicPoint(key)
        } finally {
            MacLoginKeychain.release(key)
        }
    }

    override fun createP256(alias: String): ByteArray = withTag(alias) { tag ->
        val key = MacLoginKeychain.keyCreate(tag)
        try {
            MacLoginKeychain.publicPoint(key)
        } finally {
            MacLoginKeychain.release(key)
        }
    }

    override fun signP256(alias: String, message: ByteArray): ByteArray {
        val (point, signature) = signP256WithPoint(alias, message)
        point.fill(0)
        return signature
    }

    override fun signP256WithPoint(alias: String, message: ByteArray): Pair<ByteArray, ByteArray> = withTag(alias) { tag ->
        val key = MacLoginKeychain.keyFind(tag) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        var point: ByteArray? = null
        try {
            point = MacLoginKeychain.publicPoint(key)
            val signature = MacLoginKeychain.sign(key, message)
            if (!JvmP256Primitives.verify(point, message, signature)) {
                signature.fill(0)
                selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
            }
            point.copyOf() to signature
        } finally {
            point?.fill(0)
            MacLoginKeychain.release(key)
        }
    }

    private inline fun <T> withTag(alias: String, block: (ByteArray) -> T): T {
        val tag = MacDesktopAliasTag(alias).applicationTag()
        return try {
            block(tag)
        } catch (failure: SelfOwnedFailureV1) {
            throw failure
        } catch (_: Exception) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        } finally {
            tag.fill(0)
        }
    }

    override fun toString(): String = "MacLoginDesktopKeyCustody([REDACTED])"
}

/** Windows: P-256 in a service-ACL'd CNG KSP key, symmetric secrets DPAPI-protected for the service. */
internal class WindowsDesktopKeyCustody(store: JvmSecureIdentityStore, private val target: SelfOwnedInstalledIdentityTargetV2,
    private val protection: SelfOwnedKeyProtectionV1) : DesktopSecretStoreCustody(store) {
    override fun p256Point(alias: String): ByteArray? =
        WindowsSelfOwnedSigningKey.readDesktopPublicPointIfExists(target, alias, protection)
    override fun createP256(alias: String): ByteArray =
        WindowsSelfOwnedSigningKey.createDesktop(target, alias, protection).use { it.publicPoint() }
    override fun signP256(alias: String, message: ByteArray): ByteArray =
        WindowsSelfOwnedSigningKey.signDesktopOnce(target, alias, protection, message)
    override fun signP256WithPoint(alias: String, message: ByteArray): Pair<ByteArray, ByteArray> =
        WindowsSelfOwnedSigningKey.signDesktopWithPointOnce(target, alias, protection, message)
    override fun toString(): String = "WindowsDesktopKeyCustody([REDACTED])"
}
