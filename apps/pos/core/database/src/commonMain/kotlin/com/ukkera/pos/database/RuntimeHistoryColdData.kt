package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.Revision

/** Shared live working-set accounting. Persisted DATA is not charged as live plaintext.
 * Reservations precede allocation and are released only after scoped buffers are cleared. */
internal class RuntimeHistoryColdMemory {
    private var owned = 0L
    private var commands = 0
    private var versions = 0
    val retainedBytes: Long get() = owned
    val retainedCommands: Int get() = commands
    val retainedVersions: Int get() = versions
    internal var scanRetainedBytes: Long = 0L
    internal var scanTraversalBytes: Long = 0L
    internal var joinRetainedBytes: Long = 0L
    internal var replayTargetBytes: Long = 0L
    internal var activeOriginalsCount: () -> Int = { 0 }
    internal var idleOriginalsCount: () -> Int = { 0 }
    internal var reclaimReadCache: ((Long) -> Unit)? = null
    internal var reclaimOptionalLookups: ((Long) -> Unit)? = null
    internal var reclaimIdleOriginal: (() -> Boolean)? = null
    internal var onCapacityRefusal: ((Long) -> Unit)? = null
    fun reserve(bytes: Long) {
        if (bytes > MAX_BYTES - owned) reclaimReadCache?.invoke(bytes - (MAX_BYTES - owned))
        while (bytes > MAX_BYTES - owned && reclaimIdleOriginal?.invoke() == true) {
            // Retirement releases only settled owners and their reservations.
        }
        if (bytes > MAX_BYTES - owned) reclaimOptionalLookups?.invoke(bytes - (MAX_BYTES - owned))
        if (bytes > MAX_BYTES - owned) {
            onCapacityRefusal?.invoke(bytes)
        }
        owned = historyAddV2(owned, bytes, MAX_BYTES)
    }

    fun release(bytes: Long) { historyShapeV2(bytes >= 0 && bytes <= owned); owned -= bytes }

    fun tryMakeRoom(neededBytes: Long, headroomBytes: Long): Boolean {
        historyShapeV2(neededBytes >= 0L && headroomBytes >= 0L)
        if (headroomBytes > MAX_BYTES || neededBytes > MAX_BYTES - headroomBytes) return false
        val limit = MAX_BYTES - headroomBytes
        if (neededBytes > limit - owned) reclaimReadCache?.invoke(neededBytes - (limit - owned))
        return neededBytes <= limit - owned
    }

    fun tryReclaimIdleOriginals(targetFreeBytes: Long) {
        if (targetFreeBytes <= 0L) return
        while (targetFreeBytes > MAX_BYTES - owned && reclaimIdleOriginal?.invoke() == true) {
            // Retire oldest settled idle originals when sequential page batching needs headroom.
        }
    }

    /** Every recursive business owner uses this same transcript budget. A borrowed
     * alias is not another capture; only its genuine owner reserves and releases it. */
    fun reserveOwnedCommand(versions: Int) {
        historyShapeV2(versions >= 0)
        while ((commands >= MAX_COMMANDS || versions > MAX_VERSIONS - this.versions) &&
            reclaimIdleOriginal?.invoke() == true) {
            // Use the same eviction when command or version slots are full.
        }
        historyCapacityV2(commands < MAX_COMMANDS && versions <= MAX_VERSIONS - this.versions)
        commands++
        this.versions += versions
    }

    fun releaseOwnedCommand(versions: Int) {
        historyShapeV2(commands > 0 && versions >= 0 && versions <= this.versions)
        commands--
        this.versions -= versions
    }

    companion object {
        const val MAX_BYTES = 64L * 1024 * 1024
        const val MAX_COMMANDS = 256
        const val MAX_VERSIONS = 4096
    }
}

/** Scratch-only metadata format. It deliberately decodes into inert database coordinates,
 * never NativeHistoryRowMetadata, a native source, a permission or a close token. */
internal object RuntimeHistoryColdMetadataCodec {
    const val MAX_BYTES = 16 * 1024
    private const val MAX_CELLS = 64

