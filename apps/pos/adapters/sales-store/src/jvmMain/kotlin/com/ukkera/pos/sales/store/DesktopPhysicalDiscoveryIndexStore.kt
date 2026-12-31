package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.SecureDirectoryStream
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFileAttributes
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

/**
 * Monotonic OS-protected secret-store parity pin backed by [DesktopMasterClientJournalCustody]
 * in a namespace strictly disjoint from the physical journal AES-256-GCM data-key namespace.
 *
 * Uses [DesktopMasterClientJournalCustody]'s `head-0` / `head-1` parity slots under
 * `<discoveryPinNamespace><pinIndexId>/<pinKeyId>/<16-hex-gen>/<64-hex-digest>` (zero `DATA_SLOT`
 * entries allowed in this prefix). Because the pin prefix is disjoint from [dataKeyName]'s prefix
 * and lives outside the mutable A/B slot files, neither physical data-key operations nor A/B file
 * ciphertext replay can collide with or bypass the monotonic pin.
 */
internal class DesktopPhysicalDiscoveryRootPin(
    private val custody: DesktopMasterClientJournalCustody,
    private val pinBaseName: String,
    private val dataKeyName: String,
) : LocalPhysicalDiscoveryRootPin {
    private val prefix: String
    private val headPrefix: String = "$pinBaseName/"

    init {
        val (pinPrefix, _) = requireDisjointNamespace(pinBaseName, dataKeyName)
        prefix = pinPrefix
    }

    override val pinNamespaceDigest: PayloadDigest =
        sha256("ukkera.physical.discovery-pin-namespace/v1:$prefix".encodeToByteArray())

    override fun readPins(): List<LocalPhysicalDiscoveryPinnedHead>? = try {
        custody.requireCurrent()
        custody.keyNames(prefix).map { entry ->
            // Disjoint namespace: NO data-key or foreign entry may ever exist under this prefix.
            if (!entry.startsWith(headPrefix)) error("physical.discovery.pin_foreign")
            val rest = entry.removePrefix(headPrefix)
            val slash = rest.indexOf('/')
            check(slash == 16 && rest.length == 16 + 1 + 64) { "physical.discovery.pin_shape" }
            val genHex = rest.substring(0, 16)
            val digestHex = rest.substring(17)
            val generation = genHex.toLong(16)
            check(generation in 1L until Long.MAX_VALUE && generation.toString(16).padStart(16, '0') == genHex)
            LocalPhysicalDiscoveryPinnedHead(generation, PayloadDigest(digestHex))
        }.sortedBy { it.generation }
    } catch (_: Exception) {
        null
    }

    override fun pinNext(generation: Long, sealedRootDigest: PayloadDigest): Boolean = try {
        custody.requireCurrent()
        check(generation in 1L until Long.MAX_VALUE)
        custody.createKey(headEntryName(generation, sealedRootDigest))
        true
    } catch (_: Exception) {
        false
    }

    override fun deleteSuperseded(generation: Long, sealedRootDigest: PayloadDigest): Boolean = try {
        custody.requireCurrent()
        custody.deleteKey(headEntryName(generation, sealedRootDigest))
        true
    } catch (_: Exception) {
        false
    }

    private fun headEntryName(generation: Long, sealedRootDigest: PayloadDigest): String =
        "$headPrefix${generation.toString(16).padStart(16, '0')}/${sealedRootDigest.value}"

    companion object {
        internal fun requireDisjointNamespace(pinBaseName: String, dataKeyName: String): Pair<String, String> {
            require('/' in pinBaseName && '/' in dataKeyName) { "physical.discovery.pin_namespace_shape" }
            val pinPrefix = pinBaseName.substringBeforeLast('/') + "/"
            val dataKeyPrefix = dataKeyName.substringBeforeLast('/') + "/"
            require(pinBaseName != dataKeyName &&
                pinPrefix != dataKeyPrefix &&
                !pinBaseName.startsWith(dataKeyPrefix) &&
                !dataKeyName.startsWith(pinPrefix)) {
                "physical.discovery.pin_namespace_collision"
            }
            return pinPrefix to dataKeyPrefix
        }
    }
}

/**
 * Exclusive-locked POSIX preallocated A/B slot files in a sibling service-private container
 * (`ukkera-desktop-master-physical-discovery-index[-training]-v1`), keeping zero overlap with
 * [DesktopMasterPhysicalNamespace]'s strict `physical-journal-v1` directory census.
 */
