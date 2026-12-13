package com.ukkera.pos.app.gateway

import com.ukkera.pos.types.OperationId

/**
 * Compact binary codec for AES-GCM-encrypted sealed client-intent archive segments (`seg-<16hex>.v2.enc`).
 *
 * Packing batches of acknowledged non-documentary intents into immutable hash-chained segments
 * keeps loose files in `archive/` bounded (`<= CLIENT_ARCHIVE_SEGMENT_TRIGGER`), eliminates
 * `O(N^2)` directory/digest scans and per-file reopen JSON parsing, and removes the `4,096` (iOS)
 * and `65,536` (Desktop/Android) archive ceilings without weakening cryptographic custody.
 */
internal object ClientArchiveSegmentCodecV2 {
    const val SEGMENT_TRIGGER_COUNT: Int = 256
    const val MAX_SEGMENT_PLAIN_BYTES: Int = 1_048_576
    const val SEGMENT_PREFIX: String = "seg-"
    const val SEGMENT_SUFFIX: String = ".v2.enc"
    private const val MAGIC: Int = 0x55435332 // "UCS2"
    private const val OP_ID_BYTES: Int = 36
    private const val INDEX_ENTRY_BYTES: Int = OP_ID_BYTES + 8 // 36B opId + 4B offset + 4B length

    fun segmentName(index: Long): String {
        check(index >= 1L)
        return SEGMENT_PREFIX + index.toString(16).padStart(16, '0') + SEGMENT_SUFFIX
    }

    fun isSegmentName(name: String): Boolean = parseSegmentIndex(name) != null

    fun parseSegmentIndex(name: String): Long? {
        if (name.length != SEGMENT_PREFIX.length + 16 + SEGMENT_SUFFIX.length) return null
        if (!name.startsWith(SEGMENT_PREFIX) || !name.endsWith(SEGMENT_SUFFIX)) return null
        val hex = name.substring(SEGMENT_PREFIX.length, SEGMENT_PREFIX.length + 16)
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' }) return null
        val parsed = hex.toLongOrNull(16) ?: return null
        return parsed.takeIf { it >= 1L }
    }

    data class SegmentIndex(
        val segmentIndex: Long,
        val previousSegmentDigest: String?,
        val operationIds: List<OperationId>,
    )

    fun encode(
        segmentIndex: Long,
        previousSegmentDigest: String?,
        entries: List<Pair<OperationId, ByteArray>>,
    ): ByteArray {
        check(segmentIndex >= 1L && entries.isNotEmpty() && entries.size <= SEGMENT_TRIGGER_COUNT)
        val prevBytes = if (previousSegmentDigest == null) {
            check(segmentIndex == 1L)
            ByteArray(0)
        } else {
            check(segmentIndex > 1L)
            decodeSegmentHex32(previousSegmentDigest)
        }
        val sorted = entries.sortedBy { it.first.value }
        var payloadBytes = 0
        for (i in sorted.indices) {
            val (opId, body) = sorted[i]
            check(opId.value.length == OP_ID_BYTES && body.size in 1..MAX_CLIENT_ENTRY_BYTES)
            if (i > 0) check(sorted[i - 1].first.value < opId.value)
            payloadBytes += body.size
            check(payloadBytes <= MAX_SEGMENT_PLAIN_BYTES)
        }
        val headerBytes = 4 + 8 + 1 + prevBytes.size + 4 + sorted.size * INDEX_ENTRY_BYTES
        val totalBytes = headerBytes + payloadBytes
        check(totalBytes <= MAX_SEGMENT_PLAIN_BYTES)
        val out = ByteArray(totalBytes)
        var pos = 0
        fun putInt(v: Int) {
            out[pos++] = (v ushr 24).toByte()
            out[pos++] = (v ushr 16).toByte()
            out[pos++] = (v ushr 8).toByte()
            out[pos++] = v.toByte()
        }
        fun putLong(v: Long) {
            putInt((v ushr 32).toInt())
            putInt(v.toInt())
        }
        putInt(MAGIC)
        putLong(segmentIndex)
        out[pos++] = if (previousSegmentDigest == null) 0 else 1
        if (prevBytes.isNotEmpty()) {
            prevBytes.copyInto(out, pos)
            pos += prevBytes.size
        }
        putInt(sorted.size)
        var bodyOffset = headerBytes
        for ((opId, body) in sorted) {
            val idBytes = opId.value.encodeToByteArray(throwOnInvalidSequence = true)
            check(idBytes.size == OP_ID_BYTES)
            idBytes.copyInto(out, pos)
            pos += OP_ID_BYTES
            putInt(bodyOffset)
            putInt(body.size)
            bodyOffset += body.size
        }
        check(pos == headerBytes)
        for ((_, body) in sorted) {
            body.copyInto(out, pos)
            pos += body.size
        }
        check(pos == totalBytes)
        return out
    }

