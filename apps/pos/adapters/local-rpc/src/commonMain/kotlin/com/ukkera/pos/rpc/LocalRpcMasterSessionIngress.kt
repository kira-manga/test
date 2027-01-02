package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterChangesBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesBatchRpcProtocolV1
import com.ukkera.pos.database.LocalMasterChangesBindingV1
import com.ukkera.pos.database.LocalMasterChangesFailureV1
import com.ukkera.pos.database.LocalMasterChangesPullBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterChangesRpcAccessResultV1
import com.ukkera.pos.database.LocalMasterChangesRpcAuthorizationV1
import com.ukkera.pos.database.LocalMasterChangesRpcProtocolV1
import com.ukkera.pos.database.LocalMasterClientRpcErrorV1
import com.ukkera.pos.database.LocalMasterClientRpcProtocolV1
import com.ukkera.pos.database.LocalMasterEmployeeCreationRpcProtocolV1
import com.ukkera.pos.database.LocalMasterPhysicalRpcProtocolV1
import com.ukkera.pos.database.LocalMasterRpcBindingAuthentication
import com.ukkera.pos.database.LocalMasterRpcBusinessAccess
import com.ukkera.pos.database.LocalMasterRpcChangesBatchRequestV1
import com.ukkera.pos.database.LocalMasterRpcChangesBatchResponseV1
import com.ukkera.pos.database.LocalMasterRpcChangesPullBatchRequestV1
import com.ukkera.pos.database.LocalMasterRpcChangesPullBatchResponseV1
import com.ukkera.pos.database.LocalMasterRpcChangesRequestV1
import com.ukkera.pos.database.LocalMasterRpcChangesResponseV1
import com.ukkera.pos.database.LocalMasterRpcExecuteRequestV1
import com.ukkera.pos.database.LocalMasterRpcExecuteResponseV1
import com.ukkera.pos.database.LocalMasterRpcLookupRequestV1
import com.ukkera.pos.database.LocalMasterRpcLookupResponseV1
import com.ukkera.pos.database.LocalMasterRpcOwnedRequestV1
import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcReadRequestV1
import com.ukkera.pos.database.LocalMasterRpcReadResponseV1
import com.ukkera.pos.database.LocalMasterRpcReadStage
import com.ukkera.pos.database.LocalMasterRpcReadTrace
import com.ukkera.pos.database.LocalMasterRpcReadTracePhase
import com.ukkera.pos.database.LocalMasterRpcRegisteredPeer
import com.ukkera.pos.database.LocalMasterRpcSessionEpoch
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.reportLocalMasterRpcReadFailure
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthenticationContext
import dev.p2pkit.rpc.RpcAuthorizationContext
import dev.p2pkit.rpc.RpcAuthorizationOperation
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcCallContext
import dev.p2pkit.rpc.RpcHostConfiguration
import dev.p2pkit.rpc.RpcProcedure
import dev.p2pkit.rpc.RpcReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Self-session identity only; neither grants nor business/resource authority are returned. */
@Serializable
internal class LocalRpcCurrentIdentityResponse(
    val organizationId: String,
    val companyId: String,
    val branchId: String,
    val actorId: String,
    val deviceId: String,
    val sessionId: String,
    val sessionGeneration: Long,
    val admissionRevision: Long,
) {
    override fun toString(): String = "LocalRpcCurrentIdentityResponse([REDACTED])"
}

@Serializable
internal enum class LocalRpcSessionError { UNAVAILABLE }

internal val currentIdentityProcedure = RpcProcedure(
    name = "pos.session.current", version = 1,
    request = LocalRpcCurrentIdentityRequest.serializer(),
    response = LocalRpcCurrentIdentityResponse.serializer(),
    applicationError = LocalRpcSessionError.serializer(),
    requestLimitBytes = CURRENT_IDENTITY_REQUEST_LIMIT_BYTES, responseLimitBytes = 2048, errorLimitBytes = 64,
)

/** Own the SDK's separately decoded handler request even if Execute authorization refuses it. */
internal fun currentIdentityProcedureWithCustody(custody: LocalRpcBusinessRequestCustody) = RpcProcedure(
    currentIdentityProcedure.name, currentIdentityProcedure.version,
    custody.serializer(currentIdentityProcedure.request, { it.isCleanupComplete },
        { it.destroyIfUnclaimed() }, { it.destroy() }, { it.awaitCleanup() }),
    currentIdentityProcedure.response, currentIdentityProcedure.applicationError, currentIdentityProcedure.retrySafety,
    currentIdentityProcedure.requestLimitBytes, currentIdentityProcedure.responseLimitBytes, currentIdentityProcedure.errorLimitBytes,
)

/**
 * Private registration installed only in the actual retained original Host factory closure.
 * A public physical descriptor/capture method cannot enter this source. The database token
 * joins admission; this callback closure supplies the separate actual Host-origin evidence.
 * Current employee/session/device state is checked again for every control and disclosure.
 * Identity/status and authentication exchange remain separate from fixed directory, report,
 * stock-transfer and kitchen scopes. Every business scope borrows current resource authorization.
 */
