package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Isolated JVM supporting tests for [RuntimeStateTreeV1], [RuntimeStateTreeKeyEncoderV1],
 * [RuntimeStateTreeCodecV1], and [RuntimeStateTreeNodeStoreV1].
 *
 * Uses an in-memory store with tamper/fault hooks only; no SQLite/Room schema or native
 * entrypoints are modified or exercised here.
 */
class RuntimeStateTreeV1SupportingTest {

    @Test fun selectsTheMostRecentHistoricalVersionWithoutScanningOlderVersions() = runBlocking {
        val store = InMemoryNodeStore()
        val key = byteArrayOf(1, 2, 3)
        val cutoff = 2_048L
        val entries = (1L..4_096L).map { sequence ->
            RuntimeStateTreeEntryV1.of(RuntimeHistoryStateValues.versionKey(key, sequence, 0), byteArrayOf(1))
        } + RuntimeStateTreeEntryV1.of(RuntimeHistoryStateValues.versionKey(key, cutoff, 2), byteArrayOf(2))
        val root = RuntimeStateTreeV1.build(entries, store).root
        val before = store.reads

        val selected = RuntimeStateTreeV1.lastInRange(root, RuntimeHistoryStateValues.versionsThrough(key, cutoff), store)

        assertEquals(RuntimeHistoryStateValues.versionKey(key, cutoff, 2), selected?.key)
        assertContentEquals(byteArrayOf(2), selected?.copyValue())
        assertTrue(store.reads - before < 64)
        assertNull(RuntimeStateTreeV1.lastInRange(root,
            RuntimeHistoryStateValues.versionsThrough(byteArrayOf(1, 2, 4), cutoff), store))
    }

