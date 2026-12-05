package com.ukkera.pos.app.gateway.setup.ipc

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
 * Only that same user can reach it; the directory is refused if it is a link, foreign or wider.
 */
public object DesktopSetupUnixIpc {
    private const val SOCKET = "setup.sock"
    private const val LOCK = "setup.lock"
    private val ownerOnly = PosixFilePermissions.fromString("rwx------")
    private val ownerOnlyFile = PosixFilePermissions.fromString("rw-------")
    private val activeDirectories: MutableSet<Path> = ConcurrentHashMap.newKeySet()

    private fun requireOwnerOnlyDirectory(directory: Path): Path {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(ownerOnly))
        }
        check(Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) { "IPC directory is not a plain directory" }
        check(Files.getOwner(directory, LinkOption.NOFOLLOW_LINKS).name == System.getProperty("user.name")) { "IPC directory owner" }
        check(Files.getPosixFilePermissions(directory, LinkOption.NOFOLLOW_LINKS) == ownerOnly) { "IPC directory is not owner-only" }
        return directory.resolve(SOCKET)
    }

    public fun listen(directory: Path): DesktopSetupIpcEndpoint {
        val socket = requireOwnerOnlyDirectory(directory)
        val canonicalDir = directory.toAbsolutePath().normalize()
        if (!activeDirectories.add(canonicalDir)) {
            throw IOException("Active IPC listener already owns $socket")
        }
        val lockPath = canonicalDir.resolve(LOCK)
        var lockChannel: FileChannel? = null
        var fileLock: FileLock? = null
        var server: ServerSocketChannel? = null
        var boundFileKey: Any? = null
        try {
            if (Files.exists(lockPath, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(lockPath, LinkOption.NOFOLLOW_LINKS)) {
                throw IOException("IPC lock path is not a regular file: $lockPath")
            }
            val channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            lockChannel = channel
            Files.setPosixFilePermissions(lockPath, ownerOnlyFile)
            fileLock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } ?: throw IOException("Active IPC listener already holds lock for $socket")
            // Safe to clear a stale socket only after holding the exclusive listener lease.
            Files.deleteIfExists(socket)
            val opened = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
            server = opened
            opened.bind(UnixDomainSocketAddress.of(socket))
            Files.setPosixFilePermissions(socket, ownerOnlyFile)
            boundFileKey = readFileKey(socket)
            val closed = AtomicBoolean(false)
            val ownedKey = boundFileKey
            val ownedLock = fileLock
            return object : DesktopSetupIpcEndpoint {
                override fun accept(): DesktopSetupIpcConnection = ChannelConnection(opened.accept())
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

    public fun connect(directory: Path): DesktopSetupIpcConnection =
        ChannelConnection(SocketChannel.open(UnixDomainSocketAddress.of(requireOwnerOnlyDirectory(directory))))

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
