package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Self-authored supporting tests for single-query batched [StockRelationalDao] reads and
 * lockstep paged [StockRelationalProjection.census] across multi-page boundaries and
 * adversarial fail-closed corruption scenarios.
 */
class StockRelationalDaoBatchingSupportingTest {
    private val skuId = testId(9001)
    private val warehouseId = testId(9002)
    private val producer = OperationId(testId(9003).value)
    private val schema = StockRelationalKindsV2.schema(StockRelationalKindsV2.POSITION)

    private fun testProjection(): StockRelationalProjection = StockRelationalProjection(
        StockCanonicalProjectionV2 { _, row ->
            if (row.key.kind != StockRelationalKindsV2.POSITION) return@StockCanonicalProjectionV2 null
            StockIndexRecordV2.Position(
                identity = StockIndexIdentityV2(row.key, row.revision, producer, row.digest),
                skuId = skuId,
                warehouseId = warehouseId,
                ownership = 1,
                ownerId = null,
                custody = 1,
                lotId = row.key.id,
                serialId = null,
                expiryMillis = null,
            )
        },
    )

    private suspend fun insertPositionPair(
        connection: Transactor,
        dao: StockRelationalDao,
        projection: StockRelationalProjection,
        recordId: DomainId,
        payloadBytes: ByteArray = "pos-$recordId".encodeToByteArray(),
        insertIndex: Boolean = true,
    ): StoredAggregate {
        val key = AggregateKey(StockRelationalKindsV2.POSITION, recordId)
        val digest = sha256(payloadBytes)
        connection.usePrepared(
            "INSERT INTO main.aggregate_state (scope,kind,id,revision,schema,payload,payloadHash) VALUES(?,?,?,?,?,?,?)",
        ) { s ->
            s.bindText(1, TEST_SCOPE.storageKey())
            s.bindText(2, key.kind)
            s.bindText(3, key.id.value)
            s.bindLong(4, 1L)
            s.bindText(5, schema)
            s.bindBlob(6, payloadBytes)
            s.bindText(7, digest.value)
            check(!s.step())
        }
        val stored = StoredAggregate(key, Revision(1), schema, StoredBytes(payloadBytes), digest)
        if (insertIndex) {
            val projected = checkNotNull(projection.project(TEST_SCOPE, stored))
            dao.replaceIndex(projected, null)
        }
        return stored
    }

    @Test
    fun multiPageCensusPointReadAndPaginationMatchExactly() = runTest {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val owner = fixture.store()
            val projection = testProjection()
            val total = STOCK_SQL_PAGE_V2 + 12 // 140 rows -> spans 2 full+partial pages
            val expectedIds = (1..total).map { testId(10_000 + it) }
            fixture.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(9100), connection, currentCoroutineContext())
                    val dao = StockRelationalDao(loan)
                    for (id in expectedIds) {
                        insertPositionPair(connection, dao, projection, id)
                    }

                    // Full bidirectional census across > 1 page.
                    projection.census(dao)
                    assertEquals(total.toLong(), dao.validatedIndexCount())

                    // Single-query point aggregate + index reads.
                    val firstKey = AggregateKey(StockRelationalKindsV2.POSITION, expectedIds.first())
                    val loaded = assertNotNull(dao.aggregate(firstKey))
                    assertEquals(firstKey, loaded.key)
                    assertEquals(projection.project(TEST_SCOPE, loaded), dao.index(firstKey))
                    assertNull(dao.aggregate(AggregateKey(StockRelationalKindsV2.POSITION, testId(99_999))))
                    assertNull(dao.index(AggregateKey(StockRelationalKindsV2.POSITION, testId(99_999))))

                    // Cursor pagination across the 128-row page boundary.
                    val query = StockQueryV2.Positions(skuId, warehouseId)
                    val observed = mutableListOf<DomainId>()
                    var cursor: StockPageCursor? = null
                    var pageCount = 0
                    do {
                        val page = dao.page(query, cursor)
                        pageCount++
                        observed += page.records.map { it.identity.key.id }
                        cursor = page.next
                    } while (cursor != null)
                    assertEquals(2, pageCount)
                    assertEquals(expectedIds.sortedBy { it.value }, observed)

