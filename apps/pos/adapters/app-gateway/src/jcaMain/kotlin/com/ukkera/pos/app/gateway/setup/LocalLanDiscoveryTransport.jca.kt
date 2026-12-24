package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicReference

/**
 * Optional platform hook (registered by Android `PosApplication` to acquire/release
 * `WifiManager.MulticastLock` while UDP zero-QR discovery is active so Android Wi-Fi drivers do
 * not filter out UDP broadcast discovery beacons). Desktop JVM uses no-op default.
 */
public object LocalLanDiscoveryPlatformHooks {
    private val multicastLockAcquirer = AtomicReference<(() -> AutoCloseable?)?>(null)

    public fun registerMulticastLockAcquirer(acquirer: () -> AutoCloseable?) {
        multicastLockAcquirer.set(acquirer)
    }

    internal fun acquireMulticastLock(): AutoCloseable? =
        runCatching { multicastLockAcquirer.get()?.invoke() }.getOrNull()
}

internal actual fun startLanDiscoveryBroadcaster(
    beacon: LocalLanPairingBeaconV1,
    scope: CoroutineScope,
): LanDiscoveryHandle {
    val multicastLock = LocalLanDiscoveryPlatformHooks.acquireMulticastLock()
    val payload = beacon.encodeWire()
    val listenSocket = runCatching {
        DatagramSocket(null).apply {
            reuseAddress = true
            broadcast = true
            soTimeout = 300
            bind(InetSocketAddress(LocalLanPairingBeaconV1.UDP_PORT))
        }
    }.getOrNull()
    val sendSocket = runCatching {
        DatagramSocket().apply {
            broadcast = true
        }
    }.getOrNull()

    val broadcastJob = scope.launch(Dispatchers.IO) {
        val sock = sendSocket ?: return@launch
        try {
            while (isActive && !sock.isClosed) {
                for (target in lanBroadcastTargets(beacon.hostAddress)) {
                    runCatching {
                        sock.send(DatagramPacket(payload, payload.size, target, LocalLanPairingBeaconV1.UDP_PORT))
                    }
                }
                delay(1_500L)
            }
        } finally {
            runCatching { sock.close() }
        }
    }

    val probeResponderJob = scope.launch(Dispatchers.IO) {
        val sock = listenSocket ?: return@launch
        val buf = ByteArray(128)
        try {
            while (isActive && !sock.isClosed) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    sock.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Exception) {
                    break
                }
                val text = runCatching { buf.copyOf(packet.length).decodeToString().trim() }.getOrNull()
                if (text == LocalLanPairingBeaconV1.PROBE_MAGIC) {
                    runCatching {
                        sock.send(DatagramPacket(payload, payload.size, packet.address, packet.port))
                        sock.send(DatagramPacket(payload, payload.size, packet.address, LocalLanPairingBeaconV1.UDP_PORT))
                    }
                }
            }
        } finally {
            runCatching { sock.close() }
        }
    }

    return object : LanDiscoveryHandle {
        override fun close() {
            broadcastJob.cancel()
            probeResponderJob.cancel()
            runCatching { listenSocket?.close() }
            runCatching { sendSocket?.close() }
            runCatching { multicastLock?.close() }
        }
    }
}

internal actual fun startLanDiscoveryScanner(
    scope: CoroutineScope,
    onDiscovered: (LocalLanPairingBeaconV1) -> Unit,
): LanDiscoveryHandle {
    val multicastLock = LocalLanDiscoveryPlatformHooks.acquireMulticastLock()
    val probeBytes = LocalLanPairingBeaconV1.PROBE_MAGIC.encodeToByteArray()
    val socket = runCatching {
        DatagramSocket(null).apply {
            reuseAddress = true
            broadcast = true
            soTimeout = 300
            bind(InetSocketAddress(LocalLanPairingBeaconV1.UDP_PORT))
        }
    }.getOrNull() ?: runCatching {
        DatagramSocket().apply {
            broadcast = true
            soTimeout = 300
        }
    }.getOrNull()

    val probeJob = scope.launch(Dispatchers.IO) {
        val sock = socket ?: return@launch
        while (isActive && !sock.isClosed) {
            for (target in lanBroadcastTargets(null)) {
                runCatching {
                    sock.send(DatagramPacket(probeBytes, probeBytes.size, target, LocalLanPairingBeaconV1.UDP_PORT))
                }
            }
            delay(2_000L)
        }
    }

    val listenJob = scope.launch(Dispatchers.IO) {
        val sock = socket ?: return@launch
        val buf = ByteArray(LocalLanPairingBeaconV1.MAX_WIRE_BYTES + 64)
        try {
            while (isActive && !sock.isClosed) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    sock.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Exception) {
                    break
                }
                val parsed = LocalLanPairingBeaconV1.decodeWire(buf.copyOf(packet.length))
                if (parsed != null) onDiscovered(parsed)
            }
        } finally {
            runCatching { sock.close() }
        }
    }

    return object : LanDiscoveryHandle {
        override fun close() {
            probeJob.cancel()
            listenJob.cancel()
            runCatching { socket?.close() }
            runCatching { multicastLock?.close() }
        }
    }
}

private fun lanBroadcastTargets(preferredHost: String?): List<InetAddress> {
    val result = LinkedHashSet<InetAddress>()
    runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
    runCatching { result.add(InetAddress.getByName("127.0.0.1")) }
    if (preferredHost != null && preferredHost.startsWith("127.")) {
        runCatching { result.add(InetAddress.getByName(preferredHost)) }
    }
    runCatching {
        val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            for (ia in iface.interfaceAddresses) {
                val bcast = ia.broadcast
                if (bcast is Inet4Address) result.add(bcast)
            }
        }
    }
    return result.toList()
}
