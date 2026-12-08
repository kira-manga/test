package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256

/**
 * Immutable digest + byte-length commitment to one persisted tree node.
 *
 * No physical block ID, SQLite rowid, or mutable pointer is ever encoded into a node.
 * Both [digest] and [byteLength] are verified against raw bytes before decoding.
 */
internal data class RuntimeStateTreeNodeRefV1(
    val digest: PayloadDigest,
    val byteLength: Int,
) {
    init {
        stateTreeShapeV1(byteLength in 1..RuntimeStateTreeProfileV1.MAX_NODE_BYTES)
        stateTreeShapeV1(digest != RuntimeStateTreeCodecV1.EMPTY_ROOT_DIGEST)
    }
}

/**
 * Canonical authenticated root commitment for [RuntimeStateTreeV1].
 *
 * - Empty tree: [isEmpty] is `true`, [byteLength] is `0`, and [digest] equals
 *   [RuntimeStateTreeCodecV1.EMPTY_ROOT_DIGEST].
 * - Non-empty tree: [isEmpty] is `false`, [byteLength] is `1..MAX_NODE_BYTES`,
 *   and [digest] is the SHA-256 of the canonical root node bytes.
 */
internal data class RuntimeStateTreeRootV1(
    val digest: PayloadDigest,
    val byteLength: Int,
) {
    init {
        if (byteLength == 0) {
            stateTreeShapeV1(digest == RuntimeStateTreeCodecV1.EMPTY_ROOT_DIGEST)
        } else {
            stateTreeShapeV1(byteLength in 1..RuntimeStateTreeProfileV1.MAX_NODE_BYTES)
            stateTreeShapeV1(digest != RuntimeStateTreeCodecV1.EMPTY_ROOT_DIGEST)
        }
    }

    val isEmpty: Boolean get() = byteLength == 0

    internal fun nodeRefOrNull(): RuntimeStateTreeNodeRefV1? =
        if (isEmpty) null else RuntimeStateTreeNodeRefV1(digest, byteLength)

    companion object {
        val EMPTY: RuntimeStateTreeRootV1 =
            RuntimeStateTreeRootV1(RuntimeStateTreeCodecV1.EMPTY_ROOT_DIGEST, 0)

        fun of(ref: RuntimeStateTreeNodeRefV1?): RuntimeStateTreeRootV1 =
            if (ref == null) EMPTY else RuntimeStateTreeRootV1(ref.digest, ref.byteLength)
    }
}

/**
 * One canonical encoded node ready to persist in [RuntimeStateTreeNodeStoreV1].
 */
internal class RuntimeStateTreeEncodedNodeV1 private constructor(
    val digest: PayloadDigest,
    private val encoded: ByteArray,
) {
    val byteLength: Int get() = encoded.size

    fun copyBytes(): ByteArray = encoded.copyOf()

    fun ref(): RuntimeStateTreeNodeRefV1 = RuntimeStateTreeNodeRefV1(digest, encoded.size)

    override fun equals(other: Any?): Boolean =
        other is RuntimeStateTreeEncodedNodeV1 && digest == other.digest && encoded.contentEquals(other.encoded)

    override fun hashCode(): Int = 31 * digest.hashCode() + encoded.contentHashCode()

    override fun toString(): String =
        "RuntimeStateTreeEncodedNodeV1(digest=${digest.value}, bytes=${encoded.size})"

    companion object {
        internal fun adoptVerified(digest: PayloadDigest, ownedBytes: ByteArray): RuntimeStateTreeEncodedNodeV1 {
            stateTreeShapeV1(ownedBytes.size in 1..RuntimeStateTreeProfileV1.MAX_NODE_BYTES)
            stateTreeShapeV1(digest != RuntimeStateTreeCodecV1.EMPTY_ROOT_DIGEST)
            return RuntimeStateTreeEncodedNodeV1(digest, ownedBytes)
        }
    }
}

