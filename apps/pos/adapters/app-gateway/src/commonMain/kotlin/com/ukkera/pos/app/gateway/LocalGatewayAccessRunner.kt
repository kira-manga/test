package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.database.LocalMasterClient
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.types.Currency
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Maps a session observation reply to its current view or throws the matching [GatewayFailure]. */
internal fun LocalSessionViewResult.requireView(): LocalSessionView = when (this) {
    is LocalSessionViewResult.Current -> view
    LocalSessionViewResult.Denied -> throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
    LocalSessionViewResult.Busy -> throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
    LocalSessionViewResult.Unavailable -> throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
    LocalSessionViewResult.StorageUncertain -> throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
}

/**
 * Unified `withAccess` / `currentAccess` / `withLease` runner shared across workflow, setup-closure,
 * physical-payment, and company-publication gateways. Consistently invalidates cached session views
 * on authority/transport failures and maps `RpcFailureKind.Unauthorized` to [LocalServiceProblem.DENIED].
 */
internal class LocalGatewayAccessRunner(
    private val endpoint: LocalMasterClient,
    private val owner: LocalClientIdentity,
    private val credentials: LocalWorkflowCredentialSource,
    private val installed: LocalWorkflowInstallation,
    private val actionApprovalsBound: Boolean = false,
    private val retainForReceipt: (suspend (GatewayAccess, StoredClientIntentV1, MutationReply.Recorded) -> Unit)? = null,
    private val remotePhysicalInstallation: LocalWorkflowInstallation? = null,
    private val branchCurrency: Currency = Currency.EGP,
) {
    suspend fun observeView(lease: LocalWorkflowCredentialLease): LocalSessionView {
        currentCoroutineContext().ensureActive()
        if (!lease.isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
        val current = lease.observeSession(endpoint)
        currentCoroutineContext().ensureActive()
        if (!lease.isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
        val view = current.requireView()
        requireOwner(lease, view)
        return view
    }

    suspend fun currentAccess(lease: LocalWorkflowCredentialLease): GatewayAccess =
        buildAccess(lease, observeView(lease))

    suspend fun <T> withCurrentView(
        lease: LocalWorkflowCredentialLease,
        view: LocalSessionView,
        body: suspend (GatewayAccess) -> T,
    ): T {
        currentCoroutineContext().ensureActive()
        requireOwner(lease, view)
        val access = buildAccess(lease, view)
        val result = executeBody(lease, view, acquired = null, access = access, body = body)
        access.checkCurrent()
        return result
    }

    suspend fun <T> withLease(
        lease: LocalWorkflowCredentialLease,
        body: suspend (GatewayAccess) -> T,
    ): T = withCurrentView(lease, observeView(lease), body)

    suspend fun <T> withAccess(
        useAcquiredCurrent: (suspend (LocalWorkflowCredentialLease) -> LocalSessionViewResult.Current?)? = null,
        useTakeAcquired: Boolean = false,
        body: suspend (GatewayAccess) -> T,
    ): T {
        currentCoroutineContext().ensureActive()
        val lease = credentials.acquire() ?: throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
        try {
            if (!lease.isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
            val acquired = if (useAcquiredCurrent != null) {
                useAcquiredCurrent(lease)
            } else if (useTakeAcquired) {
                lease.takeAcquiredCurrent(endpoint)
            } else {
                null
            }
            val current = acquired ?: lease.observeSession(endpoint)
            currentCoroutineContext().ensureActive()
            if (!lease.isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
            val view = current.requireView()
            requireOwner(lease, view)
            val access = buildAccess(lease, view)
            val result = executeBody(lease, view, acquired = acquired, access = access, body = body)
            if (acquired != null && result is LocalOperationResult.Unresolved &&
                result.problem == LocalServiceProblem.DENIED
            ) {
                lease.invalidateCachedView()
                when (lease.observeSession(endpoint)) {
                    LocalSessionViewResult.Denied -> throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
                    LocalSessionViewResult.Busy -> throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
                    else -> Unit
                }
            }
            access.checkCurrent()
            return result
        } finally {
            lease.destroy()
        }
    }

    private fun requireOwner(lease: LocalWorkflowCredentialLease, view: LocalSessionView) {
        if (!lease.isCurrent() || view.actorId != owner.actorId || view.scope != owner.scope ||
            view.deviceId != owner.deviceId
        ) {
            throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
        }
    }

    private fun buildAccess(lease: LocalWorkflowCredentialLease, view: LocalSessionView): GatewayAccess =
        GatewayAccess(
            endpoint = endpoint,
            lease = lease,
            view = view,
            installed = installed,
            actionApprovalsBound = actionApprovalsBound,
            retainForReceipt = retainForReceipt,
            remotePhysicalInstallation = remotePhysicalInstallation,
            branchCurrency = branchCurrency,
        )

    private suspend fun <T> executeBody(
        lease: LocalWorkflowCredentialLease,
        view: LocalSessionView,
        acquired: LocalSessionViewResult.Current?,
        access: GatewayAccess,
        body: suspend (GatewayAccess) -> T,
    ): T = try {
        body(access)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: GatewayFailure) {
        if (failure.problem in INVALIDATING_PROBLEMS) {
            lease.invalidateCachedView()
        }
        if (acquired != null && failure.problem in REOBSERVE_PROBLEMS) {
            reobserveAfterAcquiredFailure(lease, view, isRpcUnauthorized = false, throwOnBusy = true)
        }
        throw failure
    } catch (failure: Exception) {
        val isRpcUnauthorized = failure is RpcFailure && failure.kind == RpcFailureKind.Unauthorized
        lease.invalidateCachedView()
        if (acquired != null) {
            reobserveAfterAcquiredFailure(lease, view, isRpcUnauthorized = isRpcUnauthorized, throwOnBusy = isRpcUnauthorized)
        } else if (isRpcUnauthorized) {
            throw GatewayFailure(LocalServiceProblem.DENIED)
        }
        throw failure
    }

    private suspend fun reobserveAfterAcquiredFailure(
        lease: LocalWorkflowCredentialLease,
        view: LocalSessionView,
        isRpcUnauthorized: Boolean,
        throwOnBusy: Boolean,
    ) {
        when (val fresh = lease.observeSession(endpoint)) {
            LocalSessionViewResult.Denied -> throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
            is LocalSessionViewResult.Current -> {
                if (fresh.view.policy.revision != view.policy.revision ||
                    fresh.view.generation != view.generation
                ) {
                    throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
                }
                if (isRpcUnauthorized) {
                    throw GatewayFailure(LocalServiceProblem.DENIED)
                }
            }
            LocalSessionViewResult.Busy -> {
                if (throwOnBusy) throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
            }
            else -> Unit
        }
    }

    private companion object {
        private val INVALIDATING_PROBLEMS: Set<LocalServiceProblem> = setOf(
            LocalServiceProblem.DENIED,
            LocalServiceProblem.SESSION_ENDED,
            LocalServiceProblem.UNAVAILABLE,
            LocalServiceProblem.STORAGE_UNCERTAIN,
            LocalServiceProblem.READ_RESTART_REQUIRED,
        )
        private val REOBSERVE_PROBLEMS: Set<LocalServiceProblem> = setOf(
            LocalServiceProblem.DENIED,
            LocalServiceProblem.STORAGE_UNCERTAIN,
            LocalServiceProblem.UNAVAILABLE,
            LocalServiceProblem.READ_RESTART_REQUIRED,
        )
    }
}
