package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import kotlin.text.CharacterCodingException
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.recovery.RecoveryAdmissionPolicy
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.database.setup.SavedOriginalSetupV1
import com.ukkera.pos.recovery.ResourceAdmissionDecision
import com.ukkera.pos.security.ActionBinding
import com.ukkera.pos.security.AuthenticatedPrincipal
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationDecision
import com.ukkera.pos.security.AuthorizationPolicy
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.AuthorizationSnapshot
import com.ukkera.pos.security.AuthorizedAction
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CurrentAuthorizationProvider
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LimitUse
import com.ukkera.pos.security.NativeCompanyBusinessPublicationSnapshot
import com.ukkera.pos.security.NativeRoomWorkBusyBeforeSubmission
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.OwnerConstraint
import com.ukkera.pos.security.ResultRecoveryAudit
import com.ukkera.pos.security.ResultRecoveryDecision
import com.ukkera.pos.security.ResultRecoveryPolicy
import com.ukkera.pos.security.SelfOwnedNativeHistoryWireV2
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * A bounded Room command kernel. It supplies atomicity, not missing business rules,
 * login/key storage or authority qualification. Handlers and trust adapters are wired
 * only in a trusted process composition root, never selected/instantiated by RPC data.
 * Native source acquisition/recheck/release stays outside Room. Its original-import BODY
 * borrows the concrete history owner's one transaction; that owner, not a handler/provider,
 * alone performs pending native-history preparation and actual outer settlement.
 */
