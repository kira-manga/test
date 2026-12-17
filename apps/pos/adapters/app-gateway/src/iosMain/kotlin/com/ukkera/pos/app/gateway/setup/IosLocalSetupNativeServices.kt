package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.gateway.IosEncryptedClientCredentialJournal
import com.ukkera.pos.app.gateway.IosEncryptedClientIntentJournal
import com.ukkera.pos.app.gateway.IosJournalNamespaceAccess
import com.ukkera.pos.app.gateway.IosLocalClientBranchRuntime
import com.ukkera.pos.app.gateway.LocalBranchDisplayLabels
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.app.gateway.LocalClientIntentJournalSource
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.LocalEndpointBranchGateway
import com.ukkera.pos.app.gateway.LocalMasterClientConnection
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.gateway.LocalWorkflowInstallation
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.LocalCatalogReturnPolicySource
import com.ukkera.pos.catalog.store.UnavailableCompanyPublicationSignatureVerifier
import com.ukkera.pos.database.IosSelfOwnedMasterOpenResult
import com.ukkera.pos.database.IosSelfOwnedMasterService
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalOriginalInstallationSetup
import com.ukkera.pos.database.UnavailablePhysicalRecordingExecutionGate
import com.ukkera.pos.rpc.IosOriginalRpcClientOwner
import com.ukkera.pos.rpc.IosOriginalRpcHostOwner
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosClientPairingTarget
import com.ukkera.pos.security.IosKeychainSdkIdentityStore
import com.ukkera.pos.security.IosOriginalBootSession
import com.ukkera.pos.security.IosOriginalTargetCustody
import com.ukkera.pos.security.IosSelfOwnedEnrollmentSource
import com.ukkera.pos.security.IosSelfOwnedInstallationOwner
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalEmployeeEnrollmentAction
import com.ukkera.pos.security.LocalEmployeeEnrollmentReference
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.SelfOwnedIosNativeReadResultV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeReadResult
import com.ukkera.pos.security.iosProfileKeyId
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
private object IosSetupFs {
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

private class IosFileMasterLaunchStorage(
    private val dir: String,
    private val fileName: String,
    private val enforceFileProtection: Boolean,
) : LocalMasterLaunchStorage {
    override fun read(): ByteArray? = IosSetupFs.readFileIfPresent("$dir/$fileName", LocalLanLaunchRecord.MAXIMUM_BYTES)
    override fun replaceAndForce(bytes: ByteArray) = IosSetupFs.atomicReplace(dir, fileName, bytes, enforceFileProtection)
}

private class IosFileLifecycleIntentStorage(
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

private class IosFileSetupIntentStorage(
    private val dir: String,
    private val enforceFileProtection: Boolean,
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
}

private class IosLocalSetupExecution(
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
private fun IosOriginalTargetCustody.asJournalAccess(): IosJournalNamespaceAccess =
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
private fun IosClientPairingTarget.asJournalAccess(): IosJournalNamespaceAccess =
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

/**
 * Genuine iPhone/iPad implementation of [LocalSetupNativeServices] wiring the shared
 * [LocalSetupCoordinator] to:
 * - [IosSelfOwnedEnrollmentSource] (P-256 Keychain + PBKDF2 company/branch authority),
 * - [IosSelfOwnedInstallationOwner] (P-256 + AES-GCM Keychain target custody + explicit native ACK),
 * - [IosSelfOwnedMasterService] (Room v10 + `RoomLocalMasterLifecycleService` STOP/RUN),
 * - [IosEncryptedClientCredentialJournal] + [IosEncryptedClientIntentJournal] (cohost Client),
 * - [IosOriginalRpcHostOwner] (P2pKit `RpcPlatform.ios()` LAN Host), and
 * - [LocalClientPublication] + live [IosForegroundHostingState] (E3-032 / E3-034, #436, #447).
 */
@OptIn(ExperimentalForeignApi::class)
public class IosLocalSetupNativeServices private constructor(
    public val composition: SelfOwnedIosCompositionNamespaceV1,
    public val expectedTarget: SelfOwnedIosActiveAppIdentityV2,
    private val containerBase: String,
    private val isSimulatorFixture: Boolean,
    private val pauseBeforeExplicitAck: Boolean,
    public val localClient: LocalClientPublication = LocalClientPublication(),
) : LocalSetupNativeServices {
    private val hostingStateFlow = MutableStateFlow(IosForegroundHostingState.INACTIVE)
    public val hostingState: StateFlow<IosForegroundHostingState> = hostingStateFlow.asStateFlow()

    private val setupStateDir = "${containerBase.trimEnd('/')}/setup-state-${composition.directoryLabel}"
    private val enforceProtection = !isSimulatorFixture

    public val launchRecord: LocalMasterLaunchRecord =
        LocalMasterLaunchRecord(IosFileMasterLaunchStorage(setupStateDir, "master-launch.v1", enforceProtection))
    public val lanLaunchRecord: LocalLanLaunchRecord =
        LocalLanLaunchRecord(IosFileMasterLaunchStorage(setupStateDir, "lan-launch.v1", enforceProtection))
    public val lifecycleIntents: LocalMasterLifecycleIntentStore =
        LocalMasterLifecycleIntentStore(IosFileLifecycleIntentStorage(setupStateDir, "lifecycle-intent.v1", enforceProtection))
    public val stopBindingIntents: LocalMasterLifecycleIntentStore =
        LocalMasterLifecycleIntentStore(IosFileLifecycleIntentStorage(setupStateDir, "stop-binding.v1", enforceProtection))
    private val employeeSetupIntents = LocalEmployeeSetupIntents(
        IosFileSetupIntentStorage("$setupStateDir/employee-intents", enforceProtection),
    )

    override val compositionProfile: LocalCompositionSdkProfileV1 = when (composition.mode) {
        LocalSetupCompositionMode.LIVE -> LocalMasterSdkProfileV1
        LocalSetupCompositionMode.TRAINING -> LocalTrainingSdkProfileV1(requireNotNull(composition.trainingSlot))
    }

    private var masterTransfer: Master? = null
    private var lifecycleTransfer: Lifecycle? = null
    @kotlin.concurrent.Volatile
    private var clientTransfer: Client? = null
    @kotlin.concurrent.Volatile
    private var pairedClientArchivePruner: LocalClientArchivePruner? = null
    private var foregroundActive = true
    private val backupLock = NSRecursiveLock()
    private var cachedMasterBackups: LocalSetupMasterBackups? = null

    /**
     * Encrypted full-state Master backup custody in `NSURLIsExcludedFromBackupKey` private iOS
     * storage, sealed by a non-exportable iOS Keychain key per composition (LIVE vs training).
     */
    override val masterBackups: LocalSetupMasterBackups?
        get() {
            backupLock.lock()
            return try {
                cachedMasterBackups ?: runCatching {
                    val backupRoot = "${containerBase.trimEnd('/')}/master-backups-${composition.directoryLabel}"
                    val keys = com.ukkera.pos.recovery.store.IosKeychainMasterBackupKeyCustody.openOrCreate(
                        namespace = composition,
                        purpose = "ios-master-backup-${composition.directoryLabel}",
                        keyIdFilePath = "$backupRoot/backup-key.id",
                        appIdGroup = if (isSimulatorFixture) null else expectedTarget.appIdGroup,
                    )
                    IosLocalSetupMasterBackups(
                        keys = keys,
                        archiveDirectoryPath = "$backupRoot/archives",
                        captureDirectoryPath = "$backupRoot/capture",
                        restoreDirectoryPath = "$backupRoot/restore",
                    )
                }.getOrNull()?.also { cachedMasterBackups = it }
            } finally {
                backupLock.unlock()
            }
        }

    /** Attaches or clears the paired Client-only installation's >90-day archive pruner (#730). */
    public fun setPairedClientArchivePruner(pruner: LocalClientArchivePruner?) {
        pairedClientArchivePruner = pruner
    }

    override val clientArchivePruner: LocalClientArchivePruner = CompositeLocalClientArchivePruner {
        buildList {
            clientTransfer?.activeClientArchivePruners()?.let(::addAll)
            pairedClientArchivePruner?.let(::add)
        }
    }

    override suspend fun observeLanNetworks(): List<LocalSetupLanNetwork> =
        IosLocalSetupNativeLanNetworks.observe()

    override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult =
        if (isSimulatorFixture) {
            IosSelfOwnedEnrollmentSource.openForSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = containerBase,
                originalOnly = originalOnly,
            )
        } else {
            IosSelfOwnedEnrollmentSource.open(
                composition = composition,
                expectedTarget = expectedTarget,
                originalOnly = originalOnly,
            )
        }

    override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult =
        if (isSimulatorFixture) {
            if (preparation) {
                IosSelfOwnedInstallationOwner.prepareForSimulatorFixture(composition, expectedTarget, containerBase)
            } else {
                IosSelfOwnedInstallationOwner.openForSimulatorFixture(composition, expectedTarget, containerBase)
            }
        } else {
            if (preparation) {
                IosSelfOwnedInstallationOwner.prepareOriginal(composition, expectedTarget)
            } else {
                IosSelfOwnedInstallationOwner.openOriginal(composition, expectedTarget)
            }
        }

    override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult {
        check(masterTransfer == null) { "iOS Master slot already active" }
        val holder = Master()
        val opened = LocalSetupMasterOpenResult.Opened(holder)
        masterTransfer = holder
        val commerce = LocalBranchCommerceRegistry(
            signatures = UnavailableCompanyPublicationSignatureVerifier,
            returnPolicy = LocalCatalogReturnPolicySource(UnavailableCompanyPublicationSignatureVerifier),
            recordingCapacity = UnavailableSalesRecordingCapacity,
            physicalRecordingCapacity = UnavailableSalesPhysicalRecordingCapacityV2,
        )
        return when (val native = IosSelfOwnedMasterService.open(
            context = context,
            handlers = commerce.commands,
            readHandlers = commerce.reads,
            physicalRecordingGate = UnavailablePhysicalRecordingExecutionGate,
            stockProjection = commerce.stockProjection,
            lifecycleOnly = false,
            pauseBeforeExplicitAck = pauseBeforeExplicitAck,
        )) {
            is IosSelfOwnedMasterOpenResult.Opened -> {
                holder.capture(native.service, commerce)
                refreshHostingState()
                opened
            }
            is IosSelfOwnedMasterOpenResult.Unresolved -> {
                masterTransfer = null
                LocalSetupMasterOpenResult.Unresolved(native.reason)
            }
        }
    }

    override suspend fun openInstalledLifecycle(context: SelfOwnedLocalSecurityContext): LocalSetupLifecycleOpenResult {
        check(lifecycleTransfer == null) { "iOS Master lifecycle slot already active" }
        val holder = Lifecycle()
        val opened = LocalSetupLifecycleOpenResult.Opened(holder)
        lifecycleTransfer = holder
        return when (val native = IosSelfOwnedMasterService.open(
            context = context,
            handlers = emptyList(),
            readHandlers = emptyList(),
            lifecycleOnly = true,
        )) {
            is IosSelfOwnedMasterOpenResult.Opened -> {
                holder.capture(native.service)
                opened
            }
            is IosSelfOwnedMasterOpenResult.Unresolved -> {
                lifecycleTransfer = null
                LocalSetupLifecycleOpenResult.Unresolved(native.reason)
            }
        }
    }

    override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
        IosSelfOwnedMasterService.attachOriginalReceipt(context)

    override suspend fun connectClient(
        master: LocalSetupMaster,
        action: LocalOriginalClientJournalAction,
    ): LocalSetupClient? {
        val actual = master as? Master
        check(actual != null && actual.owner === this && masterTransfer === actual && clientTransfer == null)
        val service = actual.service ?: return null
        val c = service.coordinates
        val access = service.custody.asJournalAccess()
        val credOwner = LocalClientDeviceIdentity(c.scope, c.deviceId)
        val intentOwner = LocalClientIdentity(c.scope, c.firstActorId, c.deviceId)
        val credJournalId = iosProfileKeyId(composition, "cohost-cred-${c.installationId.value}")
        val intentJournalId = iosProfileKeyId(composition, "cohost-intent-${c.installationId.value}-${c.firstActorId.value}")
        val isCreate = action == LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT
        val credJournal = try {
            if (isSimulatorFixture) {
                if (isCreate) {
                    IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwner, access, service.custody.storageKey, credJournalId)
                } else {
                    IosEncryptedClientCredentialJournal.openExistingForSimulatorFixture(credOwner, access, service.custody.storageKey, credJournalId)
                }
            } else {
                openOrCreateProdCredJournal(credOwner, access, service.custody.storageKey, credJournalId, isCreate)
            }
        } catch (_: Throwable) {
            return null
        }
        val intentJournal = try {
            if (isSimulatorFixture) {
                if (isCreate) {
                    IosEncryptedClientIntentJournal.createNewForSimulatorFixture(intentOwner, access, service.custody.storageKey, intentJournalId)
                } else {
                    IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(intentOwner, access, service.custody.storageKey, intentJournalId)
                }
            } else {
                openOrCreateProdIntentJournal(intentOwner, access, service.custody.storageKey, intentJournalId, isCreate)
            }
        } catch (_: Throwable) {
            runCatching { credJournal.close() }
            return null
        }
        val commerce = requireNotNull(actual.commerce)
        val installed = LocalWorkflowInstallation(
            commands = commerce.commands.map { it.key }.toSet(),
            reads = commerce.reads.map { it.key }.toSet(),
        )
        val connection = LocalMasterClientConnection(
            endpoint = service.endpoint,
            peer = service.localPeer,
            serviceIncarnationId = service.serviceIncarnationId,
            installed = installed,
            labels = LocalBranchDisplayLabels(c.scope, service.companyName, service.branchName),
            retailPhysicalBinding = null,
            administrationClient = service.endpoint,
            companyPublications = null,
            currentLifetime = { runCatching { service.room.assertActive(); true }.getOrDefault(false) },
        )
        val connFlow = MutableStateFlow<LocalMasterClientConnection?>(connection)
        val intents = LocalClientIntentJournalSource { owner ->
            if (owner == intentOwner) intentJournal else null
        }
        val gateway = LocalEndpointBranchGateway(
            connections = connFlow.asStateFlow(),
            credentials = credJournal,
            intents = intents,
            dispatcher = Dispatchers.IO,
        )
        val holder = Client(gateway, connFlow, credJournal, intentJournal)
        clientTransfer = holder
        return holder
    }

    override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean = false

    override fun publishClient(owner: Any, client: LocalSetupClient) {
        val actual = client as? Client
        check(actual != null && actual.owner === this && clientTransfer === actual)
        localClient.publish(owner, actual.gateway, LocalClientRole.MASTER, actual::isCurrent, actual::denyNewWork)
        refreshHostingState()
    }

    override fun withdrawClient(owner: Any) {
        localClient.withdraw(owner)
        refreshHostingState()
    }

    override fun retainLanHost(
        master: LocalSetupMaster,
        scope: CoroutineScope,
        settings: LocalSetupLanSettings,
    ): LocalSetupLanHost {
        val actual = master as? Master
        check(actual != null && actual.owner === this && masterTransfer === actual)
        val service = requireNotNull(actual.service)
        val appId = compositionProfile.appId(service.scope)
        val rpcHost = IosOriginalRpcHostOwner(
            scope = scope,
            appId = appId,
            deviceName = "Ukkera-iOS-Master-${service.coordinates.deviceId.value.take(8)}",
            lan = settings.lan,
            trustedClientsProvider = { actual.trustedClientFingerprints() },
            advertise = settings.advertiseHost,
        )
        return object : LocalSetupLanHost {
            override suspend fun start(): LocalSetupLanEndpoint {
                val ep = rpcHost.start()
                refreshHostingState()
                return LocalSetupLanEndpoint(ep.address, ep.port)
            }
            override suspend fun endpoint(): LocalSetupLanEndpoint {
                val ep = rpcHost.endpoint()
                return LocalSetupLanEndpoint(ep.address, ep.port)
            }
            override suspend fun close() {
                rpcHost.close()
                refreshHostingState()
            }
        }
    }

    public fun setSceneForeground(active: Boolean) {
        foregroundActive = active
        refreshHostingState()
    }

    /**
     * Admits one paired LAN Client device on the live operational Master and builds a genuine
     * [LocalMasterClientConnection] bound to the Master's Room v10 endpoint and active lifetime (#436).
     */
    public suspend fun admitPairedClientConnection(
        deviceId: DomainId,
        peerFingerprint: PeerFingerprint,
    ): LocalMasterClientConnection {
        val actual = checkNotNull(masterTransfer) { "iOS Master is not open" }
        val service = checkNotNull(actual.service) { "iOS Master service is not operational" }
        val commerce = checkNotNull(actual.commerce) { "iOS Master commerce registry is not initialized" }
        val authenticatedPeer = service.admitPairedLanDevice(deviceId, peerFingerprint)
        actual.addTrustedClientFingerprint(peerFingerprint)
        val installed = LocalWorkflowInstallation(
            commands = commerce.commands.map { it.key }.toSet(),
            reads = commerce.reads.map { it.key }.toSet(),
        )
        return LocalMasterClientConnection(
            endpoint = service.endpoint,
            peer = authenticatedPeer,
            serviceIncarnationId = service.serviceIncarnationId,
            installed = installed,
            labels = LocalBranchDisplayLabels(service.scope, service.companyName, service.branchName),
            retailPhysicalBinding = null,
            administrationClient = service.endpoint,
            companyPublications = null,
            currentLifetime = { runCatching { service.room.assertActive(); true }.getOrDefault(false) },
        )
    }

    public fun refreshHostingState() {
        val launch = launchRecord.read()
        val master = masterTransfer?.service
        hostingStateFlow.value = when {
            launch == LocalMasterLaunchRecord.Read.Stopped -> IosForegroundHostingState.STOPPED_BY_LIFECYCLE
            master == null || master.mode.value != LocalMasterLifecycleMode.OPERATIONAL -> IosForegroundHostingState.INACTIVE
            !foregroundActive -> IosForegroundHostingState.LOCKED_BACKGROUND
            else -> IosForegroundHostingState.HOSTING_FOREGROUND
        }
    }

    /** Creates the genuine shared [LocalSetupCoordinator] wired to this iOS native services stack. */
    public fun createCoordinator(
        onBeforeRetirement: (LocalSetupCoordinator, kotlinx.coroutines.Deferred<Unit>) -> Unit = { _, _ -> },
        onBeforeClientHosting: () -> Unit = { refreshHostingState() },
    ): LocalSetupCoordinator = LocalSetupCoordinator(
        services = this,
        employeeSetupIntents = employeeSetupIntents,
        launchRecord = launchRecord,
        execution = IosLocalSetupExecution(),
        beforeRetirement = onBeforeRetirement,
        beforeClientHosting = onBeforeClientHosting,
        lifecycleIntents = lifecycleIntents,
        stopBindingIntents = stopBindingIntents,
        lanLaunchRecord = lanLaunchRecord,
    )

    private inner class Master : LocalSetupMaster {
        val owner: IosLocalSetupNativeServices get() = this@IosLocalSetupNativeServices
        var service: IosSelfOwnedMasterService? = null
        var commerce: LocalBranchCommerceRegistry? = null
        private val trustedClientsLock = NSRecursiveLock()
        private val trustedClients = mutableSetOf<PeerFingerprint>()

        fun capture(svc: IosSelfOwnedMasterService, reg: LocalBranchCommerceRegistry) {
            service = svc
            commerce = reg
        }

        fun trustedClientFingerprints(): Set<PeerFingerprint> {
            trustedClientsLock.lock()
            return try { trustedClients.toSet() } finally { trustedClientsLock.unlock() }
        }

        fun addTrustedClientFingerprint(fingerprint: PeerFingerprint) {
            trustedClientsLock.lock()
            try { trustedClients += fingerprint } finally { trustedClientsLock.unlock() }
        }

        override suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult =
            SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

        override suspend fun readOwnedOriginalNativeBindingIosV1(): SelfOwnedIosNativeReadResultV1 =
            service?.readOwnedOriginalNativeBindingIosV1()
                ?: SelfOwnedIosNativeReadResultV1.Unresolved(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)

        override val mode: StateFlow<LocalMasterLifecycleMode>
            get() = requireNotNull(service).mode

        override suspend fun permitsFirstClientEnrollment(): Boolean =
            service?.permitsFirstClientEnrollment() == true

        override suspend fun prepareOriginalDefinition(
            account: LocalAccountProvisioning,
            authorityEpoch: Revision,
        ): LocalBranchInstallationSnapshotV2 =
            requireNotNull(service).prepareOriginalDefinition(account, authorityEpoch)

        override suspend fun installOriginal(
            definition: LocalBranchInstallationDefinitionV2,
            headLogin: String,
            headSecret: CharArray,
            employeePassword: CharArray,
        ): LocalMasterInstallationOutcome {
            val outcome = requireNotNull(service).installOriginal(definition, headLogin, headSecret, employeePassword)
            refreshHostingState()
            return outcome
        }

        override suspend fun resumeOriginalAcknowledgement(): LocalMasterInstallationOutcome {
            val outcome = requireNotNull(service).resumeOriginalAcknowledgement()
            refreshHostingState()
            return outcome
        }

        override suspend fun readOriginalSetup(): LocalOriginalInstallationSetup =
            requireNotNull(service).readOriginalSetup()

        override suspend fun authenticateAndApplyLifecycle(
            login: LocalLoginIdentifier,
            password: CharArray,
            request: LocalMasterLifecycleRequest,
        ): LocalMasterLifecycleResult {
            val result = requireNotNull(service).authenticateAndApplyLifecycle(login, password, request)
            refreshHostingState()
            return result
        }

        override suspend fun captureFullStateSnapshot(destinationPath: String): com.ukkera.pos.database.LocalMasterStateCapture? =
            service?.captureFullStateSnapshot(destinationPath)

        override suspend fun inspectCompactionStatus(
            now: com.ukkera.pos.types.UtcInstant,
            alreadyArchivedThroughSequence: Long?,
            policy: com.ukkera.pos.database.BranchOperationalCompactionPolicyV1,
        ): com.ukkera.pos.database.LocalMasterCompactionStatusV1? =
            service?.inspectCompactionStatus(now, alreadyArchivedThroughSequence, policy)

        override suspend fun executeBackupGatedCompaction(
            now: com.ukkera.pos.types.UtcInstant,
            backupCoverage: com.ukkera.pos.database.LocalVerifiedBackupCoverageV1?,
            verifier: com.ukkera.pos.recovery.RecoveryEvidenceVerifier,
            archiveSegmentSink: com.ukkera.pos.database.LocalCompactedArchiveSinkV1?,
            alreadyArchivedThroughSequence: Long?,
            policy: com.ukkera.pos.database.BranchOperationalCompactionPolicyV1,
        ): com.ukkera.pos.database.LocalMasterCompactionOutcomeV1 =
            service?.executeBackupGatedCompaction(
                now = now,
                backupCoverage = backupCoverage,
                verifier = verifier,
                archiveSegmentSink = archiveSegmentSink,
                alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
                policy = policy,
            ) ?: com.ukkera.pos.database.LocalMasterCompactionOutcomeV1.Unavailable

        override fun denyNewWork() {
            service?.denyNewWork()
            refreshHostingState()
        }

        override suspend fun quiesceAndClose(): Boolean {
            val svc = service ?: run {
                if (masterTransfer === this) masterTransfer = null
                refreshHostingState()
                return true
            }
            val closed = svc.quiesceAndClose()
            if (closed && masterTransfer === this) {
                masterTransfer = null
                service = null
                commerce = null
            }
            refreshHostingState()
            return closed
        }
    }

    private inner class Lifecycle : LocalSetupLifecycleMaster {
        private var service: IosSelfOwnedMasterService? = null
        fun capture(svc: IosSelfOwnedMasterService) { service = svc }
        override val mode: StateFlow<LocalMasterLifecycleMode> get() = requireNotNull(service).mode
        override suspend fun authenticateAndApplyLifecycle(
            login: LocalLoginIdentifier,
            password: CharArray,
            request: LocalMasterLifecycleRequest,
        ): LocalMasterLifecycleResult = requireNotNull(service).authenticateAndApplyLifecycle(login, password, request)
        override fun denyNewWork() { service?.denyNewWork() }
        override suspend fun quiesceAndClose(): Boolean {
            val svc = service ?: run {
                if (lifecycleTransfer === this) lifecycleTransfer = null
                return true
            }
            val closed = svc.quiesceAndClose()
            if (closed && lifecycleTransfer === this) {
                lifecycleTransfer = null
                service = null
            }
            return closed
        }
    }

    private inner class Client(
        val gateway: LocalEndpointBranchGateway,
        private val connectionFlow: MutableStateFlow<LocalMasterClientConnection?>,
        private val credJournal: IosEncryptedClientCredentialJournal,
        private val intentJournal: IosEncryptedClientIntentJournal,
    ) : LocalSetupClient {
        val owner: IosLocalSetupNativeServices get() = this@IosLocalSetupNativeServices
        @kotlin.concurrent.Volatile
        private var active = true
        @kotlin.concurrent.Volatile
        private var closed = false
        private val closeMutex = Mutex()

        override fun isCurrent(): Boolean = active && !closed

        fun activeClientArchivePruners(): List<LocalClientArchivePruner> =
            if (!isCurrent()) emptyList() else listOfNotNull(intentJournal.clientArchivePrunerOrNull())

        override fun denyNewWork() {
            active = false
            connectionFlow.value = null
        }

        override suspend fun close() = withContext(NonCancellable) {
            closeMutex.withLock {
                if (closed) return@withLock
                active = false
                connectionFlow.value = null
                var firstError: Throwable? = null
                try { gateway.closeAndAwait() } catch (t: Throwable) { firstError = t }
                try { intentJournal.close() } catch (t: Throwable) {
                    if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
                }
                try { credJournal.close() } catch (t: Throwable) {
                    if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
                }
                if (firstError == null) {
                    closed = true
                    if (clientTransfer === this@Client) clientTransfer = null
                } else {
                    throw firstError!!
                }
            }
        }

        override suspend fun prepareEmployeeEnrollment(requestId: DomainId, definition: LocalAccountProvisioning) =
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        override suspend fun approveEmployeeEnrollment(action: LocalEmployeeEnrollmentAction, headLogin: String, headSecret: CharArray): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> {
            headSecret.fill('\u0000')
            return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
        override suspend fun recoverEmployeeEnrollmentApproval(originalActionId: DomainId) =
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        override suspend fun recoverEmployeeEnrollmentConnection(originalActionId: DomainId) =
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        override suspend fun reviewEmployeeEnrollment(originalActionId: DomainId) =
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        override suspend fun retainedEmployeeEnrollments(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
            LocalCompanyAuthorityResult.Value(emptyList())
        override suspend fun enrollApprovedEmployee(originalRequestId: DomainId, password: CharArray): LocalEnrollmentResult {
            password.fill('\u0000')
            return LocalEnrollmentResult.Rejected(LocalServiceProblem.NOT_IMPLEMENTED)
        }
        override suspend fun lookupEmployeeEnrollment(originalRequestId: DomainId): LocalEnrollmentResult =
            LocalEnrollmentResult.Unresolved
        override suspend fun acquireEmployeeIntentJournal(originalRequestId: DomainId, action: NativeEmployeeClientJournalAction): Boolean = false
    }

    public companion object {
        private fun openOrCreateProdCredJournal(
            owner: LocalClientDeviceIdentity,
            access: IosJournalNamespaceAccess,
            key: IosSelfOwnedStorageKey,
            journalId: DomainId,
            create: Boolean,
        ): IosEncryptedClientCredentialJournal =
            if (create) IosEncryptedClientCredentialJournal.createNewFromAccess(owner, access, key, journalId, isSimulatorFixture = false)
            else IosEncryptedClientCredentialJournal.openExistingFromAccess(owner, access, key, journalId, isSimulatorFixture = false)

        private fun openOrCreateProdIntentJournal(
            owner: LocalClientIdentity,
            access: IosJournalNamespaceAccess,
            key: IosSelfOwnedStorageKey,
            journalId: DomainId,
            create: Boolean,
        ): IosEncryptedClientIntentJournal =
            if (create) IosEncryptedClientIntentJournal.createNewFromAccess(owner, access, key, journalId, isSimulatorFixture = false)
            else IosEncryptedClientIntentJournal.openExistingFromAccess(owner, access, key, journalId, isSimulatorFixture = false)

        /** Production iOS Master setup services bound to OS Application Support and verified bundle identity. */
        public fun production(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            localClient: LocalClientPublication = LocalClientPublication(),
        ): IosLocalSetupNativeServices = IosLocalSetupNativeServices(
            composition = composition,
            expectedTarget = expectedTarget,
            containerBase = IosSetupFs.applicationSupportBase(),
            isSimulatorFixture = false,
            pauseBeforeExplicitAck = false,
            localClient = localClient,
        )

        /** Simulator-fixture iOS Master setup services over a synthetic container base (#436, #447). */
        public fun forSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String,
            pauseBeforeExplicitAck: Boolean = false,
            localClient: LocalClientPublication = LocalClientPublication(),
        ): IosLocalSetupNativeServices = IosLocalSetupNativeServices(
            composition = composition,
            expectedTarget = expectedTarget,
            containerBase = containerBase,
            isSimulatorFixture = true,
            pauseBeforeExplicitAck = pauseBeforeExplicitAck,
            localClient = localClient,
        )
    }
}

/**
 * Genuine Client-only iOS installation host (E3-033 / #436).
 *
 * Owns ONLY Client-side custody ([IosClientPairingTarget], encrypted client journals,
 * [IosLocalClientBranchRuntime], and optional [IosOriginalRpcClientOwner] over `RpcPlatform.ios()`)
 * with ZERO Master Room database custody. Connects strictly to an approved Master, requires
 * current employee sign-in, publishes into [localClient] (`LocalClientRole.CLIENT`), and enforces
 * confirmed close/cleanup.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosPairedClientInstallation private constructor(
    public val target: IosClientPairingTarget,
    public val runtime: IosLocalClientBranchRuntime,
    public val localClient: LocalClientPublication,
    private val rpcScope: CoroutineScope,
    private val rpcClientOwner: IosOriginalRpcClientOwner?,
) {
    private val closeMutex = Mutex()
    @kotlin.concurrent.Volatile
    private var closed = false
    private val pubOwner = Any()

    /** Hash-chain-preserving >90-day client archive pruner for this paired iOS Client (#730). */
    public fun asClientArchivePruner(): LocalClientArchivePruner = LocalClientArchivePruner { cutoff, minimumRetainedSegments ->
        if (closed) {
            LocalClientArchivePruneOutcomeV1.Unavailable
        } else {
            runtime.asClientArchivePruner().pruneOlderThan(cutoff, minimumRetainedSegments)
        }
    }

    init {
        localClient.publish(
            owner = pubOwner,
            gateway = runtime.branchGateway,
            role = LocalClientRole.CLIENT,
            isCurrent = { !closed },
            denyNewWork = { runCatching { runtime.updateConnection(null) } },
        )
    }

    public fun attachApprovedMasterConnection(connection: LocalMasterClientConnection) {
        check(!closed) { "iOS Client installation is closed" }
        runtime.updateConnection(connection)
    }

    public fun withdrawConnection() {
        if (!closed) {
            runCatching { runtime.updateConnection(null) }
        }
    }

    public suspend fun acquireRpcClientIdentity(): dev.p2pkit.rpc.RpcLocalIdentity? =
        rpcClientOwner?.acquireIdentity()

    public suspend fun close(): Unit = withContext(NonCancellable) {
        closeMutex.withLock {
            if (closed) return@withLock
            localClient.withdraw(pubOwner)
            var firstError: Throwable? = null
            try { rpcClientOwner?.close() } catch (t: Throwable) { firstError = t }
            try { rpcScope.cancel() } catch (_: Throwable) { }
            try { runtime.close() } catch (t: Throwable) {
                if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
            }
            if (firstError == null) {
                closed = true
            } else {
                throw firstError!!
            }
        }
    }

    public companion object {
        /**
         * Composes a Client-only iOS installation on a synthetic container pinned to an approved
         * Master's fingerprint, with optional real P2pKit `RpcPlatform.ios()` LAN Client owner.
         */
        public suspend fun createOrReopenForSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String,
            scope: BranchScope,
            actorId: DomainId,
            deviceName: String,
            approvedMasterDeviceId: DomainId,
            approvedMasterPeerId: PeerId,
            approvedMasterFingerprint: PeerFingerprint,
            approvedMasterDeviceName: String,
            explicitDeviceId: DomainId = DomainId.random(),
            lan: OrganizationLan? = null,
            localClient: LocalClientPublication = LocalClientPublication(),
        ): IosPairedClientInstallation {
            val existing = IosClientPairingTarget.openExistingForSimulatorFixture(composition, expectedTarget, containerBase)
            val isNew = existing == null
            val target = existing ?: IosClientPairingTarget.prepareForSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = containerBase,
                scope = scope,
                deviceName = deviceName,
                deviceId = explicitDeviceId,
            ).also {
                it.recordApprovedMasterPin(
                    masterDeviceId = approvedMasterDeviceId,
                    masterPeerId = approvedMasterPeerId,
                    masterFingerprint = approvedMasterFingerprint,
                    masterDeviceName = approvedMasterDeviceName,
                )
            }
            val access = target.asJournalAccess()
            val credOwner = LocalClientDeviceIdentity(target.scope, target.deviceId)
            val intentOwner = LocalClientIdentity(target.scope, actorId, target.deviceId)
            val credJournalId = iosProfileKeyId(composition, "client-cred-${target.allocationId.value}")
            val intentJournalId = iosProfileKeyId(composition, "client-intent-${target.allocationId.value}-${actorId.value}")
            val credJournal = if (isNew) {
                IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwner, access, target.storageKey, credJournalId)
            } else {
                IosEncryptedClientCredentialJournal.openExistingForSimulatorFixture(credOwner, access, target.storageKey, credJournalId)
            }
            val intentJournal = if (isNew) {
                IosEncryptedClientIntentJournal.createNewForSimulatorFixture(intentOwner, access, target.storageKey, intentJournalId)
            } else {
                IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(intentOwner, access, target.storageKey, intentJournalId)
            }
            val runtime = IosLocalClientBranchRuntime.composeForSimulatorFixture(
                scope = target.scope,
                deviceId = target.deviceId,
                assertNamespaceContinuity = target::assertContinuity,
                closeClientNamespace = target::close,
                sdkIdentity = target.sdkIdentity,
                credentialJournal = credJournal,
                compositionMode = composition.mode,
            )
            runtime.attachActorIntentJournal(intentJournal)
            val rpcScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val rpcClient = lan?.let {
                IosOriginalRpcClientOwner(
                    scope = rpcScope,
                    appId = target.appId,
                    deviceName = target.deviceName,
                    lan = it,
                    approvedMasterFingerprint = requireNotNull(target.approvedMasterFingerprint),
                )
            }
            return IosPairedClientInstallation(target, runtime, localClient, rpcScope, rpcClient)
        }
    }
}
