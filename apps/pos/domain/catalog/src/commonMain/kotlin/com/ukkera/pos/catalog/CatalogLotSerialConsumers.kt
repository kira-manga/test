package com.ukkera.pos.catalog

import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.UtcInstant
import com.ukkera.pos.types.pow10

/**
 * Lot/expiry/quarantine/FEFO and serial identity purchase->sale->return catalog consumers (#139 / LF-CAT-05, LF-CAT-06).
 *
 * Enforces:
 * - Lot provenance, expiry, recall/block status, and quarantine status; only released, unexpired,
 *   unreserved units are sellable.
 * - Deterministic FEFO (First-Expired, First-Out) physical lot selection strictly independent of
 *   moving-average valuation.
 * - Inspection release from quarantine happens AT MOST ONCE per lot inspection token.
 * - Serialized SKUs enforce whole base units, unique registered serial identity, and immutable
 *   RECEIPT -> RELEASE -> SALE -> RETURN provenance matching original sold serial & unused entitlement.
 */
public enum class LotStatus {
    QUARANTINED,
    RELEASED,
    BLOCKED,
    RECALLED,
}

public data class CatalogLotStockRecord(
    public val lotId: DomainId,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val lotCode: Code,
    public val status: LotStatus,
    public val expiryAt: UtcInstant?,
    public val availableUnreservedBaseQuantity: Quantity,
    public val inspectionReleaseOperationId: OperationId? = null,
)

public enum class LotConsumerFailure {
    SKU_NOT_FOUND_OR_UNSELLABLE,
    SKU_NOT_LOT_TRACKED,
    INVALID_QUANTITY,
    INSUFFICIENT_SELLABLE_LOT_QUANTITY,
    LOT_NOT_FOUND,
    LOT_QUARANTINED,
    LOT_ALREADY_RELEASED_OR_NOT_QUARANTINED,
    LOT_RECALLED_OR_BLOCKED,
    LOT_EXPIRED,
    EXPIRY_REQUIRED_BUT_MISSING,
}

public data class FefoLotAllocation(
    public val lotId: DomainId,
    public val lotCode: Code,
    public val expiryAt: UtcInstant?,
    public val allocatedBaseQuantity: Quantity,
)

public sealed interface FefoSelectionResult {
    public data class Allocated(
        public val skuId: DomainId,
        public val totalBaseQuantity: Quantity,
        public val allocations: List<FefoLotAllocation>,
        public val excludedLots: Map<DomainId, LotConsumerFailure>,
    ) : FefoSelectionResult

    public data class Rejected(
        public val reason: LotConsumerFailure,
        public val excludedLots: Map<DomainId, LotConsumerFailure> = emptyMap(),
        public val detail: String,
    ) : FefoSelectionResult
}

public sealed interface LotInspectionReleaseResult {
    public data class Released(public val updatedLot: CatalogLotStockRecord) : LotInspectionReleaseResult
    public data class Rejected(public val reason: LotConsumerFailure, public val detail: String) : LotInspectionReleaseResult
}

public object CatalogLotConsumer {
    /**
     * Releases a quarantined lot into [LotStatus.RELEASED] EXACTLY ONCE.
     * Recalled, blocked, already-released, or expired lots are rejected fail-closed.
     */
    public fun releaseInspectionOnce(
        catalog: ValidatedCompanyCatalog,
        lot: CatalogLotStockRecord,
        releaseOperationId: OperationId,
        at: UtcInstant,
    ): LotInspectionReleaseResult {
        val sku = catalog.index.skus[lot.skuId]
            ?: return LotInspectionReleaseResult.Rejected(LotConsumerFailure.SKU_NOT_FOUND_OR_UNSELLABLE, "SKU ${lot.skuId} not found")
        if (sku.capabilities.tracking != StockTracking.LOT) {
            return LotInspectionReleaseResult.Rejected(LotConsumerFailure.SKU_NOT_LOT_TRACKED, "SKU ${lot.skuId} is not lot-tracked")
        }
        if (lot.status == LotStatus.RECALLED || lot.status == LotStatus.BLOCKED) {
            return LotInspectionReleaseResult.Rejected(LotConsumerFailure.LOT_RECALLED_OR_BLOCKED, "Recalled or blocked lot ${lot.lotId} cannot be released")
        }
        if (lot.status != LotStatus.QUARANTINED || lot.inspectionReleaseOperationId != null) {
            return LotInspectionReleaseResult.Rejected(LotConsumerFailure.LOT_ALREADY_RELEASED_OR_NOT_QUARANTINED, "Lot ${lot.lotId} inspection release is strictly once")
        }
        if (sku.capabilities.requiresExpiry && lot.expiryAt == null) {
            return LotInspectionReleaseResult.Rejected(LotConsumerFailure.EXPIRY_REQUIRED_BUT_MISSING, "Lot ${lot.lotId} missing required expiry date")
        }
        if (lot.expiryAt != null && lot.expiryAt <= at) {
            return LotInspectionReleaseResult.Rejected(LotConsumerFailure.LOT_EXPIRED, "Expired lot ${lot.lotId} cannot be released")
        }
        return LotInspectionReleaseResult.Released(
            lot.copy(status = LotStatus.RELEASED, inspectionReleaseOperationId = releaseOperationId),
        )
    }

