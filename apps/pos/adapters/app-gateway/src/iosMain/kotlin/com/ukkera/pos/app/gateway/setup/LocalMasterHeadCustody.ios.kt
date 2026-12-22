package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBusinessType
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.memcpy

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
                String(headSecret),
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
        val nsVal = value as NSString
        val data = nsVal.dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val dict = CFDictionaryCreateMutable(kCFAllocatorDefault, 0, null, null) ?: return
        val serviceRef = CFBridgingRetain(SERVICE_NAME)
        val accountRef = CFBridgingRetain(accountKey)
        val dataRef = CFBridgingRetain(data)
        try {
            CFDictionarySetValue(dict, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(dict, kSecAttrService, serviceRef)
            CFDictionarySetValue(dict, kSecAttrAccount, accountRef)
            CFDictionarySetValue(dict, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            CFDictionarySetValue(dict, kSecValueData, dataRef)
            SecItemAdd(dict, null)
        } finally {
            CFRelease(dict)
            if (serviceRef != null) CFRelease(serviceRef)
            if (accountRef != null) CFRelease(accountRef)
            if (dataRef != null) CFRelease(dataRef)
        }
    }

    private fun readKeychainItem(): String? = memScoped {
        val dict = CFDictionaryCreateMutable(kCFAllocatorDefault, 0, null, null) ?: return null
        val serviceRef = CFBridgingRetain(SERVICE_NAME)
        val accountRef = CFBridgingRetain(accountKey)
        val resultVar = alloc<CFTypeRefVar>()
        try {
            CFDictionarySetValue(dict, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(dict, kSecAttrService, serviceRef)
            CFDictionarySetValue(dict, kSecAttrAccount, accountRef)
            CFDictionarySetValue(dict, kSecReturnData, kCFBooleanTrue)
            CFDictionarySetValue(dict, kSecMatchLimit, kSecMatchLimitOne)
            val status = SecItemCopyMatching(dict, resultVar.ptr)
            if (status != errSecSuccess) return null
            val nsData = CFBridgingRelease(resultVar.value) as? NSData ?: return null
            val len = nsData.length.toInt()
            if (len <= 0) return null
            val bytes = ByteArray(len)
            bytes.usePinned { pinned ->
                memcpy(pinned.addressOf(0), nsData.bytes, nsData.length)
            }
            try {
                bytes.decodeToString(throwOnInvalidSequence = true)
            } finally {
                bytes.fill(0)
            }
        } catch (_: Exception) {
            null
        } finally {
            CFRelease(dict)
            if (serviceRef != null) CFRelease(serviceRef)
            if (accountRef != null) CFRelease(accountRef)
        }
    }

    private fun deleteKeychainItem() {
        val dict = CFDictionaryCreateMutable(kCFAllocatorDefault, 0, null, null) ?: return
        val serviceRef = CFBridgingRetain(SERVICE_NAME)
        val accountRef = CFBridgingRetain(accountKey)
        try {
            CFDictionarySetValue(dict, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(dict, kSecAttrService, serviceRef)
            CFDictionarySetValue(dict, kSecAttrAccount, accountRef)
            SecItemDelete(dict)
        } finally {
            CFRelease(dict)
            if (serviceRef != null) CFRelease(serviceRef)
            if (accountRef != null) CFRelease(accountRef)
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
