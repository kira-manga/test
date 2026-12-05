package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryPhysicalCellV2
import com.ukkera.pos.security.NativeHistoryPhysicalRowV2
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Self-authored supporting checks over synthetic capture images. */
class RuntimeStockProjectionChangesSupportingTest {
    private val scope = BranchScope(id(1), id(2), id(3))
    private val key = AggregateKey(StockRelationalKindsV2.POSITION, id(4))
    private val producer = OperationId(id(5).value)
    private val sku = id(6)
    private val warehouse = id(7)
    private val payload = "synthetic stock payload".encodeToByteArray()
    private val digest = sha256(payload)
    private val projection = StockRelationalProjection(StockCanonicalProjectionV2 { _, row ->
        StockIndexRecordV2.Position(StockIndexIdentityV2(row.key, row.revision, producer, row.digest),
            sku, warehouse, 1, null, 1, null, null, null)
    })

    @Test fun exactInsertAndUpdatePairInEitherCaptureOrder() {
        val insertion = RuntimeStockProjectionChanges(scope, projection)
        insertion.record(selector())
        insertion.record(aggregate())
        insertion.requireComplete()

        val update = RuntimeStockProjectionChanges(scope, projection)
        update.record(aggregate(generation = 2), aggregate())
        update.record(selector(generation = 2), selector())
        update.requireComplete()
    }

    @Test fun eitherUnpairedSideRefuses() {
        for (row in listOf(aggregate(), selector())) {
            val changes = RuntimeStockProjectionChanges(scope, projection)
            changes.record(row)
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { changes.requireComplete() }
        }
    }

    @Test fun rejectsWrongCoordinateOrScope() {
        val changes = RuntimeStockProjectionChanges(scope, projection)
        changes.record(aggregate())
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { changes.record(selector(warehouseId = id(8))) }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { changes.record(selector(rowScope = scope.copy(branchId = id(8)))) }
    }

    @Test fun rejectsAnotherMutationAfterThePairClosed() {
        val changes = RuntimeStockProjectionChanges(scope, projection)
        changes.record(aggregate())
        changes.record(selector())
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { changes.record(selector(generation = 2), selector()) }
    }

    private fun RuntimeStockProjectionChanges.record(after: NativeHistoryPhysicalRowV2,
        before: NativeHistoryPhysicalRowV2? = null) {
        val mutation = if (before == null) RuntimeHistoryMutationKindV2.INSERT else RuntimeHistoryMutationKindV2.UPDATE
        try { capture(after.table, mutation.tag, before, after) }
        finally { before?.clear(); after.clear() }
    }

    private fun aggregate(generation: Long = 1) = NativeHistoryPhysicalRowV2(RuntimeHistoryTableV2.AGGREGATE, 1,
        listOf(text(scope.storageKey()), text(key.kind), text(key.id.value), number(generation),
            text(StockRelationalKindsV2.schema(key.kind)), NativeHistoryPhysicalCellV2.Blob(payload), text(digest.value)))

    private fun selector(generation: Long = 1, warehouseId: DomainId = warehouse, rowScope: BranchScope = scope) =
        NativeHistoryPhysicalRowV2(RuntimeHistoryTableV2.STOCK_POSITION, 1,
            listOf(text(rowScope.storageKey()), text(key.kind), text(key.id.value), number(generation),
                text(producer.value), text(digest.value), text(sku.value), text(warehouseId.value), number(1),
                text(""), number(1), text(""), text(""), NativeHistoryPhysicalCellV2.Null, number(Long.MAX_VALUE)))

    private fun text(value: String) = NativeHistoryPhysicalCellV2.Text(value.encodeToByteArray())
    private fun number(value: Long) = NativeHistoryPhysicalCellV2.Integer(value)
    private fun id(value: Int) = DomainId("00000000-0000-4000-8000-${value.toString().padStart(12, '0')}")
}