internal class LocalRpcMasterSessionIngress(
    private val registration: LocalMasterRpcPeerRegistration,
    cleanupScope: CoroutineScope,
    private val parent: Job,
    private val ownsRegistration: Boolean = true,
    private val selfRegistrationHandler: LocalRpcSelfRegistrationHandler? = null,
    private val isRemoteSignInAllowed: () -> Boolean = { true },
) {
    private val authenticationIngress = LocalRpcMasterAuthenticationIngress(
        registration = registration,
        cleanupScope = cleanupScope,
        parent = parent,
        ownsRegistration = ownsRegistration,
        startOwnCleanupJob = false,
        isRemoteSignInAllowed = isRemoteSignInAllowed,
    )
    private val physicalOriginalIngress = LocalRpcMasterPhysicalOriginalIngress(
        registration = registration,
        cleanupScope = cleanupScope,
        parent = parent,
        startOwnCleanupJob = false,
    )
    private val selfRegistrationIngress = selfRegistrationHandler?.let {
        LocalRpcMasterSelfRegistrationIngress(
            registration = registration,
            handler = it,
            isRetired = ::isRetired,
            isRemoteSignInAllowed = isRemoteSignInAllowed,
        )
    }
    private val businessRequestCustody = LocalRpcBusinessRequestCustody(::isRetired)
    private val currentIdentityRequestCustody = LocalRpcBusinessRequestCustody(::isRetired)
    private val changesFamilies = LocalRpcChangesFamilies()
    private val businessOperations = LocalRpcBusinessOperations()
    private val authenticationAdmissions = LocalRpcAuthenticationAdmission(MAXIMUM_CALLBACKS)
    private val sessionRegistry: LocalRpcSessionRegistry = LocalRpcSessionRegistry(
        registration = registration,
        cleanupScope = cleanupScope,
        parent = parent,
        maxLogins = MAXIMUM_LOGINS,
        maxCallbacks = MAXIMUM_CALLBACKS,
        onCleanupFailure = ::deny,
        onPeriodicReap = {
            businessRequestCustody.reap()
            currentIdentityRequestCustody.reap()
            authenticationIngress.reapPeriodic()
            physicalOriginalIngress.reapPeriodic()
            try {
                selfRegistrationIngress?.reapExpired()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.warn(
                    component = "rpc.master.session",
                    event = "self_reg_reap_error",
                    error = failure,
                )
            }
        },
        onExpiredSession = { session ->
            changesFamilies.removeRevoked(session)
            businessOperations.removeRevoked(session)
            physicalAndCreationIngress.removeRevoked(session)
        },
    )
    private val physicalAndCreationIngress: LocalRpcPhysicalAndCreationIngress = LocalRpcPhysicalAndCreationIngress(
        registration = registration,
        sessionRegistry = sessionRegistry,
        businessRequestCustody = businessRequestCustody,
        withAuthenticationAdmission = ::withAuthenticationAdmission,
        authenticateScopedSession = ::authenticateOwned,
    )

    init {
        sessionRegistry.startCleanup()
    }

    private class ScopedAuthContext(
        val peer: LocalMasterRpcRegisteredPeer,
        val credentials: LocalGatewayCredentials,
        val bearerDigest: PayloadDigest,
        val epoch: LocalMasterRpcSessionEpoch?,
        trace: LocalMasterRpcReadTrace,
    ) {
        var stage: LocalMasterRpcReadStage by trace
        var unretained: LocalRpcIdentityBinding? = null
        var unretainedScope: RpcAuthorizationScope? = null

        fun markPublished() {
            unretained = null
            unretainedScope = null
        }
    }

    private class ResolvedRetainedScope(
        val existing: LocalRpcSessionEntry?,
        val binding: LocalRpcIdentityBinding,
        val base: RpcAuthorizationScope,
    )

    fun install(configuration: RpcHostConfiguration) {
        configuration.registerScopedWithPhysicalSession(
            currentIdentityProcedureWithCustody(currentIdentityRequestCustody),
            authenticate = ::authenticate,
            authorize = ::authorize,
            handler = ::currentIdentity,
        )
        authenticationIngress.install(configuration)
        physicalOriginalIngress.install(configuration)
        selfRegistrationIngress?.install(configuration)
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(LocalMasterPhysicalRpcProtocolV1.INTERACTIVE),
            authenticate = physicalAndCreationIngress::authenticatePhysical,
            authorize = physicalAndCreationIngress::authorizePhysical,
            handler = physicalAndCreationIngress::physicalInteractive,
        )
        LocalRpcProfileDescriptor.all.forEach { descriptor ->
            installBusiness(configuration, descriptor)
        }
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(LocalMasterChangesBatchRpcProtocolV1.SNAPSHOT),
            authenticate = { context, request ->
                authenticateChanges(
                    context,
                    request,
                    LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    request.selections,
                    LocalMasterChangesBatchRpcProtocolV1.SNAPSHOT.name,
                    request.bindingDigest,
                )
            },
            authorize = ::authorizeChanges,
            handler = ::snapshotBatchBusiness,
        )
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(LocalMasterChangesBatchRpcProtocolV1.PULL),
            authenticate = { context, request ->
                authenticateChanges(
                    context,
                    request,
                    LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    request.selections,
                    LocalMasterChangesBatchRpcProtocolV1.PULL.name,
                    request.bindingDigest,
                )
            },
            authorize = ::authorizeChanges,
            handler = ::pullBatchBusiness,
        )
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(LocalMasterEmployeeCreationRpcProtocolV1.PROCEDURE),
            authenticate = physicalAndCreationIngress::authenticateCreation,
            authorize = physicalAndCreationIngress::authorizeCreation,
            handler = physicalAndCreationIngress::employeeCreation,
        )
    }

    /** The registration fixes the profile; no request field or configuration key chooses it. */
    private fun installBusiness(configuration: RpcHostConfiguration, descriptor: LocalRpcProfileDescriptor) {
        val profile = descriptor.profile
        val read = descriptor.readProcedure
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(read),
            authenticate = { context, request ->
                authenticateChanges(
                    context, request, profile, listOf(request.request), read.name,
                    LocalMasterChangesRpcProtocolV1.selectorBinding(request.request),
                )
            },
            authorize = ::authorizeChanges,
            handler = { context, request -> readBusiness(context, request, profile) },
        )
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(descriptor.executeProcedure),
            authenticate = { context, request ->
                authenticateBusiness(context, request, LocalMasterRpcBusinessAccess.Execute(request.request, profile))
            },
            authorize = ::authorizeBusiness,
            handler = { context, request -> executeBusiness(context, request, profile) },
        )
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(descriptor.lookupProcedure),
            authenticate = { context, request ->
                authenticateBusiness(context, request, LocalMasterRpcBusinessAccess.Lookup(request.identity, profile))
            },
            authorize = ::authorizeBusiness,
            handler = { context, request -> lookupBusiness(context, request, profile) },
        )
        installChanges(configuration, descriptor)
    }

    /** Each registration fixes both the profile and the meaning of its progress field. */
    private fun installChanges(configuration: RpcHostConfiguration, descriptor: LocalRpcProfileDescriptor) {
        val profile = descriptor.profile
        val procedures = descriptor.changesProcedures
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(procedures.SNAPSHOT),
            authenticate = { context, request ->
                authenticateChanges(
                    context, request, profile, listOf(request.selection), procedures.SNAPSHOT.name, request.bindingDigest,
                )
            },
            authorize = ::authorizeChanges,
            handler = { context, request -> changesBusiness(context, request, profile, pull = false) },
        )
        configuration.registerScopedWithPhysicalSession(
            ownedBusinessProcedure(procedures.PULL),
            authenticate = { context, request ->
                authenticateChanges(
                    context, request, profile, listOf(request.selection), procedures.PULL.name, request.bindingDigest,
                )
            },
            authorize = ::authorizeChanges,
            handler = { context, request -> changesBusiness(context, request, profile, pull = true) },
        )
    }

    /** Deny before awaiting any owned cleanup or invoking SDK/native operations. */
    fun deny() {
        sessionRegistry.markRetired()
        businessRequestCustody.deny()
        currentIdentityRequestCustody.deny()
        authenticationIngress.deny()
        physicalOriginalIngress.deny()
        selfRegistrationIngress?.deny()
        if (ownsRegistration) registration.retireAll()
    }

    internal fun isCurrentForServing(): Boolean = !isRetired()

    private fun isRetired(): Boolean = sessionRegistry.isRetired()

    suspend fun closeOwned() = closeOwnedSessionsAndChildren(
        deny = ::deny,
        ownsRegistration = ownsRegistration,
        awaitSessionRevocation = { registration.awaitSessionRevocation() },
        snapshotActiveSessions = { sessionRegistry.snapshotActiveSessions() },
        revokeSession = { registration.revokeApplicationSession(it) },
        stopCleanupJob = { sessionRegistry.stopCleanupJob() },
        closeAuthentication = { authenticationIngress.closeOwned() },
        closePhysicalOriginal = { physicalOriginalIngress.closeOwned() },
        closeSelfRegistration = selfRegistrationIngress?.let { ingress -> { ingress.closeOwned() } },
        awaitCallbacksDrained = { sessionRegistry.awaitCallbacksDrained() },
        destroyCurrentIdentityCustody = { currentIdentityRequestCustody.destroyAfterDrain() },
        retireBindingsAndClear = {
            sessionRegistry.retireAllBindingsAndClear {
                changesFamilies.removeAllRevoked()
                businessOperations.removeAllRevoked()
                physicalAndCreationIngress.removeAllRevoked()
            }
        },
        destroyBusinessCustody = { businessRequestCustody.destroyAfterDrain() },
    )

    private suspend fun <T> withCallback(
        refuse: () -> T,
        cleanup: suspend () -> Unit = {},
        work: suspend () -> T,
    ): T = sessionRegistry.withCallback(refuse, cleanup, work)

    /** Same physical callback admission remains serial; an unrelated Client must not
     * spend its SDK authentication budget waiting for another connection's native reads.
     * Callback slots bound all queued/active lanes, and close drains callbacks before cleanup. */
    private suspend fun withAuthenticationAdmission(
        context: RpcAuthenticationContext,
        work: suspend () -> RpcAuthorizationScope?,
    ): RpcAuthorizationScope? {
        val trace = LocalMasterRpcReadTrace(
            LocalMasterRpcReadTracePhase.AUTHENTICATION_QUEUE,
            LocalMasterRpcReadStage.BASE_SCOPE,
        )
        return try {
            authenticationAdmissions.withPhysical(context.physicalSession, { null }) {
                trace.finish()
                work()
            }
        } finally {
            trace.finish()
        }
    }

    private suspend fun authenticateScopedPeer(
        context: RpcAuthenticationContext,
        captureEpoch: Boolean,
        validateShape: () -> Boolean,
        createBearer: () -> OpaqueCredential,
        computeBearerDigest: () -> PayloadDigest,
        onRevokeUnretainedScope: suspend (RpcApplicationSession) -> Unit = {},
        block: suspend (ScopedAuthContext) -> RpcAuthorizationScope?,
    ): RpcAuthorizationScope? {
        var bearer: OpaqueCredential? = null
        val trace = LocalMasterRpcReadTrace(LocalMasterRpcReadTracePhase.AUTHENTICATE, LocalMasterRpcReadStage.REQUEST_SHAPE)
        var stage by trace
        var accepted = false
        var diagnosticFailure: Throwable? = null
        var authContext: ScopedAuthContext? = null
        try {
            currentCoroutineContext().ensureActive()
            if (isRetired() || !validateShape()) return null
            sessionRegistry.discardExpiredEntries()
            val epoch = if (captureEpoch) {
                // Capture before the first authoritative read. A security write or Host
                // retirement that intervenes must reject even a freshly checked login.
                stage = LocalMasterRpcReadStage.SESSION_EPOCH
                registration.captureSessionEpoch() ?: return null
            } else {
                null
            }
            stage = LocalMasterRpcReadStage.PEER
            val peer = registration.register(context.physicalSession) ?: return null
            currentCoroutineContext().ensureActive()
            if (isRetired() || !peer.isCurrent() || context.peer != context.physicalSession.peer) return null
            val credential = createBearer().also { bearer = it }
            val credentials = LocalGatewayCredentials(peer.nativePeer.connectionId, credential)
            val bearerDigest = computeBearerDigest()
            val scopedAuth = ScopedAuthContext(peer, credentials, bearerDigest, epoch, trace).also {
                authContext = it
            }
            val published = block(scopedAuth)
            accepted = published != null
            return published
        } catch (cancelled: CancellationException) {
            diagnosticFailure = cancelled
            throw cancelled
        } catch (failure: Exception) {
            diagnosticFailure = failure
            currentCoroutineContext().ensureActive()
            return null
        } finally {
            trace.finish()
            if (!accepted) {
                reportLocalMasterRpcReadFailure(
                    stage,
                    diagnosticFailure ?: if (stage == LocalMasterRpcReadStage.RESOURCE_RETENTION) Throwable() else null,
                )
            }
            bearer?.destroy()
            withContext(NonCancellable) {
                val activeContext = authContext
                activeContext?.unretained?.let { binding ->
                    try {
                        val candidate = activeContext.unretainedScope
                        if (candidate == null) {
                            binding.releaseUnpublishedApplicationSession()
                        } else {
                            registration.revokeApplicationSession(candidate.session)
                            // This candidate never escaped into a Host entry. A rejected
                            // epoch must release its login, not close a shared current link.
                            binding.releaseExpiredApplicationSession()
                            onRevokeUnretainedScope(candidate.session)
                        }
                    } catch (failure: Throwable) {
                        sessionRegistry.recordFailedCleanup(binding)
                        throw failure
                    }
                }
            }
        }
    }

    private suspend fun bindAssociatedPeer(
        context: RpcAuthenticationContext,
        auth: ScopedAuthContext,
        lifetimeMillis: Long,
        authenticated: LocalMasterRpcBindingAuthentication? = null,
    ): LocalRpcIdentityBinding? = LocalRpcIdentityBinding.bindAssociated(
        context,
        auth.credentials,
        registration.principals,
        LocalRpcAssociatedPhysicalPeerProvenance { physical ->
            if (isRetired() || physical !== auth.peer.physicalSession || !auth.peer.isCurrent()) null
            else LocalRpcAssociatedPhysicalPeer(auth.peer.nativePeer, auth.peer.association)
        },
        lifetimeMillis.milliseconds,
        authenticated,
    )

    private suspend fun resolveOrBindRetainedScope(
        context: RpcAuthenticationContext,
        auth: ScopedAuthContext,
        retainedProtected: Boolean,
        sessionResource: String,
        skipPrincipalCheckWhenEmpty: Boolean,
        matchesEntry: (LocalRpcSessionEntry) -> Boolean,
        hasHeadroom: suspend (LocalRpcSessionEntry) -> Boolean,
    ): ResolvedRetainedScope? {
        val retained = if (retainedProtected) {
            sessionRegistry.findLast(matchesEntry)
        } else if (skipPrincipalCheckWhenEmpty && sessionRegistry.hasNone(matchesEntry)) {
            null
        } else {
            auth.stage = LocalMasterRpcReadStage.PRINCIPAL
            val principal = registration.principals.authenticateLocal(auth.credentials) ?: return null
            if (principal.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
                principal.scope != auth.peer.nativePeer.scope ||
                principal.deviceId != auth.peer.nativePeer.deviceId
            ) return null
            sessionRegistry.findLast {
                matchesEntry(it) && samePrincipal(it.binding.originalIdentityFor(it.scope), principal)
            }
        }
        val existing = if (retained?.binding?.canAdmitResource(RESOURCE_ADMISSION_BUDGET) == true &&
            hasHeadroom(retained)
        ) retained else null
        auth.stage = LocalMasterRpcReadStage.BASE_SCOPE
        val binding: LocalRpcIdentityBinding
        val base: RpcAuthorizationScope
        if (existing != null) {
            binding = existing.binding
            // Only immutable SDK correlation DATA. The protected endpoint must freshly
            // authenticate and match this exact original before a scope can escape.
            base = (if (retainedProtected) {
                binding.retainedOperationScope(context, existing.scope, sessionResource)
            } else {
                binding.authorizationScope(context, sessionResource)
            }) ?: return null
        } else {
            if (!sessionRegistry.hasCapacity()) return null
            val authenticated = if (retainedProtected) {
                registration.authenticateResourceBinding(auth.credentials) ?: return null
            } else {
                null
            }
            val lifetime = (if (authenticated != null) {
                authenticated.remainingLifetimeMillis()
            } else {
                registration.remainingSessionLifetimeMillis(auth.credentials)
            }) ?: return null
            binding = bindAssociatedPeer(
                context = context,
                auth = auth,
                lifetimeMillis = minOf(lifetime, MAXIMUM_BUSINESS_SESSION_LIFETIME_MILLIS),
                authenticated = authenticated,
            ) ?: return null
            auth.unretained = binding
            base = (if (retainedProtected) {
                binding.takeInitialAssociatedScope(context, sessionResource)
            } else {
                binding.authorizationScope(context, sessionResource)
            }) ?: return null
            auth.unretainedScope = base
        }
        return ResolvedRetainedScope(existing, binding, base)
    }

    private suspend fun authenticate(
        context: RpcAuthenticationContext,
        request: LocalRpcCurrentIdentityRequest,
    ): RpcAuthorizationScope? {
        if (!request.claimForCallback()) return null
        return withCallback({ null }, cleanup = {
            request.destroy()
            request.awaitCleanup()
            currentIdentityRequestCustody.reap()
        }) { withAuthenticationAdmission(context) { authenticateOwned(context, request) } }
    }

    private suspend fun authenticateOwned(
        context: RpcAuthenticationContext,
        request: LocalRpcCurrentIdentityRequest,
        resource: String = RESOURCE,
        businessBearerDigest: PayloadDigest? = null,
        creation: Boolean = false,
        physicalInteractive: Boolean = false,
        physicalContinuation: Boolean = false,
    ): RpcAuthorizationScope? {
        val scoped = creation || physicalInteractive
        return authenticateScopedPeer(
            context = context,
            captureEpoch = true,
            validateShape = { request.access.size == 52 },
            createBearer = { OpaqueCredential(request.access) },
            computeBearerDigest = { sha256(request.access) },
        ) { auth ->
            val epoch = checkNotNull(auth.epoch)
            // Never adopt an existing entry without first validating THIS request's bearer.
            auth.stage = LocalMasterRpcReadStage.PRINCIPAL
            val principal = registration.principals.authenticateLocal(auth.credentials)
            currentCoroutineContext().ensureActive()
            if (principal == null || principal.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
                principal.scope != auth.peer.nativePeer.scope || principal.deviceId != auth.peer.nativePeer.deviceId
            ) return@authenticateScopedPeer null
            auth.stage = LocalMasterRpcReadStage.BASE_SCOPE
            val candidates = sessionRegistry.filterIfActive(skip = creation) {
                (if (physicalInteractive) it.physicalInteractive else !it.scoped) &&
                    it.physical === context.physicalSession && it.sessionId == principal.sessionId &&
                    it.businessBearerDigest == auth.bearerDigest
            }
            // A native continuation needs a current resource through its owned operation.
            // Keep the original finite SDK lifetime and leave previous replies/custody intact;
            // a nearly expired pool entry cannot admit a new physical Begin invocation. However,
            // a continuation (Next/NativeResult/Publish/Deny) for an already-admitted invocation
            // must be able to reuse an active binding with remaining finite SDK lifetime without
            // calling remainingSessionLifetimeMillis on the single-worker LocalMasterEndpoint
            // (which may currently be awaiting that continuation — AB-BA deadlock, #685). Fresh
            // bearer, principal, and physicalInteractiveSessionCurrent checks still run below.
            val existing = if (physicalInteractive) {
                candidates.lastOrNull { it.binding.canAdmitResource(RESOURCE_ADMISSION_BUDGET) }
                    ?: if (physicalContinuation) candidates.lastOrNull {
                        it.binding.canAdmitResource(1.milliseconds)
                    } else null
            } else candidates.firstOrNull()
            if (physicalInteractive && candidates.isNotEmpty() && existing == null) {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.RESOURCE_RETENTION, null)
            }
            if (existing != null) {
                auth.stage = LocalMasterRpcReadStage.SCOPED_BINDING
                // Ordinary CURRENT already freshly verified THIS bearer above. Reuse
                // only the exact SDK/physical owner and explicitly match its original;
                // the retained census below and CURRENT result checks remain mandatory.
                val scope = (if (!scoped) existing.binding.retainedOperationScope(context, existing.scope, resource)
                else existing.binding.authorizationScope(context, resource)) ?: return@authenticateScopedPeer null
                val original = existing.binding.originalIdentityFor(scope) ?: return@authenticateScopedPeer null
                if (!samePrincipal(original, principal)) return@authenticateScopedPeer null
                auth.stage = LocalMasterRpcReadStage.RESOURCE_RETENTION
                // This exact identity-only object has remained in the revocation census.
                // Fresh original verification above plus its irreversible retained cut
                // survives unrelated writes; it cannot admit a new or resource session.
                if (physicalInteractive) {
                    if (!registration.physicalInteractiveSessionCurrent(auth.credentials, existing.peer, scope.session)) {
                        return@authenticateScopedPeer null
                    }
                } else if (!registration.existingIdentitySessionCurrent(scope.session, original)) {
                    return@authenticateScopedPeer null
                }
                auth.stage = LocalMasterRpcReadStage.FINAL_STATE
                return@authenticateScopedPeer scope.takeIf { !isRetired() && auth.peer.isCurrent() && it.session.isActive }
            }
            if (!sessionRegistry.hasCapacity()) return@authenticateScopedPeer null
            auth.stage = LocalMasterRpcReadStage.ORIGINAL_BINDING
            val lifetime = registration.remainingSessionLifetimeMillis(auth.credentials) ?: return@authenticateScopedPeer null
            currentCoroutineContext().ensureActive()
            // Terminal SDK acknowledgement/record eviction does not revoke its application
            // session. Bound per-request creation custody independently of the employee's
            // longer login, so the existing expiry cleanup can reclaim its finite census.
            // Expiry with an uncertain delivery preserves the durable original for fresh lookup.
            val bindingLifetime = if (!scoped) lifetime else minOf(lifetime, MAXIMUM_BUSINESS_SESSION_LIFETIME_MILLIS)
            val binding = bindAssociatedPeer(context, auth, bindingLifetime) ?: return@authenticateScopedPeer null
            auth.unretained = binding
            val scope = binding.authorizationScope(context, resource) ?: return@authenticateScopedPeer null
            auth.unretainedScope = scope
            currentCoroutineContext().ensureActive()
            if (scope.session.sessionId != principal.sessionId.value) return@authenticateScopedPeer null
            // No native read or binding cleanup runs under the database's short fence.
            // Retain before local publication so close/write owns this exact SDK session.
            val original = binding.originalIdentityFor(scope) ?: return@authenticateScopedPeer null
            auth.stage = LocalMasterRpcReadStage.RESOURCE_RETENTION
            if (creation || physicalInteractive) {
                // The creation service itself re-checks ADMINISTER and current state per call.
                if (!registration.retainResourceApplicationSession(epoch, scope.session, original) &&
                    !registration.retainVerifiedQueryApplicationSession(auth.credentials, scope.session, auth.peer, original)
                ) return@authenticateScopedPeer null
                if (creation && registration.employeeCreationService() == null) return@authenticateScopedPeer null
                if (physicalInteractive &&
                    !registration.physicalInteractiveSessionCurrent(auth.credentials, auth.peer, scope.session)
                ) return@authenticateScopedPeer null
            } else if (!registration.retainApplicationSession(epoch, scope.session, original) &&
                !registration.retainVerifiedIdentityApplicationSession(auth.credentials, scope.session, auth.peer, original)
            ) return@authenticateScopedPeer null
            auth.stage = LocalMasterRpcReadStage.PUBLICATION
            val published = sessionRegistry.publishEntry(
                peer = auth.peer,
                scope = scope,
                duplicateCheck = if (!scoped) { entries ->
                    entries.any {
                        !it.scoped && it.physical === context.physicalSession &&
                            it.sessionId == principal.sessionId && it.businessBearerDigest == auth.bearerDigest
                    }
                } else null,
            ) {
                LocalRpcSessionEntry(
                    physical = context.physicalSession,
                    sessionId = principal.sessionId,
                    peer = auth.peer,
                    binding = binding,
                    scope = scope,
                    businessBearerDigest = businessBearerDigest ?: auth.bearerDigest,
                    creation = creation,
                    physicalInteractive = physicalInteractive,
                )
            }
            if (!published) return@authenticateScopedPeer null
            auth.markPublished()
            scope
        }
    }

    private fun <Q : LocalMasterRpcOwnedRequestV1, R, E> ownedBusinessProcedure(
        shared: RpcProcedure<Q, R, E>,
    ): RpcProcedure<Q, R, E> = RpcProcedure(
        shared.name, shared.version,
        businessRequestCustody.serializer(shared.request, { it.isCleanupComplete },
            { it.destroyIfUnclaimed() }, { it.destroy() }, { it.awaitCleanup() }),
        shared.response, shared.applicationError, shared.retrySafety,
        shared.requestLimitBytes, shared.responseLimitBytes, shared.errorLimitBytes,
    )

    internal suspend fun authenticateBusiness(
        context: RpcAuthenticationContext,
        request: LocalMasterRpcOwnedRequestV1,
        access: LocalMasterRpcBusinessAccess,
    ): RpcAuthorizationScope? {
        if (!request.claimForCallback()) return null
        return withCallback({ null }, cleanup = {
            request.destroy(); request.awaitCleanup(); businessRequestCustody.reap()
        }) {
            withAuthenticationAdmission(context) {
                authenticateBusinessOwned(context, request, access, procedureName(access))
            }
        }
    }

    /** One genuine operation session per exact physical/principal/profile, with immutable call DATA. */
    private suspend fun authenticateBusinessOwned(
        context: RpcAuthenticationContext,
        request: LocalMasterRpcOwnedRequestV1,
        access: LocalMasterRpcBusinessAccess,
        procedure: String,
    ): RpcAuthorizationScope? = authenticateScopedPeer(
        context = context,
        captureEpoch = true,
        validateShape = { access !is LocalMasterRpcBusinessAccess.Read },
        createBearer = { request.useBearer(::OpaqueCredential) },
        computeBearerDigest = { request.useBearer(::sha256) },
        onRevokeUnretainedScope = { businessOperations.removeRevoked(it) },
    ) { auth ->
        val epoch = checkNotNull(auth.epoch)
        // LAN/warehouse protected authorization below freshly verifies the bearer and matches
        // the exact retained original after its queue wait. Selection here is only DATA;
        // it supplies no current employee authority. Other profiles retain their separate
        // preliminary verification. A new binding always performs fresh verification.
        val retainedProtected = usesRetainedProtectedCheck(access.profile)
        val resolved = resolveOrBindRetainedScope(
            context = context,
            auth = auth,
            retainedProtected = retainedProtected,
            sessionResource = OPERATIONS_SESSION_RESOURCE,
            skipPrincipalCheckWhenEmpty = true,
            matchesEntry = { entry ->
                entry.operationProfile == access.profile &&
                    entry.physical === context.physicalSession &&
                    entry.peer === auth.peer &&
                    entry.businessBearerDigest == auth.bearerDigest
            },
            hasHeadroom = { entry -> businessOperations.hasSessionHeadroom(entry.scope.session) },
        ) ?: return@authenticateScopedPeer null
        auth.stage = LocalMasterRpcReadStage.ORIGINAL_BINDING
        val original = resolved.binding.originalIdentityFor(resolved.base) ?: return@authenticateScopedPeer null
        // New SDK resources require the captured epoch. Existing resources stay
        // continuously fenced; the protected authorization below freshly rejoins
        // this exact original identity and current operation requirements.
        auth.stage = LocalMasterRpcReadStage.RESOURCE_RETENTION
        if (resolved.existing == null &&
            !registration.retainResourceApplicationSession(epoch, resolved.base.session, original) &&
            !registration.retainVerifiedQueryApplicationSession(auth.credentials, resolved.base.session, auth.peer, original)
        ) return@authenticateScopedPeer null
        auth.stage = LocalMasterRpcReadStage.QUERY_AUTHORIZATION
        val allowed = if (retainedProtected) {
            if (resolved.existing != null &&
                access.profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                registration.supportsFenceBackedOriginalReads() &&
                registration.currentHistoryGeneration() >= 0L &&
                resolved.binding.isWithinAuthoritativeExpiry(registration.observeMonotonicMoment())
            ) {
                // Reused fence-backed LAN_BUSINESS operation session: LocalMasterRpcSessionFence
                // synchronously revokes resolved.base.session before any employee/session/device/
                // policy commit, and the handler + Success still run full Room auth.
                registration.isRetainedResourceSessionCurrent(auth.peer, resolved.base.session)
            } else {
                registration.authorizeChangesBusiness(
                    auth.credentials, access.profile, emptyList(), auth.peer, resolved.base.session, capacityOnly = true,
                ).result == LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY
            }
        } else {
            registration.authorizeBusiness(
                auth.credentials, access, requireRecovery = false, peer = auth.peer, resourceSession = resolved.base.session,
            )
        }
        if (!allowed) return@authenticateScopedPeer null
        auth.stage = LocalMasterRpcReadStage.SELECTOR_FAMILY
        val operation = businessOperations.admit(resolved.base.session, access, procedure, requestBinding = null)
            ?: return@authenticateScopedPeer null
        auth.stage = LocalMasterRpcReadStage.SCOPED_BINDING
        // LAN operation admission binds the exact request and freshly checked original
        // identity only. Execute, the protected handler and every data disclosure
        // retain their full current typed authorization. This immutable label
        // supplies neither operation authority nor result-disclosure permission.
        val scope = (if (retainedProtected) {
            resolved.binding.retainedOperationScope(context, resolved.base, operation.resource)
        } else {
            resolved.binding.authorizationScope(context, operation.resource)
        }) ?: return@authenticateScopedPeer null
        currentCoroutineContext().ensureActive()
        auth.stage = LocalMasterRpcReadStage.PUBLICATION
        if (resolved.existing == null) {
            val published = sessionRegistry.publishEntry(auth.peer, scope) {
                LocalRpcSessionEntry(
                    physical = context.physicalSession,
                    sessionId = original.sessionId,
                    peer = auth.peer,
                    binding = resolved.binding,
                    scope = scope,
                    businessBearerDigest = auth.bearerDigest,
                    operationProfile = access.profile,
                )
            }
            if (!published) return@authenticateScopedPeer null
            auth.markPublished()
        }
        auth.stage = LocalMasterRpcReadStage.FINAL_STATE
        scope.takeIf { !isRetired() && auth.peer.isCurrent() && it.session.isActive }
    }

    internal suspend fun authenticateChanges(
        context: RpcAuthenticationContext,
        request: LocalMasterRpcOwnedRequestV1,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
        procedure: String,
        arguments: PayloadDigest,
    ): RpcAuthorizationScope? {
        if (!request.claimForCallback()) return null
        return withCallback({ null }, cleanup = {
            request.destroy(); request.awaitCleanup(); businessRequestCustody.reap()
        }) {
            withAuthenticationAdmission(context) {
                authenticateChangesOwned(context, request, profile, selections, procedure, arguments)
            }
        }
    }

    /** One genuine READ-only session per exact physical/principal/profile, not one per poll. */
    private suspend fun authenticateChangesOwned(
        context: RpcAuthenticationContext,
        request: LocalMasterRpcOwnedRequestV1,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
        procedure: String,
        arguments: PayloadDigest,
    ): RpcAuthorizationScope? = authenticateScopedPeer(
        context = context,
        captureEpoch = false,
        validateShape = {
            changesProcedure(profile, procedure) && selections.size in 1..32 &&
                selections.sumOf { it.payload.size.toLong() } <= 65_536
        },
        createBearer = { request.useBearer(::OpaqueCredential) },
        computeBearerDigest = { request.useBearer(::sha256) },
        onRevokeUnretainedScope = { changesFamilies.removeRevoked(it) },
    ) { auth ->
        val retainedProtected = usesRetainedProtectedCheck(profile)
        val resolved = resolveOrBindRetainedScope(
            context = context,
            auth = auth,
            retainedProtected = retainedProtected,
            sessionResource = CHANGES_SESSION_RESOURCE,
            skipPrincipalCheckWhenEmpty = false,
            matchesEntry = { entry ->
                entry.changesProfile == profile &&
                    entry.physical === context.physicalSession &&
                    entry.peer === auth.peer &&
                    entry.businessBearerDigest == auth.bearerDigest
            },
            hasHeadroom = { entry -> changesFamilies.hasSessionHeadroom(entry.scope.session, selections) },
        ) ?: return@authenticateScopedPeer null
        auth.stage = LocalMasterRpcReadStage.ORIGINAL_BINDING
        val original = resolved.binding.originalIdentityFor(resolved.base) ?: return@authenticateScopedPeer null
        // New query resources stage exact denial metadata BEFORE a fresh protected
        // principal read owned by the registry. Relevant writes retire the candidate;
        // unrelated writes cannot invalidate that fresh read via a global epoch.
        // Reused resources remain continuously fenced and the protected query below
        // still checks current original identity and permissions on its own writer.
        auth.stage = LocalMasterRpcReadStage.RESOURCE_RETENTION
        if (resolved.existing == null && !registration.retainVerifiedQueryApplicationSession(
                auth.credentials, resolved.base.session, auth.peer, original,
            )
        ) return@authenticateScopedPeer null
        auth.stage = LocalMasterRpcReadStage.QUERY_AUTHORIZATION
        val prefetchHistoryGen = if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
            registration.currentHistoryGeneration()
        } else -1L
        val prefetchObservedAt = if (prefetchHistoryGen >= 0L) registration.observeMonotonicMoment() else null
        val authorization = registration.authorizeChangesBusiness(
            auth.credentials, profile, selections, auth.peer, resolved.base.session,
        )
        val captured = when (authorization.result) {
            LocalMasterChangesRpcAccessResultV1.DENIED ->
                return@authenticateScopedPeer null
            LocalMasterChangesRpcAccessResultV1.UNAVAILABLE ->
                LocalRpcChangesScope.unavailable(procedure, arguments)
            LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY -> LocalRpcChangesScope.capacity(procedure, arguments)
            LocalMasterChangesRpcAccessResultV1.MALFORMED_ONLY -> LocalRpcChangesScope.malformed(procedure, arguments)
            LocalMasterChangesRpcAccessResultV1.ALLOWED -> {
                auth.stage = LocalMasterRpcReadStage.SELECTOR_FAMILY
                when (val admitted = changesFamilies.admit(resolved.base.session, selections)) {
                    LocalRpcChangesFamilies.Admission.Conflict -> return@authenticateScopedPeer null
                    LocalRpcChangesFamilies.Admission.Capacity -> LocalRpcChangesScope.capacity(procedure, arguments)
                    is LocalRpcChangesFamilies.Admission.Retained -> LocalRpcChangesScope.data(
                        procedure,
                        admitted.family.digest,
                        arguments,
                        checkNotNull(projectionBinding(authorization, procedure, profile)),
                    )
                }
            }
        }
        // Malformed/capacity/unavailable refusal scopes must independently qualify the current
        // protected original before any SDK scope escapes. Genuine DENIED stays null (Unauthorized).
        auth.stage = LocalMasterRpcReadStage.REFUSAL_AUTHORIZATION
        if (captured.noDataOnly) {
            val refusalCheck = registration.authorizeChangesBusiness(
                auth.credentials, profile, emptyList(), auth.peer, resolved.base.session, capacityOnly = true,
            ).result
            val refusalAllowed = refusalCheck == LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY ||
                (captured.refusal == LocalMasterChangesFailureV1.SERVICE_BUSY &&
                    refusalCheck == LocalMasterChangesRpcAccessResultV1.UNAVAILABLE)
            if (!refusalAllowed) return@authenticateScopedPeer null
        }
        auth.stage = LocalMasterRpcReadStage.SCOPED_BINDING
        // The same callback already verified this exact original binding and then
        // freshly joined it to the retained resource session and protected query.
        // Only immutable correlation metadata changes here. Invoke, Execute and every
        // disclosure still run their own fresh original/query authorization below.
        val scope = RpcAuthorizationScope(resolved.base.session, captured.resource)
        val prefetchedBatch = if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            !captured.noDataOnly &&
            captured.projection != null &&
            prefetchHistoryGen >= 0L &&
            authorization.prefetchedSnapshots != null &&
            registration.currentHistoryGeneration() == prefetchHistoryGen
        ) {
            PrefetchedChangesBatch(
                procedure = procedure,
                resource = scope.resource,
                projection = captured.projection,
                historyGeneration = prefetchHistoryGen,
                observedAt = prefetchObservedAt,
                snapshots = authorization.prefetchedSnapshots!!,
            )
        } else null
        currentCoroutineContext().ensureActive()
        auth.stage = LocalMasterRpcReadStage.PUBLICATION
        if (resolved.existing == null) {
            var createdEntry: LocalRpcSessionEntry? = null
            val published = sessionRegistry.publishEntry(auth.peer, scope) {
                LocalRpcSessionEntry(
                    physical = context.physicalSession,
                    sessionId = original.sessionId,
                    peer = auth.peer,
                    binding = resolved.binding,
                    scope = scope,
                    businessBearerDigest = auth.bearerDigest,
                    changesProfile = profile,
                ).also { createdEntry = it }
            }
            if (!published) return@authenticateScopedPeer null
            if (prefetchedBatch != null) createdEntry?.prefetchedChangesBatches?.put(scope.resource, prefetchedBatch)
            auth.markPublished()
        } else if (prefetchedBatch != null) {
            resolved.existing.prefetchedChangesBatches.put(scope.resource, prefetchedBatch)
        }
        auth.stage = LocalMasterRpcReadStage.FINAL_STATE
        scope.takeIf { !isRetired() && auth.peer.isCurrent() && it.session.isActive }
    }

    internal suspend fun authorizeChanges(context: RpcAuthorizationContext): Boolean = withCallback({ false }) {
        val authzMark = kotlin.time.TimeSource.Monotonic.markNow()
        val phase = when (context.operation) {
            RpcAuthorizationOperation.Invoke -> LocalMasterRpcReadTracePhase.AUTHORIZE_INVOKE
            RpcAuthorizationOperation.Execute -> LocalMasterRpcReadTracePhase.AUTHORIZE_EXECUTE
            RpcAuthorizationOperation.Success -> LocalMasterRpcReadTracePhase.AUTHORIZE_SUCCESS
            else -> LocalMasterRpcReadTracePhase.AUTHORIZE_CONTROL
        }
        val trace = LocalMasterRpcReadTrace(phase, LocalMasterRpcReadStage.AUTHORIZATION_ENTRY)
        var stage by trace
        var accepted = false
        try {
            if (isRetired() || context.procedureVersion != 1) return@withCallback false
            val entry = sessionRegistry.findFirst { it.scope.session === context.scope.session }
                ?: return@withCallback false
            stage = LocalMasterRpcReadStage.AUTHORIZATION_SCOPE
            val profile = entry.changesProfile ?: return@withCallback false
            if (!changesProcedure(profile, context.procedureName)) return@withCallback false
            val scope = LocalRpcChangesScope.parse(context.scope.resource, context.procedureName) ?: return@withCallback false
            stage = LocalMasterRpcReadStage.AUTHORIZATION_CREDENTIALS
            // The protected endpoint freshly authenticates and joins the exact retained
            // original resource session after its actual queue wait for every profile.
            // Avoid a second native employee verification before that SAME check; this
            // loan is only DATA and cannot authorize output.
            val retainedProtected = usesRetainedProtectedCheck(profile)
            val credentials = entry.binding.retainedCredentialsForProtectedOriginalCheck(context)
                ?: return@withCallback false
            try {
                // SDK ApplicationError/Failure/Receipt cannot carry a business projection. A
                // no-data scope can never authorize Success, regardless of later query eligibility.
                val noData = context.operation == RpcAuthorizationOperation.ApplicationError ||
                    context.operation == RpcAuthorizationOperation.Failure ||
                    context.operation == RpcAuthorizationOperation.Receipt ||
                    context.operation == RpcAuthorizationOperation.Cancel
                stage = LocalMasterRpcReadStage.AUTHORIZATION_CURRENT
                val admission = retainedProtected &&
                    context.operation in setOf(RpcAuthorizationOperation.Invoke, RpcAuthorizationOperation.Execute)
                if (context.operation == RpcAuthorizationOperation.Receipt ||
                    context.operation == RpcAuthorizationOperation.Cancel
                ) {
                    entry.verifiedChangesCuts.remove(context.scope.resource)
                }
                val allowed = if (noData || scope.noDataOnly || admission) {
                    if (context.operation == RpcAuthorizationOperation.Success) false
                    else if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        !scope.noDataOnly &&
                        registration.supportsFenceBackedOriginalReads() &&
                        registration.currentHistoryGeneration() >= 0L &&
                        entry.binding.isWithinAuthoritativeExpiry(registration.observeMonotonicMoment())
                    ) {
                        // Bodyless control / admission stage for a production fence-backed
                        // LAN_BUSINESS resource session: LocalMasterRpcSessionFence synchronously
                        // revokes entry.scope.session before any employee/session/device/policy
                        // commit, authoritative expiry is verified on the Master monotonic clock,
                        // and the handler still runs full Room auth (#901).
                        registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session)
                    } else {
                        val check = registration.authorizeChangesBusiness(
                            credentials, profile, emptyList(), entry.peer, entry.scope.session, capacityOnly = true,
                        ).result
                        check == LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY ||
                            (scope.refusal == LocalMasterChangesFailureV1.SERVICE_BUSY &&
                                check == LocalMasterChangesRpcAccessResultV1.UNAVAILABLE)
                    }
                } else {
                    val family = changesFamilies.capture(entry.scope.session, checkNotNull(scope.family))
                        ?: return@withCallback false
                    val verifiedCut = if (context.operation in setOf(
                            RpcAuthorizationOperation.Success,
                            RpcAuthorizationOperation.Status,
                            RpcAuthorizationOperation.Duplicate,
                        ) && profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS
                    ) {
                        entry.verifiedChangesCuts.get(context.scope.resource)?.takeIf { cut ->
                            val currentGen = registration.currentHistoryGeneration()
                            if (cut.historyGeneration < 0L || currentGen != cut.historyGeneration) {
                                entry.verifiedChangesCuts.remove(context.scope.resource)
                                false
                            } else true
                        }
                    } else null
                    val observedNow = if (verifiedCut != null) registration.observeMonotonicMoment() else null
                    val fastSuccess = verifiedCut != null &&
                        verifiedCut.procedure == context.procedureName &&
                        verifiedCut.resource == context.scope.resource &&
                        verifiedCut.projection == scope.projection &&
                        verifiedCut.historyGeneration >= 0L &&
                        registration.currentHistoryGeneration() == verifiedCut.historyGeneration &&
                        entry.binding.isWithinAuthoritativeExpiry(observedNow) &&
                        isSameFreshChangesClockWindow(verifiedCut.observedAt, observedNow) &&
                        registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session) &&
                        changesFamilies.current(entry.scope.session, family)
                    if (fastSuccess) {
                        stage = LocalMasterRpcReadStage.AUTHORIZATION_BINDING
                        true
                    } else {
                        val current = registration.authorizeChangesBusiness(
                            credentials, profile, family.selections, entry.peer, entry.scope.session,
                        )
                        stage = LocalMasterRpcReadStage.AUTHORIZATION_BINDING
                        current.result == LocalMasterChangesRpcAccessResultV1.ALLOWED &&
                            (context.operation != RpcAuthorizationOperation.Success ||
                                projectionBinding(current, context.procedureName, profile) == scope.projection) &&
                            changesFamilies.current(entry.scope.session, family)
                    }
                }
                currentCoroutineContext().ensureActive()
                accepted = allowed && !isRetired() && entry.peer.isCurrent() && entry.scope.session.isActive
                accepted
            } finally {
                credentials.bearer.destroy()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            PosDiag.warn(
                component = "rpc.master.ingress",
                event = "authorize_changes_failed",
                fields = mapOf(
                    "procedure" to context.procedureName,
                    "operation" to context.operation.name,
                    "stage" to stage.name,
                ),
                error = failure,
            )
            false
        } finally {
            trace.finish()
            val authzMs = authzMark.elapsedNow().inWholeMilliseconds
            if (authzMs >= 200L) {
                PosDiag.warn(
                    component = "rpc.master.ingress",
                    event = "slow_stage",
                    latencyMs = authzMs,
                    fields = mapOf(
                        "stage" to "authorize_changes",
                        "procedure" to context.procedureName,
                        "operation" to context.operation.name,
                        "accepted" to accepted.toString(),
                    ),
                )
            }
            if (!accepted) reportLocalMasterRpcReadFailure(stage, null)
        }
    }

    private fun isSameFreshChangesClockWindow(
        captured: com.ukkera.pos.security.LocalAuthenticationObservation?,
        current: com.ukkera.pos.security.LocalAuthenticationObservation?,
    ): Boolean {
        if (captured == null || current == null) return false
        if (captured.issuerContextId != current.issuerContextId ||
            captured.moment.bootId != current.moment.bootId) return false
        val delta = current.moment.elapsedMillis - captured.moment.elapsedMillis
        return delta in 0L..15_000L
    }

    private fun changesProcedure(profile: LocalMasterRpcWorkflowProfile, name: String): Boolean =
        LocalRpcProfileDescriptor.forProfile(profile).acceptsChangesProcedure(name)

    private fun readProcedureName(profile: LocalMasterRpcWorkflowProfile): String =
        LocalRpcProfileDescriptor.forProfile(profile).readProcedure.name

    private fun usesRetainedProtectedCheck(profile: LocalMasterRpcWorkflowProfile): Boolean =
        LocalRpcProfileDescriptor.forProfile(profile).usesRetainedProtectedCheck

    private fun samePrincipal(
        left: LocalEmployeePrincipal?,
        right: LocalEmployeePrincipal,
    ): Boolean = left != null &&
        left.scope == right.scope && left.actorId == right.actorId && left.deviceId == right.deviceId &&
        left.sessionId == right.sessionId && left.sessionGeneration == right.sessionGeneration &&
        left.admissionRevision == right.admissionRevision && left.authenticationPurpose == right.authenticationPurpose

    internal suspend fun authorizeBusiness(context: RpcAuthorizationContext): Boolean = withCallback({ false }) {
        val authzMark = kotlin.time.TimeSource.Monotonic.markNow()
        val phase = when (context.operation) {
            RpcAuthorizationOperation.Invoke -> LocalMasterRpcReadTracePhase.AUTHORIZE_INVOKE
            RpcAuthorizationOperation.Execute -> LocalMasterRpcReadTracePhase.AUTHORIZE_EXECUTE
            RpcAuthorizationOperation.Success -> LocalMasterRpcReadTracePhase.AUTHORIZE_SUCCESS
            else -> LocalMasterRpcReadTracePhase.AUTHORIZE_CONTROL
        }
        val trace = LocalMasterRpcReadTrace(phase, LocalMasterRpcReadStage.AUTHORIZATION_ENTRY)
        var stage by trace
        var accepted = false
        try {
            if (isRetired()) return@withCallback false
            val entry = sessionRegistry.findFirst { it.scope.session === context.scope.session }
                ?: return@withCallback false
            stage = LocalMasterRpcReadStage.AUTHORIZATION_SCOPE
            val profile = entry.operationProfile ?: return@withCallback false
            val operation = businessOperations.capture(entry.scope.session, context.scope.resource)
                ?: return@withCallback false
            val access = operation.access
            if (access.profile != profile || context.procedureName != operation.procedure || context.procedureVersion != 1 ||
                !entry.peer.isCurrent()
            ) return@withCallback false
            stage = LocalMasterRpcReadStage.AUTHORIZATION_CREDENTIALS
            // The protected endpoint freshly authenticates and joins the exact retained
            // original resource session after its actual queue wait for every profile.
            val retainedProtected = usesRetainedProtectedCheck(profile)
            val credentials = entry.binding.retainedCredentialsForProtectedOriginalCheck(context)
                ?: return@withCallback false
            try {
                val recovery = context.operation != RpcAuthorizationOperation.Invoke &&
                    context.operation != RpcAuthorizationOperation.Execute
                stage = LocalMasterRpcReadStage.AUTHORIZATION_CURRENT
                // These exact SDK controls contain no business result and cannot execute a
                // command. Rejoin the SAME current identity/resource after the queue wait,
                // as the changes route already does for bodyless controls. Revalidating a
                // complete stock/financial producer graph for a Receipt delays unrelated
                // requests behind acknowledgement work. Success, status, duplicates and all
                // execution still require their complete current typed authorization below.
                // This typed business procedure has exactly one application error:
                // LocalMasterClientRpcErrorV1.UNAVAILABLE, containing no original/result
                // data. Requiring disclosure authority for that same denial suppresses
                // it (for example on a wrong lookup digest) until the Client times out.
                val bodylessControl = retainedProtected &&
                    (context.operation == RpcAuthorizationOperation.Receipt ||
                        context.operation == RpcAuthorizationOperation.Cancel ||
                        context.operation == RpcAuthorizationOperation.ApplicationError)
                val operationAdmission = retainedProtected &&
                    context.operation in setOf(RpcAuthorizationOperation.Invoke, RpcAuthorizationOperation.Execute)
                // These SDK stages admit the exact request only. The handler performs the
                // complete typed check before entering the protected kernel. Every result,
                // status and duplicate release still requires its fresh complete proof.
                if (context.operation == RpcAuthorizationOperation.Receipt ||
                    context.operation == RpcAuthorizationOperation.Cancel
                ) {
                    entry.verifiedBusinessSuccesses.remove(context.scope.resource)
                }
                val allowed = if (bodylessControl || operationAdmission) {
                    if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        registration.supportsFenceBackedOriginalReads() &&
                        registration.currentHistoryGeneration() >= 0L &&
                        entry.binding.isWithinAuthoritativeExpiry(registration.observeMonotonicMoment())
                    ) {
                        // Fence-backed + authoritative-expiry check for production LAN_BUSINESS
                        // bodyless controls/admission stages; handler and Success still run full
                        // typed Room authorization (#901).
                        registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session)
                    } else {
                        registration.authorizeChangesBusiness(
                            credentials, profile, emptyList(), entry.peer, entry.scope.session, capacityOnly = true,
                        ).result == LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY
                    }
                } else {
                    val verifiedBusiness = if (context.operation in setOf(
                            RpcAuthorizationOperation.Success,
                            RpcAuthorizationOperation.Status,
                            RpcAuthorizationOperation.Duplicate,
                        ) && profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        registration.supportsFenceBackedOriginalReads()
                    ) {
                        entry.verifiedBusinessSuccesses.get(context.scope.resource)?.takeIf { cut ->
                            val currentGen = registration.currentHistoryGeneration()
                            if (cut.historyGeneration < 0L || currentGen != cut.historyGeneration) {
                                entry.verifiedBusinessSuccesses.remove(context.scope.resource)
                                false
                            } else true
                        }
                    } else null
                    val observedNow = if (verifiedBusiness != null) registration.observeMonotonicMoment() else null
                    val fastBusinessSuccess = verifiedBusiness != null &&
                        verifiedBusiness.procedure == context.procedureName &&
                        verifiedBusiness.resource == context.scope.resource &&
                        verifiedBusiness.historyGeneration >= 0L &&
                        registration.currentHistoryGeneration() == verifiedBusiness.historyGeneration &&
                        entry.binding.isWithinAuthoritativeExpiry(observedNow) &&
                        isSameFreshChangesClockWindow(verifiedBusiness.observedAt, observedNow) &&
                        registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session) &&
                        businessOperations.current(entry.scope.session, operation)
                    if (fastBusinessSuccess) {
                        true
                    } else {
                        stage = LocalMasterRpcReadStage.QUERY_AUTHORIZATION
                        registration.authorizeBusiness(
                            credentials, access, requireRecovery = recovery,
                            peer = entry.peer, resourceSession = entry.scope.session,
                        )
                    }
                }
                currentCoroutineContext().ensureActive()
                stage = LocalMasterRpcReadStage.AUTHORIZATION_FINAL
                // Preserve the original short-circuit order; failed-cut observations contain
                // static source locations only, never original/result/credential DATA.
                if (!allowed) {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_CURRENT, IllegalStateException())
                    return@withCallback false
                }
                if (!businessOperations.current(entry.scope.session, operation)) {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_FAMILY, IllegalStateException())
                    return@withCallback false
                }
                if (isRetired()) {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.FINAL_STATE, IllegalStateException())
                    return@withCallback false
                }
                if (!entry.peer.isCurrent()) {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PEER, IllegalStateException())
                    return@withCallback false
                }
                if (!entry.scope.session.isActive) {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_SCOPE, IllegalStateException())
                    return@withCallback false
                }
                accepted = true
                true
            } finally {
                credentials.bearer.destroy()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            PosDiag.warn(
                component = "rpc.master.ingress",
                event = "authorize_business_failed",
                fields = mapOf(
                    "procedure" to context.procedureName,
                    "operation" to context.operation.name,
                    "stage" to stage.name,
                ),
                error = failure,
            )
            false
        } finally {
            trace.finish()
            val authzMs = authzMark.elapsedNow().inWholeMilliseconds
            if (authzMs >= 200L) {
                PosDiag.warn(
                    component = "rpc.master.ingress",
                    event = "slow_stage",
                    latencyMs = authzMs,
                    fields = mapOf(
                        "stage" to "authorize_business",
                        "procedure" to context.procedureName,
                        "operation" to context.operation.name,
                        "accepted" to accepted.toString(),
                    ),
                )
            }
            if (!accepted) reportLocalMasterRpcReadFailure(stage, null)
        }
    }

    private suspend fun readBusiness(
        context: RpcCallContext,
        request: LocalMasterRpcReadRequestV1,
        profile: LocalMasterRpcWorkflowProfile,
    ): RpcReply<LocalMasterRpcReadResponseV1, LocalMasterClientRpcErrorV1> =
        changesReply(
            context, request, profile, listOf(request.request), readProcedureName(profile),
            LocalMasterChangesRpcProtocolV1.selectorBinding(request.request),
            { credentials, peer, session -> registration.snapshotBusiness(credentials, profile, request.request, null, peer, session) },
            { (it as? LocalMasterChangesReplyV1.Unavailable)?.reason },
            { (it as? LocalMasterChangesReplyV1.Snapshot)?.let { snapshot -> listOf(snapshot.cursor) }.orEmpty() },
            { actor, result ->
                LocalMasterClientRpcProtocolV1.captureRead(
                    actor,
                    checkNotNull(result as? LocalMasterChangesReplyV1.Snapshot).data,
                )
            },
            { LocalMasterClientRpcErrorV1.UNAVAILABLE },
            consumePrefetched = { snapshots -> snapshots.singleOrNull() },
        )

    private suspend fun executeBusiness(
        context: RpcCallContext,
        request: LocalMasterRpcExecuteRequestV1,
        profile: LocalMasterRpcWorkflowProfile,
    ): RpcReply<LocalMasterRpcExecuteResponseV1, LocalMasterClientRpcErrorV1> =
        businessReply(
            context, request, LocalMasterRpcBusinessAccess.Execute(request.request, profile),
            { credentials, peer, resourceSession ->
                registration.executeBusiness(credentials, request.request, profile, peer, resourceSession)
            },
            LocalMasterClientRpcProtocolV1::captureExecute,
        )

    private suspend fun lookupBusiness(
        context: RpcCallContext,
        request: LocalMasterRpcLookupRequestV1,
        profile: LocalMasterRpcWorkflowProfile,
    ): RpcReply<LocalMasterRpcLookupResponseV1, LocalMasterClientRpcErrorV1> =
        businessReply(
            context, request, LocalMasterRpcBusinessAccess.Lookup(request.identity, profile),
            { credentials, peer, resourceSession ->
                registration.lookupBusiness(credentials, request.identity, profile, peer, resourceSession)
            },
            LocalMasterClientRpcProtocolV1::captureLookup,
        )

    private suspend fun changesBusiness(
        context: RpcCallContext,
        request: LocalMasterRpcChangesRequestV1,
        profile: LocalMasterRpcWorkflowProfile,
        pull: Boolean,
    ): RpcReply<LocalMasterRpcChangesResponseV1, LocalMasterChangesFailureV1> {
        val procedures = LocalRpcProfileDescriptor.forProfile(profile).changesProcedures
        return changesReply(
            context, request, profile, listOf(request.selection),
            if (pull) procedures.PULL.name else procedures.SNAPSHOT.name, request.bindingDigest,
            { credentials, peer, resourceSession ->
                if (!pull) {
                    registration.snapshotBusiness(credentials, profile, request.selection, request.cursor, peer, resourceSession)
                } else {
                    request.cursor?.let { cursor ->
                        registration.pullBusiness(credentials, profile, request.selection, cursor, peer, resourceSession)
                    } ?: LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
                }
            },
            { (it as? LocalMasterChangesReplyV1.Unavailable)?.reason },
            {
                when (it) {
                    is LocalMasterChangesReplyV1.Snapshot -> listOf(it.cursor)
                    is LocalMasterChangesReplyV1.Unchanged -> listOf(it.cursor)
                    is LocalMasterChangesReplyV1.Unavailable -> emptyList()
                }
            },
            LocalMasterChangesRpcProtocolV1::capture,
            { it },
            consumePrefetched = { snapshots ->
                val snapshot = snapshots.singleOrNull()
                if (snapshot == null) {
                    null
                } else if (!pull) {
                    val expected = request.cursor
                    if (expected == null || (samePrefetchedChangeBinding(expected, snapshot.cursor) &&
                            samePrefetchedChangeCut(expected, snapshot.cursor))
                    ) snapshot else null
                } else {
                    val cursor = request.cursor
                    if (cursor != null &&
                        samePrefetchedChangeBinding(cursor, snapshot.cursor) &&
                        cursor.selectorDigest == snapshot.cursor.selectorDigest &&
                        samePrefetchedChangeCut(cursor, snapshot.cursor)
                    ) {
                        if (cursor.projectionDigest == snapshot.cursor.projectionDigest) {
                            LocalMasterChangesReplyV1.Unchanged(cursor, snapshot.data.observedAt)
                        } else {
                            snapshot
                        }
                    } else null
                }
            },
        )
    }

    private fun samePrefetchedChangeBinding(
        left: com.ukkera.pos.database.LocalMasterChangeCursorV1,
        right: com.ukkera.pos.database.LocalMasterChangeCursorV1,
    ): Boolean = left.scope == right.scope && left.authority == right.authority &&
        left.actorId == right.actorId && left.deviceId == right.deviceId &&
        left.sessionId == right.sessionId && left.sessionGeneration == right.sessionGeneration &&
        left.admissionRevision == right.admissionRevision && left.policyRevision == right.policyRevision &&
        left.profile == right.profile

    private fun samePrefetchedChangeCut(
        left: com.ukkera.pos.database.LocalMasterChangeCursorV1,
        right: com.ukkera.pos.database.LocalMasterChangeCursorV1,
    ): Boolean = left.branchRevision == right.branchRevision &&
        left.sequence == right.sequence && left.journalHash == right.journalHash

    private suspend fun snapshotBatchBusiness(
        context: RpcCallContext,
        request: LocalMasterRpcChangesBatchRequestV1,
    ): RpcReply<LocalMasterRpcChangesBatchResponseV1, LocalMasterChangesFailureV1> =
        changesReply(
            context, request, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, request.selections,
            LocalMasterChangesBatchRpcProtocolV1.SNAPSHOT.name, request.bindingDigest,
            { credentials, peer, session ->
                registration.snapshotBatchBusiness(
                    credentials, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, request.selections, peer, session,
                )
            },
            { (it as? LocalMasterChangesBatchReplyV1.Unavailable)?.reason },
            { (it as? LocalMasterChangesBatchReplyV1.Snapshot)?.snapshots?.map { snapshot -> snapshot.cursor }.orEmpty() },
            LocalMasterChangesBatchRpcProtocolV1::capture,
            { it },
            consumePrefetched = { snapshots ->
                if (snapshots.size == request.selections.size) LocalMasterChangesBatchReplyV1.Snapshot(snapshots) else null
            },
        )

    private suspend fun pullBatchBusiness(
        context: RpcCallContext,
        request: LocalMasterRpcChangesPullBatchRequestV1,
    ): RpcReply<LocalMasterRpcChangesPullBatchResponseV1, LocalMasterChangesFailureV1> =
        changesReply(
            context, request, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, request.selections,
            LocalMasterChangesBatchRpcProtocolV1.PULL.name, request.bindingDigest,
            { credentials, peer, session ->
                registration.pullBatchBusiness(
                    credentials, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, request.items, peer, session,
                )
            },
            { (it as? LocalMasterChangesPullBatchReplyV1.Unavailable)?.reason },
            {
                (it as? LocalMasterChangesPullBatchReplyV1.Results)?.replies?.mapNotNull { reply ->
                    when (reply) {
                        is LocalMasterChangesReplyV1.Snapshot -> reply.cursor
                        is LocalMasterChangesReplyV1.Unchanged -> reply.cursor
                        is LocalMasterChangesReplyV1.Unavailable -> null
                    }
                }.orEmpty()
            },
            LocalMasterChangesBatchRpcProtocolV1::capturePull,
            { it },
            consumePrefetched = { snapshots ->
                if (snapshots.size != request.items.size) {
                    null
                } else {
                    val resolved = ArrayList<LocalMasterChangesReplyV1>(request.items.size)
                    var compatible = true
                    for (index in request.items.indices) {
                        val cursor = request.items[index].cursor
                        val snap = snapshots[index]
                        if (samePrefetchedChangeBinding(cursor, snap.cursor) &&
                            cursor.selectorDigest == snap.cursor.selectorDigest &&
                            samePrefetchedChangeCut(cursor, snap.cursor)
                        ) {
                            resolved += if (cursor.projectionDigest == snap.cursor.projectionDigest) {
                                LocalMasterChangesReplyV1.Unchanged(cursor, snap.data.observedAt)
                            } else {
                                snap
                            }
                        } else {
                            compatible = false
                            break
                        }
                    }
                    if (compatible) LocalMasterChangesPullBatchReplyV1.Results(resolved) else null
                }
            },
        )

    /** A plain READ contains no retained cursor. Cursor-returning procedures remain exact-cut
     * bound; both modes reproduce the full protected projection and current identity. */
    private fun projectionBinding(
        authorization: LocalMasterChangesRpcAuthorizationV1,
        procedure: String,
        profile: LocalMasterRpcWorkflowProfile,
    ): PayloadDigest? =
        if (procedure == readProcedureName(profile)) authorization.readProjectionBinding else authorization.binding

    private suspend fun <T, R, E> changesReply(
        context: RpcCallContext,
        request: LocalMasterRpcOwnedRequestV1,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
        procedure: String,
        arguments: PayloadDigest,
        call: suspend (LocalGatewayCredentials, LocalMasterRpcRegisteredPeer, RpcApplicationSession) -> T,
        failure: (T) -> LocalMasterChangesFailureV1?,
        cursors: (T) -> List<com.ukkera.pos.database.LocalMasterChangeCursorV1>,
        capture: (DomainId, T) -> R,
        error: (LocalMasterChangesFailureV1) -> E,
        consumePrefetched: ((List<com.ukkera.pos.database.LocalMasterChangesReplyV1.Snapshot>) -> T?)? = null,
    ): RpcReply<R, E> {
        fun unavailable(reason: LocalMasterChangesFailureV1 = LocalMasterChangesFailureV1.STORAGE_UNCERTAIN):
            RpcReply<R, E> = RpcReply.ApplicationError(error(reason))
        if (!request.claimForCallback()) return unavailable()
        return withCallback({ unavailable() }, cleanup = {
            request.destroy(); request.awaitCleanup(); businessRequestCustody.reap()
        }) {
            val startMark = kotlin.time.TimeSource.Monotonic.markNow()
            val trace = LocalMasterRpcReadTrace(LocalMasterRpcReadTracePhase.HANDLER, LocalMasterRpcReadStage.AUTHORIZATION_ENTRY)
            var stage by trace
            var failedError: Throwable? = null
            var outcomeTag = "ok"
            try {
                val entry = sessionRegistry.findFirst(requireActive = true) {
                    it.scope.session === context.authorizationScope?.session
                } ?: return@withCallback unavailable()
                if (entry.changesProfile != profile || entry.businessBearerDigest != request.useBearer(::sha256) ||
                    !entry.peer.isCurrent()
                ) return@withCallback unavailable()
                val scoped = LocalRpcChangesScope.parse(context.authorizationScope?.resource ?: "", procedure)
                    ?: return@withCallback unavailable()
                if (scoped.arguments != arguments) return@withCallback unavailable()
                val original = entry.binding.originalIdentityFor(entry.scope) ?: return@withCallback unavailable()
                stage = LocalMasterRpcReadStage.AUTHORIZATION_CREDENTIALS
                val credentials = (if (usesRetainedProtectedCheck(profile)) {
                    entry.binding.retainedCredentialsForProtectedOriginalCheck(context)
                } else {
                    entry.binding.currentOriginalCredentials(context)
                }) ?: return@withCallback unavailable()
                try {
                    if (scoped.noDataOnly) {
                        // This branch has no callback capable of capturing DATA or a cursor.
                        val identity = registration.authorizeChangesBusiness(
                            credentials, profile, emptyList(), entry.peer, entry.scope.session, capacityOnly = true,
                        )
                        return@withCallback unavailable(
                            if (identity.result == LocalMasterChangesRpcAccessResultV1.CAPACITY_ONLY ||
                                (scoped.refusal == LocalMasterChangesFailureV1.SERVICE_BUSY &&
                                    identity.result == LocalMasterChangesRpcAccessResultV1.UNAVAILABLE)
                            ) {
                                checkNotNull(scoped.refusal)
                            } else {
                                LocalMasterChangesFailureV1.AUTHORIZATION_DENIED
                            },
                        )
                    }
                    val family = changesFamilies.capture(entry.scope.session, checkNotNull(scoped.family))
                        ?: return@withCallback unavailable(LocalMasterChangesFailureV1.CURSOR_EXPIRED)
                    if (family.selections.size != selections.size ||
                        family.selections.indices.any { !sameSelection(family.selections[it], selections[it]) }
                    ) return@withCallback unavailable()
                    // The actual call performs the protected query/transaction authorization
                    // and returns its coherent cursor. Compare that result to the immutable
                    // scope below, then freshly authorize disclosure; a separate preview
                    // projection before this same read adds no authority or usable result.
                    stage = LocalMasterRpcReadStage.QUERY_EXECUTION
                    val historyGenBeforeCall = if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
                        registration.currentHistoryGeneration()
                    } else -1L
                    val observedBeforeCall = if (historyGenBeforeCall >= 0L) {
                        registration.observeMonotonicMoment()
                    } else null
                    val prefetchedResult: T? = if (consumePrefetched != null &&
                        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        historyGenBeforeCall >= 0L
                    ) {
                        val scopeResource = context.authorizationScope?.resource
                        val candidate = scopeResource?.let { entry.prefetchedChangesBatches.remove(it) }
                        if (candidate != null &&
                            candidate.procedure == procedure &&
                            candidate.resource == scopeResource &&
                            candidate.projection == scoped.projection &&
                            candidate.historyGeneration == historyGenBeforeCall &&
                            isSameFreshChangesClockWindow(candidate.observedAt, observedBeforeCall) &&
                            entry.binding.isWithinAuthoritativeExpiry(observedBeforeCall) &&
                            registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session)
                        ) {
                            consumePrefetched(candidate.snapshots)
                        } else null
                    } else null
                    val result = prefetchedResult ?: call(credentials, entry.peer, entry.scope.session)
                    failure(result)?.let { return@withCallback unavailable(it) }
                    val observedCursors = cursors(result)
                    val observedBinding = if (procedure == readProcedureName(profile)) {
                        observedCursors.singleOrNull()?.let(LocalMasterChangesBindingV1::readProjectionDigest)
                    } else {
                        LocalMasterChangesBindingV1.digest(observedCursors)
                    }
                    if (observedBinding != scoped.projection) {
                        reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_BINDING, IllegalStateException())
                        return@withCallback unavailable(LocalMasterChangesFailureV1.CURSOR_EXPIRED)
                    }
                    stage = LocalMasterRpcReadStage.AUTHORIZATION_CURRENT
                    // The actual read above already checked its complete current typed query
                    // and exact coherent cursor. A private return carries no data to the peer;
                    // SDK authorize(Success/Status/Duplicate) verifies the same history generation
                    // + live fence (or reproduces the full projection binding if any write
                    // intervened) immediately before wire disclosure (#896, #901).
                    val current = if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
                        val scopeResource = context.authorizationScope?.resource
                        val verifiedProjection = scoped.projection
                        if (scopeResource != null && verifiedProjection != null &&
                            historyGenBeforeCall >= 0L &&
                            registration.currentHistoryGeneration() == historyGenBeforeCall
                        ) {
                            entry.verifiedChangesCuts.put(
                                scopeResource,
                                VerifiedChangesCut(
                                    procedure = procedure,
                                    resource = scopeResource,
                                    projection = verifiedProjection,
                                    historyGeneration = historyGenBeforeCall,
                                    observedAt = registration.observeMonotonicMoment() ?: observedBeforeCall,
                                ),
                            )
                        } else if (scopeResource != null) {
                            entry.verifiedChangesCuts.remove(scopeResource)
                        }
                        true
                    } else {
                        registration.authorizeChangesBusiness(
                            credentials, profile, family.selections, entry.peer, entry.scope.session,
                        ).let {
                            it.result == LocalMasterChangesRpcAccessResultV1.ALLOWED &&
                                projectionBinding(it, procedure, profile) == scoped.projection
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (!current || !changesFamilies.current(entry.scope.session, family) ||
                        isRetired() || !entry.peer.isCurrent() || !entry.scope.session.isActive
                    ) {
                        context.authorizationScope?.resource?.let { entry.verifiedChangesCuts.remove(it) }
                        return@withCallback unavailable(LocalMasterChangesFailureV1.CURSOR_EXPIRED)
                    }
                    stage = LocalMasterRpcReadStage.FINAL_STATE
                    RpcReply.Success(capture(original.actorId, result))
                } finally {
                    credentials.bearer.destroy()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failedError = failure
                outcomeTag = "error"
                reportLocalMasterRpcReadFailure(stage, failure)
                currentCoroutineContext().ensureActive()
                unavailable()
            } finally {
                trace.finish()
                val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
                if (failedError != null) {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "rpc.master.changes",
                        event = "call_failed",
                        latencyMs = elapsedMs,
                        fields = mapOf("procedure" to procedure, "profile" to profile.name, "stage" to stage.name),
                        error = failedError,
                    )
                } else if (elapsedMs >= 200L) {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "rpc.master.changes",
                        event = "slow_call",
                        latencyMs = elapsedMs,
                        fields = mapOf("procedure" to procedure, "profile" to profile.name, "stage" to stage.name, "outcome" to outcomeTag),
                    )
                }
            }
        }
    }

    private suspend fun <T, R> businessReply(
        context: RpcCallContext,
        request: LocalMasterRpcOwnedRequestV1,
        received: LocalMasterRpcBusinessAccess,
        call: suspend (LocalGatewayCredentials, LocalMasterRpcRegisteredPeer, RpcApplicationSession) -> T,
        capture: (DomainId, T) -> R,
    ): RpcReply<R, LocalMasterClientRpcErrorV1> {
        if (!request.claimForCallback()) return businessUnavailable()
        return withCallback({ businessUnavailable() }, cleanup = {
            request.destroy()
            request.awaitCleanup()
            businessRequestCustody.reap()
        }) {
            val startMark = kotlin.time.TimeSource.Monotonic.markNow()
            val procName = procedureName(received)
            var failedError: Throwable? = null
            try {
                val entry = sessionRegistry.findFirst(requireActive = true) {
                    it.scope.session === context.authorizationScope?.session
                } ?: return@withCallback businessUnavailable()
                val profile = entry.operationProfile ?: return@withCallback businessUnavailable()
                val operation = businessOperations.capture(
                    entry.scope.session,
                    context.authorizationScope?.resource ?: return@withCallback businessUnavailable(),
                ) ?: return@withCallback businessUnavailable()
                val original = operation.access
                // The fixed typed handler registration selects the procedure. RpcCallContext
                // carries the SDK-authorized scope, not procedure name/version metadata.
                if (received.profile != profile || operation.procedure != procName ||
                    operation.requestBinding != null || !sameBusinessAccess(original, received) ||
                    entry.businessBearerDigest != request.useBearer(::sha256) || !entry.peer.isCurrent()
                ) {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_SCOPE, IllegalStateException())
                    return@withCallback businessUnavailable()
                }
                val principal = entry.binding.originalIdentityFor(entry.scope) ?: run {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.ORIGINAL_BINDING, IllegalStateException())
                    return@withCallback businessUnavailable()
                }
                val credentials = entry.binding.currentOriginalCredentials(context) ?: run {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_CREDENTIALS, IllegalStateException())
                    return@withCallback businessUnavailable()
                }
                try {
                    val scopeResource = context.authorizationScope?.resource
                    val fenceBackedLan = profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
                        registration.supportsFenceBackedOriginalReads()
                    val historyGenBefore = if (fenceBackedLan) registration.currentHistoryGeneration() else -1L
                    val observedBefore = if (historyGenBefore >= 0L) registration.observeMonotonicMoment() else null
                    // For fence-backed LAN_BUSINESS Execute, validate the exact profile/shape/
                    // non-physical gate in-memory and let the atomic Room execute transaction run
                    // full principal/prepare/policy authorization once instead of preparing the
                    // entire stock/order graph twice. authorizeBusiness(Success) still runs full
                    // requireRecovery=true disclosure authorization after commit before wire send.
                    val directLanExecute = fenceBackedLan &&
                        original is LocalMasterRpcBusinessAccess.Execute &&
                        historyGenBefore >= 0L &&
                        entry.binding.isWithinAuthoritativeExpiry(observedBefore) &&
                        registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session)
                    val directLanLookup = fenceBackedLan &&
                        original is LocalMasterRpcBusinessAccess.Lookup &&
                        historyGenBefore >= 0L &&
                        entry.binding.isWithinAuthoritativeExpiry(observedBefore) &&
                        registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session)
                    if (directLanExecute) {
                        if (!registration.acceptsLanBusinessExecuteShape(original.request)) {
                            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_AUTHORIZATION, IllegalStateException())
                            return@withCallback businessUnavailable()
                        }
                    } else if (!directLanLookup && !registration.authorizeBusiness(
                            credentials, original, requireRecovery = false,
                            peer = entry.peer, resourceSession = entry.scope.session,
                        )
                    ) {
                        reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_AUTHORIZATION, IllegalStateException())
                        return@withCallback businessUnavailable()
                    }
                    var executeDisclosureVerified = false
                    var executeVerifiedHistoryGen = -1L
                    var lookupDisclosureVerified = false
                    var lookupVerifiedHistoryGen = -1L
                    @Suppress("UNCHECKED_CAST")
                    val result: T = if (directLanExecute && original is LocalMasterRpcBusinessAccess.Execute) {
                        val verifiedExec = registration.executeLanBusinessVerified(
                            credentials, original.request, entry.peer, entry.scope.session,
                        )
                        executeDisclosureVerified = verifiedExec.recoveryDisclosureVerified
                        executeVerifiedHistoryGen = verifiedExec.verifiedHistoryGeneration
                        verifiedExec.reply as T
                    } else if (directLanLookup && original is LocalMasterRpcBusinessAccess.Lookup) {
                        val verifiedLookup = registration.lookupLanBusinessVerified(
                            credentials, original.identity, entry.peer, entry.scope.session,
                        )
                        lookupDisclosureVerified = verifiedLookup.recoveryDisclosureVerified
                        lookupVerifiedHistoryGen = verifiedLookup.verifiedHistoryGeneration
                        verifiedLookup.reply as T
                    } else {
                        call(credentials, entry.peer, entry.scope.session)
                    }
                    currentCoroutineContext().ensureActive()
                    if (directLanExecute && result is com.ukkera.pos.database.MutationReply.Deferred &&
                        result.reason in setOf(
                            com.ukkera.pos.database.DeferredReason.AUTHORIZATION_DENIED,
                            com.ukkera.pos.database.DeferredReason.WRONG_SCOPE,
                            com.ukkera.pos.database.DeferredReason.UNKNOWN_COMMAND,
                            com.ukkera.pos.database.DeferredReason.MALFORMED_REQUEST,
                        )
                    ) {
                        reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_AUTHORIZATION, IllegalStateException())
                        return@withCallback businessUnavailable()
                    }
                    if (directLanLookup && result is com.ukkera.pos.database.LookupReply.Deferred &&
                        result.reason in setOf(
                            com.ukkera.pos.database.DeferredReason.AUTHORIZATION_DENIED,
                            com.ukkera.pos.database.DeferredReason.WRONG_SCOPE,
                            com.ukkera.pos.database.DeferredReason.UNKNOWN_COMMAND,
                            com.ukkera.pos.database.DeferredReason.MALFORMED_REQUEST,
                        )
                    ) {
                        reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_AUTHORIZATION, IllegalStateException())
                        return@withCallback businessUnavailable()
                    }
                    // The protected operation has settled. Revocation does not roll it back;
                    // a denied/stale output remains undisclosed and recoverable by its original.
                    // For retained-protected profiles (LAN_BUSINESS/WAREHOUSES), this private
                    // handler return is not wire disclosure: P2pKit immediately runs full
                    // authorize(Success) before transmission, and LocalMasterRpcSessionFence
                    // synchronously flips entry.scope.session.isActive on any relevant write (#896).
                    val current = if (usesRetainedProtectedCheck(profile)) {
                        // For LAN_BUSINESS Lookup, single-transaction lookupLanBusinessVerified (or
                        // pre-auth + lookup fallback) already verified recoveryPolicy + direct-lookup
                        // disclosure requirements; capture observedAt AFTER completion and cache by
                        // exact historyGeneration for authorizeBusiness(Success/Status/Duplicate).
                        // For LAN_BUSINESS Execute, if recovery disclosure was verified inside the same
                        // writer transaction and historyGeneration matches the exact post-commit cut
                        // while the session fence remains active, cache for authorizeBusiness callbacks;
                        // any intervening write or revocation invalidates and falls back immediately.
                        if (fenceBackedLan && original is LocalMasterRpcBusinessAccess.Lookup && scopeResource != null) {
                            val verifiedGen = if (directLanLookup) {
                                if (lookupDisclosureVerified && lookupVerifiedHistoryGen >= 0L) lookupVerifiedHistoryGen else -1L
                            } else historyGenBefore
                            if (verifiedGen >= 0L &&
                                registration.currentHistoryGeneration() == verifiedGen &&
                                registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session)
                            ) {
                                entry.verifiedBusinessSuccesses.put(
                                    scopeResource,
                                    VerifiedBusinessSuccess(
                                        procedure = procName,
                                        resource = scopeResource,
                                        historyGeneration = verifiedGen,
                                        observedAt = registration.observeMonotonicMoment(),
                                    ),
                                )
                            } else {
                                entry.verifiedBusinessSuccesses.remove(scopeResource)
                            }
                        } else if (fenceBackedLan && original is LocalMasterRpcBusinessAccess.Execute &&
                            result is com.ukkera.pos.database.MutationReply.Recorded &&
                            executeDisclosureVerified && executeVerifiedHistoryGen >= 0L &&
                            scopeResource != null &&
                            registration.currentHistoryGeneration() == executeVerifiedHistoryGen &&
                            registration.isRetainedResourceSessionCurrent(entry.peer, entry.scope.session)
                        ) {
                            entry.verifiedBusinessSuccesses.put(
                                scopeResource,
                                VerifiedBusinessSuccess(
                                    procedure = procName,
                                    resource = scopeResource,
                                    historyGeneration = executeVerifiedHistoryGen,
                                    observedAt = registration.observeMonotonicMoment(),
                                ),
                            )
                        } else if (scopeResource != null) {
                            entry.verifiedBusinessSuccesses.remove(scopeResource)
                        }
                        true
                    } else {
                        registration.authorizeBusiness(
                            credentials, original, requireRecovery = true,
                            peer = entry.peer, resourceSession = entry.scope.session,
                        )
                    }
                    // This private handler return is not disclosure. The official scoped SDK
                    // freshly checks the complete typed result before both retention/send and
                    // replay. Keep this original fenced without repeating that graph here.
                    if (!current ||
                        !businessOperations.current(entry.scope.session, operation) ||
                        isRetired() || !entry.peer.isCurrent() || !entry.scope.session.isActive
                    ) {
                        scopeResource?.let { entry.verifiedBusinessSuccesses.remove(it) }
                        reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.AUTHORIZATION_FINAL, IllegalStateException())
                        return@withCallback businessUnavailable()
                    }
                    RpcReply.Success(capture(principal.actorId, result))
                } finally {
                    credentials.bearer.destroy()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failedError = failure
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.QUERY_EXECUTION, failure)
                currentCoroutineContext().ensureActive()
                businessUnavailable()
            } finally {
                val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
                if (failedError != null) {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "rpc.master.business",
                        event = "call_failed",
                        latencyMs = elapsedMs,
                        fields = mapOf("procedure" to procName, "profile" to received.profile.name),
                        error = failedError,
                    )
                } else if (elapsedMs >= 200L) {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "rpc.master.business",
                        event = "slow_call",
                        latencyMs = elapsedMs,
                        fields = mapOf("procedure" to procName, "profile" to received.profile.name),
                    )
                }
            }
        }
    }

    internal fun procedureName(access: LocalMasterRpcBusinessAccess): String =
        LocalRpcProfileDescriptor.forProfile(access.profile).procedureName(access)

    private fun <R> businessUnavailable(): RpcReply<R, LocalMasterClientRpcErrorV1> =
        RpcReply.ApplicationError(LocalMasterClientRpcErrorV1.UNAVAILABLE)

    private suspend fun authorize(context: RpcAuthorizationContext): Boolean =
        withCallback({ false }) { authorizeOwned(context) }

    private suspend fun authorizeOwned(context: RpcAuthorizationContext): Boolean = try {
        if (isRetired() || context.procedureName != currentIdentityProcedure.name ||
            context.procedureVersion != currentIdentityProcedure.version || context.scope.resource != RESOURCE
        ) return false
        val entry = sessionRegistry.findFirst { it.scope.session === context.scope.session } ?: return false
        if (!entry.peer.isCurrent()) return false
        val principal = entry.binding.currentOriginalPrincipal(context)
        currentCoroutineContext().ensureActive()
        principal != null && !isRetired() && entry.peer.isCurrent()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        PosDiag.warn(
            component = "rpc.master.ingress",
            event = "authorize_identity_failed",
            fields = mapOf("operation" to context.operation.name),
            error = failure,
        )
        false
    }

    private suspend fun currentIdentity(
        context: RpcCallContext,
        request: LocalRpcCurrentIdentityRequest,
    ): RpcReply<LocalRpcCurrentIdentityResponse, LocalRpcSessionError> {
        if (!request.claimForCallback()) return RpcReply.ApplicationError(LocalRpcSessionError.UNAVAILABLE)
        return withCallback({ RpcReply.ApplicationError(LocalRpcSessionError.UNAVAILABLE) }, cleanup = {
            request.destroy()
            request.awaitCleanup()
            currentIdentityRequestCustody.reap()
        }) { currentIdentityOwned(context) }
    }

    private suspend fun currentIdentityOwned(
        context: RpcCallContext,
    ): RpcReply<LocalRpcCurrentIdentityResponse, LocalRpcSessionError> = try {
        val entry = sessionRegistry.findFirst(requireActive = true) {
            it.scope.session === context.authorizationScope?.session
        } ?: return RpcReply.ApplicationError(LocalRpcSessionError.UNAVAILABLE)
        val principal = entry.binding.currentOriginalPrincipal(context)
        currentCoroutineContext().ensureActive()
        if (principal == null || isRetired() || !entry.peer.isCurrent()) {
            RpcReply.ApplicationError(LocalRpcSessionError.UNAVAILABLE)
        } else {
            RpcReply.Success(
                LocalRpcCurrentIdentityResponse(
                    principal.scope.organizationId.value, principal.scope.companyId.value, principal.scope.branchId.value,
                    principal.actorId.value, principal.deviceId.value, principal.sessionId.value,
                    principal.sessionGeneration.value, principal.admissionRevision.value,
                ),
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        PosDiag.warn(
            component = "rpc.master.ingress",
            event = "current_identity_failed",
            error = failure,
        )
        RpcReply.ApplicationError(LocalRpcSessionError.UNAVAILABLE)
    }

    companion object {
        private const val RESOURCE = "pos.session.current"
        private const val CHANGES_SESSION_RESOURCE = "pos.changes.read-only"
        private const val OPERATIONS_SESSION_RESOURCE = "pos.business.operations"
        private const val MAXIMUM_LOGINS = 512
        private const val MAXIMUM_CALLBACKS = 256
        // Keep the existing SDK session cap. Refresh only pooled metadata before the
        // remaining window is too short for a 30s call plus authorization/writer tails.
        private val RESOURCE_ADMISSION_BUDGET = 60.seconds
        private const val MAXIMUM_BUSINESS_SESSION_LIFETIME_MILLIS = 120_000L
    }
}
