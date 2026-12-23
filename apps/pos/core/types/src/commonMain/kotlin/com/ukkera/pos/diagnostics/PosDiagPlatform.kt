package com.ukkera.pos.diagnostics

internal expect class PosDiagLock() {
    fun <T> withLock(block: () -> T): T
}

internal expect fun posDiagNowMillis(): Long

internal expect fun posDiagPlatformName(): String

internal expect fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent)

internal expect fun posDiagPostBatch(endpoint: String, token: String, payloadJson: ByteArray): Int

internal expect fun posDiagSchedulePeriodic(intervalMillis: Long, task: () -> Unit)

internal expect fun posDiagRunAsync(task: () -> Unit)

internal expect fun posDiagLoadDefaultConfig(): PosDiagConfig
