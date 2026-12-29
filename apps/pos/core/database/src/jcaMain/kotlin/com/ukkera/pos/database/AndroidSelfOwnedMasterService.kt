package com.ukkera.pos.database

import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerIdentity
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore

public sealed interface AndroidSelfOwnedMasterOpenResult {
    public class Opened internal constructor(public val service: AndroidSelfOwnedMasterService): AndroidSelfOwnedMasterOpenResult
    public data class Unresolved(public val reason: SelfOwnedInstallationFailureV1): AndroidSelfOwnedMasterOpenResult
}
/**
 * The actual original cohost connection, not a deserializable enrollment request. Only the
 * owning service can construct it, after complete original installation/history admission.
 * It grants no employee session, device-admission permit by itself or replacement-master authority.
 */
public class AndroidOriginalLocalClient internal constructor(
    private val service: AndroidSelfOwnedMasterService,
    public val peer: LocalAuthenticatedPeer,
    public val serviceIncarnationId: DomainId,
    public val compositionMode: com.ukkera.pos.security.LocalSetupCompositionMode,
    public val material: SelfOwnedNativeMaterialView,
    public val receipt: LocalBranchInstallationReceiptV2,
    public val companyName: String,
    public val client: LocalMasterClient,
    public val administration: LocalMasterAdministrationClient,
    public val commandKeys: Set<CommandKey>,
    public val readKeys: Set<ReadKey>,
) {
    public fun isCurrent(): Boolean = service.ownsOriginalClient(this)
    public fun belongsTo(application: SelfOwnedMasterHostOwner): Boolean = belongsToOwner(application)
    /** Identity-only comparison with the service's opaque platform host owner token. */
    internal fun belongsToOwner(owner: Any): Boolean = service.originalClientOwner(this, owner)

    /** Only the fully settled original C1 with no later work may create its first journals. */
    public fun permitsFirstEnrollment(): Boolean = service.permitsFirstClientEnrollment(this)

    /** The actual registered object only; a caller cannot replace this native owner. */
    public fun physicalRecordingGate(): PhysicalRecordingExecutionGate? = service.originalPhysicalGate(this)

    /** Exact owned endpoint/gate association, never a cast of an arbitrary client facade. */
    public fun physicalEndpoint(gate: PhysicalRecordingExecutionGate): LocalMasterEndpoint? =
        service.originalPhysicalEndpoint(this, gate)

    /** Exact active endpoint/kernel association, not equality with the outer Android service ID.
     * Binding ownership alone grants no employee authority and performs no native acquisition. */
    public fun ownsPhysicalInvocation(gate: PhysicalRecordingExecutionGate,
        binding: PhysicalRecordingInvocationBinding): Boolean =
        service.originalPhysicalEndpoint(this, gate)?.ownsPhysicalInvocation(gate, binding) == true

    public fun ownsPhysicalInstruction(gate: PhysicalRecordingExecutionGate,
        binding: PhysicalInstructionNativeBinding): Boolean =
        service.originalPhysicalEndpoint(this, gate)?.ownsPhysicalInstruction(gate, binding) == true

    /** Same original native publication owner, not another root or employee authorization. */
    public suspend fun originalBusinessPublications(): LocalCompanyBusinessPublications? =
        service.originalBusinessPublications(this)

    /** Serializes external native publication custody calls against this Master's Room loans. */
    public fun serializeBusinessPublications(publications: LocalCompanyBusinessPublications): LocalCompanyBusinessPublications =
        service.serializeBusinessPublications(this, publications)

    /** Genuine consumed/cold-admitted enrollment witnesses for original native census only.
     * This issues neither current employee permission nor successfully opened client journals. */
    public suspend fun originalConsumedPhysicalEmployees(): LocalCompanyAuthorityResult<List<OriginalPhysicalEmployeeEnrollment>> =
        service.originalConsumedPhysicalEmployees(this)

    /**
     * Provider-issued rooted ancestry/event verification for a persisted shadow discovery root
     * at this exact current original owner lifetime. Performs zero SQL/anchor writes and confers
     * no discovery omission, clearing, deletion, or financial authority.
     */
    public suspend fun verifySettledOriginalAncestry(
        query: NativeOriginalSettledAncestryQuery,
    ): NativeOriginalSettledAncestryVerification =
        service.verifySettledOriginalAncestry(this, query)

    /** Explicit COMPLETE policy data only; no inferred role/grants and no employee password. */
    public suspend fun prepareEmployeeEnrollment(requestId: DomainId, definition: LocalAccountProvisioning,
        credentialWasProvided: Boolean): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        service.prepareEmployeeEnrollment(this, requestId, definition, credentialWasProvided)

    /** Head secret remains caller-owned. This independently authenticates the named company
     * head for the dedicated new purpose; it never signs in the head as a local employee. */
    public suspend fun approveEmployeeEnrollment(action: LocalEmployeeEnrollmentAction, headLogin: String,
        headSecret: CharArray): LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> =
        service.approveEmployeeEnrollment(this, action, headLogin, headSecret)

    public suspend fun recoverEmployeeEnrollmentApproval(originalActionId: DomainId):
        LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> =
        service.recoverEmployeeEnrollmentApproval(this, originalActionId)

    /** Exact late-phase original connection recovery; lookup/custody only, never re-dispatch. */
    public suspend fun recoverEmployeeEnrollmentConnection(originalActionId: DomainId):
        LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> =
        service.recoverEmployeeEnrollmentConnection(this, originalActionId)

    /** Read-only exact PREPARED action; never allocates, re-prepares or signs after lost delivery. */
    public suspend fun reviewEmployeeEnrollment(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        service.reviewEmployeeEnrollment(this, originalActionId)
    public suspend fun retainedEmployeeEnrollments(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
        service.retainedEmployeeEnrollments(this)
    public suspend fun currentAdmittedDeviceIds(): Set<DomainId>? =
        service.currentAdmittedDeviceIds(this)
    public suspend fun isEmployeeLoginTaken(login: LocalLoginIdentifier): Boolean? =
        service.isEmployeeLoginTaken(this, login)

    /** Selects an already genuinely delivered same-lifetime connection; scalar absence grants nothing. */
    public fun originalEmployeeEnrollment(requestId: DomainId): AndroidLocalEmployeeEnrollmentConnection? =
        service.originalEmployeeEnrollment(this, requestId)
    /** Unavailable before an actual dedicated full-definition approval has been registered. */
    public fun originalEmployeeEnrollmentClient(): AndroidOriginalEmployeeEnrollmentClient? =
        service.originalEmployeeEnrollmentClient(this)
    /** Complete per-target policy preparation on this original native owner, not employee authority. */
    public suspend fun prepareEmployeePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy):
        LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        service.prepareEmployeePolicy(this, requestId, nextPolicy)

    /** The service owns only a cleaned copy; the caller retains its head-secret buffer. */
    public suspend fun approveEmployeePolicy(action: LocalEmployeePolicyActivationAction, headLogin: String,
        headSecret: CharArray): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        service.approveEmployeePolicy(this, action, headLogin, headSecret)

    public suspend fun reviewEmployeePolicy(originalActionId: DomainId):
        LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        service.reviewEmployeePolicy(this, originalActionId)
    public suspend fun recoverEmployeePolicyApproval(originalActionId: DomainId):
        LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        service.recoverEmployeePolicyApproval(this, originalActionId, late = false)
    /** Late-phase original receipt DATA only; cannot re-sign or renew dispatch. */
    public suspend fun recoverEmployeePolicyConnection(originalActionId: DomainId):
        LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        service.recoverEmployeePolicyApproval(this, originalActionId, late = true)
    public suspend fun retainedEmployeePolicies(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
        service.retainedEmployeePolicies(this)

    /** Native validates the exact retained approval before the actual sole writer can activate. */
    public suspend fun activateEmployeePolicy(approval: LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy): LocalCredentialAdministrationResult =
        service.activateEmployeePolicy(this, approval, nextPolicy)
    /** Exact original lookup only; no prepare, signing, dispatch or renewed effect authority. */
    public suspend fun lookupEmployeePolicy(approval: LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy): LocalProvisioningStatus =
        service.lookupEmployeePolicy(this, approval, nextPolicy)

    // BEGIN isolated device-pairing preparation/recovery entry points V1.
    /** Explicit one-new-target DATA preparation on this actual original owner; no admission. */
    public suspend fun prepareDevicePairing(requestId: DomainId, target: LocalDevicePairingTargetDescriptor):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> = service.prepareDevicePairing(this, requestId, target)
    /** Complete SDK-bound DATA captured before this fresh head ceremony. Its target is
     * retained in the descriptor; no caller can append SDK identity to an old approval. */
    public suspend fun prepareSdkBoundDevicePairing(requestId: DomainId, sdkIdentity: LocalDevicePairingSdkIdentityV2):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        service.prepareDevicePairing(this, requestId, sdkIdentity.target, sdkIdentity)
    /** Exact explicit readmission DATA from the current original native/protected census. */
    public suspend fun prepareDeviceReadmissionData(requestId: DomainId, retiredDeviceId: DomainId,
        sdkIdentity: LocalDevicePairingSdkIdentityV2, mode: LocalDeviceReadmissionModeV1):
        LocalCompanyAuthorityResult<LocalDeviceReadmissionDefinitionV1> =
        service.prepareDeviceReadmissionData(this, requestId, retiredDeviceId, sdkIdentity, mode)
    /** The native owner independently qualifies the full source before preparing this purpose. */
    public suspend fun prepareDeviceReadmission(requested: LocalDeviceReadmissionDefinitionV1):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> = service.prepareDeviceReadmission(this, requested)
    public suspend fun proveDevicePairingTarget(action: LocalDevicePairingAction, possession: LocalDevicePairingPossession):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> = service.proveDevicePairingTarget(this, action, possession)
    /** Fresh named-head consent to this ONE new purpose/action. The secret array is cleared;
     * no head/employee session, delegated-device-admin grant or later enrollment is created. */
    public suspend fun approveDevicePairing(action: LocalDevicePairingAction, headLogin: String, headSecret: CharArray):
        LocalCompanyAuthorityResult<LocalDevicePairingApproval> = service.approveDevicePairing(this, action, headLogin, headSecret)
    public suspend fun reviewDevicePairing(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        service.reviewDevicePairing(this, originalActionId)
    /** Original certificate DATA only, even when stale. Never reauthenticate/sign/renew. */
    public suspend fun recoverDevicePairingApproval(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
        service.recoverDevicePairingApproval(this, originalActionId)
    public suspend fun retainedDevicePairings(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
        service.retainedDevicePairings(this)
    public suspend fun retireKnownUnsignedDevicePairing(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        service.retireKnownUnsignedDevicePairing(this, originalActionId)
    public suspend fun recoverUnsignedDevicePairingRetirement(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        service.recoverUnsignedDevicePairingRetirement(this, originalActionId)
    // END isolated device-pairing preparation/recovery entry points V1.

    /** Consume the exact original SDK-bound approval through this Master's sole writer.
     * The approval remains DATA; only its native producer may issue the single-use permit. */
    public suspend fun admitOriginalDevice(approval: LocalDevicePairingApproval): LocalCredentialAdministrationResult =
        service.admitOriginalDevice(this, approval)
    /** Read-only original outcome, joined to retained native and protected history. This
     * neither prepares nor renews an approval, dispatch, device/session or RPC authority. */
    public suspend fun lookupOriginalDeviceAdmission(originalActionId: DomainId): LocalProvisioningStatus =
        service.lookupOriginalDeviceAdmission(this, originalActionId)
    /** Actual same-owner HostClients trust; no caller-supplied pin list or employee grant. */
    public suspend fun acquireRpcHostTrust(): LocalCompanyAuthorityResult<LocalMasterRpcTrust> =
        service.acquireRpcHostTrust(this)

    /** Current authenticated original Master SDK DATA; no capture, repair or serving grant. */
    public suspend fun recoverRpcMasterOriginal(): LocalCompanyAuthorityResult<LocalMasterSdkOriginal> =
        service.recoverRpcMasterOriginal(this)

    /** Retain the exact Host resource before its common owner or any SDK work is constructed.
     * This does not transfer or close the authoritative Master/native lifetime. */
    public fun retainRpcHostResource(resource: LocalMasterRpcHostResource): AndroidOriginalRpcHostRegistration =
        service.retainRpcHostResource(this, resource)
    override fun toString(): String = "AndroidOriginalLocalClient([REDACTED])"
}

/** Once-only same-service resource registration. Original DATA is not a transferable writer,
 * transport, device-admission or employee capability; no raw native owner enters this handle. */
public class AndroidOriginalRpcHostRegistration internal constructor(
    internal val service: AndroidSelfOwnedMasterService,
    internal val original: AndroidOriginalLocalClient,
    internal val resource: LocalMasterRpcHostResource,
) {
    public fun isCurrent(): Boolean = service.ownsRpcHostRegistration(this)
    public suspend fun yieldOriginal(): LocalCompanyAuthorityResult<LocalMasterSdkOriginal> =
        service.yieldRpcMasterOriginal(this)
    override fun toString(): String = "AndroidOriginalRpcHostRegistration([REDACTED])"
}

/** Actual same-P2 setup -> one Room -> runtime/close lifetime. Only opaque native context is
 * accepted; no public path/driver/key/runtime/clock/healthy callback. Client handles cannot
 * close the master. Later incomplete authorization/stock/pending histories remain held. */
public class AndroidSelfOwnedMasterService private constructor(
    // Opaque platform host identity (Android Application or desktop host owner), identity-only.
    private val ownerToken: Any,
    private val platform: SelfOwnedMasterPlatform,
    private val custody: SelfOwnedNativeHistoryCustody,
    private val handlers: List<MasterCommandHandler>,
    private val reads: List<MasterReadHandler>,
    private val physical: PhysicalRecordingExecutionGate,
    private val imports: List<NativeOriginalImportInterpreter>,
    private val stockProjection: StockCanonicalProjectionV2?,
    private val historyProducer: RuntimeHistoryBusinessProducer?,
    private val installationOnly: Boolean,
    private val originalMaterial: SelfOwnedNativeMaterialView,
    private val retailCashierPreview: Boolean,
    private val settledCheckpointOperational: Boolean = false,
    // Held qualification only; FULL_HISTORY except through the named issue-cut qualification route.
    private val retailReturnIssueHistory: RetailReturnIssueHistoryProfile,
    // Held qualification only; null except through the named deadline-archive qualification hooks.
    private val nativeDeadlineArchive: RuntimeNativeDeadlineArchiveProfileV1? = null,
    // Held qualification only; NONE except through the named qualification routes' explicit hook.
    private val retailReturnEntitlementWitness: RetailReturnEntitlementWitnessProfile,
    // Separate held reader switch; FULL_WALK except through the named qualification routes' hook.
    private val retailReturnEntitlementReplay: RetailReturnEntitlementReplayProfile,
) {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default)
    private val watchdog=Executors.newSingleThreadExecutor { command ->
        Thread(command,"ukkera-owned-master-watchdog").apply { isDaemon=true }
    }.asCoroutineDispatcher()
    private val life=MutableStateFlow(LocalMasterLifecycleMode.ALLOCATION_ONLY)
    public val mode: StateFlow<LocalMasterLifecycleMode> = life.asStateFlow()
    private val lifecycleGate=Any()
    private val installationSlot=Semaphore(1)
    private val rpcTrustReadQueue = Semaphore(128)
    private val installation=AtomicReference<Job?>(null)
    private val closing=AtomicReference<CompletableDeferred<Boolean>?>(null)
    private var roomOwner: RoomRuntimeHistoryOwner?=null
    private var composition: RoomSelfOwnedMasterComposition?=null
    private var peer: LocalAuthenticatedPeer?=null
    // Set only after full native-history admission or a successful native ACK completion.
    // Immutable saved result DATA survives later runtime admission/activation failure.
    private var installedReceipt: LocalBranchInstallationReceiptV2?=null
    private val serviceIncarnationId = DomainId.random()
    @Volatile private var originalClient: AndroidOriginalLocalClient? = null
    // Retained before common construction; never replaced or forgotten on unknown cleanup.
    private var rpcHostRegistration: AndroidOriginalRpcHostRegistration? = null // lifecycleGate
    private var rpcPeerRegistration: LocalMasterRpcPeerRegistration? = null // lifecycleGate
    // Same-lifetime registered capabilities only, never cold custody inferred from account rows.
    private var employeeConnections = emptyList<AndroidLocalEmployeeEnrollmentConnection>() // lifecycleGate
    private var employeeClients = emptyList<AndroidEmployeeClientCustody>() // lifecycleGate
    private var employeeEnrollmentClient: AndroidOriginalEmployeeEnrollmentClient? = null // lifecycleGate
    private var devicePairingBridge: RoomSelfOwnedDevicePairings? = null // same installation slot/job; DATA only
    // Presentation/dispatch state only. The native owner retains and validates the actual
    // completion capability; this snapshot cannot grant an ACK or stand in for the full scan.
    private var reopenedAcknowledgement: OriginalNativeHistorySnapshot?=null
    // Populated ONLY when an otherwise completely intact original history scan is held solely
    // for FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE. Grants zero writer/RUN authority.
    @Volatile private var heldSourceSnapshot: RuntimeHistoryHeldSourceSnapshot? = null
    private var heldSourceEvaluator: RuntimeHistoryHeldSourceEvaluator? = null
    public val heldSourceClassification: LocalMasterHeldSourceClassification?
        get() = if (life.value == LocalMasterLifecycleMode.UNRESOLVED && closing.get() == null && heldSourceSnapshot != null)
            LocalMasterHeldSourceClassification.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE
        else null
    public val localConnectionId: DomainId? get() = if(life.value==LocalMasterLifecycleMode.OPERATIONAL) peer?.connectionId else null
    public val client: LocalMasterClient? get() = if(life.value==LocalMasterLifecycleMode.OPERATIONAL) composition?.endpoint else null
    public val enrollment: LocalMasterEnrollmentClient? get() = if(!retailCashierPreview && life.value==LocalMasterLifecycleMode.OPERATIONAL) composition?.endpoint else null
    public val administration: LocalMasterAdministrationClient? get() = if(!retailCashierPreview && life.value==LocalMasterLifecycleMode.OPERATIONAL) composition?.endpoint else null
    public val approvals: LocalMasterApprovalClient? get() = if(!retailCashierPreview && life.value==LocalMasterLifecycleMode.OPERATIONAL) composition?.endpoint else null
    public val physicalActions: LocalMasterPhysicalActions? get() = composition?.endpoint?.physicalActions?.takeIf {
        life.value==LocalMasterLifecycleMode.OPERATIONAL
    }

    /** No caller supplies a peer, path, key, clock, admission Boolean or installation receipt. */
    public suspend fun originalLocalClient(): AndroidOriginalLocalClient {
        currentCoroutineContext().ensureActive()
        // The install response may be delivered just before its job clears secrets/releases
        // this slot. Wait for that actual cleanup instead of misreporting a successful install.
        installationSlot.acquire()
        try {
            originalClient?.let { check(it.isCurrent()); return it }
            check(life.value == LocalMasterLifecycleMode.OPERATIONAL)
            val company = custody.readOriginalCompanyAuthority()
            val actualPeer = checkNotNull(peer)
            val endpoint = checkNotNull(composition?.endpoint)
            val receipt = checkNotNull(installedReceipt)
            val coordinates = originalMaterial.coordinates
            val installed = receipt.core.allocation.coordinates
            check(actualPeer.scope == coordinates.scope && actualPeer.deviceId == coordinates.deviceId &&
                company.organizationId == coordinates.scope.organizationId && company.companyId == coordinates.scope.companyId &&
                installed.scope == coordinates.scope && installed.deviceId == coordinates.deviceId &&
                installed.allocationId == coordinates.allocationId && installed.installationId == coordinates.installationId &&
                installed.assignmentId == coordinates.assignmentId && installed.storageInstanceId == coordinates.storageInstanceId &&
                installed.storageKeyId == coordinates.storageKeyId && installed.pepperKeyId == coordinates.pepperKeyId &&
                installed.targetSigningKeyId == coordinates.targetSigningKeyId && installed.firstActorId == coordinates.firstActorId)
            return synchronized(lifecycleGate) {
                check(life.value == LocalMasterLifecycleMode.OPERATIONAL && closing.get() == null && actualPeer.isCurrent())
                val commandKeys = handlers.mapTo(mutableSetOf()) { it.key }
                val readKeys = reads.mapTo(mutableSetOf()) { it.key }
                if (retailCashierPreview) {
                    commandKeys.retainAll(ROOTED_COMMIT_PHASE_COMMANDS)
                    readKeys.retainAll(RETAIL_CASHIER_PREVIEW_READS)
                }
                AndroidOriginalLocalClient(this, actualPeer, serviceIncarnationId,
                    custody.compositionProfile.mode, originalMaterial, receipt,
                    company.companyName, endpoint, endpoint, commandKeys, readKeys)
                    .also { originalClient = it }
            }
        } finally { installationSlot.release() }
    }

    internal fun ownsOriginalClient(value: AndroidOriginalLocalClient): Boolean = synchronized(lifecycleGate) {
        originalClient === value && life.value == LocalMasterLifecycleMode.OPERATIONAL && closing.get() == null &&
            roomOwner?.operational == true && peer === value.peer && composition?.endpoint === value.client && value.peer.isCurrent() &&
            value.client.health.value == LocalMasterEndpointHealth.ACTIVE
    }

    internal fun retainRpcHostResource(original: AndroidOriginalLocalClient,
        resource: LocalMasterRpcHostResource): AndroidOriginalRpcHostRegistration = synchronized(lifecycleGate) {
        check(!retailCashierPreview && ownsOriginalClient(original) && original.belongsToOwner(ownerToken)) { "Original Master is unavailable" }
        check(rpcHostRegistration == null) { "An original RPC Host resource is already retained" }
        AndroidOriginalRpcHostRegistration(this, original, resource).also { rpcHostRegistration = it }
    }

    internal fun ownsRpcHostRegistration(value: AndroidOriginalRpcHostRegistration): Boolean = synchronized(lifecycleGate) {
        rpcHostRegistration === value && value.service === this && ownsOriginalClient(value.original)
    }

    internal fun originalClientOwner(value: AndroidOriginalLocalClient, actual: Any): Boolean =
        ownerToken === actual && ownsOriginalClient(value)

    internal fun permitsFirstClientEnrollment(value: AndroidOriginalLocalClient): Boolean = synchronized(lifecycleGate) {
        if (!ownsOriginalClient(value)) return@synchronized false
        roomOwner?.permitsFirstClientEnrollment(value.receipt) == true
    }

    internal fun originalPhysicalGate(value: AndroidOriginalLocalClient): PhysicalRecordingExecutionGate? =
        synchronized(lifecycleGate) { physical.takeIf { ownsOriginalClient(value) } }

    internal fun originalPhysicalEndpoint(value: AndroidOriginalLocalClient,
        gate: PhysicalRecordingExecutionGate): LocalMasterEndpoint? = synchronized(lifecycleGate) {
        if (physical !== gate || !ownsOriginalClient(value)) null
        else composition?.endpoint?.takeIf { it === value.client && it.physicalActions != null }
    }

    internal suspend fun originalBusinessPublications(value: AndroidOriginalLocalClient): LocalCompanyBusinessPublications? {
        currentCoroutineContext().ensureActive()
        if (retailCashierPreview || !ownsOriginalClient(value)) return null
        val retained = custody.readOriginalBusinessPublications()
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(value)) return null
        return (retained as? LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>)?.value
    }

    internal fun serializeBusinessPublications(
        value: AndroidOriginalLocalClient,
        publications: LocalCompanyBusinessPublications,
    ): LocalCompanyBusinessPublications {
        val owner = synchronized(lifecycleGate) {
            if (!ownsOriginalClient(value)) null else roomOwner
        } ?: return publications
        return publications.serialized(OwnerPublicationSerializer(this, value, owner))
    }

    private class OwnerPublicationSerializer(
        private val service: AndroidSelfOwnedMasterService,
        private val value: AndroidOriginalLocalClient,
        private val owner: RoomRuntimeHistoryOwner,
    ) : CompanyBusinessPublicationSerializer {
        override suspend fun <T> serialize(block: suspend () -> T): T =
            owner.serialPublicationLoan {
                check(service.ownsOriginalClient(value) && owner === service.roomOwner)
                block()
            }

        override fun equals(other: Any?): Boolean =
            other is OwnerPublicationSerializer &&
                service === other.service &&
                value === other.value &&
                owner === other.owner

        override fun hashCode(): Int {
            var result = System.identityHashCode(service)
            result = 31 * result + System.identityHashCode(value)
            result = 31 * result + System.identityHashCode(owner)
            return result
        }
    }

    internal suspend fun verifySettledOriginalAncestry(
        original: AndroidOriginalLocalClient,
        query: NativeOriginalSettledAncestryQuery,
    ): NativeOriginalSettledAncestryVerification {
        currentCoroutineContext().ensureActive()
        val owner = synchronized(lifecycleGate) {
            if (!ownsOriginalClient(original)) null else roomOwner?.takeIf { it.operational }
        } ?: return NativeOriginalSettledAncestryVerification.Refused(
            NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE)
        val retailInterpreters = buildMap<NativeOriginalDomain, NativeOriginalImportInterpreter> {
            for (domain in listOf(NativeOriginalDomain.RETAIL_PAYMENT_V3, NativeOriginalDomain.RETAIL_REFUND_V3)) {
                imports.singleOrNull { it.domain == domain }?.let { put(domain, it) }
            }
        }
        val result = owner.verifySettledOriginalAncestry(
            query = query,
            retailInterpreters = retailInterpreters,
            ownerToken = original,
            isCurrentOwner = { ownsOriginalClient(original) },
            serviceIncarnationId = serviceIncarnationId,
        )
        currentCoroutineContext().ensureActive()
        val stillCurrentOwner = synchronized(lifecycleGate) {
            ownsOriginalClient(original) && roomOwner === owner && owner.operational
        }
        if (!stillCurrentOwner) {
            return NativeOriginalSettledAncestryVerification.Refused(
                NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE)
        }
        return result
    }

    internal fun ownsEmployeeEnrollment(value: AndroidLocalEmployeeEnrollmentConnection): Boolean = synchronized(lifecycleGate) {
        value.service === this && employeeConnections.any { it === value } && ownsOriginalClient(value.original) &&
            composition?.endpoint === value.original.client
    }
    internal fun ownsEmployeeClient(value: AndroidEmployeeClientCustody): Boolean = synchronized(lifecycleGate) {
        value.service === this && employeeClients.any { it === value } && ownsEmployeeEnrollment(value.enrollment) && value.native.isCurrent()
    }
    internal fun originalEmployeeEnrollment(original: AndroidOriginalLocalClient, requestId: DomainId): AndroidLocalEmployeeEnrollmentConnection? =
        synchronized(lifecycleGate) { employeeConnections.singleOrNull { it.original === original && it.originalRequestId == requestId && ownsEmployeeEnrollment(it) } }
    internal fun ownsEmployeeEnrollmentClient(value: AndroidOriginalEmployeeEnrollmentClient): Boolean = synchronized(lifecycleGate) {
        employeeEnrollmentClient === value && value.service === this && ownsOriginalClient(value.original) && employeeConnections.isNotEmpty()
    }
    internal fun originalEmployeeEnrollmentClient(original: AndroidOriginalLocalClient): AndroidOriginalEmployeeEnrollmentClient? = synchronized(lifecycleGate) {
        employeeEnrollmentClient?.takeIf { it.original === original && ownsEmployeeEnrollmentClient(it) }
    }

    private suspend fun acquireRpcTrustReadQueueBounded(timeoutMillis: Long = 3_000L): Boolean {
        if (rpcTrustReadQueue.tryAcquire()) return true
        var acquired = false
        try {
            val ok = withTimeoutOrNull(timeoutMillis) {
                rpcTrustReadQueue.acquire()
                acquired = true
                true
            }
            if (ok == true) return true
            if (acquired) {
                acquired = false
                rpcTrustReadQueue.release()
            }
            return false
        } catch (cancelled: CancellationException) {
            if (acquired) {
                acquired = false
                rpcTrustReadQueue.release()
            }
            throw cancelled
        }
    }

    private suspend fun acquireInstallationSlotBounded(timeoutMillis: Long = INTERACTIVE_SLOT_WAIT_MILLIS): Boolean {
        if (installationSlot.tryAcquire()) return true
        var acquired = false
        try {
            val ok = withTimeoutOrNull(timeoutMillis) {
                installationSlot.acquire()
                acquired = true
                true
            }
            if (ok == true) return true
            if (acquired) {
                acquired = false
                installationSlot.release()
            }
            return false
        } catch (cancelled: CancellationException) {
            if (acquired) {
                acquired = false
                installationSlot.release()
            }
            throw cancelled
        }
    }

    internal suspend fun prepareEmployeeEnrollment(original: AndroidOriginalLocalClient, requestId: DomainId,
        definition: LocalAccountProvisioning, credentialWasProvided: Boolean): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeePrepareWork(original, requestId, definition, credentialWasProvided))
    }
    internal suspend fun approveEmployeeEnrollment(original: AndroidOriginalLocalClient, action: LocalEmployeeEnrollmentAction,
        headLogin: String, headSecret: CharArray): LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original) || headLogin.length !in 1..128 || headSecret.size !in 4..1024) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        var owned: CharArray? = null
        var transferred = false
        try {
            owned = headSecret.copyOf()
            val task = EmployeeApproveWork(original, action, headLogin, checkNotNull(owned))
            transferred = true // Actual retained task owns its copy and every cleanup path.
            return launchEmployeeOwned(task)
        } finally { if (!transferred) { owned?.fill('\u0000'); installationSlot.release() } }
    }
    internal suspend fun recoverEmployeeEnrollmentApproval(original: AndroidOriginalLocalClient, originalActionId: DomainId):
        LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeeApprovalRecoveryWork(original, originalActionId))
    }
    internal suspend fun recoverEmployeeEnrollmentConnection(original: AndroidOriginalLocalClient, originalActionId: DomainId):
        LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeeConnectionRecoveryWork(original, originalActionId), awaitActualWork = true)
    }
    internal suspend fun reviewEmployeeEnrollment(original: AndroidOriginalLocalClient, originalActionId: DomainId):
        LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeeReviewWork(original, originalActionId))
    }
    internal suspend fun retainedEmployeeEnrollments(original: AndroidOriginalLocalClient):
        LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeeRetainedWork(original))
    }
    internal suspend fun currentAdmittedDeviceIds(original: AndroidOriginalLocalClient): Set<DomainId>? {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return null
        if (!acquireInstallationSlotBounded()) return null
        return launchEmployeeOwned(EmployeeAdmittedDevicesWork(original))
    }
    internal suspend fun isEmployeeLoginTaken(original: AndroidOriginalLocalClient, login: LocalLoginIdentifier): Boolean? {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return null
        if (!acquireInstallationSlotBounded()) return null
        return launchEmployeeOwned(EmployeeLoginCheckWork(original, login))
    }
    internal suspend fun prepareEmployeePolicy(original: AndroidOriginalLocalClient, requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeePolicyPrepareWork(original, requestId, nextPolicy))
    }
    internal suspend fun approveEmployeePolicy(original: AndroidOriginalLocalClient, action: LocalEmployeePolicyActivationAction,
        headLogin: String, headSecret: CharArray): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original) || headLogin.length !in 1..128 || headSecret.size !in 4..1024)
            return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        var owned: CharArray? = null
        var transferred = false
        try {
            owned = headSecret.copyOf()
            val task = EmployeePolicyApproveWork(original, action, headLogin, checkNotNull(owned))
            transferred = true
            return launchEmployeeOwned(task)
        } finally { if (!transferred) { owned?.fill('\u0000'); installationSlot.release() } }
    }
    internal suspend fun reviewEmployeePolicy(original: AndroidOriginalLocalClient, originalActionId: DomainId):
        LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeePolicyReviewWork(original, originalActionId))
    }
    internal suspend fun recoverEmployeePolicyApproval(original: AndroidOriginalLocalClient, originalActionId: DomainId,
        late: Boolean): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeePolicyRecoveryWork(original, originalActionId, late))
    }
    internal suspend fun retainedEmployeePolicies(original: AndroidOriginalLocalClient):
        LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeePolicyRetainedWork(original))
    }
    internal suspend fun activateEmployeePolicy(original: AndroidOriginalLocalClient,
        approval: LocalEmployeePolicyActivationAuthorityReceipt, nextPolicy: ActivatedLocalPolicy): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return LocalCredentialAdministrationResult.Unavailable
        if (!acquireInstallationSlotBounded()) return LocalCredentialAdministrationResult.Busy
        return launchEmployeeOwned(EmployeePolicyActivateWork(original, approval, nextPolicy))
    }
    internal suspend fun lookupEmployeePolicy(original: AndroidOriginalLocalClient,
        approval: LocalEmployeePolicyActivationAuthorityReceipt, nextPolicy: ActivatedLocalPolicy): LocalProvisioningStatus {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return LocalProvisioningStatus.Unavailable
        if (!acquireInstallationSlotBounded()) return LocalProvisioningStatus.Busy
        return launchEmployeeOwned(EmployeePolicyLookupWork(original, approval, nextPolicy))
    }

    // BEGIN isolated device-pairing service work V1. Existing worker is scheduling only.
    /** Internal original-owner DATA read for the forthcoming readmission producer.
     * Does not expose custody to UI/RPC or issue any native action/approval/permit. */
    internal suspend fun readDeviceAdmissionDataForReadmission(original: AndroidOriginalLocalClient):
        LocalCompanyAuthorityResult<NativeDeviceAdmissionReadV1> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DeviceAdmissionReadWork(original))
    }

    internal suspend fun prepareDeviceReadmissionData(original: AndroidOriginalLocalClient, requestId: DomainId,
        retiredDeviceId: DomainId, sdk: LocalDevicePairingSdkIdentityV2, mode: LocalDeviceReadmissionModeV1):
        LocalCompanyAuthorityResult<LocalDeviceReadmissionDefinitionV1> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original) || sdk.target.admission.scope != original.peer.scope) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DeviceReadmissionDataWork(original, requestId, retiredDeviceId, sdk, mode))
    }

    internal suspend fun qualifyDeviceReadmissionHistorySource(original: AndroidOriginalLocalClient):
        LocalCompanyAuthorityResult<OriginalNativeHistorySnapshot> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DeviceReadmissionHistorySourceWork(original))
    }

    internal suspend fun prepareDeviceReadmission(original: AndroidOriginalLocalClient,
        requested: LocalDeviceReadmissionDefinitionV1): LocalCompanyAuthorityResult<LocalDevicePairingAction> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original) || requested.request.scope != original.peer.scope) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DeviceReadmissionPrepareWork(original, requested))
    }

    internal suspend fun prepareDevicePairing(original: AndroidOriginalLocalClient, requestId: DomainId,
        target: LocalDevicePairingTargetDescriptor, sdkIdentity: LocalDevicePairingSdkIdentityV2? = null):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original) || target.admission.scope != original.peer.scope) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DevicePairingPrepareWork(original, requestId, target, sdkIdentity))
    }
    internal suspend fun proveDevicePairingTarget(original: AndroidOriginalLocalClient, action: LocalDevicePairingAction,
        possession: LocalDevicePairingPossession): LocalCompanyAuthorityResult<LocalDevicePairingAction> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original) || action.requested.request.scope != original.peer.scope) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DevicePairingProofWork(original, action, possession))
    }
    internal suspend fun approveDevicePairing(original: AndroidOriginalLocalClient, action: LocalDevicePairingAction,
        headLogin: String, headSecret: CharArray): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        try {
            currentCoroutineContext().ensureActive()
            if (!ownsOriginalClient(original) || action.requested.request.scope != original.peer.scope ||
                headLogin.length !in 1..128 || headSecret.size !in 4..1024) return devicePairingUnavailable()
            if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
            var owned: CharArray? = null; var transferred = false
            try {
                owned = headSecret.copyOf(); headSecret.fill('\u0000')
                val task = DevicePairingApproveWork(original, action, headLogin, checkNotNull(owned))
                transferred = true
                return launchEmployeeOwned(task)
            } finally { if (!transferred) { owned?.fill('\u0000'); installationSlot.release() } }
        } finally { headSecret.fill('\u0000') }
    }
    internal suspend fun reviewDevicePairing(original: AndroidOriginalLocalClient, id: DomainId):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DevicePairingReviewWork(original, id))
    }
    internal suspend fun recoverDevicePairingApproval(original: AndroidOriginalLocalClient, id: DomainId):
        LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DevicePairingRecoveryWork(original, id))
    }
    internal suspend fun retainedDevicePairings(original: AndroidOriginalLocalClient):
        LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DevicePairingRetainedWork(original))
    }
    internal suspend fun retireKnownUnsignedDevicePairing(original: AndroidOriginalLocalClient, id: DomainId):
        LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DevicePairingUnsignedRetirementWork(original, id, recovery = false))
    }
    internal suspend fun recoverUnsignedDevicePairingRetirement(original: AndroidOriginalLocalClient, id: DomainId):
        LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(DevicePairingUnsignedRetirementWork(original, id, recovery = true))
    }
    private fun <T> devicePairingUnavailable(busy: Boolean = false): LocalCompanyAuthorityResult<T> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
            if (busy) SelfOwnedInstallationFailureV1.BUSY else SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    private suspend fun sameDevicePairingBridge(original: AndroidOriginalLocalClient): RoomSelfOwnedDevicePairings {
        check(ownsOriginalClient(original) && original.belongsToOwner(ownerToken))
        val owner = checkNotNull(roomOwner)
        check(owner.operational && owner.originalScope == original.peer.scope)
        devicePairingBridge?.let {
            check(it.belongsTo(owner, custody) && ownsOriginalClient(original))
            return it
        }
        // Acquiring this exact original handle performs native IO. The service's
        // installation slot does not exclude business Room work, so acquisition must
        // join the same owner loan before entering the native worker. Later reads use
        // the retained handle but still reread the complete protected census/receipts
        // under RoomLocalMasterRpcTrust's own settled loan for every request.
        return owner.serialPublicationLoan {
            check(ownsOriginalClient(original) && owner === roomOwner)
            val native = LocalCompanyDevicePairings.acquireOriginal(custody)
            check(native is LocalCompanyAuthorityResult.Value && native.value.belongsTo(custody))
            check(ownsOriginalClient(original) && owner === roomOwner)
            RoomSelfOwnedDevicePairings(owner, custody, native.value, historyProducer, stockProjection)
                .also { devicePairingBridge = it }
        }
    }
    private abstract inner class DevicePairingWork<T>(final override val original: AndroidOriginalLocalClient):
        EmployeeWork<LocalCompanyAuthorityResult<T>> {
        override fun unavailable(): LocalCompanyAuthorityResult<T> = devicePairingUnavailable()
        override fun busy(): LocalCompanyAuthorityResult<T> = devicePairingUnavailable(busy = true)
    }
    internal suspend fun acquireRpcHostTrust(original: AndroidOriginalLocalClient): LocalCompanyAuthorityResult<LocalMasterRpcTrust> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(RpcHostTrustWork(original), awaitActualWork = true)
    }
    private inner class RpcHostTrustWork(original: AndroidOriginalLocalClient): DevicePairingWork<LocalMasterRpcTrust>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalMasterRpcTrust> {
            val native = sameDevicePairingBridge(original).native
            checkNotNull(composition).originalRpcTrust(native)
            check(ownsOriginalClient(original))
            return LocalCompanyAuthorityResult.Value(LocalMasterRpcTrust(RpcHostTrustController(original)))
        }
    }
    internal suspend fun recoverRpcMasterOriginal(original: AndroidOriginalLocalClient):
        LocalCompanyAuthorityResult<LocalMasterSdkOriginal> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(RpcMasterOriginalWork(original))
    }
    private inner class RpcMasterOriginalWork(original: AndroidOriginalLocalClient):
        DevicePairingWork<LocalMasterSdkOriginal>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalMasterSdkOriginal> {
            val sdkOriginal = checkNotNull(roomOwner).readOriginalMasterSdk()
            check(ownsOriginalClient(original))
            return LocalCompanyAuthorityResult.Value(sdkOriginal)
        }
    }

    internal suspend fun yieldRpcMasterOriginal(registration: AndroidOriginalRpcHostRegistration):
        LocalCompanyAuthorityResult<LocalMasterSdkOriginal> {
        currentCoroutineContext().ensureActive()
        if (!ownsRpcHostRegistration(registration)) return devicePairingUnavailable()
        if (!acquireInstallationSlotBounded()) return devicePairingUnavailable(busy = true)
        return launchEmployeeOwned(RpcMasterHostYieldWork(registration), awaitActualWork = true)
    }
    private inner class RpcMasterHostYieldWork(private val registration: AndroidOriginalRpcHostRegistration):
        DevicePairingWork<LocalMasterSdkOriginal>(registration.original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalMasterSdkOriginal> {
            check(ownsRpcHostRegistration(registration))
            val owner = checkNotNull(roomOwner)
            check(owner.operational && owner.originalCustody === custody && owner.originalScope == original.peer.scope)
            val sdkOriginal = owner.serialPublicationLoan { loan ->
                platform.nativeOwner.yieldExistingMasterSdkForHost(custody, loan.original)
            }
            check(ownsRpcHostRegistration(registration))
            // The actual original loan has returned. Construct from this exact Master's
            // sources, then push only to the service-retained resource; no public getter
            // publishes registration to the original client or retained Android handle.
            val peers = synchronized(lifecycleGate) { rpcPeerRegistration } ?: run {
                val native = sameDevicePairingBridge(original).native
                checkNotNull(composition).originalRpcTrust(native)
                val lifetime = RpcHostPeerRegistrationLifetime(registration)
                val trust = LocalMasterRpcTrust(RpcHostTrustController(original, registration))
                val created = checkNotNull(composition).originalRpcPeerRegistration(lifetime, trust)
                synchronized(lifecycleGate) {
                    check(ownsRpcHostRegistration(registration) && rpcPeerRegistration == null)
                    rpcPeerRegistration = created
                }
                created
            }
            check(ownsRpcHostRegistration(registration))
            // This synchronous private resource callback only retains the token. SDK work
            // and cleanup Job starts belong to later callbacks outside native/Room work.
            registration.resource.bindPeerRegistration(peers)
            check(ownsRpcHostRegistration(registration))
            return LocalCompanyAuthorityResult.Value(sdkOriginal)
        }
    }
    private inner class RpcHostPeerRegistrationLifetime(private val registration: AndroidOriginalRpcHostRegistration):
        LocalMasterRpcPeerRegistrationLifetime {
        override val cleanupScope: CoroutineScope get() = scope
        override fun isCurrent(): Boolean = scope.isActive && ownsRpcHostRegistration(registration)
    }
    private inner class RpcHostTrustController(private val original: AndroidOriginalLocalClient,
        private val hostRegistration: AndroidOriginalRpcHostRegistration? = null): LocalMasterRpcTrustController {
        private fun requireCurrent() {
            check(ownsOriginalClient(original) && (hostRegistration == null || ownsRpcHostRegistration(hostRegistration)))
        }
        override val hostClientInvalidations: Flow<Unit> get() = flow {
            requireCurrent()
            val owner = checkNotNull(roomOwner)
            check(owner.operational && owner.originalCustody === custody)
            owner.admissionInvalidations.collect {
                requireCurrent()
                check(roomOwner === owner && owner.operational)
                emit(Unit)
            }
        }
        override suspend fun readCurrent(exactAppId: AppId, expected: Set<PeerFingerprint>?): Set<PeerFingerprint> =
            readOwned { RpcHostTrustReadWork(original, exactAppId, expected, hostRegistration) }

        override suspend fun readPeerAssociation(exactAppId: AppId, peer: PeerIdentity): LocalMasterRpcPeerAssociation? =
            readOwned { RpcHostPeerAssociationReadWork(original, exactAppId, peer, hostRegistration) }
                .also { check(it == null || it.isCurrent()) }

        private suspend fun <T> readOwned(prepare: () -> DevicePairingWork<T>): T {
            currentCoroutineContext().ensureActive()
            requireCurrent()
            if (!acquireRpcTrustReadQueueBounded(3_000L)) protectedLocalUnavailable()
            try {
                // Bounded retry on transient native BUSY so concurrent device-admission writes
                // never throw protectedLocalUnavailable() into P2pKit reloadTrustFromStore() (#882).
                var busyAttempt = 0
                while (true) {
                    var slotOwned = false
                    var submitted = false
                    val result = try {
                        // Read-only wait precedes native admission, owns no native work, and cannot
                        // extend a running worker's watchdog. Admission/admin work uses this SAME
                        // service slot; transient contention is not evidence of a withdrawn peer.
                        val admitted = acquireInstallationSlotBounded(30_000L)
                        if (!admitted) protectedLocalUnavailable()
                        slotOwned = true
                        currentCoroutineContext().ensureActive()
                        requireCurrent()
                        synchronized(lifecycleGate) { installation.get() }?.join()
                        currentCoroutineContext().ensureActive()
                        requireCurrent()
                        val task = prepare()
                        submitted = true
                        // Accepted work and its slot survive SDK cancellation until real settlement.
                        launchEmployeeOwned(task, awaitActualWork = true)
                    } finally {
                        if (slotOwned && !submitted) installationSlot.release()
                    }
                    currentCoroutineContext().ensureActive()
                    requireCurrent()
                    when (result) {
                        is LocalCompanyAuthorityResult.Value -> return result.value
                        is LocalCompanyAuthorityResult.Unavailable -> {
                            if (result.nativeReason == SelfOwnedInstallationFailureV1.BUSY && busyAttempt < 10) {
                                busyAttempt++
                                kotlinx.coroutines.delay(25L)
                                continue
                            }
                            protectedLocalUnavailable()
                        }
                    }
                }
            } finally {
                rpcTrustReadQueue.release()
            }
        }
    }

    private inner class RpcHostTrustReadWork(original: AndroidOriginalLocalClient, val exactAppId: AppId,
        val expected: Set<PeerFingerprint>?, val hostRegistration: AndroidOriginalRpcHostRegistration? = null):
        DevicePairingWork<Set<PeerFingerprint>>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<Set<PeerFingerprint>> {
            check(hostRegistration == null || ownsRpcHostRegistration(hostRegistration))
            val native = sameDevicePairingBridge(original).native
            val pins = checkNotNull(composition).originalRpcTrust(native).readCurrent(exactAppId, expected)
            check(ownsOriginalClient(original) && (hostRegistration == null || ownsRpcHostRegistration(hostRegistration)))
            return LocalCompanyAuthorityResult.Value(pins)
        }
    }
    private inner class RpcHostPeerAssociationReadWork(original: AndroidOriginalLocalClient, val exactAppId: AppId,
        val peer: PeerIdentity, val hostRegistration: AndroidOriginalRpcHostRegistration? = null):
        DevicePairingWork<LocalMasterRpcPeerAssociation?>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalMasterRpcPeerAssociation?> {
            check(hostRegistration == null || ownsRpcHostRegistration(hostRegistration))
            val native = sameDevicePairingBridge(original).native
            val association = checkNotNull(composition).originalRpcTrust(native).readPeerAssociation(exactAppId, peer)
            check(ownsOriginalClient(original) && (hostRegistration == null || ownsRpcHostRegistration(hostRegistration)) &&
                (association == null || association.isCurrent()))
            return LocalCompanyAuthorityResult.Value(association)
        }
    }
    private inner class DeviceAdmissionReadWork(original: AndroidOriginalLocalClient):
        DevicePairingWork<NativeDeviceAdmissionReadV1>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<NativeDeviceAdmissionReadV1> =
            LocalCompanyAuthorityResult.Value(sameDevicePairingBridge(original).readAdmissionDataForReadmission()).also {
                check(ownsOriginalClient(original))
            }
    }
    private inner class DeviceReadmissionDataWork(original: AndroidOriginalLocalClient, val requestId: DomainId,
        val retiredDeviceId: DomainId, val sdk: LocalDevicePairingSdkIdentityV2, val mode: LocalDeviceReadmissionModeV1):
        DevicePairingWork<LocalDeviceReadmissionDefinitionV1>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalDeviceReadmissionDefinitionV1> =
            sameDevicePairingBridge(original).prepareReadmissionData(requestId, retiredDeviceId, sdk, mode).also {
                check(ownsOriginalClient(original))
            }
    }
    private inner class DeviceReadmissionHistorySourceWork(original: AndroidOriginalLocalClient):
        DevicePairingWork<OriginalNativeHistorySnapshot>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<OriginalNativeHistorySnapshot> =
            LocalCompanyAuthorityResult.Value(sameDevicePairingBridge(original)
                .qualifyReadmissionHistorySource(historyProducer, stockProjection)).also { check(ownsOriginalClient(original)) }
    }
    private inner class DeviceReadmissionPrepareWork(original: AndroidOriginalLocalClient,
        val requested: LocalDeviceReadmissionDefinitionV1): DevicePairingWork<LocalDevicePairingAction>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
            sameDevicePairingBridge(original).prepareReadmission(requested).also { check(ownsOriginalClient(original)) }
    }
    private inner class DevicePairingPrepareWork(original: AndroidOriginalLocalClient, val requestId: DomainId,
        val target: LocalDevicePairingTargetDescriptor, val sdkIdentity: LocalDevicePairingSdkIdentityV2?):
        DevicePairingWork<LocalDevicePairingAction>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
            sameDevicePairingBridge(original).prepare(requestId, target, sdkIdentity).also { check(ownsOriginalClient(original)) }
    }
    private inner class DevicePairingProofWork(original: AndroidOriginalLocalClient, val action: LocalDevicePairingAction,
        val possession: LocalDevicePairingPossession): DevicePairingWork<LocalDevicePairingAction>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
            sameDevicePairingBridge(original).proveTarget(action, possession).also { check(ownsOriginalClient(original)) }
    }
    private inner class DevicePairingApproveWork(original: AndroidOriginalLocalClient, val action: LocalDevicePairingAction,
        val headLogin: String, val headSecret: CharArray): DevicePairingWork<LocalDevicePairingApproval>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
            sameDevicePairingBridge(original).approve(action, headLogin, headSecret).also { check(ownsOriginalClient(original)) }
        override fun clearInput() { headSecret.fill('\u0000') }
    }
    private inner class DevicePairingReviewWork(original: AndroidOriginalLocalClient, val id: DomainId): DevicePairingWork<LocalDevicePairingAction>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalDevicePairingAction> {
            val bridge = sameDevicePairingBridge(original)
            return employeeCustodyWork(original) { bridge.native.review(id) }
        }
    }
    private inner class DevicePairingRecoveryWork(original: AndroidOriginalLocalClient, val id: DomainId): DevicePairingWork<LocalDevicePairingApproval>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
            val bridge = sameDevicePairingBridge(original)
            return employeeCustodyWork(original) { bridge.native.recoverApproval(id) }
        }
    }
    private inner class DevicePairingRetainedWork(original: AndroidOriginalLocalClient): DevicePairingWork<List<LocalDevicePairingReference>>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> {
            val bridge = sameDevicePairingBridge(original)
            return employeeCustodyWork(original) { bridge.native.retained() }
        }
    }
    private inner class DevicePairingUnsignedRetirementWork(original: AndroidOriginalLocalClient, val id: DomainId,
        val recovery: Boolean): DevicePairingWork<LocalDevicePairingUnsignedRetirement>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> {
            val bridge = sameDevicePairingBridge(original)
            return if (recovery) {
                employeeCustodyWork(original) { bridge.native.recoverUnsignedRetirement(id) }
            } else {
                bridge.retireKnownUnsigned(id).also { check(ownsOriginalClient(original)) }
            }
        }
    }
    // END isolated device-pairing service work V1.

    internal suspend fun admitOriginalDevice(original: AndroidOriginalLocalClient,
        approval: LocalDevicePairingApproval): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return LocalCredentialAdministrationResult.Unavailable
        val requested = approval.requested
        val readmission = requested.readmission
        // Shape selection only. The same original/native bridge still requires actual
        // consumed-source/withdrawal history, current census, possession and fresh head.
        val revisionEligible = when (readmission?.mode) {
            null, LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL -> requested.admission.revision == Revision(0)
            LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL -> requested.admission.revision == readmission.admission.revision &&
                requested.admission.revision.value >= 2L && requested.admission.revision.value % 2L == 0L
        }
        if (requested.request.scope != original.peer.scope || requested.sdkIdentity == null ||
            requested.request.action != LocalProvisioningAction.ADMIT_DEVICE ||
            requested.admission.scope != original.peer.scope || !requested.admission.admitted ||
            !revisionEligible || requested.admission.deviceId == original.peer.deviceId)
            return LocalCredentialAdministrationResult.Denied
        if (!acquireInstallationSlotBounded()) return LocalCredentialAdministrationResult.Busy
        return launchEmployeeOwned(DeviceAdmissionWork(original, approval))
    }
    internal suspend fun lookupOriginalDeviceAdmission(original: AndroidOriginalLocalClient,
        originalActionId: DomainId): LocalProvisioningStatus {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return LocalProvisioningStatus.Unavailable
        if (!acquireInstallationSlotBounded()) return LocalProvisioningStatus.Busy
        return launchEmployeeOwned(DeviceAdmissionLookupWork(original, originalActionId))
    }
    private suspend fun sameDeviceAdmissionBridge(original: AndroidOriginalLocalClient): RoomSelfOwnedDeviceAdmissions {
        // Reuse the actual original pairing producer and composition, never another
        // credential service, protected reader, native owner or generic authority.
        val pairings = sameDevicePairingBridge(original)
        check(ownsOriginalClient(original) && pairings.native.belongsTo(custody))
        return checkNotNull(composition).originalDeviceAdmissions(pairings)
    }
    private inner class DeviceAdmissionWork(override val original: AndroidOriginalLocalClient,
        val approval: LocalDevicePairingApproval): EmployeeWork<LocalCredentialAdministrationResult> {
        override fun unavailable(): LocalCredentialAdministrationResult = LocalCredentialAdministrationResult.Unavailable
        override fun busy(): LocalCredentialAdministrationResult = LocalCredentialAdministrationResult.Busy
        override suspend fun perform(): LocalCredentialAdministrationResult =
            sameDeviceAdmissionBridge(original).admit(approval).also {
                // Endpoint settlement/cleanup has completed. Later withdrawal may hide
                // delivery; it cannot erase a durable admission or authorize another one.
                check(ownsOriginalClient(original))
            }
    }
    private inner class DeviceAdmissionLookupWork(override val original: AndroidOriginalLocalClient,
        val originalActionId: DomainId): EmployeeWork<LocalProvisioningStatus> {
        override fun unavailable(): LocalProvisioningStatus = LocalProvisioningStatus.Unavailable
        override fun busy(): LocalProvisioningStatus = LocalProvisioningStatus.Busy
        override suspend fun perform(): LocalProvisioningStatus =
            sameDeviceAdmissionBridge(original).lookup(originalActionId).also { check(ownsOriginalClient(original)) }
    }

    internal suspend fun originalEmployeeDefinition(value: AndroidLocalEmployeeEnrollmentConnection, requestId: DomainId,
        login: LocalLoginIdentifier): LocalAccountProvisioning? {
        currentCoroutineContext().ensureActive()
        if (!ownsEmployeeEnrollment(value) || requestId != value.originalRequestId || login != value.requested.definition.login) {
            PosDiag.warn("master.service", "original_employee_def_null", fields = mapOf("stage" to "ownership_or_id", "requestId" to requestId.value))
            return null
        }
        if (!acquireInstallationSlotBounded()) {
            PosDiag.warn("master.service", "original_employee_def_null", fields = mapOf("stage" to "slot_timeout", "requestId" to requestId.value))
            return null
        }
        return launchEmployeeOwned(EmployeeDefinitionWork(value, requestId, login))
    }
    internal suspend fun provisionOriginalEmployee(value: AndroidLocalEmployeeEnrollmentConnection, requestId: DomainId,
        definition: LocalAccountProvisioning, password: CharArray?): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (!ownsEmployeeEnrollment(value) || requestId != value.originalRequestId || password != null && password.size !in 4..1024)
            return LocalCredentialAdministrationResult.Unavailable
        if (!value.permitsProvisioning) return LocalCredentialAdministrationResult.Denied
        if (!acquireInstallationSlotBounded()) return LocalCredentialAdministrationResult.Busy
        var owned: CharArray? = null
        var transferred = false
        try {
            owned = password?.copyOf()
            val task = EmployeeProvisionWork(value, requestId, definition, owned)
            transferred = true
            return launchEmployeeOwned(task)
        } finally { if (!transferred) { owned?.fill('\u0000'); installationSlot.release() } }
    }
    internal suspend fun lookupOriginalEmployee(value: AndroidLocalEmployeeEnrollmentConnection, requestId: DomainId,
        definition: LocalAccountProvisioning, credentialWasProvided: Boolean): LocalProvisioningStatus {
        currentCoroutineContext().ensureActive()
        if (!ownsEmployeeEnrollment(value) || requestId != value.originalRequestId) return LocalProvisioningStatus.Unavailable
        if (!acquireInstallationSlotBounded()) return LocalProvisioningStatus.Busy
        return launchEmployeeOwned(EmployeeLookupWork(value, requestId, definition, credentialWasProvided))
    }
    internal suspend fun originalConsumedPhysicalEmployees(original: AndroidOriginalLocalClient):
        LocalCompanyAuthorityResult<List<OriginalPhysicalEmployeeEnrollment>> {
        currentCoroutineContext().ensureActive()
        if (!ownsOriginalClient(original)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeePhysicalHistoryWork(original))
    }

    internal suspend fun acquireEmployeeClient(value: AndroidLocalEmployeeEnrollmentConnection): LocalCompanyAuthorityResult<AndroidEmployeeClientCustody> {
        currentCoroutineContext().ensureActive()
        if (!ownsEmployeeEnrollment(value)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeeCustodyWork(value), awaitActualWork = true)
    }
    internal suspend fun acquireEmployeeJournalAction(value: AndroidEmployeeClientCustody, action: NativeEmployeeClientJournalAction):
        LocalCompanyAuthorityResult<NativeEmployeeJournalAllocation> {
        currentCoroutineContext().ensureActive()
        if (!ownsEmployeeClient(value)) return employeeAuthorityUnavailable()
        if (!acquireInstallationSlotBounded()) return employeeAuthorityUnavailable(busy = true)
        return launchEmployeeOwned(EmployeeJournalActionWork(value, action), awaitActualWork = true)
    }

    /** Closed service-owned tasks share the ACTUAL installation slot/job joined by close.
     * Caller cancellation only abandons response.await; it cannot cancel accepted work,
     * release the slot/password, infer rollback, or authorize another dispatch. */
    private suspend fun <T> launchEmployeeOwned(task: EmployeeWork<T>, awaitActualWork: Boolean = false): T {
        var launched = false
        try {
            if (retailCashierPreview) return task.unavailable()
            // Join any predecessor job that already released installationSlot so a caller
            // never hits a spurious BUSY in the Job-completion gap.
            withContext(NonCancellable) {
                synchronized(lifecycleGate) { installation.get() }?.join()
            }
            val response = CompletableDeferred<T>()
            val slotReleased = CompletableDeferred<Unit>()
            val work = synchronized(lifecycleGate) {
                if (!ownsOriginalClient(task.original)) return task.unavailable()
                if (installation.get()?.isCompleted == false) return task.busy()
                scope.launch(start = CoroutineStart.LAZY) {
                    try { response.complete(task.perform()) }
                    catch (cancelled: CancellationException) {
                        response.complete(task.unavailable())
                        throw cancelled
                    }
                    catch (failure: Throwable) {
                        if (closing.get() != null && isNativeRetiredFailure(failure)) {
                            PosDiag.info("master.service", "employee_work_retired", fields = mapOf("task" to (task::class.simpleName ?: "work")))
                        } else {
                            reportMasterFailure(platform.diagnostics, "Original master native work refused", failure)
                            PosDiag.warn("master.service", "employee_work_failed", fields = mapOf("task" to (task::class.simpleName ?: "work")), error = failure)
                        }
                        response.complete(task.unavailable())
                    }
                    finally { task.clearInput() }
                }.also { job ->
                    // Release installationSlot ONLY after the Job has actually transitioned to
                    // isCompleted == true, and signal slotReleased AFTER release() returns so
                    // work.join() cannot outrun invokeOnCompletion on multicore schedulers.
                    job.invokeOnCompletion {
                        try { installationSlot.release() } finally { slotReleased.complete(Unit) }
                    }
                    installation.set(job)
                    launched = true
                }
            }
            work.start()
            val result = try { response.await() }
            finally {
                // A cancelled SDK callback must also await this exact retained Job's real
                // finally/slot release before unwinding into SDK cleanup or another callback.
                // This owns no lifecycle gate or native/Room loan and accepts no cleanup flag.
                if (awaitActualWork) withContext(NonCancellable) {
                    work.join()
                    slotReleased.await()
                }
            }
            if (awaitActualWork) {
                currentCoroutineContext().ensureActive()
            } else {
                // A caller may immediately submit the next phase with this result.
                // The result is usable only after this job has released the service slot.
                work.join()
                slotReleased.await()
            }
            return result
        } finally { if (!launched) { try { task.clearInput() } finally { installationSlot.release() } } }
    }
    private sealed interface EmployeeWork<T> {
        val original: AndroidOriginalLocalClient
        fun unavailable(): T
        fun busy(): T
        suspend fun perform(): T
        fun clearInput() {}
    }
    private abstract inner class EmployeeAuthorityWork<T>(final override val original: AndroidOriginalLocalClient):
        EmployeeWork<LocalCompanyAuthorityResult<T>> {
        override fun unavailable(): LocalCompanyAuthorityResult<T> = employeeAuthorityUnavailable()
        override fun busy(): LocalCompanyAuthorityResult<T> = employeeAuthorityUnavailable(busy = true)
    }
    /** Employee custody has the same native worker as the Room importer. Serialize
     * only the native call, leaving endpoint/Room calls outside this loan. */
    private suspend fun <T> employeeCustodyWork(original: AndroidOriginalLocalClient, work: suspend () -> T): T {
        val owner = checkNotNull(roomOwner)
        return owner.serialPublicationLoan {
            check(ownsOriginalClient(original) && owner === roomOwner)
            val result = work()
            check(ownsOriginalClient(original) && owner === roomOwner)
            result
        }
    }
    private suspend fun sameEmployeeBridge(original: AndroidOriginalLocalClient): RoomSelfOwnedEmployeeEnrollments {
        val native = employeeCustodyWork(original) { custody.readOriginalEmployeeEnrollments() }
        check(native is LocalCompanyAuthorityResult.Value)
        check(ownsOriginalClient(original))
        return checkNotNull(composition).originalEmployeeEnrollments(native.value)
    }
    private suspend fun sameEmployeePolicyBridge(original: AndroidOriginalLocalClient): RoomSelfOwnedEmployeePolicyActivations {
        val native = employeeCustodyWork(original) { custody.readOriginalEmployeePolicyActivations() }
        check(native is LocalCompanyAuthorityResult.Value)
        check(ownsOriginalClient(original))
        return checkNotNull(composition).originalEmployeePolicyActivations(native.value)
    }
    private inner class EmployeePolicyPrepareWork(original: AndroidOriginalLocalClient, val requestId: DomainId,
        val nextPolicy: ActivatedLocalPolicy): EmployeeAuthorityWork<LocalEmployeePolicyActivationAction>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
            sameEmployeePolicyBridge(original).prepare(requestId, nextPolicy).also { check(ownsOriginalClient(original)) }
    }
    private inner class EmployeePolicyApproveWork(original: AndroidOriginalLocalClient, val action: LocalEmployeePolicyActivationAction,
        val headLogin: String, val headSecret: CharArray): EmployeeAuthorityWork<LocalEmployeePolicyActivationAuthorityReceipt>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
            sameEmployeePolicyBridge(original).approve(action, headLogin, headSecret) { check(ownsOriginalClient(original)) }
        override fun clearInput() { headSecret.fill('\u0000') }
    }
    private inner class EmployeePolicyReviewWork(original: AndroidOriginalLocalClient, val id: DomainId):
        EmployeeAuthorityWork<LocalEmployeePolicyActivationAction>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> {
            val bridge = sameEmployeePolicyBridge(original)
            return employeeCustodyWork(original) { bridge.native.review(id) }
        }
    }
    private inner class EmployeePolicyRecoveryWork(original: AndroidOriginalLocalClient, val id: DomainId, val late: Boolean):
        EmployeeAuthorityWork<LocalEmployeePolicyActivationAuthorityReceipt>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
            sameEmployeePolicyBridge(original).recoverApproval(id, late) { check(ownsOriginalClient(original)) }
    }
    private inner class EmployeePolicyRetainedWork(original: AndroidOriginalLocalClient):
        EmployeeAuthorityWork<List<LocalEmployeePolicyActivationReference>>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> {
            val bridge = sameEmployeePolicyBridge(original)
            return employeeCustodyWork(original) { bridge.native.retained() }
        }
    }
    private inner class EmployeePolicyActivateWork(override val original: AndroidOriginalLocalClient,
        val approval: LocalEmployeePolicyActivationAuthorityReceipt, val nextPolicy: ActivatedLocalPolicy):
        EmployeeWork<LocalCredentialAdministrationResult> {
        override fun unavailable(): LocalCredentialAdministrationResult = LocalCredentialAdministrationResult.Unavailable
        override fun busy(): LocalCredentialAdministrationResult = LocalCredentialAdministrationResult.Busy
        override suspend fun perform(): LocalCredentialAdministrationResult =
            sameEmployeePolicyBridge(original).activate(approval, nextPolicy) { check(ownsOriginalClient(original)) }
    }
    private inner class EmployeePolicyLookupWork(override val original: AndroidOriginalLocalClient,
        val approval: LocalEmployeePolicyActivationAuthorityReceipt, val nextPolicy: ActivatedLocalPolicy): EmployeeWork<LocalProvisioningStatus> {
        override fun unavailable(): LocalProvisioningStatus = LocalProvisioningStatus.Unavailable
        override fun busy(): LocalProvisioningStatus = LocalProvisioningStatus.Busy
        override suspend fun perform(): LocalProvisioningStatus = sameEmployeePolicyBridge(original).lookup(approval, nextPolicy)
    }

    private fun publishEmployeeApproval(original: AndroidOriginalLocalClient, bridge: RoomSelfOwnedEmployeeEnrollments,
        approval: LocalEmployeeEnrollmentAuthorityReceipt, permitsProvisioning: Boolean = true):
        LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> = synchronized(lifecycleGate) {
        check(ownsOriginalClient(original) && approval.requested.request.scope == original.peer.scope &&
            original.peer.deviceId in approval.requested.definition.admittedDeviceIds && approval.requested.request.targetId != original.material.coordinates.firstActorId)
        employeeConnections.singleOrNull { it.originalActionId == approval.originalActionId }?.let {
            check(it.original === original && it.bridge === bridge && it.approval.authorityDigest == approval.authorityDigest && ownsEmployeeEnrollment(it))
            val retained = it.requested.copyWireBytes(); val recovered = approval.requested.copyWireBytes()
            try { check(retained.contentEquals(recovered)) } finally { retained.fill(0); recovered.fill(0) }
            // An existing genuinely approved warm handle retains its original authority;
            // recovering data never upgrades a lookup-only connection into dispatch.
            check(!permitsProvisioning || it.permitsProvisioning)
            return@synchronized LocalCompanyAuthorityResult.Value(it)
        }
        check(employeeConnections.size < LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS)
        val value = AndroidLocalEmployeeEnrollmentConnection(this, original, bridge, approval, permitsProvisioning)
        employeeConnections = employeeConnections + value
        if (employeeEnrollmentClient == null) employeeEnrollmentClient = AndroidOriginalEmployeeEnrollmentClient(this, original)
        LocalCompanyAuthorityResult.Value(value)
    }
    private inner class EmployeePrepareWork(original: AndroidOriginalLocalClient, val requestId: DomainId,
        val definition: LocalAccountProvisioning, val credentialWasProvided: Boolean): EmployeeAuthorityWork<LocalEmployeeEnrollmentAction>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
            sameEmployeeBridge(original).prepare(requestId, definition, credentialWasProvided)
    }
    private inner class EmployeeApproveWork(original: AndroidOriginalLocalClient, val action: LocalEmployeeEnrollmentAction,
        val headLogin: String, val headSecret: CharArray): EmployeeAuthorityWork<AndroidLocalEmployeeEnrollmentConnection>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> {
            val bridge = sameEmployeeBridge(original)
            return when (val approved = employeeCustodyWork(original) { bridge.native.approve(action, headLogin, headSecret) }) {
                is LocalCompanyAuthorityResult.Value -> {
                    check(approved.value.originalActionId == action.originalActionId && approved.value.requested.definitionDigest == action.requested.definitionDigest)
                    publishEmployeeApproval(original, bridge, approved.value)
                }
                is LocalCompanyAuthorityResult.Unavailable -> approved
            }
        }
        override fun clearInput() { headSecret.fill('\u0000') }
    }
    private inner class EmployeeApprovalRecoveryWork(original: AndroidOriginalLocalClient, val originalActionId: DomainId):
        EmployeeAuthorityWork<AndroidLocalEmployeeEnrollmentConnection>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> {
            val bridge = sameEmployeeBridge(original)
            return when (val retained = employeeCustodyWork(original) { bridge.native.recoverApproval(originalActionId) }) {
                is LocalCompanyAuthorityResult.Value -> publishEmployeeApproval(original, bridge, retained.value)
                is LocalCompanyAuthorityResult.Unavailable -> retained
            }
        }
    }
    private inner class EmployeeConnectionRecoveryWork(original: AndroidOriginalLocalClient, val originalActionId: DomainId):
        EmployeeAuthorityWork<AndroidLocalEmployeeEnrollmentConnection>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection> {
            val bridge = sameEmployeeBridge(original)
            return when (val retained = employeeCustodyWork(original) { bridge.native.recoverConnection(originalActionId) }) {
                is LocalCompanyAuthorityResult.Value -> {
                    check(retained.value.originalActionId == originalActionId)
                    publishEmployeeApproval(original, bridge, retained.value, permitsProvisioning = false)
                }
                is LocalCompanyAuthorityResult.Unavailable -> retained
            }
        }
    }
    private inner class EmployeeReviewWork(original: AndroidOriginalLocalClient, val originalActionId: DomainId):
        EmployeeAuthorityWork<LocalEmployeeEnrollmentAction>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> {
            val bridge = sameEmployeeBridge(original)
            return employeeCustodyWork(original) { bridge.native.review(originalActionId) }
        }
    }
    private inner class EmployeeRetainedWork(original: AndroidOriginalLocalClient):
        EmployeeAuthorityWork<List<LocalEmployeeEnrollmentReference>>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> {
            val bridge = sameEmployeeBridge(original)
            return employeeCustodyWork(original) { bridge.native.retained() }
        }
    }
    private inner class EmployeeAdmittedDevicesWork(override val original: AndroidOriginalLocalClient):
        EmployeeWork<Set<DomainId>?> {
        override fun unavailable(): Set<DomainId>? = null
        override fun busy(): Set<DomainId>? = null
        override suspend fun perform(): Set<DomainId>? =
            sameEmployeeBridge(original).currentAdmittedDeviceIds().takeIf { ownsOriginalClient(original) }
    }
    private inner class EmployeeLoginCheckWork(override val original: AndroidOriginalLocalClient,
        val login: LocalLoginIdentifier): EmployeeWork<Boolean?> {
        override fun unavailable(): Boolean? = null
        override fun busy(): Boolean? = null
        override suspend fun perform(): Boolean? =
            sameEmployeeBridge(original).isLoginTaken(login).takeIf { ownsOriginalClient(original) }
    }
    private inner class EmployeeDefinitionWork(val value: AndroidLocalEmployeeEnrollmentConnection, val requestId: DomainId,
        val login: LocalLoginIdentifier): EmployeeWork<LocalAccountProvisioning?> {
        override val original: AndroidOriginalLocalClient get() = value.original
        override fun unavailable(): LocalAccountProvisioning? = null
        override fun busy(): LocalAccountProvisioning? = null
        override suspend fun perform(): LocalAccountProvisioning? {
            check(ownsEmployeeEnrollment(value))
            val retained = employeeCustodyWork(original) {
                check(ownsEmployeeEnrollment(value))
                value.bridge.native.originalDefinition(requestId, login)
            } ?: run {
                PosDiag.warn("master.service", "original_employee_def_null", fields = mapOf("stage" to "native_ledger_null", "requestId" to requestId.value))
                return null
            }
            val actual = retained.copyWireBytes(); val approved = value.requested.copyWireBytes()
            try { check(actual.contentEquals(approved)) } finally { actual.fill(0); approved.fill(0) }
            return retained.definition.takeIf { ownsEmployeeEnrollment(value) }
        }
    }
    private inner class EmployeeProvisionWork(val value: AndroidLocalEmployeeEnrollmentConnection, val requestId: DomainId,
        val definition: LocalAccountProvisioning, val password: CharArray?): EmployeeWork<LocalCredentialAdministrationResult> {
        override val original: AndroidOriginalLocalClient get() = value.original
        override fun unavailable(): LocalCredentialAdministrationResult = LocalCredentialAdministrationResult.Unavailable
        override fun busy(): LocalCredentialAdministrationResult = LocalCredentialAdministrationResult.Busy
        override suspend fun perform(): LocalCredentialAdministrationResult {
            check(ownsEmployeeEnrollment(value) && value.permitsProvisioning)
            if (!value.bridge.matchesRetained(value.requested, requestId, definition, password != null)) {
                PosDiag.warn("master.service", "employee_provision_matches_retained_failed", fields = mapOf("requestId" to requestId.value))
                return LocalCredentialAdministrationResult.Denied
            }
            // Irreversible native original dispatch is forced/read back BEFORE endpoint password/hash effects.
            val dispatch = employeeCustodyWork(original) {
                check(ownsEmployeeEnrollment(value))
                value.bridge.native.beginAccountProvisioning(value.requested.request)
            }
            val endpoint = checkNotNull(composition?.endpoint)
            val result = endpoint.provisionOriginalEmployee(value.bridge, dispatch, definition, password)
            if (result !is LocalCredentialAdministrationResult.Applied) {
                // The exact accepted endpoint work has REALLY finished and cleaned its native
                // Room wait. Native still independently requires no bound frame/unchanged cut.
                // A false/unknown result is retained for original-ID lookup, never redispatched.
                employeeCustodyWork(original) {
                    check(ownsEmployeeEnrollment(value))
                    value.bridge.native.finishKnownNoEffect(dispatch)
                }
            }
            return result
        }
        override fun clearInput() { password?.fill('\u0000') }
    }
    private inner class EmployeeLookupWork(val value: AndroidLocalEmployeeEnrollmentConnection, val requestId: DomainId,
        val definition: LocalAccountProvisioning, val credentialWasProvided: Boolean): EmployeeWork<LocalProvisioningStatus> {
        override val original: AndroidOriginalLocalClient get() = value.original
        override fun unavailable(): LocalProvisioningStatus = LocalProvisioningStatus.Unavailable
        override fun busy(): LocalProvisioningStatus = LocalProvisioningStatus.Busy
        override suspend fun perform(): LocalProvisioningStatus {
            check(ownsEmployeeEnrollment(value))
            if (!value.bridge.matchesRetained(value.requested, requestId, definition, credentialWasProvided)) return LocalProvisioningStatus.Denied
            return checkNotNull(composition?.endpoint).lookupOriginalEmployee(value.bridge, requestId, definition, credentialWasProvided)
        }
    }
    private inner class EmployeePhysicalHistoryWork(original: AndroidOriginalLocalClient):
        EmployeeAuthorityWork<List<OriginalPhysicalEmployeeEnrollment>>(original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<List<OriginalPhysicalEmployeeEnrollment>> {
            val bridge = sameEmployeeBridge(original)
            val references = when (val retained = employeeCustodyWork(original) { bridge.native.retained() }) {
                is LocalCompanyAuthorityResult.Value -> retained.value
                is LocalCompanyAuthorityResult.Unavailable -> return retained
            }
            val consumed = references.filter { it.phase == LocalEmployeeEnrollmentPhase.CONSUMED }
            check(consumed.size <= LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS &&
                consumed.map { it.actorId }.distinct().size == consumed.size &&
                consumed.map { it.originalActionId }.distinct().size == consumed.size)
            val witnesses = consumed.map { reference ->
                // Selection by retained original ID is DATA. ONLY this native acquisition joins
                // actual consumed dispatch/final observation or the cold full admitted sources.
                val native = employeeCustodyWork(original) { bridge.native.acquireConsumedEmployee(reference.originalRequestId) }
                check(native.originalActionId == reference.originalActionId && native.actorId == reference.actorId)
                originalPhysicalEmployeeEnrollment(original, native)
            }
            check(ownsOriginalClient(original) && witnesses.all { it.belongsTo(original) })
            return LocalCompanyAuthorityResult.Value(witnesses)
        }
    }

    private inner class EmployeeCustodyWork(val value: AndroidLocalEmployeeEnrollmentConnection): EmployeeAuthorityWork<AndroidEmployeeClientCustody>(value.original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<AndroidEmployeeClientCustody> {
            check(ownsEmployeeEnrollment(value))
            val native = employeeCustodyWork(original) {
                check(ownsEmployeeEnrollment(value))
                value.bridge.native.acquireConsumedEmployee(value.originalRequestId)
            }
            check(native.request == value.requested.request && native.originalActionId == value.originalActionId && native.actorId == value.actorId &&
                native.deviceId == original.peer.deviceId && native.scope == original.peer.scope &&
                native.installationId == original.material.coordinates.installationId && native.enrollmentDefinitionDigest == value.requested.definitionDigest)
            return synchronized(lifecycleGate) {
                check(ownsEmployeeEnrollment(value) && native.isCurrent())
                employeeClients.singleOrNull { it.enrollment === value }?.let { check(it.native === native); return@synchronized LocalCompanyAuthorityResult.Value(it) }
                check(employeeClients.size < LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS)
                val client = AndroidEmployeeClientCustody(this@AndroidSelfOwnedMasterService, value, native)
                employeeClients = employeeClients + client
                LocalCompanyAuthorityResult.Value(client)
            }
        }
    }
    private inner class EmployeeJournalActionWork(val value: AndroidEmployeeClientCustody, val action: NativeEmployeeClientJournalAction):
        EmployeeAuthorityWork<NativeEmployeeJournalAllocation>(value.enrollment.original) {
        override suspend fun perform(): LocalCompanyAuthorityResult<NativeEmployeeJournalAllocation> {
            val allocation = employeeCustodyWork(original) {
                check(ownsEmployeeClient(value))
                value.native.acquireJournalAction(action)
            }
            check(ownsEmployeeClient(value) && allocation.isCurrent())
            return LocalCompanyAuthorityResult.Value(allocation)
        }
    }
    private fun employeeAuthorityUnavailable(busy: Boolean = false): LocalCompanyAuthorityResult.Unavailable =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
            if (busy) SelfOwnedInstallationFailureV1.BUSY else SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)

    private suspend fun start() {
        val selection = when {
            retailCashierPreview -> AndroidRuntimeHistoryStartup.selectSettledCheckpointRetailCashierPreview(
                platform, custody, historyProducer, stockProjection)
            settledCheckpointOperational -> AndroidRuntimeHistoryStartup.selectSettledCheckpointOperational(
                platform, custody, historyProducer, stockProjection)
            else -> AndroidRuntimeHistoryStartup.select(platform, custody, historyProducer, stockProjection)
        }
        when (selection) {
            is AndroidRuntimeHistoryStartup.Selection.Allocation -> life.value=LocalMasterLifecycleMode.ALLOCATION_ONLY
            is AndroidRuntimeHistoryStartup.Selection.Held -> {
                val snapshot = if (!installationOnly && !retailCashierPreview) selection.heldFinitePurchaseApprovalSource else null
                heldSourceSnapshot = snapshot
                heldSourceEvaluator = snapshot?.let(::RuntimeHistoryHeldSourceEvaluator)
                life.value=LocalMasterLifecycleMode.UNRESOLVED
            }
            is AndroidRuntimeHistoryStartup.Selection.AcknowledgementPending -> {
                reopenedAcknowledgement=selection.original
                life.value=LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING
            }
            is AndroidRuntimeHistoryStartup.Selection.Opened -> {
                val composed=compose(selection.owner)
                check(selection.owner.retailCashierPreview == retailCashierPreview)
                installedReceipt=checkNotNull(selection.owner.originalRecord.record.receipt)
                // A completely verified installation can be inspected while the desired
                // master role is STOP. Receipt display never grants RUN or business ingress.
                if(installationOnly) life.value=LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD
                else if(selection.owner.operational) {
                    activate(composed); life.value=LocalMasterLifecycleMode.OPERATIONAL
                } else life.value=LocalMasterLifecycleMode.POLICY_HELD
            }
        }
    }
    private suspend fun compose(owner: RoomRuntimeHistoryOwner): RoomSelfOwnedMasterComposition {
        check(composition==null && roomOwner==null)
        // Capture actual Room ownership BEFORE any suspending peer/security construction.
        // Failure here still drains/closes this owner rather than dropping a live Room pool.
        roomOwner=owner
        val actualPeer=custody.originalLocalPeer(); peer=actualPeer
        return RoomSelfOwnedMasterComposition(owner,custody.runtimeSecurity,actualPeer).also { composition=it }
    }
    private fun activate(composed: RoomSelfOwnedMasterComposition) {
        check(!installationOnly)
        composed.openOperational(handlers,reads,object : SerialRegistrationMasterClock {
            override fun now(): UtcInstant = UtcInstant(Clock.System.now())
            // The actual owner provides boot/elapsed observations for session lifetimes.
            // Serial time source qualification and supported precision are still unbound;
            // keep this audit clock without promoting it to qualified serial time.
            override fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? = null
        },
            LocalMasterRetirement { retire(emergency = true) },watchdog,Dispatchers.Default,physical,imports,stockProjection,historyProducer,
            retailReturnIssueHistory, nativeDeadlineArchive, retailReturnEntitlementWitness, retailReturnEntitlementReplay)
    }

    /**
     * Bounded read-only current-authority response on a held Master classified solely as
     * [LocalMasterHeldSourceClassification.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE].
     * Opens no Room writer and performs zero SQLite/native writes.
     */
    public suspend fun readHeldUnavailableSource(
        login: LocalLoginIdentifier,
        password: CharArray,
        request: ReadRequest,
    ): ReadReply = withHeldSourceAuthority(
        denied = ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED),
        authenticate = { evaluator, actualPeer, observation ->
            evaluator.authenticatePassword(actualPeer, login, password, custody.runtimeSecurity.passwords, observation.moment)
        },
        action = { evaluator, actor ->
            evaluator.evaluateHeldRead(actor, request, reads, UtcInstant(Clock.System.now()))
        },
    )

    public suspend fun readHeldUnavailableSource(
        credentials: LocalGatewayCredentials,
        request: ReadRequest,
    ): ReadReply = withHeldSourceAuthority(
        denied = ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED),
        authenticate = { evaluator, actualPeer, observation ->
            evaluator.authenticateCredentials(actualPeer, credentials, observation.issuerContextId, observation.moment)
        },
        action = { evaluator, actor ->
            evaluator.evaluateHeldRead(actor, request, reads, UtcInstant(Clock.System.now()))
        },
    )

    /**
     * Bounded read-only current-authority deferral on a held Master classified solely as
     * [LocalMasterHeldSourceClassification.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE].
     * Enforces current authorization (including full-claim monetary limits) and defers as
     * [DeferredReason.CURRENT_SOURCE_UNAVAILABLE] with zero SQLite/native writes.
     */
    public suspend fun deferHeldUnavailableSourceMutation(
        login: LocalLoginIdentifier,
        password: CharArray,
        request: MutationRequest,
    ): MutationReply = withHeldSourceAuthority(
        denied = MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED),
        authenticate = { evaluator, actualPeer, observation ->
            evaluator.authenticatePassword(actualPeer, login, password, custody.runtimeSecurity.passwords, observation.moment)
        },
        action = { evaluator, actor ->
            evaluator.evaluateHeldDeferredMutation(actor, request, handlers)
        },
    )

    public suspend fun deferHeldUnavailableSourceMutation(
        credentials: LocalGatewayCredentials,
        request: MutationRequest,
    ): MutationReply = withHeldSourceAuthority(
        denied = MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED),
        authenticate = { evaluator, actualPeer, observation ->
            evaluator.authenticateCredentials(actualPeer, credentials, observation.issuerContextId, observation.moment)
        },
        action = { evaluator, actor ->
            evaluator.evaluateHeldDeferredMutation(actor, request, handlers)
        },
    )

    private suspend fun <T> withHeldSourceAuthority(
        denied: T,
        authenticate: suspend (RuntimeHistoryHeldSourceEvaluator, LocalAuthenticatedPeer, LocalAuthenticationObservation) -> RuntimeHistoryHeldSourceEvaluator.AuthenticatedActor?,
        action: suspend (RuntimeHistoryHeldSourceEvaluator, RuntimeHistoryHeldSourceEvaluator.AuthenticatedActor) -> T,
    ): T {
        currentCoroutineContext().ensureActive()
        if (installationOnly || retailCashierPreview || closing.get() != null ||
            life.value != LocalMasterLifecycleMode.UNRESOLVED || heldSourceSnapshot == null
        ) return denied
        if (!installationSlot.tryAcquire()) return denied
        try {
            val snapshot = heldSourceSnapshot ?: return denied
            val evaluator = heldSourceEvaluator ?: return denied
            if (closing.get() != null || life.value != LocalMasterLifecycleMode.UNRESOLVED ||
                roomOwner != null || composition != null
            ) return denied
            val liveOriginal = custody.snapshotOriginal()
            if (liveOriginal.recordDigest != snapshot.originalRecordDigest ||
                liveOriginal.record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN ||
                liveOriginal.record.issuerAcknowledgement == null ||
                !sameCoordinates(originalMaterial.coordinates, liveOriginal.record.allocation.coordinates)
            ) return denied
            val actualPeer = custody.originalLocalPeer()
            if (!actualPeer.isCurrent()) return denied
            val observation = custody.runtimeSecurity.environment.observe() ?: return denied
            val actor = authenticate(evaluator, actualPeer, observation) ?: return denied
            currentCoroutineContext().ensureActive()
            if (closing.get() != null || !actualPeer.isCurrent()) return denied
            return action(evaluator, actor)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return denied
        } finally {
            installationSlot.release()
        }
    }

    /**
     * Narrow current-authority lifecycle ingress. It authenticates through the SAME already
     * constructed protected store/peer/environment as this original composition, then commits
     * STOP/RESUME in that store's serialized revocation transaction. Authentication is a fresh
     * password sign-in with an explicit same-device move, so an already active session cannot
     * silently reuse cached grants; the prior local session is revoked and retained in history.
     * RESUME is admitted only on
     * the installation-only held owner before any operational endpoint exists; STOP only on the
     * live operational owner. No handler, client, RPC bind or business intake is opened here.
     */
    public suspend fun authenticateAndApplyLifecycle(login: LocalLoginIdentifier, password: CharArray,
        request: LocalMasterLifecycleRequest): LocalMasterLifecycleResult =
        authenticateLifecycle(login, password, request, heldStopRecovery = false)

    /** Explicit original STOP recovery on the endpoint-free, installation-only owner. */
    public suspend fun authenticateAndRecoverLifecycleStop(login: LocalLoginIdentifier, password: CharArray,
        request: LocalMasterLifecycleRequest): LocalMasterLifecycleResult {
        if (request.action != LocalMasterLifecycleAction.STOP)
            return LocalMasterLifecycleResult.Denied(LocalMasterLifecycleDenial.WRONG_STATE)
        return authenticateLifecycle(login, password, request, heldStopRecovery = true)
    }

    private suspend fun authenticateLifecycle(login: LocalLoginIdentifier, password: CharArray,
        request: LocalMasterLifecycleRequest, heldStopRecovery: Boolean): LocalMasterLifecycleResult {
        val diagnostics = OriginalLifecycleDiagnostics()
        val started = platform.diagnostics.elapsedRealtimeMillis()
        return try { authenticateLifecycleObserved(login, password, request, heldStopRecovery, diagnostics) }
        finally {
            try { platform.diagnostics.info("Lifecycle phase: action=${request.action.name}; phase=${diagnostics.phase.name}; durationMillis=${platform.diagnostics.elapsedRealtimeMillis() - started}") }
            catch (_: Throwable) { /* Fixed diagnostic only; preserve the original outcome. */ }
        }
    }

    private suspend fun authenticateLifecycleObserved(login: LocalLoginIdentifier, password: CharArray,
        request: LocalMasterLifecycleRequest, heldStopRecovery: Boolean,
        diagnostics: OriginalLifecycleDiagnostics): LocalMasterLifecycleResult {
        currentCoroutineContext().ensureActive()
        if (retailCashierPreview) return LocalMasterLifecycleResult.Denied(LocalMasterLifecycleDenial.WRONG_STATE)
        if (password.size !in 4..1024) return LocalMasterLifecycleResult.Denied(LocalMasterLifecycleDenial.AUTHENTICATION_REFUSED)
        val held = request.action == LocalMasterLifecycleAction.RESUME || heldStopRecovery
        val required = if (held) LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD
            else LocalMasterLifecycleMode.OPERATIONAL
        if (held != installationOnly)
            return LocalMasterLifecycleResult.Denied(LocalMasterLifecycleDenial.WRONG_STATE)
        if (life.value != required || closing.get() != null) return LocalMasterLifecycleResult.Denied(LocalMasterLifecycleDenial.WRONG_STATE)
        val composed = composition ?: return LocalMasterLifecycleResult.Unavailable
        val actualPeer = peer ?: return LocalMasterLifecycleResult.Unavailable
        if (!actualPeer.isCurrent()) return LocalMasterLifecycleResult.Unavailable
        if (!installationSlot.tryAcquire()) return LocalMasterLifecycleResult.Busy
        try {
            diagnostics.mark(OriginalLifecyclePhase.NATIVE_SLOT_ENTERED)
            // Recheck the same native peer/state after admitted work starts; a UI/thread race
            // cannot carry a stale pre-wait observation into the protected transaction.
            if (life.value != required || closing.get() != null || !actualPeer.isCurrent())
                return LocalMasterLifecycleResult.Denied(LocalMasterLifecycleDenial.WRONG_STATE)
            val owner = roomOwner ?: return LocalMasterLifecycleResult.Unavailable
            if (!sameCoordinates(originalMaterial.coordinates, owner.originalRecord.record.allocation.coordinates))
                return LocalMasterLifecycleResult.Unavailable
            // The operational Room owner is shared with the native-intake worker. Authenticate
            // and apply STOP as one typed item on that same worker, so no security loan races
            // an active owned Room invocation. Endpoint-free held recovery stays distinct.
            val result = if (!held) {
                diagnostics.mark(OriginalLifecyclePhase.ENDPOINT_SELECTION)
                val endpoint = composed.endpoint ?: return LocalMasterLifecycleResult.Unavailable
                endpoint.authenticateAndStopOriginal(actualPeer, login, password, request, diagnostics)
            } else authenticateOriginalLifecycle(composed.authentication, composed.lifecycle,
                actualPeer, login, password, request, diagnostics)
            currentCoroutineContext().ensureActive()
            return if (!actualPeer.isCurrent()) LocalMasterLifecycleResult.Unavailable else result
        } finally {
            installationSlot.release()
        }
    }

    /**
     * Consistent full-state copy of the OPERATIONAL Master database into [destinationPath] (an
     * absolute, not-yet-existing file in the Master's own owner-only capture directory). Runs in
     * the installation slot, serialized with every writer loan under native exclusion; returns
     * DATA only (no authority). Null when the Master is not operational, closing or busy.
     */
    public suspend fun captureFullStateSnapshot(destinationPath: String): LocalMasterStateCapture? {
        currentCoroutineContext().ensureActive()
        if (retailCashierPreview || life.value != LocalMasterLifecycleMode.OPERATIONAL || closing.get() != null) return null
        if (!installationSlot.tryAcquire()) return null
        try {
            if (life.value != LocalMasterLifecycleMode.OPERATIONAL || closing.get() != null) return null
            val owner = roomOwner ?: return null
            val coordinates = originalMaterial.coordinates
            if (!owner.operational || !sameCoordinates(coordinates, owner.originalRecord.record.allocation.coordinates)) return null
            val capture = owner.captureBackupSnapshot(destinationPath)
            return LocalMasterStateCapture(coordinates.scope, coordinates.installationId, capture.schemaVersion,
                capture.roomIdentityHash, capture.historyGeneration, capture.historyRecordDigest)
        } finally {
            installationSlot.release()
        }
    }

    /**
     * Non-blocking idle read of 90-day operational compaction eligibility (#730 / Decision #6).
     * Returns null when the Master is not operational, closing, or currently busy.
     */
    public suspend fun inspectCompactionStatus(
        now: com.ukkera.pos.types.UtcInstant,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): LocalMasterCompactionStatusV1? {
        currentCoroutineContext().ensureActive()
        if (retailCashierPreview || life.value != LocalMasterLifecycleMode.OPERATIONAL || closing.get() != null) return null
        if (!installationSlot.tryAcquire()) return null
        return try {
            if (life.value != LocalMasterLifecycleMode.OPERATIONAL || closing.get() != null) return null
            val owner = roomOwner ?: return null
            val coordinates = originalMaterial.coordinates
            if (!owner.operational || !sameCoordinates(coordinates, owner.originalRecord.record.allocation.coordinates)) return null
            owner.inspectCompactionStatus(now, alreadyArchivedThroughSequence, policy)
        } finally {
            installationSlot.release()
        }
    }

    /**
     * Non-blocking idle backup-gated compaction execution (#730 / Decision #6).
     */
    public suspend fun executeBackupGatedCompaction(
        now: com.ukkera.pos.types.UtcInstant,
        backupCoverage: LocalVerifiedBackupCoverageV1?,
        verifier: com.ukkera.pos.recovery.RecoveryEvidenceVerifier,
        archiveSegmentSink: LocalCompactedArchiveSinkV1?,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): LocalMasterCompactionOutcomeV1 {
        currentCoroutineContext().ensureActive()
        if (retailCashierPreview || life.value != LocalMasterLifecycleMode.OPERATIONAL || closing.get() != null) {
            return LocalMasterCompactionOutcomeV1.Unavailable
        }
        if (!installationSlot.tryAcquire()) return LocalMasterCompactionOutcomeV1.Busy
        return try {
            if (life.value != LocalMasterLifecycleMode.OPERATIONAL || closing.get() != null) {
                return LocalMasterCompactionOutcomeV1.Unavailable
            }
            val owner = roomOwner ?: return LocalMasterCompactionOutcomeV1.Unavailable
            val coordinates = originalMaterial.coordinates
            if (!owner.operational || !sameCoordinates(coordinates, owner.originalRecord.record.allocation.coordinates)) {
                return LocalMasterCompactionOutcomeV1.Unavailable
            }
            owner.executeBackupGatedCompaction(
                now = now,
                backupCoverage = backupCoverage,
                verifier = verifier,
                archiveSegmentSink = archiveSegmentSink,
                alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
                policy = policy,
            )
        } finally {
            installationSlot.release()
        }
    }

    /** Fresh native binding DATA from the actual Master-owned custody, not its inert context. */
    public suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult {
        currentCoroutineContext().ensureActive()
        if (!installationSlot.tryAcquire())
            return SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.BUSY)
        return try {
            if (closing.get() != null || life.value != LocalMasterLifecycleMode.OPERATIONAL)
                return SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            val result = custody.readOwnedOriginalNativeBinding()
            currentCoroutineContext().ensureActive()
            if (closing.get() != null || life.value != LocalMasterLifecycleMode.OPERATIONAL)
                SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            else result
        } finally { installationSlot.release() }
    }

    /** Desktop V2 counterpart of [readOwnedOriginalNativeBinding]; an Android V1 owner refuses without reading. */
    public suspend fun readOwnedOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 {
        currentCoroutineContext().ensureActive()
        if (!installationSlot.tryAcquire())
            return SelfOwnedNativeReadResultV2.Unresolved(SelfOwnedInstallationFailureV1.BUSY)
        return try {
            if (closing.get() != null || life.value != LocalMasterLifecycleMode.OPERATIONAL)
                return SelfOwnedNativeReadResultV2.Unresolved(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            val result = custody.readOwnedOriginalNativeBindingV2()
            currentCoroutineContext().ensureActive()
            if (closing.get() != null || life.value != LocalMasterLifecycleMode.OPERATIONAL)
                SelfOwnedNativeReadResultV2.Unresolved(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            else result
        } finally { installationSlot.release() }
    }

    /** Original-only setup inspection. Missing history never becomes a new installation. */
    public suspend fun readOriginalSetup(): LocalOriginalInstallationSetup {
        currentCoroutineContext().ensureActive()
        // A successful install/ACK response can precede its final secret cleanup.
        // Wait cancellably for the actual slot release, then recheck native state.
        installationSlot.acquire()
        try {
            check(closing.get()==null && life.value in setOf(LocalMasterLifecycleMode.ALLOCATION_ONLY,
                LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING,LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD,
                LocalMasterLifecycleMode.OPERATIONAL,LocalMasterLifecycleMode.POLICY_HELD))
            val original=custody.snapshotOriginal()
            val company=custody.readOriginalCompanyAuthority()
            val c=original.record.allocation.coordinates
            check(company.organizationId==c.scope.organizationId && company.companyId==c.scope.companyId)
            val receipt = if (life.value==LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING) {
                val record=original.record
                check(record.pending==null && record.parent!=null && record.firstChild!=null &&
                    record.attempt?.phase==NativeHistoryAttemptPhaseV2.COMPLETED)
                checkNotNull(record.receipt)
            } else installedReceipt
            check(closing.get()==null)
            return LocalOriginalInstallationSetup(company,original.record.definition,receipt)
        } finally { installationSlot.release() }
    }

    /**
     * Read-only observation of the custody-bound original ACK. Pending and failed runtime
     * admission do not hide a native receipt. This neither continues ACK nor admits history,
     * opens Room, creates an owner or publishes an endpoint.
     */
    public suspend fun readOriginalAcknowledgement(): LocalOriginalAcknowledgementRead {
        currentCoroutineContext().ensureActive()
        if (closing.get()!=null) return LocalOriginalAcknowledgementRead.Unresolved
        if (!installationSlot.tryAcquire()) return LocalOriginalAcknowledgementRead.Busy
        return try { observeOriginalAcknowledgement() } finally { installationSlot.release() }
    }

    /** Wait only for the retained owner's current work to release its slot, then observe ACK
     * data. Cancelling this caller neither cancels native work nor submits an ACK. There is no
     * timeout-to-failure inference, replacement attempt, owner acquisition or SQL replay. */
    public suspend fun awaitOriginalAcknowledgement(): LocalOriginalAcknowledgementRead {
        currentCoroutineContext().ensureActive()
        if (closing.get()!=null) return LocalOriginalAcknowledgementRead.Unresolved
        installationSlot.acquire()
        return try { observeOriginalAcknowledgement() } finally { installationSlot.release() }
    }

    /** The installation slot is held by the caller throughout the native observation. */
    private suspend fun observeOriginalAcknowledgement(): LocalOriginalAcknowledgementRead {
        try {
            if (closing.get()!=null) return LocalOriginalAcknowledgementRead.Unresolved
            installedReceipt?.let { receipt ->
                return LocalOriginalAcknowledgementRead.Observed(
                    LocalOriginalAcknowledgementStatus.CONFIRMED,receipt)
            }
            val record=custody.snapshotOriginal().record
            val receipt=record.receipt ?: return LocalOriginalAcknowledgementRead.Unresolved
            if (record.parent==null || record.firstChild==null ||
                record.attempt?.phase!=NativeHistoryAttemptPhaseV2.COMPLETED || closing.get()!=null)
                return LocalOriginalAcknowledgementRead.Unresolved
            val status=if (record.issuerAcknowledgement!=null) LocalOriginalAcknowledgementStatus.CONFIRMED
                else if (record.pending==null) LocalOriginalAcknowledgementStatus.PENDING
                else return LocalOriginalAcknowledgementRead.Unresolved
            currentCoroutineContext().ensureActive()
            return LocalOriginalAcknowledgementRead.Observed(status,receipt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return LocalOriginalAcknowledgementRead.Unresolved
        }
    }

    /**
     * Builds the COMPLETE data review from the actual original allocation and founding human.
     * No password is accepted, no native attempt is issued, and no policy or account is inserted.
     * An already retained definition cannot be replaced. Durable original intent/approval and
     * protected-seed preflight still precede SQL in installOriginal.
     */
    public suspend fun prepareOriginalDefinition(firstAccount: LocalAccountProvisioning,
        authorityEpoch: Revision): LocalBranchInstallationSnapshotV2 {
        currentCoroutineContext().ensureActive()
        check(installationSlot.tryAcquire()) { "Original installation work is busy" }
        try {
            check(life.value==LocalMasterLifecycleMode.ALLOCATION_ONLY)
            val original=custody.snapshotOriginal()
            val record=original.record
            check(record.definition==null && record.nativeDatabase==null && record.parent==null &&
                record.pending==null && record.attempt==null && record.retiredAttempts.isEmpty())
            val c=record.allocation.coordinates
            val human=custody.readOriginalInstallationHumanReference()
            val admission=LocalDeviceAdmission(c.scope,c.deviceId,Revision(0),true,
                c.targetSigningKeyId.value,originalMaterial.targetSigningFingerprint,emptySet())
            val snapshot=LocalBranchInstallationCodecV2.snapshotDefinition(LocalBranchInstallationDefinitionV2(
                record.allocation,DomainId.random(),authorityEpoch,human,firstAccount,admission))
            LocalBranchInstallationCodecV2.preflight(snapshot).clear()
            check(life.value==LocalMasterLifecycleMode.ALLOCATION_ONLY)
            return snapshot
        } finally { installationSlot.release() }
    }

    /**
     * Additive definition preparation for an independently enrolled additional-branch Master
     * (serial > 1) whose company head enrollment reference comes from the company authority.
     */
    public suspend fun prepareAdditionalBranchDefinition(
        human: LocalInstallationHumanReferenceV2,
        firstAccount: LocalAccountProvisioning,
        authorityEpoch: Revision,
    ): LocalBranchInstallationSnapshotV2 {
        currentCoroutineContext().ensureActive()
        check(installationSlot.tryAcquire()) { "Original installation work is busy" }
        try {
            check(life.value == LocalMasterLifecycleMode.ALLOCATION_ONLY)
            val original = custody.snapshotOriginal()
            val record = original.record
            check(record.definition == null && record.nativeDatabase == null && record.parent == null &&
                record.pending == null && record.attempt == null && record.retiredAttempts.isEmpty())
            val c = record.allocation.coordinates
            val admission = LocalDeviceAdmission(
                c.scope, c.deviceId, Revision(0), true,
                c.targetSigningKeyId.value, originalMaterial.targetSigningFingerprint, emptySet(),
            )
            val snapshot = LocalBranchInstallationCodecV2.snapshotDefinition(
                LocalBranchInstallationDefinitionV2(record.allocation, DomainId.random(), authorityEpoch, human, firstAccount, admission),
            )
            LocalBranchInstallationCodecV2.preflight(snapshot).clear()
            check(life.value == LocalMasterLifecycleMode.ALLOCATION_ONLY)
            return snapshot
        } finally { installationSlot.release() }
    }

    /**
     * Additive installation for an independently enrolled additional-branch Master (serial > 1):
     * obtains genuine INSTALLATION head approval and ROOT acknowledgement from the company
     * authority while keeping all target signing, storage and Room database custody on this Master.
     */
    public suspend fun installAdditionalBranch(
        definition: LocalBranchInstallationDefinitionV2,
        authorizer: AdditionalBranchInstallationAuthorizerV2,
        headLogin: String,
        headSecret: CharArray,
        firstEmployeePassword: CharArray,
    ): LocalMasterInstallationOutcome {
        currentCoroutineContext().ensureActive()
        if (headLogin.length !in 1..128 || headSecret.size !in 4..1024 || firstEmployeePassword.size !in 4..1024 ||
            life.value != LocalMasterLifecycleMode.ALLOCATION_ONLY
        ) return LocalMasterInstallationOutcome.Unresolved
        if (!installationSlot.tryAcquire()) return LocalMasterInstallationOutcome.Busy
        var head: CharArray? = null; var password: CharArray? = null; var launched = false
        try {
            val snapshot = LocalBranchInstallationCodecV2.snapshotDefinition(definition)
            head = headSecret.copyOf(); password = firstEmployeePassword.copyOf()
            val ownedHead = checkNotNull(head); val ownedPassword = checkNotNull(password)
            val response = CompletableDeferred<LocalMasterInstallationOutcome>()
            val work = synchronized(lifecycleGate) {
                if (closing.get() != null || life.value != LocalMasterLifecycleMode.ALLOCATION_ONLY)
                    return LocalMasterInstallationOutcome.Unresolved
                check(installation.get() == null)
                scope.launch(start = CoroutineStart.LAZY) {
                    var prepared: RoomSelfOwnedInstallationVerifier? = null
                    try {
                        val approved = RoomSelfOwnedInstallationVerifier.prepareAdditionalBranch(
                            custody, snapshot.definition, authorizer, headLogin, ownedHead, ownedPassword,
                        )
                        prepared = approved
                        val owner = AndroidRuntimeHistoryStartup.openFirst(platform, custody)
                        val composed = compose(owner)
                        val receipt = composed.initializer.settle(approved)
                        check(composed.owner.hasUnacknowledgedOriginalInstallation &&
                            composed.owner.originalRecord.record.receipt?.digest == receipt.digest)
                        val acknowledgedReceipt = composed.owner.resumeAdditionalBranchInstallationAcknowledgement(authorizer)
                        response.complete(completeInstallation(composed, acknowledgedReceipt))
                    } catch (cancelled: CancellationException) {
                        val outcome = withContext(NonCancellable) { originalInstallationFailure() }
                        response.complete(outcome)
                        throw cancelled
                    } catch (failure: Throwable) {
                        reportMasterFailure(platform.diagnostics, "Additional-branch installation refused", failure)
                        response.complete(originalInstallationFailure())
                    } finally {
                        ownedHead.fill('\u0000'); ownedPassword.fill('\u0000'); prepared?.clear(); installationSlot.release()
                    }
                }.also {
                    installation.set(it)
                    life.value = LocalMasterLifecycleMode.INSTALLING
                    launched = true
                }
            }
            work.start()
            return response.await()
        } finally {
            if (!launched) { head?.fill('\u0000'); password?.fill('\u0000'); installationSlot.release() }
        }
    }

    public suspend fun originalTargetPublicKeyHex(): String = custody.originalTargetPublicKeyHex()

    public suspend fun originalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 =
        custody.originalCompanyRootIdentity()

    /** Signs a canonical inter-branch transfer commit message with this Master's native P-256 target key. */
    public suspend fun signInterBranchTransferCommit(message: ByteArray): String {
        check(life.value == LocalMasterLifecycleMode.OPERATIONAL && closing.get() == null)
        val sig = custody.signInterBranchTransferCommit(message)
        return try { sig.toHexString() } finally { sig.fill(0) }
    }

    /** One bounded clean installation work item. Input secrets are copied only after admission.
     * Cancellation abandons this wait, not the retained native attempt/actual SQL outcome. */
    public suspend fun installOriginal(definition: LocalBranchInstallationDefinitionV2,headLogin: String,
        headSecret: CharArray,firstEmployeePassword: CharArray): LocalMasterInstallationOutcome =
        submitOriginalInstallation(definition,headLogin,headSecret,firstEmployeePassword,acknowledge=true)

    /** Explicit two-stage installation: settle the genuine original SQL/native transaction,
     * retain its completion on this owner and stop before issuer acknowledgement. No business
     * endpoint is activated. Read the pending result or continue it through
     * [resumeOriginalAcknowledgement]; never resubmit the installation under another identity.
     * Caller cancellation abandons delivery only, as with [installOriginal]. */
    public suspend fun settleOriginal(definition: LocalBranchInstallationDefinitionV2,headLogin: String,
        headSecret: CharArray,firstEmployeePassword: CharArray): LocalMasterInstallationOutcome =
        submitOriginalInstallation(definition,headLogin,headSecret,firstEmployeePassword,acknowledge=false)

    private suspend fun submitOriginalInstallation(definition: LocalBranchInstallationDefinitionV2,headLogin: String,
        headSecret: CharArray,firstEmployeePassword: CharArray,acknowledge: Boolean): LocalMasterInstallationOutcome {
        currentCoroutineContext().ensureActive()
        if(headLogin.length !in 1..128 || headSecret.size !in 4..1024 || firstEmployeePassword.size !in 4..1024 ||
            life.value!=LocalMasterLifecycleMode.ALLOCATION_ONLY) return LocalMasterInstallationOutcome.Unresolved
        if(!installationSlot.tryAcquire()) return LocalMasterInstallationOutcome.Busy
        var head: CharArray?=null; var password: CharArray?=null; var launched=false
        try {
            val snapshot=LocalBranchInstallationCodecV2.snapshotDefinition(definition)
            head=headSecret.copyOf(); password=firstEmployeePassword.copyOf()
            val ownedHead=checkNotNull(head); val ownedPassword=checkNotNull(password)
            val response=CompletableDeferred<LocalMasterInstallationOutcome>()
            val work=synchronized(lifecycleGate) {
                if(closing.get()!=null || life.value!=LocalMasterLifecycleMode.ALLOCATION_ONLY)
                    return LocalMasterInstallationOutcome.Unresolved
                check(installation.get()==null)
                // Publish the admitted job under the same gate as close. A concurrent close
                // cannot observe INSTALLING with no job, close custody, then let work start.
                scope.launch(start=CoroutineStart.LAZY) {
                    var prepared: RoomSelfOwnedInstallationVerifier?=null
                    try {
                        val approved=RoomSelfOwnedInstallationVerifier.prepare(custody,snapshot.definition,headLogin,ownedHead,ownedPassword)
                        prepared=approved
                        val owner=AndroidRuntimeHistoryStartup.openFirst(platform,custody)
                        val composed=compose(owner)
                        if (acknowledge) {
                            val receipt=composed.initializer.initialize(approved)
                            response.complete(completeInstallation(composed,receipt))
                        } else {
                            val receipt=composed.initializer.settle(approved)
                            check(composed.owner.hasUnacknowledgedOriginalInstallation &&
                                composed.owner.originalRecord.record.receipt?.digest==receipt.digest)
                            val pending=life.compareAndSet(LocalMasterLifecycleMode.INSTALLING,
                                LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING)
                            response.complete(if (pending && closing.get()==null)
                                LocalMasterInstallationOutcome.AcknowledgementPending
                                else LocalMasterInstallationOutcome.Unresolved)
                        }
                    } catch (cancelled: CancellationException) {
                        val outcome = withContext(NonCancellable) { originalInstallationFailure() }
                        response.complete(outcome)
                        throw cancelled
                    } catch(failure: Throwable) {
                        reportMasterFailure(platform.diagnostics, "Original installation refused", failure)
                        response.complete(originalInstallationFailure())
                    } finally {
                        ownedHead.fill('\u0000'); ownedPassword.fill('\u0000'); prepared?.clear(); installationSlot.release()
                    }
                }.also {
                    installation.set(it)
                    life.value=LocalMasterLifecycleMode.INSTALLING
                    launched=true
                }
            }
            work.start()
            return response.await()
        } finally { if(!launched) { head?.fill('\u0000'); password?.fill('\u0000'); installationSlot.release() } }
    }

    /** Explicit result completion only: same-writer settlement, or already native-settled C1
     * selected by complete closed-scan startup. No password, new identity or SQL replay.
     * Abandoning the caller does not cancel the native ACK job or release its custody. */
    public suspend fun resumeOriginalAcknowledgement(): LocalMasterInstallationOutcome {
        currentCoroutineContext().ensureActive()
        if(life.value==LocalMasterLifecycleMode.INSTALLING) return LocalMasterInstallationOutcome.Busy
        if(life.value!=LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING)
            return readCompletedOriginalAcknowledgement()
        if(!installationSlot.tryAcquire()) return LocalMasterInstallationOutcome.Busy
        var launched=false
        try {
            val response=CompletableDeferred<LocalMasterInstallationOutcome>()
            val work=synchronized(lifecycleGate) {
                if(closing.get()!=null || life.value!=LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING)
                    return LocalMasterInstallationOutcome.Unresolved
                // The previous attempt's cleanup/job tail is retained until it really ends.
                if(installation.get()?.isCompleted==false) return LocalMasterInstallationOutcome.Busy
                check(composition!=null || reopenedAcknowledgement!=null)
                scope.launch(start=CoroutineStart.LAZY) {
                    try {
                        val existing=composition
                        if(existing!=null) {
                            val receipt=existing.owner.resumeInstallationAcknowledgement()
                            response.complete(completeInstallation(existing,receipt))
                        } else response.complete(finishReopenedAcknowledgement())
                    } catch (cancelled: CancellationException) {
                        val outcome = withContext(NonCancellable) { originalInstallationFailure() }
                        response.complete(outcome)
                        throw cancelled
                    } catch(failure: Throwable) {
                        reportMasterFailure(platform.diagnostics, "Original installation acknowledgement refused", failure)
                        PosDiag.warn("master.service", "ack_resume_failed", error = failure)
                        response.complete(originalInstallationFailure())
                    } finally { installationSlot.release() }
                }.also {
                    installation.set(it)
                    life.value=LocalMasterLifecycleMode.INSTALLING
                    launched=true
                }
            }
            work.start()
            return response.await()
        } finally { if(!launched) installationSlot.release() }
    }

    /** Repeated completion observes the saved native original; it never issues another ACK. */
    private suspend fun readCompletedOriginalAcknowledgement(): LocalMasterInstallationOutcome {
        val completedModes=setOf(LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD,
            LocalMasterLifecycleMode.OPERATIONAL,LocalMasterLifecycleMode.POLICY_HELD,
            LocalMasterLifecycleMode.UNRESOLVED)
        if(life.value !in completedModes || closing.get()!=null)
            return LocalMasterInstallationOutcome.Unresolved
        if(!installationSlot.tryAcquire()) return LocalMasterInstallationOutcome.Busy
        try {
            if(life.value !in completedModes || closing.get()!=null)
                return LocalMasterInstallationOutcome.Unresolved
            // Runtime admission may have denied further DATA reads after the ACK succeeded.
            // Return that retained immutable completion, without claiming current admission.
            if(life.value==LocalMasterLifecycleMode.UNRESOLVED) installedReceipt?.let { receipt ->
                if(closing.get()==null) return LocalMasterInstallationOutcome.Installed(receipt)
            }
            val receipt=observeConfirmedOriginalReceipt() ?: return LocalMasterInstallationOutcome.Unresolved
            if(life.value !in completedModes || closing.get()!=null)
                return LocalMasterInstallationOutcome.Unresolved
            currentCoroutineContext().ensureActive()
            return LocalMasterInstallationOutcome.Installed(receipt)
        } catch(cancelled: CancellationException) {
            throw cancelled
        } catch(_: Exception) {
            return LocalMasterInstallationOutcome.Unresolved
        } finally { installationSlot.release() }
    }

    private suspend fun finishReopenedAcknowledgement(): LocalMasterInstallationOutcome {
        val recovered=checkNotNull(reopenedAcknowledgement)
        check(composition==null && roomOwner==null)
        custody.acknowledgeOriginalInstallation() // Native's retained original capability only.
        // This native call returned only after the exact original issuer ACK was retained.
        // Capture its immutable receipt BEFORE history/Room admission can deny native DATA.
        installedReceipt=checkNotNull(recovered.record.receipt)
        // Retain the original anchor until admission has completed. A post-ACK admission
        // failure must still be able to observe the confirmed native result on this owner.
        // ACK changes the native digest. Never open Room using the PRE-ACK scan/admission.
        // Re-traverse the original database, close/reobserve, and only then open one pool.
        val selected=AndroidRuntimeHistoryStartup.select(platform,custody,historyProducer,stockProjection)
        check(selected is AndroidRuntimeHistoryStartup.Selection.Opened)
        val composed=compose(selected.owner)
        val receipt=checkNotNull(selected.owner.originalRecord.record.receipt)
        check(receipt.digest==recovered.record.receipt?.digest && receipt.genesis==recovered.record.receipt?.genesis)
        installedReceipt=receipt
        reopenedAcknowledgement=null
        return completeInstallation(composed,receipt)
    }

    private fun completeInstallation(composed: RoomSelfOwnedMasterComposition,
        receipt: LocalBranchInstallationReceiptV2): LocalMasterInstallationOutcome {
        installedReceipt=receipt
        // Actual installation completion is separate from business-service publication.
        if(life.value==LocalMasterLifecycleMode.INSTALLING) {
            if(installationOnly) life.compareAndSet(LocalMasterLifecycleMode.INSTALLING,
                LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD)
            else if(composed.owner.operational) {
                activate(composed)
                if(!life.compareAndSet(LocalMasterLifecycleMode.INSTALLING,LocalMasterLifecycleMode.OPERATIONAL)) composed.deny()
            } else life.compareAndSet(LocalMasterLifecycleMode.INSTALLING,LocalMasterLifecycleMode.POLICY_HELD)
        }
        return if(life.value in setOf(LocalMasterLifecycleMode.OPERATIONAL,
            LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD,LocalMasterLifecycleMode.POLICY_HELD))
            LocalMasterInstallationOutcome.Installed(receipt) else LocalMasterInstallationOutcome.Unresolved
    }

    /** Called while the installation slot is held. Native ACK fact is independent of admission. */
    private suspend fun observeConfirmedOriginalReceipt(): LocalBranchInstallationReceiptV2? {
        val expected=installedReceipt ?: reopenedAcknowledgement?.record?.receipt ?:
            composition?.owner?.originalRecord?.record?.receipt ?: return null
        val record=custody.snapshotOriginal().record
        val receipt=record.receipt ?: return null
        if(record.pending!=null || record.issuerAcknowledgement==null || record.parent==null ||
            record.firstChild==null || record.attempt?.phase!=NativeHistoryAttemptPhaseV2.COMPLETED ||
            receipt.digest!=expected.digest || receipt.genesis!=expected.genesis) return null
        return receipt
    }

    private suspend fun originalInstallationFailure(): LocalMasterInstallationOutcome {
        val confirmed = installedReceipt ?: try {
            observeConfirmedOriginalReceipt()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if(confirmed!=null) {
            installedReceipt=confirmed
            // A partial activation is never available as business ingress. Keep runtime held;
            // only the native saved result is returned, with no admission/reopen/ACK retry.
            try { composition?.deny() } catch (_: Exception) { /* Mode still denies publication. */ }
            life.compareAndSet(LocalMasterLifecycleMode.INSTALLING,LocalMasterLifecycleMode.UNRESOLVED)
            return if(life.value==LocalMasterLifecycleMode.UNRESOLVED && closing.get()==null)
                LocalMasterInstallationOutcome.Installed(confirmed) else LocalMasterInstallationOutcome.Unresolved
        }
        val next=if(composition?.owner?.hasUnacknowledgedOriginalInstallation==true || reopenedAcknowledgement!=null)
            LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING else LocalMasterLifecycleMode.UNRESOLVED
        life.compareAndSet(LocalMasterLifecycleMode.INSTALLING,next)
        return if(life.value==LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING)
            LocalMasterInstallationOutcome.AcknowledgementPending else LocalMasterInstallationOutcome.Unresolved
    }
    private fun sameCoordinates(a: SelfOwnedAllocationCoordinatesV1, b: SelfOwnedAllocationCoordinatesV1): Boolean =
        a.allocationId == b.allocationId && a.scope == b.scope && a.installationId == b.installationId &&
            a.assignmentId == b.assignmentId && a.deviceId == b.deviceId && a.storageInstanceId == b.storageInstanceId &&
            a.storageKeyId == b.storageKeyId && a.pepperKeyId == b.pepperKeyId &&
            a.targetSigningKeyId == b.targetSigningKeyId && a.firstActorId == b.firstActorId
    /** Host retirement only; not UI locking, SQL fate, native close or lease release. */
    public fun denyNewWork() { retire(emergency = false) }
    private fun retire(emergency: Boolean) {
        val hadComposition = synchronized(lifecycleGate) {
            if (life.value == LocalMasterLifecycleMode.CLOSED) return
            (physical as? PhysicalRecordingOwnedExecutionGate)?.denyNewWork()
            val active = composition
            if (emergency) {
                active?.deny()
            } else {
                active?.stopAcceptingIngress()
            }
            if (closing.get() == null) life.value = LocalMasterLifecycleMode.UNRESOLVED
            active != null
        }
        // On emergency LocalMasterRetirement (or when no Room composition exists yet), deny native
        // data use immediately. On planned host retirement (denyNewWork) with an active composition,
        // stopAcceptingIngress() synchronously fences all new LAN/local admissions while letting any
        // already-executing read-only worker finish cleanly before quiesceAndClose() calls
        // composition.close() -> owner.denyBusiness() + owner.close() (#872).
        if (emergency || !hadComposition) {
            custody.denyDataUse() // Native retains exclusion/actual pending roots, never a new owner.
        }
    }
    /** True only after actual retained Host/worker drain, Room close and original P2 close. */
    public suspend fun quiesceAndClose(): Boolean {
        // Exactly one physical close is issued for this owner. Every later caller joins the
        // same cached completion and observes its result; it is not a retry and must never
        // issue another native close or replace a failed/unconfirmed outcome.
        val (completion,startClose)=synchronized(lifecycleGate) {
            val existing=closing.get()
            if(existing!=null) existing to false
            else CompletableDeferred<Boolean>().also {
                closing.set(it); life.value=LocalMasterLifecycleMode.CLOSING
            } to true
        }
        if(!startClose) return completion.await()
        (physical as? PhysicalRecordingOwnedExecutionGate)?.denyNewWork()
        heldSourceSnapshot = null
        heldSourceEvaluator = null
        // Stop accepting new RPC/endpoint ingress first so already-admitted read/write loans
        // drain cleanly before denying business/custody during planned retirement.
        composition?.stopAcceptingIngress()
        scope.launch {
            try {
                // CLOSING and registration reservation share the same gate. A registered
                // wrapper remains owned even if its common constructor has not returned.
                // Close outside the service/native/Room slots: SDK trust callbacks use them.
                synchronized(lifecycleGate) { rpcHostRegistration }?.resource?.closeOwned()
                composition?.awaitRpcPeerCleanup()
                installation.get()?.join()
                // Original inspection/definition preparation share this slot too. Their
                // callers may abandon waiting; actual native reads must finish before close.
                installationSlot.acquire()
                try {
                    val actual=composition
                    // Native evidence is a master-service resource. A client disconnect/logout
                    // never reaches this close. Drain real endpoint/native-intake workers before
                    // closing it, and retain the original Room/P2 owner if native custody is held.
                    actual?.endpoint?.awaitQuiescence()
                    val physicalClose=(physical as? PhysicalRecordingOwnedExecutionGate)?.closeOwnedGate()
                    check(physicalClose==null || physicalClose==PhysicalRecordingNativeRelease.RELEASED) {
                        "Original physical evidence ownership is held"
                    }
                    if(actual!=null) actual.close() else roomOwner?.close() ?: custody.close()
                } finally { installationSlot.release() }
                life.value=LocalMasterLifecycleMode.CLOSED; completion.complete(true)
            } catch(failure: Throwable) {
                reportMasterFailure(platform.diagnostics, "Original master close unconfirmed", failure)
                life.value=LocalMasterLifecycleMode.UNRESOLVED; custody.denyDataUse(); completion.complete(false)
            } finally { watchdog.close(); scope.cancel() }
        }
        return completion.await()
    }

    public companion object {
        private const val INTERACTIVE_SLOT_WAIT_MILLIS: Long = 5_000L
        /**
         * Real first-account installation or held lifecycle open without business ingress.
         * The native/Room lifetime stays owned; no operational client is exposed until a genuine
         * configured runtime is opened separately after actual close and a qualified complete-history
         * startup. When reopening an already-operational store in held lifecycle mode (e.g. STOP ->
         * RESUME), supply the genuine [stockProjection] and [historyProducer] so the full business
         * and stock history audit still runs before admission into [LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD].
         */
        public suspend fun forOriginalInstallation(
            application: SelfOwnedMasterHostOwner,
            context: SelfOwnedLocalSecurityContext,
            stockProjection: StockCanonicalProjectionV2? = null,
            historyProducer: RuntimeHistoryBusinessProducer? = null,
        ): AndroidSelfOwnedMasterOpenResult =
            open(application, selfOwnedMasterPlatform(application), context, emptyList(), emptyList(),
                UnavailablePhysicalRecordingExecutionGate, emptyList(), stockProjection, historyProducer, installationOnly = true)

        /** Called from the same native setup host, not an arbitrary imported installation DTO. */
        public suspend fun fromOriginalContext(application: SelfOwnedMasterHostOwner,context: SelfOwnedLocalSecurityContext,
            handlers: List<MasterCommandHandler>,reads: List<MasterReadHandler>,
            physical: PhysicalRecordingExecutionGate = UnavailablePhysicalRecordingExecutionGate,
            nativeOriginalImports: List<NativeOriginalImportInterpreter> = emptyList(),
            stockProjection: StockCanonicalProjectionV2? = null,
            historyProducer: RuntimeHistoryBusinessProducer? = null): AndroidSelfOwnedMasterOpenResult =
            open(application,selfOwnedMasterPlatform(application),context,handlers,reads,physical,nativeOriginalImports,stockProjection,historyProducer,installationOnly=false)

        /**
         * Explicit O(1) settled-checkpoint operational open for clean, settled, issuer-acknowledged
         * RUN stores (#681 / #280). Every business/stock read verifies against the OS-signed
         * RuntimeStateTreeRootV1 Merkle root; uninitialized or purchasing-order stores fall back
         * cleanly to the full audited startup scan.
         */
        public suspend fun fromSettledCheckpointOperational(application: SelfOwnedMasterHostOwner,
            context: SelfOwnedLocalSecurityContext, handlers: List<MasterCommandHandler>,
            reads: List<MasterReadHandler>, physical: PhysicalRecordingExecutionGate = UnavailablePhysicalRecordingExecutionGate,
            nativeOriginalImports: List<NativeOriginalImportInterpreter> = emptyList(),
            stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer): AndroidSelfOwnedMasterOpenResult =
            open(application, selfOwnedMasterPlatform(application), context, handlers, reads, physical,
                nativeOriginalImports, stockProjection, historyProducer,
                installationOnly = false, settledCheckpointOperational = true)

        /**
         * Held real-fixture qualification only: [fromOriginalContext] on the actual owned store with
         * ordinary Returns selecting RetailReturnIssueHistoryProfile.SETTLED_WRITER_CUT_HELD (the
         * before/warm pass that writes the progressive Return history). Internal; never public
         * startup, RPC or request data. Unchanged originals, effects, read/write trace and audit.
         */
        internal suspend fun fromOriginalContextIssueCutQualification(application: SelfOwnedMasterHostOwner,
            context: SelfOwnedLocalSecurityContext, handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
            physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
            stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
            /** Held financial witness hook; NONE keeps this route's existing behavior exactly. */
            retailReturnEntitlementWitness: RetailReturnEntitlementWitnessProfile = RetailReturnEntitlementWitnessProfile.NONE,
            /** Separate held replay hook; FULL_WALK keeps this route's existing behavior exactly. */
            retailReturnEntitlementReplay: RetailReturnEntitlementReplayProfile = RetailReturnEntitlementReplayProfile.FULL_WALK,
        ): AndroidSelfOwnedMasterOpenResult = open(application, selfOwnedMasterPlatform(application), context, handlers,
            reads, physical, nativeOriginalImports, stockProjection, historyProducer, installationOnly = false,
            retailReturnIssueHistory = RetailReturnIssueHistoryProfile.SETTLED_WRITER_CUT_HELD,
            retailReturnEntitlementWitness = retailReturnEntitlementWitness, retailReturnEntitlementReplay = retailReturnEntitlementReplay)

        /** Held real Master route for hosted qualification of the timed native deadline archive.
         * Identical to [fromOriginalContext] except for the explicit, non-null archive profile. */
        internal suspend fun fromOriginalContextDeadlineArchiveQualification(application: SelfOwnedMasterHostOwner,
            context: SelfOwnedLocalSecurityContext, handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
            physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
            stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
            nativeDeadlineArchive: RuntimeNativeDeadlineArchiveProfileV1,
        ): AndroidSelfOwnedMasterOpenResult = open(application, selfOwnedMasterPlatform(application), context, handlers,
            reads, physical, nativeOriginalImports, stockProjection, historyProducer, installationOnly = false,
            nativeDeadlineArchive = nativeDeadlineArchive)

        /** Held real Master route for hosted qualification of settled cashier reopen. */
        internal suspend fun fromSettledCheckpointRetailCashierPreview(application: SelfOwnedMasterHostOwner,
            context: SelfOwnedLocalSecurityContext, handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
            physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
            stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
            /** Held deadline-archive hook; null keeps this route's existing behavior exactly. */
            nativeDeadlineArchive: RuntimeNativeDeadlineArchiveProfileV1? = null,
        ): AndroidSelfOwnedMasterOpenResult = open(application, selfOwnedMasterPlatform(application), context, handlers,
            reads, physical, nativeOriginalImports, stockProjection, historyProducer,
            installationOnly = false, retailCashierPreview = true, nativeDeadlineArchive = nativeDeadlineArchive)

        /**
         * Held real-fixture qualification only: the SAME settled-checkpoint cashier route on the
         * actual owned store, with ordinary Returns selecting the held settled-writer issue cut
         * (RetailReturnIssueHistoryProfile.SETTLED_WRITER_CUT_HELD). Internal, not RPC- or
         * request-selectable, never used by public startup. Read capture / physical trace keep
         * the unchanged full issue history; every original, effect and audit row is unchanged.
         */
        internal suspend fun fromSettledCheckpointRetailCashierIssueCutQualification(application: SelfOwnedMasterHostOwner,
            context: SelfOwnedLocalSecurityContext, handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
            physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
            stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
            /** Held financial witness hook; NONE keeps this route's existing behavior exactly. */
            retailReturnEntitlementWitness: RetailReturnEntitlementWitnessProfile = RetailReturnEntitlementWitnessProfile.NONE,
            /** Separate held replay hook; FULL_WALK keeps this route's existing behavior exactly. */
            retailReturnEntitlementReplay: RetailReturnEntitlementReplayProfile = RetailReturnEntitlementReplayProfile.FULL_WALK,
        ): AndroidSelfOwnedMasterOpenResult = open(application, selfOwnedMasterPlatform(application), context, handlers,
            reads, physical, nativeOriginalImports, stockProjection, historyProducer,
            installationOnly = false, retailCashierPreview = true,
            retailReturnIssueHistory = RetailReturnIssueHistoryProfile.SETTLED_WRITER_CUT_HELD,
            retailReturnEntitlementWitness = retailReturnEntitlementWitness, retailReturnEntitlementReplay = retailReturnEntitlementReplay)

        /** Shared open path. [ownerToken] is compared by identity only; [platform] carries the
         * platform's genuine security owner/builder/diagnostics, never an accepting default. */
        internal suspend fun open(ownerToken: Any,platform: SelfOwnedMasterPlatform,context: SelfOwnedLocalSecurityContext,
            handlers: List<MasterCommandHandler>,reads: List<MasterReadHandler>,physical: PhysicalRecordingExecutionGate,
            nativeOriginalImports: List<NativeOriginalImportInterpreter>,stockProjection: StockCanonicalProjectionV2?,
            historyProducer: RuntimeHistoryBusinessProducer?,
            installationOnly: Boolean, retailCashierPreview: Boolean = false,
            settledCheckpointOperational: Boolean = false,
            retailReturnIssueHistory: RetailReturnIssueHistoryProfile = RetailReturnIssueHistoryProfile.FULL_HISTORY,
            nativeDeadlineArchive: RuntimeNativeDeadlineArchiveProfileV1? = null,
            retailReturnEntitlementWitness: RetailReturnEntitlementWitnessProfile = RetailReturnEntitlementWitnessProfile.NONE,
            retailReturnEntitlementReplay: RetailReturnEntitlementReplayProfile = RetailReturnEntitlementReplayProfile.FULL_WALK,
        ): AndroidSelfOwnedMasterOpenResult {
            require(!(retailCashierPreview && settledCheckpointOperational))
            require(!retailCashierPreview || (!installationOnly && stockProjection != null && historyProducer != null))
            require(!settledCheckpointOperational || (!installationOnly && stockProjection != null && historyProducer != null))
            require(retailReturnIssueHistory == RetailReturnIssueHistoryProfile.FULL_HISTORY ||
                (!installationOnly && stockProjection != null && historyProducer != null))
            require(nativeDeadlineArchive == null || (!installationOnly && stockProjection != null && historyProducer != null))
            require(retailReturnEntitlementWitness == RetailReturnEntitlementWitnessProfile.NONE ||
                (!installationOnly && stockProjection != null && historyProducer != null))
            // Replay is meaningful only where new Accepts keep writing deltas.
            require(retailReturnEntitlementReplay == RetailReturnEntitlementReplayProfile.FULL_WALK ||
                retailReturnEntitlementWitness == RetailReturnEntitlementWitnessProfile.COMMIT_WITNESS_HELD)
            val claim=platform.nativeOwner.claimOriginalHistoryCustody(context)
            if(claim !is SelfOwnedNativeHistoryClaimResult.Claimed) return AndroidSelfOwnedMasterOpenResult.Unresolved(
                (claim as SelfOwnedNativeHistoryClaimResult.Unresolved).reason)
            var service: AndroidSelfOwnedMasterService?=null
            var delivered=false
            try {
                val candidate=AndroidSelfOwnedMasterService(ownerToken,platform,claim.custody,handlers.toList(),reads.toList(),physical,
                    nativeOriginalImports.toList(),stockProjection,historyProducer,installationOnly,context.materialAtOpen,
                    retailCashierPreview,settledCheckpointOperational,retailReturnIssueHistory, nativeDeadlineArchive, retailReturnEntitlementWitness, retailReturnEntitlementReplay)
                service=candidate
                candidate.start()
                currentCoroutineContext().ensureActive()
                return AndroidSelfOwnedMasterOpenResult.Opened(candidate).also { delivered=true }
            } catch(cancelled: CancellationException) { throw cancelled }
            catch(failure: Exception) {
                reportMasterFailure(platform.diagnostics, "Original master open refused", failure)
                return AndroidSelfOwnedMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            finally {
                if(!delivered) withContext(NonCancellable) {
                    val actual=service
                    if(actual==null) {
                        val owned=physical as? PhysicalRecordingOwnedExecutionGate
                        owned?.denyNewWork()
                        val closed=owned?.closeOwnedGate()
                        if(closed==null || closed==PhysicalRecordingNativeRelease.RELEASED) claim.custody.close()
                        else claim.custody.denyDataUse()
                    } else actual.quiesceAndClose()
                }
            }
        }
    }
}

/** Static source locations only: a diagnostic never releases retained custody or changes refusal. */
private fun reportMasterFailure(diagnostics: SelfOwnedMasterDiagnostics, phase: String, failure: Throwable) {
    try {
        val locations = failure.stackTrace.filter {
            it.className.startsWith("com.ukkera.pos.")
        }.take(6).joinToString(" <- ") {
            "${it.className}.${it.methodName}:${it.lineNumber}"
        }
        val reason = when (failure) {
            is NativeHistoryUnavailable -> failure.reason.name
            else -> "none"
        }
        diagnostics.warn("$phase: ${failure.javaClass.simpleName}; nativeReason=$reason; $locations")
    } catch (_: Throwable) { /* No diagnostic failure may change the protected outcome. */ }
}
