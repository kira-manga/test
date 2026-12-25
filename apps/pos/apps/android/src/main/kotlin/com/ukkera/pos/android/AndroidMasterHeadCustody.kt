package com.ukkera.pos.android

import android.app.Application
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Base64
import com.ukkera.pos.app.gateway.setup.LocalMasterHeadCustody
import com.ukkera.pos.app.gateway.setup.LocalMasterQuickBranchProfile
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.diagnostics.PosDiag
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android API 24+ safe, AndroidKeyStore AES-256-GCM sealed Master head custody stored under
 * `application.noBackupFilesDir`. Avoids `java.nio.file` and `java.util.Base64` (which require
 * API 26+) and encrypts the head secret at rest with a non-exportable KeyStore AES-256-GCM key.
 */
internal class AndroidMasterHeadCustody(
    private val application: Application,
    private val namespaceSuffix: String = "",
) : LocalMasterHeadCustody {
    private val lock = Any()
    private val storageFile: File
        get() = File(application.noBackupFilesDir, "ukkera-master-head-custody$namespaceSuffix.v2.bin")
    private val legacyFile: File
        get() = File(application.filesDir, "ukkera-master-head-custody$namespaceSuffix.dat")
    private val keyAlias: String = "ukkera.android.master-head-custody.v2$namespaceSuffix"

    override fun hasHeadCustody(): Boolean = synchronized(lock) {
        val payload = readPayloadLocked() ?: return@synchronized false
        payload.secret.fill('\u0000')
        true
    }

    override fun saveHeadCustody(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        synchronized(lock) {
            val plain = encodePayloadBytes(headLogin, headSecret, profile)
            try {
                val sealed = seal(plain)
                try {
                    writeAtomic(storageFile, sealed)
                    runCatching { if (legacyFile.exists()) legacyFile.delete() }
                } finally {
                    sealed.fill(0)
                }
            } finally {
                plain.fill(0)
            }
        }
    }

    override fun readHeadLogin(): String? = synchronized(lock) {
        val payload = readPayloadLocked() ?: return@synchronized null
        payload.secret.fill('\u0000')
        payload.headLogin
    }

    override fun readHeadSecretCopy(): CharArray? = synchronized(lock) {
        readPayloadLocked()?.secret
    }

    override fun readBranchProfile(): LocalMasterQuickBranchProfile? = synchronized(lock) {
        val payload = readPayloadLocked() ?: return@synchronized null
        payload.secret.fill('\u0000')
        payload.profile
    }

    override fun clear() {
        synchronized(lock) {
            runCatching { storageFile.delete() }
            runCatching { legacyFile.delete() }
        }
    }

    private data class Payload(
        val headLogin: String,
        val secret: CharArray,
        val profile: LocalMasterQuickBranchProfile,
    )

    private fun readPayloadLocked(): Payload? {
        if (storageFile.exists()) {
            if (!storageFile.isFile) {
                PosDiag.error(
                    component = "setup.head_custody.android",
                    event = "custody_not_regular_file",
                    fields = mapOf("file" to storageFile.name),
                )
                return null
            }
            val raw = try {
                storageFile.readBytes()
            } catch (failure: Exception) {
                PosDiag.error(
                    component = "setup.head_custody.android",
                    event = "custody_read_failed",
                    fields = mapOf("file" to storageFile.name),
                    error = failure,
                )
                return null
            }
            val plain = try {
                open(raw)
            } catch (failure: Exception) {
                PosDiag.error(
                    component = "setup.head_custody.android",
                    event = "custody_decrypt_failed",
                    fields = mapOf("file" to storageFile.name),
                    error = failure,
                )
                return null
            } finally {
                raw.fill(0)
            }
            return try {
                parsePlain(plain, expectedHeader = FORMAT_V2) ?: run {
                    PosDiag.error(
                        component = "setup.head_custody.android",
                        event = "custody_corrupt_payload",
                        fields = mapOf("file" to storageFile.name, "format" to "v2"),
                    )
                    null
                }
            } finally {
                plain.fill(0)
            }
        }
        // Transparent one-time migration from legacy plaintext v1 file if present.
        if (legacyFile.exists()) {
            if (!legacyFile.isFile) {
                PosDiag.error(
                    component = "setup.head_custody.android",
                    event = "custody_not_regular_file",
                    fields = mapOf("file" to legacyFile.name),
                )
                return null
            }
            val raw = try {
                legacyFile.readBytes()
            } catch (failure: Exception) {
                PosDiag.error(
                    component = "setup.head_custody.android",
                    event = "custody_read_failed",
                    fields = mapOf("file" to legacyFile.name),
                    error = failure,
                )
                return null
            }
            val parsed = try {
                parsePlain(raw, expectedHeader = FORMAT_V1)
            } finally {
                raw.fill(0)
            }
            if (parsed == null) {
                PosDiag.error(
                    component = "setup.head_custody.android",
                    event = "custody_corrupt_payload",
                    fields = mapOf("file" to legacyFile.name, "format" to "v1"),
                )
                return null
            }
            runCatching {
                val copy = parsed.secret.copyOf()
                try {
                    saveHeadCustody(parsed.headLogin, copy, parsed.profile)
                } finally {
                    copy.fill('\u0000')
                }
            }.onFailure { failure ->
                PosDiag.warn(
                    component = "setup.head_custody.android",
                    event = "custody_v1_upgrade_failed",
                    fields = mapOf("file" to legacyFile.name),
                    error = failure,
                )
            }
            return parsed
        }
        return null
    }

    private fun encodePayloadBytes(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ): ByteArray {
        val secretBytes = encodeCharsToUtf8(headSecret)
        val encodedSecretBytes = try {
            Base64.encode(secretBytes, Base64.NO_WRAP)
        } finally {
            secretBytes.fill(0)
        }
        try {
            val parts = arrayOf(
                FORMAT_V2.encodeToByteArray(),
                sanitize(headLogin).encodeToByteArray(),
                encodedSecretBytes,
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
            encodedSecretBytes.fill(0)
        }
    }

    private fun parsePlain(bytes: ByteArray, expectedHeader: String): Payload? = try {
        val ranges = splitByteLines(bytes)
        if (ranges.size < 9) {
            null
        } else {
            fun decodeMeta(index: Int): String {
                val (start, end) = ranges[index]
                return String(bytes, start, end - start, Charsets.UTF_8)
            }
            if (decodeMeta(0) != expectedHeader) {
                null
            } else {
                val (secretStart, secretEnd) = ranges[2]
                val encodedSlice = bytes.copyOfRange(secretStart, secretEnd)
                val decodedBytes = try {
                    Base64.decode(encodedSlice, Base64.DEFAULT)
                } finally {
                    encodedSlice.fill(0)
                }
                val secretChars = try {
                    decodeUtf8ToChars(decodedBytes)
                } finally {
                    decodedBytes.fill(0)
                }
                val type = LocalBusinessType.entries.firstOrNull { it.name == decodeMeta(4) } ?: LocalBusinessType.RETAIL
                Payload(
                    headLogin = decodeMeta(1),
                    secret = secretChars,
                    profile = LocalMasterQuickBranchProfile(
                        branchName = decodeMeta(3),
                        businessType = type,
                        currencyCode = decodeMeta(5).ifBlank { "EGP" },
                        taxRatePercent = decodeMeta(6).ifBlank { "0" },
                        ownerLogin = decodeMeta(7),
                        ownerDisplayName = decodeMeta(8),
                    ),
                )
            }
        }
    } catch (_: Exception) {
        null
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

    private fun encodeCharsToUtf8(chars: CharArray): ByteArray {
        val byteBuffer = Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .encode(CharBuffer.wrap(chars))
        return try {
            val out = ByteArray(byteBuffer.remaining())
            byteBuffer.get(out)
            out
        } finally {
            if (byteBuffer.hasArray()) {
                byteBuffer.array().fill(0)
            }
        }
    }

    private fun decodeUtf8ToChars(bytes: ByteArray): CharArray {
        val charBuffer = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
        return try {
            val out = CharArray(charBuffer.remaining())
            charBuffer.get(out)
            out
        } finally {
            if (charBuffer.hasArray()) {
                charBuffer.array().fill('\u0000')
            }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private fun seal(plain: ByteArray): ByteArray {
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain)
        require(iv.size == GCM_IV_BYTES)
        val out = ByteArray(1 + iv.size + ciphertext.size)
        out[0] = SEAL_VERSION
        iv.copyInto(out, 1)
        ciphertext.copyInto(out, 1 + iv.size)
        return out
    }

    private fun open(sealed: ByteArray): ByteArray {
        require(sealed.size > 1 + GCM_IV_BYTES + GCM_TAG_BYTES && sealed[0] == SEAL_VERSION)
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = ks.getKey(keyAlias, null) as? SecretKey ?: error("Missing AndroidMasterHeadCustody key")
        val iv = sealed.copyOfRange(1, 1 + GCM_IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BYTES * 8, iv))
        cipher.updateAAD(aad())
        return cipher.doFinal(sealed, 1 + GCM_IV_BYTES, sealed.size - 1 - GCM_IV_BYTES)
    }

    private fun aad(): ByteArray =
        "$FORMAT_V2|${application.packageName}|$namespaceSuffix".encodeToByteArray()

    private fun writeAtomic(target: File, data: ByteArray) {
        val parent = target.parentFile ?: error("Missing noBackupFilesDir")
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, ".${target.name}.${UUID.randomUUID()}.tmp")
        try {
            tmp.outputStream().use { out ->
                Os.fchmod(out.fd, 0b110_000_000)
                out.write(data)
                out.fd.sync()
            }
            Os.rename(tmp.path, target.path)
            syncDirectory(parent)
        } catch (failure: ErrnoException) {
            throw IOException("Failed atomically replacing AndroidMasterHeadCustody file", failure)
        } finally {
            runCatching { if (tmp.exists()) tmp.delete() }
        }
    }

    private fun syncDirectory(directory: File) {
        val canonical = directory.canonicalFile
        val before = Os.lstat(canonical.path)
        if (!OsConstants.S_ISDIR(before.st_mode)) {
            throw IOException("Custody parent path is not a directory")
        }
        val descriptor = Os.open(
            canonical.path,
            OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK,
            0,
        )
        try {
            val opened = Os.fstat(descriptor)
            if (!OsConstants.S_ISDIR(opened.st_mode) ||
                opened.st_dev != before.st_dev ||
                opened.st_ino != before.st_ino
            ) {
                throw IOException("Custody parent directory identity changed during fsync")
            }
            Os.fsync(descriptor)
        } finally {
            runCatching { Os.close(descriptor) }
        }
    }

    private fun sanitize(value: String): String =
        value.replace('\n', ' ').replace('\r', ' ').trim()

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val SEAL_VERSION: Byte = 2
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BYTES = 16
        const val FORMAT_V1 = "ukkera.master-head-custody/v1"
        const val FORMAT_V2 = "ukkera.master-head-custody/v2"
    }
}
