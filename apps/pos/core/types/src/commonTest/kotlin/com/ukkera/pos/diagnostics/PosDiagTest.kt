package com.ukkera.pos.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PosDiagTest {
    @Test
    fun redactorScrubsAllSecretKeysAndInlinePatterns() {
        val redacted = PosDiagRedactor.redactFields(
            mapOf(
                "password" to "SuperSecretPass!",
                "headSecret" to "HeadPass123",
                "pin" to "4829",
                "authToken" to "tok_abc123456789",
                "privateKey" to "raw-key-bytes",
                "component" to "LocalSetupCoordinator",
                "stage" to "TARGET_KEY_READY",
            ),
        )
        assertEquals("[REDACTED]", redacted["password"])
        assertEquals("[REDACTED]", redacted["headSecret"])
        assertEquals("[REDACTED]", redacted["pin"])
        assertEquals("[REDACTED]", redacted["authToken"])
        assertEquals("[REDACTED]", redacted["privateKey"])
        assertEquals("LocalSetupCoordinator", redacted["component"])
        assertEquals("TARGET_KEY_READY", redacted["stage"])

        val msg = PosDiagRedactor.redactText(
            "Failed auth with Bearer AbCdEfGh1234567890 and password=MySecret99 and -----BEGIN EC PRIVATE KEY-----\nabc\n-----END EC PRIVATE KEY-----",
        )
        assertFalse(msg.contains("AbCdEfGh1234567890"))
        assertFalse(msg.contains("MySecret99"))
        assertFalse(msg.contains("BEGIN EC PRIVATE KEY"))
        assertTrue(msg.contains("[REDACTED]"))
    }

    @Test
    fun ringBufferBatchesAndRetriesWhenOffline() {
        var failNext = true
        val payloads = mutableListOf<String>()
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-dev",
                sessionId = "test-sess",
                appVersion = "test-1.0",
                platform = "JVM",
                maxBatchSize = 5,
                maxBufferSize = 10,
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                if (failNext) {
                    -1
                } else {
                    payloads += bytes.decodeToString()
                    202
                }
            },
        )
        PosDiag.info("TestComp", "ev1", "hello", mapOf("password" to "hidden123", "ok" to "yes"))
        PosDiag.warn("TestComp", "ev2", "warn msg")
        assertEquals(2, PosDiag.bufferedCount())

        // Offline failure preserves events in buffer for retry
        assertEquals(0, PosDiag.flushBlockingForTest())
        assertEquals(2, PosDiag.bufferedCount())

        // Recovery ships batch with secrets redacted
        failNext = false
        assertEquals(2, PosDiag.flushBlockingForTest())
        assertEquals(0, PosDiag.bufferedCount())
        assertEquals(1, payloads.size)
        assertFalse(payloads.single().contains("hidden123"))
        assertTrue(payloads.single().contains("[REDACTED]"))
        assertTrue(payloads.single().contains("ev1"))
        assertTrue(payloads.single().contains("ev2"))
    }

    @Test
    fun defaultConfigAndLocalConsoleEmitSafelyWithPercentCharacters() {
        val defaults = posDiagLoadDefaultConfig()
        assertTrue(defaults.platform.isNotBlank())
        assertTrue(defaults.deviceId.isNotBlank())
        PosDiag.resetForTest(
            testConfig = defaults.copy(
                ingestToken = "",
                localConsoleEnabled = true,
                remoteShippingEnabled = false,
            ),
            testTransport = PosDiagTransport { _, _, _ -> 202 },
        )
        PosDiag.info("PosDiagTest", "percent_format_safety", "100% %@ %s %n safe", mapOf("rate" to "50%"))
        assertEquals(0, PosDiag.bufferedCount())
        PosDiag.resetForTest(
            testConfig = defaults.copy(
                ingestToken = "test-token",
                localConsoleEnabled = true,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, _ -> 202 },
        )
        PosDiag.info("PosDiagTest", "percent_format_buffered", "100% %@ %s %n safe", mapOf("rate" to "50%"))
        assertEquals(1, PosDiag.bufferedCount())
    }
}
