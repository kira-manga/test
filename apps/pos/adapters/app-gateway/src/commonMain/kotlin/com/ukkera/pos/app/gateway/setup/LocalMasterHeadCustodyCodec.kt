package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalBusinessType
import kotlin.io.encoding.Base64

/** Decoded Master head custody record; callers MUST wipe [secret] via [clear] after use. */
public class LocalMasterHeadCustodyPayload(
    public val headLogin: String,
    public val secret: CharArray,
    public val profile: LocalMasterQuickBranchProfile,
) {
    public fun clear() {
        secret.fill('\u0000')
    }

    override fun toString(): String = "LocalMasterHeadCustodyPayload([REDACTED])"
}

/**
 * Shared line-based payload codec for OS-protected Master head custody across Desktop, Android,
 * and iOS. Preserves exact compatibility with both Base64-encoded secret lines (JVM/Android v1/v2)
 * and raw UTF-8 secret lines (iOS Keychain v1) while never converting secrets to immutable [String]s.
 */
public object LocalMasterHeadCustodyCodec {
    public const val FORMAT_V1: String = "ukkera.master-head-custody/v1"
    public const val FORMAT_V2: String = "ukkera.master-head-custody/v2"
    public const val SECRET_ALPHABET: String = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    public const val MAX_CUSTODY_FILE_BYTES: Int = 64 * 1024

    /** Maps OS CSPRNG [randomBytes] into an unambiguous alphanumeric secret and wipes [randomBytes]. */
    public fun generateSecretFromRandomBytes(randomBytes: ByteArray): CharArray {
        require(randomBytes.size >= 24) { "Internal secret must be at least 24 bytes" }
        return try {
            CharArray(randomBytes.size) { idx ->
                val unsigned = randomBytes[idx].toInt() and 0xFF
                SECRET_ALPHABET[unsigned % SECRET_ALPHABET.length]
            }
        } finally {
            randomBytes.fill(0)
        }
    }

    public fun sanitizeField(value: String): String =
        value.replace('\n', ' ').replace('\r', ' ').trim()

