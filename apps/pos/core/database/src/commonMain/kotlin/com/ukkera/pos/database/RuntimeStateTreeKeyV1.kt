package com.ukkera.pos.database

/**
 * Bounded profile ceilings for [RuntimeStateTreeV1].
 *
 * Every persisted node BLOB fits strictly inside the 64 KiB SQLite BLOB ceiling
 * ([MAX_NODE_BYTES]). [MAX_VALUE_BYTES] reserves headroom for the canonical leaf
 * envelope plus a maximum-size [MAX_KEY_BYTES] key so valid entries can never
 * overflow [MAX_NODE_BYTES].
 */
internal object RuntimeStateTreeProfileV1 {
    const val FORMAT: Int = 1
    const val MAX_KEY_BYTES: Int = 1_024
    const val MAX_KEY_NIBBLES: Int = MAX_KEY_BYTES * 2
    const val MAX_NODE_BYTES: Int = 65_536
    const val MAX_VALUE_BYTES: Int = 61_440
    const val MAX_MUTATION_BATCH: Int = 65_536
    const val MAX_BUILD_ENTRIES: Int = 1_000_000
    const val DEFAULT_WRITE_BATCH_NODES: Int = 256
    const val MAX_SCAN_NODES: Int = 262_144
    const val MAX_SCAN_BYTES: Long = 64L * 1024L * 1024L
}

/**
 * Fail-closed rejection categories for [RuntimeStateTreeV1].
 *
 * Callers must distinguish authenticated absence / authenticated empty ranges
 * (returned as normal results) from [MISSING_NODE] and [CORRUPT_NODE] failures.
 */
internal enum class RuntimeStateTreeFailureV1 {
    MALFORMED,
    CAPACITY,
    MISSING_NODE,
    CORRUPT_NODE,
    EXPECTED_BEFORE_MISMATCH,
}

/** Never attach raw keys, payloads, or storage rows to exception messages. */
internal class RuntimeStateTreeRejectedV1(val failure: RuntimeStateTreeFailureV1) :
    IllegalArgumentException("runtime.state-tree.v1.${failure.name.lowercase()}")

internal fun stateTreeShapeV1(valid: Boolean) {
    if (!valid) throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
}

internal fun stateTreeCapacityV1(valid: Boolean) {
    if (!valid) throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.CAPACITY)
}

internal fun stateTreeCorruptV1(valid: Boolean) {
    if (!valid) throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.CORRUPT_NODE)
}

internal fun stateTreeExpectedBeforeV1(valid: Boolean) {
    if (!valid) throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.EXPECTED_BEFORE_MISMATCH)
}

/**
 * Suggested canonical 1-byte key namespaces (`0x01..0xFE`; `0x00` is the end-of-key
 * terminator and `0xFF` is reserved as an exclusive upper-bound sentinel).
 *
 * All tuples sharing a namespace should use a fixed column arity and matching field
 * encodings (using [RuntimeStateTreeKeyBuilderV1.nullableText] when SQL `NULL` and
 * empty `""` are distinct, or [RuntimeStateTreeKeyBuilderV1.text] when normalized to
 * empty string to match SQLite selector order).
 *
 * Suggested POS #280 tuple layouts:
 * - [AGGREGATE]: `(kind: text, id: text)`
 * - [CLAIM]: `(namespace: text, key: text)` — supports exact `finishTextPrefix` + `after` pagination
 * - [RETAINED_ORIGINAL]: `(operationId: text)`
 * - [STOCK_POSITIONS]: `(skuId: text, warehouseId: text, expiryOrder: int64, lotId: text, serialId: text, recordId: text)`
 * - [STOCK_SKU_POSITIONS]: `(skuId: text, warehouseId: text, recordId: text)`
 * - [STOCK_LOT_POSITIONS]: `(skuId: text, lotId: text, warehouseId: text, recordId: text)`
 * - [STOCK_ALL_POSITIONS]: `(recordId: text)`
 * - [STOCK_POSITION_MEMBERS]: `(positionId: text, recordKind: text, recordId: text)`
 * - [STOCK_RESERVING_POSITION_MEMBERS]: `(positionId: text, recordKind: text, recordId: text)` (active retaining reservations only)
 * - [STOCK_RESERVATION_MEMBERS]: `(reservationId: text, recordKind: text, lineId: text, recordId: text)`
 * - [STOCK_ALL_RESERVATIONS]: `(recordId: text)`
 * - [STOCK_ORDER_RESERVATIONS]: `(orderId: text, recordId: text)`
 * - [STOCK_COLLECTION_RESERVATIONS]: `(collectionId: text, recordId: text)`
 * - [STOCK_POOL_VALUES]: `(poolId: text, eventOrdinal: int64, recordKind: text, recordId: text)`
 * - [STOCK_SOURCE_VALUES]: `(sourceId: text, recordKind: text, recordId: text)`
 * - [STOCK_ISSUE_VALUES]: `(issueId: text, allocationId: text, recordKind: text, recordId: text)`
 * - [STOCK_LINKED_VALUES]: `(linkedPoolId: text, poolId: text, recordId: text)`
 * - [RETAIL_CUSTOMER_RECEIPT_EVENTS]: `(saleId: text, eventId: text)`
 * - [HISTORICAL_VERSION]: `(logicalKey..., eventSequence: int64)`
 */
