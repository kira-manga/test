package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.security.LinuxDesktopFiles
import com.ukkera.pos.security.MacPhysicalDirectoryHandle
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import jdk.net.ExtendedSocketOptions

/** One authenticated-by-OS local byte stream between the UI process and the Master service. */
public interface DesktopSetupIpcConnection : Closeable {
    public val input: InputStream
    public val output: OutputStream
}

/** Service-side listener. Each implementation restricts peers with OS access control. */
public interface DesktopSetupIpcEndpoint : Closeable {
    /** Blocks for the next peer; throws once closed. */
    public fun accept(): DesktopSetupIpcConnection
}

internal fun DesktopSetupIpcConnection.dataInput() = DataInputStream(input.buffered())
internal fun DesktopSetupIpcConnection.dataOutput() = DataOutputStream(output.buffered())

/**
 * macOS/Linux Unix-domain socket inside an owner-only (0700) directory owned by the service user.
 * Only that same user can reach it; the directory is refused if it is a link, foreign, wider, or
 * carries extended ACLs, and every accepted or connected peer socket is verified against the
 * kernel `SO_PEERCRED` effective UID before exchanging any traffic.
 */
public object DesktopSetupUnixIpc {
    private const val SOCKET = "setup.sock"
    private const val LOCK = "setup.lock"
    private const val LINUX_SUN_PATH_LIMIT_BYTES = 108
    private const val MACOS_SUN_PATH_LIMIT_BYTES = 104
    private val ownerOnly = PosixFilePermissions.fromString("rwx------")
    private val ownerOnlyFile = PosixFilePermissions.fromString("rw-------")
    private val activeDirectories: MutableSet<Path> = ConcurrentHashMap.newKeySet()

    private fun isLinux(): Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("linux")
    private fun isMac(): Boolean = System.getProperty("os.name").orEmpty().lowercase().let {
        it.contains("mac") || it.contains("darwin")
    }

    private fun expectedOwnerPrincipal(directory: Path): java.nio.file.attribute.UserPrincipal {
        if (isLinux()) {
            val dirUid = Files.getAttribute(directory, "unix:uid", LinkOption.NOFOLLOW_LINKS) as Int
            check(dirUid == LinuxDesktopFiles.effectiveUid()) { "IPC directory numeric UID mismatch" }
        } else if (isMac()) {
            val dirUid = (Files.getAttribute(directory, "unix:uid", LinkOption.NOFOLLOW_LINKS) as Number).toInt()
            check(dirUid == MacPhysicalDirectoryHandle.effectiveUid()) { "IPC directory numeric UID mismatch" }
        }
        return Files.getOwner(directory, LinkOption.NOFOLLOW_LINKS)
    }

    private fun verifyPeerCredentials(channel: SocketChannel, expectedOwner: java.nio.file.attribute.UserPrincipal) {
        val peer = try {
            channel.getOption(ExtendedSocketOptions.SO_PEERCRED)
        } catch (failure: Throwable) {
            runCatching { channel.close() }
            throw IOException("OS peer credential verification (SO_PEERCRED) unavailable", failure)
        }
        if (peer == null || peer.user() != expectedOwner) {
            runCatching { channel.close() }
            throw IOException("IPC peer UID mismatch: refused unauthorized local peer")
        }
    }

