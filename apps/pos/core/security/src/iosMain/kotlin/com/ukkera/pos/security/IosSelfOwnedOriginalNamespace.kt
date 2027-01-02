package com.ukkera.pos.security

import kotlinx.cinterop.ByteVar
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
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSNumber
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSURL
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
 * Concrete production iPhone/iPad original-target namespace and private storage primitive
 * (E3-028 / #248, #462).
 *
 * Production acquisition unconditionally requires OS-verified active-app target admission via
 * [IosInstalledApplicationIdentity.acceptActiveAppTargetBinding] and binds exclusively to the
 * genuine OS-selected `Application Support` container. Simulator-only testing fixtures live in
 * the separate internal [IosSimulatorFixtureNamespace] type and cannot produce or substitute for
 * an [IosSelfOwnedOriginalNamespace].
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
    public val installedTargetBinding: SelfOwnedIosInstalledTargetBindingV1,
    private val lease: IosPrivateNamespaceLease,
) : AutoCloseable {
    public val createdThisLifetime: Boolean
        get() = lease.createdThisLifetime

    /** Actual local iOS private-container namespace facts; grants no key, history, or Master authority. */
    public fun identity(): SelfOwnedIosNamespaceV1 = lease.identity()

    /** Freshly observed Darwin boot-session DATA; grants no original authority. */
    public fun bootSession(): SelfOwnedIosBootSessionV1 = lease.bootSession()

    /** The fixed database directory path owned by this active lease. */
    public fun databaseDirectoryPath(): String = lease.databaseDirectoryPath()

    /** The fixed root directory path owned by this active lease. */
    public fun namespaceRootPath(): String = lease.namespaceRootPath()

    /** Reads one named private file with O_NOFOLLOW + continuity bracketing, or null if absent. */
    public fun readFile(name: String, maximumBytes: Int): ByteArray? =
        lease.readFile(name, maximumBytes)

    /**
     * Atomically writes and verifies one private file: create exclusive temp -> write -> fsync ->
     * readback compare -> rename -> fsync(dir) -> verify post-rename identity & backup exclusion.
     */
    public fun replaceFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.replaceFileAtomic(name, bytes, maximumBytes)
    }

    /** Deletes one named file if present and fsyncs the owning directory. */
    public fun deleteFileIfPresent(name: String) {
        lease.deleteFileIfPresent(name)
    }

    /** Lists regular filenames in this private namespace matching [prefix] (sorted ascending). */
    public fun listFileNames(prefix: String = ""): List<String> = lease.listFileNames(prefix)

    /** Creates one exclusive immutable file (O_CREAT|O_EXCL|O_NOFOLLOW), fsyncs file + directory, and verifies readback. */
    public fun createExclusiveFile(name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.createExclusiveFile(name, bytes, maximumBytes)
    }

    /** Reads one per-owner encrypted Client journal file up to [SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES] (#438, #439). */
    public fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
        lease.readJournalFile(journalScope, name, maximumBytes)

    /** Atomically writes one per-owner encrypted Client journal file (#438, #439). */
    public fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
    }

    /** Creates one exclusive immutable per-owner encrypted Client journal archive file (#438, #439). */
    public fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
    }

    /** Lists regular filenames in one per-owner Client journal scope matching [prefix] (sorted ascending) (#439). */
    public fun listJournalFileNames(journalScope: String, prefix: String = ""): List<String> =
        lease.listJournalFileNames(journalScope, prefix)

    /** Deletes one per-owner Client journal archive file if present and fsyncs its scope directory (#692). */
    public fun deleteJournalFileIfPresent(journalScope: String, name: String) {
        lease.deleteJournalFileIfPresent(journalScope, name)
    }

    /** Reads a legacy slot-root encrypted Client journal file up to [SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES] (#438, #439). */
    public fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
        lease.readLegacyRootJournalFile(name, maximumBytes)

    /** Atomically replaces an existing legacy slot-root encrypted Client journal file (#438, #439). */
    public fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
    }

    /** Creates one exclusive archive file in a legacy slot-root Client journal (#438, #439). */
    public fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
    }

    /** Lists legacy slot-root Client journal archive filenames matching [prefix] (#438, #439). */
    public fun listLegacyRootJournalFileNames(prefix: String = IosPrivateNamespaceLease.LEGACY_INTENT_ARCHIVE_PREFIX): List<String> =
        lease.listLegacyRootJournalFileNames(prefix)

    /** Deletes one legacy slot-root Client journal archive file if present and fsyncs the root directory (#692). */
    public fun deleteLegacyRootJournalFileIfPresent(name: String) {
        lease.deleteLegacyRootJournalFileIfPresent(name)
    }

    /** Brackets boot continuity, descriptor inodes, uid, volume, backup exclusion, and observed Data Protection (#443). */
    public fun assertContinuity() {
        lease.assertContinuity()
    }

    /** Brackets a synchronous frame with full uncached continuity at entry and exit. */
    public fun <T> withContinuityBracket(block: () -> T): T = lease.withContinuityBracket(block)

    /** Applies and verifies backup exclusion + iOS Data Protection on an owned database file inside [databaseDirectoryPath] (#443). */
    public fun applyAndVerifyDatabaseFileProtection(path: String) {
        lease.applyAndVerifyDatabaseFileProtection(path)
    }

    /** Verifies backup exclusion + observed iOS Data Protection on an existing database file without modifying it (#443). */
    public fun verifyExistingDatabaseFileProtection(path: String) {
        lease.verifyExistingDatabaseFileProtection(path)
    }

    override fun close() {
        lease.close()
    }

    override fun toString(): String = "IosSelfOwnedOriginalNamespace([REDACTED])"

    public companion object {
        /**
         * Explicit initial creation inside the genuine OS-selected `Application Support` container.
         * Unconditionally verifies installed active-app identity via
         * [IosInstalledApplicationIdentity.acceptActiveAppTargetBinding], creates private 0700
         * directories, applies `NSURLIsExcludedFromBackupKey`, assigns and verifies observed
         * `NSFileProtectionCompleteUntilFirstUserAuthentication` (#443), acquires exclusive `flock`,
         * and fsyncs all created objects. Fails closed if identity observation is refused,
         * file protection cannot be assigned/observed, or any remnant already exists.
         */
        public fun createNew(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            composition: SelfOwnedIosCompositionNamespaceV1,
        ): IosSelfOwnedOriginalNamespace {
            val accepted = IosInstalledApplicationIdentity.acceptActiveAppTargetBinding(expectedTarget)
            check(accepted is SelfOwnedInstalledIdentityResultV2.Data) {
                "iOS active-app identity refused before namespace creation: $accepted"
            }
            val lease = IosPrivateNamespaceLease.createNew(
                expectedTarget = expectedTarget,
                composition = composition,
                containerBase = IosPrivateNamespaceLease.defaultApplicationSupportRoot(),
                requireObservedFileProtection = true,
            )
            return IosSelfOwnedOriginalNamespace(accepted.value, lease)
        }

        /**
         * Opens an already-established production iOS original namespace inside the genuine
         * OS-selected `Application Support` container after unconditionally verifying installed
         * active-app identity. Never creates, repairs, or replaces any missing directory, lock,
         * backup-exclusion flag, or Data Protection attribute; refuses missing or mismatched
         * `NSFileProtectionCompleteUntilFirstUserAuthentication` without claiming custody (#443).
         */
        public fun openExisting(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            composition: SelfOwnedIosCompositionNamespaceV1,
        ): IosSelfOwnedOriginalNamespace {
            val accepted = IosInstalledApplicationIdentity.acceptActiveAppTargetBinding(expectedTarget)
            check(accepted is SelfOwnedInstalledIdentityResultV2.Data) {
                "iOS active-app identity refused before namespace open: $accepted"
            }
            val lease = IosPrivateNamespaceLease.openExisting(
                expectedTarget = expectedTarget,
                composition = composition,
                containerBase = IosPrivateNamespaceLease.defaultApplicationSupportRoot(),
                requireObservedFileProtection = true,
            )
            return IosSelfOwnedOriginalNamespace(accepted.value, lease)
        }
    }
}

