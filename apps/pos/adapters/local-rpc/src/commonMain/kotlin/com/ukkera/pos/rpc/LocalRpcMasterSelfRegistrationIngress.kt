package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthenticationContext
import dev.p2pkit.rpc.RpcAuthorizationContext
import dev.p2pkit.rpc.RpcAuthorizationOperation
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcCallContext
import dev.p2pkit.rpc.RpcHostConfiguration
import dev.p2pkit.rpc.RpcPhysicalSession
import dev.p2pkit.rpc.RpcReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal interface SelfRegistrationAdmittedPeer {
    val deviceId: DomainId
    fun isCurrent(): Boolean
}

internal interface SelfRegistrationPeerAdmission {
    suspend fun admit(
        session: RpcApplicationSession,
        physical: RpcPhysicalSession,
    ): SelfRegistrationAdmittedPeer?

    suspend fun revoke(session: RpcApplicationSession)
}

/**
 * Host-side mTLS RPC ingress for paired-client employee self-registration:
 * - `pos.registration.branch-info` v1
 * - `pos.registration.submit` v1
 * - `pos.registration.status` v1
 *
 * Security & availability invariants:
 * - Every call requires a verified mTLS paired physical session admitted by [admission].
 * - `sourceDeviceId` is ALWAYS derived from the verified peer admission, never from wire data.
 * - Scopes stay active across P2pKit's post-handler `authorize(Success / ApplicationError)` reply
 *   phase (never revoked inside the handler `finally`), while `handled` enforces one-shot execution
 *   and `reapExpired()` / `closeOwned()` revoke scopes once expired, disconnected, or retired.
 * - `unretained = session` is assigned BEFORE `admission.admit` so failed registration can never
 *   leak a `LocalMasterRpcSessionFence` slot.
 * - Submit request passwords are tracked by [submitRequestCustody] and wiped in `finally`.
 * - Business handlers execute on `Dispatchers.IO` so P2pKit callback threads are never blocked.
 */