/**
 * Logical content-only nodes of the compressed Radix-16 (nibble) Patricia Merkle trie.
 *
 * Canonicality invariants:
 * - Every [Leaf] commits to its complete key (`1..MAX_KEY_BYTES`) and value (`0..MAX_VALUE_BYTES`).
 * - Every [Branch] commits to its exact shared nibble prefix `0 until splitNibble`
 *   (with any trailing unused low nibble forced to `0`) and `2..16` child [RuntimeStateTreeNodeRefV1]s
 *   in strictly ascending nibble order (`0..15`).
 * - Because every live node commits to its full path from nibble `0`, no two distinct live
 *   positions in the same tree snapshot can ever share a digest.
 */
internal sealed interface RuntimeStateTreeNodeV1 {
    class Leaf internal constructor(
        val key: RuntimeStateTreeKeyV1,
        private val rawValue: ByteArray,
    ) : RuntimeStateTreeNodeV1 {
        init {
            stateTreeCapacityV1(rawValue.size <= RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
        }

        val valueSize: Int get() = rawValue.size
        fun copyValue(): ByteArray = rawValue.copyOf()
        internal fun unsafeValue(): ByteArray = rawValue
    }

    class Branch internal constructor(
        private val rawPrefix: ByteArray,
        val splitNibble: Int,
        val childMask: Int,
        private val slots: Array<RuntimeStateTreeNodeRefV1?>,
    ) : RuntimeStateTreeNodeV1 {
        init {
            stateTreeShapeV1(splitNibble in 0 until RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES)
            val expectedPrefixBytes = (splitNibble + 1) ushr 1
            stateTreeShapeV1(rawPrefix.size == expectedPrefixBytes)
            if ((splitNibble and 1) != 0) {
                stateTreeShapeV1((rawPrefix[rawPrefix.lastIndex].toInt() and 0x0F) == 0)
            }
            stateTreeShapeV1((childMask and 0xFFFF.inv()) == 0)
            stateTreeShapeV1(childMask.countOneBits() >= 2)
            stateTreeShapeV1(slots.size == 16)
            for (nibble in 0 until 16) {
                val expectedPresent = (childMask and (1 shl nibble)) != 0
                stateTreeShapeV1((slots[nibble] != null) == expectedPresent)
            }
        }

        val childCount: Int get() = childMask.countOneBits()

        fun copyPrefixBytes(): ByteArray = rawPrefix.copyOf()
        internal fun unsafePrefixBytes(): ByteArray = rawPrefix

        fun nibbleAt(index: Int): Int {
            stateTreeShapeV1(index in 0 until splitNibble)
            return nibbleOf(rawPrefix, index)
        }

        fun childAt(nibble: Int): RuntimeStateTreeNodeRefV1? {
            stateTreeShapeV1(nibble in 0 until 16)
            return slots[nibble]
        }

        internal fun copySlots(): Array<RuntimeStateTreeNodeRefV1?> = slots.copyOf()
    }
}

/**
 * Small suspend data port supplying content-addressed tree nodes over the caller's active
 * SQLite transaction.
 *
 * Suggested SQLite table & transactional lifetime:
 * - Table shape: one auxiliary non-application table (`table.application = false`, no history
 *   capture triggers) with `digest TEXT NOT NULL PRIMARY KEY` (64 canonical lowercase hex chars)
 *   and `bytes BLOB NOT NULL` bounded by [RuntimeStateTreeProfileV1.MAX_NODE_BYTES] (64 KiB).
 * - Transactional writes & reclamation: [RuntimeStateTreeV1.applyMutations] validates all
 *   expected-before proofs against `expectedRoot` before invoking [applyNodeBatch]. It stages
 *   disjoint `writes` and `deletes` (obsoleted node digests along modified/collapsed paths).
 *   Because every node commits to its full nibble prefix from index `0`, no other live position
 *   in the same tree snapshot can reference an obsoleted digest, so deleting `deletes` in the
 *   same SQLite write transaction eliminates storage amplification across repeated updates
 *   while SQLite WAL/rollback snapshot isolation protects concurrent older readers and rolls
 *   back both `writes` and `deletes` atomically on transaction abort or crash.
 * - Bulk builds: [RuntimeStateTreeV1.build] writes canonical nodes via [applyNodeBatch] with
 *   empty `deletes`; when replacing an existing table, the caller clears the table inside the
 *   same SQLite transaction before calling `build`.
 * - Security boundary: this port is untrusted storage, never an admission authority. Every byte
 *   array returned by [readNode] is length-checked and SHA-256 verified against the authenticated
 *   root/parent commitment before decoding.
 */
internal interface RuntimeStateTreeNodeStoreV1 {
    /** Return persisted bytes for [digest], or `null` if absent. */
    suspend fun readNode(digest: PayloadDigest): ByteArray?

