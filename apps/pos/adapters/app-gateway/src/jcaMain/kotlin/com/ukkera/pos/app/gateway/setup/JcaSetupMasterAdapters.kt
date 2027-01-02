package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.gateway.LocalCohostBranchRuntime
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.database.AndroidLocalEmployeeEnrollmentConnection
import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.database.AndroidSelfOwnedMasterService
import com.ukkera.pos.database.BranchOperationalCompactionPolicyV1
import com.ukkera.pos.database.LocalCompactedArchiveSinkV1
import com.ukkera.pos.database.LocalMasterCompactionOutcomeV1
import com.ukkera.pos.database.LocalMasterCompactionStatusV1
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalMasterStateCapture
import com.ukkera.pos.database.LocalOriginalInstallationSetup
import com.ukkera.pos.database.LocalVerifiedBackupCoverageV1
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingApproval
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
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
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleAction
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.security.SelfOwnedNativeReadResult
import com.ukkera.pos.security.SelfOwnedNativeReadResultV2
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import dev.p2pkit.rpc.RpcEndpoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Shared JCA (Desktop + Android) setup adapters over [AndroidSelfOwnedMasterService] and
 * [LocalCohostBranchRuntime]. Preserves exact ownership checks, single-flight LAN host retention,
 * and confirmed teardown ordering.
 */
internal class JcaSetupMasterAdapter(
    val owner: Any,
    private val isActiveSlot: (JcaSetupMasterAdapter) -> Boolean,
    private val clearActiveSlot: (JcaSetupMasterAdapter) -> Unit,
    private val createLanHost: (
        master: AndroidSelfOwnedMasterService,
        scope: CoroutineScope,
        settings: LocalSetupLanSettings,
        selfRegistrationHandler: LocalRpcSelfRegistrationHandler?,
        isRemoteSignInAllowed: () -> Boolean,
    ) -> JcaSetupLanHostAdapter<*>,
) : LocalSetupMaster {
    private val attachmentGate = Any()
    @Volatile private var acquired: AndroidSelfOwnedMasterService? = null
    private var denied = false
    private var lanHost: JcaSetupLanHostAdapter<*>? = null
    val value: AndroidSelfOwnedMasterService get() = checkNotNull(acquired)
    fun capture(value: AndroidSelfOwnedMasterService) { acquired = value }

    fun retainLanHost(
        scope: CoroutineScope,
        settings: LocalSetupLanSettings,
        selfRegistrationHandler: LocalRpcSelfRegistrationHandler? = null,
        isRemoteSignInAllowed: () -> Boolean = { true },
    ): JcaSetupLanHostAdapter<*> = synchronized(attachmentGate) {
        check(isActiveSlot(this))
        lanHost?.let { existing ->
            if (!existing.isClosedConfirmed()) {
                existing.requireSelection(scope, settings)
                return@synchronized existing
            }
            lanHost = null
        }
        check(!denied) { "Original Master is retired" }
        createLanHost(value, scope, settings, selfRegistrationHandler, isRemoteSignInAllowed).also { lanHost = it }
    }

    override suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult =
        value.readOwnedOriginalNativeBinding()

    override suspend fun readOwnedOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 =
        value.readOwnedOriginalNativeBindingV2()

    override val mode: StateFlow<LocalMasterLifecycleMode> get() = value.mode

    override suspend fun permitsFirstClientEnrollment(): Boolean =
        value.originalLocalClient().permitsFirstEnrollment()

    override suspend fun prepareOriginalDefinition(
        account: LocalAccountProvisioning,
        authorityEpoch: Revision,
    ): LocalBranchInstallationSnapshotV2 = value.prepareOriginalDefinition(account, authorityEpoch)

    override suspend fun installOriginal(
        definition: LocalBranchInstallationDefinitionV2,
        headLogin: String,
        headSecret: CharArray,
        employeePassword: CharArray,
    ): LocalMasterInstallationOutcome =
        value.installOriginal(definition, headLogin, headSecret, employeePassword)

    override suspend fun resumeOriginalAcknowledgement(): LocalMasterInstallationOutcome =
        value.resumeOriginalAcknowledgement()

    override suspend fun authenticateAndApplyLifecycle(
        login: LocalLoginIdentifier,
        password: CharArray,
        request: LocalMasterLifecycleRequest,
    ): LocalMasterLifecycleResult = value.authenticateAndApplyLifecycle(login, password, request)

    override suspend fun readOriginalSetup(): LocalOriginalInstallationSetup = value.readOriginalSetup()

    override suspend fun captureFullStateSnapshot(destinationPath: String): LocalMasterStateCapture? =
        value.captureFullStateSnapshot(destinationPath)

    override suspend fun inspectCompactionStatus(
        now: UtcInstant,
        alreadyArchivedThroughSequence: Long?,
        policy: BranchOperationalCompactionPolicyV1,
    ): LocalMasterCompactionStatusV1? =
        value.inspectCompactionStatus(now, alreadyArchivedThroughSequence, policy)

    override suspend fun executeBackupGatedCompaction(
        now: UtcInstant,
        backupCoverage: LocalVerifiedBackupCoverageV1?,
        verifier: RecoveryEvidenceVerifier,
        archiveSegmentSink: LocalCompactedArchiveSinkV1?,
        alreadyArchivedThroughSequence: Long?,
        policy: BranchOperationalCompactionPolicyV1,
    ): LocalMasterCompactionOutcomeV1 = value.executeBackupGatedCompaction(
        now = now,
        backupCoverage = backupCoverage,
        verifier = verifier,
        archiveSegmentSink = archiveSegmentSink,
        alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
        policy = policy,
    )

    override fun denyNewWork() {
        synchronized(attachmentGate) {
            denied = true
            value.denyNewWork()
        }
    }

    override suspend fun quiesceAndClose(): Boolean {
        denyNewWork()
        synchronized(attachmentGate) { lanHost }?.close()
        val closed = value.quiesceAndClose()
        if (closed) {
            check(isActiveSlot(this))
            clearActiveSlot(this)
        }
        return closed
    }
}

