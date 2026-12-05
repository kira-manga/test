package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.*

internal const val STOCK_PRODUCTION_EFFECT_V2: String = "local.stock.v2.production"

public enum class LocalStockProductionMovementKind {
    ISSUE_INGREDIENT,
    RELEASE_YIELD,
    SALE_ASSEMBLED,
}

public data class LocalStockProductionCompanionResult(
    public val result: StoredBytes,
    public val companionWrites: List<AggregateChange>,
    public val companionClaims: List<ClaimChange>,
    public val companionResources: Set<RecoveryResourceKey>,
    public val effectId: DomainId,
)

public sealed interface LocalStockProductionPlanOutcome {
    public data class Apply(public val companion: LocalStockProductionCompanionResult) : LocalStockProductionPlanOutcome
    public data class Reject(public val code: String, public val result: StoredBytes) : LocalStockProductionPlanOutcome
}

public data class LocalStockCompanionRow(
    public val key: AggregateKey,
    public val revision: Revision,
    public val schema: String,
    public val payload: StoredBytes,
    public val digest: PayloadDigest,
) {
    public fun domainRevision(): Revision = Revision(revision.value - 1L)
}

public data class LocalStockReceiptLineSnapshotV1(
    public val lineId: DomainId,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val baseQuantity: Quantity,
    public val lotId: DomainId?,
    public val serialId: DomainId?,
    public val disposition: LocalReceiptDisposition,
    public val originalValue: Money?,
)

public data class LocalStockReceiptSnapshotV1(
    public val receiptId: DomainId,
    public val supplierId: DomainId?,
    public val lines: List<LocalStockReceiptLineSnapshotV1>,
)

public data class LocalStockReplacementCreditResult(
    public val serialDocumentWrite: AggregateChange?,
    public val resources: Set<RecoveryResourceKey>,
)

internal interface ProductionStockAccess : StockReceiptAccess {
    val producer: StockProducerWire
    suspend fun companionAggregate(key: AggregateKey): LocalStockCompanionRow?
    suspend fun enforcesStrictReplacementSerialAndSkuScan(skuId: DomainId, serialCode: String?): Boolean = true
    suspend fun enforcesReplacementArrivalAbsence(): Boolean = true
    suspend fun hasPendingBulkOpeningConflict(
        sourceIds: Set<DomainId> = emptySet(),
        serialIds: Set<DomainId> = emptySet(),
        serialCodes: Set<String> = emptySet(),
        skuIds: Set<DomainId> = emptySet(),
    ): Boolean = false
}

/**
 * Atomic warehouse stock debit/credit builder shared identically by live production batch execution,
 * live/cold stock producer verification, and historical refusal verification (#423).
 */
