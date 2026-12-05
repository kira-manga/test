package com.ukkera.pos.security

import cnames.structs.__CFDictionary
import com.ukkera.pos.types.DomainId
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.HMAC
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.providers.cryptokit.CryptoKit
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
import platform.CoreFoundation.CFNumberGetTypeID
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.kCFNumberSInt32Type
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataGetTypeID
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetTypeID
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFGetTypeID
import platform.CoreFoundation.CFMutableDictionaryRef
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
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessGroup
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnAttributes
import platform.Security.kSecReturnData
import platform.Security.kSecUseAuthenticationUI
import platform.Security.kSecUseAuthenticationUIFail
import platform.Security.kSecValueData

/**
 * Genuine iPhone/iPad Data Protection Keychain symmetric custody for AES-256-GCM storage keys
 * and device-protected password peppers (E3-029 / #249).
 *
 * Key bytes live exclusively in the iOS Data Protection Keychain with
 * `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` and `kSecAttrSynchronizable = false`
 * (never backed up or synced via iCloud, never written to adjacent files).
 * Sealing/unsealing uses Apple CryptoKit AES-256-GCM with explicit AAD and fresh 12-byte
 * `SecRandomCopyBytes` nonces.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosSelfOwnedStorageKey private constructor(
    public val keyId: DomainId,
    private val service: String,
    private val account: String,
    private val appIdGroup: String?,
) : AutoCloseable {
    private var closed: Boolean = false

    /** Seals [plaintext] under this Keychain-resident AES-256-GCM key with explicit [aad]. */
    public fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray {
        check(!closed) { "iOS storage key is closed" }
        require(plaintext.isNotEmpty() && plaintext.size <= SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        val rawKey = loadKeyBytes(service, account, appIdGroup)
        return try {
            val cipher = CryptographyProvider.CryptoKit.get(AES.GCM)
                .keyDecoder()
                .decodeFromByteArrayBlocking(AES.Key.Format.RAW, rawKey)
                .cipher()
            // CryptoKit AES.GCM.encryptWithIv / encrypt prepends a fresh 12-byte IV + ciphertext + 16-byte tag.
            cipher.encryptBlocking(plaintext, associatedData = aad)
        } finally {
            rawKey.fill(0)
        }
    }

    /** Opens and authenticates [envelope] under this Keychain-resident AES-256-GCM key with [aad]. */
    public fun open(envelope: ByteArray, aad: ByteArray): ByteArray {
        check(!closed) { "iOS storage key is closed" }
        require(envelope.size > 28 && envelope.size <= SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES + 64)
        val rawKey = loadKeyBytes(service, account, appIdGroup)
        return try {
            val cipher = CryptographyProvider.CryptoKit.get(AES.GCM)
                .keyDecoder()
                .decodeFromByteArrayBlocking(AES.Key.Format.RAW, rawKey)
                .cipher()
            cipher.decryptBlocking(envelope, associatedData = aad)
        } finally {
            rawKey.fill(0)
        }
    }

    /** Exposes a bounded [DeviceProtectedPepper] adapter over this Keychain-resident secret. */
    public fun asDeviceProtectedPepper(
        expectedReference: ProtectedPepperReference = ProtectedPepperReference(keyId),
    ): DeviceProtectedPepper = object : DeviceProtectedPepper {
        override val protectionStatus: KeyProtectionStatus = KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT

        override suspend fun hmacSha256(
            reference: ProtectedPepperReference,
            message: ByteArray,
        ): PepperMacResult {
            if (closed || reference != expectedReference) {
                return PepperMacResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
            }
            val rawKey = try {
                loadKeyBytes(service, account, appIdGroup)
            } catch (_: Throwable) {
                return PepperMacResult.Unavailable(ProtectedKeyFailure.KEY_UNAVAILABLE)
            }
            return try {
                val tag = CryptographyProvider.CryptoKit.get(HMAC)
                    .keyDecoder(SHA256)
                    .decodeFromByteArrayBlocking(HMAC.Key.Format.RAW, rawKey)
                    .signatureGenerator()
                    .generateSignatureBlocking(message)
                try {
                    PepperMacResult.Authenticated(tag)
                } finally {
                    tag.fill(0)
                }
            } catch (_: Throwable) {
                PepperMacResult.Unavailable(ProtectedKeyFailure.PROVIDER_FAILURE)
            } finally {
                rawKey.fill(0)
            }
        }
    }

    override fun close() {
        closed = true
    }

    override fun toString(): String = "IosSelfOwnedStorageKey([REDACTED])"

    public companion object {
        private const val SERVICE_PREFIX = "com.ukkera.pos.ios.self-owned.storage-key.v1"
        private const val KEY_BYTES = 32

        /** Creates one new 256-bit Keychain-only secret; fails closed if the account already exists. */
        public fun createNew(
            composition: SelfOwnedIosCompositionNamespaceV1,
            purpose: String,
            keyId: DomainId,
            appIdGroup: String?,
        ): IosSelfOwnedStorageKey {
            val (service, account) = coordinates(composition, purpose, keyId)
            val secret = ByteArray(KEY_BYTES)
            IosLocalAuthenticationEntropy.fill(secret)
            try {
                storeKeyBytesExclusive(service, account, appIdGroup, secret)
            } finally {
                secret.fill(0)
            }
            // Verify immediate Keychain readback & attribute fidelity.
            val checkBytes = loadKeyBytes(service, account, appIdGroup)
            checkBytes.fill(0)
            return IosSelfOwnedStorageKey(keyId, service, account, appIdGroup)
        }

        /** Reopens an existing Keychain-only secret without ever creating or repairing it. */
        public fun reopenExistingOnly(
            composition: SelfOwnedIosCompositionNamespaceV1,
            purpose: String,
            keyId: DomainId,
            appIdGroup: String?,
        ): IosSelfOwnedStorageKey {
            val (service, account) = coordinates(composition, purpose, keyId)
            val checkBytes = loadKeyBytes(service, account, appIdGroup)
            checkBytes.fill(0)
            return IosSelfOwnedStorageKey(keyId, service, account, appIdGroup)
        }

        private fun coordinates(
            composition: SelfOwnedIosCompositionNamespaceV1,
            purpose: String,
            keyId: DomainId,
        ): Pair<String, String> {
            require(purpose.length in 1..48 && purpose.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) {
                "Invalid iOS storage key purpose"
            }
            return "$SERVICE_PREFIX.${composition.directoryLabel}.$purpose" to keyId.value
        }

        private fun storeKeyBytesExclusive(
            service: String,
            account: String,
            appIdGroup: String?,
            secret: ByteArray,
        ) {
            val owned = mutableListOf<CFTypeRef>()
            val dict: CFMutableDictionaryRef = checkNotNull(
                CFDictionaryCreateMutable(
                    kCFAllocatorDefault,
                    0,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                ),
            )
            try {
                fun setStr(k: CFStringRef?, v: String) = memScoped {
                    val cf = checkNotNull(CFStringCreateWithCString(kCFAllocatorDefault, v.cstr.ptr, kCFStringEncodingUTF8))
                    owned += cf
                    CFDictionarySetValue(dict, checkNotNull(k), cf)
                }
                val cfData = secret.usePinned { pinned ->
                    checkNotNull(CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), secret.size.toLong()))
                }
                owned += cfData
                CFDictionarySetValue(dict, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
                setStr(kSecAttrService, service)
                setStr(kSecAttrAccount, account)
                appIdGroup?.let { setStr(kSecAttrAccessGroup, it) }
                CFDictionarySetValue(dict, checkNotNull(kSecAttrAccessible), checkNotNull(kSecAttrAccessibleWhenUnlockedThisDeviceOnly))
                CFDictionarySetValue(dict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
                CFDictionarySetValue(dict, checkNotNull(kSecValueData), cfData)
                val status = SecItemAdd(dict, null)
                check(status == errSecSuccess) { "iOS Keychain storage key creation failed: status=$status" }
            } finally {
                CFRelease(dict)
                owned.asReversed().forEach { CFRelease(it) }
            }
        }

        private fun loadKeyBytes(
            service: String,
            account: String,
            appIdGroup: String?,
        ): ByteArray = memScoped {
            val owned = mutableListOf<CFTypeRef>()
            val dict: CFMutableDictionaryRef = checkNotNull(
                CFDictionaryCreateMutable(
                    kCFAllocatorDefault,
                    0,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                ),
            )
            try {
                fun setStr(k: CFStringRef?, v: String) {
                    val cf = checkNotNull(CFStringCreateWithCString(kCFAllocatorDefault, v.cstr.ptr, kCFStringEncodingUTF8))
                    owned += cf
                    CFDictionarySetValue(dict, checkNotNull(k), cf)
                }
                CFDictionarySetValue(dict, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
                setStr(kSecAttrService, service)
                setStr(kSecAttrAccount, account)
                appIdGroup?.let { setStr(kSecAttrAccessGroup, it) }
                CFDictionarySetValue(dict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
                CFDictionarySetValue(dict, checkNotNull(kSecUseAuthenticationUI), checkNotNull(kSecUseAuthenticationUIFail))
                CFDictionarySetValue(dict, checkNotNull(kSecMatchLimit), checkNotNull(kSecMatchLimitOne))
                CFDictionarySetValue(dict, checkNotNull(kSecReturnAttributes), checkNotNull(kCFBooleanTrue))
                CFDictionarySetValue(dict, checkNotNull(kSecReturnData), checkNotNull(kCFBooleanTrue))

                val out = alloc<CFTypeRefVar>()
                out.value = null
                val status = SecItemCopyMatching(dict, out.ptr)
                val result = out.value
                check(status == errSecSuccess && result != null && CFGetTypeID(result) == CFDictionaryGetTypeID()) {
                    "iOS Keychain storage key unavailable: status=$status"
                }
                try {
                    val map = result.reinterpret<__CFDictionary>()
                    val accessible = CFDictionaryGetValue(map, kSecAttrAccessible)
                    check(
                        accessible != null &&
                            CFGetTypeID(accessible) == CFStringGetTypeID() &&
                            CFStringCompare(
                                accessible.reinterpret(),
                                checkNotNull(kSecAttrAccessibleWhenUnlockedThisDeviceOnly),
                                0uL,
                            ) == 0L,
                    ) { "iOS storage key accessibility class downgraded" }
                    val sync = CFDictionaryGetValue(map, kSecAttrSynchronizable)
                    if (sync != null) {
                        check(isCfFalseKeychainAttr(sync)) {
                            "iOS storage key must not be synchronizable"
                        }
                    }
                    val data = CFDictionaryGetValue(map, kSecValueData)
                    check(data != null && CFGetTypeID(data) == CFDataGetTypeID()) {
                        "iOS storage key missing data"
                    }
                    val cfData: CFDataRef = data.reinterpret()
                    val len = CFDataGetLength(cfData).toInt()
                    check(len == KEY_BYTES) { "Invalid iOS storage key length: $len" }
                    checkNotNull(CFDataGetBytePtr(cfData)).readBytes(len)
                } finally {
                    CFRelease(result)
                }
            } finally {
                CFRelease(dict)
                owned.asReversed().forEach { CFRelease(it) }
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun isCfFalseKeychainAttr(value: CFTypeRef): Boolean {
    val typeId = CFGetTypeID(value)
    if (typeId == CFBooleanGetTypeID()) return !CFBooleanGetValue(value.reinterpret())
    if (typeId == CFNumberGetTypeID()) {
        return memScoped {
            val number = alloc<IntVar>()
            CFNumberGetValue(value.reinterpret(), kCFNumberSInt32Type, number.ptr) && number.value == 0
        }
    }
    return false
}
