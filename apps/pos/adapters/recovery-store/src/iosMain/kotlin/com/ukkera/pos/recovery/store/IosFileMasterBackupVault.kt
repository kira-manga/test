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

    override suspend fun archiveIds(): List<DomainId> = iosIo {
        listIosDirectoryNames(ensure())
            .filter { it.endsWith(SUFFIX) }
            .mapNotNull { name -> runCatching { DomainId(name.removeSuffix(SUFFIX)) }.getOrNull() }
            .sortedBy { it.value }
    }

    override suspend fun create(backupId: DomainId): MasterBackupArchiveWriter = iosIo {
        val dir = ensure()
        val partialPath = "$dir/.${backupId.value}.partial"
        val targetPath = "$dir/${backupId.value}$SUFFIX"
        check(!iosPathExists(partialPath) && !iosPathExists(targetPath))
        val fd = openNoFollowCreateExclusive(partialPath)
        try {
            excludeIosPathFromBackup(partialPath)
        } catch (failure: Throwable) {
            close(fd)
            unlink(partialPath)
            throw failure
        }
        object : MasterBackupArchiveWriter {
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
                    check(rename(partialPath, targetPath) == 0) { "Atomic rename failed for backup archive (errno=$errno)" }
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

    override suspend fun open(backupId: DomainId): MasterBackupArchiveReader = iosIo {
        val path = "${ensure()}/${backupId.value}$SUFFIX"
        val (fd, totalLength) = openRegularFileReadOnly(path)
        object : MasterBackupArchiveReader {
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

    override suspend fun delete(backupId: DomainId): Unit = iosIo {
        val dir = ensure()
        val path = "$dir/${backupId.value}$SUFFIX"
        if (iosPathExists(path)) {
            check(unlink(path) == 0) { "Failed to delete backup archive (errno=$errno)" }
            syncIosDirectory(dir)
        }
    }

    override suspend fun readChainHead(): ByteArray? = iosIo {
        val heads = headFiles()
        heads.lastOrNull()?.let { (_, path) ->
            val len = iosFileSize(path)
            check(len in 1L..MAX_HEAD)
            readIosFileBytes(path, MAX_HEAD)
        }
    }

    override suspend fun writeChainHead(bytes: ByteArray): Unit = iosIo {
        require(bytes.size in 1..MAX_HEAD)
        val dir = ensure()
        val heads = headFiles()
        val next = (heads.lastOrNull()?.first ?: 0L) + 1L
        val targetPath = "$dir/$HEAD_PREFIX${next.toString().padStart(19, '0')}"
        writeIosPrivateFileAtomic(targetPath, bytes, replaceExisting = false)
        heads.dropLast(1).forEach { (_, oldPath) ->
            if (unlink(oldPath) != 0) {
                check(errno == ENOENT) { "Failed to remove superseded chain head (errno=$errno)" }
            }
        }
        syncIosDirectory(dir)
    }

    private fun headFiles(): List<Pair<Long, String>> {
        val dir = ensure()
        return listIosDirectoryNames(dir)
            .filter { it.startsWith(HEAD_PREFIX) }
            .mapNotNull { name ->
                val full = "$dir/$name"
                if (!iosIsRegularFile(full)) null
                else name.removePrefix(HEAD_PREFIX).toLongOrNull()?.let { it to full }
            }
            .sortedBy { it.first }
    }

    override fun toString(): String = "IosFileMasterBackupVault([REDACTED])"

    private companion object {
        const val SUFFIX = ".ukmsb"
        const val HEAD_PREFIX = "chain-head."
        const val MAX_HEAD = 4096
    }
}
