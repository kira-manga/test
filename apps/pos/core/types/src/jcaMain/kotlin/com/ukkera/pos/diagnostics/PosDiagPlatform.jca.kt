package com.ukkera.pos.diagnostics

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

internal actual class PosDiagLock {
    private val monitor = Any()
    actual fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}

private fun readBoundedBody(stream: InputStream?, maxBytes: Int = 1024): String {
    if (stream == null) return ""
    return runCatching {
        stream.use { input ->
            val buf = ByteArray(maxBytes)
            var total = 0
            while (total < maxBytes) {
                val n = input.read(buf, total, maxBytes - total)
                if (n <= 0) break
                total += n
            }
            String(buf, 0, total, StandardCharsets.UTF_8)
        }
    }.getOrDefault("")
}

internal actual fun posDiagPostBatch(
    endpoint: String,
    token: String,
    payloadJson: ByteArray,
    timeoutMillis: Long,
): Int {
    val boundedTimeout = timeoutMillis.coerceIn(100L, 30_000L).toInt()
    val gzipped = ByteArrayOutputStream(payloadJson.size.coerceAtMost(32_768)).use { baos ->
        GZIPOutputStream(baos).use { gz -> gz.write(payloadJson) }
        baos.toByteArray()
    }
    val conn = (URI(endpoint).toURL().openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = boundedTimeout.coerceAtMost(5_000)
        readTimeout = boundedTimeout
        useCaches = false
        setRequestProperty("User-Agent", "UkkeraPOS-Diag/1.0")
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("Content-Encoding", "gzip")
        setRequestProperty("X-Ukkera-Log-Token", token)
        setFixedLengthStreamingMode(gzipped.size)
    }
    return try {
        conn.outputStream.use { it.write(gzipped) }
        val code = conn.responseCode
        val contentType = conn.contentType
        val proxyErr = conn.getHeaderField("X-Oblien-Error-Status")
            ?: conn.getHeaderField("x-oblien-error-status")
        val body = if (code in 200..299) {
            readBoundedBody(runCatching { conn.inputStream }.getOrNull())
        } else {
            runCatching { conn.errorStream?.close() }
            ""
        }
        PosDiagDeliveryValidator.validate(code, contentType, proxyErr, body)
    } finally {
        conn.disconnect()
    }
}

private val jcaDiagExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
    Thread(r, "ukkera-pos-diag").apply { isDaemon = true }
}

private val jcaFatalFlushExecutor = Executors.newCachedThreadPool { r ->
    Thread(r, "ukkera-pos-diag-fatal").apply { isDaemon = true }
}

internal actual fun posDiagSchedulePeriodic(intervalMillis: Long, task: () -> Unit) {
    val period = intervalMillis.coerceAtLeast(1_000L)
    jcaDiagExecutor.scheduleWithFixedDelay(
        { runCatching(task) },
        period,
        period,
        TimeUnit.MILLISECONDS,
    )
}

internal actual fun posDiagRunAsync(task: () -> Unit): Boolean = try {
    jcaDiagExecutor.execute { runCatching(task) }
    true
} catch (_: Throwable) {
    false
}

internal actual fun posDiagRunBoundedSync(timeoutMillis: Long, task: () -> Int): Int {
    val boundedMs = timeoutMillis.coerceIn(50L, 15_000L)
    val future = try {
        jcaFatalFlushExecutor.submit<Int> { runCatching(task).getOrDefault(-1) }
    } catch (_: Throwable) {
        return runCatching(task).getOrDefault(-1)
    }
    return try {
        future.get(boundedMs, TimeUnit.MILLISECONDS)
    } catch (_: java.util.concurrent.TimeoutException) {
        future.cancel(true)
        -408
    } catch (_: Throwable) {
        future.cancel(true)
        -1
    }
}

internal actual fun posDiagSleepBriefMillis(millis: Long) {
    try {
        Thread.sleep(millis.coerceIn(1L, 50L))
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
    }
}
