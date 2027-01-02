package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.diagnostics.PosDiag
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.EnumSet
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private val secureRandom = SecureRandom()

internal actual fun generateRandomInternalSecret(length: Int): CharArray {
    val n = length.coerceAtLeast(24)
    val bytes = ByteArray(n).also(secureRandom::nextBytes)
    return LocalMasterHeadCustodyCodec.generateSecretFromRandomBytes(bytes)
}

/**
 * File-backed owner-only (`0600` on POSIX, owner-only DACL on Windows NTFS) Master head custody.
 * Encrypts the v2 payload at rest with AES-256-GCM (binding the custody filename via AAD and
 * protecting the sibling 256-bit key file with Windows DPAPI where available plus strict owner-only
 * filesystem permissions). Transparently reads legacy v1 plaintext files and upgrades to v2.
 * Fails closed if owner-only ACL/chmod enforcement cannot be applied.
 */
public class FileLocalMasterHeadCustody(
    private val file: File,
) : LocalMasterHeadCustody {
    private val lock = LocalSetupMonitor()

    override fun hasHeadCustody(): Boolean = withSetupLock(lock) {
        val payload = readPayloadLocked() ?: return@withSetupLock false
        payload.secret.fill('\u0000')
        true
    }

    override fun saveHeadCustody(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        withSetupLock(lock) {
            saveHeadCustodyLocked(headLogin, headSecret, profile)
        }
    }

    private fun saveHeadCustodyLocked(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        val targetPath = file.toPath().toAbsolutePath().normalize()
        val parent = targetPath.parent
        if (parent != null) {
            ensureOwnerOnlyDirectory(parent)
        }
        val plainBytes = encodePayloadBytes(headLogin, headSecret, profile)
        val sealedBytes = try {
            sealPayload(plainBytes, targetPath)
        } finally {
            plainBytes.fill(0)
        }
        try {
            writeOwnerOnlyAtomic(targetPath, sealedBytes)
        } finally {
            sealedBytes.fill(0)
        }
    }

    override fun readHeadLogin(): String? = withSetupLock(lock) {
        val payload = readPayloadLocked() ?: return@withSetupLock null
        payload.secret.fill('\u0000')
        payload.headLogin
    }

    override fun readHeadSecretCopy(): CharArray? = withSetupLock(lock) {
        readPayloadLocked()?.secret
    }

    override fun readBranchProfile(): LocalMasterQuickBranchProfile? = withSetupLock(lock) {
        val payload = readPayloadLocked() ?: return@withSetupLock null
        payload.secret.fill('\u0000')
        payload.profile
    }

    override fun updateBranchProfile(
        transform: (LocalMasterQuickBranchProfile) -> LocalMasterQuickBranchProfile,
    ): LocalMasterQuickBranchProfile? = withSetupLock(lock) {
        val payload = readPayloadLocked() ?: return@withSetupLock null
        try {
            val updated = transform(payload.profile)
            saveHeadCustodyLocked(payload.headLogin, payload.secret, updated)
            updated
        } finally {
            payload.clear()
        }
    }

    override fun clear() {
        withSetupLock(lock) {
            val targetPath = file.toPath().toAbsolutePath().normalize()
            runCatching { Files.deleteIfExists(targetPath) }
            runCatching { Files.deleteIfExists(keyFilePath(targetPath)) }
        }
    }

    private fun isPosixSupported(): Boolean =
        FileSystems.getDefault().supportedFileAttributeViews().contains("posix")

    private fun ensureOwnerOnlyDirectory(dir: Path) {
        if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            check(Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
                "Master head custody directory is not a regular directory: ${dir.fileName}"
            }
            if (isPosixSupported()) {
                Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"))
            }
            return
        }
        if (isPosixSupported()) {
            val perms = PosixFilePermissions.fromString("rwx------")
            Files.createDirectories(dir, PosixFilePermissions.asFileAttribute(perms))
            Files.setPosixFilePermissions(dir, perms)
        } else {
            Files.createDirectories(dir)
            applyWindowsOwnerOnlyAcl(dir)
        }
    }

    private fun createOwnerOnlyFile(path: Path) {
        if (isPosixSupported()) {
            val perms = PosixFilePermissions.fromString("rw-------")
            Files.createFile(path, PosixFilePermissions.asFileAttribute(perms))
            Files.setPosixFilePermissions(path, perms)
        } else {
            Files.createFile(path)
            applyWindowsOwnerOnlyAcl(path)
        }
    }

    private fun applyWindowsOwnerOnlyAcl(path: Path) {
        val view = Files.getFileAttributeView(path, AclFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS)
            ?: throw IllegalStateException("Owner-only ACL enforcement is unavailable for $path")
        val owner = view.owner
        val ownerEntry = AclEntry.newBuilder()
            .setType(AclEntryType.ALLOW)
            .setPrincipal(owner)
            .setPermissions(EnumSet.allOf(AclEntryPermission::class.java))
            .build()
        view.acl = listOf(ownerEntry)
    }

    private fun writeOwnerOnlyAtomic(targetPath: Path, data: ByteArray) {
        val parent = targetPath.parent ?: targetPath.toAbsolutePath().parent
        val tmpPath = parent.resolve(".${targetPath.fileName}.${UUID.randomUUID()}.tmp")
        try {
            createOwnerOnlyFile(tmpPath)
            FileChannel.open(tmpPath, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { channel ->
                val buffer = ByteBuffer.wrap(data)
                while (buffer.hasRemaining()) {
                    channel.write(buffer)
                }
                channel.force(true)
            }
            Files.move(tmpPath, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            runCatching {
                FileChannel.open(parent, StandardOpenOption.READ).use { dirChannel ->
                    dirChannel.force(true)
                }
            }
        } finally {
            runCatching { Files.deleteIfExists(tmpPath) }
        }
    }

    private fun readPayloadLocked(): LocalMasterHeadCustodyPayload? {
        val targetPath = file.toPath().toAbsolutePath().normalize()
        if (!Files.exists(targetPath, LinkOption.NOFOLLOW_LINKS)) return null
        if (!Files.isRegularFile(targetPath, LinkOption.NOFOLLOW_LINKS)) {
            PosDiag.error(
                component = "setup.head_custody",
                event = "custody_not_regular_file",
                fields = mapOf("file" to targetPath.fileName.toString()),
            )
            return null
        }
        val size = try {
            Files.size(targetPath)
        } catch (failure: Exception) {
            PosDiag.error(
                component = "setup.head_custody",
                event = "custody_stat_failed",
                fields = mapOf("file" to targetPath.fileName.toString()),
                error = failure,
            )
            return null
        }
        if (size !in 1L..LocalMasterHeadCustodyCodec.MAX_CUSTODY_FILE_BYTES.toLong()) {
            PosDiag.error(
                component = "setup.head_custody",
                event = "custody_size_out_of_bounds",
                fields = mapOf("file" to targetPath.fileName.toString(), "bytes" to size.toString()),
            )
            return null
        }
        val bytes = try {
            Files.readAllBytes(targetPath)
        } catch (failure: Exception) {
            PosDiag.error(
                component = "setup.head_custody",
                event = "custody_read_failed",
                fields = mapOf("file" to targetPath.fileName.toString()),
                error = failure,
            )
            return null
        }
        return try {
            if (isSealedV2(bytes)) {
                val plain = openPayload(bytes, targetPath)
                if (plain == null) {
                    PosDiag.error(
                        component = "setup.head_custody",
                        event = "custody_decrypt_failed",
                        fields = mapOf("file" to targetPath.fileName.toString()),
                    )
                    return null
                }
                try {
                    parsePlain(plain, expectedHeader = FORMAT_V2) ?: run {
                        PosDiag.error(
                            component = "setup.head_custody",
                            event = "custody_corrupt_payload",
                            fields = mapOf("file" to targetPath.fileName.toString(), "format" to "v2"),
                        )
                        null
                    }
                } finally {
                    plain.fill(0)
                }
            } else {
                // Transparent legacy v1 plaintext read with best-effort upgrade to v2 on disk.
                val parsed = parsePlain(bytes, expectedHeader = FORMAT_V1) ?: run {
                    PosDiag.error(
                        component = "setup.head_custody",
                        event = "custody_corrupt_payload",
                        fields = mapOf("file" to targetPath.fileName.toString(), "format" to "v1"),
                    )
                    return null
                }
                runCatching {
                    val copy = parsed.secret.copyOf()
                    try {
                        saveHeadCustodyLocked(parsed.headLogin, copy, parsed.profile)
                    } finally {
                        copy.fill('\u0000')
                    }
                }.onFailure { failure ->
                    PosDiag.warn(
                        component = "setup.head_custody",
                        event = "custody_v1_upgrade_failed",
                        fields = mapOf("file" to targetPath.fileName.toString()),
                        error = failure,
                    )
                }
                parsed
            }
        } catch (failure: Exception) {
            PosDiag.error(
                component = "setup.head_custody",
                event = "custody_parse_failed",
                fields = mapOf("file" to targetPath.fileName.toString()),
                error = failure,
            )
            null
        } finally {
            bytes.fill(0)
        }
    }

    private fun encodePayloadBytes(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ): ByteArray = LocalMasterHeadCustodyCodec.encodeBase64SecretPayload(
        headLogin = headLogin,
        headSecret = headSecret,
        profile = profile,
        formatHeader = LocalMasterHeadCustodyCodec.FORMAT_V2,
    )

    private fun parsePlain(bytes: ByteArray, expectedHeader: String): LocalMasterHeadCustodyPayload? =
        LocalMasterHeadCustodyCodec.decodeBase64SecretPayload(bytes, expectedHeader)

    private fun isSealedV2(bytes: ByteArray): Boolean {
        if (bytes.size <= SEAL_HEADER_BYTES + GCM_IV_BYTES + GCM_TAG_BYTES) return false
        for (i in SEAL_MAGIC.indices) {
            if (bytes[i] != SEAL_MAGIC[i]) return false
        }
        return bytes[SEAL_MAGIC.size] == SEAL_VERSION
    }

    private fun aad(targetPath: Path): ByteArray =
        "$FORMAT_V2|${targetPath.fileName}".encodeToByteArray()

    private fun keyFilePath(targetPath: Path): Path {
        val parent = targetPath.parent ?: targetPath.toAbsolutePath().parent
        return parent.resolve(".${targetPath.fileName}.key")
    }

    private fun loadOrCreateKeyBytes(targetPath: Path): ByteArray {
        val keyPath = keyFilePath(targetPath)
        if (Files.isRegularFile(keyPath, LinkOption.NOFOLLOW_LINKS)) {
            return loadExistingKeyBytes(keyPath)
                ?: throw IllegalStateException("Master head custody key file is unreadable or corrupt")
        }
        val keyBytes = ByteArray(AES_KEY_BYTES).also(secureRandom::nextBytes)
        val dpapiWrapped = dpapiProtectOrNull(keyBytes)
        val keyEnvelope = try {
            val mode: Byte
            val body: ByteArray
            if (dpapiWrapped != null) {
                mode = KEY_MODE_DPAPI
                body = dpapiWrapped
            } else {
                mode = KEY_MODE_RAW
                body = keyBytes
            }
            ByteArray(KEY_FILE_MAGIC.size + 1 + body.size).also { out ->
                KEY_FILE_MAGIC.copyInto(out, 0)
                out[KEY_FILE_MAGIC.size] = mode
                body.copyInto(out, KEY_FILE_MAGIC.size + 1)
            }
        } finally {
            dpapiWrapped?.fill(0)
        }
        try {
            writeOwnerOnlyAtomic(keyPath, keyEnvelope)
        } catch (failure: Throwable) {
            keyBytes.fill(0)
            throw failure
        } finally {
            keyEnvelope.fill(0)
        }
        return keyBytes
    }

    private fun loadExistingKeyBytes(keyPath: Path): ByteArray? {
        if (!Files.isRegularFile(keyPath, LinkOption.NOFOLLOW_LINKS)) return null
        val raw = runCatching { Files.readAllBytes(keyPath) }.getOrNull() ?: return null
        return try {
            if (raw.size <= KEY_FILE_MAGIC.size + 1) return null
            for (i in KEY_FILE_MAGIC.indices) {
                if (raw[i] != KEY_FILE_MAGIC[i]) return null
            }
            val mode = raw[KEY_FILE_MAGIC.size]
            val body = raw.copyOfRange(KEY_FILE_MAGIC.size + 1, raw.size)
            try {
                when (mode) {
                    KEY_MODE_RAW -> if (body.size == AES_KEY_BYTES) body.copyOf() else null
                    KEY_MODE_DPAPI -> {
                        val unwrapped = dpapiUnprotect(body)
                        if (unwrapped.size == AES_KEY_BYTES) {
                            unwrapped
                        } else {
                            unwrapped.fill(0)
                            null
                        }
                    }
                    else -> null
                }
            } finally {
                body.fill(0)
            }
        } catch (_: Exception) {
            null
        } finally {
            raw.fill(0)
        }
    }

    private fun sealPayload(plain: ByteArray, targetPath: Path): ByteArray {
        val keyBytes = loadOrCreateKeyBytes(targetPath)
        try {
            val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BYTES * 8, iv))
            cipher.updateAAD(aad(targetPath))
            val ciphertext = cipher.doFinal(plain)
            val out = ByteArray(SEAL_HEADER_BYTES + iv.size + ciphertext.size)
            SEAL_MAGIC.copyInto(out, 0)
            out[SEAL_MAGIC.size] = SEAL_VERSION
            iv.copyInto(out, SEAL_HEADER_BYTES)
            ciphertext.copyInto(out, SEAL_HEADER_BYTES + iv.size)
            return out
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun openPayload(sealed: ByteArray, targetPath: Path): ByteArray? {
        if (!isSealedV2(sealed)) return null
        val keyBytes = loadExistingKeyBytes(keyFilePath(targetPath)) ?: return null
        return try {
            val iv = sealed.copyOfRange(SEAL_HEADER_BYTES, SEAL_HEADER_BYTES + GCM_IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BYTES * 8, iv))
            cipher.updateAAD(aad(targetPath))
            cipher.doFinal(sealed, SEAL_HEADER_BYTES + GCM_IV_BYTES, sealed.size - SEAL_HEADER_BYTES - GCM_IV_BYTES)
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun isWindows(): Boolean =
        System.getProperty("os.name")?.startsWith("Windows", ignoreCase = true) == true

    private fun dpapiProtectOrNull(plain: ByteArray): ByteArray? {
        if (!isWindows()) return null
        return runCatching {
            val clazz = Class.forName("com.sun.jna.platform.win32.Crypt32Util")
            val method = clazz.getMethod("cryptProtectData", ByteArray::class.java)
            method.invoke(null, plain) as ByteArray
        }.getOrNull()
    }

    private fun dpapiUnprotect(protectedBytes: ByteArray): ByteArray {
        val clazz = Class.forName("com.sun.jna.platform.win32.Crypt32Util")
        val method = clazz.getMethod("cryptUnprotectData", ByteArray::class.java)
        return method.invoke(null, protectedBytes) as ByteArray
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val AES_KEY_BYTES = 32
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BYTES = 16
        const val SEAL_VERSION: Byte = 2
        const val KEY_MODE_RAW: Byte = 1
        const val KEY_MODE_DPAPI: Byte = 2
        const val FORMAT_V1 = "ukkera.master-head-custody/v1"
        const val FORMAT_V2 = "ukkera.master-head-custody/v2"
        val SEAL_MAGIC: ByteArray = byteArrayOf('U'.code.toByte(), 'K'.code.toByte(), 'H'.code.toByte(), 'C'.code.toByte())
        val KEY_FILE_MAGIC: ByteArray = byteArrayOf('U'.code.toByte(), 'K'.code.toByte(), 'H'.code.toByte(), 'K'.code.toByte())
        const val SEAL_HEADER_BYTES = 5
    }
}

public actual fun createPlatformMasterHeadCustody(namespaceKey: String): LocalMasterHeadCustody {
    val safeNs = namespaceKey.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }
    val baseDir = File(System.getProperty("java.io.tmpdir") ?: ".", "ukkera-pos-custody")
    val userHome = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
    val dir = if (userHome != null) File(File(userHome, ".ukkera-pos"), "custody") else baseDir
    return FileLocalMasterHeadCustody(File(dir, "head-custody-$safeNs.dat"))
}
