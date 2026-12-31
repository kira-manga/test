package com.ukkera.pos.recovery.store

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * Reads at most [maxBytes] bytes from [file] via a bounded stream loop (never reading more than
 * `maxBytes + 1` bytes), throwing [IOException] if the stream exceeds [maxBytes].
 */
internal fun readFileBytesBounded(file: File, maxBytes: Int): ByteArray {
    require(maxBytes >= 0) { "maxBytes must be non-negative ($maxBytes)" }
    file.inputStream().use { input ->
        val out = ByteArrayOutputStream(minOf(maxBytes, 8 * 1024))
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        val limit = maxBytes.toLong()
        while (true) {
            val maxToRead = minOf(buffer.size.toLong(), (limit - total) + 1L).toInt()
            val read = input.read(buffer, 0, maxToRead)
            if (read < 0) break
            total += read.toLong()
            if (total > limit) {
                throw IOException("File exceeds maximum allowed size ($maxBytes bytes)")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
