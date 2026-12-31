package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.posix.AF_INET
import platform.posix.EINTR
import platform.posix.IFF_BROADCAST
import platform.posix.IFF_LOOPBACK
import platform.posix.IFF_UP
import platform.posix.INADDR_ANY
import platform.posix.POLLERR
import platform.posix.POLLHUP
import platform.posix.POLLIN
import platform.posix.POLLNVAL
import platform.posix.SOCK_DGRAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_BROADCAST
import platform.posix.SO_REUSEADDR
import platform.posix.SO_REUSEPORT
import platform.posix.bind
import platform.posix.close
import platform.posix.errno
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recvfrom
import platform.posix.sendto
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar
import platform.posix.setsockopt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalForeignApi::class)
private fun htons16(port: Int): UShort =
    (((port and 0xFF) shl 8) or ((port ushr 8) and 0xFF)).toUShort()

@OptIn(ExperimentalForeignApi::class)
private fun openUdpSocket(bindPort: Int?): Int = memScoped {
    val fd = socket(AF_INET, SOCK_DGRAM, 0)
    if (fd < 0) return -1
    val one = alloc<IntVar>().apply { value = 1 }
    setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, one.ptr, sizeOf<IntVar>().convert())
    setsockopt(fd, SOL_SOCKET, SO_REUSEPORT, one.ptr, sizeOf<IntVar>().convert())
    setsockopt(fd, SOL_SOCKET, SO_BROADCAST, one.ptr, sizeOf<IntVar>().convert())
    if (bindPort != null) {
        val addr = alloc<sockaddr_in>()
        memset(addr.ptr, 0, sizeOf<sockaddr_in>().convert())
        addr.sin_family = AF_INET.convert()
        addr.sin_port = htons16(bindPort)
        addr.sin_addr.s_addr = INADDR_ANY.convert()
        if (bind(fd, addr.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) != 0) {
            close(fd)
            return -1
        }
    }
    fd
}

@OptIn(ExperimentalForeignApi::class)
private fun ipv4NetworkOrder(ip: String): UInt {
    val parts = ip.split('.')
    require(parts.size == 4) { "Invalid IPv4 literal: $ip" }
    val b0 = parts[0].toUInt() and 0xFFu
    val b1 = parts[1].toUInt() and 0xFFu
    val b2 = parts[2].toUInt() and 0xFFu
    val b3 = parts[3].toUInt() and 0xFFu
    return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
}