    /**
     * Performs deterministic FEFO physical selection across [lots] for [requestedBaseQuantity] at [at].
     * Strictly excludes quarantined, blocked, recalled, expired, and missing-required-expiry lots.
     * Physical FEFO order is strictly by earliest [CatalogLotStockRecord.expiryAt] (nulls last),
     * tie-broken deterministically by `lotId.value`, completely independent of valuation cost.
     */
    public fun selectFefo(
        catalog: ValidatedCompanyCatalog,
        skuId: DomainId,
        requestedBaseQuantity: Quantity,
        lots: List<CatalogLotStockRecord>,
        at: UtcInstant,
    ): FefoSelectionResult {
        val idx = catalog.index
        val sku = idx.skus[skuId]
        if (sku == null || !isSellable(idx, sku)) {
            return FefoSelectionResult.Rejected(LotConsumerFailure.SKU_NOT_FOUND_OR_UNSELLABLE, detail = "SKU $skuId is unavailable or unsellable")
        }
        if (sku.capabilities.tracking != StockTracking.LOT) {
            return FefoSelectionResult.Rejected(LotConsumerFailure.SKU_NOT_LOT_TRACKED, detail = "SKU $skuId is not lot-tracked")
        }
        if (requestedBaseQuantity.unitId != sku.baseUnitId || requestedBaseQuantity.scale != sku.quantityScale || requestedBaseQuantity.scaled <= 0L) {
            return FefoSelectionResult.Rejected(LotConsumerFailure.INVALID_QUANTITY, detail = "Requested FEFO quantity must be positive in SKU base unit/scale")
        }
        val excluded = linkedMapOf<DomainId, LotConsumerFailure>()
        val eligible = mutableListOf<CatalogLotStockRecord>()
        val seenLotIds = HashSet<DomainId>()
        var expectedWarehouseId: DomainId? = null
        for (lot in lots) {
            if (lot.skuId != skuId) continue
            if (!seenLotIds.add(lot.lotId)) {
                return FefoSelectionResult.Rejected(
                    LotConsumerFailure.INVALID_QUANTITY,
                    detail = "Duplicate lotId ${lot.lotId} in FEFO lot input for SKU $skuId",
                )
            }
            if (expectedWarehouseId == null) {
                expectedWarehouseId = lot.warehouseId
            } else if (lot.warehouseId != expectedWarehouseId) {
                return FefoSelectionResult.Rejected(
                    LotConsumerFailure.INVALID_QUANTITY,
                    detail = "FEFO lot selection requires uniform warehouseId across lots for SKU $skuId",
                )
            }
            val avail = lot.availableUnreservedBaseQuantity
            if (avail.unitId != sku.baseUnitId || avail.scale != sku.quantityScale || avail.scaled < 0L) {
                return FefoSelectionResult.Rejected(
                    LotConsumerFailure.INVALID_QUANTITY,
                    detail = "Lot ${lot.lotId} quantity unit/scale does not match SKU $skuId base unit/scale",
                )
            }
            when {
                lot.status == LotStatus.RECALLED || lot.status == LotStatus.BLOCKED ->
                    excluded[lot.lotId] = LotConsumerFailure.LOT_RECALLED_OR_BLOCKED
                lot.status == LotStatus.QUARANTINED ->
                    excluded[lot.lotId] = LotConsumerFailure.LOT_QUARANTINED
                sku.capabilities.requiresExpiry && lot.expiryAt == null ->
                    excluded[lot.lotId] = LotConsumerFailure.EXPIRY_REQUIRED_BUT_MISSING
                lot.expiryAt != null && lot.expiryAt <= at ->
                    excluded[lot.lotId] = LotConsumerFailure.LOT_EXPIRED
                avail.scaled > 0L -> eligible += lot
            }
        }
        eligible.sortWith(compareBy<CatalogLotStockRecord>({ it.expiryAt == null }, { it.expiryAt }, { it.lotId.value }))
        var remaining = requestedBaseQuantity.scaled
        val allocations = mutableListOf<FefoLotAllocation>()
        for (lot in eligible) {
            if (remaining <= 0L) break
            val take = minOf(remaining, lot.availableUnreservedBaseQuantity.scaled)
            allocations += FefoLotAllocation(
                lotId = lot.lotId,
                lotCode = lot.lotCode,
                expiryAt = lot.expiryAt,
                allocatedBaseQuantity = Quantity(sku.baseUnitId, take, sku.quantityScale),
            )
            remaining -= take
        }
        return if (remaining > 0L) {
            FefoSelectionResult.Rejected(
                LotConsumerFailure.INSUFFICIENT_SELLABLE_LOT_QUANTITY,
                excluded,
                "Insufficient released unexpired lot stock for SKU $skuId (short by $remaining scaled units)",
            )
        } else {
            FefoSelectionResult.Allocated(skuId, requestedBaseQuantity, allocations, excluded)
        }
    }
}

