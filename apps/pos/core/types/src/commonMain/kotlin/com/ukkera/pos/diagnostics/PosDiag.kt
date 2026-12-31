package com.ukkera.pos.diagnostics

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

public enum class PosDiagLevel {
    TRACE,
    DEBUG,
    INFO,
    WARN,
    ERROR,
    FATAL,
}

@Serializable
public data class PosDiagEvent(
    public val tsMs: Long,
    public val level: String,
    public val platform: String,
    public val appVersion: String,
    public val deviceId: String,
    public val sessionId: String,
    public val role: String,
    public val component: String,
    public val event: String,
    public val correlationId: String = "",
    public val latencyMs: Long? = null,
    public val message: String = "",
    public val fields: Map<String, String> = emptyMap(),
    public val error: String = "",
    public val stackTrace: String = "",
    public val eventId: String = "",
    public val retried: Boolean = false,
)

@Serializable
public data class PosDiagBatchEnvelope(
    public val deviceId: String,
    public val platform: String,
    public val sessionId: String,
    public val appVersion: String,
    public val role: String,
    public val events: List<PosDiagEvent>,
)

public data class PosDiagConfig(
    public val endpoint: String = DEFAULT_ENDPOINT,
    public val ingestToken: String = "",
    public val deviceId: String = "unknown",
    public val sessionId: String = "",
    public val appVersion: String = "0.1.0",
    public val role: String = "",
    public val platform: String = "",
    public val flushIntervalMillis: Long = 4_000L,
    public val maxBatchSize: Int = 40,
    public val maxBufferSize: Int = 2_000,
    public val localConsoleEnabled: Boolean = true,
    public val remoteShippingEnabled: Boolean = true,
) {
    public companion object {
        public const val DEFAULT_ENDPOINT: String = "https://terminal.abdelrahmanfahmy.dev/pos-logs/v1/ingest"
    }
}

/**
 * Strict secret redaction applied to EVERY diagnostic message, field map, error, and stack trace
 * BEFORE buffering or local/remote emission. Never lets passwords, PINs, tokens, private keys,
 * recovery secrets, or raw credentials enter memory buffers or network payloads.
 */
public object PosDiagRedactor {
    private const val REDACTED: String = "[REDACTED]"
    private const val MAX_VALUE_LEN: Int = 2048
    private const val MAX_STACK_LEN: Int = 6144

    private val SECRET_KEY_REGEX: Regex = Regex(
        "(password|passwd|pwd|passphrase|passcode|pin|otp|jwt|secret|token|api.?key|hmac|private.?key|auth|bearer|cookie|session.?key|head.?secret|recovery.?key|pepper|seed|credential|card.?number|cvv|ssn|signing.?key|storage.?key|pairing.?code|invite)",
        RegexOption.IGNORE_CASE,
    )
    private val BEARER_REGEX: Regex = Regex("Bearer\\s+[A-Za-z0-9._\\-+/=]{8,}", RegexOption.IGNORE_CASE)
    private val PEM_REGEX: Regex = Regex("-----BEGIN [A-Z ]+PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]+PRIVATE KEY-----")
    private val INLINE_KV_REGEX: Regex = Regex(
        "[\"']?(password|passwd|pwd|passphrase|passcode|secret|token|pin|otp|jwt|headSecret|bearer|authorization|apiKey|api_key|privateKey|hmac|pairingCode)[\"']?\\s*[=:]\\s*(?:\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|[^\\s,;\"'&\\]\\}]+)",
        RegexOption.IGNORE_CASE,
    )
    private val PAIRING_INVITE_REGEX: Regex = Regex("\\bUKK[0-9]-[A-Za-z0-9._\\-+/=]{16,}\\b")
    private val HEX_KEY_REGEX: Regex = Regex("\\b[0-9a-fA-F]{64,}\\b")

    public fun isSecretKey(key: String): Boolean = SECRET_KEY_REGEX.containsMatchIn(key)

    public fun redactText(raw: String, maxLen: Int = MAX_VALUE_LEN): String {
        if (raw.isEmpty()) return ""
        var text = if (raw.length > maxLen) raw.substring(0, maxLen) + "...[TRUNCATED]" else raw
        text = PEM_REGEX.replace(text, REDACTED)
        text = BEARER_REGEX.replace(text, "Bearer $REDACTED")
        text = PAIRING_INVITE_REGEX.replace(text, REDACTED)
        text = INLINE_KV_REGEX.replace(text) { m -> "${m.groupValues[1]}=$REDACTED" }
        text = HEX_KEY_REGEX.replace(text) { m ->
            val v = m.value
            if (v.length >= 64) "${v.take(8)}...[HEX_REDACTED]" else v
        }
        return text
    }

