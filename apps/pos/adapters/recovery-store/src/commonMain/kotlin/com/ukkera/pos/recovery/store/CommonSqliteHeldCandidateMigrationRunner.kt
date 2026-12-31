package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException

internal interface MigrationFileOps {
    suspend fun <T> runIo(block: suspend () -> T): T
    fun candidateIsDirectory(): Boolean
    fun isRegularFile(name: String): Boolean
    fun exists(name: String): Boolean
    fun confirmFileAbsent(name: String): Boolean
    fun readFileBytes(name: String, maxBytes: Int): ByteArray
    fun writeTempAndSync(tempName: String, bytes: ByteArray)
    fun durableRename(sourceName: String, targetName: String, replaceExisting: Boolean)
    fun durableDelete(name: String)
    fun copyFileSynced(sourceName: String, destinationName: String)
    fun fsyncFile(name: String)
    fun cleanupStagedDbAndSidecars(stagedDbName: String)
    suspend fun measureFile(name: String): Pair<Long, String>
    suspend fun readSchema(name: String): Pair<Int, String>
    fun candidateFilePath(name: String): String
    fun openVerifyCommitted(name: String): SQLiteConnection
    fun beforeReceiptPublish()
    fun beforeCommitCleanup()
    fun markerCleanupError(message: String): Throwable
}

/**
 * Shared SQLite-backed held-candidate migration & crash-recovery orchestration for JVM, Android,
 * and iOS (#54, #206, #428). Enforces `PRAGMA trusted_schema=OFF`, `PRAGMA journal_mode=WAL` +
 * verified `PRAGMA main.wal_checkpoint(TRUNCATE)` with zero remaining sidecars, `PRAGMA synchronous=FULL`,
 * `PRAGMA foreign_keys=ON`, staged sibling migration, durable commit provenance, receipt publication,
 * and `.migration-cleanup-pending` retry recovery.
 */
