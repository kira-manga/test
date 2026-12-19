package com.ukkera.pos.sales.store

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.security.MacPhysicalDirectoryHandle
import com.ukkera.pos.security.MacPhysicalFileHandle
import com.ukkera.pos.security.MacPosixEntryStamp
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.channels.SeekableByteChannel
import java.nio.file.DirectoryStream
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.SecureDirectoryStream
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFileAttributes
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.Provider
import java.security.Security
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Existing installer-owned opaque-form key and explicit registered JCA provider. No raw key
 * bytes are accepted/exported/generated. Null key.format is required, but generic JCA does not
 * establish key size, hardware non-exportability, current alias enrollment or service custody.
 * Those remain deployment gates; replacing a native key/service requires retiring its handles.
 */
public class JvmPhysicalSpoolKey(
    public val keyId: DomainId,
    internal val key: SecretKey,
    internal val provider: Provider,
) {
    override fun toString(): String = "JvmPhysicalSpoolKeyV1([REDACTED])"
}

/**
 * Real POSIX fixed-file native prerequisite, NOT an accepting v2 financial-capacity adapter.
 * Requires the default local filesystem, secure directory streams, private no-follow paths,
 * exclusive file locking, full encrypted writes and file/directory force. Unsupported platforms
 * fail HELD. Full writes are deliberately NOT described as posix_fallocate/CoW/Room/WAL proof.
 */
public object JvmPreallocatedPhysicalSpool {
    public fun createNew(directory: Path, binding: LocalPhysicalSpoolBinding,
        key: JvmPhysicalSpoolKey): LocalPhysicalSpoolOpen = acquire(directory, binding, key, null)

    public fun openExisting(directory: Path, expected: LocalPhysicalSpoolReceipt,
        key: JvmPhysicalSpoolKey): LocalPhysicalSpoolOpen = acquire(directory, expected.binding, key, expected)

    private fun acquire(directory: Path, binding: LocalPhysicalSpoolBinding, key: JvmPhysicalSpoolKey,
        expected: LocalPhysicalSpoolReceipt?): LocalPhysicalSpoolOpen {
        val spec = PhysicalNativeFileSpecV1(binding.installationId, binding.keyId,
            listOf("physical-spool-v1", binding.installationId.value, binding.spoolId.value, binding.allocationId.value),
            PhysicalNativeLayoutV1.LEGACY)
        return legacySpoolFromNative(jvmAcquirePhysicalNative(directory, spec, key.keyId, { JvmPhysicalSpoolCipher(key) },
            expected?.nativeIdentity, expected == null), binding, expected)
    }
}

/**
 * Concrete POSIX/JCA full-write manager, not a fallocate/CoW/Windows/Apple qualification. The
 * installer must provision the private fixed anchor/catalogue/128-slot directory tree below
 * storageRoot and retain the actual opaque key/provider. No directory, key, repair or fallback
 * creation is performed here. Same-device roles use distinct native namespaces.
 */
public object JvmPreallocatedPhysicalJournal {
    public fun createCatalogue(storageRoot: Path, owner: LocalPhysicalCatalogueBinding,
        key: JvmPhysicalSpoolKey): LocalPhysicalCatalogueOpen = createPhysicalCatalogue(owner, files(storageRoot, key))

    public fun openCatalogue(storageRoot: Path, owner: LocalPhysicalCatalogueBinding,
        key: JvmPhysicalSpoolKey): LocalPhysicalCatalogueOpen = openPhysicalCatalogue(owner, files(storageRoot, key))

    private fun files(root: Path, key: JvmPhysicalSpoolKey): PhysicalJournalNativeFilesV1 =
        files(root, key.keyId) { JvmPhysicalSpoolCipher(key) }

    /** Same POSIX full-write manager over a module-supplied cipher of an existing service-custody key. */
    internal fun createCatalogue(
        storageRoot: Path,
        owner: LocalPhysicalCatalogueBinding,
        cipher: () -> PhysicalSpoolCipher,
        maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    ): LocalPhysicalCatalogueOpen =
        createPhysicalCatalogue(
            owner, filesForSpec(storageRoot, owner.keyId, allowSelectedCensus = maxGenerations > LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS) { cipher() },
            maxGenerations,
        )

    internal fun openCatalogue(
        storageRoot: Path,
        owner: LocalPhysicalCatalogueBinding,
        cipher: () -> PhysicalSpoolCipher,
        maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    ): LocalPhysicalCatalogueOpen =
        openPhysicalCatalogue(
            owner, filesForSpec(storageRoot, owner.keyId, allowSelectedCensus = maxGenerations > LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS) { cipher() },
            maxGenerations,
        )

    internal fun openCatalogueWithSealedGenerations(
        storageRoot: Path,
        owner: LocalPhysicalCatalogueBinding,
        cipher: () -> PhysicalSpoolCipher,
        sealedClosedGenerations: Map<Int, PayloadDigest>,
        maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
        pinnedTip: Int? = null,
    ): LocalPhysicalCatalogueOpen =
        openPhysicalCatalogueWithSealedGenerations(
            owner,
            filesForSpec(storageRoot, owner.keyId, allowSelectedCensus = true) { cipher() }.also {
                if (pinnedTip != null) it.useSelectedFileCensus()
            },
            sealedClosedGenerations,
            maxGenerations,
            pinnedTip,
        )

    /** Additive concrete one-role namespace; callers cannot supply native currentness/force predicates. */
    internal fun createDistributedCatalogue(root: Path, owner: LocalPhysicalCatalogueBinding,
        namespace: DistributedDesktopPhysicalNamespace): LocalPhysicalCatalogueOpen =
        createPhysicalCatalogue(owner, distributedFiles(root, owner.keyId, namespace))

    internal fun openDistributedCatalogue(root: Path, owner: LocalPhysicalCatalogueBinding,
        namespace: DistributedDesktopPhysicalNamespace): LocalPhysicalCatalogueOpen =
        openPhysicalCatalogue(owner, distributedFiles(root, owner.keyId, namespace))

    private fun distributedFiles(root: Path, keyId: DomainId,
        namespace: DistributedDesktopPhysicalNamespace): PhysicalJournalNativeFilesV1 =
        filesForSpec(root, keyId) { spec -> namespace.cipherFor(spec) }

    private fun files(root: Path, keyId: DomainId, cipher: () -> PhysicalSpoolCipher): PhysicalJournalNativeFilesV1 =
        filesForSpec(root, keyId) { cipher() }

