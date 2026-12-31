package com.ukkera.pos.database

internal actual fun reportLocalMasterRpcAuthenticationTiming(number: Long, phase: LocalMasterRpcAuthenticationTracePhase,
    stage: LocalMasterRpcAuthenticationStage, totalMicros: Long, final: Boolean) = Unit

internal actual fun localMasterRpcReadTraceEnabled(): Boolean = false

internal actual fun reportLocalMasterRpcReadTiming(number: Long, phase: LocalMasterRpcReadTracePhase,
    stage: LocalMasterRpcReadStage, elapsedMicros: Long, totalMicros: Long, final: Boolean) = Unit

internal actual fun reportOriginalInstallationBodyFailure(failure: Throwable) =
    reportIosStaticFailure("Original installation body refused", failure)

internal actual fun reportRuntimeHistoryLoanFailure(failure: Throwable) =
    reportIosStaticFailure("Runtime history work refused", failure)

internal actual fun reportRuntimeHistoryStage(stage: RuntimeHistoryDiagnosticStage) = Unit

internal actual fun reportPhysicalRecordingFailure(failure: Throwable) =
    reportIosStaticFailure("Physical recording refused", failure)

/**
 * Bounded static-only iOS diagnostic: fixed phase, exception simple name, and typed enum reasons
 * only. Never records exception messages, paths, keys, SQL, or caller inputs.
 */
private fun reportIosStaticFailure(phase: String, failure: Throwable) {
    try {
        val typeName = failure::class.simpleName ?: "Throwable"
        val nativeReason = (failure as? com.ukkera.pos.security.NativeHistoryUnavailable)?.reason?.name ?: "none"
        val rpc = (failure as? dev.p2pkit.rpc.RpcFailure)?.let {
            "; rpcKind=${it.kind.name}; rpcPhase=${it.phase.name}; rpcEvidence=${it.executionEvidence.name}"
        }.orEmpty()
        val fixedLine = "$phase: $typeName; nativeReason=$nativeReason$rpc"
        com.ukkera.pos.diagnostics.PosDiag.fatal(
            component = "native.database",
            event = "ios_static_failure",
            message = fixedLine,
        )
    } catch (_: Throwable) {
        /* Observation never changes custody or the protected outcome. */
    }
}

public actual fun reportLocalMasterRpcAuthenticationStage(stage: LocalMasterRpcAuthenticationStage): Unit = Unit

public actual fun reportLocalMasterRpcReadFailure(stage: LocalMasterRpcReadStage, failure: Throwable?): Unit = Unit

internal actual fun reportLocalAccessVerificationFailure(stage: LocalAccessVerificationStage, failure: Throwable?) = Unit

internal actual fun retainedOriginalReadProfileEnabled(): Boolean = false
internal actual fun reportRetainedOriginalReadProfile(line: String) = Unit
