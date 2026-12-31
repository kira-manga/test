package com.ukkera.pos.types

import com.ukkera.pos.diagnostics.PosDiagLock
import kotlin.time.TimeSource

/**
 * Per-device timeout presets controlling how long an authenticated POS session remains unlocked
 * while the app is backgrounded before automatically locking on return to the foreground.
 */
public enum class BackgroundGracePreset(
    public val id: String,
    public val durationMillis: Long,
) {
    FIVE_MINUTES("5m", 5L * 60_000L),
    FIFTEEN_MINUTES("15m", 15L * 60_000L),
    THIRTY_MINUTES("30m", 30L * 60_000L),
    ONE_HOUR("60m", 60L * 60_000L),
    FOUR_HOURS("240m", 240L * 60_000L),
    ;

    public companion object {
        public val DEFAULT: BackgroundGracePreset = FIFTEEN_MINUTES

        public fun fromIdOrDefault(id: String?): BackgroundGracePreset =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

private val monotonicOrigin: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow()

/** Monotonic elapsed milliseconds since process initialization (immune to wall-clock adjustments). */
public fun posMonotonicMillis(): Long = monotonicOrigin.elapsedNow().inWholeMilliseconds

internal expect fun readPersistedBackgroundGracePresetId(): String?

internal expect fun writePersistedBackgroundGracePresetId(id: String)

/**
 * Cross-platform per-device store for [BackgroundGracePreset].
 * Persists locally via platform preferences (`SharedPreferences` on Android, `NSUserDefaults` on
 * iOS, `java.util.prefs.Preferences` with safe in-memory fallback on JVM) and notifies registered
 * listeners immediately when changed.
 */
public object PosBackgroundGraceStore {
    private val lock: PosDiagLock = PosDiagLock()
    private var cached: BackgroundGracePreset? = null
    private var nextListenerId: Long = 1L
    private val listeners: MutableMap<Long, (BackgroundGracePreset) -> Unit> = LinkedHashMap()

    public fun current(): BackgroundGracePreset = lock.withLock {
        cached ?: BackgroundGracePreset.fromIdOrDefault(readPersistedBackgroundGracePresetId()).also {
            cached = it
        }
    }

    public fun set(preset: BackgroundGracePreset) {
        val snapshot: List<(BackgroundGracePreset) -> Unit> = lock.withLock {
            cached = preset
            writePersistedBackgroundGracePresetId(preset.id)
            listeners.values.toList()
        }
        snapshot.forEach { listener -> listener(preset) }
    }

    public fun reloadFromStorage(): BackgroundGracePreset {
        val (resolved, snapshot) = lock.withLock {
            val loaded = BackgroundGracePreset.fromIdOrDefault(readPersistedBackgroundGracePresetId())
            val changed = cached != loaded
            cached = loaded
            loaded to if (changed) listeners.values.toList() else emptyList()
        }
        snapshot.forEach { listener -> listener(resolved) }
        return resolved
    }

    public fun addListener(listener: (BackgroundGracePreset) -> Unit): () -> Unit {
        val id = lock.withLock {
            val assigned = nextListenerId++
            listeners[assigned] = listener
            assigned
        }
        return {
            lock.withLock {
                listeners.remove(id)
            }
        }
    }
}
