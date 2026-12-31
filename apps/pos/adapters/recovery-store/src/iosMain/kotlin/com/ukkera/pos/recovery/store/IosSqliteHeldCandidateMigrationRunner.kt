@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2
import com.ukkera.pos.types.DomainId
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.rename
import platform.posix.unlink

/**
 * Room held-candidate verification, interrupted-receipt recovery (with `.migration-cleanup-pending`
 * parity), and step-by-step migration runner on iOS.
 */
public class IosSqliteHeldCandidateMigrationRunner private constructor(
    private val restoreDirectoryPath: String,
    targetSchemaVersion: Int,
    targetRoomIdentityHash: String,
    supportedSourceIdentities: Map<Int, String>,
    applyStepSql: (SQLiteConnection, Int, Int) -> Unit,
    validateTargetSchema: (SQLiteConnection) -> Unit,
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

    init { require(restoreDirectoryPath.startsWith("/")) { "Restore directory must be absolute" } }

    private val candidateDir: String = "$restoreDirectoryPath/${IosFileMasterRestoreTarget.CANDIDATE}"

    private val delegate = CommonSqliteHeldCandidateMigrationRunner(
        ops = object : MigrationFileOps {
            override suspend fun <T> runIo(block: suspend () -> T): T = iosIo { block() }
            override fun candidateIsDirectory(): Boolean = iosIsDirectory(candidateDir)
            override fun isRegularFile(name: String): Boolean = iosIsRegularFile("$candidateDir/$name")
            override fun exists(name: String): Boolean = iosPathExists("$candidateDir/$name")
            override fun confirmFileAbsent(name: String): Boolean = !iosPathExists("$candidateDir/$name")
            override fun readFileBytes(name: String, maxBytes: Int): ByteArray =
                readIosFileBytes("$candidateDir/$name", maxBytes)

            override fun writeTempAndSync(tempName: String, bytes: ByteArray) {
                val path = "$candidateDir/$tempName"
                unlinkIosCheckedIfPresent(path)
                val fd = openNoFollowCreateExclusive(path)
                var fdClosed = false
                try {
                    writeAllToFd(fd, bytes)
                    check(fsync(fd) == 0) { "fsync failed on temporary file (errno=$errno)" }
                    fdClosed = true
                    check(close(fd) == 0) { "close failed on temporary file (errno=$errno)" }
                    excludeIosPathFromBackup(path)
                } catch (failure: Throwable) {
                    if (!fdClosed) {
                        fdClosed = true
                        close(fd)
                    }
                    unlink(path)
                    throw failure
                }
            }

            override fun durableRename(sourceName: String, targetName: String, replaceExisting: Boolean) {
                val src = "$candidateDir/$sourceName"
                val dst = "$candidateDir/$targetName"
                if (!replaceExisting) check(!iosPathExists(dst)) { "Target already exists" }
                excludeIosPathFromBackup(src)
                check(rename(src, dst) == 0) { "Atomic rename failed in candidate directory (errno=$errno)" }
                syncIosDirectory(candidateDir)
            }

            override fun durableDelete(name: String) {
                unlinkIosCheckedIfPresent("$candidateDir/$name")
                syncIosDirectory(candidateDir)
            }

            override fun copyFileSynced(sourceName: String, destinationName: String) {
                copyIosFileSynced("$candidateDir/$sourceName", "$candidateDir/$destinationName")
            }

            override fun fsyncFile(name: String) {
                fsyncIosFilePath("$candidateDir/$name")
            }

            override fun cleanupStagedDbAndSidecars(stagedDbName: String) {
                cleanupIosStagedDbAndSidecars("$candidateDir/$stagedDbName")
            }

            override suspend fun measureFile(name: String): Pair<Long, String> =
                IosFileMasterStateSnapshot.measure("$candidateDir/$name")

            override suspend fun readSchema(name: String): Pair<Int, String> =
                IosFileMasterStateSnapshot.readSchema("$candidateDir/$name")

            override fun candidateFilePath(name: String): String = "$candidateDir/$name"

            override fun openVerifyCommitted(name: String): SQLiteConnection =
                openIosImmutableReadOnly("$candidateDir/$name")

            override fun beforeReceiptPublish() = Unit
            override fun beforeCommitCleanup() = Unit
            override fun markerCleanupError(message: String): Throwable = IllegalStateException(message)
        },
        targetSchemaVersion = targetSchemaVersion,
        targetRoomIdentityHash = targetRoomIdentityHash,
        supportedSourceIdentities = supportedSourceIdentities,
        applyStepSql = applyStepSql,
        validateTargetSchema = validateTargetSchema,
    )

    override fun supportsMigration(fromSchemaVersion: Int, toSchemaVersion: Int): Boolean =
        delegate.supportsMigration(fromSchemaVersion, toSchemaVersion)

    override suspend fun migrateHeldCandidate(
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): MasterMigrationExecutionResult = delegate.migrateHeldCandidate(
        fromSchemaVersion, toSchemaVersion, recordWriter, buildRecord,
    )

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
    ): MasterRestoreMigrationRecordV1 = delegate.recoverInterruptedMigrationReceipt(
        expectedSourceBackupId = expectedSourceBackupId,
        expectedApprovalId = expectedApprovalId,
        expectedAnchorDigestSha256 = expectedAnchorDigestSha256,
        expectedRestoredSha256BeforeMigration = expectedRestoredSha256BeforeMigration,
        expectedPreservedPriorBackupId = expectedPreservedPriorBackupId,
        enforcePreservedPriorBackupId = enforcePreservedPriorBackupId,
        fromSchemaVersion = fromSchemaVersion,
        toSchemaVersion = toSchemaVersion,
        recordReader = recordReader,
        recordWriter = recordWriter,
        buildRecord = buildRecord,
    )

    public companion object {
        public const val ROOM_10_IDENTITY: String = MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY
        public const val MIGRATION_COMMIT_FILE: String = CommonSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE
        public const val MIGRATION_CLEANUP_PENDING_FILE: String = CommonSqliteHeldCandidateMigrationRunner.MIGRATION_CLEANUP_PENDING_FILE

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
