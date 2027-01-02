package com.ukkera.pos.diagnostics

import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Wave 19A regression suite for synchronous pre-halt [PosDiag] fatal flushing, backoff bypass,
 * backlog bypass (>40 prior ring entries), unconditional local fsync emission, timeout bounding,
 * and priority-preserving overflow retention.
 */
class Wave19PosDiagFatalFlushTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun fatalAlwaysEmitsLocalFsyncFileEvenWhenLocalConsoleDisabled() {
        val tempDir = Files.createTempDirectory("ukkera-w19-fatal-local").toFile()
        val prevProp = System.getProperty("ukkera.pos.diag.logDir")
        try {
            System.setProperty("ukkera.pos.diag.logDir", tempDir.absolutePath)
            PosDiag.resetForTest(
                testConfig = PosDiagConfig(
                    endpoint = "https://example.invalid/pos-logs/v1/ingest",
                    ingestToken = "",
                    deviceId = "w19-dev",
                    sessionId = "w19-sess",
                    appVersion = "1.0",
                    role = "w19-silent-console",
                    platform = "LINUX",
                    localConsoleEnabled = false,
                    remoteShippingEnabled = false,
                ),
                testTransport = PosDiagTransport { _, _, _ -> -1 },
            )

            PosDiag.fatal(
                component = "native.owner",
                event = "pre_halt_silent",
                message = "Critical halt with password=SecretValue99",
                fields = mapOf("reason" to "TEST_FATAL", "token" to "tok_abc"),
            )

            val logFile = PosDiagJvmRollingFileSink.resolveLogFile("w19-silent-console")
            assertNotNull(logFile)
            assertTrue(logFile.exists(), "FATAL must always fsync local log file even when localConsoleEnabled=false")
            val text = logFile.readText()
            assertTrue(text.contains("[UkkeraPOS][FATAL][native.owner.pre_halt_silent]"))
            assertTrue(text.contains("TEST_FATAL"))
            assertFalse(text.contains("SecretValue99"))
            assertFalse(text.contains("tok_abc"))
            assertTrue(text.contains("[REDACTED]"))
        } finally {
            PosDiagJvmRollingFileSink.flushForTest()
            if (prevProp == null) System.clearProperty("ukkera.pos.diag.logDir")
            else System.setProperty("ukkera.pos.diag.logDir", prevProp)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun flushFatalBeforeHaltShipsDirectlyBypassingBackoffAndMoreThan40OlderRingItems() {
        val tempDir = Files.createTempDirectory("ukkera-w19-fatal-bypass").toFile()
        val prevProp = System.getProperty("ukkera.pos.diag.logDir")
        val failNormalTraffic = AtomicBoolean(true)
        val shipped = CopyOnWriteArrayList<PosDiagBatchEnvelope>()
        try {
            System.setProperty("ukkera.pos.diag.logDir", tempDir.absolutePath)
            PosDiag.resetForTest(
                testConfig = PosDiagConfig(
                    endpoint = "https://example.invalid/pos-logs/v1/ingest",
                    ingestToken = "w19-token",
                    deviceId = "w19-dev",
                    sessionId = "w19-bypass",
                    appVersion = "1.0",
                    role = "w19-bypass-role",
                    platform = "LINUX",
                    maxBatchSize = 40,
                    maxBufferSize = 200,
                    localConsoleEnabled = false,
                    remoteShippingEnabled = true,
                ),
                testTransport = PosDiagTransport { _, _, bytes ->
                    val env = json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                    if (failNormalTraffic.get()) {
                        -502
                    } else {
                        shipped += env
                        202
                    }
                },
            )

            // 1. Trigger active exponential backoff (nextAllowedShipMs > now).
            PosDiag.info("Backlog", "seed_fail", "triggers backoff")
            assertEquals(0, PosDiag.flushBlockingForTest())

            // 2. Queue >40 older INFO entries ahead of the fatal event (60 > maxBatchSize=40).
            repeat(60) { idx ->
                PosDiag.info("Backlog", "old_info_$idx", "older ring item #$idx")
            }
            assertTrue(PosDiag.bufferedCount() >= 60)

            // 3. Re-enable transport while backoff is STILL active; flushFatalBeforeHalt MUST
            //    bypass nextAllowedShipMs backoff AND bypass the 60 older ring items to ship FATAL directly!
            failNormalTraffic.set(false)
            val ok = PosDiag.flushFatalBeforeHalt(
                message = "Pre-halt fatal with Bearer SuperSecretBearerToken1234",
                component = "native.owner",
                event = "halt_70",
                fields = mapOf("code" to "70"),
                timeoutMs = 1_500L,
            )
            assertTrue(ok, "flushFatalBeforeHalt must succeed synchronously bypassing backoff & backlog")
            assertEquals(1, shipped.size, "Expected single direct FATAL batch envelope")
            val fatalEvent = shipped.single().events.single()
            assertEquals("FATAL", fatalEvent.level)
            assertEquals("halt_70", fatalEvent.event)
            assertFalse(fatalEvent.message.contains("SuperSecretBearerToken1234"))
            assertTrue(fatalEvent.message.contains("[REDACTED]"))

            // 4. PosDiag.fatal(..., flushSync = true) ALSO ships directly without duplicating in ring.
            shipped.clear()
            val countBefore = PosDiag.bufferedCount()
            PosDiag.fatal(
                component = "native.database",
                event = "unknown_frame",
                message = "Unknown frame exclusion",
                flushSync = true,
                flushTimeoutMs = 1_500L,
            )
            assertEquals(1, shipped.size)
            assertEquals("unknown_frame", shipped.single().events.single().event)
            assertEquals(countBefore, PosDiag.bufferedCount(), "Direct shipped FATAL must not duplicate into ring")
        } finally {
            PosDiagJvmRollingFileSink.flushForTest()
            if (prevProp == null) System.clearProperty("ukkera.pos.diag.logDir")
            else System.setProperty("ukkera.pos.diag.logDir", prevProp)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun flushFatalBeforeHaltEnforcesBoundedTimeoutOnStalledTransport() {
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "w19-token",
                deviceId = "w19-dev",
                sessionId = "w19-timeout",
                appVersion = "1.0",
                role = "w19-timeout-role",
                platform = "LINUX",
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, _ ->
                try {
                    Thread.sleep(5_000L)
                } catch (_: InterruptedException) {
                    // Cancelled cleanly by bounded timeout.
                }
                202
            },
        )
        val startMs = System.currentTimeMillis()
        val ok = PosDiag.flushFatalBeforeHalt(
            message = "Must time out quickly before halt",
            timeoutMs = 200L,
        )
        val elapsedMs = System.currentTimeMillis() - startMs
        assertFalse(ok, "Stalled transport must time out and return false")
        assertTrue(elapsedMs < 2_000L, "Bounded timeout must return well before 5s stall (elapsed=${elapsedMs}ms)")
    }

    @Test
    fun ringOverflowRetryPreservesErrorAndFatalOverInfoAndDebug() {
        val failNext = AtomicBoolean(true)
        val injectedOverflow = AtomicBoolean(false)
        val shipped = CopyOnWriteArrayList<PosDiagBatchEnvelope>()
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "w19-token",
                deviceId = "w19-dev",
                sessionId = "w19-prio",
                appVersion = "1.0",
                role = "w19-prio-role",
                platform = "LINUX",
                maxBatchSize = 5,
                maxBufferSize = 6,
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                if (failNext.get()) {
                    if (injectedOverflow.compareAndSet(false, true)) {
                        // Fill the entire ring (capacity 6) with INFO/DEBUG while the failed batch is in flight!
                        repeat(6) { idx ->
                            PosDiag.info("Noise", "noise_info_$idx", "filler #$idx")
                        }
                    }
                    -502
                } else {
                    shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                    202
                }
            },
        )

        // Seed a batch with 2 INFO + 1 ERROR + 1 FATAL (buffered without async drain by recording INFO first,
        // wait: ERROR triggers async flush if token is non-blank, so trigger deterministically via flushBlockingForTest).
        PosDiag.info("App", "low_1")
        PosDiag.debug("App", "low_2")
        PosDiag.error("App", "critical_err")
        PosDiag.fatal("App", "critical_fatal")
        // Wait briefly / drain the failing attempt so retry requeue runs with full noise ring.
        PosDiag.flushBlockingForTest()

        // Now allow transport to succeed and drain everything remaining in the ring.
        failNext.set(false)
        while (PosDiag.bufferedCount() > 0) {
            if (PosDiag.flushBlockingForTest() == 0) break
        }
        val allShippedEvents = shipped.flatMap { it.events }.map { it.event }
        assertTrue("critical_err" in allShippedEvents, "ERROR event must be preserved over INFO/DEBUG on retry overflow: $allShippedEvents")
        assertTrue("critical_fatal" in allShippedEvents, "FATAL event must be preserved over INFO/DEBUG on retry overflow: $allShippedEvents")
    }
}