internal class JcaSetupLifecycleAdapter(
    private val isActiveSlot: (JcaSetupLifecycleAdapter) -> Boolean,
    private val clearActiveSlot: (JcaSetupLifecycleAdapter) -> Unit,
) : LocalSetupLifecycleMaster {
    @Volatile private var acquired: AndroidSelfOwnedMasterService? = null
    @Volatile private var denied = false
    private val value: AndroidSelfOwnedMasterService get() = checkNotNull(acquired)
    fun capture(value: AndroidSelfOwnedMasterService) { acquired = value }

    override val mode: StateFlow<LocalMasterLifecycleMode> get() = value.mode

    override suspend fun authenticateAndApplyLifecycle(
        login: LocalLoginIdentifier,
        password: CharArray,
        request: LocalMasterLifecycleRequest,
    ): LocalMasterLifecycleResult {
        check(!denied && isActiveSlot(this)) { "Installed lifecycle owner is retired" }
        return if (request.action == LocalMasterLifecycleAction.STOP) {
            value.authenticateAndRecoverLifecycleStop(login, password, request)
        } else {
            value.authenticateAndApplyLifecycle(login, password, request)
        }
    }

    override fun denyNewWork() {
        denied = true
        acquired?.denyNewWork()
    }

    override suspend fun quiesceAndClose(): Boolean {
        denyNewWork()
        val closed = value.quiesceAndClose()
        if (closed) {
            check(isActiveSlot(this))
            clearActiveSlot(this)
        }
        return closed
    }
}

