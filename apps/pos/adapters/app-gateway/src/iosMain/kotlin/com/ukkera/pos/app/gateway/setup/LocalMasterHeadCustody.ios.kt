package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBusinessType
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
        if (fallback.hasHeadCustody()) return@withSetupLock true
        val payload = readPayloadLocked() ?: return@withSetupLock false
        try {
            true
        } finally {
            payload.secret.fill('\u0000')
        }
    }

    override fun saveHeadCustody(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        withSetupLock(lock) {
            val rawBytes = encodePayloadBytes(headLogin, headSecret, profile)
            try {
                deleteKeychainItem()
                writeKeychainItem(rawBytes)
                fallback.saveHeadCustody(headLogin, headSecret, profile)
            } finally {
                rawBytes.fill(0)
            }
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
        val rawBytes = readKeychainItemBytes() ?: return null
        return try {
            val ranges = splitByteLines(rawBytes)
            if (ranges.size < 9) return null
            fun decodeMeta(index: Int): String {
                val (start, end) = ranges[index]
                return rawBytes.decodeToString(startIndex = start, endIndex = end, throwOnInvalidSequence = true)
            }
            if (decodeMeta(0) != FORMAT_V1) return null
            val (secretStart, secretEnd) = ranges[2]
            val secret = decodeUtf8SliceToChars(rawBytes, secretStart, secretEnd) ?: return null
            val type = LocalBusinessType.entries.firstOrNull { it.name == decodeMeta(4) } ?: LocalBusinessType.RETAIL
            val headLogin = decodeMeta(1)
            val profile = LocalMasterQuickBranchProfile(
                branchName = decodeMeta(3),
                businessType = type,
                currencyCode = decodeMeta(5).ifBlank { "EGP" },
                taxRatePercent = decodeMeta(6).ifBlank { "0" },
                ownerLogin = decodeMeta(7),
                ownerDisplayName = decodeMeta(8),
            )
            fallback.saveHeadCustody(headLogin, secret, profile)
            Payload(headLogin, secret, profile)
        } catch (_: Exception) {
            null
        } finally {
            rawBytes.fill(0)
        }
    }

    private fun encodePayloadBytes(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ): ByteArray {
        val secretBytes = encodeCharsToUtf8Bytes(headSecret)
        try {
            val parts = arrayOf(
                FORMAT_V1.encodeToByteArray(),
                sanitize(headLogin).encodeToByteArray(),
                secretBytes,
                sanitize(profile.branchName).encodeToByteArray(),
                profile.businessType.name.encodeToByteArray(),
                sanitize(profile.currencyCode).encodeToByteArray(),
                sanitize(profile.taxRatePercent).encodeToByteArray(),
                sanitize(profile.ownerLogin).encodeToByteArray(),
                sanitize(profile.ownerDisplayName).encodeToByteArray(),
            )
            var totalSize = 0
            for (part in parts) totalSize += part.size + 1
            val out = ByteArray(totalSize)
            var offset = 0
            for (part in parts) {
                part.copyInto(out, offset)
                offset += part.size
                out[offset++] = '\n'.code.toByte()
            }
            return out
        } finally {
            secretBytes.fill(0)
        }
    }

    private fun splitByteLines(bytes: ByteArray): List<Pair<Int, Int>> {
        var effectiveEnd = bytes.size
        while (effectiveEnd > 0 && bytes[effectiveEnd - 1] == '\n'.code.toByte()) {
            effectiveEnd--
        }
        val lines = ArrayList<Pair<Int, Int>>(10)
        var start = 0
        for (i in 0 until effectiveEnd) {
            if (bytes[i] == '\n'.code.toByte()) {
                lines.add(start to i)
                start = i + 1
            }
        }
        lines.add(start to effectiveEnd)
        return lines
    }

    private fun encodeCharsToUtf8Bytes(chars: CharArray): ByteArray {
        var i = 0
        var byteLen = 0
        while (i < chars.size) {
            val c = chars[i].code
            require(c != '\n'.code && c != '\r'.code) {
                "Master head custody secret must not contain line breaks"
            }
            when {
                c <= 0x7F -> { byteLen += 1; i++ }
                c <= 0x7FF -> { byteLen += 2; i++ }
                c in 0xD800..0xDBFF -> {
                    require(i + 1 < chars.size && chars[i + 1].code in 0xDC00..0xDFFF) {
                        "Master head custody secret contains an unpaired UTF-16 high surrogate"
                    }
                    byteLen += 4; i += 2
                }
                c in 0xDC00..0xDFFF -> {
                    throw IllegalArgumentException("Master head custody secret contains an unpaired UTF-16 low surrogate")
                }
                else -> { byteLen += 3; i++ }
            }
        }
        val out = ByteArray(byteLen)
        var pos = 0
        i = 0
        while (i < chars.size) {
            val c = chars[i].code
            when {
                c <= 0x7F -> {
                    out[pos++] = c.toByte()
                    i++
                }
                c <= 0x7FF -> {
                    out[pos++] = (0xC0 or (c ushr 6)).toByte()
                    out[pos++] = (0x80 or (c and 0x3F)).toByte()
                    i++
                }
                c in 0xD800..0xDBFF -> {
                    val low = chars[i + 1].code
                    val cp = 0x10000 + ((c - 0xD800) shl 10) + (low - 0xDC00)
                    out[pos++] = (0xF0 or (cp ushr 18)).toByte()
                    out[pos++] = (0x80 or ((cp ushr 12) and 0x3F)).toByte()
                    out[pos++] = (0x80 or ((cp ushr 6) and 0x3F)).toByte()
                    out[pos++] = (0x80 or (cp and 0x3F)).toByte()
                    i += 2
                }
                else -> {
                    out[pos++] = (0xE0 or (c ushr 12)).toByte()
                    out[pos++] = (0x80 or ((c ushr 6) and 0x3F)).toByte()
                    out[pos++] = (0x80 or (c and 0x3F)).toByte()
                    i++
                }
            }
        }
        return out
    }

    private fun decodeUtf8SliceToChars(bytes: ByteArray, start: Int, end: Int): CharArray? {
        val buf = CharArray(end - start)
        var result: CharArray? = null
        try {
            var charPos = 0
            var i = start
            while (i < end) {
                val b0 = bytes[i].toInt() and 0xFF
                when {
                    b0 <= 0x7F -> {
                        buf[charPos++] = b0.toChar()
                        i += 1
                    }
                    b0 in 0xC2..0xDF -> {
                        if (i + 1 >= end) return null
                        val b1 = bytes[i + 1].toInt() and 0xFF
                        if ((b1 and 0xC0) != 0x80) return null
                        buf[charPos++] = (((b0 and 0x1F) shl 6) or (b1 and 0x3F)).toChar()
                        i += 2
                    }
                    b0 in 0xE0..0xEF -> {
                        if (i + 2 >= end) return null
                        val b1 = bytes[i + 1].toInt() and 0xFF
                        val b2 = bytes[i + 2].toInt() and 0xFF
                        if ((b1 and 0xC0) != 0x80 || (b2 and 0xC0) != 0x80) return null
                        val cp = ((b0 and 0x0F) shl 12) or ((b1 and 0x3F) shl 6) or (b2 and 0x3F)
                        if (cp < 0x800 || cp in 0xD800..0xDFFF) return null
                        buf[charPos++] = cp.toChar()
                        i += 3
                    }
                    b0 in 0xF0..0xF4 -> {
                        if (i + 3 >= end) return null
                        val b1 = bytes[i + 1].toInt() and 0xFF
                        val b2 = bytes[i + 2].toInt() and 0xFF
                        val b3 = bytes[i + 3].toInt() and 0xFF
                        if ((b1 and 0xC0) != 0x80 || (b2 and 0xC0) != 0x80 || (b3 and 0xC0) != 0x80) return null
                        val cp = ((b0 and 0x07) shl 18) or ((b1 and 0x3F) shl 12) or ((b2 and 0x3F) shl 6) or (b3 and 0x3F)
                        if (cp !in 0x10000..0x10FFFF) return null
                        val adj = cp - 0x10000
                        buf[charPos++] = (0xD800 + (adj ushr 10)).toChar()
                        buf[charPos++] = (0xDC00 + (adj and 0x3FF)).toChar()
                        i += 4
                    }
                    else -> return null
                }
            }
            result = if (charPos == buf.size) buf else buf.copyOf(charPos)
            return result
        } finally {
            if (result !== buf) buf.fill('\u0000')
        }
    }

    private fun writeKeychainItem(rawBytes: ByteArray) {
        if (rawBytes.isEmpty()) {
            throw IllegalStateException("Keychain head custody payload is empty")
        }
        val owned = mutableListOf<CFTypeRef>()
        val dict: CFMutableDictionaryRef = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: throw IllegalStateException("Keychain dictionary allocation failed")
        try {
            fun setStr(k: CFStringRef?, v: String) = memScoped {
                val cf = CFStringCreateWithCString(kCFAllocatorDefault, v.cstr.ptr, kCFStringEncodingUTF8)
                    ?: throw IllegalStateException("Keychain CFString allocation failed")
                owned += cf
                CFDictionarySetValue(dict, checkNotNull(k), cf)
            }
            val cfData = rawBytes.usePinned { pinned ->
                CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), rawBytes.size.toLong())
            } ?: throw IllegalStateException("Keychain CFData allocation failed")
            owned += cfData
            CFDictionarySetValue(dict, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
            setStr(kSecAttrService, SERVICE_NAME)
            setStr(kSecAttrAccount, accountKey)
            CFDictionarySetValue(dict, checkNotNull(kSecAttrAccessible), checkNotNull(kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly))
            CFDictionarySetValue(dict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
            CFDictionarySetValue(dict, checkNotNull(kSecValueData), cfData)
            val status = SecItemAdd(dict, null)
            if (status != errSecSuccess) {
                PosDiag.warn(
                    component = "ios.head_custody",
                    event = "keychain_sec_item_add_failed",
                    fields = mapOf("status" to status.toString()),
                )
                throw IllegalStateException("Keychain SecItemAdd failed (status=$status)")
            }
        } finally {
            CFRelease(dict)
            owned.asReversed().forEach { CFRelease(it) }
        }
        val readback = readKeychainItemBytes()
        val verified = try {
            readback != null && readback.contentEquals(rawBytes)
        } finally {
            readback?.fill(0)
        }
        if (!verified) {
            deleteKeychainItem()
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
                if (len <= 0) return null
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
