package com.ukkera.pos.security

/**
 * Fixed rejection categories of [StateTreePointProofV1]. A rejection is never authenticated
 * absence: missing, extra, corrupt or non-canonical nodes all fail closed.
 */
public enum class StateTreePointProofFailureV1 { MALFORMED, CAPACITY, MISSING_NODE, EXTRA_NODE, CORRUPT_NODE }

/** Never carries keys, values, digests or node bytes in its message. */
public class StateTreePointProofRejectedV1 internal constructor(
    public val failure: StateTreePointProofFailureV1,
) : IllegalArgumentException("state-tree.point-proof.v1.${failure.name.lowercase()}")

/** Result of one verified point read at an exact authenticated root. */
public sealed interface StateTreePointProofResultV1 {
    /** The key is authenticated absent at the verified root. */
    public data object Absent : StateTreePointProofResultV1

    /** The key is authenticated present at the verified root with exactly this value. */
    public class Present internal constructor(private val raw: ByteArray) : StateTreePointProofResultV1 {
        public val valueSize: Int get() = raw.size
        public fun copyValue(): ByteArray = raw.copyOf()
        public fun valueEquals(expected: ByteArray): Boolean = raw.contentEquals(expected)
        override fun toString(): String = "StateTreePointProofResultV1.Present(bytes=${raw.size})"
    }
}

/**
 * Storage-free verifier for one point read in the runtime state tree, node format v1
 * (`ukkera.runtime-state-tree/{leaf,branch}/v1`, compressed radix-16 Patricia Merkle trie).
 *
 * This is the authority-side mirror of the database reader's point descent. It exists so a
 * native custody owner can authenticate an exact leaf (or its absence) against a root that the
 * owner itself pinned, without trusting SQLite, the core writer or any node store.
 *
 * The proof is the exact ordered list of canonical node encodings visited from the root to the
 * terminal node of the key's descent. Every node is length- and SHA-256-checked against its
 * parent's commitment before decoding, and every child must be canonically positioned under its
 * parent. The proof must end exactly at the terminal node: a missing node is
 * [StateTreePointProofFailureV1.MISSING_NODE] and any trailing node is
 * [StateTreePointProofFailureV1.EXTRA_NODE]; neither ever reads as absence.
 */
public object StateTreePointProofV1 {
    public const val FORMAT: Int = 1
    public const val MAX_KEY_BYTES: Int = 1_024
    public const val MAX_NODE_BYTES: Int = 65_536
    public const val MAX_VALUE_BYTES: Int = 61_440
    private const val MAX_KEY_NIBBLES: Int = MAX_KEY_BYTES * 2
    /** A canonical descent visits at most one branch per key nibble plus the terminal node. */
    public const val MAX_PROOF_NODES: Int = MAX_KEY_NIBBLES + 1

    private const val EMPTY_ROOT_DOMAIN = "ukkera.runtime-state-tree/empty-root/v1"
    private const val LEAF_DOMAIN = "ukkera.runtime-state-tree/leaf/v1"
    private const val BRANCH_DOMAIN = "ukkera.runtime-state-tree/branch/v1"

    public val EMPTY_ROOT_DIGEST: PayloadDigest = sha256(EMPTY_ROOT_DOMAIN.encodeToByteArray())

    /**
     * Verifies [path] for [key] against the root commitment ([rootDigest], [rootByteLength]).
     * An empty tree is `rootByteLength == 0` with [EMPTY_ROOT_DIGEST] and an empty [path].
     */
    public fun verify(
        rootDigest: PayloadDigest,
        rootByteLength: Int,
        key: ByteArray,
        path: List<ByteArray>,
    ): StateTreePointProofResultV1 {
        capacity(path.size <= MAX_PROOF_NODES)
        var consumed = 0
        val result = select(rootDigest, rootByteLength, key) { expected, _, _ ->
            missing(consumed < path.size)
            decodeAndVerify(expected, path[consumed++])
        }
        extra(consumed == path.size)
        return result
    }

