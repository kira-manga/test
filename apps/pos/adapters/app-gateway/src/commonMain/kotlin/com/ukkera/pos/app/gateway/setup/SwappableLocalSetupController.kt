package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.security.LocalDeviceReadmissionModeV1
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceTargetInput
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Thread-safe [LocalSetupController] proxy that forwards UI commands and merges [state] from the
 * currently active delegate, enabling seamless hot-swap of a stopped/resumed coordinator (e.g.,
 * after authenticated Master STOP on Desktop, Android, or iOS) without tearing down UI bindings.
 */
public class SwappableLocalSetupController<T : LocalSetupController>(
    initial: T,
    private val scope: CoroutineScope,
) : LocalSetupController {
    private val lock = LocalSetupMonitor()
    @Volatile private var activeDelegate: T = initial
    private val mergedState = MutableStateFlow(initial.state.value)
    private var forwardJob: Job? = null

    init {
        attachForwarderLocked(initial)
    }

    public val current: T
        get() = activeDelegate

    override val compositionProfile: LocalCompositionSdkProfileV1?
        get() = activeDelegate.compositionProfile

    override val state: StateFlow<LocalSetupView> = mergedState.asStateFlow()

    /** Atomically replaces [expected] with [replacement] and rebinds [state] forwarding. */
    public fun swap(expected: T, replacement: T): Boolean = withSetupLock(lock) {
        if (activeDelegate !== expected) return@withSetupLock false
        activeDelegate = replacement
        attachForwarderLocked(replacement)
        true
    }

    /** Replaces the active delegate unconditionally and rebinds [state] forwarding. */
    public fun replace(replacement: T) {
        withSetupLock(lock) {
            activeDelegate = replacement
            attachForwarderLocked(replacement)
        }
    }

    public fun stopForwarding() {
        val job = withSetupLock(lock) { forwardJob.also { forwardJob = null } }
        job?.cancel()
    }

    private fun attachForwarderLocked(delegate: T) {
        forwardJob?.cancel()
        mergedState.value = delegate.state.value
        forwardJob = scope.launch {
            delegate.state.collect { view ->
                withSetupLock(lock) {
                    if (activeDelegate === delegate) {
                        mergedState.value = view
                    }
                }
            }
        }
    }

    override fun chooseNewLocalCompany(): Unit = activeDelegate.chooseNewLocalCompany()
    override fun inspectOriginalCompany(): Unit = activeDelegate.inspectOriginalCompany()
    override fun resumeOriginalCompany(): Unit = activeDelegate.resumeOriginalCompany()
    override fun inspectOriginalInstallation(): Unit = activeDelegate.inspectOriginalInstallation()
    override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput): Unit = activeDelegate.prepareNewLocalCompany(input)
    override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray): Unit =
        activeDelegate.completeNewLocalCompany(reviewId, installerSecret, headSecret)
    override fun createStoreWithSingleOwner(input: LocalSetupQuickBranchInput, ownerPassword: CharArray): Unit =
        activeDelegate.createStoreWithSingleOwner(input, ownerPassword)
    override fun approveDeviceAdmissionWithCustody(reviewId: DomainId): Unit =
        activeDelegate.approveDeviceAdmissionWithCustody(reviewId)
    override fun startLanPairingDiscovery(): Unit = activeDelegate.startLanPairingDiscovery()
    override fun stopLanPairingDiscovery(): Unit = activeDelegate.stopLanPairingDiscovery()
    override fun probeManualLanMaster(hostAddress: String, port: Int): Unit =
        activeDelegate.probeManualLanMaster(hostAddress, port)
    override fun selectDiscoveredLanMaster(beacon: LocalLanPairingBeaconV1): Unit =
        activeDelegate.selectDiscoveredLanMaster(beacon)
    override fun submitClientEmployeeRegistration(
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: LocalEmployeeRolePreset,
        requestedActions: Set<SecurityAction>,
        sourceDeviceName: String,
    ): Unit = activeDelegate.submitClientEmployeeRegistration(
        displayName, login, password, requestedRole, requestedActions, sourceDeviceName,
    )
    override fun refreshPendingEmployeeRegistrations(): Unit = activeDelegate.refreshPendingEmployeeRegistrations()
    override fun approvePendingEmployeeRegistration(requestId: DomainId, approvedActions: Set<SecurityAction>): Unit =
        activeDelegate.approvePendingEmployeeRegistration(requestId, approvedActions)
    override fun rejectPendingEmployeeRegistration(requestId: DomainId): Unit =
        activeDelegate.rejectPendingEmployeeRegistration(requestId)
    override fun prepareOriginalBranch(branchName: String): Unit = activeDelegate.prepareOriginalBranch(branchName)
    override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray): Unit =
        activeDelegate.issueOriginalBranch(reviewId, installerSecret)
    override fun prepareOriginalNativeTarget(): Unit = activeDelegate.prepareOriginalNativeTarget()
    override fun openOriginalFirstAccount(): Unit = activeDelegate.openOriginalFirstAccount()
    override fun prepareFirstAccount(input: LocalSetupFirstAccountInput): Unit = activeDelegate.prepareFirstAccount(input)
    override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray): Unit =
        activeDelegate.installFirstAccount(reviewId, headSecret, employeePassword)
    override fun resumeOriginalInstallationAcknowledgement(): Unit = activeDelegate.resumeOriginalInstallationAcknowledgement()
    override fun enrollOriginalLocalClient(): Unit = activeDelegate.enrollOriginalLocalClient()
    override fun continueOriginalLocalClientEnrollment(): Unit = activeDelegate.continueOriginalLocalClientEnrollment()
    override fun reconnectOriginalLocalClient(): Unit = activeDelegate.reconnectOriginalLocalClient()
    override fun recoverOriginalLocalClientWrites(): Unit = activeDelegate.recoverOriginalLocalClientWrites()
    override fun openEmployeeEnrollment(): Unit = activeDelegate.openEmployeeEnrollment()
    override fun closeEmployeeEnrollment(): Unit = activeDelegate.closeEmployeeEnrollment()
    override fun beginEmployeeEnrollment(): Unit = activeDelegate.beginEmployeeEnrollment()
    override fun inspectEmployeeEnrollment(originalRequestId: DomainId): Unit =
        activeDelegate.inspectEmployeeEnrollment(originalRequestId)
    override fun prepareEmployeeEnrollment(account: LocalAccountProvisioning): Unit =
        activeDelegate.prepareEmployeeEnrollment(account)
    override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray): Unit =
        activeDelegate.approveEmployeeEnrollment(reviewId, headSecret)
    override fun approveEmployeeEnrollmentWithCustody(reviewId: DomainId): Unit =
        activeDelegate.approveEmployeeEnrollmentWithCustody(reviewId)
    override fun enrollApprovedEmployee(reviewId: DomainId, employeePassword: CharArray): Unit =
        activeDelegate.enrollApprovedEmployee(reviewId, employeePassword)
    override fun enrollEmployeeIntentJournal(reviewId: DomainId): Unit = activeDelegate.enrollEmployeeIntentJournal(reviewId)
    override fun reopenEmployeeIntentJournal(reviewId: DomainId): Unit = activeDelegate.reopenEmployeeIntentJournal(reviewId)
    override fun recoverEmployeeIntentJournalWrites(reviewId: DomainId): Unit =
        activeDelegate.recoverEmployeeIntentJournalWrites(reviewId)
    override fun finishEmployeeEnrollment(reviewId: DomainId): Unit = activeDelegate.finishEmployeeEnrollment(reviewId)
    override fun openEmployeePolicies(): Unit = activeDelegate.openEmployeePolicies()
    override fun openEmployeePolicies(target: LocalSetupEmployeePolicyTarget): Unit =
        activeDelegate.openEmployeePolicies(target)
    override fun closeEmployeePolicies(): Unit = activeDelegate.closeEmployeePolicies()
    override fun beginEmployeePolicy(): Unit = activeDelegate.beginEmployeePolicy()
    override fun inspectEmployeePolicy(originalRequestId: DomainId): Unit =
        activeDelegate.inspectEmployeePolicy(originalRequestId)
    override fun prepareEmployeePolicy(reviewId: DomainId, nextPolicy: ActivatedLocalPolicy): Unit =
        activeDelegate.prepareEmployeePolicy(reviewId, nextPolicy)
    override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray): Unit =
        activeDelegate.approveEmployeePolicy(reviewId, headSecret)
    override fun approveEmployeePolicyWithCustody(reviewId: DomainId): Unit =
        activeDelegate.approveEmployeePolicyWithCustody(reviewId)
    override fun activateApprovedEmployeePolicy(reviewId: DomainId): Unit =
        activeDelegate.activateApprovedEmployeePolicy(reviewId)
    override fun lookupEmployeePolicy(reviewId: DomainId): Unit = activeDelegate.lookupEmployeePolicy(reviewId)
    override fun finishEmployeePolicy(reviewId: DomainId): Unit = activeDelegate.finishEmployeePolicy(reviewId)
    override fun openDeviceAdmissions(): Unit = activeDelegate.openDeviceAdmissions()
    override fun inspectDeviceAdmission(originalActionId: DomainId): Unit =
        activeDelegate.inspectDeviceAdmission(originalActionId)
    override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray): Unit =
        activeDelegate.approveDeviceAdmission(reviewId, headSecret)
    override fun admitApprovedDevice(reviewId: DomainId): Unit = activeDelegate.admitApprovedDevice(reviewId)
    override fun lookupDeviceAdmission(reviewId: DomainId): Unit = activeDelegate.lookupDeviceAdmission(reviewId)
    override fun closeDeviceAdmissions(): Unit = activeDelegate.closeDeviceAdmissions()
    override fun openRetainedClientReadmission(): Unit = activeDelegate.openRetainedClientReadmission()
    override fun importRetainedReadmissionDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind): Unit =
        activeDelegate.importRetainedReadmissionDocument(reviewId, kind)
    override fun respondRetainedReadmission(reviewId: DomainId): Unit = activeDelegate.respondRetainedReadmission(reviewId)
    override fun verifyRetainedReadmission(reviewId: DomainId): Unit = activeDelegate.verifyRetainedReadmission(reviewId)
    override fun recoverRetainedReadmission(reviewId: DomainId): Unit = activeDelegate.recoverRetainedReadmission(reviewId)
    override fun exportRetainedReadmissionPossession(reviewId: DomainId): Unit =
        activeDelegate.exportRetainedReadmissionPossession(reviewId)
    override fun finishRetainedReadmission(reviewId: DomainId): Unit = activeDelegate.finishRetainedReadmission(reviewId)
    override fun beginDeviceReadmission(deviceId: DomainId, mode: LocalDeviceReadmissionModeV1): Unit =
        activeDelegate.beginDeviceReadmission(deviceId, mode)
    override fun chooseFreshDeviceTarget(): Unit = activeDelegate.chooseFreshDeviceTarget()
    override fun reviewFreshDeviceTarget(input: LocalSetupFreshDeviceTargetInput): Unit =
        activeDelegate.reviewFreshDeviceTarget(input)
    override fun prepareFreshDeviceTarget(reviewId: DomainId): Unit = activeDelegate.prepareFreshDeviceTarget(reviewId)
    override fun acquireFreshDeviceSdkIdentity(reviewId: DomainId): Unit =
        activeDelegate.acquireFreshDeviceSdkIdentity(reviewId)
    override fun inspectOriginalFreshDeviceTarget(): Unit = activeDelegate.inspectOriginalFreshDeviceTarget()
    override fun openFreshDevicePairing(): Unit = activeDelegate.openFreshDevicePairing()
    override fun beginFreshDevicePairing(): Unit = activeDelegate.beginFreshDevicePairing()
    override fun inspectFreshDevicePairing(originalRequestId: DomainId): Unit =
        activeDelegate.inspectFreshDevicePairing(originalRequestId)
    override fun importFreshDeviceIdentity(reviewId: DomainId): Unit = activeDelegate.importFreshDeviceIdentity(reviewId)
    override fun prepareFreshDeviceChallenge(reviewId: DomainId): Unit = activeDelegate.prepareFreshDeviceChallenge(reviewId)
    override fun importFreshDeviceChallenge(reviewId: DomainId): Unit = activeDelegate.importFreshDeviceChallenge(reviewId)
    override fun respondFreshDeviceChallenge(reviewId: DomainId): Unit = activeDelegate.respondFreshDeviceChallenge(reviewId)
    override fun importFreshDevicePossession(reviewId: DomainId): Unit = activeDelegate.importFreshDevicePossession(reviewId)
    override fun importApprovedPairingMaster(reviewId: DomainId): Unit = activeDelegate.importApprovedPairingMaster(reviewId)
    override fun verifyApprovedPairingMaster(reviewId: DomainId): Unit = activeDelegate.verifyApprovedPairingMaster(reviewId)
    override fun recoverApprovedPairingMaster(reviewId: DomainId): Unit =
        activeDelegate.recoverApprovedPairingMaster(reviewId)
    override fun proveFreshDeviceTarget(reviewId: DomainId): Unit = activeDelegate.proveFreshDeviceTarget(reviewId)
    override fun reviewUnsignedDevicePairingRetirement(reviewId: DomainId): Unit =
        activeDelegate.reviewUnsignedDevicePairingRetirement(reviewId)
    override fun retireUnsignedDevicePairing(reviewId: DomainId): Unit = activeDelegate.retireUnsignedDevicePairing(reviewId)
    override fun importUnsignedDevicePairingRetirement(reviewId: DomainId): Unit =
        activeDelegate.importUnsignedDevicePairingRetirement(reviewId)
    override fun continueUnsignedDevicePairing(reviewId: DomainId): Unit =
        activeDelegate.continueUnsignedDevicePairing(reviewId)
    override fun exportFreshDeviceDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind): Unit =
        activeDelegate.exportFreshDeviceDocument(reviewId, kind)
    override fun recoverFreshDevicePairing(reviewId: DomainId): Unit = activeDelegate.recoverFreshDevicePairing(reviewId)
    override fun handoffFreshDeviceAdmission(reviewId: DomainId): Unit = activeDelegate.handoffFreshDeviceAdmission(reviewId)
    override fun closeFreshDevicePairing(): Unit = activeDelegate.closeFreshDevicePairing()
    override fun resetUnlinkedFreshDeviceTarget(): Unit = activeDelegate.resetUnlinkedFreshDeviceTarget()
    override fun refreshExistingLocalRoleState(): Unit = activeDelegate.refreshExistingLocalRoleState()
    override fun resetLocalDeviceRole(allowActiveReset: Boolean, openClientAfter: Boolean): Unit =
        activeDelegate.resetLocalDeviceRole(allowActiveReset, openClientAfter)
    override fun startLanPairingCourier(bindAddress: String): Unit = activeDelegate.startLanPairingCourier(bindAddress)
    override fun stopLanPairingCourier(): Unit = activeDelegate.stopLanPairingCourier()
    override fun acceptLanPairingInvite(rawCode: String): Unit = activeDelegate.acceptLanPairingInvite(rawCode)
    override fun receiveFreshDeviceIdentityFromLan(reviewId: DomainId): Unit =
        activeDelegate.receiveFreshDeviceIdentityFromLan(reviewId)
    override fun publishFreshDeviceChallengeToLan(reviewId: DomainId): Unit =
        activeDelegate.publishFreshDeviceChallengeToLan(reviewId)
    override fun receiveFreshDevicePossessionFromLan(reviewId: DomainId): Unit =
        activeDelegate.receiveFreshDevicePossessionFromLan(reviewId)
    override fun publishApprovedPairingMasterToLan(reviewId: DomainId): Unit =
        activeDelegate.publishApprovedPairingMasterToLan(reviewId)
    override fun sendFreshDeviceIdentityOverLan(reviewId: DomainId): Unit =
        activeDelegate.sendFreshDeviceIdentityOverLan(reviewId)
    override fun fetchFreshDeviceChallengeFromLan(reviewId: DomainId): Unit =
        activeDelegate.fetchFreshDeviceChallengeFromLan(reviewId)
    override fun sendFreshDevicePossessionOverLan(reviewId: DomainId): Unit =
        activeDelegate.sendFreshDevicePossessionOverLan(reviewId)
    override fun fetchApprovedPairingMasterFromLan(reviewId: DomainId): Unit =
        activeDelegate.fetchApprovedPairingMasterFromLan(reviewId)
    override fun startLanHost(input: LocalSetupLanInput): Unit = activeDelegate.startLanHost(input)
    override fun reopenOperationalMasterForLanHost(): Unit = activeDelegate.reopenOperationalMasterForLanHost()
    override fun refreshLanNetworks(): Unit = activeDelegate.refreshLanNetworks()
    override fun startLanDiscovery(input: LocalSetupLanInput): Unit = activeDelegate.startLanDiscovery(input)
    override fun connectDiscoveredLanClient(candidateId: DomainId): Unit =
        activeDelegate.connectDiscoveredLanClient(candidateId)
    override fun connectLanClient(input: LocalSetupLanInput, endpoint: LocalSetupLanEndpoint): Unit =
        activeDelegate.connectLanClient(input, endpoint)
    override fun refreshLanAttachment(): Unit = activeDelegate.refreshLanAttachment()
    override fun recoverLanClient(): Unit = activeDelegate.recoverLanClient()
    override fun recoverLanClientWithEndpoint(endpoint: LocalSetupLanEndpoint): Unit =
        activeDelegate.recoverLanClientWithEndpoint(endpoint)
    override fun probeLanClientLiveness(): Unit = activeDelegate.probeLanClientLiveness()
    override fun recoverLanClientWithNetwork(input: LocalSetupLanInput): Unit =
        activeDelegate.recoverLanClientWithNetwork(input)
    override fun closeLanAttachment(): Unit = activeDelegate.closeLanAttachment()
    override fun refreshOriginalStatus(): Unit = activeDelegate.refreshOriginalStatus()
    override fun authenticateAndStopLocalMaster(login: String, password: CharArray): Unit =
        activeDelegate.authenticateAndStopLocalMaster(login, password)
    override fun authenticateAndResumeLocalMaster(login: String, password: CharArray): Unit =
        activeDelegate.authenticateAndResumeLocalMaster(login, password)
    override fun refreshMasterBackups(): Unit = activeDelegate.refreshMasterBackups()
    override fun createMasterBackup(): Unit = activeDelegate.createMasterBackup()
    override fun verifyMasterBackup(backupId: DomainId): Unit = activeDelegate.verifyMasterBackup(backupId)
    override fun restoreMasterBackup(backupId: DomainId): Unit = activeDelegate.restoreMasterBackup(backupId)
    override fun refreshStorageMaintenance(): Unit = activeDelegate.refreshStorageMaintenance()
    override fun runStorageCompactionNow(): Unit = activeDelegate.runStorageCompactionNow()
    override fun pruneClientArchiveNow(): Unit = activeDelegate.pruneClientArchiveNow()
    override fun clearClientEmployeeRegistration(): Unit = activeDelegate.clearClientEmployeeRegistration()
    override fun setBranchOperatingMode(mode: LocalBranchOperatingMode): Unit = activeDelegate.setBranchOperatingMode(mode)
    override fun completeOwnerOnboarding(mode: LocalBranchOperatingMode?): Unit = activeDelegate.completeOwnerOnboarding(mode)
    override fun lockPresentation(): Unit = activeDelegate.lockPresentation()
    override fun resumePresentation(): Unit = activeDelegate.resumePresentation()
}
