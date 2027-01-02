package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class Wave19InventoryStoreReliabilityTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private fun op(n: Int): OperationId = OperationId("20000000-0000-4000-8000-${n.toString().padStart(12, '0')}")

    @Test
    fun mapInventoryRejectionAndMapStockBusinessFailureCoverAllFailures() {
        for (failure in InventoryFailure.entries) {
            val mapped = mapInventoryRejection(InventoryRejection(failure, "test-$failure"))
            assertNotNull(mapped, "InventoryFailure.$failure must map to a LocalStockFailure")
            if (failure == InventoryFailure.WRONG_SCOPE) {
                assertEquals(LocalStockFailure.WRONG_SCOPE, mapped)
                assertNull(mapStockBusinessFailure(InventoryRejection(failure, "scope")))
            } else {
                assertEquals(mapped, mapStockBusinessFailure(InventoryRejection(failure, "business-$failure")))
            }
        }
        for (failure in LocalStockFailure.entries) {
            val result = mapStockBusinessFailure(LocalStockRejected(failure))
            if (failure in stockUncertainFailures) assertNull(result) else assertEquals(failure, result)
        }
        assertEquals(LocalStockFailure.BOUND_EXCEEDED, mapStockBusinessFailure(LocalStockHydrationCapacityUnavailable()))
        assertNull(mapStockBusinessFailure(IllegalStateException("unrelated")))
        assertNull(mapStockBusinessFailure(CancellationException("cancelled")))
    }

    @Test
    fun receiptGuardRethrowsCancellationException() {
        assertFailsWith<CancellationException> {
            receiptGuard { throw CancellationException("cancelled-by-caller") }
        }
    }

    @Test
    fun creditReplacementStockEnforcesLotForExpiryAndInheritsQuarantineSafety() = runTest {
        val scope = BranchScope(id(1), id(2), id(3))
        val skuId = id(10)
        val warehouseId = id(11)
        val otherWarehouseId = id(12)
        val unitId = id(13)
        val lotId = id(14)
        val now = UtcInstant.parseCanonical("2026-06-15T12:00:00Z")
        val futureExpiry = UtcInstant.parseCanonical("2026-07-15T00:00:00Z")
        val invScope = InventoryScope(scope.companyId, scope.branchId)
        val producer = StockProducerWire(op(1), "local.stock.v2", 1, id(20), sha256("p".encodeToByteArray()).value)

        fun fakeRecord(body: StockRelationalBody): StockRelationalRecordV2 {
            val key = stockKey(body)
            return StockRelationalRecordV2(
                key = key,
                generation = Revision(1),
                schema = "test/v1",
                payload = StoredBytes(byteArrayOf(1)),
                digest = sha256(byteArrayOf(1)),
                producer = StreamedProducerIdentityV2(op(1), CommandKey("local.stock.v2", 1), id(20), PayloadDigest(producer.digest)),
                previous = null,
                body = body,
            )
        }

        fun makeAccess(existingPositions: List<StockPosition>): LocalStockProductionAccess {
            val itemBody = StockRelationalBody.Item(skuId, unitId, 0, serialized = false)
            val rows = linkedMapOf<AggregateKey, StockRelationalRecordV2>(stockKey(itemBody) to fakeRecord(itemBody))
            existingPositions.forEach { pos -> rows[LocalStockRelationalProfileV2.positionKey(pos.key)] = fakeRecord(StockRelationalBody.Position(pos)) }
            val claims = mapOf(LocalStockStoreProfile.itemClaim(skuId) to skuId)
            val fake = object : ProductionStockAccess {
                override val scope: BranchScope = scope
                override val operationId: OperationId = op(2)
                override val actorId: DomainId = id(21)
                override val now: UtcInstant = now
                override val producer: StockProducerWire = producer
                override suspend fun companionAggregate(key: AggregateKey): LocalStockCompanionRow? = null
                override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? = rows[key]
                override suspend fun document(key: AggregateKey): StoredAggregate? = null
                override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
                override suspend fun current(stamp: LocalStockSourceStamp) = Unit
                override suspend fun absent(key: AggregateKey) = Unit
                override suspend fun arrivalV2NegativeProfile(): Boolean = false
                override suspend fun enforcesReplacementArrivalAbsence(): Boolean = false
                override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
                    when (query) {
                        is StockQueryV2.SkuPositions -> existingPositions
                            .filter { it.key.pool.skuId == query.skuId }
                            .forEach { consume(rows.getValue(LocalStockRelationalProfileV2.positionKey(it.key))) }
                        is StockQueryV2.Positions -> existingPositions
                            .filter { it.key.pool.skuId == query.skuId && it.key.pool.warehouseId == query.warehouseId }
                            .forEach { consume(rows.getValue(LocalStockRelationalProfileV2.positionKey(it.key))) }
                        else -> Unit
                    }
                }
            }
            return LocalStockProductionAccess(fake)
        }

        // 1. Unlotted replacement with expiresAt != null MUST reject with INVALID_LOT
        val unlottedRejected = assertFailsWith<LocalStockRejected> {
            makeAccess(emptyList()).creditReplacementStock(
                skuId = skuId,
                warehouseId = warehouseId,
                quantity = Quantity(unitId, 2, 0),
                value = Money(Currency.EGP, 2_000),
                custody = StockCustody.RELEASED,
                lotId = null,
                serialId = null,
                expiresAt = futureExpiry,
                sourceEventId = id(100),
                sliceOwnerId = id(101),
            )
        }
        assertEquals(LocalStockFailure.INVALID_LOT, unlottedRejected.failure)

        // 2. Existing RECALLED lot in another warehouse:
        //    - RELEASED replacement MUST reject with UNSAFE_STOCK
        //    - QUARANTINE replacement succeeds and inherits StockSafety.RECALLED (never CLEAR!)
        val recalledOther = StockPosition(
            key = StockPositionKey(StockPoolKey(invScope, skuId, otherWarehouseId), lotId, StockCustody.RELEASED, null),
            onHand = Quantity(unitId, 3, 0),
            safety = StockSafety.RECALLED,
            expiresAtEpochMillis = futureExpiry.value.toEpochMilliseconds(),
        )
        val releasedRejected = assertFailsWith<LocalStockRejected> {
            makeAccess(listOf(recalledOther)).creditReplacementStock(
                skuId = skuId,
                warehouseId = warehouseId,
                quantity = Quantity(unitId, 1, 0),
                value = Money(Currency.EGP, 1_000),
                custody = StockCustody.RELEASED,
                lotId = lotId,
                serialId = null,
                expiresAt = futureExpiry,
                sourceEventId = id(102),
                sliceOwnerId = id(103),
            )
        }
        assertEquals(LocalStockFailure.UNSAFE_STOCK, releasedRejected.failure)

        val quarantineAccess = makeAccess(listOf(recalledOther))
        quarantineAccess.creditReplacementStock(
            skuId = skuId,
            warehouseId = warehouseId,
            quantity = Quantity(unitId, 1, 0),
            value = Money(Currency.EGP, 1_000),
            custody = StockCustody.QUARANTINE,
            lotId = lotId,
            serialId = null,
            expiresAt = futureExpiry,
            sourceEventId = id(104),
            sliceOwnerId = id(105),
        )
        val expectedPosKey = LocalStockRelationalProfileV2.positionKey(
            StockPositionKey(StockPoolKey(invScope, skuId, warehouseId), lotId, StockCustody.QUARANTINE, null),
        )
        val written = quarantineAccess.records[expectedPosKey] as StockRelationalBody.Position
        assertEquals(StockSafety.RECALLED, written.value.safety)

        // 3. Existing EXPIRED lot in another warehouse -> QUARANTINE replacement inherits StockSafety.EXPIRED
        val expiredOther = recalledOther.copy(safety = StockSafety.EXPIRED)
        val expiredQuarantineAccess = makeAccess(listOf(expiredOther))
        expiredQuarantineAccess.creditReplacementStock(
            skuId = skuId,
            warehouseId = warehouseId,
            quantity = Quantity(unitId, 1, 0),
            value = Money(Currency.EGP, 1_000),
            custody = StockCustody.QUARANTINE,
            lotId = lotId,
            serialId = null,
            expiresAt = futureExpiry,
            sourceEventId = id(106),
            sliceOwnerId = id(107),
        )
        val writtenExpired = expiredQuarantineAccess.records[expectedPosKey] as StockRelationalBody.Position
        assertEquals(StockSafety.EXPIRED, writtenExpired.value.safety)
    }
}
