package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcRegisteredPeer
import com.ukkera.pos.database.LocalMasterRpcAuthenticationTrace
import com.ukkera.pos.database.LocalMasterRpcAuthenticationTracePhase
import com.ukkera.pos.database.LocalMasterRpcAuthenticationStage
import com.ukkera.pos.database.reportLocalMasterRpcAuthenticationStage
import com.ukkera.pos.database.LocalMasterRpcReadStage
import com.ukkera.pos.database.reportLocalMasterRpcReadFailure
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.LocalAuthenticationDenial
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthenticationContext
import dev.p2pkit.rpc.RpcAuthorizationContext
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcCallContext
import dev.p2pkit.rpc.RpcHostConfiguration
import dev.p2pkit.rpc.RpcPhysicalSession
import dev.p2pkit.rpc.RpcPhysicalSessionClosure
import dev.p2pkit.rpc.RpcProcedure
import dev.p2pkit.rpc.RpcReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Eligibility only: the caller must still prove exact revocation and guard decoded retention. */
internal fun isAuthenticationCurrentReadReclaimable(
    expired: Boolean,
    scopeInactive: Boolean,
    privateRetentionCleared: Boolean,
    started: Boolean,
    handlerFinished: Boolean,
    nativeClean: Boolean,
    authorityChecks: Int,
    authorityUncertain: Boolean,
): Boolean {
    if (authorityChecks < 0) return false
    return expired && scopeInactive && privateRetentionCleared && authorityChecks == 0 && !authorityUncertain &&
        (!started || (handlerFinished && nativeClean))
}

internal interface AuthenticationIngressPeer {
    val connectionId: DomainId
    val scope: com.ukkera.pos.security.BranchScope
    val deviceId: DomainId
    fun isCurrent(): Boolean
}

internal interface AuthenticationIngressRegistration {
    fun retireAll()
    suspend fun awaitSessionRevocation()
    suspend fun revokeApplicationSession(session: RpcApplicationSession)
    suspend fun captureSessionEpoch(): Any?
    suspend fun registerAuthenticationExchange(
        session: RpcApplicationSession,
        physical: RpcPhysicalSession,
    ): AuthenticationIngressPeer?
    fun currentHistoryGeneration(): Long
    fun observeMonotonicMoment(): LocalAuthenticationObservation?
    suspend fun isAuthenticationExchangeResultCurrent(peer: AuthenticationIngressPeer, session: RpcApplicationSession): Boolean
    suspend fun prepareAuthenticationExchangeResult(
        session: RpcApplicationSession,
        peer: AuthenticationIngressPeer,
        view: LocalSessionView,
    ): Boolean
    suspend fun completeAuthenticationExchangeResult(
        session: RpcApplicationSession,
        peer: AuthenticationIngressPeer,
        principal: LocalEmployeePrincipal,
    ): Boolean
    suspend fun authenticateLocal(credentials: LocalGatewayCredentials): LocalEmployeePrincipal?
    suspend fun signIn(
        connectionId: DomainId,
        login: LocalLoginIdentifier,
        password: CharArray,
        explicitDeviceMove: Boolean,
    ): LocalAuthenticationResult
    suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult
    suspend fun current(credentials: LocalGatewayCredentials, settled: Boolean): LocalSessionViewResult
    suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult
}

private class LocalMasterAuthenticationPeerAdapter(
    val underlying: LocalMasterRpcRegisteredPeer,
) : AuthenticationIngressPeer {
    override val connectionId: DomainId get() = underlying.nativePeer.connectionId
    override val scope: com.ukkera.pos.security.BranchScope get() = underlying.nativePeer.scope
    override val deviceId: DomainId get() = underlying.nativePeer.deviceId
    override fun isCurrent(): Boolean = underlying.isCurrent()
    override fun equals(other: Any?): Boolean =
        other is LocalMasterAuthenticationPeerAdapter && other.underlying === underlying
    override fun hashCode(): Int = underlying.hashCode()
}

private class LocalMasterAuthenticationRegistrationAdapter(
    private val registration: LocalMasterRpcPeerRegistration,
) : AuthenticationIngressRegistration {
    override fun retireAll() = registration.retireAll()
    override suspend fun awaitSessionRevocation() = registration.awaitSessionRevocation()
    override suspend fun revokeApplicationSession(session: RpcApplicationSession) =
        registration.revokeApplicationSession(session)
    override suspend fun captureSessionEpoch(): Any? = registration.captureSessionEpoch()
    override suspend fun registerAuthenticationExchange(
        session: RpcApplicationSession,
        physical: RpcPhysicalSession,
    ): AuthenticationIngressPeer? =
        registration.registerAuthenticationExchange(session, physical)?.let(::LocalMasterAuthenticationPeerAdapter)
    override fun currentHistoryGeneration(): Long = registration.currentHistoryGeneration()
    override fun observeMonotonicMoment(): LocalAuthenticationObservation? = registration.observeMonotonicMoment()
    override suspend fun isAuthenticationExchangeResultCurrent(
        peer: AuthenticationIngressPeer,
        session: RpcApplicationSession,
    ): Boolean {
        val raw = (peer as? LocalMasterAuthenticationPeerAdapter)?.underlying ?: return false
        return registration.isAuthenticationExchangeResultCurrent(raw, session)
    }
    override suspend fun prepareAuthenticationExchangeResult(
        session: RpcApplicationSession,
        peer: AuthenticationIngressPeer,
        view: LocalSessionView,
    ): Boolean {
        val raw = (peer as? LocalMasterAuthenticationPeerAdapter)?.underlying ?: return false
        return registration.prepareAuthenticationExchangeResult(session, raw, view)
    }
    override suspend fun completeAuthenticationExchangeResult(
        session: RpcApplicationSession,
        peer: AuthenticationIngressPeer,
        principal: LocalEmployeePrincipal,
    ): Boolean {
        val raw = (peer as? LocalMasterAuthenticationPeerAdapter)?.underlying ?: return false
        return registration.completeAuthenticationExchangeResult(session, raw, principal)
    }
    override suspend fun authenticateLocal(credentials: LocalGatewayCredentials): LocalEmployeePrincipal? =
        registration.principals.authenticateLocal(credentials)
    override suspend fun signIn(
        connectionId: DomainId,
        login: LocalLoginIdentifier,
        password: CharArray,
        explicitDeviceMove: Boolean,
    ): LocalAuthenticationResult = registration.client.signIn(connectionId, login, password, explicitDeviceMove)
    override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
        registration.client.refresh(credentials)
    override suspend fun current(credentials: LocalGatewayCredentials, settled: Boolean): LocalSessionViewResult =
        if (settled) registration.currentAfterExecutionSettles(credentials)
        else registration.client.current(credentials)
    override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult =
        registration.client.logout(credentials)
}

