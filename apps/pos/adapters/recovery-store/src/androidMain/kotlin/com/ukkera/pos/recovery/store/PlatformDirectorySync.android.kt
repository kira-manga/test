package com.ukkera.pos.recovery.store

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.IOException

internal actual fun defaultPlatformDirectorySync(directory: File) {
    val canonical = directory.canonicalFile
    val before = try {
        Os.lstat(canonical.path)
    } catch (failure: ErrnoException) {
        throw IOException("Unable to inspect backup directory before fsync", failure)
    }
    if (!OsConstants.S_ISDIR(before.st_mode)) {
        throw IOException("Backup directory path is not a directory")
    }
    // O_DIRECTORY is not a public Android OsConstants constant: open read-only with
    // O_NOFOLLOW|O_NONBLOCK, verify fstat identity matches the directory, then fsync.
    val descriptor = try {
        Os.open(
            canonical.path,
            OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK,
            0,
        )
    } catch (failure: ErrnoException) {
        throw IOException("Unable to open backup directory for fsync", failure)
    }
    try {
        val opened = Os.fstat(descriptor)
        if (!OsConstants.S_ISDIR(opened.st_mode) ||
            opened.st_dev != before.st_dev ||
            opened.st_ino != before.st_ino
        ) {
            throw IOException("Backup directory identity changed during fsync")
        }
        Os.fsync(descriptor)
    } catch (failure: ErrnoException) {
        throw IOException("Backup directory fsync failed", failure)
    } finally {
        runCatching { Os.close(descriptor) }
    }
}

internal actual fun publishDurableRename(
    source: File,
    target: File,
    replaceExisting: Boolean,
    directorySync: DirectorySync,
    usingDefaultDirectorySync: Boolean,
) {
    val parent = target.parentFile ?: throw IOException("Target has no parent directory: ${target.name}")
    val sourceParent = source.parentFile
    if (!replaceExisting && !confirmFileAbsentNoFollow(target)) {
        throw IOException("Refusing to overwrite existing backup target: ${target.name}")
    }
    try {
        Os.rename(source.path, target.path)
    } catch (failure: ErrnoException) {
        throw IOException("Unable to publish durable target: ${target.name}", failure)
    }
    directorySync.sync(parent)
    if (sourceParent != null && sourceParent.canonicalFile != parent.canonicalFile) {
        directorySync.sync(sourceParent)
    }
}

internal actual fun deleteDurableFile(
    target: File,
    directorySync: DirectorySync,
    usingDefaultDirectorySync: Boolean,
) {
    val parent = target.parentFile ?: throw IOException("Target has no parent directory: ${target.name}")
    val stat = try {
        Os.lstat(target.path)
    } catch (failure: ErrnoException) {
        throw IOException("Unable to inspect durable target before delete: ${target.name}", failure)
    }
    if (!OsConstants.S_ISREG(stat.st_mode)) {
        throw IOException("Refusing to delete non-regular durable target: ${target.name}")
    }
    try {
        Os.remove(target.path)
    } catch (failure: ErrnoException) {
        throw IOException("Unable to delete durable target: ${target.name}", failure)
    }
    directorySync.sync(parent)
}

internal actual fun confirmFileAbsentNoFollow(file: File): Boolean = try {
    Os.lstat(file.path)
    false
} catch (failure: ErrnoException) {
    failure.errno == OsConstants.ENOENT || failure.errno == OsConstants.ENOTDIR
}
