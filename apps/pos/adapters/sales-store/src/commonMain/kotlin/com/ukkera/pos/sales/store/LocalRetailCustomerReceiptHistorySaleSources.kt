package com.ukkera.pos.sales.store

import com.ukkera.pos.database.RetainedOriginalV2
import com.ukkera.pos.database.BusinessOriginalProgram
import com.ukkera.pos.database.StockStreamingCommandsV2
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/**
 * Genuine immutable normalized sale and initial Finalize AFTER, selected by native history.
 * Today's remaining entitlement never supplies sold quantities or a receipt instant. Null
 * means this original profile cannot be joined, not proof of an absent sale or non-delivery.
 */
internal suspend fun readRetailCustomerReceiptHistoryOriginal(command: BusinessOriginalProgram,
    saleId: DomainId): LocalRetailCustomerReceiptOriginalSource? {
    val saleKey = LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, saleId)
    val source = command.aggregateSource(saleKey) ?: return null
    val finalized = source.original as? RetainedOriginalV2.Streamed ?: return null
    if (source.row.revision != Revision(1) || source.row.schema != LocalSalesStoreProfile.schema(saleKey.kind) ||
        finalized.evidence.identity.producer.command != StockStreamingCommandsV2.COLLECTION) return null
    val request = LocalCollectionStockCodecV2.decode(finalized.evidence.normalized) as? LocalCollectionStockRequestV2.Finalize
        ?: return null
    check(finalized.evidence.identity.scope == command.scope && request.saleId == saleId &&
        command.earlierOriginal(finalized.evidence.identity.producer.operationId) === finalized)

    // This shared native source reader closes exact SALE/commerce-link/quote/capture origins.
    // It is an immutable source cut, not an entitlement or historical CommandReadView.
    val sale = readReturnCaseHistorySaleSource(command, source)
    check(sale.sale.stored.key == source.row.key && sale.sale.stored.revision == source.row.revision &&
        sale.sale.stored.schema == source.row.schema && sale.sale.stored.payload == source.row.payload &&
        sale.sale.stored.digest == source.row.digest && request.orderId == sale.sale.value.orderId &&
        request.issueId == sale.sale.value.stockIssueId)

    return retailCustomerReceiptOriginalSource(sale, finalized.evidence)
}
