package com.ukkera.pos.rpc

import com.ukkera.pos.database.DeferredReason
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesBatchClient
import com.ukkera.pos.database.LocalMasterChangesBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesClient
import com.ukkera.pos.database.LocalMasterChangesFailureV1
import com.ukkera.pos.database.LocalMasterChangesPullBatchClient
import com.ukkera.pos.database.LocalMasterChangesPullBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesPullItemV1
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterClientRpcBridgeV1
import com.ukkera.pos.database.LocalMasterClientResultAcceptance
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.LocalMasterRpcBusinessAccess
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadFailure
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real fixed directory RPC on one retained selected-original Client. The immutable profile
 * selects fixed business routes; the Master independently checks every body and current grant.
 * This is not a full POS or physical capability.
 */
public class LocalRpcRemoteDirectoryClient internal constructor(
    private val owner: LocalRpcOriginalClientOwner,
    internal val authentication: LocalRpcRemoteAuthenticationService,
    public val profile: LocalMasterRpcWorkflowProfile,
) : LocalMasterClientResultAcceptance, LocalMasterChangesClient, LocalMasterChangesBatchClient, LocalMasterChangesPullBatchClient {
    private val descriptor: LocalRpcProfileDescriptor = LocalRpcProfileDescriptor.forProfile(profile)
    public val connectionId: DomainId get() = authentication.connectionId
    private val state = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
    override public val health: StateFlow<LocalMasterEndpointHealth> = state.asStateFlow()
    public fun isCurrent(): Boolean = state.value == LocalMasterEndpointHealth.ACTIVE && owner.directoryClientCurrent(this)
    internal fun deny() { state.value = LocalMasterEndpointHealth.RETIRED }

    /** Separate actual SDK companion loan; this does not install a Host route or native journal. */
    public suspend fun physicalCompanion(): com.ukkera.pos.database.LocalMasterPhysicalRpcClientV1? =
        owner.physicalCompanion(this)

    override public suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier,
        password: CharArray, explicitDeviceMove: Boolean): LocalAuthenticationResult =
        authentication.signIn(connectionId, login, password, explicitDeviceMove)
    override public suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult = authentication.refresh(credentials)
    override public suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult = authentication.current(credentials)
    override public suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = authentication.logout(credentials)

    private suspend fun <T : Any> exchangeOrUnavailable(
        credentials: LocalGatewayCredentials,
        access: LocalMasterRpcBusinessAccess?,
        unavailable: () -> T,
        busy: () -> T,
        call: suspend (LocalMasterClientRpcBridgeV1, LocalGatewayCredentials, DomainId) -> T,
    ): T {
        currentCoroutineContext().ensureActive()
        return try {
            owner.directoryExchange(this, credentials, access, unavailable, busy, call)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rpcFailure: RpcFailure) {
            throw rpcFailure
        } catch (retired: IllegalStateException) {
            currentCoroutineContext().ensureActive()
            val msg = retired.message.orEmpty()
            val isClientRetired = msg.contains("closed", ignoreCase = true) ||
                msg.contains("retired", ignoreCase = true)
            if (!isClientRetired) throw retired
            PosDiag.warn(
                component = "rpc.client.directory",
                event = "exchange_unavailable",
                fields = mapOf("profile" to profile.name),
                error = retired,
            )
            unavailable()
        }
    }

    override public suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply {
        currentCoroutineContext().ensureActive()
        // An unsupported key cannot escape a closed workflow adapter. This is a
        // capability check, not authorization: the Master still validates the complete request.
        if (!descriptor.acceptsQuery(request.query))
            return ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
        return exchangeOrUnavailable(credentials, LocalMasterRpcBusinessAccess.Read(request, profile),
            { ReadReply.Unavailable(ReadFailure.STORAGE_UNCERTAIN) },
            { ReadReply.Unavailable(ReadFailure.SERVICE_BUSY) }) { bridge, actual, actor -> bridge.read(actual, request, actor) }
    }

    override public suspend fun snapshot(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?): LocalMasterChangesReplyV1 {
        currentCoroutineContext().ensureActive()
        if (profile != this.profile) return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        if (!descriptor.acceptsQuery(selection.query))
            return LocalMasterChangesReplyV1.Unavailable(LocalRpcProfileDescriptor.rejectedChangesQueryFailure(selection.query))
        return exchangeOrUnavailable(credentials, LocalMasterRpcBusinessAccess.Read(selection, profile),
            { LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN) },
            { LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.SERVICE_BUSY) }) { bridge, actual, actor ->
            bridge.snapshot(actual, selection, expectedCut, actor)
        }
    }

    override public suspend fun pull(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest, cursor: LocalMasterChangeCursorV1): LocalMasterChangesReplyV1 {
        currentCoroutineContext().ensureActive()
        if (profile != this.profile) return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        if (!descriptor.acceptsQuery(selection.query))
            return LocalMasterChangesReplyV1.Unavailable(LocalRpcProfileDescriptor.rejectedChangesQueryFailure(selection.query))
        return exchangeOrUnavailable(credentials, LocalMasterRpcBusinessAccess.Read(selection, profile),
            { LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN) },
            { LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.SERVICE_BUSY) }) { bridge, actual, actor ->
            bridge.pull(actual, selection, cursor, actor)
        }
    }

    override public suspend fun snapshotBatch(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>): LocalMasterChangesBatchReplyV1 {
        currentCoroutineContext().ensureActive()
        if (profile != this.profile || !descriptor.supportsBatchChanges)
            return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        val count = selections.size
        if (count !in 1..32)
            return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        // Capture the bounded list before the owned worker's identity probe can suspend.
        // ReadRequest and StoredBytes are immutable; a later caller list edit is not this call.
        val captured = List(count) { selections[it] }
        if (captured.sumOf { it.payload.size.toLong() } > 65_536)
            return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        captured.firstOrNull { !descriptor.acceptsQuery(it.query) }?.let { rejected ->
            return LocalMasterChangesBatchReplyV1.Unavailable(LocalRpcProfileDescriptor.rejectedChangesQueryFailure(rejected.query))
        }
        return exchangeOrUnavailable(credentials, LocalMasterRpcBusinessAccess.Read(captured.first(), profile),
            { LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN) },
            { LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.SERVICE_BUSY) }) { bridge, actual, actor ->
            bridge.snapshotBatch(actual, captured, actor)
        }
    }

    override public suspend fun pullBatch(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
        items: List<LocalMasterChangesPullItemV1>): LocalMasterChangesPullBatchReplyV1 {
        currentCoroutineContext().ensureActive()
        if (profile != this.profile || !descriptor.supportsBatchChanges)
            return LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
        val count = items.size
        if (count !in 1..32)
            return LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        val captured = List(count) { items[it] }
        if (captured.sumOf { it.selection.payload.size.toLong() } > 65_536)
            return LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.MALFORMED_REQUEST)
        captured.firstOrNull { !descriptor.acceptsQuery(it.selection.query) }?.let { rejected ->
            return LocalMasterChangesPullBatchReplyV1.Unavailable(LocalRpcProfileDescriptor.rejectedChangesQueryFailure(rejected.selection.query))
        }
        return exchangeOrUnavailable(credentials, LocalMasterRpcBusinessAccess.Read(captured.first().selection, profile),
            { LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN) },
            { LocalMasterChangesPullBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.SERVICE_BUSY) }) { bridge, actual, actor ->
            bridge.pullBatch(actual, captured, actor)
        }
    }

    override public suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
        executeOriginal(credentials, request, null)

    override public suspend fun executeAccepting(credentials: LocalGatewayCredentials, request: MutationRequest,
        accept: suspend (MutationReply.Recorded) -> Unit): MutationReply {
        val caller = currentCoroutineContext()
        return executeOriginal(credentials, request) { recorded ->
            // The retained owner worker outlives abandoned delivery; it cannot make a
            // cancelled caller's persistence promise on that worker's lifetime alone.
            caller.ensureActive()
            accept(recorded)
            caller.ensureActive()
        }
    }

    private suspend fun executeOriginal(credentials: LocalGatewayCredentials, request: MutationRequest,
        accept: (suspend (MutationReply.Recorded) -> Unit)?): MutationReply {
        currentCoroutineContext().ensureActive()
        if (!descriptor.acceptsCommand(request.command))
            return MutationReply.Deferred(request.operationId, DeferredReason.UNKNOWN_COMMAND)
        return exchangeOrUnavailable(credentials, LocalMasterRpcBusinessAccess.Execute(request, profile),
            { MutationReply.Deferred(request.operationId, DeferredReason.STORAGE_UNCERTAIN) },
            { MutationReply.Deferred(request.operationId, DeferredReason.SERVICE_BUSY) }) { bridge, actual, actor -> bridge.execute(actual, request, actor, accept) }
    }

    override public suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
        lookupOriginal(credentials, identity, null)

    override public suspend fun lookupAccepting(credentials: LocalGatewayCredentials, identity: OperationIdentity,
        accept: suspend (MutationReply.Recorded) -> Unit): LookupReply {
        val caller = currentCoroutineContext()
        return lookupOriginal(credentials, identity) { recorded ->
            caller.ensureActive()
            accept(recorded)
            caller.ensureActive()
        }
    }

    private suspend fun lookupOriginal(credentials: LocalGatewayCredentials, identity: OperationIdentity,
        accept: (suspend (MutationReply.Recorded) -> Unit)?): LookupReply = exchangeOrUnavailable(credentials, LocalMasterRpcBusinessAccess.Lookup(identity, profile),
            { LookupReply.Deferred(identity.operationId, DeferredReason.STORAGE_UNCERTAIN) },
            { LookupReply.Deferred(identity.operationId, DeferredReason.SERVICE_BUSY) }) { bridge, actual, actor -> bridge.lookup(actual, identity, actor, accept) }

    override fun toString(): String = "LocalRpcRemoteDirectoryClient([REDACTED])"
}

/** Source compatibility; supplier callers still use the single profile-fixed directory implementation. */
public typealias LocalRpcRemoteSupplierClient = LocalRpcRemoteDirectoryClient