    /** Addresses are available only after the parent node is authenticated. */
    suspend fun readLocatedNode(
        ref: RuntimeStateTreeNodeRefV1,
        parent: RuntimeStateTreeNodeV1.Branch?,
        direction: Int,
    ): ByteArray? = readNode(ref.digest)

    /** Insert or replace one canonical encoded node (`bytes.size <= MAX_NODE_BYTES`). */
    suspend fun putNode(digest: PayloadDigest, bytes: ByteArray)

    /** Remove one obsoleted node digest (no-op if already absent). */
    suspend fun removeNode(digest: PayloadDigest)

    /**
     * Apply a disjoint batch of node writes and obsolete-node deletes in the caller's active
     * transaction. Implementations may override with SQLite batched statements.
     */
    suspend fun applyNodeBatch(
        writes: List<RuntimeStateTreeEncodedNodeV1>,
        deletes: List<PayloadDigest>,
    ) {
        for (node in writes) {
            putNode(node.digest, node.copyBytes())
        }
        for (digest in deletes) {
            removeNode(digest)
        }
    }
}

/**
 * Domain-separated canonical binary codec and structural verifier for [RuntimeStateTreeNodeV1].
 *
 * No receipt-scratch framing, physical block ID, or mutable unverified child field is encoded.
 */
internal object RuntimeStateTreeCodecV1 {
    private const val EMPTY_ROOT_DOMAIN = "ukkera.runtime-state-tree/empty-root/v1"
    private const val LEAF_DOMAIN = "ukkera.runtime-state-tree/leaf/v1"
    private const val BRANCH_DOMAIN = "ukkera.runtime-state-tree/branch/v1"

    val EMPTY_ROOT_DIGEST: PayloadDigest = sha256(EMPTY_ROOT_DOMAIN.encodeToByteArray())

