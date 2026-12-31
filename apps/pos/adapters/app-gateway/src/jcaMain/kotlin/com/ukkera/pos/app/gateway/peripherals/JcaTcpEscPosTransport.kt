package com.ukkera.pos.app.gateway.peripherals

import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralUncertainCause
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real JVM / Android `java.net.Socket` ESC/POS TCP/IP port 9100 transport (#731, #202).
 *
 * Distinguishes strictly between:
 * - Pre-connect failures (`UnknownHostException`, `ConnectException`, connect timeout) -> [LocalPeripheralActionResult.FailedBeforeDispatch]
 * - Post-connect write/flush failures (after payload bytes may have entered the printer) -> [LocalPeripheralActionResult.Uncertain]
 */
internal object JcaTcpEscPosTransport {
    suspend fun send(
        host: String,
        port: Int,
        payload: ByteArray,
        connectTimeoutMs: Int,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty() || port !in 1..65_535) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("Invalid TCP printer endpoint '$host:$port'.")
        }
        val boundedConnectMs = connectTimeoutMs.coerceIn(250, 15_000)
        val boundedWriteMs = writeTimeoutMs.coerceIn(250, 30_000)
        val socket = Socket()
        var connected = false
        val finished = AtomicBoolean(false)
        val writeTimedOut = AtomicBoolean(false)
        // Socket.soTimeout only bounds read(), never OutputStream.write(). Enforce a hard deadline
        // watchdog for connect + write + flush and immediately close the socket on cancellation.
        val watchdog = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                delay(boundedConnectMs.toLong() + boundedWriteMs.toLong())
                if (!finished.get()) {
                    writeTimedOut.set(true)
                    runCatching { socket.close() }
                }
            } finally {
                if (!finished.get()) {
                    runCatching { socket.close() }
                }
            }
        }
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = boundedWriteMs
            socket.connect(InetSocketAddress(cleanHost, port), boundedConnectMs)
            connected = true
            val out = socket.getOutputStream()
            out.write(payload)
            out.flush()
            runCatching { socket.shutdownOutput() }
            LocalPeripheralActionResult.Acknowledged("TCP $cleanHost:$port", payload.size)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: SocketTimeoutException) {
            if (!currentCoroutineContext().isActive) {
                throw CancellationException("TCP printer transfer cancelled", e)
            }
            if (!connected) {
                LocalPeripheralActionResult.FailedBeforeDispatch(
                    "Timed out connecting to printer $cleanHost:$port (${e.message ?: "connect timeout"}).",
                )
            } else {
                LocalPeripheralActionResult.Uncertain(
                    LocalPeripheralUncertainCause.LOST_RESPONSE,
                    "Socket timeout while transmitting to $cleanHost:$port: ${e.message ?: "write timeout"}",
                )
            }
        } catch (e: IOException) {
            if (!currentCoroutineContext().isActive) {
                throw CancellationException("TCP printer transfer cancelled", e)
            }
            if (!connected) {
                LocalPeripheralActionResult.FailedBeforeDispatch(
                    "Could not connect to printer $cleanHost:$port: ${e.message ?: e::class.simpleName}",
                )
            } else if (writeTimedOut.get()) {
                LocalPeripheralActionResult.Uncertain(
                    LocalPeripheralUncertainCause.LOST_RESPONSE,
                    "Write timeout after ${boundedWriteMs}ms while transmitting to $cleanHost:$port.",
                )
            } else {
                LocalPeripheralActionResult.Uncertain(
                    LocalPeripheralUncertainCause.DISCONNECTED,
                    "Connection interrupted after dispatch started on $cleanHost:$port: ${e.message ?: e::class.simpleName}",
                )
            }
        } catch (e: SecurityException) {
            LocalPeripheralActionResult.FailedBeforeDispatch(
                "Network socket permission denied for $cleanHost:$port: ${e.message ?: "security exception"}",
            )
        } catch (e: IllegalArgumentException) {
            LocalPeripheralActionResult.FailedBeforeDispatch(
                "Invalid TCP printer address '$cleanHost:$port': ${e.message ?: "illegal argument"}",
            )
        } finally {
            finished.set(true)
            watchdog.cancel()
            runCatching { socket.close() }
        }
    }
}
