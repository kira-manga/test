package com.ukkera.pos.catalog.store

import com.ukkera.pos.pricing.OperationalPricingEngine
import com.ukkera.pos.pricing.PricingRequest
import com.ukkera.pos.pricing.ResolvedPriceLine
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.LocalOrderLineV1
import com.ukkera.pos.sales.store.LocalOrderManualDiscountKindV1
import com.ukkera.pos.sales.store.LocalOrderSelectionV1
import com.ukkera.pos.sales.store.LocalSalesActivity
import com.ukkera.pos.sales.store.LocalSalesChannel
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitConversionRate
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalCatalogSalesQuoteR2Test {
    private fun id(n: Int): DomainId =
        DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")

    private val company = CompanyScope(id(1), id(2))
    private val baseUnit = id(10)
    private val packUnit = id(11)
    private val conversionId = id(12)
    private val at = UtcInstant.parseCanonical("2026-12-01T10:00:00Z")

    private fun priceRow() = LocalPriceV1(
        ruleId = id(20),
        revision = Revision(1),
        channel = null,
        priority = 10,
        minimumQuantity = Quantity(baseUnit, 1, 0),
        effectiveFrom = at,
        unitPrice = UnitPrice.parse(Currency.EGP, "10.00"),
        inclusion = TaxInclusion.INCLUSIVE,
        tax = TaxSnapshot(id(21), Revision(1), "ZERO", PercentageRate.parse("0")),
    )

    private fun sku(
        tracking: LocalTrackingV1 = LocalTrackingV1.QUANTITY,
        conversions: List<LocalUnitConversionV1> = emptyList(),
    ): LocalPublishedSkuV1 = LocalPublishedSkuV1(
        company = company,
        publicationId = id(30),
        skuId = id(31),
        productId = id(32),
        catalogRevision = Revision(1),
        skuRevision = Revision(1),
        names = LocalNamesV1("Test Item", "صنف اختبار"),
        code = "TEST-SKU",
        barcodes = emptyList(),
        baseUnitId = baseUnit,
        quantityScale = 0,
        tracking = tracking,
        fulfillment = LocalFulfillmentV1.RETAIL,
        requiresExpiry = false,
        canPurchase = true,
        canSell = true,
        active = true,
        conversions = conversions,
        prices = listOf(priceRow()),
    )

    @Test
    fun resolveLineBaseQuantityEnforcesSerialQtyOneAndRejectsSerialOnNonSerialSku() {
        val serialSku = sku(tracking = LocalTrackingV1.SERIAL)
        val serialId = id(90)

        // Exact qty = 1, scale = 0 passes (with or without explicit serialId)
        assertEquals(
            Quantity(baseUnit, 1, 0),
            resolveLineBaseQuantity(LocalOrderLineV1(id(40), id(41), serialSku.skuId, Quantity(baseUnit, 1, 0), serialId = serialId), serialSku),
        )
        assertEquals(
            Quantity(baseUnit, 1, 0),
            resolveLineBaseQuantity(LocalOrderLineV1(id(40), id(41), serialSku.skuId, Quantity(baseUnit, 1, 0)), serialSku),
        )
        // Qty != 1 or scale != 0 fails closed
        assertNull(resolveLineBaseQuantity(LocalOrderLineV1(id(40), id(41), serialSku.skuId, Quantity(baseUnit, 2, 0), serialId = serialId), serialSku))
        assertNull(resolveLineBaseQuantity(LocalOrderLineV1(id(40), id(41), serialSku.skuId, Quantity(baseUnit, 10, 1), serialId = serialId), serialSku))

        // Non-SERIAL SKU rejects serialId fail-closed
        val qtySku = sku(tracking = LocalTrackingV1.QUANTITY)
        assertNull(resolveLineBaseQuantity(LocalOrderLineV1(id(40), id(41), qtySku.skuId, Quantity(baseUnit, 1, 0), serialId = serialId), qtySku))
    }

    @Test
    fun resolveLineBaseQuantityConvertsExactSignedPackUnitsAndRejectsNonExactOrMismatched() {
        val exactConv = LocalUnitConversionV1(conversionId, Revision(2), packUnit, baseUnit, UnitConversionRate.ratio(12, 1))
        val nonExactConv = LocalUnitConversionV1(id(13), Revision(1), id(14), baseUnit, UnitConversionRate.ratio(1, 3))
        val packSku = sku(conversions = listOf(exactConv, nonExactConv))

        // 3 packs * 12 = 36 exact base units
        val resolved = resolveLineBaseQuantity(
            LocalOrderLineV1(id(42), id(43), packSku.skuId, Quantity(packUnit, 3, 0), conversionId = conversionId, conversionRevision = Revision(2)),
            packSku,
        )
        assertEquals(Quantity(baseUnit, 36, 0), resolved)

        // Wrong conversion revision fails closed
        assertNull(
            resolveLineBaseQuantity(
                LocalOrderLineV1(id(42), id(43), packSku.skuId, Quantity(packUnit, 3, 0), conversionId = conversionId, conversionRevision = Revision(1)),
                packSku,
            ),
        )
        // Non-exact conversion (1 * 1/3 at scale 0) fails closed without silent rounding
        assertNull(
            resolveLineBaseQuantity(
                LocalOrderLineV1(id(42), id(43), packSku.skuId, Quantity(id(14), 1, 0), conversionId = id(13), conversionRevision = Revision(1)),
                packSku,
            ),
        )
    }

    @Test
    fun manualDiscountHelperBuildsDeterministicAdjustmentAndValidatesBounds() {
        val line = LocalOrderLineV1(id(50), id(51), id(31), Quantity(baseUnit, 2, 0))
        val base = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1), listOf(line),
        )
        assertTrue(validateManualDiscountSelection(base))
        assertTrue(validateManualDiscountSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.FIXED_MINOR, manualDiscountValue = 500L)))
        assertTrue(validateManualDiscountSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS, manualDiscountValue = 1_500L)))
        assertFalse(validateManualDiscountSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.FIXED_MINOR, manualDiscountValue = 0L)))
        assertFalse(validateManualDiscountSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS, manualDiscountValue = 10_001L)))
        // Entered promo codes are admitted at selection validation and evaluated fail-closed against active promotion catalogs.
        assertTrue(validateManualDiscountSelection(base.copy(enteredPromoCodes = listOf(Code.exact("VIP10")))))

        assertEquals(PercentageRate.parse("12.50"), manualDiscountBpsToPercentageRate(1_250L))
        assertEquals(PercentageRate.parse("0.01"), manualDiscountBpsToPercentageRate(1L))
        assertEquals(PercentageRate.parse("100.00"), manualDiscountBpsToPercentageRate(10_000L))

        val (adjustments, limits) = buildManualDiscountAdjustment(
            quoteId = id(60),
            quoteRevision = Revision(0),
            currency = Currency.EGP,
            kind = LocalOrderManualDiscountKindV1.PERCENT_BPS,
            value = 2_000L,
            portionIds = listOf(id(51)),
        )
        val (adjustmentsAgain, _) = buildManualDiscountAdjustment(
            quoteId = id(60),
            quoteRevision = Revision(0),
            currency = Currency.EGP,
            kind = LocalOrderManualDiscountKindV1.PERCENT_BPS,
            value = 2_000L,
            portionIds = listOf(id(51)),
        )
        assertEquals(adjustments, adjustmentsAgain)
        assertNotNull(adjustments.singleOrNull())

        val snapshot = OperationalPricingEngine.calculate(
            PricingRequest(
                snapshotId = id(60),
                revision = Revision(0),
                currency = Currency.EGP,
                lines = listOf(
                    ResolvedPriceLine(
                        lineId = id(50),
                        portionId = id(51),
                        priceRevision = Revision(1),
                        quantity = Quantity(baseUnit, 2, 0),
                        unitPrice = UnitPrice.parse(Currency.EGP, "50.00"),
                        inclusion = TaxInclusion.INCLUSIVE,
                        tax = TaxSnapshot(id(21), Revision(1), "ZERO", PercentageRate.parse("0")),
                        discountLimits = limits,
                    ),
                ),
                adjustments = adjustments,
                discountLimits = limits,
            ),
        )
        assertEquals(Money(Currency.EGP, 10_000L), snapshot.beforeDiscountPayable)
        assertEquals(Money(Currency.EGP, 2_000L), snapshot.advertisedDiscount)
        assertEquals(Money(Currency.EGP, 8_000L), snapshot.payable)
    }
}