internal class JcaSetupLanHostAdapter<H : Any>(
    private val retainedMaster: AndroidSelfOwnedMasterService,
    private val retainedScope: CoroutineScope,
    private val settings: LocalSetupLanSettings,
    private val requireNetworkAccess: () -> Unit = {},
    private val retainHostOwner: (AndroidOriginalLocalClient) -> H,
    private val startOwner: suspend (H) -> Unit,
    private val endpointOf: suspend (H) -> RpcEndpoint,
    private val syncTrustOf: suspend (H) -> Unit,
    private val closeOwner: suspend (H) -> Unit,
) : LocalSetupLanHost {
    private val gate = Mutex()
    private val captured = CompletableDeferred<H>()
    private var acquisition: Deferred<Unit>? = null
    private var constructorEntered = false
    private var closing: CompletableDeferred<Unit>? = null
    @Volatile private var closedConfirmed = false

    fun isClosedConfirmed(): Boolean = closedConfirmed

    fun requireSelection(scope: CoroutineScope, selection: LocalSetupLanSettings) {
        check(retainedScope === scope && settings.sameSelection(selection)) { "Original Host attachment differs" }
    }

    private fun requireAvailable() {
        check(closing == null && retainedScope.coroutineContext[Job]?.isActive == true) {
            "Original Host attachment is retired"
        }
    }

    private suspend fun acquireOwner(): H {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireAvailable()
            acquisition ?: retainedScope.async(start = CoroutineStart.LAZY) {
                gate.withLock { requireAvailable() }
                requireNetworkAccess()
                val original = retainedMaster.originalLocalClient()
                gate.withLock {
                    requireAvailable()
                    constructorEntered = true
                    try {
                        check(captured.complete(retainHostOwner(original)))
                    } catch (failure: Throwable) {
                        captured.completeExceptionally(failure)
                        throw failure
                    }
                }
            }.also { acquisition = it }
        }
        pending.start()
        pending.await()
        val owner = captured.await()
        currentCoroutineContext().ensureActive()
        gate.withLock { requireAvailable() }
        return owner
    }

    override suspend fun start(): LocalSetupLanEndpoint {
        requireNetworkAccess()
        val owner = acquireOwner()
        requireNetworkAccess()
        startOwner(owner)
        val endpoint = endpointOf(owner)
        currentCoroutineContext().ensureActive()
        gate.withLock { requireAvailable() }
        return LocalSetupLanEndpoint(endpoint.address, endpoint.port)
    }

    override suspend fun endpoint(): LocalSetupLanEndpoint {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireAvailable()
            checkNotNull(acquisition) { "Original Host attachment has not been started" }
        }
        pending.await()
        val owner = captured.await()
        currentCoroutineContext().ensureActive()
        gate.withLock { requireAvailable() }
        val endpoint = endpointOf(owner)
        currentCoroutineContext().ensureActive()
        gate.withLock { requireAvailable() }
        return LocalSetupLanEndpoint(endpoint.address, endpoint.port)
    }

    override suspend fun syncTrustNow() {
        currentCoroutineContext().ensureActive()
        val ready = gate.withLock { closing == null && constructorEntered && captured.isCompleted }
        if (ready) syncTrustOf(captured.await())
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
            gate.withLock { acquisition }?.join()
            if (gate.withLock { constructorEntered }) closeOwner(captured.await())
            closedConfirmed = true
            selected.first.complete(Unit)
        } catch (failure: Throwable) {
            selected.first.completeExceptionally(failure)
            throw failure
        }
    }
}

internal class JcaSetupEmployeeConnectionAdapter(
    val owner: Any,
    val value: AndroidLocalEmployeeEnrollmentConnection,
) : LocalSetupEmployeeConnection {
    override val requested: LocalEmployeeEnrollmentDefinition get() = value.requested
    override val approval: LocalEmployeeEnrollmentAuthorityReceipt get() = value.approval
    override val originalRequestId: DomainId get() = value.originalRequestId
    override val originalActionId: DomainId get() = value.originalActionId
    override val actorId: DomainId get() = value.actorId
}