    private fun filesForSpec(root: Path, keyId: DomainId, allowSelectedCensus: Boolean = false,
        cipher: (PhysicalNativeFileSpecV1) -> PhysicalSpoolCipher): PhysicalJournalNativeFilesV1 = object : PhysicalJournalNativeFilesV1 {
        private val fullCensus = AtomicBoolean(true)

        override fun useSelectedFileCensus() {
            if (allowSelectedCensus && !windowsPhysicalProfile(root)) fullCensus.set(false)
        }

        override fun requireFullFileCensus() { fullCensus.set(true) }

        override fun open(spec: PhysicalNativeFileSpecV1, native: LocalPhysicalSpoolNativeIdentity?,
            create: Boolean): PhysicalNativeOpenV1 {
            var directory = root
            for (segment in spec.segments) directory = directory.resolve(segment)
            return if (windowsPhysicalProfile(root)) windowsAcquirePhysicalNative(directory, spec, keyId, { cipher(spec) }, native, create)
            else jvmAcquirePhysicalNative(directory, spec, keyId, { cipher(spec) }, native, create, fullCensus::get)
        }

        override fun list(spec: PhysicalNativeFileSpecV1, expectedDirectoryIdentity: String): List<String>? {
            var directory = root
            for (segment in spec.segments) directory = directory.resolve(segment)
            return if (windowsPhysicalProfile(root)) windowsListPhysicalNative(directory, expectedDirectoryIdentity, spec.maxGenerations)
            else jvmListPhysicalNative(directory, expectedDirectoryIdentity, spec.maxGenerations)
        }
    }
}

private fun jvmAcquirePhysicalNative(directory: Path, spec: PhysicalNativeFileSpecV1,
    keyId: DomainId, cipherFactory: () -> PhysicalSpoolCipher, expected: LocalPhysicalSpoolNativeIdentity?,
    create: Boolean, requireFullCensus: () -> Boolean = { true },
    macAnchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null): PhysicalNativeOpenV1 =
    jvmAcquirePhysicalNativeInternal(directory, spec, keyId, cipherFactory, expected, create, requireFullCensus, macAnchorFactory)

internal fun jvmAcquirePhysicalNativeInternal(directory: Path, spec: PhysicalNativeFileSpecV1,
    keyId: DomainId, cipherFactory: () -> PhysicalSpoolCipher, expected: LocalPhysicalSpoolNativeIdentity?,
    create: Boolean, requireFullCensus: () -> Boolean = { true },
    macAnchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null): PhysicalNativeOpenV1 {
    var directoryHandle: JvmSpoolDirectoryHandle? = null
    var fileIo: JvmSpoolFileIo? = null
    var processOwner: JvmPhysicalSpoolProcessOwner? = null
    var nativeFile: JvmPhysicalSpoolFile? = null
    var transferred = false
    var result: PhysicalNativeOpenV1 = PhysicalNativeOpenV1.Held
    try {
        check(!Thread.currentThread().isInterrupted && keyId == spec.keyId)
        if (expected != null) check(expected.profile == LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1)
        val cipher = cipherFactory()
        check(directory.isAbsolute && directory.normalize() == directory && directory.fileSystem === FileSystems.getDefault())
        val beforeDirectory = jvmSpoolDirectory(directory)
        val beforeDirectoryStat = jvmSpoolStat(directory)
        jvmSpoolRequirePrivateDirectory(beforeDirectoryStat)
        val directoryUid = beforeDirectoryStat.uid
        jvmSpoolAncestors(directory, directoryUid)
        val namespace = if (spec.layout == PhysicalNativeLayoutV1.LEGACY) null else JvmPhysicalJournalNamespace.capture(directory)
        val openedHandle = openJvmSpoolDirectory(directory, macAnchorFactory)
        directoryHandle = openedHandle
        val beforeDirectoryIdentity = jvmSpoolFileIdentity(beforeDirectory)
        openedHandle.requireOpenDirectory(directory, beforeDirectoryIdentity, beforeDirectoryStat)
        // POSIX may release this process's locks when ANY descriptor for that inode closes.
        // Refuse a second local owner BEFORE it can open/close the already locked file. Generation
        // files intentionally share one installed leaf, so include the canonical filename.
        val owner = JvmPhysicalSpoolProcessOwner.acquire(beforeDirectoryIdentity + ":" + spec.filename)
        processOwner = owner
        if (requireFullCensus()) openedHandle.verifyEntries(directory, spec.layout, spec.filename, create, spec.maxGenerations)
        val relative = directory.fileSystem.getPath(spec.filename)
        val beforeFile = if (create) null else openedHandle.requireNamedChildFile(directory, relative, directoryUid)
        val openedIo = openedHandle.openLockedIo(directory, relative, create) { io ->
            fileIo = io
        }
        fileIo = openedIo
        val afterOpenDir = jvmSpoolStat(directory)
        jvmSpoolRequirePrivateDirectory(afterOpenDir)
        check(afterOpenDir.identity == beforeDirectoryIdentity)
        openedHandle.requireOpenDirectory(directory, beforeDirectoryIdentity, afterOpenDir)
        val capturedFile = openedHandle.requireNamedChildFile(directory, relative, directoryUid)
        val capturedPathStat = jvmSpoolStat(directory.resolve(relative))
        check(capturedPathStat.identity == capturedFile.identity && capturedPathStat.owner == beforeDirectoryStat.owner &&
            capturedPathStat.regularFile && !capturedPathStat.symbolicLink &&
            (capturedPathStat.mode and 0xfffL) == 0x180L && capturedPathStat.nlink == 1L)
        openedIo.requireOpenFileMatches(capturedPathStat)
        if (beforeFile != null) check(beforeFile.identity == capturedFile.identity)
        check(capturedFile.owner == beforeDirectoryStat.owner)
        val native = LocalPhysicalSpoolNativeIdentity(LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
            namespace?.identity ?: beforeDirectoryIdentity, capturedFile.identity,
            beforeDirectoryStat.owner, cipher.identity)
        val owned = JvmPhysicalSpoolFile(directory, openedHandle, openedIo,
            owner, native, initializing = create, layout = spec.layout, namespace = namespace,
            filename = spec.filename, maxGenerations = spec.maxGenerations, requireFullCensus = requireFullCensus)
        nativeFile = owned
        if (expected != null) check(expected == native)
        result = PhysicalNativeOpenV1.Opened(PhysicalNativeOwnedFileV1(native, owned, cipher))
        // There is no coroutine/dispatch boundary inside this blocking ownership transfer.
        transferred = result is PhysicalNativeOpenV1.Opened
    } catch (_: JvmPhysicalSpoolBusy) {
        result = PhysicalNativeOpenV1.Busy
    } catch (failure: Exception) {
        com.ukkera.pos.database.reportLocalMasterRpcReadFailure(
            com.ukkera.pos.database.LocalMasterRpcReadStage.PHYSICAL_NATIVE_FILE_OPEN, failure)
        result = PhysicalNativeOpenV1.Held
    } finally {
        if (!transferred) {
            val owned = nativeFile
            val complete = if (owned != null) owned.close() == LocalPhysicalSpoolClose.CLOSED
            else {
                var cleaned = fileIo?.closeIo() ?: true
                cleaned = jvmSpoolCleanup { directoryHandle?.close() } && cleaned
                if (cleaned) cleaned = processOwner?.release() ?: true
                cleaned
            }
            if (!complete) result = PhysicalNativeOpenV1.Uncertain
            // Failed preflight bytes and unknown directory entries are intentionally retained.
        }
    }
    return result
}

