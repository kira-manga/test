package com.ukkera.pos.diagnostics

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Lightweight, secret-free, coroutine-context-propagated end-to-end user-action tracer.
 *
 * Captures the full wall-clock time of a user action (e.g. `SIGN_IN`, `TAB_READ`, `WRITE_SUBMIT`,
 * `BACKGROUND_POLL`, `PAIRING_CONNECT`) together with every RPC fired during that action and
 * optional per-stage breakdowns. Emits ONE structured `action.trace` event into [PosDiag]
 * (`WARN` when total elapsed >= [SLOW_ACTION_THRESHOLD_MS], `INFO` otherwise) so hidden latency
 * spikes or redundant RPC fan-out are immediately visible in device and VPS diagnostic logs.
 *
 * Thread-safe across JVM, Android, and Kotlin/Native (lock-free CAS via [MutableStateFlow]).
 * Contains zero credentials, passwords, bearer tokens, or business payload data.
 */
public class PosActionTrace private constructor(
    public val action: String,
    public val detail: String = "",
) : AbstractCoroutineContextElement(Key) {
    public companion object Key : CoroutineContext.Key<PosActionTrace> {
        public const val SLOW_ACTION_THRESHOLD_MS: Long = 500L
        private const val MAX_RPCS: Int = 32
        private const val MAX_STAGES: Int = 16

        public suspend fun current(): PosActionTrace? = currentCoroutineContext()[Key]

        public suspend fun recordRpc(operation: String, durationMs: Long, ok: Boolean) {
            currentCoroutineContext()[Key]?.addRpc(operation, durationMs, ok)
        }

        public suspend fun recordStage(name: String, durationMs: Long) {
            currentCoroutineContext()[Key]?.addStage(name, durationMs)
        }

        public suspend fun <T> trace(
            action: String,
            detail: String = "",
            block: suspend (PosActionTrace) -> T,
        ): T {
            val existing = currentCoroutineContext()[Key]
            if (existing != null) {
                return block(existing)
            }
            val created = PosActionTrace(action, detail)
            val mark = TimeSource.Monotonic.markNow()
            var outcome = "ok"
            var wasCancelled = false
            var originalCancellation: CancellationException? = null
            try {
                return withContext(created) {
                    try {
                        block(created)
                    } catch (cancelled: CancellationException) {
                        originalCancellation = cancelled
                        throw cancelled
                    }
                }
            } catch (cancelled: CancellationException) {
                outcome = "cancelled"
                wasCancelled = true
                throw originalCancellation ?: cancelled
            } catch (failure: Throwable) {
                outcome = failure::class.simpleName ?: "error"
                throw failure
            } finally {
                val totalMs = mark.elapsedNow().inWholeMilliseconds
                created.emit(totalMs, outcome, wasCancelled)
            }
        }
    }

    private data class RpcSample(val operation: String, val durationMs: Long, val ok: Boolean)
    private data class StageSample(val name: String, val durationMs: Long)

    private val rpcs = MutableStateFlow<List<RpcSample>>(emptyList())
    private val stages = MutableStateFlow<List<StageSample>>(emptyList())

    public fun addRpc(operation: String, durationMs: Long, ok: Boolean) {
        val sample = RpcSample(operation.take(64), durationMs.coerceAtLeast(0L), ok)
        rpcs.update { current -> if (current.size < MAX_RPCS) current + sample else current }
    }

    public fun addStage(name: String, durationMs: Long) {
        val sample = StageSample(name.take(48), durationMs.coerceAtLeast(0L))
        stages.update { current -> if (current.size < MAX_STAGES) current + sample else current }
    }

    public fun rpcCount(): Int = rpcs.value.size

    public fun rpcOperations(): List<String> = rpcs.value.map { it.operation }

    private fun emit(totalMs: Long, outcome: String, cancelled: Boolean = false) {
        val recordedRpcs = rpcs.value
        val recordedStages = stages.value
        val rpcTotalMs = recordedRpcs.sumOf { it.durationMs }
        val fields = LinkedHashMap<String, String>(8)
        fields["action"] = action.take(48)
        if (detail.isNotEmpty()) fields["detail"] = detail.take(64)
        fields["outcome"] = outcome.take(48)
        fields["totalMs"] = totalMs.toString()
        fields["rpcCount"] = recordedRpcs.size.toString()
        fields["rpcTotalMs"] = rpcTotalMs.toString()
        if (recordedRpcs.isNotEmpty()) {
            fields["rpcs"] = recordedRpcs.joinToString(",") { sample ->
                val status = if (sample.ok) "" else "!"
                "${sample.operation}$status(${sample.durationMs}ms)"
            }
        }
        if (recordedStages.isNotEmpty()) {
            fields["stages"] = recordedStages.joinToString(",") { "${it.name}=${it.durationMs}ms" }
        }
        // Routine coroutine cancellations (tab navigation, scope teardown) are never errors/warnings.
        val level = if (!cancelled && totalMs >= SLOW_ACTION_THRESHOLD_MS) PosDiagLevel.WARN else PosDiagLevel.INFO
        PosDiag.record(
            level = level,
            component = "pos.perf",
            event = "action.trace",
            latencyMs = totalMs,
            fields = fields,
        )
    }
}
