package com.ukkera.pos.diagnostics

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

internal actual class PosDiagLock {
    private val monitor = Any()
    actual fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}

internal actual fun posDiagNowMillis(): Long = System.currentTimeMillis()

internal actual fun posDiagPlatformName(): String {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        os.contains("win") -> "WINDOWS"
        os.contains("mac") || os.contains("darwin") -> "MACOS"
        os.contains("linux") -> "LINUX"
        else -> "JVM"
    }
}

internal actual fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent) {
    if (level == PosDiagLevel.TRACE || level == PosDiagLevel.DEBUG) return
    val lat = event.latencyMs?.let { " ${it}ms" }.orEmpty()
    val corr = if (event.correlationId.isNotEmpty()) " corr=${event.correlationId}" else ""
    val err = if (event.error.isNotEmpty()) " err=${event.error}" else ""
    val fields = if (event.fields.isNotEmpty()) " ${event.fields}" else ""
    System.err.println(
        "[UkkeraPOS][${event.level}][${event.component}.${event.event}]$lat$corr ${event.message}$fields$err",
    )
}

internal actual fun posDiagPostBatch(endpoint: String, token: String, payloadJson: ByteArray): Int {
    val gzipped = ByteArrayOutputStream(payloadJson.size.coerceAtMost(32_768)).use { baos ->
        GZIPOutputStream(baos).use { gz -> gz.write(payloadJson) }
        baos.toByteArray()
    }
    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 5_000
        readTimeout = 8_000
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
        runCatching { conn.inputStream?.close() }
        runCatching { conn.errorStream?.close() }
        code
    } finally {
        conn.disconnect()
    }
}

private val jvmDiagExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
    Thread(r, "ukkera-pos-diag").apply { isDaemon = true }
}

internal actual fun posDiagSchedulePeriodic(intervalMillis: Long, task: () -> Unit) {
    val period = intervalMillis.coerceAtLeast(1_000L)
    jvmDiagExecutor.scheduleWithFixedDelay(
        { runCatching(task) },
        period,
        period,
        TimeUnit.MILLISECONDS,
    )
}

internal actual fun posDiagRunAsync(task: () -> Unit) {
    runCatching { jvmDiagExecutor.execute { runCatching(task) } }
}

internal actual fun posDiagLoadDefaultConfig(): PosDiagConfig {
    val props = Properties()
    runCatching {
        PosDiag::class.java.classLoader?.getResourceAsStream("ukkera-pos-diag.properties")?.use {
            props.load(it)
        }
    }
    val endpoint = System.getenv("UKKERA_POS_DIAG_ENDPOINT")?.takeIf { it.isNotBlank() }
        ?: System.getProperty("ukkera.pos.diag.endpoint")?.takeIf { it.isNotBlank() }
        ?: props.getProperty("endpoint")?.takeIf { it.isNotBlank() }
        ?: PosDiagConfig.DEFAULT_ENDPOINT
    val token = System.getenv("UKKERA_POS_DIAG_TOKEN")?.takeIf { it.isNotBlank() }
        ?: System.getProperty("ukkera.pos.diag.token")?.takeIf { it.isNotBlank() }
        ?: props.getProperty("token")?.takeIf { it.isNotBlank() }
        ?: ""
    // Never call InetAddress.getLocalHost() here: on macOS LaunchAgents without HOSTNAME,
    // reverse-DNS via mDNSResponder can block startup for 30+ seconds. Also avoid leaking OS
    // account usernames into telemetry deviceId when HOSTNAME is unset.
    val host = System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
        ?: System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
        ?: "desktop"
    val cleanHost = host.replace(Regex("[^A-Za-z0-9._-]"), "_").take(32)
    return PosDiagConfig(
        endpoint = endpoint.trim(),
        ingestToken = token.trim(),
        deviceId = "${posDiagPlatformName().lowercase()}-$cleanHost",
        platform = posDiagPlatformName(),
    )
}