public class AtomicMasterStore internal constructor(
    private val database: MasterRoomDatabase,
    public val scope: BranchScope,
    private val authority: AuthorityIdentity,
    handlers: List<MasterCommandHandler>,
    private val authorizationSource: TransactionAuthorizationSource,
    private val runtimeVerifier: MasterRuntimeVerifier,
    private val clock: MasterClock,
    private val fault: StoreFaultProbe = NoStoreFault,
    readHandlers: List<MasterReadHandler> = emptyList(),
    private val approvalSource: TransactionApprovalSource = UnavailableTransactionApprovalSource,
    private val physicalRecordingGate: PhysicalRecordingExecutionGate = UnavailablePhysicalRecordingExecutionGate,
    private val physicalInstructionRegistry: PhysicalInstructionPublicationRegistry? = null,
    private val runtimeHistoryOwner: RoomRuntimeHistoryOwner? = null,
    nativeOriginalImports: List<NativeOriginalImportInterpreter> = emptyList(),
    private val stockProjection: StockCanonicalProjectionV2? = null,
    historyProducer: RuntimeHistoryBusinessProducer? = null,
    /** Trusted composition only; never selected by request data. Nothing selects the held cut. */
    private val retailReturnIssueHistory: RetailReturnIssueHistoryProfile = RetailReturnIssueHistoryProfile.FULL_HISTORY,
    /** Trusted composition only; never selected by request data. Nothing selects the held witness. */
    private val retailReturnEntitlementWitness: RetailReturnEntitlementWitnessProfile = RetailReturnEntitlementWitnessProfile.NONE,
    /** Separate held reader switch; nothing selects it outside named qualification routes. */
    private val retailReturnEntitlementReplay: RetailReturnEntitlementReplayProfile = RetailReturnEntitlementReplayProfile.FULL_WALK,
) {
    private val handlers: Map<CommandKey, MasterCommandHandler>
    internal val permanence: BusinessPermanencePerimeterV1
    /** See [RoomRuntimeHistoryOwner.rootedBusinessReads]; read by the stock SQL loan. */
    internal val rootedBusinessReadsRequired: Boolean
        get() = (runtimeHistoryOwner ?: database.runtimeHistoryOwner)?.rootedBusinessReads == true
    /** See [RoomRuntimeHistoryOwner.retailCashierPreview]. Selects only the closed ingress gates
     * below; it never grants authority, a proof or a read. */
    internal val retailCashierPreview: Boolean
        get() = (runtimeHistoryOwner ?: database.runtimeHistoryOwner)?.retailCashierPreview == true
    private fun readTransactionType(): Transactor.SQLiteTransactionType =
        if (database.runtimeHistoryOwner != null) Transactor.SQLiteTransactionType.IMMEDIATE
        else Transactor.SQLiteTransactionType.DEFERRED

    /** Preview command admission: fixed rooted commit-phase command set, no approval, no RPC
     * audience and the installed handler's typed opt-in. Evaluated before any effect. */
    private fun admitsRetailCashierPreviewCommand(handler: MasterCommandHandler, command: CommandKey,
        normalized: StoredBytes, actionApprovalId: Any?, rpcAudience: RoomLocalDisplayRpcAudience?): Boolean =
        command in ROOTED_COMMIT_PHASE_COMMANDS && handler.key == command && actionApprovalId == null &&
            rpcAudience == null && try { handler.supportsSettledCheckpointRetailCashierPreview(normalized) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { false }
    private val readHandlers: Map<ReadKey, MasterReadHandler>
    // The SAME installed history producer used by original startup, never a request label.
    // A missing producer or per-command opt-in cannot create/use a v3 business original.
    private val historyAttributionSupport = historyProducer?.let { producer ->
        producer.commands.toSet().also { require(it.size <= 128) }
            .associateWith(producer::actionApprovalBusinessAttribution)
    }.orEmpty()
    private val dao: MasterDao = database.facts()
    internal val retainedOriginalFrames = stockProjection?.let { RetainedOriginalReader.OwnerFrameMemo() }
    private val physicalService = PhysicalRecordingServiceLatch(physicalInstructionRegistry)
    private val physicalStoreIncarnation = DomainId.random()
    private val physicalServiceIncarnation = DomainId.random()
    private val physicalEndpoint = MutableStateFlow<LocalMasterEndpoint?>(null)
    private val localDisplayDelivery = MutableStateFlow<RoomLocalDisplayDeliveryOwner?>(null)
    private val physicalRegistration = Any()
    private val physicalKinds: Set<String>
    private val physicalClaims: Set<String>
    private val physicalAuthorizers: Map<CommandKey, MasterPhysicalInteractiveAuthorizer>
    private val nativeOriginalImports: Map<NativeOriginalDomain, NativeOriginalImportInterpreter>
    private val nativeOriginalIngress = MutableStateFlow<NativeOriginalIntake?>(null)
    private val nativeOriginalInstalled = MutableStateFlow(false)
    private val nativeOriginalCalls = MutableStateFlow<List<NativeOriginalCall>>(emptyList())
    private class NativeOriginalCall(val invocation: NativeOriginalIntakeInvocation,
        val lease: NativeOriginalRetainedLease)

    init {
        runtimeHistoryOwner?.bindStore(this, historyProducer?.retailCustomerReceiptEventClassifier, stockProjection)
        require(handlers.size <= 256 && handlers.map { it.key }.toSet().size == handlers.size)
        handlers.forEach { handler ->
            require(handler.writableKinds.size in 1..64 && handler.claimNamespaces.size <= 64)
            require((handler is MasterStreamingCommandHandler) == (handler.key in StockStreamingCommandsV2.all))
            if (handler is MasterStreamingCommandHandler) require(stockProjection != null)
            handler.writableKinds.forEach(::requireProtocolName)
            handler.claimNamespaces.forEach(::requireProtocolName)
            require(handler.physicalRecordingKinds.all { it in handler.writableKinds })
            require(handler.physicalRecordingClaimNamespaces.all { it in handler.claimNamespaces })
        }
        this.handlers = handlers.associateBy { it.key }
        permanence = BusinessPermanencePerimeterV1(handlers)
        physicalAuthorizers = handlers.mapNotNull { handler -> handler.physicalInteractiveAuthorizer?.let { authorizer ->
            check(authorizer.command == handler.key)
            requireProtocolName(authorizer.domainProfile)
            handler.key to authorizer
        } }.toMap()
        if (physicalInstructionRegistry != null) {
            check(authorizationSource is RoomCurrentLocalAuthorizationSource && authorizationSource.ownsPhysicalRegistry(physicalInstructionRegistry))
            check(physicalInstructionRegistry.bindKernel(this, clock))
        }
        // A handler cannot bypass another installed physical profile by claiming to be ordinary.
        // Closed first-release raw facts/fences are ALWAYS protected, including when every
        // handler declaration is accidentally empty. Legacy NEW reservation starts refuse;
        // positive recovery and source-proven historical Record/Apply stay distinct.
        physicalKinds = PhysicalRecordingProtectedEffects.kinds + handlers.flatMap { it.physicalRecordingKinds }
        physicalClaims = PhysicalRecordingProtectedEffects.claims + handlers.flatMap { it.physicalRecordingClaimNamespaces }
        require(readHandlers.size <= 256 && readHandlers.map { it.key }.toSet().size == readHandlers.size)
        this.readHandlers = readHandlers.associateBy { it.key }
        require(nativeOriginalImports.size <= NativeOriginalDomain.entries.size &&
            nativeOriginalImports.map { it.domain }.distinct().size == nativeOriginalImports.size)
        require(nativeOriginalImports.all { it.domain.command in this.handlers })
        this.nativeOriginalImports = nativeOriginalImports.associateBy { it.domain }
    }

    public fun close() {
        denyPhysicalRecording()
        retainedOriginalFrames?.close()
        // A synchronous kernel close cannot await physical/native ownership or create
        // another actual Room attempt. The original runtime remains its sole close owner.
        check(runtimeHistoryOwner == null && database.runtimeHistoryOwner == null) {
            "Self-owned Room close belongs to terminal native cleanup"
        }
        database.close()
    }

    /** One grouped endpoint only. A caller cannot supply or replace the registered owner. */
    internal fun allowsOperationalIngress(): Boolean = runtimeHistoryOwner?.operational ?: true

    internal fun registerPhysicalEndpoint(endpoint: LocalMasterEndpoint): Any {
        check(physicalEndpoint.compareAndSet(null, endpoint)) { "Physical ingress already owned" }
        runtimeHistoryOwner?.bindEndpoint(endpoint)
        return physicalRegistration
    }

    /** Actual self-owned local composition only; ordinary builders and installation do not bind. */
    internal fun bindLocalDisplayDelivery(
        endpoint: LocalMasterEndpoint,
        peer: LocalAuthenticatedPeer,
        displayHistoryOwner: LocalMasterRpcRuntimeOwner? = runtimeHistoryOwner,
    ) {
        val reader = readHandlers[MASTER_LOCAL_DISPLAY_READ] as? MasterLocalDisplayReadHandler ?: return
        val history = checkNotNull(displayHistoryOwner)
        val historyBound = if (history is RoomRuntimeHistoryOwner) {
            runtimeHistoryOwner === history && database.runtimeHistoryOwner === history
        } else {
            runtimeHistoryOwner == null && database.runtimeHistoryOwner == null &&
                history.originalScope == scope && history.originalAuthority == authority
        }
        check(historyBound && history.database === database && history.operational &&
            physicalEndpoint.value === endpoint && endpoint.health.value == LocalMasterEndpointHealth.ACTIVE &&
            authorizationSource is RoomCurrentLocalAuthorizationSource && physicalInstructionRegistry != null &&
            peer.scope == scope && peer.deviceId == authority.deviceId && peer.isCurrent())
        val owned = RoomLocalDisplayDeliveryOwner(this, database, history, endpoint, peer, reader)
        check(localDisplayDelivery.compareAndSet(null, owned)) { "Local DISPLAY delivery already owned" }
    }

    /** Includes every existing one-way kernel uncertainty latch, not only explicit close. */
    internal fun localDisplayLifetimeCurrent(owner: RoomLocalDisplayDeliveryOwner): Boolean {
        val historyBound = if (owner.history is RoomRuntimeHistoryOwner) {
            owner.history === runtimeHistoryOwner && database.runtimeHistoryOwner === owner.history
        } else {
            runtimeHistoryOwner == null && database.runtimeHistoryOwner == null &&
                owner.history.database === database &&
                owner.history.originalScope == scope && owner.history.originalAuthority == authority
        }
        return localDisplayDelivery.value === owner && owner.store === this && owner.database === database &&
            historyBound &&
            readHandlers[MASTER_LOCAL_DISPLAY_READ] === owner.reader && physicalEndpoint.value === owner.endpoint &&
            owner.endpoint.health.value == LocalMasterEndpointHealth.ACTIVE && owner.history.operational &&
            physicalService.current()
    }

    /** Called at the actual fresh worker before authentication/Room, never by a request/provider. */
    internal fun capturePhysicalWorker(endpoint: LocalMasterEndpoint, registration: Any,
                                       context: CoroutineContext): PhysicalRecordingOwnedIngress {
        check(physicalEndpoint.value === endpoint && registration === physicalRegistration)
        return PhysicalRecordingOwnedIngress(this, endpoint, registration, context)
    }

    internal fun denyPhysicalRecording() {
        physicalService.deny()
        nativeOriginalCalls.value.forEach { it.invocation.deny() }
    }

    /** Pure installed typed classification; no principal, native custody or mutation. */
    internal fun remotePhysicalAction(request: MutationRequest): PhysicalRecordingAction? {
        if (request.actionApprovalId != null || !LocalMasterLanBusinessRpcKeysV1.accepts(request.command)) return null
        val handler = handlers[request.command] ?: return null
        return try {
            if (handler.normalize(request.payload) != request.payload) null
            else handler.physicalRecordingAction(request.payload)?.takeIf {
                it.isStart() || it == PhysicalRecordingAction.RETAIN_RESOLUTION
            }
        } catch (_: Exception) { null }
    }

    internal fun physicalActionsFor(endpoint: LocalMasterEndpoint): LocalMasterPhysicalActions? =
        if (physicalEndpoint.value === endpoint && physicalInstructionRegistry != null && physicalAuthorizers.isNotEmpty() &&
            physicalRecordingGate is PhysicalRecordingInteractiveGate && physicalService.current()) LocalMasterPhysicalActions(endpoint, this)
        else null

    /** SAME configured gate, never supplied by a transport/client or reconstructed from DATA. */
    internal fun physicalRemoteGateFor(endpoint: LocalMasterEndpoint): PhysicalRecordingRemoteGate? =
        (physicalRecordingGate as? PhysicalRecordingRemoteGate)?.takeIf {
            physicalEndpoint.value === endpoint && physicalInstructionRegistry != null && physicalService.current()
        }

    /** Reference-only native affinity check. The Android service lifetime and this kernel's
     * physical lifetime are distinct; neither caller IDs nor equality between them prove ownership. */
    internal fun ownsPhysicalInvocation(endpoint: LocalMasterEndpoint, gate: PhysicalRecordingExecutionGate,
        binding: PhysicalRecordingInvocationBinding): Boolean =
        physicalEndpoint.value === endpoint && physicalRecordingGate === gate && physicalService.current() &&
            binding.storeOwner === this && binding.storeIncarnationId == physicalStoreIncarnation &&
            binding.serviceIncarnationId == physicalServiceIncarnation && binding.scope == scope &&
            binding.authority == authority && handlers[binding.command] === binding.handlerOwner

    internal fun ownsPhysicalInstruction(endpoint: LocalMasterEndpoint, gate: PhysicalRecordingExecutionGate,
        binding: PhysicalInstructionNativeBinding): Boolean =
        physicalEndpoint.value === endpoint && physicalRecordingGate === gate && binding.gate === gate && physicalService.current() &&
            binding.origin.storeOwner === this && binding.storeIncarnationId == physicalStoreIncarnation &&
            binding.serviceIncarnationId == physicalServiceIncarnation && binding.scope == scope && binding.authority == authority &&
            binding.ingress.storeOwner === this && binding.ingress.endpointOwner === endpoint &&
            binding.ingress.registration === physicalRegistration && handlers[binding.committedStart.command] === binding.origin.handlerOwner

    internal fun newPhysicalRequestLifetime(endpoint: LocalMasterEndpoint): PhysicalInteractiveRequestLifetime {
        check(physicalEndpoint.value === endpoint && physicalRecordingGate is PhysicalRecordingInteractiveGate)
        return checkNotNull(physicalInstructionRegistry).newLifetime(this, endpoint)
    }

    private fun physicalWorkerCurrent(ingress: PhysicalRecordingOwnedIngress, context: CoroutineContext): Boolean =
        ingress.storeOwner === this && ingress.endpointOwner === physicalEndpoint.value &&
            ingress.registration === physicalRegistration && ingress.inWorker(context)

    /** No supplied owner/status flag can create this companion. Missing genuine D2-W stays HELD. */
    internal fun nativeOriginalIntakeFor(endpoint: LocalMasterEndpoint): NativeOriginalIntake? {
        if (physicalEndpoint.value !== endpoint || runtimeHistoryOwner == null || physicalInstructionRegistry == null ||
            physicalRecordingGate !is NativeOriginalIntakeSource || physicalRecordingGate !is PhysicalRecordingInteractiveGate ||
            !physicalService.current() || nativeOriginalImports.keys != NativeOriginalDomain.entries.toSet() ||
            NativeOriginalDomain.entries.any { physicalAuthorizers[it.command]?.domainProfile != it.domainProfile }) return null
        val intake = NativeOriginalIntake(endpoint, physicalRecordingGate)
        check(nativeOriginalIngress.compareAndSet(null, intake)) { "Native original ingress already owned" }
        return intake
    }

    /** Exact already-registered association, including the first installation handshake.
     * Matching the association alone never admits enqueue/import: those also require the
     * completed history/source installation below. */
    internal fun ownsNativeOriginalIntake(endpoint: LocalMasterEndpoint, intake: NativeOriginalIntake): Boolean =
        physicalEndpoint.value === endpoint && nativeOriginalIngress.value === intake &&
            intake.registeredSource === physicalRecordingGate && physicalService.current()

    internal fun acceptsNativeOriginal(endpoint: LocalMasterEndpoint, intake: NativeOriginalIntake): Boolean =
        nativeOriginalInstalled.value && ownsNativeOriginalIntake(endpoint, intake)

    /** Runs as bounded Work on the SAME actual clean worker, including installation/restart wake. */
    internal suspend fun enqueueRetainedNativeOriginals(intake: NativeOriginalIntake,
        ingress: PhysicalRecordingOwnedIngress): NativeOriginalWorkerResult {
        if (!physicalWorkerCurrent(ingress, currentCoroutineContext()) || nativeOriginalIngress.value !== intake ||
            intake.registeredSource !== physicalRecordingGate || !physicalService.current()) return NativeOriginalWorkerResult.HELD
        val owner = runtimeHistoryOwner ?: return NativeOriginalWorkerResult.HELD
        if (!nativeOriginalInstalled.value) {
            // Concrete original owner registration only, never a callback/VERIFIED substitute.
            // The separately owned D2-W body must exist before this composition is available.
            owner.bindNativeOriginalIntake(this, database, ingress.endpointOwner, intake)
            check(intake.registeredSource.installedIntake(intake)) { "Native original source registration failed" }
            check(nativeOriginalInstalled.compareAndSet(false, true)) { "Native original source already installed" }
        }
        intake.registeredSource.enqueueRetainedOriginals()
        currentCoroutineContext().ensureActive()
        return if (physicalWorkerCurrent(ingress, currentCoroutineContext()) && physicalService.current())
            NativeOriginalWorkerResult.SETTLED else NativeOriginalWorkerResult.HELD
    }

    /**
     * Locator-only independent service custody. No employee principal, old session or permission
     * snapshot is made here. Native acquisition/recheck/release NEVER borrows a Room context.
     * The SAME concrete original history owner supplies the one outer transaction and its true
     * disposition. A thrown/unknown outer result retains the exact native lease for retirement.
     */
    internal suspend fun importNativeOriginalFromOwnedIngress(intake: NativeOriginalIntake,
        locator: NativeOriginalIntakeLocator, ingress: PhysicalRecordingOwnedIngress): NativeOriginalWorkerResult {
        if (!physicalWorkerCurrent(ingress, currentCoroutineContext()) ||
            !acceptsNativeOriginal(ingress.endpointOwner, intake)) return NativeOriginalWorkerResult.HELD
        val owner = runtimeHistoryOwner ?: return NativeOriginalWorkerResult.HELD
        val source = intake.registeredSource
        val invocation = NativeOriginalIntakeInvocation(this, ingress.endpointOwner, source, locator, scope,
            physicalStoreIncarnation, physicalServiceIncarnation, DomainId.random())
        var call: NativeOriginalCall? = null
        var disposition: NativeOriginalIntakeDisposition? = null
        var pendingWitness: NativeOriginalImportSettlementWitness? = null
        var releaseConfirmed = false
        var result = NativeOriginalWorkerResult.HELD
        var cleanupUncertain = false
        try {
            val acquired = try { source.acquireOriginal(invocation) }
                finally { invocation.sealHistoricalSources() }
            if (acquired is NativeOriginalAcquire.Retained) {
                // Take custody BEFORE any cancellation point after delivery. A wrong object is
                // uncertainty, not permission to release somebody else's native acquisition.
                check(acquired.lease.invocation === invocation) { "Native original acquisition owner mismatch" }
                val owned = NativeOriginalCall(invocation, acquired.lease)
                while (true) {
                    val current = nativeOriginalCalls.value
                    check(current.size < 128 && current.none { it.invocation === invocation })
                    if (nativeOriginalCalls.compareAndSet(current, current + owned)) break
                }
                call = owned
            }
            currentCoroutineContext().ensureActive()
            when (acquired) {
                NativeOriginalAcquire.Held -> reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_ACQUIRE_HELD)
                NativeOriginalAcquire.StorageUncertain -> result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                is NativeOriginalAcquire.Retained -> {
                    reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_ACQUIRE_RETAINED)
                    if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                        result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                    } else when (source.recheckOriginal(acquired.lease)) {
                        PhysicalRecordingNativeCheck.STORAGE_UNCERTAIN -> result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                        PhysicalRecordingNativeCheck.HELD -> {
                            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_RECHECK_HELD)
                            // This exact worker has NOT entered any Room/history-owner call.
                            disposition = NativeOriginalIntakeDisposition(invocation, NativeOriginalIntakeDisposition.State.DISPOSED)
                        }
                        PhysicalRecordingNativeCheck.VERIFIED -> {
                            currentCoroutineContext().ensureActive()
                            if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                                result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                            } else if (invocation.denied || !physicalService.current()) {
                                // Still a known no-SQL path, not inference from an exception.
                                disposition = NativeOriginalIntakeDisposition(invocation, NativeOriginalIntakeDisposition.State.DISPOSED)
                            } else {
                                // Fixed real-owner entry. It owns one original parent, complete
                                // all-writer capture, finalization, actual outer COMMIT/cleanup and
                                // native settlement. Never replace this with MasterRuntimeVerifier.
                                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OWNER_ENTERED)
                                val outer = owner.importNativeOriginal(this, intake, invocation, acquired.lease)
                                check(outer.invocation === invocation) { "Native original disposition owner mismatch" }
                                disposition = outer
                                when (outer.state) {
                                    NativeOriginalIntakeDisposition.State.UNCERTAIN -> {
                                        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OWNER_UNCERTAIN)
                                        result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                                    }
                                    NativeOriginalIntakeDisposition.State.DISPOSED -> reportRuntimeHistoryStage(
                                        RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OWNER_DISPOSED)
                                    NativeOriginalIntakeDisposition.State.SETTLED -> {
                                        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OWNER_SETTLED)
                                        // Actual native recheck AFTER the real Room/native-history
                                        // owner returned, not an in-transaction provider callback.
                                        disposition = null // reacquire the release candidate only after real native recheck
                                        if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                                            result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                                        } else {
                                            val recheck = source.recheckOriginal(acquired.lease)
                                            when {
                                                recheck == PhysicalRecordingNativeCheck.VERIFIED -> {
                                                    disposition = outer
                                                    if (source.retailImportSettlementWitnessOptIn) {
                                                        pendingWitness = outer.settlementWitness
                                                    }
                                                    result = NativeOriginalWorkerResult.SETTLED
                                                }
                                                recheck == PhysicalRecordingNativeCheck.HELD &&
                                                    ingress.endpointOwner.health.value == LocalMasterEndpointHealth.STOPPING &&
                                                    !physicalService.current() -> {
                                                    // Actual outer settlement is known. Closing can deny use of
                                                    // this lease before the delivery recheck. Release only the
                                                    // temporary lease and keep the original for exact replay.
                                                    disposition = NativeOriginalIntakeDisposition(invocation,
                                                        NativeOriginalIntakeDisposition.State.DISPOSED)
                                                }
                                                else -> result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            // Accepted work belongs to this service. Unknown fate is retained, even if native
            // storage or the outer COMMIT completed before the cancelled continuation resumed.
            denyPhysicalRecording()
            throw cancelled
        } catch (failure: Exception) {
            reportPhysicalRecordingFailure(failure)
            result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
        } finally {
            invocation.deny()
            val owned = call
            if (owned != null) {
                val actual = disposition
                if (actual == null || actual.state == NativeOriginalIntakeDisposition.State.UNCERTAIN ||
                    !ingress.sameWorkerContext(currentCoroutineContext())) {
                    cleanupUncertain = true // retain in BOTH the store and the actual source registry
                } else {
                    val released = try { withContext(NonCancellable) { source.releaseOriginal(owned.lease, actual) } }
                    catch (_: Exception) { PhysicalRecordingNativeRelease.STORAGE_UNCERTAIN }
                    if (released != PhysicalRecordingNativeRelease.RELEASED) cleanupUncertain = true
                    else {
                        releaseConfirmed = actual.state == NativeOriginalIntakeDisposition.State.SETTLED
                        while (true) {
                            val current = nativeOriginalCalls.value
                            if (nativeOriginalCalls.compareAndSet(current, current.filterNot { it === owned })) break
                        }
                    }
                }
            }
            if (cleanupUncertain || result == NativeOriginalWorkerResult.STORAGE_UNCERTAIN) denyPhysicalRecording()
        }
        if (!cleanupUncertain && releaseConfirmed && result == NativeOriginalWorkerResult.SETTLED &&
            source.retailImportSettlementWitnessOptIn &&
            physicalWorkerCurrent(ingress, currentCoroutineContext()) && physicalService.current()) {
            pendingWitness?.let { witness ->
                try {
                    source.observeImportSettlementWitness(witness)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Lost or rejected witness delivery never turns a confirmed native release
                    // into STORAGE_UNCERTAIN and never treats a missing witness as persisted success.
                }
            }
        }
        return if (cleanupUncertain) NativeOriginalWorkerResult.STORAGE_UNCERTAIN else result
    }

    /**
     * BODY of the real owner-created native-original frame, never a second outer transaction.
     * The frame comes only from the SAME D2-W owner and binds this exact TransactionView before
     * its first read. It alone owns complete physical mutation capture/finalization/outer fate.
     * A returned enum is DATA, NOT proof that Room committed or native custody may be released.
     */
    internal suspend fun importNativeOriginalInFrame(frame: RoomRuntimeHistoryFrame,
        invocation: NativeOriginalIntakeInvocation, lease: NativeOriginalRetainedLease): NativeOriginalHistoryBodyResult {
        check(invocation.store === this && invocation.endpoint === physicalEndpoint.value &&
            invocation.source === physicalRecordingGate && lease.invocation === invocation &&
            nativeOriginalCalls.value.singleOrNull { it.invocation === invocation }?.lease === lease)
        val view = TransactionView.forNativeOriginal(scope, dao, frame, this, invocation, lease)
        stockProjection?.let { view.bindNativeStock(this, frame, it) }
        fun held(stage: RuntimeHistoryDiagnosticStage): NativeOriginalHistoryBodyResult {
            reportRuntimeHistoryStage(stage)
            return NativeOriginalHistoryBodyResult.HELD
        }
        try {
            val result = run originalBody@ {
                if (invocation.denied) return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_BODY_DENIED)
                val native = lease.retained
                val domain = NativeOriginalDomain.entries.singleOrNull {
                    it.command == native.command && it.domainProfile == native.domainProfile
                } ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_DOMAIN_UNAVAILABLE)
                // HELD cashier preview: the retail payment original only, with the installed opt-in.
                if (retailCashierPreview && (domain != NativeOriginalDomain.RETAIL_PAYMENT_V3 ||
                        handlers[domain.command]?.let { h ->
                            admitsRetailCashierPreviewCommand(h, domain.command, native.originalBody, null, null)
                        } != true))
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_DOMAIN_UNAVAILABLE)
                val interpreter = nativeOriginalImports[domain] ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_DOMAIN_UNAVAILABLE)
                val projection = interpreter.project(native)
                if (projection.domain != domain || projection.scope != scope ||
                    projection.clientSource.allocationId != invocation.locator.clientAllocationId ||
                    // Cohost catalogues share the POS installation ID. Distributed catalogues
                    // have their own persisted namespace. That path must instead match the
                    // exact source snapshot restored by THIS invocation from THIS actual POS
                    // original owner; caller-supplied catalogue/retained DATA cannot attach it.
                    (projection.masterSource.installationId != frame.originalInstallationId &&
                        !invocation.matchesHistoricalMasterRoot(frame.originalInstallationId, native)) ||
                    projection.masterSource.deviceId != frame.originalAuthority.deviceId || frame.originalAuthority != authority)
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_PROJECTION_MISMATCH)
                val handler = handlers[domain.command] ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_HANDLER_MISMATCH)
                if (handler.normalize(native.originalBody) != native.originalBody ||
                    handler.physicalRecordingAction(native.originalBody) != PhysicalRecordingAction.RETAIN_ORIGINAL ||
                    handler.reservedOperationBinding(native.originalBody) != projection.reservedBinding)
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_HANDLER_MISMATCH)
                val branch = dao.branch(scope.storageKey()) ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_PARENT_MISMATCH)
                val parent = frame.originalParent
                if (!branch.writable || branch.assignmentId != authority.assignmentId.value || branch.deviceId != authority.deviceId.value ||
                    branch.epoch != authority.epoch.value || parent.commandEpoch != branch.epoch ||
                    parent.commandSequence != branch.sequence || parent.commandDigest.value != branch.journalHash)
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_PARENT_MISMATCH)
                if (domain == NativeOriginalDomain.RETAIL_PAYMENT_V3) {
                    view.bindNativeRetailCaptureCheckpoint(frame)
                } else if (frame.rootedBusinessReads) {
                    view.bindNativeOriginalCaptureCheckpoint(frame, domain)
                }
                val historicalStart = nativeOriginalStart(view, native, projection)
                    ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_START_UNAVAILABLE)
                if (domain == NativeOriginalDomain.RETAIL_PAYMENT_V3) {
                    view.bindNativeRecordedPaymentStart(historicalStart)
                }
                val digest = semanticDigest(scope, projection.originalActorId, domain.command, native.originalBody)
                val existing = view.retainedCommand(projection.recordingOperationId)
                if (existing != null) {
                    // PRIVATE original recognition only. Never an employee status/result API.
                    // The concrete reader verifies the current raw+advanced application lineage;
                    // matching IDs/digests alone neither authorize nor rematerialize the fact.
                    if (!matchesNativeOriginal(existing, native, projection, historicalStart, digest) ||
                        !view.withLiteralRevalidationBatch {
                            interpreter.verifyExisting(view, NativeOriginalImportContext(native, historicalStart, existing.recordedAt), existing)
                        })
                        return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_EXISTING_UNJOINED)
                    if (invocation.source.retailImportSettlementWitnessOptIn) {
                        frame.stageSameCutCohostAlreadyPresentCandidate(view, projection, existing, native, digest, authority)
                    }
                    return@originalBody NativeOriginalHistoryBodyResult.ALREADY_PRESENT
                }
                val at = clock.now().also(::requireEvidenceV1Time)
                val plan = view.withLiteralRevalidationBatch {
                    interpreter.prepare(view, NativeOriginalImportContext(native, historicalStart, at))
                }
                    ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_PLAN_UNAVAILABLE)
                check(plan.domain == domain && plan.command == domain.command && plan.operationId == projection.recordingOperationId &&
                    plan.originalActorId == projection.originalActorId && plan.canonicalBody == native.originalBody &&
                    plan.semanticDigest == digest && plan.reservedBinding == projection.reservedBinding &&
                    plan.result.size in 1..NativeOriginalRetainedCodecV1.MAX_RESULT_BYTES)
                val changes = listOf(plan.rawOriginal, plan.initialApplication)
                NativeOriginalRetainedCodecV1.requireChanges(plan.domain, plan.operationId, changes)
                // Partial/advanced data is never overwritten, even if a bad interpreter proposed it.
                if (changes.any { view.aggregate(it.key) != null } || invocation.denied)
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OUTPUT_OCCUPIED)
                val provenance = nativeOriginalProvenance(frame, invocation, native, projection, historicalStart, digest)
                if (invocation.source.retailImportSettlementWitnessOptIn) {
                    frame.stageFreshCohostImportSettlementCandidate(view, projection, provenance, native, digest, authority)
                }
                view.finishPreparationCheckpoints()
                invalidatePhysicalBeforeWrite(plan.operationId, changes.map { it.key }.toSet(), emptySet(), emptySet())
                frame.captureNativeOriginal(plan, projection, provenance)
                persistNativeOriginal(branch, plan, provenance, at)
                fault.at(StoreFaultPoint.BEFORE_COMMIT)
                // HELD MUST be a real rollback in the owner, even after tentative writes. The
                // owner's closed finalizer rechecks the same denial through its own commit cut.
                if (invocation.denied) NativeOriginalHistoryBodyResult.HELD else NativeOriginalHistoryBodyResult.IMPORTED
            }
            view.prepareNormalReturn()
            view.finishNow()
            return if (invocation.denied) NativeOriginalHistoryBodyResult.HELD else result
        } finally { view.close() }
    }

    /**
     * Read-only restoration of the exact generation-one source DATA for ONE actual native
     * acquisition. No locator/actor/key query is exposed. The kernel-created invocation and
     * original held certificate/requirement select the whole closed pair. Parsing the DATA
     * never recreates a Start or proves a remote OS force. Native source retention/rechecks
     * and the subsequent original-owner transaction remain required and unchanged.
     */
    internal suspend fun captureNativeOriginalSources(invocation: NativeOriginalIntakeInvocation,
        source: NativeOriginalIntakeSource, requirement: StoredBytes,
        encodedCertificate: StoredBytes): NativeOriginalSourceData? {
        // This detached historical source reader belongs to distributed acquisition.
        if (retailCashierPreview) return null
        fun sameAssociation(): Boolean = invocation.store === this &&
            invocation.endpoint === physicalEndpoint.value && source === physicalRecordingGate &&
            invocation.source === source && invocation.scope == scope &&
            invocation.storeIncarnationId == physicalStoreIncarnation &&
            invocation.serviceIncarnationId == physicalServiceIncarnation && nativeOriginalInstalled.value &&
            nativeOriginalIngress.value?.let { it.registeredSource === source &&
                ownsNativeOriginalIntake(invocation.endpoint, it) } == true
        if (!sameAssociation() || !physicalService.current() || !invocation.claimHistoricalSources(source) ||
            requirement.size !in 1..PhysicalCommittedStartProjectionV1.MAX_REQUIREMENT_BYTES ||
            encodedCertificate.size !in 1..PhysicalCommittedStartProjectionV1.MAX_BYTES) return null
        return try {
            val certificate = PhysicalCommittedStartProjectionV1.parse(encodedCertificate)
            val domain = NativeOriginalDomain.entries.singleOrNull { it.command == certificate.command &&
                it.domainProfile == certificate.domainProfile && it.startKind == certificate.startKind }
                ?: return null
            if (certificate.scope != scope || certificate.requirementBytes != requirement ||
                domain !in nativeOriginalImports || certificate.sourceStamps.size != 2 ||
                certificate.sourceStamps.none { it.key.id == invocation.locator.clientAllocationId }) return null
            // The separately owned native acquisition has no borrowed Room context.
            // Enter this SAME database's actual native owner for the read-only cut;
            // a raw Room loan would dispatch without its watched ownership context.
            val restored = database.runtimeWriterConnection { connection ->
                connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                    // This cut returns DATA through a real known ROLLBACK. It has no
                    // employee grant or business/native write finalizer and must never
                    // commit an unfinalized native frame. The exact owner still observes
                    // actual outer rollback/cleanup before any snapshot escapes.
                    val restored = run sourceRead@ {
                        val view = TransactionView(scope, dao)
                        try {
                            val start = view.retainedCommand(certificate.intentOperationId)
                                ?: return@sourceRead null
                            if (!start.committed || start.nativeOriginalProvenance != null || start.scope != scope ||
                                start.originalActorId != certificate.originalActorId || start.command != certificate.command ||
                                start.semanticDigest != certificate.intentSemanticDigest ||
                                start.assignmentId != certificate.assignmentId || start.authorityEpoch != certificate.epoch ||
                                start.sequence != certificate.sequence || start.journalHash != certificate.journalHash ||
                                start.resultHash != certificate.resultDigest || start.recordedAt != certificate.recordedAt)
                                return@sourceRead null
                            val sources = mutableListOf<AggregateChange>()
                            for (stamp in certificate.sourceStamps) {
                                val original = start.aggregateWrites.singleOrNull { it.key == stamp.key }
                                    ?: return@sourceRead null
                                val current = view.aggregate(stamp.key) ?: return@sourceRead null
                                if (original.storageGeneration != Revision(1) || current.revision != Revision(1) ||
                                    original.schema != PhysicalRecordingSourceProfileV1.SCHEMA || current.schema != original.schema ||
                                    original.payload != current.payload || original.payloadDigest != current.digest ||
                                    stamp.schema != original.schema || stamp.generation != original.storageGeneration ||
                                    stamp.payloadDigest != original.payloadDigest || sha256(current.payload.copyBytes()) != current.digest)
                                    return@sourceRead null
                                sources += AggregateChange(stamp.key, null, original.schema, original.payload)
                            }
                            NativeOriginalSourceData(invocation, requirement, encodedCertificate, sources,
                                checkNotNull(runtimeHistoryOwner).frameFor(connection).originalInstallationId)
                        } finally { view.close() }
                    }
                    rollback(restored)
                }
            }
            if (restored == null) {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PHYSICAL_ORIGINAL_SOURCE_UNAVAILABLE, null)
                null
            } else if (!invocation.historicalSourcesPending() || !physicalService.current() || !sameAssociation()) {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PHYSICAL_ORIGINAL_SOURCE_WINDOW_CLOSED, null)
                null
            } else restored.takeIf { invocation.retainHistoricalSources(it) }
        } catch (cancelled: CancellationException) { throw cancelled }
          catch (failure: Exception) {
              reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PHYSICAL_ORIGINAL_SOURCE_READ_FAILED, failure)
              null
          }
    }

    private suspend fun nativeOriginalStart(view: CommandReadView, native: NativeOriginalRetained,
        projection: NativeOriginalProjection): RetainedCommandEvidence? {
        val certificate = PhysicalCommittedStartProjectionV1.parse(native.certificate)
        val start = view.retainedCommand(projection.intentOperationId) ?: return null
        if (!start.committed || start.nativeOriginalProvenance != null || start.scope != scope ||
            start.operationId != projection.intentOperationId || start.originalActorId != projection.originalActorId ||
            start.command != projection.domain.command || start.semanticDigest != projection.intentSemanticDigest ||
            certificate.scope != scope || certificate.originalActorId != start.originalActorId ||
            certificate.intentOperationId != start.operationId || certificate.command != start.command ||
            certificate.intentSemanticDigest != start.semanticDigest || certificate.assignmentId != start.assignmentId ||
            certificate.epoch != start.authorityEpoch || certificate.sequence != start.sequence || certificate.journalHash != start.journalHash ||
            certificate.resultDigest != start.resultHash || certificate.recordedAt != start.recordedAt ||
            certificate.domainProfile != projection.domain.domainProfile || certificate.startKind != projection.domain.startKind ||
            certificate.masterDeviceId != projection.masterSource.deviceId || certificate.requirementBytes != native.canonicalRequirement) return null
        val sources = listOf(projection.masterSource, projection.clientSource)
        if (native.sourceRows.map { it.key }.toSet() != sources.map {
                AggregateKey(PhysicalRecordingSourceProfileV1.KIND, it.allocationId) }.toSet()) return null
        for (source in sources) {
            val key = AggregateKey(PhysicalRecordingSourceProfileV1.KIND, source.allocationId)
            val held = native.sourceRows.single { it.key == key }
            val row = view.aggregate(key) ?: return null
            val original = start.aggregateWrites.singleOrNull { it.key == key } ?: return null
            val stamp = certificate.sourceStamps.singleOrNull { it.key == key } ?: return null
            if (held.expectedRevision != null || row.revision != Revision(1) || row.schema != PhysicalRecordingSourceProfileV1.SCHEMA ||
                held.schema != row.schema || held.payload != row.payload || source.sourcePayloadDigest != row.digest ||
                sha256(held.payload.bytes()) != row.digest || original.storageGeneration != row.revision ||
                original.schema != row.schema || original.payload != row.payload || original.payloadDigest != row.digest ||
                stamp.schema != row.schema || stamp.generation != row.revision || stamp.payloadDigest != row.digest) return null
        }
        val key = ReservedOperations.key(projection.recordingOperationId)
        val fence = view.aggregate(key) ?: return null
        val reservation = view.reservedOperation(projection.recordingOperationId) ?: return null
        val originalFence = start.aggregateWrites.singleOrNull { it.key == key } ?: return null
        if (reservation.operationId != projection.recordingOperationId || reservation.actorId != projection.originalActorId ||
            reservation.command != projection.domain.command || reservation.targetBinding != projection.reservedBinding ||
            originalFence.storageGeneration != fence.revision || originalFence.schema != fence.schema ||
            originalFence.payload != fence.payload || originalFence.payloadDigest != fence.digest) return null
        return start
    }

    private fun matchesNativeOriginal(existing: RetainedCommandEvidence, native: NativeOriginalRetained,
        projection: NativeOriginalProjection, start: RetainedCommandEvidence, digest: PayloadDigest): Boolean {
        if (!existing.committed || existing.scope != scope || existing.operationId != projection.recordingOperationId ||
            existing.originalActorId != projection.originalActorId || existing.command != projection.domain.command ||
            existing.normalized != native.originalBody || existing.semanticDigest != digest ||
            existing.claimChanges.isNotEmpty() || existing.jobs.isNotEmpty() || existing.aggregateWrites.any { it.storageGeneration != Revision(1) }) return false
        NativeOriginalRetainedCodecV1.requireChanges(projection.domain, existing.operationId,
            existing.aggregateWrites.map { AggregateChange(it.key, null, it.schema, it.payload) })
        val provenance = existing.nativeOriginalProvenance ?: return true // genuine employee v1 original is also exact prior retention
        return provenance.historicalStart == nativeOriginalHistoricalStart(start, projection) &&
            provenance.nativeOriginal == nativeOriginalFacts(native, projection, digest)
    }

    private fun nativeOriginalHistoricalStart(start: RetainedCommandEvidence, projection: NativeOriginalProjection):
        NativeOriginalJournalProvenanceV1.HistoricalStart = NativeOriginalJournalProvenanceV1.HistoricalStart(
        start.originalActorId, start.operationId, start.command, start.semanticDigest, start.authenticationId, start.policyRevision,
        start.assignmentId, projection.masterSource.deviceId, start.authorityEpoch, start.sequence, start.journalHash, start.resultHash, start.recordedAt)

    private fun nativeOriginalFacts(native: NativeOriginalRetained, projection: NativeOriginalProjection, digest: PayloadDigest):
        NativeOriginalJournalProvenanceV1.NativeOriginal = NativeOriginalJournalProvenanceV1.NativeOriginal(
        projection.domain.domainProfile, projection.recordingOperationId, sha256(native.canonicalRequirement.bytes()),
        sha256(native.certificate.bytes()), sha256(native.originalBody.bytes()), digest, projection.masterSource, projection.clientSource)

    private fun nativeOriginalProvenance(frame: RoomRuntimeHistoryFrame, invocation: NativeOriginalIntakeInvocation,
        native: NativeOriginalRetained, projection: NativeOriginalProjection, start: RetainedCommandEvidence,
        digest: PayloadDigest): NativeOriginalJournalProvenanceV1 {
        val binding = frame.originalBinding.copyWireBytes()
        val commitment = try { sha256(binding) } finally { binding.fill(0) }
        return NativeOriginalJournalProvenanceV1(scope, nativeOriginalHistoricalStart(start, projection),
            nativeOriginalFacts(native, projection, digest), NativeOriginalJournalProvenanceV1.CurrentWriter(
                frame.originalInstallationId, frame.originalAuthority.deviceId, physicalStoreIncarnation, physicalServiceIncarnation,
                invocation.invocationId, authority.assignmentId, authority.epoch, SelfOwnedNativeHistoryWireV2.PROFILE, commitment),
            NativeOriginalJournalProvenanceV1.RuntimeParent(JournalSequence(frame.originalParent.historySequence), frame.originalParent.historyDigest))
    }

    /** No fake LocalEmployeePrincipal and no path to money/stock/claims/jobs/source updates. */
    private suspend fun persistNativeOriginal(branch: BranchRow, plan: NativeOriginalImportPlan,
        provenance: NativeOriginalJournalProvenanceV1, at: UtcInstant) {
        val next = JournalSequence(branch.sequence).next()
        val historical = provenance.historicalStart
        val row = OperationRow(scope.storageKey(), plan.operationId.value, plan.originalActorId.value,
            plan.command.name, plan.command.version, plan.semanticDigest.value, "committed", plan.result.copyBytes(),
            sha256(plan.result.bytes()).value, next.value, authority.epoch.value, at.toString(),
            historical.authenticationId.value, historical.policyRevision.value)
        val changes = listOf(plan.rawOriginal, plan.initialApplication)
        val envelope = NativeOriginalRetainedCodecV1.encode(row, authority, PayloadDigest(branch.journalHash),
            plan.canonicalBody, changes, provenance)
        val hash = sha256(envelope)
        dao.insertOperation(row)
        fault.at(StoreFaultPoint.AFTER_RESULT)
        for (change in changes.sortedWith(compareBy({ it.key.kind }, { it.key.id.value }))) {
            val plain = change.payload.copyBytes()
            val stored = StorageBlobCompressionV1.encodeIfSmaller(plain, 64)
            dao.insertAggregate(AggregateRow(scope.storageKey(), change.key.kind, change.key.id.value, 1,
                change.schema, stored, sha256(plain).value))
        }
        fault.at(StoreFaultPoint.AFTER_EFFECTS)
        dao.insertJournal(JournalRow(scope.storageKey(), next.value, plan.operationId.value, authority.assignmentId.value,
            authority.epoch.value, branch.journalHash, hash.value, envelope))
        fault.at(StoreFaultPoint.AFTER_JOURNAL)
        // Distinct historical custody retention event, never a current employee command grant.
        dao.insertAudit(AuditRow(DomainId.random().value, scope.storageKey(), plan.operationId.value, "native-original.retained",
            plan.originalActorId.value, plan.originalActorId.value, historical.policyRevision.value, row.committedAt, plan.semanticDigest.value))
        fault.at(StoreFaultPoint.AFTER_AUDIT)
        val upload = frame(listOf("ukkera.journal-upload/v1", scope.branchId.value, authority.epoch.value.toString(),
            next.value.toString(), hash.value).map(String::encodeToByteArray))
        dao.insertOutbox(listOf(OutboxRow(scope.storageKey(), plan.operationId.value, 0, SYNC_JOB, upload, sha256(upload).value)))
        fault.at(StoreFaultPoint.AFTER_OUTBOX)
        check(dao.advance(scope.storageKey(), branch.revision, Revision(branch.revision).next().value, next.value, hash.value) == 1)
    }

    /** Same registry, authority and actual writer as execution; never a caller-authored requirement. */
    internal fun approvalCommandPreparation(): LocalApprovalCommandPreparation = LocalApprovalCommandPreparation { principal, request, view, additionalResources ->
        if (view !is TransactionView || !view.ownedBy(database, principal)) protectedLocalUnavailable()
        // HELD cashier preview carries no approval lane; refuse before any binding or read.
        if (retailCashierPreview) return@LocalApprovalCommandPreparation null
        stockProjection?.let { view.bindStock(this, database, it) }
        localDisplayDelivery.value?.let { view.bindLocalDisplayDelivery(this, database, it) }
        if (principal.scope != scope || view.scope != scope) return@LocalApprovalCommandPreparation null
        val handler = handlers[request.command] ?: return@LocalApprovalCommandPreparation null
        val normalized = try { handler.normalize(request.payload) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: IllegalArgumentException) { return@LocalApprovalCommandPreparation null }
        catch (_: CharacterCodingException) { return@LocalApprovalCommandPreparation null }
        if (view.originalForKernel(request.operationId) != null) return@LocalApprovalCommandPreparation null
        val digest = semanticDigest(scope, principal.actorId, request.command, normalized)
        val identity = OperationIdentity(scope.branchId, request.operationId, principal.actorId, 1, digest.value)
        val branch = dao.branch(scope.storageKey()) ?: return@LocalApprovalCommandPreparation null
        val recovery = recoveryState(branch)
        val observed = observe(branch, recovery)
        if (!branch.writable || observed.authority != authority ||
            runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED ||
            runtimeVerifier.absentOperation(observed, identity) != RuntimeVerification.VERIFIED) return@LocalApprovalCommandPreparation null
        val reserved = view.reservedOperation(request.operationId)
        if (reserved != null && !reserved.matchesRecorderRoute(principal.actorId, request.command,
                handler.reservedOperationBinding(normalized), handler.physicalRecordingAction(normalized)))
            return@LocalApprovalCommandPreparation null
        val context = CommandContext(scope, principal.actorId, request.operationId, request.command, digest,
            actionApprovalRequested = true)
        view.bindStockCommand(context)
        val prepared = handler.prepare(normalized, view, context)
        val requirement = prepared.requirement
        val binding = requirement.binding
        check(requirement.scope == scope && binding != null && binding.operationId == request.operationId && binding.payloadDigest == digest)
        if (reserved != null && reserved.actorId != principal.actorId &&
            !reserved.matchesSupervisedResolutionRequirement(requirement)) return@LocalApprovalCommandPreparation null
        if (requirement.permission.verb != PermissionVerb.PERFORM || !prepared.allowsActionApproval ||
            prepared.additionalRequirements.isNotEmpty())
            return@LocalApprovalCommandPreparation null
        // Only the trusted approval service supplies these derived manager/approval identities.
        // They supplement the actual business footprint in this SAME writer/recovery cut.
        check(additionalResources.size <= 2 && additionalResources.all { it.kind == RecoveryResourceKind.AUTHORIZATION })
        val resources = prepared.affectedResources.toSet() + additionalResources
        if (RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, principal.actorId) !in resources ||
            RecoveryAdmissionPolicy.evaluate(recovery, scope.branchId, resources,
                prepared.recoveryHoldBarrierKinds.toSet()) != ResourceAdmissionDecision.ADMITTED) return@LocalApprovalCommandPreparation null
        if (prepared.admissionRestriction != null) return@LocalApprovalCommandPreparation null
        PreparedLocalApprovalCommand(requirement, resources, actionApprovalBusinessAttribution(request.command, prepared))
    }

    /** Both independent trusted declarations are necessary, neither supplies authority. */
    private fun actionApprovalBusinessAttribution(command: CommandKey,
        prepared: PreparedMutation): ActionApprovalBusinessAttributionSupport =
        if (prepared.actionApprovalBusinessAttribution == ActionApprovalBusinessAttributionSupport.PRESERVE_ORIGINAL_REQUESTER &&
            historyAttributionSupport[command] == ActionApprovalBusinessAttributionSupport.PRESERVE_ORIGINAL_REQUESTER)
            ActionApprovalBusinessAttributionSupport.PRESERVE_ORIGINAL_REQUESTER
        else ActionApprovalBusinessAttributionSupport.UNSUPPORTED

    /** One request-owned capture; provisional fields never escape the complete outer read. */
    private class ChangesRead(
        val profile: LocalMasterRpcWorkflowProfile,
        val previous: LocalMasterChangeCursorV1?,
        val strictCut: Boolean,
    ) {
        var cursor: LocalMasterChangeCursorV1? = null
        var unchanged: Boolean = false
        var refusal: LocalMasterChangesFailureV1? = null
    }

    public suspend fun snapshot(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1? = null): LocalMasterChangesReplyV1 =
        changesRead(principal, selection, ChangesRead(profile, expectedCut, true), null)

    public suspend fun pull(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, cursor: LocalMasterChangeCursorV1): LocalMasterChangesReplyV1 =
        changesRead(principal, selection, ChangesRead(profile, cursor, false), null)

    internal suspend fun snapshotRpcBusiness(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?, audience: RoomLocalDisplayRpcAudience): LocalMasterChangesReplyV1 =
        changesRead(principal, selection, ChangesRead(profile, expectedCut, true), audience)

    internal suspend fun pullRpcBusiness(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, cursor: LocalMasterChangeCursorV1, audience: RoomLocalDisplayRpcAudience): LocalMasterChangesReplyV1 =
        changesRead(principal, selection, ChangesRead(profile, cursor, false), audience)

    internal suspend fun snapshotRpcOriginal(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?, resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesReplyV1 {
        if ((profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && profile != LocalMasterRpcWorkflowProfile.WAREHOUSES) ||
            !verifier.belongsTo(database, authorizationSource))
            return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        return changesRead(null, selection, ChangesRead(profile, expectedCut, true), null,
            OriginalReadAuthentication(credentials, resource, verifier))
    }

    internal suspend fun pullRpcOriginal(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, cursor: LocalMasterChangeCursorV1, resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesReplyV1 {
        if ((profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && profile != LocalMasterRpcWorkflowProfile.WAREHOUSES) ||
            !verifier.belongsTo(database, authorizationSource))
            return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        return changesRead(null, selection, ChangesRead(profile, cursor, false), null,
            OriginalReadAuthentication(credentials, resource, verifier))
    }

    private suspend fun changesRead(principal: AuthenticatedPrincipal?, selection: ReadRequest, capture: ChangesRead,
        audience: RoomLocalDisplayRpcAudience?, authentication: OriginalReadAuthentication? = null): LocalMasterChangesReplyV1 {
        if (capture.profile == LocalMasterRpcWorkflowProfile.KITCHEN) {
            val access = audience?.access as? LocalMasterRpcBusinessAccess.Read
            if (access == null || access.profile != capture.profile || access.request.query != selection.query ||
                access.request.payload != selection.payload)
                return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        } else if (audience != null) {
            return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        }
        return when (val reply = readInternal(principal, selection, audience, capture, authentication)) {
            is ReadReply.Unavailable -> LocalMasterChangesReplyV1.Unavailable(
                // A later authorization/finalization/storage failure always wins over a
                // provisional cursor refusal. Only the exact clean refusal is publishable.
                if (reply.reason == ReadFailure.MALFORMED_REQUEST) capture.refusal ?: changesFailure(reply.reason)
                else changesFailure(reply.reason))
            is ReadReply.Data -> {
                val cursor = capture.cursor
                    ?: return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
                if (capture.unchanged) LocalMasterChangesReplyV1.Unchanged(cursor, reply.observedAt)
                else LocalMasterChangesReplyV1.Snapshot(reply, cursor)
            }
        }
    }

    private fun changesKeyAccepted(profile: LocalMasterRpcWorkflowProfile, key: ReadKey): Boolean = when (profile) {
        LocalMasterRpcWorkflowProfile.SUPPLIERS, LocalMasterRpcWorkflowProfile.WAREHOUSES -> true
        LocalMasterRpcWorkflowProfile.REPORTS -> LocalMasterReportRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS -> LocalMasterStockTransferRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.KITCHEN -> LocalMasterKitchenRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.RETAIL_ORDERS -> LocalMasterRetailOrderRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS -> LocalMasterPaymentCorrectionRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS -> LocalMasterCustomerReceiptRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.FOOD_CHECKS -> LocalMasterFoodCheckRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL -> LocalMasterFoodCashFinancialRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS -> LocalMasterFoodTableAssignmentRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE -> LocalMasterInvoiceCaptureRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.INVOICE_MATCHING -> LocalMasterInvoiceMatchingRpcKeysV1.accepts(key)
        LocalMasterRpcWorkflowProfile.LAN_BUSINESS -> LocalMasterLanBusinessRpcKeysV1.accepts(key)
    }

    private fun changeCursor(principal: LocalEmployeePrincipal, branch: BranchRow, profile: LocalMasterRpcWorkflowProfile,
        digest: PayloadDigest, projectionDigest: PayloadDigest, grants: List<AuthorizedAction>): LocalMasterChangeCursorV1 {
        val policy = grants.first().policyRevision
        check(grants.all { it.actorId == principal.actorId && it.authenticationId == principal.sessionId &&
            it.generation == principal.sessionGeneration && it.policyRevision == policy })
        return LocalMasterChangeCursorV1(scope, authority, Revision(branch.revision), JournalSequence(branch.sequence),
            PayloadDigest(branch.journalHash), principal.actorId, principal.deviceId, principal.sessionId,
            principal.sessionGeneration, principal.admissionRevision, policy, profile, digest, projectionDigest)
    }

    private fun sameChangeBinding(left: LocalMasterChangeCursorV1, right: LocalMasterChangeCursorV1): Boolean =
        left.scope == right.scope && left.authority == right.authority && left.actorId == right.actorId &&
            left.deviceId == right.deviceId && left.sessionId == right.sessionId &&
            left.sessionGeneration == right.sessionGeneration && left.admissionRevision == right.admissionRevision &&
            left.policyRevision == right.policyRevision && left.profile == right.profile

    private fun sameChangeCut(left: LocalMasterChangeCursorV1, right: LocalMasterChangeCursorV1): Boolean =
        left.branchRevision == right.branchRevision && left.sequence == right.sequence && left.journalHash == right.journalHash

    private fun checkedChangeMetadata(row: ChangeJournalMetadata): ChangeJournalMetadata {
        check(row.storageValid && row.byteCount in 1L..MAX_RETAINED_ENVELOPE_BYTES.toLong() && row.sequence >= 1 &&
            row.epoch == authority.epoch.value && DomainId(checkNotNull(row.assignmentId)) == authority.assignmentId)
        OperationId(checkNotNull(row.operationId))
        PayloadDigest(checkNotNull(row.previousHash))
        PayloadDigest(checkNotNull(row.hash))
        return row
    }

    /** Validates actual retained envelope bytes; these values never become an RPC projection. */
    private suspend fun checkChangeEnvelope(metadata: ChangeJournalMetadata) {
        val row = checkNotNull(dao.changeJournalEnvelope(scope.storageKey(), metadata.epoch, metadata.sequence))
        check(row.scope == scope.storageKey() && row.operationId == metadata.operationId &&
            row.assignmentId == metadata.assignmentId && row.epoch == metadata.epoch && row.sequence == metadata.sequence &&
            row.previousHash == metadata.previousHash && row.hash == metadata.hash && row.envelope.size.toLong() == metadata.byteCount)
        var operation: OperationRow? = null
        try {
            check(sha256(row.envelope) == PayloadDigest(checkNotNull(metadata.hash)))
            val operationId = OperationId(checkNotNull(metadata.operationId))
            val bounds = checkNotNull(dao.retainedOperationMetadata(scope.storageKey(), operationId.value))
            check(bounds.storageValid && bounds.byteCount in 0L..MAX_STORED_BYTES.toLong())
            val original = checkNotNull(dao.operation(scope.storageKey(), operationId.value)).also { operation = it }
            if (RetainedCommandFramesV2.isRoot(row.envelope)) {
                val root = RetainedCommandFramesV2.decodeRoot(row.envelope).identity
                check(root.scope == scope && root.assignmentId == authority.assignmentId && root.authorityEpoch == authority.epoch &&
                    root.sequence.value == metadata.sequence && root.producer.operationId == operationId &&
                    root.previousJournalHash.value == metadata.previousHash && original.scope == scope.storageKey() &&
                    original.operationId == operationId.value && original.epoch == metadata.epoch &&
                    original.sequence == metadata.sequence && original.actorId == root.producer.originalActorId.value &&
                    original.command == root.producer.command.name && original.commandVersion == root.producer.command.version &&
                    original.digest == root.producer.semanticDigest.value && original.outcome == "committed" &&
                    original.authenticationId == root.authenticationId.value && original.policyRevision == root.policyRevision.value &&
                    original.committedAt == root.recordedAt.toString() && original.resultHash == root.resultHash.value &&
                    sha256(original.result) == root.resultHash)
            } else {
                val legacy = checkNotNull(decodeRetainedCommand(scope, operationId, original, row))
                check(legacy.assignmentId == authority.assignmentId && legacy.authorityEpoch == authority.epoch &&
                    legacy.sequence.value == metadata.sequence && legacy.previousJournalHash.value == metadata.previousHash)
            }
        } finally {
            row.envelope.fill(0)
            operation?.result?.fill(0)
        }
    }

    private suspend fun currentChangeHead(cursor: LocalMasterChangeCursorV1): ChangeJournalMetadata? {
        if (cursor.sequence.value == 0L) {
            check(dao.changeJournalWindow(scope.storageKey(), authority.epoch.value, 0, 1).isEmpty())
            return null
        }
        val rows = dao.changeJournalWindow(scope.storageKey(), authority.epoch.value, cursor.sequence.value - 1, 2)
        check(rows.size == 1)
        val head = checkedChangeMetadata(rows.single())
        check(head.sequence == cursor.sequence.value && head.hash == cursor.journalHash.value)
        checkChangeEnvelope(head)
        return head
    }

    private suspend fun validateChangeCursor(capture: ChangesRead, current: LocalMasterChangeCursorV1): LocalMasterChangesFailureV1? {
        val head = currentChangeHead(current)
        val previous = capture.previous ?: return null
        if (!sameChangeBinding(previous, current) || (!capture.strictCut && previous.selectorDigest != current.selectorDigest))
            return LocalMasterChangesFailureV1.CURSOR_EXPIRED
        if (previous.sequence > current.sequence || previous.branchRevision > current.branchRevision)
            return LocalMasterChangesFailureV1.MALFORMED_REQUEST
        if (previous.sequence == current.sequence) {
            if (!sameChangeCut(previous, current)) return LocalMasterChangesFailureV1.MALFORMED_REQUEST
            return null
        }
        if (previous.branchRevision >= current.branchRevision) return LocalMasterChangesFailureV1.MALFORMED_REQUEST
        if (capture.strictCut) return LocalMasterChangesFailureV1.CURSOR_EXPIRED
        val lag = current.sequence.value - previous.sequence.value
        if (lag > LOCAL_MASTER_CHANGES_MAX_CURSOR_LAG_V1) return LocalMasterChangesFailureV1.CURSOR_EXPIRED
        val includesSaved = previous.sequence.value > 0
        val count = lag.toInt() + if (includesSaved) 1 else 0
        val rows = dao.changeJournalWindow(scope.storageKey(), authority.epoch.value,
            if (includesSaved) previous.sequence.value - 1 else 0, count + 1)
        check(rows.size == count)
        var sequence = if (includesSaved) previous.sequence.value else 1L
        var hash: String? = null
        var bytes = 0L
        for (item in rows) {
            val row = checkedChangeMetadata(item)
            check(row.sequence == sequence && (hash == null || row.previousHash == hash))
            if (sequence != current.sequence.value) sequence++
            hash = row.hash
            bytes += row.byteCount // <=4097 validated envelopes of at most 4MiB: cannot overflow Long.
        }
        check(rows.last().sequence == current.sequence.value && hash == current.journalHash.value && head == rows.last())
        // Validate all scalar identities, continuity and hash shapes before legitimate expiry.
        // No body allocation occurs for the range until this bounded total has been checked.
        if (bytes > LOCAL_MASTER_CHANGES_MAX_CATCH_UP_BYTES_V1) return LocalMasterChangesFailureV1.CURSOR_EXPIRED
        rows.forEach { if (it.sequence != current.sequence.value) checkChangeEnvelope(it) }
        val savedHash = if (includesSaved) rows.first().hash else rows.first().previousHash
        if (savedHash != previous.journalHash.value) return LocalMasterChangesFailureV1.MALFORMED_REQUEST
        return null
    }

    private class BatchReadSelection(val handler: MasterReadHandler, val request: ReadRequest,
        val normalized: StoredBytes)

    private class OriginalReadAuthentication(val credentials: LocalGatewayCredentials,
        val resource: LocalMasterRpcResourceSession?, val verifier: RoomLocalAccessPrincipalVerifier)

    private suspend fun authenticateOriginalRead(connection: Transactor, authentication: OriginalReadAuthentication,
        requestContext: CoroutineContext, captureInitialCommandCut: Boolean = false): RoomLocalAccessPrincipalVerifier.ReadVerification? {
        if (!authentication.verifier.belongsTo(database, authorizationSource)) return null
        if (authentication.resource != null && !authentication.resource.current()) return null
        val verified = authentication.verifier.authenticateAtReadWriter(database, connection,
            authentication.credentials, requestContext, captureInitialCommandCut = captureInitialCommandCut) ?: return null
        val principal = verified.principal
        if (principal.scope != scope) return null
        val resource = authentication.resource ?: return verified
        return verified.takeIf { principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            resource.matchesOriginal(principal) }
    }

    private sealed interface AuthorizedReadPreparation {
        class Ready(val prepared: PreparedRead, val grants: List<AuthorizedAction>) : AuthorizedReadPreparation
        data object Denied : AuthorizedReadPreparation
        data object CapacityExceeded : AuthorizedReadPreparation
    }

    /** Shared typed requirements path; no batch can replace it with an identity-only grant. */
    private suspend fun prepareAuthorizedRead(principal: LocalEmployeePrincipal, request: ReadRequest,
        handler: MasterReadHandler, normalized: StoredBytes, digest: PayloadDigest,
        view: TransactionView, policy: AuthorizationPolicy, remainingRequirements: Int = 256): AuthorizedReadPreparation {
        val prepared = handler.prepare(normalized, view, ReadContext(scope, principal.actorId, request.query, digest))
        val requirements = prepared.requirements.toList()
        check(requirements.size in 1..256) { "Query must declare bounded authorization requirements" }
        if (requirements.size > remainingRequirements) return AuthorizedReadPreparation.CapacityExceeded
        val grants = requirements.map { requirement ->
            check(requirement.scope == scope) { "Query returned cross-scope requirement" }
            requirement.binding?.let {
                check(it.operationId == null && it.payloadDigest == digest) {
                    "Query authorization is not bound to normalized input"
                }
            }
            when (val authorization = policy.authorize(principal, requirement)) {
                is AuthorizationDecision.Allowed -> authorization.authorization
                is AuthorizationDecision.Denied -> return AuthorizedReadPreparation.Denied
            }
        }
        return AuthorizedReadPreparation.Ready(prepared, grants)
    }

    /** Whole visible-view replacement; no partial result survives any refusal/finalizer failure. */
    public suspend fun snapshotBatch(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>): LocalMasterChangesBatchReplyV1 =
        snapshotBatchInternal(principal, profile, selections, null)

    private suspend fun snapshotBatchInternal(requestPrincipal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>, authentication: OriginalReadAuthentication?): LocalMasterChangesBatchReplyV1 {
        fun refused(reason: LocalMasterChangesFailureV1): LocalMasterChangesBatchReplyV1 {
            if (reason == LocalMasterChangesFailureV1.STORAGE_UNCERTAIN) physicalService.deny()
            return LocalMasterChangesBatchReplyV1.Unavailable(reason)
        }
        if (retailCashierPreview) return refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
        if ((authentication == null && requestPrincipal !is LocalEmployeePrincipal) ||
            (profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && profile != LocalMasterRpcWorkflowProfile.WAREHOUSES))
            return refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        if (profile == LocalMasterRpcWorkflowProfile.WAREHOUSES && selections.size != 1)
            return refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        if (requestPrincipal != null && requestPrincipal.scope != scope) return refused(LocalMasterChangesFailureV1.WRONG_SCOPE)
        if (selections.size !in 1..LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTORS_V1 ||
            selections.sumOf { it.payload.size.toLong() } > LOCAL_MASTER_CHANGES_BATCH_MAX_SELECTION_BYTES_V1)
            return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        val normalizedSelections = mutableListOf<BatchReadSelection>()
        val distinct = mutableSetOf<Pair<ReadKey, StoredBytes>>()
        for (selection in selections) {
            val handler = readHandlers[selection.query] ?: return refused(LocalMasterChangesFailureV1.UNKNOWN_QUERY)
            val normalized = try {
                handler.normalize(selection.payload)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalArgumentException) {
                return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            } catch (_: CharacterCodingException) {
                return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            }
            if (!distinct.add(selection.query to normalized)) return refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
            if (!changesKeyAccepted(profile, selection.query) ||
                !handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(profile, selection.query, normalized, handler), normalized) ||
                (handler as? MasterLocalDisplayReadHandler)?.requiresDelivery(normalized) == true)
                return refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            normalizedSelections += BatchReadSelection(handler, selection, normalized)
        }
        return try {
            val requestContext = currentCoroutineContext()
            var readVerification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
            val result = database.runtimeConcurrentReaderConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = authenticateOriginalRead(connection, authentication, requestContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null)
                            ?: rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                        readVerification = verified
                        verified.principal
                    }
                    val view = transactionView(connection, principal)
                    try {
                        val reply = run batchBody@ {
                            // This snapshot is confined to this exact original writer/view.
                            // Every requirement is evaluated separately; the original final
                            // protected reread/current sample still qualifies the whole reply.
                            val borrowed = readVerification
                            val source = authorizationSource
                            val current = if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                database.runtimeHistoryOwner != null) {
                                view.currentLocalAuthorization(source, principal, borrowed)
                            } else {
                                authorizationSource.current(principal, view)
                            }
                            val policy = AuthorizationPolicy(CurrentAuthorizationProvider { selected ->
                                if (selected === principal) current else null
                            })
                            if (policy.currentIdentityDenial(principal) != null)
                                return@batchBody refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
                            val branch = dao.branch(scope.storageKey())
                                ?: return@batchBody refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
                            val recovery = recoveryState(branch)
                            val observed = observe(branch, recovery)
                            if (!branch.writable || observed.authority != authority ||
                                runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED)
                                return@batchBody refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED)
                            view.bindStockPreparationCheckpoint()
                            view.bindBusinessPointCheckpoint()
                            val ordinaryLanBusinessBatch = !retailCashierPreview &&
                                profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                                recovery.holds.isEmpty() &&
                                principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                            var remaining = LOCAL_MASTER_CHANGES_BATCH_MAX_REQUIREMENTS_V1
                            val prepared = mutableListOf<AuthorizedReadPreparation.Ready>()
                            val batchError = view.withLiteralRevalidationBatch {
                                for (selection in normalizedSelections) {
                                    val query = selection.request.query
                                    val ready = view.withBatchReadSelectionCut(
                                        selectedCheckoutRead = CheckoutReadScope.STOCK_RESERVATION.takeIf {
                                            ordinaryLanBusinessBatch &&
                                                (query == RETAIL_CHECKOUT_STOCK_READ || query in STOCK_QUANTITY_CHECKOUT_READS)
                                        },
                                        cashierRecordedPayment = ordinaryLanBusinessBatch && query in ORDINARY_RECORDED_PAYMENT_READS,
                                        acceptedReturnActor = principal.actorId.takeIf {
                                            ordinaryLanBusinessBatch && query == RETAIL_ACCEPTED_RETURN_READ &&
                                                selection.handler.supportsRecordedAcceptedReturnRead(selection.normalized)
                                        },
                                    ) {
                                        prepareAuthorizedRead(principal, selection.request, selection.handler,
                                            selection.normalized, queryDigest(scope, principal.actorId, query, selection.normalized),
                                            view, policy, remaining)
                                    }
                                    when (ready) {
                                        AuthorizedReadPreparation.Denied ->
                                            return@withLiteralRevalidationBatch LocalMasterChangesFailureV1.AUTHORIZATION_DENIED
                                        AuthorizedReadPreparation.CapacityExceeded ->
                                            return@withLiteralRevalidationBatch LocalMasterChangesFailureV1.CAPACITY_EXCEEDED
                                        is AuthorizedReadPreparation.Ready -> {
                                            remaining -= ready.grants.size
                                            prepared += ready
                                        }
                                    }
                                }
                                null
                            }
                            if (batchError != null) return@batchBody refused(batchError)
                            val now = clock.now().also(::requireEvidenceV1Time)
                            view.armLocalDisplaySupport()
                            val snapshots = mutableListOf<LocalMasterChangesReplyV1.Snapshot>()
                            var bytes = 0L
                            for ((index, ready) in prepared.withIndex()) {
                                val payload = ready.prepared.project(ready.grants, now)
                                bytes += payload.size
                                if (bytes > LOCAL_MASTER_CHANGES_BATCH_MAX_PROJECTION_BYTES_V1)
                                    return@batchBody refused(LocalMasterChangesFailureV1.CAPACITY_EXCEEDED)
                                val selection = normalizedSelections[index]
                                val cursor = changeCursor(principal, branch, profile,
                                    queryDigest(scope, principal.actorId, selection.request.query, selection.normalized),
                                    sha256(payload.bytes()), ready.grants)
                                if (index == 0) currentChangeHead(cursor)
                                else check(sameChangeBinding(snapshots.first().cursor, cursor) &&
                                    sameChangeCut(snapshots.first().cursor, cursor))
                                snapshots += LocalMasterChangesReplyV1.Snapshot(ReadReply.Data(payload,
                                    Revision(branch.revision), now), cursor)
                            }
                            LocalMasterChangesBatchReplyV1.Snapshot(snapshots)
                        }
                        view.finishPreparationCheckpoints()
                        view.prepareNormalReturn()
                        view.finishNow()
                        reply
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        rollback(refused(LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED))
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadAuthorizationDenied) {
                        rollback(refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadInvalidSelection) {
                        rollback(refused(LocalMasterChangesFailureV1.MALFORMED_REQUEST))
                    } finally { view.close() }
                }
            }
            currentCoroutineContext().ensureActive()
            if (readVerification?.currentAfterRelease() == false || authentication?.resource?.current() == false)
                refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            else result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            refused(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        } catch (_: NativeRoomWorkBusyBeforeSubmission) {
            refused(LocalMasterChangesFailureV1.SERVICE_BUSY)
        } catch (failure: Exception) {
            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_EXECUTION, failure)
            refused(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
        }
    }

    /**
     * Exact fresh READ authorization for an immutable selector family at RPC authorization,
     * status and disclosure boundaries. Pure projections are intentionally checked as well:
     * typed adapters may impose an additional owner/selection refusal in project(). No grant
     * or projection escapes; this method does not recover or replay a financial operation.
     */
    internal suspend fun authorizeChangesBusiness(principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile, selections: List<ReadRequest>): LocalMasterChangesRpcAuthorizationV1 =
        changesAuthorization(snapshotBatch(principal, profile, selections))

    /** Exact native operational composition supplies its SAME verifier/store/source. Token
     * authentication and the FULL typed query share one actual writer transaction; every
     * existing current/final reread and native outer-release check still precedes disclosure. */
    internal suspend fun authorizeChangesBusinessAtWriter(credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile, selections: List<ReadRequest>, resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesRpcAuthorizationV1 {
        if (!verifier.belongsTo(database, authorizationSource))
            return LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        return changesAuthorization(snapshotBatchInternal(null, profile, selections,
            OriginalReadAuthentication(credentials, resource, verifier)))
    }

    private fun changesAuthorization(reply: LocalMasterChangesBatchReplyV1): LocalMasterChangesRpcAuthorizationV1 =
        when (reply) {
            is LocalMasterChangesBatchReplyV1.Snapshot -> LocalMasterChangesRpcAuthorizationV1(
                LocalMasterChangesRpcAccessResultV1.ALLOWED, LocalMasterChangesBindingV1.digest(reply.snapshots.map { it.cursor }),
                reply.snapshots.singleOrNull()?.cursor?.let(LocalMasterChangesBindingV1::readProjectionDigest))
            is LocalMasterChangesBatchReplyV1.Unavailable -> LocalMasterChangesRpcAuthorizationV1(when (reply.reason) {
                LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, LocalMasterChangesFailureV1.WRONG_SCOPE,
                LocalMasterChangesFailureV1.UNKNOWN_QUERY -> LocalMasterChangesRpcAccessResultV1.DENIED
                LocalMasterChangesFailureV1.MALFORMED_REQUEST -> LocalMasterChangesRpcAccessResultV1.MALFORMED_ONLY
                LocalMasterChangesFailureV1.CAPACITY_EXCEEDED -> LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY
                LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED, LocalMasterChangesFailureV1.STORAGE_UNCERTAIN,
                LocalMasterChangesFailureV1.SERVICE_BUSY, LocalMasterChangesFailureV1.CURSOR_EXPIRED -> LocalMasterChangesRpcAccessResultV1.UNAVAILABLE
            }, null)
        }

    /**
     * Fresh protected identity for an immutable NO-DATA capacity-refusal RPC scope only.
     * This path never checks or grants business-read access and can never return ALLOWED.
     * In particular, its successful result cannot release an earlier cached DATA response.
     * The actual registration fixes [profile]; it is never decoded as caller authority.
     */
    internal suspend fun authorizeChangesCapacity(principal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile): LocalMasterChangesRpcAuthorizationV1 =
        authorizeChangesCapacityInternal(principal, profile, null)

    internal suspend fun authorizeChangesCapacityAtWriter(credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile, resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesRpcAuthorizationV1 {
        if ((profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && profile != LocalMasterRpcWorkflowProfile.WAREHOUSES) ||
            !verifier.belongsTo(database, authorizationSource))
            return LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        return authorizeChangesCapacityInternal(null, profile, OriginalReadAuthentication(credentials, resource, verifier))
    }

    private suspend fun authorizeChangesCapacityInternal(requestPrincipal: AuthenticatedPrincipal?,
        profile: LocalMasterRpcWorkflowProfile, authentication: OriginalReadAuthentication?): LocalMasterChangesRpcAuthorizationV1 {
        // Explicit fixed routes only: a future profile must be reviewed here as well.
        when (profile) {
            LocalMasterRpcWorkflowProfile.SUPPLIERS, LocalMasterRpcWorkflowProfile.WAREHOUSES,
            LocalMasterRpcWorkflowProfile.REPORTS, LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS,
            LocalMasterRpcWorkflowProfile.KITCHEN, LocalMasterRpcWorkflowProfile.RETAIL_ORDERS,
            LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS, LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS,
            LocalMasterRpcWorkflowProfile.FOOD_CHECKS, LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
            LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL, LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE,
            LocalMasterRpcWorkflowProfile.INVOICE_MATCHING, LocalMasterRpcWorkflowProfile.LAN_BUSINESS -> Unit
        }
        if (retailCashierPreview) return LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.UNAVAILABLE, null)
        if (authentication == null && (requestPrincipal !is LocalEmployeePrincipal || requestPrincipal.scope != scope))
            return LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        return try {
            val requestContext = currentCoroutineContext()
            var readVerification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
            val result = database.runtimeConcurrentReaderConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = authenticateOriginalRead(connection, authentication, requestContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null)
                            ?: rollback(LocalMasterChangesRpcAccessResultV1.DENIED)
                        readVerification = verified
                        verified.principal
                    }
                    val view = transactionView(connection, principal)
                    try {
                        val allowed = run identityBody@ {
                            var initialRead = readVerification
                            val policy = AuthorizationPolicy(CurrentAuthorizationProvider { actor ->
                                val borrowed = initialRead
                                initialRead = null
                                val source = authorizationSource
                                if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                    database.runtimeHistoryOwner != null) {
                                    view.currentLocalAuthorization(source, actor, borrowed)
                                } else {
                                    source.current(actor, view)
                                }
                            })
                            if (policy.currentIdentityDenial(principal) != null) return@identityBody false
                            val branch = dao.branch(scope.storageKey()) ?: return@identityBody false
                            val observed = observe(branch, recoveryState(branch))
                            branch.writable && observed.authority == authority &&
                                runtimeVerifier.writer(observed) == RuntimeVerification.VERIFIED
                        }
                        view.prepareNormalReturn()
                        view.finishNow()
                        if (allowed) LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY else LocalMasterChangesRpcAccessResultV1.DENIED
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(LocalMasterChangesRpcAccessResultV1.DENIED)
                    } finally { view.close() }
                }
            }
            currentCoroutineContext().ensureActive()
            LocalMasterChangesRpcAuthorizationV1(
                if (readVerification?.currentAfterRelease() == false || authentication?.resource?.current() == false)
                    LocalMasterChangesRpcAccessResultV1.DENIED else result, null)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.DENIED, null)
        } catch (_: Exception) {
            physicalService.deny()
            LocalMasterChangesRpcAuthorizationV1(LocalMasterChangesRpcAccessResultV1.UNAVAILABLE, null)
        }
    }

    /**
     * Current authorized domain read, not raw DAO exposure or an outcome lookup. Like execute,
     * this entry must be called from the supervised request ingress outside any inherited Room
     * loan. Revocation/expiry/policy checks and all projection reads share its serialized writer
     * transaction, including the typed finalizer. No data is released from an inner transaction.
     */
    public suspend fun read(principal: AuthenticatedPrincipal?, request: ReadRequest): ReadReply =
        readInternal(principal, request, null)

    /** Direct original endpoint Read on one real writer loan. Audience-scoped and change-cursor
     * routes retain their existing path. The installed native bearer verifier and all typed read
     * authorization checks still run inside the IMMEDIATE transaction, with peer/time verified
     * again after outer cleanup. */
    internal suspend fun readAtWriter(credentials: LocalGatewayCredentials, request: ReadRequest,
        verifier: RoomLocalAccessPrincipalVerifier): ReadReply {
        if (!permitsBorrowedLocalLookup(verifier)) return ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
        return readInternal(null, request, null, authentication = OriginalReadAuthentication(credentials, null, verifier))
    }

    internal suspend fun readRpcBusiness(principal: AuthenticatedPrincipal?, request: ReadRequest,
        audience: RoomLocalDisplayRpcAudience): ReadReply {
        val access = audience.access as? LocalMasterRpcBusinessAccess.Read
            ?: return ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
        if (access.profile != LocalMasterRpcWorkflowProfile.KITCHEN || access.request.query != request.query ||
            access.request.payload != request.payload) return ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
        return readInternal(principal, request, audience)
    }

    private suspend fun readInternal(requestPrincipal: AuthenticatedPrincipal?, request: ReadRequest,
        rpcAudience: RoomLocalDisplayRpcAudience?, changes: ChangesRead? = null,
        authentication: OriginalReadAuthentication? = null): ReadReply {
        fun refused(reason: ReadFailure): ReadReply {
            if (reason == ReadFailure.AUTHORIZATION_DENIED)
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_CURRENT, IllegalStateException())
            if (reason == ReadFailure.STORAGE_UNCERTAIN) physicalService.deny()
            return ReadReply.Unavailable(reason)
        }
        if (authentication == null) {
            if (requestPrincipal !is LocalEmployeePrincipal) return refused(ReadFailure.AUTHORIZATION_DENIED)
            if (requestPrincipal.scope != scope) return refused(ReadFailure.WRONG_SCOPE)
        } else {
            check(rpcAudience == null)
            if (authentication.resource == null) check(changes == null)
        }
        val handler = readHandlers[request.query] ?: return refused(ReadFailure.UNKNOWN_QUERY)
        val normalized = try {
            handler.normalize(request.payload)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            return refused(ReadFailure.MALFORMED_REQUEST)
        } catch (_: CharacterCodingException) {
            return refused(ReadFailure.MALFORMED_REQUEST)
        }
        // Reference reads share a query key with administration. The installed adapter selects
        // only cashier inputs from the normalized request before any read is prepared.
        if (retailCashierPreview && (request.query !in RETAIL_CASHIER_PREVIEW_READS || rpcAudience != null || changes != null ||
                request.query == RETAIL_CASHIER_REFERENCE_READ && !handler.supportsSettledCheckpointRetailCashierPreview(normalized)))
            return refused(ReadFailure.WRITER_NOT_QUALIFIED)
        if (rpcAudience != null && (!LocalMasterKitchenRpcKeysV1.accepts(request.query) ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.KITCHEN, normalized)))
            return refused(ReadFailure.AUTHORIZATION_DENIED)
        if (changes != null && (!changesKeyAccepted(changes.profile, request.query) ||
            !handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(changes.profile, request.query, normalized, handler), normalized)))
            return refused(ReadFailure.AUTHORIZATION_DENIED)
        val displayRead = (handler as? MasterLocalDisplayReadHandler)?.takeIf { it.requiresDelivery(normalized) }
        val callerContext = currentCoroutineContext()
        var verification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
        return try {
            val result = database.runtimeReadOnlyWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = authenticateOriginalRead(connection, authentication, callerContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null)
                            ?: rollback(refused(ReadFailure.AUTHORIZATION_DENIED))
                        verification = verified
                        verified.principal
                    }
                    if (principal.scope != scope) rollback(refused(ReadFailure.WRONG_SCOPE))
                    val digest = queryDigest(scope, principal.actorId, request.query, normalized)
                    val view = transactionView(connection, principal)
                    try {
                        rpcAudience?.let { view.bindLocalDisplayRpcAudience(it) }
                        val reply = run queryBody@ {
                            var initialRead = verification
                            val policy = AuthorizationPolicy(CurrentAuthorizationProvider { actor ->
                                val borrowed = initialRead
                                initialRead = null
                                val source = authorizationSource
                                if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                    database.runtimeHistoryOwner != null) {
                                    view.currentLocalAuthorization(source, actor, borrowed)
                                } else {
                                    source.current(actor, view)
                                }
                            })
                            if (policy.currentIdentityDenial(principal) != null) {
                                return@queryBody refused(ReadFailure.AUTHORIZATION_DENIED)
                            }
                            val branch = dao.branch(scope.storageKey())
                                ?: return@queryBody refused(ReadFailure.WRITER_NOT_QUALIFIED)
                            val recovery = recoveryState(branch)
                            val observed = observe(branch, recovery)
                            if (!branch.writable || observed.authority != authority ||
                                runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED) {
                                return@queryBody refused(ReadFailure.WRITER_NOT_QUALIFIED)
                            }
                            view.bindStockPreparationCheckpoint()
                            view.bindBusinessPointCheckpoint()
                            val lanBusinessChanges = changes?.profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS
                            if ((request.query == RETAIL_CHECKOUT_STOCK_READ ||
                                    (recovery.holds.isEmpty() && request.query in STOCK_QUANTITY_CHECKOUT_READS)) &&
                                rpcAudience == null && (changes == null || lanBusinessChanges))
                                view.bindCheckoutRead(CheckoutReadScope.STOCK_RESERVATION)
                            // Ordinary cashier reads (including authenticated LAN_BUSINESS client reads)
                            // can use the same recorded source on this authenticated writer cut.
                            val ordinaryCashierRead = rpcAudience == null && (changes == null || lanBusinessChanges) &&
                                recovery.holds.isEmpty() &&
                                principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                            if ((retailCashierPreview && request.query in CASHIER_RECORDED_PAYMENT_READS &&
                                    handler.supportsSettledCheckpointRetailCashierPreview(normalized)) ||
                                (!retailCashierPreview && ordinaryCashierRead &&
                                    request.query in ORDINARY_RECORDED_PAYMENT_READS)) {
                                view.bindCashierRecordedPaymentRead()
                            }
                            if (request.query == RETAIL_ACCEPTED_RETURN_READ && !retailCashierPreview && ordinaryCashierRead &&
                                handler.supportsRecordedAcceptedReturnRead(normalized))
                                view.bindAcceptedReturnPaymentRead(principal.actorId)
                            val ready = when (val result = view.withLiteralRevalidationBatch {
                                prepareAuthorizedRead(principal, request, handler, normalized, digest, view, policy)
                            }) {
                                is AuthorizedReadPreparation.Ready -> result
                                AuthorizedReadPreparation.Denied -> return@queryBody refused(ReadFailure.AUTHORIZATION_DENIED)
                                AuthorizedReadPreparation.CapacityExceeded -> error("Single-query requirement budget unavailable")
                            }
                            val now = clock.now()
                            requireEvidenceV1Time(now)
                            view.armLocalDisplaySupport()
                            val projection = ready.prepared.project(ready.grants, now)
                            if (changes != null) {
                                val cursor = changeCursor(principal, branch, changes.profile, digest,
                                    sha256(projection.bytes()), ready.grants)
                                val refusal = validateChangeCursor(changes, cursor)
                                if (refusal != null) {
                                    changes.refusal = refusal
                                    return@queryBody refused(ReadFailure.MALFORMED_REQUEST)
                                }
                                changes.cursor = cursor
                                changes.unchanged = !changes.strictCut && changes.previous?.let {
                                    sameChangeCut(it, cursor) && it.projectionDigest == cursor.projectionDigest
                                } == true
                            }
                            ReadReply.Data(projection, Revision(branch.revision), now)
                        }
                        view.finishPreparationCheckpoints()
                        view.prepareNormalReturn()
                        view.finishNow()
                        reply
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        rollback(refused(ReadFailure.WRITER_NOT_QUALIFIED))
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        // Denial is data across a successful rollback and outer loan return.
                        // Never infer rollback success from the type of an escaped exception.
                        rollback(refused(ReadFailure.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadAuthorizationDenied) {
                        // A trusted projection may impose a stricter owner restriction.
                        // Successful rollback, not the exception alone, qualifies denial.
                        rollback(refused(ReadFailure.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadInvalidSelection) {
                        rollback(refused(ReadFailure.MALFORMED_REQUEST))
                    } finally { view.close() }
                }
            }
            callerContext.ensureActive()
            if (verification?.currentAfterRelease() == false || authentication?.resource?.current() == false)
                refused(ReadFailure.AUTHORIZATION_DENIED)
            else if (result is ReadReply.Data && displayRead != null &&
                localDisplayDelivery.value?.let { it.reader === displayRead && it.current() } != true)
                refused(ReadFailure.WRITER_NOT_QUALIFIED)
            else if (result is ReadReply.Data && rpcAudience != null && !rpcDisplayCurrent(rpcAudience))
                refused(ReadFailure.AUTHORIZATION_DENIED)
            else result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            if (authentication == null) refused(ReadFailure.STORAGE_UNCERTAIN)
            else refused(ReadFailure.AUTHORIZATION_DENIED)
        } catch (_: NativeRoomWorkBusyBeforeSubmission) {
            refused(ReadFailure.SERVICE_BUSY)
        } catch (failure: Exception) {
            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_EXECUTION, failure)
            refused(ReadFailure.STORAGE_UNCERTAIN)
        }
    }

    /**
     * Direct trusted callers retain ordinary SQL execution and authorized positive recovery.
     * NEW physical work cannot acquire native handles here: this caller may own an outer Room
     * loan even when it is not in a transaction. Use the actual supervised endpoint for that work.
     */
    public suspend fun execute(principal: AuthenticatedPrincipal?, request: MutationRequest): MutationReply =
        executeInternal(principal, request, null)

    internal suspend fun executeFromOwnedIngress(principal: AuthenticatedPrincipal?, request: MutationRequest,
                                                 ingress: PhysicalRecordingOwnedIngress): MutationReply =
        executeInternal(principal, request, ingress)

    /** Direct cohost only. Authenticates the bearer in the actual writer transaction before
     * state or effects are selected, eliminating a redundant pre-execution Room frame for
     * non-physical, non-approval ordinary commands. Staged submissions and retail cashier preview
     * remain strictly restricted to [ROOTED_COMMIT_PHASE_COMMANDS] via their typed selector.
     * A null result selects the usual lane. */
    internal suspend fun executeOrdinaryCollectionAtWriter(credentials: LocalGatewayCredentials,
        request: MutationRequest, verifier: RoomLocalAccessPrincipalVerifier,
        stagedIdentity: OperationIdentity? = null): MutationReply? {
        if (request.actionApprovalId != null || !permitsBorrowedLocalLookup(verifier)) return null
        val requiresRootedSelector = stagedIdentity != null || retailCashierPreview
        if (requiresRootedSelector && request.command !in ROOTED_COMMIT_PHASE_COMMANDS) return null
        val handler = handlers[request.command] ?: return null
        val normalized = try { handler.normalize(request.payload) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return null }
        if (requiresRootedSelector && !admitsRetailCashierPreviewCommand(handler, request.command, normalized, null, null)) return null
        try { if (handler.physicalRecordingAction(normalized) != null) return null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return null }
        val caller = CommandExecutionCaller.AtWriter(credentials, verifier, stagedIdentity = stagedIdentity)
        return publish(executeTransaction(caller, request, handler, normalized, null, false, null), request.operationId)
    }

    /** Only this dedicated actual endpoint path may attach a fresh Start offer to its request. */
    internal suspend fun startPhysicalFromOwnedIngress(principal: AuthenticatedPrincipal?, request: MutationRequest,
        lifetime: PhysicalInteractiveRequestLifetime, ingress: PhysicalRecordingOwnedIngress): PhysicalFreshStartReply =
        startPhysical(principal, request, lifetime, ingress)

    internal suspend fun startRetailPaymentAtWriter(credentials: LocalGatewayCredentials, request: MutationRequest,
        lifetime: PhysicalInteractiveRequestLifetime, ingress: PhysicalRecordingOwnedIngress,
        verifier: RoomLocalAccessPrincipalVerifier): PhysicalFreshStartReply? {
        if (request.command != NativeOriginalDomain.RETAIL_PAYMENT_V3.command || request.actionApprovalId != null ||
            !permitsBorrowedLocalLookup(verifier)) return null
        val registry = physicalInstructionRegistry ?: return null
        if (!ownsInteractiveStart(lifetime, ingress, registry, currentCoroutineContext())) return null
        val handler = handlers[request.command] ?: return null
        if (physicalAuthorizers[request.command] == null) return null
        val selected = try {
            val normalized = handler.normalize(request.payload)
            admitsRetailCashierPreviewCommand(handler, request.command, normalized, null, null) &&
                handler.physicalRecordingAction(normalized)?.isStart() == true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
        if (!selected) return null
        return startPhysical(null, request, lifetime, ingress,
            CommandExecutionCaller.AtWriter(credentials, verifier, lifetime))
    }

    private fun ownsInteractiveStart(lifetime: PhysicalInteractiveRequestLifetime, ingress: PhysicalRecordingOwnedIngress,
        registry: PhysicalInstructionPublicationRegistry, context: CoroutineContext): Boolean =
        lifetime.registry === registry && lifetime.store === this && lifetime.endpoint === ingress.endpointOwner &&
            physicalWorkerCurrent(ingress, context) && physicalService.current() &&
            physicalRecordingGate is PhysicalRecordingInteractiveGate

    private suspend fun startPhysical(principal: AuthenticatedPrincipal?, request: MutationRequest,
        lifetime: PhysicalInteractiveRequestLifetime, ingress: PhysicalRecordingOwnedIngress,
        writerCaller: CommandExecutionCaller.AtWriter? = null): PhysicalFreshStartReply {
        var transferred = false
        var start: PhysicalRecordingCommittedStart? = null
        fun held(reason: DeferredReason): PhysicalFreshStartReply =
            PhysicalFreshStartReply(MutationReply.Deferred(request.operationId, reason), null)
        try {
            val registry = physicalInstructionRegistry ?: return held(DeferredReason.PHYSICAL_RECORDING_HELD)
            val employee = principal as? LocalEmployeePrincipal
            if (writerCaller == null && (employee == null || employee.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
                employee.scope != scope)) return held(DeferredReason.AUTHORIZATION_DENIED)
            if (!ownsInteractiveStart(lifetime, ingress, registry, currentCoroutineContext()))
                return held(DeferredReason.PHYSICAL_RECORDING_HELD)
            val handler = handlers[request.command] ?: return held(DeferredReason.UNKNOWN_COMMAND)
            if (physicalAuthorizers[request.command] == null || request.actionApprovalId != null)
                return held(DeferredReason.PHYSICAL_RECORDING_HELD)
            val normalized = try { handler.normalize(request.payload) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: IllegalArgumentException) { return held(DeferredReason.MALFORMED_REQUEST) }
            catch (_: CharacterCodingException) { return held(DeferredReason.MALFORMED_REQUEST) }
            if (retailCashierPreview && (request.command != NativeOriginalDomain.RETAIL_PAYMENT_V3.command ||
                    !admitsRetailCashierPreviewCommand(handler, request.command, normalized, request.actionApprovalId, null)))
                return held(DeferredReason.HISTORY_INCOMPLETE)
            if (handler.physicalRecordingAction(normalized)?.isStart() != true ||
                (writerCaller == null && !registry.beginStart(lifetime, checkNotNull(employee), request)))
                return held(DeferredReason.PHYSICAL_RECORDING_HELD)
            val result = executeInternal(employee, request, ingress, lifetime, writerCaller = writerCaller)
            start = (result as? MutationReply.Recorded)?.physicalStart
            currentCoroutineContext().ensureActive()
            val exactStart = start
            val offer = if (exactStart != null && physicalWorkerCurrent(ingress, currentCoroutineContext()) && exactStart.deliveryCurrent())
                registry.offer(lifetime, exactStart) else null
            transferred = offer != null
            // Replay/deferred/Held may retain genuine historical metadata, never an offer.
            return PhysicalFreshStartReply(result, offer)
        } finally {
            if (!transferred) { lifetime.deny(); start?.denyDelivery() }
        }
    }

    /** Exact installed native call ownership, not a caller lease or a public accepting ticket. */
    private class InteractiveNativeTicket(
        val binding: PhysicalInstructionNativeBinding,
        val lease: PhysicalNativeInstructionLease,
    ) {
        init { check(lease.binding === binding && lease.canonicalRequirement == binding.canonicalRequirement) }
    }

    internal suspend fun publishPhysicalFromOwnedIngress(principal: AuthenticatedPrincipal?, offer: PhysicalInstructionOffer,
        lifetime: PhysicalInteractiveRequestLifetime, ingress: PhysicalRecordingOwnedIngress): PhysicalInstructionReply {
        var transferred = false
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_CORE_ENTERED)
        try {
            val registry = physicalInstructionRegistry ?: return PhysicalInstructionReply.Held
            val gate = physicalRecordingGate as? PhysicalRecordingInteractiveGate ?: return PhysicalInstructionReply.Held
            val start = offer.committedStart
            val origin = start.interactiveOrigin
            if (principal !is LocalEmployeePrincipal || !origin.matches(principal) || origin.storeOwner !== this ||
                origin.storeIncarnationId != physicalStoreIncarnation || origin.serviceIncarnationId != physicalServiceIncarnation ||
                start.authority != authority || lifetime.registry !== registry || lifetime.store !== this ||
                lifetime.endpoint !== ingress.endpointOwner || !physicalService.current() || !start.deliveryCurrent())
                return PhysicalInstructionReply.Held
            if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) return PhysicalInstructionReply.StorageUncertain
            val handler = handlers[start.command] ?: return PhysicalInstructionReply.Held
            if (retailCashierPreview && start.command != NativeOriginalDomain.RETAIL_PAYMENT_V3.command)
                return PhysicalInstructionReply.Held
            val authorizer = physicalAuthorizers[start.command] ?: return PhysicalInstructionReply.Held
            if (handler !== origin.handlerOwner || authorizer.domainProfile != start.domainProfile) return PhysicalInstructionReply.Held
            val binding = registry.claimPreparation(offer, lifetime, ingress, gate) ?: return PhysicalInstructionReply.Held
            var nativeLease: PhysicalNativeInstructionLease? = null
            var cleanupUncertain = false
            var authorized = false
            var authorizingResult: InteractiveAuthorization = InteractiveAuthorization.HELD
            try {
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_NATIVE_PREPARE_ENTERED)
                val prepared = gate.prepareInstruction(binding)
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_NATIVE_PREPARE_RETURNED)
                // Immediately take an actually returned SAME-binding lease, before cancellation
                // may throw. A provider retains responsibility for delivery that never resumes.
                if (prepared is PhysicalNativeInstructionPreparation.Prepared) {
                    check(prepared.lease.binding === binding)
                    nativeLease = prepared.lease
                }
                currentCoroutineContext().ensureActive()
                authorizingResult = when (prepared) {
                    PhysicalNativeInstructionPreparation.Held -> InteractiveAuthorization.HELD
                    PhysicalNativeInstructionPreparation.StorageUncertain -> InteractiveAuthorization.STORAGE_UNCERTAIN
                    is PhysicalNativeInstructionPreparation.Prepared -> {
                        if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) InteractiveAuthorization.STORAGE_UNCERTAIN
                        else if (binding.denial.denied || !start.deliveryCurrent()) InteractiveAuthorization.HELD
                        else {
                            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_AUTHORIZATION_ENTERED)
                            val authorization = authorizeRetainedPhysical(principal, handler, authorizer, registry,
                                InteractiveNativeTicket(binding, prepared.lease))
                            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_AUTHORIZATION_RETURNED)
                            authorization
                        }
                    }
                }
                authorized = authorizingResult == InteractiveAuthorization.AUTHORIZED &&
                    physicalWorkerCurrent(ingress, currentCoroutineContext()) && !binding.denial.denied
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                reportPhysicalRecordingFailure(failure)
                authorizingResult = InteractiveAuthorization.STORAGE_UNCERTAIN
            } finally {
                // Distinct instruction/event custody was pre-reserved by prepareInstruction.
                // Normal release frees ONLY temporary leases, not the independent continuation.
                if (!authorized) lifetime.deny()
                nativeLease?.let { lease ->
                    try {
                        if (!ingress.sameWorkerContext(currentCoroutineContext())) cleanupUncertain = true
                        else {
                            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_RELEASE_ENTERED)
                            val released = withContext(NonCancellable) { gate.releaseInstruction(lease) }
                            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_RELEASE_RETURNED)
                            cleanupUncertain = released != PhysicalRecordingNativeRelease.RELEASED
                        }
                    } catch (_: Exception) { cleanupUncertain = true }
                }
                if (cleanupUncertain || authorizingResult == InteractiveAuthorization.STORAGE_UNCERTAIN) {
                    lifetime.deny()
                    physicalService.deny()
                }
            }
            if (cleanupUncertain || authorizingResult == InteractiveAuthorization.STORAGE_UNCERTAIN)
                return PhysicalInstructionReply.StorageUncertain
            currentCoroutineContext().ensureActive()
            if (!authorized || binding.denial.denied || !start.deliveryCurrent()) return PhysicalInstructionReply.Held
            if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                physicalService.deny()
                return PhysicalInstructionReply.StorageUncertain
            }
            // NO native or other open callback after this separate owned post-loan clock phase.
            val publication = registry.publishAfterNormalReturn(binding, currentCoroutineContext()) ?: return PhysicalInstructionReply.Held
            transferred = true
            return PhysicalInstructionReply.Published(publication)
        } finally {
            if (!transferred) { offer.deny(); lifetime.deny() }
        }
    }

    private enum class InteractiveAuthorization { AUTHORIZED, HELD, STORAGE_UNCERTAIN }

    /** Read-only current authorization under the SAME real writer, not Start prepare/evaluate. */
    private suspend fun authorizeRetainedPhysical(principal: LocalEmployeePrincipal, handler: MasterCommandHandler,
        authorizer: MasterPhysicalInteractiveAuthorizer, registry: PhysicalInstructionPublicationRegistry,
        ticket: InteractiveNativeTicket): InteractiveAuthorization = try {
        val binding = ticket.binding
        val start = binding.committedStart
        val origin = binding.origin
        val result = database.runtimeReadOnlyWriterConnection { connection ->
            requireDurableWriter(connection)
            connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                val view = transactionView(connection, principal, PhysicalInstructionReadTrace(permanence))
                try {
                    val prepared = run authorize@ {
                        if (!origin.matches(principal) || binding.denial.denied) return@authorize false
                        val policy = AuthorizationPolicy(CurrentAuthorizationProvider { authorizationSource.current(it, view) })
                        if (policy.currentIdentityDenial(principal) != null) return@authorize false
                        val branch = dao.branch(scope.storageKey()) ?: return@authorize false
                        val recovery = recoveryState(branch)
                        val observed = observe(branch, recovery)
                        if (!branch.writable || observed.authority != authority || start.authority != authority ||
                            runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED) return@authorize false
                        val retailPaymentStart = start.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command &&
                            start.startKind == PhysicalRecordingStartKind.PAYMENT
                        val retailRefundStart = start.command == NativeOriginalDomain.RETAIL_REFUND_V3.command &&
                            start.startKind == PhysicalRecordingStartKind.REFUND
                        if (retailPaymentStart) view.bindCheckoutRead(CheckoutReadScope.STOCK_RESERVATION)
                        if (retailPaymentStart || retailRefundStart || database.runtimeHistoryOwner?.rootedBusinessReads == true) {
                            view.bindStockPreparationCheckpoint()
                            view.bindBusinessPointCheckpoint()
                        }
                        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_RETAINED_READ_ENTERED)
                        val retained = view.retainedCommand(start.operationId)
                        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_RETAINED_READ_RETURNED)
                        if (retained == null) return@authorize false
                        if (!retained.committed || retained.scope != scope || retained.operationId != start.operationId ||
                            retained.originalActorId != start.originalActorId || retained.authenticationId != origin.authenticationId ||
                            retained.command != start.command || retained.normalized != origin.normalized ||
                            retained.semanticDigest != start.semanticDigest || retained.resultHash != start.resultDigest ||
                            retained.recordedAt != start.recordedAt || retained.sequence != start.sequence ||
                            retained.journalHash != start.journalHash || retained.assignmentId != authority.assignmentId ||
                            retained.authorityEpoch != authority.epoch) return@authorize false
                        val action = handler.physicalRecordingAction(origin.normalized)
                        if (handler !== origin.handlerOwner || authorizer !== physicalAuthorizers[start.command] ||
                            authorizer.command != start.command || authorizer.domainProfile != start.domainProfile ||
                            action == null || !action.isStart() || action.startKind() != start.startKind) return@authorize false
                        val now = clock.now()
                        requireEvidenceV1Time(now)
                        val context = CommandContext(scope, start.originalActorId, start.operationId, start.command, start.semanticDigest,
                            physicalParticipants = PhysicalRecordingParticipants(authority, origin.deviceId, start.originalActorId))
                        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_DOMAIN_PREPARE_ENTERED)
                        if (retailPaymentStart || retailRefundStart) view.bindRecordedInteractiveRetailStart(start)
                        val requirement = view.withLiteralRevalidationBatch {
                            authorizer.prepareRetainedStartAuthorization(
                                view, PhysicalRetainedStartContext(context, start, now),
                            )
                        }
                        view.finishPreparationCheckpoints()
                        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_DOMAIN_PREPARE_RETURNED)
                        if (requirement == null) return@authorize false
                        val authorization = requirement.authorization
                        val bound = authorization.binding
                        val originalDomain = NativeOriginalDomain.entries.singleOrNull { domain ->
                            domain.command == start.command && domain.domainProfile == start.domainProfile && domain.startKind == start.startKind
                        } ?: return@authorize false
                        val expectedAction = when (originalDomain) {
                            NativeOriginalDomain.RETAIL_PAYMENT_V3, NativeOriginalDomain.FOOD_PAYMENT_V1 -> SecurityAction.COLLECTION_ATTEST
                            NativeOriginalDomain.RETAIL_REFUND_V3, NativeOriginalDomain.FOOD_REFUND_V1 -> SecurityAction.REFUND_RECORD
                            NativeOriginalDomain.SUPPLIER_CASH_V1 -> SecurityAction.SUPPLIER_CASH_SETTLE
                        }
                        if (requirement.canonicalRequirement != start.requirementBytes || authorization.scope != scope ||
                            bound == null || bound.operationId != start.operationId || bound.payloadDigest != start.semanticDigest ||
                            authorization.permission.verb != PermissionVerb.PERFORM || authorization.permission.action != expectedAction ||
                            (authorization.owner as? OwnerConstraint.OwnerPrivate)?.ownerId != start.originalActorId) return@authorize false
                        when (val decision = policy.authorize(principal, authorization)) {
                            is AuthorizationDecision.Denied -> return@authorize false
                            is AuthorizationDecision.Allowed -> check(decision.authorization.isBoundTo(authorization, principal.actorId))
                        }
                        val resources = requirement.affectedResources
                        if (RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, principal.actorId) !in resources ||
                            RecoveryAdmissionPolicy.evaluate(recovery, scope.branchId, resources, requirement.recoveryHoldBarrierKinds) !=
                            ResourceAdmissionDecision.ADMITTED) return@authorize false
                        view.armLocalDisplaySupport()
                        view.attachPhysicalAuthorization(registry, binding, resources, requirement.businessDeadlineExclusive)
                        true
                    }
                    view.prepareNormalReturn()
                    view.finishNow() // Last callback is the SAME protected environment observation.
                    prepared
                } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                    rollback(false)
                } catch (_: PhysicalRecordingFinalDenied) {
                    rollback(false)
                } catch (_: RoomCurrentLocalAuthorizationDenied) {
                    rollback(false)
                } finally {
                    view.close()
                }
            }
        }
        currentCoroutineContext().ensureActive()
        if (result) InteractiveAuthorization.AUTHORIZED else InteractiveAuthorization.HELD
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: Exception) {
        reportPhysicalRecordingFailure(failure)
        InteractiveAuthorization.STORAGE_UNCERTAIN
    }

    /**
     * End-only hook for EVERY actual protected business write, before approval consumption or
     * persist. The separately owned native-original importer must call this from its own SAME
     * writer after enforcing its closed effect inventory; this hook grants it no importer rights.
     * Branch authority/recovery/custody replacement must instead retire/deny the whole service.
     */
    internal fun invalidatePhysicalBeforeWrite(operationId: OperationId, aggregates: Set<AggregateKey>,
        claims: Set<ClaimKey>, preparedResources: Set<RecoveryResourceKey>) {
        physicalInstructionRegistry?.denyBusinessWrite(scope, operationId, aggregates, claims, preparedResources)
    }

    internal suspend fun executeRpcBusiness(principal: AuthenticatedPrincipal?, request: MutationRequest,
        audience: RoomLocalDisplayRpcAudience, ingress: PhysicalRecordingOwnedIngress? = null): MutationReply {
        val access = audience.access as? LocalMasterRpcBusinessAccess.Execute
            ?: return MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED)
        if (access.profile != LocalMasterRpcWorkflowProfile.KITCHEN || access.request.operationId != request.operationId ||
            access.request.command != request.command || access.request.payload != request.payload ||
            request.actionApprovalId != null) return MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED)
        val result = executeInternal(principal, request, ingress, rpcAudience = audience)
        return if (result is MutationReply.Recorded && !rpcDisplayCurrent(audience))
            MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED) else result
    }

    private suspend fun executeInternal(authenticated: AuthenticatedPrincipal?, request: MutationRequest,
                                         ingress: PhysicalRecordingOwnedIngress?,
                                         interactiveLifetime: PhysicalInteractiveRequestLifetime? = null,
                                         rpcAudience: RoomLocalDisplayRpcAudience? = null,
                                         writerCaller: CommandExecutionCaller.AtWriter? = null): MutationReply {
        fun deferred(reason: DeferredReason): MutationReply {
            if (reason == DeferredReason.PHYSICAL_RECORDING_HELD)
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PHYSICAL_CLIENT_NATIVE_ACQUIRE, IllegalStateException())
            // Withdraw physical continuations immediately, before cleanup or endpoint delivery.
            // Endpoint supervision separately retires the actual database/service on uncertainty.
            if (reason == DeferredReason.STORAGE_UNCERTAIN) physicalService.deny()
            return MutationReply.Deferred(request.operationId, reason)
        }
        if (writerCaller == null && authenticated !is LocalEmployeePrincipal) return deferred(DeferredReason.AUTHORIZATION_DENIED)
        if (authenticated is LocalEmployeePrincipal && authenticated.scope != scope) return deferred(DeferredReason.WRONG_SCOPE)
        val handler = handlers[request.command] ?: return deferred(DeferredReason.UNKNOWN_COMMAND)
        val normalized = try {
            handler.normalize(request.payload)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            return deferred(DeferredReason.MALFORMED_REQUEST)
        } catch (_: CharacterCodingException) {
            return deferred(DeferredReason.MALFORMED_REQUEST)
        }
        if (retailCashierPreview && !admitsRetailCashierPreviewCommand(handler, request.command, normalized,
                request.actionApprovalId, rpcAudience))
            return deferred(DeferredReason.HISTORY_INCOMPLETE)
        if (rpcAudience != null && (!LocalMasterKitchenRpcKeysV1.accepts(request.command) ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.KITCHEN, normalized)))
            return deferred(DeferredReason.AUTHORIZATION_DENIED)
        val physicalAction = try { handler.physicalRecordingAction(normalized) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: IllegalArgumentException) { return deferred(DeferredReason.MALFORMED_REQUEST) }
        catch (_: Exception) { return deferred(DeferredReason.STORAGE_UNCERTAIN) }
        val caller = writerCaller ?: (authenticated as LocalEmployeePrincipal).let { principal ->
            val digest = semanticDigest(scope, principal.actorId, request.command, normalized)
            CommandExecutionCaller.Existing(principal, digest,
                OperationIdentity(scope.branchId, request.operationId, principal.actorId, 1, digest.value))
        }
        check(writerCaller == null || (physicalAction?.isStart() == true && writerCaller.interactiveStart === interactiveLifetime))

        if (physicalAction == null) return publish(executeTransaction(caller, request, handler, normalized,
            null, false, null, rpcAudience), request.operationId)

        if (rpcAudience != null) return deferred(DeferredReason.AUTHORIZATION_DENIED)

        // Native-free, real domain preflight. Positive operation+journal recovery occurs first
        // and remains available even when no endpoint/native owner exists or capacity is full.
        if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_PREFLIGHT_ENTERED)
        val first = executeTransaction(caller, request, handler, normalized, physicalAction, true, null)
        if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_PREFLIGHT_RETURNED)
        if (first !is KernelReply.PhysicalAdmission) return publish(first, request.operationId)
        if (ingress == null || !physicalWorkerCurrent(ingress, currentCoroutineContext()) || !physicalService.current()) {
            return deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
        }
        val actualCaller = first.caller
        val binding = PhysicalRecordingInvocationBinding(this, handler, actualCaller.principal, physicalStoreIncarnation,
            physicalServiceIncarnation, DomainId.random(), authority, request.operationId, request.command,
            actualCaller.digest, normalized, first.admission, PhysicalRecordingNativeLatch(physicalService), interactiveLifetime)
        var issuedStart: PhysicalRecordingCommittedStart? = null
        var replyForTransfer: MutationReply.Recorded? = null
        var startEligibleForTransfer = false
        var startTransferred = false
        try {
            var nativeLease: PhysicalRecordingNativeLease? = null
            var cleanupUncertain = false
            val result = try {
                if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_NATIVE_ACQUIRE_ENTERED)
                val acquired = physicalRecordingGate.acquire(binding)
                if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_NATIVE_ACQUIRE_RETURNED)
                // Claim an actually returned SAME-binding lease before any cancellation check can
                // throw. A provider owns handles whose delivery never resumes this continuation.
                if (acquired is PhysicalRecordingAcquire.Ready) {
                    check(acquired.lease.binding === binding) { "Physical acquisition owner mismatch" }
                    nativeLease = acquired.lease
                }
                currentCoroutineContext().ensureActive()
                when (acquired) {
                    PhysicalRecordingAcquire.Held -> deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                    PhysicalRecordingAcquire.Busy -> deferred(DeferredReason.SERVICE_BUSY)
                    PhysicalRecordingAcquire.StorageUncertain -> deferred(DeferredReason.STORAGE_UNCERTAIN)
                    is PhysicalRecordingAcquire.Ready -> {
                        // Context uncertainty is not an ordinary withdrawn capacity. Never enter
                        // another Room/native phase from an unproved inherited connection context.
                        if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                            deferred(DeferredReason.STORAGE_UNCERTAIN)
                        } else {
                            val ticket = PhysicalRecordingTicket(binding, acquired.lease)
                            // The actual writer rechecks positive history BEFORE ticket/latch checks.
                            // A concurrent winner yields nonarming replay even after withdrawal and
                            // keeps surplus allocation; no native/current latch precheck masks it.
                            if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_COMMIT_ENTERED)
                            val stored = executeTransaction(actualCaller, request, handler, normalized,
                                physicalAction, false, ticket)
                            if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_COMMIT_RETURNED)
                            if (physicalAction.isStart() && stored is KernelReply.Deferred &&
                                stored.reason == DeferredReason.STORAGE_UNCERTAIN)
                                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_COMMIT_STORAGE_UNCERTAIN)
                            if (stored !is KernelReply.Recorded || stored.replayed ||
                                stored.physicalOutcome !is PhysicalRecordingOutcome.Start) {
                                publish(stored, request.operationId)
                            } else if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                                deferred(DeferredReason.STORAGE_UNCERTAIN)
                            } else if (!binding.latch.current()) {
                                deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                            } else {
                                // Real native validation occurs AFTER Room has returned its actual
                                // outer COMMIT. SQL committed + no certificate stays original recovery.
                                if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_RECHECK_ENTERED)
                                val nativeRecheck = physicalRecordingGate.recheck(acquired.lease)
                                if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_RECHECK_RETURNED)
                                when (nativeRecheck) {
                                    PhysicalRecordingNativeCheck.HELD -> deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                                    PhysicalRecordingNativeCheck.STORAGE_UNCERTAIN -> deferred(DeferredReason.STORAGE_UNCERTAIN)
                                    PhysicalRecordingNativeCheck.VERIFIED -> {
                                        currentCoroutineContext().ensureActive()
                                        if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                                            deferred(DeferredReason.STORAGE_UNCERTAIN)
                                        } else if (!binding.latch.current()) {
                                            deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                                        } else {
                                            val start = PhysicalRecordingCommittedStart(binding, stored.physicalOutcome.kind,
                                                JournalSequence(stored.row.sequence), checkNotNull(stored.journalHash),
                                                PayloadDigest(stored.row.resultHash), UtcInstant.parseCanonical(stored.row.committedAt),
                                                acquired.lease.sourceChanges)
                                            // Retain ownership BEFORE passing this object to open/suspending native code.
                                            issuedStart = start
                                            if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_PERSIST_ENTERED)
                                            val nativePersist = physicalRecordingGate.persistStart(acquired.lease, start)
                                            if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_PERSIST_RETURNED)
                                            when (nativePersist) {
                                                PhysicalRecordingNativeCheck.HELD -> deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                                                PhysicalRecordingNativeCheck.STORAGE_UNCERTAIN -> deferred(DeferredReason.STORAGE_UNCERTAIN)
                                                PhysicalRecordingNativeCheck.VERIFIED -> {
                                                    currentCoroutineContext().ensureActive()
                                                    if (!physicalWorkerCurrent(ingress, currentCoroutineContext()))
                                                        deferred(DeferredReason.STORAGE_UNCERTAIN)
                                                    else if (binding.latch.current())
                                                        recorded(stored.row, false, start).also { replyForTransfer = it }
                                                    else deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                // Accepted endpoint work is independent of caller cancellation. A service/native
                // cancellation still keeps original evidence and never makes a fresh action permit.
                throw cancelled
            } catch (failure: Exception) {
                if (physicalAction.isStart()) reportPhysicalRecordingFailure(failure)
                deferred(DeferredReason.STORAGE_UNCERTAIN)
            } finally {
                // A selected response is only a transfer candidate. Capture actual current
                // worker and invocation eligibility BEFORE normal invocation withdrawal.
                // Cleanup may run in NonCancellable, but it must not keep an already
                // ineligible, untransferred certificate alive across open native release.
                startEligibleForTransfer = issuedStart != null &&
                    replyForTransfer?.physicalStart === issuedStart &&
                    physicalWorkerCurrent(ingress, currentCoroutineContext()) &&
                    binding.latch.current()
                if (!startEligibleForTransfer) issuedStart?.denyDelivery()
                binding.latch.deny()
                nativeLease?.let { lease ->
                    try {
                        // This derives only from the proven clean worker context, AFTER Room fully
                        // returned. The Job may be cancelled; exact context identity must remain.
                        // Otherwise retain native ownership for retirement instead of borrowing a
                        // potentially inherited Room context even for cleanup. Never erase files.
                        if (!ingress.sameWorkerContext(currentCoroutineContext())) {
                            cleanupUncertain = true
                        } else {
                            if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_RELEASE_ENTERED)
                            val released = withContext(NonCancellable) { physicalRecordingGate.release(lease) }
                            if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_RELEASE_RETURNED)
                            cleanupUncertain = released != PhysicalRecordingNativeRelease.RELEASED
                            if (physicalAction.isStart() && cleanupUncertain)
                                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_RELEASE_STORAGE_UNCERTAIN)
                        }
                    } catch (failure: Exception) {
                        if (physicalAction.isStart()) reportPhysicalRecordingFailure(failure)
                        cleanupUncertain = true
                    }
                }
                if (cleanupUncertain) {
                    issuedStart?.denyDelivery()
                    physicalService.deny()
                }
            }
            if (cleanupUncertain) return deferred(DeferredReason.STORAGE_UNCERTAIN)
            // Cancellation after native persistence/release still belongs to this kernel, not
            // an endpoint response it never received. Successful normal release is not denial.
            currentCoroutineContext().ensureActive()
            // Preserve all original Deferred reasons (especially storage uncertainty).
            // A previously selected but withdrawn carrier cannot be transferred.
            if (issuedStart != null && result === replyForTransfer && !startEligibleForTransfer)
                return deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
            startTransferred = startEligibleForTransfer && result === replyForTransfer &&
                (result as? MutationReply.Recorded)?.physicalStart === issuedStart
            return result
        } finally {
            // Covers every exception/Throwable/cancellation, cleanup failure, and ordinary
            // Deferred/replay path. Only the exact successful response carrier takes custody.
            if (!startTransferred) issuedStart?.denyDelivery()
        }
    }

    private fun publish(reply: KernelReply, operationId: OperationId): MutationReply = when (reply) {
        is KernelReply.Recorded -> recorded(reply.row, reply.replayed)
        is KernelReply.Deferred -> {
            if (reply.reason == DeferredReason.STORAGE_UNCERTAIN) physicalService.deny()
            MutationReply.Deferred(operationId, reply.reason)
        }
        KernelReply.Conflict -> MutationReply.IdentityConflict(operationId)
        is KernelReply.PhysicalAdmission -> error("Physical preflight is not a public result")
    }

    private suspend fun transactionView(connection: Transactor, principal: LocalEmployeePrincipal,
        physicalTrace: PhysicalInstructionReadTrace? = null): TransactionView =
        TransactionView.forWriter(scope, dao, database, connection, currentCoroutineContext(), principal, physicalTrace).also {
            it.bindSerialRegistrationClock(this, database, clock)
            stockProjection?.let { codec -> it.bindStock(this, database, codec) }
            localDisplayDelivery.value?.let { owner -> it.bindLocalDisplayDelivery(this, database, owner) }
        }

    /** Full v1 pair or v2 fragment stream, never an unchecked result-table lookup. */
    private fun retainedOperation(original: RetainedOriginalV2?): OperationRow? =
        when (original) {
            null -> null
            is RetainedOriginalV2.Legacy -> originalOperation(original.evidence)
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                OperationRow(identity.scope.storageKey(), identity.producer.operationId.value,
                    identity.producer.originalActorId.value, identity.producer.command.name,
                    identity.producer.command.version, identity.producer.semanticDigest.value, "committed",
                    result.copyBytes(), identity.resultHash.value, identity.sequence.value, identity.authorityEpoch.value,
                    identity.recordedAt.toString(), identity.authenticationId.value, identity.policyRevision.value)
            }
        }

    /** No secondary transaction, unbounded business list, partial prefix or physical bypass. */
    private suspend fun executeStreamed(handler: MasterCommandHandler, prepared: PreparedStreamingMutation,
        view: TransactionView, branch: BranchRow, request: MutationRequest, context: CommandContext,
        normalized: StoredBytes, principal: LocalEmployeePrincipal, authorization: AuthorizedAction,
        approval: TransactionApprovalPermit?, recovery: RecoveryAdmissionState, now: UtcInstant): KernelReply {
        val history = runtimeHistoryOwner?.activeFrameForStore(this)
            ?: return KernelReply.Deferred(DeferredReason.WRITER_NOT_QUALIFIED)
        val streamingHandler = handler as? MasterStreamingCommandHandler ?: stockSqlUnavailableV2()
        val guard = StreamedPlanGuard(this, streamingHandler, prepared, context, normalized, authorization, now,
            recovery, physicalKinds, physicalClaims, approval?.additionalResources.orEmpty())
        guard.requireNonphysical()
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_SPOOL_CREATE_ENTER)
        val spool = TransactionPlanSpool.create(view.stockRelationalAccess(), context, recovery.holds.isNotEmpty())
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_SPOOL_CREATED)
        val proposed = prepared.propose(authorization, now, spool.sink)
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_PROPOSAL_RETURNED)
        val decision = if (proposed is StreamedMutationDecision.Apply && proposed.mustCommitBefore?.let {
                now >= it || clock.now() >= it } == true)
            StreamedMutationDecision.Reject("precondition.expired", StoredBytes("precondition.expired".encodeToByteArray()))
        else proposed
        return when (decision) {
            is StreamedMutationDecision.Reject -> {
                // Discard even a partially authored proposal before any terminal recording.
                // In particular it must not consume manager authority.
                if (request.command == StockStreamingCommandsV2.RETURN) view.finishPreparationCheckpoints()
                spool.discardByOwner()
                nativeStreamingRejectionAdmission(context.key, prepared, decision)?.let {
                    // A discarded proposal must not append a refusal that the genuine native
                    // history cannot qualify on reopen. Its original remains nonrecording.
                    return KernelReply.Deferred(it)
                }
                invalidatePhysicalBeforeWrite(context.operationId, emptySet(), emptySet(), guard.resources)
                view.finishCommitPhaseProof()
                history.captureCommand(request, principal, context.semanticDigest, guard.resources, false, prepared.requirement, authorization, null,
                    foodCheckScalarRefusal = request.command == StockStreamingCommandsV2.FOOD)
                val committed = persist(branch, request, normalized, context.semanticDigest, principal,
                    authorization, context, prepared.requirement, ProposedOutcome.Reject(decision.code, decision.result), now)
                fault.at(StoreFaultPoint.BEFORE_COMMIT)
                KernelReply.Recorded(committed.first, false, journalHash = committed.second)
            }
            is StreamedMutationDecision.Apply -> {
                spool.seal(decision, guard)
                if (request.command == StockStreamingCommandsV2.RETURN) view.finishPreparationCheckpoints()
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_SEAL_RETURNED)
                // Complete actual footprint, including resources discovered during streaming.
                // The native-format limit is explicit; overflow rolls back, never truncates.
                val resources = linkedSetOf<RecoveryResourceKey>()
                spool.frames(StreamedSectionV2.RESOURCES) {
                    stockSqlRequireV2(resources.size < com.ukkera.pos.security.SelfOwnedNativeHistoryWireV2.MAX_RESOURCES)
                    stockSqlRequireV2(resources.add((it as RetainedCommandFrameV2.Resource).value))
                }
                val sources = spool.summary(StreamedSectionV2.SOURCES)
                val effects = spool.summary(StreamedSectionV2.EFFECTS)
                spool.invalidateBeforeWrite()
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_INVALIDATION_RETURNED)
                // Streamed reads/seal use the plan checkpoint; end any rooted commit-phase
                // parent proof before approval consumption and the first business write.
                view.finishCommitPhaseProof()
                if (approval != null && !approvalSource.consume(approval, view)) currentLocalAuthorizationDenied()
                history.captureCommand(request, principal, context.semanticDigest, resources, true, prepared.requirement, authorization, decision.mustCommitBefore)
                history.recordDependency(listOf("stock.stream/v2", sources.count.toString(), sources.bytes.toString(),
                    sources.commitment.value, effects.count.toString(), effects.bytes.toString(), effects.commitment.value))
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_HISTORY_CAPTURED)
                val committed = persistStreamed(branch, request, context, principal, authorization, prepared.requirement, decision, spool, now)
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_PERSIST_RETURNED)
                fault.at(StoreFaultPoint.BEFORE_COMMIT)
                KernelReply.Recorded(committed.first, false, decision.mustCommitBefore, journalHash = committed.second)
            }
        }
    }

    private suspend fun persistStreamed(branch: BranchRow, request: MutationRequest, context: CommandContext,
        principal: LocalEmployeePrincipal, authorization: AuthorizedAction, requirement: AuthorizationRequirement,
        outcome: StreamedMutationDecision.Apply,
        spool: TransactionPlanSpool, at: UtcInstant): Pair<OperationRow, PayloadDigest> {
        val policyRevision = authorization.policyRevision
        val business = context.businessAttribution(authorization, requirement)
        val next = JournalSequence(branch.sequence).next()
        val resultHash = sha256(outcome.result.bytes())
        val row = OperationRow(scope.storageKey(), request.operationId.value, principal.actorId.value,
            request.command.name, request.command.version, context.semanticDigest.value, "committed",
            outcome.result.copyBytes(), resultHash.value, next.value, authority.epoch.value, at.toString(),
            business.authenticationId.value, policyRevision.value)
        dao.insertOperation(row)
        fault.at(StoreFaultPoint.AFTER_RESULT)
        spool.writeBusinessRows()
        fault.at(StoreFaultPoint.AFTER_EFFECTS)
        val identity = RetainedCommandIdentityV2(scope, StreamedProducerIdentityV2(context.operationId, context.key,
            context.originalActorId, context.semanticDigest), authority.assignmentId, authority.epoch, next, at,
            business.authenticationId, policyRevision, resultHash, PayloadDigest(branch.journalHash))
        val root = spool.writeJournalFragments(identity)
        val rootHash = sha256(root.bytes())
        dao.insertJournal(JournalRow(scope.storageKey(), next.value, request.operationId.value, authority.assignmentId.value,
            authority.epoch.value, branch.journalHash, rootHash.value, root.copyBytes()))
        fault.at(StoreFaultPoint.AFTER_JOURNAL)
        dao.insertAudit(AuditRow(DomainId.random().value, scope.storageKey(), request.operationId.value, "command.committed",
            principal.actorId.value, principal.actorId.value, policyRevision.value, row.committedAt, context.semanticDigest.value))
        fault.at(StoreFaultPoint.AFTER_AUDIT)
        val upload = frame(listOf("ukkera.journal-upload/v1", scope.branchId.value, authority.epoch.value.toString(),
            next.value.toString(), rootHash.value).map(String::encodeToByteArray))
        dao.insertOutbox(listOf(OutboxRow(scope.storageKey(), request.operationId.value, 0, SYNC_JOB, upload, sha256(upload).value)))
        spool.frames(StreamedSectionV2.JOBS) { frame ->
            val job = frame as RetainedCommandFrameV2.Job
            check(job.ordinal in 1L..32L)
            dao.insertOutbox(listOf(OutboxRow(scope.storageKey(), request.operationId.value, job.ordinal.toInt(),
                job.value.kind, job.value.body.copyBytes(), sha256(job.value.body.bytes()).value)))
        }
        fault.at(StoreFaultPoint.AFTER_OUTBOX)
        check(dao.advance(scope.storageKey(), branch.revision, Revision(branch.revision).next().value, next.value, rootHash.value) == 1)
        return row to rootHash
    }

    private sealed interface CommandExecutionCaller {
        class Existing(val principal: LocalEmployeePrincipal, val digest: PayloadDigest,
            val identity: OperationIdentity) : CommandExecutionCaller
        class AtWriter(val credentials: LocalGatewayCredentials,
            val verifier: RoomLocalAccessPrincipalVerifier,
            val interactiveStart: PhysicalInteractiveRequestLifetime? = null,
            val stagedIdentity: OperationIdentity? = null) : CommandExecutionCaller
    }

    private suspend fun executeTransaction(
        caller: CommandExecutionCaller, request: MutationRequest, handler: MasterCommandHandler,
        normalized: StoredBytes,
        physicalAction: PhysicalRecordingAction?, preflight: Boolean, ticket: PhysicalRecordingTicket?,
        rpcAudience: RoomLocalDisplayRpcAudience? = null,
    ): KernelReply {
        // Captured only inside the transaction; converted to a public result AFTER
        // useWriterConnection returns, including outer COMMIT/invalidation failures.
        val callerContext = currentCoroutineContext()
        var verification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
        return try {
            val stored = database.runtimeApprovedWriterConnection(request.actionApprovalId?.let { request.operationId }) { connection ->
                requireDurableWriter(connection)
                connection.withTransaction<KernelReply>(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val selected = when (caller) {
                        is CommandExecutionCaller.Existing -> caller
                        is CommandExecutionCaller.AtWriter -> {
                            val start = caller.interactiveStart
                            check(ticket == null && rpcAudience == null && request.actionApprovalId == null &&
                                (start == null || caller.stagedIdentity == null))
                            check(if (start == null) !preflight && physicalAction == null &&
                                (caller.stagedIdentity == null && !retailCashierPreview ||
                                    request.command in ROOTED_COMMIT_PHASE_COMMANDS)
                            else preflight && physicalAction?.isStart() == true &&
                                request.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command)
                            if (!permitsBorrowedLocalLookup(caller.verifier))
                                rollback(KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED))
                            if (start != null) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_AUTHENTICATION_ENTERED)
                            val authenticated = caller.verifier.authenticateAtReadWriter(database, connection,
                                caller.credentials, callerContext, captureInitialCommandCut = true)
                            if (start != null) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_AUTHENTICATION_RETURNED)
                            val verified = authenticated ?: rollback(KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED))
                            verification = verified
                            val principal = verified.principal
                            if (start != null && (principal.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
                                principal.scope != scope))
                                rollback(KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED))
                            if (principal.scope != scope) rollback(KernelReply.Deferred(DeferredReason.WRONG_SCOPE))
                            if (start != null && !checkNotNull(physicalInstructionRegistry).beginStart(start, principal, request))
                                rollback(KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD))
                            val digest = semanticDigest(scope, principal.actorId, request.command, normalized)
                            val identity = OperationIdentity(scope.branchId, request.operationId, principal.actorId, 1, digest.value)
                            if (caller.stagedIdentity != null && caller.stagedIdentity != identity)
                                rollback(KernelReply.Conflict)
                            CommandExecutionCaller.Existing(principal, digest, identity)
                        }
                    }
                    val principal = selected.principal
                    val digest = selected.digest
                    val identity = selected.identity
                    val view = transactionView(connection, principal)
                    try {
                        rpcAudience?.let { view.bindLocalDisplayRpcAudience(it) }
                        val reply = run transactionBody@ {
                            val stagedSubmission = caller is CommandExecutionCaller.AtWriter && caller.stagedIdentity != null
                            val canReuseStagedPolicy = stagedSubmission && authorizationSource is RoomCurrentLocalAuthorizationSource
                            var initialRead = verification
                            var stagedPolicy: AuthorizationSnapshot? = null
                            val provider = CurrentAuthorizationProvider { actor ->
                                val borrowed = initialRead
                                initialRead = null
                                val source = authorizationSource
                                val snapshot = if (borrowed != null && source is RoomCurrentLocalAuthorizationSource)
                                    view.currentLocalAuthorization(source, actor, borrowed)
                                else source.current(actor, view)
                                snapshot.also {
                                    if (canReuseStagedPolicy && actor === principal) stagedPolicy = it
                                }
                            }
                            val actionPolicy = AuthorizationPolicy(provider)
                            if (actionPolicy.currentIdentityDenial(principal) != null) {
                                return@transactionBody KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                            }
                            val branch = dao.branch(scope.storageKey()) ?: return@transactionBody KernelReply.Deferred(DeferredReason.WRITER_NOT_QUALIFIED)
                            val streamingPlanCommand = !preflight && physicalAction == null && handler is MasterStreamingCommandHandler &&
                                (request.command == StockStreamingCommandsV2.STOCK ||
                                    request.command == StockStreamingCommandsV2.COLLECTION ||
                                    (database.runtimeHistoryOwner?.rootedBusinessReads == true &&
                                        request.command in StockStreamingCommandsV2.all &&
                                        request.command != StockStreamingCommandsV2.RETURN))
                            if (streamingPlanCommand) {
                                view.bindStockPlanCheckpoint()
                            }
                            // Prove the current inputs of guarded replay and command preparation
                            // on this writer before either path can publish a result.
                            view.bindBusinessPointCheckpoint()
                            // Positive recovery is backed by the bounded original operation /
                            // journal pair, not an unchecked operation row or just resultHash.
                            // An orphan is uncertainty, never both-absent or a rejection.
                            val settledOriginal = view.settledOriginalForKernel(request.operationId)
                            val existing = retainedOperation(settledOriginal)
                            if (existing != null) {
                                suspend fun recoverRetainedResult(existing: OperationRow): KernelReply {
                                    // Result recovery has different rights/purpose rules from a
                                    // NEW typed action. Do not use it as generic authentication.
                                    if (recoveryPolicy(provider).authorize(principal, scope, DomainId(existing.actorId), request.operationId) !is ResultRecoveryDecision.Allowed) {
                                        return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                    }
                                    val existingKey = CommandKey(existing.command, existing.commandVersion)
                                    val existingHandler = handlers[existingKey]
                                    if (existingHandler is MasterRetainedResultDisclosureProvider) {
                                        val retainedNormalized = when (val retained = settledOriginal) {
                                            is RetainedOriginalV2.Legacy -> retained.evidence.normalized
                                            is RetainedOriginalV2.Streamed -> retained.evidence.normalized
                                            null -> return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                        }
                                        val retainedContext = CommandContext(
                                            scope,
                                            DomainId(existing.actorId),
                                            request.operationId,
                                            existingKey,
                                            PayloadDigest(existing.digest),
                                        )
                                        val disclosureRequirements = existingHandler.retainedResultDisclosureRequirements(
                                            retainedNormalized,
                                            StoredBytes(existing.result),
                                            retainedContext,
                                        )
                                        if (disclosureRequirements.any { actionPolicy.authorize(principal, it) !is AuthorizationDecision.Allowed }) {
                                            return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                        }
                                    }
                                    if (rpcAudience != null) {
                                        val original = settledOriginal
                                            ?: return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                        val requirements = kitchenRpcRetainedResultRequirements(original, request.operationId,
                                            principal.actorId, digest, normalized)
                                            ?: return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                        if (recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope, principal.actorId,
                                                request.operationId) !is ResultRecoveryDecision.Allowed ||
                                            requirements.any { actionPolicy.authorize(principal, it) !is AuthorizationDecision.Allowed })
                                            return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                    }
                                    if (!matches(existing, identity)) return KernelReply.Conflict
                                    if (handler is MasterRetainedResultGuard &&
                                        !handler.permitsRetainedResult(view, StoredBytes(existing.result)))
                                        return KernelReply.Deferred(DeferredReason.CURRENT_SOURCE_UNAVAILABLE)
                                    return KernelReply.Recorded(existing, true)
                                }
                                return@transactionBody recoverRetainedResult(existing)
                            }
                            // A staged client submission brings its original lookup into this writer.
                            // Keep its current original-actor recovery policy even for authenticated absence.
                            if (stagedSubmission) {
                                // The native provider just read the exact policy in this unmutated
                                // transaction. Action authorization and the finalizer still reread it.
                                val currentPolicy = stagedPolicy
                                val recoveryProvider = if (currentPolicy == null) provider else
                                    CurrentAuthorizationProvider { actor -> currentPolicy.takeIf { actor === principal } }
                                if (recoveryPolicy(recoveryProvider).authorize(principal, scope, principal.actorId,
                                        request.operationId) !is ResultRecoveryDecision.Allowed)
                                    return@transactionBody KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                            }
                            val recovery = recoveryState(branch)
                            val observed = observe(branch, recovery)
                            if (!branch.writable || observed.authority != authority || runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED) {
                                return@transactionBody KernelReply.Deferred(DeferredReason.WRITER_NOT_QUALIFIED)
                            }
                            if (runtimeVerifier.absentOperation(observed, identity) != RuntimeVerification.VERIFIED) {
                                return@transactionBody KernelReply.Deferred(DeferredReason.HISTORY_INCOMPLETE)
                            }
                            val reserved = view.reservedOperation(request.operationId)
                            val differentReservationActor = reserved != null && reserved.actorId != principal.actorId
                            if (reserved != null && !reserved.matchesRecorderRoute(principal.actorId, request.command,
                                    handler.reservedOperationBinding(normalized), physicalAction)) {
                                // Do not persist a denial under an ID already promised to a money
                                // observation. In particular, another command cannot burn the slot.
                                return@transactionBody KernelReply.Conflict
                            }
                            val commandContext = CommandContext(scope, principal.actorId, request.operationId, request.command,
                                digest, ticket?.transaction, physicalAction?.let { PhysicalRecordingParticipants(authority, principal.deviceId, principal.actorId) },
                                actionApprovalRequested = request.actionApprovalId != null)
                            view.bindStockCommand(commandContext)
                            if (!preflight && request.actionApprovalId == null && physicalAction == null && rpcAudience == null &&
                                recovery.holds.isEmpty() && request.command == StockStreamingCommandsV2.STOCK &&
                                stockProjection?.recordedStartDirectReceivingWriter(normalized, request.operationId) == true) {
                                view.bindDirectReceivingStockPlan(request.operationId)
                            }
                            if (!preflight && request.actionApprovalId == null && physicalAction == null && rpcAudience == null &&
                                recovery.holds.isEmpty() && request.command == StockStreamingCommandsV2.COLLECTION) {
                                view.bindDirectCollectionStockPlan(request.operationId)
                            }
                            var stockPreparationBound = false
                            if (request.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command) {
                                if (request.actionApprovalId == null) {
                                    view.bindStockPreparationCheckpoint()
                                    stockPreparationBound = true
                                }
                                if (physicalAction == null && !preflight)
                                    view.bindCheckoutRead(CheckoutReadScope.PAYMENT_COLLECTION)
                                else if (physicalAction?.isStart() == true && physicalAction.startKind() == PhysicalRecordingStartKind.PAYMENT)
                                    view.bindCheckoutRead(CheckoutReadScope.STOCK_RESERVATION)
                            } else if (request.command == NativeOriginalDomain.RETAIL_REFUND_V3.command &&
                                request.actionApprovalId == null && rpcAudience == null &&
                                (physicalAction == PhysicalRecordingAction.START_REFUND || physicalAction == null && !preflight)) {
                                view.bindStockPreparationCheckpoint()
                                stockPreparationBound = true
                            } else if (request.actionApprovalId == null && physicalAction == null &&
                                (request.command == RuntimeRetailCustomerReceiptMembershipProfile.COMMAND ||
                                    request.command == RETURN_CASE_WRITER || request.command == StockStreamingCommandsV2.RETURN)) {
                                val retailReturn = request.command == StockStreamingCommandsV2.RETURN && recovery.holds.isEmpty()
                                view.bindStockPreparationCheckpoint(retailReturn = retailReturn, retailReturnIssueCut = retailReturn &&
                                    retailReturnIssueHistory == RetailReturnIssueHistoryProfile.SETTLED_WRITER_CUT_HELD)
                                stockPreparationBound = true
                                if (request.command == RETURN_CASE_WRITER && recovery.holds.isEmpty() &&
                                    retailReturnEntitlementWitness == RetailReturnEntitlementWitnessProfile.COMMIT_WITNESS_HELD)
                                    view.bindReturnEntitlementWitness()
                                if (request.command == RETURN_CASE_WRITER && recovery.holds.isEmpty() &&
                                    retailReturnEntitlementReplay == RetailReturnEntitlementReplayProfile.WITNESS_REPLAY_HELD)
                                    view.bindReturnEntitlementWitnessReplay()
                            }
                            if (!streamingPlanCommand && !stockPreparationBound &&
                                database.runtimeHistoryOwner?.rootedBusinessReads == true) {
                                view.bindStockPreparationCheckpoint()
                            }
                            // Held diagnostics only: which gate this CASE writer's witness/replay binding took.
                            if (request.command == RETURN_CASE_WRITER && retainedOriginalReadProfileEnabled())
                                reportRetainedOriginalReadProfile("POS_RETURN_ENTITLEMENT_BIND profile=${retailReturnEntitlementWitness.name} " +
                                    "replayProfile=${retailReturnEntitlementReplay.name} holds=${recovery.holds.size} " +
                                    "approval=${request.actionApprovalId != null} physical=${physicalAction != null} preflight=$preflight " +
                                    "witness=${view.returnEntitlementWitnessHeld()} replay=${view.returnEntitlementWitnessReplayHeld()}")
                            if (physicalAction?.isStart() == true)
                                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_PREPARATION_ENTERED)
                            val prepared = view.withLiteralRevalidationBatch {
                                handler.prepare(normalized, view, commandContext)
                            }
                            if (physicalAction?.isStart() == true)
                                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_PREPARATION_RETURNED)
                            require(prepared.requirement.scope == scope) { "Handler returned a cross-scope requirement" }
                            val bound = prepared.requirement.binding
                            require(bound != null && bound.operationId == request.operationId && bound.payloadDigest == digest) {
                                "Handler authorization is not bound to normalized operation identity"
                            }
                            for (extra in prepared.additionalRequirements) {
                                require(extra.scope == scope) { "Handler returned a cross-scope additional requirement" }
                                val extraBound = extra.binding
                                require(extraBound != null && extraBound.operationId == request.operationId && extraBound.payloadDigest == digest) {
                                    "Handler additional authorization is not bound to normalized operation identity"
                                }
                            }
                            if (differentReservationActor &&
                                !checkNotNull(reserved).matchesSupervisedResolutionRequirement(prepared.requirement)) {
                                // This is ONLY the original fixed-ID, journal-first resolution
                                // path. The installed domain handler must have read and verified
                                // its exact immutable original UNKNOWN and custody slot. Its
                                // requirement must retain that original owner, not substitute the
                                // current supervisor or downgrade to a generic cash/read action.
                                // Current scoped RESOLVE/ANY_OWNER/amount authorization still runs
                                // below in BOTH preflight and the actual execution transaction.
                                return@transactionBody KernelReply.Conflict
                            }
                            if (request.actionApprovalId != null && (!prepared.allowsActionApproval || prepared.additionalRequirements.isNotEmpty())) {
                                return@transactionBody KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                            }
                            val approval = request.actionApprovalId?.let { approvalId ->
                                when (val decision = approvalSource.prepare(principal, approvalId, prepared.requirement, view)) {
                                    is TransactionApprovalDecision.Ready -> decision.permit
                                    TransactionApprovalDecision.Denied -> return@transactionBody KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                }
                            }
                            val authorization = approval?.authorization ?: when (val decision = actionPolicy.authorize(principal, prepared.requirement)) {
                                is AuthorizationDecision.Denied -> return@transactionBody KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                is AuthorizationDecision.Allowed -> decision.authorization
                            }
                            check(authorization.isBoundTo(prepared.requirement, principal.actorId))
                            for (extra in prepared.additionalRequirements) {
                                val extraAuth = when (val decision = actionPolicy.authorize(principal, extra)) {
                                    is AuthorizationDecision.Denied -> return@transactionBody KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                    is AuthorizationDecision.Allowed -> decision.authorization
                                }
                                check(extraAuth.isBoundTo(extra, principal.actorId))
                            }
                            if (approval != null) {
                                if (!approval.bindBusinessAttribution(commandContext, prepared.requirement,
                                        actionApprovalBusinessAttribution(request.command, prepared)))
                                    return@transactionBody KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                            } else commandContext.bindCurrentBusinessAttribution(authorization, prepared.requirement, principal)
                            // A different employee/policy key is not the current actor's
                            // readmission. Adapters must additionally include every actual
                            // approver, policy, source and companion domain dependency.
                            val affectedResources = prepared.affectedResources.toSet() + approval?.additionalResources.orEmpty()
                            val holdBarrierKinds = prepared.recoveryHoldBarrierKinds.toSet()
                            if (RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, principal.actorId) !in affectedResources ||
                                RecoveryAdmissionPolicy.evaluate(recovery, scope.branchId, affectedResources, holdBarrierKinds) != ResourceAdmissionDecision.ADMITTED) {
                                return@transactionBody KernelReply.Deferred(DeferredReason.RESOURCE_RECONCILIATION_REQUIRED)
                            }
                            when (prepared.admissionRestriction) {
                                null -> Unit
                                PreparedMutationAdmissionRestriction.SOURCE_UNAVAILABLE ->
                                    return@transactionBody KernelReply.Deferred(DeferredReason.CURRENT_SOURCE_UNAVAILABLE)
                            }
                            view.armLocalDisplaySupport()
                            val now = clock.now()
                            requireEvidenceV1Time(now)
                            if (physicalAction != null) {
                                val admission = prepared.physicalRecordingAdmission(authorization, now)
                                if (admission == null || admission.action != physicalAction) {
                                    return@transactionBody KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                                }
                                if (preflight) return@transactionBody KernelReply.PhysicalAdmission(admission, selected)
                                if (ticket == null || !ticket.current(this@AtomicMasterStore, handler, principal, request, normalized, digest) ||
                                    ticket.binding.admission != admission) {
                                    return@transactionBody KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                                }
                            } else check(!preflight && ticket == null)
                            // Keep proposal persistence in its own compiled body while the writer loan is held.
                            suspend fun persistPreparedMutation(): KernelReply {
                                // Only the bounded ordinary retail commands, never under approval, retain
                                // the rooted parent proof into their commit phase. Every other domain
                                // keeps refusing unproved rooted reads there; exhaustive owners unchanged.
                                val rootedCommitPhase = !retailCashierPreview ||
                                    (approval == null && request.actionApprovalId == null &&
                                        request.command in ROOTED_COMMIT_PHASE_COMMANDS)
                                if (prepared is PreparedStreamingMutation) {
                                    // Return preparation still reads its selected paid input while authoring the TEMP plan.
                                    if (request.command != StockStreamingCommandsV2.RETURN)
                                        view.finishPreparationCheckpoints(rootedCommitPhase)
                                    check(physicalAction == null && reserved == null)
                                    return executeStreamed(handler, prepared, view, branch, request,
                                        commandContext, normalized, principal, authorization, approval, recovery, now)
                                }
                                val proposal = prepared.evaluate(authorization, now)
                                val effective = when (proposal) {
                                    is ProposedOutcome.Reject -> proposal
                                    is ProposedOutcome.Apply -> validateProposal(handler, proposal, now, view) ?: proposal
                                }
                                view.finishPreparationCheckpoints(rootedCommitPhase)
                                val physicalOutcome = if (physicalAction != null) {
                                    val interpreted = handler.physicalRecordingOutcome(normalized, effective, commandContext)
                                    if (ticket == null || !ticket.validate(effective, interpreted, handler, physicalKinds, physicalClaims)) {
                                        return KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                                    }
                                    interpreted
                                } else {
                                    if (effective is ProposedOutcome.Apply && (effective.changes.any { it.key.kind in physicalKinds } ||
                                        effective.claims.any { it.key.namespace in physicalClaims })) {
                                        return KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
                                    }
                                    null
                                }
                                if (reserved != null && effective is ProposedOutcome.Reject) {
                                    // A corrected same-ID observation remains possible. This response
                                    // is neither a durable outcome nor permission to repeat collection.
                                    return KernelReply.Deferred(DeferredReason.RESERVED_OPERATION_NOT_RECORDED)
                                }
                                // Actual keys (including inserts/absence and retained-operation
                                // presence) and prepared+approval resources, NOT a global write tick.
                                // This precedes even borrowed protected approval consumption.
                                invalidatePhysicalBeforeWrite(request.operationId,
                                    (effective as? ProposedOutcome.Apply)?.changes.orEmpty().map { it.key }.toSet(),
                                    (effective as? ProposedOutcome.Apply)?.claims.orEmpty().map { it.key }.toSet(), affectedResources)
                                if (effective is ProposedOutcome.Apply) {
                                    for (change in effective.changes.filter { it.key.kind == ReservedOperations.KIND }) {
                                        check(change.expectedRevision == null) { "Future operation reservations are immutable" }
                                        val future = decodeReservation(change.key, change.schema, change.payload)
                                        check(future.actorId == principal.actorId && future.operationId != request.operationId &&
                                            future.command in handlers) { "Invalid future operation owner/command" }
                                        if (view.originalForKernel(future.operationId) != null ||
                                            runtimeVerifier.reservableOperation(observed, future.operationId, future.actorId) != RuntimeVerification.VERIFIED) {
                                            return KernelReply.Deferred(DeferredReason.HISTORY_INCOMPLETE)
                                        }
                                    }
                                    // A rooted owner's last parent-root proof precedes every write,
                                    // including borrowed protected approval consumption.
                                    view.finishCommitPhaseProof()
                                    // No replay/reject/CAS/deferred path consumes authority. Consumption,
                                    // business effects, result, audit and outbox share this SAME writer.
                                    // A failed consumption escapes/rolls back, never leaves a partial use.
                                    if (approval != null && !approvalSource.consume(approval, view)) {
                                        currentLocalAuthorizationDenied()
                                    }
                                }
                                view.finishCommitPhaseProof()
                                runtimeHistoryOwner?.frameFor(connection)?.captureCommand(request,principal,digest,affectedResources,
                                    effective is ProposedOutcome.Apply,prepared.requirement,authorization,(effective as? ProposedOutcome.Apply)?.mustCommitBefore)
                                val committed = persist(branch, request, normalized, digest, principal, authorization, commandContext,
                                    prepared.requirement, effective, now)
                                fault.at(StoreFaultPoint.BEFORE_COMMIT)
                                return KernelReply.Recorded(committed.first, false, (effective as? ProposedOutcome.Apply)?.mustCommitBefore,
                                    physicalOutcome, committed.second)
                            }
                            persistPreparedMutation()
                        }
                        // EVERY normal body return, including replay/conflict/denial, goes
                        // through the typed finalizer. Nothing is validated while unwinding.
                        view.prepareNormalReturn()
                        val deadline = (reply as? KernelReply.Recorded)?.mustCommitBefore
                        val finalWall = if (deadline != null) clock.now() else null
                        view.finishNow()
                        // Preserve the original finalizer order. After the last synchronous
                        // monotonic sample, only captured/pure checks and frame data follow.
                        // The wall witness is not fsync/response completion before expiry.
                        if (reply is KernelReply.Recorded && !reply.replayed && reply.physicalOutcome != null) {
                            checkNotNull(ticket).finishNow()
                        }
                        if (deadline != null && (finalWall == null || finalWall >= deadline)) {
                            // Ordinary expiry is a typed rollback, not a fabricated durable
                            // rejection or a poisoned-pool signal. Room must return normally
                            // from rollback AND the outer loan before this Deferred can escape.
                            // An actual rollback/cleanup failure still reaches STORAGE_UNCERTAIN.
                            rollback(KernelReply.Deferred(DeferredReason.PRECONDITION_EXPIRED))
                        }
                        if (reply is KernelReply.Recorded && !reply.replayed && deadline != null) {
                            runtimeHistoryOwner?.let { owner -> checkNotNull(owner.frameFor(connection)).captureFinalDeadlineNow(
                                request.operationId, digest, deadline, checkNotNull(finalWall)) }
                        }
                        reply
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        // Known source withdrawal rolls back tentative issue/task/outbox and
                        // approval work. A failed rollback/outer return remains uncertainty.
                        rollback(KernelReply.Deferred(DeferredReason.CURRENT_SOURCE_UNAVAILABLE))
                    } catch (_: PhysicalRecordingFinalDenied) {
                        // Typed known rollback only. Actual rollback/loan failure still maps to
                        // STORAGE_UNCERTAIN, and native preparation/evidence is retained outside.
                        rollback(KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD))
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        // Includes a final authorization withdrawal after tentative business
                        // writes/approval consumption. Only Room's NORMAL rollback(result)
                        // and outer-loan return may publish this ordinary denial. Any failed
                        // rollback/close/COMMIT remains STORAGE_UNCERTAIN below, regardless of
                        // its primary exception type or suppressed cleanup exceptions.
                        rollback(KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED))
                    } finally {
                        view.close()
                    }
                }
            }
            // Typed rollback returns normally from Room. It did not commit a new result,
            // so it must not cross the post-commit fault/crash cut (nor may a replay do so).
            if (!preflight && stored is KernelReply.Recorded && !stored.replayed) {
                fault.at(StoreFaultPoint.AFTER_COMMIT)
            }
            currentCoroutineContext().ensureActive()
            if (verification?.currentAfterRelease() == false) KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
            else stored
        } catch (cancelled: CancellationException) {
            // Caller must retain the ID: cancellation may race a successful COMMIT.
            throw cancelled
        } catch (failure: Exception) {
            if (physicalAction?.isStart() == true) reportPhysicalRecordingFailure(failure)
            KernelReply.Deferred(DeferredReason.STORAGE_UNCERTAIN)
        }
    }

    /**
     * Fresh authenticated application lookup. Never use an RPC retained reply as an
     * employee authorization cache. A supervisor read records an audit in this same
     * transaction and does not change the stored original actor or effect attribution.
     */
    public suspend fun lookup(principal: AuthenticatedPrincipal?, identity: OperationIdentity): LookupReply =
        lookupInternal(principal, identity, null)

    internal suspend fun lookupRpcBusiness(principal: AuthenticatedPrincipal?, identity: OperationIdentity,
        audience: RoomLocalDisplayRpcAudience): LookupReply {
        val access = audience.access as? LocalMasterRpcBusinessAccess.Lookup
            ?: return LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED)
        if (access.profile != LocalMasterRpcWorkflowProfile.KITCHEN || access.identity != identity)
            return LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED)
        val result = lookupInternal(principal, identity, audience)
        return if (result is LookupReply.Found && !rpcDisplayCurrent(audience))
            LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED) else result
    }

    internal fun permitsBorrowedLocalLookup(verifier: RoomLocalAccessPrincipalVerifier): Boolean =
        database.runtimeHistoryOwner?.operational == true && verifier.belongsTo(database, authorizationSource)

    /** Direct original endpoint Lookup on one real writer loan. Held and audience-scoped
     * routes retain their existing path. The installed native bearer verifier and all
     * retained-original checks still run, with peer/time observed again after actual cleanup. */
    internal suspend fun lookupAtWriter(credentials: LocalGatewayCredentials, identity: OperationIdentity,
        verifier: RoomLocalAccessPrincipalVerifier): LookupReply {
        if (!permitsBorrowedLocalLookup(verifier))
            return LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED)
        return lookupInternal(null, identity, null, LookupAuthentication(credentials, verifier))
    }

    private class LookupAuthentication(val credentials: LocalGatewayCredentials, val verifier: RoomLocalAccessPrincipalVerifier)

    private suspend fun lookupInternal(requestPrincipal: AuthenticatedPrincipal?, identity: OperationIdentity,
        rpcAudience: RoomLocalDisplayRpcAudience?, authentication: LookupAuthentication? = null): LookupReply {
        fun deferred(reason: DeferredReason): LookupReply {
            if (reason == DeferredReason.STORAGE_UNCERTAIN) physicalService.deny()
            return LookupReply.Deferred(identity.operationId, reason)
        }
        if (retailCashierPreview && rpcAudience != null) return deferred(DeferredReason.HISTORY_INCOMPLETE)
        if (authentication == null) {
            if (requestPrincipal !is LocalEmployeePrincipal) return deferred(DeferredReason.AUTHORIZATION_DENIED)
            if (requestPrincipal.scope != scope || identity.branchId != scope.branchId) return deferred(DeferredReason.WRONG_SCOPE)
        }
        val caller = currentCoroutineContext()
        var verification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
        return try {
            val result = database.runtimeReadOnlyWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = authentication.verifier.authenticateAtReadWriter(database, connection,
                            authentication.credentials, caller,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null)
                            ?: rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                        verification = verified
                        verified.principal
                    }
                    if (principal.scope != scope || identity.branchId != scope.branchId)
                        rollback(deferred(DeferredReason.WRONG_SCOPE))
                    val view = transactionView(connection, principal)
                    try {
                        rpcAudience?.let { view.bindLocalDisplayRpcAudience(it) }
                        val reply = run transactionBody@ {
                            var initialRead = verification
                            val provider = CurrentAuthorizationProvider { actor ->
                                val borrowed = initialRead
                                initialRead = null
                                val source = authorizationSource
                                if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                    database.runtimeHistoryOwner != null) {
                                    view.currentLocalAuthorization(source, actor, borrowed)
                                } else {
                                    source.current(actor, view)
                                }
                            }
                            if (AuthorizationPolicy(provider).currentIdentityDenial(principal) != null) {
                                return@transactionBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            }
                            if (rpcAudience != null) {
                                if (identity.originalActorId != principal.actorId || identity.semanticDigestVersion != 1 ||
                                    recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope, principal.actorId,
                                        identity.operationId) !is ResultRecoveryDecision.Allowed)
                                    return@transactionBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                val original = view.settledOriginalForKernel(identity.operationId)
                                if (original != null) {
                                    val requirements = kitchenRpcRetainedResultRequirements(original, identity.operationId,
                                        identity.originalActorId, PayloadDigest(identity.semanticSha256))
                                        ?: return@transactionBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                    if (requirements.any { AuthorizationPolicy(provider).authorize(principal, it) !is AuthorizationDecision.Allowed })
                                        return@transactionBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                }
                            }
                            val original = view.settledOriginalForKernel(identity.operationId)
                            val row = retainedOperation(original)
                            val storedActor = row?.let { DomainId(it.actorId) } ?: identity.originalActorId
                            if (recoveryPolicy(provider).authorize(principal, scope, storedActor, identity.operationId) !is ResultRecoveryDecision.Allowed) {
                                return@transactionBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            }
                            if (row != null) {
                                val key = CommandKey(row.command, row.commandVersion)
                                val normalized = when (val retained = checkNotNull(original)) {
                                    is RetainedOriginalV2.Legacy -> retained.evidence.normalized
                                    is RetainedOriginalV2.Streamed -> retained.evidence.normalized
                                }
                                val handler = handlers[key]
                                if (retailCashierPreview) {
                                    if (handler == null || !admitsRetailCashierPreviewCommand(handler, key, normalized, null, null))
                                        return@transactionBody deferred(DeferredReason.HISTORY_INCOMPLETE)
                                }
                                if (handler is MasterRetainedResultDisclosureProvider) {
                                    val retainedContext = CommandContext(
                                        scope,
                                        DomainId(row.actorId),
                                        identity.operationId,
                                        key,
                                        PayloadDigest(row.digest),
                                    )
                                    val disclosureRequirements = handler.retainedResultDisclosureRequirements(
                                        normalized,
                                        StoredBytes(row.result),
                                        retainedContext,
                                    )
                                    val disclosurePolicy = AuthorizationPolicy(provider)
                                    if (disclosureRequirements.any { disclosurePolicy.authorize(principal, it) !is AuthorizationDecision.Allowed }) {
                                        return@transactionBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                    }
                                }
                                return@transactionBody if (matches(row, identity)) LookupReply.Found(recorded(row, true))
                                else LookupReply.IdentityConflict(identity.operationId)
                            }
                            val branch = dao.branch(scope.storageKey()) ?: return@transactionBody deferred(DeferredReason.WRITER_NOT_QUALIFIED)
                            val observed = observe(branch, recoveryState(branch))
                            if (!branch.writable || observed.authority != authority || runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED) {
                                return@transactionBody deferred(DeferredReason.WRITER_NOT_QUALIFIED)
                            }
                            if (identity.semanticDigestVersion != 1 || runtimeVerifier.absentOperation(observed, identity) != RuntimeVerification.VERIFIED) {
                                return@transactionBody deferred(DeferredReason.HISTORY_INCOMPLETE)
                            }
                            // No persisted negative cache and no mutable rights are implied.
                            LookupReply.AbsentAtCurrentWriter(identity.operationId)
                        }
                        view.prepareNormalReturn()
                        view.finishNow()
                        reply
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                    } finally { view.close() }
                }
            }
            caller.ensureActive()
            if (verification?.currentAfterRelease() == false) deferred(DeferredReason.AUTHORIZATION_DENIED) else result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            if (authentication == null) deferred(DeferredReason.STORAGE_UNCERTAIN)
            else deferred(DeferredReason.AUTHORIZATION_DENIED)
        } catch (_: Exception) {
            deferred(DeferredReason.STORAGE_UNCERTAIN)
        }
    }

    /**
     * Private original-Host check. Reuses installed typed preparation/current policy in the
     * real writer. Reads project and discard their current result so additional typed privacy
     * refusals are enforced before delivery; commands never evaluate or execute a proposal.
     * SDK session revocation separately fences the interval after this loan returns.
     */
    internal suspend fun authorizeRpcBusiness(principal: AuthenticatedPrincipal?,
        access: LocalMasterRpcBusinessAccess, requireRecovery: Boolean,
        rpcAudience: RoomLocalDisplayRpcAudience? = null): LocalMasterRpcAccessResult =
        authorizeRpcBusinessInternal(principal, access, requireRecovery, rpcAudience, null)

    internal suspend fun authorizeRpcBusinessAtWriter(credentials: LocalGatewayCredentials,
        access: LocalMasterRpcBusinessAccess, requireRecovery: Boolean, resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier): LocalMasterRpcAccessResult {
        if ((access.profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && access.profile != LocalMasterRpcWorkflowProfile.WAREHOUSES) ||
            !verifier.belongsTo(database, authorizationSource))
            return LocalMasterRpcAccessResult.DENIED
        return authorizeRpcBusinessInternal(null, access, requireRecovery, null,
            OriginalReadAuthentication(credentials, resource, verifier))
    }

    private suspend fun authorizeRpcBusinessInternal(requestPrincipal: AuthenticatedPrincipal?,
        access: LocalMasterRpcBusinessAccess, requireRecovery: Boolean, rpcAudience: RoomLocalDisplayRpcAudience?,
        authentication: OriginalReadAuthentication?): LocalMasterRpcAccessResult {
        if (retailCashierPreview) return LocalMasterRpcAccessResult.UNAVAILABLE
        if (authentication == null && (requestPrincipal !is LocalEmployeePrincipal || requestPrincipal.scope != scope ||
            requestPrincipal.authenticationPurpose != AuthenticationPurpose.INTERACTIVE)) return LocalMasterRpcAccessResult.DENIED
        // Decode untrusted request bodies before entering the writer. A malformed typed
        // request is denied; it must not retire unrelated endpoint/native business work.
        val profile = access.profile
        fun refusedAccess(): Boolean {
            if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_AUTHORIZATION, IllegalStateException())
            return false
        }
        if (profile == LocalMasterRpcWorkflowProfile.KITCHEN &&
            (rpcAudience == null || rpcAudience.access !== access)) return LocalMasterRpcAccessResult.DENIED
        val selectedNormalized = try {
            when (access) {
                is LocalMasterRpcBusinessAccess.Read -> {
                    if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        !LocalMasterLanBusinessRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.REPORTS &&
                        !LocalMasterReportRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS &&
                        !LocalMasterStockTransferRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.KITCHEN &&
                        !LocalMasterKitchenRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.RETAIL_ORDERS &&
                        !LocalMasterRetailOrderRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS &&
                        !LocalMasterPaymentCorrectionRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS &&
                        !LocalMasterCustomerReceiptRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.FOOD_CHECKS &&
                        !LocalMasterFoodCheckRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL &&
                        !LocalMasterFoodCashFinancialRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS &&
                        !LocalMasterFoodTableAssignmentRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE &&
                        !LocalMasterInvoiceCaptureRpcKeysV1.accepts(access.request.query) ||
                        profile == LocalMasterRpcWorkflowProfile.INVOICE_MATCHING &&
                        !LocalMasterInvoiceMatchingRpcKeysV1.accepts(access.request.query)) return LocalMasterRpcAccessResult.DENIED
                    val handler = readHandlers[access.request.query] ?: return LocalMasterRpcAccessResult.DENIED
                    handler.normalize(access.request.payload).also {
                        if (!handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(profile, access.request.query, it, handler), it))
                            return LocalMasterRpcAccessResult.DENIED
                    }
                }
                is LocalMasterRpcBusinessAccess.Execute -> {
                    if (access.request.actionApprovalId != null) return LocalMasterRpcAccessResult.DENIED
                    if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        !LocalMasterLanBusinessRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.REPORTS &&
                        !LocalMasterReportRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS &&
                        !LocalMasterStockTransferRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.KITCHEN &&
                        !LocalMasterKitchenRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.RETAIL_ORDERS &&
                        !LocalMasterRetailOrderRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS &&
                        !LocalMasterPaymentCorrectionRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS &&
                        !LocalMasterCustomerReceiptRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.FOOD_CHECKS &&
                        !LocalMasterFoodCheckRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL &&
                        !LocalMasterFoodCashFinancialRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS &&
                        !LocalMasterFoodTableAssignmentRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE &&
                        !LocalMasterInvoiceCaptureRpcKeysV1.accepts(access.request.command) ||
                        profile == LocalMasterRpcWorkflowProfile.INVOICE_MATCHING &&
                        !LocalMasterInvoiceMatchingRpcKeysV1.accepts(access.request.command)) return LocalMasterRpcAccessResult.DENIED
                    val handler = handlers[access.request.command] ?: return LocalMasterRpcAccessResult.DENIED
                    if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        handler !is LocalMasterRpcRetainedOriginalAccessProvider &&
                        handler !is LocalMasterRpcRetainedResultSourceAccessProvider &&
                        handler !is LocalMasterRpcRetainedResultAccessProvider) return LocalMasterRpcAccessResult.DENIED
                    handler.normalize(access.request.payload).also {
                        if (!handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(profile, access.request.command, it, handler), it))
                            return LocalMasterRpcAccessResult.DENIED
                        if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                            handler.physicalRecordingAction(it) != null) return LocalMasterRpcAccessResult.DENIED
                    }
                }
                is LocalMasterRpcBusinessAccess.Lookup -> null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            return LocalMasterRpcAccessResult.DENIED
        } catch (_: CharacterCodingException) {
            return LocalMasterRpcAccessResult.DENIED
        }
        return try {
            val requestContext = currentCoroutineContext()
            var readVerification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
            val result = database.runtimeConcurrentReaderConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = authenticateOriginalRead(connection, authentication, requestContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null)
                            ?: rollback(LocalMasterRpcAccessResult.DENIED)
                        readVerification = verified
                        verified.principal
                    }
                    val view = transactionView(connection, principal)
                    try {
                        rpcAudience?.let { view.bindLocalDisplayRpcAudience(it) }
                        val allowed = run checkAccess@ {
                            var initialRead = readVerification
                            val provider = CurrentAuthorizationProvider { actor ->
                                val borrowed = initialRead
                                initialRead = null
                                val source = authorizationSource
                                if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                    database.runtimeHistoryOwner != null) {
                                    view.currentLocalAuthorization(source, actor, borrowed)
                                } else {
                                    source.current(actor, view)
                                }
                            }
                            val policy = AuthorizationPolicy(provider)
                            if (policy.currentIdentityDenial(principal) != null) return@checkAccess refusedAccess()
                            val branch = dao.branch(scope.storageKey()) ?: return@checkAccess refusedAccess()
                            val recovery = recoveryState(branch)
                            val observed = observe(branch, recovery)
                            if (!branch.writable || observed.authority != authority ||
                                runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED) return@checkAccess refusedAccess()
                            view.bindBusinessPointCheckpoint()
                            val ordinaryLanBusiness = !retailCashierPreview &&
                                profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                                rpcAudience == null &&
                                recovery.holds.isEmpty() &&
                                principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                            val requirements: List<AuthorizationRequirement> = when (access) {
                                is LocalMasterRpcBusinessAccess.Read -> {
                                    view.bindStockPreparationCheckpoint()
                                    val request = access.request
                                    val handler = readHandlers[request.query] ?: return@checkAccess refusedAccess()
                                    val normalized = checkNotNull(selectedNormalized)
                                    if (ordinaryLanBusiness &&
                                        (request.query == RETAIL_CHECKOUT_STOCK_READ || request.query in STOCK_QUANTITY_CHECKOUT_READS)) {
                                        view.bindCheckoutRead(CheckoutReadScope.STOCK_RESERVATION)
                                    }
                                    if (ordinaryLanBusiness && request.query in ORDINARY_RECORDED_PAYMENT_READS) {
                                        view.bindCashierRecordedPaymentRead()
                                    }
                                    if (ordinaryLanBusiness && request.query == RETAIL_ACCEPTED_RETURN_READ &&
                                        handler.supportsRecordedAcceptedReturnRead(normalized)) {
                                        view.bindAcceptedReturnPaymentRead(principal.actorId)
                                    }
                                    val digest = queryDigest(scope, principal.actorId, request.query, normalized)
                                    val ready = when (val prepared = view.withLiteralRevalidationBatch {
                                        prepareAuthorizedRead(principal, request, handler, normalized, digest, view, policy)
                                    }) {
                                        is AuthorizedReadPreparation.Ready -> prepared
                                        AuthorizedReadPreparation.Denied -> return@checkAccess refusedAccess()
                                        AuthorizedReadPreparation.CapacityExceeded -> error("Single-query requirement budget unavailable")
                                    }
                                    val now = clock.now()
                                    requireEvidenceV1Time(now)
                                    view.armLocalDisplaySupport()
                                    // Some dedicated owner selectors deliberately refuse ANY_OWNER
                                    // grants in project(). Requirements alone cannot authorize an
                                    // already encoded response after its current source has changed.
                                    ready.prepared.project(ready.grants, now)
                                    return@checkAccess true
                                }
                                is LocalMasterRpcBusinessAccess.Execute -> {
                                    val request = access.request
                                    if (request.actionApprovalId != null) return@checkAccess refusedAccess()
                                    val handler = handlers[request.command] ?: return@checkAccess refusedAccess()
                                    val normalized = checkNotNull(selectedNormalized)
                                    val digest = semanticDigest(scope, principal.actorId, request.command, normalized)
                                    if (requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                            principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                    val retained = if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS ||
                                        profile == LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS && requireRecovery ||
                                        profile == LocalMasterRpcWorkflowProfile.KITCHEN ||
                                        profile == LocalMasterRpcWorkflowProfile.RETAIL_ORDERS ||
                                        profile == LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS ||
                                        profile == LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS ||
                                        profile == LocalMasterRpcWorkflowProfile.FOOD_CHECKS ||
                                        profile == LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL ||
                                        profile == LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS ||
                                        profile == LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE ||
                                        profile == LocalMasterRpcWorkflowProfile.INVOICE_MATCHING) view.settledOriginalForKernel(request.operationId) else null
                                    if (retained != null) {
                                        view.bindStockPreparationCheckpoint()
                                        // A retained original uses its current typed disclosure rights;
                                        // the original mutation is never prepared again for disclosure.
                                        if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
                                            if (!requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            if (ordinaryLanBusiness) view.bindCashierRecordedPaymentRead()
                                            view.withLiteralRevalidationBatch {
                                                lanBusinessRpcExecuteResultRequirements(retained, request.operationId,
                                                    principal.actorId, digest, view, request.command, normalized)
                                            } ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.KITCHEN) {
                                            if (recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            kitchenRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, normalized) ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.RETAIL_ORDERS) {
                                            if (!requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            retailOrderRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, request.command, normalized) ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS) {
                                            paymentCorrectionRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, request.command, normalized) ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS) {
                                            if (!requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            customerReceiptRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, view, request.command, normalized) ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.FOOD_CHECKS) {
                                            if (!requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            foodCheckRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, view, normalized) ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL) {
                                            if (!requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            foodCashFinancialRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, view, request.command, normalized) ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS) {
                                            if (!requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            foodTableAssignmentRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, view, request.command, normalized) ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE) {
                                            if (!requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            invoiceCaptureRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, request.command, normalized) ?: return@checkAccess refusedAccess()
                                        } else if (profile == LocalMasterRpcWorkflowProfile.INVOICE_MATCHING) {
                                            if (!requireRecovery && recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope,
                                                principal.actorId, request.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                            invoiceMatchingRpcRetainedResultRequirements(retained, request.operationId,
                                                principal.actorId, digest, view, request.command, normalized) ?: return@checkAccess refusedAccess()
                                        } else stockRpcRetainedResultRequirements(retained, request.operationId,
                                            principal.actorId, digest, normalized) ?: return@checkAccess refusedAccess()
                                    } else {
                                        if (handler is MasterStreamingCommandHandler &&
                                            (request.command == StockStreamingCommandsV2.STOCK ||
                                                request.command == StockStreamingCommandsV2.COLLECTION)) {
                                            view.bindStockPlanCheckpoint()
                                        } else {
                                            view.bindStockPreparationCheckpoint()
                                        }
                                        val commandContext = CommandContext(scope, principal.actorId, request.operationId, request.command, digest)
                                        view.bindStockCommand(commandContext)
                                        val physicalAction = handler.physicalRecordingAction(normalized)
                                        if (request.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command) {
                                            if (physicalAction == null) {
                                                view.bindCheckoutRead(CheckoutReadScope.PAYMENT_COLLECTION)
                                            } else if (physicalAction.isStart() &&
                                                physicalAction.startKind() == PhysicalRecordingStartKind.PAYMENT) {
                                                view.bindCheckoutRead(CheckoutReadScope.STOCK_RESERVATION)
                                            }
                                        }
                                        val prepared = view.withLiteralRevalidationBatch {
                                            handler.prepare(normalized, view, commandContext)
                                        }
                                        (listOf(prepared.requirement) + prepared.additionalRequirements).also { allReqs ->
                                            allReqs.forEach { req ->
                                                check(req.scope == scope)
                                                val bound = checkNotNull(req.binding)
                                                check(bound.operationId == request.operationId && bound.payloadDigest == digest)
                                            }
                                        }
                                    }
                                }
                                is LocalMasterRpcBusinessAccess.Lookup -> {
                                    view.bindStockPreparationCheckpoint()
                                    val identity = access.identity
                                    if (identity.branchId != scope.branchId || identity.originalActorId != principal.actorId ||
                                        identity.semanticDigestVersion != 1) return@checkAccess refusedAccess()
                                    if (recoveryPolicy(provider).authorizeWithCurrentGrant(principal, scope, identity.originalActorId,
                                            identity.operationId) !is ResultRecoveryDecision.Allowed) return@checkAccess refusedAccess()
                                    if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        if (ordinaryLanBusiness) view.bindCashierRecordedPaymentRead()
                                        val requirements = view.withLiteralRevalidationBatch {
                                            lanBusinessRpcRetainedResultRequirements(original, identity.operationId,
                                                identity.originalActorId, PayloadDigest(identity.semanticSha256), view)
                                        } ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.KITCHEN) {
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = kitchenRpcRetainedResultRequirements(original, identity.operationId,
                                            identity.originalActorId, PayloadDigest(identity.semanticSha256)) ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.RETAIL_ORDERS) {
                                        // Both original storage profiles use the same authentic reader. A
                                        // progressed order/catalog cannot become a fresh edit prerequisite.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = retailOrderRpcRetainedResultRequirements(original, identity.operationId,
                                            identity.originalActorId, PayloadDigest(identity.semanticSha256)) ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS) {
                                        // Disclosure uses the exact authenticated retained legacy original.
                                        // Later sale/tender/close state cannot reprepare the correction.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = paymentCorrectionRpcRetainedResultRequirements(original,
                                            identity.operationId, identity.originalActorId, PayloadDigest(identity.semanticSha256))
                                            ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS) {
                                        // Original recovery remains separate from the explicit RETURN_LOOKUP
                                        // read route. Current Record rights rejoin the genuine original collector.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = customerReceiptRpcRetainedResultRequirements(original,
                                            identity.operationId, identity.originalActorId, PayloadDigest(identity.semanticSha256), view)
                                            ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.FOOD_CHECKS) {
                                        // Both committed streamed and explicitly qualified scalar refusals
                                        // use their exact original source, never a fresh Draft/Add preparation.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = foodCheckRpcRetainedResultRequirements(original,
                                            identity.operationId, identity.originalActorId, PayloadDigest(identity.semanticSha256), view)
                                            ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL) {
                                        // Financial recovery uses immutable original business/native sources;
                                        // it neither prepares another mutation nor recreates a physical Start.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = foodCashFinancialRpcRetainedResultRequirements(original,
                                            identity.operationId, identity.originalActorId, PayloadDigest(identity.semanticSha256), view)
                                            ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS) {
                                        // The exact immutable association original supplies disclosure sources;
                                        // later directory/check state cannot reprepare the assignment.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = foodTableAssignmentRpcRetainedResultRequirements(original,
                                            identity.operationId, identity.originalActorId, PayloadDigest(identity.semanticSha256), view)
                                            ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE) {
                                        // A completed claim retains its exact canonical original. Today's
                                        // PO/catalog state cannot become a new capture prerequisite.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = invoiceCaptureRpcRetainedResultRequirements(original,
                                            identity.operationId, identity.originalActorId, PayloadDigest(identity.semanticSha256))
                                            ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.INVOICE_MATCHING) {
                                        // Disclosure uses the immutable captured claim for its full monetary
                                        // boundary, never today's selected quantity or a fresh match proposal.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val requirements = invoiceMatchingRpcRetainedResultRequirements(original,
                                            identity.operationId, identity.originalActorId, PayloadDigest(identity.semanticSha256), view)
                                            ?: return@checkAccess refusedAccess()
                                        return@checkAccess requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                                    }
                                    if (profile == LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS) {
                                        // The stock command has a streamed original. The legacy-only reader
                                        // cannot establish its presence or authoritative absence.
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val resultRequirements = stockRpcRetainedResultRequirements(original,
                                            identity.operationId, identity.originalActorId, PayloadDigest(identity.semanticSha256))
                                            ?: return@checkAccess refusedAccess()
                                        return@checkAccess resultRequirements.all {
                                            policy.authorize(principal, it) is AuthorizationDecision.Allowed
                                        }
                                    }
                                    val original = view.settledOriginalForKernel(identity.operationId)
                                    val retained = when (original) {
                                        null -> null
                                        is RetainedOriginalV2.Legacy -> original.evidence
                                        is RetainedOriginalV2.Streamed -> return@checkAccess refusedAccess()
                                    }
                                    if (retained == null) {
                                        // Genuine owned absence carries no body/profile authority. The actual
                                        // execution lane still classifies and authorizes its complete body.
                                        // Report audit absence also needs current EXPORT, bound only to the
                                        // real branch and original operation/digest, not an invented export.
                                        if (profile == LocalMasterRpcWorkflowProfile.REPORTS) {
                                            val requirement = AuthorizationRequirement(
                                                Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.EXPORT), scope,
                                                ActionBinding(scope.branchId, Revision(0), PayloadDigest(identity.semanticSha256),
                                                    identity.operationId, "report.export.audit"))
                                            if (policy.authorize(principal, requirement) !is AuthorizationDecision.Allowed)
                                                return@checkAccess refusedAccess()
                                        }
                                        return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                    }
                                    if (retained.nativeOriginalProvenance != null || retained.scope != scope ||
                                        retained.originalActorId != identity.originalActorId ||
                                        retained.semanticDigest.value != identity.semanticSha256) return@checkAccess refusedAccess()
                                    if (profile == LocalMasterRpcWorkflowProfile.REPORTS &&
                                        !LocalMasterReportRpcKeysV1.accepts(retained.command)) return@checkAccess refusedAccess()
                                    val handler = handlers[retained.command] ?: return@checkAccess refusedAccess()
                                    val normalized = handler.normalize(retained.normalized)
                                    if (normalized != retained.normalized || !handler.supportsRpcWorkflow(profile, normalized) ||
                                        semanticDigest(scope, retained.originalActorId, retained.command, normalized) != retained.semanticDigest)
                                        return@checkAccess refusedAccess()
                                    if (profile == LocalMasterRpcWorkflowProfile.REPORTS) {
                                        // Auth-only preparation resolves the actual current export audit
                                        // resource with the original command identity. Never evaluate a
                                        // candidate, reinvoke Begin/Finish or refresh the stored source cut.
                                        val prepared = handler.prepare(normalized, view,
                                            CommandContext(scope, retained.originalActorId, identity.operationId,
                                                retained.command, retained.semanticDigest))
                                        (listOf(prepared.requirement) + prepared.additionalRequirements).also { allReqs ->
                                            allReqs.forEach { req ->
                                                check(req.scope == scope)
                                                val bound = checkNotNull(req.binding)
                                                check(bound.operationId == identity.operationId && bound.payloadDigest == retained.semanticDigest)
                                            }
                                        }
                                    } else {
                                        // Directory recovery remains a distinct current recovery grant,
                                        // even after configuration administration was removed.
                                        emptyList()
                                    }
                                }
                            }
                            requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }.also { if (!it) refusedAccess() }
                        }
                        view.finishPreparationCheckpoints()
                        view.prepareNormalReturn()
                        view.finishNow()
                        if (allowed) LocalMasterRpcAccessResult.ALLOWED else LocalMasterRpcAccessResult.DENIED
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        rollback(LocalMasterRpcAccessResult.DENIED)
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(LocalMasterRpcAccessResult.DENIED)
                    } catch (_: MasterReadAuthorizationDenied) {
                        rollback(LocalMasterRpcAccessResult.DENIED)
                    } catch (_: MasterReadInvalidSelection) {
                        rollback(LocalMasterRpcAccessResult.DENIED)
                    } finally { view.close() }
                }
            }
            currentCoroutineContext().ensureActive()
            if (readVerification?.currentAfterRelease() == false || authentication?.resource?.current() == false ||
                result == LocalMasterRpcAccessResult.ALLOWED && rpcAudience != null && !rpcDisplayCurrent(rpcAudience))
                LocalMasterRpcAccessResult.DENIED else result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            LocalMasterRpcAccessResult.DENIED
        } catch (failure: Exception) {
            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_AUTHORIZATION, failure)
            physicalService.deny()
            LocalMasterRpcAccessResult.UNAVAILABLE
        }
    }

    /** Exact original identity plus an explicit typed disclosure provider; never fresh preparation. */
    /** A changed body on an owned immutable ordinary original can return only the kernel's
     * identity conflict. Authorize through that original's complete current typed disclosure
     * proof, never the changed body's proposed effects. The immutable request still reaches
     * the kernel, which checks the original identity before preparing any mutation.
     * Foreign actors/keys, native imports and physical actions cannot use this branch. */
    private suspend fun lanBusinessRpcExecuteResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        actorId: DomainId, requestedDigest: PayloadDigest, view: CommandReadView, key: CommandKey,
        requested: StoredBytes): List<AuthorizationRequirement>? {
        lanBusinessRpcRetainedResultRequirements(original, operationId, actorId, requestedDigest, view, key, requested)
            ?.let { return it }
        val storedKey: CommandKey
        val storedBody: StoredBytes
        val storedDigest: PayloadDigest
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || originalActorId != actorId) return null
                storedKey = command; storedBody = normalized; storedDigest = semanticDigest
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                if (identity.producer.originalActorId != actorId) return null
                storedKey = identity.producer.command; storedBody = normalized; storedDigest = identity.producer.semanticDigest
            }
        }
        if (storedKey != key || storedBody == requested || handlers[storedKey]?.physicalRecordingAction(storedBody) != null)
            return null
        return lanBusinessRpcRetainedResultRequirements(original, operationId, actorId, storedDigest, view, storedKey, storedBody)
    }

    private suspend fun lanBusinessRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, view: CommandReadView, expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        fun unavailableRequirements(): List<AuthorizationRequirement>? {
            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_AUTHORIZATION, IllegalStateException())
            return null
        }
        if (view.scope != scope) return unavailableRequirements()
        val key: CommandKey
        val body: StoredBytes
        val streamed = original is RetainedOriginalV2.Streamed
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || scope != this@AtomicMasterStore.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId || semanticDigest != digest) return unavailableRequirements()
                key = command; body = normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest) return unavailableRequirements()
                key = producer.command; body = normalized
            }
        }
        if (!LocalMasterLanBusinessRpcKeysV1.accepts(key) || expectedKey != null && key != expectedKey) return unavailableRequirements()
        val handler = handlers[key] ?: return unavailableRequirements()
        val streamingKey = key in StockStreamingCommandsV2.all
        if ((handler is MasterStreamingCommandHandler) != streamingKey || streamed && !streamingKey) return unavailableRequirements()
        if (!streamed && streamingKey) {
            // A streamed proposal's actual scalar rejection is recorded in the legacy
            // terminal format after its spool is discarded. It needs an explicit source
            // proof; an ordinary request-only access provider cannot admit this exception.
            val rejected = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return unavailableRequirements()
            if (rejected.committed || rejected.aggregateWrites.isNotEmpty() || rejected.claimChanges.isNotEmpty() ||
                rejected.jobs.isNotEmpty() || handler !is LocalMasterRpcRetainedOriginalAccessProvider &&
                handler !is LocalMasterRpcRetainedResultSourceAccessProvider) return unavailableRequirements()
        }
        val normalized = handler.normalize(body)
        val handlerProfile = localMasterRpcHandlerProfile(LocalMasterRpcWorkflowProfile.LAN_BUSINESS, key, normalized, handler)
        val physicalRecovery = (handler as? LocalMasterRpcPhysicalRetainedResultAccessProvider)
            ?.supportsRpcPhysicalRetainedResult(handlerProfile, normalized) == true
        if (normalized != body || expectedNormalized != null && normalized != expectedNormalized ||
            (!physicalRecovery && !handler.supportsRpcWorkflow(handlerProfile, normalized)) ||
            handler.physicalRecordingAction(normalized) != null && !physicalRecovery ||
            semanticDigest(scope, originalActorId, key, normalized) != digest) return unavailableRequirements()
        val context = CommandContext(scope, originalActorId, operationId, key, digest)
        val requirements = when (handler) {
            is LocalMasterRpcRetainedOriginalAccessProvider -> handler.rpcRetainedOriginalRequirements(
                handlerProfile, normalized, original, view, context)?.toList() ?: return unavailableRequirements()
            is LocalMasterRpcRetainedResultSourceAccessProvider -> handler.rpcRetainedResultRequirements(
                handlerProfile, normalized, view, context)?.toList() ?: return unavailableRequirements()
            is LocalMasterRpcRetainedResultAccessProvider -> handler.rpcRetainedResultRequirements(
                handlerProfile, normalized, context).toList()
            else -> return unavailableRequirements()
        }
        check(requirements.size in 1..256)
        requirements.forEach { requirement ->
            check(requirement.scope == scope)
            val binding = checkNotNull(requirement.binding)
            check(binding.operationId == operationId && binding.payloadDigest == digest)
        }
        return requirements
    }

    /** An original matching result needs current financial authority over its whole immutable claim.
     * Reading its already captured source does not prepare/evaluate or repeat the matching action. */
    private suspend fun invoiceMatchingRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, view: CommandReadView, expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterInvoiceMatchingRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.INVOICE_MATCHING, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        val requirements = provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.INVOICE_MATCHING, normalized,
            view, CommandContext(scope, originalActorId, operationId, retained.command, digest))?.toList() ?: return null
        check(requirements.size == 1)
        val requirement = requirements.single()
        val money = requirement.limitUse as? LimitUse.Monetary ?: return null
        check(requirement.scope == scope && requirement.owner == OwnerConstraint.Unrestricted &&
            requirement.permission == Permission(SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE, PermissionVerb.PERFORM) &&
            money.amount.currency == com.ukkera.pos.types.Currency.EGP && money.amount.minor >= 0)
        val binding = checkNotNull(requirement.binding)
        check(binding.operationId == operationId && binding.payloadDigest == digest && binding.revision.value >= 1)
        return requirements
    }

    /** Exact capture V2 original only; disclosure never prepares or evaluates the mutation. */
    private fun invoiceCaptureRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterInvoiceCaptureRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        return provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE, normalized,
            CommandContext(scope, originalActorId, operationId, retained.command, digest)).toList().also { requirements ->
            check(requirements.size == 1)
            val requirement = requirements.single()
            check(requirement.scope == scope &&
                requirement.permission == Permission(SecurityAction.PURCHASING_INVOICE_CAPTURE, PermissionVerb.PERFORM) &&
                requirement.owner == OwnerConstraint.Unrestricted && requirement.limitUse == LimitUse.NotApplicable)
            val binding = checkNotNull(requirement.binding)
            check(binding.operationId == operationId && binding.payloadDigest == digest && binding.revision == Revision(0))
        }
    }

    /** Exact already-retained streamed identity and typed disclosure only; never a proposal. */
    private fun stockRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Streamed)?.evidence ?: return null
        val identity = retained.identity
        val producer = identity.producer
        if (identity.scope != scope || producer.operationId != operationId ||
            producer.originalActorId != originalActorId || producer.semanticDigest != digest ||
            !LocalMasterStockTransferRpcKeysV1.accepts(producer.command)) return null
        val handler = handlers[producer.command] ?: return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS, normalized) ||
            semanticDigest(scope, originalActorId, producer.command, normalized) != digest) return null
        val resultAccess = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        val context = CommandContext(scope, originalActorId, operationId, producer.command, digest)
        return resultAccess.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS,
            normalized, context).toList().also { requirements ->
            check(requirements.size in 1..256)
            requirements.forEach { requirement ->
                check(requirement.scope == scope &&
                    requirement.permission == Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM))
                val bound = checkNotNull(requirement.binding)
                check(bound.operationId == operationId && bound.payloadDigest == digest)
            }
        }
    }

    /** Both unchanged legacy and streamed Station originals, never fresh transition preparation. */
    private fun kitchenRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val key: CommandKey
        val body: StoredBytes
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || scope != this@AtomicMasterStore.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId || semanticDigest != digest) return null
                key = command; body = normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest) return null
                key = producer.command; body = normalized
            }
        }
        if (!LocalMasterKitchenRpcKeysV1.accepts(key)) return null
        val handler = handlers[key] ?: return null
        val normalized = handler.normalize(body)
        if (normalized != body || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.KITCHEN, normalized) ||
            semanticDigest(scope, originalActorId, key, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        return provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.KITCHEN, normalized,
            CommandContext(scope, originalActorId, operationId, key, digest)).toList().also { requirements ->
            check(requirements.size in 1..256)
            requirements.forEach { requirement ->
                check(requirement.scope == scope &&
                    requirement.permission == Permission(SecurityAction.KITCHEN_TASK, PermissionVerb.PERFORM))
                val binding = checkNotNull(requirement.binding)
                check(binding.operationId == operationId && binding.payloadDigest == digest)
            }
        }
    }

    /** Exact Create/Replace originals only; disclosure never calls preparation or quote sources. */
    private fun retailOrderRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val key: CommandKey
        val body: StoredBytes
        val streamed = original is RetainedOriginalV2.Streamed
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || scope != this@AtomicMasterStore.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId || semanticDigest != digest) return null
                key = command; body = normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest) return null
                key = producer.command; body = normalized
            }
        }
        if (!LocalMasterRetailOrderRpcKeysV1.accepts(key) || expectedKey != null && key != expectedKey ||
            streamed != (key in StockStreamingCommandsV2.all)) return null
        val handler = handlers[key] ?: return null
        if ((handler is MasterStreamingCommandHandler) != streamed) return null
        val normalized = handler.normalize(body)
        if (normalized != body || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, normalized) ||
            semanticDigest(scope, originalActorId, key, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        return provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, normalized,
            CommandContext(scope, originalActorId, operationId, key, digest)).toList().also { requirements ->
            check(requirements.size == 1)
            requirements.forEach { requirement ->
                check(requirement.scope == scope &&
                    requirement.permission == Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM) &&
                    requirement.owner == OwnerConstraint.OwnerPrivate(originalActorId))
                val binding = checkNotNull(requirement.binding)
                check(binding.operationId == operationId && binding.payloadDigest == digest)
            }
        }
    }

    /** Canonical authenticated correction originals only; disclosure never prepares the mutation. */
    private fun paymentCorrectionRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterPaymentCorrectionRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        // The installed typed provider derives sale, original expected session revision and
        // positive expected amount from these exact canonical original bytes, without sources.
        return provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS,
            normalized, CommandContext(scope, originalActorId, operationId, retained.command, digest)).toList().also { requirements ->
            check(requirements.size == 1)
            val requirement = requirements.single()
            check(requirement.scope == scope &&
                requirement.permission == Permission(SecurityAction.PAYMENT_CLASSIFICATION_CORRECT, PermissionVerb.PERFORM) &&
                requirement.owner == OwnerConstraint.Unrestricted)
            val binding = checkNotNull(requirement.binding)
            check(binding.operationId == operationId && binding.payloadDigest == digest &&
                binding.reasonCode == "payment.classification.correct")
            val amount = checkNotNull(requirement.limitUse as? LimitUse.Monetary).amount
            check(amount.minor > 0)
        }
    }

    /** Authenticated Record original and immutable collector source, never fresh observation preparation. */
    private suspend fun customerReceiptRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, view: CommandReadView, expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope || view.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterCustomerReceiptRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        // The canonical body does not contain its collector. Only the installed typed source
        // reader can derive that owner in this same writer/disclosure-fenced transaction.
        val requirements = provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS,
            normalized, view, CommandContext(scope, originalActorId, operationId, retained.command, digest)) ?: return null
        return requirements.toList().also { list ->
            check(list.size == 1)
            val requirement = list.single()
            check(requirement.scope == scope &&
                requirement.permission == Permission(SecurityAction.CUSTOMER_RECEIPT_RECORD, PermissionVerb.PERFORM) &&
                requirement.owner is OwnerConstraint.OwnerPrivate && requirement.limitUse == LimitUse.NotApplicable)
            val binding = checkNotNull(requirement.binding)
            check(binding.operationId == operationId && binding.payloadDigest == digest &&
                binding.reasonCode == "customer.receipt.record")
        }
    }

    /** Original-only association disclosure; no preparation or mutation is performed. */
    private suspend fun foodTableAssignmentRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, view: CommandReadView, expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope || view.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterFoodTableAssignmentRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        // The canonical body does not grant its original owner. Only the installed typed source
        // reader can qualify that owner in this same writer/disclosure-fenced transaction.
        val requirements = provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
            normalized, view, CommandContext(scope, originalActorId, operationId, retained.command, digest)) ?: return null
        return requirements.toList().also { list ->
            check(list.size == 1)
            val requirement = list.single()
            check(requirement.scope == scope &&
                requirement.permission == Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM) &&
                requirement.owner is OwnerConstraint.OwnerPrivate && requirement.limitUse == LimitUse.NotApplicable)
            val binding = checkNotNull(requirement.binding)
            check(binding.operationId == operationId && binding.payloadDigest == digest &&
                binding.reasonCode == "food.table.assignment")
        }
    }

    /** Original-only unpaid Draft/Add disclosure. Full native/typed source proof belongs to
     * the installed handler on this writer loan; Client fields and today's owner never grant it. */
    private suspend fun foodCheckRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, view: CommandReadView,
        expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val normalized: StoredBytes
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || committed || scope != this@AtomicMasterStore.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId ||
                    semanticDigest != digest || command != StockStreamingCommandsV2.FOOD) return null
                normalized = this.normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest ||
                    producer.command != StockStreamingCommandsV2.FOOD) return null
                normalized = this.normalized
            }
        }
        if (view.scope != scope) return null
        val handler = handlers[StockStreamingCommandsV2.FOOD] as? MasterStreamingCommandHandler ?: return null
        if (handler.normalize(normalized) != normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.FOOD_CHECKS, normalized) ||
            semanticDigest(scope, originalActorId, handler.key, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        val requirements = provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.FOOD_CHECKS,
            normalized, view, CommandContext(scope, originalActorId, operationId, handler.key, digest)) ?: return null
        return requirements.toList().also { list ->
            check(list.size == 1)
            val requirement = list.single()
            check(requirement.scope == scope && requirement.permission.verb == PermissionVerb.PERFORM &&
                requirement.permission.action in setOf(SecurityAction.ORDER_CREATE, SecurityAction.ORDER_EDIT) &&
                requirement.owner is OwnerConstraint.OwnerPrivate && requirement.limitUse == LimitUse.NotApplicable)
            val binding = checkNotNull(requirement.binding)
            check(binding.operationId == operationId && binding.payloadDigest == digest && binding.reasonCode == "food.operation")
            if (requirement.permission.action == SecurityAction.ORDER_CREATE) {
                check(binding.revision == Revision(0) &&
                    requirement.owner == OwnerConstraint.OwnerPrivate(originalActorId))
            }
        }
    }

    /** Closed nonphysical FOOD continuation. Only the installed source reader can bind
     * original ownership and monetary rights; today's collection is not that source. */
    private suspend fun foodCashFinancialRpcRetainedResultRequirements(original: RetainedOriginalV2, operationId: OperationId,
        originalActorId: DomainId, digest: PayloadDigest, view: CommandReadView,
        expectedKey: CommandKey? = null, expectedNormalized: StoredBytes? = null): List<AuthorizationRequirement>? {
        val key: CommandKey
        val normalized: StoredBytes
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || scope != this@AtomicMasterStore.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId ||
                    semanticDigest != digest || !LocalMasterFoodCashFinancialRpcKeysV1.accepts(command) ||
                    command == StockStreamingCommandsV2.FOOD && committed) return null
                key = command
                normalized = this.normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest ||
                    producer.command != StockStreamingCommandsV2.FOOD) return null
                key = producer.command
                normalized = this.normalized
            }
        }
        if (view.scope != scope || expectedKey != null && key != expectedKey) return null
        val handler = handlers[key] ?: return null
        if ((handler is MasterStreamingCommandHandler) != (key == StockStreamingCommandsV2.FOOD) ||
            handler.normalize(normalized) != normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL, normalized) ||
            handler.physicalRecordingAction(normalized) != null ||
            semanticDigest(scope, originalActorId, key, normalized) != digest) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        val requirements = provider.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL,
            normalized, view, CommandContext(scope, originalActorId, operationId, key, digest))?.toList() ?: return null
        check(requirements.size == 1)
        val requirement = requirements.single()
        check(requirement.scope == scope && requirement.permission.verb == PermissionVerb.PERFORM &&
            requirement.owner == OwnerConstraint.OwnerPrivate(originalActorId))
        val binding = checkNotNull(requirement.binding)
        check(binding.operationId == operationId && binding.payloadDigest == digest)
        val action = requirement.permission.action
        if (key == StockStreamingCommandsV2.FOOD) {
            val amount = checkNotNull(requirement.limitUse as? LimitUse.Monetary).amount
            check(amount.currency == com.ukkera.pos.types.Currency.EGP && amount.minor >= 0)
            when (action) {
                SecurityAction.COLLECTION_BEGIN -> check(binding.reasonCode == "food.collection.begin" && binding.revision.value >= 1)
                SecurityAction.COLLECTION_FINALIZE -> check(binding.reasonCode == "food.collection.finalize" &&
                    amount.minor > 0 && binding.revision.value >= 1)
                // A zero-payable collection can finalize at its authentic initial domain
                // revision. The enclosing storage generation is not that revision.
                SecurityAction.COLLECTION_FINALIZE_ZERO -> check(binding.reasonCode == "food.collection.finalize" &&
                    amount.minor == 0L && binding.revision.value >= 0)
                else -> return null
            }
        } else when (action) {
            SecurityAction.COLLECTION_ATTEST -> {
                val amount = checkNotNull(requirement.limitUse as? LimitUse.Monetary).amount
                check(amount.currency == com.ukkera.pos.types.Currency.EGP && amount.minor > 0 &&
                    binding.revision.value >= 1 && binding.reasonCode == "food.payment.apply")
            }
            SecurityAction.CASH_READ -> check(requirement.limitUse == LimitUse.NotApplicable &&
                binding.reasonCode in setOf("food.payment.pending", "food.payment.already_applied"))
            else -> return null
        }
        return requirements
    }

    private fun rpcDisplayCurrent(audience: RoomLocalDisplayRpcAudience): Boolean =
        audience.current() && localDisplayDelivery.value?.current() == true

    private fun recoveryPolicy(provider: CurrentAuthorizationProvider): ResultRecoveryPolicy = ResultRecoveryPolicy(
        provider,
        ResultRecoveryAudit { event ->
            val recordedAt = clock.now()
            requireEvidenceV1Time(recordedAt)
            dao.insertAudit(AuditRow(
                DomainId.random().value, scope.storageKey(), event.operationId.value, "result.supervisor-read",
                event.readingActorId.value, event.originalActorId.value, event.policyRevision.value,
                recordedAt.toString(), sha256(frame(listOf(event.operationId.value.encodeToByteArray(), event.originalActorId.value.encodeToByteArray()))).value,
            ))
            true
        },
    )

    private suspend fun validateProposal(handler: MasterCommandHandler, plan: ProposedOutcome.Apply, now: UtcInstant,
        view: CommandReadView): ProposedOutcome.Reject? {
        require(plan.changes.all { it.key.kind in handler.writableKinds })
        require(plan.claims.all { it.key.namespace in handler.claimNamespaces })
        check(plan.changes.all { permanence.permitsWrite(it.key.kind, it.expectedRevision) }) { "Insert-once business facts are permanent" }
        check(plan.claims.all { it !is ClaimChange.Release || permanence.permitsRelease(it.key) }) { "Acquire-only business claims are permanent" }
        (view as? TransactionView)?.validateStockReadEvidence(plan)
            ?: check(plan.changes.none { it.key.kind == StockReadEvidenceV1.KIND })
        // Inventory lease/lot expiry is a clock-dependent precondition, not a revision.
        if (plan.mustCommitBefore != null && (now >= plan.mustCommitBefore || clock.now() >= plan.mustCommitBefore)) return rejection("precondition.expired")
        for (change in plan.changes) {
            val current = view.aggregate(change.key)
            if (change.expectedRevision != null) check(permanence.permitsRewrite(current)) { "Selected business facts are permanent" }
            if (current?.revision != change.expectedRevision) return rejection("revision.conflict")
        }
        for (claim in plan.claims) {
            val current = view.claim(claim.key)
            when (claim) {
                is ClaimChange.Acquire -> if (current != null) return rejection("unique.conflict")
                is ClaimChange.Release -> if (current != claim.ownerId) return rejection("custody.conflict")
            }
        }
        return null
    }

    private suspend fun persist(
        branch: BranchRow,
        request: MutationRequest,
        normalized: StoredBytes,
        digest: PayloadDigest,
        principal: LocalEmployeePrincipal,
        authorization: AuthorizedAction,
        context: CommandContext,
        requirement: AuthorizationRequirement,
        outcome: ProposedOutcome,
        at: UtcInstant,
    ): Pair<OperationRow, PayloadDigest> {
        val policyRevision = authorization.policyRevision
        val business = context.businessAttribution(authorization, requirement)
        val next = JournalSequence(branch.sequence).next()
        val result = when (outcome) { is ProposedOutcome.Apply -> outcome.result; is ProposedOutcome.Reject -> outcome.result }
        val code = when (outcome) { is ProposedOutcome.Apply -> "committed"; is ProposedOutcome.Reject -> outcome.code }
        require(code != "committed" || outcome is ProposedOutcome.Apply)
        val row = OperationRow(scope.storageKey(), request.operationId.value, principal.actorId.value,
            request.command.name, request.command.version, digest.value, code, result.copyBytes(), sha256(result.bytes()).value,
            next.value, authority.epoch.value, at.toString(), business.authenticationId.value, policyRevision.value)
        dao.insertOperation(row)
        fault.at(StoreFaultPoint.AFTER_RESULT)
        val effectFrames = mutableListOf<ByteArray>()
        if (outcome is ProposedOutcome.Apply) {
            for (change in outcome.changes.sortedWith(compareBy({ it.key.kind }, { it.key.id.value }))) {
                val newRevision = (change.expectedRevision ?: Revision(0)).next()
                val plainPayload = change.payload.copyBytes()
                val storedPayload = StorageBlobCompressionV1.encodeIfSmaller(plainPayload, 64)
                val hash = sha256(plainPayload)
                if (change.expectedRevision == null) {
                    dao.insertAggregate(AggregateRow(scope.storageKey(), change.key.kind, change.key.id.value, newRevision.value, change.schema, storedPayload, hash.value))
                } else {
                    check(dao.replaceAggregate(scope.storageKey(), change.key.kind, change.key.id.value, change.expectedRevision.value, newRevision.value,
                        change.schema, storedPayload, hash.value) == 1)
                }
                effectFrames += frame(listOf(change.key.kind, change.key.id.value, newRevision.value.toString(), change.schema).map(String::encodeToByteArray) + change.payload.copyBytes())
            }
            for (claim in outcome.claims.sortedWith(compareBy({ it.key.namespace }, { it.key.key }))) {
                when (claim) {
                    is ClaimChange.Acquire -> dao.insertClaim(ClaimRow(scope.storageKey(), claim.key.namespace, claim.key.key, claim.ownerId.value))
                    is ClaimChange.Release -> check(dao.releaseClaim(scope.storageKey(), claim.key.namespace, claim.key.key, claim.ownerId.value) == 1)
                }
                effectFrames += frame(listOf(if (claim is ClaimChange.Acquire) "claim.acquire" else "claim.release", claim.key.namespace, claim.key.key, claim.ownerId.value).map(String::encodeToByteArray))
            }
        }
        fault.at(StoreFaultPoint.AFTER_EFFECTS)
        val jobs = (outcome as? ProposedOutcome.Apply)?.jobs.orEmpty()
        val rawEnvelope = frame(listOf("ukkera.journal/v1", scope.storageKey(), authority.assignmentId.value, authority.epoch.value.toString(), next.value.toString(),
            request.operationId.value, principal.actorId.value, request.command.name, request.command.version.toString(),
            business.authenticationId.value, policyRevision.value.toString(), digest.value, row.outcome, row.committedAt, row.resultHash, branch.journalHash).map(String::encodeToByteArray) +
            listOf(normalized.copyBytes(), result.copyBytes(), frame(effectFrames), frame(jobs.map { frame(listOf(it.kind.encodeToByteArray(), it.body.copyBytes())) })))
        val envelope = if (rawEnvelope.size >= StorageBlobCompressionV1.JOURNAL_ENVELOPE_LZ4_MIN_BYTES) {
            val compressed = DeterministicBlockCodecV1.compress(rawEnvelope)
            val wrapped = try {
                frame(listOf(
                    StorageBlobCompressionV1.JOURNAL_ENVELOPE_LZ4_TAG.encodeToByteArray(),
                    rawEnvelope.size.toString().encodeToByteArray(),
                    compressed,
                ))
            } finally {
                compressed.fill(0)
            }
            if (wrapped.size < rawEnvelope.size) {
                rawEnvelope.fill(0)
                wrapped
            } else {
                wrapped.fill(0)
                rawEnvelope
            }
        } else rawEnvelope
        val envelopeHash = sha256(envelope)
        dao.insertJournal(JournalRow(scope.storageKey(), next.value, request.operationId.value, authority.assignmentId.value, authority.epoch.value,
            branch.journalHash, envelopeHash.value, envelope))
        fault.at(StoreFaultPoint.AFTER_JOURNAL)
        dao.insertAudit(AuditRow(DomainId.random().value, scope.storageKey(), request.operationId.value, "command.$code", principal.actorId.value,
            principal.actorId.value, policyRevision.value, row.committedAt, digest.value))
        fault.at(StoreFaultPoint.AFTER_AUDIT)
        val upload = frame(listOf("ukkera.journal-upload/v1", scope.branchId.value,
            authority.epoch.value.toString(), next.value.toString(), envelopeHash.value).map(String::encodeToByteArray))
        dao.insertOutbox(listOf(OutboxRow(scope.storageKey(), request.operationId.value, 0, SYNC_JOB, upload, sha256(upload).value)) + jobs.mapIndexed { index, job ->
            OutboxRow(scope.storageKey(), request.operationId.value, index + 1, job.kind, job.body.copyBytes(), sha256(job.body.bytes()).value)
        })
        fault.at(StoreFaultPoint.AFTER_OUTBOX)
        check(dao.advance(scope.storageKey(), branch.revision, Revision(branch.revision).next().value, next.value, envelopeHash.value) == 1)
        return row to envelopeHash
    }

    private fun recoveryState(branch: BranchRow): RecoveryAdmissionState = Json.decodeFromString<RecoveryAdmissionState>(branch.recoveryJson).also {
        check(it.branchId == scope.branchId)
    }

    private fun observe(row: BranchRow, recovery: RecoveryAdmissionState): BranchObservation = BranchObservation(scope,
        AuthorityIdentity(DomainId(row.assignmentId), DomainId(row.deviceId), Revision(row.epoch)), Revision(row.revision), JournalSequence(row.sequence),
        PayloadDigest(row.journalHash), recovery.revision, runtimeHistoryOwner?.activeFrameForStore(this))

    private fun matches(row: OperationRow, identity: OperationIdentity): Boolean = identity.semanticDigestVersion == 1 &&
        row.actorId == identity.originalActorId.value && row.digest == identity.semanticSha256

    /** All fields originate in the SAME validated retained pair, never today's projection. */
    private fun originalOperation(evidence: RetainedCommandEvidence): OperationRow = OperationRow(
        evidence.scope.storageKey(), evidence.operationId.value, evidence.originalActorId.value,
        evidence.command.name, evidence.command.version, evidence.semanticDigest.value, evidence.code,
        evidence.result.copyBytes(), evidence.resultHash.value, evidence.sequence.value,
        evidence.authorityEpoch.value, evidence.recordedAt.toString(), evidence.storedAuthenticationId.value,
        evidence.storedPolicyRevision.value,
    )

    private fun recorded(row: OperationRow, replayed: Boolean,
                         physicalStart: PhysicalRecordingCommittedStart? = null): MutationReply.Recorded {
        check(sha256(row.result).value == row.resultHash) { "Stored result integrity failed" }
        check(physicalStart == null || !replayed && row.outcome == "committed")
        return MutationReply.Recorded(OperationId(row.operationId), DomainId(row.actorId), row.outcome == "committed", row.outcome,
            StoredBytes(row.result), Revision(row.epoch), JournalSequence(row.sequence), UtcInstant.parseCanonical(row.committedAt), replayed,
            physicalStart)
    }

    private sealed interface KernelReply {
        data class Recorded(val row: OperationRow, val replayed: Boolean, val mustCommitBefore: UtcInstant? = null,
                            val physicalOutcome: PhysicalRecordingOutcome? = null, val journalHash: PayloadDigest? = null) : KernelReply
        class PhysicalAdmission(val admission: PhysicalRecordingAdmission, val caller: CommandExecutionCaller.Existing) : KernelReply
        data class Deferred(val reason: DeferredReason) : KernelReply
        data object Conflict : KernelReply
    }
}

