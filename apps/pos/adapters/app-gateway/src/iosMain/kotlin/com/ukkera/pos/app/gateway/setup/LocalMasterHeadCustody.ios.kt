package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBusinessType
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
import platform.Security.SecRandomCopyBytes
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

private const val IOS_SECRET_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"

@OptIn(ExperimentalForeignApi::class)
internal actual fun generateRandomInternalSecret(length: Int): CharArray {
    val n = length.coerceAtLeast(24)
    val bytes = ByteArray(n)
    bytes.usePinned { pinned ->
        val status = SecRandomCopyBytes(kSecRandomDefault, n.convert(), pinned.addressOf(0))
        check(status == errSecSuccess) { "SecRandomCopyBytes failed ($status)" }
    }
    return CharArray(n) { idx ->
        val unsigned = bytes[idx].toInt() and 0xFF
        IOS_SECRET_ALPHABET[unsigned % IOS_SECRET_ALPHABET.length]
    }.also { bytes.fill(0) }
}

/**
 * iOS Keychain-backed Master head custody (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`).
 * Falls back cleanly to in-memory cache within the process if simulator entitlements omit Keychain.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosKeychainMasterHeadCustody(
    private val accountKey: String,
) : LocalMasterHeadCustody {
    private val lock = LocalSetupMonitor()
    private val fallback = InMemoryLocalMasterHeadCustody()

    override fun hasHeadCustody(): Boolean = withSetupLock(lock) {
        fallback.hasHeadCustody() || readPayloadLocked() != null
    }

    override fun saveHeadCustody(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        withSetupLock(lock) {
            fallback.saveHeadCustody(headLogin, headSecret, profile)
            val lines = listOf(
                FORMAT_V1,
                sanitize(headLogin),
                headSecret.concatToString(),
                sanitize(profile.branchName),
                profile.businessType.name,
                sanitize(profile.currencyCode),
                sanitize(profile.taxRatePercent),
                sanitize(profile.ownerLogin),
                sanitize(profile.ownerDisplayName),
            )
            val raw = lines.joinToString("\n", postfix = "\n")
            deleteKeychainItem()
            writeKeychainItem(raw)
        }
    }

    override fun readHeadLogin(): String? = withSetupLock(lock) {
        fallback.readHeadLogin() ?: readPayloadLocked()?.let { p ->
            p.secret.fill('\u0000')
            p.headLogin
        }
    }

    override fun readHeadSecretCopy(): CharArray? = withSetupLock(lock) {
        fallback.readHeadSecretCopy() ?: readPayloadLocked()?.secret
    }

    override fun readBranchProfile(): LocalMasterQuickBranchProfile? = withSetupLock(lock) {
        fallback.readBranchProfile() ?: readPayloadLocked()?.let { p ->
            p.secret.fill('\u0000')
            p.profile
        }
    }

    override fun clear() {
        withSetupLock(lock) {
            fallback.clear()
            deleteKeychainItem()
        }
    }

    private data class Payload(
        val headLogin: String,
        val secret: CharArray,
        val profile: LocalMasterQuickBranchProfile,
    )

    private fun readPayloadLocked(): Payload? {
        val raw = readKeychainItem() ?: return null
        val lines = raw.trimEnd('\n').split('\n')
        if (lines.size < 9 || lines[0] != FORMAT_V1) return null
        val type = LocalBusinessType.entries.firstOrNull { it.name == lines[4] } ?: LocalBusinessType.RETAIL
        val secret = lines[2].toCharArray()
        val profile = LocalMasterQuickBranchProfile(
            branchName = lines[3],
            businessType = type,
            currencyCode = lines[5].ifBlank { "EGP" },
            taxRatePercent = lines[6].ifBlank { "0" },
            ownerLogin = lines[7],
            ownerDisplayName = lines[8],
        )
        fallback.saveHeadCustody(lines[1], secret, profile)
        return Payload(lines[1], secret, profile)
    }

    private fun writeKeychainItem(value: String) {
        val rawBytes = value.encodeToByteArray()
        if (rawBytes.isEmpty()) return
        val owned = mutableListOf<CFTypeRef>()
        val dict: CFMutableDictionaryRef = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: run {
            rawBytes.fill(0)
            return
        }
        try {
            fun setStr(k: CFStringRef?, v: String) = memScoped {
                val cf = CFStringCreateWithCString(kCFAllocatorDefault, v.cstr.ptr, kCFStringEncodingUTF8) ?: return@memScoped
                owned += cf
                CFDictionarySetValue(dict, checkNotNull(k), cf)
            }
            val cfData = rawBytes.usePinned { pinned ->
                CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), rawBytes.size.toLong())
            } ?: return
            owned += cfData
            CFDictionarySetValue(dict, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
            setStr(kSecAttrService, SERVICE_NAME)
            setStr(kSecAttrAccount, accountKey)
            CFDictionarySetValue(dict, checkNotNull(kSecAttrAccessible), checkNotNull(kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly))
            CFDictionarySetValue(dict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
            CFDictionarySetValue(dict, checkNotNull(kSecValueData), cfData)
            SecItemAdd(dict, null)
        } finally {
            rawBytes.fill(0)
            CFRelease(dict)
            owned.asReversed().forEach { CFRelease(it) }
        }
    }

    private fun readKeychainItem(): String? = memScoped {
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
                if (len <= 0) return null
                val ptr = CFDataGetBytePtr(cfData) ?: return null
                val bytes = ptr.readBytes(len)
                try {
                    bytes.decodeToString(throwOnInvalidSequence = true)
                } finally {
                    bytes.fill(0)
                }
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

    private fun sanitize(value: String): String =
        value.replace('\n', ' ').replace('\r', ' ').trim()

    private companion object {
        const val SERVICE_NAME = "com.ukkera.pos.master.head.custody.v1"
        const val FORMAT_V1 = "ukkera.master-head-custody/v1"
    }
}

public actual fun createPlatformMasterHeadCustody(namespaceKey: String): LocalMasterHeadCustody {
    val safeNs = namespaceKey.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }
    return IosKeychainMasterHeadCustody("head-custody-$safeNs")
}