public class LocalStockProductionAccess internal constructor(
    private val access: ProductionStockAccess,
) {
    public val scope: BranchScope get() = access.scope
    public val operationId: OperationId get() = access.operationId
    public val actorId: DomainId get() = access.actorId
    public val now: UtcInstant get() = access.now

    internal val records: LinkedHashMap<AggregateKey, StockRelationalBody> = linkedMapOf()
    internal val claims: LinkedHashMap<ClaimKey, DomainId> = linkedMapOf()
    internal var deadline: UtcInstant? = null
        private set

    private val nowMillis: Long get() = now.value.toEpochMilliseconds()

    public suspend fun isStockActivated(): Boolean {
        val activation = access.normal(LocalStockRelationalProfileV2.activationKey(scope.branchId)) ?: return false
        return activation.body is StockRelationalBody.Activation && stockActivationShape(activation.body)
    }

    public suspend fun companionAggregate(key: AggregateKey): LocalStockCompanionRow? {
        localStockCheck(key.kind !in StockRelationalKindsV2.all)
        return access.companionAggregate(key)
    }

    public suspend fun claim(key: ClaimKey): DomainId? = access.claim(key)

    private suspend fun currentBody(key: AggregateKey): StockRelationalBody? =
        records[key] ?: access.normal(key)?.body

    private fun recordDeadline(expiryMillis: Long?) {
        val instant = expiryMillis?.let { UtcInstant(kotlin.time.Instant.fromEpochMilliseconds(it)) } ?: return
        deadline = deadline?.let { minOf(it, instant) } ?: instant
    }

    /**
     * Debit [quantity] of [skuId] from company-owned sellable RELEASED positions in [warehouseId],
     * deriving the authoritative moving-average cost directly from the warehouse's [InventoryPoolProjection].
     * Never steals reserved stock and never trusts caller-supplied costs.
     */
    public suspend fun debitWarehouseStock(
        skuId: DomainId,
        warehouseId: DomainId,
        quantity: Quantity,
        sourceEventId: DomainId,
        sliceOwnerId: DomainId,
        movement: LocalStockProductionMovementKind,
    ): Money {
        localStockCheck(quantity.scaled > 0L)
        val eventKind = when (movement) {
            LocalStockProductionMovementKind.ISSUE_INGREDIENT -> StockValueEventKind.PRODUCTION_ISSUE
            LocalStockProductionMovementKind.SALE_ASSEMBLED -> StockValueEventKind.PRODUCTION_SALE
            LocalStockProductionMovementKind.RELEASE_YIELD -> inconsistentStock()
        }
        val sourceClaimKey = LocalStockStoreProfile.sourceClaim(sourceEventId)
        localStockCheck(
            sourceClaimKey !in claims && access.claim(sourceClaimKey) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
        if (access.hasPendingBulkOpeningConflict(sourceIds = setOf(sourceEventId), skuIds = setOf(skuId))) {
            throw LocalStockRejected(LocalStockFailure.INSUFFICIENT_STOCK)
        }
        val itemKey = LocalStockRelationalProfileV2.itemKey(skuId)
        val metadata = (currentBody(itemKey) as? StockRelationalBody.Item)
            ?: throw LocalStockRejected(LocalStockFailure.INSUFFICIENT_STOCK)
        localStockCheck(
            access.claim(LocalStockStoreProfile.itemClaim(skuId)) == skuId || claims[LocalStockStoreProfile.itemClaim(skuId)] == skuId,
            LocalStockFailure.STORAGE_INCONSISTENT,
        )
        localStockCheck(
            metadata.unitId == quantity.unitId && metadata.scale == quantity.scale,
            LocalStockFailure.INVALID_UNIT,
        )
        localStockCheck(!metadata.serialized, LocalStockFailure.INVALID_SERIAL)

        val poolKey = StockPoolKey(InventoryScope(scope.companyId, scope.branchId), skuId, warehouseId, StockOwnership.CompanyOwned)
        val candidates = mutableListOf<StockPosition>()
        var persistedPoolQuantity = stockZeroQuantity(quantity)
        access.range(StockQueryV2.Positions(skuId, warehouseId)) { row ->
            val persisted = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
            if (persisted.key.pool == poolKey) {
                localStockCheck(persisted.onHand.unitId == quantity.unitId && persisted.onHand.scale == quantity.scale)
                persistedPoolQuantity += persisted.onHand
            }
            val effective = (currentBody(row.key) as? StockRelationalBody.Position)?.value ?: persisted
            if (effective.key.pool.ownership == StockOwnership.CompanyOwned &&
                effective.key.custody == StockCustody.RELEASED &&
                effective.key.serialId == null &&
                effective.isSellableAt(nowMillis) &&
                effective.onHand.scaled > 0L
            ) {
                candidates += effective
            }
        }

        // Verify lot safety across SKU positions if any candidate is lot-tracked.
        val unsafeLots = mutableSetOf<DomainId>()
        if (candidates.any { it.key.lotId != null }) {
            access.range(StockQueryV2.SkuPositions(skuId)) { row ->
                val pos = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
                val lotId = pos.key.lotId
                if (lotId != null && (pos.safety == StockSafety.RECALLED || pos.safety == StockSafety.EXPIRED ||
                        (pos.expiresAtEpochMillis != null && pos.expiresAtEpochMillis!! <= nowMillis))) {
                    unsafeLots += lotId
                }
            }
        }

        var remaining = quantity
        val selectedMoves = mutableListOf<Pair<StockPosition, Quantity>>()
        for (position in candidates) {
            if (remaining.scaled == 0L) break
            val lotId = position.key.lotId
            if (lotId != null && lotId in unsafeLots) continue
            val posKey = LocalStockRelationalProfileV2.positionKey(position.key)
            var claimed = stockZeroQuantity(position.onHand)
            access.range(StockQueryV2.PositionMembers(posKey.id)) { member ->
                when (val body = member.body) {
                    is StockRelationalBody.Allocation -> {
                        val allocation = body.value
                        localStockCheck(allocation.allocation.position == position.key)
                        val reservation = (access.normal(LocalStockRelationalProfileV2.reservationKey(allocation.reservationId))?.body
                            as? StockRelationalBody.Reservation) ?: inconsistentStock()
                        localStockCheck(
                            access.claim(LocalStockStoreProfile.reservationClaim(reservation.value.id)) == reservation.value.id &&
                                access.claim(LocalStockStoreProfile.allocationClaim(allocation.allocation.allocationId)) == reservation.value.id &&
                                allocation.allocation.allocationId == LocalStockRelationalProfileV2.allocationId(
                                    reservation.allocationSetId, reservation.allocationSetRevision, allocation.allocation.lineId, position.key,
                                ),
                        )
                        if (reservation.value.retainsStockClaim) claimed += allocation.allocation.quantity
                    }
                    is StockRelationalBody.Hold -> localStockCheck(body.value.hold.position == position.key)
                    else -> inconsistentStock()
                }
            }
            val freeScaled = position.onHand.scaled - claimed.scaled
            if (freeScaled <= 0L) continue
            val takeScaled = minOf(remaining.scaled, freeScaled)
            val takeQty = Quantity(quantity.unitId, takeScaled, quantity.scale)
            selectedMoves += position to takeQty
            remaining = Quantity(quantity.unitId, remaining.scaled - takeScaled, quantity.scale)
        }
        localStockCheck(remaining.scaled == 0L, LocalStockFailure.INSUFFICIENT_STOCK)

        val poolAggregateKey = LocalStockRelationalProfileV2.poolKey(poolKey)
        val persistedPool = (access.normal(poolAggregateKey)?.body as? StockRelationalBody.Pool)?.value
        val sourcePool = (currentBody(poolAggregateKey) as? StockRelationalBody.Pool)?.value
            ?: throw LocalStockRejected(LocalStockFailure.INSUFFICIENT_STOCK)
        if (poolAggregateKey !in records) {
            localStockCheck(
                persistedPool != null && persistedPool.key == poolKey && persistedPool.onHand == persistedPoolQuantity,
                LocalStockFailure.STORAGE_INCONSISTENT,
            )
        }
        val valuation = mapProductionInventoryFailure {
            InventoryValuationProjection.issue(sourcePool, quantity)
        }
        val issuedCost = -valuation.value

        val outEvent = StockRelationalBody.ValueEvent(
            poolKey,
            sourceEventId,
            valuation.after.lastEventOrdinal,
            eventKind,
            sourcePool,
            valuation.after,
            -quantity,
            -issuedCost,
            -issuedCost,
            1L,
            null,
        )
        val outEventKey = stockKey(outEvent)
        val outSlice = StockRelationalBody.ValueSlice(
            poolKey,
            sourceEventId,
            outEventKey.id,
            outEvent.ordinal,
            null,
            sliceOwnerId,
            quantity,
            issuedCost,
        )
        val outSliceKey = stockKey(outSlice)
        localStockCheck(
            outEventKey !in records && access.normal(outEventKey) == null &&
                outSliceKey !in records && access.normal(outSliceKey) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )

        records[itemKey] = metadata
        for ((position, takeQty) in selectedMoves) {
            val nextPos = InventoryRelationalPlanner.movement(position, -takeQty)
            records[LocalStockRelationalProfileV2.positionKey(nextPos.key)] = StockRelationalBody.Position(nextPos)
            recordDeadline(position.expiresAtEpochMillis)
        }
        records[poolAggregateKey] = StockRelationalBody.Pool(valuation.after)
        records[outEventKey] = outEvent
        records[outSliceKey] = outSlice
        claims[sourceClaimKey] = sliceOwnerId
        return issuedCost
    }

    /**
     * Credit finished production yield [quantity] with conserved [value] into company-owned
     * RELEASED stock for [skuId] in [warehouseId].
     */
    public suspend fun creditWarehouseStock(
        skuId: DomainId,
        warehouseId: DomainId,
        quantity: Quantity,
        value: Money,
        sourceEventId: DomainId,
        sliceOwnerId: DomainId,
    ) {
        localStockCheck(quantity.scaled > 0L && value.minor >= 0L)
        val sourceClaimKey = LocalStockStoreProfile.sourceClaim(sourceEventId)
        localStockCheck(
            sourceClaimKey !in claims && access.claim(sourceClaimKey) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
        if (access.hasPendingBulkOpeningConflict(sourceIds = setOf(sourceEventId), skuIds = setOf(skuId))) {
            throw LocalStockRejected(LocalStockFailure.UNSAFE_STOCK)
        }
        val itemKey = LocalStockRelationalProfileV2.itemKey(skuId)
        val itemClaimKey = LocalStockStoreProfile.itemClaim(skuId)
        val existingItem = currentBody(itemKey) as? StockRelationalBody.Item
        val metadata = if (existingItem == null) {
            localStockCheck(
                itemClaimKey !in claims && access.claim(itemClaimKey) == null,
                LocalStockFailure.STORAGE_INCONSISTENT,
            )
            claims[itemClaimKey] = skuId
            StockRelationalBody.Item(skuId, quantity.unitId, quantity.scale, serialized = false)
        } else {
            localStockCheck(
                access.claim(itemClaimKey) == skuId || claims[itemClaimKey] == skuId,
                LocalStockFailure.STORAGE_INCONSISTENT,
            )
            localStockCheck(
                existingItem.unitId == quantity.unitId && existingItem.scale == quantity.scale,
                LocalStockFailure.INVALID_UNIT,
            )
            localStockCheck(!existingItem.serialized, LocalStockFailure.INVALID_SERIAL)
            existingItem
        }

        val poolKey = StockPoolKey(InventoryScope(scope.companyId, scope.branchId), skuId, warehouseId, StockOwnership.CompanyOwned)
        val positionKey = StockPositionKey(poolKey, lotId = null, custody = StockCustody.RELEASED, serialId = null)
        val posAggregateKey = LocalStockRelationalProfileV2.positionKey(positionKey)
        val poolAggregateKey = LocalStockRelationalProfileV2.poolKey(poolKey)
        val currentPosition = (currentBody(posAggregateKey) as? StockRelationalBody.Position)?.value
        val persistedPool = (access.normal(poolAggregateKey)?.body as? StockRelationalBody.Pool)?.value
        val currentPool = (currentBody(poolAggregateKey) as? StockRelationalBody.Pool)?.value
        if (poolAggregateKey !in records) {
            var persistedPoolQuantity = stockZeroQuantity(quantity)
            access.range(StockQueryV2.Positions(skuId, warehouseId)) { row ->
                val persisted = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
                if (persisted.key.pool == poolKey) {
                    localStockCheck(persisted.onHand.unitId == quantity.unitId && persisted.onHand.scale == quantity.scale)
                    persistedPoolQuantity += persisted.onHand
                }
            }
            if (persistedPool == null) {
                localStockCheck(persistedPoolQuantity.scaled == 0L, LocalStockFailure.STORAGE_INCONSISTENT)
            } else {
                localStockCheck(
                    persistedPool.key == poolKey && persistedPool.onHand == persistedPoolQuantity,
                    LocalStockFailure.STORAGE_INCONSISTENT,
                )
            }
        }
        val beforePool = currentPool ?: InventoryPoolProjection(
            poolKey,
            Revision(1),
            stockZeroQuantity(quantity),
            value.copy(minor = 0L),
            0,
        )
        val valuation = mapProductionInventoryFailure {
            InventoryValuationProjection.receive(beforePool, quantity, value)
        }
        val nextPosition = StockPosition(
            positionKey,
            (currentPosition?.onHand ?: stockZeroQuantity(quantity)) + quantity,
            currentPosition?.safety ?: StockSafety.CLEAR,
            currentPosition?.expiresAtEpochMillis,
            serialRegistrationId = null,
        )
        localStockCheck(nextPosition.safety == StockSafety.CLEAR, LocalStockFailure.UNSAFE_STOCK)

        val inEvent = StockRelationalBody.ValueEvent(
            poolKey,
            sourceEventId,
            valuation.after.lastEventOrdinal,
            StockValueEventKind.PRODUCTION_YIELD,
            beforePool,
            valuation.after,
            quantity,
            value,
            value,
            1L,
            null,
        )
        val inEventKey = stockKey(inEvent)
        val inSlice = StockRelationalBody.ValueSlice(
            poolKey,
            sourceEventId,
            inEventKey.id,
            inEvent.ordinal,
            null,
            sliceOwnerId,
            quantity,
            value,
        )
        val inSliceKey = stockKey(inSlice)
        localStockCheck(
            inEventKey !in records && access.normal(inEventKey) == null &&
                inSliceKey !in records && access.normal(inSliceKey) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )

        records[itemKey] = metadata
        records[posAggregateKey] = StockRelationalBody.Position(nextPosition)
        records[poolAggregateKey] = StockRelationalBody.Pool(valuation.after)
        records[inEventKey] = inEvent
        records[inSliceKey] = inSlice
        claims[sourceClaimKey] = sliceOwnerId
    }

    /** Decode a persisted goods receipt document from companion storage for supplier-return linkage (#22). */
    public suspend fun readReceiptDocument(receiptId: DomainId): LocalStockReceiptSnapshotV1? {
        val row = companionAggregate(AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, receiptId)) ?: return null
        localStockCheck(row.digest == sha256(row.payload.copyBytes()), LocalStockFailure.STORAGE_INCONSISTENT)
        val stored = stockDecode(row.payload, StockRecordWire.serializer(), LocalStockStoreProfile.MAX_ROW_BYTES)
        localStockCheck(
            stored.scope.restore() == scope &&
                stored.kind == LocalStockStoreProfile.RECEIPT_DOCUMENT &&
                stored.id == receiptId &&
                stored.storageRevision == row.revision,
            LocalStockFailure.STORAGE_INCONSISTENT,
        )
        val receipt = stockBody(stored.body, StockReceiptWire.serializer())
        return LocalStockReceiptSnapshotV1(
            receiptId = receipt.receiptId,
            supplierId = receipt.supplierId,
            lines = receipt.lines.map { line ->
                val req = line.request
                LocalStockReceiptLineSnapshotV1(
                    lineId = req.lineId,
                    skuId = req.skuId,
                    warehouseId = req.warehouseId,
                    baseQuantity = line.baseQuantity,
                    lotId = req.lotId,
                    serialId = req.serialId,
                    disposition = LocalReceiptDisposition.valueOf(req.disposition),
                    originalValue = req.originalValue,
                )
            },
        )
    }

    /**
     * Debit available (non-reserved, non-sold) stock for a supplier return dispatch (PUR-11, #22).
     * - When [supplierOwnershipId] is null: debits company-owned [custody] (RELEASED or QUARANTINE)
     *   and derives authoritative moving-average carrying value from [InventoryPoolProjection].
     * - When [supplierOwnershipId] is non-null: debits supplier-owned REJECTED_HELD custody only,
     *   leaving the company-owned moving-average pool untouched and returning 0 carrying value.
     */
    public suspend fun debitSupplierReturnStock(
        skuId: DomainId,
        warehouseId: DomainId,
        quantity: Quantity,
        custody: StockCustody,
        supplierOwnershipId: DomainId?,
        lotId: DomainId?,
        serialId: DomainId?,
        sourceEventId: DomainId,
        sliceOwnerId: DomainId,
        allowLegacyUnfilteredLotOrSerial: Boolean = false,
    ): Money {
        localStockCheck(quantity.scaled > 0L)
        val expectedOwnership: StockOwnership = if (supplierOwnershipId == null) {
            localStockCheck(custody == StockCustody.RELEASED || custody == StockCustody.QUARANTINE)
            StockOwnership.CompanyOwned
        } else {
            localStockCheck(custody == StockCustody.REJECTED_HELD)
            StockOwnership.SupplierOwned(supplierOwnershipId)
        }
        val sourceClaimKey = LocalStockStoreProfile.sourceClaim(sourceEventId)
        localStockCheck(
            sourceClaimKey !in claims && access.claim(sourceClaimKey) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
        if (access.hasPendingBulkOpeningConflict(
                sourceIds = setOf(sourceEventId),
                skuIds = if (expectedOwnership == StockOwnership.CompanyOwned) setOf(skuId) else emptySet(),
            )
        ) {
            throw LocalStockRejected(LocalStockFailure.INSUFFICIENT_STOCK)
        }
        val itemKey = LocalStockRelationalProfileV2.itemKey(skuId)
        val metadata = (currentBody(itemKey) as? StockRelationalBody.Item)
            ?: throw LocalStockRejected(LocalStockFailure.INSUFFICIENT_STOCK)
        localStockCheck(
            access.claim(LocalStockStoreProfile.itemClaim(skuId)) == skuId || claims[LocalStockStoreProfile.itemClaim(skuId)] == skuId,
            LocalStockFailure.STORAGE_INCONSISTENT,
        )
        localStockCheck(metadata.unitId == quantity.unitId && metadata.scale == quantity.scale, LocalStockFailure.INVALID_UNIT)
        if (metadata.serialized) {
            localStockCheck(serialId != null && quantity.scaled == pow10Stock(quantity.scale), LocalStockFailure.INVALID_SERIAL)
        } else {
            localStockCheck(serialId == null, LocalStockFailure.INVALID_SERIAL)
        }

        val companyPoolKey = StockPoolKey(InventoryScope(scope.companyId, scope.branchId), skuId, warehouseId, StockOwnership.CompanyOwned)
        val candidates = mutableListOf<StockPosition>()
        var persistedCompanyPoolQty = stockZeroQuantity(quantity)
        access.range(StockQueryV2.Positions(skuId, warehouseId)) { row ->
            val persisted = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
            if (persisted.key.pool == companyPoolKey) {
                localStockCheck(persisted.onHand.unitId == quantity.unitId && persisted.onHand.scale == quantity.scale)
                persistedCompanyPoolQty += persisted.onHand
            }
            val effective = (currentBody(row.key) as? StockRelationalBody.Position)?.value ?: persisted
            val lotMatches = (allowLegacyUnfilteredLotOrSerial && lotId == null) || effective.key.lotId == lotId
            val serialMatches = (allowLegacyUnfilteredLotOrSerial && serialId == null) || effective.key.serialId == serialId
            if (effective.key.pool.ownership == expectedOwnership &&
                effective.key.custody == custody &&
                lotMatches &&
                serialMatches &&
                effective.onHand.scaled > 0L
            ) {
                candidates += effective
            }
        }

        var remaining = quantity
        val selectedMoves = mutableListOf<Pair<StockPosition, Quantity>>()
        for (position in candidates) {
            if (remaining.scaled == 0L) break
            val posKey = LocalStockRelationalProfileV2.positionKey(position.key)
            var claimed = stockZeroQuantity(position.onHand)
            access.range(StockQueryV2.PositionMembers(posKey.id)) { member ->
                when (val body = member.body) {
                    is StockRelationalBody.Allocation -> {
                        val allocation = body.value
                        localStockCheck(allocation.allocation.position == position.key)
                        val reservation = (access.normal(LocalStockRelationalProfileV2.reservationKey(allocation.reservationId))?.body
                            as? StockRelationalBody.Reservation) ?: inconsistentStock()
                        localStockCheck(
                            access.claim(LocalStockStoreProfile.reservationClaim(reservation.value.id)) == reservation.value.id &&
                                access.claim(LocalStockStoreProfile.allocationClaim(allocation.allocation.allocationId)) == reservation.value.id &&
                                allocation.allocation.allocationId == LocalStockRelationalProfileV2.allocationId(
                                    reservation.allocationSetId, reservation.allocationSetRevision, allocation.allocation.lineId, position.key,
                                ),
                        )
                        if (reservation.value.retainsStockClaim) claimed += allocation.allocation.quantity
                    }
                    is StockRelationalBody.Hold -> localStockCheck(body.value.hold.position == position.key)
                    else -> inconsistentStock()
                }
            }
            val freeScaled = position.onHand.scaled - claimed.scaled
            if (freeScaled <= 0L) continue
            val takeScaled = minOf(remaining.scaled, freeScaled)
            val takeQty = Quantity(quantity.unitId, takeScaled, quantity.scale)
            selectedMoves += position to takeQty
            remaining = Quantity(quantity.unitId, remaining.scaled - takeScaled, quantity.scale)
        }
        localStockCheck(remaining.scaled == 0L, LocalStockFailure.INSUFFICIENT_STOCK)

        records[itemKey] = metadata
        for ((position, takeQty) in selectedMoves) {
            val nextPos = InventoryRelationalPlanner.movement(position, -takeQty)
            records[LocalStockRelationalProfileV2.positionKey(nextPos.key)] = StockRelationalBody.Position(nextPos)
            recordDeadline(position.expiresAtEpochMillis)
        }
        claims[sourceClaimKey] = sliceOwnerId

        if (supplierOwnershipId != null) {
            // Rejected supplier-owned custody: never touches company-owned valuation pool.
            return Money(Currency.EGP, 0L)
        }

        val poolAggregateKey = LocalStockRelationalProfileV2.poolKey(companyPoolKey)
        val persistedPool = (access.normal(poolAggregateKey)?.body as? StockRelationalBody.Pool)?.value
        val sourcePool = (currentBody(poolAggregateKey) as? StockRelationalBody.Pool)?.value
            ?: throw LocalStockRejected(LocalStockFailure.INSUFFICIENT_STOCK)
        if (poolAggregateKey !in records) {
            localStockCheck(
                persistedPool != null && persistedPool.key == companyPoolKey && persistedPool.onHand == persistedCompanyPoolQty,
                LocalStockFailure.STORAGE_INCONSISTENT,
            )
        }
        val valuation = mapProductionInventoryFailure {
            InventoryValuationProjection.issue(sourcePool, quantity)
        }
        val carryingCost = -valuation.value
        val outEvent = StockRelationalBody.ValueEvent(
            companyPoolKey,
            sourceEventId,
            valuation.after.lastEventOrdinal,
            StockValueEventKind.SUPPLIER_RETURN_OUT,
            sourcePool,
            valuation.after,
            -quantity,
            -carryingCost,
            -carryingCost,
            1L,
            null,
        )
        val outEventKey = stockKey(outEvent)
        val outSlice = StockRelationalBody.ValueSlice(
            companyPoolKey,
            sourceEventId,
            outEventKey.id,
            outEvent.ordinal,
            null,
            sliceOwnerId,
            quantity,
            carryingCost,
        )
        val outSliceKey = stockKey(outSlice)
        localStockCheck(
            outEventKey !in records && access.normal(outEventKey) == null &&
                outSliceKey !in records && access.normal(outSliceKey) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
        records[poolAggregateKey] = StockRelationalBody.Pool(valuation.after)
        records[outEventKey] = outEvent
        records[outSliceKey] = outSlice
        return carryingCost
    }

    /**
     * Post ONE inspected replacement receipt after a supplier-return dispatch (PUR-12, #22)
     * with explicit free (value == 0) or charged (value > 0) terms into [custody] (RELEASED or QUARANTINE).
     * On live intake and post-#539 replay, enforces ordinary receiving's unpriced-arrival guards,
     * serial-origin, serial/code claims, and cross-warehouse uniqueness authority, returning the
     * `SERIAL_ORIGIN` companion write and arrival custody recovery resources. Genuine pre-#539
     * retained originals verify strictly against their original contract.
     */
    public suspend fun creditReplacementStock(
        skuId: DomainId,
        warehouseId: DomainId,
        quantity: Quantity,
        value: Money,
        custody: StockCustody,
        lotId: DomainId?,
        serialId: DomainId?,
        serialCode: String? = null,
        serialRegistration: LocalStockSerialRegistration? = null,
        expiresAt: UtcInstant? = null,
        enforceSkuTrackingAndExpiry: Boolean = true,
        sourceEventId: DomainId,
        sliceOwnerId: DomainId,
    ): LocalStockReplacementCreditResult {
        localStockCheck(quantity.scaled > 0L && value.minor >= 0L)
        localStockCheck(custody == StockCustody.RELEASED || custody == StockCustody.QUARANTINE)
        val expiresAtMillis = expiresAt?.value?.toEpochMilliseconds()
        if (enforceSkuTrackingAndExpiry) {
            localStockCheck(expiresAtMillis == null || expiresAtMillis >= 0L, LocalStockFailure.INVALID_LOT)
            localStockCheck(custody != StockCustody.RELEASED || expiresAt == null || now < expiresAt, LocalStockFailure.UNSAFE_STOCK)
            if (custody == StockCustody.RELEASED && expiresAtMillis != null) {
                recordDeadline(expiresAtMillis)
            }
        }
        val sourceClaimKey = LocalStockStoreProfile.sourceClaim(sourceEventId)
        localStockCheck(
            sourceClaimKey !in claims && access.claim(sourceClaimKey) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
        if (access.hasPendingBulkOpeningConflict(
                sourceIds = setOf(sourceEventId),
                serialIds = setOfNotNull(serialId),
                serialCodes = setOfNotNull(serialCode),
                skuIds = setOf(skuId),
            )
        ) {
            throw LocalStockRejected(LocalStockFailure.UNSAFE_STOCK)
        }
        val itemKey = LocalStockRelationalProfileV2.itemKey(skuId)
        val itemClaimKey = LocalStockStoreProfile.itemClaim(skuId)
        val existingItem = currentBody(itemKey) as? StockRelationalBody.Item
        val serialized = serialId != null
        val metadata = if (existingItem == null) {
            localStockCheck(
                itemClaimKey !in claims && access.claim(itemClaimKey) == null,
                LocalStockFailure.STORAGE_INCONSISTENT,
            )
            claims[itemClaimKey] = skuId
            StockRelationalBody.Item(skuId, quantity.unitId, quantity.scale, serialized = serialized)
        } else {
            localStockCheck(
                access.claim(itemClaimKey) == skuId || claims[itemClaimKey] == skuId,
                LocalStockFailure.STORAGE_INCONSISTENT,
            )
            localStockCheck(existingItem.unitId == quantity.unitId && existingItem.scale == quantity.scale, LocalStockFailure.INVALID_UNIT)
            localStockCheck(existingItem.serialized == serialized, LocalStockFailure.INVALID_SERIAL)
            existingItem
        }
        val strictReplacement = access.enforcesStrictReplacementSerialAndSkuScan(skuId, serialCode)
        if (serialized) {
            localStockCheck(quantity.scaled == pow10Stock(quantity.scale), LocalStockFailure.INVALID_SERIAL)
            if (strictReplacement) {
                val id = checkNotNull(serialId)
                val code = serialCode ?: throw LocalStockRejected(LocalStockFailure.INVALID_SERIAL)
                requireStockSerialCode(code)
                serialRegistration?.let { requireSerialRegistration(it, scope, id, skuId, code, now) }
                localStockCheck(
                    custody != StockCustody.RELEASED || serialRegistration != null,
                    LocalStockFailure.SERIAL_REGISTRATION_REQUIRED,
                )
            } else {
                localStockCheck(serialCode == null && serialRegistration == null, LocalStockFailure.INVALID_SERIAL)
            }
        } else {
            localStockCheck(serialCode == null && serialRegistration == null, LocalStockFailure.INVALID_SERIAL)
        }

        // Enforce unpriced-arrival custody absence (source, line, serial ID, serial code, lot)
        // identically to ordinary receiving on live intake and post-arrival-guard retained originals.
        val arrivalResources = linkedSetOf<RecoveryResourceKey>()
        if (access.enforcesReplacementArrivalAbsence()) {
            requireReplacementArrivalAbsence(
                skuId = skuId,
                lotId = lotId,
                serialId = serialId,
                serialCode = serialCode,
                sourceEventId = sourceEventId,
                sliceOwnerId = sliceOwnerId,
                resources = arrivalResources,
            )
        }

        if (strictReplacement) {
            if (serialized) {
                val id = checkNotNull(serialId)
                val code = checkNotNull(serialCode)
                localStockCheck(
                    access.document(LocalStockStoreProfile.serialKey(id)) == null,
                    LocalStockFailure.SOURCE_ALREADY_USED,
                )
                val serialClaimKey = LocalStockStoreProfile.serialClaim(id)
                val codeClaimKey = LocalStockStoreProfile.serialCodeClaim(code)
                localStockCheck(
                    serialClaimKey !in claims && access.claim(serialClaimKey) == null &&
                        codeClaimKey !in claims && access.claim(codeClaimKey) == null,
                    LocalStockFailure.SOURCE_ALREADY_USED,
                )
                if (access.enforcesGlobalSerialPositionScan()) {
                    var duplicateGlobalSerial = false
                    access.range(StockQueryV2.AllPositions) { row ->
                        val candidate = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
                        if (candidate.key.serialId == id) duplicateGlobalSerial = true
                    }
                    localStockCheck(!duplicateGlobalSerial, LocalStockFailure.SOURCE_ALREADY_USED)
                }
            }
            // Enforce cross-warehouse serial uniqueness, lot-wide expiry consistency, and lot safety identically to ordinary receiving.
            var duplicateSkuSerial = false
            var lotExpiryMismatch = false
            var lotRecalled = false
            var lotExpired = false
            access.range(StockQueryV2.SkuPositions(skuId)) { row ->
                val candidate = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
                if (serialized && candidate.key.serialId == serialId) {
                    duplicateSkuSerial = true
                }
                if (candidate.key.lotId == lotId) {
                    if (enforceSkuTrackingAndExpiry && candidate.expiresAtEpochMillis != expiresAtMillis) {
                        lotExpiryMismatch = true
                    }
                    if (lotId != null || enforceSkuTrackingAndExpiry) {
                        lotRecalled = lotRecalled || candidate.safety == StockSafety.RECALLED
                        lotExpired = lotExpired || candidate.safety == StockSafety.EXPIRED ||
                            (candidate.expiresAtEpochMillis != null && candidate.expiresAtEpochMillis!! <= nowMillis)
                    }
                }
            }
            if (serialized) localStockCheck(!duplicateSkuSerial, LocalStockFailure.SOURCE_ALREADY_USED)
            if (enforceSkuTrackingAndExpiry) {
                localStockCheck(!lotExpiryMismatch, LocalStockFailure.INVALID_LOT)
            }
            if (custody == StockCustody.RELEASED && (lotRecalled || lotExpired)) {
                throw LocalStockRejected(LocalStockFailure.UNSAFE_STOCK)
            }
        }

        val poolKey = StockPoolKey(InventoryScope(scope.companyId, scope.branchId), skuId, warehouseId, StockOwnership.CompanyOwned)
        val positionKey = StockPositionKey(poolKey, lotId = lotId, custody = custody, serialId = serialId)
        val posAggregateKey = LocalStockRelationalProfileV2.positionKey(positionKey)
        val poolAggregateKey = LocalStockRelationalProfileV2.poolKey(poolKey)
        val currentPosition = (currentBody(posAggregateKey) as? StockRelationalBody.Position)?.value
        if (serialized && currentPosition != null && currentPosition.onHand.scaled > 0L) {
            throw LocalStockRejected(LocalStockFailure.SOURCE_ALREADY_USED)
        }
        if (enforceSkuTrackingAndExpiry && currentPosition != null) {
            localStockCheck(currentPosition.expiresAtEpochMillis == expiresAtMillis, LocalStockFailure.INVALID_LOT)
        }
        val persistedPool = (access.normal(poolAggregateKey)?.body as? StockRelationalBody.Pool)?.value
        val currentPool = (currentBody(poolAggregateKey) as? StockRelationalBody.Pool)?.value
        if (poolAggregateKey !in records) {
            var persistedPoolQuantity = stockZeroQuantity(quantity)
            access.range(StockQueryV2.Positions(skuId, warehouseId)) { row ->
                val persisted = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
                if (persisted.key.pool == poolKey) {
                    localStockCheck(persisted.onHand.unitId == quantity.unitId && persisted.onHand.scale == quantity.scale)
                    persistedPoolQuantity += persisted.onHand
                }
            }
            if (persistedPool == null) {
                localStockCheck(persistedPoolQuantity.scaled == 0L, LocalStockFailure.STORAGE_INCONSISTENT)
            } else {
                localStockCheck(
                    persistedPool.key == poolKey && persistedPool.onHand == persistedPoolQuantity,
                    LocalStockFailure.STORAGE_INCONSISTENT,
                )
            }
        }
        val beforePool = currentPool ?: InventoryPoolProjection(
            poolKey,
            Revision(1),
            stockZeroQuantity(quantity),
            value.copy(minor = 0L),
            0,
        )
        val valuation = mapProductionInventoryFailure {
            InventoryValuationProjection.receive(beforePool, quantity, value)
        }
        val nextPosition = StockPosition(
            positionKey,
            (currentPosition?.onHand ?: stockZeroQuantity(quantity)) + quantity,
            currentPosition?.safety ?: StockSafety.CLEAR,
            if (enforceSkuTrackingAndExpiry) expiresAtMillis else currentPosition?.expiresAtEpochMillis,
            serialRegistrationId = serialRegistration?.registrationId ?: currentPosition?.serialRegistrationId,
        )
        localStockCheck(nextPosition.safety == StockSafety.CLEAR, LocalStockFailure.UNSAFE_STOCK)

        val inEvent = StockRelationalBody.ValueEvent(
            poolKey,
            sourceEventId,
            valuation.after.lastEventOrdinal,
            StockValueEventKind.SUPPLIER_RETURN_REPLACEMENT,
            beforePool,
            valuation.after,
            quantity,
            value,
            value,
            1L,
            null,
        )
        val inEventKey = stockKey(inEvent)
        val inSlice = StockRelationalBody.ValueSlice(
            poolKey,
            sourceEventId,
            inEventKey.id,
            inEvent.ordinal,
            null,
            sliceOwnerId,
            quantity,
            value,
        )
        val inSliceKey = stockKey(inSlice)
        localStockCheck(
            inEventKey !in records && access.normal(inEventKey) == null &&
                inSliceKey !in records && access.normal(inSliceKey) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
        val serialChange: AggregateChange? = if (serialized && strictReplacement) {
            val id = checkNotNull(serialId)
            val code = checkNotNull(serialCode)
            claims[LocalStockStoreProfile.serialClaim(id)] = id
            claims[LocalStockStoreProfile.serialCodeClaim(code)] = id
            val serial = StockSerialWire(
                serialId = id,
                serialCode = code,
                skuId = skuId,
                receiptId = sliceOwnerId,
                lineId = sliceOwnerId,
                sourceId = sourceEventId,
                originalPosition = StockPositionRefWire.from(positionKey),
                baseQuantity = quantity,
                recordedBy = actorId,
                receivedAt = now,
                registration = serialRegistration?.let(StockSerialRegistrationWire::from),
                registeredAt = if (serialRegistration == null) null else now,
            )
            val body = stockBody(serial, StockSerialWire.serializer())
            val serialKey = LocalStockStoreProfile.serialKey(id)
            AggregateChange(
                serialKey,
                null,
                stockSchema(LocalStockStoreProfile.SERIAL_ORIGIN, body),
                stockRecord(scope, serialKey, null, access.producer, body, null),
            )
        } else null

        records[itemKey] = metadata
        records[posAggregateKey] = StockRelationalBody.Position(nextPosition)
        records[poolAggregateKey] = StockRelationalBody.Pool(valuation.after)
        records[inEventKey] = inEvent
        records[inSliceKey] = inSlice
        claims[sourceClaimKey] = sliceOwnerId
        return LocalStockReplacementCreditResult(serialChange, arrivalResources)
    }

    private suspend fun requireReplacementArrivalAbsence(
        skuId: DomainId,
        lotId: DomainId?,
        serialId: DomainId?,
        serialCode: String?,
        sourceEventId: DomainId,
        sliceOwnerId: DomainId,
        resources: MutableSet<RecoveryResourceKey>,
    ) {
        suspend fun missing(key: AggregateKey, claim: ClaimKey) {
            localStockCheck(access.claim(claim) == null, LocalStockFailure.SOURCE_ALREADY_USED)
            localStockCheck(access.companionAggregate(key) == null, LocalStockFailure.SOURCE_ALREADY_USED)
            resources += RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, key.id)
        }
        missing(arrivalKey(LocalUnpricedArrivalProfileV1.SOURCE_IDENTITY, sourceEventId), arrivalSourceClaim(sourceEventId))
        localStockCheck(access.claim(arrivalLineClaim(sliceOwnerId)) == null, LocalStockFailure.SOURCE_ALREADY_USED)
        resources += RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, sliceOwnerId)
        serialId?.let { missing(arrivalSerialIdKey(it), arrivalSerialIdClaim(it)) }
        serialCode?.let { missing(arrivalSerialCodeKey(it), arrivalSerialCodeClaim(it)) }
        lotId?.let { lot ->
            val key = arrivalLotKey(skuId, lot)
            missing(key, arrivalLotClaim(key))
        }
        if (access.arrivalV2NegativeProfile()) {
            val keys = listOfNotNull(
                arrivalKeyV2(LocalUnpricedArrivalProfileV2.SOURCE_IDENTITY, sourceEventId),
                serialId?.let(::arrivalSerialIdKeyV2),
                serialCode?.let(::arrivalSerialCodeKeyV2),
                lotId?.let { arrivalLotKeyV2(skuId, it) },
            )
            for (key in keys) {
                localStockCheck(access.companionAggregate(key) == null, LocalStockFailure.SOURCE_ALREADY_USED)
                resources += RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, key.id)
            }
        }
    }
}

private fun pow10Stock(scale: Int): Long {
    var result = 1L
    repeat(scale) { result *= 10L }
    return result
}

private inline fun <T> mapProductionInventoryFailure(block: () -> T): T = try {
    block()
} catch (failure: InventoryRejection) {
    val mapped = when (failure.failure) {
        InventoryFailure.INSUFFICIENT_STOCK -> LocalStockFailure.INSUFFICIENT_STOCK
        InventoryFailure.UNSAFE_STOCK -> LocalStockFailure.UNSAFE_STOCK
        InventoryFailure.UNIT_OR_SCALE_MISMATCH, InventoryFailure.INVALID_QUANTITY -> LocalStockFailure.INVALID_UNIT
        else -> LocalStockFailure.STORAGE_INCONSISTENT
    }
    throw LocalStockRejected(mapped)
}

public fun productionStockEventId(namespace: String, detail: String): DomainId =
    localStockId(namespace, detail)

public fun stockSerialCodeResourceId(serialCode: String): DomainId =
    localStockId("serial-code", serialCode)

internal class CurrentProductionReceiptAccess(
    private val repository: LocalStockRepository,
    private val read: LocalStockRelationalRead,
    private val context: CommandContext,
    override val now: UtcInstant,
    private val legacyPre539ReplacementMode: Boolean = false,
) : ProductionStockAccess {
    private val delegate = CurrentReceiptAccess(repository, read, context, now)
    override val scope: BranchScope get() = delegate.scope
    override val operationId: OperationId get() = delegate.operationId
    override val actorId: DomainId get() = delegate.actorId
    override val producer: StockProducerWire = StockProducerWire.from(context)
    override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? = delegate.normal(key)
    override suspend fun document(key: AggregateKey): StoredAggregate? = delegate.document(key)
    override suspend fun claim(key: ClaimKey): DomainId? = delegate.claim(key)
    override suspend fun current(stamp: LocalStockSourceStamp): Unit = delegate.current(stamp)
    override suspend fun absent(key: AggregateKey): Unit = delegate.absent(key)
    override suspend fun arrivalV2NegativeProfile(): Boolean = !legacyPre539ReplacementMode
    override suspend fun enforcesGlobalSerialPositionScan(): Boolean = !legacyPre539ReplacementMode
    override suspend fun enforcesStrictReplacementSerialAndSkuScan(skuId: DomainId, serialCode: String?): Boolean =
        !legacyPre539ReplacementMode
    override suspend fun enforcesReplacementArrivalAbsence(): Boolean = !legacyPre539ReplacementMode
    override suspend fun hasPendingBulkOpeningConflict(
        sourceIds: Set<DomainId>,
        serialIds: Set<DomainId>,
        serialCodes: Set<String>,
        skuIds: Set<DomainId>,
    ): Boolean = repository.optionalReceivingAuthority()?.currentBulkOpeningSliceConflictOwner(
        view = read.view,
        sourceIds = sourceIds,
        serialIds = serialIds,
        serialCodes = serialCodes,
        firstEntrySkuIds = skuIds,
    ) != null
    override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit): Unit =
        delegate.range(query, consume)

    override suspend fun companionAggregate(key: AggregateKey): LocalStockCompanionRow? {
        localStockCheck(key.kind !in StockRelationalKindsV2.all)
        val row = read.access.aggregate(key)
        val sink = checkNotNull(read.sink)
        if (row == null) {
            sink.source(StreamedSourceObservationV2.CurrentAbsent(key))
            return null
        }
        sink.source(StreamedSourceObservationV2.Current(row.key, row.revision, row.schema, row.payload, row.digest))
        return LocalStockCompanionRow(row.key, row.revision, row.schema, row.payload, row.digest)
    }
}

internal class RetainedProductionReceiptAccess(
    private val stock: LocalStockRelationalInspection,
    private val observe: suspend (StreamedSourceObservationV2) -> Unit = {},
) : ProductionStockAccess {
    private val delegate = RetainedReceiptAccess(stock, observe)
    override val scope: BranchScope get() = delegate.scope
    override val operationId: OperationId get() = delegate.operationId
    override val actorId: DomainId get() = delegate.actorId
    override val now: UtcInstant get() = delegate.now
    override val producer: StockProducerWire = with(stock.original.identity.producer) {
        StockProducerWire(operationId, command.name, command.version, originalActorId, semanticDigest.value)
    }
    override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? = delegate.normal(key)
    override suspend fun document(key: AggregateKey): StoredAggregate? = delegate.document(key)
    override suspend fun claim(key: ClaimKey): DomainId? = delegate.claim(key)
    override suspend fun current(stamp: LocalStockSourceStamp): Unit = delegate.current(stamp)
    override suspend fun absent(key: AggregateKey): Unit = delegate.absent(key)
    override suspend fun arrivalV2NegativeProfile(): Boolean = delegate.arrivalV2NegativeProfile()
    override suspend fun enforcesGlobalSerialPositionScan(): Boolean = delegate.enforcesGlobalSerialPositionScan()
    override suspend fun enforcesStrictReplacementSerialAndSkuScan(skuId: DomainId, serialCode: String?): Boolean {
        if (serialCode != null) return true
        var strict = false
        stock.frames { frame ->
            when (frame) {
                is RetainedCommandFrameV2.Write ->
                    if (frame.value.key.kind == LocalStockStoreProfile.SERIAL_ORIGIN) strict = true
                is RetainedCommandFrameV2.Source -> {
                    val range = frame.value as? StreamedSourceObservationV2.StockRange
                    if (range?.query == StockQueryV2.SkuPositions(skuId)) strict = true
                }
                else -> Unit
            }
        }
        return strict
    }
    override suspend fun enforcesReplacementArrivalAbsence(): Boolean {
        var present = false
        stock.frames { frame ->
            when (val obs = (frame as? RetainedCommandFrameV2.Source)?.value) {
                is StreamedSourceObservationV2.CurrentAbsent ->
                    if (obs.key.kind in arrivalKinds || obs.key.kind in arrivalKindsV2) present = true
                is StreamedSourceObservationV2.Claim ->
                    if (obs.key.namespace in arrivalClaimNamespaces) present = true
                else -> Unit
            }
        }
        return present
    }
    override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit): Unit =
        delegate.range(query, consume)

    override suspend fun companionAggregate(key: AggregateKey): LocalStockCompanionRow? {
        localStockCheck(key.kind !in StockRelationalKindsV2.all)
        var present: StreamedSourceObservationV2.Current? = null
        var absent = false
        stock.frames { frame ->
            when (val obs = (frame as? RetainedCommandFrameV2.Source)?.value) {
                is StreamedSourceObservationV2.Current -> if (obs.key == key) {
                    localStockCheck(present == null && !absent)
                    present = obs
                }
                is StreamedSourceObservationV2.CurrentAbsent -> if (obs.key == key) {
                    localStockCheck(present == null && !absent)
                    absent = true
                }
                else -> Unit
            }
        }
        val found = present
        if (found != null) {
            observe(found)
            return LocalStockCompanionRow(found.key, found.generation, found.schema, found.payload, found.payloadHash)
        }
        localStockCheck(absent, LocalStockFailure.STORAGE_INCONSISTENT)
        observe(StreamedSourceObservationV2.CurrentAbsent(key))
        return null
    }
}