    private fun requireOwnerOnlyDirectory(directory: Path, createIfAbsent: Boolean): Path {
        val normalized = directory.toAbsolutePath().normalize()
        val socket = normalized.resolve(SOCKET)
        if (isLinux()) {
            val pathBytes = socket.toString().toByteArray(Charsets.UTF_8).size
            if (pathBytes >= LINUX_SUN_PATH_LIMIT_BYTES) {
                throw IOException("Linux Unix domain socket path exceeds $LINUX_SUN_PATH_LIMIT_BYTES-byte sun_path limit ($pathBytes bytes)")
            }
            if (createIfAbsent) {
                LinuxDesktopFiles.ensureOwnerOnlyDirectory(normalized)
            } else {
                LinuxDesktopFiles.verifyOwnerOnlyDirectory(normalized)
            }
        } else if (isMac()) {
            val pathBytes = socket.toString().toByteArray(Charsets.UTF_8).size
            if (pathBytes >= MACOS_SUN_PATH_LIMIT_BYTES) {
                throw IOException("macOS Unix domain socket path exceeds $MACOS_SUN_PATH_LIMIT_BYTES-byte sun_path limit ($pathBytes bytes)")
            }
            val parent = normalized.parent ?: throw IOException("macOS IPC directory missing parent")
            val leafName = normalized.fileName?.toString() ?: throw IOException("macOS IPC directory missing leaf name")
            if (createIfAbsent) {
                val grandParent = parent.parent
                if (grandParent != null && !Files.exists(grandParent, LinkOption.NOFOLLOW_LINKS)) {
                    try {
                        Files.createDirectory(grandParent, PosixFilePermissions.asFileAttribute(ownerOnly))
                    } catch (_: java.nio.file.FileAlreadyExistsException) {
                        // Concurrent creator won; verified below.
                    }
                }
                if (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
                    try {
                        Files.createDirectory(parent, PosixFilePermissions.asFileAttribute(ownerOnly))
                    } catch (_: java.nio.file.FileAlreadyExistsException) {
                        // Concurrent creator won; verified below.
                    }
                }
                if (!Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) {
                    try {
                        Files.createDirectory(normalized, PosixFilePermissions.asFileAttribute(ownerOnly))
                    } catch (_: java.nio.file.FileAlreadyExistsException) {
                        // Concurrent creator won; verified below.
                    }
                }
            } else if (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS) ||
                !Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)
            ) {
                // Absent IPC directory (e.g. macOS Master LaunchAgent not yet installed/started)
                // is a normal not-running condition, never a SelfOwnedFailureV1(STATE_UNCERTAIN).
                // Note: Files.exists(..., NOFOLLOW_LINKS) returns true for symlinks (even dangling),
                // so symlinks still fall through to MacPhysicalDirectoryHandle's O_NOFOLLOW rejection.
                throw java.nio.file.NoSuchFileException(normalized.toString())
            }
            val expectedUid = MacPhysicalDirectoryHandle.effectiveUid().toLong() and 0xffffffffL
            // Enforce O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC, numeric geteuid(), exact 0700 mode, and
            // zero extended ACLs on BOTH the IPC parent directory and its dirfd-anchored child,
            // and walk canonical ancestors above parent to reject foreign-writable/foreign-owned parents.
            MacPhysicalDirectoryHandle.open(parent).use { parentDir ->
                val parentStamp = parentDir.fstatDirectory()
                check(parentStamp.isDirectory) { "IPC parent directory is not a plain directory" }
                check(parentStamp.uid == expectedUid) { "IPC parent directory numeric UID mismatch" }
                check(parentStamp.permissionBits == 0b111_000_000) { "IPC parent directory is not owner-only" }
                var ancestor = parent.toRealPath().parent
                var depth = 0
                while (ancestor != null) {
                    check(++depth <= 32) { "IPC ancestor chain exceeds bound" }
                    val attrs = Files.readAttributes(ancestor, "unix:mode,uid", LinkOption.NOFOLLOW_LINKS)
                    val mode = (attrs["mode"] as Number).toInt()
                    val uid = (attrs["uid"] as Number).toLong() and 0xffffffffL
                    check((mode and 0xf000) == 0x4000) { "IPC ancestor is not a plain directory: $ancestor" }
                    check((mode and 0b000_010_010) == 0) { "IPC ancestor is group/world writable: $ancestor" }
                    check(uid == 0L || uid == expectedUid) { "IPC ancestor has unexpected owner: $ancestor" }
                    ancestor = ancestor.parent
                }
                parentDir.openChildDirectory(leafName).use { leafDir ->
                    val leafStamp = leafDir.fstatDirectory()
                    check(leafStamp.isDirectory) { "IPC directory is not a plain directory" }
                    check(leafStamp.uid == expectedUid) { "IPC directory numeric UID mismatch" }
                    check(leafStamp.permissionBits == 0b111_000_000) { "IPC directory is not owner-only" }
                }
            }
        } else {
            if (createIfAbsent) {
                val parent = normalized.parent
                if (parent != null && !Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectory(parent, PosixFilePermissions.asFileAttribute(ownerOnly))
                }
                if (!Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectory(normalized, PosixFilePermissions.asFileAttribute(ownerOnly))
                }
            }
            check(Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS)) { "IPC directory is not a plain directory" }
            check(Files.getOwner(normalized, LinkOption.NOFOLLOW_LINKS).name == System.getProperty("user.name")) { "IPC directory owner" }
            check(Files.getPosixFilePermissions(normalized, LinkOption.NOFOLLOW_LINKS) == ownerOnly) { "IPC directory is not owner-only" }
        }
        return socket
    }

    public fun listen(directory: Path): DesktopSetupIpcEndpoint {
        val socket = requireOwnerOnlyDirectory(directory, createIfAbsent = true)
        val canonicalDir = directory.toAbsolutePath().normalize()
        val expectedOwner = expectedOwnerPrincipal(canonicalDir)
        if (!activeDirectories.add(canonicalDir)) {
            throw IOException("Active IPC listener already owns $socket")
        }
        val lockPath = canonicalDir.resolve(LOCK)
        var lockChannel: FileChannel? = null
        var fileLock: FileLock? = null
        var server: ServerSocketChannel? = null
        var boundFileKey: Any? = null
        try {
            if (isLinux()) {
                // O_NOFOLLOW | O_CLOEXEC | O_CREAT 0600 + fstat + ACL-free check before NIO lock open.
                LinuxDesktopFiles.prepareOwnerOnlyRegularFile(lockPath)
            } else if (isMac()) {
                // Re-verify canonicalDir and create/verify lock file via dirfd (O_NOFOLLOW | O_CLOEXEC + 0600 + ACL-free).
                MacPhysicalDirectoryHandle.open(canonicalDir).use { dir ->
                    val expectedUid = MacPhysicalDirectoryHandle.effectiveUid().toLong() and 0xffffffffL
                    val dirStamp = dir.fstatDirectory()
                    check(dirStamp.isDirectory && dirStamp.uid == expectedUid && dirStamp.permissionBits == 0b111_000_000) {
                        "IPC directory failed macOS owner-only/ACL verification"
                    }
                    val handle = try {
                        dir.openChildFile(LOCK, read = false, write = true, createExclusive = true)
                    } catch (_: java.nio.file.FileAlreadyExistsException) {
                        dir.openChildFile(LOCK, read = false, write = true, createExclusive = false)
                    }
                    handle.use { file ->
                        val stamp = file.fstatFile()
                        if (!stamp.isRegularFile || stamp.links != 1 || stamp.uid != expectedUid || stamp.permissionBits != 0b110_000_000) {
                            throw IOException("IPC lock path failed macOS owner-only/ACL verification: $lockPath")
                        }
                    }
                }
            } else if (Files.exists(lockPath, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(lockPath, LinkOption.NOFOLLOW_LINKS)) {
                throw IOException("IPC lock path is not a regular file: $lockPath")
            }
            val channel = if (isLinux() || isMac()) {
                FileChannel.open(lockPath, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
            } else {
                FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            }
            lockChannel = channel
            if (!isLinux() && !isMac()) {
                Files.setPosixFilePermissions(lockPath, ownerOnlyFile)
            }
            var acquiredLock: FileLock? = null
            val lockDeadline = System.nanoTime() + 10_000_000_000L
            var attempt = 0
            while (acquiredLock == null) {
                acquiredLock = try {
                    channel.tryLock()
                } catch (_: OverlappingFileLockException) {
                    null
                }
                if (acquiredLock != null) break
                if (System.nanoTime() >= lockDeadline) break
                attempt++
                try {
                    Thread.sleep(if (attempt <= 4) 100L else 250L)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
            fileLock = acquiredLock ?: throw IOException("Active IPC listener already holds lock for $socket")
            // Safe to clear a stale socket only after holding the exclusive listener lease.
            if (Files.exists(socket, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.isSymbolicLink(socket) || Files.isDirectory(socket, LinkOption.NOFOLLOW_LINKS)) {
                    throw IOException("Refusing non-socket entry at $socket")
                }
                Files.deleteIfExists(socket)
            }
            val opened = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
            server = opened
            opened.bind(UnixDomainSocketAddress.of(socket))
            if (!Files.isSymbolicLink(socket)) {
                Files.setPosixFilePermissions(socket, ownerOnlyFile)
            } else {
                throw IOException("IPC socket path became a symlink")
            }
            boundFileKey = readFileKey(socket)
            val closed = AtomicBoolean(false)
            val ownedKey = boundFileKey
            val ownedLock = fileLock
            return object : DesktopSetupIpcEndpoint {
                override fun accept(): DesktopSetupIpcConnection {
                    while (true) {
                        val peerChannel = opened.accept()
                        try {
                            verifyPeerCredentials(peerChannel, expectedOwner)
                            return ChannelConnection(peerChannel)
                        } catch (_: IOException) {
                            // Refuse and keep listening if an unauthorized peer attempted connection.
                            if (closed.get() || !opened.isOpen) throw IOException("IPC endpoint closed")
                        }
                    }
                }

                override fun close() {
                    if (!closed.compareAndSet(false, true)) return
                    runCatching { opened.close() }
                    if (ownedKey != null && readFileKey(socket) == ownedKey) {
                        runCatching { Files.deleteIfExists(socket) }
                    }
                    runCatching { ownedLock.release() }
                    runCatching { channel.close() }
                    activeDirectories.remove(canonicalDir)
                }
            }
        } catch (failure: Throwable) {
            runCatching { server?.close() }
            if (boundFileKey != null && readFileKey(socket) == boundFileKey) {
                runCatching { Files.deleteIfExists(socket) }
            }
            runCatching { fileLock?.release() }
            runCatching { lockChannel?.close() }
            activeDirectories.remove(canonicalDir)
            throw failure
        }
    }

    private fun readFileKey(path: Path): Any? = runCatching {
        Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).fileKey()
    }.getOrNull()

    public fun connect(directory: Path): DesktopSetupIpcConnection {
        val socket = requireOwnerOnlyDirectory(directory, createIfAbsent = false)
        val expectedOwner = expectedOwnerPrincipal(directory.toAbsolutePath().normalize())
        if (Files.isSymbolicLink(socket)) {
            throw IOException("Refusing symlink at IPC socket path")
        }
        val channel = SocketChannel.open(UnixDomainSocketAddress.of(socket))
        verifyPeerCredentials(channel, expectedOwner)
        return ChannelConnection(channel)
    }

    /** Direct channel streams: [java.nio.channels.Channels] streams would serialize read and write. */
    private class ChannelConnection(private val channel: SocketChannel) : DesktopSetupIpcConnection {
        override val input: InputStream = object : InputStream() {
            override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff }
            override fun read(b: ByteArray, off: Int, len: Int): Int = if (len == 0) 0 else channel.read(ByteBuffer.wrap(b, off, len))
            override fun close() = this@ChannelConnection.close()
        }
        override val output: OutputStream = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                val buffer = ByteBuffer.wrap(b, off, len)
                while (buffer.hasRemaining()) if (channel.write(buffer) < 0) throw IOException("closed")
            }
            override fun close() = this@ChannelConnection.close()
        }
        override fun close() { channel.close() }
    }
}
