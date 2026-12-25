package com.ukkera.pos.android

import android.app.Application
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.ukkera.pos.app.gateway.setup.LocalMasterHeadCustody
import com.ukkera.pos.app.gateway.setup.LocalMasterQuickBranchProfile
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.diagnostics.PosDiag
import java.io.File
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
            val secretBytes = String(headSecret).encodeToByteArray()
            val encodedSecret = try {
                Base64.encodeToString(secretBytes, Base64.NO_WRAP)
            } finally {
                secretBytes.fill(0)
            }
            val lines = listOf(
                FORMAT_V2,
                sanitize(headLogin),
                encodedSecret,
                sanitize(profile.branchName),
                profile.businessType.name,
                sanitize(profile.currencyCode),
                sanitize(profile.taxRatePercent),
                sanitize(profile.ownerLogin),
                sanitize(profile.ownerDisplayName),
            )
            val plain = lines.joinToString("\n", postfix = "\n").encodeToByteArray()
            try {
                val sealed = seal(plain)
                writeAtomic(storageFile, sealed)
                runCatching { if (legacyFile.exists()) legacyFile.delete() }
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

    private fun parsePlain(bytes: ByteArray, expectedHeader: String): Payload? = try {
        val lines = bytes.decodeToString(throwOnInvalidSequence = true).trimEnd('\n').split('\n')
        if (lines.size < 9 || lines[0] != expectedHeader) {
            null
        } else {
            val decodedBytes = Base64.decode(lines[2], Base64.DEFAULT)
            val secretChars = try {
                decodedBytes.decodeToString(throwOnInvalidSequence = true).toCharArray()
            } finally {
                decodedBytes.fill(0)
            }
            val type = LocalBusinessType.entries.firstOrNull { it.name == lines[4] } ?: LocalBusinessType.RETAIL
            Payload(
                headLogin = lines[1],
                secret = secretChars,
                profile = LocalMasterQuickBranchProfile(
                    branchName = lines[3],
                    businessType = type,
                    currencyCode = lines[5].ifBlank { "EGP" },
                    taxRatePercent = lines[6].ifBlank { "0" },
                    ownerLogin = lines[7],
                    ownerDisplayName = lines[8],
                ),
            )
        }
    } catch (_: Exception) {
        null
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
                out.write(data)
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                if (target.exists()) target.delete()
                check(tmp.renameTo(target)) { "Failed replacing AndroidMasterHeadCustody file" }
            }
        } finally {
            runCatching { if (tmp.exists()) tmp.delete() }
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
