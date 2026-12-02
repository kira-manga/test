package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryOriginalIntentV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Reopens the exact image named by an already authenticated version, using its actual
 * chunks or retained row. A digest of the selected image is checked before decoding it. */
internal suspend fun <T> RoomRuntimeHistoryFrame.withHistoryAfter(version: RuntimeHistoryRowVersionRowV2,
    scopeKey: String, consume: (RuntimeHistoryRowViewV2) -> T): T {
    val table = RuntimeHistoryTableV2.fromTag(version.tableTag)
    val immutable = version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag
    historyShapeV2(immutable || version.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag)
    val row = if (immutable) foodCheckHistoryCurrentRow(table, checkNotNull(version.afterRowId)) else {
        val size = checkNotNull(version.imageBytes)
        val offset = checkNotNull(version.imageOffset)
        val bytes = ByteArray(size)
        try {
            var copied = 0
            val first = (offset / RuntimeHistoryProfileV2.MAX_CHUNK_BYTES).toInt()
            val last = ((offset + size - 1L) / RuntimeHistoryProfileV2.MAX_CHUNK_BYTES).toInt()
            for (ordinal in first..last) {
                val chunk = foodCheckHistoryChunk(version.sequence, ordinal)
                try {
                    historyShapeV2(RuntimeHistoryCodecV2.chunkDigest(version.sequence, ordinal, chunk.bytes).value == chunk.digest)
                    val start = ordinal.toLong() * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES
                    val from = maxOf(start, offset)
                    val to = minOf(start + chunk.bytes.size, offset + size)
                    historyShapeV2(to > from && from - offset == copied.toLong())
                    chunk.bytes.copyInto(bytes, copied, (from - start).toInt(), (to - start).toInt())
                    copied += (to - from).toInt()
                } finally { chunk.bytes.fill(0) }
            }
            historyShapeV2(copied == size && sha256(bytes).value == version.afterDigest)
            RuntimeHistoryRowCodecV2.decode(bytes)
        } finally { bytes.fill(0) }
    }
    val view = RuntimeHistoryRowViewV2(row)
    return try {
        requireHistoryAfterRow(version, view, scopeKey)
        consume(view)
    } finally { view.clear() }
}

internal fun requireHistoryAfterRow(version: RuntimeHistoryRowVersionRowV2, row: RuntimeHistoryRowViewV2, scopeKey: String) {
    val key = row.key()
    try {
        historyShapeV2(row.table.tag == version.tableTag && row.rowId == version.afterRowId &&
            key.contentEquals(version.key) && row.digest().value == version.afterDigest && row.text("scope") == scopeKey)
    } finally { key.fill(0) }
}

/** One selected event commitment. Only the guarded writer can obtain this from a checkpoint. */
internal data class RuntimeHistorySelectedEventV2(
    val header: RuntimeHistoryEventHeaderV2,
    val digest: PayloadDigest,
    val encodedBytes: Long,
)

/** Recheck one selected body's exact mutation and chunk stream before exposing the capsule.
 * The callback may copy decoded values. Raw capsule and mutation buffers are loan-scoped. */
internal suspend fun <T> RoomRuntimeHistoryFrame.withSelectedHistoryBody(
    event: RuntimeHistorySelectedEventV2,
    authenticatedMutations: List<RuntimeHistoryRowVersionRowV2>? = null,
    consume: suspend (List<RuntimeHistoryRowVersionRowV2>, NativeHistoryOriginalIntentV2, RuntimeHistoryCapsule) -> T,
): T {
    val header = event.header
    val stream = RuntimeHistoryEventStreamV2(header)
    val capsule = RuntimeHistoryCapsule(header)
    val loaded = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    try {
        if (authenticatedMutations == null) {
            for (ordinal in 0 until header.changeCount) {
                currentCoroutineContext().ensureActive()
                val version = foodCheckHistoryVersion(header.sequence, ordinal)
                loaded += version
                stream.appendMutation(version)
            }
        } else {
            for (version in authenticatedMutations) stream.appendMutation(version)
        }
        for (ordinal in 0 until header.chunkCount) {
            currentCoroutineContext().ensureActive()
            val chunk = foodCheckHistoryChunk(header.sequence, ordinal)
            try {
                stream.appendChunk(chunk)
                capsule.append(chunk)
            } finally { chunk.bytes.fill(0) }
        }
        val commitment = stream.finish()
        historyShapeV2(commitment.digest == event.digest && commitment.encodedBytes == event.encodedBytes)
        return consume(authenticatedMutations ?: loaded, capsule.finish(), capsule)
    } finally {
        loaded.forEach { it.key.fill(0) }
        stream.clear()
        capsule.clear()
    }
}
