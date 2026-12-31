package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.database.CompactedArchiveSegmentV1
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.recovery.store.FileMasterBackupVault
import com.ukkera.pos.recovery.store.FileMasterRestoreTarget
import com.ukkera.pos.recovery.store.FileMasterStateSnapshot
import com.ukkera.pos.recovery.store.JcaSqliteHeldCandidateMigrationRunner
import com.ukkera.pos.recovery.store.MasterBackupKeyCustody
import com.ukkera.pos.recovery.store.MasterBackupVault
import com.ukkera.pos.recovery.store.MasterHeldCandidateMigrationRunner
import com.ukkera.pos.recovery.store.MasterRestoreTarget
import com.ukkera.pos.recovery.store.MasterStateBackupConfiguration
import com.ukkera.pos.recovery.store.MasterStateCaptureFacts
import com.ukkera.pos.recovery.store.MasterStateSnapshot
import com.ukkera.pos.types.DomainId
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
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
import java.util.EnumSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Shared Android/desktop file composition. Directories come from the platform's own owner-only
 * application storage; the restore directory must be separate from the live Master database.
 */
public class JcaLocalSetupMasterBackups(
    override val keys: MasterBackupKeyCustody,
    archiveDirectory: File,
    private val captureDirectory: File,
    restoreDirectory: File,
    override val configuration: MasterStateBackupConfiguration = MasterStateBackupConfiguration(),
) : LocalSetupMasterBackups {
    override val vault: MasterBackupVault = FileMasterBackupVault(archiveDirectory)
    override val restoreTarget: MasterRestoreTarget = FileMasterRestoreTarget(restoreDirectory)
    override val migrationRunner: MasterHeldCandidateMigrationRunner =
        JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirectory)
    override val compactedArchives: LocalCompactedArchiveCustody =
        JcaFileCompactedArchiveCustody(File(archiveDirectory, "compacted-segments"))

    init {
        val restore = restoreDirectory.absoluteFile.normalize()
        require(restore != archiveDirectory.absoluteFile.normalize() && restore != captureDirectory.absoluteFile.normalize())
    }

    override suspend fun capture(master: LocalSetupMaster): MasterStateSnapshot {
        val file = withContext(Dispatchers.IO) {
            check(captureDirectory.isDirectory || captureDirectory.mkdirs())
            // Leftover copies from an interrupted capture are private, never reused.
            captureDirectory.listFiles()?.filter { it.name.startsWith(PREFIX) }?.forEach { it.delete() }
            File(captureDirectory, PREFIX + DomainId.random().value + ".db").absoluteFile
        }
        try {
            val captured = checkNotNull(master.captureFullStateSnapshot(file.path)) { "Master capture unavailable" }
            val (schema, identity) = FileMasterStateSnapshot.readSchema(file)
            check(schema == captured.schemaVersion && identity == captured.roomIdentityHash)
            val (bytes, sha256) = FileMasterStateSnapshot.measure(file)
            return FileMasterStateSnapshot(file, MasterStateCaptureFacts(captured.scope.organizationId,
                captured.scope.companyId, captured.scope.branchId, captured.installationId, captured.schemaVersion,
                captured.roomIdentityHash, captured.historyGeneration, captured.historyRecordDigest.value, bytes, sha256))
        } catch (failure: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
            throw failure
        }
    }

    override fun toString(): String = "JcaLocalSetupMasterBackups([REDACTED])"

    private companion object { const val PREFIX = "capture-" }
}

/**
 * Atomic, fsynced file store for sealed [CompactedArchiveSegmentV1] artifacts (#730 / Decision #6).
 * Every persisted segment is verified via [CompactedArchiveSegmentV1.verifyAndDecompress] before
 * advancing [highestArchivedSequence].
 */
