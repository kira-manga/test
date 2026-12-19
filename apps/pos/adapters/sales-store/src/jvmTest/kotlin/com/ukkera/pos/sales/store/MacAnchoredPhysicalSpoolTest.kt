package com.ukkera.pos.sales.store

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.MacPhysicalDirectoryHandle
import com.ukkera.pos.security.MacPosixEntryStamp
import com.ukkera.pos.types.DomainId
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import org.junit.AfterClass
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacAnchoredPhysicalSpoolTest {
    private class TestPosixFileHandle(
        private val path: Path,
        private val channel: FileChannel,
        var overrideFileStamp: ((MacPosixEntryStamp) -> MacPosixEntryStamp)? = null,
        var failClose: Boolean = false,
    ) : JvmPosixFileHandle {
        private var lock: FileLock? = null
        var closed: Boolean = false

        override fun fstatFile(): MacPosixEntryStamp {
            val real = statToStamp(path)
            return overrideFileStamp?.invoke(real) ?: real
        }

        override fun tryLockExclusive(): Boolean {
            return try {
                val acquired = channel.tryLock(0L, Long.MAX_VALUE, false) ?: return false
                lock = acquired
                true
            } catch (_: OverlappingFileLockException) {
                false
            }
        }

        override fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int {
            val slice = ByteBuffer.wrap(buffer, offset, length)
            return channel.read(slice, position)
        }

        override fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int {
            val slice = ByteBuffer.wrap(bytes, offset, length)
            return channel.write(slice, position)
        }

        override fun fsyncFile() {
            channel.force(false)
        }

        override fun close() {
            closed = true
            try {
                if (lock?.isValid == true) lock?.release()
            } finally {
                channel.close()
            }
            if (failClose) error("simulated file close failure")
        }
    }

    private class TestPosixDirectoryAnchor(
        private val directory: Path,
        var overrideDirStamp: ((MacPosixEntryStamp) -> MacPosixEntryStamp)? = null,
        var overrideChildStamp: ((String, MacPosixEntryStamp?) -> MacPosixEntryStamp?)? = null,
        var overrideOpenFileStamp: ((String, MacPosixEntryStamp) -> MacPosixEntryStamp)? = null,
        var failFileClose: Boolean = false,
        var failClose: Boolean = false,
    ) : JvmPosixDirectoryAnchor {
        var closed: Boolean = false
        var fsyncCount: Int = 0
        val openedFiles = mutableListOf<TestPosixFileHandle>()

        override fun fstatDirectory(): MacPosixEntryStamp {
            val real = statToStamp(directory)
            return overrideDirStamp?.invoke(real) ?: real
        }

        override fun fstatChild(filename: String): MacPosixEntryStamp? {
            val path = directory.resolve(filename)
            val real = if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) statToStamp(path) else null
            return overrideChildStamp?.invoke(filename, real) ?: real
        }

        override fun openChildFile(filename: String, read: Boolean, write: Boolean, createExclusive: Boolean): JvmPosixFileHandle {
            val safe = jvmSpoolSingleFilename(directory.fileSystem.getPath(filename))
            val target = directory.resolve(safe)
            val options = mutableSetOf<OpenOption>(LinkOption.NOFOLLOW_LINKS)
            if (read) options += StandardOpenOption.READ
            if (write) options += StandardOpenOption.WRITE
            if (createExclusive) options += StandardOpenOption.CREATE_NEW
            val channel = if (createExclusive) {
                FileChannel.open(
                    target,
                    options,
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")),
                )
            } else {
                FileChannel.open(target, options)
            }
            val handle = TestPosixFileHandle(
                path = target,
                channel = channel,
                overrideFileStamp = { real -> overrideOpenFileStamp?.invoke(safe, real) ?: real },
                failClose = failFileClose,
            )
            openedFiles += handle
            return handle
        }

        override fun listEntries(maxEntries: Int): List<String> {
            val names = mutableListOf<String>()
            Files.newDirectoryStream(directory).use { stream ->
                for (entry in stream) {
                    check(names.size < maxEntries)
                    names += entry.fileName.toString()
                }
            }
            return names
        }

        override fun unlinkChildFile(filename: String): Boolean = Files.deleteIfExists(directory.resolve(filename))

        override fun fsyncDirectory() {
            fsyncCount++
        }

        override fun close() {
            closed = true
            if (failClose) error("simulated directory close failure")
        }
    }

    private class IdentityCipher : PhysicalSpoolCipher {
        override val identity: String = "test-mac-anchored-cipher/v1"
        override fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray = plaintext.copyOf()
        override fun open(envelope: ByteArray, aad: ByteArray): ByteArray = envelope.copyOf()
    }

    private fun createPrivateTempDir(): Path {
        val home = Path.of(System.getProperty("user.home"))
        assumeTrue("unix" in home.fileSystem.supportedFileAttributeViews())
        return Files.createTempDirectory(
            home,
            "ukkera-mac-spool-test-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        ).toRealPath()
    }

    private fun deleteTree(root: Path) {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return
        Files.walk(root).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
    }

    @Test
    fun anchoredSpoolCreateInitializeReadOverwriteReopenAndListSucceed() {
        val dir = createPrivateTempDir()
        try {
            val keyId = DomainId("11111111-1111-4111-8111-111111111111")
            val installationId = DomainId("22222222-2222-4222-8222-222222222222")
            val spec = PhysicalNativeFileSpecV1(
                installationId = installationId,
                keyId = keyId,
                segments = listOf("catalogue"),
                layout = PhysicalNativeLayoutV1.CATALOGUE,
                generation = 0,
            )
            val cellSize = LocalPhysicalJournalFormatV1.CELL_BYTES
            val createdAnchor = TestPosixDirectoryAnchor(dir)
            val opened = jvmAcquirePhysicalNativeInternal(
                directory = dir,
                spec = spec,
                keyId = keyId,
                cipherFactory = { IdentityCipher() },
                expected = null,
                create = true,
                macAnchorFactory = { createdAnchor },
            )
            val owned = assertIs<PhysicalNativeOpenV1.Opened>(opened).owned
            val payload = ByteArray(PhysicalNativeLayoutV1.CATALOGUE.bytes) { (it and 0x7f).toByte() }
            val initResult = owned.file.access {
                owned.file.initialize(payload)
                owned.file.read(0, cellSize)
            }
            val readHead = assertIs<PhysicalSpoolAccess.Value<ByteArray>>(initResult).value
            assertContentEquals(payload.copyOfRange(0, cellSize), readHead)
            assertEquals(1, createdAnchor.fsyncCount)

            val updated = ByteArray(cellSize) { 0x5a }
            val overwriteResult = owned.file.access {
                owned.file.overwrite(cellSize, updated)
                owned.file.force()
                owned.file.read(cellSize, cellSize)
            }
            assertContentEquals(updated, assertIs<PhysicalSpoolAccess.Value<ByteArray>>(overwriteResult).value)
            assertEquals(LocalPhysicalSpoolClose.CLOSED, owned.file.close())
            assertTrue(createdAnchor.closed)
            assertTrue(createdAnchor.openedFiles.all { it.closed })

            val listed = jvmListPhysicalNative(
                directory = dir,
                expectedDirectoryIdentity = owned.native.directoryIdentity,
                macAnchorFactory = { TestPosixDirectoryAnchor(dir) },
            )
            assertEquals(listOf(spec.filename), listed)

            val reopenedAnchor = TestPosixDirectoryAnchor(dir)
            val reopened = jvmAcquirePhysicalNativeInternal(
                directory = dir,
                spec = spec,
                keyId = keyId,
                cipherFactory = { IdentityCipher() },
                expected = owned.native,
                create = false,
                macAnchorFactory = { reopenedAnchor },
            )
            val reopenedOwned = assertIs<PhysicalNativeOpenV1.Opened>(reopened).owned
            val reopenedRead = reopenedOwned.file.access { reopenedOwned.file.read(cellSize, cellSize) }
            assertContentEquals(updated, assertIs<PhysicalSpoolAccess.Value<ByteArray>>(reopenedRead).value)
            assertEquals(LocalPhysicalSpoolClose.CLOSED, reopenedOwned.file.close())
            assertTrue(reopenedAnchor.closed)
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun anchoredSpoolFailsClosedOnOpenFdInodeMismatchDirectorySwapAndCloseUncertainty() {
        val dir = createPrivateTempDir()
        try {
            val keyId = DomainId("33333333-3333-4333-8333-333333333333")
            val installationId = DomainId("44444444-4444-4444-8444-444444444444")
            val spec = PhysicalNativeFileSpecV1(
                installationId = installationId,
                keyId = keyId,
                segments = listOf("anchor"),
                layout = PhysicalNativeLayoutV1.ANCHOR,
                generation = 0,
            )
            val cellSize = LocalPhysicalJournalFormatV1.CELL_BYTES

            // 1. Directory inode mismatch on open fails Held and closes anchor cleanly.
            val mismatchAnchor = TestPosixDirectoryAnchor(
                directory = dir,
                overrideDirStamp = { it.copy(inode = it.inode + 999L) },
            )
            val openMismatch = jvmAcquirePhysicalNativeInternal(
                directory = dir,
                spec = spec,
                keyId = keyId,
                cipherFactory = { IdentityCipher() },
                expected = null,
                create = true,
                macAnchorFactory = { mismatchAnchor },
            )
            assertEquals(PhysicalNativeOpenV1.Held, openMismatch)
            assertTrue(mismatchAnchor.closed)

            // 2. Open cleanly, then simulate open-FD inode mismatch (decoy swap) -> access fails Held.
            val liveAnchor = TestPosixDirectoryAnchor(dir)
            val opened = assertIs<PhysicalNativeOpenV1.Opened>(
                jvmAcquirePhysicalNativeInternal(
                    directory = dir,
                    spec = spec,
                    keyId = keyId,
                    cipherFactory = { IdentityCipher() },
                    expected = null,
                    create = true,
                    macAnchorFactory = { liveAnchor },
                ),
            ).owned
            val payload = ByteArray(PhysicalNativeLayoutV1.ANCHOR.bytes) { 0x11 }
            assertIs<PhysicalSpoolAccess.Value<Unit>>(opened.file.access { opened.file.initialize(payload) })

            liveAnchor.overrideOpenFileStamp = { _, s -> s.copy(inode = s.inode + 42L) }
            assertEquals(PhysicalSpoolAccess.Held, opened.file.access { opened.file.read(0, cellSize) })

            // 3. Simulated directory close failure propagates as HELD.
            // Defer deletion until @AfterClass so ext4 does not immediately recycle this inode
            // into the next @Test while JvmPhysicalSpoolProcessOwner intentionally retains it.
            liveAnchor.failClose = true
            assertEquals(LocalPhysicalSpoolClose.HELD, opened.file.close())
            deferredCleanup.add(dir)
        } finally {
            if (dir !in deferredCleanup) deleteTree(dir)
        }
    }

    @Test
    fun anchoredSpoolFailsClosedOnDirectoryModeDriftChildSwapAndListMismatch() {
        val dir = createPrivateTempDir()
        try {
            val keyId = DomainId("55555555-5555-4555-8555-555555555555")
            val installationId = DomainId("66666666-6666-4666-8666-666666666666")
            val spec = PhysicalNativeFileSpecV1(
                installationId = installationId,
                keyId = keyId,
                segments = listOf("anchor"),
                layout = PhysicalNativeLayoutV1.ANCHOR,
                generation = 0,
            )
            val cellSize = LocalPhysicalJournalFormatV1.CELL_BYTES
            val liveAnchor = TestPosixDirectoryAnchor(dir)
            val opened = assertIs<PhysicalNativeOpenV1.Opened>(
                jvmAcquirePhysicalNativeInternal(
                    directory = dir,
                    spec = spec,
                    keyId = keyId,
                    cipherFactory = { IdentityCipher() },
                    expected = null,
                    create = true,
                    macAnchorFactory = { liveAnchor },
                ),
            ).owned
            assertIs<PhysicalSpoolAccess.Value<Unit>>(
                opened.file.access { opened.file.initialize(ByteArray(PhysicalNativeLayoutV1.ANCHOR.bytes)) },
            )

            liveAnchor.overrideChildStamp = { _, stamp -> stamp?.copy(inode = stamp.inode + 77L) }
            assertEquals(PhysicalSpoolAccess.Held, opened.file.access { opened.file.read(0, cellSize) })
            assertEquals(LocalPhysicalSpoolClose.CLOSED, opened.file.close())

            val tamperedList = jvmListPhysicalNative(
                directory = dir,
                expectedDirectoryIdentity = opened.native.directoryIdentity,
                macAnchorFactory = {
                    TestPosixDirectoryAnchor(dir, overrideDirStamp = { it.copy(inode = it.inode + 1L) })
                },
            )
            assertNull(tamperedList)
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun anchoredDiscoverySlotFilesReadWriteCloseAndPropagateUncertainClose() {
        val parent = createPrivateTempDir()
        try {
            val scope = BranchScope(
                organizationId = DomainId("11111111-1111-4111-8111-111111111111"),
                companyId = DomainId("22222222-2222-4222-8222-222222222222"),
                branchId = DomainId("33333333-3333-4333-8333-333333333333"),
            )
            val installationId = DomainId("44444444-4444-4444-8444-444444444444")
            val deviceId = DomainId("55555555-5555-4555-8555-555555555555")
            val keyId = DomainId("66666666-6666-4666-8666-666666666666")
            val master = LocalPhysicalCatalogueBinding(
                scope, installationId, deviceId, DomainId("77777777-7777-4777-8777-777777777777"),
                LocalPhysicalSpoolRole.MASTER, keyId,
            )
            val client = LocalPhysicalCatalogueBinding(
                scope, installationId, deviceId, DomainId("88888888-8888-4888-8888-888888888888"),
                LocalPhysicalSpoolRole.CLIENT, keyId,
            )
            var createdAnchor: TestPosixDirectoryAnchor? = null
            val created = DesktopPhysicalDiscoverySlotFiles.openOrCreateInParentWithOutcome(
                parent = parent,
                requireCurrentCustody = {},
                containerName = "discovery-test-v1",
                master = master,
                client = client,
                cipher = IdentityCipher(),
                create = true,
                macAnchorFactory = { path -> TestPosixDirectoryAnchor(path).also { createdAnchor = it } },
            )
            val files = assertNotNull(created.files)
            assertFalse(created.cleanupUncertain)
            val slotBytes = ByteArray(LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES) { (it % 251).toByte() }
            assertTrue(files.writeAndForceSlot(LocalPhysicalDiscoverySlot.EVEN, slotBytes))
            assertContentEquals(slotBytes, assertNotNull(files.readSlot(LocalPhysicalDiscoverySlot.EVEN)))
            assertEquals(LocalPhysicalSpoolClose.CLOSED, files.close())
            assertTrue(assertNotNull(createdAnchor).closed)

            // Reopen with simulated close failure on error must surface cleanupUncertain = true.
            val uncertain = DesktopPhysicalDiscoverySlotFiles.openOrCreateInParentWithOutcome(
                parent = parent,
                requireCurrentCustody = {},
                containerName = "discovery-test-v1",
                master = master,
                client = client,
                cipher = IdentityCipher(),
                create = false,
                macAnchorFactory = { path ->
                    TestPosixDirectoryAnchor(
                        directory = path,
                        overrideDirStamp = { it.copy(inode = it.inode + 100L) },
                        failClose = true,
                    )
                },
            )
            assertNull(uncertain.files)
            assertTrue(uncertain.cleanupUncertain)
            deferredCleanup.add(parent)
        } finally {
            if (parent !in deferredCleanup) deleteTree(parent)
        }
    }

    @Test
    fun anchoredDiscoveryArchiveDirOpsCreateReadForceDeleteAndFailClosedOnTamper() {
        val dir = createPrivateTempDir()
        try {
            val owner = Files.readAttributes(dir, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).owner().name
            val factory: (Path) -> JvmPosixDirectoryAnchor = { TestPosixDirectoryAnchor(it) }
            val filename = "archive-seg-0001.v1.enc"
            val data = "ukkera-anchored-discovery-archive".encodeToByteArray()

            DesktopPosixDiscoveryDirOps.createPrivateFile(dir, filename, owner, data, anchorFactory = factory)
            assertFailsWith<FileAlreadyExistsException> {
                DesktopPosixDiscoveryDirOps.createPrivateFile(dir, filename, owner, data, anchorFactory = factory)
            }

            val fileKey = Files.readAttributes(dir.resolve(filename), PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                .fileKey().toString()
            val readBack = DesktopPosixDiscoveryDirOps.readPrivateFile(
                dir, filename, owner, fileKey, data.size..data.size, anchorFactory = factory,
            )
            assertContentEquals(data, assertNotNull(readBack))

            DesktopPosixDiscoveryDirOps.forcePrivateFile(
                dir, filename, owner, fileKey, data.size..data.size, anchorFactory = factory,
            )

            // Tampered link count on delete fails closed.
            assertFailsWith<IllegalStateException> {
                DesktopPosixDiscoveryDirOps.deletePrivateFile(
                    dir,
                    filename,
                    owner,
                    anchorFactory = {
                        TestPosixDirectoryAnchor(it, overrideChildStamp = { _, s -> s?.copy(links = 2) })
                    },
                )
            }

            DesktopPosixDiscoveryDirOps.deletePrivateFile(dir, filename, owner, anchorFactory = factory)
            assertFalse(Files.exists(dir.resolve(filename), LinkOption.NOFOLLOW_LINKS))
            assertFailsWith<NoSuchFileException> {
                DesktopPosixDiscoveryDirOps.deletePrivateFile(dir, filename, owner, anchorFactory = factory)
            }
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun realMacPhysicalDirectoryHandleSmokeWhenRunningOnMacOs() {
        assumeTrue(System.getProperty("os.name").orEmpty().let { it.startsWith("Mac") || it.startsWith("Darwin") })
        val dir = createPrivateTempDir()
        try {
            MacPhysicalDirectoryHandle.open(dir).use { handle ->
                val dirStamp = handle.fstatDirectory()
                assertTrue(dirStamp.isDirectory && !dirStamp.isSymbolicLink && dirStamp.permissionBits == 0x1c0)
                handle.openChildFile("smoke.v1.enc", read = true, write = true, createExclusive = true).use { file ->
                    assertTrue(file.tryLockExclusive())
                    val payload = "mac-native-dirfd".encodeToByteArray()
                    assertEquals(payload.size, file.pwriteAt(payload, 0, payload.size, 0L))
                    file.fsyncFile()
                    val openStamp = file.fstatFile()
                    assertTrue(openStamp.isRegularFile && openStamp.permissionBits == 0x180 && openStamp.size == payload.size.toLong())
                    val out = ByteArray(payload.size)
                    assertEquals(payload.size, file.preadAt(out, 0, out.size, 0L))
                    assertContentEquals(payload, out)
                }
                handle.fsyncDirectory()
                assertEquals(listOf("smoke.v1.enc"), handle.listEntries(16))
                assertNotNull(handle.fstatChild("smoke.v1.enc"))
                assertTrue(handle.unlinkChildFile("smoke.v1.enc"))
                assertNull(handle.fstatChild("smoke.v1.enc"))
            }
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun singleFilenameRejectsTraversalAndSeparators() {
        assertEquals("anchor.v1.enc", jvmSpoolSingleFilename(Path.of("anchor.v1.enc")))
        assertFailsWith<IllegalStateException> { jvmSpoolSingleFilename(Path.of(".")) }
        assertFailsWith<IllegalStateException> { jvmSpoolSingleFilename(Path.of("..")) }
        assertFailsWith<IllegalStateException> { jvmSpoolSingleFilename(Path.of("../escape")) }
        assertFailsWith<IllegalStateException> { jvmSpoolSingleFilename(Path.of("sub/file")) }
    }

    companion object {
        private val deferredCleanup = mutableListOf<Path>()

        @JvmStatic
        @AfterClass
        fun cleanupDeferredDirs() {
            for (root in deferredCleanup.toList()) {
                if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) continue
                Files.walk(root).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
            deferredCleanup.clear()
        }

        private fun statToStamp(path: Path): MacPosixEntryStamp {
            val s = jvmSpoolStat(path)
            return MacPosixEntryStamp(
                device = s.dev,
                inode = s.ino,
                uid = s.uid,
                gid = s.gid,
                mode = s.mode.toInt(),
                links = s.nlink.toInt(),
                size = s.size,
            )
        }
    }
}