    public fun redactFields(fields: Map<String, Any?>): Map<String, String> {
        if (fields.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>(fields.size.coerceAtMost(48))
        var count = 0
        for ((k, v) in fields) {
            if (count >= 48) break
            val cleanKey = k.trim().take(96)
            if (cleanKey.isEmpty()) continue
            out[cleanKey] = if (isSecretKey(cleanKey)) {
                REDACTED
            } else {
                redactText(v?.toString().orEmpty(), 1024)
            }
            count++
        }
        return out
    }

    public fun redactStackTrace(throwable: Throwable?): String {
        if (throwable == null) return ""
        return redactText(throwable.stackTraceToString(), MAX_STACK_LEN)
    }
}

public fun interface PosDiagTransport {
    /** Returns HTTP status code (e.g. 202) or <= 0 on transport/validation failure. */
    public fun post(endpoint: String, token: String, payloadJson: ByteArray): Int
}

/**
 * Validates HTTP responses from the centralized POS log ingest endpoint so upstream proxy
 * error pages wrapped as HTTP 200 (e.g. Oblien `X-Oblien-Error-Status: 502` HTML pages) are
 * never misclassified as successful deliveries and silently dropped.
 */
public object PosDiagDeliveryValidator {
    private val validatorJson: Json = Json { ignoreUnknownKeys = true }

    public fun validate(
        statusCode: Int,
        contentType: String?,
        proxyErrorStatusHeader: String?,
        bodyText: String?,
    ): Int {
        if (statusCode !in 200..299) return statusCode
        if (!proxyErrorStatusHeader.isNullOrBlank()) return -502
        val ct = contentType?.trim()?.lowercase().orEmpty()
        if (!ct.startsWith("application/json")) return -502
        val raw = bodyText?.trim().orEmpty()
        if (raw.isEmpty()) return -502
        val okFlag = runCatching {
            val root = validatorJson.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonObject
            (root?.get("ok") as? kotlinx.serialization.json.JsonPrimitive)?.let { prim ->
                !prim.isString && prim.content == "true"
            } == true
        }.getOrDefault(false)
        if (!okFlag) return -502
        return statusCode
    }
}

/**
 * Process-wide, non-blocking, strictly redacted diagnostic logger & background compressed-batch shipper.
 * Safe to invoke from any thread, coroutine, UI composable, or native custody callback.
 */
public object PosDiag {
    private const val MAX_BATCH_RETRIES: Int = 2

    private data class BufferedEvent(
        val event: PosDiagEvent,
        val retryCount: Int = 0,
    )

    private val json: Json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val lock: PosDiagLock = PosDiagLock()
    private val ring: ArrayDeque<BufferedEvent> = ArrayDeque(256)

    private var config: PosDiagConfig = defaultInitialConfig()
    private var transport: PosDiagTransport = PosDiagTransport { endpoint, token, payload ->
        posDiagPostBatch(endpoint, token, payload)
    }
    private var schedulerStarted: Boolean = false
    private var shippingInFlight: Boolean = false
    private var flushQueued: Boolean = false
    private var flushForcePending: Boolean = false
    private var consecutiveFailures: Int = 0
    private var nextAllowedShipMs: Long = 0L
    private var droppedCount: Long = 0L
    private var nextEventSeq: Long = 0L

    private fun defaultInitialConfig(): PosDiagConfig {
        val defaults = posDiagLoadDefaultConfig()
        val sessionId = defaults.sessionId.ifBlank { generateShortSessionId() }
        val platform = defaults.platform.ifBlank { posDiagPlatformName() }
        return defaults.copy(sessionId = sessionId, platform = platform)
    }

    private fun generateShortSessionId(): String {
        val now = posDiagNowMillis().toString(16)
        val mix = (posDiagNowMillis() xor 0x5A3C9E17L).toULong().toString(16).takeLast(6)
        return "s-${now.takeLast(8)}-$mix"
    }

