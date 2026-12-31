package com.ukkera.pos.diagnostics

import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import java.util.Properties
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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
        val safeRole = sanitizeDeviceToken(role.trim().ifBlank { "desktop" }, maxLen = 40)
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

    private val asyncWriter = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ukkera-pos-diag-file").apply { isDaemon = true }
    }

    fun appendLineAsync(role: String, line: String) {
        // Resolve the target file synchronously on the calling thread so system-property
        // overrides (e.g. test isolation) are captured before enqueueing onto the daemon writer.
        val resolved = resolveLogFile(role) ?: return
        runCatching { asyncWriter.execute { runCatching { appendLineToFile(resolved, line) } } }
    }

    internal fun flushForTest() {
        runCatching { asyncWriter.submit {}.get(5, TimeUnit.SECONDS) }
    }

    fun appendLine(role: String, line: String, sync: Boolean = false) {
        val target = resolveLogFile(role) ?: return
        appendLineToFile(target, line, sync = sync)
    }

    fun appendLineSync(role: String, line: String) {
        val target = resolveLogFile(role) ?: return
        appendLineToFile(target, line, sync = true)
    }

    private fun appendLineToFile(target: File, line: String, sync: Boolean = false) {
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
                        StandardCopyOption.REPLACE_EXISTING,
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
                if (sync) {
                    runCatching { fos.fd.sync() }
                }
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
    val line = posDiagFormatLocalLine(event)
    if (level == PosDiagLevel.FATAL) {
        runCatching {
            System.err.println(line)
            System.err.flush()
        }
        runCatching {
            val ts = Instant.ofEpochMilli(event.tsMs).toString()
            PosDiagJvmRollingFileSink.appendLineSync(event.role, "$ts $line")
        }
        return
    }
    System.err.println(line)
    runCatching {
        val ts = Instant.ofEpochMilli(event.tsMs).toString()
        PosDiagJvmRollingFileSink.appendLineAsync(event.role, "$ts $line")
    }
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
    val cleanHost = sanitizeDeviceToken(host, maxLen = 32)
    return PosDiagConfig(
        endpoint = endpoint.trim(),
        ingestToken = token.trim(),
        deviceId = "${posDiagPlatformName().lowercase()}-$cleanHost",
        platform = posDiagPlatformName(),
    )
}
