package com.ukkera.pos.diagnostics

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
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

/**
 * Bounded 2 x 5 MB rolling local diagnostic file sink for JVM desktop (Windows GUI, Windows
 * Session-0 Service, macOS, Linux) so logs survive when stderr is detached or remote ingest is down.
 */
internal object PosDiagJvmRollingFileSink {
    private const val MAX_FILE_BYTES: Long = 5L * 1024L * 1024L
    private val writeLock = Any()

    fun resolveLogFile(role: String): File? {
        val safeRole = role.trim()
            .ifBlank { "desktop" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(40)
        val dir = resolveLogDirectory(safeRole) ?: return null
        return File(dir, "pos-diag-$safeRole.log")
    }

    private fun resolveLogDirectory(safeRole: String): File? {
        val override = System.getProperty("ukkera.pos.diag.logDir")?.takeIf { it.isNotBlank() }
            ?: System.getenv("UKKERA_POS_DIAG_LOG_DIR")?.takeIf { it.isNotBlank() }
        if (override != null) return File(override)
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val home = System.getProperty("user.home").orEmpty()
        return when {
            os.contains("win") -> {
                val isService = safeRole.contains("service", ignoreCase = true)
                val base = if (isService) {
                    System.getenv("ProgramData")?.takeIf { it.isNotBlank() }
                        ?: System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                } else {
                    System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                        ?: System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                } ?: home.takeIf { it.isNotBlank() }?.let { "$it\\AppData\\Local" }
                base?.let { File(File(it, "Ukkera POS"), "logs") }
            }
            os.contains("mac") || os.contains("darwin") ->
                home.takeIf { it.isNotBlank() }?.let { File(File(File(it, "Library"), "Logs"), "Ukkera POS") }
            else -> {
                val stateBase = System.getenv("XDG_STATE_HOME")?.takeIf { it.isNotBlank() }
                    ?: home.takeIf { it.isNotBlank() }?.let { "$it/.local/state" }
                stateBase?.let { File(File(it, "ukkera-pos"), "logs") }
            }
        }
    }

    private val asyncWriter = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ukkera-pos-diag-file").apply { isDaemon = true }
    }

    fun appendLineAsync(role: String, line: String) {
        // Resolve the target file synchronously on the calling thread so system-property
        // overrides (e.g. test isolation) are captured before enqueueing onto the daemon writer.
        val resolved = resolveLogFile(role) ?: return
        runCatching { asyncWriter.execute { runCatching { appendLineToFile(resolved, line) } } }
    }

    internal fun flushForTest() {
        runCatching { asyncWriter.submit {}.get(5, java.util.concurrent.TimeUnit.SECONDS) }
    }

    fun appendLine(role: String, line: String) {
        val target = resolveLogFile(role) ?: return
        appendLineToFile(target, line)
    }

    private fun appendLineToFile(target: File, line: String) {
        synchronized(writeLock) {
            val parent = target.parentFile ?: return
            if (!parent.exists()) {
                parent.mkdirs()
                applyOwnerOnlyPermissions(parent, isDir = true)
            }
            var truncateTarget = false
            if (target.exists() && target.length() >= MAX_FILE_BYTES) {
                val rotated = File(parent, "${target.name}.1")
                val moved = runCatching {
                    Files.move(
                        target.toPath(),
                        rotated.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    )
                    true
                }.getOrDefault(false)
                if (!moved && target.length() >= MAX_FILE_BYTES * 2L) {
                    // Windows fallback when another process holds the log open during rotation.
                    truncateTarget = true
                }
            }
            val createdNew = !target.exists()
            if (createdNew) {
                runCatching {
                    val attrs = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
                    Files.createFile(target.toPath(), attrs)
                }
            }
            FileOutputStream(target, !truncateTarget).use { fos ->
                fos.write(line.toByteArray(StandardCharsets.UTF_8))
                fos.write('\n'.code)
                fos.flush()
            }
            if (createdNew) {
                applyOwnerOnlyPermissions(target, isDir = false)
            }
        }
    }

    private fun applyOwnerOnlyPermissions(file: File, isDir: Boolean) {
        runCatching {
            val perms = if (isDir) "rwx------" else "rw-------"
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString(perms))
        }
    }
}

internal actual fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent) {
    if (level == PosDiagLevel.TRACE || level == PosDiagLevel.DEBUG) return
    val lat = event.latencyMs?.let { " ${it}ms" }.orEmpty()
    val corr = if (event.correlationId.isNotEmpty()) " corr=${event.correlationId}" else ""
    val err = if (event.error.isNotEmpty()) " err=${event.error}" else ""
    val fields = if (event.fields.isNotEmpty()) " ${event.fields}" else ""
    val line = "[UkkeraPOS][${event.level}][${event.component}.${event.event}]$lat$corr ${event.message}$fields$err"
    System.err.println(line)
    runCatching {
        val ts = Instant.ofEpochMilli(event.tsMs).toString()
        PosDiagJvmRollingFileSink.appendLineAsync(event.role, "$ts $line")
    }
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
