package com.ukkera.pos.diagnostics

import kotlin.time.Clock

internal expect class PosDiagLock() {
    fun <T> withLock(block: () -> T): T
}

internal fun posDiagNowMillis(): Long = Clock.System.now().toEpochMilliseconds()

internal fun posDiagFormatLocalBody(event: PosDiagEvent): String {
    val lat = event.latencyMs?.let { " ${it}ms" }.orEmpty()
    val corr = if (event.correlationId.isNotEmpty()) " corr=${event.correlationId}" else ""
    val err = if (event.error.isNotEmpty()) " err=${event.error}" else ""
    val fields = if (event.fields.isNotEmpty()) " ${event.fields}" else ""
    return "[${event.component}.${event.event}]$lat$corr ${event.message}$fields$err"
}

internal fun posDiagFormatLocalLine(event: PosDiagEvent): String =
    "[UkkeraPOS][${event.level}]${posDiagFormatLocalBody(event)}"

private val DEVICE_TOKEN_DISALLOWED: Regex = Regex("[^A-Za-z0-9._-]")

internal fun sanitizeDeviceToken(raw: String, maxLen: Int = 40): String =
    raw.replace(DEVICE_TOKEN_DISALLOWED, "_").take(maxLen)

internal expect fun posDiagPlatformName(): String

internal expect fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent)

internal expect fun posDiagPostBatch(
    endpoint: String,
    token: String,
    payloadJson: ByteArray,
    timeoutMillis: Long = 8_000L,
): Int

internal expect fun posDiagSchedulePeriodic(intervalMillis: Long, task: () -> Unit)

internal expect fun posDiagRunAsync(task: () -> Unit): Boolean

internal expect fun posDiagRunBoundedSync(timeoutMillis: Long, task: () -> Int): Int

internal expect fun posDiagSleepBriefMillis(millis: Long)

internal expect fun posDiagLoadDefaultConfig(): PosDiagConfig
