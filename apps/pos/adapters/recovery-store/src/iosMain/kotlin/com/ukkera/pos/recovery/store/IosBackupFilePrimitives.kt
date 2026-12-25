@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_DIRECTORY
import platform.posix.O_EXCL
import platform.posix.O_NOFOLLOW
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.S_IRUSR
import platform.posix.S_IWUSR
import platform.posix.S_IXUSR
import platform.posix.chmod
import platform.posix.close
import platform.posix.closedir
import platform.posix.errno
import platform.posix.fstat
import platform.posix.fsync
import platform.posix.lstat
import platform.posix.mkdir
import platform.posix.open
import platform.posix.opendir
import platform.posix.pread
import platform.posix.read
import platform.posix.readdir
import platform.posix.rename
import platform.posix.stat
import platform.posix.unlink
import platform.posix.write

private const val SQLITE_OPEN_URI_FLAG: Int = 0x00000040

internal expect val iosBackupPhysicalDeviceTarget: Boolean

internal suspend inline fun <T> iosIo(crossinline block: suspend () -> T): T =
    withContext(Dispatchers.IO) { block() }

internal fun iosImmutableReadOnlyUri(path: String): String = buildString(path.length + 24) {
    append("file:")
    if (!path.startsWith("/")) append('/')
    for (ch in path) {
        when (ch) {
            '%' -> append("%25")
            '?' -> append("%3F")
            '#' -> append("%23")
            else -> append(ch)
        }
    }
    append("?immutable=1")
}

internal fun openIosImmutableReadOnly(filePath: String): SQLiteConnection {
    val conn = BundledSQLiteDriver().open(
        iosImmutableReadOnlyUri(filePath),
        SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW or SQLITE_OPEN_URI_FLAG,
    )
    return try {
        conn.execSql("PRAGMA trusted_schema=OFF")
        conn
    } catch (failure: Throwable) {
        runCatching { conn.close() }
        throw failure
    }
}

internal fun excludeIosPathFromBackup(path: String) = memScoped {
    val url = NSURL.fileURLWithPath(path)
    val err = alloc<ObjCObjectVar<NSError?>>()
    check(url.setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = err.ptr)) {
        "Failed to set NSURLIsExcludedFromBackupKey: ${err.value?.localizedDescription ?: "unknown error"}"
    }
    applyIosBackupFileProtection(path)
}

internal fun applyIosBackupFileProtection(path: String) = memScoped {
    val expected = checkNotNull(NSFileProtectionCompleteUntilFirstUserAuthentication) {
        "NSFileProtectionCompleteUntilFirstUserAuthentication unavailable"
    }
    val key = checkNotNull(NSFileProtectionKey) { "NSFileProtectionKey unavailable" }
    val err = alloc<ObjCObjectVar<NSError?>>()
    val assigned = NSFileManager.defaultManager.setAttributes(
        attributes = mapOf<Any?, Any?>(key to expected),
        ofItemAtPath = path,
        error = err.ptr,
    )
    if (iosBackupPhysicalDeviceTarget) {
        check(assigned) {
            "Failed to set NSFileProtectionCompleteUntilFirstUserAuthentication: ${err.value?.localizedDescription ?: "unknown error"}"
        }
        val observedErr = alloc<ObjCObjectVar<NSError?>>()
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = observedErr.ptr)
        val observed = attrs?.get(key) as? String
        check(observed == expected) {
            "iOS backup file protection missing or mismatched: expected=$expected observed=${observed ?: "absent"}"
        }
    }
}

internal fun ensureIosPrivateDirectory(path: String) {
    if (!iosPathExists(path)) {
        val parent = parentPath(path)
        if (parent.isNotEmpty() && parent != path && !iosPathExists(parent)) {
            ensureIosPrivateDirectory(parent)
        }
        val rc = mkdir(path, (S_IRUSR or S_IWUSR or S_IXUSR).toUShort())
        check(rc == 0 || iosIsDirectory(path)) { "Failed to create private directory (errno=$errno)" }
    }
    check(iosIsDirectory(path)) { "Expected private directory at path" }
    check(chmod(path, (S_IRUSR or S_IWUSR or S_IXUSR).toUShort()) == 0) {
        "Failed to restrict private directory permissions (errno=$errno)"
    }
    excludeIosPathFromBackup(path)
}

