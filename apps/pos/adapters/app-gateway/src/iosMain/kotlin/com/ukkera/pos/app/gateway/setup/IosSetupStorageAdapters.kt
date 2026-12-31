package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.IosEncryptedClientCredentialJournal
import com.ukkera.pos.app.gateway.IosEncryptedClientIntentJournal
import com.ukkera.pos.app.gateway.IosJournalNamespaceAccess
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.IosClientPairingTarget
import com.ukkera.pos.security.IosOriginalBootSession
import com.ukkera.pos.security.IosOriginalTargetCustody
import com.ukkera.pos.security.IosPairedClientJournalCustody
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.posix.EEXIST
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_DIRECTORY
import platform.posix.O_EXCL
import platform.posix.O_NOFOLLOW
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.open
import platform.posix.read
import platform.posix.rename
import platform.posix.unlink
import platform.posix.write

/**
 * Actual iOS foreground Master hosting state exposed to the SwiftUI/Compose scene (#436).
 * Hosting on iPhone/iPad is foreground-first (not an OS background service); backgrounding locks
 * presentation and marks hosting paused until foreground resume + re-authentication.
 */
public enum class IosForegroundHostingState {
    INACTIVE,
    HOSTING_FOREGROUND,
    STOPPED_BY_LIFECYCLE,
    LOCKED_BACKGROUND,
}

