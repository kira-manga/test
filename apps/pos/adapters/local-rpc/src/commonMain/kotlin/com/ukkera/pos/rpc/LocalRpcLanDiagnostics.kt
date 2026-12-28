package com.ukkera.pos.rpc

import com.ukkera.pos.diagnostics.PosDiag
import dev.p2pkit.core.P2pLogger
import dev.p2pkit.rpc.RpcDiagnostics
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcTransportFailureCode
import dev.p2pkit.transport.lan.OrganizationLan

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
 */
internal object LocalRpcPosDiagP2pLogger : P2pLogger {
    private const val MAX_MESSAGE_CHARS = 320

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
            PosDiag.warn(
                component = "p2pkit.sdk",
                event = "warn",
                fields = mapOf("msg" to sanitize(message)),
                error = throwable,
            )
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

internal fun MutableMap<String, String>.putRpcDiagnostics(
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
