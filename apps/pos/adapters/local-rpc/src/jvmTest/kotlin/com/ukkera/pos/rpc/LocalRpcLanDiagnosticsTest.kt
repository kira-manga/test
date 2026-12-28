package com.ukkera.pos.rpc

import dev.p2pkit.rpc.RpcDiagnostics
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import dev.p2pkit.rpc.RpcTransportFailureCode
import dev.p2pkit.transport.lan.OrganizationLan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalRpcLanDiagnosticsTest {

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
        val fields = mutableMapOf<String, String>()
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
}