public enum class SerialLifecycleStatus {
    REGISTERED_QUARANTINED,
    RELEASED_AVAILABLE,
    SOLD,
    RETURNED,
}

/** Immutable provenance chain for one whole serialized unit through receipt -> release -> sale -> return. */
public data class CatalogSerialProvenance(
    public val company: CompanyScope,
    public val serialId: DomainId,
    public val serialNumber: Code,
    public val skuId: DomainId,
    public val status: SerialLifecycleStatus,
    public val receiptId: DomainId,
    public val receiptOperationId: OperationId,
    public val receivedAt: UtcInstant,
    public val releasedOperationId: OperationId? = null,
    public val saleId: DomainId? = null,
    public val saleOperationId: OperationId? = null,
    public val soldAt: UtcInstant? = null,
    public val returnId: DomainId? = null,
    public val returnOperationId: OperationId? = null,
    public val returnedAt: UtcInstant? = null,
)

public enum class SerialConsumerFailure {
    WRONG_COMPANY,
    SKU_NOT_FOUND_OR_UNSELLABLE,
    SKU_NOT_SERIAL_TRACKED,
    FRACTIONAL_SERIAL_QUANTITY_FORBIDDEN,
    DUPLICATE_SERIAL_IDENTITY,
    SERIAL_NOT_AVAILABLE_FOR_SALE,
    SERIAL_NOT_SOLD_ON_ORIGINAL_SALE,
    RETURN_ENTITLEMENT_ALREADY_CONSUMED,
}

public sealed interface SerialTransitionResult {
    public data class Updated(public val provenance: CatalogSerialProvenance) : SerialTransitionResult
    public data class Rejected(public val reason: SerialConsumerFailure, public val detail: String) : SerialTransitionResult
}

