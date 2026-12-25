package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import platform.posix.AF_INET
import platform.posix.EINPROGRESS
import platform.posix.EINTR
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.O_NONBLOCK
import platform.posix.POLLERR
import platform.posix.POLLHUP
import platform.posix.POLLIN
import platform.posix.POLLNVAL
import platform.posix.POLLOUT
import platform.posix.SHUT_RDWR
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.SO_NOSIGPIPE
import platform.posix.SO_RCVTIMEO
import platform.posix.SO_REUSEADDR
import platform.posix.SO_SNDTIMEO
import platform.posix.accept
import platform.posix.addrinfo
import platform.posix.bind
import platform.posix.close
import platform.posix.connect
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.freeaddrinfo
import platform.posix.getaddrinfo
import platform.posix.getsockname
import platform.posix.getsockopt
import platform.posix.listen
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.shutdown
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar
import platform.posix.timeval
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalForeignApi::class)
internal actual fun startLanPairingServer(
    bindAddress: String,
    state: LanPairingCourierState,
    scope: CoroutineScope,
): LanPairingServerHandle {
    require(LocalLanPairingInviteV1.isAllowedLanInviteHost(bindAddress)) {
        "Pairing server bind address must be a private LAN or loopback IPv4 address"
    }
    var listenFd = -1
    var assignedPort = 0
    memScoped {
        val hints = alloc<addrinfo>()
        memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
        hints.ai_family = AF_INET
        hints.ai_socktype = SOCK_STREAM
        val resPtr = alloc<CPointerVar<addrinfo>>()
        if (getaddrinfo(bindAddress, "0", hints.ptr, resPtr.ptr) != 0 || resPtr.value == null) {
            error("Could not resolve LAN pairing bind address '$bindAddress'")
        }
        val first = resPtr.value!!
        try {
            val ai = first.pointed
            listenFd = socket(ai.ai_family, ai.ai_socktype, ai.ai_protocol)
            check(listenFd >= 0) { "Could not open POSIX TCP socket (errno=$errno)" }
            val one = alloc<IntVar>().apply { value = 1 }
            setsockopt(listenFd, SOL_SOCKET, SO_REUSEADDR, one.ptr, sizeOf<IntVar>().convert())
            setsockopt(listenFd, SOL_SOCKET, SO_NOSIGPIPE, one.ptr, sizeOf<IntVar>().convert())
            if (bind(listenFd, ai.ai_addr, ai.ai_addrlen) != 0) {
                val e = errno; close(listenFd); error("Could not bind LAN pairing socket (errno=$e)")
            }
            if (listen(listenFd, 8) != 0) {
                val e = errno; close(listenFd); error("Could not listen on LAN pairing socket (errno=$e)")
            }
            val listenFlags = fcntl(listenFd, F_GETFL, 0)
            if (listenFlags >= 0) {
                fcntl(listenFd, F_SETFL, listenFlags or O_NONBLOCK)
            }
            val bound = alloc<sockaddr_in>()
            val boundLen = alloc<socklen_tVar>().apply { value = sizeOf<sockaddr_in>().convert() }
            if (getsockname(listenFd, bound.ptr.reinterpret(), boundLen.ptr) != 0) {
                val e = errno; close(listenFd); error("Could not read bound port (errno=$e)")
            }
            val netPort = bound.sin_port.toInt() and 0xFFFF
            assignedPort = ((netPort and 0xFF) shl 8) or ((netPort ushr 8) and 0xFF)
        } finally {
            freeaddrinfo(first)
        }
    }

    val fd = listenFd
    val fdLock = LocalSetupMonitor()
    var closeRequested = false
    var fdClosed = false
    val activeClientFds = mutableSetOf<Int>()
    val connectionSlots = Semaphore(LAN_PAIRING_MAX_CONCURRENT_CONNECTIONS)

    fun shutdownActiveClientsLocked() {
        for (cfd in activeClientFds) {
            shutdown(cfd, SHUT_RDWR)
        }
    }

    fun closeListenFdOnce() {
        withSetupLock(fdLock) {
            closeRequested = true
            shutdownActiveClientsLocked()
            if (!fdClosed) {
                fdClosed = true
                close(fd)
            }
        }
    }

    val job = scope.launch(Dispatchers.IO) {
        try {
            memScoped {
                val pfd = alloc<pollfd>()
                while (isActive && !withSetupLock(fdLock) { closeRequested }) {
                    pfd.fd = fd
                    pfd.events = POLLIN.toShort()
                    pfd.revents = 0
                    val rc = poll(pfd.ptr, 1u, 250)
                    if (rc < 0) {
                        if (errno == EINTR) continue
                        break
                    }
                    if (rc == 0) continue
                    if (withSetupLock(fdLock) { closeRequested }) break
                    val revents = pfd.revents.toInt()
                    if ((revents and (POLLERR or POLLHUP or POLLNVAL)) != 0) break
                    if ((revents and POLLIN) == 0) continue
                    val clientFd = accept(fd, null, null)
                    if (clientFd < 0) continue
                    // Darwin/BSD inherits O_NONBLOCK onto accepted sockets; restore blocking mode with explicit timeouts.
                    val clientFlags = fcntl(clientFd, F_GETFL, 0)
                    if (clientFlags >= 0) {
                        fcntl(clientFd, F_SETFL, clientFlags and O_NONBLOCK.inv())
                    }
                    if (!connectionSlots.tryAcquire()) {
                        close(clientFd)
                        continue
                    }
                    val registered = withSetupLock(fdLock) {
                        if (closeRequested || fdClosed) {
                            false
                        } else {
                            activeClientFds.add(clientFd)
                            true
                        }
                    }
                    if (!registered) {
                        close(clientFd)
                        connectionSlots.release()
                        break
                    }
                    launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
                        try {
                            if (isActive && !withSetupLock(fdLock) { closeRequested }) {
                                handlePosixClient(clientFd, state)
                            }
                        } finally {
                            withSetupLock(fdLock) {
                                activeClientFds.remove(clientFd)
                            }
                            close(clientFd)
                            connectionSlots.release()
                        }
                    }
                }
            }
        } finally {
            closeListenFdOnce()
        }
    }

    // Fallback single-owner POSIX fd teardown if the scope was already cancelled before the loop started.
    job.invokeOnCompletion { closeListenFdOnce() }

    return object : LanPairingServerHandle {
        override val boundAddress: String = bindAddress
        override val boundPort: Int = assignedPort
        override fun close() {
            withSetupLock(fdLock) {
                if (!closeRequested) {
                    closeRequested = true
                    if (!fdClosed) {
                        shutdown(fd, SHUT_RDWR)
                    }
                }
                shutdownActiveClientsLocked()
            }
            job.cancel()
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private suspend fun handlePosixClient(fd: Int, state: LanPairingCourierState) {
    currentCoroutineContext().ensureActive()
    val deadline = TimeSource.Monotonic.markNow() + LAN_PAIRING_CONNECTION_DEADLINE
    applySocketTimeoutsMillis(fd, LAN_PAIRING_CONNECTION_DEADLINE.inWholeMilliseconds)
    val magic = readPosixLine(fd, 32, deadline) ?: run { currentCoroutineContext().ensureActive(); return }
    if (magic != LAN_PAIRING_PROTOCOL_MAGIC) return
    val token = readPosixLine(fd, 64, deadline) ?: run { currentCoroutineContext().ensureActive(); return }
    val verbWire = readPosixLine(fd, 32, deadline) ?: run { currentCoroutineContext().ensureActive(); return }
    val lenStr = readPosixLine(fd, 16, deadline) ?: run { currentCoroutineContext().ensureActive(); return }
    val len = lenStr.toIntOrNull() ?: return
    // Validate TTL, token, verb, and verb-specific payload cap BEFORE reading/allocating body.
    val response = when (val check = state.validateHeader(token, verbWire, len)) {
        is LanPairingHeaderValidation.Rejected -> check.response
        is LanPairingHeaderValidation.Accepted -> {
            val payload = readPosixExact(fd, len, deadline) ?: run { currentCoroutineContext().ensureActive(); return }
            try {
                val remainingWait = ((-deadline.elapsedNow()).inWholeMilliseconds - 1_500L)
                    .coerceIn(0L, LAN_PAIRING_LONG_POLL_WAIT_MILLIS)
                state.handleValidatedRequestAwaiting(check.verb, payload, remainingWait)
            } finally {
                payload.fill(0)
            }
        }
    }
    currentCoroutineContext().ensureActive()
    sendPosixAll(fd, response, deadline)
}

@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun executeLanPairingClientRequest(
    invite: LocalLanPairingInviteV1,
    verb: LanPairingVerb,
    payload: ByteArray,
): LanPairingClientResult = withContext(Dispatchers.IO) {
    if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(invite.hostAddress)) {
        return@withContext LanPairingClientResult.Failed("Host address is not a private LAN IPv4 address")
    }
    try {
        memScoped {
            val hints = alloc<addrinfo>()
            memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
            hints.ai_family = AF_INET
            hints.ai_socktype = SOCK_STREAM
            val resPtr = alloc<CPointerVar<addrinfo>>()
            if (getaddrinfo(invite.hostAddress, invite.hostPort.toString(), hints.ptr, resPtr.ptr) != 0 || resPtr.value == null) {
                return@memScoped LanPairingClientResult.Failed("Could not resolve Master LAN address")
            }
            val first = resPtr.value!!
            var fd = -1
            val clientFdLock = LocalSetupMonitor()
            var activeFd = -1
            val cancelWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    withSetupLock(clientFdLock) {
                        if (activeFd >= 0) shutdown(activeFd, SHUT_RDWR)
                    }
                }
            }
            try {
                val connectDeadline = TimeSource.Monotonic.markNow() + 5.seconds
                var cursor: CPointer<addrinfo>? = first
                while (cursor != null) {
                    coroutineContext.ensureActive()
                    val ai = cursor.pointed
                    val candidate = socket(ai.ai_family, ai.ai_socktype, ai.ai_protocol)
                    if (candidate < 0) { cursor = ai.ai_next; continue }
                    var transferred = false
                    try {
                        val one = alloc<IntVar>().apply { value = 1 }
                        setsockopt(candidate, SOL_SOCKET, SO_NOSIGPIPE, one.ptr, sizeOf<IntVar>().convert())
                        val origFlags = fcntl(candidate, F_GETFL, 0)
                        if (origFlags >= 0) fcntl(candidate, F_SETFL, origFlags or O_NONBLOCK)
                        val rc = connect(candidate, ai.ai_addr, ai.ai_addrlen)
                        val ok = if (rc == 0) true else if (errno == EINPROGRESS) {
                            val pfd = alloc<pollfd>().apply { this.fd = candidate; this.events = POLLOUT.toShort(); this.revents = 0 }
                            var pollRc: Int
                            while (true) {
                                coroutineContext.ensureActive()
                                val remainingMs = (-connectDeadline.elapsedNow()).inWholeMilliseconds
                                if (remainingMs <= 0L) {
                                    pollRc = 0
                                    break
                                }
                                pollRc = poll(pfd.ptr, 1u, remainingMs.coerceAtMost(250L).toInt())
                                if (pollRc == 0) continue
                                if (pollRc < 0 && errno == EINTR) continue
                                break
                            }
                            if (pollRc > 0) {
                                val soErr = alloc<IntVar>()
                                val len = alloc<socklen_tVar>().apply { value = sizeOf<IntVar>().convert() }
                                getsockopt(candidate, SOL_SOCKET, SO_ERROR, soErr.ptr, len.ptr) == 0 && soErr.value == 0
                            } else false
                        } else false
                        if (ok) {
                            if (origFlags >= 0) fcntl(candidate, F_SETFL, origFlags and O_NONBLOCK.inv())
                            fd = candidate
                            transferred = true
                            withSetupLock(clientFdLock) { activeFd = candidate }
                            coroutineContext.ensureActive()
                            break
                        }
                    } finally {
                        if (!transferred) close(candidate)
                    }
                    cursor = ai.ai_next
                }
                if (fd < 0) return@memScoped LanPairingClientResult.Failed("Could not connect to Master pairing endpoint")
                val deadline = TimeSource.Monotonic.markNow() + LAN_PAIRING_CONNECTION_DEADLINE
                applySocketTimeoutsMillis(fd, LAN_PAIRING_CONNECTION_DEADLINE.inWholeMilliseconds)
                val requestBytes = encodeLanPairingRequest(invite.pairingToken, verb, payload)
                if (!sendPosixAll(fd, requestBytes, deadline)) {
                    coroutineContext.ensureActive()
                    return@memScoped LanPairingClientResult.Failed("Failed sending pairing frame")
                }
                val status = readPosixLine(fd, 32, deadline)
                    ?: run { coroutineContext.ensureActive(); return@memScoped LanPairingClientResult.Failed("Empty reply from Master") }
                val lenStr = readPosixLine(fd, 16, deadline)
                    ?: run { coroutineContext.ensureActive(); return@memScoped LanPairingClientResult.Failed("Truncated reply length") }
                val len = lenStr.toIntOrNull()?.takeIf { it in 0..LAN_PAIRING_MAX_FRAME_BYTES }
                    ?: return@memScoped LanPairingClientResult.Failed("Invalid reply length")
                val body = readPosixExact(fd, len, deadline)
                    ?: run { coroutineContext.ensureActive(); return@memScoped LanPairingClientResult.Failed("Truncated reply body") }
                when (status) {
                    "OK" -> LanPairingClientResult.Ok(body)
                    "PENDING" -> LanPairingClientResult.Pending
                    "EXPIRED" -> LanPairingClientResult.Failed("Pairing session expired on Master. Start a new pairing session on the Master.")
                    "UNAUTHORIZED" -> LanPairingClientResult.Failed("Pairing token rejected by Master")
                    else -> LanPairingClientResult.Failed("Master returned $status")
                }
            } finally {
                withSetupLock(clientFdLock) { activeFd = -1 }
                cancelWatcher.cancel()
                if (fd >= 0) close(fd)
                freeaddrinfo(first)
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        coroutineContext.ensureActive()
        LanPairingClientResult.Failed(e.message ?: "LAN pairing exchange failed")
    }
}

@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun probeLanPairingEndpointInfo(
    hostAddress: String,
    port: Int,
): LanPairingClientResult {
    if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(hostAddress) || port !in 1..65535) {
        return LanPairingClientResult.Failed("Enter a valid private LAN IPv4 address and port")
    }
    return withContext(Dispatchers.IO) {
        try {
            memScoped {
                val hints = alloc<addrinfo>()
                memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
                hints.ai_family = AF_INET
                hints.ai_socktype = SOCK_STREAM
                val resPtr = alloc<CPointerVar<addrinfo>>()
                if (getaddrinfo(hostAddress, port.toString(), hints.ptr, resPtr.ptr) != 0 || resPtr.value == null) {
                    return@memScoped LanPairingClientResult.Failed("Could not resolve Master address")
                }
                val first = resPtr.value!!
                var fd = -1
                val probeFdLock = LocalSetupMonitor()
                var activeFd = -1
                val cancelWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        withSetupLock(probeFdLock) {
                            if (activeFd >= 0) shutdown(activeFd, SHUT_RDWR)
                        }
                    }
                }
                try {
                    val ai = first.pointed
                    val candidate = socket(ai.ai_family, ai.ai_socktype, ai.ai_protocol)
                    if (candidate < 0) return@memScoped LanPairingClientResult.Failed("Socket error")
                    // Assign `fd` immediately so any CancellationException during connect/poll closes it in `finally`.
                    fd = candidate
                    withSetupLock(probeFdLock) { activeFd = candidate }
                    val one = alloc<IntVar>().apply { value = 1 }
                    setsockopt(candidate, SOL_SOCKET, SO_NOSIGPIPE, one.ptr, sizeOf<IntVar>().convert())
                    val origFlags = fcntl(candidate, F_GETFL, 0)
                    if (origFlags >= 0) fcntl(candidate, F_SETFL, origFlags or O_NONBLOCK)
                    val connectDeadline = TimeSource.Monotonic.markNow() + 4.seconds
                    val rc = connect(candidate, ai.ai_addr, ai.ai_addrlen)
                    val connected = if (rc == 0) true else if (errno == EINPROGRESS) {
                        val pfd = alloc<pollfd>().apply { this.fd = candidate; this.events = POLLOUT.toShort(); this.revents = 0 }
                        var pollRc: Int
                        while (true) {
                            coroutineContext.ensureActive()
                            val remainingMs = (-connectDeadline.elapsedNow()).inWholeMilliseconds
                            if (remainingMs <= 0L) {
                                pollRc = 0
                                break
                            }
                            pollRc = poll(pfd.ptr, 1u, remainingMs.coerceAtMost(250L).toInt())
                            if (pollRc == 0) continue
                            if (pollRc < 0 && errno == EINTR) continue
                            break
                        }
                        if (pollRc > 0) {
                            val soErr = alloc<IntVar>()
                            val len = alloc<socklen_tVar>().apply { value = sizeOf<IntVar>().convert() }
                            getsockopt(candidate, SOL_SOCKET, SO_ERROR, soErr.ptr, len.ptr) == 0 && soErr.value == 0
                        } else false
                    } else false
                    if (!connected) {
                        return@memScoped LanPairingClientResult.Failed("Could not reach Master at $hostAddress:$port")
                    }
                    if (origFlags >= 0) fcntl(candidate, F_SETFL, origFlags and O_NONBLOCK.inv())
                    coroutineContext.ensureActive()
                    val deadline = TimeSource.Monotonic.markNow() + LAN_PAIRING_CONNECTION_DEADLINE
                    applySocketTimeoutsMillis(fd, 4_000L)
                    val req = encodeLanPairingRequest(LAN_PAIRING_PROBE_TOKEN, LanPairingVerb.GET_INFO, ByteArray(0))
                    if (!sendPosixAll(fd, req, deadline)) {
                        coroutineContext.ensureActive()
                        return@memScoped LanPairingClientResult.Failed("Send failed")
                    }
                    val status = readPosixLine(fd, 32, deadline)
                        ?: run { coroutineContext.ensureActive(); return@memScoped LanPairingClientResult.Failed("No reply") }
                    val lenStr = readPosixLine(fd, 16, deadline)
                        ?: run { coroutineContext.ensureActive(); return@memScoped LanPairingClientResult.Failed("No length") }
                    val len = lenStr.toIntOrNull()?.takeIf { it in 0..4096 }
                        ?: return@memScoped LanPairingClientResult.Failed("Bad length")
                    val body = readPosixExact(fd, len, deadline)
                        ?: run { coroutineContext.ensureActive(); return@memScoped LanPairingClientResult.Failed("Truncated body") }
                    if (status == "OK") LanPairingClientResult.Ok(body) else LanPairingClientResult.Failed("Master returned $status")
                } finally {
                    withSetupLock(probeFdLock) { activeFd = -1 }
                    cancelWatcher.cancel()
                    if (fd >= 0) close(fd)
                    freeaddrinfo(first)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            LanPairingClientResult.Failed(e.message ?: "Could not reach Master")
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun applySocketTimeoutsMillis(fd: Int, millis: Long) = memScoped {
    val safeMs = millis.coerceAtLeast(1L)
    val one = alloc<IntVar>().apply { value = 1 }
    setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, one.ptr, sizeOf<IntVar>().convert())
    val tv = alloc<timeval>().apply {
        tv_sec = (safeMs / 1_000L).convert()
        tv_usec = ((safeMs % 1_000L) * 1_000L).convert()
    }
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, tv.ptr, sizeOf<timeval>().convert())
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, tv.ptr, sizeOf<timeval>().convert())
}

