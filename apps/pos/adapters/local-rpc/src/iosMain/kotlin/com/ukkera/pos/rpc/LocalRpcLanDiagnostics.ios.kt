package com.ukkera.pos.rpc

import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.posix.AF_INET
import platform.posix.AF_INET6
import platform.posix.IFF_LOOPBACK
import platform.posix.IFF_UP

internal actual fun ensureLocalRpcPlatformDiagnosticsStarted() {
    // iOS P2pKit LAN uses IosLanDebug; structured RPC/LAN failures are emitted via PosDiag.
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun localRpcPlatformLanDiagSnapshot(lan: OrganizationLan): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    out["selectedIface"] = lan.interfaceName
    out["selectedAddr"] = lan.localAddress
    runCatching {
        memScoped {
            val headVar = alloc<CPointerVar<ifaddrs>>()
            if (getifaddrs(headVar.ptr) != 0) return@memScoped
            val head = headVar.value ?: return@memScoped
            try {
                val v4Count = LinkedHashMap<String, Int>()
                val v6Count = LinkedHashMap<String, Int>()
                val upNames = LinkedHashSet<String>()
                var cursor = head
                while (true) {
                    val entry = cursor.pointed
                    val flags = entry.ifa_flags.toInt()
                    val namePtr = entry.ifa_name
                    if ((flags and IFF_UP) != 0 && (flags and IFF_LOOPBACK) == 0 && namePtr != null) {
                        val name = namePtr.toKString()
                        upNames += name
                        val fam = entry.ifa_addr?.pointed?.sa_family?.toInt()
                        if (fam == AF_INET) v4Count[name] = (v4Count[name] ?: 0) + 1
                        else if (fam == AF_INET6) v6Count[name] = (v6Count[name] ?: 0) + 1
                    }
                    val next = entry.ifa_next ?: break
                    cursor = next
                }
                out["selectedUp"] = (lan.interfaceName in upNames).toString()
                out["upNonLoopbackCount"] = upNames.size.toString()
                val others = upNames.filter { it != lan.interfaceName }.take(12).map { name ->
                    "$name(v4=${v4Count[name] ?: 0},v6=${v6Count[name] ?: 0})"
                }
                if (others.isNotEmpty()) out["otherUpIfaces"] = others.joinToString(";").take(512)
            } finally {
                freeifaddrs(head)
            }
        }
    }.onFailure { err ->
        out["nicProbeError"] = "${err::class.simpleName}: ${err.message.orEmpty().take(120)}"
    }
    return out
}
