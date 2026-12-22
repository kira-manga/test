package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBusinessType
import java.io.File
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
import java.util.Base64
import java.util.EnumSet
import java.util.UUID

private const val SECRET_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
private val secureRandom = SecureRandom()

internal actual fun generateRandomInternalSecret(length: Int): CharArray {
    val n = length.coerceAtLeast(24)
    val bytes = ByteArray(n)
    secureRandom.nextBytes(bytes)
    return CharArray(n) { idx ->
        val unsigned = bytes[idx].toInt() and 0xFF
        SECRET_ALPHABET[unsigned % SECRET_ALPHABET.length]
    }.also { bytes.fill(0) }
}

/**
 * File-backed owner-only (`0600` on POSIX, owner-only DACL on Windows NTFS) Master head custody.
 * Creates the staging file with restrictive owner-only permissions BEFORE writing secret bytes
 * (zero TOCTOU window) and atomically replaces the target file.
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
            val targetPath = file.toPath().toAbsolutePath().normalize()
            val parent = targetPath.parent
            if (parent != null) {
                ensureOwnerOnlyDirectory(parent)
            }
            val secretBytes = String(headSecret).encodeToByteArray()
            val encodedSecret = try {
                Base64.getEncoder().encodeToString(secretBytes)
            } finally {
                secretBytes.fill(0)
            }
            val lines = listOf(
                FORMAT_V1,
                sanitize(headLogin),
                encodedSecret,
                sanitize(profile.branchName),
                profile.businessType.name,
                sanitize(profile.currencyCode),
                sanitize(profile.taxRatePercent),
                sanitize(profile.ownerLogin),
                sanitize(profile.ownerDisplayName),
            )
            val bytes = lines.joinToString("\n", postfix = "\n").encodeToByteArray()
            val tmpPath = (parent ?: targetPath.toAbsolutePath().parent)
                .resolve(".${targetPath.fileName}.${UUID.randomUUID()}.tmp")
            try {
                createOwnerOnlyFile(tmpPath)
                Files.write(tmpPath, bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)
                try {
                    Files.move(tmpPath, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: Exception) {
                    Files.move(tmpPath, targetPath, StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                bytes.fill(0)
                runCatching { Files.deleteIfExists(tmpPath) }
            }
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

    override fun clear() {
        withSetupLock(lock) {
            runCatching { Files.deleteIfExists(file.toPath()) }
        }
    }

    private fun isPosixSupported(): Boolean =
        runCatching { FileSystems.getDefault().supportedFileAttributeViews().contains("posix") }.getOrDefault(false)

    private fun ensureOwnerOnlyDirectory(dir: Path) {
        if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) return
        if (isPosixSupported()) {
            Files.createDirectories(dir, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        } else {
            Files.createDirectories(dir)
            applyWindowsOwnerOnlyAcl(dir)
        }
    }

    private fun createOwnerOnlyFile(path: Path) {
        if (isPosixSupported()) {
            Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        } else {
            Files.createFile(path)
            applyWindowsOwnerOnlyAcl(path)
        }
    }

    private fun applyWindowsOwnerOnlyAcl(path: Path) {
        runCatching {
            val view = Files.getFileAttributeView(path, AclFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS)
                ?: return
            val owner = view.owner
            val ownerEntry = AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(owner)
                .setPermissions(EnumSet.allOf(AclEntryPermission::class.java))
                .build()
            view.acl = listOf(ownerEntry)
        }
    }

    private data class Payload(
        val headLogin: String,
        val secret: CharArray,
        val profile: LocalMasterQuickBranchProfile,
    )

    private fun readPayloadLocked(): Payload? {
        val path = file.toPath()
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null
        val bytes = runCatching { Files.readAllBytes(path) }.getOrNull() ?: return null
        return try {
            val lines = bytes.decodeToString(throwOnInvalidSequence = true).trimEnd('\n').split('\n')
            if (lines.size < 9 || lines[0] != FORMAT_V1) return null
            val decodedBytes = Base64.getDecoder().decode(lines[2])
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
        } catch (_: Exception) {
            null
        } finally {
            bytes.fill(0)
        }
    }

    private fun sanitize(value: String): String =
        value.replace('\n', ' ').replace('\r', ' ').trim()

    private companion object {
        const val FORMAT_V1 = "ukkera.master-head-custody/v1"
    }
}

public actual fun createPlatformMasterHeadCustody(namespaceKey: String): LocalMasterHeadCustody {
    val safeNs = namespaceKey.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }
    val baseDir = File(System.getProperty("java.io.tmpdir") ?: ".", "ukkera-pos-custody")
    val userHome = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
    val dir = if (userHome != null) File(File(userHome, ".ukkera-pos"), "custody") else baseDir
    return FileLocalMasterHeadCustody(File(dir, "head-custody-$safeNs.dat"))
}
