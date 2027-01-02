package com.ukkera.pos.app

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Private local route-only checkpoint store for Linux, macOS, and Windows desktop hosts (#40, #199).
 * Stores ONLY an encoded [AppNavigator.checkpoint] (minimal route IDs/area + non-secret restore
 * context); never credentials, bearer tokens, policy grants, or dirty draft payloads.
 * All read/write failures fail closed without granting navigation or session authority.
 */
public class DesktopPrivateRouteCheckpointStore(
    private val directory: Path = defaultDirectory(),
) : PrivateRouteCheckpointStore {
    override val preferAsyncWrite: Boolean get() = true
    private val lock = ReentrantLock()
    private val checkpointFile: Path get() = directory.resolve(PrivateRouteCheckpointCodec.FILE_NAME)
    private val tempFile: Path get() = directory.resolve("${PrivateRouteCheckpointCodec.FILE_NAME}.tmp")
    private val posixSupported: Boolean = FileSystems.getDefault().supportedFileAttributeViews().contains("posix")

    override fun read(): String? = lock.withLock {
        try {
            if (!Files.exists(checkpointFile, NOFOLLOW_LINKS)) return null
            if (Files.isSymbolicLink(directory) || Files.isSymbolicLink(checkpointFile)) return null
            if (!Files.isRegularFile(checkpointFile, NOFOLLOW_LINKS)) return null
            val size = Files.size(checkpointFile)
            if (size <= 0L || size > PrivateRouteCheckpointCodec.MAX_BYTES) return null
            PrivateRouteCheckpointCodec.decodeValidatedText(Files.readAllBytes(checkpointFile))
        } catch (_: Exception) {
            null
        }
    }

    override fun write(encoded: String): Unit = lock.withLock {
        val bytes = PrivateRouteCheckpointCodec.encodeValidatedBytes(encoded)
        if (bytes == null) {
            clearLocked()
            return
        }
        try {
            ensurePrivateDirectory()
            if (Files.isSymbolicLink(directory) || Files.isSymbolicLink(checkpointFile) || Files.isSymbolicLink(tempFile)) {
                return
            }
            Files.deleteIfExists(tempFile)
            // Route checkpoints are non-authoritative navigation hints; atomic rename preserves
            // file integrity without stalling the UI thread on synchronous fsync.
            Files.write(
                tempFile,
                bytes,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE,
            )
            if (posixSupported) {
                Files.setPosixFilePermissions(tempFile, FILE_PERMISSIONS)
            }
            try {
                Files.move(tempFile, checkpointFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tempFile, checkpointFile, StandardCopyOption.REPLACE_EXISTING)
            }
            if (posixSupported && Files.isRegularFile(checkpointFile, NOFOLLOW_LINKS)) {
                Files.setPosixFilePermissions(checkpointFile, FILE_PERMISSIONS)
            }
        } catch (_: Exception) {
            try { Files.deleteIfExists(tempFile) } catch (_: Exception) { /* Best-effort temp cleanup. */ }
        }
    }

    override fun clear(): Unit = lock.withLock { clearLocked() }

    private fun clearLocked() {
        try { Files.deleteIfExists(checkpointFile) } catch (_: Exception) { /* Best-effort cleanup. */ }
        try { Files.deleteIfExists(tempFile) } catch (_: Exception) { /* Best-effort cleanup. */ }
    }

    private fun ensurePrivateDirectory() {
        if (!Files.exists(directory, NOFOLLOW_LINKS)) {
            Files.createDirectories(directory)
        }
        if (posixSupported && Files.isDirectory(directory, NOFOLLOW_LINKS)) {
            Files.setPosixFilePermissions(directory, DIR_PERMISSIONS)
        }
    }

    private companion object {
        val DIR_PERMISSIONS = PosixFilePermissions.fromString("rwx------")
        val FILE_PERMISSIONS = PosixFilePermissions.fromString("rw-------")

        fun defaultDirectory(): Path = desktopUkkeraDataRoot().resolve(PrivateRouteCheckpointCodec.DIR_NAME)
    }
}
