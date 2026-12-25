@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2
import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException
import platform.posix.errno
import platform.posix.rename

/**
 * Room held-candidate verification, interrupted-receipt recovery, and step-by-step migration runner
 * on iOS. Verifies exact target schema version, Room identity hash, required Room 10 tables, columns,
 * indices, and owned runtime-history guard triggers, enforces `PRAGMA trusted_schema=OFF`,
 * `PRAGMA integrity_check=ok`, `PRAGMA foreign_key_check` empty, and publishes `migration-record.json`
 * atomically.
 *
 * Use [forRoom10] to enable full Room 7/8/9 -> 10 staged SQLite step migrations on iOS via the shared
 * commonMain [applyRoomStepMigration] and [validateRoom10Schema] implementations. The default
 * 3-parameter constructor preserves exact Room-10-only verification behavior for existing callers.
 */
public class IosSqliteHeldCandidateMigrationRunner private constructor(
    private val restoreDirectoryPath: String,
    private val targetSchemaVersion: Int,
    private val targetRoomIdentityHash: String,
    private val supportedSourceIdentities: Map<Int, String>,
    private val applyStepSql: (SQLiteConnection, Int, Int) -> Unit,
    private val validateTargetSchema: (SQLiteConnection) -> Unit,
) : MasterHeldCandidateMigrationRunner, MasterMigrationPathCheck, MasterHeldCandidateMigrationReceiptRecovery {

    public constructor(
        restoreDirectoryPath: String,
        targetSchemaVersion: Int = NativeHistoryPhysicalReadProfileV2.ROOM_SCHEMA_VERSION,
        targetRoomIdentityHash: String = ROOM_10_IDENTITY,
    ) : this(
        restoreDirectoryPath = restoreDirectoryPath,
        targetSchemaVersion = targetSchemaVersion,
        targetRoomIdentityHash = targetRoomIdentityHash,
        supportedSourceIdentities = mapOf(targetSchemaVersion to targetRoomIdentityHash),
        applyStepSql = { _, from, to ->
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "Unsupported iOS held candidate schema transition $from -> $to",
            )
        },
        validateTargetSchema = { conn ->
            validateRoom10Schema(conn, targetSchemaVersion, targetRoomIdentityHash)
        },
    )

    init {
        require(restoreDirectoryPath.startsWith("/")) { "Restore directory must be absolute" }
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
    ): MasterMigrationExecutionResult = iosIo {
        val (result, _) = executeAndPublishReceipt(
            fromSchemaVersion = fromSchemaVersion,
            toSchemaVersion = toSchemaVersion,
            expectedRestoredSha256BeforeMigration = null,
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
    ): MasterRestoreMigrationRecordV1 = iosIo {
        if (!supportsMigration(fromSchemaVersion, toSchemaVersion)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "Unsupported iOS held candidate schema transition $fromSchemaVersion -> $toSchemaVersion",
            )
        }
        val candidateDir = "$restoreDirectoryPath/${IosFileMasterRestoreTarget.CANDIDATE}"
        val dbPath = "$candidateDir/${IosFileMasterRestoreTarget.DATABASE}"
        val heldPath = "$candidateDir/${IosFileMasterRestoreTarget.HELD}"
        val receiptPath = "$candidateDir/${IosFileMasterRestoreTarget.MIGRATION_RECORD_FILE}"
        val commitPath = "$candidateDir/$MIGRATION_COMMIT_FILE"
        val stagedDbPath = "$candidateDir/$STAGED_MIGRATING_DATABASE_FILE"
        if (!iosIsRegularFile(dbPath) || !iosIsRegularFile(heldPath)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Held candidate files missing",
            )
        }

        fun requireRecordProvenance(record: MasterRestoreMigrationRecordV1, label: String) {
            val preservedPriorValid = if (enforcePreservedPriorBackupId) {
                record.preservedPriorBackupId == expectedPreservedPriorBackupId
            } else {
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

        if (iosPathExists(receiptPath)) {
            if (!iosPathExists(commitPath)) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.TARGET_OCCUPIED,
                    "Migration receipt is already published with no pending commit cleanup",
                )
            }
            val existingReceipt = try {
                recordReader(readIosFileBytes(receiptPath, MAX_RECORD_BYTES))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Corrupt published migration receipt during commit cleanup recovery",
                    failure,
                )
            }
            requireRecordProvenance(existingReceipt, "Published migration receipt")
            val commitRecord = try {
                recordReader(readIosFileBytes(commitPath, MAX_RECORD_BYTES))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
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
            val (_, currentDbSha) = IosFileMasterStateSnapshot.measure(dbPath)
            if (currentDbSha != existingReceipt.restoredSha256AfterMigration) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Candidate database digest does not match published migration receipt",
                )
            }
            verifyCommittedTargetDatabase(dbPath)
            unlinkIosCheckedIfPresent(commitPath)
            syncIosDirectory(candidateDir)
            return@iosIo existingReceipt
        }

        if (iosPathExists(commitPath)) {
            val commitRecord = try {
                recordReader(readIosFileBytes(commitPath, MAX_RECORD_BYTES))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Corrupt staged migration commit record",
                    failure,
                )
            }
            requireRecordProvenance(commitRecord, "Staged migration commit")
            val (_, currentDbSha) = IosFileMasterStateSnapshot.measure(dbPath)
            when {
                currentDbSha == commitRecord.restoredSha256AfterMigration -> {
                    verifyCommittedTargetDatabase(dbPath)
                }
                currentDbSha == expectedRestoredSha256BeforeMigration && iosIsRegularFile(stagedDbPath) -> {
                    val (_, stagedSha) = IosFileMasterStateSnapshot.measure(stagedDbPath)
                    if (stagedSha != commitRecord.restoredSha256AfterMigration) {
                        throw MasterRestoreMigrationException(
                            MasterRestoreRefusal.INTEGRITY_FAILED,
                            "Staged migrated database digest does not match commit provenance",
                        )
                    }
                    verifyCommittedTargetDatabase(stagedDbPath)
                    excludeIosPathFromBackup(stagedDbPath)
                    check(rename(stagedDbPath, dbPath) == 0) { "Failed to swap staged migrated database (errno=$errno)" }
                    syncIosDirectory(candidateDir)
                }
                else -> {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Candidate database digest matches neither approved pre-migration snapshot nor committed migration provenance",
                    )
                }
            }
            writeIosPrivateFileAtomic(receiptPath, recordWriter(commitRecord), replaceExisting = true)
            unlinkIosCheckedIfPresent(commitPath)
            syncIosDirectory(candidateDir)
            return@iosIo commitRecord
        }

        val (_, record) = executeAndPublishReceipt(
            fromSchemaVersion = fromSchemaVersion,
            toSchemaVersion = toSchemaVersion,
            expectedRestoredSha256BeforeMigration = expectedRestoredSha256BeforeMigration,
            validateRecord = { candidateRecord ->
                requireRecordProvenance(candidateRecord, "Recovered migration receipt")
            },
            recordWriter = recordWriter,
            buildRecord = buildRecord,
        )
        record
    }

    private suspend fun executeAndPublishReceipt(
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        expectedRestoredSha256BeforeMigration: String?,
        validateRecord: (MasterRestoreMigrationRecordV1) -> Unit,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): Pair<MasterMigrationExecutionResult, MasterRestoreMigrationRecordV1> {
        if (!supportsMigration(fromSchemaVersion, toSchemaVersion)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "Unsupported iOS held candidate schema transition $fromSchemaVersion -> $toSchemaVersion",
            )
        }
        val expectedSourceIdentity = supportedSourceIdentities[fromSchemaVersion]
            ?: throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "Unsupported source schema version: $fromSchemaVersion",
            )
        val candidateDir = "$restoreDirectoryPath/${IosFileMasterRestoreTarget.CANDIDATE}"
        val dbPath = "$candidateDir/${IosFileMasterRestoreTarget.DATABASE}"
        val heldPath = "$candidateDir/${IosFileMasterRestoreTarget.HELD}"
        if (!iosIsRegularFile(dbPath) || !iosIsRegularFile(heldPath)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Held candidate files missing",
            )
        }
        val (_, measuredSha256) = IosFileMasterStateSnapshot.measure(dbPath)
        if (expectedRestoredSha256BeforeMigration != null && measuredSha256 != expectedRestoredSha256BeforeMigration) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Held candidate SHA-256 does not match expected pre-migration restore digest",
            )
        }

        // Fast read-only verification when already on the target schema version.
        if (fromSchemaVersion == toSchemaVersion) {
            verifyCommittedTargetDatabase(dbPath)
            val result = MasterMigrationExecutionResult(
                targetSchemaVersion = targetSchemaVersion,
                migratedSha256 = measuredSha256,
                migratedRoomIdentityHash = targetRoomIdentityHash,
            )
            val record = buildRecord(result)
            validateRecord(record)
            val encoded = recordWriter(record)
            writeIosPrivateFileAtomic(
                "$candidateDir/${IosFileMasterRestoreTarget.MIGRATION_RECORD_FILE}",
                encoded,
                replaceExisting = false,
            )
            return result to record
        }

        // Staged Room 7/8/9 -> 10 migration on a private sibling copy so candidate/master.db retains
        // its verified pre-migration SHA-256 until migrated DB + commit provenance are durable.
        val stagedDbPath = "$candidateDir/$STAGED_MIGRATING_DATABASE_FILE"
        cleanupIosStagedDbAndSidecars(stagedDbPath)
        copyIosFileSynced(dbPath, stagedDbPath)

        try {
            BundledSQLiteDriver().open(stagedDbPath, SQLITE_OPEN_READWRITE).use { conn ->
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
                    for (version in fromSchemaVersion until toSchemaVersion) {
                        applyStepSql(conn, version, version + 1)
                    }
                    conn.execSql("PRAGMA user_version = $toSchemaVersion")
                    conn.prepare("UPDATE room_master_table SET identity_hash = ? WHERE id = 42").use { stmt ->
                        stmt.bindText(1, targetRoomIdentityHash)
                        stmt.step()
                    }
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
            cleanupIosStagedDbAndSidecars(stagedDbPath)
            throw failure
        }

        if (iosPathExists("$stagedDbPath-wal") || iosPathExists("$stagedDbPath-shm")) {
            cleanupIosStagedDbAndSidecars(stagedDbPath)
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Post-migration WAL sidecars remained after truncate checkpoint",
            )
        }

        fsyncIosFilePath(stagedDbPath)
        val (_, migratedSha) = IosFileMasterStateSnapshot.measure(stagedDbPath)
        val (observedVersion, observedIdentity) = IosFileMasterStateSnapshot.readSchema(stagedDbPath)
        if (observedVersion != toSchemaVersion || observedIdentity != targetRoomIdentityHash) {
            cleanupIosStagedDbAndSidecars(stagedDbPath)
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

        // Publish staged commit provenance BEFORE swapping candidate/master.db.
        val commitPath = "$candidateDir/$MIGRATION_COMMIT_FILE"
        writeIosPrivateFileAtomic(commitPath, recordBytes, replaceExisting = true)

        excludeIosPathFromBackup(stagedDbPath)
        check(rename(stagedDbPath, dbPath) == 0) { "Failed to swap migrated database (errno=$errno)" }
        syncIosDirectory(candidateDir)

        val receiptPath = "$candidateDir/${IosFileMasterRestoreTarget.MIGRATION_RECORD_FILE}"
        writeIosPrivateFileAtomic(receiptPath, recordBytes, replaceExisting = true)
        unlinkIosCheckedIfPresent(commitPath)
        syncIosDirectory(candidateDir)
        return result to record
    }

    private fun verifyCommittedTargetDatabase(dbPath: String) {
        openIosImmutableReadOnly(dbPath).use { conn ->
            val integrity = try {
                conn.queryText("PRAGMA integrity_check")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "SQLite integrity_check failed",
                    failure,
                )
            }
            val fkRows = try {
                conn.hasRows("PRAGMA foreign_key_check")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "SQLite foreign_key_check failed",
                    failure,
                )
            }
            if (integrity != "ok" || fkRows) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Held candidate integrity check failed (integrity=$integrity, fk=$fkRows)",
                )
            }
            validateTargetSchema(conn)
        }
    }

    public companion object {
        public const val ROOM_10_IDENTITY: String = MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY
        public const val MIGRATION_COMMIT_FILE: String = ".migration-commit.json"
        private const val STAGED_MIGRATING_DATABASE_FILE: String = ".master.db.migrating"
        private const val MAX_RECORD_BYTES: Int = 1024 * 1024

        /** Production Room 7..10 -> Room 10 recorded migration runner on iOS with full structural verification. */
        public fun forRoom10(restoreDirectoryPath: String): IosSqliteHeldCandidateMigrationRunner =
            IosSqliteHeldCandidateMigrationRunner(
                restoreDirectoryPath = restoreDirectoryPath,
                targetSchemaVersion = MasterRoomSchemaMigrationRegistry.TARGET_SCHEMA_VERSION,
                targetRoomIdentityHash = MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY,
                supportedSourceIdentities = MasterRoomSchemaMigrationRegistry.supportedIdentities,
                applyStepSql = ::applyRoomStepMigration,
                validateTargetSchema = { conn -> validateRoom10Schema(conn) },
            )
    }
}