/**
 * Ordinary handlers retain only CommandReadView. Protected current authorization can bind only
 * the exact owner-bearing view created inside the kernel's actual writer. The legacy two-arg
 * constructor supplies no protected authority and remains useful for ordinary typed read tests.
 */
internal class TransactionView private constructor(
    override val scope: BranchScope,
    private val dao: MasterDao,
    private val writer: WriterOwner?,
    private val physicalTrace: PhysicalInstructionReadTrace? = null,
    private val nativeOriginalFrame: RoomRuntimeHistoryFrame? = null,
) : StockRelationalReadView {
    internal constructor(scope: BranchScope, dao: MasterDao) : this(scope, dao, null)

    private class WriterOwner(
        val database: MasterRoomDatabase,
        val connection: Transactor,
        val coroutineContext: CoroutineContext,
        val principal: LocalEmployeePrincipal,
        val historyFrame: RoomRuntimeHistoryFrame?,
    )

    private enum class Phase { BODY, PREPARING, PREPARED, FINISHED, CLOSED }
    private enum class Failure { AUTHORIZATION, STORAGE }

    private var stockLoan: StockSqlLoan? = null
    private var stockCodec: StockCanonicalProjectionV2? = null
    private var checkoutRead: CheckoutReadScope? = null
    private var businessPointCheckpoint: RuntimeHistoryCheckoutState? = null
    // Rooted owners only: the SAME bound parent-root state, retained past preparation and
    // guarded so every later proof re-asserts that this frame captured no business change.
    private var commitPhaseCheckpoint: RuntimeHistoryCheckoutState? = null
    private var stockAccess: StockRelationalAccess? = null
    private var phase = Phase.BODY
    private var failure: Failure? = null
    private var cancellation: CancellationException? = null
    private class SerialRegistrationClockOwner(val store: AtomicMasterStore, val clock: MasterClock)
    private var serialRegistrationClock: SerialRegistrationClockOwner? = null
    private var returnEntitlementWitness = false
    private var returnEntitlementWitnessReplay = false
    private var localAuthorization: RoomCurrentLocalAuthorizationBinding? = null
    private var actionApproval: RoomActionApprovalBinding? = null
    private var actionApprovalId: DomainId? = null
    private var actionApprovalRequirement: AuthorizationRequirement? = null
    private var physicalAuthorization: PhysicalInstructionAuthorizationFrame? = null
    private var localDisplayRpcAudience: RoomLocalDisplayRpcAudience? = null
    private var localDisplayOwner: RoomLocalDisplayDeliveryOwner? = null
    private var localDisplayAccess: MasterLocalDisplayDeliveryAccess? = null
    private var localDisplayReadOwner: RoomLocalDisplayDeliveryOwner? = null
    private var localDisplayPrepared = false
    private var localDisplayUsed = false
    private var localDisplayDenied = false
    private var localDisplayBusy = false
    private var localDisplayIntentReads = 0

    internal companion object {
        internal fun forWriter(
            scope: BranchScope,
            dao: MasterDao,
            database: MasterRoomDatabase,
            connection: Transactor,
            coroutineContext: CoroutineContext,
            principal: LocalEmployeePrincipal,
            physicalTrace: PhysicalInstructionReadTrace? = null,
        ): TransactionView {
            val history = database.runtimeHistoryOwner?.frameFor(connection)
            return TransactionView(scope, dao, WriterOwner(database,connection,coroutineContext,principal,history),physicalTrace).also {
                history?.bindView(it,coroutineContext,principal)
            }
        }

        /** No employee authority: exact original-history frame, same real connection and loan. */
        internal fun forNativeOriginal(scope: BranchScope, dao: MasterDao, frame: RoomRuntimeHistoryFrame,
            store: AtomicMasterStore, invocation: NativeOriginalIntakeInvocation,
            lease: NativeOriginalRetainedLease): TransactionView {
            val view = TransactionView(scope, dao, null, nativeOriginalFrame = frame)
            frame.bindNativeOriginalView(store, invocation, lease, view)
            return view
        }
    }

    internal fun bindStock(store: AtomicMasterStore, database: MasterRoomDatabase, codec: StockCanonicalProjectionV2) {
        ensureBody()
        val actual = writer ?: unavailable()
        check(actual.database === database && actual.principal.scope == store.scope && scope == store.scope)
        val existing = stockLoan
        if (existing != null) { check(existing.owner === store && stockCodec === codec); return }
        val loan = StockSqlLoan(store, scope, DomainId.random(), actual.connection, actual.coroutineContext, physicalTrace)
        stockLoan = loan; stockCodec = codec
        stockAccess = StockRelationalAccess(
            loan,
            codec,
            checkoutStateSource = { selected ->
                if (checkoutRead == selected) actual.historyFrame?.checkoutState(this) else null
            },
            recordedPaymentStockSource = { original, producers, interactiveStart ->
                actual.historyFrame?.recordedPaymentStock(this, original, producers, interactiveStart)
            },
        )
    }

    /** Called by the actual kernel with its existing clock, never a handler-supplied source. */
    internal fun bindSerialRegistrationClock(store: AtomicMasterStore, database: MasterRoomDatabase,
        clock: MasterClock) {
        ensureBody()
        val actual = writer ?: unavailable()
        check(actual.database === database && actual.principal.scope == store.scope && scope == store.scope)
        val existing = serialRegistrationClock
        if (existing != null) {
            check(existing.store === store && existing.clock === clock)
            return
        }
        serialRegistrationClock = SerialRegistrationClockOwner(store, clock)
    }

    internal fun bindLocalDisplayDelivery(store: AtomicMasterStore, database: MasterRoomDatabase,
        owner: RoomLocalDisplayDeliveryOwner) {
        ensureBody()
        val actual = writer ?: unavailable()
        check(actual.database === database && owner.store === store && owner.database === database &&
            store.scope == scope && actual.principal.scope == scope)
        val existing = localDisplayOwner
        check(existing == null || existing === owner)
        localDisplayOwner = owner
    }

    internal fun bindLocalDisplayRpcAudience(audience: RoomLocalDisplayRpcAudience) {
        ensureBody()
        val actual = writer ?: denyLocalDisplay()
        val owner = localDisplayOwner ?: denyLocalDisplay()
        if (localDisplayRpcAudience != null || !audience.belongsTo(actual.database, actual.principal) ||
            owner.database !== actual.database || owner.history.originalScope != actual.principal.scope)
            denyLocalDisplay()
        localDisplayRpcAudience = audience
        localDisplayPrepared = true
        localDisplayUsed = true
        if (!owner.current() || !audience.current()) denyLocalDisplay()
    }

    private fun displayBelongsTo(owner: RoomLocalDisplayDeliveryOwner, actual: WriterOwner): Boolean =
        owner.belongsTo(actual.database, actual.principal) || localDisplayRpcAudience?.let {
            owner.database === actual.database && it.belongsTo(actual.database, actual.principal)
        } == true

    private fun displayCurrent(owner: RoomLocalDisplayDeliveryOwner): Boolean =
        owner.current() && (localDisplayRpcAudience?.current() ?: true)

    internal fun localDisplayDeliveryAccess(): MasterLocalDisplayDeliveryAccess? {
        ensureBody()
        val actual = writer ?: return null
        val owner = localDisplayOwner ?: return null
        if (localAuthorization == null || !displayBelongsTo(owner, actual)) return null
        if (!displayCurrent(owner)) {
            if (localDisplayReadOwner != null) denyLocalDisplay()
            return null
        }
        localDisplayPrepared = true
        return localDisplayAccess ?: MasterLocalDisplayDeliveryAccess(this, owner).also { localDisplayAccess = it }
    }

    /** The concrete registered reader owns this entire projection; absence cannot fall back. */
    internal fun enterLocalDisplayRead(reader: MasterLocalDisplayReadHandler) {
        val access = localDisplayDeliveryAccess() ?: denyLocalDisplay()
        check(access.owner.reader === reader && localDisplayReadOwner == null)
        localDisplayReadOwner = access.owner
    }

    /** Preparation samples support, but only actual current admission relies on it. Earlier
     * identity/conflict/permission/recovery refusals must not become source refusals at return. */
    internal fun armLocalDisplaySupport() {
        ensureBody()
        if (!localDisplayPrepared) return
        localDisplayUsed = true
        if (localDisplayOwner?.let(::displayCurrent) != true) denyLocalDisplay()
    }

    internal suspend fun consumeLocalDisplayIntent(owner: RoomLocalDisplayDeliveryOwner,
        operationId: OperationId, ordinal: Int, expectedBody: StoredBytes) {
        try {
            requireLocalDisplayBody(owner)
            if (localDisplayBusy || localDisplayIntentReads >= MASTER_LOCAL_DISPLAY_MAX_INTENTS) unavailable()
            localDisplayIntentReads++
            localDisplayBusy = true
            requireMasterLocalDisplayIntent(dao, scope, operationId, ordinal, expectedBody) {
                requireLocalDisplayBody(owner)
            }
            requireLocalDisplayBody(owner)
        } catch (cancelled: CancellationException) {
            if (cancellation == null) cancellation = cancelled
            throw cancelled
        } catch (_: MasterLocalDisplayDeliveryUnavailable) {
            denyLocalDisplay()
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            deny()
        } catch (_: Exception) {
            unavailable()
        } finally { localDisplayBusy = false }
    }

    private suspend fun requireLocalDisplayBody(owner: RoomLocalDisplayDeliveryOwner) {
        ensureBody()
        val actual = writer ?: unavailable()
        if (localDisplayOwner !== owner || localDisplayReadOwner !== owner || localAuthorization == null ||
            !displayBelongsTo(owner, actual) || currentCoroutineContext() != actual.coroutineContext ||
            !actual.connection.inTransaction()) unavailable()
        if (!displayCurrent(owner)) denyLocalDisplay()
    }

    private fun requireLocalDisplayBeforeReturn() {
        if (localDisplayUsed && localDisplayOwner?.let(::displayCurrent) != true) denyLocalDisplay()
    }

    private fun requireLocalDisplayFinalState() {
        if (localDisplayUsed && (localDisplayOwner?.stateCurrent() != true ||
            localDisplayRpcAudience?.stateCurrent() == false)) denyLocalDisplay()
    }

    private fun denyLocalDisplay(): Nothing {
        localDisplayDenied = true
        throwIfFailed()
        masterLocalDisplayUnavailable()
    }

    internal fun bindNativeStock(store: AtomicMasterStore, frame: RoomRuntimeHistoryFrame, codec: StockCanonicalProjectionV2) {
        ensureBody()
        check(writer == null && nativeOriginalFrame === frame && stockLoan == null && store.scope == scope)
        val loan = StockSqlLoan(store, scope, DomainId.random(), frame.connection, frame.coroutineContext)
        stockLoan = loan; stockCodec = codec
        stockAccess = StockRelationalAccess(loan, codec, checkoutStateSource = null, recordedPaymentStockSource = { original, producers, interactiveStart ->
            check(interactiveStart == null)
            frame.recordedNativePaymentStock(this, original, producers)
        })
    }

    internal fun bindNativeRecordedPaymentStart(start: RetainedCommandEvidence) {
        ensureBody()
        check(nativeOriginalFrame != null && writer == null)
        stockAccess?.bindNativeRecordedPaymentStart(start)
    }

    override suspend fun stockRelationalAccess(): StockRelationalAccess {
        ensureBody()
        // Only the kernel-installed loan is admitted. Its actual rows/claims/originals and
        // fixed ranges are traced, and incomplete page traversal forbids trace finalization.
        if (physicalAuthorization != null) { physicalTrace?.fail(); unavailable() }
        val access = stockAccess ?: unavailable()
        access.loan.requireBody()
        return access
    }

    internal suspend fun <T> withLiteralRevalidationBatch(use: suspend () -> T): T {
        ensureBody()
        val access = stockAccess ?: return use()
        return access.originals.withLiteralRevalidationBatch(use)
    }

    /** The kernel confines checkout reads to the relevant retail payment phase. */
    internal fun bindCheckoutRead(selected: CheckoutReadScope) {
        ensureBody()
        check(checkoutRead == null)
        checkoutRead = selected
    }

    internal suspend fun bindStockPlanCheckpoint() {
        ensureBody()
        val access = stockAccess ?: return
        val selected = writer?.historyFrame?.checkoutState(this) ?: return
        access.bindPlanCheckpoint(selected)
    }

    internal suspend fun bindDirectReceivingStockPlan(operationId: OperationId) {
        ensureBody()
        stockAccess?.bindDirectReceivingPlan(operationId)
    }

    internal suspend fun bindDirectCollectionStockPlan(operationId: OperationId) {
        ensureBody()
        stockAccess?.bindDirectCollectionPlan(operationId)
    }

    internal suspend fun bindStockPreparationCheckpoint(retailReturn: Boolean = false, retailReturnIssueCut: Boolean = false) {
        ensureBody()
        val access = stockAccess ?: return
        val selected = writer?.historyFrame?.checkoutState(this) ?: return
        access.bindPreparationCheckpoint(selected, retailReturn, retailReturnIssueCut)
    }

    internal suspend fun bindCashierRecordedPaymentRead() {
        ensureBody()
        stockAccess?.bindCashierRecordedPaymentRead()
    }

    internal suspend fun bindAcceptedReturnPaymentRead(actor: DomainId) {
        ensureBody()
        stockAccess?.bindAcceptedReturnPaymentRead(actor)
    }

    internal suspend fun <T> withBatchReadSelectionCut(
        selectedCheckoutRead: CheckoutReadScope?,
        cashierRecordedPayment: Boolean,
        acceptedReturnActor: DomainId?,
        block: suspend () -> T,
    ): T {
        ensureBody()
        check(checkoutRead == null)
        if (selectedCheckoutRead != null) bindCheckoutRead(selectedCheckoutRead)
        if (cashierRecordedPayment) bindCashierRecordedPaymentRead()
        if (acceptedReturnActor != null) bindAcceptedReturnPaymentRead(acceptedReturnActor)
        return try {
            block()
        } finally {
            checkoutRead = null
            stockAccess?.clearBatchReadSelectionCuts()
        }
    }

    internal suspend fun bindNativeRetailCaptureCheckpoint(frame: RoomRuntimeHistoryFrame) {
        bindNativeOriginalCaptureCheckpoint(frame, NativeOriginalDomain.RETAIL_PAYMENT_V3)
    }

    internal suspend fun bindNativeOriginalCaptureCheckpoint(frame: RoomRuntimeHistoryFrame, domain: NativeOriginalDomain) {
        ensureBody()
        check(writer == null && nativeOriginalFrame === frame && businessPointCheckpoint == null)
        val state = frame.nativeOriginalCaptureState(this, domain)
        businessPointCheckpoint = state
        // Rooted owners only: native Capture's stock rows, claims, originals and supported
        // complete ranges prove against this SAME empty-capture cut instead of a raw census.
        if (rootedBusinessReads()) stockAccess?.bindCommitPhaseCheckpoint(state)
    }

    internal suspend fun bindBusinessPointCheckpoint() {
        ensureBody()
        // Root authentication is in addition to the same actual trace. Physical
        // publication still retains and invalidates every observed live dependency.
        check(businessPointCheckpoint == null)
        businessPointCheckpoint = writer?.historyFrame?.checkoutState(this)
    }

    internal suspend fun bindRecordedInteractiveRetailStart(start: PhysicalRecordingCommittedStart) {
        ensureBody()
        check(physicalTrace != null && writer != null && nativeOriginalFrame == null)
        when (start.startKind) {
            PhysicalRecordingStartKind.PAYMENT -> check(checkoutRead == CheckoutReadScope.STOCK_RESERVATION)
            PhysicalRecordingStartKind.REFUND -> check(checkoutRead == null)
        }
        stockAccess?.bindRecordedInteractiveRetailStart(start)
    }

    internal suspend fun finishPreparationCheckpoints(commitPhase: Boolean = false) {
        ensureBody()
        stockAccess?.finishPreparationCheckpoint()
        stockAccess?.finishCommitPhaseCheckpoint()
        val prepared = businessPointCheckpoint
        prepared?.requireCut()
        businessPointCheckpoint = null
        // Exhaustive owners keep their original behavior: later reads are unproved DATA there.
        // A rooted owner keeps proving later commit-phase reads against the same unmutated
        // parent root. Without a bound state it keeps refusing (requireRootedFallbackAbsent).
        if (!commitPhase || prepared == null || !rootedBusinessReads()) return
        check(commitPhaseCheckpoint == null)
        val frame = writer?.historyFrame ?: return
        val guarded = prepared.guarded { frame.requireBusinessParentUnmutated(this) }
        guarded.requireCut()
        commitPhaseCheckpoint = guarded
        stockAccess?.bindCommitPhaseCheckpoint(guarded)
    }

    /** End of a rooted commit phase: before the first business write. The parent root then no
     * longer describes this frame, so any later unproved business read refuses again. */
    internal suspend fun finishCommitPhaseProof() {
        ensureBody()
        val retained = commitPhaseCheckpoint ?: return
        retained.requireCut()
        commitPhaseCheckpoint = null
        stockAccess?.finishCommitPhaseCheckpoint()
    }

    private fun pointProof(): RuntimeHistoryCheckoutState? = businessPointCheckpoint ?: commitPhaseCheckpoint

    /** Held financial witness observation for this one CASE writer; grants nothing. */
    internal fun bindReturnEntitlementWitness() {
        ensureBody()
        check(writer != null && !returnEntitlementWitness)
        returnEntitlementWitness = true
    }

    override suspend fun returnEntitlementWitnessHeld(): Boolean {
        ensureBody()
        // Detached DAO readers and native-original mirrors never observe or write the witness.
        return returnEntitlementWitness && writer != null
    }

    internal fun bindReturnEntitlementWitnessReplay() {
        ensureBody()
        check(writer != null && !returnEntitlementWitnessReplay)
        returnEntitlementWitnessReplay = true
    }

    override suspend fun returnEntitlementWitnessReplayHeld(): Boolean {
        ensureBody()
        return returnEntitlementWitnessReplay && writer != null
    }

    override suspend fun reportReturnEntitlementWalk(line: String) {
        // Held diagnostics only, writer views only; the bound switches are reported, never consulted.
        if (writer != null && retainedOriginalReadProfileEnabled())
            reportRetainedOriginalReadProfile("$line witness=$returnEntitlementWitness replay=$returnEntitlementWitnessReplay")
    }

    internal fun bindStockCommand(context: CommandContext) {
        ensureBody()
        stockLoan?.let { loan ->
            check(context.scope == scope && loan.commandContext == null && loan.readCapture == null)
            loan.commandContext = context
        }
    }
    internal suspend fun validateStockReadEvidence(plan: ProposedOutcome.Apply) {
        ensureBody()
        val access = stockAccess
        if (access == null) check(plan.changes.none { it.key.kind == StockReadEvidenceV1.KIND })
        else access.validateReadEvidence(plan)
    }

    internal suspend fun originalForKernel(operationId: OperationId): RetainedOriginalV2? =
        tracedRetainedRead(operationId) {
            val access = stockAccess
            if (access == null) retainedCommand(operationId)?.let { RetainedOriginalV2.Legacy(it) }
            else access.originals.read(operationId).also { ensureBody() }
        }

    /** Kernel execute-idempotency and lookup read: preserves full literal/fragment checks and
     * compares the selected pair or proved both-absent result against the admitted native frame's
     * settled checkpoint root (including when no stock codec is installed and in POLICY_HELD). */
    internal suspend fun settledOriginalForKernel(operationId: OperationId): RetainedOriginalV2? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            val frame = writer?.historyFrame
            val access = stockAccess
            val original = if (access == null) retainedCommand(operationId)?.let { RetainedOriginalV2.Legacy(it) }
            else access.readKernelOriginal(operationId) {
                pointProof() ?: frame?.checkoutState(this)
            }.also { ensureBody() }
            if (frame != null) {
                try {
                    frame.verifySettledRetainedOriginal(this, operationId, original)
                } catch (cancelled: CancellationException) {
                    if (cancellation == null) cancellation = cancelled
                    throw cancelled
                } catch (_: Exception) {
                    unavailable()
                }
            }
            original
        }

    /** Legacy RPC-lookup companion using the same settled checkpoint root verification without
     * altering ordinary [retainedCommand] callers. */
    internal suspend fun settledRetainedCommand(operationId: OperationId): RetainedCommandEvidence? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            val frame = writer?.historyFrame
            val evidence = retainedCommand(operationId)
            if (frame != null) {
                try {
                    frame.verifySettledRetainedOriginal(this, operationId, evidence?.let { RetainedOriginalV2.Legacy(it) })
                } catch (cancelled: CancellationException) {
                    if (cancellation == null) cancellation = cancelled
                    throw cancelled
                } catch (_: Exception) {
                    unavailable()
                }
            }
            evidence
        }

    internal fun ownedBy(database: MasterRoomDatabase, principal: LocalEmployeePrincipal): Boolean {
        ensureBody()
        val owner = writer ?: return false
        return owner.database === database && owner.principal === principal
    }

    internal suspend fun settledReservationAggregate(key: AggregateKey): StoredAggregate? =
        tracedRead(PhysicalReadDependency.Aggregate(key)) {
            check(key.kind == ReservedOperations.KIND)
            val frame = writer?.historyFrame
            // A rooted owner accepts the SAME settled-root reservation verification as this
            // point's proof instead of refusing before it can run. Without a writer frame it
            // still refuses. Exhaustive owners keep the original read-then-verify order.
            var verified = false
            val settled: (suspend (StoredAggregate?) -> Unit)? = if (frame != null && rootedBusinessReads()) { selected ->
                frame.verifySettledReservationAggregate(this, key, selected)
                verified = true
            } else null
            val row = tracedPointRead { trace -> pointAggregate(key, trace, settled) }
            if (!verified) frame?.verifySettledReservationAggregate(this, key, row)
            row
        }

    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = tracedPointRead { trace -> pointAggregate(key, trace, null) }

    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = tracedPointRead { trace ->
        requireProtocolName(kind)
        require(ids.size <= MAX_CURRENT_POINT_BATCH) { "Aggregate batch exceeds supported bounds" }
        if (ids.isEmpty()) return@tracedPointRead emptyMap()
        val uniqueIds = ids.distinct()
        val rows = readCurrentAggregates(dao, scope, kind, uniqueIds, ::ensureBody)
        for (id in uniqueIds) {
            val key = AggregateKey(kind, id)
            val row = rows[id]
            val proved = stockAccess?.verifyCurrentAggregate(key, row) == true ||
                pointProof()?.let { it.requireAggregate(key, row); true } == true
            if (!proved) requireRootedFallbackAbsent()
            (writer?.historyFrame ?: nativeOriginalFrame)?.recordAggregate(key, row)
            stockLoan?.readCapture?.aggregate(key, row)
            if (proved) trace?.addAggregatePoint(key, row) else trace?.add(PhysicalReadDependency.Aggregate(key))
        }
        rows
    }

    /** [rootedProof] is only supplied on a rooted owner and runs only when no bound state proved
     * the row; it then is this point's proof. Otherwise an unproved rooted read refuses. */
    private suspend fun pointAggregate(key: AggregateKey, trace: PhysicalInstructionReadTrace?,
        rootedProof: (suspend (StoredAggregate?) -> Unit)?): StoredAggregate? {
        val row = readCurrentAggregate(dao, scope, key, ::ensureBody)
        val proved = stockAccess?.verifyCurrentAggregate(key, row) == true ||
            pointProof()?.let { it.requireAggregate(key, row); true } == true ||
            rootedProof?.let { it(row); true } == true
        if (!proved) requireRootedFallbackAbsent()
        (writer?.historyFrame ?: nativeOriginalFrame)?.recordAggregate(key,row)
        stockLoan?.readCapture?.aggregate(key, row)
        if (proved) trace?.addAggregatePoint(key, row) else trace?.add(PhysicalReadDependency.Aggregate(key))
        return row
    }

    override suspend fun retailCustomerReceiptEventMembership(saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator>? =
        tracedRead(PhysicalReadDependency.Range(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND)) {
            // Preserve the physical range dependency. Only selected points become ordinary
            // row observations; historical receipt producers still verify the complete BEFORE
            // membership independently, including all old retained census dependencies.
            val owner = writer ?: return@tracedRead null
            val frame = owner.historyFrame ?: return@tracedRead null
            val context = currentCoroutineContext()
            context.ensureActive()
            check(context == owner.coroutineContext && owner.principal.scope == scope && owner.connection.inTransaction())
            frame.retailCustomerReceiptEventMembership(this, saleId).also { ensureBody() }
        }

    override suspend fun originalNativeBusinessPublications(): NativeCompanyBusinessPublicationSnapshot? {
        ensureBody()
        // Detached DAO readers and native-original mirrors cannot create this employee
        // command observation. Only the actual borrowed writer has a registered frame.
        val owner = writer ?: return null
        val frame = owner.historyFrame ?: return null
        val actual = currentCoroutineContext()
        actual.ensureActive()
        check(owner.principal.scope == scope && actual == owner.coroutineContext)
        return frame.originalBusinessPublications(this, actual)
    }

    override suspend fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? {
        ensureBody()
        val actual = writer ?: return null
        val bound = serialRegistrationClock ?: return null
        // A detached view, native-original mirror or unbound authorization source cannot
        // obtain even the serial-specific observation. Action authorization remains separate.
        if (localAuthorization == null) return null
        val context = currentCoroutineContext()
        context.ensureActive()
        check(context == actual.coroutineContext && actual.principal.scope == scope &&
            bound.store.scope == scope && actual.connection.inTransaction())
        val qualified = (bound.clock as? SerialRegistrationMasterClock)?.qualifiedSerialRegistrationTime()
        ensureBody()
        return qualified
    }

    override suspend fun claim(key: ClaimKey): DomainId? = tracedPointRead { trace ->
        val owner = readCurrentClaim(dao, scope, key, ::ensureBody)
        val proved = stockAccess?.verifyCurrentClaim(key, owner) == true ||
            pointProof()?.let { it.requireClaim(key, owner); true } == true
        if (!proved) requireRootedFallbackAbsent()
        (writer?.historyFrame ?: nativeOriginalFrame)?.recordClaim(key,owner)
        stockLoan?.readCapture?.append(StreamedSourceObservationV2.Claim(key, owner))
        if (proved) trace?.addClaimPoint(key, owner) else trace?.add(PhysicalReadDependency.Claim(key))
        owner
    }

    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = tracedPointRead { trace ->
        requireProtocolName(namespace)
        require(keys.size <= MAX_CURRENT_POINT_BATCH) { "Claim batch exceeds supported bounds" }
        if (keys.isEmpty()) return@tracedPointRead emptyMap()
        val uniqueKeys = keys.distinct()
        val owners = readCurrentClaims(dao, scope, namespace, uniqueKeys, ::ensureBody)
        for (rawKey in uniqueKeys) {
            val key = ClaimKey(namespace, rawKey)
            val owner = owners[rawKey]
            val proved = stockAccess?.verifyCurrentClaim(key, owner) == true ||
                pointProof()?.let { it.requireClaim(key, owner); true } == true
            if (!proved) requireRootedFallbackAbsent()
            (writer?.historyFrame ?: nativeOriginalFrame)?.recordClaim(key, owner)
            stockLoan?.readCapture?.append(StreamedSourceObservationV2.Claim(key, owner))
            if (proved) trace?.addClaimPoint(key, owner) else trace?.add(PhysicalReadDependency.Claim(key))
        }
        owners
    }

    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage = tracedRead(PhysicalReadDependency.Range(kind)) {
        requireProtocolName(kind)
        require(limit in 1..100) { "Aggregate key page exceeds supported bounds" }
        ensureBody()
        if (kind in StockRelationalKindsV2.all) physicalTrace?.stockKeysStart(kind, after)
        val rows = dao.aggregateKeys(scope.storageKey(), kind, after?.value, limit + 1)
        ensureBody()
        check(rows.size <= limit + 1)
        val ids = rows.map { DomainId(checkNotNull(it.boundedId) { "Current stored key unavailable" }) }
        check(ids.zipWithNext().all { (a, b) -> a.value < b.value })
        check(after == null || ids.all { it.value > after.value })
        val selected = ids.take(limit)
        val next = if (ids.size > limit) selected.last() else null
        val page = AggregateKeyPage(selected.map { AggregateKey(kind, it) }, next)
        if (stockAccess?.verifyCurrentAggregateKeys(kind, after, limit, page) != true) {
            val checkpoint = pointProof()
            if (checkpoint != null) checkpoint.requireAggregateKeys(kind, after, limit, page)
            else requireRootedFallbackAbsent()
        }
        if (kind in StockRelationalKindsV2.all) physicalTrace?.stockKeysEnd(kind, next)
        page
    }

    override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage = nonPhysicalOwnedRead {
        readCurrentClaimKeys(dao, scope, namespace, prefix, after, limit, ::ensureBody).also {
            if (stockAccess?.verifyCurrentClaimKeys(namespace, prefix, after, limit, it) != true) {
                val checkpoint = pointProof()
                if (checkpoint != null) checkpoint.requireClaimKeys(namespace, prefix, after, limit, it)
                else requireRootedFallbackAbsent()
            }
        }
    }

    internal suspend fun handoffRecipients(orderId: DomainId, after: DomainId?, limit: Int): LocalHandoffRecipientPage = nonPhysicalOwnedRead {
        checkNotNull(localAuthorization).handoffRecipients(orderId, after, limit)
    }
    internal suspend fun handoffRecipient(orderId: DomainId, recipientId: DomainId): LocalHandoffRecipient? = nonPhysicalOwnedRead {
        checkNotNull(localAuthorization).handoffRecipient(orderId, recipientId)
    }
    internal suspend fun handoffInboxTarget(): DomainId? = nonPhysicalOwnedRead {
        checkNotNull(localAuthorization).handoffInboxTarget()
    }
    internal suspend fun issueHandoffCursor(phase: String, after: String?): String = nonPhysicalOwnedRead {
        checkNotNull(localAuthorization).issueHandoffCursor(phase, after)
    }
    internal suspend fun resumeHandoffCursor(phase: String, handle: String): LocalHandoffCursorPosition? = nonPhysicalOwnedRead {
        checkNotNull(localAuthorization).resumeHandoffCursor(phase, handle)
    }
    /** R2 is nonphysical. Never silently add an untracked range/protected dependency to B4. */
    private suspend fun <T> nonPhysicalOwnedRead(read: suspend () -> T): T = try {
        ensureBody()
        if (writer == null || localAuthorization == null || physicalTrace != null || physicalAuthorization != null) {
            physicalTrace?.fail(); unavailable()
        }
        read().also { ensureBody() }
    } catch (cancelled: CancellationException) {
        if (cancellation == null) cancellation = cancelled
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) { deny() }
    catch (_: Exception) { unavailable() }

    override suspend fun financialOriginalSources(operationId: OperationId): RuntimeHistoricalFinancialSources? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            writer?.historyFrame?.financialOriginalSources(this, operationId)
        }

    override suspend fun cashConfigurationOriginalSources(operationId: OperationId): RuntimeHistoricalCashConfigurationSources? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            writer?.historyFrame?.cashConfigurationOriginalSources(this, operationId)
        }

    override suspend fun hasOriginalPurchaseApprovalDeadline(operationId: OperationId, deadline: UtcInstant): Boolean =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            writer?.historyFrame?.hasOriginalPurchaseApprovalDeadline(this, operationId, deadline) == true
        }

    override suspend fun <T> withLegacyBusinessSources(rootOperationId: OperationId,
        use: suspend (RuntimeLegacyBusinessSourceGraph) -> T): T? = tracedRead(PhysicalReadDependency.Retained(rootOperationId)) {
        writer?.historyFrame?.withLegacyBusinessSources(this, rootOperationId, use)
    }

    override suspend fun <T> withCurrentLegacyBusinessSources(key: AggregateKey,
        use: suspend (RuntimeCurrentLegacyBusinessSources) -> T): T? = tracedRead(PhysicalReadDependency.Aggregate(key)) {
        writer?.historyFrame?.withCurrentLegacyBusinessSources(this, key, use)
    }

    override suspend fun foodCheckRejectedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodCheckRejectedSources? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            // Only this admitted native writer can originate the immutable BEFORE projection.
            // A non-native/legacy read has no source proof, not a successful empty cut.
            writer?.historyFrame?.foodCheckRejectedOriginalSources(this, operationId)
        }

    override suspend fun foodTableAssignmentRejectedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodTableAssignmentRejectedSources? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            // Only the exact native frame can supply the original BEFORE literals;
            // absent native custody is unavailable, not a substitute current-order read.
            writer?.historyFrame?.foodTableAssignmentRejectedOriginalSources(this, operationId)
        }

    override suspend fun foodPaymentAlreadyAppliedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodPaymentAlreadyAppliedSources? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            // Only the actual unmutated native frame can select the refused operation's
            // original observations; retained ancestry or current rows cannot replace them.
            writer?.historyFrame?.foodPaymentAlreadyAppliedOriginalSources(this, operationId)
        }

    override suspend fun foodPaymentValueMismatchOriginalSources(operationId: OperationId): RuntimeHistoricalFoodPaymentValueMismatchSources? =
        tracedRead(PhysicalReadDependency.Retained(operationId)) {
            // Only the actual unmutated native frame can select the refused operation's
            // original observations; retained ancestry or current rows cannot replace them.
            writer?.historyFrame?.foodPaymentValueMismatchOriginalSources(this, operationId)
        }

    override suspend fun savedOriginalSetup(): SavedOriginalSetupV1? = nonPhysicalOwnedRead {
        val owner = writer?.database?.runtimeHistoryOwner ?: return@nonPhysicalOwnedRead null
        if (owner.originalScope != scope || owner.compositionProfile.mode !=
            com.ukkera.pos.security.LocalSetupCompositionMode.LIVE) return@nonPhysicalOwnedRead null
        val record = owner.originalRecord.record
        val receipt = record.receipt ?: return@nonPhysicalOwnedRead null
        val definition = record.definition ?: return@nonPhysicalOwnedRead null
        val coordinates = receipt.core.allocation.coordinates
        check(coordinates.scope == scope)
        check(definition.definitionDigest == receipt.core.definitionDigest) {
            "Saved original definition/receipt identity diverged"
        }
        SavedOriginalSetupV1(
            scope = scope,
            installationId = coordinates.installationId,
            assignmentId = coordinates.assignmentId,
            deviceId = coordinates.deviceId,
            firstActorId = coordinates.firstActorId,
            originalRequestId = receipt.core.originalRequestId,
            issuedAttemptId = receipt.core.issuedAttemptId,
            attemptSequence = receipt.core.attemptSequence,
            definitionDigest = receipt.core.definitionDigest,
            genesisDigest = receipt.genesis,
            receiptDigest = receipt.digest,
            installationAuthorityEpoch = receipt.core.authorityEpoch,
            currentAuthorityEpoch = owner.originalAuthority.epoch,
            installedAt = UtcInstant(kotlin.time.Instant.fromEpochMilliseconds(
                receipt.core.installedAtOsUtcEpochMillis)),
            nativeSettlement = record.pending == null && record.issuerAcknowledgement != null &&
                record.parent != null && record.firstChild != null,
        )
    }

    override suspend fun committedOperationsRecordedAt(operationIds: List<OperationId>): Map<OperationId, UtcInstant> {
        ensureBody()
        if (physicalTrace != null) { physicalTrace.fail(); unavailable() }
        if (operationIds.isEmpty()) return emptyMap()
        val out = LinkedHashMap<OperationId, UtcInstant>(operationIds.size)
        return try {
            for (chunk in operationIds.distinct().chunked(200)) {
                val rows = dao.committedOperationTimestamps(scope.storageKey(), chunk.map { it.value })
                ensureBody()
                for (row in rows) {
                    out[OperationId(row.operationId)] = UtcInstant.parseCanonical(row.committedAt)
                }
            }
            out
        } catch (cancelled: CancellationException) {
            if (cancellation == null) cancellation = cancelled
            throw cancelled
        } catch (_: Exception) {
            unavailable()
        }
    }

    override suspend fun firstCommittedCommandResultForDocument(
        commands: Set<String>,
        documentId: DomainId,
        requiredMarker: String?,
        predicate: (CommittedCommandResultEvidence) -> Boolean,
    ): CommittedCommandResultEvidence? {
        ensureBody()
        if (physicalTrace != null) { physicalTrace.fail(); unavailable() }
        if (commands.isEmpty()) return null
        val sortedCommands = commands.onEach(::requireProtocolName).sorted()
        val documentIdBytes = documentId.value.encodeToByteArray()
        val markerBytes = (requiredMarker ?: "").encodeToByteArray()
        val pageSize = 64
        var afterSequence = Long.MIN_VALUE
        try {
            while (true) {
                val rows = dao.committedCommandResultsForDocument(
                    scope.storageKey(),
                    sortedCommands,
                    afterSequence,
                    documentIdBytes,
                    markerBytes,
                    pageSize,
                )
                ensureBody()
                for (row in rows) {
                    val ev = CommittedCommandResultEvidence(
                        result = StoredBytes(row.result),
                        committedAt = UtcInstant.parseCanonical(row.committedAt),
                    )
                    if (predicate(ev)) return ev
                }
                if (rows.size < pageSize) return null
                afterSequence = rows.last().sequence
            }
        } catch (cancelled: CancellationException) {
            if (cancellation == null) cancellation = cancelled
            throw cancelled
        } catch (_: Exception) {
            unavailable()
        }
    }

    override suspend fun scanCommittedCommandResults(
        commands: Set<String>,
        onResult: (CommittedCommandResultEvidence) -> Unit,
    ): Boolean {
        ensureBody()
        if (physicalTrace != null) { physicalTrace.fail(); unavailable() }
        if (commands.isEmpty()) return true
        val sortedCommands = commands.onEach(::requireProtocolName).sorted()
        val pageSize = 128
        var afterEpoch = Long.MIN_VALUE
        var afterSequence = Long.MIN_VALUE
        try {
            while (true) {
                val rows = dao.committedCommandResultsPage(
                    scope.storageKey(),
                    sortedCommands,
                    afterEpoch,
                    afterSequence,
                    pageSize,
                )
                ensureBody()
                for (row in rows) {
                    onResult(
                        CommittedCommandResultEvidence(
                            result = StoredBytes(row.result),
                            committedAt = UtcInstant.parseCanonical(row.committedAt),
                        ),
                    )
                }
                if (rows.size < pageSize) return true
                val last = rows.last()
                afterEpoch = last.epoch
                afterSequence = last.sequence
            }
        } catch (cancelled: CancellationException) {
            if (cancellation == null) cancellation = cancelled
            throw cancelled
        } catch (_: Exception) {
            unavailable()
        }
    }

    override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = tracedRetainedRead(operationId) {
        val operationMetadata = retainedRead { dao.retainedOperationMetadata(scope.storageKey(), operationId.value) }
        val journalMetadata = retainedRead { dao.retainedJournalMetadata(scope.storageKey(), operationId.value) }
        if (operationMetadata == null && journalMetadata == null) {
            if (stockAccess?.verifyCurrentRetainedPair(operationId, null, null) != true) {
                val checkpoint = pointProof()
                if (checkpoint != null) checkpoint.requireRetainedOriginal(operationId, null, null)
                else requireRootedFallbackAbsent()
            }
            return@tracedRetainedRead null
        }
        if (operationMetadata == null || journalMetadata == null) {
            retainedCommandUnavailable(RetainedCommandIssue.INCOMPLETE_PAIR)
        }
        if (!operationMetadata.storageValid || operationMetadata.byteCount !in 0L..MAX_STORED_BYTES.toLong() ||
            !journalMetadata.storageValid || journalMetadata.byteCount !in 0L..MAX_RETAINED_ENVELOPE_BYTES.toLong()) {
            retainedCommandUnavailable(RetainedCommandIssue.INVALID_STORAGE)
        }
        // Both members were checked before either BLOB is hydrated. All queries
        // borrow the caller's same IMMEDIATE transaction; no new read transaction.
        val operation = retainedRead { dao.operation(scope.storageKey(), operationId.value) }
        val journal = retainedRead { dao.retainedJournal(scope.storageKey(), operationId.value) }
        // A disappearing pair is not the original both-absent observation.
        if (operation == null || journal == null) retainedCommandUnavailable(RetainedCommandIssue.INCOMPLETE_PAIR)
        if (stockAccess?.verifyCurrentRetainedPair(operationId, operation, journal) != true) {
            val checkpoint = pointProof()
            if (checkpoint != null) checkpoint.requireRetainedOriginal(operationId, operation, journal)
            else requireRootedFallbackAbsent()
        }
        decodeRetainedCommand(scope, operationId, operation, journal)
    }

    /** Retained-operation lookup whose trace effect depends on the authenticated result.
     * An absent operation is a footprint dependency (a later commit under that id must
     * invalidate). A present, fully decoded and pair-checked retained operation is
     * immutable history: operation_result is keyed by (scope, operationId), uses an
     * aborting insert and is never deleted, so no later business write can commit under
     * that id. It is classified with [PhysicalInstructionReadTrace.addPresentRetained]
     * and does not enter the footprint. A failed read still fails the whole trace. */
    private suspend fun <T : Any> tracedRetainedRead(operationId: OperationId, read: suspend () -> T?): T? {
        return try {
            ensureBody()
            nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
            physicalTrace?.requireRecording()
            read().also { value ->
                nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
                physicalTrace?.let { trace ->
                    if (value == null) trace.add(PhysicalReadDependency.Retained(operationId))
                    else trace.addPresentRetained(operationId)
                }
            }
        } catch (failure: Throwable) { physicalTrace?.fail(); throw failure }
    }

    /** Business point read whose trace effect depends on the authenticated result: see
     * [PhysicalInstructionReadTrace.addAggregatePoint]. Absent and updateable reads remain
     * dependencies; history recording and read capture are unchanged. Failure fails the trace. */
    private suspend fun <T> tracedPointRead(read: suspend (PhysicalInstructionReadTrace?) -> T): T {
        return try {
            ensureBody()
            nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
            val trace = physicalTrace
            trace?.requireRecording()
            read(trace).also {
                nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
            }
        } catch (failure: Throwable) { physicalTrace?.fail(); throw failure }
    }

    private suspend fun <T> tracedRead(dependency: PhysicalReadDependency, read: suspend () -> T): T {
        return try {
            ensureBody()
            nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext())
            physicalTrace?.add(dependency) // Before even an absent read; never truncate a footprint.
            read().also { nativeOriginalFrame?.requireNativeOriginalBody(this, currentCoroutineContext()) }
        } catch (failure: Throwable) { physicalTrace?.fail(); throw failure }
    }

    internal fun attachPhysicalAuthorization(registry: PhysicalInstructionPublicationRegistry,
        binding: PhysicalInstructionNativeBinding, resources: Set<RecoveryResourceKey>, businessDeadlineExclusive: UtcInstant?) {
        ensureBody()
        val owner = writer ?: unavailable()
        if (physicalAuthorization != null || actionApproval != null || localAuthorization == null ||
            !binding.origin.matches(owner.principal) || binding.scope != scope || binding.denial.denied) throw PhysicalRecordingFinalDenied()
        val dependencies = (physicalTrace ?: throw PhysicalRecordingFinalDenied()).freeze(resources)
        physicalAuthorization = PhysicalInstructionAuthorizationFrame(registry, binding, dependencies, businessDeadlineExclusive)
    }

    internal suspend fun currentLocalAuthorization(
        source: RoomCurrentLocalAuthorizationSource,
        principal: AuthenticatedPrincipal,
        initialRead: RoomLocalAccessPrincipalVerifier.ReadVerification? = null,
    ): AuthorizationSnapshot = try {
        ensureBody()
        val owner = writer ?: unavailable()
        // Bind the selected immutable principal from the kernel, not the first caller's choice.
        if (principal !== owner.principal) unavailable()
        val selected = owner.principal
        if (selected.scope != scope || selected.authenticationPurpose != AuthenticationPurpose.INTERACTIVE) deny()
        val existing = localAuthorization
        if (existing != null && (initialRead != null || !existing.belongsTo(source, principal))) unavailable()
        val binding = existing ?: source.bind(owner.database, owner.connection, selected, owner.coroutineContext).also {
            // Attach before the first suspension so even a caught/reentrant read retains poison.
            localAuthorization = it
        }
        val facts = initialRead?.takeInitialCommandFacts(owner.connection, owner.historyFrame ?: unavailable(), source, selected)
        binding.current(facts)
    } catch (cancelled: CancellationException) {
        if (cancellation == null) cancellation = cancelled
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) {
        deny()
    } catch (_: Exception) {
        unavailable()
    }

    /** A capture is available only on this actual original writer/principal and its already
     * successful protected authorization binding. Native-original import has no such binding. */
    internal fun captureRuntimeCommandAuthorization(frame: RoomRuntimeHistoryFrame,
        principal: LocalEmployeePrincipal): RuntimeCommandAuthorizationSnapshotV1 = try {
        ensureBody()
        val owner = writer ?: unavailable()
        if (owner.historyFrame !== frame || owner.principal !== principal) unavailable()
        (localAuthorization ?: unavailable()).captureRuntimeCommandAuthorization()
    } catch (cancelled: CancellationException) {
        if (cancellation == null) cancellation = cancelled
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) {
        deny()
    } catch (_: Exception) {
        unavailable()
    }

    internal fun captureRuntimeApprovalUse(frame: RoomRuntimeHistoryFrame,
        principal: LocalEmployeePrincipal, applied: Boolean): RuntimeActionApprovalUseCapture {
        ensureBody()
        val owner = writer ?: unavailable()
        if (owner.historyFrame !== frame || owner.principal !== principal) unavailable()
        return (actionApproval ?: unavailable()).captureRuntimeApprovalUse(applied)
    }

    /** Only this actual writer/principal may bind the exact protected approval source. */
    internal suspend fun prepareActionApproval(
        source: RoomTransactionApprovalSource,
        principal: LocalEmployeePrincipal,
        approvalId: DomainId,
        requirement: AuthorizationRequirement,
    ): TransactionApprovalDecision = try {
        ensureBody()
        val owner = writer ?: unavailable()
        if (principal !== owner.principal || principal.scope != scope || requirement.scope != scope ||
            localAuthorization == null) unavailable()
        val previous = actionApproval
        if (previous != null && (!previous.belongsTo(source, principal) || actionApprovalId != approvalId ||
                actionApprovalRequirement != requirement)) unavailable()
        val binding = previous ?: source.bind(owner.database, owner.connection, principal,
            owner.coroutineContext, this, approvalId, requirement).also {
                // Attach before suspension; caught cancellation/storage failures cannot detach it.
                actionApproval = it
                actionApprovalId = approvalId
                actionApprovalRequirement = requirement
            }
        binding.prepare()
    } catch (cancelled: CancellationException) {
        if (cancellation == null) cancellation = cancelled
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) {
        deny()
    } catch (_: Exception) {
        unavailable()
    }

    internal suspend fun consumeActionApproval(
        source: RoomTransactionApprovalSource,
        permit: TransactionApprovalPermit,
    ): Boolean = try {
        ensureBody()
        val owner = writer ?: unavailable()
        val binding = actionApproval ?: unavailable()
        if (permit.owner !== binding || permit.approvalId != actionApprovalId ||
            !binding.belongsTo(source, owner.principal)) unavailable()
        binding.consume(permit)
    } catch (cancelled: CancellationException) {
        if (cancellation == null) cancellation = cancelled
        throw cancelled
    } catch (_: RoomCurrentLocalAuthorizationDenied) {
        deny()
    } catch (_: Exception) {
        unavailable()
    }

    /** Called on every NORMAL body return only. No arbitrary finalizer callback is accepted. */
    internal suspend fun prepareNormalReturn() {
        try {
            ensureBody()
            businessPointCheckpoint?.requireCut()
            businessPointCheckpoint = null
            commitPhaseCheckpoint = null
            stockAccess?.finishCommitPhaseCheckpoint()
            phase = Phase.PREPARING
            stockLoan?.prepareNormalReturn()
            actionApproval?.prepareNormalReturn()
            val binding = localAuthorization
            if (binding != null) {
                binding.prepareNormalReturn()
                physicalAuthorization?.prepare(binding, writer?.coroutineContext ?: unavailable())
            } else if (writer != null) {
                // Generic test/trust adapters gain no protected authority from this path.
                check(writer.connection.inTransaction())
                writer.coroutineContext.ensureActive()
            } else if (nativeOriginalFrame != null) {
                nativeOriginalFrame.requireNativeOriginalBody(this, currentCoroutineContext())
                check(nativeOriginalFrame.connection.inTransaction())
                nativeOriginalFrame.coroutineContext.ensureActive()
            }
            requireLocalDisplayBeforeReturn()
            throwIfFailed()
            check(phase == Phase.PREPARING) { "Transaction view has expired" }
            (writer?.historyFrame ?: nativeOriginalFrame)?.prepareFromView(this)
            phase = Phase.PREPARED
        } catch (denied: PhysicalRecordingFinalDenied) {
            physicalTrace?.fail()
            throw denied
        } catch (cancelled: CancellationException) {
            if (cancellation == null) cancellation = cancelled
            throw cancelled
        } catch (_: MasterLocalDisplayDeliveryUnavailable) {
            denyLocalDisplay()
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            deny()
        } catch (_: Exception) {
            unavailable()
        }
    }

    /** No SQL, provider-health query or suspension after the binding's final clock sample. */
    internal fun finishNow() {
        try {
            writer?.coroutineContext?.ensureActive()
            nativeOriginalFrame?.let { it.requireNativeOriginalBody(this, it.coroutineContext) }
            throwIfFailed()
            check(phase == Phase.PREPARED) { "Transaction view has expired" }
            if (physicalAuthorization != null && physicalTrace?.readyForFinalization() != true) throw PhysicalRecordingFinalDenied()
            // SDK activity includes its own age/clock callback. Sample it before the last
            // authoritative clock; afterwards check only captured one-way retirement state.
            // POS access/work expiry uses that final native witness. SDK expiry is also
            // independently enforced at result release; its clock is not correlated here.
            requireLocalDisplayBeforeReturn()
            stockLoan?.finishNow()
            val finalObservation = localAuthorization?.finishNow()
            actionApproval?.let { it.finishAt(finalObservation ?: unavailable()) }
            if (physicalAuthorization != null && physicalTrace?.readyForFinalization() != true) throw PhysicalRecordingFinalDenied()
            physicalAuthorization?.let { it.finishAt(finalObservation ?: unavailable()) }
            requireLocalDisplayFinalState()
            throwIfFailed()
            check(phase == Phase.PREPARED) { "Transaction view has expired" }
            (writer?.historyFrame ?: nativeOriginalFrame)?.finishFromView(this)
            phase = Phase.FINISHED
        } catch (denied: PhysicalRecordingFinalDenied) {
            physicalTrace?.fail()
            throw denied
        } catch (cancelled: CancellationException) {
            if (cancellation == null) cancellation = cancelled
            throw cancelled
        } catch (_: MasterLocalDisplayDeliveryUnavailable) {
            denyLocalDisplay()
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            deny()
        } catch (_: Exception) {
            unavailable()
        }
    }

    private suspend fun <T> retainedRead(read: suspend () -> T): T {
        ensureBody()
        val value = try {
            read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            retainedCommandUnavailable(RetainedCommandIssue.INVALID_STORAGE)
        }
        ensureBody()
        return value
    }

    private fun ensureBody() {
        writer?.coroutineContext?.ensureActive()
        nativeOriginalFrame?.coroutineContext?.ensureActive()
        throwIfFailed()
        check(phase == Phase.BODY) { "Transaction view has expired" }
    }

    private fun deny(): Nothing {
        if (failure == null) failure = Failure.AUTHORIZATION
        throwIfFailed()
        currentLocalAuthorizationDenied()
    }

    /** A settled-checkpoint-admitted owner never audited this SQLite file: an unproved
     * business row, claim, range or retained pair is DATA only and refuses, never an input. */
    private fun requireRootedFallbackAbsent() {
        if (rootedBusinessReads()) unavailable()
    }

    private fun rootedBusinessReads(): Boolean =
        (writer?.historyFrame ?: nativeOriginalFrame)?.rootedBusinessReads == true ||
            writer?.database?.runtimeHistoryOwner?.rootedBusinessReads == true

    private fun unavailable(): Nothing {
        if (failure == null) failure = Failure.STORAGE
        throwIfFailed()
        protectedLocalUnavailable()
    }

    private fun throwIfFailed() {
        cancellation?.let { throw it }
        when (failure) {
            Failure.AUTHORIZATION -> currentLocalAuthorizationDenied()
            Failure.STORAGE -> protectedLocalUnavailable()
            null -> Unit
        }
        if (localDisplayDenied) masterLocalDisplayUnavailable()
    }

    /** Cleanup still owns the exact borrowed connection. A failed scratch DROP/close
     * escapes before the outer return, forbidding publication or connection reuse. */
    suspend fun close() {
        phase = Phase.CLOSED
        businessPointCheckpoint = null
        commitPhaseCheckpoint = null
        physicalTrace?.fail()
        physicalAuthorization = null
        localDisplayRpcAudience = null
        localDisplayAccess = null
        localDisplayReadOwner = null
        try { stockLoan?.abortBeforeReturn() }
        finally {
            try { actionApproval?.close() }
            finally {
                try { localAuthorization?.close() }
                finally { stockAccess?.originals?.reportReadProfile() }
            }
        }
    }
}

