package com.ukkera.pos.security

import cnames.structs.__CFDictionary
import cnames.structs.__SecKey
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFBooleanGetTypeID
import platform.CoreFoundation.CFBooleanGetValue
import platform.CoreFoundation.CFCopyDescription
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataGetTypeID
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetTypeID
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFErrorGetCode
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFGetTypeID
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetTypeID
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringCompare
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringGetCString
import platform.CoreFoundation.CFStringGetIntValue
import platform.CoreFoundation.CFStringGetLength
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
import platform.Foundation.NSBundle
import platform.Foundation.NSLock
import platform.Foundation.NSProcessInfo
import platform.Security.SecAccessControlCreateWithFlags
import platform.Security.SecAccessControlGetTypeID
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecKeyCopyAttributes
import platform.Security.SecKeyCopyExternalRepresentation
import platform.Security.SecKeyCopyPublicKey
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyCreateSignature
import platform.Security.SecKeyCreateWithData
import platform.Security.SecKeyGetTypeID
import platform.Security.SecKeyIsAlgorithmSupported
import platform.Security.SecKeyRef
import platform.Security.SecKeyVerifySignature
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAccessControlPrivateKeyUsage
import platform.Security.kSecAttrAccessControl
import platform.Security.kSecAttrAccessGroup
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrApplicationTag
import platform.Security.kSecAttrCanSign
import platform.Security.kSecAttrCanVerify
import platform.Security.kSecAttrIsPermanent
import platform.Security.kSecAttrKeyClass
import platform.Security.kSecAttrKeyClassPrivate
import platform.Security.kSecAttrKeyClassPublic
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecAttrTokenID
import platform.Security.kSecAttrTokenIDSecureEnclave
import platform.Security.kSecClass
import platform.Security.kSecClassKey
import platform.Security.kSecKeyAlgorithmECDSASignatureMessageX962SHA256
import platform.Security.kSecKeyOperationTypeSign
import platform.Security.kSecKeyOperationTypeVerify
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecPrivateKeyAttrs
import platform.Security.kSecReturnAttributes
import platform.Security.kSecReturnRef
import platform.Security.kSecUseAuthenticationUI
import platform.Security.kSecUseAuthenticationUIFail
import platform.Security.kSecValueRef
import platform.posix.int32_tVar

/**
 * Documented fail-closed refusal for iOS signing-key custody creation/reopen (#444).
 * Carries the exact shared [SelfOwnedInstallationFailureV1] classification (for example
 * `UNSUPPORTED_PLATFORM`, `ALREADY_ENROLLED`, or `KEY_STATE_UNCERTAIN`) while remaining an
 * [IllegalStateException] so fail-closed callers and tests observe exact refusal semantics.
 */
public class IosSelfOwnedSigningKeyRefusalException(
    public val reason: SelfOwnedInstallationFailureV1,
    message: String,
    cause: Throwable? = null,
) : IllegalStateException("ios.signing_key.${reason.name.lowercase()}: $message", cause)

/**
 * Observed native Apple Keychain / `SecKeyCopyAttributes` facts for one iOS P-256 signing key (#444).
 * Extracted directly from `SecItemCopyMatching` and `SecKeyCopyAttributes` on BOTH creation and
 * reopen so custody assurance is always derived from observed OS facts rather than requested policy.
 */
