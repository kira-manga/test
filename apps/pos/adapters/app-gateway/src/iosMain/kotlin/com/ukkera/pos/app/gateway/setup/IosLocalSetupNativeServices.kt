package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.gateway.IosEncryptedClientCredentialJournal
import com.ukkera.pos.app.gateway.IosEncryptedClientIntentJournal
import com.ukkera.pos.app.gateway.IosJournalNamespaceAccess
import com.ukkera.pos.app.gateway.IosLocalClientBranchRuntime
import com.ukkera.pos.app.gateway.LocalAuthenticatedClientIntentJournalSource
import com.ukkera.pos.app.gateway.LocalAuthenticationOnlyConnection
import com.ukkera.pos.app.gateway.LocalBranchDisplayLabels
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.app.gateway.LocalClientIntentJournal
import com.ukkera.pos.app.gateway.LocalClientIntentJournalSource
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.LocalDirectoryClientConnection
import com.ukkera.pos.app.gateway.LocalEndpointBranchGateway
import com.ukkera.pos.app.gateway.LocalMasterClientConnection
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.gateway.LocalRemoteBusinessClientConnection
import com.ukkera.pos.app.gateway.LocalWorkflowInstallation
import com.ukkera.pos.app.gateway.iosIntentJournalScope
import com.ukkera.pos.app.gateway.localPairedClientConnection
import com.ukkera.pos.app.setup.LocalSetupLanDiscoveredMaster
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.LocalCatalogReturnPolicySource
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.catalog.store.UnavailableCompanyPublicationSignatureVerifier
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.database.IosSelfOwnedMasterOpenResult
import com.ukkera.pos.database.IosSelfOwnedMasterService
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalOriginalInstallationSetup
import com.ukkera.pos.database.UnavailablePhysicalRecordingExecutionGate
import com.ukkera.pos.rpc.IosOriginalRpcClientOwner
import com.ukkera.pos.rpc.IosOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcAuthenticationSource
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcClientRecoveryNetworkUnavailable
import com.ukkera.pos.rpc.LocalRpcFactoryOwner
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosClientPairingTarget
import com.ukkera.pos.security.IosFreshDevicePairingSdkFacts
import com.ukkera.pos.security.IosFreshDevicePairingTarget
import com.ukkera.pos.security.IosKeychainSdkIdentityStore
import com.ukkera.pos.security.IosOriginalBootSession
import com.ukkera.pos.security.IosOriginalTargetCustody
import com.ukkera.pos.security.IosPairedClientJournalCustody
import com.ukkera.pos.security.IosSelfOwnedEnrollmentSource
import com.ukkera.pos.security.IosSelfOwnedInstallationOwner
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingApproval
import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingTargetDescriptor
import com.ukkera.pos.security.LocalDevicePairingTargetReference
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalDeviceReadmissionDefinitionV1
import com.ukkera.pos.security.LocalDeviceReadmissionModeV1
import com.ukkera.pos.security.LocalEmployeeEnrollmentAction
import com.ukkera.pos.security.LocalEmployeeEnrollmentAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeeEnrollmentDefinition
import com.ukkera.pos.security.LocalEmployeeEnrollmentReference
import com.ukkera.pos.security.LocalEmployeePolicyActivationAction
import com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeePolicyActivationReference
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.LocalMasterSdkOriginalV3
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalOriginalPairingTargetResult
import com.ukkera.pos.security.LocalPairedDeviceCredentialJournalAction
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.SelfOwnedIosNativeReadResultV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeReadResult
import com.ukkera.pos.security.iosProfileKeyId
import com.ukkera.pos.security.readOriginalBusinessPublications
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.rpc.ios
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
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

@OptIn(ExperimentalForeignApi::class)
private fun IosPairedClientJournalCustody.asJournalAccess(): IosJournalNamespaceAccess =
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

