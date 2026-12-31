package com.ukkera.pos.diagnostics

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Wave15PosDiagFatalSyncTest {
    @Test
    fun fatalWritesSynchronouslyToRollingFileWithoutAsyncFlush() {
        val tempDir = Files.createTempDirectory("ukkera-pos-diag-fatal-sync").toFile()
        val prevProp = System.getProperty("ukkera.pos.diag.logDir")
        try {
            System.setProperty("ukkera.pos.diag.logDir", tempDir.absolutePath)
            PosDiag.resetForTest(
                testConfig = PosDiagConfig(
                    endpoint = "https://example.invalid/pos-logs/v1/ingest",
                    ingestToken = "",
                    deviceId = "win-fatal-sync",
                    sessionId = "s-fatal-sync",
                    appVersion = "1.0",
                    role = "windows-master-service",
                    platform = "WINDOWS",
                    localConsoleEnabled = true,
                    remoteShippingEnabled = false,
                ),
                testTransport = PosDiagTransport { _, _, _ -> -502 },
            )

            PosDiag.fatal(
                component = "native.owner",
                event = "process_exclusion",
                message = "Native process exclusion requested: reason=NATIVE_CLOSURE_UNKNOWN",
                fields = mapOf("reason" to "NATIVE_CLOSURE_UNKNOWN", "pin" to "9876"),
            )

            // Intentionally do NOT call PosDiagJvmRollingFileSink.flushForTest(): FATAL must be
            // written, flushed, and fsynced synchronously on the calling thread before returning.
            val logFile = PosDiagJvmRollingFileSink.resolveLogFile("windows-master-service")
            assertNotNull(logFile)
            assertTrue(logFile.exists(), "Expected synchronous fatal log file at ${logFile.absolutePath}")
            val text = logFile.readText()
            assertTrue(text.contains("[UkkeraPOS][FATAL][native.owner.process_exclusion]"))
            assertTrue(text.contains("NATIVE_CLOSURE_UNKNOWN"))
            assertFalse(text.contains("9876"), "PIN leaked into fatal rolling log file")
            assertTrue(text.contains("[REDACTED]"))
        } finally {
            PosDiagJvmRollingFileSink.flushForTest()
            if (prevProp == null) System.clearProperty("ukkera.pos.diag.logDir")
            else System.setProperty("ukkera.pos.diag.logDir", prevProp)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun fatalRedactsSecretsInRollingFileAndJsonEnvelope() {
        val tempDir = Files.createTempDirectory("ukkera-pos-diag-fatal-redact").toFile()
        val prevProp = System.getProperty("ukkera.pos.diag.logDir")
        val shipped = mutableListOf<String>()
        try {
            System.setProperty("ukkera.pos.diag.logDir", tempDir.absolutePath)
            PosDiag.resetForTest(
                testConfig = PosDiagConfig(
                    endpoint = "https://example.invalid/pos-logs/v1/ingest",
                    ingestToken = "test-token",
                    deviceId = "linux-fatal-redact",
                    sessionId = "s-fatal-redact",
                    appVersion = "1.0",
                    role = "linux-master",
                    platform = "LINUX",
                    localConsoleEnabled = true,
                    remoteShippingEnabled = true,
                ),
                testTransport = PosDiagTransport { _, _, bytes ->
                    shipped += bytes.decodeToString()
                    202
                },
            )

            PosDiag.fatal(
                component = "native.database",
                event = "fatal",
                message = "Fault with password=SuperSecretPassword42 and Bearer AbCdEfGh1234567890",
                fields = mapOf(
                    "token" to "tok_secret_fatal_999",
                    "headSecret" to "HeadSecretValue88",
                    "pin" to "4321",
                    "phase" to "ROOM_CLOSE",
                ),
            )

            val logFile = PosDiagJvmRollingFileSink.resolveLogFile("linux-master")
            assertNotNull(logFile)
            assertTrue(logFile.exists())
            val diskText = logFile.readText()
            assertTrue(diskText.contains("[UkkeraPOS][FATAL][native.database.fatal]"))
            assertTrue(diskText.contains("ROOM_CLOSE"))
            assertFalse(diskText.contains("SuperSecretPassword42"))
            assertFalse(diskText.contains("AbCdEfGh1234567890"))
            assertFalse(diskText.contains("tok_secret_fatal_999"))
            assertFalse(diskText.contains("HeadSecretValue88"))
            assertFalse(diskText.contains("4321"))
            assertTrue(diskText.contains("[REDACTED]"))

            // Flush ring buffer synchronously (if async shipper hasn't already drained it)
            PosDiag.flushBlockingForTest()
            // Wait briefly if async immediate flush is in flight
            val deadline = System.nanoTime() + 2_000_000_000L
            while (shipped.isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(10)
            }
            assertEquals(1, shipped.size)
            val payload = shipped.single()
            assertTrue(payload.contains("\"level\":\"FATAL\""), "PosDiagEvent JSON must serialize FATAL cleanly")
            assertFalse(payload.contains("SuperSecretPassword42"))
            assertFalse(payload.contains("AbCdEfGh1234567890"))
            assertFalse(payload.contains("tok_secret_fatal_999"))
            assertFalse(payload.contains("HeadSecretValue88"))
            assertFalse(payload.contains("4321"))
            assertTrue(payload.contains("[REDACTED]"))
        } finally {
            PosDiagJvmRollingFileSink.flushForTest()
            if (prevProp == null) System.clearProperty("ukkera.pos.diag.logDir")
            else System.setProperty("ukkera.pos.diag.logDir", prevProp)
            tempDir.deleteRecursively()
        }
    }
}