internal class LocalRpcMasterSelfRegistrationIngress internal constructor(
    private val admission: SelfRegistrationPeerAdmission,
    private val handler: LocalRpcSelfRegistrationHandler,
    private val isRetired: () -> Boolean,
    private val maxActiveScopes: Int = MAX_ACTIVE_SCOPES,
    private val scopeLifetimeSeconds: Int = SCOPE_LIFETIME_SECONDS,
    private val principal: String = PRINCIPAL,
    private val isRemoteSignInAllowed: () -> Boolean = { true },
) {
    constructor(
        registration: LocalMasterRpcPeerRegistration,
        handler: LocalRpcSelfRegistrationHandler,
        isRetired: () -> Boolean,
        isRemoteSignInAllowed: () -> Boolean = { true },
    ) : this(
        admission = RegistrationPeerAdmission(registration),
        handler = handler,
        isRetired = isRetired,
        isRemoteSignInAllowed = isRemoteSignInAllowed,
    )

    private class DeviceScopeEntry(
        val physical: RpcPhysicalSession,
        val procedureName: String,
        val peer: SelfRegistrationAdmittedPeer,
        val scope: RpcAuthorizationScope,
        var handled: Boolean = false,
        var handledAt: TimeMark? = null,
        var receiptObserved: Boolean = false,
    )

    private fun DeviceScopeEntry.isReclaimable(): Boolean =
        !scope.session.isActive ||
            !physical.isConnected ||
            !peer.isCurrent() ||
            (handled && handledAt?.let { mark -> receiptObserved || mark.elapsedNow() >= HANDLED_REPLY_GRACE } == true)

    private val gate = Mutex()
    private val callbackGate = RpcCallbackGate(
        maxCallbacks = MAX_CONCURRENT_CALLBACKS,
        isRetired = isRetired,
    )
    private val activeScopes = mutableListOf<DeviceScopeEntry>()
    private val submitRequestCustody = LocalRpcBusinessRequestCustody(
        isRetired = { isRetired() || callbackGate.isLocallyRetired() },
    )

    private fun isEffectivelyRetired(): Boolean = isRetired() || callbackGate.isLocallyRetired()

    fun install(configuration: RpcHostConfiguration) {
        configuration.registerScopedWithPhysicalSession(
            selfRegistrationBranchInfoProcedure,
            authenticate = { context, request ->
                withCallback({ null }) {
                    if (!request.validateShape()) null
                    else authenticatePairedDevice(context, selfRegistrationBranchInfoProcedure.name, "branch-info")
                }
            },
            authorize = { context ->
                withCallback({ false }) {
                    authorizePairedDevice(context, selfRegistrationBranchInfoProcedure.name)
                }
            },
            handler = { context, request ->
                withCallback({ RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE) }) {
                    handleBranchInfo(context, request)
                }
            },
        )
        configuration.registerScopedWithPhysicalSession(
            selfRegistrationSubmitProcedureWithCustody(submitRequestCustody),
            authenticate = { context, request ->
                if (!request.claimForCallback()) {
                    PosDiag.warn("LocalRpcSelfReg", "auth_submit_claim_failed", "Failed to claim submit request in authenticate")
                    null
                } else {
                    try {
                        withCallback({ null }) {
                            if (!request.validateShape()) {
                                PosDiag.warn("LocalRpcSelfReg", "auth_submit_invalid_shape", "Submit request shape validation failed")
                                null
                            } else {
                                authenticatePairedDevice(context, selfRegistrationSubmitProcedure.name, "submit:${request.requestId}")
                            }
                        }
                    } finally {
                        request.destroy()
                        withContext(NonCancellable) {
                            request.awaitCleanup()
                            submitRequestCustody.reap()
                        }
                    }
                }
            },
            authorize = { context ->
                withCallback({ false }) {
                    authorizePairedDevice(context, selfRegistrationSubmitProcedure.name)
                }
            },
            handler = { context, request ->
                if (!request.claimForCallback()) {
                    request.destroy()
                    withContext(NonCancellable) {
                        context.authorizationScope?.session?.let { revokeMatchingScope(it) }
                        request.awaitCleanup()
                        submitRequestCustody.reap()
                    }
                    PosDiag.warn("LocalRpcSelfReg", "submit_claim_failed", "Failed to claim submit request in handler")
                    RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                } else {
                    withCallback(
                        onRetired = { RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE) },
                        cleanup = {
                            request.destroy()
                            request.awaitCleanup()
                            submitRequestCustody.reap()
                        },
                    ) {
                        handleSubmit(context, request)
                    }
                }
            },
        )
        configuration.registerScopedWithPhysicalSession(
            selfRegistrationStatusProcedure,
            authenticate = { context, request ->
                withCallback({ null }) {
                    if (!request.validateShape()) null
                    else authenticatePairedDevice(context, selfRegistrationStatusProcedure.name, "status:${request.requestId}")
                }
            },
            authorize = { context ->
                withCallback({ false }) {
                    authorizePairedDevice(context, selfRegistrationStatusProcedure.name)
                }
            },
            handler = { context, request ->
                withCallback({ RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE) }) {
                    handleStatus(context, request)
                }
            },
        )
        PosDiag.info("LocalRpcSelfReg", "installed", "Registered self-registration RPC procedures")
    }

    private suspend fun <T> withCallback(
        onRetired: () -> T,
        cleanup: suspend () -> Unit = {},
        body: suspend () -> T,
    ): T = callbackGate.withCallback(refuse = onRetired, cleanup = cleanup, work = body)

    internal suspend fun activeScopeCountForTest(): Int = gate.withLock { activeScopes.size }

    fun deny() {
        callbackGate.markRetired()
        submitRequestCustody.deny()
    }

    suspend fun reapExpired() {
        reapExpiredScopesOnly()
        submitRequestCustody.reap()
    }

    private suspend fun reapExpiredScopesOnly() {
        val stale = gate.withLock {
            activeScopes.filter { it.isReclaimable() }
        }
        if (stale.isNotEmpty()) {
            withContext(NonCancellable) {
                for (entry in stale) {
                    val revoked = runCatching { admission.revoke(entry.scope.session); true }
                        .onFailure {
                            PosDiag.warn("LocalRpcSelfReg", "reap_revoke_failed", "Failed revoking expired self-reg scope", error = it)
                        }
                        .getOrDefault(false)
                    if (revoked || !entry.scope.session.isActive) {
                        gate.withLock { activeScopes.remove(entry) }
                    }
                }
            }
        }
    }

    suspend fun closeOwned() = withContext(NonCancellable) {
        deny()
        callbackGate.awaitDrained()
        val sessions = gate.withLock {
            activeScopes.map { it.scope.session }
        }
        var firstFailure: Throwable? = null
        try {
            for (session in sessions) {
                try {
                    admission.revoke(session)
                    gate.withLock { activeScopes.removeAll { it.scope.session === session } }
                } catch (failure: Throwable) {
                    PosDiag.warn("LocalRpcSelfReg", "close_revoke_failed", "Failed revoking self-reg scope on close", error = failure)
                    if (!session.isActive) {
                        gate.withLock { activeScopes.removeAll { it.scope.session === session } }
                    }
                    if (firstFailure == null) firstFailure = failure
                }
            }
        } finally {
            submitRequestCustody.destroyAfterDrain()
        }
        firstFailure?.let {
            PosDiag.warn("LocalRpcSelfReg", "close_completed_with_revoke_errors", error = it)
        }
    }

    private suspend fun authenticatePairedDevice(
        context: RpcAuthenticationContext,
        procedureName: String,
        callKey: String,
    ): RpcAuthorizationScope? {
        val authMark = TimeSource.Monotonic.markNow()
        var unretained: RpcApplicationSession? = null
        try {
            currentCoroutineContext().ensureActive()
            if (isEffectivelyRetired() || context.peer != context.physicalSession.peer) {
                PosDiag.warn("LocalRpcSelfReg", "auth_rejected_retired_or_peer", "procedure=$procedureName retired=${isEffectivelyRetired()}")
                return null
            }
            if (!isRemoteSignInAllowed()) {
                PosDiag.info(
                    component = "LocalRpcSelfReg",
                    event = "self_reg_blocked_solo_mode",
                    fields = mapOf("procedure" to procedureName),
                )
                return null
            }
            val fingerprint = context.peer.fingerprint ?: run {
                PosDiag.warn("LocalRpcSelfReg", "auth_rejected_no_fingerprint", "procedure=$procedureName")
                return null
            }
            val session = RpcApplicationSession(
                fingerprint,
                principal,
                "$callKey:${DomainId.random().value}",
                scopeLifetimeSeconds.seconds,
            )
            // Assign BEFORE admission.admit so any failure revokes the fence slot cleanly.
            unretained = session
            val peer = try {
                admission.admit(session, context.physicalSession)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.warn("LocalRpcSelfReg", "auth_register_exchange_failed", "procedure=$procedureName", error = failure)
                null
            } ?: run {
                PosDiag.warn("LocalRpcSelfReg", "auth_peer_not_registered", "procedure=$procedureName")
                return null
            }
            if (isEffectivelyRetired() || !peer.isCurrent() || !session.isActive) {
                PosDiag.warn("LocalRpcSelfReg", "auth_peer_inactive", "procedure=$procedureName")
                return null
            }
            // Reclaim stale scopes BEFORE checking capacity, retaining any entry whose revocation
            // fails while still active (matching reapExpired()).
            reapExpiredScopesOnly()
            val scope = RpcAuthorizationScope(session, RESOURCE)
            val published = gate.withLock {
                if (isEffectivelyRetired() || !peer.isCurrent() || !session.isActive || activeScopes.size >= maxActiveScopes) {
                    false
                } else {
                    activeScopes += DeviceScopeEntry(context.physicalSession, procedureName, peer, scope)
                    true
                }
            }
            if (!published) {
                PosDiag.warn("LocalRpcSelfReg", "auth_scope_capacity_full", "procedure=$procedureName max=$maxActiveScopes")
                return null
            }
            unretained = null
            return scope
        } finally {
            val authMs = authMark.elapsedNow().inWholeMilliseconds
            if (authMs >= 200L) {
                PosDiag.warn(
                    component = "rpc.master.ingress",
                    event = "slow_stage",
                    latencyMs = authMs,
                    fields = mapOf("stage" to "authenticate_self_reg", "procedure" to procedureName),
                )
            }
            unretained?.let { session ->
                withContext(NonCancellable) {
                    runCatching { admission.revoke(session) }
                }
            }
        }
    }

    private suspend fun authorizePairedDevice(
        context: RpcAuthorizationContext,
        expectedProcedure: String,
    ): Boolean {
        val mark = TimeSource.Monotonic.markNow()
        return try {
            currentCoroutineContext().ensureActive()
            if (isEffectivelyRetired() ||
                !isRemoteSignInAllowed() ||
                context.procedureName != expectedProcedure ||
                context.procedureVersion != 1 ||
                context.scope.resource != RESOURCE
            ) {
                revokeMatchingScope(context.scope.session)
                return false
            }
            val entry = gate.withLock {
                activeScopes.firstOrNull { it.scope.session === context.scope.session }
            } ?: return false
            val valid = entry.procedureName == expectedProcedure &&
                context.scope === entry.scope &&
                context.originalPhysicalSession === entry.physical &&
                context.physicalSession === entry.physical &&
                context.peer == entry.physical.peer &&
                entry.physical.isConnected &&
                entry.peer.isCurrent() &&
                entry.scope.session.isActive
            if (!valid) {
                revokeMatchingScope(entry.scope.session)
            } else if (context.operation == RpcAuthorizationOperation.Receipt ||
                context.operation == RpcAuthorizationOperation.Cancel ||
                context.operation == RpcAuthorizationOperation.Failure
            ) {
                // Terminal SDK reply delivery/cancellation observed; once the handler has finished,
                // this one-shot scope can be reclaimed immediately instead of waiting 2s (#901).
                gate.withLock { entry.receiptObserved = true }
            }
            val elapsedMs = mark.elapsedNow().inWholeMilliseconds
            if (elapsedMs >= 200L) {
                PosDiag.warn(
                    component = "rpc.master.ingress",
                    event = "slow_stage",
                    latencyMs = elapsedMs,
                    fields = mapOf(
                        "stage" to "authorize_paired_device",
                        "procedure" to expectedProcedure,
                        "operation" to context.operation.name,
                        "valid" to valid.toString(),
                    ),
                )
            }
            valid
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            PosDiag.warn(
                component = "LocalRpcSelfReg",
                event = "authorize_failed",
                fields = mapOf("procedure" to expectedProcedure),
                error = failure,
            )
            false
        }
    }

    private suspend fun revokeMatchingScope(session: RpcApplicationSession) {
        val target = gate.withLock {
            activeScopes.firstOrNull { it.scope.session === session }
        } ?: return
        withContext(NonCancellable) {
            val revoked = runCatching { admission.revoke(target.scope.session); true }
                .onFailure {
                    PosDiag.warn("LocalRpcSelfReg", "revoke_matching_failed", error = it)
                }
                .getOrDefault(false)
            if (revoked || !target.scope.session.isActive) {
                gate.withLock { activeScopes.remove(target) }
            }
        }
    }

    /**
     * Claims one-shot handler execution WITHOUT removing or revoking the scope, because P2pKit
     * re-invokes `authorize(Success / ApplicationError)` AFTER the handler returns to transmit
     * the reply over the wire. The short-lived scope is reaped automatically on expiry/disconnect.
     */
    private suspend fun claimHandlerEntry(context: RpcCallContext, expectedProcedure: String): DeviceScopeEntry? {
        val targetSession = context.authorizationScope?.session ?: return null
        val entry = gate.withLock {
            val found = activeScopes.firstOrNull { it.scope.session === targetSession } ?: return@withLock null
            if (found.handled) return@withLock null
            found.handled = true
            found
        } ?: return null
        val valid = !isEffectivelyRetired() &&
            entry.procedureName == expectedProcedure &&
            context.authorizationScope === entry.scope &&
            context.physicalSession === entry.physical &&
            context.peer == entry.physical.peer &&
            entry.physical.isConnected &&
            entry.peer.isCurrent() &&
            entry.scope.session.isActive
        if (!valid) {
            revokeMatchingScope(entry.scope.session)
            return null
        }
        return entry
    }

    private suspend fun markHandlerCompleted(entry: DeviceScopeEntry) {
        withContext(NonCancellable) {
            gate.withLock {
                entry.handledAt = TimeSource.Monotonic.markNow()
            }
        }
    }

    private suspend fun handleBranchInfo(
        context: RpcCallContext,
        request: LocalRpcBranchInfoRequest,
    ): RpcReply<LocalRpcBranchInfoResponse, LocalRpcSelfRegistrationError> {
        val mark = TimeSource.Monotonic.markNow()
        val entry = claimHandlerEntry(context, selfRegistrationBranchInfoProcedure.name)
            ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        return try {
            currentCoroutineContext().ensureActive()
            if (!isRemoteSignInAllowed()) {
                PosDiag.info("LocalRpcSelfReg", "branch_info_blocked_solo_mode")
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            }
            if (!request.validateShape()) return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            val info = withContext(Dispatchers.IO) { handler.branchInfo(entry.peer.deviceId) }
            if (info == null) {
                PosDiag.warn("LocalRpcSelfReg", "branch_info_unavailable", "handler.branchInfo returned null",
                    fields = mapOf("deviceId" to entry.peer.deviceId.value),
                    latencyMs = mark.elapsedNow().inWholeMilliseconds)
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            }
            PosDiag.info("LocalRpcSelfReg", "branch_info_ok", "Served branch info to paired client",
                fields = mapOf("deviceId" to entry.peer.deviceId.value, "branch" to info.branchName),
                latencyMs = mark.elapsedNow().inWholeMilliseconds)
            RpcReply.Success(info)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            PosDiag.warn(
                component = "LocalRpcSelfReg",
                event = "branch_info_handler_failed",
                fields = mapOf("deviceId" to entry.peer.deviceId.value),
                latencyMs = mark.elapsedNow().inWholeMilliseconds,
                error = failure,
            )
            RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        } finally {
            markHandlerCompleted(entry)
        }
    }

    private suspend fun handleSubmit(
        context: RpcCallContext,
        request: LocalRpcSelfRegistrationSubmitRequest,
    ): RpcReply<LocalRpcSelfRegistrationStatusResponse, LocalRpcSelfRegistrationError> {
        val mark = TimeSource.Monotonic.markNow()
        var passwordCopy: CharArray? = null
        var claimedEntry: DeviceScopeEntry? = null
        return try {
            val activeEntry = claimHandlerEntry(context, selfRegistrationSubmitProcedure.name)
                ?: run {
                    PosDiag.warn("LocalRpcSelfReg", "submit_scope_missing", "No active scope in handleSubmit")
                    return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                }
            claimedEntry = activeEntry
            currentCoroutineContext().ensureActive()
            if (!isRemoteSignInAllowed()) {
                PosDiag.info("LocalRpcSelfReg", "submit_blocked_solo_mode", fields = mapOf("requestId" to request.requestId))
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            }
            if (!request.validateShape()) {
                PosDiag.warn("LocalRpcSelfReg", "submit_invalid_shape", "Invalid shape in handleSubmit", mapOf("requestId" to request.requestId))
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            }
            val copied = request.copyPassword()
                ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            passwordCopy = copied
            val requestId = DomainId(request.requestId)
            val response = withContext(Dispatchers.IO) {
                handler.submitRegistration(
                    sourceDeviceId = activeEntry.peer.deviceId,
                    requestId = requestId,
                    displayName = request.displayName,
                    login = request.login,
                    passwordCopy = copied,
                    requestedRole = request.requestedRole,
                    requestedActions = request.requestedActions,
                    sourceDeviceName = request.sourceDeviceName,
                )
            }
            if (response == null) {
                PosDiag.warn("LocalRpcSelfReg", "submit_handler_null", "handler.submitRegistration returned null",
                    fields = mapOf("requestId" to request.requestId, "deviceId" to activeEntry.peer.deviceId.value),
                    latencyMs = mark.elapsedNow().inWholeMilliseconds)
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            }
            PosDiag.info("LocalRpcSelfReg", "submit_ok", "Accepted client self-registration",
                fields = mapOf("requestId" to request.requestId, "status" to response.status, "role" to request.requestedRole, "deviceId" to activeEntry.peer.deviceId.value),
                latencyMs = mark.elapsedNow().inWholeMilliseconds)
            RpcReply.Success(response)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            PosDiag.warn(
                component = "LocalRpcSelfReg",
                event = "submit_handler_failed",
                fields = mapOf("requestId" to request.requestId),
                latencyMs = mark.elapsedNow().inWholeMilliseconds,
                error = failure,
            )
            RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        } finally {
            // Always wipe passwordCopy even if cancelled while dispatching to Dispatchers.IO.
            passwordCopy?.fill('\u0000')
            request.destroy()
            withContext(NonCancellable) {
                claimedEntry?.let { markHandlerCompleted(it) }
                request.awaitCleanup()
                submitRequestCustody.reap()
            }
        }
    }

    private suspend fun handleStatus(
        context: RpcCallContext,
        request: LocalRpcSelfRegistrationStatusRequest,
    ): RpcReply<LocalRpcSelfRegistrationStatusResponse, LocalRpcSelfRegistrationError> {
        val mark = TimeSource.Monotonic.markNow()
        val entry = claimHandlerEntry(context, selfRegistrationStatusProcedure.name)
            ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        return try {
            currentCoroutineContext().ensureActive()
            if (!isRemoteSignInAllowed()) {
                PosDiag.info("LocalRpcSelfReg", "status_blocked_solo_mode", fields = mapOf("requestId" to request.requestId))
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            }
            if (!request.validateShape()) return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            val status = withContext(Dispatchers.IO) {
                handler.queryRegistrationStatus(entry.peer.deviceId, DomainId(request.requestId))
            } ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.NOT_FOUND)
            val elapsedMs = mark.elapsedNow().inWholeMilliseconds
            if (elapsedMs >= 200L) {
                PosDiag.warn("LocalRpcSelfReg", "status_slow", "Slow self-registration status query",
                    fields = mapOf("requestId" to request.requestId, "status" to status.status, "deviceId" to entry.peer.deviceId.value),
                    latencyMs = elapsedMs)
            }
            RpcReply.Success(status)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            PosDiag.warn(
                component = "LocalRpcSelfReg",
                event = "status_handler_failed",
                fields = mapOf("requestId" to request.requestId, "deviceId" to entry.peer.deviceId.value),
                latencyMs = mark.elapsedNow().inWholeMilliseconds,
                error = failure,
            )
            RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        } finally {
            markHandlerCompleted(entry)
        }
    }

    private class RegistrationPeerAdmission(
        private val registration: LocalMasterRpcPeerRegistration,
    ) : SelfRegistrationPeerAdmission {
        override suspend fun admit(
            session: RpcApplicationSession,
            physical: RpcPhysicalSession,
        ): SelfRegistrationAdmittedPeer? {
            val peer = registration.registerAuthenticationExchange(session, physical) ?: return null
            return object : SelfRegistrationAdmittedPeer {
                override val deviceId: DomainId get() = peer.nativePeer.deviceId
                override fun isCurrent(): Boolean = peer.isCurrent()
            }
        }

        override suspend fun revoke(session: RpcApplicationSession) {
            registration.revokeApplicationSession(session)
        }
    }

    private class PinnedTrustedPeerAdmission(
        private val trustedClientsProvider: () -> Set<PeerFingerprint>,
        private val deviceIdForFingerprint: ((PeerFingerprint) -> DomainId?)?,
        private val isRetired: () -> Boolean,
    ) : SelfRegistrationPeerAdmission {
        override suspend fun admit(
            session: RpcApplicationSession,
            physical: RpcPhysicalSession,
        ): SelfRegistrationAdmittedPeer? {
            val fp = physical.peer.fingerprint ?: return null
            if (isRetired() || fp !in trustedClientsProvider()) return null
            // Fail closed: never synthesize a random deviceId when admission mapping is absent.
            val devId = deviceIdForFingerprint?.invoke(fp) ?: return null
            return object : SelfRegistrationAdmittedPeer {
                override val deviceId: DomainId = devId
                override fun isCurrent(): Boolean = !isRetired() && fp in trustedClientsProvider()
            }
        }

        override suspend fun revoke(session: RpcApplicationSession) {
            session.revoke()
        }
    }

    internal companion object {
        private const val PRINCIPAL = "paired-device-self-registration"
        private const val RESOURCE = "pos.registration"
        private const val MAX_ACTIVE_SCOPES = 256
        private const val MAX_CONCURRENT_CALLBACKS = 256
        private const val SCOPE_LIFETIME_SECONDS = 15
        private const val FALLBACK_MAX_ACTIVE_SCOPES = 64
        private const val FALLBACK_SCOPE_LIFETIME_SECONDS = 30
        private val HANDLED_REPLY_GRACE = 2.seconds

        fun forPinnedTrustedPeers(
            trustedClientsProvider: () -> Set<PeerFingerprint>,
            deviceIdForFingerprint: ((PeerFingerprint) -> DomainId?)?,
            handler: LocalRpcSelfRegistrationHandler,
            isRetired: () -> Boolean,
            isRemoteSignInAllowed: () -> Boolean = { true },
        ): LocalRpcMasterSelfRegistrationIngress = LocalRpcMasterSelfRegistrationIngress(
            admission = PinnedTrustedPeerAdmission(trustedClientsProvider, deviceIdForFingerprint, isRetired),
            handler = handler,
            isRetired = isRetired,
            maxActiveScopes = FALLBACK_MAX_ACTIVE_SCOPES,
            scopeLifetimeSeconds = FALLBACK_SCOPE_LIFETIME_SECONDS,
            principal = "pinned-reg",
            isRemoteSignInAllowed = isRemoteSignInAllowed,
        )
    }
}
