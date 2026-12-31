package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal actual fun startLanPairingServer(
    bindAddress: String,
    state: LanPairingCourierState,
    scope: CoroutineScope,
): LanPairingServerHandle {
    require(LocalLanPairingInviteV1.isAllowedLanInviteHost(bindAddress)) {
        "Pairing server bind address must be a private LAN or loopback IPv4 address"
    }
    val server = ServerSocket(0, 8, InetAddress.getByName(bindAddress)).apply {
        soTimeout = 250
    }
    val connectionSlots = Semaphore(LAN_PAIRING_MAX_CONCURRENT_CONNECTIONS)
    val job = scope.launch(Dispatchers.IO) {
        try {
            while (isActive && !server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Exception) {
                    break
                }
                if (!connectionSlots.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
                    try {
                        if (isActive) handleJcaClient(client, state)
                    } finally {
                        runCatching { client.close() }
                        connectionSlots.release()
                    }
                }
            }
        } finally {
            runCatching { server.close() }
        }
    }
    // Fallback close if the parent scope was already cancelled before the accept loop started.
    job.invokeOnCompletion { runCatching { server.close() } }
    return object : LanPairingServerHandle {
        override val boundAddress: String = bindAddress
        override val boundPort: Int = server.localPort
        override fun close() {
            runCatching { server.close() }
            job.cancel()
        }
    }
}

private suspend fun handleJcaClient(socket: Socket, state: LanPairingCourierState): Unit = coroutineScope {
    val finished = AtomicBoolean(false)
    val deadlineWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            delay(LAN_PAIRING_CONNECTION_DEADLINE)
            if (!finished.get()) runCatching { socket.close() }
        } finally {
            if (!finished.get()) runCatching { socket.close() }
        }
    }
    try {
        val deadline = TimeSource.Monotonic.markNow() + LAN_PAIRING_CONNECTION_DEADLINE
        socket.soTimeout = LAN_PAIRING_CONNECTION_DEADLINE.inWholeMilliseconds.toInt()
        val input = BufferedInputStream(socket.getInputStream())
        val magic = readBoundedLine(socket, input, 32, deadline) ?: return@coroutineScope
        if (magic != LAN_PAIRING_PROTOCOL_MAGIC) return@coroutineScope
        val token = readBoundedLine(socket, input, 64, deadline) ?: return@coroutineScope
        val verbWire = readBoundedLine(socket, input, 32, deadline) ?: return@coroutineScope
        val lengthStr = readBoundedLine(socket, input, 16, deadline) ?: return@coroutineScope
        val length = lengthStr.toIntOrNull() ?: return@coroutineScope
        // Validate TTL, token, verb, and verb-specific payload cap BEFORE reading/allocating body.
        val response = when (val check = state.validateHeader(token, verbWire, length)) {
            is LanPairingHeaderValidation.Rejected -> check.response
            is LanPairingHeaderValidation.Accepted -> {
                val payload = readExactBytes(socket, input, length, deadline) ?: return@coroutineScope
                try {
                    val remainingWait = ((-deadline.elapsedNow()).inWholeMilliseconds - 1_500L)
                        .coerceIn(0L, LAN_PAIRING_LONG_POLL_WAIT_MILLIS)
                    state.handleValidatedRequestAwaiting(check.verb, payload, remainingWait)
                } finally {
                    payload.fill(0)
                }
            }
        }
        if (!applyRemainingTimeout(socket, deadline)) return@coroutineScope
        val output = socket.getOutputStream()
        output.write(response)
        output.flush()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        coroutineContext.ensureActive()
    } finally {
        finished.set(true)
        deadlineWatcher.cancel()
    }
}

internal actual suspend fun executeLanPairingClientRequest(
    invite: LocalLanPairingInviteV1,
    verb: LanPairingVerb,
    payload: ByteArray,
): LanPairingClientResult {
    if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(invite.hostAddress)) {
        return LanPairingClientResult.Failed("Host address is not a private LAN IPv4 address")
    }
    return executeLanPairingSocketExchange(
        hostAddress = invite.hostAddress,
        port = invite.hostPort,
        connectTimeoutMs = 5_000,
        token = invite.pairingToken,
        verb = verb,
        payload = payload,
        maxResponseBytes = LAN_PAIRING_MAX_FRAME_BYTES,
        emptyReplyError = "Empty reply from Master",
        truncatedLengthError = "Truncated reply length",
        invalidLengthError = "Invalid reply length",
        truncatedBodyError = "Truncated reply body",
        defaultFailureError = "LAN pairing exchange failed",
        mapStatus = { status, body ->
            when (status) {
                "OK" -> LanPairingClientResult.Ok(body)
                "PENDING" -> LanPairingClientResult.Pending
                "EXPIRED" -> LanPairingClientResult.Failed("Pairing session expired on Master. Start a new pairing session on the Master.")
                "UNAUTHORIZED" -> LanPairingClientResult.Failed("Pairing token rejected by Master")
                else -> LanPairingClientResult.Failed("Master returned $status")
            }
        },
    )
}

