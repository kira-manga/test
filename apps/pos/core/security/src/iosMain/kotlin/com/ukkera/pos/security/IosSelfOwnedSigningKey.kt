package com.ukkera.pos.security

import cnames.structs.__CFDictionary
import cnames.structs.__SecKey
import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFBooleanGetTypeID
import platform.CoreFoundation.CFBooleanGetValue
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataGetTypeID
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetTypeID
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFGetTypeID
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberType
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCompare
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringGetTypeID
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberSInt32Type
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Security.SecAccessControlCreateWithFlags
import platform.Security.SecItemCopyMatching
import platform.Security.SecKeyCopyExternalRepresentation
import platform.Security.SecKeyCopyPublicKey
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyCreateSignature
import platform.Security.SecKeyRef
import platform.Security.SecKeyVerifySignature
import platform.Security.errSecSuccess
import platform.Security.kSecAccessControlPrivateKeyUsage
import platform.Security.kSecAttrAccessControl
import platform.Security.kSecAttrAccessGroup
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrApplicationTag
import platform.Security.kSecAttrIsPermanent
import platform.Security.kSecAttrKeyClass
import platform.Security.kSecAttrKeyClassPrivate
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecAttrTokenID
import platform.Security.kSecAttrTokenIDSecureEnclave
import platform.Security.kSecClass
import platform.Security.kSecClassKey
import platform.Security.kSecKeyAlgorithmECDSASignatureMessageX962SHA256
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecPrivateKeyAttrs
import platform.Security.kSecReturnAttributes
import platform.Security.kSecReturnRef
import platform.Security.kSecUseAuthenticationUI
import platform.Security.kSecUseAuthenticationUIFail
import platform.posix.int32_tVar
import kotlinx.cinterop.readBytes

/**
 * Exact Keychain tag binding for one iOS original-context P-256 signing key (E3-029 / #249).
 * Fixed from the shared LIVE / TRAINING_1 / TRAINING_2 choice plus root/signing-key IDs;
 * callers cannot supply arbitrary Keychain labels or cross-composition tags.
 */
public data class IosSelfOwnedSigningKeyBinding(
    public val composition: SelfOwnedIosCompositionNamespaceV1,
    public val rootId: DomainId,
    public val signingKeyId: DomainId,
    public val appIdGroup: String?,
) {
    init {
        appIdGroup?.let {
            require(it.length in 3..255 && it.all { ch -> ch.code in 0x21..0x7e }) {
                "Invalid iOS Keychain access group"
            }
        }
    }

    internal fun applicationTag(): ByteArray {
        val text = "$TAG_PREFIX/${composition.directoryLabel}/${rootId.value}/${signingKeyId.value}"
        require(text.length in 1..TAG_MAX && text.all { it.code in 0x20..0x7e }) {
            "iOS signing-key tag is outside its fixed ASCII namespace"
        }
        return text.encodeToByteArray()
    }

    override fun toString(): String = "IosSelfOwnedSigningKeyBinding([REDACTED])"

    private companion object {
        const val TAG_PREFIX = "com.ukkera.pos.ios.self-owned.signing-key.v1"
        const val TAG_MAX = 255
    }
}

