package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import com.ukkera.pos.app.setup.LocalLanPairingCourierView
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupDefinitionReview
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionOutcome
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionStage
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupExistingRoleState
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceTargetInput
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.recovery.store.MasterBackupOutcome
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyFoundingAction
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDeviceReadmissionModeV1
import com.ukkera.pos.security.LocalMasterLifecycleAction
import com.ukkera.pos.security.LocalMasterLifecycleIntent
import com.ukkera.pos.security.LocalProvisioner
import com.ukkera.pos.security.LocalProvisionerInspection
import com.ukkera.pos.security.LocalProvisionerPendingAction
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Internal shared host handle owning the single coordinator lock, mutable state, and collaborators. */
internal class SetupCoordinatorHost(
    val services: LocalSetupNativeServices,
    val employeeSetupIntents: LocalEmployeeSetupIntents,
    val launchRecord: LocalMasterLaunchRecord,
    val beforeClientHosting: () -> Unit,
    val deviceAdmissionIntents: LocalDeviceAdmissionIntents?,
    val freshDevicePairingIntents: LocalFreshDevicePairingIntents?,
    val pairingDocuments: LocalSetupPairingDocuments?,
    val lifecycleIntents: LocalMasterLifecycleIntentStore?,
    val stopBindingIntents: LocalMasterLifecycleIntentStore?,
    val lanLaunchRecord: LocalLanLaunchRecord?,
    val gate: LocalSetupMonitor,
    val scope: CoroutineScope,
    private val activeWorkProvider: () -> Boolean,
    private val activeWorkKindProvider: () -> LocalSetupWork?,
    private val retiringProvider: () -> Boolean,
    private val startOp: (LocalSetupWork, Set<LocalSetupPhase>, Boolean, Boolean, () -> SetupOperation) -> Unit,
    private val canAdmitOp: (Boolean) -> Boolean,
    private val continueWorkOp: () -> Boolean,
    private val changeOp: ((LocalSetupView) -> LocalSetupView) -> Unit,
    private val failOp: (LocalSetupProblem) -> Unit,
    private val acquisitionFailureOp: (SelfOwnedInstallationFailureV1) -> Unit,
    private val nativeFailureOp: (SelfOwnedInstallationFailureV1) -> Unit,
    private val authorityFailureOp: (LocalCompanyAuthorityResult.Unavailable) -> Unit,
    private val problemLockedOp: (LocalSetupProblem) -> Unit,
    private val publishLockedOp: () -> Unit,
    private val lockPresentationOp: () -> Unit,
    private val requestRetirementOp: (Boolean) -> Deferred<Unit>,
    private val beginRetirementOp: (LocalMasterLifecycleIntent?) -> Deferred<Unit>,
    private val onEmployeeCreatedOp: (com.ukkera.pos.security.BranchScope, DomainId, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
) {
    var view: LocalSetupView = LocalSetupView()
    var native: OwnedNative? = null
    var automaticReopenAttempted: Boolean = false
    var foundingAction: LocalCompanyFoundingAction? = null
    var branchAction: LocalProvisionerPendingAction? = null
    var retainedPreparation: SelfOwnedAllocationCoordinatesV1? = null
    var freshTargetOriginal: LocalSetupFreshDeviceTargetOriginal? = null
    var retainedReadmissionOriginal: LocalSetupRetainedReadmissionOriginal? = null
    // A terminal attachment remains bound to this exact native owner/configuration. Neither
    // failed construction nor LAN-only close re-arms another factory in this setup lifetime.
    // Explicit readmission alone may release a confirmed-closed original and reopen that
    // SAME target existing-only; it never restarts the old connection or creates a target.
    var lanAttachment: LanAttachment? = null
    var lanNetworks: List<LocalSetupLanNetwork> = emptyList()
    var existingLocalRoleState: LocalSetupExistingRoleState = LocalSetupExistingRoleState.NONE
    var existingLocalRoleEpoch: Long = 0L
    // Set before acquisition. A partial holder retains any returned actual owner even if the
    // handoff fails. With no returned handle, the factory's cleanup remains unacknowledged.
    var acquisitionCloseUnobserved: Boolean = false
    val activeWork: Boolean get() = activeWorkProvider()
    val activeWorkKind: LocalSetupWork? get() = activeWorkKindProvider()
    val retiring: Boolean get() = retiringProvider()

    val ownership: SetupNativeOwnership = SetupNativeOwnership(this)
    val provisioning: SetupProvisioningCoordinator = SetupProvisioningCoordinator(this)
    val masterLifecycle: SetupMasterLifecycleCoordinator = SetupMasterLifecycleCoordinator(this)
    val lanAttachmentCoordinator: SetupLanAttachmentCoordinator = SetupLanAttachmentCoordinator(this)
    val employeeEnrollment: SetupEmployeeEnrollmentCoordinator = SetupEmployeeEnrollmentCoordinator(this)
    val employeePolicy: SetupEmployeePolicyCoordinator = SetupEmployeePolicyCoordinator(this)
    val deviceAdmission: SetupDeviceAdmissionCoordinator = SetupDeviceAdmissionCoordinator(this)
    val freshDeviceTarget: SetupFreshDeviceTargetCoordinator = SetupFreshDeviceTargetCoordinator(this)
    val freshDevicePairing: SetupFreshDevicePairingCoordinator = SetupFreshDevicePairingCoordinator(this)
    val retainedReadmission: SetupRetainedReadmissionCoordinator = SetupRetainedReadmissionCoordinator(this)
    val lanPairingTransfer: SetupLanPairingTransferCoordinator = SetupLanPairingTransferCoordinator(this)
    lateinit var quickStore: SetupQuickStoreCoordinator
    lateinit var lanPairing: SetupLanPairingCoordinator
    lateinit var selfRegistration: SetupSelfRegistrationCoordinator

    fun start(
        kind: LocalSetupWork,
        phases: Set<LocalSetupPhase>,
        allowLocked: Boolean = false,
        allowRetainedClientReadmission: Boolean = false,
        prepare: () -> SetupOperation,
    ) = startOp(kind, phases, allowLocked, allowRetainedClientReadmission, prepare)
    fun canAdmit(allowLocked: Boolean = false): Boolean = canAdmitOp(allowLocked)
    fun continueWork(): Boolean = continueWorkOp()
    fun change(update: (LocalSetupView) -> LocalSetupView) = changeOp(update)
    fun fail(problem: LocalSetupProblem) = failOp(problem)
    fun acquisitionFailure(reason: SelfOwnedInstallationFailureV1) = acquisitionFailureOp(reason)
    fun nativeFailure(reason: SelfOwnedInstallationFailureV1) = nativeFailureOp(reason)
    fun authorityFailure(result: LocalCompanyAuthorityResult.Unavailable) = authorityFailureOp(result)
    fun problemLocked(problem: LocalSetupProblem) = problemLockedOp(problem)
    fun publishLocked() = publishLockedOp()
    fun lockPresentation() = lockPresentationOp()
    fun requestRetirement(intentional: Boolean = false): Deferred<Unit> = requestRetirementOp(intentional)
    fun beginRetirement(authenticatedStop: LocalMasterLifecycleIntent? = null): Deferred<Unit> = beginRetirementOp(authenticatedStop)
    fun onEmployeeAccountCreated(
        scope: com.ukkera.pos.security.BranchScope,
        actorId: DomainId,
        needsCashCustody: Boolean,
        tryImmediateActiveSession: Boolean,
    ) = onEmployeeCreatedOp(scope, actorId, needsCashCustody, tryImmediateActiveSession)
}

/**
 * Shared setup/enrollment/recovery state machine. The platform supplies concrete native owners
 * and OS adapters; no platform implements its own ceremony, original-ID or restart rules.
 * Ports are composition, not authority: only the actual native services may grant installation,
 * sessions or master access. UI review IDs remain stale-presentation discriminators only.
 */
public class LocalSetupCoordinator(
    private val services: LocalSetupNativeServices,
    private val employeeSetupIntents: LocalEmployeeSetupIntents,
    private val launchRecord: LocalMasterLaunchRecord,
    private val execution: LocalSetupExecution,
    /** Immediate same-process unpublication; never a native/admission provider. */
    private val beforeRetirement: (LocalSetupCoordinator, Deferred<Unit>) -> Unit,
    /** Native hosting notice/lifecycle plumbing, not master authority. */
    private val beforeClientHosting: () -> Unit,
    /** Separate original-intent namespace. Absence cannot enable device admission. */
    private val deviceAdmissionIntents: LocalDeviceAdmissionIntents? = null,
    private val freshDevicePairingIntents: LocalFreshDevicePairingIntents? = null,
    private val pairingDocuments: LocalSetupPairingDocuments? = null,
    /** Durable pre-dispatch lifecycle request identity; separate from launch bytes. */
    private val lifecycleIntents: LocalMasterLifecycleIntentStore? = null,
    /** Exact twelve-coordinate binding for the durable STOP projection. */
    private val stopBindingIntents: LocalMasterLifecycleIntentStore? = null,
    /** Separate role/network intent. It can reopen existing native owners only. */
    private val lanLaunchRecord: LocalLanLaunchRecord? = null,
    /** OS-protected local Master custody for single-owner branch setup & 1-click approvals. */
    private val headCustody: LocalMasterHeadCustody = InMemoryLocalMasterHeadCustody(),
    /** Optional Manager authority verifier for post-setup custody-backed approvals (#845). */
    private val managerAuthVerifier: (suspend (SecurityAction, LocalSetupManagerCredentials?) -> Boolean)? = null,
    /** Optional hook invoked after an employee account is created via enrollment or self-registration approval. */
    private val onEmployeeEnrolled: (suspend (actorId: DomainId, needsCashCustody: Boolean) -> Unit)? = null,
) : LocalSetupController {
    private val gate = LocalSetupMonitor()
    private val scope = CoroutineScope(SupervisorJob() + execution.dispatcher)
    private val published = MutableStateFlow(LocalSetupView())
    override val compositionProfile: LocalCompositionSdkProfileV1? get() = services.compositionProfile
    override val state: StateFlow<LocalSetupView> = published.asStateFlow()
    private var active: Work? = null
    private var retiring = false
    private var retirement: CompletableDeferred<Unit>? = null
    private var retiringAt: Long? = null
    private var retirementWatchMillis = SetupCoordinatorConstants.OPERATION_MILLIS
    private val clockGate = LocalSetupMonitor()
    private var lastElapsed = execution.elapsedMillis()

    private fun elapsedOrNull(): Long? = try { elapsed() } catch (_: Exception) { null }

    private val host: SetupCoordinatorHost = SetupCoordinatorHost(
        services = services, employeeSetupIntents = employeeSetupIntents, launchRecord = launchRecord,
        beforeClientHosting = beforeClientHosting, deviceAdmissionIntents = deviceAdmissionIntents,
        freshDevicePairingIntents = freshDevicePairingIntents, pairingDocuments = pairingDocuments,
        lifecycleIntents = lifecycleIntents, stopBindingIntents = stopBindingIntents,
        lanLaunchRecord = lanLaunchRecord, gate = gate, scope = scope,
        activeWorkProvider = { active != null }, activeWorkKindProvider = { active?.kind }, retiringProvider = { retiring },
        startOp = ::start, canAdmitOp = ::canAdmit, continueWorkOp = ::continueWork, changeOp = ::change,
        failOp = ::fail, acquisitionFailureOp = ::acquisitionFailure, nativeFailureOp = ::nativeFailure,
        authorityFailureOp = ::authorityFailure, problemLockedOp = ::problemLocked, publishLockedOp = ::publishLocked,
        lockPresentationOp = ::lockPresentation, requestRetirementOp = ::requestRetirement, beginRetirementOp = ::beginRetirement,
        onEmployeeCreatedOp = ::handleEmployeeAccountCreated,
    )

    private val quickStoreCoordinator: SetupQuickStoreCoordinator = SetupQuickStoreCoordinator(
        gate = gate, scope = scope, headCustody = headCustody, isRetiringLocked = { retiring },
        continueWork = ::continueWork, change = ::change, publishLocked = ::publishLocked,
        problemLocked = ::problemLocked, fail = ::fail, nativeFailure = ::nativeFailure,
        authorityFailure = ::authorityFailure, start = { kind, phases, prepare -> start(kind, phases, prepare = prepare) },
        host = object : SetupQuickStoreCoordinator.QuickStoreHost {
            override suspend fun acquireProvisioner(originalOnly: Boolean): SetupQuickStoreCoordinator.ProvisionerHandle? {
                val owner = host.ownership.acquireProvisioner(originalOnly) ?: return null
                return object : SetupQuickStoreCoordinator.ProvisionerHandle {
                    override val value: LocalProvisioner get() = owner.value
                    override suspend fun inspectCompany(existing: LocalProvisionerInspection) = host.provisioning.inspectCompany(owner, existing)
                    override suspend fun issueGrant(pendingBranch: LocalProvisionerPendingAction, installerSecret: CharArray) = when (
                        val issued = host.provisioning.issueOriginalGrant(owner.value, pendingBranch, installerSecret)
                    ) {
                        is SetupProvisioningCoordinator.OriginalGrant.Retained -> SetupQuickStoreCoordinator.GrantResult.Retained(issued.coordinates)
                        is SetupProvisioningCoordinator.OriginalGrant.Unresolved -> SetupQuickStoreCoordinator.GrantResult.Unresolved(issued.reason)
                    }
                    override suspend fun close() = host.ownership.closeNativeOwner(owner)
                }
            }
            override fun retainFoundingAction(action: LocalCompanyFoundingAction) { host.foundingAction = action }
            override fun retainBranchAction(action: LocalProvisionerPendingAction) { host.branchAction = action }
            override fun retainPreparationCoordinates(coordinates: SelfOwnedAllocationCoordinatesV1) { host.retainedPreparation = coordinates }
            override suspend fun prepareAndReadTarget(coordinates: SelfOwnedAllocationCoordinatesV1, branchName: String): Boolean {
                val prepTarget = host.ownership.acquireTarget(preparation = true) ?: return false
                return continueWork() && host.provisioning.readNative(prepTarget, coordinates, branchName)
            }
            override suspend fun openOriginalInstallation(keepPendingOwner: Boolean) = host.provisioning.openOriginalInstallation(keepPendingOwner)
            override fun activeOperationalTargetLocked(): SetupQuickStoreCoordinator.OperationalTargetHandle? {
                val target = host.native as? Target ?: return null
                val master = target.master ?: return null
                return object : SetupQuickStoreCoordinator.OperationalTargetHandle {
                    override val master: LocalSetupMaster get() = master
                    override val coordinates: SelfOwnedAllocationCoordinatesV1 get() = target.context.materialAtOpen.coordinates
                    override fun setDefinition(snapshot: LocalBranchInstallationSnapshotV2) { target.definition = snapshot }
                    override fun markInstalledInThisLifetimeLocked() { target.installedInThisLifetime = true }
                }
            }
            override suspend fun presentInstallationResult(outcome: LocalMasterInstallationOutcome) = host.provisioning.presentInstallationResult(outcome)
            override suspend fun attachReopenedCohostClient(): Boolean {
                val reopened = withSetupLock(gate) {
                    (host.native as? Target)?.takeIf {
                        !retiring && host.view.phase == LocalSetupPhase.INSTALLATION_RETAINED &&
                            it.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL && it.localClient == null
                    }
                }
                val reopenedMaster = reopened?.master ?: return false
                beforeClientHosting()
                val action = if (reopenedMaster.permitsFirstClientEnrollment()) LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT
                else LocalOriginalClientJournalAction.REOPEN_EXISTING
                host.masterLifecycle.attachOriginalClient(reopened, reopenedMaster, action, automatic = false)
                return true
            }
            override suspend fun activateInitialOwnerCreationConfiguration(
                basePolicy: ActivatedLocalPolicy,
                headSecret: CharArray,
            ) {
                val client = withSetupLock(gate) {
                    (host.native as? Target)?.localClient?.takeIf { !retiring && it.isCurrent() }
                } ?: return
                val upgraded = buildSuperUserCreationPolicyUpgrade(basePolicy)
                val prep = try {
                    client.prepareEmployeePolicy(DomainId.random(), upgraded)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.quick_store", "owner_creation_config_prepare_failed", error = failure)
                    return
                }
                val action = (prep as? LocalCompanyAuthorityResult.Value)?.value ?: return
                val approved = try {
                    client.approveEmployeePolicy(action, action.headLogin, headSecret)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.quick_store", "owner_creation_config_approve_failed", error = failure)
                    return
                }
                val receipt = (approved as? LocalCompanyAuthorityResult.Value)?.value ?: return
                val outcome = try {
                    client.activateEmployeePolicy(receipt, upgraded)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.quick_store", "owner_creation_config_activate_failed", error = failure)
                    return
                }
                PosDiag.info(
                    "setup.quick_store",
                    "owner_creation_config_upgraded",
                    fields = mapOf("applied" to (outcome is LocalCredentialAdministrationResult.Applied).toString()),
                )
            }
            override suspend fun provisionDefaultStoreDefaults(
                ownerLogin: String,
                ownerPassword: CharArray,
                businessType: com.ukkera.pos.app.setup.LocalBusinessType,
            ) {
                try {
                    val client = withSetupLock(gate) {
                        (host.native as? Target)?.localClient?.takeIf { !retiring && it.isCurrent() }
                    } ?: return
                    val gateway = client.localBranchGateway() ?: return
                    provisionDefaultStoreDefaultsOnGateway(
                        gateway = gateway,
                        ownerLogin = ownerLogin,
                        ownerPassword = ownerPassword,
                        businessType = businessType,
                        shouldContinue = ::continueWork,
                        isFreshStore = true,
                    )
                } finally {
                    ownerPassword.fill('\u0000')
                }
            }
            override fun approveEmployeeEnrollment(
                reviewId: DomainId,
                headSecret: CharArray,
                managerAuthGate: SetupManagerAuthGate?,
            ) = host.employeeEnrollment.approveEmployeeEnrollment(reviewId, headSecret, managerAuthGate)
            override fun approveEmployeePolicy(
                reviewId: DomainId,
                headSecret: CharArray,
                managerAuthGate: SetupManagerAuthGate?,
            ) = host.employeePolicy.approveEmployeePolicy(reviewId, headSecret, managerAuthGate)
            override fun approveDeviceAdmission(
                reviewId: DomainId,
                headSecret: CharArray,
                managerAuthGate: SetupManagerAuthGate?,
            ) = host.deviceAdmission.approveDeviceAdmission(reviewId, headSecret, managerAuthGate)
            override fun canOrchestrateLanDeviceAcceptLocked(): Boolean {
                val t = host.native as? Target; val orig = t?.deviceAdmissionOriginal; val fresh = t?.freshPairingOriginal
                return host.view.phase == LocalSetupPhase.DEVICE_ADMISSION && lanPairingCoordinator.currentCourierStateLocked() != null &&
                    orig != null && fresh != null && fresh.action?.originalActionId == orig.actionId
            }
            override fun runOrchestratedLanDeviceAccept(
                reviewId: DomainId,
                secret: CharArray,
                managerAuthGate: SetupManagerAuthGate?,
            ) = host.deviceAdmission.runOrchestratedLanDeviceAccept(reviewId, secret, managerAuthGate)
        },
        managerAuthVerifier = managerAuthVerifier,
    ).also { host.quickStore = it }

    private val lanPairingCoordinator: SetupLanPairingCoordinator = SetupLanPairingCoordinator(
        gate = gate, scope = scope, isRetiringLocked = { retiring }, currentViewLocked = { host.view },
        activeMasterScopeLocked = { (host.native as? Target)?.context?.materialAtOpen?.coordinates?.scope },
        activeLanHostPortLocked = { (host.lanAttachment as? LanHost)?.endpoint?.port?.takeIf { it in 1..65535 } ?: 0 },
        readBranchProfileDirect = quickStoreCoordinator::readBranchProfileDirect, publishLocked = ::publishLocked,
        isTrainingComposition = { services.compositionProfile is LocalTrainingSdkProfileV1 },
        operatingModeLocked = quickStoreCoordinator::operatingModeCachedLocked,
    ).also { host.lanPairing = it }

    private val selfRegistrationCoordinator: SetupSelfRegistrationCoordinator = SetupSelfRegistrationCoordinator(
        gate = gate, scope = scope, employeeSetupIntents = employeeSetupIntents, quickStore = quickStoreCoordinator,
        isRetiringLocked = { retiring }, currentViewLocked = { host.view }, elapsedOrNull = ::elapsedOrNull,
        activeLocalClientLocked = { (host.native as? Target)?.localClient?.takeIf { it.isCurrent() } },
        activeTargetBranchNameLocked = { (host.native as? Target)?.context?.materialAtOpen?.branchName },
        connectedLanClientLocked = {
            (host.lanAttachment as? LanClient)?.takeIf { !retiring && it.captured && it.status == LocalSetupLanStatus.CONNECTED }
                ?.let { att -> SetupSelfRegistrationCoordinator.ConnectedLanClientHandle(att.value, att.retainedScope) { host.lanAttachment === att } }
        },
        requireEmployeeTargetContextLocked = {
            val target = host.employeeEnrollment.requireEmployeeTarget()
            SetupSelfRegistrationCoordinator.EmployeeTargetContext(requireNotNull(target.localClient), target.context.materialAtOpen.coordinates)
        },
        publishLocked = ::publishLocked, problemLocked = ::problemLocked,
        start = { kind, phases, prepare -> start(kind, phases, prepare = prepare) },
        employeeOpenPhases = SetupCoordinatorConstants.EMPLOYEE_OPEN_PHASES,
        managerAuthVerifier = managerAuthVerifier,
        onEmployeeCreated = { branchScope, actorId, needsCashCustody ->
            handleEmployeeAccountCreatedSuspend(branchScope, actorId, needsCashCustody, tryImmediateActiveSession = true)
        },
        operatingModeLocked = quickStoreCoordinator::operatingModeCachedLocked,
    ).also { host.selfRegistration = it }

    private val backupAndMaintenanceCoordinator: SetupBackupAndMaintenanceCoordinator = SetupBackupAndMaintenanceCoordinator(
        gate = gate, services = services, launchRecord = launchRecord, stopBindingIntents = stopBindingIntents,
        isRetiringLocked = { retiring }, isViewLockedLocked = { host.view.locked }, hasActiveNativeLocked = { host.native != null },
        operationalBackupMaster = ::operationalBackupMaster,
        requireOperationalTargetMasterLocked = { host.ownership.requireTarget().master ?: throw SetupOriginalRequired() },
        readLifecycleStore = host.masterLifecycle::readLifecycleStore, change = ::change,
        start = { kind, phases, prepare -> start(kind, phases, prepare = prepare) },
        stopLifecyclePhases = SetupCoordinatorConstants.STOP_LIFECYCLE_PHASES,
        resumeLifecyclePhases = SetupCoordinatorConstants.RESUME_LIFECYCLE_PHASES,
    )

    private fun handleEmployeeAccountCreated(
        branchScope: com.ukkera.pos.security.BranchScope,
        actorId: DomainId,
        needsCashCustody: Boolean,
        tryImmediateActiveSession: Boolean,
    ) {
        if (needsCashCustody) {
            com.ukkera.pos.app.gateway.PendingCashCustodianQueue.enqueue(
                companyId = branchScope.companyId,
                branchId = branchScope.branchId,
                actorId = actorId,
            )
        }
        val callback = onEmployeeEnrolled
        if (callback != null) {
            scope.launch {
                try {
                    callback(actorId, needsCashCustody)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.coordinator", "employee_enrolled_callback_failed", error = failure)
                }
            }
        }
        if (tryImmediateActiveSession && needsCashCustody) {
            val activeSession = withSetupLock(gate) {
                if (retiring) null
                else ((host.native as? Target)?.localClient?.takeIf { it.isCurrent() }?.localBranchGateway()
                    as? com.ukkera.pos.app.gateway.LocalEndpointBranchGateway)?.activeCashConfigureSession()
            }
            if (activeSession != null && activeSession.isCurrent()) {
                scope.launch {
                    try {
                        com.ukkera.pos.app.gateway.reconcilePendingCashCustodians(activeSession, ensureDefaultDrawer = true)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn("setup.coordinator", "immediate_custodian_reconcile_failed", error = failure)
                    }
                }
            }
        }
    }

    /**
     * Enqueues cash custodian provisioning and, when an authorized Owner/Manager session is already
     * active on this Master, reconciles synchronously (bounded timeout) BEFORE approval returns so
     * the newly approved employee can open a cash shift immediately with zero race.
     *
     * Returns `true` when cash custody is not required or is already provisioned; `false` when
     * provisioning remains safely queued for automatic reconciliation on the next Owner/Manager sign-in.
     */
    private suspend fun handleEmployeeAccountCreatedSuspend(
        branchScope: com.ukkera.pos.security.BranchScope,
        actorId: DomainId,
        needsCashCustody: Boolean,
        tryImmediateActiveSession: Boolean,
    ): Boolean {
        if (needsCashCustody) {
            com.ukkera.pos.app.gateway.PendingCashCustodianQueue.enqueue(
                companyId = branchScope.companyId,
                branchId = branchScope.branchId,
                actorId = actorId,
            )
        }
        val callback = onEmployeeEnrolled
        if (callback != null) {
            scope.launch {
                try {
                    callback(actorId, needsCashCustody)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.coordinator", "employee_enrolled_callback_failed", error = failure)
                }
            }
        }
        if (!needsCashCustody) return true
        if (tryImmediateActiveSession) {
            val activeSession = withSetupLock(gate) {
                if (retiring) null
                else ((host.native as? Target)?.localClient?.takeIf { it.isCurrent() }?.localBranchGateway()
                    as? com.ukkera.pos.app.gateway.LocalEndpointBranchGateway)?.activeCashConfigureSession()
            }
            if (activeSession != null && activeSession.isCurrent()) {
                val reconcileJob = scope.launch {
                    try {
                        com.ukkera.pos.app.gateway.reconcilePendingCashCustodians(activeSession, ensureDefaultDrawer = true)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn("setup.coordinator", "immediate_custodian_reconcile_failed", error = failure)
                    }
                }
                val finished = kotlinx.coroutines.withTimeoutOrNull(IMMEDIATE_CUSTODIAN_RECONCILE_TIMEOUT_MILLIS) {
                    reconcileJob.join()
                    true
                }
                if (finished == null) {
                    PosDiag.warn("setup.coordinator", "immediate_custodian_reconcile_timeout_continuing_in_background")
                }
            }
        }
        return actorId !in com.ukkera.pos.app.gateway.PendingCashCustodianQueue.snapshot(
            branchScope.companyId,
            branchScope.branchId,
        )
    }

    /** Returns pending newly-enrolled/approved employee actor IDs queued for cash custodian provisioning. */
    public fun pendingCashCustodianActorIds(): Set<DomainId> {
        val branchScope = withSetupLock(gate) {
            (host.native as? Target)?.context?.materialAtOpen?.coordinates?.scope
        } ?: return emptySet()
        return com.ukkera.pos.app.gateway.PendingCashCustodianQueue.snapshot(branchScope.companyId, branchScope.branchId)
    }

    /** Reconciles pending newly-enrolled/approved employee cash custodians under an authorized [BranchUiSession]. */
    public suspend fun reconcilePendingCashCustodians(
        session: BranchUiSession,
        ensureDefaultDrawer: Boolean = true,
    ): Int = com.ukkera.pos.app.gateway.reconcilePendingCashCustodians(session, ensureDefaultDrawer)

    private fun operationalBackupMaster(): LocalSetupMaster? = withSetupLock(gate) {
        if (retiring) null else (host.native as? Target)?.master?.takeIf { it.mode.value == LocalMasterLifecycleMode.OPERATIONAL }
    }

    init {
        try {
            check(lastElapsed >= 0)
            execution.startWatching(::observeDrain)
        } catch (failure: Throwable) {
            execution.stopWatching(); scope.cancel(); throw failure
        }
    }

    // --- Provisioning & company/branch/first-account setup ---
    override fun chooseNewLocalCompany(): Unit = host.provisioning.chooseNewLocalCompany()
    override fun inspectOriginalCompany(): Unit = host.provisioning.inspectOriginalCompany()
    override fun inspectOriginalInstallation(): Unit = host.provisioning.inspectOriginalInstallation()
    override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput): Unit = host.provisioning.prepareNewLocalCompany(input)
    override fun resumeOriginalCompany(): Unit = host.provisioning.resumeOriginalCompany()
    override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray): Unit =
        host.provisioning.completeNewLocalCompany(reviewId, installerSecret, headSecret)
    override fun prepareOriginalBranch(branchName: String): Unit = host.provisioning.prepareOriginalBranch(branchName)
    override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray): Unit =
        host.provisioning.issueOriginalBranch(reviewId, installerSecret)
    override fun prepareOriginalNativeTarget(): Unit = host.provisioning.prepareOriginalNativeTarget()
    override fun openOriginalFirstAccount(): Unit = host.provisioning.openOriginalFirstAccount()
    override fun prepareFirstAccount(input: LocalSetupFirstAccountInput): Unit = host.provisioning.prepareFirstAccount(input)
    override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray): Unit =
        host.provisioning.installFirstAccount(reviewId, headSecret, employeePassword)
    override fun resumeOriginalInstallationAcknowledgement(): Unit = host.provisioning.resumeOriginalInstallationAcknowledgement()
    override fun refreshOriginalStatus(): Unit = host.provisioning.refreshOriginalStatus()

    // --- Quick Store & Custody ---
    override fun createStoreWithSingleOwner(input: LocalSetupQuickBranchInput, ownerPassword: CharArray): Unit =
        quickStoreCoordinator.createStoreWithSingleOwner(input, ownerPassword)
    override fun approveDeviceAdmissionWithCustody(reviewId: DomainId): Unit = quickStoreCoordinator.approveDeviceAdmissionWithCustody(reviewId)
    public fun approveDeviceAdmissionWithCustody(reviewId: DomainId, managerCredentials: LocalSetupManagerCredentials): Unit =
        quickStoreCoordinator.approveDeviceAdmissionWithCustody(reviewId, managerCredentials)
    override fun approveEmployeeEnrollmentWithCustody(reviewId: DomainId): Unit = quickStoreCoordinator.approveEmployeeEnrollmentWithCustody(reviewId)
    public fun approveEmployeeEnrollmentWithCustody(reviewId: DomainId, managerCredentials: LocalSetupManagerCredentials): Unit =
        quickStoreCoordinator.approveEmployeeEnrollmentWithCustody(reviewId, managerCredentials)
    override fun approveEmployeePolicyWithCustody(reviewId: DomainId): Unit = quickStoreCoordinator.approveEmployeePolicyWithCustody(reviewId)
    public fun approveEmployeePolicyWithCustody(reviewId: DomainId, managerCredentials: LocalSetupManagerCredentials): Unit =
        quickStoreCoordinator.approveEmployeePolicyWithCustody(reviewId, managerCredentials)

    // --- LAN Pairing Discovery & Courier ---
    override fun startLanPairingDiscovery(): Unit = lanPairingCoordinator.startLanPairingDiscovery()
    override fun stopLanPairingDiscovery(): Unit = lanPairingCoordinator.stopLanPairingDiscovery()
    override fun probeManualLanMaster(hostAddress: String, port: Int): Unit = lanPairingCoordinator.probeManualLanMaster(hostAddress, port)
    override fun selectDiscoveredLanMaster(beacon: LocalLanPairingBeaconV1): Unit = lanPairingCoordinator.selectDiscoveredLanMaster(beacon)
    override fun startLanPairingCourier(bindAddress: String): Unit = lanPairingCoordinator.startLanPairingCourier(bindAddress)
    override fun stopLanPairingCourier(): Unit = lanPairingCoordinator.stopLanPairingCourier()
    override fun acceptLanPairingInvite(rawCode: String): Unit = lanPairingCoordinator.acceptLanPairingInvite(rawCode)

    // --- Employee Self-Registration ---
    override fun submitClientEmployeeRegistration(
        displayName: String, login: String, password: CharArray,
        requestedRole: LocalEmployeeRolePreset, requestedActions: Set<SecurityAction>, sourceDeviceName: String,
    ): Unit = selfRegistrationCoordinator.submitClientEmployeeRegistration(displayName, login, password, requestedRole, requestedActions, sourceDeviceName)
    override fun refreshPendingEmployeeRegistrations(): Unit = selfRegistrationCoordinator.refreshPendingEmployeeRegistrations()
    override fun clearClientEmployeeRegistration(): Unit = selfRegistrationCoordinator.clearClientEmployeeRegistration()
    override fun rejectPendingEmployeeRegistration(requestId: DomainId): Unit = selfRegistrationCoordinator.rejectPendingEmployeeRegistration(requestId)
    override fun approvePendingEmployeeRegistration(requestId: DomainId, approvedActions: Set<SecurityAction>): Unit =
        selfRegistrationCoordinator.approvePendingEmployeeRegistration(requestId, approvedActions)
    public fun approvePendingEmployeeRegistration(
        requestId: DomainId,
        approvedActions: Set<SecurityAction>,
        managerCredentials: LocalSetupManagerCredentials,
    ): Unit = selfRegistrationCoordinator.approvePendingEmployeeRegistration(requestId, approvedActions, managerCredentials)

    // --- Master Lifecycle & Cohost Client ---
    override fun authenticateAndStopLocalMaster(login: String, password: CharArray): Unit = host.masterLifecycle.authenticateAndStopLocalMaster(login, password)
    override fun authenticateAndResumeLocalMaster(login: String, password: CharArray): Unit = host.masterLifecycle.authenticateAndResumeLocalMaster(login, password)
    override fun enrollOriginalLocalClient(): Unit = host.masterLifecycle.enrollOriginalLocalClient()
    override fun continueOriginalLocalClientEnrollment(): Unit = host.masterLifecycle.continueOriginalLocalClientEnrollment()
    override fun reconnectOriginalLocalClient(): Unit = host.masterLifecycle.reconnectOriginalLocalClient()
    override fun recoverOriginalLocalClientWrites(): Unit = host.masterLifecycle.recoverOriginalLocalClientWrites()
    /** App reopening is a trigger, never permission to install, promote, unlock or sign in. */
    public fun reopenRetainedMaster(): Unit = host.masterLifecycle.reopenRetainedMaster()
    /** The desktop UI may reopen its Client only; it never starts a Master service. */
    public fun reopenRetainedLanClient(): Unit = host.masterLifecycle.reopenRetainedLanClient()
    override fun reopenOperationalMasterForLanHost(): Unit = host.masterLifecycle.reopenOperationalMasterForLanHost()

    // --- Backups & Storage Maintenance ---
    override fun refreshMasterBackups(): Unit = backupAndMaintenanceCoordinator.refreshMasterBackups()
    override fun createMasterBackup(): Unit = backupAndMaintenanceCoordinator.createMasterBackup()
    override fun verifyMasterBackup(backupId: DomainId): Unit = backupAndMaintenanceCoordinator.verifyMasterBackup(backupId)
    override fun restoreMasterBackup(backupId: DomainId): Unit = backupAndMaintenanceCoordinator.restoreMasterBackup(backupId)
    public suspend fun runScheduledMasterBackup(): MasterBackupOutcome? = backupAndMaintenanceCoordinator.runScheduledMasterBackup()
    override fun refreshStorageMaintenance(): Unit = backupAndMaintenanceCoordinator.refreshStorageMaintenance()
    override fun runStorageCompactionNow(): Unit = backupAndMaintenanceCoordinator.runStorageCompactionNow()
    override fun pruneClientArchiveNow(): Unit = backupAndMaintenanceCoordinator.pruneClientArchiveNow()
    public suspend fun runScheduledStorageMaintenance(): LocalStorageMaintenanceRunReportV1? =
        backupAndMaintenanceCoordinator.runScheduledStorageMaintenance()

    // --- LAN Attachment & Recovery ---
    override fun startLanHost(input: LocalSetupLanInput): Unit = host.lanAttachmentCoordinator.startLanHost(input)
    override fun refreshLanNetworks(): Unit = host.lanAttachmentCoordinator.refreshLanNetworks()
    override fun startLanDiscovery(input: LocalSetupLanInput): Unit = host.lanAttachmentCoordinator.startLanDiscovery(input)
    override fun connectLanClient(input: LocalSetupLanInput, endpoint: LocalSetupLanEndpoint): Unit = host.lanAttachmentCoordinator.connectLanClient(input, endpoint)
    override fun connectDiscoveredLanClient(candidateId: DomainId): Unit = host.lanAttachmentCoordinator.connectDiscoveredLanClient(candidateId)
    override fun refreshLanAttachment(): Unit = host.lanAttachmentCoordinator.refreshLanAttachment()
    override fun recoverLanClient(): Unit = host.lanAttachmentCoordinator.recoverLanClient()
    override fun recoverLanClientWithEndpoint(endpoint: LocalSetupLanEndpoint): Unit =
        host.lanAttachmentCoordinator.recoverLanClientWithEndpoint(endpoint)
    override fun probeLanClientLiveness(): Unit = host.lanAttachmentCoordinator.probeLanClientLiveness()
    override fun recoverLanClientWithNetwork(input: LocalSetupLanInput): Unit = host.lanAttachmentCoordinator.recoverLanClientWithNetwork(input)
    override fun closeLanAttachment(): Unit = host.lanAttachmentCoordinator.closeLanAttachment()

    // --- Employee Enrollment ---
    override fun openEmployeeEnrollment(): Unit = host.employeeEnrollment.openEmployeeEnrollment()
    override fun closeEmployeeEnrollment(): Unit = host.employeeEnrollment.closeEmployeeEnrollment()
    override fun beginEmployeeEnrollment(): Unit = host.employeeEnrollment.beginEmployeeEnrollment()
    override fun inspectEmployeeEnrollment(originalRequestId: DomainId): Unit = host.employeeEnrollment.inspectEmployeeEnrollment(originalRequestId)
    override fun prepareEmployeeEnrollment(account: LocalAccountProvisioning): Unit = host.employeeEnrollment.prepareEmployeeEnrollment(account)
    override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray): Unit = host.employeeEnrollment.approveEmployeeEnrollment(reviewId, headSecret)
    override fun enrollApprovedEmployee(reviewId: DomainId, employeePassword: CharArray): Unit = host.employeeEnrollment.enrollApprovedEmployee(reviewId, employeePassword)
    override fun enrollEmployeeIntentJournal(reviewId: DomainId): Unit = host.employeeEnrollment.enrollEmployeeIntentJournal(reviewId)
    override fun reopenEmployeeIntentJournal(reviewId: DomainId): Unit = host.employeeEnrollment.reopenEmployeeIntentJournal(reviewId)
    override fun recoverEmployeeIntentJournalWrites(reviewId: DomainId): Unit = host.employeeEnrollment.recoverEmployeeIntentJournalWrites(reviewId)
    override fun finishEmployeeEnrollment(reviewId: DomainId): Unit = host.employeeEnrollment.finishEmployeeEnrollment(reviewId)

    // --- Employee Policies ---
    override fun openEmployeePolicies(): Unit = host.employeePolicy.openEmployeePolicies()
    override fun openEmployeePolicies(target: LocalSetupEmployeePolicyTarget): Unit = host.employeePolicy.openEmployeePolicies(target)
    override fun closeEmployeePolicies(): Unit = host.employeePolicy.closeEmployeePolicies()
    override fun beginEmployeePolicy(): Unit = host.employeePolicy.beginEmployeePolicy()
    override fun inspectEmployeePolicy(originalRequestId: DomainId): Unit = host.employeePolicy.inspectEmployeePolicy(originalRequestId)
    override fun prepareEmployeePolicy(reviewId: DomainId, nextPolicy: ActivatedLocalPolicy): Unit = host.employeePolicy.prepareEmployeePolicy(reviewId, nextPolicy)
    override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray): Unit = host.employeePolicy.approveEmployeePolicy(reviewId, headSecret)
    override fun activateApprovedEmployeePolicy(reviewId: DomainId): Unit = host.employeePolicy.activateApprovedEmployeePolicy(reviewId)
    override fun lookupEmployeePolicy(reviewId: DomainId): Unit = host.employeePolicy.lookupEmployeePolicy(reviewId)
    override fun finishEmployeePolicy(reviewId: DomainId): Unit = host.employeePolicy.finishEmployeePolicy(reviewId)

    // --- Retained Client Readmission ---
    override fun openRetainedClientReadmission(): Unit = host.retainedReadmission.openRetainedClientReadmission()
    override fun importRetainedReadmissionDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind): Unit =
        host.retainedReadmission.importRetainedReadmissionDocument(reviewId, kind)
    override fun respondRetainedReadmission(reviewId: DomainId): Unit = host.retainedReadmission.respondRetainedReadmission(reviewId)
    override fun verifyRetainedReadmission(reviewId: DomainId): Unit = host.retainedReadmission.verifyRetainedReadmission(reviewId)
    override fun recoverRetainedReadmission(reviewId: DomainId): Unit = host.retainedReadmission.recoverRetainedReadmission(reviewId)
    override fun exportRetainedReadmissionPossession(reviewId: DomainId): Unit = host.retainedReadmission.exportRetainedReadmissionPossession(reviewId)
    override fun finishRetainedReadmission(reviewId: DomainId): Unit = host.retainedReadmission.finishRetainedReadmission(reviewId)

    // --- Fresh Device Pairing (Target & Master) ---
    override fun chooseFreshDeviceTarget(): Unit = host.freshDeviceTarget.chooseFreshDeviceTarget()
    override fun reviewFreshDeviceTarget(input: LocalSetupFreshDeviceTargetInput): Unit = host.freshDeviceTarget.reviewFreshDeviceTarget(input)
    override fun prepareFreshDeviceTarget(reviewId: DomainId): Unit = host.freshDeviceTarget.prepareFreshDeviceTarget(reviewId)
    override fun inspectOriginalFreshDeviceTarget(): Unit = host.freshDeviceTarget.inspectOriginalFreshDeviceTarget()
    override fun acquireFreshDeviceSdkIdentity(reviewId: DomainId): Unit = host.freshDeviceTarget.acquireFreshDeviceSdkIdentity(reviewId)
    override fun verifyApprovedPairingMaster(reviewId: DomainId): Unit = host.freshDeviceTarget.verifyApprovedPairingMaster(reviewId)
    override fun recoverApprovedPairingMaster(reviewId: DomainId): Unit = host.freshDeviceTarget.recoverApprovedPairingMaster(reviewId)
    override fun respondFreshDeviceChallenge(reviewId: DomainId): Unit = host.freshDeviceTarget.respondFreshDeviceChallenge(reviewId)
    override fun continueUnsignedDevicePairing(reviewId: DomainId): Unit = host.freshDeviceTarget.continueUnsignedDevicePairing(reviewId)
    override fun resetUnlinkedFreshDeviceTarget(): Unit = host.freshDeviceTarget.resetUnlinkedFreshDeviceTarget()
    override fun resetLocalDeviceRole(allowActiveReset: Boolean, openClientAfter: Boolean): Unit =
        host.freshDeviceTarget.resetLocalDeviceRole(allowActiveReset, openClientAfter)
    override fun refreshExistingLocalRoleState(): Unit = host.freshDeviceTarget.refreshExistingLocalRoleState()
    override fun openFreshDevicePairing(): Unit = host.freshDevicePairing.openFreshDevicePairing()
    override fun beginDeviceReadmission(deviceId: DomainId, mode: LocalDeviceReadmissionModeV1): Unit = host.freshDevicePairing.beginDeviceReadmission(deviceId, mode)
    override fun beginFreshDevicePairing(): Unit = host.freshDevicePairing.beginFreshDevicePairing()
    override fun inspectFreshDevicePairing(originalRequestId: DomainId): Unit = host.freshDevicePairing.inspectFreshDevicePairing(originalRequestId)
    override fun prepareFreshDeviceChallenge(reviewId: DomainId): Unit = host.freshDevicePairing.prepareFreshDeviceChallenge(reviewId)
    override fun importFreshDeviceIdentity(reviewId: DomainId): Unit = host.freshDevicePairing.importFreshDeviceIdentity(reviewId)
    override fun importFreshDeviceChallenge(reviewId: DomainId): Unit = host.freshDevicePairing.importFreshDeviceChallenge(reviewId)
    override fun importFreshDevicePossession(reviewId: DomainId): Unit = host.freshDevicePairing.importFreshDevicePossession(reviewId)
    override fun importApprovedPairingMaster(reviewId: DomainId): Unit = host.freshDevicePairing.importApprovedPairingMaster(reviewId)
    override fun importUnsignedDevicePairingRetirement(reviewId: DomainId): Unit = host.freshDevicePairing.importUnsignedDevicePairingRetirement(reviewId)
    override fun proveFreshDeviceTarget(reviewId: DomainId): Unit = host.freshDevicePairing.proveFreshDeviceTarget(reviewId)
    override fun reviewUnsignedDevicePairingRetirement(reviewId: DomainId): Unit = host.freshDevicePairing.reviewUnsignedDevicePairingRetirement(reviewId)
    override fun retireUnsignedDevicePairing(reviewId: DomainId): Unit = host.freshDevicePairing.retireUnsignedDevicePairing(reviewId)
    override fun recoverFreshDevicePairing(reviewId: DomainId): Unit = host.freshDevicePairing.recoverFreshDevicePairing(reviewId)
    override fun exportFreshDeviceDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind): Unit = host.freshDevicePairing.exportFreshDeviceDocument(reviewId, kind)
    override fun handoffFreshDeviceAdmission(reviewId: DomainId): Unit = host.freshDevicePairing.handoffFreshDeviceAdmission(reviewId)
    override fun closeFreshDevicePairing(): Unit = host.freshDevicePairing.closeFreshDevicePairing()

    // --- LAN Pairing Document Transfers ---
    override fun receiveFreshDeviceIdentityFromLan(reviewId: DomainId): Unit = host.lanPairingTransfer.receiveFreshDeviceIdentityFromLan(reviewId)
    override fun publishFreshDeviceChallengeToLan(reviewId: DomainId): Unit = host.lanPairingTransfer.publishFreshDeviceChallengeToLan(reviewId)
    override fun receiveFreshDevicePossessionFromLan(reviewId: DomainId): Unit = host.lanPairingTransfer.receiveFreshDevicePossessionFromLan(reviewId)
    override fun publishApprovedPairingMasterToLan(reviewId: DomainId): Unit = host.lanPairingTransfer.publishApprovedPairingMasterToLan(reviewId)
    override fun sendFreshDeviceIdentityOverLan(reviewId: DomainId): Unit = host.lanPairingTransfer.sendFreshDeviceIdentityOverLan(reviewId)
    override fun fetchFreshDeviceChallengeFromLan(reviewId: DomainId): Unit = host.lanPairingTransfer.fetchFreshDeviceChallengeFromLan(reviewId)
    override fun sendFreshDevicePossessionOverLan(reviewId: DomainId): Unit = host.lanPairingTransfer.sendFreshDevicePossessionOverLan(reviewId)
    override fun fetchApprovedPairingMasterFromLan(reviewId: DomainId): Unit = host.lanPairingTransfer.fetchApprovedPairingMasterFromLan(reviewId)

    // --- Device Admissions ---
    override fun openDeviceAdmissions(): Unit = host.deviceAdmission.openDeviceAdmissions()
    override fun inspectDeviceAdmission(originalActionId: DomainId): Unit = host.deviceAdmission.inspectDeviceAdmission(originalActionId)
    override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray): Unit = host.deviceAdmission.approveDeviceAdmission(reviewId, headSecret)
    override fun admitApprovedDevice(reviewId: DomainId): Unit = host.deviceAdmission.admitApprovedDevice(reviewId)
    override fun lookupDeviceAdmission(reviewId: DomainId): Unit = host.deviceAdmission.lookupDeviceAdmission(reviewId)
    override fun closeDeviceAdmissions(): Unit = host.deviceAdmission.closeDeviceAdmissions()

    // --- Operating Mode & Owner Onboarding ---
    override fun setBranchOperatingMode(mode: LocalBranchOperatingMode) {
        val admitted = withSetupLock(gate) {
            if (retiring || host.view.phase == LocalSetupPhase.CLOSED) {
                false
            } else {
                if (mode == LocalBranchOperatingMode.SOLO) {
                    lanPairingCoordinator.stopLanPairingCourierLocked()
                }
                true
            }
        }
        if (!admitted) return
        scope.launch {
            applyBranchOperatingModeAndOnboarding(newMode = mode, markOnboardingCompleted = false)
        }
    }

    override fun completeOwnerOnboarding(mode: LocalBranchOperatingMode?) {
        val admitted = withSetupLock(gate) {
            if (retiring || host.view.phase == LocalSetupPhase.CLOSED) {
                false
            } else {
                if (mode == LocalBranchOperatingMode.SOLO) {
                    lanPairingCoordinator.stopLanPairingCourierLocked()
                }
                true
            }
        }
        if (!admitted) return
        scope.launch {
            applyBranchOperatingModeAndOnboarding(newMode = mode, markOnboardingCompleted = true)
        }
    }

    private suspend fun applyBranchOperatingModeAndOnboarding(
        newMode: LocalBranchOperatingMode?,
        markOnboardingCompleted: Boolean,
    ) {
        try {
            quickStoreCoordinator.ensureQuickProfileCacheLoadedUnlocked()
            val previousMode = withSetupLock(gate) { quickStoreCoordinator.operatingModeCachedLocked() }
            val updated = quickStoreCoordinator.updateProfileDirect { current ->
                current.copy(
                    operatingMode = newMode ?: current.operatingMode,
                    ownerOnboardingCompleted = if (markOnboardingCompleted) true else current.ownerOnboardingCompleted,
                )
            }
            val effectiveMode = updated?.operatingMode ?: newMode ?: previousMode
            withSetupLock(gate) {
                if (retiring) return@withSetupLock
                if (updated == null) {
                    quickStoreCoordinator.updateFallbackStateLocked(
                        operatingMode = newMode,
                        ownerOnboardingCompleted = if (markOnboardingCompleted) true else null,
                    )
                }
                if (effectiveMode == LocalBranchOperatingMode.SOLO) {
                    lanPairingCoordinator.stopLanPairingCourierLocked()
                }
                publishLocked()
            }
            PosDiag.info(
                component = "setup.coordinator",
                event = "branch_operating_mode_updated",
                fields = mapOf(
                    "previousMode" to previousMode.name,
                    "mode" to effectiveMode.name,
                    "onboardingCompleted" to (updated?.ownerOnboardingCompleted ?: markOnboardingCompleted).toString(),
                    "persistedToCustody" to (updated != null).toString(),
                ),
            )
            if (effectiveMode == LocalBranchOperatingMode.SOLO) {
                host.lanAttachmentCoordinator.closeLanHostForSoloMode()
            } else if (newMode == LocalBranchOperatingMode.TEAM) {
                host.lanAttachmentCoordinator.startLanHostForTeamModeIfOperational()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn("setup.coordinator", "branch_operating_mode_update_failed", error = failure)
        }
    }

    // --- Core Presentation, Admission, Retirement, Drain & Publication ---
    override fun lockPresentation(): Unit = withSetupLock(gate) {
        lanPairingCoordinator.stopLanPairingCourierLocked()
        host.view = host.view.copy(locked = true)
        publishLocked()
    }

    override fun resumePresentation(): Unit = withSetupLock(gate) {
        if (retiring || active != null || host.view.phase == LocalSetupPhase.CLOSED) return@withSetupLock
        if (host.view.phase == LocalSetupPhase.EMPLOYEE_POLICY) {
            val target = host.native as? Target ?: return@withSetupLock
            if (!host.employeePolicy.policyOwnerCurrent(target, target.localClient)) return@withSetupLock
        }
        if (host.view.phase == LocalSetupPhase.DEVICE_ADMISSION) {
            val target = host.native as? Target ?: return@withSetupLock
            if (!host.deviceAdmission.deviceAdmissionOwnerCurrent(target, target.localClient)) return@withSetupLock
        }
        if (host.view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING && host.view.freshDevicePairing?.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER) {
            val target = host.native as? Target ?: return@withSetupLock
            val client = target.localClient ?: return@withSetupLock
            val original = target.freshPairingOriginal ?: return@withSetupLock
            if (!host.freshDevicePairing.freshMasterCurrent(target, client, original)) return@withSetupLock
        }
        // Native actions remain the originals. New presentation discriminators invalidate old
        // detached callbacks; native checks still own boot/deadline, credentials and continuity.
        host.view = host.view.copy(
            locked = false,
            companyReview = host.view.companyReview?.copy(reviewId = DomainId.random()),
            branchReview = host.view.branchReview?.copy(reviewId = DomainId.random()),
            definitionReview = host.view.definitionReview?.let { LocalSetupDefinitionReview(DomainId.random(), it.snapshot, it.headLogin) },
            employeeEnrollment = host.view.employeeEnrollment?.copy(reviewId = DomainId.random()),
            employeePolicy = host.view.employeePolicy?.copy(reviewId = DomainId.random()),
            deviceAdmission = host.view.deviceAdmission?.copy(reviewId = DomainId.random()),
            freshDevicePairing = host.view.freshDevicePairing?.copy(reviewId = DomainId.random()),
            retainedReadmission = host.view.retainedReadmission?.copy(reviewId = DomainId.random()),
        )
        publishLocked()
    }

    /**
     * Immediate unpublication/denial, then independent drain and actual native close. Cancelling
     * an Activity or a waiter cannot cancel this job. Failure retains this owner and native
     * references; the service must keep its process slot and must not publish a replacement.
     */
    public fun requestRetirement(intentional: Boolean = false): Deferred<Unit> {
        withSetupLock(gate) {
            retirement?.let { return it }
            if (intentional) return CompletableDeferred<Unit>().also { it.completeExceptionally(IllegalStateException("Authenticated lifecycle STOP is required")) }
        }
        return beginRetirement()
    }

    private fun beginRetirement(authenticatedStop: LocalMasterLifecycleIntent? = null): Deferred<Unit> {
        val result: CompletableDeferred<Unit>; val admitted: Work?; val captured: OwnedNative?
        withSetupLock(gate) {
            if (authenticatedStop != null) {
                val target = host.native as? Target
                if (target == null || authenticatedStop.request.action != LocalMasterLifecycleAction.STOP ||
                    !authenticatedStop.matches(target.context.materialAtOpen.coordinates, authenticatedStop.request)) {
                    return CompletableDeferred<Unit>().also { it.completeExceptionally(IllegalStateException("Lifecycle STOP original binding differs")) }
                }
                try { launchRecord.retainStop() } catch (_: Exception) {
                    problemLocked(LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE)
                    return CompletableDeferred<Unit>().also { it.completeExceptionally(IllegalStateException("Local stop request was not saved")) }
                }
            }
            retirement?.let { return it }
            result = CompletableDeferred(); retirement = result; retiring = true
            lanPairingCoordinator.stopLanPairingCourierLocked()
            selfRegistrationCoordinator.clearOnRetirementLocked()
            retiringAt = try { elapsed() } catch (_: Exception) { null }
            admitted = active; captured = host.native
            host.lanAttachment?.let {
                if (it is LanClient) try { host.lanAttachmentCoordinator.withdrawLanAuthenticationLocked(it) }
                catch (_: Throwable) { host.view = host.view.copy(problem = LocalSetupProblem.CLOSE_UNCONFIRMED) }
                if (it.status != LocalSetupLanStatus.CLOSED && it.status != LocalSetupLanStatus.UNKNOWN) it.status = LocalSetupLanStatus.CLOSING
                it.endpoint = null
            }
            retirementWatchMillis = admitted?.watchMillis ?: if (
                host.view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING || captured is FreshDeviceTarget
            ) SetupCoordinatorConstants.FRESH_PAIRING_OPERATION_MILLIS else SetupCoordinatorConstants.OPERATION_MILLIS
            host.view = host.view.copy(phase = LocalSetupPhase.CLOSING, work = LocalSetupWork.CLOSING_NATIVE_OWNER, locked = true)
            publishLocked() // No private projection remains before denial/close begins.
        }
        val unpublished = try { beforeRetirement(this, result); true } catch (_: Throwable) {
            withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) }
            result.completeExceptionally(IllegalStateException("Setup service unpublication remains unconfirmed")); false
        }
        try { captured?.denyTokenOnce() } catch (_: Throwable) { withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) } }
        try { captured?.denyOwnedHandlesOnce() } catch (_: Throwable) { withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) } }
        if (!unpublished) return result
        scope.launch {
            try {
                admitted?.finished?.await()
                withSetupLock(gate) { host.lanAttachment }?.let { host.lanAttachmentCoordinator.closeLanOwned(it) }
                val actual = withSetupLock(gate) { host.native }
                if (actual != null) host.ownership.closeNativeOwner(actual)
                withSetupLock(gate) {
                    check(!host.acquisitionCloseUnobserved && host.native == null &&
                        (host.lanAttachment == null || host.lanAttachment?.status == LocalSetupLanStatus.CLOSED))
                    host.foundingAction = null; host.branchAction = null; host.retainedPreparation = null; host.freshTargetOriginal = null
                    host.view = LocalSetupView(phase = LocalSetupPhase.CLOSED, locked = true)
                    publishLocked()
                }
                result.complete(Unit); execution.stopWatching(); scope.cancel()
            } catch (failure: Throwable) {
                if (failure is CancellationException && !currentCoroutineContext().isActive) {
                    result.completeExceptionally(failure)
                    throw failure
                }
                withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) }
                result.completeExceptionally(IllegalStateException("Setup native close remains unconfirmed"))
            }
        }
        return result
    }

    private fun start(
        kind: LocalSetupWork, phases: Set<LocalSetupPhase>,
        allowLocked: Boolean = false, allowRetainedClientReadmission: Boolean = false,
        prepare: () -> SetupOperation,
    ) {
        val work: Work; val operation: SetupOperation
        withSetupLock(gate) {
            if (!canAdmit(allowLocked)) return
            if ((host.native as? FreshDeviceTarget)?.lanTransferEntered == true && kind !in SetupCoordinatorConstants.LAN_WORK &&
                !allowRetainedClientReadmission) { problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return }
            if (host.view.phase !in phases) { problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return }
            val now = try { elapsed() } catch (_: Exception) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN); return }
            val watchMillis = if (kind in SetupCoordinatorConstants.FRESH_PAIRING_WORK ||
                (host.view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING && kind !in SetupCoordinatorConstants.LAN_WORK)
            ) {
                SetupCoordinatorConstants.FRESH_PAIRING_OPERATION_MILLIS
            } else SetupCoordinatorConstants.OPERATION_MILLIS
            if (now > Long.MAX_VALUE - watchMillis) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN); return }
            work = Work(kind, now + watchMillis, watchMillis); active = work
            operation = try { prepare() }
            catch (failure: SetupOriginalRequired) {
                active = null
                PosDiag.warn("setup.coordinator", "work_prepare_original_required",
                    fields = mapOf("work" to kind.name, "phase" to host.view.phase.name), error = failure)
                problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return
            }
            catch (failure: Exception) {
                active = null
                PosDiag.warn("setup.coordinator", "work_prepare_invalid_input",
                    fields = mapOf("work" to kind.name, "phase" to host.view.phase.name), error = failure)
                problemLocked(LocalSetupProblem.INVALID_INPUT); return
            }
            catch (failure: Throwable) {
                active = null
                PosDiag.warn("setup.coordinator", "work_prepare_uncertain",
                    fields = mapOf("work" to kind.name, "phase" to host.view.phase.name), error = failure)
                problemLocked(LocalSetupProblem.STATE_UNCERTAIN); return
            }
            host.view = host.view.copy(work = kind, problem = null, nativeProblem = null); publishLocked()
        }
        scope.launch {
            val startedAt = elapsedOrNull()
            try { if (continueWork()) operation.execute() }
            catch (failure: SetupOriginalRequired) {
                PosDiag.warn("setup.coordinator", "work_execute_original_required",
                    latencyMs = startedAt?.let { s -> elapsedOrNull()?.let { e -> (e - s).coerceAtLeast(0L) } },
                    fields = mapOf("work" to kind.name, "phase" to host.view.phase.name), error = failure)
                fail(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
            }
            catch (failure: Throwable) {
                if (failure is CancellationException && !currentCoroutineContext().isActive) {
                    throw failure
                }
                PosDiag.warn("setup.coordinator", "work_execute_failed",
                    latencyMs = startedAt?.let { s -> elapsedOrNull()?.let { e -> (e - s).coerceAtLeast(0L) } },
                    fields = mapOf("work" to kind.name, "phase" to host.view.phase.name), error = failure)
                if (withSetupLock(gate) { host.acquisitionCloseUnobserved }) acquisitionFailure(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                else fail(LocalSetupProblem.STATE_UNCERTAIN)
            } finally {
                try { operation.clear() } finally {
                    withSetupLock(gate) { if (active === work) active = null; if (!retiring) host.view = host.view.copy(work = null); publishLocked() }
                    work.finished.complete(Unit)
                }
            }
        }
    }

    private fun canAdmit(allowLocked: Boolean = false): Boolean {
        if (retiring || host.view.phase == LocalSetupPhase.CLOSED) return false
        if (host.view.locked && !allowLocked) return false
        if (active != null) { problemLocked(LocalSetupProblem.BUSY); return false }
        if (host.acquisitionCloseUnobserved) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED); return false }
        return true
    }

    private fun continueWork(): Boolean = withSetupLock(gate) { !retiring }
    private fun change(update: (LocalSetupView) -> LocalSetupView) = withSetupLock(gate) { if (!retiring) host.view = update(host.view); publishLocked() }

    private fun fail(problem: LocalSetupProblem) = change {
        when (it.phase) {
            LocalSetupPhase.EMPLOYEE_ENROLLMENT -> it.copy(problem = problem, employeeEnrollment = it.employeeEnrollment?.let { orig ->
                orig.copy(stage = when (orig.stage) {
                    LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED -> LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED
                    LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED -> LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED
                    LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED -> LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED
                    else -> LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED
                })
            })
            LocalSetupPhase.EMPLOYEE_POLICY -> it.copy(problem = problem, employeePolicy = it.employeePolicy?.let { orig ->
                orig.copy(reviewId = DomainId.random(), stage = when (orig.stage) {
                    LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED -> LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED
                    LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED -> LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED
                    LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED -> LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED
                    else -> LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED
                }, outcome = null, eventId = null)
            })
            LocalSetupPhase.DEVICE_ADMISSION -> {
                val orig = (host.native as? Target)?.deviceAdmissionOriginal
                it.copy(problem = problem,
                    deviceAdmissions = orig?.let { sel -> host.deviceAdmission.deviceAdmissionList(it.deviceAdmissions, sel) } ?: it.deviceAdmissions,
                    deviceAdmission = orig?.projection(host.deviceAdmission.deviceAdmissionUnresolvedStage(orig), LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN)
                        ?: it.deviceAdmission?.copy(reviewId = DomainId.random(), stage = LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE,
                            outcome = LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN, eventId = null))
            }
            LocalSetupPhase.FRESH_DEVICE_PAIRING -> {
                val target = host.native as? Target; val orig = target?.freshPairingOriginal
                orig?.nativeConfirmed = false; orig?.let { sel -> target?.confirmedFreshPairingRequests?.remove(sel.requestId) }
                it.copy(problem = problem, freshDevicePairing = if (orig != null)
                    orig.projection(host.freshDevicePairing.freshMasterUnresolvedStage(orig)).copy(
                        masterOriginals = it.freshDevicePairing?.masterOriginals.orEmpty(), blockedRequestId = orig.requestId)
                    else host.freshTargetOriginal?.let { sel -> sel.projection(when {
                        sel.continuationAttempted || sel.responseCycle > 0 && !sel.continuationConfirmed -> LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED
                        sel.responseEntered -> LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED
                        sel.sdkEntered -> LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED
                        sel.preparationEntered -> LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED
                        else -> host.freshDeviceTarget.freshTargetStage(sel)
                    }) } ?: it.freshDevicePairing?.copy(reviewId = DomainId.random(), stage = LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE, nativePhase = null))
            }
            else -> it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, companyReview = null, definitionReview = null,
                firstAccountHeadLogin = null, problem = problem, nativeProblem = null)
        }
    }

    private fun acquisitionFailure(reason: SelfOwnedInstallationFailureV1) = change {
        it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, companyReview = null,
            problem = LocalSetupProblem.CLOSE_UNCONFIRMED, nativeProblem = reason.toSetupProblem())
    }
    private fun nativeFailure(reason: SelfOwnedInstallationFailureV1) { fail(reason.toSetupProblem()) }
    private fun authorityFailure(result: LocalCompanyAuthorityResult.Unavailable) {
        val problem = authorityProblem(result)
        change { it.copy(phase = if (problem == LocalSetupProblem.ORIGINAL_KEY_PREPARATION_REQUIRED)
            LocalSetupPhase.ORIGINAL_COMPANY_PENDING else LocalSetupPhase.ORIGINAL_UNRESOLVED, companyReview = null, problem = problem) }
    }
    private fun problemLocked(problem: LocalSetupProblem) { host.view = host.view.copy(problem = problem); publishLocked() }

    private fun lanCourierViewLocked(): LocalLanPairingCourierView {
        val freshTarget = host.native as? FreshDeviceTarget; val masterTarget = host.native as? Target
        val pairingDeviceId = freshTarget?.original?.identity?.target?.admission?.deviceId
            ?: masterTarget?.freshPairingOriginal?.identity?.target?.admission?.deviceId
            ?: masterTarget?.deviceAdmissionOriginal?.deviceId
        val challengeDigest = freshTarget?.original?.challenge?.challengeDigest?.value
            ?: masterTarget?.freshPairingOriginal?.action?.challenge?.challengeDigest?.value
            ?: masterTarget?.deviceAdmissionOriginal?.action?.challenge?.challengeDigest?.value
        val incomingName = freshTarget?.original?.input?.deviceName ?: pairingDeviceId?.value?.takeLast(8)?.let { "Device $it" }
        return lanPairingCoordinator.lanCourierViewLocked(pairingDeviceId, challengeDigest, incomingName)
    }

    private fun publishLocked() {
        val quickProfile = quickStoreCoordinator.readQuickProfileCachedLocked()
        val remoteBranchInfo = selfRegistrationCoordinator.clientRemoteBranchInfoLocked()
        val resolvedBranchCurrency = (quickProfile?.currencyCode ?: remoteBranchInfo?.currencyCode)
            ?.let { code -> Currency.entries.firstOrNull { it.name == code } }
            ?: host.view.branchCurrency
        val branchInfo = quickProfile?.let {
            LocalBranchRegistrationInfoV1(it.branchName, host.view.company?.companyName ?: it.branchName, it.businessType, it.currencyCode)
        } ?: host.view.native?.let {
            LocalBranchRegistrationInfoV1(it.branchName, host.view.company?.companyName ?: it.branchName)
        } ?: remoteBranchInfo
        host.view = host.view.copy(
            lan = host.lanAttachmentCoordinator.lanViewLocked(),
            freshDevicePairing = host.view.freshDevicePairing?.copy(lanCourier = lanCourierViewLocked()),
            quickOwnerCustodyAvailable = quickStoreCoordinator.hasHeadCustodyCachedLocked(),
            branchBusinessType = quickProfile?.businessType,
            branchCurrency = resolvedBranchCurrency,
            lanPairingDiscoveryActive = lanPairingCoordinator.isDiscoveryActiveLocked(),
            discoveredLanMasters = lanPairingCoordinator.discoveredBeaconsLocked(),
            manualProbeStatus = lanPairingCoordinator.manualProbeStatusLocked(),
            pendingEmployeeRegistrations = if (retiring || host.view.locked) emptyList() else selfRegistrationCoordinator.pendingViewsLocked(),
            clientRegistrationBranchInfo = if (retiring || host.view.locked) null else branchInfo,
            clientRegistrationStatus = if (retiring || host.view.locked) null else selfRegistrationCoordinator.clientStatusLocked(),
            clientRegistrationError = if (retiring || host.view.locked) null else selfRegistrationCoordinator.clientErrorLocked(),
            existingLocalRoleState = if (retiring || host.view.locked) LocalSetupExistingRoleState.NONE else host.existingLocalRoleState,
            branchOperatingMode = quickStoreCoordinator.operatingModeCachedLocked(),
            ownerOnboardingCompleted = quickStoreCoordinator.ownerOnboardingCompletedCachedLocked(),
        )
        published.value = if (host.view.locked) host.view.copy(
            companyReview = null, company = null, branchReview = null, native = null, receipt = null,
            firstAccountHeadLogin = null, definitionReview = null, employeeEnrollment = null, employeeEnrollments = null,
            employeePolicy = null, employeePolicies = null, deviceAdmission = null, deviceAdmissions = null,
            freshDevicePairing = null, retainedReadmission = null, masterBackups = null, storageMaintenance = null,
            discoveredLanMasters = emptyList(), pendingEmployeeRegistrations = emptyList(), manualProbeStatus = null,
            clientRegistrationBranchInfo = null, clientRegistrationStatus = null, clientRegistrationError = null,
        ) else host.view
    }

    /** Shared rollback detection; OS sampling is not native security-clock qualification. */
    private fun elapsed(): Long = withSetupLock(clockGate) {
        val current = execution.elapsedMillis(); check(current >= 0 && current >= lastElapsed); lastElapsed = current; current
    }

    private fun observeDrain() {
        try {
            val now = elapsed()
            val overrun = withSetupLock(gate) {
                if (retiring) {
                    if (retirement?.isCompleted == false && retiringAt?.let { now - it >= retirementWatchMillis } != false)
                        problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED)
                    false
                } else active?.let { now >= it.deadline } == true
            }
            if (overrun) requestRetirement()
        } catch (_: Throwable) { requestRetirement() }
    }

    private class Work(val kind: LocalSetupWork, val deadline: Long, val watchMillis: Long) {
        val finished = CompletableDeferred<Unit>()
    }

    override fun toString(): String = "LocalSetupCoordinator([REDACTED])"

    private companion object {
        private const val IMMEDIATE_CUSTODIAN_RECONCILE_TIMEOUT_MILLIS: Long = 6_000L
    }
}