private inline fun <T> NSRecursiveLock.withIosLock(block: () -> T): T {
    lock()
    return try {
        block()
    } finally {
        unlock()
    }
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
    private val deviceAdmissionIntents = LocalDeviceAdmissionIntents(
        IosFileSetupIntentStorage("$setupStateDir/device-admission-intents", enforceProtection),
    )
    private val freshDevicePairingIntents = LocalFreshDevicePairingIntents(
        targetStorage = IosFileSetupIntentStorage("$setupStateDir/fresh-target-intents", enforceProtection, allowUnlinkedClear = true),
        masterStorage = IosFileSetupIntentStorage("$setupStateDir/fresh-master-intents", enforceProtection),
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
    private var freshTargetTransfer: FreshDeviceTarget? = null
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
            freshTargetTransfer?.activeClientArchivePruners()?.let(::addAll)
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

    override suspend fun prepareFreshDeviceTarget(
        scope: BranchScope,
        capabilities: Set<String>,
    ): LocalSetupFreshDeviceTargetOpenResult = acquireFreshDeviceTarget {
        if (isSimulatorFixture) {
            IosFreshDevicePairingTarget.prepareForSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = containerBase,
                scope = scope,
                capabilities = capabilities,
            )
        } else {
            IosFreshDevicePairingTarget.prepareProduction(
                composition = composition,
                expectedTarget = expectedTarget,
                scope = scope,
                capabilities = capabilities,
            )
        }
    }

    override suspend fun openOriginalFreshDeviceTarget(): LocalSetupFreshDeviceTargetOpenResult =
        acquireFreshDeviceTarget {
            if (isSimulatorFixture) {
                IosFreshDevicePairingTarget.openExistingForSimulatorFixture(
                    composition = composition,
                    expectedTarget = expectedTarget,
                    containerBase = containerBase,
                )
            } else {
                IosFreshDevicePairingTarget.openExistingProduction(
                    composition = composition,
                    expectedTarget = expectedTarget,
                )
            }
        }

    override suspend fun purgeUnlinkedFreshDeviceTarget(): Boolean {
        if (freshTargetTransfer != null) return false
        return if (isSimulatorFixture) {
            IosFreshDevicePairingTarget.purgeUnlinkedForSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = containerBase,
            )
        } else {
            IosFreshDevicePairingTarget.purgeUnlinkedProduction(
                composition = composition,
                expectedTarget = expectedTarget,
            )
        }
    }

    private suspend fun acquireFreshDeviceTarget(
        factory: suspend () -> IosFreshDevicePairingTarget,
    ): LocalSetupFreshDeviceTargetOpenResult {
        check(freshTargetTransfer == null) { "iOS fresh-device target slot already active" }
        val holder = FreshDeviceTarget()
        freshTargetTransfer = holder
        return try {
            holder.capture(factory())
            LocalSetupFreshDeviceTargetOpenResult.Opened(holder)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            val reason = IosFreshDevicePairingTarget.knownRefusalReason(failure) ?: throw failure
            PosDiag.warn(
                component = "ios.setup.native",
                event = "fresh_target_acquire_refused",
                fields = mapOf("reason" to reason.name),
                error = failure,
            )
            freshTargetTransfer = null
            LocalSetupFreshDeviceTargetOpenResult.Unresolved(
                reason = reason,
                original = null,
                cleanPreOpenRefusal = true,
            )
        }
    }

    override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult {
        check(masterTransfer == null) { "iOS Master slot already active" }
        val holder = Master()
        val opened = LocalSetupMasterOpenResult.Opened(holder)
        masterTransfer = holder
        val publications = when (val read = context.readOriginalBusinessPublications()) {
            is LocalCompanyAuthorityResult.Value -> read.value
            is LocalCompanyAuthorityResult.Unavailable -> null
        }
        val signatures = publications?.let { NativeCompanyPublicationSignatureVerifier(it.trust) }
            ?: UnavailableCompanyPublicationSignatureVerifier
        val commerce = LocalBranchCommerceRegistry(
            signatures = signatures,
            returnPolicy = LocalCatalogReturnPolicySource(signatures),
            recordingCapacity = UnavailableSalesRecordingCapacity,
            physicalRecordingCapacity = UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications,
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
                holder.capture(native.service, commerce, publications)
                runCatching { native.service.readAdmittedLanDevices() }
                    .getOrDefault(emptyMap())
                    .forEach { (fp, devId) -> holder.addTrustedClientFingerprint(fp, devId) }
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
            companyPublications = actual.publications,
            companyAutoApproveCredentials = headCustody.autoApproveCredentialsProvider(),
            installationId = c.installationId,
            currentLifetime = { runCatching { service.room.assertActive(); true }.getOrDefault(false) },
        )
        val connFlow = MutableStateFlow<LocalMasterClientConnection?>(connection)
        val intentJournalsLock = NSRecursiveLock()
        val intentJournals = linkedMapOf<LocalClientIdentity, IosEncryptedClientIntentJournal>(
            intentOwner to intentJournal,
        )
        val intents = LocalClientIntentJournalSource { owner ->
            intentJournalsLock.withIosLock { intentJournals[owner] }
        }
        val gateway = LocalEndpointBranchGateway(
            connections = connFlow.asStateFlow(),
            credentials = credJournal,
            intents = intents,
            dispatcher = Dispatchers.IO,
        )
        val holder = Client(service, gateway, connFlow, credJournal, intentJournalsLock, intentJournals)
        clientTransfer = holder
        return holder
    }

    private inner class IosEmployeeConnection(
        override val approval: LocalEmployeeEnrollmentAuthorityReceipt,
    ) : LocalSetupEmployeeConnection {
        val owner: IosLocalSetupNativeServices get() = this@IosLocalSetupNativeServices
        override val requested: LocalEmployeeEnrollmentDefinition get() = approval.requested
        override val originalRequestId: DomainId get() = approval.requested.request.requestId
        override val originalActionId: DomainId get() = approval.originalActionId
        override val actorId: DomainId get() = approval.requested.request.targetId
    }

    override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean =
        connection is IosEmployeeConnection && connection.owner === this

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

    override fun publishLanAuthentication(
        owner: Any,
        client: LocalSetupLanClient,
        authentication: LocalSetupLanAuthentication,
    ) {
        val actual = client as? LanClient
        check(actual != null && freshTargetTransfer?.owns(actual) == true && actual.owns(authentication))
        localClient.publish(owner, authentication.gateway, LocalClientRole.CLIENT, authentication::isCurrent, authentication::denyNewWork)
        refreshHostingState()
    }

    override fun retainLanClient(
        target: LocalSetupFreshDeviceTarget,
        scope: CoroutineScope,
        originalPairingActionId: DomainId,
        settings: LocalSetupLanSettings,
    ): LocalSetupLanClient {
        val actual = target as? FreshDeviceTarget
        check(actual != null && actual.owner === this && freshTargetTransfer === actual)
        return actual.retainLanClient(scope, originalPairingActionId, settings)
    }

    override fun retainLanHost(
        master: LocalSetupMaster,
        scope: CoroutineScope,
        settings: LocalSetupLanSettings,
    ): LocalSetupLanHost = retainLanHost(master, scope, settings, null)

    override fun retainLanHost(
        master: LocalSetupMaster,
        scope: CoroutineScope,
        settings: LocalSetupLanSettings,
        selfRegistrationHandler: com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler?,
    ): LocalSetupLanHost {
        val actual = master as? Master
        check(actual != null && actual.owner === this && masterTransfer === actual)
        val service = requireNotNull(actual.service)
        val appId = compositionProfile.appId(service.scope)
        val persistedDeviceName = runCatching { service.custody.readMasterSdkOriginal()?.exactDeviceName }.getOrNull()
        val hostDeviceName = persistedDeviceName ?: compositionProfile.deviceName(service.coordinates.deviceId)
        val rpcTrust = service.acquireRpcTrust()
        val peerRegistration = service.acquireRpcPeerRegistration(appId)
        val rpcHost = IosOriginalRpcHostOwner(
            scope = scope,
            appId = appId,
            deviceName = hostDeviceName,
            lan = settings.lan,
            trustedClientsProvider = { actual.trustedClientFingerprints() },
            advertise = settings.advertiseHost,
            selfRegistrationHandler = selfRegistrationHandler,
            deviceIdForFingerprint = { fp -> actual.deviceIdForTrustedFingerprint(fp) },
            peerRegistration = peerRegistration,
            rpcTrust = rpcTrust,
        )
        actual.attachLanHost(rpcHost)
        return object : LocalSetupLanHost {
            override suspend fun start(): LocalSetupLanEndpoint {
                // Capture and persist the immutable iOS Master SDK original identity before starting LAN traffic.
                val identity = rpcHost.acquireIdentity()
                service.ensureMasterSdkOriginal { exactAppId, _ ->
                    LocalMasterSdkOriginalV3.capture(
                        originalAcquisitionId = DomainId.random(),
                        allocation = service.custody.allocationCommitment,
                        installedTarget = service.custody.targetBinding,
                        appId = exactAppId,
                        peerId = identity.peerId,
                        fingerprint = identity.fingerprint,
                        pairingQr = identity.pairingQr,
                        exactDeviceName = identity.deviceName,
                    )
                }
                val ep = rpcHost.start()
                refreshHostingState()
                return LocalSetupLanEndpoint(ep.address, ep.port)
            }
            override suspend fun endpoint(): LocalSetupLanEndpoint {
                val ep = rpcHost.endpoint()
                return LocalSetupLanEndpoint(ep.address, ep.port)
            }
            override suspend fun close() {
                actual.detachLanHost(rpcHost)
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
        actual.addTrustedClientFingerprint(peerFingerprint, deviceId)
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
            companyPublications = actual.publications,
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

    private val headCustody: LocalMasterHeadCustody =
        createPlatformMasterHeadCustody("ios-master-${composition.directoryLabel}")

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
        deviceAdmissionIntents = deviceAdmissionIntents,
        freshDevicePairingIntents = freshDevicePairingIntents,
        lifecycleIntents = lifecycleIntents,
        stopBindingIntents = stopBindingIntents,
        lanLaunchRecord = lanLaunchRecord,
        headCustody = headCustody,
    )

    private inner class FreshDeviceTarget : LocalSetupFreshDeviceTarget {
        override val compositionProfile: LocalCompositionSdkProfileV1? get() = acquired?.compositionProfile
        val owner: IosLocalSetupNativeServices get() = this@IosLocalSetupNativeServices
        private val attachmentLock = NSRecursiveLock()
        @kotlin.concurrent.Volatile
        private var acquired: IosFreshDevicePairingTarget? = null
        private var denied = false
        private var lanClient: LanClient? = null
        val value: IosFreshDevicePairingTarget get() = checkNotNull(acquired)

        fun capture(target: IosFreshDevicePairingTarget) {
            acquired = target
        }

        fun owns(client: LanClient): Boolean = attachmentLock.withIosLock { !denied && lanClient === client }

        fun activeClientArchivePruners(): List<LocalClientArchivePruner> = attachmentLock.withIosLock {
            if (denied) emptyList() else lanClient?.activeClientArchivePruners().orEmpty()
        }

        fun retainLanClient(
            scope: CoroutineScope,
            originalPairingActionId: DomainId,
            settings: LocalSetupLanSettings,
        ): LanClient = attachmentLock.withIosLock {
            check(freshTargetTransfer === this)
            lanClient?.let { it.requireSelection(scope, originalPairingActionId, settings); return@withIosLock it }
            check(!denied) { "iOS fresh-device target is retired" }
            val holder = LanClient(scope, originalPairingActionId, settings, this, value)
            lanClient = holder
            try {
                holder.capture(
                    LocalOriginalRpcClientOwner.retainRecoverableExisting(
                        applicationScope = scope,
                        target = value,
                        originalPairingActionId = originalPairingActionId,
                        lan = settings.lan,
                        platform = { RpcPlatform.ios() },
                        requireNetwork = {},
                    ),
                )
                holder
            } catch (failure: Throwable) {
                holder.retainFailure(failure)
                throw failure
            }
        }

        private suspend fun <T> runTarget(
            action: suspend (IosFreshDevicePairingTarget) -> T,
        ): LocalSetupFreshDeviceTargetResult<T> {
            val current = attachmentLock.withIosLock { if (denied || lanClient != null) null else acquired }
                ?: return LocalSetupFreshDeviceTargetResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            return try {
                LocalSetupFreshDeviceTargetResult.Value(withContext(Dispatchers.IO) { action(current) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                val reason = IosFreshDevicePairingTarget.knownRefusalReason(failure) ?: throw failure
                LocalSetupFreshDeviceTargetResult.Unavailable(reason)
            }
        }

        private fun <T> fromTargetResult(result: LocalOriginalPairingTargetResult<T>): LocalSetupFreshDeviceTargetResult<T> =
            when (result) {
                is LocalOriginalPairingTargetResult.Value -> LocalSetupFreshDeviceTargetResult.Value(result.value)
                is LocalOriginalPairingTargetResult.Unavailable -> LocalSetupFreshDeviceTargetResult.Unavailable(result.reason)
            }

        override suspend fun original(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            runTarget { it.original() }

        override suspend fun recoverApprovedReference(
            originalPairingActionId: DomainId,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            runTarget { it.recoverApprovedReference(originalPairingActionId) }

        override suspend fun descriptor(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetDescriptor> =
            runTarget { it.descriptor() }

        override suspend fun acquireSdkIdentity(
            appId: AppId,
            deviceName: String,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> = runTarget { target ->
            target.acquireSdkIdentity(appId, deviceName) { exactAppId, exactDeviceName ->
                captureIosRpcClientIdentity(exactAppId, exactDeviceName)
            }
        }

        override suspend fun recoverSdkIdentity(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> =
            runTarget { it.recoverSdkIdentity() }

        override suspend fun respond(
            challenge: LocalDevicePairingChallenge,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            runTarget { it.respond(challenge) }

        override suspend fun respondReadmission(
            challenge: LocalDevicePairingChallenge,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            runTarget { it.respondReadmission(challenge) }

        override suspend fun recoverChallenge(
            originalPairingActionId: DomainId,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingChallenge> =
            runTarget { it.recoverChallenge(originalPairingActionId) }

        override suspend fun recoverPossession(
            originalPairingActionId: DomainId,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            runTarget { it.recoverPossession(originalPairingActionId) }

        override suspend fun importApprovedMaster(
            transfer: LocalDevicePairingMasterTransfer,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> =
            runTarget { it.importApprovedMaster(transfer) }

        override suspend fun recoverApprovedMaster(
            originalPairingActionId: DomainId,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> {
            val current = attachmentLock.withIosLock { if (denied || lanClient != null) null else acquired }
                ?: return LocalSetupFreshDeviceTargetResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            return fromTargetResult(withContext(Dispatchers.IO) { current.recoverApprovedMasterData(originalPairingActionId) })
        }

        override suspend fun beginAfterKnownUnsigned(
            retirement: LocalDevicePairingUnsignedRetirement,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            runTarget { it.beginAfterKnownUnsigned(retirement) }

        override suspend fun recoverAfterKnownUnsigned(
            retirement: LocalDevicePairingUnsignedRetirement,
        ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            runTarget { it.recoverAfterKnownUnsigned(retirement) }

        override fun denyNewWork() {
            attachmentLock.withIosLock {
                denied = true
                if (lanClient == null) acquired?.denyNewWork()
            }
        }

        override suspend fun close() {
            denyNewWork()
            val attachment = attachmentLock.withIosLock { lanClient }
            if (attachment == null) {
                acquired?.close()
            } else {
                attachment.close()
            }
            check(freshTargetTransfer === this)
            freshTargetTransfer = null
        }
    }

    private inner class LanClient(
        private val retainedScope: CoroutineScope,
        private val originalPairingActionId: DomainId,
        private val settings: LocalSetupLanSettings,
        private val source: FreshDeviceTarget,
        private val target: IosFreshDevicePairingTarget,
    ) : LocalSetupLanClient {
        private val captured = CompletableDeferred<LocalOriginalRpcClientOwner>()
        private val gate = Mutex()
        private val stateLock = NSRecursiveLock()
        @kotlin.concurrent.Volatile
        private var denied = false
        private val ownedJob = SupervisorJob()
        private val owned = CoroutineScope(retainedScope.coroutineContext.minusKey(Job) + ownedJob)
        private var preparing: Deferred<LocalOriginalRpcClientOwner>? = null
        private var discovering: Deferred<Unit>? = null
        private var selectedCandidateId: DomainId? = null
        private var connecting: Deferred<Unit>? = null
        private var selectedEndpoint: LocalSetupLanEndpoint? = null
        private var closing: Deferred<Unit>? = null
        private var recovering: Deferred<Unit>? = null
        @kotlin.concurrent.Volatile
        private var activeSettings: LocalSetupLanSettings = settings
        private var networkReselectionRequired: Boolean = false
        @kotlin.concurrent.Volatile
        private var transportChanging: Boolean = false
        @kotlin.concurrent.Volatile
        private var journalCustody: IosPairedClientJournalCustody? = null
        @kotlin.concurrent.Volatile
        private var credentialJournal: IosEncryptedClientCredentialJournal? = null
        @kotlin.concurrent.Volatile
        private var actorIntentSource: IosPairedDeviceActorIntentSource? = null
        @kotlin.concurrent.Volatile
        private var authentication: LanAuthentication? = null
        private val retired = CompletableDeferred<Unit>()
        private var denialFailure: Throwable? = null

        init {
            retainedScope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    retired.await()
                } finally {
                    withContext(NonCancellable) {
                        try {
                            close()
                        } catch (_: Exception) {
                            /* Owner remains retained. */
                        }
                    }
                }
            }
        }

        fun capture(value: LocalOriginalRpcClientOwner) {
            check(captured.complete(value))
        }

        fun retainFailure(failure: Throwable) {
            captured.completeExceptionally(failure)
        }

        fun requireSelection(scope: CoroutineScope, actionId: DomainId, selection: LocalSetupLanSettings) {
            check(retainedScope === scope && originalPairingActionId == actionId && activeSettings.sameSelection(selection)) {
                "Original iOS Client attachment differs"
            }
        }

        fun owns(value: LocalSetupLanAuthentication): Boolean = stateLock.withIosLock {
            authentication === value && value.isCurrent()
        }

        fun activeClientArchivePruners(): List<LocalClientArchivePruner> =
            actorIntentSource?.activeClientArchivePruners().orEmpty()

        private fun current(): Boolean =
            !denied && source.owns(this) && retainedScope.coroutineContext[Job]?.isActive == true

        private fun workCurrent(): Boolean = current() && !transportChanging

        private fun recordDenialFailure(failure: Throwable) {
            stateLock.withIosLock {
                if (denialFailure == null) denialFailure = failure
            }
        }

        override val discoveredMasters: Flow<List<LocalSetupLanDiscoveredMaster>> = flow {
            captured.await().discoveredMasters.collect { entries ->
                emit(
                    if (current()) {
                        entries.map { entry ->
                            LocalSetupLanDiscoveredMaster(
                                candidateId = entry.candidateId,
                                displayName = entry.displayName,
                                fingerprint = entry.fingerprint,
                                matchesOriginalMaster = entry.matchesOriginalMaster,
                            )
                        }
                    } else {
                        emptyList()
                    },
                )
            }
        }

        private suspend fun prepareOwned(): LocalOriginalRpcClientOwner {
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                check(current()) { "Original iOS Client attachment is retired" }
                preparing ?: owned.async(start = CoroutineStart.LAZY) {
                    val rpc = captured.await()
                    settings.credentialAction?.let { action ->
                        check(current())
                        // Acquire independent journal custody BEFORE rpc.acquire()/connect() closes target.
                        val approved = when (val res = withContext(Dispatchers.IO) { target.recoverApprovedMasterData(originalPairingActionId) }) {
                            is LocalOriginalPairingTargetResult.Value -> res.value
                            is LocalOriginalPairingTargetResult.Unavailable ->
                                error("Approved Master readback unavailable for iOS Client journals (${res.reason})")
                        }
                        val allowCreate = action == LocalPairedDeviceCredentialJournalAction.ENROLL
                        val custody = withContext(Dispatchers.IO) {
                            target.openPairedClientJournalCustody(originalPairingActionId, allowCreate)
                        }
                        journalCustody = custody
                        check(current())
                        val access = custody.asJournalAccess()
                        val deviceOwner = LocalClientDeviceIdentity(approved.scope, approved.targetDeviceId)
                        val credJournalId = iosProfileKeyId(composition, "paired-cred-${approved.targetDeviceId.value}")
                        val openedCred = withContext(Dispatchers.IO) {
                            if (allowCreate) {
                                IosEncryptedClientCredentialJournal.createNewFromAccess(
                                    owner = deviceOwner,
                                    namespace = access,
                                    storageKey = custody.storageKey,
                                    journalId = credJournalId,
                                    isSimulatorFixture = isSimulatorFixture,
                                )
                            } else {
                                IosEncryptedClientCredentialJournal.openExistingFromAccess(
                                    owner = deviceOwner,
                                    namespace = access,
                                    storageKey = custody.storageKey,
                                    journalId = credJournalId,
                                    isSimulatorFixture = isSimulatorFixture,
                                )
                            }
                        }
                        credentialJournal = openedCred
                        if (settings.workflow != LocalSetupLanWorkflow.AUTHENTICATION_ONLY) {
                            val intentAction = checkNotNull(settings.actorIntentAction) {
                                "Missing actor intent disposition for iOS business workflow"
                            }
                            actorIntentSource = IosPairedDeviceActorIntentSource(
                                composition = composition,
                                expectedScope = approved.scope,
                                expectedDeviceId = approved.targetDeviceId,
                                custody = custody,
                                access = access,
                                rpc = rpc,
                                actorIntentAction = intentAction,
                                isSimulatorFixture = isSimulatorFixture,
                                parentCurrent = ::current,
                            )
                        }
                    }
                    check(current())
                    rpc
                }.also {
                    preparing = it
                    it.start()
                }
            }
            val rpc = pending.await()
            currentCoroutineContext().ensureActive()
            check(current())
            return rpc
        }

        override suspend fun startDiscovery() {
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                check(workCurrent() && recovering?.isCompleted != false && selectedEndpoint == null && selectedCandidateId == null) {
                    "Original iOS Client discovery is unavailable"
                }
                discovering ?: owned.async(start = CoroutineStart.LAZY) {
                    val rpc = prepareOwned()
                    rpc.startDiscovery()
                    check(current())
                }.also {
                    recovering = null
                    discovering = it
                    it.start()
                }
            }
            pending.await()
            currentCoroutineContext().ensureActive()
            gate.withLock {
                check(workCurrent() && discovering === pending) { "Original iOS discovery generation is retired" }
            }
        }

        override suspend fun connect(endpoint: LocalSetupLanEndpoint) {
            connectSelected(endpoint, null)
        }

        override suspend fun connectDiscovered(candidateId: DomainId) {
            connectSelected(null, candidateId)
        }

        private suspend fun connectSelected(endpoint: LocalSetupLanEndpoint?, candidateId: DomainId?) {
            currentCoroutineContext().ensureActive()
            check((endpoint == null) != (candidateId == null))
            val pending = gate.withLock {
                check(workCurrent() && recovering?.isCompleted != false) { "Original iOS Client attachment is retired" }
                endpoint?.let { activeSettings.validateEndpoint(it) }
                if (connecting != null) {
                    check(selectedEndpoint == endpoint && selectedCandidateId == candidateId) {
                        "Selected Master differs"
                    }
                }
                connecting ?: owned.async(start = CoroutineStart.LAZY) {
                    val rpc = prepareOwned()
                    if (endpoint != null) rpc.connect(activeSettings.validateEndpoint(endpoint))
                    else rpc.connectDiscovered(checkNotNull(candidateId))
                    publishAuthentication(rpc)
                }.also {
                    selectedEndpoint = endpoint
                    selectedCandidateId = candidateId
                    recovering = null
                    connecting = it
                    it.start()
                }
            }
            pending.await()
            currentCoroutineContext().ensureActive()
            gate.withLock {
                check(workCurrent() && connecting === pending) { "Original iOS Client generation is retired" }
            }
            val rpc = captured.await()
            if (endpoint != null) rpc.connect(activeSettings.validateEndpoint(endpoint))
            else rpc.connectDiscovered(checkNotNull(candidateId))
            authentication?.let { check(it.isCurrent()) }
        }

        private suspend fun publishAuthentication(rpc: LocalOriginalRpcClientOwner) {
            check(workCurrent())
            val journal = credentialJournal
            if (journal != null) {
                val approved = checkNotNull(rpc.approvedMaster.value)
                check(journal.owner.scope == approved.scope && journal.owner.deviceId == approved.targetDeviceId)
                val branchInfo = runCatching { rpc.fetchSelfRegistrationBranchInfo() }.getOrNull()
                val labels = LocalBranchDisplayLabels(
                    scope = approved.scope,
                    companyName = branchInfo?.companyName?.takeIf { it.isNotBlank() }
                        ?: approved.masterSdkOriginal.exactDeviceName,
                    branchName = branchInfo?.branchName?.takeIf { it.isNotBlank() }
                        ?: approved.masterSdkOriginal.exactDeviceName,
                )
                val profile = settings.workflow.masterRpcProfile()
                val attachment = if (profile != null) {
                    val endpoint = rpc.directoryClient(profile)
                    val intents = checkNotNull(actorIntentSource) { "iOS actor intent custody is unavailable" }
                    check(endpoint.isCurrent() && intents.isCurrent() && current())
                    val creation = rpc.employeeCreationClient(endpoint)
                    check(creation.isCurrent() && endpoint.isCurrent() && current())
                    val connection = localPairedClientConnection(
                        authentication = endpoint,
                        connectionId = endpoint.connectionId,
                        identity = journal.owner,
                        labels = labels,
                        profile = profile,
                    ) { workCurrent() && intents.isCurrent() && endpoint.isCurrent() }
                    val gateway = when (connection) {
                        is LocalRemoteBusinessClientConnection -> LocalEndpointBranchGateway.remoteBusiness(
                            connections = MutableStateFlow(connection),
                            credentials = journal,
                            intents = intents,
                            creation = creation,
                            dispatcher = Dispatchers.IO,
                        )
                        is LocalDirectoryClientConnection -> LocalEndpointBranchGateway.directoryWithEmployeeCreation(
                            connections = MutableStateFlow(connection),
                            credentials = journal,
                            intents = intents,
                            profile = profile,
                            creation = creation,
                            dispatcher = Dispatchers.IO,
                        )
                        else -> error("iOS business workflow attachment is absent")
                    }
                    LanAuthentication(gateway, endpoint::isCurrent)
                } else {
                    val service = rpc.authenticationService()
                    check(service.isCurrent())
                    val connection = localPairedClientConnection(
                        authentication = service,
                        connectionId = service.connectionId,
                        identity = journal.owner,
                        labels = labels,
                        profile = null,
                    ) { workCurrent() && service.isCurrent() } as LocalAuthenticationOnlyConnection
                    val gateway = LocalEndpointBranchGateway.authenticationOnly(
                        connections = MutableStateFlow(connection),
                        credentials = journal,
                        dispatcher = Dispatchers.IO,
                    )
                    LanAuthentication(gateway, service::isCurrent)
                }
                stateLock.withIosLock { authentication = attachment }
                check(attachment.isCurrent())
            }
        }

        override suspend fun recoverTransport(): Unit = recoverTransport(null)

        override suspend fun retireTransportForReselection() {
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                check(current() && closing == null) { "Original iOS Client attachment is retired" }
                if (networkReselectionRequired && recovering == null) return
                recovering ?: run {
                    check(
                        preparing?.isCompleted == true &&
                            preparing?.isCancelled == false &&
                            (discovering != null || connecting != null),
                    ) { "Original iOS native preparation is unconfirmed" }
                    val oldDiscovery = discovering
                    val oldConnection = connecting
                    transportChanging = true
                    try {
                        authentication?.denyNewWork()
                    } catch (failure: Throwable) {
                        recordDenialFailure(failure)
                    }
                    owned.async(start = CoroutineStart.LAZY) {
                        oldDiscovery?.join()
                        oldConnection?.join()
                        authentication?.let { old ->
                            old.denyNewWork()
                            old.actualGateway.closeAndAwait()
                        }
                        stateLock.withIosLock { denialFailure }?.let { throw it }
                        val rpc = checkNotNull(preparing).await()
                        rpc.retireTransportForReselection()
                        gate.withLock {
                            check(current() && closing == null && actorIntentSource?.isCurrent() != false) {
                                "Recovered iOS native Client attachment is retired"
                            }
                            stateLock.withIosLock { authentication = null }
                            discovering = null
                            connecting = null
                            selectedEndpoint = null
                            selectedCandidateId = null
                            networkReselectionRequired = true
                            recovering = null
                        }
                    }.also {
                        recovering = it
                        it.start()
                    }
                }
            }
            pending.await()
            currentCoroutineContext().ensureActive()
        }

        override suspend fun recoverTransport(replacement: LocalSetupLanSettings?) {
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                check(current() && closing == null) { "Original iOS Client attachment is retired" }
                if (replacement != null) {
                    require(activeSettings.sameCustodyAndWorkflow(replacement)) {
                        "Network reselection cannot change workflow or credential custody"
                    }
                }
                recovering ?: run {
                    check(
                        preparing?.isCompleted == true &&
                            preparing?.isCancelled == false &&
                            (networkReselectionRequired || discovering != null || connecting != null),
                    ) { "Original iOS native preparation is unconfirmed" }
                    val oldDiscovery = discovering
                    val oldConnection = connecting
                    transportChanging = true
                    try {
                        authentication?.denyNewWork()
                    } catch (failure: Throwable) {
                        recordDenialFailure(failure)
                    }
                    owned.async(start = CoroutineStart.LAZY) {
                        oldDiscovery?.join()
                        oldConnection?.join()
                        authentication?.let { old ->
                            old.denyNewWork()
                            old.actualGateway.closeAndAwait()
                        }
                        stateLock.withIosLock { denialFailure }?.let { throw it }
                        val rpc = checkNotNull(preparing).await()
                        try {
                            rpc.recoverTransport(replacement?.lan)
                        } catch (networkUnavailable: LocalRpcClientRecoveryNetworkUnavailable) {
                            gate.withLock {
                                if (current() && closing == null) {
                                    stateLock.withIosLock { authentication = null }
                                    discovering = null
                                    connecting = null
                                    selectedEndpoint = null
                                    selectedCandidateId = null
                                    networkReselectionRequired = true
                                    recovering = null
                                }
                            }
                            throw LocalSetupLanClientNetworkUnavailable(cause = networkUnavailable)
                        }
                        gate.withLock {
                            check(current() && closing == null && actorIntentSource?.isCurrent() != false) {
                                "Recovered iOS native Client attachment is retired"
                            }
                            if (replacement != null) activeSettings = replacement
                            networkReselectionRequired = false
                            stateLock.withIosLock { authentication = null }
                            discovering = null
                            connecting = null
                            selectedEndpoint = null
                            selectedCandidateId = null
                            transportChanging = false
                        }
                    }.also {
                        recovering = it
                        it.start()
                    }
                }
            }
            pending.await()
            currentCoroutineContext().ensureActive()
            gate.withLock {
                check(workCurrent() && recovering === pending) { "Native iOS Client recovery is retired" }
            }
        }

        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        override fun transportConnectedNow(): Boolean {
            if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return false
            return try {
                captured.getCompleted().transportConnectedNow()
            } catch (_: Exception) {
                false
            }
        }

        override suspend fun authentication(): LocalSetupLanAuthentication? {
            currentCoroutineContext().ensureActive()
            check(workCurrent())
            return stateLock.withIosLock { authentication }?.takeIf { it.isCurrent() }
        }

        override suspend fun fetchSelfRegistrationBranchInfo(): com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1? {
            currentCoroutineContext().ensureActive()
            if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return null
            val res = captured.await().fetchSelfRegistrationBranchInfo() ?: return null
            val bType = runCatching { com.ukkera.pos.app.setup.LocalBusinessType.valueOf(res.businessType) }
                .getOrDefault(com.ukkera.pos.app.setup.LocalBusinessType.RETAIL)
            return com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1(
                branchName = res.branchName,
                companyName = res.companyName,
                businessType = bType,
                currencyCode = res.currencyCode,
            )
        }

        override suspend fun submitRemoteEmployeeRegistration(
            requestId: DomainId,
            displayName: String,
            login: String,
            password: CharArray,
            requestedRole: com.ukkera.pos.app.setup.LocalEmployeeRolePreset,
            requestedActions: Set<com.ukkera.pos.security.SecurityAction>,
            sourceDeviceName: String,
        ): com.ukkera.pos.app.setup.LocalSelfRegistrationStatus? {
            return try {
                currentCoroutineContext().ensureActive()
                if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return null
                val res = captured.await().submitSelfRegistration(
                    requestId = requestId,
                    displayName = displayName,
                    login = login,
                    password = password,
                    requestedRole = requestedRole.name,
                    requestedActions = requestedActions.map { it.name }.sorted(),
                    sourceDeviceName = sourceDeviceName,
                ) ?: return null
                runCatching { com.ukkera.pos.app.setup.LocalSelfRegistrationStatus.valueOf(res.status) }.getOrNull()
            } finally {
                password.fill('\u0000')
            }
        }

        override suspend fun queryRemoteEmployeeRegistrationStatus(
            requestId: DomainId,
        ): com.ukkera.pos.app.setup.LocalSelfRegistrationStatus? {
            currentCoroutineContext().ensureActive()
            if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return null
            val res = captured.await().querySelfRegistrationStatus(requestId) ?: return null
            return runCatching { com.ukkera.pos.app.setup.LocalSelfRegistrationStatus.valueOf(res.status) }.getOrNull()
        }

        private inner class LanAuthentication(
            val actualGateway: LocalEndpointBranchGateway,
            private val rpcCurrent: () -> Boolean,
        ) : LocalSetupLanAuthentication {
            @kotlin.concurrent.Volatile
            private var locallyDenied = false

            override val gateway: BranchUiGateway get() = actualGateway

            override fun isCurrent(): Boolean =
                !locallyDenied && workCurrent() && stateLock.withIosLock { authentication === this } &&
                    actorIntentSource?.isCurrent() != false && rpcCurrent() && actualGateway.configured

            override fun denyNewWork() {
                locallyDenied = true
                actualGateway.close()
            }
        }

        override suspend fun close(): Unit = withContext(NonCancellable) {
            denied = true
            try {
                authentication?.denyNewWork()
            } catch (failure: Throwable) {
                recordDenialFailure(failure)
            }
            val pending = gate.withLock {
                closing ?: owned.async(start = CoroutineStart.LAZY) {
                    var failure: Throwable? = null
                    suspend fun attempt(action: suspend () -> Unit) {
                        try {
                            action()
                        } catch (caught: Throwable) {
                            if (failure == null) failure = caught else if (failure !== caught) failure!!.addSuppressed(caught)
                        }
                    }
                    attempt { gate.withLock { recovering }?.join() }
                    attempt { gate.withLock { preparing }?.join() }
                    attempt { gate.withLock { discovering }?.join() }
                    attempt { gate.withLock { connecting }?.join() }
                    attempt { authentication?.actualGateway?.closeAndAwait() }
                    attempt { captured.await().close() }
                    attempt { actorIntentSource?.close() }
                    attempt { credentialJournal?.close() }
                    attempt { journalCustody?.close() }
                    stateLock.withIosLock { denialFailure }?.let { caught ->
                        if (failure == null) failure = caught else if (failure !== caught) failure!!.addSuppressed(caught)
                    }
                    failure?.let { throw it }
                    retired.complete(Unit)
                    Unit
                }.also {
                    closing = it
                    it.start()
                }
            }
            pending.await()
            ownedJob.cancelAndJoin()
        }
    }

    private class IosPairedDeviceActorIntentSource(
        private val composition: SelfOwnedIosCompositionNamespaceV1,
        private val expectedScope: BranchScope,
        private val expectedDeviceId: DomainId,
        private val custody: IosPairedClientJournalCustody,
        private val access: IosJournalNamespaceAccess,
        private val rpc: LocalOriginalRpcAuthenticationSource,
        private val actorIntentAction: LocalPairedDeviceCredentialJournalAction,
        private val isSimulatorFixture: Boolean,
        private val parentCurrent: () -> Boolean,
    ) : LocalAuthenticatedClientIntentJournalSource {
        private val lock = NSRecursiveLock()
        private val acquireMutex = Mutex()
        @kotlin.concurrent.Volatile
        private var closed = false
        private val journals = linkedMapOf<LocalClientIdentity, IosEncryptedClientIntentJournal>()

        fun isCurrent(): Boolean = !closed && parentCurrent()

        fun activeClientArchivePruners(): List<LocalClientArchivePruner> = lock.withIosLock {
            if (!isCurrent()) emptyList() else journals.values.mapNotNull { it.clientArchivePrunerOrNull() }
        }

        override suspend fun current(owner: LocalClientIdentity): LocalClientIntentJournal? = lock.withIosLock {
            if (!isCurrent()) null else journals[owner]
        }

        override suspend fun acquireAuthenticated(
            owner: LocalClientIdentity,
            credentials: LocalGatewayCredentials,
        ): LocalClientIntentJournal? {
            currentCoroutineContext().ensureActive()
            if (!isCurrent() || owner.scope != expectedScope || owner.deviceId != expectedDeviceId) return null
            val snapshot = try {
                LocalGatewayCredentials(credentials.connectionId, credentials.bearer.useBytes(::OpaqueCredential))
            } catch (_: Exception) {
                return null
            }
            try {
                // Re-verify fresh Master Current over the exact current RPC authentication service
                // before admitting or opening any per-actor journal.
                val service = try {
                    rpc.authenticationService()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return null
                }
                if (snapshot.connectionId != service.connectionId || !service.isCurrent() || !isCurrent()) {
                    return null
                }
                val sessionView = try {
                    service.current(snapshot)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return null
                }
                if (!service.isCurrent() || !isCurrent()) return null
                if (sessionView !is LocalSessionViewResult.Current) return null
                val view = sessionView.view
                if (view.actorId != owner.actorId || view.scope != owner.scope || view.deviceId != owner.deviceId) {
                    return null
                }
                return acquireMutex.withLock {
                    if (!isCurrent() || !service.isCurrent()) return@withLock null
                    lock.withIosLock { journals[owner] }?.let { return@withLock it }
                    val journalId = iosProfileKeyId(
                        composition,
                        "paired-intent-${owner.deviceId.value}-${owner.actorId.value}",
                    )
                    var opened: IosEncryptedClientIntentJournal? = null
                    var published = false
                    try {
                        val ownerScope = iosIntentJournalScope(owner)
                        opened = withContext(Dispatchers.IO) {
                            access.assertContinuity()
                            val hasScopedManifest = access.readJournalFile(
                                ownerScope,
                                "manifest.enc",
                                com.ukkera.pos.security.SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES,
                            ) != null
                            when (actorIntentAction) {
                                LocalPairedDeviceCredentialJournalAction.ENROLL -> {
                                    // Per LocalPairedActorIntentOpeningPolicy: ENROLL never silently opens an
                                    // existing on-disk actor manifest; same-session reuse is handled in memory above.
                                    if (hasScopedManifest) {
                                        null
                                    } else {
                                        IosEncryptedClientIntentJournal.createNewFromAccess(
                                            owner = owner,
                                            namespace = access,
                                            storageKey = custody.storageKey,
                                            journalId = journalId,
                                            isSimulatorFixture = isSimulatorFixture,
                                        )
                                    }
                                }
                                LocalPairedDeviceCredentialJournalAction.REOPEN,
                                LocalPairedDeviceCredentialJournalAction.RECOVER,
                                -> {
                                    // Existing manifest on disk: tamper/decrypt errors MUST fail closed.
                                    if (!hasScopedManifest) {
                                        null
                                    } else {
                                        IosEncryptedClientIntentJournal.openExistingFromAccess(
                                            owner = owner,
                                            namespace = access,
                                            storageKey = custody.storageKey,
                                            journalId = journalId,
                                            isSimulatorFixture = isSimulatorFixture,
                                        )
                                    }
                                }
                            }
                        } ?: return@withLock null
                        currentCoroutineContext().ensureActive()
                        if (!isCurrent() || !service.isCurrent()) return@withLock null
                        lock.withIosLock { journals[owner] = opened }
                        published = true
                        opened
                    } finally {
                        if (!published && opened != null) {
                            withContext(NonCancellable) {
                                runCatching { opened.close() }
                            }
                        }
                    }
                }
            } finally {
                snapshot.bearer.destroy()
            }
        }

        suspend fun close(): Unit = withContext(NonCancellable) {
            closed = true
            acquireMutex.withLock {
                val all = lock.withIosLock {
                    journals.values.toList().also { journals.clear() }
                }
                var failure: Throwable? = null
                for (journal in all) {
                    try {
                        journal.close()
                    } catch (t: Throwable) {
                        if (failure == null) failure = t else if (failure !== t) failure!!.addSuppressed(t)
                    }
                }
                failure?.let { throw it }
            }
        }
    }

    private suspend fun captureIosRpcClientIdentity(
        appId: AppId,
        deviceName: String,
    ): IosFreshDevicePairingSdkFacts {
        val observed = IosLocalSetupNativeLanNetworks.observe().firstOrNull()
        val lan = observed?.let {
            OrganizationLan(listOf(it.subnet), it.interfaceName, it.localAddress, 0)
        } ?: OrganizationLan(listOf("192.168.10.0/24"), "en0", "192.168.10.10", 0)
        val captureJob = SupervisorJob()
        val captureScope = CoroutineScope(captureJob + Dispatchers.IO)
        val rejectAllTrustStore = object : RpcTrustStore {
            override suspend fun load(appId: AppId, purpose: RpcTrustPurpose): Set<PeerFingerprint> = emptySet()
            override suspend fun replace(appId: AppId, purpose: RpcTrustPurpose, fingerprints: Set<PeerFingerprint>) {
                require(fingerprints.isEmpty()) { "Identity capture cannot mutate trust store" }
            }
        }
        val factory = LocalRpcFactoryOwner.captureClient(
            platform = RpcPlatform.ios(),
            applicationScope = captureScope,
            appId = appId,
            exactDeviceName = deviceName,
            lan = lan,
            trustStore = rejectAllTrustStore,
        )
        var capturedFacts: IosFreshDevicePairingSdkFacts? = null
        var primaryFailure: Throwable? = null
        try {
            val identity = factory.acquire()
            capturedFacts = IosFreshDevicePairingSdkFacts(
                appId = identity.appId,
                peerId = identity.peerId,
                fingerprint = identity.fingerprint,
                pairingQr = identity.pairingQr,
                exactDeviceName = identity.deviceName,
            )
        } catch (failure: Throwable) {
            primaryFailure = failure
            throw failure
        } finally {
            withContext(NonCancellable) {
                var closeFailure: Throwable? = null
                try {
                    factory.close()
                } catch (caught: Throwable) {
                    closeFailure = caught
                } finally {
                    captureJob.cancelAndJoin()
                }
                if (closeFailure != null) {
                    val primary = primaryFailure
                    if (primary == null) {
                        throw closeFailure
                    } else if (primary !== closeFailure) {
                        primary.addSuppressed(closeFailure)
                    }
                }
            }
        }
        return checkNotNull(capturedFacts)
    }

    private suspend fun captureIosMasterSdkOriginal(
        service: IosSelfOwnedMasterService,
        appId: AppId,
        deviceName: String,
    ): LocalMasterSdkOriginalV3 {
        val activeHost = masterTransfer?.currentLanHost()
        if (activeHost != null) {
            val identity = activeHost.acquireIdentity()
            return LocalMasterSdkOriginalV3.capture(
                originalAcquisitionId = DomainId.random(),
                allocation = service.custody.allocationCommitment,
                installedTarget = service.custody.targetBinding,
                appId = appId,
                peerId = identity.peerId,
                fingerprint = identity.fingerprint,
                pairingQr = identity.pairingQr,
                exactDeviceName = identity.deviceName,
            )
        }
        val observed = IosLocalSetupNativeLanNetworks.observe().firstOrNull()
        val lan = observed?.let {
            OrganizationLan(listOf(it.subnet), it.interfaceName, it.localAddress, 0)
        } ?: OrganizationLan(listOf("192.168.10.0/24"), "en0", "192.168.10.10", 0)
        val captureJob = SupervisorJob()
        val captureScope = CoroutineScope(captureJob + Dispatchers.IO)
        val ephemeral = IosOriginalRpcHostOwner(
            scope = captureScope,
            appId = appId,
            deviceName = deviceName,
            lan = lan,
            trustedClientsProvider = { emptySet() },
            advertise = false,
        )
        return try {
            val identity = ephemeral.acquireIdentity()
            LocalMasterSdkOriginalV3.capture(
                originalAcquisitionId = DomainId.random(),
                allocation = service.custody.allocationCommitment,
                installedTarget = service.custody.targetBinding,
                appId = appId,
                peerId = identity.peerId,
                fingerprint = identity.fingerprint,
                pairingQr = identity.pairingQr,
                exactDeviceName = identity.deviceName,
            )
        } finally {
            withContext(NonCancellable) {
                runCatching { ephemeral.close() }
                captureJob.cancelAndJoin()
            }
        }
    }

    private inner class Master : LocalSetupMaster {
        val owner: IosLocalSetupNativeServices get() = this@IosLocalSetupNativeServices
        var service: IosSelfOwnedMasterService? = null
        var commerce: LocalBranchCommerceRegistry? = null
        var publications: LocalCompanyBusinessPublications? = null
        private val trustedClientsLock = NSRecursiveLock()
        private val trustedClients = mutableSetOf<PeerFingerprint>()
        private val lanHostLock = NSRecursiveLock()
        private var activeLanHost: IosOriginalRpcHostOwner? = null

        fun attachLanHost(host: IosOriginalRpcHostOwner) {
            lanHostLock.withIosLock { activeLanHost = host }
        }

        fun detachLanHost(host: IosOriginalRpcHostOwner) {
            lanHostLock.withIosLock { if (activeLanHost === host) activeLanHost = null }
        }

        fun currentLanHost(): IosOriginalRpcHostOwner? =
            lanHostLock.withIosLock { activeLanHost }

        fun capture(
            svc: IosSelfOwnedMasterService,
            reg: LocalBranchCommerceRegistry,
            pubs: LocalCompanyBusinessPublications?,
        ) {
            service = svc
            commerce = reg
            publications = pubs
        }

        private val trustedClientDeviceIds = linkedMapOf<PeerFingerprint, DomainId>()

        fun trustedClientFingerprints(): Set<PeerFingerprint> {
            trustedClientsLock.lock()
            return try { trustedClients.toSet() } finally { trustedClientsLock.unlock() }
        }

        fun deviceIdForTrustedFingerprint(fingerprint: PeerFingerprint): DomainId? {
            trustedClientsLock.lock()
            return try { trustedClientDeviceIds[fingerprint] } finally { trustedClientsLock.unlock() }
        }

        fun addTrustedClientFingerprint(fingerprint: PeerFingerprint, deviceId: DomainId? = null) {
            trustedClientsLock.lock()
            try {
                trustedClients += fingerprint
                if (deviceId != null) trustedClientDeviceIds[fingerprint] = deviceId
            } finally {
                trustedClientsLock.unlock()
            }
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
            val hostToClose = lanHostLock.withIosLock { activeLanHost.also { activeLanHost = null } }
            if (hostToClose != null) {
                runCatching { hostToClose.close() }
            }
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
                publications = null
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
        private val masterService: IosSelfOwnedMasterService,
        val gateway: LocalEndpointBranchGateway,
        private val connectionFlow: MutableStateFlow<LocalMasterClientConnection?>,
        private val credJournal: IosEncryptedClientCredentialJournal,
        private val intentJournalsLock: NSRecursiveLock,
        private val intentJournals: MutableMap<LocalClientIdentity, IosEncryptedClientIntentJournal>,
    ) : LocalSetupClient {
        val owner: IosLocalSetupNativeServices get() = this@IosLocalSetupNativeServices
        @kotlin.concurrent.Volatile
        private var active = true
        @kotlin.concurrent.Volatile
        private var closed = false
        private val closeMutex = Mutex()
        private val journalAcquireMutex = Mutex()

        override fun isCurrent(): Boolean = active && !closed

        override suspend fun currentAdmittedDeviceIds(): Set<DomainId>? =
            if (!isCurrent()) null else masterService.currentAdmittedDeviceIds()

        override suspend fun isEmployeeLoginTaken(login: LocalLoginIdentifier): Boolean? =
            if (!isCurrent()) null else masterService.isEmployeeLoginTaken(login)

        fun activeClientArchivePruners(): List<LocalClientArchivePruner> =
            if (!isCurrent()) emptyList() else intentJournalsLock.withIosLock {
                intentJournals.values.mapNotNull { it.clientArchivePrunerOrNull() }
            }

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
                val journalsToClose = intentJournalsLock.withIosLock {
                    intentJournals.values.toList().also { intentJournals.clear() }
                }
                for (journal in journalsToClose) {
                    try { journal.close() } catch (t: Throwable) {
                        if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
                    }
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

        private inline fun <T> requireClientCurrent(
            block: () -> LocalCompanyAuthorityResult<T>,
        ): LocalCompanyAuthorityResult<T> =
            if (!isCurrent()) LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            else block()

        // ---------------------------------------------------------------------
        // Employee Enrollment (Full iOS-as-Master Parity)
        // ---------------------------------------------------------------------

        override suspend fun prepareEmployeeEnrollment(
            requestId: DomainId,
            definition: LocalAccountProvisioning,
        ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
            requireClientCurrent { masterService.prepareEmployeeEnrollment(requestId, definition) }

        override suspend fun approveEmployeeEnrollment(
            action: LocalEmployeeEnrollmentAction,
            headLogin: String,
            headSecret: CharArray,
        ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> {
            if (!isCurrent()) {
                headSecret.fill('\u0000')
                return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
            return when (val res = masterService.approveEmployeeEnrollment(action, headLogin, headSecret)) {
                is LocalCompanyAuthorityResult.Value -> LocalCompanyAuthorityResult.Value(IosEmployeeConnection(res.value))
                is LocalCompanyAuthorityResult.Unavailable -> res
            }
        }

        override suspend fun recoverEmployeeEnrollmentApproval(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> = requireClientCurrent {
            when (val res = masterService.recoverEmployeeEnrollmentApproval(originalActionId)) {
                is LocalCompanyAuthorityResult.Value -> LocalCompanyAuthorityResult.Value(IosEmployeeConnection(res.value))
                is LocalCompanyAuthorityResult.Unavailable -> res
            }
        }

        override suspend fun recoverEmployeeEnrollmentConnection(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> = requireClientCurrent {
            when (val res = masterService.recoverEmployeeEnrollmentConnection(originalActionId)) {
                is LocalCompanyAuthorityResult.Value -> LocalCompanyAuthorityResult.Value(IosEmployeeConnection(res.value))
                is LocalCompanyAuthorityResult.Unavailable -> res
            }
        }

        override suspend fun reviewEmployeeEnrollment(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
            requireClientCurrent { masterService.reviewEmployeeEnrollment(originalActionId) }

        override suspend fun retainedEmployeeEnrollments(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
            requireClientCurrent { masterService.retainedEmployeeEnrollments() }

        override suspend fun enrollApprovedEmployee(
            originalRequestId: DomainId,
            password: CharArray,
        ): LocalEnrollmentResult {
            if (!isCurrent()) {
                password.fill('\u0000')
                return LocalEnrollmentResult.Unresolved
            }
            return when (masterService.enrollApprovedEmployee(originalRequestId, password)) {
                is LocalCredentialAdministrationResult.Applied -> LocalEnrollmentResult.Created
                LocalCredentialAdministrationResult.Denied -> LocalEnrollmentResult.Rejected(LocalServiceProblem.DENIED)
                LocalCredentialAdministrationResult.Busy,
                LocalCredentialAdministrationResult.Unavailable,
                LocalCredentialAdministrationResult.StorageUncertain,
                -> LocalEnrollmentResult.Unresolved
            }
        }

        override suspend fun lookupEmployeeEnrollment(originalRequestId: DomainId): LocalEnrollmentResult {
            if (!isCurrent()) return LocalEnrollmentResult.Unresolved
            return when (masterService.lookupEmployeeEnrollment(originalRequestId)) {
                is LocalProvisioningStatus.Applied -> LocalEnrollmentResult.Created
                LocalProvisioningStatus.NotRecorded,
                LocalProvisioningStatus.Denied,
                -> LocalEnrollmentResult.Rejected(LocalServiceProblem.DENIED)
                LocalProvisioningStatus.Busy,
                LocalProvisioningStatus.Unavailable,
                LocalProvisioningStatus.StorageUncertain,
                -> LocalEnrollmentResult.Unresolved
            }
        }

        override suspend fun acquireEmployeeIntentJournal(
            originalRequestId: DomainId,
            action: NativeEmployeeClientJournalAction,
        ): Boolean = journalAcquireMutex.withLock {
            if (!isCurrent()) return@withLock false
            val meta = masterService.enrolledEmployeeJournalMeta(originalRequestId) ?: return@withLock false
            val c = masterService.coordinates
            val actorOwner = LocalClientIdentity(c.scope, meta.actorId, c.deviceId)
            intentJournalsLock.withIosLock { intentJournals[actorOwner] }?.let { return@withLock true }
            val access = masterService.custody.asJournalAccess()
            val ownerScope = iosIntentJournalScope(actorOwner)
            val journal = try {
                val hasManifest = withContext(Dispatchers.IO) {
                    access.assertContinuity()
                    access.readJournalFile(
                        ownerScope,
                        "manifest.enc",
                        com.ukkera.pos.security.SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES,
                    ) != null
                }
                when (action) {
                    NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE -> {
                        if (hasManifest || meta.journalEnrollmentStarted) {
                            return@withLock false
                        }
                        if (!masterService.markEmployeeJournalEnrollmentStarted(originalRequestId)) {
                            return@withLock false
                        }
                        withContext(Dispatchers.IO) {
                            if (isSimulatorFixture) {
                                IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                                    actorOwner,
                                    access,
                                    masterService.custody.storageKey,
                                    meta.intentJournalId,
                                )
                            } else {
                                openOrCreateProdIntentJournal(
                                    actorOwner,
                                    access,
                                    masterService.custody.storageKey,
                                    meta.intentJournalId,
                                    create = true,
                                )
                            }
                        }
                    }
                    NativeEmployeeClientJournalAction.REOPEN_EXISTING,
                    NativeEmployeeClientJournalAction.RECOVER_PENDING_WRITES,
                    -> {
                        if (!hasManifest) return@withLock false
                        withContext(Dispatchers.IO) {
                            if (isSimulatorFixture) {
                                IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(
                                    actorOwner,
                                    access,
                                    masterService.custody.storageKey,
                                    meta.intentJournalId,
                                )
                            } else {
                                openOrCreateProdIntentJournal(
                                    actorOwner,
                                    access,
                                    masterService.custody.storageKey,
                                    meta.intentJournalId,
                                    create = false,
                                )
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                return@withLock false
            }
            val published = intentJournalsLock.withIosLock {
                if (!isCurrent()) {
                    false
                } else {
                    intentJournals[actorOwner] = journal
                    true
                }
            }
            if (!published) {
                runCatching { journal.close() }
                return@withLock false
            }
            true
        }

        // ---------------------------------------------------------------------
        // Employee Policy Activation (Full iOS-as-Master Parity)
        // ---------------------------------------------------------------------

        override suspend fun prepareEmployeePolicy(
            requestId: DomainId,
            nextPolicy: ActivatedLocalPolicy,
        ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
            requireClientCurrent { masterService.prepareEmployeePolicy(requestId, nextPolicy) }

        override suspend fun approveEmployeePolicy(
            action: LocalEmployeePolicyActivationAction,
            headLogin: String,
            headSecret: CharArray,
        ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
            if (!isCurrent()) {
                headSecret.fill('\u0000')
                return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
            return masterService.approveEmployeePolicy(action, headLogin, headSecret)
        }

        override suspend fun reviewEmployeePolicy(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
            requireClientCurrent { masterService.reviewEmployeePolicy(originalActionId) }

        override suspend fun recoverEmployeePolicyApproval(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
            requireClientCurrent { masterService.recoverEmployeePolicyApproval(originalActionId) }

        override suspend fun recoverEmployeePolicyConnection(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
            requireClientCurrent { masterService.recoverEmployeePolicyConnection(originalActionId) }

        override suspend fun retainedEmployeePolicies(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
            requireClientCurrent { masterService.retainedEmployeePolicies() }

        override suspend fun activateEmployeePolicy(
            approval: LocalEmployeePolicyActivationAuthorityReceipt,
            nextPolicy: ActivatedLocalPolicy,
        ): LocalCredentialAdministrationResult =
            if (!isCurrent()) LocalCredentialAdministrationResult.Unavailable
            else masterService.activateEmployeePolicy(approval, nextPolicy)

        override suspend fun lookupEmployeePolicy(
            approval: LocalEmployeePolicyActivationAuthorityReceipt,
            nextPolicy: ActivatedLocalPolicy,
        ): LocalProvisioningStatus =
            if (!isCurrent()) LocalProvisioningStatus.Unavailable
            else masterService.lookupEmployeePolicy(approval, nextPolicy)

        // ---------------------------------------------------------------------
        // Device Pairing & Admission (Full iOS-as-Master Parity)
        // ---------------------------------------------------------------------

        override suspend fun prepareSdkBoundDevicePairing(
            requestId: DomainId,
            identity: LocalDevicePairingSdkIdentityV2,
        ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = requireClientCurrent {
            masterService.prepareSdkBoundDevicePairing(requestId, identity) { appId, deviceName ->
                captureIosMasterSdkOriginal(masterService, appId, deviceName)
            }
        }

        override suspend fun prepareDeviceReadmissionData(
            requestId: DomainId,
            retiredDeviceId: DomainId,
            identity: LocalDevicePairingSdkIdentityV2,
            mode: LocalDeviceReadmissionModeV1,
        ): LocalCompanyAuthorityResult<LocalDeviceReadmissionDefinitionV1> = requireClientCurrent {
            masterService.prepareDeviceReadmissionData(requestId, retiredDeviceId, identity, mode)
        }

        override suspend fun prepareDeviceReadmission(
            requested: LocalDeviceReadmissionDefinitionV1,
        ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = requireClientCurrent {
            masterService.prepareDeviceReadmission(requested)
        }

        override suspend fun proveDevicePairingTarget(
            action: LocalDevicePairingAction,
            possession: LocalDevicePairingPossession,
        ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = requireClientCurrent {
            masterService.proveDevicePairingTarget(action, possession)
        }

        override suspend fun retainedDevicePairings(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
            requireClientCurrent { masterService.retainedDevicePairings() }

        override suspend fun reviewDevicePairing(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
            requireClientCurrent { masterService.reviewDevicePairing(originalActionId) }

        override suspend fun approveDevicePairing(
            action: LocalDevicePairingAction,
            headLogin: String,
            headSecret: CharArray,
        ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
            if (!isCurrent()) {
                headSecret.fill('\u0000')
                return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
            return masterService.approveDevicePairing(action, headLogin, headSecret)
        }

        override suspend fun recoverDevicePairingApproval(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
            requireClientCurrent { masterService.recoverDevicePairingApproval(originalActionId) }

        override suspend fun retireKnownUnsignedDevicePairing(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
            requireClientCurrent { masterService.retireKnownUnsignedDevicePairing(originalActionId) }

        override suspend fun recoverUnsignedDevicePairingRetirement(
            originalActionId: DomainId,
        ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
            requireClientCurrent { masterService.recoverUnsignedDevicePairingRetirement(originalActionId) }

        override suspend fun admitOriginalDevice(
            approval: LocalDevicePairingApproval,
        ): LocalCredentialAdministrationResult {
            if (!isCurrent()) return LocalCredentialAdministrationResult.Unavailable
            val result = masterService.admitOriginalDevice(approval)
            if (result is LocalCredentialAdministrationResult.Applied) {
                approval.requested.sdkIdentity?.let { sdk ->
                    masterTransfer?.addTrustedClientFingerprint(sdk.fingerprint, approval.requested.admission.deviceId)
                }
            }
            return result
        }

        override suspend fun lookupOriginalDeviceAdmission(originalActionId: DomainId): LocalProvisioningStatus =
            if (!isCurrent()) LocalProvisioningStatus.Unavailable
            else masterService.lookupOriginalDeviceAdmission(originalActionId)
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