@OptIn(ExperimentalForeignApi::class)
private fun applyRecvTimeoutToDeadline(fd: Int, deadline: TimeMark): Boolean = memScoped {
    val remainingMs = (-deadline.elapsedNow()).inWholeMilliseconds
    if (remainingMs <= 0L) return false
    val tv = alloc<timeval>().apply {
        tv_sec = (remainingMs / 1_000L).convert()
        tv_usec = ((remainingMs % 1_000L) * 1_000L).convert()
    }
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, tv.ptr, sizeOf<timeval>().convert())
    true
}

@OptIn(ExperimentalForeignApi::class)
private fun applySendTimeoutToDeadline(fd: Int, deadline: TimeMark): Boolean = memScoped {
    val remainingMs = (-deadline.elapsedNow()).inWholeMilliseconds
    if (remainingMs <= 0L) return false
    val tv = alloc<timeval>().apply {
        tv_sec = (remainingMs / 1_000L).convert()
        tv_usec = ((remainingMs % 1_000L) * 1_000L).convert()
    }
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, tv.ptr, sizeOf<timeval>().convert())
    true
}

@OptIn(ExperimentalForeignApi::class)
private fun sendPosixAll(fd: Int, bytes: ByteArray, deadline: TimeMark): Boolean {
    if (bytes.isEmpty()) return true
    bytes.usePinned { pinned ->
        var offset = 0
        while (offset < bytes.size) {
            if (!applySendTimeoutToDeadline(fd, deadline)) return false
            val sent = send(fd, pinned.addressOf(offset), (bytes.size - offset).convert(), 0).toLong()
            if (sent < 0) {
                if (errno == EINTR) continue
                return false
            }
            if (sent == 0L) return false
            offset += sent.toInt()
        }
    }
    return true
}