internal object RuntimeStateTreeNamespaceV1 {
    const val AGGREGATE: Int = 0x01
    const val CLAIM: Int = 0x02
    const val RETAINED_ORIGINAL: Int = 0x03
    const val PHYSICAL_ROW: Int = 0x04
    const val HISTORY_EVENT: Int = 0x05
    const val JOURNAL_OPERATION: Int = 0x06
    const val ROW_TIP: Int = 0x07
    /** `(kind: text)` → first insert and last delete native sequence of that AGGREGATE kind. */
    const val AGGREGATE_KIND_SPAN: Int = 0x08
    /** `(namespace: text)` → first insert and last delete native sequence of that CLAIM namespace. */
    const val CLAIM_NAMESPACE_SPAN: Int = 0x09
    /** `(tableTag: int64)` → first insert and last delete native sequence of that physical table. */
    const val TABLE_SPAN: Int = 0x0A
    /** `(loginKey: text)` → current authentication configuration actor. */
    const val AUTH_LOGIN: Int = 0x0C
    /** Live membership cardinality for an enumerated protected table (tableTag: int64). */
    const val AUTH_MEMBER_COUNT: Int = 0x0D
    /** Singleton profile shared by all committed receipt events, absent on mixed profiles. */
    const val RECEIPT_CLASSIFIER: Int = 0x0E

    const val STOCK_ALL_POSITIONS: Int = 0x10
    const val STOCK_POSITIONS: Int = 0x11
    const val STOCK_SKU_POSITIONS: Int = 0x12
    const val STOCK_LOT_POSITIONS: Int = 0x13
    const val STOCK_POSITION_MEMBERS: Int = 0x14
    const val STOCK_RESERVING_POSITION_MEMBERS: Int = 0x15
    const val STOCK_RESERVATION_MEMBERS: Int = 0x16
    const val STOCK_ALL_RESERVATIONS: Int = 0x17
    const val STOCK_ORDER_RESERVATIONS: Int = 0x18
    const val STOCK_COLLECTION_RESERVATIONS: Int = 0x19
    const val STOCK_POOL_VALUES: Int = 0x1A
    const val STOCK_SOURCE_VALUES: Int = 0x1B
    const val STOCK_ISSUE_VALUES: Int = 0x1C
    const val STOCK_LINKED_VALUES: Int = 0x1D
    const val RETAIL_CUSTOMER_RECEIPT_EVENTS: Int = 0x1E

    const val HISTORICAL_VERSION: Int = 0x20
    /** HELD qualification only: `(0)` head, `(1, ordinal: int64)` archived native deadline
     * decision, `(2, height: int64, index: int64)` accumulator node. Written only while the
     * explicit [RuntimeNativeDeadlineArchiveProfileV1] is bound; no reader consults it. */
    const val NATIVE_DEADLINE_ARCHIVE: Int = com.ukkera.pos.security.NativeHistoryDeadlineArchiveTreeV1.NAMESPACE
}

/**
 * Immutable, bounded, unsigned-byte-ordered tree key (`1..MAX_KEY_BYTES`).
 *
 * Keys produced by [RuntimeStateTreeKeyEncoderV1] are strictly prefix-free, bijective,
 * and byte-order-equivalent to tuple order. The tree also enforces prefix-freeness on
 * any directly constructed [RuntimeStateTreeKeyV1] during build and mutation.
 */