/** Public only to trusted typed handlers; canonical input comes from their own decoder. */
public fun semanticDigest(scope: BranchScope, originalActorId: DomainId, key: CommandKey, normalized: StoredBytes): PayloadDigest =
    sha256(frame(listOf("ukkera.command/v1", scope.storageKey(), originalActorId.value, key.name, key.version.toString()).map(String::encodeToByteArray) + normalized.copyBytes()))

/** Separate from command digests: queries cannot be confused with mutation/recovery identity. */
public fun queryDigest(scope: BranchScope, actorId: DomainId, key: ReadKey, normalized: StoredBytes): PayloadDigest =
    sha256(frame(listOf("ukkera.query/v1", scope.storageKey(), actorId.value, key.name, key.version.toString()).map(String::encodeToByteArray) + normalized.copyBytes()))

/** Bounded ordinary retail commands (Collection Create/Begin/Finalize, payment Apply, receipt
 * Record) whose rooted commit phase keeps the guarded unmutated-parent proof. */
internal val ROOTED_COMMIT_PHASE_COMMANDS: Set<CommandKey> = setOf(
    StockStreamingCommandsV2.COLLECTION,
    NativeOriginalDomain.RETAIL_PAYMENT_V3.command,
    RuntimeRetailCustomerReceiptMembershipProfile.COMMAND,
)

