package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupCompanyView
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceTargetInput
import com.ukkera.pos.app.setup.LocalSetupLanDiscoveredMaster
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanRole
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupNativeView
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupReceiptView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalBranchInstallationReceiptV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyAuthorityView
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalEmployeeEnrollmentAction
import com.ukkera.pos.security.LocalEmployeePolicyActivationPhase
import com.ukkera.pos.security.LocalProvisioner
import com.ukkera.pos.security.LocalProvisionerCompanyView
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeMaterialView
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin

/**
 * Owns native handle wrappers ([OwnedNative], [Provisioner], [Target], [FreshDeviceTarget],
 * [LanAttachment], [LanHost], [LanClient]), one-shot denial/close serialization, and
 * acquisition/close custody transitions for [LocalSetupCoordinator].
 */
internal sealed class OwnedNative {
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
        try {
            deny()
            outcome.complete(Unit)
        } catch (failure: Throwable) {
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
        outcomes.forEach {
            runCatching { it.await() }.onFailure { failure ->
                if (failure is CancellationException) throw failure
            }
        }
    }

    suspend fun closeOnce() {
        val (existing, outcome) = withSetupLock(denialGate) {
            val current = closeResult
            if (current != null) {
                current to null
            } else {
                val created = CompletableDeferred<Unit>()
                closeResult = created
                null to created
            }
        }
        if (existing != null) {
            existing.await()
            return
        }
        val owned = checkNotNull(outcome)
        try {
            closeActual()
            owned.complete(Unit)
        } catch (failure: Throwable) {
            owned.completeExceptionally(failure)
            throw failure
        }
    }
}

internal sealed class LanAttachment(
    val owner: OwnedNative,
    var settings: LocalSetupLanSettings,
    val retainedScope: CoroutineScope,
    val role: LocalSetupLanRole,
) {
    abstract val captured: Boolean
    var status: LocalSetupLanStatus = if (role == LocalSetupLanRole.HOST) {
        LocalSetupLanStatus.STARTING
    } else {
        LocalSetupLanStatus.CONNECTING
    }
    var endpoint: LocalSetupLanEndpoint? = null
    var observedEndpoint: LocalSetupLanEndpoint? = null
    var closeResult: CompletableDeferred<Unit>? = null
    val canObserve: Boolean
        get() = closeResult == null && status in setOf(
            LocalSetupLanStatus.STARTING,
            LocalSetupLanStatus.CONNECTING,
            LocalSetupLanStatus.LISTENING,
            LocalSetupLanStatus.CONNECTED,
        )

    suspend fun closeActual() {
        check(captured) { "Original LAN attachment construction cleanup remains unconfirmed" }
        closeReturned()
    }

    protected abstract suspend fun closeReturned()
}

