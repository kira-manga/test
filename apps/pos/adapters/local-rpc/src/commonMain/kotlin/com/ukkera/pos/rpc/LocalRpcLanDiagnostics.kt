package com.ukkera.pos.rpc

import com.ukkera.pos.diagnostics.PosDiag
import dev.p2pkit.core.P2pLogger
import dev.p2pkit.rpc.RpcDiagnostics
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcTransportFailureCode
import dev.p2pkit.transport.lan.OrganizationLan
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow

internal fun isSlowPathWatchdogLine(raw: String): Boolean =
    raw.contains("[lan/slow-path]") || raw.contains("slow path-watchdog")

/**
 * Starts platform-specific P2pKit transport diagnostic forwarding into [PosDiag]
 * (for example `JvmLanDiag` on Desktop JVM). Idempotent and non-blocking.
 */
internal expect fun ensureLocalRpcPlatformDiagnosticsStarted()

/**
 * Captures a bounded, secret-free snapshot of active OS network interfaces and P2pKit LAN policy
 * context whenever an RPC Host start, Client connect, or discovery start fails (#897).
 */
internal expect fun localRpcPlatformLanDiagSnapshot(lan: OrganizationLan): Map<String, String>

/**
 * Non-blocking, exception-isolated [P2pLogger] forwarding P2pKit `0.9.1+` RPC and transport
 * lifecycle/rejection diagnostics (`p2pKit/P2pKit#667`) directly into [PosDiag].
 * High-volume `debug` lines are dropped so packet-level chatter never floods POS logs.
 * Identical repeated `[lan/slow-path]` / `slow path-watchdog` warnings are coalesced over a 60s
 * window with `suppressedCount` reporting; non-slow-path warnings and all errors are never dropped.
 */
internal object LocalRpcPosDiagP2pLogger : P2pLogger {
    private const val MAX_MESSAGE_CHARS = 320
    internal const val SLOW_PATH_COALESCE_WINDOW_MS: Long = 60_000L
    private const val MAX_TRACKED_SLOW_PATH_KEYS = 32

    private data class SlowPathWindow(val lastEmittedMs: Long, val suppressedCount: Long)

    private val processOrigin = TimeSource.Monotonic.markNow()
    private val slowPathWindows = MutableStateFlow<Map<String, SlowPathWindow>>(emptyMap())
    private var clockOverride: (() -> Long)? = null

    private fun nowMillis(): Long = clockOverride?.invoke() ?: processOrigin.elapsedNow().inWholeMilliseconds

    internal fun resetSlowPathThrottleForTest(clock: (() -> Long)? = null) {
        clockOverride = clock
        slowPathWindows.value = emptyMap()
    }

    override fun debug(message: String) = Unit

    override fun info(message: String) {
        runCatching {
            PosDiag.info(
                component = "p2pkit.sdk",
                event = "info",
                fields = mapOf("msg" to sanitize(message)),
            )
        }
    }

    override fun warn(message: String, throwable: Throwable?) {
        runCatching {
            val clean = sanitize(message)
            if (isSlowPathWatchdogLine(clean)) {
                val suppressed = shouldEmitSlowPath(clean) ?: return@runCatching
                val fields = if (suppressed > 0L) {
                    mapOf("msg" to clean, "suppressedCount" to suppressed.toString())
                } else {
                    mapOf("msg" to clean)
                }
                PosDiag.warn(
                    component = "p2pkit.sdk",
                    event = "warn",
                    fields = fields,
                    error = throwable,
                )
                return@runCatching
            }
            PosDiag.warn(
                component = "p2pkit.sdk",
                event = "warn",
                fields = mapOf("msg" to clean),
                error = throwable,
            )
        }
    }

    /** Returns null when suppressed inside the 60s window, or the prior suppressed count when emitting. */
    private fun shouldEmitSlowPath(key: String): Long? {
        val now = nowMillis()
        while (true) {
            val before = slowPathWindows.value
            val existing = before[key]
            if (existing != null && now - existing.lastEmittedMs < SLOW_PATH_COALESCE_WINDOW_MS) {
                val updated = LinkedHashMap(before)
                updated[key] = existing.copy(suppressedCount = existing.suppressedCount + 1L)
                if (slowPathWindows.compareAndSet(before, updated)) return null
            } else {
                val suppressed = existing?.suppressedCount ?: 0L
                val updated = LinkedHashMap(before)
                updated.remove(key)
                while (updated.size >= MAX_TRACKED_SLOW_PATH_KEYS) {
                    val oldestKey = updated.entries.firstOrNull()?.key ?: break
                    updated.remove(oldestKey)
                }
                updated[key] = SlowPathWindow(lastEmittedMs = now, suppressedCount = 0L)
                if (slowPathWindows.compareAndSet(before, updated)) return suppressed
            }
        }
    }

    override fun error(message: String, throwable: Throwable?) {
        runCatching {
            PosDiag.error(
                component = "p2pkit.sdk",
                event = "error",
                fields = mapOf("msg" to sanitize(message)),
                error = throwable,
            )
        }
    }

    internal fun sanitize(raw: String): String =
        raw.replace('\n', ' ').replace('\r', ' ').trim().take(MAX_MESSAGE_CHARS)
}

internal fun MutableMap<String, Any?>.putRpcDiagnostics(
    failure: Throwable? = null,
    diagnostics: RpcDiagnostics? = null,
) {
    val rpcFailure = failure as? RpcFailure
    if (rpcFailure != null) {
        put("rpcKind", rpcFailure.kind.name)
        put("rpcPhase", rpcFailure.phase.name)
        put("rpcEvidence", rpcFailure.executionEvidence.name)
        if (rpcFailure.diagnosticCode != RpcTransportFailureCode.None) {
            put("rpcDiagCode", rpcFailure.diagnosticCode.name)
        }
    }
    if (diagnostics != null && diagnostics.lastTransportFailureCode != RpcTransportFailureCode.None) {
        put("lastTransportDiagCode", diagnostics.lastTransportFailureCode.name)
    }
}