    public fun splitByteLines(bytes: ByteArray): List<Pair<Int, Int>> {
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

    /** Encodes a Master head custody payload with a Base64-encoded UTF-8 secret line (JVM/Android). */
    public fun encodeBase64SecretPayload(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
        formatHeader: String = FORMAT_V2,
    ): ByteArray {
        val secretBytes = encodeCharsToUtf8Bytes(headSecret, rejectLineBreaks = false)
        val encodedSecretBytes = try {
            Base64.Default.encodeToByteArray(secretBytes)
        } finally {
            secretBytes.fill(0)
        }
        return try {
            assembleLines(formatHeader, headLogin, encodedSecretBytes, profile)
        } finally {
            encodedSecretBytes.fill(0)
        }
    }

    /** Decodes a JVM/Android Base64-secret Master head custody payload. Returns null on mismatch/corruption. */
    public fun decodeBase64SecretPayload(
        bytes: ByteArray,
        expectedHeader: String,
    ): LocalMasterHeadCustodyPayload? = parseLines(bytes, expectedHeader) { sliceBytes, start, end ->
        val encodedSlice = sliceBytes.copyOfRange(start, end)
        val decodedBytes = try {
            Base64.Default.decode(encodedSlice)
        } catch (_: IllegalArgumentException) {
            return@parseLines null
        } finally {
            encodedSlice.fill(0)
        }
        try {
            decodeUtf8SliceToChars(decodedBytes, 0, decodedBytes.size)
        } finally {
            decodedBytes.fill(0)
        }
    }

    /** Encodes an iOS Keychain Master head custody payload with a raw UTF-8 secret line. */
    public fun encodeRawUtf8SecretPayload(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
        formatHeader: String = FORMAT_V1,
    ): ByteArray {
        val secretBytes = encodeCharsToUtf8Bytes(headSecret, rejectLineBreaks = true)
        return try {
            assembleLines(formatHeader, headLogin, secretBytes, profile)
        } finally {
            secretBytes.fill(0)
        }
    }

    /** Decodes an iOS Keychain raw-UTF-8-secret Master head custody payload. Returns null on mismatch/corruption. */
    public fun decodeRawUtf8SecretPayload(
        bytes: ByteArray,
        expectedHeader: String = FORMAT_V1,
    ): LocalMasterHeadCustodyPayload? = parseLines(bytes, expectedHeader) { sliceBytes, start, end ->
        decodeUtf8SliceToChars(sliceBytes, start, end)
    }

    public fun encodeCharsToUtf8Bytes(chars: CharArray, rejectLineBreaks: Boolean = false): ByteArray {
        var i = 0
        var byteLen = 0
        while (i < chars.size) {
            val c = chars[i].code
            if (rejectLineBreaks) {
                require(c != '\n'.code && c != '\r'.code) {
                    "Master recovery secret must not contain line breaks"
                }
            }
            when {
                c <= 0x7F -> {
                    byteLen += 1
                    i++
                }
                c <= 0x7FF -> {
                    byteLen += 2
                    i++
                }
                c in 0xD800..0xDBFF -> {
                    require(i + 1 < chars.size && chars[i + 1].code in 0xDC00..0xDFFF) {
                        "Master recovery secret contains an unpaired UTF-16 high surrogate"
                    }
                    byteLen += 4
                    i += 2
                }
                c in 0xDC00..0xDFFF -> {
                    throw IllegalArgumentException("Master recovery secret contains an unpaired UTF-16 low surrogate")
                }
                else -> {
                    byteLen += 3
                    i++
                }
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

    public fun decodeUtf8SliceToChars(bytes: ByteArray, start: Int = 0, end: Int = bytes.size): CharArray? {
        if (start < 0 || end < start || end > bytes.size) return null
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

    private fun assembleLines(
        formatHeader: String,
        headLogin: String,
        secretLineBytes: ByteArray,
        profile: LocalMasterQuickBranchProfile,
    ): ByteArray {
        val parts = arrayOf(
            formatHeader.encodeToByteArray(),
            sanitizeField(headLogin).encodeToByteArray(),
            secretLineBytes,
            sanitizeField(profile.branchName).encodeToByteArray(),
            profile.businessType.name.encodeToByteArray(),
            sanitizeField(profile.currencyCode).encodeToByteArray(),
            sanitizeField(profile.taxRatePercent).encodeToByteArray(),
            sanitizeField(profile.ownerLogin).encodeToByteArray(),
            sanitizeField(profile.ownerDisplayName).encodeToByteArray(),
            profile.operatingMode.name.encodeToByteArray(),
            profile.ownerOnboardingCompleted.toString().encodeToByteArray(),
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
    }

    private fun parseLines(
        bytes: ByteArray,
        expectedHeader: String,
        decodeSecret: (ByteArray, Int, Int) -> CharArray?,
    ): LocalMasterHeadCustodyPayload? = try {
        val ranges = splitByteLines(bytes)
        if (ranges.size < 9) {
            null
        } else {
            fun decodeMeta(index: Int): String {
                val (start, end) = ranges[index]
                return bytes.decodeToString(startIndex = start, endIndex = end, throwOnInvalidSequence = true)
            }
            if (decodeMeta(0) != expectedHeader) {
                null
            } else {
                val (secretStart, secretEnd) = ranges[2]
                val secretChars = decodeSecret(bytes, secretStart, secretEnd) ?: return null
                val type = LocalBusinessType.entries.firstOrNull { it.name == decodeMeta(4) } ?: LocalBusinessType.RETAIL
                val operatingMode = if (ranges.size >= 10) {
                    LocalBranchOperatingMode.entries.firstOrNull { it.name == decodeMeta(9) }
                        ?: LocalBranchOperatingMode.TEAM
                } else {
                    LocalBranchOperatingMode.TEAM
                }
                val ownerOnboardingCompleted = if (ranges.size >= 11) {
                    decodeMeta(10).toBooleanStrictOrNull() ?: true
                } else {
                    true
                }
                LocalMasterHeadCustodyPayload(
                    headLogin = decodeMeta(1),
                    secret = secretChars,
                    profile = LocalMasterQuickBranchProfile(
                        branchName = decodeMeta(3),
                        businessType = type,
                        currencyCode = decodeMeta(5).ifBlank { "EGP" },
                        taxRatePercent = decodeMeta(6).ifBlank { "0" },
                        ownerLogin = decodeMeta(7),
                        ownerDisplayName = decodeMeta(8),
                        operatingMode = operatingMode,
                        ownerOnboardingCompleted = ownerOnboardingCompleted,
                    ),
                )
            }
        }
    } catch (_: Exception) {
        null
    }
}
