package com.ukkera.pos.desktop

import com.sun.jna.Platform
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopMasterBackups
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopSetupStorages
import com.ukkera.pos.app.gateway.setup.LocalDeviceAdmissionIntents
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalFreshDevicePairingIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalLanLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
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
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcDocuments
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcEndpoint
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcServer
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupUnixIpc
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.DesktopMasterBackupCustody
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopMasterServiceDirectories
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LinuxDesktopFiles
import com.ukkera.pos.security.LinuxSecureIdentityStore
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalDeviceReadmissionModeV1
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.MacDesktopFiles
import com.ukkera.pos.security.MacMasterKeychainSelection
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedInstalledIdentityTargetV2
import com.ukkera.pos.security.WindowsDpapiSecureIdentityStore
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.security.JvmSecureIdentityStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference

/** Observed retirement outcome reported to the Windows SCM / macOS LaunchAgent supervisor. */
internal sealed interface DesktopMasterStopOutcome {
    val serviceExitCode: Int

    data object Confirmed : DesktopMasterStopOutcome {
        override val serviceExitCode: Int = 0
    }

    data class TimedOut(val remainingConsoles: Int) : DesktopMasterStopOutcome {
        override val serviceExitCode: Int = 5
    }

    data class Failed(val detail: String) : DesktopMasterStopOutcome {
        override val serviceExitCode: Int = 6
    }
}

internal class DesktopStopConsoleTarget(
    val lockPresentation: () -> Unit,
    val closeAndJoinIpc: suspend () -> Unit,
    val requestRetirement: () -> Deferred<Unit>,
)

internal suspend fun stopDesktopConsoles(
    consoles: List<DesktopStopConsoleTarget>,
    timeoutMillis: Long,
): DesktopMasterStopOutcome {
    val failures = mutableListOf<String>()
    for ((index, console) in consoles.withIndex()) {
        try {
            console.lockPresentation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            failures += "lock#$index:${failure::class.simpleName}"
        }
    }
    val deadlineNanos = System.nanoTime() + (timeoutMillis.coerceAtLeast(1L) * 1_000_000L)
    var remainingIpc = consoles.size
    val ipcFinished = withTimeoutOrNull(timeoutMillis.coerceAtLeast(1L)) {
        for ((index, console) in consoles.withIndex()) {
            try {
                console.closeAndJoinIpc()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                failures += "ipc#$index:${failure::class.simpleName}"
            } finally {
                remainingIpc--
            }
        }
        true
    }
    val remainingMillis = ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)
    val retirementOutcome = awaitDesktopConsoleRetirements(
        requestRetirements = consoles.map { console -> console.requestRetirement },
        timeoutMillis = remainingMillis,
    )
    return when {
        ipcFinished == null -> DesktopMasterStopOutcome.TimedOut(
            remainingIpc.coerceAtLeast(1) + ((retirementOutcome as? DesktopMasterStopOutcome.TimedOut)?.remainingConsoles ?: 0),
        )
        retirementOutcome !is DesktopMasterStopOutcome.Confirmed -> retirementOutcome
        failures.isNotEmpty() -> DesktopMasterStopOutcome.Failed(failures.joinToString(","))
        else -> DesktopMasterStopOutcome.Confirmed
    }
}

internal suspend fun awaitDesktopConsoleRetirements(
    requestRetirements: List<() -> Deferred<Unit>>,
    timeoutMillis: Long,
): DesktopMasterStopOutcome {
    val failures = mutableListOf<String>()
    val pending = mutableListOf<Deferred<Unit>>()
    for ((index, request) in requestRetirements.withIndex()) {
        try {
            pending += request()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            failures += "console#$index:${failure::class.simpleName}"
        }
    }
    var remaining = pending.size
    val finished = withTimeoutOrNull(timeoutMillis) {
        for ((index, deferred) in pending.withIndex()) {
            try {
                deferred.await()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                failures += "await#$index:${failure::class.simpleName}"
            } finally {
                remaining--
            }
        }
        true
    }
    return when {
        finished == null -> DesktopMasterStopOutcome.TimedOut(remaining.coerceAtLeast(1))
        failures.isNotEmpty() -> DesktopMasterStopOutcome.Failed(failures.joinToString(","))
        else -> DesktopMasterStopOutcome.Confirmed
    }
}

/**
 * The OS-supervised Master service serves this package's independently rooted Live and
 * training consoles. Live reopens at service startup. Each training slot reopens when
 * its own console is selected from the installed UI.
 */