public class JcaFileCompactedArchiveCustody(
    private val directory: File,
) : LocalCompactedArchiveCustody {
    private val json: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    override suspend fun persist(installationId: DomainId, segment: CompactedArchiveSegmentV1): Boolean =
        withContext(Dispatchers.IO) {
            try {
                // Verify segment integrity before writing to disk.
                segment.verifyAndDecompress()
                val dirPath = directory.toPath().toAbsolutePath().normalize()
                ensureOwnerOnlyDirectory(dirPath)
                val name = "seg-${installationId.value}-${segment.authority.epoch.value}-${segment.firstSequence}-${segment.lastSequence}.json"
                val targetPath = dirPath.resolve(name)
                val tempPath = dirPath.resolve(".tmp-$name-${DomainId.random().value}")
                val encoded = json.encodeToString(CompactedArchiveSegmentV1.serializer(), segment).encodeToByteArray()
                if (encoded.size !in 1..MAX_SEGMENT_BYTES) {
                    PosDiag.warn(
                        component = "setup.compacted_archive",
                        event = "persist_segment_size_exceeded",
                        fields = mapOf("bytes" to encoded.size.toString(), "maxBytes" to MAX_SEGMENT_BYTES.toString()),
                    )
                    return@withContext false
                }
                try {
                    createOwnerOnlyFile(tempPath)
                    FileChannel.open(tempPath, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { ch ->
                        val buf = ByteBuffer.wrap(encoded)
                        while (buf.hasRemaining()) ch.write(buf)
                        ch.force(true)
                    }
                    try {
                        Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    } catch (unsupported: AtomicMoveNotSupportedException) {
                        PosDiag.warn(
                            component = "setup.compacted_archive",
                            event = "atomic_move_unsupported_fallback",
                            fields = mapOf("file" to name),
                            error = unsupported,
                        )
                        Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING)
                    }
                    runCatching {
                        FileChannel.open(dirPath, StandardOpenOption.READ).use { dirCh ->
                            dirCh.force(true)
                        }
                    }.onFailure { failure ->
                        PosDiag.warn(
                            component = "setup.compacted_archive",
                            event = "persist_dir_fsync_failed",
                            fields = mapOf("file" to name),
                            error = failure,
                        )
                    }
                    true
                } catch (cancelled: CancellationException) {
                    runCatching { Files.deleteIfExists(tempPath) }
                    throw cancelled
                } catch (failure: Exception) {
                    runCatching { Files.deleteIfExists(tempPath) }
                    PosDiag.warn(
                        component = "setup.compacted_archive",
                        event = "persist_write_failed",
                        fields = mapOf("file" to name),
                        error = failure,
                    )
                    false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                PosDiag.warn(
                    component = "setup.compacted_archive",
                    event = "persist_failed",
                    error = failure,
                )
                false
            }
        }

    override suspend fun highestArchivedSequence(installationId: DomainId, authorityEpoch: Long): Long? =
        withContext(Dispatchers.IO) {
            val dirPath = directory.toPath().toAbsolutePath().normalize()
            if (!Files.isDirectory(dirPath, LinkOption.NOFOLLOW_LINKS)) return@withContext null
            val prefix = "seg-${installationId.value}-$authorityEpoch-"
            var highest: Long? = null
            val entries = try {
                Files.newDirectoryStream(dirPath).use { stream -> stream.toList() }
            } catch (failure: Exception) {
                PosDiag.warn(
                    component = "setup.compacted_archive",
                    event = "list_directory_failed",
                    error = failure,
                )
                return@withContext null
            }
            for (path in entries) {
                val fileName = path.fileName?.toString() ?: continue
                if (!fileName.startsWith(prefix) || !fileName.endsWith(".json")) continue
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    PosDiag.warn(
                        component = "setup.compacted_archive",
                        event = "skip_non_regular_segment",
                        fields = mapOf("file" to fileName),
                    )
                    continue
                }
                val size = runCatching { Files.size(path) }.getOrNull() ?: continue
                if (size !in 1L..MAX_SEGMENT_BYTES.toLong()) {
                    PosDiag.warn(
                        component = "setup.compacted_archive",
                        event = "skip_oversized_segment",
                        fields = mapOf("file" to fileName, "bytes" to size.toString()),
                    )
                    continue
                }
                val segment = try {
                    val raw = Files.readAllBytes(path)
                    if (raw.size !in 1..MAX_SEGMENT_BYTES) continue
                    val decoded = json.decodeFromString(
                        CompactedArchiveSegmentV1.serializer(),
                        raw.decodeToString(throwOnInvalidSequence = true),
                    )
                    decoded.verifyAndDecompress()
                    decoded
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    PosDiag.warn(
                        component = "setup.compacted_archive",
                        event = "segment_verify_failed",
                        fields = mapOf("file" to fileName),
                        error = failure,
                    )
                    null
                } ?: continue
                if (segment.authority.epoch.value == authorityEpoch) {
                    if (highest == null || segment.lastSequence > highest) {
                        highest = segment.lastSequence
                    }
                }
            }
            highest
        }

    private fun isPosixSupported(): Boolean =
        FileSystems.getDefault().supportedFileAttributeViews().contains("posix")

    private fun ensureOwnerOnlyDirectory(dir: Path) {
        if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            check(Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
                "Compacted archive directory is not a real directory: ${dir.fileName}"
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
            ?: return
        val owner = view.owner
        val ownerEntry = AclEntry.newBuilder()
            .setType(AclEntryType.ALLOW)
            .setPrincipal(owner)
            .setPermissions(EnumSet.allOf(AclEntryPermission::class.java))
            .build()
        view.acl = listOf(ownerEntry)
    }

    private companion object {
        const val MAX_SEGMENT_BYTES = 16 * 1024 * 1024
    }
}
