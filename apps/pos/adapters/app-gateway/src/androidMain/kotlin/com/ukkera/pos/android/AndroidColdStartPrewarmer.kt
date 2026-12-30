package com.ukkera.pos.android

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.RoomOpenDelegate
import com.ukkera.pos.database.AndroidOriginalInstallationReceiptOwner
import com.ukkera.pos.database.AndroidSelfOwnedMasterService
import com.ukkera.pos.security.SelfOwnedColdStartPrewarmer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Background startup pre-warmer invoked once asynchronously from [MainActivity.onCreate] and
 * [AndroidLocalBranchService.onCreate].
 *
 * Pre-loads and exercises pure in-memory security wire codecs, [com.ukkera.pos.security.NativeHistoryAnchorRecordV2],
 * JCA/BouncyCastle crypto primitives, Room3 runtime classes, and the bundled SQLite JNI library
 * so cold class-loading and ART JIT compilation finish before any watchdog-bounded 30-second
 * native history/setup operation begins.
 *
 * Strictly side-effect free: never touches disk, never opens AndroidKeyStore, never acquires
 * process leases or custody, never creates keys/files, and fails silently so startup can never
 * crash or stall.
 */
public object AndroidColdStartPrewarmer {
    private val scheduled = AtomicBoolean(false)
    private val executed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Schedules the one-time background warmup on [dispatcher] (default [Dispatchers.Default]).
     * Returns `true` if this call launched the background job, or `false` if already scheduled.
     */
    public fun scheduleOnce(dispatcher: CoroutineDispatcher = Dispatchers.Default): Boolean {
        if (!scheduled.compareAndSet(false, true)) return false
        scope.launch(dispatcher) { prewarmOnceSync() }
        return true
    }

    /**
     * Executes the pure in-memory warmup synchronously at most once per process.
     * Returns `true` if this call executed the warmup, or `false` if already completed/started.
     */
    public fun prewarmOnceSync(): Boolean {
        if (!executed.compareAndSet(false, true)) return false
        runWarmupPassBestEffort()
        return true
    }

    public fun runWarmupPassBestEffort() {
        runBestEffort { SelfOwnedColdStartPrewarmer.prewarmOnce() }
        runBestEffort { warmRoomAndDatabaseClasses() }
        // Maps libsqliteJni.so from the installed APK into memory on Android (zero disk write).
        // On host JVM unit tests where Android JNI libraries are absent, UnsatisfiedLinkError
        // is safely absorbed.
        runBestEffort { System.loadLibrary("sqliteJni") }
    }

    private fun warmRoomAndDatabaseClasses() {
        check(Room::class.java.name.isNotEmpty())
        check(RoomDatabase::class.java.name.isNotEmpty())
        check(RoomOpenDelegate::class.java.name.isNotEmpty())
        check(AndroidSelfOwnedMasterService::class.java.name.isNotEmpty())
        check(AndroidOriginalInstallationReceiptOwner::class.java.name.isNotEmpty())
    }

    private inline fun runBestEffort(block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Pure startup optimization: absorb any unexpected platform error.
        }
    }
}
