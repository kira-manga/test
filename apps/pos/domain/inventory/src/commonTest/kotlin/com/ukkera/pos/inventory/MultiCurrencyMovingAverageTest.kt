package com.ukkera.pos.inventory

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class MultiCurrencyMovingAverageTest {
    private val unitId = DomainId("00000000-0000-4000-8000-000000000020")
    private val scope = InventoryScope(
        DomainId("00000000-0000-4000-8000-000000000001"),
        DomainId("00000000-0000-4000-8000-000000000002"),
    )
    private val skuId = DomainId("00000000-0000-4000-8000-000000000003")
    private val whA = DomainId("00000000-0000-4000-8000-000000000004")
    private val whB = DomainId("00000000-0000-4000-8000-000000000005")
    private var seq = 100
    private fun nextId(): DomainId = DomainId("00000000-0000-4000-8000-${(seq++).toString().padStart(12, '0')}")
    private fun qty(n: Long): Quantity = Quantity(unitId, n, 0)

    @Test
    fun movingAverageAndLateCostAdjustmentWorkInUsdAndKwdAndValidateStoredState() {
        for ((currency, costs, lateDelta) in listOf(
            Triple(Currency.USD, 20_00L to 30_00L, 12_00L),
            Triple(Currency.KWD, 20_000L to 30_000L, 12_000L),
        )) {
            var state = MovingAverageState.empty(unitId, 0, currency)
            val firstReceiptId = nextId()
            state = MovingAveragePlanner.receive(state, state.revision, firstReceiptId, qty(10), Money(currency, costs.first)).next
            state = MovingAveragePlanner.receive(state, state.revision, nextId(), qty(10), Money(currency, costs.second)).next
            val issuePlan = MovingAveragePlanner.issue(state, state.revision, nextId(), listOf(ValueSliceRequest(nextId(), qty(5))))
            state = issuePlan.next

            val adjPlan = MovingAveragePlanner.adjustReceiptCost(
                state, state.revision, nextId(), nextId(), firstReceiptId, Money(currency, lateDelta),
            )
            state = adjPlan.next
            val adj = assertNotNull(adjPlan.linkedAdjustment)
            assertEquals(currency, adj.currency)
            assertEquals(currency, adj.heldDelta.currency)
            assertEquals(currency, adj.consumedDelta.currency)
            assertEquals(Money(currency, lateDelta * 3 / 4), adj.heldDelta)
            assertEquals(Money(currency, lateDelta / 4), adj.consumedDelta)

            // Stored snapshot round-trip + validation
            val stored = StoredMovingAverageState.from(state)
            val restored = stored.restore()
            validateStoredValuation(restored)
            assertEquals(currency, restored.currency)
            assertEquals(currency, restored.adjustments.single().currency)
            assertEquals(adj.heldDelta, restored.adjustments.single().heldDelta)
            assertEquals(adj.consumedDelta, restored.adjustments.single().consumedDelta)

            // Mixed currency receipt must be rejected
            val otherCurrency = if (currency == Currency.USD) Currency.KWD else Currency.USD
            assertFailsWith<InventoryRejection> {
                MovingAveragePlanner.receive(state, state.revision, nextId(), qty(1), Money(otherCurrency, 100))
            }
        }
    }

    @Test
    fun linkedTransferWorksInUsdAndKwdAndRejectsMixedCurrencyPools() {
        val poolAKey = StockPoolKey(scope, skuId, whA)
        val poolBKey = StockPoolKey(scope, skuId, whB)

        var src = MovingAverageState.empty(unitId, 0, Currency.KWD)
        val receiptId = nextId()
        src = MovingAveragePlanner.receive(src, src.revision, receiptId, qty(10), Money(Currency.KWD, 100_000)).next
        var dst = MovingAverageState.empty(unitId, 0, Currency.KWD)

        val (outPlan, inPlan) = LinkedMovingAveragePlanner.transfer(
            OwnedValuationPool(poolAKey, src),
            OwnedValuationPool(poolBKey, dst),
            transferId = nextId(),
            sourceEventId = nextId(),
            destinationEventId = nextId(),
            quantity = qty(4),
        )
        src = outPlan.next
        dst = inPlan.next
        assertEquals(Money(Currency.KWD, 60_000), src.carryingValue)
        assertEquals(Money(Currency.KWD, 40_000), dst.carryingValue)
        validateStoredValuation(StoredMovingAverageState.from(src).restore())
        validateStoredValuation(StoredMovingAverageState.from(dst).restore())

        // Cross-currency transfer must fail
        val usdDst = MovingAverageState.empty(unitId, 0, Currency.USD)
        assertFailsWith<InventoryRejection> {
            LinkedMovingAveragePlanner.transfer(
                OwnedValuationPool(poolAKey, src),
                OwnedValuationPool(poolBKey, usdDst),
                transferId = nextId(),
                sourceEventId = nextId(),
                destinationEventId = nextId(),
                quantity = qty(1),
            )
        }
    }
}
