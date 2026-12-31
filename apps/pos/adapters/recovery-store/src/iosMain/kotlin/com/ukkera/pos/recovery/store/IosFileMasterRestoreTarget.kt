@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import com.ukkera.pos.types.DomainId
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

    private fun joinPath(vararg segments: String): String =
        if (segments.isEmpty()) directoryPath else "$directoryPath/${segments.joinToString("/")}"

    private fun joinList(segments: List<String>): String =
        if (segments.isEmpty()) directoryPath else "$directoryPath/${segments.joinToString("/")}"

    private val delegate = CommonFileMasterRestoreTarget(
        ops = object : RestoreTargetFileOps {
            override suspend fun <T> runIo(block: () -> T): T = iosIo { block() }
            override fun rootExists(): Boolean = iosPathExists(directoryPath)
            override fun rootIsDirectory(): Boolean = iosIsDirectory(directoryPath)
            override fun listRootEntryNames(): List<String> = listIosDirectoryNames(directoryPath)
            override fun childExists(vararg segments: String): Boolean = iosPathExists(joinPath(*segments))
            override fun childIsDirectory(vararg segments: String): Boolean = iosIsDirectory(joinPath(*segments))
            override fun childIsRegularFile(vararg segments: String): Boolean = iosIsRegularFile(joinPath(*segments))
            override fun confirmChildAbsentNoFollow(vararg segments: String): Boolean = !iosPathExists(joinPath(*segments))
            override fun childFileSize(vararg segments: String): Long = iosFileSize(joinPath(*segments))
            override fun readChildBytes(maxBytes: Int, vararg segments: String): ByteArray =
                readIosFileBytes(joinPath(*segments), maxBytes)

            override fun ensurePrivateDirectory(vararg segments: String) {
                ensureIosPrivateDirectory(joinPath(*segments))
            }

            override fun writeChildAtomic(bytes: ByteArray, replaceExisting: Boolean, vararg segments: String) {
                writeIosPrivateFileAtomic(joinPath(*segments), bytes, replaceExisting = replaceExisting)
            }

            override fun durableRename(
                sourceSegments: List<String>,
                targetSegments: List<String>,
                replaceExisting: Boolean,
            ) {
                val src = joinList(sourceSegments)
                val dst = joinList(targetSegments)
                if (!replaceExisting) check(!iosPathExists(dst)) { "Restore target already exists" }
                excludeIosPathFromBackup(src)
                check(rename(src, dst) == 0) { "Failed to durably rename restore entry (errno=$errno)" }
                val dstParent = parentPath(dst)
                syncIosDirectory(dstParent)
                val srcParent = parentPath(src)
                if (srcParent != dstParent) syncIosDirectory(srcParent)
            }

            override fun openStageWriter(stageName: String, dbName: String): RestoreStageWriter {
                val stagePath = "$directoryPath/$stageName"
                ensureIosPrivateDirectory(stagePath)
                val dbPath = "$stagePath/$dbName"
                val fd = openNoFollowCreateExclusive(dbPath)
                try {
                    excludeIosPathFromBackup(dbPath)
                } catch (failure: Throwable) {
                    close(fd)
                    unlink(dbPath)
                    rmdir(stagePath)
                    throw failure
                }
                return object : RestoreStageWriter {
                    private var fdClosed = false

                    private fun closeFdChecked() {
                        if (!fdClosed) {
                            fdClosed = true
                            check(close(fd) == 0) { "close failed on restore stage (errno=$errno)" }
                        }
                    }

                    override fun write(bytes: ByteArray) {
                        check(!fdClosed)
                        writeAllToFd(fd, bytes)
                    }

                    override fun syncAndClose() {
                        if (!fdClosed) {
                            try {
                                check(fsync(fd) == 0) { "fsync failed on restore stage (errno=$errno)" }
                                closeFdChecked()
                            } catch (failure: Throwable) {
                                closeBestEffort()
                                throw failure
                            }
                        }
                    }

                    override fun closeBestEffort() {
                        if (!fdClosed) {
                            fdClosed = true
                            close(fd)
                        }
                    }
                }
            }

            override suspend fun measureStageDatabase(stageName: String, dbName: String): Pair<Long, String> =
                IosFileMasterStateSnapshot.measure("$directoryPath/$stageName/$dbName")

            override fun openStageDatabaseImmutableReadOnly(stageName: String, dbName: String): SQLiteConnection =
                openIosImmutableReadOnly("$directoryPath/$stageName/$dbName")

            override fun abortStage(stageName: String, dbName: String) {
                val stagePath = "$directoryPath/$stageName"
                val dbPath = "$stagePath/$dbName"
                if (iosIsRegularFile(dbPath) && iosFileSize(dbPath) == 0L) {
                    unlink(dbPath)
                }
                if (iosIsDirectory(stagePath) && listIosDirectoryNames(stagePath).isEmpty()) {
                    rmdir(stagePath)
                }
                syncIosDirectory(directoryPath)
            }
        },
        interruptedStageMarker = INTERRUPTED_STAGE_MARKER,
        maxHeldRecordBytes = MAX_HELD_RECORD_BYTES,
    )

    override suspend fun condition(): MasterRestoreTargetCondition = delegate.condition()
    override suspend fun readUnreceiptedHeldCandidateRecord(): ByteArray? = delegate.readUnreceiptedHeldCandidateRecord()
    override suspend fun abandonedStageIds(): List<String> = delegate.abandonedStageIds()
    override suspend fun quarantineAbandonedStages(): List<String> = delegate.quarantineAbandonedStages()
    override suspend fun beginStage(backupId: DomainId): MasterRestoreStage = delegate.beginStage(backupId)

    override fun toString(): String = "IosFileMasterRestoreTarget([REDACTED])"

    public companion object {
        public const val CANDIDATE: String = CommonFileMasterRestoreTarget.CANDIDATE
        public const val DATABASE: String = CommonFileMasterRestoreTarget.DATABASE
        public const val HELD: String = CommonFileMasterRestoreTarget.HELD
        public const val QUARANTINE: String = CommonFileMasterRestoreTarget.QUARANTINE
        public const val STAGE_PREFIX: String = CommonFileMasterRestoreTarget.STAGE_PREFIX
        public const val MIGRATION_RECORD_FILE: String = CommonFileMasterRestoreTarget.MIGRATION_RECORD_FILE
        private const val INTERRUPTED_STAGE_MARKER: String = "INTERRUPTED_STAGE_QUARANTINED"
        private const val MAX_HELD_RECORD_BYTES: Long = 1024L * 1024L
    }
}