/**
 * Genuine iPhone/iPad P-256 signing-key custody in the Apple Data Protection Keychain /
 * Secure Enclave (E3-029 / #249).
 *
 * Enforces strict policy fidelity:
 * - `SECURE_HARDWARE` creates/reopens a Secure Enclave key (`kSecAttrTokenIDSecureEnclave` +
 *   `kSecAccessControlPrivateKeyUsage`) and FAILS CLOSED instead of downgrading to software.
 * - `OS_ISOLATED` creates/reopens a permanent non-extractable Data Protection Keychain P-256 key
 *   bound to `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` and `kSecAttrSynchronizable = false`.
 * - `STRONGBOX` is refused as unsupported on iOS.
 * - [reopenExistingOnly] never mints a replacement; it verifies key attributes, public point,
 *   and live sign/verify possession before returning.
 * - Exposes ONLY fixed domain-separated signing methods; there is no arbitrary `sign(message)` API.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosSelfOwnedSigningKey private constructor(
    public val binding: IosSelfOwnedSigningKeyBinding,
    public val protection: SelfOwnedKeyProtectionV1,
    public val security: SelfOwnedIosSigningKeySecurityV1,
    private var privateKey: SecKeyRef?,
    private var publicKey: SecKeyRef?,
    private val publicPoint: ByteArray,
) : AutoCloseable {
    private var closed: Boolean = false

    init {
        require(publicPoint.size == 65 && publicPoint[0] == 4.toByte()) {
            "Expected 65-byte uncompressed P-256 public point"
        }
    }

    /** Copy of the 65-byte uncompressed X9.63 P-256 public key point (0x04 || X || Y). */
    public fun uncompressedPublicPoint(): ByteArray {
        check(!closed) { "iOS signing key is closed" }
        return publicPoint.copyOf()
    }

    /** Signs a canonical iOS original-binding body under its fixed domain separator. */
    public fun signBindingBody(canonicalBindingBody: ByteArray): ByteArray =
        signDomainSeparated(SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, canonicalBindingBody)

    /** Signs a canonical iOS native journal record under its fixed domain separator. */
    public fun signJournalRecord(canonicalJournalPayload: ByteArray): ByteArray =
        signDomainSeparated(SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, canonicalJournalPayload)

    /** Signs a canonical iOS SDK target association body under its fixed domain separator. */
    public fun signSdkAssociation(canonicalAssociationBody: ByteArray): ByteArray =
        signDomainSeparated(SelfOwnedIosNativeProfileV1.SDK_ASSOCIATION_DOMAIN, canonicalAssociationBody)

    /** Verifies a DER-encoded ECDSA-SHA256 signature for a fixed domain-separated payload. */
    public fun verifyDomainSeparated(domain: String, payload: ByteArray, signatureDer: ByteArray): Boolean {
        check(!closed) { "iOS signing key is closed" }
        val pub = checkNotNull(publicKey) { "iOS public key unavailable" }
        val framed = frameDomainPayload(domain, payload)
        return try {
            verifyRaw(pub, framed, signatureDer)
        } finally {
            framed.fill(0)
        }
    }

    private fun signDomainSeparated(domain: String, payload: ByteArray): ByteArray {
        check(!closed) { "iOS signing key is closed" }
        require(payload.isNotEmpty() && payload.size <= SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        val priv = checkNotNull(privateKey) { "iOS private key unavailable" }
        val pub = checkNotNull(publicKey) { "iOS public key unavailable" }
        val framed = frameDomainPayload(domain, payload)
        return try {
            val sig = signRaw(priv, framed)
            check(verifyRaw(pub, framed, sig)) { "iOS signing key self-verification failed" }
            sig
        } finally {
            framed.fill(0)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        val pub = publicKey
        publicKey = null
        val priv = privateKey
        privateKey = null
        var firstError: Throwable? = null
        if (pub != null) {
            try {
                CFRelease(pub)
            } catch (failure: Throwable) {
                firstError = failure
            }
        }
        if (priv != null) {
            try {
                CFRelease(priv)
            } catch (failure: Throwable) {
                if (firstError == null) firstError = failure else firstError.addSuppressed(failure)
            }
        }
        publicPoint.fill(0)
        if (firstError != null) throw firstError
    }

    override fun toString(): String = "IosSelfOwnedSigningKey([REDACTED])"

    public companion object {
        /**
         * Creates one permanent P-256 signing key after the owning namespace has durably recorded
         * its forced intent. Refuses `STRONGBOX`, refuses if a key already exists for [binding],
         * and never downgrades `SECURE_HARDWARE` to software.
         */
        public fun createAfterForcedIntent(
            binding: IosSelfOwnedSigningKeyBinding,
            protection: SelfOwnedKeyProtectionV1,
        ): IosSelfOwnedSigningKey {
            require(protection != SelfOwnedKeyProtectionV1.STRONGBOX) {
                "STRONGBOX is not an iOS key facility"
            }
            check(!keyExists(binding)) { "iOS signing key already exists for this binding" }
            val tag = binding.applicationTag()
            val privateKey = createKeyPair(binding, tag, protection)
            val observedSecurity = if (protection == SelfOwnedKeyProtectionV1.SECURE_HARDWARE) {
                SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE
            } else {
                SelfOwnedIosSigningKeySecurityV1.DATA_PROTECTION_KEYCHAIN_SOFTWARE
            }
            return completeKeyAcquisition(
                privateKey = privateKey,
                derivePublicKey = { SecKeyCopyPublicKey(it) },
                extractPublicPoint = { extractUncompressedPoint(it) },
                expectedPublicPoint = null,
                provePossession = { priv, pub -> provePossession(priv, pub, tag) },
                releaseHandle = { CFRelease(it) },
                buildOwner = { priv, pub, point ->
                    IosSelfOwnedSigningKey(binding, protection, observedSecurity, priv, pub, point)
                },
            )
        }

        /**
         * Reopens an already-created permanent iOS P-256 signing key without ever creating a
         * replacement. Verifies exact Keychain attributes, expected public point (when supplied),
         * and live sign/verify possession.
         */
        public fun reopenExistingOnly(
            binding: IosSelfOwnedSigningKeyBinding,
            protection: SelfOwnedKeyProtectionV1,
            expectedPublicPoint: ByteArray? = null,
        ): IosSelfOwnedSigningKey {
            require(protection != SelfOwnedKeyProtectionV1.STRONGBOX) {
                "STRONGBOX is not an iOS key facility"
            }
            val tag = binding.applicationTag()
            val (privateKey, observedSecurity) = lookupExistingPrivateKey(binding, tag, protection)
            return completeKeyAcquisition(
                privateKey = privateKey,
                derivePublicKey = { SecKeyCopyPublicKey(it) },
                extractPublicPoint = { extractUncompressedPoint(it) },
                expectedPublicPoint = expectedPublicPoint,
                provePossession = { priv, pub -> provePossession(priv, pub, tag) },
                releaseHandle = { CFRelease(it) },
                buildOwner = { priv, pub, point ->
                    IosSelfOwnedSigningKey(binding, protection, observedSecurity, priv, pub, point)
                },
            )
        }

        /**
         * Retains ownership of every acquired native key handle until [buildOwner] succeeds,
         * releasing each acquired handle exactly once on any post-acquisition refusal while
         * preserving both the original failure and any cleanup failure (#466).
         */
        internal fun <Handle, Owner> completeKeyAcquisition(
            privateKey: Handle,
            derivePublicKey: (Handle) -> Handle?,
            extractPublicPoint: (Handle) -> ByteArray,
            expectedPublicPoint: ByteArray? = null,
            provePossession: (Handle, Handle) -> Unit,
            releaseHandle: (Handle) -> Unit,
            buildOwner: (Handle, Handle, ByteArray) -> Owner,
        ): Owner {
            var ownedPrivate: Handle? = privateKey
            var ownedPublic: Handle? = null
            var extractedPoint: ByteArray? = null
            return try {
                val publicKey = checkNotNull(derivePublicKey(privateKey)) {
                    "Failed to derive iOS P-256 public key"
                }
                ownedPublic = publicKey
                val point = extractPublicPoint(publicKey)
                extractedPoint = point
                if (expectedPublicPoint != null) {
                    check(point.contentEquals(expectedPublicPoint)) {
                        "Reopened iOS signing key public point does not match retained original"
                    }
                }
                provePossession(privateKey, publicKey)
                val owner = buildOwner(privateKey, publicKey, point)
                ownedPublic = null
                ownedPrivate = null
                extractedPoint = null
                owner
            } catch (failure: Throwable) {
                extractedPoint?.fill(0)
                extractedPoint = null
                val publicToRelease = ownedPublic
                ownedPublic = null
                if (publicToRelease != null) {
                    try {
                        releaseHandle(publicToRelease)
                    } catch (cleanupFailure: Throwable) {
                        failure.addSuppressed(cleanupFailure)
                    }
                }
                val privateToRelease = ownedPrivate
                ownedPrivate = null
                if (privateToRelease != null) {
                    try {
                        releaseHandle(privateToRelease)
                    } catch (cleanupFailure: Throwable) {
                        failure.addSuppressed(cleanupFailure)
                    }
                }
                throw failure
            }
        }

        private fun frameDomainPayload(domain: String, payload: ByteArray): ByteArray {
            val prefix = "${SelfOwnedIosNativeProfileV1.ID}|$domain|".encodeToByteArray()
            val out = ByteArray(prefix.size + payload.size)
            prefix.copyInto(out, 0)
            payload.copyInto(out, prefix.size)
            return out
        }

        private fun provePossession(privateKey: SecKeyRef, publicKey: SecKeyRef, tag: ByteArray) {
            val nonce = ByteArray(32)
            IosLocalAuthenticationEntropy.fill(nonce)
            val challenge = frameDomainPayload("ios-key-possession-probe/v1", tag + nonce)
            try {
                val sig = signRaw(privateKey, challenge)
                check(verifyRaw(publicKey, challenge, sig)) { "iOS signing key possession proof failed" }
            } finally {
                nonce.fill(0)
                challenge.fill(0)
            }
        }

        private fun keyExists(binding: IosSelfOwnedSigningKeyBinding): Boolean = memScoped {
            val tag = binding.applicationTag()
            CfDict().use { q ->
                q.set(kSecClass, kSecClassKey)
                q.set(kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
                q.set(kSecAttrKeyClass, kSecAttrKeyClassPrivate)
                q.setData(kSecAttrApplicationTag, tag)
                q.set(kSecAttrSynchronizable, kCFBooleanFalse)
                q.set(kSecUseAuthenticationUI, kSecUseAuthenticationUIFail)
                q.set(kSecMatchLimit, kSecMatchLimitOne)
                q.set(kSecReturnRef, kCFBooleanTrue)
                binding.appIdGroup?.let { q.setString(kSecAttrAccessGroup, it) }
                val out = alloc<CFTypeRefVar>()
                out.value = null
                val status = SecItemCopyMatching(q.dict, out.ptr)
                out.value?.let { CFRelease(it) }
                status == errSecSuccess
            }
        }

        private fun createKeyPair(
            binding: IosSelfOwnedSigningKeyBinding,
            tag: ByteArray,
            protection: SelfOwnedKeyProtectionV1,
        ): SecKeyRef = memScoped {
            CfDict().use { attrs ->
                CfDict().use { privAttrs ->
                    privAttrs.set(kSecAttrIsPermanent, kCFBooleanTrue)
                    privAttrs.setData(kSecAttrApplicationTag, tag)
                    privAttrs.set(kSecAttrSynchronizable, kCFBooleanFalse)
                    binding.appIdGroup?.let { privAttrs.setString(kSecAttrAccessGroup, it) }
                    if (protection == SelfOwnedKeyProtectionV1.SECURE_HARDWARE) {
                        val acErr = alloc<CFErrorRefVar>()
                        acErr.value = null
                        val accessControl = SecAccessControlCreateWithFlags(
                            kCFAllocatorDefault,
                            kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
                            kSecAccessControlPrivateKeyUsage,
                            acErr.ptr,
                        )
                        if (accessControl == null) {
                            acErr.value?.let { CFRelease(it) }
                            error("Failed to create Secure Enclave access control")
                        }
                        acErr.value?.let { CFRelease(it) }
                        privAttrs.own(accessControl)
                        privAttrs.set(kSecAttrAccessControl, accessControl)
                        attrs.set(kSecAttrTokenID, kSecAttrTokenIDSecureEnclave)
                    } else {
                        privAttrs.set(kSecAttrAccessible, kSecAttrAccessibleWhenUnlockedThisDeviceOnly)
                    }
                    attrs.set(kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
                    attrs.setInt32(kSecAttrKeySizeInBits, 256)
                    attrs.set(kSecPrivateKeyAttrs, privAttrs.dict)

                    val err = alloc<CFErrorRefVar>()
                    err.value = null
                    val created = SecKeyCreateRandomKey(attrs.dict, err.ptr)
                    if (created == null) {
                        val code = err.value?.let { platform.CoreFoundation.CFErrorGetCode(it) }
                        err.value?.let { CFRelease(it) }
                        code?.let { throwIfMissingKeychainEntitlement("iOS P-256 key generation ($protection)", it.toInt()) }
                        error("iOS P-256 key generation failed for policy=$protection: status=$code")
                    }
                    err.value?.let { CFRelease(it) }
                    created
                }
            }
        }

        private fun lookupExistingPrivateKey(
            binding: IosSelfOwnedSigningKeyBinding,
            tag: ByteArray,
            protection: SelfOwnedKeyProtectionV1,
        ): Pair<SecKeyRef, SelfOwnedIosSigningKeySecurityV1> = memScoped {
            CfDict().use { q ->
                q.set(kSecClass, kSecClassKey)
                q.set(kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
                q.set(kSecAttrKeyClass, kSecAttrKeyClassPrivate)
                q.setData(kSecAttrApplicationTag, tag)
                q.set(kSecAttrSynchronizable, kCFBooleanFalse)
                q.set(kSecUseAuthenticationUI, kSecUseAuthenticationUIFail)
                q.set(kSecMatchLimit, kSecMatchLimitOne)
                q.set(kSecReturnRef, kCFBooleanTrue)
                q.set(kSecReturnAttributes, kCFBooleanTrue)
                binding.appIdGroup?.let { q.setString(kSecAttrAccessGroup, it) }
                if (protection == SelfOwnedKeyProtectionV1.SECURE_HARDWARE) {
                    q.set(kSecAttrTokenID, kSecAttrTokenIDSecureEnclave)
                }
                val out = alloc<CFTypeRefVar>()
                out.value = null
                val status = SecItemCopyMatching(q.dict, out.ptr)
                val result = out.value
                throwIfMissingKeychainEntitlement("Existing iOS P-256 signing key lookup", status)
                check(status == errSecSuccess && result != null && CFGetTypeID(result) == CFDictionaryGetTypeID()) {
                    "Existing iOS P-256 signing key unavailable: status=$status"
                }
                try {
                    val map = result.reinterpret<__CFDictionary>()
                    val sync = CFDictionaryGetValue(map, kSecAttrSynchronizable)
                    if (sync != null) {
                        check(isCfFalseKeychainAttr(sync)) {
                            "iOS signing key must not be synchronizable"
                        }
                    }
                    val tokenVal = CFDictionaryGetValue(map, kSecAttrTokenID)
                    val isSecureEnclave = tokenVal != null &&
                        CFGetTypeID(tokenVal) == CFStringGetTypeID() &&
                        CFStringCompare(tokenVal.reinterpret(), checkNotNull(kSecAttrTokenIDSecureEnclave), 0uL) == 0L
                    if (protection == SelfOwnedKeyProtectionV1.SECURE_HARDWARE) {
                        check(isSecureEnclave) { "Requested SECURE_HARDWARE but reopened key is not in Secure Enclave" }
                    }
                    val refVal = checkNotNull(CFDictionaryGetValue(map, platform.Security.kSecValueRef)) {
                        "Reopened iOS signing key missing kSecValueRef"
                    }
                    // Retain ref beyond dictionary release.
                    platform.CoreFoundation.CFRetain(refVal)
                    val secKey: SecKeyRef = refVal.reinterpret()
                    val observed = if (isSecureEnclave) {
                        SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE
                    } else {
                        SelfOwnedIosSigningKeySecurityV1.DATA_PROTECTION_KEYCHAIN_SOFTWARE
                    }
                    secKey to observed
                } finally {
                    CFRelease(result)
                }
            }
        }

        private fun extractUncompressedPoint(publicKey: SecKeyRef): ByteArray = memScoped {
            val err = alloc<CFErrorRefVar>()
            err.value = null
            val data = SecKeyCopyExternalRepresentation(publicKey, err.ptr)
            if (data == null) {
                err.value?.let { CFRelease(it) }
                error("Failed to export iOS P-256 public key representation")
            }
            try {
                val len = CFDataGetLength(data).toInt()
                check(len == 65) { "Unexpected iOS P-256 public point length: $len" }
                val bytes = checkNotNull(CFDataGetBytePtr(data)).readBytes(len)
                check(bytes[0] == 4.toByte()) { "Expected uncompressed 0x04 EC point" }
                bytes
            } finally {
                CFRelease(data)
            }
        }

        private fun signRaw(privateKey: SecKeyRef, message: ByteArray): ByteArray = memScoped {
            val cfMsg = message.usePinned { pinned ->
                checkNotNull(CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), message.size.toLong()))
            }
            try {
                val err = alloc<CFErrorRefVar>()
                err.value = null
                val cfSig = SecKeyCreateSignature(
                    privateKey,
                    kSecKeyAlgorithmECDSASignatureMessageX962SHA256,
                    cfMsg,
                    err.ptr,
                )
                if (cfSig == null) {
                    err.value?.let { CFRelease(it) }
                    error("iOS P-256 ECDSA signature failed")
                }
                try {
                    val len = CFDataGetLength(cfSig).toInt()
                    check(len in 8..128) { "Unexpected ECDSA signature length: $len" }
                    checkNotNull(CFDataGetBytePtr(cfSig)).readBytes(len)
                } finally {
                    CFRelease(cfSig)
                }
            } finally {
                CFRelease(cfMsg)
            }
        }

        private fun verifyRaw(publicKey: SecKeyRef, message: ByteArray, signatureDer: ByteArray): Boolean = memScoped {
            val cfMsg = message.usePinned { pinned ->
                checkNotNull(CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), message.size.toLong()))
            }
            try {
                val cfSig = signatureDer.usePinned { pinned ->
                    checkNotNull(CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), signatureDer.size.toLong()))
                }
                try {
                    val err = alloc<CFErrorRefVar>()
                    err.value = null
                    val ok = SecKeyVerifySignature(
                        publicKey,
                        kSecKeyAlgorithmECDSASignatureMessageX962SHA256,
                        cfMsg,
                        cfSig,
                        err.ptr,
                    )
                    err.value?.let { CFRelease(it) }
                    ok
                } finally {
                    CFRelease(cfSig)
                }
            } finally {
                CFRelease(cfMsg)
            }
        }

        private class CfDict : AutoCloseable {
            private val owned = mutableListOf<CFTypeRef>()
            val dict: CFMutableDictionaryRef = checkNotNull(
                CFDictionaryCreateMutable(
                    kCFAllocatorDefault,
                    0,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                ),
            )

            fun own(ref: CFTypeRef) { owned += ref }

            fun set(key: CFStringRef?, value: CFTypeRef?) {
                CFDictionarySetValue(dict, checkNotNull(key), checkNotNull(value))
            }

            fun setString(key: CFStringRef?, value: String) = memScoped {
                val cf = checkNotNull(CFStringCreateWithCString(kCFAllocatorDefault, value.cstr.ptr, kCFStringEncodingUTF8))
                owned += cf
                set(key, cf)
            }

            fun setData(key: CFStringRef?, bytes: ByteArray) {
                val cf = bytes.usePinned { pinned ->
                    checkNotNull(CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), bytes.size.toLong()))
                }
                owned += cf
                set(key, cf)
            }

            fun setInt32(key: CFStringRef?, value: Int) = memScoped {
                val v = alloc<int32_tVar>()
                v.value = value
                val num = checkNotNull(CFNumberCreate(kCFAllocatorDefault, kCFNumberSInt32Type, v.ptr))
                owned += num
                set(key, num)
            }

            override fun close() {
                CFRelease(dict)
                owned.asReversed().forEach { CFRelease(it) }
                owned.clear()
            }
        }
    }
}
