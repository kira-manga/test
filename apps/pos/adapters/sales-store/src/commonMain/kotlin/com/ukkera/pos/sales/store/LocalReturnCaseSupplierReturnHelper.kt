package com.ukkera.pos.sales.store

import com.ukkera.pos.inventory.store.LocalStockProductionAccess
import com.ukkera.pos.sales.ReturnDisposition
import com.ukkera.pos.sales.SalesSnapshotBinding
import com.ukkera.pos.sales.SalesSnapshotCodec
import com.ukkera.pos.sales.SalesSnapshotKind
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Quantity

/** Verified customer-return SUPPLIER_RETURN disposition facts read from persisted sales originals (#22). */
public data class LocalReturnCaseSupplierReturnDispositionV1(
    public val caseId: DomainId,
    public val returnId: DomainId,
    public val saleId: DomainId,
    public val portionId: DomainId,
    public val skuId: DomainId,
    public val quantity: Quantity,
    public val disposition: ReturnDisposition,
)

public suspend fun readReturnCaseSupplierReturnDisposition(
    access: LocalStockProductionAccess,
    caseId: DomainId,
    returnId: DomainId,
): LocalReturnCaseSupplierReturnDispositionV1? {
    val caseRow = access.companionAggregate(LocalReturnCaseProfileV1.key(LocalReturnCaseProfileV1.CASE, caseId)) ?: return null
    requireLocalSalesSource(caseRow.digest == sha256(caseRow.payload.copyBytes()))
    val caseState = decodeLocalSalesSource(caseRow.payload, LocalReturnCaseStateV1.serializer())
    if (caseState.scope.value() != access.scope ||
        caseState.caseId != caseId ||
        caseState.stage != LocalReturnCaseStageV1.ACCEPTED_DISPOSITION_PENDING ||
        caseState.acceptedReturnId != returnId
    ) return null

    val saleId = access.claim(LocalSalesStoreProfile.unique("accepted_return", returnId)) ?: return null
    if (access.claim(LocalSalesStoreProfile.unique("return_claim_source", returnId)) != caseId ||
        access.claim(LocalSalesStoreProfile.unique("claim_acceptance", caseId)) != returnId
    ) return null

    val saleRow = access.companionAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, saleId)) ?: return null
    val entitlementRow = access.companionAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ENTITLEMENT_KIND, saleId)) ?: return null
    val claimRow = access.companionAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_CLAIM_KIND, caseId)) ?: return null
    val returnRow = access.companionAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_KIND, returnId)) ?: return null

    val sale = SalesSnapshotCodec.decodePaidSale(
        saleRow.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
        SalesSnapshotBinding(SalesSnapshotKind.PAID_SALE, access.scope, saleId, saleRow.domainRevision()),
    )
    val entitlement = SalesSnapshotCodec.decodeReceiptEntitlement(
        entitlementRow.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
        SalesSnapshotBinding(SalesSnapshotKind.RECEIPT_ENTITLEMENT, access.scope, saleId, entitlementRow.domainRevision()),
    )
    requireLocalSalesSource(SalesSnapshotCodec.samePaidSale(entitlement.sale, sale))
    val claim = SalesSnapshotCodec.decodeReturnClaim(
        claimRow.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
        SalesSnapshotBinding(SalesSnapshotKind.RETURN_CLAIM, access.scope, caseId, claimRow.domainRevision()),
        entitlement,
    )
    val accepted = SalesSnapshotCodec.decodeAcceptedReturn(
        returnRow.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
        SalesSnapshotBinding(SalesSnapshotKind.ACCEPTED_RETURN, access.scope, returnId, returnRow.domainRevision()),
        entitlement,
        claim,
    )
    val orderRow = access.companionAggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_KIND, sale.orderId)) ?: return null
    val order = SalesSnapshotCodec.decodeOrder(
        orderRow.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
        SalesSnapshotBinding(SalesSnapshotKind.ORDER, access.scope, sale.orderId, orderRow.domainRevision()),
    )
    val skuId = order.stockRequirements.normalizedLines?.singleOrNull { it.portionId == accepted.portionId }?.skuId
        ?: order.stockRequirements.allocations.firstOrNull { it.lineId == accepted.portionId }?.position?.pool?.skuId
        ?: return null
    return LocalReturnCaseSupplierReturnDispositionV1(
        caseId = caseId,
        returnId = returnId,
        saleId = saleId,
        portionId = accepted.portionId,
        skuId = skuId,
        quantity = accepted.quantity,
        disposition = accepted.requestedDisposition,
    )
}
