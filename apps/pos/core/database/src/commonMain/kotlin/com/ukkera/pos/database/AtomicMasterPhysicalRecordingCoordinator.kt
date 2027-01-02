package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.RecoveryAdmissionPolicy
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.recovery.ResourceAdmissionDecision
import com.ukkera.pos.security.AuthenticatedPrincipal
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationDecision
import com.ukkera.pos.security.AuthorizationPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CurrentAuthorizationProvider
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.OwnerConstraint
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.text.CharacterCodingException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * Cohesive coordinator for [AtomicMasterStore] physical recording latches, interactive/remote gates,
 * worker affinity, interactive start/publication flows, and pre-write physical invalidation.
 */
internal class AtomicMasterPhysicalRecordingCoordinator(
    private val store: AtomicMasterStore,
    private val database: MasterRoomDatabase,
    private val dao: MasterDao,
    private val scope: BranchScope,
    private val authority: AuthorityIdentity,
    private val handlers: Map<CommandKey, MasterCommandHandler>,
    private val authorizationSource: TransactionAuthorizationSource,
    private val runtimeVerifier: MasterRuntimeVerifier,
    private val clock: MasterClock,
    private val physicalRecordingGate: PhysicalRecordingExecutionGate,
    private val physicalInstructionRegistry: PhysicalInstructionPublicationRegistry?,
    private val runtimeHistoryOwner: RoomRuntimeHistoryOwner?,
    val physicalKinds: Set<String>,
    val physicalClaims: Set<String>,
    val physicalAuthorizers: Map<CommandKey, MasterPhysicalInteractiveAuthorizer>,
) {
    val serviceLatch: PhysicalRecordingServiceLatch = PhysicalRecordingServiceLatch(physicalInstructionRegistry)
    val storeIncarnation: DomainId = DomainId.random()
    val serviceIncarnation: DomainId = DomainId.random()
    val endpointFlow: MutableStateFlow<LocalMasterEndpoint?> = MutableStateFlow(null)
    val registration: Any = Any()

    fun registerPhysicalEndpoint(endpoint: LocalMasterEndpoint): Any {
        check(endpointFlow.compareAndSet(null, endpoint)) { "Physical ingress already owned" }
        runtimeHistoryOwner?.bindEndpoint(endpoint)
        return registration
    }

    fun capturePhysicalWorker(
        endpoint: LocalMasterEndpoint,
        registration: Any,
        context: CoroutineContext,
    ): PhysicalRecordingOwnedIngress {
        check(endpointFlow.value === endpoint && registration === this.registration)
        return PhysicalRecordingOwnedIngress(store, endpoint, registration, context)
    }

    fun denyService() {
        serviceLatch.deny()
    }

    /** Pure installed typed classification; no principal, native custody or mutation. */
    fun remotePhysicalAction(request: MutationRequest): PhysicalRecordingAction? {
        if (request.actionApprovalId != null || !LocalMasterLanBusinessRpcKeysV1.accepts(request.command)) return null
        val handler = handlers[request.command] ?: return null
        return try {
            if (handler.normalize(request.payload) != request.payload) null
            else handler.physicalRecordingAction(request.payload)?.takeIf {
                it.isStart() || it == PhysicalRecordingAction.RETAIN_RESOLUTION
            }
        } catch (_: Exception) { null }
    }

    fun physicalActionsFor(endpoint: LocalMasterEndpoint): LocalMasterPhysicalActions? =
        if (endpointFlow.value === endpoint && physicalInstructionRegistry != null && physicalAuthorizers.isNotEmpty() &&
            physicalRecordingGate is PhysicalRecordingInteractiveGate && serviceLatch.current()
        ) LocalMasterPhysicalActions(endpoint, store)
        else null

    /** SAME configured gate, never supplied by a transport/client or reconstructed from DATA. */
    fun physicalRemoteGateFor(endpoint: LocalMasterEndpoint): PhysicalRecordingRemoteGate? =
        (physicalRecordingGate as? PhysicalRecordingRemoteGate)?.takeIf {
            endpointFlow.value === endpoint && physicalInstructionRegistry != null && serviceLatch.current()
        }

    /** Reference-only native affinity check. The Android service lifetime and this kernel's
     * physical lifetime are distinct; neither caller IDs nor equality between them prove ownership. */
    fun ownsPhysicalInvocation(
        endpoint: LocalMasterEndpoint,
        gate: PhysicalRecordingExecutionGate,
        binding: PhysicalRecordingInvocationBinding,
    ): Boolean =
        endpointFlow.value === endpoint && physicalRecordingGate === gate && serviceLatch.current() &&
            binding.storeOwner === store && binding.storeIncarnationId == storeIncarnation &&
            binding.serviceIncarnationId == serviceIncarnation && binding.scope == scope &&
            binding.authority == authority && handlers[binding.command] === binding.handlerOwner

    fun ownsPhysicalInstruction(
        endpoint: LocalMasterEndpoint,
        gate: PhysicalRecordingExecutionGate,
        binding: PhysicalInstructionNativeBinding,
    ): Boolean =
        endpointFlow.value === endpoint && physicalRecordingGate === gate && binding.gate === gate && serviceLatch.current() &&
            binding.origin.storeOwner === store && binding.storeIncarnationId == storeIncarnation &&
            binding.serviceIncarnationId == serviceIncarnation && binding.scope == scope && binding.authority == authority &&
            binding.ingress.storeOwner === store && binding.ingress.endpointOwner === endpoint &&
            binding.ingress.registration === registration && handlers[binding.committedStart.command] === binding.origin.handlerOwner

    fun newPhysicalRequestLifetime(endpoint: LocalMasterEndpoint): PhysicalInteractiveRequestLifetime {
        check(endpointFlow.value === endpoint && physicalRecordingGate is PhysicalRecordingInteractiveGate)
        return checkNotNull(physicalInstructionRegistry).newLifetime(store, endpoint)
    }

    fun physicalWorkerCurrent(ingress: PhysicalRecordingOwnedIngress, context: CoroutineContext): Boolean =
        ingress.storeOwner === store && ingress.endpointOwner === endpointFlow.value &&
            ingress.registration === registration && ingress.inWorker(context)

    fun ownsInteractiveStart(
        lifetime: PhysicalInteractiveRequestLifetime,
        ingress: PhysicalRecordingOwnedIngress,
        registry: PhysicalInstructionPublicationRegistry,
        context: CoroutineContext,
    ): Boolean =
        lifetime.registry === registry && lifetime.store === store && lifetime.endpoint === ingress.endpointOwner &&
            physicalWorkerCurrent(ingress, context) && serviceLatch.current() &&
            physicalRecordingGate is PhysicalRecordingInteractiveGate

    /**
     * End-only hook for EVERY actual protected business write, before approval consumption or
     * persist. The separately owned native-original importer must call this from its own SAME
     * writer after enforcing its closed effect inventory; this hook grants it no importer rights.
     * Branch authority/recovery/custody replacement must instead retire/deny the whole service.
     */
    fun invalidatePhysicalBeforeWrite(
        operationId: OperationId,
        aggregates: Set<AggregateKey>,
        claims: Set<ClaimKey>,
        preparedResources: Set<RecoveryResourceKey>,
    ) {
        physicalInstructionRegistry?.denyBusinessWrite(scope, operationId, aggregates, claims, preparedResources)
    }

    suspend fun startRetailPaymentAtWriter(
        credentials: LocalGatewayCredentials,
        request: MutationRequest,
        lifetime: PhysicalInteractiveRequestLifetime,
        ingress: PhysicalRecordingOwnedIngress,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): PhysicalFreshStartReply? {
        if (request.command != NativeOriginalDomain.RETAIL_PAYMENT_V3.command || request.actionApprovalId != null ||
            !store.permitsBorrowedLocalLookup(verifier)
        ) return null
        val registry = physicalInstructionRegistry ?: return null
        if (!ownsInteractiveStart(lifetime, ingress, registry, currentCoroutineContext())) return null
        val handler = handlers[request.command] ?: return null
        if (physicalAuthorizers[request.command] == null) return null
        val selected = try {
            val normalized = handler.normalize(request.payload)
            store.admitsRetailCashierPreviewCommand(handler, request.command, normalized, null, null) &&
                handler.physicalRecordingAction(normalized)?.isStart() == true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
        if (!selected) return null
        return startPhysical(
            null, request, lifetime, ingress,
            CommandExecutionCaller.AtWriter(credentials, verifier, lifetime),
        )
    }

    suspend fun startPhysical(
        principal: AuthenticatedPrincipal?,
        request: MutationRequest,
        lifetime: PhysicalInteractiveRequestLifetime,
        ingress: PhysicalRecordingOwnedIngress,
        writerCaller: CommandExecutionCaller.AtWriter? = null,
    ): PhysicalFreshStartReply {
        var transferred = false
        var start: PhysicalRecordingCommittedStart? = null
        fun held(reason: DeferredReason): PhysicalFreshStartReply =
            PhysicalFreshStartReply(MutationReply.Deferred(request.operationId, reason), null)
        try {
            val registry = physicalInstructionRegistry ?: return held(DeferredReason.PHYSICAL_RECORDING_HELD)
            val employee = principal as? LocalEmployeePrincipal
            if (writerCaller == null && (employee == null || employee.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
                employee.scope != scope)
            ) return held(DeferredReason.AUTHORIZATION_DENIED)
            if (!ownsInteractiveStart(lifetime, ingress, registry, currentCoroutineContext()))
                return held(DeferredReason.PHYSICAL_RECORDING_HELD)
            val handler = handlers[request.command] ?: return held(DeferredReason.UNKNOWN_COMMAND)
            if (physicalAuthorizers[request.command] == null || request.actionApprovalId != null)
                return held(DeferredReason.PHYSICAL_RECORDING_HELD)
            val normalized = try { handler.normalize(request.payload) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: IllegalArgumentException) { return held(DeferredReason.MALFORMED_REQUEST) }
            catch (_: CharacterCodingException) { return held(DeferredReason.MALFORMED_REQUEST) }
            if (store.retailCashierPreview && (request.command != NativeOriginalDomain.RETAIL_PAYMENT_V3.command ||
                    !store.admitsRetailCashierPreviewCommand(handler, request.command, normalized, request.actionApprovalId, null))
            ) return held(DeferredReason.HISTORY_INCOMPLETE)
            if (handler.physicalRecordingAction(normalized)?.isStart() != true ||
                (writerCaller == null && !registry.beginStart(lifetime, checkNotNull(employee), request))
            ) return held(DeferredReason.PHYSICAL_RECORDING_HELD)
            val result = store.executeInternal(employee, request, ingress, lifetime, writerCaller = writerCaller)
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

    suspend fun publishPhysicalFromOwnedIngress(
        principal: AuthenticatedPrincipal?,
        offer: PhysicalInstructionOffer,
        lifetime: PhysicalInteractiveRequestLifetime,
        ingress: PhysicalRecordingOwnedIngress,
    ): PhysicalInstructionReply {
        var transferred = false
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_INSTRUCTION_CORE_ENTERED)
        try {
            val registry = physicalInstructionRegistry ?: return PhysicalInstructionReply.Held
            val gate = physicalRecordingGate as? PhysicalRecordingInteractiveGate ?: return PhysicalInstructionReply.Held
            val start = offer.committedStart
            val origin = start.interactiveOrigin
            if (principal !is LocalEmployeePrincipal || !origin.matches(principal) || origin.storeOwner !== store ||
                origin.storeIncarnationId != storeIncarnation || origin.serviceIncarnationId != serviceIncarnation ||
                start.authority != authority || lifetime.registry !== registry || lifetime.store !== store ||
                lifetime.endpoint !== ingress.endpointOwner || !serviceLatch.current() || !start.deliveryCurrent()
            ) return PhysicalInstructionReply.Held
            if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) return PhysicalInstructionReply.StorageUncertain
            val handler = handlers[start.command] ?: return PhysicalInstructionReply.Held
            if (store.retailCashierPreview && start.command != NativeOriginalDomain.RETAIL_PAYMENT_V3.command)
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
                            val authorization = authorizeRetainedPhysical(
                                principal, handler, authorizer, registry, InteractiveNativeTicket(binding, prepared.lease),
                            )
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
                    serviceLatch.deny()
                }
            }
            if (cleanupUncertain || authorizingResult == InteractiveAuthorization.STORAGE_UNCERTAIN)
                return PhysicalInstructionReply.StorageUncertain
            currentCoroutineContext().ensureActive()
            if (!authorized || binding.denial.denied || !start.deliveryCurrent()) return PhysicalInstructionReply.Held
            if (!physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                serviceLatch.deny()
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
    private suspend fun authorizeRetainedPhysical(
        principal: LocalEmployeePrincipal,
        handler: MasterCommandHandler,
        authorizer: MasterPhysicalInteractiveAuthorizer,
        registry: PhysicalInstructionPublicationRegistry,
        ticket: InteractiveNativeTicket,
    ): InteractiveAuthorization = try {
        val binding = ticket.binding
        val start = binding.committedStart
        val origin = binding.origin
        val result = database.runtimeReadOnlyWriterConnection { connection ->
            requireDurableWriter(connection)
            connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                val view = store.transactionView(connection, principal, PhysicalInstructionReadTrace(store.permanence))
                try {
                    val prepared = run authorize@ {
                        if (!origin.matches(principal) || binding.denial.denied) return@authorize false
                        val policy = AuthorizationPolicy(CurrentAuthorizationProvider { authorizationSource.current(it, view) })
                        if (policy.currentIdentityDenial(principal) != null) return@authorize false
                        val branch = dao.branch(scope.storageKey()) ?: return@authorize false
                        val recovery = store.recoveryState(branch)
                        val observed = store.observe(branch, recovery)
                        if (!branch.writable || observed.authority != authority || start.authority != authority ||
                            runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED
                        ) return@authorize false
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
                            retained.authorityEpoch != authority.epoch
                        ) return@authorize false
                        val action = handler.physicalRecordingAction(origin.normalized)
                        if (handler !== origin.handlerOwner || authorizer !== physicalAuthorizers[start.command] ||
                            authorizer.command != start.command || authorizer.domainProfile != start.domainProfile ||
                            action == null || !action.isStart() || action.startKind() != start.startKind
                        ) return@authorize false
                        val now = clock.now()
                        requireEvidenceV1Time(now)
                        val context = CommandContext(
                            scope, start.originalActorId, start.operationId, start.command, start.semanticDigest,
                            physicalParticipants = PhysicalRecordingParticipants(authority, origin.deviceId, start.originalActorId),
                        )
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
                            (authorization.owner as? OwnerConstraint.OwnerPrivate)?.ownerId != start.originalActorId
                        ) return@authorize false
                        when (val decision = policy.authorize(principal, authorization)) {
                            is AuthorizationDecision.Denied -> return@authorize false
                            is AuthorizationDecision.Allowed -> check(decision.authorization.isBoundTo(authorization, principal.actorId))
                        }
                        val resources = requirement.affectedResources
                        if (RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, principal.actorId) !in resources ||
                            RecoveryAdmissionPolicy.evaluate(recovery, scope.branchId, resources, requirement.recoveryHoldBarrierKinds) !=
                            ResourceAdmissionDecision.ADMITTED
                        ) return@authorize false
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

    /** Executes the native acquire -> commit -> recheck -> persistStart -> release sequence
     * for a physical command after its native-free preflight succeeded. */
    suspend fun executePhysicalCommand(
        request: MutationRequest,
        handler: MasterCommandHandler,
        normalized: StoredBytes,
        physicalAction: PhysicalRecordingAction,
        first: KernelReply.PhysicalAdmission,
        ingress: PhysicalRecordingOwnedIngress,
        interactiveLifetime: PhysicalInteractiveRequestLifetime?,
        deferred: (DeferredReason) -> MutationReply,
    ): MutationReply {
        val actualCaller = first.caller
        val binding = PhysicalRecordingInvocationBinding(
            store, handler, actualCaller.principal, storeIncarnation,
            serviceIncarnation, DomainId.random(), authority, request.operationId, request.command,
            actualCaller.digest, normalized, first.admission, PhysicalRecordingNativeLatch(serviceLatch), interactiveLifetime,
        )
        var issuedStart: PhysicalRecordingCommittedStart? = null
        var replyForTransfer: MutationReply.Recorded? = null
        var startEligibleForTransfer = false
        var startTransferred = false
        var sqlCommittedFresh = false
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
                            val stored = store.executeTransaction(
                                actualCaller, request, handler, normalized, physicalAction, false, ticket,
                            )
                            if (stored is KernelReply.Recorded && !stored.replayed) {
                                sqlCommittedFresh = true
                            }
                            if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_COMMIT_RETURNED)
                            if (physicalAction.isStart() && stored is KernelReply.Deferred &&
                                stored.reason == DeferredReason.STORAGE_UNCERTAIN
                            ) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_COMMIT_STORAGE_UNCERTAIN)
                            if (stored !is KernelReply.Recorded || stored.replayed ||
                                stored.physicalOutcome !is PhysicalRecordingOutcome.Start
                            ) {
                                store.publish(stored, request.operationId)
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
                                            val start = PhysicalRecordingCommittedStart(
                                                binding, stored.physicalOutcome.kind,
                                                JournalSequence(stored.row.sequence), checkNotNull(stored.journalHash),
                                                PayloadDigest(stored.row.resultHash), UtcInstant.parseCanonical(stored.row.committedAt),
                                                acquired.lease.sourceChanges,
                                            )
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
                                                        store.recorded(stored.row, false, start).also { replyForTransfer = it }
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
                    serviceLatch.deny()
                }
            }
            if (cleanupUncertain) return deferred(DeferredReason.STORAGE_UNCERTAIN)
            // Cancellation after native persistence/release still belongs to this kernel, not
            // an endpoint response it never received. Successful normal release is not denial.
            currentCoroutineContext().ensureActive()
            // Preserve all original Deferred reasons (especially storage uncertainty).
            // A previously selected but withdrawn carrier cannot be transferred.
            val finalReply = if (issuedStart != null && result === replyForTransfer && !startEligibleForTransfer) {
                deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
            } else {
                result
            }
            if (sqlCommittedFresh && (finalReply !is MutationReply.Recorded || finalReply.replayed)) {
                val reason = (finalReply as? MutationReply.Deferred)?.reason
                if (reason != DeferredReason.STORAGE_UNCERTAIN) {
                    endpointFlow.value?.notifyCommittedChange()
                }
            }
            startTransferred = startEligibleForTransfer && finalReply === replyForTransfer &&
                replyForTransfer != null && replyForTransfer.physicalStart === issuedStart
            return finalReply
        } finally {
            // Covers every exception/Throwable/cancellation, cleanup failure, and ordinary
            // Deferred/replay path. Only the exact successful response carrier takes custody.
            if (!startTransferred) issuedStart?.denyDelivery()
        }
    }
}
