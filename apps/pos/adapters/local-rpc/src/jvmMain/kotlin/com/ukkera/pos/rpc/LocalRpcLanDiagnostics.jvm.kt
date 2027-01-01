package com.ukkera.pos.rpc

import com.ukkera.pos.diagnostics.PosDiag
import dev.p2pkit.transport.lan.JvmLanDiag
import dev.p2pkit.transport.lan.OrganizationLan
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val jvmLanDiagBridgeStarted = AtomicBoolean(false)
private val jvmLanDiagBridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal object JvmLanDiagTraceFilter {
    internal const val COALESCE_WINDOW_MS: Long = 60_000L
    private const val MAX_TRACKED_KEYS: Int = 64

    private val transitionOrErrorKeywords = listOf(
        "bind",
        "listen",
        "advertise",
        "browse",
        "discover",
        "dial",
        "connect",
        "handshake",
        "accept",
        "close",
        "stop",
        "start",
        "error",
        "fail",
        "refus",
        "reject",
        "timeout",
        "mismatch",
        "exception",
        "warn",
    )

    private val nicProbeKeywords = listOf(
        "nic",
        "iface",
        "interface",
        "networkinterface",
        "localaddr",
        "adapter",
        "subnet",
        "candidates",
        "ipv4",
        "ipv6",
        "ip4",
        "ip6",
        "addresses=",
    )

    private data class WindowState(val lastEmittedMs: Long, val suppressedCount: Long)

    private val lock = Any()
    private val origin = TimeSource.Monotonic.markNow()
    private var clockOverride: (() -> Long)? = null
    private var lastNicDumpLine: String? = null
    private var nicDumpWindow: WindowState? = null
    private val repeatWindows = LinkedHashMap<String, WindowState>()

    private fun nowMillis(): Long = clockOverride?.invoke() ?: origin.elapsedNow().inWholeMilliseconds

    internal fun resetForTest(clock: (() -> Long)? = null) {
        synchronized(lock) {
            clockOverride = clock
            lastNicDumpLine = null
            nicDumpWindow = null
            repeatWindows.clear()
        }
    }

    internal fun isLifecycleOrErrorTransition(line: String): Boolean {
        val lower = line.lowercase()
        return transitionOrErrorKeywords.any { lower.contains(it) }
    }

    internal fun isVerboseNicProbeLine(line: String): Boolean {
        if (isLifecycleOrErrorTransition(line)) return false
        val lower = line.lowercase()
        return nicProbeKeywords.any { lower.contains(it) }
    }

    internal fun record(line: String) {
        // [lan/slow-path] watchdog lines are already forwarded (and coalesced) by
        // LocalRpcPosDiagP2pLogger under p2pkit.sdk; skip forwarding duplicates here.
        if (isSlowPathWatchdogLine(line)) return

        // Always preserve bind/advertise/browse/dial/error transitions immediately at INFO.
        if (isLifecycleOrErrorTransition(line)) {
            PosDiag.info(
                component = "p2pkit.lan",
                event = "trace",
                message = line,
            )
            return
        }

        val now = nowMillis()
        if (isVerboseNicProbeLine(line)) {
            var emitInfo = false
            var emitDebug = false
            var suppressed = 0L
            synchronized(lock) {
                val previous = lastNicDumpLine
                val window = nicDumpWindow
                if (previous == null || previous != line) {
                    suppressed = window?.suppressedCount ?: 0L
                    lastNicDumpLine = line
                    nicDumpWindow = WindowState(lastEmittedMs = now, suppressedCount = 0L)
                    emitInfo = true
                } else if (window != null && now - window.lastEmittedMs < COALESCE_WINDOW_MS) {
                    nicDumpWindow = window.copy(suppressedCount = window.suppressedCount + 1L)
                } else {
                    suppressed = window?.suppressedCount ?: 0L
                    nicDumpWindow = WindowState(lastEmittedMs = now, suppressedCount = 0L)
                    emitDebug = true
                }
            }
            if (emitInfo) {
                val fields = if (suppressed > 0L) mapOf("suppressedCount" to suppressed.toString()) else emptyMap()
                PosDiag.info(
                    component = "p2pkit.lan",
                    event = "trace",
                    message = line,
                    fields = fields,
                )
            } else if (emitDebug) {
                val fields = if (suppressed > 0L) mapOf("suppressedCount" to suppressed.toString()) else emptyMap()
                PosDiag.debug(
                    component = "p2pkit.lan",
                    event = "nic_probe_unchanged",
                    message = line,
                    fields = fields,
                )
            }
            return
        }

        var emitSuppressed: Long? = null
        synchronized(lock) {
            val existing = repeatWindows[line]
            if (existing != null && now - existing.lastEmittedMs < COALESCE_WINDOW_MS) {
                repeatWindows[line] = existing.copy(suppressedCount = existing.suppressedCount + 1L)
            } else {
                emitSuppressed = existing?.suppressedCount ?: 0L
                repeatWindows.remove(line)
                while (repeatWindows.size >= MAX_TRACKED_KEYS) {
                    val oldest = repeatWindows.entries.firstOrNull()?.key ?: break
                    repeatWindows.remove(oldest)
                }
                repeatWindows[line] = WindowState(lastEmittedMs = now, suppressedCount = 0L)
            }
        }
        val suppressed = emitSuppressed ?: return
        val fields = if (suppressed > 0L) mapOf("suppressedCount" to suppressed.toString()) else emptyMap()
        PosDiag.info(
            component = "p2pkit.lan",
            event = "trace",
            message = line,
            fields = fields,
        )
    }
}

