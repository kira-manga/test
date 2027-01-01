package com.ukkera.pos.rpc

import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import dev.p2pkit.rpc.RpcDiagnostics
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import dev.p2pkit.rpc.RpcTransportFailureCode
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalRpcLanDiagnosticsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun slowPathWatchdogWarningsAreCoalescedWithin60SecondsAndNonSlowPathOrErrorsNeverDropped() {
        val shipped = java.util.Collections.synchronizedList(mutableListOf<PosDiagBatchEnvelope>())
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-dev",
                sessionId = "sess-f17",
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
        var fakeNow = 1_000L
        LocalRpcPosDiagP2pLogger.resetSlowPathThrottleForTest { fakeNow }
        try {
            assertTrue(isSlowPathWatchdogLine("[lan/slow-path] watchdog elapsed=1200ms"))
            assertTrue(isSlowPathWatchdogLine("slow path-watchdog triggered"))
            assertFalse(isSlowPathWatchdogLine("CompetingActiveInterfaces:1 [en5]"))

            val slowMsg = "[lan/slow-path] slow path-watchdog blocked on socket"
            // First logs immediately; next 4 within 60s are suppressed
            LocalRpcPosDiagP2pLogger.warn(slowMsg, null)
            fakeNow += 5_000L
            LocalRpcPosDiagP2pLogger.warn(slowMsg, null)
            fakeNow += 10_000L
            LocalRpcPosDiagP2pLogger.warn(slowMsg, null)
            fakeNow += 15_000L
            LocalRpcPosDiagP2pLogger.warn(slowMsg, null)
            fakeNow += 20_000L
            LocalRpcPosDiagP2pLogger.warn(slowMsg, null)

            // Non-slow-path warnings and errors are NEVER suppressed
            LocalRpcPosDiagP2pLogger.warn("CompetingActiveInterfaces:1 [en5]", null)
            LocalRpcPosDiagP2pLogger.warn("CompetingActiveInterfaces:1 [en5]", null)
            LocalRpcPosDiagP2pLogger.error(slowMsg, IllegalStateException("fatal"))
            LocalRpcPosDiagP2pLogger.error(slowMsg, IllegalStateException("fatal"))

            // Advance past 60s window from first emission -> emits with suppressedCount=4
            fakeNow += 15_000L
            LocalRpcPosDiagP2pLogger.warn(slowMsg, null)

            // PosDiag.error() triggers an async immediate flush; drain cleanly until all 6 events settle.
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                PosDiag.flushBlockingForTest()
                val count = synchronized(shipped) { shipped.sumOf { it.events.size } }
                if (count >= 6 && PosDiag.bufferedCount() == 0) break
                Thread.sleep(20L)
            }
            val events = synchronized(shipped) { shipped.flatMap { it.events } }
            val slowWarns = events.filter { it.level == "WARN" && it.fields["msg"] == slowMsg }
            assertEquals(2, slowWarns.size, "Expected 1 initial + 1 post-window coalesced slow-path warning")
            assertEquals(null, slowWarns[0].fields["suppressedCount"])
            assertEquals("4", slowWarns[1].fields["suppressedCount"])

            val nonSlowWarns = events.filter { it.level == "WARN" && it.fields["msg"] == "CompetingActiveInterfaces:1 [en5]" }
            assertEquals(2, nonSlowWarns.size, "Non-slow-path warnings must never be dropped")

            val errors = events.filter { it.level == "ERROR" && it.fields["msg"] == slowMsg }
            assertEquals(2, errors.size, "Error calls must never be dropped")
        } finally {
            LocalRpcPosDiagP2pLogger.resetSlowPathThrottleForTest(null)
        }
    }

    @Test
    fun platformLanDiagSnapshotReportsPolicyAndOsFieldsWithoutSecrets() {
        ensureLocalRpcPlatformDiagnosticsStarted()
        val lan = OrganizationLan(
            allowedSubnets = listOf("192.168.1.0/24"),
            interfaceName = "eth0",
            localAddress = "192.168.1.10",
            listenPort = 0,
        )
        val snapshot = localRpcPlatformLanDiagSnapshot(lan)
        assertEquals("eth0", snapshot["selectedIface"])
        assertEquals("192.168.1.10", snapshot["selectedAddr"])
        assertTrue(snapshot.containsKey("osName"))
        assertTrue(snapshot.containsKey("osArch"))
        assertTrue(snapshot.containsKey("javaVersion"))
        assertTrue(snapshot.containsKey("macNativePolicy"))
        assertTrue(snapshot.containsKey("winLoaderMod"))
        assertTrue(snapshot.containsKey("upNonLoopbackCount"))
        assertTrue(snapshot.containsKey("competingUpCount"))
    }

    @Test
    fun posDiagP2pLoggerSanitizesAndNeverThrows() {
        LocalRpcPosDiagP2pLogger.debug("ignored")
        LocalRpcPosDiagP2pLogger.info("lan start\nok")
        LocalRpcPosDiagP2pLogger.warn("CompetingActiveInterfaces:1 [en5]", null)
        LocalRpcPosDiagP2pLogger.error("transport failed", IllegalStateException("synthetic"))
        val sanitized = LocalRpcPosDiagP2pLogger.sanitize("line1\r\nline2  " + "x".repeat(400))
        assertFalse(sanitized.contains('\n'))
        assertFalse(sanitized.contains('\r'))
        assertTrue(sanitized.length <= 320)
    }

    @Test
    fun putRpcDiagnosticsRecordsDiagnosticCodesWhenPresent() {
        val fields = mutableMapOf<String, Any?>()
        val failure = RpcFailure(
            kind = RpcFailureKind.NotConnected,
            phase = RpcFailurePhase.Negotiation,
            executionEvidence = RpcExecutionEvidence.NotSent,
            diagnosticCode = RpcTransportFailureCode.CompetingActiveInterfaces,
        )
        val diagnostics = RpcDiagnostics(
            lastTransportFailureCode = RpcTransportFailureCode.ConnectRefused,
        )
        fields.putRpcDiagnostics(failure, diagnostics)
        assertEquals("NotConnected", fields["rpcKind"])
        assertEquals("Negotiation", fields["rpcPhase"])
        assertEquals("NotSent", fields["rpcEvidence"])
        assertEquals("CompetingActiveInterfaces", fields["rpcDiagCode"])
        assertEquals("ConnectRefused", fields["lastTransportDiagCode"])
    }

    @Test
    fun jvmLanDiagCoalescesUnchangedNicProbesAndPreservesLifecycleAndErrorTransitions() {
        val shipped = java.util.Collections.synchronizedList(mutableListOf<PosDiagBatchEnvelope>())
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-dev",
                sessionId = "sess-w17-p31",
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
        var fakeNow = 10_000L
        JvmLanDiagTraceFilter.resetForTest { fakeNow }
        try {
            val nicDumpA = "[lan/nic] iface=eth0 ipv4=192.168.1.10 addresses=[192.168.1.10]"
            val nicDumpB = "[lan/nic] iface=eth0 ipv4=192.168.1.11 addresses=[192.168.1.11]"
            val bindLine = "[lan/bind] listening 192.168.1.10:9443"
            val dialLine = "[lan/dial] connecting 192.168.1.50:9443"
            val errorLine = "[lan/nic] iface=eth0 error=bind_failed"

            // First NIC probe emits at INFO; 3 identical repeats within 60s are suppressed.
            JvmLanDiagTraceFilter.record(nicDumpA)
            fakeNow += 5_000L
            JvmLanDiagTraceFilter.record(nicDumpA)
            fakeNow += 10_000L
            JvmLanDiagTraceFilter.record(nicDumpA)
            fakeNow += 15_000L
            JvmLanDiagTraceFilter.record(nicDumpA)

            // Lifecycle and error transitions are ALWAYS preserved immediately at INFO.
            JvmLanDiagTraceFilter.record(bindLine)
            JvmLanDiagTraceFilter.record(bindLine)
            JvmLanDiagTraceFilter.record(dialLine)
            JvmLanDiagTraceFilter.record(errorLine)

            // Advance past 60s window with unchanged NIC dump -> emits at DEBUG (NOT INFO!) with suppressedCount=3.
            fakeNow += 35_000L
            JvmLanDiagTraceFilter.record(nicDumpA)

            // Changed NIC topology -> emits at INFO.
            fakeNow += 1_000L
            JvmLanDiagTraceFilter.record(nicDumpB)

            // Slow-path watchdog lines are dropped here (owned by LocalRpcPosDiagP2pLogger).
            JvmLanDiagTraceFilter.record("[lan/slow-path] watchdog elapsed=1500ms")

            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                PosDiag.flushBlockingForTest()
                val count = synchronized(shipped) { shipped.sumOf { it.events.size } }
                if (count >= 7 && PosDiag.bufferedCount() == 0) break
                Thread.sleep(20L)
            }
            val events = synchronized(shipped) { shipped.flatMap { it.events } }
            val lanEvents = events.filter { it.component == "p2pkit.lan" }

            val nicDumpAInfo = lanEvents.filter { it.level == "INFO" && it.message == nicDumpA }
            assertEquals(1, nicDumpAInfo.size, "Unchanged NIC dump must appear at INFO only once")

            val nicDumpADebug = lanEvents.filter { it.level == "DEBUG" && it.event == "nic_probe_unchanged" && it.message == nicDumpA }
            assertEquals(1, nicDumpADebug.size, "Post-60s unchanged NIC dump must downgrade to DEBUG")
            assertEquals("3", nicDumpADebug.single().fields["suppressedCount"])

            val nicDumpBInfo = lanEvents.filter { it.level == "INFO" && it.message == nicDumpB }
            assertEquals(1, nicDumpBInfo.size, "Changed NIC dump must be emitted at INFO")

            assertEquals(2, lanEvents.count { it.level == "INFO" && it.message == bindLine }, "bind transitions must never be suppressed")
            assertEquals(1, lanEvents.count { it.level == "INFO" && it.message == dialLine }, "dial transitions must never be suppressed")
            assertEquals(1, lanEvents.count { it.level == "INFO" && it.message == errorLine }, "error lines must never be suppressed")
            assertEquals(0, lanEvents.count { it.message.contains("[lan/slow-path]") }, "slow-path lines must stay deduplicated")
        } finally {
            JvmLanDiagTraceFilter.resetForTest(null)
        }
    }
}
