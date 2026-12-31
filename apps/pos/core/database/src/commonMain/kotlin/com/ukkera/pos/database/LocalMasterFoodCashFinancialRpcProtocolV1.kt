package com.ukkera.pos.database

import dev.p2pkit.rpc.RpcProcedure

/** Closed FOOD financial continuation using the existing exact carriers and call lifetime.
 * These names grant no authority and supply no native physical capability. */
public object LocalMasterFoodCashFinancialRpcProtocolV1 {
    public val READ: RpcProcedure<LocalMasterRpcReadRequestV1, LocalMasterRpcReadResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessReadProcedure("pos.food-cash-financial.read")
    public val EXECUTE: RpcProcedure<LocalMasterRpcExecuteRequestV1, LocalMasterRpcExecuteResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessExecuteProcedure("pos.food-cash-financial.execute")
    public val LOOKUP: RpcProcedure<LocalMasterRpcLookupRequestV1, LocalMasterRpcLookupResponseV1, LocalMasterClientRpcErrorV1> =
        localMasterBusinessLookupProcedure("pos.food-cash-financial.lookup")
}
