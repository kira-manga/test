package com.ukkera.pos.app.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Entry-owned coroutine host for catalog/policy/serial publication cards (`EntryViewModel.viewModelScope`).
 *
 * Hosting in-flight head-signing, native publication, and staging `Job`s here instead of on
 * `rememberCoroutineScope()` ensures that scrolling a card out of a `LazyColumn` viewport does
 * NOT cancel an in-flight native ceremony or leave the card stuck.
 *
 * Security invariants:
 * - Genuine entry/attachment retirement, access denial, or sign-out cancels all active jobs
 *   immediately via [cancelAll] (invoked by `EntryViewModel`).
 * - Secret `CharArray` buffers passed to [launch] are wiped unconditionally on completion or cancellation.
 */
internal class PublicationCardWorkHost(
    private val scope: CoroutineScope,
) {
    private val activeJobs = mutableMapOf<String, Job>()
    private val busyStates = mutableMapOf<String, MutableStateFlow<Boolean>>()

    fun isWorking(cardKey: String): StateFlow<Boolean> =
        busyStates.getOrPut(cardKey) { MutableStateFlow(false) }.asStateFlow()

    fun isWorkingNow(cardKey: String): Boolean =
        activeJobs[cardKey]?.isActive == true

    fun launch(
        cardKey: String,
        secret: CharArray? = null,
        onFinally: () -> Unit = {},
        block: suspend () -> Unit,
    ): Job? {
        if (activeJobs[cardKey]?.isActive == true) {
            secret?.fill('\u0000')
            return null
        }
        val busyFlow = busyStates.getOrPut(cardKey) { MutableStateFlow(false) }
        busyFlow.value = true
        lateinit var launchedJob: Job
        launchedJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } finally {
                secret?.fill('\u0000')
                if (activeJobs[cardKey] === launchedJob) {
                    activeJobs.remove(cardKey)
                    busyFlow.value = false
                }
                onFinally()
            }
        }
        launchedJob.invokeOnCompletion { secret?.fill('\u0000') }
        activeJobs[cardKey] = launchedJob
        if (!launchedJob.start()) {
            if (activeJobs[cardKey] === launchedJob) {
                activeJobs.remove(cardKey)
                busyFlow.value = false
            }
            secret?.fill('\u0000')
            return null
        }
        return launchedJob
    }

    fun cancel(cardKey: String) {
        activeJobs.remove(cardKey)?.cancel()
        busyStates[cardKey]?.value = false
    }

    fun cancelAll() {
        val jobs = activeJobs.values.toList()
        activeJobs.clear()
        busyStates.values.forEach { it.value = false }
        jobs.forEach { it.cancel() }
    }
}
