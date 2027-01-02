package com.ukkera.pos.app.gateway

import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.DomainId
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest

/** OS key custody of desktop journal data keys and anti-rollback heads (Windows CNG / macOS Keychain). */
internal interface DesktopJournalKeys {
    fun keyNames(prefix: String): List<String>
    fun keyExists(name: String): Boolean
    fun createKey(name: String, protection: SelfOwnedKeyProtectionV1)
    fun deleteKey(name: String)
    fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any
    fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray>
    fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray
}

/** Installed-application facts bound into every desktop journal AEAD; re-observed on each base check. */
internal interface DesktopJournalPlatformFacts {
    val targetDigest: String
    val volumeId: String
    /** Optional OS-verified owner identity (e.g. Windows current-user SID) for Ukkera-created paths. */
    val expectedOwner: String? get() = null
    fun requireCurrent()
}

private val WINDOWS_PERMITTED_PARENT_OWNERS: Set<String> = setOf("S-1-5-32-544", "S-1-5-18")

/**
 * Validates the parent known-folder owner. On POSIX (`isUnix = true`), the parent directory must
 * be owned by [expectedOwner]. On Windows (`isUnix = false`), packaged `LocalState` may be owned
 * by Administrators (`S-1-5-32-544`) or LocalSystem (`S-1-5-18`) while Ukkera-created children
 * remain strictly owned by [expectedOwner].
 */
internal fun isPermittedDesktopJournalParentOwner(
    parentOwner: String,
    expectedOwner: String,
    isUnix: Boolean,
): Boolean = if (isUnix) {
    parentOwner == expectedOwner
} else {
    parentOwner == expectedOwner || parentOwner in WINDOWS_PERMITTED_PARENT_OWNERS
}

/** Desktop process identity and monotonic elapsed clock for the shared journal work. */
internal class JvmClientJournalProcess : ClientJournalProcess {
    private val pid = ProcessHandle.current().pid()
    private val originNanos = System.nanoTime()
    override fun matchesOriginal(): Boolean = ProcessHandle.current().pid() == pid
    override fun elapsedMillis(): Long = ((System.nanoTime() - originNanos) / 1_000_000L).coerceAtLeast(0L)
}

/**
 * Native identity stamp: POSIX device/inode/uid/mode (macOS; Linux for tests) or Windows volume
 * serial/128-bit file ID/owner SID. [mode] is 0 on Windows.
 */
internal data class DesktopFileStamp(val device: Long, val identity: String, val owner: String, val mode: Int,
    val directory: Boolean, val links: Int, val size: Long, val modified: Long, val changed: Long) {
    fun sameIdentityExceptLinks(other: DesktopFileStamp): Boolean = device == other.device && identity == other.identity &&
        owner == other.owner && mode == other.mode && directory == other.directory
    fun sameIdentity(other: DesktopFileStamp): Boolean = sameIdentityExceptLinks(other) && links == other.links
    fun sameDirectory(other: DesktopFileStamp): Boolean = sameIdentityExceptLinks(other)
    fun sameFile(other: DesktopFileStamp): Boolean = sameIdentity(other) && size == other.size &&
        modified == other.modified && changed == other.changed
}

/**
 * Desktop custody seam of the SHARED [ClientJournalFileCore]: owned private directories under the
 * application's fixed private parent, an exclusive lock, write-once files, prefix-completing
 * temporaries, no-replace archive publication and OS-key AEAD/heads. Same protocol as Android.
 */
