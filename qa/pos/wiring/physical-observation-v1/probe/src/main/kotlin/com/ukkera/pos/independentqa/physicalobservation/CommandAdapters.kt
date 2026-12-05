package com.ukkera.pos.independentqa.physicalobservation

import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.sales.store.LocalCashRequestV1
import com.ukkera.pos.sales.store.LocalCollectionCommandCodecV3
import com.ukkera.pos.sales.store.LocalCollectionRequestV3
import com.ukkera.pos.sales.store.LocalFinancialJournalProfileV3
import com.ukkera.pos.sales.store.LocalReturnCommandCodecV3
import com.ukkera.pos.sales.store.LocalReturnRequestV3
import com.ukkera.pos.sales.store.LocalSalesCommands
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId

/**
 * Public production request codecs only, NOT a case scheduler or a qualifying bootstrap.
 * No IDs, event evidence, current revisions, money, tender, resolver or policy are invented here.
 * Every input must be supplied from the frozen fixture / independently enacted event / actual
 * authorized read as applicable. The real initiating application must stage the resulting exact
 * bytes/ID before dispatch. This helper itself has no durable staging or native custody.
 */
public object CommandAdapters {
    /** P-OPEN input comes from F-SIMPLE opening_cash, with actual counted evidence and current revisions. */
    public fun opening(operationId: OperationId, request: LocalCashRequestV1.Open,
        actionApprovalId: DomainId? = null): MutationRequest =
        LocalSalesCommands.cash(operationId, request, actionApprovalId)

    /**
     * BLOCKED until genuinely installed V3 + original-session native instruction/capture exist.
     * No V1/V2 RecordOutcome fallback, executor-installed handlers, native allocate/retain call,
     * custom domain verifier, certificate construction or fabricated terminal event is provided.
     */
    public fun collectionV3(operationId: OperationId, request: LocalCollectionRequestV3,
        actionApprovalId: DomainId? = null): MutationRequest =
        MutationRequest(operationId, LocalFinancialJournalProfileV3.COLLECTION_COMMAND,
            LocalCollectionCommandCodecV3.encode(request), actionApprovalId)

    /** Separate actual authorized-supervisor resolution remains a production/policy prerequisite. */
    public fun returnV3(operationId: OperationId, request: LocalReturnRequestV3,
        actionApprovalId: DomainId? = null): MutationRequest =
        MutationRequest(operationId, LocalFinancialJournalProfileV3.RETURN_COMMAND,
            LocalReturnCommandCodecV3.encode(request), actionApprovalId)
}
