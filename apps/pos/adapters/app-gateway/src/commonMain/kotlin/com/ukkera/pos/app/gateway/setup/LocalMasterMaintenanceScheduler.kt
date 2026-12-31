package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Shared periodic scheduler for Master backups and 90-day storage maintenance across Desktop,
 * Android, and iOS. Safe to cancel from `beforeRetirement` as well as explicit host shutdown,
 * preventing leaked background coroutines on internal coordinator retirement.
 */
public class LocalMasterMaintenanceScheduler(
    private val scope: CoroutineScope,
    private val diagComponent: String = "setup.maintenance.scheduler",
    private val intervalMillis: Long = DEFAULT_INTERVAL_MILLIS,
    private val shouldRun: () -> Boolean = { true },
    private val runBackup: suspend () -> Unit,
    private val runMaintenance: suspend () -> Unit,
) {
    private val lock = LocalSetupMonitor()
    private var job: Job? = null
    private var stopped = false

    /** Starts the periodic loop if not already running or stopped. Idempotent. */
    public fun start(): Job? = withSetupLock(lock) {
        if (stopped) return@withSetupLock null
        job?.takeIf { it.isActive }?.let { return@withSetupLock it }
        scope.launch {
            while (isActive) {
                delay(intervalMillis)
                if (!isActive || !shouldRun()) continue
                runTick()
            }
        }.also { job = it }
    }

    /** Executes one backup + maintenance tick safely, logging non-cancellation failures. */
    public suspend fun runTick() {
        try {
            runBackup()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn(diagComponent, "scheduled_backup_failed", error = failure)
        }
        try {
            runMaintenance()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn(diagComponent, "scheduled_maintenance_failed", error = failure)
        }
    }

    /** Cancels any active scheduler loop and prevents restart. Safe to call multiple times. */
    public fun stop() {
        val active = withSetupLock(lock) {
            stopped = true
            job.also { job = null }
        }
        active?.cancel()
    }

    public fun isRunning(): Boolean = withSetupLock(lock) { !stopped && job?.isActive == true }

    public companion object {
        public const val DEFAULT_INTERVAL_MILLIS: Long = 15L * 60L * 1000L
    }
}
