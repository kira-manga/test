package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.IosEncryptedClientCredentialJournal
import com.ukkera.pos.app.gateway.IosEncryptedClientIntentJournal
import com.ukkera.pos.app.gateway.IosJournalNamespaceAccess
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.security.IosClientPairingTarget
import com.ukkera.pos.security.IosOriginalBootSession
import com.ukkera.pos.security.IosOriginalTargetCustody
import com.ukkera.pos.security.IosPairedClientJournalCustody
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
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

    fun ensureDirectory(path: String, enforceFileProtection: Boolean) {
        val ok = NSFileManager.defaultManager.createDirectoryAtPath(
            path = path,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        check(ok) { "Failed to create iOS setup storage directory" }
        excludeFromBackup(path)
        if (enforceFileProtection) {
            NSFileManager.defaultManager.setAttributes(
                mapOf(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication),
                ofItemAtPath = path,
                error = null,
            )
        }
    }

    fun excludeFromBackup(path: String) {
        val url = NSURL.fileURLWithPath(path)
        url.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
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

    fun atomicReplace(dir: String, fileName: String, bytes: ByteArray, enforceFileProtection: Boolean) {
        ensureDirectory(dir, enforceFileProtection)
        val tmpPath = "$dir/.$fileName.new"
        val finalPath = "$dir/$fileName"
        unlink(tmpPath)
        val fd = openNoFollow(tmpPath, O_WRONLY or O_CREAT or O_EXCL, 0x180)
        check(fd >= 0) { "iOS setup temp file create failed: errno=$errno" }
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
            NSFileManager.defaultManager.setAttributes(
                mapOf(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication),
                ofItemAtPath = tmpPath,
                error = null,
            )
        }
        check(rename(tmpPath, finalPath) == 0) { "iOS setup atomic rename failed: errno=$errno" }
        fsyncDirectory(dir)
    }

    fun writeExclusive(dir: String, fileName: String, bytes: ByteArray, allowExactExisting: Boolean, enforceFileProtection: Boolean) {
        ensureDirectory(dir, enforceFileProtection)
        val finalPath = "$dir/$fileName"
        val existing = readFileIfPresent(finalPath, maxOf(bytes.size + 1, 65_536))
        if (existing != null) {
            check(allowExactExisting && existing.contentEquals(bytes)) {
                "iOS setup exclusive file already exists with different bytes"
            }
            return
        }
        atomicReplace(dir, fileName, bytes, enforceFileProtection)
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

    fun listNames(dir: String): List<String>? {
        if (!NSFileManager.defaultManager.fileExistsAtPath(dir)) return null
        return NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir, error = null)
            ?.mapNotNull { it as? String }
            ?.filter { !it.startsWith(".") }
            ?.sorted()
            ?: emptyList()
    }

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

internal class IosFileMasterLaunchStorage(
    private val dir: String,
    private val fileName: String,
    private val enforceFileProtection: Boolean,
) : LocalMasterLaunchStorage {
    override fun read(): ByteArray? = IosSetupFs.readFileIfPresent("$dir/$fileName", LocalLanLaunchRecord.MAXIMUM_BYTES)
    override fun replaceAndForce(bytes: ByteArray) = IosSetupFs.atomicReplace(dir, fileName, bytes, enforceFileProtection)
}

internal class IosFileLifecycleIntentStorage(
    private val dir: String,
    private val fileName: String,
    private val enforceFileProtection: Boolean,
) : LocalMasterLifecycleIntentStorage {
    override fun read(): ByteArray? = IosSetupFs.readFileIfPresent("$dir/$fileName", 4096)
    override fun readInterruptedWrite(): ByteArray? = IosSetupFs.readFileIfPresent("$dir/.$fileName.new", 4096)
    override fun commitRecovered(bytes: ByteArray) = IosSetupFs.atomicReplace(dir, fileName, bytes, enforceFileProtection)
    override fun replaceAndForce(bytes: ByteArray) = IosSetupFs.atomicReplace(dir, fileName, bytes, enforceFileProtection)
    override fun clearAndForce() {
        IosSetupFs.deleteIfPresent(dir, ".$fileName.new")
        IosSetupFs.deleteIfPresent(dir, fileName)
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
    private val lock = NSRecursiveLock()

    override fun elapsedMillis(): Long = boot.elapsedMillis()

    override fun startWatching(tick: () -> Unit) {
        lock.lock()
        try {
            watchJob?.cancel()
            watchJob = watchScope.launch {
                while (isActive) {
                    delay(1_000L)
                    tick()
                }
            }
        } finally { lock.unlock() }
    }

    override fun stopWatching() {
        lock.lock()
        try {
            watchJob?.cancel()
            watchJob = null
        } finally { lock.unlock() }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun IosOriginalTargetCustody.asJournalAccess(): IosJournalNamespaceAccess =
    object : IosJournalNamespaceAccess {
        override fun assertContinuity() = this@asJournalAccess.assertContinuity()
        override fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
            this@asJournalAccess.readJournalFile(journalScope, name, maximumBytes)
        override fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
        override fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
        override fun listJournalFileNames(journalScope: String, prefix: String): List<String> =
            this@asJournalAccess.listJournalFileNames(journalScope, prefix)
        override fun deleteJournalFileIfPresent(journalScope: String, name: String) =
            this@asJournalAccess.deleteJournalFileIfPresent(journalScope, name)
        override fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
            this@asJournalAccess.readLegacyRootJournalFile(name, maximumBytes)
        override fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
        override fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
        override fun listLegacyRootJournalFileNames(prefix: String): List<String> =
            this@asJournalAccess.listLegacyRootJournalFileNames(prefix)
        override fun deleteLegacyRootJournalFileIfPresent(name: String) =
            this@asJournalAccess.deleteLegacyRootJournalFileIfPresent(name)
    }

@OptIn(ExperimentalForeignApi::class)
internal fun IosClientPairingTarget.asJournalAccess(): IosJournalNamespaceAccess =
    object : IosJournalNamespaceAccess {
        override fun assertContinuity() = this@asJournalAccess.assertContinuity()
        override fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
            this@asJournalAccess.readJournalFile(journalScope, name, maximumBytes)
        override fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
        override fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
        override fun listJournalFileNames(journalScope: String, prefix: String): List<String> =
            this@asJournalAccess.listJournalFileNames(journalScope, prefix)
        override fun deleteJournalFileIfPresent(journalScope: String, name: String) =
            this@asJournalAccess.deleteJournalFileIfPresent(journalScope, name)
        override fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
            this@asJournalAccess.readLegacyRootJournalFile(name, maximumBytes)
        override fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
        override fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
        override fun listLegacyRootJournalFileNames(prefix: String): List<String> =
            this@asJournalAccess.listLegacyRootJournalFileNames(prefix)
        override fun deleteLegacyRootJournalFileIfPresent(name: String) =
            this@asJournalAccess.deleteLegacyRootJournalFileIfPresent(name)
    }

@OptIn(ExperimentalForeignApi::class)
internal fun IosPairedClientJournalCustody.asJournalAccess(): IosJournalNamespaceAccess =
    object : IosJournalNamespaceAccess {
        override fun assertContinuity() = this@asJournalAccess.assertContinuity()
        override fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
            this@asJournalAccess.readJournalFile(journalScope, name, maximumBytes)
        override fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
        override fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
        override fun listJournalFileNames(journalScope: String, prefix: String): List<String> =
            this@asJournalAccess.listJournalFileNames(journalScope, prefix)
        override fun deleteJournalFileIfPresent(journalScope: String, name: String) =
            this@asJournalAccess.deleteJournalFileIfPresent(journalScope, name)
        override fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
            this@asJournalAccess.readLegacyRootJournalFile(name, maximumBytes)
        override fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
        override fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) =
            this@asJournalAccess.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
        override fun listLegacyRootJournalFileNames(prefix: String): List<String> =
            this@asJournalAccess.listLegacyRootJournalFileNames(prefix)
        override fun deleteLegacyRootJournalFileIfPresent(name: String) =
            this@asJournalAccess.deleteLegacyRootJournalFileIfPresent(name)
    }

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
