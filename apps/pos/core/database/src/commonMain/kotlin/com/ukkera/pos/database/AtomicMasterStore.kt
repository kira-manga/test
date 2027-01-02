package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.security.AuthenticatedPrincipal
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationPolicy
import com.ukkera.pos.security.AuthorizationSnapshot
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CurrentAuthorizationProvider
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.NativeRoomWorkBusyBeforeSubmission
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.ResultRecoveryDecision
import com.ukkera.pos.security.ResultRecoveryPolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.text.CharacterCodingException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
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
    /** Optional genuine native publication trust bound directly on native owners without JCA RuntimeHistoryFrame (e.g. iOS Master). */
    private val nativeBusinessPublicationTrust: com.ukkera.pos.security.NativeCompanyPublicationTrust? = null,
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
    internal fun readTransactionType(): Transactor.SQLiteTransactionType =
        if (database.runtimeHistoryOwner != null) Transactor.SQLiteTransactionType.IMMEDIATE
        else Transactor.SQLiteTransactionType.DEFERRED

    /** Preview command admission: fixed rooted commit-phase command set, no approval, no RPC
     * audience and the installed handler's typed opt-in. Evaluated before any effect. */
    internal fun admitsRetailCashierPreviewCommand(
        handler: MasterCommandHandler,
        command: CommandKey,
        normalized: StoredBytes,
        actionApprovalId: Any?,
        rpcAudience: RoomLocalDisplayRpcAudience?,
    ): Boolean =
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
    private val localDisplayDelivery = MutableStateFlow<RoomLocalDisplayDeliveryOwner?>(null)
    private val physicalCoordinator: AtomicMasterPhysicalRecordingCoordinator
    // Retained directly on AtomicMasterStore for read-only admission-latch reflection fixtures.
    private val physicalService: PhysicalRecordingServiceLatch
    private val changefeedReader: AtomicMasterChangefeedReader
    private val rpcBusinessAuthorizer: AtomicMasterRpcBusinessAuthorizer
    private val nativeOriginalImporter: AtomicMasterNativeOriginalImporter
    private val commandPersister: AtomicMasterCommandPersister
    private val readAndLookupExecutor: AtomicMasterReadAndLookupExecutor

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
        val physicalAuthorizers = handlers.mapNotNull { handler ->
            handler.physicalInteractiveAuthorizer?.let { authorizer ->
                check(authorizer.command == handler.key)
                requireProtocolName(authorizer.domainProfile)
                handler.key to authorizer
            }
        }.toMap()
        if (physicalInstructionRegistry != null) {
            check(authorizationSource is RoomCurrentLocalAuthorizationSource && authorizationSource.ownsPhysicalRegistry(physicalInstructionRegistry))
            check(physicalInstructionRegistry.bindKernel(this, clock))
        }
        // A handler cannot bypass another installed physical profile by claiming to be ordinary.
        // Closed first-release raw facts/fences are ALWAYS protected, including when every
        // handler declaration is accidentally empty. Legacy NEW reservation starts refuse;
        // positive recovery and source-proven historical Record/Apply stay distinct.
        val physicalKinds = PhysicalRecordingProtectedEffects.kinds + handlers.flatMap { it.physicalRecordingKinds }
        val physicalClaims = PhysicalRecordingProtectedEffects.claims + handlers.flatMap { it.physicalRecordingClaimNamespaces }
        require(readHandlers.size <= 256 && readHandlers.map { it.key }.toSet().size == readHandlers.size)
        this.readHandlers = readHandlers.associateBy { it.key }
        require(nativeOriginalImports.size <= NativeOriginalDomain.entries.size &&
            nativeOriginalImports.map { it.domain }.distinct().size == nativeOriginalImports.size)
        require(nativeOriginalImports.all { it.domain.command in this.handlers })
        val nativeImportsByDomain = nativeOriginalImports.associateBy { it.domain }
        physicalCoordinator = AtomicMasterPhysicalRecordingCoordinator(
            this, database, dao, scope, authority, this.handlers, authorizationSource, runtimeVerifier, clock,
            physicalRecordingGate, physicalInstructionRegistry, runtimeHistoryOwner,
            physicalKinds, physicalClaims, physicalAuthorizers,
        )
        physicalService = physicalCoordinator.serviceLatch
        changefeedReader = AtomicMasterChangefeedReader(
            this, database, dao, scope, authority, this.readHandlers,
            authorizationSource, runtimeVerifier, clock, physicalCoordinator.serviceLatch,
        )
        rpcBusinessAuthorizer = AtomicMasterRpcBusinessAuthorizer(
            this, database, dao, scope, authority, this.handlers, this.readHandlers,
            authorizationSource, runtimeVerifier, clock, physicalCoordinator.serviceLatch, changefeedReader,
        )
        nativeOriginalImporter = AtomicMasterNativeOriginalImporter(
            this, database, dao, scope, authority, this.handlers, nativeImportsByDomain, clock, fault,
            physicalRecordingGate, physicalInstructionRegistry, runtimeHistoryOwner, stockProjection, physicalCoordinator,
        )
        commandPersister = AtomicMasterCommandPersister(
            this, database, dao, scope, authority, this.handlers, permanence, historyAttributionSupport,
            runtimeVerifier, clock, fault, approvalSource, runtimeHistoryOwner, stockProjection,
            retailReturnIssueHistory, retailReturnEntitlementWitness, retailReturnEntitlementReplay,
            localDisplayDelivery, physicalCoordinator,
        )
        readAndLookupExecutor = AtomicMasterReadAndLookupExecutor(
            this, database, dao, scope, authority, this.handlers, this.readHandlers,
            authorizationSource, runtimeVerifier, clock, localDisplayDelivery,
            physicalCoordinator, changefeedReader, rpcBusinessAuthorizer, commandPersister,
        )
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

    internal fun registerPhysicalEndpoint(endpoint: LocalMasterEndpoint): Any =
        physicalCoordinator.registerPhysicalEndpoint(endpoint)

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
            physicalCoordinator.endpointFlow.value === endpoint && endpoint.health.value == LocalMasterEndpointHealth.ACTIVE &&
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
            readHandlers[MASTER_LOCAL_DISPLAY_READ] === owner.reader && physicalCoordinator.endpointFlow.value === owner.endpoint &&
            owner.endpoint.health.value == LocalMasterEndpointHealth.ACTIVE && owner.history.operational &&
            physicalCoordinator.serviceLatch.current()
    }

    /** Called at the actual fresh worker before authentication/Room, never by a request/provider. */
    internal fun capturePhysicalWorker(endpoint: LocalMasterEndpoint, registration: Any, context: CoroutineContext): PhysicalRecordingOwnedIngress =
        physicalCoordinator.capturePhysicalWorker(endpoint, registration, context)

    internal fun denyPhysicalRecording() {
        physicalCoordinator.denyService()
        nativeOriginalImporter.denyCalls()
    }

    internal fun remotePhysicalAction(request: MutationRequest): PhysicalRecordingAction? =
        physicalCoordinator.remotePhysicalAction(request)

    internal fun physicalActionsFor(endpoint: LocalMasterEndpoint): LocalMasterPhysicalActions? =
        physicalCoordinator.physicalActionsFor(endpoint)

    internal fun physicalRemoteGateFor(endpoint: LocalMasterEndpoint): PhysicalRecordingRemoteGate? =
        physicalCoordinator.physicalRemoteGateFor(endpoint)

    internal fun ownsPhysicalInvocation(endpoint: LocalMasterEndpoint, gate: PhysicalRecordingExecutionGate, binding: PhysicalRecordingInvocationBinding): Boolean =
        physicalCoordinator.ownsPhysicalInvocation(endpoint, gate, binding)

    internal fun ownsPhysicalInstruction(endpoint: LocalMasterEndpoint, gate: PhysicalRecordingExecutionGate, binding: PhysicalInstructionNativeBinding): Boolean =
        physicalCoordinator.ownsPhysicalInstruction(endpoint, gate, binding)

    internal fun newPhysicalRequestLifetime(endpoint: LocalMasterEndpoint): PhysicalInteractiveRequestLifetime =
        physicalCoordinator.newPhysicalRequestLifetime(endpoint)

    private fun physicalWorkerCurrent(ingress: PhysicalRecordingOwnedIngress, context: CoroutineContext): Boolean =
        physicalCoordinator.physicalWorkerCurrent(ingress, context)

    internal fun nativeOriginalIntakeFor(endpoint: LocalMasterEndpoint): NativeOriginalIntake? =
        nativeOriginalImporter.nativeOriginalIntakeFor(endpoint)

    internal fun ownsNativeOriginalIntake(endpoint: LocalMasterEndpoint, intake: NativeOriginalIntake): Boolean =
        nativeOriginalImporter.ownsNativeOriginalIntake(endpoint, intake)

    internal fun acceptsNativeOriginal(endpoint: LocalMasterEndpoint, intake: NativeOriginalIntake): Boolean =
        nativeOriginalImporter.acceptsNativeOriginal(endpoint, intake)

    internal suspend fun enqueueRetainedNativeOriginals(intake: NativeOriginalIntake, ingress: PhysicalRecordingOwnedIngress): NativeOriginalWorkerResult =
        nativeOriginalImporter.enqueueRetainedNativeOriginals(intake, ingress)

    internal suspend fun importNativeOriginalFromOwnedIngress(intake: NativeOriginalIntake, locator: NativeOriginalIntakeLocator, ingress: PhysicalRecordingOwnedIngress): NativeOriginalWorkerResult =
        nativeOriginalImporter.importNativeOriginalFromOwnedIngress(intake, locator, ingress)

    internal suspend fun importNativeOriginalInFrame(frame: RoomRuntimeHistoryFrame, invocation: NativeOriginalIntakeInvocation, lease: NativeOriginalRetainedLease): NativeOriginalHistoryBodyResult =
        nativeOriginalImporter.importNativeOriginalInFrame(frame, invocation, lease)

    internal suspend fun captureNativeOriginalSources(invocation: NativeOriginalIntakeInvocation, source: NativeOriginalIntakeSource, requirement: StoredBytes, encodedCertificate: StoredBytes): NativeOriginalSourceData? =
        nativeOriginalImporter.captureNativeOriginalSources(invocation, source, requirement, encodedCertificate)

    internal fun approvalCommandPreparation(): LocalApprovalCommandPreparation =
        commandPersister.approvalCommandPreparation()

    public suspend fun snapshot(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile, selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1? = null): LocalMasterChangesReplyV1 =
        changefeedReader.snapshot(principal, profile, selection, expectedCut)

    public suspend fun pull(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile, selection: ReadRequest, cursor: LocalMasterChangeCursorV1): LocalMasterChangesReplyV1 =
        changefeedReader.pull(principal, profile, selection, cursor)

    internal suspend fun snapshotRpcBusiness(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile, selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?, audience: RoomLocalDisplayRpcAudience): LocalMasterChangesReplyV1 =
        changefeedReader.snapshotRpcBusiness(principal, profile, selection, expectedCut, audience)

    internal suspend fun pullRpcBusiness(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile, selection: ReadRequest, cursor: LocalMasterChangeCursorV1, audience: RoomLocalDisplayRpcAudience): LocalMasterChangesReplyV1 =
        changefeedReader.pullRpcBusiness(principal, profile, selection, cursor, audience)

    internal suspend fun snapshotRpcOriginal(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile, selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?, resource: LocalMasterRpcResourceSession, verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesReplyV1 =
        changefeedReader.snapshotRpcOriginal(credentials, profile, selection, expectedCut, resource, verifier)

    internal suspend fun pullRpcOriginal(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile, selection: ReadRequest, cursor: LocalMasterChangeCursorV1, resource: LocalMasterRpcResourceSession, verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesReplyV1 =
        changefeedReader.pullRpcOriginal(credentials, profile, selection, cursor, resource, verifier)

    public suspend fun snapshotBatch(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile, selections: List<ReadRequest>): LocalMasterChangesBatchReplyV1 =
        changefeedReader.snapshotBatch(principal, profile, selections)

    internal suspend fun snapshotBatchRpcOriginal(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile, selections: List<ReadRequest>, resource: LocalMasterRpcResourceSession, verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesBatchReplyV1 =
        changefeedReader.snapshotBatchRpcOriginal(credentials, profile, selections, resource, verifier)

    public suspend fun pullBatch(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile, items: List<LocalMasterChangesPullItemV1>): LocalMasterChangesPullBatchReplyV1 =
        changefeedReader.pullBatch(principal, profile, items)

    internal suspend fun pullBatchRpcOriginal(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile, items: List<LocalMasterChangesPullItemV1>, resource: LocalMasterRpcResourceSession, verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesPullBatchReplyV1 =
        changefeedReader.pullBatchRpcOriginal(credentials, profile, items, resource, verifier)

    internal suspend fun authorizeChangesBusiness(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile, selections: List<ReadRequest>): LocalMasterChangesRpcAuthorizationV1 =
        changefeedReader.authorizeChangesBusiness(principal, profile, selections)

    internal suspend fun authorizeChangesBusinessAtWriter(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile, selections: List<ReadRequest>, resource: LocalMasterRpcResourceSession, verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesRpcAuthorizationV1 =
        changefeedReader.authorizeChangesBusinessAtWriter(credentials, profile, selections, resource, verifier)

    internal suspend fun authorizeChangesCapacity(principal: AuthenticatedPrincipal?, profile: LocalMasterRpcWorkflowProfile): LocalMasterChangesRpcAuthorizationV1 =
        changefeedReader.authorizeChangesCapacity(principal, profile)

    internal suspend fun authorizeChangesCapacityAtWriter(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile, resource: LocalMasterRpcResourceSession, verifier: RoomLocalAccessPrincipalVerifier): LocalMasterChangesRpcAuthorizationV1 =
        changefeedReader.authorizeChangesCapacityAtWriter(credentials, profile, resource, verifier)

    public suspend fun read(principal: AuthenticatedPrincipal?, request: ReadRequest): ReadReply =
        readInternal(principal, request, null)

    internal suspend fun readAtWriter(credentials: LocalGatewayCredentials, request: ReadRequest, verifier: RoomLocalAccessPrincipalVerifier): ReadReply =
        readAndLookupExecutor.readAtWriter(credentials, request, verifier)

    internal suspend fun readRpcBusiness(principal: AuthenticatedPrincipal?, request: ReadRequest, audience: RoomLocalDisplayRpcAudience): ReadReply =
        readAndLookupExecutor.readRpcBusiness(principal, request, audience)

    internal suspend fun readInternal(requestPrincipal: AuthenticatedPrincipal?, request: ReadRequest, rpcAudience: RoomLocalDisplayRpcAudience?, changes: ChangesRead? = null, authentication: OriginalReadAuthentication? = null): ReadReply =
        readAndLookupExecutor.readInternal(requestPrincipal, request, rpcAudience, changes, authentication)

    public suspend fun execute(principal: AuthenticatedPrincipal?, request: MutationRequest): MutationReply =
        executeInternal(principal, request, null)

    internal suspend fun executeFromOwnedIngress(
        principal: AuthenticatedPrincipal?,
        request: MutationRequest,
        ingress: PhysicalRecordingOwnedIngress,
        allowForeignSupervisorAudit: Boolean = true,
    ): MutationReply =
        executeInternal(principal, request, ingress, allowForeignSupervisorAudit = allowForeignSupervisorAudit)

    internal suspend fun executeLanBusinessVerifiedAtWriter(
        credentials: LocalGatewayCredentials,
        request: MutationRequest,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LanBusinessExecuteResult? {
        if (request.actionApprovalId != null || !permitsBorrowedLocalLookup(verifier)) return null
        if (retailCashierPreview || !LocalMasterLanBusinessRpcKeysV1.accepts(request.command)) return null
        val handler = handlers[request.command] ?: return null
        val normalized = try { handler.normalize(request.payload) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return null }
        try { if (handler.physicalRecordingAction(normalized) != null) return null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return null }
        val genBefore = database.runtimeHistoryOwner?.currentHistoryGeneration ?: -1L
        val caller = CommandExecutionCaller.AtWriter(credentials, verifier, stagedIdentity = null)
        val kernelReply = executeTransaction(
            caller, request, handler, normalized, null, false, null,
            allowForeignSupervisorAudit = false,
            verifyLanBusinessRecoveryDisclosure = true,
        )
        val genAfter = database.runtimeHistoryOwner?.currentHistoryGeneration ?: -1L
        val published = publish(kernelReply, request.operationId)
        val verifiedGen = if (kernelReply is KernelReply.Recorded && kernelReply.lanRecoveryDisclosureVerified &&
            genBefore >= 0L && genAfter >= 0L &&
            ((!kernelReply.replayed && genAfter == genBefore + 1L) || (kernelReply.replayed && genAfter == genBefore))
        ) genAfter else -1L
        return LanBusinessExecuteResult(
            reply = published,
            recoveryDisclosureVerified = verifiedGen >= 0L,
            verifiedHistoryGeneration = verifiedGen,
        )
    }

    internal suspend fun executeOrdinaryCollectionAtWriter(
        credentials: LocalGatewayCredentials,
        request: MutationRequest,
        verifier: RoomLocalAccessPrincipalVerifier,
        stagedIdentity: OperationIdentity? = null,
        allowForeignSupervisorAudit: Boolean = true,
    ): MutationReply? {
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
        return publish(
            executeTransaction(
                caller, request, handler, normalized, null, false, null,
                allowForeignSupervisorAudit = allowForeignSupervisorAudit,
            ),
            request.operationId,
        )
    }

    internal suspend fun startPhysicalFromOwnedIngress(principal: AuthenticatedPrincipal?, request: MutationRequest, lifetime: PhysicalInteractiveRequestLifetime, ingress: PhysicalRecordingOwnedIngress): PhysicalFreshStartReply =
        physicalCoordinator.startPhysical(principal, request, lifetime, ingress)

    internal suspend fun startRetailPaymentAtWriter(credentials: LocalGatewayCredentials, request: MutationRequest, lifetime: PhysicalInteractiveRequestLifetime, ingress: PhysicalRecordingOwnedIngress, verifier: RoomLocalAccessPrincipalVerifier): PhysicalFreshStartReply? =
        physicalCoordinator.startRetailPaymentAtWriter(credentials, request, lifetime, ingress, verifier)

    internal suspend fun publishPhysicalFromOwnedIngress(principal: AuthenticatedPrincipal?, offer: PhysicalInstructionOffer, lifetime: PhysicalInteractiveRequestLifetime, ingress: PhysicalRecordingOwnedIngress): PhysicalInstructionReply =
        physicalCoordinator.publishPhysicalFromOwnedIngress(principal, offer, lifetime, ingress)

    internal fun invalidatePhysicalBeforeWrite(operationId: OperationId, aggregates: Set<AggregateKey>, claims: Set<ClaimKey>, preparedResources: Set<RecoveryResourceKey>) =
        physicalCoordinator.invalidatePhysicalBeforeWrite(operationId, aggregates, claims, preparedResources)

    internal suspend fun executeRpcBusiness(
        principal: AuthenticatedPrincipal?,
        request: MutationRequest,
        audience: RoomLocalDisplayRpcAudience,
        ingress: PhysicalRecordingOwnedIngress? = null,
    ): MutationReply {
        val access = audience.access as? LocalMasterRpcBusinessAccess.Execute
            ?: return MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED)
        if (access.profile != LocalMasterRpcWorkflowProfile.KITCHEN || access.request.operationId != request.operationId ||
            access.request.command != request.command || access.request.payload != request.payload ||
            request.actionApprovalId != null) return MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED)
        val result = executeInternal(principal, request, ingress, rpcAudience = audience)
        return if (result is MutationReply.Recorded && !rpcDisplayCurrent(audience))
            MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED) else result
    }

    internal suspend fun executeInternal(
        authenticated: AuthenticatedPrincipal?,
        request: MutationRequest,
        ingress: PhysicalRecordingOwnedIngress?,
        interactiveLifetime: PhysicalInteractiveRequestLifetime? = null,
        rpcAudience: RoomLocalDisplayRpcAudience? = null,
        writerCaller: CommandExecutionCaller.AtWriter? = null,
        allowForeignSupervisorAudit: Boolean = true,
    ): MutationReply {
        fun deferred(reason: DeferredReason): MutationReply {
            if (reason == DeferredReason.PHYSICAL_RECORDING_HELD)
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PHYSICAL_CLIENT_NATIVE_ACQUIRE, IllegalStateException())
            if (reason == DeferredReason.STORAGE_UNCERTAIN) physicalCoordinator.denyService()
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
            null, false, null, rpcAudience, allowForeignSupervisorAudit = allowForeignSupervisorAudit), request.operationId)
        if (rpcAudience != null) return deferred(DeferredReason.AUTHORIZATION_DENIED)
        // Native-free, real domain preflight. Positive operation+journal recovery occurs first
        // and remains available even when no endpoint/native owner exists or capacity is full.
        if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_PREFLIGHT_ENTERED)
        val first = executeTransaction(caller, request, handler, normalized, physicalAction, true, null)
        if (physicalAction.isStart()) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_START_PREFLIGHT_RETURNED)
        if (first !is KernelReply.PhysicalAdmission) return publish(first, request.operationId)
        if (ingress == null || !physicalWorkerCurrent(ingress, currentCoroutineContext()) || !physicalCoordinator.serviceLatch.current()) {
            return deferred(DeferredReason.PHYSICAL_RECORDING_HELD)
        }
        return physicalCoordinator.executePhysicalCommand(
            request = request,
            handler = handler,
            normalized = normalized,
            physicalAction = physicalAction,
            first = first,
            ingress = ingress,
            interactiveLifetime = interactiveLifetime,
            deferred = ::deferred,
        )
    }

    internal fun publish(reply: KernelReply, operationId: OperationId): MutationReply = when (reply) {
        is KernelReply.Recorded -> recorded(reply.row, reply.replayed)
        is KernelReply.Deferred -> {
            if (reply.reason == DeferredReason.STORAGE_UNCERTAIN) physicalCoordinator.denyService()
            MutationReply.Deferred(operationId, reply.reason)
        }
        KernelReply.Conflict -> MutationReply.IdentityConflict(operationId)
        is KernelReply.PhysicalAdmission -> error("Physical preflight is not a public result")
    }

    internal suspend fun transactionView(
        connection: Transactor,
        principal: LocalEmployeePrincipal,
        physicalTrace: PhysicalInstructionReadTrace? = null,
    ): TransactionView =
        TransactionView.forWriter(scope, dao, database, connection, currentCoroutineContext(), principal, physicalTrace).also {
            it.bindSerialRegistrationClock(this, database, clock)
            nativeBusinessPublicationTrust?.let { trust -> it.bindNativeBusinessPublicationTrust(this, database, trust) }
            stockProjection?.let { codec -> it.bindStock(this, database, codec) }
            localDisplayDelivery.value?.let { owner -> it.bindLocalDisplayDelivery(this, database, owner) }
        }

    internal suspend fun executeTransaction(
        caller: CommandExecutionCaller,
        request: MutationRequest,
        handler: MasterCommandHandler,
        normalized: StoredBytes,
        physicalAction: PhysicalRecordingAction?,
        preflight: Boolean,
        ticket: PhysicalRecordingTicket?,
        rpcAudience: RoomLocalDisplayRpcAudience? = null,
        allowForeignSupervisorAudit: Boolean = true,
        verifyLanBusinessRecoveryDisclosure: Boolean = false,
    ): KernelReply {
        // Captured only inside the transaction; converted to a public result AFTER
        // useWriterConnection returns, including outer COMMIT/invalidation failures.
        val callerContext = currentCoroutineContext()
        var verification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
        var activeView: TransactionView? = null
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
                    activeView = view
                    try {
                        rpcAudience?.let { view.bindLocalDisplayRpcAudience(it) }
                        val reply = run transactionBody@ {
                            val stagedSubmission = caller is CommandExecutionCaller.AtWriter && caller.stagedIdentity != null
                            val canReuseStagedPolicy = (stagedSubmission || verifyLanBusinessRecoveryDisclosure) &&
                                authorizationSource is RoomCurrentLocalAuthorizationSource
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
                            if (streamingPlanCommand) view.bindStockPlanCheckpoint()
                            view.bindBusinessPointCheckpoint()
                            val settledOriginal = view.settledOriginalForKernel(request.operationId)
                            val existing = commandPersister.retainedOperation(settledOriginal)
                            var preWriteSourceRequirements: List<com.ukkera.pos.security.AuthorizationRequirement>? = null
                            val executed = if (existing != null) {
                                readAndLookupExecutor.recoverRetainedResult(
                                    existing, settledOriginal, request, handler, normalized, digest, identity,
                                    principal, provider, actionPolicy, view, rpcAudience,
                                    allowForeignSupervisorAudit = allowForeignSupervisorAudit,
                                )
                            } else {
                                if (stagedSubmission) {
                                    val currentPolicy = stagedPolicy
                                    val recoveryProvider = if (currentPolicy == null) provider else
                                        CurrentAuthorizationProvider { actor -> currentPolicy.takeIf { actor === principal } }
                                    if (recoveryPolicy(recoveryProvider).authorize(principal, scope, principal.actorId,
                                            request.operationId) !is ResultRecoveryDecision.Allowed)
                                        return@transactionBody KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
                                }
                                commandPersister.prepareAndPersistCommand(
                                    connection, selected, request, handler, normalized, view, branch,
                                    streamingPlanCommand, actionPolicy, physicalAction, preflight, ticket, rpcAudience,
                                    onBeforePersistPrepared = if (verifyLanBusinessRecoveryDisclosure &&
                                        !preflight && physicalAction == null && rpcAudience == null &&
                                        handler is LocalMasterRpcRetainedResultSourceAccessProvider &&
                                        handler !is LocalMasterRpcRetainedOriginalAccessProvider
                                    ) {
                                        {
                                            preWriteSourceRequirements = rpcBusinessAuthorizer
                                                .capturePreWriteLanBusinessSourceDisclosureRequirements(
                                                    principal = principal,
                                                    request = request,
                                                    handler = handler,
                                                    normalized = normalized,
                                                    digest = digest,
                                                    view = view,
                                                )
                                        }
                                    } else null,
                                )
                            }
                            if (verifyLanBusinessRecoveryDisclosure && executed is KernelReply.Recorded && !executed.replayed) {
                                val cachedPolicy = stagedPolicy
                                val verified = if (cachedPolicy == null) {
                                    false
                                } else {
                                    val disclosureProvider = CurrentAuthorizationProvider { actor ->
                                        cachedPolicy.takeIf { actor === principal }
                                    }
                                    val disclosurePolicy = AuthorizationPolicy(disclosureProvider)
                                    try {
                                        rpcBusinessAuthorizer.verifyLanBusinessExecuteDisclosureInTransaction(
                                            principal = principal,
                                            provider = disclosureProvider,
                                            policy = disclosurePolicy,
                                            request = request,
                                            handler = handler,
                                            normalized = normalized,
                                            digest = digest,
                                            committed = executed.row.outcome == "committed",
                                            replayed = executed.replayed,
                                            preWriteSourceRequirements = preWriteSourceRequirements,
                                        )
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        false
                                    }
                                }
                                executed.copy(lanRecoveryDisclosureVerified = verified)
                            } else executed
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
                            rollback(KernelReply.Deferred(DeferredReason.PRECONDITION_EXPIRED))
                        }
                        if (reply is KernelReply.Recorded && !reply.replayed && deadline != null) {
                            runtimeHistoryOwner?.let { owner ->
                                checkNotNull(owner.frameFor(connection)).captureFinalDeadlineNow(
                                    request.operationId, digest, deadline, checkNotNull(finalWall),
                                )
                            }
                        }
                        reply
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        rollback(KernelReply.Deferred(DeferredReason.CURRENT_SOURCE_UNAVAILABLE))
                    } catch (_: PhysicalRecordingFinalDenied) {
                        rollback(KernelReply.Deferred(DeferredReason.PHYSICAL_RECORDING_HELD))
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED))
                    } finally {
                        view.close()
                    }
                }
            }
            if (!preflight && stored is KernelReply.Recorded && !stored.replayed) {
                fault.at(StoreFaultPoint.AFTER_COMMIT)
            }
            currentCoroutineContext().ensureActive()
            if (verification?.currentAfterRelease() == false) KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
            else stored
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: NativeRoomWorkBusyBeforeSubmission) {
            KernelReply.Deferred(DeferredReason.SERVICE_BUSY)
        } catch (failure: Exception) {
            val cause = activeView?.diagnosticCause ?: failure
            if (physicalAction?.isStart() == true) reportPhysicalRecordingFailure(cause)
            KernelReply.Deferred(DeferredReason.STORAGE_UNCERTAIN)
        }
    }

    public suspend fun lookup(principal: AuthenticatedPrincipal?, identity: OperationIdentity): LookupReply =
        readAndLookupExecutor.lookupInternal(principal, identity, null)

    internal suspend fun lookupRpcBusiness(principal: AuthenticatedPrincipal?, identity: OperationIdentity, audience: RoomLocalDisplayRpcAudience): LookupReply =
        readAndLookupExecutor.lookupRpcBusiness(principal, identity, audience)

    internal fun permitsBorrowedLocalLookup(verifier: RoomLocalAccessPrincipalVerifier): Boolean =
        readAndLookupExecutor.permitsBorrowedLocalLookup(verifier)

    internal suspend fun lookupAtWriter(credentials: LocalGatewayCredentials, identity: OperationIdentity, verifier: RoomLocalAccessPrincipalVerifier): LookupReply =
        readAndLookupExecutor.lookupAtWriter(credentials, identity, verifier)

    internal suspend fun lookupLanBusinessVerifiedAtWriter(
        credentials: LocalGatewayCredentials,
        identity: OperationIdentity,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LanBusinessLookupResult? =
        readAndLookupExecutor.lookupLanBusinessVerifiedAtWriter(credentials, identity, resource, verifier)

    internal fun acceptsLanBusinessExecuteShape(request: MutationRequest): Boolean =
        rpcBusinessAuthorizer.acceptsLanBusinessExecuteShape(request)

    internal suspend fun authorizeRpcBusiness(principal: AuthenticatedPrincipal?, access: LocalMasterRpcBusinessAccess, requireRecovery: Boolean, rpcAudience: RoomLocalDisplayRpcAudience? = null): LocalMasterRpcAccessResult =
        rpcBusinessAuthorizer.authorizeRpcBusiness(principal, access, requireRecovery, rpcAudience)

    internal suspend fun authorizeRpcBusinessAtWriter(credentials: LocalGatewayCredentials, access: LocalMasterRpcBusinessAccess, requireRecovery: Boolean, resource: LocalMasterRpcResourceSession, verifier: RoomLocalAccessPrincipalVerifier): LocalMasterRpcAccessResult =
        rpcBusinessAuthorizer.authorizeRpcBusinessAtWriter(credentials, access, requireRecovery, resource, verifier)

    internal fun rpcDisplayCurrent(audience: RoomLocalDisplayRpcAudience): Boolean =
        audience.current() && localDisplayDelivery.value?.current() == true

    internal fun recoveryPolicy(provider: CurrentAuthorizationProvider): ResultRecoveryPolicy =
        readAndLookupExecutor.recoveryPolicy(provider)

    internal fun recoveryState(branch: BranchRow): RecoveryAdmissionState = Json.decodeFromString<RecoveryAdmissionState>(branch.recoveryJson).also {
        check(it.branchId == scope.branchId)
    }

    internal fun observe(row: BranchRow, recovery: RecoveryAdmissionState): BranchObservation = BranchObservation(scope,
        AuthorityIdentity(DomainId(row.assignmentId), DomainId(row.deviceId), Revision(row.epoch)), Revision(row.revision), JournalSequence(row.sequence),
        PayloadDigest(row.journalHash), recovery.revision, runtimeHistoryOwner?.activeFrameForStore(this))

    internal fun recorded(row: OperationRow, replayed: Boolean, physicalStart: PhysicalRecordingCommittedStart? = null): MutationReply.Recorded =
        commandPersister.recorded(row, replayed, physicalStart)
}

