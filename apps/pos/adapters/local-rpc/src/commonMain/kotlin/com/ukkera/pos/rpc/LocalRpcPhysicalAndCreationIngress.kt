package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterClientRpcErrorV1
import com.ukkera.pos.database.LocalMasterEmployeeCreationRpcProtocolV1
import com.ukkera.pos.database.LocalMasterPhysicalRpcBodyV1
import com.ukkera.pos.database.LocalMasterPhysicalRpcDelivery
import com.ukkera.pos.database.LocalMasterPhysicalRpcProtocolV1
import com.ukkera.pos.database.LocalMasterPhysicalRpcRequestV1
import com.ukkera.pos.database.LocalMasterPhysicalRpcResponseV1
import com.ukkera.pos.database.LocalMasterRpcEmployeeCreationRequestV1
import com.ukkera.pos.database.LocalMasterRpcEmployeeCreationResponseV1
import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthenticationContext
import dev.p2pkit.rpc.RpcAuthorizationContext
import dev.p2pkit.rpc.RpcAuthorizationOperation
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcCallContext
import dev.p2pkit.rpc.RpcReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Handles interactive physical-action RPC calls and per-request employee-creation RPC calls
 * on behalf of [LocalRpcMasterSessionIngress], sharing the same session registry and callback gates.
 */
