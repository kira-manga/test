package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.posix.AF_INET
import platform.posix.IFF_LOOPBACK
import platform.posix.IFF_UP
import platform.posix.sockaddr_in

/**
 * Genuine iOS POSIX `getifaddrs()` LAN interface observer (#436).
 * Enumerates up, non-loopback, non-link-local IPv4 interfaces and filters every candidate through
 * the official P2pKit [OrganizationLan] policy so public or invalid interfaces are never offered.
 */
@OptIn(ExperimentalForeignApi::class)
public object IosLocalSetupNativeLanNetworks {
    public suspend fun observe(): List<LocalSetupLanNetwork> = withContext(Dispatchers.IO) {
        memScoped {
            val headVar = alloc<CPointerVar<ifaddrs>>()
            if (getifaddrs(headVar.ptr) != 0) return@withContext emptyList()
            val head = headVar.value ?: return@withContext emptyList()
            try {
                val results = mutableListOf<LocalSetupLanNetwork>()
                var cursor: kotlinx.cinterop.CPointer<ifaddrs>? = head
                while (cursor != null) {
                    val entry = cursor.pointed
                    val flags = entry.ifa_flags.toInt()
                    val namePtr = entry.ifa_name
                    val addrPtr = entry.ifa_addr
                    val maskPtr = entry.ifa_netmask
                    if ((flags and IFF_UP) != 0 && (flags and IFF_LOOPBACK) == 0 &&
                        namePtr != null && addrPtr != null && maskPtr != null &&
                        addrPtr.pointed.sa_family.toInt() == AF_INET
                    ) {
                        val ifName = namePtr.toKString()
                        val addrIn = addrPtr.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr
                        val maskIn = maskPtr.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr
                        val ipBytes = ipv4BytesFromNetworkOrder(addrIn)
                        val maskBytes = ipv4BytesFromNetworkOrder(maskIn)
                        val prefix = maskBytes.sumOf { it.toInt().and(0xff).countOneBits() }
                        val isLinkLocal = (ipBytes[0].toInt() and 0xff) == 169 && (ipBytes[1].toInt() and 0xff) == 254
                        val isLoopback = (ipBytes[0].toInt() and 0xff) == 127
                        if (!isLinkLocal && !isLoopback && prefix in 1..32) {
                            val ipText = ipBytes.joinToString(".") { (it.toInt() and 0xff).toString() }
                            val netText = ByteArray(4) { i ->
                                (ipBytes[i].toInt() and maskBytes[i].toInt()).toByte()
                            }.joinToString(".") { (it.toInt() and 0xff).toString() } + "/$prefix"
                            if (runCatching { OrganizationLan(listOf(netText), ifName, ipText, 0) }.isSuccess) {
                                results += LocalSetupLanNetwork(
                                    interfaceName = ifName,
                                    localAddress = ipText,
                                    subnet = netText,
                                    isVirtual = isVirtualInterface(ifName),
                                )
                            }
                        }
                    }
                    cursor = entry.ifa_next
                }
                results.distinct().sortedWith(
                    compareBy(
                        { interfaceRank(it.interfaceName) },
                        { it.interfaceName },
                        { it.localAddress },
                    ),
                ).take(64)
            } finally {
                freeifaddrs(head)
            }
        }
    }

    private fun isVirtualInterface(name: String): Boolean =
        name.startsWith("utun") ||
            name.startsWith("awdl") ||
            name.startsWith("anpi") ||
            name.startsWith("bridge") ||
            name.startsWith("llw") ||
            name.startsWith("pdp_ip") ||
            name.startsWith("ap")

    private fun interfaceRank(name: String): Int = when {
        name == "en0" -> 0
        name.startsWith("en") -> 1
        isVirtualInterface(name) -> 3
        else -> 2
    }

    private fun ipv4BytesFromNetworkOrder(raw: UInt): ByteArray {
        // On arm64/x86_64 (little-endian), network-order s_addr stores octet 0 in the lowest byte.
        val v = raw.toInt()
        return byteArrayOf(
            (v and 0xff).toByte(),
            ((v ushr 8) and 0xff).toByte(),
            ((v ushr 16) and 0xff).toByte(),
            ((v ushr 24) and 0xff).toByte(),
        )
    }
}