@OptIn(ExperimentalForeignApi::class)
internal object IosSetupFs {
    fun applicationSupportBase(): String {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = NSApplicationSupportDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        ) ?: error("iOS NSApplicationSupportDirectory unavailable")
        return requireNotNull(url.path).trimEnd('/')
    }

    fun ensureDirectory(path: String, enforceFileProtection: Boolean) = memScoped {
        val createErr = alloc<ObjCObjectVar<NSError?>>()
        val ok = NSFileManager.defaultManager.createDirectoryAtPath(
            path = path,
            withIntermediateDirectories = true,
            attributes = null,
            error = createErr.ptr,
        )
        check(ok && createErr.value == null) {
            "Failed to create iOS setup storage directory: ${createErr.value?.localizedDescription ?: "unknown error"}"
        }
        excludeFromBackup(path)
        if (enforceFileProtection) {
            val attrErr = alloc<ObjCObjectVar<NSError?>>()
            val attrOk = NSFileManager.defaultManager.setAttributes(
                mapOf(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication),
                ofItemAtPath = path,
                error = attrErr.ptr,
            )
            check(attrOk && attrErr.value == null) {
                "Failed to apply iOS file protection on directory: ${attrErr.value?.localizedDescription ?: "unknown error"}"
            }
        }
    }

    fun excludeFromBackup(path: String) = memScoped {
        val url = NSURL.fileURLWithPath(path)
        val err = alloc<ObjCObjectVar<NSError?>>()
        val ok = url.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = err.ptr)
        check(ok && err.value == null) {
            "Failed to exclude iOS setup path from backup: ${err.value?.localizedDescription ?: "unknown error"}"
        }
    }

    fun fileExists(path: String): Boolean {
        val fd = openNoFollow(path, O_RDONLY)
        if (fd >= 0) {
            close(fd)
            return true
        }
        if (errno == ENOENT) return false
        error("iOS setup path probe failed: errno=$errno")
    }

    fun readFileIfPresent(path: String, maxBytes: Int): ByteArray? {
        val fd = openNoFollow(path, O_RDONLY)
        if (fd < 0) {
            check(errno == ENOENT) { "iOS setup read open failed: errno=$errno" }
            return null
        }
        return try {
            val out = mutableListOf<Byte>()
            val buf = ByteArray(4096)
            buf.usePinned { pinned ->
                while (true) {
                    val n = read(fd, pinned.addressOf(0), buf.size.convert()).toInt()
                    if (n < 0) {
                        if (errno == EINTR) continue
                        error("iOS setup read failed: errno=$errno")
                    }
                    if (n == 0) break
                    check(out.size + n <= maxBytes) { "iOS setup record exceeds maximum size ($maxBytes)" }
                    for (i in 0 until n) out.add(buf[i])
                }
            }
            out.toByteArray()
        } finally {
            close(fd)
        }
    }

    /**
     * Writes `.$fileName.new` with `O_CREAT | O_EXCL | O_NOFOLLOW`, fsyncs, sets backup exclusion &
     * file protection, atomically renames over `$fileName`, fsyncs the directory, and verifies readback.
     * When [requireAbsentTemporary] is true (fail-closed default for launch/lifecycle records), a
     * pre-existing `.$fileName.new` fails closed instead of being silently unlinked.
     */
    fun atomicReplace(
        dir: String,
        fileName: String,
        bytes: ByteArray,
        enforceFileProtection: Boolean,
        requireAbsentTemporary: Boolean = true,
    ) {
        ensureDirectory(dir, enforceFileProtection)
        val tmpPath = "$dir/.$fileName.new"
        val finalPath = "$dir/$fileName"
        if (!requireAbsentTemporary) {
            if (unlink(tmpPath) != 0) {
                check(errno == ENOENT) { "iOS setup temp cleanup failed: errno=$errno" }
            }
        }
        val fd = openNoFollow(tmpPath, O_WRONLY or O_CREAT or O_EXCL, 0x180)
        check(fd >= 0) {
            if (errno == EEXIST) "iOS setup interrupted write remains unresolved ($fileName)"
            else "iOS setup temp file create failed: errno=$errno"
        }
        try {
            writeAll(fd, bytes)
            check(fsync(fd) == 0) { "iOS setup temp fsync failed: errno=$errno" }
        } catch (t: Throwable) {
            close(fd)
            unlink(tmpPath)
            throw t
        }
        check(close(fd) == 0) { "iOS setup temp close failed: errno=$errno" }
        excludeFromBackup(tmpPath)
        if (enforceFileProtection) {
            memScoped {
                val attrErr = alloc<ObjCObjectVar<NSError?>>()
                val attrOk = NSFileManager.defaultManager.setAttributes(
                    mapOf(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication),
                    ofItemAtPath = tmpPath,
                    error = attrErr.ptr,
                )
                check(attrOk && attrErr.value == null) {
                    "Failed to apply iOS file protection on temp record: ${attrErr.value?.localizedDescription ?: "unknown error"}"
                }
            }
        }
        promoteTemporary(dir, fileName, bytes)
    }

    /** Atomically promotes an already-verified `.$fileName.new` to `$fileName` and verifies readback. */
    fun promoteTemporary(dir: String, fileName: String, expectedBytes: ByteArray) {
        val tmpPath = "$dir/.$fileName.new"
        val finalPath = "$dir/$fileName"
        check(rename(tmpPath, finalPath) == 0) { "iOS setup atomic rename failed: errno=$errno" }
        fsyncDirectory(dir)
        val retained = readFileIfPresent(finalPath, maxOf(expectedBytes.size + 1, 65_536))
        try {
            check(retained != null && retained.contentEquals(expectedBytes)) {
                "iOS setup record readback differs"
            }
        } finally {
            retained?.fill(0)
        }
    }

    /** Genuine `O_CREAT | O_EXCL | O_NOFOLLOW` creation on target path (no check-then-write TOCTOU). */
    fun writeExclusive(
        dir: String,
        fileName: String,
        bytes: ByteArray,
        allowExactExisting: Boolean,
        enforceFileProtection: Boolean,
    ) {
        ensureDirectory(dir, enforceFileProtection)
        val finalPath = "$dir/$fileName"
        val fd = openNoFollow(finalPath, O_WRONLY or O_CREAT or O_EXCL, 0x180)
        if (fd < 0) {
            check(errno == EEXIST && allowExactExisting) {
                if (errno == EEXIST) "iOS setup exclusive file already exists"
                else "iOS setup exclusive create failed: errno=$errno"
            }
            val existing = readFileIfPresent(finalPath, maxOf(bytes.size + 1, 65_536))
            try {
                check(existing != null && existing.contentEquals(bytes)) {
                    "iOS setup exclusive file already exists with different bytes"
                }
            } finally {
                existing?.fill(0)
            }
            return
        }
        try {
            writeAll(fd, bytes)
            check(fsync(fd) == 0) { "iOS setup exclusive fsync failed: errno=$errno" }
        } catch (t: Throwable) {
            close(fd)
            unlink(finalPath)
            throw t
        }
        check(close(fd) == 0) { "iOS setup exclusive close failed: errno=$errno" }
        excludeFromBackup(finalPath)
        if (enforceFileProtection) {
            memScoped {
                val attrErr = alloc<ObjCObjectVar<NSError?>>()
                val attrOk = NSFileManager.defaultManager.setAttributes(
                    mapOf(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication),
                    ofItemAtPath = finalPath,
                    error = attrErr.ptr,
                )
                check(attrOk && attrErr.value == null) {
                    "Failed to apply iOS file protection on exclusive record: ${attrErr.value?.localizedDescription ?: "unknown error"}"
                }
            }
        }
        fsyncDirectory(dir)
        val retained = readFileIfPresent(finalPath, maxOf(bytes.size + 1, 65_536))
        try {
            check(retained != null && retained.contentEquals(bytes)) {
                "iOS setup exclusive record readback differs"
            }
        } finally {
            retained?.fill(0)
        }
    }

    fun deleteIfPresent(dir: String, fileName: String) {
        val path = "$dir/$fileName"
        if (unlink(path) != 0) {
            check(errno == ENOENT) { "iOS setup delete failed: errno=$errno" }
        }
        if (NSFileManager.defaultManager.fileExistsAtPath(dir)) {
            fsyncDirectory(dir)
        }
    }

    fun deleteExisting(dir: String, fileName: String) {
        val path = "$dir/$fileName"
        check(unlink(path) == 0) { "iOS setup record is absent or undeletable: errno=$errno" }
        fsyncDirectory(dir)
    }

    /** Returns ALL entries in [dir] (including hidden `.new` files) for fail-closed integrity checks. */
    fun listAllEntries(dir: String): List<String>? = memScoped {
        if (!NSFileManager.defaultManager.fileExistsAtPath(dir)) return null
        val err = alloc<ObjCObjectVar<NSError?>>()
        val raw = NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir, error = err.ptr)
        check(raw != null && err.value == null) {
            "Failed to enumerate iOS setup storage directory: ${err.value?.localizedDescription ?: "unknown error"}"
        }
        raw.mapNotNull { it as? String }.sorted()
    }

    fun listNames(dir: String): List<String>? =
        listAllEntries(dir)?.filter { !it.startsWith(".") }

    private fun openNoFollow(path: String, flags: Int, mode: Int = 0): Int {
        while (true) {
            val fd = if (mode != 0) open(path, flags or O_NOFOLLOW, mode) else open(path, flags or O_NOFOLLOW)
            if (fd >= 0 || errno != EINTR) return fd
        }
    }

    private fun writeAll(fd: Int, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        var written = 0
        bytes.usePinned { pinned ->
            while (written < bytes.size) {
                val n = write(fd, pinned.addressOf(written), (bytes.size - written).convert()).toInt()
                if (n < 0) {
                    if (errno == EINTR) continue
                    error("iOS setup write failed: errno=$errno")
                }
                written += n
            }
        }
    }

    private fun fsyncDirectory(dir: String) {
        val fd = openNoFollow(dir, O_RDONLY or O_DIRECTORY)
        if (fd >= 0) {
            try { fsync(fd) } finally { close(fd) }
        }
    }
}