/**
 * Native boundary for assigning and reading back iOS Data Protection file attributes (#443).
 * Production always uses [NsFileManagerFileProtectionAdapter]; tests may supply a native-boundary
 * adapter to exercise refused assignment, missing attributes, or mismatched protection classes.
 */
@OptIn(ExperimentalForeignApi::class)
internal interface IosFileProtectionAdapter {
    fun setProtection(path: String, protectionClass: String): Pair<Boolean, String?>
    fun observeProtection(path: String): String?
}

@OptIn(ExperimentalForeignApi::class)
internal object NsFileManagerFileProtectionAdapter : IosFileProtectionAdapter {
    override fun setProtection(path: String, protectionClass: String): Pair<Boolean, String?> = memScoped {
        val protectionKey = checkNotNull(NSFileProtectionKey) { "NSFileProtectionKey unavailable" }
        val err = alloc<ObjCObjectVar<NSError?>>()
        err.value = null
        val ok = NSFileManager.defaultManager.setAttributes(
            attributes = mapOf<Any?, Any>(protectionKey to protectionClass),
            ofItemAtPath = path,
            error = err.ptr,
        )
        ok to err.value?.localizedDescription
    }

    override fun observeProtection(path: String): String? = memScoped {
        val protectionKey = checkNotNull(NSFileProtectionKey) { "NSFileProtectionKey unavailable" }
        val err = alloc<ObjCObjectVar<NSError?>>()
        err.value = null
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = err.ptr) ?: return null
        attrs[protectionKey] as? String
    }
}

