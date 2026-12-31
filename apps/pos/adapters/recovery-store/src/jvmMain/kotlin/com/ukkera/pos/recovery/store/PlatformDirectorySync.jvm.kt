package com.ukkera.pos.recovery.store

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.win32.StdCallLibrary
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

internal const val WIN_MOVEFILE_REPLACE_EXISTING: Int = 0x1
internal const val WIN_MOVEFILE_WRITE_THROUGH: Int = 0x8
internal const val WIN_DELETE_ACCESS: Int = 0x00010000
internal const val WIN_SHARE_EXCLUSIVE: Int = 0
internal const val WIN_OPEN_EXISTING: Int = 3
internal const val WIN_FILE_ATTRIBUTE_NORMAL: Int = 0x00000080
internal const val WIN_FILE_FLAG_DELETE_ON_CLOSE: Int = 0x04000000
internal const val WIN_FILE_FLAG_WRITE_THROUGH: Int = 0x80000000.toInt()
internal val WIN_INVALID_HANDLE_VALUE: Pointer = Pointer.createConstant(-1L)

internal fun interface WindowsWriteThroughMove {
    fun move(source: Path, target: Path, flags: Int): Int
}

internal interface WindowsExclusiveDeleteFile {
    fun openExclusiveDeleteOnClose(
        target: Path,
        desiredAccess: Int,
        shareMode: Int,
        creationDisposition: Int,
        flagsAndAttributes: Int,
    ): Pointer?

    fun closeHandle(handle: Pointer): Int
}

internal actual fun defaultPlatformDirectorySync(directory: File) {
    syncDirectoryPath(directory.toPath())
}

internal fun syncDirectoryPath(path: Path) {
    if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
        throw IOException("Backup directory is not a regular directory: ${path.fileName ?: path}")
    }
    // POSIX filesystems (Linux/macOS) support opening a directory channel read-only and forcing
    // directory entries to durable storage. Non-POSIX filesystems cannot confirm directory
    // durability through FileChannel.open(READ); fail closed instead of acknowledging unconfirmed
    // publication. On Windows NTFS, durable renames and deletions use MoveFileExW(MOVEFILE_WRITE_THROUGH).
    if (!path.fileSystem.supportedFileAttributeViews().contains("posix")) {
        throw IOException(
            "Directory durability sync is unsupported on non-POSIX filesystem " +
                "(${path.fileSystem.provider().scheme}): ${path.fileName ?: path}",
        )
    }
    FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { channel ->
        channel.force(true)
    }
}

internal actual fun publishDurableRename(
    source: File,
    target: File,
    replaceExisting: Boolean,
    directorySync: DirectorySync,
    usingDefaultDirectorySync: Boolean,
) {
    publishDurablePath(
        source = source.toPath(),
        target = target.toPath(),
        replaceExisting = replaceExisting,
        directorySync = directorySync,
        usingDefaultDirectorySync = usingDefaultDirectorySync,
    )
}

internal actual fun deleteDurableFile(
    target: File,
    directorySync: DirectorySync,
    usingDefaultDirectorySync: Boolean,
) {
    deleteDurablePath(
        target = target.toPath(),
        directorySync = directorySync,
        usingDefaultDirectorySync = usingDefaultDirectorySync,
    )
}

internal actual fun confirmFileAbsentNoFollow(file: File): Boolean =
    Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)

internal fun publishDurablePath(
    source: Path,
    target: Path,
    replaceExisting: Boolean,
    directorySync: DirectorySync,
    usingDefaultDirectorySync: Boolean,
    isWindowsOs: Boolean = isWindowsHost(),
    fileStoreType: (Path) -> String = { p -> Files.getFileStore(p).type() },
    windowsMove: WindowsWriteThroughMove = defaultWindowsWriteThroughMove,
    windowsLastError: () -> Int = { Native.getLastError() },
) {
    val parent = target.parent ?: throw IOException("Target has no parent directory: $target")
    val sourceParent = source.parent
    if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
        throw IOException("Backup parent is not a directory: ${parent.fileName ?: parent}")
    }
    if (!replaceExisting && Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
        throw IOException("Refusing to overwrite existing backup target: ${target.fileName ?: target}")
    }
    val distinctSourceParent = sourceParent?.takeIf {
        Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) &&
            it.toAbsolutePath().normalize() != parent.toAbsolutePath().normalize()
    }
    if (!usingDefaultDirectorySync) {
        if (replaceExisting) {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } else {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
        }
        directorySync.sync(parent.toFile())
        if (distinctSourceParent != null) {
            directorySync.sync(distinctSourceParent.toFile())
        }
        return
    }
    if (parent.fileSystem.supportedFileAttributeViews().contains("posix")) {
        if (replaceExisting) {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } else {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
        }
        syncDirectoryPath(parent)
        if (distinctSourceParent != null) {
            syncDirectoryPath(distinctSourceParent)
        }
        return
    }
    if (isWindowsOs && parent.fileSystem == FileSystems.getDefault()) {
        publishWindowsNtfsWriteThrough(
            source = source,
            target = target,
            replaceExisting = replaceExisting,
            fileStoreType = fileStoreType,
            windowsMove = windowsMove,
            windowsLastError = windowsLastError,
        )
        return
    }
    throw IOException(
        "Durable publication is unsupported on non-POSIX filesystem " +
            "(${parent.fileSystem.provider().scheme}): ${parent.fileName ?: parent}",
    )
}

