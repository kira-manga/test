package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryPhysicalCellV2
import com.ukkera.pos.security.NativeHistoryPhysicalRowV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * NON-INDEPENDENT supporting checks, written by the same author as the rooted commit-phase
 * guard (#280). They are not frozen or independent acceptance evidence. The fixtures are only
 * checkpoint DATA, not native admission, operational activation or a kernel commit.
 */
class RuntimeHistoryCommitPhaseGuardSupportingTest {
    private val scope = BranchScope(id(1), id(2), id(3))
    private val kind = "test.aggregate"
    private val key = AggregateKey(kind, id(10))
    private val claim = ClaimKey("test.claim", "selected/1")
    private val payload = byteArrayOf(1, 2, 3)

    @Test fun guardedStateRunsGuardBeforeEveryProofAndKeepsTheSameParentRoot(): Unit = runBlocking {
        val (plain, parent) = parentState()
        val calls = mutableListOf<String>()
        val guarded = plain.guarded { calls += "guard" }

        guarded.requireAggregate(key, parent)
        guarded.requireClaim(claim, id(20))
        guarded.requireAggregateKeys(kind, null, 1, AggregateKeyPage(listOf(key), null))
        guarded.requireClaimKeys(claim.namespace, "selected/", null, 1,
            ClaimKeyPage(listOf(ClaimKeyEntry(claim, id(20))), null))
        assertEquals(4, calls.size)
        // The guarded copy proves against the SAME root: a forged revision still refuses.
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { guarded.requireAggregate(key, StoredAggregate(key, Revision(2), parent.schema, parent.payload, parent.digest)) }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { guarded.requireClaim(claim, id(21)) }
    }

    @Test fun failedGuardRefusesEvenAnAuthenticParentValue(): Unit = runBlocking {
        val (plain, parent) = parentState()
        var mutated = false
        val guarded = plain.guarded { check(!mutated) { "same-frame business capture" } }
        guarded.requireAggregate(key, parent)
        mutated = true
        assertFailsWith<IllegalStateException> { guarded.requireAggregate(key, parent) }
        assertFailsWith<IllegalStateException> { guarded.requireClaim(claim, id(20)) }
        assertFailsWith<IllegalStateException> { guarded.requireCut() }
        // The ordinary (exhaustive-owner) state never had the guard and is unchanged.
        plain.requireAggregate(key, parent)
        plain.requireCut()
    }

    @Test fun guardedCutRunsGuardThenOriginalCutAndChainsInOrder(): Unit = runBlocking {
        val calls = mutableListOf<String>()
        val (plain, parent) = parentState { calls += "cut" }
        val once = plain.guarded { calls += "first" }
        val twice = once.guarded { calls += "second" }
        twice.requireCut()
        assertEquals(listOf("first", "second", "cut"), calls)
        calls.clear()
        twice.requireAggregate(key, parent)
        assertEquals(listOf("first", "second"), calls)
    }

    @Test fun noStagedRootIsComposedSoASameFrameAfterImageRefuses(): Unit = runBlocking {
        // Decision recorded for #280: the commit-phase proof is the unmutated parent only. A
        // same-frame after-image (here revision 2 of the same key) is never accepted from the
        // parent root; the frame guard additionally refuses any captured business change.
        val (plain, parent) = parentState()
        val guarded = plain.guarded {}
        val staged = StoredAggregate(key, Revision(2), parent.schema, StoredBytes(byteArrayOf(9)), sha256(byteArrayOf(9)))
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { guarded.requireAggregate(key, staged) }
        val other = AggregateKey(kind, id(11))
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            guarded.requireAggregate(other, StoredAggregate(other, Revision(1), staged.schema, staged.payload, staged.digest))
        }
        guarded.requireAggregate(other, null)
    }

    private suspend fun parentState(cut: suspend () -> Unit = {}): Pair<RuntimeHistoryCheckoutState, StoredAggregate> {
        val nodes = MemoryTreeNodeStore()
        val writer = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        val hash = sha256(payload)
        val rows = listOf(aggregateRow(key.id, 1L, hash, 1L), claimRow(claim.key, id(20), 1L))
        for (row in rows) writer.capture(RuntimeHistoryRowCodecV2.key(row), null, row, null, RuntimeHistoryRowCodecV2.rowDigest(row))
        val state = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(writer.finish()), nodes, cut)
        return state to StoredAggregate(key, Revision(1), "test.aggregate/v1", StoredBytes(payload.copyOf()), hash)
    }

    private fun aggregateRow(id: DomainId, revision: Long, payloadHash: PayloadDigest, rowId: Long): NativeHistoryPhysicalRowV2 =
        NativeHistoryPhysicalRowV2(RuntimeHistoryTableV2.AGGREGATE, rowId, listOf(
            NativeHistoryPhysicalCellV2.Text(scope.storageKey().encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(kind.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(id.value.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Integer(revision),
            NativeHistoryPhysicalCellV2.Text("test.aggregate/v1".encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Blob(payload.copyOf()),
            NativeHistoryPhysicalCellV2.Text(payloadHash.value.encodeToByteArray()),
        ))

    private fun claimRow(claimKey: String, owner: DomainId, rowId: Long): NativeHistoryPhysicalRowV2 =
        NativeHistoryPhysicalRowV2(RuntimeHistoryTableV2.CLAIM, rowId, listOf(
            NativeHistoryPhysicalCellV2.Text(scope.storageKey().encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text("test.claim".encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(claimKey.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(owner.value.encodeToByteArray()),
        ))

    private class MemoryTreeNodeStore : RuntimeStateTreeNodeStoreV1 {
        private val map = LinkedHashMap<PayloadDigest, ByteArray>()
        override suspend fun readNode(digest: PayloadDigest): ByteArray? = map[digest]?.copyOf()
        override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray) { map[digest] = bytes.copyOf() }
        override suspend fun removeNode(digest: PayloadDigest) { map.remove(digest) }
    }

    private fun id(value: Int) = DomainId("00000000-0000-4000-8000-${value.toString().padStart(12, '0')}")
}
