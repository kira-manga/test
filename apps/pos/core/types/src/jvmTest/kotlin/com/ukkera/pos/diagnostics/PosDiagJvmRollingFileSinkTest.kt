package com.ukkera.pos.diagnostics

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PosDiagJvmRollingFileSinkTest {
    @Test
    fun asyncErrorBurstCoalescesIntoBoundedBatchesInsteadOfFloodingExecutor() {
        val firstPostStarted = CountDownLatch(1)
        val allowFirstPostFinish = CountDownLatch(1)
        val postCount = AtomicInteger(0)
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "jvm-burst",
                sessionId = "s-burst",
                appVersion = "1.0",
                platform = "JVM",
                maxBatchSize = 50,
                maxBufferSize = 500,
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, _ ->
                if (postCount.incrementAndGet() == 1) {
                    firstPostStarted.countDown()
                    allowFirstPostFinish.await(5, TimeUnit.SECONDS)
                }
                202
            },
        )
        PosDiag.error("BurstComp", "first", "trigger async worker")
        assertTrue(firstPostStarted.await(5, TimeUnit.SECONDS), "First async post did not start")
        // Fire 100 ERROR events while the single async flush is in flight; flushQueued coalesces them.
        repeat(100) { idx ->
            PosDiag.error("BurstComp", "burst_$idx", "burst $idx")
        }
        allowFirstPostFinish.countDown()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (PosDiag.bufferedCount() > 0 && System.nanoTime() < deadline) {
            Thread.sleep(10)
        }
        assertEquals(0, PosDiag.bufferedCount())
        assertTrue(
            postCount.get() in 2..4,
            "101 ERROR events should coalesce into 3 batches (1 + 50 + 50), not 101 posts; got ${postCount.get()}",
        )
    }

    @Test
    fun emitsRedactedLinesToRoleSpecificRollingLogFile() {
        val tempDir = Files.createTempDirectory("ukkera-pos-diag-test").toFile()
        val prevProp = System.getProperty("ukkera.pos.diag.logDir")
        try {
            System.setProperty("ukkera.pos.diag.logDir", tempDir.absolutePath)
            PosDiag.resetForTest(
                testConfig = PosDiagConfig(
                    endpoint = "https://example.invalid/pos-logs/v1/ingest",
                    ingestToken = "test-token",
                    deviceId = "win-test",
                    sessionId = "s-test",
                    appVersion = "1.0",
                    role = "windows-master-service",
                    platform = "WINDOWS",
                    localConsoleEnabled = true,
                    remoteShippingEnabled = false,
                ),
                testTransport = PosDiagTransport { _, _, _ -> -502 },
            )
            PosDiag.warn(
                component = "LocalRpcSelfReg",
                event = "auth_test",
                message = "Testing local rolling file with password=TopSecretValue99",
                fields = mapOf("token" to "tok_secret_value", "device" to "dev-1"),
            )
            PosDiagJvmRollingFileSink.flushForTest()
            val logFile = PosDiagJvmRollingFileSink.resolveLogFile("windows-master-service")
            assertNotNull(logFile)
            assertTrue(logFile.exists(), "Expected rolling log file at ${logFile.absolutePath}")
            val text = logFile.readText()
            assertTrue(text.contains("[UkkeraPOS][WARN][LocalRpcSelfReg.auth_test]"))
            assertTrue(text.contains("dev-1"))
            assertFalse(text.contains("TopSecretValue99"), "Raw password leaked into rolling log file")
            assertFalse(text.contains("tok_secret_value"), "Raw token leaked into rolling log file")
            assertTrue(text.contains("[REDACTED]"))
        } finally {
            PosDiagJvmRollingFileSink.flushForTest()
            if (prevProp == null) System.clearProperty("ukkera.pos.diag.logDir")
            else System.setProperty("ukkera.pos.diag.logDir", prevProp)
            tempDir.deleteRecursively()
        }
    }
}
