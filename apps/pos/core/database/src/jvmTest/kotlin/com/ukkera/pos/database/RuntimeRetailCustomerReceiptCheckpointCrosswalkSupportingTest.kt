package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Self-authored supporting tests for exact receipt checkpoint crosswalk verification
 * (point membership + injectivity + namespace cardinality/structure, with zero custom
 * multiset hash schemes). Verifies multi-page streaming (>256 total events across sales)
 * and fail-closed rejection on duplicate, missing, phantom, wrong-sale, tampered-digest,
 * and missing-aggregate entries.
 */
class RuntimeRetailCustomerReceiptCheckpointCrosswalkSupportingTest {
    @Test fun crosswalkVerifiesExactPointMembershipInjectivityAndCardinalityAcrossMultipleSalesAndPages(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        var checkpoint: RuntimeHistoryStateCheckpoint? = null
        var sequence = 1L
        var rowId = 1L

        // 300 total receipt events across 6 sales (exceeds 256-entry scan page size, includes 64-event max sale).
        val salesAndCounts = listOf(
            id(1001) to 64,
            id(1002) to 50,
            id(1003) to 50,
            id(1004) to 50,
            id(1005) to 50,
            id(1006) to 36,
        )
        val expected = mutableListOf<Pair<DomainId, RuntimeRetailCustomerReceiptEventLocator>>()
        var eventCounter = 10_000
        for ((saleId, count) in salesAndCounts) {
            repeat(count) {
                val writer = RuntimeHistoryStateWriter(nodes, checkpoint, scope, sequence = sequence)
                val locator = applyReceiptEvent(writer, scope, saleId, id(eventCounter++), sequence, rowId++)
                expected += saleId to locator
                checkpoint = writer.finish()
                sequence++
            }
        }
        val root = RuntimeHistoryStateValues.requireRoot(checkNotNull(checkpoint))

        // Verify in scrambled order: exact per-entry tree point verification + injectivity + exact namespace count.
        RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(root, nodes, expected.reversed())
        RuntimeRetailCustomerReceiptAuditedSummary.verifyNamespaceCardinalityAndStructure(root, nodes, 300L)
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeRetailCustomerReceiptAuditedSummary.verifyNamespaceCardinalityAndStructure(root, nodes, 299L)
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeRetailCustomerReceiptAuditedSummary.verifyNamespaceCardinalityAndStructure(root, nodes, 301L)
        }
    }

    @Test fun crosswalkRejectsDuplicateMissingPhantomWrongSaleMismatchedDigestAndMissingAggregate(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val saleA = id(2001)
        val saleB = id(2002)

        // Empty tree satisfies requireEmptyReceiptEvents and empty crosswalk.
        RuntimeHistoryStateValues.requireEmptyReceiptEvents(RuntimeStateTreeRootV1.EMPTY, nodes)
        RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(RuntimeStateTreeRootV1.EMPTY, nodes, emptyList())

        val writer1 = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        val loc1 = applyReceiptEvent(writer1, scope, saleA, id(3001), sequence = 1L, rowId = 1L)
        val cp1 = writer1.finish()
        val writer2 = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        val loc2 = applyReceiptEvent(writer2, scope, saleB, id(3002), sequence = 2L, rowId = 2L)
        val cp2 = writer2.finish()
        val root = RuntimeHistoryStateValues.requireRoot(cp2)

        // Non-empty tree fails requireEmptyReceiptEvents.
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.requireEmptyReceiptEvents(root, nodes)
        }

        // Exact expected set passes.
        RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(root, nodes, listOf(saleA to loc1, saleB to loc2))

        // 1. Duplicate eventId in expected list violates injectivity even when cardinality matches.
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(root, nodes, listOf(saleA to loc1, saleA to loc1))
        }

        // 2. Missing entry (audit expects 1, checkpoint has 2 -> phantom entry in checkpoint).
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(root, nodes, listOf(saleA to loc1))
        }

        // 3. Extra expected entry (audit expects 3, checkpoint has 2 -> missing entry in checkpoint).
        val loc3 = RuntimeRetailCustomerReceiptEventLocator(
            AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, id(3003)),
            Revision(1), RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA, mark('c'),
        )
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(
                root, nodes, listOf(saleA to loc1, saleB to loc2, saleA to loc3),
            )
        }

        // 4. Reassigned saleId (same eventId under wrong sale).
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(
                root, nodes, listOf(saleB to loc1, saleB to loc2),
            )
        }

        // 5. Mismatched payload digest.
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(
                root, nodes, listOf(saleA to loc1.copy(digest = mark('f')), saleB to loc2),
            )
        }

        // 6. Checkpoint receipt entry whose AGGREGATE was deleted fails closed.
        val missingAggStore = nodes.copy()
        val aggValue = RuntimeHistoryStateValues.aggregateValue(loc1.revision, loc1.schema, loc1.digest)
        val deletedAggRoot = RuntimeStateTreeV1.applyMutations(
            root,
            listOf(RuntimeStateTreeMutationV1.Delete.of(RuntimeHistoryStateValues.aggregateKey(loc1.key), aggValue)),
            missingAggStore,
        ).newRoot
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeRetailCustomerReceiptCheckpointCrosswalk.verifyExactEntries(
                deletedAggRoot, missingAggStore, listOf(saleA to loc1, saleB to loc2),
            )
        }
    }

    private suspend fun applyReceiptEvent(
        writer: RuntimeHistoryStateWriter,
        scope: BranchScope,
        saleId: DomainId,
        eventId: DomainId,
        sequence: Long,
        rowId: Long,
    ): RuntimeRetailCustomerReceiptEventLocator {
        val payload = "crosswalk-${saleId.value}-${eventId.value}".encodeToByteArray()
        val payloadHash = sha256(payload)
        val row = NativeHistoryPhysicalRowV2(
            RuntimeHistoryTableV2.AGGREGATE,
            rowId,
            listOf(
                NativeHistoryPhysicalCellV2.Text(scope.storageKey().encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Text(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND.encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Text(eventId.value.encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Integer(1L),
                NativeHistoryPhysicalCellV2.Text(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA.encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Blob(payload.copyOf()),
                NativeHistoryPhysicalCellV2.Text(payloadHash.value.encodeToByteArray()),
            ),
        )
        val key = RuntimeHistoryRowCodecV2.key(row)
        val rowDigest = RuntimeHistoryRowCodecV2.rowDigest(row)
        val version = RuntimeHistoryRowVersionRowV2(
            sequence = sequence, ordinal = 0, tableTag = RuntimeHistoryTableV2.AGGREGATE.tag, key = key,
            version = 1L, previousSequence = null, previousOrdinal = null, previousVersion = null,
            mutationKind = RuntimeHistoryMutationKindV2.INSERT.tag, beforeRowId = null, beforeDigest = null,
            afterRowId = row.rowId, afterDigest = rowDigest.value, afterKind = RuntimeHistoryAfterKindV2.IMAGE.tag,
            imageOffset = 0L, imageBytes = 16,
        )
        writer.capture(key, null, row, null, rowDigest)
        writer.recordVersion(version)
        writer.recordTip(RuntimeHistoryTableV2.AGGREGATE, key, null, version, row, rowDigest)
        val locator = RuntimeRetailCustomerReceiptEventLocator(
            key = AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, eventId),
            revision = Revision(1),
            schema = RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA,
            digest = payloadHash,
        )
        writer.recordReceiptMembership(RuntimeRetailCustomerReceiptMembershipDelta(saleId, locator))
        return locator
    }

    private fun id(value: Int): DomainId = DomainId("00000000-0000-4000-8000-${value.toString().padStart(12, '0')}")
    private fun mark(ch: Char): PayloadDigest = PayloadDigest(ch.toString().repeat(64))

    private class MemoryTreeNodeStore : RuntimeStateTreeNodeStoreV1 {
        private val map = LinkedHashMap<PayloadDigest, ByteArray>()
        override suspend fun readNode(digest: PayloadDigest): ByteArray =
            map[digest]?.copyOf() ?: throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MISSING_NODE)
        override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray) { map[digest] = bytes.copyOf() }
        override suspend fun removeNode(digest: PayloadDigest) { map.remove(digest)?.fill(0) }
        fun copy(): MemoryTreeNodeStore = MemoryTreeNodeStore().also { dst ->
            for ((k, v) in map) dst.map[k] = v.copyOf()
        }
    }
}
