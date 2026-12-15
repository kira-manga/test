package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.database.CompactedArchiveSegmentV1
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
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
                check(directory.isDirectory || directory.mkdirs())
                val name = "seg-${installationId.value}-${segment.authority.epoch.value}-${segment.firstSequence}-${segment.lastSequence}.json"
                val target = File(directory, name)
                val temp = File(directory, ".tmp-$name-${DomainId.random().value}")
                val encoded = json.encodeToString(CompactedArchiveSegmentV1.serializer(), segment).encodeToByteArray()
                try {
                    FileOutputStream(temp).use { fos ->
                        fos.write(encoded)
                        fos.flush()
                        fos.fd.sync()
                    }
                    try {
                        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    } catch (_: Exception) {
                        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    }
                    true
                } catch (e: Exception) {
                    runCatching { temp.delete() }
                    false
                }
            } catch (_: Exception) {
                false
            }
        }

    override suspend fun highestArchivedSequence(installationId: DomainId, authorityEpoch: Long): Long? =
        withContext(Dispatchers.IO) {
            if (!directory.isDirectory) return@withContext null
            val prefix = "seg-${installationId.value}-$authorityEpoch-"
            var highest: Long? = null
            directory.listFiles()?.forEach { file ->
                if (!file.isFile || !file.name.startsWith(prefix) || !file.name.endsWith(".json")) return@forEach
                val segment = runCatching {
                    val decoded = json.decodeFromString(CompactedArchiveSegmentV1.serializer(), file.readText())
                    decoded.verifyAndDecompress()
                    decoded
                }.getOrNull() ?: return@forEach
                if (segment.authority.epoch.value == authorityEpoch) {
                    if (highest == null || segment.lastSequence > highest!!) {
                        highest = segment.lastSequence
                    }
                }
            }
            highest
        }
}