    /** Physical rows use the fixed native column layout, already checked by
     * the original reader. Keep the observed types, lengths and scalar values
     * and compare them against the canonical row again during replay. */
    fun encodeCaptured(item: RuntimeHistoryReadItem, scope: BranchScope): ByteArray {
        if (item !is RuntimeHistoryReadItem.Row || item.metadata.kind != NativeHistoryRowKindV2.PHYSICAL)
            return encode(item, scope)
        val metadata = item.metadata
        val table = checkNotNull(metadata.table)
        val columns = historyColumnsV2(table)
        historyShapeV2(metadata.protectedBinding == null && metadata.cells.size == columns.size)
        val out = HistoryBinaryWriterV2(MAX_BYTES)
        return try {
            out.int(COMPACT_PHYSICAL)
            out.byte(metadata.pass.ordinal)
            out.int(table.tag)
            out.long(checkNotNull(metadata.rowId))
            out.long(item.encodedBytes)
            for (index in columns.indices) {
                val cell = metadata.cells[index]
                historyShapeV2(cell.name == columns[index].name)
                out.byte(cell.type.ordinal)
                when (cell.type) {
                    RuntimeSqliteTypeV2.NULL -> historyShapeV2(cell.integerValue == null && cell.byteCount == 0L)
                    RuntimeSqliteTypeV2.INTEGER -> {
                        historyShapeV2(cell.byteCount == 0L)
                        out.long(checkNotNull(cell.integerValue))
                    }
                    RuntimeSqliteTypeV2.TEXT, RuntimeSqliteTypeV2.BLOB -> {
                        historyShapeV2(cell.integerValue == null &&
                            cell.byteCount in 0..RuntimeHistoryProfileV2.MAX_ROW_BYTES.toLong())
                        out.int(cell.byteCount.toInt())
                    }
                    else -> malformed()
                }
            }
            out.finish()
        } finally { out.clear() }
    }

    fun encode(item: RuntimeHistoryReadItem, scope: BranchScope): ByteArray {
        val m = item.metadata
        historyCapacityV2(m.cells.size <= MAX_CELLS)
        val out = HistoryBinaryWriterV2(MAX_BYTES)
        return try {
            out.int(1); out.int(m.pass.ordinal); out.int(m.kind.ordinal)
            out.optionalInt(m.table?.tag); out.optionalLong(m.rowId)
            out.long(if (item is RuntimeHistoryReadItem.Row) item.encodedBytes else 0)
            out.int(m.cells.size)
            for (cell in m.cells) {
                out.text(cell.name, 128); out.int(cell.type.tag); out.long(cell.byteCount); out.optionalLong(cell.integerValue)
            }
            val binding = m.protectedBinding
            out.byte(if (binding == null) 0 else 1)
            if (binding != null) {
                val key = binding.key
                historyShapeV2(key.scope == scope)
                out.int(binding.table.ordinal); out.id(key.recordId); out.long(binding.revision.value)
                if (key is ProtectedLocalRecordKey.Throttle) {
                    when (val d = key.key.dimension) {
                        ThrottleDimension.Account -> out.byte(0)
                        is ThrottleDimension.Device -> { out.byte(1); out.id(d.deviceId) }
                    }
                }
            }
            out.finish()
        } finally { out.clear() }
    }

    class Decoded(val metadata: RuntimeHistoryReadMetadata, val encodedBytes: Long)

