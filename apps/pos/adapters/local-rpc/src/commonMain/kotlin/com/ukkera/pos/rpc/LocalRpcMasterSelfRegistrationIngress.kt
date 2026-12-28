package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcRegisteredPeer
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.DomainId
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Host-side mTLS RPC ingress for paired-client employee self-registration:
 * - `pos.registration.branch-info` v1
 * - `pos.registration.submit` v1
 * - `pos.registration.status` v1
 *
 * Security & availability invariants:
 * - Every call requires a verified mTLS paired physical session admitted by [registration].
 * - `sourceDeviceId` is ALWAYS derived from `peer.nativePeer.deviceId`, never from wire data.
 * - Scopes stay active across P2pKit's post-handler `authorize(Success / ApplicationError)` reply
 *   phase (never revoked inside the handler `finally`), while `handled` enforces one-shot execution
 *   and `reapExpired()` / `closeOwned()` revoke scopes once expired, disconnected, or retired.
 * - `unretained = session` is assigned BEFORE `registerAuthenticationExchange` so failed
 *   registration can never leak a `LocalMasterRpcSessionFence` slot.
 * - Submit request passwords are tracked by [submitRequestCustody] and wiped in `finally`.
 */
internal class LocalRpcMasterSelfRegistrationIngress(
    private val registration: LocalMasterRpcPeerRegistration,
    private val handler: LocalRpcSelfRegistrationHandler,
    private val isRetired: () -> Boolean,
) {
    private class DeviceScopeEntry(
        val physical: RpcPhysicalSession,
        val procedureName: String,
        val peer: LocalMasterRpcRegisteredPeer,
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
    private val callbackSlots = Semaphore(MAX_CONCURRENT_CALLBACKS)
    private val activeScopes = mutableListOf<DeviceScopeEntry>()
    private val submitRequestCustody = LocalRpcBusinessRequestCustody(isRetired)
    private var inFlightCallbacks: Int = 0
    private var drained: CompletableDeferred<Unit>? = null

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
                withCallback({ RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE) }) {
                    handleSubmit(context, request)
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

    private suspend fun <T> withCallback(onRetired: () -> T, body: suspend () -> T): T {
        var acquired = false
        var admitted = false
        return try {
            acquired = callbackSlots.tryAcquire()
            if (!acquired) return onRetired()
            admitted = gate.withLock {
                if (isRetired()) false else {
                    inFlightCallbacks++
                    true
                }
            }
            if (!admitted) return onRetired()
            body()
        } finally {
            withContext(NonCancellable) {
                if (admitted) {
                    val completeDrained = gate.withLock {
                        inFlightCallbacks--
                        if (inFlightCallbacks == 0) drained else null
                    }
                    completeDrained?.complete(Unit)
                }
                if (acquired) callbackSlots.release()
            }
        }
    }

    fun deny() {
        submitRequestCustody.deny()
    }

    suspend fun reapExpired() {
        val stale = gate.withLock {
            activeScopes.filter { it.isReclaimable() }
        }
        if (stale.isNotEmpty()) {
            withContext(NonCancellable) {
                for (entry in stale) {
                    val revoked = runCatching { registration.revokeApplicationSession(entry.scope.session); true }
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
        submitRequestCustody.reap()
    }

    suspend fun closeOwned() = withContext(NonCancellable) {
        deny()
        val waitDrained = gate.withLock {
            if (inFlightCallbacks == 0) null
            else drained ?: CompletableDeferred<Unit>().also { drained = it }
        }
        waitDrained?.await()
        val sessions = gate.withLock {
            val all = activeScopes.map { it.scope.session }
            activeScopes.clear()
            all
        }
        sessions.forEach { session ->
            runCatching { registration.revokeApplicationSession(session) }
                .onFailure {
                    PosDiag.warn("LocalRpcSelfReg", "close_revoke_failed", "Failed revoking self-reg scope on close", error = it)
                }
        }
        submitRequestCustody.destroyAfterDrain()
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
            if (isRetired() || context.peer != context.physicalSession.peer) {
                PosDiag.warn("LocalRpcSelfReg", "auth_rejected_retired_or_peer", "procedure=$procedureName retired=${isRetired()}")
                return null
            }
            val fingerprint = context.peer.fingerprint ?: run {
                PosDiag.warn("LocalRpcSelfReg", "auth_rejected_no_fingerprint", "procedure=$procedureName")
                return null
            }
            val session = RpcApplicationSession(
                fingerprint,
                PRINCIPAL,
                "$callKey:${DomainId.random().value}",
                SCOPE_LIFETIME_SECONDS.seconds,
            )
            // Assign BEFORE registerAuthenticationExchange so any failure revokes the fence slot cleanly.
            unretained = session
            val peer = try {
                registration.registerAuthenticationExchange(session, context.physicalSession)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.warn("LocalRpcSelfReg", "auth_register_exchange_failed", "procedure=$procedureName", error = failure)
                null
            } ?: run {
                PosDiag.warn("LocalRpcSelfReg", "auth_peer_not_registered", "procedure=$procedureName")
                return null
            }
            if (isRetired() || !peer.isCurrent() || !session.isActive) {
                PosDiag.warn("LocalRpcSelfReg", "auth_peer_inactive", "procedure=$procedureName")
                return null
            }
            val scope = RpcAuthorizationScope(session, RESOURCE)
            val staleSessions = mutableListOf<RpcApplicationSession>()
            val published = gate.withLock {
                val stale = activeScopes.filter { it.isReclaimable() }
                if (stale.isNotEmpty()) {
                    activeScopes.removeAll(stale.toSet())
                    stale.forEach { staleSessions += it.scope.session }
                }
                if (isRetired() || activeScopes.size >= MAX_ACTIVE_SCOPES) {
                    false
                } else {
                    activeScopes += DeviceScopeEntry(context.physicalSession, procedureName, peer, scope)
                    true
                }
            }
            if (staleSessions.isNotEmpty()) {
                withContext(NonCancellable) {
                    staleSessions.forEach { runCatching { registration.revokeApplicationSession(it) } }
                }
            }
            if (!published) {
                PosDiag.warn("LocalRpcSelfReg", "auth_scope_capacity_full", "procedure=$procedureName max=$MAX_ACTIVE_SCOPES")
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
                    runCatching { registration.revokeApplicationSession(session) }
                }
            }
        }
    }

    private suspend fun authorizePairedDevice(
        context: RpcAuthorizationContext,
        expectedProcedure: String,
    ): Boolean {
        val mark = kotlin.time.TimeSource.Monotonic.markNow()
        currentCoroutineContext().ensureActive()
        if (isRetired() ||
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
        return valid
    }

    private suspend fun revokeMatchingScope(session: RpcApplicationSession) {
        val removed = gate.withLock {
            val idx = activeScopes.indexOfFirst { it.scope.session === session }
            if (idx >= 0) activeScopes.removeAt(idx) else null
        }
        if (removed != null) {
            withContext(NonCancellable) {
                runCatching { registration.revokeApplicationSession(removed.scope.session) }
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
        val valid = !isRetired() &&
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
            if (!request.validateShape()) return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            val info = withContext(Dispatchers.IO) { handler.branchInfo(entry.peer.nativePeer.deviceId) }
            if (info == null) {
                PosDiag.warn("LocalRpcSelfReg", "branch_info_unavailable", "handler.branchInfo returned null",
                    fields = mapOf("deviceId" to entry.peer.nativePeer.deviceId.value),
                    latencyMs = mark.elapsedNow().inWholeMilliseconds)
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            }
            PosDiag.info("LocalRpcSelfReg", "branch_info_ok", "Served branch info to paired client",
                fields = mapOf("deviceId" to entry.peer.nativePeer.deviceId.value, "branch" to info.branchName),
                latencyMs = mark.elapsedNow().inWholeMilliseconds)
            RpcReply.Success(info)
        } finally {
            markHandlerCompleted(entry)
        }
    }

    private suspend fun handleSubmit(
        context: RpcCallContext,
        request: LocalRpcSelfRegistrationSubmitRequest,
    ): RpcReply<LocalRpcSelfRegistrationStatusResponse, LocalRpcSelfRegistrationError> {
        if (!request.claimForCallback()) {
            request.destroy()
            withContext(NonCancellable) {
                context.authorizationScope?.session?.let { revokeMatchingScope(it) }
            }
            PosDiag.warn("LocalRpcSelfReg", "submit_claim_failed", "Failed to claim submit request in handler")
            return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        }
        val mark = TimeSource.Monotonic.markNow()
        var passwordCopy: CharArray? = null
        var claimedEntry: DeviceScopeEntry? = null
        try {
            val activeEntry = claimHandlerEntry(context, selfRegistrationSubmitProcedure.name)
                ?: run {
                    PosDiag.warn("LocalRpcSelfReg", "submit_scope_missing", "No active scope in handleSubmit")
                    return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                }
            claimedEntry = activeEntry
            currentCoroutineContext().ensureActive()
            if (!request.validateShape()) {
                PosDiag.warn("LocalRpcSelfReg", "submit_invalid_shape", "Invalid shape in handleSubmit", mapOf("requestId" to request.requestId))
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            }
            passwordCopy = request.copyPassword()
                ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            val requestId = DomainId(request.requestId)
            val handedOff = passwordCopy
            passwordCopy = null // ownership transfers to handler
            val response = withContext(Dispatchers.IO) {
                handler.submitRegistration(
                    sourceDeviceId = activeEntry.peer.nativePeer.deviceId,
                    requestId = requestId,
                    displayName = request.displayName,
                    login = request.login,
                    passwordCopy = handedOff,
                    requestedRole = request.requestedRole,
                    requestedActions = request.requestedActions,
                    sourceDeviceName = request.sourceDeviceName,
                )
            }
            if (response == null) {
                PosDiag.warn("LocalRpcSelfReg", "submit_handler_null", "handler.submitRegistration returned null",
                    fields = mapOf("requestId" to request.requestId, "deviceId" to activeEntry.peer.nativePeer.deviceId.value),
                    latencyMs = mark.elapsedNow().inWholeMilliseconds)
                return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            }
            PosDiag.info("LocalRpcSelfReg", "submit_ok", "Accepted client self-registration",
                fields = mapOf("requestId" to request.requestId, "status" to response.status, "role" to request.requestedRole, "deviceId" to activeEntry.peer.nativePeer.deviceId.value),
                latencyMs = mark.elapsedNow().inWholeMilliseconds)
            return RpcReply.Success(response)
        } finally {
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
            if (!request.validateShape()) return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            val status = withContext(Dispatchers.IO) {
                handler.queryRegistrationStatus(entry.peer.nativePeer.deviceId, DomainId(request.requestId))
            } ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.NOT_FOUND)
            val elapsedMs = mark.elapsedNow().inWholeMilliseconds
            if (elapsedMs >= 200L) {
                PosDiag.warn("LocalRpcSelfReg", "status_slow", "Slow self-registration status query",
                    fields = mapOf("requestId" to request.requestId, "status" to status.status, "deviceId" to entry.peer.nativePeer.deviceId.value),
                    latencyMs = elapsedMs)
            }
            RpcReply.Success(status)
        } finally {
            markHandlerCompleted(entry)
        }
    }

    private companion object {
        private const val PRINCIPAL = "paired-device-self-registration"
        private const val RESOURCE = "pos.registration"
        private const val MAX_ACTIVE_SCOPES = 256
        private const val MAX_CONCURRENT_CALLBACKS = 256
        private const val SCOPE_LIFETIME_SECONDS = 15
        private val HANDLED_REPLY_GRACE = 2.seconds
    }
}