private const val JVM_PHYSICAL_SPOOL_FILE: String = "allocation.native-v1.enc"
internal class JvmPhysicalSpoolBusy : Exception()

/** A non-evicting in-process ownership guard, NEVER a physical-capacity or lifetime authority. */
internal class JvmPhysicalSpoolProcessOwner private constructor(private val directoryIdentity: String) {
    fun requireCurrent() { check(owners[directoryIdentity] === this) }
    fun release(): Boolean = owners.remove(directoryIdentity, this)

    companion object {
        private val owners = ConcurrentHashMap<String, JvmPhysicalSpoolProcessOwner>()
        fun acquire(directoryIdentity: String): JvmPhysicalSpoolProcessOwner {
            val owner = JvmPhysicalSpoolProcessOwner(directoryIdentity)
            if (owners.putIfAbsent(directoryIdentity, owner) != null) throw JvmPhysicalSpoolBusy()
            return owner
        }
    }
}

private class JvmPhysicalSpoolFile(
    private val directory: Path,
    private val directoryHandle: JvmSpoolDirectoryHandle,
    private val fileIo: JvmSpoolFileIo,
    private val processOwner: JvmPhysicalSpoolProcessOwner,
    private val native: LocalPhysicalSpoolNativeIdentity,
    private var initializing: Boolean,
    private val layout: PhysicalNativeLayoutV1,
    private val namespace: JvmPhysicalJournalNamespace?,
    private val filename: String,
    private val maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    private val requireFullCensus: () -> Boolean = { true },
) : PhysicalSpoolFile {
    private val mutex = ReentrantLock()
    private val closed = AtomicBoolean(false)
    private val retired = AtomicBoolean(false)
    private val processId = ProcessHandle.current().pid()
    private val relative = directory.fileSystem.getPath(filename)
    private var cleanupResult: LocalPhysicalSpoolClose? = null
    private val leaseDenials = ConcurrentHashMap<PhysicalSpoolLease, () -> Unit>()

    override fun <T> access(block: () -> T): PhysicalSpoolAccess<T> {
        if (closed.get() || retired.get()) return PhysicalSpoolAccess.Held
        if (!mutex.tryLock()) return PhysicalSpoolAccess.Busy
        // Full namespace/identity custody is proven at the outermost access boundaries and around
        // every force. Nested accesses and the IO chunks inside one access keep the in-process
        // owner/lock/descriptor checks; their IO goes through the already proven locked descriptor.
        val outermost = mutex.holdCount == 1
        return try {
            if (outermost) current() else held()
            val value = block()
            if (outermost) current() else held()
            PhysicalSpoolAccess.Value(value)
        } catch (failure: Exception) {
            com.ukkera.pos.database.reportLocalMasterRpcReadFailure(
                com.ukkera.pos.database.LocalMasterRpcReadStage.PHYSICAL_NATIVE_FILE_ACCESS, failure)
            retired.set(true)
            denyLeases()
            PhysicalSpoolAccess.Held
        } finally { mutex.unlock() }
    }

    override fun initialize(bytes: ByteArray) {
        current()
        check(initializing && fileIo.size() == 0L && bytes.size == layout.bytes)
        // Write EVERY byte (including randomized encrypted vacancy/padding), never seek-to-end,
        // sparse sizing, truncate, free-space estimation or a native-allocation assertion.
        fileIo.writeAll(bytes, 0L) { pos ->
            if (pos > 0L) current()
        }
        initializing = false
        force()
        fileIo.forceDirectory()
    }

    override fun read(offset: Int, size: Int): ByteArray {
        layout.range(offset, size)
        return readRange(offset, size)
    }

    override fun readCatalogueEntries(firstSlot: Int, count: Int): ByteArray {
        val offset = layout.catalogueEntryOffset(firstSlot, count)
        return readRange(offset, count * LocalPhysicalJournalFormatV1.CELL_BYTES)
    }

    override fun readJournalCapacity(region: PhysicalJournalCapacityRegion): ByteArray {
        check(layout == PhysicalNativeLayoutV1.JOURNAL)
        return readRange(region.first.offset, region.byteLength)
    }

    private fun readRange(offset: Int, size: Int): ByteArray {
        io()
        check(!initializing)
        val bytes = ByteArray(size)
        var transferred = false
        try {
            fileIo.readAll(bytes, offset.toLong()) { held() }
            io()
            transferred = true
            return bytes
        } finally { if (!transferred) bytes.fill(0) }
    }

    override fun overwrite(offset: Int, bytes: ByteArray) {
        layout.range(offset, bytes.size, writable = true)
        io()
        check(!initializing)
        fileIo.writeAll(bytes, offset.toLong()) { held() }
        io()
    }

    override fun force() {
        current()
        check(!initializing)
        // File creation already synced directory in initialize(); fixed-size in-place cell
        // overwrites never alter size/extents or directory entries, so fdatasync/fsync on the
        // file descriptor provides the complete crash-durability barrier.
        fileIo.forceFile()
        current()
    }

    /** IO inside an access already proven by [current] at its outermost boundary needs only [held]. */
    private fun io() = if (mutex.isHeldByCurrentThread) held() else current()

    /** In-process ownership: owner registration, open descriptors and the exclusive whole-file lock. */
    private fun held() {
        processOwner.requireCurrent()
        check(!closed.get() && !retired.get() && !Thread.currentThread().isInterrupted && ProcessHandle.current().pid() == processId)
        fileIo.requireHeld()
    }

    /**
     * Full custody: [held] plus the named namespace, ancestors, file identity, owner, mode, size and leaf
     * census. One realpath of the leaf proves every ancestor prefix canonical; each component is then
     * stat'ed once (no-follow) and owners compare by numeric uid/gid (no passwd/NSS lookups).
     */
    private fun current() {
        held()
        check(directory.toRealPath() == directory)
        val chain = jvmSpoolChain(directory)
        val namedDirectory = chain.first()
        jvmSpoolRequirePrivateDirectory(namedDirectory)
        namespace?.requireCurrent(chain)
        val expectedDirectory = namespace?.directoryIdentity ?: native.directoryIdentity
        check(namedDirectory.identity == expectedDirectory)
        directoryHandle.requireOpenDirectory(directory, expectedDirectory, namedDirectory)
        check(namedDirectory.owner == native.ownerIdentity)
        jvmSpoolRequireAncestors(chain, namedDirectory.uid)
        val namedFile = directoryHandle.requireNamedChildFile(directory, relative, namedDirectory.uid)
        val absoluteFile = jvmSpoolStat(directory.resolve(relative))
        check(namedFile.identity == native.fileIdentity && absoluteFile.identity == native.fileIdentity &&
            absoluteFile.regularFile && !absoluteFile.symbolicLink)
        check(absoluteFile.owner == native.ownerIdentity && absoluteFile.nlink == 1L && (absoluteFile.mode and 0xfffL) == 0x180L)
        fileIo.requireOpenFileMatches(absoluteFile)
        val size = fileIo.size()
        check(namedFile.size == size && absoluteFile.size == size)
        if (initializing) check(size in 0L..layout.bytes.toLong())
        else check(size == layout.bytes.toLong())
        if (requireFullCensus())
            directoryHandle.verifyEntries(directory, layout, filename, create = false, maxGenerations = maxGenerations)
    }

    override fun capture(onRetirement: () -> Unit): PhysicalSpoolLease? {
        var candidate: PhysicalSpoolLease? = null
        var transferred = false
        var failure: Throwable? = null
        try {
            val result = access {
                val lease = object : PhysicalSpoolLease {
                    private val released = AtomicBoolean(false)
                    override fun release() { if (released.compareAndSet(false, true)) leaseDenials.remove(this) }
                }
                // Retain ownership before registration and before access constructs Value.
                // Failure at either later step must release this exact memory registration.
                candidate = lease
                leaseDenials[lease] = onRetirement
                lease
            }
            if (result is PhysicalSpoolAccess.Value) {
                val lease = result.value
                check(lease === candidate)
                transferred = true
                return lease
            }
            return null
        } catch (caught: Throwable) {
            failure = caught
            throw caught
        } finally {
            if (!transferred) cleanupUntransferredPhysicalSpoolCapture(candidate, onRetirement, failure)
        }
    }

    private fun denyLeases() {
        leaseDenials.values.forEach { deny -> try { deny() } catch (_: Exception) { retired.set(true) } }
    }

    override fun canCloseArchivedFile(): Boolean =
        !closed.get() && !retired.get() && !mutex.isLocked && leaseDenials.isEmpty()

    override fun close(): LocalPhysicalSpoolClose {
        closed.set(true) // publication/admission stops before waiting for native IO, not after it
        denyLeases()
        mutex.lock()
        try {
            cleanupResult?.let { return it }
            if (leaseDenials.isNotEmpty()) return LocalPhysicalSpoolClose.HELD
            var complete = fileIo.closeIo()
            complete = jvmSpoolCleanup { directoryHandle.close() } && complete
            // Uncertain close retains the process claim permanently; no eviction/automatic repair.
            if (complete) complete = processOwner.release()
            return (if (complete) LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD).also {
                cleanupResult = it
                if (!complete) retired.set(true)
            }
        } finally { mutex.unlock() }
    }
}