    fun encodeLeaf(key: RuntimeStateTreeKeyV1, value: ByteArray): RuntimeStateTreeEncodedNodeV1 {
        stateTreeCapacityV1(value.size <= RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
        val out = StateTreeBinaryWriter(RuntimeStateTreeProfileV1.MAX_NODE_BYTES)
        return try {
            out.text(LEAF_DOMAIN, 64)
            out.int(RuntimeStateTreeProfileV1.FORMAT)
            out.bytes(key.unsafeBytes(), RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
            out.bytes(value, RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
            val bytes = out.finish()
            val digest = sha256(bytes)
            RuntimeStateTreeEncodedNodeV1.adoptVerified(digest, bytes)
        } finally {
            out.clear()
        }
    }

    fun encodeBranch(
        prefixBytes: ByteArray,
        splitNibble: Int,
        slots: Array<RuntimeStateTreeNodeRefV1?>,
    ): RuntimeStateTreeEncodedNodeV1 {
        stateTreeShapeV1(splitNibble in 0 until RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES)
        stateTreeShapeV1(prefixBytes.size == (splitNibble + 1) ushr 1)
        if ((splitNibble and 1) != 0) {
            stateTreeShapeV1((prefixBytes[prefixBytes.lastIndex].toInt() and 0x0F) == 0)
        }
        stateTreeShapeV1(slots.size == 16)
        var mask = 0
        for (nibble in 0 until 16) {
            if (slots[nibble] != null) mask = mask or (1 shl nibble)
        }
        stateTreeShapeV1(mask.countOneBits() >= 2)
        val out = StateTreeBinaryWriter(RuntimeStateTreeProfileV1.MAX_NODE_BYTES)
        return try {
            out.text(BRANCH_DOMAIN, 64)
            out.int(RuntimeStateTreeProfileV1.FORMAT)
            out.int(splitNibble)
            out.bytes(prefixBytes, RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
            out.int(mask)
            for (nibble in 0 until 16) {
                val child = slots[nibble] ?: continue
                out.digest(child.digest)
                out.int(child.byteLength)
            }
            val bytes = out.finish()
            val digest = sha256(bytes)
            RuntimeStateTreeEncodedNodeV1.adoptVerified(digest, bytes)
        } finally {
            out.clear()
        }
    }

    /**
     * Verifies exact byte length and SHA-256 digest BEFORE decoding, then checks canonical
     * node invariants. Missing bytes must be rejected by the caller before invoking this.
     */
    fun decodeAndVerify(
        expected: RuntimeStateTreeNodeRefV1,
        rawBytes: ByteArray,
    ): RuntimeStateTreeNodeV1 = decodeAndVerify(expected, rawBytes, null)

    private fun decodeAndVerify(
        expected: RuntimeStateTreeNodeRefV1,
        rawBytes: ByteArray,
        retainBranch: ((RuntimeStateTreeNodeV1.Branch, ByteArray) -> Unit)?,
    ): RuntimeStateTreeNodeV1 {
        stateTreeCorruptV1(rawBytes.size == expected.byteLength)
        val input = StateTreeBinaryReader(rawBytes, RuntimeStateTreeProfileV1.MAX_NODE_BYTES)
        return decodeCanonical(input, expected.digest, retainBranch)
    }

    /** Reuses verified decoding only after the current point read supplies identical bytes.
     * The frame owns the stored encodings, and every traversal checks parent relationships. */
    internal class PointBranchProofs {
        private data class VerifiedBranch(val raw: ByteArray, val node: RuntimeStateTreeNodeV1.Branch)

        private val verified = LinkedHashMap<RuntimeStateTreeNodeRefV1, VerifiedBranch>()

        internal fun decode(expected: RuntimeStateTreeNodeRefV1, raw: ByteArray): RuntimeStateTreeNodeV1 {
            val prior = verified[expected]
            if (prior != null) {
                stateTreeCorruptV1(raw.contentEquals(prior.raw))
                verified.remove(expected)
                verified[expected] = prior
                return prior.node
            }
            if (raw.size > MAX_CACHED_BRANCH_BYTES) return decodeAndVerify(expected, raw)
            return decodeAndVerify(expected, raw) { node, authenticatedBytes ->
                if (verified.size == MAX_CACHED_BRANCHES) {
                    val oldest = verified.keys.first()
                    verified.remove(oldest)?.raw?.fill(0)
                }
                verified[expected] = VerifiedBranch(authenticatedBytes, node)
            }
        }

        internal fun clear() {
            verified.values.forEach { it.raw.fill(0) }
            verified.clear()
        }

        private companion object {
            const val MAX_CACHED_BRANCHES = 512
            const val MAX_CACHED_BRANCH_BYTES = 2_048
        }
    }

    /**
     * Enforces child-to-parent structural invariants:
     * - strictly monotonic split nibble (`child.splitNibble > parent.splitNibble`),
     * - leaf length strictly greater than `parent.splitNibble` (prefix-free key discipline),
     * - exact shared prefix continuity on `0 until parent.splitNibble`,
     * - exact child direction match at `parent.splitNibble == direction`.
     */
    fun verifyChildRelationship(
        parent: RuntimeStateTreeNodeV1.Branch,
        direction: Int,
        child: RuntimeStateTreeNodeV1,
    ) {
        stateTreeShapeV1(direction in 0 until 16)
        stateTreeShapeV1(parent.childAt(direction) != null)
        val parentSplit = parent.splitNibble
        val parentPrefix = parent.unsafePrefixBytes()
        when (child) {
            is RuntimeStateTreeNodeV1.Branch -> {
                stateTreeShapeV1(child.splitNibble > parentSplit)
                val childPrefix = child.unsafePrefixBytes()
                stateTreeShapeV1(
                    commonNibblePrefixBytes(parentPrefix, parentSplit, childPrefix, child.splitNibble) == parentSplit,
                )
                stateTreeShapeV1(nibbleOf(childPrefix, parentSplit) == direction)
            }
            is RuntimeStateTreeNodeV1.Leaf -> {
                val key = child.key
                stateTreeShapeV1(key.nibbleLength > parentSplit)
                stateTreeShapeV1(
                    commonNibblePrefixBytes(parentPrefix, parentSplit, key.unsafeBytes(), key.nibbleLength) == parentSplit,
                )
                stateTreeShapeV1(key.nibbleAt(parentSplit) == direction)
            }
        }
    }

    private fun decodeCanonical(
        input: StateTreeBinaryReader,
        expectedDigest: PayloadDigest,
        retainBranch: ((RuntimeStateTreeNodeV1.Branch, ByteArray) -> Unit)?,
    ): RuntimeStateTreeNodeV1 {
        return try {
            input.requireDigest(expectedDigest)
            val domain = input.text(64)
            stateTreeShapeV1(input.int() == RuntimeStateTreeProfileV1.FORMAT)
            val node = when (domain) {
                LEAF_DOMAIN -> {
                    val keyBytes = input.bytes(RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
                    val valueBytes = try {
                        input.bytes(RuntimeStateTreeProfileV1.MAX_VALUE_BYTES)
                    } catch (failure: Throwable) {
                        keyBytes.fill(0)
                        throw failure
                    }
                    try {
                        val key = RuntimeStateTreeKeyV1.adoptVerified(keyBytes)
                        RuntimeStateTreeNodeV1.Leaf(key, valueBytes)
                    } catch (failure: Throwable) {
                        keyBytes.fill(0)
                        valueBytes.fill(0)
                        throw failure
                    }
                }
                BRANCH_DOMAIN -> {
                    val splitNibble = input.int()
                    stateTreeShapeV1(splitNibble in 0 until RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES)
                    val prefixBytes = input.bytes(RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
                    try {
                        val mask = input.int()
                        stateTreeShapeV1((mask and 0xFFFF.inv()) == 0)
                        stateTreeShapeV1(mask.countOneBits() >= 2)
                        val slots = arrayOfNulls<RuntimeStateTreeNodeRefV1>(16)
                        for (nibble in 0 until 16) {
                            if ((mask and (1 shl nibble)) != 0) {
                                val childDigest = input.digest()
                                val childBytes = input.int()
                                slots[nibble] = RuntimeStateTreeNodeRefV1(childDigest, childBytes)
                            }
                        }
                        RuntimeStateTreeNodeV1.Branch(prefixBytes, splitNibble, mask, slots)
                    } catch (failure: Throwable) {
                        prefixBytes.fill(0)
                        throw failure
                    }
                }
                else -> throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
            }
            input.end()
            if (node is RuntimeStateTreeNodeV1.Branch && retainBranch != null) {
                retainBranch(node, input.copyEncoding())
            }
            node
        } finally {
            input.clear()
        }
    }
}

private class StateTreeBinaryWriter(private val maximum: Int) {
    init {
        stateTreeShapeV1(maximum > 0)
        stateTreeCapacityV1(maximum <= RuntimeStateTreeProfileV1.MAX_NODE_BYTES)
    }

    private var buffer = ByteArray(minOf(maximum, 256))
    private var size = 0

    private fun reserve(count: Int) {
        stateTreeShapeV1(count >= 0)
        stateTreeCapacityV1(count <= maximum - size)
        val needed = size + count
        if (needed > buffer.size) {
            val old = buffer
            val grown = maxOf(needed, minOf(maximum, old.size * 2))
            buffer = old.copyOf(grown)
            old.fill(0)
        }
    }

    fun int(value: Int) {
        reserve(4)
        for (shift in 24 downTo 0 step 8) {
            buffer[size++] = (value ushr shift).toByte()
        }
    }

    fun bytes(value: ByteArray, limit: Int) {
        stateTreeShapeV1(limit >= 0)
        stateTreeCapacityV1(value.size <= limit && value.size <= maximum - size - 4)
        int(value.size)
        reserve(value.size)
        value.copyInto(buffer, size)
        size += value.size
    }

    fun text(value: String, limit: Int) {
        stateTreeShapeV1(limit >= 0 && '\u0000' !in value)
        stateTreeCapacityV1(value.length <= limit)
        val encoded = try {
            value.encodeToByteArray(throwOnInvalidSequence = true)
        } catch (_: Exception) {
            throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
        }
        try {
            bytes(encoded, limit)
        } finally {
            encoded.fill(0)
        }
    }

    fun digest(value: PayloadDigest) {
        reserve(32)
        val hex = value.value
        for (index in 0 until 32) {
            val hi = hex[index * 2].digitToInt(16)
            val lo = hex[index * 2 + 1].digitToInt(16)
            buffer[size++] = ((hi shl 4) or lo).toByte()
        }
    }

    fun finish(): ByteArray = buffer.copyOf(size).also { clear() }

    fun clear() {
        buffer.fill(0)
        size = 0
    }
}

private class StateTreeBinaryReader(input: ByteArray, maximum: Int) {
    init {
        stateTreeShapeV1(maximum >= 0)
        stateTreeCapacityV1(input.size <= maximum && maximum <= RuntimeStateTreeProfileV1.MAX_NODE_BYTES)
    }

    private val buffer = input.copyOf()
    private var at = 0

    // Authenticate the same private snapshot that the decoder consumes.
    fun requireDigest(expected: PayloadDigest) {
        stateTreeCorruptV1(sha256(buffer) == expected)
    }

    private fun need(count: Int) {
        stateTreeShapeV1(count >= 0 && count <= buffer.size - at)
    }

    fun byte(): Int {
        need(1)
        return buffer[at++].toInt() and 0xFF
    }

    fun int(): Int {
        need(4)
        var value = 0
        repeat(4) { value = (value shl 8) or byte() }
        return value
    }

    fun bytes(limit: Int): ByteArray {
        stateTreeShapeV1(limit >= 0)
        val count = int()
        stateTreeShapeV1(count >= 0)
        stateTreeCapacityV1(count <= limit)
        need(count)
        return buffer.copyOfRange(at, at + count).also { at += count }
    }

    fun text(limit: Int): String {
        val raw = bytes(limit)
        return try {
            val decoded = try {
                raw.decodeToString(throwOnInvalidSequence = true)
            } catch (_: Exception) {
                throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
            }
            stateTreeShapeV1('\u0000' !in decoded)
            decoded
        } finally {
            raw.fill(0)
        }
    }

    fun digest(): PayloadDigest {
        need(32)
        val hex = buildString(64) {
            repeat(32) {
                val value = byte()
                append("0123456789abcdef"[value ushr 4])
                append("0123456789abcdef"[value and 0x0F])
            }
        }
        return PayloadDigest(hex)
    }

    fun end() {
        stateTreeShapeV1(at == buffer.size)
    }

    fun copyEncoding(): ByteArray = buffer.copyOf()

    fun clear() {
        buffer.fill(0)
        at = buffer.size
    }
}
