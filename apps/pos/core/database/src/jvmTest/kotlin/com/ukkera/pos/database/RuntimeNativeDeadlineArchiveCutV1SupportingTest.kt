package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryDeadlineArchiveCopyV1
import com.ukkera.pos.security.NativeHistoryDeadlineArchiveTreeV1
import com.ukkera.pos.security.NativeHistoryFinalDeadlineDecision
import com.ukkera.pos.security.NativeHistoryFinalDeadlineDeclaration
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * NON-INDEPENDENT supporting checks, written by the same author as the held timed native deadline
 * archive cut (#280). They are not frozen or independent acceptance evidence. The fixtures are
 * synthetic checkpoint DATA and a synthetic native source, not native custody, a Room frame or a
 * kernel commit; the native-pinned parent rebuild is supplied directly.
 */
class RuntimeNativeDeadlineArchiveCutV1SupportingTest {
    private val scope = BranchScope(id(1), id(2), id(3))
    private val allocation = digest("installation")
    private val genesis = digest("genesis")
    private val deadline = UtcInstant.parseCanonical("2026-08-01T08:01:00Z")
    private val finalWall = UtcInstant.parseCanonical("2026-08-01T08:00:00Z")
    private val profile = RuntimeNativeDeadlineArchiveProfileV1.heldCopyThenVerify(keep = 1)

    private class Source(
        private val scope: BranchScope, private val allocation: PayloadDigest,
        var parent: NativeHistoryRecordedHeadV2, var retained: List<NativeHistoryFinalDeadlineDecision>,
    ) : RuntimeNativeDeadlineArchiveSource {
        override fun plan(keep: Int) = NativeHistoryDeadlineArchiveCopyV1.plan(scope, allocation, parent, retained, keep)
        override fun requireReadback(pinnedParent: NativeHistoryRecordedHeadV2, keep: Int,
            stored: NativeHistoryDeadlineArchiveCopyV1.Stored) =
            NativeHistoryDeadlineArchiveCopyV1.requireReadback(scope, allocation, retained, pinnedParent, keep, stored)
        override val retainedCount: Int get() = retained.size
    }

    private class Copied(val store: MemoryTreeNodeStore, val root: RuntimeStateTreeRootV1, val source: Source)

    @Test fun copyThenVerifyThenHoldAcrossThreeSuccessiveCuts(): Unit = runBlocking {
        val copied = copied()
        val store = copied.store
        val source = copied.source
        // The copy cut itself retained a further timed decision; native keeps every copy.
        source.parent = head(7); source.retained = source.retained + decision(7)
        val pinnedAsked = mutableListOf<Long>()
        val verified = RuntimeNativeDeadlineArchiveCutV1.prepare(profile, 8, head(7), copied.root, store, source) {
            pinnedAsked += it; head(6)
        }
        assertEquals(RuntimeNativeDeadlineArchiveCutV1.Outcome.VERIFIED, verified.outcome)
        assertEquals(listOf(7L), pinnedAsked)
        assertEquals(1, verified.changes.size)
        val afterVerify = apply(copied.root, verified, store)
        val archived = RuntimeNativeDeadlineArchiveCutV1.decodeHead(value(afterVerify, RuntimeNativeDeadlineArchiveCutV1.headKey(), store))
        assertEquals(7L, archived.copiedAt); assertEquals(8L, archived.verifiedAt); assertEquals(head(6), archived.parent)
        assertEquals(2, archived.rowCount); assertEquals(3, archived.nodeCount)
        assertTrue(RuntimeStateTreeV1.get(afterVerify, RuntimeNativeDeadlineArchiveCutV1.rowKey(0), store) is RuntimeStateTreePointResultV1.Present)

        source.parent = head(8)
        val held = RuntimeNativeDeadlineArchiveCutV1.prepare(profile, 9, head(8), afterVerify, store, source) {
            error("A verified archive never rebuilds the copy parent again")
        }
        assertEquals(RuntimeNativeDeadlineArchiveCutV1.Outcome.ALREADY_VERIFIED, held.outcome)
        assertTrue(held.changes.isEmpty())
    }

    @Test fun nativeVerifierRequiresEveryPublishedCopyAndAnAbsentNextOrdinal(): Unit = runBlocking {
        val copied = copied()
        val plan = checkNotNull(copied.source.plan(profile.keep))
        fun verify(root: RuntimeStateTreeRootV1) = NativeHistoryDeadlineArchiveTreeV1.requireCopiedLeaves(
            root.digest, root.byteLength, plan, copied.store::readOwned)
        verify(copied.root)

        val next = RuntimeNativeDeadlineArchiveCutV1.rowKey(plan.afterCount)
        val row = RuntimeNativeDeadlineArchiveCutV1.rowKey(0)
        val existing = value(copied.root, row, copied.store)
        val withExtra = mutate(copied, RuntimeStateTreeMutationV1.Put.insert(next, existing))
        assertFails { verify(withExtra) }

        val another = copied()
        val missing = mutate(another, RuntimeStateTreeMutationV1.Delete.of(row, value(another.root, row, another.store)))
        assertFails {
            NativeHistoryDeadlineArchiveTreeV1.requireCopiedLeaves(
                missing.digest, missing.byteLength, plan, another.store::readOwned)
        }
    }

    @Test fun noCopyAtOrBelowTheWatermark(): Unit = runBlocking {
        val store = MemoryTreeNodeStore()
        val source = Source(scope, allocation, head(6), listOf(decision(5)))
        val planned = RuntimeNativeDeadlineArchiveCutV1.prepare(profile, 7, head(6), RuntimeStateTreeRootV1.EMPTY, store, source) {
            error("No archive, no pinned read")
        }
        assertEquals(RuntimeNativeDeadlineArchiveCutV1.Outcome.NONE, planned.outcome)
        assertTrue(planned.changes.isEmpty())
        assertFails {
            RuntimeNativeDeadlineArchiveCutV1.prepare(profile, 8, head(6), RuntimeStateTreeRootV1.EMPTY, store, source) { head(6) }
        }
    }

    @Test fun verifyRefusesAParentNotRebuiltFromNativePinnedHistory(): Unit = runBlocking {
        for (forged in listOf(head(5), head(6).copy(commandDigest = digest("another command")))) {
            val copied = copied()
            copied.source.parent = head(7)
            assertFails {
                RuntimeNativeDeadlineArchiveCutV1.prepare(profile, 8, head(7), copied.root, copied.store, copied.source) { forged }
            }
        }
    }

    @Test fun verifyRefusesTamperedRowsNodesAndANativeDrop(): Unit = runBlocking {
        val node = RuntimeNativeDeadlineArchiveCutV1.nodeKey(0, 0)
        val row = RuntimeNativeDeadlineArchiveCutV1.rowKey(1)
        val tampers: List<suspend (Copied) -> RuntimeStateTreeRootV1> = listOf(
            { c -> mutate(c, RuntimeStateTreeMutationV1.Delete.of(node, value(c.root, node, c.store))) },
            { c -> mutate(c, RuntimeStateTreeMutationV1.Put.update(node, value(c.root, node, c.store),
                digest("forged").value.encodeToByteArray())) },
            { c -> mutate(c, RuntimeStateTreeMutationV1.Delete.of(row, value(c.root, row, c.store))) },
            { c -> mutate(c, RuntimeStateTreeMutationV1.Put.insert(RuntimeNativeDeadlineArchiveCutV1.rowKey(2),
                value(c.root, row, c.store))) },
            { c -> c.source.retained = c.source.retained.drop(1); c.root },
        )
        for (tamper in tampers) {
            val copied = copied()
            copied.source.parent = head(7)
            val root = tamper(copied)
            assertFails {
                RuntimeNativeDeadlineArchiveCutV1.prepare(profile, 8, head(7), root, copied.store, copied.source) { head(6) }
            }
        }
    }

    @Test fun headEncodingIsCanonical() {
        val archived = RuntimeNativeDeadlineArchiveCutV1.Head(1, 7L, 0L, 1, head(6), 2L, 4L, 2, 3, listOf(digest("peak")))
        val bytes = RuntimeNativeDeadlineArchiveCutV1.encodeHead(archived)
        assertContentEquals(bytes, RuntimeNativeDeadlineArchiveCutV1.encodeHead(RuntimeNativeDeadlineArchiveCutV1.decodeHead(bytes)))
        assertFails { RuntimeNativeDeadlineArchiveCutV1.decodeHead(bytes + byteArrayOf(0)) }
        assertFails { RuntimeNativeDeadlineArchiveCutV1.Head(1, 7L, 0L, 1, head(5), 2L, 4L, 2, 3, listOf(digest("peak"))) }
        assertFails { RuntimeNativeDeadlineArchiveCutV1.Head(2, 7L, 7L, 1, head(6), 2L, 4L, 2, 3, listOf(digest("peak"))) }
    }

    /** Cut N+1 = sequence 7 over parent 6, retaining three timed decisions with a watermark of one. */
    private suspend fun copied(): Copied {
        val store = MemoryTreeNodeStore()
        val source = Source(scope, allocation, head(6), listOf(decision(3), decision(4), decision(5)))
        val planned = RuntimeNativeDeadlineArchiveCutV1.prepare(profile, 7, head(6), RuntimeStateTreeRootV1.EMPTY, store, source) {
            error("The copy cut never rebuilds a parent")
        }
        assertEquals(RuntimeNativeDeadlineArchiveCutV1.Outcome.COPIED, planned.outcome)
        assertEquals(1 + 2 + 3, planned.changes.size)
        assertTrue(planned.changes.all { it.before == null && it.after != null })
        return Copied(store, apply(RuntimeStateTreeRootV1.EMPTY, planned, store), source)
    }

    private suspend fun apply(root: RuntimeStateTreeRootV1, planned: RuntimeNativeDeadlineArchiveCutV1.Planned,
        store: MemoryTreeNodeStore): RuntimeStateTreeRootV1 =
        RuntimeStateTreeV1.applyMutations(root, planned.changes.map { change ->
            val before = change.before; val after = change.after
            when {
                before != null && after != null -> RuntimeStateTreeMutationV1.Put.update(change.key, before, after)
                before != null -> RuntimeStateTreeMutationV1.Delete.of(change.key, before)
                else -> RuntimeStateTreeMutationV1.Put.insert(change.key, checkNotNull(after))
            }
        }, store).newRoot

    private suspend fun mutate(copied: Copied, mutation: RuntimeStateTreeMutationV1): RuntimeStateTreeRootV1 =
        RuntimeStateTreeV1.applyMutations(copied.root, listOf(mutation), copied.store).newRoot

    private suspend fun value(root: RuntimeStateTreeRootV1, key: RuntimeStateTreeKeyV1, store: MemoryTreeNodeStore): ByteArray =
        (RuntimeStateTreeV1.get(root, key, store) as RuntimeStateTreePointResultV1.Present).entry.copyValue()

    private fun head(sequence: Long) = NativeHistoryRecordedHeadV2(sequence, digest("event-$sequence"), genesis, 1L,
        sequence - 1L, digest("command-$sequence"), digest("role"), digest("recovery"))

    private fun decision(sequence: Long): NativeHistoryFinalDeadlineDecision {
        val op = id(sequence.toInt() + 10)
        return NativeHistoryFinalDeadlineDecision(scope, allocation, head(sequence), digest("intent-$sequence"),
            NativeHistoryFinalDeadlineDeclaration(op, op, digest("request-$sequence"), deadline), finalWall)
    }

    private class MemoryTreeNodeStore : RuntimeStateTreeNodeStoreV1 {
        private val map = LinkedHashMap<PayloadDigest, ByteArray>()
        fun readOwned(digest: PayloadDigest, bytes: Int): ByteArray? =
            map[digest]?.also { check(it.size == bytes) }?.copyOf()
        override suspend fun readNode(digest: PayloadDigest): ByteArray? = map[digest]?.copyOf()
        override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray) { map[digest] = bytes.copyOf() }
        override suspend fun removeNode(digest: PayloadDigest) { map.remove(digest) }
    }

    private fun digest(label: String) = sha256(label.encodeToByteArray())
    private fun id(value: Int) = DomainId("00000000-0000-4000-8000-${value.toString().padStart(12, '0')}")
}
