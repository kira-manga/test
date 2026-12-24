package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import com.ukkera.pos.app.setup.LocalLanPairingCourierView
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalPendingEmployeeRegistrationView
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.computePairingMatchCodeV1
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentView
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollments
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicies
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyOutcome
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissions
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionOutcome
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionStage
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceTargetInput
import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import com.ukkera.pos.app.setup.LocalSetupLanDiscoveredMaster
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupLanRole
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupLanView
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentOutcome
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentView
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.SelfOwnedNativePreparationResultV2
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalEmployeeEnrollmentAction
import com.ukkera.pos.security.LocalEmployeeEnrollmentPhase
import com.ukkera.pos.security.LocalEmployeeEnrollmentReference
import com.ukkera.pos.security.LocalEmployeePolicyActivationAction
import com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeePolicyActivationPhase
import com.ukkera.pos.security.LocalEmployeePolicyActivationReference
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingProfileV1
import com.ukkera.pos.security.LocalDevicePairingProfileV2
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleAction
import com.ukkera.pos.security.LocalMasterLifecycleDenial
import com.ukkera.pos.security.LocalMasterLifecycleIntent
import com.ukkera.pos.security.LocalMasterLifecycleReceipt
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.LocalDevicePairingTargetPhase
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupCompanyReview
import com.ukkera.pos.app.setup.LocalSetupCompanyView
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupDefinitionReview
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNativeView
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupReceiptView
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.app.setup.LocalSetupMaintenanceOutcome
import com.ukkera.pos.app.setup.LocalSetupMaintenanceView
import com.ukkera.pos.app.setup.LocalSetupMasterBackupEntry
import com.ukkera.pos.app.setup.LocalSetupMasterBackupOutcome
import com.ukkera.pos.app.setup.LocalSetupMasterBackupView
import com.ukkera.pos.recovery.store.MasterBackupOutcome
import com.ukkera.pos.recovery.store.MasterBackupTrigger
import com.ukkera.pos.recovery.store.MasterBackupVerification
import com.ukkera.pos.recovery.store.MasterRecordedRestoreMigrationCoordinator
import com.ukkera.pos.recovery.store.MasterRecordedRestoreOutcome
import com.ukkera.pos.recovery.store.MasterRestoreAnchorResolver
import com.ukkera.pos.recovery.store.MasterRestoreApproval
import com.ukkera.pos.recovery.store.MasterRestoreAuthority
import com.ukkera.pos.recovery.store.MasterRestoreRefusal
import com.ukkera.pos.recovery.store.MasterStateBackupService
import com.ukkera.pos.recovery.store.MasterStateSnapshotSource
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.OriginalInstallationReceiptResult
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalBranchInstallationReceiptV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyAuthorityView
import com.ukkera.pos.security.LocalCompanyFoundingAction
import com.ukkera.pos.security.LocalCompanyFoundingFactsV1
import com.ukkera.pos.security.LocalCompanyHeadLifetimeV1
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.LocalProvisionerActionKind
import com.ukkera.pos.security.LocalProvisionerCompanyView
import com.ukkera.pos.security.LocalProvisionerGrant
import com.ukkera.pos.security.LocalProvisionerInspection
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalProvisionerPendingAction
import com.ukkera.pos.security.LocalProvisionerPreparation
import com.ukkera.pos.security.LocalProvisioner
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedBranchFactsV1
import com.ukkera.pos.security.SelfOwnedCompanyFactsV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeMaterialView
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeReadResult
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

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
) : LocalSetupController {
    private val gate = LocalSetupMonitor()
    private val scope = CoroutineScope(SupervisorJob() + execution.dispatcher)
    private val published = MutableStateFlow(LocalSetupView())
    override val compositionProfile: LocalCompositionSdkProfileV1? get() = services.compositionProfile
    override val state: StateFlow<LocalSetupView> = published.asStateFlow()
    private var view = LocalSetupView()
    private var native: OwnedNative? = null
    private var automaticReopenAttempted = false
    private var foundingAction: LocalCompanyFoundingAction? = null
    private var branchAction: LocalProvisionerPendingAction? = null
    private var retainedPreparation: SelfOwnedAllocationCoordinatesV1? = null
    private var freshTargetOriginal: LocalSetupFreshDeviceTargetOriginal? = null
    private var retainedReadmissionOriginal: LocalSetupRetainedReadmissionOriginal? = null
    // A terminal attachment remains bound to this exact native owner/configuration. Neither
    // failed construction nor LAN-only close re-arms another factory in this setup lifetime.
    // Explicit readmission alone may release a confirmed-closed original and reopen that
    // SAME target existing-only; it never restarts the old connection or creates a target.
    private var lanAttachment: LanAttachment? = null
    private var lanNetworks: List<LocalSetupLanNetwork> = emptyList()
    private var lanPairingServer: LanPairingServerHandle? = null
    private var lanPairingState: LanPairingCourierState? = null
    private var lanPairingInvite: LocalLanPairingInviteV1? = null
    private var lanPairingExpiryJob: Job? = null
    private var lanPairingStatus: LocalText? = null
    private var lanPairingStatusCaution: Boolean = false
    private var lanDiscoveryBroadcaster: LanDiscoveryHandle? = null
    private var lanDiscoveryScanner: LanDiscoveryHandle? = null
    private val discoveredLanBeacons = LinkedHashMap<String, LocalLanPairingBeaconV1>()
    private var manualProbeStatus: LocalText? = null
    private val pendingSelfRegistrations = LinkedHashMap<DomainId, PendingSelfRegistrationRecord>()
    private var clientRemoteBranchInfo: LocalBranchRegistrationInfoV1? = null
    private var clientSelfRegStatus: LocalSelfRegistrationStatus? = null
    private var clientSelfRegError: LocalText? = null
    private var clientSelfRegPollJob: Job? = null
    private var clientBranchInfoJob: Job? = null

    private class PendingSelfRegistrationRecord(
        var view: LocalPendingEmployeeRegistrationView,
        var password: CharArray?,
        val sourceDeviceId: DomainId? = null,
        val createdAtElapsedMillis: Long? = null,
    ) {
        fun clearSecret() {
            password?.fill('\u0000')
            password = null
        }
    }

    private fun elapsedOrNull(): Long? = try { elapsed() } catch (_: Exception) { null }

    private fun pruneExpiredSelfRegistrationsLocked(nowMillis: Long?) {
        if (nowMillis != null) {
            for (record in pendingSelfRegistrations.values) {
                val created = record.createdAtElapsedMillis
                if (record.view.status == LocalSelfRegistrationStatus.PENDING &&
                    created != null &&
                    nowMillis - created >= SELF_REGISTRATION_TTL_MILLIS
                ) {
                    record.clearSecret()
                    record.view = record.view.copy(status = LocalSelfRegistrationStatus.EXPIRED)
                }
            }
        }
        // Evict oldest terminal entries once total map size exceeds bounded cap.
        while (pendingSelfRegistrations.size > MAX_TOTAL_SELF_REGISTRATIONS) {
            val oldestTerminal = pendingSelfRegistrations.entries.firstOrNull {
                it.value.view.status != LocalSelfRegistrationStatus.PENDING
            } ?: break
            oldestTerminal.value.clearSecret()
            pendingSelfRegistrations.remove(oldestTerminal.key)
        }
    }

    private fun buildMasterSelfRegistrationHandler(): com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler =
        object : com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler {
            override fun branchInfo(sourceDeviceId: DomainId): com.ukkera.pos.rpc.LocalRpcBranchInfoResponse? =
                withSetupLock(gate) {
                    // Paired Clients authenticated over mTLS must always be able to fetch branch
                    // metadata for Register Account, even when the Master UI window is closed or
                    // setup presentation is locked (`view.locked == true`).
                    if (retiring) {
                        PosDiag.warn("setup.self_reg", "branch_info_retiring", fields = mapOf("deviceId" to sourceDeviceId.value))
                        return@withSetupLock null
                    }
                    val quickProfile = readQuickProfileCachedLocked()
                    val branchName = quickProfile?.branchName
                        ?: view.native?.branchName
                        ?: (native as? Target)?.context?.materialAtOpen?.branchName
                    if (branchName.isNullOrBlank()) {
                        PosDiag.warn(
                            component = "setup.self_reg",
                            event = "branch_info_no_name",
                            fields = mapOf(
                                "deviceId" to sourceDeviceId.value,
                                "locked" to view.locked.toString(),
                                "hasQuickProfile" to (quickProfile != null).toString(),
                                "hasNativeView" to (view.native != null).toString(),
                            ),
                        )
                        return@withSetupLock null
                    }
                    val companyName = view.company?.companyName ?: quickProfile?.branchName ?: branchName
                    com.ukkera.pos.rpc.LocalRpcBranchInfoResponse(
                        companyName = companyName,
                        branchName = branchName,
                        businessType = (quickProfile?.businessType ?: LocalBusinessType.RETAIL).name,
                        currencyCode = quickProfile?.currencyCode ?: "EGP",
                    )
                }

            override suspend fun submitRegistration(
                sourceDeviceId: DomainId,
                requestId: DomainId,
                displayName: String,
                login: String,
                passwordCopy: CharArray,
                requestedRole: String,
                requestedActions: List<String>,
                sourceDeviceName: String,
            ): com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse? {
                var ownedPassword: CharArray? = passwordCopy
                return try {
                    val cleanLogin = login.trim().lowercase()
                    val cleanName = displayName.trim()
                    val role = runCatching { LocalEmployeeRolePreset.valueOf(requestedRole) }
                        .getOrDefault(LocalEmployeeRolePreset.CASHIER)
                    val parsedActions = requestedActions
                        .mapNotNull { runCatching { SecurityAction.valueOf(it) }.getOrNull() }
                        .toSet()
                        .ifEmpty { defaultActionsForRolePreset(role) }
                    val loginId = runCatching { LocalLoginIdentifier(cleanLogin) }.getOrNull()
                    if (cleanName.isBlank() || loginId == null || !Regex("[a-z][a-z0-9._-]{2,63}").matches(cleanLogin) ||
                        ownedPassword == null || ownedPassword.size !in 4..256
                    ) {
                        return null
                    }
                    val now = elapsedOrNull()
                    // Check idempotent retry / active PENDING conflict under `gate` BEFORE checking
                    // Master Room so an idempotent retry of an already-APPROVED requestId still
                    // returns APPROVED instead of USERNAME_TAKEN, and duplicate PENDING fails fast.
                    val preCheck = withSetupLock(gate) {
                        if (retiring) return@withSetupLock Pair<com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse?, LocalSetupClient?>(null, null)
                        pruneExpiredSelfRegistrationsLocked(now)
                        val existing = pendingSelfRegistrations[requestId]
                        if (existing != null) {
                            if (existing.sourceDeviceId != sourceDeviceId) {
                                return@withSetupLock Pair(null, null)
                            }
                            return@withSetupLock Pair(
                                com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse(
                                    requestId = requestId.value,
                                    status = existing.view.status.name,
                                ),
                                null,
                            )
                        }
                        val duplicatePending = pendingSelfRegistrations.values.any {
                            it.view.status == LocalSelfRegistrationStatus.PENDING &&
                                it.view.login.equals(cleanLogin, ignoreCase = true)
                        }
                        if (duplicatePending) {
                            PosDiag.info(
                                component = "setup.self_reg",
                                event = "submit_rejected_username_taken_pending",
                                fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                            )
                            return@withSetupLock Pair(
                                com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse(
                                    requestId = requestId.value,
                                    status = LocalSelfRegistrationStatus.USERNAME_TAKEN.name,
                                ),
                                null,
                            )
                        }
                        val activeClient = (native as? Target)?.localClient?.takeIf { it.isCurrent() }
                        Pair(null, activeClient)
                    }
                    if (preCheck.first != null) return preCheck.first
                    if (preCheck.second == null && withSetupLock(gate) { retiring || pendingSelfRegistrations[requestId] != null }) {
                        return null
                    }
                    val takenInMaster = preCheck.second?.let {
                        runCatching { it.isEmployeeLoginTaken(loginId) }.getOrNull()
                    }
                    if (takenInMaster == true) {
                        PosDiag.info(
                            component = "setup.self_reg",
                            event = "submit_rejected_username_taken_db",
                            fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                        )
                        return com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse(
                            requestId = requestId.value,
                            status = LocalSelfRegistrationStatus.USERNAME_TAKEN.name,
                        )
                    }
                    val insertNow = elapsedOrNull()
                    withSetupLock(gate) {
                        if (retiring) return@withSetupLock null
                        pruneExpiredSelfRegistrationsLocked(insertNow)
                        val existing = pendingSelfRegistrations[requestId]
                        if (existing != null) {
                            if (existing.sourceDeviceId != sourceDeviceId) return@withSetupLock null
                            return@withSetupLock com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse(
                                requestId = requestId.value,
                                status = existing.view.status.name,
                            )
                        }
                        val duplicatePending = pendingSelfRegistrations.values.any {
                            it.view.status == LocalSelfRegistrationStatus.PENDING &&
                                it.view.login.equals(cleanLogin, ignoreCase = true)
                        }
                        if (duplicatePending) {
                            PosDiag.info(
                                component = "setup.self_reg",
                                event = "submit_rejected_username_taken_pending",
                                fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                            )
                            return@withSetupLock com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse(
                                requestId = requestId.value,
                                status = LocalSelfRegistrationStatus.USERNAME_TAKEN.name,
                            )
                        }
                        val activePendingCount = pendingSelfRegistrations.values.count {
                            it.view.status == LocalSelfRegistrationStatus.PENDING
                        }
                        if (activePendingCount >= MAX_PENDING_SELF_REGISTRATIONS) return@withSetupLock null
                        val handoffPassword = ownedPassword
                        ownedPassword = null
                        pendingSelfRegistrations[requestId] = PendingSelfRegistrationRecord(
                            view = LocalPendingEmployeeRegistrationView(
                                requestId = requestId,
                                login = cleanLogin,
                                displayName = cleanName,
                                requestedRole = role,
                                requestedActions = parsedActions,
                                sourceDeviceName = sourceDeviceName.ifBlank { "Paired register" },
                                status = LocalSelfRegistrationStatus.PENDING,
                            ),
                            password = handoffPassword,
                            sourceDeviceId = sourceDeviceId,
                            createdAtElapsedMillis = insertNow,
                        )
                        pruneExpiredSelfRegistrationsLocked(insertNow)
                        publishLocked()
                        com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse(
                            requestId = requestId.value,
                            status = LocalSelfRegistrationStatus.PENDING.name,
                        )
                    }
                } finally {
                    ownedPassword?.fill('\u0000')
                }
            }

            override fun queryRegistrationStatus(
                sourceDeviceId: DomainId,
                requestId: DomainId,
            ): com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse? {
                val now = elapsedOrNull()
                return withSetupLock(gate) {
                    if (retiring) return@withSetupLock null
                    pruneExpiredSelfRegistrationsLocked(now)
                    val rec = pendingSelfRegistrations[requestId] ?: return@withSetupLock null
                    if (rec.sourceDeviceId != sourceDeviceId) return@withSetupLock null
                    com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse(
                        requestId = requestId.value,
                        status = rec.view.status.name,
                    )
                }
            }
        }

    private fun fetchRemoteBranchInfoLocked(attachment: LanClient) {
        clientBranchInfoJob?.cancel()
        clientBranchInfoJob = attachment.retainedScope.launch {
            val info = runCatching { attachment.value.fetchSelfRegistrationBranchInfo() }.getOrNull()
            if (info != null) {
                withSetupLock(gate) {
                    if (!retiring && lanAttachment === attachment) {
                        clientRemoteBranchInfo = info
                        publishLocked()
                    }
                }
            }
        }
    }
    private var active: Work? = null
    private var retiring = false
    private var retirement: CompletableDeferred<Unit>? = null
    private var retiringAt: Long? = null
    private var retirementWatchMillis = OPERATION_MILLIS
    // Set before acquisition. A partial holder retains any returned actual owner even if the
    // handoff fails. With no returned handle, the factory's cleanup remains unacknowledged;
    // neither an empty holder nor a refusal proves that its native lease has been released.
    private var acquisitionCloseUnobserved = false
    private val clockGate = LocalSetupMonitor()
    private var lastElapsed = execution.elapsedMillis()

    init {
        try {
            check(lastElapsed >= 0)
            execution.startWatching(::observeDrain)
        } catch (failure: Throwable) {
            execution.stopWatching(); scope.cancel(); throw failure
        }
    }

    override fun chooseNewLocalCompany(): Unit = withSetupLock(gate) {
        if (!canAdmit()) return@withSetupLock
        if (view.phase != LocalSetupPhase.CHOOSE_ROUTE || native != null) {
            problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return@withSetupLock
        }
        view = view.copy(phase = LocalSetupPhase.NEW_COMPANY_DETAILS, problem = null)
        publishLocked()
    }

    override fun inspectOriginalCompany() {
        start(LocalSetupWork.READING_ORIGINAL_COMPANY, setOf(LocalSetupPhase.CHOOSE_ROUTE)) {
            operation {
                val owner = acquireProvisioner(originalOnly = true) ?: return@operation
                if (continueWork()) inspectCompany(owner)
            }
        }
    }

    override fun inspectOriginalInstallation() {
        start(LocalSetupWork.READING_ORIGINAL_RECEIPT, setOf(LocalSetupPhase.CHOOSE_ROUTE)) {
            operation { readOriginalTarget() }
        }
    }

    override fun createStoreWithSingleOwner(input: LocalSetupQuickBranchInput, ownerPassword: CharArray) {
        try {
            start(
                LocalSetupWork.PREPARING_COMPANY,
                setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.NEW_COMPANY_DETAILS),
            ) {
                require(ownerPassword.size in 4..256) { "Owner password must be 4..256 characters" }
                val branchName = input.branchName.trim()
                val ownerName = input.ownerDisplayName.trim()
                val ownerLogin = input.ownerLogin.trim()
                val tag = DomainId.random().value.replace("-", "").take(8).lowercase()
                val internalInstallerLogin = "inst.$tag"
                val internalHeadLogin = "head.$tag"
                // Validate branch/owner strings before allocating or copying any secret buffers.
                val foundingFacts = LocalCompanyFoundingFactsV1(
                    SelfOwnedCompanyFactsV1(branchName, ownerName, internalInstallerLogin, input.protection),
                    ownerName,
                    internalHeadLogin,
                    LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                    LocalCompanyHeadPurposeV1.entries.toSet(),
                )
                val ownedPassword = ownerPassword.copyOf()
                var installerSecret: CharArray? = null
                var finalHeadSecret: CharArray? = null
                try {
                    val generatedInstaller = generateRandomInternalSecret(32).also { installerSecret = it }
                    var headSecret = generateRandomInternalSecret(32)
                    while (generatedInstaller.contentEquals(headSecret)) {
                        headSecret.fill('\u0000')
                        headSecret = generateRandomInternalSecret(32)
                    }
                    finalHeadSecret = headSecret
                    val activeHeadSecret = headSecret
                    operation(clear = {
                        ownedPassword.fill('\u0000')
                        generatedInstaller.fill('\u0000')
                        activeHeadSecret.fill('\u0000')
                    }) {
                        val totalMark = TimeSource.Monotonic.markNow()
                        // 1. Provision company root & internal head authority (real OS-custodied keys).
                        val owner = acquireProvisioner(originalOnly = false) ?: return@operation
                        if (!continueWork()) return@operation
                        when (val existing = owner.value.inspect()) {
                            LocalProvisionerInspection.Unenrolled -> {
                                val founding = when (val prep = owner.value.companyAuthority.prepareNewCompanyAndHead(foundingFacts)) {
                                    is LocalCompanyAuthorityResult.Value -> prep.value
                                    is LocalCompanyAuthorityResult.Unavailable -> {
                                        authorityFailure(prep); return@operation
                                    }
                                }
                                foundingAction = founding
                                if (!continueWork()) return@operation
                                // Native companyAuthority wipes its CharArray arguments; pass isolated
                                // copies and wipe them unconditionally in finally on caller side too.
                                val foundingInstallerCopy = generatedInstaller.copyOf()
                                val foundingHeadCopy = activeHeadSecret.copyOf()
                                val done = try {
                                    owner.value.companyAuthority.completeNewCompanyAndHead(
                                        founding,
                                        foundingInstallerCopy,
                                        foundingHeadCopy,
                                    )
                                } finally {
                                    foundingInstallerCopy.fill('\u0000')
                                    foundingHeadCopy.fill('\u0000')
                                }
                                when (done) {
                                    is LocalCompanyAuthorityResult.Value -> Unit
                                    is LocalCompanyAuthorityResult.Unavailable -> {
                                        authorityFailure(done); return@operation
                                    }
                                }
                            }
                            else -> {
                                inspectCompany(owner, existing)
                                return@operation
                            }
                        }
                        val foundingMs = totalMark.elapsedNow().inWholeMilliseconds
                        if (!continueWork()) return@operation
                        val companyInspect = owner.value.inspect() as? LocalProvisionerInspection.Enrolled
                            ?: run { fail(LocalSetupProblem.STATE_UNCERTAIN); return@operation }

                        // 2. Allocate branch and issue original native grant.
                        val branchMark = TimeSource.Monotonic.markNow()
                        val branchFacts = SelfOwnedBranchFactsV1(
                            companyInspect.company.rootFingerprint,
                            branchName,
                            companyInspect.company.protection,
                        )
                        val pendingBranch = when (val prep = owner.value.prepareBranchWithEnrolledCompany(branchFacts)) {
                            is LocalProvisionerPreparation.Prepared -> prep.action
                            is LocalProvisionerPreparation.Unavailable -> {
                                nativeFailure(prep.reason); return@operation
                            }
                        }
                        branchAction = pendingBranch
                        if (!continueWork()) return@operation
                        val grantInstallerCopy = generatedInstaller.copyOf()
                        val issued = try {
                            issueOriginalGrant(owner.value, pendingBranch, grantInstallerCopy)
                        } finally {
                            grantInstallerCopy.fill('\u0000')
                        }
                        val grant = when (issued) {
                            is OriginalGrant.Retained -> issued
                            is OriginalGrant.Unresolved -> {
                                nativeFailure(issued.reason); return@operation
                            }
                        }
                        retainedPreparation = grant.coordinates
                        val branchMs = branchMark.elapsedNow().inWholeMilliseconds
                        if (!continueWork()) return@operation

                        // 3. Hand off P1 -> P2 native target and open original installation owner.
                        val openMasterMark = TimeSource.Monotonic.markNow()
                        closeNativeOwner(owner)
                        if (!continueWork()) return@operation
                        val prepTarget = acquireTarget(preparation = true) ?: return@operation
                        if (!continueWork()) return@operation
                        if (!readNative(prepTarget, grant.coordinates, branchName)) return@operation
                        if (!continueWork()) return@operation
                        openOriginalInstallation()
                        val openMasterMs = openMasterMark.elapsedNow().inWholeMilliseconds
                        if (!continueWork()) return@operation

                        // 4. Install the single Super-User Owner account (full permissions, epoch 0).
                        val installOwnerMark = TimeSource.Monotonic.markNow()
                        val target = withSetupLock(gate) { native as? Target }
                            ?: run { fail(LocalSetupProblem.STATE_UNCERTAIN); return@operation }
                        val master = target.master
                            ?: run { fail(LocalSetupProblem.STATE_UNCERTAIN); return@operation }
                        val coords = target.context.materialAtOpen.coordinates
                        val superAccount = buildSuperUserAccountProvisioning(
                            scope = coords.scope,
                            actorId = coords.firstActorId,
                            admittedDeviceIds = setOf(coords.deviceId),
                            ownerLogin = ownerLogin,
                        )
                        val snapshot = master.prepareOriginalDefinition(superAccount, com.ukkera.pos.types.Revision(0))
                        target.definition = snapshot
                        if (!continueWork()) return@operation

                        withSetupLock(gate) { target.installedInThisLifetime = true }
                        change { it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, definitionReview = null) }
                        val installHeadCopy = activeHeadSecret.copyOf()
                        val installOwnerCopy = ownedPassword.copyOf()
                        val installOutcome = try {
                            master.installOriginal(
                                snapshot.definition,
                                internalHeadLogin,
                                installHeadCopy,
                                installOwnerCopy,
                            )
                        } finally {
                            installHeadCopy.fill('\u0000')
                            installOwnerCopy.fill('\u0000')
                        }
                        val installOwnerMs = installOwnerMark.elapsedNow().inWholeMilliseconds
                        presentInstallationResult(installOutcome)
                        if (installOutcome is LocalMasterInstallationOutcome.Installed) {
                            // Persist Master-only head custody so 1-click pairing, employee approvals,
                            // and Quick Add Product auto-sign need zero second password.
                            val custodyCopy = activeHeadSecret.copyOf()
                            try {
                                saveHeadCustodyCached(
                                    headLogin = internalHeadLogin,
                                    headSecret = custodyCopy,
                                    profile = LocalMasterQuickBranchProfile(
                                        branchName = branchName,
                                        businessType = input.businessType,
                                        currencyCode = input.currencyCode,
                                        taxRatePercent = input.taxRatePercent,
                                        ownerLogin = ownerLogin,
                                        ownerDisplayName = ownerName,
                                    ),
                                )
                            } finally {
                                custodyCopy.fill('\u0000')
                            }
                            val cohostReopenMark = TimeSource.Monotonic.markNow()
                            var reopenMasterMs = 0L
                            var connectClientMs = 0L
                            if (master.mode.value == LocalMasterLifecycleMode.OPERATIONAL && continueWork()) {
                                // Transition from the fresh-install target (`installedInThisLifetime = true`)
                                // into the operational existing-only target FIRST, then enroll the cohost
                                // client & physical journals ONCE directly on that operational target.
                                // This preserves every existing-only & `!installedInThisLifetime` invariant
                                // while avoiding an entire redundant ~15-journal close + reopen cycle.
                                val reopenMark = TimeSource.Monotonic.markNow()
                                openOriginalInstallation(keepPendingOwner = false)
                                reopenMasterMs = reopenMark.elapsedNow().inWholeMilliseconds
                                if (continueWork()) {
                                    val reopened = withSetupLock(gate) {
                                        (native as? Target)?.takeIf {
                                            !retiring &&
                                                view.phase == LocalSetupPhase.INSTALLATION_RETAINED &&
                                                it.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL &&
                                                it.localClient == null
                                        }
                                    }
                                    val reopenedMaster = reopened?.master
                                    if (reopened != null && reopenedMaster != null) {
                                        val connectMark = TimeSource.Monotonic.markNow()
                                        beforeClientHosting()
                                        val action = if (reopenedMaster.permitsFirstClientEnrollment()) {
                                            LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT
                                        } else {
                                            LocalOriginalClientJournalAction.REOPEN_EXISTING
                                        }
                                        attachOriginalClient(
                                            reopened,
                                            reopenedMaster,
                                            action,
                                            automatic = false,
                                        )
                                        connectClientMs = connectMark.elapsedNow().inWholeMilliseconds
                                    }
                                }
                            }
                            val cohostReopenMs = cohostReopenMark.elapsedNow().inWholeMilliseconds
                            PosDiag.info(
                                component = "setup.quick_store",
                                event = "store_created_timing",
                                fields = mapOf(
                                    "foundingMs" to foundingMs.toString(),
                                    "branchMs" to branchMs.toString(),
                                    "openMasterMs" to openMasterMs.toString(),
                                    "installOwnerMs" to installOwnerMs.toString(),
                                    "reopenMasterMs" to reopenMasterMs.toString(),
                                    "connectClientMs" to connectClientMs.toString(),
                                    "cohostReopenMs" to cohostReopenMs.toString(),
                                    "totalMs" to totalMark.elapsedNow().inWholeMilliseconds.toString(),
                                ),
                            )
                        }
                    }
                } catch (failure: Throwable) {
                    ownedPassword.fill('\u0000')
                    installerSecret?.fill('\u0000')
                    finalHeadSecret?.fill('\u0000')
                    throw failure
                }
            }
        } finally {
            ownerPassword.fill('\u0000')
        }
    }

    override fun approveDeviceAdmissionWithCustody(reviewId: DomainId) {
        val secret = headCustody.readHeadSecretCopy()
        if (secret == null) {
            PosDiag.warn("setup.coordinator", "approve_device_custody_missing", fields = mapOf("reviewId" to reviewId.value))
            withSetupLock(gate) {
                readQuickProfileCachedLocked()
                cachedHasCustody = false
                problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED)
            }
            return
        }
        PosDiag.info("setup.coordinator", "approve_device_with_custody", fields = mapOf("reviewId" to reviewId.value))
        val canOrchestrateLanFastPath = withSetupLock(gate) {
            val t = native as? Target
            val orig = t?.deviceAdmissionOriginal
            val fresh = t?.freshPairingOriginal
            view.phase == LocalSetupPhase.DEVICE_ADMISSION &&
                lanPairingState != null &&
                orig != null &&
                fresh != null &&
                fresh.action?.originalActionId == orig.actionId
        }
        if (!canOrchestrateLanFastPath) {
            try {
                approveDeviceAdmission(reviewId, secret)
            } finally {
                secret.fill('\u0000')
            }
            return
        }
        // Orchestrated single-flow Master Accept for active LAN pairing: runs every genuine native
        // step and durable journal marker in exact order (approve -> admit -> lookup -> publish to
        // LAN courier) in ONE operation without 5 UI/IPC round-trips or 450ms BUSY lookup stalls.
        try {
            start(LocalSetupWork.APPROVING_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
                val target = requireDeviceAdmissionTarget()
                val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.deviceAdmissionOriginal)
                val selected = requireNotNull(view.deviceAdmission)
                requireOriginal(selected.reviewId == reviewId && selected.originalActionId == original.actionId &&
                    selected.stage == LocalSetupDeviceAdmissionStage.HEAD_REVIEW && selected.requested === original.requested &&
                    !original.headAttemptEntered && !original.admissionAttemptEntered)
                require(secret.size in 12..256)
                val head = secret.copyOf()
                try {
                    operation(clear = { head.fill('\u0000') }) {
                        val totalMark = TimeSource.Monotonic.markNow()
                        // 1. Genuine Company Head consent & root endorsement.
                        val approveMark = TimeSource.Monotonic.markNow()
                        val inventory = deviceAdmissionInventory(target, client) ?: return@operation
                        requireDeviceAdmissionEffectInventory(target, original, inventory)
                        val reference = inventory.originals.single { it.originalActionId == original.actionId }
                        requireOriginal(reference.phase == LocalDevicePairingPhase.TARGET_PROVED)
                        if (!readDeviceAdmissionAction(target, client, original, reference)) return@operation
                        val record = requireNotNull(original.record)
                        requireOriginal(!record.headAttempted && record.authorityDigest == null &&
                            !record.admissionAttempted && record.terminal == null)
                        if (!deviceAdmissionOwnerCurrent(target, client)) return@operation
                        original.headAttemptEntered = true
                        original.retainRecord(requireDeviceAdmissionJournal().markHeadAttempt(record.identity))
                        presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED)
                        val currentAction = requireNotNull(original.action)
                        val approval = when (val res = try {
                            client.approveDevicePairing(currentAction, currentAction.challenge.headLogin, head)
                        } finally { head.fill('\u0000') }) {
                            is LocalCompanyAuthorityResult.Value -> {
                                original.retainApproval(res.value)
                                original.phase = LocalDevicePairingPhase.APPROVED
                                original.retainRecord(requireDeviceAdmissionJournal().retainApproval(record.identity, res.value))
                                res.value
                            }
                            is LocalCompanyAuthorityResult.Unavailable -> {
                                if (deviceAdmissionOwnerCurrent(target, client)) deviceAdmissionAuthorityFailure(res, original)
                                return@operation
                            }
                        }
                        val approveMs = approveMark.elapsedNow().inWholeMilliseconds
                        if (!deviceAdmissionOwnerCurrent(target, client)) return@operation

                        // 2. Genuine Room protected device admission commit.
                        val admitMark = TimeSource.Monotonic.markNow()
                        original.admissionAttemptEntered = true
                        original.retainRecord(requireDeviceAdmissionJournal().markAdmissionAttempt(record.identity))
                        presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED)
                        when (val admitRes = client.admitOriginalDevice(approval)) {
                            is LocalCredentialAdministrationResult.Applied -> {
                                requireOriginal(admitRes.eventId == original.requestId)
                            }
                            else -> {
                                if (deviceAdmissionOwnerCurrent(target, client)) presentDeviceAdmission(original,
                                    LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED, when (admitRes) {
                                        LocalCredentialAdministrationResult.Denied -> LocalSetupDeviceAdmissionOutcome.DENIED
                                        LocalCredentialAdministrationResult.Unavailable -> LocalSetupDeviceAdmissionOutcome.UNAVAILABLE
                                        LocalCredentialAdministrationResult.StorageUncertain -> LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN
                                        LocalCredentialAdministrationResult.Busy -> LocalSetupDeviceAdmissionOutcome.BUSY
                                        is LocalCredentialAdministrationResult.Applied -> error("setup.device-original-result-required")
                                    })
                                return@operation
                            }
                        }
                        val admitMs = admitMark.elapsedNow().inWholeMilliseconds
                        if (!deviceAdmissionOwnerCurrent(target, client)) return@operation

                        // 3. Genuine native/protected outcome lookup (tight 50ms retry if RpcHostTrustReadWork momentarily holds slot).
                        val lookupMark = TimeSource.Monotonic.markNow()
                        var status = client.lookupOriginalDeviceAdmission(original.actionId)
                        var retry = 0
                        while (status == LocalProvisioningStatus.Busy && retry < 40 && deviceAdmissionOwnerCurrent(target, client)) {
                            delay(50L)
                            status = client.lookupOriginalDeviceAdmission(original.actionId)
                            retry++
                        }
                        if (!deviceAdmissionOwnerCurrent(target, client)) return@operation
                        val appliedEventId = when (status) {
                            is LocalProvisioningStatus.Applied -> {
                                requireOriginal(status.eventId == original.requestId)
                                original.retainRecord(requireDeviceAdmissionJournal().retainApplied(record.identity, status.eventId))
                                original.confirmedTerminal = LocalDeviceAdmissionIntents.Terminal.APPLIED
                                target.confirmedDeviceAdmissionTerminals.add(original.actionId)
                                status.eventId
                            }
                            LocalProvisioningStatus.NotRecorded -> {
                                original.retainRecord(requireDeviceAdmissionJournal().retainKnownNoEffect(record.identity))
                                original.confirmedTerminal = LocalDeviceAdmissionIntents.Terminal.KNOWN_NO_EFFECT
                                target.confirmedDeviceAdmissionTerminals.add(original.actionId)
                                presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT, LocalSetupDeviceAdmissionOutcome.KNOWN_NO_EFFECT)
                                return@operation
                            }
                            else -> {
                                presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED, when (status) {
                                    LocalProvisioningStatus.Denied -> LocalSetupDeviceAdmissionOutcome.DENIED
                                    LocalProvisioningStatus.Unavailable -> LocalSetupDeviceAdmissionOutcome.UNAVAILABLE
                                    LocalProvisioningStatus.StorageUncertain -> LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN
                                    LocalProvisioningStatus.Busy -> LocalSetupDeviceAdmissionOutcome.BUSY
                                    is LocalProvisioningStatus.Applied, LocalProvisioningStatus.NotRecorded -> error("setup.device-original-lookup-required")
                                })
                                return@operation
                            }
                        }
                        val lookupMs = lookupMark.elapsedNow().inWholeMilliseconds

                        // 4. Immediately publish the approved Master transfer directly to the LAN courier
                        // (waking the Client's long-poll in <5ms) and transition cleanly to FRESH_DEVICE_PAIRING.
                        val publishMark = TimeSource.Monotonic.markNow()
                        val courierState = withSetupLock(gate) { lanPairingState }
                        val freshOriginal = target.freshPairingOriginal
                        if (courierState != null && freshOriginal != null &&
                            freshOriginal.action?.originalActionId == original.actionId
                        ) {
                            val transferBytes = LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes()
                            try {
                                requireOriginal(transferBytes.size in 1..LocalSetupPairingDocumentKind.APPROVED_MASTER.maximumBytes)
                                courierState.publishApprovedMaster(transferBytes)
                                freshOriginal.document = LocalSetupPairingDocumentView(
                                    LocalSetupPairingDocumentKind.APPROVED_MASTER,
                                    LocalSetupPairingDocumentOutcome.EXPORTED,
                                    transferBytes.size,
                                )
                                target.deviceAdmissionOriginal = null
                                withSetupLock(gate) {
                                    lanPairingStatus = LocalText(
                                        "Device approved & published over LAN (${transferBytes.size} bytes).",
                                        "تم اعتماد الجهاز ونشره عبر الشبكة المحلية (${transferBytes.size} بايت).",
                                    )
                                    lanPairingStatusCaution = false
                                }
                                change {
                                    it.copy(
                                        phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                                        deviceAdmissions = null,
                                        deviceAdmission = null,
                                        freshDevicePairing = freshOriginal.projection(LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF),
                                        problem = null,
                                    )
                                }
                            } finally {
                                transferBytes.fill(0)
                            }
                        } else {
                            presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPLIED, LocalSetupDeviceAdmissionOutcome.APPLIED, appliedEventId)
                        }
                        val publishMs = publishMark.elapsedNow().inWholeMilliseconds
                        PosDiag.info(
                            component = "setup.pairing",
                            event = "master_accept_complete",
                            fields = mapOf(
                                "approveMs" to approveMs.toString(),
                                "admitMs" to admitMs.toString(),
                                "lookupMs" to lookupMs.toString(),
                                "lookupRetries" to retry.toString(),
                                "publishMs" to publishMs.toString(),
                                "totalMs" to totalMark.elapsedNow().inWholeMilliseconds.toString(),
                            ),
                        )
                    }
                } catch (failure: Throwable) {
                    head.fill('\u0000')
                    throw failure
                }
            }
        } finally {
            secret.fill('\u0000')
        }
    }

    override fun startLanPairingDiscovery() {
        withSetupLock(gate) {
            if (retiring || view.locked) return@withSetupLock
            if (lanDiscoveryScanner != null) return@withSetupLock
            manualProbeStatus = null
            lanDiscoveryScanner = startLanDiscoveryScanner(scope) { beacon ->
                withSetupLock(gate) {
                    if (!retiring && lanDiscoveryScanner != null) {
                        val existing = discoveredLanBeacons[beacon.key]
                        if (existing != beacon) {
                            discoveredLanBeacons[beacon.key] = beacon
                            publishLocked()
                        }
                    }
                }
            }
            publishLocked()
        }
    }

    override fun stopLanPairingDiscovery() {
        withSetupLock(gate) {
            runCatching { lanDiscoveryScanner?.close() }
            lanDiscoveryScanner = null
            publishLocked()
        }
    }

    override fun probeManualLanMaster(hostAddress: String, port: Int) {
        val trimmed = hostAddress.trim()
        if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(trimmed) || port !in 1..65535) {
            withSetupLock(gate) {
                manualProbeStatus = LocalText(
                    "Enter a valid local IP address (e.g. 192.168.1.10) and port.",
                    "أدخل عنوان IP محليًا صالحًا (مثل 192.168.1.10) ورقم منفذ.",
                )
                publishLocked()
            }
            return
        }
        withSetupLock(gate) {
            manualProbeStatus = LocalText(
                "Checking $trimmed:$port...",
                "جارٍ التحقق من \u2066$trimmed:$port\u2069...",
            )
            publishLocked()
        }
        scope.launch {
            val result = probeLanPairingEndpointInfo(trimmed, port)
            withSetupLock(gate) {
                if (retiring) return@withSetupLock
                when (result) {
                    is LanPairingClientResult.Ok -> {
                        val beacon = LocalLanPairingBeaconV1.decodeWire(result.bytes)
                        if (beacon != null) {
                            discoveredLanBeacons[beacon.key] = beacon
                            manualProbeStatus = LocalText(
                                "Found ${beacon.branchName}. Select it above to connect.",
                                "تم العثور على ${beacon.branchName}. اختره أعلاه للاتصال.",
                            )
                        } else {
                            manualProbeStatus = LocalText(
                                "A service responded, but it is not a Ukkera POS Master.",
                                "استجابت خدمة لكنها ليست الجهاز الرئيسي لـ Ukkera POS.",
                            )
                        }
                    }
                    is LanPairingClientResult.Pending -> {
                        manualProbeStatus = LocalText(
                            "Master is not accepting new devices yet. Open Pair New Device on Master first.",
                            "الجهاز الرئيسي لا يقبل أجهزة جديدة بعد. افتح إقران جهاز جديد على الرئيسي أولًا.",
                        )
                    }
                    is LanPairingClientResult.Failed -> {
                        manualProbeStatus = LocalText(
                            "Could not reach Master at $trimmed:$port. Check Wi-Fi and firewall.",
                            "تعذر الوصول إلى الرئيسي على \u2066$trimmed:$port\u2069. تحقق من الواي فاي وجدار الحماية.",
                        )
                    }
                }
                publishLocked()
            }
        }
    }

    override fun selectDiscoveredLanMaster(beacon: LocalLanPairingBeaconV1) {
        withSetupLock(gate) {
            if (retiring || view.locked || view.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING ||
                view.freshDevicePairing?.role != LocalSetupFreshDevicePairingRole.FRESH_TARGET) return@withSetupLock
            runCatching { lanDiscoveryScanner?.close() }
            lanDiscoveryScanner = null
            lanPairingInvite = beacon.toCourierInvite()
            lanPairingStatus = LocalText(
                "Connecting to ${beacon.branchName}...",
                "جارٍ الاتصال بفرع ${beacon.branchName}...",
            )
            lanPairingStatusCaution = false
            publishLocked()
        }
    }

    override fun submitClientEmployeeRegistration(
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: LocalEmployeeRolePreset,
        requestedActions: Set<SecurityAction>,
        sourceDeviceName: String,
    ) {
        val ownedPassword = password.copyOf()
        password.fill('\u0000')
        val cleanLogin = login.trim().lowercase()
        val cleanName = displayName.trim()
        if (cleanName.isBlank() || !Regex("[a-z][a-z0-9._-]{2,63}").matches(cleanLogin) || ownedPassword.size !in 4..256) {
            ownedPassword.fill('\u0000')
            withSetupLock(gate) {
                clientSelfRegError = LocalText(
                    "Enter a valid name, username (3+ lowercase letters/digits), and password (4+ characters).",
                    "أدخل اسمًا صحيحًا واسم مستخدم (3 أحرف صغيرة/أرقام على الأقل) وكلمة مرور (4 أحرف على الأقل).",
                )
                publishLocked()
            }
            return
        }
        val effectiveActions = requestedActions.ifEmpty { defaultActionsForRolePreset(requestedRole) }
        val requestId = DomainId.random()
        val connectedLanClient = withSetupLock(gate) {
            (lanAttachment as? LanClient)?.takeIf {
                !retiring && it.captured && it.status == LocalSetupLanStatus.CONNECTED
            }
        }
        PosDiag.info(
            component = "setup.self_reg",
            event = "submit_start",
            fields = mapOf(
                "requestId" to requestId.value,
                "role" to requestedRole.name,
                "mode" to if (connectedLanClient != null) "lan_client" else "local_master",
            ),
        )
        if (connectedLanClient != null) {
            var remoteJobRef: Job? = null
            val remoteJob = connectedLanClient.retainedScope.launch(start = CoroutineStart.LAZY) {
                val submitted = try {
                    connectedLanClient.value.submitRemoteEmployeeRegistration(
                        requestId = requestId,
                        displayName = cleanName,
                        login = cleanLogin,
                        password = ownedPassword,
                        requestedRole = requestedRole,
                        requestedActions = effectiveActions,
                        sourceDeviceName = sourceDeviceName.ifBlank { "Paired register" },
                    )
                } finally {
                    ownedPassword.fill('\u0000')
                }
                if (submitted == null) {
                    PosDiag.warn(
                        component = "setup.self_reg",
                        event = "submit_remote_returned_null",
                        fields = mapOf("requestId" to requestId.value, "role" to requestedRole.name),
                    )
                    withSetupLock(gate) {
                        if (!retiring && clientSelfRegPollJob === remoteJobRef) {
                            clientSelfRegStatus = null
                            clientSelfRegError = LocalText(
                                "Could not send registration to the Master right now. Check LAN connection and retry.",
                                "تعذّر إرسال طلب التسجيل إلى الجهاز الرئيسي الآن. تحقق من اتصال الشبكة المحلية وأعد المحاولة.",
                            )
                            publishLocked()
                        }
                    }
                    return@launch
                }
                if (submitted == LocalSelfRegistrationStatus.USERNAME_TAKEN) {
                    PosDiag.info(
                        component = "setup.self_reg",
                        event = "submit_remote_username_taken",
                        fields = mapOf("requestId" to requestId.value),
                    )
                    withSetupLock(gate) {
                        if (!retiring && clientSelfRegPollJob === remoteJobRef) {
                            clientSelfRegStatus = null
                            clientSelfRegError = DUPLICATE_USERNAME_TEXT
                            publishLocked()
                        }
                    }
                    return@launch
                }
                withSetupLock(gate) {
                    if (!retiring && clientSelfRegPollJob === remoteJobRef) {
                        clientSelfRegStatus = submitted
                        clientSelfRegError = null
                        publishLocked()
                    }
                }
                var currentStatus: LocalSelfRegistrationStatus = submitted
                while (currentStatus == LocalSelfRegistrationStatus.PENDING) {
                    delay(2_000L)
                    val polled = runCatching {
                        connectedLanClient.value.queryRemoteEmployeeRegistrationStatus(requestId)
                    }.getOrNull() ?: continue
                    if (polled != currentStatus) {
                        currentStatus = polled
                        withSetupLock(gate) {
                            if (!retiring && clientSelfRegPollJob === remoteJobRef) {
                                if (polled == LocalSelfRegistrationStatus.USERNAME_TAKEN) {
                                    clientSelfRegStatus = null
                                    clientSelfRegError = DUPLICATE_USERNAME_TEXT
                                } else {
                                    clientSelfRegStatus = polled
                                }
                                publishLocked()
                            }
                        }
                    }
                }
            }
            remoteJobRef = remoteJob
            remoteJob.invokeOnCompletion { ownedPassword.fill('\u0000') }
            val started = withSetupLock(gate) {
                if (retiring || lanAttachment !== connectedLanClient) {
                    false
                } else {
                    clientSelfRegPollJob?.cancel()
                    clientSelfRegPollJob = remoteJob
                    clientSelfRegStatus = LocalSelfRegistrationStatus.PENDING
                    clientSelfRegError = null
                    publishLocked()
                    remoteJob.start()
                    true
                }
            }
            if (!started) {
                ownedPassword.fill('\u0000')
                remoteJob.cancel()
            }
            return
        }
        val localClient = withSetupLock(gate) {
            if (retiring) null else (native as? Target)?.localClient?.takeIf { it.isCurrent() }
        }
        val loginId = runCatching { LocalLoginIdentifier(cleanLogin) }.getOrNull()
        if (localClient != null && loginId != null) {
            val handedOff = MutableStateFlow(false)
            var localJobRef: kotlinx.coroutines.Job? = null
            val localJob = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val takenInDb = runCatching { localClient.isEmployeeLoginTaken(loginId) }.getOrNull() == true
                    val now = elapsedOrNull()
                    withSetupLock(gate) {
                        if (retiring || clientSelfRegPollJob !== localJobRef) return@withSetupLock
                        clientSelfRegPollJob = null
                        pruneExpiredSelfRegistrationsLocked(now)
                        val duplicatePending = pendingSelfRegistrations.values.any {
                            it.view.status == LocalSelfRegistrationStatus.PENDING &&
                                it.view.login.equals(cleanLogin, ignoreCase = true)
                        }
                        if (takenInDb || duplicatePending) {
                            clientSelfRegStatus = null
                            clientSelfRegError = DUPLICATE_USERNAME_TEXT
                            publishLocked()
                            return@withSetupLock
                        }
                        val activePendingCount = pendingSelfRegistrations.values.count {
                            it.view.status == LocalSelfRegistrationStatus.PENDING
                        }
                        if (activePendingCount >= MAX_PENDING_SELF_REGISTRATIONS) {
                            clientSelfRegError = LocalText(
                                "Too many pending employee requests. Approve or reject an existing request first.",
                                "يوجد عدد كبير من طلبات تسجيل الموظفين المعلّقة. وافق على طلب حالي أو ارفضه أولاً.",
                            )
                            publishLocked()
                            return@withSetupLock
                        }
                        pendingSelfRegistrations[requestId] = PendingSelfRegistrationRecord(
                            view = LocalPendingEmployeeRegistrationView(
                                requestId = requestId,
                                login = cleanLogin,
                                displayName = cleanName,
                                requestedRole = requestedRole,
                                requestedActions = effectiveActions,
                                sourceDeviceName = sourceDeviceName.ifBlank { "Paired register" },
                                status = LocalSelfRegistrationStatus.PENDING,
                            ),
                            password = ownedPassword,
                            createdAtElapsedMillis = now,
                        )
                        handedOff.value = true
                        clientSelfRegStatus = LocalSelfRegistrationStatus.PENDING
                        clientSelfRegError = null
                        publishLocked()
                    }
                } finally {
                    if (!handedOff.value) ownedPassword.fill('\u0000')
                }
            }
            localJobRef = localJob
            localJob.invokeOnCompletion {
                if (!handedOff.value) ownedPassword.fill('\u0000')
            }
            val started = withSetupLock(gate) {
                if (retiring) {
                    false
                } else {
                    clientSelfRegPollJob?.cancel()
                    clientSelfRegPollJob = localJob
                    clientSelfRegError = null
                    publishLocked()
                    localJob.start()
                    true
                }
            }
            if (!started) {
                ownedPassword.fill('\u0000')
                localJob.cancel()
            }
            return
        }
        val now = elapsedOrNull()
        withSetupLock(gate) {
            pruneExpiredSelfRegistrationsLocked(now)
            val duplicatePending = pendingSelfRegistrations.values.any {
                it.view.status == LocalSelfRegistrationStatus.PENDING &&
                    it.view.login.equals(cleanLogin, ignoreCase = true)
            }
            if (duplicatePending) {
                ownedPassword.fill('\u0000')
                clientSelfRegStatus = null
                clientSelfRegError = DUPLICATE_USERNAME_TEXT
                publishLocked()
                return@withSetupLock
            }
            val activePendingCount = pendingSelfRegistrations.values.count {
                it.view.status == LocalSelfRegistrationStatus.PENDING
            }
            if (activePendingCount >= MAX_PENDING_SELF_REGISTRATIONS) {
                ownedPassword.fill('\u0000')
                clientSelfRegError = LocalText(
                    "Too many pending employee requests. Approve or reject an existing request first.",
                    "يوجد عدد كبير من طلبات تسجيل الموظفين المعلّقة. وافق على طلب حالي أو ارفضه أولاً.",
                )
                publishLocked()
                return@withSetupLock
            }
            pendingSelfRegistrations[requestId] = PendingSelfRegistrationRecord(
                view = LocalPendingEmployeeRegistrationView(
                    requestId = requestId,
                    login = cleanLogin,
                    displayName = cleanName,
                    requestedRole = requestedRole,
                    requestedActions = effectiveActions,
                    sourceDeviceName = sourceDeviceName.ifBlank { "Paired register" },
                    status = LocalSelfRegistrationStatus.PENDING,
                ),
                password = ownedPassword,
                createdAtElapsedMillis = now,
            )
            clientSelfRegStatus = LocalSelfRegistrationStatus.PENDING
            clientSelfRegError = null
            publishLocked()
        }
    }

    override fun refreshPendingEmployeeRegistrations() {
        withSetupLock(gate) { publishLocked() }
    }

    override fun clearClientEmployeeRegistration() {
        withSetupLock(gate) {
            if (clientSelfRegStatus == LocalSelfRegistrationStatus.REJECTED ||
                clientSelfRegStatus == LocalSelfRegistrationStatus.EXPIRED ||
                clientSelfRegStatus == LocalSelfRegistrationStatus.USERNAME_TAKEN ||
                clientSelfRegError != null
            ) {
                clientSelfRegStatus = null
                clientSelfRegError = null
                PosDiag.info("setup.self_reg", "client_registration_cleared")
                publishLocked()
            }
        }
    }

    override fun rejectPendingEmployeeRegistration(requestId: DomainId) {
        PosDiag.info("setup.self_reg", "pending_registration_rejected", correlationId = requestId.value)
        withSetupLock(gate) {
            val rec = pendingSelfRegistrations[requestId] ?: return@withSetupLock
            rec.clearSecret()
            rec.view = rec.view.copy(status = LocalSelfRegistrationStatus.REJECTED)
            if (rec.sourceDeviceId == null) clientSelfRegStatus = LocalSelfRegistrationStatus.REJECTED
            publishLocked()
        }
    }

    override fun approvePendingEmployeeRegistration(
        requestId: DomainId,
        approvedActions: Set<SecurityAction>,
    ) {
        val now = elapsedOrNull()
        val eligible = withSetupLock(gate) {
            pruneExpiredSelfRegistrationsLocked(now)
            val rec = pendingSelfRegistrations[requestId]
            rec != null && rec.password != null && rec.view.status == LocalSelfRegistrationStatus.PENDING &&
                hasHeadCustodyCachedLocked()
        }
        if (!eligible) {
            withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
            return
        }
        start(LocalSetupWork.ENROLLING_EMPLOYEE_ACCOUNT, EMPLOYEE_OPEN_PHASES) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            val headSecret = headCustody.readHeadSecretCopy()
            val recordAndPassword = withSetupLock(gate) {
                pruneExpiredSelfRegistrationsLocked(elapsedOrNull())
                val rec = pendingSelfRegistrations[requestId]
                val pw = rec?.password?.copyOf()
                if (rec != null && pw != null && rec.view.status == LocalSelfRegistrationStatus.PENDING) {
                    rec to pw
                } else {
                    pw?.fill('\u0000')
                    null
                }
            }
            if (headSecret == null || recordAndPassword == null) {
                if (headSecret == null) {
                    withSetupLock(gate) {
                        readQuickProfileCachedLocked()
                        cachedHasCustody = false
                        publishLocked()
                    }
                }
                headSecret?.fill('\u0000')
                recordAndPassword?.second?.fill('\u0000')
                throw OriginalRequired()
            }
            val (record, employeePassword) = recordAndPassword
            val finalActions = approvedActions.ifEmpty { record.view.requestedActions }
            operation(clear = {
                headSecret.fill('\u0000')
                employeePassword.fill('\u0000')
            }) {
                val material = target.context.materialAtOpen.coordinates
                val identity = LocalEmployeeSetupIntents.Identity(
                    material.installationId,
                    material.scope,
                    material.deviceId,
                    DomainId.random(),
                    DomainId.random(),
                )
                // Always observe the actual current admitted device set (Master + all paired Clients);
                // retry briefly if the native slot is busy rather than silently falling back to a
                // single-device set that would mismatch RoomSelfOwnedEmployeeEnrollments.prepare().
                var observedAdmitted = client.currentAdmittedDeviceIds()?.takeIf { identity.deviceId in it }
                var admittedRetries = 0
                while (observedAdmitted == null && admittedRetries < 8) {
                    delay(100L)
                    observedAdmitted = client.currentAdmittedDeviceIds()?.takeIf { identity.deviceId in it }
                    admittedRetries++
                }
                val admittedDevices = observedAdmitted ?: run {
                    PosDiag.warn(
                        component = "setup.self_reg",
                        event = "approve_admitted_devices_unavailable",
                        fields = mapOf("requestId" to requestId.value, "retries" to admittedRetries.toString()),
                    )
                    withSetupLock(gate) { problemLocked(LocalSetupProblem.BUSY) }
                    return@operation
                }
                val managerElevated = finalActions.contains(com.ukkera.pos.security.SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION) ||
                    finalActions.contains(com.ukkera.pos.security.SecurityAction.DEVICE_ADMINISTRATION) ||
                    finalActions.contains(com.ukkera.pos.security.SecurityAction.MASTER_LIFECYCLE)
                val account = buildEmployeeAccountProvisioning(
                    scope = material.scope,
                    actorId = identity.actorId,
                    admittedDeviceIds = admittedDevices,
                    login = record.view.login,
                    actions = finalActions,
                    ownerAccess = if (managerElevated) {
                        com.ukkera.pos.security.OwnerAccess.ANY_OWNER
                    } else {
                        com.ukkera.pos.security.OwnerAccess.OWN_ONLY
                    },
                    enableSelfApproval = managerElevated,
                )
                // Pre-check duplicate username BEFORE prepareEmployeeEnrollment so a duplicate
                // (including a race between two clients or an admin-created login) shows a clear
                // USERNAME_ALREADY_EXISTS message, clears the pending request cleanly, and informs
                // the polling Client to pick another username.
                if (client.isEmployeeLoginTaken(account.login) == true) {
                    PosDiag.info(
                        component = "setup.self_reg",
                        event = "approve_rejected_username_taken",
                        fields = mapOf("requestId" to requestId.value),
                    )
                    withSetupLock(gate) {
                        record.clearSecret()
                        record.view = record.view.copy(status = LocalSelfRegistrationStatus.USERNAME_TAKEN)
                        if (record.sourceDeviceId == null) {
                            clientSelfRegStatus = null
                            clientSelfRegError = DUPLICATE_USERNAME_TEXT
                        }
                        problemLocked(LocalSetupProblem.USERNAME_ALREADY_EXISTS)
                    }
                    return@operation
                }
                // Call native prepareEmployeeEnrollment BEFORE writing an irreversible incomplete
                // UI intent file so a clean prepare refusal (e.g. duplicate username or busy slot)
                // never strands LocalEmployeeSetupIntents in PREPARING or breaks INSTALLATION_RETAINED.
                val action = when (val prep = client.prepareEmployeeEnrollment(identity.requestId, account)) {
                    is LocalCompanyAuthorityResult.Value -> prep.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        val duplicateRace = prep.nativeReason != SelfOwnedInstallationFailureV1.BUSY &&
                            client.isEmployeeLoginTaken(account.login) == true
                        PosDiag.warn(
                            component = "setup.self_reg",
                            event = "approve_prepare_failed",
                            fields = mapOf(
                                "requestId" to requestId.value,
                                "reason" to prep.reason.name,
                                "duplicateRace" to duplicateRace.toString(),
                                "admittedCount" to admittedDevices.size.toString(),
                            ),
                        )
                        if (duplicateRace) {
                            withSetupLock(gate) {
                                record.clearSecret()
                                record.view = record.view.copy(status = LocalSelfRegistrationStatus.USERNAME_TAKEN)
                                if (record.sourceDeviceId == null) {
                                    clientSelfRegStatus = null
                                    clientSelfRegError = DUPLICATE_USERNAME_TEXT
                                }
                                problemLocked(LocalSetupProblem.USERNAME_ALREADY_EXISTS)
                            }
                            return@operation
                        }
                        val problem = if (prep.nativeReason == SelfOwnedInstallationFailureV1.BUSY) {
                            LocalSetupProblem.BUSY
                        } else {
                            LocalSetupProblem.INVALID_INPUT
                        }
                        withSetupLock(gate) { problemLocked(problem) }
                        return@operation
                    }
                }
                employeeSetupIntents.retainNativeOriginal(identity, action)
                employeeSetupIntents.markHeadAttempt(identity)
                when (val approved = client.approveEmployeeEnrollment(action, action.headLogin, headSecret)) {
                    is LocalCompanyAuthorityResult.Value -> Unit
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        PosDiag.warn("setup.self_reg", "approve_head_failed", fields = mapOf("requestId" to requestId.value, "reason" to approved.reason.name))
                        withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
                        return@operation
                    }
                }
                employeeSetupIntents.markPasswordAttempt(identity)
                when (val enrollResult = client.enrollApprovedEmployee(identity.requestId, employeePassword)) {
                    LocalEnrollmentResult.Created -> {
                        // Connect cohost employee intent journal when available (same-device Master+Register).
                        // Remote paired clients maintain their own client intent journal, and Master-only
                        // hosts may not have a cohost journal slot; never clobber READY -> ORIGINAL_UNRESOLVED
                        // after the authoritative employee account has already been created on the Master.
                        employeeSetupIntents.markJournalAttempt(identity)
                        val journalOk = try {
                            client.acquireEmployeeIntentJournal(
                                identity.requestId,
                                NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE,
                            )
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            PosDiag.warn("setup.self_reg", "approve_journal_error", error = e, fields = mapOf("requestId" to requestId.value))
                            false
                        }
                        if (!journalOk) {
                            PosDiag.info(
                                "setup.self_reg",
                                "approve_cohost_journal_skipped",
                                fields = mapOf(
                                    "requestId" to requestId.value,
                                    "remoteSource" to (record.sourceDeviceId != null).toString(),
                                ),
                            )
                        }
                        employeeSetupIntents.markComplete(identity)
                        withSetupLock(gate) {
                            record.clearSecret()
                            record.view = record.view.copy(
                                requestedActions = finalActions,
                                status = LocalSelfRegistrationStatus.APPROVED,
                            )
                            if (record.sourceDeviceId == null) {
                                clientSelfRegStatus = LocalSelfRegistrationStatus.APPROVED
                                clientSelfRegError = null
                            }
                            publishLocked()
                        }
                        PosDiag.info(
                            "setup.self_reg",
                            "approved",
                            fields = mapOf(
                                "requestId" to requestId.value,
                                "role" to record.view.requestedRole.name,
                                "cohostJournal" to journalOk.toString(),
                            ),
                        )
                    }
                    is LocalEnrollmentResult.Rejected -> {
                        employeeSetupIntents.markRejectedComplete(identity)
                        withSetupLock(gate) {
                            record.clearSecret()
                            record.view = record.view.copy(status = LocalSelfRegistrationStatus.REJECTED)
                            if (record.sourceDeviceId == null) {
                                clientSelfRegStatus = LocalSelfRegistrationStatus.REJECTED
                            }
                            publishLocked()
                        }
                        PosDiag.warn(
                            "setup.self_reg",
                            "rejected_by_master",
                            fields = mapOf(
                                "requestId" to requestId.value,
                                "problem" to enrollResult.problem.name,
                            ),
                        )
                    }
                    LocalEnrollmentResult.Unresolved -> {
                        PosDiag.warn("setup.self_reg", "approve_unresolved", fields = mapOf("requestId" to requestId.value))
                        withSetupLock(gate) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN) }
                    }
                }
            }
        }
    }

    override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) {
        start(LocalSetupWork.PREPARING_COMPANY, setOf(LocalSetupPhase.NEW_COMPANY_DETAILS)) {
            // Immutable bounded facts only, constructed after admission. No password is queued.
            val facts = LocalCompanyFoundingFactsV1(
                SelfOwnedCompanyFactsV1(input.companyName, input.installerName, input.installerLogin, input.protection),
                input.headName, input.headLogin, LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                LocalCompanyHeadPurposeV1.entries.toSet(),
            )
            operation {
                val owner = acquireProvisioner(originalOnly = false) ?: return@operation
                if (!continueWork()) return@operation
                // Selecting NEW does not overwrite a found original. Only the concrete native
                // Unenrolled observation on this explicitly selected route reaches prepare-new.
                when (val existing = owner.value.inspect()) {
                    LocalProvisionerInspection.Unenrolled -> {
                        if (continueWork()) when (val result = owner.value.companyAuthority.prepareNewCompanyAndHead(facts)) {
                            is LocalCompanyAuthorityResult.Value -> presentFounding(owner, result.value)
                            is LocalCompanyAuthorityResult.Unavailable -> authorityFailure(result)
                        }
                    }
                    else -> if (continueWork()) inspectCompany(owner, existing)
                }
            }
        }
    }

    override fun resumeOriginalCompany() {
        start(LocalSetupWork.RESUMING_ORIGINAL_COMPANY, setOf(LocalSetupPhase.ORIGINAL_COMPANY_PENDING)) {
            val owner = requireProvisioner()
            operation {
                // No caller facts, new IDs, password or missing-file flag. Native alone can
                // resume its retained exact key intents; uncertain STARTED intents stay held.
                when (val result = owner.value.companyAuthority.resumeOriginalCompanyAndHead()) {
                    is LocalCompanyAuthorityResult.Value -> presentFounding(owner, result.value)
                    is LocalCompanyAuthorityResult.Unavailable -> authorityFailure(result)
                }
            }
        }
    }

    override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
        try {
            start(LocalSetupWork.RETAINING_COMPANY, setOf(LocalSetupPhase.COMPANY_REVIEW)) {
                val owner = requireProvisioner()
                val action = requireNotNull(foundingAction)
                requireOriginal(view.companyReview?.reviewId == reviewId && !action.enrollmentRetained)
                require(installerSecret !== headSecret && installerSecret.size in 12..256 && headSecret.size in 12..256)
                val installer = installerSecret.copyOf()
                val head = try { headSecret.copyOf() } catch (failure: Throwable) { installer.fill('\u0000'); throw failure }
                try {
                    operation(clear = { installer.fill('\u0000'); head.fill('\u0000') }) {
                        // An unavailable/lost answer cannot leave a replacement-password button.
                        change { it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, companyReview = null) }
                        when (val result = owner.value.companyAuthority.completeNewCompanyAndHead(action, installer, head)) {
                            is LocalCompanyAuthorityResult.Value -> if (continueWork()) inspectCompany(owner)
                            is LocalCompanyAuthorityResult.Unavailable -> authorityFailure(result)
                        }
                    }
                } catch (failure: Throwable) { installer.fill('\u0000'); head.fill('\u0000'); throw failure }
            }
        } finally { installerSecret.fill('\u0000'); headSecret.fill('\u0000') }
    }

    override fun prepareOriginalBranch(branchName: String) {
        start(LocalSetupWork.PREPARING_BRANCH, setOf(LocalSetupPhase.COMPANY_RETAINED)) {
            val owner = requireProvisioner()
            val company = requireNotNull(view.company)
            val facts = SelfOwnedBranchFactsV1(company.rootFingerprint, branchName, company.protection)
            operation {
                when (val result = owner.value.prepareBranchWithEnrolledCompany(facts)) {
                    is LocalProvisionerPreparation.Prepared -> presentBranch(result.action, company)
                    is LocalProvisionerPreparation.Unavailable -> nativeFailure(result.reason)
                }
            }
        }
    }

    override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) {
        try {
            start(LocalSetupWork.RETAINING_PREPARATION, setOf(LocalSetupPhase.BRANCH_REVIEW)) {
                val owner = requireProvisioner()
                val action = requireNotNull(branchAction)
                requireOriginal(view.branchReview?.reviewId == reviewId)
                require(installerSecret.size in 12..256)
                val secret = installerSecret.copyOf()
                try {
                    operation(clear = { secret.fill('\u0000') }) {
                        change { it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED) }
                        when (val result = issueOriginalGrant(owner.value, action, secret)) {
                            is OriginalGrant.Retained -> presentPreparation(action, result.coordinates)
                            is OriginalGrant.Unresolved -> nativeFailure(result.reason)
                        }
                    }
                } catch (failure: Throwable) { secret.fill('\u0000'); throw failure }
            }
        } finally { installerSecret.fill('\u0000') }
    }

    override fun prepareOriginalNativeTarget() {
        start(LocalSetupWork.PREPARING_ORIGINAL_TARGET, setOf(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED)) {
            val owner = requireProvisioner()
            val action = requireNotNull(branchAction)
            val previouslyRetained = requireNotNull(retainedPreparation)
            operation {
                // Re-read only the positive original packet before handing ownership to P2.
                val packet = when (val result = recoverOriginalGrant(owner.value)) {
                    is OriginalGrant.Retained -> result
                    is OriginalGrant.Unresolved -> { nativeFailure(result.reason); return@operation }
                }
                requireOriginal(sameCoordinates(packet.coordinates, previouslyRetained) &&
                    sameCoordinates(packet.coordinates, requireNotNull(action.allocation)))
                if (!continueWork()) return@operation
                closeNativeOwner(owner) // ACTUAL awaited P1 close; not deny/cancel/health.
                if (!continueWork()) return@operation
                val target = acquireTarget(preparation = true) ?: return@operation
                if (!continueWork()) return@operation
                readNative(target, packet.coordinates, action.branchName)
            }
        }
    }

    override fun openOriginalFirstAccount() {
        start(LocalSetupWork.OPENING_ORIGINAL_INSTALLATION, FIRST_ACCOUNT_OPEN_PHASES) {
            // Plain setup entry is not lifecycle authority. An explicitly authenticated,
            // current-permission lifecycle action is the only path that may clear STOP.
            operation { openOriginalInstallation() }
        }
    }

    override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) {
        start(LocalSetupWork.REVIEWING_FIRST_ACCOUNT, setOf(LocalSetupPhase.FIRST_ACCOUNT_DETAILS)) {
            val target = requireTarget()
            val master = requireNotNull(target.master)
            val headLogin = requireNotNull(view.firstAccountHeadLogin)
            operation {
                val snapshot = master.prepareOriginalDefinition(input.account, input.authorityEpoch)
                target.definition = snapshot
                if (!continueWork()) return@operation
                change { it.copy(phase = LocalSetupPhase.FIRST_ACCOUNT_REVIEW,
                    definitionReview = LocalSetupDefinitionReview(DomainId.random(), snapshot, headLogin), problem = null) }
            }
        }
    }

    override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
        try {
            start(LocalSetupWork.INSTALLING_FIRST_ACCOUNT, setOf(LocalSetupPhase.FIRST_ACCOUNT_REVIEW)) {
                val target = requireTarget()
                val master = requireNotNull(target.master)
                val review = requireNotNull(view.definitionReview)
                requireOriginal(review.reviewId == reviewId && review.snapshot === target.definition)
                require(headSecret.size in 12..256 && employeePassword.size in 4..256)
                val head = headSecret.copyOf()
                var employee: CharArray? = null
                try {
                    val password = employeePassword.copyOf().also { employee = it }
                    operation(clear = { head.fill('\u0000'); password.fill('\u0000') }) {
                        // Detach the secret form immediately; the actual admitted job owns its
                        // private buffers through native approval, SQL settlement and ACK.
                        // Mark this Target lifetime as having invoked fresh installation so LAN Host
                        // start requires an explicit existing-original reopen through the full
                        // closed-scan operational startup path before serving remote LAN clients.
                        withSetupLock(gate) { target.installedInThisLifetime = true }
                        change { it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, definitionReview = null) }
                        presentInstallationResult(master.installOriginal(review.snapshot.definition, review.headLogin, head, password))
                    }
                } catch (failure: Throwable) { head.fill('\u0000'); employee?.fill('\u0000'); throw failure }
            }
        } finally { headSecret.fill('\u0000'); employeePassword.fill('\u0000') }
    }

    override fun resumeOriginalInstallationAcknowledgement() {
        start(LocalSetupWork.ACKNOWLEDGING_ORIGINAL_INSTALLATION, setOf(LocalSetupPhase.INSTALLATION_ACK_PENDING)) {
            val master = requireNotNull(requireTarget().master)
            operation { presentInstallationResult(master.resumeOriginalAcknowledgement()) }
        }
    }

    /**
     * Explicit current-authority intentional STOP. The protected lifecycle audit commits before
     * the existing STOP hint/close path is entered; a denied/unavailable action changes no
     * launch hint and closes nothing. The single cached physical retirement remains in
     * [requestRetirement].
     */
    override fun authenticateAndStopLocalMaster(login: String, password: CharArray) {
        try {
            start(LocalSetupWork.AUTHENTICATING_LOCAL_MASTER_STOP, STOP_LIFECYCLE_PHASES) {
                if (view.lifecycleStopPending) {
                    val owned = password.copyOf()
                    return@start operation(clear = { owned.fill('\u0000') }) {
                        recoverRetainedStop(LocalLoginIdentifier(login), owned)
                    }
                }
                val target = requireTarget()
                val master = target.master ?: throw OriginalRequired()
                requireOriginal(master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
                val coordinates = target.context.materialAtOpen.coordinates
                val owned = password.copyOf()
                operation(clear = { owned.fill('\u0000') }) {
                    if (lifecycleIntents == null) {
                        change { it.copy(problem = LocalSetupProblem.NATIVE_UNAVAILABLE) }; return@operation
                    }
                    val intent = try {
                        retainedLifecycleIntent(coordinates, LocalMasterLifecycleAction.STOP)
                    } catch (_: Throwable) {
                        fail(LocalSetupProblem.STATE_UNCERTAIN); return@operation
                    }
                    val result = master.authenticateAndApplyLifecycle(LocalLoginIdentifier(login), owned,
                        intent.request)
                    when (result) {
                        is LocalMasterLifecycleResult.Committed -> {
                            if (!matchesLifecycleReceipt(result.receipt, intent, coordinates)) {
                                change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }
                                return@operation
                            }
                            // The exact original/receipt binding must be forced before STOP.
                            try { retainStopBinding(coordinates, intent) } catch (_: Throwable) {
                                change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }
                                return@operation
                            }
                            // An ordinary disposal may already be draining this admitted job.
                            // Its cached close must still retain this committed STOP projection.
                            beginRetirement(authenticatedStop = intent)
                            // STOP is the terminal projection. Retire the request identity only
                            // after that durable record is actually observed.
                            if (launchRecord.read() == LocalMasterLaunchRecord.Read.Stopped) {
                                clearLifecycleIntent(lifecycleIntents, intent)
                            }
                        }
                        is LocalMasterLifecycleResult.Denied -> change {
                            it.copy(problem = lifecycleProblem(result.reason))
                        }
                        LocalMasterLifecycleResult.Busy -> change { it.copy(problem = LocalSetupProblem.BUSY) }
                        LocalMasterLifecycleResult.Unavailable -> change { it.copy(problem = LocalSetupProblem.NATIVE_UNAVAILABLE) }
                        LocalMasterLifecycleResult.StorageUncertain -> change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }
                    }
                }
            }
        } finally { password.fill('\u0000') }
    }

    /**
     * Explicit same-original RESUME from a durable STOP. It opens the real installation-only
     * native+Room owner, authenticates the current employee through that same protected
     * security, and commits the lifecycle audit before any RUN clear. Only a confirmed close
     * of that pre-start owner, a forced RUN write/readback and the normal all-coordinate native
     * checks may open the operational endpoint and publish its client. No endpoint is opened
     * merely to relabel it stopped, and crash before the RUN clear leaves STOP in force.
     */
    override fun authenticateAndResumeLocalMaster(login: String, password: CharArray) {
        try {
            start(LocalSetupWork.AUTHENTICATING_LOCAL_MASTER_RESUME, RESUME_LIFECYCLE_PHASES) {
                val owned = password.copyOf()
                operation(clear = { owned.fill('\u0000') }) {
                    if (launchRecord.read() != LocalMasterLaunchRecord.Read.Stopped) {
                        fail(LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE); return@operation
                    }
                    val owner = acquireTarget(preparation = false) ?: return@operation
                    if (!continueWork() || !readNative(owner)) return@operation
                    val coordinates = owner.context.materialAtOpen.coordinates
                    val stopBinding = try {
                        verifiedStopBinding(coordinates)
                    } catch (_: UnsupportedStopBinding) {
                        closeNativeOwner(owner)
                        if (continueWork()) lifecycleResumeFailure(LocalSetupProblem.STOP_BINDING_UNSUPPORTED)
                        return@operation
                    } catch (_: Throwable) {
                        closeNativeOwner(owner)
                        if (continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN)
                        return@operation
                    }
                    val intent = if (lifecycleIntents == null) null else try {
                        retainedLifecycleIntent(coordinates, LocalMasterLifecycleAction.RESUME)
                    } catch (_: Throwable) { null }
                    if (intent == null) {
                        closeNativeOwner(owner)
                        if (continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN)
                        return@operation
                    }
                    // Durable request identity/action/original binding is retained BEFORE the
                    // pre-start owner or authentication can produce any lifecycle side effect.
                    val opened = try {
                        services.openInstalledLifecycle(owner.context)
                    } catch (failure: Throwable) {
                        withSetupLock(gate) { owner.settleFailedLifecycleAttachment() }
                        throw failure
                    }
                    when (opened) {
                        is LocalSetupLifecycleOpenResult.Opened -> {
                            owner.attachLifecycle(opened.lifecycle)
                            retainNative(owner)
                        }
                        is LocalSetupLifecycleOpenResult.Unresolved -> {
                            withSetupLock(gate) { owner.settleFailedLifecycleAttachment() }
                            acquisitionFailure(opened.reason)
                            return@operation
                        }
                    }
                    if (!continueWork()) return@operation
                    val lifecycle = checkNotNull(owner.lifecycle)
                    val request = intent.request
                    val result = lifecycle.authenticateAndApplyLifecycle(LocalLoginIdentifier(login), owned, request)
                    when (result) {
                        is LocalMasterLifecycleResult.Committed -> {
                            val receipt = result.receipt
                            if (!matchesLifecycleReceipt(receipt, intent, coordinates)) {
                                closeNativeOwner(owner)
                                if (continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN)
                                return@operation
                            }
                            // A concurrent stop/clear change wins over this stale resume attempt.
                            if (launchRecord.read() != LocalMasterLaunchRecord.Read.Stopped) {
                                closeNativeOwner(owner)
                                if (continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN)
                                return@operation
                            }
                            // The pre-start owner must really close before RUN/operational start.
                            closeNativeOwner(owner)
                            if (!continueWork()) return@operation
                            try { launchRecord.retainRunning(coordinates) } catch (_: Exception) {
                                lifecycleResumeFailure(LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE); return@operation
                            }
                            val running = launchRecord.read()
                            if (running !is LocalMasterLaunchRecord.Read.Running || !running.matches(coordinates)) {
                                lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN); return@operation
                            }
                            // Clear the retained intent only after the forced RUN readback.
                            clearLifecycleIntent(lifecycleIntents, intent)
                            clearLifecycleIntent(stopBindingIntents, stopBinding)
                            change { it.copy(lifecycleStopped = false) }
                            if (!continueWork()) return@operation
                            openOriginalInstallation(keepPendingOwner = false, expectedLaunch = running)
                            if (!continueWork()) return@operation
                            val target = withSetupLock(gate) { native as? Target } ?: return@operation
                            val master = target.master ?: return@operation
                            val current = launchRecord.read()
                            if (master.mode.value != LocalMasterLifecycleMode.OPERATIONAL || target.localClient != null ||
                                current !is LocalMasterLaunchRecord.Read.Running ||
                                !current.matches(target.context.materialAtOpen.coordinates)) {
                                change { it.copy(problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD) }
                                return@operation
                            }
                            beforeClientHosting()
                            attachOriginalClient(target, master, LocalOriginalClientJournalAction.REOPEN_EXISTING,
                                automatic = true)
                        }
                        is LocalMasterLifecycleResult.Denied -> {
                            closeNativeOwner(owner)
                            if (continueWork()) lifecycleResumeFailure(lifecycleProblem(result.reason))
                        }
                        LocalMasterLifecycleResult.Busy -> {
                            closeNativeOwner(owner)
                            if (continueWork()) lifecycleResumeFailure(LocalSetupProblem.BUSY)
                        }
                        LocalMasterLifecycleResult.Unavailable -> {
                            closeNativeOwner(owner)
                            if (continueWork()) lifecycleResumeFailure(LocalSetupProblem.NATIVE_UNAVAILABLE)
                        }
                        LocalMasterLifecycleResult.StorageUncertain -> {
                            closeNativeOwner(owner)
                            if (continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN)
                        }
                    }
                }
            }
        } finally { password.fill('\u0000') }
    }

    private fun lifecycleProblem(reason: LocalMasterLifecycleDenial): LocalSetupProblem = when (reason) {
        LocalMasterLifecycleDenial.AUTHENTICATION_REFUSED -> LocalSetupProblem.AUTHENTICATION_REFUSED
        LocalMasterLifecycleDenial.NOT_AUTHORIZED -> LocalSetupProblem.ORIGINAL_ACTION_REQUIRED
        LocalMasterLifecycleDenial.WRONG_STATE -> LocalSetupProblem.RUNTIME_PUBLICATION_HELD
        LocalMasterLifecycleDenial.IDENTITY_CONFLICT -> LocalSetupProblem.STATE_UNCERTAIN
        LocalMasterLifecycleDenial.SERVICE_BUSY -> LocalSetupProblem.BUSY
    }

    private fun matchesLifecycleReceipt(receipt: LocalMasterLifecycleReceipt,
        intent: LocalMasterLifecycleIntent, coordinates: SelfOwnedAllocationCoordinatesV1): Boolean =
        intent.matches(coordinates, intent.request) && receipt.eventId == intent.request.requestId &&
            receipt.action == intent.request.action && receipt.installationId == coordinates.installationId &&
            receipt.coordinatesDigest == intent.coordinatesDigest && receipt.requestDigest == intent.requestDigest

    /** No fresh request ID, creating factory or operational endpoint is used in this path. */
    private suspend fun recoverRetainedStop(login: LocalLoginIdentifier, password: CharArray) {
        val store = lifecycleIntents ?: return pendingLifecycleStop(LocalSetupProblem.NATIVE_UNAVAILABLE)
        val read = try { readLifecycleStore(store) }
        catch (_: Throwable) { return pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN) }
        val intent = when (val retained = read) {
            is LocalMasterLifecycleIntentRead.Retained -> retained.intent
            else -> return pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN)
        }
        val running = launchRecord.read() as? LocalMasterLaunchRecord.Read.Running
            ?: return pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN)
        if (intent.request.action != LocalMasterLifecycleAction.STOP)
            return pendingLifecycleStop(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
        withSetupLock(gate) { native }?.let { closeNativeOwner(it) }
        if (!continueWork()) return
        val owner = acquireTarget(preparation = false) ?: return
        if (!continueWork() || !readNative(owner)) return
        val coordinates = owner.context.materialAtOpen.coordinates
        if (!running.matches(coordinates) || !intent.matches(coordinates, intent.request)) {
            closeNativeOwner(owner)
            pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN)
            return
        }
        val opened = try { services.openInstalledLifecycle(owner.context) }
        catch (failure: Throwable) {
            withSetupLock(gate) { owner.settleFailedLifecycleAttachment() }
            throw failure
        }
        when (opened) {
            is LocalSetupLifecycleOpenResult.Opened -> {
                owner.attachLifecycle(opened.lifecycle)
                retainNative(owner)
            }
            is LocalSetupLifecycleOpenResult.Unresolved -> {
                withSetupLock(gate) { owner.settleFailedLifecycleAttachment() }
                acquisitionFailure(opened.reason)
                return
            }
        }
        if (!continueWork()) return
        val result = checkNotNull(owner.lifecycle).authenticateAndApplyLifecycle(login, password, intent.request)
        if (result is LocalMasterLifecycleResult.Committed) {
            if (!matchesLifecycleReceipt(result.receipt, intent, coordinates) ||
                (launchRecord.read() as? LocalMasterLaunchRecord.Read.Running)?.matches(coordinates) != true) {
                closeNativeOwner(owner)
                pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN)
                return
            }
            try { retainStopBinding(coordinates, intent) }
            catch (_: Throwable) {
                closeNativeOwner(owner)
                pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN)
                return
            }
            beginRetirement(authenticatedStop = intent)
            if (launchRecord.read() == LocalMasterLaunchRecord.Read.Stopped) clearLifecycleIntent(store, intent)
            return
        }
        closeNativeOwner(owner)
        if (!continueWork()) return
        pendingLifecycleStop(when (result) {
            is LocalMasterLifecycleResult.Denied -> lifecycleProblem(result.reason)
            LocalMasterLifecycleResult.Busy -> LocalSetupProblem.BUSY
            LocalMasterLifecycleResult.Unavailable -> LocalSetupProblem.NATIVE_UNAVAILABLE
            LocalMasterLifecycleResult.StorageUncertain -> LocalSetupProblem.STATE_UNCERTAIN
            is LocalMasterLifecycleResult.Committed -> LocalSetupProblem.STATE_UNCERTAIN
        })
    }

    private fun pendingLifecycleStop(problem: LocalSetupProblem) = change {
        LocalSetupView(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, work = it.work,
            problem = problem, lifecycleStopPending = true)
    }

    /** Ordinary startup observes intent bytes; interrupted-write settlement is explicit only. */
    private fun lifecycleAllowsStartup(coordinates: SelfOwnedAllocationCoordinatesV1): Boolean {
        val store = lifecycleIntents ?: return true
        val read = try { store.read() } catch (_: Throwable) { LocalMasterLifecycleIntentRead.Unresolved }
        if (read == LocalMasterLifecycleIntentRead.Absent) return true
        if (read is LocalMasterLifecycleIntentRead.Retained &&
            read.intent.matches(coordinates, read.intent.request) &&
            read.intent.request.action == LocalMasterLifecycleAction.RESUME &&
            (launchRecord.read() as? LocalMasterLaunchRecord.Read.Running)?.matches(coordinates) == true) {
            // A forced matching RUN is already the terminal projection of this exact request.
            clearLifecycleIntent(store, read.intent)
            return true
        }
        pendingLifecycleStop(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
        return false
    }

    /** A failed resume attempt exposes only the still-durable STOP posture, never a RUN claim. */
    private fun lifecycleResumeFailure(problem: LocalSetupProblem) = change {
        LocalSetupView(work = it.work, locked = it.locked, problem = problem, lifecycleStopped = true)
    }

    /**
     * Reads the retained request identity before any auth/dispatch. It reuses the exact same
     * ID/action/original binding after process loss; a stale intent is cleared only when its
     * own terminal launch projection is already durable. Foreign, malformed or unresolved
     * records throw and therefore dispatch nothing.
     */
    private fun readLifecycleStore(store: LocalMasterLifecycleIntentStore): LocalMasterLifecycleIntentRead =
        when (val read = store.read()) {
            LocalMasterLifecycleIntentRead.Unresolved -> store.settleInterruptedWrite()
            else -> read
        }

    private fun retainedLifecycleIntent(coordinates: SelfOwnedAllocationCoordinatesV1,
        action: LocalMasterLifecycleAction): LocalMasterLifecycleIntent {
        val store = checkNotNull(lifecycleIntents) { "Lifecycle intent storage is unavailable" }
        val retained = when (val read = readLifecycleStore(store)) {
            is LocalMasterLifecycleIntentRead.Retained -> read.intent
            LocalMasterLifecycleIntentRead.Absent -> null
            LocalMasterLifecycleIntentRead.Unresolved -> error("Lifecycle intent is unresolved")
        }
        if (retained != null) {
            check(retained.matches(coordinates, retained.request)) {
                "The retained lifecycle intent is not bound to this original"
            }
            val projection = launchRecord.read()
            val terminal = when (retained.request.action) {
                LocalMasterLifecycleAction.STOP -> projection == LocalMasterLaunchRecord.Read.Stopped
                LocalMasterLifecycleAction.RESUME ->
                    projection is LocalMasterLaunchRecord.Read.Running &&
                        retained.installationId == coordinates.installationId &&
                        projection.matches(coordinates)
            }
            if (terminal) {
                store.clear()
            } else {
                check(retained.request.action == action) {
                    "A different lifecycle intent is already retained"
                }
                return retained
            }
        }
        val fresh = LocalMasterLifecycleIntent.create(coordinates,
            LocalMasterLifecycleRequest(DomainId.random(), action))
        return store.retain(fresh)
    }

    /** Retirement is attempted only after the caller observed the terminal launch projection. */
    private fun clearLifecycleIntent(store: LocalMasterLifecycleIntentStore?,
        retained: LocalMasterLifecycleIntent) {
        if (store == null) return
        try {
            val current = readLifecycleStore(store)
            if (current is LocalMasterLifecycleIntentRead.Retained &&
                current.intent.request.requestId == retained.request.requestId &&
                current.intent.request.action == retained.request.action &&
                current.intent.requestDigest == retained.requestDigest) {
                store.clear()
            }
        } catch (_: Throwable) {
            // The launch projection is already terminal. A retained record is reconciled only
            // after re-observing that same projection, never cleared on an uncertain read.
        }
    }

    /**
     * Persist the exact STOP receipt/original binding before the launch STOP is allowed to be
     * written. A different prior binding is retired only when RUN is already the durable
     * projection (its STOP is no longer active).
     */
    private fun retainStopBinding(coordinates: SelfOwnedAllocationCoordinatesV1,
        intent: LocalMasterLifecycleIntent): LocalMasterLifecycleIntent {
        val store = checkNotNull(stopBindingIntents) { "STOP binding storage is unavailable" }
        check(intent.request.action == LocalMasterLifecycleAction.STOP &&
            intent.matches(coordinates, intent.request)) { "STOP binding intent differs from this original" }
        val retained = when (val read = readLifecycleStore(store)) {
            is LocalMasterLifecycleIntentRead.Retained -> read.intent
            LocalMasterLifecycleIntentRead.Absent -> null
            LocalMasterLifecycleIntentRead.Unresolved -> error("STOP binding is unresolved")
        }
        if (retained != null) {
            check(retained.request.action == LocalMasterLifecycleAction.STOP &&
                retained.matches(coordinates, retained.request)) { "STOP binding differs from this original" }
            if (retained.request.requestId == intent.request.requestId &&
                retained.requestDigest == intent.requestDigest) return retained
            val running = launchRecord.read()
            check(running is LocalMasterLaunchRecord.Read.Running && running.matches(coordinates)) {
                "A different STOP binding is retained without a matching RUN projection"
            }
            store.clear()
        }
        return store.retain(intent)
    }

    /**
     * Verify the exact STOP binding before any pre-start authentication. An old STOP record
     * without this binding is explicitly unsupported, never treated as a same-original grant.
     */
    private fun verifiedStopBinding(coordinates: SelfOwnedAllocationCoordinatesV1): LocalMasterLifecycleIntent {
        val store = checkNotNull(stopBindingIntents) { "STOP binding storage is unavailable" }
        val retained = when (val read = readLifecycleStore(store)) {
            is LocalMasterLifecycleIntentRead.Retained -> read.intent
            LocalMasterLifecycleIntentRead.Absent -> throw UnsupportedStopBinding()
            LocalMasterLifecycleIntentRead.Unresolved -> error("STOP binding is unresolved")
        }
        check(retained.request.action == LocalMasterLifecycleAction.STOP &&
            retained.matches(coordinates, retained.request) &&
            retained.installationId == coordinates.installationId) { "STOP binding differs from this original" }
        return retained
    }

    private class UnsupportedStopBinding : RuntimeException()

    // One backup service per coordinator lifetime, so every backup/verify/restore on this
    // platform vault is serialized by its single mutex. Guarded by [gate].
    private var masterBackupService: MasterStateBackupService? = null

    private fun masterBackupService(backups: LocalSetupMasterBackups): MasterStateBackupService = withSetupLock(gate) {
        masterBackupService ?: MasterStateBackupService(
            configuration = backups.configuration,
            // Late-bound: only the CURRENT operational Master of this coordinator captures.
            source = MasterStateSnapshotSource {
                backups.capture(checkNotNull(operationalBackupMaster()) { "No operational Master" })
            },
            custody = backups.keys,
            vault = backups.vault,
            authority = MasterRestoreAuthority { approval, _, installationId -> restoreApprovalHolds(approval, installationId) },
        ).also { masterBackupService = it }
    }

    private fun operationalBackupMaster(): LocalSetupMaster? = withSetupLock(gate) {
        if (retiring) null else (native as? Target)?.master?.takeIf { it.mode.value == LocalMasterLifecycleMode.OPERATIONAL }
    }

    /**
     * Restore approval = the durable, exactly bound authenticated current-authority STOP
     * (MASTER_LIFECYCLE, Master-enforced and audited) of the same installation, re-read from
     * storage at the moment of restore while the launch projection is still STOPPED. A cached
     * approval object, UI state or an absent/legacy binding never approves.
     */
    private fun restoreApprovalHolds(approval: MasterRestoreApproval, installationId: DomainId): Boolean {
        if (withSetupLock(gate) { retiring || native != null }) return false
        if (launchRecord.read() != LocalMasterLaunchRecord.Read.Stopped) return false
        val store = stopBindingIntents ?: return false
        val binding = (readLifecycleStore(store) as? LocalMasterLifecycleIntentRead.Retained)?.intent ?: return false
        return binding.request.action == LocalMasterLifecycleAction.STOP &&
            binding.request.requestId == approval.approvalId &&
            binding.installationId == approval.installationId && binding.installationId == installationId
    }

    private suspend fun publishMasterBackups(service: MasterStateBackupService,
        outcome: LocalSetupMasterBackupOutcome? = null, outcomeBackupId: DomainId? = null, reason: String? = null) {
        val report = service.verifyChain()
        val entries = report.entries.map {
            LocalSetupMasterBackupEntry(it.backupId, it.sequence, it.createdAtEpochMillis,
                it.trigger == MasterBackupTrigger.SCHEDULED, it.schemaVersion, it.snapshotBytes)
        }
        change { it.copy(masterBackups = LocalSetupMasterBackupView(entries, report.intact, outcome, outcomeBackupId, reason)) }
    }

    override fun refreshMasterBackups() {
        start(LocalSetupWork.READING_MASTER_BACKUPS, STOP_LIFECYCLE_PHASES) {
            val backups = services.masterBackups ?: throw OriginalRequired()
            operation { publishMasterBackups(masterBackupService(backups)) }
        }
    }

    override fun createMasterBackup() {
        start(LocalSetupWork.CREATING_MASTER_BACKUP, STOP_LIFECYCLE_PHASES) {
            val backups = services.masterBackups ?: throw OriginalRequired()
            val master = requireTarget().master ?: throw OriginalRequired()
            requireOriginal(master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
            operation {
                val service = masterBackupService(backups)
                when (val outcome = service.createBackup(MasterBackupTrigger.ON_DEMAND)) {
                    is MasterBackupOutcome.Created -> publishMasterBackups(service, LocalSetupMasterBackupOutcome.CREATED,
                        outcome.entry.backupId, if (outcome.retentionCompleted) null else "RETENTION_INCOMPLETE")
                    MasterBackupOutcome.NotDue -> publishMasterBackups(service, LocalSetupMasterBackupOutcome.NOT_DUE)
                    is MasterBackupOutcome.Failed -> publishMasterBackups(service,
                        LocalSetupMasterBackupOutcome.CREATE_FAILED, reason = outcome.failure.name)
                }
            }
        }
    }

    override fun verifyMasterBackup(backupId: DomainId) {
        start(LocalSetupWork.VERIFYING_MASTER_BACKUP, STOP_LIFECYCLE_PHASES) {
            val backups = services.masterBackups ?: throw OriginalRequired()
            operation {
                val service = masterBackupService(backups)
                when (val result = service.verifyBackup(backupId)) {
                    is MasterBackupVerification.Verified ->
                        publishMasterBackups(service, LocalSetupMasterBackupOutcome.VERIFIED, backupId)
                    is MasterBackupVerification.Refused -> publishMasterBackups(service,
                        LocalSetupMasterBackupOutcome.VERIFY_REFUSED, backupId, result.failure.name)
                }
            }
        }
    }

    override fun restoreMasterBackup(backupId: DomainId) {
        start(LocalSetupWork.RESTORING_MASTER_BACKUP, RESUME_LIFECYCLE_PHASES) {
            val backups = services.masterBackups ?: throw OriginalRequired()
            requireOriginal(native == null)
            operation {
                val service = masterBackupService(backups)
                if (launchRecord.read() != LocalMasterLaunchRecord.Read.Stopped) {
                    publishMasterBackups(service, LocalSetupMasterBackupOutcome.RESTORE_REFUSED, backupId,
                        MasterRestoreRefusal.APPROVAL_REQUIRED.name)
                    return@operation
                }
                val binding = stopBindingIntents?.let { store ->
                    (readLifecycleStore(store) as? LocalMasterLifecycleIntentRead.Retained)?.intent
                }?.takeIf { it.request.action == LocalMasterLifecycleAction.STOP }
                if (binding == null) {
                    publishMasterBackups(service, LocalSetupMasterBackupOutcome.RESTORE_REFUSED, backupId,
                        MasterRestoreRefusal.APPROVAL_REQUIRED.name)
                    return@operation
                }
                val approval = MasterRestoreApproval(binding.request.requestId, binding.installationId)
                val anchorResolver = MasterRestoreAnchorResolver(
                    service = service,
                    custody = backups.keys,
                    expectedScope = binding.scope,
                    expectedInstallationId = binding.installationId,
                )
                val recordedRestore = MasterRecordedRestoreMigrationCoordinator(
                    service = service,
                    anchorResolver = anchorResolver,
                    targetSchemaVersion = backups.targetSchemaVersion,
                    supportedSourceSchemas = backups.configuration.supportedRestoreSchemas,
                    clock = { Clock.System.now().toEpochMilliseconds() },
                )
                when (val outcome = recordedRestore.restoreAndMigrate(
                    backupId = backupId,
                    approval = approval,
                    target = backups.restoreTarget,
                    migrationRunner = backups.migrationRunner,
                )) {
                    is MasterRecordedRestoreOutcome.HeldAndRecorded -> publishMasterBackups(service,
                        LocalSetupMasterBackupOutcome.RESTORE_HELD, backupId)
                    is MasterRecordedRestoreOutcome.Refused -> publishMasterBackups(service,
                        LocalSetupMasterBackupOutcome.RESTORE_REFUSED, backupId, outcome.reason.name)
                    is MasterRecordedRestoreOutcome.Quarantined -> publishMasterBackups(service,
                        LocalSetupMasterBackupOutcome.RESTORE_QUARANTINED, backupId, outcome.reason.name)
                }
            }
        }
    }

    /**
     * Host timer entry: creates a SCHEDULED backup through the current operational Master only
     * when the newest archive is older than the configured interval. Returns the raw outcome;
     * no Master, presentation lock or authority state is changed. Null when unavailable.
     */
    public suspend fun runScheduledMasterBackup(): MasterBackupOutcome? {
        val backups = services.masterBackups ?: return null
        if (operationalBackupMaster() == null) return null
        val service = masterBackupService(backups)
        val outcome = service.runScheduledIfDue()
        if (outcome !is MasterBackupOutcome.NotDue && !withSetupLock(gate) { view.locked }) {
            try {
                publishMasterBackups(service, when (outcome) {
                    is MasterBackupOutcome.Created -> LocalSetupMasterBackupOutcome.CREATED
                    else -> LocalSetupMasterBackupOutcome.CREATE_FAILED
                }, (outcome as? MasterBackupOutcome.Created)?.entry?.backupId, (outcome as? MasterBackupOutcome.Failed)?.failure?.name)
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (_: Exception) { }
        }
        return outcome
    }

    private var storageMaintenanceScheduler: LocalStorageMaintenanceSchedulerV1? = null

    private fun maintenanceScheduler(): LocalStorageMaintenanceSchedulerV1 = withSetupLock(gate) {
        storageMaintenanceScheduler ?: LocalStorageMaintenanceSchedulerV1(
            operationalMaster = ::operationalBackupMaster,
            backupServiceProvider = { services.masterBackups?.let(::masterBackupService) },
            compactedArchivesProvider = { services.masterBackups?.compactedArchives },
            clientArchivePruner = services.clientArchivePruner,
        ).also { storageMaintenanceScheduler = it }
    }

    private fun publishStorageMaintenance(report: LocalStorageMaintenanceRunReportV1) {
        val status = report.masterStatus
        val backup = report.backupProof
        val masterOutcome = report.masterCompactionOutcome
        val clientOutcome = report.clientArchiveOutcome
        val outcome = when {
            masterOutcome is com.ukkera.pos.database.LocalMasterCompactionOutcomeV1.Compacted ->
                LocalSetupMaintenanceOutcome.COMPACTED
            masterOutcome is com.ukkera.pos.database.LocalMasterCompactionOutcomeV1.NothingEligible ->
                LocalSetupMaintenanceOutcome.NOTHING_ELIGIBLE
            masterOutcome is com.ukkera.pos.database.LocalMasterCompactionOutcomeV1.Refused ->
                LocalSetupMaintenanceOutcome.REFUSED
            masterOutcome is com.ukkera.pos.database.LocalMasterCompactionOutcomeV1.Busy ->
                LocalSetupMaintenanceOutcome.BUSY
            masterOutcome is com.ukkera.pos.database.LocalMasterCompactionOutcomeV1.Unavailable ->
                LocalSetupMaintenanceOutcome.UNAVAILABLE
            clientOutcome is LocalClientArchivePruneOutcomeV1.Pruned ->
                LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_PRUNED
            clientOutcome is LocalClientArchivePruneOutcomeV1.NothingEligible ->
                LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_NOTHING_ELIGIBLE
            clientOutcome is LocalClientArchivePruneOutcomeV1.Unavailable ->
                LocalSetupMaintenanceOutcome.UNAVAILABLE
            report.skipped == LocalStorageMaintenanceSkipReason.BUSY ->
                LocalSetupMaintenanceOutcome.BUSY
            report.skipped == LocalStorageMaintenanceSkipReason.MASTER_NOT_OPERATIONAL ->
                LocalSetupMaintenanceOutcome.UNAVAILABLE
            else -> LocalSetupMaintenanceOutcome.INSPECTED
        }
        val reason = when {
            masterOutcome is com.ukkera.pos.database.LocalMasterCompactionOutcomeV1.Refused -> masterOutcome.reason
            clientOutcome is LocalClientArchivePruneOutcomeV1.Unavailable -> "CLIENT_ARCHIVE_PRUNER_UNAVAILABLE"
            else -> report.skipped?.name
        }
        val compactedOps = (masterOutcome as? com.ukkera.pos.database.LocalMasterCompactionOutcomeV1.Compacted)?.compactedOperationCount
        val prunedSegs = (clientOutcome as? LocalClientArchivePruneOutcomeV1.Pruned)?.prunedSegmentCount
        val reclaimedBytes = (clientOutcome as? LocalClientArchivePruneOutcomeV1.Pruned)?.reclaimedBytes
        val clientPruneSupported = services.clientArchivePruner != null
        change {
            it.copy(
                storageMaintenance = LocalSetupMaintenanceView(
                    retentionDays = status?.retentionDays ?: maintenanceScheduler().config.retentionDays,
                    minimumCursorLagPositions = status?.minimumCursorLagPositions ?: maintenanceScheduler().config.minimumCursorLagPositions,
                    minimumCursorLagBytes = status?.minimumCursorLagBytes ?: maintenanceScheduler().config.minimumCursorLagBytes,
                    backupChainIntact = backup?.backupChainIntact,
                    backupCount = backup?.backupCount ?: 0,
                    headSequence = status?.headSequence,
                    effectiveProtectedFloor = status?.effectiveProtectedFloor,
                    eligibleOperationCount = status?.eligibleOperationCount ?: 0L,
                    eligibleRawBytes = status?.eligibleRawBytes ?: 0L,
                    hasActiveHolds = status?.hasActiveHolds ?: false,
                    openOperationalRecordCount = (status?.openReservationCount ?: 0) + (status?.openOrderOrCollectionCount ?: 0),
                    lastRunEpochMillis = report.ranAtEpochMillis,
                    lastRunScheduled = report.trigger == LocalStorageMaintenanceTrigger.SCHEDULED_IDLE,
                    outcome = outcome,
                    reason = reason,
                    compactedOperations = compactedOps,
                    prunedClientSegments = prunedSegs,
                    reclaimedClientBytes = reclaimedBytes,
                    clientArchivePruneSupported = clientPruneSupported,
                ),
            )
        }
    }

    override fun refreshStorageMaintenance() {
        start(LocalSetupWork.READING_STORAGE_MAINTENANCE, STOP_LIFECYCLE_PHASES) {
            operation { publishStorageMaintenance(maintenanceScheduler().inspectStatus()) }
        }
    }

    override fun runStorageCompactionNow() {
        start(LocalSetupWork.RUNNING_STORAGE_COMPACTION, STOP_LIFECYCLE_PHASES) {
            operation {
                val report = maintenanceScheduler().runMaintenance(
                    trigger = LocalStorageMaintenanceTrigger.ON_DEMAND,
                    runMasterCompaction = true,
                    runClientArchivePrune = false,
                )
                publishStorageMaintenance(report)
            }
        }
    }

    override fun pruneClientArchiveNow() {
        start(LocalSetupWork.PRUNING_CLIENT_ARCHIVE, STOP_LIFECYCLE_PHASES) {
            operation { publishStorageMaintenance(maintenanceScheduler().pruneClientArchiveOnly()) }
        }
    }

    /**
     * Host idle timer entry: runs safe automatic 90-day backup-gated Master compaction and >90-day
     * client archive pruning ONLY when the Master is operational, idle, due, and backed by an
     * intact verified encrypted backup chain (#730 / Decision #6).
     */
    public suspend fun runScheduledStorageMaintenance(): LocalStorageMaintenanceRunReportV1? {
        if (operationalBackupMaster() == null && services.clientArchivePruner == null) return null
        val report = maintenanceScheduler().runMaintenance(LocalStorageMaintenanceTrigger.SCHEDULED_IDLE)
        if (report.skipped != LocalStorageMaintenanceSkipReason.NOT_DUE && !withSetupLock(gate) { view.locked }) {
            try { publishStorageMaintenance(report) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { }
        }
        return report
    }

    override fun enrollOriginalLocalClient(): Unit = connectOriginalClient(LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT)
    override fun continueOriginalLocalClientEnrollment(): Unit = connectOriginalClient(LocalOriginalClientJournalAction.CONTINUE_FIRST_CLIENT)
    override fun reconnectOriginalLocalClient(): Unit = connectOriginalClient(LocalOriginalClientJournalAction.REOPEN_EXISTING)
    override fun recoverOriginalLocalClientWrites(): Unit = connectOriginalClient(LocalOriginalClientJournalAction.RECOVER_PENDING_WRITES)

    /** App reopening is a trigger, never permission to install, promote, unlock or sign in. */
    public fun reopenRetainedMaster(): Unit = reopenRetainedRoles(allowMaster = true)

    /** The desktop UI may reopen its Client only; it never starts a Master service. */
    public fun reopenRetainedLanClient(): Unit = reopenRetainedRoles(allowMaster = false)

    private fun reopenRetainedRoles(allowMaster: Boolean) {
        withSetupLock(gate) {
            if (automaticReopenAttempted || retiring || active != null || native != null ||
                view.phase != LocalSetupPhase.CHOOSE_ROUTE) return
            automaticReopenAttempted = true // One attempt per owner; no automatic retry loop.
        }
        start(LocalSetupWork.OPENING_ORIGINAL_INSTALLATION, setOf(LocalSetupPhase.CHOOSE_ROUTE), allowLocked = true) {
            operation {
                val lan = lanLaunchRecord?.read() ?: LocalLanLaunchRecord.Read.Absent
                when (val retained = launchRecord.read()) {
                    LocalMasterLaunchRecord.Read.Absent -> when (lan) {
                        is LocalLanLaunchRecord.Read.Client -> reopenOriginalLanClient(lan)
                        is LocalLanLaunchRecord.Read.Host, LocalLanLaunchRecord.Read.Unresolved -> change {
                            it.copy(problem = LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE)
                        }
                        else -> Unit // No native acquisition without an existing-only startup intent.
                    }
                    LocalMasterLaunchRecord.Read.Stopped -> change {
                        it.copy(problem = LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED, lifecycleStopped = true)
                    }
                    LocalMasterLaunchRecord.Read.Unresolved -> change {
                        it.copy(problem = LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE, lifecycleStopped = false)
                    }
                    is LocalMasterLaunchRecord.Read.Running -> {
                        if (!allowMaster) return@operation
                        PosDiag.info("setup.reopen", "reopen_retained_master_start")
                        lockPresentation() // Backend startup does not unlock private setup or employee UI.
                        openOriginalInstallation(expectedLaunch = retained)
                        if (!continueWork()) return@operation
                        val target = withSetupLock(gate) { native as? Target } ?: return@operation
                        val master = target.master ?: return@operation
                        if (master.mode.value != LocalMasterLifecycleMode.OPERATIONAL ||
                            target.localClient != null || !retained.matches(target.context.materialAtOpen.coordinates)) return@operation
                        if (lan !is LocalLanLaunchRecord.Read.Host || lan.cohost) {
                            beforeClientHosting()
                            attachOriginalClient(target, master, LocalOriginalClientJournalAction.REOPEN_EXISTING,
                                automatic = true)
                        }
                        if (!continueWork()) return@operation
                        when (lan) {
                            is LocalLanLaunchRecord.Read.Host -> {
                                requireOriginal(lan.matches(target.context.materialAtOpen.coordinates))
                                // If the machine's DHCP LAN IP changed across reboot, fall back cleanly
                                // to the current active private LAN adapter rather than leaving LAN dead.
                                val currentNets = runCatching { services.observeLanNetworks() }.getOrDefault(emptyList())
                                val savedAddressPresent = currentNets.any { it.localAddress == lan.settings.lan.localAddress }
                                val hostSettings = if (savedAddressPresent || currentNets.isEmpty()) {
                                    lan.settings
                                } else {
                                    val fallback = currentNets.firstOrNull {
                                        !it.localAddress.startsWith("127.") &&
                                            !it.localAddress.startsWith("169.254.") &&
                                            LocalLanPairingInviteV1.isAllowedLanInviteHost(it.localAddress)
                                    } ?: currentNets.firstOrNull()
                                    if (fallback != null) {
                                        PosDiag.info(
                                            component = "setup.reopen",
                                            event = "lan_host_ip_adapted",
                                            fields = mapOf("previous" to lan.settings.lan.localAddress, "current" to fallback.localAddress),
                                        )
                                        LocalSetupLanSettings.from(
                                            LocalSetupLanInput(
                                                allowedSubnets = listOf(fallback.subnet),
                                                interfaceName = fallback.interfaceName,
                                                localAddress = fallback.localAddress,
                                                listenPort = lan.settings.lan.listenPort,
                                                advertiseHost = lan.settings.advertiseHost,
                                            ),
                                        )
                                    } else {
                                        lan.settings
                                    }
                                }
                                prepareLanHost(hostSettings, automatic = true).execute()
                            }
                            is LocalLanLaunchRecord.Read.Client, LocalLanLaunchRecord.Read.Unresolved -> change {
                                it.copy(problem = LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE)
                            }
                            else -> Unit
                        }
                        PosDiag.info(
                            component = "setup.reopen",
                            event = "reopen_retained_master_done",
                            fields = mapOf(
                                "phase" to view.phase.name,
                                "clientConnected" to view.localClientConnected.toString(),
                                "lanStatus" to view.lan.status.name,
                                "problem" to (view.problem?.name ?: "none"),
                            ),
                        )
                    }
                }
            }
        }
    }

    private suspend fun reopenOriginalLanClient(retained: LocalLanLaunchRecord.Read.Client) {
        lockPresentation()
        // A missing UI intent is not permission to prepare a target or enroll a journal.
        val saved = requireFreshPairingJournal().target() ?: throw OriginalRequired()
        val original = LocalSetupFreshDeviceTargetOriginal()
        original.retainRecord(saved)
        withSetupLock(gate) {
            requireOriginal(!retiring && native == null && freshTargetOriginal == null)
            freshTargetOriginal = original
        }
        presentFreshTarget(original, LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE)
        val owner = acquireFreshTarget(original, null) ?: return
        if (!freshTargetCurrent(owner, original) || !readFreshTarget(owner, original)) return
        requireOriginal(original.responseActionId == retained.originalPairingActionId &&
            original.verifiedMaster?.originalPairingActionId == retained.originalPairingActionId)
        prepareLanClient(retained.settings, retained.endpoint, automatic = true).execute()
    }

    private fun connectOriginalClient(action: LocalOriginalClientJournalAction) {
        start(LocalSetupWork.CONNECTING_ORIGINAL_LOCAL_CLIENT, setOf(LocalSetupPhase.INSTALLATION_RETAINED)) {
            val target = requireTarget()
            val master = requireNotNull(target.master)
            requireOriginal(target.localClient == null && master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
            beforeClientHosting() // While the explicit visible UI request is being admitted.
            operation { attachOriginalClient(target, master, action, automatic = false) }
        }
    }

    private suspend fun attachOriginalClient(target: Target, master: LocalSetupMaster,
        action: LocalOriginalClientJournalAction, automatic: Boolean) {
        val admissionRefusal = withSetupLock(gate) {
            requireOriginal(!retiring && native === target && !acquisitionCloseUnobserved)
            val problem = launchProblem(launchRecord.read(), target.context.materialAtOpen.coordinates,
                allowAbsent = !automatic)
            if (problem != null) return@withSetupLock problem
            target.beginClientAttachment()
            acquisitionCloseUnobserved = true
            null
        }
        if (admissionRefusal != null) {
            refuseLaunch(admissionRefusal)
            return
        }
        // A throw settles this call but not native custody: a partial native Client may exist
        // while no public handle was returned. Record the settled-unknown state; never retry,
        // never fabricate a Client and never infer absence from the throw.
        val client = try {
            services.connectClient(master, action)
        } catch (failure: Throwable) {
            withSetupLock(gate) { target.settleFailedClientAttachment() }
            throw failure
        }
        target.attachClient(client) // Capture the actual owner BEFORE checks/publication.
        retainNative(target)
        if (!continueWork()) return
        if (client == null) {
            val mayContinueEnrollment = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL &&
                master.permitsFirstClientEnrollment()
            change { it.copy(localClientConnected = false, firstClientEnrollmentAvailable = false,
                firstClientEnrollmentContinuationAvailable = mayContinueEnrollment,
                problem = LocalSetupProblem.CLIENT_JOURNAL_UNAVAILABLE) }
            return
        }
        val publicationRefusal = withSetupLock(gate) {
            requireOriginal(!retiring && native === target && client.isCurrent())
            val coordinates = target.context.materialAtOpen.coordinates
            val retained = launchRecord.read()
            val problem = launchProblem(retained, coordinates, allowAbsent = !automatic)
            if (problem != null) return@withSetupLock problem
            if (retained == LocalMasterLaunchRecord.Read.Absent) launchRecord.retainRunning(coordinates)
            if (!automatic) (lanAttachment as? LanHost)?.takeIf { it.owner === target }?.let {
                lanLaunchRecord?.retainHost(coordinates, it.settings, cohost = true)
            }
            // Saving a launch hint cannot make an expired/native-held runtime usable.
            requireOriginal(!retiring && client.isCurrent() && master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
            services.publishClient(target, client)
            view = view.copy(localClientConnected = true, firstClientEnrollmentAvailable = false,
                firstClientEnrollmentContinuationAvailable = false, problem = null)
            publishLocked()
            null
        }
        if (publicationRefusal != null) {
            refuseLaunch(publicationRefusal)
            return
        }
        if (action == LocalOriginalClientJournalAction.REOPEN_EXISTING &&
            withSetupLock(gate) { hasHeadCustodyCachedLocked() }
        ) {
            reopenRetainedEmployeeCohostJournals(client)
        }
        watchOriginalClient(target, master)
    }

    /**
     * Reopens existing encrypted cohost intent journals for previously enrolled employees on
     * single-owner Masters after a restart/reopen (`REOPEN_EXISTING` only; never creates missing
     * journals and never borrows the owner's journal). Without this, non-owner employees such as
     * Cashiers or additional Managers cannot sign in on the Master machine after a service reboot.
     */
    private suspend fun reopenRetainedEmployeeCohostJournals(client: LocalSetupClient) {
        val retained = when (val list = runCatching { client.retainedEmployeeEnrollments() }.getOrNull()) {
            is LocalCompanyAuthorityResult.Value -> list.value
            else -> return
        }
        for (ref in retained) {
            if (!continueWork() || !client.isCurrent()) return
            if (ref.phase != LocalEmployeeEnrollmentPhase.CONSUMED) continue
            val recovered = runCatching { client.recoverEmployeeEnrollmentConnection(ref.originalActionId) }.getOrNull()
            if (recovered !is LocalCompanyAuthorityResult.Value) continue
            val reopened = try {
                client.acquireEmployeeIntentJournal(
                    ref.originalRequestId,
                    NativeEmployeeClientJournalAction.REOPEN_EXISTING,
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                PosDiag.warn(
                    component = "setup.reopen",
                    event = "employee_cohost_journal_reopen_error",
                    error = e,
                    fields = mapOf("requestId" to ref.originalRequestId.value),
                )
                false
            }
            PosDiag.info(
                component = "setup.reopen",
                event = "employee_cohost_journal_reopened",
                fields = mapOf("requestId" to ref.originalRequestId.value, "reopened" to reopened.toString()),
            )
        }
    }

    private fun watchOriginalClient(target: Target, master: LocalSetupMaster) {
        target.watchClient(scope.launch {
            master.mode.collect { mode ->
                if (mode != LocalMasterLifecycleMode.OPERATIONAL && target.denyTokenOnce()) {
                    withSetupLock(gate) {
                        if (native === target && !retiring && view.localClientConnected) {
                            view = view.copy(localClientConnected = false, firstClientEnrollmentAvailable = false,
                                firstClientEnrollmentContinuationAvailable = false,
                                localClientConnectionAvailable = false, problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                                locked = view.locked || view.phase == LocalSetupPhase.EMPLOYEE_POLICY || view.phase == LocalSetupPhase.DEVICE_ADMISSION,
                                employeePolicy = view.employeePolicy?.copy(stage = LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED,
                                    outcome = null, eventId = null),
                                deviceAdmission = view.deviceAdmission?.copy(reviewId = DomainId.random(),
                                    stage = deviceAdmissionUnresolvedStage(target.deviceAdmissionOriginal), outcome = null, eventId = null))
                            publishLocked()
                        }
                    }
                }
            }
        })
    }

    override fun startLanHost(input: LocalSetupLanInput) {
        start(LocalSetupWork.STARTING_LAN_HOST, LAN_HOST_PHASES) {
            prepareLanHost(LocalSetupLanSettings.from(input), automatic = false)
        }
    }

    override fun reopenOperationalMasterForLanHost() {
        start(LocalSetupWork.OPENING_ORIGINAL_INSTALLATION, setOf(LocalSetupPhase.INSTALLATION_RETAINED)) {
            val target = requireTarget()
            requireOriginal(
                lanAttachment == null &&
                    (target.master?.mode?.value != LocalMasterLifecycleMode.OPERATIONAL || target.installedInThisLifetime),
            )
            val hadLocalClient = target.localClient != null
            operation {
                openOriginalInstallation(keepPendingOwner = false)
                if (!continueWork() || !hadLocalClient) return@operation
                val reopened = withSetupLock(gate) {
                    (native as? Target)?.takeIf {
                        !retiring &&
                            view.phase == LocalSetupPhase.INSTALLATION_RETAINED &&
                            it.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL &&
                            it.localClient == null
                    }
                } ?: return@operation
                val master = reopened.master ?: return@operation
                beforeClientHosting()
                attachOriginalClient(
                    reopened,
                    master,
                    LocalOriginalClientJournalAction.REOPEN_EXISTING,
                    automatic = false,
                )
            }
        }
    }

    private fun prepareLanHost(settings: LocalSetupLanSettings, automatic: Boolean): Operation {
        val target = requireTarget()
        val master = target.master ?: throw OriginalRequired()
        requireOriginal(master.mode.value == LocalMasterLifecycleMode.OPERATIONAL && !target.installedInThisLifetime)
        val startupProblem = launchProblem(launchRecord.read(), target.context.materialAtOpen.coordinates,
            allowAbsent = !automatic)
        if (startupProblem != null) return operation { refuseLaunch(startupProblem) }
        val retained = lanAttachment
        requireOriginal(retained == null || retained is LanHost && retained.owner === target &&
            retained.master === master && retained.settings.sameSelection(settings) && retained.canObserve)
        beforeClientHosting() // The actual service notice precedes explicit Host activation.
        return operation {
            if (!automatic) lanLaunchRecord?.retainHost(target.context.materialAtOpen.coordinates, settings,
                cohost = target.localClient != null)
            val attachment = (retained as? LanHost) ?: withSetupLock(gate) {
                if (retiring) return@withSetupLock null
                requireOriginal(native === target && lanAttachment == null && !acquisitionCloseUnobserved &&
                    master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
                LanHost(target, master, settings, newLanScope()).also {
                    lanAttachment = it // BEFORE the native constructor can retain or claim anything.
                    publishLocked()
                }
            } ?: return@operation
            try {
                if (!attachment.captured) {
                    val actual = services.retainLanHost(
                        master,
                        attachment.retainedScope,
                        settings,
                        buildMasterSelfRegistrationHandler(),
                    )
                    attachment.capture(actual) // Direct retention before checks or publication.
                }
                if (!beginLanObservation(attachment)) return@operation
                val endpoint = attachment.value.start()
                PosDiag.info(
                    component = "setup.lan_host",
                    event = "host_listening",
                    fields = mapOf("address" to endpoint.address, "port" to endpoint.port.toString(), "automatic" to automatic.toString()),
                )
                // Transport activation does not consent to restarting the Master. Only
                // the separate original-client/lifecycle action may write its RUN record.
                publishLanEndpoint(attachment, endpoint)
            } catch (failure: Throwable) {
                PosDiag.warn("setup.lan_host", "host_start_failed", fields = mapOf("automatic" to automatic.toString()), error = failure)
                lanObservationFailed(attachment)
            }
        }
    }

    override fun refreshLanNetworks() {
        start(LocalSetupWork.READING_LAN_ATTACHMENT, LAN_ACTION_PHASES) {
            operation {
                val observed = services.observeLanNetworks().take(64).toList()
                withSetupLock(gate) {
                    if (retiring) return@withSetupLock
                    lanNetworks = observed
                    publishLocked()
                }
            }
        }
    }

    override fun startLanDiscovery(input: LocalSetupLanInput): Unit = beginLanClient(input, null)

    override fun connectLanClient(input: LocalSetupLanInput, endpoint: LocalSetupLanEndpoint): Unit =
        beginLanClient(input, endpoint)

    private fun beginLanClient(input: LocalSetupLanInput, endpoint: LocalSetupLanEndpoint?) {
        start(LocalSetupWork.CONNECTING_LAN_CLIENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            prepareLanClient(LocalSetupLanSettings.from(input), endpoint, automatic = false)
        }
    }

    private fun prepareLanClient(settings: LocalSetupLanSettings, endpoint: LocalSetupLanEndpoint?,
        automatic: Boolean): Operation {
        endpoint?.let { settings.validateEndpoint(it) }
        val target = (native as? FreshDeviceTarget) ?: throw OriginalRequired()
        val original = target.original
        val actionId = original.responseActionId ?: throw OriginalRequired()
        val verified = original.verifiedMaster ?: throw OriginalRequired()
        requireOriginal(freshTargetOriginal === original && verified.originalPairingActionId == actionId &&
            original.identity != null && original.possession != null && !original.continuationAttempted)
        requireFreshRpcNamespace(requireNotNull(original.identity), targetCompositionProfile(target.value))
        val retained = lanAttachment
        requireOriginal(retained == null && freshTargetCurrent(target, original) || retained is LanClient &&
            retained.owner === target && retained.original === original && retained.actionId == actionId &&
            retained.selectedCandidateId == null &&
            (retained.selectedEndpoint == null || retained.selectedEndpoint == endpoint) &&
            retained.settings.sameSelection(settings) && retained.canObserve)
        beforeClientHosting()
        return operation {
            val attachment = (retained as? LanClient) ?: withSetupLock(gate) {
                if (retiring) return@withSetupLock null
                requireOriginal(native === target && lanAttachment == null && !acquisitionCloseUnobserved &&
                    freshTargetCurrent(target, original) && original.responseActionId == actionId &&
                    original.verifiedMaster === verified)
                LanClient(target, original, actionId, settings, endpoint, newLanScope()).also {
                    it.automaticResumeRequested = automatic
                    lanAttachment = it
                    target.lanTransferEntered = true
                    stopLanPairingCourierLocked()
                    view = view.copy(freshDevicePairing = null)
                    publishLocked()
                }
            } ?: return@operation
            try {
                if (!attachment.captured) {
                    val actual = services.retainLanClient(target.value, attachment.retainedScope, actionId, settings)
                    attachment.capture(actual)
                }
                if (!beginLanObservation(attachment)) return@operation
                if (endpoint == null) {
                    observeDiscoveredMasters(attachment)
                    attachment.value.startDiscovery()
                    withSetupLock(gate) {
                        if (!lanOwnerCurrentLocked(attachment)) return@withSetupLock
                        attachment.discoveryActive = true
                        if (automatic) startLanClientMonitorLocked(attachment)
                        view = view.copy(problem = null, nativeProblem = null)
                        publishLocked()
                    }
                } else {
                    if (!automatic) lanLaunchRecord?.retainClient(actionId, settings, endpoint)
                    withSetupLock(gate) { attachment.selectedEndpoint = endpoint; attachment.discoveryActive = false }
                    attachment.value.connect(endpoint)
                    publishLanAuthentication(attachment)
                    publishLanEndpoint(attachment, endpoint)
                    PosDiag.info(
                        component = "setup.lan_client",
                        event = "direct_connected",
                        fields = mapOf("address" to endpoint.address, "port" to endpoint.port.toString(), "automatic" to automatic.toString()),
                    )
                }
            } catch (failure: Throwable) {
                PosDiag.warn("setup.lan_client", "prepare_failed", fields = mapOf("automatic" to automatic.toString(), "direct" to (endpoint != null).toString()), error = failure)
                lanObservationFailed(attachment)
            }
        }
    }

    private fun observeDiscoveredMasters(attachment: LanClient) = withSetupLock(gate) {
        if (attachment.discoveryObserver != null) return@withSetupLock
        attachment.discoveryObserver = attachment.retainedScope.launch(start = CoroutineStart.LAZY) {
            try {
                attachment.value.discoveredMasters.collect { entries ->
                    withSetupLock(gate) discoveryUpdate@{
                        if (!lanOwnerCurrentLocked(attachment)) return@discoveryUpdate
                        attachment.discoveredMasters = entries.take(64).toList()
                        publishLocked()
                    }
                }
            } catch (failure: kotlinx.coroutines.CancellationException) { throw failure }
            catch (failure: Throwable) {
                val alreadyConnected = withSetupLock(gate) {
                    attachment.status == LocalSetupLanStatus.CONNECTED
                }
                PosDiag.warn(
                    component = "setup.lan_client",
                    event = "discovery_observer_error",
                    fields = mapOf("alreadyConnected" to alreadyConnected.toString()),
                    error = failure,
                )
                if (!alreadyConnected) lanObservationFailed(attachment)
            }
        }.also { it.start() }
    }

    override fun connectDiscoveredLanClient(candidateId: DomainId): Unit = connectDiscoveredLanClient(candidateId, false)

    private fun connectDiscoveredLanClient(candidateId: DomainId, automatic: Boolean) {
        start(LocalSetupWork.CONNECTING_LAN_CLIENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING), allowLocked = automatic) {
            val attachment = lanAttachment as? LanClient ?: throw OriginalRequired()
            requireOriginal(attachment.captured && attachment.canObserve && attachment.selectedEndpoint == null &&
                (attachment.selectedCandidateId == null || attachment.selectedCandidateId == candidateId) &&
                attachment.discoveredMasters.any { it.candidateId == candidateId && it.matchesOriginalMaster })
            operation {
                try {
                    if (!beginLanObservation(attachment)) return@operation
                    if (!automatic) lanLaunchRecord?.retainClient(attachment.actionId, attachment.settings)
                    withSetupLock(gate) { attachment.selectedCandidateId = candidateId; attachment.discoveryActive = false }
                    attachment.value.connectDiscovered(candidateId)
                    publishLanAuthentication(attachment)
                    publishDiscoveredLanConnected(attachment)
                    PosDiag.info(
                        component = "setup.lan_client",
                        event = "discovered_connected",
                        fields = mapOf("candidateId" to candidateId.value, "automatic" to automatic.toString()),
                    )
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.lan_client", "connect_discovered_failed", fields = mapOf("candidateId" to candidateId.value), error = failure)
                    lanObservationFailed(attachment)
                }
            }
        }
    }

    private fun publishDiscoveredLanConnected(attachment: LanClient) = withSetupLock(gate) {
        if (!lanOwnerCurrentLocked(attachment)) return@withSetupLock
        check(attachment.selectedEndpoint == null && attachment.selectedCandidateId != null)
        // Stop background mDNS discovery collection once connected so later mDNS hiccups cannot disturb the active mTLS session.
        attachment.discoveryObserver?.cancel()
        attachment.discoveryObserver = null
        attachment.status = LocalSetupLanStatus.CONNECTED
        attachment.connectedOnce = true
        startLanClientMonitorLocked(attachment)
        fetchRemoteBranchInfoLocked(attachment)
        attachment.endpoint = null // SDK discovery intentionally exposes no numeric endpoint.
        view = view.copy(problem = null, nativeProblem = null)
        publishLocked()
    }

    private suspend fun publishLanAuthentication(attachment: LanClient) {
        if (attachment.settings.credentialAction == null) return
        // Producer retains the actual gateway/journals before returning; LAN close owns them.
        val authentication = attachment.value.authentication() ?: error("LAN authentication is unavailable")
        withSetupLock(gate) {
            if (!lanOwnerCurrentLocked(attachment)) { authentication.denyNewWork(); return@withSetupLock }
            check(attachment.authentication == null || attachment.authentication === authentication)
            attachment.authentication = authentication // Retain before currentness or publication.
            check(authentication.isCurrent()) { "Original authentication attachment is retired" }
            if (!attachment.authenticationPublished) {
                services.publishLanAuthentication(attachment, attachment.value, authentication)
                attachment.authenticationPublished = true
            }
        }
    }

    private fun withdrawLanAuthenticationLocked(attachment: LanClient) {
        attachment.authenticationPublished = false // No positive view survives callback failure.
        try { services.withdrawClient(attachment) } // Exact publication, never another Client owner.
        catch (failure: Throwable) { attachment.authenticationDenialFailure = attachment.authenticationDenialFailure ?: failure }
        try { attachment.authentication?.denyNewWork() }
        catch (failure: Throwable) { attachment.authenticationDenialFailure = attachment.authenticationDenialFailure ?: failure }
        // Denial failure remains retained, but must not skip independent drain/native cleanup.
    }

    override fun refreshLanAttachment() {
        start(LocalSetupWork.READING_LAN_ATTACHMENT, LAN_ACTION_PHASES) {
            val attachment = lanAttachment ?: throw OriginalRequired()
            requireOriginal(attachment.captured && attachment.canObserve && (attachment.observedEndpoint != null ||
                attachment is LanClient && attachment.selectedCandidateId != null))
            operation {
                try {
                    if (!beginLanObservation(attachment)) return@operation
                    when (attachment) {
                        is LanHost -> publishLanEndpoint(attachment, attachment.value.endpoint())
                        is LanClient -> {
                            // The retained native operation reobserves the same Ready connection;
                            // it never creates another connection attempt or selected factory.
                            val endpoint = attachment.selectedEndpoint
                            if (endpoint != null) {
                                attachment.value.connect(endpoint)
                                publishLanEndpoint(attachment, endpoint)
                            } else {
                                attachment.value.connectDiscovered(checkNotNull(attachment.selectedCandidateId))
                                publishDiscoveredLanConnected(attachment)
                            }
                        }
                    }
                } catch (_: Throwable) { lanObservationFailed(attachment) }
            }
        }
    }

    override fun recoverLanClient(): Unit = recoverLanClient(automatic = false, replacementInput = null)

    override fun recoverLanClientWithNetwork(input: LocalSetupLanInput): Unit =
        recoverLanClient(automatic = false, replacementInput = input)

    private fun LocalSetupLanSettings.matchesObservedNetwork(observed: List<LocalSetupLanNetwork>): Boolean =
        observed.any { it.interfaceName == lan.interfaceName && it.localAddress == lan.localAddress }

    private fun recoverLanClient(automatic: Boolean, replacementInput: LocalSetupLanInput?) {
        start(LocalSetupWork.CONNECTING_LAN_CLIENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING), allowLocked = automatic) {
            val attachment = lanAttachment as? LanClient ?: throw OriginalRequired()
            requireOriginal(lanClientRetainedLocked(attachment) && attachment.captured &&
                attachment.status in setOf(LocalSetupLanStatus.CONNECTED, LocalSetupLanStatus.UNAVAILABLE) &&
                attachment.authenticationDenialFailure == null)
            val replacementSettings = replacementInput?.let { input ->
                LocalSetupLanSettings.from(
                    LocalSetupLanInput(
                        allowedSubnets = input.allowedSubnets,
                        interfaceName = input.interfaceName,
                        localAddress = input.localAddress,
                        listenPort = input.listenPort,
                        credentialAction = attachment.settings.credentialAction,
                        workflow = attachment.settings.workflow,
                        actorIntentAction = attachment.settings.actorIntentAction,
                        advertiseHost = attachment.settings.advertiseHost,
                    ),
                )
            }
            val endpoint = attachment.selectedEndpoint
            operation {
                var recovered = false
                try {
                    val observed = runCatching { services.observeLanNetworks().take(64).toList() }.getOrNull()
                    withSetupLock(gate) {
                        requireOriginal(lanClientRetainedLocked(attachment))
                        if (observed != null) lanNetworks = observed
                        withdrawLanAuthenticationLocked(attachment)
                        requireOriginal(attachment.authenticationDenialFailure == null)
                        attachment.status = LocalSetupLanStatus.CONNECTING
                        attachment.endpoint = null
                        attachment.discoveryActive = false
                        attachment.discoveredMasters = emptyList()
                        publishLocked()
                    }
                    val oldObserver = withSetupLock(gate) { attachment.discoveryObserver }
                    oldObserver?.cancelAndJoin()
                    withSetupLock(gate) {
                        requireOriginal(lanClientRetainedLocked(attachment))
                        check(attachment.discoveryObserver === oldObserver)
                        attachment.discoveryObserver = null
                    }
                    val departedLocalNetwork = replacementSettings == null &&
                        observed != null && observed.isNotEmpty() &&
                        !attachment.settings.matchesObservedNetwork(observed)
                    if (departedLocalNetwork) {
                        attachment.value.retireTransportForReselection()
                        withSetupLock(gate) {
                            if (retiring || lanAttachment !== attachment) return@withSetupLock
                            attachment.authentication = null
                            attachment.selectedCandidateId = null
                            attachment.observedEndpoint = null
                            attachment.endpoint = null
                            attachment.discoveryActive = false
                            attachment.discoveredMasters = emptyList()
                            attachment.networkReselectionRequired = true
                            attachment.status = LocalSetupLanStatus.UNAVAILABLE
                            problemLocked(LocalSetupProblem.NATIVE_UNAVAILABLE)
                        }
                        return@operation
                    }
                    attachment.value.recoverTransport(replacementSettings)
                    recovered = true
                    val activeSettings = withSetupLock(gate) {
                        requireOriginal(lanClientRetainedLocked(attachment))
                        if (replacementSettings != null) attachment.settings = replacementSettings
                        attachment.networkReselectionRequired = false
                        attachment.authentication = null
                        attachment.selectedCandidateId = null
                        attachment.observedEndpoint = null
                        view = view.copy(problem = null, nativeProblem = null)
                        publishLocked()
                        attachment.settings
                    }
                    val reconnectEndpoint = endpoint?.takeIf { activeSettings.lan.allows(it.address) }
                    if (replacementSettings != null) {
                        lanLaunchRecord?.retainClient(attachment.actionId, replacementSettings, reconnectEndpoint)
                    }
                    if (reconnectEndpoint != null) {
                        attachment.value.connect(reconnectEndpoint)
                        publishLanAuthentication(attachment)
                        publishLanEndpoint(attachment, reconnectEndpoint)
                    } else {
                        withSetupLock(gate) {
                            if (lanClientRetainedLocked(attachment)) attachment.selectedEndpoint = null
                        }
                        observeDiscoveredMasters(attachment)
                        attachment.value.startDiscovery()
                        withSetupLock(gate) {
                            if (!lanOwnerCurrentLocked(attachment)) return@withSetupLock
                            attachment.discoveryActive = true
                            publishLocked()
                        }
                    }
                } catch (_: LocalSetupLanClientNetworkUnavailable) {
                    val refreshed = runCatching { services.observeLanNetworks().take(64).toList() }.getOrNull()
                    withSetupLock(gate) {
                        if (retiring || lanAttachment !== attachment) return@withSetupLock
                        if (refreshed != null) lanNetworks = refreshed
                        withdrawLanAuthenticationLocked(attachment)
                        attachment.authentication = null
                        attachment.selectedCandidateId = null
                        attachment.observedEndpoint = null
                        attachment.endpoint = null
                        attachment.discoveryActive = false
                        attachment.discoveredMasters = emptyList()
                        attachment.networkReselectionRequired = true
                        attachment.status = LocalSetupLanStatus.UNAVAILABLE
                        problemLocked(LocalSetupProblem.NATIVE_UNAVAILABLE)
                    }
                } catch (_: Throwable) {
                    if (recovered) { lanObservationFailed(attachment); return@operation }
                    withSetupLock(gate) {
                        if (retiring || lanAttachment !== attachment) return@withSetupLock
                        withdrawLanAuthenticationLocked(attachment)
                        attachment.endpoint = null
                        attachment.discoveryActive = false
                        attachment.discoveredMasters = emptyList()
                        attachment.status = LocalSetupLanStatus.UNKNOWN
                        problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED)
                    }
                }
            }
        }
    }

    /** Retained shared policy; native code supplies only actual SDK connection facts.
     * The first selection stays explicit. Recovery may select only a unique current
     * candidate matching the already approved original; a handshake still verifies it.
     * No employee credential or business operation is submitted by this worker. */
    private fun startLanClientMonitorLocked(attachment: LanClient) {
        if (attachment.connectionMonitor != null) return
        attachment.connectionMonitor = attachment.retainedScope.launch(start = CoroutineStart.LAZY) {
            var retryDelay = 1_000L
            while (currentCoroutineContext().isActive) {
                delay(retryDelay)
                val keepRunning = withSetupLock(gate) {
                    if (!lanClientRetainedLocked(attachment) || attachment.status == LocalSetupLanStatus.UNKNOWN) false
                    else {
                        if (active == null && (attachment.connectedOnce || attachment.automaticResumeRequested)) {
                            if (attachment.status == LocalSetupLanStatus.CONNECTED) {
                                val connected = attachment.value.transportConnectedNow()
                                if (connected == null) return@withSetupLock false
                                if (!connected) {
                                    PosDiag.warn("setup.lan_client", "monitor_detected_disconnect")
                                    lanObservationFailed(attachment)
                                } else retryDelay = 1_000L
                            }
                            when {
                                attachment.status == LocalSetupLanStatus.UNAVAILABLE &&
                                    !attachment.networkReselectionRequired &&
                                    attachment.authenticationDenialFailure == null -> {
                                    PosDiag.info("setup.lan_client", "monitor_auto_recover", fields = mapOf("retryDelayMs" to retryDelay.toString()))
                                    recoverLanClient(automatic = true, replacementInput = null)
                                    retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
                                }
                                attachment.status == LocalSetupLanStatus.CONNECTING && attachment.discoveryActive -> {
                                    val candidate = attachment.discoveredMasters.filter { it.matchesOriginalMaster }.singleOrNull()
                                    if (candidate != null) connectDiscoveredLanClient(candidate.candidateId, true)
                                }
                            }
                        }
                        true
                    }
                }
                if (!keepRunning) return@launch
            }
        }.also { it.start() }
    }

    override fun closeLanAttachment() {
        start(LocalSetupWork.CLOSING_LAN_ATTACHMENT, LAN_ACTION_PHASES) {
            val attachment = lanAttachment ?: throw OriginalRequired()
            operation {
                lanLaunchRecord?.retainStop() // Durable negative intent before explicit retirement.
                try { closeLanOwned(attachment) }
                catch (_: Throwable) { /* Unknown close stays retained; it is never Master stop. */ }
            }
        }
    }

    private fun newLanScope(): CoroutineScope = CoroutineScope(
        scope.coroutineContext.minusKey(Job) + SupervisorJob(checkNotNull(scope.coroutineContext[Job])),
    )

    private fun lanOwnerCurrentLocked(attachment: LanAttachment): Boolean {
        if (retiring || lanAttachment !== attachment || native !== attachment.owner ||
            !checkNotNull(attachment.retainedScope.coroutineContext[Job]).isActive || !attachment.canObserve) return false
        return when (attachment) {
            is LanHost -> attachment.target.master === attachment.master &&
                attachment.master.mode.value == LocalMasterLifecycleMode.OPERATIONAL
            is LanClient -> attachment.target.original === attachment.original &&
                freshTargetOriginal === attachment.original && attachment.original.responseActionId == attachment.actionId &&
                attachment.original.verifiedMaster?.originalPairingActionId == attachment.actionId
        }
    }

    /** Retained native custody may outlive a failed transport observation. */
    private fun lanClientRetainedLocked(attachment: LanClient): Boolean =
        !retiring && lanAttachment === attachment && native === attachment.owner &&
            attachment.closeResult == null && checkNotNull(attachment.retainedScope.coroutineContext[Job]).isActive &&
            attachment.target.original === attachment.original && freshTargetOriginal === attachment.original &&
            attachment.original.responseActionId == attachment.actionId &&
            attachment.original.verifiedMaster?.originalPairingActionId == attachment.actionId

    private fun beginLanObservation(attachment: LanAttachment): Boolean = withSetupLock(gate) {
        if (!lanOwnerCurrentLocked(attachment)) {
            if (!retiring && lanAttachment === attachment) {
                attachment.status = LocalSetupLanStatus.UNAVAILABLE
                attachment.endpoint = null
                problemLocked(LocalSetupProblem.NATIVE_UNAVAILABLE)
            }
            return@withSetupLock false
        }
        attachment.status = if (attachment is LanHost) LocalSetupLanStatus.STARTING else LocalSetupLanStatus.CONNECTING
        attachment.endpoint = null // A pending read never republishes a stale actual endpoint.
        publishLocked()
        true
    }

    private fun publishLanEndpoint(attachment: LanAttachment, endpoint: LocalSetupLanEndpoint) {
        attachment.settings.validateEndpoint(endpoint)
        when (attachment) {
            is LanHost -> require(endpoint.address == attachment.settings.lan.localAddress &&
                (attachment.settings.lan.listenPort == 0 || endpoint.port == attachment.settings.lan.listenPort))
            is LanClient -> require(endpoint == attachment.selectedEndpoint)
        }
        withSetupLock(gate) {
            if (!lanOwnerCurrentLocked(attachment)) {
                if (!retiring && lanAttachment === attachment) {
                    attachment.status = LocalSetupLanStatus.UNAVAILABLE
                    attachment.endpoint = null
                    problemLocked(LocalSetupProblem.NATIVE_UNAVAILABLE)
                }
                return@withSetupLock
            }
            attachment.observedEndpoint?.let { require(it == endpoint) } // No changed listener/endpoint retarget.
            attachment.observedEndpoint = endpoint
            attachment.endpoint = endpoint
            attachment.status = if (attachment is LanHost) LocalSetupLanStatus.LISTENING else LocalSetupLanStatus.CONNECTED
            if (attachment is LanClient) {
                attachment.connectedOnce = true
                startLanClientMonitorLocked(attachment)
                fetchRemoteBranchInfoLocked(attachment)
            }
            view = view.copy(problem = null, nativeProblem = null)
            publishLocked() // Endpoint observation supplies no employee/business authority.
        }
    }

    private fun lanObservationFailed(attachment: LanAttachment) = withSetupLock(gate) {
        if (retiring || lanAttachment !== attachment) return@withSetupLock
        val kind = if (attachment is LanHost) "host" else "client"
        if (attachment is LanClient) {
            withdrawLanAuthenticationLocked(attachment)
            attachment.discoveryActive = false
            attachment.discoveredMasters = emptyList()
        }
        attachment.endpoint = null
        val denialUnconfirmed = attachment is LanClient && attachment.authenticationDenialFailure != null
        attachment.status = if (attachment.captured && !denialUnconfirmed) LocalSetupLanStatus.UNAVAILABLE else LocalSetupLanStatus.UNKNOWN
        PosDiag.warn(
            component = "setup.lan",
            event = "observation_failed",
            fields = mapOf(
                "kind" to kind,
                "captured" to attachment.captured.toString(),
                "denialUnconfirmed" to denialUnconfirmed.toString(),
                "newStatus" to attachment.status.name,
            ),
        )
        problemLocked(if (attachment.captured && !denialUnconfirmed) LocalSetupProblem.NATIVE_UNAVAILABLE else LocalSetupProblem.CLOSE_UNCONFIRMED)
    }

    private suspend fun closeLanOwned(attachment: LanAttachment) {
        val selected = withSetupLock(gate) {
            check(lanAttachment === attachment)
            attachment.closeResult?.let { return@withSetupLock it to false }
            val outcome = CompletableDeferred<Unit>()
            attachment.closeResult = outcome // A failed/unknown exact close is never rearmed.
            if (attachment is LanClient) {
                withdrawLanAuthenticationLocked(attachment)
                attachment.discoveryActive = false
                attachment.discoveredMasters = emptyList()
                clientSelfRegPollJob?.cancel()
                clientSelfRegPollJob = null
                clientBranchInfoJob?.cancel()
                clientBranchInfoJob = null
                clientRemoteBranchInfo = null
                clientSelfRegStatus = null
                clientSelfRegError = null
            }
            attachment.status = LocalSetupLanStatus.CLOSING
            attachment.endpoint = null
            publishLocked()
            outcome to true
        }
        val outcome = selected.first
        if (!selected.second) { outcome.await(); return }
        try {
            // Callers reach this only after admitted LAN work has drained. Cancelling this
            // child fences SDK publication while the coordinator's retirement worker lives.
            attachment.retainedScope.cancel()
            attachment.closeActual()
            checkNotNull(attachment.retainedScope.coroutineContext[Job]).cancelAndJoin()
            if (attachment is LanClient) withSetupLock(gate) { attachment.authenticationDenialFailure }?.let { throw it }
            withSetupLock(gate) {
                check(lanAttachment === attachment)
                attachment.status = LocalSetupLanStatus.CLOSED
                if (!retiring) view = view.copy(problem = null, nativeProblem = null)
                publishLocked()
            }
            outcome.complete(Unit)
        } catch (failure: Throwable) {
            withSetupLock(gate) {
                attachment.status = LocalSetupLanStatus.UNKNOWN
                attachment.endpoint = null
                problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED)
            }
            outcome.completeExceptionally(failure)
            throw failure
        }
    }

    override fun openEmployeeEnrollment() {
        start(LocalSetupWork.READING_EMPLOYEE_ENROLLMENT, EMPLOYEE_OPEN_PHASES) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            operation {
                val originals = employeeOriginals(client) ?: return@operation
                val records = employeeRecords(target)
                val pending = records.singleOrNull { !it.complete }
                val mayBegin = pending == null && originals.all { original ->
                    original.phase in setOf(LocalEmployeeEnrollmentPhase.CONSUMED, LocalEmployeeEnrollmentPhase.REJECTED) &&
                        records.any { it.identity.requestId == original.originalRequestId && it.complete }
                }
                change { it.copy(phase = LocalSetupPhase.EMPLOYEE_ENROLLMENT,
                    employeeEnrollments = LocalSetupEmployeeEnrollments(originals, mayBegin),
                    employeeEnrollment = null, problem = null) }
                if (pending != null) inspectEmployeeOriginal(target, client, pending.identity.requestId, originals)
            }
        }
    }

    override fun closeEmployeeEnrollment() {
        start(LocalSetupWork.READING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            operation {
                // Return to local setup without discarding any persisted original intent on disk.
                target.employeeIdentity = null; target.employeeAction = null; target.employeeConnection = null
                target.employeeJournalOpenedRequestId = null
                change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, employeeEnrollments = null,
                    employeeEnrollment = null, problem = null) }
            }
        }
    }

    override fun beginEmployeeEnrollment() {
        start(LocalSetupWork.RETAINING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            requireOriginal(view.employeeEnrollments?.newDefinitionAvailable == true && view.employeeEnrollment == null)
            operation {
                val originals = employeeOriginals(client) ?: return@operation
                val records = employeeRecords(target)
                requireOriginal(records.none { !it.complete } && originals.all { original ->
                    original.phase in setOf(LocalEmployeeEnrollmentPhase.CONSUMED, LocalEmployeeEnrollmentPhase.REJECTED) &&
                        records.any { it.identity.requestId == original.originalRequestId && it.complete }
                })
                val material = target.context.materialAtOpen.coordinates
                val identity = LocalEmployeeSetupIntents.Identity(material.installationId, material.scope,
                    material.deviceId, DomainId.random(), DomainId.random())
                requireOriginal(identity.actorId != material.firstActorId)
                target.employeeIdentity = identity
                target.employeeAction = null; target.employeeConnection = null; target.employeeJournalOpenedRequestId = null
                val admittedDevices = client.currentAdmittedDeviceIds()?.takeIf { identity.deviceId in it }
                    ?: setOf(identity.deviceId)
                // Publish the original IDs before the first exclusive write. Unknown writes keep
                // those same IDs visible for inspection, never another fresh allocation.
                change { it.copy(employeeEnrollments = LocalSetupEmployeeEnrollments(originals, false),
                    employeeEnrollment = employeeView(identity, LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                        admittedDeviceIds = admittedDevices)) }
                employeeSetupIntents.begin(identity)
                change { it.copy(employeeEnrollment = employeeView(identity, LocalSetupEmployeeEnrollmentStage.DEFINITION,
                    admittedDeviceIds = admittedDevices), problem = null) }
            }
        }
    }

    override fun inspectEmployeeEnrollment(originalRequestId: DomainId) {
        start(LocalSetupWork.READING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            operation { inspectEmployeeOriginal(target, client, originalRequestId) }
        }
    }

    override fun prepareEmployeeEnrollment(account: LocalAccountProvisioning) {
        start(LocalSetupWork.REVIEWING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            val identity = requireNotNull(target.employeeIdentity)
            val expectedDevices = view.employeeEnrollment?.admittedDeviceIds.orEmpty()
            requireOriginal(view.employeeEnrollment?.stage == LocalSetupEmployeeEnrollmentStage.DEFINITION &&
                account.actorId == identity.actorId && account.policy.scope == identity.scope &&
                identity.deviceId in expectedDevices && account.admittedDeviceIds == expectedDevices)
            operation {
                val original = employeeSetupIntents.readOriginal(identity)
                requireOriginal(!original.preparing && original.actionId == null && !original.complete)
                // Read-only duplicate-username check (existing Room accounts + active PENDING self-registrations)
                // BEFORE writing irreversible `markPreparing(identity)` so entering an existing or pending
                // username keeps the Add Employee form open & editable with a clear localized error instead of
                // stranding `employeeSetupIntents` in ORIGINAL_UNRESOLVED.
                val pendingDuplicate = withSetupLock(gate) {
                    pruneExpiredSelfRegistrationsLocked(elapsedOrNull())
                    pendingSelfRegistrations.values.any {
                        it.view.status == LocalSelfRegistrationStatus.PENDING &&
                            it.view.login.equals(account.login.value, ignoreCase = true)
                    }
                }
                if (pendingDuplicate || client.isEmployeeLoginTaken(account.login) == true) {
                    PosDiag.info(
                        component = "setup.coordinator",
                        event = "prepare_employee_username_taken",
                        fields = mapOf(
                            "requestId" to identity.requestId.value,
                            "source" to if (pendingDuplicate) "pending_self_reg" else "master_db",
                        ),
                    )
                    change { it.copy(problem = LocalSetupProblem.USERNAME_ALREADY_EXISTS) }
                    return@operation
                }
                employeeSetupIntents.markPreparing(identity) // BEFORE native prepare can allocate/admit anything.
                change { it.copy(employeeEnrollment = employeeView(identity, LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                    admittedDeviceIds = account.admittedDeviceIds)) }
                when (val result = client.prepareEmployeeEnrollment(identity.requestId, account)) {
                    is LocalCompanyAuthorityResult.Value -> {
                        val action = result.value
                        employeeSetupIntents.retainNativeOriginal(identity, action)
                        target.employeeAction = action
                        presentEmployeeReview(identity, action)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> employeeAuthorityFailure(result)
                }
            }
        }
    }

    override fun approveEmployeeEnrollmentWithCustody(reviewId: DomainId) {
        val secret = headCustody.readHeadSecretCopy()
        if (secret == null) {
            PosDiag.warn("setup.coordinator", "approve_employee_enrollment_custody_missing", fields = mapOf("reviewId" to reviewId.value))
            withSetupLock(gate) {
                readQuickProfileCachedLocked()
                cachedHasCustody = false
                problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED)
            }
            return
        }
        PosDiag.info("setup.coordinator", "approve_employee_enrollment_with_custody", fields = mapOf("reviewId" to reviewId.value))
        try {
            approveEmployeeEnrollment(reviewId, secret)
        } finally {
            secret.fill('\u0000')
        }
    }

    override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray) {
        try {
            start(LocalSetupWork.APPROVING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
                val target = requireEmployeeTarget()
                val client = requireNotNull(target.localClient)
                val identity = requireNotNull(target.employeeIdentity)
                val review = requireNotNull(view.employeeEnrollment)
                val action = requireNotNull(target.employeeAction)
                requireOriginal(review.reviewId == reviewId && review.stage == LocalSetupEmployeeEnrollmentStage.REVIEW &&
                    review.requested === action.requested && review.originalActionId == action.originalActionId)
                require(headSecret.size in 12..256)
                val head = headSecret.copyOf()
                try {
                    operation(clear = { head.fill('\u0000') }) {
                        val record = employeeSetupIntents.readOriginal(identity)
                        requireOriginal(record.actionId == action.originalActionId &&
                            record.definitionDigest == action.requested.definitionDigest.value && !record.passwordAttempted && !record.complete)
                        employeeSetupIntents.markHeadAttempt(identity)
                        change { it.copy(employeeEnrollment = review.copy(stage = LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED)) }
                        when (val result = client.approveEmployeeEnrollment(action, action.headLogin, head)) {
                            is LocalCompanyAuthorityResult.Value -> presentEmployeeConnection(target, result.value, LocalEmployeeEnrollmentPhase.APPROVED)
                            is LocalCompanyAuthorityResult.Unavailable -> employeeAuthorityFailure(result)
                        }
                    }
                } catch (failure: Throwable) { head.fill('\u0000'); throw failure }
            }
        } finally { headSecret.fill('\u0000') }
    }

    override fun enrollApprovedEmployee(reviewId: DomainId, employeePassword: CharArray) {
        try {
            start(LocalSetupWork.ENROLLING_EMPLOYEE_ACCOUNT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
                val target = requireEmployeeTarget()
                val client = requireNotNull(target.localClient)
                val identity = requireNotNull(target.employeeIdentity)
                val review = requireNotNull(view.employeeEnrollment)
                val connection = requireNotNull(target.employeeConnection)
                requireOriginal(review.reviewId == reviewId && review.stage == LocalSetupEmployeeEnrollmentStage.APPROVED &&
                    services.ownsEmployeeConnection(connection) && connection.originalRequestId == identity.requestId &&
                    connection.requested === review.requested)
                require(employeePassword.size in 4..256)
                val password = employeePassword.copyOf()
                try {
                    operation(clear = { password.fill('\u0000') }) {
                        val record = employeeSetupIntents.readOriginal(identity)
                        requireOriginal(!record.passwordAttempted && !record.complete)
                        employeeSetupIntents.markPasswordAttempt(identity) // BEFORE the real gateway's encrypted original dispatch.
                        change { it.copy(employeeEnrollment = review.copy(stage = LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED)) }
                        presentEmployeeAccountResult(target, client.enrollApprovedEmployee(identity.requestId, password))
                    }
                } catch (failure: Throwable) { password.fill('\u0000'); throw failure }
            }
        } finally { employeePassword.fill('\u0000') }
    }

    override fun enrollEmployeeIntentJournal(reviewId: DomainId): Unit = connectEmployeeJournal(reviewId, NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE)
    override fun reopenEmployeeIntentJournal(reviewId: DomainId): Unit = connectEmployeeJournal(reviewId, NativeEmployeeClientJournalAction.REOPEN_EXISTING)
    override fun recoverEmployeeIntentJournalWrites(reviewId: DomainId): Unit = connectEmployeeJournal(reviewId, NativeEmployeeClientJournalAction.RECOVER_PENDING_WRITES)

    private fun connectEmployeeJournal(reviewId: DomainId, action: NativeEmployeeClientJournalAction) {
        start(LocalSetupWork.CONNECTING_EMPLOYEE_INTENT_JOURNAL, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            val identity = requireNotNull(target.employeeIdentity)
            val review = requireNotNull(view.employeeEnrollment)
            requireOriginal(review.reviewId == reviewId && review.stage in setOf(
                LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED, LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED))
            requireOriginal(services.ownsEmployeeConnection(requireNotNull(target.employeeConnection)))
            operation {
                val record = employeeSetupIntents.readOriginal(identity)
                if (action == NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE)
                    requireOriginal(!record.journalAttempted && !record.complete && review.firstJournalEnrollmentAvailable)
                employeeSetupIntents.markJournalAttempt(identity)
                change { it.copy(employeeEnrollment = review.copy(stage = LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED,
                    firstJournalEnrollmentAvailable = false)) }
                // Native consumed-child custody and its exact journal allocation are acquired
                // here. A UI UUID, success flag or account directory cannot construct them.
                if (client.acquireEmployeeIntentJournal(identity.requestId, action) && continueWork() && client.isCurrent()) {
                    target.employeeJournalOpenedRequestId = identity.requestId
                    change { it.copy(employeeEnrollment = review.copy(stage = LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED,
                        firstJournalEnrollmentAvailable = false), problem = null) }
                } else change { it.copy(problem = LocalSetupProblem.CLIENT_JOURNAL_UNAVAILABLE) }
            }
        }
    }

    override fun finishEmployeeEnrollment(reviewId: DomainId) {
        start(LocalSetupWork.RETAINING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val identity = requireNotNull(target.employeeIdentity)
            val review = requireNotNull(view.employeeEnrollment)
            requireOriginal(review.reviewId == reviewId && review.stage in setOf(
                LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED, LocalSetupEmployeeEnrollmentStage.REJECTED))
            val client = requireNotNull(target.localClient)
            operation {
                if (review.stage == LocalSetupEmployeeEnrollmentStage.REJECTED) {
                    val originals = employeeOriginals(client) ?: return@operation
                    requireOriginal(originals.singleOrNull { it.originalRequestId == identity.requestId }?.let { original ->
                        original.originalActionId == review.originalActionId && original.actorId == identity.actorId &&
                            original.phase == LocalEmployeeEnrollmentPhase.REJECTED
                    } == true)
                    employeeSetupIntents.markRejectedComplete(identity)
                } else {
                    requireOriginal(target.employeeJournalOpenedRequestId == identity.requestId && client.isCurrent())
                    employeeSetupIntents.markComplete(identity) // Actual positive journal acquisition, never receipt-as-login.
                }
                target.employeeIdentity = null; target.employeeAction = null; target.employeeConnection = null
                target.employeeJournalOpenedRequestId = null
                change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, employeeEnrollment = null,
                    employeeEnrollments = null, problem = null) }
            }
        }
    }

    override fun openEmployeePolicies(): Unit = openEmployeePoliciesSelection(null)

    override fun openEmployeePolicies(target: LocalSetupEmployeePolicyTarget): Unit =
        openEmployeePoliciesSelection(target)

    private fun openEmployeePoliciesSelection(selection: LocalSetupEmployeePolicyTarget?) {
        start(LocalSetupWork.READING_EMPLOYEE_POLICY, EMPLOYEE_POLICY_OPEN_PHASES) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            operation {
                requireOriginal(selection == null || selection.scope == target.context.materialAtOpen.coordinates.scope)
                val originals = policyOriginals(target, client) ?: return@operation
                val retained = target.employeePolicyOriginal
                change { it.copy(phase = LocalSetupPhase.EMPLOYEE_POLICY,
                    employeePolicies = LocalSetupEmployeePolicies(originals,
                        retained == null && originals.all { original -> original.phase in TERMINAL_EMPLOYEE_POLICY_PHASES }, selection),
                    employeePolicy = retained?.let { original ->
                        view.employeePolicy?.takeIf { selected -> selected.originalRequestId == original.requestId }
                            ?: original.projection(LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED)
                    }, problem = null) }
                if (retained != null) inspectPolicyOriginal(target, client, retained.requestId, originals)
            }
        }
    }

    override fun closeEmployeePolicies() {
        start(LocalSetupWork.READING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            requirePolicyTarget().also { requireOriginal(it.employeePolicyOriginal == null && view.employeePolicy == null) }
            operation { change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, employeePolicies = null, problem = null) } }
        }
    }

    override fun beginEmployeePolicy() {
        start(LocalSetupWork.READING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            requireOriginal(view.employeePolicies?.newDefinitionAvailable == true && view.employeePolicy == null &&
                target.employeePolicyOriginal == null)
            operation {
                val originals = policyOriginals(target, client) ?: return@operation
                requireOriginal(originals.all { it.phase in TERMINAL_EMPLOYEE_POLICY_PHASES })
                if (!policyOwnerCurrent(target, client)) return@operation
                val original = LocalSetupEmployeePolicyOriginal(DomainId.random(), target.context.materialAtOpen.coordinates.scope)
                target.employeePolicyOriginal = original
                change { it.copy(employeePolicies = LocalSetupEmployeePolicies(originals, false, view.employeePolicies?.suggestedTarget),
                    employeePolicy = original.projection(LocalSetupEmployeePolicyStage.DEFINITION).copy(
                        suggestedTarget = view.employeePolicies?.suggestedTarget), problem = null) }
            }
        }
    }

    override fun inspectEmployeePolicy(originalRequestId: DomainId) {
        start(LocalSetupWork.READING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            requireOriginal(target.employeePolicyOriginal?.let { it.requestId == originalRequestId } != false)
            operation { inspectPolicyOriginal(target, client, originalRequestId) }
        }
    }

    override fun prepareEmployeePolicy(reviewId: DomainId, nextPolicy: ActivatedLocalPolicy) {
        start(LocalSetupWork.PREPARING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.employeePolicyOriginal)
            val selected = requireNotNull(view.employeePolicy)
            requireOriginal(selected.reviewId == reviewId && selected.originalRequestId == original.requestId &&
                selected.stage == LocalSetupEmployeePolicyStage.DEFINITION && !original.preparationAttempted &&
                nextPolicy.scope == original.scope && nextPolicy.revision.value > 0L)
            operation {
                val originals = policyOriginals(target, client) ?: return@operation
                requireOriginal(originals.none { it.originalRequestId == original.requestId } &&
                    originals.all { it.phase in TERMINAL_EMPLOYEE_POLICY_PHASES })
                if (!policyOwnerCurrent(target, client)) return@operation
                original.actorId = nextPolicy.actorId
                original.submittedPolicy = nextPolicy
                original.preparationAttempted = true // BEFORE native preparation; no unknown-result re-prepare.
                change { it.copy(employeePolicy = original.projection(LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED)) }
                when (val result = client.prepareEmployeePolicy(original.requestId, nextPolicy)) {
                    is LocalCompanyAuthorityResult.Value -> {
                        retainPolicyAction(original, result.value)
                        if (policyOwnerCurrent(target, client)) presentPolicy(original, LocalSetupEmployeePolicyStage.REVIEW)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (policyOwnerCurrent(target, client)) policyAuthorityFailure(result)
                }
            }
        }
    }

    override fun approveEmployeePolicyWithCustody(reviewId: DomainId) {
        val secret = headCustody.readHeadSecretCopy()
        if (secret == null) {
            PosDiag.warn("setup.coordinator", "approve_employee_policy_custody_missing", fields = mapOf("reviewId" to reviewId.value))
            withSetupLock(gate) {
                readQuickProfileCachedLocked()
                cachedHasCustody = false
                problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED)
            }
            return
        }
        PosDiag.info("setup.coordinator", "approve_employee_policy_with_custody", fields = mapOf("reviewId" to reviewId.value))
        try {
            approveEmployeePolicy(reviewId, secret)
        } finally {
            secret.fill('\u0000')
        }
    }

    override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray) {
        try {
            start(LocalSetupWork.APPROVING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
                val target = requirePolicyTarget()
                val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.employeePolicyOriginal)
                val selected = requireNotNull(view.employeePolicy)
                val action = requireNotNull(original.action)
                requireOriginal(selected.reviewId == reviewId && selected.stage == LocalSetupEmployeePolicyStage.REVIEW &&
                    selected.originalRequestId == original.requestId && selected.originalActionId == action.originalActionId &&
                    selected.requested === original.requested && !original.activationAttempted)
                require(headSecret.size in 12..256)
                val head = headSecret.copyOf()
                try {
                    operation(clear = { head.fill('\u0000') }) {
                        val originals = policyOriginals(target, client) ?: return@operation
                        val reference = policyReference(original, originals)
                        requireOriginal(reference?.phase == LocalEmployeePolicyActivationPhase.PREPARED)
                        // A stale review cannot sign. The native owner rechecks the complete original
                        // and its head lifetime; this fresh read does not allocate or approve anything.
                        val current = when (val read = client.reviewEmployeePolicy(action.originalActionId)) {
                            is LocalCompanyAuthorityResult.Value -> read.value
                            is LocalCompanyAuthorityResult.Unavailable -> {
                                if (policyOwnerCurrent(target, client)) policyAuthorityFailure(read)
                                return@operation
                            }
                        }
                        requireOriginal(original.actionId == current.originalActionId && original.matches(current.requested) &&
                            current.headLogin == action.headLogin && current.headName == action.headName &&
                            current.companyName == action.companyName && current.rootFingerprint == action.rootFingerprint)
                        retainPolicyAction(original, current)
                        if (!policyOwnerCurrent(target, client)) return@operation
                        change { it.copy(employeePolicy = original.projection(LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED)) }
                        val result = try { client.approveEmployeePolicy(current, current.headLogin, head) }
                        finally { head.fill('\u0000') }
                        when (result) {
                            is LocalCompanyAuthorityResult.Value -> {
                                retainPolicyApproval(original, result.value)
                                original.phase = LocalEmployeePolicyActivationPhase.APPROVED
                                if (policyOwnerCurrent(target, client)) presentPolicy(original, LocalSetupEmployeePolicyStage.APPROVED)
                            }
                            is LocalCompanyAuthorityResult.Unavailable -> if (policyOwnerCurrent(target, client)) policyAuthorityFailure(result)
                        }
                    }
                } catch (failure: Throwable) { head.fill('\u0000'); throw failure }
            }
        } finally { headSecret.fill('\u0000') }
    }

    override fun activateApprovedEmployeePolicy(reviewId: DomainId) {
        start(LocalSetupWork.ACTIVATING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.employeePolicyOriginal)
            val selected = requireNotNull(view.employeePolicy)
            val approval = requireNotNull(original.approval)
            requireOriginal(selected.reviewId == reviewId && selected.stage == LocalSetupEmployeePolicyStage.APPROVED &&
                selected.originalRequestId == original.requestId && selected.originalActionId == original.actionId &&
                selected.requested === original.requested && !original.activationAttempted)
            operation {
                val originals = policyOriginals(target, client) ?: return@operation
                requireOriginal(policyReference(original, originals)?.phase == LocalEmployeePolicyActivationPhase.APPROVED)
                val current = when (val read = client.recoverEmployeePolicyApproval(requireNotNull(original.actionId))) {
                    is LocalCompanyAuthorityResult.Value -> read.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (policyOwnerCurrent(target, client)) policyAuthorityFailure(read)
                        return@operation
                    }
                }
                requireOriginal(current.authorityDigest == approval.authorityDigest)
                retainPolicyApproval(original, current)
                if (!policyOwnerCurrent(target, client)) return@operation
                original.activationAttempted = true // BEFORE dispatch; only genuine APPROVED recovery can re-arm this original.
                change { it.copy(employeePolicy = original.projection(LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED)) }
                val result = client.activateEmployeePolicy(current, requireNotNull(original.requested).nextPolicy)
                if (!policyOwnerCurrent(target, client)) return@operation
                when (result) {
                    is LocalCredentialAdministrationResult.Applied -> {
                        original.phase = LocalEmployeePolicyActivationPhase.CONSUMED
                        presentPolicy(original, LocalSetupEmployeePolicyStage.APPLIED,
                            LocalSetupEmployeePolicyOutcome.APPLIED, result.eventId)
                    }
                    else -> presentPolicy(original, LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED, when (result) {
                        LocalCredentialAdministrationResult.Denied -> LocalSetupEmployeePolicyOutcome.DENIED
                        LocalCredentialAdministrationResult.Unavailable -> LocalSetupEmployeePolicyOutcome.UNAVAILABLE
                        LocalCredentialAdministrationResult.StorageUncertain -> LocalSetupEmployeePolicyOutcome.STORAGE_UNCERTAIN
                        LocalCredentialAdministrationResult.Busy -> LocalSetupEmployeePolicyOutcome.BUSY
                        is LocalCredentialAdministrationResult.Applied -> error("setup.policy-original-result-required")
                    })
                }
            }
        }
    }

    override fun lookupEmployeePolicy(reviewId: DomainId) {
        start(LocalSetupWork.LOOKING_UP_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.employeePolicyOriginal)
            requireOriginal(view.employeePolicy?.let { it.reviewId == reviewId && it.originalRequestId == original.requestId &&
                it.stage != LocalSetupEmployeePolicyStage.DEFINITION } == true)
            operation { inspectPolicyOriginal(target, client, original.requestId) }
        }
    }

    override fun finishEmployeePolicy(reviewId: DomainId) {
        start(LocalSetupWork.READING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.employeePolicyOriginal)
            val selected = requireNotNull(view.employeePolicy)
            requireOriginal(selected.reviewId == reviewId && selected.originalRequestId == original.requestId &&
                ((!original.preparationAttempted && selected.stage == LocalSetupEmployeePolicyStage.DEFINITION) ||
                    selected.stage in setOf(LocalSetupEmployeePolicyStage.APPLIED, LocalSetupEmployeePolicyStage.NOT_RECORDED)))
            operation {
                if (original.preparationAttempted) {
                    val originals = policyOriginals(target, client) ?: return@operation
                    requireOriginal(policyReference(original, originals)?.phase in TERMINAL_EMPLOYEE_POLICY_PHASES)
                    inspectPolicyOriginal(target, client, original.requestId, originals)
                    requireOriginal(view.employeePolicy?.stage in setOf(
                        LocalSetupEmployeePolicyStage.APPLIED, LocalSetupEmployeePolicyStage.NOT_RECORDED))
                }
                if (!policyOwnerCurrent(target, client)) return@operation
                target.employeePolicyOriginal = null
                change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED,
                    employeePolicy = null, employeePolicies = null, problem = null) }
            }
        }
    }

    override fun openRetainedClientReadmission() {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING,
            LocalSetupPhase.CHOOSE_ROUTE), allowRetainedClientReadmission = true) {
            val original = freshTargetOriginal ?: LocalSetupFreshDeviceTargetOriginal().also { freshTargetOriginal = it }
            operation {
                requireFreshPairingJournal().target()?.let { original.retainRecord(it) }
                requireOriginal(original.record != null)
                val old = native as? FreshDeviceTarget
                val lan = lanAttachment
                if (lan != null) {
                    requireOriginal(lan is LanClient && old != null && lan.owner === old)
                    lanLaunchRecord?.retainStop()
                    closeLanOwned(lan) // Withdraws authentication and awaits every actual journal/RPC close.
                    old!!.value.close() // Release the outer target slot only after that confirmed close.
                    withSetupLock(gate) {
                        requireOriginal(lanAttachment === lan && native === old && lan.status == LocalSetupLanStatus.CLOSED)
                        lanAttachment = null; native = null
                    }
                }
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE)
                val owner = (native as? FreshDeviceTarget) ?: acquireFreshTarget(original, null) ?: return@operation
                if (!readFreshTarget(owner, original)) return@operation
                val action = requireNotNull(original.responseActionId)
                val approved = when (val read = owner.value.recoverApprovedMaster(action)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> read.value
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> { freshTargetFailure(original, read.reason); return@operation }
                }
                if (!freshTargetCurrent(owner, original)) return@operation
                original.retainVerifiedMaster(approved)
                val retained = LocalSetupRetainedReadmissionOriginal(requireNotNull(original.identity), approved)
                retainedReadmissionOriginal = retained
                presentRetainedReadmission(retained)
                readRetainedReadmission(owner, original, retained)
            }
        }
    }

    override fun importRetainedReadmissionDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) {
        start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            requireOriginal(kind == LocalSetupPairingDocumentKind.CHALLENGE || kind == LocalSetupPairingDocumentKind.APPROVED_MASTER)
            requireOriginal(!retained.recoveryRequired && (kind != LocalSetupPairingDocumentKind.APPROVED_MASTER ||
                retained.possession != null && !retained.approvalAttempted))
            val documents = requireNotNull(pairingDocuments)
            operation {
                val result = documents.importDocument(kind) { retainedReadmissionCurrent(owner, original, retained) }
                if (!retainedReadmissionCurrent(owner, original, retained)) return@operation
                when (result) {
                    is LocalSetupPairingDocumentImportResult.Completed -> {
                        if (!retainImportedFreshDocument(result, kind) { bytes ->
                            if (kind == LocalSetupPairingDocumentKind.CHALLENGE) retained.retainChallenge(LocalDevicePairingChallenge.decode(bytes))
                            else retained.retainTransfer(LocalDevicePairingMasterTransfer.decode(bytes))
                        }) return@operation
                        retained.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.IMPORTED, result.byteCount)
                    }
                    LocalSetupPairingDocumentImportResult.Cancelled ->
                        retained.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.CANCELLED)
                    is LocalSetupPairingDocumentImportResult.Unavailable -> { freshDocumentFailure(result.problem); return@operation }
                }
                presentRetainedReadmission(retained)
            }
        }
    }

    override fun respondRetainedReadmission(reviewId: DomainId) {
        start(LocalSetupWork.RESPONDING_FRESH_DEVICE_CHALLENGE, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            val challenge = requireNotNull(retained.challenge)
            requireOriginal(!retained.responseAttempted && !retained.recoveryRequired)
            operation {
                if (!retainedReadmissionCurrent(owner, original, retained) || !freshPresentationOpen()) return@operation
                retained.responseAttempted = true
                presentRetainedReadmission(retained)
                // The native signed allocation/response intent is forced before any signature;
                // an interrupted attempt is recovered from that exact original, never replaced.
                when (val result = owner.value.respondReadmission(challenge)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (retainedReadmissionCurrent(owner, original, retained)) {
                        retained.retainPossession(result.value); presentRetainedReadmission(retained)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (retainedReadmissionCurrent(owner, original, retained)) {
                        presentRetainedReadmission(retained); freshDocumentFailure(result.reason.toSetupProblem())
                    }
                }
            }
        }
    }

    override fun verifyRetainedReadmission(reviewId: DomainId) {
        start(LocalSetupWork.VERIFYING_APPROVED_PAIRING_MASTER, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            val transfer = requireNotNull(retained.transfer)
            requireOriginal(retained.possession != null && !retained.approvalAttempted && !retained.recoveryRequired)
            operation {
                if (!retainedReadmissionCurrent(owner, original, retained) || !freshPresentationOpen()) return@operation
                retained.approvalAttempted = true
                presentRetainedReadmission(retained)
                when (val result = owner.value.importApprovedMaster(transfer)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (retainedReadmissionCurrent(owner, original, retained)) {
                        retained.retainVerified(result.value); presentRetainedReadmission(retained)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (retainedReadmissionCurrent(owner, original, retained)) {
                        presentRetainedReadmission(retained); freshDocumentFailure(result.reason.toSetupProblem())
                    }
                }
            }
        }
    }

    override fun recoverRetainedReadmission(reviewId: DomainId) {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            operation { readRetainedReadmission(owner, original, retained) }
        }
    }

    override fun exportRetainedReadmissionPossession(reviewId: DomainId) {
        start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            val possession = requireNotNull(retained.possession)
            val documents = requireNotNull(pairingDocuments)
            operation {
                val bytes = possession.copyWireBytes()
                val result = try { documents.exportDocument(LocalSetupPairingDocumentKind.POSSESSION, bytes) {
                    retainedReadmissionCurrent(owner, original, retained)
                } } finally { bytes.fill(0) }
                if (!retainedReadmissionCurrent(owner, original, retained)) return@operation
                retained.document = LocalSetupPairingDocumentView(LocalSetupPairingDocumentKind.POSSESSION, when (result) {
                    LocalSetupPairingDocumentExportResult.Completed -> LocalSetupPairingDocumentOutcome.EXPORTED
                    LocalSetupPairingDocumentExportResult.Cancelled -> LocalSetupPairingDocumentOutcome.CANCELLED
                    is LocalSetupPairingDocumentExportResult.Unavailable -> LocalSetupPairingDocumentOutcome.UNAVAILABLE
                })
                presentRetainedReadmission(retained)
            }
        }
    }

    override fun finishRetainedReadmission(reviewId: DomainId) {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            requireOriginal(retained.verified != null && !retained.recoveryRequired)
            operation {
                if (!readRetainedReadmission(owner, original, retained) || retained.verified == null) return@operation
                // Keep the SAME initial credential/journal action. A new current native/RPC
                // binding and employee sign-in follow; no old authentication is republished.
                if (!readFreshTarget(owner, original)) { presentRetainedReadmission(retained); return@operation }
                when (val old = owner.value.recoverApprovedMaster(requireNotNull(original.responseActionId))) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (freshTargetCurrent(owner, original)) {
                        original.retainVerifiedMaster(old.value)
                        retainedReadmissionOriginal = null
                        presentFreshTarget(original, freshTargetStage(original))
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                        presentRetainedReadmission(retained); freshDocumentFailure(old.reason.toSetupProblem())
                    }
                }
            }
        }
    }

    private fun requireRetainedReadmission(reviewId: DomainId): LocalSetupRetainedReadmissionOriginal {
        requireOriginal(view.retainedReadmission?.reviewId == reviewId)
        return requireNotNull(retainedReadmissionOriginal)
    }

    private fun retainedReadmissionCurrent(owner: FreshDeviceTarget, original: LocalSetupFreshDeviceTargetOriginal,
        retained: LocalSetupRetainedReadmissionOriginal): Boolean = freshTargetCurrent(owner, original) &&
        withSetupLock(gate) { retainedReadmissionOriginal === retained }

    private fun presentRetainedReadmission(retained: LocalSetupRetainedReadmissionOriginal) = change {
        it.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, freshDevicePairing = null,
            retainedReadmission = retained.projection(), problem = null)
    }

    private suspend fun readRetainedReadmission(owner: FreshDeviceTarget, original: LocalSetupFreshDeviceTargetOriginal,
        retained: LocalSetupRetainedReadmissionOriginal): Boolean {
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val currentReference = owner.value.original()
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val reference = when (val read = currentReference) {
            is LocalSetupFreshDeviceTargetResult.Value -> read.value
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                retained.recoveryRequired = true; presentRetainedReadmission(retained); freshDocumentFailure(read.reason.toSetupProblem()); return false
            }
        }
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val actionId = reference.originalPairingActionId
        if (actionId == retained.journalOriginal.originalPairingActionId) {
            presentRetainedReadmission(retained)
            return !retained.responseAttempted
        }
        val currentAction = requireNotNull(actionId)
        val currentChallenge = owner.value.recoverChallenge(currentAction)
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        when (val read = currentChallenge) {
            is LocalSetupFreshDeviceTargetResult.Value -> retained.retainChallenge(read.value)
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                retained.recoveryRequired = true; presentRetainedReadmission(retained); freshDocumentFailure(read.reason.toSetupProblem()); return false
            }
        }
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val currentPossession = owner.value.recoverPossession(currentAction)
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        when (val read = currentPossession) {
            is LocalSetupFreshDeviceTargetResult.Value -> retained.retainPossession(read.value)
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                retained.recoveryRequired = true; presentRetainedReadmission(retained); freshDocumentFailure(read.reason.toSetupProblem()); return false
            }
        }
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val currentApproval = owner.value.recoverApprovedMaster(currentAction)
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        when (val read = currentApproval) {
            is LocalSetupFreshDeviceTargetResult.Value -> retained.retainVerified(read.value)
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                // No unavailable read establishes absence or approval. Keep exact possession
                // for the separately imported certificate; unknown prior import stays held.
                presentRetainedReadmission(retained)
                if (retained.approvalAttempted || read.reason != SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                    freshDocumentFailure(read.reason.toSetupProblem())
                return false
            }
        }
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        presentRetainedReadmission(retained)
        return true
    }

    override fun chooseFreshDeviceTarget() {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.CHOOSE_ROUTE)) {
            requireOriginal(native == null)
            operation {
                val saved = requireFreshPairingJournal().target()
                val original = LocalSetupFreshDeviceTargetOriginal()
                saved?.let { original.retainRecord(it) }
                freshTargetOriginal = original
                presentFreshTarget(original, if (saved == null) LocalSetupFreshDevicePairingStage.TARGET_INPUT
                    else LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE)
            }
        }
    }

    override fun reviewFreshDeviceTarget(input: LocalSetupFreshDeviceTargetInput) {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val original = requireNotNull(freshTargetOriginal)
            requireOriginal(native == null && view.freshDevicePairing?.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET &&
                view.freshDevicePairing?.stage in setOf(LocalSetupFreshDevicePairingStage.TARGET_INPUT,
                    LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW) && !original.preparationEntered && original.record == null)
            val copied = LocalSetupFreshDeviceTargetInput(input.scope, input.capabilities, input.appId, input.deviceName)
            requireOriginal(matchesReviewedTargetNamespace(copied))
            operation {
                requireOriginal(requireFreshPairingJournal().target() == null)
                original.intentId = DomainId.random(); original.input = copied
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW)
            }
        }
    }

    override fun prepareFreshDeviceTarget(reviewId: DomainId) {
        start(LocalSetupWork.PREPARING_FRESH_DEVICE_TARGET, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val original = requireNotNull(freshTargetOriginal)
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            requireOriginal(native == null && view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW &&
                !original.preparationEntered && original.record == null)
            val input = requireNotNull(original.input); val intentId = requireNotNull(original.intentId)
            requireOriginal(matchesReviewedTargetNamespace(input))
            operation {
                val journal = requireFreshPairingJournal()
                requireOriginal(journal.target() == null)
                original.preparationEntered = true // A thrown force cannot re-arm this lifetime.
                original.retainRecord(journal.beginTarget(intentId, input.scope, input.capabilities, input.appId, input.deviceName))
                original.retainRecord(journal.markTargetPreparation(intentId))
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED)
                if (!freshPresentationOpen()) return@operation
                val owner = acquireFreshTarget(original, input) ?: return@operation
                if (freshTargetCurrent(owner, original)) readFreshTarget(owner, original)
            }
        }
    }

    override fun inspectOriginalFreshDeviceTarget() {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            requireOriginal(native == null || native is FreshDeviceTarget)
            operation {
                val saved = requireFreshPairingJournal().target()
                val original = freshTargetOriginal ?: LocalSetupFreshDeviceTargetOriginal().also { freshTargetOriginal = it }
                saved?.let { original.retainRecord(it) }
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE)
                val owner = (native as? FreshDeviceTarget) ?: acquireFreshTarget(original, null) ?: return@operation
                if (freshTargetCurrent(owner, original)) readFreshTarget(owner, original)
            }
        }
    }

    override fun acquireFreshDeviceSdkIdentity(reviewId: DomainId) {
        start(LocalSetupWork.ACQUIRING_FRESH_DEVICE_SDK, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            requireOriginal(view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_KEY_READY &&
                !original.sdkEntered && original.record != null)
            val input = requireNotNull(original.input); val intentId = requireNotNull(original.intentId)
            requireOriginal(matchesReviewedTargetNamespace(input))
            operation {
                if (!readFreshTarget(owner, original)) return@operation
                requireOriginal(original.reference?.phase == LocalDevicePairingTargetPhase.KEY_READY && !original.sdkEntered)
                if (!freshTargetEffectCurrent(owner, original)) return@operation
                original.sdkEntered = true
                original.retainRecord(requireFreshPairingJournal().markTargetSdkAttempt(intentId))
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED)
                if (!freshTargetEffectCurrent(owner, original)) return@operation
                when (val result = owner.value.acquireSdkIdentity(AppId(input.appId), input.deviceName)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (freshTargetCurrent(owner, original)) {
                        original.retainIdentity(result.value)
                        original.retainRecord(requireFreshPairingJournal().retainTargetSdkIdentity(intentId, result.value))
                        readFreshTarget(owner, original)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (freshTargetCurrent(owner, original)) freshTargetFailure(original, result.reason)
                }
            }
        }
    }

    override fun openFreshDevicePairing() {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.INSTALLATION_RETAINED,
            LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            operation {
                val inventory = freshMasterInventory(target, client) ?: return@operation
                val selected = target.freshPairingOriginal
                val requestId = selected?.takeIf { it.preparationEntered || it.record != null }?.requestId
                    ?: inventory.blockedRequestId ?: inventory.records.singleOrNull()?.identity?.requestId
                if (requestId != null) inspectFreshMaster(target, client, requestId, inventory)
                else {
                    val original = selected ?: LocalSetupFreshDeviceMasterOriginal(deviceAdmissionContext(target), DomainId.random())
                        .also { target.freshPairingOriginal = it }
                    presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT, inventory)
                }
            }
        }
    }

    override fun beginDeviceReadmission(deviceId: DomainId, mode: com.ukkera.pos.security.LocalDeviceReadmissionModeV1) {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.DEVICE_ADMISSION,
            LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            operation {
                val inventory = freshMasterInventory(target, client) ?: return@operation
                requireFreshMasterCanBegin(target, client, inventory)
                val nativeOriginals = client.retainedDevicePairings()
                requireOriginal(nativeOriginals is LocalCompanyAuthorityResult.Value && nativeOriginals.value.any { it.deviceId == deviceId })
                val selection = com.ukkera.pos.app.setup.LocalSetupDeviceReadmissionSelection(deviceId, mode)
                val original = LocalSetupFreshDeviceMasterOriginal(deviceAdmissionContext(target), DomainId.random(), selection)
                target.freshPairingOriginal = original
                withSetupLock(gate) { stopLanPairingCourierLocked() }
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT, inventory)
            }
        }
    }

    override fun beginFreshDevicePairing() {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            operation {
                val inventory = freshMasterInventory(target, client) ?: return@operation
                requireFreshMasterCanBegin(target, client, inventory)
                target.freshPairingOriginal?.let { requireOriginal(!it.preparationEntered && it.record == null ||
                    it.requestId in target.confirmedFreshPairingRequests) }
                val original = LocalSetupFreshDeviceMasterOriginal(deviceAdmissionContext(target), DomainId.random())
                target.freshPairingOriginal = original
                withSetupLock(gate) { stopLanPairingCourierLocked() }
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT, inventory)
            }
        }
    }

    override fun inspectFreshDevicePairing(originalRequestId: DomainId) {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            operation {
                withSetupLock(gate) {
                    if (target.freshPairingOriginal?.requestId != originalRequestId) stopLanPairingCourierLocked()
                }
                inspectFreshMaster(target, client, originalRequestId)
            }
        }
    }

    override fun prepareFreshDeviceChallenge(reviewId: DomainId) {
        start(LocalSetupWork.PREPARING_FRESH_DEVICE_CHALLENGE, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            requireOriginal(view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_REVIEW &&
                !original.preparationEntered && original.record == null)
            val identity = requireNotNull(original.identity)
            requireOriginal(identity.appId == compositionProfile().appId(original.context.scope))
            operation {
                val inventory = freshMasterInventory(target, client) ?: return@operation
                requireFreshMasterCanBegin(target, client, inventory)
                if (!freshMasterEffectCurrent(target, client, original)) return@operation
                val readmission = original.readmission?.let { selected ->
                    when (val data = client.prepareDeviceReadmissionData(original.requestId, selected.retiredDeviceId, identity, selected.mode)) {
                        is LocalCompanyAuthorityResult.Value -> data.value.also { input ->
                            requireOriginal(input.mode == selected.mode && input.retiredAdmission.deviceId == selected.retiredDeviceId &&
                                input.request.requestId == original.requestId && sameFreshIdentity(input.sdkIdentity, identity))
                        }
                        is LocalCompanyAuthorityResult.Unavailable -> { freshMasterFailure(original, data); return@operation }
                    }
                }
                if (!freshMasterEffectCurrent(target, client, original)) return@operation
                original.preparationEntered = true
                original.retainRecord(requireFreshPairingJournal().beginMaster(original.context, original.requestId, identity, original.readmission))
                original.retainRecord(requireFreshPairingJournal().markMasterPreparation(original.context, original.requestId))
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_PREPARATION_UNRESOLVED, inventory)
                if (!freshMasterEffectCurrent(target, client, original)) return@operation
                when (val result = if (readmission == null) client.prepareSdkBoundDevicePairing(original.requestId, identity)
                    else client.prepareDeviceReadmission(readmission)) {
                    is LocalCompanyAuthorityResult.Value -> if (freshMasterCurrent(target, client, original)) {
                        val prepared = result.value
                        original.retainAction(prepared)
                        val retained = requireFreshPairingJournal().retainMasterAction(original.context, original.requestId, prepared)
                        original.retainRecord(retained)
                        if (readmission == null) {
                            requireOriginal(prepared.phase == LocalDevicePairingPhase.PREPARED &&
                                prepared.possession == null && isSdkBoundDeviceAdmissionOriginal(target, prepared))
                            if (!freshMasterCurrent(target, client, original)) return@operation
                            // Publish the exact unsigned native result from this call. The
                            // separate Export action still re-reads the retained original.
                            original.nativeConfirmed = true
                            presentFreshMaster(original, freshMasterStage(original), FreshMasterInventory(
                                inventory.records + retained, inventory.originals, blockedRequestId = original.requestId))
                        } else {
                            inspectFreshMaster(target, client, original.requestId)
                        }
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (freshMasterCurrent(target, client, original))
                        freshMasterFailure(original, result)
                }
            }
        }
    }

    override fun importFreshDeviceIdentity(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.SDK_IDENTITY)
    override fun importFreshDeviceChallenge(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.CHALLENGE)
    override fun importFreshDevicePossession(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.POSSESSION)
    override fun importApprovedPairingMaster(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.APPROVED_MASTER)
    override fun importUnsignedDevicePairingRetirement(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT)

    private fun importFreshDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) {
        start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId)
            val documents = requireNotNull(pairingDocuments)
            if (kind == LocalSetupPairingDocumentKind.CHALLENGE || kind == LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT ||
                kind == LocalSetupPairingDocumentKind.APPROVED_MASTER) {
                val owner = requireFreshTarget(); val original = owner.original
                requireOriginal(selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET && original.identity != null)
                operation {
                    if (kind == LocalSetupPairingDocumentKind.APPROVED_MASTER) {
                        requireOriginal(!original.continuationAttempted)
                        if (!readFreshTarget(owner, original)) return@operation
                        requireOriginal(original.possession != null)
                    }
                    val result = documents.importDocument(kind) { freshTargetCurrent(owner, original) }
                    if (!freshTargetCurrent(owner, original)) return@operation
                    when (result) {
                        is LocalSetupPairingDocumentImportResult.Completed -> {
                            if (!retainImportedFreshDocument(result, kind) { bytes ->
                                if (kind == LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT) original.retainRetirement(LocalDevicePairingUnsignedRetirement.decode(bytes))
                                else if (kind == LocalSetupPairingDocumentKind.APPROVED_MASTER)
                                    original.retainMasterTransfer(LocalDevicePairingMasterTransfer.decode(bytes))
                                else {
                                    requireOriginal(!original.continuationAttempted && (original.responseCycle == 0 || original.continuationConfirmed))
                                    original.retainChallenge(LocalDevicePairingChallenge.decode(bytes))
                                }
                            }) return@operation
                            original.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.IMPORTED, result.byteCount)
                            presentFreshTarget(original, freshTargetStage(original))
                        }
                        LocalSetupPairingDocumentImportResult.Cancelled -> {
                            original.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.CANCELLED)
                            presentFreshTarget(original, freshTargetStage(original))
                        }
                        is LocalSetupPairingDocumentImportResult.Unavailable -> freshDocumentFailure(result.problem)
                    }
                }
            } else {
                val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.freshPairingOriginal)
                requireOriginal(selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER &&
                    (kind != LocalSetupPairingDocumentKind.POSSESSION || original.action != null))
                operation {
                    val result = documents.importDocument(kind) { freshMasterCurrent(target, client, original) }
                    if (!freshMasterCurrent(target, client, original)) return@operation
                    when (result) {
                        is LocalSetupPairingDocumentImportResult.Completed -> {
                            if (!retainImportedFreshDocument(result, kind) { bytes ->
                                when (kind) {
                                    LocalSetupPairingDocumentKind.SDK_IDENTITY -> original.retainIdentity(LocalDevicePairingSdkIdentityV2.decode(bytes))
                                    LocalSetupPairingDocumentKind.POSSESSION -> original.retainPossession(LocalDevicePairingPossession.decode(bytes))
                                    LocalSetupPairingDocumentKind.CHALLENGE, LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT,
                                    LocalSetupPairingDocumentKind.APPROVED_MASTER -> throw OriginalRequired()
                                }
                            }) return@operation
                            original.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.IMPORTED, result.byteCount)
                            presentFreshMaster(original, freshMasterStage(original))
                        }
                        LocalSetupPairingDocumentImportResult.Cancelled -> {
                            original.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.CANCELLED)
                            presentFreshMaster(original, freshMasterStage(original))
                        }
                        is LocalSetupPairingDocumentImportResult.Unavailable -> freshDocumentFailure(result.problem)
                    }
                }
            }
        }
    }

    private fun retainImportedFreshDocument(result: LocalSetupPairingDocumentImportResult.Completed,
        expected: LocalSetupPairingDocumentKind, retain: (ByteArray) -> Unit): Boolean {
        val bytes = result.copyBytes()
        return try {
            requireOriginal(result.kind == expected && bytes.size in 1..expected.maximumBytes)
            retain(bytes); true
        } catch (_: Exception) { freshDocumentFailure(LocalSetupProblem.INVALID_INPUT); false }
        finally { bytes.fill(0) }
    }

    override fun verifyApprovedPairingMaster(reviewId: DomainId) {
        start(LocalSetupWork.VERIFYING_APPROVED_PAIRING_MASTER, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val transfer = requireNotNull(original.masterTransfer)
            requireOriginal(!original.masterImportEntered && original.verifiedMaster == null)
            operation {
                if (!readFreshTarget(owner, original)) return@operation
                requireOriginal(original.possession != null && transfer.originalActionId == original.responseActionId)
                if (!freshTargetEffectCurrent(owner, original)) return@operation
                original.masterImportEntered = true
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_MASTER_UNRESOLVED)
                when (val result = owner.value.importApprovedMaster(transfer)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> {
                        if (!freshTargetCurrent(owner, original)) return@operation
                        original.retainVerifiedMaster(result.value)
                        presentFreshTarget(original, freshTargetStage(original))
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                        if (freshTargetCurrent(owner, original)) {
                            presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_MASTER_UNRESOLVED)
                            freshDocumentFailure(result.reason.toSetupProblem())
                        }
                    }
                }
            }
        }
    }

    override fun recoverApprovedPairingMaster(reviewId: DomainId) {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            operation {
                if (!readFreshTarget(owner, original)) return@operation
                val actionId = requireNotNull(original.responseActionId)
                when (val result = owner.value.recoverApprovedMaster(actionId)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> {
                        if (!freshTargetCurrent(owner, original)) return@operation
                        original.retainVerifiedMaster(result.value)
                        presentFreshTarget(original, freshTargetStage(original))
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                        if (freshTargetCurrent(owner, original)) freshDocumentFailure(result.reason.toSetupProblem())
                    }
                }
            }
        }
    }

    override fun respondFreshDeviceChallenge(reviewId: DomainId) {
        start(LocalSetupWork.RESPONDING_FRESH_DEVICE_CHALLENGE, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            requireOriginal(view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_CHALLENGE_REVIEW &&
                !original.responseEntered && original.record != null)
            val challenge = requireNotNull(original.challenge); val intentId = requireNotNull(original.intentId)
            requireFreshRpcNamespace(requireNotNull(original.identity), targetCompositionProfile(owner.value))
            operation {
                if (!readFreshTarget(owner, original)) return@operation
                requireFreshChallengeIdentity(challenge, requireNotNull(original.identity))
                requireOriginal(!original.responseEntered)
                if (!freshTargetEffectCurrent(owner, original)) return@operation
                original.responseEntered = true
                if (original.responseCycle == 0) original.retainRecord(requireFreshPairingJournal().markTargetResponse(intentId, challenge))
                else {
                    requireOriginal(original.continuationConfirmed)
                    requireFreshPairingJournal().markSuccessorTargetResponse(intentId, challenge)
                    original.retainCycles(requireFreshPairingJournal().responseCycles(intentId))
                }
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED)
                if (!freshTargetEffectCurrent(owner, original)) return@operation
                when (val result = owner.value.respond(challenge)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (freshTargetCurrent(owner, original)) {
                        original.retainPossession(result.value)
                        if (original.responseCycle == 0) original.retainRecord(requireFreshPairingJournal().retainTargetPossession(intentId, result.value))
                        else {
                            requireFreshPairingJournal().retainSuccessorTargetPossession(intentId, result.value)
                            original.retainCycles(requireFreshPairingJournal().responseCycles(intentId))
                        }
                        readFreshTarget(owner, original)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (freshTargetCurrent(owner, original)) freshTargetFailure(original, result.reason)
                }
            }
        }
    }

    override fun proveFreshDeviceTarget(reviewId: DomainId) {
        start(LocalSetupWork.PROVING_FRESH_DEVICE_TARGET, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            requireOriginal(view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.MASTER_POSSESSION_REVIEW &&
                !original.proofEntered && original.record != null)
            val possession = requireNotNull(original.possession)
            requireFreshRpcNamespace(requireNotNull(original.identity))
            operation {
                if (!readFreshMasterAction(target, client, original)) return@operation
                requireOriginal(original.action?.phase == LocalDevicePairingPhase.PREPARED && !original.proofEntered)
                requireFreshPossession(requireNotNull(original.action).challenge, possession)
                if (!freshMasterEffectCurrent(target, client, original)) return@operation
                original.proofEntered = true
                original.nativeConfirmed = false
                original.retainRecord(requireFreshPairingJournal().markMasterProof(original.context, original.requestId, possession))
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_PROOF_UNRESOLVED)
                if (!freshMasterEffectCurrent(target, client, original)) return@operation
                when (val result = client.proveDevicePairingTarget(requireNotNull(original.action), possession)) {
                    is LocalCompanyAuthorityResult.Value -> if (freshMasterCurrent(target, client, original)) {
                        original.retainAction(result.value)
                        requireOriginal(result.value.phase == LocalDevicePairingPhase.TARGET_PROVED &&
                            result.value.possession?.let { sameFreshPossession(it, possession) } == true)
                        // Only another actual retained-original review publishes handoff eligibility.
                        inspectFreshMaster(target, client, original.requestId)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (freshMasterCurrent(target, client, original))
                        freshMasterFailure(original, result)
                }
            }
        }
    }

    override fun reviewUnsignedDevicePairingRetirement(reviewId: DomainId) {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            operation {
                if (!readFreshMasterAction(target, client, original)) return@operation
                requireUnsignedRetirementCandidate(target, client, original)
                original.retirementReview = true
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW)
            }
        }
    }

    private suspend fun requireUnsignedRetirementCandidate(target: Target, client: LocalSetupClient,
        original: LocalSetupFreshDeviceMasterOriginal) {
        requireOriginal(original.nativeConfirmed && !original.retirementEntered && original.action?.phase in setOf(
            LocalDevicePairingPhase.PREPARED, LocalDevicePairingPhase.TARGET_PROVED))
        val inventory = deviceAdmissionInventory(target, client) ?: throw OriginalRequired()
        requireOriginal(freshMasterEffectCurrent(target, client, original))
        // Do not reinterpret head/admission uncertainty as pairing retirement or no effect.
        requireOriginal(inventory.records.none { it.identity.actionId == original.action?.originalActionId &&
            (it.headAttempted || it.admissionAttempted) } && target.deviceAdmissionOriginal?.let {
            it.actionId != original.action?.originalActionId || !it.unresolvedAttempt } != false)
        requireOriginal(blockedDeviceAdmission(target, inventory) == null)
    }

    override fun retireUnsignedDevicePairing(reviewId: DomainId) {
        start(LocalSetupWork.RETIRING_UNSIGNED_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            requireOriginal(view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW && original.retirementReview)
            operation {
                if (!readFreshMasterAction(target, client, original)) return@operation
                requireUnsignedRetirementCandidate(target, client, original)
                original.retainRecord(requireFreshPairingJournal().markMasterRetirement(original.context, original.requestId))
                original.retirementReview = false; original.nativeConfirmed = false
                target.confirmedFreshPairingRequests.remove(original.requestId)
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED)
                if (!freshMasterEffectCurrent(target, client, original)) return@operation
                when (val retired = client.retireKnownUnsignedDevicePairing(requireNotNull(original.action).originalActionId)) {
                    is LocalCompanyAuthorityResult.Value -> if (freshMasterCurrent(target, client, original)) {
                        original.retainRetirement(retired.value)
                        original.retainRecord(requireFreshPairingJournal().retainMasterRetirement(original.context, original.requestId, retired.value))
                        if (readFreshMasterAction(target, client, original)) presentFreshMaster(original, freshMasterStage(original))
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (freshMasterCurrent(target, client, original)) freshMasterFailure(original, retired)
                }
            }
        }
    }

    override fun continueUnsignedDevicePairing(reviewId: DomainId) {
        start(LocalSetupWork.CONTINUING_UNSIGNED_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget(); val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            requireOriginal(view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_RETIREMENT_REVIEW && !original.continuationAttempted)
            val certificate = requireNotNull(original.retirement); val intentId = requireNotNull(original.intentId)
            requireFreshRpcNamespace(requireNotNull(original.identity), targetCompositionProfile(owner.value))
            operation {
                if (!readFreshTarget(owner, original)) return@operation
                requireOriginal(original.retirement === certificate && (!original.responseEntered || original.possession != null))
                val responseId = requireNotNull(original.reference?.originalResponseId)
                if (!freshTargetEffectCurrent(owner, original)) return@operation
                val journal = requireFreshPairingJournal()
                journal.markTargetContinuation(intentId, certificate, responseId)
                original.retainCycles(journal.responseCycles(intentId))
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED)
                if (!freshTargetEffectCurrent(owner, original)) return@operation
                when (val continued = owner.value.beginAfterKnownUnsigned(certificate)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (freshTargetCurrent(owner, original)) {
                        journal.retainTargetContinuation(intentId, certificate, continued.value)
                        original.retainCycles(journal.responseCycles(intentId)); original.retainReference(continued.value)
                        readFreshTarget(owner, original)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (freshTargetCurrent(owner, original)) freshTargetFailure(original, continued.reason)
                }
            }
        }
    }

    override fun recoverFreshDevicePairing(reviewId: DomainId) {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId)
            when (selected.role) {
                LocalSetupFreshDevicePairingRole.FRESH_TARGET -> {
                    val original = requireNotNull(freshTargetOriginal)
                    operation {
                        requireFreshPairingJournal().target()?.let { original.retainRecord(it) }
                        val owner = (native as? FreshDeviceTarget) ?: acquireFreshTarget(original, null) ?: return@operation
                        readFreshTarget(owner, original)
                    }
                }
                LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER -> {
                    val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
                    val original = requireNotNull(target.freshPairingOriginal)
                    operation {
                        if (!original.preparationEntered && original.record == null) presentFreshMaster(original, freshMasterStage(original))
                        else inspectFreshMaster(target, client, original.requestId)
                    }
                }
            }
        }
    }

    override fun exportFreshDeviceDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) {
        start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId)
            val documents = requireNotNull(pairingDocuments)
            if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET) {
                val owner = requireFreshTarget(); val original = owner.original
                requireOriginal(kind == LocalSetupPairingDocumentKind.SDK_IDENTITY || kind == LocalSetupPairingDocumentKind.POSSESSION)
                operation {
                    if (!readFreshTarget(owner, original, readPossession = kind == LocalSetupPairingDocumentKind.POSSESSION)) return@operation
                    val bytes = when (kind) {
                        LocalSetupPairingDocumentKind.SDK_IDENTITY -> requireNotNull(original.identity).copyWireBytes()
                        LocalSetupPairingDocumentKind.POSSESSION -> requireNotNull(original.possession).copyWireBytes()
                        LocalSetupPairingDocumentKind.CHALLENGE, LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT,
                        LocalSetupPairingDocumentKind.APPROVED_MASTER -> throw OriginalRequired()
                    }
                    try {
                        requireOriginal(bytes.size in 1..kind.maximumBytes)
                        if (!freshTargetCurrent(owner, original)) return@operation
                        val result = documents.exportDocument(kind, bytes) { freshTargetCurrent(owner, original) }
                        if (!freshTargetCurrent(owner, original)) return@operation
                        original.document = freshExportResult(kind, bytes.size, result)
                        presentFreshTarget(original, freshTargetStage(original))
                        if (result is LocalSetupPairingDocumentExportResult.Unavailable) freshDocumentFailure(result.problem)
                    } finally { bytes.fill(0) }
                }
            } else {
                val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.freshPairingOriginal)
                requireOriginal(kind == LocalSetupPairingDocumentKind.CHALLENGE || kind == LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT ||
                    kind == LocalSetupPairingDocumentKind.APPROVED_MASTER)
                operation {
                    if (!readFreshMasterAction(target, client, original)) return@operation
                    val bytes = if (kind == LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT) {
                        requireOriginal(original.nativeConfirmed && original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED)
                        requireNotNull(original.retirement).copyWireBytes()
                    } else if (kind == LocalSetupPairingDocumentKind.APPROVED_MASTER) {
                        requireOriginal(original.nativeConfirmed && original.action?.phase == LocalDevicePairingPhase.APPROVED)
                        val approval = when (val read = client.recoverDevicePairingApproval(requireNotNull(original.action).originalActionId)) {
                            is LocalCompanyAuthorityResult.Value -> read.value
                            is LocalCompanyAuthorityResult.Unavailable -> {
                                if (freshMasterCurrent(target, client, original)) freshDocumentFailure(authorityProblem(read))
                                return@operation
                            }
                        }
                        if (!freshMasterCurrent(target, client, original)) return@operation
                        requireOriginal(approval.originalActionId == original.action?.originalActionId &&
                            approval.challengeDigest == original.action?.challenge?.challengeDigest)
                        LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes()
                    } else requireNotNull(original.action).challenge.copyWireBytes()
                    try {
                        requireOriginal(bytes.size in 1..kind.maximumBytes)
                        if (!freshMasterCurrent(target, client, original)) return@operation
                        val result = documents.exportDocument(kind, bytes) { freshMasterCurrent(target, client, original) }
                        if (!freshMasterCurrent(target, client, original)) return@operation
                        original.document = freshExportResult(kind, bytes.size, result)
                        presentFreshMaster(original, freshMasterStage(original))
                        if (result is LocalSetupPairingDocumentExportResult.Unavailable) freshDocumentFailure(result.problem)
                    } finally { bytes.fill(0) }
                }
            }
        }
    }

    override fun startLanPairingCourier(bindAddress: String) {
        withSetupLock(gate) {
            if (retiring || view.locked || view.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING ||
                view.freshDevicePairing?.role != LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER) return@withSetupLock
            val target = native as? Target ?: return@withSetupLock
            val trimmed = bindAddress.trim()
            if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(trimmed)) {
                lanPairingStatus = LocalText(
                    "Select or enter a private LAN IPv4 address (e.g. 192.168.x.x or 10.x.x.x) to host LAN pairing.",
                    "اختر أو أدخل عنوان IPv4 خاص بالشبكة المحلية (مثل 192.168.x.x أو 10.x.x.x) لاستضافة الاقتران عبر الشبكة المحلية.",
                )
                lanPairingStatusCaution = true
                publishLocked()
                return@withSetupLock
            }
            stopLanPairingCourierLocked()
            val token = DomainId.random().value.replace("-", "").lowercase()
            val courierState = LanPairingCourierState(token) {
                withSetupLock(gate) { publishLocked() }
            }
            var startedHandle: LanPairingServerHandle? = null
            try {
                val handle = startLanPairingServer(trimmed, courierState, scope)
                startedHandle = handle
                val masterRpcPort = (lanAttachment as? LanHost)?.endpoint?.port?.takeIf { it in 1..65535 } ?: 0
                val invite = LocalLanPairingInviteV1(
                    scope = target.context.materialAtOpen.coordinates.scope,
                    hostAddress = handle.boundAddress,
                    hostPort = handle.boundPort,
                    pairingToken = token,
                    masterRpcPort = masterRpcPort,
                )
                val profile = headCustody.readBranchProfile()
                val beacon = LocalLanPairingBeaconV1(
                    branchName = profile?.branchName?.ifBlank { null } ?: view.native?.branchName ?: "Main Branch",
                    companyName = view.company?.companyName ?: profile?.branchName ?: "Ukkera POS",
                    businessType = profile?.businessType ?: LocalBusinessType.RETAIL,
                    scope = invite.scope,
                    hostAddress = handle.boundAddress,
                    pairingPort = handle.boundPort,
                    sessionTag = token,
                    masterFingerprintShort = view.native?.targetFingerprint?.take(12).orEmpty(),
                    masterRpcPort = masterRpcPort,
                )
                courierState.setPublicBeacon(beacon)
                lanDiscoveryBroadcaster = startLanDiscoveryBroadcaster(beacon, scope)
                lanPairingServer = handle
                lanPairingState = courierState
                lanPairingInvite = invite
                lanPairingExpiryJob = scope.launch {
                    delay(LAN_PAIRING_SESSION_TTL)
                    withSetupLock(gate) {
                        if (lanPairingState === courierState) {
                            stopLanPairingCourierLocked()
                            lanPairingStatus = LocalText(
                                "Pairing session expired after 15 minutes. Start a new session to pair another device.",
                                "انتهت مهلة جلسة الاقتران بعد 15 دقيقة. ابدأ جلسة جديدة لاقتران جهاز آخر.",
                            )
                            lanPairingStatusCaution = false
                            publishLocked()
                        }
                    }
                }
                lanPairingStatus = LocalText(
                    "Master is visible on local Wi-Fi / LAN. Open Register Device on the new device to pair.",
                    "الجهاز الرئيسي ظاهر على الشبكة المحلية. افتح تسجيل جهاز على الجهاز الجديد للاقتران.",
                )
                lanPairingStatusCaution = false
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                runCatching { startedHandle?.close() }
                courierState.clearSecrets()
                throw cancelled
            } catch (e: Exception) {
                runCatching { startedHandle?.close() }
                courierState.clearSecrets()
                lanPairingStatus = LocalText(
                    "Could not start LAN pairing listener: ${e.message ?: "unavailable"}. Offline .bin exchange remains available.",
                    "تعذر بدء مستمع اقتران الشبكة المحلية: ${e.message ?: "غير متاح"}. يظل تبادل ملفات .bin غير المتصل متاحًا.",
                )
                lanPairingStatusCaution = true
            }
            publishLocked()
        }
    }

    override fun stopLanPairingCourier() {
        withSetupLock(gate) {
            stopLanPairingCourierLocked()
            publishLocked()
        }
    }

    override fun acceptLanPairingInvite(rawCode: String) {
        withSetupLock(gate) {
            if (retiring || view.locked || view.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING ||
                view.freshDevicePairing?.role != LocalSetupFreshDevicePairingRole.FRESH_TARGET) return@withSetupLock
            val parsed = LocalLanPairingInviteV1.parse(rawCode)
            if (parsed == null) {
                lanPairingStatus = LocalText(
                    "Invalid pairing code. Select your store from LAN discovery or enter the Master's IP and port.",
                    "رمز الاقتران غير صالح. اختر متجرك من الاكتشاف التلقائي عبر الشبكة أو أدخل عنوان IP والمنفذ الخاصين بالجهاز الرئيسي.",
                )
                lanPairingStatusCaution = true
            } else {
                lanPairingInvite = parsed
                lanPairingStatus = LocalText(
                    "Pairing code loaded (${parsed.shortVerificationCode} · ${parsed.hostAddress}:${parsed.hostPort}). Branch UUIDs filled automatically.",
                    "تم تحميل رمز الاقتران (\u2066${parsed.shortVerificationCode}\u2069 · \u2066${parsed.hostAddress}:${parsed.hostPort}\u2069). تمت تعبئة معرّفات الفرع تلقائيًا.",
                )
                lanPairingStatusCaution = false
            }
            publishLocked()
        }
    }

    override fun receiveFreshDeviceIdentityFromLan(reviewId: DomainId) {
        start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            val bytes = withSetupLock(gate) { lanPairingState?.copyIdentity() }
            if (bytes == null) {
                withSetupLock(gate) {
                    lanPairingStatus = LocalText(
                        "No device identity received yet over LAN. Ask the new device to send its identity first.",
                        "لم تصل هوية الجهاز عبر الشبكة المحلية بعد. اطلب من الجهاز الجديد إرسال هويته أولًا.",
                    )
                    lanPairingStatusCaution = true
                    publishLocked()
                }
                return@start operation {}
            }
            operation(clear = { bytes.fill(0) }) {
                if (!freshMasterCurrent(target, client, original)) return@operation
                val decoded = try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.SDK_IDENTITY.maximumBytes)
                    LocalDevicePairingSdkIdentityV2.decode(bytes)
                } catch (_: Exception) {
                    freshDocumentFailure(LocalSetupProblem.INVALID_INPUT)
                    return@operation
                }
                original.retainIdentity(decoded)
                original.document = LocalSetupPairingDocumentView(
                    LocalSetupPairingDocumentKind.SDK_IDENTITY,
                    LocalSetupPairingDocumentOutcome.IMPORTED,
                    bytes.size,
                )
                withSetupLock(gate) {
                    lanPairingStatus = LocalText(
                        "Device identity received over LAN (${bytes.size} bytes). Review and prepare the challenge.",
                        "تم استلام هوية الجهاز عبر الشبكة المحلية (${bytes.size} بايت). راجعها وحضّر التحدي.",
                    )
                    lanPairingStatusCaution = false
                }
                presentFreshMaster(original, freshMasterStage(original))
            }
        }
    }

    override fun publishFreshDeviceChallengeToLan(reviewId: DomainId) {
        start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            val courierState = withSetupLock(gate) { lanPairingState }
            if (courierState == null) {
                withSetupLock(gate) {
                    lanPairingStatus = LocalText(
                        "Start LAN pairing first before publishing the challenge over LAN.",
                        "ابدأ الاقتران عبر الشبكة المحلية أولًا قبل نشر التحدي عبر الشبكة.",
                    )
                    lanPairingStatusCaution = true
                    publishLocked()
                }
                return@start operation {}
            }
            operation {
                if (!readFreshMasterAction(target, client, original)) return@operation
                val bytes = requireNotNull(original.action).challenge.copyWireBytes()
                try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.CHALLENGE.maximumBytes)
                    if (!freshMasterCurrent(target, client, original)) return@operation
                    courierState.publishChallenge(bytes)
                    original.document = LocalSetupPairingDocumentView(
                        LocalSetupPairingDocumentKind.CHALLENGE,
                        LocalSetupPairingDocumentOutcome.EXPORTED,
                        bytes.size,
                    )
                    withSetupLock(gate) {
                        lanPairingStatus = LocalText(
                            "Challenge published over LAN (${bytes.size} bytes). Tap 'Fetch challenge over LAN' on the new device.",
                            "تم نشر التحدي عبر الشبكة المحلية (${bytes.size} بايت). اضغط «جلب التحدي عبر الشبكة» على الجهاز الجديد.",
                        )
                        lanPairingStatusCaution = false
                    }
                    presentFreshMaster(original, freshMasterStage(original))
                } finally { bytes.fill(0) }
            }
        }
    }

    override fun receiveFreshDevicePossessionFromLan(reviewId: DomainId) {
        start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            requireOriginal(original.action != null)
            val bytes = withSetupLock(gate) { lanPairingState?.copyPossession() }
            if (bytes == null) {
                withSetupLock(gate) {
                    lanPairingStatus = LocalText(
                        "No signed device response received yet over LAN. Ask the new device to sign and send its proof.",
                        "لم تصل استجابة الجهاز الموقّعة عبر الشبكة بعد. اطلب من الجهاز الجديد توقيع الإثبات وإرساله.",
                    )
                    lanPairingStatusCaution = true
                    publishLocked()
                }
                return@start operation {}
            }
            operation(clear = { bytes.fill(0) }) {
                if (!freshMasterCurrent(target, client, original)) return@operation
                val decoded = try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.POSSESSION.maximumBytes)
                    LocalDevicePairingPossession.decode(bytes)
                } catch (_: Exception) {
                    freshDocumentFailure(LocalSetupProblem.INVALID_INPUT)
                    return@operation
                }
                original.retainPossession(decoded)
                original.document = LocalSetupPairingDocumentView(
                    LocalSetupPairingDocumentKind.POSSESSION,
                    LocalSetupPairingDocumentOutcome.IMPORTED,
                    bytes.size,
                )
                withSetupLock(gate) {
                    lanPairingStatus = LocalText(
                        "Signed device proof received over LAN (${bytes.size} bytes). Verify proof and proceed to Company Head approval.",
                        "تم استلام إثبات الجهاز الموقّع عبر الشبكة المحلية (${bytes.size} بايت). تحقّق من الإثبات وتابع اعتماد رئيس الشركة.",
                    )
                    lanPairingStatusCaution = false
                }
                presentFreshMaster(original, freshMasterStage(original))
            }
        }
    }

    override fun publishApprovedPairingMasterToLan(reviewId: DomainId) {
        start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            val courierState = withSetupLock(gate) { lanPairingState }
            if (courierState == null) {
                withSetupLock(gate) {
                    lanPairingStatus = LocalText(
                        "Start LAN pairing first to deliver the Master approval over LAN.",
                        "ابدأ الاقتران عبر الشبكة المحلية أولًا لتسليم اعتماد الجهاز الرئيسي عبر الشبكة.",
                    )
                    lanPairingStatusCaution = true
                    publishLocked()
                }
                return@start operation {}
            }
            operation {
                if (!readFreshMasterAction(target, client, original)) return@operation
                requireOriginal(original.nativeConfirmed && original.action?.phase == LocalDevicePairingPhase.APPROVED)
                val approval = when (val read = client.recoverDevicePairingApproval(requireNotNull(original.action).originalActionId)) {
                    is LocalCompanyAuthorityResult.Value -> read.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (freshMasterCurrent(target, client, original)) freshDocumentFailure(authorityProblem(read))
                        return@operation
                    }
                }
                if (!freshMasterCurrent(target, client, original)) return@operation
                requireOriginal(approval.originalActionId == original.action?.originalActionId &&
                    approval.challengeDigest == original.action?.challenge?.challengeDigest)
                val bytes = LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes()
                try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.APPROVED_MASTER.maximumBytes)
                    courierState.publishApprovedMaster(bytes)
                    original.document = LocalSetupPairingDocumentView(
                        LocalSetupPairingDocumentKind.APPROVED_MASTER,
                        LocalSetupPairingDocumentOutcome.EXPORTED,
                        bytes.size,
                    )
                    withSetupLock(gate) {
                        lanPairingStatus = LocalText(
                            "Approved Master root published over LAN (${bytes.size} bytes). Tap 'Fetch Master approval over LAN' on the new device.",
                            "تم نشر أصل واعتماد الجهاز الرئيسي عبر الشبكة المحلية (${bytes.size} بايت). اضغط «جلب اعتماد الرئيسي عبر الشبكة» على الجهاز الجديد.",
                        )
                        lanPairingStatusCaution = false
                    }
                    presentFreshMaster(original, freshMasterStage(original))
                } finally { bytes.fill(0) }
            }
        }
    }

    override fun sendFreshDeviceIdentityOverLan(reviewId: DomainId) {
        start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val owner = requireFreshTarget(); val original = owner.original
            val invite = withSetupLock(gate) { lanPairingInvite }
            if (invite == null) {
                withSetupLock(gate) {
                    lanPairingStatus = LocalText("Connect to the Master over LAN first.", "اتصل بالجهاز الرئيسي عبر الشبكة المحلية أولًا.")
                    lanPairingStatusCaution = true
                    publishLocked()
                }
                return@start operation {}
            }
            operation {
                if (!readFreshTarget(owner, original, readPossession = false)) return@operation
                val bytes = requireNotNull(original.identity).copyWireBytes()
                try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.SDK_IDENTITY.maximumBytes)
                    if (!freshTargetCurrent(owner, original)) return@operation
                    when (val res = executeLanPairingClientRequest(invite, LanPairingVerb.PUT_IDENTITY, bytes)) {
                        is LanPairingClientResult.Ok -> {
                            if (!freshTargetCurrent(owner, original)) return@operation
                            original.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.SDK_IDENTITY,
                                LocalSetupPairingDocumentOutcome.EXPORTED,
                                bytes.size,
                            )
                            withSetupLock(gate) {
                                lanPairingStatus = LocalText(
                                    "Device identity sent to Master over LAN (${bytes.size} bytes). Prepare the challenge on the Master, then fetch it here.",
                                    "تم إرسال هوية الجهاز إلى الرئيسي عبر الشبكة المحلية (${bytes.size} بايت). حضّر التحدي على الرئيسي ثم اجلبه هنا.",
                                )
                                lanPairingStatusCaution = false
                            }
                            presentFreshTarget(original, freshTargetStage(original))
                        }
                        LanPairingClientResult.Pending, is LanPairingClientResult.Failed -> {
                            val detail = (res as? LanPairingClientResult.Failed)?.reason ?: "Pending"
                            withSetupLock(gate) {
                                lanPairingStatus = LocalText("Could not send identity over LAN: $detail", "تعذر إرسال الهوية عبر الشبكة: $detail")
                                lanPairingStatusCaution = true
                                publishLocked()
                            }
                        }
                    }
                } finally { bytes.fill(0) }
            }
        }
    }

    override fun fetchFreshDeviceChallengeFromLan(reviewId: DomainId) {
        start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val owner = requireFreshTarget(); val original = owner.original
            requireOriginal(original.identity != null)
            val invite = withSetupLock(gate) { lanPairingInvite }
            if (invite == null) {
                withSetupLock(gate) {
                    lanPairingStatus = LocalText("Connect to the Master over LAN first.", "اتصل بالجهاز الرئيسي عبر الشبكة المحلية أولًا.")
                    lanPairingStatusCaution = true
                    publishLocked()
                }
                return@start operation {}
            }
            operation {
                when (val res = executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE)) {
                    is LanPairingClientResult.Ok -> {
                        val bytes = res.bytes
                        try {
                            if (!freshTargetCurrent(owner, original)) return@operation
                            requireOriginal(!original.continuationAttempted && (original.responseCycle == 0 || original.continuationConfirmed))
                            requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.CHALLENGE.maximumBytes)
                            original.retainChallenge(LocalDevicePairingChallenge.decode(bytes))
                            original.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.CHALLENGE,
                                LocalSetupPairingDocumentOutcome.IMPORTED,
                                bytes.size,
                            )
                            withSetupLock(gate) {
                                lanPairingStatus = LocalText(
                                    "Master challenge received over LAN (${bytes.size} bytes). Review and sign the response below.",
                                    "تم استلام تحدي الرئيسي عبر الشبكة المحلية (${bytes.size} بايت). راجعه ووقّع الاستجابة أدناه.",
                                )
                                lanPairingStatusCaution = false
                            }
                            presentFreshTarget(original, freshTargetStage(original))
                        } catch (_: Exception) {
                            freshDocumentFailure(LocalSetupProblem.INVALID_INPUT)
                        } finally { bytes.fill(0) }
                    }
                    LanPairingClientResult.Pending -> withSetupLock(gate) {
                        val pendingMsg = LocalText(
                            "Master has not published the challenge yet. Prepare & publish it on the Master, then tap again.",
                            "لم ينشر الجهاز الرئيسي التحدي بعد. حضّره وانشره على الرئيسي ثم اضغط مجددًا.",
                        )
                        if (lanPairingStatus != pendingMsg || lanPairingStatusCaution) {
                            lanPairingStatus = pendingMsg
                            lanPairingStatusCaution = false
                            publishLocked()
                        }
                    }
                    is LanPairingClientResult.Failed -> withSetupLock(gate) {
                        lanPairingStatus = LocalText("Could not fetch challenge over LAN: ${res.reason}", "تعذر جلب التحدي عبر الشبكة: ${res.reason}")
                        lanPairingStatusCaution = true
                        publishLocked()
                    }
                }
            }
        }
    }

    override fun sendFreshDevicePossessionOverLan(reviewId: DomainId) {
        start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val owner = requireFreshTarget(); val original = owner.original
            val invite = withSetupLock(gate) { lanPairingInvite }
            if (invite == null) {
                withSetupLock(gate) {
                    lanPairingStatus = LocalText("Connect to the Master over LAN first.", "اتصل بالجهاز الرئيسي عبر الشبكة المحلية أولًا.")
                    lanPairingStatusCaution = true
                    publishLocked()
                }
                return@start operation {}
            }
            operation {
                if (!readFreshTarget(owner, original, readPossession = true)) return@operation
                val bytes = requireNotNull(original.possession).copyWireBytes()
                try {
                    requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.POSSESSION.maximumBytes)
                    if (!freshTargetCurrent(owner, original)) return@operation
                    when (val res = executeLanPairingClientRequest(invite, LanPairingVerb.PUT_POSSESSION, bytes)) {
                        is LanPairingClientResult.Ok -> {
                            if (!freshTargetCurrent(owner, original)) return@operation
                            original.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.POSSESSION,
                                LocalSetupPairingDocumentOutcome.EXPORTED,
                                bytes.size,
                            )
                            withSetupLock(gate) {
                                lanPairingStatus = LocalText(
                                    "Signed proof sent to Master over LAN (${bytes.size} bytes). Complete Company Head approval on the Master, then fetch approval here.",
                                    "تم إرسال الإثبات الموقّع إلى الرئيسي عبر الشبكة (${bytes.size} بايت). أكمل اعتماد رئيس الشركة على الرئيسي ثم اجلب الاعتماد هنا.",
                                )
                                lanPairingStatusCaution = false
                            }
                            presentFreshTarget(original, freshTargetStage(original))
                        }
                        LanPairingClientResult.Pending, is LanPairingClientResult.Failed -> {
                            val detail = (res as? LanPairingClientResult.Failed)?.reason ?: "Pending"
                            withSetupLock(gate) {
                                lanPairingStatus = LocalText("Could not send proof over LAN: $detail", "تعذر إرسال الإثبات عبر الشبكة: $detail")
                                lanPairingStatusCaution = true
                                publishLocked()
                            }
                        }
                    }
                } finally { bytes.fill(0) }
            }
        }
    }

    override fun fetchApprovedPairingMasterFromLan(reviewId: DomainId) {
        start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val owner = requireFreshTarget(); val original = owner.original
            requireOriginal(original.identity != null)
            val invite = withSetupLock(gate) { lanPairingInvite }
            if (invite == null) {
                withSetupLock(gate) {
                    lanPairingStatus = LocalText("Connect to the Master over LAN first.", "اتصل بالجهاز الرئيسي عبر الشبكة المحلية أولًا.")
                    lanPairingStatusCaution = true
                    publishLocked()
                }
                return@start operation {}
            }
            operation {
                requireOriginal(!original.continuationAttempted)
                // Avoid re-running heavy native Keystore/POSIX continuity checks on every 1.5s
                // read-only LAN poll tick when the possession proof is already retained in memory.
                if (original.possession == null && !readFreshTarget(owner, original)) return@operation
                requireOriginal(original.possession != null)
                when (val res = executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED)) {
                    is LanPairingClientResult.Ok -> {
                        val bytes = res.bytes
                        try {
                            if (!freshTargetCurrent(owner, original)) return@operation
                            requireOriginal(bytes.size in 1..LocalSetupPairingDocumentKind.APPROVED_MASTER.maximumBytes)
                            original.retainMasterTransfer(LocalDevicePairingMasterTransfer.decode(bytes))
                            original.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.APPROVED_MASTER,
                                LocalSetupPairingDocumentOutcome.IMPORTED,
                                bytes.size,
                            )
                            withSetupLock(gate) {
                                lanPairingStatus = LocalText(
                                    "Master approval & root received over LAN (${bytes.size} bytes). Verify and retain the Master below.",
                                    "تم استلام اعتماد وأصل الجهاز الرئيسي عبر الشبكة (${bytes.size} بايت). تحقّق من الرئيسي واحفظه أدناه.",
                                )
                                lanPairingStatusCaution = false
                            }
                            presentFreshTarget(original, freshTargetStage(original))
                        } catch (_: Exception) {
                            freshDocumentFailure(LocalSetupProblem.INVALID_INPUT)
                        } finally { bytes.fill(0) }
                    }
                    LanPairingClientResult.Pending -> withSetupLock(gate) {
                        val pendingMsg = LocalText(
                            "Master approval is not published yet. Complete Company Head approval on the Master and tap 'Send approval over LAN', then retry here.",
                            "لم يُنشر اعتماد الجهاز الرئيسي بعد. أكمل اعتماد رئيس الشركة على الرئيسي واضغط «نشر الاعتماد عبر الشبكة» ثم أعد المحاولة.",
                        )
                        if (lanPairingStatus != pendingMsg || lanPairingStatusCaution) {
                            lanPairingStatus = pendingMsg
                            lanPairingStatusCaution = false
                            publishLocked()
                        }
                    }
                    is LanPairingClientResult.Failed -> withSetupLock(gate) {
                        lanPairingStatus = LocalText("Could not fetch Master approval over LAN: ${res.reason}", "تعذر جلب اعتماد الرئيسي عبر الشبكة: ${res.reason}")
                        lanPairingStatusCaution = true
                        publishLocked()
                    }
                }
            }
        }
    }

    private fun stopLanPairingCourierLocked() {
        lanPairingExpiryJob?.cancel()
        lanPairingExpiryJob = null
        runCatching { lanDiscoveryBroadcaster?.close() }
        lanDiscoveryBroadcaster = null
        runCatching { lanDiscoveryScanner?.close() }
        lanDiscoveryScanner = null
        runCatching { lanPairingServer?.close() }
        lanPairingServer = null
        lanPairingState?.clearSecrets()
        lanPairingState = null
        lanPairingInvite = null
        lanPairingStatus = null
        lanPairingStatusCaution = false
    }

    private fun lanCourierViewLocked(): LocalLanPairingCourierView {
        if (retiring || view.locked) return LocalLanPairingCourierView()
        val state = lanPairingState
        val invite = lanPairingInvite
        val freshTarget = native as? FreshDeviceTarget
        val masterTarget = native as? Target
        val pairingDeviceId = freshTarget?.original?.identity?.target?.admission?.deviceId
            ?: masterTarget?.freshPairingOriginal?.identity?.target?.admission?.deviceId
            ?: masterTarget?.deviceAdmissionOriginal?.deviceId
        val challengeDigest = freshTarget?.original?.challenge?.challengeDigest?.value
            ?: masterTarget?.freshPairingOriginal?.action?.challenge?.challengeDigest?.value
            ?: masterTarget?.deviceAdmissionOriginal?.action?.challenge?.challengeDigest?.value
        val incomingName = freshTarget?.original?.input?.deviceName
            ?: pairingDeviceId?.value?.takeLast(8)?.let { "Device $it" }
        val matchCode = if (invite != null && pairingDeviceId != null && !challengeDigest.isNullOrBlank()) {
            computePairingMatchCodeV1(
                scope = invite.scope,
                sessionTag = invite.pairingToken,
                deviceId = pairingDeviceId,
                materialDigestHex = challengeDigest,
            )
        } else {
            null
        }
        return LocalLanPairingCourierView(
            active = lanPairingServer != null || invite != null,
            invite = invite,
            identityReceivedOnLan = state?.hasIdentity() == true,
            challengePublishedOnLan = state?.hasChallenge() == true,
            possessionReceivedOnLan = state?.hasPossession() == true,
            approvedMasterPublishedOnLan = state?.hasApprovedMaster() == true,
            statusMessage = lanPairingStatus,
            statusCaution = lanPairingStatusCaution,
            matchCode = matchCode,
            incomingDeviceName = incomingName,
            manualHostPortHint = invite?.let { "${it.hostAddress}:${it.hostPort}" },
        )
    }

    private fun freshExportResult(kind: LocalSetupPairingDocumentKind, count: Int,
        result: LocalSetupPairingDocumentExportResult): LocalSetupPairingDocumentView = when (result) {
        LocalSetupPairingDocumentExportResult.Completed -> LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.EXPORTED, count)
        LocalSetupPairingDocumentExportResult.Cancelled -> LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.CANCELLED)
        is LocalSetupPairingDocumentExportResult.Unavailable -> {
            LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.UNAVAILABLE)
        }
    }

    override fun handoffFreshDeviceAdmission(reviewId: DomainId) {
        start(LocalSetupWork.READING_DEVICE_ADMISSION, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            requireOriginal(view.freshDevicePairing?.stage in setOf(LocalSetupFreshDevicePairingStage.TARGET_PROVED,
                LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF))
            operation {
                if (!readFreshMasterAction(target, client, original)) return@operation
                requireOriginal(original.action?.phase in FRESH_MASTER_HANDOFF_PHASES &&
                    original.action?.possession?.let { sameFreshPossession(it, requireNotNull(original.possession)) } == true)
                if (!freshMasterEffectCurrent(target, client, original)) return@operation
                val actionId = requireNotNull(original.action).originalActionId
                change { it.copy(phase = LocalSetupPhase.DEVICE_ADMISSION, freshDevicePairing = null,
                    deviceAdmissions = null, deviceAdmission = null, problem = null) }
                inspectDeviceAdmissionOriginal(target, client, actionId) // Review only: no head or admission dispatch.
            }
        }
    }

    override fun closeFreshDevicePairing() {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            withSetupLock(gate) { stopLanPairingCourierLocked() }
            if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET) {
                operation {
                    val owner = native as? FreshDeviceTarget
                    if (owner != null) closeNativeOwner(owner)
                    if (continueWork()) change { it.copy(phase = LocalSetupPhase.CHOOSE_ROUTE, freshDevicePairing = null, problem = null) }
                }
            } else {
                val target = requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.freshPairingOriginal)
                operation {
                    if (original.preparationEntered || original.record != null) {
                        if (!readFreshMasterAction(target, client, original)) return@operation
                        requireOriginal(original.action?.phase in FRESH_MASTER_HANDOFF_PHASES ||
                            original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED && original.retirement != null)
                    }
                    if (!freshMasterCurrent(target, client, original)) return@operation
                    // Keep the privately retained exact original, including uncertain force outcomes.
                    change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, freshDevicePairing = null, problem = null) }
                }
            }
        }
    }

    override fun resetUnlinkedFreshDeviceTarget() {
        start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(view.freshDevicePairing)
            requireOriginal(
                selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET &&
                    view.lan.status == LocalSetupLanStatus.NOT_ATTACHED &&
                    selected.verifiedMaster == null &&
                    view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED,
            )
            withSetupLock(gate) { stopLanPairingCourierLocked() }
            operation {
                val owner = native as? FreshDeviceTarget
                if (owner != null) {
                    closeNativeOwner(owner)
                }
                if (!continueWork() || native != null || view.problem == LocalSetupProblem.CLOSE_UNCONFIRMED) {
                    return@operation
                }
                val nativePurged = runCatching { services.purgeUnlinkedFreshDeviceTarget() }.getOrDefault(false)
                val intentsPurged = if (nativePurged) {
                    runCatching { freshDevicePairingIntents?.clearUnlinkedTarget() == true }.getOrDefault(false)
                } else {
                    false
                }
                PosDiag.info(
                    component = "setup.pairing",
                    event = "reset_unlinked_fresh_target",
                    fields = mapOf(
                        "nativePurged" to nativePurged.toString(),
                        "intentsPurged" to intentsPurged.toString(),
                    ),
                )
                if (!continueWork()) return@operation
                if (nativePurged && intentsPurged) {
                    val fresh = LocalSetupFreshDeviceTargetOriginal()
                    freshTargetOriginal = fresh
                    presentFreshTarget(fresh, LocalSetupFreshDevicePairingStage.TARGET_INPUT)
                } else {
                    // Linked device or platform refused purge — preserve safety and return cleanly to route choice.
                    change { it.copy(phase = LocalSetupPhase.CHOOSE_ROUTE, freshDevicePairing = null, problem = null) }
                }
            }
        }
    }

    override fun openDeviceAdmissions() {
        start(LocalSetupWork.READING_DEVICE_ADMISSION, DEVICE_ADMISSION_OPEN_PHASES) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            operation {
                change { it.copy(phase = LocalSetupPhase.DEVICE_ADMISSION, problem = null) }
                if (deviceAdmissionIntents == null) {
                    change { it.copy(deviceAdmissions = null, deviceAdmission = null,
                        problem = LocalSetupProblem.NATIVE_UNAVAILABLE) }
                    return@operation
                }
                val inventory = deviceAdmissionInventory(target, client) ?: return@operation
                val blockedId = blockedDeviceAdmission(target, inventory)
                val selectedId = blockedId ?: target.deviceAdmissionOriginal?.actionId
                change { it.copy(deviceAdmissions = LocalSetupDeviceAdmissions(inventory.originals, blockedId),
                    deviceAdmission = target.deviceAdmissionOriginal?.projection(deviceAdmissionUnresolvedStage(target.deviceAdmissionOriginal)),
                    problem = null) }
                if (selectedId != null) inspectDeviceAdmissionOriginal(target, client, selectedId, inventory)
            }
        }
    }

    override fun inspectDeviceAdmission(originalActionId: DomainId) {
        start(LocalSetupWork.READING_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            operation { inspectDeviceAdmissionOriginal(target, client, originalActionId) }
        }
    }

    override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray) {
        try {
            start(LocalSetupWork.APPROVING_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
                val target = requireDeviceAdmissionTarget()
                val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.deviceAdmissionOriginal)
                val selected = requireNotNull(view.deviceAdmission)
                requireOriginal(selected.reviewId == reviewId && selected.originalActionId == original.actionId &&
                    selected.stage == LocalSetupDeviceAdmissionStage.HEAD_REVIEW && selected.requested === original.requested &&
                    !original.headAttemptEntered && !original.admissionAttemptEntered)
                require(headSecret.size in 12..256)
                val head = headSecret.copyOf()
                try {
                    operation(clear = { head.fill('\u0000') }) {
                        val inventory = deviceAdmissionInventory(target, client) ?: return@operation
                        requireDeviceAdmissionEffectInventory(target, original, inventory)
                        val reference = inventory.originals.single { it.originalActionId == original.actionId }
                        requireOriginal(reference.phase == LocalDevicePairingPhase.TARGET_PROVED)
                        if (!readDeviceAdmissionAction(target, client, original, reference)) return@operation
                        val record = requireNotNull(original.record)
                        requireOriginal(!record.headAttempted && record.authorityDigest == null &&
                            !record.admissionAttempted && record.terminal == null)
                        if (!deviceAdmissionOwnerCurrent(target, client)) return@operation
                        original.headAttemptEntered = true
                        original.retainRecord(requireDeviceAdmissionJournal().markHeadAttempt(record.identity))
                        // Both force and exact native review precede the uncertain ceremony.
                        presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED)
                        val current = requireNotNull(original.action)
                        val result = try { client.approveDevicePairing(current, current.challenge.headLogin, head) }
                        finally { head.fill('\u0000') }
                        when (result) {
                            is LocalCompanyAuthorityResult.Value -> {
                                original.retainApproval(result.value)
                                original.phase = LocalDevicePairingPhase.APPROVED
                                original.retainRecord(requireDeviceAdmissionJournal().retainApproval(record.identity, result.value))
                                if (deviceAdmissionOwnerCurrent(target, client))
                                    presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVED)
                            }
                            is LocalCompanyAuthorityResult.Unavailable -> if (deviceAdmissionOwnerCurrent(target, client))
                                deviceAdmissionAuthorityFailure(result, original)
                        }
                    }
                } catch (failure: Throwable) { head.fill('\u0000'); throw failure }
            }
        } finally { headSecret.fill('\u0000') }
    }

    override fun admitApprovedDevice(reviewId: DomainId) {
        start(LocalSetupWork.ADMITTING_DEVICE, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.deviceAdmissionOriginal)
            val selected = requireNotNull(view.deviceAdmission)
            val approval = requireNotNull(original.approval)
            requireOriginal(selected.reviewId == reviewId && selected.originalActionId == original.actionId &&
                selected.stage == LocalSetupDeviceAdmissionStage.APPROVED && selected.requested === original.requested &&
                !original.admissionAttemptEntered && original.record?.authorityDigest == approval.authorityDigest.value &&
                original.record?.terminal == null)
            operation {
                val inventory = deviceAdmissionInventory(target, client) ?: return@operation
                requireDeviceAdmissionEffectInventory(target, original, inventory)
                val reference = inventory.originals.single { it.originalActionId == original.actionId }
                requireOriginal(reference.phase == LocalDevicePairingPhase.APPROVED)
                if (!readDeviceAdmissionAction(target, client, original, reference)) return@operation
                val record = requireNotNull(original.record)
                requireOriginal(!record.admissionAttempted && record.terminal == null && record.authorityDigest == approval.authorityDigest.value)
                val current = when (val read = client.recoverDevicePairingApproval(original.actionId)) {
                    is LocalCompanyAuthorityResult.Value -> read.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (deviceAdmissionOwnerCurrent(target, client)) deviceAdmissionAuthorityFailure(read, original)
                        return@operation
                    }
                }
                original.retainApproval(current)
                requireOriginal(current.authorityDigest == approval.authorityDigest)
                original.retainRecord(requireDeviceAdmissionJournal().retainApproval(record.identity, current))
                if (!deviceAdmissionOwnerCurrent(target, client)) return@operation
                original.admissionAttemptEntered = true
                original.retainRecord(requireDeviceAdmissionJournal().markAdmissionAttempt(record.identity))
                // Never reset this marker after refusal, Busy, timeout, lost delivery or restart.
                presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED)
                when (val result = client.admitOriginalDevice(current)) {
                    is LocalCredentialAdministrationResult.Applied -> {
                        requireOriginal(result.eventId == original.requestId)
                        // The dispatch reply cannot substitute for original native/protected
                        // outcome lookup. Keep the attempt unresolved until that read settles it.
                        if (deviceAdmissionOwnerCurrent(target, client))
                            lookupDeviceAdmissionOutcome(target, client, original)
                    }
                    else -> if (deviceAdmissionOwnerCurrent(target, client)) presentDeviceAdmission(original,
                        LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED, when (result) {
                            LocalCredentialAdministrationResult.Denied -> LocalSetupDeviceAdmissionOutcome.DENIED
                            LocalCredentialAdministrationResult.Unavailable -> LocalSetupDeviceAdmissionOutcome.UNAVAILABLE
                            LocalCredentialAdministrationResult.StorageUncertain -> LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN
                            LocalCredentialAdministrationResult.Busy -> LocalSetupDeviceAdmissionOutcome.BUSY
                            is LocalCredentialAdministrationResult.Applied -> error("setup.device-original-result-required")
                        })
                }
            }
        }
    }

    override fun lookupDeviceAdmission(reviewId: DomainId) {
        start(LocalSetupWork.LOOKING_UP_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.deviceAdmissionOriginal)
            requireOriginal(view.deviceAdmission?.let { it.reviewId == reviewId && it.originalActionId == original.actionId } == true)
            operation {
                val retained = original.record
                if (retained != null && (original.admissionAttemptEntered || retained.terminal != null)) {
                    original.retainRecord(requireDeviceAdmissionJournal().original(retained.identity))
                    // Original outcome lookup is independent from a currently unavailable
                    // pairing-list/review delivery. Native alone joins its complete history.
                    lookupDeviceAdmissionOutcome(target, client, original)
                } else inspectDeviceAdmissionOriginal(target, client, original.actionId, inspectOutcome = true)
            }
        }
    }

    override fun closeDeviceAdmissions() {
        start(LocalSetupWork.READING_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            operation {
                if (deviceAdmissionIntents != null) {
                    val inventory = deviceAdmissionInventory(target, client) ?: return@operation
                    requireOriginal(blockedDeviceAdmission(target, inventory) == null)
                    val original = target.deviceAdmissionOriginal
                    if (original != null && (original.admissionAttemptEntered || original.record?.terminal != null)) {
                        inspectDeviceAdmissionOriginal(target, client, original.actionId, inventory)
                        requireOriginal(view.deviceAdmission?.stage in setOf(LocalSetupDeviceAdmissionStage.APPLIED,
                            LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT))
                    }
                }
                if (!deviceAdmissionOwnerCurrent(target, client)) return@operation
                val preservePairingCourier = target.freshPairingOriginal?.action?.originalActionId?.let { pairingActionId ->
                    pairingActionId == target.deviceAdmissionOriginal?.actionId
                } == true
                if (!preservePairingCourier) {
                    withSetupLock(gate) { stopLanPairingCourierLocked() }
                }
                target.deviceAdmissionOriginal = null
                change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED,
                    deviceAdmissions = null, deviceAdmission = null, problem = null) }
            }
        }
    }

    private fun requireFreshPairingJournal(): LocalFreshDevicePairingIntents = checkNotNull(freshDevicePairingIntents)
    private fun requireFreshTarget(): FreshDeviceTarget = (native as? FreshDeviceTarget)?.also {
        requireOriginal(freshTargetCurrent(it, it.original))
    } ?: throw OriginalRequired()

    private fun requireFreshReview(reviewId: DomainId, role: LocalSetupFreshDevicePairingRole) {
        requireOriginal(view.freshDevicePairing?.let { it.reviewId == reviewId && it.role == role } == true)
    }

    private fun freshPresentationOpen(): Boolean = withSetupLock(gate) {
        !retiring && !view.locked && view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING
    }

    private fun freshTargetCurrent(owner: FreshDeviceTarget, original: LocalSetupFreshDeviceTargetOriginal): Boolean =
        withSetupLock(gate) { !retiring && !owner.lanTransferEntered && native === owner &&
            owner.original === original && freshTargetOriginal === original }

    private fun freshTargetEffectCurrent(owner: FreshDeviceTarget, original: LocalSetupFreshDeviceTargetOriginal): Boolean =
        freshTargetCurrent(owner, original) && freshPresentationOpen()

    private fun freshMasterCurrent(target: Target, client: LocalSetupClient,
        original: LocalSetupFreshDeviceMasterOriginal): Boolean = withSetupLock(gate) {
        val current = !retiring && native === target && target.localClient === client && target.freshPairingOriginal === original &&
            client.isCurrent() && view.localClientConnected && target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL
        if (!current && !retiring && native === target) {
            original.nativeConfirmed = false
            target.confirmedFreshPairingRequests.remove(original.requestId)
            view = view.copy(locked = true, localClientConnected = false, localClientConnectionAvailable = false,
                problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                freshDevicePairing = view.freshDevicePairing?.copy(reviewId = DomainId.random(),
                    stage = freshMasterUnresolvedStage(original), nativePhase = null))
            publishLocked()
        }
        current
    }

    private fun freshMasterEffectCurrent(target: Target, client: LocalSetupClient,
        original: LocalSetupFreshDeviceMasterOriginal): Boolean = freshMasterCurrent(target, client, original) && freshPresentationOpen()

    private fun compositionProfile(): LocalCompositionSdkProfileV1 =
        services.compositionProfile ?: throw OriginalRequired()

    private fun targetCompositionProfile(owner: LocalSetupFreshDeviceTarget): LocalCompositionSdkProfileV1 {
        val profile = owner.compositionProfile ?: throw OriginalRequired()
        requireOriginal(profile == compositionProfile())
        return profile
    }

    private fun matchesReviewedTargetNamespace(input: LocalSetupFreshDeviceTargetInput): Boolean =
        input.appId == compositionProfile().appId(input.scope).value

    private fun requireFreshRpcNamespace(identity: LocalDevicePairingSdkIdentityV2,
        profile: LocalCompositionSdkProfileV1 = compositionProfile()) {
        requireOriginal(identity.appId == profile.appId(identity.target.admission.scope))
    }

    private suspend fun acquireFreshTarget(original: LocalSetupFreshDeviceTargetOriginal,
        preparation: LocalSetupFreshDeviceTargetInput?): FreshDeviceTarget? {
        val owner = FreshDeviceTarget(original)
        if (!reserveAcquisition(owner)) return null
        try {
            val opened = if (preparation == null) services.openOriginalFreshDeviceTarget()
                else services.prepareFreshDeviceTarget(preparation.scope, preparation.capabilities)
            return when (opened) {
                is LocalSetupFreshDeviceTargetOpenResult.Opened -> {
                    owner.capture(opened.target) // Actual returned owner first, before projection/validation.
                    retainNative(owner)
                    owner
                }
                is LocalSetupFreshDeviceTargetOpenResult.Unresolved -> {
                    opened.original?.let { original.retainReference(it) }
                    val nativeProblem = opened.reason.toSetupProblem()
                    if (opened.cleanPreOpenRefusal) {
                        // Confirmed clean pre-open refusal: no native handle was retained, so clear
                        // the acquisition reservation instead of bricking retries with CLOSE_UNCONFIRMED.
                        PosDiag.warn(
                            component = "setup.coordinator",
                            event = "fresh_target_clean_preopen_refusal",
                            fields = mapOf(
                                "reason" to opened.reason.name,
                                "preparation" to (preparation != null).toString(),
                            ),
                        )
                        withSetupLock(gate) {
                            if (native === owner) {
                                native = null
                                acquisitionCloseUnobserved = false
                            }
                        }
                        change {
                            it.copy(
                                phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                                freshDevicePairing = original.projection(LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE),
                                problem = nativeProblem,
                                nativeProblem = nativeProblem,
                            )
                        }
                    } else {
                        PosDiag.error(
                            component = "setup.coordinator",
                            event = "fresh_target_unresolved_close_unconfirmed",
                            fields = mapOf(
                                "reason" to opened.reason.name,
                                "preparation" to (preparation != null).toString(),
                            ),
                        )
                        change {
                            it.copy(
                                phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                                freshDevicePairing = original.projection(LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE),
                                problem = LocalSetupProblem.CLOSE_UNCONFIRMED,
                                nativeProblem = nativeProblem,
                            )
                        }
                    }
                    null // Unresolved factory cleanup keeps this exact partial holder and service slot when !cleanPreOpenRefusal.
                }
            }
        } catch (failure: Throwable) {
            try { requestRetirement() } finally { throw failure }
        }
    }

    private suspend fun readFreshTarget(owner: FreshDeviceTarget, original: LocalSetupFreshDeviceTargetOriginal,
        readPossession: Boolean = true): Boolean {
        if (!freshTargetCurrent(owner, original)) return false
        val journal = requireFreshPairingJournal()
        journal.target()?.let { original.retainRecord(it); original.retainCycles(journal.responseCycles(it.identity.intentId)) }
        if (original.responseCycle > 0 && !original.continuationConfirmed) {
            // Detached original identity DATA may be re-read even when allocation is unresolved.
            when (val descriptor = owner.value.descriptor()) {
                is LocalSetupFreshDeviceTargetResult.Value -> { if (!freshTargetCurrent(owner, original)) return false; original.retainDescriptor(descriptor.value) }
                is LocalSetupFreshDeviceTargetResult.Unavailable -> { freshTargetFailure(original, descriptor.reason); return false }
            }
            when (val sdk = owner.value.recoverSdkIdentity()) {
                is LocalSetupFreshDeviceTargetResult.Value -> { if (!freshTargetCurrent(owner, original)) return false; original.retainIdentity(sdk.value) }
                is LocalSetupFreshDeviceTargetResult.Unavailable -> { freshTargetFailure(original, sdk.reason); return false }
            }
            val certificate = original.retainedContinuationCertificate
            if (certificate == null) { presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED); return false }
            when (val recovery = owner.value.recoverAfterKnownUnsigned(certificate)) {
                is LocalSetupFreshDeviceTargetResult.Value -> {
                    if (!freshTargetCurrent(owner, original)) return false
                    val intentId = requireNotNull(original.intentId)
                    journal.retainTargetContinuation(intentId, certificate, recovery.value)
                    original.retainCycles(journal.responseCycles(intentId)); original.retainReference(recovery.value)
                }
                is LocalSetupFreshDeviceTargetResult.Unavailable -> { if (freshTargetCurrent(owner, original)) freshTargetFailure(original, recovery.reason); return false }
            }
        }
        when (val read = owner.value.original()) {
            is LocalSetupFreshDeviceTargetResult.Value -> {
                if (!freshTargetCurrent(owner, original)) return false
                // A later explicit readmission appends its own response. The installed
                // Client still owns the credential/journal allocation of this exact
                // previously imported original, not the newest target response.
                val expectedAction = original.responseActionId
                val reference = if (expectedAction != null && read.value.originalPairingActionId != null &&
                    read.value.originalPairingActionId != expectedAction) {
                    when (val retained = owner.value.recoverApprovedReference(expectedAction)) {
                        is LocalSetupFreshDeviceTargetResult.Value -> retained.value
                        is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                            if (freshTargetCurrent(owner, original)) freshTargetFailure(original, retained.reason)
                            return false
                        }
                    }
                } else read.value
                if (!freshTargetCurrent(owner, original)) return false
                requireOriginal(original.responseCycle > 0 || reference.phase !in setOf(
                    LocalDevicePairingTargetPhase.RESPONSE_ALLOCATION_SIGNING_INTENT,
                    LocalDevicePairingTargetPhase.RESPONSE_ALLOCATION_READY))
                original.retainReference(reference)
                original.record?.takeIf { it.preparationAttempted }?.let {
                    original.retainRecord(requireFreshPairingJournal().retainTargetReference(it.identity.intentId, reference))
                }
            }
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                if (freshTargetCurrent(owner, original)) freshTargetFailure(original, read.reason)
                return false
            }
        }
        when (val read = owner.value.descriptor()) {
            is LocalSetupFreshDeviceTargetResult.Value -> {
                if (!freshTargetCurrent(owner, original)) return false
                original.retainDescriptor(read.value)
            }
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                if (freshTargetCurrent(owner, original)) freshTargetFailure(original, read.reason)
                return false
            }
        }
        if (!original.sdkEntered) {
            presentFreshTarget(original, if (original.reference?.phase == LocalDevicePairingTargetPhase.KEY_READY)
                LocalSetupFreshDevicePairingStage.TARGET_KEY_READY else LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED)
            return original.reference?.phase == LocalDevicePairingTargetPhase.KEY_READY
        }
        when (val read = owner.value.recoverSdkIdentity()) {
            is LocalSetupFreshDeviceTargetResult.Value -> {
                if (!freshTargetCurrent(owner, original)) return false
                original.retainIdentity(read.value)
                original.record?.let {
                    requireOriginal(it.sdkAttempted)
                    original.retainRecord(requireFreshPairingJournal().retainTargetSdkIdentity(it.identity.intentId, read.value))
                }
            }
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                if (freshTargetCurrent(owner, original)) freshTargetFailure(original, read.reason)
                return false
            }
        }
        if (original.responseEntered) {
            if (!readPossession) {
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED)
                return true
            }
            val actionId = original.responseActionId
            if (actionId == null) {
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED)
                return false
            }
            when (val read = owner.value.recoverPossession(actionId)) {
                is LocalSetupFreshDeviceTargetResult.Value -> {
                    if (!freshTargetCurrent(owner, original)) return false
                    original.retainPossession(read.value)
                    original.record?.let {
                        if (original.responseCycle == 0 && it.responseActionId != null)
                            original.retainRecord(journal.retainTargetPossession(it.identity.intentId, read.value))
                        else if (original.responseCycle > 0) {
                            journal.retainSuccessorTargetPossession(it.identity.intentId, read.value)
                            original.retainCycles(journal.responseCycles(it.identity.intentId))
                        }
                    }
                    presentFreshTarget(original, freshTargetStage(original))
                }
                is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                    if (freshTargetCurrent(owner, original)) freshTargetFailure(original, read.reason)
                    return false
                }
            }
        } else presentFreshTarget(original, freshTargetStage(original))
        return freshTargetCurrent(owner, original)
    }

    private fun freshTargetStage(original: LocalSetupFreshDeviceTargetOriginal): LocalSetupFreshDevicePairingStage = when {
        original.continuationAttempted || original.responseCycle > 0 && !original.continuationConfirmed -> LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED
        original.retirement != null -> LocalSetupFreshDevicePairingStage.TARGET_RETIREMENT_REVIEW
        original.verifiedMaster != null -> LocalSetupFreshDevicePairingStage.TARGET_MASTER_VERIFIED
        original.masterImportEntered -> LocalSetupFreshDevicePairingStage.TARGET_MASTER_UNRESOLVED
        original.masterTransfer != null -> LocalSetupFreshDevicePairingStage.TARGET_MASTER_REVIEW
        original.responseEntered -> if (original.possession != null) LocalSetupFreshDevicePairingStage.TARGET_POSSESSION_READY
            else LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED
        original.identity != null -> if (original.challenge != null) LocalSetupFreshDevicePairingStage.TARGET_CHALLENGE_REVIEW
            else if (original.continuationConfirmed) LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_READY
            else LocalSetupFreshDevicePairingStage.SDK_IDENTITY_READY
        original.sdkEntered -> LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED
        original.descriptor != null && original.reference?.phase == LocalDevicePairingTargetPhase.KEY_READY -> LocalSetupFreshDevicePairingStage.TARGET_KEY_READY
        original.preparationEntered -> LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED
        original.input != null -> LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW
        else -> LocalSetupFreshDevicePairingStage.TARGET_INPUT
    }

    private class FreshMasterInventory(val records: List<LocalFreshDevicePairingIntents.MasterRecord>,
        val originals: List<LocalDevicePairingReference>, val blockedRequestId: DomainId?)

    private suspend fun freshMasterInventory(target: Target, client: LocalSetupClient): FreshMasterInventory? {
        if (!deviceAdmissionOwnerCurrent(target, client)) return null
        val records = requireFreshPairingJournal().masters(deviceAdmissionContext(target))
        val read = client.retainedDevicePairings()
        if (!deviceAdmissionOwnerCurrent(target, client)) return null
        return when (read) {
            is LocalCompanyAuthorityResult.Value -> {
                val originals = read.value
                requireOriginal(originals.size <= LocalDevicePairingProfileV1.MAXIMUM_ACTIONS &&
                    originals.map { it.originalActionId }.distinct().size == originals.size &&
                    originals.map { it.originalRequestId }.distinct().size == originals.size)
                records.forEach { record -> originals.singleOrNull { it.originalRequestId == record.identity.requestId }?.let { native ->
                    requireOriginal((record.actionId == null || record.actionId == native.originalActionId) &&
                        record.identity.deviceId == native.deviceId && record.identity.keyId == native.keyId)
                } }
                val retained = target.freshPairingOriginal
                val blocked = retained?.takeIf { it.preparationEntered && records.none { record -> record.identity.requestId == it.requestId } }?.requestId
                    ?: records.firstOrNull { record ->
                        val reference = originals.singleOrNull { it.originalRequestId == record.identity.requestId }
                        reference == null || (reference.phase !in FRESH_MASTER_HANDOFF_PHASES && reference.phase != LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) ||
                            record.identity.requestId !in target.confirmedFreshPairingRequests
                    }?.identity?.requestId
                FreshMasterInventory(records, originals, blocked)
            }
            is LocalCompanyAuthorityResult.Unavailable -> {
                target.freshPairingOriginal?.let { freshMasterFailure(it, read) }
                    ?: change { it.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, problem = authorityProblem(read),
                        freshDevicePairing = null) }
                null
            }
        }
    }

    private suspend fun requireFreshMasterCanBegin(target: Target, client: LocalSetupClient, inventory: FreshMasterInventory) {
        requireOriginal(inventory.blockedRequestId == null && inventory.originals.none {
            it.phase == LocalDevicePairingPhase.PREPARED || it.phase in UNRESOLVED_DEVICE_PAIRING_PHASES })
        val admissions = deviceAdmissionInventory(target, client) ?: throw OriginalRequired()
        requireOriginal(blockedDeviceAdmission(target, admissions) == null)
    }

    private suspend fun inspectFreshMaster(target: Target, client: LocalSetupClient, requestId: DomainId,
        supplied: FreshMasterInventory? = null) {
        val inventory = supplied ?: freshMasterInventory(target, client) ?: return
        requireOriginal(inventory.blockedRequestId == null || inventory.blockedRequestId == requestId ||
            requestId in target.confirmedFreshPairingRequests)
        val retained = target.freshPairingOriginal
        requireOriginal(retained == null || !retained.preparationEntered || retained.requestId == requestId ||
            retained.requestId in target.confirmedFreshPairingRequests)
        val record = inventory.records.singleOrNull { it.identity.requestId == requestId }
        val original = retained?.takeIf { it.requestId == requestId }
            ?: record?.let { LocalSetupFreshDeviceMasterOriginal(it.identity.context, requestId, it.identity.readmission) }
            ?: throw OriginalRequired()
        target.freshPairingOriginal = original
        record?.let { original.retainRecord(it) }
        original.nativeConfirmed = false
        presentFreshMaster(original, freshMasterUnresolvedStage(original), inventory)
        if (readFreshMasterAction(target, client, original, inventory)) {
            val refreshed = freshMasterInventory(target, client) ?: return
            presentFreshMaster(original, freshMasterStage(original), refreshed)
        }
    }

    private suspend fun readFreshMasterAction(target: Target, client: LocalSetupClient,
        original: LocalSetupFreshDeviceMasterOriginal, supplied: FreshMasterInventory? = null): Boolean {
        original.nativeConfirmed = false
        target.confirmedFreshPairingRequests.remove(original.requestId)
        val inventory = supplied ?: freshMasterInventory(target, client) ?: return false
        if (!freshMasterCurrent(target, client, original)) return false
        val record = inventory.records.singleOrNull { it.identity.requestId == original.requestId }
        record?.let { original.retainRecord(it) }
        val reference = inventory.originals.singleOrNull { it.originalRequestId == original.requestId }
        if (reference == null || record == null) {
            presentFreshMaster(original, freshMasterUnresolvedStage(original), inventory)
            change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }
            return false // Missing request/ref is never no-effect or permission for preparation.
        }
        when (val read = client.reviewDevicePairing(reference.originalActionId)) {
            is LocalCompanyAuthorityResult.Value -> {
                if (!freshMasterCurrent(target, client, original)) return false
                requireOriginal(read.value.originalActionId == reference.originalActionId && read.value.phase == reference.phase)
                original.retainAction(read.value)
                requireOriginal(isSdkBoundDeviceAdmissionOriginal(target, read.value))
                original.retainRecord(requireFreshPairingJournal().retainMasterAction(original.context, original.requestId, read.value))
                if (read.value.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) {
                    val retirement = client.recoverUnsignedDevicePairingRetirement(read.value.originalActionId)
                    if (!freshMasterCurrent(target, client, original)) return false
                    when (retirement) {
                        is LocalCompanyAuthorityResult.Value -> {
                            original.retainRetirement(retirement.value)
                            if (original.retirementEntered) original.retainRecord(requireFreshPairingJournal().retainMasterRetirement(
                                original.context, original.requestId, retirement.value))
                        }
                        is LocalCompanyAuthorityResult.Unavailable -> { freshMasterFailure(original, retirement); return false }
                    }
                }
                original.nativeConfirmed = true
                if (read.value.phase in FRESH_MASTER_HANDOFF_PHASES) {
                    requireOriginal(read.value.possession != null)
                    target.confirmedFreshPairingRequests.add(original.requestId)
                } else if (read.value.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) {
                    requireOriginal(original.retirement != null)
                    target.confirmedFreshPairingRequests.add(original.requestId)
                }
                return true
            }
            is LocalCompanyAuthorityResult.Unavailable -> {
                if (freshMasterCurrent(target, client, original)) freshMasterFailure(original, read)
                return false
            }
        }
    }

    private fun freshMasterUnresolvedStage(original: LocalSetupFreshDeviceMasterOriginal): LocalSetupFreshDevicePairingStage =
        if (original.retirementEntered || original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED
        else if (original.proofEntered) LocalSetupFreshDevicePairingStage.MASTER_PROOF_UNRESOLVED
        else if (original.preparationEntered || original.record != null) LocalSetupFreshDevicePairingStage.MASTER_PREPARATION_UNRESOLVED
        else LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE

    private fun freshMasterStage(original: LocalSetupFreshDeviceMasterOriginal): LocalSetupFreshDevicePairingStage = when {
        original.preparationEntered || original.record != null -> {
            if (!original.nativeConfirmed) freshMasterUnresolvedStage(original)
            else if (original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED && original.retirement != null)
                LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIRED
            else if (original.retirementEntered) LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED
            else if (original.retirementReview) LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW
            else when (original.action?.phase) {
                LocalDevicePairingPhase.TARGET_PROVED -> LocalSetupFreshDevicePairingStage.TARGET_PROVED
                LocalDevicePairingPhase.APPROVED -> LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF
                LocalDevicePairingPhase.PREPARED -> if (original.retirementEntered || original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED
        else if (original.proofEntered) LocalSetupFreshDevicePairingStage.MASTER_PROOF_UNRESOLVED
                    else if (original.possession != null) LocalSetupFreshDevicePairingStage.MASTER_POSSESSION_REVIEW
                    else LocalSetupFreshDevicePairingStage.MASTER_CHALLENGE_READY
                else -> freshMasterUnresolvedStage(original)
            }
        }
        original.identity != null -> LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_REVIEW
        else -> LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT
    }

    private fun presentFreshTarget(original: LocalSetupFreshDeviceTargetOriginal,
        stage: LocalSetupFreshDevicePairingStage) = change {
        it.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, freshDevicePairing = original.projection(stage),
            retainedReadmission = null, problem = null)
    }

    private fun presentFreshMaster(original: LocalSetupFreshDeviceMasterOriginal,
        stage: LocalSetupFreshDevicePairingStage, inventory: FreshMasterInventory? = null) = change {
        val previous = it.freshDevicePairing
        val projection = original.projection(stage, inventory?.records.orEmpty(), inventory?.blockedRequestId)
        it.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, freshDevicePairing = if (inventory == null)
            projection.copy(masterOriginals = previous?.masterOriginals.orEmpty(), blockedRequestId = previous?.blockedRequestId)
            else projection, problem = null)
    }

    private fun freshTargetFailure(original: LocalSetupFreshDeviceTargetOriginal, reason: SelfOwnedInstallationFailureV1) = change {
        val stage = when {
            original.continuationAttempted || original.responseCycle > 0 && !original.continuationConfirmed -> LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED
            original.responseEntered -> LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED
            original.sdkEntered -> LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED
            original.preparationEntered -> LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED
            else -> LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE
        }
        it.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, freshDevicePairing = original.projection(stage), problem = reason.toSetupProblem())
    }

    private fun freshMasterFailure(original: LocalSetupFreshDeviceMasterOriginal, reason: LocalCompanyAuthorityResult.Unavailable) {
        original.nativeConfirmed = false
        (native as? Target)?.confirmedFreshPairingRequests?.remove(original.requestId)
        change { current -> current.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, problem = authorityProblem(reason),
            freshDevicePairing = original.projection(freshMasterUnresolvedStage(original)).copy(
                masterOriginals = current.freshDevicePairing?.masterOriginals.orEmpty(),
                blockedRequestId = original.requestId)) }
    }

    private fun freshDocumentFailure(problem: LocalSetupProblem) = change {
        it.copy(problem = problem, freshDevicePairing = it.freshDevicePairing?.copy(reviewId = DomainId.random()))
    }

    private fun requireDeviceAdmissionTarget(): Target = requireTarget().also { target ->
        requireOriginal(deviceAdmissionOwnerCurrent(target, target.localClient))
    }

    private fun deviceAdmissionOwnerCurrent(target: Target, client: LocalSetupClient?): Boolean = withSetupLock(gate) {
        val current = !retiring && native === target && target.localClient === client && client?.isCurrent() == true &&
            view.localClientConnected && target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL
        if (!current && !retiring && native === target) {
            view = view.copy(locked = true, localClientConnected = false,
                localClientConnectionAvailable = false, problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                deviceAdmission = view.deviceAdmission?.copy(reviewId = DomainId.random(),
                    stage = deviceAdmissionUnresolvedStage(target.deviceAdmissionOriginal), outcome = null, eventId = null))
            publishLocked()
        }
        current
    }

    private fun requireDeviceAdmissionJournal(): LocalDeviceAdmissionIntents = checkNotNull(deviceAdmissionIntents)

    private fun deviceAdmissionContext(target: Target): LocalDeviceAdmissionIntents.Context {
        val coordinates = target.context.materialAtOpen.coordinates
        return LocalDeviceAdmissionIntents.Context(coordinates.installationId, coordinates.scope, coordinates.deviceId)
    }

    private class DeviceAdmissionInventory(val records: List<LocalDeviceAdmissionIntents.Record>,
        val originals: List<LocalDevicePairingReference>)

    private suspend fun deviceAdmissionInventory(target: Target, client: LocalSetupClient): DeviceAdmissionInventory? {
        if (!deviceAdmissionOwnerCurrent(target, client)) return null
        val records = requireDeviceAdmissionJournal().records(deviceAdmissionContext(target))
        val read = client.retainedDevicePairings()
        if (!deviceAdmissionOwnerCurrent(target, client)) return null
        return when (read) {
            is LocalCompanyAuthorityResult.Value -> {
                val originals = read.value
                requireOriginal(originals.size <= LocalDevicePairingProfileV1.MAXIMUM_ACTIONS &&
                    originals.map { it.originalActionId }.distinct().size == originals.size &&
                    originals.map { it.originalRequestId }.distinct().size == originals.size)
                records.forEach { record -> originals.singleOrNull { it.originalActionId == record.identity.actionId }?.let { reference ->
                    requireOriginal(reference.originalRequestId == record.identity.requestId &&
                        reference.deviceId == record.identity.deviceId && reference.keyId == record.identity.keyId)
                } }
                DeviceAdmissionInventory(records, originals)
            }
            is LocalCompanyAuthorityResult.Unavailable -> {
                val pending = records.singleOrNull { it.unresolvedAttempt }
                    ?: records.firstOrNull { it.terminal != null && it.identity.actionId !in target.confirmedDeviceAdmissionTerminals }
                val original = target.deviceAdmissionOriginal ?: pending?.let { LocalSetupDeviceAdmissionOriginal(it) }
                if (original != null) {
                    records.singleOrNull { it.identity.actionId == original.actionId }?.let { original.retainRecord(it) }
                    target.deviceAdmissionOriginal = original
                    change { it.copy(deviceAdmissions = LocalSetupDeviceAdmissions(unresolvedActionId = original.actionId)) }
                }
                deviceAdmissionAuthorityFailure(read, original)
                null
            }
        }
    }

    /** Unknown originals and missing retained history cannot be replaced by another selection. */
    private fun blockedDeviceAdmission(target: Target, inventory: DeviceAdmissionInventory): DomainId? {
        val blocked = inventory.records.filter { it.unresolvedAttempt }.map { it.identity.actionId } +
            listOfNotNull(target.deviceAdmissionOriginal?.takeIf { it.unresolvedAttempt }?.actionId) +
            inventory.originals.filter { it.phase in UNRESOLVED_DEVICE_PAIRING_PHASES }.map { it.originalActionId } +
            inventory.records.filter { record -> inventory.originals.none { it.originalActionId == record.identity.actionId } }
                .map { it.identity.actionId }
        requireOriginal(blocked.distinct().size <= 1)
        // Several previously settled originals may be retained after a restart.
        // Revalidate them one at a time; saved terminal labels alone cannot
        // unblock selection or effectful work on a different original.
        return blocked.firstOrNull() ?: inventory.records.firstOrNull {
            it.terminal != null && it.identity.actionId !in target.confirmedDeviceAdmissionTerminals
        }?.identity?.actionId
    }

    private fun requireDeviceAdmissionEffectInventory(target: Target, original: LocalSetupDeviceAdmissionOriginal,
        inventory: DeviceAdmissionInventory) {
        requireOriginal(blockedDeviceAdmission(target, inventory)?.let { it == original.actionId } != false &&
            inventory.records.all { record -> inventory.originals.any { it.originalActionId == record.identity.actionId } } &&
            inventory.originals.none { it.phase in UNRESOLVED_DEVICE_PAIRING_PHASES })
        inventory.records.singleOrNull { it.identity.actionId == original.actionId }?.let { original.retainRecord(it) }
    }

    private suspend fun inspectDeviceAdmissionOriginal(target: Target, client: LocalSetupClient, actionId: DomainId,
        suppliedInventory: DeviceAdmissionInventory? = null, inspectOutcome: Boolean = false) {
        val inventory = suppliedInventory ?: deviceAdmissionInventory(target, client) ?: return
        if (!deviceAdmissionOwnerCurrent(target, client)) return
        val blockedId = blockedDeviceAdmission(target, inventory)
        requireOriginal(blockedId == null || blockedId == actionId)
        val reference = inventory.originals.singleOrNull { it.originalActionId == actionId }
        val record = inventory.records.singleOrNull { it.identity.actionId == actionId }
        val retained = target.deviceAdmissionOriginal
        requireOriginal(retained?.let { !it.unresolvedAttempt || it.actionId == actionId } != false)
        val original = retained?.takeIf { it.actionId == actionId } ?: reference?.let { LocalSetupDeviceAdmissionOriginal(it) }
            ?: record?.let { LocalSetupDeviceAdmissionOriginal(it) } ?: throw OriginalRequired()
        target.deviceAdmissionOriginal = original
        record?.let { original.retainRecord(it) }
        change { it.copy(deviceAdmissions = LocalSetupDeviceAdmissions(inventory.originals, blockedId),
            deviceAdmission = original.projection(deviceAdmissionUnresolvedStage(original)), problem = null) }
        if (reference == null) {
            original.phase = null
            presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE, LocalSetupDeviceAdmissionOutcome.UNAVAILABLE)
            if (original.admissionAttemptEntered || original.record?.terminal != null) lookupDeviceAdmissionOutcome(target, client, original)
            return // Intent identity does not reconstruct a missing native original.
        }
        val reviewed = readDeviceAdmissionAction(target, client, original, reference)
        if (!deviceAdmissionOwnerCurrent(target, client)) return
        if (original.admissionAttemptEntered || original.record?.terminal != null) {
            // Even failed review/recovery cannot re-arm a submitted original or replace lookup.
            if (original.record != null) lookupDeviceAdmissionOutcome(target, client, original)
            return
        }
        if (!reviewed) return
        when (original.phase) {
            LocalDevicePairingPhase.TARGET_PROVED -> presentDeviceAdmission(original,
                if (original.headAttemptEntered) LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED else LocalSetupDeviceAdmissionStage.HEAD_REVIEW)
            LocalDevicePairingPhase.APPROVED -> {
                val read = client.recoverDevicePairingApproval(actionId)
                when (read) {
                    is LocalCompanyAuthorityResult.Value -> {
                        original.retainApproval(read.value)
                        original.retainRecord(requireDeviceAdmissionJournal().retainApproval(requireNotNull(original.record).identity, read.value))
                        if (deviceAdmissionOwnerCurrent(target, client)) {
                            presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVED)
                            if (inspectOutcome) lookupDeviceAdmissionOutcome(target, client, original)
                        }
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (deviceAdmissionOwnerCurrent(target, client))
                        deviceAdmissionAuthorityFailure(read, original)
                }
            }
            LocalDevicePairingPhase.HEAD_CONSENT_INTENT, LocalDevicePairingPhase.SIGNING_INTENT ->
                presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED, LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN)
            else -> presentDeviceAdmission(original, if (original.headAttemptEntered) LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED
                else LocalSetupDeviceAdmissionStage.TARGET_NOT_READY)
        }
    }

    private suspend fun readDeviceAdmissionAction(target: Target, client: LocalSetupClient,
        original: LocalSetupDeviceAdmissionOriginal, reference: LocalDevicePairingReference): Boolean {
        val read = client.reviewDevicePairing(reference.originalActionId)
        if (!deviceAdmissionOwnerCurrent(target, client)) return false
        return when (read) {
            is LocalCompanyAuthorityResult.Value -> {
                original.retainReference(reference)
                original.retainAction(read.value)
                requireOriginal(read.value.phase == reference.phase)
                if (!isSdkBoundDeviceAdmissionOriginal(target, read.value)) {
                    presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.TARGET_NOT_READY)
                    false // A legacy/missing association never gains V2 effect eligibility.
                } else {
                    original.retainRecord(if (read.value.requested.readmission == null)
                        requireDeviceAdmissionJournal().retainOriginal(deviceAdmissionContext(target), read.value)
                    else requireDeviceAdmissionJournal().retainReadmissionOriginal(deviceAdmissionContext(target), read.value))
                    deviceAdmissionOwnerCurrent(target, client)
                }
            }
            is LocalCompanyAuthorityResult.Unavailable -> { deviceAdmissionAuthorityFailure(read, original); false }
        }
    }

    private fun isSdkBoundDeviceAdmissionOriginal(target: Target, action: LocalDevicePairingAction): Boolean {
        val requested = action.requested; val coordinates = target.context.materialAtOpen.coordinates
        return requested.sdkIdentity != null &&
            (if (requested.readmission == null) requested.purpose == LocalDevicePairingProfileV2.PURPOSE &&
                requested.admission.revision.value == 0L else isExplicitSetupReadmissionDefinition(requested)) &&
            requested.request.scope == coordinates.scope && requested.admission.scope == coordinates.scope &&
            requested.admission.admitted &&
            requested.admission.deviceId != coordinates.deviceId && action.challenge.cohostDeviceId == coordinates.deviceId
    }

    private suspend fun lookupDeviceAdmissionOutcome(target: Target, client: LocalSetupClient,
        original: LocalSetupDeviceAdmissionOriginal) {
        val record = requireNotNull(original.record)
        if (!deviceAdmissionOwnerCurrent(target, client)) return
        original.confirmedTerminal = null
        target.confirmedDeviceAdmissionTerminals.remove(original.actionId)
        val unresolvedStage = if (!original.admissionAttemptEntered && record.terminal == null &&
            original.phase == LocalDevicePairingPhase.APPROVED && original.approval != null)
            LocalSetupDeviceAdmissionStage.APPROVED else LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED
        presentDeviceAdmission(original, unresolvedStage)
        val result = client.lookupOriginalDeviceAdmission(original.actionId)
        if (!deviceAdmissionOwnerCurrent(target, client)) return
        when (result) {
            is LocalProvisioningStatus.Applied -> {
                requireOriginal(result.eventId == original.requestId)
                original.retainRecord(requireDeviceAdmissionJournal().retainApplied(record.identity, result.eventId))
                original.confirmedTerminal = LocalDeviceAdmissionIntents.Terminal.APPLIED
                target.confirmedDeviceAdmissionTerminals.add(original.actionId)
                presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPLIED, LocalSetupDeviceAdmissionOutcome.APPLIED, result.eventId)
            }
            LocalProvisioningStatus.NotRecorded -> {
                // Only this actual native/protected settled result proves known no effect.
                original.retainRecord(requireDeviceAdmissionJournal().retainKnownNoEffect(record.identity))
                original.confirmedTerminal = LocalDeviceAdmissionIntents.Terminal.KNOWN_NO_EFFECT
                target.confirmedDeviceAdmissionTerminals.add(original.actionId)
                presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT, LocalSetupDeviceAdmissionOutcome.KNOWN_NO_EFFECT)
            }
            else -> presentDeviceAdmission(original, unresolvedStage, when (result) {
                LocalProvisioningStatus.Denied -> LocalSetupDeviceAdmissionOutcome.DENIED
                LocalProvisioningStatus.Unavailable -> LocalSetupDeviceAdmissionOutcome.UNAVAILABLE
                LocalProvisioningStatus.StorageUncertain -> LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN
                LocalProvisioningStatus.Busy -> LocalSetupDeviceAdmissionOutcome.BUSY
                is LocalProvisioningStatus.Applied, LocalProvisioningStatus.NotRecorded -> error("setup.device-original-lookup-required")
            })
        }
    }

    private fun deviceAdmissionUnresolvedStage(original: LocalSetupDeviceAdmissionOriginal?): LocalSetupDeviceAdmissionStage = when {
        original?.admissionAttemptEntered == true || original?.record?.terminal != null -> LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED
        original?.headAttemptEntered == true || original?.phase in UNRESOLVED_DEVICE_PAIRING_PHASES -> LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED
        else -> LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE
    }

    private fun presentDeviceAdmission(original: LocalSetupDeviceAdmissionOriginal, stage: LocalSetupDeviceAdmissionStage,
        outcome: LocalSetupDeviceAdmissionOutcome? = null, eventId: DomainId? = null) = change {
        it.copy(phase = LocalSetupPhase.DEVICE_ADMISSION,
            deviceAdmissions = deviceAdmissionList(it.deviceAdmissions, original),
            deviceAdmission = original.projection(stage, outcome, eventId), problem = null)
    }

    private fun deviceAdmissionList(list: LocalSetupDeviceAdmissions?, original: LocalSetupDeviceAdmissionOriginal): LocalSetupDeviceAdmissions? =
        list?.copy(unresolvedActionId = if (original.unresolvedAttempt || original.phase in UNRESOLVED_DEVICE_PAIRING_PHASES ||
                list.originals.none { it.originalActionId == original.actionId }) original.actionId
            else list.unresolvedActionId?.takeIf { it != original.actionId })

    private fun deviceAdmissionAuthorityFailure(result: LocalCompanyAuthorityResult.Unavailable,
        original: LocalSetupDeviceAdmissionOriginal?) = change {
        it.copy(phase = LocalSetupPhase.DEVICE_ADMISSION, problem = authorityProblem(result),
            deviceAdmissions = original?.let { selected -> deviceAdmissionList(it.deviceAdmissions, selected) } ?: it.deviceAdmissions,
            deviceAdmission = original?.projection(deviceAdmissionUnresolvedStage(original), LocalSetupDeviceAdmissionOutcome.UNAVAILABLE))
    }

    private fun requirePolicyTarget(): Target = requireTarget().also { target ->
        requireOriginal(policyOwnerCurrent(target, target.localClient))
    }

    private fun policyOwnerCurrent(target: Target, client: LocalSetupClient?): Boolean = withSetupLock(gate) {
        val current = !retiring && native === target && target.localClient === client && client?.isCurrent() == true &&
            view.localClientConnected && target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL
        if (!current && !retiring && native === target) {
            // Retain native work and original data privately. A stale owner's late answer
            // cannot publish another review, an absence claim or successful activation.
            view = view.copy(locked = true, localClientConnected = false,
                localClientConnectionAvailable = false, problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                employeePolicy = view.employeePolicy?.copy(stage = LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED,
                    outcome = null, eventId = null))
            publishLocked()
        }
        current
    }

    private suspend fun policyOriginals(target: Target, client: LocalSetupClient): List<LocalEmployeePolicyActivationReference>? {
        if (!policyOwnerCurrent(target, client)) return null
        val read = client.retainedEmployeePolicies()
        if (!policyOwnerCurrent(target, client)) return null
        return when (read) {
            is LocalCompanyAuthorityResult.Value -> read.value.also { originals ->
                requireOriginal(originals.map { it.originalActionId }.distinct().size == originals.size &&
                    originals.map { it.originalRequestId }.distinct().size == originals.size)
            }
            is LocalCompanyAuthorityResult.Unavailable -> { policyAuthorityFailure(read); null }
        }
    }

    private fun policyReference(original: LocalSetupEmployeePolicyOriginal,
        originals: List<LocalEmployeePolicyActivationReference>): LocalEmployeePolicyActivationReference? =
        originals.singleOrNull { it.originalRequestId == original.requestId }?.also { reference ->
            requireOriginal((original.actionId == null || original.actionId == reference.originalActionId) &&
                (original.actorId == null || original.actorId == reference.actorId))
        }

    private suspend fun inspectPolicyOriginal(target: Target, client: LocalSetupClient, requestId: DomainId,
        suppliedOriginals: List<LocalEmployeePolicyActivationReference>? = null) {
        val originals = suppliedOriginals ?: policyOriginals(target, client) ?: return
        if (!policyOwnerCurrent(target, client)) return
        val reference = originals.singleOrNull { it.originalRequestId == requestId }
        val retained = target.employeePolicyOriginal
        requireOriginal(retained == null || retained.requestId == requestId)
        val original = retained ?: reference?.let {
            LocalSetupEmployeePolicyOriginal(it.originalRequestId, target.context.materialAtOpen.coordinates.scope, it.actorId)
                .also { selected -> selected.actionId = it.originalActionId; selected.preparationAttempted = true }
        } ?: throw OriginalRequired()
        target.employeePolicyOriginal = original
        if (reference == null) {
            presentPolicy(original, if (!original.preparationAttempted) LocalSetupEmployeePolicyStage.DEFINITION
                else if (original.actionId == null) LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED
                else LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED)
            if (original.preparationAttempted) change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }
            return // Missing reference never re-prepares or allocates another request.
        }
        policyReference(original, originals)
        original.phase = reference.phase
        change { it.copy(employeePolicies = LocalSetupEmployeePolicies(originals, false),
            employeePolicy = original.projection(LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED), problem = null) }
        when (reference.phase) {
            LocalEmployeePolicyActivationPhase.PREPARED -> {
                val read = client.reviewEmployeePolicy(reference.originalActionId)
                if (read is LocalCompanyAuthorityResult.Value) retainPolicyAction(original, read.value)
                if (!policyOwnerCurrent(target, client)) return
                when (read) {
                    is LocalCompanyAuthorityResult.Value -> presentPolicy(original,
                        if (original.activationAttempted) LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED
                        else LocalSetupEmployeePolicyStage.REVIEW)
                    is LocalCompanyAuthorityResult.Unavailable -> policyAuthorityFailure(read)
                }
            }
            LocalEmployeePolicyActivationPhase.SIGNING_INTENT -> presentPolicy(original,
                LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED, LocalSetupEmployeePolicyOutcome.STORAGE_UNCERTAIN)
            LocalEmployeePolicyActivationPhase.APPROVED -> {
                val read = client.recoverEmployeePolicyApproval(reference.originalActionId)
                if (read is LocalCompanyAuthorityResult.Value) retainPolicyApproval(original, read.value)
                if (!policyOwnerCurrent(target, client)) return
                when (read) {
                    is LocalCompanyAuthorityResult.Value -> {
                        // Successful native APPROVED recovery excludes pending dispatch/frame work
                        // and rechecks the original head lifetime and preparation cut. Admission
                        // Busy alone proves none of that. Re-arm only this fully joined original;
                        // the rotated review still needs a separate explicit activation decision.
                        original.activationAttempted = false
                        presentPolicy(original, LocalSetupEmployeePolicyStage.APPROVED)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> policyAuthorityFailure(read)
                }
            }
            LocalEmployeePolicyActivationPhase.DISPATCH_INTENT, LocalEmployeePolicyActivationPhase.CONSUMPTION_INTENT,
            LocalEmployeePolicyActivationPhase.CONSUMED, LocalEmployeePolicyActivationPhase.REJECTED -> {
                original.activationAttempted = true
                val read = client.recoverEmployeePolicyConnection(reference.originalActionId)
                if (read is LocalCompanyAuthorityResult.Value) retainPolicyApproval(original, read.value)
                if (!policyOwnerCurrent(target, client)) return
                when (read) {
                    is LocalCompanyAuthorityResult.Value -> {
                        presentPolicy(original, LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED)
                        lookupPolicyOutcome(target, client, original)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> policyAuthorityFailure(read)
                }
            }
        }
    }

    private fun retainPolicyAction(original: LocalSetupEmployeePolicyOriginal, action: LocalEmployeePolicyActivationAction) {
        requireOriginal((original.actionId == null || original.actionId == action.originalActionId) &&
            original.matches(action.requested) && original.approval == null)
        original.actionId = action.originalActionId
        original.requested = action.requested
        original.action = action
        original.phase = LocalEmployeePolicyActivationPhase.PREPARED
        original.companyName = action.companyName
        original.headName = action.headName
        original.headLogin = action.headLogin
        original.rootFingerprint = action.rootFingerprint
    }

    private fun retainPolicyApproval(original: LocalSetupEmployeePolicyOriginal,
        approval: LocalEmployeePolicyActivationAuthorityReceipt) {
        requireOriginal(original.actionId == approval.originalActionId && original.matches(approval.requested) &&
            (original.rootFingerprint == null || original.rootFingerprint == approval.rootFingerprint) &&
            (original.approval == null || original.approval?.authorityDigest == approval.authorityDigest))
        original.requested = approval.requested
        original.approval = approval
        original.rootFingerprint = approval.rootFingerprint
    }

    private suspend fun lookupPolicyOutcome(target: Target, client: LocalSetupClient, original: LocalSetupEmployeePolicyOriginal) {
        val approval = requireNotNull(original.approval)
        requireOriginal(original.matches(approval.requested) && original.actionId == approval.originalActionId)
        if (!policyOwnerCurrent(target, client)) return
        val result = client.lookupEmployeePolicy(approval, requireNotNull(original.requested).nextPolicy)
        if (!policyOwnerCurrent(target, client)) return
        when (result) {
            is LocalProvisioningStatus.Applied -> presentPolicy(original, LocalSetupEmployeePolicyStage.APPLIED,
                LocalSetupEmployeePolicyOutcome.APPLIED, result.eventId)
            LocalProvisioningStatus.NotRecorded -> presentPolicy(original,
                if (original.phase == LocalEmployeePolicyActivationPhase.REJECTED) LocalSetupEmployeePolicyStage.NOT_RECORDED
                else LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED, LocalSetupEmployeePolicyOutcome.NOT_RECORDED)
            LocalProvisioningStatus.Denied -> presentPolicy(original, LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.DENIED)
            LocalProvisioningStatus.Unavailable -> presentPolicy(original, LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.UNAVAILABLE)
            LocalProvisioningStatus.StorageUncertain -> presentPolicy(original, LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.STORAGE_UNCERTAIN)
            LocalProvisioningStatus.Busy -> presentPolicy(original, LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.BUSY)
        }
    }

    private fun presentPolicy(original: LocalSetupEmployeePolicyOriginal, stage: LocalSetupEmployeePolicyStage,
        outcome: LocalSetupEmployeePolicyOutcome? = null, eventId: DomainId? = null) = change {
        it.copy(phase = LocalSetupPhase.EMPLOYEE_POLICY,
            employeePolicy = original.projection(stage, outcome, eventId), problem = null)
    }

    private fun policyAuthorityFailure(result: LocalCompanyAuthorityResult.Unavailable) = change {
        it.copy(phase = LocalSetupPhase.EMPLOYEE_POLICY, problem = authorityProblem(result),
            employeePolicy = it.employeePolicy?.let { original -> original.copy(reviewId = DomainId.random(), stage = when (original.stage) {
                LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED -> LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED
                LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED -> LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED
                LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED -> LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED
                else -> LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED
            }, outcome = null, eventId = null) })
    }

    private fun requireEmployeeTarget(): Target = requireTarget().also { target ->
        requireOriginal(target.localClient?.isCurrent() == true && view.localClientConnected &&
            target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL)
    }

    private fun employeeRecords(target: Target): List<LocalEmployeeSetupIntents.Record> {
        val coordinates = target.context.materialAtOpen.coordinates
        return employeeSetupIntents.records(coordinates.installationId, coordinates.scope, coordinates.deviceId)
    }

    private suspend fun employeeOriginals(client: LocalSetupClient): List<LocalEmployeeEnrollmentReference>? =
        when (val read = client.retainedEmployeeEnrollments()) {
            is LocalCompanyAuthorityResult.Value -> read.value
            is LocalCompanyAuthorityResult.Unavailable -> { employeeAuthorityFailure(read); null }
        }

    private suspend fun inspectEmployeeOriginal(target: Target, client: LocalSetupClient, requestId: DomainId,
        suppliedOriginals: List<LocalEmployeeEnrollmentReference>? = null) {
        target.employeeJournalOpenedRequestId = null
        val originals = suppliedOriginals ?: employeeOriginals(client) ?: return
        val reference = originals.singleOrNull { it.originalRequestId == requestId }
        var record = employeeRecords(target).singleOrNull { it.identity.requestId == requestId }
        if (reference == null) {
            val existing = requireNotNull(record)
            target.employeeIdentity = existing.identity
            target.employeeAction = null; target.employeeConnection = null
            val admittedDevices = client.currentAdmittedDeviceIds()?.takeIf { existing.identity.deviceId in it }
                ?: setOf(existing.identity.deviceId)
            change { it.copy(employeeEnrollment = employeeView(existing.identity, if (!existing.preparing && existing.actionId == null)
                LocalSetupEmployeeEnrollmentStage.DEFINITION else LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                existing.actionId, admittedDeviceIds = admittedDevices), problem = if (existing.preparing) LocalSetupProblem.STATE_UNCERTAIN else null) }
            return // Absence never permits automatic re-prepare of a previously attempted original.
        }
        record?.let { requireOriginal(it.identity.actorId == reference.actorId &&
            (it.actionId == null || it.actionId == reference.originalActionId)) }
        when (reference.phase) {
            LocalEmployeeEnrollmentPhase.PREPARED -> when (val reviewed = client.reviewEmployeeEnrollment(reference.originalActionId)) {
                is LocalCompanyAuthorityResult.Value -> {
                    val action = reviewed.value
                    val coordinates = target.context.materialAtOpen.coordinates
                    val identity = record?.identity ?: LocalEmployeeSetupIntents.Identity(coordinates.installationId,
                        coordinates.scope, coordinates.deviceId, reference.originalRequestId, reference.actorId)
                    requireOriginal(action.originalActionId == reference.originalActionId && action.requested.request.requestId == requestId)
                    employeeSetupIntents.retainNativeOriginal(identity, action)
                    target.employeeIdentity = identity; target.employeeAction = action; target.employeeConnection = null
                    presentEmployeeReview(identity, action)
                }
                is LocalCompanyAuthorityResult.Unavailable -> employeeAuthorityFailure(reviewed)
            }
            LocalEmployeeEnrollmentPhase.SIGNING_INTENT -> {
                val identity = requireNotNull(record).identity
                target.employeeIdentity = identity; target.employeeAction = null; target.employeeConnection = null
                change { it.copy(employeeEnrollment = employeeView(identity, LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED,
                    reference.originalActionId, reference.phase), problem = LocalSetupProblem.STATE_UNCERTAIN) }
            }
            LocalEmployeeEnrollmentPhase.APPROVED -> when (val recovered = client.recoverEmployeeEnrollmentApproval(reference.originalActionId)) {
                is LocalCompanyAuthorityResult.Value -> {
                    val existing = requireNotNull(record) // UI state alone never recreates the native original.
                    target.employeeIdentity = existing.identity
                    presentEmployeeConnection(target, recovered.value, reference.phase)
                    if (existing.passwordAttempted) presentEmployeeAccountResult(target, client.lookupEmployeeEnrollment(requestId))
                }
                is LocalCompanyAuthorityResult.Unavailable -> employeeAuthorityFailure(recovered)
            }
            LocalEmployeeEnrollmentPhase.DISPATCH_INTENT, LocalEmployeeEnrollmentPhase.CONSUMPTION_INTENT,
            LocalEmployeeEnrollmentPhase.CONSUMED, LocalEmployeeEnrollmentPhase.REJECTED -> {
                val existing = requireNotNull(record)
                target.employeeIdentity = existing.identity
                target.employeeAction = null; target.employeeConnection = null
                // The runtime restores the exact original lookup publication, using only the
                // genuine warm handle or fully admitted native cold history. Late-phase
                // recovery never reapproves the head or dispatches an employee password.
                val connection = when (val recovered = client.recoverEmployeeEnrollmentConnection(reference.originalActionId)) {
                    is LocalCompanyAuthorityResult.Value -> recovered.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        change { it.copy(employeeEnrollment = employeeView(existing.identity,
                            LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED, reference.originalActionId, reference.phase),
                            problem = authorityProblem(recovered)) }
                        return
                    }
                }
                if (!services.ownsEmployeeConnection(connection) || connection.originalRequestId != requestId) {
                    change { it.copy(employeeEnrollment = employeeView(existing.identity,
                        LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED, reference.originalActionId, reference.phase),
                        problem = LocalSetupProblem.STATE_UNCERTAIN) }
                    return
                }
                presentEmployeeConnection(target, connection, reference.phase)
                presentEmployeeAccountResult(target, client.lookupEmployeeEnrollment(requestId))
            }
        }
    }

    private fun presentEmployeeReview(identity: LocalEmployeeSetupIntents.Identity, action: LocalEmployeeEnrollmentAction) {
        requireOriginal(action.requested.request.requestId == identity.requestId && action.requested.request.targetId == identity.actorId &&
            action.requested.request.scope == identity.scope && identity.deviceId in action.requested.definition.admittedDeviceIds)
        change { it.copy(employeeEnrollment = employeeView(identity, LocalSetupEmployeeEnrollmentStage.REVIEW,
            action.originalActionId, LocalEmployeeEnrollmentPhase.PREPARED,
            admittedDeviceIds = action.requested.definition.admittedDeviceIds).copy(requested = action.requested,
            companyName = action.companyName, headName = action.headName, headLogin = action.headLogin,
            rootFingerprint = action.rootFingerprint), problem = null) }
    }

    private fun presentEmployeeConnection(target: Target, connection: LocalSetupEmployeeConnection,
        phase: LocalEmployeeEnrollmentPhase) {
        val identity = requireNotNull(target.employeeIdentity)
        val record = employeeSetupIntents.readOriginal(identity)
        requireOriginal(services.ownsEmployeeConnection(connection) && connection.originalRequestId == identity.requestId &&
            connection.actorId == identity.actorId && connection.originalActionId == record.actionId &&
            connection.requested.definitionDigest.value == record.definitionDigest && connection.requested.request.scope == identity.scope &&
            identity.deviceId in connection.requested.definition.admittedDeviceIds)
        target.employeeConnection = connection
        val previous = view.employeeEnrollment?.takeIf { it.originalRequestId == identity.requestId }
        change { it.copy(employeeEnrollment = (previous ?: employeeView(identity, LocalSetupEmployeeEnrollmentStage.APPROVED,
            admittedDeviceIds = connection.requested.definition.admittedDeviceIds))
            .copy(reviewId = DomainId.random(), originalActionId = connection.originalActionId, nativePhase = phase,
                admittedDeviceIds = connection.requested.definition.admittedDeviceIds,
                requested = connection.requested, rootFingerprint = connection.approval.rootFingerprint,
                stage = if (record.passwordAttempted || phase != LocalEmployeeEnrollmentPhase.APPROVED)
                    LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED else LocalSetupEmployeeEnrollmentStage.APPROVED,
                serviceProblem = null), problem = null) }
    }

    private fun presentEmployeeAccountResult(target: Target, result: LocalEnrollmentResult) {
        val identity = requireNotNull(target.employeeIdentity)
        val record = employeeSetupIntents.readOriginal(identity)
        val review = requireNotNull(view.employeeEnrollment)
        change { it.copy(employeeEnrollment = when (result) {
            LocalEnrollmentResult.Created -> review.copy(stage = LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED,
                nativePhase = LocalEmployeeEnrollmentPhase.CONSUMED, firstJournalEnrollmentAvailable = !record.journalAttempted && !record.complete,
                serviceProblem = null)
            LocalEnrollmentResult.Unresolved -> review.copy(stage = LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED)
            is LocalEnrollmentResult.Rejected -> review.copy(stage = if (review.nativePhase == LocalEmployeeEnrollmentPhase.REJECTED)
                LocalSetupEmployeeEnrollmentStage.REJECTED else LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED,
                serviceProblem = result.problem)
        }, problem = null) }
    }

    private fun employeeView(identity: LocalEmployeeSetupIntents.Identity, stage: LocalSetupEmployeeEnrollmentStage,
        actionId: DomainId? = null, phase: LocalEmployeeEnrollmentPhase? = null,
        admittedDeviceIds: Set<DomainId> = setOf(identity.deviceId)): LocalSetupEmployeeEnrollmentView =
        LocalSetupEmployeeEnrollmentView(DomainId.random(), identity.requestId, identity.actorId, identity.scope,
            admittedDeviceIds, stage, originalActionId = actionId, nativePhase = phase)

    private fun employeeAuthorityFailure(result: LocalCompanyAuthorityResult.Unavailable) {
        PosDiag.warn(
            component = "setup.coordinator",
            event = "employee_authority_failure",
            fields = mapOf("reason" to result.reason.name, "phase" to view.phase.name),
        )
        change { it.copy(phase = LocalSetupPhase.EMPLOYEE_ENROLLMENT, problem = authorityProblem(result)) }
    }

    private suspend fun presentInstallationResult(result: LocalMasterInstallationOutcome) {
        when (result) {
            is LocalMasterInstallationOutcome.Installed -> {
                val master = requireNotNull(requireTarget().master)
                val mayEnroll = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL &&
                    master.permitsFirstClientEnrollment()
                change { it.copy(
                phase = LocalSetupPhase.INSTALLATION_RETAINED, receipt = receiptView(result.receipt),
                definitionReview = null, firstAccountHeadLogin = null, localClientConnected = false,
                firstClientEnrollmentAvailable = mayEnroll,
                firstClientEnrollmentContinuationAvailable = mayEnroll,
                localClientConnectionAvailable = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL,
                problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD) }
            }
            LocalMasterInstallationOutcome.AcknowledgementPending -> presentPendingAcknowledgement()
            LocalMasterInstallationOutcome.Busy -> change { it.copy(problem = LocalSetupProblem.BUSY) }
            LocalMasterInstallationOutcome.Unresolved -> fail(LocalSetupProblem.STATE_UNCERTAIN)
        }
    }

    private fun presentPendingAcknowledgement() = change { it.copy(
        phase = LocalSetupPhase.INSTALLATION_ACK_PENDING, receipt = null, definitionReview = null,
        firstAccountHeadLogin = null, problem = null) }

    private fun launchProblem(retained: LocalMasterLaunchRecord.Read,
        coordinates: SelfOwnedAllocationCoordinatesV1, allowAbsent: Boolean): LocalSetupProblem? = when (retained) {
        LocalMasterLaunchRecord.Read.Stopped -> LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED
        LocalMasterLaunchRecord.Read.Unresolved -> LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE
        LocalMasterLaunchRecord.Read.Absent -> if (allowAbsent) null else LocalSetupProblem.STATE_UNCERTAIN
        is LocalMasterLaunchRecord.Read.Running -> if (retained.matches(coordinates)) null else LocalSetupProblem.STATE_UNCERTAIN
    }

    /** Withdraw presentation and deny the actual retained owners. A changed launch hint
     * cannot discard custody or authorize a close/replacement. Normal retirement still owns
     * their eventual close; a refusal never leaves a published or workable client. */
    private suspend fun refuseLaunch(problem: LocalSetupProblem) {
        change { LocalSetupView(work = it.work, locked = it.locked, problem = problem,
            lifecycleStopped = problem == LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED) }
        val owner = withSetupLock(gate) { native }
        if (owner != null) {
            try {
                owner.denyTokenOnce()
                owner.denyOwnedHandlesOnce()
                owner.awaitDenialSettled()
                owner.denialFailure?.let { throw it }
            } catch (failure: Throwable) {
                withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) }
                requestRetirement()
                throw failure
            }
        }
        change { it.copy(phase = LocalSetupPhase.CHOOSE_ROUTE, problem = problem) }
    }

    private suspend fun openOriginalInstallation(keepPendingOwner: Boolean = true,
        expectedLaunch: LocalMasterLaunchRecord.Read.Running? = null) {
        // Plain setup open/refresh is not lifecycle authority. It never clears or bypasses a
        // durable STOP/UNRESOLVED record; only the authenticated lifecycle ingress above may
        // clear STOP. Automatic reopen already refuses these records.
        val retained = withSetupLock(gate) {
            requireOriginal(lanAttachment == null)
            launchRecord.read()
        }
        when (retained) {
            LocalMasterLaunchRecord.Read.Absent -> if (expectedLaunch != null) {
                fail(LocalSetupProblem.STATE_UNCERTAIN)
                return
            }
            LocalMasterLaunchRecord.Read.Stopped -> {
                refuseLaunch(LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED)
                return
            }
            LocalMasterLaunchRecord.Read.Unresolved -> {
                refuseLaunch(LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE)
                return
            }
            is LocalMasterLaunchRecord.Read.Running -> Unit
        }
        val previous = withSetupLock(gate) { native }
        if (retained is LocalMasterLaunchRecord.Read.Running && previous is Target &&
            !retained.matches(previous.context.materialAtOpen.coordinates)) {
            refuseLaunch(LocalSetupProblem.STATE_UNCERTAIN)
            return
        }
        if (keepPendingOwner && (previous as? Target)?.master?.mode?.value == LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING) {
            // Ordinary entry preserves the genuine completion. Only the explicit close/rescan
            // action discards this owner, and only after its actual close is confirmed.
            presentPendingAcknowledgement()
            return
        }
        previous?.let { closeNativeOwner(it) }
        if (!continueWork()) return
        // Always close the preparation/P3 owner, then acquire the original existing-only
        // context. A creating preparation context cannot be relabeled as D7 custody.
        val target = acquireTarget(preparation = false) ?: return
        if (retained is LocalMasterLaunchRecord.Read.Running &&
            !retained.matches(target.context.materialAtOpen.coordinates) ||
            expectedLaunch != null && !expectedLaunch.matches(target.context.materialAtOpen.coordinates)) {
            refuseLaunch(LocalSetupProblem.STATE_UNCERTAIN)
            return
        }
        if (!continueWork() || !readNative(target, verifyOriginalBinding = expectedLaunch != null)) return
        if (!lifecycleAllowsStartup(target.context.materialAtOpen.coordinates)) return
        // Re-read after native observation, immediately before actual runtime acquisition.
        // Android composition owns one nonexported service in the application process;
        // the native existing-only owner remains responsible for exclusive writer custody.
        val refused = withSetupLock(gate) {
            launchProblem(launchRecord.read(), target.context.materialAtOpen.coordinates,
                allowAbsent = expectedLaunch == null && retained == LocalMasterLaunchRecord.Read.Absent)
        }
        if (refused != null) {
            refuseLaunch(refused)
            return
        }
        beginAttachment(target)
        // A throw or Unresolved result settles the invocation but exposes no transfer-status
        // fact. The returned target is HELD_TRANSFER_UNKNOWN: it may still own the native
        // lifetime or may have transferred to an unreturned Master. Never infer absence and
        // never fabricate a target-only close or a Master handle.
        val opened = try {
            services.openMaster(target.context)
        } catch (failure: Throwable) {
            withSetupLock(gate) { target.settleFailedMasterAttachment() }
            throw failure
        }
        when (opened) {
            is LocalSetupMasterOpenResult.Opened -> {
                target.attachMaster(opened.master)
                retainNative(target)
            }
            is LocalSetupMasterOpenResult.Unresolved -> {
                withSetupLock(gate) { target.settleFailedMasterAttachment() }
                acquisitionFailure(opened.reason)
                return
            }
        }
        if (!continueWork()) return
        val master = requireNotNull(target.master)
        if (expectedLaunch != null && master.mode.value != LocalMasterLifecycleMode.OPERATIONAL) {
            fail(LocalSetupProblem.RUNTIME_PUBLICATION_HELD)
            return // No first-account creation, acknowledgement, journal repair or role change on reopening.
        }
        when (master.mode.value) {
            LocalMasterLifecycleMode.ALLOCATION_ONLY -> {
                val original = master.readOriginalSetup()
                val definition = original.definition
                target.definition = definition
                change { it.copy(phase = if (definition == null) LocalSetupPhase.FIRST_ACCOUNT_DETAILS
                    else LocalSetupPhase.FIRST_ACCOUNT_REVIEW,
                    firstAccountHeadLogin = original.company.headLogin,
                    definitionReview = definition?.let { saved ->
                        LocalSetupDefinitionReview(DomainId.random(), saved, original.company.headLogin) },
                    receipt = null, problem = null) }
            }
            LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD, LocalMasterLifecycleMode.OPERATIONAL,
            LocalMasterLifecycleMode.POLICY_HELD -> {
                val original = master.readOriginalSetup()
                // C9: the automatic existing-only reconnect accepts either/both nullable
                // definition and receipt after native validation. Explicit setup entry keeps
                // its original complete-receipt requirement.
                val receipt = original.receipt
                if (expectedLaunch == null) requireNotNull(receipt)
                val mayEnroll = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL &&
                    master.permitsFirstClientEnrollment()
                change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED,
                    receipt = receipt?.let(::receiptView),
                    firstAccountHeadLogin = null, definitionReview = null, localClientConnected = false,
                    firstClientEnrollmentAvailable = mayEnroll,
                    firstClientEnrollmentContinuationAvailable = mayEnroll,
                    localClientConnectionAvailable = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL,
                    problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD) }
            }
            LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING -> presentPendingAcknowledgement()
            else -> fail(LocalSetupProblem.STATE_UNCERTAIN)
        }
    }

    override fun refreshOriginalStatus() {
        start(LocalSetupWork.READING_ORIGINAL_RECEIPT, REFRESH_PHASES) {
            val original = native
            requireOriginal(original != null)
            operation {
                when (original) {
                    is Provisioner -> inspectCompany(original)
                    is Target -> if (lanAttachment != null) readRetainedLanMaster(original)
                        else if (original.master != null && original.localClient != null &&
                            view.localClientConnected) refreshConnectedOriginal(original)
                        else openOriginalInstallation(keepPendingOwner = false)
                    is FreshDeviceTarget -> readFreshTarget(original, original.original)
                    null -> error("setup.original-owner-required")
                }
            }
        }
    }

    /**
     * Explicit manual refresh of an already connected existing-only original. The action is
     * admitted only after the genuine resumePresentation() user action (a locked automatic
     * reconnect is refused by [start]); it never unlocks presentation itself.
     *
     * The positive verification core is a fresh canonical RUN read, a fresh retained-binding
     * read agreeing on all twelve coordinates, true currentness on the Client actually presented
     * as connected, and a fresh record recheck. The production mode qualified here is
     * REUSE_CURRENT_PUBLICATION: the exact published Client/Master/publication is retained with
     * no acquisition, close, withdrawal or second publication. A failed core/target/lifecycle
     * observation refuses without destroying the working connection. The separately permitted
     * confirmed close/reopen mode is not selected by this implementation. Neither path writes a
     * launch hint, creates setup/authority or retires the branch.
     */
    private suspend fun refreshConnectedOriginal(target: Target) {
        try {
            refreshConnectedOriginalCore(target)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (!retiring) refreshRefusal(LocalSetupProblem.STATE_UNCERTAIN)
        }
    }

    private suspend fun refreshConnectedOriginalCore(target: Target) {
        val master = target.master ?: return
        if (!refreshRecord(target)) return
        val verified = try {
            readNative(target, expected = target.context.materialAtOpen.coordinates,
                verifyOriginalBinding = true, master = master)
        } catch (_: OriginalRequired) {
            // The actual readback disagreed with the acquired material/binding. This is a
            // real refusal, not a guessed taxonomy or a retry.
            refreshRefusal(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
            return
        }
        if (!verified) {
            // Preserve the actual mapped native reason from readNative; do not overwrite it
            // with a generic refresh outcome.
            refreshRefusal(view.problem ?: LocalSetupProblem.RUNTIME_PUBLICATION_HELD)
            return
        }
        if (!continueWork()) return
        // Recheck the canonical retained record after the (possibly held) native verification,
        // immediately before any positive claim or replacement publication.
        if (!refreshRecord(target)) return
        if (!continueWork()) return
        val presented = target.localClient
        if (presented == null || !view.localClientConnected) {
            refreshRefusal(LocalSetupProblem.RUNTIME_PUBLICATION_HELD)
            return
        }
        val current = try { presented.isCurrent() } catch (_: Throwable) { false }
        if (!current) {
            // Keep the old lifecycle/publication accounting but make no positive connected
            // claim for a stale or currentness-unknown Client.
            refreshRefusal(LocalSetupProblem.RUNTIME_PUBLICATION_HELD)
            return
        }
        if (master.mode.value != LocalMasterLifecycleMode.OPERATIONAL) {
            refreshRefusal(LocalSetupProblem.RUNTIME_PUBLICATION_HELD)
            return
        }
        // Optional fresh setup read. Nullable definition/receipt are valid C9 inputs after
        // native identity validation and are never repaired or fabricated.
        master.readOriginalSetup()
        if (!continueWork()) return
        finalizeRefreshPositive(target, master, presented)
    }

    /**
     * The final positive state transition is atomic under the setup gate. The optional setup
     * read is a suspension point; a concurrent lifecycle withdrawal, mode change, owner
     * replacement, currentness change or canonical-record change must win over a stale
     * positive claim. The refresh never resurrects a withdrawn publication or recreates one.
     */
    private fun finalizeRefreshPositive(target: Target, master: LocalSetupMaster,
        presented: LocalSetupClient): Boolean = withSetupLock(gate) {
        if (retiring) return@withSetupLock false
        val recorded = (launchRecord.read() as? LocalMasterLaunchRecord.Read.Running)
            ?.matches(target.context.materialAtOpen.coordinates) == true
        val current = try { presented.isCurrent() } catch (_: Throwable) { false }
        val admitted = native === target && target.localClient === presented &&
            view.localClientConnected && current && recorded &&
            master.mode.value == LocalMasterLifecycleMode.OPERATIONAL
        if (!admitted) {
            view = view.copy(
                phase = LocalSetupPhase.ORIGINAL_UNRESOLVED,
                problem = if (!recorded) LocalSetupProblem.STATE_UNCERTAIN
                    else LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                native = null, receipt = null, firstAccountHeadLogin = null,
                definitionReview = null, localClientConnected = false,
                localClientConnectionAvailable = false,
                firstClientEnrollmentAvailable = false,
                firstClientEnrollmentContinuationAvailable = false)
            publishLocked()
            false
        } else {
            view = view.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED,
                receipt = null, firstAccountHeadLogin = null, native = null,
                definitionReview = null, localClientConnected = true,
                firstClientEnrollmentAvailable = false,
                firstClientEnrollmentContinuationAvailable = false,
                localClientConnectionAvailable = true, problem = null)
            publishLocked()
            true
        }
    }

    private fun refreshRecord(target: Target): Boolean {
        return when (val read = launchRecord.read()) {
            is LocalMasterLaunchRecord.Read.Running -> {
                if (read.matches(target.context.materialAtOpen.coordinates)) true
                else {
                    refreshRefusal(LocalSetupProblem.STATE_UNCERTAIN)
                    false
                }
            }
            LocalMasterLaunchRecord.Read.Stopped -> {
                refreshRefusal(LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED)
                false
            }
            LocalMasterLaunchRecord.Read.Absent, LocalMasterLaunchRecord.Read.Unresolved -> {
                refreshRefusal(LocalSetupProblem.STATE_UNCERTAIN)
                false
            }
        }
    }

    private fun refreshRefusal(problem: LocalSetupProblem, connected: Boolean = false) = change {
        it.copy(phase = if (it.phase == LocalSetupPhase.CLOSED) it.phase else LocalSetupPhase.ORIGINAL_UNRESOLVED,
            problem = problem, native = null, receipt = null, firstAccountHeadLogin = null,
            definitionReview = null,
            lifecycleStopped = problem == LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED,
            localClientConnected = connected,
            localClientConnectionAvailable = false,
            firstClientEnrollmentAvailable = false,
            firstClientEnrollmentContinuationAvailable = false)
    }

    /** A status button cannot retire/reopen the Master bound to a terminal LAN selection. */
    private suspend fun readRetainedLanMaster(target: Target) {
        val master = target.master ?: throw OriginalRequired()
        val attachment = withSetupLock(gate) { lanAttachment as? LanHost } ?: throw OriginalRequired()
        requireOriginal(attachment.owner === target && attachment.master === master)
        val original = master.readOriginalSetup()
        withSetupLock(gate) {
            if (retiring || native !== target || target.master !== master || lanAttachment !== attachment) return@withSetupLock
            val operational = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL
            view = view.copy(receipt = original.receipt?.let(::receiptView),
                localClientConnected = view.localClientConnected && operational,
                localClientConnectionAvailable = view.localClientConnectionAvailable && operational,
                firstClientEnrollmentAvailable = view.firstClientEnrollmentAvailable && operational,
                firstClientEnrollmentContinuationAvailable = view.firstClientEnrollmentContinuationAvailable && operational,
                problem = when {
                    attachment.status == LocalSetupLanStatus.UNKNOWN -> LocalSetupProblem.CLOSE_UNCONFIRMED
                    !operational -> LocalSetupProblem.RUNTIME_PUBLICATION_HELD
                    attachment.status == LocalSetupLanStatus.UNAVAILABLE -> LocalSetupProblem.NATIVE_UNAVAILABLE
                    else -> null
                })
            if (!operational && attachment.status in setOf(LocalSetupLanStatus.STARTING, LocalSetupLanStatus.LISTENING)) {
                attachment.status = LocalSetupLanStatus.UNAVAILABLE
                attachment.endpoint = null
            }
            publishLocked()
        }
    }

    override fun lockPresentation(): Unit = withSetupLock(gate) {
        stopLanPairingCourierLocked()
        view = view.copy(locked = true)
        publishLocked()
    }

    override fun resumePresentation(): Unit = withSetupLock(gate) {
        if (retiring || active != null || view.phase == LocalSetupPhase.CLOSED) return@withSetupLock
        if (view.phase == LocalSetupPhase.EMPLOYEE_POLICY) {
            val target = native as? Target ?: return@withSetupLock
            if (!policyOwnerCurrent(target, target.localClient)) return@withSetupLock
        }
        if (view.phase == LocalSetupPhase.DEVICE_ADMISSION) {
            val target = native as? Target ?: return@withSetupLock
            if (!deviceAdmissionOwnerCurrent(target, target.localClient)) return@withSetupLock
        }
        if (view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING && view.freshDevicePairing?.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER) {
            val target = native as? Target ?: return@withSetupLock
            val client = target.localClient ?: return@withSetupLock
            val original = target.freshPairingOriginal ?: return@withSetupLock
            if (!freshMasterCurrent(target, client, original)) return@withSetupLock
        }
        // Native actions remain the originals. New presentation discriminators invalidate old
        // detached callbacks; native checks still own boot/deadline, credentials and continuity.
        view = view.copy(locked = false,
            companyReview = view.companyReview?.copy(reviewId = DomainId.random()),
            branchReview = view.branchReview?.copy(reviewId = DomainId.random()),
            definitionReview = view.definitionReview?.let { LocalSetupDefinitionReview(DomainId.random(), it.snapshot, it.headLogin) },
            employeeEnrollment = view.employeeEnrollment?.copy(reviewId = DomainId.random()),
            employeePolicy = view.employeePolicy?.copy(reviewId = DomainId.random()),
            deviceAdmission = view.deviceAdmission?.copy(reviewId = DomainId.random()),
            freshDevicePairing = view.freshDevicePairing?.copy(reviewId = DomainId.random()),
            retainedReadmission = view.retainedReadmission?.copy(reviewId = DomainId.random()))
        publishLocked()
    }

    /**
     * Immediate unpublication/denial, then independent drain and actual native close. Cancelling
     * an Activity or a waiter cannot cancel this job. Failure retains this owner and native
     * references; the service must keep its process slot and must not publish a replacement.
     */
    public fun requestRetirement(intentional: Boolean = false): Deferred<Unit> {
        // Retain the public call shape for existing disposal callers. Only the private
        // authenticated STOP path may change the durable launch projection.
        withSetupLock(gate) {
            retirement?.let { return it }
            if (intentional) return CompletableDeferred<Unit>().also {
                it.completeExceptionally(IllegalStateException("Authenticated lifecycle STOP is required"))
            }
        }
        return beginRetirement()
    }

    private fun beginRetirement(authenticatedStop: LocalMasterLifecycleIntent? = null): Deferred<Unit> {
        val result: CompletableDeferred<Unit>
        val admitted: Work?
        val captured: OwnedNative?
        withSetupLock(gate) {
            if (authenticatedStop != null) {
                val target = native as? Target
                if (target == null || authenticatedStop.request.action != LocalMasterLifecycleAction.STOP ||
                    !authenticatedStop.matches(target.context.materialAtOpen.coordinates, authenticatedStop.request)) {
                    return CompletableDeferred<Unit>().also {
                        it.completeExceptionally(IllegalStateException("Lifecycle STOP original binding differs"))
                    }
                }
                try { launchRecord.retainStop() }
                catch (_: Exception) {
                    problemLocked(LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE)
                    return CompletableDeferred<Unit>().also {
                        it.completeExceptionally(IllegalStateException("Local stop intent was not durably retained"))
                    }
                }
            }
            // Disposal drains the admitted STOP operation before closing its native owner.
            // Preserve its authenticated launch projection even when the physical close is cached.
            retirement?.let { return it }
            result = CompletableDeferred()
            retirement = result
            retiring = true
            stopLanPairingCourierLocked()
            clientSelfRegPollJob?.cancel()
            clientSelfRegPollJob = null
            clientBranchInfoJob?.cancel()
            clientBranchInfoJob = null
            clientRemoteBranchInfo = null
            pendingSelfRegistrations.values.forEach { it.clearSecret() }
            pendingSelfRegistrations.clear()
            retiringAt = try { elapsed() } catch (_: Exception) { null }
            admitted = active
            captured = native
            lanAttachment?.let {
                if (it is LanClient) try { withdrawLanAuthenticationLocked(it) }
                catch (_: Throwable) { view = view.copy(problem = LocalSetupProblem.CLOSE_UNCONFIRMED) }
                if (it.status != LocalSetupLanStatus.CLOSED && it.status != LocalSetupLanStatus.UNKNOWN)
                    it.status = LocalSetupLanStatus.CLOSING
                it.endpoint = null
            }
            // Keep the admitted work's watch through phase handoff and drain. An idle
            // fresh owner has the same bounded close observation, not a renewed challenge.
            retirementWatchMillis = admitted?.watchMillis ?: if (
                view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING || captured is FreshDeviceTarget
            ) FRESH_PAIRING_OPERATION_MILLIS else OPERATION_MILLIS
            view = view.copy(phase = LocalSetupPhase.CLOSING, work = LocalSetupWork.CLOSING_NATIVE_OWNER, locked = true)
            publishLocked() // No private projection remains before denial/close begins.
        }
        // The actual service unpublishes even when this path was entered by the watchdog or
        // by a failed phase transfer, not only by an Activity/service stop. Do not close or
        // release anything if that local lifecycle notification could not be completed.
        val unpublished = try { beforeRetirement(this, result); true }
        catch (_: Throwable) {
            withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) }
            result.completeExceptionally(IllegalStateException("Setup service unpublication remains unconfirmed"))
            false
        }
        try { captured?.denyTokenOnce() }
        catch (_: Throwable) { withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) } }
        // Deny already returned owners immediately, before waiting for admitted work. The
        // same holder may capture another exact owner during drain; cleanup denies that
        // newly returned handle separately without retrying any uncertain earlier handle.
        try { captured?.denyOwnedHandlesOnce() }
        catch (_: Throwable) { withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) } }
        if (!unpublished) return result
        scope.launch {
            try {
                admitted?.finished?.await()
                withSetupLock(gate) { lanAttachment }?.let { closeLanOwned(it) }
                val actual = withSetupLock(gate) { native }
                if (actual != null) closeNativeOwner(actual)
                withSetupLock(gate) {
                    check(!acquisitionCloseUnobserved && native == null &&
                        (lanAttachment == null || lanAttachment?.status == LocalSetupLanStatus.CLOSED))
                    foundingAction = null; branchAction = null; retainedPreparation = null; freshTargetOriginal = null
                    view = LocalSetupView(phase = LocalSetupPhase.CLOSED, locked = true)
                    publishLocked()
                }
                // Only this actual completion lets the service remove its retained process slot.
                result.complete(Unit)
                execution.stopWatching()
                scope.cancel()
            } catch (_: Throwable) {
                withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) }
                result.completeExceptionally(IllegalStateException("Setup native close remains unconfirmed"))
                // Never retry a possibly reused descriptor, cancel native work or kill cohost.
            }
        }
        return result
    }

    private suspend fun acquireProvisioner(originalOnly: Boolean): Provisioner? {
        // Construct and retain the cleanup holder BEFORE the factory can transfer ownership.
        // No wrapper/lambda/registry construction may intervene after its positive return.
        val owner = Provisioner()
        if (!reserveAcquisition(owner)) return null
        try {
            val result = services.openProvisioner(originalOnly)
            return when (result) {
                is LocalProvisionerOpenResult.Opened -> {
                    owner.capture(result.provisioner) // First: direct reference retention only.
                    retainNative(owner)
                    owner
                }
                is LocalProvisionerOpenResult.Unavailable -> { acquisitionFailure(result.reason); null }
            }
        } catch (failure: Throwable) {
            // The registered holder, not the unwinding stack, owns the exact returned handle.
            // Service null-publication precedes denial, active-work drain and watched close.
            try { requestRetirement() } finally { throw failure }
        }
    }

    private suspend fun acquireTarget(preparation: Boolean): Target? {
        val owner = Target()
        if (!reserveAcquisition(owner)) return null
        try {
            val result = services.openTarget(preparation)
            return when (result) {
                is SelfOwnedNativeOpenResult.Opened -> {
                    owner.capture(result.context) // Before checks, callbacks or result delivery.
                    retainNative(owner)
                    owner
                }
                is SelfOwnedNativeOpenResult.Unresolved -> { acquisitionFailure(result.reason); null }
            }
        } catch (failure: Throwable) {
            try { requestRetirement() } finally { throw failure }
        }
    }

    private fun reserveAcquisition(owner: OwnedNative): Boolean = withSetupLock(gate) {
        if (retiring) return@withSetupLock false
        requireOriginal(lanAttachment == null)
        check(native == null && !acquisitionCloseUnobserved)
        native = owner // Partial ownership is retained before entering either actual factory.
        acquisitionCloseUnobserved = true
        true
    }

    private fun retainNative(owner: OwnedNative) = withSetupLock(gate) {
        check(native === owner) // Already retained; never replace another generation.
        acquisitionCloseUnobserved = false
        // No denial callback here: a concurrent retirement may still be unpublishing the
        // service. That path waits for this admitted Work, then denies/closes this holder.
        // Every acquisition caller checks continueWork() before using the returned owner.
    }

    private fun beginAttachment(target: Target) = withSetupLock(gate) {
        check(native === target && !acquisitionCloseUnobserved)
        target.beginAttachment()
        acquisitionCloseUnobserved = true
    }

    private suspend fun closeNativeOwner(owner: OwnedNative) {
        withSetupLock(gate) {
            check(native === owner)
            view = view.copy(work = LocalSetupWork.CLOSING_NATIVE_OWNER)
            publishLocked()
        }
        try {
            withSetupLock(gate) { lanAttachment?.takeIf { it.owner === owner } }?.let { closeLanOwned(it) }
            // Token withdrawal and actual-owner denial are deliberately separate: the token
            // call may have run before a late target/Master/Client existed, while the newly
            // returned exact owners still require denial. A concurrent attempt is awaited
            // before close can be treated as confirmed.
            var denialFailure: Throwable? = null
            try { owner.denyTokenOnce() }
            catch (failure: Throwable) { denialFailure = failure }
            try { owner.denyOwnedHandlesOnce() }
            catch (failure: Throwable) { if (denialFailure == null) denialFailure = failure }
            owner.awaitDenialSettled()
            owner.closeOnce()
            // A denial/withdrawal that threw is never confirmation and is never retried.
            // Even when the genuine child owners close, unresolved withdrawal custody keeps
            // the lifecycle from reporting CLOSED.
            (denialFailure ?: owner.denialFailure)?.let { throw it }
        }
        catch (failure: Throwable) {
            withSetupLock(gate) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) }
            requestRetirement()
            throw failure
        }
        withSetupLock(gate) {
            check(native === owner)
            native = null
            // Also acknowledges a captured owner whose post-capture handoff failed. An empty
            // holder cannot reach here: closeActual requires the genuine returned handle.
            acquisitionCloseUnobserved = false
            foundingAction = null
            if (!retiring) view = view.copy(work = active?.kind)
            publishLocked()
        }
    }

    private suspend fun inspectCompany(owner: Provisioner,
        priorInspection: LocalProvisionerInspection? = null) {
        val inspection = priorInspection ?: owner.value.inspect()
        if (!continueWork()) return
        when (inspection) {
            LocalProvisionerInspection.Unenrolled -> fail(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
            is LocalProvisionerInspection.Unavailable -> nativeFailure(inspection.reason)
            is LocalProvisionerInspection.FoundingPending -> {
                // The legacy P1 action is never converted into a head founding action.
                when (val result = owner.value.companyAuthority.readOriginalCompanyAndHeadAction()) {
                    is LocalCompanyAuthorityResult.Value -> {
                        requireOriginal(result.value.organizationId == inspection.action.organizationId &&
                            result.value.companyId == inspection.action.companyId && !result.value.enrollmentRetained)
                        presentFounding(owner, result.value)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> authorityFailure(result)
                }
            }
            is LocalProvisionerInspection.Enrolled -> {
                val head = when (val result = owner.value.companyAuthority.inspectCompanyAuthority()) {
                    is LocalCompanyAuthorityResult.Value -> result.value
                    is LocalCompanyAuthorityResult.Unavailable -> { authorityFailure(result); return }
                }
                if (!continueWork()) return
                val company = companyView(inspection.company, head)
                withSetupLock(gate) { foundingAction = null }
                change { it.copy(companyReview = null, company = company, branchReview = null, native = null, receipt = null) }
                val original = inspection.originalAction
                if (original == null) {
                    requireOriginal(!inspection.originalGrantRetained)
                    withSetupLock(gate) { branchAction = null; retainedPreparation = null }
                    change { it.copy(phase = LocalSetupPhase.COMPANY_RETAINED, problem = null) }
                } else {
                    presentBranch(original, company)
                    if (inspection.originalGrantRetained && continueWork()) {
                        when (val grant = recoverOriginalGrant(owner.value)) {
                            is OriginalGrant.Retained -> presentPreparation(original, grant.coordinates)
                            is OriginalGrant.Unresolved -> nativeFailure(grant.reason)
                        }
                    }
                }
            }
        }
    }

    private suspend fun presentFounding(owner: Provisioner, action: LocalCompanyFoundingAction) {
        if (!continueWork()) return
        if (action.enrollmentRetained) {
            // Positive enrolled read is never shown with a new/replacement password form.
            inspectCompany(owner)
            return
        }
        val review = LocalSetupCompanyReview(DomainId.random(), action.companyName, action.installerName,
            action.installerLogin, action.headName, action.headLogin, action.rootFingerprint, action.organizationId,
            action.companyId, action.headAuthorityId, action.headEnrollmentId, action.protection, action.purposes)
        withSetupLock(gate) { foundingAction = action; branchAction = null; retainedPreparation = null }
        change { it.copy(phase = LocalSetupPhase.COMPANY_REVIEW, companyReview = review, company = null,
            branchReview = null, native = null, receipt = null, problem = null) }
    }

    private fun presentBranch(action: LocalProvisionerPendingAction, company: LocalSetupCompanyView) {
        requireOriginal(action.kind == LocalProvisionerActionKind.PREPARE_ORIGINAL_BRANCH &&
            action.organizationId == company.organizationId && action.companyId == company.companyId &&
            action.rootFingerprint == company.rootFingerprint && action.protection == company.protection &&
            action.installerLogin == company.installerLogin)
        val coordinates = requireNotNull(action.allocation)
        requireOriginal(coordinates.scope.organizationId == company.organizationId && coordinates.scope.companyId == company.companyId)
        val review = LocalSetupBranchReview(DomainId.random(), requireNotNull(action.branchName),
            company.rootFingerprint, company.organizationId, company.companyId, coordinates.scope.branchId,
            coordinates.allocationId, coordinates.installationId, coordinates.deviceId, coordinates.firstActorId, action.protection)
        withSetupLock(gate) { branchAction = action; retainedPreparation = null }
        change { it.copy(phase = LocalSetupPhase.BRANCH_REVIEW, branchReview = review,
            companyReview = null, company = company, native = null, receipt = null, problem = null) }
    }

    /** Retained original grant coordinates only: the Android V1 grant or the Windows/macOS V2 grant. */
    private sealed interface OriginalGrant {
        class Retained(val coordinates: SelfOwnedAllocationCoordinatesV1) : OriginalGrant
        data class Unresolved(val reason: SelfOwnedInstallationFailureV1) : OriginalGrant
    }

    private suspend fun issueOriginalGrant(provisioner: LocalProvisioner, action: LocalProvisionerPendingAction,
        secret: CharArray): OriginalGrant =
        when {
            provisioner.issuesNativePreparationV2 -> when (val result = provisioner.issueOriginalNativePreparationV2(action, action.installerLogin, secret)) {
                is SelfOwnedNativePreparationResultV2.Retained -> OriginalGrant.Retained(result.packet.coordinates)
                is SelfOwnedNativePreparationResultV2.Unavailable -> OriginalGrant.Unresolved(result.reason)
            }
            provisioner.issuesNativePreparationIosV1 -> when (val result = provisioner.issueOriginalNativePreparationIosV1(action, action.installerLogin, secret)) {
                is com.ukkera.pos.security.SelfOwnedIosPreparationResultV1.Retained -> OriginalGrant.Retained(result.packet.coordinates)
                is com.ukkera.pos.security.SelfOwnedIosPreparationResultV1.Unavailable -> OriginalGrant.Unresolved(result.reason)
            }
            else -> when (val result = provisioner.issueOriginalPreparation(action, action.installerLogin, secret)) {
                is LocalProvisionerGrant.Retained -> OriginalGrant.Retained(result.packet.coordinates)
                is LocalProvisionerGrant.Unresolved -> OriginalGrant.Unresolved(result.reason)
            }
        }

    private suspend fun recoverOriginalGrant(provisioner: LocalProvisioner): OriginalGrant =
        when {
            provisioner.issuesNativePreparationV2 -> when (val result = provisioner.recoverOriginalNativePreparationV2()) {
                is SelfOwnedNativePreparationResultV2.Retained -> OriginalGrant.Retained(result.packet.coordinates)
                is SelfOwnedNativePreparationResultV2.Unavailable -> OriginalGrant.Unresolved(result.reason)
            }
            provisioner.issuesNativePreparationIosV1 -> when (val result = provisioner.recoverOriginalNativePreparationIosV1()) {
                is com.ukkera.pos.security.SelfOwnedIosPreparationResultV1.Retained -> OriginalGrant.Retained(result.packet.coordinates)
                is com.ukkera.pos.security.SelfOwnedIosPreparationResultV1.Unavailable -> OriginalGrant.Unresolved(result.reason)
            }
            else -> when (val result = provisioner.recoverOriginalPreparation()) {
                is LocalProvisionerGrant.Retained -> OriginalGrant.Retained(result.packet.coordinates)
                is LocalProvisionerGrant.Unresolved -> OriginalGrant.Unresolved(result.reason)
            }
        }

    private fun presentPreparation(action: LocalProvisionerPendingAction, coordinates: SelfOwnedAllocationCoordinatesV1) {
        requireOriginal(sameCoordinates(requireNotNull(action.allocation), coordinates))
        withSetupLock(gate) { retainedPreparation = coordinates }
        change { it.copy(phase = LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, problem = null) }
    }

    private suspend fun readOriginalTarget() {
        val previous = withSetupLock(gate) { native }
        if (previous != null) closeNativeOwner(previous)
        if (!continueWork()) return
        // P3 requires the P2 existing-only observation profile. Even a successfully PREPARED
        // P2 owner is actually closed before reopening here; it cannot be relabeled read-only.
        val owner = acquireTarget(preparation = false) ?: return
        if (!continueWork() || !readNative(owner)) return
        if (!continueWork()) return
        beginAttachment(owner)
        when (val opened = services.openOriginalReceipt(owner.context)) {
            is LocalMasterInstallationReceiptOpenResult.Opened -> {
                owner.attachReceipt(opened)
                retainNative(owner)
                if (!continueWork()) return
                when (val result = opened.client.recoverOriginalReceipt()) {
                    is OriginalInstallationReceiptResult.Found -> {
                        val receipt = result.receipt
                        val coordinates = receipt.core.allocation.coordinates
                        requireOriginal(sameCoordinates(coordinates, owner.context.materialAtOpen.coordinates))
                        val projection = receiptView(receipt)
                        change { it.copy(phase = LocalSetupPhase.ORIGINAL_RECEIPT_FOUND, receipt = projection,
                            problem = LocalSetupProblem.FULL_INSTALLATION_HELD) }
                    }
                    OriginalInstallationReceiptResult.Busy -> fail(LocalSetupProblem.BUSY)
                    OriginalInstallationReceiptResult.Unresolved -> fail(LocalSetupProblem.STATE_UNCERTAIN)
                }
            }
            LocalMasterInstallationReceiptOpenResult.Busy -> acquisitionFailure(SelfOwnedInstallationFailureV1.BUSY)
            LocalMasterInstallationReceiptOpenResult.Unresolved -> acquisitionFailure(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    private suspend fun readNative(owner: Target, expected: SelfOwnedAllocationCoordinatesV1? = null,
        expectedBranch: String? = null, verifyOriginalBinding: Boolean = false,
        master: LocalSetupMaster? = null): Boolean {
        // Windows/macOS retain V2 bindings, iOS retains additive V1 bindings, Android retains legacy V1 bindings.
        val installedTarget = owner.context.materialAtOpen.installedTarget
        val (material, binding) = when (installedTarget) {
            is com.ukkera.pos.security.SelfOwnedNativeInstalledTargetBindingV1 -> {
                when (val read = if (master == null) owner.context.readOriginalNativeBindingV2()
                    else master.readOwnedOriginalNativeBindingV2()) {
                    is com.ukkera.pos.security.SelfOwnedNativeReadResultV2.Retained ->
                        read.material to (read.binding as com.ukkera.pos.security.SelfOwnedNativeOriginalBinding)
                    is com.ukkera.pos.security.SelfOwnedNativeReadResultV2.Unresolved -> { nativeFailure(read.reason); return false }
                }
            }
            is com.ukkera.pos.security.SelfOwnedIosInstalledTargetBindingV1 -> {
                when (val read = if (master == null) owner.context.readOriginalNativeBindingIosV1()
                    else master.readOwnedOriginalNativeBindingIosV1()) {
                    is com.ukkera.pos.security.SelfOwnedIosNativeReadResultV1.Retained ->
                        read.material to (read.binding as com.ukkera.pos.security.SelfOwnedNativeOriginalBinding)
                    is com.ukkera.pos.security.SelfOwnedIosNativeReadResultV1.Unresolved -> { nativeFailure(read.reason); return false }
                }
            }
            else -> {
                when (val read = if (master == null) owner.context.readOriginalNativeBinding()
                    else master.readOwnedOriginalNativeBinding()) {
                    is SelfOwnedNativeReadResult.Retained ->
                        read.material to (read.binding as com.ukkera.pos.security.SelfOwnedNativeOriginalBinding)
                    is SelfOwnedNativeReadResult.Unresolved -> { nativeFailure(read.reason); return false }
                }
            }
        }
        requireOriginal(sameCoordinates(material.coordinates, owner.context.materialAtOpen.coordinates))
        if (verifyOriginalBinding) {
            // Native readback exposes the digest of the complete signed binding. Check
            // consistency with the acquired original without decoding or granting authority.
            val bindingBytes = binding.copyWireBytes()
            val bindingDigest = try { sha256(bindingBytes).value } finally { bindingBytes.fill(0) }
            requireOriginal(bindingDigest == material.originalNativeBindingDigest &&
                bindingDigest == owner.context.materialAtOpen.originalNativeBindingDigest)
        }
        if (expected != null) requireOriginal(sameCoordinates(expected, material.coordinates))
        if (expectedBranch != null) requireOriginal(expectedBranch == material.branchName)
        change { it.copy(phase = LocalSetupPhase.ORIGINAL_TARGET_RETAINED, native = nativeView(material),
            companyReview = null, receipt = null, firstAccountHeadLogin = null, definitionReview = null,
            problem = LocalSetupProblem.FULL_INSTALLATION_HELD) }
        return true
    }

    private fun requireProvisioner(): Provisioner = (native as? Provisioner)
        ?: throw OriginalRequired()
    private fun requireTarget(): Target = (native as? Target) ?: throw OriginalRequired()

    private fun start(kind: LocalSetupWork, phases: Set<LocalSetupPhase>, allowLocked: Boolean = false,
        allowRetainedClientReadmission: Boolean = false, prepare: () -> Operation) {
        val work: Work
        val operation: Operation
        withSetupLock(gate) {
            if (!canAdmit(allowLocked)) return
            // Only the explicit retained-readmission path may leave a transferred Client.
            // Its body withdraws publication and confirms every exact LAN/target close before
            // reopening existing custody. Ordinary pairing work remains irreversibly fenced.
            if ((native as? FreshDeviceTarget)?.lanTransferEntered == true && kind !in LAN_WORK &&
                !allowRetainedClientReadmission) {
                problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return
            }
            if (view.phase !in phases) { problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return }
            val now = try { elapsed() } catch (_: Exception) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN); return }
            // This application watch withdraws publication; only the native Master
            // judges its separate challenge expiry. Retained-admission handoff keeps
            // this watch even after the operation changes the presentation phase.
            val watchMillis = if (kind in FRESH_PAIRING_WORK || view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING)
                FRESH_PAIRING_OPERATION_MILLIS else OPERATION_MILLIS
            if (now > Long.MAX_VALUE - watchMillis) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN); return }
            work = Work(kind, now + watchMillis, watchMillis)
            active = work // No second waiter can queue/copy a secret past this point.
            operation = try { prepare() }
            catch (_: OriginalRequired) {
                active = null; problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return
            } catch (_: Exception) {
                active = null; problemLocked(LocalSetupProblem.INVALID_INPUT); return
            } catch (_: Throwable) {
                active = null; problemLocked(LocalSetupProblem.STATE_UNCERTAIN); return
            }
            view = view.copy(work = kind, problem = null, nativeProblem = null)
            publishLocked()
        }
        scope.launch {
            try {
                if (continueWork()) operation.execute()
            } catch (_: OriginalRequired) {
                fail(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
            } catch (_: Throwable) {
                if (withSetupLock(gate) { acquisitionCloseUnobserved })
                    acquisitionFailure(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                else fail(LocalSetupProblem.STATE_UNCERTAIN)
            } finally {
                try { operation.clear() }
                finally {
                    withSetupLock(gate) {
                        if (active === work) active = null
                        if (!retiring) view = view.copy(work = null)
                        publishLocked()
                    }
                    work.finished.complete(Unit)
                }
            }
        }
    }

    private fun canAdmit(allowLocked: Boolean = false): Boolean {
        if (retiring || view.phase == LocalSetupPhase.CLOSED) return false
        if (view.locked && !allowLocked) return false
        if (active != null) { problemLocked(LocalSetupProblem.BUSY); return false }
        if (acquisitionCloseUnobserved) { problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED); return false }
        return true
    }

    private fun continueWork(): Boolean = withSetupLock(gate) { !retiring }
    private fun change(update: (LocalSetupView) -> LocalSetupView) = withSetupLock(gate) {
        if (!retiring) view = update(view)
        publishLocked()
    }
    private fun fail(problem: LocalSetupProblem) = change {
        if (it.phase == LocalSetupPhase.EMPLOYEE_ENROLLMENT) it.copy(problem = problem,
            employeeEnrollment = it.employeeEnrollment?.let { original -> original.copy(stage = when (original.stage) {
                LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED -> LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED
                LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED -> LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED
                LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED -> LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED
                else -> LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED
            }) })
        else if (it.phase == LocalSetupPhase.EMPLOYEE_POLICY) it.copy(problem = problem,
            employeePolicy = it.employeePolicy?.let { original -> original.copy(reviewId = DomainId.random(),
                stage = when (original.stage) {
                    LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED -> LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED
                    LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED -> LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED
                    LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED -> LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED
                    else -> LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED
                }, outcome = null, eventId = null) })
        else if (it.phase == LocalSetupPhase.DEVICE_ADMISSION) {
            val original = (native as? Target)?.deviceAdmissionOriginal
            it.copy(problem = problem,
                deviceAdmissions = original?.let { selected -> deviceAdmissionList(it.deviceAdmissions, selected) } ?: it.deviceAdmissions,
                deviceAdmission = original?.projection(deviceAdmissionUnresolvedStage(original), LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN)
                    ?: it.deviceAdmission?.copy(reviewId = DomainId.random(), stage = LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE,
                        outcome = LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN, eventId = null))
        }
        else if (it.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING) {
            val target = native as? Target
            val original = target?.freshPairingOriginal
            original?.nativeConfirmed = false
            original?.let { selected -> target?.confirmedFreshPairingRequests?.remove(selected.requestId) }
            it.copy(problem = problem, freshDevicePairing = if (original != null)
                original.projection(freshMasterUnresolvedStage(original)).copy(
                    masterOriginals = it.freshDevicePairing?.masterOriginals.orEmpty(), blockedRequestId = original.requestId)
                else freshTargetOriginal?.let { selected -> selected.projection(when {
                    selected.continuationAttempted || selected.responseCycle > 0 && !selected.continuationConfirmed ->
                        LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED
                    selected.responseEntered -> LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED
                    selected.sdkEntered -> LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED
                    selected.preparationEntered -> LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED
                    else -> freshTargetStage(selected)
                }) } ?: it.freshDevicePairing?.copy(reviewId = DomainId.random(),
                    stage = LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE, nativePhase = null))
        }
        else it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, companyReview = null, definitionReview = null,
            firstAccountHeadLogin = null, problem = problem, nativeProblem = null)
    }
    private fun acquisitionFailure(reason: SelfOwnedInstallationFailureV1) = change {
        it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, companyReview = null,
            problem = LocalSetupProblem.CLOSE_UNCONFIRMED, nativeProblem = reason.toSetupProblem())
    }
    private fun nativeFailure(reason: SelfOwnedInstallationFailureV1) { fail(reason.toSetupProblem()) }
    private fun authorityProblem(result: LocalCompanyAuthorityResult.Unavailable): LocalSetupProblem = result.nativeReason?.toSetupProblem() ?: when (result.reason) {
            LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED -> LocalSetupProblem.HEAD_ENROLLMENT_REQUIRED
            LocalCompanyAuthorityFailure.ORIGINAL_KEY_PREPARATION_REQUIRED -> LocalSetupProblem.ORIGINAL_KEY_PREPARATION_REQUIRED
            LocalCompanyAuthorityFailure.ORIGINAL_TARGET_OWNER_REQUIRED -> LocalSetupProblem.ORIGINAL_TARGET_OWNER_REQUIRED
            LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED -> LocalSetupProblem.ORIGINAL_ACTION_REQUIRED
            LocalCompanyAuthorityFailure.ORIGINAL_ATTEMPT_SETTLEMENT_REQUIRED -> LocalSetupProblem.FULL_INSTALLATION_HELD
            LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE -> LocalSetupProblem.NATIVE_UNAVAILABLE
        }
    private fun authorityFailure(result: LocalCompanyAuthorityResult.Unavailable) {
        val problem = authorityProblem(result)
        change { it.copy(phase = if (problem == LocalSetupProblem.ORIGINAL_KEY_PREPARATION_REQUIRED)
            LocalSetupPhase.ORIGINAL_COMPANY_PENDING else LocalSetupPhase.ORIGINAL_UNRESOLVED,
            companyReview = null, problem = problem) }
    }
    private fun problemLocked(problem: LocalSetupProblem) {
        view = view.copy(problem = problem)
        publishLocked()
    }
    private var cachedQuickProfileLoaded = false
    private var cachedQuickProfile: LocalMasterQuickBranchProfile? = null
    private var cachedHasCustody = false

    private fun saveHeadCustodyCached(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        headCustody.saveHeadCustody(headLogin, headSecret, profile)
        withSetupLock(gate) {
            cachedQuickProfile = profile
            cachedHasCustody = true
            cachedQuickProfileLoaded = true
        }
    }

    private fun readQuickProfileCachedLocked(): LocalMasterQuickBranchProfile? {
        if (!cachedQuickProfileLoaded) {
            cachedQuickProfile = headCustody.readBranchProfile()
            cachedHasCustody = headCustody.hasHeadCustody()
            cachedQuickProfileLoaded = true
        }
        return cachedQuickProfile
    }

    private fun hasHeadCustodyCachedLocked(): Boolean {
        if (!cachedQuickProfileLoaded) {
            cachedQuickProfile = headCustody.readBranchProfile()
            cachedHasCustody = headCustody.hasHeadCustody()
            cachedQuickProfileLoaded = true
        }
        return cachedHasCustody
    }

    private fun publishLocked() {
        val quickProfile = readQuickProfileCachedLocked()
        val branchInfo = quickProfile?.let {
            LocalBranchRegistrationInfoV1(
                branchName = it.branchName,
                companyName = view.company?.companyName ?: it.branchName,
                businessType = it.businessType,
                currencyCode = it.currencyCode,
            )
        } ?: view.native?.let {
            LocalBranchRegistrationInfoV1(
                branchName = it.branchName,
                companyName = view.company?.companyName ?: it.branchName,
            )
        } ?: clientRemoteBranchInfo
        view = view.copy(
            lan = lanViewLocked(),
            freshDevicePairing = view.freshDevicePairing?.copy(lanCourier = lanCourierViewLocked()),
            quickOwnerCustodyAvailable = hasHeadCustodyCachedLocked(),
            branchBusinessType = quickProfile?.businessType,
            lanPairingDiscoveryActive = !retiring && !view.locked && lanDiscoveryScanner != null,
            discoveredLanMasters = if (retiring || view.locked) emptyList() else discoveredLanBeacons.values.toList(),
            manualProbeStatus = if (retiring || view.locked) null else manualProbeStatus,
            pendingEmployeeRegistrations = if (retiring || view.locked) emptyList() else pendingSelfRegistrations.values.map { it.view },
            clientRegistrationBranchInfo = if (retiring || view.locked) null else branchInfo,
            clientRegistrationStatus = if (retiring || view.locked) null else clientSelfRegStatus,
            clientRegistrationError = if (retiring || view.locked) null else clientSelfRegError,
        )
        published.value = if (view.locked) view.copy(companyReview = null, company = null,
            branchReview = null, native = null, receipt = null, firstAccountHeadLogin = null, definitionReview = null,
            employeeEnrollment = null, employeeEnrollments = null, employeePolicy = null, employeePolicies = null,
            deviceAdmission = null, deviceAdmissions = null, freshDevicePairing = null, retainedReadmission = null,
            masterBackups = null, storageMaintenance = null, discoveredLanMasters = emptyList(),
            pendingEmployeeRegistrations = emptyList(), manualProbeStatus = null,
            clientRegistrationBranchInfo = null, clientRegistrationStatus = null, clientRegistrationError = null) else view
    }

    private fun lanViewLocked(): LocalSetupLanView {
        val attachment = lanAttachment
        if (attachment is LanHost && attachment.status in setOf(LocalSetupLanStatus.STARTING, LocalSetupLanStatus.LISTENING) &&
            (attachment.target.master !== attachment.master || attachment.master.mode.value != LocalMasterLifecycleMode.OPERATIONAL)) {
            attachment.status = LocalSetupLanStatus.UNAVAILABLE
            attachment.endpoint = null
        }
        val available = attachment == null && !retiring && !view.locked && active == null && !acquisitionCloseUnobserved
        val target = native as? Target
        val fresh = native as? FreshDeviceTarget
        val original = fresh?.original
        return LocalSetupLanView(
            authenticationAvailable = attachment is LanClient && attachment.authenticationPublished &&
                attachment.authentication?.isCurrent() == true,
            role = attachment?.role,
            status = attachment?.status ?: LocalSetupLanStatus.NOT_ATTACHED,
            endpoint = if (retiring || view.locked) null else attachment?.endpoint,
            hostAvailable = available && view.phase in LAN_HOST_PHASES &&
                target?.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL &&
                !target.installedInThisLifetime,
            clientAvailable = available && view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING &&
                fresh != null && !fresh.lanTransferEntered && original != null && freshTargetOriginal === original &&
                original.responseActionId != null && original.verifiedMaster?.originalPairingActionId == original.responseActionId &&
                original.identity != null && original.possession != null && !original.continuationAttempted,
            networks = if (retiring || view.locked) emptyList() else lanNetworks.toList(),
            discoveryActive = !retiring && !view.locked && attachment is LanClient && attachment.discoveryActive && attachment.canObserve,
            discoveredMasters = if (retiring || view.locked || attachment !is LanClient || !attachment.canObserve)
                emptyList() else attachment.discoveredMasters.toList(),
            networkReselectionRequired = !retiring && !view.locked && attachment is LanClient && attachment.networkReselectionRequired,
        )
    }

    /** Shared rollback detection; OS sampling is not native security-clock qualification. */
    private fun elapsed(): Long = withSetupLock(clockGate) {
        val current = execution.elapsedMillis()
        check(current >= 0 && current >= lastElapsed)
        lastElapsed = current
        current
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

    private sealed class OwnedNative {
        private var closeResult: CompletableDeferred<Unit>? = null
        private val denialGate = LocalSetupMonitor()
        private var tokenDenialOutcome: CompletableDeferred<Unit>? = null
        private val handleDenials = mutableListOf<Pair<Any, CompletableDeferred<Unit>>>()
        private var denialFailureValue: Throwable? = null
        val denialFailure: Throwable? get() = withSetupLock(denialGate) { denialFailureValue }

        /** Withdraws/denies the exact lifecycle token. Never retried after an uncertain outcome. */
        protected abstract fun denyToken()
        /** Denies the actual returned child owners retained by this holder. */
        protected open fun denyOwnedHandles() {}
        protected abstract suspend fun closeActual()

        private fun retainDenialFailure(failure: Throwable) = withSetupLock(denialGate) {
            if (denialFailureValue == null) denialFailureValue = failure
        }

        /** Returns true for the caller that withdrew the token. Other callers can await
         * the same actual outcome without repeating an uncertain attempt. */
        fun denyTokenOnce(): Boolean {
            val outcome: CompletableDeferred<Unit>
            withSetupLock(denialGate) {
                if (tokenDenialOutcome != null) return false
                outcome = CompletableDeferred()
                tokenDenialOutcome = outcome
            }
            try {
                denyToken()
                outcome.complete(Unit)
                return true
            } catch (failure: Throwable) {
                retainDenialFailure(failure)
                outcome.completeExceptionally(failure)
                throw failure
            }
        }

        /**
         * The attempt belongs to the exact returned handle, not its reusable acquisition
         * holder. A later Master/Client gets its own denial after startup drains; an earlier
         * uncertain handle is never retried. Callbacks run outside the native monitor.
         */
        protected fun denyHandleOnce(handle: Any, deny: () -> Unit) {
            val outcome: CompletableDeferred<Unit>
            withSetupLock(denialGate) {
                if (handleDenials.any { it.first === handle }) return
                outcome = CompletableDeferred()
                handleDenials += handle to outcome
            }
            try { deny(); outcome.complete(Unit) }
            catch (failure: Throwable) {
                retainDenialFailure(failure)
                outcome.completeExceptionally(failure)
                // Keep denying other exact owners even when this one remains uncertain.
            }
        }

        fun denyOwnedHandlesOnce() {
            denyOwnedHandles()
            denialFailure?.let { throw it }
        }

        /** Waits for any concurrent denial attempt; an uncertain failure stays retained. */
        suspend fun awaitDenialSettled() {
            val outcomes = withSetupLock(denialGate) {
                listOfNotNull(tokenDenialOutcome) + handleDenials.map { it.second }
            }
            outcomes.forEach { runCatching { it.await() } }
        }

        suspend fun closeOnce() {
            closeResult?.let { it.await(); return }
            val outcome = CompletableDeferred<Unit>()
            closeResult = outcome
            try { closeActual(); outcome.complete(Unit) }
            catch (failure: Throwable) { outcome.completeExceptionally(failure); throw failure }
        }
    }
    private sealed class LanAttachment(
        val owner: OwnedNative,
        var settings: LocalSetupLanSettings,
        val retainedScope: CoroutineScope,
        val role: LocalSetupLanRole,
    ) {
        abstract val captured: Boolean
        var status: LocalSetupLanStatus = if (role == LocalSetupLanRole.HOST)
            LocalSetupLanStatus.STARTING else LocalSetupLanStatus.CONNECTING
        var endpoint: LocalSetupLanEndpoint? = null
        var observedEndpoint: LocalSetupLanEndpoint? = null
        var closeResult: CompletableDeferred<Unit>? = null
        val canObserve: Boolean get() = closeResult == null && status in setOf(
            LocalSetupLanStatus.STARTING, LocalSetupLanStatus.CONNECTING,
            LocalSetupLanStatus.LISTENING, LocalSetupLanStatus.CONNECTED,
        )
        suspend fun closeActual() {
            check(captured) { "Original LAN attachment construction cleanup remains unconfirmed" }
            closeReturned()
        }
        protected abstract suspend fun closeReturned()
    }
    private class LanHost(
        val target: Target,
        val master: LocalSetupMaster,
        settings: LocalSetupLanSettings,
        retainedScope: CoroutineScope,
    ) : LanAttachment(target, settings, retainedScope, LocalSetupLanRole.HOST) {
        @Volatile private var acquired: LocalSetupLanHost? = null
        override val captured: Boolean get() = acquired != null
        val value: LocalSetupLanHost get() = checkNotNull(acquired)
        fun capture(actual: LocalSetupLanHost) { acquired = actual }
        override suspend fun closeReturned() { value.close() }
    }
    private class LanClient(
        val target: FreshDeviceTarget,
        val original: LocalSetupFreshDeviceTargetOriginal,
        val actionId: DomainId,
        settings: LocalSetupLanSettings,
        var selectedEndpoint: LocalSetupLanEndpoint?,
        retainedScope: CoroutineScope,
    ) : LanAttachment(target, settings, retainedScope, LocalSetupLanRole.CLIENT) {
        @Volatile private var acquired: LocalSetupLanClient? = null
        var selectedCandidateId: DomainId? = null
        var discoveryActive: Boolean = false
        var discoveredMasters: List<LocalSetupLanDiscoveredMaster> = emptyList()
        var discoveryObserver: Job? = null
        var connectionMonitor: Job? = null
        var connectedOnce = false
        var automaticResumeRequested = false
        var authentication: LocalSetupLanAuthentication? = null
        var authenticationPublished = false
        var authenticationDenialFailure: Throwable? = null
        var networkReselectionRequired = false
        override val captured: Boolean get() = acquired != null
        val value: LocalSetupLanClient get() = checkNotNull(acquired)
        fun capture(actual: LocalSetupLanClient) { acquired = actual }
        override suspend fun closeReturned() { value.close() }
    }
    private class Provisioner : OwnedNative() {
        @Volatile private var acquired: LocalProvisioner? = null
        // Separate lifetime attempt keys: the two declared ingress domains are independent,
        // and a throw in the first must not skip the second exact-owner attempt.
        private val issuanceDenialKey = Any()
        private val headIssuanceDenialKey = Any()
        val value: LocalProvisioner get() = checkNotNull(acquired)
        // Called once by the admitted acquisition. No checks/allocations before this write.
        fun capture(value: LocalProvisioner) { acquired = value }
        override fun denyToken() = Unit
        override fun denyOwnedHandles() {
            val actual = acquired ?: return // In-flight acquisition is drained, not denied early.
            denyHandleOnce(issuanceDenialKey) { actual.denyNewIssuance() }
            denyHandleOnce(headIssuanceDenialKey) { actual.companyAuthority.denyHeadIssuance() }
        }
        override suspend fun closeActual() { value.close() }
    }
    private class FreshDeviceTarget(val original: LocalSetupFreshDeviceTargetOriginal) : OwnedNative() {
        @Volatile private var acquired: LocalSetupFreshDeviceTarget? = null
        val value: LocalSetupFreshDeviceTarget get() = checkNotNull(acquired)
        @Volatile var lanTransferEntered = false
        fun capture(target: LocalSetupFreshDeviceTarget) { acquired = target }
        override fun denyToken() = Unit
        override fun denyOwnedHandles() {
            // The exact selected Client owns target readback/fence/close after transfer.
            // Retirement may race native retention before its wrapper has captured a Client.
            if (!lanTransferEntered) acquired?.let { actual ->
                denyHandleOnce(actual) { actual.denyNewWork() }
            }
        }
        override suspend fun closeActual() { value.close() }
    }
    private inner class Target : OwnedNative() {
        @Volatile private var acquired: SelfOwnedLocalSecurityContext? = null
        val context: SelfOwnedLocalSecurityContext get() = checkNotNull(acquired)
        fun capture(context: SelfOwnedLocalSecurityContext) { acquired = context }
        @Volatile var master: LocalSetupMaster? = null
            private set
        @Volatile var lifecycle: LocalSetupLifecycleMaster? = null
            private set
        @Volatile private var lifecycleCustodyUnknown = false
        @Volatile private var receiptOwner: LocalMasterInstallationReceiptOpenResult.Opened? = null
        private var attachmentPending = false
        private var clientAttachmentPending = false
        // A settled-but-unconfirmed native custody fact. Clearing the in-flight marker does not
        // prove absence or transfer; these flags keep the holder unresolved until a documented
        // public observation exists.
        private var masterCustodyUnknown = false
        private var clientCustodyUnknown = false
        @Volatile var localClient: LocalSetupClient? = null
            private set
        private var clientObserver: Job? = null
        var employeeIdentity: LocalEmployeeSetupIntents.Identity? = null
        var employeeAction: LocalEmployeeEnrollmentAction? = null
        var employeeConnection: LocalSetupEmployeeConnection? = null
        var employeeJournalOpenedRequestId: DomainId? = null
        var employeePolicyOriginal: LocalSetupEmployeePolicyOriginal? = null
        var deviceAdmissionOriginal: LocalSetupDeviceAdmissionOriginal? = null
        var freshPairingOriginal: LocalSetupFreshDeviceMasterOriginal? = null
        val confirmedFreshPairingRequests = mutableSetOf<DomainId>()
        val confirmedDeviceAdmissionTerminals = mutableSetOf<DomainId>()
        var definition: LocalBranchInstallationSnapshotV2? = null
        @Volatile var installedInThisLifetime: Boolean = false
        fun beginAttachment() {
            check(!attachmentPending && master == null && receiptOwner == null)
            attachmentPending = true
        }
        fun attachMaster(value: LocalSetupMaster) {
            master = value // Capture before checks/continuation; retirement drains this actual owner.
            attachmentPending = false
            masterCustodyUnknown = false
        }
        fun attachLifecycle(value: LocalSetupLifecycleMaster) {
            check(lifecycle == null && master == null)
            lifecycle = value
            lifecycleCustodyUnknown = false
        }
        fun settleFailedLifecycleAttachment() {
            lifecycleCustodyUnknown = true
        }
        fun attachReceipt(value: LocalMasterInstallationReceiptOpenResult.Opened) {
            receiptOwner = value
            attachmentPending = false
        }
        /**
         * The openMaster call settled with no returned Master. Its invocation is no longer in
         * flight, but native custody may have transferred to an unreturned Master. Keep the
         * target HELD_TRANSFER_UNKNOWN; no target-only close is fabricated or treated as CLOSED.
         */
        fun settleFailedMasterAttachment() {
            attachmentPending = false
            masterCustodyUnknown = true
        }
        fun beginClientAttachment() {
            check(localClient == null && !clientAttachmentPending)
            clientAttachmentPending = true
        }
        fun attachClient(value: LocalSetupClient?) {
            localClient = value
            clientAttachmentPending = false // A null return still waited for actual journal closes.
            if (value != null) clientCustodyUnknown = false
        }
        /**
         * connectClient threw. The call settled but an unreturned partial native Client may
         * exist; the known Master remains the exact closeable native owner. No Client handle is
         * fabricated, none is closed, and no safe absence is inferred.
         */
        fun settleFailedClientAttachment() {
            clientAttachmentPending = false
            clientCustodyUnknown = true
        }
        fun watchClient(job: Job) { check(clientObserver == null); clientObserver = job }
        override fun denyToken() {
            // The holder is the exact opaque lifecycle token passed to publication and
            // withdrawal. Withdraw it once; owner denial is a separate exact-handle step.
            services.withdrawClient(this)
        }
        override fun denyOwnedHandles() {
            localClient?.let { actual -> denyHandleOnce(actual) { actual.denyNewWork() } }
            lifecycle?.let { actual -> denyHandleOnce(actual) { actual.denyNewWork() }; return }
            master?.let { actual -> denyHandleOnce(actual) { actual.denyNewWork() }; return }
            receiptOwner?.let { actual -> denyHandleOnce(actual) { actual.denyNewReads() }; return }
            val actual = acquired ?: return
            denyHandleOnce(actual) { actual.denyNewCeremonies(); actual.denyDataUse() }
        }
        override suspend fun closeActual() {
            // A failed transfer can already have consumed the context. Its now-inert close
            // must never be mistaken for actual child-owner closure or free the process slot.
            check(!attachmentPending && !clientAttachmentPending) { "Original child-owner close remains unconfirmed" }
            clientObserver?.cancelAndJoin()
            clientObserver = null
            localClient?.close()
            localClient = null
            val service = master
            val installationHeld = lifecycle
            val reader = receiptOwner
            when {
                service != null -> {
                    check(service.quiesceAndClose()) { "Original master close remains unconfirmed" }
                    master = null
                }
                installationHeld != null -> {
                    check(installationHeld.quiesceAndClose()) { "Installed lifecycle close remains unconfirmed" }
                    lifecycle = null
                }
                reader != null -> { reader.close(); receiptOwner = null }
                masterCustodyUnknown || lifecycleCustodyUnknown -> Unit // No public retained-custody observation.
                else -> context.close()
            }
            definition = null
            employeeIdentity = null; employeeAction = null; employeeConnection = null; employeeJournalOpenedRequestId = null
            employeePolicyOriginal = null; deviceAdmissionOriginal = null; freshPairingOriginal = null
            confirmedDeviceAdmissionTerminals.clear()
            confirmedFreshPairingRequests.clear()
            // A settled call never proves native absence/transfer. Keep the unresolved fact
            // explicit so retirement cannot report CLOSED from a normal Deferred alone.
            check(!clientCustodyUnknown) { "Original unreturned Client custody remains unconfirmed" }
            check(!masterCustodyUnknown) { "Original target transfer remains unconfirmed" }
            check(!lifecycleCustodyUnknown) { "Original installed lifecycle transfer remains unconfirmed" }
        }
    }
    private class Work(val kind: LocalSetupWork, val deadline: Long, val watchMillis: Long) {
        val finished = CompletableDeferred<Unit>()
    }
    private class Operation(val execute: suspend () -> Unit, val clear: () -> Unit)
    private fun operation(clear: () -> Unit = {}, body: suspend () -> Unit): Operation = Operation(body, clear)
    private class OriginalRequired : RuntimeException("Original setup action required")
    private fun requireOriginal(value: Boolean) { if (!value) throw OriginalRequired() }

    override fun toString(): String = "LocalSetupCoordinator([REDACTED])"

    private companion object {
        const val OPERATION_MILLIS = 300_000L
        const val FRESH_PAIRING_OPERATION_MILLIS = 30_000L
        val LAN_WORK = setOf(LocalSetupWork.STARTING_LAN_HOST, LocalSetupWork.CONNECTING_LAN_CLIENT,
            LocalSetupWork.READING_LAN_ATTACHMENT, LocalSetupWork.CLOSING_LAN_ATTACHMENT)
        val LAN_HOST_PHASES = setOf(LocalSetupPhase.INSTALLATION_RETAINED, LocalSetupPhase.EMPLOYEE_ENROLLMENT,
            LocalSetupPhase.EMPLOYEE_POLICY, LocalSetupPhase.DEVICE_ADMISSION, LocalSetupPhase.FRESH_DEVICE_PAIRING,
            LocalSetupPhase.ORIGINAL_UNRESOLVED)
        val STOP_LIFECYCLE_PHASES = LocalSetupPhase.entries.toSet() - setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED)
        val RESUME_LIFECYCLE_PHASES = setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.ORIGINAL_UNRESOLVED)
        val LAN_ACTION_PHASES = LocalSetupPhase.entries.toSet() - setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED)
        val FRESH_PAIRING_WORK = setOf(LocalSetupWork.READING_FRESH_DEVICE_PAIRING,
            LocalSetupWork.PREPARING_FRESH_DEVICE_TARGET, LocalSetupWork.ACQUIRING_FRESH_DEVICE_SDK,
            LocalSetupWork.PREPARING_FRESH_DEVICE_CHALLENGE, LocalSetupWork.RESPONDING_FRESH_DEVICE_CHALLENGE,
            LocalSetupWork.PROVING_FRESH_DEVICE_TARGET, LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT,
            LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, LocalSetupWork.RETIRING_UNSIGNED_DEVICE_PAIRING,
            LocalSetupWork.CONTINUING_UNSIGNED_DEVICE_PAIRING)
        val EMPLOYEE_OPEN_PHASES = setOf(LocalSetupPhase.INSTALLATION_RETAINED, LocalSetupPhase.EMPLOYEE_ENROLLMENT)
        val EMPLOYEE_POLICY_OPEN_PHASES = setOf(LocalSetupPhase.INSTALLATION_RETAINED, LocalSetupPhase.EMPLOYEE_POLICY)
        val DEVICE_ADMISSION_OPEN_PHASES = setOf(LocalSetupPhase.INSTALLATION_RETAINED, LocalSetupPhase.DEVICE_ADMISSION)
        val FRESH_MASTER_HANDOFF_PHASES = setOf(LocalDevicePairingPhase.TARGET_PROVED, LocalDevicePairingPhase.APPROVED)
        val UNRESOLVED_DEVICE_PAIRING_PHASES = setOf(LocalDevicePairingPhase.HEAD_CONSENT_INTENT,
            LocalDevicePairingPhase.SIGNING_INTENT, LocalDevicePairingPhase.UNSIGNED_RETIREMENT_SIGNING_INTENT)
        val TERMINAL_EMPLOYEE_POLICY_PHASES = setOf(LocalEmployeePolicyActivationPhase.CONSUMED, LocalEmployeePolicyActivationPhase.REJECTED)
        val FIRST_ACCOUNT_OPEN_PHASES = setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.ORIGINAL_TARGET_RETAINED,
            LocalSetupPhase.ORIGINAL_RECEIPT_FOUND, LocalSetupPhase.ORIGINAL_UNRESOLVED,
            LocalSetupPhase.FIRST_ACCOUNT_DETAILS, LocalSetupPhase.FIRST_ACCOUNT_REVIEW, LocalSetupPhase.INSTALLATION_RETAINED)
        val REFRESH_PHASES = setOf(LocalSetupPhase.COMPANY_REVIEW, LocalSetupPhase.ORIGINAL_COMPANY_PENDING,
            LocalSetupPhase.COMPANY_RETAINED, LocalSetupPhase.BRANCH_REVIEW,
            LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, LocalSetupPhase.ORIGINAL_TARGET_RETAINED,
            LocalSetupPhase.ORIGINAL_RECEIPT_FOUND, LocalSetupPhase.ORIGINAL_UNRESOLVED,
            LocalSetupPhase.FIRST_ACCOUNT_DETAILS, LocalSetupPhase.FIRST_ACCOUNT_REVIEW, LocalSetupPhase.INSTALLATION_RETAINED,
            LocalSetupPhase.INSTALLATION_ACK_PENDING)

        fun receiptView(receipt: LocalBranchInstallationReceiptV2): LocalSetupReceiptView {
            val coordinates = receipt.core.allocation.coordinates
            return LocalSetupReceiptView(receipt.core.originalRequestId, receipt.core.issuedAttemptId,
                coordinates.installationId, coordinates.scope.branchId, receipt.core.definitionDigest.value,
                receipt.digest.value, receipt.genesis.value)
        }

        fun sameCoordinates(a: SelfOwnedAllocationCoordinatesV1, b: SelfOwnedAllocationCoordinatesV1): Boolean =
            a.allocationId == b.allocationId && a.scope == b.scope && a.installationId == b.installationId &&
                a.assignmentId == b.assignmentId && a.deviceId == b.deviceId && a.storageInstanceId == b.storageInstanceId &&
                a.storageKeyId == b.storageKeyId && a.pepperKeyId == b.pepperKeyId &&
                a.targetSigningKeyId == b.targetSigningKeyId && a.firstActorId == b.firstActorId

        fun companyView(company: LocalProvisionerCompanyView, head: LocalCompanyAuthorityView): LocalSetupCompanyView {
            check(company.rootId == head.rootId && company.organizationId == head.organizationId &&
                company.companyId == head.companyId && company.companyName == head.companyName &&
                company.rootFingerprint == head.rootFingerprint && company.protection == head.protection)
            return LocalSetupCompanyView(company.companyName, company.responsiblePersonName, company.installerLogin,
                head.headName, head.headLogin, company.rootFingerprint, company.organizationId, company.companyId,
                company.protection, head.headAuthorityId, head.headEnrollmentId, head.headEnabled,
                buildSet {
                    if (head.headEnabled && head.policyIssuanceEnabled) add(LocalCompanyHeadPurposeV1.POLICY_PUBLISH)
                    if (head.headEnabled && head.installationIssuanceEnabled) add(LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE)
                })
        }

        private const val MAX_PENDING_SELF_REGISTRATIONS: Int = 16
        private const val MAX_TOTAL_SELF_REGISTRATIONS: Int = 32
        private const val SELF_REGISTRATION_TTL_MILLIS: Long = 30L * 60_000L
        private val DUPLICATE_USERNAME_TEXT: LocalText = LocalText(
            "This username is already taken. Choose a different username and try again.",
            "اسم المستخدم هذا مستخدم بالفعل. اختر اسم مستخدم آخر وأعد المحاولة.",
        )

        fun nativeView(material: SelfOwnedNativeMaterialView): LocalSetupNativeView {
            val ids = material.coordinates
            return LocalSetupNativeView(material.branchName, ids.scope.organizationId, ids.scope.companyId,
                ids.scope.branchId, ids.allocationId, ids.installationId, ids.deviceId, ids.firstActorId,
                material.targetSigningFingerprint, material.originalNativeBindingDigest, material.protection)
        }

        fun SelfOwnedInstallationFailureV1.toSetupProblem(): LocalSetupProblem = when (this) {
            SelfOwnedInstallationFailureV1.BUSY -> LocalSetupProblem.BUSY
            SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM -> LocalSetupProblem.UNSUPPORTED_PLATFORM
            SelfOwnedInstallationFailureV1.INVALID_APPLICATION -> LocalSetupProblem.INVALID_APPLICATION
            SelfOwnedInstallationFailureV1.USER_LOCKED -> LocalSetupProblem.USER_LOCKED
            SelfOwnedInstallationFailureV1.INVALID_INPUT -> LocalSetupProblem.INVALID_INPUT
            SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED -> LocalSetupProblem.AUTHENTICATION_REFUSED
            SelfOwnedInstallationFailureV1.THROTTLED -> LocalSetupProblem.THROTTLED
            SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN -> LocalSetupProblem.ISSUANCE_WITHDRAWN
            SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED -> LocalSetupProblem.CAPACITY_EXHAUSTED
            SelfOwnedInstallationFailureV1.ALREADY_ENROLLED, SelfOwnedInstallationFailureV1.EXISTING_AUTHORITY_REQUIRED,
            SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED -> LocalSetupProblem.ORIGINAL_ACTION_REQUIRED
            SelfOwnedInstallationFailureV1.CONFLICT, SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN -> LocalSetupProblem.STATE_UNCERTAIN
            SelfOwnedInstallationFailureV1.UNAVAILABLE, SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            SelfOwnedInstallationFailureV1.NATIVE_RETIRED -> LocalSetupProblem.NATIVE_UNAVAILABLE
        }
    }
}
