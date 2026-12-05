package com.ukkera.pos.pricing

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import kotlin.concurrent.Volatile

@Volatile
private var pricingCheckoutCodecsWarmed: Boolean = false

/**
 * Pure in-memory JVM warmup running real pricing calculation and StoredPricingSnapshotCodec
 * encode/decode round-trips once per process. Zero DB/file IO, zero retained state or authority.
 */
public fun warmPricingCheckoutCodecs(): String {
    val id1 = DomainId("019ad62c-d830-7000-8000-000000000201")
    val id2 = DomainId("019ad62c-d830-7000-8000-000000000202")
    val id3 = DomainId("019ad62c-d830-7000-8000-000000000203")
    val id4 = DomainId("019ad62c-d830-7000-8000-000000000204")
    val id5 = DomainId("019ad62c-d830-7000-8000-000000000205")
    val tax = TaxSnapshot(id1, Revision(1), "WARMUP14", PercentageRate.parse("14"))
    val line = ResolvedPriceLine(
        id2,
        id3,
        Revision(1),
        Quantity(id4, 1, 0),
        UnitPrice.parse(Currency.EGP, "100"),
        TaxInclusion.EXCLUSIVE,
        tax,
        DiscountLimits.none(Currency.EGP),
    )
    val request = PricingRequest(id5, Revision(0), Currency.EGP, listOf(line), emptyList())
    val snapshot = OperationalPricingEngine.calculate(request)
    val encoded = StoredPricingSnapshotCodec.encode(snapshot)
    if (pricingCheckoutCodecsWarmed) return encoded
    pricingCheckoutCodecsWarmed = true
    repeat(128) {
        val calc = OperationalPricingEngine.calculate(request)
        StoredPricingSnapshotCodec.decode(StoredPricingSnapshotCodec.encode(calc))
    }
    return encoded
}
