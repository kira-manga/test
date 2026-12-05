package com.ukkera.pos.independentqa.physicalobservation

import com.ukkera.pos.inventory.store.LocalStockCostPage
import com.ukkera.pos.inventory.store.LocalStockQuantityPage
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Field transcription only: no aggregation, rounding, valuation, clipping or expected values. */
internal fun stockQuantityProjection(page: LocalStockQuantityPage): JsonElement = buildJsonObject {
    put("projection_schema", "typed-stock-quantity-fields/v1")
    put("skuId", page.skuId.value); put("itemStorageRevision", page.itemStorageRevision.json())
    put("unitId", page.unitId.json()); put("quantityScale", page.quantityScale?.let { JsonPrimitive(it) } ?: JsonNull)
    put("nextAfter", page.nextAfter.json())
    put("rows", JsonArray(page.rows.map { row -> buildJsonObject {
        put("positionId", row.positionId.value); put("storageRevision", row.storageRevision.json())
        put("position", buildJsonObject {
            put("skuId", row.position.skuId.value); put("warehouseId", row.position.warehouseId.value)
            put("lotId", row.position.lotId.json()); put("custody", row.position.custody.name)
            put("supplierId", row.position.supplierId.json()); put("serialId", row.position.serialId.json())
        })
        put("onHand", row.onHand.json()); put("reserved", row.reserved.json()); put("available", row.available.json())
        put("safety", row.safety.name)
        put("expiresAt", row.expiresAt?.let { JsonPrimitive(it.canonicalString()) } ?: JsonNull)
        put("expiredAtRead", row.expiredAtRead)
        put("heldQuantity", row.heldQuantity.json()); put("heldShortageQuantity", row.heldShortageQuantity.json())
        put("serialCode", row.serialCode?.let { JsonPrimitive(it) } ?: JsonNull)
        put("serialRegistrationStatus", row.serialRegistrationStatus?.let { JsonPrimitive(it.name) } ?: JsonNull)
    } }))
}

internal fun stockCostProjection(page: LocalStockCostPage): JsonElement = buildJsonObject {
    put("projection_schema", "typed-stock-cost-fields/v1")
    put("skuId", page.skuId.value); put("itemStorageRevision", page.itemStorageRevision.json())
    put("nextAfter", page.nextAfter.json())
    put("rows", JsonArray(page.rows.map { row -> buildJsonObject {
        put("poolId", row.poolId.value); put("warehouseId", row.warehouseId.value)
        put("storageRevision", row.storageRevision.json()); put("valuationRevision", row.valuationRevision.json())
        put("quantity", row.quantity.json()); put("carryingValue", row.carryingValue.json())
    } }))
}

private fun DomainId?.json(): JsonElement = this?.let { JsonPrimitive(it.value) } ?: JsonNull
private fun Revision?.json(): JsonElement = this?.let { JsonPrimitive(it.value.toString()) } ?: JsonNull
private fun Quantity?.json(): JsonElement = this?.let { evidenceJson.encodeToJsonElement(Quantity.serializer(), it) } ?: JsonNull
private fun Money.json(): JsonElement = evidenceJson.encodeToJsonElement(Money.serializer(), this)
