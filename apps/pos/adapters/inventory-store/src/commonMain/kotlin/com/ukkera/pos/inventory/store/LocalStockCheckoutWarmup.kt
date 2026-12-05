package com.ukkera.pos.inventory.store

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import kotlin.concurrent.Volatile

@Volatile
private var stockCheckoutCodecsWarmed: Boolean = false

/**
 * Pure in-memory JVM warmup executing real encode/decode round-trips on the hot inventory
 * relational serialization codecs once per process. Zero DB/file IO, zero state or authority.
 */
public fun warmInventoryCheckoutCodecs() {
    if (stockCheckoutCodecsWarmed) return
    stockCheckoutCodecsWarmed = true
    val id1 = DomainId("019ad62c-d830-7000-8000-000000000001")
    val id2 = DomainId("019ad62c-d830-7000-8000-000000000002")
    val id3 = DomainId("019ad62c-d830-7000-8000-000000000003")
    val id4 = DomainId("019ad62c-d830-7000-8000-000000000004")
    val op1 = OperationId(id1.value)
    val hexA = "a".repeat(64)
    val hexB = "b".repeat(64)
    val qty = Quantity(id2, 10, 0)
    val money = Money(Currency.EGP, 4_000)
    val profile = StockProfileWireV2(2, true)
    val rowEffect = StockRowEffectV2Wire("stock.position", id1, Revision(1), hexA, hexB)
    val adminResult = StockAdminResultV2Wire(2, id1, 1)
    val quantity = StockQuantityV2Wire(qty)
    val scope = StockScopeWire(id1, id2, id3)
    val producer = StockProducerWire(op1, "sales.collection.stock", 2, id4, hexA)
    val previous = StockPreviousWire(op1, Revision(0), hexB)
    val poolRef = StockPoolRefWire(id1, id2)
    val posKey = PositionKeyV2Wire(id1, id2, 1, null, 1, null, null)
    val pool = PoolV2Wire(poolRef, Revision(1), qty, money, 1L)
    val binding = BindingV2Wire(id1, Revision(0), id2, id4, 1)
    val alloc = AllocationV2Wire(id3, id4, posKey, Quantity(id2, 1, 0))
    val bodies: List<StockBodyV2Wire> = listOf(
        StockBodyV2Wire.Position(PositionV2Wire(posKey, qty, 1, null, null)),
        StockBodyV2Wire.Pool(pool),
        StockBodyV2Wire.Reservation(ReservationV2Wire(id3, binding, Revision(1), 1, null, 1L, 0L, null), id4, Revision(1)),
        StockBodyV2Wire.Allocation(id3, alloc),
        StockBodyV2Wire.Issue(IssueV2Wire(id3, id4, binding, 1, Revision(1), 1L, money, null, emptyList(), emptyList(), null)),
        StockBodyV2Wire.IssueSlice(id3, alloc, money, Quantity(id2, 0, 0)),
        StockBodyV2Wire.ValueEvent(poolRef, id3, 1L, 2, pool, pool, Quantity(id2, -1, 0), Money(Currency.EGP, -400), Money(Currency.EGP, -400), 1L, id3),
        StockBodyV2Wire.ValueSlice(poolRef, id3, id4, 1L, id3, id3, Quantity(id2, 1, 0), Money(Currency.EGP, 400)),
        StockBodyV2Wire.Posting(1L, 128L, hexA, 1L, 128L, hexB, hexA),
    )
    val record = StockRecordV2Wire(2, scope, "stock.position", id1, Revision(1), producer, previous, "{}")
    repeat(256) {
        stockDecode(stockEncode(profile, StockProfileWireV2.serializer()), StockProfileWireV2.serializer())
        stockDecode(stockEncode(rowEffect, StockRowEffectV2Wire.serializer()), StockRowEffectV2Wire.serializer())
        stockDecode(stockEncode(adminResult, StockAdminResultV2Wire.serializer()), StockAdminResultV2Wire.serializer())
        stockDecode(stockEncode(quantity, StockQuantityV2Wire.serializer()), StockQuantityV2Wire.serializer())
        stockDecode(stockEncode(record, StockRecordV2Wire.serializer()), StockRecordV2Wire.serializer())
        for (body in bodies) {
            stockDecode(stockEncode(body, StockBodyV2Wire.serializer()), StockBodyV2Wire.serializer())
        }
    }
}
