package com.ukkera.pos.android

import android.app.Application
import android.os.Process
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.ukkera.pos.android.files.AndroidNativeFiles
import java.io.File
import java.io.FileDescriptor

/**
 * Shared POSIX private-directory and descriptor I/O helper for Android setup/lifecycle/launch
 * stores. Centralizes uncertain-close latching, `O_NOFOLLOW` + UID/mode verification,
 * `fsync` directory durability, and `EINTR`-retried `Os.read` / `Os.write` loops.
 */
internal class AndroidPrivateFileStoreHelper(
    private val application: Application,
    private val directoryName: String,
    private val maximumBytes: Int,
) {
    var closureUncertain: Boolean = false
        private set

    inline fun <T> protectedIo(block: () -> T): T {
        check(!closureUncertain) { "Native storage closure remains unresolved" }
        return try {
            block()
        } catch (failure: Throwable) {
            if (failure is AndroidNativeFiles.ClosureUncertainException ||
                failure.suppressed.any { it is AndroidNativeFiles.ClosureUncertainException }
            ) {
                closureUncertain = true
            }
            throw failure
        }
    }

    fun openDescriptor(path: String, flags: Int, mode: Int): FileDescriptor =
        protectedIo { AndroidNativeFiles.open(path, flags, mode) }

    fun closeDescriptor(descriptor: FileDescriptor) =
        protectedIo { AndroidNativeFiles.close(descriptor) }

    fun checkDirectory(root: File) {
        val stat = Os.lstat(root.path)
        require(
            OsConstants.S_ISDIR(stat.st_mode) &&
                stat.st_uid == Process.myUid() &&
                (stat.st_mode and 511) == 448,
        )
    }

    fun directory(create: Boolean): File? {
        check(!closureUncertain) { "Native storage closure remains unresolved" }
        val root = File(application.noBackupFilesDir, directoryName)
        val stat = try {
            Os.lstat(root.path)
        } catch (missing: ErrnoException) {
            if (missing.errno != OsConstants.ENOENT) throw missing
            if (!create) return null
            Os.mkdir(root.path, 448) // 0700, private application directory.
            forceDirectory(application.noBackupFilesDir)
            Os.lstat(root.path)
        }
        require(
            OsConstants.S_ISDIR(stat.st_mode) &&
                stat.st_uid == Process.myUid() &&
                (stat.st_mode and 511) == 448,
        )
        return root
    }

    fun regular(file: File) {
        val stat = Os.lstat(file.path)
        require(
            OsConstants.S_ISREG(stat.st_mode) &&
                stat.st_uid == Process.myUid() &&
                stat.st_nlink == 1L &&
                (stat.st_mode and 511) == 384 &&
                stat.st_size <= maximumBytes.toLong(),
        )
    }

    fun listDirectoryNames(root: File, maxEntries: Int? = null, allowedNames: Set<String>? = null): List<String> {
        val names = mutableListOf<String>()
        protectedIo {
            AndroidNativeFiles.openDirectory(root.path).use { cursor ->
                while (true) {
                    val name = cursor.nextName() ?: break
                    if (maxEntries != null) require(names.size < maxEntries)
                    if (allowedNames != null) require(name in allowedNames)
                    names.add(name)
                }
            }
        }
        return names
    }

    fun readBytes(root: File, name: String, precheckLstat: Boolean = true): ByteArray {
        val file = File(root, name)
        if (precheckLstat) regular(file)
        val path = file.path
        val descriptor = openDescriptor(path, OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW, 0)
        var bytes: ByteArray? = null
        try {
            val stat = Os.fstat(descriptor)
            require(
                OsConstants.S_ISREG(stat.st_mode) &&
                    stat.st_uid == Process.myUid() &&
                    stat.st_nlink == 1L &&
                    (stat.st_mode and 511) == 384 &&
                    stat.st_size in 1L..maximumBytes.toLong(),
            )
            val value = ByteArray(stat.st_size.toInt())
            bytes = value
            readExactWithEintrRetry(descriptor, value)
            val current = Os.lstat(path)
            require(
                current.st_dev == stat.st_dev &&
                    current.st_ino == stat.st_ino &&
                    current.st_size == stat.st_size,
            )
            return value
        } catch (failure: Throwable) {
            bytes?.fill(0)
            throw failure
        } finally {
            try {
                closeDescriptor(descriptor)
            } catch (failure: Throwable) {
                bytes?.fill(0)
                throw failure
            }
        }
    }

    fun forceDirectory(file: File, verifyIdentity: Boolean = true) {
        val expected = if (verifyIdentity) {
            Os.lstat(file.path).also { stat ->
                require(
                    OsConstants.S_ISDIR(stat.st_mode) &&
                        stat.st_uid == Process.myUid() &&
                        (stat.st_mode and OsConstants.S_IWOTH) == 0,
                )
            }
        } else null
        // O_DIRECTORY is not public in Android's OsConstants. A nonblocking/no-follow
        // open and exact descriptor identity/mode checks reject a substituted non-directory.
        val descriptor = openDescriptor(
            file.path,
            OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK,
            0,
        )
        try {
            val stat = Os.fstat(descriptor)
            require(
                OsConstants.S_ISDIR(stat.st_mode) &&
                    stat.st_uid == Process.myUid() &&
                    (stat.st_mode and OsConstants.S_IWOTH) == 0,
            )
            if (expected != null) {
                require(
                    stat.st_dev == expected.st_dev &&
                        stat.st_ino == expected.st_ino &&
                        stat.st_gid == expected.st_gid &&
                        stat.st_mode == expected.st_mode,
                )
            }
            Os.fsync(descriptor)
            if (expected != null) {
                val current = Os.lstat(file.path)
                require(
                    current.st_dev == stat.st_dev &&
                        current.st_ino == stat.st_ino &&
                        current.st_uid == stat.st_uid &&
                        current.st_gid == stat.st_gid &&
                        current.st_mode == stat.st_mode,
                )
            }
        } finally {
            closeDescriptor(descriptor)
        }
    }

    companion object {
        fun writeAllWithEintrRetry(descriptor: FileDescriptor, bytes: ByteArray) {
            var offset = 0
            while (offset < bytes.size) {
                val written = try {
                    Os.write(descriptor, bytes, offset, bytes.size - offset)
                } catch (interrupted: ErrnoException) {
                    if (interrupted.errno == OsConstants.EINTR) continue
                    throw interrupted
                }
                require(written > 0)
                offset += written
            }
        }

        fun readExactWithEintrRetry(descriptor: FileDescriptor, target: ByteArray) {
            var offset = 0
            while (offset < target.size) {
                val count = try {
                    Os.read(descriptor, target, offset, target.size - offset)
                } catch (interrupted: ErrnoException) {
                    if (interrupted.errno == OsConstants.EINTR) continue
                    throw interrupted
                }
                require(count > 0)
                offset += count
            }
            val eofProbe = ByteArray(1)
            while (true) {
                val extra = try {
                    Os.read(descriptor, eofProbe, 0, 1)
                } catch (interrupted: ErrnoException) {
                    if (interrupted.errno == OsConstants.EINTR) continue
                    throw interrupted
                }
                require(extra == 0)
                break
            }
        }
    }
}
