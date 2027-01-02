package com.ukkera.pos.inventory

import com.ukkera.pos.types.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class Wave19PurchasingTaxCurrencyTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")

    @Test
    fun calculatedTaxUsesCurrencyFractionDigitsForZeroTwoAndThreeDecimalCurrencies() {
        // 0-decimal currency arithmetic (e.g. JPY-like 0 fraction digits): 1000 * 10% = 100
        assertEquals(100L, calculatedPurchaseTaxMinor(netMinor = 1_000L, fractionDigits = 0, rate = PercentageRate.parse("10")))
        // 0-decimal rounding half-up: 105 * 10% = 10.5 -> 11
        assertEquals(11L, calculatedPurchaseTaxMinor(netMinor = 105L, fractionDigits = 0, rate = PercentageRate.parse("10")))

        val each = id(1)
        val units = PurchaseUnitsV1(id(2), each, each, 0, null, null, UnitConversionRate.ratio(1, 1))
        val tax15 = PurchaseTaxV1(id(3), Revision(1), "VAT15", PercentageRate.parse("15"))

        // 2-decimal currency (EGP): 100.00 EGP * 15% = 15.00 EGP (1500 minor)
        val egpGoods = PurchaseGoodsV1(
            skuId = id(4),
            supplierItemReference = "SUP-EGP",
            units = units,
            quantity = Quantity(each, 1, 0),
            unitPrice = UnitPrice.parse(Currency.EGP, "100.00"),
            discount = PercentageRate.parse("0"),
            tax = tax15,
            net = Money(Currency.EGP, 10_000),
            taxAmount = Money(Currency.EGP, 1_500),
        )
        assertEquals(Money(Currency.EGP, 1_500), egpGoods.calculatedTax())
        assertTrue(egpGoods.amountsAgree())

        // 3-decimal currency (KWD): 100.000 KWD (100_000 fils) * 15% = 15.000 KWD (15_000 fils, NOT 150_000!)
        val kwdGoods = PurchaseGoodsV1(
            skuId = id(4),
            supplierItemReference = "SUP-KWD",
            units = units,
            quantity = Quantity(each, 1, 0),
            unitPrice = UnitPrice.parse(Currency.KWD, "100.000"),
            discount = PercentageRate.parse("0"),
            tax = tax15,
            net = Money(Currency.KWD, 100_000),
            taxAmount = Money(Currency.KWD, 15_000),
        )
        assertEquals(Money(Currency.KWD, 100_000), kwdGoods.calculatedNet())
        assertEquals(Money(Currency.KWD, 15_000), kwdGoods.calculatedTax())
        assertTrue(kwdGoods.amountsAgree())

        // Order total in 3-decimal currency preserves exact KWD totals
        val po = PurchaseOrderV1(
            id = id(10),
            supplierId = id(11),
            reference = "PO-KWD-1",
            orderDate = BusinessDate(LocalDate(2026, 6, 15)),
            expectedDelivery = null,
            paymentTerms = "NET30",
            validFrom = UtcInstant.parseCanonical("2026-06-15T00:00:00Z"),
            validUntil = null,
            lines = listOf(PurchaseOrderLineV1(id(12), id(13), PurchaseReceiptCostBasisV1.NET_GOODS_ONLY, false, null, kwdGoods)),
            charges = emptyList(),
        )
        assertEquals(Money(Currency.KWD, 115_000), po.total())
    }
}
