package com.ukkera.pos.rpc

import com.ukkera.pos.diagnostics.PosDiag
import dev.p2pkit.transport.lan.JvmLanDiag
import dev.p2pkit.transport.lan.OrganizationLan
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val jvmLanDiagBridgeStarted = AtomicBoolean(false)
private val jvmLanDiagBridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal actual fun ensureLocalRpcPlatformDiagnosticsStarted() {
    if (!jvmLanDiagBridgeStarted.compareAndSet(false, true)) return
    // Enable P2pKit's non-frame LAN lifecycle trace (bind/advertise/browse/dial) and bridge into PosDiag (#897).
    JvmLanDiag.enabled = true
    jvmLanDiagBridgeScope.launch {
        JvmLanDiag.events.collect { line ->
            // [lan/slow-path] watchdog lines are already forwarded (and coalesced) by
            // LocalRpcPosDiagP2pLogger under p2pkit.sdk; skip forwarding duplicates here.
            if (isSlowPathWatchdogLine(line)) return@collect
            PosDiag.info(
                component = "p2pkit.lan",
                event = "trace",
                message = line,
            )
        }
    }
}

internal actual fun localRpcPlatformLanDiagSnapshot(lan: OrganizationLan): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    out["selectedIface"] = lan.interfaceName
    out["selectedAddr"] = lan.localAddress
    out["osName"] = System.getProperty("os.name").orEmpty()
    out["osArch"] = System.getProperty("os.arch").orEmpty()
    out["javaVersion"] = Runtime.version().toString()
    out["macNativePolicy"] = System.getProperty("dev.p2pkit.lan.macos.installedPolicy")
        ?: System.getProperty("dev.p2pkit.lan.macos.nativeDir")?.let { "nativeDir" }
        ?: "none"
    out["winLoaderMod"] = runCatching {
        ModuleLayer.boot().findModule("dev.p2pkit.rpc.windows.loader").isPresent
    }.getOrDefault(false).toString()

    runCatching {
        val all = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        var upNonLoopback = 0
        var selectedPresent = false
        var selectedUp = false
        val competing = mutableListOf<String>()
        for (ni in all) {
            val isUp = runCatching { ni.isUp }.getOrDefault(false)
            val isLoop = runCatching { ni.isLoopback }.getOrDefault(false)
            if (ni.name == lan.interfaceName) {
                selectedPresent = true
                selectedUp = isUp
            }
            if (isUp && !isLoop) {
                upNonLoopback++
                if (ni.name != lan.interfaceName) {
                    val addrs = runCatching { ni.interfaceAddresses.orEmpty() }.getOrDefault(emptyList())
                    val v4 = addrs.count { it.address is Inet4Address }
                    val v6 = addrs.count { it.address is Inet6Address }
                    val p2p = runCatching { ni.isPointToPoint }.getOrDefault(false)
                    val virt = runCatching { ni.isVirtual }.getOrDefault(false)
                    val flags = buildString {
                        append("v4=").append(v4).append(",v6=").append(v6)
                        if (p2p) append(",p2p")
                        if (virt) append(",virt")
                    }
                    if (competing.size < 12) competing += "${ni.name}($flags)"
                }
            }
        }
        out["selectedPresent"] = selectedPresent.toString()
        out["selectedUp"] = selectedUp.toString()
        out["upNonLoopbackCount"] = upNonLoopback.toString()
        out["competingUpCount"] = (if (selectedUp) upNonLoopback - 1 else upNonLoopback).coerceAtLeast(0).toString()
        if (competing.isNotEmpty()) {
            out["competingUpIfaces"] = competing.joinToString(";").take(512)
        }
    }.onFailure { err ->
        out["nicProbeError"] = "${err::class.simpleName}: ${err.message.orEmpty().take(120)}"
    }
    return out
}
