package com.ukkera.pos.database

/**
 * Self-identifying, bit-for-bit deterministic LZ4 storage-blob codec (`commonMain`) for
 * large Room v10 `journal_envelope` (`>= 64 KiB`) records using explicit length-prefixed frame
 * tag [JOURNAL_ENVELOPE_LZ4_TAG] (`"ukkera.journal/lz4/v1"`), and for compacted history archive
 * segments in [MasterHistoryCompactionExecutorV1] (#693 Phase 1+2 / #717).
 *
 * Raw-storage compatibility boundaries (intentionally uncompressed on disk):
 * - `runtime_history_chunk_v2.bytes` stays uncompressed so `core/security`'s OS-isolated
 *   random-access `ImageSlice` (`substr(bytes, offset, len)`) reader verifies and slices physical
 *   history rows directly without trusting `core/database`.
 * - `journal_fragment_v2.payload` stays uncompressed so frozen independent Android census suites
 *   reading SQLite rows directly (`bytes.size == byteCount && sha256(bytes) == payloadHash`) see
 *   raw `ukkera.journal/frame/v2` streams without magic-prefix ambiguity on arbitrary byte slices.
 *
 * Wire layout for self-delimiting [encodeIfSmaller]/[decode] archive blobs:
 * - bytes `0..7`: 8-byte magic `"UKZ4\u0001\u0000\u0000\u0000"` (`0x55, 0x4B, 0x5A, 0x34, 0x01, 0x00, 0x00, 0x00`)
 * - bytes `8..11`: 4-byte big-endian unsigned uncompressed length (`1..maxOutputBytes`)
 * - bytes `12..end`: [DeterministicBlockCodecV1.compress] output
 *
 * Guarantees:
 * - Only stores compressed form when strictly smaller on disk, so SQLite BLOB size never exceeds
 *   the uncompressed column/frame bound.
 * - 100% backward-compatible with legacy uncompressed Room v10 rows (`"ukkera.journal/v1"`).
 * - Fail-closed on truncated header, invalid length, non-shrinking wrapper, corrupt LZ4 stream,
 *   trailing bytes, or length mismatch.
 */
internal object StorageBlobCompressionV1 {
    private val MAGIC = byteArrayOf(0x55, 0x4B, 0x5A, 0x34, 0x01, 0x00, 0x00, 0x00)
    private const val HEADER_BYTES = 12

    internal const val JOURNAL_ENVELOPE_LZ4_TAG: String = "ukkera.journal/lz4/v1"
    internal const val JOURNAL_ENVELOPE_LZ4_MIN_BYTES: Int = 65_536

    internal fun isCompressed(stored: ByteArray): Boolean {
        if (stored.size <= HEADER_BYTES) return false
        for (i in MAGIC.indices) {
            if (stored[i] != MAGIC[i]) return false
        }
        return true
    }

    /** Compresses [plain] with deterministic LZ4 if strictly smaller; otherwise returns [plain]. */
    internal fun encodeIfSmaller(plain: ByteArray, minInputBytes: Int = 64): ByteArray {
        if (plain.size < minInputBytes) return plain
        val compressed = DeterministicBlockCodecV1.compress(plain)
        val total = HEADER_BYTES + compressed.size
        if (total >= plain.size) {
            compressed.fill(0)
            return plain
        }
        val out = ByteArray(total)
        MAGIC.copyInto(out, 0)
        val rawLen = plain.size
        out[8] = (rawLen ushr 24).toByte()
        out[9] = (rawLen ushr 16).toByte()
        out[10] = (rawLen ushr 8).toByte()
        out[11] = rawLen.toByte()
        compressed.copyInto(out, HEADER_BYTES)
        compressed.fill(0)
        return out
    }

    /**
     * Decodes a potentially LZ4-compressed storage blob (such as self-delimiting archive blobs;
     * `journal_fragment_v2.payload` and `runtime_history_chunk_v2.bytes` remain raw on disk).
     * Legacy uncompressed blobs pass through unchanged. Throws [IllegalStateException] fail-closed
     * on any structural corruption or mismatch against [expectedLength].
     */
    internal fun decode(
        stored: ByteArray,
        maxOutputBytes: Int,
        expectedLength: Int? = null,
    ): ByteArray {
        // encodeIfSmaller only emits a wrapped blob strictly smaller than plain; when the caller
        // provides expectedLength and stored.size == expectedLength, the blob is unconditionally raw
        // even if its first bytes happen to equal MAGIC.
        if (expectedLength != null && stored.size == expectedLength) return stored
        if (!isCompressed(stored)) return stored
        val uncompressedLength = readUncompressedLength(stored)
        stockSqlRequireV2(uncompressedLength in 1..maxOutputBytes)
        if (expectedLength != null) stockSqlRequireV2(uncompressedLength == expectedLength)
        // encodeIfSmaller only emits a wrapped blob strictly smaller than plain.
        stockSqlRequireV2(stored.size < uncompressedLength)
        val body = stored.copyOfRange(HEADER_BYTES, stored.size)
        return try {
            DeterministicBlockCodecV1.decompress(body, uncompressedLength, maxOutputBytes)
        } finally {
            body.fill(0)
        }
    }

    /**
     * Decodes a potentially LZ4-compressed `runtime_history_chunk_v2.bytes` blob, throwing
     * [RuntimeHistoryFormatRejectedV2] fail-closed on any corruption so cold-reopen verifiers
     * classify tampered chunks identically to uncompressed corruption.
     */
    internal fun decodeHistoryChunk(
        stored: ByteArray,
        maxOutputBytes: Int = RuntimeHistoryProfileV2.MAX_CHUNK_BYTES,
    ): ByteArray {
        if (!isCompressed(stored)) return stored
        return try {
            decode(stored, maxOutputBytes)
        } catch (_: IllegalStateException) {
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        } catch (_: IllegalArgumentException) {
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
    }

    private fun readUncompressedLength(stored: ByteArray): Int =
        ((stored[8].toInt() and 0xFF) shl 24) or
            ((stored[9].toInt() and 0xFF) shl 16) or
            ((stored[10].toInt() and 0xFF) shl 8) or
            (stored[11].toInt() and 0xFF)
}