internal class HistoricalProductionReceiptAccess(
    private val repository: LocalStockRepository,
    private val command: RuntimeHistoricalCommand,
    private val legacyPre539: Boolean = false,
    private val allowHistoricalPre565SupersededConflict: Boolean = false,
) : ProductionStockAccess {
    override suspend fun hasPendingBulkOpeningConflict(
        sourceIds: Set<DomainId>,
        serialIds: Set<DomainId>,
        serialCodes: Set<String>,
        skuIds: Set<DomainId>,
    ): Boolean = repository.optionalReceivingAuthority()?.historicalBulkOpeningSliceConflictOwner(
        command = command,
        sourceIds = sourceIds,
        serialIds = serialIds,
        serialCodes = serialCodes,
        firstEntrySkuIds = skuIds,
        historicalRule = if (allowHistoricalPre565SupersededConflict) {
            BulkOpeningHistoricalConflictRule.HISTORICAL_PR564
        } else {
            BulkOpeningHistoricalConflictRule.CURRENT
        },
    ) != null
    override val scope: BranchScope get() = command.scope
    override val operationId: OperationId get() = command.operationId
    override val actorId: DomainId get() = command.actorId
    override val now: UtcInstant get() = command.recordedAt
    override val producer: StockProducerWire = StockProducerWire(
        command.operationId, command.command.name, command.command.version, command.actorId, command.semanticDigest.value,
    )

    private fun verifyOriginal(source: RuntimeHistoricalAggregateSource, expected: StreamedProducerIdentityV2) {
        val original = when (val retained = source.original) {
            is RetainedOriginalV2.Streamed -> retained.evidence.identity.producer
            is RetainedOriginalV2.Legacy -> with(retained.evidence) {
                StreamedProducerIdentityV2(operationId, this.command, originalActorId, semanticDigest)
            }
        }
        localStockCheck(original == expected, LocalStockFailure.STORAGE_INCONSISTENT)
    }

    override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? {
        val source = command.aggregateSource(key) ?: return null
        val record = LocalStockRelationalCodecV2.decode(command.scope, source.row)
        verifyOriginal(source, record.producer)
        return record
    }

    override suspend fun document(key: AggregateKey): StoredAggregate? = command.aggregateSource(key)?.row
    override suspend fun claim(key: ClaimKey): DomainId? = command.claim(key)
    override suspend fun current(stamp: LocalStockSourceStamp): Unit = unavailableProducer()
    override suspend fun absent(key: AggregateKey) {
        localStockCheck(key.kind !in StockRelationalKindsV2.all && command.aggregateSource(key) == null, LocalStockFailure.SOURCE_ALREADY_USED)
    }
    override suspend fun arrivalV2NegativeProfile(): Boolean = !legacyPre539
    override suspend fun enforcesStrictReplacementSerialAndSkuScan(skuId: DomainId, serialCode: String?): Boolean = !legacyPre539
    override suspend fun enforcesReplacementArrivalAbsence(): Boolean = !legacyPre539
    override suspend fun enforcesGlobalSerialPositionScan(): Boolean = !legacyPre539

    override suspend fun companionAggregate(key: AggregateKey): LocalStockCompanionRow? {
        localStockCheck(key.kind !in StockRelationalKindsV2.all)
        val row = command.aggregateSource(key)?.row ?: return null
        return LocalStockCompanionRow(row.key, row.revision, row.schema, row.payload, row.digest)
    }

    override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
        when (query) {
            StockQueryV2.AllPositions -> {
                val rows = mutableListOf<Pair<StockIndexRecordV2.Position, StockRelationalRecordV2>>()
                command.forEachSourcedAggregate(StockRelationalKindsV2.POSITION) { row ->
                    val record = LocalStockRelationalCodecV2.decode(command.scope, row)
                    val idx = stockIndexOf(command.scope, record) as? StockIndexRecordV2.Position ?: inconsistentStock()
                    rows += idx to record
                }
                rows.sortBy { it.first.identity.key.id.value }
                for ((_, record) in rows) consume(record)
            }
            is StockQueryV2.Positions -> {
                val rows = mutableListOf<Pair<StockIndexRecordV2.Position, StockRelationalRecordV2>>()
                command.forEachSourcedAggregate(StockRelationalKindsV2.POSITION) { row ->
                    val record = LocalStockRelationalCodecV2.decode(command.scope, row)
                    val idx = stockIndexOf(command.scope, record) as? StockIndexRecordV2.Position ?: inconsistentStock()
                    if (idx.skuId == query.skuId && idx.warehouseId == query.warehouseId) rows += idx to record
                }
                rows.sortWith(compareBy<Pair<StockIndexRecordV2.Position, StockRelationalRecordV2>>(
                    { it.first.expiryOrder },
                    { it.first.ownership },
                    { it.first.ownerId?.value.orEmpty() },
                    { it.first.custody },
                    { it.first.lotId?.value.orEmpty() },
                    { it.first.serialId?.value.orEmpty() },
                    { it.first.identity.key.id.value },
                ))
                for ((_, record) in rows) consume(record)
            }
            is StockQueryV2.SkuPositions -> {
                val rows = mutableListOf<Pair<StockIndexRecordV2.Position, StockRelationalRecordV2>>()
                command.forEachSourcedAggregate(StockRelationalKindsV2.POSITION) { row ->
                    val record = LocalStockRelationalCodecV2.decode(command.scope, row)
                    val idx = stockIndexOf(command.scope, record) as? StockIndexRecordV2.Position ?: inconsistentStock()
                    if (idx.skuId == query.skuId) rows += idx to record
                }
                rows.sortWith(compareBy<Pair<StockIndexRecordV2.Position, StockRelationalRecordV2>>(
                    { it.first.warehouseId.value },
                    { it.first.expiryOrder },
                    { it.first.identity.key.id.value },
                ))
                for ((_, record) in rows) consume(record)
            }
            is StockQueryV2.PositionMembers -> {
                val rows = mutableListOf<Pair<StockIndexRecordV2.Allocation, StockRelationalRecordV2>>()
                for (kind in listOf(StockRelationalKindsV2.ALLOCATION, StockRelationalKindsV2.HOLD)) {
                    command.forEachSourcedAggregate(kind) { row ->
                        val record = LocalStockRelationalCodecV2.decode(command.scope, row)
                        val idx = stockIndexOf(command.scope, record) as? StockIndexRecordV2.Allocation ?: inconsistentStock()
                        if (idx.positionId == query.positionId) rows += idx to record
                    }
                }
                rows.sortWith(compareBy<Pair<StockIndexRecordV2.Allocation, StockRelationalRecordV2>>(
                    { it.first.reservationId.value },
                    { it.first.holdReason },
                    { it.first.identity.key.kind },
                    { it.first.identity.key.id.value },
                ))
                for ((_, record) in rows) consume(record)
            }
            is StockQueryV2.PoolValues -> {
                val rows = mutableListOf<Pair<StockIndexRecordV2.Value, StockRelationalRecordV2>>()
                for (kind in listOf(
                    StockRelationalKindsV2.ISSUE_SLICE,
                    StockRelationalKindsV2.VALUE_EVENT,
                    StockRelationalKindsV2.VALUE_SLICE,
                    StockRelationalKindsV2.VALUE_TARGET,
                    StockRelationalKindsV2.TRANSFER_EDGE,
                )) {
                    command.forEachSourcedAggregate(kind) { row ->
                        val record = LocalStockRelationalCodecV2.decode(command.scope, row)
                        val idx = stockIndexOf(command.scope, record) as? StockIndexRecordV2.Value ?: inconsistentStock()
                        if (idx.poolId == query.poolId) rows += idx to record
                    }
                }
                fun kindRank(kind: String): Int = when (kind) {
                    StockRelationalKindsV2.ISSUE_SLICE -> 0
                    StockRelationalKindsV2.VALUE_EVENT -> 1
                    StockRelationalKindsV2.VALUE_SLICE -> 2
                    StockRelationalKindsV2.VALUE_TARGET -> 3
                    StockRelationalKindsV2.TRANSFER_EDGE -> 4
                    else -> 5
                }
                rows.sortWith(compareBy<Pair<StockIndexRecordV2.Value, StockRelationalRecordV2>>(
                    { it.first.eventOrdinal },
                    { kindRank(it.first.identity.key.kind) },
                    { it.first.identity.key.id.value },
                ))
                for ((_, record) in rows) consume(record)
            }
            else -> unavailableProducer()
        }
    }
}

