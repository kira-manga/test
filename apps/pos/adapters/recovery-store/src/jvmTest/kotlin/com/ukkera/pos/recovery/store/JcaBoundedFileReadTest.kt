package com.ukkera.pos.recovery.store

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class JcaBoundedFileReadTest {
    @Test
    fun readFileBytesBoundedEnforcesExactLimitAndRejectsOversizedFiles() {
        val dir = Files.createTempDirectory("ukkera-bounded-read-").toFile()
        try {
            val empty = File(dir, "empty.bin").apply { writeBytes(ByteArray(0)) }
            assertContentEquals(ByteArray(0), readFileBytesBounded(empty, 0))
            assertContentEquals(ByteArray(0), readFileBytesBounded(empty, 16))

            val exactPayload = ByteArray(16_384) { (it % 251).toByte() }
            val exact = File(dir, "exact.bin").apply { writeBytes(exactPayload) }
            assertContentEquals(exactPayload, readFileBytesBounded(exact, exactPayload.size))

            val oversized = File(dir, "oversized.bin").apply { writeBytes(ByteArray(16_385) { 7 }) }
            val failure = assertFailsWith<IOException> {
                readFileBytesBounded(oversized, 16_384)
            }
            assertTrue(failure.message.orEmpty().contains("16384"))

            val oneByte = File(dir, "one.bin").apply { writeBytes(byteArrayOf(42)) }
            assertFailsWith<IOException> {
                readFileBytesBounded(oneByte, 0)
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
