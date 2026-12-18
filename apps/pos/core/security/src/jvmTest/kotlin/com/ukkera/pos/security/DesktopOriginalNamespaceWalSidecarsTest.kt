package com.ukkera.pos.security

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DesktopOriginalNamespaceWalSidecarsTest {
    private val base: Path = Files.createTempDirectory("win-wal-sidecars")

    @AfterTest
    fun clean() {
        base.toFile().deleteRecursively()
    }

    @Test
    fun windowsPreCreatesMissingWalAndShmSidecarsAndPreservesExistingOwnedFiles() {
        val files = TestDesktopFiles(base, SelfOwnedNativePlatformV2.WINDOWS)
        val locked = DesktopLockedDirectory.open(
            files = files,
            name = "target-v1",
            create = true,
            allowed = setOf("database"),
        )
        try {
            val dbDir = files.child(locked.path, "database")
            files.createDirectory(dbDir)

            ensureWindowsRoomWalSidecars(files, locked, dbDir)

            val wal = assertNotNull(files.observe(files.child(dbDir, DesktopOriginalNamespaceV2.ROOM_WAL_FILE)))
            val shm = assertNotNull(files.observe(files.child(dbDir, DesktopOriginalNamespaceV2.ROOM_SHM_FILE)))
            assertEquals(0L, wal.size)
            assertEquals(0L, shm.size)
            assertEquals(true, wal.ownerOnly)
            assertEquals(true, shm.ownerOnly)

            // Populate an existing owned WAL file and confirm reopen preserves it verbatim.
            val walHost = base.resolve("target-v1").resolve("database").resolve(DesktopOriginalNamespaceV2.ROOM_WAL_FILE)
            val hotWalBytes = byteArrayOf(0x37, 0x7f, 0x06, 0x82.toByte(), 1, 2, 3, 4)
            Files.write(walHost, hotWalBytes)

            ensureWindowsRoomWalSidecars(files, locked, dbDir)
            assertContentEquals(hotWalBytes, Files.readAllBytes(walHost))
        } finally {
            locked.close()
        }
    }

    @Test
    fun windowsRefusesUnownedWalAndShmSidecarsFailClosed() {
        for (sidecarName in listOf(DesktopOriginalNamespaceV2.ROOM_WAL_FILE, DesktopOriginalNamespaceV2.ROOM_SHM_FILE)) {
            val sub = Files.createTempDirectory(base, sidecarName.replace('.', '_'))
            val files = TestDesktopFiles(sub, SelfOwnedNativePlatformV2.WINDOWS)
            val locked = DesktopLockedDirectory.open(
                files = files,
                name = "target-v1",
                create = true,
                allowed = setOf("database"),
            )
            try {
                val dbDir = files.child(locked.path, "database")
                files.createDirectory(dbDir)
                val foreignPath = sub.resolve("target-v1").resolve("database").resolve(sidecarName)
                Files.createFile(foreignPath)
                files.markUnowned(foreignPath)

                val failure = assertFailsWith<SelfOwnedFailureV1> {
                    ensureWindowsRoomWalSidecars(files, locked, dbDir)
                }
                assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, failure.reason)
            } finally {
                locked.close()
            }
        }
    }

    @Test
    fun stableFootprintAcceptsEmptyPreCreatedWalAndShmButRefusesNonEmptySidecars() {
        val files = TestDesktopFiles(base, SelfOwnedNativePlatformV2.WINDOWS)
        val locked = DesktopLockedDirectory.open(
            files = files,
            name = "target-v1",
            create = true,
            allowed = setOf("database"),
        )
        try {
            val dbDir = files.child(locked.path, "database")
            files.createDirectory(dbDir)
            val dbFile = base.resolve("target-v1").resolve("database").resolve("master.db")
            Files.write(dbFile, ByteArray(4096))
            val dbStamp = assertNotNull(files.observe(dbFile.toString()))

            // Absent WAL/SHM -> valid stable footprint.
            requireStableRoomDatabaseFootprint(files, dbDir, dbStamp)

            // Pre-created 0-byte WAL/SHM -> still valid stable footprint (does not strand after failed open).
            ensureWindowsRoomWalSidecars(files, locked, dbDir)
            requireStableRoomDatabaseFootprint(files, dbDir, dbStamp)

            // Non-empty WAL -> refused fail-closed.
            val walHost = base.resolve("target-v1").resolve("database").resolve(DesktopOriginalNamespaceV2.ROOM_WAL_FILE)
            Files.write(walHost, ByteArray(32))
            assertEquals(
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
                assertFailsWith<SelfOwnedFailureV1> {
                    requireStableRoomDatabaseFootprint(files, dbDir, dbStamp)
                }.reason,
            )

            // Empty WAL + non-empty SHM -> refused fail-closed.
            Files.write(walHost, ByteArray(0))
            val shmHost = base.resolve("target-v1").resolve("database").resolve(DesktopOriginalNamespaceV2.ROOM_SHM_FILE)
            Files.write(shmHost, ByteArray(32_768))
            assertEquals(
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
                assertFailsWith<SelfOwnedFailureV1> {
                    requireStableRoomDatabaseFootprint(files, dbDir, dbStamp)
                }.reason,
            )
        } finally {
            locked.close()
        }
    }

    @Test
    fun nonWindowsPlatformsDoNotPreCreateWalOrShmSidecars() {
        for (platform in listOf(SelfOwnedNativePlatformV2.LINUX, SelfOwnedNativePlatformV2.MACOS)) {
            val sub = Files.createTempDirectory(base, platform.name.lowercase())
            val files = TestDesktopFiles(sub, platform)
            val locked = DesktopLockedDirectory.open(
                files = files,
                name = "target-v1",
                create = true,
                allowed = setOf("database"),
            )
            try {
                val dbDir = files.child(locked.path, "database")
                files.createDirectory(dbDir)

                ensureWindowsRoomWalSidecars(files, locked, dbDir)

                assertNull(files.observe(files.child(dbDir, DesktopOriginalNamespaceV2.ROOM_WAL_FILE)))
                assertNull(files.observe(files.child(dbDir, DesktopOriginalNamespaceV2.ROOM_SHM_FILE)))
            } finally {
                locked.close()
            }
        }
    }

    /** OS-independent test double (passes identically on Linux, macOS, and Windows JVMs). */
    private class TestDesktopFiles(
        private val hostRoot: Path,
        override val platform: SelfOwnedNativePlatformV2,
    ) : DesktopFiles {
        override val ownerName: String = "S-1-5-19"
        override val baseDirectory: String = hostRoot.toAbsolutePath().normalize().toString()
        private val unownedPaths = mutableSetOf<Path>()
        private val ids = mutableMapOf<Path, String>()
        private val nextId = AtomicLong(1L)

        fun markUnowned(path: Path) {
            unownedPaths.add(path.toAbsolutePath().normalize())
        }

        private fun resolve(path: String): Path = Path.of(path).toAbsolutePath().normalize()

        override fun child(directory: String, name: String): String = Path.of(directory, name).toString()

        override fun observe(path: String): DesktopStamp? {
            val host = resolve(path)
            return if (!Files.exists(host, LinkOption.NOFOLLOW_LINKS)) null else stamp(host)
        }

        private fun stamp(host: Path): DesktopStamp {
            val normalized = host.toAbsolutePath().normalize()
            val attrs = Files.readAttributes(normalized, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            val kind = when {
                attrs.isDirectory -> DesktopEntryKind.DIRECTORY
                attrs.isRegularFile -> DesktopEntryKind.FILE
                else -> DesktopEntryKind.OTHER
            }
            val fileId = ids.getOrPut(normalized) { "%032x".format(nextId.getAndIncrement()) }
            val modified = attrs.lastModifiedTime().to(TimeUnit.NANOSECONDS)
            return DesktopStamp(
                volume = "11111111-1111-4111-8111-111111111111",
                fileId = fileId,
                owner = ownerName,
                kind = kind,
                ownerOnly = normalized !in unownedPaths,
                links = 1L,
                size = attrs.size(),
                modified = modified,
                changed = modified,
            )
        }

        override fun openDirectory(path: String): DesktopHandle {
            val host = resolve(path)
            return DirectoryHandle(host)
        }

        override fun openFile(path: String, write: Boolean): DesktopHandle {
            val host = resolve(path)
            val opts = if (write) arrayOf<java.nio.file.OpenOption>(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
            else arrayOf<java.nio.file.OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)
            return FileHandle(host, FileChannel.open(host, *opts))
        }

        override fun createFile(path: String): DesktopHandle = try {
            val host = resolve(path)
            Files.createFile(host)
            FileHandle(host, FileChannel.open(host, StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
        } catch (_: FileAlreadyExistsException) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }

        override fun createDirectory(path: String) {
            Files.createDirectory(resolve(path))
        }

        override fun names(directory: String): List<String> =
            Files.list(resolve(directory)).use { s -> s.map { it.fileName.toString() }.toList() }

        override fun remove(path: String) {
            Files.delete(resolve(path))
        }

        override fun rename(from: String, to: String) {
            Files.move(resolve(from), resolve(to), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }

        override fun volumeUuid(handle: DesktopHandle): String = "11111111-1111-4111-8111-111111111111"

        private inner class DirectoryHandle(private val host: Path) : DesktopHandle {
            override fun stamp(): DesktopStamp = stamp(host)
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
            override fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int = 0
            override fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int = 0
            override fun write(bytes: ByteArray, offset: Int, length: Int): Int = 0
            override fun rewind() {}
            override fun sync() {}
            override fun tryLockExclusive(): Boolean = false
            override fun close() {}
        }

        private inner class FileHandle(private val host: Path, private val channel: FileChannel) : DesktopHandle {
            private var lock: FileLock? = null
            override fun stamp(): DesktopStamp = stamp(host)
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                channel.read(ByteBuffer.wrap(buffer, offset, length)).coerceAtLeast(0)
            override fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int =
                channel.read(ByteBuffer.wrap(buffer, offset, length), position).coerceAtLeast(0)
            override fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int =
                channel.write(ByteBuffer.wrap(bytes, offset, length), position)
            override fun write(bytes: ByteArray, offset: Int, length: Int): Int =
                channel.write(ByteBuffer.wrap(bytes, offset, length))
            override fun rewind() { channel.position(0) }
            override fun sync() { channel.force(true) }
            override fun tryLockExclusive(): Boolean = (channel.tryLock()?.also { lock = it }) != null
            override fun close() {
                try { lock?.release() } finally { channel.close() }
            }
        }
    }
}