@OptIn(ExperimentalForeignApi::class)
private fun readPosixLine(fd: Int, maxLength: Int, deadline: TimeMark): String? {
    val out = ByteArray(maxLength)
    var contentCount = 0
    var rawCount = 0
    val maxRawBytes = maxLength + 2
    val single = ByteArray(1)
    single.usePinned { pinned ->
        while (rawCount < maxRawBytes) {
            if (!applyRecvTimeoutToDeadline(fd, deadline)) return null
            val n = recv(fd, pinned.addressOf(0), 1.convert(), 0).toLong()
            if (n < 0) {
                if (errno == EINTR) continue
                return null
            }
            if (n == 0L) return null
            rawCount++
            val b = single[0]
            if (b == '\n'.code.toByte()) return out.copyOf(contentCount).decodeToString()
            if (b == '\r'.code.toByte()) continue
            if (contentCount >= maxLength) return null
            out[contentCount++] = b
        }
    }
    return null
}

@OptIn(ExperimentalForeignApi::class)
private fun readPosixExact(fd: Int, length: Int, deadline: TimeMark): ByteArray? {
    if (length == 0) return ByteArray(0)
    val out = ByteArray(length)
    out.usePinned { pinned ->
        var offset = 0
        while (offset < length) {
            if (!applyRecvTimeoutToDeadline(fd, deadline)) return null
            val n = recv(fd, pinned.addressOf(offset), (length - offset).convert(), 0).toLong()
            if (n < 0) {
                if (errno == EINTR) continue
                return null
            }
            if (n == 0L) return null
            offset += n.toInt()
        }
    }
    return out
}
