package com.ukkera.pos.database

import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.ActionBinding
import com.ukkera.pos.security.AuthenticatedPrincipal
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationDecision
import com.ukkera.pos.security.AuthorizationPolicy
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CurrentAuthorizationProvider
import com.ukkera.pos.security.LimitUse
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.OwnerConstraint
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.ResultRecoveryDecision
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException
import kotlin.text.CharacterCodingException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Cohesive RPC business authorization, profile policy evaluation, and retained-original
 * disclosure requirement resolver extracted from [AtomicMasterStore].
 */
internal class AtomicMasterRpcBusinessAuthorizer(
    private val store: AtomicMasterStore,
    private val database: MasterRoomDatabase,
    private val dao: MasterDao,
    private val scope: BranchScope,
    private val authority: AuthorityIdentity,
    private val handlers: Map<CommandKey, MasterCommandHandler>,
    private val readHandlers: Map<ReadKey, MasterReadHandler>,
    private val authorizationSource: TransactionAuthorizationSource,
    private val runtimeVerifier: MasterRuntimeVerifier,
    private val clock: MasterClock,
    private val physicalService: PhysicalRecordingServiceLatch,
    private val changefeed: AtomicMasterChangefeedReader,
) {
    suspend fun authorizeRpcBusiness(
        principal: AuthenticatedPrincipal?,
        access: LocalMasterRpcBusinessAccess,
        requireRecovery: Boolean,
        rpcAudience: RoomLocalDisplayRpcAudience? = null,
    ): LocalMasterRpcAccessResult =
        authorizeRpcBusinessInternal(principal, access, requireRecovery, rpcAudience, null)

    /** Pure in-memory LAN_BUSINESS execute shape/profile/non-physical gate (0 Room loans). */
    fun acceptsLanBusinessExecuteShape(request: MutationRequest): Boolean {
        if (store.retailCashierPreview || request.actionApprovalId != null) return false
        val profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS
        if (!RpcWorkflowProfileMatcher.acceptsCommand(profile, request.command)) return false
        val handler = handlers[request.command] ?: return false
        if (handler !is LocalMasterRpcRetainedOriginalAccessProvider &&
            handler !is LocalMasterRpcRetainedResultSourceAccessProvider &&
            handler !is LocalMasterRpcRetainedResultAccessProvider
        ) return false
        return try {
            val normalized = handler.normalize(request.payload)
            handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(profile, request.command, normalized, handler), normalized) &&
                handler.physicalRecordingAction(normalized) == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: CharacterCodingException) {
            false
        }
    }

    suspend fun authorizeRpcBusinessAtWriter(
        credentials: LocalGatewayCredentials,
        access: LocalMasterRpcBusinessAccess,
        requireRecovery: Boolean,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LocalMasterRpcAccessResult {
        if ((access.profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS && access.profile != LocalMasterRpcWorkflowProfile.WAREHOUSES) ||
            !verifier.belongsTo(database, authorizationSource)
        ) return LocalMasterRpcAccessResult.DENIED
        return authorizeRpcBusinessInternal(
            null, access, requireRecovery, null, OriginalReadAuthentication(credentials, resource, verifier),
        )
    }

    private suspend fun authorizeRpcBusinessInternal(
        requestPrincipal: AuthenticatedPrincipal?,
        access: LocalMasterRpcBusinessAccess,
        requireRecovery: Boolean,
        rpcAudience: RoomLocalDisplayRpcAudience?,
        authentication: OriginalReadAuthentication?,
    ): LocalMasterRpcAccessResult {
        if (store.retailCashierPreview) return LocalMasterRpcAccessResult.UNAVAILABLE
        if (authentication == null && (requestPrincipal !is LocalEmployeePrincipal || requestPrincipal.scope != scope ||
            requestPrincipal.authenticationPurpose != AuthenticationPurpose.INTERACTIVE)
        ) return LocalMasterRpcAccessResult.DENIED
        // Decode untrusted request bodies before entering the writer. A malformed typed
        // request is denied; it must not retire unrelated endpoint/native business work.
        val profile = access.profile
        fun refusedAccess(): Boolean {
            if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_AUTHORIZATION, IllegalStateException())
            return false
        }
        if (profile == LocalMasterRpcWorkflowProfile.KITCHEN &&
            (rpcAudience == null || rpcAudience.access !== access)
        ) return LocalMasterRpcAccessResult.DENIED
        val selectedNormalized = try {
            when (access) {
                is LocalMasterRpcBusinessAccess.Read -> {
                    if (!RpcWorkflowProfileMatcher.acceptsRead(profile, access.request.query))
                        return LocalMasterRpcAccessResult.DENIED
                    val handler = readHandlers[access.request.query] ?: return LocalMasterRpcAccessResult.DENIED
                    handler.normalize(access.request.payload).also {
                        if (!handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(profile, access.request.query, it, handler), it))
                            return LocalMasterRpcAccessResult.DENIED
                    }
                }
                is LocalMasterRpcBusinessAccess.Execute -> {
                    if (access.request.actionApprovalId != null) return LocalMasterRpcAccessResult.DENIED
                    if (!RpcWorkflowProfileMatcher.acceptsCommand(profile, access.request.command))
                        return LocalMasterRpcAccessResult.DENIED
                    val handler = handlers[access.request.command] ?: return LocalMasterRpcAccessResult.DENIED
                    if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        handler !is LocalMasterRpcRetainedOriginalAccessProvider &&
                        handler !is LocalMasterRpcRetainedResultSourceAccessProvider &&
                        handler !is LocalMasterRpcRetainedResultAccessProvider
                    ) return LocalMasterRpcAccessResult.DENIED
                    handler.normalize(access.request.payload).also {
                        if (!handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(profile, access.request.command, it, handler), it))
                            return LocalMasterRpcAccessResult.DENIED
                        if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                            handler.physicalRecordingAction(it) != null
                        ) return LocalMasterRpcAccessResult.DENIED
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
                requireDurableReadConnection(database, connection)
                connection.withTransaction(store.readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = changefeed.authenticateOriginalRead(
                            connection, authentication, requestContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null,
                        ) ?: rollback(LocalMasterRpcAccessResult.DENIED)
                        readVerification = verified
                        verified.principal
                    }
                    val view = store.transactionView(connection, principal)
                    try {
                        rpcAudience?.let { view.bindLocalDisplayRpcAudience(it) }
                        val allowed = run checkAccess@ {
                            var initialRead = readVerification
                            val provider = CurrentAuthorizationProvider { actor ->
                                val borrowed = initialRead
                                initialRead = null
                                val source = authorizationSource
                                if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                    database.runtimeHistoryOwner != null
                                ) {
                                    view.currentLocalAuthorization(source, actor, borrowed)
                                } else {
                                    source.current(actor, view)
                                }
                            }
                            val policy = AuthorizationPolicy(provider)
                            if (policy.currentIdentityDenial(principal) != null) return@checkAccess refusedAccess()
                            val branch = dao.branch(scope.storageKey()) ?: return@checkAccess refusedAccess()
                            val recovery = store.recoveryState(branch)
                            val observed = store.observe(branch, recovery)
                            if (!branch.writable || observed.authority != authority ||
                                runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED
                            ) return@checkAccess refusedAccess()
                            view.bindBusinessPointCheckpoint()
                            val ordinaryLanBusiness = !store.retailCashierPreview &&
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
                                        (request.query == RETAIL_CHECKOUT_STOCK_READ || request.query in STOCK_QUANTITY_CHECKOUT_READS)
                                    ) {
                                        view.bindCheckoutRead(CheckoutReadScope.STOCK_RESERVATION)
                                    }
                                    if (ordinaryLanBusiness && request.query in ORDINARY_RECORDED_PAYMENT_READS) {
                                        view.bindCashierRecordedPaymentRead()
                                    }
                                    if (ordinaryLanBusiness && request.query == RETAIL_ACCEPTED_RETURN_READ &&
                                        handler.supportsRecordedAcceptedReturnRead(normalized)
                                    ) {
                                        view.bindAcceptedReturnPaymentRead(principal.actorId)
                                    }
                                    val digest = queryDigest(scope, principal.actorId, request.query, normalized)
                                    val ready = when (val prepared = view.withLiteralRevalidationBatch {
                                        changefeed.prepareAuthorizedRead(principal, request, handler, normalized, digest, view, policy)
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
                                    if (requireRecovery && store.recoveryPolicy(provider).authorizeWithCurrentGrant(
                                            principal, scope, principal.actorId, request.operationId,
                                        ) !is ResultRecoveryDecision.Allowed
                                    ) return@checkAccess refusedAccess()
                                    val retained = if (profile in EXECUTE_RETAINED_LOOKUP_PROFILES ||
                                        (profile == LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS && requireRecovery)
                                    ) view.settledOriginalForKernel(request.operationId) else null
                                    if (retained != null) {
                                        view.bindStockPreparationCheckpoint()
                                        // A retained original uses its current typed disclosure rights;
                                        // the original mutation is never prepared again for disclosure.
                                        resolveExecuteRetainedRequirements(
                                            profile = profile,
                                            requireRecovery = requireRecovery,
                                            ordinaryLanBusiness = ordinaryLanBusiness,
                                            principal = principal,
                                            provider = provider,
                                            retained = retained,
                                            request = request,
                                            digest = digest,
                                            normalized = normalized,
                                            view = view,
                                        ) ?: return@checkAccess refusedAccess()
                                    } else {
                                        if (handler is MasterStreamingCommandHandler &&
                                            (request.command == StockStreamingCommandsV2.STOCK ||
                                                request.command == StockStreamingCommandsV2.COLLECTION)
                                        ) {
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
                                                physicalAction.startKind() == PhysicalRecordingStartKind.PAYMENT
                                            ) {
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
                                        identity.semanticDigestVersion != 1
                                    ) return@checkAccess refusedAccess()
                                    if (store.recoveryPolicy(provider).authorizeWithCurrentGrant(
                                            principal, scope, identity.originalActorId, identity.operationId,
                                        ) !is ResultRecoveryDecision.Allowed
                                    ) return@checkAccess refusedAccess()
                                    if (profile in DIRECT_LOOKUP_DISCLOSURE_PROFILES) {
                                        val original = view.settledOriginalForKernel(identity.operationId)
                                            ?: return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                        val lookupReqs = resolveDirectLookupRequirements(
                                            profile = profile,
                                            ordinaryLanBusiness = ordinaryLanBusiness,
                                            original = original,
                                            operationId = identity.operationId,
                                            originalActorId = identity.originalActorId,
                                            digest = PayloadDigest(identity.semanticSha256),
                                            view = view,
                                        ) ?: return@checkAccess refusedAccess()
                                        val permitted = lookupReqs.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }
                                        return@checkAccess if (profile == LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS) permitted
                                        else permitted.also { if (!it) refusedAccess() }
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
                                                ActionBinding(
                                                    scope.branchId, Revision(0), PayloadDigest(identity.semanticSha256),
                                                    identity.operationId, "report.export.audit",
                                                ),
                                            )
                                            if (policy.authorize(principal, requirement) !is AuthorizationDecision.Allowed)
                                                return@checkAccess refusedAccess()
                                        }
                                        return@checkAccess runtimeVerifier.absentOperation(observed, identity) == RuntimeVerification.VERIFIED
                                    }
                                    if (retained.nativeOriginalProvenance != null || retained.scope != scope ||
                                        retained.originalActorId != identity.originalActorId ||
                                        retained.semanticDigest.value != identity.semanticSha256
                                    ) return@checkAccess refusedAccess()
                                    if (profile == LocalMasterRpcWorkflowProfile.REPORTS &&
                                        !LocalMasterReportRpcKeysV1.accepts(retained.command)
                                    ) return@checkAccess refusedAccess()
                                    val handler = handlers[retained.command] ?: return@checkAccess refusedAccess()
                                    val normalized = handler.normalize(retained.normalized)
                                    if (normalized != retained.normalized || !handler.supportsRpcWorkflow(profile, normalized) ||
                                        semanticDigest(scope, retained.originalActorId, retained.command, normalized) != retained.semanticDigest
                                    ) return@checkAccess refusedAccess()
                                    if (profile == LocalMasterRpcWorkflowProfile.REPORTS) {
                                        // Auth-only preparation resolves the actual current export audit
                                        // resource with the original command identity. Never evaluate a
                                        // candidate, reinvoke Begin/Finish or refresh the stored source cut.
                                        val prepared = handler.prepare(
                                            normalized, view,
                                            CommandContext(
                                                scope, retained.originalActorId, identity.operationId,
                                                retained.command, retained.semanticDigest,
                                            ),
                                        )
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
                result == LocalMasterRpcAccessResult.ALLOWED && rpcAudience != null && !store.rpcDisplayCurrent(rpcAudience)
            ) LocalMasterRpcAccessResult.DENIED else result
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

    /**
     * Pre-write capture of retained-result-source disclosure requirements while [view] is still
     * completely unmutated inside the execute writer transaction. Handlers whose disclosure relies
     * on a post-write retained command return null and safely fall back to post-commit
     * authorizeBusiness(Success).
     */
    internal suspend fun capturePreWriteLanBusinessSourceDisclosureRequirements(
        principal: LocalEmployeePrincipal,
        request: MutationRequest,
        handler: MasterCommandHandler,
        normalized: StoredBytes,
        digest: PayloadDigest,
        view: CommandReadView,
    ): List<AuthorizationRequirement>? {
        if (request.actionApprovalId != null || !LocalMasterLanBusinessRpcKeysV1.accepts(request.command)) {
            return null
        }
        if (handler !is LocalMasterRpcRetainedResultSourceAccessProvider ||
            handler is LocalMasterRpcRetainedOriginalAccessProvider
        ) return null
        if (handler.physicalRecordingAction(normalized) != null) return null
        val handlerProfile = localMasterRpcHandlerProfile(
            LocalMasterRpcWorkflowProfile.LAN_BUSINESS, request.command, normalized, handler,
        )
        if (handlerProfile in setOf(LocalMasterRpcWorkflowProfile.KITCHEN, LocalMasterRpcWorkflowProfile.RETAIL_ORDERS)) {
            return null
        }
        if (!handler.supportsRpcWorkflow(handlerProfile, normalized)) return null
        val context = CommandContext(scope, principal.actorId, request.operationId, request.command, digest)
        return try {
            handler.rpcRetainedResultRequirements(handlerProfile, normalized, view, context)?.toList()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Verifies post-execute LAN_BUSINESS recovery disclosure inside the SAME committed writer
     * transaction (zero extra Room connection or principal auth). Returns false on any missing
     * recovery/disclosure permission or unsupported original so callers fall back to full
     * authorizeBusiness(requireRecovery = true) without ever rolling back a committed command.
     */
    internal suspend fun verifyLanBusinessExecuteDisclosureInTransaction(
        principal: LocalEmployeePrincipal,
        provider: CurrentAuthorizationProvider,
        policy: AuthorizationPolicy,
        request: MutationRequest,
        handler: MasterCommandHandler,
        normalized: StoredBytes,
        digest: PayloadDigest,
        committed: Boolean,
        replayed: Boolean,
        preWriteSourceRequirements: List<AuthorizationRequirement>? = null,
    ): Boolean {
        if (replayed || request.actionApprovalId != null || !LocalMasterLanBusinessRpcKeysV1.accepts(request.command)) {
            return false
        }
        if (handler.physicalRecordingAction(normalized) != null) return false
        if (store.recoveryPolicy(provider).authorizeWithCurrentGrant(
                principal, scope, principal.actorId, request.operationId,
            ) !is ResultRecoveryDecision.Allowed
        ) return false
        val handlerProfile = localMasterRpcHandlerProfile(
            LocalMasterRpcWorkflowProfile.LAN_BUSINESS, request.command, normalized, handler,
        )
        if (!handler.supportsRpcWorkflow(handlerProfile, normalized)) return false
        val context = CommandContext(scope, principal.actorId, request.operationId, request.command, digest)
        var allowEmptyRequirements = false
        val requirements: List<AuthorizationRequirement> = when {
            handler is LocalMasterRpcCommittedExecuteDisclosureProvider -> {
                val direct = handler.committedExecuteDisclosureRequirements(handlerProfile, normalized, committed, context)
                if (direct != null) {
                    allowEmptyRequirements = true
                    direct
                } else if (handler is LocalMasterRpcRetainedResultAccessProvider &&
                    handlerProfile in setOf(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, LocalMasterRpcWorkflowProfile.KITCHEN)
                ) {
                    handler.rpcRetainedResultRequirements(handlerProfile, normalized, context).toList()
                } else {
                    return false
                }
            }
            handler is LocalMasterRpcRetainedResultAccessProvider &&
                (handler !is LocalMasterRpcRetainedOriginalAccessProvider &&
                    handler !is LocalMasterRpcRetainedResultSourceAccessProvider ||
                    handlerProfile in setOf(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, LocalMasterRpcWorkflowProfile.KITCHEN)) ->
                handler.rpcRetainedResultRequirements(handlerProfile, normalized, context).toList()
            handler is LocalMasterRpcRetainedResultSourceAccessProvider &&
                handler !is LocalMasterRpcRetainedOriginalAccessProvider &&
                committed &&
                preWriteSourceRequirements != null ->
                preWriteSourceRequirements
            else -> return false
        }
        if ((!allowEmptyRequirements && requirements.isEmpty()) || requirements.size > 256) return false
        for (requirement in requirements) {
            if (requirement.scope != scope) return false
            val binding = requirement.binding ?: return false
            if (binding.operationId != request.operationId || binding.payloadDigest != digest) return false
        }
        return requirements.all { policy.authorize(principal, it) is AuthorizationDecision.Allowed }
    }

    internal suspend fun resolveLanBusinessDirectLookupRequirements(
        ordinaryLanBusiness: Boolean,
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        view: TransactionView,
    ): List<AuthorizationRequirement>? = resolveDirectLookupRequirements(
        profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
        ordinaryLanBusiness = ordinaryLanBusiness,
        original = original,
        operationId = operationId,
        originalActorId = originalActorId,
        digest = digest,
        view = view,
    )

    private suspend fun resolveExecuteRetainedRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        requireRecovery: Boolean,
        ordinaryLanBusiness: Boolean,
        principal: LocalEmployeePrincipal,
        provider: CurrentAuthorizationProvider,
        retained: RetainedOriginalV2,
        request: MutationRequest,
        digest: PayloadDigest,
        normalized: StoredBytes,
        view: TransactionView,
    ): List<AuthorizationRequirement>? {
        suspend fun requireRecoveryGrant(force: Boolean): Boolean {
            if (!force && requireRecovery) return true
            return store.recoveryPolicy(provider).authorizeWithCurrentGrant(
                principal, scope, principal.actorId, request.operationId,
            ) is ResultRecoveryDecision.Allowed
        }
        return when (profile) {
            LocalMasterRpcWorkflowProfile.LAN_BUSINESS -> {
                if (!requireRecoveryGrant(force = false)) return null
                if (ordinaryLanBusiness) view.bindCashierRecordedPaymentRead()
                view.withLiteralRevalidationBatch {
                    lanBusinessRpcExecuteResultRequirements(
                        retained, request.operationId, principal.actorId, digest, view, request.command, normalized,
                    )
                }
            }
            LocalMasterRpcWorkflowProfile.KITCHEN -> {
                if (!requireRecoveryGrant(force = true)) return null
                kitchenRpcRetainedResultRequirements(retained, request.operationId, principal.actorId, digest, normalized)
            }
            LocalMasterRpcWorkflowProfile.RETAIL_ORDERS -> {
                if (!requireRecoveryGrant(force = false)) return null
                retailOrderRpcRetainedResultRequirements(
                    retained, request.operationId, principal.actorId, digest, request.command, normalized,
                )
            }
            LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS ->
                paymentCorrectionRpcRetainedResultRequirements(
                    retained, request.operationId, principal.actorId, digest, request.command, normalized,
                )
            LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS -> {
                if (!requireRecoveryGrant(force = false)) return null
                customerReceiptRpcRetainedResultRequirements(
                    retained, request.operationId, principal.actorId, digest, view, request.command, normalized,
                )
            }
            LocalMasterRpcWorkflowProfile.FOOD_CHECKS -> {
                if (!requireRecoveryGrant(force = false)) return null
                foodCheckRpcRetainedResultRequirements(retained, request.operationId, principal.actorId, digest, view, normalized)
            }
            LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL -> {
                if (!requireRecoveryGrant(force = false)) return null
                foodCashFinancialRpcRetainedResultRequirements(
                    retained, request.operationId, principal.actorId, digest, view, request.command, normalized,
                )
            }
            LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS -> {
                if (!requireRecoveryGrant(force = false)) return null
                foodTableAssignmentRpcRetainedResultRequirements(
                    retained, request.operationId, principal.actorId, digest, view, request.command, normalized,
                )
            }
            LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE -> {
                if (!requireRecoveryGrant(force = false)) return null
                invoiceCaptureRpcRetainedResultRequirements(
                    retained, request.operationId, principal.actorId, digest, request.command, normalized,
                )
            }
            LocalMasterRpcWorkflowProfile.INVOICE_MATCHING -> {
                if (!requireRecoveryGrant(force = false)) return null
                invoiceMatchingRpcRetainedResultRequirements(
                    retained, request.operationId, principal.actorId, digest, view, request.command, normalized,
                )
            }
            else -> stockRpcRetainedResultRequirements(retained, request.operationId, principal.actorId, digest, normalized)
        }
    }

    private suspend fun resolveDirectLookupRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        ordinaryLanBusiness: Boolean,
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        view: TransactionView,
    ): List<AuthorizationRequirement>? = when (profile) {
        LocalMasterRpcWorkflowProfile.LAN_BUSINESS -> {
            if (ordinaryLanBusiness) view.bindCashierRecordedPaymentRead()
            view.withLiteralRevalidationBatch {
                lanBusinessRpcRetainedResultRequirements(original, operationId, originalActorId, digest, view)
            }
        }
        LocalMasterRpcWorkflowProfile.KITCHEN ->
            kitchenRpcRetainedResultRequirements(original, operationId, originalActorId, digest)
        LocalMasterRpcWorkflowProfile.RETAIL_ORDERS ->
            retailOrderRpcRetainedResultRequirements(original, operationId, originalActorId, digest)
        LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS ->
            paymentCorrectionRpcRetainedResultRequirements(original, operationId, originalActorId, digest)
        LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS ->
            customerReceiptRpcRetainedResultRequirements(original, operationId, originalActorId, digest, view)
        LocalMasterRpcWorkflowProfile.FOOD_CHECKS ->
            foodCheckRpcRetainedResultRequirements(original, operationId, originalActorId, digest, view)
        LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL ->
            foodCashFinancialRpcRetainedResultRequirements(original, operationId, originalActorId, digest, view)
        LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS ->
            foodTableAssignmentRpcRetainedResultRequirements(original, operationId, originalActorId, digest, view)
        LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE ->
            invoiceCaptureRpcRetainedResultRequirements(original, operationId, originalActorId, digest)
        LocalMasterRpcWorkflowProfile.INVOICE_MATCHING ->
            invoiceMatchingRpcRetainedResultRequirements(original, operationId, originalActorId, digest, view)
        LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS ->
            stockRpcRetainedResultRequirements(original, operationId, originalActorId, digest)
        LocalMasterRpcWorkflowProfile.SUPPLIERS,
        LocalMasterRpcWorkflowProfile.WAREHOUSES,
        LocalMasterRpcWorkflowProfile.REPORTS,
        -> null
    }

    /** A changed body on an owned immutable ordinary original can return only the kernel's
     * identity conflict. Authorize through that original's complete current typed disclosure
     * proof, never the changed body's proposed effects. The immutable request still reaches
     * the kernel, which checks the original identity before preparing any mutation.
     * Foreign actors/keys, native imports and physical actions cannot use this branch. */
    private suspend fun lanBusinessRpcExecuteResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        actorId: DomainId,
        requestedDigest: PayloadDigest,
        view: CommandReadView,
        key: CommandKey,
        requested: StoredBytes,
    ): List<AuthorizationRequirement>? {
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

    private suspend fun lanBusinessRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        view: CommandReadView,
        expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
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
                if (nativeOriginalProvenance != null || scope != this@AtomicMasterRpcBusinessAuthorizer.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId || semanticDigest != digest
                ) return unavailableRequirements()
                key = command; body = normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest
                ) return unavailableRequirements()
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
                handler !is LocalMasterRpcRetainedResultSourceAccessProvider
            ) return unavailableRequirements()
        }
        val normalized = handler.normalize(body)
        val handlerProfile = localMasterRpcHandlerProfile(LocalMasterRpcWorkflowProfile.LAN_BUSINESS, key, normalized, handler)
        val physicalRecovery = (handler as? LocalMasterRpcPhysicalRetainedResultAccessProvider)
            ?.supportsRpcPhysicalRetainedResult(handlerProfile, normalized) == true
        if (normalized != body || expectedNormalized != null && normalized != expectedNormalized ||
            (!physicalRecovery && !handler.supportsRpcWorkflow(handlerProfile, normalized)) ||
            handler.physicalRecordingAction(normalized) != null && !physicalRecovery ||
            semanticDigest(scope, originalActorId, key, normalized) != digest
        ) return unavailableRequirements()
        val context = CommandContext(scope, originalActorId, operationId, key, digest)
        val requirements = when (handler) {
            is LocalMasterRpcRetainedOriginalAccessProvider -> handler.rpcRetainedOriginalRequirements(
                handlerProfile, normalized, original, view, context,
            )?.toList() ?: return unavailableRequirements()
            is LocalMasterRpcRetainedResultSourceAccessProvider -> handler.rpcRetainedResultRequirements(
                handlerProfile, normalized, view, context,
            )?.toList() ?: return unavailableRequirements()
            is LocalMasterRpcRetainedResultAccessProvider -> handler.rpcRetainedResultRequirements(
                handlerProfile, normalized, context,
            ).toList()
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
    private suspend fun invoiceMatchingRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        view: CommandReadView,
        expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterInvoiceMatchingRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey
        ) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.INVOICE_MATCHING, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        val requirements = provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.INVOICE_MATCHING, normalized, view,
            CommandContext(scope, originalActorId, operationId, retained.command, digest),
        )?.toList() ?: return null
        check(requirements.size == 1)
        val requirement = requirements.single()
        val money = requirement.limitUse as? LimitUse.Monetary ?: return null
        check(
            requirement.scope == scope && requirement.owner == OwnerConstraint.Unrestricted &&
                requirement.permission == Permission(SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE, PermissionVerb.PERFORM) &&
                money.amount.currency == Currency.EGP && money.amount.minor >= 0,
        )
        val binding = checkNotNull(requirement.binding)
        check(binding.operationId == operationId && binding.payloadDigest == digest && binding.revision.value >= 1)
        return requirements
    }

    /** Exact capture V2 original only; disclosure never prepares or evaluates the mutation. */
    private fun invoiceCaptureRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterInvoiceCaptureRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey
        ) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        return provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE, normalized,
            CommandContext(scope, originalActorId, operationId, retained.command, digest),
        ).toList().also { requirements ->
            check(requirements.size == 1)
            val requirement = requirements.single()
            check(
                requirement.scope == scope &&
                    requirement.permission == Permission(SecurityAction.PURCHASING_INVOICE_CAPTURE, PermissionVerb.PERFORM) &&
                    requirement.owner == OwnerConstraint.Unrestricted && requirement.limitUse == LimitUse.NotApplicable,
            )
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
            !LocalMasterStockTransferRpcKeysV1.accepts(producer.command)
        ) return null
        val handler = handlers[producer.command] ?: return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS, normalized) ||
            semanticDigest(scope, originalActorId, producer.command, normalized) != digest
        ) return null
        val resultAccess = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        val context = CommandContext(scope, originalActorId, operationId, producer.command, digest)
        return resultAccess.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS, normalized, context,
        ).toList().also { requirements ->
            check(requirements.size in 1..256)
            requirements.forEach { requirement ->
                check(
                    requirement.scope == scope &&
                        requirement.permission == Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
                )
                val bound = checkNotNull(requirement.binding)
                check(bound.operationId == operationId && bound.payloadDigest == digest)
            }
        }
    }

    /** Both unchanged legacy and streamed Station originals, never fresh transition preparation. */
    internal fun kitchenRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val key: CommandKey
        val body: StoredBytes
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || scope != this@AtomicMasterRpcBusinessAuthorizer.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId || semanticDigest != digest
                ) return null
                key = command; body = normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest
                ) return null
                key = producer.command; body = normalized
            }
        }
        if (!LocalMasterKitchenRpcKeysV1.accepts(key)) return null
        val handler = handlers[key] ?: return null
        val normalized = handler.normalize(body)
        if (normalized != body || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.KITCHEN, normalized) ||
            semanticDigest(scope, originalActorId, key, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        return provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.KITCHEN, normalized,
            CommandContext(scope, originalActorId, operationId, key, digest),
        ).toList().also { requirements ->
            check(requirements.size in 1..256)
            requirements.forEach { requirement ->
                check(
                    requirement.scope == scope &&
                        requirement.permission == Permission(SecurityAction.KITCHEN_TASK, PermissionVerb.PERFORM),
                )
                val binding = checkNotNull(requirement.binding)
                check(binding.operationId == operationId && binding.payloadDigest == digest)
            }
        }
    }

    /** Exact Create/Replace originals only; disclosure never calls preparation or quote sources. */
    private fun retailOrderRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val key: CommandKey
        val body: StoredBytes
        val streamed = original is RetainedOriginalV2.Streamed
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || scope != this@AtomicMasterRpcBusinessAuthorizer.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId || semanticDigest != digest
                ) return null
                key = command; body = normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest
                ) return null
                key = producer.command; body = normalized
            }
        }
        if (!LocalMasterRetailOrderRpcKeysV1.accepts(key) || expectedKey != null && key != expectedKey ||
            streamed != (key in StockStreamingCommandsV2.all)
        ) return null
        val handler = handlers[key] ?: return null
        if ((handler is MasterStreamingCommandHandler) != streamed) return null
        val normalized = handler.normalize(body)
        if (normalized != body || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, normalized) ||
            semanticDigest(scope, originalActorId, key, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        return provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, normalized,
            CommandContext(scope, originalActorId, operationId, key, digest),
        ).toList().also { requirements ->
            check(requirements.size == 1)
            requirements.forEach { requirement ->
                check(
                    requirement.scope == scope &&
                        requirement.permission == Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM) &&
                        requirement.owner == OwnerConstraint.OwnerPrivate(originalActorId),
                )
                val binding = checkNotNull(requirement.binding)
                check(binding.operationId == operationId && binding.payloadDigest == digest)
            }
        }
    }

    /** Canonical authenticated correction originals only; disclosure never prepares the mutation. */
    private fun paymentCorrectionRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterPaymentCorrectionRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey
        ) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultAccessProvider ?: return null
        // The installed typed provider derives sale, original expected session revision and
        // positive expected amount from these exact canonical original bytes, without sources.
        return provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS, normalized,
            CommandContext(scope, originalActorId, operationId, retained.command, digest),
        ).toList().also { requirements ->
            check(requirements.size == 1)
            val requirement = requirements.single()
            check(
                requirement.scope == scope &&
                    requirement.permission == Permission(SecurityAction.PAYMENT_CLASSIFICATION_CORRECT, PermissionVerb.PERFORM) &&
                    requirement.owner == OwnerConstraint.Unrestricted,
            )
            val binding = checkNotNull(requirement.binding)
            check(
                binding.operationId == operationId && binding.payloadDigest == digest &&
                    binding.reasonCode == "payment.classification.correct",
            )
            val amount = checkNotNull(requirement.limitUse as? LimitUse.Monetary).amount
            check(amount.minor > 0)
        }
    }

    /** Authenticated Record original and immutable collector source, never fresh observation preparation. */
    private suspend fun customerReceiptRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        view: CommandReadView,
        expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope || view.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterCustomerReceiptRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey
        ) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        // The canonical body does not contain its collector. Only the installed typed source
        // reader can derive that owner in this same writer/disclosure-fenced transaction.
        val requirements = provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS, normalized, view,
            CommandContext(scope, originalActorId, operationId, retained.command, digest),
        ) ?: return null
        return requirements.toList().also { list ->
            check(list.size == 1)
            val requirement = list.single()
            check(
                requirement.scope == scope &&
                    requirement.permission == Permission(SecurityAction.CUSTOMER_RECEIPT_RECORD, PermissionVerb.PERFORM) &&
                    requirement.owner is OwnerConstraint.OwnerPrivate && requirement.limitUse == LimitUse.NotApplicable,
            )
            val binding = checkNotNull(requirement.binding)
            check(
                binding.operationId == operationId && binding.payloadDigest == digest &&
                    binding.reasonCode == "customer.receipt.record",
            )
        }
    }

    /** Original-only association disclosure; no preparation or mutation is performed. */
    private suspend fun foodTableAssignmentRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        view: CommandReadView,
        expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (retained.nativeOriginalProvenance != null || retained.scope != scope || view.scope != scope ||
            retained.operationId != operationId || retained.originalActorId != originalActorId ||
            retained.semanticDigest != digest || !LocalMasterFoodTableAssignmentRpcKeysV1.accepts(retained.command) ||
            expectedKey != null && retained.command != expectedKey
        ) return null
        val handler = handlers[retained.command] ?: return null
        if (handler is MasterStreamingCommandHandler || retained.command in StockStreamingCommandsV2.all) return null
        val normalized = handler.normalize(retained.normalized)
        if (normalized != retained.normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS, normalized) ||
            semanticDigest(scope, originalActorId, retained.command, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        // The canonical body does not grant its original owner. Only the installed typed source
        // reader can qualify that owner in this same writer/disclosure-fenced transaction.
        val requirements = provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS, normalized, view,
            CommandContext(scope, originalActorId, operationId, retained.command, digest),
        ) ?: return null
        return requirements.toList().also { list ->
            check(list.size == 1)
            val requirement = list.single()
            check(
                requirement.scope == scope &&
                    requirement.permission == Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM) &&
                    requirement.owner is OwnerConstraint.OwnerPrivate && requirement.limitUse == LimitUse.NotApplicable,
            )
            val binding = checkNotNull(requirement.binding)
            check(
                binding.operationId == operationId && binding.payloadDigest == digest &&
                    binding.reasonCode == "food.table.assignment",
            )
        }
    }

    /** Original-only unpaid Draft/Add disclosure. Full native/typed source proof belongs to
     * the installed handler on this writer loan; Client fields and today's owner never grant it. */
    private suspend fun foodCheckRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        view: CommandReadView,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val normalized: StoredBytes
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || committed || scope != this@AtomicMasterRpcBusinessAuthorizer.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId ||
                    semanticDigest != digest || command != StockStreamingCommandsV2.FOOD
                ) return null
                normalized = this.normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest ||
                    producer.command != StockStreamingCommandsV2.FOOD
                ) return null
                normalized = this.normalized
            }
        }
        if (view.scope != scope) return null
        val handler = handlers[StockStreamingCommandsV2.FOOD] as? MasterStreamingCommandHandler ?: return null
        if (handler.normalize(normalized) != normalized || expectedNormalized != null && normalized != expectedNormalized ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.FOOD_CHECKS, normalized) ||
            semanticDigest(scope, originalActorId, handler.key, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        val requirements = provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.FOOD_CHECKS, normalized, view,
            CommandContext(scope, originalActorId, operationId, handler.key, digest),
        ) ?: return null
        return requirements.toList().also { list ->
            check(list.size == 1)
            val requirement = list.single()
            check(
                requirement.scope == scope && requirement.permission.verb == PermissionVerb.PERFORM &&
                    requirement.permission.action in setOf(SecurityAction.ORDER_CREATE, SecurityAction.ORDER_EDIT) &&
                    requirement.owner is OwnerConstraint.OwnerPrivate && requirement.limitUse == LimitUse.NotApplicable,
            )
            val binding = checkNotNull(requirement.binding)
            check(binding.operationId == operationId && binding.payloadDigest == digest && binding.reasonCode == "food.operation")
            if (requirement.permission.action == SecurityAction.ORDER_CREATE) {
                check(
                    binding.revision == Revision(0) &&
                        requirement.owner == OwnerConstraint.OwnerPrivate(originalActorId),
                )
            }
        }
    }

    /** Closed nonphysical FOOD continuation. Only the installed source reader can bind
     * original ownership and monetary rights; today's collection is not that source. */
    private suspend fun foodCashFinancialRpcRetainedResultRequirements(
        original: RetainedOriginalV2,
        operationId: OperationId,
        originalActorId: DomainId,
        digest: PayloadDigest,
        view: CommandReadView,
        expectedKey: CommandKey? = null,
        expectedNormalized: StoredBytes? = null,
    ): List<AuthorizationRequirement>? {
        val key: CommandKey
        val normalized: StoredBytes
        when (original) {
            is RetainedOriginalV2.Legacy -> with(original.evidence) {
                if (nativeOriginalProvenance != null || scope != this@AtomicMasterRpcBusinessAuthorizer.scope ||
                    this.operationId != operationId || this.originalActorId != originalActorId ||
                    semanticDigest != digest || !LocalMasterFoodCashFinancialRpcKeysV1.accepts(command) ||
                    command == StockStreamingCommandsV2.FOOD && committed
                ) return null
                key = command
                normalized = this.normalized
            }
            is RetainedOriginalV2.Streamed -> with(original.evidence) {
                val producer = identity.producer
                if (identity.scope != scope || producer.operationId != operationId ||
                    producer.originalActorId != originalActorId || producer.semanticDigest != digest ||
                    producer.command != StockStreamingCommandsV2.FOOD
                ) return null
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
            semanticDigest(scope, originalActorId, key, normalized) != digest
        ) return null
        val provider = handler as? LocalMasterRpcRetainedResultSourceAccessProvider ?: return null
        val requirements = provider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL, normalized, view,
            CommandContext(scope, originalActorId, operationId, key, digest),
        )?.toList() ?: return null
        check(requirements.size == 1)
        val requirement = requirements.single()
        check(
            requirement.scope == scope && requirement.permission.verb == PermissionVerb.PERFORM &&
                requirement.owner == OwnerConstraint.OwnerPrivate(originalActorId),
        )
        val binding = checkNotNull(requirement.binding)
        check(binding.operationId == operationId && binding.payloadDigest == digest)
        val action = requirement.permission.action
        if (key == StockStreamingCommandsV2.FOOD) {
            val amount = checkNotNull(requirement.limitUse as? LimitUse.Monetary).amount
            check(amount.currency == Currency.EGP && amount.minor >= 0)
            when (action) {
                SecurityAction.COLLECTION_BEGIN -> check(binding.reasonCode == "food.collection.begin" && binding.revision.value >= 1)
                SecurityAction.COLLECTION_FINALIZE -> check(
                    binding.reasonCode == "food.collection.finalize" && amount.minor > 0 && binding.revision.value >= 1,
                )
                // A zero-payable collection can finalize at its authentic initial domain
                // revision. The enclosing storage generation is not that revision.
                SecurityAction.COLLECTION_FINALIZE_ZERO -> check(
                    binding.reasonCode == "food.collection.finalize" && amount.minor == 0L && binding.revision.value >= 0,
                )
                else -> return null
            }
        } else when (action) {
            SecurityAction.COLLECTION_ATTEST -> {
                val amount = checkNotNull(requirement.limitUse as? LimitUse.Monetary).amount
                check(
                    amount.currency == Currency.EGP && amount.minor > 0 &&
                        binding.revision.value >= 1 && binding.reasonCode == "food.payment.apply",
                )
            }
            SecurityAction.CASH_READ -> check(
                requirement.limitUse == LimitUse.NotApplicable &&
                    binding.reasonCode in setOf("food.payment.pending", "food.payment.already_applied"),
            )
            else -> return null
        }
        return requirements
    }

    companion object {
        private val EXECUTE_RETAINED_LOOKUP_PROFILES: Set<LocalMasterRpcWorkflowProfile> = setOf(
            LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
            LocalMasterRpcWorkflowProfile.KITCHEN,
            LocalMasterRpcWorkflowProfile.RETAIL_ORDERS,
            LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS,
            LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS,
            LocalMasterRpcWorkflowProfile.FOOD_CHECKS,
            LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL,
            LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
            LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE,
            LocalMasterRpcWorkflowProfile.INVOICE_MATCHING,
        )

        private val DIRECT_LOOKUP_DISCLOSURE_PROFILES: Set<LocalMasterRpcWorkflowProfile> =
            EXECUTE_RETAINED_LOOKUP_PROFILES + LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS
    }
}