/**
 * PROVISIONAL HELD cashier-preview query set (exact keys of the sales/catalog adapters), pending
 * the primary's hosted first-checkout run. Admission here is necessary, never sufficient: each
 * read must still carry its rooted proof, and an unproved read refuses (no raw fallback).
 */
private val RETAIL_CASHIER_REFERENCE_READ = ReadKey("local.configuration.read", 1)
private val RETAIL_CHECKOUT_STOCK_READ = ReadKey("sales.collection.stock", 2)
private val STOCK_QUANTITY_CHECKOUT_READS = setOf(
    ReadKey("stock.quantities", 1),
    ReadKey("stock.quantity.position", 1),
)
private val CASHIER_COLLECTION_READ = ReadKey("sales.collection.read", 1)
private val CASHIER_CUSTOMER_RECEIPT_READ = ReadKey("sales.customer-receipt.read", 1)
private val CASHIER_FINANCIAL_OBSERVATION_READ = ReadKey("sales.financial-observation.read", 3)
private val CASHIER_RECORDED_PAYMENT_READS = setOf(CASHIER_COLLECTION_READ, CASHIER_CUSTOMER_RECEIPT_READ)
private val ORDINARY_RECORDED_PAYMENT_READS = setOf(
    CASHIER_COLLECTION_READ,
    RETAIL_CHECKOUT_STOCK_READ,
    CASHIER_CUSTOMER_RECEIPT_READ,
    CASHIER_FINANCIAL_OBSERVATION_READ,
    ReadKey("sales.return.stock.read", 1),
    ReadKey("sales.return.case.read", 1),
    ReadKey("stock.quantities", 1),
    ReadKey("stock.quantity.position", 1),
    ReadKey("stock.costs", 1),
)
private val RETAIL_ACCEPTED_RETURN_READ = ReadKey("sales.return.read", 1)

