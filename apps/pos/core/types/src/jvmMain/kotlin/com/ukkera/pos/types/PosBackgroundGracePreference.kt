@file:JvmName("PosBackgroundGracePreferenceJvmKt")

package com.ukkera.pos.types

import java.util.concurrent.atomic.AtomicReference
import java.util.prefs.Preferences

private const val JVM_BACKGROUND_GRACE_KEY: String = "background_grace_preset"
private val jvmBackgroundGraceFallback: AtomicReference<String?> = AtomicReference(null)

internal actual fun readPersistedBackgroundGracePresetId(): String? {
    val persisted = runCatching {
        Preferences.userNodeForPackage(BackgroundGracePreset::class.java)
            .get(JVM_BACKGROUND_GRACE_KEY, null)
    }.getOrNull()
    return persisted ?: jvmBackgroundGraceFallback.get()
}

internal actual fun writePersistedBackgroundGracePresetId(id: String) {
    jvmBackgroundGraceFallback.set(id)
    runCatching {
        val node = Preferences.userNodeForPackage(BackgroundGracePreset::class.java)
        node.put(JVM_BACKGROUND_GRACE_KEY, id)
        node.flush()
    }
}
