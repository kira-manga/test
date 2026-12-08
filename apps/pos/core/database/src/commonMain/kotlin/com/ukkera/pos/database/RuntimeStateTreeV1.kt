package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Immutable key-value entry stored in or returned by [RuntimeStateTreeV1]. */
internal class RuntimeStateTreeEntryV1 private constructor(
    val key: RuntimeStateTreeKeyV1,
    private val rawValue: ByteArray,
) {
    val valueSize: Int get() = rawValue.size

    fun copyValue(): ByteArray = rawValue.copyOf()

    internal fun unsafeValue(): ByteArray = rawValue

    override fun equals(other: Any?): Boolean =
        other is RuntimeStateTreeEntryV1 && key == other.key && rawValue.contentEquals(other.rawValue)

    override fun hashCode(): Int = 31 * key.hashCode() + rawValue.contentHashCode()

    override fun toString(): String = "RuntimeStateTreeEntryV1(keyBytes=${key.byteLength}, valueBytes=${rawValue.size})"

    companion object {
        fun of(key: RuntimeStateTreeKeyV1, value: ByteArray): RuntimeStateTreeEntryV1 {
            stateTreeCapacityV1(value.size <= RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
            return RuntimeStateTreeEntryV1(key, value.copyOf())
        }

        internal fun adoptVerified(key: RuntimeStateTreeKeyV1, ownedValue: ByteArray): RuntimeStateTreeEntryV1 {
            stateTreeCapacityV1(ownedValue.size <= RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
            return RuntimeStateTreeEntryV1(key, ownedValue)
        }
    }
}

/**
 * Authenticated point lookup result.
 *
 * [Absent] is returned ONLY when authenticated by [RuntimeStateTreeRootV1.EMPTY], a verified
 * branch prefix divergence, an empty slot in a verified branch, or a verified distinct leaf.
 * Missing or corrupt nodes always throw [RuntimeStateTreeRejectedV1].
 */
internal sealed interface RuntimeStateTreePointResultV1 {
    data class Present(val entry: RuntimeStateTreeEntryV1) : RuntimeStateTreePointResultV1
    data object Absent : RuntimeStateTreePointResultV1
}

/**
 * Explicit resource bounds for a streamed range scan.
 *
 * Set [failIfTruncated] to `true` for queries requiring a complete unpaginated set (e.g.,
 * stock selector membership); exceeding [maxEntries] then fails closed with
 * [RuntimeStateTreeFailureV1.CAPACITY] instead of returning `hasMore = true`.
 */
internal data class RuntimeStateTreeScanLimitsV1(
    val maxEntries: Int,
    val maxNodesVisited: Int = RuntimeStateTreeProfileV1.MAX_SCAN_NODES,
    val maxBytesRead: Long = RuntimeStateTreeProfileV1.MAX_SCAN_BYTES,
    val failIfTruncated: Boolean = false,
) {
    init {
        stateTreeShapeV1(maxEntries >= 1 && maxNodesVisited >= 1 && maxBytesRead >= 1L)
        stateTreeCapacityV1(
            maxNodesVisited <= RuntimeStateTreeProfileV1.MAX_SCAN_NODES &&
                maxBytesRead <= RuntimeStateTreeProfileV1.MAX_SCAN_BYTES,
        )
    }
}

internal data class RuntimeStateTreeScanResultV1(
    val entryCount: Int,
    val hasMore: Boolean,
    val lastKey: RuntimeStateTreeKeyV1?,
    val nodesVisited: Int,
    val bytesRead: Long,
)

/** Expected authenticated state at `expectedRoot` prior to a mutation. */
internal sealed interface RuntimeStateTreeExpectedBeforeV1 {
    data object Absent : RuntimeStateTreeExpectedBeforeV1

    class Present private constructor(private val rawValue: ByteArray) : RuntimeStateTreeExpectedBeforeV1 {
        val valueSize: Int get() = rawValue.size
        fun copyValue(): ByteArray = rawValue.copyOf()
        internal fun unsafeValue(): ByteArray = rawValue
        override fun equals(other: Any?): Boolean = other is Present && rawValue.contentEquals(other.rawValue)
        override fun hashCode(): Int = rawValue.contentHashCode()
        override fun toString(): String = "Present(valueBytes=${rawValue.size})"

        companion object {
            fun of(expectedValue: ByteArray): Present {
                stateTreeCapacityV1(expectedValue.size <= RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
                return Present(expectedValue.copyOf())
            }
        }
    }
}

/** One expected-before checked state transition against a fixed authenticated root. */
internal sealed interface RuntimeStateTreeMutationV1 {
    val key: RuntimeStateTreeKeyV1
    val expectedBefore: RuntimeStateTreeExpectedBeforeV1

    class Put private constructor(
        override val key: RuntimeStateTreeKeyV1,
        override val expectedBefore: RuntimeStateTreeExpectedBeforeV1,
        private val rawValue: ByteArray,
    ) : RuntimeStateTreeMutationV1 {
        val valueSize: Int get() = rawValue.size
        fun copyValue(): ByteArray = rawValue.copyOf()
        internal fun unsafeValue(): ByteArray = rawValue

        companion object {
            fun insert(key: RuntimeStateTreeKeyV1, value: ByteArray): Put {
                stateTreeCapacityV1(value.size <= RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
                return Put(key, RuntimeStateTreeExpectedBeforeV1.Absent, value.copyOf())
            }

            fun update(
                key: RuntimeStateTreeKeyV1,
                expectedValue: ByteArray,
                newValue: ByteArray,
            ): Put {
                stateTreeCapacityV1(newValue.size <= RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
                return Put(key, RuntimeStateTreeExpectedBeforeV1.Present.of(expectedValue), newValue.copyOf())
            }

            fun of(
                key: RuntimeStateTreeKeyV1,
                expectedBefore: RuntimeStateTreeExpectedBeforeV1,
                value: ByteArray,
            ): Put {
                stateTreeCapacityV1(value.size <= RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
                return Put(key, expectedBefore, value.copyOf())
            }
        }
    }

    class Delete private constructor(
        override val key: RuntimeStateTreeKeyV1,
        override val expectedBefore: RuntimeStateTreeExpectedBeforeV1.Present,
    ) : RuntimeStateTreeMutationV1 {
        companion object {
            fun of(key: RuntimeStateTreeKeyV1, expectedValue: ByteArray): Delete =
                Delete(key, RuntimeStateTreeExpectedBeforeV1.Present.of(expectedValue))

            fun of(
                key: RuntimeStateTreeKeyV1,
                expectedBefore: RuntimeStateTreeExpectedBeforeV1.Present,
            ): Delete = Delete(key, expectedBefore)
        }
    }
}

internal data class RuntimeStateTreeMutationResultV1(
    val newRoot: RuntimeStateTreeRootV1,
    val nodesWritten: Int,
    val nodesDeleted: Int,
    val nodesRead: Int,
)

internal data class RuntimeStateTreeBuildResultV1(
    val root: RuntimeStateTreeRootV1,
    val entryCount: Int,
    val nodesWritten: Int,
    val totalNodeBytes: Long,
)

/**
 * Pure iterative engine for the canonical compressed Radix-16 (nibble) Patricia Merkle trie.
 *
 * Properties:
 * - **Canonical root**: depends strictly on the live `(key -> value)` map, independent of
 *   insert/update/delete/build order. Single-child branches collapse canonically on delete.
 * - **Authenticated reads**: every node read must match the committed encoding. The bounded
 *   writer point path can compare live bytes with a previously verified branch encoding.
 *   Every descent checks strict split monotonicity and child prefix/direction continuity.
 * - **Zero recursion**: all operations use explicit heap stacks to stay safe on mobile/iOS
 *   stacks even under adversarial `MAX_KEY_BYTES` key depths.
 * - **Transactional reclamation**: [applyMutations] verifies every mutation's expected-before
 *   state against `expectedRoot` before issuing any write/delete batch, and deletes obsoleted
 *   path digests in the same transaction to avoid storage amplification.
 */
internal object RuntimeStateTreeV1 {
    private enum class PrefixBoundRelation {
        ALL_LESS,
        ALL_GREATER,
        ALL_GREATER_OR_EQUAL,
        OVERLAPS,
    }

    /** Authenticate point presence or proven absence of [key] at [root]. */
    suspend fun get(
        root: RuntimeStateTreeRootV1,
        key: RuntimeStateTreeKeyV1,
        store: RuntimeStateTreeNodeStoreV1,
    ): RuntimeStateTreePointResultV1 = getWithLocatedNodeRead(root, key) { ref, parent, direction ->
        currentCoroutineContext().ensureActive()
        val raw = requireNodeBytes(store.readLocatedNode(ref, parent, direction))
        currentCoroutineContext().ensureActive()
        raw
    }

    /** One point descent over raw nodes. The caller still supplies current bytes for every
     * visited digest and this engine authenticates each node and its parent relationship. */
    internal inline fun getWithNodeRead(
        root: RuntimeStateTreeRootV1,
        key: RuntimeStateTreeKeyV1,
        branchProofs: RuntimeStateTreeCodecV1.PointBranchProofs? = null,
        readNode: (PayloadDigest) -> ByteArray,
    ): RuntimeStateTreePointResultV1 = getWithLocatedNodeRead(root, key, branchProofs) { ref, _, _ ->
        readNode(ref.digest)
    }

    internal inline fun getWithLocatedNodeRead(
        root: RuntimeStateTreeRootV1,
        key: RuntimeStateTreeKeyV1,
        branchProofs: RuntimeStateTreeCodecV1.PointBranchProofs? = null,
        readNode: (RuntimeStateTreeNodeRefV1, RuntimeStateTreeNodeV1.Branch?, Int) -> ByteArray,
    ): RuntimeStateTreePointResultV1 {
        val rootRef = root.nodeRefOrNull() ?: return RuntimeStateTreePointResultV1.Absent
        var currentRef = rootRef
        var parentBranch: RuntimeStateTreeNodeV1.Branch? = null
        var parentDir = -1
        var steps = 0
        while (true) {
            stateTreeShapeV1(++steps <= RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES + 1)
            val node = verifyLoadedNode(
                currentRef, readNode(currentRef, parentBranch, parentDir), parentBranch, parentDir, branchProofs,
            )
            when (node) {
                is RuntimeStateTreeNodeV1.Leaf -> {
                    return if (node.key == key) {
                        RuntimeStateTreePointResultV1.Present(
                            RuntimeStateTreeEntryV1.adoptVerified(node.key, node.copyValue()),
                        )
                    } else {
                        RuntimeStateTreePointResultV1.Absent
                    }
                }
                is RuntimeStateTreeNodeV1.Branch -> {
                    if (key.nibbleLength <= node.splitNibble) {
                        return RuntimeStateTreePointResultV1.Absent
                    }
                    val common = commonNibblePrefixBytes(
                        node.unsafePrefixBytes(),
                        node.splitNibble,
                        key.unsafeBytes(),
                        key.nibbleLength,
                    )
                    if (common < node.splitNibble) {
                        return RuntimeStateTreePointResultV1.Absent
                    }
                    val dir = key.nibbleAt(node.splitNibble)
                    val nextRef = node.childAt(dir) ?: return RuntimeStateTreePointResultV1.Absent
                    parentBranch = node
                    parentDir = dir
                    currentRef = nextRef
                }
            }
        }
    }

    /** Convenience prefix scan over [prefix] with optional exclusive cursor [afterExclusive]. */
    suspend fun scanPrefix(
        root: RuntimeStateTreeRootV1,
        prefix: RuntimeStateTreePrefixV1,
        limits: RuntimeStateTreeScanLimitsV1,
        store: RuntimeStateTreeNodeStoreV1,
        afterExclusive: RuntimeStateTreeKeyV1? = null,
        onEntry: suspend (RuntimeStateTreeEntryV1) -> Unit,
    ): RuntimeStateTreeScanResultV1 {
        val range = if (afterExclusive == null) prefix.toRange() else prefix.toRangeAfter(afterExclusive)
        return scanRange(root, range, limits, store, onEntry)
    }

    /**
     * Bounded, authenticated in-order range scan over [range].
     *
     * Always verifies the root node when [root] is non-empty, prunes out-of-range child slots
     * against their authenticated parent branch, enforces strictly ascending emitted key order,
     * and distinguishes authenticated empty ranges from missing/corrupt data.
     */
    suspend fun scanRange(
        root: RuntimeStateTreeRootV1,
        range: RuntimeStateTreeRangeV1,
        limits: RuntimeStateTreeScanLimitsV1,
        store: RuntimeStateTreeNodeStoreV1,
        onEntry: suspend (RuntimeStateTreeEntryV1) -> Unit,
    ): RuntimeStateTreeScanResultV1 = scanRange(root, range, limits, store, descending = false, onEntry = onEntry)

    /** Authenticated floor within [range]. Visits the upper boundary first, even when a
     * frequently changed row has a long sequence of older versions in the range. */
    suspend fun lastInRange(root: RuntimeStateTreeRootV1, range: RuntimeStateTreeRangeV1,
        store: RuntimeStateTreeNodeStoreV1): RuntimeStateTreeEntryV1? {
        var last: RuntimeStateTreeEntryV1? = null
        scanRange(root, range, RuntimeStateTreeScanLimitsV1(1), store, descending = true) { last = it }
        return last
    }

    internal suspend fun lastInRangeWithLocatedNodeRead(
        root: RuntimeStateTreeRootV1,
        range: RuntimeStateTreeRangeV1,
        branchProofs: RuntimeStateTreeCodecV1.PointBranchProofs? = null,
        readNode: suspend (RuntimeStateTreeNodeRefV1, RuntimeStateTreeNodeV1.Branch?, Int) -> ByteArray,
    ): RuntimeStateTreeEntryV1? {
        var last: RuntimeStateTreeEntryV1? = null
        scanRange(
            root = root,
            range = range,
            limits = RuntimeStateTreeScanLimitsV1(1),
            store = null,
            descending = true,
            branchProofs = branchProofs,
            readLocated = readNode,
        ) { last = it }
        return last
    }

    private suspend fun scanRange(
        root: RuntimeStateTreeRootV1,
        range: RuntimeStateTreeRangeV1,
        limits: RuntimeStateTreeScanLimitsV1,
        store: RuntimeStateTreeNodeStoreV1?,
        descending: Boolean,
        branchProofs: RuntimeStateTreeCodecV1.PointBranchProofs? = null,
        readLocated: (suspend (RuntimeStateTreeNodeRefV1, RuntimeStateTreeNodeV1.Branch?, Int) -> ByteArray)? = null,
        onEntry: suspend (RuntimeStateTreeEntryV1) -> Unit,
    ): RuntimeStateTreeScanResultV1 {
        val rootRef = root.nodeRefOrNull()
            ?: return RuntimeStateTreeScanResultV1(0, hasMore = false, lastKey = null, nodesVisited = 0, bytesRead = 0L)

        var nodesVisited = 0
        var bytesRead = 0L
        var entryCount = 0
        var hasMore = false
        var lastKey: RuntimeStateTreeKeyV1? = null

        suspend fun loadBounded(
            ref: RuntimeStateTreeNodeRefV1,
            parent: RuntimeStateTreeNodeV1.Branch?,
            direction: Int,
        ): RuntimeStateTreeNodeV1 {
            stateTreeCapacityV1(nodesVisited < limits.maxNodesVisited)
            stateTreeCapacityV1(ref.byteLength.toLong() <= limits.maxBytesRead - bytesRead)
            val node = if (readLocated != null) {
                currentCoroutineContext().ensureActive()
                val raw = readLocated(ref, parent, direction)
                currentCoroutineContext().ensureActive()
                verifyLoadedNode(ref, raw, parent, direction, branchProofs)
            } else {
                loadAndVerifyNode(checkNotNull(store), ref, parent, direction)
            }
            nodesVisited++
            bytesRead += ref.byteLength.toLong()
            return node
        }

        suspend fun handleLeaf(leaf: RuntimeStateTreeNodeV1.Leaf): Boolean {
            if (!range.contains(leaf.key)) return true
            lastKey?.let { prev -> stateTreeShapeV1(if (descending) prev > leaf.key else prev < leaf.key) }
            if (entryCount == limits.maxEntries) {
                stateTreeCapacityV1(!limits.failIfTruncated)
                hasMore = true
                return false
            }
            val entry = RuntimeStateTreeEntryV1.adoptVerified(leaf.key, leaf.copyValue())
            onEntry(entry)
            lastKey = leaf.key
            entryCount++
            return true
        }

        val rootNode = loadBounded(rootRef, null, -1)
        when (rootNode) {
            is RuntimeStateTreeNodeV1.Leaf -> {
                handleLeaf(rootNode)
                return RuntimeStateTreeScanResultV1(entryCount, hasMore, lastKey, nodesVisited, bytesRead)
            }
            is RuntimeStateTreeNodeV1.Branch -> {
                if (!branchCanOverlapRange(rootNode, range)) {
                    return RuntimeStateTreeScanResultV1(0, hasMore = false, lastKey = null, nodesVisited, bytesRead)
                }
                val stack = ArrayList<ScanFrame>(32)
                stack.add(ScanFrame(rootNode, 0))
                while (stack.isNotEmpty()) {
                    val top = stack[stack.lastIndex]
                    var descended = false
                    var stopped = false
                    while (top.nextNibble < 16) {
                        val next = top.nextNibble++
                        val dir = if (descending) 15 - next else next
                        val childRef = top.branch.childAt(dir) ?: continue
                        if (!childSlotCanOverlapRange(top.branch, dir, range)) continue
                        val childNode = loadBounded(childRef, top.branch, dir)
                        when (childNode) {
                            is RuntimeStateTreeNodeV1.Leaf -> {
                                if (!handleLeaf(childNode)) {
                                    stopped = true
                                    break
                                }
                            }
                            is RuntimeStateTreeNodeV1.Branch -> {
                                if (branchCanOverlapRange(childNode, range)) {
                                    stateTreeShapeV1(stack.size <= RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES)
                                    stack.add(ScanFrame(childNode, 0))
                                    descended = true
                                    break
                                }
                            }
                        }
                    }
                    if (stopped) break
                    if (!descended && top.nextNibble >= 16) {
                        stack.removeAt(stack.lastIndex)
                    }
                }
                return RuntimeStateTreeScanResultV1(entryCount, hasMore, lastKey, nodesVisited, bytesRead)
            }
        }
    }

    /**
     * Atomically verifies every mutation's expected-before value/absence against [expectedRoot],
     * builds the canonical replacement paths (including canonical single-child branch collapse),
     * and applies disjoint node writes and obsolete-node deletes via [store].
     *
     * On any validation, integrity, or expected-before mismatch, throws [RuntimeStateTreeRejectedV1]
     * BEFORE invoking [RuntimeStateTreeNodeStoreV1.applyNodeBatch].
     */
    suspend fun applyMutations(
        expectedRoot: RuntimeStateTreeRootV1,
        mutations: List<RuntimeStateTreeMutationV1>,
        store: RuntimeStateTreeNodeStoreV1,
        writeBatchSize: Int = RuntimeStateTreeProfileV1.DEFAULT_WRITE_BATCH_NODES,
        branchProofs: RuntimeStateTreeCodecV1.PointBranchProofs? = null,
    ): RuntimeStateTreeMutationResultV1 {
        stateTreeShapeV1(writeBatchSize in 1..RuntimeStateTreeProfileV1.MAX_MUTATION_BATCH)
        val selection = readMutationPlan(planMutations(expectedRoot, mutations, branchProofs)) { request ->
            currentCoroutineContext().ensureActive()
            val raw = requireNodeBytes(store.readLocatedNode(request.ref, request.parent, request.direction))
            currentCoroutineContext().ensureActive()
            raw
        }
        return persistMutations(selection, store, writeBatchSize)
    }

    internal sealed interface MutationPlanStep {
        class Read(
            val ref: RuntimeStateTreeNodeRefV1,
            val parent: RuntimeStateTreeNodeV1.Branch?,
            val direction: Int,
        ) : MutationPlanStep {
            var bytes: ByteArray? = null
        }

        class Ready(
            val result: RuntimeStateTreeMutationResultV1,
            val writes: List<RuntimeStateTreeEncodedNodeV1>,
            val deletes: List<PayloadDigest>,
        ) : MutationPlanStep
    }

    internal inline fun readMutationPlan(
        plan: Sequence<MutationPlanStep>,
        readNode: (MutationPlanStep.Read) -> ByteArray,
    ): MutationPlanStep.Ready {
        val steps = plan.iterator()
        while (steps.hasNext()) {
            when (val step = steps.next()) {
                is MutationPlanStep.Read -> step.bytes = readNode(step)
                is MutationPlanStep.Ready -> {
                    stateTreeShapeV1(!steps.hasNext())
                    return step
                }
            }
        }
        error("Incomplete checkpoint mutation plan")
    }

    /** Yields each required node read and prepares a complete replacement without writing. */
    internal fun planMutations(
        expectedRoot: RuntimeStateTreeRootV1,
        mutations: List<RuntimeStateTreeMutationV1>,
        branchProofs: RuntimeStateTreeCodecV1.PointBranchProofs?,
        placement: RuntimeStateTreePlacementPlan? = null,
    ): Sequence<MutationPlanStep> = sequence {
        stateTreeCapacityV1(mutations.size <= RuntimeStateTreeProfileV1.MAX_MUTATION_BATCH)

        suspend fun SequenceScope<MutationPlanStep>.loadNode(
            ref: RuntimeStateTreeNodeRefV1,
            parent: RuntimeStateTreeNodeV1.Branch?,
            direction: Int,
        ): RuntimeStateTreeNodeV1 {
            val request = MutationPlanStep.Read(ref, parent, direction)
            yield(request)
            val raw = requireNodeBytes(request.bytes)
            request.bytes = null
            return verifyLoadedNode(ref, raw, parent, direction, branchProofs).also { node ->
                if (node is RuntimeStateTreeNodeV1.Branch) placement?.recordOldBranch(ref.digest, node)
            }
        }

        val rootRef = expectedRoot.nodeRefOrNull()
        if (mutations.isEmpty()) {
            if (rootRef != null) loadNode(rootRef, null, -1)
            val result = RuntimeStateTreeMutationResultV1(
                expectedRoot, nodesWritten = 0, nodesDeleted = 0, nodesRead = if (rootRef == null) 0 else 1,
            )
            yield(MutationPlanStep.Ready(result, emptyList(), emptyList()))
            return@sequence
        }

        val sorted = mutations.sortedBy { it.key }
        var lastPutKey: RuntimeStateTreeKeyV1? = null
        for (index in sorted.indices) {
            val mutation = sorted[index]
            if (index > 0) {
                stateTreeShapeV1(sorted[index - 1].key < mutation.key)
            }
            if (mutation is RuntimeStateTreeMutationV1.Put) {
                lastPutKey?.let { prevPut -> stateTreeShapeV1(!prevPut.isPrefixOf(mutation.key)) }
                lastPutKey = mutation.key
            }
        }

        val obsoleted = LinkedHashSet<PayloadDigest>()
        val stagedWrites = LinkedHashMap<PayloadDigest, RuntimeStateTreeEncodedNodeV1>()
        var nodesRead = 0

        fun stageLeaf(key: RuntimeStateTreeKeyV1, value: ByteArray): RuntimeStateTreeNodeRefV1 {
            val encoded = RuntimeStateTreeCodecV1.encodeLeaf(key, value)
            stagedWrites[encoded.digest] = encoded
            return encoded.ref()
        }

        fun stageBranch(
            prefixBytes: ByteArray,
            splitNibble: Int,
            slots: Array<RuntimeStateTreeNodeRefV1?>,
        ): RuntimeStateTreeNodeRefV1 {
            val encoded = RuntimeStateTreeCodecV1.encodeBranch(prefixBytes, splitNibble, slots)
            placement?.recordNewBranch(encoded.digest, prefixBytes, splitNibble, slots)
            stagedWrites[encoded.digest] = encoded
            return encoded.ref()
        }

        fun buildFromSortedItems(items: List<BuildItem>): RuntimeStateTreeNodeRefV1 =
            buildCanonicalItems(items, ::stageLeaf, ::stageBranch)

        fun buildFromAbsentPuts(fromIndex: Int, toIndex: Int): RuntimeStateTreeNodeRefV1 {
            val items = ArrayList<BuildItem>(toIndex - fromIndex)
            for (i in fromIndex until toIndex) {
                val m = sorted[i]
                stateTreeExpectedBeforeV1(m.expectedBefore is RuntimeStateTreeExpectedBeforeV1.Absent)
                val put = m as? RuntimeStateTreeMutationV1.Put
                    ?: throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.EXPECTED_BEFORE_MISMATCH)
                items.add(BuildItem.Leaf(put.key, put.unsafeValue()))
            }
            return buildFromSortedItems(items)
        }

        val stack = ArrayList<ApplyFrame>(32)

        suspend fun SequenceScope<MutationPlanStep>.enterNode(
            nodeRef: RuntimeStateTreeNodeRefV1?,
            parentBranch: RuntimeStateTreeNodeV1.Branch?,
            parentDir: Int,
            fromIndex: Int,
            toIndex: Int,
        ): EnterResult {
            if (nodeRef == null) {
                return EnterResult.Immediate(buildFromAbsentPuts(fromIndex, toIndex))
            }
            val node = loadNode(nodeRef, parentBranch, parentDir)
            nodesRead++
            when (node) {
                is RuntimeStateTreeNodeV1.Leaf -> {
                    val existingKey = node.key
                    val existingValue = node.unsafeValue()
                    var matchedExisting = false
                    var existingDeleted = false
                    var existingUpdatedValue: ByteArray? = null
                    var prefixConflictWithExisting = false

                    for (i in fromIndex until toIndex) {
                        val m = sorted[i]
                        if (m.key == existingKey) {
                            matchedExisting = true
                            val expected = m.expectedBefore as? RuntimeStateTreeExpectedBeforeV1.Present
                                ?: throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.EXPECTED_BEFORE_MISMATCH)
                            stateTreeExpectedBeforeV1(expected.unsafeValue().contentEquals(existingValue))
                            when (m) {
                                is RuntimeStateTreeMutationV1.Delete -> existingDeleted = true
                                is RuntimeStateTreeMutationV1.Put -> existingUpdatedValue = m.unsafeValue()
                            }
                        } else {
                            stateTreeExpectedBeforeV1(m.expectedBefore is RuntimeStateTreeExpectedBeforeV1.Absent)
                            stateTreeShapeV1(m is RuntimeStateTreeMutationV1.Put)
                            if (m.key.isPrefixOf(existingKey) || existingKey.isPrefixOf(m.key)) {
                                prefixConflictWithExisting = true
                            }
                        }
                    }

                    if (!existingDeleted) {
                        stateTreeShapeV1(!prefixConflictWithExisting)
                    }

                    // Exact no-op when only touching existingKey with identical value.
                    if (matchedExisting && (toIndex - fromIndex == 1) && !existingDeleted &&
                        existingUpdatedValue != null && existingUpdatedValue.contentEquals(existingValue)
                    ) {
                        return EnterResult.Immediate(nodeRef)
                    }

                    val surviving = ArrayList<BuildItem>(toIndex - fromIndex + 1)
                    var existingEmitted = matchedExisting
                    for (i in fromIndex until toIndex) {
                        val m = sorted[i]
                        if (!existingEmitted && existingKey < m.key) {
                            surviving.add(BuildItem.Leaf(existingKey, existingValue))
                            existingEmitted = true
                        }
                        if (m is RuntimeStateTreeMutationV1.Put) {
                            surviving.add(BuildItem.Leaf(m.key, m.unsafeValue()))
                        }
                    }
                    if (!existingEmitted) {
                        surviving.add(BuildItem.Leaf(existingKey, existingValue))
                    }

                    obsoleted.add(nodeRef.digest)
                    if (surviving.isEmpty()) {
                        return EnterResult.Immediate(null)
                    }
                    return EnterResult.Immediate(buildFromSortedItems(surviving))
                }

                is RuntimeStateTreeNodeV1.Branch -> {
                    val branchPrefix = node.unsafePrefixBytes()
                    val split = node.splitNibble
                    var insideStart = fromIndex
                    var insideEnd = fromIndex
                    var seenInsideOrAfter = false
                    var seenAfter = false
                    var prefixConflictBefore = false

                    for (i in fromIndex until toIndex) {
                        val m = sorted[i]
                        val rel = classifyKeyAgainstBranch(m.key, branchPrefix, split)
                        when {
                            rel < 0 -> {
                                stateTreeShapeV1(!seenInsideOrAfter)
                                stateTreeExpectedBeforeV1(m.expectedBefore is RuntimeStateTreeExpectedBeforeV1.Absent)
                                stateTreeShapeV1(m is RuntimeStateTreeMutationV1.Put)
                                if (rel == -2) {
                                    prefixConflictBefore = true
                                }
                                insideStart = i + 1
                                insideEnd = i + 1
                            }
                            rel == 0 -> {
                                stateTreeShapeV1(!seenAfter)
                                if (!seenInsideOrAfter) {
                                    insideStart = i
                                    seenInsideOrAfter = true
                                }
                                insideEnd = i + 1
                            }
                            else -> {
                                seenInsideOrAfter = true
                                seenAfter = true
                                stateTreeExpectedBeforeV1(m.expectedBefore is RuntimeStateTreeExpectedBeforeV1.Absent)
                                stateTreeShapeV1(m is RuntimeStateTreeMutationV1.Put)
                            }
                        }
                    }

                    // Group contiguous inside mutations by nibble at `split`.
                    val groups = ArrayList<ChildMutationGroup>()
                    var cursor = insideStart
                    while (cursor < insideEnd) {
                        val dir = sorted[cursor].key.nibbleAt(split)
                        var groupEnd = cursor + 1
                        while (groupEnd < insideEnd && sorted[groupEnd].key.nibbleAt(split) == dir) {
                            groupEnd++
                        }
                        groups.add(ChildMutationGroup(dir, cursor, groupEnd))
                        cursor = groupEnd
                    }

                    stateTreeShapeV1(stack.size <= RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES)
                    stack.add(
                        ApplyFrame(
                            branch = node,
                            branchRef = nodeRef,
                            parentDir = parentDir,
                            fromIndex = fromIndex,
                            insideStart = insideStart,
                            insideEnd = insideEnd,
                            toIndex = toIndex,
                            prefixConflictBefore = prefixConflictBefore,
                            groups = groups,
                            nextGroupIndex = 0,
                            nextSlots = node.copySlots(),
                            branchChanged = false,
                        ),
                    )
                    return EnterResult.Pushed
                }
            }
        }

        var finalRootRef: RuntimeStateTreeNodeRefV1? = null
        when (val start = enterNode(rootRef, null, -1, 0, sorted.size)) {
            is EnterResult.Immediate -> finalRootRef = start.ref
            EnterResult.Pushed -> {
                while (stack.isNotEmpty()) {
                    val top = stack[stack.lastIndex]
                    if (top.nextGroupIndex < top.groups.size) {
                        val group = top.groups[top.nextGroupIndex++]
                        val existingChild = top.nextSlots[group.dir]
                        if (existingChild == null) {
                            val newChild = buildFromAbsentPuts(group.start, group.end)
                            top.nextSlots[group.dir] = newChild
                            top.branchChanged = true
                        } else {
                            when (val res = enterNode(existingChild, top.branch, group.dir, group.start, group.end)) {
                                EnterResult.Pushed -> Unit
                                is EnterResult.Immediate -> {
                                    if (res.ref != existingChild) {
                                        top.nextSlots[group.dir] = res.ref
                                        top.branchChanged = true
                                    }
                                }
                            }
                        }
                    } else {
                        stack.removeAt(stack.lastIndex)
                        var activeCount = 0
                        var survivingRef: RuntimeStateTreeNodeRefV1? = null
                        for (nibble in 0 until 16) {
                            val slot = top.nextSlots[nibble]
                            if (slot != null) {
                                activeCount++
                                survivingRef = slot
                            }
                        }

                        val updatedCurrentRef: RuntimeStateTreeNodeRefV1? = when {
                            activeCount == 0 -> {
                                obsoleted.add(top.branchRef.digest)
                                null
                            }
                            activeCount == 1 -> {
                                obsoleted.add(top.branchRef.digest)
                                checkNotNull(survivingRef)
                            }
                            !top.branchChanged -> top.branchRef
                            else -> {
                                obsoleted.add(top.branchRef.digest)
                                stageBranch(top.branch.unsafePrefixBytes(), top.branch.splitNibble, top.nextSlots)
                            }
                        }

                        if (updatedCurrentRef != null) {
                            stateTreeShapeV1(!top.prefixConflictBefore)
                        }

                        val hasOutsideBefore = top.insideStart > top.fromIndex
                        val hasOutsideAfter = top.insideEnd < top.toIndex
                        val frameResultRef: RuntimeStateTreeNodeRefV1? =
                            if (!hasOutsideBefore && !hasOutsideAfter) {
                                updatedCurrentRef
                            } else {
                                val combined = ArrayList<BuildItem>(
                                    (top.insideStart - top.fromIndex) +
                                        (top.toIndex - top.insideEnd) +
                                        (if (updatedCurrentRef != null) 1 else 0),
                                )
                                for (i in top.fromIndex until top.insideStart) {
                                    val put = sorted[i] as RuntimeStateTreeMutationV1.Put
                                    combined.add(BuildItem.Leaf(put.key, put.unsafeValue()))
                                }
                                if (updatedCurrentRef != null) {
                                    combined.add(
                                        BuildItem.Subtree(
                                            prefixBytes = top.branch.unsafePrefixBytes(),
                                            prefixNibbles = top.branch.splitNibble,
                                            ref = updatedCurrentRef,
                                        ),
                                    )
                                }
                                for (i in top.insideEnd until top.toIndex) {
                                    val put = sorted[i] as RuntimeStateTreeMutationV1.Put
                                    combined.add(BuildItem.Leaf(put.key, put.unsafeValue()))
                                }
                                buildFromSortedItems(combined)
                            }

                        if (stack.isEmpty()) {
                            finalRootRef = frameResultRef
                        } else {
                            val parent = stack[stack.lastIndex]
                            if (parent.nextSlots[top.parentDir] != frameResultRef) {
                                parent.nextSlots[top.parentDir] = frameResultRef
                                parent.branchChanged = true
                            }
                        }
                    }
                }
            }
        }

        // Compute disjoint writes and deletes. Any digest present in both `obsoleted` and
        // `stagedWrites` was already authenticated when read from `store`, so skipping both
        // its write and delete avoids redundant SQLite I/O and guarantees no live node is deleted.
        val writes = ArrayList<RuntimeStateTreeEncodedNodeV1>(stagedWrites.size)
        for ((digest, encoded) in stagedWrites) {
            if (digest !in obsoleted) {
                writes.add(encoded)
            }
        }
        val deletes = ArrayList<PayloadDigest>(obsoleted.size)
        for (digest in obsoleted) {
            if (digest !in stagedWrites) {
                deletes.add(digest)
            }
        }

        val result = RuntimeStateTreeMutationResultV1(
            newRoot = RuntimeStateTreeRootV1.of(finalRootRef),
            nodesWritten = writes.size,
            nodesDeleted = deletes.size,
            nodesRead = nodesRead,
        )
        yield(MutationPlanStep.Ready(result, writes, deletes))
    }

    internal suspend fun persistMutations(
        selection: MutationPlanStep.Ready,
        store: RuntimeStateTreeNodeStoreV1,
        writeBatchSize: Int = RuntimeStateTreeProfileV1.DEFAULT_WRITE_BATCH_NODES,
    ): RuntimeStateTreeMutationResultV1 {
        stateTreeShapeV1(writeBatchSize in 1..RuntimeStateTreeProfileV1.MAX_MUTATION_BATCH)
        val writes = selection.writes
        val deletes = selection.deletes
        if (writes.size <= writeBatchSize && deletes.size <= writeBatchSize) {
            if (writes.isNotEmpty() || deletes.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                store.applyNodeBatch(writes, deletes)
                currentCoroutineContext().ensureActive()
            }
        } else {
            var writeOffset = 0
            while (writeOffset < writes.size) {
                val end = minOf(writeOffset + writeBatchSize, writes.size)
                currentCoroutineContext().ensureActive()
                store.applyNodeBatch(writes.subList(writeOffset, end), emptyList())
                currentCoroutineContext().ensureActive()
                writeOffset = end
            }
            var deleteOffset = 0
            while (deleteOffset < deletes.size) {
                val end = minOf(deleteOffset + writeBatchSize, deletes.size)
                currentCoroutineContext().ensureActive()
                store.applyNodeBatch(emptyList(), deletes.subList(deleteOffset, end))
                currentCoroutineContext().ensureActive()
                deleteOffset = end
            }
        }

        return selection.result
    }

    /**
     * Builds a canonical tree bottom-up from verified input [entries], writing nodes in bounded
     * batches via [store].
     *
     * Rejects duplicates, prefix-conflicting keys, capacity overflows, and (when
     * [requirePreSorted] is `true`) out-of-order inputs before issuing any store writes.
     */
    suspend fun build(
        entries: List<RuntimeStateTreeEntryV1>,
        store: RuntimeStateTreeNodeStoreV1,
        requirePreSorted: Boolean = false,
        maxEntries: Int = RuntimeStateTreeProfileV1.MAX_BUILD_ENTRIES,
        writeBatchSize: Int = RuntimeStateTreeProfileV1.DEFAULT_WRITE_BATCH_NODES,
    ): RuntimeStateTreeBuildResultV1 {
        stateTreeShapeV1(maxEntries >= 0 && writeBatchSize >= 1)
        stateTreeCapacityV1(
            maxEntries <= RuntimeStateTreeProfileV1.MAX_BUILD_ENTRIES &&
                entries.size <= maxEntries &&
                writeBatchSize <= RuntimeStateTreeProfileV1.MAX_MUTATION_BATCH,
        )
        if (entries.isEmpty()) {
            return RuntimeStateTreeBuildResultV1(
                root = RuntimeStateTreeRootV1.EMPTY,
                entryCount = 0,
                nodesWritten = 0,
                totalNodeBytes = 0L,
            )
        }

        val ordered: List<RuntimeStateTreeEntryV1> = if (requirePreSorted) {
            entries
        } else {
            entries.sortedBy { it.key }
        }

        for (index in 1 until ordered.size) {
            val prev = ordered[index - 1].key
            val curr = ordered[index].key
            stateTreeShapeV1(prev < curr && !prev.isPrefixOf(curr))
        }

        val items = ArrayList<BuildItem>(ordered.size)
        for (entry in ordered) {
            items.add(BuildItem.Leaf(entry.key, entry.unsafeValue()))
        }

        val pending = ArrayList<RuntimeStateTreeEncodedNodeV1>(minOf(writeBatchSize, 256))
        var nodesWritten = 0
        var totalNodeBytes = 0L

        suspend fun flushIfNeeded(force: Boolean) {
            if (pending.isEmpty()) return
            if (!force && pending.size < writeBatchSize) return
            currentCoroutineContext().ensureActive()
            store.applyNodeBatch(pending.toList(), emptyList())
            currentCoroutineContext().ensureActive()
            pending.clear()
        }

        suspend fun emitNode(encoded: RuntimeStateTreeEncodedNodeV1): RuntimeStateTreeNodeRefV1 {
            pending.add(encoded)
            nodesWritten++
            totalNodeBytes += encoded.byteLength.toLong()
            flushIfNeeded(force = false)
            return encoded.ref()
        }

        val rootRef = buildCanonicalItemsSuspend(
            items = items,
            emitLeaf = { key, value -> emitNode(RuntimeStateTreeCodecV1.encodeLeaf(key, value)) },
            emitBranch = { prefix, split, slots ->
                emitNode(RuntimeStateTreeCodecV1.encodeBranch(prefix, split, slots))
            },
        )
        flushIfNeeded(force = true)

        return RuntimeStateTreeBuildResultV1(
            root = RuntimeStateTreeRootV1.of(rootRef),
            entryCount = ordered.size,
            nodesWritten = nodesWritten,
            totalNodeBytes = totalNodeBytes,
        )
    }

    private suspend fun loadAndVerifyNode(
        store: RuntimeStateTreeNodeStoreV1,
        ref: RuntimeStateTreeNodeRefV1,
        parent: RuntimeStateTreeNodeV1.Branch?,
        direction: Int,
    ): RuntimeStateTreeNodeV1 {
        currentCoroutineContext().ensureActive()
        val raw = requireNodeBytes(store.readLocatedNode(ref, parent, direction))
        currentCoroutineContext().ensureActive()
        return verifyLoadedNode(ref, raw, parent, direction)
    }

    internal fun requireNodeBytes(raw: ByteArray?): ByteArray =
        raw ?: throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MISSING_NODE)

    private fun verifyLoadedNode(
        ref: RuntimeStateTreeNodeRefV1,
        raw: ByteArray,
        parent: RuntimeStateTreeNodeV1.Branch?,
        direction: Int,
        branchProofs: RuntimeStateTreeCodecV1.PointBranchProofs? = null,
    ): RuntimeStateTreeNodeV1 {
        val node = branchProofs?.decode(ref, raw) ?: RuntimeStateTreeCodecV1.decodeAndVerify(ref, raw)
        if (parent != null) {
            RuntimeStateTreeCodecV1.verifyChildRelationship(parent, direction, node)
        }
        return node
    }

    /**
     * Classifies [key] relative to a branch prefix of length [splitNibble]:
     * - `-1`: strictly before branch prefix (diverged before [splitNibble])
     * - `-2`: proper prefix of branch prefix (`key.nibbleLength <= splitNibble` and all nibbles match)
     * - `0`: inside branch (`key.nibbleLength > splitNibble` and first [splitNibble] nibbles match)
     * - `+1`: strictly after branch prefix (diverged before [splitNibble])
     */
    private fun classifyKeyAgainstBranch(
        key: RuntimeStateTreeKeyV1,
        branchPrefix: ByteArray,
        splitNibble: Int,
    ): Int {
        val keyBytes = key.unsafeBytes()
        val common = commonNibblePrefixBytes(keyBytes, key.nibbleLength, branchPrefix, splitNibble)
        if (common < splitNibble) {
            if (common == key.nibbleLength) {
                return -2
            }
            return if (nibbleOf(keyBytes, common) < nibbleOf(branchPrefix, common)) -1 else 1
        }
        return if (key.nibbleLength > splitNibble) 0 else -2
    }

    private fun compareBranchToBound(
        branch: RuntimeStateTreeNodeV1.Branch,
        boundBytes: ByteArray,
    ): PrefixBoundRelation {
        val branchPrefix = branch.unsafePrefixBytes()
        val branchLen = branch.splitNibble
        val boundLen = boundBytes.size * 2
        val common = commonNibblePrefixBytes(branchPrefix, branchLen, boundBytes, boundLen)
        val minLen = minOf(branchLen, boundLen)
        if (common < minLen) {
            return if (nibbleOf(branchPrefix, common) < nibbleOf(boundBytes, common)) {
                PrefixBoundRelation.ALL_LESS
            } else {
                PrefixBoundRelation.ALL_GREATER
            }
        }
        // Every leaf in this branch has nibbleLength > branchLen >= boundLen, so bound is a proper prefix.
        return if (boundLen <= branchLen) PrefixBoundRelation.ALL_GREATER else PrefixBoundRelation.OVERLAPS
    }

    private fun branchCanOverlapRange(
        branch: RuntimeStateTreeNodeV1.Branch,
        range: RuntimeStateTreeRangeV1,
    ): Boolean {
        when (val lower = range.lower) {
            RuntimeStateTreeBoundV1.Unbounded -> Unit
            is RuntimeStateTreeBoundV1.Inclusive ->
                if (compareBranchToBound(branch, lower.unsafeBytes()) == PrefixBoundRelation.ALL_LESS) return false
            is RuntimeStateTreeBoundV1.Exclusive ->
                if (compareBranchToBound(branch, lower.unsafeBytes()) == PrefixBoundRelation.ALL_LESS) return false
        }
        when (val upper = range.upper) {
            RuntimeStateTreeBoundV1.Unbounded -> Unit
            is RuntimeStateTreeBoundV1.Inclusive ->
                if (compareBranchToBound(branch, upper.unsafeBytes()) == PrefixBoundRelation.ALL_GREATER) return false
            is RuntimeStateTreeBoundV1.Exclusive ->
                if (compareBranchToBound(branch, upper.unsafeBytes()) == PrefixBoundRelation.ALL_GREATER) return false
        }
        return true
    }

    private fun compareChildSlotToBound(
        branch: RuntimeStateTreeNodeV1.Branch,
        dir: Int,
        boundBytes: ByteArray,
    ): PrefixBoundRelation {
        val branchPrefix = branch.unsafePrefixBytes()
        val branchLen = branch.splitNibble
        val boundLen = boundBytes.size * 2
        val common = commonNibblePrefixBytes(branchPrefix, branchLen, boundBytes, boundLen)
        val minLen = minOf(branchLen, boundLen)
        if (common < minLen) {
            return if (nibbleOf(branchPrefix, common) < nibbleOf(boundBytes, common)) {
                PrefixBoundRelation.ALL_LESS
            } else {
                PrefixBoundRelation.ALL_GREATER
            }
        }
        if (boundLen <= branchLen) {
            return PrefixBoundRelation.ALL_GREATER
        }
        // boundLen > branchLen, so nibble at branchLen exists in boundBytes.
        val boundDir = nibbleOf(boundBytes, branchLen)
        if (dir < boundDir) return PrefixBoundRelation.ALL_LESS
        if (dir > boundDir) return PrefixBoundRelation.ALL_GREATER
        // dir == boundDir: keys in child slot have nibbleLength >= branchLen + 1.
        return if (boundLen == branchLen + 1) {
            PrefixBoundRelation.ALL_GREATER_OR_EQUAL
        } else {
            PrefixBoundRelation.OVERLAPS
        }
    }

    private fun childSlotCanOverlapRange(
        branch: RuntimeStateTreeNodeV1.Branch,
        dir: Int,
        range: RuntimeStateTreeRangeV1,
    ): Boolean {
        when (val lower = range.lower) {
            RuntimeStateTreeBoundV1.Unbounded -> Unit
            is RuntimeStateTreeBoundV1.Inclusive ->
                if (compareChildSlotToBound(branch, dir, lower.unsafeBytes()) == PrefixBoundRelation.ALL_LESS) {
                    return false
                }
            is RuntimeStateTreeBoundV1.Exclusive ->
                if (compareChildSlotToBound(branch, dir, lower.unsafeBytes()) == PrefixBoundRelation.ALL_LESS) {
                    return false
                }
        }
        when (val upper = range.upper) {
            RuntimeStateTreeBoundV1.Unbounded -> Unit
            is RuntimeStateTreeBoundV1.Inclusive ->
                if (compareChildSlotToBound(branch, dir, upper.unsafeBytes()) == PrefixBoundRelation.ALL_GREATER) {
                    return false
                }
            is RuntimeStateTreeBoundV1.Exclusive -> {
                val rel = compareChildSlotToBound(branch, dir, upper.unsafeBytes())
                if (rel == PrefixBoundRelation.ALL_GREATER || rel == PrefixBoundRelation.ALL_GREATER_OR_EQUAL) {
                    return false
                }
            }
        }
        return true
    }

    private fun buildCanonicalItems(
        items: List<BuildItem>,
        emitLeaf: (RuntimeStateTreeKeyV1, ByteArray) -> RuntimeStateTreeNodeRefV1,
        emitBranch: (ByteArray, Int, Array<RuntimeStateTreeNodeRefV1?>) -> RuntimeStateTreeNodeRefV1,
    ): RuntimeStateTreeNodeRefV1 {
        stateTreeShapeV1(items.isNotEmpty())
        if (items.size == 1) {
            return when (val single = items[0]) {
                is BuildItem.Leaf -> emitLeaf(single.key, single.value)
                is BuildItem.Subtree -> single.ref
            }
        }

        val stack = ArrayList<BuildFrame>(32)
        stack.add(createBuildFrame(items, 0, items.size, parentDir = -1))
        var rootRef: RuntimeStateTreeNodeRefV1? = null

        while (stack.isNotEmpty()) {
            val top = stack[stack.lastIndex]
            if (top.nextGroupIndex < top.groups.size) {
                val group = top.groups[top.nextGroupIndex++]
                if (group.end - group.start == 1) {
                    val single = items[group.start]
                    top.slots[group.dir] = when (single) {
                        is BuildItem.Leaf -> emitLeaf(single.key, single.value)
                        is BuildItem.Subtree -> single.ref
                    }
                } else {
                    stateTreeShapeV1(stack.size <= RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES)
                    stack.add(createBuildFrame(items, group.start, group.end, parentDir = group.dir))
                }
            } else {
                stack.removeAt(stack.lastIndex)
                val ref = emitBranch(top.prefixBytes, top.splitNibble, top.slots)
                if (stack.isEmpty()) {
                    rootRef = ref
                } else {
                    stack[stack.lastIndex].slots[top.parentDir] = ref
                }
            }
        }
        return checkNotNull(rootRef)
    }

    private suspend fun buildCanonicalItemsSuspend(
        items: List<BuildItem>,
        emitLeaf: suspend (RuntimeStateTreeKeyV1, ByteArray) -> RuntimeStateTreeNodeRefV1,
        emitBranch: suspend (ByteArray, Int, Array<RuntimeStateTreeNodeRefV1?>) -> RuntimeStateTreeNodeRefV1,
    ): RuntimeStateTreeNodeRefV1 {
        stateTreeShapeV1(items.isNotEmpty())
        if (items.size == 1) {
            return when (val single = items[0]) {
                is BuildItem.Leaf -> emitLeaf(single.key, single.value)
                is BuildItem.Subtree -> single.ref
            }
        }

        val stack = ArrayList<BuildFrame>(32)
        stack.add(createBuildFrame(items, 0, items.size, parentDir = -1))
        var rootRef: RuntimeStateTreeNodeRefV1? = null

        while (stack.isNotEmpty()) {
            val top = stack[stack.lastIndex]
            if (top.nextGroupIndex < top.groups.size) {
                val group = top.groups[top.nextGroupIndex++]
                if (group.end - group.start == 1) {
                    val single = items[group.start]
                    top.slots[group.dir] = when (single) {
                        is BuildItem.Leaf -> emitLeaf(single.key, single.value)
                        is BuildItem.Subtree -> single.ref
                    }
                } else {
                    stateTreeShapeV1(stack.size <= RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES)
                    stack.add(createBuildFrame(items, group.start, group.end, parentDir = group.dir))
                }
            } else {
                stack.removeAt(stack.lastIndex)
                val ref = emitBranch(top.prefixBytes, top.splitNibble, top.slots)
                if (stack.isEmpty()) {
                    rootRef = ref
                } else {
                    stack[stack.lastIndex].slots[top.parentDir] = ref
                }
            }
        }
        return checkNotNull(rootRef)
    }

    private fun createBuildFrame(
        items: List<BuildItem>,
        from: Int,
        to: Int,
        parentDir: Int,
    ): BuildFrame {
        val first = items[from]
        val last = items[to - 1]
        val split = commonNibblePrefixBytes(first.bytes, first.nibbleLength, last.bytes, last.nibbleLength)
        stateTreeShapeV1(split < first.nibbleLength && split < last.nibbleLength)
        val prefixBytes = extractPrefixBytes(first.bytes, split)
        val groups = ArrayList<ChildMutationGroup>(16)
        var cursor = from
        while (cursor < to) {
            val dir = items[cursor].nibbleAt(split)
            var end = cursor + 1
            while (end < to && items[end].nibbleAt(split) == dir) {
                end++
            }
            groups.add(ChildMutationGroup(dir, cursor, end))
            cursor = end
        }
        stateTreeShapeV1(groups.size >= 2)
        return BuildFrame(
            parentDir = parentDir,
            splitNibble = split,
            prefixBytes = prefixBytes,
            groups = groups,
            nextGroupIndex = 0,
            slots = arrayOfNulls(16),
        )
    }

    private sealed interface BuildItem {
        val bytes: ByteArray
        val nibbleLength: Int

        fun nibbleAt(index: Int): Int {
            stateTreeShapeV1(index in 0 until nibbleLength)
            return nibbleOf(bytes, index)
        }

        class Leaf(val key: RuntimeStateTreeKeyV1, val value: ByteArray) : BuildItem {
            override val bytes: ByteArray get() = key.unsafeBytes()
            override val nibbleLength: Int get() = key.nibbleLength
        }

        class Subtree(
            val prefixBytes: ByteArray,
            val prefixNibbles: Int,
            val ref: RuntimeStateTreeNodeRefV1,
        ) : BuildItem {
            override val bytes: ByteArray get() = prefixBytes
            override val nibbleLength: Int get() = prefixNibbles
        }
    }

    private class ChildMutationGroup(
        val dir: Int,
        val start: Int,
        val end: Int,
    )

    private class BuildFrame(
        val parentDir: Int,
        val splitNibble: Int,
        val prefixBytes: ByteArray,
        val groups: List<ChildMutationGroup>,
        var nextGroupIndex: Int,
        val slots: Array<RuntimeStateTreeNodeRefV1?>,
    )

    private class ScanFrame(
        val branch: RuntimeStateTreeNodeV1.Branch,
        var nextNibble: Int,
    )

    private class ApplyFrame(
        val branch: RuntimeStateTreeNodeV1.Branch,
        val branchRef: RuntimeStateTreeNodeRefV1,
        val parentDir: Int,
        val fromIndex: Int,
        val insideStart: Int,
        val insideEnd: Int,
        val toIndex: Int,
        val prefixConflictBefore: Boolean,
        val groups: List<ChildMutationGroup>,
        var nextGroupIndex: Int,
        val nextSlots: Array<RuntimeStateTreeNodeRefV1?>,
        var branchChanged: Boolean,
    )

    private sealed interface EnterResult {
        data object Pushed : EnterResult
        class Immediate(val ref: RuntimeStateTreeNodeRefV1?) : EnterResult
    }
}