/**
 * Fail-closed iOS launch record storage: any orphaned `.<fileName>.new` interrupted write or
 * foreign entry inside the record's dedicated namespace fails closed (matching Desktop/Android).
 */
internal class IosFileMasterLaunchStorage(
    private val dir: String,
    private val fileName: String,
    private val enforceFileProtection: Boolean,
) : LocalMasterLaunchStorage {
    private val lock = NSRecursiveLock()
    private val tempName = ".$fileName.new"

    private fun requireSettledLocked(): Boolean {
        val entries = IosSetupFs.listAllEntries(dir) ?: return false
        check(tempName !in entries) { "iOS launch record interrupted write remains unresolved ($fileName)" }
        check(entries.all { it == fileName || it.endsWith(".v1") || !it.startsWith(".$fileName.") }) {
            "Unexpected temporary or foreign entry in iOS launch directory"
        }
        return fileName in entries
    }

    override fun read(): ByteArray? = lock.withIosLock {
        if (!requireSettledLocked()) return@withIosLock null
        IosSetupFs.readFileIfPresent("$dir/$fileName", LocalLanLaunchRecord.MAXIMUM_BYTES)
    }

    override fun replaceAndForce(bytes: ByteArray) = lock.withIosLock {
        requireSettledLocked()
        IosSetupFs.atomicReplace(dir, fileName, bytes, enforceFileProtection, requireAbsentTemporary = true)
    }
}

/**
 * Fail-closed iOS lifecycle intent storage: refuses silent overwrite while `.$fileName.new` is
 * present, verifies exact pending bytes on [commitRecovered], and promotes atomically.
 */