internal actual suspend fun probeLanPairingEndpointInfo(
    hostAddress: String,
    port: Int,
): LanPairingClientResult {
    if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(hostAddress) || port !in 1..65535) {
        return LanPairingClientResult.Failed("Enter a valid private LAN IPv4 address and port")
    }
    return executeLanPairingSocketExchange(
        hostAddress = hostAddress,
        port = port,
        connectTimeoutMs = 4_000,
        token = LAN_PAIRING_PROBE_TOKEN,
        verb = LanPairingVerb.GET_INFO,
        payload = ByteArray(0),
        maxResponseBytes = 4096,
        emptyReplyError = "No response from Master",
        truncatedLengthError = "Invalid response from Master",
        invalidLengthError = "Invalid response length",
        truncatedBodyError = "Incomplete response from Master",
        defaultFailureError = "Could not reach Master at $hostAddress:$port",
        mapStatus = { status, body ->
            if (status == "OK") LanPairingClientResult.Ok(body) else LanPairingClientResult.Failed("Master returned $status")
        },
    )
}

private suspend fun executeLanPairingSocketExchange(
    hostAddress: String,
    port: Int,
    connectTimeoutMs: Int,
    token: String,
    verb: LanPairingVerb,
    payload: ByteArray,
    maxResponseBytes: Int,
    emptyReplyError: String,
    truncatedLengthError: String,
    invalidLengthError: String,
    truncatedBodyError: String,
    defaultFailureError: String,
    mapStatus: (status: String, body: ByteArray) -> LanPairingClientResult,
): LanPairingClientResult = withContext(Dispatchers.IO) {
    try {
        val deadline = TimeSource.Monotonic.markNow() + LAN_PAIRING_CONNECTION_DEADLINE
        Socket().use { socket ->
            val finished = AtomicBoolean(false)
            val cancelWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    delay(LAN_PAIRING_CONNECTION_DEADLINE)
                    if (!finished.get()) runCatching { socket.close() }
                } finally {
                    if (!finished.get()) runCatching { socket.close() }
                }
            }
            try {
                socket.soTimeout = LAN_PAIRING_CONNECTION_DEADLINE.inWholeMilliseconds.toInt()
                socket.connect(InetSocketAddress(InetAddress.getByName(hostAddress), port), connectTimeoutMs)
                val frame = encodeLanPairingRequest(token, verb, payload)
                val out = socket.getOutputStream()
                out.write(frame)
                out.flush()

                val input = BufferedInputStream(socket.getInputStream())
                val status = readBoundedLine(socket, input, 32, deadline)
                    ?: run { coroutineContext.ensureActive(); return@withContext LanPairingClientResult.Failed(emptyReplyError) }
                val lengthStr = readBoundedLine(socket, input, 16, deadline)
                    ?: run { coroutineContext.ensureActive(); return@withContext LanPairingClientResult.Failed(truncatedLengthError) }
                val length = lengthStr.toIntOrNull()?.takeIf { it in 0..maxResponseBytes }
                    ?: return@withContext LanPairingClientResult.Failed(invalidLengthError)
                val body = readExactBytes(socket, input, length, deadline)
                    ?: run { coroutineContext.ensureActive(); return@withContext LanPairingClientResult.Failed(truncatedBodyError) }
                mapStatus(status, body)
            } finally {
                finished.set(true)
                cancelWatcher.cancel()
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        coroutineContext.ensureActive()
        LanPairingClientResult.Failed(e.message ?: defaultFailureError)
    }
}

private fun applyRemainingTimeout(socket: Socket, deadline: TimeMark): Boolean {
    val remainingMs = (-deadline.elapsedNow()).inWholeMilliseconds
    if (remainingMs <= 0L) return false
    socket.soTimeout = remainingMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return true
}

private fun readBoundedLine(socket: Socket, input: InputStream, maxLength: Int, deadline: TimeMark): String? {
    val buf = ByteArrayOutputStream(minOf(maxLength, 64))
    var contentCount = 0
    var rawCount = 0
    val maxRawBytes = maxLength + 2 // Allow at most maxLength bytes plus optional \r and \n.
    while (rawCount < maxRawBytes) {
        if (!applyRemainingTimeout(socket, deadline)) return null
        val b = input.read()
        if (b < 0) return null
        rawCount++
        if (b == '\n'.code) return buf.toByteArray().decodeToString()
        if (b == '\r'.code) continue
        if (contentCount >= maxLength) return null
        buf.write(b)
        contentCount++
    }
    return null
}

private fun readExactBytes(socket: Socket, input: InputStream, length: Int, deadline: TimeMark): ByteArray? {
    if (length == 0) return ByteArray(0)
    val out = ByteArray(length)
    var read = 0
    while (read < length) {
        if (!applyRemainingTimeout(socket, deadline)) return null
        val n = input.read(out, read, length - read)
        if (n <= 0) return null
        read += n
    }
    return out
}