internal suspend fun executeProductionBatchPlan(
    repository: LocalStockRepository,
    view: CommandReadView,
    context: CommandContext,
    normalized: StoredBytes,
    sink: StreamedCommandSink,
    now: UtcInstant,
    plan: suspend (LocalStockProductionAccess) -> LocalStockProductionPlanOutcome,
    legacyPre539ReplacementMode: Boolean = false,
): StreamedMutationDecision {
    val read = repository.productionRelationalRead(view, context, sink)
    val builder = LocalStockProductionAccess(
        CurrentProductionReceiptAccess(repository, read, context, now, legacyPre539ReplacementMode),
    )
    val outcome = plan(builder)
    return when (outcome) {
        is LocalStockProductionPlanOutcome.Reject -> StreamedMutationDecision.Reject(outcome.code, outcome.result)
        is LocalStockProductionPlanOutcome.Apply -> {
            val companion = outcome.companion
            val work = StockPostingBuilder(read, context, sink)
            for (body in builder.records.values) work.put(body)
            for ((key, owner) in builder.claims) work.acquire(key, owner)
            for (change in companion.companionWrites) {
                localStockCheck(change.key.kind !in StockRelationalKindsV2.all)
                sink.change(change)
            }
            for (claimChange in companion.companionClaims) {
                localStockCheck(claimChange is ClaimChange.Acquire && claimChange.key.namespace !in LocalStockStoreProfile.inventoryClaimNamespaces)
                sink.claim(claimChange)
            }
            sink.effect(StreamedEffectV2(STOCK_PRODUCTION_EFFECT_V2, companion.effectId, normalized))
            for (resource in companion.companionResources) sink.resource(resource)
            work.finish(companion.result, builder.deadline)
        }
    }
}