internal class DesktopClientJournalNative(
    private val parent: Path,
    private val work: ClientJournalWork,
    private val keys: DesktopJournalKeys,
    private val facts: DesktopJournalPlatformFacts,
) : ClientJournalNative {
    override fun forkReadViews(work: ClientJournalWork): ClientJournalNative =
        DesktopClientJournalNative(parent, work, keys, facts)

    override fun readViewPurposeExists(rootName: String, journalId: DomainId): Boolean {
        work.requireActive()
        facts.requireCurrent()
        val target = parent.resolve(rootName).resolve(journalId.value)
        // readAttributes distinguishes genuine absence from access/IO failures.
        return try { Files.readAttributes(target, java.nio.file.attribute.BasicFileAttributes::class.java,
            LinkOption.NOFOLLOW_LINKS); true }
        catch (_: java.nio.file.NoSuchFileException) { false }
    }

    private var readViewResetChannel: FileChannel? = null
    private var readViewResetLock: FileLock? = null

    override fun quarantineReadViews(purpose: ClientReadViewPurpose) {
        work.requireActive()
        assertBase() // SAME live parent, actual original lock and native identity.
        check(readViewResetChannel == null && readViewResetLock == null)
        val cacheRoot = parent.resolve(purpose.rootName)
        known(cacheRoot != root && cacheRoot.parent == parent, "rv_cache_root_path")
        val cache = cacheRoot.resolve(purpose.journalId.value)
        try {
            val base = cacheStampOrNull(cacheRoot)
            if (base != null) {
                requireDirectory(base)
                known(base.device == held.getValue(parent).device, "rv_cache_root_device")
                val previous = cacheStampOrNull(cache)
                if (previous != null) {
                    requireDirectory(previous)
                    known(previous.device == base.device, "rv_cache_device")
                    val lockPath = cache.resolve(ClientJournalFileCore.LOCK)
                    cacheStampOrNull(lockPath)?.let { expected ->
                        requireFile(expected, 0, allowEmpty = true)
                        // A busy/foreign cache owner is never quarantined. Retain every
                        // actual resource until confirmed close, including failed acquisition.
                        val channel = FileChannel.open(lockPath, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
                        readViewResetChannel = channel
                        readViewResetLock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
                        known(readViewResetLock?.isValid == true && expected.sameFile(stamp(lockPath)), "rv_lock_invalid")
                    }
                    val destination = (0 until ClientReadViewPurpose.MAX_QUARANTINES)
                        .map { cacheRoot.resolve(purpose.journalId.value + ".quarantine-" + it) }
                        .firstOrNull { cacheStampOrNull(it) == null } ?: error("client.read-views.quarantine-capacity")
                    work.requireActive()
                    known(previous.sameDirectory(stamp(cache)) && base.sameDirectory(stamp(cacheRoot)), "rv_pre_move_stamp")
                    Files.move(cache, destination, StandardCopyOption.ATOMIC_MOVE)
                    known(cacheStampOrNull(cache) == null && previous.sameDirectory(stamp(destination)), "rv_post_move_stamp")
                    syncDirectory(cacheRoot)
                    known(base.sameDirectory(stamp(cacheRoot)), "rv_post_sync_stamp")
                }
            }
            // These exact aliases are a separate disposable purpose. Never touch the
            // original intent, credential or allocation key/head namespaces.
            val heads = keys.keyNames(purpose.headKeyPrefix)
            known(heads.size <= ClientReadViewPurpose.MAX_RESET_HEAD_KEYS && heads.distinct().size == heads.size &&
                heads.all { it.startsWith(purpose.headKeyPrefix) }, "rv_head_names")
            for (name in heads + listOf(purpose.dataKeyAlias)) {
                work.requireActive(); facts.requireCurrent()
                if (keys.keyExists(name)) keys.deleteKey(name)
                known(!keys.keyExists(name), "rv_key_delete")
            }
            known(keys.keyNames(purpose.headKeyPrefix).isEmpty(), "rv_heads_remaining")
            assertBase()
        } finally {
            try {
                readViewResetLock?.let { held -> held.release(); known(!held.isValid, "rv_lock_release"); readViewResetLock = null }
                readViewResetChannel?.let { held -> held.close(); known(!held.isOpen, "rv_channel_close"); readViewResetChannel = null }
            } catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
        }
    }

    private fun cacheStampOrNull(path: Path): DesktopFileStamp? {
        try { Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS) }
        catch (_: java.nio.file.NoSuchFileException) { return null }
        return stamp(path)
    }
    private lateinit var root: Path
    private lateinit var directory: Path
    private lateinit var archiveDirectory: Path
    private var archiveHeld = false
    private val held = linkedMapOf<Path, DesktopFileStamp>()
    private var lockChannel: FileChannel? = null
    private var lock: FileLock? = null
    private var lockStamp: DesktopFileStamp? = null
    private var ownerId: String? = null
    private var lastPublishedFileStamp: DesktopFileStamp? = null
    private var lastPublishedDirSynced: Boolean = false
    private var lastPublishedArchiveDirSynced: Boolean = false
    private val posix: Boolean get() = parent.fileSystem.supportedFileAttributeViews().contains("posix")

    override fun openCustody(rootName: String, journalId: DomainId, archive: Boolean, enroll: Boolean,
        enrollChecks: () -> Unit, createDataKey: () -> Unit) {
        facts.requireCurrent()
        val parentStamp = stamp(parent)
        known(Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS), "parent_not_dir")
        val resolvedOwner = facts.expectedOwner ?: parentStamp.owner
        known(isPermittedDesktopJournalParentOwner(parentStamp.owner, resolvedOwner, unix), "parent_owner_mismatch")
        ownerId = resolvedOwner
        held[parent] = parentStamp
        root = parent.resolve(rootName)
        directory = root.resolve(journalId.value)
        archiveDirectory = directory.resolve(ClientJournalFileCore.ARCHIVE)
        if (enroll) {
            enrollChecks()
            known(absent(directory), "enroll_dir_exists")
            if (!absent(root)) requireDirectory(stamp(root))
            // Create and verify the root folder BEFORE creating the OS data key so a root
            // directory failure can never strand an orphaned key in Windows KSP / Keychain.
            if (absent(root)) createDirectory(root, parent)
            hold(root)
            createDataKey()
        } else {
            hold(root)
        }
        if (enroll) createDirectory(directory, root)
        hold(directory)
        if (archive) {
            if (enroll) createDirectory(archiveDirectory, directory)
            hold(archiveDirectory)
            archiveHeld = true
        }
    }

    override fun acquireLock(enroll: Boolean) {
        val path = directory.resolve(ClientJournalFileCore.LOCK)
        val channel = if (enroll) createPrivateFile(path) else {
            requireFile(stamp(path), 0, allowEmpty = true)
            FileChannel.open(path, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
        }
        lockChannel = channel
        lock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null } ?: error("client.journal.busy")
        // Flush BEFORE capturing lockStamp so NTFS ftLastWriteTime updates from FlushFileBuffers
        // never invalidate assertBase()'s subsequent lockStamp.sameFile(stamp(path)) check.
        if (enroll) { channel.force(true); syncDirectory(directory) }
        val observed = stamp(path)
        requireFile(observed, 0, allowEmpty = true)
        known(observed.size == 0L, "lock_nonzero_size")
        lockStamp = observed
    }

    override fun exists(name: String): Boolean = !absent(directory.resolve(name))
    override fun archiveExists(name: String): Boolean = !absent(archiveDirectory.resolve(name))

    override fun journalNames(): Set<String> = names(directory)

    override fun archiveNames(visit: (String) -> Unit) { names(archiveDirectory).forEach(visit) }
    override fun archiveDirectoryState(): Any? = if (archiveHeld) stamp(archiveDirectory) else null

    override fun deleteArchiveIfPresent(name: String) {
        work.requireActive()
        assertBase()
        val path = archiveDirectory.resolve(name)
        if (absent(path)) return
        val before = stamp(path)
        val maximum = if (ClientArchiveSegmentCodecV2.isSegmentName(name)) {
            ClientJournalFileCore.MAX_SEGMENT_ENVELOPE_BYTES
        } else {
            MAX_CLIENT_ENTRY_BYTES + ClientJournalFileCore.ENVELOPE_BYTES
        }
        requireFile(before, maximum, allowEmpty = false)
        Files.delete(path)
        lastPublishedArchiveDirSynced = false
        syncDirectory(archiveDirectory)
        assertBase()
    }

    override fun archiveHasTwoLinks(name: String): Boolean = stamp(archiveDirectory.resolve(name)).links == 2
    override fun archiveLinkedWithTemporary(name: String): Boolean =
        stamp(archiveDirectory.resolve(name)).sameFile(stamp(directory.resolve(ClientJournalFileCore.TEMPORARY)))

    override fun readSnapshot(name: String, archive: Boolean, maximum: Int, allowTwoLinks: Boolean, force: Boolean): ClientJournalSnapshot {
        work.requireActive()
        val path = (if (archive) archiveDirectory else directory).resolve(name)
        val before = stamp(path)
        requireFile(before, maximum, allowEmpty = false, allowTwoLinks = allowTwoLinks)
        val bytes = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { channel ->
            if (force) {
                val alreadySynced = lastPublishedFileStamp?.let { before.sameFile(it) } == true
                lastPublishedFileStamp = null
                if (!alreadySynced) channel.force(true)
            }
            readExact(channel, before.size.toInt())
        }
        try {
            known(before.sameFile(stamp(path)), "read_stamp_changed")
            return ClientJournalSnapshot(ClientJournalMark(before, hex(bytes)), bytes)
        } catch (failure: Throwable) { bytes.fill(0); throw failure }
    }

    override fun writeNewFile(name: String, bytes: ByteArray, maximum: Int): ClientJournalMark {
        known(bytes.size in 1..maximum, "write_size_bounds")
        lastPublishedFileStamp = null
        lastPublishedDirSynced = false
        lastPublishedArchiveDirSynced = false
        val path = directory.resolve(name)
        createPrivateFile(path).use { channel ->
            writeAll(channel, bytes, 0)
            channel.force(true)
        }
        syncDirectory(directory)
        val after = stamp(path)
        requireFile(after, maximum, allowEmpty = false)
        known(after.size == bytes.size.toLong(), "write_size_mismatch")
        val readback = Files.readAllBytes(path)
        try { known(readback.contentEquals(bytes), "write_readback_mismatch") } finally { readback.fill(0) }
        known(after.sameFile(stamp(path)), "write_stamp_changed")
        return ClientJournalMark(after, hex(bytes))
    }

    /** Completes the exact fenced bytes as a temporary prefix, then publishes without replacing an archive. */
    override fun publishPrepared(name: String, archive: Boolean, ciphertext: ByteArray, maximum: Int, beforePublish: () -> Unit) {
        val temporary = directory.resolve(ClientJournalFileCore.TEMPORARY)
        val existing = !absent(temporary)
        val channel = if (existing) FileChannel.open(temporary, StandardOpenOption.READ, StandardOpenOption.WRITE,
            LinkOption.NOFOLLOW_LINKS) else createPrivateFile(temporary, read = true)
        channel.use { owned ->
            val created = stamp(temporary)
            requireFile(created, maximum, allowEmpty = true)
            known(created.size <= ciphertext.size, "temp_oversize")
            if (!existing) known(created.size == 0L, "temp_new_nonzero")
            owned.position(0)
            val prefix = readExact(owned, created.size.toInt())
            try { known(prefix.indices.all { prefix[it] == ciphertext[it] }, "temp_prefix_mismatch") } finally { prefix.fill(0) }
            writeAll(owned, ciphertext, created.size.toInt())
            owned.force(true)
        }
        syncDirectory(directory)
        val written = stamp(temporary)
        requireFile(written, maximum, allowEmpty = false)
        known(written.size == ciphertext.size.toLong(), "temp_size_mismatch")
        val readback = Files.readAllBytes(temporary)
        try { known(readback.contentEquals(ciphertext), "temp_readback_mismatch") } finally { readback.fill(0) }
        beforePublish()
        val destination = (if (archive) archiveDirectory else directory).resolve(name)
        if (archive) {
            // A hard link is an atomic no-replace publication; only the known own temporary is unlinked.
            Files.createLink(destination, temporary)
            syncDirectory(archiveDirectory)
            val linked = stamp(destination)
            known(linked.links == 2 && linked.sameFile(stamp(temporary)), "archive_link_mismatch")
            Files.delete(temporary)
            syncDirectory(directory)
            lastPublishedArchiveDirSynced = true
            lastPublishedDirSynced = true
        } else {
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            syncDirectory(directory)
            lastPublishedDirSynced = true
            lastPublishedArchiveDirSynced = false
        }
        val destStamp = stamp(destination)
        lastPublishedFileStamp = destStamp
        val after = Files.readAllBytes(destination)
        try { known(after.contentEquals(ciphertext), "publish_readback_mismatch") } finally { after.fill(0) }
        assertBase()
    }

    override fun removePublishedTemporary(name: String, archive: Boolean, ciphertext: ByteArray, maximum: Int, beforeRemove: () -> Unit) {
        val temporary = directory.resolve(ClientJournalFileCore.TEMPORARY)
        if (absent(temporary)) return
        val before = stamp(temporary)
        val linked = before.links == 2
        val destination = (if (archive) archiveDirectory else directory).resolve(name)
        if (linked) known(archive && before.sameFile(stamp(destination)), "temp_link_target_mismatch")
        val pending = readSnapshot(ClientJournalFileCore.TEMPORARY, false, maximum, allowTwoLinks = linked, force = false)
        try {
            known(pending.mark.stamp == before && pending.bytes.contentEquals(ciphertext), "temp_content_mismatch")
            val actual = readSnapshot(name, archive, maximum, allowTwoLinks = linked, force = false)
            try { known(actual.bytes.contentEquals(ciphertext), "dest_content_mismatch") } finally { actual.clear() }
            beforeRemove()
            known(before.sameFile(stamp(temporary)), "temp_pre_delete_stamp")
            work.requireActive()
            lastPublishedFileStamp = null
            lastPublishedDirSynced = false
            lastPublishedArchiveDirSynced = false
            Files.delete(temporary)
            syncDirectory(directory)
            if (archive) syncDirectory(archiveDirectory)
        } finally { pending.clear() }
    }

    override fun syncDirectories(archive: Boolean) {
        val dirSynced = lastPublishedDirSynced
        val archiveSynced = lastPublishedArchiveDirSynced
        lastPublishedDirSynced = false
        lastPublishedArchiveDirSynced = false
        if (archive && !archiveSynced) syncDirectory(archiveDirectory)
        if (!dirSynced) syncDirectory(directory)
    }

    override fun removeWriteAhead() {
        work.requireActive()
        lastPublishedFileStamp = null
        lastPublishedDirSynced = false
        Files.delete(directory.resolve(ClientJournalWriteCodecV1.FILE_NAME))
        syncDirectory(directory)
    }

    override fun assertBase() {
        facts.requireCurrent()
        for ((path, expected) in held) known(expected.sameDirectory(stamp(path)), "base_dir_changed")
        val path = directory.resolve(ClientJournalFileCore.LOCK)
        known(lock?.isValid == true && lockChannel?.isOpen == true, "base_lock_closed")
        known(requireNotNull(lockStamp).sameFile(stamp(path)), "base_lock_changed")
        val device = requireNotNull(held[directory]).device
        known(requireNotNull(lockStamp).device == device && requireNotNull(held[root]).device == device &&
            (!archiveHeld || requireNotNull(held[archiveDirectory]).device == device), "base_device_mismatch")
    }

    override fun writeAadFacts(text: (String) -> Unit, int: (Int) -> Unit, long: (Long) -> Unit) {
        text(facts.targetDigest); text(facts.volumeId)
        text(directory.toString()); text(requireNotNull(ownerId))
        text(requireNotNull(held[root]).identity)
        text(requireNotNull(held[directory]).identity)
        text(requireNotNull(lockStamp).identity)
        text(if (archiveHeld) requireNotNull(held[archiveDirectory]).identity else "")
    }

    override fun requireActive() = work.requireActive()
    override fun keyNames(prefix: String): List<String> = keys.keyNames(prefix)
    override fun keyExists(name: String): Boolean = keys.keyExists(name)
    override fun createKey(name: String, protection: SelfOwnedKeyProtectionV1) = keys.createKey(name, protection)
    override fun deleteKey(name: String) = keys.deleteKey(name)
    override fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any = keys.inspectKey(name, protection)
    override fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> = keys.encrypt(name, aad, plaintext)
    override fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray =
        keys.decrypt(name, nonce, ciphertext, aad)

    override fun release() {
        known(readViewResetChannel == null && readViewResetLock == null, "release_rv_open")
        lock?.let { held -> if (held.isValid) held.release(); lock = null }
        lockChannel?.close(); lockChannel = null
        lastPublishedFileStamp = null
        lastPublishedDirSynced = false
        lastPublishedArchiveDirSynced = false
        held.clear()
    }

    // ---- helpers ----
    private fun hold(path: Path) {
        val observed = stamp(path)
        requireDirectory(observed)
        held[path] = observed
    }

    private fun absent(path: Path): Boolean = !Files.exists(path, LinkOption.NOFOLLOW_LINKS)

    private fun createDirectory(path: Path, parentDirectory: Path) {
        work.requireActive()
        known(absent(path), "create_dir_exists")
        if (posix) Files.createDirectory(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        else Files.createDirectory(path)
        requireDirectory(stamp(path))
        syncDirectory(parentDirectory)
    }

    private fun createPrivateFile(path: Path, read: Boolean = false): FileChannel {
        val options = buildSet {
            add(StandardOpenOption.CREATE_NEW); add(StandardOpenOption.WRITE); if (read) add(StandardOpenOption.READ)
            add(LinkOption.NOFOLLOW_LINKS)
        }
        return if (posix) FileChannel.open(path, options, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        else FileChannel.open(path, options)
    }

    private fun names(path: Path): Set<String> {
        work.requireActive()
        val found = mutableSetOf<String>()
        Files.newDirectoryStream(path).use { stream ->
            for (entry in stream) {
                work.requireActive()
                val name = entry.fileName.toString()
                known(name.isNotEmpty() && '/' !in name && '\u0000' !in name && found.size < CLIENT_JOURNAL_MAX_ARCHIVES_V1 + 8 && found.add(name), "dir_entry_invalid")
            }
        }
        return found
    }

    private fun readExact(channel: FileChannel, size: Int): ByteArray {
        val result = ByteArray(size)
        try {
            val buffer = ByteBuffer.wrap(result)
            while (buffer.hasRemaining()) { work.requireActive(); known(channel.read(buffer) > 0, "read_short") }
            known(channel.read(ByteBuffer.allocate(1)) == -1, "read_trailing")
            return result
        } catch (failure: Throwable) { result.fill(0); throw failure }
    }

    private fun writeAll(channel: FileChannel, bytes: ByteArray, offset: Int) {
        channel.position(offset.toLong())
        val buffer = ByteBuffer.wrap(bytes, offset, bytes.size - offset)
        while (buffer.hasRemaining()) { work.requireActive(); known(channel.write(buffer) > 0, "write_zero") }
    }

    private fun syncDirectory(path: Path) {
        if (!posix) return // NTFS directory metadata is journaled; Java cannot flush a Windows directory handle.
        FileChannel.open(path, StandardOpenOption.READ).use { it.force(true) }
    }

    private val unix: Boolean get() = parent.fileSystem.supportedFileAttributeViews().contains("unix")

    private fun stamp(path: Path): DesktopFileStamp {
        if (!unix) {
            val o = com.ukkera.pos.security.WindowsDesktopFiles.observe(path)
            return DesktopFileStamp(o.volumeSerial, o.fileId, o.ownerSid, 0, o.directory, o.links, o.size, o.lastWrite, 0L)
        }
        val a = Files.readAttributes(path, "unix:dev,ino,uid,mode,nlink,size,lastModifiedTime,ctime", LinkOption.NOFOLLOW_LINKS)
        val mode = (a["mode"] as Number).toInt()
        return DesktopFileStamp((a["dev"] as Number).toLong(), (a["ino"] as Number).toLong().toString(),
            (a["uid"] as Number).toInt().toString(), mode, mode and 0xF000 == 0x4000, (a["nlink"] as Number).toInt(),
            (a["size"] as Number).toLong(), (a["lastModifiedTime"] as FileTime).to(java.util.concurrent.TimeUnit.NANOSECONDS),
            (a["ctime"] as FileTime).to(java.util.concurrent.TimeUnit.NANOSECONDS))
    }

    private fun requireDirectory(value: DesktopFileStamp) {
        known(value.directory, "dir_not_directory")
        if (unix) known(value.mode and 0xF000 == 0x4000 && value.mode and 2 == 0, "dir_mode")
        ownerId?.let { known(value.owner == it, "dir_owner") }
    }

    private fun requireFile(value: DesktopFileStamp, maximum: Int, allowEmpty: Boolean, allowTwoLinks: Boolean = false) {
        known(!value.directory, "file_is_dir")
        known(value.owner == ownerId, "file_owner")
        if (unix) known(value.mode and 0xF000 == 0x8000 && value.mode and 0x3F == 0, "file_mode")
        known(value.links == 1 || (allowTwoLinks && value.links == 2), "file_links")
        known(value.size in (if (allowEmpty) 0L else 1L)..maximum.toLong(), "file_size")
    }

    private fun hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).useWiped(::encodeHex)

    private fun known(value: Boolean, reason: String = "check_failed") {
        check(value) { "client.journal.unavailable:$reason" }
    }
}