    public fun configure(
        endpoint: String? = null,
        ingestToken: String? = null,
        deviceId: String? = null,
        sessionId: String? = null,
        appVersion: String? = null,
        role: String? = null,
        platform: String? = null,
        localConsoleEnabled: Boolean? = null,
        remoteShippingEnabled: Boolean? = null,
        customTransport: PosDiagTransport? = null,
    ) {
        var shouldStartScheduler = false
        var flushInterval = 3_000L
        lock.withLock {
            val cur = config
            config = cur.copy(
                endpoint = endpoint?.trim()?.ifEmpty { cur.endpoint } ?: cur.endpoint,
                ingestToken = ingestToken?.trim() ?: cur.ingestToken,
                deviceId = deviceId?.trim()?.ifEmpty { cur.deviceId } ?: cur.deviceId,
                sessionId = sessionId?.trim()?.ifEmpty { cur.sessionId } ?: cur.sessionId,
                appVersion = appVersion?.trim()?.ifEmpty { cur.appVersion } ?: cur.appVersion,
                role = role?.trim() ?: cur.role,
                platform = platform?.trim()?.ifEmpty { cur.platform } ?: cur.platform,
                localConsoleEnabled = localConsoleEnabled ?: cur.localConsoleEnabled,
                remoteShippingEnabled = remoteShippingEnabled ?: cur.remoteShippingEnabled,
            )
            if (customTransport != null) transport = customTransport
            if (!schedulerStarted && config.remoteShippingEnabled && config.ingestToken.isNotBlank()) {
                schedulerStarted = true
                shouldStartScheduler = true
                flushInterval = config.flushIntervalMillis
            }
        }
        if (shouldStartScheduler) {
            posDiagSchedulePeriodic(flushInterval) {
                triggerFlushAsync(force = false)
            }
        }
    }

    public fun setDeviceContext(deviceId: String? = null, role: String? = null, appVersion: String? = null) {
        configure(deviceId = deviceId, role = role, appVersion = appVersion)
    }

    public fun currentSessionId(): String = lock.withLock { config.sessionId }

    public fun trace(
        component: String,
        event: String,
        message: String = "",
        fields: Map<String, Any?> = emptyMap(),
        correlationId: String = "",
        latencyMs: Long? = null,
    ): Unit = record(PosDiagLevel.TRACE, component, event, message, fields, correlationId, latencyMs, null)

    public fun debug(
        component: String,
        event: String,
        message: String = "",
        fields: Map<String, Any?> = emptyMap(),
        correlationId: String = "",
        latencyMs: Long? = null,
    ): Unit = record(PosDiagLevel.DEBUG, component, event, message, fields, correlationId, latencyMs, null)

    public fun info(
        component: String,
        event: String,
        message: String = "",
        fields: Map<String, Any?> = emptyMap(),
        correlationId: String = "",
        latencyMs: Long? = null,
    ): Unit = record(PosDiagLevel.INFO, component, event, message, fields, correlationId, latencyMs, null)

    public fun warn(
        component: String,
        event: String,
        message: String = "",
        fields: Map<String, Any?> = emptyMap(),
        correlationId: String = "",
        latencyMs: Long? = null,
        error: Throwable? = null,
    ): Unit = record(PosDiagLevel.WARN, component, event, message, fields, correlationId, latencyMs, error)

    public fun error(
        component: String,
        event: String,
        message: String = "",
        fields: Map<String, Any?> = emptyMap(),
        correlationId: String = "",
        latencyMs: Long? = null,
        error: Throwable? = null,
    ): Unit = record(PosDiagLevel.ERROR, component, event, message, fields, correlationId, latencyMs, error)

    /**
     * Synchronous fatal diagnostic entry point for pre-`halt(70)` / pre-`SIGKILL` / custody-fault
     * paths. Passes through [PosDiagRedactor] identically to [error]/[warn] and flushes locally
     * (stderr/Log.e/NSLog + `fsync`ed local file sink where supported) synchronously on the caller
     * thread before returning.
     */
    public fun fatal(
        component: String,
        event: String,
        message: String = "",
        fields: Map<String, Any?> = emptyMap(),
        correlationId: String = "",
        latencyMs: Long? = null,
        error: Throwable? = null,
    ): Unit = record(PosDiagLevel.FATAL, component, event, message, fields, correlationId, latencyMs, error)

    public fun rpc(
        component: String,
        method: String,
        outcome: String,
        latencyMs: Long,
        correlationId: String = "",
        fields: Map<String, Any?> = emptyMap(),
        error: Throwable? = null,
    ) {
        val lvl = if (error != null || outcome.startsWith("ERR") || outcome.startsWith("FAIL") || outcome == "UNAVAILABLE") {
            PosDiagLevel.WARN
        } else {
            PosDiagLevel.INFO
        }
        val merged = LinkedHashMap<String, Any?>(fields.size + 2)
        merged["rpcMethod"] = method
        merged["outcome"] = outcome
        merged.putAll(fields)
        record(lvl, component, "rpc_$method", "$method -> $outcome (${latencyMs}ms)", merged, correlationId, latencyMs, error)
    }

