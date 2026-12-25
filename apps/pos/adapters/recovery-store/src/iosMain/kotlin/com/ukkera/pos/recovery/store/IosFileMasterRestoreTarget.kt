@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ukkera.pos.recovery.store

import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.rename
import platform.posix.rmdir
import platform.posix.unlink

/**
 * Isolated iOS restore directory (`candidate/`, `quarantine/`, `.stage-<id>`), separate from the
 * live Master Room database and marked with verified `NSURLIsExcludedFromBackupKey`.
 */
public class IosFileMasterRestoreTarget(
    private val directoryPath: String,
) : MasterRestoreTarget, MasterHeldCandidateReceiptInspector {
    init { require(directoryPath.startsWith("/")) { "Restore directory must be absolute" } }

    override suspend fun condition(): MasterRestoreTargetCondition = iosIo { inspectCondition() }

    override suspend fun readUnreceiptedHeldCandidateRecord(): ByteArray? = iosIo {
        if (!iosIsDirectory(directoryPath)) return@iosIo null
        val names = listIosDirectoryNames(directoryPath)
        val recognizedTop = names.all { name ->
            iosIsDirectory("$directoryPath/$name") && (name == CANDIDATE || name == QUARANTINE)
        }
        if (!recognizedTop) return@iosIo null
        val candidateDir = "$directoryPath/$CANDIDATE"
        if (!iosIsDirectory(candidateDir)) return@iosIo null
        val dbPath = "$candidateDir/$DATABASE"
        val heldPath = "$candidateDir/$HELD"
        val receiptPath = "$candidateDir/$MIGRATION_RECORD_FILE"
        val commitPath = "$candidateDir/${IosSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE}"
        if (!iosIsRegularFile(dbPath) || !iosIsRegularFile(heldPath) ||
            (iosPathExists(receiptPath) && !iosPathExists(commitPath))
        ) {
            return@iosIo null
        }
        val size = iosFileSize(heldPath)
        if (size !in 1L..MAX_HELD_RECORD_BYTES) return@iosIo null
        readIosFileBytes(heldPath, MAX_HELD_RECORD_BYTES.toInt())
    }

    override suspend fun abandonedStageIds(): List<String> = iosIo {
        if (!iosIsDirectory(directoryPath)) return@iosIo emptyList()
        listIosDirectoryNames(directoryPath)
            .filter { it.startsWith(STAGE_PREFIX) && iosIsDirectory("$directoryPath/$it") }
            .map { it.removePrefix(STAGE_PREFIX) }
            .sorted()
    }

    override suspend fun quarantineAbandonedStages(): List<String> = iosIo {
        if (inspectCondition() != MasterRestoreTargetCondition.ABANDONED_STAGE) return@iosIo emptyList()
        val stages = listIosDirectoryNames(directoryPath)
            .filter { it.startsWith(STAGE_PREFIX) && iosIsDirectory("$directoryPath/$it") }
            .sorted()
        if (stages.isEmpty()) return@iosIo emptyList()
        val quarantineRoot = "$directoryPath/$QUARANTINE"
        ensureIosPrivateDirectory(quarantineRoot)
        val moved = mutableListOf<String>()
        for (stageName in stages) {
            val stagePath = "$directoryPath/$stageName"
            val stageId = stageName.removePrefix(STAGE_PREFIX).ifBlank { "unknown" }
            val refusalPath = "$stagePath/refusal.txt"
            if (!iosPathExists(refusalPath)) {
                writeIosPrivateFileAtomic(
                    refusalPath,
                    (INTERRUPTED_STAGE_MARKER + "\n").encodeToByteArray(),
                    replaceExisting = false,
                )
            }
            var n = 0
            var targetName: String
            var targetPath: String
            do {
                targetName = "$stageId-interrupted-${n++}"
                targetPath = "$quarantineRoot/$targetName"
            } while (iosPathExists(targetPath))
            check(rename(stagePath, targetPath) == 0) { "Failed to quarantine abandoned stage (errno=$errno)" }
            syncIosDirectory(quarantineRoot)
            syncIosDirectory(directoryPath)
            moved += targetName
        }
        moved
    }

    private fun inspectCondition(): MasterRestoreTargetCondition {
        if (!iosPathExists(directoryPath)) return MasterRestoreTargetCondition.FRESH
        if (!iosIsDirectory(directoryPath)) return MasterRestoreTargetCondition.OCCUPIED
        val names = listIosDirectoryNames(directoryPath)
        if (names.isEmpty()) return MasterRestoreTargetCondition.FRESH
        val nameSet = names.toSet()
        if (nameSet == setOf(QUARANTINE) && iosIsDirectory("$directoryPath/$QUARANTINE")) {
            return MasterRestoreTargetCondition.QUARANTINED
        }
        val hasCandidate = CANDIDATE in nameSet
        val onlyQuarantineAndStages = !hasCandidate && names.all { name ->
            (name == QUARANTINE && iosIsDirectory("$directoryPath/$name")) ||
                (name.startsWith(STAGE_PREFIX) && iosIsDirectory("$directoryPath/$name"))
        }
        val hasStage = names.any { it.startsWith(STAGE_PREFIX) && iosIsDirectory("$directoryPath/$it") }
        return if (onlyQuarantineAndStages && hasStage) {
            MasterRestoreTargetCondition.ABANDONED_STAGE
        } else {
            MasterRestoreTargetCondition.OCCUPIED
        }
    }

    override suspend fun beginStage(backupId: DomainId): MasterRestoreStage = iosIo {
        ensureIosPrivateDirectory(directoryPath)
        val stagePath = "$directoryPath/$STAGE_PREFIX${backupId.value}"
        check(!iosPathExists(stagePath))
        ensureIosPrivateDirectory(stagePath)
        val dbPath = "$stagePath/$DATABASE"
        val fd = openNoFollowCreateExclusive(dbPath)
        try {
            excludeIosPathFromBackup(dbPath)
        } catch (failure: Throwable) {
            close(fd)
            unlink(dbPath)
            rmdir(stagePath)
            throw failure
        }
        object : MasterRestoreStage {
            private var fdClosed = false

            private fun closeFdChecked() {
                if (!fdClosed) {
                    fdClosed = true
                    check(close(fd) == 0) { "close failed on restore stage (errno=$errno)" }
                }
            }

            private fun closeFdBestEffort() {
                if (!fdClosed) {
                    fdClosed = true
                    close(fd)
                }
            }

            private fun finishWrite() {
                if (!fdClosed) {
                    try {
                        check(fsync(fd) == 0) { "fsync failed on restore stage (errno=$errno)" }
                        closeFdChecked()
                    } catch (failure: Throwable) {
                        closeFdBestEffort()
                        throw failure
                    }
                }
            }

            override suspend fun append(bytes: ByteArray) = iosIo {
                check(!fdClosed)
                writeAllToFd(fd, bytes)
            }

            override suspend fun observe(): MasterRestoredObservation {
                iosIo { finishWrite() }
                val (bytes, sha) = IosFileMasterStateSnapshot.measure(dbPath)
                return iosIo {
                    var integrity = false
                    var version = -1
                    var identity = ""
                    try {
                        openIosImmutableReadOnly(dbPath).use { conn ->
                            integrity = conn.queryText("PRAGMA integrity_check") == "ok"
                            version = conn.queryLong("PRAGMA main.user_version").toInt()
                            identity = conn.queryText("SELECT identity_hash FROM room_master_table WHERE id=42")
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        // Leave default unverified observation values so caller quarantines cleanly.
                    }
                    MasterRestoredObservation(bytes, sha, integrity, version, identity)
                }
            }

            override suspend fun installHeld(heldRecord: ByteArray) = iosIo {
                finishWrite()
                writeIosPrivateFileAtomic("$stagePath/$HELD", heldRecord, replaceExisting = false)
                val candidatePath = "$directoryPath/$CANDIDATE"
                check(!iosPathExists(candidatePath)) { "Held candidate already exists" }
                excludeIosPathFromBackup(stagePath)
                check(rename(stagePath, candidatePath) == 0) { "Failed to promote HELD candidate (errno=$errno)" }
                syncIosDirectory(directoryPath)
            }

            override suspend fun quarantine(reason: MasterRestoreRefusal) = iosIo {
                try {
                    finishWrite()
                } catch (cancelled: CancellationException) {
                    closeFdBestEffort()
                    throw cancelled
                } catch (_: Throwable) {
                    // Best-effort flush before quarantining refused stage bytes.
                }
                closeFdBestEffort()
                writeIosPrivateFileAtomic("$stagePath/refusal.txt", (reason.name + "\n").encodeToByteArray(), replaceExisting = true)
                val quarantineRoot = "$directoryPath/$QUARANTINE"
                ensureIosPrivateDirectory(quarantineRoot)
                var n = 0
                var targetPath: String
                do {
                    targetPath = "$quarantineRoot/${backupId.value}-${n++}"
                } while (iosPathExists(targetPath))
                check(rename(stagePath, targetPath) == 0) { "Failed to move stage to quarantine (errno=$errno)" }
                syncIosDirectory(quarantineRoot)
                syncIosDirectory(directoryPath)
            }

            override suspend fun abort() = iosIo {
                closeFdBestEffort()
                if (iosIsRegularFile(dbPath) && iosFileSize(dbPath) == 0L) {
                    unlink(dbPath)
                }
                if (iosIsDirectory(stagePath) && listIosDirectoryNames(stagePath).isEmpty()) {
                    rmdir(stagePath)
                }
                syncIosDirectory(directoryPath)
            }
        }
    }

    override fun toString(): String = "IosFileMasterRestoreTarget([REDACTED])"

    public companion object {
        public const val CANDIDATE: String = "candidate"
        public const val DATABASE: String = "master.db"
        public const val HELD: String = "held.json"
        public const val QUARANTINE: String = "quarantine"
        public const val STAGE_PREFIX: String = ".stage-"
        public const val MIGRATION_RECORD_FILE: String = "migration-record.json"
        private const val INTERRUPTED_STAGE_MARKER: String = "INTERRUPTED_STAGE_QUARANTINED"
        private const val MAX_HELD_RECORD_BYTES: Long = 1024L * 1024L
    }
}
