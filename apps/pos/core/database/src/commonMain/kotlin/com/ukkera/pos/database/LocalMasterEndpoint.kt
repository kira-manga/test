package com.ukkera.pos.database

import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.LocalMasterLifecycleAction
import com.ukkera.pos.security.LocalMasterLifecycleDenial
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.LocalMasterLifecycleService
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.security.LocalDelegatedEmployeeCreationV1
import com.ukkera.pos.security.LocalEmployeeCreationReviewV1
import com.ukkera.pos.security.LocalEmployeeCreationExecutionV1
import com.ukkera.pos.security.LocalEmployeeCreationCancellationV1
import com.ukkera.pos.security.LocalEmployeeCreationTargetV1
import com.ukkera.pos.security.LocalEmployeeCreationDraftV1
import com.ukkera.pos.security.LocalEmployeeCreationContextResultV1
import com.ukkera.pos.security.LocalEmployeeCreationDefinitionResultV1
import com.ukkera.pos.security.LocalEmployeeCreationStatusV1
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalAdministrationService
import com.ukkera.pos.security.LocalAdministrationStatus
import com.ukkera.pos.security.LocalAuthenticationService
import com.ukkera.pos.security.LocalAuthenticationDenial
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalBranchInitializer
import com.ukkera.pos.security.LocalBranchInstallationDefinition
import com.ukkera.pos.security.LocalBranchInstallationResult
import com.ukkera.pos.security.LocalCredentialAdministration
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.security.NativeLocalEmployeeEnrollmentDispatch
import com.ukkera.pos.security.NativeLocalEmployeePolicyActivationDispatch
import com.ukkera.pos.security.NativeLocalDeviceAdmissionDispatch
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalAccountReactivation
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.TrustedPrincipalFactory
import com.ukkera.pos.security.CompanyBusinessPublicationAction
import com.ukkera.pos.security.CompanyBusinessPublicationOutput
import com.ukkera.pos.security.CompanyBusinessPublicationProposal
import com.ukkera.pos.security.CompanyBusinessPublicationReference
import com.ukkera.pos.security.CompanyBusinessPublicationKind
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.discardUndeliveredSerialContent
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Semaphore

public enum class LocalMasterEndpointHealth { ACTIVE, STOPPING, RETIRED }

/**
 * Opaque monotonic commit counter signaling that a committed state change occurred on the local
 * Master. Carries zero secrets, zero business data, and zero authority; subscribers must still
 * perform authenticated reads to observe updated state.
 */
public interface LocalMasterChangeSignal {
    public val commitSequence: StateFlow<Long>
}

public enum class LocalMasterRetirementReason { REQUEST_DEADLINE, STORAGE_UNCERTAIN, UNEXPECTED_SERVICE_FAILURE }

/**
 * Platform supervision hook. Must synchronously mark the service unavailable and arrange a
 * bounded OS-level retirement/restart. It MUST NOT synchronously call Room.close(), release
 * writer custody, promote another writer, or start a replacement pool while this process could
 * still own a poisoned connection. An exception here cannot re-enable the endpoint.
 */
public fun interface LocalMasterRetirement {
    public fun retire(reason: LocalMasterRetirementReason)
}

/**
 * Typed, bounded, supervised ingress for the REAL auth/read/command kernel. The service owns a
 * fresh CoroutineScope made only of a new SupervisorJob and an explicitly supplied dispatcher.
 * Caller contexts (including Room borrowed-connection elements) are never propagated. Workers
 * authenticate first, after that full call returns enter the separate command/read kernel.
 * The native operational read-authorization path instead verifies the token and complete
 * query within one actual kernel transaction, with the same post-loan current checks.
 * No caller callback, raw principal, SQL, DAO or transaction view is accepted by this endpoint.
 *
 * A cancelled caller stops waiting, NOT an already accepted financial intent. That request may
 * have committed; its durable operation ID is the recovery key. Results never become evidence
 * of cancellation/absence. Password/bearer snapshots are cleared when work ends or is rejected.
 * A service deadline or uncertain storage permanently retires this endpoint. A separate
 * watchdog does not await poisoned Room cleanup before withholding responses/retiring ingress.
 * This is bounded refusal, not proof of OS process termination or another writer's fencing.
 *
 * Only the trusted composition creates this with the SAME security source as the store. No
 * defaults provision identity, grant writer authority, or qualify keys/transport/platforms.
 * An actual grouped offline initializer selects installation-only admission. ALL other work
 * is then refused both at submission and by the worker, even through a leaked full endpoint.
 */