internal sealed interface CommandExecutionCaller {
    class Existing(val principal: LocalEmployeePrincipal, val digest: PayloadDigest, val identity: OperationIdentity) : CommandExecutionCaller
    class AtWriter(
        val credentials: LocalGatewayCredentials,
        val verifier: RoomLocalAccessPrincipalVerifier,
        val interactiveStart: PhysicalInteractiveRequestLifetime? = null,
        val stagedIdentity: OperationIdentity? = null,
    ) : CommandExecutionCaller
}

internal sealed interface KernelReply {
    data class Recorded(
        val row: OperationRow,
        val replayed: Boolean,
        val mustCommitBefore: UtcInstant? = null,
        val physicalOutcome: PhysicalRecordingOutcome? = null,
        val journalHash: PayloadDigest? = null,
        val lanRecoveryDisclosureVerified: Boolean = false,
    ) : KernelReply
    class PhysicalAdmission(val admission: PhysicalRecordingAdmission, val caller: CommandExecutionCaller.Existing) : KernelReply
    data class Deferred(val reason: DeferredReason) : KernelReply
    data object Conflict : KernelReply
}

/**
 * In-process LAN_BUSINESS execute result carrying the exact post-commit history generation when
 * recovery disclosure was verified inside the same writer transaction. Never serialized on wire
 * and never an access grant.
 */
public class LanBusinessExecuteResult internal constructor(
    public val reply: MutationReply,
    public val recoveryDisclosureVerified: Boolean,
    public val verifiedHistoryGeneration: Long,
) {
    override fun toString(): String = "LanBusinessExecuteResult([REDACTED])"
}

/**
 * In-process LAN_BUSINESS lookup result carrying the exact verified history generation when
 * lookup authorization + recovery disclosure + lookup completed in a single read-only transaction.
 * Never serialized on wire and never an access grant.
 */
public class LanBusinessLookupResult internal constructor(
    public val reply: LookupReply,
    public val recoveryDisclosureVerified: Boolean,
    public val verifiedHistoryGeneration: Long,
) {
    override fun toString(): String = "LanBusinessLookupResult([REDACTED])"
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

/** Evidence-v1 adapter bound; the general UtcInstant scalar deliberately has a wider range. */
internal fun requireEvidenceV1Time(time: UtcInstant) {
    val text = time.canonicalString()
    require(text.length >= 20 && text[4] == '-' && text.take(4).all { it in '0'..'9' }) {
        "Evidence-v1 supports UTC years 0000..9999 only"
    }
}

internal const val MAX_FRAMED_FIELDS: Int = 1024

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