    fun readIndex(bytes: ByteArray, expectedSegmentIndex: Long? = null): SegmentIndex {
        val parsed = parseHeader(bytes, expectedSegmentIndex)
        return SegmentIndex(parsed.segmentIndex, parsed.previousSegmentDigest, parsed.operationIds)
    }

    fun extractEntry(bytes: ByteArray, operationId: OperationId, expectedSegmentIndex: Long? = null): ByteArray? {
        val parsed = parseHeader(bytes, expectedSegmentIndex)
        var lo = 0
        var hi = parsed.operationIds.size - 1
        val target = operationId.value
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val cmp = parsed.operationIds[mid].value.compareTo(target)
            when {
                cmp < 0 -> lo = mid + 1
                cmp > 0 -> hi = mid - 1
                else -> return bytes.copyOfRange(parsed.offsets[mid], parsed.offsets[mid] + parsed.lengths[mid])
            }
        }
        return null
    }

    private class ParsedHeader(
        val segmentIndex: Long,
        val previousSegmentDigest: String?,
        val operationIds: List<OperationId>,
        val offsets: IntArray,
        val lengths: IntArray,
    )

    private fun parseHeader(bytes: ByteArray, expectedSegmentIndex: Long?): ParsedHeader {
        check(bytes.size in 17..MAX_SEGMENT_PLAIN_BYTES)
        var pos = 0
        fun readInt(): Int {
            check(pos + 4 <= bytes.size)
            val v = ((bytes[pos].toInt() and 0xff) shl 24) or
                ((bytes[pos + 1].toInt() and 0xff) shl 16) or
                ((bytes[pos + 2].toInt() and 0xff) shl 8) or
                (bytes[pos + 3].toInt() and 0xff)
            pos += 4
            return v
        }
        fun readLong(): Long {
            val hi = readInt().toLong() shl 32
            val lo = readInt().toLong() and 0xffffffffL
            return hi or lo
        }
        check(readInt() == MAGIC)
        val segmentIndex = readLong()
        check(segmentIndex >= 1L)
        if (expectedSegmentIndex != null) check(segmentIndex == expectedSegmentIndex)
        val hasPrev = bytes[pos++].toInt() and 0xff
        val prevDigest = when (hasPrev) {
            0 -> { check(segmentIndex == 1L); null }
            1 -> {
                check(segmentIndex > 1L && pos + 32 <= bytes.size)
                val hex = encodeSegmentHex(bytes, pos, 32)
                pos += 32
                hex
            }
            else -> error("client.journal.segment-format")
        }
        val count = readInt()
        check(count in 1..SEGMENT_TRIGGER_COUNT)
        val headerEnd = pos + count * INDEX_ENTRY_BYTES
        check(headerEnd <= bytes.size)
        val ids = ArrayList<OperationId>(count)
        val offsets = IntArray(count)
        val lengths = IntArray(count)
        var expectedOffset = headerEnd
        for (i in 0 until count) {
            val opId = OperationId(bytes.decodeToString(pos, pos + OP_ID_BYTES, throwOnInvalidSequence = true))
            pos += OP_ID_BYTES
            if (i > 0) check(ids[i - 1].value < opId.value)
            val offset = readInt()
            val length = readInt()
            check(offset == expectedOffset && length in 1..MAX_CLIENT_ENTRY_BYTES && offset + length <= bytes.size)
            ids += opId
            offsets[i] = offset
            lengths[i] = length
            expectedOffset = offset + length
        }
        check(expectedOffset == bytes.size)
        return ParsedHeader(segmentIndex, prevDigest, ids, offsets, lengths)
    }

    private fun decodeSegmentHex32(hex: String): ByteArray {
        check(hex.length == 64)
        val out = ByteArray(32)
        for (i in 0 until 32) {
            val hi = hexDigit(hex[i * 2])
            val lo = hexDigit(hex[i * 2 + 1])
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        else -> error("client.journal.segment-hex")
    }

    private fun encodeSegmentHex(bytes: ByteArray, offset: Int, length: Int): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(length * 2)
        for (i in 0 until length) {
            val v = bytes[offset + i].toInt() and 0xff
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0f]
        }
        return out.concatToString()
    }
}
