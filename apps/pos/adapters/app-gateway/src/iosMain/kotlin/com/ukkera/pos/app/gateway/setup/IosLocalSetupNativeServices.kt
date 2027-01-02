package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.IosEncryptedClientCredentialJournal
import com.ukkera.pos.app.gateway.IosEncryptedClientIntentJournal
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
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.catalog.store.UnavailableCompanyPublicationSignatureVerifier
import com.ukkera.pos.database.IosSelfOwnedMasterOpenResult
import com.ukkera.pos.database.IosSelfOwnedMasterService
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalOriginalInstallationSetup
import com.ukkera.pos.database.UnavailablePhysicalRecordingExecutionGate
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.rpc.IosOriginalRpcHostOwner
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosFreshDevicePairingTarget
import com.ukkera.pos.security.IosSelfOwnedEnrollmentSource
import com.ukkera.pos.security.IosSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalEmployeeEnrollmentAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeeEnrollmentDefinition
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.LocalMasterSdkOriginalV3
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.SelfOwnedIosNativeReadResultV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeReadResult
import com.ukkera.pos.security.iosProfileKeyId
import com.ukkera.pos.security.readOriginalBusinessPublications
import com.ukkera.pos.types.Currency
import com.ukkera.pos.security.readOriginalPurchasingPolicies
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetTypeID
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFArrayRef
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataGetTypeID
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetTypeID
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFGetTypeID
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringGetCString
import platform.CoreFoundation.CFStringGetLength
import platform.CoreFoundation.CFStringGetTypeID
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.NSRecursiveLock
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrApplicationTag
import platform.Security.kSecAttrService
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecClassKey
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitAll
import platform.Security.kSecReturnAttributes
import platform.Security.kSecUseAuthenticationUI
import platform.Security.kSecUseAuthenticationUIFail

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

    @kotlin.concurrent.Volatile
    private var masterTransfer: Master? = null
    @kotlin.concurrent.Volatile
    private var lifecycleTransfer: Lifecycle? = null
    @kotlin.concurrent.Volatile
    private var clientTransfer: IosSetupClientAdapter? = null
    @kotlin.concurrent.Volatile
    private var freshTargetTransfer: IosSetupFreshDeviceTargetAdapter? = null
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

    override suspend fun inspectExistingLocalRoleState(): com.ukkera.pos.app.setup.LocalSetupExistingRoleState =
        withContext(Dispatchers.IO) {
            val fm = platform.Foundation.NSFileManager.defaultManager
            val base = containerBase.trimEnd('/')
            val slot = composition.directoryLabel
            val rootCustody = "$base/UkkeraPosCustodyV1/$slot"
            val masterTargetDir = "$base/master-target-v1/UkkeraPosCustodyV1/$slot"
            val provisionerDir = "$base/provisioner-v1/UkkeraPosCustodyV1/$slot"
            if (fm.fileExistsAtPath(masterTargetDir) || fm.fileExistsAtPath(provisionerDir) || fm.fileExistsAtPath(rootCustody)) {
                val hasCustody = runCatching {
                    headCustody.hasHeadCustody()
                }.getOrDefault(false)
                val hasDb = fm.fileExistsAtPath("$masterTargetDir/master.db") ||
                    fm.fileExistsAtPath("$masterTargetDir/database/master.db") ||
                    fm.fileExistsAtPath("$rootCustody/master.db") ||
                    fm.fileExistsAtPath("$rootCustody/database/master.db")
                return@withContext if (hasCustody || hasDb) {
                    com.ukkera.pos.app.setup.LocalSetupExistingRoleState.ACTIVE_MASTER
                } else {
                    com.ukkera.pos.app.setup.LocalSetupExistingRoleState.INCOMPLETE_MASTER
                }
            }
            val journalsDir = "$base/paired-client-journals-v1/UkkeraPosCustodyV1/$slot"
            if (fm.fileExistsAtPath(journalsDir)) {
                return@withContext com.ukkera.pos.app.setup.LocalSetupExistingRoleState.LINKED_CLIENT
            }
            val freshTargetDir = "$base/fresh-device-target-v1/UkkeraPosCustodyV1/$slot"
            if (fm.fileExistsAtPath(freshTargetDir)) {
                val linked = runCatching {
                    fm.contentsOfDirectoryAtPath(freshTargetDir, error = null)
                        ?.mapNotNull { it as? String }
                        ?.any { name ->
                            val stripped = name.removeSuffix(".pending")
                            stripped.contains("approved-master") ||
                                stripped.contains("credential") ||
                                stripped.contains("root-announcement")
                        } == true
                }.getOrDefault(false)
                return@withContext if (linked) {
                    com.ukkera.pos.app.setup.LocalSetupExistingRoleState.LINKED_CLIENT
                } else {
                    com.ukkera.pos.app.setup.LocalSetupExistingRoleState.INCOMPLETE_CLIENT
                }
            }
            com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE
        }

    override suspend fun resetLocalDeviceRole(allowActiveReset: Boolean): Boolean = withContext(Dispatchers.IO) {
        val hasActiveHandles = backupLock.withIosLock {
            masterTransfer != null || lifecycleTransfer != null || clientTransfer != null || freshTargetTransfer != null
        }
        if (hasActiveHandles) {
            return@withContext false
        }
        val current = inspectExistingLocalRoleState()
        if (!allowActiveReset &&
            (current == com.ukkera.pos.app.setup.LocalSetupExistingRoleState.ACTIVE_MASTER ||
                current == com.ukkera.pos.app.setup.LocalSetupExistingRoleState.LINKED_CLIENT)
        ) {
            return@withContext false
        }
        // When clearing an incomplete Client without explicit active-reset confirmation, delegate
        // to fail-closed purgeUnlinkedFreshDeviceTarget() so an already-approved Master import
        // (approvedMasterImported == true) can never be wiped without confirmation (#884).
        if (!allowActiveReset && current == com.ukkera.pos.app.setup.LocalSetupExistingRoleState.INCOMPLETE_CLIENT) {
            return@withContext purgeUnlinkedFreshDeviceTarget()
        }
        val stillActive = backupLock.withIosLock {
            masterTransfer != null || lifecycleTransfer != null || clientTransfer != null || freshTargetTransfer != null
        }
        if (stillActive) {
            return@withContext false
        }
        val fm = platform.Foundation.NSFileManager.defaultManager
        val base = containerBase.trimEnd('/')
        val slot = composition.directoryLabel
        val paths = listOf(
            "$base/UkkeraPosCustodyV1/$slot",
            "$base/master-target-v1/UkkeraPosCustodyV1/$slot",
            "$base/provisioner-v1/UkkeraPosCustodyV1/$slot",
            "$base/fresh-device-target-v1/UkkeraPosCustodyV1/$slot",
            "$base/paired-client-journals-v1/UkkeraPosCustodyV1/$slot",
            "$base/client-target-v1/UkkeraPosCustodyV1/$slot",
            "$base/master-backups-$slot",
            setupStateDir,
        )
        var ok = true
        for (path in paths) {
            if (fm.fileExistsAtPath(path)) {
                val removed = fm.removeItemAtPath(path, null)
                if (!removed && fm.fileExistsAtPath(path)) ok = false
            }
        }
        backupLock.lock()
        try { cachedMasterBackups = null } finally { backupLock.unlock() }
        runCatching { headCustody.clear() }
        if (allowActiveReset) {
            deleteSlotKeychainItems(slot)
        }
        PosDiag.info(
            component = "ios.setup.role_reset",
            event = "completed",
            fields = mapOf(
                "previousState" to current.name,
                "allowActiveReset" to allowActiveReset.toString(),
                "ok" to ok.toString(),
            ),
        )
        ok && inspectExistingLocalRoleState() == com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE
    }

    private suspend fun acquireFreshDeviceTarget(
        factory: suspend () -> IosFreshDevicePairingTarget,
    ): LocalSetupFreshDeviceTargetOpenResult {
        check(freshTargetTransfer == null) { "iOS fresh-device target slot already active" }
        val holder = IosSetupFreshDeviceTargetAdapter(
            owner = this,
            composition = composition,
            isSimulatorFixture = isSimulatorFixture,
            isActiveSlot = { freshTargetTransfer === it },
            clearActiveSlot = { if (freshTargetTransfer === it) freshTargetTransfer = null },
        )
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
        val purchasingPolicyTrust = when (val read = context.readOriginalPurchasingPolicies()) {
            is LocalCompanyAuthorityResult.Value -> read.value.trust
            is LocalCompanyAuthorityResult.Unavailable -> null
        }
        val signatures = publications?.let { NativeCompanyPublicationSignatureVerifier(it.trust) }
            ?: UnavailableCompanyPublicationSignatureVerifier
        val commerce = LocalBranchCommerceRegistry(
            signatures = signatures,
            returnPolicy = LocalCatalogReturnPolicySource(signatures),
            recordingCapacity = UnavailableSalesRecordingCapacity,
            physicalRecordingCapacity = UnavailableSalesPhysicalRecordingCapacityV2,
            purchasingPolicyTrust = purchasingPolicyTrust,
            nativePublications = publications,
        )
        return when (val native = IosSelfOwnedMasterService.open(
            context = context,
            handlers = commerce.commands,
            readHandlers = commerce.reads,
            physicalRecordingGate = UnavailablePhysicalRecordingExecutionGate,
            nativeOriginalImports = commerce.nativeOriginalImports,
            stockProjection = commerce.stockProjection,
            nativeBusinessPublicationTrust = publications?.trust,
            lifecycleOnly = false,
            pauseBeforeExplicitAck = pauseBeforeExplicitAck,
        )) {
            is IosSelfOwnedMasterOpenResult.Opened -> {
                holder.capture(native.service, commerce, publications)
                runCatching { native.service.readAdmittedLanDevices() }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrDefault(emptyMap())
                    .forEach { (fp, devId) -> holder.addTrustedClientFingerprint(fp, devId) }
                refreshHostingState()
                opened
            }
            is IosSelfOwnedMasterOpenResult.Unresolved -> {
                PosDiag.warn(
                    component = "ios.setup.native",
                    event = "open_master_unresolved",
                    fields = mapOf("reason" to native.reason.name),
                )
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
                PosDiag.warn(
                    component = "ios.setup.native",
                    event = "open_lifecycle_unresolved",
                    fields = mapOf("reason" to native.reason.name),
                )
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
                openOrCreateIosProdCredJournal(credOwner, access, service.custody.storageKey, credJournalId, isCreate)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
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
                openOrCreateIosProdIntentJournal(intentOwner, access, service.custody.storageKey, intentJournalId, isCreate)
            }
        } catch (cancelled: CancellationException) {
            runCatching { credJournal.close() }
            throw cancelled
        } catch (_: Exception) {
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
            labels = LocalBranchDisplayLabels(c.scope, service.companyName, service.branchName, configuredBranchCurrency()),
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
        val holder = IosSetupClientAdapter(
            owner = this,
            masterService = service,
            gateway = gateway,
            connectionFlow = connFlow,
            credJournal = credJournal,
            intentJournalsLock = intentJournalsLock,
            intentJournals = intentJournals,
            isSimulatorFixture = isSimulatorFixture,
            createEmployeeConnection = ::IosEmployeeConnection,
            captureMasterSdkOriginal = ::captureIosMasterSdkOriginal,
            onDeviceAdmitted = { fp, devId -> masterTransfer?.addTrustedClientFingerprint(fp, devId) },
            onClosed = { closedAdapter -> if (clientTransfer === closedAdapter) clientTransfer = null },
        )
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
        val actual = client as? IosSetupClientAdapter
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
        val actual = client as? SharedLocalSetupLanClient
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
        val actual = target as? IosSetupFreshDeviceTargetAdapter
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
    ): LocalSetupLanHost = retainLanHost(master, scope, settings, selfRegistrationHandler) { true }

    override fun retainLanHost(
        master: LocalSetupMaster,
        scope: CoroutineScope,
        settings: LocalSetupLanSettings,
        selfRegistrationHandler: com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler?,
        isRemoteSignInAllowed: () -> Boolean,
    ): LocalSetupLanHost {
        val actual = master as? Master
        check(actual != null && actual.owner === this && masterTransfer === actual)
        return actual.retainLanHost(scope, settings, selfRegistrationHandler, isRemoteSignInAllowed)
    }

    /**
     * Deletes slot-scoped Keychain items for [slotLabel] during explicit active role reset (#884):
     * - `kSecClassGenericPassword`: SDK identity (`com.ukkera.pos.ios.sdk-identity.v1.<slot>`) and
     *   self-owned storage/backup/journal keys (`com.ukkera.pos.ios.self-owned.storage-key.v1.<slot>.*`)
     * - `kSecClassKey`: P-256 signing keys (`com.ukkera.pos.ios.self-owned.signing-key.v1/<slot>/...`)
     * Never touches items belonging to other slots or compositions.
     */
    private fun deleteSlotKeychainItems(slotLabel: String) {
        val sdkIdentityService = "com.ukkera.pos.ios.sdk-identity.v1.$slotLabel"
        val storageKeyServicePrefix = "com.ukkera.pos.ios.self-owned.storage-key.v1.$slotLabel."
        val signingKeyTagPrefix = "com.ukkera.pos.ios.self-owned.signing-key.v1/$slotLabel/"

        deleteMatchingGenericPasswords(
            predicate = { service -> service == sdkIdentityService || service.startsWith(storageKeyServicePrefix) },
        )
        deleteMatchingSigningKeys(tagPrefix = signingKeyTagPrefix)
    }

    private fun cfStringToKotlin(value: CFTypeRef?): String? {
        if (value == null || CFGetTypeID(value) != CFStringGetTypeID()) return null
        val cfStr: CFStringRef = value.reinterpret()
        val len = CFStringGetLength(cfStr).toInt()
        if (len < 0 || len > 512) return null
        val buf = ByteArray(len * 4 + 1)
        val ok = buf.usePinned { pinned ->
            CFStringGetCString(cfStr, pinned.addressOf(0), buf.size.toLong(), kCFStringEncodingUTF8)
        }
        if (!ok) return null
        val end = buf.indexOf(0.toByte())
        return if (end >= 0) buf.decodeToString(0, end) else null
    }

    private fun deleteMatchingGenericPasswords(predicate: (service: String) -> Boolean) = memScoped {
        val query: CFMutableDictionaryRef = CFDictionaryCreateMutable(
            kCFAllocatorDefault, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: return@memScoped
        val out = alloc<CFTypeRefVar>().apply { value = null }
        val toDelete = mutableListOf<Pair<String, String?>>()
        try {
            CFDictionarySetValue(query, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
            CFDictionarySetValue(query, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
            CFDictionarySetValue(query, checkNotNull(kSecUseAuthenticationUI), checkNotNull(kSecUseAuthenticationUIFail))
            CFDictionarySetValue(query, checkNotNull(kSecReturnAttributes), checkNotNull(kCFBooleanTrue))
            CFDictionarySetValue(query, checkNotNull(kSecMatchLimit), checkNotNull(kSecMatchLimitAll))
            val status = SecItemCopyMatching(query, out.ptr)
            val result = out.value
            if (status == errSecSuccess && result != null) {
                try {
                    if (CFGetTypeID(result) == CFArrayGetTypeID()) {
                        val arr: CFArrayRef = result.reinterpret()
                        val count = CFArrayGetCount(arr)
                        for (idx in 0 until count) {
                            val elem = CFArrayGetValueAtIndex(arr, idx) ?: continue
                            if (CFGetTypeID(elem) != CFDictionaryGetTypeID()) continue
                            val map: CFDictionaryRef = elem.reinterpret()
                            val service = cfStringToKotlin(CFDictionaryGetValue(map, kSecAttrService)) ?: continue
                            if (predicate(service)) {
                                val account = cfStringToKotlin(CFDictionaryGetValue(map, kSecAttrAccount))
                                toDelete += service to account
                            }
                        }
                    }
                } finally {
                    CFRelease(result)
                }
            }
        } finally {
            CFRelease(query)
        }
        for ((service, account) in toDelete) {
            val delOwned = mutableListOf<CFTypeRef>()
            val delDict: CFMutableDictionaryRef = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr,
            ) ?: continue
            try {
                fun setStr(k: CFStringRef?, v: String): Boolean {
                    val cf = CFStringCreateWithCString(kCFAllocatorDefault, v.cstr.ptr, kCFStringEncodingUTF8) ?: return false
                    delOwned += cf
                    CFDictionarySetValue(delDict, checkNotNull(k), cf)
                    return true
                }
                CFDictionarySetValue(delDict, checkNotNull(kSecClass), checkNotNull(kSecClassGenericPassword))
                if (!setStr(kSecAttrService, service)) continue
                if (account != null && !setStr(kSecAttrAccount, account)) continue
                CFDictionarySetValue(delDict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
                SecItemDelete(delDict)
            } finally {
                CFRelease(delDict)
                delOwned.asReversed().forEach { CFRelease(it) }
            }
        }
    }

    private fun deleteMatchingSigningKeys(tagPrefix: String) = memScoped {
        val query: CFMutableDictionaryRef = CFDictionaryCreateMutable(
            kCFAllocatorDefault, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: return@memScoped
        val out = alloc<CFTypeRefVar>().apply { value = null }
        val tagsToDelete = mutableListOf<ByteArray>()
        try {
            CFDictionarySetValue(query, checkNotNull(kSecClass), checkNotNull(kSecClassKey))
            CFDictionarySetValue(query, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
            CFDictionarySetValue(query, checkNotNull(kSecUseAuthenticationUI), checkNotNull(kSecUseAuthenticationUIFail))
            CFDictionarySetValue(query, checkNotNull(kSecReturnAttributes), checkNotNull(kCFBooleanTrue))
            CFDictionarySetValue(query, checkNotNull(kSecMatchLimit), checkNotNull(kSecMatchLimitAll))
            val status = SecItemCopyMatching(query, out.ptr)
            val result = out.value
            if (status == errSecSuccess && result != null) {
                try {
                    if (CFGetTypeID(result) == CFArrayGetTypeID()) {
                        val arr: CFArrayRef = result.reinterpret()
                        val count = CFArrayGetCount(arr)
                        for (idx in 0 until count) {
                            val elem = CFArrayGetValueAtIndex(arr, idx) ?: continue
                            if (CFGetTypeID(elem) != CFDictionaryGetTypeID()) continue
                            val map: CFDictionaryRef = elem.reinterpret()
                            val tagVal = CFDictionaryGetValue(map, kSecAttrApplicationTag) ?: continue
                            if (CFGetTypeID(tagVal) != CFDataGetTypeID()) continue
                            val cfData: CFDataRef = tagVal.reinterpret()
                            val len = CFDataGetLength(cfData).toInt()
                            if (len <= 0 || len > 1024) continue
                            val raw = CFDataGetBytePtr(cfData)?.readBytes(len) ?: continue
                            val decoded = runCatching { raw.decodeToString() }.getOrNull() ?: continue
                            if (decoded.startsWith(tagPrefix)) {
                                tagsToDelete += raw
                            }
                        }
                    }
                } finally {
                    CFRelease(result)
                }
            }
        } finally {
            CFRelease(query)
        }
        for (tagBytes in tagsToDelete) {
            val delDict: CFMutableDictionaryRef = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr,
            ) ?: continue
            val cfTag = tagBytes.usePinned { pinned ->
                CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), tagBytes.size.toLong())
            }
            if (cfTag == null) {
                CFRelease(delDict)
                continue
            }
            try {
                CFDictionarySetValue(delDict, checkNotNull(kSecClass), checkNotNull(kSecClassKey))
                CFDictionarySetValue(delDict, checkNotNull(kSecAttrApplicationTag), cfTag)
                CFDictionarySetValue(delDict, checkNotNull(kSecAttrSynchronizable), checkNotNull(kCFBooleanFalse))
                SecItemDelete(delDict)
            } finally {
                CFRelease(delDict)
                CFRelease(cfTag)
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
            labels = LocalBranchDisplayLabels(service.scope, service.companyName, service.branchName, configuredBranchCurrency()),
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

    private fun configuredBranchCurrency(): Currency {
        val code = runCatching { headCustody.readBranchProfile()?.currencyCode }.getOrNull()
        return Currency.entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: Currency.EGP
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
        deviceAdmissionIntents = deviceAdmissionIntents,
        freshDevicePairingIntents = freshDevicePairingIntents,
        lifecycleIntents = lifecycleIntents,
        stopBindingIntents = stopBindingIntents,
        lanLaunchRecord = lanLaunchRecord,
        headCustody = headCustody,
    )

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
            ?: throw IllegalStateException("No active local LAN network interface available for Master identity capture")
        val lan = OrganizationLan(listOf(observed.subnet), observed.interfaceName, observed.localAddress, 0)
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
        @kotlin.concurrent.Volatile
        private var denied = false
        private var retainedLanHost: IosRetainedLanHost? = null

        fun retainLanHost(
            scope: CoroutineScope,
            settings: LocalSetupLanSettings,
            selfRegistrationHandler: com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler?,
            isRemoteSignInAllowed: () -> Boolean = { true },
        ): LocalSetupLanHost = lanHostLock.withIosLock {
            check(masterTransfer === this)
            retainedLanHost?.let { existing ->
                existing.requireSelection(scope, settings)
                return@withIosLock existing
            }
            check(!denied) { "Original iOS Master is retired" }
            val svc = requireNotNull(service)
            val appId = compositionProfile.appId(svc.scope)
            val persistedDeviceName = runCatching { svc.custody.readMasterSdkOriginal()?.exactDeviceName }.getOrNull()
            val hostDeviceName = persistedDeviceName ?: compositionProfile.deviceName(svc.coordinates.deviceId)
            val rpcTrust = svc.acquireRpcTrust()
            val peerRegistration = svc.acquireRpcPeerRegistration(appId)
            val rpcHost = IosOriginalRpcHostOwner(
                scope = scope,
                appId = appId,
                deviceName = hostDeviceName,
                lan = settings.lan,
                trustedClientsProvider = { trustedClientFingerprints() },
                advertise = settings.advertiseHost,
                selfRegistrationHandler = selfRegistrationHandler,
                deviceIdForFingerprint = { fp -> deviceIdForTrustedFingerprint(fp) },
                peerRegistration = peerRegistration,
                rpcTrust = rpcTrust,
                isRemoteSignInAllowed = isRemoteSignInAllowed,
                preferredListenPort = if (settings.lan.listenPort == 0) {
                    com.ukkera.pos.rpc.derivePreferredMasterLanPort(svc.scope)
                } else null,
            )
            IosRetainedLanHost(
                retainedScope = scope,
                settings = settings,
                service = svc,
                rpcHost = rpcHost,
                onClosed = { closed ->
                    lanHostLock.withIosLock {
                        if (retainedLanHost === closed) retainedLanHost = null
                    }
                    refreshHostingState()
                },
            ).also { retainedLanHost = it }
        }

        fun currentLanHost(): IosOriginalRpcHostOwner? =
            lanHostLock.withIosLock { retainedLanHost?.rpcHost }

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
            lanHostLock.withIosLock { denied = true }
            service?.denyNewWork()
            refreshHostingState()
        }

        override suspend fun quiesceAndClose(): Boolean {
            denyNewWork()
            val hostToClose = lanHostLock.withIosLock { retainedLanHost }
            if (hostToClose != null) {
                hostToClose.close()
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

    private inner class IosRetainedLanHost(
        private val retainedScope: CoroutineScope,
        private val settings: LocalSetupLanSettings,
        private val service: IosSelfOwnedMasterService,
        val rpcHost: IosOriginalRpcHostOwner,
        private val onClosed: (IosRetainedLanHost) -> Unit,
    ) : LocalSetupLanHost {
        private val gate = Mutex()
        private var started = false
        private var closing: CompletableDeferred<Unit>? = null

        fun requireSelection(scope: CoroutineScope, selection: LocalSetupLanSettings) {
            check(retainedScope === scope && settings.sameSelection(selection)) {
                "Original iOS Host attachment differs"
            }
        }

        private fun requireAvailable() {
            check(closing == null && retainedScope.coroutineContext[Job]?.isActive == true) {
                "Original iOS Host attachment is retired"
            }
        }

        override suspend fun start(): LocalSetupLanEndpoint {
            currentCoroutineContext().ensureActive()
            return gate.withLock {
                requireAvailable()
                if (!started) {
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
                    rpcHost.start()
                    started = true
                }
                val ep = rpcHost.endpoint()
                refreshHostingState()
                LocalSetupLanEndpoint(ep.address, ep.port)
            }
        }

        override suspend fun endpoint(): LocalSetupLanEndpoint {
            currentCoroutineContext().ensureActive()
            val ep = gate.withLock {
                requireAvailable()
                check(started) { "Original iOS Host attachment has not been started" }
                rpcHost.endpoint()
            }
            return LocalSetupLanEndpoint(ep.address, ep.port)
        }

        override suspend fun syncTrustNow() {
            currentCoroutineContext().ensureActive()
            val canSync = gate.withLock { closing == null && started }
            if (canSync) rpcHost.reloadTrust()
        }

        override suspend fun close(): Unit = withContext(NonCancellable) {
            val selected = gate.withLock {
                closing?.let { it to false } ?: CompletableDeferred<Unit>().let { closing = it; it to true }
            }
            if (!selected.second) {
                selected.first.await()
                return@withContext
            }
            try {
                rpcHost.close()
                onClosed(this@IosRetainedLanHost)
                selected.first.complete(Unit)
            } catch (failure: Throwable) {
                selected.first.completeExceptionally(failure)
                throw failure
            }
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

    public companion object {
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