public class LocalMasterEndpoint internal constructor(
    private val store: AtomicMasterStore,
    private val principals: TrustedPrincipalFactory,
    private val authentication: LocalAuthenticationService,
    private val credentials: LocalCredentialAdministration,
    private val approvals: LocalActionApprovalService,
    private val retirement: LocalMasterRetirement,
    watchdogDispatcher: CoroutineDispatcher,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    workers: Int = 4,
    maximumQueuedRequests: Int = 192,
    private val maximumRequestMillis: Long = 30_000,
    private val installationInitializer: LocalBranchInitializer? = null,
    private val administration: LocalAdministrationService? = null,
    private val lifecycle: LocalMasterLifecycleService? = null,
    private val originalReadAccess: RoomLocalAccessPrincipalVerifier? = null,
) : LocalMasterClient, LocalMasterChangesClient, LocalMasterChangesBatchClient, LocalMasterChangesPullBatchClient, LocalMasterEnrollmentClient, LocalMasterApprovalClient, LocalMasterAdministrationClient, LocalMasterSerialPublications, LocalMasterChangeSignal {
    init {
        require(workers in 1..32 && maximumQueuedRequests in 1..1024)
        require(maximumRequestMillis in 1_000..300_000)
    }

    /** True when this endpoint carries the genuine single-transaction original read verifier. */
    internal val hasOriginalReadAccess: Boolean get() = originalReadAccess != null

    /** Only the actual native composition asks about a kernel-issued binding; no IO or grant. */
    internal fun ownsPhysicalInvocation(gate: PhysicalRecordingExecutionGate,
        binding: PhysicalRecordingInvocationBinding): Boolean =
        mutableHealth.value == LocalMasterEndpointHealth.ACTIVE && store.ownsPhysicalInvocation(this, gate, binding)

    internal fun ownsPhysicalInstruction(gate: PhysicalRecordingExecutionGate,
        binding: PhysicalInstructionNativeBinding): Boolean =
        mutableHealth.value == LocalMasterEndpointHealth.ACTIVE && store.ownsPhysicalInstruction(this, gate, binding)

    /** Actual configured optional SAME-object facet; no public transport attach/setter. */
    internal val physicalRemoteGate: PhysicalRecordingRemoteGate? get() =
        if (!store.retailCashierPreview && installationInitializer == null && mutableHealth.value == LocalMasterEndpointHealth.ACTIVE)
            store.physicalRemoteGateFor(this) else null

    /** Actual owner calls this BEFORE retiring/closing state or ANY external callback. */
    internal fun denyPhysicalFromOwner() { store.denyPhysicalRecording() }

    private val serviceJob = SupervisorJob()
    private val physicalRegistration = store.registerPhysicalEndpoint(this)
    /** Genuine optional companion only; an arbitrary LocalMasterClient cannot attach one. */
    public val physicalActions: LocalMasterPhysicalActions? =
        if (installationInitializer == null) store.physicalActionsFor(this) else null
    private val serviceScope = CoroutineScope(serviceJob + dispatcher)
    private val watchdogJob = SupervisorJob()
    // Composition supplies an independently scheduled watchdog. A fresh coroutine alone is not
    // scheduling isolation from blocking storage/provider code; OS retirement is still required.
    private val watchdogScope = CoroutineScope(watchdogJob + watchdogDispatcher)
    private val mutableHealth = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
    override public val health: StateFlow<LocalMasterEndpointHealth> = mutableHealth.asStateFlow()
    private val mutableCommitSequence = MutableStateFlow(0L)
    override public val commitSequence: StateFlow<Long> = mutableCommitSequence.asStateFlow()

    /** Bumps [commitSequence] when a committed change lands in the backing store (e.g., company-catalog publications). */
    public fun notifyCommittedChange() {
        mutableCommitSequence.update { it + 1L }
    }
    private enum class WorkKind { OPERATIONAL, INSTALLATION }
    private val admittedWork = if (installationInitializer == null) WorkKind.OPERATIONAL else WorkKind.INSTALLATION
    /** Locator-only custody companion. Null until the genuine original owner can be composed. */
    public val nativeOriginalIntake: NativeOriginalIntake? =
        if (installationInitializer == null) store.nativeOriginalIntakeFor(this) else null
    private val maximumNativeOriginalRequests = minOf(128, maximumQueuedRequests)
    // Bounded QUEUED/EXECUTING selectors only, never a lifetime/durable deduplication cache.
    // A completed SQL operation is recognized from its whole retained pair, not from this set.
    private val nativeOriginalRequests = NativeOriginalPendingScheduling(maximumNativeOriginalRequests)
    private val completedNativeOriginals = NativeOriginalCompletedScheduling()
    private val nativeOriginalScanQueued = MutableStateFlow(false)
    // One full definition/password preparation OR queued/executing ceremony, without waiters.
    // Releasing this on caller cancellation would permit unbounded detached preparation/work.
    private val installationSlot = Semaphore(1)
    private val originalEmployeeEnrollments = MutableStateFlow<RoomSelfOwnedEmployeeEnrollments?>(null)
    private val originalEmployeePolicyActivations = MutableStateFlow<RoomSelfOwnedEmployeePolicyActivations?>(null)
    private val originalDeviceAdmissions = MutableStateFlow<RoomSelfOwnedDeviceAdmissions?>(null)
    private val originalSerialPublications = MutableStateFlow<RoomSelfOwnedSerialPublications?>(null)
    /** Null on an unqualified/non-original composition; never enabled by a client flag. */
    public val serialPublications: LocalMasterSerialPublications? get() =
        if (!store.retailCashierPreview && installationInitializer == null && originalSerialPublications.value != null) this else null
    internal fun bindOriginalSerialPublications(value: RoomSelfOwnedSerialPublications) {
        check(installationInitializer == null &&
            (originalSerialPublications.value == null || originalSerialPublications.value === value))
        originalSerialPublications.value = value
    }
    /** Same original security service and its EXISTING password capacity; no second owner. */
    internal fun bindOriginalEmployeeEnrollments(value: RoomSelfOwnedEmployeeEnrollments) {
        check(installationInitializer == null && credentials === value.administration &&
            (originalEmployeeEnrollments.value == null || originalEmployeeEnrollments.value === value))
        originalEmployeeEnrollments.value = value
    }
    internal fun bindOriginalEmployeePolicyActivations(value: RoomSelfOwnedEmployeePolicyActivations) {
        check(installationInitializer == null && credentials === value.administration &&
            (originalEmployeePolicyActivations.value == null || originalEmployeePolicyActivations.value === value))
        originalEmployeePolicyActivations.value = value
    }
    internal fun bindOriginalDeviceAdmissions(value: RoomSelfOwnedDeviceAdmissions) {
        check(installationInitializer == null && credentials === value.administration &&
            (originalDeviceAdmissions.value == null || originalDeviceAdmissions.value === value))
        originalDeviceAdmissions.value = value
    }
    internal val installationClient: LocalMasterInstallationClient? = installationInitializer?.let {
        object : LocalMasterInstallationClient {
            override val health: StateFlow<LocalMasterEndpointHealth> get() = this@LocalMasterEndpoint.health
            override suspend fun initialize(definition: LocalBranchInstallationDefinition,
                password: CharArray): LocalBranchInstallationResult = submitInstallation(definition, password)
            override suspend fun lookupInstallation(definition: LocalBranchInstallationDefinition): LocalBranchInstallationResult =
                submitInstallation(definition, null)
        }
    }
    private val readRequests = Channel<Work<*>>(maximumQueuedRequests, onUndeliveredElement = { it.abandon() })
    private val requests = Channel<Work<*>>(maximumQueuedRequests, onUndeliveredElement = { it.abandon() })
    private val pollRequests = Channel<Work<*>>(maximumQueuedRequests, onUndeliveredElement = { it.abandon() })
    private val backgroundRequests = Channel<Work<*>>(maximumQueuedRequests, onUndeliveredElement = { it.abandon() })
    private val foregroundIdleMark = MutableStateFlow<TimeSource.Monotonic.ValueTimeMark?>(null)
    private data class BackgroundDeferralState(
        val consecutiveForeground: Int = 0,
        val deferredSince: TimeSource.Monotonic.ValueTimeMark? = null,
    )
    private val backgroundDeferral = MutableStateFlow(BackgroundDeferralState())
    private data class WriteDeferralState(
        val consecutiveReads: Int = 0,
        val deferredSince: TimeSource.Monotonic.ValueTimeMark? = null,
    )
    private val writeDeferral = MutableStateFlow(WriteDeferralState())
    private val pollDeferral = MutableStateFlow(WriteDeferralState())

    private fun noteInteractiveOverPoll(pollPending: Boolean) {
        if (!pollPending) {
            pollDeferral.value = WriteDeferralState()
            return
        }
        while (true) {
            val current = pollDeferral.value
            val next = WriteDeferralState(
                consecutiveReads = (current.consecutiveReads + 1).coerceAtMost(MAX_FOREGROUND_STREAK_BEFORE_POLL),
                deferredSince = current.deferredSince ?: TimeSource.Monotonic.markNow(),
            )
            if (pollDeferral.compareAndSet(current, next)) return
        }
    }

    private fun notePollSelected() {
        pollDeferral.value = WriteDeferralState()
    }

    private fun noteReadSelected(writePending: Boolean) {
        if (!writePending) {
            writeDeferral.value = WriteDeferralState()
            return
        }
        while (true) {
            val current = writeDeferral.value
            val next = WriteDeferralState(
                consecutiveReads = (current.consecutiveReads + 1).coerceAtMost(MAX_READ_STREAK_BEFORE_WRITE),
                deferredSince = current.deferredSince ?: TimeSource.Monotonic.markNow(),
            )
            if (writeDeferral.compareAndSet(current, next)) return
        }
    }

    private fun noteWriteSelected() {
        writeDeferral.value = WriteDeferralState()
    }

    private fun noteForegroundSelected(backgroundPending: Boolean) {
        if (!backgroundPending) {
            backgroundDeferral.value = BackgroundDeferralState()
            return
        }
        while (true) {
            val current = backgroundDeferral.value
            val next = BackgroundDeferralState(
                consecutiveForeground = (current.consecutiveForeground + 1).coerceAtMost(MAX_FOREGROUND_STREAK_BEFORE_BACKGROUND),
                deferredSince = current.deferredSince ?: TimeSource.Monotonic.markNow(),
            )
            if (backgroundDeferral.compareAndSet(current, next)) return
        }
    }

    private fun noteBackgroundSelected() {
        backgroundDeferral.value = BackgroundDeferralState()
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun nextWork(): Pair<Work<*>, Boolean>? {
        while (true) {
            val backgroundPending = !backgroundRequests.isEmpty
            val deferral = if (backgroundPending) backgroundDeferral.value else {
                if (backgroundDeferral.value.deferredSince != null) backgroundDeferral.value = BackgroundDeferralState()
                BackgroundDeferralState()
            }
            val deferElapsedMs = deferral.deferredSince?.elapsedNow()?.inWholeMilliseconds ?: 0L
            val mustYieldToBackground = backgroundPending && (
                deferral.consecutiveForeground >= MAX_FOREGROUND_STREAK_BEFORE_BACKGROUND ||
                    (deferral.deferredSince != null && deferElapsedMs >= MAX_BACKGROUND_DEFER_MS)
                )
            if (mustYieldToBackground) {
                backgroundRequests.tryReceive().getOrNull()?.let {
                    noteBackgroundSelected()
                    return it to false
                }
            }
            val writePending = !requests.isEmpty
            val wDeferral = if (writePending) writeDeferral.value else {
                if (writeDeferral.value.deferredSince != null) writeDeferral.value = WriteDeferralState()
                WriteDeferralState()
            }
            val writeDeferElapsedMs = wDeferral.deferredSince?.elapsedNow()?.inWholeMilliseconds ?: 0L
            val mustYieldToWrite = writePending && (
                wDeferral.consecutiveReads >= MAX_READ_STREAK_BEFORE_WRITE ||
                    (wDeferral.deferredSince != null && writeDeferElapsedMs >= MAX_WRITE_DEFER_MS)
                )
            if (mustYieldToWrite) {
                requests.tryReceive().getOrNull()?.let {
                    noteWriteSelected()
                    noteInteractiveOverPoll(!pollRequests.isEmpty)
                    noteForegroundSelected(!backgroundRequests.isEmpty)
                    return it to true
                }
            }
            val pollPending = !pollRequests.isEmpty
            val pDeferral = if (pollPending) pollDeferral.value else {
                if (pollDeferral.value.deferredSince != null) pollDeferral.value = WriteDeferralState()
                WriteDeferralState()
            }
            val pollDeferElapsedMs = pDeferral.deferredSince?.elapsedNow()?.inWholeMilliseconds ?: 0L
            val mustYieldToPoll = pollPending && (
                pDeferral.consecutiveReads >= MAX_FOREGROUND_STREAK_BEFORE_POLL ||
                    (pDeferral.deferredSince != null && pollDeferElapsedMs >= MAX_POLL_DEFER_MS)
                )
            if (mustYieldToPoll) {
                pollRequests.tryReceive().getOrNull()?.let {
                    notePollSelected()
                    noteForegroundSelected(!backgroundRequests.isEmpty)
                    return it to true
                }
            }
            readRequests.tryReceive().getOrNull()?.let {
                noteReadSelected(!requests.isEmpty)
                noteInteractiveOverPoll(!pollRequests.isEmpty)
                noteForegroundSelected(!backgroundRequests.isEmpty)
                return it to true
            }
            requests.tryReceive().getOrNull()?.let {
                noteWriteSelected()
                noteInteractiveOverPoll(!pollRequests.isEmpty)
                noteForegroundSelected(!backgroundRequests.isEmpty)
                return it to true
            }
            pollRequests.tryReceive().getOrNull()?.let {
                notePollSelected()
                noteForegroundSelected(!backgroundRequests.isEmpty)
                return it to true
            }
            val readClosed = readRequests.isClosedForReceive
            val reqClosed = requests.isClosedForReceive
            val pollClosed = pollRequests.isClosedForReceive
            val bgClosed = backgroundRequests.isClosedForReceive
            if (readClosed && reqClosed && pollClosed && bgClosed) return null
            if (readClosed && reqClosed && pollClosed) return backgroundRequests.receiveCatching().getOrNull()?.let {
                noteBackgroundSelected()
                it to false
            }
            if (readClosed && pollClosed && bgClosed) return requests.receiveCatching().getOrNull()?.let {
                noteWriteSelected()
                noteForegroundSelected(false)
                it to true
            }
            if (reqClosed && pollClosed && bgClosed) return readRequests.receiveCatching().getOrNull()?.let {
                noteReadSelected(false)
                noteForegroundSelected(false)
                it to true
            }
            if (readClosed && reqClosed && bgClosed) return pollRequests.receiveCatching().getOrNull()?.let {
                notePollSelected()
                noteForegroundSelected(false)
                it to true
            }
            if (backgroundPending && deferral.deferredSince == null) {
                backgroundDeferral.compareAndSet(
                    deferral,
                    deferral.copy(deferredSince = TimeSource.Monotonic.markNow()),
                )
            }
            val lastFg = foregroundIdleMark.value
            val remainingGraceMs = if (lastFg != null) {
                (FOREGROUND_GRACE_MS - lastFg.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L)
            } else 0L
            val currentDeferral = backgroundDeferral.value
            val remainingDeferMs = if (backgroundPending && currentDeferral.deferredSince != null) {
                (MAX_BACKGROUND_DEFER_MS - currentDeferral.deferredSince.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L)
            } else Long.MAX_VALUE
            val waitGraceMs = minOf(remainingGraceMs, remainingDeferMs)
            if (waitGraceMs > 0L && (!readClosed || !reqClosed || !pollClosed)) {
                val fg = select<Pair<Work<*>, Int>?> {
                    if (!readClosed) readRequests.onReceiveCatching { it.getOrNull()?.let { w -> w to 0 } }
                    if (!reqClosed) requests.onReceiveCatching { it.getOrNull()?.let { w -> w to 1 } }
                    if (!pollClosed) pollRequests.onReceiveCatching { it.getOrNull()?.let { w -> w to 2 } }
                    onTimeout(waitGraceMs) { null }
                }
                if (fg != null) {
                    when (fg.second) {
                        0 -> {
                            noteReadSelected(!requests.isEmpty)
                            noteInteractiveOverPoll(!pollRequests.isEmpty)
                        }
                        1 -> {
                            noteWriteSelected()
                            noteInteractiveOverPoll(!pollRequests.isEmpty)
                        }
                        else -> notePollSelected()
                    }
                    noteForegroundSelected(!backgroundRequests.isEmpty)
                    return fg.first to true
                }
                // Grace or deferral ceiling elapsed (or foreground channels closed); re-loop to admit pending background work.
                continue
            }
            val selected = select<Pair<Work<*>, Int>?> {
                if (!readClosed) readRequests.onReceiveCatching { it.getOrNull()?.let { w -> w to 0 } }
                if (!reqClosed) requests.onReceiveCatching { it.getOrNull()?.let { w -> w to 1 } }
                if (!pollClosed) pollRequests.onReceiveCatching { it.getOrNull()?.let { w -> w to 2 } }
                if (!bgClosed) backgroundRequests.onReceiveCatching { it.getOrNull()?.let { w -> w to 3 } }
            }
            if (selected != null) {
                when (selected.second) {
                    0 -> {
                        noteReadSelected(!requests.isEmpty)
                        noteInteractiveOverPoll(!pollRequests.isEmpty)
                        noteForegroundSelected(!backgroundRequests.isEmpty)
                        return selected.first to true
                    }
                    1 -> {
                        noteWriteSelected()
                        noteInteractiveOverPoll(!pollRequests.isEmpty)
                        noteForegroundSelected(!backgroundRequests.isEmpty)
                        return selected.first to true
                    }
                    2 -> {
                        notePollSelected()
                        noteForegroundSelected(!backgroundRequests.isEmpty)
                        return selected.first to true
                    }
                    else -> {
                        noteBackgroundSelected()
                        return selected.first to false
                    }
                }
            }
        }
    }

    private val workerJobs: List<Job> = List(workers) {
        serviceScope.launch {
            try {
                val physicalIngress = store.capturePhysicalWorker(this@LocalMasterEndpoint,
                    physicalRegistration, currentCoroutineContext())
                while (true) {
                    val (work, foreground) = nextWork() ?: break
                    if (mutableHealth.value != LocalMasterEndpointHealth.ACTIVE || work.kind != admittedWork ||
                        (work.kind==WorkKind.OPERATIONAL && !store.allowsOperationalIngress())) {
                        work.abandon()
                    } else {
                        work.run(physicalIngress)
                        if (foreground) foregroundIdleMark.value = TimeSource.Monotonic.markNow()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                retire(LocalMasterRetirementReason.UNEXPECTED_SERVICE_FAILURE)
            }
        }
    }
    /**
     * Scheduling only: no native/provider/Room call in this coroutine. Fixed scan work uses the
     * SAME clean service workers and deadline watchdog as every other actual endpoint operation,
     * via the lower-priority background lane so historical discovery never head-of-line blocks
     * interactive requests or fresh captures. The one-second BACKGROUND retry is not B4's
     * publication lag or a human TTL. Restart/repeated wake enumerates authenticated existing
     * catalogue entries only. No new allocation, employee session, physical action or new
     * recording operation is generated.
     */
    private val nativeOriginalScanScheduler: Job? = nativeOriginalIntake?.let { intake ->
        serviceScope.launch {
            while (mutableHealth.value == LocalMasterEndpointHealth.ACTIVE) {
                if (nativeOriginalScanQueued.compareAndSet(false, true)) {
                    val work = NativeOriginalScanWork(intake)
                    if (!backgroundRequests.trySend(work).isSuccess) work.abandon()
                }
                delay(1_000)
            }
        }
    }

    /** Immediate admission/coalescing only; no operation result or existence is disclosed. */
    internal fun enqueueNativeOriginal(intake: NativeOriginalIntake, locator: NativeOriginalIntakeLocator,
        discovery: NativeOriginalDiscoverySource?): NativeOriginalIntakeSubmission {
        if (mutableHealth.value != LocalMasterEndpointHealth.ACTIVE || installationInitializer != null ||
            nativeOriginalIntake !== intake || !store.acceptsNativeOriginal(this, intake))
            return NativeOriginalIntakeSubmission.UNAVAILABLE
        // The catalogue remains retained. A known imported original needs no repeated
        // writer work; this internal queue acknowledgement discloses no business result.
        if (completedNativeOriginals.contains(locator)) return NativeOriginalIntakeSubmission.QUEUED
        when (nativeOriginalRequests.admit(locator, discovery)) {
            NativeOriginalPendingScheduling.Admission.ALREADY_QUEUED -> return NativeOriginalIntakeSubmission.QUEUED
            NativeOriginalPendingScheduling.Admission.BUSY -> return NativeOriginalIntakeSubmission.BUSY
            NativeOriginalPendingScheduling.Admission.ACCEPTED -> Unit
        }
        val work = NativeOriginalWork(intake, locator)
        val queue = if (discovery != null) backgroundRequests else requests
        if (!queue.trySend(work).isSuccess) {
            work.abandon()
            return if (mutableHealth.value == LocalMasterEndpointHealth.ACTIVE) NativeOriginalIntakeSubmission.BUSY
                else NativeOriginalIntakeSubmission.UNAVAILABLE
        }
        return NativeOriginalIntakeSubmission.QUEUED
    }

    /** Actual original owner only. STOP shares the same single worker as Room/native intake. */
    internal suspend fun authenticateAndStopOriginal(peer: LocalAuthenticatedPeer,
        login: LocalLoginIdentifier, password: CharArray,
        request: LocalMasterLifecycleRequest, diagnostics: OriginalLifecycleDiagnostics): LocalMasterLifecycleResult {
        currentCoroutineContext().ensureActive()
        if (request.action != LocalMasterLifecycleAction.STOP || lifecycle == null ||
            installationInitializer != null || !peer.isCurrent())
            return LocalMasterLifecycleResult.Unavailable
        if (password.size !in 4..1024)
            return LocalMasterLifecycleResult.Denied(LocalMasterLifecycleDenial.AUTHENTICATION_REFUSED)
        diagnostics.mark(OriginalLifecyclePhase.ENDPOINT_SUBMITTED)
        return submit(LifecycleWork(peer, login, password.copyOf(), request, diagnostics))
    }

    override public suspend fun signIn(
        connectionId: DomainId,
        login: LocalLoginIdentifier,
        password: CharArray,
        explicitDeviceMove: Boolean,
    ): LocalAuthenticationResult {
        currentCoroutineContext().ensureActive()
        if (password.size !in 4..1024) {
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "rpc.master.auth",
                event = "sign_in_denied",
                fields = mapOf("reason" to "password_length", "hasDevice" to "false", "elapsedMs" to "0"),
            )
            return LocalAuthenticationResult.Denied(
                com.ukkera.pos.security.LocalAuthenticationDenial.AUTHENTICATION_REFUSED,
            )
        }
        return submit(LoginWork(connectionId, login, password.copyOf(), explicitDeviceMove))
    }

    override public suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
        submit(RefreshWork(credentials.copyOwned()))

    override public suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
        observeLocalWorkflowCall(RuntimeHistoryDiagnosticStage.LOCAL_CURRENT_ENTERED,
            RuntimeHistoryDiagnosticStage.LOCAL_CURRENT_RETURNED) {
            submit(CurrentWork(credentials.copyOwned()))
        }

    /** Actual protected current identity/lifetime, before a new RPC resource is retained. */
    internal suspend fun authenticateRpcBinding(credentials: LocalGatewayCredentials): RoomRpcBindingResult =
        submit(RpcBindingWork(credentials.copyOwned()))

    /** A reply timeout is not native completion. Renewable RPC reads retain this exact
     * accepted work until its input cleanup, even if the caller stops awaiting its reply. */
    internal suspend fun currentAfterExecutionSettles(credentials: LocalGatewayCredentials): LocalSessionViewResult {
        val trace = LocalMasterRpcAuthenticationTrace(LocalMasterRpcAuthenticationTracePhase.CURRENT,
            LocalMasterRpcAuthenticationStage.CURRENT_SERVICE)
        var stage by trace
        val work = CurrentWork(credentials.copyOwned())
        return try { submit(work) }
        finally {
            stage = LocalMasterRpcAuthenticationStage.CURRENT_CLEANUP
            try { withContext(NonCancellable) { work.actualCleanup.await() } }
            finally { trace.finish() }
        }
    }

    override public suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult =
        submit(LogoutWork(credentials.copyOwned()))

    override public suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
        observeLocalWorkflowCall(RuntimeHistoryDiagnosticStage.LOCAL_MUTATION_ENTERED,
            RuntimeHistoryDiagnosticStage.LOCAL_MUTATION_RETURNED) {
            submit(MutationWork(credentials.copyOwned(), request))
        }

    /** Whether the installed local writer can join staged Collection recovery and execution. */
    public fun supportsStagedCollectionSubmission(): Boolean =
        originalReadAccess?.let(store::permitsBorrowedLocalLookup) == true

    /** The local writer reauthenticates and checks this exact staged identity before effects. */
    public suspend fun submitStagedCollection(credentials: LocalGatewayCredentials,
        request: MutationRequest, identity: OperationIdentity): MutationReply =
        observeLocalWorkflowCall(RuntimeHistoryDiagnosticStage.LOCAL_MUTATION_ENTERED,
            RuntimeHistoryDiagnosticStage.LOCAL_MUTATION_RETURNED) {
            submit(MutationWork(credentials.copyOwned(), request, stagedIdentity = identity))
        }

    internal suspend fun startPhysicalInstruction(credentials: LocalGatewayCredentials, request: MutationRequest,
        lifetime: PhysicalInteractiveRequestLifetime): PhysicalFreshStartReply = try {
        submit(PhysicalStartWork(credentials.copyOwned(), request, lifetime))
    } catch (failure: Throwable) { lifetime.deny(); throw failure }

    internal suspend fun publishPhysicalInstruction(credentials: LocalGatewayCredentials, offer: PhysicalInstructionOffer,
        lifetime: PhysicalInteractiveRequestLifetime): PhysicalInstructionReply = try {
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_SUBMIT_ENTERED)
        val result = submit(PhysicalPublicationWork(credentials.copyOwned(), offer, lifetime))
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_SUBMIT_RETURNED)
        result
    } catch (failure: Throwable) { offer.deny(); lifetime.deny(); throw failure }

    override public suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
        observeLocalWorkflowCall(RuntimeHistoryDiagnosticStage.LOCAL_LOOKUP_ENTERED,
            RuntimeHistoryDiagnosticStage.LOCAL_LOOKUP_RETURNED) {
            submit(LookupWork(credentials.copyOwned(), identity))
        }

    private inline fun <T> observeLocalWorkflowCall(entered: RuntimeHistoryDiagnosticStage,
        returned: RuntimeHistoryDiagnosticStage, call: () -> T): T {
        val tracing = try { localMasterRpcReadTraceEnabled() } catch (_: Exception) { false }
        if (tracing) reportRuntimeHistoryStage(entered)
        val result = call()
        if (tracing) reportRuntimeHistoryStage(returned)
        return result
    }

    override public suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
        submit(ReadWork(credentials.copyOwned(), request))

    override public suspend fun snapshot(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?): LocalMasterChangesReplyV1 =
        submit(ChangesReadWork(credentials.copyOwned(), profile, selection, expectedCut, true))

    override public suspend fun pull(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, cursor: LocalMasterChangeCursorV1): LocalMasterChangesReplyV1 =
        submit(ChangesReadWork(credentials.copyOwned(), profile, selection, cursor, false))

    override public suspend fun snapshotBatch(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>): LocalMasterChangesBatchReplyV1 {
        if (selections.size !in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTORS_V1)
            return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        return submit(ChangesBatchReadWork(credentials.copyOwned(), profile, selections.toList(), null))
    }

    /** Private actual Host port: fresh exact-original authentication occurs in the SAME
     * clean bounded endpoint worker before the unchanged coherent protected snapshot. */
    internal suspend fun snapshotBatchRpcOriginal(credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile, selections: List<ReadRequest>,
        resource: LocalMasterRpcResourceSession): LocalMasterChangesBatchReplyV1 {
        if (profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS ||
            selections.size !in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTORS_V1)
            return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        return submit(ChangesBatchReadWork(credentials.copyOwned(), profile, selections.toList(), resource))
    }

    override public suspend fun pullBatch(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        items: List<LocalMasterChangesPullItemV1>): LocalMasterChangesPullBatchReplyV1 {
        if (items.size !in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTORS_V1)
            return LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        return submit(ChangesPullBatchReadWork(credentials.copyOwned(), profile, items.toList(), null))
    }

    internal suspend fun pullBatchRpcOriginal(credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile, items: List<LocalMasterChangesPullItemV1>,
        resource: LocalMasterRpcResourceSession): LocalMasterChangesPullBatchReplyV1 {
        if (profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS ||
            items.size !in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTORS_V1)
            return LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        return submit(ChangesPullBatchReadWork(credentials.copyOwned(), profile, items.toList(), resource))
    }

    internal suspend fun authorizeChangesBusiness(credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile, selections: List<ReadRequest>,
        resource: LocalMasterRpcResourceSession): LocalMasterChangesRpcAuthorizationV1 {
        // An invalid selector family still requires fresh exact-original authentication
        // before its no-data refusal can participate in an SDK authorization scope.
        val bounded = if (selections.size in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTORS_V1) selections.toList() else emptyList()
        return submit(ChangesBusinessAccessWork(credentials.copyOwned(), profile, bounded, resource, false))
    }

    internal suspend fun authorizeChangesCapacity(credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile, resource: LocalMasterRpcResourceSession): LocalMasterChangesRpcAuthorizationV1 =
        submit(ChangesBusinessAccessWork(credentials.copyOwned(), profile, emptyList(), resource, true))

    internal suspend fun snapshotRpcBusiness(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?, audience: RoomLocalDisplayRpcAudience): LocalMasterChangesReplyV1 =
        submit(ChangesReadWork(credentials.copyOwned(), profile, selection, expectedCut, true, audience))

    internal suspend fun pullRpcBusiness(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, cursor: LocalMasterChangeCursorV1, audience: RoomLocalDisplayRpcAudience): LocalMasterChangesReplyV1 =
        submit(ChangesReadWork(credentials.copyOwned(), profile, selection, cursor, false, audience))

    /** Private retained-Host snapshot: freshly authenticates and joins the exact original
     * resource session after the endpoint queue wait before protected query execution. */
    internal suspend fun snapshotRpcOriginal(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?, resource: LocalMasterRpcResourceSession,
        audience: RoomLocalDisplayRpcAudience? = null): LocalMasterChangesReplyV1 =
        submit(ChangesReadWork(credentials.copyOwned(), profile, selection, expectedCut, true, audience, resource))

    /** Private retained-Host pull: freshly authenticates and joins the exact original
     * resource session after the endpoint queue wait before protected query execution. */
    internal suspend fun pullRpcOriginal(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, cursor: LocalMasterChangeCursorV1, resource: LocalMasterRpcResourceSession,
        audience: RoomLocalDisplayRpcAudience? = null): LocalMasterChangesReplyV1 =
        submit(ChangesReadWork(credentials.copyOwned(), profile, selection, cursor, false, audience, resource))

    internal fun acceptsLanBusinessExecuteShape(request: MutationRequest): Boolean =
        store.acceptsLanBusinessExecuteShape(request)

    /** Private retained-Host resource check uses the same supervised kernel and protected writer. */
    internal suspend fun authorizeRpcBusiness(credentials: LocalGatewayCredentials,
        access: LocalMasterRpcBusinessAccess, requireRecovery: Boolean,
        audience: RoomLocalDisplayRpcAudience? = null): LocalMasterRpcAccessResult =
        submit(RpcBusinessAuthorizationWork(credentials.copyOwned(), access, requireRecovery, audience, null))

    /** Credential DATA is freshly joined to this exact retained SDK original after the
     * actual queue wait. This is not a cached grant or caller-selected identity. */
    internal suspend fun authorizeRpcBusinessOriginal(credentials: LocalGatewayCredentials,
        access: LocalMasterRpcBusinessAccess, requireRecovery: Boolean,
        original: LocalMasterRpcResourceSession,
        audience: RoomLocalDisplayRpcAudience? = null): LocalMasterRpcAccessResult =
        submit(RpcBusinessAuthorizationWork(credentials.copyOwned(), access, requireRecovery, audience, original))

    internal suspend fun readRpcBusiness(credentials: LocalGatewayCredentials, request: ReadRequest,
        audience: RoomLocalDisplayRpcAudience): ReadReply = submit(ReadWork(credentials.copyOwned(), request, audience))

    internal suspend fun executeRpcBusiness(credentials: LocalGatewayCredentials, request: MutationRequest,
        audience: RoomLocalDisplayRpcAudience): MutationReply = submit(MutationWork(credentials.copyOwned(), request, audience))

    internal suspend fun executeLanBusiness(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
        observeLocalWorkflowCall(RuntimeHistoryDiagnosticStage.LOCAL_MUTATION_ENTERED,
            RuntimeHistoryDiagnosticStage.LOCAL_MUTATION_RETURNED) {
            submit(MutationWork(credentials.copyOwned(), request, allowForeignSupervisorAudit = false))
        }

    internal suspend fun executeLanBusinessVerified(credentials: LocalGatewayCredentials, request: MutationRequest): LanBusinessExecuteResult =
        observeLocalWorkflowCall(RuntimeHistoryDiagnosticStage.LOCAL_MUTATION_ENTERED,
            RuntimeHistoryDiagnosticStage.LOCAL_MUTATION_RETURNED) {
            submit(LanBusinessMutationWork(credentials.copyOwned(), request))
        }

    internal suspend fun lookupLanBusinessVerified(
        credentials: LocalGatewayCredentials,
        identity: OperationIdentity,
        resource: LocalMasterRpcResourceSession,
    ): LanBusinessLookupResult =
        observeLocalWorkflowCall(RuntimeHistoryDiagnosticStage.LOCAL_LOOKUP_ENTERED,
            RuntimeHistoryDiagnosticStage.LOCAL_LOOKUP_RETURNED) {
            submit(LanBusinessLookupWork(credentials.copyOwned(), identity, resource))
        }

    internal suspend fun lookupRpcBusiness(credentials: LocalGatewayCredentials, identity: OperationIdentity,
        audience: RoomLocalDisplayRpcAudience): LookupReply = submit(LookupWork(credentials.copyOwned(), identity, audience))

    /** Server-computed confirmation for the original command without an approval selector. */
    override public suspend fun previewActionApproval(
        requestor: LocalGatewayCredentials, request: MutationRequest, retiredApprovalId: DomainId?,
    ): LocalActionApprovalPreviewResult =
        submit(ActionApprovalPreviewWork(requestor.copyOwned(), request, retiredApprovalId))

    /**
     * Retain the original approval ID, command and confirmation digest before submission.
     * Cancelling this wait does not cancel an accepted issuance; recover through the lookup.
     * Only this work's copied password/bearer are cleared, never the caller's originals.
     */
    override public suspend fun issueActionApproval(
        approvalId: DomainId,
        requestor: LocalGatewayCredentials,
        request: MutationRequest,
        confirmationDigest: PayloadDigest,
        approverLogin: LocalLoginIdentifier,
        approverPassword: CharArray,
        retiredApprovalId: DomainId?,
    ): LocalActionApprovalIssueResult {
        currentCoroutineContext().ensureActive()
        if (approverPassword.size !in 4..1024) return LocalActionApprovalIssueResult.Denied(
            LocalActionApprovalDenial.AUTHORIZATION_REFUSED)
        val password = approverPassword.copyOf()
        val work = try {
            val captured = requestor.copyOwned()
            try { ActionApprovalIssueWork(approvalId, captured, request, confirmationDigest, approverLogin, password, retiredApprovalId) }
            catch (failure: Throwable) { captured.bearer.destroy(); throw failure }
        } catch (failure: Throwable) { password.fill('\u0000'); throw failure }
        // Construction transferred ownership to Work; submit handles queue refusal/cancellation,
        // and accepted work retains its copies until the independent service worker finishes.
        return submit(work)
    }

    /** Historical receipt only; current requestor authorization remains mandatory. */
    override public suspend fun lookupActionApproval(
        approvalId: DomainId, requestor: LocalGatewayCredentials, confirmationDigest: PayloadDigest,
    ): LocalActionApprovalStatus =
        submit(ActionApprovalLookupWork(approvalId, requestor.copyOwned(), confirmationDigest))

    /** Explicit permanent retirement; cancellation of the wait retains the original lookup identity. */
    override public suspend fun retireActionApproval(
        approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest,
        confirmationDigest: PayloadDigest,
    ): LocalActionApprovalRetireResult =
        submit(ActionApprovalRetireWork(approvalId, requestor.copyOwned(), request, confirmationDigest))

    override public suspend fun retireActionApprovalAttempt(
        attempt: LocalActionApprovalRetirementAttempt, requestor: LocalGatewayCredentials,
        request: MutationRequest,
    ): LocalActionApprovalRetireResult {
        currentCoroutineContext().ensureActive()
        if (!attempt.matches(request)) return LocalActionApprovalRetireResult.Denied
        return submit(ActionApprovalRetireWork(attempt.approvalId, requestor.copyOwned(), request,
            attempt.confirmationDigest, attempt))
    }

    /** The installed provisioning authority must authorize the complete request digest. */
    override public suspend fun provisionAccount(
        requestId: DomainId,
        definition: LocalAccountProvisioning,
        password: CharArray?,
    ): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (password != null && password.size !in 4..1024) return LocalCredentialAdministrationResult.Denied
        return submit(ProvisionAccountWork(requestId, definition, password?.copyOf()))
    }

    /** Closed original-service work, never the ordinary request-ID provisioning endpoint.
     * A watchdog response is NOT actual completion. Retain this exact worker's cleanup wait,
     * including its non-cancellable actual Room/native completion, before returning to service. */
    internal suspend fun provisionOriginalEmployee(bridge: RoomSelfOwnedEmployeeEnrollments,
        dispatch: NativeLocalEmployeeEnrollmentDispatch, definition: LocalAccountProvisioning,
        password: CharArray?): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (originalEmployeeEnrollments.value !== bridge || credentials !== bridge.administration ||
            password != null && password.size !in 4..1024) return LocalCredentialAdministrationResult.Unavailable
        val work = OriginalEmployeeProvisionWork(bridge, dispatch, definition, password?.copyOf())
        return try { submit(work) } finally { withContext(NonCancellable) { work.actualCleanup.await() } }
    }

    internal suspend fun lookupOriginalEmployee(bridge: RoomSelfOwnedEmployeeEnrollments, requestId: DomainId,
        definition: LocalAccountProvisioning, credentialWasProvided: Boolean): LocalProvisioningStatus {
        currentCoroutineContext().ensureActive()
        if (originalEmployeeEnrollments.value !== bridge || credentials !== bridge.administration) return LocalProvisioningStatus.Unavailable
        val work = OriginalEmployeeLookupWork(bridge, requestId, definition, credentialWasProvided)
        return try { submit(work) } finally { withContext(NonCancellable) { work.actualCleanup.await() } }
    }
    internal suspend fun activateOriginalEmployeePolicy(bridge: RoomSelfOwnedEmployeePolicyActivations,
        retained: com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy,
        onDispatchCreated: (NativeLocalEmployeePolicyActivationDispatch) -> Unit): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (originalEmployeePolicyActivations.value !== bridge || credentials !== bridge.administration)
            return LocalCredentialAdministrationResult.Unavailable
        val work = OriginalEmployeePolicyWork(bridge, retained, nextPolicy, onDispatchCreated)
        return try { submit(work) } finally { withContext(NonCancellable) { work.actualCleanup.await() } }
    }
    internal suspend fun lookupOriginalEmployeePolicy(bridge: RoomSelfOwnedEmployeePolicyActivations, requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy): LocalProvisioningStatus {
        currentCoroutineContext().ensureActive()
        if (originalEmployeePolicyActivations.value !== bridge || credentials !== bridge.administration)
            return LocalProvisioningStatus.Unavailable
        val work = OriginalEmployeePolicyLookupWork(bridge, requestId, nextPolicy)
        return try { submit(work) } finally { withContext(NonCancellable) { work.actualCleanup.await() } }
    }
    internal suspend fun admitOriginalDevice(bridge: RoomSelfOwnedDeviceAdmissions,
        dispatch: NativeLocalDeviceAdmissionDispatch, admission: LocalDeviceAdmission): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (originalDeviceAdmissions.value !== bridge || credentials !== bridge.administration)
            return LocalCredentialAdministrationResult.Unavailable
        val work = OriginalDeviceAdmissionWork(bridge, dispatch, admission)
        return try { submit(work) } finally { withContext(NonCancellable) { work.actualCleanup.await() } }
    }
    internal suspend fun lookupOriginalDeviceAdmission(bridge: RoomSelfOwnedDeviceAdmissions,
        originalActionId: DomainId): LocalProvisioningStatus {
        currentCoroutineContext().ensureActive()
        if (originalDeviceAdmissions.value !== bridge || credentials !== bridge.administration)
            return LocalProvisioningStatus.Unavailable
        val work = OriginalDeviceAdmissionLookupWork(bridge, originalActionId)
        return try { submit(work) } finally { withContext(NonCancellable) { work.actualCleanup.await() } }
    }

    public suspend fun admitDevice(requestId: DomainId, admission: LocalDeviceAdmission): LocalCredentialAdministrationResult =
        submit(AdmitDeviceWork(requestId, admission))

    public suspend fun revokeDevice(
        operator: LocalGatewayCredentials, requestId: DomainId, deviceId: DomainId, expectedRevision: Revision,
    ): LocalCredentialAdministrationResult =
        submit(RevokeDeviceWork(operator.copyOwned(), requestId, deviceId, expectedRevision))

    override public suspend fun lookupAccountProvisioning(requestId: DomainId, definition: LocalAccountProvisioning,
        credentialWasProvided: Boolean): LocalProvisioningStatus =
        submit(AccountProvisioningLookupWork(requestId, definition, credentialWasProvided))

    public suspend fun lookupDeviceAdmission(requestId: DomainId, admission: LocalDeviceAdmission): LocalProvisioningStatus =
        submit(DeviceAdmissionLookupWork(requestId, admission))

    public suspend fun activatePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy): LocalCredentialAdministrationResult =
        submit(ActivatePolicyWork(requestId, nextPolicy))

    public suspend fun lookupPolicyActivation(requestId: DomainId, nextPolicy: ActivatedLocalPolicy): LocalProvisioningStatus =
        submit(PolicyActivationLookupWork(requestId, nextPolicy))

    public suspend fun reactivateAccount(requestId: DomainId, target: LocalAccountReactivation): LocalCredentialAdministrationResult =
        submit(ReactivateAccountWork(requestId, target))

    public suspend fun lookupAccountReactivation(requestId: DomainId, target: LocalAccountReactivation): LocalProvisioningStatus =
        submit(AccountReactivationLookupWork(requestId, target))

    public suspend fun resetCredential(
        operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision, newPassword: CharArray,
    ): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (newPassword.size !in 4..1024) return LocalCredentialAdministrationResult.Denied
        return submit(ResetCredentialWork(operator.copyOwned(), actorId, expectedRevision, newPassword.copyOf()))
    }

    public suspend fun revokeSession(
        operator: LocalGatewayCredentials, actorId: DomainId, sessionId: DomainId, expectedRevision: Revision,
    ): LocalCredentialAdministrationResult =
        submit(RevokeSessionWork(operator.copyOwned(), actorId, sessionId, expectedRevision))

    public suspend fun disableAccount(
        operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision,
    ): LocalCredentialAdministrationResult =
        submit(DisableAccountWork(operator.copyOwned(), actorId, expectedRevision))

    override public suspend fun employeeCreationContext(operator: LocalGatewayCredentials,
        target: LocalEmployeeCreationTargetV1): LocalEmployeeCreationContextResultV1 =
        submit(EmployeeCreationContextWork(operator.copyOwned(), target))

    override public suspend fun captureEmployeeCreationDefinition(operator: LocalGatewayCredentials,
        draft: LocalEmployeeCreationDraftV1): LocalEmployeeCreationDefinitionResultV1 =
        submit(EmployeeCreationDefinitionWork(operator.copyOwned(), draft))

    /** Queue only this exact original. The actual service still owns protected writer/native
     * admission; a missing/incomplete provider retains the interface's unavailable default. */
    override public suspend fun executeEmployeeCreation(operator: LocalGatewayCredentials,
        original: LocalDelegatedEmployeeCreationV1, newPassword: CharArray?): LocalEmployeeCreationExecutionV1 {
        currentCoroutineContext().ensureActive()
        if (original.copyRequestedDefinition().credentialWasProvided != (newPassword != null) ||
            newPassword != null && newPassword.size !in 4..1024) return LocalEmployeeCreationExecutionV1.Denied
        val owned = operator.copyOwned()
        var password: CharArray? = null
        var submitted = false
        try {
            password = newPassword?.copyOf()
            val request = EmployeeCreationExecutionWork(owned, original, password)
            submitted = true // submit disposes inputs on rejection as well as actual completion.
            return submit(request)
        } finally { if (!submitted) { owned.bearer.destroy(); password?.fill('\u0000') } }
    }

    override public suspend fun cancelEmployeeCreation(operator: LocalGatewayCredentials,
        original: LocalDelegatedEmployeeCreationV1): LocalEmployeeCreationCancellationV1 =
        submit(EmployeeCreationCancellationWork(operator.copyOwned(), original))

    override public suspend fun reviewEmployeeCreation(operator: LocalGatewayCredentials,
        original: LocalDelegatedEmployeeCreationV1): LocalEmployeeCreationReviewV1 =
        submit(EmployeeCreationReviewWork(operator.copyOwned(), original))

    /** Queue the exact original read through the operational service owner. The service
     * still authenticates the original creator and current target-bound authority; no
     * lookup result can dispatch creation or settle a pending native child. */
    override public suspend fun lookupEmployeeCreation(operator: LocalGatewayCredentials,
        original: LocalDelegatedEmployeeCreationV1): LocalEmployeeCreationStatusV1 =
        submit(EmployeeCreationLookupWork(operator.copyOwned(), original))

    override public suspend fun readAdministration(operator: LocalGatewayCredentials, query: LocalAdministrationQuery): LocalAdministrationReadResult =
        submit(AdministrationReadWork(operator.copyOwned(), query))

    override public suspend fun lookupAdministration(operator: LocalGatewayCredentials, command: LocalAdministrationCommand): LocalAdministrationStatus =
        submit(AdministrationLookupWork(operator.copyOwned(), command))

    override public suspend fun cancelAdministration(operator: LocalGatewayCredentials, command: LocalAdministrationCommand): LocalAdministrationStatus =
        submit(AdministrationLookupWork(operator.copyOwned(), command, cancel = true))

    override public suspend fun updateEmployeePolicy(
        operator: LocalGatewayCredentials,
        requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalCredentialAdministrationResult =
        submit(EmployeePolicyUpdateWork(operator.copyOwned(), requestId, nextPolicy))

    override public suspend fun administer(operator: LocalGatewayCredentials, command: LocalAdministrationCommand,
        newPassword: CharArray?): LocalCredentialAdministrationResult {
        currentCoroutineContext().ensureActive()
        if (newPassword != null && newPassword.size !in 4..1024) return LocalCredentialAdministrationResult.Denied
        val owned = operator.copyOwned()
        var password: CharArray? = null
        var submitted = false
        try {
            password = newPassword?.copyOf()
            val request = AdministrationWork(owned, command, password)
            submitted = true // submit owns/disposes every admitted and refused work item.
            return submit(request)
        } finally { if (!submitted) { owned.bearer.destroy(); password?.fill('\u0000') } }
    }

    override public suspend fun retainedSerialPublications(credentials: LocalGatewayCredentials):
        LocalCompanyAuthorityResult<List<LocalSerialPrivatePublicationReference>> = submit(SerialRetainedWork(credentials.copyOwned()))

    override public suspend fun prepareSerialAuthority(credentials: LocalGatewayCredentials, requestId: DomainId):
        LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> = submit(SerialAuthorityWork(credentials.copyOwned(), requestId))

    override public suspend fun prepareSerialPublication(credentials: LocalGatewayCredentials, requestId: DomainId,
        proposal: CompanyBusinessPublicationProposal): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> {
        currentCoroutineContext().ensureActive()
        if (proposal.kind !in setOf(CompanyBusinessPublicationKind.SERIAL_AUTHORITY_V1, CompanyBusinessPublicationKind.SERIAL_REGISTRATION_V1))
            return serialUnavailable(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        val owned = credentials.copyOwned()
        var bytes: ByteArray? = null
        var submitted = false
        try {
            val content = proposal.copyCanonicalContent(); bytes = content
            val work = SerialPrepareWork(owned, requestId, proposal.company, proposal.kind, proposal.publicationId, proposal.entityId, content)
            submitted = true
            return submit(work)
        } finally { if (!submitted) { owned.bearer.destroy(); bytes?.fill(0) } }
    }

    override public suspend fun reviewSerialPublication(credentials: LocalGatewayCredentials, requestId: DomainId,
        originRequestId: DomainId, originalActionId: DomainId): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        submit(SerialReviewWork(credentials.copyOwned(), requestId, originRequestId, originalActionId))

    override public suspend fun recoverSerialPublication(credentials: LocalGatewayCredentials, requestId: DomainId,
        originRequestId: DomainId, originalActionId: DomainId): LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> =
        submit(SerialRecoverWork(credentials.copyOwned(), requestId, originRequestId, originalActionId))

    private suspend fun submitInstallation(
        definition: LocalBranchInstallationDefinition, password: CharArray?,
    ): LocalBranchInstallationResult {
        currentCoroutineContext().ensureActive()
        if (installationInitializer == null || mutableHealth.value != LocalMasterEndpointHealth.ACTIVE) {
            return LocalBranchInstallationResult.Unavailable
        }
        if (password != null && password.size !in 4..1024) return LocalBranchInstallationResult.Denied
        if (!installationSlot.tryAcquire()) return if (mutableHealth.value == LocalMasterEndpointHealth.ACTIVE) {
            LocalBranchInstallationResult.Busy
        } else LocalBranchInstallationResult.Unavailable
        var ownedPassword: CharArray? = null
        var work: InstallationWork? = null
        try {
            ownedPassword = password?.copyOf()
            // Pure bounded capture only, BEFORE enqueue and outside every service/provider
            // call. The worker receives no caller-owned definition, collection or password.
            val captured = try { LocalBranchInstallationCodec.snapshotDefinition(definition) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                return LocalBranchInstallationResult.Denied
            }
            currentCoroutineContext().ensureActive()
            work = InstallationWork(captured, ownedPassword)
        } finally {
            if (work == null) {
                ownedPassword?.fill('\u0000')
                installationSlot.release()
            }
        }
        // Ownership transferred to Work. From here only rejection/actual work cleanup releases
        // the permit, never abandonment of this caller's wait on accepted work.
        return submit(checkNotNull(work))
    }

    /**
     * Stop accepting work immediately; queued inputs are cleared. In-flight requests are allowed
     * to finish/recover; an external maintenance owner must await actual quiescence BEFORE closing
     * the DB or releasing custody. This method never claims that the database is already closed.
     */
    public fun stopAccepting() {
        // Deny fresh financial continuations before any close/cancellation/owner side effects.
        // Incurred native facts/obligations remain retained; this does not erase or reclaim them.
        store.denyPhysicalRecording()
        if (mutableHealth.compareAndSet(LocalMasterEndpointHealth.ACTIVE, LocalMasterEndpointHealth.STOPPING)) {
            nativeOriginalScanScheduler?.cancel() // scheduling only; do not cancel accepted native custody work
            readRequests.close()
            requests.close()
            pollRequests.close()
            backgroundRequests.close()
        }
    }

    /** Trusted grouped owner only; a close watchdog must also suppress late worker replies. */
    internal fun retireFromOwner(reason: LocalMasterRetirementReason, afterMarked: () -> Unit): Unit = retire(reason, afterMarked)

    public suspend fun awaitQuiescence() {
        check(mutableHealth.value != LocalMasterEndpointHealth.ACTIVE) { "Stop ingress before awaiting quiescence" }
        for (job in workerJobs) job.join()
        nativeOriginalScanScheduler?.join()
        try {
            check(mutableHealth.value != LocalMasterEndpointHealth.RETIRED) { "Retired service requires OS-level retirement" }
        } finally {
            watchdogJob.cancel()
            serviceJob.cancel()
        }
    }

    private suspend fun <T> submit(work: Work<T>): T {
        var dispatched = false
        try {
            currentCoroutineContext().ensureActive()
            if (mutableHealth.value != LocalMasterEndpointHealth.ACTIVE || work.kind != admittedWork ||
                (work.kind == WorkKind.OPERATIONAL && !store.allowsOperationalIngress()) ||
                (store.retailCashierPreview && !isRetailCashierWork(work))) {
                work.abandon()
                return work.notAdmitted(LocalActionApprovalNoAdmissionReason.ENDPOINT_UNAVAILABLE)
            }
            val targetChannel = when {
                work.isPoll -> pollRequests
                work.readOnly -> readRequests
                else -> requests
            }
            if (!targetChannel.trySend(work).isSuccess) {
                work.abandon()
                return work.notAdmitted(if (mutableHealth.value == LocalMasterEndpointHealth.ACTIVE)
                    LocalActionApprovalNoAdmissionReason.QUEUE_FULL else LocalActionApprovalNoAdmissionReason.ENDPOINT_UNAVAILABLE)
            }
            dispatched = true
            return work.response.receive()
        } catch (cancelled: CancellationException) {
            // Never cancel a dispatched command merely because its reply recipient disappeared.
            // Channel's undelivered hook also covers prompt cancellation after a response was
            // offered but before receive resumed. An abandoned access/refresh pair is destroyed.
            // For the fixed physical work kinds, withdraw original ownership synchronously
            // BEFORE response cancellation/undelivered hooks or any asynchronous UI cleanup.
            // Ordinary accepted command execution remains independent of its caller's wait.
            work.onWaitAbandoned()
            work.response.cancel(cancelled)
            if (!dispatched) work.abandon()
            throw cancelled
        }
    }

    private fun isRetailCashierWork(work: Work<*>): Boolean = when (work) {
        is LoginWork, is RefreshWork, is CurrentWork, is LogoutWork,
        is PhysicalStartWork, is PhysicalPublicationWork -> true
        is MutationWork -> work.audience == null
        is LookupWork -> work.audience == null
        is ReadWork -> work.audience == null
        else -> false
    }

    private fun retire(reason: LocalMasterRetirementReason, afterMarked: (() -> Unit)? = null) {
        store.denyPhysicalRecording()
        if (mutableHealth.getAndSetRetired()) {
            // Arrange physical supervision before cancellation hooks or response receivers can
            // run synchronously. Neither Job.cancel nor a continuation is an OS-retirement fence.
            try { retirement.retire(reason) } catch (_: Throwable) { /* remain retired */ }
            try { afterMarked?.invoke() } finally {
                readRequests.cancel(CancellationException("Local master retired"))
                requests.cancel(CancellationException("Local master retired"))
                pollRequests.cancel(CancellationException("Local master retired"))
                backgroundRequests.cancel(CancellationException("Local master retired"))
                watchdogJob.cancel(CancellationException("Local master retired"))
                serviceJob.cancel(CancellationException("Local master retired"))
            }
        } else afterMarked?.invoke()
    }

    private abstract inner class Work<T> {
        open val kind: WorkKind get() = WorkKind.OPERATIONAL
        open val readOnly: Boolean get() = false
        open val isPoll: Boolean get() = false
        val response = Channel<T>(1, onUndeliveredElement = { discard(it) })
        abstract fun unavailable(): T
        open fun busy(): T = unavailable()
        /** Called only after submit proves this Work was never accepted by the request queue. */
        open fun notAdmitted(reason: LocalActionApprovalNoAdmissionReason): T =
            if (reason == LocalActionApprovalNoAdmissionReason.QUEUE_FULL) busy() else unavailable()
        open fun denied(): T = unavailable()
        abstract suspend fun perform(): T
        open suspend fun performOwned(physicalIngress: PhysicalRecordingOwnedIngress): T = perform()
        open fun clearInput() {}
        open fun discard(value: T) {}
        open fun uncertain(value: T): Boolean = false
        open fun isCommittedChange(value: T): Boolean = false
        open fun onWaitAbandoned() {}

        fun abandon() {
            onWaitAbandoned()
            clearInput()
            respond(unavailable())
        }

        private fun respond(value: T) {
            // trySend failure does not call onUndeliveredElement: retain explicit ownership.
            if (!response.trySend(value).isSuccess) discard(value)
            response.close()
        }

        suspend fun run(physicalIngress: PhysicalRecordingOwnedIngress) {
            // Separate completion state: cancellation of a reply recipient is NOT completion of
            // an in-flight financial request. Conversely, a completed request cannot later have
            // its cancelled watchdog retire an otherwise healthy service.
            val executionFinished = MutableStateFlow(false)
            val watchdog = watchdogScope.launch {
                delay(maximumRequestMillis)
                if (executionFinished.compareAndSet(false, true)) {
                    val stage = if (this@Work is NativeOriginalScanWork)
                        RuntimeHistoryDiagnosticStage.LOCAL_DISCOVERY_DEADLINE
                    else RuntimeHistoryDiagnosticStage.LOCAL_REQUEST_DEADLINE
                    reportRuntimeHistoryStage(stage)
                    retire(LocalMasterRetirementReason.REQUEST_DEADLINE)
                    respond(unavailable())
                }
            }
            try {
                val value = performOwned(physicalIngress)
                if (!executionFinished.compareAndSet(false, true)) {
                    discard(value)
                } else if (uncertain(value)) {
                    retire(LocalMasterRetirementReason.STORAGE_UNCERTAIN)
                    discard(value)
                    respond(unavailable())
                } else if (mutableHealth.value == LocalMasterEndpointHealth.RETIRED) {
                    discard(value)
                    respond(unavailable())
                } else {
                    if (isCommittedChange(value)) notifyCommittedChange()
                    respond(value)
                }
            } catch (cancelled: CancellationException) {
                // The caller's job was never inherited. Cancellation here originated within
                // the service/provider or retirement, not from a disconnected reply recipient.
                // Do not silently lose a worker while leaving a possibly poisoned pool ACTIVE.
                retire(LocalMasterRetirementReason.STORAGE_UNCERTAIN)
                respond(unavailable())
                throw cancelled
            } catch (_: RoomLocalAccessVerificationStorageUncertain) {
                retire(LocalMasterRetirementReason.STORAGE_UNCERTAIN)
                respond(unavailable())
            } catch (_: RoomLocalAccessVerificationBusy) {
                // Saturation is not an invalid password, a COMMIT failure or a poisoned pool.
                if (executionFinished.compareAndSet(false, true)) respond(busy())
            } catch (_: RoomLocalAccessVerificationUnavailable) {
                // Normal peer/eligibility refusal after a known-clean authentication boundary
                // must not take down the branch writer. No principal or command was dispatched.
                if (executionFinished.compareAndSet(false, true)) respond(denied())
            } catch (_: Throwable) {
                retire(LocalMasterRetirementReason.UNEXPECTED_SERVICE_FAILURE)
                respond(unavailable())
            } finally {
                executionFinished.compareAndSet(false, true)
                watchdog.cancel()
                clearInput()
            }
        }
    }

    private inner class InstallationWork(
        val definition: LocalBranchInstallationDefinition, val password: CharArray?,
    ) : Work<LocalBranchInstallationResult>() {
        override val kind: WorkKind get() = WorkKind.INSTALLATION
        private val cleared = MutableStateFlow(false)
        override fun unavailable(): LocalBranchInstallationResult = LocalBranchInstallationResult.Unavailable
        override fun busy(): LocalBranchInstallationResult = LocalBranchInstallationResult.Busy
        override fun denied(): LocalBranchInstallationResult = LocalBranchInstallationResult.Denied
        override suspend fun perform(): LocalBranchInstallationResult {
            val initializer = checkNotNull(installationInitializer)
            return if (password == null) initializer.lookup(definition) else initializer.initialize(definition, password)
        }
        override fun clearInput() {
            if (cleared.compareAndSet(false, true)) {
                password?.fill('\u0000')
                installationSlot.release()
            }
        }
        override fun uncertain(value: LocalBranchInstallationResult): Boolean = value is LocalBranchInstallationResult.StorageUncertain
    }

    private inner class NativeOriginalScanWork(val intake: NativeOriginalIntake) : Work<NativeOriginalWorkerResult>() {
        private val cleared = MutableStateFlow(false)
        override fun unavailable(): NativeOriginalWorkerResult = NativeOriginalWorkerResult.HELD
        override suspend fun perform(): NativeOriginalWorkerResult = NativeOriginalWorkerResult.HELD
        override suspend fun performOwned(physicalIngress: PhysicalRecordingOwnedIngress): NativeOriginalWorkerResult =
            store.enqueueRetainedNativeOriginals(intake, physicalIngress)
        override fun clearInput() { if (cleared.compareAndSet(false, true)) nativeOriginalScanQueued.value = false }
        override fun uncertain(value: NativeOriginalWorkerResult): Boolean = value == NativeOriginalWorkerResult.STORAGE_UNCERTAIN
    }

    private inner class NativeOriginalWork(val intake: NativeOriginalIntake,
        val locator: NativeOriginalIntakeLocator) : Work<NativeOriginalWorkerResult>() {
        private val cleared = MutableStateFlow(false)
        override fun unavailable(): NativeOriginalWorkerResult = NativeOriginalWorkerResult.HELD
        override suspend fun perform(): NativeOriginalWorkerResult = NativeOriginalWorkerResult.HELD
        override suspend fun performOwned(physicalIngress: PhysicalRecordingOwnedIngress): NativeOriginalWorkerResult {
            val result = store.importNativeOriginalFromOwnedIngress(intake, locator, physicalIngress)
            // Only this actual Work return follows the core's complete outer fate,
            // same-native recheck and confirmed release. Held/unknown/cancelled work
            // stays eligible; no background scan or caller can mark it completed.
            completedNativeOriginals.record(locator, result)
            return result
        }
        override fun clearInput() {
            if (!cleared.compareAndSet(false, true)) return
            // Not caller cancellation: clear only after queue refusal/abandonment or actual
            // independent Work cleanup. Retry follows the still-retained native catalogue.
            nativeOriginalRequests.release(locator)
        }
        override fun isCommittedChange(value: NativeOriginalWorkerResult): Boolean = value == NativeOriginalWorkerResult.SETTLED
        override fun uncertain(value: NativeOriginalWorkerResult): Boolean = value == NativeOriginalWorkerResult.STORAGE_UNCERTAIN
    }

    private inner class LifecycleWork(
        val peer: LocalAuthenticatedPeer, val login: LocalLoginIdentifier,
        val password: CharArray, val request: LocalMasterLifecycleRequest,
        val diagnostics: OriginalLifecycleDiagnostics,
    ) : Work<LocalMasterLifecycleResult>() {
        override fun unavailable(): LocalMasterLifecycleResult = LocalMasterLifecycleResult.Unavailable
        override fun busy(): LocalMasterLifecycleResult = LocalMasterLifecycleResult.Busy
        override suspend fun perform(): LocalMasterLifecycleResult = authenticateOriginalLifecycle(
            authentication, checkNotNull(lifecycle), peer, login, password, request, diagnostics)
        override fun clearInput() { password.fill('\u0000') }
        override fun uncertain(value: LocalMasterLifecycleResult): Boolean =
            value is LocalMasterLifecycleResult.StorageUncertain
    }

    private inner class LoginWork(
        val connectionId: DomainId, val login: LocalLoginIdentifier,
        val password: CharArray, val move: Boolean,
    ) : Work<LocalAuthenticationResult>() {
        override fun unavailable(): LocalAuthenticationResult = LocalAuthenticationResult.Unavailable
        override fun busy(): LocalAuthenticationResult = LocalAuthenticationResult.Denied(LocalAuthenticationDenial.SERVICE_BUSY)
        override suspend fun perform(): LocalAuthenticationResult = authentication.signIn(connectionId, login, password, move)
        override fun clearInput() { password.fill('\u0000') }
        override fun discard(value: LocalAuthenticationResult) { value.destroyTokensIfPresent() }
        override fun isCommittedChange(value: LocalAuthenticationResult): Boolean =
            value is LocalAuthenticationResult.Authenticated
        override fun uncertain(value: LocalAuthenticationResult): Boolean = value is LocalAuthenticationResult.StorageUncertain
    }

    private inner class RefreshWork(val credentials: LocalGatewayCredentials) : Work<LocalAuthenticationResult>() {
        override fun unavailable(): LocalAuthenticationResult = LocalAuthenticationResult.Unavailable
        override fun busy(): LocalAuthenticationResult = LocalAuthenticationResult.Denied(LocalAuthenticationDenial.SERVICE_BUSY)
        override suspend fun perform(): LocalAuthenticationResult = authentication.refresh(credentials)
        override fun clearInput() { credentials.bearer.destroy() }
        override fun discard(value: LocalAuthenticationResult) { value.destroyTokensIfPresent() }
        override fun isCommittedChange(value: LocalAuthenticationResult): Boolean =
            value is LocalAuthenticationResult.Authenticated
        override fun uncertain(value: LocalAuthenticationResult): Boolean = value is LocalAuthenticationResult.StorageUncertain
    }

    private inner class RpcBindingWork(val credentials: LocalGatewayCredentials) : Work<RoomRpcBindingResult>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): RoomRpcBindingResult = RoomRpcBindingResult.Unavailable
        override fun denied(): RoomRpcBindingResult = RoomRpcBindingResult.Denied
        override fun busy(): RoomRpcBindingResult = RoomRpcBindingResult.Busy
        override suspend fun perform(): RoomRpcBindingResult =
            (authentication as? RoomLocalAuthenticationService)?.authenticateRpcBinding(credentials) ?: unavailable()
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: RoomRpcBindingResult): Boolean = value is RoomRpcBindingResult.StorageUncertain
    }

    private inner class CurrentWork(val credentials: LocalGatewayCredentials) : Work<LocalSessionViewResult>() {
        override val readOnly: Boolean get() = true
        val actualCleanup = CompletableDeferred<Unit>()
        override fun unavailable(): LocalSessionViewResult = LocalSessionViewResult.Unavailable
        override fun busy(): LocalSessionViewResult = LocalSessionViewResult.Busy
        override suspend fun perform(): LocalSessionViewResult = authentication.current(credentials)
        override fun clearInput() { credentials.bearer.destroy(); actualCleanup.complete(Unit) }
        override fun uncertain(value: LocalSessionViewResult): Boolean = value is LocalSessionViewResult.StorageUncertain
    }

    private inner class LogoutWork(val credentials: LocalGatewayCredentials) : Work<LocalSignOutResult>() {
        override fun unavailable(): LocalSignOutResult = LocalSignOutResult.Unavailable
        override fun busy(): LocalSignOutResult = LocalSignOutResult.Busy
        override suspend fun perform(): LocalSignOutResult = authentication.logout(credentials)
        override fun clearInput() { credentials.bearer.destroy() }
        override fun isCommittedChange(value: LocalSignOutResult): Boolean =
            value is LocalSignOutResult.Revoked
        override fun uncertain(value: LocalSignOutResult): Boolean = value is LocalSignOutResult.StorageUncertain
    }

    private inner class MutationWork(val credentials: LocalGatewayCredentials, val request: MutationRequest,
        val audience: RoomLocalDisplayRpcAudience? = null, val stagedIdentity: OperationIdentity? = null,
        val allowForeignSupervisorAudit: Boolean = true) : Work<MutationReply>() {
        override fun unavailable(): MutationReply = MutationReply.Deferred(request.operationId, DeferredReason.STORAGE_UNCERTAIN)
        override fun busy(): MutationReply = MutationReply.Deferred(request.operationId, DeferredReason.SERVICE_BUSY)
        override fun denied(): MutationReply = MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED)
        override suspend fun perform(): MutationReply = if (stagedIdentity != null)
            MutationReply.Deferred(request.operationId, DeferredReason.WRITER_NOT_QUALIFIED)
            else if (audience == null) {
                originalReadAccess?.let { verifier ->
                    store.executeOrdinaryCollectionAtWriter(
                        credentials, request, verifier, null,
                        allowForeignSupervisorAudit = allowForeignSupervisorAudit,
                    )
                } ?: store.executeInternal(
                    principals.authenticateLocal(credentials), request, null,
                    allowForeignSupervisorAudit = allowForeignSupervisorAudit,
                )
            }
            else store.executeRpcBusiness(principals.authenticateLocal(credentials), request, audience)
        override suspend fun performOwned(physicalIngress: PhysicalRecordingOwnedIngress): MutationReply {
            if (audience != null)
                return store.executeRpcBusiness(principals.authenticateLocal(credentials), request, audience, physicalIngress)
            val verifier = originalReadAccess
            if (verifier != null) {
                val selected = store.executeOrdinaryCollectionAtWriter(
                    credentials, request, verifier, stagedIdentity,
                    allowForeignSupervisorAudit = allowForeignSupervisorAudit,
                )
                if (selected != null) return selected
            }
            if (stagedIdentity != null) return MutationReply.Deferred(request.operationId, DeferredReason.WRITER_NOT_QUALIFIED)
            return store.executeFromOwnedIngress(
                principals.authenticateLocal(credentials), request, physicalIngress,
                allowForeignSupervisorAudit = allowForeignSupervisorAudit,
            )
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun discard(value: MutationReply) {
            (value as? MutationReply.Recorded)?.physicalStart?.denyDelivery()
        }
        override fun isCommittedChange(value: MutationReply): Boolean =
            value is MutationReply.Recorded && !value.replayed
        override fun uncertain(value: MutationReply): Boolean = value is MutationReply.Deferred && value.reason == DeferredReason.STORAGE_UNCERTAIN
    }

    private inner class LanBusinessMutationWork(
        val credentials: LocalGatewayCredentials,
        val request: MutationRequest,
    ) : Work<LanBusinessExecuteResult>() {
        override fun unavailable(): LanBusinessExecuteResult =
            LanBusinessExecuteResult(MutationReply.Deferred(request.operationId, DeferredReason.STORAGE_UNCERTAIN), false, -1L)
        override fun busy(): LanBusinessExecuteResult =
            LanBusinessExecuteResult(MutationReply.Deferred(request.operationId, DeferredReason.SERVICE_BUSY), false, -1L)
        override fun denied(): LanBusinessExecuteResult =
            LanBusinessExecuteResult(MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED), false, -1L)
        override suspend fun perform(): LanBusinessExecuteResult {
            val verifier = originalReadAccess
            if (verifier != null) {
                val verified = store.executeLanBusinessVerifiedAtWriter(credentials, request, verifier)
                if (verified != null) return verified
            }
            val fallback = store.executeInternal(
                principals.authenticateLocal(credentials), request, null,
                allowForeignSupervisorAudit = false,
            )
            return LanBusinessExecuteResult(fallback, false, -1L)
        }
        override suspend fun performOwned(physicalIngress: PhysicalRecordingOwnedIngress): LanBusinessExecuteResult {
            val verifier = originalReadAccess
            if (verifier != null) {
                val verified = store.executeLanBusinessVerifiedAtWriter(credentials, request, verifier)
                if (verified != null) return verified
            }
            val fallback = store.executeFromOwnedIngress(
                principals.authenticateLocal(credentials), request, physicalIngress,
                allowForeignSupervisorAudit = false,
            )
            return LanBusinessExecuteResult(fallback, false, -1L)
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun discard(value: LanBusinessExecuteResult) {
            (value.reply as? MutationReply.Recorded)?.physicalStart?.denyDelivery()
        }
        override fun isCommittedChange(value: LanBusinessExecuteResult): Boolean =
            value.reply is MutationReply.Recorded && !value.reply.replayed
        override fun uncertain(value: LanBusinessExecuteResult): Boolean =
            value.reply is MutationReply.Deferred && value.reply.reason == DeferredReason.STORAGE_UNCERTAIN
    }

    private inner class LanBusinessLookupWork(
        val credentials: LocalGatewayCredentials,
        val identity: OperationIdentity,
        val resource: LocalMasterRpcResourceSession,
    ) : Work<LanBusinessLookupResult>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LanBusinessLookupResult =
            LanBusinessLookupResult(LookupReply.Deferred(identity.operationId, DeferredReason.STORAGE_UNCERTAIN), false, -1L)
        override fun busy(): LanBusinessLookupResult =
            LanBusinessLookupResult(LookupReply.Deferred(identity.operationId, DeferredReason.SERVICE_BUSY), false, -1L)
        override fun denied(): LanBusinessLookupResult =
            LanBusinessLookupResult(LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED), false, -1L)
        override suspend fun perform(): LanBusinessLookupResult {
            if (!resource.current()) return denied()
            val verifier = originalReadAccess
            if (verifier != null) {
                val verified = store.lookupLanBusinessVerifiedAtWriter(credentials, identity, resource, verifier)
                if (verified != null) {
                    currentCoroutineContext().ensureActive()
                    return if (resource.current()) verified else denied()
                }
            }
            return denied()
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: LanBusinessLookupResult): Boolean =
            value.reply is LookupReply.Deferred && value.reply.reason == DeferredReason.STORAGE_UNCERTAIN
    }

    /** Reuses the ACTUAL bounded clean worker, not a client-side planner or a new scope. */
    private inner class PhysicalStartWork(val credentials: LocalGatewayCredentials, val request: MutationRequest,
        val lifetime: PhysicalInteractiveRequestLifetime) : Work<PhysicalFreshStartReply>() {
        private fun refused(reason: DeferredReason): PhysicalFreshStartReply {
            lifetime.deny()
            return PhysicalFreshStartReply(MutationReply.Deferred(request.operationId, reason), null)
        }
        override fun unavailable(): PhysicalFreshStartReply = refused(DeferredReason.STORAGE_UNCERTAIN)
        override fun busy(): PhysicalFreshStartReply = refused(DeferredReason.SERVICE_BUSY)
        override fun denied(): PhysicalFreshStartReply = refused(DeferredReason.AUTHORIZATION_DENIED)
        override suspend fun perform(): PhysicalFreshStartReply = refused(DeferredReason.PHYSICAL_RECORDING_HELD)
        override suspend fun performOwned(physicalIngress: PhysicalRecordingOwnedIngress): PhysicalFreshStartReply {
            val verifier = originalReadAccess
            if (verifier != null) {
                store.startRetailPaymentAtWriter(credentials, request, lifetime, physicalIngress, verifier)?.let { return it }
            }
            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_AUTHENTICATION_ENTERED)
            val principal = principals.authenticateLocal(credentials)
            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_AUTHENTICATION_RETURNED)
            return store.startPhysicalFromOwnedIngress(principal, request, lifetime, physicalIngress)
        }
        override fun onWaitAbandoned() { lifetime.deny() }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun discard(value: PhysicalFreshStartReply) {
            lifetime.deny()
            value.offer?.deny()
            (value.recordedOrDeferred as? MutationReply.Recorded)?.physicalStart?.denyDelivery()
        }
        override fun isCommittedChange(value: PhysicalFreshStartReply): Boolean =
            value.recordedOrDeferred is MutationReply.Recorded && !value.recordedOrDeferred.replayed
        override fun uncertain(value: PhysicalFreshStartReply): Boolean =
            (value.recordedOrDeferred as? MutationReply.Deferred)?.reason == DeferredReason.STORAGE_UNCERTAIN
    }

    private inner class PhysicalPublicationWork(val credentials: LocalGatewayCredentials, val offer: PhysicalInstructionOffer,
        val lifetime: PhysicalInteractiveRequestLifetime) : Work<PhysicalInstructionReply>() {
        override fun unavailable(): PhysicalInstructionReply {
            onWaitAbandoned()
            return PhysicalInstructionReply.StorageUncertain
        }
        override fun busy(): PhysicalInstructionReply = denied()
        override fun denied(): PhysicalInstructionReply {
            onWaitAbandoned()
            return PhysicalInstructionReply.Held
        }
        override suspend fun perform(): PhysicalInstructionReply = denied()
        override suspend fun performOwned(physicalIngress: PhysicalRecordingOwnedIngress): PhysicalInstructionReply {
            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_AUTHENTICATION_ENTERED)
            val principal = principals.authenticateLocal(credentials)
            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_AUTHENTICATION_RETURNED)
            return store.publishPhysicalFromOwnedIngress(principal, offer, lifetime, physicalIngress)
        }
        override fun onWaitAbandoned() { offer.deny(); lifetime.deny() }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun discard(value: PhysicalInstructionReply) {
            onWaitAbandoned()
            (value as? PhysicalInstructionReply.Published)?.instruction?.deny()
        }
        override fun uncertain(value: PhysicalInstructionReply): Boolean = value is PhysicalInstructionReply.StorageUncertain
    }

    private inner class LookupWork(val credentials: LocalGatewayCredentials, val identity: OperationIdentity,
        val audience: RoomLocalDisplayRpcAudience? = null) : Work<LookupReply>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LookupReply = LookupReply.Deferred(identity.operationId, DeferredReason.STORAGE_UNCERTAIN)
        override fun busy(): LookupReply = LookupReply.Deferred(identity.operationId, DeferredReason.SERVICE_BUSY)
        override fun denied(): LookupReply = LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED)
        override suspend fun perform(): LookupReply {
            if (audience != null) return store.lookupRpcBusiness(principals.authenticateLocal(credentials), identity, audience)
            val verifier = originalReadAccess
            if (verifier != null && store.permitsBorrowedLocalLookup(verifier))
                return store.lookupAtWriter(credentials, identity, verifier)
            return store.lookup(principals.authenticateLocal(credentials), identity)
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: LookupReply): Boolean = value is LookupReply.Deferred && value.reason == DeferredReason.STORAGE_UNCERTAIN
    }

    private inner class RpcBusinessAuthorizationWork(val credentials: LocalGatewayCredentials,
        val access: LocalMasterRpcBusinessAccess, val requireRecovery: Boolean,
        val audience: RoomLocalDisplayRpcAudience?,
        val original: LocalMasterRpcResourceSession?) : Work<LocalMasterRpcAccessResult>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LocalMasterRpcAccessResult = LocalMasterRpcAccessResult.UNAVAILABLE
        override fun denied(): LocalMasterRpcAccessResult = LocalMasterRpcAccessResult.DENIED
        override suspend fun perform(): LocalMasterRpcAccessResult {
            if (original != null && !original.current()) {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_SCOPE, IllegalStateException())
                return denied()
            }
            val readAccess = originalReadAccess
            if (readAccess != null && original != null && audience == null &&
                (access.profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS || access.profile == LocalMasterRpcWorkflowProfile.WAREHOUSES)) {
                val result = store.authorizeRpcBusinessAtWriter(credentials, access, requireRecovery, original, readAccess)
                currentCoroutineContext().ensureActive()
                return if (original.current()) result else denied()
            }
            val principal = principals.authenticateLocal(credentials)
            if (original != null) {
                val identity = original.identity
                if (principal == null || principal.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
                    principal.authenticationPurpose != identity.purpose || principal.scope != identity.scope ||
                    principal.actorId != identity.actorId || principal.deviceId != identity.deviceId ||
                    principal.sessionId != identity.sessionId || principal.sessionGeneration != identity.generation ||
                    principal.admissionRevision != identity.admissionRevision) {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PRINCIPAL, IllegalStateException())
                    return denied()
                }
            }
            val result = store.authorizeRpcBusiness(principal, access, requireRecovery, audience)
            currentCoroutineContext().ensureActive()
            return if (original == null || original.current()) result else {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.FINAL_STATE, IllegalStateException())
                denied()
            }
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: LocalMasterRpcAccessResult): Boolean = value == LocalMasterRpcAccessResult.UNAVAILABLE
    }

    private inner class ReadWork(val credentials: LocalGatewayCredentials, val request: ReadRequest,
        val audience: RoomLocalDisplayRpcAudience? = null) : Work<ReadReply>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): ReadReply = ReadReply.Unavailable(ReadFailure.STORAGE_UNCERTAIN)
        override fun busy(): ReadReply = ReadReply.Unavailable(ReadFailure.SERVICE_BUSY)
        override fun denied(): ReadReply = ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
        override suspend fun perform(): ReadReply = if (audience == null) {
            val verifier = originalReadAccess
            if (verifier != null && store.permitsBorrowedLocalLookup(verifier)) {
                store.readAtWriter(credentials, request, verifier)
            } else {
                store.read(principals.authenticateLocal(credentials), request)
            }
        } else {
            store.readRpcBusiness(principals.authenticateLocal(credentials), request, audience)
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: ReadReply): Boolean = value is ReadReply.Unavailable && value.reason == ReadFailure.STORAGE_UNCERTAIN
    }

    /** Same clean bounded workers/deadline and owned credentials as ordinary protected reads. */
    private inner class ChangesReadWork(val credentials: LocalGatewayCredentials,
        val profile: LocalMasterRpcWorkflowProfile, val selection: ReadRequest,
        val cursor: LocalMasterChangeCursorV1?, val snapshot: Boolean,
        val audience: RoomLocalDisplayRpcAudience? = null,
        val resource: LocalMasterRpcResourceSession? = null) : Work<LocalMasterChangesReplyV1>() {
        override val readOnly: Boolean get() = true
        override val isPoll: Boolean get() = !snapshot
        override fun unavailable(): LocalMasterChangesReplyV1 =
            LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
        override fun busy(): LocalMasterChangesReplyV1 =
            LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.SERVICE_BUSY)
        override fun denied(): LocalMasterChangesReplyV1 =
            LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        override suspend fun perform(): LocalMasterChangesReplyV1 {
            if (resource != null && !resource.current()) return denied()
            val readAccess = originalReadAccess
            if (readAccess != null && resource != null && audience == null &&
                (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS || profile == LocalMasterRpcWorkflowProfile.WAREHOUSES)) {
                val result = if (snapshot) store.snapshotRpcOriginal(credentials, profile, selection, cursor, resource, readAccess)
                    else store.pullRpcOriginal(credentials, profile, selection, checkNotNull(cursor), resource, readAccess)
                currentCoroutineContext().ensureActive()
                return if (resource.current()) result else denied()
            }
            val principal = principals.authenticateLocal(credentials)
            if (resource != null && (principal == null || !resource.matchesOriginal(principal))) return denied()
            val result = if (snapshot) {
                if (audience == null) store.snapshot(principal, profile, selection, cursor)
                else store.snapshotRpcBusiness(principal, profile, selection, cursor, audience)
            } else {
                if (audience == null) store.pull(principal, profile, selection, checkNotNull(cursor))
                else store.pullRpcBusiness(principal, profile, selection, checkNotNull(cursor), audience)
            }
            currentCoroutineContext().ensureActive()
            return if (resource == null || resource.current()) result else denied()
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: LocalMasterChangesReplyV1): Boolean =
            value is LocalMasterChangesReplyV1.Unavailable && value.reason == LocalMasterChangesFailureV1.STORAGE_UNCERTAIN
    }

    private inner class ChangesBatchReadWork(val credentials: LocalGatewayCredentials,
        val profile: LocalMasterRpcWorkflowProfile, val selections: List<ReadRequest>,
        val resource: LocalMasterRpcResourceSession?) : Work<LocalMasterChangesBatchReplyV1>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LocalMasterChangesBatchReplyV1 =
            LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
        override fun busy(): LocalMasterChangesBatchReplyV1 =
            LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.SERVICE_BUSY)
        override fun denied(): LocalMasterChangesBatchReplyV1 =
            LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        override suspend fun perform(): LocalMasterChangesBatchReplyV1 {
            if (resource != null && !resource.current()) return denied()
            val readAccess = originalReadAccess
            if (readAccess != null && resource != null &&
                (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS || profile == LocalMasterRpcWorkflowProfile.WAREHOUSES)) {
                val result = store.snapshotBatchRpcOriginal(credentials, profile, selections, resource, readAccess)
                currentCoroutineContext().ensureActive()
                return if (resource.current()) result else denied()
            }
            val principal = principals.authenticateLocal(credentials) ?: return denied()
            if (resource != null && !resource.matchesOriginal(principal)) return denied()
            val result = store.snapshotBatch(principal, profile, selections)
            currentCoroutineContext().ensureActive()
            return if (resource == null || resource.current()) result else denied()
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: LocalMasterChangesBatchReplyV1): Boolean =
            value is LocalMasterChangesBatchReplyV1.Unavailable && value.reason == LocalMasterChangesFailureV1.STORAGE_UNCERTAIN
    }

    private inner class ChangesPullBatchReadWork(val credentials: LocalGatewayCredentials,
        val profile: LocalMasterRpcWorkflowProfile, val items: List<LocalMasterChangesPullItemV1>,
        val resource: LocalMasterRpcResourceSession?) : Work<LocalMasterChangesPullBatchReplyV1>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LocalMasterChangesPullBatchReplyV1 =
            LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
        override fun busy(): LocalMasterChangesPullBatchReplyV1 =
            LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.SERVICE_BUSY)
        override fun denied(): LocalMasterChangesPullBatchReplyV1 =
            LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        override suspend fun perform(): LocalMasterChangesPullBatchReplyV1 {
            if (resource != null && !resource.current()) return denied()
            val readAccess = originalReadAccess
            if (readAccess != null && resource != null && profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
                val result = store.pullBatchRpcOriginal(credentials, profile, items, resource, readAccess)
                currentCoroutineContext().ensureActive()
                return if (resource.current()) result else denied()
            }
            val principal = principals.authenticateLocal(credentials) ?: return denied()
            if (resource != null && !resource.matchesOriginal(principal)) return denied()
            val result = store.pullBatch(principal, profile, items)
            currentCoroutineContext().ensureActive()
            return if (resource == null || resource.current()) result else denied()
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: LocalMasterChangesPullBatchReplyV1): Boolean =
            value is LocalMasterChangesPullBatchReplyV1.Unavailable && value.reason == LocalMasterChangesFailureV1.STORAGE_UNCERTAIN
    }

    private inner class ChangesBusinessAccessWork(val credentials: LocalGatewayCredentials,
        val profile: LocalMasterRpcWorkflowProfile, val selections: List<ReadRequest>,
        val resource: LocalMasterRpcResourceSession,
        val capacityOnly: Boolean) : Work<LocalMasterChangesRpcAuthorizationV1>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LocalMasterChangesRpcAuthorizationV1 =
            LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.UNAVAILABLE, null)
        override fun busy(): LocalMasterChangesRpcAuthorizationV1 = unavailable()
        override fun denied(): LocalMasterChangesRpcAuthorizationV1 =
            LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        override suspend fun perform(): LocalMasterChangesRpcAuthorizationV1 {
            if (!resource.current()) return denied()
            val readAccess = originalReadAccess
            if (readAccess != null && (capacityOnly || selections.isNotEmpty()) &&
                (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS || profile == LocalMasterRpcWorkflowProfile.WAREHOUSES)) {
                val result = if (capacityOnly) store.authorizeChangesCapacityAtWriter(credentials, profile, resource, readAccess)
                    else store.authorizeChangesBusinessAtWriter(credentials, profile, selections, resource, readAccess)
                currentCoroutineContext().ensureActive()
                return if (resource.current()) result else denied()
            }
            val principal = principals.authenticateLocal(credentials) ?: return denied()
            if (!resource.matchesOriginal(principal)) return denied()
            val result = if (capacityOnly) store.authorizeChangesCapacity(principal, profile)
                else if (selections.isEmpty()) LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.MALFORMED_ONLY, null)
                else store.authorizeChangesBusiness(principal, profile, selections)
            currentCoroutineContext().ensureActive()
            return if (resource.current()) result else denied()
        }
        override fun clearInput() { credentials.bearer.destroy() }
        override fun uncertain(value: LocalMasterChangesRpcAuthorizationV1): Boolean = value.result == LocalMasterChangesRpcAccessResultV1.UNAVAILABLE
    }

    private inner class ActionApprovalPreviewWork(
        val requestor: LocalGatewayCredentials, val request: MutationRequest, val retiredApprovalId: DomainId?,
    ) : Work<LocalActionApprovalPreviewResult>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LocalActionApprovalPreviewResult = LocalActionApprovalPreviewResult.Unavailable
        override fun busy(): LocalActionApprovalPreviewResult = LocalActionApprovalPreviewResult.Busy
        override fun denied(): LocalActionApprovalPreviewResult = LocalActionApprovalPreviewResult.Denied
        override suspend fun perform(): LocalActionApprovalPreviewResult = approvals.preview(requestor, request, retiredApprovalId)
        override fun clearInput() { requestor.bearer.destroy() }
        override fun uncertain(value: LocalActionApprovalPreviewResult): Boolean = value is LocalActionApprovalPreviewResult.StorageUncertain
    }

    private inner class ActionApprovalIssueWork(
        val approvalId: DomainId, val requestor: LocalGatewayCredentials, val request: MutationRequest,
        val confirmationDigest: PayloadDigest, val approverLogin: LocalLoginIdentifier, val password: CharArray,
        val retiredApprovalId: DomainId?,
    ) : Work<LocalActionApprovalIssueResult>() {
        override fun unavailable(): LocalActionApprovalIssueResult = LocalActionApprovalIssueResult.Unavailable
        override fun busy(): LocalActionApprovalIssueResult = LocalActionApprovalIssueResult.Busy
        override fun denied(): LocalActionApprovalIssueResult = LocalActionApprovalIssueResult.Denied(LocalActionApprovalDenial.AUTHORIZATION_REFUSED)
        override suspend fun perform(): LocalActionApprovalIssueResult =
            approvals.issue(approvalId, requestor, request, confirmationDigest, approverLogin, password, retiredApprovalId)
        override fun clearInput() { requestor.bearer.destroy(); password.fill('\u0000') }
        override fun isCommittedChange(value: LocalActionApprovalIssueResult): Boolean =
            value is LocalActionApprovalIssueResult.Issued
        override fun uncertain(value: LocalActionApprovalIssueResult): Boolean = value is LocalActionApprovalIssueResult.StorageUncertain
    }

    private inner class ActionApprovalLookupWork(
        val approvalId: DomainId, val requestor: LocalGatewayCredentials, val confirmationDigest: PayloadDigest,
    ) : Work<LocalActionApprovalStatus>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LocalActionApprovalStatus = LocalActionApprovalStatus.Unavailable
        override fun busy(): LocalActionApprovalStatus = LocalActionApprovalStatus.Busy
        override fun denied(): LocalActionApprovalStatus = LocalActionApprovalStatus.Denied
        override suspend fun perform(): LocalActionApprovalStatus = approvals.lookup(approvalId, requestor, confirmationDigest)
        override fun clearInput() { requestor.bearer.destroy() }
        override fun uncertain(value: LocalActionApprovalStatus): Boolean = value is LocalActionApprovalStatus.StorageUncertain
    }

    private inner class ActionApprovalRetireWork(
        val approvalId: DomainId, val requestor: LocalGatewayCredentials, val request: MutationRequest,
        val confirmationDigest: PayloadDigest,
        val attempt: LocalActionApprovalRetirementAttempt? = null,
    ) : Work<LocalActionApprovalRetireResult>() {
        override fun unavailable(): LocalActionApprovalRetireResult = LocalActionApprovalRetireResult.Unavailable
        override fun busy(): LocalActionApprovalRetireResult = LocalActionApprovalRetireResult.Busy
        override fun denied(): LocalActionApprovalRetireResult = LocalActionApprovalRetireResult.Denied
        override fun notAdmitted(reason: LocalActionApprovalNoAdmissionReason): LocalActionApprovalRetireResult =
            attempt?.let { LocalActionApprovalRetireResult.NotAdmitted(it, reason) } ?: super.notAdmitted(reason)
        override suspend fun perform(): LocalActionApprovalRetireResult =
            approvals.retire(approvalId, requestor, request, confirmationDigest)
        override fun clearInput() { requestor.bearer.destroy() }
        override fun isCommittedChange(value: LocalActionApprovalRetireResult): Boolean =
            value is LocalActionApprovalRetireResult.Retired
        override fun uncertain(value: LocalActionApprovalRetireResult): Boolean = value is LocalActionApprovalRetireResult.StorageUncertain
    }

    private abstract inner class CredentialWork : Work<LocalCredentialAdministrationResult>() {
        override fun unavailable(): LocalCredentialAdministrationResult = LocalCredentialAdministrationResult.Unavailable
        override fun busy(): LocalCredentialAdministrationResult = LocalCredentialAdministrationResult.Busy
        override fun isCommittedChange(value: LocalCredentialAdministrationResult): Boolean =
            value is LocalCredentialAdministrationResult.Applied
        override fun uncertain(value: LocalCredentialAdministrationResult): Boolean = value is LocalCredentialAdministrationResult.StorageUncertain
    }

    private inner class ProvisionAccountWork(
        val requestId: DomainId, val definition: LocalAccountProvisioning, val password: CharArray?,
    ) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult = credentials.provisionAccount(requestId, definition, password)
        override fun clearInput() { password?.fill('\u0000') }
    }

    private inner class OriginalEmployeeProvisionWork(
        val bridge: RoomSelfOwnedEmployeeEnrollments, val dispatch: NativeLocalEmployeeEnrollmentDispatch,
        val definition: LocalAccountProvisioning, val password: CharArray?,
    ) : CredentialWork() {
        val actualCleanup = CompletableDeferred<Unit>()
        override suspend fun perform(): LocalCredentialAdministrationResult = withContext(NonCancellable) {
            if (originalEmployeeEnrollments.value !== bridge || credentials !== bridge.administration) unavailable()
            else bridge.administration.provisionOriginalEmployee(dispatch, definition, password)
        }
        override fun clearInput() { password?.fill('\u0000'); actualCleanup.complete(Unit) }
    }
    private inner class OriginalDeviceAdmissionWork(val bridge: RoomSelfOwnedDeviceAdmissions,
        val dispatch: NativeLocalDeviceAdmissionDispatch, val admission: LocalDeviceAdmission) : CredentialWork() {
        val actualCleanup = CompletableDeferred<Unit>()
        override suspend fun perform(): LocalCredentialAdministrationResult = withContext(NonCancellable) {
            if (originalDeviceAdmissions.value !== bridge || credentials !== bridge.administration) unavailable()
            else bridge.administration.admitOriginalDevice(dispatch, admission)
        }
        override fun clearInput() { actualCleanup.complete(Unit) }
    }

    private inner class AdmitDeviceWork(val requestId: DomainId, val admission: LocalDeviceAdmission) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult = credentials.admitDevice(requestId, admission)
    }

    private inner class RevokeDeviceWork(
        val operator: LocalGatewayCredentials, val requestId: DomainId, val deviceId: DomainId, val expectedRevision: Revision,
    ) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult = credentials.revokeDevice(operator, requestId, deviceId, expectedRevision)
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class ActivatePolicyWork(val requestId: DomainId, val nextPolicy: ActivatedLocalPolicy) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult = credentials.activatePolicy(requestId, nextPolicy)
    }
    private inner class OriginalEmployeePolicyWork(
        val bridge: RoomSelfOwnedEmployeePolicyActivations,
        val retained: com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt,
        val nextPolicy: ActivatedLocalPolicy,
        val onDispatchCreated: (NativeLocalEmployeePolicyActivationDispatch) -> Unit,
    ) : CredentialWork() {
        val actualCleanup = CompletableDeferred<Unit>()
        override suspend fun perform(): LocalCredentialAdministrationResult = withContext(NonCancellable) {
            if (originalEmployeePolicyActivations.value !== bridge || credentials !== bridge.administration) {
                return@withContext unavailable()
            }
            val dispatch = try {
                bridge.beginOriginalDispatch(retained)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: com.ukkera.pos.security.NativeHistoryUnavailable) {
                return@withContext if (failure.reason == com.ukkera.pos.security.SelfOwnedInstallationFailureV1.BUSY) {
                    LocalCredentialAdministrationResult.Busy
                } else {
                    LocalCredentialAdministrationResult.Unavailable
                }
            } catch (_: Exception) {
                return@withContext LocalCredentialAdministrationResult.Unavailable
            }
            onDispatchCreated(dispatch)
            bridge.administration.activateOriginalEmployeePolicy(dispatch, nextPolicy)
        }
        override fun clearInput() { actualCleanup.complete(Unit) }
    }

    private inner class ReactivateAccountWork(val requestId: DomainId, val target: LocalAccountReactivation) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult = credentials.reactivateAccount(requestId, target)
    }

    private abstract inner class ProvisioningLookupWork : Work<LocalProvisioningStatus>() {
        override fun unavailable(): LocalProvisioningStatus = LocalProvisioningStatus.Unavailable
        override fun busy(): LocalProvisioningStatus = LocalProvisioningStatus.Busy
        override fun uncertain(value: LocalProvisioningStatus): Boolean = value is LocalProvisioningStatus.StorageUncertain
    }

    private inner class AccountProvisioningLookupWork(val requestId: DomainId, val definition: LocalAccountProvisioning,
        val credentialWasProvided: Boolean) : ProvisioningLookupWork() {
        override suspend fun perform(): LocalProvisioningStatus = credentials.lookupAccountProvisioning(requestId, definition, credentialWasProvided)
    }

    private inner class OriginalEmployeeLookupWork(val bridge: RoomSelfOwnedEmployeeEnrollments, val requestId: DomainId,
        val definition: LocalAccountProvisioning, val credentialWasProvided: Boolean) : ProvisioningLookupWork() {
        val actualCleanup = CompletableDeferred<Unit>()
        override suspend fun perform(): LocalProvisioningStatus = withContext(NonCancellable) {
            if (originalEmployeeEnrollments.value !== bridge || credentials !== bridge.administration) unavailable()
            else bridge.administration.lookupOriginalEmployee(bridge.native.provisioning, requestId, definition, credentialWasProvided)
        }
        override fun clearInput() { actualCleanup.complete(Unit) }
    }
    private inner class OriginalDeviceAdmissionLookupWork(val bridge: RoomSelfOwnedDeviceAdmissions,
        val originalActionId: DomainId) : ProvisioningLookupWork() {
        val actualCleanup = CompletableDeferred<Unit>()
        override suspend fun perform(): LocalProvisioningStatus = withContext(NonCancellable) {
            if (originalDeviceAdmissions.value !== bridge || credentials !== bridge.administration) unavailable()
            else bridge.administration.lookupOriginalDeviceAdmission(bridge.native, originalActionId)
        }
        override fun clearInput() { actualCleanup.complete(Unit) }
    }

    private inner class DeviceAdmissionLookupWork(val requestId: DomainId, val admission: LocalDeviceAdmission) : ProvisioningLookupWork() {
        override suspend fun perform(): LocalProvisioningStatus = credentials.lookupDeviceAdmission(requestId, admission)
    }

    private inner class PolicyActivationLookupWork(val requestId: DomainId, val nextPolicy: ActivatedLocalPolicy) : ProvisioningLookupWork() {
        override suspend fun perform(): LocalProvisioningStatus = credentials.lookupPolicyActivation(requestId, nextPolicy)
    }
    private inner class OriginalEmployeePolicyLookupWork(val bridge: RoomSelfOwnedEmployeePolicyActivations,
        val requestId: DomainId, val nextPolicy: ActivatedLocalPolicy) : ProvisioningLookupWork() {
        val actualCleanup = CompletableDeferred<Unit>()
        override suspend fun perform(): LocalProvisioningStatus = withContext(NonCancellable) {
            if (originalEmployeePolicyActivations.value !== bridge || credentials !== bridge.administration) unavailable()
            else bridge.administration.lookupOriginalEmployeePolicy(bridge.native.provisioning, requestId, nextPolicy)
        }
        override fun clearInput() { actualCleanup.complete(Unit) }
    }

    private inner class AccountReactivationLookupWork(val requestId: DomainId, val target: LocalAccountReactivation) : ProvisioningLookupWork() {
        override suspend fun perform(): LocalProvisioningStatus = credentials.lookupAccountReactivation(requestId, target)
    }

    private inner class ResetCredentialWork(
        val operator: LocalGatewayCredentials, val actorId: DomainId, val expectedRevision: Revision, val password: CharArray,
    ) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult = credentials.resetCredential(operator, actorId, expectedRevision, password)
        override fun clearInput() { operator.bearer.destroy(); password.fill('\u0000') }
    }

    private inner class RevokeSessionWork(
        val operator: LocalGatewayCredentials, val actorId: DomainId, val sessionId: DomainId, val expectedRevision: Revision,
    ) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult = credentials.revokeSession(operator, actorId, sessionId, expectedRevision)
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class DisableAccountWork(
        val operator: LocalGatewayCredentials, val actorId: DomainId, val expectedRevision: Revision,
    ) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult = credentials.disableAccount(operator, actorId, expectedRevision)
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class AdministrationWork(val operator: LocalGatewayCredentials,
        val command: LocalAdministrationCommand, val password: CharArray?) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult =
            administration?.administer(operator, command, password) ?: LocalCredentialAdministrationResult.Unavailable
        override fun clearInput() { operator.bearer.destroy(); password?.fill('\u0000') }
    }

    private inner class EmployeePolicyUpdateWork(
        val operator: LocalGatewayCredentials,
        val requestId: DomainId,
        val nextPolicy: ActivatedLocalPolicy,
    ) : CredentialWork() {
        override suspend fun perform(): LocalCredentialAdministrationResult =
            administration?.updateEmployeePolicy(operator, requestId, nextPolicy) ?: LocalCredentialAdministrationResult.Unavailable
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class EmployeeCreationExecutionWork(val operator: LocalGatewayCredentials,
        val original: LocalDelegatedEmployeeCreationV1, val password: CharArray?) : Work<LocalEmployeeCreationExecutionV1>() {
        override fun unavailable(): LocalEmployeeCreationExecutionV1 = LocalEmployeeCreationExecutionV1.Unavailable
        override fun busy(): LocalEmployeeCreationExecutionV1 = LocalEmployeeCreationExecutionV1.Busy
        override fun denied(): LocalEmployeeCreationExecutionV1 = LocalEmployeeCreationExecutionV1.Denied
        override fun isCommittedChange(value: LocalEmployeeCreationExecutionV1): Boolean =
            value is LocalEmployeeCreationExecutionV1.Inserted
        override fun uncertain(value: LocalEmployeeCreationExecutionV1): Boolean = value is LocalEmployeeCreationExecutionV1.StorageUncertain
        override suspend fun perform(): LocalEmployeeCreationExecutionV1 =
            administration?.executeEmployeeCreation(operator, original, password) ?: LocalEmployeeCreationExecutionV1.Unavailable
        override fun clearInput() { operator.bearer.destroy(); password?.fill('\u0000') }
    }

    private inner class EmployeeCreationCancellationWork(val operator: LocalGatewayCredentials,
        val original: LocalDelegatedEmployeeCreationV1) : Work<LocalEmployeeCreationCancellationV1>() {
        override fun unavailable(): LocalEmployeeCreationCancellationV1 = LocalEmployeeCreationCancellationV1.Unavailable
        override fun busy(): LocalEmployeeCreationCancellationV1 = LocalEmployeeCreationCancellationV1.Busy
        override fun denied(): LocalEmployeeCreationCancellationV1 = LocalEmployeeCreationCancellationV1.Denied
        override fun isCommittedChange(value: LocalEmployeeCreationCancellationV1): Boolean =
            value is LocalEmployeeCreationCancellationV1.Recorded
        override fun uncertain(value: LocalEmployeeCreationCancellationV1): Boolean = value is LocalEmployeeCreationCancellationV1.StorageUncertain
        override suspend fun perform(): LocalEmployeeCreationCancellationV1 =
            administration?.cancelEmployeeCreation(operator, original) ?: LocalEmployeeCreationCancellationV1.Unavailable
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class EmployeeCreationContextWork(val operator: LocalGatewayCredentials,
        val target: LocalEmployeeCreationTargetV1) : Work<LocalEmployeeCreationContextResultV1>() {
        override fun unavailable(): LocalEmployeeCreationContextResultV1 = LocalEmployeeCreationContextResultV1.Unavailable
        override fun busy(): LocalEmployeeCreationContextResultV1 = LocalEmployeeCreationContextResultV1.Busy
        override fun denied(): LocalEmployeeCreationContextResultV1 = LocalEmployeeCreationContextResultV1.Denied
        override fun uncertain(value: LocalEmployeeCreationContextResultV1): Boolean = value is LocalEmployeeCreationContextResultV1.StorageUncertain
        override suspend fun perform(): LocalEmployeeCreationContextResultV1 =
            administration?.employeeCreationContext(operator, target) ?: LocalEmployeeCreationContextResultV1.Unavailable
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class EmployeeCreationDefinitionWork(val operator: LocalGatewayCredentials,
        val draft: LocalEmployeeCreationDraftV1) : Work<LocalEmployeeCreationDefinitionResultV1>() {
        override fun unavailable(): LocalEmployeeCreationDefinitionResultV1 = LocalEmployeeCreationDefinitionResultV1.Unavailable
        override fun busy(): LocalEmployeeCreationDefinitionResultV1 = LocalEmployeeCreationDefinitionResultV1.Busy
        override fun denied(): LocalEmployeeCreationDefinitionResultV1 = LocalEmployeeCreationDefinitionResultV1.Denied
        override fun isCommittedChange(value: LocalEmployeeCreationDefinitionResultV1): Boolean =
            value is LocalEmployeeCreationDefinitionResultV1.Captured
        override fun uncertain(value: LocalEmployeeCreationDefinitionResultV1): Boolean = value is LocalEmployeeCreationDefinitionResultV1.StorageUncertain
        override suspend fun perform(): LocalEmployeeCreationDefinitionResultV1 =
            administration?.captureEmployeeCreationDefinition(operator, draft) ?: LocalEmployeeCreationDefinitionResultV1.Unavailable
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class EmployeeCreationReviewWork(val operator: LocalGatewayCredentials,
        val original: LocalDelegatedEmployeeCreationV1) : Work<LocalEmployeeCreationReviewV1>() {
        override fun unavailable(): LocalEmployeeCreationReviewV1 = LocalEmployeeCreationReviewV1.Unavailable
        override fun busy(): LocalEmployeeCreationReviewV1 = LocalEmployeeCreationReviewV1.Busy
        override fun uncertain(value: LocalEmployeeCreationReviewV1): Boolean = value is LocalEmployeeCreationReviewV1.StorageUncertain
        override suspend fun perform(): LocalEmployeeCreationReviewV1 =
            administration?.reviewEmployeeCreation(operator, original) ?: LocalEmployeeCreationReviewV1.Unavailable
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class EmployeeCreationLookupWork(val operator: LocalGatewayCredentials,
        val original: LocalDelegatedEmployeeCreationV1) : Work<LocalEmployeeCreationStatusV1>() {
        override fun unavailable(): LocalEmployeeCreationStatusV1 = LocalEmployeeCreationStatusV1.Unavailable
        override fun busy(): LocalEmployeeCreationStatusV1 = LocalEmployeeCreationStatusV1.Busy
        override fun uncertain(value: LocalEmployeeCreationStatusV1): Boolean = value is LocalEmployeeCreationStatusV1.StorageUncertain
        override suspend fun perform(): LocalEmployeeCreationStatusV1 =
            administration?.lookupEmployeeCreation(operator, original) ?: LocalEmployeeCreationStatusV1.Unavailable
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class AdministrationReadWork(val operator: LocalGatewayCredentials,
        val query: LocalAdministrationQuery) : Work<LocalAdministrationReadResult>() {
        override val readOnly: Boolean get() = true
        override fun unavailable(): LocalAdministrationReadResult = LocalAdministrationReadResult.Unavailable
        override fun busy(): LocalAdministrationReadResult = LocalAdministrationReadResult.Busy
        override fun uncertain(value: LocalAdministrationReadResult): Boolean = value is LocalAdministrationReadResult.StorageUncertain
        override suspend fun perform(): LocalAdministrationReadResult =
            administration?.readAdministration(operator, query) ?: LocalAdministrationReadResult.Unavailable
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class AdministrationLookupWork(val operator: LocalGatewayCredentials,
        val command: LocalAdministrationCommand, val cancel: Boolean = false) : Work<LocalAdministrationStatus>() {
        override val readOnly: Boolean get() = !cancel
        override fun unavailable(): LocalAdministrationStatus = LocalAdministrationStatus.Unavailable
        override fun busy(): LocalAdministrationStatus = LocalAdministrationStatus.Busy
        override fun isCommittedChange(value: LocalAdministrationStatus): Boolean =
            cancel && value is LocalAdministrationStatus.Cancelled
        override fun uncertain(value: LocalAdministrationStatus): Boolean = value is LocalAdministrationStatus.StorageUncertain
        override suspend fun perform(): LocalAdministrationStatus =
            if (cancel) administration?.cancelAdministration(operator, command) ?: LocalAdministrationStatus.Unavailable
            else administration?.lookupAdministration(operator, command) ?: LocalAdministrationStatus.Unavailable
        override fun clearInput() { operator.bearer.destroy() }
    }

    private fun serialUnavailable(reason: SelfOwnedInstallationFailureV1): LocalCompanyAuthorityResult.Unavailable =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, reason)

    /** Authentication runs on the existing clean worker BEFORE the original loans mutex. */
    private abstract inner class SerialWork<T>(val operator: LocalGatewayCredentials) : Work<LocalCompanyAuthorityResult<T>>() {
        override fun unavailable(): LocalCompanyAuthorityResult<T> = serialUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        override fun denied(): LocalCompanyAuthorityResult<T> = serialUnavailable(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        override fun uncertain(value: LocalCompanyAuthorityResult<T>): Boolean =
            value is LocalCompanyAuthorityResult.Unavailable && value.nativeReason == SelfOwnedInstallationFailureV1.STATE_UNCERTAIN
        final override suspend fun perform(): LocalCompanyAuthorityResult<T> {
            val service = originalSerialPublications.value ?: return unavailable()
            val principal = principals.authenticateLocal(operator) ?: return denied()
            return performAuthenticated(service, principal)
        }
        abstract suspend fun performAuthenticated(service: RoomSelfOwnedSerialPublications,
            principal: LocalEmployeePrincipal): LocalCompanyAuthorityResult<T>
        override fun clearInput() { operator.bearer.destroy() }
    }

    private inner class SerialRetainedWork(operator: LocalGatewayCredentials) : SerialWork<List<LocalSerialPrivatePublicationReference>>(operator) {
        override suspend fun performAuthenticated(service: RoomSelfOwnedSerialPublications,
            principal: LocalEmployeePrincipal): LocalCompanyAuthorityResult<List<LocalSerialPrivatePublicationReference>> = service.retained(principal)
    }

    private inner class SerialAuthorityWork(operator: LocalGatewayCredentials, val requestId: DomainId) : SerialWork<CompanyBusinessPublicationAction>(operator) {
        override suspend fun performAuthenticated(service: RoomSelfOwnedSerialPublications,
            principal: LocalEmployeePrincipal): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> = service.prepareAuthority(principal, requestId)
        override fun discard(value: LocalCompanyAuthorityResult<CompanyBusinessPublicationAction>) {
            if (value is LocalCompanyAuthorityResult.Value) value.value.discardUndeliveredSerialContent()
        }
        override fun isCommittedChange(value: LocalCompanyAuthorityResult<CompanyBusinessPublicationAction>): Boolean =
            value is LocalCompanyAuthorityResult.Value
    }

    private inner class SerialPrepareWork(operator: LocalGatewayCredentials, val requestId: DomainId, val company: CompanyScope,
        val publicationKind: CompanyBusinessPublicationKind, val publicationId: DomainId, val entityId: DomainId, val content: ByteArray) :
        SerialWork<CompanyBusinessPublicationAction>(operator) {
        override suspend fun performAuthenticated(service: RoomSelfOwnedSerialPublications,
            principal: LocalEmployeePrincipal): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
            service.prepare(principal, requestId, CompanyBusinessPublicationProposal(company, publicationKind, publicationId, entityId, content))
        override fun clearInput() { super.clearInput(); content.fill(0) }
        override fun discard(value: LocalCompanyAuthorityResult<CompanyBusinessPublicationAction>) {
            if (value is LocalCompanyAuthorityResult.Value) value.value.discardUndeliveredSerialContent()
        }
        override fun isCommittedChange(value: LocalCompanyAuthorityResult<CompanyBusinessPublicationAction>): Boolean =
            value is LocalCompanyAuthorityResult.Value
    }

    private inner class SerialReviewWork(operator: LocalGatewayCredentials, val requestId: DomainId,
        val originRequestId: DomainId, val actionId: DomainId) : SerialWork<CompanyBusinessPublicationAction>(operator) {
        override suspend fun performAuthenticated(service: RoomSelfOwnedSerialPublications,
            principal: LocalEmployeePrincipal): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
            service.review(principal, requestId, originRequestId, actionId)
        override fun discard(value: LocalCompanyAuthorityResult<CompanyBusinessPublicationAction>) {
            if (value is LocalCompanyAuthorityResult.Value) value.value.discardUndeliveredSerialContent()
        }
        override fun isCommittedChange(value: LocalCompanyAuthorityResult<CompanyBusinessPublicationAction>): Boolean =
            value is LocalCompanyAuthorityResult.Value
    }

    private inner class SerialRecoverWork(operator: LocalGatewayCredentials, val requestId: DomainId,
        val originRequestId: DomainId, val actionId: DomainId) : SerialWork<CompanyBusinessPublicationOutput>(operator) {
        override suspend fun performAuthenticated(service: RoomSelfOwnedSerialPublications,
            principal: LocalEmployeePrincipal): LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> =
            service.recover(principal, requestId, originRequestId, actionId)
        override fun discard(value: LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput>) {
            if (value is LocalCompanyAuthorityResult.Value) value.value.discardUndeliveredSerialContent()
        }
        override fun isCommittedChange(value: LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput>): Boolean =
            value is LocalCompanyAuthorityResult.Value
    }

    private companion object {
        const val FOREGROUND_GRACE_MS = 250L
        const val MAX_BACKGROUND_DEFER_MS = 1_000L
        const val MAX_FOREGROUND_STREAK_BEFORE_BACKGROUND = 8
        const val MAX_WRITE_DEFER_MS = 250L
        const val MAX_READ_STREAK_BEFORE_WRITE = 4
        const val MAX_POLL_DEFER_MS = 200L
        const val MAX_FOREGROUND_STREAK_BEFORE_POLL = 8
    }
}

private fun LocalGatewayCredentials.copyOwned(): LocalGatewayCredentials =
    bearer.useBytes { LocalGatewayCredentials(connectionId, OpaqueCredential(it)) }

private fun LocalAuthenticationResult.destroyTokensIfPresent() {
    if (this is LocalAuthenticationResult.Authenticated) tokens.destroy()
}

private fun MutableStateFlow<LocalMasterEndpointHealth>.getAndSetRetired(): Boolean {
    while (true) {
        val current = value
        if (current == LocalMasterEndpointHealth.RETIRED) return false
        if (compareAndSet(current, LocalMasterEndpointHealth.RETIRED)) return true
    }
}