private class JvmPhysicalSpoolCipher(private val material: JvmPhysicalSpoolKey) : PhysicalSpoolCipher {
    override val identity: String
    private val threadCipher: ThreadLocal<Cipher> = ThreadLocal.withInitial {
        Cipher.getInstance("AES/GCM/NoPadding", material.provider)
    }

    init {
        currentKey()
        identity = listOf("jca-aes-gcm-opaque-key-size-unqualified/v1", material.provider.name,
            material.provider.versionStr, material.provider.javaClass.name, material.key.javaClass.name)
            .joinToString("") { "${it.length}:$it" }
        physicalSpoolTextBound(identity, 512)
    }

    private fun currentCipher(): Cipher {
        val cipher = threadCipher.get()
        check(cipher.provider === material.provider && cipher.blockSize == 16)
        return cipher
    }

    private fun currentKey(): SecretKey {
        check(!Thread.currentThread().isInterrupted && Security.getProvider(material.provider.name) === material.provider)
        val key = material.key
        check(key.algorithm == "AES" && key.format == null && !key.isDestroyed)
        // Do NOT call encoded: even inspection must not export provider-owned key material.
        return key
    }

    override fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray {
        val cipher = currentCipher()
        cipher.init(Cipher.ENCRYPT_MODE, currentKey())
        val nonce = cipher.iv ?: error("physical.spool.crypto_profile")
        var encrypted: ByteArray? = null
        try {
            val parameters = cipher.parameters?.getParameterSpec(GCMParameterSpec::class.java)
                ?: error("physical.spool.crypto_profile")
            check(nonce.size == PHYSICAL_SPOOL_NONCE_BYTES && parameters.tLen == PHYSICAL_SPOOL_TAG_BYTES * 8 &&
                parameters.iv.contentEquals(nonce) && cipher.blockSize == 16 && cipher.provider === material.provider)
            cipher.updateAAD(aad)
            val value = cipher.doFinal(plaintext)
            encrypted = value
            check(value.size == plaintext.size + PHYSICAL_SPOOL_TAG_BYTES)
            currentKey()
            return physicalSpoolEnvelope(nonce, value)
        } finally {
            nonce.fill(0)
            encrypted?.fill(0)
        }
    }

    override fun open(envelope: ByteArray, aad: ByteArray): ByteArray = physicalSpoolNonce(envelope).withSpoolBytes { nonce ->
        val cipher = currentCipher()
        cipher.init(Cipher.DECRYPT_MODE, currentKey(), GCMParameterSpec(PHYSICAL_SPOOL_TAG_BYTES * 8, nonce))
        check(cipher.blockSize == 16 && cipher.provider === material.provider)
        cipher.updateAAD(aad)
        val plain = cipher.doFinal(envelope, 16, envelope.size - 16)
        var transferred = false
        try {
            check(plain.size + PHYSICAL_SPOOL_ENVELOPE_BYTES == envelope.size)
            currentKey()
            transferred = true
            plain
        } finally { if (!transferred) plain.fill(0) }
    }
}

/**
 * True only on macOS hosts whose default file system supports POSIX attributes (`unix:` view)
 * while OpenJDK's `Files.newDirectoryStream` does not implement `SecureDirectoryStream`.
 */
