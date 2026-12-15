package com.ukkera.pos.database

import com.ukkera.pos.security.StorageBlobCodecV1

/**
 * Self-identifying, bit-for-bit deterministic LZ4 storage-blob codec (`commonMain`) delegating to
 * [StorageBlobCodecV1] for:
 * - Room v10 `journal_envelope` (`>= 4 KiB`, length-prefixed tag [JOURNAL_ENVELOPE_LZ4_TAG]),
 * - Room v10 `journal_fragment_v2.payload` (`>= 64 B`, self-delimiting `UKZ4` header),
 * - Room v10 `aggregate_state.payload` (`>= 64 B`, self-delimiting `UKZ4` header),
 * - Room v10 `runtime_history_chunk_v2.bytes` (`>= 64 B`, self-delimiting `UKZ4` header),
 * - Room v10 `runtime_history_state_node_v1.bytes` (`>= 64 B`, self-delimiting `UKZ4` header),
 * - Compacted history archive segments in [MasterHistoryCompactionExecutorV1] (#727 / #728 / #693).
 */
internal object StorageBlobCompressionV1 {
    internal const val JOURNAL_ENVELOPE_LZ4_TAG: String = "ukkera.journal/lz4/v1"
    internal const val JOURNAL_ENVELOPE_LZ4_MIN_BYTES: Int = 4_096

    internal fun isCompressed(stored: ByteArray): Boolean = StorageBlobCodecV1.isCompressed(stored)

    internal fun encodeIfSmaller(plain: ByteArray, minInputBytes: Int = 64): ByteArray =
        StorageBlobCodecV1.encodeIfSmaller(plain, minInputBytes)

    internal fun decode(
        stored: ByteArray,
        maxOutputBytes: Int,
        expectedLength: Int? = null,
    ): ByteArray = try {
        StorageBlobCodecV1.decode(stored, maxOutputBytes, expectedLength)
    } catch (_: IllegalStateException) {
        stockSqlUnavailableV2()
    }

    internal fun decodeHistoryChunk(
        stored: ByteArray,
        maxOutputBytes: Int = RuntimeHistoryProfileV2.MAX_CHUNK_BYTES,
    ): ByteArray {
        if (!isCompressed(stored)) return stored
        return try {
            StorageBlobCodecV1.decode(stored, maxOutputBytes)
        } catch (_: IllegalStateException) {
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        } catch (_: IllegalArgumentException) {
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
    }

    internal fun decodeHistoryAggregate(
        stored: ByteArray,
        maxOutputBytes: Int = MAX_STORED_BYTES,
    ): ByteArray {
        if (!isCompressed(stored)) return stored
        return try {
            StorageBlobCodecV1.decode(stored, maxOutputBytes)
        } catch (_: IllegalStateException) {
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        } catch (_: IllegalArgumentException) {
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
    }

    internal fun decodeStateTreeNode(
        stored: ByteArray,
        maxOutputBytes: Int,
    ): ByteArray {
        if (!isCompressed(stored)) return stored
        return try {
            StorageBlobCodecV1.decode(stored, maxOutputBytes)
        } catch (_: IllegalStateException) {
            throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.CORRUPT_NODE)
        } catch (_: IllegalArgumentException) {
            throw RuntimeStateTreeRejectedV1(RuntimeStateTreeFailureV1.CORRUPT_NODE)
        }
    }
}
