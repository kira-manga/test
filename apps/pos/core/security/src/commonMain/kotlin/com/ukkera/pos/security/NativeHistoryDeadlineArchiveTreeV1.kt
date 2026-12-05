package com.ukkera.pos.security

/** Canonical state-tree representation of the native deadline copy. Root authority belongs to
 * the native caller. Point verification alone never permits a deadline to be dropped. */
public object NativeHistoryDeadlineArchiveTreeV1 {
    public const val NAMESPACE: Int = 0x21
    public const val ROW_FIELD: Int = 1
    public const val NODE_FIELD: Int = 2
    private const val ROW_DOMAIN = "ukkera.runtime-history/native-deadline-archive/row/v1"
    private const val MAX_PROOF_READS = 12_288
    private val maximumRowBytes = 8 + ROW_DOMAIN.length + NativeHistoryDeadlineArchiveCopyV1.MAX_ROW_WIRE_BYTES

    public fun rowKey(ordinal: Long): ByteArray {
        require(ordinal >= 0)
        return key(ROW_FIELD.toLong(), ordinal)
    }

    public fun nodeKey(height: Int, index: Long): ByteArray {
        require(height in 0..62 && index >= 0)
        return key(NODE_FIELD.toLong(), height.toLong(), index)
    }

    public fun encodeRow(row: NativeHistoryDeadlineArchiveCopyV1.Row): ByteArray {
        val out = NativeHistoryWriterV2(maximumRowBytes)
        val wire = row.copyWire()
        try {
            out.string(ROW_DOMAIN)
            out.field(wire)
            return out.finish()
        } finally {
            wire.fill(0)
            out.clear()
        }
    }

    public fun decodeRow(ordinal: Long, bytes: ByteArray): NativeHistoryDeadlineArchiveCopyV1.Row {
        require(bytes.size <= maximumRowBytes)
        val reader = NativeHistoryReaderV2(bytes)
        try {
            require(reader.string(64) == ROW_DOMAIN)
            val wire = reader.field(NativeHistoryDeadlineArchiveCopyV1.MAX_ROW_WIRE_BYTES)
            try {
                reader.end()
                return NativeHistoryDeadlineArchiveCopyV1.Row(ordinal, wire)
            } finally { wire.fill(0) }
        } finally { reader.clear() }
    }

    /** Verify the complete native-derived batch and next ordinal at one previously pinned root.
     * Each node buffer returned by [readOwnedNode] transfers to the verifier. */
    public fun requireCopiedLeaves(
        rootDigest: PayloadDigest,
        rootBytes: Int,
        plan: NativeHistoryDeadlineArchiveCopyV1,
        readOwnedNode: (PayloadDigest, Int) -> ByteArray?,
    ) {
        var reads = 0
        fun get(key: ByteArray): StateTreePointProofResultV1 = try {
            StateTreePointProofV1.read(rootDigest, rootBytes, key) { digest, length ->
                require(++reads <= MAX_PROOF_READS)
                readOwnedNode(digest, length)
            }
        } finally { key.fill(0) }
        fun requireLeaf(key: ByteArray, expected: ByteArray) {
            try {
                val found = get(key)
                require(found is StateTreePointProofResultV1.Present && found.valueEquals(expected))
            } finally { expected.fill(0) }
        }

        val rows = plan.rows()
        try {
            for (row in rows) requireLeaf(rowKey(row.ordinal), encodeRow(row))
            for (node in plan.nodes()) requireLeaf(nodeKey(node.height, node.index), node.digest.value.encodeToByteArray())
            require(get(rowKey(plan.afterCount)) == StateTreePointProofResultV1.Absent)
        } finally { rows.forEach(NativeHistoryDeadlineArchiveCopyV1.Row::clear) }
    }

    private fun key(vararg values: Long): ByteArray = ByteArray(2 + values.size * 9).also { bytes ->
        bytes[0] = NAMESPACE.toByte()
        var offset = 1
        for (value in values) {
            bytes[offset++] = 2 // Runtime state-tree INT64 tuple component.
            val ordered = value xor Long.MIN_VALUE
            for (shift in 56 downTo 0 step 8) bytes[offset++] = (ordered ushr shift).toByte()
        }
        bytes[offset] = 0 // Exact tuple terminator, never a prefix or range key.
    }
}