    /** Selects the same canonical point using a bounded, read-only native node port. */
    public fun read(
        rootDigest: PayloadDigest,
        rootByteLength: Int,
        key: ByteArray,
        load: (PayloadDigest, Int) -> ByteArray?,
    ): StateTreePointProofResultV1 = select(rootDigest, rootByteLength, key) { expected, _, _ ->
        val raw = load(expected.digest, expected.byteLength)
        missing(raw != null)
        checkNotNull(raw)
        try { decodeAndVerify(expected, raw) } finally { raw.fill(0) }
    }

    /** Native SQLite supplies bytes by the incoming edge of the verified parent. */
    public fun readLocated(
        rootDigest: PayloadDigest,
        rootByteLength: Int,
        key: ByteArray,
        load: (PayloadDigest, Int, ByteArray) -> ByteArray?,
    ): StateTreePointProofResultV1 = select(rootDigest, rootByteLength, key) { expected, parent, direction ->
        val location = if (parent == null) StateTreeNodeLocationV1.root()
            else StateTreeNodeLocationV1.child(parent.prefix, parent.splitNibble, direction)
        val raw = load(expected.digest, expected.byteLength, location)
        missing(raw != null)
        checkNotNull(raw)
        try { decodeAndVerify(expected, raw) } finally { raw.fill(0) }
    }

    private inline fun select(
        rootDigest: PayloadDigest,
        rootByteLength: Int,
        key: ByteArray,
        load: (NodeRef, Branch?, Int) -> Node,
    ): StateTreePointProofResultV1 {
        shape(key.isNotEmpty())
        capacity(key.size <= MAX_KEY_BYTES)
        if (rootByteLength == 0) {
            shape(rootDigest == EMPTY_ROOT_DIGEST)
            return StateTreePointProofResultV1.Absent
        }
        shape(rootByteLength in 1..MAX_NODE_BYTES && rootDigest != EMPTY_ROOT_DIGEST)
        val keyNibbles = key.size * 2
        var expected = NodeRef(rootDigest, rootByteLength)
        var parent: Branch? = null
        var direction = -1
        var visited = 0
        while (true) {
            capacity(++visited <= MAX_PROOF_NODES)
            val node = load(expected, parent, direction)
            if (parent != null) verifyChildRelationship(parent, direction, node)
            when (node) {
                is Leaf -> {
                    return if (node.key.contentEquals(key)) {
                        StateTreePointProofResultV1.Present(node.value)
                    } else {
                        node.value.fill(0)
                        StateTreePointProofResultV1.Absent
                    }
                }
                is Branch -> {
                    if (keyNibbles <= node.splitNibble ||
                        commonNibblePrefix(node.prefix, node.splitNibble, key, keyNibbles) < node.splitNibble
                    ) return StateTreePointProofResultV1.Absent
                    direction = nibbleOf(key, node.splitNibble)
                    expected = node.slots[direction] ?: return StateTreePointProofResultV1.Absent
                    parent = node
                }
            }
        }
    }

    private class NodeRef(val digest: PayloadDigest, val byteLength: Int) {
        init {
            shape(byteLength in 1..MAX_NODE_BYTES)
            shape(digest != EMPTY_ROOT_DIGEST)
        }
    }

    private sealed interface Node

    private class Leaf(val key: ByteArray, val value: ByteArray) : Node

    private class Branch(val prefix: ByteArray, val splitNibble: Int, val slots: Array<NodeRef?>) : Node

    private fun decodeAndVerify(expected: NodeRef, raw: ByteArray): Node {
        corrupt(raw.size == expected.byteLength)
        val owned = raw.copyOf()
        try {
            corrupt(sha256(owned) == expected.digest)
            return decodeCanonical(owned)
        } finally {
            owned.fill(0)
        }
    }

