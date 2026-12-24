package com.ukkera.pos.database

import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CredentialBinding
import com.ukkera.pos.security.IosDeviceProtectedLocalStorage
import com.ukkera.pos.security.IosLocalAuthenticationEntropy
import com.ukkera.pos.security.IosLocalPasswordHasher
import com.ukkera.pos.security.IosOriginalBootSession
import com.ukkera.pos.security.IosOriginalTargetCustody
import com.ukkera.pos.security.IosRecordedOriginalAcknowledgementV1
import com.ukkera.pos.security.IosSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAccountSessionState
import com.ukkera.pos.security.LocalAuthConfiguration
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalAuthenticatedPeerSource
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationReceiptV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalBranchInstallationWireV2
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalInstallationAttemptFactsV2
import com.ukkera.pos.security.LocalInstallationCommitFactsV2
import com.ukkera.pos.security.LocalInstallationCompletedChildFactsV2
import com.ukkera.pos.security.LocalInstallationOriginalApprovalsV2
import com.ukkera.pos.security.LocalInstallationSeedDigestsV2
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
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
import com.ukkera.pos.security.ThrottleDimension
import com.ukkera.pos.security.ThrottleKey
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import dev.p2pkit.core.PeerFingerprint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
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
    private val peerLock: NSRecursiveLock,
    private val dynamicPeers: MutableMap<DomainId, LocalAuthenticatedPeer>,
    private val lifecycleOnly: Boolean,
    private val pauseBeforeExplicitAck: Boolean,
    private val modeFlow: MutableStateFlow<LocalMasterLifecycleMode>,
    initialReceipt: LocalBranchInstallationReceiptV2?,
) {
    private val gate = Mutex()
    @Volatile private var activeComposition: RoomLocalMasterComposition? = initialComposition
    @Volatile private var security: LocalMasterSecurity = initialSecurity
    @Volatile private var lifecycleService: RoomLocalMasterLifecycleService = initialLifecycleService
    public val mode: StateFlow<LocalMasterLifecycleMode> = modeFlow.asStateFlow()
    public val coordinates: SelfOwnedAllocationCoordinatesV1 get() = custody.coordinates
    public val scope: BranchScope get() = custody.coordinates.scope
    public val endpoint: LocalMasterEndpoint
        get() = checkNotNull(activeComposition) {
            "iOS Master operational composition is not active before branch installation"
        }.endpoint
    public val branchName: String get() = custody.branchName
    public val companyName: String get() = custody.companyName

    private var retainedSnapshot: LocalBranchInstallationSnapshotV2? = null
    private var pendingAckContext: PendingAckContext? = null
    private var committedReceipt: LocalBranchInstallationReceiptV2? = initialReceipt
    @Volatile private var denied = false
    @Volatile private var closed = false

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
        !closed && !denied && !lifecycleOnly && modeFlow.value == LocalMasterLifecycleMode.OPERATIONAL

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
                        ownEmployee.copyOf(),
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
                        return@withLock LocalMasterInstallationOutcome.Unresolved
                    }
                    check(readBack.copyWireBytes().contentEquals(receipt.copyWireBytes())) {
                        "iOS Room readback receipt wire bytes differ from committed original"
                    }

                    val observedBinding = room.observeCurrentBinding()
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
            throw cancelled
        } catch (_: Throwable) {
            gate.withLock {
                if (modeFlow.value == LocalMasterLifecycleMode.INSTALLING) {
                    modeFlow.value = LocalMasterLifecycleMode.UNRESOLVED
                }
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
            val observedBinding = room.observeCurrentBinding()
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
        return LocalMasterInstallationOutcome.Installed(receipt)
    }

    public suspend fun readOriginalSetup(): LocalOriginalInstallationSetup = gate.withLock {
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
            if (closed || denied) return LocalMasterLifecycleResult.Unavailable
            room.assertActive()
            val diagnostics = OriginalLifecycleDiagnostics()
            return authenticateOriginalLifecycle(
                authentication = security.authentication,
                lifecycle = lifecycleService,
                peer = localPeer,
                login = login,
                password = own,
                request = request,
                diagnostics = diagnostics,
            )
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
        runCatching {
            room.assertActive()
            security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                tx.admittedDeviceIds(scope)
            }
        }.getOrNull()
    }

    /** Read-only check whether [login] is already assigned to an account in this branch; null if unavailable. */
    public suspend fun isEmployeeLoginTaken(login: LocalLoginIdentifier): Boolean? = gate.withLock {
        if (closed || denied || lifecycleOnly || modeFlow.value != LocalMasterLifecycleMode.OPERATIONAL) {
            return@withLock null
        }
        runCatching {
            room.assertActive()
            security.originalStore.transaction { tx ->
                tx.ensureAuthorizationHealthy()
                tx.resolveLogin(scope, login) != null
            }
        }.getOrNull()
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
                hasActiveHolds = false,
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
                hasActiveHolds = false,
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
        denied = true
        runCatching { custody.denyNewCeremonies() }
        runCatching { activeComposition?.endpoint?.stopAccepting() }
    }

    public suspend fun quiesceAndClose(): Boolean = withContext(NonCancellable) {
        gate.withLock {
            if (closed) return@withLock true
            denied = true
            modeFlow.value = LocalMasterLifecycleMode.CLOSING
            var firstError: Throwable? = null
            fun step(block: () -> Unit) {
                try { block() } catch (t: Throwable) {
                    val existing = firstError
                    if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
                }
            }
            step { custody.denyNewCeremonies() }
            val currentEndpoint = activeComposition?.endpoint
            step { currentEndpoint?.stopAccepting() }
            try {
                currentEndpoint?.awaitQuiescence()
            } catch (t: Throwable) {
                val existing = firstError
                if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
            }
            step { room.close() }
            step { custody.close() }
            if (firstError == null) {
                closed = true
                modeFlow.value = LocalMasterLifecycleMode.CLOSED
                true
            } else {
                modeFlow.value = LocalMasterLifecycleMode.UNRESOLVED
                throw firstError!!
            }
        }
    }

    override fun toString(): String = "IosSelfOwnedMasterService([REDACTED])"

    public companion object {
        public suspend fun open(
            context: SelfOwnedLocalSecurityContext,
            handlers: List<MasterCommandHandler>,
            readHandlers: List<MasterReadHandler>,
            physicalRecordingGate: PhysicalRecordingExecutionGate = UnavailablePhysicalRecordingExecutionGate,
            stockProjection: StockCanonicalProjectionV2? = null,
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
                var activeFlag = true
                val targetFingerprint = sha256(custody.targetSigningKey.uncompressedPublicPoint()).value
                val localPeer = LocalAuthenticatedPeer(
                    connectionId = DomainId.random(),
                    scope = c.scope,
                    deviceId = c.deviceId,
                    publicKeyIdentifier = c.targetSigningKeyId.value,
                    publicFingerprint = targetFingerprint,
                    currentLifetime = { activeFlag && runCatching { openedRoom.assertActive(); true }.getOrDefault(false) },
                )
                val peerSource = LocalAuthenticatedPeerSource { id ->
                    if (id == localPeer.connectionId) localPeer
                    else {
                        peerLock.lock()
                        try { dynamicPeers[id] } finally { peerLock.unlock() }
                    }
                }
                val protection = IosDeviceProtectedLocalStorage(
                    expectedReference = ProtectedStorageKeyReference(c.storageKeyId),
                    storageKey = custody.storageKey,
                    requireCurrentLifetime = { activeFlag && runCatching { openedRoom.assertActive(); true }.getOrDefault(false) },
                )
                val passwords = IosLocalPasswordHasher(
                    pepper = custody.pepperKey.asDeviceProtectedPepper(ProtectedPepperReference(c.pepperKeyId)),
                    entropy = IosLocalAuthenticationEntropy,
                )
                val securityDeps = LocalMasterSecurityDependencies(
                    protection = protection,
                    storageKey = ProtectedStorageKeyReference(c.storageKeyId),
                    passwords = passwords,
                    pepperReference = ProtectedPepperReference(c.pepperKeyId),
                    entropy = IosLocalAuthenticationEntropy,
                    environment = { LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, boot.elapsedMillis())) },
                    peers = peerSource,
                    maximumConcurrentAuthentication = 8,
                )
                val bootstrapSecurity = LocalMasterSecurity(openedRoom.database, c.scope, securityDeps)
                val existingReceipt = bootstrapSecurity.originalStore.transaction { tx ->
                    tx.readOriginalInstallationReceipt(c.scope, c.installationId)
                }
                val initialAuthority = existingReceipt?.let {
                    AuthorityIdentity(c.assignmentId, c.deviceId, it.core.authorityEpoch)
                }
                val modeFlow = MutableStateFlow(LocalMasterLifecycleMode.ALLOCATION_ONLY)
                val runtimeState = object {
                    @Volatile var active: Boolean = true
                    @Volatile var authority: AuthorityIdentity? = initialAuthority
                    @Volatile var service: IosSelfOwnedMasterService? = null
                }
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
                            activeFlag = false
                            runtimeState.active = false
                        },
                        watchdogDispatcher = Dispatchers.Default,
                        dispatcher = dispatcher,
                        workers = 2,
                        maximumQueuedRequests = 192,
                        maximumRequestMillis = 15_000L,
                        physicalRecordingGate = if (lifecycleOnly) UnavailablePhysicalRecordingExecutionGate else physicalRecordingGate,
                        stockProjection = if (lifecycleOnly) null else stockProjection,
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
                    peerLock = peerLock,
                    dynamicPeers = dynamicPeers,
                    lifecycleOnly = lifecycleOnly,
                    pauseBeforeExplicitAck = pauseBeforeExplicitAck,
                    modeFlow = modeFlow,
                    initialReceipt = existingReceipt,
                )
                runtimeState.service = service
                return IosSelfOwnedMasterOpenResult.Opened(service)
            } catch (cancelled: CancellationException) {
                runCatching { room?.close() }
                runCatching { custody.close() }
                throw cancelled
            } catch (_: Throwable) {
                runCatching { room?.close() }
                runCatching { custody.close() }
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
                        opened.close()
                        room = null
                        OriginalInstallationReceiptResult.Found(receipt)
                    } catch (cancelled: CancellationException) {
                        runCatching { room?.close() }
                        throw cancelled
                    } catch (_: Throwable) {
                        runCatching { room?.close() }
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