internal class LocalRpcPhysicalAndCreationIngress(
    private val registration: LocalMasterRpcPeerRegistration,
    private val sessionRegistry: LocalRpcSessionRegistry,
    private val businessRequestCustody: LocalRpcBusinessRequestCustody,
    private val withAuthenticationAdmission: suspend (RpcAuthenticationContext, suspend () -> RpcAuthorizationScope?) -> RpcAuthorizationScope?,
    private val authenticateScopedSession: suspend (
        context: RpcAuthenticationContext,
        request: LocalRpcCurrentIdentityRequest,
        resource: String,
        businessBearerDigest: PayloadDigest?,
        creation: Boolean,
        physicalInteractive: Boolean,
        physicalContinuation: Boolean,
    ) -> RpcAuthorizationScope?,
) {
    private val physicalCalls = LocalRpcPhysicalCallScopes()
    private val physicalReplies = LocalRpcPhysicalReplyRetention<LocalMasterPhysicalRpcDelivery>()

    suspend fun removeRevoked(session: RpcApplicationSession) {
        physicalCalls.removeRevoked(session)
        physicalReplies.removeRevoked(session)
    }

    suspend fun removeAllRevoked() {
        physicalCalls.removeAllRevoked()
        physicalReplies.removeAllRevoked()
    }

    suspend fun authenticateCreation(
        context: RpcAuthenticationContext,
        request: LocalMasterRpcEmployeeCreationRequestV1,
    ): RpcAuthorizationScope? {
        if (!request.claimForCallback()) return null
        return sessionRegistry.withCallback({ null }, cleanup = {
            request.destroy(); request.awaitCleanup(); businessRequestCustody.reap()
        }) {
            val temporary = LocalRpcCurrentIdentityRequest(request.useBearer { it.copyOf() })
            try {
                withAuthenticationAdmission(context) {
                    authenticateScopedSession(context, temporary, CREATION_RESOURCE, request.useBearer(::sha256), true, false, false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                PosDiag.warn("rpc.master.creation", "authenticate_creation_failed", error = failure)
                null
            } finally { temporary.destroy() }
        }
    }

    /** Identity/resource admission only. Complete physical action authorization and native
     * preparation remain inside the genuine protected endpoint for each protocol stage. */
    suspend fun authenticatePhysical(
        context: RpcAuthenticationContext,
        request: LocalMasterPhysicalRpcRequestV1,
    ): RpcAuthorizationScope? {
        if (!request.claimForCallback()) return null
        return sessionRegistry.withCallback({ null }, cleanup = {
            request.destroy(); request.awaitCleanup(); businessRequestCustody.reap()
        }) {
            withAuthenticationAdmission(context, admission@{
                val temporary = LocalRpcCurrentIdentityRequest(request.useBearer { it.copyOf() })
                try {
                    val base = authenticateScopedSession(
                        context, temporary, PHYSICAL_RESOURCE, request.useBearer(::sha256),
                        false, true, request.body !is LocalMasterPhysicalRpcBodyV1.Begin,
                    ) ?: return@admission null
                    val entry = sessionRegistry.findFirst {
                        it.physicalInteractive && it.scope.session === base.session && it.physical === context.physicalSession
                    } ?: return@admission null
                    val call = physicalCalls.admit(base.session, request.bindingDigest)
                        ?: return@admission null
                    // The protected exact resource check above has settled. This is immutable
                    // request DATA only; Invoke/Execute/disclosure perform their current checks.
                    entry.binding.retainedOperationScope(context, base, call.resource)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    currentCoroutineContext().ensureActive()
                    PosDiag.warn("rpc.master.physical", "authenticate_physical_failed", error = failure)
                    null
                } finally { temporary.destroy() }
            })
        }
    }

    suspend fun authorizePhysical(context: RpcAuthorizationContext): Boolean = sessionRegistry.withCallback({ false }) {
        try {
            if (sessionRegistry.isRetired() || context.procedureName != LocalMasterPhysicalRpcProtocolV1.INTERACTIVE.name ||
                context.procedureVersion != LocalMasterPhysicalRpcProtocolV1.INTERACTIVE.version
            ) return@withCallback false
            val entry = sessionRegistry.findFirst {
                it.physicalInteractive && it.scope.session === context.scope.session
            } ?: return@withCallback false
            val call = physicalCalls.capture(entry.scope.session, context.scope.resource) ?: return@withCallback false
            val credentials = entry.binding.retainedCredentialsForProtectedOriginalCheck(context) ?: return@withCallback false
            try {
                val allowed = registration.physicalInteractiveSessionCurrent(credentials, entry.peer, entry.scope.session)
                currentCoroutineContext().ensureActive()
                if (!allowed || sessionRegistry.isRetired() || !entry.peer.isCurrent() || !physicalCalls.current(entry.scope.session, call)) {
                    return@withCallback false
                }
                // A cached or duplicate physical response stays tied to this exact SDK request,
                // never whichever later same-body poll most recently reached the handler.
                if (context.operation == RpcAuthorizationOperation.Success || context.operation == RpcAuthorizationOperation.Duplicate) {
                    val delivery = physicalReplies.capture(entry.scope.session, context.requestId, call) ?: return@withCallback false
                    if (!delivery.current()) return@withCallback false
                }
                !sessionRegistry.isRetired() && entry.peer.isCurrent() && physicalCalls.current(entry.scope.session, call)
            } finally { credentials.bearer.destroy() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            PosDiag.warn("rpc.master.physical", "authorize_physical_failed", error = failure)
            false
        }
    }

    suspend fun physicalInteractive(
        context: RpcCallContext,
        request: LocalMasterPhysicalRpcRequestV1,
    ): RpcReply<LocalMasterPhysicalRpcResponseV1, LocalMasterClientRpcErrorV1> {
        if (!request.claimForCallback()) return unavailable()
        return sessionRegistry.withCallback({ unavailable() }, cleanup = {
            request.destroy(); request.awaitCleanup(); businessRequestCustody.reap()
        }) {
            try {
                val entry = sessionRegistry.findFirst {
                    it.physicalInteractive && it.scope.session === context.authorizationScope?.session
                } ?: return@withCallback unavailable()
                val resource = context.authorizationScope?.resource ?: return@withCallback unavailable()
                val call = physicalCalls.capture(entry.scope.session, resource) ?: return@withCallback unavailable()
                if (call.binding != request.bindingDigest || entry.businessBearerDigest != request.useBearer(::sha256) ||
                    !entry.peer.isCurrent()
                ) return@withCallback unavailable()
                val replySlot = physicalReplies.reserve(entry.scope.session, context.requestId, call) ?: return@withCallback unavailable()
                val credentials = entry.binding.retainedCredentialsForProtectedOriginalCheck(context) ?: return@withCallback unavailable()
                try {
                    val delivery = registration.physicalInteractive(credentials, request.body, entry.peer, entry.scope.session)
                        ?: return@withCallback unavailable()
                    if (!physicalReplies.retain(entry.scope.session, replySlot, delivery)) return@withCallback unavailable()
                    currentCoroutineContext().ensureActive()
                    if (sessionRegistry.isRetired() || !entry.peer.isCurrent() ||
                        !physicalCalls.current(entry.scope.session, call) || !delivery.current()
                    ) unavailable() else RpcReply.Success(delivery.response)
                } finally { credentials.bearer.destroy() }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                PosDiag.warn("rpc.master.physical", "physical_interactive_failed", error = failure)
                unavailable()
            }
        }
    }

    /** Transport currentness only. The Master creation service authorizes ADMINISTER per call. */
    suspend fun authorizeCreation(context: RpcAuthorizationContext): Boolean = sessionRegistry.withCallback({ false }) {
        try {
            if (sessionRegistry.isRetired()) return@withCallback false
            val entry = sessionRegistry.findFirst { it.scope.session === context.scope.session } ?: return@withCallback false
            if (!entry.creation || context.procedureName != LocalMasterEmployeeCreationRpcProtocolV1.PROCEDURE.name ||
                context.procedureVersion != LocalMasterEmployeeCreationRpcProtocolV1.PROCEDURE.version ||
                context.scope.resource != CREATION_RESOURCE || !entry.peer.isCurrent()
            ) return@withCallback false
            val credentials = entry.binding.currentOriginalCredentials(context) ?: return@withCallback false
            try {
                val allowed = currentInteractive(credentials, entry) && registration.employeeCreationService() != null
                currentCoroutineContext().ensureActive()
                allowed && !sessionRegistry.isRetired() && entry.peer.isCurrent() && entry.scope.session.isActive
            } finally { credentials.bearer.destroy() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            PosDiag.warn("rpc.master.creation", "authorize_creation_failed", error = failure)
            false
        }
    }

    suspend fun employeeCreation(
        context: RpcCallContext,
        request: LocalMasterRpcEmployeeCreationRequestV1,
    ): RpcReply<LocalMasterRpcEmployeeCreationResponseV1, LocalMasterClientRpcErrorV1> {
        if (!request.claimForCallback()) return unavailable()
        return sessionRegistry.withCallback({ unavailable() }, cleanup = {
            request.destroy(); request.awaitCleanup(); businessRequestCustody.reap()
        }) {
            try {
                val entry = sessionRegistry.findFirst(requireActive = true) {
                    it.scope.session === context.authorizationScope?.session
                } ?: return@withCallback unavailable()
                if (!entry.creation || context.authorizationScope?.resource != CREATION_RESOURCE ||
                    entry.businessBearerDigest != request.useBearer(::sha256) || !entry.peer.isCurrent()
                ) return@withCallback unavailable()
                val principal = entry.binding.originalIdentityFor(entry.scope) ?: return@withCallback unavailable()
                val credentials = entry.binding.currentOriginalCredentials(context) ?: return@withCallback unavailable()
                try {
                    val service = registration.employeeCreationService()
                    if (service == null || !currentInteractive(credentials, entry)) return@withCallback unavailable()
                    val response = LocalMasterEmployeeCreationRpcProtocolV1.dispatch(service, credentials, request, principal.actorId)
                    currentCoroutineContext().ensureActive()
                    // A committed creation is never rolled back; a stale output stays undisclosed
                    // and remains recoverable by its durable original through Lookup.
                    if (sessionRegistry.isRetired() || !entry.peer.isCurrent() || !entry.scope.session.isActive ||
                        !currentInteractive(credentials, entry)
                    ) return@withCallback unavailable()
                    RpcReply.Success(response)
                } finally { credentials.bearer.destroy() }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                PosDiag.warn("rpc.master.creation", "employee_creation_failed", error = failure)
                unavailable()
            }
        }
    }

    private suspend fun currentInteractive(credentials: LocalGatewayCredentials, entry: LocalRpcSessionEntry): Boolean {
        val principal = registration.principals.authenticateLocal(credentials) ?: return false
        return principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            principal.sessionId == entry.sessionId && principal.scope == entry.peer.nativePeer.scope &&
            principal.deviceId == entry.peer.nativePeer.deviceId
    }

    private fun <R> unavailable(): RpcReply<R, LocalMasterClientRpcErrorV1> =
        RpcReply.ApplicationError(LocalMasterClientRpcErrorV1.UNAVAILABLE)

    companion object {
        private const val CREATION_RESOURCE = "pos.employee-creation"
        private const val PHYSICAL_RESOURCE = "pos.physical.interactive"
    }
}
