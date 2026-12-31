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
 */
public class JcaSqliteHeldCandidateMigrationRunner private constructor(
    private val restoreDirectory: File,
    targetSchemaVersion: Int,
    targetRoomIdentityHash: String,
    supportedSourceIdentities: Map<Int, String>,
    applyStepSql: (SQLiteConnection, Int, Int) -> Unit,
    validateTargetSchema: (SQLiteConnection) -> Unit,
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
        confirmFileAbsent: (File) -> Boolean = { file -> confirmFileAbsentNoFollow(file) },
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

    init { require(restoreDirectory.isAbsolute) }

    private val usingDefaultDirectorySync: Boolean = directorySync === DEFAULT_PLATFORM_DIRECTORY_SYNC
    private val candidateDir: File = File(restoreDirectory, FileMasterRestoreTarget.CANDIDATE)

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

    private val delegate = CommonSqliteHeldCandidateMigrationRunner(
        ops = object : MigrationFileOps {
            override suspend fun <T> runIo(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
            override fun candidateIsDirectory(): Boolean = candidateDir.isDirectory
            override fun isRegularFile(name: String): Boolean = File(candidateDir, name).isFile
            override fun exists(name: String): Boolean = File(candidateDir, name).exists()
            override fun confirmFileAbsent(name: String): Boolean = confirmFileAbsent(File(candidateDir, name))
            override fun readFileBytes(name: String, maxBytes: Int): ByteArray =
                readFileBytesBounded(File(candidateDir, name), maxBytes)

            override fun writeTempAndSync(tempName: String, bytes: ByteArray) {
                val temp = File(candidateDir, tempName)
                if (temp.exists()) check(temp.delete())
                FileOutputStream(temp).use { out ->
                    out.write(bytes)
                    out.flush()
                    out.fd.sync()
                }
            }

            override fun durableRename(sourceName: String, targetName: String, replaceExisting: Boolean) {
                performDurableRename(File(candidateDir, sourceName), File(candidateDir, targetName), replaceExisting)
            }

            override fun durableDelete(name: String) {
                performDurableDelete(File(candidateDir, name))
            }

            override fun copyFileSynced(sourceName: String, destinationName: String) {
                val src = File(candidateDir, sourceName)
                val dst = File(candidateDir, destinationName)
                FileOutputStream(dst).use { out ->
                    src.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                    out.flush()
                    out.fd.sync()
                }
            }

            override fun fsyncFile(name: String) {
                RandomAccessFile(File(candidateDir, name), "rw").use { it.fd.sync() }
            }

            override fun cleanupStagedDbAndSidecars(stagedDbName: String) {
                val stagedDbFile = File(candidateDir, stagedDbName)
                runCatching { if (stagedDbFile.exists()) stagedDbFile.delete() }
                val walFile = File("${stagedDbFile.path}-wal")
                runCatching { if (walFile.exists()) walFile.delete() }
                val shmFile = File("${stagedDbFile.path}-shm")
                runCatching { if (shmFile.exists()) shmFile.delete() }
            }

            override suspend fun measureFile(name: String): Pair<Long, String> =
                FileMasterStateSnapshot.measure(File(candidateDir, name))

            override suspend fun readSchema(name: String): Pair<Int, String> =
                FileMasterStateSnapshot.readSchema(File(candidateDir, name))

            override fun candidateFilePath(name: String): String = File(candidateDir, name).absolutePath

            override fun openVerifyCommitted(name: String): SQLiteConnection =
                BundledSQLiteDriver().open(File(candidateDir, name).absolutePath, SQLITE_OPEN_READWRITE)

            override fun beforeReceiptPublish() = this@JcaSqliteHeldCandidateMigrationRunner.beforeReceiptPublish()
            override fun beforeCommitCleanup() = this@JcaSqliteHeldCandidateMigrationRunner.beforeCommitCleanup()
            override fun markerCleanupError(message: String): Throwable = IOException(message)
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
        public const val MIGRATION_RECORD_FILE: String = CommonSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE
        public const val MIGRATION_COMMIT_FILE: String = CommonSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE
        public const val MIGRATION_CLEANUP_PENDING_FILE: String = CommonSqliteHeldCandidateMigrationRunner.MIGRATION_CLEANUP_PENDING_FILE

        /** Production Room 7..10 -> Room 10 recorded migration runner with full structural verification. */
        public fun forRoom10(
            restoreDirectory: File,
            directorySync: DirectorySync = DEFAULT_PLATFORM_DIRECTORY_SYNC,
            beforeReceiptPublish: () -> Unit = {},
            beforeCommitCleanup: () -> Unit = {},
            confirmFileAbsent: (File) -> Boolean = { file -> confirmFileAbsentNoFollow(file) },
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
            confirmFileAbsent: (File) -> Boolean = { file -> confirmFileAbsentNoFollow(file) },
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
    }
}
