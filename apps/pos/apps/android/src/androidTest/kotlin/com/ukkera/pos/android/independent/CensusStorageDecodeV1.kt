package com.ukkera.pos.android.independent

import com.ukkera.pos.security.StorageBlobCodecV1

internal object CensusStorageDecodeV1 {
    private const val LZ4_ENVELOPE_TAG = "ukkera.journal/lz4/v1"
    private const val MAX_ENVELOPE_BYTES = 4 * 1024 * 1024
    private const val MAX_PAYLOAD_BYTES = 4 * 1024 * 1024

    /**
     * Decodes a persisted `aggregate_state.payload` or `journal_fragment_v2.payload` blob if
     * stored with deterministic LZ4 (`UKZ4` header); legacy raw blobs pass through unchanged.
     */
    fun decodePayload(stored: ByteArray): ByteArray =
        if (StorageBlobCodecV1.isCompressed(stored)) {
            StorageBlobCodecV1.decode(stored, MAX_PAYLOAD_BYTES)
        } else {
            stored
        }

    /**
     * Unwraps a `ukkera.journal/lz4/v1` framed journal envelope into its canonical `ukkera.journal/v1`
     * bytes while leaving uncompressed `ukkera.journal/v1`, `ukkera.journal/native-original-v2`, and
     * `ukkera.journal/root/v2` envelopes untouched.
     */
    fun unwrapJournalEnvelope(envelope: ByteArray): ByteArray {
        val frames = tryUnframe(envelope) ?: return envelope
        if (frames.size != 3) return envelope
        val tag = frames[0].decodeToString()
        if (tag != LZ4_ENVELOPE_TAG) return envelope
        val rawLength = frames[1].decodeToString().toInt()
        require(rawLength in 1..MAX_ENVELOPE_BYTES && envelope.size < rawLength) {
            "Invalid LZ4 journal envelope length: raw=$rawLength stored=${envelope.size}"
        }
        return StorageBlobCodecV1.decompressBlock(frames[2], rawLength, MAX_ENVELOPE_BYTES)
    }

    private fun tryUnframe(bytes: ByteArray): List<ByteArray>? {
        if (bytes.size < 4) return null
        val count = readInt(bytes, 0)
        if (count !in 1..64) return null
        var at = 4
        val out = ArrayList<ByteArray>(count)
        repeat(count) {
            if (at + 4 > bytes.size) return null
            val len = readInt(bytes, at)
            at += 4
            if (len < 0 || len > bytes.size - at) return null
            out += bytes.copyOfRange(at, at + len)
            at += len
        }
        if (at != bytes.size) return null
        return out
    }

    private fun readInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
}
