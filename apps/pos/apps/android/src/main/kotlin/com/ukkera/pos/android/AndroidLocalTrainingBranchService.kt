package com.ukkera.pos.android

import android.app.Service
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import kotlinx.coroutines.Deferred

/**
 * Foreground host for exact, already-created training owners. Service disposal withdraws and
 * drains those owners through the shared coordinator; only confirmed native close releases a
 * slot. Starting this service never creates an owner, grants authority, or writes STOP.
 */
public class AndroidLocalTrainingBranchService : Service() {
    private val owned = mutableMapOf<LocalTrainingCompositionSlot, AndroidLocalTrainingSetupOwner>()
    override fun onCreate() {
        super.onCreate()
        AndroidForegroundServiceNotice.ensureChannel(this, TRAINING_CHANNEL, R.string.training_master_channel)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val slot = slotFrom(intent)
        val owner = synchronized(noticeGate) { activeOwners[slot] }
        if (slot == null || owner == null) {
            if (owned.isEmpty()) {
                // Satisfy Android 8+ startForegroundService() contract before stopping so rapid
                // owner retirement never triggers ForegroundServiceDidNotStartInTimeException.
                runCatching { startNotice() }
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }
        owned[slot] = owner
        try {
            startNotice()
        } catch (failure: IllegalStateException) {
            PosDiag.warn(
                component = "android.training.service",
                event = "foreground_service_start_not_allowed",
                fields = mapOf("slot" to slot.name, "sdkInt" to Build.VERSION.SDK_INT.toString()),
                error = failure,
            )
            owned.remove(slot)
            if (owned.isEmpty()) stopSelf(startId)
        } catch (failure: SecurityException) {
            PosDiag.warn(
                component = "android.training.service",
                event = "foreground_service_security_denied",
                fields = mapOf("slot" to slot.name, "sdkInt" to Build.VERSION.SDK_INT.toString()),
                error = failure,
            )
            owned.remove(slot)
            if (owned.isEmpty()) stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        owned.values.forEach { it.lockPresentation() }
        super.onTaskRemoved(rootIntent)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) owned.values.forEach { it.lockPresentation() }
        super.onTrimMemory(level)
    }

    override fun onDestroy() {
        // The application registry keeps closing/uncertain owners until genuine close; no
        // replacement can acquire their exact native roots while this asynchronous drain runs.
        owned.values.toList().forEach { (application as PosApplication).retireTrainingOwner(it) }
        owned.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun startNotice() {
        check(Build.VERSION.SDK_INT >= 24)
        AndroidForegroundServiceNotice.startSpecialUseForeground(
            service = this,
            channelId = TRAINING_CHANNEL,
            channelNameResId = R.string.training_master_channel,
            notificationId = TRAINING_NOTIFICATION,
            titleResId = R.string.training_master_title,
            textResId = R.string.training_master_text,
        )
    }

    private fun slotFrom(intent: Intent?): LocalTrainingCompositionSlot? {
        if (intent?.action != ACTION_RETAIN_TRAINING) return null
        val name = intent.getStringExtra(EXTRA_TRAINING_SLOT) ?: return null
        return LocalTrainingCompositionSlot.entries.firstOrNull { it.name == name }
    }

    public companion object {
        public const val ACTION_RETAIN_TRAINING: String =
            "com.ukkera.pos.local.action.RETAIN_TRAINING_COMPOSITION_V1"
        public const val EXTRA_TRAINING_SLOT: String =
            "com.ukkera.pos.local.extra.TRAINING_COMPOSITION_SLOT_V1"

        private val noticeGate = Any()
        private val activeOwners = mutableMapOf<LocalTrainingCompositionSlot, AndroidLocalTrainingSetupOwner>()
        private const val TRAINING_CHANNEL = "ukkera.training-composition.v1"
        private const val TRAINING_NOTIFICATION = 1402

        /** Register the real owner before starting; an intent alone cannot create/reopen one. */
        internal fun start(context: Context, owner: AndroidLocalTrainingSetupOwner) = synchronized(noticeGate) {
            val previous = activeOwners[owner.slot]
            check(previous == null || previous === owner)
            activeOwners[owner.slot] = owner
            try {
                val intent = Intent(context, AndroidLocalTrainingBranchService::class.java)
                    .setAction(ACTION_RETAIN_TRAINING)
                    .putExtra(EXTRA_TRAINING_SLOT, owner.slot.name)
                val component = if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
                check(component != null) { "Training composition service is unavailable" }
            } catch (failure: Throwable) {
                if (previous == null && activeOwners[owner.slot] === owner) activeOwners.remove(owner.slot)
                throw failure
            }
        }

        /** Release only the exact closed incarnation; uncertain close retains the owner. */
        internal fun stopAfter(context: Context, owner: AndroidLocalTrainingSetupOwner,
            completion: Deferred<Unit>) {
            completion.invokeOnCompletion { failure ->
                if (failure == null) synchronized(noticeGate) {
                    if (activeOwners[owner.slot] === owner) {
                        activeOwners.remove(owner.slot)
                        if (activeOwners.isEmpty()) context.stopService(
                            Intent(context, AndroidLocalTrainingBranchService::class.java))
                    }
                }
            }
        }
    }
}