internal class JcaSetupClientAdapter<R : LocalCohostBranchRuntime>(
    val owner: Any,
    private val isActiveSlot: (JcaSetupClientAdapter<R>) -> Boolean,
    private val clearActiveSlot: (JcaSetupClientAdapter<R>) -> Unit,
) : LocalSetupClient {
    @Volatile private var acquired: R? = null
    val value: R get() = checkNotNull(acquired)
    fun acquiredOrNull(): R? = acquired
    fun capture(value: R) { acquired = value }

    override fun isCurrent(): Boolean = value.isCurrent()
    override fun denyNewWork(): Unit = value.denyNewWork()
    override fun localBranchGateway(): BranchUiGateway? = acquiredOrNull()?.branchGateway

    override suspend fun close() {
        value.close()
        check(isActiveSlot(this))
        clearActiveSlot(this)
    }

    override suspend fun prepareEmployeeEnrollment(
        requestId: DomainId,
        definition: LocalAccountProvisioning,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        value.prepareEmployeeEnrollment(requestId, definition)

    override suspend fun approveEmployeeEnrollment(
        action: LocalEmployeeEnrollmentAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> =
        wrap(value.approveEmployeeEnrollment(action, headLogin, headSecret))

    override suspend fun recoverEmployeeEnrollmentApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> =
        wrap(value.recoverEmployeeEnrollmentApproval(originalActionId))

    override suspend fun recoverEmployeeEnrollmentConnection(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> =
        wrap(value.recoverEmployeeEnrollmentConnection(originalActionId))

    override suspend fun reviewEmployeeEnrollment(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        value.reviewEmployeeEnrollment(originalActionId)

    override suspend fun retainedEmployeeEnrollments(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
        value.retainedEmployeeEnrollments()

    override suspend fun currentAdmittedDeviceIds(): Set<DomainId>? =
        value.currentAdmittedDeviceIds()

    override suspend fun isEmployeeLoginTaken(login: LocalLoginIdentifier): Boolean? =
        value.isEmployeeLoginTaken(login)

    override suspend fun prepareEmployeePolicy(
        requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        value.prepareEmployeePolicy(requestId, nextPolicy)

    override suspend fun approveEmployeePolicy(
        action: LocalEmployeePolicyActivationAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
        try {
            return value.approveEmployeePolicy(action, headLogin, headSecret)
        } finally {
            headSecret.fill('\u0000')
        }
    }

    override suspend fun reviewEmployeePolicy(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        value.reviewEmployeePolicy(originalActionId)

    override suspend fun recoverEmployeePolicyApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        value.recoverEmployeePolicyApproval(originalActionId)

    override suspend fun recoverEmployeePolicyConnection(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        value.recoverEmployeePolicyConnection(originalActionId)

    override suspend fun retainedEmployeePolicies(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
        value.retainedEmployeePolicies()

    override suspend fun activateEmployeePolicy(
        approval: LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalCredentialAdministrationResult = value.activateEmployeePolicy(approval, nextPolicy)

    override suspend fun lookupEmployeePolicy(
        approval: LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalProvisioningStatus = value.lookupEmployeePolicy(approval, nextPolicy)

    override suspend fun retainedDevicePairings(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
        value.retainedDevicePairings()

    override suspend fun prepareDeviceReadmissionData(
        requestId: DomainId,
        retiredDeviceId: DomainId,
        identity: LocalDevicePairingSdkIdentityV2,
        mode: LocalDeviceReadmissionModeV1,
    ): LocalCompanyAuthorityResult<LocalDeviceReadmissionDefinitionV1> =
        value.prepareDeviceReadmissionData(requestId, retiredDeviceId, identity, mode)

    override suspend fun prepareDeviceReadmission(
        requested: LocalDeviceReadmissionDefinitionV1,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        value.prepareDeviceReadmission(requested)

    override suspend fun prepareSdkBoundDevicePairing(
        requestId: DomainId,
        identity: LocalDevicePairingSdkIdentityV2,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        value.prepareSdkBoundDevicePairing(requestId, identity)

    override suspend fun proveDevicePairingTarget(
        action: LocalDevicePairingAction,
        possession: LocalDevicePairingPossession,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        value.proveDevicePairingTarget(action, possession)

    override suspend fun reviewDevicePairing(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        value.reviewDevicePairing(originalActionId)

    override suspend fun approveDevicePairing(
        action: LocalDevicePairingAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        try {
            return value.approveDevicePairing(action, headLogin, headSecret)
        } finally {
            headSecret.fill('\u0000')
        }
    }

    override suspend fun recoverDevicePairingApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
        value.recoverDevicePairingApproval(originalActionId)

    override suspend fun retireKnownUnsignedDevicePairing(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        value.retireKnownUnsignedDevicePairing(originalActionId)

    override suspend fun recoverUnsignedDevicePairingRetirement(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        value.recoverUnsignedDevicePairingRetirement(originalActionId)

    override suspend fun admitOriginalDevice(
        approval: LocalDevicePairingApproval,
    ): LocalCredentialAdministrationResult = value.admitOriginalDevice(approval)

    override suspend fun lookupOriginalDeviceAdmission(
        originalActionId: DomainId,
    ): LocalProvisioningStatus = value.lookupOriginalDeviceAdmission(originalActionId)

    override suspend fun enrollApprovedEmployee(
        originalRequestId: DomainId,
        password: CharArray,
    ): LocalEnrollmentResult = value.enrollApprovedEmployee(originalRequestId, password)

    override suspend fun lookupEmployeeEnrollment(
        originalRequestId: DomainId,
    ): LocalEnrollmentResult = value.lookupEmployeeEnrollment(originalRequestId)

    override suspend fun acquireEmployeeIntentJournal(
        originalRequestId: DomainId,
        action: NativeEmployeeClientJournalAction,
    ): Boolean = value.acquireEmployeeIntentJournal(originalRequestId, action)

    private fun wrap(
        result: LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection>,
    ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> = when (result) {
        is LocalCompanyAuthorityResult.Value ->
            LocalCompanyAuthorityResult.Value(JcaSetupEmployeeConnectionAdapter(owner, result.value))
        is LocalCompanyAuthorityResult.Unavailable -> result
    }
}
