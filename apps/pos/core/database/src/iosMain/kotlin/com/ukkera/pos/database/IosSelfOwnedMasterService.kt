package com.ukkera.pos.database

import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CredentialBinding
import com.ukkera.pos.security.IosDeviceProtectedLocalStorage
import com.ukkera.pos.security.IosEnrolledEmployeeJournalMeta
import com.ukkera.pos.security.IosLocalAuthenticationEntropy
import com.ukkera.pos.security.IosLocalPasswordHasher
import com.ukkera.pos.security.IosMasterCeremonyAnchor
import com.ukkera.pos.security.IosMasterDevicePairingCustody
import com.ukkera.pos.security.IosMasterEmployeeEnrollmentCustody
import com.ukkera.pos.security.IosMasterEmployeePolicyCustody
import com.ukkera.pos.security.IosOriginalBootSession
import com.ukkera.pos.security.IosOriginalTargetCustody
import com.ukkera.pos.security.IosRecordedOriginalAcknowledgementV1
import com.ukkera.pos.security.IosSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAccountSessionState
import com.ukkera.pos.security.LocalAuthConfiguration
import com.ukkera.pos.security.LocalAuthEvent
import com.ukkera.pos.security.LocalAuthEventKind
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalAuthenticatedPeerSource
import com.ukkera.pos.security.LocalAuthenticationEnvironment
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationReceiptV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalBranchInstallationWireV2
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingApproval
import com.ukkera.pos.security.LocalDevicePairingDefinition
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalDeviceReadmissionDefinitionV1
import com.ukkera.pos.security.LocalDeviceReadmissionModeV1
import com.ukkera.pos.security.LocalEmployeeEnrollmentAction
import com.ukkera.pos.security.LocalEmployeeEnrollmentAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeeEnrollmentDefinition
import com.ukkera.pos.security.LocalEmployeeEnrollmentPhase
import com.ukkera.pos.security.LocalEmployeeEnrollmentReference
import com.ukkera.pos.security.LocalEmployeePolicyActivationAction
import com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeePolicyActivationDefinition
import com.ukkera.pos.security.LocalEmployeePolicyActivationReference
import com.ukkera.pos.security.LocalInstallationAttemptFactsV2
import com.ukkera.pos.security.LocalInstallationCommitFactsV2
import com.ukkera.pos.security.LocalInstallationCompletedChildFactsV2
import com.ukkera.pos.security.LocalInstallationOriginalApprovalsV2
import com.ukkera.pos.security.LocalInstallationSeedDigestsV2
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.LocalMasterSdkOriginalV3
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.security.LocalSessions
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.PasswordHashingResult
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.PersistentThrottleState
import com.ukkera.pos.security.ProtectedLocalAccount
import com.ukkera.pos.security.ProtectedPepperReference
import com.ukkera.pos.security.ProtectedStorageKeyReference
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedIosNativeReadResultV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.SessionStatus
import com.ukkera.pos.security.SessionTransition
import com.ukkera.pos.security.ThrottleDimension
import com.ukkera.pos.security.ThrottleKey
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSRecursiveLock
import kotlin.concurrent.Volatile
import kotlin.time.Clock

public sealed interface IosSelfOwnedMasterOpenResult {
    public class Opened(public val service: IosSelfOwnedMasterService) : IosSelfOwnedMasterOpenResult
    public data class Unresolved(public val reason: SelfOwnedInstallationFailureV1) : IosSelfOwnedMasterOpenResult
}

/**
 * Genuine iOS self-owned Master service over [IosSelfOwnedMasterRoom] (current schema v10 Room)
 * and [IosOriginalTargetCustody] (Keychain signing/storage/pepper keys + POSIX/APFS namespace)
 * (E3-034 / #447, E3-032 / #436).
 *
 * Implements the full shared original setup receipt lifecycle:
 * - canonical D7 proposal preparation (`prepareOriginalDefinition`),
 * - head-authenticated & target-signed atomic Room v10 commit + native readback (`installOriginal`),
 * - explicit native issuer ACK completion & pending-ACK resume (`resumeOriginalAcknowledgement`),
 * - existing-only receipt recovery (`attachOriginalReceipt`),
 * - current-authority durable STOP/RESUME lifecycle (`authenticateAndApplyLifecycle`),
 * - paired LAN device admission into `protected_device_admission`, and
 * - strict quiescence-before-close retirement (`quiesceAndClose`).
 */
