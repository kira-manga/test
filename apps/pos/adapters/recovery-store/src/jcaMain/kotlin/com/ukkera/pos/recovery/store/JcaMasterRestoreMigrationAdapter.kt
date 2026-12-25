package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.types.DomainId
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Genuine SQLite-backed migration runner operating exclusively on a verified HELD restore
 * candidate inside [FileMasterRestoreTarget] (#54, #206, #428).
 *
 * Enforces `PRAGMA trusted_schema=OFF`, `PRAGMA journal_mode=WAL` (followed by verified
 * `PRAGMA main.wal_checkpoint(TRUNCATE)` with zero remaining `-wal`/`-shm` sidecars),
 * `PRAGMA synchronous=FULL`, `PRAGMA foreign_keys=ON`, exact source identity validation,
 * explicit step-by-step migrations (no no-op default), full target schema validation before
 * commit, `PRAGMA integrity_check=ok`, `PRAGMA foreign_key_check` empty, atomic
 * `migration-record.json` publication, and fail-closed platform directory durability sync.
 */
public class JcaSqliteHeldCandidateMigrationRunner private constructor(
    private val restoreDirectory: File,
    private val targetSchemaVersion: Int,
    private val targetRoomIdentityHash: String,
    private val supportedSourceIdentities: Map<Int, String>,
    private val applyStepSql: (SQLiteConnection, Int, Int) -> Unit,
    private val validateTargetSchema: (SQLiteConnection) -> Unit,
    private val directorySync: DirectorySync,
    private val beforeReceiptPublish: () -> Unit,
    private val beforeCommitCleanup: () -> Unit,
    private val confirmFileAbsent: (File) -> Boolean,
    private val durableRenameOverride: ((File, File, Boolean) -> Unit)?,
    private val durableDeleteOverride: ((File) -> Unit)?,
) : MasterHeldCandidateMigrationRunner, MasterMigrationPathCheck, MasterHeldCandidateMigrationReceiptRecovery {
    public constructor(
        restoreDirectory: File,
        targetSchemaVersion: Int,
        targetRoomIdentityHash: String,
        supportedSourceIdentities: Map<Int, String>,
        applyStepSql: (SQLiteConnection, Int, Int) -> Unit,
        validateTargetSchema: (SQLiteConnection) -> Unit,
        directorySync: DirectorySync = DEFAULT_PLATFORM_DIRECTORY_SYNC,
        beforeReceiptPublish: () -> Unit = {},
        beforeCommitCleanup: () -> Unit = {},
        confirmFileAbsent: (File) -> Boolean = { file ->
            java.nio.file.Files.notExists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
        },
    ) : this(
        restoreDirectory = restoreDirectory,
        targetSchemaVersion = targetSchemaVersion,
        targetRoomIdentityHash = targetRoomIdentityHash,
        supportedSourceIdentities = supportedSourceIdentities,
        applyStepSql = applyStepSql,
        validateTargetSchema = validateTargetSchema,
        directorySync = directorySync,
        beforeReceiptPublish = beforeReceiptPublish,
        beforeCommitCleanup = beforeCommitCleanup,
        confirmFileAbsent = confirmFileAbsent,
        durableRenameOverride = null,
        durableDeleteOverride = null,
    )

    private val usingDefaultDirectorySync: Boolean = directorySync === DEFAULT_PLATFORM_DIRECTORY_SYNC

    private fun performDurableRename(source: File, target: File, replaceExisting: Boolean) {
        val override = durableRenameOverride
        if (override != null) {
            override(source, target, replaceExisting)
        } else {
            publishDurableRename(
                source = source,
                target = target,
                replaceExisting = replaceExisting,
                directorySync = directorySync,
                usingDefaultDirectorySync = usingDefaultDirectorySync,
            )
        }
    }

    private fun performDurableDelete(target: File) {
        val override = durableDeleteOverride
        if (override != null) {
            override(target)
        } else {
            deleteDurableFile(
                target = target,
                directorySync = directorySync,
                usingDefaultDirectorySync = usingDefaultDirectorySync,
            )
        }
    }

    init {
        require(restoreDirectory.isAbsolute)
        require(targetSchemaVersion > 0)
        require(targetRoomIdentityHash.length == 32 && targetRoomIdentityHash.all(::lowerHexChar))
        require(supportedSourceIdentities.isNotEmpty())
        supportedSourceIdentities.forEach { (version, identity) ->
            require(version in 1..targetSchemaVersion)
            require(identity.length == 32 && identity.all(::lowerHexChar))
        }
        require(supportedSourceIdentities[targetSchemaVersion] == targetRoomIdentityHash)
    }

    override fun supportsMigration(fromSchemaVersion: Int, toSchemaVersion: Int): Boolean {
        if (toSchemaVersion != targetSchemaVersion) return false
        if (fromSchemaVersion !in 1..toSchemaVersion) return false
        if (fromSchemaVersion !in supportedSourceIdentities) return false
        for (step in fromSchemaVersion until toSchemaVersion) {
            if (step !in supportedSourceIdentities || (step + 1) !in supportedSourceIdentities) return false
        }
        return true
    }

    override suspend fun migrateHeldCandidate(
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): MasterMigrationExecutionResult = withContext(Dispatchers.IO) {
        val (result, _) = executeStagedMigrationAndPublish(
            expectedRestoredSha256BeforeMigration = null,
            fromSchemaVersion = fromSchemaVersion,
            toSchemaVersion = toSchemaVersion,
            recordWriter = recordWriter,
            buildRecord = buildRecord,
        )
        result
    }

    override suspend fun recoverInterruptedMigrationReceipt(
        expectedSourceBackupId: DomainId,
        expectedApprovalId: DomainId,
        expectedAnchorDigestSha256: String,
        expectedRestoredSha256BeforeMigration: String,
        expectedPreservedPriorBackupId: String?,
        enforcePreservedPriorBackupId: Boolean,
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordReader: (ByteArray) -> MasterRestoreMigrationRecordV1,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): MasterRestoreMigrationRecordV1 = withContext(Dispatchers.IO) {
        if (!supportsMigration(fromSchemaVersion, toSchemaVersion)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "No defined migration path from schema $fromSchemaVersion to $toSchemaVersion",
            )
        }
        val candidateDir = File(restoreDirectory, FileMasterRestoreTarget.CANDIDATE)
        val dbFile = File(candidateDir, FileMasterRestoreTarget.DATABASE)
        val heldFile = File(candidateDir, FileMasterRestoreTarget.HELD)
        val receiptFile = File(candidateDir, MIGRATION_RECORD_FILE)
        val commitFile = File(candidateDir, MIGRATION_COMMIT_FILE)
        val stagedDbFile = File(candidateDir, STAGED_MIGRATING_DATABASE_FILE)
        check(candidateDir.isDirectory && dbFile.isFile && heldFile.isFile) { "Held restore candidate missing" }

        fun requireRecordProvenance(record: MasterRestoreMigrationRecordV1, label: String) {
            val preservedPriorValid = if (enforcePreservedPriorBackupId) {
                record.preservedPriorBackupId == expectedPreservedPriorBackupId
            } else {
                // Upgrade compatibility for interrupted restores created before held.json persisted
                // preservedPriorBackupId (PR #500): accept either null or a valid DomainId carried
                // by the staged commit marker / receipt while keeping strict matching for new-format
                // held.json records.
                record.preservedPriorBackupId == null ||
                    runCatching { DomainId(record.preservedPriorBackupId); true }.getOrDefault(false)
            }
            if (record.version != 1 ||
                record.state != "HELD_NOT_ADMITTED" ||
                record.writerAuthorityGranted ||
                record.sourceBackupId != expectedSourceBackupId.value ||
                !preservedPriorValid ||
                record.approvalId != expectedApprovalId.value ||
                record.anchorDigestSha256 != expectedAnchorDigestSha256 ||
                record.fromSchemaVersion != fromSchemaVersion ||
                record.toSchemaVersion != toSchemaVersion ||
                record.restoredSha256BeforeMigration != expectedRestoredSha256BeforeMigration ||
                record.migratedRoomIdentityHash != targetRoomIdentityHash
            ) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "$label provenance does not match approved restore",
                )
            }
        }

        val cleanupPendingFile = File(candidateDir, MIGRATION_CLEANUP_PENDING_FILE)
        if (receiptFile.isFile) {
            val commitAbsent = confirmFileAbsent(commitFile)
            val cleanupMarkerAbsent = confirmFileAbsent(cleanupPendingFile)
            if (commitAbsent && cleanupMarkerAbsent) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.TARGET_OCCUPIED,
                    "Migration receipt is already published with no pending commit cleanup",
                )
            }
            val existingReceipt = try {
                recordReader(receiptFile.readBytes())
            } catch (failure: Exception) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Corrupt published migration receipt during commit cleanup recovery",
                    failure,
                )
            }
            requireRecordProvenance(existingReceipt, "Published migration receipt")
            if (commitFile.isFile) {
                val commitRecord = try {
                    recordReader(commitFile.readBytes())
                } catch (failure: Exception) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Corrupt staged migration commit record during cleanup recovery",
                        failure,
                    )
                }
                requireRecordProvenance(commitRecord, "Staged migration commit")
                if (commitRecord != existingReceipt) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Published migration receipt does not match pending commit marker",
                    )
                }
            }
            val (_, currentDbSha) = FileMasterStateSnapshot.measure(dbFile)
            if (currentDbSha != existingReceipt.restoredSha256AfterMigration) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Candidate database digest does not match published migration receipt",
                )
            }
            verifyCommittedTargetDatabase(dbFile, toSchemaVersion)
            cleanupCommitMarkerAfterDurableReceipt(commitFile)
            return@withContext existingReceipt
        }

        if (commitFile.isFile) {
            val commitRecord = try {
                recordReader(commitFile.readBytes())
            } catch (failure: Exception) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Corrupt staged migration commit record",
                    failure,
                )
            }
            requireRecordProvenance(commitRecord, "Staged migration commit")
            val (_, currentDbSha) = FileMasterStateSnapshot.measure(dbFile)
            when {
                currentDbSha == commitRecord.restoredSha256AfterMigration -> {
                    // Swap already committed; re-verify SQLite integrity and target schema before publishing receipt.
                    verifyCommittedTargetDatabase(dbFile, toSchemaVersion)
                }
                currentDbSha == expectedRestoredSha256BeforeMigration && stagedDbFile.isFile -> {
                    // Interruption occurred after commit-intent write and before atomic database swap.
                    val (_, stagedSha) = FileMasterStateSnapshot.measure(stagedDbFile)
                    if (stagedSha != commitRecord.restoredSha256AfterMigration) {
                        throw MasterRestoreMigrationException(
                            MasterRestoreRefusal.INTEGRITY_FAILED,
                            "Staged migrated database digest does not match commit provenance",
                        )
                    }
                    verifyCommittedTargetDatabase(stagedDbFile, toSchemaVersion)
                    publishDurableRename(
                        source = stagedDbFile,
                        target = dbFile,
                        replaceExisting = true,
                        directorySync = directorySync,
                        usingDefaultDirectorySync = usingDefaultDirectorySync,
                    )
                }
                else -> {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Candidate database digest matches neither approved pre-migration snapshot nor committed migration provenance",
                    )
                }
            }
            publishReceiptAndCleanupCommit(candidateDir, commitFile, recordWriter(commitRecord))
            return@withContext commitRecord
        }

        // No staged commit provenance exists: crash occurred before migration commit.
        // Refuse any candidate database whose SHA-256 does not match the exact approved pre-migration snapshot.
        val (_, currentDbSha) = FileMasterStateSnapshot.measure(dbFile)
        if (currentDbSha != expectedRestoredSha256BeforeMigration) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Candidate database digest does not match approved restored snapshot",
            )
        }
        val (_, recorded) = executeStagedMigrationAndPublish(
            expectedRestoredSha256BeforeMigration = expectedRestoredSha256BeforeMigration,
            fromSchemaVersion = fromSchemaVersion,
            toSchemaVersion = toSchemaVersion,
            recordWriter = recordWriter,
            buildRecord = buildRecord,
        )
        recorded
    }

    private suspend fun executeStagedMigrationAndPublish(
        expectedRestoredSha256BeforeMigration: String?,
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): Pair<MasterMigrationExecutionResult, MasterRestoreMigrationRecordV1> {
        if (!supportsMigration(fromSchemaVersion, toSchemaVersion)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "No defined migration path from schema $fromSchemaVersion to $toSchemaVersion",
            )
        }
        val expectedSourceIdentity = supportedSourceIdentities[fromSchemaVersion]
            ?: throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "Unsupported source schema version: $fromSchemaVersion",
            )
        val candidateDir = File(restoreDirectory, FileMasterRestoreTarget.CANDIDATE)
        val dbFile = File(candidateDir, FileMasterRestoreTarget.DATABASE)
        val heldFile = File(candidateDir, FileMasterRestoreTarget.HELD)
        check(candidateDir.isDirectory && dbFile.isFile && heldFile.isFile) { "Held restore candidate missing" }

        if (expectedRestoredSha256BeforeMigration != null) {
            val (_, currentSha) = FileMasterStateSnapshot.measure(dbFile)
            if (currentSha != expectedRestoredSha256BeforeMigration) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Candidate database digest does not match approved restored snapshot",
                )
            }
        }

        // Stage migration on a private sibling copy so candidate/master.db retains its verified
        // pre-migration SHA-256 until the migrated DB and commit provenance are durable.
        val stagedDbFile = File(candidateDir, STAGED_MIGRATING_DATABASE_FILE)
        val stagedWalFile = File("${stagedDbFile.path}-wal")
        val stagedShmFile = File("${stagedDbFile.path}-shm")
        if (stagedWalFile.exists()) check(stagedWalFile.delete())
        if (stagedShmFile.exists()) check(stagedShmFile.delete())
        if (stagedDbFile.exists()) check(stagedDbFile.delete())
        FileOutputStream(stagedDbFile).use { out ->
            dbFile.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
            out.flush()
            out.fd.sync()
        }

        try {
            BundledSQLiteDriver().open(stagedDbFile.absolutePath, SQLITE_OPEN_READWRITE).use { conn ->
                conn.execSql("PRAGMA trusted_schema=OFF")
                check(conn.queryText("PRAGMA journal_mode=WAL").lowercase() == "wal")
                conn.execSql("PRAGMA synchronous=FULL")
                conn.execSql("PRAGMA foreign_keys=ON")
                if (conn.queryText("PRAGMA integrity_check") != "ok") {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "SQLite integrity_check failed before migration",
                    )
                }
                conn.prepare("PRAGMA foreign_key_check").use { stmt ->
                    if (stmt.step()) {
                        throw MasterRestoreMigrationException(
                            MasterRestoreRefusal.INTEGRITY_FAILED,
                            "SQLite foreign_key_check failed before migration",
                        )
                    }
                }
                val actualVersion = conn.queryLong("PRAGMA main.user_version").toInt()
                if (actualVersion != fromSchemaVersion) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                        "Unexpected candidate schema version: $actualVersion != $fromSchemaVersion",
                    )
                }
                val actualIdentity = conn.queryText("SELECT identity_hash FROM room_master_table WHERE id = 42")
                if (actualIdentity != expectedSourceIdentity) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                        "Unexpected candidate schema identity for version $fromSchemaVersion",
                    )
                }

                conn.execSql("BEGIN IMMEDIATE")
                try {
                    if (fromSchemaVersion < toSchemaVersion) {
                        for (version in fromSchemaVersion until toSchemaVersion) {
                            applyStepSql(conn, version, version + 1)
                        }
                        conn.execSql("PRAGMA user_version = $toSchemaVersion")
                        conn.prepare("UPDATE room_master_table SET identity_hash = ? WHERE id = 42").use { stmt ->
                            stmt.bindText(1, targetRoomIdentityHash)
                            stmt.step()
                        }
                    }
                    // For non-owned-history databases without __rh_guard_1_update, defensively clear
                    // branch_authority.writable. Owned-history Room 7..10 databases preserve their
                    // authenticated application rows untouched and remain non-writer via HELD custody.
                    val hasBranchAuthority = conn.hasSqliteObject("table", "branch_authority")
                    val hasOwnedHistoryGuard = conn.hasSqliteObject("trigger", "__rh_guard_1_update")
                    if (hasBranchAuthority && !hasOwnedHistoryGuard) {
                        conn.execSql("UPDATE branch_authority SET writable = 0")
                    }
                    validateTargetSchema(conn)
                    conn.execSql("COMMIT")
                } catch (failure: Throwable) {
                    runCatching { conn.execSql("ROLLBACK") }
                    throw failure
                }

                if (conn.queryText("PRAGMA integrity_check") != "ok") {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Post-migration SQLite integrity_check failed",
                    )
                }
                conn.prepare("PRAGMA foreign_key_check").use { stmt ->
                    if (stmt.step()) {
                        throw MasterRestoreMigrationException(
                            MasterRestoreRefusal.INTEGRITY_FAILED,
                            "Post-migration SQLite foreign_key_check failed",
                        )
                    }
                }
                if (conn.queryLong("PRAGMA main.user_version").toInt() != toSchemaVersion) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                        "Post-migration user_version mismatch",
                    )
                }
                conn.prepare("PRAGMA main.wal_checkpoint(TRUNCATE)").use { stmt ->
                    if (!stmt.step()) {
                        throw MasterRestoreMigrationException(
                            MasterRestoreRefusal.INTEGRITY_FAILED,
                            "Post-migration WAL checkpoint returned no status row",
                        )
                    }
                    val busy = stmt.getLong(0)
                    val log = stmt.getLong(1)
                    val checkpointed = stmt.getLong(2)
                    if (stmt.step() || busy != 0L || (log != -1L && log != checkpointed)) {
                        throw MasterRestoreMigrationException(
                            MasterRestoreRefusal.INTEGRITY_FAILED,
                            "Post-migration WAL checkpoint incomplete: busy=$busy log=$log checkpointed=$checkpointed",
                        )
                    }
                }
            }
        } catch (failure: Throwable) {
            cleanupStagedDbAndSidecars(stagedDbFile)
            throw failure
        }

        if (stagedWalFile.exists() || stagedShmFile.exists()) {
            cleanupStagedDbAndSidecars(stagedDbFile)
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Post-migration WAL sidecars remained after truncate checkpoint",
            )
        }

        // Force durability of the migrated database before recording commit provenance and swapping.
        RandomAccessFile(stagedDbFile, "rw").use { it.fd.sync() }
        val (_, migratedSha) = FileMasterStateSnapshot.measure(stagedDbFile)
        val (observedVersion, observedIdentity) = FileMasterStateSnapshot.readSchema(stagedDbFile)
        if (observedVersion != toSchemaVersion || observedIdentity != targetRoomIdentityHash) {
            cleanupStagedDbAndSidecars(stagedDbFile)
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "Post-migration schema identity mismatch",
            )
        }
        val result = MasterMigrationExecutionResult(
            targetSchemaVersion = observedVersion,
            migratedSha256 = migratedSha,
            migratedRoomIdentityHash = observedIdentity,
        )
        val record = buildRecord(result)
        val recordBytes = recordWriter(record)

        // Durably publish staged commit provenance BEFORE swapping candidate/master.db so any
        // interruption after swap still binds the exact migrated SHA-256 and preservedPriorBackupId.
        val commitFile = File(candidateDir, MIGRATION_COMMIT_FILE)
        val partialCommit = File(candidateDir, ".migration-commit.json.partial")
        if (partialCommit.exists()) check(partialCommit.delete())
        FileOutputStream(partialCommit).use { out ->
            out.write(recordBytes)
            out.flush()
            out.fd.sync()
        }
        publishDurableRename(
            source = partialCommit,
            target = commitFile,
            replaceExisting = true,
            directorySync = directorySync,
            usingDefaultDirectorySync = usingDefaultDirectorySync,
        )

        // Atomically replace candidate/master.db with the verified migrated database.
        publishDurableRename(
            source = stagedDbFile,
            target = dbFile,
            replaceExisting = true,
            directorySync = directorySync,
            usingDefaultDirectorySync = usingDefaultDirectorySync,
        )

        beforeReceiptPublish()
        publishReceiptAndCleanupCommit(candidateDir, commitFile, recordBytes)
        return result to record
    }

    private fun verifyCommittedTargetDatabase(dbFile: File, toSchemaVersion: Int) {
        BundledSQLiteDriver().open(dbFile.absolutePath, SQLITE_OPEN_READWRITE).use { conn ->
            conn.execSql("PRAGMA trusted_schema=OFF")
            conn.execSql("PRAGMA foreign_keys=ON")
            if (conn.queryText("PRAGMA integrity_check") != "ok") {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "SQLite integrity_check failed during receipt recovery",
                )
            }
            conn.prepare("PRAGMA foreign_key_check").use { stmt ->
                if (stmt.step()) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "SQLite foreign_key_check failed during receipt recovery",
                    )
                }
            }
            val actualVersion = conn.queryLong("PRAGMA main.user_version").toInt()
            val actualIdentity = conn.queryText("SELECT identity_hash FROM room_master_table WHERE id = 42")
            if (actualVersion != toSchemaVersion || actualIdentity != targetRoomIdentityHash) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Target schema mismatch during receipt recovery",
                )
            }
            validateTargetSchema(conn)
        }
    }

    private fun publishReceiptAndCleanupCommit(candidateDir: File, commitFile: File, recordBytes: ByteArray) {
        val partialRecord = File(candidateDir, ".migration-record.json.partial")
        if (partialRecord.exists()) check(partialRecord.delete())
        FileOutputStream(partialRecord).use { out ->
            out.write(recordBytes)
            out.flush()
            out.fd.sync()
        }
        val migrationFile = File(candidateDir, MIGRATION_RECORD_FILE)
        publishDurableRename(
            source = partialRecord,
            target = migrationFile,
            replaceExisting = true,
            directorySync = directorySync,
            usingDefaultDirectorySync = usingDefaultDirectorySync,
        )
        cleanupCommitMarkerAfterDurableReceipt(commitFile)
    }

    private fun publishDurableCleanupPendingMarker(candidateDir: File, cleanupPendingFile: File) {
        val partialPending = File(candidateDir, ".migration-cleanup-pending.partial")
        if (partialPending.exists()) check(partialPending.delete())
        FileOutputStream(partialPending).use { out ->
            out.write(byteArrayOf(1))
            out.flush()
            out.fd.sync()
        }
        performDurableRename(partialPending, cleanupPendingFile, true)
    }

    private fun cleanupCommitMarkerAfterDurableReceipt(commitFile: File) {
        val candidateDir = commitFile.parentFile
        val cleanupPendingFile = File(candidateDir, MIGRATION_CLEANUP_PENDING_FILE)
        if (!confirmFileAbsent(commitFile)) {
            // Establish durable retry evidence BEFORE attempting to unlink .migration-commit.json:
            // - Always routes through performDurableRename (Windows NTFS write-through move on Windows;
            //   atomic rename + directory sync on POSIX), even when .migration-cleanup-pending already
            //   exists after a crash between marker publication and commit-marker unlink.
            // - If publishing .migration-cleanup-pending fails, .migration-commit.json remains intact
            //   on disk so the caller receives STORAGE_UNAVAILABLE and retry recovers cleanly.
            // - If unlinking .migration-commit.json fails or leaves indeterminate absence (e.g. Windows
            //   delete-pending / access denied), .migration-cleanup-pending is already durably synced on
            //   disk so retry never hits TARGET_OCCUPIED (#206, #54).
            publishDurableCleanupPendingMarker(candidateDir, cleanupPendingFile)
            beforeCommitCleanup()
            try {
                performDurableDelete(commitFile)
            } catch (failure: Exception) {
                if (!confirmFileAbsent(commitFile)) throw failure
            }
            if (!confirmFileAbsent(commitFile)) {
                throw IOException("Migration commit marker absence could not be positively confirmed")
            }
        }
        if (!confirmFileAbsent(cleanupPendingFile)) {
            try {
                performDurableDelete(cleanupPendingFile)
            } catch (failure: Exception) {
                if (!confirmFileAbsent(cleanupPendingFile)) throw failure
            }
            if (!confirmFileAbsent(cleanupPendingFile)) {
                throw IOException("Migration cleanup-pending marker absence could not be positively confirmed")
            }
        }
    }

    public companion object {
        public const val MIGRATION_RECORD_FILE: String = "migration-record.json"
        public const val MIGRATION_COMMIT_FILE: String = ".migration-commit.json"
        public const val MIGRATION_CLEANUP_PENDING_FILE: String = ".migration-cleanup-pending"
        private const val STAGED_MIGRATING_DATABASE_FILE: String = ".master.db.migrating"

        /** Production Room 7..10 -> Room 10 recorded migration runner with full structural verification. */
        public fun forRoom10(
            restoreDirectory: File,
            directorySync: DirectorySync = DEFAULT_PLATFORM_DIRECTORY_SYNC,
            beforeReceiptPublish: () -> Unit = {},
            beforeCommitCleanup: () -> Unit = {},
            confirmFileAbsent: (File) -> Boolean = { file ->
                java.nio.file.Files.notExists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
            },
        ): JcaSqliteHeldCandidateMigrationRunner = JcaSqliteHeldCandidateMigrationRunner(
            restoreDirectory = restoreDirectory,
            targetSchemaVersion = MasterRoomSchemaMigrationRegistry.TARGET_SCHEMA_VERSION,
            targetRoomIdentityHash = MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY,
            supportedSourceIdentities = MasterRoomSchemaMigrationRegistry.supportedIdentities,
            applyStepSql = ::applyRoomStepMigration,
            validateTargetSchema = { conn -> validateRoom10Schema(conn) },
            directorySync = directorySync,
            beforeReceiptPublish = beforeReceiptPublish,
            beforeCommitCleanup = beforeCommitCleanup,
            confirmFileAbsent = confirmFileAbsent,
        )

        internal fun forRoom10WithDurableFileOps(
            restoreDirectory: File,
            directorySync: DirectorySync = DEFAULT_PLATFORM_DIRECTORY_SYNC,
            beforeReceiptPublish: () -> Unit = {},
            beforeCommitCleanup: () -> Unit = {},
            confirmFileAbsent: (File) -> Boolean = { file ->
                java.nio.file.Files.notExists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
            },
            durableRename: (File, File, Boolean) -> Unit,
            durableDelete: (File) -> Unit,
        ): JcaSqliteHeldCandidateMigrationRunner = JcaSqliteHeldCandidateMigrationRunner(
            restoreDirectory = restoreDirectory,
            targetSchemaVersion = MasterRoomSchemaMigrationRegistry.TARGET_SCHEMA_VERSION,
            targetRoomIdentityHash = MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY,
            supportedSourceIdentities = MasterRoomSchemaMigrationRegistry.supportedIdentities,
            applyStepSql = ::applyRoomStepMigration,
            validateTargetSchema = { conn -> validateRoom10Schema(conn) },
            directorySync = directorySync,
            beforeReceiptPublish = beforeReceiptPublish,
            beforeCommitCleanup = beforeCommitCleanup,
            confirmFileAbsent = confirmFileAbsent,
            durableRenameOverride = durableRename,
            durableDeleteOverride = durableDelete,
        )

        private fun cleanupStagedDbAndSidecars(stagedDbFile: File) {
            runCatching { if (stagedDbFile.exists()) stagedDbFile.delete() }
            val walFile = File("${stagedDbFile.path}-wal")
            runCatching { if (walFile.exists()) walFile.delete() }
            val shmFile = File("${stagedDbFile.path}-shm")
            runCatching { if (shmFile.exists()) shmFile.delete() }
        }
    }
}
