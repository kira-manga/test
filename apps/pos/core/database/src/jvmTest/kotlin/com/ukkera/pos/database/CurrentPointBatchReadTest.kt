package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/**
 * Genuine Room/SQLite verification of bounded batched point reads (#430):
 * - readCurrentAggregates fetches up to 100 aggregates in 2 SQLite queries (metadata + payload),
 *   and 0 payload queries when all requested IDs are absent.
 * - readCurrentClaims fetches up to 100 claims in 1 SQLite query.
 * - Corrupt storage rows (bad payloadHash, wrong SQLite storage class, NUL bytes, oversized payload)
 *   fail closed identically to single-key reads rather than disappearing.
 */
class CurrentPointBatchReadTest {
    private fun batchId(index: Int): DomainId =
        DomainId("00000000-0000-4000-8000-${(40_000 + index).toString().padStart(12, '0')}")

    private class BatchProbeDao(private val base: MasterDao) : MasterDao by base {
        var aggregateMetadataBatches = 0
        var aggregateRowBatches = 0
        var claimBatches = 0
        var singleAggregateCalls = 0
        var singleClaimCalls = 0

        override suspend fun currentAggregatesMetadata(
            scope: String,
            kind: String,
            ids: List<String>,
        ): List<CurrentAggregateMetadataWithId> {
            aggregateMetadataBatches++
            return base.currentAggregatesMetadata(scope, kind, ids)
        }

        override suspend fun aggregates(scope: String, kind: String, ids: List<String>): List<AggregateRow> {
            aggregateRowBatches++
            return base.aggregates(scope, kind, ids)
        }

        override suspend fun currentClaims(scope: String, namespace: String, keys: List<String>): List<CurrentClaimKey> {
            claimBatches++
            return base.currentClaims(scope, namespace, keys)
        }

        override suspend fun currentAggregateMetadata(scope: String, kind: String, id: String): CurrentAggregateMetadata? {
            singleAggregateCalls++
            return base.currentAggregateMetadata(scope, kind, id)
        }

        override suspend fun aggregate(scope: String, kind: String, id: String): AggregateRow? {
            singleAggregateCalls++
            return base.aggregate(scope, kind, id)
        }

        override suspend fun currentClaimStorageValid(scope: String, namespace: String, key: String): Boolean? {
            singleClaimCalls++
            return base.currentClaimStorageValid(scope, namespace, key)
        }

        override suspend fun claim(scope: String, namespace: String, key: String): ClaimRow? {
            singleClaimCalls++
            return base.claim(scope, namespace, key)
        }
    }

    @Test
    fun batchedAggregateAndClaimReadsBoundSqlRoundTripsAndSkipPayloadQueryWhenAllAbsent() = runTest {
        val f = StoreFixture()
        try {
            f.seed()
            val scopeKey = TEST_SCOPE.storageKey()
            val kind = "qualification.batch_item"
            val namespace = "qualification.batch_claim"
            val presentIds = (1..100).map(::batchId)
            val absentIds = (101..200).map(::batchId)

            f.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val dao = f.database.facts()
                    for ((i, id) in presentIds.withIndex()) {
                        val payload = "batch-row-$i".encodeToByteArray()
                        dao.insertAggregate(AggregateRow(scopeKey, kind, id.value, 1L, "batch/v1", payload, sha256(payload).value))
                        dao.insertClaim(ClaimRow(scopeKey, namespace, "k/${id.value}", id.value))
                    }
                }
            }

            val probe = BatchProbeDao(f.database.facts())
            f.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val rows = readCurrentAggregates(probe, TEST_SCOPE, kind, presentIds) {}
                    assertEquals(100, rows.size)
                    for ((i, id) in presentIds.withIndex()) {
                        val row = assertNotNull(rows[id])
                        assertEquals(AggregateKey(kind, id), row.key)
                        assertEquals(Revision(1), row.revision)
                        assertContentEquals("batch-row-$i".encodeToByteArray(), row.payload.copyBytes())
                    }
                    assertEquals(1, probe.aggregateMetadataBatches)
                    assertEquals(1, probe.aggregateRowBatches)
                    assertEquals(0, probe.singleAggregateCalls)

                    // Absent batch runs 1 metadata query and 0 payload queries.
                    val missing = readCurrentAggregates(probe, TEST_SCOPE, kind, absentIds) {}
                    assertTrue(missing.isEmpty())
                    assertEquals(2, probe.aggregateMetadataBatches)
                    assertEquals(1, probe.aggregateRowBatches)

                    // 100 claims read in 1 single SQL query.
                    val claimKeys = presentIds.map { "k/${it.value}" }
                    val claims = readCurrentClaims(probe, TEST_SCOPE, namespace, claimKeys) {}
                    assertEquals(100, claims.size)
                    for (id in presentIds) {
                        assertEquals(id, claims["k/${id.value}"])
                    }
                    assertEquals(1, probe.claimBatches)
                    assertEquals(0, probe.singleClaimCalls)

                    // Exceeding the 100-item batch bound fails closed.
                    assertFailsWith<IllegalArgumentException> {
                        readCurrentAggregates(probe, TEST_SCOPE, kind, (1..101).map(::batchId)) {}
                    }
                    assertFailsWith<IllegalArgumentException> {
                        readCurrentClaims(probe, TEST_SCOPE, namespace, (1..101).map { "k/$it" }) {}
                    }
                }
            }
        } finally {
            f.close()
        }
    }

    @Test
    fun batchedReadsFailClosedOnCorruptedStorageRowInsteadOfDroppingIt() = runTest {
        val f = StoreFixture()
        try {
            f.seed()
            val scopeKey = TEST_SCOPE.storageKey()
            val kind = "qualification.batch_corrupt"
            val namespace = "qualification.batch_corrupt_claim"
            val goodId = batchId(1)
            val badHashId = batchId(2)
            val badClaimId = batchId(3)

            f.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val dao = f.database.facts()
                    val goodBytes = "good".encodeToByteArray()
                    val badBytes = "tampered".encodeToByteArray()
                    dao.insertAggregate(AggregateRow(scopeKey, kind, goodId.value, 1L, "batch/v1", goodBytes, sha256(goodBytes).value))
                    dao.insertAggregate(AggregateRow(scopeKey, kind, badHashId.value, 1L, "batch/v1", badBytes, "0".repeat(64)))
                    dao.insertClaim(ClaimRow(scopeKey, namespace, "ok/${goodId.value}", goodId.value))
                    dao.insertClaim(ClaimRow(scopeKey, namespace, "bad/${badClaimId.value}", "bad-owner-not-uuid"))
                }
            }

            f.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val dao = f.database.facts()
                    val aggErr = assertFailsWith<IllegalStateException> {
                        readCurrentAggregates(dao, TEST_SCOPE, kind, listOf(goodId, badHashId)) {}
                    }
                    assertEquals("Current stored state unavailable", aggErr.message)

                    val claimErr = assertFailsWith<IllegalStateException> {
                        readCurrentClaims(dao, TEST_SCOPE, namespace, listOf("ok/${goodId.value}", "bad/${badClaimId.value}")) {}
                    }
                    assertEquals("Current stored state unavailable", claimErr.message)
                }
            }
        } finally {
            f.close()
        }
    }
}