public class IosSelfOwnedMasterService private constructor(
    public val custody: IosOriginalTargetCustody,
    public val room: IosSelfOwnedMasterRoom,
    public val serviceIncarnationId: DomainId,
    public val localPeer: LocalAuthenticatedPeer,
    private val context: SelfOwnedLocalSecurityContext,
    private val compositionFactory: (AuthorityIdentity) -> RoomLocalMasterComposition,
    private val runtimeAuthoritySink: (AuthorityIdentity) -> Unit,
    initialComposition: RoomLocalMasterComposition?,
    initialSecurity: LocalMasterSecurity,
    initialLifecycleService: RoomLocalMasterLifecycleService,
    private val boot: IosOriginalBootSession,
    private val bootId: DomainId,
    private val issuerContextId: DomainId,
    private val authEnvironment: LocalAuthenticationEnvironment,
    private val rpcSessionFence: LocalMasterRpcSessionFence,
    private val admissionInvalidations: MutableSharedFlow<Unit>,
    private val peerLock: NSRecursiveLock,
    private val dynamicPeers: MutableMap<DomainId, LocalAuthenticatedPeer>,
    private val lifecycleOnly: Boolean,
    private val pauseBeforeExplicitAck: Boolean,
    private val modeFlow: MutableStateFlow<LocalMasterLifecycleMode>,
    initialReceipt: LocalBranchInstallationReceiptV2?,
) {
    private val gate = Mutex()
    private val rpcCleanupJob = SupervisorJob()
    private val rpcCleanupScope = CoroutineScope(rpcCleanupJob + Dispatchers.IO)
    @Volatile private var activeComposition: RoomLocalMasterComposition? = initialComposition
    @Volatile private var security: LocalMasterSecurity = initialSecurity
    @Volatile private var lifecycleService: RoomLocalMasterLifecycleService = initialLifecycleService
    public val mode: StateFlow<LocalMasterLifecycleMode> = modeFlow.asStateFlow()
    public val coordinates: SelfOwnedAllocationCoordinatesV1 get() = custody.coordinates
    public val scope: BranchScope get() = custody.coordinates.scope
    public val compositionProfile: LocalCompositionSdkProfileV1 = when (custody.composition.mode) {
        LocalSetupCompositionMode.LIVE -> LocalMasterSdkProfileV1
        LocalSetupCompositionMode.TRAINING -> LocalTrainingSdkProfileV1(requireNotNull(custody.composition.trainingSlot))
    }
    public val endpoint: LocalMasterEndpoint
        get() = checkNotNull(activeComposition) {
            "iOS Master operational composition is not active before branch installation"
        }.endpoint
    public val branchName: String get() = custody.branchName
    public val companyName: String get() = custody.companyName

    private val devicePairings = IosMasterDevicePairingCustody(custody, boot, bootId, issuerContextId)
    private val employeeEnrollments = IosMasterEmployeeEnrollmentCustody(custody, boot, bootId, issuerContextId)
    private val employeePolicies = IosMasterEmployeePolicyCustody(custody, boot, bootId, issuerContextId)
    private val rpcRuntimeOwner: LocalMasterRpcRuntimeOwner = object : LocalMasterRpcRuntimeOwner {
        override val database: MasterRoomDatabase get() = room.database
        override val operational: Boolean get() = isOperationalForRuntime()
        override val originalScope: BranchScope get() = scope
        override val originalAuthority: AuthorityIdentity
            get() = activeComposition?.authority
                ?: AuthorityIdentity(coordinates.assignmentId, coordinates.deviceId, committedReceipt?.core?.authorityEpoch ?: Revision(0))
        override val compositionProfile: LocalCompositionSdkProfileV1 get() = this@IosSelfOwnedMasterService.compositionProfile
        override val currentAdmissionGeneration: Long get() = rpcSessionFence.currentAdmissionFenceGeneration
        override val currentHistoryGeneration: Long
            get() = if (activeComposition != null && isOperationalForRuntime()) {
                room.database.currentStableDirectWriterGeneration()
            } else -1L
    }
    private val rpcPeerRegistry: LocalMasterRpcPeerRegistry = LocalMasterRpcPeerRegistry(
        owner = rpcRuntimeOwner,
        localPeer = localPeer,
        entropy = IosLocalAuthenticationEntropy,
        environment = authEnvironment,
        sessionFence = rpcSessionFence,
    )
    private val rpcRegistrationLifetime: LocalMasterRpcPeerRegistrationLifetime =
        object : LocalMasterRpcPeerRegistrationLifetime {
            override val cleanupScope: CoroutineScope get() = rpcCleanupScope
            override fun isCurrent(): Boolean = isOperationalForRuntime()
        }
    private val rpcCacheLock = NSRecursiveLock()
    private val custodyLoanLock = platform.Foundation.NSLock()
    private var activeCustodyLoans: Int = 0
    private var closingCustody: Boolean = false
    private var custodyLoansDrained: CompletableDeferred<Unit>? = null
    @Volatile private var cachedRpcTrust: LocalMasterRpcTrust? = null
    @Volatile private var cachedRpcRegistration: LocalMasterRpcPeerRegistration? = null

    private var retainedSnapshot: LocalBranchInstallationSnapshotV2? = null
    private var pendingAckContext: PendingAckContext? = null
    private var committedReceipt: LocalBranchInstallationReceiptV2? = initialReceipt
    @Volatile private var closing: CompletableDeferred<Boolean>? = null
    @Volatile private var localDisplayBound = false
    @Volatile private var denied = false
    @Volatile private var closed = false

    internal fun onEndpointRetired() {
        denied = true
        modeFlow.value = LocalMasterLifecycleMode.UNRESOLVED
        runCatching { custody.denyNewCeremonies() }
        runCatching { rpcPeerRegistry.retireAll() }
    }

    internal fun bindLocalDisplayDeliveryIfOperational() {
        if (localDisplayBound || !isOperationalForRuntime()) return
        val composition = activeComposition ?: return
        composition.bindLocalDisplayDelivery(localPeer, rpcRuntimeOwner)
        localDisplayBound = true
    }

    internal suspend fun captureRpcPeer(connectionId: DomainId): LocalAuthenticatedPeer? =
        rpcPeerRegistry.capture(connectionId)

    private fun ensureCompositionLocked(receipt: LocalBranchInstallationReceiptV2) {
        val c = custody.coordinates
        val authority = AuthorityIdentity(c.assignmentId, c.deviceId, receipt.core.authorityEpoch)
        runtimeAuthoritySink(authority)
        if (activeComposition == null) {
            val created = compositionFactory(authority)
            val createdSecurity = created.masterSecurity
            activeComposition = created
            security = createdSecurity
            lifecycleService = RoomLocalMasterLifecycleService(
                scope = c.scope,
                coordinates = c,
                store = createdSecurity.originalStore,
                source = createdSecurity.originalSource,
                peers = createdSecurity.originalPeers,
                principals = createdSecurity.principalFactory,
            )
        }
    }

    private class PendingAckContext(
        val snapshot: LocalBranchInstallationSnapshotV2,
        val attempt: LocalInstallationAttemptFactsV2,
        val approvals: LocalInstallationOriginalApprovalsV2,
        val receipt: LocalBranchInstallationReceiptV2,
        val child: LocalInstallationCompletedChildFactsV2,
    )

    internal fun isOperationalForRuntime(): Boolean =
        closing == null && !closed && !denied && !lifecycleOnly && modeFlow.value == LocalMasterLifecycleMode.OPERATIONAL

    private fun tryAcquireCustodyLoan(): Boolean {
        custodyLoanLock.lock()
        return try {
            if (closingCustody || !isOperationalForRuntime()) {
                false
            } else {
                activeCustodyLoans++
                true
            }
        } finally {
            custodyLoanLock.unlock()
        }
    }

    private fun releaseCustodyLoan() {
        val toComplete: CompletableDeferred<Unit>?
        custodyLoanLock.lock()
        try {
            check(activeCustodyLoans > 0)
            activeCustodyLoans--
            toComplete = if (activeCustodyLoans == 0 && closingCustody) {
                custodyLoansDrained.also { custodyLoansDrained = null }
            } else null
        } finally {
            custodyLoanLock.unlock()
        }
        toComplete?.complete(Unit)
    }

    public suspend fun readOwnedOriginalNativeBindingIosV1(): SelfOwnedIosNativeReadResultV1 =
        if (closed) SelfOwnedIosNativeReadResultV1.Unresolved(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        else IosSelfOwnedInstallationOwner.readIosOriginalBinding(context)

    public suspend fun permitsFirstClientEnrollment(): Boolean = gate.withLock {
        !closed && !denied && !lifecycleOnly && modeFlow.value == LocalMasterLifecycleMode.OPERATIONAL
    }

    public suspend fun prepareOriginalDefinition(
        account: LocalAccountProvisioning,
        authorityEpoch: Revision,
    ): LocalBranchInstallationSnapshotV2 = gate.withLock {
        check(!closed && !denied && !lifecycleOnly) { "iOS Master is not available for original preparation" }
        check(modeFlow.value == LocalMasterLifecycleMode.ALLOCATION_ONLY) {
            "iOS Master already installed or unresolved (mode=${modeFlow.value})"
        }
        val c = custody.coordinates
        val targetFingerprint = sha256(custody.targetSigningKey.uncompressedPublicPoint()).value
        val admission = LocalDeviceAdmission(
            scope = c.scope,
            deviceId = c.deviceId,
            revision = Revision(0L),
            admitted = true,
            publicKeyIdentifier = c.targetSigningKeyId.value,
            publicFingerprint = targetFingerprint,
            capabilities = emptySet(),
        )
        val definition = LocalBranchInstallationDefinitionV2(
            allocation = custody.allocationCommitment,
            originalRequestId = DomainId.random(),
            authorityEpoch = authorityEpoch,
            human = custody.humanReference,
            firstAccount = account,
            masterAdmission = admission,
        )
        val snapshot = LocalBranchInstallationCodecV2.snapshotDefinition(definition)
        LocalBranchInstallationCodecV2.preflight(snapshot).clear()
        retainedSnapshot = snapshot
        snapshot
    }

    public suspend fun installOriginal(
        definition: LocalBranchInstallationDefinitionV2,
        headLogin: String,
        headSecret: CharArray,
        employeePassword: CharArray,
    ): LocalMasterInstallationOutcome {
        val ownHead = headSecret.copyOf()
        val ownEmployee = employeePassword.copyOf()
        headSecret.fill('\u0000')
        employeePassword.fill('\u0000')
        try {
            return gate.withLock {
                if (closed || denied || lifecycleOnly) {
                    return@withLock LocalMasterInstallationOutcome.Unresolved
                }
                if (modeFlow.value != LocalMasterLifecycleMode.ALLOCATION_ONLY) {
                    return@withLock LocalMasterInstallationOutcome.Unresolved
                }
                room.assertActive()
                modeFlow.value = LocalMasterLifecycleMode.INSTALLING

                val snapshot = LocalBranchInstallationCodecV2.snapshotDefinition(definition)
                val templates = LocalBranchInstallationCodecV2.preflight(snapshot)
                try {
                    val c = definition.allocation.coordinates
                    require(sameIosAllocationCoordinates(c, custody.coordinates)) {
                        "iOS installation coordinates mismatch"
                    }
                    require(definition.allocation.digest == custody.allocationCommitment.digest) {
                        "iOS installation allocation commitment digest mismatch"
                    }
                    val nowElapsed = boot.elapsedMillis()
                    val nowUtc = Clock.System.now().toEpochMilliseconds()
                    val attempt = LocalInstallationAttemptFactsV2(
                        issuedAttemptId = DomainId.random(),
                        attemptSequence = 1L,
                        issuerContextId = issuerContextId,
                        nativeCustodyLifetimeId = serviceIncarnationId,
                        originalAnchorGeneration = 0L,
                        originalAnchorStateDigest = custody.allocationCommitment.originalNativeBindingDigest,
                        headAccountRevision = 0L,
                        headCredentialRevision = 0L,
                        installationPurposeRevision = 0L,
                        installationKeyRevision = 0L,
                        protectedHeadStateDigest = custody.humanReference.foundingBodyDigest,
                        nativeCustodyRecordDigest = custody.allocationCommitment.digest,
                        osBootCount = 1,
                        monotonicBootId = bootId,
                        observedElapsedMillis = nowElapsed,
                        deadlineElapsedMillis = nowElapsed + 300_000L,
                        observedOsUtcEpochMillis = nowUtc,
                        protectedClockRecordDigest = null,
                    )
                    val humanFrame = LocalBranchInstallationWireV2.humanApprovalFrame(snapshot, attempt)
                    val humanApproval = custody.approveInstallationAsHead(headLogin, ownHead, humanFrame)
                        ?: run {
                            modeFlow.value = LocalMasterLifecycleMode.ALLOCATION_ONLY
                            return@withLock LocalMasterInstallationOutcome.Unresolved
                        }
                    val targetFrame = LocalBranchInstallationWireV2.targetApprovalFrame(snapshot, attempt, humanApproval)
                    val targetApproval = custody.signTargetApproval(targetFrame)
                    val approvals = LocalInstallationOriginalApprovalsV2(humanApproval, targetApproval)

                    val credentialBinding = CredentialBinding(c.scope, c.firstActorId, Revision(0L))
                    val passwordHasher = IosLocalPasswordHasher(
                        pepper = custody.pepperKey.asDeviceProtectedPepper(ProtectedPepperReference(c.pepperKeyId)),
                        entropy = IosLocalAuthenticationEntropy,
                    )
                    val passwordRecord = when (val hashed = passwordHasher.create(
                        ownEmployee,
                        credentialBinding,
                        ProtectedPepperReference(c.pepperKeyId),
                    )) {
                        is PasswordHashingResult.Created -> hashed.record
                        is PasswordHashingResult.Unavailable -> {
                            modeFlow.value = LocalMasterLifecycleMode.ALLOCATION_ONLY
                            return@withLock LocalMasterInstallationOutcome.Unresolved
                        }
                    }

                    val account = ProtectedLocalAccount(
                        state = LocalAccountSessionState(
                            scope = c.scope,
                            actorId = c.firstActorId,
                            enabled = true,
                            revision = Revision(0L),
                            generation = SessionGeneration(0L),
                            sessions = emptyList(),
                        ),
                        credentialRevision = Revision(0L),
                        credential = passwordRecord,
                    )
                    val config = LocalAuthConfiguration(
                        scope = c.scope,
                        actorId = c.firstActorId,
                        revision = Revision(0L),
                        login = definition.firstAccount.login,
                        tokens = definition.firstAccount.tokenPolicy,
                    )

                    val commitElapsed = boot.elapsedMillis()
                    val commitUtc = Clock.System.now().toEpochMilliseconds()
                    val moment = MonotonicMoment(bootId, commitElapsed)
                    val accountThrottle = PersistentThrottleState(
                        ThrottleKey(c.scope, c.firstActorId, ThrottleDimension.Account),
                        Revision(0L),
                        0,
                        moment,
                        0,
                        null,
                    )
                    val deviceThrottle = PersistentThrottleState(
                        ThrottleKey(c.scope, c.firstActorId, ThrottleDimension.Device(c.deviceId)),
                        Revision(0L),
                        0,
                        moment,
                        0,
                        null,
                    )
                    val seeds = LocalInstallationSeedDigestsV2(
                        account = installationDigest(ProtectedLocalSecurityCodec.encodeAccount(account)),
                        policy = templates.policyDigest,
                        configuration = templates.configurationDigest,
                        admission = templates.admissionDigest,
                        accountThrottle = installationDigest(ProtectedLocalSecurityCodec.encodeThrottle(accountThrottle)),
                        deviceThrottle = installationDigest(ProtectedLocalSecurityCodec.encodeThrottle(deviceThrottle)),
                        recoveryState = installationDigest(RoomBranchInstallationStorage.recoveryJson(c.scope).encodeToByteArray()),
                    )
                    val commitFacts = LocalInstallationCommitFactsV2(
                        issuerContextId = issuerContextId,
                        nativeCustodyLifetimeId = serviceIncarnationId,
                        monotonicBootId = bootId,
                        elapsedMillis = commitElapsed,
                        osUtcEpochMillis = commitUtc,
                        installationCustodyEvidenceDigest = custody.allocationCommitment.originalNativeBindingDigest,
                    )
                    val core = LocalBranchInstallationWireV2.genesisCore(snapshot, attempt, approvals, commitFacts, seeds)
                    val receipt = LocalBranchInstallationWireV2.receipt(core)

                    // Atomic Room v10 commit of branch authority, protected first account, policy,
                    // config, admission, throttles, and sealed BRANCH_INSTALLED receipt event.
                    security.originalStore.transaction { tx ->
                        tx.insertIosOriginalInstallationBranchAndReceipt(receipt)
                        tx.insertAdmission(definition.masterAdmission)
                        tx.insertAccount(account)
                        tx.insertPolicy(definition.firstAccount.policy)
                        tx.insertAuthConfiguration(config)
                        tx.insertThrottle(accountThrottle)
                        tx.insertThrottle(deviceThrottle)
                    }

                    // Immediate native Room readback verifying exact persisted receipt wire bytes.
                    val readBack = security.originalStore.transaction { tx ->
                        tx.readOriginalInstallationReceipt(c.scope, c.installationId)
                    } ?: run {
                        modeFlow.value = LocalMasterLifecycleMode.UNRESOLVED
                        runCatching {
                            com.ukkera.pos.diagnostics.PosDiag.fatal(
                                component = "native.database",
                                event = "ios_master_unresolved",
                                message = "iOS Master entered UNRESOLVED: phase=install_readback_missing; type=none",
                            )
                        }
                        return@withLock LocalMasterInstallationOutcome.Unresolved
                    }
                    check(readBack.copyWireBytes().contentEquals(receipt.copyWireBytes())) {
                        "iOS Room readback receipt wire bytes differ from committed original"
                    }

                    val observedBinding = room.observeCurrentBindingSuspend()
                    val childFacts = LocalInstallationCompletedChildFactsV2(
                        originalAllocationDigest = snapshot.allocationDigest,
                        definitionDigest = snapshot.definitionDigest,
                        originalRequestId = definition.originalRequestId,
                        issuedAttemptId = attempt.issuedAttemptId,
                        attemptSequence = attempt.attemptSequence,
                        installationGenesisDigest = readBack.genesis,
                        receiptDigest = readBack.digest,
                        historyDigest = sha256(
                            "ios-room-v10|${observedBinding.historyAnchor.roomIdentityHash}|${readBack.digest.value}".encodeToByteArray(),
                        ),
                        commandEpoch = definition.authorityEpoch,
                    )
                    retainedSnapshot = snapshot
                    committedReceipt = readBack
                    ensureCompositionLocked(readBack)
                    pendingAckContext = PendingAckContext(snapshot, attempt, approvals, readBack, childFacts)

                    if (pauseBeforeExplicitAck) {
                        modeFlow.value = LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING
                        return@withLock LocalMasterInstallationOutcome.AcknowledgementPending
                    }
                    completeExplicitAckLocked()
                } finally {
                    templates.clear()
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                gate.withLock {
                    if (modeFlow.value == LocalMasterLifecycleMode.INSTALLING) {
                        val receiptCommitted = committedReceipt != null || (
                            !closed && !denied && runCatching {
                                room.assertActive()
                                val c = custody.coordinates
                                security.originalStore.transaction { tx ->
                                    tx.readOriginalInstallationReceipt(c.scope, c.installationId)
                                }
                            }.getOrNull()?.also { committedReceipt = it } != null
                        )
                        modeFlow.value = if (receiptCommitted) {
                            LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING
                        } else {
                            runCatching {
                                com.ukkera.pos.diagnostics.PosDiag.warn(
                                    component = "native.database",
                                    event = "ios_master_unresolved",
                                    message = "iOS Master entered UNRESOLVED: phase=install_cancelled_before_commit; type=CancellationException",
                                )
                            }
                            LocalMasterLifecycleMode.UNRESOLVED
                        }
                    }
                }
            }
            throw cancelled
        } catch (failure: Throwable) {
            gate.withLock {
                if (modeFlow.value == LocalMasterLifecycleMode.INSTALLING) {
                    modeFlow.value = LocalMasterLifecycleMode.UNRESOLVED
                }
            }
            runCatching {
                com.ukkera.pos.diagnostics.PosDiag.fatal(
                    component = "native.database",
                    event = "ios_master_unresolved",
                    message = "iOS Master entered UNRESOLVED: phase=install_original_failed; type=${failure::class.simpleName ?: "Throwable"}",
                )
            }
            return LocalMasterInstallationOutcome.Unresolved
        } finally {
            ownHead.fill('\u0000')
            ownEmployee.fill('\u0000')
        }
    }

    public suspend fun resumeOriginalAcknowledgement(): LocalMasterInstallationOutcome = gate.withLock {
        if (closed || denied || lifecycleOnly) return@withLock LocalMasterInstallationOutcome.Unresolved
        try {
            room.assertActive()
            val c = custody.coordinates
            val roomReceipt = security.originalStore.transaction { tx ->
                tx.readOriginalInstallationReceipt(c.scope, c.installationId)
            } ?: return@withLock LocalMasterInstallationOutcome.Unresolved
            committedReceipt = roomReceipt
            ensureCompositionLocked(roomReceipt)

            val existingAck = custody.readRecordedExplicitAcknowledgement()
            if (existingAck != null) {
                check(existingAck.receipt.copyWireBytes().contentEquals(roomReceipt.copyWireBytes())) {
                    "Persisted iOS explicit ACK receipt disagrees with Room receipt"
                }
                modeFlow.value = LocalMasterLifecycleMode.OPERATIONAL
                bindLocalDisplayDeliveryIfOperational()
                return@withLock LocalMasterInstallationOutcome.Installed(roomReceipt)
            }
            completeExplicitAckLocked()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalMasterInstallationOutcome.Unresolved
        }
    }

    private suspend fun completeExplicitAckLocked(): LocalMasterInstallationOutcome {
        val pending = pendingAckContext
        val receipt = committedReceipt ?: return LocalMasterInstallationOutcome.Unresolved
        val ackFrame = if (pending != null) {
            LocalBranchInstallationWireV2.acknowledgement(
                snapshot = pending.snapshot,
                attempt = pending.attempt,
                approvals = pending.approvals,
                receipt = pending.receipt,
                child = pending.child,
            )
        } else {
            // Reopen after process loss before ACK: reconstruct canonical ACK frame bound to
            // the committed Room receipt + target custody identity.
            val observedBinding = room.observeCurrentBindingSuspend()
            val historyDigest = sha256(
                "ios-room-v10|${observedBinding.historyAnchor.roomIdentityHash}|${receipt.digest.value}".encodeToByteArray(),
            )
            custody.buildReopenAcknowledgementFrame(receipt, historyDigest)
        }
        custody.signAndRecordExplicitIssuerAcknowledgement(ackFrame, receipt)
            ?: return LocalMasterInstallationOutcome.Unresolved
        val verifiedAck = custody.readRecordedExplicitAcknowledgement()
            ?: return LocalMasterInstallationOutcome.Unresolved
        check(verifiedAck.receipt.copyWireBytes().contentEquals(receipt.copyWireBytes())) {
            "Verified iOS explicit native ACK receipt mismatch"
        }
        pendingAckContext = null
        modeFlow.value = LocalMasterLifecycleMode.OPERATIONAL
        bindLocalDisplayDeliveryIfOperational()
        return LocalMasterInstallationOutcome.Installed(receipt)
    }

    public suspend fun readOriginalSetup(): LocalOriginalInstallationSetup = gate.withLock {
        check(!closed && !denied) { "iOS Master is closed or closing" }
        room.assertActive()
        val c = custody.coordinates
        val roomReceipt = security.originalStore.transaction { tx ->
            tx.readOriginalInstallationReceipt(c.scope, c.installationId)
        }
        committedReceipt = roomReceipt
        LocalOriginalInstallationSetup(
            company = custody.companyAuthorityView,
            definition = retainedSnapshot,
            receipt = roomReceipt,
        )
    }

    /** Returns the recorded explicit native ACK observed on iOS target custody (null if pending). */
    public suspend fun readRecordedExplicitAcknowledgement(): IosRecordedOriginalAcknowledgementV1? = gate.withLock {
        check(!closed && !denied) { "iOS Master is closed or closing" }
        room.assertActive()
        custody.readRecordedExplicitAcknowledgement()
    }

    public suspend fun authenticateAndApplyLifecycle(
        login: LocalLoginIdentifier,
        password: CharArray,
        request: LocalMasterLifecycleRequest,
    ): LocalMasterLifecycleResult {
        val own = password.copyOf()
        password.fill('\u0000')
        try {
            return gate.withLock {
                if (closed || denied) return@withLock LocalMasterLifecycleResult.Unavailable
                room.assertActive()
                val diagnostics = OriginalLifecycleDiagnostics()
                authenticateOriginalLifecycle(
                    authentication = security.authentication,
                    lifecycle = lifecycleService,
                    peer = localPeer,
                    login = login,
                    password = own,
                    request = request,
                    diagnostics = diagnostics,
                )
            }
        } finally {
            own.fill('\u0000')
        }
    }

    /**
     * Admits one paired LAN Client device into this Master's protected `protected_device_admission`
     * table and registers its authenticated peer binding for LAN RPC ingress (#436).
     */
    public suspend fun admitPairedLanDevice(
        deviceId: DomainId,
        peerFingerprint: PeerFingerprint,
        connectionId: DomainId = DomainId.random(),
    ): LocalAuthenticatedPeer = gate.withLock {
        check(!closed && !denied && !lifecycleOnly) { "iOS Master is not operational" }
        room.assertActive()
        val admission = LocalDeviceAdmission(
            scope = scope,
            deviceId = deviceId,
            revision = Revision(0L),
            admitted = true,
            publicKeyIdentifier = "ios-lan-client-${deviceId.value.take(8)}",
            publicFingerprint = peerFingerprint.value,
            capabilities = emptySet(),
        )
        val moment = MonotonicMoment(bootId, boot.elapsedMillis())
        security.originalStore.transaction { tx ->
            val existing = tx.readAdmission(scope, deviceId)
            if (existing == null) tx.insertAdmission(admission)
            val actorIds = mutableListOf<DomainId>()
            tx.forEachAccount(scope) { account -> actorIds += account.state.actorId }
            for (actorId in actorIds) {
                val deviceThrottleKey = ThrottleKey(scope, actorId, ThrottleDimension.Device(deviceId))
                if (tx.readThrottle(deviceThrottleKey) == null) {
                    tx.insertThrottle(
                        PersistentThrottleState(
                            key = deviceThrottleKey,
                            revision = Revision(0L),
                            failures = 0,
                            lastObservation = moment,
                            remainingDelayMillis = 0L,
                            activeAttempt = null,
                        ),
                    )
                }
            }
        }
        val peer = LocalAuthenticatedPeer(
            connectionId = connectionId,
            scope = scope,
            deviceId = deviceId,
            publicKeyIdentifier = "ios-lan-client-${deviceId.value.take(8)}",
            publicFingerprint = peerFingerprint.value,
            currentLifetime = { !closed && !denied && runCatching { room.assertActive(); true }.getOrDefault(false) },
        )
        peerLock.lock()
        try { dynamicPeers[connectionId] = peer } finally { peerLock.unlock() }
        admissionInvalidations.tryEmit(Unit)
        activeComposition?.endpoint?.notifyCommittedChange()
        peer
    }

    /** Reads all persisted admitted paired LAN client devices (fingerprint -> deviceId) for host reopen. */
    public suspend fun readAdmittedLanDevices(): Map<PeerFingerprint, DomainId> = gate.withLock {
        if (closed || denied || lifecycleOnly) return@withLock emptyMap()
        room.assertActive()
        val admissions = security.originalStore.transaction { tx -> tx.readAdmissions(scope) }
        buildMap {
            for (admission in admissions) {
                val fpStr = admission.publicFingerprint
                if (admission.admitted &&
                    admission.deviceId != coordinates.deviceId &&
                    !fpStr.isNullOrBlank()
                ) {
                    runCatching { PeerFingerprint(fpStr) }.getOrNull()?.let { fp ->
                        put(fp, admission.deviceId)
                    }
                }
            }
        }
    }

    /** Returns all currently admitted device IDs (Master + paired LAN clients), or null if unavailable. */
    public suspend fun currentAdmittedDeviceIds(): Set<DomainId>? = gate.withLock {
        if (closed || denied || lifecycleOnly || modeFlow.value != LocalMasterLifecycleMode.OPERATIONAL) {
            return@withLock null
        }
        try {
            room.assertActive()
            security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                tx.admittedDeviceIds(scope)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    /** Read-only check whether [login] is already assigned to an account in this branch; null if unavailable. */
    public suspend fun isEmployeeLoginTaken(login: LocalLoginIdentifier): Boolean? = gate.withLock {
        if (closed || denied || lifecycleOnly || modeFlow.value != LocalMasterLifecycleMode.OPERATIONAL) {
            return@withLock null
        }
        try {
            room.assertActive()
            security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                tx.resolveLogin(scope, login) != null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    public fun registerActiveLanPeer(peer: LocalAuthenticatedPeer) {
        require(peer.scope == scope) { "LAN peer scope mismatch" }
        peerLock.lock()
        try { dynamicPeers[peer.connectionId] = peer } finally { peerLock.unlock() }
    }

    public fun unregisterLanPeer(connectionId: DomainId) {
        peerLock.lock()
        try { dynamicPeers.remove(connectionId) } finally { peerLock.unlock() }
    }

    /** Reads the persisted iOS Master SDK original identity, or null if not yet captured. */
    public suspend fun readMasterSdkOriginal(): LocalMasterSdkOriginalV3? = gate.withLock {
        if (closed || denied || lifecycleOnly) return@withLock null
        custody.readMasterSdkOriginal()
    }

    /** Captures and persists the immutable iOS Master SDK original identity once. */
    public suspend fun ensureMasterSdkOriginal(
        capture: suspend (AppId, String) -> LocalMasterSdkOriginalV3,
    ): LocalMasterSdkOriginalV3 {
        gate.withLock {
            check(isOperationalForRuntime()) { "iOS Master is not operational" }
            custody.readMasterSdkOriginal()?.let { return it }
        }
        val expectedAppId = compositionProfile.appId(scope)
        val defaultDeviceName = compositionProfile.deviceName(coordinates.deviceId)
        val captured = capture(expectedAppId, defaultDeviceName)
        return gate.withLock {
            check(isOperationalForRuntime()) { "iOS Master is not operational" }
            custody.readMasterSdkOriginal()?.let { return@withLock it }
            custody.persistMasterSdkOriginal(captured)
            captured
        }
    }

    /**
     * Genuine [LocalMasterRpcTrust] backed by this iOS Master's Room v10 `protected_device_admission`
     * table joined with [IosMasterDevicePairingCustody]. Emits invalidations on every admission change
     * so the running P2pKit `RpcHost` calls `reloadTrustFromStore()` live.
     */
    public fun acquireRpcTrust(): LocalMasterRpcTrust {
        cachedRpcTrust?.let { return it }
        rpcCacheLock.lock()
        try {
            cachedRpcTrust?.let { return it }
            val controller = object : LocalMasterRpcTrustController {
                override val hostClientInvalidations: Flow<Unit> get() = admissionInvalidations

                override suspend fun readCurrent(
                    exactAppId: AppId,
                    expected: Set<PeerFingerprint>?,
                ): Set<PeerFingerprint> {
                    check(exactAppId == compositionProfile.appId(scope) && tryAcquireCustodyLoan()) {
                        "iOS Master RPC trust unavailable"
                    }
                    try {
                        val admissions = gate.withLock {
                            check(isOperationalForRuntime()) { "iOS Master RPC trust unavailable" }
                            room.assertActive()
                            security.originalStore.transaction { tx ->
                                tx.ensureAuthorizationHealthy()
                                tx.readAdmissions(scope)
                            }
                        }
                        val pins = LinkedHashSet<PeerFingerprint>()
                        for (admission in admissions) {
                            if (!admission.admitted || admission.deviceId == coordinates.deviceId) continue
                            val sdk = devicePairings.findApprovedSdkIdentityForDevice(admission.deviceId)
                            if (sdk != null) {
                                if (sdk.appId == exactAppId) pins.add(sdk.fingerprint)
                            } else {
                                admission.publicFingerprint?.takeIf { it.isNotBlank() }?.let { raw ->
                                    runCatching { PeerFingerprint(raw) }.getOrNull()?.let { pins.add(it) }
                                }
                            }
                        }
                        if (expected != null && expected != pins) throw LocalMasterRpcTrustSetChanged()
                        return pins.toSet()
                    } finally {
                        releaseCustodyLoan()
                    }
                }

                override suspend fun readPeerAssociation(
                    exactAppId: AppId,
                    peer: PeerIdentity,
                ): LocalMasterRpcPeerAssociation? {
                    if (exactAppId != compositionProfile.appId(scope) || !tryAcquireCustodyLoan()) return null
                    try {
                        val fingerprint = peer.fingerprint ?: return null
                        val (expectedAdmission, sdkIdentity) =
                            devicePairings.findApprovedSdkIdentityByPeer(exactAppId, peer.peerId, fingerprint)
                                ?: return null
                        val currentAdmission = gate.withLock {
                            if (!isOperationalForRuntime()) return@withLock null
                            room.assertActive()
                            security.originalStore.transaction { tx ->
                                tx.ensureAuthorizationHealthy()
                                tx.readAdmission(scope, expectedAdmission.deviceId)
                            }
                        } ?: return null
                        if (!currentAdmission.admitted ||
                            currentAdmission.publicKeyIdentifier != expectedAdmission.publicKeyIdentifier ||
                            currentAdmission.publicFingerprint != expectedAdmission.publicFingerprint
                        ) {
                            return null
                        }
                        return LocalMasterRpcPeerAssociation(
                            admission = currentAdmission,
                            sdkIdentity = sdkIdentity,
                            ownerRef = rpcRuntimeOwner,
                            currentCheck = { isOperationalForRuntime() },
                            belongsCheck = { original -> original === rpcRuntimeOwner },
                        )
                    } finally {
                        releaseCustodyLoan()
                    }
                }
            }
            return LocalMasterRpcTrust(controller).also { cachedRpcTrust = it }
        } finally {
            rpcCacheLock.unlock()
        }
    }

    /**
     * Binds and returns this operational iOS Master's [LocalMasterRpcPeerRegistration] for
     * [com.ukkera.pos.rpc.LocalRpcMasterSessionIngress], enabling full POS auth, session, catalog,
     * orders, food, purchasing, management, dashboard, and self-registration RPCs over mTLS.
     */
    public fun acquireRpcPeerRegistration(appId: AppId): LocalMasterRpcPeerRegistration {
        rpcCacheLock.lock()
        try {
            check(closing == null && !closed && !denied && isOperationalForRuntime()) {
                "iOS Master is not operational"
            }
            cachedRpcRegistration?.let { return it }
            val bound = rpcPeerRegistry.bind(
                lifetime = rpcRegistrationLifetime,
                trust = acquireRpcTrust(),
                appId = appId,
                client = endpoint,
                principals = security.principalFactory,
            )
            cachedRpcRegistration = bound
            return bound
        } finally {
            rpcCacheLock.unlock()
        }
    }

    private suspend fun buildCeremonyAnchorLocked(): IosMasterCeremonyAnchor {
        room.assertActive()
        val receipt = committedReceipt ?: security.originalStore.transaction { tx ->
            tx.readOriginalInstallationReceipt(scope, coordinates.installationId)
        } ?: error("iOS Master installation receipt missing")
        committedReceipt = receipt
        val binding = room.observeCurrentBindingSuspend()
        val historySeq = binding.historyAnchor.journalEnvelopeCount.coerceAtLeast(1L)
        val historyDigest = sha256(
            "ios-room-v10|${binding.historyAnchor.roomIdentityHash}|${receipt.digest.value}|$historySeq".encodeToByteArray(),
        )
        return IosMasterCeremonyAnchor(
            installationRequestId = receipt.core.originalRequestId,
            installationDefinitionDigest = receipt.core.definitionDigest,
            installationReceiptDigest = receipt.digest,
            installationGenesisDigest = receipt.genesis,
            authorityEpoch = receipt.core.authorityEpoch,
            historySequence = historySeq,
            historyDigest = historyDigest,
        )
    }

    // -------------------------------------------------------------------------
    // Full iOS-as-Master Device Pairing & Admission (Option 2 Parity)
    // -------------------------------------------------------------------------

    public suspend fun prepareSdkBoundDevicePairing(
        requestId: DomainId,
        identity: LocalDevicePairingSdkIdentityV2,
        captureMasterSdk: suspend (AppId, String) -> LocalMasterSdkOriginalV3,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> {
        if (!isOperationalForRuntime()) {
            return LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        val masterSdk = try {
            ensureMasterSdkOriginal(captureMasterSdk)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            runCatching {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "native.database",
                    event = "ios_master_state_uncertain",
                    message = "iOS Master STATE_UNCERTAIN: phase=prepare_sdk_pairing_master_sdk; type=${failure::class.simpleName ?: "Throwable"}",
                )
            }
            return LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        }
        return gate.withLock {
            if (!isOperationalForRuntime()) {
                return@withLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
                )
            }
            try {
                room.assertActive()
                val admission = identity.target.admission
                if (!admission.admitted || admission.scope != scope ||
                    admission.revision != Revision(0L) || admission.deviceId == coordinates.deviceId
                ) {
                    return@withLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.INVALID_INPUT,
                    )
                }
                val census = security.originalStore.transaction { tx ->
                    tx.ensureAuthorizationHealthy()
                    if (tx.readAuthEvent(scope, requestId) != null ||
                        tx.readAdmission(scope, admission.deviceId) != null
                    ) {
                        tx.refuse()
                    }
                    tx.readAdmissions(scope).sortedBy { it.deviceId.value }
                }
                if (census.isEmpty() || census.size >= 256 || census.any {
                        it.deviceId == admission.deviceId ||
                            it.publicKeyIdentifier == admission.publicKeyIdentifier ||
                            it.publicFingerprint == admission.publicFingerprint
                    }
                ) {
                    return@withLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.CONFLICT,
                    )
                }
                val serviceBytes = ProtectedLocalSecurityCodec.encodeAdmission(admission)
                val definition = try {
                    LocalDevicePairingDefinition.captureMasterBound(
                        requestId = requestId,
                        target = identity.target,
                        canonicalServiceAdmission = serviceBytes,
                        retainedAdmissions = census,
                        sdkIdentity = identity,
                        masterSdkOriginal = masterSdk,
                    )
                } finally {
                    serviceBytes.fill(0)
                }
                devicePairings.prepare(definition, buildCeremonyAnchorLocked())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.CONFLICT,
                )
            }
        }
    }

    public suspend fun prepareDeviceReadmissionData(
        requestId: DomainId,
        retiredDeviceId: DomainId,
        identity: LocalDevicePairingSdkIdentityV2,
        mode: LocalDeviceReadmissionModeV1,
    ): LocalCompanyAuthorityResult<LocalDeviceReadmissionDefinitionV1> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        try {
            room.assertActive()
            val previousOrigin = devicePairings.findApprovedOriginForDevice(retiredDeviceId)
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val census = security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                if (tx.readAuthEvent(scope, requestId) != null) tx.refuse()
                tx.readAdmissions(scope).sortedBy { it.deviceId.value }
            }
            val retired = census.singleOrNull { it.deviceId == retiredDeviceId && !it.admitted }
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.CONFLICT,
                )
            LocalCompanyAuthorityResult.Value(
                LocalDeviceReadmissionDefinitionV1.capture(
                    requestId = requestId,
                    mode = mode,
                    previousOriginal = previousOrigin,
                    retiredAdmission = retired,
                    sdkIdentity = identity,
                    retainedAdmissions = census,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.CONFLICT,
            )
        }
    }

    public suspend fun prepareDeviceReadmission(
        requested: LocalDeviceReadmissionDefinitionV1,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        try {
            room.assertActive()
            val definition = LocalDevicePairingDefinition.captureReadmission(requested)
            devicePairings.prepare(definition, buildCeremonyAnchorLocked())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.CONFLICT,
            )
        }
    }

    public suspend fun proveDevicePairingTarget(
        action: LocalDevicePairingAction,
        possession: LocalDevicePairingPossession,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        devicePairings.proveTarget(action, possession)
    }

    public suspend fun retainedDevicePairings(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
        gate.withLock {
            if (!isOperationalForRuntime()) {
                return@withLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
                )
            }
            devicePairings.retained()
        }

    public suspend fun reviewDevicePairing(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        devicePairings.review(originalActionId)
    }

    public suspend fun approveDevicePairing(
        action: LocalDevicePairingAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        val own = headSecret.copyOf()
        headSecret.fill('\u0000')
        return try {
            gate.withLock {
                if (!isOperationalForRuntime()) {
                    return@withLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
                    )
                }
                devicePairings.approve(action, headLogin, own)
            }
        } finally {
            own.fill('\u0000')
        }
    }

    public suspend fun recoverDevicePairingApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        devicePairings.recoverApproval(originalActionId)
    }

    public suspend fun retireKnownUnsignedDevicePairing(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        devicePairings.retireKnownUnsigned(originalActionId)
    }

    public suspend fun recoverUnsignedDevicePairingRetirement(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        devicePairings.recoverUnsignedRetirement(originalActionId)
    }

    public suspend fun admitOriginalDevice(
        approval: LocalDevicePairingApproval,
    ): LocalCredentialAdministrationResult = gate.withLock {
        if (!isOperationalForRuntime()) return@withLock LocalCredentialAdministrationResult.Unavailable
        try {
            room.assertActive()
            val retained = when (val r = devicePairings.recoverApproval(approval.originalActionId)) {
                is LocalCompanyAuthorityResult.Value -> r.value
                is LocalCompanyAuthorityResult.Unavailable -> return@withLock LocalCredentialAdministrationResult.Unavailable
            }
            if (retained.authorityDigest != approval.authorityDigest ||
                retained.requested.definitionDigest != approval.requested.definitionDigest
            ) {
                return@withLock LocalCredentialAdministrationResult.Denied
            }
            val requested = retained.requested
            val admission = requested.admission
            val requestId = requested.request.requestId
            if (!admission.admitted || admission.scope != scope || admission.deviceId == coordinates.deviceId) {
                return@withLock LocalCredentialAdministrationResult.Denied
            }
            val existingEvent = security.originalStore.transaction { tx ->
                tx.readAuthEvent(scope, requestId)
            }
            if (existingEvent != null) {
                return@withLock if (existingEvent.kind == LocalAuthEventKind.DEVICE_ADMITTED &&
                    existingEvent.targetId == admission.deviceId &&
                    existingEvent.contentDigest == requested.request.contentDigest
                ) {
                    devicePairings.markAdmitted(approval.originalActionId, requestId, admission.deviceId, existingEvent.eventId)
                    LocalCredentialAdministrationResult.Applied(existingEvent.eventId)
                } else {
                    LocalCredentialAdministrationResult.Denied
                }
            }
            val moment = MonotonicMoment(bootId, boot.elapsedMillis())
            val event = LocalAuthEvent(
                scope = scope,
                eventId = requestId,
                kind = LocalAuthEventKind.DEVICE_ADMITTED,
                targetId = admission.deviceId,
                operatorId = null,
                sessionId = null,
                accountRevision = null,
                at = moment,
                contentDigest = requested.request.contentDigest,
            )
            val applied = security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                if (tx.readAuthEvent(scope, requestId) != null) return@transaction false
                val previous = tx.readAdmission(scope, admission.deviceId)
                if (previous == null) {
                    if (admission.revision != Revision(0L)) return@transaction false
                    tx.insertAdmission(admission)
                } else {
                    if (previous.admitted || admission.revision != previous.revision.next()) return@transaction false
                    if (!tx.readmitAdmission(previous.revision, admission)) tx.refuse()
                }
                val actors = mutableListOf<ProtectedLocalAccount>()
                tx.forEachAccount(scope) { acct -> actors += acct }
                for (acct in actors) {
                    val key = ThrottleKey(scope, acct.state.actorId, ThrottleDimension.Device(admission.deviceId))
                    if (tx.readThrottle(key) == null) {
                        tx.insertThrottle(PersistentThrottleState(key, Revision(0L), 0, moment, 0L, null))
                    }
                    if (previous != null) {
                        val oldSessions = acct.state.sessions.filter {
                            it.deviceId == admission.deviceId && it.status == SessionStatus.ACTIVE
                        }.map { it.sessionId }.toSet()
                        if (oldSessions.isNotEmpty()) {
                            val next = LocalSessions.revokeSelected(acct.state, oldSessions) as? SessionTransition.Applied
                                ?: tx.refuse()
                            if (!tx.replaceAccount(acct.state.revision, next.state)) tx.refuse()
                        }
                    }
                }
                tx.insertAuthEvent(event)
                true
            }
            if (!applied) return@withLock LocalCredentialAdministrationResult.Denied
            devicePairings.markAdmitted(approval.originalActionId, requestId, admission.deviceId, event.eventId)
            admissionInvalidations.tryEmit(Unit)
            activeComposition?.endpoint?.notifyCommittedChange()
            LocalCredentialAdministrationResult.Applied(event.eventId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCredentialAdministrationResult.Unavailable
        }
    }

    public suspend fun lookupOriginalDeviceAdmission(originalActionId: DomainId): LocalProvisioningStatus =
        gate.withLock {
            if (!isOperationalForRuntime()) return@withLock LocalProvisioningStatus.Unavailable
            try {
                room.assertActive()
                val retained = when (val r = devicePairings.recoverApproval(originalActionId)) {
                    is LocalCompanyAuthorityResult.Value -> r.value
                    is LocalCompanyAuthorityResult.Unavailable -> return@withLock LocalProvisioningStatus.Unavailable
                }
                val req = retained.requested.request
                val event = security.originalStore.transaction { tx ->
                    tx.ensureAuthorizationHealthy()
                    tx.readAuthEvent(scope, req.requestId)
                }
                when {
                    event == null -> LocalProvisioningStatus.NotRecorded
                    event.kind == LocalAuthEventKind.DEVICE_ADMITTED &&
                        event.targetId == req.targetId &&
                        event.contentDigest == req.contentDigest -> LocalProvisioningStatus.Applied(event.eventId)
                    else -> LocalProvisioningStatus.Denied
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                LocalProvisioningStatus.Unavailable
            }
        }

    // -------------------------------------------------------------------------
    // Full iOS-as-Master Employee Enrollment (Option 2 Parity)
    // -------------------------------------------------------------------------

    public suspend fun prepareEmployeeEnrollment(
        requestId: DomainId,
        definition: LocalAccountProvisioning,
        credentialWasProvided: Boolean = true,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        try {
            room.assertActive()
            if (definition.policy.scope != scope || definition.actorId == coordinates.firstActorId) {
                return@withLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.INVALID_INPUT,
                )
            }
            val requested = security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                if (tx.readAuthEvent(scope, requestId) != null ||
                    tx.readProtectedAccount(scope, definition.actorId) != null ||
                    tx.readPolicy(scope, definition.actorId) != null ||
                    tx.readAuthConfiguration(scope, definition.actorId) != null ||
                    tx.resolveLogin(scope, definition.login) != null
                ) {
                    tx.refuse()
                }
                val admissions = tx.readAdmissions(scope).sortedBy { it.deviceId.value }
                val admittedSet = admissions.filter { it.admitted }.map { it.deviceId }.toSet()
                if (admittedSet != definition.admittedDeviceIds) tx.refuse()
                val accounts = mutableSetOf<DomainId>()
                tx.forEachAccount(scope) { acct -> accounts.add(acct.state.actorId) }
                if (accounts.size >= 4096 || definition.actorId in accounts) tx.refuse()
                val policyBytes = LocalEffectivePolicyCodec.encodePolicy(definition.policy)
                val configBytes = LocalAuthenticationCodec.encodeConfiguration(
                    LocalAuthConfiguration(scope, definition.actorId, Revision(0L), definition.login, definition.tokenPolicy),
                )
                try {
                    LocalEmployeeEnrollmentDefinition.capture(
                        requestId = requestId,
                        definition = definition,
                        credentialWasProvided = credentialWasProvided,
                        canonicalPolicy = policyBytes,
                        canonicalConfiguration = configBytes,
                        retainedAdmissions = admissions,
                    )
                } finally {
                    policyBytes.fill(0)
                    configBytes.fill(0)
                }
            }
            employeeEnrollments.prepare(requested, buildCeremonyAnchorLocked())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.CONFLICT,
            )
        }
    }

    public suspend fun approveEmployeeEnrollment(
        action: LocalEmployeeEnrollmentAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> {
        val own = headSecret.copyOf()
        headSecret.fill('\u0000')
        return try {
            gate.withLock {
                if (!isOperationalForRuntime()) {
                    return@withLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
                    )
                }
                employeeEnrollments.approve(action, headLogin, own)
            }
        } finally {
            own.fill('\u0000')
        }
    }

    public suspend fun recoverEmployeeEnrollmentApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        employeeEnrollments.recoverApproval(originalActionId)
    }

    public suspend fun recoverEmployeeEnrollmentConnection(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        employeeEnrollments.recoverConnection(originalActionId)
    }

    public suspend fun reviewEmployeeEnrollment(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        employeeEnrollments.review(originalActionId)
    }

    public suspend fun retainedEmployeeEnrollments(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
        gate.withLock {
            if (!isOperationalForRuntime()) {
                return@withLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
                )
            }
            employeeEnrollments.retained()
        }

    public suspend fun enrollApprovedEmployee(
        originalRequestId: DomainId,
        password: CharArray,
    ): LocalCredentialAdministrationResult {
        val own = password.copyOf()
        password.fill('\u0000')
        if (!tryAcquireCustodyLoan()) {
            own.fill('\u0000')
            return LocalCredentialAdministrationResult.Unavailable
        }
        return try {
            if (!isOperationalForRuntime()) return LocalCredentialAdministrationResult.Unavailable
            if (own.size !in 4..1024) return LocalCredentialAdministrationResult.Denied
            val approvedReceipt = gate.withLock {
                if (!isOperationalForRuntime()) return@withLock null
                employeeEnrollments.findApprovedByRequestId(originalRequestId)
            } ?: run {
                val existing = lookupEmployeeEnrollment(originalRequestId)
                return when (existing) {
                    is LocalProvisioningStatus.Applied -> LocalCredentialAdministrationResult.Applied(existing.eventId)
                    LocalProvisioningStatus.NotRecorded, LocalProvisioningStatus.Denied -> LocalCredentialAdministrationResult.Denied
                    LocalProvisioningStatus.Busy -> LocalCredentialAdministrationResult.Busy
                    LocalProvisioningStatus.StorageUncertain -> LocalCredentialAdministrationResult.StorageUncertain
                    LocalProvisioningStatus.Unavailable -> LocalCredentialAdministrationResult.Unavailable
                }
            }
            val requested = approvedReceipt.requested
            val def = requested.definition
            val credentialBinding = CredentialBinding(scope, def.actorId, Revision(0L))
            val passwordHasher = IosLocalPasswordHasher(
                pepper = custody.pepperKey.asDeviceProtectedPepper(ProtectedPepperReference(coordinates.pepperKeyId)),
                entropy = IosLocalAuthenticationEntropy,
            )
            val passwordRecord = when (val hashed = passwordHasher.create(
                own,
                credentialBinding,
                ProtectedPepperReference(coordinates.pepperKeyId),
            )) {
                is PasswordHashingResult.Created -> hashed.record
                is PasswordHashingResult.Unavailable -> return LocalCredentialAdministrationResult.Unavailable
            }
            gate.withLock {
                if (!isOperationalForRuntime()) return@withLock LocalCredentialAdministrationResult.Unavailable
                room.assertActive()
                val now = MonotonicMoment(bootId, boot.elapsedMillis())
                val applied = security.originalStore.transaction { tx ->
                    tx.ensureAuthorizationHealthy()
                    if (tx.readAuthEvent(scope, originalRequestId) != null ||
                        tx.readProtectedAccount(scope, def.actorId) != null ||
                        tx.resolveLogin(scope, def.login) != null
                    ) {
                        return@transaction false
                    }
                    val admissions = tx.readAdmissions(scope).sortedBy { it.deviceId.value }
                    val admitted = admissions.filter { it.admitted }.map { it.deviceId }.toSet()
                    if (admitted != def.admittedDeviceIds) return@transaction false
                    val seed = RuntimeEmployeeCreationSeed.companyHead(
                        request = requested.request,
                        definition = def,
                        credential = passwordRecord,
                        at = now,
                        admissions = admissions,
                    )
                    tx.insertAccount(seed.account)
                    tx.insertPolicy(seed.policy)
                    tx.insertAuthConfiguration(seed.configuration)
                    for (throttle in seed.throttles) tx.insertThrottle(throttle)
                    tx.insertAuthEvent(seed.event)
                    true
                }
                if (applied) {
                    employeeEnrollments.markConsumed(
                        originalActionId = approvedReceipt.originalActionId,
                        originalRequestId = originalRequestId,
                        actorId = def.actorId,
                        eventId = originalRequestId,
                    )
                    activeComposition?.endpoint?.notifyCommittedChange()
                    LocalCredentialAdministrationResult.Applied(originalRequestId)
                } else {
                    employeeEnrollments.markRejected(
                        originalActionId = approvedReceipt.originalActionId,
                        originalRequestId = originalRequestId,
                        actorId = def.actorId,
                    )
                    LocalCredentialAdministrationResult.Denied
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCredentialAdministrationResult.Unavailable
        } finally {
            own.fill('\u0000')
            releaseCustodyLoan()
        }
    }

    public suspend fun lookupEmployeeEnrollment(originalRequestId: DomainId): LocalProvisioningStatus =
        gate.withLock {
            if (!isOperationalForRuntime()) return@withLock LocalProvisioningStatus.Unavailable
            try {
                room.assertActive()
                val (receipt, phase) = employeeEnrollments.findAnyByRequestId(originalRequestId)
                    ?: return@withLock LocalProvisioningStatus.Unavailable
                val req = receipt.requested.request
                val event = security.originalStore.transaction { tx ->
                    tx.ensureAuthorizationHealthy()
                    tx.readAuthEvent(scope, originalRequestId)
                }
                when {
                    event == null && phase == LocalEmployeeEnrollmentPhase.REJECTED -> LocalProvisioningStatus.NotRecorded
                    event == null -> LocalProvisioningStatus.NotRecorded
                    event.kind == LocalAuthEventKind.ACCOUNT_PROVISIONED &&
                        event.targetId == req.targetId &&
                        event.contentDigest == req.contentDigest -> LocalProvisioningStatus.Applied(event.eventId)
                    else -> LocalProvisioningStatus.Denied
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                LocalProvisioningStatus.Unavailable
            }
        }

    public suspend fun enrolledEmployeeJournalMeta(originalRequestId: DomainId): IosEnrolledEmployeeJournalMeta? =
        gate.withLock {
            if (!isOperationalForRuntime()) return@withLock null
            employeeEnrollments.journalMetaForConsumedRequest(originalRequestId)
        }

    public suspend fun markEmployeeJournalEnrollmentStarted(originalRequestId: DomainId): Boolean =
        gate.withLock {
            if (!isOperationalForRuntime()) return@withLock false
            employeeEnrollments.markJournalEnrollmentStarted(originalRequestId)
        }

    // -------------------------------------------------------------------------
    // Full iOS-as-Master Employee Policy Activation (Option 2 Parity)
    // -------------------------------------------------------------------------

    public suspend fun prepareEmployeePolicy(
        requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        try {
            room.assertActive()
            if (nextPolicy.scope != scope || nextPolicy.revision.value <= 0L) {
                return@withLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.INVALID_INPUT,
                )
            }
            val requested = security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                if (tx.readAuthEvent(scope, requestId) != null) tx.refuse()
                val account = tx.readProtectedAccount(scope, nextPolicy.actorId) ?: tx.refuse()
                val previous = tx.readPolicy(scope, nextPolicy.actorId) ?: tx.refuse()
                if (previous.revision.value == Long.MAX_VALUE || previous.revision.next() != nextPolicy.revision) {
                    tx.refuse()
                }
                if (account.state.sessions.count { it.status == SessionStatus.ACTIVE } >
                    nextPolicy.sessionPolicy.maximumConcurrentSessions &&
                    LocalSessions.revokeAll(account.state) !is SessionTransition.Applied
                ) {
                    tx.refuse()
                }
                val policyBytes = LocalEffectivePolicyCodec.encodePolicy(nextPolicy)
                try {
                    LocalEmployeePolicyActivationDefinition.capture(requestId, nextPolicy, policyBytes)
                } finally {
                    policyBytes.fill(0)
                }
            }
            employeePolicies.prepare(requested, buildCeremonyAnchorLocked())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.CONFLICT,
            )
        }
    }

    public suspend fun approveEmployeePolicy(
        action: LocalEmployeePolicyActivationAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
        val own = headSecret.copyOf()
        headSecret.fill('\u0000')
        return try {
            gate.withLock {
                if (!isOperationalForRuntime()) {
                    return@withLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
                    )
                }
                employeePolicies.approve(action, headLogin, own)
            }
        } finally {
            own.fill('\u0000')
        }
    }

    public suspend fun reviewEmployeePolicy(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        employeePolicies.review(originalActionId)
    }

    public suspend fun recoverEmployeePolicyApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        employeePolicies.recoverApproval(originalActionId)
    }

    public suspend fun recoverEmployeePolicyConnection(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> = gate.withLock {
        if (!isOperationalForRuntime()) {
            return@withLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        employeePolicies.recoverConnection(originalActionId)
    }

    public suspend fun retainedEmployeePolicies(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
        gate.withLock {
            if (!isOperationalForRuntime()) {
                return@withLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
                )
            }
            employeePolicies.retained()
        }

    public suspend fun activateEmployeePolicy(
        approval: LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalCredentialAdministrationResult = gate.withLock {
        if (!isOperationalForRuntime()) return@withLock LocalCredentialAdministrationResult.Unavailable
        try {
            room.assertActive()
            val requestId = approval.requested.request.requestId
            val policyBytes = LocalEffectivePolicyCodec.encodePolicy(nextPolicy)
            val expectedDef = try {
                LocalEmployeePolicyActivationDefinition.capture(requestId, nextPolicy, policyBytes)
            } finally {
                policyBytes.fill(0)
            }
            if (expectedDef.definitionDigest != approval.requested.definitionDigest) {
                return@withLock LocalCredentialAdministrationResult.Denied
            }
            val retained = when (val r = employeePolicies.recoverApproval(approval.originalActionId)) {
                is LocalCompanyAuthorityResult.Value -> r.value
                is LocalCompanyAuthorityResult.Unavailable -> return@withLock LocalCredentialAdministrationResult.Unavailable
            }
            if (retained.authorityDigest != approval.authorityDigest ||
                retained.requested.definitionDigest != expectedDef.definitionDigest
            ) {
                return@withLock LocalCredentialAdministrationResult.Denied
            }
            val now = MonotonicMoment(bootId, boot.elapsedMillis())
            val applied = security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                if (tx.readAuthEvent(scope, requestId) != null) return@transaction false
                val account = tx.readProtectedAccount(scope, nextPolicy.actorId) ?: return@transaction false
                val previous = tx.readPolicy(scope, nextPolicy.actorId) ?: return@transaction false
                if (previous.revision.value == Long.MAX_VALUE || previous.revision.next() != nextPolicy.revision) {
                    return@transaction false
                }
                var state = account.state
                val revokeSessions = state.sessions.count { it.status == SessionStatus.ACTIVE } >
                    nextPolicy.sessionPolicy.maximumConcurrentSessions
                if (revokeSessions) {
                    val revoked = LocalSessions.revokeAll(state) as? SessionTransition.Applied ?: tx.refuse()
                    state = revoked.state
                }
                val event = LocalAuthEvent(
                    scope = scope,
                    eventId = requestId,
                    kind = LocalAuthEventKind.POLICY_ACTIVATED,
                    targetId = nextPolicy.actorId,
                    operatorId = null,
                    sessionId = null,
                    accountRevision = state.revision,
                    at = now,
                    contentDigest = retained.requested.request.contentDigest,
                )
                if (!tx.replacePolicy(previous.revision, nextPolicy)) tx.refuse()
                if (revokeSessions && !tx.replaceAccount(account.state.revision, state)) tx.refuse()
                tx.insertAuthEvent(event)
                true
            }
            if (applied) {
                employeePolicies.markConsumed(approval.originalActionId, requestId, nextPolicy.actorId, requestId)
                activeComposition?.endpoint?.notifyCommittedChange()
                LocalCredentialAdministrationResult.Applied(requestId)
            } else {
                employeePolicies.markRejected(approval.originalActionId, requestId, nextPolicy.actorId)
                LocalCredentialAdministrationResult.Denied
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCredentialAdministrationResult.Unavailable
        }
    }

    public suspend fun lookupEmployeePolicy(
        approval: LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalProvisioningStatus = gate.withLock {
        if (!isOperationalForRuntime()) return@withLock LocalProvisioningStatus.Unavailable
        try {
            room.assertActive()
            val req = approval.requested.request
            val policyBytes = LocalEffectivePolicyCodec.encodePolicy(nextPolicy)
            val expectedDef = try {
                LocalEmployeePolicyActivationDefinition.capture(req.requestId, nextPolicy, policyBytes)
            } finally {
                policyBytes.fill(0)
            }
            if (expectedDef.definitionDigest != approval.requested.definitionDigest) {
                return@withLock LocalProvisioningStatus.Denied
            }
            val event = security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                tx.readAuthEvent(scope, req.requestId)
            }
            when {
                event == null -> LocalProvisioningStatus.NotRecorded
                event.kind == LocalAuthEventKind.POLICY_ACTIVATED &&
                    event.targetId == req.targetId &&
                    event.contentDigest == req.contentDigest -> LocalProvisioningStatus.Applied(event.eventId)
                else -> LocalProvisioningStatus.Denied
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalProvisioningStatus.Unavailable
        }
    }

    /**
     * Consistent full-state SQLite snapshot via `VACUUM INTO` under this Master's writer gate,
     * paired with the exact Room binding & history anchor at that cut. DATA only; null when
     * not operational, closing, or busy.
     */
    public suspend fun captureFullStateSnapshot(destinationPath: String): LocalMasterStateCapture? {
        if (destinationPath.isBlank() || !destinationPath.startsWith("/") ||
            destinationPath.split('/').any { it == ".." } ||
            destinationPath.any { it == '\'' || it == '\u0000' || it.isISOControl() }
        ) return null
        if (!gate.tryLock()) return null
        return try {
            if (closed || denied || lifecycleOnly || modeFlow.value != LocalMasterLifecycleMode.OPERATIONAL) {
                return null
            }
            val binding = room.captureFullStateSnapshotWithAnchor(destinationPath)
            val anchor = binding.historyAnchor
            val historyDigest = anchor.latestEnvelopeHash
                ?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
                ?: sha256("ios-history-anchor|${coordinates.installationId.value}|${anchor.roomIdentityHash}".encodeToByteArray()).value
            LocalMasterStateCapture(
                scope = coordinates.scope,
                installationId = coordinates.installationId,
                schemaVersion = anchor.schemaVersion,
                roomIdentityHash = anchor.roomIdentityHash,
                historyGeneration = anchor.journalEnvelopeCount,
                historyRecordDigest = PayloadDigest(historyDigest),
            )
        } finally {
            gate.unlock()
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
        if (!gate.tryLock()) return null
        return try {
            if (closed || denied || lifecycleOnly || modeFlow.value != LocalMasterLifecycleMode.OPERATIONAL) {
                return null
            }
            room.assertActive()
            val binding = room.observeCurrentBindingSuspend()
            val authority = binding.historyAnchor.branchAuthorities.singleOrNull()?.let { a ->
                AuthorityIdentity(
                    assignmentId = DomainId(a.assignmentId),
                    deviceId = DomainId(a.deviceId),
                    epoch = Revision(a.epoch),
                )
            } ?: return null
            LocalMasterCompactionSupportV1.inspectStatus(
                database = room.database,
                scope = coordinates.scope,
                authority = authority,
                installationId = coordinates.installationId,
                now = now,
                alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
                policy = policy,
            )
        } finally {
            gate.unlock()
        }
    }

    /**
     * Non-blocking idle backup-gated 90-day compaction execution (#730 / Decision #6).
     */
    public suspend fun executeBackupGatedCompaction(
        now: com.ukkera.pos.types.UtcInstant,
        backupCoverage: LocalVerifiedBackupCoverageV1?,
        verifier: com.ukkera.pos.recovery.RecoveryEvidenceVerifier,
        archiveSegmentSink: LocalCompactedArchiveSinkV1?,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): LocalMasterCompactionOutcomeV1 {
        if (closed || denied || lifecycleOnly || modeFlow.value != LocalMasterLifecycleMode.OPERATIONAL) {
            return LocalMasterCompactionOutcomeV1.Unavailable
        }
        if (!gate.tryLock()) return LocalMasterCompactionOutcomeV1.Busy
        return try {
            if (closed || denied || lifecycleOnly || modeFlow.value != LocalMasterLifecycleMode.OPERATIONAL) {
                return LocalMasterCompactionOutcomeV1.Unavailable
            }
            room.assertActive()
            val binding = room.observeCurrentBindingSuspend()
            val authority = binding.historyAnchor.branchAuthorities.singleOrNull()?.let { a ->
                AuthorityIdentity(
                    assignmentId = DomainId(a.assignmentId),
                    deviceId = DomainId(a.deviceId),
                    epoch = Revision(a.epoch),
                )
            } ?: return LocalMasterCompactionOutcomeV1.Unavailable
            LocalMasterCompactionSupportV1.executeBackupGated(
                database = room.database,
                scope = coordinates.scope,
                authority = authority,
                installationId = coordinates.installationId,
                now = now,
                backupCoverage = backupCoverage,
                verifier = verifier,
                archiveSegmentSink = archiveSegmentSink,
                alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
                policy = policy,
            )
        } finally {
            gate.unlock()
        }
    }

    public fun denyNewWork() {
        rpcCacheLock.lock()
        try {
            denied = true
        } finally {
            rpcCacheLock.unlock()
        }
        runCatching { custody.denyNewCeremonies() }
        runCatching { activeComposition?.endpoint?.stopAccepting() }
    }

    public suspend fun quiesceAndClose(): Boolean = withContext(NonCancellable) {
        // Deny new work before acquiring gate so concurrent operational calls short-circuit.
        // Exactly one physical close is issued for this service; subsequent callers join the
        // same single-shot CompletableDeferred without re-entering teardown.
        denied = true
        var custodyDrain: CompletableDeferred<Unit>? = null
        val (completion, startClose, currentEndpoint) = gate.withLock {
            val existing = closing
            if (existing != null) {
                Triple(existing, false, null as LocalMasterEndpoint?)
            } else {
                val deferred = CompletableDeferred<Boolean>()
                // Strict lock order: gate -> rpcCacheLock / custodyLoanLock. Synchronizing
                // closing/denied under rpcCacheLock guarantees any concurrent
                // acquireRpcPeerRegistration() either finishes binding before retireAll() runs
                // or sees closing != null / denied.
                rpcCacheLock.lock()
                try {
                    denied = true
                    closing = deferred
                } finally {
                    rpcCacheLock.unlock()
                }
                custodyLoanLock.lock()
                try {
                    closingCustody = true
                    if (activeCustodyLoans > 0) {
                        custodyDrain = CompletableDeferred<Unit>().also { custodyLoansDrained = it }
                    }
                } finally {
                    custodyLoanLock.unlock()
                }
                modeFlow.value = LocalMasterLifecycleMode.CLOSING
                Triple(deferred, true, activeComposition?.endpoint)
            }
        }
        if (!startClose) return@withContext completion.await()

        // Execute all quiescence, RPC cleanup, Room WAL checkpoint/close, and custody teardown
        // OUTSIDE gate so in-flight RPC trust callbacks or endpoint workers requiring gate can
        // never AB-BA deadlock with quiesceAndClose().
        var firstError: Throwable? = null
        fun step(block: () -> Unit) {
            try { block() } catch (t: Throwable) {
                val existing = firstError
                if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
            }
        }
        suspend fun suspendStep(block: suspend () -> Unit) {
            try { block() } catch (t: Throwable) {
                val existing = firstError
                if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
            }
        }
        step { custody.denyNewCeremonies() }
        step { rpcPeerRegistry.retireAll() }
        step { currentEndpoint?.stopAccepting() }
        suspendStep { currentEndpoint?.awaitQuiescence() }
        suspendStep { rpcPeerRegistry.awaitCleanup() }
        suspendStep { custodyDrain?.await() }
        step { rpcCleanupScope.cancel() }
        suspendStep { room.closeSuspend() }
        step { custody.close() }
        val error = firstError
        if (error == null) {
            closed = true
            modeFlow.value = LocalMasterLifecycleMode.CLOSED
            completion.complete(true)
        } else {
            modeFlow.value = LocalMasterLifecycleMode.UNRESOLVED
            runCatching {
                com.ukkera.pos.diagnostics.PosDiag.fatal(
                    component = "native.database",
                    event = "ios_master_unresolved",
                    message = "iOS Master entered UNRESOLVED: phase=quiesce_and_close_failed; type=${error::class.simpleName ?: "Throwable"}",
                )
            }
            completion.complete(false)
        }
        completion.await()
    }

    override fun toString(): String = "IosSelfOwnedMasterService([REDACTED])"

    public companion object {
        public suspend fun open(
            context: SelfOwnedLocalSecurityContext,
            handlers: List<MasterCommandHandler>,
            readHandlers: List<MasterReadHandler>,
            physicalRecordingGate: PhysicalRecordingExecutionGate = UnavailablePhysicalRecordingExecutionGate,
            nativeOriginalImports: List<NativeOriginalImportInterpreter> = emptyList(),
            stockProjection: StockCanonicalProjectionV2? = null,
            nativeBusinessPublicationTrust: com.ukkera.pos.security.NativeCompanyPublicationTrust? = null,
            lifecycleOnly: Boolean = false,
            pauseBeforeExplicitAck: Boolean = false,
            dispatcher: CoroutineDispatcher = Dispatchers.IO,
        ): IosSelfOwnedMasterOpenResult {
            val custody = IosSelfOwnedInstallationOwner.claimIosTargetCustody(context)
                ?: return IosSelfOwnedMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            var room: IosSelfOwnedMasterRoom? = null
            try {
                val openedRoom = IosSelfOwnedMasterRoom.openOrCreateForCustody(
                    custody = custody,
                    allowCreate = !lifecycleOnly,
                )
                room = openedRoom
                val c = custody.coordinates
                val boot = IosOriginalBootSession.observe()
                val bootId = DomainId.random()
                val issuerContextId = DomainId.random()
                val serviceIncarnationId = DomainId.random()
                val peerLock = NSRecursiveLock()
                val dynamicPeers = mutableMapOf<DomainId, LocalAuthenticatedPeer>()
                val runtimeState = object {
                    @Volatile var active: Boolean = true
                    @Volatile var authority: AuthorityIdentity? = null
                    @Volatile var service: IosSelfOwnedMasterService? = null
                }
                val targetFingerprint = sha256(custody.targetSigningKey.uncompressedPublicPoint()).value
                val localPeer = LocalAuthenticatedPeer(
                    connectionId = DomainId.random(),
                    scope = c.scope,
                    deviceId = c.deviceId,
                    publicKeyIdentifier = c.targetSigningKeyId.value,
                    publicFingerprint = targetFingerprint,
                    currentLifetime = { runtimeState.active && runCatching { openedRoom.assertActive(); true }.getOrDefault(false) },
                )
                val peerSource = LocalAuthenticatedPeerSource { id ->
                    if (id == localPeer.connectionId) localPeer
                    else runtimeState.service?.captureRpcPeer(id) ?: run {
                        peerLock.lock()
                        try { dynamicPeers[id] } finally { peerLock.unlock() }
                    }
                }
                val protection = IosDeviceProtectedLocalStorage(
                    expectedReference = ProtectedStorageKeyReference(c.storageKeyId),
                    storageKey = custody.storageKey,
                    requireCurrentLifetime = { runtimeState.active && runCatching { openedRoom.assertActive(); true }.getOrDefault(false) },
                )
                val passwords = IosLocalPasswordHasher(
                    pepper = custody.pepperKey.asDeviceProtectedPepper(ProtectedPepperReference(c.pepperKeyId)),
                    entropy = IosLocalAuthenticationEntropy,
                )
                val authEnvironment = LocalAuthenticationEnvironment {
                    LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, boot.elapsedMillis()))
                }
                val admissionInvalidations = MutableSharedFlow<Unit>(
                    extraBufferCapacity = 1,
                    onBufferOverflow = BufferOverflow.DROP_OLDEST,
                )
                val rpcSessionFence = LocalMasterRpcSessionFence(
                    onAdmissionInvalidation = { admissionInvalidations.tryEmit(Unit) },
                    maxSessions = 512,
                )
                val securityDeps = LocalMasterSecurityDependencies(
                    protection = protection,
                    storageKey = ProtectedStorageKeyReference(c.storageKeyId),
                    passwords = passwords,
                    pepperReference = ProtectedPepperReference(c.pepperKeyId),
                    entropy = IosLocalAuthenticationEntropy,
                    environment = authEnvironment,
                    peers = peerSource,
                    maximumConcurrentAuthentication = 256,
                )
                val bootstrapSecurity = LocalMasterSecurity(openedRoom.database, c.scope, securityDeps, rpcSessionFence)
                val existingReceipt = bootstrapSecurity.originalStore.transaction { tx ->
                    tx.readOriginalInstallationReceipt(c.scope, c.installationId)
                }
                val initialAuthority = existingReceipt?.let {
                    AuthorityIdentity(c.assignmentId, c.deviceId, it.core.authorityEpoch)
                }
                runtimeState.authority = initialAuthority
                val modeFlow = MutableStateFlow(LocalMasterLifecycleMode.ALLOCATION_ONLY)
                val runtimeVerifier: MasterRuntimeVerifier = if (lifecycleOnly) {
                    UnqualifiedMasterRuntime
                } else {
                    object : MasterRuntimeVerifier {
                        override suspend fun writer(observation: BranchObservation): RuntimeVerification {
                            val current = runtimeState.service ?: return RuntimeVerification.UNAVAILABLE
                            val expectedAuthority = runtimeState.authority ?: return RuntimeVerification.UNAVAILABLE
                            if (!runtimeState.active || !current.isOperationalForRuntime()) return RuntimeVerification.UNAVAILABLE
                            if (observation.scope != c.scope || observation.authority != expectedAuthority) {
                                return RuntimeVerification.UNAVAILABLE
                            }
                            val custodyOk = runCatching {
                                openedRoom.assertActive()
                                custody.assertContinuity()
                                true
                            }.getOrDefault(false)
                            return if (custodyOk) RuntimeVerification.VERIFIED else RuntimeVerification.UNAVAILABLE
                        }

                        override suspend fun absentOperation(
                            observation: BranchObservation,
                            identity: OperationIdentity,
                        ): RuntimeVerification {
                            if (writer(observation) != RuntimeVerification.VERIFIED || identity.branchId != c.scope.branchId) {
                                return RuntimeVerification.UNAVAILABLE
                            }
                            val scopeKey = observation.scope.storageKey()
                            val opId = identity.operationId.value
                            val dao = openedRoom.database.facts()
                            if (dao.operation(scopeKey, opId) != null || dao.retainedJournal(scopeKey, opId) != null) {
                                return RuntimeVerification.REFUSED
                            }
                            return RuntimeVerification.VERIFIED
                        }

                        override suspend fun reservableOperation(
                            observation: BranchObservation,
                            operationId: OperationId,
                            actorId: DomainId,
                        ): RuntimeVerification {
                            if (writer(observation) != RuntimeVerification.VERIFIED) {
                                return RuntimeVerification.UNAVAILABLE
                            }
                            val scopeKey = observation.scope.storageKey()
                            val opId = operationId.value
                            val dao = openedRoom.database.facts()
                            if (dao.operation(scopeKey, opId) != null ||
                                dao.retainedJournal(scopeKey, opId) != null ||
                                dao.aggregate(scopeKey, ReservedOperations.KIND, opId) != null
                            ) {
                                return RuntimeVerification.REFUSED
                            }
                            return RuntimeVerification.VERIFIED
                        }
                    }
                }
                val compositionFactory: (AuthorityIdentity) -> RoomLocalMasterComposition = { resolvedAuthority ->
                    RoomLocalMasterComposition(
                        database = openedRoom.database,
                        scope = c.scope,
                        authority = resolvedAuthority,
                        handlers = if (lifecycleOnly) emptyList() else handlers,
                        readHandlers = if (lifecycleOnly) emptyList() else readHandlers,
                        security = securityDeps,
                        runtime = runtimeVerifier,
                        clock = { UtcInstant(Clock.System.now()) },
                        retirement = { _ ->
                            runtimeState.active = false
                            modeFlow.value = LocalMasterLifecycleMode.UNRESOLVED
                            runCatching { custody.denyNewCeremonies() }
                            runtimeState.service?.onEndpointRetired()
                        },
                        watchdogDispatcher = Dispatchers.Default,
                        dispatcher = dispatcher,
                        workers = 8,
                        maximumQueuedRequests = 512,
                        maximumRequestMillis = 60_000L,
                        physicalRecordingGate = if (lifecycleOnly) UnavailablePhysicalRecordingExecutionGate else physicalRecordingGate,
                        nativeOriginalImports = if (lifecycleOnly) emptyList() else nativeOriginalImports,
                        stockProjection = if (lifecycleOnly) null else stockProjection,
                        rpcSessionFence = rpcSessionFence,
                        nativeBusinessPublicationTrust = if (lifecycleOnly) null else nativeBusinessPublicationTrust,
                    )
                }
                val initialComposition = initialAuthority?.let(compositionFactory)
                val initialSecurity = initialComposition?.masterSecurity ?: bootstrapSecurity
                val initialLifecycleService = RoomLocalMasterLifecycleService(
                    scope = c.scope,
                    coordinates = c,
                    store = initialSecurity.originalStore,
                    source = initialSecurity.originalSource,
                    peers = initialSecurity.originalPeers,
                    principals = initialSecurity.principalFactory,
                )

                val existingAck = custody.readRecordedExplicitAcknowledgement()
                modeFlow.value = when {
                    existingReceipt == null -> LocalMasterLifecycleMode.ALLOCATION_ONLY
                    existingAck == null -> LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING
                    else -> {
                        check(existingAck.receipt.copyWireBytes().contentEquals(existingReceipt.copyWireBytes())) {
                            "iOS persisted explicit ACK does not match Room receipt on reopen"
                        }
                        if (lifecycleOnly) LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD
                        else LocalMasterLifecycleMode.OPERATIONAL
                    }
                }
                val service = IosSelfOwnedMasterService(
                    custody = custody,
                    room = openedRoom,
                    serviceIncarnationId = serviceIncarnationId,
                    localPeer = localPeer,
                    context = context,
                    compositionFactory = compositionFactory,
                    runtimeAuthoritySink = { resolvedAuthority -> runtimeState.authority = resolvedAuthority },
                    initialComposition = initialComposition,
                    initialSecurity = initialSecurity,
                    initialLifecycleService = initialLifecycleService,
                    boot = boot,
                    bootId = bootId,
                    issuerContextId = issuerContextId,
                    authEnvironment = authEnvironment,
                    rpcSessionFence = rpcSessionFence,
                    admissionInvalidations = admissionInvalidations,
                    peerLock = peerLock,
                    dynamicPeers = dynamicPeers,
                    lifecycleOnly = lifecycleOnly,
                    pauseBeforeExplicitAck = pauseBeforeExplicitAck,
                    modeFlow = modeFlow,
                    initialReceipt = existingReceipt,
                )
                runtimeState.service = service
                if (!runtimeState.active) service.onEndpointRetired()
                service.bindLocalDisplayDeliveryIfOperational()
                return IosSelfOwnedMasterOpenResult.Opened(service)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    runCatching { room?.closeSuspend() }
                    runCatching { custody.close() }
                }
                throw cancelled
            } catch (failure: Throwable) {
                runCatching {
                    com.ukkera.pos.diagnostics.PosDiag.fatal(
                        component = "native.database",
                        event = "ios_master_state_uncertain",
                        message = "iOS Master open STATE_UNCERTAIN: phase=service_open_failed; type=${failure::class.simpleName ?: "Throwable"}",
                    )
                }
                withContext(NonCancellable) {
                    runCatching { room?.closeSuspend() }
                    runCatching { custody.close() }
                }
                return IosSelfOwnedMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }

        /** Existing-only receipt recovery over [IosSelfOwnedMasterRoom] + [IosOriginalTargetCustody] (#447). */
        public suspend fun attachOriginalReceipt(
            context: SelfOwnedLocalSecurityContext,
        ): LocalMasterInstallationReceiptOpenResult {
            val custody = IosSelfOwnedInstallationOwner.claimIosTargetCustody(context)
                ?: return LocalMasterInstallationReceiptOpenResult.Unresolved
            val gate = Mutex()
            var denied = false
            var closed = false
            val client = object : LocalMasterInstallationReceiptClient {
                override suspend fun recoverOriginalReceipt(): OriginalInstallationReceiptResult = gate.withLock {
                    if (denied || closed) return@withLock OriginalInstallationReceiptResult.Unresolved
                    var room: IosSelfOwnedMasterRoom? = null
                    try {
                        val opened = IosSelfOwnedMasterRoom.openOrCreateForCustody(custody, allowCreate = false)
                        room = opened
                        val c = custody.coordinates
                        val protection = IosDeviceProtectedLocalStorage(
                            expectedReference = ProtectedStorageKeyReference(c.storageKeyId),
                            storageKey = custody.storageKey,
                            requireCurrentLifetime = { !denied && !closed && runCatching { opened.assertActive(); true }.getOrDefault(false) },
                        )
                        val store = RoomLocalSecurityStore(
                            database = opened.database,
                            protection = protection,
                            keyReference = ProtectedStorageKeyReference(c.storageKeyId),
                        )
                        val receipt = store.transaction { tx ->
                            tx.readOriginalInstallationReceipt(c.scope, c.installationId)
                        } ?: return@withLock OriginalInstallationReceiptResult.Unresolved
                        val ack = custody.readRecordedExplicitAcknowledgement()
                        if (ack != null) {
                            check(ack.receipt.copyWireBytes().contentEquals(receipt.copyWireBytes())) {
                                "iOS receipt recovery disagrees with explicit native ACK"
                            }
                        }
                        opened.closeSuspend()
                        room = null
                        OriginalInstallationReceiptResult.Found(receipt)
                    } catch (cancelled: CancellationException) {
                        withContext(NonCancellable) { runCatching { room?.closeSuspend() } }
                        throw cancelled
                    } catch (_: Throwable) {
                        withContext(NonCancellable) { runCatching { room?.closeSuspend() } }
                        OriginalInstallationReceiptResult.Unresolved
                    }
                }
            }
            return LocalMasterInstallationReceiptOpenResult.Opened(
                client = client,
                denyReadsFn = { denied = true },
                closeOwnerFn = {
                    gate.withLock {
                        if (!closed) {
                            denied = true
                            custody.close()
                            closed = true
                        }
                    }
                },
            )
        }
    }
}

private fun sameIosAllocationCoordinates(
    a: SelfOwnedAllocationCoordinatesV1,
    b: SelfOwnedAllocationCoordinatesV1,
): Boolean = a.allocationId == b.allocationId &&
    a.scope == b.scope &&
    a.installationId == b.installationId &&
    a.assignmentId == b.assignmentId &&
    a.deviceId == b.deviceId &&
    a.storageInstanceId == b.storageInstanceId &&
    a.storageKeyId == b.storageKeyId &&
    a.pepperKeyId == b.pepperKeyId &&
    a.targetSigningKeyId == b.targetSigningKeyId &&
    a.firstActorId == b.firstActorId