internal class DesktopPhysicalDiscoverySlotFiles private constructor(
    override val cipher: PhysicalSpoolCipher,
    internal val leafDirectory: Path,
    internal val leafDirIdentity: String,
    internal val ownerIdentity: String,
    private val directoryOwner: DiscoveryDirectoryOwner,
    private val evenSlot: OwnedSlot,
    private val oddSlot: OwnedSlot,
) : LocalPhysicalDiscoverySlotFiles {
    internal sealed interface DiscoveryDirectoryOwner {
        fun syncDirectory()
        fun close(): Boolean

        class Channel(private val channel: FileChannel) : DiscoveryDirectoryOwner {
            override fun syncDirectory() { channel.force(true) }
            override fun close(): Boolean = runCleanup { channel.close() }
        }

        class Anchored(private val anchor: JvmPosixDirectoryAnchor) : DiscoveryDirectoryOwner {
            override fun syncDirectory() { anchor.fsyncDirectory() }
            override fun close(): Boolean = runCleanup { anchor.close() }
        }
    }

    internal sealed interface DiscoverySlotIo {
        fun readExact(expectedBytes: Int): ByteArray?
        fun writeAndForce(bytes: ByteArray): Boolean
        fun close(): Boolean

        class Channel(
            private val channel: FileChannel,
            private val lock: FileLock,
        ) : DiscoverySlotIo {
            override fun readExact(expectedBytes: Int): ByteArray? {
                val size = channel.size()
                if (size != expectedBytes.toLong()) return null
                val bytes = ByteArray(expectedBytes)
                var transferred = false
                try {
                    val buffer = ByteBuffer.wrap(bytes)
                    var offset = 0L
                    while (buffer.hasRemaining()) {
                        val read = channel.read(buffer, offset)
                        if (read <= 0) return null
                        offset += read
                    }
                    transferred = true
                    return bytes
                } finally {
                    if (!transferred) bytes.fill(0)
                }
            }

            override fun writeAndForce(bytes: ByteArray): Boolean {
                val buffer = ByteBuffer.wrap(bytes)
                var offset = 0L
                while (buffer.hasRemaining()) {
                    val written = channel.write(buffer, offset)
                    if (written <= 0) return false
                    offset += written
                }
                // Preallocated fixed-size slot files already synced directory on creation;
                // in-place overwrites never change file size/extents, so channel.force(false)
                // (fdatasync) provides full crash durability without redundant mtime journaling.
                channel.force(false)
                return true
            }

            override fun close(): Boolean {
                var ok = runCleanup { if (lock.isValid) lock.release() }
                ok = runCleanup { channel.close() } && ok
                return ok
            }
        }

        class Anchored(
            private val file: JvmPosixFileHandle,
            private val expectedDev: Long,
            private val expectedIno: Long,
            private val expectedUid: Long,
            private val expectedGid: Long,
        ) : DiscoverySlotIo {
            private fun requireCurrentFile(expectedSize: Long) {
                val stamp = file.fstatFile()
                check(stamp.isRegularFile && !stamp.isSymbolicLink && stamp.permissionBits == 0x180 &&
                    stamp.links == 1 && stamp.device == expectedDev && stamp.inode == expectedIno &&
                    stamp.uid == expectedUid && stamp.gid == expectedGid && stamp.size == expectedSize)
            }

            override fun readExact(expectedBytes: Int): ByteArray? {
                requireCurrentFile(expectedBytes.toLong())
                val bytes = ByteArray(expectedBytes)
                var transferred = false
                try {
                    var offset = 0
                    while (offset < expectedBytes) {
                        val read = file.preadAt(bytes, offset, expectedBytes - offset, offset.toLong())
                        if (read <= 0) return null
                        offset += read
                    }
                    requireCurrentFile(expectedBytes.toLong())
                    transferred = true
                    return bytes
                } finally {
                    if (!transferred) bytes.fill(0)
                }
            }

            override fun writeAndForce(bytes: ByteArray): Boolean {
                requireCurrentFile(bytes.size.toLong())
                var offset = 0
                while (offset < bytes.size) {
                    val written = file.pwriteAt(bytes, offset, bytes.size - offset, offset.toLong())
                    if (written <= 0) return false
                    offset += written
                }
                file.fsyncFile()
                requireCurrentFile(bytes.size.toLong())
                return true
            }

            override fun close(): Boolean = runCleanup { file.close() }
        }
    }

    private class OwnedSlot(
        val io: DiscoverySlotIo,
        val processOwner: JvmPhysicalSpoolProcessOwner,
        val identity: LocalPhysicalSpoolNativeIdentity,
    )

    private var closed = false
    private var closeResult: LocalPhysicalSpoolClose? = null

    override fun slotIdentity(slot: LocalPhysicalDiscoverySlot): LocalPhysicalSpoolNativeIdentity =
        owned(slot).identity

    override fun readSlot(slot: LocalPhysicalDiscoverySlot): ByteArray? = try {
        check(!closed)
        val target = owned(slot)
        target.processOwner.requireCurrent()
        target.io.readExact(LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES)
    } catch (_: Exception) {
        null
    }

    override fun writeAndForceSlot(slot: LocalPhysicalDiscoverySlot, bytes: ByteArray): Boolean = try {
        check(!closed && bytes.size == LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES)
        val target = owned(slot)
        target.processOwner.requireCurrent()
        target.io.writeAndForce(bytes)
    } catch (_: Exception) {
        false
    }

    override fun close(): LocalPhysicalSpoolClose {
        closeResult?.let { return it }
        closed = true
        var ok = true
        for (slot in listOf(evenSlot, oddSlot)) {
            var slotOk = slot.io.close()
            if (slotOk) slotOk = slot.processOwner.release()
            ok = slotOk && ok
        }
        ok = directoryOwner.close() && ok
        return (if (ok) LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD).also {
            closeResult = it
        }
    }

    private fun owned(slot: LocalPhysicalDiscoverySlot): OwnedSlot = when (slot) {
        LocalPhysicalDiscoverySlot.EVEN -> evenSlot
        LocalPhysicalDiscoverySlot.ODD -> oddSlot
    }

    companion object {
        private const val EVEN_FILENAME = "physical.discovery-index-a-v1.enc"
        private const val ODD_FILENAME = "physical.discovery-index-b-v1.enc"
        internal val DIR_PERMS = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)
        internal val FILE_PERMS = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)

        internal class SlotFilesOpenOutcome(
            val files: DesktopPhysicalDiscoverySlotFiles?,
            val cleanupUncertain: Boolean,
        )

        fun openOrCreate(
            custody: DesktopMasterClientJournalCustody,
            containerName: String,
            master: LocalPhysicalCatalogueBinding,
            client: LocalPhysicalCatalogueBinding,
            cipher: PhysicalSpoolCipher,
            create: Boolean,
        ): DesktopPhysicalDiscoverySlotFiles? =
            openOrCreateWithOutcome(custody, containerName, master, client, cipher, create).files

        internal fun openOrCreateWithOutcome(
            custody: DesktopMasterClientJournalCustody,
            containerName: String,
            master: LocalPhysicalCatalogueBinding,
            client: LocalPhysicalCatalogueBinding,
            cipher: PhysicalSpoolCipher,
            create: Boolean,
            macAnchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null,
        ): SlotFilesOpenOutcome {
            if (windowsPhysicalProfile(custody.parentDirectory)) return SlotFilesOpenOutcome(null, false)
            return openOrCreateInParentWithOutcome(
                parent = custody.parentDirectory,
                requireCurrentCustody = { custody.requireCurrent() },
                containerName = containerName,
                master = master,
                client = client,
                cipher = cipher,
                create = create,
                macAnchorFactory = macAnchorFactory,
            )
        }

        internal fun openOrCreateInParentWithOutcome(
            parent: Path,
            requireCurrentCustody: () -> Unit,
            containerName: String,
            master: LocalPhysicalCatalogueBinding,
            client: LocalPhysicalCatalogueBinding,
            cipher: PhysicalSpoolCipher,
            create: Boolean,
            macAnchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null,
        ): SlotFilesOpenOutcome {
            var dirOwner: DiscoveryDirectoryOwner? = null
            var even: OwnedSlot? = null
            var odd: OwnedSlot? = null
            var transferred = false
            var cleanupUncertain = false
            var outcome = SlotFilesOpenOutcome(null, false)
            try {
                requireCurrentCustody()
                check(parent.isAbsolute && parent.normalize() == parent && parent.fileSystem === FileSystems.getDefault())
                val container = parent.resolve(containerName)
                val installation = container.resolve(master.installationId.value)
                val leaf = installation.resolve("${master.catalogueId.value}-${client.catalogueId.value}")
                if (create) {
                    ensurePrivateDir(container, parent)
                    ensurePrivateDir(installation, container)
                    createExclusivePrivateDir(leaf, installation)
                } else {
                    requirePrivateDir(container)
                    requirePrivateDir(installation)
                    requirePrivateDir(leaf)
                }
                val dirAttrs = Files.readAttributes(leaf, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                val dirIdentity = dirAttrs.fileKey().toString()
                val ownerIdentity = dirAttrs.owner().name
                val useAnchor = macAnchorFactory != null || macPosixPhysicalProfile(leaf)
                if (useAnchor) {
                    val leafStat = jvmSpoolStat(leaf)
                    jvmSpoolRequirePrivateDirectory(leafStat)
                    val anchor = macAnchorFactory?.invoke(leaf)
                        ?: openMacPosixDirectoryAnchor(leaf)
                        ?: error("physical.discovery.secure_dir")
                    dirOwner = DiscoveryDirectoryOwner.Anchored(anchor)
                    requireAnchoredDirectoryMatches(anchor, leafStat)
                    even = openAnchoredSlot(leaf, anchor, leafStat, EVEN_FILENAME, dirIdentity, ownerIdentity, cipher.identity, create)
                    odd = openAnchoredSlot(leaf, anchor, leafStat, ODD_FILENAME, dirIdentity, ownerIdentity, cipher.identity, create)
                    if (create) anchor.fsyncDirectory()
                } else {
                    val openedDir = FileChannel.open(leaf, setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))
                    dirOwner = DiscoveryDirectoryOwner.Channel(openedDir)
                    even = openSecureSlot(leaf, EVEN_FILENAME, dirIdentity, ownerIdentity, cipher.identity, create)
                    odd = openSecureSlot(leaf, ODD_FILENAME, dirIdentity, ownerIdentity, cipher.identity, create)
                    if (create) openedDir.force(true)
                }
                val created = DesktopPhysicalDiscoverySlotFiles(
                    cipher = cipher,
                    leafDirectory = leaf,
                    leafDirIdentity = dirIdentity,
                    ownerIdentity = ownerIdentity,
                    directoryOwner = checkNotNull(dirOwner),
                    evenSlot = checkNotNull(even),
                    oddSlot = checkNotNull(odd),
                )
                transferred = true
                outcome = SlotFilesOpenOutcome(created, false)
            } catch (_: SlotOpenCleanupUncertainException) {
                cleanupUncertain = true
                outcome = SlotFilesOpenOutcome(null, true)
            } catch (_: Exception) {
                outcome = SlotFilesOpenOutcome(null, false)
            } finally {
                if (!transferred) {
                    for (slot in listOfNotNull(even, odd)) {
                        var slotOk = slot.io.close()
                        if (slotOk) slotOk = slot.processOwner.release()
                        if (!slotOk) cleanupUncertain = true
                    }
                    if (dirOwner != null && !dirOwner.close()) cleanupUncertain = true
                }
            }
            return if (!transferred && cleanupUncertain) SlotFilesOpenOutcome(null, true) else outcome
        }

        private class SlotOpenCleanupUncertainException : Exception()

        private fun openAnchoredSlot(
            directory: Path,
            anchor: JvmPosixDirectoryAnchor,
            dirStat: JvmSpoolStat,
            filename: String,
            dirIdentity: String,
            ownerIdentity: String,
            cipherIdentity: String,
            create: Boolean,
        ): OwnedSlot {
            val processOwner = JvmPhysicalSpoolProcessOwner.acquire("$dirIdentity:$filename")
            var fileHandle: JvmPosixFileHandle? = null
            var transferred = false
            try {
                requireAnchoredDirectoryMatches(anchor, dirStat)
                val opened = anchor.openChildFile(filename, read = true, write = true, createExclusive = create)
                fileHandle = opened
                if (!opened.tryLockExclusive()) error("physical.discovery.locked")
                if (create) {
                    val zeros = ByteArray(LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES)
                    var offset = 0
                    while (offset < zeros.size) {
                        val written = opened.pwriteAt(zeros, offset, zeros.size - offset, offset.toLong())
                        check(written > 0)
                        offset += written
                    }
                    opened.fsyncFile()
                }
                val target = directory.resolve(filename)
                val pathChild = jvmSpoolStat(target)
                check(pathChild.regularFile && !pathChild.symbolicLink &&
                    (pathChild.mode and 0xfffL) == 0x180L && pathChild.nlink == 1L &&
                    pathChild.uid == dirStat.uid && pathChild.size == LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES.toLong())
                val childStamp = anchor.fstatChild(filename) ?: error("physical.discovery.file_identity")
                requireAnchoredFileMatches(childStamp, pathChild)
                val openStamp = opened.fstatFile()
                requireAnchoredFileMatches(openStamp, pathChild)
                val attrs = Files.readAttributes(target, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                check(attrs.isRegularFile && !attrs.isSymbolicLink && attrs.permissions() == FILE_PERMS &&
                    attrs.owner().name == ownerIdentity && "${attrs.fileKey().javaClass.name}:${attrs.fileKey()}" == pathChild.identity)
                val identity = LocalPhysicalSpoolNativeIdentity(
                    LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                    dirIdentity,
                    attrs.fileKey().toString(),
                    ownerIdentity,
                    cipherIdentity,
                )
                val io = DiscoverySlotIo.Anchored(
                    file = opened,
                    expectedDev = openStamp.device,
                    expectedIno = openStamp.inode,
                    expectedUid = openStamp.uid,
                    expectedGid = openStamp.gid,
                )
                val result = OwnedSlot(io, processOwner, identity)
                transferred = true
                return result
            } finally {
                if (!transferred) {
                    var ok = true
                    ok = runCleanup { fileHandle?.close() } && ok
                    if (ok) ok = processOwner.release()
                    if (!ok) throw SlotOpenCleanupUncertainException()
                }
            }
        }

        private fun openSecureSlot(
            directory: Path,
            filename: String,
            dirIdentity: String,
            ownerIdentity: String,
            cipherIdentity: String,
            create: Boolean,
        ): OwnedSlot {
            val processOwner = JvmPhysicalSpoolProcessOwner.acquire("$dirIdentity:$filename")
            var channel: FileChannel? = null
            var lock: FileLock? = null
            var streamCloseUncertain = false
            var transferred = false
            try {
                val stream = Files.newDirectoryStream(directory)
                var openedKey: String
                try {
                    val secure = stream as? SecureDirectoryStream<Path> ?: error("physical.discovery.secure_dir")
                    val relative = directory.fileSystem.getPath(filename)
                    val options = mutableSetOf<OpenOption>(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
                    if (create) options += StandardOpenOption.CREATE_NEW
                    val raw = secure.newByteChannel(relative, options, PosixFilePermissions.asFileAttribute(FILE_PERMS))
                    val ch = raw as? FileChannel ?: run {
                        if (!runCleanup { raw.close() }) streamCloseUncertain = true
                        error("physical.discovery.file_channel")
                    }
                    channel = ch
                    val attrs = Files.readAttributes(directory.resolve(filename), PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                    check(attrs.isRegularFile && !attrs.isSymbolicLink && attrs.permissions() == FILE_PERMS && attrs.owner().name == ownerIdentity)
                    openedKey = attrs.fileKey().toString()
                } finally {
                    if (!runCleanup { stream.close() }) streamCloseUncertain = true
                }
                if (streamCloseUncertain) throw SlotOpenCleanupUncertainException()
                val ownedChannel = checkNotNull(channel)
                lock = try { ownedChannel.tryLock(0L, Long.MAX_VALUE, false) }
                catch (_: OverlappingFileLockException) { error("physical.discovery.locked") }
                    ?: error("physical.discovery.locked")
                if (create) {
                    val zeros = ByteBuffer.allocate(LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES)
                    var offset = 0L
                    while (zeros.hasRemaining()) {
                        val written = ownedChannel.write(zeros, offset)
                        check(written > 0)
                        offset += written
                    }
                    ownedChannel.force(true)
                }
                val identity = LocalPhysicalSpoolNativeIdentity(
                    LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                    dirIdentity,
                    openedKey,
                    ownerIdentity,
                    cipherIdentity,
                )
                val result = OwnedSlot(DiscoverySlotIo.Channel(ownedChannel, checkNotNull(lock)), processOwner, identity)
                transferred = true
                return result
            } finally {
                if (!transferred) {
                    var ok = !streamCloseUncertain
                    ok = runCleanup { if (lock?.isValid == true) lock.release() } && ok
                    ok = runCleanup { channel?.close() } && ok
                    if (ok) ok = processOwner.release()
                    if (!ok) throw SlotOpenCleanupUncertainException()
                }
            }
        }

        internal fun ensurePrivateDir(path: Path, parent: Path) {
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                createExclusivePrivateDir(path, parent)
            } else {
                requirePrivateDir(path)
            }
        }

        internal fun createExclusivePrivateDir(path: Path, parent: Path) {
            Files.createDirectory(path, PosixFilePermissions.asFileAttribute(DIR_PERMS))
            requirePrivateDir(path)
            FileChannel.open(parent, setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)).use { it.force(true) }
        }

        internal fun requirePrivateDir(path: Path) {
            val attrs = Files.readAttributes(path, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            check(attrs.isDirectory && !attrs.isSymbolicLink && attrs.permissions() == DIR_PERMS)
        }

        private fun runCleanup(block: () -> Unit): Boolean = try { block(); true } catch (_: Exception) { false }
    }
}

