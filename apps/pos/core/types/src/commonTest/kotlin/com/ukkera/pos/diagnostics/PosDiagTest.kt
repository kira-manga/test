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

    @Test
    fun deliveryValidatorRejectsProxyHtmlErrorWrappedAsHttp200AndRetainsBatch() {
        // Real-world Oblien 502 regression: proxy returns HTTP 200 + text/html + X-Oblien-Error-Status: 502.
        assertEquals(
            -502,
            PosDiagDeliveryValidator.validate(
                statusCode = 200,
                contentType = "text/html; charset=utf-8",
                proxyErrorStatusHeader = "502",
                bodyText = "<!DOCTYPE html><title>502 - Bad Gateway</title>",
            ),
        )
        // Also reject HTTP 200 HTML even without proxy error header, and JSON without "ok":true.
        assertEquals(
            -502,
            PosDiagDeliveryValidator.validate(
                statusCode = 200,
                contentType = "text/html",
                proxyErrorStatusHeader = null,
                bodyText = "<html>ok</html>",
            ),
        )
        assertEquals(
            -502,
            PosDiagDeliveryValidator.validate(
                statusCode = 200,
                contentType = "application/json",
                proxyErrorStatusHeader = null,
                bodyText = "{\"ok\":false,\"error\":\"bad\"}",
            ),
        )
        // Reject nested "ok":true inside a string value or stringified "ok":"true".
        assertEquals(
            -502,
            PosDiagDeliveryValidator.validate(
                statusCode = 200,
                contentType = "application/json",
                proxyErrorStatusHeader = null,
                bodyText = "{\"error\":\"upstream returned {\\\"ok\\\":true}\"}",
            ),
        )
        assertEquals(
            -502,
            PosDiagDeliveryValidator.validate(
                statusCode = 200,
                contentType = "application/json",
                proxyErrorStatusHeader = null,
                bodyText = "{\"ok\":\"true\"}",
            ),
        )
        // Valid 202 JSON {"ok":true} is accepted.
        assertEquals(
            202,
            PosDiagDeliveryValidator.validate(
                statusCode = 202,
                contentType = "application/json; charset=utf-8",
                proxyErrorStatusHeader = null,
                bodyText = "{\"ok\": true, \"accepted\": 3}",
            ),
        )

        // End-to-end ring-buffer test: rejected proxy 200 retains batch for retry!
        var proxyBroken = true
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
            testTransport = PosDiagTransport { _, _, _ ->
                if (proxyBroken) {
                    PosDiagDeliveryValidator.validate(
                        statusCode = 200,
                        contentType = "text/html; charset=utf-8",
                        proxyErrorStatusHeader = "502",
                        bodyText = "<!DOCTYPE html><title>502 - Bad Gateway</title>",
                    )
                } else {
                    PosDiagDeliveryValidator.validate(
                        statusCode = 202,
                        contentType = "application/json",
                        proxyErrorStatusHeader = null,
                        bodyText = "{\"ok\":true}",
                    )
                }
            },
        )
        PosDiag.info("TestComp", "proxy_502_event", "must survive 200-wrapped 502")
        assertEquals(0, PosDiag.flushBlockingForTest())
        assertEquals(1, PosDiag.bufferedCount(), "Batch must NOT be dropped on HTTP 200 HTML proxy error")

        proxyBroken = false
        assertEquals(1, PosDiag.flushBlockingForTest())
        assertEquals(0, PosDiag.bufferedCount())
    }

    @Test
    fun errorBurstWhileShippingInFlightDoesNotFloodAsyncFlushTriggers() {
        var postCalls = 0
        var injectedBurst = false
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-dev",
                sessionId = "test-burst",
                appVersion = "test-1.0",
                platform = "JVM",
                maxBatchSize = 50,
                maxBufferSize = 500,
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, _ ->
                postCalls++
                if (!injectedBurst) {
                    injectedBurst = true
                    repeat(80) { idx ->
                        PosDiag.error("BurstComp", "err_$idx", "burst failure #$idx")
                    }
                }
                202
            },
        )
        // Seed one non-error event so no background flush runs before flushBlockingForTest().
        PosDiag.info("BurstComp", "seed", "seed event")
        assertEquals(1, PosDiag.flushBlockingForTest())
        // All 80 ERROR events recorded while shippingInFlight == true stayed coalesced in the ring.
        assertEquals(80, PosDiag.bufferedCount())
        assertEquals(50, PosDiag.flushBlockingForTest())
        assertEquals(30, PosDiag.flushBlockingForTest())
        assertEquals(0, PosDiag.bufferedCount())
        assertEquals(3, postCalls)
    }
}
