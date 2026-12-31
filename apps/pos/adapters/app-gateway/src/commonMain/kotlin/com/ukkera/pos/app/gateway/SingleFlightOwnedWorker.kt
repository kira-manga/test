package com.ukkera.pos.app.gateway

import com.ukkera.pos.diagnostics.PosActionTrace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Bounded, UI-cancellation-safe owned worker runner shared by [LocalEndpointBranchGateway] and
 * [LocalEndpointEnrollmentGateway].
 *
 * Releases admission permits and runs [finished] cleanup (e.g., wiping passwords / clearing
 * caller-visible flags) inside `finally` *before* sending the result on the reply channel,
 * eliminating the sequential-call race with `job.invokeOnCompletion` on another dispatcher thread.
 */
internal class SingleFlightOwnedWorker(
    private val scope: CoroutineScope,
    private val closed: StateFlow<Boolean>,
    private val component: String,
    maxConcurrent: Int = 1,
) {
    init {
        require(maxConcurrent >= 1)
    }

    private val admission = Semaphore(maxConcurrent)

    suspend fun <T> run(
        unavailable: () -> T,
        dispose: (T) -> Unit = {},
        finished: () -> Unit = {},
        block: suspend () -> T,
    ): T {
        val replies = Channel<T>(1, onUndeliveredElement = dispose)
        var started = false
        var admitted = false
        val completed = MutableStateFlow(false)
        fun completeOnce() {
            if (completed.compareAndSet(false, true)) {
                try {
                    finished()
                } finally {
                    if (admitted) admission.release()
                }
            }
        }
        try {
            currentCoroutineContext().ensureActive()
            if (closed.value || !admission.tryAcquire()) return unavailable()
            admitted = true
            val traceContext: CoroutineContext =
                currentCoroutineContext()[PosActionTrace.Key] ?: EmptyCoroutineContext
            val job = scope.launch(traceContext) {
                var result: T? = null
                var hasResult = false
                try {
                    result = try {
                        block()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        logGatewayException(component, "admit", failure)
                        unavailable()
                    }
                    hasResult = true
                } finally {
                    // Release caller-visible guards and admission permit BEFORE waking
                    // replies.receive(), so an immediate sequential retry never races with
                    // job.invokeOnCompletion on another dispatcher thread.
                    completeOnce()
                }
                if (hasResult) {
                    @Suppress("UNCHECKED_CAST")
                    val delivered: T = result as T
                    if (!replies.trySend(delivered).isSuccess) dispose(delivered)
                }
            }
            started = true
            job.invokeOnCompletion {
                completeOnce()
                replies.close()
            }
            return replies.receive()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logGatewayException(component, "admit_outer", failure)
            return unavailable()
        } finally {
            replies.cancel()
            if (!started) completeOnce()
        }
    }
}
