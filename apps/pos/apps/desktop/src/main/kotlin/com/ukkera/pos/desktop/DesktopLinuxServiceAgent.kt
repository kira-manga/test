package com.ukkera.pos.desktop

import com.sun.jna.Platform
import com.ukkera.pos.security.LinuxDesktopFiles
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit

/**
 * Linux per-user Master service supervisor (`UkkeraPOS --service`).
 *
 * When a `systemd --user` session is available, installs and enables a per-user unit at
 * `~/.config/systemd/user/ukkera-pos-master.service` with `UMask=0077`, `SuccessExitStatus=143`,
 * and `TimeoutStopSec=35`. On Linux desktop sessions without `systemd --user`, starts/stops a
 * detached (`setsid`) user-owned background process tracked by an owner-only `0600` PID+starttime
 * record under `$XDG_RUNTIME_DIR/ukkera-pos/master-service.pid` (with `dataRoot()` fallback).
 */
internal object DesktopLinuxServiceAgent {
    const val UNIT_NAME: String = "ukkera-pos-master.service"
    private const val GRACEFUL_STOP_TIMEOUT_SECONDS: Long = 30L
    private const val MAX_PID_FILE_BYTES: Int = 256
    private val OWNER_FILE = PosixFilePermissions.fromString("rw-------")

