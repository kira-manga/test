package com.ukkera.pos.rpc

import android.os.Build
import dev.p2pkit.transport.lan.OrganizationLan
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface

internal actual fun ensureLocalRpcPlatformDiagnosticsStarted() {
    // Android P2pKit LAN logs to android.util.Log; structured RPC/LAN failures are emitted via PosDiag.
}

internal actual fun localRpcPlatformLanDiagSnapshot(lan: OrganizationLan): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    out["selectedIface"] = lan.interfaceName
    out["selectedAddr"] = lan.localAddress
    out["androidSdkInt"] = Build.VERSION.SDK_INT.toString()
    runCatching {
        val all = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        var upNonLoopback = 0
        var selectedPresent = false
        var selectedUp = false
        val others = mutableListOf<String>()
        for (ni in all) {
            val isUp = runCatching { ni.isUp }.getOrDefault(false)
            val isLoop = runCatching { ni.isLoopback }.getOrDefault(false)
            if (ni.name == lan.interfaceName) {
                selectedPresent = true
                selectedUp = isUp
            }
            if (isUp && !isLoop) {
                upNonLoopback++
                if (ni.name != lan.interfaceName && others.size < 12) {
                    val addrs = runCatching { ni.interfaceAddresses.orEmpty() }.getOrDefault(emptyList())
                    val v4 = addrs.count { it.address is Inet4Address }
                    val v6 = addrs.count { it.address is Inet6Address }
                    others += "${ni.name}(v4=$v4,v6=$v6)"
                }
            }
        }
        out["selectedPresent"] = selectedPresent.toString()
        out["selectedUp"] = selectedUp.toString()
        out["upNonLoopbackCount"] = upNonLoopback.toString()
        if (others.isNotEmpty()) out["otherUpIfaces"] = others.joinToString(";").take(512)
    }.onFailure { err ->
        out["nicProbeError"] = "${err::class.simpleName}: ${err.message.orEmpty().take(120)}"
    }
    return out
}