internal val RETAIL_CASHIER_PREVIEW_READS: Set<ReadKey> = setOf(
    RETAIL_CHECKOUT_STOCK_READ,                      // LocalCollectionStockReadCodecV2.QUERY
    CASHIER_COLLECTION_READ,                      // LocalCollectionReads QUERY
    ReadKey("sales.order.read", 2),                  // LocalOrderReadCodecV2 QUERY
    ReadKey("sales.cash.read", 1),                   // LocalCashReadCodec QUERY
    CASHIER_CUSTOMER_RECEIPT_READ,                 // LocalRetailCustomerReceipt read QUERY
    CASHIER_FINANCIAL_OBSERVATION_READ,              // LocalFinancialReadsV3 QUERY
    RETAIL_CASHIER_REFERENCE_READ,
)

private fun rejection(code: String): ProposedOutcome.Reject = ProposedOutcome.Reject(code, StoredBytes(code.encodeToByteArray()))

/** Evidence-v1 adapter bound; the general UtcInstant scalar deliberately has a wider range. */
internal fun requireEvidenceV1Time(time: UtcInstant) {
    val text = time.canonicalString()
    require(text.length >= 20 && text[4] == '-' && text.take(4).all { it in '0'..'9' }) {
        "Evidence-v1 supports UTC years 0000..9999 only"
    }
}

internal const val MAX_FRAMED_FIELDS = 1024

/** Length framing is unambiguous for arbitrary UTF-8/binary contents, including NUL/newlines. */
internal fun frame(fields: List<ByteArray>): ByteArray {
    require(fields.size <= MAX_FRAMED_FIELDS)
    val size = fields.fold(0L) { total, field -> total + 4 + field.size }
    require(size <= 4_194_304)
    val output = ByteArray(size.toInt())
    var offset = 0
    for (field in fields) {
        for (shift in 24 downTo 0 step 8) output[offset++] = (field.size ushr shift).toByte()
        field.copyInto(output, offset)
        offset += field.size
    }
    return output
}

internal enum class StoreFaultPoint { AFTER_RESULT, AFTER_EFFECTS, AFTER_JOURNAL, AFTER_AUDIT, AFTER_OUTBOX, BEFORE_COMMIT, AFTER_COMMIT }
internal fun interface StoreFaultProbe { suspend fun at(point: StoreFaultPoint) }
internal object NoStoreFault : StoreFaultProbe { override suspend fun at(point: StoreFaultPoint) {} }