/**
 * Actual original-Host authentication exchanges. An admitted device scope is not an
 * employee login and is never accepted by a business procedure or identity binding.
 * Issuance starts only in an SDK-owned handler, after its dedup admission. A result
 * adds its real employee identity to this exact exchange's revocation census without
 * changing the SDK scope's device-only metadata.
 */
internal class LocalRpcMasterAuthenticationIngress internal constructor(
    private val registration: AuthenticationIngressRegistration,
    cleanupScope: CoroutineScope,
    private val parent: Job,
    private val ownsRegistration: Boolean = true,
    startOwnCleanupJob: Boolean = true,
    private val isRemoteSignInAllowed: () -> Boolean = { true },
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val v1ExchangeLifetime: Duration = EXCHANGE_LIFETIME_SECONDS.seconds,
    private val v1TombstoneGrace: Duration = V1_TOMBSTONE_RECLAIM_GRACE_SECONDS.seconds,
) {
    constructor(
        registration: LocalMasterRpcPeerRegistration,
        cleanupScope: CoroutineScope,
        parent: Job,
        ownsRegistration: Boolean = true,
        startOwnCleanupJob: Boolean = true,
        isRemoteSignInAllowed: () -> Boolean = { true },
    ) : this(
        registration = LocalMasterAuthenticationRegistrationAdapter(registration),
        cleanupScope = cleanupScope,
        parent = parent,
        ownsRegistration = ownsRegistration,
        startOwnCleanupJob = startOwnCleanupJob,
        isRemoteSignInAllowed = isRemoteSignInAllowed,
    )
    private class ResultAuthority(
        val original: LocalEmployeePrincipal,
        val access: OpaqueCredential,
        val view: LocalSessionView,
        val historyGeneration: Long,
        val observedAt: LocalAuthenticationObservation?,
    )

    private class DecodedRequest(val request: LocalRpcAuthenticationRequest,
        val procedureVersion: Int, val created: TimeMark)
    // Referential CAS state: SDK deserialization is synchronous and cannot borrow a suspend gate.
    private class DecodedRequests(val closed: Boolean = false, val owned: List<DecodedRequest> = emptyList(),
        val reclaiming: Entry? = null)

    private class Entry(
        val physical: RpcPhysicalSession,
        val procedureVersion: Int,
        val exchangeId: String,
        val action: LocalRpcAuthenticationAction,
        val digest: PayloadDigest,
        val peer: AuthenticationIngressPeer,
        val scope: RpcAuthorizationScope,
    ) {
        val gate = Mutex()
        var started = false
        var expired = false
        var expiredAt: TimeMark? = null
        var revoked = false
        var handlerFinished = false
        var nativeClean = false
        var authorityChecks = 0
        var authorityUncertain = false
        var authority: ResultAuthority? = null
        var response: LocalRpcAuthenticationResponse? = null
    }

    private val gate = Mutex()
    private val admissionGate = Mutex()
    private val maintenanceGate = Mutex()
    private val entries = mutableListOf<Entry>()
    private val failedSessions = mutableListOf<RpcApplicationSession>()
    private val decodedRequests = MutableStateFlow(DecodedRequests())
    // A transient private salt prevents retained request digests from being ordinary password
    // digests. It is neither a credential verifier nor part of the application wire protocol.
    private val digestSalt = DomainId.random().value.encodeToByteArray()
    private var cleanupFailure: Throwable? = null
    private val callbackGate = RpcCallbackGate(
        maxCallbacks = MAXIMUM_CALLBACKS,
        isRetired = { !parent.isActive },
        onCleanupFailure = { failure ->
            cleanupFailure = failure
            deny()
        },
    )
    private val cleanupJob: Job? = if (startOwnCleanupJob) {
        cleanupScope.launch(start = CoroutineStart.LAZY) {
            while (isActive && !isRetired()) {
                delay(1000)
                reapPeriodic()
            }
        }
    } else {
        null
    }

    init { cleanupJob?.start() }

    fun install(configuration: RpcHostConfiguration) {
        install(configuration, authenticationExchangeProcedure)
        install(configuration, authenticationCurrentProcedure)
    }

    private fun install(configuration: RpcHostConfiguration,
        shared: RpcProcedure<LocalRpcAuthenticationRequest, LocalRpcAuthenticationResponse, LocalRpcAuthenticationError>) {
        // Preserve the shared key/schema. This Host-only wrapper owns the second decoded Q
        // even when SDK Execute authorization fails before our handler can receive it.
        val ownedProcedure = RpcProcedure(shared.name, shared.version,
            OwnedRequestSerializer(shared.request, shared.version), shared.response,
            shared.applicationError, shared.retrySafety,
            shared.requestLimitBytes, shared.responseLimitBytes, shared.errorLimitBytes)
        // Authentication and call contexts carry no version. The actual registered descriptor
        // supplies it, rather than caller data or an inferred SDK context field.
        val version = shared.version
        configuration.registerScopedWithPhysicalSession(ownedProcedure,
            authenticate = { context, request -> authenticate(version, context, request) },
            authorize = { context -> authorize(version, context) },
            handler = { context, request -> exchange(version, context, request) })
    }

    /** The composite original Host owns this denial; cleanup survives its parent cancellation. */
    fun deny() {
        callbackGate.markRetired()
        closeDecodedRetention()
        if (ownsRegistration) registration.retireAll()
    }

    private fun isRetired(): Boolean = callbackGate.isLocallyRetired() || !parent.isActive

    suspend fun reapPeriodic() {
        try {
            discardExpiredEntries()
            reapDecodedRequests()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            cleanupFailure = failure
            deny()
        }
    }

    suspend fun closeOwned() = withContext(NonCancellable) {
        deny()
        var firstFailure: Throwable? = null
        fun recordFailure(failure: Throwable) {
            if (firstFailure == null) firstFailure = failure
        }
        try {
            if (ownsRegistration) {
                try {
                    registration.awaitSessionRevocation()
                } catch (failure: Throwable) {
                    recordFailure(failure)
                }
            }
            try {
                cleanupJob?.cancelAndJoin()
            } catch (failure: Throwable) {
                recordFailure(failure)
            }
        } finally {
            try {
                callbackGate.awaitDrained()
            } catch (failure: Throwable) {
                recordFailure(failure)
            }
            admissionGate.withLock {
                maintenanceGate.withLock {
                    val owned = gate.withLock { entries.toList() }
                    val failed = gate.withLock { failedSessions.toList() }
                    for (entry in owned) {
                        try { retireEntry(entry) }
                        catch (failure: Throwable) { recordFailure(failure) }
                    }
                    for (session in failed) {
                        try { registration.revokeApplicationSession(session) }
                        catch (failure: Throwable) { recordFailure(failure) }
                    }
                    try {
                        destroyDecodedRequests()
                    } catch (failure: Throwable) {
                        recordFailure(failure)
                    } finally {
                        digestSalt.fill(0)
                    }
                    if (firstFailure == null && cleanupFailure == null) {
                        gate.withLock { entries.clear(); failedSessions.clear() }
                    }
                }
            }
        }
        (firstFailure ?: cleanupFailure)?.let { throw it }
    }

    private suspend fun <T> withCallback(refuse: () -> T, cleanup: suspend () -> Unit = {}, work: suspend () -> T): T =
        callbackGate.withCallback(refuse = refuse, cleanup = cleanup, work = work)

    private suspend fun authenticate(procedureVersion: Int, context: RpcAuthenticationContext,
        request: LocalRpcAuthenticationRequest): RpcAuthorizationScope? {
        if (!request.claimForCallback()) {
            reportLocalMasterRpcAuthenticationStage(LocalMasterRpcAuthenticationStage.REQUEST_CLAIM)
            return null
        }
        if (request.action != LocalRpcAuthenticationAction.CURRENT)
            reportLocalMasterRpcAuthenticationStage(LocalMasterRpcAuthenticationStage.EXCHANGE_ENTERED)
        return withCallback({
            reportLocalMasterRpcAuthenticationStage(LocalMasterRpcAuthenticationStage.CALLBACK_CAPACITY)
            null
        }, cleanup = {
            request.destroyAndAwaitCleanup()
            reapDecodedRequests()
        }) {
            val trace = LocalMasterRpcAuthenticationTrace(LocalMasterRpcAuthenticationTracePhase.AUTHENTICATE,
                LocalMasterRpcAuthenticationStage.ADMISSION_WAIT)
            try { admissionGate.withLock { authenticateOwned(procedureVersion, context, request) } }
            finally { trace.finish() }
        }
    }

    private suspend fun authenticateOwned(procedureVersion: Int, context: RpcAuthenticationContext,
        request: LocalRpcAuthenticationRequest): RpcAuthorizationScope? {
        val authMark = TimeSource.Monotonic.markNow()
        var unretained: RpcApplicationSession? = null
        val trace = LocalMasterRpcAuthenticationTrace(LocalMasterRpcAuthenticationTracePhase.AUTHENTICATE,
            LocalMasterRpcAuthenticationStage.REQUEST_SHAPE)
        var stage by trace
        var accepted = false
        try {
            currentCoroutineContext().ensureActive()
            if (isRetired() || !request.validateShape() || context.peer != context.physicalSession.peer) return null
            if (procedureVersion == authenticationCurrentProcedure.version &&
                request.action != LocalRpcAuthenticationAction.CURRENT) return null
            if ((request.action == LocalRpcAuthenticationAction.LOGIN ||
                    request.action == LocalRpcAuthenticationAction.REFRESH) &&
                !isRemoteSignInAllowed()
            ) {
                PosDiag.info(
                    component = "rpc.master.auth",
                    event = "auth_blocked_solo_mode",
                    fields = mapOf("action" to request.action.name, "phase" to "authenticate"),
                )
                return null
            }
            discardExpiredEntries()
            val digest = requestDigest(request)
            stage = LocalMasterRpcAuthenticationStage.SESSION_EPOCH_CAPTURE
            registration.captureSessionEpoch() ?: return null
            val original = gate.withLock {
                entries.firstOrNull { it.physical === context.physicalSession &&
                    it.procedureVersion == procedureVersion && it.exchangeId == request.exchangeId }
            }
            if (original != null) {
                stage = LocalMasterRpcAuthenticationStage.ORIGINAL_EXCHANGE
                if (original.action != request.action || original.digest != digest ||
                    original.gate.withLock { original.expired } || !original.scope.session.isActive) return null
                stage = LocalMasterRpcAuthenticationStage.SESSION_RETENTION
                val peer = registration.registerAuthenticationExchange(original.scope.session, context.physicalSession) ?: return null
                if (original.peer != peer) return null
                stage = LocalMasterRpcAuthenticationStage.EXCHANGE_PUBLICATION
                return original.scope.takeIf { !isRetired() && peer.isCurrent() && it.session.isActive }
                    .also { accepted = it != null }
            }
            // Versions have separate bounded original namespaces. V1 polling cannot consume
            // its non-read quota or v2 renewal capacity; no live original is evicted.
            stage = LocalMasterRpcAuthenticationStage.EXCHANGE_CAPACITY
            if (gate.withLock {
                failedSessions.isNotEmpty() || if (request.action == LocalRpcAuthenticationAction.CURRENT) {
                    entries.count { it.procedureVersion == procedureVersion &&
                        it.action == LocalRpcAuthenticationAction.CURRENT } >= MAXIMUM_CURRENT_EXCHANGES
                } else entries.count { it.procedureVersion == procedureVersion &&
                    it.action != LocalRpcAuthenticationAction.CURRENT } >= MAXIMUM_ISSUING_EXCHANGES
            }) return null
            stage = LocalMasterRpcAuthenticationStage.PEER_FINGERPRINT
            val fingerprint = context.peer.fingerprint ?: return null
            val lifetime = if (procedureVersion == authenticationCurrentProcedure.version)
                CURRENT_EXCHANGE_LIFETIME_SECONDS.seconds else v1ExchangeLifetime
            val session = RpcApplicationSession(fingerprint, DEVICE_EXCHANGE_PRINCIPAL,
                request.exchangeId, lifetime)
            unretained = session
            val scope = RpcAuthorizationScope(session, RESOURCE)
            stage = LocalMasterRpcAuthenticationStage.PEER_REGISTRATION
            val peer = registration.registerAuthenticationExchange(session, context.physicalSession) ?: return null
            currentCoroutineContext().ensureActive()
            stage = LocalMasterRpcAuthenticationStage.PEER_CURRENT
            if (isRetired() || !peer.isCurrent()) return null
            val entry = Entry(context.physicalSession, procedureVersion, request.exchangeId, request.action, digest, peer, scope)
            stage = LocalMasterRpcAuthenticationStage.EXCHANGE_PUBLICATION
            val published = gate.withLock {
                if (isRetired() || !peer.isCurrent() || !session.isActive) false
                else { entries.add(entry); true }
            }
            if (!published) return null
            unretained = null
            accepted = true
            if (request.action != LocalRpcAuthenticationAction.CURRENT)
                reportLocalMasterRpcAuthenticationStage(LocalMasterRpcAuthenticationStage.EXCHANGE_ACCEPTED)
            return scope
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            return null
        } finally {
            trace.finish()
            val authMs = authMark.elapsedNow().inWholeMilliseconds
            if (authMs >= 200L) {
                PosDiag.warn(
                    component = "rpc.master.ingress",
                    event = "slow_stage",
                    latencyMs = authMs,
                    fields = mapOf(
                        "stage" to "authenticate_exchange",
                        "action" to request.action.name,
                        "accepted" to accepted.toString(),
                        "traceStage" to stage.name,
                    ),
                )
            }
            if (!accepted) {
                reportLocalMasterRpcAuthenticationStage(stage)
                if (request.action == LocalRpcAuthenticationAction.LOGIN) {
                    val bucket = if (stage == LocalMasterRpcAuthenticationStage.REQUEST_SHAPE) {
                        val loginValue = request.login
                        val passwordValue = request.password
                        when {
                            loginValue == null -> "invalid_login_format"
                            runCatching { LocalLoginIdentifier(loginValue).value == loginValue }.getOrDefault(false).not() ->
                                "invalid_login_format"
                            passwordValue == null || passwordValue.size !in 4..1024 -> "password_length"
                            else -> "invalid_request_shape"
                        }
                    } else {
                        "ingress_${stage.name.lowercase()}"
                    }
                    PosDiag.warn(
                        component = "rpc.master.auth",
                        event = "sign_in_denied",
                        fields = mapOf(
                            "reason" to bucket,
                            "hasDevice" to (context.peer.fingerprint != null).toString(),
                            "elapsedMs" to authMs.toString(),
                        ),
                    )
                }
            }
            withContext(NonCancellable) {
                unretained?.let { session ->
                    try { registration.revokeApplicationSession(session) }
                    catch (failure: Throwable) {
                        gate.withLock { failedSessions.add(session) }
                        deny()
                        throw failure
                    }
                }
            }
        }
    }

    private suspend fun authorize(procedureVersion: Int, context: RpcAuthorizationContext): Boolean =
        withCallback({ false }) {
            val authzMark = TimeSource.Monotonic.markNow()
            val trace = LocalMasterRpcAuthenticationTrace(LocalMasterRpcAuthenticationTracePhase.AUTHORIZE,
                LocalMasterRpcAuthenticationStage.AUTHORIZATION_DESCRIPTOR)
            var stage by trace
            var allowed = false
            try {
            if (isRetired() || context.procedureName != authenticationExchangeProcedure.name ||
                context.procedureVersion != procedureVersion || context.scope.resource != RESOURCE) {
                return@withCallback false
            }
            stage = LocalMasterRpcAuthenticationStage.AUTHORIZATION_ENTRY
            val entry = gate.withLock { entries.firstOrNull {
                it.procedureVersion == procedureVersion && it.scope.session === context.scope.session
            } }
                ?: return@withCallback false
            if (procedureVersion == authenticationCurrentProcedure.version && context.scope !== entry.scope)
                return@withCallback false
            stage = LocalMasterRpcAuthenticationStage.AUTHORIZATION_PHYSICAL
            if (context.originalPhysicalSession !== entry.physical || context.physicalSession !== entry.physical ||
                context.peer != entry.physical.peer || !entry.peer.isCurrent()) return@withCallback false
            var disposable: OpaqueCredential? = null
            var trackedAuthority = false
            var authoritySettled = false
            try {
                stage = LocalMasterRpcAuthenticationStage.AUTHORIZATION_SESSION
                val authority = entry.gate.withLock {
                    if (entry.expired || !entry.scope.session.isActive) return@withCallback false
                    entry.authority?.also {
                        disposable = it.access.useBytes(::OpaqueCredential)
                        if (procedureVersion == authenticationCurrentProcedure.version) {
                            entry.authorityChecks++
                            trackedAuthority = true
                        }
                    }
                }
                if (authority != null) {
                    stage = LocalMasterRpcAuthenticationStage.AUTHORIZATION_RESULT
                    val fastEligible = authority.historyGeneration >= 0L &&
                        registration.currentHistoryGeneration() == authority.historyGeneration &&
                        isAttachedSessionEligible(authority.view, authority.observedAt, registration.observeMonotonicMoment()) &&
                        registration.isAuthenticationExchangeResultCurrent(entry.peer, entry.scope.session) &&
                        !isRetired() && entry.peer.isCurrent() && entry.scope.session.isActive
                    if (fastEligible) {
                        authoritySettled = true
                    } else {
                        val bearer = disposable ?: return@withCallback false
                        val current = authenticateDisposable(entry.peer, bearer)
                        authoritySettled = true
                        if (current == null) return@withCallback false
                        if (!sameOriginal(authority.original, current)) return@withCallback false
                    }
                }
                currentCoroutineContext().ensureActive()
                stage = LocalMasterRpcAuthenticationStage.AUTHORIZATION_FINAL
                !isRetired() && entry.peer.isCurrent() && entry.gate.withLock {
                    !entry.expired && entry.scope.session.isActive && entry.authority === authority
                }.also { allowed = it }
            } finally {
                disposable?.destroy()
                if (trackedAuthority) withContext(NonCancellable) {
                    entry.gate.withLock {
                        entry.authorityChecks--
                        if (!authoritySettled) entry.authorityUncertain = true
                    }
                }
            }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                PosDiag.warn(
                    component = "rpc.master.auth",
                    event = "authorize_failed",
                    fields = mapOf("operation" to context.operation.name, "stage" to stage.name),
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
                            "stage" to "authorize_exchange",
                            "operation" to context.operation.name,
                            "allowed" to allowed.toString(),
                            "traceStage" to stage.name,
                        ),
                    )
                }
                if (!allowed) reportLocalMasterRpcAuthenticationStage(stage)
            }
        }

    private suspend fun exchange(procedureVersion: Int, context: RpcCallContext,
        request: LocalRpcAuthenticationRequest): RpcReply<LocalRpcAuthenticationResponse, LocalRpcAuthenticationError> {
        if (!request.claimForCallback()) return unavailable()
        var owned: Entry? = null
        return withCallback(::unavailable, cleanup = {
            request.destroyAndAwaitCleanup()
            reapDecodedRequests()
            // Only the callback that claimed started may finish that original. This marker
            // follows completed bearer/request cleanup and precedes callback drain.
            // Completion on cancellation is not nativeClean.
            owned?.let { entry ->
                entry.gate.withLock { entry.handlerFinished = true }
            }
        }) {
            exchangeOwned(procedureVersion, context, request) { owned = it }
        }
    }

    private suspend fun exchangeOwned(procedureVersion: Int, context: RpcCallContext,
        request: LocalRpcAuthenticationRequest, onStarted: (Entry) -> Unit):
        RpcReply<LocalRpcAuthenticationResponse, LocalRpcAuthenticationError> {
        if (request.action != LocalRpcAuthenticationAction.CURRENT)
            reportLocalMasterRpcAuthenticationStage(LocalMasterRpcAuthenticationStage.HANDLER_ENTERED)
        val startMark = TimeSource.Monotonic.markNow()
        val trace = LocalMasterRpcAuthenticationTrace(LocalMasterRpcAuthenticationTracePhase.HANDLER,
            LocalMasterRpcAuthenticationStage.HANDLER_ENTERED)
        var stage by trace
        var caughtFailure: Exception? = null
        try {
            currentCoroutineContext().ensureActive()
            if (isRetired() || !request.validateShape()) return unavailable()
            if (procedureVersion == authenticationCurrentProcedure.version &&
                request.action != LocalRpcAuthenticationAction.CURRENT) return unavailable()
            val entry = gate.withLock { entries.firstOrNull {
                it.procedureVersion == procedureVersion && it.scope.session === context.authorizationScope?.session
            } }
                ?: return unavailable()
            if (procedureVersion == authenticationCurrentProcedure.version && context.authorizationScope !== entry.scope)
                return unavailable()
            if (context.physicalSession !== entry.physical || context.peer != entry.physical.peer ||
                request.exchangeId != entry.exchangeId || request.action != entry.action ||
                requestDigest(request) != entry.digest || !entry.peer.isCurrent()) return unavailable()
            // The marker never resets, including cancellation, failed serialization and expiry.
            // V1 tombstones survive until actual physical Closed. Only fully reclaimed v2
            // reads may mint a later fresh scope; no callback can restart this exact entry.
            val started = entry.gate.withLock {
                if (entry.started || entry.expired || !entry.scope.session.isActive || isRetired()) false
                else { entry.started = true; onStarted(entry); true }
            }
            if (!started) return unavailable()
            currentCoroutineContext().ensureActive()
            return when (request.action) {
                LocalRpcAuthenticationAction.LOGIN -> {
                    if (!isRemoteSignInAllowed()) {
                        PosDiag.info("rpc.master.auth", "sign_in_blocked_solo_mode")
                        return authenticationResult(
                            entry,
                            request,
                            LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED),
                        )
                    }
                    val result = registration.signIn(entry.peer.connectionId,
                        LocalLoginIdentifier(requireNotNull(request.login)), requireNotNull(request.password), request.explicitDeviceMove)
                    authenticationResult(entry, request, result)
                }
                LocalRpcAuthenticationAction.REFRESH -> {
                    if (!isRemoteSignInAllowed()) {
                        PosDiag.info("rpc.master.auth", "refresh_blocked_solo_mode")
                        return authenticationResult(
                            entry,
                            request,
                            LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED),
                        )
                    }
                    withRequestBearer(entry, request) { credentials ->
                        authenticationResult(entry, request, registration.refresh(credentials))
                    }
                }
                LocalRpcAuthenticationAction.CURRENT -> {
                    var cleanResult = false
                    val reply = withRequestBearer(entry, request) { credentials ->
                        stage = LocalMasterRpcAuthenticationStage.CURRENT_SERVICE
                        val result = registration.current(
                            credentials,
                            settled = procedureVersion == authenticationCurrentProcedure.version,
                        )
                        stage = LocalMasterRpcAuthenticationStage.RESULT_ATTACHMENT
                        cleanResult = result is LocalSessionViewResult.Current || result is LocalSessionViewResult.Denied ||
                            result is LocalSessionViewResult.Busy
                        if (result is LocalSessionViewResult.Current) {
                            var transferred = false
                            try {
                                if (!attachResult(entry, credentials.bearer, result.view)) return@withRequestBearer unavailable()
                                val response = publish(entry, LocalRpcAuthenticationResponse.capture(request.action, result))
                                transferred = response is RpcReply.Success
                                response
                            } finally { if (!transferred) retireEntry(entry) }
                        } else publish(entry, LocalRpcAuthenticationResponse.capture(request.action, result))
                    }
                    // CurrentWork cleanup alone does not settle the later principal read.
                    // A clean witness follows NORMAL attachment/publication and bearer cleanup;
                    // cancelled, failed or early-unavailable paths can never reach this marker.
                    if (procedureVersion == authenticationCurrentProcedure.version && cleanResult && reply is RpcReply.Success) {
                        currentCoroutineContext().ensureActive()
                        entry.gate.withLock { entry.nativeClean = true }
                    }
                    reply
                }
                LocalRpcAuthenticationAction.LOGOUT -> withRequestBearer(entry, request) { credentials ->
                    publish(entry, LocalRpcAuthenticationResponse.capture(request.action, registration.logout(credentials)))
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            caughtFailure = failure
            currentCoroutineContext().ensureActive()
            return unavailable()
        } finally {
            trace.finish()
            val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
            val failed = caughtFailure
            if (failed != null) {
                PosDiag.warn(
                    component = "rpc.master.auth",
                    event = "handler_failed",
                    latencyMs = elapsedMs,
                    fields = mapOf("action" to request.action.name, "stage" to stage.name),
                    error = failed,
                )
            } else if (elapsedMs >= 200L) {
                PosDiag.warn(
                    component = "rpc.master.auth",
                    event = "handler_slow",
                    latencyMs = elapsedMs,
                    fields = mapOf("action" to request.action.name, "stage" to stage.name),
                )
            }
        }
    }

    private suspend fun authenticationResult(entry: Entry, request: LocalRpcAuthenticationRequest,
        result: LocalAuthenticationResult): RpcReply<LocalRpcAuthenticationResponse, LocalRpcAuthenticationError> {
        if (result !is LocalAuthenticationResult.Authenticated) {
            if (result is LocalAuthenticationResult.Unavailable)
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PRINCIPAL, IllegalStateException())
            return publish(entry, LocalRpcAuthenticationResponse.capture(request.action, result))
        }
        var transferred = false
        try {
            val view = result.tokens.view
            if (request.action == LocalRpcAuthenticationAction.LOGIN && view.login.value != request.login) {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PRINCIPAL, IllegalStateException())
                return unavailable()
            }
            if (!attachResult(entry, result.tokens.access, view)) return unavailable()
            val reply = publish(entry, LocalRpcAuthenticationResponse.capture(request.action, result))
            transferred = reply is RpcReply.Success
            return reply
        } finally {
            result.tokens.destroy()
            if (!transferred) retireEntry(entry)
        }
    }

    /** Copy and freshly verify only after the durable service result has settled. */
    private suspend fun attachResult(entry: Entry, access: OpaqueCredential, view: LocalSessionView): Boolean {
        val trace = LocalMasterRpcAuthenticationTrace(LocalMasterRpcAuthenticationTracePhase.ATTACH_RESULT,
            LocalMasterRpcAuthenticationStage.RESULT_EPOCH)
        var stage by trace
        var retained: OpaqueCredential? = access.useBytes(::OpaqueCredential)
        try {
            currentCoroutineContext().ensureActive()
            if (isRetired() || !entry.peer.isCurrent() || !entry.scope.session.isActive) return false
            // Register the exact expected view as denial-only census metadata before the
            // principal read queues. Unrelated business writes cannot invalidate this result;
            // relevant employee/session/device/policy writes still retire it before commit.
            if (!registration.prepareAuthenticationExchangeResult(entry.scope.session, entry.peer, view)) return false
            val bearer = retained ?: return false
            stage = LocalMasterRpcAuthenticationStage.RESULT_PRINCIPAL
            val historyGenBefore = registration.currentHistoryGeneration()
            val observedBefore = if (historyGenBefore >= 0L) registration.observeMonotonicMoment() else null
            val principal = authenticateDisposable(entry.peer, bearer) ?: return false
            currentCoroutineContext().ensureActive()
            if (principal.authenticationPurpose != AuthenticationPurpose.INTERACTIVE || principal.scope != view.scope ||
                principal.scope != entry.peer.scope || principal.deviceId != view.deviceId ||
                principal.deviceId != entry.peer.deviceId || principal.actorId != view.actorId ||
                principal.sessionId != view.sessionId || principal.sessionGeneration != view.generation) return false
            stage = LocalMasterRpcAuthenticationStage.RESULT_ATTACHMENT
            if (!registration.completeAuthenticationExchangeResult(entry.scope.session, entry.peer, principal)) return false
            stage = LocalMasterRpcAuthenticationStage.RESULT_PUBLICATION
            val published = entry.gate.withLock {
                if (isRetired() || entry.expired || !entry.scope.session.isActive || entry.authority != null || !entry.peer.isCurrent()) false
                else {
                    entry.authority = ResultAuthority(principal, bearer, view, historyGenBefore, observedBefore)
                    retained = null
                    true
                }
            }
            currentCoroutineContext().ensureActive()
            return published
        } finally { retained?.destroy(); trace.finish() }
    }

    private fun isAttachedSessionEligible(
        view: LocalSessionView,
        captured: LocalAuthenticationObservation?,
        current: LocalAuthenticationObservation?,
    ): Boolean {
        if (captured == null || current == null) return false
        if (captured.issuerContextId != current.issuerContextId) return false
        if (view.accessExpiresAt.bootId != current.moment.bootId ||
            view.workExpiresAt.bootId != current.moment.bootId) return false
        if (current.moment.elapsedMillis < captured.moment.elapsedMillis) return false
        return current.moment.elapsedMillis < minOf(view.accessExpiresAt.elapsedMillis, view.workExpiresAt.elapsedMillis)
    }

    private suspend fun authenticateDisposable(peer: AuthenticationIngressPeer,
        bearer: OpaqueCredential): LocalEmployeePrincipal? {
        val copy = bearer.useBytes(::OpaqueCredential)
        return try { registration.authenticateLocal(LocalGatewayCredentials(peer.connectionId, copy)) }
        finally { copy.destroy() }
    }

    private suspend fun <T> withRequestBearer(entry: Entry, request: LocalRpcAuthenticationRequest,
        work: suspend (LocalGatewayCredentials) -> T): T {
        val bearer = OpaqueCredential(requireNotNull(request.bearer))
        return try { work(LocalGatewayCredentials(entry.peer.connectionId, bearer)) }
        finally { bearer.destroy() }
    }

    internal suspend fun activeEntryCountForTest(): Int = gate.withLock { entries.size }

    internal suspend fun authenticateForTest(
        procedureVersion: Int,
        context: RpcAuthenticationContext,
        request: LocalRpcAuthenticationRequest,
    ): RpcAuthorizationScope? = authenticate(procedureVersion, context, request)

    internal suspend fun authorizeForTest(
        procedureVersion: Int,
        context: RpcAuthorizationContext,
    ): Boolean = authorize(procedureVersion, context)

    internal suspend fun exchangeForTest(
        procedureVersion: Int,
        context: RpcCallContext,
        request: LocalRpcAuthenticationRequest,
    ): RpcReply<LocalRpcAuthenticationResponse, LocalRpcAuthenticationError> =
        exchange(procedureVersion, context, request)

    private suspend fun publish(entry: Entry, response: LocalRpcAuthenticationResponse):
        RpcReply<LocalRpcAuthenticationResponse, LocalRpcAuthenticationError> {
        var retained = false
        try {
            currentCoroutineContext().ensureActive()
            if (isRetired() || !entry.peer.isCurrent()) return unavailable()
            retained = entry.gate.withLock {
                if (entry.expired || !entry.scope.session.isActive || entry.response != null || isRetired()) false
                else { entry.response = response; true }
            }
            return if (retained) RpcReply.Success(response) else unavailable()
        } finally { if (!retained) response.destroy() }
    }

    private suspend fun retireEntry(entry: Entry) = withContext(NonCancellable) {
        val needsRevoke = entry.gate.withLock {
            if (!entry.expired) {
                entry.expired = true
                entry.expiredAt = timeSource.markNow()
            }
            entry.authority?.access?.destroy()
            entry.response?.destroy()
            if (entry.procedureVersion == authenticationCurrentProcedure.version) {
                entry.authority = null
                entry.response = null
            }
            !entry.revoked || entry.scope.session.isActive
        }
        if (!needsRevoke) return@withContext
        try {
            registration.revokeApplicationSession(entry.scope.session)
            entry.gate.withLock { entry.revoked = true }
        } catch (failure: Throwable) {
            if (entry.procedureVersion == authenticationCurrentProcedure.version) {
                cleanupFailure = failure
                deny()
            }
            throw failure
        }
    }

    private suspend fun discardExpiredEntries() {
        val expired = gate.withLock {
            entries.filter { !it.scope.session.isActive || !it.physical.isConnected || !it.peer.isCurrent() }
        }
        if (expired.isEmpty()) return
        maintenanceGate.withLock {
            for (entry in expired) {
                val stillTracked = gate.withLock { entry in entries }
                if (!stillTracked) continue
                retireEntry(entry)
                // The successful revoke above precedes v2 release. Timeout/Closed hints never
                // settle native work; unavailable/uncertain completed handlers stay retained.
                val renewable = entry.procedureVersion == authenticationCurrentProcedure.version && entry.gate.withLock {
                    isAuthenticationCurrentReadReclaimable(
                        expired = entry.expired, scopeInactive = !entry.scope.session.isActive,
                        privateRetentionCleared = entry.authority == null && entry.response == null,
                        started = entry.started, handlerFinished = entry.handlerFinished,
                        nativeClean = entry.nativeClean, authorityChecks = entry.authorityChecks,
                        authorityUncertain = entry.authorityUncertain,
                    )
                }
                // V1 tombstones are reclaimed immediately on physical Closed, OR after the
                // application session is expired/revoked and a bounded dedup grace has elapsed
                // (so long-lived persistent LAN connections never lock up after 256 auth exchanges).
                val closedOriginal = entry.procedureVersion == authenticationExchangeProcedure.version &&
                    entry.physical.closure.value == RpcPhysicalSessionClosure.Closed
                val expiredV1Reclaimable = entry.procedureVersion == authenticationExchangeProcedure.version &&
                    entry.gate.withLock {
                        entry.expired &&
                            entry.revoked &&
                            !entry.scope.session.isActive &&
                            (!entry.started || entry.handlerFinished) &&
                            entry.authorityChecks == 0 &&
                            entry.expiredAt?.let { it.elapsedNow() >= v1TombstoneGrace } == true
                    }
                if (closedOriginal) gate.withLock { entries.remove(entry) }
                else if ((renewable || expiredV1Reclaimable) && acquireDecodedReclamation(entry)) {
                    try {
                        if (expiredV1Reclaimable) {
                            entry.gate.withLock {
                                entry.authority = null
                                entry.response = null
                            }
                        }
                        gate.withLock { entries.remove(entry) }
                    } finally {
                        if (!releaseDecodedReclamation(entry)) {
                            val failure = IllegalStateException("Authentication read retention release is unresolved")
                            cleanupFailure = failure
                            deny()
                            throw failure
                        }
                    }
                }
            }
        }
    }

    /** One short CAS reservation makes absence of matching Q and entry removal a single cut. */
    private fun acquireDecodedReclamation(entry: Entry): Boolean {
        repeat(MAXIMUM_CAS_ATTEMPTS) {
            val before = decodedRequests.value
            if (before.closed || isRetired() || before.reclaiming != null || before.owned.any {
                it.procedureVersion == entry.procedureVersion && it.request.exchangeId == entry.exchangeId &&
                    !it.request.isDestroyed
            }) return false
            if (decodedRequests.compareAndSet(before, DecodedRequests(before.closed, before.owned, entry))) return true
        }
        // No reservation means no removal, even under simultaneous decoder/reaper activity.
        return false
    }

    private fun releaseDecodedReclamation(entry: Entry): Boolean {
        repeat(MAXIMUM_CAS_ATTEMPTS) {
            val before = decodedRequests.value
            if (before.reclaiming !== entry) return false
            if (decodedRequests.compareAndSet(before, DecodedRequests(before.closed, before.owned))) return true
        }
        return false
    }

    private inner class OwnedRequestSerializer(
        private val delegate: KSerializer<LocalRpcAuthenticationRequest>,
        private val procedureVersion: Int,
    ) : KSerializer<LocalRpcAuthenticationRequest> {
        override val descriptor: SerialDescriptor get() = delegate.descriptor
        override fun serialize(encoder: Encoder, value: LocalRpcAuthenticationRequest) {
            delegate.serialize(encoder, value)
        }
        override fun deserialize(decoder: Decoder): LocalRpcAuthenticationRequest {
            val request = delegate.deserialize(decoder)
            if (!retainDecodedRequest(request, procedureVersion)) {
                request.destroy()
                throw SerializationException("Authentication request ownership is unavailable")
            }
            return request
        }
    }

    private fun retainDecodedRequest(request: LocalRpcAuthenticationRequest, procedureVersion: Int): Boolean {
        repeat(MAXIMUM_CAS_ATTEMPTS) {
            val before = decodedRequests.value
            if (before.closed || isRetired()) return false
            val reclaiming = before.reclaiming
            if (reclaiming != null && reclaiming.procedureVersion == procedureVersion &&
                reclaiming.exchangeId == request.exchangeId) return false
            val owned = before.owned.filterNot { it.request.isDestroyed }
            if (owned.size >= MAXIMUM_DECODED_REQUESTS) return false
            val after = DecodedRequests(false,
                owned + DecodedRequest(request, procedureVersion, timeSource.markNow()), before.reclaiming)
            if (decodedRequests.compareAndSet(before, after)) {
                // A simultaneous close retains this exact object for cleanup, but it may not
                // publish a live decoded secret after the synchronous denial cut.
                if (isRetired() || decodedRequests.value.closed) { request.destroy(); return false }
                return true
            }
        }
        return false
    }

    private fun closeDecodedRetention(): DecodedRequests? {
        repeat(MAXIMUM_CAS_ATTEMPTS) {
            val before = decodedRequests.value
            if (before.closed) return before
            val after = DecodedRequests(true, before.owned, before.reclaiming)
            if (decodedRequests.compareAndSet(before, after)) return after
        }
        // retired was set first; all bounded retention attempts also consult that irreversible gate.
        return null
    }

    private fun reapDecodedRequests() {
        repeat(MAXIMUM_CAS_ATTEMPTS) {
            val before = decodedRequests.value
            for (owned in before.owned) {
                val lifetime = if (owned.procedureVersion == authenticationCurrentProcedure.version)
                    CURRENT_EXCHANGE_LIFETIME_SECONDS.seconds else v1ExchangeLifetime
                if (!owned.request.isDestroyed && owned.created.elapsedNow() >= lifetime) {
                    // Resource cleanup only: a full request lifetime measured from decoding.
                    // An entered callback claims before suspension, including before the
                    // endpoint can copy inputs. Expiry may clear only never-entered Q.
                    owned.request.destroyIfUnclaimed()
                }
            }
            val retained = before.owned.filterNot { it.request.isDestroyed }
            if (retained.size == before.owned.size ||
                decodedRequests.compareAndSet(before, DecodedRequests(before.closed, retained, before.reclaiming))) return
        }
    }

    private suspend fun destroyDecodedRequests() {
        try {
            val before = closeDecodedRetention()
                ?: throw IllegalStateException("Authentication request cleanup cut is unresolved")
            for (owned in before.owned) {
                // Accepted work is drained. Refused/pre-admission claim owners still perform
                // their own cleanup; never force-clear their claimed or already-wiping Q.
                owned.request.destroyIfUnclaimed()
                owned.request.awaitCleanup()
            }
            // The closed CAS cut forbids new retained Q; every exact snapshot input is clean.
            decodedRequests.value = DecodedRequests(closed = true)
        } catch (failure: Throwable) {
            cleanupFailure = failure
            deny()
            // Keep the census until all cleanup is positively complete.
            throw failure
        }
    }

    /** Complete semantic request binding; no password String is created or retained here. */
    private fun requestDigest(request: LocalRpcAuthenticationRequest): PayloadDigest {
        val parts = mutableListOf<ByteArray>()
        var joined: ByteArray? = null
        try {
            parts += digestSalt.copyOf()
            parts += request.exchangeId.encodeToByteArray()
            parts += request.action.name.encodeToByteArray()
            parts += byteArrayOf(if (request.explicitDeviceMove) 1 else 0)
            parts += request.login?.encodeToByteArray(throwOnInvalidSequence = true) ?: byteArrayOf()
            parts += request.password?.let { chars ->
                ByteArray(chars.size * 2).also { bytes ->
                    chars.forEachIndexed { index, char ->
                        bytes[index * 2] = (char.code ushr 8).toByte()
                        bytes[index * 2 + 1] = char.code.toByte()
                    }
                }
            } ?: byteArrayOf()
            parts += request.bearer?.copyOf() ?: byteArrayOf()
            val bytes = ByteArray(parts.sumOf { it.size + 4 })
            joined = bytes
            var at = 0
            for (part in parts) {
                for (shift in 24 downTo 0 step 8) bytes[at++] = (part.size ushr shift).toByte()
                part.copyInto(bytes, at)
                at += part.size
            }
            return sha256(bytes)
        } finally { joined?.fill(0); parts.forEach { it.fill(0) } }
    }

    private fun unavailable(): RpcReply<LocalRpcAuthenticationResponse, LocalRpcAuthenticationError> =
        RpcReply.ApplicationError(LocalRpcAuthenticationError.UNAVAILABLE)

    private fun sameOriginal(original: LocalEmployeePrincipal, current: LocalEmployeePrincipal): Boolean =
        current.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            current.authenticationPurpose == original.authenticationPurpose && current.scope == original.scope &&
            current.actorId == original.actorId && current.deviceId == original.deviceId &&
            current.sessionId == original.sessionId && current.sessionGeneration == original.sessionGeneration &&
            current.admissionRevision == original.admissionRevision

    private companion object {
        const val RESOURCE = "pos.auth.exchange"
        const val DEVICE_EXCHANGE_PRINCIPAL = "pos.auth.exchange.device"
        const val MAXIMUM_CALLBACKS = 256
        const val MAXIMUM_ISSUING_EXCHANGES = 256
        const val MAXIMUM_CURRENT_EXCHANGES = 256
        const val MAXIMUM_DECODED_REQUESTS = 512
        const val MAXIMUM_CAS_ATTEMPTS = 128
        const val EXCHANGE_LIFETIME_SECONDS = 120
        const val V1_TOMBSTONE_RECLAIM_GRACE_SECONDS = 30
        const val CURRENT_EXCHANGE_LIFETIME_SECONDS = 10
    }
}