internal class DesktopMasterServiceHost private constructor(
    private val service: SelfOwnedInstalledIdentityTargetV2,
    private val identityStore: () -> JvmSecureIdentityStore,
    private val endpoint: (LocalTrainingCompositionSlot?) -> DesktopSetupIpcEndpoint,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Stable [LocalSetupController] facade bound to one IPC endpoint so authenticated Master STOP
     * can cleanly retire the operational [LocalSetupCoordinator] and hot-swap a fresh stopped-state
     * coordinator on the same live IPC connection without stranding the Desktop UI in UNAVAILABLE (#858).
     */
    private class SwappableSetupController(
        initial: LocalSetupCoordinator,
        private val scope: CoroutineScope,
    ) : LocalSetupController {
        private val active = AtomicReference(initial)
        private val mergedState = MutableStateFlow(initial.state.value)
        private val forwardLock = Any()
        private var forwardJob: Job? = null

        init {
            attachForwarder(initial)
        }

        val current: LocalSetupCoordinator
            get() = active.get()

        override val compositionProfile: LocalCompositionSdkProfileV1?
            get() = active.get().compositionProfile

        override val state: StateFlow<LocalSetupView> = mergedState.asStateFlow()

        fun swap(expected: LocalSetupCoordinator, replacement: LocalSetupCoordinator): Boolean {
            if (!active.compareAndSet(expected, replacement)) return false
            attachForwarder(replacement)
            return true
        }

        fun stopForwarding() {
            synchronized(forwardLock) {
                forwardJob?.cancel()
                forwardJob = null
            }
        }

        private fun attachForwarder(coordinator: LocalSetupCoordinator) {
            synchronized(forwardLock) {
                forwardJob?.cancel()
                mergedState.value = coordinator.state.value
                forwardJob = scope.launch {
                    coordinator.state.collect { view ->
                        if (active.get() === coordinator) {
                            mergedState.value = view
                        }
                    }
                }
            }
        }

        override fun chooseNewLocalCompany() = active.get().chooseNewLocalCompany()
        override fun inspectOriginalCompany() = active.get().inspectOriginalCompany()
        override fun resumeOriginalCompany() = active.get().resumeOriginalCompany()
        override fun inspectOriginalInstallation() = active.get().inspectOriginalInstallation()
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) = active.get().prepareNewLocalCompany(input)
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) =
            active.get().completeNewLocalCompany(reviewId, installerSecret, headSecret)
        override fun createStoreWithSingleOwner(input: LocalSetupQuickBranchInput, ownerPassword: CharArray) =
            active.get().createStoreWithSingleOwner(input, ownerPassword)
        override fun approveDeviceAdmissionWithCustody(reviewId: DomainId) = active.get().approveDeviceAdmissionWithCustody(reviewId)
        override fun startLanPairingDiscovery() = active.get().startLanPairingDiscovery()
        override fun stopLanPairingDiscovery() = active.get().stopLanPairingDiscovery()
        override fun probeManualLanMaster(hostAddress: String, port: Int) = active.get().probeManualLanMaster(hostAddress, port)
        override fun selectDiscoveredLanMaster(beacon: LocalLanPairingBeaconV1) = active.get().selectDiscoveredLanMaster(beacon)
        override fun submitClientEmployeeRegistration(
            displayName: String,
            login: String,
            password: CharArray,
            requestedRole: LocalEmployeeRolePreset,
            requestedActions: Set<SecurityAction>,
            sourceDeviceName: String,
        ) = active.get().submitClientEmployeeRegistration(displayName, login, password, requestedRole, requestedActions, sourceDeviceName)
        override fun refreshPendingEmployeeRegistrations() = active.get().refreshPendingEmployeeRegistrations()
        override fun approvePendingEmployeeRegistration(requestId: DomainId, approvedActions: Set<SecurityAction>) =
            active.get().approvePendingEmployeeRegistration(requestId, approvedActions)
        override fun rejectPendingEmployeeRegistration(requestId: DomainId) = active.get().rejectPendingEmployeeRegistration(requestId)
        override fun prepareOriginalBranch(branchName: String) = active.get().prepareOriginalBranch(branchName)
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) =
            active.get().issueOriginalBranch(reviewId, installerSecret)
        override fun prepareOriginalNativeTarget() = active.get().prepareOriginalNativeTarget()
        override fun openOriginalFirstAccount() = active.get().openOriginalFirstAccount()
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) = active.get().prepareFirstAccount(input)
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) =
            active.get().installFirstAccount(reviewId, headSecret, employeePassword)
        override fun resumeOriginalInstallationAcknowledgement() = active.get().resumeOriginalInstallationAcknowledgement()
        override fun enrollOriginalLocalClient() = active.get().enrollOriginalLocalClient()
        override fun continueOriginalLocalClientEnrollment() = active.get().continueOriginalLocalClientEnrollment()
        override fun reconnectOriginalLocalClient() = active.get().reconnectOriginalLocalClient()
        override fun recoverOriginalLocalClientWrites() = active.get().recoverOriginalLocalClientWrites()
        override fun openEmployeeEnrollment() = active.get().openEmployeeEnrollment()
        override fun closeEmployeeEnrollment() = active.get().closeEmployeeEnrollment()
        override fun beginEmployeeEnrollment() = active.get().beginEmployeeEnrollment()
        override fun inspectEmployeeEnrollment(originalRequestId: DomainId) = active.get().inspectEmployeeEnrollment(originalRequestId)
        override fun prepareEmployeeEnrollment(account: LocalAccountProvisioning) = active.get().prepareEmployeeEnrollment(account)
        override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray) =
            active.get().approveEmployeeEnrollment(reviewId, headSecret)
        override fun approveEmployeeEnrollmentWithCustody(reviewId: DomainId) = active.get().approveEmployeeEnrollmentWithCustody(reviewId)
        override fun enrollApprovedEmployee(reviewId: DomainId, employeePassword: CharArray) =
            active.get().enrollApprovedEmployee(reviewId, employeePassword)
        override fun enrollEmployeeIntentJournal(reviewId: DomainId) = active.get().enrollEmployeeIntentJournal(reviewId)
        override fun reopenEmployeeIntentJournal(reviewId: DomainId) = active.get().reopenEmployeeIntentJournal(reviewId)
        override fun recoverEmployeeIntentJournalWrites(reviewId: DomainId) = active.get().recoverEmployeeIntentJournalWrites(reviewId)
        override fun finishEmployeeEnrollment(reviewId: DomainId) = active.get().finishEmployeeEnrollment(reviewId)
        override fun openEmployeePolicies() = active.get().openEmployeePolicies()
        override fun openEmployeePolicies(target: LocalSetupEmployeePolicyTarget) = active.get().openEmployeePolicies(target)
        override fun closeEmployeePolicies() = active.get().closeEmployeePolicies()
        override fun beginEmployeePolicy() = active.get().beginEmployeePolicy()
        override fun inspectEmployeePolicy(originalRequestId: DomainId) = active.get().inspectEmployeePolicy(originalRequestId)
        override fun prepareEmployeePolicy(reviewId: DomainId, nextPolicy: ActivatedLocalPolicy) =
            active.get().prepareEmployeePolicy(reviewId, nextPolicy)
        override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray) =
            active.get().approveEmployeePolicy(reviewId, headSecret)
        override fun approveEmployeePolicyWithCustody(reviewId: DomainId) = active.get().approveEmployeePolicyWithCustody(reviewId)
        override fun activateApprovedEmployeePolicy(reviewId: DomainId) = active.get().activateApprovedEmployeePolicy(reviewId)
        override fun lookupEmployeePolicy(reviewId: DomainId) = active.get().lookupEmployeePolicy(reviewId)
        override fun finishEmployeePolicy(reviewId: DomainId) = active.get().finishEmployeePolicy(reviewId)
        override fun openDeviceAdmissions() = active.get().openDeviceAdmissions()
        override fun inspectDeviceAdmission(originalActionId: DomainId) = active.get().inspectDeviceAdmission(originalActionId)
        override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray) =
            active.get().approveDeviceAdmission(reviewId, headSecret)
        override fun admitApprovedDevice(reviewId: DomainId) = active.get().admitApprovedDevice(reviewId)
        override fun lookupDeviceAdmission(reviewId: DomainId) = active.get().lookupDeviceAdmission(reviewId)
        override fun closeDeviceAdmissions() = active.get().closeDeviceAdmissions()
        override fun openRetainedClientReadmission() = active.get().openRetainedClientReadmission()
        override fun importRetainedReadmissionDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) =
            active.get().importRetainedReadmissionDocument(reviewId, kind)
        override fun respondRetainedReadmission(reviewId: DomainId) = active.get().respondRetainedReadmission(reviewId)
        override fun verifyRetainedReadmission(reviewId: DomainId) = active.get().verifyRetainedReadmission(reviewId)
        override fun recoverRetainedReadmission(reviewId: DomainId) = active.get().recoverRetainedReadmission(reviewId)
        override fun exportRetainedReadmissionPossession(reviewId: DomainId) = active.get().exportRetainedReadmissionPossession(reviewId)
        override fun finishRetainedReadmission(reviewId: DomainId) = active.get().finishRetainedReadmission(reviewId)
        override fun beginDeviceReadmission(deviceId: DomainId, mode: LocalDeviceReadmissionModeV1) =
            active.get().beginDeviceReadmission(deviceId, mode)
        override fun chooseFreshDeviceTarget() = active.get().chooseFreshDeviceTarget()
        override fun reviewFreshDeviceTarget(input: LocalSetupFreshDeviceTargetInput) = active.get().reviewFreshDeviceTarget(input)
        override fun prepareFreshDeviceTarget(reviewId: DomainId) = active.get().prepareFreshDeviceTarget(reviewId)
        override fun acquireFreshDeviceSdkIdentity(reviewId: DomainId) = active.get().acquireFreshDeviceSdkIdentity(reviewId)
        override fun inspectOriginalFreshDeviceTarget() = active.get().inspectOriginalFreshDeviceTarget()
        override fun openFreshDevicePairing() = active.get().openFreshDevicePairing()
        override fun beginFreshDevicePairing() = active.get().beginFreshDevicePairing()
        override fun inspectFreshDevicePairing(originalRequestId: DomainId) = active.get().inspectFreshDevicePairing(originalRequestId)
        override fun importFreshDeviceIdentity(reviewId: DomainId) = active.get().importFreshDeviceIdentity(reviewId)
        override fun prepareFreshDeviceChallenge(reviewId: DomainId) = active.get().prepareFreshDeviceChallenge(reviewId)
        override fun importFreshDeviceChallenge(reviewId: DomainId) = active.get().importFreshDeviceChallenge(reviewId)
        override fun respondFreshDeviceChallenge(reviewId: DomainId) = active.get().respondFreshDeviceChallenge(reviewId)
        override fun importFreshDevicePossession(reviewId: DomainId) = active.get().importFreshDevicePossession(reviewId)
        override fun importApprovedPairingMaster(reviewId: DomainId) = active.get().importApprovedPairingMaster(reviewId)
        override fun verifyApprovedPairingMaster(reviewId: DomainId) = active.get().verifyApprovedPairingMaster(reviewId)
        override fun recoverApprovedPairingMaster(reviewId: DomainId) = active.get().recoverApprovedPairingMaster(reviewId)
        override fun proveFreshDeviceTarget(reviewId: DomainId) = active.get().proveFreshDeviceTarget(reviewId)
        override fun reviewUnsignedDevicePairingRetirement(reviewId: DomainId) = active.get().reviewUnsignedDevicePairingRetirement(reviewId)
        override fun retireUnsignedDevicePairing(reviewId: DomainId) = active.get().retireUnsignedDevicePairing(reviewId)
        override fun importUnsignedDevicePairingRetirement(reviewId: DomainId) = active.get().importUnsignedDevicePairingRetirement(reviewId)
        override fun continueUnsignedDevicePairing(reviewId: DomainId) = active.get().continueUnsignedDevicePairing(reviewId)
        override fun exportFreshDeviceDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) =
            active.get().exportFreshDeviceDocument(reviewId, kind)
        override fun recoverFreshDevicePairing(reviewId: DomainId) = active.get().recoverFreshDevicePairing(reviewId)
        override fun handoffFreshDeviceAdmission(reviewId: DomainId) = active.get().handoffFreshDeviceAdmission(reviewId)
        override fun closeFreshDevicePairing() = active.get().closeFreshDevicePairing()
        override fun resetUnlinkedFreshDeviceTarget() = active.get().resetUnlinkedFreshDeviceTarget()
        override fun refreshExistingLocalRoleState() = active.get().refreshExistingLocalRoleState()
        override fun resetLocalDeviceRole(allowActiveReset: Boolean, openClientAfter: Boolean) =
            active.get().resetLocalDeviceRole(allowActiveReset, openClientAfter)
        override fun startLanPairingCourier(bindAddress: String) = active.get().startLanPairingCourier(bindAddress)
        override fun stopLanPairingCourier() = active.get().stopLanPairingCourier()
        override fun acceptLanPairingInvite(rawCode: String) = active.get().acceptLanPairingInvite(rawCode)
        override fun receiveFreshDeviceIdentityFromLan(reviewId: DomainId) = active.get().receiveFreshDeviceIdentityFromLan(reviewId)
        override fun publishFreshDeviceChallengeToLan(reviewId: DomainId) = active.get().publishFreshDeviceChallengeToLan(reviewId)
        override fun receiveFreshDevicePossessionFromLan(reviewId: DomainId) = active.get().receiveFreshDevicePossessionFromLan(reviewId)
        override fun publishApprovedPairingMasterToLan(reviewId: DomainId) = active.get().publishApprovedPairingMasterToLan(reviewId)
        override fun sendFreshDeviceIdentityOverLan(reviewId: DomainId) = active.get().sendFreshDeviceIdentityOverLan(reviewId)
        override fun fetchFreshDeviceChallengeFromLan(reviewId: DomainId) = active.get().fetchFreshDeviceChallengeFromLan(reviewId)
        override fun sendFreshDevicePossessionOverLan(reviewId: DomainId) = active.get().sendFreshDevicePossessionOverLan(reviewId)
        override fun fetchApprovedPairingMasterFromLan(reviewId: DomainId) = active.get().fetchApprovedPairingMasterFromLan(reviewId)
        override fun startLanHost(input: LocalSetupLanInput) = active.get().startLanHost(input)
        override fun reopenOperationalMasterForLanHost() = active.get().reopenOperationalMasterForLanHost()
        override fun refreshLanNetworks() = active.get().refreshLanNetworks()
        override fun startLanDiscovery(input: LocalSetupLanInput) = active.get().startLanDiscovery(input)
        override fun connectDiscoveredLanClient(candidateId: DomainId) = active.get().connectDiscoveredLanClient(candidateId)
        override fun connectLanClient(input: LocalSetupLanInput, endpoint: LocalSetupLanEndpoint) =
            active.get().connectLanClient(input, endpoint)
        override fun refreshLanAttachment() = active.get().refreshLanAttachment()
        override fun recoverLanClient() = active.get().recoverLanClient()
        override fun recoverLanClientWithNetwork(input: LocalSetupLanInput) = active.get().recoverLanClientWithNetwork(input)
        override fun recoverLanClientWithEndpoint(endpoint: LocalSetupLanEndpoint) = active.get().recoverLanClientWithEndpoint(endpoint)
        override fun probeLanClientLiveness() = active.get().probeLanClientLiveness()
        override fun closeLanAttachment() = active.get().closeLanAttachment()
        override fun refreshOriginalStatus() = active.get().refreshOriginalStatus()
        override fun authenticateAndStopLocalMaster(login: String, password: CharArray) =
            active.get().authenticateAndStopLocalMaster(login, password)
        override fun authenticateAndResumeLocalMaster(login: String, password: CharArray) =
            active.get().authenticateAndResumeLocalMaster(login, password)
        override fun refreshMasterBackups() = active.get().refreshMasterBackups()
        override fun createMasterBackup() = active.get().createMasterBackup()
        override fun verifyMasterBackup(backupId: DomainId) = active.get().verifyMasterBackup(backupId)
        override fun restoreMasterBackup(backupId: DomainId) = active.get().restoreMasterBackup(backupId)
        override fun refreshStorageMaintenance() = active.get().refreshStorageMaintenance()
        override fun runStorageCompactionNow() = active.get().runStorageCompactionNow()
        override fun pruneClientArchiveNow() = active.get().pruneClientArchiveNow()
        override fun clearClientEmployeeRegistration() = active.get().clearClientEmployeeRegistration()
        override fun lockPresentation() = active.get().lockPresentation()
        override fun resumePresentation() = active.get().resumePresentation()
    }

    private class Console(
        val slot: LocalTrainingCompositionSlot?,
        val controller: SwappableSetupController,
        val server: DesktopSetupIpcServer,
    )
    private val consolesLock = Any()
    private val consoles = mutableListOf<Console>()
    @Volatile
    private var stopping: Boolean = false

    private fun observeConsoleRetirement(
        slot: LocalTrainingCompositionSlot?,
        coordinator: LocalSetupCoordinator,
        launchRecord: LocalMasterLaunchRecord,
        controllerRef: AtomicReference<SwappableSetupController?>,
        createReplacement: () -> LocalSetupCoordinator,
        serverRef: AtomicReference<DesktopSetupIpcServer?>,
        completion: Deferred<Unit>,
    ) {
        val label = slot?.name ?: "LIVE"
        PosDiag.info(
            component = "desktop.service",
            event = "console_retiring",
            fields = mapOf("slot" to label),
        )
        completion.invokeOnCompletion { failure ->
            if (stopping) {
                if (failure == null) {
                    synchronized(consolesLock) {
                        consoles.removeAll { it.controller.current === coordinator }
                    }
                } else {
                    DesktopSelfOwnedMasterDiagnostics.warn(
                        "Desktop setup console retirement unconfirmed during service stop for $label: ${failure::class.simpleName}",
                    )
                }
                return@invokeOnCompletion
            }
            if (failure != null) {
                DesktopSelfOwnedMasterDiagnostics.warn(
                    "Desktop setup console retirement unconfirmed for $label: ${failure::class.simpleName}",
                )
                return@invokeOnCompletion
            }
            val proxy = controllerRef.get()
            if (proxy != null && launchRecord.read() == LocalMasterLaunchRecord.Read.Stopped) {
                // Authenticated STOP completed cleanly: keep the IPC endpoint alive and hot-swap
                // a fresh stopped-state coordinator so the Desktop UI immediately shows
                // lifecycleStopped = true with Restore and Resume actions (#858 F-03).
                val replacement = runCatching { createReplacement() }.onFailure { err ->
                    DesktopSelfOwnedMasterDiagnostics.warn(
                        "Failed creating stopped-state replacement coordinator for $label: ${err::class.simpleName}",
                    )
                }.getOrNull()
                if (replacement != null) {
                    val installed = synchronized(consolesLock) {
                        if (!stopping && consoles.any { it.controller === proxy }) {
                            proxy.swap(expected = coordinator, replacement = replacement)
                        } else {
                            false
                        }
                    }
                    if (installed) {
                        PosDiag.info(
                            component = "desktop.service",
                            event = "console_replaced_after_stop",
                            fields = mapOf("slot" to label),
                        )
                        replacement.reopenRetainedMaster()
                        return@invokeOnCompletion
                    } else {
                        runCatching { replacement.requestRetirement() }
                        return@invokeOnCompletion
                    }
                }
            }
            val srv = serverRef.get()
            if (srv != null) {
                runCatching { srv.close() }
                scope.launch(Dispatchers.IO) { runCatching { srv.closeAndJoin() } }
            }
            synchronized(consolesLock) {
                consoles.removeAll { it.controller === proxy || it.controller.current === coordinator }
            }
        }
    }

    private fun startConsole(slot: LocalTrainingCompositionSlot?): Console {
        val documents = DesktopSetupIpcDocuments()
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val root = if (slot == null) DesktopMasterServiceDirectories.setup(service)
            else DesktopMasterServiceDirectories.setupTraining(service, slot)
        val storages = DesktopSetupStorages(root)
        val headCustody = com.ukkera.pos.app.gateway.setup.FileLocalMasterHeadCustody(
            root.resolve("master-head-custody.dat").toFile(),
        )
        val services = DesktopMasterSetupNativeServices(DesktopMasterSetupPlatform(
            openProvisioner = { originalOnly ->
                when {
                    slot != null && originalOnly -> DesktopSelfOwnedEnrollmentSource.openTrainingOriginal(service, slot)
                    slot != null -> DesktopSelfOwnedEnrollmentSource.openTraining(service, slot)
                    originalOnly -> DesktopSelfOwnedEnrollmentSource.openOriginal(service)
                    else -> DesktopSelfOwnedEnrollmentSource.open(service)
                }
            },
            openTarget = { preparation ->
                when {
                    slot != null && preparation -> DesktopSelfOwnedInstallationOwner.prepareTraining(service, slot)
                    slot != null -> DesktopSelfOwnedInstallationOwner.openTraining(service, slot)
                    preparation -> DesktopSelfOwnedInstallationOwner.prepareOriginal(service)
                    else -> DesktopSelfOwnedInstallationOwner.openOriginal(service)
                }
            },
            factory = factory,
            identityStore = identityStore,
            // Same-device original Client over the service's own custody (never the UI-process stores).
            clientJournals = {
                val custody = if (slot == null) DesktopMasterClientJournalCustody.open(service)
                    else DesktopMasterClientJournalCustody.openTraining(service, slot)
                DesktopClientJournalStorages.masterService(custody)
            },
            // Encrypted full-state archives in the service's own owner-only custody and OS recovery key.
            masterBackups = {
                val custody = if (slot == null) DesktopMasterBackupCustody.open(service)
                    else DesktopMasterBackupCustody.openTraining(service, slot)
                DesktopMasterBackups.open(custody)
            },
            inspectRoleState = {
                val diskState = DesktopSelfOwnedInstallationOwner.inspectLocalMasterDiskState(service, slot)
                when {
                    diskState == DesktopSelfOwnedInstallationOwner.LocalMasterDiskState.ACTIVE_MASTER ||
                        runCatching { headCustody.hasHeadCustody() }.getOrDefault(false) ->
                        com.ukkera.pos.app.setup.LocalSetupExistingRoleState.ACTIVE_MASTER
                    diskState == DesktopSelfOwnedInstallationOwner.LocalMasterDiskState.INCOMPLETE_MASTER ->
                        com.ukkera.pos.app.setup.LocalSetupExistingRoleState.INCOMPLETE_MASTER
                    else -> com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE
                }
            },
            resetRole = { allowActive ->
                if (!allowActive && runCatching { headCustody.hasHeadCustody() }.getOrDefault(false)) {
                    false
                } else {
                    val diskReset = DesktopSelfOwnedInstallationOwner.resetLocalMasterDiskState(service, slot, allowActive)
                    if (diskReset) {
                        runCatching { headCustody.clear() }
                        listOf(
                            "ukkera.employee-enrollment-setup-ui.v1",
                            "ukkera.original-device-admission-setup-ui.v1",
                            "ukkera.fresh-device-pairing-target-setup-ui.v1",
                            "ukkera.fresh-device-pairing-master-setup-ui.v1",
                            "ukkera.local-master-launch.v1",
                            "ukkera.local-lan-launch.v1",
                            "ukkera.local-master-lifecycle-intent.v1",
                            "ukkera.local-master-stop-binding.v1",
                            "master-head-custody.dat",
                        ).forEach { name ->
                            runCatching { root.resolve(name).toFile().deleteRecursively() }
                        }
                    }
                    diskReset
                }
            },
        ), slot, headCustody)
        val launchRecord = LocalMasterLaunchRecord(storages.launch)
        val serverRef = AtomicReference<DesktopSetupIpcServer?>(null)
        val controllerRef = AtomicReference<SwappableSetupController?>(null)
        fun createCoordinator(): LocalSetupCoordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = launchRecord,
            lanLaunchRecord = LocalLanLaunchRecord(storages.lanLaunch),
            execution = DesktopLocalSetupExecution(),
            beforeRetirement = { retiringCoordinator, completion ->
                observeConsoleRetirement(
                    slot = slot,
                    coordinator = retiringCoordinator,
                    launchRecord = launchRecord,
                    controllerRef = controllerRef,
                    createReplacement = ::createCoordinator,
                    serverRef = serverRef,
                    completion = completion,
                )
            },
            beforeClientHosting = {},
            deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
            freshDevicePairingIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster),
            pairingDocuments = documents,
            lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
            stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
            headCustody = headCustody,
        )
        val controllerProxy = SwappableSetupController(createCoordinator(), scope)
        controllerRef.set(controllerProxy)
        val server = DesktopSetupIpcServer(
            controller = controllerProxy,
            documents = documents,
            scope = scope,
            employeeGateway = services.localClient,
            onUnexpectedSessionFailure = { failure ->
                DesktopSelfOwnedMasterDiagnostics.warn("Desktop setup IPC session failed: ${failure::class.simpleName}")
            },
        )
        serverRef.set(server)
        val listener = endpoint(slot)
        // An authenticated peer reaches the training endpoint only after explicitly
        // selecting this slot. Trigger its existing-only reopen on that connection.
        val selected = if (slot == null) listener else object : DesktopSetupIpcEndpoint by listener {
            override fun accept() = listener.accept().also { connection ->
                try { controllerProxy.current.reopenRetainedMaster() }
                catch (failure: Throwable) { connection.close(); throw failure }
            }
        }
        server.serve(selected)
        return Console(slot, controllerProxy, server).also { console ->
            synchronized(consolesLock) { consoles += console }
        }
    }

    @Synchronized fun start() {
        check(synchronized(consolesLock) { consoles.isEmpty() })
        val live = startConsole(null)
        live.controller.current.reopenRetainedMaster()
        for (slot in LocalTrainingCompositionSlot.entries) {
            runCatching { startConsole(slot) }.onFailure {
                DesktopSelfOwnedMasterDiagnostics.warn("Training setup console unavailable for ${slot.name}")
            }
        }
        // Scheduled backups & idle 90-day storage maintenance: due checks only via operational Master.
        scope.launch {
            while (isActive) {
                delay(SCHEDULE_CHECK_MILLIS)
                val currentLive = synchronized(consolesLock) { consoles.firstOrNull { it.slot == null } } ?: break
                runCatching { currentLive.controller.current.runScheduledMasterBackup() }
                    .onFailure { failure ->
                        if (failure is CancellationException) throw failure
                        PosDiag.warn("desktop.master.scheduler", "scheduled_backup_failed", error = failure)
                    }
                runCatching { currentLive.controller.current.runScheduledStorageMaintenance() }
                    .onFailure { failure ->
                        if (failure is CancellationException) throw failure
                        PosDiag.warn("desktop.master.scheduler", "scheduled_maintenance_failed", error = failure)
                    }
            }
        }
    }

    /** Ordinary service stop: unintentional retirement (never an authenticated product STOP). */
    @Synchronized fun stop(timeoutMillis: Long = 25_000L): DesktopMasterStopOutcome {
        val activeConsoles = synchronized(consolesLock) {
            stopping = true
            consoles.toList()
        }
        return try {
            val targets = activeConsoles.map { console ->
                DesktopStopConsoleTarget(
                    lockPresentation = { console.controller.current.lockPresentation() },
                    closeAndJoinIpc = { console.server.closeAndJoin() },
                    requestRetirement = { console.controller.current.requestRetirement() },
                )
            }
            val finalOutcome = runBlocking {
                stopDesktopConsoles(targets, timeoutMillis = timeoutMillis)
            }
            if (finalOutcome !is DesktopMasterStopOutcome.Confirmed) {
                DesktopSelfOwnedMasterDiagnostics.warn("Desktop Master retirement did not confirm cleanly: $finalOutcome")
            }
            finalOutcome
        } finally {
            activeConsoles.forEach { it.controller.stopForwarding() }
            scope.cancel()
        }
    }

    companion object {
        private const val SCHEDULE_CHECK_MILLIS = 15L * 60 * 1000

        /** Fails closed (throws) unless this process is the packaged service with observed identity. */
        fun windows(): DesktopMasterServiceHost {
            val identity = DesktopWindowsServiceIdentity.current().target()
            DesktopWindowsConsolePeerAccess.grant(identity)
            val family = identity.packageFamilyName
            return DesktopMasterServiceHost(identity,
                identityStore = { WindowsDpapiSecureIdentityStore.open() },
                endpoint = { slot -> DesktopSetupWindowsPipe.listen(expectedClientFamily = family, slot = slot) })
        }

        /** macOS: the same signed app launched by its per-user LaunchAgent. */
        fun mac(): DesktopMasterServiceHost {
            // Expected identity from the signing build; the running signature must match it exactly.
            val identity = DesktopMacServiceIdentity.configured().getOrThrow()
            return DesktopMasterServiceHost(identity,
                identityStore = { MacMasterKeychainSelection.openIdentityStore() },
                endpoint = { slot -> DesktopSetupUnixIpc.listen(macConsoleDirectory(slot)) })
        }

        /**
         * The per-user console directory both the LaunchAgent and the UI resolve (owner-only 0700).
         * Kept short under `~/Library/Caches/ukkera-pos-ipc/m<suffix>` so `setup.sock` stays well
         * under Darwin's 104-byte `sockaddr_un.sun_path` limit even for long macOS usernames.
         */
        fun macConsoleDirectory(slot: LocalTrainingCompositionSlot? = null): Path =
            Path.of(checkNotNull(System.getProperty("user.home")), "Library", "Caches", "ukkera-pos-ipc",
                "m" + desktopMasterConsoleSuffix(slot)).toAbsolutePath().normalize()

        /** Runs the macOS service mode until the LaunchAgent terminates the process. */
        fun runMac(): Int {
            if (!Platform.isMac()) return 3
            val host = runCatching { mac() }.getOrElse { failure ->
                com.ukkera.pos.diagnostics.PosDiag.error("desktop.service", "mac_host_init_failed", error = failure)
                return 4
            }
            return runPosixHost(host)
        }

        /** Linux: the per-user Master service launched by `systemd --user` or background supervisor. */
        fun linux(): DesktopMasterServiceHost {
            val identity = LinuxDesktopFiles.observeOwnServiceIdentity()
            return DesktopMasterServiceHost(identity,
                identityStore = { LinuxSecureIdentityStore.openMaster() },
                endpoint = { slot -> DesktopSetupUnixIpc.listen(linuxConsoleDirectory(slot)) })
        }

        /** The per-user console directory both the Linux Master service and UI resolve (prefers `$XDG_RUNTIME_DIR`). */
        fun linuxConsoleDirectory(slot: LocalTrainingCompositionSlot? = null): Path =
            LinuxDesktopFiles.runtimeDirectory().resolve("master-console" + desktopMasterConsoleSuffix(slot))

        /** Runs the Linux service mode until SIGTERM/SIGINT terminates the process. */
        fun runLinux(): Int {
            if (!Platform.isLinux()) return 3
            val host = runCatching { linux() }.getOrElse { failure ->
                com.ukkera.pos.diagnostics.PosDiag.error("desktop.service", "linux_host_init_failed", error = failure)
                return 4
            }
            return runPosixHost(host)
        }

        private fun runPosixHost(host: DesktopMasterServiceHost): Int {
            val stopped = java.util.concurrent.CountDownLatch(1)
            val outcome = AtomicReference<DesktopMasterStopOutcome?>(null)
            Runtime.getRuntime().addShutdownHook(Thread {
                val stopOutcome = runCatching { host.stop() }.getOrElse {
                    DesktopMasterStopOutcome.Failed(it::class.simpleName ?: "StopException")
                }
                outcome.set(stopOutcome)
                stopped.countDown()
                if (stopOutcome !is DesktopMasterStopOutcome.Confirmed) {
                    runCatching { System.err.flush() }
                    runCatching { System.out.flush() }
                    Runtime.getRuntime().halt(stopOutcome.serviceExitCode)
                }
            })
            host.start()
            stopped.await()
            return outcome.get()?.serviceExitCode ?: 0
        }
    }
}

internal fun desktopMasterConsoleSuffix(slot: LocalTrainingCompositionSlot?): String = when (slot) {
    null -> ""
    LocalTrainingCompositionSlot.TRAINING_1 -> ".t1"
    LocalTrainingCompositionSlot.TRAINING_2 -> ".t2"
}