internal class IosFileLifecycleIntentStorage(
    private val dir: String,
    private val fileName: String,
    private val enforceFileProtection: Boolean,
) : LocalMasterLifecycleIntentStorage {
    private val lock = NSRecursiveLock()
    private val tempName = ".$fileName.new"

    override fun read(): ByteArray? = lock.withIosLock {
        val entries = IosSetupFs.listAllEntries(dir) ?: return@withIosLock null
        check(entries.all { !it.startsWith(".$fileName.") || it == tempName }) {
            "Unexpected temporary entry in iOS lifecycle directory"
        }
        if (fileName !in entries) null else IosSetupFs.readFileIfPresent("$dir/$fileName", 4096)
    }

    override fun readInterruptedWrite(): ByteArray? = lock.withIosLock {
        IosSetupFs.readFileIfPresent("$dir/$tempName", 4096)
    }

    override fun commitRecovered(bytes: ByteArray) = lock.withIosLock {
        val pending = IosSetupFs.readFileIfPresent("$dir/$tempName", 4096)
        try {
            require(pending != null && pending.contentEquals(bytes)) {
                "iOS lifecycle interrupted write does not match recovered bytes"
            }
        } finally {
            pending?.fill(0)
        }
        IosSetupFs.promoteTemporary(dir, fileName, bytes)
    }

    override fun replaceAndForce(bytes: ByteArray) = lock.withIosLock {
        check(!IosSetupFs.fileExists("$dir/$tempName")) {
            "iOS lifecycle intent write remains unresolved ($fileName)"
        }
        IosSetupFs.atomicReplace(dir, fileName, bytes, enforceFileProtection, requireAbsentTemporary = true)
    }

    override fun clearAndForce() = lock.withIosLock {
        check(!IosSetupFs.fileExists("$dir/$tempName")) {
            "iOS lifecycle intent write remains unresolved ($fileName)"
        }
        IosSetupFs.deleteExisting(dir, fileName)
    }
}

internal class IosFileSetupIntentStorage(
    private val dir: String,
    private val enforceFileProtection: Boolean,
    private val allowUnlinkedClear: Boolean = false,
) : LocalSetupIntentStorage {
    override fun names(): List<String>? = IosSetupFs.listNames(dir)
    override fun read(name: String): ByteArray =
        requireNotNull(IosSetupFs.readFileIfPresent("$dir/$name", 65_536)) { "Missing iOS setup intent file" }
    override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) =
        IosSetupFs.writeExclusive(dir, name, bytes, allowExactExisting, enforceFileProtection)
    override fun verify() {
        if (NSFileManager.defaultManager.fileExistsAtPath(dir)) {
            IosSetupFs.ensureDirectory(dir, enforceFileProtection)
        }
    }
    override fun clearAllUnlinked(): Boolean {
        if (!allowUnlinkedClear) return false
        return runCatching {
            val names = IosSetupFs.listNames(dir) ?: return@runCatching true
            for (name in names) {
                IosSetupFs.deleteIfPresent(dir, name)
            }
            true
        }.getOrDefault(false)
    }
}

internal class IosLocalSetupExecution(
    override val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LocalSetupExecution {
    private val boot = IosOriginalBootSession.observe()
    private val watchScope = CoroutineScope(SupervisorJob() + dispatcher)
    private var watchJob: Job? = null
    private var stopped = false
    private val lock = NSRecursiveLock()

    override fun elapsedMillis(): Long = boot.elapsedMillis()

    override fun startWatching(tick: () -> Unit) {
        lock.withIosLock {
            if (stopped) return@withIosLock
            watchJob?.cancel()
            watchJob = watchScope.launch {
                while (isActive) {
                    delay(250L)
                    try {
                        tick()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn("ios.setup.watchdog", "watchdog_tick_failed", error = failure)
                    }
                }
            }
        }
    }

    override fun stopWatching() {
        lock.withIosLock {
            stopped = true
            watchJob?.cancel()
            watchJob = null
            watchScope.cancel()
        }
    }
}

private fun makeJournalNamespaceAccess(
    assertContinuityFn: () -> Unit,
    readFileFn: (String, String, Int) -> ByteArray?,
    replaceAtomicFn: (String, String, ByteArray, Int) -> Unit,
    createExclusiveFn: (String, String, ByteArray, Int) -> Unit,
    listNamesFn: (String, String) -> List<String>,
    deleteIfPresentFn: (String, String) -> Unit,
    readLegacyFn: (String, Int) -> ByteArray?,
    replaceLegacyFn: (String, ByteArray, Int) -> Unit,
    createExclusiveLegacyFn: (String, ByteArray, Int) -> Unit,
    listLegacyFn: (String) -> List<String>,
    deleteLegacyFn: (String) -> Unit,
): IosJournalNamespaceAccess = object : IosJournalNamespaceAccess {
    override fun assertContinuity() = assertContinuityFn()
    override fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
        readFileFn(journalScope, name, maximumBytes)
    override fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
        replaceAtomicFn(journalScope, name, bytes, maximumBytes)
    override fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
        createExclusiveFn(journalScope, name, bytes, maximumBytes)
    override fun listJournalFileNames(journalScope: String, prefix: String): List<String> =
        listNamesFn(journalScope, prefix)
    override fun deleteJournalFileIfPresent(journalScope: String, name: String) =
        deleteIfPresentFn(journalScope, name)
    override fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
        readLegacyFn(name, maximumBytes)
    override fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) =
        replaceLegacyFn(name, bytes, maximumBytes)
    override fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) =
        createExclusiveLegacyFn(name, bytes, maximumBytes)
    override fun listLegacyRootJournalFileNames(prefix: String): List<String> =
        listLegacyFn(prefix)
    override fun deleteLegacyRootJournalFileIfPresent(name: String) =
        deleteLegacyFn(name)
}

