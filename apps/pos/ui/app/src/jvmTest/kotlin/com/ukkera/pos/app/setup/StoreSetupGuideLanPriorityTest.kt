package com.ukkera.pos.app.setup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class StoreSetupGuideLanPriorityTest {

    @Test
    fun virtualWindowsInterfaceOn192DoesNotBeatPhysicalWifiOn10() {
        val wslVirtual = LocalSetupLanNetwork(
            interfaceName = "eth2",
            localAddress = "192.168.144.1",
            subnet = "192.168.144.0/20",
            isVirtual = true,
        )
        val physicalWifi = LocalSetupLanNetwork(
            interfaceName = "wlan0",
            localAddress = "10.0.0.15",
            subnet = "10.0.0.0/24",
            isVirtual = false,
        )
        val view = LocalSetupLanView(networks = listOf(wslVirtual, physicalWifi))
        val selected = view.privateNetwork()
        assertNotNull(selected)
        assertEquals("wlan0", selected.interfaceName)
        assertEquals("10.0.0.15", selected.localAddress)
    }
}
