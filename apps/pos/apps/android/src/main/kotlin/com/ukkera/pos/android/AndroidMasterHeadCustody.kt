package com.ukkera.pos.android

import android.app.Application
import android.os.Process
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.ukkera.pos.app.gateway.setup.LocalMasterHeadCustody
import com.ukkera.pos.app.gateway.setup.LocalMasterHeadCustodyCodec
import com.ukkera.pos.app.gateway.setup.LocalMasterHeadCustodyPayload
import com.ukkera.pos.app.gateway.setup.LocalMasterQuickBranchProfile
import com.ukkera.pos.diagnostics.PosDiag
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android API 24+ safe, AndroidKeyStore AES-256-GCM sealed Master head custody stored under
 * `application.noBackupFilesDir`. Uses `Os.lstat` + `O_NOFOLLOW` + bounded reads and encrypts
 * the head secret at rest with a non-exportable KeyStore AES-256-GCM key.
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
        payload.clear()
        true
    }

    override fun saveHeadCustody(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        synchronized(lock) {
            val plain = LocalMasterHeadCustodyCodec.encodeBase64SecretPayload(
                headLogin = headLogin,
                headSecret = headSecret,
                profile = profile,
                formatHeader = LocalMasterHeadCustodyCodec.FORMAT_V2,
            )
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
        try {
            payload.headLogin
        } finally {
            payload.clear()
        }
    }

    override fun readHeadSecretCopy(): CharArray? = synchronized(lock) {
        readPayloadLocked()?.secret
    }

    override fun readBranchProfile(): LocalMasterQuickBranchProfile? = synchronized(lock) {
        val payload = readPayloadLocked() ?: return@synchronized null
        try {
            payload.profile
        } finally {
            payload.clear()
        }
    }

    override fun clear() {
        synchronized(lock) {
            runCatching { storageFile.delete() }
            runCatching { legacyFile.delete() }
        }
    }

    private fun readPayloadLocked(): LocalMasterHeadCustodyPayload? {
        val sealedRaw = readCustodyFileBounded(storageFile)
        if (sealedRaw != null) {
            val plain = try {
                open(sealedRaw)
            } catch (failure: Exception) {
                PosDiag.error(
                    component = "setup.head_custody.android",
                    event = "custody_decrypt_failed",
                    fields = mapOf("file" to storageFile.name),
                    error = failure,
                )
                return null
            } finally {
                sealedRaw.fill(0)
            }
            return try {
                LocalMasterHeadCustodyCodec.decodeBase64SecretPayload(
                    bytes = plain,
                    expectedHeader = LocalMasterHeadCustodyCodec.FORMAT_V2,
                ) ?: run {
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
        val legacyRaw = readCustodyFileBounded(legacyFile) ?: return null
        val parsed = try {
            LocalMasterHeadCustodyCodec.decodeBase64SecretPayload(
                bytes = legacyRaw,
                expectedHeader = LocalMasterHeadCustodyCodec.FORMAT_V1,
            )
        } finally {
            legacyRaw.fill(0)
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

    /**
     * Reads a custody file safely without following symlinks (`Os.lstat` + `O_NOFOLLOW`),
     * validating regular-file type, owner UID, and bounded file size up to
     * [LocalMasterHeadCustodyCodec.MAX_CUSTODY_FILE_BYTES].
     */
    private fun readCustodyFileBounded(file: File): ByteArray? {
        val stat = try {
            Os.lstat(file.path)
        } catch (missing: ErrnoException) {
            if (missing.errno == OsConstants.ENOENT) return null
            PosDiag.error(
                component = "setup.head_custody.android",
                event = "custody_read_failed",
                fields = mapOf("file" to file.name),
                error = missing,
            )
            return null
        }
        if (!OsConstants.S_ISREG(stat.st_mode) || stat.st_uid != Process.myUid()) {
            PosDiag.error(
                component = "setup.head_custody.android",
                event = "custody_not_regular_file",
                fields = mapOf("file" to file.name),
            )
            return null
        }
        if (stat.st_size !in 1L..LocalMasterHeadCustodyCodec.MAX_CUSTODY_FILE_BYTES.toLong()) {
            PosDiag.error(
                component = "setup.head_custody.android",
                event = "custody_size_out_of_bounds",
                fields = mapOf("file" to file.name, "size" to stat.st_size.toString()),
            )
            return null
        }
        val descriptor = try {
            Os.open(file.path, OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW, 0)
        } catch (failure: Exception) {
            PosDiag.error(
                component = "setup.head_custody.android",
                event = "custody_read_failed",
                fields = mapOf("file" to file.name),
                error = failure,
            )
            return null
        }
        var buffer: ByteArray? = null
        return try {
            val opened = Os.fstat(descriptor)
            if (!OsConstants.S_ISREG(opened.st_mode) ||
                opened.st_uid != Process.myUid() ||
                opened.st_dev != stat.st_dev ||
                opened.st_ino != stat.st_ino ||
                opened.st_size !in 1L..LocalMasterHeadCustodyCodec.MAX_CUSTODY_FILE_BYTES.toLong()
            ) {
                PosDiag.error(
                    component = "setup.head_custody.android",
                    event = "custody_not_regular_file",
                    fields = mapOf("file" to file.name),
                )
                return null
            }
            val bytes = ByteArray(opened.st_size.toInt())
            buffer = bytes
            AndroidPrivateFileStoreHelper.readExactWithEintrRetry(descriptor, bytes)
            buffer = null
            bytes
        } catch (failure: Exception) {
            buffer?.fill(0)
            PosDiag.error(
                component = "setup.head_custody.android",
                event = "custody_read_failed",
                fields = mapOf("file" to file.name),
                error = failure,
            )
            null
        } finally {
            runCatching { Os.close(descriptor) }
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
        "${LocalMasterHeadCustodyCodec.FORMAT_V2}|${application.packageName}|$namespaceSuffix".encodeToByteArray()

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

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val SEAL_VERSION: Byte = 2
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BYTES = 16
    }
}