internal class LanHost(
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

internal class LanClient(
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
    var livenessProbeJob: Job? = null
    var connectedOnce: Boolean = false
    var preparedOnce: Boolean = false
    var automaticResumeRequested: Boolean = false
    var authentication: LocalSetupLanAuthentication? = null
    var authenticationPublished: Boolean = false
    var authenticationDenialFailure: Throwable? = null
    var networkReselectionRequired: Boolean = false
    var observedNonEmptyLanNetworks: Boolean = false
    var waitingForNetworkInterfaceLogged: Boolean = false
    var consecutiveDirectRecoveryFailures: Int = 0
    override val captured: Boolean get() = acquired != null
    val value: LocalSetupLanClient get() = checkNotNull(acquired)
    fun capture(actual: LocalSetupLanClient) { acquired = actual }
    override suspend fun closeReturned() { value.close() }
}

internal class Provisioner : OwnedNative() {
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

internal class FreshDeviceTarget(val original: LocalSetupFreshDeviceTargetOriginal) : OwnedNative() {
    @Volatile private var acquired: LocalSetupFreshDeviceTarget? = null
    val value: LocalSetupFreshDeviceTarget get() = checkNotNull(acquired)
    @Volatile var lanTransferEntered: Boolean = false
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

internal class Target(private val services: LocalSetupNativeServices) : OwnedNative() {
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
    val confirmedFreshPairingRequests: MutableSet<DomainId> = mutableSetOf()
    val confirmedDeviceAdmissionTerminals: MutableSet<DomainId> = mutableSetOf()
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

internal class SetupNativeOwnership(private val host: SetupCoordinatorHost) {

    suspend fun acquireProvisioner(originalOnly: Boolean): Provisioner? {
        // Construct and retain the cleanup holder BEFORE the factory can transfer ownership.
        // No wrapper/lambda/registry construction may intervene after its positive return.
        val owner = Provisioner()
        if (!reserveAcquisition(owner)) return null
        try {
            val result = host.services.openProvisioner(originalOnly)
            return when (result) {
                is LocalProvisionerOpenResult.Opened -> {
                    owner.capture(result.provisioner) // First: direct reference retention only.
                    retainNative(owner)
                    owner
                }
                is LocalProvisionerOpenResult.Unavailable -> { host.acquisitionFailure(result.reason); null }
            }
        } catch (failure: Throwable) {
            // The registered holder, not the unwinding stack, owns the exact returned handle.
            // Service null-publication precedes denial, active-work drain and watched close.
            try { host.requestRetirement() } finally { throw failure }
        }
    }

    suspend fun acquireTarget(preparation: Boolean): Target? {
        val owner = Target(host.services)
        if (!reserveAcquisition(owner)) return null
        try {
            val result = host.services.openTarget(preparation)
            return when (result) {
                is SelfOwnedNativeOpenResult.Opened -> {
                    owner.capture(result.context) // Before checks, callbacks or result delivery.
                    retainNative(owner)
                    owner
                }
                is SelfOwnedNativeOpenResult.Unresolved -> { host.acquisitionFailure(result.reason); null }
            }
        } catch (failure: Throwable) {
            try { host.requestRetirement() } finally { throw failure }
        }
    }

    suspend fun acquireFreshTarget(
        original: LocalSetupFreshDeviceTargetOriginal,
        preparation: LocalSetupFreshDeviceTargetInput?,
    ): FreshDeviceTarget? {
        val owner = FreshDeviceTarget(original)
        if (!reserveAcquisition(owner)) return null
        try {
            val opened = if (preparation == null) host.services.openOriginalFreshDeviceTarget()
            else host.services.prepareFreshDeviceTarget(preparation.scope, preparation.capabilities)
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
                        withSetupLock(host.gate) {
                            if (host.native === owner) {
                                host.native = null
                                host.acquisitionCloseUnobserved = false
                            }
                        }
                        val detectedRole = runCatching { host.services.inspectExistingLocalRoleState() }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrDefault(com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE)
                        withSetupLock(host.gate) {
                            host.existingLocalRoleEpoch += 1L
                            host.existingLocalRoleState = detectedRole
                        }
                        host.change {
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
                        host.change {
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
            try { host.requestRetirement() } finally { throw failure }
        }
    }

    fun reserveAcquisition(owner: OwnedNative): Boolean = withSetupLock(host.gate) {
        if (host.retiring) return@withSetupLock false
        requireOriginal(host.lanAttachment == null)
        check(host.native == null && !host.acquisitionCloseUnobserved)
        host.native = owner // Partial ownership is retained before entering either actual factory.
        host.acquisitionCloseUnobserved = true
        true
    }

    fun retainNative(owner: OwnedNative) = withSetupLock(host.gate) {
        check(host.native === owner) // Already retained; never replace another generation.
        host.acquisitionCloseUnobserved = false
        // No denial callback here: a concurrent retirement may still be unpublishing the
        // service. That path waits for this admitted Work, then denies/closes this holder.
        // Every acquisition caller checks continueWork() before using the returned owner.
    }

    fun beginAttachment(target: Target) = withSetupLock(host.gate) {
        check(host.native === target && !host.acquisitionCloseUnobserved)
        target.beginAttachment()
        host.acquisitionCloseUnobserved = true
    }

    suspend fun closeNativeOwner(owner: OwnedNative) {
        withSetupLock(host.gate) {
            check(host.native === owner)
            host.view = host.view.copy(work = LocalSetupWork.CLOSING_NATIVE_OWNER)
            host.publishLocked()
        }
        try {
            withSetupLock(host.gate) { host.lanAttachment?.takeIf { it.owner === owner } }
                ?.let { host.lanAttachmentCoordinator.closeLanOwned(it) }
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
        } catch (failure: Throwable) {
            withSetupLock(host.gate) { host.problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) }
            host.requestRetirement()
            throw failure
        }
        withSetupLock(host.gate) {
            check(host.native === owner)
            host.native = null
            // Also acknowledges a captured owner whose post-capture handoff failed. An empty
            // holder cannot reach here: closeActual requires the genuine returned handle.
            host.acquisitionCloseUnobserved = false
            host.foundingAction = null
            if (!host.retiring) host.view = host.view.copy(work = host.activeWorkKind)
            host.publishLocked()
        }
    }

    fun requireProvisioner(): Provisioner = (host.native as? Provisioner) ?: throw SetupOriginalRequired()

    fun requireTarget(): Target = (host.native as? Target) ?: throw SetupOriginalRequired()
}

internal fun requireOriginal(value: Boolean) {
    if (!value) throw SetupOriginalRequired()
}

internal fun authorityProblem(result: LocalCompanyAuthorityResult.Unavailable): LocalSetupProblem =
    result.nativeReason?.toSetupProblem() ?: when (result.reason) {
        LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED -> LocalSetupProblem.HEAD_ENROLLMENT_REQUIRED
        LocalCompanyAuthorityFailure.ORIGINAL_KEY_PREPARATION_REQUIRED -> LocalSetupProblem.ORIGINAL_KEY_PREPARATION_REQUIRED
        LocalCompanyAuthorityFailure.ORIGINAL_TARGET_OWNER_REQUIRED -> LocalSetupProblem.ORIGINAL_TARGET_OWNER_REQUIRED
        LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED -> LocalSetupProblem.ORIGINAL_ACTION_REQUIRED
        LocalCompanyAuthorityFailure.ORIGINAL_ATTEMPT_SETTLEMENT_REQUIRED -> LocalSetupProblem.FULL_INSTALLATION_HELD
        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE -> LocalSetupProblem.NATIVE_UNAVAILABLE
    }

internal fun receiptView(receipt: LocalBranchInstallationReceiptV2): LocalSetupReceiptView {
    val coordinates = receipt.core.allocation.coordinates
    return LocalSetupReceiptView(
        receipt.core.originalRequestId,
        receipt.core.issuedAttemptId,
        coordinates.installationId,
        coordinates.scope.branchId,
        receipt.core.definitionDigest.value,
        receipt.digest.value,
        receipt.genesis.value,
    )
}

internal fun sameCoordinates(a: SelfOwnedAllocationCoordinatesV1, b: SelfOwnedAllocationCoordinatesV1): Boolean =
    a.allocationId == b.allocationId && a.scope == b.scope && a.installationId == b.installationId &&
        a.assignmentId == b.assignmentId && a.deviceId == b.deviceId && a.storageInstanceId == b.storageInstanceId &&
        a.storageKeyId == b.storageKeyId && a.pepperKeyId == b.pepperKeyId &&
        a.targetSigningKeyId == b.targetSigningKeyId && a.firstActorId == b.firstActorId

internal fun companyView(company: LocalProvisionerCompanyView, head: LocalCompanyAuthorityView): LocalSetupCompanyView {
    check(
        company.rootId == head.rootId && company.organizationId == head.organizationId &&
            company.companyId == head.companyId && company.companyName == head.companyName &&
            company.rootFingerprint == head.rootFingerprint && company.protection == head.protection,
    )
    return LocalSetupCompanyView(
        company.companyName,
        company.responsiblePersonName,
        company.installerLogin,
        head.headName,
        head.headLogin,
        company.rootFingerprint,
        company.organizationId,
        company.companyId,
        company.protection,
        head.headAuthorityId,
        head.headEnrollmentId,
        head.headEnabled,
        buildSet {
            if (head.headEnabled && head.policyIssuanceEnabled) add(LocalCompanyHeadPurposeV1.POLICY_PUBLISH)
            if (head.headEnabled && head.installationIssuanceEnabled) add(LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE)
        },
    )
}

internal fun nativeView(material: SelfOwnedNativeMaterialView): LocalSetupNativeView {
    val ids = material.coordinates
    return LocalSetupNativeView(
        material.branchName,
        ids.scope.organizationId,
        ids.scope.companyId,
        ids.scope.branchId,
        ids.allocationId,
        ids.installationId,
        ids.deviceId,
        ids.firstActorId,
        material.targetSigningFingerprint,
        material.originalNativeBindingDigest,
        material.protection,
    )
}

internal fun SelfOwnedInstallationFailureV1.toSetupProblem(): LocalSetupProblem = when (this) {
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

internal object SetupCoordinatorConstants {
    const val OPERATION_MILLIS: Long = 300_000L
    const val FRESH_PAIRING_OPERATION_MILLIS: Long = 30_000L
    const val DIRECT_RECOVERY_DISCOVERY_FALLBACK_THRESHOLD: Int = 3

    val LAN_WORK: Set<LocalSetupWork> = setOf(
        LocalSetupWork.STARTING_LAN_HOST,
        LocalSetupWork.CONNECTING_LAN_CLIENT,
        LocalSetupWork.READING_LAN_ATTACHMENT,
        LocalSetupWork.CLOSING_LAN_ATTACHMENT,
    )
    val LAN_HOST_PHASES: Set<LocalSetupPhase> = setOf(
        LocalSetupPhase.INSTALLATION_RETAINED,
        LocalSetupPhase.EMPLOYEE_ENROLLMENT,
        LocalSetupPhase.EMPLOYEE_POLICY,
        LocalSetupPhase.DEVICE_ADMISSION,
        LocalSetupPhase.FRESH_DEVICE_PAIRING,
        LocalSetupPhase.ORIGINAL_UNRESOLVED,
    )
    val STOP_LIFECYCLE_PHASES: Set<LocalSetupPhase> =
        LocalSetupPhase.entries.toSet() - setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED)
    val RESUME_LIFECYCLE_PHASES: Set<LocalSetupPhase> =
        setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.ORIGINAL_UNRESOLVED)
    val LAN_ACTION_PHASES: Set<LocalSetupPhase> =
        LocalSetupPhase.entries.toSet() - setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED)
    val FRESH_PAIRING_WORK: Set<LocalSetupWork> = setOf(
        LocalSetupWork.READING_FRESH_DEVICE_PAIRING,
        LocalSetupWork.PREPARING_FRESH_DEVICE_TARGET,
        LocalSetupWork.ACQUIRING_FRESH_DEVICE_SDK,
        LocalSetupWork.PREPARING_FRESH_DEVICE_CHALLENGE,
        LocalSetupWork.RESPONDING_FRESH_DEVICE_CHALLENGE,
        LocalSetupWork.PROVING_FRESH_DEVICE_TARGET,
        LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT,
        LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT,
        LocalSetupWork.RETIRING_UNSIGNED_DEVICE_PAIRING,
        LocalSetupWork.CONTINUING_UNSIGNED_DEVICE_PAIRING,
    )
    val EMPLOYEE_OPEN_PHASES: Set<LocalSetupPhase> =
        setOf(LocalSetupPhase.INSTALLATION_RETAINED, LocalSetupPhase.EMPLOYEE_ENROLLMENT)
    val EMPLOYEE_POLICY_OPEN_PHASES: Set<LocalSetupPhase> =
        setOf(LocalSetupPhase.INSTALLATION_RETAINED, LocalSetupPhase.EMPLOYEE_POLICY)
    val DEVICE_ADMISSION_OPEN_PHASES: Set<LocalSetupPhase> =
        setOf(LocalSetupPhase.INSTALLATION_RETAINED, LocalSetupPhase.DEVICE_ADMISSION)
    val FRESH_MASTER_HANDOFF_PHASES: Set<LocalDevicePairingPhase> =
        setOf(LocalDevicePairingPhase.TARGET_PROVED, LocalDevicePairingPhase.APPROVED)
    val UNRESOLVED_DEVICE_PAIRING_PHASES: Set<LocalDevicePairingPhase> = setOf(
        LocalDevicePairingPhase.HEAD_CONSENT_INTENT,
        LocalDevicePairingPhase.SIGNING_INTENT,
        LocalDevicePairingPhase.UNSIGNED_RETIREMENT_SIGNING_INTENT,
    )
    val TERMINAL_EMPLOYEE_POLICY_PHASES: Set<LocalEmployeePolicyActivationPhase> = setOf(
        LocalEmployeePolicyActivationPhase.CONSUMED,
        LocalEmployeePolicyActivationPhase.REJECTED,
    )
    val FIRST_ACCOUNT_OPEN_PHASES: Set<LocalSetupPhase> = setOf(
        LocalSetupPhase.CHOOSE_ROUTE,
        LocalSetupPhase.ORIGINAL_TARGET_RETAINED,
        LocalSetupPhase.ORIGINAL_RECEIPT_FOUND,
        LocalSetupPhase.ORIGINAL_UNRESOLVED,
        LocalSetupPhase.FIRST_ACCOUNT_DETAILS,
        LocalSetupPhase.FIRST_ACCOUNT_REVIEW,
        LocalSetupPhase.INSTALLATION_RETAINED,
    )
    val REFRESH_PHASES: Set<LocalSetupPhase> = setOf(
        LocalSetupPhase.COMPANY_REVIEW,
        LocalSetupPhase.ORIGINAL_COMPANY_PENDING,
        LocalSetupPhase.COMPANY_RETAINED,
        LocalSetupPhase.BRANCH_REVIEW,
        LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED,
        LocalSetupPhase.ORIGINAL_TARGET_RETAINED,
        LocalSetupPhase.ORIGINAL_RECEIPT_FOUND,
        LocalSetupPhase.ORIGINAL_UNRESOLVED,
        LocalSetupPhase.FIRST_ACCOUNT_DETAILS,
        LocalSetupPhase.FIRST_ACCOUNT_REVIEW,
        LocalSetupPhase.INSTALLATION_RETAINED,
        LocalSetupPhase.INSTALLATION_ACK_PENDING,
    )
}