@OptIn(ExperimentalForeignApi::class)
private fun sendUdpAddr(fd: Int, payload: ByteArray, targetAddrNetworkOrder: UInt, port: Int) {
    if (fd < 0 || payload.isEmpty()) return
    memScoped {
        val dest = alloc<sockaddr_in>()
        memset(dest.ptr, 0, sizeOf<sockaddr_in>().convert())
        dest.sin_family = AF_INET.convert()
        dest.sin_port = htons16(port)
        dest.sin_addr.s_addr = targetAddrNetworkOrder
        payload.usePinned { pinned ->
            sendto(
                fd,
                pinned.addressOf(0),
                payload.size.convert(),
                0,
                dest.ptr.reinterpret(),
                sizeOf<sockaddr_in>().convert(),
            )
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun lanBroadcastTargetsIpv4(preferredHost: String?): List<UInt> {
    val result = LinkedHashSet<UInt>()
    result.add(ipv4NetworkOrder("255.255.255.255"))
    result.add(ipv4NetworkOrder("127.0.0.1"))
    if (preferredHost != null && preferredHost.startsWith("127.")) {
        runCatching { ipv4NetworkOrder(preferredHost) }.getOrNull()?.let { result.add(it) }
    }
    memScoped {
        val headVar = alloc<CPointerVar<ifaddrs>>()
        if (getifaddrs(headVar.ptr) != 0) return@memScoped
        val head = headVar.value ?: return@memScoped
        try {
            var cursor: CPointer<ifaddrs>? = head
            while (cursor != null) {
                val entry = cursor.pointed
                val flags = entry.ifa_flags.toInt()
                val addrPtr = entry.ifa_addr
                val maskPtr = entry.ifa_netmask
                if ((flags and IFF_UP) != 0 &&
                    (flags and IFF_LOOPBACK) == 0 &&
                    (flags and IFF_BROADCAST) != 0 &&
                    addrPtr != null &&
                    maskPtr != null &&
                    addrPtr.pointed.sa_family.toInt() == AF_INET
                ) {
                    val addrIn = addrPtr.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr
                    val maskIn = maskPtr.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr
                    val firstOctet = (addrIn.toInt() and 0xFF)
                    val secondOctet = ((addrIn.toInt() ushr 8) and 0xFF)
                    val isLinkLocal = firstOctet == 169 && secondOctet == 254
                    if (firstOctet != 127 && !isLinkLocal && maskIn != 0u) {
                        val bcast = addrIn or maskIn.inv()
                        result.add(bcast)
                    }
                }
                cursor = entry.ifa_next
            }
        } finally {
            freeifaddrs(head)
        }
    }
    return result.toList()
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun startLanDiscoveryBroadcaster(
    beacon: LocalLanPairingBeaconV1,
    scope: CoroutineScope,
): LanDiscoveryHandle {
    val payload = beacon.encodeWire()
    val sendFd = openUdpSocket(bindPort = null)
    val listenFd = openUdpSocket(bindPort = LocalLanPairingBeaconV1.UDP_PORT)
    val closeLock = LocalSetupMonitor()
    var closed = false
    var sendFdClosed = sendFd < 0
    var listenFdClosed = listenFd < 0

    fun closeSendFdOnce() {
        val shouldClose = withSetupLock(closeLock) {
            if (sendFdClosed) false else { sendFdClosed = true; true }
        }
        if (shouldClose) close(sendFd)
    }

    fun closeListenFdOnce() {
        val shouldClose = withSetupLock(closeLock) {
            if (listenFdClosed) false else { listenFdClosed = true; true }
        }
        if (shouldClose) close(listenFd)
    }

    val broadcastJob = scope.launch(Dispatchers.IO) {
        try {
            while (isActive && !withSetupLock(closeLock) { closed }) {
                if (sendFd < 0) break
                for (target in lanBroadcastTargetsIpv4(beacon.hostAddress)) {
                    sendUdpAddr(sendFd, payload, target, LocalLanPairingBeaconV1.UDP_PORT)
                }
                delay(1_500L)
            }
        } finally {
            closeSendFdOnce()
        }
    }
    broadcastJob.invokeOnCompletion { closeSendFdOnce() }

    val respondJob = scope.launch(Dispatchers.IO) {
        try {
            if (listenFd < 0) return@launch
            val buf = ByteArray(128)
            memScoped {
                val pfd = alloc<pollfd>()
                val src = alloc<sockaddr_in>()
                val portDest = alloc<sockaddr_in>()
                val srcLen = alloc<socklen_tVar>()
                while (isActive && !withSetupLock(closeLock) { closed }) {
                    pfd.fd = listenFd
                    pfd.events = POLLIN.toShort()
                    pfd.revents = 0
                    val rc = poll(pfd.ptr, 1u, 300)
                    if (rc == 0) continue
                    if (rc < 0) {
                        val err = errno
                        if (err == EINTR) continue
                        PosDiag.warn("ios.lan_discovery", "broadcaster_poll_error", fields = mapOf("errno" to err.toString()))
                        break
                    }
                    val revents = pfd.revents.toInt()
                    if ((revents and (POLLERR or POLLHUP or POLLNVAL)) != 0) {
                        PosDiag.warn("ios.lan_discovery", "broadcaster_poll_revents_error", fields = mapOf("revents" to revents.toString()))
                        break
                    }
                    if ((revents and POLLIN) == 0) continue
                    srcLen.value = sizeOf<sockaddr_in>().convert()
                    val n = buf.usePinned { pinned ->
                        recvfrom(listenFd, pinned.addressOf(0), buf.size.convert(), 0, src.ptr.reinterpret(), srcLen.ptr)
                    }.toInt()
                    if (n <= 0) continue
                    val text = runCatching { buf.copyOf(n).decodeToString().trim() }.getOrNull()
                    if (text == LocalLanPairingBeaconV1.PROBE_MAGIC) {
                        memset(portDest.ptr, 0, sizeOf<sockaddr_in>().convert())
                        portDest.sin_family = AF_INET.convert()
                        portDest.sin_port = htons16(LocalLanPairingBeaconV1.UDP_PORT)
                        portDest.sin_addr.s_addr = src.sin_addr.s_addr
                        payload.usePinned { pinned ->
                            sendto(listenFd, pinned.addressOf(0), payload.size.convert(), 0, src.ptr.reinterpret(), srcLen.value)
                            sendto(
                                listenFd,
                                pinned.addressOf(0),
                                payload.size.convert(),
                                0,
                                portDest.ptr.reinterpret(),
                                sizeOf<sockaddr_in>().convert(),
                            )
                        }
                    }
                }
            }
        } finally {
            closeListenFdOnce()
        }
    }
    respondJob.invokeOnCompletion { closeListenFdOnce() }

    return object : LanDiscoveryHandle {
        override fun close() {
            withSetupLock(closeLock) { closed = true }
            broadcastJob.cancel()
            respondJob.cancel()
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun startLanDiscoveryScanner(
    scope: CoroutineScope,
    onDiscovered: (LocalLanPairingBeaconV1) -> Unit,
): LanDiscoveryHandle {
    val probeBytes = LocalLanPairingBeaconV1.PROBE_MAGIC.encodeToByteArray()
    val fd = openUdpSocket(bindPort = LocalLanPairingBeaconV1.UDP_PORT).let { bound ->
        if (bound >= 0) bound else openUdpSocket(bindPort = null)
    }
    val closeLock = LocalSetupMonitor()
    var closed = false
    var fdClosed = fd < 0

    fun closeFdOnce() {
        val shouldClose = withSetupLock(closeLock) {
            if (fdClosed) false else { fdClosed = true; true }
        }
        if (shouldClose) close(fd)
    }

    val listenJob = scope.launch(Dispatchers.IO) {
        try {
            if (fd < 0) return@launch
            var lastProbe: TimeMark? = null
            val buf = ByteArray(LocalLanPairingBeaconV1.MAX_WIRE_BYTES + 64)
            memScoped {
                val pfd = alloc<pollfd>()
                while (isActive && !withSetupLock(closeLock) { closed }) {
                    if (lastProbe == null || lastProbe.elapsedNow() >= 2.seconds) {
                        lastProbe = TimeSource.Monotonic.markNow()
                        // Send UKKPROBE1 from the same bound listening socket so Master's
                        // unicast replies always arrive on `fd`, even if port 47471 was busy.
                        for (target in lanBroadcastTargetsIpv4(null)) {
                            sendUdpAddr(fd, probeBytes, target, LocalLanPairingBeaconV1.UDP_PORT)
                        }
                    }
                    pfd.fd = fd
                    pfd.events = POLLIN.toShort()
                    pfd.revents = 0
                    val rc = poll(pfd.ptr, 1u, 300)
                    if (rc == 0) continue
                    if (rc < 0) {
                        val err = errno
                        if (err == EINTR) continue
                        PosDiag.warn("ios.lan_discovery", "scanner_poll_error", fields = mapOf("errno" to err.toString()))
                        break
                    }
                    val revents = pfd.revents.toInt()
                    if ((revents and (POLLERR or POLLHUP or POLLNVAL)) != 0) {
                        PosDiag.warn("ios.lan_discovery", "scanner_poll_revents_error", fields = mapOf("revents" to revents.toString()))
                        break
                    }
                    if ((revents and POLLIN) == 0) continue
                    val n = buf.usePinned { pinned ->
                        recvfrom(fd, pinned.addressOf(0), buf.size.convert(), 0, null, null)
                    }.toInt()
                    if (n <= 0) continue
                    val parsed = LocalLanPairingBeaconV1.decodeWire(buf.copyOf(n))
                    if (parsed != null) onDiscovered(parsed)
                }
            }
        } finally {
            closeFdOnce()
        }
    }
    listenJob.invokeOnCompletion { closeFdOnce() }

    return object : LanDiscoveryHandle {
        override fun close() {
            withSetupLock(closeLock) { closed = true }
            listenJob.cancel()
        }
    }
}
