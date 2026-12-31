@file:JvmName("PosBackgroundGracePreferenceAndroidKt")

package com.ukkera.pos.types

import android.content.Context
import android.content.SharedPreferences

/**
 * Android persistence binder for [PosBackgroundGraceStore].
 * Initialized from `PosApplication.onCreate()` with `applicationContext`; safely falls back to
 * in-memory state when uninitialized (such as in host JVM/unit tests).
 */
public object PosBackgroundGraceAndroid {
    private const val PREFS_NAME: String = "ukkera_pos_device_prefs"
    private const val KEY_PRESET: String = "background_grace_preset"

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var fallbackId: String? = null

    public fun init(context: Context) {
        runCatching {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        PosBackgroundGraceStore.reloadFromStorage()
    }

    internal fun readId(): String? {
        val shared = prefs
        if (shared != null) {
            return runCatching { shared.getString(KEY_PRESET, null) }.getOrElse { fallbackId }
        }
        return fallbackId
    }

    internal fun writeId(id: String) {
        fallbackId = id
        prefs?.let { shared ->
            runCatching { shared.edit().putString(KEY_PRESET, id).apply() }
        }
    }
}

internal actual fun readPersistedBackgroundGracePresetId(): String? = PosBackgroundGraceAndroid.readId()

internal actual fun writePersistedBackgroundGracePresetId(id: String): Unit = PosBackgroundGraceAndroid.writeId(id)
