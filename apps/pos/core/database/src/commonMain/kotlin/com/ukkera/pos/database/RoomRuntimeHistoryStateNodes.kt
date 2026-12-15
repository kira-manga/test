package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.sqlite.SQLiteStatement
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2
import com.ukkera.pos.security.PayloadDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Stores each incoming edge at a stable SQLite address. The tree still verifies the live
 * bytes against the root or parent's canonical digest and checks the child relationship. */
internal class RoomRuntimeHistoryStateNodes(
    private val connection: Transactor,
    private val branchProofs: RuntimeStateTreeCodecV1.PointBranchProofs? = null,
    private val frameCacheEnabled: Boolean = false,
) : RuntimeStateTreeNodeStoreV1 {
    private class CachedFrameNode(val digest: PayloadDigest, val bytes: ByteArray)
    // Bounded, content-addressed cache of authenticated immutable nodes within one
    // serialized SQLite transaction snapshot; wiped immediately before any mutation
    // and on frame close. Every hit still checks exact (location, ref.digest) and
    // passes RuntimeStateTreeV1 verification / branchProofs.
    private val frameNodes = linkedMapOf<RuntimeStateTreePlacementPlan.Location, CachedFrameNode>()
    private var frameNodeBytes = 0L

    internal fun clearFrameCache() {
        frameNodes.values.forEach { it.bytes.fill(0) }
        frameNodes.clear()
        frameNodeBytes = 0L
    }

    private fun readCachedOrSqlite(
        statement: SQLiteStatement,
        address: ByteArray,
        ref: RuntimeStateTreeNodeRefV1,
    ): ByteArray {
        if (!frameCacheEnabled) return requireRead(statement, address, ref)
        val slot = RuntimeStateTreePlacementPlan.Location(address)
        val cached = frameNodes.remove(slot)
        if (cached != null) {
            if (cached.digest == ref.digest) {
                frameNodes[slot] = cached
                return cached.bytes
            }
            cached.bytes.fill(0)
            frameNodeBytes -= cached.bytes.size.toLong()
        }
        val raw = requireRead(statement, address, ref)
        val size = raw.size.toLong()
        if (size <= MAX_FRAME_NODE_ENTRY_BYTES) {
            while (frameNodes.isNotEmpty() &&
                (frameNodes.size >= MAX_FRAME_NODES || size > MAX_FRAME_NODE_BYTES - frameNodeBytes)
            ) {
                val oldestKey = frameNodes.keys.first()
                frameNodes.remove(oldestKey)?.let { evicted ->
                    evicted.bytes.fill(0)
                    frameNodeBytes -= evicted.bytes.size.toLong()
                }
            }
            frameNodes[slot] = CachedFrameNode(ref.digest, raw)
            frameNodeBytes += size
        }
        return raw
    }

    override suspend fun readLocatedNode(
        ref: RuntimeStateTreeNodeRefV1,
        parent: RuntimeStateTreeNodeV1.Branch?,
        direction: Int,
    ): ByteArray? = connection.usePrepared(SELECT) { statement ->
        readNode(statement, runtimeStateTreeNodeLocation(parent, direction), ref)
    }

    internal suspend fun readPoint(
        root: RuntimeStateTreeRootV1,
        key: RuntimeStateTreeKeyV1,
    ): RuntimeStateTreePointResultV1 = readPoints(root, listOf(key)).single()

    internal suspend fun lastInRange(
        root: RuntimeStateTreeRootV1,
        range: RuntimeStateTreeRangeV1,
    ): RuntimeStateTreeEntryV1? {
        if (root.nodeRefOrNull() == null) return null
        val context = currentCoroutineContext()
        return connection.usePrepared(SELECT) { statement ->
            RuntimeStateTreeV1.lastInRangeWithLocatedNodeRead(root, range, branchProofs) { ref, parent, direction ->
                context.ensureActive()
                readCachedOrSqlite(statement, runtimeStateTreeNodeLocation(parent, direction), ref)
            }
        }
    }

    /** Share fresh row bytes within one uninterrupted selection. The next read goes to SQLite. */
    internal suspend fun readPoints(
        root: RuntimeStateTreeRootV1,
        keys: List<RuntimeStateTreeKeyV1>,
    ): List<RuntimeStateTreePointResultV1> {
        historyShapeV2(keys.size in 1..4 && keys.toSet().size == keys.size)
        if (root.nodeRefOrNull() == null) return List(keys.size) { RuntimeStateTreePointResultV1.Absent }
        val context = currentCoroutineContext()
        val selected = mutableMapOf<RuntimeStateTreePlacementPlan.Location, ByteArray>()
        return try {
            connection.usePrepared(SELECT) { statement ->
                keys.map { key ->
                    RuntimeStateTreeV1.getWithLocatedNodeRead(root, key, branchProofs) { ref, parent, direction ->
                        context.ensureActive()
                        val address = runtimeStateTreeNodeLocation(parent, direction)
                        if (frameCacheEnabled) {
                            readCachedOrSqlite(statement, address, ref)
                        } else if (keys.size == 1) {
                            requireRead(statement, address, ref)
                        } else {
                            val slot = RuntimeStateTreePlacementPlan.Location(address)
                            selected[slot] ?: requireRead(statement, address, ref).also { raw ->
                                if (selected.size < MAX_SHARED_POINTS && raw.size <= MAX_SHARED_POINT_BYTES) {
                                    selected[slot] = raw
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            selected.values.forEach { it.fill(0) }
        }
    }

    /** Resolve moves and check every expected-before path before making the first SQL edit. */
    internal suspend fun applyMutations(
        root: RuntimeStateTreeRootV1,
        mutations: List<RuntimeStateTreeMutationV1>,
    ): RuntimeStateTreeMutationResultV1 {
        clearFrameCache()
        val context = currentCoroutineContext()
        val placement = RuntimeStateTreePlacementPlan()
        val plan = RuntimeStateTreeV1.planMutations(root, mutations, branchProofs, placement)
        val moved = mutableMapOf<RuntimeStateTreePlacementPlan.Location, ByteArray>()
        try {
            val (selection, edits) = connection.usePrepared(SELECT) { statement ->
                val result = RuntimeStateTreeV1.readMutationPlan(plan) { request ->
                    context.ensureActive()
                    requireRead(statement, runtimeStateTreeNodeLocation(request.parent, request.direction), request.ref)
                }
                val edits = placement.edits(root, result)
                for (edit in edits) {
                    val source = edit.source ?: continue
                    context.ensureActive()
                    val ref = checkNotNull(edit.after)
                    val bytes = requireRead(statement, source.bytes, ref)
                    moved[edit.location] = bytes
                    RuntimeStateTreeCodecV1.decodeAndVerify(ref, bytes)
                }
                result to edits
            }
            val deletes = mutableListOf<RuntimeStateTreePlacementPlan.Edit>()
            val inserts = mutableListOf<RuntimeStateTreePlacementPlan.Edit>()
            val updates = mutableListOf<RuntimeStateTreePlacementPlan.Edit>()
            for (edit in edits) {
                when {
                    edit.after == null -> deletes += edit
                    edit.before == null -> inserts += edit
                    else -> updates += edit
                }
            }
            if (deletes.size > 1) deletes.sortWith(EDIT_LOCATION_ORDER)
            if (inserts.size > 1) inserts.sortWith(EDIT_LOCATION_ORDER)
            if (updates.size > 1) updates.sortWith(EDIT_LOCATION_ORDER)
            if (deletes.isNotEmpty()) {
                connection.usePrepared(DELETE) { statement ->
                    for (edit in deletes) {
                        context.ensureActive()
                        statement.bindBlob(1, edit.location.bytes)
                        statement.bindText(2, checkNotNull(edit.before).digest.value)
                        requireChangedRow(statement)
                        statement.reset()
                        statement.clearBindings()
                    }
                }
            }
            if (inserts.isNotEmpty()) {
                connection.usePrepared(INSERT) { statement ->
                    for (edit in inserts) {
                        context.ensureActive()
                        val next = checkNotNull(edit.after)
                        val bytes = edit.encoded?.copyBytes() ?: moved[edit.location]
                        try {
                            val raw = checkNotNull(bytes)
                            historyShapeV2(raw.size == next.byteLength)
                            val stored = StorageBlobCompressionV1.encodeIfSmaller(raw, 64)
                            try {
                                statement.bindBlob(1, edit.location.bytes)
                                statement.bindText(2, next.digest.value)
                                statement.bindBlob(3, stored)
                                requireChangedRow(statement)
                            } finally {
                                if (stored !== raw) stored.fill(0)
                                statement.reset()
                                statement.clearBindings()
                            }
                        } finally {
                            bytes?.fill(0)
                        }
                    }
                }
            }
            if (updates.isNotEmpty()) {
                connection.usePrepared(UPDATE) { statement ->
                    for (edit in updates) {
                        context.ensureActive()
                        val prior = checkNotNull(edit.before)
                        val next = checkNotNull(edit.after)
                        val bytes = edit.encoded?.copyBytes() ?: moved[edit.location]
                        try {
                            val raw = checkNotNull(bytes)
                            historyShapeV2(raw.size == next.byteLength)
                            val stored = StorageBlobCompressionV1.encodeIfSmaller(raw, 64)
                            try {
                                statement.bindText(1, next.digest.value)
                                statement.bindBlob(2, stored)
                                statement.bindBlob(3, edit.location.bytes)
                                statement.bindText(4, prior.digest.value)
                                requireChangedRow(statement)
                            } finally {
                                if (stored !== raw) stored.fill(0)
                                statement.reset()
                                statement.clearBindings()
                            }
                        } finally {
                            bytes?.fill(0)
                        }
                    }
                }
            }
            return selection.result.copy(nodesRead = selection.result.nodesRead + moved.size)
        } finally {
            moved.values.forEach { it.fill(0) }
        }
    }

    private fun requireRead(
        statement: SQLiteStatement,
        address: ByteArray,
        ref: RuntimeStateTreeNodeRefV1,
    ): ByteArray {
        val raw = RuntimeStateTreeV1.requireNodeBytes(readNode(statement, address, ref))
        statement.reset()
        statement.clearBindings()
        return raw
    }

    private fun readNode(statement: SQLiteStatement, address: ByteArray, ref: RuntimeStateTreeNodeRefV1): ByteArray? {
        statement.bindBlob(1, address)
        statement.bindText(2, ref.digest.value)
        if (!statement.step()) return null
        historyShapeV2(statement.getText(0) == "blob" && statement.getColumnType(1) == 1 &&
            statement.getColumnType(2) == 4)
        val count = statement.getLong(1)
        historyCapacityV2(count in 1L..MAX_NODE_BYTES.toLong())
        val stored = statement.getBlob(2)
        return try {
            historyShapeV2(stored.size.toLong() == count && !statement.step())
            val decoded = StorageBlobCompressionV1.decodeStateTreeNode(stored, MAX_NODE_BYTES)
            if (decoded !== stored) stored.fill(0)
            decoded
        } catch (failure: Throwable) {
            stored.fill(0)
            throw failure
        }
    }

    private fun requireChangedRow(statement: SQLiteStatement) {
        historyShapeV2(statement.step() && statement.getLong(0) == 1L && !statement.step())
    }

    override suspend fun readNode(digest: PayloadDigest): ByteArray? =
        error("The SQLite checkpoint requires an authenticated location")

    override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray): Unit =
        error("The SQLite checkpoint requires a rooted mutation")

    override suspend fun removeNode(digest: PayloadDigest): Unit =
        error("The SQLite checkpoint requires a rooted mutation")

    private companion object {
        const val MAX_NODE_BYTES = NativeHistoryPhysicalReadProfileV2.CHUNK_BYTES
        const val MAX_SHARED_POINTS = 32
        const val MAX_SHARED_POINT_BYTES = 2_048
        const val MAX_FRAME_NODES = 4_096
        const val MAX_FRAME_NODE_ENTRY_BYTES = 4_096L
        const val MAX_FRAME_NODE_BYTES = 4L * 1024 * 1024
        const val TABLE = "main.runtime_history_state_node_v1"
        const val SELECT = "SELECT typeof(bytes), length(bytes), bytes FROM $TABLE WHERE location=? AND digest=?"
        const val INSERT = "INSERT INTO $TABLE(location,digest,bytes) VALUES(?,?,?) RETURNING 1"
        const val UPDATE = "UPDATE $TABLE SET digest=?,bytes=? WHERE location=? AND digest=? RETURNING 1"
        const val DELETE = "DELETE FROM $TABLE WHERE location=? AND digest=? RETURNING 1"
        val EDIT_LOCATION_ORDER = Comparator<RuntimeStateTreePlacementPlan.Edit> { a, b ->
            compareUnsignedBytes(a.location.bytes, b.location.bytes)
        }

        private fun compareUnsignedBytes(a: ByteArray, b: ByteArray): Int {
            val limit = minOf(a.size, b.size)
            for (index in 0 until limit) {
                val diff = (a[index].toInt() and 0xff) - (b[index].toInt() and 0xff)
                if (diff != 0) return diff
            }
            return a.size - b.size
        }

    }
}