/**
 * POSIX durable Tier-2 archive segment and bucket manifest backing inside the owner's private
 * sibling `archive/bucket-BBB/` hierarchy under the discovery leaf directory.
 *
 * Enforces:
 * - Strict no-follow `SecureDirectoryStream` access, `0700` dirs, `0600` files, exact owner checks;
 * - Exclusive `CREATE_NEW` + full write + `channel.force(true)` + parent bucket dir `force(true)`;
 * - Never overwrites an existing file (returns [LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS]);
 * - Never deletes any archive segment or original physical evidence file;
 * - [deleteSupersededBucketManifest] deletes ONLY the exact superseded derived bucket manifest
 *   inside the owned bucket directory after the successor root pin is durable.
 */
internal class DesktopPhysicalDiscoveryArchiveFiles private constructor(
    override val cipher: PhysicalSpoolCipher,
    private val requireCurrentCustody: () -> Unit,
    internal val archiveRoot: Path,
    private val archiveDirIdentity: String,
    private val ownerIdentity: String,
) : LocalPhysicalDiscoveryArchiveFiles {
    override val supportsAllocationNodes: Boolean get() = true

    override fun readAllocationNode(digest: PayloadDigest): ByteArray? {
        val directory = allocationNodeDirectory(digest, create = false) ?: return null
        return readPrivateFile(directory, digest.value, ALLOCATION_NODE_ENVELOPE_BYTES)
    }

    override fun createAndForceAllocationNode(
        digest: PayloadDigest,
        bytes: ByteArray,
    ): LocalPhysicalDiscoveryArchiveCreateOutcome = try {
        check(bytes.size in ALLOCATION_NODE_ENVELOPE_BYTES)
        val directory = checkNotNull(allocationNodeDirectory(digest, create = true))
        createPrivateFile(directory, digest.value, bytes)
    } catch (_: Exception) {
        LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED
    }

    override fun forceAllocationNode(digest: PayloadDigest): Boolean = try {
        val directory = checkNotNull(allocationNodeDirectory(digest, create = false))
        val name = digest.value
        val expectedIdentity = requirePrivateArchiveFile(directory.resolve(name))
        DesktopPosixDiscoveryDirOps.forcePrivateFile(
            directory = directory,
            filename = name,
            ownerIdentity = ownerIdentity,
            expectedFileIdentity = expectedIdentity,
            expectedBytes = ALLOCATION_NODE_ENVELOPE_BYTES,
        )
        requireCurrentCustody()
        requireArchiveRootCurrent()
        true
    } catch (_: Exception) {
        false
    }

    private fun allocationNodeDirectory(digest: PayloadDigest, create: Boolean): Path? {
        requireCurrentCustody()
        requireArchiveRootCurrent()
        val parent = archiveRoot.resolve("allocation-nodes")
        if (create) DesktopPhysicalDiscoverySlotFiles.ensurePrivateDir(parent, archiveRoot)
        else if (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) return null
        requireBucketDir(parent)
        val bucket = parent.resolve(digest.value.take(2))
        if (create) DesktopPhysicalDiscoverySlotFiles.ensurePrivateDir(bucket, parent)
        else if (!Files.exists(bucket, LinkOption.NOFOLLOW_LINKS)) return null
        requireBucketDir(bucket)
        return bucket
    }

    override fun segmentIdentity(generation: Int): LocalPhysicalSpoolNativeIdentity? = try {
        val bucket = LocalPhysicalJournalFormatV2.bucketOf(generation)
        val rel = "${LocalPhysicalJournalFormatV2.bucketDirName(bucket)}/${LocalPhysicalJournalFormatV2.archiveSegmentFilename(generation)}"
        LocalPhysicalSpoolNativeIdentity(
            LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
            archiveDirIdentity,
            rel,
            ownerIdentity,
            cipher.identity,
        )
    } catch (_: Exception) {
        null
    }

    override fun bucketManifestIdentity(bucket: Int, sealedCount: Int): LocalPhysicalSpoolNativeIdentity? = try {
        val rel = "${LocalPhysicalJournalFormatV2.bucketDirName(bucket)}/${LocalPhysicalJournalFormatV2.bucketManifestFilename(bucket, sealedCount)}"
        LocalPhysicalSpoolNativeIdentity(
            LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
            archiveDirIdentity,
            rel,
            ownerIdentity,
            cipher.identity,
        )
    } catch (_: Exception) {
        null
    }

    override fun readSegment(generation: Int): ByteArray? = try {
        val bucket = LocalPhysicalJournalFormatV2.bucketOf(generation)
        readPrivateFile(
            bucket = bucket,
            filename = LocalPhysicalJournalFormatV2.archiveSegmentFilename(generation),
            expectedBytes = LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES,
        )
    } catch (_: Exception) {
        null
    }

    override fun readBucketManifest(bucket: Int, sealedCount: Int): ByteArray? = try {
        readPrivateFile(
            bucket = bucket,
            filename = LocalPhysicalJournalFormatV2.bucketManifestFilename(bucket, sealedCount),
            expectedBytes = LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_SLOT_BYTES,
        )
    } catch (_: Exception) {
        null
    }

    override fun createAndForceSegment(
        generation: Int,
        bytes: ByteArray,
    ): LocalPhysicalDiscoveryArchiveCreateOutcome = try {
        check(bytes.size == LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES)
        val bucket = LocalPhysicalJournalFormatV2.bucketOf(generation)
        createPrivateFile(
            bucket = bucket,
            filename = LocalPhysicalJournalFormatV2.archiveSegmentFilename(generation),
            bytes = bytes,
        )
    } catch (_: Exception) {
        LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED
    }

    override fun createAndForceBucketManifest(
        bucket: Int,
        sealedCount: Int,
        bytes: ByteArray,
    ): LocalPhysicalDiscoveryArchiveCreateOutcome = try {
        check(bytes.size == LocalPhysicalDiscoveryArchiveFormatV1.BUCKET_MANIFEST_SLOT_BYTES)
        createPrivateFile(
            bucket = bucket,
            filename = LocalPhysicalJournalFormatV2.bucketManifestFilename(bucket, sealedCount),
            bytes = bytes,
        )
    } catch (_: Exception) {
        LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED
    }

    override fun deleteSupersededBucketManifest(bucket: Int, supersededSealedCount: Int): Boolean = try {
        requireCurrentCustody()
        requireArchiveRootCurrent()
        val filename = LocalPhysicalJournalFormatV2.bucketManifestFilename(bucket, supersededSealedCount)
        val parsed = LocalPhysicalJournalFormatV2.parseBucketManifest(filename)
        check(parsed != null && parsed.first == bucket && parsed.second == supersededSealedCount)
        val bucketDir = archiveRoot.resolve(LocalPhysicalJournalFormatV2.bucketDirName(bucket))
        requireBucketDir(bucketDir)
        val target = bucketDir.resolve(filename)
        val attrs = Files.readAttributes(target, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        check(attrs.isRegularFile && !attrs.isSymbolicLink &&
            attrs.permissions() == DesktopPhysicalDiscoverySlotFiles.FILE_PERMS &&
            attrs.owner().name == ownerIdentity)
        DesktopPosixDiscoveryDirOps.deletePrivateFile(bucketDir, filename, ownerIdentity)
        true
    } catch (_: NoSuchFileException) {
        true
    } catch (_: Exception) {
        false
    }

    private fun readPrivateFile(bucket: Int, filename: String, expectedBytes: Int): ByteArray? {
        val bucketDir = archiveRoot.resolve(LocalPhysicalJournalFormatV2.bucketDirName(bucket))
        return readPrivateFile(bucketDir, filename, expectedBytes..expectedBytes)
    }

    private fun readPrivateFile(bucketDir: Path, filename: String, expectedBytes: IntRange): ByteArray? {
        requireCurrentCustody()
        requireArchiveRootCurrent()
        if (!Files.exists(bucketDir, LinkOption.NOFOLLOW_LINKS)) return null
        requireBucketDir(bucketDir)
        val target = bucketDir.resolve(filename)
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return null
        val expectedIdentity = requirePrivateArchiveFile(target)
        return DesktopPosixDiscoveryDirOps.readPrivateFile(
            directory = bucketDir,
            filename = filename,
            ownerIdentity = ownerIdentity,
            expectedFileIdentity = expectedIdentity,
            expectedBytes = expectedBytes,
        )
    }

    private fun createPrivateFile(
        bucket: Int,
        filename: String,
        bytes: ByteArray,
    ): LocalPhysicalDiscoveryArchiveCreateOutcome {
        requireCurrentCustody()
        requireArchiveRootCurrent()
        val bucketDir = archiveRoot.resolve(LocalPhysicalJournalFormatV2.bucketDirName(bucket))
        DesktopPhysicalDiscoverySlotFiles.ensurePrivateDir(bucketDir, archiveRoot)
        return createPrivateFile(bucketDir, filename, bytes)
    }

    private fun createPrivateFile(bucketDir: Path, filename: String, bytes: ByteArray): LocalPhysicalDiscoveryArchiveCreateOutcome {
        requireBucketDir(bucketDir)
        return try {
            DesktopPosixDiscoveryDirOps.createPrivateFile(
                directory = bucketDir,
                filename = filename,
                ownerIdentity = ownerIdentity,
                bytes = bytes,
            )
            LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED
        } catch (_: FileAlreadyExistsException) {
            LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS
        }
    }

    private fun requireArchiveRootCurrent() {
        val attrs = Files.readAttributes(archiveRoot, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        check(attrs.isDirectory && !attrs.isSymbolicLink &&
            attrs.permissions() == DesktopPhysicalDiscoverySlotFiles.DIR_PERMS &&
            attrs.owner().name == ownerIdentity &&
            attrs.fileKey().toString() == archiveDirIdentity)
    }

    private fun requireBucketDir(bucketDir: Path) {
        val attrs = Files.readAttributes(bucketDir, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        check(attrs.isDirectory && !attrs.isSymbolicLink &&
            attrs.permissions() == DesktopPhysicalDiscoverySlotFiles.DIR_PERMS &&
            attrs.owner().name == ownerIdentity)
    }

    private fun requirePrivateArchiveFile(path: Path): String {
        val attrs = Files.readAttributes(path, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        check(attrs.isRegularFile && !attrs.isSymbolicLink &&
            attrs.permissions() == DesktopPhysicalDiscoverySlotFiles.FILE_PERMS && attrs.owner().name == ownerIdentity)
        return checkNotNull(attrs.fileKey()).toString()
    }

    companion object {
        private const val ARCHIVE_DIR_NAME = "archive"
        private val ALLOCATION_NODE_ENVELOPE_BYTES =
            (PHYSICAL_SPOOL_ENVELOPE_BYTES + 1)..(PHYSICAL_SPOOL_ENVELOPE_BYTES + 65_536)

        fun openOrCreate(
            custody: DesktopMasterClientJournalCustody,
            slotFiles: DesktopPhysicalDiscoverySlotFiles,
            create: Boolean,
        ): DesktopPhysicalDiscoveryArchiveFiles? = openAtDirectory(
            leafDirectory = slotFiles.leafDirectory,
            ownerIdentity = slotFiles.ownerIdentity,
            cipher = slotFiles.cipher,
            create = create,
            requireCurrentCustody = { custody.requireCurrent() },
        )

        internal fun openAtDirectory(
            leafDirectory: Path,
            ownerIdentity: String,
            cipher: PhysicalSpoolCipher,
            create: Boolean,
            requireCurrentCustody: () -> Unit,
        ): DesktopPhysicalDiscoveryArchiveFiles? = try {
            requireCurrentCustody()
            val archiveRoot = leafDirectory.resolve(ARCHIVE_DIR_NAME)
            if (create) {
                DesktopPhysicalDiscoverySlotFiles.createExclusivePrivateDir(archiveRoot, leafDirectory)
            } else {
                // Existing installations created prior to archive directory provisioning may create
                // the private archive container on first reopen while preserving exact 0700 checks.
                DesktopPhysicalDiscoverySlotFiles.ensurePrivateDir(archiveRoot, leafDirectory)
            }
            val attrs = Files.readAttributes(archiveRoot, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            check(attrs.isDirectory && !attrs.isSymbolicLink &&
                attrs.permissions() == DesktopPhysicalDiscoverySlotFiles.DIR_PERMS &&
                attrs.owner().name == ownerIdentity)
            DesktopPhysicalDiscoveryArchiveFiles(
                cipher = cipher,
                requireCurrentCustody = requireCurrentCustody,
                archiveRoot = archiveRoot,
                archiveDirIdentity = attrs.fileKey().toString(),
                ownerIdentity = ownerIdentity,
            )
        } catch (_: Exception) {
            null
        }
    }
}

/** Desktop durable discovery index & Tier-2 archive lifecycle factory bound to cohost custody. */
internal object DesktopPhysicalDiscoveryIndex {
    fun acquire(
        custody: DesktopMasterClientJournalCustody,
        original: AndroidOriginalLocalClient,
        dataKeyName: String,
        pinBaseName: String,
        containerName: String,
        master: LocalPhysicalAllocationCatalogue,
        client: LocalPhysicalAllocationCatalogue,
        enroll: Boolean,
    ): Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryIndexLoad> {
        val cipher = DesktopMasterPhysicalSpoolCipher(custody, dataKeyName)
        val openedFiles = DesktopPhysicalDiscoverySlotFiles.openOrCreateWithOutcome(
            custody = custody,
            containerName = containerName,
            master = master.binding,
            client = client.binding,
            cipher = cipher,
            create = enroll,
        )
        val files = openedFiles.files ?: return null to when {
            openedFiles.cleanupUncertain -> LocalPhysicalDiscoveryIndexLoad.Unmatched.uncertainClose(
                LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            enroll -> LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            else -> LocalPhysicalDiscoveryIndexLoad.Missing(LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX)
        }
        return try {
            val archiveFiles = DesktopPhysicalDiscoveryArchiveFiles.openOrCreate(
                custody = custody,
                slotFiles = files,
                create = enroll,
            )
            if (archiveFiles == null) {
                return closeUnreturnedSlotFiles(
                    files, LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE))
            }
            val pin = DesktopPhysicalDiscoveryRootPin(custody, pinBaseName, dataKeyName)
            val archiveStore = LocalPhysicalDiscoveryArchiveStore(archiveFiles, pin.pinNamespaceDigest)
            val coordinates = original.material.coordinates
            val authority = AuthorityIdentity(coordinates.assignmentId, coordinates.deviceId, original.receipt.core.authorityEpoch)
            val (masterGen, masterTip) = master.catalogueWatermark()
            val (clientGen, clientTip) = client.catalogueWatermark()
            val watermark = LocalPhysicalDiscoveryCatalogueWatermark(
                masterMaxGeneration = masterGen,
                masterTipRootDigest = masterTip,
                clientMaxGeneration = clientGen,
                clientTipRootDigest = clientTip,
                masterTipEntriesDigest = master.catalogueTipEntriesDigest(),
                clientTipEntriesDigest = client.catalogueTipEntriesDigest(),
            )
            if (enroll) {
                val (store, created) = LocalPhysicalDiscoveryIndexStore.createInitial(
                    files = files,
                    rootPin = pin,
                    scope = coordinates.scope,
                    installationId = coordinates.installationId,
                    installationGenesisDigest = original.receipt.genesis,
                    authority = authority,
                    foundingActorId = coordinates.firstActorId,
                    masterCatalogue = master.binding,
                    clientCatalogue = client.binding,
                    watermark = watermark,
                    expectedOwnerToken = original,
                    liveOwnerCheck = { original.isCurrent() },
                    archiveStore = archiveStore,
                )
                if (store == null || created !is LocalPhysicalDiscoveryPersistResult.Persisted) {
                    val reason = (created as? LocalPhysicalDiscoveryPersistResult.Refused)?.reason
                        ?: LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE
                    return closeUnreturnedSlotFiles(files, LocalPhysicalDiscoveryIndexLoad.Unmatched(reason))
                }
                return store to LocalPhysicalDiscoveryIndexLoad.Loaded(created.root)
            }
            val (store, loaded) = LocalPhysicalDiscoveryIndexStore.openExisting(
                files = files,
                rootPin = pin,
                expectedScope = coordinates.scope,
                expectedInstallationId = coordinates.installationId,
                expectedGenesisDigest = original.receipt.genesis,
                expectedAuthority = authority,
                expectedFoundingActorId = coordinates.firstActorId,
                expectedMaster = master.binding,
                expectedClient = client.binding,
                currentWatermark = watermark,
                expectedOwnerToken = original,
                liveOwnerCheck = { original.isCurrent() },
                archiveStore = archiveStore,
            )
            if (store == null) return closeUnreturnedSlotFiles(files, loaded)
            store to loaded
        } catch (t: Throwable) {
            try { files.close() } catch (_: Throwable) {}
            throw t
        }
    }

    /**
     * Phase-1 O(1) preflight open for held-opt-in authoritative archive reopen: opens and locks
     * the pinned A/B root + Tier-2 archive + monotonic parity pin BEFORE opening closed catalogue
     * generations. Authority stays strictly withheld (`pendingWatermarkVerification = true`) until
     * BOTH live settled ancestry AND exact master+client catalogue watermarks confirm.
     */
    fun preflightOpenForAuthoritativeReopen(
        custody: DesktopMasterClientJournalCustody,
        original: AndroidOriginalLocalClient,
        dataKeyName: String,
        pinBaseName: String,
        containerName: String,
        masterBinding: LocalPhysicalCatalogueBinding,
        clientBinding: LocalPhysicalCatalogueBinding,
    ): Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryIndexLoad> {
        val cipher = DesktopMasterPhysicalSpoolCipher(custody, dataKeyName)
        val openedFiles = DesktopPhysicalDiscoverySlotFiles.openOrCreateWithOutcome(
            custody = custody,
            containerName = containerName,
            master = masterBinding,
            client = clientBinding,
            cipher = cipher,
            create = false,
        )
        val files = openedFiles.files ?: return null to if (openedFiles.cleanupUncertain) {
            LocalPhysicalDiscoveryIndexLoad.Unmatched.uncertainClose(
                LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        } else {
            LocalPhysicalDiscoveryIndexLoad.Missing(LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX)
        }
        return try {
            val archiveFiles = DesktopPhysicalDiscoveryArchiveFiles.openOrCreate(
                custody = custody,
                slotFiles = files,
                create = false,
            )
            if (archiveFiles == null) {
                return closeUnreturnedSlotFiles(
                    files, LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE))
            }
            val pin = DesktopPhysicalDiscoveryRootPin(custody, pinBaseName, dataKeyName)
            val archiveStore = LocalPhysicalDiscoveryArchiveStore(archiveFiles, pin.pinNamespaceDigest)
            val coordinates = original.material.coordinates
            val authority = AuthorityIdentity(coordinates.assignmentId, coordinates.deviceId, original.receipt.core.authorityEpoch)
            val (store, loaded) = LocalPhysicalDiscoveryIndexStore.openExisting(
                files = files,
                rootPin = pin,
                expectedScope = coordinates.scope,
                expectedInstallationId = coordinates.installationId,
                expectedGenesisDigest = original.receipt.genesis,
                expectedAuthority = authority,
                expectedFoundingActorId = coordinates.firstActorId,
                expectedMaster = masterBinding,
                expectedClient = clientBinding,
                currentWatermark = null,
                expectedOwnerToken = original,
                liveOwnerCheck = { original.isCurrent() },
                archiveStore = archiveStore,
            )
            if (store == null) return closeUnreturnedSlotFiles(files, loaded)
            store to loaded
        } catch (t: Throwable) {
            try { files.close() } catch (_: Throwable) {}
            throw t
        }
    }

    private fun closeUnreturnedSlotFiles(
        files: DesktopPhysicalDiscoverySlotFiles,
        ordinary: LocalPhysicalDiscoveryIndexLoad,
    ): Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryIndexLoad> {
        val closed = try { files.close() } catch (_: Exception) { LocalPhysicalSpoolClose.HELD }
        return if (closed == LocalPhysicalSpoolClose.CLOSED) null to ordinary
        else null to LocalPhysicalDiscoveryIndexLoad.Unmatched.uncertainClose(
            LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
    }
}

/**
 * Directory-anchored POSIX file operations for discovery archive files. Uses
 * [SecureDirectoryStream] when supplied by the JVM (Linux) and uses a kernel-anchored
 * `O_DIRECTORY | O_NOFOLLOW` descriptor via [JvmPosixDirectoryAnchor] (`openat`, `fstat`,
 * `fstatat(AT_SYMLINK_NOFOLLOW)`, `unlinkat`, `fsync`) on macOS (`macPosixPhysicalProfile`).
 */
internal object DesktopPosixDiscoveryDirOps {
    fun forcePrivateFile(
        directory: Path,
        filename: String,
        ownerIdentity: String,
        expectedFileIdentity: String,
        expectedBytes: IntRange,
        anchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null,
    ) {
        val relative = directory.fileSystem.getPath(filename)
        val safeName = jvmSpoolSingleFilename(relative)
        if (anchorFactory != null || macPosixPhysicalProfile(directory)) {
            val dirStat = jvmSpoolStat(directory)
            jvmSpoolRequirePrivateDirectory(dirStat)
            val anchor = anchorFactory?.invoke(directory)
                ?: openMacPosixDirectoryAnchor(directory)
                ?: error("physical.discovery.secure_dir")
            anchor.use { held ->
                requireAnchoredDirectoryMatches(held, dirStat)
                held.openChildFile(safeName, read = false, write = true, createExclusive = false).use { file ->
                    val openStamp = file.fstatFile()
                    check(openStamp.size in expectedBytes.first.toLong()..expectedBytes.last.toLong())
                    val target = directory.resolve(safeName)
                    val pathStat = requireMatchingPrivatePath(target, ownerIdentity, expectedFileIdentity)
                    requireAnchoredFileMatches(openStamp, pathStat)
                    val childStamp = held.fstatChild(safeName) ?: error("physical.discovery.file_identity")
                    requireAnchoredFileMatches(childStamp, pathStat)
                    file.fsyncFile()
                    val afterOpen = file.fstatFile()
                    requireAnchoredFileMatches(afterOpen, requireMatchingPrivatePath(target, ownerIdentity, expectedFileIdentity))
                }
                held.fsyncDirectory()
                requireAnchoredDirectoryMatches(held, dirStat)
            }
            return
        }
        Files.newDirectoryStream(directory).use { stream ->
            val secure = stream as? SecureDirectoryStream<Path> ?: error("physical.discovery.secure_dir")
            val owned = secure.newByteChannel(relative, setOf<OpenOption>(StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
            owned.use { channel ->
                check(channel is FileChannel && channel.size() in expectedBytes.first.toLong()..expectedBytes.last.toLong())
                channel.force(false)
            }
        }
        requireMatchingPrivatePath(directory.resolve(safeName), ownerIdentity, expectedFileIdentity)
        FileChannel.open(directory, setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)).use { it.force(true) }
    }

    fun readPrivateFile(
        directory: Path,
        filename: String,
        ownerIdentity: String,
        expectedFileIdentity: String,
        expectedBytes: IntRange,
        anchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null,
    ): ByteArray? {
        val relative = directory.fileSystem.getPath(filename)
        val safeName = jvmSpoolSingleFilename(relative)
        val target = directory.resolve(safeName)
        if (anchorFactory != null || macPosixPhysicalProfile(directory)) {
            val dirStat = jvmSpoolStat(directory)
            jvmSpoolRequirePrivateDirectory(dirStat)
            val anchor = anchorFactory?.invoke(directory)
                ?: openMacPosixDirectoryAnchor(directory)
                ?: error("physical.discovery.secure_dir")
            return anchor.use { held ->
                requireAnchoredDirectoryMatches(held, dirStat)
                held.openChildFile(safeName, read = true, write = false, createExclusive = false).use { file ->
                    val openStamp = file.fstatFile()
                    if (openStamp.size !in expectedBytes.first.toLong()..expectedBytes.last.toLong()) return@use null
                    val beforePath = requireMatchingPrivatePath(target, ownerIdentity, expectedFileIdentity)
                    requireAnchoredFileMatches(openStamp, beforePath)
                    val out = ByteArray(openStamp.size.toInt())
                    var transferred = false
                    try {
                        var offset = 0
                        while (offset < out.size) {
                            val read = file.preadAt(out, offset, out.size - offset, offset.toLong())
                            if (read <= 0) return@use null
                            offset += read
                        }
                        val afterPath = requireMatchingPrivatePath(target, ownerIdentity, expectedFileIdentity)
                        val afterOpen = file.fstatFile()
                        if (afterOpen.size != openStamp.size) return@use null
                        requireAnchoredFileMatches(afterOpen, afterPath)
                        val afterChild = held.fstatChild(safeName) ?: return@use null
                        requireAnchoredFileMatches(afterChild, afterPath)
                        requireAnchoredDirectoryMatches(held, dirStat)
                        transferred = true
                        out
                    } finally {
                        if (!transferred) out.fill(0)
                    }
                }
            }
        }
        return Files.newDirectoryStream(directory).use { stream ->
            val secure = stream as? SecureDirectoryStream<Path> ?: error("physical.discovery.secure_dir")
            val ch = secure.newByteChannel(
                relative,
                setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS),
            ) as? FileChannel ?: error("physical.discovery.file_channel")
            ch.use { channel ->
                val size = channel.size()
                if (size !in expectedBytes.first.toLong()..expectedBytes.last.toLong()) return@use null
                val out = ByteArray(size.toInt())
                var transferred = false
                try {
                    val buf = ByteBuffer.wrap(out)
                    var offset = 0L
                    while (buf.hasRemaining()) {
                        val read = channel.read(buf, offset)
                        if (read <= 0) return@use null
                        offset += read
                    }
                    if (channel.size() != size) return@use null
                    requireMatchingPrivatePath(target, ownerIdentity, expectedFileIdentity)
                    transferred = true
                    out
                } finally {
                    if (!transferred) out.fill(0)
                }
            }
        }
    }

    fun createPrivateFile(
        directory: Path,
        filename: String,
        ownerIdentity: String,
        bytes: ByteArray,
        anchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null,
    ) {
        val relative = directory.fileSystem.getPath(filename)
        val safeName = jvmSpoolSingleFilename(relative)
        val target = directory.resolve(safeName)
        if (anchorFactory != null || macPosixPhysicalProfile(directory)) {
            val dirStat = jvmSpoolStat(directory)
            jvmSpoolRequirePrivateDirectory(dirStat)
            val anchor = anchorFactory?.invoke(directory)
                ?: openMacPosixDirectoryAnchor(directory)
                ?: error("physical.discovery.secure_dir")
            anchor.use { held ->
                requireAnchoredDirectoryMatches(held, dirStat)
                held.openChildFile(safeName, read = true, write = true, createExclusive = true).use { file ->
                    var offset = 0
                    while (offset < bytes.size) {
                        val written = file.pwriteAt(bytes, offset, bytes.size - offset, offset.toLong())
                        check(written > 0)
                        offset += written
                    }
                    file.fsyncFile()
                    val openStamp = file.fstatFile()
                    val pathStat = requirePrivatePath(target, ownerIdentity)
                    check(openStamp.size == bytes.size.toLong())
                    requireAnchoredFileMatches(openStamp, pathStat)
                    val childStamp = held.fstatChild(safeName) ?: error("physical.discovery.file_identity")
                    requireAnchoredFileMatches(childStamp, pathStat)
                }
                held.fsyncDirectory()
                requireAnchoredDirectoryMatches(held, dirStat)
            }
            return
        }
        Files.newDirectoryStream(directory).use { stream ->
            val secure = stream as? SecureDirectoryStream<Path> ?: error("physical.discovery.secure_dir")
            val options = setOf<OpenOption>(
                StandardOpenOption.READ,
                StandardOpenOption.WRITE,
                StandardOpenOption.CREATE_NEW,
                LinkOption.NOFOLLOW_LINKS,
            )
            val ch = secure.newByteChannel(
                relative,
                options,
                PosixFilePermissions.asFileAttribute(DesktopPhysicalDiscoverySlotFiles.FILE_PERMS),
            ) as? FileChannel ?: error("physical.discovery.file_channel")
            ch.use { channel ->
                val buf = ByteBuffer.wrap(bytes)
                var offset = 0L
                while (buf.hasRemaining()) {
                    val written = channel.write(buf, offset)
                    check(written > 0)
                    offset += written
                }
                channel.force(true)
            }
        }
        requirePrivatePath(target, ownerIdentity)
        FileChannel.open(directory, setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)).use { it.force(true) }
    }

    fun deletePrivateFile(
        directory: Path,
        filename: String,
        ownerIdentity: String,
        anchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null,
    ) {
        val relative = directory.fileSystem.getPath(filename)
        val safeName = jvmSpoolSingleFilename(relative)
        if (anchorFactory != null || macPosixPhysicalProfile(directory)) {
            val dirStat = jvmSpoolStat(directory)
            jvmSpoolRequirePrivateDirectory(dirStat)
            val anchor = anchorFactory?.invoke(directory)
                ?: openMacPosixDirectoryAnchor(directory)
                ?: error("physical.discovery.secure_dir")
            anchor.use { held ->
                val dirStamp = requireAnchoredDirectoryMatches(held, dirStat)
                val child = held.fstatChild(safeName) ?: throw NoSuchFileException(safeName)
                check(child.isRegularFile && !child.isSymbolicLink && child.permissionBits == 0x180 &&
                    child.uid == dirStamp.uid && child.links == 1)
                val attrs = Files.readAttributes(directory.resolve(safeName), PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                check(attrs.owner().name == ownerIdentity)
                if (!held.unlinkChildFile(safeName)) throw NoSuchFileException(safeName)
                held.fsyncDirectory()
                requireAnchoredDirectoryMatches(held, dirStat)
            }
            return
        }
        Files.newDirectoryStream(directory).use { stream ->
            val secure = stream as? SecureDirectoryStream<Path> ?: error("physical.discovery.secure_dir")
            secure.deleteFile(relative)
        }
        FileChannel.open(directory, setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)).use { it.force(true) }
    }

    private fun requirePrivatePath(target: Path, ownerIdentity: String): JvmSpoolStat {
        val attrs = Files.readAttributes(target, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        check(attrs.isRegularFile && !attrs.isSymbolicLink &&
            attrs.permissions() == DesktopPhysicalDiscoverySlotFiles.FILE_PERMS &&
            attrs.owner().name == ownerIdentity)
        val stat = jvmSpoolStat(target)
        check(stat.regularFile && !stat.symbolicLink && (stat.mode and 0xfffL) == 0x180L &&
            stat.nlink == 1L && "${attrs.fileKey().javaClass.name}:${attrs.fileKey()}" == stat.identity)
        return stat
    }

    private fun requireMatchingPrivatePath(target: Path, ownerIdentity: String, expectedFileIdentity: String): JvmSpoolStat {
        val attrs = Files.readAttributes(target, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        check(attrs.isRegularFile && !attrs.isSymbolicLink &&
            attrs.permissions() == DesktopPhysicalDiscoverySlotFiles.FILE_PERMS &&
            attrs.owner().name == ownerIdentity &&
            attrs.fileKey().toString() == expectedFileIdentity)
        val stat = jvmSpoolStat(target)
        check(stat.regularFile && !stat.symbolicLink && (stat.mode and 0xfffL) == 0x180L &&
            stat.nlink == 1L && "${attrs.fileKey().javaClass.name}:${attrs.fileKey()}" == stat.identity)
        return stat
    }
}
