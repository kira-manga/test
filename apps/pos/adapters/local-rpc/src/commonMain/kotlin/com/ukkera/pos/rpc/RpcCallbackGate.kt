package com.ukkera.pos.rpc

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/**
 * Bounded concurrency and retirement-drain gate shared by Master RPC ingress components.
 *
 * Enforces a hard upper bound on simultaneous callbacks via [Semaphore], synchronously rejects new
 * admissions once retired (locally or via [isRetired]), runs optional post-callback cleanup under
 * [NonCancellable], and allows [awaitDrained] to wait until every admitted callback has finished.
 */
internal class RpcCallbackGate(
    maxCallbacks: Int,
    private val isRetired: () -> Boolean,
    private val onCleanupFailure: ((Throwable) -> Unit)? = null,
) {
    init {
        require(maxCallbacks > 0) { "maxCallbacks must be positive" }
    }

    private val gate = Mutex()
    private val slots = Semaphore(maxCallbacks)
    private var inFlight = 0
    private val drained = CompletableDeferred<Unit>()

    @Volatile
    private var retired = false

    fun markRetired() {
        retired = true
    }

    fun isLocallyRetired(): Boolean = retired

    suspend fun <T> withCallback(
        refuse: () -> T,
        cleanup: suspend () -> Unit = {},
        work: suspend () -> T,
    ): T {
        var acquired = false
        var accepted = false
        try {
            acquired = slots.tryAcquire()
            if (!acquired) return refuse()
            accepted = gate.withLock {
                if (retired || isRetired()) {
                    false
                } else {
                    inFlight++
                    true
                }
            }
            return if (accepted) work() else refuse()
        } finally {
            withContext(NonCancellable) {
                try {
                    cleanup()
                } catch (failure: Throwable) {
                    onCleanupFailure?.invoke(failure)
                    throw failure
                } finally {
                    if (accepted) {
                        gate.withLock {
                            inFlight--
                            if (retired && inFlight == 0) {
                                drained.complete(Unit)
                            }
                        }
                    }
                    if (acquired) {
                        slots.release()
                    }
                }
            }
        }
    }

    suspend fun awaitDrained() {
        retired = true
        gate.withLock {
            if (inFlight == 0) {
                drained.complete(Unit)
            }
        }
        drained.await()
    }
}