internal class RuntimeStateTreeKeyV1 private constructor(
    private val raw: ByteArray,
) : Comparable<RuntimeStateTreeKeyV1> {
    val byteLength: Int get() = raw.size
    val nibbleLength: Int get() = raw.size * 2

    fun copyBytes(): ByteArray = raw.copyOf()

    internal fun unsafeBytes(): ByteArray = raw

    fun nibbleAt(index: Int): Int {
        stateTreeShapeV1(index in 0 until nibbleLength)
        return nibbleOf(raw, index)
    }

    fun startsWith(prefix: ByteArray): Boolean {
        if (prefix.size > raw.size) return false
        for (index in prefix.indices) {
            if (raw[index] != prefix[index]) return false
        }
        return true
    }

    fun startsWith(prefix: RuntimeStateTreePrefixV1): Boolean = startsWith(prefix.unsafeBytes())

    fun isPrefixOf(other: RuntimeStateTreeKeyV1): Boolean = other.startsWith(raw)

    fun commonNibblePrefix(other: RuntimeStateTreeKeyV1): Int =
        commonNibblePrefixBytes(raw, nibbleLength, other.raw, other.nibbleLength)

    override fun compareTo(other: RuntimeStateTreeKeyV1): Int =
        compareUnsignedBytes(raw, other.raw)

    override fun equals(other: Any?): Boolean =
        other is RuntimeStateTreeKeyV1 && raw.contentEquals(other.raw)

    override fun hashCode(): Int = raw.contentHashCode()

    fun toHex(): String = bytesToHex(raw)

    override fun toString(): String = "RuntimeStateTreeKeyV1(bytes=${raw.size})"

    companion object {
        fun of(bytes: ByteArray): RuntimeStateTreeKeyV1 {
            stateTreeShapeV1(bytes.isNotEmpty())
            stateTreeCapacityV1(bytes.size <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
            return RuntimeStateTreeKeyV1(bytes.copyOf())
        }

        internal fun adoptVerified(owned: ByteArray): RuntimeStateTreeKeyV1 {
            stateTreeShapeV1(owned.isNotEmpty())
            stateTreeCapacityV1(owned.size <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
            return RuntimeStateTreeKeyV1(owned)
        }
    }
}

/**
 * Decoded structured key field for [RuntimeStateTreeKeyEncoderV1] / [RuntimeStateTreeKeyDecoderV1].
 *
 * Ordering across tags matches SQLite scalar ordering:
 * `END (0x00) < NULL (0x01) < INT64 (0x02) < TEXT (0x03) < BYTES (0x04)`.
 */
internal sealed interface RuntimeStateTreeKeyFieldV1 {
    data object Null : RuntimeStateTreeKeyFieldV1
    data class Int64(val value: Long) : RuntimeStateTreeKeyFieldV1
    data class Text(val value: String) : RuntimeStateTreeKeyFieldV1
    class Bytes private constructor(private val raw: ByteArray) : RuntimeStateTreeKeyFieldV1 {
        val size: Int get() = raw.size
        fun copyBytes(): ByteArray = raw.copyOf()
        override fun equals(other: Any?): Boolean = other is Bytes && raw.contentEquals(other.raw)
        override fun hashCode(): Int = raw.contentHashCode()
        override fun toString(): String = "Bytes(size=${raw.size})"

        companion object {
            fun of(bytes: ByteArray): Bytes {
                stateTreeCapacityV1(bytes.size <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
                return Bytes(bytes.copyOf())
            }

            internal fun adopt(owned: ByteArray): Bytes = Bytes(owned)
        }
    }
}

internal data class RuntimeStateTreeDecodedKeyV1(
    val namespace: Int,
    val fields: List<RuntimeStateTreeKeyFieldV1>,
)

/**
 * Canonical, order-preserving, strictly prefix-free key encoder.
 *
 * Binary layout:
 * - Byte 0: `namespace` (`0x01..0xFE`)
 * - Zero or more self-delimiting tagged fields:
 *   - `0x01`: `NULL` (1 byte total; strictly precedes empty text `""` and empty bytes)
 *   - `0x02`: signed `INT64` (1 + 8 bytes: big-endian `value xor Long.MIN_VALUE`)
 *   - `0x03`: `TEXT` (strict UTF-8 with `0x00 -> 0x00 0x01`, terminated by `0x00 0x00`)
 *   - `0x04`: `BYTES` (raw bytes with `0x00 -> 0x00 0x01`, terminated by `0x00 0x00`)
 * - Final byte of every complete key: `0x00` (`TAG_END`).
 *
 * Because every field starts with a byte in `0x01..0x04` and every complete key ends with
 * `0x00`, no complete key can ever be a prefix of another complete key, and shorter tuples
 * sort strictly before longer tuples sharing the same leading fields.
 */
internal object RuntimeStateTreeKeyEncoderV1 {
    internal const val TAG_END: Int = 0x00
    internal const val TAG_NULL: Int = 0x01
    internal const val TAG_INT64: Int = 0x02
    internal const val TAG_TEXT: Int = 0x03
    internal const val TAG_BYTES: Int = 0x04
    internal const val ESCAPE_BYTE: Int = 0x00
    internal const val ESCAPE_LITERAL_ZERO: Int = 0x01
    internal const val ESCAPE_TERMINATOR: Int = 0x00

    fun key(namespace: Int, build: RuntimeStateTreeKeyBuilderV1.() -> Unit): RuntimeStateTreeKeyV1 {
        val builder = RuntimeStateTreeKeyBuilderV1(namespace)
        return try {
            builder.build()
            builder.finishKey()
        } finally {
            builder.clear()
        }
    }

    fun tuplePrefix(namespace: Int, build: RuntimeStateTreeKeyBuilderV1.() -> Unit): RuntimeStateTreePrefixV1 {
        val builder = RuntimeStateTreeKeyBuilderV1(namespace)
        return try {
            builder.build()
            builder.finishTuplePrefix()
        } finally {
            builder.clear()
        }
    }

    fun textPrefix(
        namespace: Int,
        textPrefix: String,
        leadingFields: RuntimeStateTreeKeyBuilderV1.() -> Unit = {},
    ): RuntimeStateTreePrefixV1 {
        val builder = RuntimeStateTreeKeyBuilderV1(namespace)
        return try {
            builder.leadingFields()
            builder.finishTextPrefix(textPrefix)
        } finally {
            builder.clear()
        }
    }

    fun bytesPrefix(
        namespace: Int,
        bytesPrefix: ByteArray,
        leadingFields: RuntimeStateTreeKeyBuilderV1.() -> Unit = {},
    ): RuntimeStateTreePrefixV1 {
        val builder = RuntimeStateTreeKeyBuilderV1(namespace)
        return try {
            builder.leadingFields()
            builder.finishBytesPrefix(bytesPrefix)
        } finally {
            builder.clear()
        }
    }
}

internal class RuntimeStateTreeKeyBuilderV1(namespace: Int) {
    private var buffer = ByteArray(128)
    private var size = 0
    private var finished = false

    init {
        stateTreeShapeV1(namespace in 0x01..0xFE)
        appendByte(namespace)
    }

    fun nullField(): RuntimeStateTreeKeyBuilderV1 {
        requireOpen()
        appendByte(RuntimeStateTreeKeyEncoderV1.TAG_NULL)
        return this
    }

    fun int64(value: Long): RuntimeStateTreeKeyBuilderV1 {
        requireOpen()
        appendByte(RuntimeStateTreeKeyEncoderV1.TAG_INT64)
        val ordered = value xor Long.MIN_VALUE
        reserve(8)
        for (shift in 56 downTo 0 step 8) {
            buffer[size++] = (ordered ushr shift).toByte()
        }
        return this
    }

    fun nullableInt64(value: Long?): RuntimeStateTreeKeyBuilderV1 =
        if (value == null) nullField() else int64(value)

    fun int32(value: Int): RuntimeStateTreeKeyBuilderV1 = int64(value.toLong())

    fun nullableInt32(value: Int?): RuntimeStateTreeKeyBuilderV1 =
        if (value == null) nullField() else int64(value.toLong())

    fun text(value: String): RuntimeStateTreeKeyBuilderV1 {
        requireOpen()
        val utf8 = encodeStrictUtf8(value)
        return try {
            appendByte(RuntimeStateTreeKeyEncoderV1.TAG_TEXT)
            appendEscapedBytes(utf8)
            appendTerminator()
            this
        } finally {
            utf8.fill(0)
        }
    }

    fun nullableText(value: String?): RuntimeStateTreeKeyBuilderV1 =
        if (value == null) nullField() else text(value)

    fun bytes(value: ByteArray): RuntimeStateTreeKeyBuilderV1 {
        requireOpen()
        appendByte(RuntimeStateTreeKeyEncoderV1.TAG_BYTES)
        appendEscapedBytes(value)
        appendTerminator()
        return this
    }

    fun nullableBytes(value: ByteArray?): RuntimeStateTreeKeyBuilderV1 =
        if (value == null) nullField() else bytes(value)

    fun finishKey(): RuntimeStateTreeKeyV1 {
        requireOpen()
        appendByte(RuntimeStateTreeKeyEncoderV1.TAG_END)
        val out = buffer.copyOf(size)
        clear()
        return RuntimeStateTreeKeyV1.adoptVerified(out)
    }

    fun finishTuplePrefix(): RuntimeStateTreePrefixV1 {
        requireOpen()
        val out = buffer.copyOf(size)
        clear()
        return RuntimeStateTreePrefixV1.adoptVerified(out)
    }

    /**
     * Appends an unterminated `TEXT` prefix matching every key whose next field is a
     * non-null `TEXT` starting with [prefix] (empty string matches every non-null `TEXT`).
     */
    fun finishTextPrefix(prefix: String): RuntimeStateTreePrefixV1 {
        requireOpen()
        val utf8 = encodeStrictUtf8(prefix)
        return try {
            appendByte(RuntimeStateTreeKeyEncoderV1.TAG_TEXT)
            appendEscapedBytes(utf8)
            val out = buffer.copyOf(size)
            clear()
            RuntimeStateTreePrefixV1.adoptVerified(out)
        } finally {
            utf8.fill(0)
        }
    }

    /**
     * Appends an unterminated `BYTES` prefix matching every key whose next field is a
     * non-null `BYTES` starting with [prefix].
     */
    fun finishBytesPrefix(prefix: ByteArray): RuntimeStateTreePrefixV1 {
        requireOpen()
        appendByte(RuntimeStateTreeKeyEncoderV1.TAG_BYTES)
        appendEscapedBytes(prefix)
        val out = buffer.copyOf(size)
        clear()
        return RuntimeStateTreePrefixV1.adoptVerified(out)
    }

    fun clear() {
        buffer.fill(0)
        size = 0
        finished = true
    }

    private fun requireOpen() {
        stateTreeShapeV1(!finished)
    }

    private fun reserve(count: Int) {
        stateTreeShapeV1(count >= 0)
        stateTreeCapacityV1(count <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES - size)
        val needed = size + count
        if (needed > buffer.size) {
            val old = buffer
            val grown = maxOf(
                needed,
                minOf(RuntimeStateTreeProfileV1.MAX_KEY_BYTES, old.size * 2),
            )
            buffer = old.copyOf(grown)
            old.fill(0)
        }
    }

    private fun appendByte(value: Int) {
        stateTreeShapeV1(value in 0..255)
        reserve(1)
        buffer[size++] = value.toByte()
    }

    private fun appendEscapedBytes(source: ByteArray) {
        stateTreeCapacityV1(source.size <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
        for (rawByte in source) {
            val unsigned = rawByte.toInt() and 0xFF
            if (unsigned == RuntimeStateTreeKeyEncoderV1.ESCAPE_BYTE) {
                reserve(2)
                buffer[size++] = RuntimeStateTreeKeyEncoderV1.ESCAPE_BYTE.toByte()
                buffer[size++] = RuntimeStateTreeKeyEncoderV1.ESCAPE_LITERAL_ZERO.toByte()
            } else {
                reserve(1)
                buffer[size++] = rawByte
            }
        }
    }

    private fun appendTerminator() {
        reserve(2)
        buffer[size++] = RuntimeStateTreeKeyEncoderV1.ESCAPE_BYTE.toByte()
        buffer[size++] = RuntimeStateTreeKeyEncoderV1.ESCAPE_TERMINATOR.toByte()
    }

    private fun encodeStrictUtf8(value: String): ByteArray {
        stateTreeCapacityV1(value.length <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
        return try {
            value.encodeToByteArray(throwOnInvalidSequence = true)
        } catch (_: Exception) {
            throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
        }
    }
}

internal object RuntimeStateTreeKeyDecoderV1 {
    fun decode(key: RuntimeStateTreeKeyV1): RuntimeStateTreeDecodedKeyV1 {
        val bytes = key.unsafeBytes()
        stateTreeShapeV1(bytes.size >= 2)
        val namespace = bytes[0].toInt() and 0xFF
        stateTreeShapeV1(namespace in 0x01..0xFE)
        val fields = mutableListOf<RuntimeStateTreeKeyFieldV1>()
        var at = 1
        while (at < bytes.size) {
            when (val tag = bytes[at++].toInt() and 0xFF) {
                RuntimeStateTreeKeyEncoderV1.TAG_END -> {
                    stateTreeShapeV1(at == bytes.size)
                    return RuntimeStateTreeDecodedKeyV1(namespace, fields.toList())
                }
                RuntimeStateTreeKeyEncoderV1.TAG_NULL -> {
                    fields += RuntimeStateTreeKeyFieldV1.Null
                }
                RuntimeStateTreeKeyEncoderV1.TAG_INT64 -> {
                    stateTreeShapeV1(bytes.size - at >= 8)
                    var ordered = 0L
                    repeat(8) {
                        ordered = (ordered shl 8) or (bytes[at++].toInt() and 0xFF).toLong()
                    }
                    fields += RuntimeStateTreeKeyFieldV1.Int64(ordered xor Long.MIN_VALUE)
                }
                RuntimeStateTreeKeyEncoderV1.TAG_TEXT -> {
                    val (decoded, nextAt) = decodeEscapedBytes(bytes, at)
                    at = nextAt
                    val text = try {
                        decoded.decodeToString(throwOnInvalidSequence = true)
                    } catch (_: Exception) {
                        throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
                    } finally {
                        decoded.fill(0)
                    }
                    fields += RuntimeStateTreeKeyFieldV1.Text(text)
                }
                RuntimeStateTreeKeyEncoderV1.TAG_BYTES -> {
                    val (decoded, nextAt) = decodeEscapedBytes(bytes, at)
                    at = nextAt
                    fields += RuntimeStateTreeKeyFieldV1.Bytes.adopt(decoded)
                }
                else -> throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
            }
        }
        // Missing TAG_END terminator.
        throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
    }

    private fun decodeEscapedBytes(bytes: ByteArray, start: Int): Pair<ByteArray, Int> {
        var at = start
        var out = ByteArray(minOf(64, bytes.size - start))
        var outSize = 0
        fun append(value: Byte) {
            if (outSize == out.size) {
                val old = out
                out = old.copyOf(maxOf(outSize + 1, old.size * 2))
                old.fill(0)
            }
            out[outSize++] = value
        }
        try {
            while (at < bytes.size) {
                val b = bytes[at++].toInt() and 0xFF
                if (b == RuntimeStateTreeKeyEncoderV1.ESCAPE_BYTE) {
                    stateTreeShapeV1(at < bytes.size)
                    when (bytes[at++].toInt() and 0xFF) {
                        RuntimeStateTreeKeyEncoderV1.ESCAPE_TERMINATOR -> {
                            val result = out.copyOf(outSize)
                            out.fill(0)
                            return result to at
                        }
                        RuntimeStateTreeKeyEncoderV1.ESCAPE_LITERAL_ZERO -> append(0)
                        else -> throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
                    }
                } else {
                    append(b.toByte())
                }
            }
            throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.MALFORMED)
        } catch (failure: Throwable) {
            out.fill(0)
            throw failure
        }
    }
}

/**
 * Explicit non-empty byte prefix (`1..MAX_KEY_BYTES`) for prefix-subtree range queries.
 */
internal class RuntimeStateTreePrefixV1 private constructor(
    private val raw: ByteArray,
) {
    val byteLength: Int get() = raw.size
    fun copyBytes(): ByteArray = raw.copyOf()
    internal fun unsafeBytes(): ByteArray = raw

    /** Exact half-open byte range `[prefix, nextPrefix)` matching iff `key.startsWith(prefix)`. */
    fun toRange(): RuntimeStateTreeRangeV1 =
        RuntimeStateTreeRangeV1.between(
            lower = RuntimeStateTreeBoundV1.Inclusive.adoptVerified(raw.copyOf()),
            upper = computePrefixExclusiveUpper(raw),
        )

    /**
     * Exact paginated suffix `(afterExclusive, nextPrefix)` for a prefix scan.
     * Fails closed if [afterExclusive] does not start with this prefix.
     */
    fun toRangeAfter(afterExclusive: RuntimeStateTreeKeyV1): RuntimeStateTreeRangeV1 {
        stateTreeShapeV1(afterExclusive.startsWith(raw))
        return RuntimeStateTreeRangeV1.between(
            lower = RuntimeStateTreeBoundV1.Exclusive.adoptVerified(afterExclusive.copyBytes()),
            upper = computePrefixExclusiveUpper(raw),
        )
    }

    override fun equals(other: Any?): Boolean =
        other is RuntimeStateTreePrefixV1 && raw.contentEquals(other.raw)

    override fun hashCode(): Int = raw.contentHashCode()

    override fun toString(): String = "RuntimeStateTreePrefixV1(bytes=${raw.size})"

    companion object {
        fun of(bytes: ByteArray): RuntimeStateTreePrefixV1 {
            stateTreeShapeV1(bytes.isNotEmpty())
            stateTreeCapacityV1(bytes.size <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
            return RuntimeStateTreePrefixV1(bytes.copyOf())
        }

        internal fun adoptVerified(owned: ByteArray): RuntimeStateTreePrefixV1 {
            stateTreeShapeV1(owned.isNotEmpty())
            stateTreeCapacityV1(owned.size <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
            return RuntimeStateTreePrefixV1(owned)
        }
    }
}

/** Explicit lower or upper bound for an ordered range scan. */
internal sealed interface RuntimeStateTreeBoundV1 {
    data object Unbounded : RuntimeStateTreeBoundV1

    class Inclusive private constructor(private val raw: ByteArray) : RuntimeStateTreeBoundV1 {
        fun copyBytes(): ByteArray = raw.copyOf()
        internal fun unsafeBytes(): ByteArray = raw
        override fun equals(other: Any?): Boolean = other is Inclusive && raw.contentEquals(other.raw)
        override fun hashCode(): Int = raw.contentHashCode()
        override fun toString(): String = "Inclusive(bytes=${raw.size})"

        companion object {
            fun of(bytes: ByteArray): Inclusive {
                stateTreeShapeV1(bytes.isNotEmpty())
                stateTreeCapacityV1(bytes.size <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
                return Inclusive(bytes.copyOf())
            }

            fun of(key: RuntimeStateTreeKeyV1): Inclusive = Inclusive(key.copyBytes())

            internal fun adoptVerified(owned: ByteArray): Inclusive = Inclusive(owned)
        }
    }

    class Exclusive private constructor(private val raw: ByteArray) : RuntimeStateTreeBoundV1 {
        fun copyBytes(): ByteArray = raw.copyOf()
        internal fun unsafeBytes(): ByteArray = raw
        override fun equals(other: Any?): Boolean = other is Exclusive && raw.contentEquals(other.raw)
        override fun hashCode(): Int = raw.contentHashCode()
        override fun toString(): String = "Exclusive(bytes=${raw.size})"

        companion object {
            fun of(bytes: ByteArray): Exclusive {
                stateTreeShapeV1(bytes.isNotEmpty())
                stateTreeCapacityV1(bytes.size <= RuntimeStateTreeProfileV1.MAX_KEY_BYTES)
                return Exclusive(bytes.copyOf())
            }

            fun of(key: RuntimeStateTreeKeyV1): Exclusive = Exclusive(key.copyBytes())

            internal fun adoptVerified(owned: ByteArray): Exclusive = Exclusive(owned)
        }
    }
}

/**
 * Validated non-inverted explicit byte range `[lower, upper]` / `[lower, upper)` / etc.
 * Inverted bounds (`lower > upper`) or empty single-point bounds (`[x, x)`, `(x, x]`, `(x, x)`)
 * fail closed at construction with [RuntimeStateTreeFailureV1.MALFORMED].
 */
internal class RuntimeStateTreeRangeV1 private constructor(
    val lower: RuntimeStateTreeBoundV1,
    val upper: RuntimeStateTreeBoundV1,
) {
    init {
        val lowerBytes = boundBytes(lower)
        val upperBytes = boundBytes(upper)
        if (lowerBytes != null && upperBytes != null) {
            val cmp = compareUnsignedBytes(lowerBytes, upperBytes)
            stateTreeShapeV1(cmp <= 0)
            if (cmp == 0) {
                stateTreeShapeV1(lower is RuntimeStateTreeBoundV1.Inclusive && upper is RuntimeStateTreeBoundV1.Inclusive)
            }
        }
    }

    fun contains(key: RuntimeStateTreeKeyV1): Boolean {
        val bytes = key.unsafeBytes()
        when (lower) {
            RuntimeStateTreeBoundV1.Unbounded -> Unit
            is RuntimeStateTreeBoundV1.Inclusive ->
                if (compareUnsignedBytes(bytes, lower.unsafeBytes()) < 0) return false
            is RuntimeStateTreeBoundV1.Exclusive ->
                if (compareUnsignedBytes(bytes, lower.unsafeBytes()) <= 0) return false
        }
        when (upper) {
            RuntimeStateTreeBoundV1.Unbounded -> Unit
            is RuntimeStateTreeBoundV1.Inclusive ->
                if (compareUnsignedBytes(bytes, upper.unsafeBytes()) > 0) return false
            is RuntimeStateTreeBoundV1.Exclusive ->
                if (compareUnsignedBytes(bytes, upper.unsafeBytes()) >= 0) return false
        }
        return true
    }

    override fun equals(other: Any?): Boolean =
        other is RuntimeStateTreeRangeV1 && lower == other.lower && upper == other.upper

    override fun hashCode(): Int = 31 * lower.hashCode() + upper.hashCode()

    override fun toString(): String = "RuntimeStateTreeRangeV1(lower=$lower, upper=$upper)"

    companion object {
        fun all(): RuntimeStateTreeRangeV1 =
            RuntimeStateTreeRangeV1(RuntimeStateTreeBoundV1.Unbounded, RuntimeStateTreeBoundV1.Unbounded)

        fun between(
            lower: RuntimeStateTreeBoundV1,
            upper: RuntimeStateTreeBoundV1,
        ): RuntimeStateTreeRangeV1 = RuntimeStateTreeRangeV1(lower, upper)

        fun prefix(prefix: RuntimeStateTreePrefixV1): RuntimeStateTreeRangeV1 = prefix.toRange()

        fun prefix(prefixBytes: ByteArray): RuntimeStateTreeRangeV1 =
            RuntimeStateTreePrefixV1.of(prefixBytes).toRange()

        fun single(key: RuntimeStateTreeKeyV1): RuntimeStateTreeRangeV1 =
            RuntimeStateTreeRangeV1(
                RuntimeStateTreeBoundV1.Inclusive.of(key),
                RuntimeStateTreeBoundV1.Inclusive.of(key),
            )

        private fun boundBytes(bound: RuntimeStateTreeBoundV1): ByteArray? = when (bound) {
            RuntimeStateTreeBoundV1.Unbounded -> null
            is RuntimeStateTreeBoundV1.Inclusive -> bound.unsafeBytes()
            is RuntimeStateTreeBoundV1.Exclusive -> bound.unsafeBytes()
        }
    }
}

internal fun computePrefixExclusiveUpper(prefix: ByteArray): RuntimeStateTreeBoundV1 {
    stateTreeShapeV1(prefix.isNotEmpty())
    for (index in prefix.lastIndex downTo 0) {
        val unsigned = prefix[index].toInt() and 0xFF
        if (unsigned < 0xFF) {
            val upper = prefix.copyOf(index + 1)
            upper[index] = (unsigned + 1).toByte()
            return RuntimeStateTreeBoundV1.Exclusive.adoptVerified(upper)
        }
    }
    return RuntimeStateTreeBoundV1.Unbounded
}

internal fun compareUnsignedBytes(left: ByteArray, right: ByteArray): Int {
    val limit = minOf(left.size, right.size)
    for (index in 0 until limit) {
        val a = left[index].toInt() and 0xFF
        val b = right[index].toInt() and 0xFF
        if (a != b) return a - b
    }
    return left.size - right.size
}

internal fun nibbleOf(bytes: ByteArray, nibbleIndex: Int): Int {
    val value = bytes[nibbleIndex ushr 1].toInt() and 0xFF
    return if ((nibbleIndex and 1) == 0) value ushr 4 else value and 0x0F
}

internal fun commonNibblePrefixBytes(
    aBytes: ByteArray,
    aNibbles: Int,
    bBytes: ByteArray,
    bNibbles: Int,
): Int {
    val limit = minOf(aNibbles, bNibbles)
    val fullBytes = limit ushr 1
    for (byteIndex in 0 until fullBytes) {
        val ab = aBytes[byteIndex].toInt() and 0xFF
        val bb = bBytes[byteIndex].toInt() and 0xFF
        if (ab != bb) {
            return if ((ab ushr 4) != (bb ushr 4)) byteIndex shl 1 else (byteIndex shl 1) + 1
        }
    }
    if ((limit and 1) != 0) {
        val ah = aBytes[fullBytes].toInt() and 0xF0
        val bh = bBytes[fullBytes].toInt() and 0xF0
        if (ah != bh) return fullBytes shl 1
    }
    return limit
}

internal fun extractPrefixBytes(source: ByteArray, splitNibble: Int): ByteArray {
    stateTreeShapeV1(splitNibble in 0 until RuntimeStateTreeProfileV1.MAX_KEY_NIBBLES)
    if (splitNibble == 0) return ByteArray(0)
    val fullBytes = splitNibble ushr 1
    val hasOdd = (splitNibble and 1) != 0
    val out = ByteArray(fullBytes + if (hasOdd) 1 else 0)
    if (fullBytes > 0) source.copyInto(out, 0, 0, fullBytes)
    if (hasOdd) out[fullBytes] = (source[fullBytes].toInt() and 0xF0).toByte()
    return out
}

internal fun bytesToHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
    for (raw in bytes) {
        val unsigned = raw.toInt() and 0xFF
        append("0123456789abcdef"[unsigned ushr 4])
        append("0123456789abcdef"[unsigned and 0x0F])
    }
}