internal fun macPosixPhysicalProfile(root: Path): Boolean =
    root.fileSystem === FileSystems.getDefault() &&
        System.getProperty("os.name").orEmpty().let { os ->
            os.startsWith("Mac") || os.startsWith("Darwin")
        } && "unix" in root.fileSystem.supportedFileAttributeViews()

/** Kernel-anchored POSIX file handle opened strictly via `openat(dirfd, ...)` on macOS. */
internal interface JvmPosixFileHandle : AutoCloseable {
    fun fstatFile(): MacPosixEntryStamp
    fun tryLockExclusive(): Boolean
    fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int
    fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int
    fun fsyncFile()
}

/** Kernel-anchored POSIX directory operations for macOS (and unit-testable anchor verification). */
internal interface JvmPosixDirectoryAnchor : AutoCloseable {
    fun fstatDirectory(): MacPosixEntryStamp
    fun fstatChild(filename: String): MacPosixEntryStamp?
    fun openChildFile(filename: String, read: Boolean, write: Boolean, createExclusive: Boolean): JvmPosixFileHandle
    fun listEntries(maxEntries: Int): List<String>
    fun unlinkChildFile(filename: String): Boolean
    fun fsyncDirectory()
}

private class MacNativePosixFileHandle(
    private val handle: MacPhysicalFileHandle,
) : JvmPosixFileHandle {
    override fun fstatFile(): MacPosixEntryStamp = handle.fstatFile()
    override fun tryLockExclusive(): Boolean = handle.tryLockExclusive()
    override fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int =
        handle.preadAt(buffer, offset, length, position)
    override fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int =
        handle.pwriteAt(bytes, offset, length, position)
    override fun fsyncFile() = handle.fsyncFile()
    override fun close() = handle.close()
}

private class MacNativePosixDirectoryAnchor(
    private val handle: MacPhysicalDirectoryHandle,
) : JvmPosixDirectoryAnchor {
    override fun fstatDirectory(): MacPosixEntryStamp = handle.fstatDirectory()
    override fun fstatChild(filename: String): MacPosixEntryStamp? = handle.fstatChild(filename)
    override fun openChildFile(filename: String, read: Boolean, write: Boolean, createExclusive: Boolean): JvmPosixFileHandle =
        MacNativePosixFileHandle(handle.openChildFile(filename, read, write, createExclusive))
    override fun listEntries(maxEntries: Int): List<String> = handle.listEntries(maxEntries)
    override fun unlinkChildFile(filename: String): Boolean = handle.unlinkChildFile(filename)
    override fun fsyncDirectory() = handle.fsyncDirectory()
    override fun close() = handle.close()
}

internal fun openMacPosixDirectoryAnchor(directory: Path): JvmPosixDirectoryAnchor? {
    if (!macPosixPhysicalProfile(directory)) return null
    return MacNativePosixDirectoryAnchor(MacPhysicalDirectoryHandle.open(directory))
}

