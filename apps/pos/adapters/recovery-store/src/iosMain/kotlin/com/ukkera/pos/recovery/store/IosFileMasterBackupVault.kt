@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ukkera.pos.recovery.store

import com.ukkera.pos.types.DomainId
import platform.posix.ENOENT
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.rename
import platform.posix.unlink

/**
 * Private iOS archive directory with `0700` permissions, verified `NSURLIsExcludedFromBackupKey`,
 * atomic `rename` + parent-directory `fsync` publication, and append-only chain-head files.
 */
public class IosFileMasterBackupVault(
    private val directoryPath: String,
) : MasterBackupVault {
    init { require(directoryPath.startsWith("/")) { "Backup directory must be absolute" } }

    private fun ensure(): String {
        ensureIosPrivateDirectory(directoryPath)
        return directoryPath
    }

    private val delegate = CommonFileMasterBackupVault(
        object : BackupVaultFileOps {
            override suspend fun <T> runIo(block: () -> T): T = iosIo { block() }
            override fun listEntryNames(): List<String> = listIosDirectoryNames(ensure())

            override fun listRegularFileNames(): List<String> {
                val dir = ensure()
                return listIosDirectoryNames(dir).filter { iosIsRegularFile("$dir/$it") }
            }

            override fun regularFileSize(name: String): Long = iosFileSize("${ensure()}/$name")

            override fun readRegularFileBytes(name: String, maxBytes: Int): ByteArray =
                readIosFileBytes("${ensure()}/$name", maxBytes)

            override fun createArchiveWriter(backupId: DomainId, suffix: String): MasterBackupArchiveWriter {
                val dir = ensure()
                val partialPath = "$dir/.${backupId.value}.partial"
                val targetPath = "$dir/${backupId.value}$suffix"
                check(!iosPathExists(partialPath) && !iosPathExists(targetPath))
                val fd = openNoFollowCreateExclusive(partialPath)
                try {
                    excludeIosPathFromBackup(partialPath)
                } catch (failure: Throwable) {
                    close(fd)
                    unlink(partialPath)
                    throw failure
                }
                return object : MasterBackupArchiveWriter {
                    private var fdClosed = false
                    private var published = false

                    private fun closeFdChecked() {
                        if (!fdClosed) {
                            fdClosed = true
                            check(close(fd) == 0) { "close failed on partial archive (errno=$errno)" }
                        }
                    }

                    private fun closeFdBestEffort() {
                        if (!fdClosed) {
                            fdClosed = true
                            close(fd)
                        }
                    }

                    override suspend fun append(bytes: ByteArray) = iosIo {
                        check(!fdClosed && !published)
                        writeAllToFd(fd, bytes)
                    }

                    override suspend fun publish() = iosIo {
                        check(!fdClosed && !published)
                        try {
                            check(fsync(fd) == 0) { "fsync failed on partial archive (errno=$errno)" }
                            closeFdChecked()
                            check(!iosPathExists(targetPath)) { "Backup archive already exists" }
                            excludeIosPathFromBackup(partialPath)
                            check(rename(partialPath, targetPath) == 0) {
                                "Atomic rename failed for backup archive (errno=$errno)"
                            }
                            syncIosDirectory(dir)
                            published = true
                        } catch (failure: Throwable) {
                            closeFdBestEffort()
                            throw failure
                        }
                    }

                    override suspend fun abort() = iosIo {
                        closeFdBestEffort()
                        if (!published && iosPathExists(partialPath)) {
                            unlink(partialPath)
                        }
                        Unit
                    }
                }
            }

            override fun openArchiveReader(backupId: DomainId, suffix: String): MasterBackupArchiveReader {
                val path = "${ensure()}/${backupId.value}$suffix"
                val (fd, totalLength) = openRegularFileReadOnly(path)
                return object : MasterBackupArchiveReader {
                    private var offset = 0L
                    private var closed = false
                    override suspend fun readExactly(count: Int): ByteArray = iosIo {
                        require(count >= 0)
                        check(!closed)
                        check(totalLength - offset >= count.toLong()) { "Truncated archive" }
                        if (count == 0) return@iosIo ByteArray(0)
                        val out = ByteArray(count)
                        preadAllFromFd(fd, out, offset)
                        offset += count.toLong()
                        out
                    }
                    override suspend fun atEnd(): Boolean = iosIo { !closed && offset == totalLength }
                    override suspend fun close() = iosIo {
                        if (!closed) {
                            closed = true
                            close(fd)
                        }
                    }
                }
            }

            override fun deleteArchive(backupId: DomainId, suffix: String) {
                val dir = ensure()
                val path = "$dir/${backupId.value}$suffix"
                if (iosPathExists(path)) {
                    check(unlink(path) == 0) { "Failed to delete backup archive (errno=$errno)" }
                    syncIosDirectory(dir)
                }
            }

            override fun writeChainHeadAtomic(targetName: String, bytes: ByteArray) {
                writeIosPrivateFileAtomic("${ensure()}/$targetName", bytes, replaceExisting = false)
            }

            override fun deleteSupersededChainHeads(names: List<String>) {
                val dir = ensure()
                for (name in names) {
                    val oldPath = "$dir/$name"
                    if (unlink(oldPath) != 0) {
                        check(errno == ENOENT) { "Failed to remove superseded chain head (errno=$errno)" }
                    }
                }
                syncIosDirectory(dir)
            }
        },
    )

    override suspend fun archiveIds(): List<DomainId> = delegate.archiveIds()
    override suspend fun create(backupId: DomainId): MasterBackupArchiveWriter = delegate.create(backupId)
    override suspend fun open(backupId: DomainId): MasterBackupArchiveReader = delegate.open(backupId)
    override suspend fun delete(backupId: DomainId): Unit = delegate.delete(backupId)
    override suspend fun readChainHead(): ByteArray? = delegate.readChainHead()
    override suspend fun writeChainHead(bytes: ByteArray): Unit = delegate.writeChainHead(bytes)

    override fun toString(): String = "IosFileMasterBackupVault([REDACTED])"
}
