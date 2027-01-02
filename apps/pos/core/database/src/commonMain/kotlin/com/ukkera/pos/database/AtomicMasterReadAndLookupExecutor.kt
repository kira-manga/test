package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.AuthenticatedPrincipal
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationDecision
import com.ukkera.pos.security.AuthorizationPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CurrentAuthorizationProvider
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.NativeRoomWorkBusyBeforeSubmission
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.ResultRecoveryAudit
import com.ukkera.pos.security.ResultRecoveryDecision
import com.ukkera.pos.security.ResultRecoveryPolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException
import kotlin.text.CharacterCodingException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Cohesive authenticated read, operation lookup, and retained-result recovery policy executor
 * for [AtomicMasterStore].
 */
internal class AtomicMasterReadAndLookupExecutor(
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
    private val localDisplayDelivery: MutableStateFlow<RoomLocalDisplayDeliveryOwner?>,
    private val physicalCoordinator: AtomicMasterPhysicalRecordingCoordinator,
    private val changefeedReader: AtomicMasterChangefeedReader,
    private val rpcBusinessAuthorizer: AtomicMasterRpcBusinessAuthorizer,
    private val commandPersister: AtomicMasterCommandPersister,
) {
    private class LookupAuthentication(
        val credentials: LocalGatewayCredentials,
        val verifier: RoomLocalAccessPrincipalVerifier,
    )

    internal suspend fun readAtWriter(
        credentials: LocalGatewayCredentials,
        request: ReadRequest,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): ReadReply {
        if (!permitsBorrowedLocalLookup(verifier)) return ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
        return readInternal(null, request, null, authentication = OriginalReadAuthentication(credentials, null, verifier))
    }

    internal suspend fun readRpcBusiness(
        principal: AuthenticatedPrincipal?,
        request: ReadRequest,
        audience: RoomLocalDisplayRpcAudience,
    ): ReadReply {
        val access = audience.access as? LocalMasterRpcBusinessAccess.Read
            ?: return ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
        if (access.profile != LocalMasterRpcWorkflowProfile.KITCHEN || access.request.query != request.query ||
            access.request.payload != request.payload) return ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
        return readInternal(principal, request, audience)
    }

    internal suspend fun readInternal(
        requestPrincipal: AuthenticatedPrincipal?,
        request: ReadRequest,
        rpcAudience: RoomLocalDisplayRpcAudience?,
        changes: ChangesRead? = null,
        authentication: OriginalReadAuthentication? = null,
    ): ReadReply {
        fun refused(reason: ReadFailure): ReadReply {
            if (reason == ReadFailure.AUTHORIZATION_DENIED)
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_CURRENT, IllegalStateException())
            if (reason == ReadFailure.STORAGE_UNCERTAIN) physicalCoordinator.denyService()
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
        if (store.retailCashierPreview && (request.query !in RETAIL_CASHIER_PREVIEW_READS || rpcAudience != null || changes != null ||
                request.query == RETAIL_CASHIER_REFERENCE_READ && !handler.supportsSettledCheckpointRetailCashierPreview(normalized)))
            return refused(ReadFailure.WRITER_NOT_QUALIFIED)
        if (rpcAudience != null && (!LocalMasterKitchenRpcKeysV1.accepts(request.query) ||
            !handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.KITCHEN, normalized)))
            return refused(ReadFailure.AUTHORIZATION_DENIED)
        if (changes != null && (!RpcWorkflowProfileMatcher.acceptsRead(changes.profile, request.query) ||
            !handler.supportsRpcWorkflow(localMasterRpcHandlerProfile(changes.profile, request.query, normalized, handler), normalized)))
            return refused(ReadFailure.AUTHORIZATION_DENIED)
        val displayRead = (handler as? MasterLocalDisplayReadHandler)?.takeIf { it.requiresDelivery(normalized) }
        val callerContext = currentCoroutineContext()
        var verification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
        var activeView: TransactionView? = null
        return try {
            val result = database.runtimeReadOnlyWriterConnection { connection ->
                requireDurableReadConnection(database, connection)
                connection.withTransaction(store.readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val principal = if (authentication == null) requestPrincipal as LocalEmployeePrincipal else {
                        val verified = changefeedReader.authenticateOriginalRead(connection, authentication, callerContext,
                            captureInitialCommandCut = database.runtimeHistoryOwner != null)
                            ?: rollback(refused(ReadFailure.AUTHORIZATION_DENIED))
                        verification = verified
                        verified.principal
                    }
                    if (principal.scope != scope) rollback(refused(ReadFailure.WRONG_SCOPE))
                    val digest = queryDigest(scope, principal.actorId, request.query, normalized)
                    val view = store.transactionView(connection, principal)
                    activeView = view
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
                            val recovery = store.recoveryState(branch)
                            val observed = store.observe(branch, recovery)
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
                            if ((store.retailCashierPreview && request.query in CASHIER_RECORDED_PAYMENT_READS &&
                                    handler.supportsSettledCheckpointRetailCashierPreview(normalized)) ||
                                (!store.retailCashierPreview && ordinaryCashierRead &&
                                    request.query in ORDINARY_RECORDED_PAYMENT_READS)) {
                                view.bindCashierRecordedPaymentRead()
                            }
                            if (request.query == RETAIL_ACCEPTED_RETURN_READ && !store.retailCashierPreview && ordinaryCashierRead &&
                                handler.supportsRecordedAcceptedReturnRead(normalized))
                                view.bindAcceptedReturnPaymentRead(principal.actorId)
                            val ready = when (val result = view.withLiteralRevalidationBatch {
                                changefeedReader.prepareAuthorizedRead(principal, request, handler, normalized, digest, view, policy)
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
                                val cursor = changefeedReader.changeCursor(principal, branch, changes.profile, digest,
                                    sha256(projection.bytes()), ready.grants)
                                val refusal = changefeedReader.validateChangeCursor(changes, cursor)
                                if (refusal != null) {
                                    changes.refusal = refusal
                                    return@queryBody refused(ReadFailure.MALFORMED_REQUEST)
                                }
                                changes.cursor = cursor
                                changes.unchanged = !changes.strictCut && changes.previous?.let {
                                    changefeedReader.sameChangeCut(it, cursor) && it.projectionDigest == cursor.projectionDigest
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
            else if (result is ReadReply.Data && rpcAudience != null && !store.rpcDisplayCurrent(rpcAudience))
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
            if (database.isCleanlyRetiredReadOnlyFailure(failure)) {
                refused(ReadFailure.WRITER_NOT_QUALIFIED)
            } else {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_EXECUTION, activeView?.diagnosticCause ?: failure)
                refused(ReadFailure.STORAGE_UNCERTAIN)
            }
        }
    }

    internal suspend fun lookupRpcBusiness(
        principal: AuthenticatedPrincipal?,
        identity: OperationIdentity,
        audience: RoomLocalDisplayRpcAudience,
    ): LookupReply {
        val access = audience.access as? LocalMasterRpcBusinessAccess.Lookup
            ?: return LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED)
        if (access.profile != LocalMasterRpcWorkflowProfile.KITCHEN || access.identity != identity)
            return LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED)
        val result = lookupInternal(principal, identity, audience)
        return if (result is LookupReply.Found && !store.rpcDisplayCurrent(audience))
            LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED) else result
    }

    internal fun permitsBorrowedLocalLookup(verifier: RoomLocalAccessPrincipalVerifier): Boolean =
        database.runtimeHistoryOwner?.operational == true && verifier.belongsTo(database, authorizationSource)

    internal suspend fun lookupAtWriter(
        credentials: LocalGatewayCredentials,
        identity: OperationIdentity,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LookupReply {
        if (!permitsBorrowedLocalLookup(verifier))
            return LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED)
        return lookupInternal(null, identity, null, LookupAuthentication(credentials, verifier))
    }

    /**
     * Single-transaction verified LAN_BUSINESS lookup combining original resource authentication,
     * recovery-grant + direct-lookup disclosure authorization, and retained result / writer-qualified
     * absence lookup in ONE read-only Room loan (eliminating the redundant pre-auth + lookup split).
     */
    internal suspend fun lookupLanBusinessVerifiedAtWriter(
        credentials: LocalGatewayCredentials,
        identity: OperationIdentity,
        resource: LocalMasterRpcResourceSession,
        verifier: RoomLocalAccessPrincipalVerifier,
    ): LanBusinessLookupResult? {
        if (store.retailCashierPreview || !permitsBorrowedLocalLookup(verifier)) return null
        val genBefore = database.runtimeHistoryOwner?.currentHistoryGeneration ?: -1L
        val caller = currentCoroutineContext()
        val authentication = OriginalReadAuthentication(credentials, resource, verifier)
        var verification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
        fun deferred(reason: DeferredReason): Pair<LookupReply, Boolean> {
            if (reason == DeferredReason.STORAGE_UNCERTAIN) physicalCoordinator.denyService()
            return LookupReply.Deferred(identity.operationId, reason) to false
        }
        return try {
            val (reply, disclosureVerified) = database.runtimeReadOnlyWriterConnection { connection ->
                requireDurableReadConnection(database, connection)
                connection.withTransaction(store.readTransactionType()) {
                    database.runtimeHistoryOwner?.frameFor(connection)?.enterTransaction(currentCoroutineContext())
                    val verified = changefeedReader.authenticateOriginalRead(
                        connection, authentication, caller,
                        captureInitialCommandCut = database.runtimeHistoryOwner != null,
                    ) ?: rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                    verification = verified
                    val principal = verified.principal
                    if (principal.scope != scope ||
                        identity.branchId != scope.branchId ||
                        identity.originalActorId != principal.actorId ||
                        identity.semanticDigestVersion != 1 ||
                        principal.authenticationPurpose != AuthenticationPurpose.INTERACTIVE
                    ) rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                    val view = store.transactionView(connection, principal)
                    try {
                        val outcome = run lookupBody@ {
                            var initialRead = verification
                            var cachedSnapshot: com.ukkera.pos.security.AuthorizationSnapshot? = null
                            val provider = CurrentAuthorizationProvider { actor ->
                                if (actor === principal && cachedSnapshot != null) return@CurrentAuthorizationProvider cachedSnapshot
                                val borrowed = initialRead
                                initialRead = null
                                val source = authorizationSource
                                val snap = if (borrowed != null && source is RoomCurrentLocalAuthorizationSource &&
                                    database.runtimeHistoryOwner != null
                                ) {
                                    view.currentLocalAuthorization(source, actor, borrowed)
                                } else {
                                    source.current(actor, view)
                                }
                                if (actor === principal) cachedSnapshot = snap
                                snap
                            }
                            val policy = AuthorizationPolicy(provider)
                            if (policy.currentIdentityDenial(principal) != null) {
                                return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            }
                            val branch = dao.branch(scope.storageKey())
                                ?: return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            val recovery = store.recoveryState(branch)
                            val observed = store.observe(branch, recovery)
                            if (!branch.writable || observed.authority != authority ||
                                runtimeVerifier.writer(observed) != RuntimeVerification.VERIFIED
                            ) return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            view.bindBusinessPointCheckpoint()
                            view.bindStockPreparationCheckpoint()
                            val ordinaryLanBusiness = !store.retailCashierPreview &&
                                recovery.holds.isEmpty() &&
                                principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                            if (recoveryPolicy(provider).authorizeWithCurrentGrant(
                                    principal, scope, identity.originalActorId, identity.operationId,
                                ) !is ResultRecoveryDecision.Allowed
                            ) return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            val original = view.settledOriginalForKernel(identity.operationId)
                            if (original == null) {
                                if (runtimeVerifier.absentOperation(observed, identity) != RuntimeVerification.VERIFIED) {
                                    return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                }
                                if (recoveryPolicy(provider).authorize(
                                        principal, scope, identity.originalActorId, identity.operationId,
                                    ) !is ResultRecoveryDecision.Allowed
                                ) return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                return@lookupBody LookupReply.AbsentAtCurrentWriter(identity.operationId) to true
                            }
                            val lookupReqs = rpcBusinessAuthorizer.resolveLanBusinessDirectLookupRequirements(
                                ordinaryLanBusiness = ordinaryLanBusiness,
                                original = original,
                                operationId = identity.operationId,
                                originalActorId = identity.originalActorId,
                                digest = PayloadDigest(identity.semanticSha256),
                                view = view,
                            ) ?: return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            if (lookupReqs.any { policy.authorize(principal, it) !is AuthorizationDecision.Allowed }) {
                                return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            }
                            val row = commandPersister.retainedOperation(original)
                                ?: return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            val storedActor = DomainId(row.actorId)
                            if (recoveryPolicy(provider).authorize(
                                    principal, scope, storedActor, identity.operationId,
                                ) !is ResultRecoveryDecision.Allowed
                            ) return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                            val key = CommandKey(row.command, row.commandVersion)
                            val normalized = when (original) {
                                is RetainedOriginalV2.Legacy -> original.evidence.normalized
                                is RetainedOriginalV2.Streamed -> original.evidence.normalized
                            }
                            val handler = handlers[key]
                            if (handler is MasterRetainedResultDisclosureProvider) {
                                val retainedContext = CommandContext(
                                    scope,
                                    storedActor,
                                    identity.operationId,
                                    key,
                                    PayloadDigest(row.digest),
                                )
                                val disclosureRequirements = handler.retainedResultDisclosureRequirements(
                                    normalized,
                                    StoredBytes(row.result),
                                    retainedContext,
                                )
                                if (disclosureRequirements.any { policy.authorize(principal, it) !is AuthorizationDecision.Allowed }) {
                                    return@lookupBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                }
                            }
                            val lookupReply = if (matches(row, identity)) LookupReply.Found(commandPersister.recorded(row, true))
                            else LookupReply.IdentityConflict(identity.operationId)
                            lookupReply to true
                        }
                        view.finishPreparationCheckpoints()
                        view.prepareNormalReturn()
                        view.finishNow()
                        outcome
                    } catch (_: MasterLocalDisplayDeliveryUnavailable) {
                        rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                    } catch (_: RoomCurrentLocalAuthorizationDenied) {
                        rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadAuthorizationDenied) {
                        rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                    } catch (_: MasterReadInvalidSelection) {
                        rollback(deferred(DeferredReason.AUTHORIZATION_DENIED))
                    } finally { view.close() }
                }
            }
            caller.ensureActive()
            val genAfter = database.runtimeHistoryOwner?.currentHistoryGeneration ?: -1L
            if (verification?.currentAfterRelease() == false || !resource.current()) {
                LanBusinessLookupResult(
                    LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED),
                    false,
                    -1L,
                )
            } else {
                val verifiedGen = if (disclosureVerified && genBefore >= 0L && genAfter == genBefore) genAfter else -1L
                LanBusinessLookupResult(reply, verifiedGen >= 0L, verifiedGen)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            LanBusinessLookupResult(
                LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED),
                false,
                -1L,
            )
        } catch (_: NativeRoomWorkBusyBeforeSubmission) {
            LanBusinessLookupResult(
                LookupReply.Deferred(identity.operationId, DeferredReason.SERVICE_BUSY),
                false,
                -1L,
            )
        } catch (failure: Exception) {
            if (database.isCleanlyRetiredReadOnlyFailure(failure)) {
                LanBusinessLookupResult(
                    LookupReply.Deferred(identity.operationId, DeferredReason.WRITER_NOT_QUALIFIED),
                    false,
                    -1L,
                )
            } else {
                physicalCoordinator.denyService()
                LanBusinessLookupResult(
                    LookupReply.Deferred(identity.operationId, DeferredReason.STORAGE_UNCERTAIN),
                    false,
                    -1L,
                )
            }
        }
    }

    internal suspend fun lookupInternal(
        requestPrincipal: AuthenticatedPrincipal?,
        identity: OperationIdentity,
        rpcAudience: RoomLocalDisplayRpcAudience?,
    ): LookupReply = lookupInternal(requestPrincipal, identity, rpcAudience, null)

    private suspend fun lookupInternal(
        requestPrincipal: AuthenticatedPrincipal?,
        identity: OperationIdentity,
        rpcAudience: RoomLocalDisplayRpcAudience?,
        authentication: LookupAuthentication?,
    ): LookupReply {
        fun deferred(reason: DeferredReason): LookupReply {
            if (reason == DeferredReason.STORAGE_UNCERTAIN) physicalCoordinator.denyService()
            return LookupReply.Deferred(identity.operationId, reason)
        }
        if (store.retailCashierPreview && rpcAudience != null) return deferred(DeferredReason.HISTORY_INCOMPLETE)
        if (authentication == null) {
            if (requestPrincipal !is LocalEmployeePrincipal) return deferred(DeferredReason.AUTHORIZATION_DENIED)
            if (requestPrincipal.scope != scope || identity.branchId != scope.branchId) return deferred(DeferredReason.WRONG_SCOPE)
        }
        val caller = currentCoroutineContext()
        var verification: RoomLocalAccessPrincipalVerifier.ReadVerification? = null
        return try {
            val result = database.runtimeReadOnlyWriterConnection { connection ->
                requireDurableReadConnection(database, connection)
                connection.withTransaction(store.readTransactionType()) {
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
                    val view = store.transactionView(connection, principal)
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
                                    val requirements = rpcBusinessAuthorizer.kitchenRpcRetainedResultRequirements(original, identity.operationId,
                                        identity.originalActorId, PayloadDigest(identity.semanticSha256))
                                        ?: return@transactionBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                    if (requirements.any { AuthorizationPolicy(provider).authorize(principal, it) !is AuthorizationDecision.Allowed })
                                        return@transactionBody deferred(DeferredReason.AUTHORIZATION_DENIED)
                                }
                            }
                            val original = view.settledOriginalForKernel(identity.operationId)
                            val row = commandPersister.retainedOperation(original)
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
                                if (store.retailCashierPreview) {
                                    if (handler == null || !store.admitsRetailCashierPreviewCommand(handler, key, normalized, null, null))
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
                                return@transactionBody if (matches(row, identity)) LookupReply.Found(commandPersister.recorded(row, true))
                                else LookupReply.IdentityConflict(identity.operationId)
                            }
                            val branch = dao.branch(scope.storageKey()) ?: return@transactionBody deferred(DeferredReason.WRITER_NOT_QUALIFIED)
                            val observed = store.observe(branch, store.recoveryState(branch))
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
        } catch (_: NativeRoomWorkBusyBeforeSubmission) {
            deferred(DeferredReason.SERVICE_BUSY)
        } catch (failure: Exception) {
            if (database.isCleanlyRetiredReadOnlyFailure(failure)) {
                deferred(DeferredReason.WRITER_NOT_QUALIFIED)
            } else {
                deferred(DeferredReason.STORAGE_UNCERTAIN)
            }
        }
    }

    internal suspend fun recoverRetainedResult(
        existing: OperationRow,
        settledOriginal: RetainedOriginalV2?,
        request: MutationRequest,
        handler: MasterCommandHandler,
        normalized: StoredBytes,
        digest: PayloadDigest,
        identity: OperationIdentity,
        principal: LocalEmployeePrincipal,
        provider: CurrentAuthorizationProvider,
        actionPolicy: AuthorizationPolicy,
        view: TransactionView,
        rpcAudience: RoomLocalDisplayRpcAudience?,
        allowForeignSupervisorAudit: Boolean = true,
    ): KernelReply {
        if (existing.actorId != principal.actorId.value) {
            if (!allowForeignSupervisorAudit) {
                return KernelReply.Deferred(DeferredReason.AUTHORIZATION_DENIED)
            }
            // Cross-actor supervisor recovery inserts an audit_event row; finish
            // preparation/business-point checkpoints while capture count is still 0
            // so TransactionView.prepareNormalReturn never trips requireSettledSourceRead.
            // (permitsRetainedResult is unreachable here because !matches returns Conflict.)
            view.finishPreparationCheckpoints()
        }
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
            val requirements = rpcBusinessAuthorizer.kitchenRpcRetainedResultRequirements(original, request.operationId,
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

    internal fun recoveryPolicy(provider: CurrentAuthorizationProvider): ResultRecoveryPolicy = ResultRecoveryPolicy(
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

    private fun matches(row: OperationRow, identity: OperationIdentity): Boolean = identity.semanticDigestVersion == 1 &&
        row.actorId == identity.originalActorId.value && row.digest == identity.semanticSha256
}

/**
 * PROVISIONAL HELD cashier-preview query set (exact keys of the sales/catalog adapters), pending
 * the primary's hosted first-checkout run. Admission here is necessary, never sufficient: each
 * read must still carry its rooted proof, and an unproved read refuses (no raw fallback).
 */
private val RETAIL_CASHIER_REFERENCE_READ = ReadKey("local.configuration.read", 1)
internal val RETAIL_CHECKOUT_STOCK_READ: ReadKey = ReadKey("sales.collection.stock", 2)
internal val STOCK_QUANTITY_CHECKOUT_READS: Set<ReadKey> = setOf(
    ReadKey("stock.quantities", 1),
    ReadKey("stock.quantity.position", 1),
)
private val CASHIER_COLLECTION_READ = ReadKey("sales.collection.read", 1)
private val CASHIER_CUSTOMER_RECEIPT_READ = ReadKey("sales.customer-receipt.read", 1)
private val CASHIER_FINANCIAL_OBSERVATION_READ = ReadKey("sales.financial-observation.read", 3)
private val CASHIER_RECORDED_PAYMENT_READS = setOf(CASHIER_COLLECTION_READ, CASHIER_CUSTOMER_RECEIPT_READ)
internal val ORDINARY_RECORDED_PAYMENT_READS: Set<ReadKey> = setOf(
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
internal val RETAIL_ACCEPTED_RETURN_READ: ReadKey = ReadKey("sales.return.read", 1)

internal val RETAIL_CASHIER_PREVIEW_READS: Set<ReadKey> = setOf(
    RETAIL_CHECKOUT_STOCK_READ,                      // LocalCollectionStockReadCodecV2.QUERY
    CASHIER_COLLECTION_READ,                      // LocalCollectionReads QUERY
    ReadKey("sales.order.read", 2),                  // LocalOrderReadCodecV2 QUERY
    ReadKey("sales.cash.read", 1),                   // LocalCashReadCodec QUERY
    CASHIER_CUSTOMER_RECEIPT_READ,                 // LocalRetailCustomerReceipt read QUERY
    CASHIER_FINANCIAL_OBSERVATION_READ,              // LocalFinancialReadsV3 QUERY
    RETAIL_CASHIER_REFERENCE_READ,
)