internal fun jvmSpoolSingleFilename(relative: Path): String {
    check(!relative.isAbsolute && relative.nameCount == 1)
    val name = relative.toString()
    check(name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\u0000' !in name)
    return name
}

internal fun requireAnchoredDirectoryMatches(anchor: JvmPosixDirectoryAnchor, pathStat: JvmSpoolStat): MacPosixEntryStamp {
    val dirStamp = anchor.fstatDirectory()
    check(dirStamp.isDirectory && !dirStamp.isSymbolicLink && dirStamp.permissionBits == 0x1c0)
    check(dirStamp.device == pathStat.dev && dirStamp.inode == pathStat.ino &&
        dirStamp.uid == pathStat.uid && dirStamp.gid == pathStat.gid)
    return dirStamp
}

internal fun requireAnchoredFileMatches(stamp: MacPosixEntryStamp, expectedStat: JvmSpoolStat) {
    check(stamp.isRegularFile && !stamp.isSymbolicLink && stamp.permissionBits == 0x180 && stamp.links == 1)
    check(stamp.device == expectedStat.dev && stamp.inode == expectedStat.ino &&
        stamp.uid == expectedStat.uid && stamp.gid == expectedStat.gid && stamp.size == expectedStat.size)
}

private class JvmSpoolChildObservation(
    val identity: String,
    val size: Long,
    val owner: String,
)

private sealed interface JvmSpoolFileIo {
    fun requireHeld()
    fun size(): Long
    fun requireOpenFileMatches(expectedStat: JvmSpoolStat)
    fun readAll(bytes: ByteArray, position: Long, onChunk: () -> Unit)
    fun writeAll(bytes: ByteArray, position: Long, onChunk: (Long) -> Unit)
    fun forceFile()
    fun forceDirectory()
    fun closeIo(): Boolean

    class Channel(
        private val directoryChannel: FileChannel?,
        private val channel: FileChannel?,
        private val fileLock: FileLock?,
    ) : JvmSpoolFileIo {
        override fun requireHeld() {
            val ch = checkNotNull(channel)
            val dirCh = checkNotNull(directoryChannel)
            val lock = checkNotNull(fileLock)
            check(ch.isOpen && dirCh.isOpen && lock.isValid && !lock.isShared &&
                lock.position() == 0L && lock.size() == Long.MAX_VALUE)
        }

        override fun size(): Long = checkNotNull(channel).size()

        override fun requireOpenFileMatches(expectedStat: JvmSpoolStat) = Unit

        override fun readAll(bytes: ByteArray, position: Long, onChunk: () -> Unit) {
            val ch = checkNotNull(channel)
            val buffer = ByteBuffer.wrap(bytes)
            var offset = position
            while (buffer.hasRemaining()) {
                onChunk()
                val count = ch.read(buffer, offset)
                check(count > 0)
                offset += count
            }
        }

        override fun writeAll(bytes: ByteArray, position: Long, onChunk: (Long) -> Unit) {
            val ch = checkNotNull(channel)
            val buffer = ByteBuffer.wrap(bytes)
            var offset = position
            while (buffer.hasRemaining()) {
                onChunk(offset)
                val count = ch.write(buffer, offset)
                check(count > 0)
                offset += count
            }
            check(offset - position == bytes.size.toLong())
        }

        override fun forceFile() { checkNotNull(channel).force(false) }
        override fun forceDirectory() { checkNotNull(directoryChannel).force(true) }

        override fun closeIo(): Boolean {
            var cleaned = jvmSpoolCleanup { fileLock?.let { if (it.isValid) it.release() } }
            cleaned = jvmSpoolCleanup { channel?.close() } && cleaned
            cleaned = jvmSpoolCleanup { directoryChannel?.close() } && cleaned
            return cleaned
        }
    }

    class MacFd(
        private val fileHandle: JvmPosixFileHandle,
        private val anchor: JvmPosixDirectoryAnchor,
        private val locked: Boolean,
    ) : JvmSpoolFileIo {
        private val closed = AtomicBoolean(false)

        override fun requireHeld() {
            check(!closed.get() && locked)
        }

        override fun size(): Long = fileHandle.fstatFile().size

        override fun requireOpenFileMatches(expectedStat: JvmSpoolStat) {
            requireAnchoredFileMatches(fileHandle.fstatFile(), expectedStat)
        }

        override fun readAll(bytes: ByteArray, position: Long, onChunk: () -> Unit) {
            var offset = 0
            while (offset < bytes.size) {
                onChunk()
                val count = fileHandle.preadAt(bytes, offset, bytes.size - offset, position + offset)
                check(count > 0)
                offset += count
            }
        }

        override fun writeAll(bytes: ByteArray, position: Long, onChunk: (Long) -> Unit) {
            var offset = 0
            while (offset < bytes.size) {
                onChunk(position + offset)
                val count = fileHandle.pwriteAt(bytes, offset, bytes.size - offset, position + offset)
                check(count > 0)
                offset += count
            }
            check(offset == bytes.size)
        }

        override fun forceFile() { fileHandle.fsyncFile() }
        override fun forceDirectory() { anchor.fsyncDirectory() }

        override fun closeIo(): Boolean {
            closed.set(true)
            return jvmSpoolCleanup { fileHandle.close() }
        }
    }
}

private sealed interface JvmSpoolDirectoryHandle : AutoCloseable {
    fun requireOpenDirectory(directory: Path, expectedIdentity: String, expectedStat: JvmSpoolStat)
    fun openLockedIo(directory: Path, relative: Path, create: Boolean, registerPartial: (JvmSpoolFileIo) -> Unit): JvmSpoolFileIo
    fun requireNamedChildFile(directory: Path, relative: Path, expectedOwnerUid: Long): JvmSpoolChildObservation
    fun verifyEntries(directory: Path, layout: PhysicalNativeLayoutV1, filename: String, create: Boolean, maxGenerations: Int)

    class Secure(private val stream: SecureDirectoryStream<Path>) : JvmSpoolDirectoryHandle {
        override fun requireOpenDirectory(directory: Path, expectedIdentity: String, expectedStat: JvmSpoolStat) {
            val heldDirectory = jvmSpoolDirectoryAttributes(stream)
            check(jvmSpoolFileIdentity(heldDirectory) == expectedIdentity)
        }

        override fun openLockedIo(directory: Path, relative: Path, create: Boolean, registerPartial: (JvmSpoolFileIo) -> Unit): JvmSpoolFileIo {
            val openedDirectoryChannel = FileChannel.open(directory,
                setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))
            registerPartial(JvmSpoolFileIo.Channel(openedDirectoryChannel, null, null))
            val options = mutableSetOf<OpenOption>(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
            if (create) options += StandardOpenOption.CREATE_NEW
            val opened = stream.newByteChannel(relative, options,
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
            val channel = opened as? FileChannel ?: run {
                // Ensure a non-FileChannel SeekableByteChannel is still closed via closeIo/finally if needed.
                opened.close()
                error("physical.spool.file_channel")
            }
            registerPartial(JvmSpoolFileIo.Channel(openedDirectoryChannel, channel, null))
            val lock = try { channel.tryLock(0L, Long.MAX_VALUE, false) }
            catch (_: OverlappingFileLockException) { throw JvmPhysicalSpoolBusy() }
                ?: throw JvmPhysicalSpoolBusy()
            return JvmSpoolFileIo.Channel(openedDirectoryChannel, channel, lock).also(registerPartial)
        }

        override fun requireNamedChildFile(directory: Path, relative: Path, expectedOwnerUid: Long): JvmSpoolChildObservation {
            val attrs = jvmSpoolNamedFile(stream, relative)
            val stat = jvmSpoolStat(directory.resolve(relative))
            check(stat.identity == jvmSpoolFileIdentity(attrs) && stat.uid == expectedOwnerUid)
            return JvmSpoolChildObservation(stat.identity, attrs.size(), stat.owner)
        }

        override fun verifyEntries(directory: Path, layout: PhysicalNativeLayoutV1, filename: String, create: Boolean, maxGenerations: Int) {
            jvmSpoolEntries(stream, layout, filename, create, maxGenerations)
        }

        override fun close() { stream.close() }
    }

    class MacAnchored(private val anchor: JvmPosixDirectoryAnchor) : JvmSpoolDirectoryHandle {
        override fun requireOpenDirectory(directory: Path, expectedIdentity: String, expectedStat: JvmSpoolStat) {
            check(expectedStat.identity == expectedIdentity)
            requireAnchoredDirectoryMatches(anchor, expectedStat)
        }

        override fun openLockedIo(directory: Path, relative: Path, create: Boolean, registerPartial: (JvmSpoolFileIo) -> Unit): JvmSpoolFileIo {
            val filename = jvmSpoolSingleFilename(relative)
            check(directory.toRealPath() == directory)
            val beforeDir = jvmSpoolStat(directory)
            jvmSpoolRequirePrivateDirectory(beforeDir)
            requireAnchoredDirectoryMatches(anchor, beforeDir)
            val fileHandle = anchor.openChildFile(filename, read = true, write = true, createExclusive = create)
            registerPartial(JvmSpoolFileIo.MacFd(fileHandle, anchor, locked = false))
            if (!fileHandle.tryLockExclusive()) throw JvmPhysicalSpoolBusy()
            return JvmSpoolFileIo.MacFd(fileHandle, anchor, locked = true).also(registerPartial)
        }

        override fun requireNamedChildFile(directory: Path, relative: Path, expectedOwnerUid: Long): JvmSpoolChildObservation {
            val filename = jvmSpoolSingleFilename(relative)
            val dirStamp = anchor.fstatDirectory()
            check(dirStamp.isDirectory && !dirStamp.isSymbolicLink && dirStamp.permissionBits == 0x1c0 &&
                dirStamp.uid == expectedOwnerUid)
            val child = anchor.fstatChild(filename) ?: error("physical.spool.file_identity")
            val target = directory.resolve(filename)
            val pathChild = jvmSpoolStat(target)
            check(pathChild.regularFile && !pathChild.symbolicLink && (pathChild.mode and 0xfffL) == 0x180L &&
                pathChild.nlink == 1L)
            requireAnchoredFileMatches(child, pathChild)
            return JvmSpoolChildObservation(pathChild.identity, child.size, pathChild.owner)
        }

        override fun verifyEntries(directory: Path, layout: PhysicalNativeLayoutV1, filename: String, create: Boolean, maxGenerations: Int) {
            val target = layout.generationOf(filename, maxGenerations) ?: error("physical.spool.filename")
            check(directory.toRealPath() == directory)
            val before = jvmSpoolStat(directory)
            jvmSpoolRequirePrivateDirectory(before)
            requireAnchoredDirectoryMatches(anchor, before)
            val names = anchor.listEntries(maxGenerations)
            jvmSpoolVerifyEntryNames(names, layout, filename, target, create, maxGenerations)
            check(directory.toRealPath() == directory)
            val after = jvmSpoolStat(directory)
            jvmSpoolRequirePrivateDirectory(after)
            requireAnchoredDirectoryMatches(anchor, after)
            check(after.identity == before.identity)
        }

        override fun close() { anchor.close() }
    }
}

private fun openJvmSpoolDirectory(
    directory: Path,
    macAnchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null,
): JvmSpoolDirectoryHandle {
    if (macAnchorFactory != null) {
        return JvmSpoolDirectoryHandle.MacAnchored(macAnchorFactory(directory))
    }
    if (macPosixPhysicalProfile(directory)) {
        val anchor = openMacPosixDirectoryAnchor(directory) ?: error("physical.spool.secure_directory")
        return JvmSpoolDirectoryHandle.MacAnchored(anchor)
    }
    val openedStream = Files.newDirectoryStream(directory)
    if (openedStream is SecureDirectoryStream<Path>) {
        return JvmSpoolDirectoryHandle.Secure(openedStream)
    }
    try {
        openedStream.close()
    } catch (_: Exception) {
        error("physical.spool.secure_directory")
    }
    error("physical.spool.secure_directory")
}

/** One no-follow stat: identity, device/inode, numeric owner, mode, links and size (no passwd/NSS lookup). */
internal class JvmSpoolStat(val identity: String, val dev: Long, val ino: Long, val uid: Long, val gid: Long, val mode: Long, val nlink: Long,
    val size: Long, val directory: Boolean, val regularFile: Boolean, val symbolicLink: Boolean) {
    /** Byte-identical to [jvmSpoolOwnerIdentity]. */
    val owner: String get() = "uid=$uid;gid=$gid"
}

internal fun jvmSpoolStat(path: Path): JvmSpoolStat {
    val values = Files.readAttributes(path, "unix:fileKey,dev,ino,isDirectory,isRegularFile,isSymbolicLink,size,uid,gid,mode,nlink",
        LinkOption.NOFOLLOW_LINKS)
    fun number(name: String): Long = (values[name] as? Number)?.toLong()?.also { check(it >= 0L) }
        ?: error("physical.spool.posix_identity")
    val dev = (values["dev"] as? Number)?.toLong() ?: error("physical.spool.posix_identity")
    val key = values["fileKey"] ?: error("physical.spool.file_identity")
    return JvmSpoolStat("${key.javaClass.name}:$key", dev, number("ino"), number("uid"), number("gid"), number("mode"), number("nlink"),
        number("size"), values["isDirectory"] == true, values["isRegularFile"] == true, values["isSymbolicLink"] == true)
}

/** The leaf directory first, then every ancestor up to the root; one stat each. */
private fun jvmSpoolChain(directory: Path): List<JvmSpoolStat> {
    val chain = ArrayList<JvmSpoolStat>(12)
    var path: Path? = directory
    while (path != null) {
        check(chain.size < 33)
        chain += jvmSpoolStat(path)
        path = path.parent
    }
    return chain
}

/** Same predicate as [jvmSpoolDirectory]: a real private rwx------ directory. */
internal fun jvmSpoolRequirePrivateDirectory(stat: JvmSpoolStat) {
    check(stat.directory && !stat.symbolicLink && (stat.mode and 0xfffL) == 0x1c0L)
}

/** Same predicate as [jvmSpoolAncestors] over an already captured [jvmSpoolChain]. */
private fun jvmSpoolRequireAncestors(chain: List<JvmSpoolStat>, ownerUid: Long) {
    check(chain.size - 1 <= 32)
    for (index in 1 until chain.size) {
        val ancestor = chain[index]
        check(ancestor.directory && !ancestor.symbolicLink && (ancestor.mode and 0x12L) == 0L)
        check(ancestor.uid == 0L || ancestor.uid == ownerUid)
    }
}

private fun jvmSpoolDirectory(directory: Path): PosixFileAttributes {
    check(directory.toRealPath() == directory)
    val attributes = Files.readAttributes(directory, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    check(attributes.isDirectory && !attributes.isSymbolicLink && attributes.permissions() == PosixFilePermissions.fromString("rwx------"))
    check((jvmSpoolUnixNumber(directory, "mode") and 0xfffL) == 0x1c0L)
    return attributes
}

private fun jvmSpoolDirectoryAttributes(directory: SecureDirectoryStream<Path>): PosixFileAttributes {
    val attributes = directory.getFileAttributeView(PosixFileAttributeView::class.java)?.readAttributes()
        ?: error("physical.spool.directory_identity")
    check(attributes.isDirectory && !attributes.isSymbolicLink && attributes.permissions() == PosixFilePermissions.fromString("rwx------"))
    return attributes
}

private fun jvmSpoolNamedFile(directory: SecureDirectoryStream<Path>, relative: Path): PosixFileAttributes {
    val attributes = directory.getFileAttributeView(relative, PosixFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS)?.readAttributes()
        ?: error("physical.spool.file_identity")
    check(attributes.isRegularFile && !attributes.isSymbolicLink && attributes.permissions() == PosixFilePermissions.fromString("rw-------"))
    return attributes
}

private fun jvmSpoolFileIdentity(attributes: PosixFileAttributes): String {
    val key = attributes.fileKey() ?: error("physical.spool.file_identity")
    return "${key.javaClass.name}:$key"
}

private fun jvmSpoolUnixNumber(path: Path, name: String): Long =
    (Files.getAttribute(path, "unix:$name", LinkOption.NOFOLLOW_LINKS) as? Number)?.toLong()
        ?.also { check(it >= 0L) } ?: error("physical.spool.posix_identity")

private fun jvmSpoolOwnerIdentity(path: Path): String =
    "uid=${jvmSpoolUnixNumber(path, "uid")};gid=${jvmSpoolUnixNumber(path, "gid")}" // actual OS metadata, not user.name

private fun jvmSpoolAncestors(directory: Path, ownerUid: Long) {
    var parent = directory.parent
    var count = 0
    while (parent != null) {
        check(++count <= 32)
        val attributes = Files.readAttributes(parent, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        check(attributes.isDirectory && !attributes.isSymbolicLink)
        check(PosixFilePermission.GROUP_WRITE !in attributes.permissions() && PosixFilePermission.OTHERS_WRITE !in attributes.permissions())
        val uid = jvmSpoolUnixNumber(parent, "uid")
        check(uid == 0L || uid == ownerUid)
        parent = parent.parent
    }
}

private fun jvmSpoolEntries(directory: SecureDirectoryStream<Path>, spec: PhysicalNativeFileSpecV1, create: Boolean) {
    jvmSpoolEntries(directory, spec.layout, spec.filename, create, spec.maxGenerations)
}

/**
 * The leaf contains only canonical files for this closed layout. Generation files are append-only:
 * create may see older generations but never the target or a newer generation; open must see the
 * exact target. Unknown names, duplicates and non-canonical suffixes are held, never ignored.
 */
private fun jvmSpoolEntries(
    directory: SecureDirectoryStream<Path>,
    layout: PhysicalNativeLayoutV1,
    filename: String,
    create: Boolean,
    maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
) {
    val target = layout.generationOf(filename, maxGenerations) ?: error("physical.spool.filename")
    // A DirectoryStream has only one iterator; open a new anchored stream for each bounded scan.
    directory.newDirectoryStream(Path.of("."), LinkOption.NOFOLLOW_LINKS).use { entries ->
        jvmSpoolVerifyEntryNames(entries.asSequence().map { it.fileName.toString() }.asIterable(), layout, filename, target, create, maxGenerations)
    }
}

private fun jvmSpoolVerifyEntryNames(
    entries: Iterable<String>,
    layout: PhysicalNativeLayoutV1,
    filename: String,
    target: Int,
    create: Boolean,
    maxGenerations: Int,
) {
    var count = 0
    var targetSeen = false
    for (name in entries) {
        check(++count <= maxGenerations)
        val generation = layout.generationOf(name, maxGenerations) ?: error("physical.spool.entry")
        if (name == filename) targetSeen = true
        if (create) check(generation < target)
    }
    check(if (create) !targetSeen else targetSeen)
}

/** Bounded no-follow listing of the already installed leaf; every selected file is reauthenticated. */
internal fun jvmListPhysicalNative(
    directory: Path,
    expectedDirectoryIdentity: String,
    maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    macAnchorFactory: ((Path) -> JvmPosixDirectoryAnchor)? = null,
): List<String>? = try {
    check(!Thread.currentThread().isInterrupted && directory.isAbsolute && directory.normalize() == directory &&
        directory.fileSystem === FileSystems.getDefault())
    val before = jvmSpoolDirectory(directory)
    val beforeStat = jvmSpoolStat(directory)
    jvmSpoolRequirePrivateDirectory(beforeStat)
    jvmSpoolAncestors(directory, beforeStat.uid)
    val namespace = JvmPhysicalJournalNamespace.capture(directory)
    check(namespace.identity == expectedDirectoryIdentity)
    val names: List<String> = if (macAnchorFactory != null || macPosixPhysicalProfile(directory)) {
        val anchor = macAnchorFactory?.invoke(directory)
            ?: openMacPosixDirectoryAnchor(directory)
            ?: error("physical.spool.secure_directory")
        anchor.use { held ->
            requireAnchoredDirectoryMatches(held, beforeStat)
            val listed = held.listEntries(maxGenerations)
            val afterStat = jvmSpoolStat(directory)
            jvmSpoolRequirePrivateDirectory(afterStat)
            requireAnchoredDirectoryMatches(held, afterStat)
            check(afterStat.identity == beforeStat.identity)
            listed
        }
    } else {
        val collected = mutableListOf<String>()
        Files.newDirectoryStream(directory).use { opened ->
            val entries = opened as? SecureDirectoryStream<Path> ?: error("physical.spool.secure_directory")
            check(jvmSpoolFileIdentity(jvmSpoolDirectoryAttributes(entries)) == jvmSpoolFileIdentity(before))
            for (entry in entries) {
                check(collected.size < maxGenerations)
                collected += entry.fileName.toString()
            }
        }
        collected
    }
    namespace.requireCurrent()
    check(jvmSpoolFileIdentity(jvmSpoolDirectory(directory)) == jvmSpoolFileIdentity(before))
    names
} catch (_: Exception) { null }

internal inline fun jvmSpoolCleanup(block: () -> Unit): Boolean = try { block(); true } catch (_: Exception) { false }

/** New profile captures exact ancestor identities; the legacy native receipt stays byte-compatible. */
private class JvmPhysicalJournalNamespace private constructor(private val records: List<Record>) {
    val directoryIdentity: String = records.first().identity
    val identity: String = "jvm-journal-namespace/v1:" + records.flatMap { record ->
        listOf(record.path.toString(), record.identity, record.owner, record.mode.toString())
    }.joinToString("") { "${it.length}:$it" }.encodeToByteArray(throwOnInvalidSequence = true).withSpoolBytes { sha256(it).value }

    fun requireCurrent() {
        val leaf = records.first().path
        check(leaf.toRealPath() == leaf)
        requireCurrent(jvmSpoolChain(leaf))
    }

    /**
     * [chain] is [jvmSpoolChain] of the canonical leaf (the caller proved `leaf.toRealPath() == leaf`, so
     * every ancestor prefix is canonical too). Every captured record must match its component exactly.
     */
    fun requireCurrent(chain: List<JvmSpoolStat>) {
        check(chain.size == records.size)
        var path: Path? = records.first().path
        for (index in records.indices) {
            val record = records[index]
            val current = chain[index]
            check(record.path == path)
            check(current.directory && !current.symbolicLink && current.identity == record.identity &&
                current.owner == record.owner && current.mode == record.mode)
            path = path?.parent
        }
    }

    private data class Record(val path: Path, val identity: String, val owner: String, val mode: Long)
    companion object {
        fun capture(directory: Path): JvmPhysicalJournalNamespace {
            val records = mutableListOf<Record>()
            var path: Path? = directory
            while (path != null) {
                check(records.size < 32 && path.toRealPath() == path)
                val attributes = Files.readAttributes(path, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                check(attributes.isDirectory && !attributes.isSymbolicLink)
                records += Record(path, jvmSpoolFileIdentity(attributes), jvmSpoolOwnerIdentity(path), jvmSpoolUnixNumber(path, "mode"))
                path = path.parent
            }
            return JvmPhysicalJournalNamespace(records.toList()).also { it.requireCurrent() }
        }
    }
}