internal fun writeIosPrivateFileAtomic(path: String, bytes: ByteArray, replaceExisting: Boolean) {
    val dir = parentPath(path)
    ensureIosPrivateDirectory(dir)
    if (!replaceExisting) check(!iosPathExists(path)) { "Target file already exists" }
    val tmpPath = "$dir/.tmp-${DomainId.random().value}"
    val fd = openNoFollowCreateExclusive(tmpPath)
    var fdClosed = false
    try {
        writeAllToFd(fd, bytes)
        check(fsync(fd) == 0) { "fsync failed on temporary file (errno=$errno)" }
        fdClosed = true
        check(close(fd) == 0) { "close failed on temporary file (errno=$errno)" }
        excludeIosPathFromBackup(tmpPath)
        if (!replaceExisting) check(!iosPathExists(path)) { "Target file appeared before rename" }
        check(rename(tmpPath, path) == 0) { "Atomic rename failed (errno=$errno)" }
        syncIosDirectory(dir)
    } catch (failure: Throwable) {
        if (!fdClosed) {
            fdClosed = true
            close(fd)
        }
        unlink(tmpPath)
        throw failure
    }
}

internal fun copyIosFileSynced(sourcePath: String, destinationPath: String) {
    val (srcFd, _) = openRegularFileReadOnly(sourcePath)
    var dstFd = -1
    var dstClosed = false
    try {
        dstFd = openNoFollowCreateExclusive(destinationPath)
        excludeIosPathFromBackup(destinationPath)
        val buf = ByteArray(64 * 1024)
        buf.usePinned { pinned ->
            while (true) {
                val n = read(srcFd, pinned.addressOf(0), buf.size.toULong())
                if (n < 0L) {
                    if (errno == EINTR) continue
                    error("Read error copying snapshot (errno=$errno)")
                }
                if (n == 0L) break
                val slice = if (n.toInt() == buf.size) buf else buf.copyOf(n.toInt())
                writeAllToFd(dstFd, slice)
            }
        }
        check(fsync(dstFd) == 0) { "fsync failed on copied database (errno=$errno)" }
        dstClosed = true
        check(close(dstFd) == 0) { "close failed on copied database (errno=$errno)" }
    } catch (failure: Throwable) {
        if (dstFd >= 0 && !dstClosed) {
            dstClosed = true
            close(dstFd)
        }
        unlink(destinationPath)
        throw failure
    } finally {
        close(srcFd)
    }
}

internal fun fsyncIosFilePath(path: String) {
    val (fd, _) = openRegularFileReadOnly(path)
    try {
        check(fsync(fd) == 0) { "fsync failed on file (errno=$errno)" }
    } finally {
        check(close(fd) == 0) { "close failed on file (errno=$errno)" }
    }
}

internal fun unlinkIosBestEffort(path: String) {
    if (iosPathExists(path)) {
        unlink(path)
    }
}

internal fun unlinkIosCheckedIfPresent(path: String) {
    if (iosPathExists(path)) {
        if (unlink(path) != 0) {
            check(errno == ENOENT) { "Failed to unlink file (errno=$errno)" }
        }
    }
}

internal fun cleanupIosStagedDbAndSidecars(stagedDbPath: String) {
    unlinkIosBestEffort(stagedDbPath)
    unlinkIosBestEffort("$stagedDbPath-wal")
    unlinkIosBestEffort("$stagedDbPath-shm")
}

internal fun syncIosDirectory(dirPath: String) {
    val fd = openWithEintrRetry(dirPath, O_RDONLY or O_NOFOLLOW or O_DIRECTORY)
    check(fd >= 0) { "Failed to open directory for fsync (errno=$errno)" }
    try {
        check(fsync(fd) == 0) { "Directory fsync failed (errno=$errno)" }
    } finally {
        check(close(fd) == 0) { "Directory close failed (errno=$errno)" }
    }
}

