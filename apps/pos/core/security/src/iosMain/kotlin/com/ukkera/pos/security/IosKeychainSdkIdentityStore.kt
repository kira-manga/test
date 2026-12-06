package com.ukkera.pos.security

import cnames.structs.__CFDictionary
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import kotlinx.cinterop.ExperimentalForeignApi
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
import platform.Security.errSecItemNotFound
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
 * Genuine iPhone/iPad Data Protection Keychain custody for official P2pKit SDK identity records
 * and verified target-profile association (E3-012 / #232 & E3-029 / #249).
 *
 * Binds stored SDK identity blobs strictly to `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`,
 * `kSecAttrSynchronizable = false`, and the app's explicit `appIdGroup` (when on physical device),
 * and compares live P2pKit factory readback against the verified [SelfOwnedIosInstalledTargetBindingV1]
 * before admitting networking.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosKeychainSdkIdentityStore(
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val allocationId: DomainId,
    private val appIdGroup: String?,
) {
    private val service: String = "$SERVICE_PREFIX.${composition.directoryLabel}"
    private val account: String = "sdk-identity-${allocationId.value}"

    /** Reads the protected SDK identity blob from the Data Protection Keychain, or null if absent. */
    public fun readExistingIdentityBlob(): ByteArray? = memScoped {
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
            if (status == errSecItemNotFound) return@memScoped null
            throwIfMissingKeychainEntitlement("iOS Keychain SDK identity read", status)
            check(status == errSecSuccess && result != null && CFGetTypeID(result) == CFDictionaryGetTypeID()) {
                "iOS Keychain SDK identity read failed: status=$status"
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
                ) { "iOS SDK identity Keychain accessibility downgraded" }
                val sync = CFDictionaryGetValue(map, kSecAttrSynchronizable)
                if (sync != null) {
                    check(isCfFalseKeychainAttr(sync)) {
                        "iOS SDK identity must not be synchronizable"
                    }
                }
                val data = CFDictionaryGetValue(map, kSecValueData)
                check(data != null && CFGetTypeID(data) == CFDataGetTypeID()) {
                    "iOS SDK identity Keychain item missing data"
                }
                val cfData: CFDataRef = data.reinterpret()
                val len = CFDataGetLength(cfData).toInt()
                check(len in 1..MAX_IDENTITY_BYTES) { "Invalid iOS SDK identity length: $len" }
                checkNotNull(CFDataGetBytePtr(cfData)).readBytes(len)
            } finally {
                CFRelease(result)
            }
        } finally {
            CFRelease(dict)
            owned.asReversed().forEach { CFRelease(it) }
        }
    }

    /** Inserts one new protected SDK identity blob exclusively; never overwrites an existing identity. */
    public fun createIdentityBlobExclusive(identityBytes: ByteArray) {
        require(identityBytes.size in 1..MAX_IDENTITY_BYTES)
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
            val cfData = identityBytes.usePinned { pinned ->
                checkNotNull(CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), identityBytes.size.toLong()))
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
            throwIfMissingKeychainEntitlement("iOS Keychain SDK identity creation", status)
            check(status == errSecSuccess) { "iOS Keychain SDK identity creation failed: status=$status" }
        } finally {
            CFRelease(dict)
            owned.asReversed().forEach { CFRelease(it) }
        }
    }

    /**
     * Produces the verified native/SDK target association carrying the approved iOS active-app
     * profile through P2pKit identity binding (E3-012 / #232).
     */
    public fun associateVerifiedTarget(
        installedTarget: SelfOwnedIosInstalledTargetBindingV1,
        appId: AppId,
        exactDeviceName: String,
    ): SelfOwnedNativeSdkTargetAssociationV1 {
        val blob = checkNotNull(readExistingIdentityBlob()) {
            "Cannot associate iOS SDK target before protected SDK identity exists in Keychain"
        }
        val digest = try {
            sha256(blob).value
        } finally {
            blob.fill(0)
        }
        return SelfOwnedNativeSdkTargetAssociationV1(
            installedTarget = installedTarget,
            composition = composition,
            allocationId = allocationId,
            appId = appId,
            exactDeviceName = exactDeviceName,
            sdkIdentityDigestSha256 = digest,
        )
    }

    override fun toString(): String = "IosKeychainSdkIdentityStore([REDACTED])"

    private companion object {
        const val SERVICE_PREFIX = "com.ukkera.pos.ios.sdk-identity.v1"
        const val MAX_IDENTITY_BYTES = 16_384
    }
}
