package com.ukkera.pos.recovery.store

import java.io.File

/**
 * Platform directory durability primitive invoked after atomic rename/delete publication.
 * Implementations MUST fail closed when the platform supports directory durability and the
 * sync cannot be completed.
 */
public fun interface DirectorySync {
    public fun sync(directory: File)
}

internal val DEFAULT_PLATFORM_DIRECTORY_SYNC: DirectorySync = DirectorySync(::defaultPlatformDirectorySync)

internal expect fun defaultPlatformDirectorySync(directory: File)

internal expect fun publishDurableRename(
    source: File,
    target: File,
    replaceExisting: Boolean,
    directorySync: DirectorySync,
    usingDefaultDirectorySync: Boolean,
)

internal expect fun deleteDurableFile(
    target: File,
    directorySync: DirectorySync,
    usingDefaultDirectorySync: Boolean,
)

/**
 * Positively confirms that [file] (including a dangling symlink) does not exist,
 * safe on Android API 24-25 where `java.nio.file.Files` is unavailable.
 */
internal expect fun confirmFileAbsentNoFollow(file: File): Boolean