internal fun publishWindowsNtfsWriteThrough(
    source: Path,
    target: Path,
    replaceExisting: Boolean,
    fileStoreType: (Path) -> String = { p -> Files.getFileStore(p).type() },
    windowsMove: WindowsWriteThroughMove = defaultWindowsWriteThroughMove,
    windowsLastError: () -> Int = { Native.getLastError() },
) {
    val parent = target.parent ?: throw IOException("Target has no parent directory: $target")
    if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
        throw IOException("Backup parent is not a directory: ${parent.fileName ?: parent}")
    }
    if (!replaceExisting && Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
        throw IOException("Refusing to overwrite existing backup target: ${target.fileName ?: target}")
    }
    val fsType = fileStoreType(parent)
    if (!fsType.equals("NTFS", ignoreCase = true)) {
        throw IOException(
            "Windows backup publication requires NTFS journaled storage; refusing $fsType",
        )
    }
    source.parent?.let { srcParent ->
        val srcFsType = fileStoreType(srcParent)
        if (!srcFsType.equals("NTFS", ignoreCase = true)) {
            throw IOException(
                "Windows backup publication requires NTFS journaled source storage; refusing $srcFsType",
            )
        }
    }
    val flags = WIN_MOVEFILE_WRITE_THROUGH or (if (replaceExisting) WIN_MOVEFILE_REPLACE_EXISTING else 0)
    if (windowsMove.move(source, target, flags) == 0) {
        throw IOException(
            "Windows MoveFileExW write-through publication failed (error=${windowsLastError()})",
        )
    }
}

internal fun deleteDurablePath(
    target: Path,
    directorySync: DirectorySync,
    usingDefaultDirectorySync: Boolean,
    isWindowsOs: Boolean = isWindowsHost(),
    fileStoreType: (Path) -> String = { p -> Files.getFileStore(p).type() },
    windowsDelete: WindowsExclusiveDeleteFile = defaultWindowsExclusiveDeleteFile,
    windowsMove: WindowsWriteThroughMove = defaultWindowsWriteThroughMove,
    windowsLastError: () -> Int = { Native.getLastError() },
) {
    val parent = target.parent ?: throw IOException("Target has no parent directory: $target")
    if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
        throw IOException("Target is not a regular file: ${target.fileName ?: target}")
    }
    if (!usingDefaultDirectorySync) {
        Files.delete(target)
        directorySync.sync(parent.toFile())
        return
    }
    if (parent.fileSystem.supportedFileAttributeViews().contains("posix")) {
        Files.delete(target)
        syncDirectoryPath(parent)
        return
    }
    if (isWindowsOs && parent.fileSystem == FileSystems.getDefault()) {
        deleteWindowsNtfsWriteThrough(
            target = target,
            fileStoreType = fileStoreType,
            windowsDelete = windowsDelete,
            windowsMove = windowsMove,
            windowsLastError = windowsLastError,
        )
        return
    }
    throw IOException(
        "Durable deletion is unsupported on non-POSIX filesystem " +
            "(${parent.fileSystem.provider().scheme}): ${parent.fileName ?: parent}",
    )
}