internal data class IosObservedSigningKeyAttributes(
    val applicationTag: ByteArray?,
    val itemIsPermanent: Boolean?,
    val itemSynchronizable: Boolean?,
    val itemAccessibleMatchesWhenUnlockedThisDeviceOnly: Boolean?,
    val itemAccessGroup: String?,
    val itemHasValidAccessControl: Boolean,
    val itemHasAccessControlAttribute: Boolean,
    val itemTokenIsSecureEnclave: Boolean,
    val itemHasTokenIdAttribute: Boolean,
    val privateKeyClassIsPrivate: Boolean,
    val privateKeyTypeIsEcSecPrimeRandom: Boolean,
    val privateKeySizeBits: Int?,
    val privateKeyIsPermanent: Boolean?,
    val privateKeyCanSign: Boolean?,
    val privateKeyTokenIsSecureEnclave: Boolean,
    val privateKeyHasTokenIdAttribute: Boolean,
    val privateKeySignAlgorithmSupported: Boolean,
    /** Observed non-extractability for hardware Secure Enclave keys; null when not probed (software). */
    val privateKeyExportable: Boolean?,
    val publicKeyClassIsPublic: Boolean,
    val publicKeyTypeIsEcSecPrimeRandom: Boolean,
    val publicKeySizeBits: Int?,
    val publicKeyCanVerify: Boolean?,
    val publicKeyVerifyAlgorithmSupported: Boolean,
    /**
     * Observed `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` (`aku`) protection encoded inside
     * `SecAccessControlRef` on real physical iOS Secure Enclave items where Apple omits
     * top-level `kSecAttrAccessible` from `SecItemCopyMatching`.
     */
    val itemAccessControlProtectsWhenUnlockedThisDeviceOnly: Boolean? = null,
    /** Non-sensitive diagnostic representation of observed `kSecAttrAccessible` (never key material). */
    val itemAccessibleRaw: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IosObservedSigningKeyAttributes) return false
        return applicationTag.contentEquals(other.applicationTag) &&
            itemIsPermanent == other.itemIsPermanent &&
            itemSynchronizable == other.itemSynchronizable &&
            itemAccessibleMatchesWhenUnlockedThisDeviceOnly == other.itemAccessibleMatchesWhenUnlockedThisDeviceOnly &&
            itemAccessGroup == other.itemAccessGroup &&
            itemHasValidAccessControl == other.itemHasValidAccessControl &&
            itemHasAccessControlAttribute == other.itemHasAccessControlAttribute &&
            itemTokenIsSecureEnclave == other.itemTokenIsSecureEnclave &&
            itemHasTokenIdAttribute == other.itemHasTokenIdAttribute &&
            privateKeyClassIsPrivate == other.privateKeyClassIsPrivate &&
            privateKeyTypeIsEcSecPrimeRandom == other.privateKeyTypeIsEcSecPrimeRandom &&
            privateKeySizeBits == other.privateKeySizeBits &&
            privateKeyIsPermanent == other.privateKeyIsPermanent &&
            privateKeyCanSign == other.privateKeyCanSign &&
            privateKeyTokenIsSecureEnclave == other.privateKeyTokenIsSecureEnclave &&
            privateKeyHasTokenIdAttribute == other.privateKeyHasTokenIdAttribute &&
            privateKeySignAlgorithmSupported == other.privateKeySignAlgorithmSupported &&
            privateKeyExportable == other.privateKeyExportable &&
            publicKeyClassIsPublic == other.publicKeyClassIsPublic &&
            publicKeyTypeIsEcSecPrimeRandom == other.publicKeyTypeIsEcSecPrimeRandom &&
            publicKeySizeBits == other.publicKeySizeBits &&
            publicKeyCanVerify == other.publicKeyCanVerify &&
            publicKeyVerifyAlgorithmSupported == other.publicKeyVerifyAlgorithmSupported &&
            itemAccessControlProtectsWhenUnlockedThisDeviceOnly == other.itemAccessControlProtectsWhenUnlockedThisDeviceOnly
    }

    override fun hashCode(): Int = (applicationTag?.contentHashCode() ?: 0) * 31 + (privateKeySizeBits ?: 0)
    override fun toString(): String = "IosObservedSigningKeyAttributes([REDACTED])"
}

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
 * Secure Enclave (E3-029 / #249, #444).
 *
 * Enforces strict observed policy fidelity on BOTH creation and reopen:
 * - `SECURE_HARDWARE` creates/reopens a Secure Enclave key (`kSecAttrTokenIDSecureEnclave` +
 *   `kSecAccessControlPrivateKeyUsage`), observes the stored Keychain and `SecKeyCopyAttributes`
 *   protection attributes + non-extractability, and FAILS CLOSED with `UNSUPPORTED_PLATFORM` or
 *   `KEY_STATE_UNCERTAIN` instead of downgrading to software.
 * - `OS_ISOLATED` creates/reopens a permanent OS-isolated software Data Protection Keychain P-256
 *   key bound to observed `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`, `kSecAttrSynchronizable = false`,
 *   and absent `kSecAttrTokenID` / `kSecAttrAccessControl` (no hardware or non-extractability claim).
 * - `STRONGBOX` is refused with `UNSUPPORTED_PLATFORM`.
 * - [reopenExistingOnly] never mints, replaces, or deletes a key; it observes Keychain and SecKey
 *   attributes, expected public point (when supplied), and live sign/verify possession before returning.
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
    private enum class Phase { OPEN, CLOSING, CLOSED, UNCERTAIN }

    private val lifecycleLock: NSLock = NSLock()
    private var phase: Phase = Phase.OPEN

    init {
        require(publicPoint.size == 65 && publicPoint[0] == 4.toByte()) {
            "Expected 65-byte uncompressed P-256 public point"
        }
        require(
            (protection == SelfOwnedKeyProtectionV1.OS_ISOLATED &&
                security == SelfOwnedIosSigningKeySecurityV1.DATA_PROTECTION_KEYCHAIN_SOFTWARE) ||
                (protection == SelfOwnedKeyProtectionV1.SECURE_HARDWARE &&
                    security == SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE),
        ) { "Observed iOS signing-key security level does not match requested protection" }
    }

    private inline fun <T> withLock(block: () -> T): T {
        lifecycleLock.lock()
        return try {
            block()
        } finally {
            lifecycleLock.unlock()
        }
    }

    /** Copy of the 65-byte uncompressed X9.63 P-256 public key point (0x04 || X || Y). */
    public fun uncompressedPublicPoint(): ByteArray = withLock {
        check(phase == Phase.OPEN) { "iOS signing key is closed" }
        publicPoint.copyOf()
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

    /**
     * Signs one canonical wire-spec message (such as `SelfOwnedInstallationWireV1.signingMessage`,
     * `NativeDevicePairingWireV1.endorsementMessage`, `NativeEmployeeEnrollmentWireV1.endorsementMessage`,
     * or `NativeEmployeePolicyActivationWireV1.endorsementMessage`) and returns a self-verified
     * 64-byte canonical low-S IEEE P1363 P-256 signature.
     */
    internal fun signCanonicalLowSP1363(canonicalMessage: ByteArray): ByteArray = withLock {
        check(phase == Phase.OPEN) { "iOS signing key is closed" }
        require(canonicalMessage.isNotEmpty() && canonicalMessage.size <= LocalDevicePairingProfileV1.MAXIMUM_CHALLENGE_BYTES + 16_384)
        val priv = checkNotNull(privateKey) { "iOS private key unavailable" }
        val pub = checkNotNull(publicKey) { "iOS public key unavailable" }
        val der = signRaw(priv, canonicalMessage)
        try {
            check(verifyRaw(pub, canonicalMessage, der)) { "iOS canonical signature self-verification failed" }
            val p1363 = IosP256LowS.derToLowSP1363(der)
            val lowSDer = IosP256LowS.p1363ToDer(p1363)
            try {
                check(verifyRaw(pub, canonicalMessage, lowSDer)) {
                    "iOS canonical low-S signature self-verification failed"
                }
            } finally {
                lowSDer.fill(0)
            }
            p1363
        } finally {
            der.fill(0)
        }
    }

    /**
     * Signs one canonical device-pairing possession message (`NativeDevicePairingWireV1.possessionMessage`)
     * and returns a self-verified 64-byte canonical low-S IEEE P1363 P-256 signature.
     */
    public fun signDevicePairingPossession(challenge: LocalDevicePairingChallenge): ByteArray = withLock {
        check(phase == Phase.OPEN) { "iOS signing key is closed" }
        val priv = checkNotNull(privateKey) { "iOS private key unavailable" }
        val pub = checkNotNull(publicKey) { "iOS public key unavailable" }
        val message = NativeDevicePairingWireV1.possessionMessage(challenge)
        try {
            val der = signRaw(priv, message)
            try {
                check(verifyRaw(pub, message, der)) { "iOS signing key possession self-verification failed" }
                val p1363 = IosP256LowS.derToLowSP1363(der)
                val lowSDer = IosP256LowS.p1363ToDer(p1363)
                try {
                    check(verifyRaw(pub, message, lowSDer)) {
                        "iOS signing key low-S possession self-verification failed"
                    }
                } finally {
                    lowSDer.fill(0)
                }
                p1363
            } finally {
                der.fill(0)
            }
        } finally {
            message.fill(0)
        }
    }

    /** Verifies a DER-encoded ECDSA-SHA256 signature for a fixed domain-separated payload. */
    public fun verifyDomainSeparated(domain: String, payload: ByteArray, signatureDer: ByteArray): Boolean = withLock {
        check(phase == Phase.OPEN) { "iOS signing key is closed" }
        val pub = checkNotNull(publicKey) { "iOS public key unavailable" }
        val framed = frameDomainPayload(domain, payload)
        try {
            verifyRaw(pub, framed, signatureDer)
        } finally {
            framed.fill(0)
        }
    }

    private fun signDomainSeparated(domain: String, payload: ByteArray): ByteArray = withLock {
        check(phase == Phase.OPEN) { "iOS signing key is closed" }
        require(payload.isNotEmpty() && payload.size <= SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        val priv = checkNotNull(privateKey) { "iOS private key unavailable" }
        val pub = checkNotNull(publicKey) { "iOS public key unavailable" }
        val framed = frameDomainPayload(domain, payload)
        try {
            val sig = signRaw(priv, framed)
            check(verifyRaw(pub, framed, sig)) { "iOS signing key self-verification failed" }
            sig
        } finally {
            framed.fill(0)
        }
    }

    override fun close(): Unit = withLock {
        if (phase == Phase.CLOSED) return@withLock
        check(phase == Phase.OPEN) { "iOS signing key closure is uncertain" }
        phase = Phase.CLOSING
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
        if (firstError != null) {
            phase = Phase.UNCERTAIN
            throw firstError
        }
        phase = Phase.CLOSED
    }

    override fun toString(): String = "IosSelfOwnedSigningKey([REDACTED])"

    public companion object {
        private enum class KeyPresence { ABSENT, PRESENT }

        /**
         * Creates one permanent P-256 signing key after the owning namespace has durably recorded
         * its forced intent. Refuses `STRONGBOX` (`UNSUPPORTED_PLATFORM`), refuses if a key already
         * exists for [binding] (`ALREADY_ENROLLED`), never downgrades `SECURE_HARDWARE` to software,
         * and immediately re-observes the stored Keychain & `SecKey` attributes before qualifying
         * the returned custody level (#444). Never deletes an unknown creation result.
         */
        public fun createAfterForcedIntent(
            binding: IosSelfOwnedSigningKeyBinding,
            protection: SelfOwnedKeyProtectionV1,
        ): IosSelfOwnedSigningKey {
            requireSupportedProtection(protection)
            val tag = binding.applicationTag()
            try {
                when (probeKeyPresence(binding, tag)) {
                    KeyPresence.PRESENT -> throw IosSelfOwnedSigningKeyRefusalException(
                        SelfOwnedInstallationFailureV1.ALREADY_ENROLLED,
                        "iOS signing key already exists for this binding",
                    )
                    KeyPresence.ABSENT -> Unit
                }
                val generated = createKeyPair(binding, tag, protection)
                val generatedPoint = try {
                    val generatedPublic = checkNotNull(SecKeyCopyPublicKey(generated)) {
                        "Failed to derive generated iOS P-256 public key"
                    }
                    try {
                        extractUncompressedPoint(generatedPublic)
                    } finally {
                        CFRelease(generatedPublic)
                    }
                } finally {
                    CFRelease(generated)
                }
                return try {
                    // Re-query the persisted Keychain item and qualify from observed native attributes
                    // rather than trusting the requested protection enum (#444).
                    openAndVerifyExistingInternal(
                        binding = binding,
                        tag = tag,
                        protection = protection,
                        expectedPublicPoint = generatedPoint,
                    )
                } finally {
                    generatedPoint.fill(0)
                }
            } finally {
                tag.fill(0)
            }
        }

        /**
         * Reopens an already-created permanent iOS P-256 signing key without ever creating,
         * replacing, or deleting a key. Observes exact Keychain & `SecKey` attributes, expected
         * public point (when supplied), and live sign/verify possession before qualifying (#444).
         */
        public fun reopenExistingOnly(
            binding: IosSelfOwnedSigningKeyBinding,
            protection: SelfOwnedKeyProtectionV1,
            expectedPublicPoint: ByteArray? = null,
        ): IosSelfOwnedSigningKey {
            requireSupportedProtection(protection)
            val tag = binding.applicationTag()
            return try {
                openAndVerifyExistingInternal(
                    binding = binding,
                    tag = tag,
                    protection = protection,
                    expectedPublicPoint = expectedPublicPoint,
                )
            } finally {
                tag.fill(0)
            }
        }

        /**
         * Deletes an unlinked Keychain P-256 signing key if present (`errSecSuccess` or
         * `errSecItemNotFound`). Used exclusively when purging unlinked/failed fresh pairing slots.
         */
        internal fun deleteExistingIfPresent(
            binding: IosSelfOwnedSigningKeyBinding,
        ) {
            val tag = binding.applicationTag()
            try {
                CfDict().use { q ->
                    q.set(kSecClass, kSecClassKey)
                    q.set(kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
                    q.set(kSecAttrKeyClass, kSecAttrKeyClassPrivate)
                    q.setData(kSecAttrApplicationTag, tag)
                    q.set(kSecAttrSynchronizable, kCFBooleanFalse)
                    binding.appIdGroup?.let { q.setString(kSecAttrAccessGroup, it) }
                    val status = SecItemDelete(q.dict)
                    throwIfMissingKeychainEntitlement("iOS P-256 signing key deletion", status)
                    if (status != errSecSuccess && status != errSecItemNotFound) {
                        throw IosSelfOwnedSigningKeyRefusalException(
                            SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                            "iOS P-256 signing key deletion failed: status=$status",
                        )
                    }
                }
            } finally {
                tag.fill(0)
            }
        }

        /**
         * Pure fail-closed qualification of observed Apple Keychain & `SecKey` attributes (#444).
         * Shared by both creation and reopen; derives [SelfOwnedIosSigningKeySecurityV1] strictly
         * from observed attributes and refuses any missing, downgraded, or mismatched attribute
         * with [SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN].
         */
        internal fun qualifyObservedProtection(
            requested: SelfOwnedKeyProtectionV1,
            expectedTag: ByteArray,
            expectedAppIdGroup: String?,
            observed: IosObservedSigningKeyAttributes,
        ): SelfOwnedIosSigningKeySecurityV1 {
            requireSupportedProtection(requested)
            fun uncertain(detail: String): Nothing = throw IosSelfOwnedSigningKeyRefusalException(
                SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                detail,
            )

            if (observed.applicationTag == null || !observed.applicationTag.contentEquals(expectedTag)) {
                uncertain("Observed iOS signing-key application tag missing or mismatched")
            }
            if (observed.itemIsPermanent == false ||
                observed.privateKeyIsPermanent == false ||
                (observed.itemIsPermanent != true && observed.privateKeyIsPermanent != true)
            ) {
                uncertain("Observed iOS signing-key permanence attribute missing or false")
            }
            if (observed.itemSynchronizable != false) {
                uncertain("Observed iOS signing-key synchronizable attribute must be explicitly false")
            }
            if (expectedAppIdGroup != null && observed.itemAccessGroup != expectedAppIdGroup) {
                uncertain("Observed iOS signing-key access group missing or mismatched")
            }
            if (!observed.privateKeyClassIsPrivate || !observed.privateKeyTypeIsEcSecPrimeRandom || observed.privateKeySizeBits != 256) {
                uncertain("Observed iOS private signing-key class/type/size mismatch")
            }
            if (observed.privateKeyCanSign != null && !observed.privateKeyCanSign) {
                uncertain("Observed iOS private signing-key cannot sign")
            }
            if (!observed.privateKeySignAlgorithmSupported) {
                uncertain("Observed iOS private signing-key does not support ECDSA-SHA256")
            }
            if (!observed.publicKeyClassIsPublic || !observed.publicKeyTypeIsEcSecPrimeRandom || observed.publicKeySizeBits != 256) {
                uncertain("Observed iOS public signing-key class/type/size mismatch")
            }
            if (observed.publicKeyCanVerify != null && !observed.publicKeyCanVerify) {
                uncertain("Observed iOS public signing-key cannot verify")
            }
            if (!observed.publicKeyVerifyAlgorithmSupported) {
                uncertain("Observed iOS public signing-key does not support ECDSA-SHA256 verification")
            }

            // Determine observed security level strictly from observed native attributes.
            val observedSecurity: SelfOwnedIosSigningKeySecurityV1 = when {
                observed.itemTokenIsSecureEnclave && observed.privateKeyTokenIsSecureEnclave -> {
                    if (!observed.itemHasValidAccessControl) {
                        uncertain("Observed Secure Enclave key is missing valid SecAccessControl")
                    }
                    // On physical iPhones (including iOS 27.0.1), Apple forbids combining
                    // kSecAttrAccessible with kSecAttrAccessControl on Secure Enclave keys and
                    // SecItemCopyMatching either omits top-level kSecAttrAccessible (null) or
                    // returns the legacy placeholder "dk" while the authoritative hardware
                    // protection (`aku`/`akpu`) lives inside SecAccessControlRef (#893, #900).
                    // Accept top-level mismatch ONLY when SecAccessControlRef explicitly proves
                    // `aku`/`akpu` AND top-level kSecAttrAccessible is absent/matching or Apple's
                    // specific legacy "dk" placeholder; refuse all other downgraded classes.
                    val accessibleVerified = when (observed.itemAccessControlProtectsWhenUnlockedThisDeviceOnly) {
                        true -> observed.itemAccessibleMatchesWhenUnlockedThisDeviceOnly != false ||
                            observed.itemAccessibleRaw == "dk"
                        false -> false
                        null -> observed.itemAccessibleMatchesWhenUnlockedThisDeviceOnly == true
                    }
                    if (!accessibleVerified) {
                        PosDiag.warn(
                            component = "ios.signing_key",
                            event = "se_accessibility_refused",
                            fields = mapOf(
                                "itemAccessible" to observed.itemAccessibleMatchesWhenUnlockedThisDeviceOnly.toString(),
                                "itemAccessibleRaw" to (observed.itemAccessibleRaw ?: "<none>"),
                                "hasValidAc" to observed.itemHasValidAccessControl.toString(),
                                "acProtAku" to observed.itemAccessControlProtectsWhenUnlockedThisDeviceOnly.toString(),
                            ),
                        )
                        uncertain("Observed Secure Enclave key missing or downgraded kSecAttrAccessibleWhenUnlockedThisDeviceOnly")
                    }
                    if (observed.itemAccessibleMatchesWhenUnlockedThisDeviceOnly != true) {
                        PosDiag.info(
                            component = "ios.signing_key",
                            event = "se_accessibility_verified_via_ac",
                            fields = mapOf(
                                "itemAccessible" to observed.itemAccessibleMatchesWhenUnlockedThisDeviceOnly.toString(),
                                "itemAccessibleRaw" to (observed.itemAccessibleRaw ?: "<absent>"),
                                "acProtAku" to observed.itemAccessControlProtectsWhenUnlockedThisDeviceOnly.toString(),
                            ),
                        )
                    }
                    if (observed.privateKeyExportable != false) {
                        uncertain("Observed Secure Enclave private key failed non-extractability verification")
                    }
                    SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE
                }
                !observed.itemHasTokenIdAttribute && !observed.privateKeyHasTokenIdAttribute -> {
                    if (observed.itemAccessibleMatchesWhenUnlockedThisDeviceOnly != true) {
                        uncertain("Observed OS_ISOLATED key missing or downgraded kSecAttrAccessibleWhenUnlockedThisDeviceOnly")
                    }
                    // Apple iOS Data Protection Keychain synthesizes a valid SecAccessControlRef matching
                    // the item's kSecAttrAccessible protection class; refuse only malformed values.
                    if (observed.itemHasAccessControlAttribute && !observed.itemHasValidAccessControl) {
                        uncertain("Observed OS_ISOLATED key carries a malformed access-control attribute")
                    }
                    SelfOwnedIosSigningKeySecurityV1.DATA_PROTECTION_KEYCHAIN_SOFTWARE
                }
                else -> uncertain("Observed iOS signing-key token attributes are inconsistent or unsupported")
            }

            // Enforce exact requested policy with zero silent downgrade or upgrade.
            when (requested) {
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE -> if (observedSecurity != SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE) {
                    uncertain("Requested SECURE_HARDWARE but observed key is $observedSecurity")
                }
                SelfOwnedKeyProtectionV1.OS_ISOLATED -> if (observedSecurity != SelfOwnedIosSigningKeySecurityV1.DATA_PROTECTION_KEYCHAIN_SOFTWARE) {
                    uncertain("Requested OS_ISOLATED but observed key is $observedSecurity")
                }
                SelfOwnedKeyProtectionV1.STRONGBOX -> throw IosSelfOwnedSigningKeyRefusalException(
                    SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
                    "STRONGBOX is not an iOS key facility",
                )
            }
            return observedSecurity
        }

        private fun requireSupportedProtection(protection: SelfOwnedKeyProtectionV1) {
            if (protection == SelfOwnedKeyProtectionV1.STRONGBOX) {
                throw IosSelfOwnedSigningKeyRefusalException(
                    SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
                    "STRONGBOX is not an iOS key facility",
                )
            }
        }

        private fun isIosSimulatorTarget(): Boolean {
            if (!iosInstalledIdentityPhysicalDeviceTarget) return true
            val environment = NSProcessInfo.processInfo.environment
            if (environment.keys.any {
                    when (it.toString()) {
                        "SIMULATOR_DEVICE_NAME",
                        "SIMULATOR_UDID",
                        "SIMULATOR_MODEL_IDENTIFIER",
                        "SIMULATOR_ROOT",
                        "SIMULATOR_HOST_HOME",
                        "SIMULATOR_SHARED_RESOURCES_DIRECTORY",
                        -> true
                        else -> false
                    }
                }
            ) {
                return true
            }
            val path = NSBundle.mainBundle.bundlePath
            return "/CoreSimulator/" in path || "/Simulator/" in path
        }

        private fun openAndVerifyExistingInternal(
            binding: IosSelfOwnedSigningKeyBinding,
            tag: ByteArray,
            protection: SelfOwnedKeyProtectionV1,
            expectedPublicPoint: ByteArray?,
        ): IosSelfOwnedSigningKey {
            val loaded = lookupExistingPrivateKeyWithItemAttrs(binding, tag)
            return completeKeyAcquisition(
                privateKey = loaded.privateKey,
                derivePublicKey = { SecKeyCopyPublicKey(it) },
                extractPublicPoint = { extractUncompressedPoint(it) },
                expectedPublicPoint = expectedPublicPoint,
                provePossession = { priv, pub ->
                    val observed = observeAllKeyAttributes(
                        itemAttrs = loaded.itemAttrs,
                        privateKey = priv,
                        publicKey = pub,
                        probeHardwareNonExtractable = protection == SelfOwnedKeyProtectionV1.SECURE_HARDWARE,
                    )
                    // Verify attributes BEFORE live signing so downgraded/wrong-profile keys are refused cleanly.
                    val qualified = qualifyObservedProtection(
                        requested = protection,
                        expectedTag = tag,
                        expectedAppIdGroup = binding.appIdGroup,
                        observed = observed,
                    )
                    if (qualified == SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE && isIosSimulatorTarget()) {
                        throw IosSelfOwnedSigningKeyRefusalException(
                            SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
                            "Observed Secure Enclave token cannot be qualified as hardware custody on iOS Simulator",
                        )
                    }
                    loaded.observedSecurity = qualified
                    provePossession(priv, pub, tag)
                },
                releaseHandle = { CFRelease(it) },
                buildOwner = { priv, pub, point ->
                    val qualifiedSecurity = checkNotNull(loaded.observedSecurity) {
                        "Observed iOS signing-key security level was not qualified"
                    }
                    IosSelfOwnedSigningKey(binding, protection, qualifiedSecurity, priv, pub, point)
                },
            )
        }

        private class LoadedKeyItem(
            val privateKey: SecKeyRef,
            val itemAttrs: ObservedItemAttrs,
            var observedSecurity: SelfOwnedIosSigningKeySecurityV1? = null,
        )

        private data class ObservedItemAttrs(
            val applicationTag: ByteArray?,
            val isPermanent: Boolean?,
            val synchronizable: Boolean?,
            val accessibleMatchesWhenUnlockedThisDeviceOnly: Boolean?,
            val accessGroup: String?,
            val hasValidAccessControl: Boolean,
            val hasAccessControlAttribute: Boolean,
            val tokenIsSecureEnclave: Boolean,
            val hasTokenIdAttribute: Boolean,
            val accessControlProtectsWhenUnlockedThisDeviceOnly: Boolean?,
            val accessibleRaw: String?,
        )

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

        private fun probeKeyPresence(
            binding: IosSelfOwnedSigningKeyBinding,
            tag: ByteArray,
        ): KeyPresence = memScoped {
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
                throwIfMissingKeychainEntitlement("iOS P-256 signing key presence probe", status)
                when (status) {
                    errSecItemNotFound -> KeyPresence.ABSENT
                    errSecSuccess -> KeyPresence.PRESENT
                    else -> throw IosSelfOwnedSigningKeyRefusalException(
                        SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                        "iOS P-256 signing key presence probe failed: status=$status",
                    )
                }
            }
        }

        private fun createKeyPair(
            binding: IosSelfOwnedSigningKeyBinding,
            tag: ByteArray,
            protection: SelfOwnedKeyProtectionV1,
        ): SecKeyRef = memScoped {
            if (protection == SelfOwnedKeyProtectionV1.SECURE_HARDWARE && isIosSimulatorTarget()) {
                throw IosSelfOwnedSigningKeyRefusalException(
                    SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
                    "Secure Enclave hardware signing keys are unavailable on iOS Simulator",
                )
            }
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
                            throw IosSelfOwnedSigningKeyRefusalException(
                                SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
                                "Failed to create Secure Enclave access control",
                            )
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
                        val code = err.value?.let { CFErrorGetCode(it) }
                        err.value?.let { CFRelease(it) }
                        code?.let { throwIfMissingKeychainEntitlement("iOS P-256 key generation ($protection)", it.toInt()) }
                        if (protection == SelfOwnedKeyProtectionV1.SECURE_HARDWARE) {
                            // Confirm no partial/existing key exists before reporting UNSUPPORTED_PLATFORM;
                            // preserve any unknown creation result as KEY_STATE_UNCERTAIN (#444).
                            val stillAbsent = try {
                                probeKeyPresence(binding, tag) == KeyPresence.ABSENT
                            } catch (entitlement: IosKeychainEntitlementUnavailableException) {
                                throw entitlement
                            } catch (_: Throwable) {
                                false
                            }
                            if (stillAbsent) {
                                throw IosSelfOwnedSigningKeyRefusalException(
                                    SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
                                    "Secure Enclave key generation unavailable on this iOS target: status=$code",
                                )
                            }
                        }
                        throw IosSelfOwnedSigningKeyRefusalException(
                            SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                            "iOS P-256 key generation failed with uncertain state for policy=$protection: status=$code",
                        )
                    }
                    err.value?.let { CFRelease(it) }
                    created
                }
            }
        }

        private fun lookupExistingPrivateKeyWithItemAttrs(
            binding: IosSelfOwnedSigningKeyBinding,
            tag: ByteArray,
        ): LoadedKeyItem = memScoped {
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
                val out = alloc<CFTypeRefVar>()
                out.value = null
                val status = SecItemCopyMatching(q.dict, out.ptr)
                val result = out.value
                throwIfMissingKeychainEntitlement("Existing iOS P-256 signing key lookup", status)
                if (status != errSecSuccess || result == null || CFGetTypeID(result) != CFDictionaryGetTypeID()) {
                    result?.let { CFRelease(it) }
                    throw IosSelfOwnedSigningKeyRefusalException(
                        SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                        "Existing iOS P-256 signing key unavailable: status=$status",
                    )
                }
                try {
                    val map = result.reinterpret<__CFDictionary>()
                    val itemAttrs = extractItemAttrs(map)
                    val refVal = CFDictionaryGetValue(map, kSecValueRef)
                        ?: throw IosSelfOwnedSigningKeyRefusalException(
                            SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                            "Reopened iOS signing key missing kSecValueRef",
                        )
                    if (CFGetTypeID(refVal) != SecKeyGetTypeID()) {
                        throw IosSelfOwnedSigningKeyRefusalException(
                            SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                            "Reopened iOS signing key kSecValueRef is not a SecKey",
                        )
                    }
                    CFRetain(refVal)
                    val secKey: SecKeyRef = refVal.reinterpret()
                    LoadedKeyItem(privateKey = secKey, itemAttrs = itemAttrs)
                } finally {
                    CFRelease(result)
                }
            }
        }

        /**
         * Verifies that Apple's `SecAccessControlRef` description reflects
         * `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` (`aku`) or stricter `akpu`,
         * without any weaker protection class (`ak`, `ck`, `cku`, `dk`, `dku`).
         */
        internal fun isAccessControlDescriptionWhenUnlockedThisDeviceOnly(description: String): Boolean {
            if (description.isBlank()) return false
            val tokens = description.split(Regex("[^A-Za-z0-9_]+")).filter { it.isNotEmpty() }
            val weakerClasses = setOf("ak", "ck", "cku", "dk", "dku")
            if (tokens.any { it in weakerClasses }) return false
            return tokens.any {
                it == "aku" || it == "akpu" || it == "kSecAttrAccessibleWhenUnlockedThisDeviceOnly"
            }
        }

        /**
         * Classifies a raw `kSecAttrAccessible` string observed from `SecItemCopyMatching` (#893):
         * - `true`: exact `WhenUnlockedThisDeviceOnly` (`aku`) or stricter `WhenPasscodeSetThisDeviceOnly` (`akpu`).
         * - `false`: known weaker protection class (`ak`, `ck`, `cku`, `dk`, `dku`) — always refused.
         * - `null`: absent, non-string, or unrecognized non-weaker sentinel (for Secure Enclave keys,
         *   authoritative verification falls through to `SecAccessControlRef`; software `OS_ISOLATED`
         *   keys still fail closed on `null`).
         */
        internal fun classifyObservedAccessibleAttribute(
            rawString: String?,
            isExactOrStricterCfMatch: Boolean,
        ): Boolean? {
            if (isExactOrStricterCfMatch) return true
            val normalized = rawString?.trim().orEmpty()
            if (normalized.isEmpty()) return null
            val strongClasses = setOf(
                "aku",
                "akpu",
                "kSecAttrAccessibleWhenUnlockedThisDeviceOnly",
                "kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly",
            )
            if (normalized in strongClasses) return true
            val weakerClasses = setOf(
                "ak",
                "ck",
                "cku",
                "dk",
                "dku",
                "kSecAttrAccessibleWhenUnlocked",
                "kSecAttrAccessibleAfterFirstUnlock",
                "kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly",
                "kSecAttrAccessibleAlways",
                "kSecAttrAccessibleAlwaysThisDeviceOnly",
            )
            if (normalized in weakerClasses) return false
            return null
        }

        private fun extractItemAttrs(map: platform.CoreFoundation.CFDictionaryRef): ObservedItemAttrs {
            val tagVal = CFDictionaryGetValue(map, kSecAttrApplicationTag)
            val observedTag = if (tagVal != null && CFGetTypeID(tagVal) == CFDataGetTypeID()) {
                val cfData: CFDataRef = tagVal.reinterpret()
                val len = CFDataGetLength(cfData).toInt()
                if (len > 0) CFDataGetBytePtr(cfData)?.readBytes(len) else ByteArray(0)
            } else {
                null
            }
            val permVal = CFDictionaryGetValue(map, kSecAttrIsPermanent)
            val isPermanent = permVal?.let { parseCfBooleanOrNull(it) }
            val syncVal = CFDictionaryGetValue(map, kSecAttrSynchronizable)
            val synchronizable = syncVal?.let { parseCfBooleanOrNull(it) }
            val accessibleVal = CFDictionaryGetValue(map, kSecAttrAccessible)
            val (accessibleMatches, accessibleRaw) = if (accessibleVal == null) {
                null to "<absent>"
            } else if (CFGetTypeID(accessibleVal) == CFStringGetTypeID()) {
                val cfStr: CFStringRef = accessibleVal.reinterpret()
                val exactOrStricter =
                    CFStringCompare(cfStr, checkNotNull(kSecAttrAccessibleWhenUnlockedThisDeviceOnly), 0uL) == 0L ||
                        CFStringCompare(cfStr, checkNotNull(kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly), 0uL) == 0L
                val rawStr = cfStringToKotlinOrNull(accessibleVal)
                classifyObservedAccessibleAttribute(rawStr, exactOrStricter) to (rawStr?.take(64) ?: "<unreadable-cfstring>")
            } else {
                // Non-string attribute value (e.g. CFNull/CFData sentinel on physical iOS 27 Secure Enclave);
                // classify as null so Secure Enclave defers to SecAccessControlRef while software keys refuse.
                val typeId = CFGetTypeID(accessibleVal)
                null to "<non-string:typeId=$typeId>"
            }
            val groupVal = CFDictionaryGetValue(map, kSecAttrAccessGroup)
            val accessGroup = groupVal?.let { cfStringToKotlinOrNull(it) }
            val acVal = CFDictionaryGetValue(map, kSecAttrAccessControl)
            val hasAcAttr = acVal != null
            val hasValidAc = acVal != null && CFGetTypeID(acVal) == SecAccessControlGetTypeID()
            val acProtectsWhenUnlockedThisDeviceOnly: Boolean? = if (hasValidAc && acVal != null) {
                val cfDesc = CFCopyDescription(acVal)
                if (cfDesc != null) {
                    try {
                        cfStringToKotlinOrNull(cfDesc)?.let {
                            isAccessControlDescriptionWhenUnlockedThisDeviceOnly(it)
                        }
                    } finally {
                        CFRelease(cfDesc)
                    }
                } else {
                    null
                }
            } else {
                null
            }
            val tokenVal = CFDictionaryGetValue(map, kSecAttrTokenID)
            val hasTokenAttr = tokenVal != null
            val tokenIsSecureEnclave = tokenVal != null &&
                CFGetTypeID(tokenVal) == CFStringGetTypeID() &&
                CFStringCompare(tokenVal.reinterpret(), checkNotNull(kSecAttrTokenIDSecureEnclave), 0uL) == 0L
            return ObservedItemAttrs(
                applicationTag = observedTag,
                isPermanent = isPermanent,
                synchronizable = synchronizable,
                accessibleMatchesWhenUnlockedThisDeviceOnly = accessibleMatches,
                accessGroup = accessGroup,
                hasValidAccessControl = hasValidAc,
                hasAccessControlAttribute = hasAcAttr,
                tokenIsSecureEnclave = tokenIsSecureEnclave,
                hasTokenIdAttribute = hasTokenAttr,
                accessControlProtectsWhenUnlockedThisDeviceOnly = acProtectsWhenUnlockedThisDeviceOnly,
                accessibleRaw = accessibleRaw,
            )
        }

        private fun observeAllKeyAttributes(
            itemAttrs: ObservedItemAttrs,
            privateKey: SecKeyRef,
            publicKey: SecKeyRef,
            probeHardwareNonExtractable: Boolean,
        ): IosObservedSigningKeyAttributes {
            val privDict = SecKeyCopyAttributes(privateKey)
                ?: throw IosSelfOwnedSigningKeyRefusalException(
                    SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                    "iOS private signing-key SecKeyCopyAttributes unavailable",
                )
            val privClassOk: Boolean
            val privTypeOk: Boolean
            val privSizeBits: Int?
            val privPermanent: Boolean?
            val privCanSign: Boolean?
            val privHasToken: Boolean
            val privTokenIsSe: Boolean
            try {
                privClassOk = matchesKeychainClassOrType(
                    CFDictionaryGetValue(privDict, kSecAttrKeyClass),
                    checkNotNull(kSecAttrKeyClassPrivate),
                )
                privTypeOk = matchesKeychainClassOrType(
                    CFDictionaryGetValue(privDict, kSecAttrKeyType),
                    checkNotNull(kSecAttrKeyTypeECSECPrimeRandom),
                )
                privSizeBits = CFDictionaryGetValue(privDict, kSecAttrKeySizeInBits)?.let { cfIntOrNull(it) }
                privPermanent = CFDictionaryGetValue(privDict, kSecAttrIsPermanent)?.let { parseCfBooleanOrNull(it) }
                privCanSign = CFDictionaryGetValue(privDict, kSecAttrCanSign)?.let { parseCfBooleanOrNull(it) }
                val privTokenVal = CFDictionaryGetValue(privDict, kSecAttrTokenID)
                privHasToken = privTokenVal != null
                privTokenIsSe = privTokenVal != null &&
                    CFGetTypeID(privTokenVal) == CFStringGetTypeID() &&
                    CFStringCompare(privTokenVal.reinterpret(), checkNotNull(kSecAttrTokenIDSecureEnclave), 0uL) == 0L
            } finally {
                CFRelease(privDict)
            }

            val signSupported = SecKeyIsAlgorithmSupported(
                privateKey,
                kSecKeyOperationTypeSign,
                kSecKeyAlgorithmECDSASignatureMessageX962SHA256,
            )

            // Only probe SecKeyCopyExternalRepresentation for SECURE_HARDWARE where Secure Enclave
            // must refuse export; never export software private key bytes into process memory (#444).
            val privateKeyExportable: Boolean? = if (probeHardwareNonExtractable) {
                memScoped {
                    val err = alloc<CFErrorRefVar>()
                    err.value = null
                    val exported = SecKeyCopyExternalRepresentation(privateKey, err.ptr)
                    err.value?.let { CFRelease(it) }
                    if (exported != null) {
                        CFRelease(exported)
                        true
                    } else {
                        false
                    }
                }
            } else {
                null
            }

            val pubDict = SecKeyCopyAttributes(publicKey)
                ?: throw IosSelfOwnedSigningKeyRefusalException(
                    SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                    "iOS public signing-key SecKeyCopyAttributes unavailable",
                )
            val pubClassOk: Boolean
            val pubTypeOk: Boolean
            val pubSizeBits: Int?
            val pubCanVerify: Boolean?
            try {
                pubClassOk = matchesKeychainClassOrType(
                    CFDictionaryGetValue(pubDict, kSecAttrKeyClass),
                    checkNotNull(kSecAttrKeyClassPublic),
                )
                pubTypeOk = matchesKeychainClassOrType(
                    CFDictionaryGetValue(pubDict, kSecAttrKeyType),
                    checkNotNull(kSecAttrKeyTypeECSECPrimeRandom),
                )
                pubSizeBits = CFDictionaryGetValue(pubDict, kSecAttrKeySizeInBits)?.let { cfIntOrNull(it) }
                pubCanVerify = CFDictionaryGetValue(pubDict, kSecAttrCanVerify)?.let { parseCfBooleanOrNull(it) }
            } finally {
                CFRelease(pubDict)
            }

            val verifySupported = SecKeyIsAlgorithmSupported(
                publicKey,
                kSecKeyOperationTypeVerify,
                kSecKeyAlgorithmECDSASignatureMessageX962SHA256,
            )

            return IosObservedSigningKeyAttributes(
                applicationTag = itemAttrs.applicationTag,
                itemIsPermanent = itemAttrs.isPermanent,
                itemSynchronizable = itemAttrs.synchronizable,
                itemAccessibleMatchesWhenUnlockedThisDeviceOnly = itemAttrs.accessibleMatchesWhenUnlockedThisDeviceOnly,
                itemAccessGroup = itemAttrs.accessGroup,
                itemHasValidAccessControl = itemAttrs.hasValidAccessControl,
                itemHasAccessControlAttribute = itemAttrs.hasAccessControlAttribute,
                itemTokenIsSecureEnclave = itemAttrs.tokenIsSecureEnclave,
                itemHasTokenIdAttribute = itemAttrs.hasTokenIdAttribute,
                privateKeyClassIsPrivate = privClassOk,
                privateKeyTypeIsEcSecPrimeRandom = privTypeOk,
                privateKeySizeBits = privSizeBits,
                privateKeyIsPermanent = privPermanent,
                privateKeyCanSign = privCanSign,
                privateKeyTokenIsSecureEnclave = privTokenIsSe,
                privateKeyHasTokenIdAttribute = privHasToken,
                privateKeySignAlgorithmSupported = signSupported,
                privateKeyExportable = privateKeyExportable,
                publicKeyClassIsPublic = pubClassOk,
                publicKeyTypeIsEcSecPrimeRandom = pubTypeOk,
                publicKeySizeBits = pubSizeBits,
                publicKeyCanVerify = pubCanVerify,
                publicKeyVerifyAlgorithmSupported = verifySupported,
                itemAccessControlProtectsWhenUnlockedThisDeviceOnly = itemAttrs.accessControlProtectsWhenUnlockedThisDeviceOnly,
                itemAccessibleRaw = itemAttrs.accessibleRaw,
            )
        }

        private fun parseCfBooleanOrNull(value: CFTypeRef): Boolean? {
            val typeId = CFGetTypeID(value)
            if (typeId == CFBooleanGetTypeID()) return CFBooleanGetValue(value.reinterpret())
            if (typeId == CFNumberGetTypeID()) {
                val n = cfIntOrNull(value) ?: return null
                return when (n) {
                    0 -> false
                    1 -> true
                    else -> null
                }
            }
            return null
        }

        private fun cfIntOrNull(value: CFTypeRef): Int? {
            if (CFGetTypeID(value) != CFNumberGetTypeID()) return null
            return memScoped {
                val number = alloc<IntVar>()
                if (CFNumberGetValue(value.reinterpret(), kCFNumberSInt32Type, number.ptr)) number.value else null
            }
        }

        private fun cfStringToKotlinOrNull(value: CFTypeRef): String? {
            if (CFGetTypeID(value) != CFStringGetTypeID()) return null
            val cfStr: CFStringRef = value.reinterpret()
            val len = CFStringGetLength(cfStr).toInt()
            if (len < 0 || len > 512) return null
            val buf = ByteArray(len * 4 + 1)
            val ok = buf.usePinned { pinned ->
                CFStringGetCString(cfStr, pinned.addressOf(0), buf.size.toLong(), kCFStringEncodingUTF8)
            }
            if (!ok) return null
            val end = buf.indexOf(0.toByte())
            return if (end >= 0) buf.decodeToString(0, end) else null
        }

        private fun matchesKeychainClassOrType(value: CFTypeRef?, expected: CFStringRef): Boolean {
            if (value == null) return false
            val typeId = CFGetTypeID(value)
            if (typeId == CFStringGetTypeID()) {
                return CFStringCompare(value.reinterpret(), expected, 0uL) == 0L
            }
            if (typeId == CFNumberGetTypeID()) {
                val observedInt = cfIntOrNull(value) ?: return false
                val expectedInt = CFStringGetIntValue(expected)
                return observedInt == expectedInt
            }
            return false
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

        /**
         * Verifies a 64-byte canonical low-S IEEE P1363 ECDSA-SHA256 P-256 signature over a
         * domain-separated payload framed identically to [signDomainSeparated].
         */
        internal fun verifyDomainSeparatedLowSP1363(
            publicPoint65: ByteArray,
            domain: String,
            payload: ByteArray,
            signatureP1363: ByteArray,
        ): Boolean {
            if (payload.isEmpty()) return false
            val framed = frameDomainPayload(domain, payload)
            return try {
                verifyP256LowSP1363(publicPoint65, framed, signatureP1363)
            } finally {
                framed.fill(0)
            }
        }

        /**
         * Verifies a 64-byte canonical low-S IEEE P1363 ECDSA-SHA256 P-256 signature against a
         * 65-byte uncompressed X9.63 P-256 public key point (`0x04 || X || Y`) using Apple Security.
         */
        internal fun verifyP256LowSP1363(
            publicPoint65: ByteArray,
            message: ByteArray,
            signatureP1363: ByteArray,
        ): Boolean {
            if (publicPoint65.size != 65 || publicPoint65[0] != 0x04.toByte() || message.isEmpty()) return false
            if (!IosP256LowS.isCanonicalLowSP1363(signatureP1363)) return false
            val der = try {
                IosP256LowS.p1363ToDer(signatureP1363)
            } catch (_: IllegalArgumentException) {
                return false
            }
            return try {
                memScoped {
                    val cfPoint = publicPoint65.usePinned { pinned ->
                        CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), publicPoint65.size.toLong())
                    } ?: return@memScoped false
                    try {
                        CfDict().use { attrs ->
                            attrs.set(kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
                            attrs.set(kSecAttrKeyClass, kSecAttrKeyClassPublic)
                            attrs.setInt32(kSecAttrKeySizeInBits, 256)
                            val err = alloc<CFErrorRefVar>()
                            err.value = null
                            val pubKey = SecKeyCreateWithData(cfPoint, attrs.dict, err.ptr)
                            if (pubKey == null) {
                                err.value?.let { CFRelease(it) }
                                return@memScoped false
                            }
                            try {
                                verifyRaw(pubKey, message, der)
                            } finally {
                                CFRelease(pubKey)
                            }
                        }
                    } finally {
                        CFRelease(cfPoint)
                    }
                }
            } finally {
                der.fill(0)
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
