package com.ukkera.pos.catalog

import com.ukkera.pos.types.Code
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class Wave19CatalogLotSerialValidationTest {
    @Test
    fun serialFractionalPrecisionBypassIsClosed() {
        val badSerial = revisedSku(CF.sku(), scale = 2, capabilities = CF.retail.copy(tracking = StockTracking.SERIAL))
        val rejected = CF.invalid(CF.definition(skus = listOf(badSerial)))
        assertTrue(rejected.issues.any { it.code == CatalogIssueCode.INVALID_CAPABILITIES })
    }

    @Test
    fun fefoExcludesQuarantinedLotsWithLotQuarantinedAndSerialReceiptAllowsCanSellFalse() {
        val lotSku = CatalogSku(
            id = cid(260),
            revision = Revision(1),
            productId = cid(100),
            key = Code.exact("LOT-ITEM"),
            baseUnitId = CF.each.id,
            quantityScale = 0,
            capabilities = CF.retail.copy(tracking = StockTracking.LOT, requiresExpiry = true),
        )
        val nonSellableSerialSku = CatalogSku(
            id = cid(261),
            revision = Revision(1),
            productId = cid(101),
            key = Code.exact("SER-NOSALE"),
            baseUnitId = CF.each.id,
            quantityScale = 0,
            capabilities = CF.retail.copy(tracking = StockTracking.SERIAL, canSell = false, canPurchase = true),
        )
        val catalog = CF.valid(
            CF.definition(
                units = listOf(CF.each),
                products = listOf(CF.product(cid(100)), CF.product(cid(101))),
                skus = listOf(lotSku, nonSellableSerialSku),
                prices = listOf(CF.price(cid(340), target = CatalogPriceTarget.Product(cid(100)), amount = "10")),
            ),
        )
        val now = UtcInstant.parseCanonical("2026-06-15T10:00:00Z")
        val quarantined = CatalogLotStockRecord(
            lotId = cid(901),
            skuId = lotSku.id,
            warehouseId = cid(900),
            lotCode = Code.exact("LOT-Q"),
            status = LotStatus.QUARANTINED,
            expiryAt = UtcInstant.parseCanonical("2026-07-01T00:00:00Z"),
            availableUnreservedBaseQuantity = Quantity(CF.each.id, 5, 0),
        )
        val rejected = assertIs<FefoSelectionResult.Rejected>(
            CatalogLotConsumer.selectFefo(catalog, lotSku.id, Quantity(CF.each.id, 1, 0), listOf(quarantined), now),
        )
        assertEquals(LotConsumerFailure.LOT_QUARANTINED, rejected.excludedLots[quarantined.lotId])

        // Active canSell=false serial SKU can be registered from receipt
        val registered = assertIs<SerialTransitionResult.Updated>(
            CatalogSerialConsumer.registerFromReceipt(
                catalog = catalog,
                company = CF.company,
                skuId = nonSellableSerialSku.id,
                serialId = cid(950),
                serialNumber = Code.exact("SN-NOSALE-01"),
                unitQuantity = Quantity(CF.each.id, 1, 0),
                receiptId = cid(951),
                receiptOperationId = OperationId(cid(952).value),
                receivedAt = now,
                existingRegistry = emptyList(),
                inspectionRequired = true,
            ),
        )
        assertEquals(SerialLifecycleStatus.REGISTERED_QUARANTINED, registered.provenance.status)
    }
}