public object CatalogSerialConsumer {
    /** Registers a newly purchased/received whole serialized unit into quarantine or available stock. */
    public fun registerFromReceipt(
        catalog: ValidatedCompanyCatalog,
        company: CompanyScope,
        skuId: DomainId,
        serialId: DomainId,
        serialNumber: Code,
        unitQuantity: Quantity,
        receiptId: DomainId,
        receiptOperationId: OperationId,
        receivedAt: UtcInstant,
        existingRegistry: Collection<CatalogSerialProvenance>,
        inspectionRequired: Boolean,
    ): SerialTransitionResult {
        if (company != catalog.definition.scope) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.WRONG_COMPANY, "Serial company mismatch")
        }
        val sku = catalog.index.skus[skuId]
            ?: return SerialTransitionResult.Rejected(SerialConsumerFailure.SKU_NOT_FOUND_OR_UNSELLABLE, "SKU $skuId not found")
        if (sku.status != CatalogStatus.ACTIVE || catalog.index.products[sku.productId]?.status != CatalogStatus.ACTIVE) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.SKU_NOT_FOUND_OR_UNSELLABLE, "SKU $skuId or its product is not active")
        }
        if (sku.capabilities.tracking != StockTracking.SERIAL) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.SKU_NOT_SERIAL_TRACKED, "SKU $skuId is not serial-tracked")
        }
        val qtyCheck = CatalogQuantities.resolveSale(catalog.index, sku, unitQuantity)
        if (qtyCheck is CatalogQuantityResult.Rejected || (qtyCheck as CatalogQuantityResult.Resolved).snapshot.baseQuantity.scaled != pow10(sku.quantityScale)) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.FRACTIONAL_SERIAL_QUANTITY_FORBIDDEN, "Each serial registration must represent exactly 1 whole base unit")
        }
        if (existingRegistry.any { it.company == company && (it.serialId == serialId || (it.skuId == skuId && it.serialNumber == serialNumber)) }) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.DUPLICATE_SERIAL_IDENTITY, "Serial identity $serialId / ${serialNumber.original} already registered")
        }
        val initialStatus = if (inspectionRequired) SerialLifecycleStatus.REGISTERED_QUARANTINED else SerialLifecycleStatus.RELEASED_AVAILABLE
        return SerialTransitionResult.Updated(
            CatalogSerialProvenance(
                company = company,
                serialId = serialId,
                serialNumber = serialNumber,
                skuId = skuId,
                status = initialStatus,
                receiptId = receiptId,
                receiptOperationId = receiptOperationId,
                receivedAt = receivedAt,
            ),
        )
    }

    /** Releases a quarantined serial into sellable status once. */
    public fun releaseForSale(
        provenance: CatalogSerialProvenance,
        releaseOperationId: OperationId,
    ): SerialTransitionResult {
        if (provenance.status != SerialLifecycleStatus.REGISTERED_QUARANTINED || provenance.releasedOperationId != null) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.SERIAL_NOT_AVAILABLE_FOR_SALE, "Serial ${provenance.serialId} is not awaiting quarantine release")
        }
        return SerialTransitionResult.Updated(
            provenance.copy(status = SerialLifecycleStatus.RELEASED_AVAILABLE, releasedOperationId = releaseOperationId),
        )
    }

    /** Consumes a released whole serial unit on sale, recording immutable sale provenance. */
    public fun sellSerial(
        catalog: ValidatedCompanyCatalog,
        provenance: CatalogSerialProvenance,
        saleId: DomainId,
        saleOperationId: OperationId,
        soldAt: UtcInstant,
    ): SerialTransitionResult {
        if (provenance.company != catalog.definition.scope) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.WRONG_COMPANY, "Serial company mismatch")
        }
        val sku = catalog.index.skus[provenance.skuId]
        if (sku == null || !isSellable(catalog.index, sku)) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.SKU_NOT_FOUND_OR_UNSELLABLE, "SKU ${provenance.skuId} is unsellable")
        }
        if (provenance.status != SerialLifecycleStatus.RELEASED_AVAILABLE || provenance.saleId != null) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.SERIAL_NOT_AVAILABLE_FOR_SALE, "Serial ${provenance.serialId} is in status ${provenance.status} and cannot be sold")
        }
        return SerialTransitionResult.Updated(
            provenance.copy(
                status = SerialLifecycleStatus.SOLD,
                saleId = saleId,
                saleOperationId = saleOperationId,
                soldAt = soldAt,
            ),
        )
    }

    /**
     * Accepts a serial return ONLY when matching the exact original sold serial, original [expectedSaleId],
     * and an unused return entitlement (single-use; repeated return of the same serial fails closed).
     */
    public fun returnSerial(
        provenance: CatalogSerialProvenance,
        expectedSaleId: DomainId,
        returnId: DomainId,
        returnOperationId: OperationId,
        returnedAt: UtcInstant,
    ): SerialTransitionResult {
        if (provenance.status == SerialLifecycleStatus.RETURNED || provenance.returnId != null) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.RETURN_ENTITLEMENT_ALREADY_CONSUMED, "Return entitlement for serial ${provenance.serialId} was already consumed")
        }
        if (provenance.status != SerialLifecycleStatus.SOLD || provenance.saleId != expectedSaleId) {
            return SerialTransitionResult.Rejected(SerialConsumerFailure.SERIAL_NOT_SOLD_ON_ORIGINAL_SALE, "Serial ${provenance.serialId} was not sold under sale $expectedSaleId")
        }
        return SerialTransitionResult.Updated(
            provenance.copy(
                status = SerialLifecycleStatus.RETURNED,
                returnId = returnId,
                returnOperationId = returnOperationId,
                returnedAt = returnedAt,
            ),
        )
    }
}
