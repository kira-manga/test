package com.ukkera.pos.types

import platform.Foundation.NSUserDefaults

private const val IOS_BACKGROUND_GRACE_KEY: String = "ukkera.pos.background_grace_preset"

internal actual fun readPersistedBackgroundGracePresetId(): String? =
    runCatching {
        NSUserDefaults.standardUserDefaults.stringForKey(IOS_BACKGROUND_GRACE_KEY)
    }.getOrNull()

internal actual fun writePersistedBackgroundGracePresetId(id: String) {
    runCatching {
        val defaults = NSUserDefaults.standardUserDefaults
        defaults.setObject(id, forKey = IOS_BACKGROUND_GRACE_KEY)
        defaults.synchronize()
    }
}