public suspend fun requireProductionBatchStockProducer(
    original: RetainedStreamedCommand,
    stock: LocalStockRelationalInspection,
    plan: suspend (LocalStockProductionAccess) -> LocalStockProductionPlanOutcome,
): UtcInstant? = requireProductionBatchPlan(original, stock, plan)

public suspend fun requireSupplierReturnStockProducer(
    original: RetainedStreamedCommand,
    stock: LocalStockRelationalInspection,
    plan: suspend (LocalStockProductionAccess) -> LocalStockProductionPlanOutcome,
): UtcInstant? = requireProductionBatchPlan(original, stock, plan, LocalStockRelationalProfileV2.SUPPLIER_RETURN_COMMAND)

/**
 * Verify against the literal native BEFORE cut that no v1 or v2 unpriced-arrival custody
 * identity (source, line, serial ID, serial code, or lot) existed before a committed
 * supplier-return replacement, even when an older original retained pre-arrival-guard frames.
 */
public suspend fun requireReplacementArrivalAbsentBefore(
    command: RuntimeHistoricalCommand,
    skuId: DomainId,
    lotId: DomainId?,
    serialId: DomainId?,
    serialCode: String?,
    sourceEventId: DomainId,
    sliceOwnerId: DomainId,
) {
    suspend fun absent(v1Key: AggregateKey, v2Key: AggregateKey, claim: ClaimKey) {
        localStockCheck(
            command.aggregateSource(v1Key) == null &&
                command.aggregateSource(v2Key) == null &&
                command.claim(claim) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
    }
    absent(
        arrivalKey(LocalUnpricedArrivalProfileV1.SOURCE_IDENTITY, sourceEventId),
        arrivalKeyV2(LocalUnpricedArrivalProfileV2.SOURCE_IDENTITY, sourceEventId),
        arrivalSourceClaim(sourceEventId),
    )
    localStockCheck(command.claim(arrivalLineClaim(sliceOwnerId)) == null, LocalStockFailure.SOURCE_ALREADY_USED)
    serialId?.let { absent(arrivalSerialIdKey(it), arrivalSerialIdKeyV2(it), arrivalSerialIdClaim(it)) }
    serialCode?.let { absent(arrivalSerialCodeKey(it), arrivalSerialCodeKeyV2(it), arrivalSerialCodeClaim(it)) }
    lotId?.let { lot ->
        val v1 = arrivalLotKey(skuId, lot)
        absent(v1, arrivalLotKeyV2(skuId, lot), arrivalLotClaim(v1))
    }
}

internal suspend fun requireProductionBatchPlan(
    original: RetainedStreamedCommand,
    stock: LocalStockRelationalInspection,
    plan: suspend (LocalStockProductionAccess) -> LocalStockProductionPlanOutcome,
    expectedCommand: CommandKey = LocalStockRelationalProfileV2.PRODUCTION_COMMAND,
): UtcInstant? {
    localStockCheck(original.identity.producer.command == expectedCommand)
    val builder = LocalStockProductionAccess(RetainedProductionReceiptAccess(stock))
    val applied = plan(builder) as? LocalStockProductionPlanOutcome.Apply ?: inconsistentStock()
    val companion = applied.companion
    val deadline = builder.deadline
    localStockCheck(original.result == companion.result && (deadline == null || stock.recordedAt < deadline))

    val expectedCompanionWrites = companion.companionWrites.associateBy { it.key }
    localStockCheck(expectedCompanionWrites.size == companion.companionWrites.size)
    val expectedCompanionClaims = linkedMapOf<ClaimKey, DomainId>()
    for (c in companion.companionClaims) {
        val acq = c as? ClaimChange.Acquire ?: inconsistentStock()
        localStockCheck(acq.key.namespace !in LocalStockStoreProfile.inventoryClaimNamespaces)
        localStockCheck(expectedCompanionClaims.put(acq.key, acq.ownerId) == null)
    }

    var writes = 0L
    var claims = 0L
    var rowEffects = 0L
    var productionEffects = 0L
    original.frames { frame ->
        when (frame) {
            is RetainedCommandFrameV2.Write -> {
                val value = frame.value
                if (value.key.kind == StockRelationalKindsV2.POSTING) {
                    localStockCheck(value.key.id.value == stock.operationId.value && value.storageGeneration == Revision(1))
                } else if (value.key.kind in StockRelationalKindsV2.all) {
                    val expected = builder.records[value.key] ?: inconsistentStock()
                    val record = stock.write(value.key) ?: inconsistentStock()
                    val before = stock.before(value.key)
                    localStockCheck(
                        record.body == expected &&
                            record.producer == original.identity.producer &&
                            record.generation == (before?.generation?.next() ?: Revision(1)) &&
                            record.previous == before?.let {
                                StockPreviousWire(it.producer.operationId, it.generation, it.digest.value)
                            },
                    )
                } else {
                    val expected = expectedCompanionWrites[value.key] ?: inconsistentStock()
                    val expectedGen = expected.expectedRevision?.next() ?: Revision(1)
                    val expectedHash = sha256(expected.payload.copyBytes())
                    localStockCheck(
                        value.storageGeneration == expectedGen &&
                            value.schema == expected.schema &&
                            value.payload == expected.payload &&
                            value.payloadDigest == expectedHash,
                    )
                }
                writes = stockCheckedAdd(writes, 1)
            }
            is RetainedCommandFrameV2.Claim -> {
                val claim = frame.value
                localStockCheck(claim.action == RetainedClaimAction.ACQUIRE && stock.observedClaim(claim.key) == null)
                val expectedOwner = if (claim.key in builder.claims) {
                    localStockCheck(claim.key !in expectedCompanionClaims)
                    builder.claims[claim.key]
                } else {
                    expectedCompanionClaims[claim.key]
                }
                localStockCheck(expectedOwner != null && expectedOwner == claim.ownerId)
                claims = stockCheckedAdd(claims, 1)
            }
            is RetainedCommandFrameV2.Effect -> when (frame.value.kind) {
                LocalStockRelationalProfileV2.EFFECT_KIND -> {
                    val value = stockDecode(frame.value.payload, StockRowEffectV2Wire.serializer())
                    val key = AggregateKey(value.kind, value.id)
                    val after = stock.write(key) ?: inconsistentStock()
                    val before = stock.before(key)
                    localStockCheck(
                        key in builder.records &&
                            frame.value.id == rowEffectId(key) &&
                            value == StockRowEffectV2Wire(key.kind, key.id, before?.generation, before?.digest?.value, after.digest.value),
                    )
                    rowEffects = stockCheckedAdd(rowEffects, 1)
                }
                STOCK_PRODUCTION_EFFECT_V2 -> {
                    localStockCheck(frame.value.id == companion.effectId && frame.value.payload == original.normalized)
                    productionEffects = stockCheckedAdd(productionEffects, 1)
                }
                else -> inconsistentStock()
            }
            is RetainedCommandFrameV2.Job -> inconsistentStock()
            else -> Unit
        }
    }
    localStockCheck(
        writes == builder.records.size.toLong() + expectedCompanionWrites.size.toLong() + 1L &&
            claims == builder.claims.size.toLong() + expectedCompanionClaims.size.toLong() &&
            rowEffects == builder.records.size.toLong() &&
            productionEffects == 1L,
    )

    // Ensure every retained source observation was genuinely consumed by the planner.
    val observedSources = mutableSetOf<StreamedSourceObservationV2>()
    val checkBuilder = LocalStockProductionAccess(RetainedProductionReceiptAccess(stock) { observedSources += it })
    plan(checkBuilder)
    original.frames { frame ->
        val actual = (frame as? RetainedCommandFrameV2.Source)?.value ?: return@frames
        localStockCheck(actual in observedSources, LocalStockFailure.STORAGE_INCONSISTENT)
    }
    stock.requireResources(companion.companionResources)
    return builder.deadline
}
