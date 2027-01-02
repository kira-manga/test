package com.ukkera.pos.rpc

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Bounded queue for retained one-shot RPC operations owned by [LocalRpcOriginalClientOwner].
 * Tracks active worker jobs, enforces concurrency caps, delivers results exactly once to the
 * awaiting caller, and destroys abandoned/retired results on cancellation or transport loss.
 */
internal class RetainedRpcOperationQueue(
    private val gate: Mutex,
    private val scope: CoroutineScope,
    private val maxConcurrent: Int,
) {
    internal class Operation<T : Any>(
        private val destroyValue: (T) -> Unit,
    ) {
        lateinit var worker: Job
        val completed: CompletableDeferred<Unit> = CompletableDeferred()
        var awaiting: Boolean = true
        var result: Result<T>? = null

        fun destroyResult() {
            result?.getOrNull()?.let(destroyValue)
            result = null
        }

        fun destroyCandidate(value: T?) {
            value?.let(destroyValue)
        }
    }

    private val operations = mutableSetOf<Operation<*>>()
    private val workers = mutableSetOf<Job>()

    fun denyAllLocked() {
        operations.forEach { operation ->
            operation.awaiting = false
            operation.destroyResult()
        }
    }

    fun snapshotWorkersLocked(): List<Job> = workers.toList()

    fun clearLocked() {
        operations.clear()
        workers.clear()
    }

    suspend fun <I, T : Any> execute(
        isCurrentLocked: () -> Boolean,
        canDeliverResultLocked: () -> Boolean = isCurrentLocked,
        prepareInputLocked: () -> I?,
        destroyInput: (I) -> Unit,
        destroyResult: (T) -> Unit,
        unavailable: () -> T,
        busy: () -> T,
        retiredMessage: String = "Selected original Client is retired",
        missingResultMessage: String = retiredMessage,
        onRetiredWaiterLocked: ((Throwable?) -> Unit)? = null,
        runWorker: suspend (I, Operation<T>) -> Unit,
    ): T {
        currentCoroutineContext().ensureActive()
        var saturated = false
        val operation = gate.withLock {
            if (!isCurrentLocked()) return@withLock null
            workers.removeAll { it.isCompleted }
            if (operations.size >= maxConcurrent || workers.size >= maxConcurrent) {
                saturated = true
                return@withLock null
            }
            val input = prepareInputLocked() ?: return@withLock null
            try {
                Operation(destroyResult).also { admitted ->
                    admitted.worker = scope.launch(start = CoroutineStart.LAZY) {
                        runWorker(input, admitted)
                    }
                    operations.add(admitted)
                    workers.add(admitted.worker)
                    if (!admitted.worker.start()) {
                        operations.remove(admitted)
                        workers.remove(admitted.worker)
                        error(retiredMessage)
                    }
                }
            } catch (failure: Throwable) {
                destroyInput(input)
                throw failure
            }
        } ?: return if (saturated) busy() else unavailable()

        try {
            operation.completed.await()
            currentCoroutineContext().ensureActive()
            return gate.withLock {
                currentCoroutineContext().ensureActive()
                val deliverable = operation.awaiting && canDeliverResultLocked()
                if (!deliverable) {
                    onRetiredWaiterLocked?.invoke(operation.result?.exceptionOrNull())
                }
                check(deliverable) { retiredMessage }
                val result = checkNotNull(operation.result) { missingResultMessage }
                operation.result = null
                operation.awaiting = false
                operations.remove(operation)
                result.getOrThrow()
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                gate.withLock {
                    operation.awaiting = false
                    operation.destroyResult()
                    if (operation.completed.isCompleted) operations.remove(operation)
                }
            }
            throw failure
        }
    }

    suspend fun <T : Any> completeWorker(
        operation: Operation<T>,
        value: T?,
        failure: Throwable?,
        isStillCurrentLocked: () -> Boolean,
        preserveFailureWhenRetired: Boolean = false,
        retiredMessage: String = "Selected original Client is retired",
    ) {
        withContext(NonCancellable) {
            gate.withLock {
                val stillActive = operation.awaiting && isStillCurrentLocked()
                if (stillActive && failure == null && value != null) {
                    operation.result = Result.success(value)
                } else {
                    operation.destroyCandidate(value)
                    val resolvedFailure = if (preserveFailureWhenRetired || stillActive) {
                        failure ?: IllegalStateException(retiredMessage)
                    } else {
                        IllegalStateException(retiredMessage)
                    }
                    operation.result = Result.failure(resolvedFailure)
                }
                if (!operation.awaiting) {
                    operation.destroyResult()
                    operations.remove(operation)
                }
                operation.completed.complete(Unit)
            }
        }
    }
}
