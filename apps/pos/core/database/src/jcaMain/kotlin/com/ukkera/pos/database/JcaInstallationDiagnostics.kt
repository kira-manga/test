package com.ukkera.pos.database

internal expect fun jcaDiagInfo(message: String)
internal expect fun jcaDiagWarn(message: String)
internal expect fun jcaDiagFatalSync(message: String)

internal actual fun localMasterRpcReadTraceEnabled(): Boolean =
    java.lang.Boolean.getBoolean("ukkera.lan.verifierDiagnostics")

internal actual fun reportLocalMasterRpcAuthenticationTiming(
    number: Long,
    phase: LocalMasterRpcAuthenticationTracePhase,
    stage: LocalMasterRpcAuthenticationStage,
    totalMicros: Long,
    final: Boolean,
) {
    try {
        if (!localMasterRpcReadTraceEnabled()) return
        jcaDiagInfo("LAN RPC authentication timing: trace=$number; phase=${phase.name}; stage=${stage.name}; totalUs=$totalMicros; final=$final")
    } catch (_: Throwable) { /* Observation cannot change the actual outcome. */ }
}

internal actual fun reportLocalMasterRpcReadTiming(
    number: Long,
    phase: LocalMasterRpcReadTracePhase,
    stage: LocalMasterRpcReadStage,
    elapsedMicros: Long,
    totalMicros: Long,
    final: Boolean,
) {
    try {
        if (!localMasterRpcReadTraceEnabled()) return
        jcaDiagInfo("LAN RPC read timing: trace=$number; phase=${phase.name}; stage=${stage.name}; elapsedUs=$elapsedMicros; totalUs=$totalMicros; final=$final")
    } catch (_: Throwable) { /* Observation cannot change the actual outcome. */ }
}

internal actual fun reportOriginalInstallationBodyFailure(failure: Throwable) =
    reportJcaStaticFailure("Original installation body refused", failure, fatalSync = true)

internal actual fun reportRuntimeHistoryLoanFailure(failure: Throwable) =
    reportJcaStaticFailure("Runtime history work refused", failure, fatalSync = true)

internal actual fun reportRuntimeHistoryStage(stage: RuntimeHistoryDiagnosticStage) {
    try {
        if (!localMasterRpcReadTraceEnabled()) return
        jcaDiagInfo("Runtime history phase: ${stage.name}")
    } catch (_: Throwable) { /* Observation cannot change the actual outcome. */ }
}

public actual fun reportLocalMasterRpcAuthenticationStage(stage: LocalMasterRpcAuthenticationStage) {
    try { jcaDiagInfo("LAN RPC authentication: stage=${stage.name}") }
    catch (_: Throwable) { /* Observation never changes admission or refusal. */ }
}

internal actual fun reportPhysicalRecordingFailure(failure: Throwable) =
    reportJcaStaticFailure("Physical recording refused", failure, fatalSync = true)

public actual fun reportLocalMasterRpcReadFailure(stage: LocalMasterRpcReadStage, failure: Throwable?) {
    try {
        if (!localMasterRpcReadTraceEnabled()) return
        if (failure != null) reportJcaStaticFailure("LAN RPC read refused: stage=${stage.name}", failure)
        else jcaDiagInfo("LAN RPC read refused: stage=${stage.name}")
    } catch (_: Throwable) { /* Observation cannot change admission or refusal. */ }
}

internal actual fun reportLocalAccessVerificationFailure(stage: LocalAccessVerificationStage, failure: Throwable?) {
    try {
        if (!localMasterRpcReadTraceEnabled()) return
        if (failure != null) reportJcaStaticFailure("Local access verification: stage=${stage.name}", failure)
        else jcaDiagInfo("Local access verification refused: stage=${stage.name}")
    } catch (_: Throwable) { /* Observation cannot change the verification result. */ }
}

internal actual fun runtimeHistoryCaptureDiagnosticsEnabled(): Boolean = try {
    localMasterRpcReadTraceEnabled()
} catch (_: Throwable) { false }

internal actual fun reportRuntimeHistoryCommandCaptureRefusal(
    key: CommandKey?,
    purpose: RuntimeWritePurposeV2,
    branch: RuntimeHistoryCommandCaptureBranch,
    founding: Boolean,
    cohost: Boolean?,
    ordinaryEmployeeProof: Boolean,
    supervisorReviewProof: Boolean,
) {
    try {
        if (!runtimeHistoryCaptureDiagnosticsEnabled()) return
        jcaDiagWarn("Native command capture refused: installedKey=" +
            (key?.let { "${it.name}/${it.version}" } ?: "UNSUPPORTED") +
            "; purpose=${purpose.name}; branch=${branch.name}; founding=$founding; cohost=$cohost;" +
            " ordinaryEmployeeProof=$ordinaryEmployeeProof; supervisorReviewProof=$supervisorReviewProof")
    } catch (_: Throwable) { /* Observation never changes the exact original refusal. */ }
}

/** Bounded static locations only; no exception messages, paths, inputs or key material. */
private fun reportJcaStaticFailure(phase: String, failure: Throwable, fatalSync: Boolean = false) {
    try {
        val locations = failure.stackTrace.filter { it.className.startsWith("com.ukkera.pos.") }
            .take(8).joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
        val nativeReason = (failure as? com.ukkera.pos.security.NativeHistoryUnavailable)?.reason?.name ?: "none"
        val rpc = (failure as? dev.p2pkit.rpc.RpcFailure)?.let {
            "; rpcKind=${it.kind.name}; rpcPhase=${it.phase.name}; rpcEvidence=${it.executionEvidence.name}"
        }.orEmpty()
        val message = "$phase: ${failure.javaClass.simpleName}; nativeReason=$nativeReason$rpc; $locations"
        if (fatalSync) jcaDiagFatalSync(message) else jcaDiagWarn(message)
    } catch (_: Throwable) { /* Diagnostics cannot change custody or the protected outcome. */ }
}
