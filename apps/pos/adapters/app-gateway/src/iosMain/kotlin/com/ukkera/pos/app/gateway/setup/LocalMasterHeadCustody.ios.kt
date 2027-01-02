package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataGetTypeID
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFGetTypeID
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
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
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecItemNotFound
import platform.Security.errSecMissingEntitlement
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecUseAuthenticationUI
import platform.Security.kSecUseAuthenticationUIFail
import platform.Security.kSecValueData

@OptIn(ExperimentalForeignApi::class)
internal actual fun generateRandomInternalSecret(length: Int): CharArray {
    val n = length.coerceAtLeast(24)
    val bytes = ByteArray(n)
    bytes.usePinned { pinned ->
        val status = SecRandomCopyBytes(kSecRandomDefault, n.convert(), pinned.addressOf(0))
        check(status == errSecSuccess) { "SecRandomCopyBytes failed ($status)" }
    }
    return LocalMasterHeadCustodyCodec.generateSecretFromRandomBytes(bytes)
}

/**
 * iOS Keychain-backed Master head custody (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`).
 * Uses atomic `SecItemUpdate` (falling back to `SecItemAdd` only on `errSecItemNotFound`) so
 * an existing custody item is never deleted before its replacement is durably written.
 * Falls back to in-memory cache ONLY on `errSecMissingEntitlement` (unsigned simulator tests).
 */