    @Test
    fun canonicalKeyOrderPreservesNullEmptySignedIntAndUtf8RoundTrip() {
        val ns = RuntimeStateTreeNamespaceV1.STOCK_POSITIONS
        val orderedKeys = listOf(
            RuntimeStateTreeKeyEncoderV1.key(ns) {},
            RuntimeStateTreeKeyEncoderV1.key(ns) { nullField() },
            RuntimeStateTreeKeyEncoderV1.key(ns) { int64(Long.MIN_VALUE) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { int64(-100_000L) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { int64(-1L) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { int64(0L) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { int64(1L) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { int64(100_000L) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { int64(Long.MAX_VALUE) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("\u0000") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("\u0000\u0000") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("\u0001") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("a") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("a"); nullField() },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("a"); text("") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("a"); text("b") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("a\u0000") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("a\u0000b") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("a\u0001") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { text("aa") },
            RuntimeStateTreeKeyEncoderV1.key(ns) { bytes(ByteArray(0)) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { bytes(byteArrayOf(0x00)) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { bytes(byteArrayOf(0x00, 0x00)) },
            RuntimeStateTreeKeyEncoderV1.key(ns) { bytes(byteArrayOf(0x01)) },
        )

        for (index in 1 until orderedKeys.size) {
            val prev = orderedKeys[index - 1]
            val curr = orderedKeys[index]
            assertTrue(prev < curr, "Expected key ${index - 1} < key $index")
            assertFalse(prev.isPrefixOf(curr), "Complete keys must remain strictly prefix-free")
            assertFalse(curr.isPrefixOf(prev), "Complete keys must remain strictly prefix-free")
        }

        // Verify bijective decoding across all field kinds.
        val composite = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.HISTORICAL_VERSION) {
            nullableText(null)
            nullableText("")
            text("sku\u0000alpha")
            nullableInt64(null)
            int64(Long.MIN_VALUE)
            int64(-42L)
            int64(0L)
            int64(Long.MAX_VALUE)
            nullableBytes(null)
            nullableBytes(ByteArray(0))
            bytes(byteArrayOf(0x00, 0x01, 0xFF.toByte()))
        }
        val decoded = RuntimeStateTreeKeyDecoderV1.decode(composite)
        assertEquals(RuntimeStateTreeNamespaceV1.HISTORICAL_VERSION, decoded.namespace)
        assertEquals(11, decoded.fields.size)
        assertEquals(RuntimeStateTreeKeyFieldV1.Null, decoded.fields[0])
        assertEquals(RuntimeStateTreeKeyFieldV1.Text(""), decoded.fields[1])
        assertEquals(RuntimeStateTreeKeyFieldV1.Text("sku\u0000alpha"), decoded.fields[2])
        assertEquals(RuntimeStateTreeKeyFieldV1.Null, decoded.fields[3])
        assertEquals(RuntimeStateTreeKeyFieldV1.Int64(Long.MIN_VALUE), decoded.fields[4])
        assertEquals(RuntimeStateTreeKeyFieldV1.Int64(-42L), decoded.fields[5])
        assertEquals(RuntimeStateTreeKeyFieldV1.Int64(0L), decoded.fields[6])
        assertEquals(RuntimeStateTreeKeyFieldV1.Int64(Long.MAX_VALUE), decoded.fields[7])
        assertEquals(RuntimeStateTreeKeyFieldV1.Null, decoded.fields[8])
        assertEquals(RuntimeStateTreeKeyFieldV1.Bytes.of(ByteArray(0)), decoded.fields[9])
        assertEquals(
            RuntimeStateTreeKeyFieldV1.Bytes.of(byteArrayOf(0x00, 0x01, 0xFF.toByte())),
            decoded.fields[10],
        )

        // Malformed keys and range bounds must fail closed.
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) { RuntimeStateTreeKeyV1.of(ByteArray(0)) }
        assertFailure(RuntimeStateTreeFailureV1.CAPACITY) {
            RuntimeStateTreeKeyV1.of(ByteArray(RuntimeStateTreeProfileV1.MAX_KEY_BYTES + 1) { 1 })
        }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) { RuntimeStateTreeKeyEncoderV1.key(0x00) {} }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) { RuntimeStateTreeKeyEncoderV1.key(0xFF) {} }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            // Trailing byte after TAG_END.
            RuntimeStateTreeKeyDecoderV1.decode(RuntimeStateTreeKeyV1.of(byteArrayOf(0x01, 0x00, 0x01)))
        }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            // Invalid escape sequence 0x00 0x02 inside TEXT.
            RuntimeStateTreeKeyDecoderV1.decode(
                RuntimeStateTreeKeyV1.of(byteArrayOf(0x01, 0x03, 0x00, 0x02, 0x00, 0x00, 0x00)),
            )
        }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            // Invalid UTF-8 byte 0xFF inside TEXT.
            RuntimeStateTreeKeyDecoderV1.decode(
                RuntimeStateTreeKeyV1.of(byteArrayOf(0x01, 0x03, 0xFF.toByte(), 0x00, 0x00, 0x00)),
            )
        }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreePrefixV1.of(ByteArray(0))
        }
        val kLow = orderedKeys[2]
        val kHigh = orderedKeys[8]
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeRangeV1.between(
                RuntimeStateTreeBoundV1.Inclusive.of(kHigh),
                RuntimeStateTreeBoundV1.Inclusive.of(kLow),
            )
        }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeRangeV1.between(
                RuntimeStateTreeBoundV1.Inclusive.of(kLow),
                RuntimeStateTreeBoundV1.Exclusive.of(kLow),
            )
        }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            val prefix = RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.CLAIM) { text("ns") }
            prefix.toRangeAfter(kLow)
        }
    }

    @Test
    fun canonicalRootIsIndependentOfInsertDeleteAndBulkBuildOrder(): Unit = runBlocking {
        val entries = (0 until 120).map { i ->
            val key = RuntimeStateTreeKeyEncoderV1.key(
                if (i % 3 == 0) RuntimeStateTreeNamespaceV1.AGGREGATE else RuntimeStateTreeNamespaceV1.CLAIM,
            ) {
                text("group-${i % 11}")
                int64((i - 60).toLong())
                text("id-${i.toString().padStart(4, '0')}")
            }
            val value = if (i % 7 == 0) ByteArray(0) else "payload-$i".encodeToByteArray()
            RuntimeStateTreeEntryV1.of(key, value)
        }
        val sortedEntries = entries.sortedBy { it.key }

        val bulkUnsortedStore = InMemoryNodeStore()
        val bulkUnsorted = RuntimeStateTreeV1.build(entries.reversed(), bulkUnsortedStore, requirePreSorted = false)

        val bulkSortedStore = InMemoryNodeStore()
        val bulkSorted = RuntimeStateTreeV1.build(sortedEntries, bulkSortedStore, requirePreSorted = true)
        assertEquals(bulkUnsorted.root, bulkSorted.root)
        assertEquals(bulkUnsortedStore.size, bulkSortedStore.size)

        // Unsorted input rejected when requirePreSorted = true.
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeV1.build(entries.reversed(), InMemoryNodeStore(), requirePreSorted = true)
        }

        // Ascending single-key inserts.
        val ascStore = InMemoryNodeStore()
        var ascRoot = RuntimeStateTreeRootV1.EMPTY
        for (entry in sortedEntries) {
            ascRoot = RuntimeStateTreeV1.applyMutations(
                ascRoot,
                listOf(RuntimeStateTreeMutationV1.Put.insert(entry.key, entry.copyValue())),
                ascStore,
            ).newRoot
        }
        assertEquals(bulkSorted.root, ascRoot)
        assertEquals(bulkSortedStore.size, ascStore.size)

        // Descending single-key inserts.
        val descStore = InMemoryNodeStore()
        var descRoot = RuntimeStateTreeRootV1.EMPTY
        for (entry in sortedEntries.reversed()) {
            descRoot = RuntimeStateTreeV1.applyMutations(
                descRoot,
                listOf(RuntimeStateTreeMutationV1.Put.insert(entry.key, entry.copyValue())),
                descStore,
            ).newRoot
        }
        assertEquals(bulkSorted.root, descRoot)
        assertEquals(bulkSortedStore.size, descStore.size)

        // Deterministic shuffled single-key inserts.
        val shuffledStore = InMemoryNodeStore()
        var shuffledRoot = RuntimeStateTreeRootV1.EMPTY
        for (entry in sortedEntries.shuffled(Random(42))) {
            shuffledRoot = RuntimeStateTreeV1.applyMutations(
                shuffledRoot,
                listOf(RuntimeStateTreeMutationV1.Put.insert(entry.key, entry.copyValue())),
                shuffledStore,
            ).newRoot
        }
        assertEquals(bulkSorted.root, shuffledRoot)
        assertEquals(bulkSortedStore.size, shuffledStore.size)

        // Mutate, delete half, verify intermediate root matches fresh build, then restore.
        val modified = sortedEntries.take(25)
        val deleted = sortedEntries.drop(25).take(45)
        val step1Mutations = buildList {
            for (e in modified) {
                add(RuntimeStateTreeMutationV1.Put.update(e.key, e.copyValue(), "mutated".encodeToByteArray()))
            }
            for (e in deleted) {
                add(RuntimeStateTreeMutationV1.Delete.of(e.key, e.copyValue()))
            }
        }
        val midRoot = RuntimeStateTreeV1.applyMutations(ascRoot, step1Mutations, ascStore).newRoot
        assertNotEquals(bulkSorted.root, midRoot)

        val expectedMidEntries = buildList {
            for (e in modified) add(RuntimeStateTreeEntryV1.of(e.key, "mutated".encodeToByteArray()))
            for (e in sortedEntries.drop(70)) add(e)
        }
        val midBulkStore = InMemoryNodeStore()
        val midBulk = RuntimeStateTreeV1.build(expectedMidEntries, midBulkStore)
        assertEquals(midBulk.root, midRoot)
        assertEquals(midBulkStore.size, ascStore.size)

        // Restore exact original entries -> root must return to exact bulk root.
        val restoreMutations = buildList {
            for (e in modified) {
                add(RuntimeStateTreeMutationV1.Put.update(e.key, "mutated".encodeToByteArray(), e.copyValue()))
            }
            for (e in deleted) {
                add(RuntimeStateTreeMutationV1.Put.insert(e.key, e.copyValue()))
            }
        }
        val restoredRoot = RuntimeStateTreeV1.applyMutations(midRoot, restoreMutations, ascStore).newRoot
        assertEquals(bulkSorted.root, restoredRoot)
        assertEquals(bulkSortedStore.size, ascStore.size)

        // Delete every key -> root collapses cleanly to EMPTY with 0 live nodes.
        val clearedRoot = RuntimeStateTreeV1.applyMutations(
            restoredRoot,
            sortedEntries.map { RuntimeStateTreeMutationV1.Delete.of(it.key, it.copyValue()) },
            ascStore,
        ).newRoot
        assertEquals(RuntimeStateTreeRootV1.EMPTY, clearedRoot)
        assertEquals(0, ascStore.size)
    }

    @Test
    fun pointPresenceAbsenceAndDistinctionFromMissingOrCorruptData(): Unit = runBlocking {
        val store = InMemoryNodeStore()
        val k1 = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text("order"); text("001") }
        val k2 = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text("order"); text("002") }
        val k3 = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text("order"); text("099") }
        val kAbsentDiverge = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) { text("ns"); text("x") }
        val kAbsentSlot = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text("order"); text("050") }
        val kAbsentLeaf = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text("order"); text("001-extra") }

        // Empty root proves absence with 0 reads.
        assertEquals(RuntimeStateTreePointResultV1.Absent, RuntimeStateTreeV1.get(RuntimeStateTreeRootV1.EMPTY, k1, store))
        assertEquals(0, store.reads)

        val root = RuntimeStateTreeV1.build(
            listOf(
                RuntimeStateTreeEntryV1.of(k1, "v1".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(k2, "v2".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(k3, "v3".encodeToByteArray()),
            ),
            store,
        ).root

        val present = RuntimeStateTreeV1.get(root, k2, store) as RuntimeStateTreePointResultV1.Present
        assertEquals(k2, present.entry.key)
        assertContentEquals("v2".encodeToByteArray(), present.entry.copyValue())

        assertEquals(RuntimeStateTreePointResultV1.Absent, RuntimeStateTreeV1.get(root, kAbsentDiverge, store))
        assertEquals(RuntimeStateTreePointResultV1.Absent, RuntimeStateTreeV1.get(root, kAbsentSlot, store))
        assertEquals(RuntimeStateTreePointResultV1.Absent, RuntimeStateTreeV1.get(root, kAbsentLeaf, store))

        // Corrupt leaf bytes -> CORRUPT_NODE (never Absent).
        val k2LeafDigest = RuntimeStateTreeCodecV1.encodeLeaf(k2, "v2".encodeToByteArray()).digest
        val originalK2Bytes = checkNotNull(store.rawBytes(k2LeafDigest)).copyOf()
        store.overwriteRaw(k2LeafDigest, originalK2Bytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() })
        assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) { RuntimeStateTreeV1.get(root, k2, store) }

        // Wrong byte length -> CORRUPT_NODE.
        store.overwriteRaw(k2LeafDigest, originalK2Bytes + byteArrayOf(0))
        assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) { RuntimeStateTreeV1.get(root, k2, store) }

        // Missing leaf node -> MISSING_NODE (distinct from Absent!).
        store.deleteRaw(k2LeafDigest)
        assertFailure(RuntimeStateTreeFailureV1.MISSING_NODE) { RuntimeStateTreeV1.get(root, k2, store) }
        store.overwriteRaw(k2LeafDigest, originalK2Bytes)

        // Missing root -> MISSING_NODE even for absent key probe.
        val originalRootBytes = checkNotNull(store.rawBytes(root.digest)).copyOf()
        store.deleteRaw(root.digest)
        assertFailure(RuntimeStateTreeFailureV1.MISSING_NODE) { RuntimeStateTreeV1.get(root, kAbsentDiverge, store) }
        store.overwriteRaw(root.digest, originalRootBytes)
    }

    @Test
    fun branchDecodingReuseRefusesChangedOrMissingLiveBytes(): Unit = runBlocking {
        val store = InMemoryNodeStore()
        val keys = listOf("a", "b").map { value ->
            RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text(value) }
        }
        val root = RuntimeStateTreeV1.build(keys.map { RuntimeStateTreeEntryV1.of(it, byteArrayOf(7)) }, store).root
        val absent = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) { text("x") }
        val insert = listOf(RuntimeStateTreeMutationV1.Put.insert(absent, byteArrayOf(8)))
        val proofs = RuntimeStateTreeCodecV1.PointBranchProofs()
        fun point(key: RuntimeStateTreeKeyV1): RuntimeStateTreePointResultV1 =
            RuntimeStateTreeV1.getWithNodeRead(root, key, proofs) { digest ->
                RuntimeStateTreeV1.requireNodeBytes(store.rawBytes(digest))
            }
        try {
            assertEquals(RuntimeStateTreeV1.get(root, keys[0], store), point(keys[0]))
            assertEquals(RuntimeStateTreeV1.get(root, keys[1], store), point(keys[1]))
            assertEquals(RuntimeStateTreePointResultV1.Absent, point(absent))
            val original = checkNotNull(store.rawBytes(root.digest))
            val changed = original.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
            val writesBefore = store.puts
            val deletesBefore = store.removes
            store.overwriteRaw(root.digest, changed)
            assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) { point(absent) }
            assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) { point(keys[0]) }
            assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) {
                RuntimeStateTreeV1.applyMutations(root, insert, store, branchProofs = proofs)
            }
            store.deleteRaw(root.digest)
            assertFailure(RuntimeStateTreeFailureV1.MISSING_NODE) { point(absent) }
            assertFailure(RuntimeStateTreeFailureV1.MISSING_NODE) {
                RuntimeStateTreeV1.applyMutations(root, insert, store, branchProofs = proofs)
            }
            assertEquals(writesBefore, store.puts)
            assertEquals(deletesBefore, store.removes)
            store.overwriteRaw(root.digest, original)
            assertEquals(RuntimeStateTreeV1.get(root, keys[1], store), point(keys[1]))
            val advanced = RuntimeStateTreeV1.applyMutations(root, insert, store, branchProofs = proofs)
            val expected = RuntimeStateTreeV1.build(
                keys.map { RuntimeStateTreeEntryV1.of(it, byteArrayOf(7)) } +
                    RuntimeStateTreeEntryV1.of(absent, byteArrayOf(8)),
                InMemoryNodeStore(),
            )
            assertEquals(expected.root, advanced.newRoot)
        } finally {
            proofs.clear()
        }
    }

    @Test
    fun lastInRangeWithLocatedNodeReadMatchesFloorAndFailsClosedOnTamper(): Unit = runBlocking {
        val store = InMemoryNodeStore()
        val keyPrefix = "agg-key".encodeToByteArray()
        val entries = listOf(2L, 5L, 9L, 20L).map { seq ->
            RuntimeStateTreeEntryV1.of(
                RuntimeHistoryStateValues.versionKey(keyPrefix, seq, 0),
                "v$seq".encodeToByteArray(),
            )
        }
        val root = RuntimeStateTreeV1.build(entries, store).root
        val proofs = RuntimeStateTreeCodecV1.PointBranchProofs()
        suspend fun floor(through: Long): RuntimeStateTreeEntryV1? =
            RuntimeStateTreeV1.lastInRangeWithLocatedNodeRead(
                root,
                RuntimeHistoryStateValues.versionsThrough(keyPrefix, through),
                proofs,
            ) { ref, _, _ ->
                RuntimeStateTreeV1.requireNodeBytes(store.rawBytes(ref.digest))
            }
        try {
            assertEquals(null, floor(1L))
            for (through in listOf(2L, 4L, 5L, 8L, 9L, 19L, 20L, 50L)) {
                val expected = RuntimeStateTreeV1.lastInRange(
                    root,
                    RuntimeHistoryStateValues.versionsThrough(keyPrefix, through),
                    store,
                )
                assertEquals(expected, floor(through), "mismatch at through=$through")
            }
            val originalRoot = checkNotNull(store.rawBytes(root.digest))
            val corruptedRoot = originalRoot.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
            store.overwriteRaw(root.digest, corruptedRoot)
            assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) { floor(20L) }
            store.deleteRaw(root.digest)
            assertFailure(RuntimeStateTreeFailureV1.MISSING_NODE) { floor(20L) }
            store.overwriteRaw(root.digest, originalRoot)
        } finally {
            proofs.clear()
        }
    }

    @Test
    fun boundedStreamedRangeCompletenessPrefixesPaginationAndSignedIntegers(): Unit = runBlocking {
        val store = InMemoryNodeStore()
        val signedValues = listOf(Long.MIN_VALUE, -1_000_000L, -1L, 0L, 1L, 1_000_000L, Long.MAX_VALUE)
        val signedEntries = signedValues.map { n ->
            RuntimeStateTreeEntryV1.of(
                RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.STOCK_POOL_VALUES) {
                    text("pool-1")
                    int64(n)
                    text("rec")
                },
                n.toString().encodeToByteArray(),
            )
        }
        val claimEntries = (0 until 50).map { i ->
            RuntimeStateTreeEntryV1.of(
                RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) {
                    text("sales.customer_receipt.v1")
                    text("event/sale-1/${i.toString().padStart(3, '0')}")
                },
                "owner-$i".encodeToByteArray(),
            )
        }
        val nullVsEmptyClaim = listOf(
            RuntimeStateTreeEntryV1.of(
                RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) {
                    text("sales.customer_receipt.v1")
                    nullableText(null)
                },
                "null-claim".encodeToByteArray(),
            ),
            RuntimeStateTreeEntryV1.of(
                RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) {
                    text("sales.customer_receipt.v1")
                    nullableText("")
                },
                "empty-claim".encodeToByteArray(),
            ),
            RuntimeStateTreeEntryV1.of(
                RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) {
                    text("sales.customer_receipt.v1")
                    text("event/sale-2/000")
                },
                "other-sale".encodeToByteArray(),
            ),
        )

        val root = RuntimeStateTreeV1.build(signedEntries + claimEntries + nullVsEmptyClaim, store).root

        // Signed integer range scan matches exact Long ascending order.
        val poolPrefix = RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.STOCK_POOL_VALUES) {
            text("pool-1")
        }
        val scannedSigned = mutableListOf<Long>()
        val signedRes = RuntimeStateTreeV1.scanPrefix(
            root = root,
            prefix = poolPrefix,
            limits = RuntimeStateTreeScanLimitsV1(maxEntries = 10, failIfTruncated = true),
            store = store,
        ) { entry ->
            val decoded = RuntimeStateTreeKeyDecoderV1.decode(entry.key)
            scannedSigned += (decoded.fields[1] as RuntimeStateTreeKeyFieldV1.Int64).value
        }
        assertEquals(signedValues, scannedSigned)
        assertEquals(signedValues.size, signedRes.entryCount)
        assertFalse(signedRes.hasMore)

        // Exact inclusive/exclusive boundary checks on signed entries.
        val subRange = RuntimeStateTreeRangeV1.between(
            RuntimeStateTreeBoundV1.Exclusive.of(signedEntries[1].key),
            RuntimeStateTreeBoundV1.Inclusive.of(signedEntries[5].key),
        )
        val subScanned = mutableListOf<RuntimeStateTreeKeyV1>()
        RuntimeStateTreeV1.scanRange(root, subRange, RuntimeStateTreeScanLimitsV1(maxEntries = 10), store) {
            subScanned += it.key
        }
        assertEquals(signedEntries.subList(2, 6).map { it.key }, subScanned)

        // Text prefix "" matches all non-null text claims (including "") and excludes NULL.
        val allTextClaimsPrefix = RuntimeStateTreeKeyEncoderV1.textPrefix(
            RuntimeStateTreeNamespaceV1.CLAIM,
            "",
        ) { text("sales.customer_receipt.v1") }
        val textClaimKeys = mutableListOf<String>()
        RuntimeStateTreeV1.scanPrefix(root, allTextClaimsPrefix, RuntimeStateTreeScanLimitsV1(maxEntries = 100), store) {
            val decoded = RuntimeStateTreeKeyDecoderV1.decode(it.key)
            textClaimKeys += (decoded.fields[1] as RuntimeStateTreeKeyFieldV1.Text).value
        }
        assertEquals(52, textClaimKeys.size)
        assertEquals("", textClaimKeys.first())
        assertEquals("event/sale-2/000", textClaimKeys.last())

        // Paginated prefix scan across 50 entries in pages of 7.
        val sale1Prefix = RuntimeStateTreeKeyEncoderV1.textPrefix(
            RuntimeStateTreeNamespaceV1.CLAIM,
            "event/sale-1/",
        ) { text("sales.customer_receipt.v1") }
        val paginated = mutableListOf<RuntimeStateTreeKeyV1>()
        var cursor: RuntimeStateTreeKeyV1? = null
        var pages = 0
        while (true) {
            pages++
            val res = RuntimeStateTreeV1.scanPrefix(
                root = root,
                prefix = sale1Prefix,
                limits = RuntimeStateTreeScanLimitsV1(maxEntries = 7, failIfTruncated = false),
                store = store,
                afterExclusive = cursor,
            ) { paginated += it.key }
            if (!res.hasMore) break
            cursor = checkNotNull(res.lastKey)
        }
        assertEquals(8, pages)
        assertEquals(claimEntries.map { it.key }, paginated)

        // failIfTruncated = true fails closed on 50 entries with maxEntries = 49, succeeds with 50.
        assertFailure(RuntimeStateTreeFailureV1.CAPACITY) {
            RuntimeStateTreeV1.scanPrefix(
                root,
                sale1Prefix,
                RuntimeStateTreeScanLimitsV1(maxEntries = 49, failIfTruncated = true),
                store,
            ) {}
        }
        val exact50 = RuntimeStateTreeV1.scanPrefix(
            root,
            sale1Prefix,
            RuntimeStateTreeScanLimitsV1(maxEntries = 50, failIfTruncated = true),
            store,
        ) {}
        assertEquals(50, exact50.entryCount)
        assertFalse(exact50.hasMore)

        // Node visit cap fails closed with CAPACITY.
        assertFailure(RuntimeStateTreeFailureV1.CAPACITY) {
            RuntimeStateTreeV1.scanRange(
                root,
                RuntimeStateTreeRangeV1.all(),
                RuntimeStateTreeScanLimitsV1(maxEntries = 1000, maxNodesVisited = 2),
                store,
            ) {}
        }

        // Authenticated empty range still authenticates root (tampered root fails closed).
        val emptyPrefix = RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.RETAINED_ORIGINAL) {
            text("none")
        }
        val emptyRes = RuntimeStateTreeV1.scanPrefix(root, emptyPrefix, RuntimeStateTreeScanLimitsV1(maxEntries = 10), store) {}
        assertEquals(0, emptyRes.entryCount)
        assertFalse(emptyRes.hasMore)
        assertTrue(emptyRes.nodesVisited >= 1)

        val savedRoot = checkNotNull(store.rawBytes(root.digest)).copyOf()
        store.overwriteRaw(root.digest, savedRoot.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() })
        assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) {
            RuntimeStateTreeV1.scanPrefix(root, emptyPrefix, RuntimeStateTreeScanLimitsV1(maxEntries = 10), store) {}
        }
        store.overwriteRaw(root.digest, savedRoot)
    }

    @Test
    fun expectedBeforeCheckedMutationsCollapseAndZeroStorageAmplification(): Unit = runBlocking {
        val store = InMemoryNodeStore()
        val keys = (0 until 100).map { i ->
            RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) {
                text("pos")
                text(i.toString().padStart(4, '0'))
            }
        }
        val initialEntries = keys.mapIndexed { i, k -> RuntimeStateTreeEntryV1.of(k, "v0-$i".encodeToByteArray()) }
        var root = RuntimeStateTreeV1.build(initialEntries, store).root
        val baselineNodeCount = store.size

        // Mismatched expectedBefore in a multi-key batch causes ZERO store writes/deletes.
        val writesBefore = store.puts
        val deletesBefore = store.removes
        assertFailure(RuntimeStateTreeFailureV1.EXPECTED_BEFORE_MISMATCH) {
            RuntimeStateTreeV1.applyMutations(
                root,
                listOf(
                    RuntimeStateTreeMutationV1.Put.update(keys[0], "v0-0".encodeToByteArray(), "v1-0".encodeToByteArray()),
                    RuntimeStateTreeMutationV1.Put.update(keys[1], "WRONG".encodeToByteArray(), "v1-1".encodeToByteArray()),
                ),
                store,
            )
        }
        assertEquals(writesBefore, store.puts)
        assertEquals(deletesBefore, store.removes)

        // Exact no-op update writes and deletes nothing.
        val noop = RuntimeStateTreeV1.applyMutations(
            root,
            listOf(RuntimeStateTreeMutationV1.Put.update(keys[0], "v0-0".encodeToByteArray(), "v0-0".encodeToByteArray())),
            store,
        )
        assertEquals(root, noop.newRoot)
        assertEquals(0, noop.nodesWritten)
        assertEquals(0, noop.nodesDeleted)

        // Duplicate key in batch rejected before any writes.
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeV1.applyMutations(
                root,
                listOf(
                    RuntimeStateTreeMutationV1.Put.update(keys[0], "v0-0".encodeToByteArray(), "a".encodeToByteArray()),
                    RuntimeStateTreeMutationV1.Put.update(keys[0], "v0-0".encodeToByteArray(), "b".encodeToByteArray()),
                ),
                store,
            )
        }

        // 200 repeated updates to 5 hot keys must NOT amplify stored node count.
        val currentValues = MutableList(100) { i -> "v0-$i".encodeToByteArray() }
        for (round in 1..200) {
            val mutations = (0 until 5).map { idx ->
                val next = "v$round-$idx".encodeToByteArray()
                RuntimeStateTreeMutationV1.Put.update(keys[idx], currentValues[idx], next).also {
                    currentValues[idx] = next
                }
            }
            val result = RuntimeStateTreeV1.applyMutations(root, mutations, store)
            root = result.newRoot
            assertTrue(result.nodesWritten > 0)
            assertEquals(result.nodesWritten, result.nodesDeleted)
        }
        assertEquals(baselineNodeCount, store.size)

        // Outside-before AND outside-after inserts around an existing deep branch with 0 inside mutations.
        val branchStore = InMemoryNodeStore()
        val b1 = RuntimeStateTreeKeyV1.of(byteArrayOf(0x50, 0x10, 0x01))
        val b2 = RuntimeStateTreeKeyV1.of(byteArrayOf(0x50, 0x10, 0x02))
        val beforeKey = RuntimeStateTreeKeyV1.of(byteArrayOf(0x20, 0x01))
        val afterKey = RuntimeStateTreeKeyV1.of(byteArrayOf(0x80.toByte(), 0x01))
        var bRoot = RuntimeStateTreeV1.build(
            listOf(
                RuntimeStateTreeEntryV1.of(b1, "1".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(b2, "2".encodeToByteArray()),
            ),
            branchStore,
        ).root
        bRoot = RuntimeStateTreeV1.applyMutations(
            bRoot,
            listOf(
                RuntimeStateTreeMutationV1.Put.insert(beforeKey, "before".encodeToByteArray()),
                RuntimeStateTreeMutationV1.Put.insert(afterKey, "after".encodeToByteArray()),
            ),
            branchStore,
        ).newRoot
        val expectedCombined = RuntimeStateTreeV1.build(
            listOf(
                RuntimeStateTreeEntryV1.of(beforeKey, "before".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(b1, "1".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(b2, "2".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(afterKey, "after".encodeToByteArray()),
            ),
            InMemoryNodeStore(),
        ).root
        assertEquals(expectedCombined, bRoot)

        // Prefix conflict fails closed unless all existing suffixed keys are deleted in the same batch.
        val prefixKey = RuntimeStateTreeKeyV1.of(byteArrayOf(0x50, 0x10))
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeV1.applyMutations(
                bRoot,
                listOf(RuntimeStateTreeMutationV1.Put.insert(prefixKey, "p".encodeToByteArray())),
                branchStore,
            )
        }
        val replacedRoot = RuntimeStateTreeV1.applyMutations(
            bRoot,
            listOf(
                RuntimeStateTreeMutationV1.Delete.of(b1, "1".encodeToByteArray()),
                RuntimeStateTreeMutationV1.Delete.of(b2, "2".encodeToByteArray()),
                RuntimeStateTreeMutationV1.Put.insert(prefixKey, "p".encodeToByteArray()),
            ),
            branchStore,
        ).newRoot
        val expectedReplaced = RuntimeStateTreeV1.build(
            listOf(
                RuntimeStateTreeEntryV1.of(beforeKey, "before".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(prefixKey, "p".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(afterKey, "after".encodeToByteArray()),
            ),
            InMemoryNodeStore(),
        ).root
        assertEquals(expectedReplaced, replacedRoot)
    }

    @Test
    fun untouchedSiblingTamperCannotBeSubstitutedAndIsCaughtOnReadOrAudit(): Unit = runBlocking {
        val store = InMemoryNodeStore()
        val kA1 = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text("branch-a"); text("1") }
        val kA2 = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text("branch-a"); text("2") }
        val kB1 = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) { text("branch-b"); text("1") }
        val kB2 = RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) { text("branch-b"); text("2") }

        val root0 = RuntimeStateTreeV1.build(
            listOf(
                RuntimeStateTreeEntryV1.of(kA1, "a1".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(kA2, "a2".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(kB1, "b1".encodeToByteArray()),
                RuntimeStateTreeEntryV1.of(kB2, "b2".encodeToByteArray()),
            ),
            store,
        ).root

        // Tamper with stored leaf in sibling branch B.
        val b1Digest = RuntimeStateTreeCodecV1.encodeLeaf(kB1, "b1".encodeToByteArray()).digest
        val b1Original = checkNotNull(store.rawBytes(b1Digest)).copyOf()
        store.overwriteRaw(b1Digest, b1Original.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() })

        // Mutating branch A keeps ONLY the previously authenticated sibling commitment to branch B.
        val root1 = RuntimeStateTreeV1.applyMutations(
            root0,
            listOf(RuntimeStateTreeMutationV1.Put.update(kA1, "a1".encodeToByteArray(), "a1-next".encodeToByteArray())),
            store,
        ).newRoot

        // Branch A reads cleanly at root1.
        val readA = RuntimeStateTreeV1.get(root1, kA1, store) as RuntimeStateTreePointResultV1.Present
        assertContentEquals("a1-next".encodeToByteArray(), readA.entry.copyValue())

        // Reading branch B or auditing the full tree at root1 detects the tampered block immediately.
        assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) { RuntimeStateTreeV1.get(root1, kB1, store) }
        assertFailure(RuntimeStateTreeFailureV1.CORRUPT_NODE) {
            RuntimeStateTreeV1.scanRange(root1, RuntimeStateTreeRangeV1.all(), RuntimeStateTreeScanLimitsV1(maxEntries = 100), store) {}
        }
    }

    @Test
    fun forgedNodeStructureAndChildRelationshipsFailClosed(): Unit = runBlocking {
        // Rehashed malformed nodes (matching SHA-256) must still fail structural decode/child checks.
        val validLeafA = RuntimeStateTreeCodecV1.encodeLeaf(RuntimeStateTreeKeyV1.of(byteArrayOf(0x12, 0x34)), byteArrayOf(1))
        val validLeafB = RuntimeStateTreeCodecV1.encodeLeaf(RuntimeStateTreeKeyV1.of(byteArrayOf(0x12, 0x44)), byteArrayOf(2))

        // 1. Wrong domain tag.
        val badDomain = buildRawNode(domain = "ukkera.runtime-state-tree/fake/v1", format = 1) {
            writeBytes(byteArrayOf(0x01))
            writeBytes(byteArrayOf(0x02))
        }
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeCodecV1.decodeAndVerify(RuntimeStateTreeNodeRefV1(sha256(badDomain), badDomain.size), badDomain)
        }

        // 2. Trailing garbage byte on valid leaf.
        val trailingLeaf = validLeafA.copyBytes() + byteArrayOf(0x00)
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeCodecV1.decodeAndVerify(RuntimeStateTreeNodeRefV1(sha256(trailingLeaf), trailingLeaf.size), trailingLeaf)
        }

        // 3. Branch with only 1 child in childMask.
        val oneChildBranch = buildRawBranch(
            splitNibble = 2,
            prefixBytes = byteArrayOf(0x12),
            mask = 1 shl 3,
            children = listOf(validLeafA.ref()),
        )
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeCodecV1.decodeAndVerify(
                RuntimeStateTreeNodeRefV1(sha256(oneChildBranch), oneChildBranch.size),
                oneChildBranch,
            )
        }

        // 4. Branch with odd splitNibble and non-zero unused low nibble in prefixBytes.
        val dirtyOddPrefixBranch = buildRawBranch(
            splitNibble = 1,
            prefixBytes = byteArrayOf(0x1F),
            mask = (1 shl 2) or (1 shl 3),
            children = listOf(validLeafA.ref(), validLeafB.ref()),
        )
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeCodecV1.decodeAndVerify(
                RuntimeStateTreeNodeRefV1(sha256(dirtyOddPrefixBranch), dirtyOddPrefixBranch.size),
                dirtyOddPrefixBranch,
            )
        }

        // 5. Non-monotonic splitNibble (child.splitNibble <= parent.splitNibble) fails on lookup.
        val childSameSplit = buildRawBranch(
            splitNibble = 2,
            prefixBytes = byteArrayOf(0x12),
            mask = (1 shl 3) or (1 shl 4),
            children = listOf(validLeafA.ref(), validLeafB.ref()),
        )
        val childSameRef = RuntimeStateTreeNodeRefV1(sha256(childSameSplit), childSameSplit.size)
        val parentSameSplit = buildRawBranch(
            splitNibble = 2,
            prefixBytes = byteArrayOf(0x12),
            mask = (1 shl 3) or (1 shl 4),
            children = listOf(childSameRef, validLeafB.ref()),
        )
        val parentRef = RuntimeStateTreeNodeRefV1(sha256(parentSameSplit), parentSameSplit.size)
        val badStore = InMemoryNodeStore()
        badStore.overwriteRaw(parentRef.digest, parentSameSplit)
        badStore.overwriteRaw(childSameRef.digest, childSameSplit)
        badStore.overwriteRaw(validLeafA.digest, validLeafA.copyBytes())
        badStore.overwriteRaw(validLeafB.digest, validLeafB.copyBytes())
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeV1.get(RuntimeStateTreeRootV1.of(parentRef), RuntimeStateTreeKeyV1.of(byteArrayOf(0x12, 0x34)), badStore)
        }

        // 6. Misdirected leaf (leaf nibble at split != slot direction).
        val misdirectedParent = buildRawBranch(
            splitNibble = 2,
            prefixBytes = byteArrayOf(0x12),
            mask = (1 shl 3) or (1 shl 4),
            children = listOf(validLeafB.ref(), validLeafA.ref()), // swapped!
        )
        val misdirectedRef = RuntimeStateTreeNodeRefV1(sha256(misdirectedParent), misdirectedParent.size)
        badStore.overwriteRaw(misdirectedRef.digest, misdirectedParent)
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeV1.get(RuntimeStateTreeRootV1.of(misdirectedRef), RuntimeStateTreeKeyV1.of(byteArrayOf(0x12, 0x34)), badStore)
        }

        // 7. Leaf shorter than parent.splitNibble fails child check.
        val shortLeaf = RuntimeStateTreeCodecV1.encodeLeaf(RuntimeStateTreeKeyV1.of(byteArrayOf(0x12)), byteArrayOf(9))
        val parentOverShortLeaf = buildRawBranch(
            splitNibble = 2,
            prefixBytes = byteArrayOf(0x12),
            mask = (1 shl 3) or (1 shl 4),
            children = listOf(shortLeaf.ref(), validLeafB.ref()),
        )
        val overShortRef = RuntimeStateTreeNodeRefV1(sha256(parentOverShortLeaf), parentOverShortLeaf.size)
        badStore.overwriteRaw(overShortRef.digest, parentOverShortLeaf)
        badStore.overwriteRaw(shortLeaf.digest, shortLeaf.copyBytes())
        assertFailure(RuntimeStateTreeFailureV1.MALFORMED) {
            RuntimeStateTreeV1.get(RuntimeStateTreeRootV1.of(overShortRef), RuntimeStateTreeKeyV1.of(byteArrayOf(0x12, 0x34)), badStore)
        }
    }

    @Test
    fun reservationActivePositionMembershipFlipPreservesSiblingReservations(): Unit = runBlocking {
        val store = InMemoryNodeStore()
        fun reservationMemberKey(resId: String, allocId: String): RuntimeStateTreeKeyV1 =
            RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.STOCK_RESERVATION_MEMBERS) {
                text(resId)
                text(StockRelationalKindsV2.ALLOCATION)
                text("line-1")
                text(allocId)
            }

        fun reservingPositionKey(posId: String, allocId: String): RuntimeStateTreeKeyV1 =
            RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.STOCK_RESERVING_POSITION_MEMBERS) {
                text(posId)
                text(StockRelationalKindsV2.ALLOCATION)
                text(allocId)
            }

        val members = listOf(
            Triple("res-1", "pos-A", "alloc-1a"),
            Triple("res-2", "pos-A", "alloc-2a"),
            Triple("res-2", "pos-B", "alloc-2b"),
            Triple("res-3", "pos-A", "alloc-3a"),
            Triple("res-3", "pos-B", "alloc-3b"),
        )
        val initialEntries = buildList {
            for ((resId, posId, allocId) in members) {
                add(RuntimeStateTreeEntryV1.of(reservationMemberKey(resId, allocId), posId.encodeToByteArray()))
                add(RuntimeStateTreeEntryV1.of(reservingPositionKey(posId, allocId), resId.encodeToByteArray()))
            }
        }
        val root0 = RuntimeStateTreeV1.build(initialEntries, store).root

        // Finalize res-2: read its authenticated STOCK_RESERVATION_MEMBERS subtree and delete its active position claims.
        val res2Prefix = RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.STOCK_RESERVATION_MEMBERS) {
            text("res-2")
        }
        val releaseDeletes = mutableListOf<RuntimeStateTreeMutationV1>()
        val scan = RuntimeStateTreeV1.scanPrefix(
            root = root0,
            prefix = res2Prefix,
            limits = RuntimeStateTreeScanLimitsV1(maxEntries = 128, failIfTruncated = true),
            store = store,
        ) { entry ->
            val decoded = RuntimeStateTreeKeyDecoderV1.decode(entry.key)
            val allocId = (decoded.fields[3] as RuntimeStateTreeKeyFieldV1.Text).value
            val posId = entry.copyValue().decodeToString()
            releaseDeletes += RuntimeStateTreeMutationV1.Delete.of(
                reservingPositionKey(posId, allocId),
                "res-2".encodeToByteArray(),
            )
        }
        assertEquals(2, scan.entryCount)

        val root1 = RuntimeStateTreeV1.applyMutations(root0, releaseDeletes, store).newRoot

        // Both pos-A and pos-B retain exact active memberships for res-1 and res-3 only.
        suspend fun activeAllocIds(posId: String): List<String> {
            val out = mutableListOf<String>()
            val prefix = RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.STOCK_RESERVING_POSITION_MEMBERS) {
                text(posId)
            }
            RuntimeStateTreeV1.scanPrefix(root1, prefix, RuntimeStateTreeScanLimitsV1(maxEntries = 100, failIfTruncated = true), store) {
                val decoded = RuntimeStateTreeKeyDecoderV1.decode(it.key)
                out += (decoded.fields[2] as RuntimeStateTreeKeyFieldV1.Text).value
            }
            return out
        }

        assertEquals(listOf("alloc-1a", "alloc-3a"), activeAllocIds("pos-A"))
        assertEquals(listOf("alloc-3b"), activeAllocIds("pos-B"))
        assertEquals(
            RuntimeStateTreePointResultV1.Absent,
            RuntimeStateTreeV1.get(root1, reservingPositionKey("pos-A", "alloc-2a"), store),
        )
        assertEquals(
            RuntimeStateTreePointResultV1.Absent,
            RuntimeStateTreeV1.get(root1, reservingPositionKey("pos-B", "alloc-2b"), store),
        )
        assertNull(
            RuntimeStateTreeV1.scanPrefix(
                RuntimeStateTreeRootV1.EMPTY,
                res2Prefix,
                RuntimeStateTreeScanLimitsV1(maxEntries = 10),
                store,
            ) {}.lastKey,
        )
    }

    private inline fun assertFailure(
        expected: RuntimeStateTreeFailureV1,
        block: () -> Unit,
    ) {
        try {
            block()
        } catch (rejected: RuntimeStateTreeRejectedV1) {
            assertEquals(expected, rejected.failure)
            return
        }
        fail("Expected RuntimeStateTreeRejectedV1($expected) but completed normally")
    }

    private class InMemoryNodeStore : RuntimeStateTreeNodeStoreV1 {
        private val nodes = LinkedHashMap<PayloadDigest, ByteArray>()
        var reads: Int = 0
            private set
        var puts: Int = 0
            private set
        var removes: Int = 0
            private set

        val size: Int get() = nodes.size

        fun rawBytes(digest: PayloadDigest): ByteArray? = nodes[digest]?.copyOf()
        fun overwriteRaw(digest: PayloadDigest, bytes: ByteArray) { nodes[digest] = bytes.copyOf() }
        fun deleteRaw(digest: PayloadDigest) { nodes.remove(digest) }

        override suspend fun readNode(digest: PayloadDigest): ByteArray? {
            reads++
            return nodes[digest]?.copyOf()
        }

        override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray) {
            puts++
            nodes[digest] = bytes.copyOf()
        }

        override suspend fun removeNode(digest: PayloadDigest) {
            removes++
            nodes.remove(digest)
        }
    }

    private class RawFrameBuilder {
        private val bytes = ArrayList<Byte>(128)
        fun writeInt(value: Int) {
            for (shift in 24 downTo 0 step 8) bytes.add(((value ushr shift) and 0xFF).toByte())
        }
        fun writeBytes(value: ByteArray) {
            writeInt(value.size)
            for (b in value) bytes.add(b)
        }
        fun writeText(value: String) = writeBytes(value.encodeToByteArray())
        fun writeDigest(digest: PayloadDigest) {
            val hex = digest.value
            for (i in 0 until 32) {
                val hi = hex[i * 2].digitToInt(16)
                val lo = hex[i * 2 + 1].digitToInt(16)
                bytes.add(((hi shl 4) or lo).toByte())
            }
        }
        fun finish(): ByteArray = bytes.toByteArray()
    }

    private fun buildRawNode(domain: String, format: Int, body: RawFrameBuilder.() -> Unit): ByteArray {
        val builder = RawFrameBuilder()
        builder.writeText(domain)
        builder.writeInt(format)
        builder.body()
        return builder.finish()
    }

    private fun buildRawBranch(
        splitNibble: Int,
        prefixBytes: ByteArray,
        mask: Int,
        children: List<RuntimeStateTreeNodeRefV1>,
    ): ByteArray = buildRawNode("ukkera.runtime-state-tree/branch/v1", 1) {
        writeInt(splitNibble)
        writeBytes(prefixBytes)
        writeInt(mask)
        for (child in children) {
            writeDigest(child.digest)
            writeInt(child.byteLength)
        }
    }
}
