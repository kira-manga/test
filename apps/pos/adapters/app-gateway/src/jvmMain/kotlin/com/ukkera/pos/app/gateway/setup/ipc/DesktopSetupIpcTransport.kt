package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.security.LinuxDesktopFiles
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
    private val ownerOnly = PosixFilePermissions.fromString("rwx------")
    private val ownerOnlyFile = PosixFilePermissions.fromString("rw-------")
    private val activeDirectories: MutableSet<Path> = ConcurrentHashMap.newKeySet()

    private fun isLinux(): Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("linux")

    private fun expectedOwnerPrincipal(directory: Path): java.nio.file.attribute.UserPrincipal {
        if (isLinux()) {
            val dirUid = Files.getAttribute(directory, "unix:uid", LinkOption.NOFOLLOW_LINKS) as Int
            check(dirUid == LinuxDesktopFiles.effectiveUid()) { "IPC directory numeric UID mismatch" }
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
        } else {
            if (createIfAbsent && !Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectory(normalized, PosixFilePermissions.asFileAttribute(ownerOnly))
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
            } else if (Files.exists(lockPath, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(lockPath, LinkOption.NOFOLLOW_LINKS)) {
                throw IOException("IPC lock path is not a regular file: $lockPath")
            }
            val channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            lockChannel = channel
            if (!isLinux()) {
                Files.setPosixFilePermissions(lockPath, ownerOnlyFile)
            }
            fileLock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } ?: throw IOException("Active IPC listener already holds lock for $socket")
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
