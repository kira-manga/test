package com.ukkera.pos.inventory

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Instant

public data class InterBranchDispatchPosting internal constructor(
    public val dispatch: InterBranchTransferDispatch,
    public val sourcePositionAfter: StockPosition,
    public val valuation: InventoryPoolDelta,
)

public data class InterBranchReceiptPosting internal constructor(
    public val stateAfter: InterBranchTransferState,
    public val destinationPositionAfter: StockPosition?,
    public val valuation: InventoryPoolDelta?,
)

/**
 * Exact stock plans for the source and destination's separate writer transactions. The
 * caller supplies the complete current pool/position cut, including reservation membership
 * and lot/serial authority. These values are proposals until the local writer commits.
 */
public object InterBranchTransferPosting {
    public fun dispatch(
        route: InterBranchTransferRoute,
        source: InterBranchTransferMaster,
        transferId: DomainId,
        operationId: OperationId,
        destinationWarehouseId: DomainId,
        selected: InventoryPositionAvailability,
        pool: InventoryPoolProjection,
        expectedPoolRevision: Revision,
        quantity: Quantity,
        now: UtcInstant,
    ): InterBranchDispatchPosting {
        val position = selected.position
        guard(source == route.source && position.key.pool.scope == source.inventoryScope() &&
            position.key.pool == pool.key, InventoryFailure.WRONG_SCOPE, "Wrong dispatch pool or writer")
        requireRevision(pool.revision, expectedPoolRevision)
        positive(quantity)
        requireSameUnit(position.onHand, quantity)
        requireSameUnit(pool.onHand, quantity)
        guard(position.isSellableAt(now.value.toEpochMilliseconds()), InventoryFailure.UNSAFE_STOCK, "Dispatch stock is not sellable")
        guard(position.onHand <= pool.onHand, InventoryFailure.INVALID_STATE, "Position exceeds its valuation pool")
        guard(selected.held <= position.onHand && quantity <= position.onHand - selected.held,
            InventoryFailure.INSUFFICIENT_STOCK, "Dispatch would consume reserved or unavailable stock")
        val delta = InventoryValuationProjection.issue(pool, quantity)
        val original = InterBranchTransferDispatch(transferId, operationId, route, pool.key.warehouseId,
            destinationWarehouseId, pool.key.skuId, position.key.lotId, position.key.serialId, position.serialRegistrationId,
            position.expiresAtEpochMillis?.let { UtcInstant(Instant.fromEpochMilliseconds(it)) }, quantity, -delta.value)
        return InterBranchDispatchPosting(original, position.copy(onHand = position.onHand - quantity), delta)
    }

    public fun receive(
        state: InterBranchTransferState,
        destination: InterBranchTransferMaster,
        receipt: InterBranchTransferReceipt,
        currentPosition: StockPosition?,
        currentPool: InventoryPoolProjection?,
        now: UtcInstant,
    ): InterBranchReceiptPosting {
        val after = state.applyReceipt(destination, receipt)
        if (receipt.accepted.scaled == 0L) return InterBranchReceiptPosting(after, null, null)
        val dispatch = state.dispatch
        val poolKey = StockPoolKey(destination.inventoryScope(), dispatch.skuId, dispatch.destinationWarehouseId)
        val positionKey = StockPositionKey(poolKey, dispatch.lotId, serialId = dispatch.serialId)
        val expiry = dispatch.expiresAt?.value?.toEpochMilliseconds()
        val oldPosition = currentPosition ?: StockPosition(positionKey, zeroLike(receipt.accepted),
            expiresAtEpochMillis = expiry, serialRegistrationId = dispatch.serialRegistrationId)
        guard(oldPosition.key == positionKey && oldPosition.expiresAtEpochMillis == expiry &&
            oldPosition.serialRegistrationId == dispatch.serialRegistrationId,
            InventoryFailure.INVALID_ORIGINAL_ALLOCATION, "Destination position does not match the dispatch")
        guard(oldPosition.isSellableAt(now.value.toEpochMilliseconds()),
            InventoryFailure.UNSAFE_STOCK, "Receipt cannot release recalled, expired or unsafe stock")
        guard(dispatch.serialId == null || oldPosition.onHand.scaled == 0L,
            InventoryFailure.DUPLICATE_SOURCE, "Serial already in destination stock")
        val oldPool = currentPool ?: InventoryPoolProjection(poolKey, Revision(1), zeroLike(receipt.accepted),
            dispatch.carryingValue.copy(minor = 0), 0)
        guard(oldPool.key == poolKey, InventoryFailure.WRONG_SCOPE, "Receipt pool is not at the destination")
        requireSameUnit(oldPosition.onHand, oldPool.onHand)
        guard(oldPosition.onHand <= oldPool.onHand, InventoryFailure.INVALID_STATE, "Position exceeds its valuation pool")
        val delta = InventoryValuationProjection.receive(oldPool, receipt.accepted, receipt.acceptedValue)
        return InterBranchReceiptPosting(after, oldPosition.copy(onHand = oldPosition.onHand + receipt.accepted), delta)
    }

    private fun InterBranchTransferMaster.inventoryScope(): InventoryScope = InventoryScope(companyId, branchId)
}