/**
 * Genuine Owner-authenticated default store provisioning helper used by `createStoreWithSingleOwner`
 * (the single UI store creation path). Note: the low-level step-by-step `installFirstAccount` API
 * intentionally leaves `localClientConnected = false` per frozen setup contracts until a cohost
 * client is attached.
 */
internal suspend fun provisionDefaultStoreDefaultsOnGateway(
    gateway: BranchUiGateway,
    ownerLogin: String,
    ownerPassword: CharArray,
    businessType: com.ukkera.pos.app.setup.LocalBusinessType,
    shouldContinue: () -> Boolean = { true },
    isFreshStore: Boolean = false,
) {
    val signInMark = kotlin.time.TimeSource.Monotonic.markNow()
    val signedIn = try {
        gateway.signIn(ownerLogin, ownerPassword)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        PosDiag.warn("setup.quick_store", "default_store_signin_failed", error = failure)
        return
    } as? SignInResult.Authenticated<BranchUiSession> ?: return
    val signInMs = signInMark.elapsedNow().inWholeMilliseconds
    val session = signedIn.session
    try {
        suspend fun submitAndAck(intent: com.ukkera.pos.app.LocalCommandIntent): com.ukkera.pos.app.LocalOperationResult.Recorded? {
            val staged = session.workflows.stage(intent) as? com.ukkera.pos.app.LocalStageResult.Staged ?: return null
            return kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                val result = session.workflows.submit(staged.operation.operationId) as? com.ukkera.pos.app.LocalOperationResult.Recorded
                    ?: return@withContext null
                var acked = false
                val ackBackoffs = longArrayOf(150L, 300L)
                for (attempt in 0..2) {
                    val ackOutcome = try {
                        session.workflows.acknowledgeRecorded(result.operationId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn(
                            "setup.quick_store",
                            "default_store_ack_exception",
                            fields = mapOf("action" to intent.action.name, "attempt" to (attempt + 1).toString()),
                            error = failure,
                        )
                        null
                    }
                    if (ackOutcome is com.ukkera.pos.app.LocalAcknowledgementResult.Acknowledged) {
                        acked = true
                        break
                    }
                    if (attempt < ackBackoffs.size) kotlinx.coroutines.delay(ackBackoffs[attempt])
                }
                if (!acked) {
                    PosDiag.warn(
                        "setup.quick_store",
                        "default_store_ack_unresolved",
                        fields = mapOf("action" to intent.action.name, "decision" to result.decision.name),
                    )
                }
                result
            }
        }
        val stockInitMark = kotlin.time.TimeSource.Monotonic.markNow()
        var stockInitialized = false
        if (AppArea.STOCK in session.display.allowedAreas && shouldContinue()) {
            val shouldInitStock = if (isFreshStore) {
                true
            } else {
                val setupPage = (session.workflows.read(
                    com.ukkera.pos.app.LocalWorkflowQuery(
                        workflow = com.ukkera.pos.app.LocalWorkflow.INVENTORY,
                        inventory = com.ukkera.pos.app.LocalInventorySection.SETUP,
                    ),
                ) as? com.ukkera.pos.app.LocalReadResult.Available)?.page
                setupPage?.forms?.any { it.action == com.ukkera.pos.app.LocalAction.STOCK_INITIALIZE } == true
            }
            if (shouldInitStock && shouldContinue()) {
                val initOutcome = submitAndAck(
                    com.ukkera.pos.app.LocalCommandIntent(
                        operationId = com.ukkera.pos.types.OperationId.random(),
                        action = com.ukkera.pos.app.LocalAction.STOCK_INITIALIZE,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.DOCUMENT_ID, com.ukkera.pos.app.LocalScalarValue.Identifier(DomainId.random())),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.REASON, com.ukkera.pos.app.LocalScalarValue.Text("quick_store.stock_initialize")),
                        ),
                    ),
                )
                stockInitialized = initOutcome?.decision == com.ukkera.pos.app.LocalRecordedDecision.APPLIED
            }
        }
        val stockInitMs = stockInitMark.elapsedNow().inWholeMilliseconds
        val warehouseMark = kotlin.time.TimeSource.Monotonic.markNow()
        var warehouseJustCreated = false
        var warehouseRef = if (isFreshStore) {
            null
        } else {
            (session.workflows.read(
                com.ukkera.pos.app.LocalWorkflowQuery(com.ukkera.pos.app.LocalWorkflow.SETUP),
            ) as? com.ukkera.pos.app.LocalReadResult.Available)?.page?.records?.firstOrNull {
                it.reference.kind == com.ukkera.pos.app.LocalRecordKind.WAREHOUSE
            }?.reference
        }
        if (warehouseRef == null) {
            val warehouseId = DomainId.random()
            val created = submitAndAck(
                com.ukkera.pos.app.LocalCommandIntent(
                    operationId = com.ukkera.pos.types.OperationId.random(),
                    action = com.ukkera.pos.app.LocalAction.WAREHOUSE_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.WAREHOUSE_ID, com.ukkera.pos.app.LocalScalarValue.Identifier(warehouseId)),
                        com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.NEW_ITEM, com.ukkera.pos.app.LocalScalarValue.Flag(true)),
                        com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.NAME_ENGLISH, com.ukkera.pos.app.LocalScalarValue.Text("Main Store")),
                        com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.NAME_ARABIC, com.ukkera.pos.app.LocalScalarValue.Text("المخزن الرئيسي")),
                        com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.ACTIVE, com.ukkera.pos.app.LocalScalarValue.Flag(true)),
                    ),
                ),
            )
            warehouseJustCreated = created?.decision == com.ukkera.pos.app.LocalRecordedDecision.APPLIED
            warehouseRef = created?.result?.reference
                ?: if (warehouseJustCreated) {
                    com.ukkera.pos.app.LocalRecordReference(com.ukkera.pos.app.LocalRecordKind.WAREHOUSE, warehouseId)
                } else {
                    (session.workflows.read(
                        com.ukkera.pos.app.LocalWorkflowQuery(com.ukkera.pos.app.LocalWorkflow.SETUP),
                    ) as? com.ukkera.pos.app.LocalReadResult.Available)?.page?.records?.firstOrNull {
                        it.reference.kind == com.ukkera.pos.app.LocalRecordKind.WAREHOUSE
                    }?.reference
                }
        }
        val warehouseMs = warehouseMark.elapsedNow().inWholeMilliseconds
        val activeWarehouse = warehouseRef ?: return
        val supplierMark = kotlin.time.TimeSource.Monotonic.markNow()
        var supplierCreated = false
        if (AppArea.PURCHASING in session.display.allowedAreas && shouldContinue()) {
            val existingSuppliers = if (isFreshStore) {
                emptyList()
            } else {
                (session.workflows.read(
                    com.ukkera.pos.app.LocalWorkflowQuery(
                        workflow = com.ukkera.pos.app.LocalWorkflow.PURCHASING,
                        purchasing = com.ukkera.pos.app.LocalPurchasingUiQuery(
                            section = com.ukkera.pos.app.LocalPurchasingSection.SUPPLIERS,
                        ),
                    ),
                ) as? com.ukkera.pos.app.LocalReadResult.Available)?.page?.records.orEmpty()
            }
            if (existingSuppliers.isEmpty() && shouldContinue()) {
                val supplierId = DomainId.random()
                val supplierOutcome = submitAndAck(
                    com.ukkera.pos.app.LocalCommandIntent(
                        operationId = com.ukkera.pos.types.OperationId.random(),
                        action = com.ukkera.pos.app.LocalAction.SUPPLIER_CREATE,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.SUPPLIER_ID, com.ukkera.pos.app.LocalScalarValue.Identifier(supplierId)),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.NEW_ITEM, com.ukkera.pos.app.LocalScalarValue.Flag(true)),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.NAME_ENGLISH, com.ukkera.pos.app.LocalScalarValue.Text("General Local Supplier")),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.NAME_ARABIC, com.ukkera.pos.app.LocalScalarValue.Text("مورد محلي عام")),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.ACTIVE, com.ukkera.pos.app.LocalScalarValue.Flag(true)),
                        ),
                    ),
                )
                supplierCreated = supplierOutcome?.decision == com.ukkera.pos.app.LocalRecordedDecision.APPLIED
            }
        }
        val supplierMs = supplierMark.elapsedNow().inWholeMilliseconds
        val routesMark = kotlin.time.TimeSource.Monotonic.markNow()
        val existingRoutes = if (isFreshStore || warehouseJustCreated) {
            emptyList()
        } else {
            (session.workflows.read(
                com.ukkera.pos.app.LocalWorkflowQuery(com.ukkera.pos.app.LocalWorkflow.SETUP, cursor = "cfg|${com.ukkera.pos.catalog.store.LocalConfigurationProfile.SALES_ROUTE}|-"),
            ) as? com.ukkera.pos.app.LocalReadResult.Available)?.page?.records.orEmpty()
        }
        var routesCreated = 0
        if (existingRoutes.isEmpty()) {
            val primaryActivity = when (businessType) {
                com.ukkera.pos.app.setup.LocalBusinessType.RESTAURANT -> "RESTAURANT"
                com.ukkera.pos.app.setup.LocalBusinessType.CAFE -> "CAFE"
                com.ukkera.pos.app.setup.LocalBusinessType.CLOTHING -> "CLOTHING"
                com.ukkera.pos.app.setup.LocalBusinessType.SUPERMARKET,
                com.ukkera.pos.app.setup.LocalBusinessType.RETAIL,
                -> "SUPERMARKET"
            }
            val allChannels = listOf("COUNTER", "DINE_IN", "TAKEAWAY", "DELIVERY")
            val routePairs = allChannels.map { channel -> primaryActivity to channel }
            for ((activity, channel) in routePairs) {
                if (!shouldContinue()) break
                val routeOutcome = submitAndAck(
                    com.ukkera.pos.app.LocalCommandIntent(
                        operationId = com.ukkera.pos.types.OperationId.random(),
                        action = com.ukkera.pos.app.LocalAction.SALES_ROUTE_CONFIGURE,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.DOCUMENT_ID, com.ukkera.pos.app.LocalScalarValue.Identifier(DomainId.random())),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.NEW_ITEM, com.ukkera.pos.app.LocalScalarValue.Flag(true)),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.ACTIVITY, com.ukkera.pos.app.LocalScalarValue.Choice(activity)),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.CHANNEL, com.ukkera.pos.app.LocalScalarValue.Choice(channel)),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.WAREHOUSE_ID, com.ukkera.pos.app.LocalScalarValue.Reference(activeWarehouse)),
                            com.ukkera.pos.app.LocalScalarInput(com.ukkera.pos.app.LocalField.ACTIVE, com.ukkera.pos.app.LocalScalarValue.Flag(true)),
                        ),
                    ),
                )
                if (routeOutcome?.decision == com.ukkera.pos.app.LocalRecordedDecision.APPLIED) {
                    routesCreated++
                }
            }
        }
        val routesMs = routesMark.elapsedNow().inWholeMilliseconds
        val cashProvisionMark = kotlin.time.TimeSource.Monotonic.markNow()
        var custodianConfigured = false
        var drawerConfigured = false
        if (AppArea.DRAWER in session.display.allowedAreas && shouldContinue()) {
            val cashOutcome = com.ukkera.pos.app.gateway.ensureCashCustodianConfigured(
                workflows = session.workflows,
                actorId = session.display.actorId,
                ensureDefaultDrawer = true,
                defaultDrawerLabel = "Main Counter",
                isFreshStore = isFreshStore,
            )
            custodianConfigured = cashOutcome.custodianReady
            drawerConfigured = cashOutcome.drawerReady
        }
        val cashProvisionMs = cashProvisionMark.elapsedNow().inWholeMilliseconds
        PosDiag.info(
            "setup.quick_store",
            "default_warehouse_and_routes_provisioned",
            fields = mapOf(
                "stockInitialized" to stockInitialized.toString(),
                "warehouseId" to activeWarehouse.id.value,
                "supplierCreated" to supplierCreated.toString(),
                "routesCreated" to routesCreated.toString(),
                "custodianConfigured" to custodianConfigured.toString(),
                "drawerConfigured" to drawerConfigured.toString(),
                "signInMs" to signInMs.toString(),
                "stockInitMs" to stockInitMs.toString(),
                "warehouseMs" to warehouseMs.toString(),
                "supplierMs" to supplierMs.toString(),
                "routesMs" to routesMs.toString(),
                "cashProvisionMs" to cashProvisionMs.toString(),
            ),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        PosDiag.warn("setup.quick_store", "default_store_defaults_failed", error = failure)
    } finally {
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            try {
                session.logout()
            } catch (failure: Exception) {
                PosDiag.warn("setup.quick_store", "default_store_session_logout_failed", error = failure)
            }
        }
    }
}
