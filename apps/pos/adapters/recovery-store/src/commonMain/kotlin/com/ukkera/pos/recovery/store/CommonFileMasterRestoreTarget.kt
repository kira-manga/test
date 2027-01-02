package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException

internal interface RestoreStageWriter {
    fun write(bytes: ByteArray)
    fun syncAndClose()
    fun closeBestEffort()
}

internal interface RestoreTargetFileOps {
    suspend fun <T> runIo(block: () -> T): T
    fun rootExists(): Boolean
    fun rootIsDirectory(): Boolean
    fun listRootEntryNames(): List<String>?
    fun childExists(vararg segments: String): Boolean
    fun childIsDirectory(vararg segments: String): Boolean
    fun childIsRegularFile(vararg segments: String): Boolean
    fun confirmChildAbsentNoFollow(vararg segments: String): Boolean
    fun childFileSize(vararg segments: String): Long
    fun readChildBytes(maxBytes: Int, vararg segments: String): ByteArray
    fun ensurePrivateDirectory(vararg segments: String)
    fun writeChildAtomic(bytes: ByteArray, replaceExisting: Boolean, vararg segments: String)
    fun durableRename(sourceSegments: List<String>, targetSegments: List<String>, replaceExisting: Boolean)
    fun openStageWriter(stageName: String, dbName: String): RestoreStageWriter
    suspend fun measureStageDatabase(stageName: String, dbName: String): Pair<Long, String>
    fun openStageDatabaseImmutableReadOnly(stageName: String, dbName: String): SQLiteConnection
    fun abortStage(stageName: String, dbName: String)
}

/**
 * Shared restore-target state machine (`FRESH` / `QUARANTINED` / `ABANDONED_STAGE` / `OCCUPIED`),
 * unreceipted HELD candidate inspection (including `.migration-cleanup-pending`), abandoned-stage
 * quarantine, and staged restore verification with `PRAGMA trusted_schema=OFF`.
 */