    fun decode(bytes: ByteArray, scope: BranchScope): Decoded {
        val input = HistoryBinaryReaderV2(bytes, MAX_BYTES)
        return try {
            when (input.int()) {
                COMPACT_PHYSICAL -> return decodePhysical(input)
                1 -> Unit
                else -> malformed()
            }
            val pass = NativeHistoryReadPassV2.entries.getOrNull(input.int()) ?: malformed()
            val kind = NativeHistoryRowKindV2.entries.getOrNull(input.int()) ?: malformed()
            val table = input.optionalInt()?.let(RuntimeHistoryTableV2::fromTag)
            val rowId = input.optionalLong()
            val encodedBytes = input.long()
            historyShapeV2(encodedBytes in 0..RuntimeHistoryProfileV2.MAX_ROW_BYTES.toLong())
            val count = input.int(); historyShapeV2(count in 0..MAX_CELLS)
            val cells = List(count) {
                val name = input.text(128)
                val tag = input.int()
                val type = RuntimeSqliteTypeV2.entries.singleOrNull { it.tag == tag } ?: malformed()
                val size = input.long(); historyShapeV2(size in 0..RuntimeHistoryProfileV2.MAX_ROW_BYTES.toLong())
                NativeHistoryCellMetadataV2(name, type, size, input.optionalLong())
            }
            val binding = when (input.byte()) {
                0 -> null
                1 -> {
                    val protectedTable = ProtectedLocalTable.entries.getOrNull(input.int()) ?: malformed()
                    val id = input.id(); val revision = Revision(input.long())
                    val key = when (protectedTable) {
                        ProtectedLocalTable.ACCOUNT -> ProtectedLocalRecordKey.Account(scope, id)
                        ProtectedLocalTable.EFFECTIVE_POLICY -> ProtectedLocalRecordKey.EffectivePolicy(scope, id)
                        ProtectedLocalTable.ADMISSION -> ProtectedLocalRecordKey.Admission(scope, id)
                        ProtectedLocalTable.THROTTLE -> {
                            val dimension = when (input.byte()) {
                                0 -> ThrottleDimension.Account
                                1 -> ThrottleDimension.Device(input.id())
                                else -> malformed()
                            }
                            ProtectedLocalRecordKey.Throttle(ThrottleKey(scope, id, dimension))
                        }
                        ProtectedLocalTable.SESSION_ISSUANCE -> ProtectedLocalRecordKey.SessionIssuance(scope, id)
                        ProtectedLocalTable.AUTH_CONFIGURATION -> ProtectedLocalRecordKey.AuthConfiguration(scope, id)
                        ProtectedLocalTable.REFRESH_ISSUANCE -> ProtectedLocalRecordKey.RefreshIssuance(scope, id)
                        ProtectedLocalTable.AUTH_EVENT -> ProtectedLocalRecordKey.AuthEvent(scope, id)
                        ProtectedLocalTable.SESSION_ARCHIVE -> ProtectedLocalRecordKey.SessionArchive(scope, id)
                        ProtectedLocalTable.ACTION_APPROVAL -> ProtectedLocalRecordKey.ActionApproval(scope, id)
                    }
                    ProtectedLocalBinding(key, revision)
                }
                else -> malformed()
            }
            input.end()
            when (kind) {
                NativeHistoryRowKindV2.GROUP_END, NativeHistoryRowKindV2.PASS_END ->
                    historyShapeV2(rowId == null && cells.isEmpty() && binding == null && encodedBytes == 0L)
                NativeHistoryRowKindV2.PHYSICAL -> historyShapeV2(table != null && rowId != null && binding == null && encodedBytes > 0)
                NativeHistoryRowKindV2.IMAGE -> historyShapeV2(table?.application == true && rowId != null && binding == null &&
                    cells.size == 1 && cells[0].name == "image" && cells[0].type == RuntimeSqliteTypeV2.BLOB &&
                    cells[0].byteCount == encodedBytes)
                NativeHistoryRowKindV2.PLAINTEXT -> historyShapeV2(table?.protectedTable == binding?.table && binding != null &&
                    rowId != null && encodedBytes == 0L && cells.size == 1 && cells[0].name == "plaintext" &&
                    cells[0].type == RuntimeSqliteTypeV2.BLOB)
            }
            Decoded(RuntimeHistoryReadMetadata(pass, kind, table, rowId, cells, binding), encodedBytes)
        } finally { input.clear() }
    }

    private fun decodePhysical(input: HistoryBinaryReaderV2): Decoded {
        val pass = NativeHistoryReadPassV2.entries.getOrNull(input.byte()) ?: malformed()
        val table = RuntimeHistoryTableV2.fromTag(input.int())
        val rowId = input.long()
        val encodedBytes = input.long()
        historyShapeV2(encodedBytes in 1..RuntimeHistoryProfileV2.MAX_ROW_BYTES.toLong())
        val cells = historyColumnsV2(table).map { column ->
            val type = RuntimeSqliteTypeV2.entries.getOrNull(input.byte()) ?: malformed()
            when (type) {
                RuntimeSqliteTypeV2.NULL -> NativeHistoryCellMetadataV2(column.name, type, 0, null)
                RuntimeSqliteTypeV2.INTEGER -> NativeHistoryCellMetadataV2(column.name, type, 0, input.long())
                RuntimeSqliteTypeV2.TEXT, RuntimeSqliteTypeV2.BLOB -> {
                    val bytes = input.int()
                    historyShapeV2(bytes in 0..RuntimeHistoryProfileV2.MAX_ROW_BYTES)
                    NativeHistoryCellMetadataV2(column.name, type, bytes.toLong(), null)
                }
                else -> malformed()
            }
        }
        input.end()
        return Decoded(RuntimeHistoryReadMetadata(pass, NativeHistoryRowKindV2.PHYSICAL, table, rowId, cells), encodedBytes)
    }

    // Separate private scratch framing from the original metadata version.
    private const val COMPACT_PHYSICAL = 0x43484250
    private fun malformed(): Nothing = throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
}
