package com.ukkera.pos.rpc

import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shared Host trust-invalidation collector and bounded exponential-backoff reload loop.
 *
 * Invalidations are wake-up hints only; [reload] always consults the complete authoritative trust
 * store. Transient reload errors retry with bounded backoff so revoked peers cannot remain trusted
 * indefinitely, waking immediately when a newer invalidation arrives or the coroutine is cancelled.
 */
internal object LocalRpcTrustRefreshLoop {
    internal enum class LivenessOutcome {
        CONTINUE,
        STOP,
        FAIL_RETIRE,
    }

    internal const val DEFAULT_BURST_RETRIES: Int = 3

    internal fun defaultBackoffMillis(attempt: Int, burstStepMs: Long = 500L): Long = when {
        attempt < DEFAULT_BURST_RETRIES -> burstStepMs * attempt
        attempt == DEFAULT_BURST_RETRIES -> 5_000L
        attempt == DEFAULT_BURST_RETRIES + 1 -> 15_000L
        else -> 30_000L
    }

    suspend fun run(
        scope: CoroutineScope,
        invalidations: Flow<Unit>,
        diagComponent: String,
        retryEventName: String = "trust_refresh_retry",
        livenessIntervalMs: Long? = null,
        onLivenessTick: (suspend () -> LivenessOutcome)? = null,
        isStopped: () -> Boolean = { false },
        shouldRetryOnError: suspend (Throwable) -> Boolean = { true },
        backoffMillis: (Int) -> Long = { attempt -> defaultBackoffMillis(attempt) },
        reload: suspend () -> Unit,
        onFatalRetire: suspend (Throwable) -> Unit,
    ) {
        try {
            val wakeups = Channel<Unit>(Channel.CONFLATED)
            val collector = scope.launch {
                try {
                    invalidations.collect {
                        wakeups.trySend(Unit)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn(
                        component = diagComponent,
                        event = "trust_invalidation_collector_error",
                        error = failure,
                    )
                    wakeups.close(failure)
                } finally {
                    wakeups.close()
                }
            }
            try {
                while (!isStopped()) {
                    val received = if (livenessIntervalMs != null && onLivenessTick != null) {
                        @OptIn(ExperimentalCoroutinesApi::class)
                        select<ChannelResult<Unit>?> {
                            wakeups.onReceiveCatching { it }
                            onTimeout(livenessIntervalMs) { null }
                        }
                    } else {
                        wakeups.receiveCatching()
                    }
                    if (received == null) {
                        when (onLivenessTick!!.invoke()) {
                            LivenessOutcome.CONTINUE -> continue
                            LivenessOutcome.STOP -> break
                            LivenessOutcome.FAIL_RETIRE -> {
                                PosDiag.warn(
                                    component = diagComponent,
                                    event = "host_source_no_longer_current_closing",
                                )
                                throw IllegalStateException("Original RPC Host source is no longer current")
                            }
                        }
                    }
                    if (received.isClosed) {
                        received.exceptionOrNull()?.let { throw it }
                        break
                    }
                    if (isStopped()) break
                    var attempt = 0
                    while (!isStopped()) {
                        val reloaded = try {
                            reload()
                            true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            if (!shouldRetryOnError(failure)) throw failure
                            attempt++
                            val delayMs = backoffMillis(attempt)
                            PosDiag.warn(
                                component = diagComponent,
                                event = retryEventName,
                                fields = mapOf(
                                    "attempt" to attempt.toString(),
                                    "nextDelayMs" to delayMs.toString(),
                                ),
                                error = failure,
                            )
                            false
                        }
                        if (reloaded || isStopped()) break
                        val delayMs = backoffMillis(attempt)
                        val wakeupResult = withTimeoutOrNull(delayMs) {
                            wakeups.receiveCatching()
                        }
                        if (wakeupResult != null) {
                            if (wakeupResult.isClosed) {
                                wakeupResult.exceptionOrNull()?.let { throw it }
                                break
                            } else {
                                attempt = 0
                            }
                        }
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    collector.cancelAndJoin()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.error(
                component = diagComponent,
                event = "trust_refresh_fatal_retire",
                error = failure,
            )
            withContext(NonCancellable) {
                onFatalRetire(failure)
            }
        }
    }
}