    public fun record(
        level: PosDiagLevel,
        component: String,
        event: String,
        message: String = "",
        fields: Map<String, Any?> = emptyMap(),
        correlationId: String = "",
        latencyMs: Long? = null,
        throwable: Throwable? = null,
    ) {
        val now = posDiagNowMillis()
        val redactedMsg = PosDiagRedactor.redactText(message)
        val redactedFields = PosDiagRedactor.redactFields(fields)
        val errText = throwable?.let {
            PosDiagRedactor.redactText("${it::class.simpleName ?: "Throwable"}: ${it.message.orEmpty()}", 1024)
        }.orEmpty()
        val stack = if (level == PosDiagLevel.ERROR || level == PosDiagLevel.FATAL || level == PosDiagLevel.WARN) {
            PosDiagRedactor.redactStackTrace(throwable)
        } else {
            ""
        }

        var localEmit = false
        var triggerImmediate = false
        var shouldStartScheduler = false
        var flushInterval = 3_000L
        lateinit var entry: PosDiagEvent

        lock.withLock {
            val cur = config
            val seq = ++nextEventSeq
            entry = PosDiagEvent(
                tsMs = now,
                level = level.name,
                platform = cur.platform,
                appVersion = cur.appVersion,
                deviceId = cur.deviceId,
                sessionId = cur.sessionId,
                role = cur.role,
                component = component.take(64),
                event = event.take(96),
                correlationId = correlationId.take(64),
                latencyMs = latencyMs,
                message = redactedMsg,
                fields = redactedFields,
                error = errText,
                stackTrace = stack,
                eventId = "${cur.sessionId}-$seq",
                retried = false,
            )
            localEmit = cur.localConsoleEnabled
            if (cur.remoteShippingEnabled) {
                while (ring.size >= cur.maxBufferSize) {
                    ring.removeFirst()
                    droppedCount++
                }
                ring.addLast(BufferedEvent(entry, retryCount = 0))
                if (!schedulerStarted && cur.ingestToken.isNotBlank()) {
                    schedulerStarted = true
                    shouldStartScheduler = true
                    flushInterval = cur.flushIntervalMillis
                }
                if (cur.ingestToken.isNotBlank() && (level == PosDiagLevel.ERROR || level == PosDiagLevel.FATAL || ring.size >= cur.maxBatchSize)) {
                    triggerImmediate = true
                }
            }
        }

        if (localEmit) {
            try {
                posDiagEmitLocal(level, entry)
            } catch (_: Throwable) {
                // Logging must NEVER disrupt POS execution.
            }
        }
        if (shouldStartScheduler) {
            posDiagSchedulePeriodic(flushInterval) {
                triggerFlushAsync(force = false)
            }
        }
        if (triggerImmediate) {
            triggerFlushAsync(force = false)
        }
    }

    /** Triggers a non-blocking background flush (e.g. on app pause/background or service stop). */
    public fun flushNow() {
        triggerFlushAsync(force = true)
    }

    /** Synchronous single-batch flush intended for deterministic unit tests and clean process shutdown. */
    public fun flushBlockingForTest(): Int = drainOneBatchSync(force = true)

    private fun triggerFlushAsync(force: Boolean) {
        var shouldSubmit = false
        lock.withLock {
            if (force) flushForcePending = true
            if (!flushQueued && !shippingInFlight) {
                flushQueued = true
                shouldSubmit = true
            }
        }
        if (!shouldSubmit) return
        posDiagRunAsync {
            try {
                while (true) {
                    var rounds = 0
                    while (rounds < 5) {
                        val useForce = lock.withLock {
                            val f = flushForcePending
                            flushForcePending = false
                            f
                        }
                        val sent = drainOneBatchSync(force = useForce)
                        if (sent <= 0) break
                        rounds++
                    }
                    val continueForced = lock.withLock {
                        if (flushForcePending && ring.isNotEmpty()) {
                            true
                        } else {
                            flushQueued = false
                            flushForcePending = false
                            false
                        }
                    }
                    if (!continueForced) break
                }
            } catch (_: Throwable) {
                lock.withLock {
                    flushQueued = false
                    flushForcePending = false
                }
            }
        }
    }

