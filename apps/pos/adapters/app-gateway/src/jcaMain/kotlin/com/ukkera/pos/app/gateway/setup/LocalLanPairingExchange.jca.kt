package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

internal actual fun startLanPairingServer(
    bindAddress: String,
    state: LanPairingCourierState,
    scope: CoroutineScope,
): LanPairingServerHandle {
    require(LocalLanPairingInviteV1.isAllowedLanInviteHost(bindAddress)) {
        "Pairing server bind address must be a private LAN or loopback IPv4 address"
    }
    val server = ServerSocket(0, 8, InetAddress.getByName(bindAddress))
    val job = scope.launch(Dispatchers.IO) {
        try {
            while (isActive && !server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                launch(Dispatchers.IO) {
                    handleJcaClient(client, state)
                }
            }
        } finally {
            runCatching { server.close() }
        }
    }
    return object : LanPairingServerHandle {
        override val boundAddress: String = bindAddress
        override val boundPort: Int = server.localPort
        override fun close() {
            runCatching { server.close() }
            job.cancel()
        }
    }
}

private fun handleJcaClient(socket: Socket, state: LanPairingCourierState) {
    socket.use { s ->
        runCatching {
            s.soTimeout = 10_000
            val input = BufferedInputStream(s.getInputStream())
            val magic = readBoundedLine(input, 32) ?: return
            if (magic != LAN_PAIRING_PROTOCOL_MAGIC) return
            val token = readBoundedLine(input, 64) ?: return
            val verb = readBoundedLine(input, 32) ?: return
            val lengthStr = readBoundedLine(input, 16) ?: return
            val length = lengthStr.toIntOrNull() ?: return
            if (length < 0 || length > LAN_PAIRING_MAX_FRAME_BYTES) return
            val payload = readExactBytes(input, length) ?: return
            val response = state.handleRequest(token, verb, payload)
            val output = s.getOutputStream()
            output.write(response)
            output.flush()
        }
    }
}

internal actual suspend fun executeLanPairingClientRequest(
    invite: LocalLanPairingInviteV1,
    verb: LanPairingVerb,
    payload: ByteArray,
): LanPairingClientResult = withContext(Dispatchers.IO) {
    if (!LocalLanPairingInviteV1.isAllowedLanInviteHost(invite.hostAddress)) {
        return@withContext LanPairingClientResult.Failed("Host address is not a private LAN IPv4 address")
    }
    try {
        Socket().use { socket ->
            socket.soTimeout = 10_000
            socket.connect(InetSocketAddress(InetAddress.getByName(invite.hostAddress), invite.hostPort), 5_000)
            val frame = encodeLanPairingRequest(invite.pairingToken, verb, payload)
            val out = socket.getOutputStream()
            out.write(frame)
            out.flush()

            val input = BufferedInputStream(socket.getInputStream())
            val status = readBoundedLine(input, 32) ?: return@withContext LanPairingClientResult.Failed("Empty reply from Master")
            val lengthStr = readBoundedLine(input, 16) ?: return@withContext LanPairingClientResult.Failed("Truncated reply length")
            val length = lengthStr.toIntOrNull()?.takeIf { it in 0..LAN_PAIRING_MAX_FRAME_BYTES }
                ?: return@withContext LanPairingClientResult.Failed("Invalid reply length")
            val body = readExactBytes(input, length) ?: return@withContext LanPairingClientResult.Failed("Truncated reply body")
            when (status) {
                "OK" -> LanPairingClientResult.Ok(body)
                "PENDING" -> LanPairingClientResult.Pending
                "UNAUTHORIZED" -> LanPairingClientResult.Failed("Pairing token rejected by Master")
                else -> LanPairingClientResult.Failed("Master returned $status")
            }
        }
    } catch (e: Exception) {
        LanPairingClientResult.Failed(e.message ?: "LAN pairing exchange failed")
    }
}

private fun readBoundedLine(input: InputStream, maxLength: Int): String? {
    val buf = ByteArrayOutputStream(minOf(maxLength, 64))
    var count = 0
    while (count <= maxLength) {
        val b = input.read()
        if (b < 0) return null
        if (b == '\n'.code) return buf.toByteArray().decodeToString()
        if (b != '\r'.code) {
            buf.write(b)
            count++
        }
    }
    return null
}

private fun readExactBytes(input: InputStream, length: Int): ByteArray? {
    if (length == 0) return ByteArray(0)
    val out = ByteArray(length)
    var read = 0
    while (read < length) {
        val n = input.read(out, read, length - read)
        if (n <= 0) return null
        read += n
    }
    return out
}
