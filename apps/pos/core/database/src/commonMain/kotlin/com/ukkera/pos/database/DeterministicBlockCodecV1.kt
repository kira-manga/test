package com.ukkera.pos.database

import com.ukkera.pos.security.StorageBlobCodecV1

/** Thin delegation wrapper over [StorageBlobCodecV1] in `:core:security` (#693 / #728). */
internal object DeterministicBlockCodecV1 {
    internal fun compress(input: ByteArray): ByteArray = StorageBlobCodecV1.compressBlock(input)

    internal fun decompress(input: ByteArray, expectedLength: Int, maxOutputBytes: Int): ByteArray =
        try {
            StorageBlobCodecV1.decompressBlock(input, expectedLength, maxOutputBytes)
        } catch (_: IllegalStateException) {
            stockSqlUnavailableV2()
        }
}