internal class CommonFileMasterRestoreTarget(
    private val ops: RestoreTargetFileOps,
    private val interruptedStageMarker: String,
    private val maxHeldRecordBytes: Long,
) : MasterRestoreTarget, MasterHeldCandidateReceiptInspector {

    override suspend fun condition(): MasterRestoreTargetCondition = ops.runIo { inspectCondition() }

    override suspend fun readUnreceiptedHeldCandidateRecord(): ByteArray? = ops.runIo {
        if (!ops.rootIsDirectory()) return@runIo null
        val topEntries = ops.listRootEntryNames() ?: return@runIo null
        // Allow only the candidate directory (plus optional prior quarantine directory) at root.
        val recognizedTop = topEntries.all { name ->
            ops.childIsDirectory(name) && (name == CANDIDATE || name == QUARANTINE)
        }
        if (!recognizedTop) return@runIo null
        if (!ops.childIsDirectory(CANDIDATE)) return@runIo null
        val commitPositivelyAbsent = ops.confirmChildAbsentNoFollow(CANDIDATE, MIGRATION_COMMIT_FILE)
        val cleanupPendingPositivelyAbsent = ops.confirmChildAbsentNoFollow(CANDIDATE, MIGRATION_CLEANUP_PENDING_FILE)
        // Eligible for recovery when receipt is not yet published OR commit-marker / cleanup-pending
        // removal has not been positively confirmed absent (#206, #54).
        if (!ops.childIsRegularFile(CANDIDATE, DATABASE) ||
            !ops.childIsRegularFile(CANDIDATE, HELD) ||
            (ops.childExists(CANDIDATE, MIGRATION_RECORD_FILE) &&
                commitPositivelyAbsent &&
                cleanupPendingPositivelyAbsent)
        ) {
            return@runIo null
        }
        if (ops.childFileSize(CANDIDATE, HELD) !in 1L..maxHeldRecordBytes) return@runIo null
        ops.readChildBytes(maxHeldRecordBytes.toInt(), CANDIDATE, HELD)
    }

    override suspend fun abandonedStageIds(): List<String> = ops.runIo {
        if (!ops.rootIsDirectory()) return@runIo emptyList()
        (ops.listRootEntryNames() ?: return@runIo emptyList())
            .filter { it.startsWith(STAGE_PREFIX) && ops.childIsDirectory(it) }
            .map { it.removePrefix(STAGE_PREFIX) }
            .sorted()
    }

    override suspend fun quarantineAbandonedStages(): List<String> = ops.runIo {
        if (inspectCondition() != MasterRestoreTargetCondition.ABANDONED_STAGE) return@runIo emptyList()
        val stages = (ops.listRootEntryNames() ?: return@runIo emptyList())
            .filter { it.startsWith(STAGE_PREFIX) && ops.childIsDirectory(it) }
            .sorted()
        if (stages.isEmpty()) return@runIo emptyList()
        ops.ensurePrivateDirectory(QUARANTINE)
        val moved = mutableListOf<String>()
        for (stageName in stages) {
            val stageId = stageName.removePrefix(STAGE_PREFIX).ifBlank { "unknown" }
            if (!ops.childExists(stageName, REFUSAL_FILE)) {
                ops.writeChildAtomic(
                    bytes = (interruptedStageMarker + "\n").encodeToByteArray(),
                    replaceExisting = false,
                    stageName,
                    REFUSAL_FILE,
                )
            }
            var n = 0
            var targetName: String
            do { targetName = "$stageId-interrupted-${n++}" } while (ops.childExists(QUARANTINE, targetName))
            ops.durableRename(
                sourceSegments = listOf(stageName),
                targetSegments = listOf(QUARANTINE, targetName),
                replaceExisting = false,
            )
            moved += targetName
        }
        moved
    }

    private fun inspectCondition(): MasterRestoreTargetCondition {
        if (!ops.rootExists()) return MasterRestoreTargetCondition.FRESH
        if (!ops.rootIsDirectory()) return MasterRestoreTargetCondition.OCCUPIED
        val names = ops.listRootEntryNames() ?: return MasterRestoreTargetCondition.OCCUPIED
        if (names.isEmpty()) return MasterRestoreTargetCondition.FRESH
        val nameSet = names.toSet()
        if (nameSet == setOf(QUARANTINE) && ops.childIsDirectory(QUARANTINE)) {
            return MasterRestoreTargetCondition.QUARANTINED
        }
        val hasCandidate = CANDIDATE in nameSet
        val onlyQuarantineAndStages = !hasCandidate && names.all { name ->
            (name == QUARANTINE && ops.childIsDirectory(name)) ||
                (name.startsWith(STAGE_PREFIX) && ops.childIsDirectory(name))
        }
        val hasStage = names.any { it.startsWith(STAGE_PREFIX) && ops.childIsDirectory(it) }
        return if (onlyQuarantineAndStages && hasStage) {
            MasterRestoreTargetCondition.ABANDONED_STAGE
        } else {
            MasterRestoreTargetCondition.OCCUPIED
        }
    }

    override suspend fun beginStage(backupId: DomainId): MasterRestoreStage = ops.runIo {
        ops.ensurePrivateDirectory()
        val stageName = STAGE_PREFIX + backupId.value
        check(!ops.childExists(stageName))
        val writer = ops.openStageWriter(stageName, DATABASE)
        object : MasterRestoreStage {
            private var closed = false

            private fun close() {
                if (!closed) {
                    closed = true
                    writer.syncAndClose()
                }
            }

            override suspend fun append(bytes: ByteArray) = ops.runIo {
                check(!closed)
                writer.write(bytes)
            }

            override suspend fun observe(): MasterRestoredObservation {
                ops.runIo { close() }
                val (bytes, sha) = ops.measureStageDatabase(stageName, DATABASE)
                return ops.runIo {
                    var integrity = false
                    var version = -1
                    var identity = ""
                    try {
                        ops.openStageDatabaseImmutableReadOnly(stageName, DATABASE).use { conn ->
                            integrity = conn.queryText("PRAGMA integrity_check") == "ok"
                            version = conn.queryLong("PRAGMA main.user_version").toInt()
                            identity = conn.queryText("SELECT identity_hash FROM room_master_table WHERE id=42")
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Leave default unverified observation values so caller quarantines cleanly.
                    }
                    MasterRestoredObservation(bytes, sha, integrity, version, identity)
                }
            }

            override suspend fun installHeld(heldRecord: ByteArray) = ops.runIo {
                close()
                ops.writeChildAtomic(heldRecord, replaceExisting = false, stageName, HELD)
                ops.durableRename(
                    sourceSegments = listOf(stageName),
                    targetSegments = listOf(CANDIDATE),
                    replaceExisting = false,
                )
            }

            override suspend fun quarantine(reason: MasterRestoreRefusal) = ops.runIo {
                try {
                    close()
                } catch (cancelled: CancellationException) {
                    writer.closeBestEffort()
                    throw cancelled
                } catch (_: Exception) {
                    writer.closeBestEffort()
                }
                ops.writeChildAtomic(
                    bytes = (reason.name + "\n").encodeToByteArray(),
                    replaceExisting = true,
                    stageName,
                    REFUSAL_FILE,
                )
                ops.ensurePrivateDirectory(QUARANTINE)
                var n = 0
                var targetName: String
                do { targetName = "${backupId.value}-${n++}" } while (ops.childExists(QUARANTINE, targetName))
                ops.durableRename(
                    sourceSegments = listOf(stageName),
                    targetSegments = listOf(QUARANTINE, targetName),
                    replaceExisting = false,
                )
            }

            override suspend fun abort() = ops.runIo {
                try {
                    close()
                } catch (cancelled: CancellationException) {
                    writer.closeBestEffort()
                    throw cancelled
                } catch (_: Exception) {
                    writer.closeBestEffort()
                }
                ops.abortStage(stageName, DATABASE)
            }
        }
    }

    companion object {
        const val CANDIDATE: String = "candidate"
        const val QUARANTINE: String = "quarantine"
        const val DATABASE: String = "master.db"
        const val HELD: String = "held.json"
        const val STAGE_PREFIX: String = ".stage-"
        const val REFUSAL_FILE: String = "refusal.txt"
        const val MIGRATION_RECORD_FILE: String = "migration-record.json"
        const val MIGRATION_COMMIT_FILE: String = ".migration-commit.json"
        const val MIGRATION_CLEANUP_PENDING_FILE: String = ".migration-cleanup-pending"
    }
}