/**
 * Shared internal POSIX/APFS private-namespace lease implementation owned by either
 * [IosSelfOwnedOriginalNamespace] (production) or [IosSimulatorFixtureNamespace] (simulator tests).
 *
 * Serializes lifecycle and continuity checks under [lifecycleLock] so concurrent Room and journal
 * callers share one lease safely while preserving all fail-closed invariants (#443, #465, #466).
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosPrivateNamespaceLease private constructor(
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
    val createdThisLifetime: Boolean,
    private val requireObservedFileProtection: Boolean,
    private val fileProtectionAdapter: IosFileProtectionAdapter,
) : AutoCloseable {
    private enum class Phase { OPEN, CLOSING, CLOSED, UNCERTAIN }

    private val lifecycleLock: NSRecursiveLock = NSRecursiveLock()
    private var phase: Phase = Phase.OPEN
    private var continuityBracketDepth: Int = 0

    private inline fun <T> withLifecycleLock(block: () -> T): T {
        lifecycleLock.lock()
        return try {
            block()
        } finally {
            lifecycleLock.unlock()
        }
    }

    fun <T> withContinuityBracket(block: () -> T): T = withLifecycleLock {
        if (continuityBracketDepth > 0) {
            check(phase == Phase.OPEN) { "iOS original namespace is not open" }
            boot.elapsedMillis()
            return@withLifecycleLock block()
        }
        assertContinuityUncached()
        continuityBracketDepth = 1
        try {
            val result = block()
            assertContinuityUncached()
            result
        } finally {
            continuityBracketDepth = 0
        }
    }

    fun identity(): SelfOwnedIosNamespaceV1 = withLifecycleLock {
        assertContinuity()
        SelfOwnedIosNamespaceV1(
            canonicalPath = rootPath,
            uid = rootStamp.uid,
            volumeId = volumeId,
            directoryInode = rootStamp.inode,
            lockInode = lockStamp.inode,
            databaseDirectoryInode = databaseStamp.inode,
            backupExcluded = true,
            fileProtection = if (requireObservedFileProtection) {
                SelfOwnedIosFileProtectionStatusV1.OBSERVED_COMPLETE_UNTIL_FIRST_USER_AUTHENTICATION
            } else {
                SelfOwnedIosFileProtectionStatusV1.SIMULATOR_UNENFORCED_HOST_FILESYSTEM
            },
        )
    }

    fun bootSession(): SelfOwnedIosBootSessionV1 = withLifecycleLock {
        assertContinuity()
        boot.identity
    }

    fun databaseDirectoryPath(): String = withLifecycleLock {
        assertContinuity()
        databaseDirectoryPathValue
    }

    fun namespaceRootPath(): String = withLifecycleLock {
        assertContinuity()
        rootPath
    }

    fun readFile(name: String, maximumBytes: Int): ByteArray? = withLifecycleLock {
        require(maximumBytes in 1..SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        readFileFromDirectory(rootPath, name, maximumBytes)
    }

    fun replaceFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) = withLifecycleLock {
        require(maximumBytes in 1..SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        replaceFileAtomicInDirectory(rootPath, rootFd, name, bytes, maximumBytes)
    }

    fun deleteFileIfPresent(name: String) = withLifecycleLock {
        requireSafeFileName(name)
        assertContinuity()
        val destPath = "$rootPath/$name"
        if (unlink(destPath) != 0) {
            check(errno == ENOENT) { "iOS private file delete failed: errno=$errno" }
        }
        fsyncChecked(rootFd)
        assertContinuity()
    }

    fun listFileNames(prefix: String = ""): List<String> = withLifecycleLock {
        assertContinuity()
        val entries = listRegularNamesInDirectory(rootPath, prefix)
        assertContinuity()
        entries
    }

    fun createExclusiveFile(name: String, bytes: ByteArray, maximumBytes: Int) = withLifecycleLock {
        require(maximumBytes in 1..SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        createExclusiveFileInDirectory(rootPath, rootFd, name, bytes, maximumBytes)
    }

    fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? = withContinuityBracket {
        requireSafeJournalScope(journalScope)
        require(maximumBytes in 1..SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES)
        val scopeDirFd = openExistingJournalScopeDir(journalScope)
        if (scopeDirFd < 0) return@withContinuityBracket null
        try {
            val scopePath = "$rootPath/$JOURNALS_DIR/$journalScope"
            readFileFromDirectory(scopePath, name, maximumBytes)
        } finally {
            closeChecked(scopeDirFd)
        }
    }

    fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) = withContinuityBracket {
        requireSafeJournalScope(journalScope)
        require(maximumBytes in 1..SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES)
        val scopeDirFd = ensureJournalScopeDir(journalScope)
        try {
            val scopePath = "$rootPath/$JOURNALS_DIR/$journalScope"
            replaceFileAtomicInDirectory(scopePath, scopeDirFd, name, bytes, maximumBytes)
        } finally {
            closeChecked(scopeDirFd)
        }
    }

    fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) = withContinuityBracket {
        requireSafeJournalScope(journalScope)
        require(maximumBytes in 1..SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES)
        val scopeDirFd = ensureJournalScopeDir(journalScope)
        try {
            val scopePath = "$rootPath/$JOURNALS_DIR/$journalScope"
            createExclusiveFileInDirectory(scopePath, scopeDirFd, name, bytes, maximumBytes)
        } finally {
            closeChecked(scopeDirFd)
        }
    }

    fun listJournalFileNames(journalScope: String, prefix: String = ""): List<String> = withContinuityBracket {
        requireSafeJournalScope(journalScope)
        val scopeDirFd = openExistingJournalScopeDir(journalScope)
        if (scopeDirFd < 0) return@withContinuityBracket emptyList()
        try {
            val scopePath = "$rootPath/$JOURNALS_DIR/$journalScope"
            listRegularNamesInDirectory(scopePath, prefix)
        } finally {
            closeChecked(scopeDirFd)
        }
    }

    fun deleteJournalFileIfPresent(journalScope: String, name: String) = withContinuityBracket {
        requireSafeJournalScope(journalScope)
        requireSafeFileName(name)
        val scopeDirFd = openExistingJournalScopeDir(journalScope)
        if (scopeDirFd < 0) return@withContinuityBracket
        try {
            val destPath = "$rootPath/$JOURNALS_DIR/$journalScope/$name"
            if (unlink(destPath) != 0) {
                check(errno == ENOENT) { "iOS per-owner journal file delete failed: errno=$errno" }
            }
            fsyncChecked(scopeDirFd)
        } finally {
            closeChecked(scopeDirFd)
        }
    }

    fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? = withLifecycleLock {
        val allowedMax = legacyRootJournalMaximumBytes(name)
        require(maximumBytes in 1..allowedMax) {
            "Legacy iOS root journal read limit $maximumBytes exceeds allowed ceiling $allowedMax for $name"
        }
        readFileFromDirectory(rootPath, name, maximumBytes)
    }

    fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) = withLifecycleLock {
        val allowedMax = legacyRootJournalMaximumBytes(name)
        require(maximumBytes in 1..allowedMax) {
            "Legacy iOS root journal write limit $maximumBytes exceeds allowed ceiling $allowedMax for $name"
        }
        replaceFileAtomicInDirectory(rootPath, rootFd, name, bytes, maximumBytes)
    }

    fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) = withLifecycleLock {
        val allowedMax = legacyRootJournalMaximumBytes(name)
        require(maximumBytes in 1..allowedMax) {
            "Legacy iOS root journal exclusive-create limit $maximumBytes exceeds allowed ceiling $allowedMax for $name"
        }
        createExclusiveFileInDirectory(rootPath, rootFd, name, bytes, maximumBytes)
    }

    fun listLegacyRootJournalFileNames(prefix: String = LEGACY_INTENT_ARCHIVE_PREFIX): List<String> {
        require(prefix == LEGACY_INTENT_ARCHIVE_PREFIX || prefix == LEGACY_INTENT_SEGMENT_PREFIX) {
            "Legacy iOS root journal listing is restricted to canonical intent archive/segment prefixes"
        }
        return listFileNames(prefix)
    }

    fun deleteLegacyRootJournalFileIfPresent(name: String) {
        withLifecycleLock {
            requireSafeFileName(name)
            val isArchive = name.startsWith(LEGACY_INTENT_ARCHIVE_PREFIX) && name.endsWith(LEGACY_INTENT_ARCHIVE_SUFFIX)
            val isSegment = name.startsWith(LEGACY_INTENT_SEGMENT_PREFIX) && name.endsWith(LEGACY_INTENT_SEGMENT_SUFFIX)
            require(isArchive || isSegment) {
                "Legacy iOS root journal delete is restricted to loose intent archives and sealed intent segments"
            }
            legacyRootJournalMaximumBytes(name)
            deleteFileIfPresent(name)
        }
    }

    private fun openExistingJournalScopeDir(journalScope: String): Int {
        val journalsPath = "$rootPath/$JOURNALS_DIR"
        val journalsFd = openNoFollow(journalsPath, O_RDONLY or O_DIRECTORY)
        if (journalsFd < 0) {
            check(errno == ENOENT) { "iOS journals root directory unavailable: errno=$errno" }
            return -1
        }
        try {
            verifyOwnedSubdirectory(journalsFd, journalsPath)
            val scopePath = "$journalsPath/$journalScope"
            val scopeFd = openNoFollow(scopePath, O_RDONLY or O_DIRECTORY)
            if (scopeFd < 0) {
                check(errno == ENOENT) { "iOS per-owner journal directory unavailable: errno=$errno" }
                return -1
            }
            try {
                verifyOwnedSubdirectory(scopeFd, scopePath)
                return scopeFd
            } catch (failure: Throwable) {
                try { closeChecked(scopeFd) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
                throw failure
            }
        } finally {
            closeChecked(journalsFd)
        }
    }

    private fun ensureJournalScopeDir(journalScope: String): Int {
        val journalsPath = "$rootPath/$JOURNALS_DIR"
        var createdJournals = false
        val journalsMkdirRc = mkdir(journalsPath, 0x1c0.convert())
        if (journalsMkdirRc == 0) {
            createdJournals = true
            applyFileProtectionAndNoBackup(journalsPath, requireObservedFileProtection, fileProtectionAdapter)
        } else {
            check(errno == EEXIST) { "Failed to create iOS journals directory: errno=$errno" }
        }
        val journalsFd = openNoFollow(journalsPath, O_RDONLY or O_DIRECTORY)
        check(journalsFd >= 0) { "Failed to open iOS journals directory: errno=$errno" }
        try {
            verifyOwnedSubdirectory(journalsFd, journalsPath)
            if (createdJournals) {
                fsyncChecked(journalsFd)
                fsyncChecked(rootFd)
            }
            val scopePath = "$journalsPath/$journalScope"
            var createdScope = false
            val scopeMkdirRc = mkdir(scopePath, 0x1c0.convert())
            if (scopeMkdirRc == 0) {
                createdScope = true
                applyFileProtectionAndNoBackup(scopePath, requireObservedFileProtection, fileProtectionAdapter)
            } else {
                check(errno == EEXIST) { "Failed to create iOS per-owner journal directory: errno=$errno" }
            }
            val scopeFd = openNoFollow(scopePath, O_RDONLY or O_DIRECTORY)
            check(scopeFd >= 0) { "Failed to open iOS per-owner journal directory: errno=$errno" }
            try {
                verifyOwnedSubdirectory(scopeFd, scopePath)
                if (createdScope) {
                    fsyncChecked(scopeFd)
                    fsyncChecked(journalsFd)
                }
                return scopeFd
            } catch (failure: Throwable) {
                try { closeChecked(scopeFd) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
                throw failure
            }
        } finally {
            closeChecked(journalsFd)
        }
    }

    private fun verifyOwnedSubdirectory(dirFd: Int, expectedPath: String) {
        val st = fstatChecked(dirFd)
        requireOwnedDirectory(st, rootStamp.uid)
        check(st.device == rootStamp.device) { "iOS journal subdirectory crossed filesystem boundary" }
        check(canonicalPathOfFd(dirFd) == expectedPath) { "iOS journal subdirectory canonical path moved" }
        check(isBackupExcluded(expectedPath)) { "iOS journal subdirectory backup exclusion was cleared" }
        verifyObservedFileProtection(expectedPath, requireObservedFileProtection, fileProtectionAdapter)
    }

    private fun readFileFromDirectory(directoryPath: String, name: String, maximumBytes: Int): ByteArray? {
        requireSafeFileName(name)
        assertContinuity()
        val path = "$directoryPath/$name"
        val fd = openNoFollow(path, O_RDONLY)
        if (fd < 0) {
            check(errno == ENOENT) { "iOS private file unavailable: errno=$errno" }
            assertContinuity()
            return null
        }
        return try {
            val st = fstatChecked(fd)
            requireOwnedRegularFile(st, rootStamp.uid, rootStamp.device, maximumBytes)
            check(isBackupExcluded(path)) { "iOS private file backup exclusion was cleared" }
            verifyObservedFileProtection(path, requireObservedFileProtection, fileProtectionAdapter)
            val bytes = readExact(fd, st.size.toInt())
            assertContinuity()
            bytes
        } finally {
            closeChecked(fd)
        }
    }

    private fun replaceFileAtomicInDirectory(
        directoryPath: String,
        directoryFd: Int,
        name: String,
        bytes: ByteArray,
        maximumBytes: Int,
    ) {
        requireSafeFileName(name)
        require(bytes.size in 1..maximumBytes)
        assertContinuity()
        val tempPath = "$directoryPath/.$name.pending"
        val destPath = "$directoryPath/$name"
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
            applyFileProtectionAndNoBackup(tempPath, requireObservedFileProtection, fileProtectionAdapter)
        } catch (failure: Throwable) {
            try { closeChecked(tempFd) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
            try { unlink(tempPath) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
            throw failure
        }
        closeChecked(tempFd)
        check(rename(tempPath, destPath) == 0) { "iOS atomic rename failed: errno=$errno" }
        fsyncChecked(directoryFd)
        // Re-verify post-rename file identity, content, backup exclusion, and Data Protection class (#443).
        val verifyFd = openNoFollow(destPath, O_RDONLY)
        check(verifyFd >= 0) { "iOS post-rename verification open failed" }
        try {
            val after = fstatChecked(verifyFd)
            check(after.device == writtenStamp.device && after.inode == writtenStamp.inode && after.size == bytes.size.toLong())
            check(isBackupExcluded(destPath)) { "iOS post-rename backup exclusion was cleared" }
            verifyObservedFileProtection(destPath, requireObservedFileProtection, fileProtectionAdapter)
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

    private fun createExclusiveFileInDirectory(
        directoryPath: String,
        directoryFd: Int,
        name: String,
        bytes: ByteArray,
        maximumBytes: Int,
    ) {
        requireSafeFileName(name)
        require(bytes.size in 1..maximumBytes)
        assertContinuity()
        val destPath = "$directoryPath/$name"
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
            applyFileProtectionAndNoBackup(destPath, requireObservedFileProtection, fileProtectionAdapter)
        } catch (failure: Throwable) {
            try { closeChecked(fd) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
            try { unlink(destPath) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
            throw failure
        }
        closeChecked(fd)
        fsyncChecked(directoryFd)
        check(isBackupExcluded(destPath)) { "iOS exclusive file backup exclusion was cleared" }
        verifyObservedFileProtection(destPath, requireObservedFileProtection, fileProtectionAdapter)
        assertContinuity()
    }

    private fun listRegularNamesInDirectory(directoryPath: String, prefix: String): List<String> =
        NSFileManager.defaultManager.contentsOfDirectoryAtPath(directoryPath, error = null)
            ?.mapNotNull { it as? String }
            ?.filter { it.startsWith(prefix) && !it.startsWith(".") }
            ?.sorted()
            ?: error("iOS private namespace directory listing unavailable")

    fun applyAndVerifyDatabaseFileProtection(path: String) = withLifecycleLock {
        assertContinuity()
        check(path.startsWith("$databaseDirectoryPathValue/") && '/' !in path.removePrefix("$databaseDirectoryPathValue/")) {
            "Refusing database file protection outside owned iOS database directory"
        }
        applyFileProtectionAndNoBackup(path, requireObservedFileProtection, fileProtectionAdapter)
    }

    fun verifyExistingDatabaseFileProtection(path: String) = withLifecycleLock {
        assertContinuity()
        check(path.startsWith("$databaseDirectoryPathValue/") && '/' !in path.removePrefix("$databaseDirectoryPathValue/")) {
            "Refusing database file protection check outside owned iOS database directory"
        }
        check(isBackupExcluded(path)) { "Existing iOS database file backup exclusion was cleared" }
        verifyObservedFileProtection(path, requireObservedFileProtection, fileProtectionAdapter)
    }

    fun assertContinuity() = withLifecycleLock {
        check(phase == Phase.OPEN) { "iOS original namespace is not open" }
        if (continuityBracketDepth > 0) {
            boot.elapsedMillis()
            return@withLifecycleLock
        }
        assertContinuityUncached()
    }

    private fun assertContinuityUncached() {
        check(phase == Phase.OPEN) { "iOS original namespace is not open" }
        boot.elapsedMillis()
        val currentUid = geteuid().toInt()
        check(currentUid == rootStamp.uid) { "iOS process uid changed" }
        check(sameDirectoryIdentity(fstatChecked(rootFd), rootStamp)) { "iOS root directory identity changed" }
        check(fstatChecked(lockFd) == lockStamp) { "iOS lock file stamp changed" }
        check(sameDirectoryIdentity(fstatChecked(databaseFd), databaseStamp)) { "iOS database directory identity changed" }
        check(canonicalPathOfFd(rootFd) == rootPath) { "iOS root directory path moved" }
        check(canonicalPathOfFd(databaseFd) == databaseDirectoryPathValue) { "iOS database directory path moved" }
        check(isBackupExcluded(rootPath) && isBackupExcluded(lockFilePath) && isBackupExcluded(databaseDirectoryPathValue)) {
            "iOS private namespace backup exclusion was cleared"
        }
        verifyObservedFileProtection(rootPath, requireObservedFileProtection, fileProtectionAdapter)
        verifyObservedFileProtection(lockFilePath, requireObservedFileProtection, fileProtectionAdapter)
        verifyObservedFileProtection(databaseDirectoryPathValue, requireObservedFileProtection, fileProtectionAdapter)
        check(observeLocalVolumeId(rootFd) == volumeId) { "iOS local volume changed" }
        boot.elapsedMillis()
    }

    override fun close() = withLifecycleLock {
        if (phase == Phase.CLOSED) return@withLifecycleLock
        check(phase == Phase.OPEN) { "iOS original namespace closure is uncertain" }
        phase = Phase.CLOSING
        var firstError: Throwable? = null
        fun release(block: () -> Unit) {
            try { block() } catch (t: Throwable) {
                val existing = firstError
                if (existing == null) firstError = t else existing.addSuppressed(t)
            }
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
        val failure = firstError
        if (failure != null) {
            phase = Phase.UNCERTAIN
            throw failure
        }
        phase = Phase.CLOSED
    }

    override fun toString(): String = "IosPrivateNamespaceLease([REDACTED])"

    companion object {
        internal const val ROOT_FOLDER = "UkkeraPosCustodyV1"
        private const val LOCK_FILE = ".namespace.lock"
        private const val DATABASE_DIR = "database"
        private const val JOURNALS_DIR = "journals"

        internal fun slotDirectoryPath(
            containerBase: String,
            composition: SelfOwnedIosCompositionNamespaceV1,
        ): String = "${containerBase.trimEnd('/')}/$ROOT_FOLDER/${composition.directoryLabel}"

        fun createNew(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            composition: SelfOwnedIosCompositionNamespaceV1,
            containerBase: String,
            bootObserver: () -> IosOriginalBootSession = IosOriginalBootSession::observe,
            requireObservedFileProtection: Boolean = iosInstalledIdentityPhysicalDeviceTarget,
            fileProtectionAdapter: IosFileProtectionAdapter = NsFileManagerFileProtectionAdapter,
        ): IosPrivateNamespaceLease {
            val boot = bootObserver()
            val parentDir = "$containerBase/$ROOT_FOLDER"
            ensureDirectoryExistsPrivate(parentDir)
            val parentFd = openNoFollow(parentDir, O_RDONLY or O_DIRECTORY)
            check(parentFd >= 0) { "Failed to open private parent directory: errno=$errno" }
            val canonicalParent = try {
                canonicalPathOfFd(parentFd)
            } finally {
                closeChecked(parentFd)
            }
            applyFileProtectionAndNoBackup(canonicalParent, requireObservedFileProtection, fileProtectionAdapter)

            val rootPathRaw = "$canonicalParent/${composition.directoryLabel}"
            check(mkdir(rootPathRaw, 0x1c0.convert()) == 0) {
                if (errno == EEXIST) "iOS original namespace already exists" else "Failed to create iOS namespace: errno=$errno"
            }
            val rootFd = openNoFollow(rootPathRaw, O_RDONLY or O_DIRECTORY)
            check(rootFd >= 0) { "Failed to open newly created iOS namespace: errno=$errno" }
            var lockFd = -1
            var dbFd = -1
            try {
                val canonicalRoot = canonicalPathOfFd(rootFd)
                applyFileProtectionAndNoBackup(canonicalRoot, requireObservedFileProtection, fileProtectionAdapter)
                val uid = geteuid().toInt()
                val rootStamp = fstatChecked(rootFd)
                requireOwnedDirectory(rootStamp, uid)
                val volumeId = observeLocalVolumeId(rootFd)

                val lockPath = "$canonicalRoot/$LOCK_FILE"
                lockFd = openCreatePrivateExclusive(lockPath)
                applyFileProtectionAndNoBackup(lockPath, requireObservedFileProtection, fileProtectionAdapter)
                check(flock(lockFd, LOCK_EX or LOCK_NB) == 0) { "iOS namespace lock busy" }
                fsyncChecked(lockFd)
                val lockStamp = fstatChecked(lockFd)
                requireOwnedRegularFile(lockStamp, uid, rootStamp.device, 0, allowEmpty = true)

                val dbPathRaw = "$canonicalRoot/$DATABASE_DIR"
                check(mkdir(dbPathRaw, 0x1c0.convert()) == 0) { "Failed to create iOS database directory: errno=$errno" }
                dbFd = openNoFollow(dbPathRaw, O_RDONLY or O_DIRECTORY)
                check(dbFd >= 0) { "Failed to open iOS database directory: errno=$errno" }
                val canonicalDb = canonicalPathOfFd(dbFd)
                applyFileProtectionAndNoBackup(canonicalDb, requireObservedFileProtection, fileProtectionAdapter)
                val dbStamp = fstatChecked(dbFd)
                requireOwnedDirectory(dbStamp, uid)
                check(dbStamp.device == rootStamp.device)

                fsyncChecked(dbFd)
                fsyncChecked(rootFd)
                val lease = IosPrivateNamespaceLease(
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
                    requireObservedFileProtection = requireObservedFileProtection,
                    fileProtectionAdapter = fileProtectionAdapter,
                )
                lease.assertContinuity()
                return lease
            } catch (failure: Throwable) {
                if (dbFd >= 0) try { closeChecked(dbFd) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
                if (lockFd >= 0) try {
                    flock(lockFd, LOCK_UN)
                    closeChecked(lockFd)
                } catch (cleanupFailure: Throwable) {
                    failure.addSuppressed(cleanupFailure)
                }
                try { closeChecked(rootFd) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
                throw failure
            }
        }

        fun openExisting(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            composition: SelfOwnedIosCompositionNamespaceV1,
            containerBase: String,
            bootObserver: () -> IosOriginalBootSession = IosOriginalBootSession::observe,
            requireObservedFileProtection: Boolean = iosInstalledIdentityPhysicalDeviceTarget,
            fileProtectionAdapter: IosFileProtectionAdapter = NsFileManagerFileProtectionAdapter,
        ): IosPrivateNamespaceLease {
            val boot = bootObserver()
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

                val lease = IosPrivateNamespaceLease(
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
                    requireObservedFileProtection = requireObservedFileProtection,
                    fileProtectionAdapter = fileProtectionAdapter,
                )
                lease.assertContinuity()
                return lease
            } catch (failure: Throwable) {
                if (dbFd >= 0) try { closeChecked(dbFd) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
                if (lockFd >= 0) try {
                    flock(lockFd, LOCK_UN)
                    closeChecked(lockFd)
                } catch (cleanupFailure: Throwable) {
                    failure.addSuppressed(cleanupFailure)
                }
                try { closeChecked(rootFd) } catch (cleanupFailure: Throwable) { failure.addSuppressed(cleanupFailure) }
                throw failure
            }
        }

        fun defaultApplicationSupportRoot(): String = memScoped {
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

        internal fun requiredFileProtectionClass(): String =
            checkNotNull(NSFileProtectionCompleteUntilFirstUserAuthentication) {
                "NSFileProtectionCompleteUntilFirstUserAuthentication unavailable"
            }

        private fun applyFileProtectionAndNoBackup(
            path: String,
            requireObservedFileProtection: Boolean,
            adapter: IosFileProtectionAdapter,
        ) = memScoped {
            val url = NSURL.fileURLWithPath(path)
            val err = alloc<ObjCObjectVar<NSError?>>()
            check(url.setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = err.ptr)) {
                "Failed to set NSURLIsExcludedFromBackupKey: ${err.value?.localizedDescription}"
            }
            val expectedProtection = requiredFileProtectionClass()
            val (assigned, assignError) = adapter.setProtection(path, expectedProtection)
            if (requireObservedFileProtection) {
                check(assigned) {
                    "Failed to assign iOS file protection $expectedProtection: ${assignError ?: "unknown error"}"
                }
                verifyObservedFileProtection(path, true, adapter)
            }
        }

        private fun verifyObservedFileProtection(
            path: String,
            requireObservedFileProtection: Boolean,
            adapter: IosFileProtectionAdapter,
        ) {
            if (!requireObservedFileProtection) return
            val expectedProtection = requiredFileProtectionClass()
            val observed = adapter.observeProtection(path)
            check(observed == expectedProtection) {
                "iOS file protection missing or mismatched: expected=$expectedProtection observed=${observed ?: "absent"}"
            }
        }

        private fun isBackupExcluded(path: String): Boolean = memScoped {
            val url = NSURL.fileURLWithPath(path)
            val value = alloc<ObjCObjectVar<Any?>>()
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (!url.getResourceValue(value.ptr, forKey = NSURLIsExcludedFromBackupKey, error = err.ptr)) return false
            (value.value as? NSNumber)?.boolValue == true
        }

        internal const val LEGACY_INTENT_MANIFEST_FILE: String = "ios-client-intents.manifest.enc"
        internal const val LEGACY_INTENT_OWNER_MARKER_FILE: String = "ios-client-intents.legacy-owner.enc"
        internal const val LEGACY_INTENT_ARCHIVE_PREFIX: String = "ios-client-intent-archive-"
        internal const val LEGACY_INTENT_SEGMENT_PREFIX: String = "ios-client-intent-seg-"
        internal const val LEGACY_INTENT_ARCHIVE_SUFFIX: String = ".enc"
        internal const val LEGACY_INTENT_SEGMENT_SUFFIX: String = ".v2.enc"
        internal const val LEGACY_CREDENTIAL_MANIFEST_FILE: String = "ios-client-credentials.manifest.enc"
        internal const val LEGACY_CREDENTIAL_OWNER_MARKER_FILE: String = "ios-client-credentials.legacy-owner.enc"

        private const val LEGACY_INTENT_MANIFEST_MAX_FILE_BYTES: Int =
            21_237_760 + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        private const val LEGACY_INTENT_ARCHIVE_MAX_FILE_BYTES: Int =
            256 * 1024 + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        private const val LEGACY_INTENT_SEGMENT_MAX_FILE_BYTES: Int =
            1_048_576 + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        private const val LEGACY_CREDENTIAL_MANIFEST_MAX_FILE_BYTES: Int =
            4 * 1024 * 1024 + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        private const val LEGACY_OWNER_MARKER_MAX_FILE_BYTES: Int =
            4 * 1024 + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES

        internal fun legacyRootJournalMaximumBytes(name: String): Int {
            requireSafeFileName(name)
            return when {
                name == LEGACY_INTENT_MANIFEST_FILE -> LEGACY_INTENT_MANIFEST_MAX_FILE_BYTES
                name == LEGACY_CREDENTIAL_MANIFEST_FILE -> LEGACY_CREDENTIAL_MANIFEST_MAX_FILE_BYTES
                name == LEGACY_INTENT_OWNER_MARKER_FILE || name == LEGACY_CREDENTIAL_OWNER_MARKER_FILE ->
                    LEGACY_OWNER_MARKER_MAX_FILE_BYTES
                name.startsWith(LEGACY_INTENT_ARCHIVE_PREFIX) && name.endsWith(LEGACY_INTENT_ARCHIVE_SUFFIX) -> {
                    val token = name.removePrefix(LEGACY_INTENT_ARCHIVE_PREFIX).removeSuffix(LEGACY_INTENT_ARCHIVE_SUFFIX)
                    require(token.length in 1..64 && token.all {
                        it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' || it == '-' || it == '_'
                    }) { "Invalid legacy iOS client intent archive filename" }
                    LEGACY_INTENT_ARCHIVE_MAX_FILE_BYTES
                }
                name.startsWith(LEGACY_INTENT_SEGMENT_PREFIX) && name.endsWith(LEGACY_INTENT_SEGMENT_SUFFIX) -> {
                    val hex = name.removePrefix(LEGACY_INTENT_SEGMENT_PREFIX).removeSuffix(LEGACY_INTENT_SEGMENT_SUFFIX)
                    require(hex.length == 16 && hex.all { it in '0'..'9' || it in 'a'..'f' }) {
                        "Invalid legacy iOS client intent segment filename"
                    }
                    LEGACY_INTENT_SEGMENT_MAX_FILE_BYTES
                }
                else -> throw IllegalArgumentException(
                    "Unrecognized iOS legacy slot-root journal filename; unrelated state files are capped at 256 KiB",
                )
            }
        }

        private fun requireSafeFileName(name: String) {
            require(name.length in 1..128 && !name.startsWith(".") && '/' !in name && '\\' !in name &&
                name.all { it.code in 0x21..0x7e }) { "Invalid iOS private file name" }
        }

        private fun requireSafeJournalScope(journalScope: String) {
            val prefix = when {
                journalScope.startsWith("intent-") -> "intent-"
                journalScope.startsWith("cred-") -> "cred-"
                journalScope.startsWith("pairing-") -> "pairing-"
                journalScope.startsWith("pub-") -> "pub-"
                else -> throw IllegalArgumentException("Invalid iOS per-owner journal scope prefix")
            }
            val hex = journalScope.removePrefix(prefix)
            require(hex.length == 32 && hex.all { it in '0'..'9' || it in 'a'..'f' }) {
                "Invalid iOS per-owner journal scope token"
            }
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
