package com.ukkera.pos.security

import com.ukkera.pos.diagnostics.PosActionTrace
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Wave11Track1SecurityDiagnosticsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun windowsClientJournalCngAliasRoundTripIsBijectiveSlashFreeAndCompact() {
        val uuid1 = "11111111-2222-4333-8444-555555555555"
        val uuid2 = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val seq = "0000000000000042"
        val sha256 = "0123456789abcdef".repeat(4)

        val pairedHeadAliases = listOf(
            "com.ukkera.pos.paired-device-credential-journal-head.v1/$uuid1/$uuid2/$seq/$sha256",
            "com.ukkera.pos.paired-device-actor-allocation-head.v1/$uuid1/$uuid2/$seq/$sha256",
            "com.ukkera.pos.paired-device-actor-intent-journal-head.v1/$uuid1/$uuid2/$seq/$sha256",
            "com.ukkera.pos.desktop-master.client-journal-head.v1/$uuid1/$uuid2/$seq/$sha256",
            "com.ukkera.pos.desktop-master.client-journal-head.training.v1/$uuid1/$uuid2/$seq/$sha256",
            "com.ukkera.pos.desktop-master.employee-intent-journal-head.v1/$uuid1/$uuid2/$seq/$sha256",
            "com.ukkera.pos.desktop-master.employee-intent-journal-head.training.v1/$uuid1/$uuid2/$seq/$sha256",
        )
        val otherAliases = listOf(
            "com.ukkera.pos.paired-device-credential-journal.v1/$uuid1/$uuid2",
            "com.ukkera.pos.paired-device-actor-allocation.v1/$uuid1/$uuid2",
            "com.ukkera.pos.paired-device-actor-intent-journal.v1/$uuid1/$uuid2",
            "com.ukkera.pos.paired-device-credential-journal-head.training.slot1.v1/$uuid1/$uuid2/$seq/$sha256",
            "ukkera.rv.v1/0123456789abcdef/$uuid1/$uuid2",
            "ukkera.rvh.v1/0123456789abcdef/$uuid1/$uuid2/$seq/$sha256",
            "custom.probe.key/$uuid1/$uuid2",
        )
        val allowedChars = Regex("^[a-zA-Z0-9._:-]+$")
        val encodedAll = mutableSetOf<String>()

        for (alias in pairedHeadAliases) {
            val cng = WindowsClientJournalKeyStore.toCngKeyName(alias)
            assertFalse('/' in cng, "CNG key name must never contain '/': $cng")
            assertFalse('\\' in cng, "CNG key name must never contain '\\': $cng")
            assertTrue(allowedChars.matches(cng), "CNG key name contains disallowed chars: $cng")
            assertTrue(cng.length <= 192, "Paired head CNG key length ${cng.length} exceeded 192: $cng")
            assertEquals(alias, WindowsClientJournalKeyStore.fromCngKeyName(cng))
            assertTrue(encodedAll.add(cng), "Collision detected for $alias")
        }
        for (alias in otherAliases) {
            val cng = WindowsClientJournalKeyStore.toCngKeyName(alias)
            assertFalse('/' in cng)
            assertFalse('\\' in cng)
            assertTrue(allowedChars.matches(cng))
            assertTrue(cng.length <= 220, "Alias length ${cng.length} exceeded 220: $cng")
            assertEquals(alias, WindowsClientJournalKeyStore.fromCngKeyName(cng))
            assertTrue(encodedAll.add(cng), "Collision detected for $alias")
        }

        // Invalid raw aliases fail closed
        assertFailsWith<IllegalArgumentException> { WindowsClientJournalKeyStore.toCngKeyName("") }
        assertFailsWith<IllegalArgumentException> { WindowsClientJournalKeyStore.toCngKeyName("bad:colon/key") }
        assertFailsWith<IllegalArgumentException> { WindowsClientJournalKeyStore.toCngKeyName("bad\\slash") }
        assertFailsWith<IllegalArgumentException> { WindowsClientJournalKeyStore.toCngKeyName("bad\u0000null") }

        // Foreign / malformed / aliased raw CNG names return null on decode
        assertNull(WindowsClientJournalKeyStore.fromCngKeyName("other.namespace:a1:foo"))
        assertNull(WindowsClientJournalKeyStore.fromCngKeyName("ukkera.pos.client-journal.v1:unknown:foo"))
        assertNull(WindowsClientJournalKeyStore.fromCngKeyName("ukkera.pos.client-journal.v1:r:com.ukkera.pos.paired-device-credential-journal.v1:foo"))
    }

    @Test
    fun posActionTraceLogsCancellationAtInfoWithoutStackTraceEvenWhenSlow() = runBlocking {
        val shipped = mutableListOf<PosDiagBatchEnvelope>()
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-dev",
                sessionId = "sess-trace",
                appVersion = "test-1.0",
                platform = "JVM",
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                202
            },
        )

        val expectedCancel = CancellationException("tab switched away")
        val thrown = assertFailsWith<CancellationException> {
            PosActionTrace.trace("TAB_READ", detail = "INVENTORY") {
                delay(PosActionTrace.SLOW_ACTION_THRESHOLD_MS + 30L)
                throw expectedCancel
            }
        }
        assertEquals(expectedCancel, thrown)

        assertEquals(1, PosDiag.flushBlockingForTest())
        val event = shipped.single().events.single()
        assertEquals("INFO", event.level, "Routine cancellation must log at INFO, never WARN")
        assertEquals("pos.perf", event.component)
        assertEquals("action.trace", event.event)
        assertEquals("cancelled", event.fields["outcome"])
        assertEquals("", event.error)
        assertEquals("", event.stackTrace)
    }
}