@OptIn(ExperimentalForeignApi::class)
public class IosKeychainMasterHeadCustody(
    private val accountKey: String,
) : LocalMasterHeadCustody {
    private val lock = LocalSetupMonitor()
    private val fallback = InMemoryLocalMasterHeadCustody()

    override fun hasHeadCustody(): Boolean = withSetupLock(lock) {
        if (fallback.hasHeadCustody()) return@withSetupLock true
        val payload = readPayloadLocked() ?: return@withSetupLock false
        try {
            true
        } finally {
            payload.clear()
        }
    }

    override fun saveHeadCustody(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        withSetupLock(lock) {
            val rawBytes = LocalMasterHeadCustodyCodec.encodeRawUtf8SecretPayload(
                headLogin = headLogin,
                headSecret = headSecret,
                profile = profile,
                formatHeader = LocalMasterHeadCustodyCodec.FORMAT_V1,
            )
            try {
                upsertKeychainItem(rawBytes)
                fallback.saveHeadCustody(headLogin, headSecret, profile)
            } finally {
                rawBytes.fill(0)
            }
        }
    }

    override fun readHeadLogin(): String? = withSetupLock(lock) {
        fallback.readHeadLogin() ?: readPayloadLocked()?.let { p ->
            try {
                p.headLogin
            } finally {
                p.clear()
            }
        }
    }

    override fun readHeadSecretCopy(): CharArray? = withSetupLock(lock) {
        fallback.readHeadSecretCopy() ?: readPayloadLocked()?.secret
    }

    override fun readBranchProfile(): LocalMasterQuickBranchProfile? = withSetupLock(lock) {
        fallback.readBranchProfile() ?: readPayloadLocked()?.let { p ->
            try {
                p.profile
            } finally {
                p.clear()
            }
        }
    }

    override fun updateBranchProfile(
        transform: (LocalMasterQuickBranchProfile) -> LocalMasterQuickBranchProfile,
    ): LocalMasterQuickBranchProfile? = withSetupLock(lock) {
        val login = fallback.readHeadLogin()
        val currentProfile = fallback.readBranchProfile()
        val fallbackSecret = fallback.readHeadSecretCopy()
        if (login != null && currentProfile != null && fallbackSecret != null) {
            try {
                val updated = transform(currentProfile)
                val rawBytes = LocalMasterHeadCustodyCodec.encodeRawUtf8SecretPayload(
                    headLogin = login,
                    headSecret = fallbackSecret,
                    profile = updated,
                    formatHeader = LocalMasterHeadCustodyCodec.FORMAT_V1,
                )
                try {
                    upsertKeychainItem(rawBytes)
                    fallback.saveHeadCustody(login, fallbackSecret, updated)
                } finally {
                    rawBytes.fill(0)
                }
                return@withSetupLock updated
            } finally {
                fallbackSecret.fill('\u0000')
            }
        }
        fallbackSecret?.fill('\u0000')
        val payload = readPayloadLocked() ?: return@withSetupLock null
        try {
            val updated = transform(payload.profile)
            val rawBytes = LocalMasterHeadCustodyCodec.encodeRawUtf8SecretPayload(
                headLogin = payload.headLogin,
                headSecret = payload.secret,
                profile = updated,
                formatHeader = LocalMasterHeadCustodyCodec.FORMAT_V1,
            )
            try {
                upsertKeychainItem(rawBytes)
                fallback.saveHeadCustody(payload.headLogin, payload.secret, updated)
            } finally {
                rawBytes.fill(0)
            }
            updated
        } finally {
            payload.clear()
        }
    }

    override fun clear() {
        withSetupLock(lock) {
            fallback.clear()
            deleteKeychainItem()
        }
    }

    private fun readPayloadLocked(): LocalMasterHeadCustodyPayload? {
        val rawBytes = readKeychainItemBytes() ?: return null
        return try {
            val payload = LocalMasterHeadCustodyCodec.decodeRawUtf8SecretPayload(
                bytes = rawBytes,
                expectedHeader = LocalMasterHeadCustodyCodec.FORMAT_V1,
            ) ?: return null
            fallback.saveHeadCustody(payload.headLogin, payload.secret, payload.profile)
            payload
        } catch (_: Exception) {
            null
        } finally {
            rawBytes.fill(0)
        }
    }

    /**
     * Atomically updates an existing Keychain entry via `SecItemUpdate` (never deleting the prior
     * item first), falling back to `SecItemAdd` only when `errSecItemNotFound`. If Keychain
     * entitlements are absent (`errSecMissingEntitlement` in unsigned simulator tests), logs a
     * warning and allows caller to retain the in-memory fallback.
     */
    private fun upsertKeychainItem(rawBytes: ByteArray) {
        if (rawBytes.isEmpty()) {
            throw IllegalStateException("Keychain head custody payload is empty")
        }
        val queryOwned = mutableListOf<CFTypeRef>()
        val updateOwned = mutableListOf<CFTypeRef>()
        val queryDict: CFMutableDictionaryRef = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: throw IllegalStateException("Keychain query dictionary allocation failed")
        val updateDict: CFMutableDictionaryRef = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: run {
            CFRelease(queryDict)
            throw IllegalStateException("Keychain update dictionary allocation failed")
        }
        var addedNew = false
        val finalStatus = try {
            fun setStr(dict: CFMutableDictionaryRef, owned: MutableList<CFTypeRef>, k: CFStringRef?, v: String) = memScoped {
                val cf = CFStringCreateWithCString(kCFAllocatorDefault, v.cstr.ptr, kCFStringEncodingUTF8)
                    ?: throw IllegalStateException("Keychain CFString allocation failed")
                owned += cf
                CFDictionarySetValue(dict, checkNotNull(k), cf)
            }
            val cfData = rawBytes.usePinned { pinned ->
                CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), rawBytes.size.toLong())
            } ?: throw IllegalStateException("Keychain CFData allocation failed")
            updateOwned += cfData

            CFDictionarySetValue(queryDict, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
            setStr(queryDict, queryOwned, kSecAttrService, SERVICE_NAME)
            setStr(queryDict, queryOwned, kSecAttrAccount, accountKey)
            CFDictionarySetValue(queryDict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))

            CFDictionarySetValue(updateDict, checkNotNull(kSecAttrAccessible), checkNotNull(kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly))
            CFDictionarySetValue(updateDict, checkNotNull(kSecValueData), cfData)

            val updateStatus = SecItemUpdate(queryDict, updateDict)
            if (updateStatus == errSecItemNotFound) {
                CFDictionarySetValue(queryDict, checkNotNull(kSecAttrAccessible), checkNotNull(kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly))
                CFDictionarySetValue(queryDict, checkNotNull(kSecValueData), cfData)
                addedNew = true
                SecItemAdd(queryDict, null)
            } else {
                updateStatus
            }
        } finally {
            CFRelease(updateDict)
            CFRelease(queryDict)
            updateOwned.asReversed().forEach { CFRelease(it) }
            queryOwned.asReversed().forEach { CFRelease(it) }
        }

        if (finalStatus == errSecMissingEntitlement) {
            PosDiag.warn(
                component = "ios.head_custody",
                event = "keychain_missing_entitlement_memory_fallback",
                fields = mapOf("status" to finalStatus.toString()),
            )
            return
        }
        if (finalStatus != errSecSuccess) {
            PosDiag.warn(
                component = "ios.head_custody",
                event = if (addedNew) "keychain_sec_item_add_failed" else "keychain_sec_item_update_failed",
                fields = mapOf("status" to finalStatus.toString()),
            )
            throw IllegalStateException("Keychain upsert failed (status=$finalStatus)")
        }
        val readback = readKeychainItemBytes()
        val verified = try {
            readback != null && readback.contentEquals(rawBytes)
        } finally {
            readback?.fill(0)
        }
        if (!verified) {
            if (addedNew) {
                deleteKeychainItem()
            }
            PosDiag.warn(
                component = "ios.head_custody",
                event = "keychain_readback_verification_failed",
            )
            throw IllegalStateException("Keychain readback verification failed")
        }
    }

    private fun readKeychainItemBytes(): ByteArray? = memScoped {
        val owned = mutableListOf<CFTypeRef>()
        val dict: CFMutableDictionaryRef = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: return null
        val resultVar = alloc<CFTypeRefVar>()
        resultVar.value = null
        try {
            fun setStr(k: CFStringRef?, v: String) {
                val cf = CFStringCreateWithCString(kCFAllocatorDefault, v.cstr.ptr, kCFStringEncodingUTF8) ?: return
                owned += cf
                CFDictionarySetValue(dict, checkNotNull(k), cf)
            }
            CFDictionarySetValue(dict, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
            setStr(kSecAttrService, SERVICE_NAME)
            setStr(kSecAttrAccount, accountKey)
            CFDictionarySetValue(dict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
            CFDictionarySetValue(dict, checkNotNull(kSecUseAuthenticationUI), checkNotNull(kSecUseAuthenticationUIFail))
            CFDictionarySetValue(dict, checkNotNull(kSecReturnData), checkNotNull(kCFBooleanTrue))
            CFDictionarySetValue(dict, checkNotNull(kSecMatchLimit), checkNotNull(kSecMatchLimitOne))
            val status = SecItemCopyMatching(dict, resultVar.ptr)
            val result = resultVar.value
            if (status != errSecSuccess || result == null) return null
            try {
                if (CFGetTypeID(result) != CFDataGetTypeID()) return null
                val cfData: CFDataRef = result.reinterpret()
                val len = CFDataGetLength(cfData).toInt()
                if (len <= 0 || len > LocalMasterHeadCustodyCodec.MAX_CUSTODY_FILE_BYTES) return null
                val ptr = CFDataGetBytePtr(cfData) ?: return null
                ptr.readBytes(len)
            } finally {
                CFRelease(result)
            }
        } catch (_: Exception) {
            null
        } finally {
            CFRelease(dict)
            owned.asReversed().forEach { CFRelease(it) }
        }
    }

    private fun deleteKeychainItem(): Unit = memScoped {
        val owned = mutableListOf<CFTypeRef>()
        val dict: CFMutableDictionaryRef = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: return@memScoped
        try {
            fun setStr(k: CFStringRef?, v: String) {
                val cf = CFStringCreateWithCString(kCFAllocatorDefault, v.cstr.ptr, kCFStringEncodingUTF8) ?: return
                owned += cf
                CFDictionarySetValue(dict, checkNotNull(k), cf)
            }
            CFDictionarySetValue(dict, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
            setStr(kSecAttrService, SERVICE_NAME)
            setStr(kSecAttrAccount, accountKey)
            CFDictionarySetValue(dict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
            SecItemDelete(dict)
            Unit
        } finally {
            CFRelease(dict)
            owned.asReversed().forEach { CFRelease(it) }
        }
    }

    private companion object {
        const val SERVICE_NAME = "com.ukkera.pos.master.head.custody.v1"
    }
}

public actual fun createPlatformMasterHeadCustody(namespaceKey: String): LocalMasterHeadCustody {
    val safeNs = namespaceKey.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }
    return IosKeychainMasterHeadCustody("head-custody-$safeNs")
}
