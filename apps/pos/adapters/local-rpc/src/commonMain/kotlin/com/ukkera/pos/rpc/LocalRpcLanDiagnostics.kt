package com.ukkera.pos.rpc

import dev.p2pkit.transport.lan.OrganizationLan

/**
 * Starts platform-specific P2pKit transport diagnostic forwarding into [com.ukkera.pos.diagnostics.PosDiag]
 * (for example `JvmLanDiag` on Desktop JVM). Idempotent and non-blocking.
 */
internal expect fun ensureLocalRpcPlatformDiagnosticsStarted()

/**
 * Captures a bounded, secret-free snapshot of active OS network interfaces and P2pKit LAN policy
 * context whenever an RPC Host start, Client connect, or discovery start fails (#897).
 */
internal expect fun localRpcPlatformLanDiagSnapshot(lan: OrganizationLan): Map<String, String>
