package com.ukkera.pos.database

import dev.p2pkit.rpc.RpcProcedure

/**
 * Additive, closed LAN business routes. Reusing the existing carriers preserves their
 * credential/result custody and byte limits; it does not admit a command or grant authority.
 * Each installed typed handler must separately opt in to the LAN_BUSINESS profile and the
 * actual Master checks current access at invocation, commit, recovery and disclosure.
 */
public object LocalMasterLanBusinessRpcProtocolV1 {
    public val READ: RpcProcedure<LocalMasterRpcReadRequestV1, LocalMasterRpcReadResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessReadProcedure("pos.lan-business.read")
    public val EXECUTE: RpcProcedure<LocalMasterRpcExecuteRequestV1, LocalMasterRpcExecuteResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessExecuteProcedure("pos.lan-business.execute")
    public val LOOKUP: RpcProcedure<LocalMasterRpcLookupRequestV1, LocalMasterRpcLookupResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessLookupProcedure("pos.lan-business.lookup")
}
