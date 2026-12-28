package com.ukkera.pos.rpc

import dev.p2pkit.transport.lan.OrganizationLan
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
