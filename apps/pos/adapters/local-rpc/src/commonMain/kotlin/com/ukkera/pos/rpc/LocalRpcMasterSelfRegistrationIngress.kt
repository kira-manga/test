package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcRegisteredPeer
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthenticationContext
import dev.p2pkit.rpc.RpcAuthorizationContext
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcCallContext
import dev.p2pkit.rpc.RpcHostConfiguration
import dev.p2pkit.rpc.RpcPhysicalSession
import dev.p2pkit.rpc.RpcReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

/**
 * Host-side mTLS RPC ingress for paired-client employee self-registration:
 * - `pos.registration.branch_info` v1
 * - `pos.registration.submit` v1
 * - `pos.registration.status` v1
 *
 * Security & availability invariants:
 * - Every call requires a verified mTLS paired physical session admitted by [registration].
 * - `sourceDeviceId` is ALWAYS derived from `peer.nativePeer.deviceId`, never from wire data.
 * - Every admitted [RpcApplicationSession] is revoked in `LocalMasterRpcSessionFence` as soon as
 *   its call finishes, is refused, expires, or the Host shuts down (preventing 128-slot exhaustion).
 * - Submit request passwords are tracked by [submitRequestCustody] and wiped in `finally` on both
 *   claimed handler completion and unclaimed/refused/timed-out authorization paths.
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
    )

    private val gate = Mutex()
    private val activeScopes = mutableListOf<DeviceScopeEntry>()
    private val submitRequestCustody = LocalRpcBusinessRequestCustody(isRetired)

    fun install(configuration: RpcHostConfiguration) {
        configuration.registerScopedWithPhysicalSession(
            selfRegistrationBranchInfoProcedure,
            authenticate = { context, request ->
                if (!request.validateShape()) null
                else authenticatePairedDevice(context, selfRegistrationBranchInfoProcedure.name, "branch_info")
            },
            authorize = { context -> authorizePairedDevice(context, selfRegistrationBranchInfoProcedure.name) },
            handler = { context, request -> handleBranchInfo(context, request) },
        )
        configuration.registerScopedWithPhysicalSession(
            selfRegistrationSubmitProcedureWithCustody(submitRequestCustody),
            authenticate = { context, request ->
                request.claimForCallback()
                try {
                    if (!request.validateShape()) null
                    else authenticatePairedDevice(context, selfRegistrationSubmitProcedure.name, "submit:${request.requestId}")
                } finally {
                    // Authenticate phase never retains passwords; execution receives its own decoded copy.
                    request.destroy()
                }
            },
            authorize = { context -> authorizePairedDevice(context, selfRegistrationSubmitProcedure.name) },
            handler = { context, request -> handleSubmit(context, request) },
        )
        configuration.registerScopedWithPhysicalSession(
            selfRegistrationStatusProcedure,
            authenticate = { context, request ->
                if (!request.validateShape()) null
                else authenticatePairedDevice(context, selfRegistrationStatusProcedure.name, "status:${request.requestId}")
            },
            authorize = { context -> authorizePairedDevice(context, selfRegistrationStatusProcedure.name) },
            handler = { context, request -> handleStatus(context, request) },
        )
    }

    fun deny() {
        submitRequestCustody.deny()
    }

    suspend fun reapExpired() {
        val expiredSessions = gate.withLock {
            val stale = activeScopes.filter { !it.scope.session.isActive || !it.peer.isCurrent() }
            if (stale.isNotEmpty()) activeScopes.removeAll(stale.toSet())
            stale.map { it.scope.session }
        }
        withContext(NonCancellable) {
            expiredSessions.forEach { session ->
                runCatching { registration.revokeApplicationSession(session) }
            }
        }
        submitRequestCustody.reap()
    }

    suspend fun closeOwned() = withContext(NonCancellable) {
        deny()
        val sessions = gate.withLock {
            val all = activeScopes.map { it.scope.session }
            activeScopes.clear()
            all
        }
        sessions.forEach { session ->
            runCatching { registration.revokeApplicationSession(session) }
        }
        submitRequestCustody.destroyAfterDrain()
    }

    private suspend fun authenticatePairedDevice(
        context: RpcAuthenticationContext,
        procedureName: String,
        callKey: String,
    ): RpcAuthorizationScope? {
        var unretained: RpcApplicationSession? = null
        try {
            currentCoroutineContext().ensureActive()
            if (isRetired() || context.peer != context.physicalSession.peer) return null
            val fingerprint = context.peer.fingerprint ?: return null
            val session = RpcApplicationSession(
                fingerprint,
                PRINCIPAL,
                "$callKey:${DomainId.random().value}",
                SCOPE_LIFETIME_SECONDS.seconds,
            )
            val peer = try {
                registration.registerAuthenticationExchange(session, context.physicalSession)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            } ?: return null
            unretained = session
            if (isRetired() || !peer.isCurrent() || !session.isActive) return null
            val scope = RpcAuthorizationScope(session, RESOURCE)
            val staleSessions = mutableListOf<RpcApplicationSession>()
            val published = gate.withLock {
                val stale = activeScopes.filter { !it.scope.session.isActive || !it.peer.isCurrent() }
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
            if (!published) return null
            unretained = null
            return scope
        } finally {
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
            entry.peer.isCurrent() &&
            entry.scope.session.isActive
        if (!valid) {
            revokeMatchingScope(entry.scope.session)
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

    private suspend fun consumeEntry(context: RpcCallContext, expectedProcedure: String): DeviceScopeEntry? {
        val targetSession = context.authorizationScope?.session ?: return null
        val entry = gate.withLock {
            val idx = activeScopes.indexOfFirst { it.scope.session === targetSession }
            if (idx >= 0) activeScopes.removeAt(idx) else null
        } ?: return null
        val valid = !isRetired() &&
            entry.procedureName == expectedProcedure &&
            context.authorizationScope === entry.scope &&
            context.physicalSession === entry.physical &&
            context.peer == entry.physical.peer &&
            entry.peer.isCurrent()
        if (!valid) {
            withContext(NonCancellable) {
                runCatching { registration.revokeApplicationSession(entry.scope.session) }
            }
            return null
        }
        return entry
    }

    private suspend fun handleBranchInfo(
        context: RpcCallContext,
        request: LocalRpcBranchInfoRequest,
    ): RpcReply<LocalRpcBranchInfoResponse, LocalRpcSelfRegistrationError> {
        val entry = consumeEntry(context, selfRegistrationBranchInfoProcedure.name)
            ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        return try {
            currentCoroutineContext().ensureActive()
            if (!request.validateShape()) return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            val info = handler.branchInfo(entry.peer.nativePeer.deviceId)
                ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            RpcReply.Success(info)
        } finally {
            withContext(NonCancellable) {
                runCatching { registration.revokeApplicationSession(entry.scope.session) }
            }
        }
    }

    private suspend fun handleSubmit(
        context: RpcCallContext,
        request: LocalRpcSelfRegistrationSubmitRequest,
    ): RpcReply<LocalRpcSelfRegistrationStatusResponse, LocalRpcSelfRegistrationError> {
        if (!request.claimForCallback()) {
            request.destroy()
            context.authorizationScope?.session?.let { revokeMatchingScope(it) }
            return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        }
        var passwordCopy: CharArray? = null
        var entry: DeviceScopeEntry? = null
        try {
            entry = consumeEntry(context, selfRegistrationSubmitProcedure.name)
            val activeEntry = entry ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            currentCoroutineContext().ensureActive()
            if (!request.validateShape()) return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            passwordCopy = request.copyPassword()
                ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            val requestId = DomainId(request.requestId)
            val handedOff = passwordCopy
            passwordCopy = null // ownership transfers to handler
            val response = handler.submitRegistration(
                sourceDeviceId = activeEntry.peer.nativePeer.deviceId,
                requestId = requestId,
                displayName = request.displayName,
                login = request.login,
                passwordCopy = handedOff,
                requestedRole = request.requestedRole,
                requestedActions = request.requestedActions,
                sourceDeviceName = request.sourceDeviceName,
            ) ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
            return RpcReply.Success(response)
        } finally {
            passwordCopy?.fill('\u0000')
            request.destroy()
            entry?.let { consumed ->
                withContext(NonCancellable) {
                    runCatching { registration.revokeApplicationSession(consumed.scope.session) }
                }
            }
        }
    }

    private suspend fun handleStatus(
        context: RpcCallContext,
        request: LocalRpcSelfRegistrationStatusRequest,
    ): RpcReply<LocalRpcSelfRegistrationStatusResponse, LocalRpcSelfRegistrationError> {
        val entry = consumeEntry(context, selfRegistrationStatusProcedure.name)
            ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
        return try {
            currentCoroutineContext().ensureActive()
            if (!request.validateShape()) return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
            val status = handler.queryRegistrationStatus(entry.peer.nativePeer.deviceId, DomainId(request.requestId))
                ?: return RpcReply.ApplicationError(LocalRpcSelfRegistrationError.NOT_FOUND)
            RpcReply.Success(status)
        } finally {
            withContext(NonCancellable) {
                runCatching { registration.revokeApplicationSession(entry.scope.session) }
            }
        }
    }

    private companion object {
        private const val PRINCIPAL = "paired-device-self-registration"
        private const val RESOURCE = "pos.registration"
        private const val MAX_ACTIVE_SCOPES = 32
        private const val SCOPE_LIFETIME_SECONDS = 30
    }
}