    private fun drainOneBatchSync(force: Boolean): Int {
        var batch: List<BufferedEvent> = emptyList()
        var curConfig: PosDiagConfig? = null
        var curTransport: PosDiagTransport? = null
        val now = posDiagNowMillis()

        var skip = false
        lock.withLock {
            val cur = config
            if (shippingInFlight ||
                !cur.remoteShippingEnabled ||
                cur.ingestToken.isBlank() ||
                cur.endpoint.isBlank() ||
                (!force && now < nextAllowedShipMs) ||
                ring.isEmpty()
            ) {
                skip = true
            } else {
                val count = ring.size.coerceAtMost(cur.maxBatchSize)
                val list = ArrayList<BufferedEvent>(count)
                repeat(count) { list.add(ring.removeFirst()) }
                batch = list
                curConfig = cur
                curTransport = transport
                shippingInFlight = true
            }
        }
        if (skip) return 0

        val cfg = curConfig ?: return 0
        val tx = curTransport ?: return 0
        var succeeded = false
        var lastStatus = -1
        var lastErrorText = ""
        try {
            val envelope = PosDiagBatchEnvelope(
                deviceId = cfg.deviceId,
                platform = cfg.platform,
                sessionId = cfg.sessionId,
                appVersion = cfg.appVersion,
                role = cfg.role,
                events = batch.map { it.event },
            )
            val payload = json.encodeToString(envelope).encodeToByteArray()
            val status = tx.post(cfg.endpoint, cfg.ingestToken, payload)
            lastStatus = status
            succeeded = status in 200..299
        } catch (t: Throwable) {
            lastErrorText = PosDiagRedactor.redactText("${t::class.simpleName ?: "Throwable"}: ${t.message.orEmpty()}", 256)
            succeeded = false
        } finally {
            var warnFailureCount = 0
            var localConsole = false
            lock.withLock {
                shippingInFlight = false
                localConsole = config.localConsoleEnabled
                if (succeeded) {
                    consecutiveFailures = 0
                    nextAllowedShipMs = 0L
                } else {
                    consecutiveFailures = (consecutiveFailures + 1).coerceAtMost(8)
                    val backoffMs = (2_000L shl (consecutiveFailures - 1)).coerceAtMost(60_000L)
                    nextAllowedShipMs = posDiagNowMillis() + backoffMs
                    // Re-queue failed batch up to MAX_BATCH_RETRIES with the SAME eventId and
                    // retried=true so downstream ingest can deduplicate cleanly without unbounded resend storms.
                    val retryable = batch.mapNotNull { item ->
                        if (item.retryCount < MAX_BATCH_RETRIES) {
                            BufferedEvent(
                                event = if (item.event.retried) item.event else item.event.copy(retried = true),
                                retryCount = item.retryCount + 1,
                            )
                        } else {
                            droppedCount++
                            null
                        }
                    }
                    val space = (config.maxBufferSize - ring.size).coerceAtLeast(0)
                    val keep = retryable.takeLast(space)
                    for (i in keep.indices.reversed()) {
                        ring.addFirst(keep[i])
                    }
                    if (keep.size < retryable.size) {
                        droppedCount += (retryable.size - keep.size)
                    }
                    if (consecutiveFailures == 1 || consecutiveFailures == 4 || consecutiveFailures == 8) {
                        warnFailureCount = consecutiveFailures
                    }
                }
            }
            if (warnFailureCount > 0 && localConsole) {
                runCatching {
                    val diagEvent = PosDiagEvent(
                        tsMs = posDiagNowMillis(),
                        level = PosDiagLevel.WARN.name,
                        platform = cfg.platform,
                        appVersion = cfg.appVersion,
                        deviceId = cfg.deviceId,
                        sessionId = cfg.sessionId,
                        role = cfg.role,
                        component = "pos_diag",
                        event = "ship_failed",
                        message = "Remote log batch rejected or unreachable; retained in retry buffer",
                        fields = mapOf(
                            "status" to lastStatus.toString(),
                            "failures" to warnFailureCount.toString(),
                            "batchSize" to batch.size.toString(),
                        ),
                        error = lastErrorText,
                    )
                    posDiagEmitLocal(PosDiagLevel.WARN, diagEvent)
                }
            }
        }
        return if (succeeded) batch.size else 0
    }

    public fun bufferedCount(): Int = lock.withLock { ring.size }

    public fun resetForTest(testConfig: PosDiagConfig, testTransport: PosDiagTransport) {
        lock.withLock {
            ring.clear()
            config = testConfig
            transport = testTransport
            schedulerStarted = true
            shippingInFlight = false
            flushQueued = false
            flushForcePending = false
            consecutiveFailures = 0
            nextAllowedShipMs = 0L
            droppedCount = 0L
            nextEventSeq = 0L
        }
    }
}
