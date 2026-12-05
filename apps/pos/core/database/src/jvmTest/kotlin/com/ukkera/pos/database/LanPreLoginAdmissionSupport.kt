package com.ukkera.pos.database

import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.rpc.LocalRpcRemoteAuthenticationService
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.store.LocalCashCommandCodec
import com.ukkera.pos.sales.store.LocalCashQueryV1
import com.ukkera.pos.sales.store.LocalCashReadCodec
import com.ukkera.pos.sales.store.LocalCashRequestV1
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind

/** Existing REMP-R01 expectation through the genuine native paired Client before employee sign-in. */
internal object LanPreLoginAdmissionSupport {
    const val ENABLE_PROPERTY = "ukkera.lan.preLoginAdmissionSupporting"
    const val MAPPING_VERSION = "lan-prelogin-admission-supporting-v1.0.0"

    fun enabled(): Boolean = java.lang.Boolean.getBoolean(ENABLE_PROPERTY)

    suspend fun verify(role: String, exchange: LanFixtureExchange, scope: BranchScope, actor: DomainId,
        auth: LocalRpcRemoteAuthenticationService, directory: LocalRpcRemoteDirectoryClient) {
        // Structurally valid access carrier, with a session locator never issued by this Master.
        val bytes = byteArrayOf(0x55, 0x4c, 0x41, 0x31) + ByteArray(48)
        val bearer = try { OpaqueCredential(bytes) } finally { bytes.fill(0) }
        try {
            val credentials = LocalGatewayCredentials(auth.connectionId, bearer)
            val current = auth.current(credentials)
            check(current == LocalSessionViewResult.Denied || current == LocalSessionViewResult.Unavailable)
            val selection = LocalCashReadCodec.request(LocalCashQueryV1.OwnCash)
            refuse {
                check((directory.read(credentials, selection) as? ReadReply.Unavailable)?.reason == ReadFailure.AUTHORIZATION_DENIED)
            }
            refuse {
                val result = directory.snapshot(credentials, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, selection)
                check(result is LocalMasterChangesReplyV1.Unavailable && result.reason == LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            }
            val command = LocalSalesStoreProfile.CASH_COMMAND
            val body = LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureDrawer(DomainId.random(),
                "Synthetic pre-login refusal", Currency.EGP))
            val operation = OperationId.random()
            val request = MutationRequest(operation, command, body)
            val digest = semanticDigest(scope, actor, command, LocalCashCommandCodec.normalize(body))
            refuse {
                check((directory.execute(credentials, request) as? MutationReply.Deferred)?.reason == DeferredReason.AUTHORIZATION_DENIED)
            }
            refuse {
                val identity = OperationIdentity(scope.branchId, operation, actor, command.version, digest.value)
                check((directory.lookup(credentials, identity) as? LookupReply.Deferred)?.reason == DeferredReason.AUTHORIZATION_DENIED)
            }
            exchange.putText("$role.prelogin-refused", "paired-device-current-read-snapshot-execute-lookup-without-employee-authority")
        } finally { bearer.destroy() }
    }

    private suspend fun refuse(block: suspend () -> Unit) {
        try { block() }
        catch (failure: RpcFailure) { check(failure.kind == RpcFailureKind.Unauthorized) }
    }
}