internal fun deleteWindowsNtfsWriteThrough(
    target: Path,
    fileStoreType: (Path) -> String = { p -> Files.getFileStore(p).type() },
    windowsDelete: WindowsExclusiveDeleteFile = defaultWindowsExclusiveDeleteFile,
    windowsMove: WindowsWriteThroughMove = defaultWindowsWriteThroughMove,
    windowsLastError: () -> Int = { Native.getLastError() },
    confirmAbsent: (Path) -> Boolean = { p -> Files.notExists(p, LinkOption.NOFOLLOW_LINKS) },
) {
    val parent = target.parent ?: throw IOException("Target has no parent directory: $target")
    if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
        throw IOException("Target is not a regular file: ${target.fileName ?: target}")
    }
    val fsType = fileStoreType(parent)
    if (!fsType.equals("NTFS", ignoreCase = true)) {
        throw IOException(
            "Windows backup deletion requires NTFS journaled storage; refusing $fsType",
        )
    }
    // Open with DELETE access and dwShareMode = 0 (exclusive) plus FILE_FLAG_DELETE_ON_CLOSE |
    // FILE_FLAG_WRITE_THROUGH so Windows refuses with ERROR_SHARING_VIOLATION if ANY other handle
    // is open (preventing DeleteFileW's silent delete-pending state). Closing this exclusive handle
    // immediately removes the directory entry, which we verify before executing the NTFS barrier.
    val deleteFlags = WIN_FILE_ATTRIBUTE_NORMAL or WIN_FILE_FLAG_WRITE_THROUGH or WIN_FILE_FLAG_DELETE_ON_CLOSE
    val handle = windowsDelete.openExclusiveDeleteOnClose(
        target = target,
        desiredAccess = WIN_DELETE_ACCESS,
        shareMode = WIN_SHARE_EXCLUSIVE,
        creationDisposition = WIN_OPEN_EXISTING,
        flagsAndAttributes = deleteFlags,
    )
    if (handle == null || handle == WIN_INVALID_HANDLE_VALUE) {
        throw IOException(
            "Windows CreateFileW exclusive delete open failed (error=${windowsLastError()})",
        )
    }
    if (windowsDelete.closeHandle(handle) == 0) {
        throw IOException(
            "Windows CloseHandle for exclusive delete failed (error=${windowsLastError()})",
        )
    }
    if (!confirmAbsent(target)) {
        throw IOException(
            "Windows exclusive delete could not positively confirm removal from directory: ${target.fileName ?: target}",
        )
    }
    // Confirm the NTFS metadata journal containing the preceding exclusive unlink has been flushed
    // to durable storage by executing a same-directory MOVEFILE_WRITE_THROUGH barrier rename.
    val barrierTmp = parent.resolve(".ntfs-delete-barrier.${java.util.UUID.randomUUID()}.tmp")
    val barrierCommit = parent.resolve(".ntfs-delete-barrier.commit")
    try {
        FileChannel.open(
            barrierTmp,
            StandardOpenOption.CREATE_NEW,
            StandardOpenOption.WRITE,
        ).use { ch ->
            ch.force(true)
        }
        val flags = WIN_MOVEFILE_WRITE_THROUGH or WIN_MOVEFILE_REPLACE_EXISTING
        if (windowsMove.move(barrierTmp, barrierCommit, flags) == 0) {
            throw IOException(
                "Windows NTFS delete durability barrier failed (error=${windowsLastError()})",
            )
        }
    } finally {
        runCatching { Files.deleteIfExists(barrierTmp) }
        runCatching { Files.deleteIfExists(barrierCommit) }
    }
}

private fun isWindowsHost(): Boolean =
    System.getProperty("os.name").orEmpty().lowercase().contains("win")

private fun nativeWindowsPath(path: Path): String {
    val absolute = path.toAbsolutePath().normalize().toString()
    return when {
        absolute.startsWith("\\\\?\\") -> absolute
        absolute.startsWith("\\\\") -> "\\\\?\\UNC\\" + absolute.removePrefix("\\\\")
        else -> "\\\\?\\$absolute"
    }
}

private val defaultWindowsWriteThroughMove = WindowsWriteThroughMove { source, target, flags ->
    WindowsBackupKernel32.INSTANCE.MoveFileExW(
        WString(nativeWindowsPath(source)),
        WString(nativeWindowsPath(target)),
        flags,
    )
}

private val defaultWindowsExclusiveDeleteFile = object : WindowsExclusiveDeleteFile {
    override fun openExclusiveDeleteOnClose(
        target: Path,
        desiredAccess: Int,
        shareMode: Int,
        creationDisposition: Int,
        flagsAndAttributes: Int,
    ): Pointer? = WindowsBackupKernel32.INSTANCE.CreateFileW(
        WString(nativeWindowsPath(target)),
        desiredAccess,
        shareMode,
        null,
        creationDisposition,
        flagsAndAttributes,
        null,
    )

    override fun closeHandle(handle: Pointer): Int =
        WindowsBackupKernel32.INSTANCE.CloseHandle(handle)
}

private interface WindowsBackupKernel32 : StdCallLibrary {
    fun MoveFileExW(lpExistingFileName: WString, lpNewFileName: WString, dwFlags: Int): Int
    fun CreateFileW(
        lpFileName: WString,
        dwDesiredAccess: Int,
        dwShareMode: Int,
        lpSecurityAttributes: Pointer?,
        dwCreationDisposition: Int,
        dwFlagsAndAttributes: Int,
        hTemplateFile: Pointer?,
    ): Pointer?
    fun CloseHandle(hObject: Pointer): Int

    companion object {
        val INSTANCE: WindowsBackupKernel32 by lazy {
            Native.load("kernel32", WindowsBackupKernel32::class.java)
        }
    }
}
