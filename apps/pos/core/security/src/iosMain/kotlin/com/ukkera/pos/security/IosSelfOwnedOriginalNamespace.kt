package com.ukkera.pos.security

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSData
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSURLVolumeIdentifierKey
import platform.Foundation.NSURLVolumeIsLocalKey
import platform.Foundation.NSURLVolumeUUIDStringKey
import platform.Foundation.NSUserDomainMask
import platform.posix.EEXIST
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.F_GETPATH
import platform.posix.LOCK_EX
import platform.posix.LOCK_NB
import platform.posix.LOCK_UN
import platform.posix.MAXPATHLEN
import platform.posix.O_CREAT
import platform.posix.O_DIRECTORY
import platform.posix.O_EXCL
import platform.posix.O_NOFOLLOW
import platform.posix.O_RDONLY
import platform.posix.O_RDWR
import platform.posix.O_WRONLY
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.close
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.flock
import platform.posix.fstat
import platform.posix.fsync
import platform.posix.geteuid
import platform.posix.mkdir
import platform.posix.open
import platform.posix.pread
import platform.posix.pwrite
import platform.posix.rename
import platform.posix.stat
import platform.posix.unlink

/**
 * Concrete iPhone/iPad original-target namespace and private storage primitive (E3-028 / #248).
 *
 * Owns one private `Application Support` directory inside the app sandbox for LIVE or a training
 * slot, its fixed lock file, its fixed `database` directory, exclusive `flock` lease, verified
 * `NSURLIsExcludedFromBackupKey`, local non-network filesystem verification (`MNT_LOCAL`), and
 * atomic write-temp-fsync-readback-rename-dirsync file operations using `O_NOFOLLOW` descriptors.
 *
 * [openExisting] never creates or repairs a missing directory, lock, or database directory;
 * [createNew] is the only creation entry and fails closed if any remnant already exists.
 * Continuity is bracketed with [IosOriginalBootSession] on every read/write/observation.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosSelfOwnedOriginalNamespace private constructor(
    private val expectedTarget: SelfOwnedIosActiveAppIdentityV2,
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val boot: IosOriginalBootSession,
    private val rootPath: String,
    private val databaseDirectoryPathValue: String,
    private val lockFilePath: String,
    private val rootStamp: PosixStamp,
    private val lockStamp: PosixStamp,
    private val databaseStamp: PosixStamp,
    private val volumeId: String,
    private var rootFd: Int,
    private var lockFd: Int,
    private var databaseFd: Int,
    public val createdThisLifetime: Boolean,
) : AutoCloseable {
    private enum class Phase { OPEN, CLOSING, CLOSED, UNCERTAIN }

    private var phase: Phase = Phase.OPEN

    /** Actual local iOS private-container namespace facts; grants no key, history, or Master authority. */
    public fun identity(): SelfOwnedIosNamespaceV1 {
        assertContinuity()
        return SelfOwnedIosNamespaceV1(
            canonicalPath = rootPath,
            uid = rootStamp.uid,
            volumeId = volumeId,
            directoryInode = rootStamp.inode,
            lockInode = lockStamp.inode,
            databaseDirectoryInode = databaseStamp.inode,
            backupExcluded = true,
        )
    }

    /** Freshly observed Darwin boot-session DATA; grants no original authority. */
    public fun bootSession(): SelfOwnedIosBootSessionV1 {
        assertContinuity()
        return boot.identity
    }

    /** The fixed database directory path owned by this active lease. */
    public fun databaseDirectoryPath(): String {
        assertContinuity()
        return databaseDirectoryPathValue
    }

    /** The fixed root directory path owned by this active lease. */
    public fun namespaceRootPath(): String {
        assertContinuity()
        return rootPath
    }

    /** Reads one named private file with O_NOFOLLOW + continuity bracketing, or null if absent. */
    public fun readFile(name: String, maximumBytes: Int): ByteArray? {
        requireSafeFileName(name)
        require(maximumBytes in 1..SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        assertContinuity()
        val path = "$rootPath/$name"
        val fd = openNoFollow(path, O_RDONLY)
        if (fd < 0) {
            check(errno == ENOENT) { "iOS private file unavailable: errno=$errno" }
            assertContinuity()
            return null
        }
        return try {
            val st = fstatChecked(fd)
            requireOwnedRegularFile(st, rootStamp.uid, rootStamp.device, maximumBytes)
            val bytes = readExact(fd, st.size.toInt())
            assertContinuity()
            bytes
        } finally {
            closeChecked(fd)
        }
    }

    /**
     * Atomically writes and verifies one private file: create exclusive temp -> write -> fsync ->
     * readback compare -> rename -> fsync(dir) -> verify post-rename identity & backup exclusion.
     */
    public fun replaceFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) {
        requireSafeFileName(name)
        require(bytes.size in 1..maximumBytes && maximumBytes <= SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        assertContinuity()
        val tempPath = "$rootPath/.$name.pending"
        val destPath = "$rootPath/$name"
        // Refuse stale temporary remnant instead of silently deleting unknown state.
        val existingTemp = openNoFollow(tempPath, O_RDONLY)
        if (existingTemp >= 0) {
            closeChecked(existingTemp)
            error("Unexpected pending remnant in iOS private namespace")
        }
        val tempFd = openCreatePrivateExclusive(tempPath)
        val writtenStamp: PosixStamp
        try {
            val created = fstatChecked(tempFd)
            requireOwnedRegularFile(created, rootStamp.uid, rootStamp.device, maximumBytes, allowEmpty = true)
            writeAll(tempFd, bytes)
            fsyncChecked(tempFd)
            writtenStamp = fstatChecked(tempFd)
            requireOwnedRegularFile(writtenStamp, rootStamp.uid, rootStamp.device, maximumBytes)
            check(writtenStamp.inode == created.inode && writtenStamp.size == bytes.size.toLong())
            val readback = readExact(tempFd, bytes.size)
            try {
                check(readback.contentEquals(bytes)) { "iOS file write readback mismatch" }
            } finally {
                readback.fill(0)
            }
            applyFileProtectionAndNoBackup(tempPath)
        } catch (failure: Throwable) {
            runCatching { closeChecked(tempFd) }
            runCatching { unlink(tempPath) }
            throw failure
        }
        closeChecked(tempFd)
        check(rename(tempPath, destPath) == 0) { "iOS atomic rename failed: errno=$errno" }
        fsyncChecked(rootFd)
        // Re-verify post-rename file identity and content.
        val verifyFd = openNoFollow(destPath, O_RDONLY)
        check(verifyFd >= 0) { "iOS post-rename verification open failed" }
        try {
            val after = fstatChecked(verifyFd)
            check(after.device == writtenStamp.device && after.inode == writtenStamp.inode && after.size == bytes.size.toLong())
            val readback = readExact(verifyFd, bytes.size)
            try {
                check(readback.contentEquals(bytes)) { "iOS post-rename readback mismatch" }
            } finally {
                readback.fill(0)
            }
        } finally {
            closeChecked(verifyFd)
        }
        assertContinuity()
    }

    /** Deletes one named file if present and fsyncs the owning directory. */
    public fun deleteFileIfPresent(name: String) {
        requireSafeFileName(name)
        assertContinuity()
        val destPath = "$rootPath/$name"
        if (unlink(destPath) != 0) {
            check(errno == ENOENT) { "iOS private file delete failed: errno=$errno" }
        }
        fsyncChecked(rootFd)
        assertContinuity()
    }

    /** Lists regular filenames in this private namespace matching [prefix] (sorted ascending). */
    public fun listFileNames(prefix: String = ""): List<String> {
        assertContinuity()
        val entries = NSFileManager.defaultManager.contentsOfDirectoryAtPath(rootPath, error = null)
            ?.mapNotNull { it as? String }
            ?.filter { it.startsWith(prefix) && !it.startsWith(".") }
            ?.sorted()
            ?: error("iOS private namespace directory listing unavailable")
        assertContinuity()
        return entries
    }

    /** Creates one exclusive immutable file (O_CREAT|O_EXCL|O_NOFOLLOW), fsyncs file + directory, and verifies readback. */
    public fun createExclusiveFile(name: String, bytes: ByteArray, maximumBytes: Int) {
        requireSafeFileName(name)
        require(bytes.size in 1..maximumBytes && maximumBytes <= SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        assertContinuity()
        val destPath = "$rootPath/$name"
        val fd = openCreatePrivateExclusive(destPath)
        try {
            val created = fstatChecked(fd)
            requireOwnedRegularFile(created, rootStamp.uid, rootStamp.device, maximumBytes, allowEmpty = true)
            writeAll(fd, bytes)
            fsyncChecked(fd)
            val written = fstatChecked(fd)
            requireOwnedRegularFile(written, rootStamp.uid, rootStamp.device, maximumBytes)
            check(written.inode == created.inode && written.size == bytes.size.toLong())
            val readback = readExact(fd, bytes.size)
            try {
                check(readback.contentEquals(bytes)) { "iOS exclusive file readback mismatch" }
            } finally {
                readback.fill(0)
            }
            applyFileProtectionAndNoBackup(destPath)
        } catch (failure: Throwable) {
            runCatching { closeChecked(fd) }
            runCatching { unlink(destPath) }
            throw failure
        }
        closeChecked(fd)
        fsyncChecked(rootFd)
        assertContinuity()
    }

    /** Brackets boot continuity, active-app identity, descriptor inodes, uid, volume, and backup exclusion. */
    public fun assertContinuity() {
        check(phase == Phase.OPEN) { "iOS original namespace is not open" }
        boot.elapsedMillis()
        val currentUid = geteuid().toInt()
        check(currentUid == rootStamp.uid) { "iOS process uid changed" }
        check(sameDirectoryIdentity(fstatChecked(rootFd), rootStamp)) { "iOS root directory identity changed" }
        check(fstatChecked(lockFd) == lockStamp) { "iOS lock file stamp changed" }
        check(sameDirectoryIdentity(fstatChecked(databaseFd), databaseStamp)) { "iOS database directory identity changed" }
        check(canonicalPathOfFd(rootFd) == rootPath) { "iOS root directory path moved" }
        check(canonicalPathOfFd(databaseFd) == databaseDirectoryPathValue) { "iOS database directory path moved" }
        check(isBackupExcluded(rootPath) && isBackupExcluded(databaseDirectoryPathValue)) {
            "iOS private namespace backup exclusion was cleared"
        }
        check(observeLocalVolumeId(rootFd) == volumeId) { "iOS local volume changed" }
        boot.elapsedMillis()
    }

    override fun close() {
        if (phase == Phase.CLOSED) return
        check(phase == Phase.OPEN) { "iOS original namespace closure is uncertain" }
        phase = Phase.CLOSING
        var firstError: Throwable? = null
        fun release(block: () -> Unit) {
            try { block() } catch (t: Throwable) { if (firstError == null) firstError = t else firstError!!.addSuppressed(t) }
        }
        release { if (databaseFd >= 0) { closeChecked(databaseFd); databaseFd = -1 } }
        release {
            if (lockFd >= 0) {
                flock(lockFd, LOCK_UN)
                closeChecked(lockFd)
                lockFd = -1
            }
        }
        release { if (rootFd >= 0) { closeChecked(rootFd); rootFd = -1 } }
        if (firstError != null) {
            phase = Phase.UNCERTAIN
            throw firstError!!
        }
        phase = Phase.CLOSED
    }

    override fun toString(): String = "IosSelfOwnedOriginalNamespace([REDACTED])"

    public companion object {
        private const val ROOT_FOLDER = "UkkeraPosCustodyV1"
        private const val LOCK_FILE = ".namespace.lock"
        private const val DATABASE_DIR = "database"

        /**
         * Explicit initial creation inside the app's private `Application Support` container.
         * Verifies active-app identity when [requirePhysicalDeviceIdentity] is true (production
         * default), creates private 0700 directories, applies `NSURLIsExcludedFromBackupKey`,
         * acquires exclusive `flock`, and fsyncs all created objects. Fails closed if already present.
         */
        public fun createNew(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            composition: SelfOwnedIosCompositionNamespaceV1,
            baseContainerPath: String? = null,
            requirePhysicalDeviceIdentity: Boolean = true,
        ): IosSelfOwnedOriginalNamespace {
            if (requirePhysicalDeviceIdentity) {
                val accepted = IosInstalledApplicationIdentity.acceptActiveAppTargetBinding(expectedTarget)
                check(accepted is SelfOwnedInstalledIdentityResultV2.Data) {
                    "iOS active-app identity refused before namespace creation: $accepted"
                }
            }
            val boot = IosOriginalBootSession.observe()
            val containerBase = baseContainerPath ?: defaultApplicationSupportRoot()
            val parentDir = "$containerBase/$ROOT_FOLDER"
            ensureDirectoryExistsPrivate(parentDir)
            applyFileProtectionAndNoBackup(parentDir)

            val rootPathRaw = "$parentDir/${composition.directoryLabel}"
            check(mkdir(rootPathRaw, 0x1c0.convert()) == 0) {
                if (errno == EEXIST) "iOS original namespace already exists" else "Failed to create iOS namespace: errno=$errno"
            }
            applyFileProtectionAndNoBackup(rootPathRaw)
            val rootFd = openNoFollow(rootPathRaw, O_RDONLY or O_DIRECTORY)
            check(rootFd >= 0) { "Failed to open newly created iOS namespace: errno=$errno" }
            var lockFd = -1
            var dbFd = -1
            try {
                val canonicalRoot = canonicalPathOfFd(rootFd)
                val uid = geteuid().toInt()
                val rootStamp = fstatChecked(rootFd)
                requireOwnedDirectory(rootStamp, uid)
                val volumeId = observeLocalVolumeId(rootFd)

                val lockPath = "$canonicalRoot/$LOCK_FILE"
                lockFd = openCreatePrivateExclusive(lockPath)
                applyFileProtectionAndNoBackup(lockPath)
                check(flock(lockFd, LOCK_EX or LOCK_NB) == 0) { "iOS namespace lock busy" }
                fsyncChecked(lockFd)
                val lockStamp = fstatChecked(lockFd)
                requireOwnedRegularFile(lockStamp, uid, rootStamp.device, 0, allowEmpty = true)

                val dbPathRaw = "$canonicalRoot/$DATABASE_DIR"
                check(mkdir(dbPathRaw, 0x1c0.convert()) == 0) { "Failed to create iOS database directory: errno=$errno" }
                applyFileProtectionAndNoBackup(dbPathRaw)
                dbFd = openNoFollow(dbPathRaw, O_RDONLY or O_DIRECTORY)
                check(dbFd >= 0) { "Failed to open iOS database directory: errno=$errno" }
                val canonicalDb = canonicalPathOfFd(dbFd)
                val dbStamp = fstatChecked(dbFd)
                requireOwnedDirectory(dbStamp, uid)
                check(dbStamp.device == rootStamp.device)

                fsyncChecked(dbFd)
                fsyncChecked(rootFd)
                val ns = IosSelfOwnedOriginalNamespace(
                    expectedTarget = expectedTarget,
                    composition = composition,
                    boot = boot,
                    rootPath = canonicalRoot,
                    databaseDirectoryPathValue = canonicalDb,
                    lockFilePath = lockPath,
                    rootStamp = rootStamp,
                    lockStamp = lockStamp,
                    databaseStamp = dbStamp,
                    volumeId = volumeId,
                    rootFd = rootFd,
                    lockFd = lockFd,
                    databaseFd = dbFd,
                    createdThisLifetime = true,
                )
                ns.assertContinuity()
                return ns
            } catch (failure: Throwable) {
                if (dbFd >= 0) runCatching { closeChecked(dbFd) }
                if (lockFd >= 0) runCatching { flock(lockFd, LOCK_UN); closeChecked(lockFd) }
                runCatching { closeChecked(rootFd) }
                throw failure
            }
        }

        /**
         * Opens an already-established iOS original namespace without ever creating, repairing,
         * or replacing any missing directory, lock, or backup-exclusion flag.
         */
        public fun openExisting(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            composition: SelfOwnedIosCompositionNamespaceV1,
            baseContainerPath: String? = null,
            requirePhysicalDeviceIdentity: Boolean = true,
        ): IosSelfOwnedOriginalNamespace {
            if (requirePhysicalDeviceIdentity) {
                val accepted = IosInstalledApplicationIdentity.acceptActiveAppTargetBinding(expectedTarget)
                check(accepted is SelfOwnedInstalledIdentityResultV2.Data) {
                    "iOS active-app identity refused before namespace open: $accepted"
                }
            }
            val boot = IosOriginalBootSession.observe()
            val containerBase = baseContainerPath ?: defaultApplicationSupportRoot()
            val rootPathRaw = "$containerBase/$ROOT_FOLDER/${composition.directoryLabel}"
            val rootFd = openNoFollow(rootPathRaw, O_RDONLY or O_DIRECTORY)
            check(rootFd >= 0) { "Existing iOS original namespace is unavailable: errno=$errno" }
            var lockFd = -1
            var dbFd = -1
            try {
                val canonicalRoot = canonicalPathOfFd(rootFd)
                val uid = geteuid().toInt()
                val rootStamp = fstatChecked(rootFd)
                requireOwnedDirectory(rootStamp, uid)
                val volumeId = observeLocalVolumeId(rootFd)

                val lockPath = "$canonicalRoot/$LOCK_FILE"
                lockFd = openNoFollow(lockPath, O_RDWR)
                check(lockFd >= 0) { "Existing iOS namespace lock file is unavailable: errno=$errno" }
                check(flock(lockFd, LOCK_EX or LOCK_NB) == 0) { "iOS namespace lock is already held" }
                val lockStamp = fstatChecked(lockFd)
                requireOwnedRegularFile(lockStamp, uid, rootStamp.device, 0, allowEmpty = true)

                val dbPathRaw = "$canonicalRoot/$DATABASE_DIR"
                dbFd = openNoFollow(dbPathRaw, O_RDONLY or O_DIRECTORY)
                check(dbFd >= 0) { "Existing iOS database directory is unavailable: errno=$errno" }
                val canonicalDb = canonicalPathOfFd(dbFd)
                val dbStamp = fstatChecked(dbFd)
                requireOwnedDirectory(dbStamp, uid)
                check(dbStamp.device == rootStamp.device)

                val ns = IosSelfOwnedOriginalNamespace(
                    expectedTarget = expectedTarget,
                    composition = composition,
                    boot = boot,
                    rootPath = canonicalRoot,
                    databaseDirectoryPathValue = canonicalDb,
                    lockFilePath = lockPath,
                    rootStamp = rootStamp,
                    lockStamp = lockStamp,
                    databaseStamp = dbStamp,
                    volumeId = volumeId,
                    rootFd = rootFd,
                    lockFd = lockFd,
                    databaseFd = dbFd,
                    createdThisLifetime = false,
                )
                ns.assertContinuity()
                return ns
            } catch (failure: Throwable) {
                if (dbFd >= 0) runCatching { closeChecked(dbFd) }
                if (lockFd >= 0) runCatching { flock(lockFd, LOCK_UN); closeChecked(lockFd) }
                runCatching { closeChecked(rootFd) }
                throw failure
            }
        }

        private fun defaultApplicationSupportRoot(): String = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val url = NSFileManager.defaultManager.URLForDirectory(
                directory = NSApplicationSupportDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = true,
                error = error.ptr,
            ) ?: error("iOS Application Support directory unavailable: ${error.value?.localizedDescription}")
            checkNotNull(url.path) { "iOS Application Support path unavailable" }.trimEnd('/')
        }

        private fun ensureDirectoryExistsPrivate(path: String) {
            val rc = mkdir(path, 0x1c0.convert())
            if (rc != 0) check(errno == EEXIST) { "Failed to prepare private parent directory: errno=$errno" }
        }

        private fun applyFileProtectionAndNoBackup(path: String) = memScoped {
            val url = NSURL.fileURLWithPath(path)
            val err = alloc<ObjCObjectVar<NSError?>>()
            check(url.setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = err.ptr)) {
                "Failed to set NSURLIsExcludedFromBackupKey: ${err.value?.localizedDescription}"
            }
            val protectionKey = checkNotNull(NSFileProtectionKey)
            val protectionValue = checkNotNull(NSFileProtectionCompleteUntilFirstUserAuthentication)
            val attrs = mapOf<Any?, Any>(protectionKey to protectionValue)
            // Best-effort on simulator where Data Protection class attributes may be ignored by host macOS FS.
            NSFileManager.defaultManager.setAttributes(attrs, ofItemAtPath = path, error = null)
        }

        private fun isBackupExcluded(path: String): Boolean = memScoped {
            val url = NSURL.fileURLWithPath(path)
            val value = alloc<ObjCObjectVar<Any?>>()
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (!url.getResourceValue(value.ptr, forKey = NSURLIsExcludedFromBackupKey, error = err.ptr)) return false
            (value.value as? NSNumber)?.boolValue == true
        }

        private fun requireSafeFileName(name: String) {
            require(name.length in 1..64 && !name.startsWith(".") && '/' !in name && '\\' !in name &&
                name.all { it.code in 0x21..0x7e }) { "Invalid iOS private file name" }
        }

        private fun openNoFollow(path: String, flags: Int): Int {
            while (true) {
                val fd = open(path, flags or O_NOFOLLOW)
                if (fd >= 0 || errno != EINTR) return fd
            }
        }

        private fun openCreatePrivateExclusive(path: String): Int {
            while (true) {
                val fd = open(path, O_RDWR or O_CREAT or O_EXCL or O_NOFOLLOW, 0x180)
                if (fd >= 0) return fd
                if (errno != EINTR) error("Failed to create private iOS file: errno=$errno")
            }
        }

        private fun closeChecked(fd: Int) {
            while (true) {
                if (close(fd) == 0) return
                if (errno != EINTR) error("Failed to close iOS file descriptor: errno=$errno")
            }
        }

        private fun fsyncChecked(fd: Int) {
            while (true) {
                if (fsync(fd) == 0) return
                if (errno != EINTR) error("iOS fsync failed: errno=$errno")
            }
        }

        private fun writeAll(fd: Int, bytes: ByteArray) {
            var offset = 0
            bytes.usePinned { pinned ->
                while (offset < bytes.size) {
                    val wrote = pwrite(fd, pinned.addressOf(offset), (bytes.size - offset).convert(), offset.toLong())
                    if (wrote < 0) {
                        if (errno == EINTR) continue
                        error("iOS pwrite failed: errno=$errno")
                    }
                    check(wrote > 0) { "iOS pwrite made no progress" }
                    offset += wrote.toInt()
                }
            }
        }

        private fun readExact(fd: Int, length: Int): ByteArray {
            if (length == 0) return ByteArray(0)
            val result = ByteArray(length)
            var offset = 0
            result.usePinned { pinned ->
                while (offset < length) {
                    val read = pread(fd, pinned.addressOf(offset), (length - offset).convert(), offset.toLong())
                    if (read < 0) {
                        if (errno == EINTR) continue
                        result.fill(0)
                        error("iOS pread failed: errno=$errno")
                    }
                    if (read == 0L) {
                        result.fill(0)
                        error("Unexpected EOF reading iOS private file")
                    }
                    offset += read.toInt()
                }
            }
            return result
        }

        private fun fstatChecked(fd: Int): PosixStamp = memScoped {
            val st = alloc<stat>()
            check(fstat(fd, st.ptr) == 0) { "iOS fstat failed: errno=$errno" }
            PosixStamp(
                device = st.st_dev.toLong(),
                inode = st.st_ino.toLong(),
                mode = st.st_mode.toInt(),
                uid = st.st_uid.toInt(),
                links = st.st_nlink.toLong(),
                size = st.st_size,
            )
        }

        private fun sameDirectoryIdentity(current: PosixStamp, expected: PosixStamp): Boolean =
            (current.mode and S_IFMT) == S_IFDIR &&
                current.device == expected.device &&
                current.inode == expected.inode &&
                current.mode == expected.mode &&
                current.uid == expected.uid

        private fun requireOwnedDirectory(st: PosixStamp, expectedUid: Int) {
            check((st.mode and S_IFMT) == S_IFDIR) { "iOS path is not a directory" }
            check(st.uid == expectedUid) { "iOS directory owner mismatch" }
            check((st.mode and 0x03f) == 0) { "iOS directory must not be group/world accessible" }
        }

        private fun requireOwnedRegularFile(
            st: PosixStamp,
            expectedUid: Int,
            expectedDevice: Long,
            maxBytes: Int,
            allowEmpty: Boolean = false,
        ) {
            check((st.mode and S_IFMT) == S_IFREG) { "iOS path is not a regular file" }
            check(st.uid == expectedUid && st.device == expectedDevice) { "iOS file ownership/device mismatch" }
            check(st.links == 1L) { "iOS private file must not have hard links" }
            check((st.mode and 0x03f) == 0) { "iOS private file must not be group/world accessible" }
            check(st.size in (if (allowEmpty) 0L else 1L)..maxBytes.toLong()) { "iOS private file size out of bounds" }
        }

        private fun canonicalPathOfFd(fd: Int): String = memScoped {
            val buf = ByteArray(MAXPATHLEN + 1)
            val rc = buf.usePinned { pinned -> fcntl(fd, F_GETPATH, pinned.addressOf(0)) }
            check(rc == 0) { "iOS F_GETPATH failed: errno=$errno" }
            val end = buf.indexOf(0.toByte())
            check(end in 1..SelfOwnedIosNativeProfileV1.MAXIMUM_PATH_BYTES) { "Invalid canonical iOS path" }
            buf.decodeToString(0, end)
        }

        private fun observeLocalVolumeId(fd: Int): String = memScoped {
            val canonical = canonicalPathOfFd(fd)
            val url = NSURL.fileURLWithPath(canonical)
            val isLocalVar = alloc<ObjCObjectVar<Any?>>()
            val err = alloc<ObjCObjectVar<NSError?>>()
            check(url.getResourceValue(isLocalVar.ptr, forKey = NSURLVolumeIsLocalKey, error = err.ptr)) {
                "iOS volume locality check failed: ${err.value?.localizedDescription}"
            }
            check((isLocalVar.value as? NSNumber)?.boolValue == true) {
                "iOS custody volume must be local (non-network)"
            }
            val uuidVar = alloc<ObjCObjectVar<Any?>>()
            val volumeToken = if (url.getResourceValue(uuidVar.ptr, forKey = NSURLVolumeUUIDStringKey, error = err.ptr)) {
                (uuidVar.value as? String)?.trim()?.lowercase()?.filter { it.code in 0x21..0x7e }?.takeIf { it.isNotEmpty() }
            } else null
            val fallbackToken = volumeToken ?: run {
                val volumeIdVar = alloc<ObjCObjectVar<Any?>>()
                if (url.getResourceValue(volumeIdVar.ptr, forKey = NSURLVolumeIdentifierKey, error = err.ptr)) {
                    when (val raw = volumeIdVar.value) {
                        is NSData -> {
                            val len = raw.length.toInt().coerceAtMost(32)
                            val ptr = raw.bytes?.reinterpret<ByteVar>()
                            if (len > 0 && ptr != null) {
                                buildString(len * 2) {
                                    for (idx in 0 until len) {
                                        val b = ptr[idx].toInt() and 0xff
                                        append("0123456789abcdef"[b ushr 4])
                                        append("0123456789abcdef"[b and 0x0f])
                                    }
                                }
                            } else null
                        }
                        else -> raw?.toString()?.filter { it.code in 0x21..0x7e }?.take(64)
                    }?.takeIf { it.isNotEmpty() }
                } else null
            }
            val st = fstatChecked(fd)
            "apfs-local-${st.device}-${fallbackToken ?: "dev"}".take(128)
        }
    }

    private data class PosixStamp(
        val device: Long,
        val inode: Long,
        val mode: Int,
        val uid: Int,
        val links: Long,
        val size: Long,
    )
}