@OptIn(ExperimentalForeignApi::class)
internal fun IosOriginalTargetCustody.asJournalAccess(): IosJournalNamespaceAccess =
    makeJournalNamespaceAccess(
        ::assertContinuity, ::readJournalFile, ::replaceJournalFileAtomic, ::createExclusiveJournalFile,
        ::listJournalFileNames, ::deleteJournalFileIfPresent, ::readLegacyRootJournalFile,
        ::replaceLegacyRootJournalFileAtomic, ::createExclusiveLegacyRootJournalFile,
        ::listLegacyRootJournalFileNames, ::deleteLegacyRootJournalFileIfPresent,
    )

@OptIn(ExperimentalForeignApi::class)
internal fun IosClientPairingTarget.asJournalAccess(): IosJournalNamespaceAccess =
    makeJournalNamespaceAccess(
        ::assertContinuity, ::readJournalFile, ::replaceJournalFileAtomic, ::createExclusiveJournalFile,
        ::listJournalFileNames, ::deleteJournalFileIfPresent, ::readLegacyRootJournalFile,
        ::replaceLegacyRootJournalFileAtomic, ::createExclusiveLegacyRootJournalFile,
        ::listLegacyRootJournalFileNames, ::deleteLegacyRootJournalFileIfPresent,
    )

@OptIn(ExperimentalForeignApi::class)
internal fun IosPairedClientJournalCustody.asJournalAccess(): IosJournalNamespaceAccess =
    makeJournalNamespaceAccess(
        ::assertContinuity, ::readJournalFile, ::replaceJournalFileAtomic, ::createExclusiveJournalFile,
        ::listJournalFileNames, ::deleteJournalFileIfPresent, ::readLegacyRootJournalFile,
        ::replaceLegacyRootJournalFileAtomic, ::createExclusiveLegacyRootJournalFile,
        ::listLegacyRootJournalFileNames, ::deleteLegacyRootJournalFileIfPresent,
    )

internal inline fun <T> NSRecursiveLock.withIosLock(block: () -> T): T {
    lock()
    return try {
        block()
    } finally {
        unlock()
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun openOrCreateIosProdCredJournal(
    owner: LocalClientDeviceIdentity,
    access: IosJournalNamespaceAccess,
    key: IosSelfOwnedStorageKey,
    journalId: DomainId,
    create: Boolean,
): IosEncryptedClientCredentialJournal =
    if (create) IosEncryptedClientCredentialJournal.createNewFromAccess(owner, access, key, journalId, isSimulatorFixture = false)
    else IosEncryptedClientCredentialJournal.openExistingFromAccess(owner, access, key, journalId, isSimulatorFixture = false)

@OptIn(ExperimentalForeignApi::class)
internal fun openOrCreateIosProdIntentJournal(
    owner: LocalClientIdentity,
    access: IosJournalNamespaceAccess,
    key: IosSelfOwnedStorageKey,
    journalId: DomainId,
    create: Boolean,
): IosEncryptedClientIntentJournal =
    if (create) IosEncryptedClientIntentJournal.createNewFromAccess(owner, access, key, journalId, isSimulatorFixture = false)
    else IosEncryptedClientIntentJournal.openExistingFromAccess(owner, access, key, journalId, isSimulatorFixture = false)