internal actual fun ensureLocalRpcPlatformDiagnosticsStarted() {
    if (!jvmLanDiagBridgeStarted.compareAndSet(false, true)) return
    // Enable P2pKit's non-frame LAN lifecycle trace (bind/advertise/browse/dial) and bridge into PosDiag (#897).
    JvmLanDiag.enabled = true
    jvmLanDiagBridgeScope.launch {
        JvmLanDiag.events.collect { line ->
            JvmLanDiagTraceFilter.record(line)
        }
    }
}

internal actual fun localRpcPlatformLanDiagSnapshot(lan: OrganizationLan): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    out["selectedIface"] = lan.interfaceName
    out["selectedAddr"] = lan.localAddress
    out["osName"] = System.getProperty("os.name").orEmpty()
    out["osArch"] = System.getProperty("os.arch").orEmpty()
    out["javaVersion"] = Runtime.version().toString()
    out["macNativePolicy"] = System.getProperty("dev.p2pkit.lan.macos.installedPolicy")
        ?: System.getProperty("dev.p2pkit.lan.macos.nativeDir")?.let { "nativeDir" }
        ?: "none"
    out["winLoaderMod"] = runCatching {
        ModuleLayer.boot().findModule("dev.p2pkit.rpc.windows.loader").isPresent
    }.getOrDefault(false).toString()

    runCatching {
        val all = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        var upNonLoopback = 0
        var selectedPresent = false
        var selectedUp = false
        val competing = mutableListOf<String>()
        for (ni in all) {
            val isUp = runCatching { ni.isUp }.getOrDefault(false)
            val isLoop = runCatching { ni.isLoopback }.getOrDefault(false)
            if (ni.name == lan.interfaceName) {
                selectedPresent = true
                selectedUp = isUp
            }
            if (isUp && !isLoop) {
                upNonLoopback++
                if (ni.name != lan.interfaceName) {
                    val addrs = runCatching { ni.interfaceAddresses.orEmpty() }.getOrDefault(emptyList())
                    val v4 = addrs.count { it.address is Inet4Address }
                    val v6 = addrs.count { it.address is Inet6Address }
                    val p2p = runCatching { ni.isPointToPoint }.getOrDefault(false)
                    val virt = runCatching { ni.isVirtual }.getOrDefault(false)
                    val flags = buildString {
                        append("v4=").append(v4).append(",v6=").append(v6)
                        if (p2p) append(",p2p")
                        if (virt) append(",virt")
                    }
                    if (competing.size < 12) competing += "${ni.name}($flags)"
                }
            }
        }
        out["selectedPresent"] = selectedPresent.toString()
        out["selectedUp"] = selectedUp.toString()
        out["upNonLoopbackCount"] = upNonLoopback.toString()
        out["competingUpCount"] = (if (selectedUp) upNonLoopback - 1 else upNonLoopback).coerceAtLeast(0).toString()
        if (competing.isNotEmpty()) {
            out["competingUpIfaces"] = competing.joinToString(";").take(512)
        }
    }.onFailure { err ->
        out["nicProbeError"] = "${err::class.simpleName}: ${err.message.orEmpty().take(120)}"
    }
    return out
}
