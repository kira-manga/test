package com.ukkera.pos.diagnostics

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PosDiagEventIdAndRetryDedupeTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun testConfig(maxBatchSize: Int = 5, maxBufferSize: Int = 20): PosDiagConfig = PosDiagConfig(
        endpoint = "https://example.invalid/pos-logs/v1/ingest",
        ingestToken = "test-token",
        deviceId = "test-dev",
        sessionId = "sess-w11",
        appVersion = "test-1.0",
        platform = "JVM",
        maxBatchSize = maxBatchSize,
        maxBufferSize = maxBufferSize,
        localConsoleEnabled = false,
        remoteShippingEnabled = true,
    )

    @Test
    fun eventsReceiveUniqueMonotonicEventIdsAndDoNotRequeueAfterHttp2xx() {
        val shipped = mutableListOf<PosDiagBatchEnvelope>()
        PosDiag.resetForTest(
            testConfig = testConfig(),
            testTransport = PosDiagTransport { _, _, bytes ->
                shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                202
            },
        )
        PosDiag.info("TestComp", "first")
        PosDiag.info("TestComp", "second")
        PosDiag.warn("TestComp", "third")

        assertEquals(3, PosDiag.flushBlockingForTest())
        assertEquals(0, PosDiag.bufferedCount())
        assertEquals(0, PosDiag.flushBlockingForTest(), "Accepted batch must never be re-sent")
        assertEquals(1, shipped.size)

        val events = shipped.single().events
        assertEquals(listOf("sess-w11-1", "sess-w11-2", "sess-w11-3"), events.map { it.eventId })
        assertTrue(events.all { !it.retried })
        assertNotEquals(events[0].eventId, events[1].eventId)
    }

    @Test
    fun failedBatchRetriesWithSameEventIdMarkedRetriedAndCapsAtTwoRetries() {
        val attempts = mutableListOf<PosDiagBatchEnvelope>()
        var responseStatus = -1
        PosDiag.resetForTest(
            testConfig = testConfig(),
            testTransport = PosDiagTransport { _, _, bytes ->
                attempts += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                responseStatus
            },
        )
        PosDiag.info("TestComp", "retry_ev", "transient error")
        assertEquals(1, PosDiag.bufferedCount())

        // Attempt 1 (initial) fails -> requeued with retried=true, retryCount=1
        assertEquals(0, PosDiag.flushBlockingForTest())
        assertEquals(1, PosDiag.bufferedCount())
        assertFalse(attempts[0].events.single().retried)
        assertEquals("sess-w11-1", attempts[0].events.single().eventId)

        // Attempt 2 (retry #1) fails -> requeued with same eventId, retried=true, retryCount=2
        assertEquals(0, PosDiag.flushBlockingForTest())
        assertEquals(1, PosDiag.bufferedCount())
        assertTrue(attempts[1].events.single().retried)
        assertEquals("sess-w11-1", attempts[1].events.single().eventId)

        // Attempt 3 (retry #2, final) fails -> dropped cleanly instead of looping forever
        assertEquals(0, PosDiag.flushBlockingForTest())
        assertEquals(0, PosDiag.bufferedCount(), "Batch must be dropped after MAX_BATCH_RETRIES=2")
        assertTrue(attempts[2].events.single().retried)
        assertEquals("sess-w11-1", attempts[2].events.single().eventId)
    }

    @Test
    fun failedBatchSucceedingOnSecondAttemptDoesNotDuplicateAfterAccept() {
        val attempts = mutableListOf<PosDiagBatchEnvelope>()
        var failOnce = true
        PosDiag.resetForTest(
            testConfig = testConfig(),
            testTransport = PosDiagTransport { _, _, bytes ->
                attempts += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                if (failOnce) {
                    failOnce = false
                    -502
                } else {
                    202
                }
            },
        )
        PosDiag.info("TestComp", "flaky_ev")
        assertEquals(0, PosDiag.flushBlockingForTest())
        assertEquals(1, PosDiag.flushBlockingForTest())
        assertEquals(0, PosDiag.bufferedCount())
        assertEquals(0, PosDiag.flushBlockingForTest())
        assertEquals(2, attempts.size)
        assertEquals(attempts[0].events.single().eventId, attempts[1].events.single().eventId)
        assertFalse(attempts[0].events.single().retried)
        assertTrue(attempts[1].events.single().retried)
    }
}