internal class CommonSqliteHeldCandidateMigrationRunner(
    private val ops: MigrationFileOps,
    private val targetSchemaVersion: Int,
    private val targetRoomIdentityHash: String,
    private val supportedSourceIdentities: Map<Int, String>,
    private val applyStepSql: (SQLiteConnection, Int, Int) -> Unit,
    private val validateTargetSchema: (SQLiteConnection) -> Unit,
) : MasterHeldCandidateMigrationRunner, MasterMigrationPathCheck, MasterHeldCandidateMigrationReceiptRecovery {

    init {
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
    ): MasterMigrationExecutionResult = ops.runIo {
        val (result, _) = executeStagedMigrationAndPublish(
            expectedRestoredSha256BeforeMigration = null,
            fromSchemaVersion = fromSchemaVersion,
            toSchemaVersion = toSchemaVersion,
            validateRecord = {},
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
    ): MasterRestoreMigrationRecordV1 = ops.runIo {
        if (!supportsMigration(fromSchemaVersion, toSchemaVersion)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "No defined migration path from schema $fromSchemaVersion to $toSchemaVersion",
            )
        }
        check(
            ops.candidateIsDirectory() &&
                ops.isRegularFile(CommonFileMasterRestoreTarget.DATABASE) &&
                ops.isRegularFile(CommonFileMasterRestoreTarget.HELD),
        ) { "Held restore candidate missing" }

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

        if (ops.isRegularFile(MIGRATION_RECORD_FILE)) {
            val commitAbsent = ops.confirmFileAbsent(MIGRATION_COMMIT_FILE)
            val cleanupMarkerAbsent = ops.confirmFileAbsent(MIGRATION_CLEANUP_PENDING_FILE)
            if (commitAbsent && cleanupMarkerAbsent) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.TARGET_OCCUPIED,
                    "Migration receipt is already published with no pending commit cleanup",
                )
            }
            val existingReceipt = decodeRecordOrFail(
                name = MIGRATION_RECORD_FILE,
                recordReader = recordReader,
                errorMessage = "Corrupt published migration receipt during commit cleanup recovery",
            )
            requireRecordProvenance(existingReceipt, "Published migration receipt")
            if (ops.isRegularFile(MIGRATION_COMMIT_FILE)) {
                val commitRecord = decodeRecordOrFail(
                    name = MIGRATION_COMMIT_FILE,
                    recordReader = recordReader,
                    errorMessage = "Corrupt staged migration commit record during cleanup recovery",
                )
                requireRecordProvenance(commitRecord, "Staged migration commit")
                if (commitRecord != existingReceipt) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Published migration receipt does not match pending commit marker",
                    )
                }
            }
            val (_, currentDbSha) = ops.measureFile(CommonFileMasterRestoreTarget.DATABASE)
            if (currentDbSha != existingReceipt.restoredSha256AfterMigration) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Candidate database digest does not match published migration receipt",
                )
            }
            verifyCommittedTargetDatabase(CommonFileMasterRestoreTarget.DATABASE, toSchemaVersion)
            cleanupCommitMarkerAfterDurableReceipt()
            return@runIo existingReceipt
        }

        if (ops.isRegularFile(MIGRATION_COMMIT_FILE)) {
            val commitRecord = decodeRecordOrFail(
                name = MIGRATION_COMMIT_FILE,
                recordReader = recordReader,
                errorMessage = "Corrupt staged migration commit record",
            )
            requireRecordProvenance(commitRecord, "Staged migration commit")
            val (_, currentDbSha) = ops.measureFile(CommonFileMasterRestoreTarget.DATABASE)
            when {
                currentDbSha == commitRecord.restoredSha256AfterMigration -> {
                    // Swap already committed; re-verify SQLite integrity and target schema before publishing receipt.
                    verifyCommittedTargetDatabase(CommonFileMasterRestoreTarget.DATABASE, toSchemaVersion)
                }
                currentDbSha == expectedRestoredSha256BeforeMigration &&
                    ops.isRegularFile(STAGED_MIGRATING_DATABASE_FILE) -> {
                    // Interruption occurred after commit-intent write and before atomic database swap.
                    val (_, stagedSha) = ops.measureFile(STAGED_MIGRATING_DATABASE_FILE)
                    if (stagedSha != commitRecord.restoredSha256AfterMigration) {
                        throw MasterRestoreMigrationException(
                            MasterRestoreRefusal.INTEGRITY_FAILED,
                            "Staged migrated database digest does not match commit provenance",
                        )
                    }
                    verifyCommittedTargetDatabase(STAGED_MIGRATING_DATABASE_FILE, toSchemaVersion)
                    ops.durableRename(
                        sourceName = STAGED_MIGRATING_DATABASE_FILE,
                        targetName = CommonFileMasterRestoreTarget.DATABASE,
                        replaceExisting = true,
                    )
                }
                else -> {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Candidate database digest matches neither approved pre-migration snapshot nor committed migration provenance",
                    )
                }
            }
            publishReceiptAndCleanupCommit(recordWriter(commitRecord))
            return@runIo commitRecord
        }

        // No staged commit provenance exists: crash occurred before migration commit.
        // Refuse any candidate database whose SHA-256 does not match the exact approved pre-migration snapshot.
        val (_, currentDbSha) = ops.measureFile(CommonFileMasterRestoreTarget.DATABASE)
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
            validateRecord = { candidateRecord ->
                requireRecordProvenance(candidateRecord, "Recovered migration receipt")
            },
            recordWriter = recordWriter,
            buildRecord = buildRecord,
        )
        recorded
    }

    private fun decodeRecordOrFail(
        name: String,
        recordReader: (ByteArray) -> MasterRestoreMigrationRecordV1,
        errorMessage: String,
    ): MasterRestoreMigrationRecordV1 = try {
        recordReader(ops.readFileBytes(name, MAX_RECORD_BYTES))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        throw MasterRestoreMigrationException(
            MasterRestoreRefusal.INTEGRITY_FAILED,
            errorMessage,
            failure,
        )
    }

    private suspend fun executeStagedMigrationAndPublish(
        expectedRestoredSha256BeforeMigration: String?,
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        validateRecord: (MasterRestoreMigrationRecordV1) -> Unit,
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
        check(
            ops.candidateIsDirectory() &&
                ops.isRegularFile(CommonFileMasterRestoreTarget.DATABASE) &&
                ops.isRegularFile(CommonFileMasterRestoreTarget.HELD),
        ) { "Held restore candidate missing" }

        if (expectedRestoredSha256BeforeMigration != null) {
            val (_, currentSha) = ops.measureFile(CommonFileMasterRestoreTarget.DATABASE)
            if (currentSha != expectedRestoredSha256BeforeMigration) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Candidate database digest does not match approved restored snapshot",
                )
            }
        }

        // Stage migration on a private sibling copy so candidate/master.db retains its verified
        // pre-migration SHA-256 until the migrated DB and commit provenance are durable.
        ops.cleanupStagedDbAndSidecars(STAGED_MIGRATING_DATABASE_FILE)
        ops.copyFileSynced(CommonFileMasterRestoreTarget.DATABASE, STAGED_MIGRATING_DATABASE_FILE)

        try {
            BundledSQLiteDriver().open(
                ops.candidateFilePath(STAGED_MIGRATING_DATABASE_FILE),
                SQLITE_OPEN_READWRITE,
            ).use { conn ->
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
                if (conn.hasRows("PRAGMA foreign_key_check")) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "SQLite foreign_key_check failed before migration",
                    )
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
                if (conn.hasRows("PRAGMA foreign_key_check")) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Post-migration SQLite foreign_key_check failed",
                    )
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
            ops.cleanupStagedDbAndSidecars(STAGED_MIGRATING_DATABASE_FILE)
            throw failure
        }

        if (ops.exists("$STAGED_MIGRATING_DATABASE_FILE-wal") || ops.exists("$STAGED_MIGRATING_DATABASE_FILE-shm")) {
            ops.cleanupStagedDbAndSidecars(STAGED_MIGRATING_DATABASE_FILE)
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Post-migration WAL sidecars remained after truncate checkpoint",
            )
        }

        // Force durability of the migrated database before recording commit provenance and swapping.
        ops.fsyncFile(STAGED_MIGRATING_DATABASE_FILE)
        val (_, migratedSha) = ops.measureFile(STAGED_MIGRATING_DATABASE_FILE)
        val (observedVersion, observedIdentity) = ops.readSchema(STAGED_MIGRATING_DATABASE_FILE)
        if (observedVersion != toSchemaVersion || observedIdentity != targetRoomIdentityHash) {
            ops.cleanupStagedDbAndSidecars(STAGED_MIGRATING_DATABASE_FILE)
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
        validateRecord(record)
        val recordBytes = recordWriter(record)

        // Durably publish staged commit provenance BEFORE swapping candidate/master.db so any
        // interruption after swap still binds the exact migrated SHA-256 and preservedPriorBackupId.
        ops.writeTempAndSync(PARTIAL_COMMIT_FILE, recordBytes)
        ops.durableRename(PARTIAL_COMMIT_FILE, MIGRATION_COMMIT_FILE, replaceExisting = true)

        // Atomically replace candidate/master.db with the verified migrated database.
        ops.durableRename(
            sourceName = STAGED_MIGRATING_DATABASE_FILE,
            targetName = CommonFileMasterRestoreTarget.DATABASE,
            replaceExisting = true,
        )

        ops.beforeReceiptPublish()
        publishReceiptAndCleanupCommit(recordBytes)
        return result to record
    }

    private fun verifyCommittedTargetDatabase(dbName: String, toSchemaVersion: Int) {
        ops.openVerifyCommitted(dbName).use { conn ->
            conn.execSql("PRAGMA trusted_schema=OFF")
            conn.execSql("PRAGMA foreign_keys=ON")
            if (conn.queryText("PRAGMA integrity_check") != "ok") {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "SQLite integrity_check failed during receipt recovery",
                )
            }
            if (conn.hasRows("PRAGMA foreign_key_check")) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "SQLite foreign_key_check failed during receipt recovery",
                )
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

    private fun publishReceiptAndCleanupCommit(recordBytes: ByteArray) {
        ops.writeTempAndSync(PARTIAL_RECORD_FILE, recordBytes)
        ops.durableRename(PARTIAL_RECORD_FILE, MIGRATION_RECORD_FILE, replaceExisting = true)
        cleanupCommitMarkerAfterDurableReceipt()
    }

    private fun publishDurableCleanupPendingMarker() {
        ops.writeTempAndSync(PARTIAL_CLEANUP_PENDING_FILE, byteArrayOf(1))
        ops.durableRename(PARTIAL_CLEANUP_PENDING_FILE, MIGRATION_CLEANUP_PENDING_FILE, replaceExisting = true)
    }

    private fun cleanupCommitMarkerAfterDurableReceipt() {
        if (!ops.confirmFileAbsent(MIGRATION_COMMIT_FILE)) {
            // Establish durable retry evidence BEFORE attempting to unlink .migration-commit.json:
            // - Always routes through ops.durableRename (Windows NTFS write-through move on Windows;
            //   atomic rename + directory sync on POSIX), even when .migration-cleanup-pending already
            //   exists after a crash between marker publication and commit-marker unlink.
            // - If publishing .migration-cleanup-pending fails, .migration-commit.json remains intact
            //   on disk so the caller receives STORAGE_UNAVAILABLE and retry recovers cleanly.
            // - If unlinking .migration-commit.json fails or leaves indeterminate absence (e.g. Windows
            //   delete-pending / access denied), .migration-cleanup-pending is already durably synced on
            //   disk so retry never hits TARGET_OCCUPIED (#206, #54).
            publishDurableCleanupPendingMarker()
            ops.beforeCommitCleanup()
            try {
                ops.durableDelete(MIGRATION_COMMIT_FILE)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                if (!ops.confirmFileAbsent(MIGRATION_COMMIT_FILE)) throw failure
            }
            if (!ops.confirmFileAbsent(MIGRATION_COMMIT_FILE)) {
                throw ops.markerCleanupError("Migration commit marker absence could not be positively confirmed")
            }
        }
        if (!ops.confirmFileAbsent(MIGRATION_CLEANUP_PENDING_FILE)) {
            try {
                ops.durableDelete(MIGRATION_CLEANUP_PENDING_FILE)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                if (!ops.confirmFileAbsent(MIGRATION_CLEANUP_PENDING_FILE)) throw failure
            }
            if (!ops.confirmFileAbsent(MIGRATION_CLEANUP_PENDING_FILE)) {
                throw ops.markerCleanupError("Migration cleanup-pending marker absence could not be positively confirmed")
            }
        }
    }

    companion object {
        const val MIGRATION_RECORD_FILE: String = CommonFileMasterRestoreTarget.MIGRATION_RECORD_FILE
        const val MIGRATION_COMMIT_FILE: String = CommonFileMasterRestoreTarget.MIGRATION_COMMIT_FILE
        const val MIGRATION_CLEANUP_PENDING_FILE: String = CommonFileMasterRestoreTarget.MIGRATION_CLEANUP_PENDING_FILE
        private const val STAGED_MIGRATING_DATABASE_FILE: String = ".master.db.migrating"
        private const val PARTIAL_COMMIT_FILE: String = ".migration-commit.json.partial"
        private const val PARTIAL_RECORD_FILE: String = ".migration-record.json.partial"
        private const val PARTIAL_CLEANUP_PENDING_FILE: String = ".migration-cleanup-pending.partial"
        private const val MAX_RECORD_BYTES: Int = 1024 * 1024
    }
}
