package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.recovery.RecoveryAdmissionPolicy
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.recovery.ResourceAdmissionDecision
import com.ukkera.pos.security.AuthorizationDecision
import com.ukkera.pos.security.AuthorizationPolicy
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.AuthorizedAction
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SelfOwnedNativeHistoryWireV2
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.cancellation.CancellationException
import kotlin.text.CharacterCodingException
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Cohesive command proposal validation, streaming/ordinary persistence, approval command
 * preparation, and retained-operation materialization collaborator for [AtomicMasterStore].
 */
internal class AtomicMasterCommandPersister(
    private val store: AtomicMasterStore,
    private val database: MasterRoomDatabase,
    private val dao: MasterDao,
    private val scope: BranchScope,
    private val authority: AuthorityIdentity,
    private val handlers: Map<CommandKey, MasterCommandHandler>,
    private val permanence: BusinessPermanencePerimeterV1,
    private val historyAttributionSupport: Map<CommandKey, ActionApprovalBusinessAttributionSupport>,
    private val runtimeVerifier: MasterRuntimeVerifier,
    private val clock: MasterClock,
    private val fault: StoreFaultProbe,
    private val approvalSource: TransactionApprovalSource,
    private val runtimeHistoryOwner: RoomRuntimeHistoryOwner?,
    private val stockProjection: StockCanonicalProjectionV2?,
    private val retailReturnIssueHistory: RetailReturnIssueHistoryProfile,
    private val retailReturnEntitlementWitness: RetailReturnEntitlementWitnessProfile,
    private val retailReturnEntitlementReplay: RetailReturnEntitlementReplayProfile,
    private val localDisplayDelivery: MutableStateFlow<RoomLocalDisplayDeliveryOwner?>,
    private val physicalCoordinator: AtomicMasterPhysicalRecordingCoordinator,
) {
    /** Same registry, authority and actual writer as execution; never a caller-authored requirement. */
    internal fun approvalCommandPreparation(): LocalApprovalCommandPreparation = LocalApprovalCommandPreparation { principal, request, view, additionalResources ->
        if (view !is TransactionView || !view.ownedBy(database, principal)) protectedLocalUnavailable()
        // HELD cashier preview carries no approval lane; refuse before any binding or read.
        if (store.retailCashierPreview) return@LocalApprovalCommandPreparation null
        stockProjection?.let { view.bindStock(store, database, it) }
        localDisplayDelivery.value?.let { view.bindLocalDisplayDelivery(store, database, it) }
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
        val recovery = store.recoveryState(branch)
        val observed = store.observe(branch, recovery)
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
    internal fun actionApprovalBusinessAttribution(
        command: CommandKey,
        prepared: PreparedMutation,
    ): ActionApprovalBusinessAttributionSupport =
        if (prepared.actionApprovalBusinessAttribution == ActionApprovalBusinessAttributionSupport.PRESERVE_ORIGINAL_REQUESTER &&
            historyAttributionSupport[command] == ActionApprovalBusinessAttributionSupport.PRESERVE_ORIGINAL_REQUESTER)
            ActionApprovalBusinessAttributionSupport.PRESERVE_ORIGINAL_REQUESTER
        else ActionApprovalBusinessAttributionSupport.UNSUPPORTED

    /** Full v1 pair or v2 fragment stream, never an unchecked result-table lookup. */
    internal fun retainedOperation(original: RetainedOriginalV2?): OperationRow? =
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

    internal suspend fun prepareAndPersistCommand(
        connection: Transactor,
        selected: CommandExecutionCaller.Existing,
        request: MutationRequest,
        handler: MasterCommandHandler,
        normalized: StoredBytes,
        view: TransactionView,
        branch: BranchRow,
        streamingPlanCommand: Boolean,
        actionPolicy: AuthorizationPolicy,
        physicalAction: PhysicalRecordingAction?,
        preflight: Boolean,
        ticket: PhysicalRecordingTicket?,
        rpcAudience: RoomLocalDisplayRpcAudience?,
        onBeforePersistPrepared: (suspend () -> Unit)? = null,
    ): KernelReply {
        val principal = selected.principal
        val digest = selected.digest
        val identity = selected.identity
        val recovery = store.recoveryState(branch)
        val observed = store.observe(branch, recovery)
        if (!branch.writable || observed.authority != authority || runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED) {
            return KernelReply.Deferred(DeferredReason.WRITER_NOT_QUALIFIED)
        }
        if (runtimeVerifier.absentOperation(observed, identity) != RuntimeVerification.VERIFIED) {
            return KernelReply.Deferred(DeferredReason.HISTORY_INCOMPLETE)
        }
        val reserved = view.reservedOperation(request.operationId)
        val differentReservationActor = reserved != null && reserved.actorId != principal.actorId
        if (reserved != null && !reserved.matchesRecorderRoute(principal.actorId, request.command,
                handler.reservedOperationBinding(normalized), physicalAction)) {
            return KernelReply.Conflict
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
            return KernelReply.Conflict
        }
        if (request.actionApprovalId != null && (!prepared.allowsActionApproval || prepared.additionalRequirements.isNotEmpty())) {
            return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
        }
        val approval = request.actionApprovalId?.let { approvalId ->
            when (val decision = approvalSource.prepare(principal, approvalId, prepared.requirement, view)) {
                is TransactionApprovalDecision.Ready -> decision.permit
                TransactionApprovalDecision.Denied -> return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
            }
        }
        val authorization = approval?.authorization ?: when (val decision = actionPolicy.authorize(principal, prepared.requirement)) {
            is AuthorizationDecision.Denied -> return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
            is AuthorizationDecision.Allowed -> decision.authorization
        }
        check(authorization.isBoundTo(prepared.requirement, principal.actorId))
        for (extra in prepared.additionalRequirements) {
            val extraAuth = when (val decision = actionPolicy.authorize(principal, extra)) {
                is AuthorizationDecision.Denied -> return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                is AuthorizationDecision.Allowed -> decision.authorization
            }
            check(extraAuth.isBoundTo(extra, principal.actorId))
        }
        if (approval != null) {
            if (!approval.bindBusinessAttribution(commandContext, prepared.requirement,
                    actionApprovalBusinessAttribution(request.command, prepared)))
                return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
        } else commandContext.bindCurrentBusinessAttribution(authorization, prepared.requirement, principal)
        val affectedResources = prepared.affectedResources.toSet() + approval?.additionalResources.orEmpty()
        val holdBarrierKinds = prepared.recoveryHoldBarrierKinds.toSet()
        if (RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, principal.actorId) !in affectedResources ||
            RecoveryAdmissionPolicy.evaluate(recovery, scope.branchId, affectedResources, holdBarrierKinds) != ResourceAdmissionDecision.ADMITTED) {
            return KernelReply.Deferred(DeferredReason.RESOURCE_RECONCILIATION_REQUIRED)
        }
        when (prepared.admissionRestriction) {
            null -> Unit
            PreparedMutationAdmissionRestriction.SOURCE_UNAVAILABLE ->
                return KernelReply.Deferred(DeferredReason.CURRENT_SOURCE_UNAVAILABLE)
        }
        view.armLocalDisplaySupport()
        val now = clock.now()
        requireEvidenceV1Time(now)
        if (physicalAction != null) {
            val admission = prepared.physicalRecordingAdmission(authorization, now)
            if (admission == null || admission.action != physicalAction) {
                return KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
            }
            if (preflight) return KernelReply.PhysicalAdmission(admission, selected)
            if (ticket == null || !ticket.current(store, handler, principal, request, normalized, digest) ||
                ticket.binding.admission != admission) {
                return KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
            }
        } else check(!preflight && ticket == null)
        onBeforePersistPrepared?.invoke()
        return persistPreparedMutation(
            connection, handler, prepared, view, branch, observed, recovery, request, commandContext,
            normalized, digest, principal, authorization, approval, affectedResources,
            physicalAction, ticket, reserved, now,
        )
    }

    internal suspend fun persistPreparedMutation(
        connection: Transactor,
        handler: MasterCommandHandler,
        prepared: PreparedMutation,
        view: TransactionView,
        branch: BranchRow,
        observed: BranchObservation,
        recovery: RecoveryAdmissionState,
        request: MutationRequest,
        commandContext: CommandContext,
        normalized: StoredBytes,
        digest: PayloadDigest,
        principal: LocalEmployeePrincipal,
        authorization: AuthorizedAction,
        approval: TransactionApprovalPermit?,
        affectedResources: Set<RecoveryResourceKey>,
        physicalAction: PhysicalRecordingAction?,
        ticket: PhysicalRecordingTicket?,
        reserved: FutureOperationReservation?,
        now: UtcInstant,
    ): KernelReply {
        // Only the bounded ordinary retail commands, never under approval, retain
        // the rooted parent proof into their commit phase. Every other domain
        // keeps refusing unproved rooted reads there; exhaustive owners unchanged.
        val rootedCommitPhase = !store.retailCashierPreview ||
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
            if (ticket == null || !ticket.validate(effective, interpreted, handler,
                    physicalCoordinator.physicalKinds, physicalCoordinator.physicalClaims)) {
                return KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
            }
            interpreted
        } else {
            if (effective is ProposedOutcome.Apply && (effective.changes.any { it.key.kind in physicalCoordinator.physicalKinds } ||
                effective.claims.any { it.key.namespace in physicalCoordinator.physicalClaims })) {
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
        store.invalidatePhysicalBeforeWrite(request.operationId,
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
        runtimeHistoryOwner?.frameFor(connection)?.captureCommand(request, principal, digest, affectedResources,
            effective is ProposedOutcome.Apply, prepared.requirement, authorization, (effective as? ProposedOutcome.Apply)?.mustCommitBefore)
        val committed = persist(branch, request, normalized, digest, principal, authorization, commandContext,
            prepared.requirement, effective, now)
        fault.at(StoreFaultPoint.BEFORE_COMMIT)
        return KernelReply.Recorded(committed.first, false, (effective as? ProposedOutcome.Apply)?.mustCommitBefore,
            physicalOutcome, committed.second)
    }

    /** No secondary transaction, unbounded business list, partial prefix or physical bypass. */
    internal suspend fun executeStreamed(
        handler: MasterCommandHandler,
        prepared: PreparedStreamingMutation,
        view: TransactionView,
        branch: BranchRow,
        request: MutationRequest,
        context: CommandContext,
        normalized: StoredBytes,
        principal: LocalEmployeePrincipal,
        authorization: AuthorizedAction,
        approval: TransactionApprovalPermit?,
        recovery: RecoveryAdmissionState,
        now: UtcInstant,
    ): KernelReply {
        val history = if (runtimeHistoryOwner != null) {
            runtimeHistoryOwner.activeFrameForStore(store)
                ?: return KernelReply.Deferred(DeferredReason.WRITER_NOT_QUALIFIED)
        } else {
            null
        }
        val streamingHandler = handler as? MasterStreamingCommandHandler ?: stockSqlUnavailableV2()
        val guard = StreamedPlanGuard(store, streamingHandler, prepared, context, normalized, authorization, now,
            recovery, physicalCoordinator.physicalKinds, physicalCoordinator.physicalClaims, approval?.additionalResources.orEmpty())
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
                store.invalidatePhysicalBeforeWrite(context.operationId, emptySet(), emptySet(), guard.resources)
                view.finishCommitPhaseProof()
                history?.captureCommand(request, principal, context.semanticDigest, guard.resources, false, prepared.requirement, authorization, null,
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
                    stockSqlRequireV2(resources.size < SelfOwnedNativeHistoryWireV2.MAX_RESOURCES)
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
                history?.captureCommand(request, principal, context.semanticDigest, resources, true, prepared.requirement, authorization, decision.mustCommitBefore)
                history?.recordDependency(listOf("stock.stream/v2", sources.count.toString(), sources.bytes.toString(),
                    sources.commitment.value, effects.count.toString(), effects.bytes.toString(), effects.commitment.value))
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_HISTORY_CAPTURED)
                val committed = persistStreamed(branch, request, context, principal, authorization, prepared.requirement, decision, spool, now)
                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.STREAMED_PERSIST_RETURNED)
                fault.at(StoreFaultPoint.BEFORE_COMMIT)
                KernelReply.Recorded(committed.first, false, decision.mustCommitBefore, journalHash = committed.second)
            }
        }
    }

    internal suspend fun persistStreamed(
        branch: BranchRow,
        request: MutationRequest,
        context: CommandContext,
        principal: LocalEmployeePrincipal,
        authorization: AuthorizedAction,
        requirement: AuthorizationRequirement,
        outcome: StreamedMutationDecision.Apply,
        spool: TransactionPlanSpool,
        at: UtcInstant,
    ): Pair<OperationRow, PayloadDigest> {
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

    internal suspend fun validateProposal(
        handler: MasterCommandHandler,
        plan: ProposedOutcome.Apply,
        now: UtcInstant,
        view: CommandReadView,
    ): ProposedOutcome.Reject? {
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

    internal suspend fun persist(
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

    /** All fields originate in the SAME validated retained pair, never today's projection. */
    private fun originalOperation(evidence: RetainedCommandEvidence): OperationRow = OperationRow(
        evidence.scope.storageKey(), evidence.operationId.value, evidence.originalActorId.value,
        evidence.command.name, evidence.command.version, evidence.semanticDigest.value, evidence.code,
        evidence.result.copyBytes(), evidence.resultHash.value, evidence.sequence.value,
        evidence.authorityEpoch.value, evidence.recordedAt.toString(), evidence.storedAuthenticationId.value,
        evidence.storedPolicyRevision.value,
    )

    internal fun recorded(
        row: OperationRow,
        replayed: Boolean,
        physicalStart: PhysicalRecordingCommittedStart? = null,
    ): MutationReply.Recorded {
        check(sha256(row.result).value == row.resultHash) { "Stored result integrity failed" }
        check(physicalStart == null || !replayed && row.outcome == "committed")
        return MutationReply.Recorded(OperationId(row.operationId), DomainId(row.actorId), row.outcome == "committed", row.outcome,
            StoredBytes(row.result), Revision(row.epoch), JournalSequence(row.sequence), UtcInstant.parseCanonical(row.committedAt), replayed,
            physicalStart)
    }

    private fun rejection(code: String): ProposedOutcome.Reject =
        ProposedOutcome.Reject(code, StoredBytes(code.encodeToByteArray()))
}