    fun install(): Result<Unit> = runCatching {
        requireLinux()
        val command = serviceCommand()
        if (systemdUserAvailable()) {
            val unit = unitPath()
            ensureConfigParentDirectory(unit.parent)
            val rendered = renderSystemdUnit(command)
            val staged = Files.createTempFile(
                unit.parent,
                ".$UNIT_NAME",
                ".tmp",
                PosixFilePermissions.asFileAttribute(OWNER_FILE),
            )
            try {
                Files.writeString(staged, rendered)
                Files.move(staged, unit, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(staged)
            }
            val (reloadCode, reloadOut) = systemctl("daemon-reload")
            check(reloadCode == 0) { "systemctl --user daemon-reload failed ($reloadCode): $reloadOut" }
            val (enableCode, enableOut) = systemctl("enable", "--now", UNIT_NAME)
            check(enableCode == 0) { "systemctl --user enable --now failed ($enableCode): $enableOut" }
        } else {
            startDirectFallback(command)
        }
    }

    fun uninstall(): Result<Unit> = runCatching {
        requireLinux()
        if (systemdUserAvailable() && Files.isRegularFile(unitPath(), LinkOption.NOFOLLOW_LINKS)) {
            val (disableCode, disableOut) = systemctl("disable", "--now", UNIT_NAME)
            if (disableCode != 0) {
                val stillActive = systemctl("is-active", "--quiet", UNIT_NAME).first == 0
                check(!stillActive) { "systemctl --user disable --now failed ($disableCode): $disableOut" }
            }
            Files.deleteIfExists(unitPath())
            val (reloadCode, reloadOut) = systemctl("daemon-reload")
            check(reloadCode == 0) { "systemctl --user daemon-reload failed ($reloadCode): $reloadOut" }
        }
        stopDirectFallback()
    }

    fun isInstalled(): Boolean = runCatching {
        if (!Platform.isLinux()) return false
        if (systemdUserAvailable() && Files.isRegularFile(unitPath(), LinkOption.NOFOLLOW_LINKS)) {
            return systemctl("is-active", "--quiet", UNIT_NAME).first == 0
        }
        isDirectFallbackAlive()
    }.getOrDefault(false)

    fun restart(): Result<Unit> = runCatching {
        requireLinux()
        if (systemdUserAvailable() && Files.isRegularFile(unitPath(), LinkOption.NOFOLLOW_LINKS)) {
            val (code, out) = systemctl("restart", UNIT_NAME)
            check(code == 0) { "systemctl --user restart failed ($code): $out" }
        } else {
            stopDirectFallback()
            startDirectFallback(serviceCommand())
        }
    }

    private fun requireLinux() = check(Platform.isLinux()) { "The Linux Master service agent is available only on Linux" }

    private fun home(): Path = Path.of(checkNotNull(System.getProperty("user.home"))).also { check(it.isAbsolute) }

    internal fun unitPath(): Path {
        val xdgConfig = System.getenv("XDG_CONFIG_HOME")?.trim()?.takeIf { it.startsWith("/") }
        val configBase = if (xdgConfig != null) Path.of(xdgConfig) else home().resolve(".config")
        return configBase.resolve("systemd").resolve("user").resolve(UNIT_NAME)
    }

    internal fun pidFile(): Path = LinuxDesktopFiles.runtimeDirectory().resolve("master-service.pid")
    private fun logFile(): Path = LinuxDesktopFiles.dataRoot().resolve("master-service.log")

    private fun systemdUserAvailable(): Boolean = runCatching {
        val (code, _) = DesktopProcessRunner.runBoundedProcess(
            listOf("systemctl", "--user", "show-environment"),
            timeoutMillis = 5_000L,
            maxOutputChars = 256,
        )
        code == 0
    }.getOrDefault(false)

    private fun systemctl(vararg args: String): Pair<Int, String> =
        DesktopProcessRunner.runBoundedProcess(
            listOf("systemctl", "--user") + args,
            timeoutMillis = 35_000L,
            maxOutputChars = 400,
        )

    /**
     * Resolves the command to launch `--service`: prefers the jpackage native launcher when
     * installed via `.deb` / image, otherwise falls back to the running JVM + classpath.
     */
    internal fun serviceCommand(
        appPath: String? = System.getProperty("jpackage.app-path"),
        javaHome: String? = System.getProperty("java.home"),
        classPath: String? = System.getProperty("java.class.path"),
    ): List<String> {
        val packaged = appPath?.trim()?.takeIf { it.isNotEmpty() }?.let { Path.of(it).normalize() }
        if (packaged != null && packaged.isAbsolute && Files.isRegularFile(packaged) && Files.isExecutable(packaged)) {
            return listOf(packaged.toString(), DesktopWindowsService.ARGUMENT)
        }
        val javaBin = Path.of(checkNotNull(javaHome) { "java.home is unavailable" }, "bin", "java").normalize()
        check(Files.isRegularFile(javaBin) && Files.isExecutable(javaBin)) { "Java executable is unavailable" }
        val cp = classPath?.takeIf { it.isNotBlank() } ?: error("Classpath is unavailable")
        return listOf(javaBin.toString(), "-cp", cp, "com.ukkera.pos.desktop.MainKt", DesktopWindowsService.ARGUMENT)
    }

    internal fun renderSystemdUnit(command: List<String>): String {
        require(command.isNotEmpty()) { "Service command must not be empty" }
        val execStart = command.joinToString(" ") { arg ->
            require(arg.isNotEmpty() && arg.none { it.isISOControl() }) {
                "Systemd ExecStart argument must not be empty or contain control characters"
            }
            val escaped = arg
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("%", "%%")
                .replace("$", "$$")
            if (arg.any { it.isWhitespace() || it == '"' || it == '\'' || it == ';' || it == '#' }) {
                "\"$escaped\""
            } else {
                escaped
            }
        }
        return """
            |[Unit]
            |Description=Ukkera POS Local Master Service
            |After=network-online.target
            |
            |[Service]
            |Type=simple
            |ExecStart=$execStart
            |Restart=on-failure
            |RestartSec=3
            |SuccessExitStatus=143
            |TimeoutStopSec=35
            |UMask=0077
            |
            |[Install]
            |WantedBy=default.target
            |
        """.trimMargin()
    }

    internal data class PidRecord(val pid: Long, val startEpochMillis: Long)

    internal fun encodePidRecord(record: PidRecord): ByteArray =
        "${record.pid}\n${record.startEpochMillis}\n".encodeToByteArray()

    internal fun decodePidRecord(bytes: ByteArray): PidRecord? {
        val lines = runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toList()
            ?: return null
        if (lines.size != 2) return null
        val pid = lines[0].toLongOrNull()?.takeIf { it > 0L } ?: return null
        val start = lines[1].toLongOrNull()?.takeIf { it > 0L } ?: return null
        return PidRecord(pid, start)
    }

    internal fun matchesOwnedServiceProcess(handle: ProcessHandle, expectedStartEpochMillis: Long): Boolean {
        if (!handle.isAlive) return false
        val info = handle.info()
        val observedStart = info.startInstant().orElse(null)?.toEpochMilli() ?: return false
        // Allow up to 1s clock-tick rounding between Java startInstant() and /proc/pid/stat.
        if (kotlin.math.abs(observedStart - expectedStartEpochMillis) > 1_000L) return false
        val argsMatch = info.arguments().orElse(null)?.any { it == DesktopWindowsService.ARGUMENT } == true ||
            info.commandLine().orElse(null)?.contains(DesktopWindowsService.ARGUMENT) == true ||
            readProcCmdline(handle.pid()).contains(DesktopWindowsService.ARGUMENT)
        return argsMatch
    }

    private fun readProcCmdline(pid: Long): List<String> = runCatching {
        val raw = Files.readAllBytes(Path.of("/proc/$pid/cmdline"))
        raw.decodeToString().split('\u0000').filter { it.isNotEmpty() }
    }.getOrDefault(emptyList())

    /**
     * Records the real `--service` daemon PID + start time when running outside `systemd --user`
     * (no `INVOCATION_ID`), so `setsid` wrapper forks never leave an exited wrapper PID on disk.
     */
    internal fun recordCurrentServicePidIfDirectFallback() {
        if (!Platform.isLinux() || !System.getenv("INVOCATION_ID").isNullOrBlank()) return
        val current = ProcessHandle.current()
        val startMillis = current.info().startInstant().orElse(null)?.toEpochMilli()
            ?: System.currentTimeMillis()
        runCatching {
            LinuxDesktopFiles.writeAtomicOwnerOnlyFile(
                pidFile(),
                encodePidRecord(PidRecord(current.pid(), startMillis)),
            )
        }
    }

    internal fun clearCurrentServicePidIfMatching() {
        if (!Platform.isLinux() || !System.getenv("INVOCATION_ID").isNullOrBlank()) return
        val path = pidFile()
        runCatching {
            val raw = LinuxDesktopFiles.readOwnerOnlyRegularFileIfPresent(path, MAX_PID_FILE_BYTES) ?: return
            val record = decodePidRecord(raw) ?: return
            if (record.pid == ProcessHandle.current().pid()) {
                Files.deleteIfExists(path)
            }
        }
    }

    private fun startDirectFallback(command: List<String>) {
        if (isDirectFallbackAlive()) return
        val log = logFile()
        // Pre-create 0600 log file via O_NOFOLLOW | O_CLOEXEC | O_CREAT (verified fstat + ACL-free).
        LinuxDesktopFiles.prepareOwnerOnlyRegularFile(log)
        val setsidPath = listOf("/usr/bin/setsid", "/bin/setsid")
            .firstOrNull { Files.isExecutable(Path.of(it)) }
        val launchCommand = setsidPath?.let { setsid -> listOf(setsid, "--") + command } ?: command
        val process = ProcessBuilder(launchCommand)
            .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()))
            .start()
        if (setsidPath == null) {
            // Direct child without setsid wrapper: Process.pid() is the actual --service daemon PID.
            val startMillis = process.info().startInstant().orElse(null)?.toEpochMilli()
                ?: System.currentTimeMillis()
            LinuxDesktopFiles.writeAtomicOwnerOnlyFile(
                pidFile(),
                encodePidRecord(PidRecord(process.pid(), startMillis)),
            )
        } else {
            // When launched via setsid from a process-group leader, setsid forks and exits while
            // the grandchild --service records its own real PID via recordCurrentServicePidIfDirectFallback().
            // If setsid exec'd directly without forking (process still alive and matches --service),
            // record it once we confirm it did not fork away.
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1_500L)
            while (System.nanoTime() < deadline) {
                if (isDirectFallbackAlive()) return
                Thread.sleep(50L)
            }
            val startMillis = process.info().startInstant().orElse(null)?.toEpochMilli()
            if (startMillis != null && matchesOwnedServiceProcess(process.toHandle(), startMillis)) {
                LinuxDesktopFiles.writeAtomicOwnerOnlyFile(
                    pidFile(),
                    encodePidRecord(PidRecord(process.pid(), startMillis)),
                )
            }
        }
    }

    private fun stopDirectFallback() {
        val path = pidFile()
        val raw = runCatching { LinuxDesktopFiles.readOwnerOnlyRegularFileIfPresent(path, MAX_PID_FILE_BYTES) }.getOrNull()
            ?: return
        val record = decodePidRecord(raw)
        if (record != null) {
            ProcessHandle.of(record.pid).ifPresent { handle ->
                if (matchesOwnedServiceProcess(handle, record.startEpochMillis)) {
                    handle.destroy()
                    runCatching { handle.onExit().get(GRACEFUL_STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
                    if (handle.isAlive && matchesOwnedServiceProcess(handle, record.startEpochMillis)) {
                        handle.destroyForcibly()
                        runCatching { handle.onExit().get(5L, TimeUnit.SECONDS) }
                    }
                }
            }
        }
        Files.deleteIfExists(path)
    }

    private fun isDirectFallbackAlive(): Boolean {
        val path = pidFile()
        val raw = runCatching { LinuxDesktopFiles.readOwnerOnlyRegularFileIfPresent(path, MAX_PID_FILE_BYTES) }.getOrNull()
            ?: return false
        val record = decodePidRecord(raw) ?: return false
        return ProcessHandle.of(record.pid)
            .map { matchesOwnedServiceProcess(it, record.startEpochMillis) }
            .orElse(false)
    }

    private fun ensureConfigParentDirectory(path: Path) {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectories(path)
        }
        check(Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) { "Expected a directory, not a link or file" }
    }
}