                    loan.prepareNormalReturn()
                    loan.finishNow()
                }
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun rejectsOversizedPayloadAndHashMismatchFailClosed() = runTest {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val owner = fixture.store()
            val projection = testProjection()
            val oversizedId = testId(20_001)
            val oversizedBytes = ByteArray(MAX_STORED_BYTES + 1) { 0x5A }
            val oversizedDigest = sha256(oversizedBytes)
            fixture.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    connection.usePrepared(
                        "INSERT INTO main.aggregate_state (scope,kind,id,revision,schema,payload,payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, TEST_SCOPE.storageKey())
                        s.bindText(2, StockRelationalKindsV2.POSITION)
                        s.bindText(3, oversizedId.value)
                        s.bindLong(4, 1L)
                        s.bindText(5, schema)
                        s.bindBlob(6, oversizedBytes)
                        s.bindText(7, oversizedDigest.value)
                        check(!s.step())
                    }
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(9101), connection, currentCoroutineContext())
                    val dao = StockRelationalDao(loan)
                    assertFailsWith<IllegalStateException> {
                        dao.aggregate(AggregateKey(StockRelationalKindsV2.POSITION, oversizedId))
                    }
                    loan.abortBeforeReturn()
                }

                // Hash mismatch must also fail closed on both aggregate() and census().
                val badHashId = testId(20_002)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    connection.usePrepared("DELETE FROM main.aggregate_state WHERE id=?") { s ->
                        s.bindText(1, oversizedId.value)
                        check(!s.step())
                    }
                    val bytes = "tampered".encodeToByteArray()
                    val wrongHash = PayloadDigest("0".repeat(64))
                    connection.usePrepared(
                        "INSERT INTO main.aggregate_state (scope,kind,id,revision,schema,payload,payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, TEST_SCOPE.storageKey())
                        s.bindText(2, StockRelationalKindsV2.POSITION)
                        s.bindText(3, badHashId.value)
                        s.bindLong(4, 1L)
                        s.bindText(5, schema)
                        s.bindBlob(6, bytes)
                        s.bindText(7, wrongHash.value)
                        check(!s.step())
                    }
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(9102), connection, currentCoroutineContext())
                    val dao = StockRelationalDao(loan)
                    assertFailsWith<IllegalStateException> {
                        projection.census(dao)
                    }
                    loan.abortBeforeReturn()
                }
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun rejectsOrphanIndexAfterExactPageBoundaryAndMissingIndexAndForeignMalformedRow() = runTest {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val owner = fixture.store()
            val projection = testProjection()
            // Exact full page of 128 valid pairs, then add orphan index #129 strictly after page 1.
            val pageIds = (1..STOCK_SQL_PAGE_V2).map { testId(30_000 + it) }
            val orphanId = testId(39_999)
            fixture.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(9103), connection, currentCoroutineContext())
                    val dao = StockRelationalDao(loan)
                    for (id in pageIds) {
                        insertPositionPair(connection, dao, projection, id)
                    }
                    loan.prepareNormalReturn()
                    loan.finishNow()
                }
                // Inject orphan index row #129 without a matching aggregate_state row.
                connection.usePrepared("PRAGMA foreign_keys = OFF") { check(!it.step()) }
                try {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(9104), connection, currentCoroutineContext())
                        val dao = StockRelationalDao(loan)
                        val orphanKey = AggregateKey(StockRelationalKindsV2.POSITION, orphanId)
                        val orphanRecord = StockIndexRecordV2.Position(
                            identity = StockIndexIdentityV2(orphanKey, Revision(1), producer, sha256("orphan".encodeToByteArray())),
                            skuId = skuId,
                            warehouseId = warehouseId,
                            ownership = 1,
                            ownerId = null,
                            custody = 1,
                            lotId = orphanId,
                            serialId = null,
                            expiryMillis = null,
                        )
                        dao.replaceIndex(orphanRecord, null)
                        loan.prepareNormalReturn()
                        loan.finishNow()
                    }
                } finally {
                    connection.usePrepared("PRAGMA foreign_keys = ON") { check(!it.step()) }
                }
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(9105), connection, currentCoroutineContext())
                    val dao = StockRelationalDao(loan)
                    assertFailsWith<IllegalStateException> { projection.census(dao) }
                    loan.abortBeforeReturn()
                }

                // Remove orphan index; add aggregate with no matching index -> must fail closed.
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    connection.usePrepared("DELETE FROM main.stock_position_index_v2 WHERE recordId=?") { s ->
                        s.bindText(1, orphanId.value)
                        check(!s.step())
                    }
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(9106), connection, currentCoroutineContext())
                    val dao = StockRelationalDao(loan)
                    insertPositionPair(connection, dao, projection, testId(39_998), insertIndex = false)
                    assertFailsWith<IllegalStateException> { projection.census(dao) }
                    loan.abortBeforeReturn()
                }

                // Remove unpaired aggregate; insert foreign-scope malformed index row -> validatedIndexCount must fail closed.
                connection.usePrepared("PRAGMA foreign_keys = OFF") { check(!it.step()) }
                try {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        connection.usePrepared("DELETE FROM main.aggregate_state WHERE id=?") { s ->
                            s.bindText(1, testId(39_998).value)
                            check(!s.step())
                        }
                        val foreignScope = BranchScope(testId(80_001), testId(80_002), testId(80_003))
                        connection.usePrepared(
                            "INSERT INTO main.stock_position_index_v2 " +
                                "(scope,recordKind,recordId,aggregateGeneration,producerOperationId,payloadHash," +
                                "skuId,warehouseId,ownership,ownerId,custody,lotId,serialId,expiryMillis,expiryOrder) " +
                                "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        ) { s ->
                            s.bindText(1, foreignScope.storageKey())
                            s.bindText(2, StockRelationalKindsV2.POSITION)
                            s.bindText(3, "bad-short-id") // violates length 36
                            s.bindLong(4, 1L)
                            s.bindText(5, producer.value)
                            s.bindText(6, "0".repeat(64))
                            s.bindText(7, skuId.value)
                            s.bindText(8, warehouseId.value)
                            s.bindLong(9, 1L)
                            s.bindText(10, "")
                            s.bindLong(11, 1L)
                            s.bindText(12, "")
                            s.bindText(13, "")
                            s.bindNull(14)
                            s.bindLong(15, Long.MAX_VALUE)
                            check(!s.step())
                        }
                    }
                } finally {
                    connection.usePrepared("PRAGMA foreign_keys = ON") { check(!it.step()) }
                }
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(9107), connection, currentCoroutineContext())
                    val dao = StockRelationalDao(loan)
                    assertFailsWith<IllegalStateException> { projection.census(dao) }
                    loan.abortBeforeReturn()
                }
            }
        } finally {
            fixture.close()
        }
    }
}
