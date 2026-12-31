package com.ukkera.pos.database

import dev.p2pkit.rpc.RpcProcedure

/** Separate financial workflow routes using the existing exact carriers and call lifetime.
 * These names select a closed profile, not a grant. Capture-only routes remain unchanged. */
public object LocalMasterInvoiceMatchingRpcProtocolV1 {
    public val READ: RpcProcedure<LocalMasterRpcReadRequestV1, LocalMasterRpcReadResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessReadProcedure("pos.invoice-matching.read")
    public val EXECUTE: RpcProcedure<LocalMasterRpcExecuteRequestV1, LocalMasterRpcExecuteResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessExecuteProcedure("pos.invoice-matching.execute")
    public val LOOKUP: RpcProcedure<LocalMasterRpcLookupRequestV1, LocalMasterRpcLookupResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessLookupProcedure("pos.invoice-matching.lookup")
}