private fun openWithEintrRetry(path: String, flags: Int, mode: Int = 0): Int {
    while (true) {
        val fd = if (mode != 0) open(path, flags, mode) else open(path, flags)
        if (fd >= 0 || errno != EINTR) return fd
    }
}

internal fun openNoFollowCreateExclusive(path: String): Int {
    val fd = openWithEintrRetry(
        path,
        O_WRONLY or O_CREAT or O_EXCL or O_NOFOLLOW,
        S_IRUSR or S_IWUSR,
    )
    check(fd >= 0) { "Failed to create private file (errno=$errno)" }
    return fd
}

internal fun openRegularFileReadOnly(path: String): Pair<Int, Long> {
    val fd = openWithEintrRetry(path, O_RDONLY or O_NOFOLLOW)
    check(fd >= 0) { "Failed to open file read-only (errno=$errno)" }
    return try {
        val size = memScoped {
            val st = alloc<stat>()
            check(fstat(fd, st.ptr) == 0) { "fstat failed (errno=$errno)" }
            check((st.st_mode.toInt() and S_IFMT) == S_IFREG) { "Path is not a regular file" }
            st.st_size
        }
        fd to size
    } catch (failure: Throwable) {
        close(fd)
        throw failure
    }
}

internal fun writeAllToFd(fd: Int, bytes: ByteArray) {
    if (bytes.isEmpty()) return
    var written = 0
    bytes.usePinned { pinned ->
        while (written < bytes.size) {
            val n = write(fd, pinned.addressOf(written), (bytes.size - written).toULong())
            if (n < 0L) {
                if (errno == EINTR) continue
                error("Write failed (errno=$errno)")
            }
            check(n > 0L) { "Zero-byte write (errno=$errno)" }
            written += n.toInt()
        }
    }
}

internal fun preadAllFromFd(fd: Int, out: ByteArray, startOffset: Long) {
    var done = 0
    out.usePinned { pinned ->
        while (done < out.size) {
            val n = pread(fd, pinned.addressOf(done), (out.size - done).toULong(), startOffset + done)
            if (n < 0L) {
                if (errno == EINTR) continue
                error("pread failed (errno=$errno)")
            }
            check(n > 0L) { "Unexpected EOF during pread" }
            done += n.toInt()
        }
    }
}

internal fun readIosFileBytes(path: String, maxBytes: Int): ByteArray {
    val (fd, size) = openRegularFileReadOnly(path)
    try {
        check(size in 0L..maxBytes.toLong()) { "File size out of bounds ($size)" }
        if (size == 0L) return ByteArray(0)
        val out = ByteArray(size.toInt())
        var done = 0
        out.usePinned { pinned ->
            while (done < out.size) {
                val n = read(fd, pinned.addressOf(done), (out.size - done).toULong())
                if (n < 0L) {
                    if (errno == EINTR) continue
                    error("Read failed (errno=$errno)")
                }
                check(n > 0L) { "Unexpected EOF reading file" }
                done += n.toInt()
            }
        }
        return out
    } finally {
        close(fd)
    }
}

internal fun listIosDirectoryNames(dirPath: String): List<String> {
    val dir = opendir(dirPath) ?: error("Directory unreadable")
    val out = mutableListOf<String>()
    try {
        while (true) {
            val entry = readdir(dir) ?: break
            val name = entry.pointed.d_name.toKString()
            if (name != "." && name != "..") out += name
        }
    } finally {
        closedir(dir)
    }
    return out
}

internal fun iosPathExists(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0
}

internal fun iosIsDirectory(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0 && (st.st_mode.toInt() and S_IFMT) == S_IFDIR
}

internal fun iosIsRegularFile(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0 && (st.st_mode.toInt() and S_IFMT) == S_IFREG
}

internal fun iosFileSize(path: String): Long = memScoped {
    val st = alloc<stat>()
    check(lstat(path, st.ptr) == 0) { "stat failed (errno=$errno)" }
    check((st.st_mode.toInt() and S_IFMT) == S_IFREG) { "Path is not a regular file" }
    st.st_size
}

internal fun parentPath(path: String): String {
    val trimmed = path.trimEnd('/')
    val idx = trimmed.lastIndexOf('/')
    return if (idx <= 0) "/" else trimmed.substring(0, idx)
}