    private fun decodeCanonical(bytes: ByteArray): Node {
        val input = Reader(bytes)
        val domain = input.text(64)
        shape(input.int() == FORMAT)
        val node: Node = when (domain) {
            LEAF_DOMAIN -> {
                val key = input.bytes(MAX_KEY_BYTES)
                shape(key.isNotEmpty())
                Leaf(key, input.bytes(MAX_VALUE_BYTES))
            }
            BRANCH_DOMAIN -> {
                val splitNibble = input.int()
                shape(splitNibble in 0 until MAX_KEY_NIBBLES)
                val prefix = input.bytes(MAX_KEY_BYTES)
                shape(prefix.size == (splitNibble + 1) ushr 1)
                if ((splitNibble and 1) != 0) shape((prefix[prefix.lastIndex].toInt() and 0x0F) == 0)
                val mask = input.int()
                shape((mask and 0xFFFF.inv()) == 0)
                shape(mask.countOneBits() >= 2)
                val slots = arrayOfNulls<NodeRef>(16)
                for (nibble in 0 until 16) {
                    if ((mask and (1 shl nibble)) != 0) slots[nibble] = NodeRef(input.digest(), input.int())
                }
                Branch(prefix, splitNibble, slots)
            }
            else -> throw StateTreePointProofRejectedV1(StateTreePointProofFailureV1.MALFORMED)
        }
        input.end()
        return node
    }

    private fun verifyChildRelationship(parent: Branch, direction: Int, child: Node) {
        shape(direction in 0 until 16 && parent.slots[direction] != null)
        val split = parent.splitNibble
        when (child) {
            is Branch -> {
                shape(child.splitNibble > split)
                shape(commonNibblePrefix(parent.prefix, split, child.prefix, child.splitNibble) == split)
                shape(nibbleOf(child.prefix, split) == direction)
            }
            is Leaf -> {
                val nibbles = child.key.size * 2
                shape(nibbles > split)
                shape(commonNibblePrefix(parent.prefix, split, child.key, nibbles) == split)
                shape(nibbleOf(child.key, split) == direction)
            }
        }
    }

    private fun nibbleOf(bytes: ByteArray, index: Int): Int {
        val value = bytes[index ushr 1].toInt() and 0xFF
        return if ((index and 1) == 0) value ushr 4 else value and 0x0F
    }

    private fun commonNibblePrefix(a: ByteArray, aNibbles: Int, b: ByteArray, bNibbles: Int): Int {
        val limit = minOf(aNibbles, bNibbles)
        val fullBytes = limit ushr 1
        for (byteIndex in 0 until fullBytes) {
            val ab = a[byteIndex].toInt() and 0xFF
            val bb = b[byteIndex].toInt() and 0xFF
            if (ab != bb) return if ((ab ushr 4) != (bb ushr 4)) byteIndex shl 1 else (byteIndex shl 1) + 1
        }
        if ((limit and 1) != 0 && (a[fullBytes].toInt() and 0xF0) != (b[fullBytes].toInt() and 0xF0)) {
            return fullBytes shl 1
        }
        return limit
    }

    private class Reader(private val buffer: ByteArray) {
        private var at = 0

        private fun need(count: Int) = shape(count >= 0 && count <= buffer.size - at)

        private fun byte(): Int {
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
            val count = int()
            shape(count >= 0)
            capacity(count <= limit)
            need(count)
            return buffer.copyOfRange(at, at + count).also { at += count }
        }

        fun text(limit: Int): String {
            val raw = bytes(limit)
            try {
                val decoded = try {
                    raw.decodeToString(throwOnInvalidSequence = true)
                } catch (_: Exception) {
                    throw StateTreePointProofRejectedV1(StateTreePointProofFailureV1.MALFORMED)
                }
                shape('\u0000' !in decoded)
                return decoded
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

        fun end() = shape(at == buffer.size)
    }

    private fun fail(failure: StateTreePointProofFailureV1): Nothing = throw StateTreePointProofRejectedV1(failure)
    private fun shape(valid: Boolean) { if (!valid) fail(StateTreePointProofFailureV1.MALFORMED) }
    private fun capacity(valid: Boolean) { if (!valid) fail(StateTreePointProofFailureV1.CAPACITY) }
    private fun corrupt(valid: Boolean) { if (!valid) fail(StateTreePointProofFailureV1.CORRUPT_NODE) }
    private fun missing(valid: Boolean) { if (!valid) fail(StateTreePointProofFailureV1.MISSING_NODE) }
    private fun extra(valid: Boolean) { if (!valid) fail(StateTreePointProofFailureV1.EXTRA_NODE) }
}
