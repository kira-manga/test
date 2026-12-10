package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.StockQueryV2
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.database.StreamedProducerIdentityV2
import com.ukkera.pos.inventory.CollectionBinding
import com.ukkera.pos.inventory.CollectionExposure
import com.ukkera.pos.inventory.InventoryIssueSlice
import com.ukkera.pos.inventory.InventoryPoolProjection
import com.ukkera.pos.inventory.InventoryScope
import com.ukkera.pos.inventory.InventoryValuationProjection
import com.ukkera.pos.inventory.StockAllocation
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.StockOwnership
import com.ukkera.pos.inventory.StockPoolKey
import com.ukkera.pos.inventory.StockPosition
import com.ukkera.pos.inventory.StockPositionKey
import com.ukkera.pos.inventory.ValueIssuePurpose
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Verifies call-local bounded deduplication inside [requireReceiptPoolBefore] (#642 / #280):
 * - Eliminates redundant 2x/3x `requireStockRetailIssueHistory`, `requireStockRetailHistoryEvent`,
 *   `requireStockRetailSliceHistory`, and `stockOriginalSliceEvent` walks on the same read snapshot.
 * - Preserves fail-closed rejection of PoolValues-only orphan events and digest-mutated re-reads.
 */
class LocalStockRelationalPoolHistoryDeduplicationTest {
    private val companyId = DomainId("10000000-0000-4000-8000-000000000001")
    private val branchId = DomainId("10000000-0000-4000-8000-000000000002")
    private val skuId = DomainId("10000000-0000-4000-8000-000000000003")
    private val warehouseId = DomainId("10000000-0000-4000-8000-000000000004")
    private val unitId = DomainId("10000000-0000-4000-8000-000000000005")
    private val actorId = DomainId("10000000-0000-4000-8000-000000000006")
    private val pool = StockPoolKey(InventoryScope(companyId, branchId), skuId, warehouseId, StockOwnership.CompanyOwned)
    private val positionKey = StockPositionKey(pool, lotId = null, custody = StockCustody.RELEASED, serialId = null)

    private fun qty(n: Long) = Quantity(unitId, n, 0)
    private fun egp(minor: Long) = Money(Currency.EGP, minor)
    private fun digest(tag: String): PayloadDigest = sha256(tag.encodeToByteArray())
    private fun producer(opTag: String, command: CommandKey): StreamedProducerIdentityV2 =
        StreamedProducerIdentityV2(OperationId(opTag), command, actorId, digest("sem-$opTag"))

    private fun record(
        key: AggregateKey,
        generation: Revision,
        producer: StreamedProducerIdentityV2,
        previous: StockPreviousWire?,
        body: StockRelationalBody,
        digestTag: String = "${key.kind}:${key.id.value}:${generation.value}",
    ): StockRelationalRecordV2 = StockRelationalRecordV2(
        key = key,
        generation = generation,
        schema = "stock.v2.test",
        payload = StoredBytes(digestTag.encodeToByteArray()),
        digest = digest(digestTag),
        producer = producer,
        previous = previous,
        body = body,
    )

    private class PoolFixture(
        val pool: StockPoolKey,
        val finalProjection: InventoryPoolProjection,
        val positionRow: StockRelationalRecordV2,
        val poolValues: MutableList<StockRelationalRecordV2>,
        val issueValues: MutableMap<DomainId, MutableList<StockRelationalRecordV2>>,
        val normals: MutableMap<AggregateKey, StockRelationalRecordV2>,
        val claims: MutableMap<ClaimKey, DomainId>,
        val refundedIssueId: DomainId,
        val unrefundedIssueId: DomainId,
        val unrefundedSliceKey: AggregateKey,
        val restoreEventRow: StockRelationalRecordV2,
    )

    private fun buildFixture(): PoolFixture {
        val normals = linkedMapOf<AggregateKey, StockRelationalRecordV2>()
        val claims = linkedMapOf<ClaimKey, DomainId>()
        val poolValues = mutableListOf<StockRelationalRecordV2>()
        val issueValues = linkedMapOf<DomainId, MutableList<StockRelationalRecordV2>>()

        fun putNormal(r: StockRelationalRecordV2): StockRelationalRecordV2 {
            normals[r.key] = r
            return r
        }

        val seed = InventoryPoolProjection(pool, Revision(1), qty(0), egp(0), 0)
        // Event 1: OPENING 10 units @ 1000 minor (100 minor/unit)
        val openSource = DomainId("20000000-0000-4000-8000-000000000001")
        val openAlloc = DomainId("20000000-0000-4000-8000-000000000002")
        val openProd = producer("30000000-0000-4000-8000-000000000001", LocalStockRelationalProfileV2.COMMAND)
        val openDelta = InventoryValuationProjection.receive(seed, qty(10), egp(1000))
        val openEventKey = stockValueEventKey(pool, openSource)
        val openEvent = putNormal(
            record(
                openEventKey,
                Revision(1),
                openProd,
                null,
                StockRelationalBody.ValueEvent(
                    pool, openSource, 1L, StockValueEventKind.OPENING,
                    seed, openDelta.after, openDelta.quantity, egp(1000), openDelta.value, 1L, null,
                ),
            ),
        )
        val openSlice = putNormal(
            record(
                stockValueSliceKey(openEventKey.id, openAlloc),
                Revision(1),
                openProd,
                null,
                StockRelationalBody.ValueSlice(pool, openSource, openEventKey.id, 1L, null, openAlloc, qty(10), egp(1000)),
            ),
        )

        var currentProj = openDelta.after
        val sliceRows = mutableListOf<StockRelationalRecordV2>()
        val eventAndSliceRows = mutableListOf<StockRelationalRecordV2>(openEvent, openSlice)

        // Create 3 retail sales (Issue 1 refunded, Issue 2 & Issue 3 unrefunded)
        val issueIds = listOf(
            DomainId("20000000-0000-4000-8000-000000000011"),
            DomainId("20000000-0000-4000-8000-000000000012"),
            DomainId("20000000-0000-4000-8000-000000000013"),
        )
        val allocIds = listOf(
            DomainId("20000000-0000-4000-8000-000000000021"),
            DomainId("20000000-0000-4000-8000-000000000022"),
            DomainId("20000000-0000-4000-8000-000000000023"),
        )
        val issueProducers = listOf(
            producer("30000000-0000-4000-8000-000000000011", LocalStockRelationalProfileV2.COLLECTION_COMMAND),
            producer("30000000-0000-4000-8000-000000000012", LocalStockRelationalProfileV2.COLLECTION_COMMAND),
            producer("30000000-0000-4000-8000-000000000013", LocalStockRelationalProfileV2.COLLECTION_COMMAND),
        )
        val returnSource = DomainId("20000000-0000-4000-8000-000000000099")
        val returnProd = producer("30000000-0000-4000-8000-000000000099", LocalStockRelationalProfileV2.RETURN_COMMAND)

        lateinit var unrefundedSliceKey: AggregateKey
        for (i in 0 until 3) {
            val issId = issueIds[i]
            val allocId = allocIds[i]
            val prod = issueProducers[i]
            val ordinal = 2L + i
            val isRefunded = i == 0
            claims[LocalStockStoreProfile.sourceClaim(issId)] = issId
            val binding = CollectionBinding(
                DomainId("20000000-0000-4000-8000-00000000003$i"),
                Revision(1),
                DomainId("20000000-0000-4000-8000-00000000004$i"),
                actorId,
                CollectionExposure.PAID,
            )
            val header = LocalStockIssueHeader(
                issId,
                DomainId("20000000-0000-4000-8000-00000000005$i"),
                binding,
                ValueIssuePurpose.RETAIL,
                if (isRefunded) Revision(2) else Revision(1),
                1L,
                egp(100),
                null,
                emptyList(),
                emptyList(),
                null,
            )
            putNormal(
                record(
                    LocalStockRelationalProfileV2.issueKey(issId),
                    if (isRefunded) Revision(2) else Revision(1),
                    if (isRefunded) returnProd else prod,
                    if (isRefunded) StockPreviousWire(prod.operationId, Revision(1), digest("prev-iss-$i").value) else null,
                    StockRelationalBody.Issue(header),
                ),
            )
            val slice = InventoryIssueSlice(
                issId,
                StockAllocation(allocId, DomainId("20000000-0000-4000-8000-00000000006$i"), positionKey, qty(1)),
                egp(100),
                if (isRefunded) qty(1) else qty(0),
            )
            val sliceRow = putNormal(
                record(
                    LocalStockRelationalProfileV2.issueSliceKey(issId, allocId),
                    if (isRefunded) Revision(2) else Revision(1),
                    if (isRefunded) returnProd else prod,
                    if (isRefunded) StockPreviousWire(prod.operationId, Revision(1), digest("prev-slice-$i").value) else null,
                    StockRelationalBody.IssueSlice(slice),
                ),
            )
            if (i == 1) unrefundedSliceKey = sliceRow.key
            sliceRows += sliceRow

            val issueDelta = InventoryValuationProjection.issue(currentProj, qty(1))
            val evKey = stockValueEventKey(pool, issId)
            val evRow = putNormal(
                record(
                    evKey,
                    Revision(1),
                    prod,
                    null,
                    StockRelationalBody.ValueEvent(
                        pool, issId, ordinal, StockValueEventKind.ISSUE,
                        currentProj, issueDelta.after, issueDelta.quantity, egp(-100), issueDelta.value, 1L, issId,
                    ),
                ),
            )
            val vsRow = putNormal(
                record(
                    stockValueSliceKey(evKey.id, allocId),
                    Revision(1),
                    prod,
                    null,
                    StockRelationalBody.ValueSlice(pool, issId, evKey.id, ordinal, issId, allocId, qty(1), egp(100)),
                ),
            )
            currentProj = issueDelta.after
            eventAndSliceRows += evRow
            eventAndSliceRows += vsRow
            issueValues[issId] = mutableListOf(sliceRow, evRow, vsRow)
        }

        // Event 5: RESTORE of Issue 1 (1 unit @ 100 minor)
        claims[LocalStockStoreProfile.sourceClaim(returnSource)] = returnSource
        val restoreDelta = InventoryValuationProjection.receive(currentProj, qty(1), egp(100))
        val restoreEvKey = stockValueEventKey(pool, returnSource)
        val restoreEvRow = putNormal(
            record(
                restoreEvKey,
                Revision(1),
                returnProd,
                null,
                StockRelationalBody.ValueEvent(
                    pool, returnSource, 5L, StockValueEventKind.RESTORE,
                    currentProj, restoreDelta.after, restoreDelta.quantity, egp(100), restoreDelta.value, 1L, issueIds[0],
                ),
            ),
        )
        val restoreVsRow = putNormal(
            record(
                stockValueSliceKey(restoreEvKey.id, allocIds[0]),
                Revision(1),
                returnProd,
                null,
                StockRelationalBody.ValueSlice(pool, returnSource, restoreEvKey.id, 5L, issueIds[0], allocIds[0], qty(1), egp(100)),
            ),
        )
        currentProj = restoreDelta.after
        eventAndSliceRows += restoreEvRow
        eventAndSliceRows += restoreVsRow
        issueValues[issueIds[0]]!!.add(restoreEvRow)
        issueValues[issueIds[0]]!!.add(restoreVsRow)

        // PoolValues order: IssueSlices first, then ValueEvents interleaved with ValueSlices
        poolValues += sliceRows
        poolValues += eventAndSliceRows

        val positionRow = putNormal(
            record(
                LocalStockRelationalProfileV2.positionKey(positionKey),
                Revision(5),
                returnProd,
                null,
                StockRelationalBody.Position(StockPosition(positionKey, qty(8))),
            ),
        )
        return PoolFixture(
            pool = pool,
            finalProjection = currentProj,
            positionRow = positionRow,
            poolValues = poolValues,
            issueValues = issueValues,
            normals = normals,
            claims = claims,
            refundedIssueId = issueIds[0],
            unrefundedIssueId = issueIds[1],
            unrefundedSliceKey = unrefundedSliceKey,
            restoreEventRow = restoreEvRow,
        )
    }

    @Test
    fun deduplicatesRepeatedRetailIssueAndSliceVerificationWithinOnePoolPass() = runTest {
        val fx = buildFixture()
        var refundedIssueRangeScans = 0
        var unrefundedIssueEventReads = 0
        val unrefundedEventKey = stockValueEventKey(fx.pool, fx.unrefundedIssueId)

        val access = object : StockPoolHistoryAccess {
            override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? {
                if (key == unrefundedEventKey) unrefundedIssueEventReads++
                return fx.normals[key]
            }

            override suspend fun claim(key: ClaimKey): DomainId? = fx.claims[key]

            override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
                when (query) {
                    is StockQueryV2.Positions -> consume(fx.positionRow)
                    is StockQueryV2.PoolValues -> for (row in fx.poolValues) consume(row)
                    is StockQueryV2.IssueValues -> {
                        if (query.issueId == fx.refundedIssueId) refundedIssueRangeScans++
                        for (row in fx.issueValues[query.issueId].orEmpty()) consume(row)
                    }
                    else -> error("Unexpected query: $query")
                }
            }
        }

        requireReceiptPoolBefore(access, fx.pool, fx.finalProjection, qty(8))

        // Before deduplication: refunded issue ran 2x requireStockRetailIssueHistory + 1x extra event + 1x extra slice (15 scans).
        // With deduplication: exactly 1x requireStockRetailIssueHistory (6 scans: 1 outer + 2 slice history + 2 event checks + 1 representative).
        assertEquals(6, refundedIssueRangeScans, "Refunded retail issue history must be verified once, not repeated on ValueEvent/ValueSlice")
        // Unrefunded sale's original ValueEvent lookup runs once during IssueSlice pass and is not repeated on ValueSlice.ISSUE.
        assertEquals(1, unrefundedIssueEventReads, "stockOriginalSliceEvent must not repeat on ValueSlice.ISSUE when stamp matches")
    }

    @Test
    fun rejectsPoolValuesOnlyOrphanRestoreEventMissingFromIssueValues() = runTest {
        val fx = buildFixture()
        // Remove the RESTORE event from IssueValues while leaving it in PoolValues -> must NOT be skipped as verified!
        val orphanSource = DomainId("20000000-0000-4000-8000-0000000000fe")
        val orphanKey = stockValueEventKey(fx.pool, orphanSource)
        val orphanBody = (fx.restoreEventRow.body as StockRelationalBody.ValueEvent).copy(sourceId = orphanSource)
        val orphanRow = StockRelationalRecordV2(
            key = orphanKey,
            generation = fx.restoreEventRow.generation,
            schema = fx.restoreEventRow.schema,
            payload = fx.restoreEventRow.payload,
            digest = digest("orphan-restore-event"),
            producer = fx.restoreEventRow.producer,
            previous = null,
            body = orphanBody,
        )
        val idx = fx.poolValues.indexOf(fx.restoreEventRow)
        fx.poolValues[idx] = orphanRow
        fx.normals[orphanKey] = orphanRow

        val access = object : StockPoolHistoryAccess {
            override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? = fx.normals[key]
            override suspend fun claim(key: ClaimKey): DomainId? = fx.claims[key]
            override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
                when (query) {
                    is StockQueryV2.Positions -> consume(fx.positionRow)
                    is StockQueryV2.PoolValues -> for (row in fx.poolValues) consume(row)
                    is StockQueryV2.IssueValues -> for (row in fx.issueValues[query.issueId].orEmpty()) consume(row)
                    else -> error("Unexpected query: $query")
                }
            }
        }

        assertFailsWith<LocalStockRejected> {
            requireReceiptPoolBefore(access, fx.pool, fx.finalProjection, qty(8))
        }
    }

    @Test
    fun rechecksAndRejectsWhenSliceDigestChangesBeforeValueSliceVerification() = runTest {
        val fx = buildFixture()
        var sliceReads = 0
        val originalUnrefunded = fx.normals.getValue(fx.unrefundedSliceKey)
        val mutatedDigest = StockRelationalRecordV2(
            key = originalUnrefunded.key,
            generation = originalUnrefunded.generation,
            schema = originalUnrefunded.schema,
            payload = originalUnrefunded.payload,
            digest = digest("mutated-digest"),
            producer = producer("30000000-0000-4000-8000-0000000000ff", LocalStockRelationalProfileV2.COLLECTION_COMMAND),
            previous = originalUnrefunded.previous,
            body = originalUnrefunded.body,
        )

        val access = object : StockPoolHistoryAccess {
            override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? {
                if (key == fx.unrefundedSliceKey) {
                    sliceReads++
                    // On ValueSlice.ISSUE lookup, return a tampered row with a mismatched digest & wrong producer!
                    return mutatedDigest
                }
                return fx.normals[key]
            }

            override suspend fun claim(key: ClaimKey): DomainId? = fx.claims[key]
            override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
                when (query) {
                    is StockQueryV2.Positions -> consume(fx.positionRow)
                    is StockQueryV2.PoolValues -> for (row in fx.poolValues) consume(row)
                    is StockQueryV2.IssueValues -> for (row in fx.issueValues[query.issueId].orEmpty()) consume(row)
                    else -> error("Unexpected query: $query")
                }
            }
        }

        assertFailsWith<LocalStockRejected> {
            requireReceiptPoolBefore(access, fx.pool, fx.finalProjection, qty(8))
        }
        assertEquals(1, sliceReads)
    }
}
