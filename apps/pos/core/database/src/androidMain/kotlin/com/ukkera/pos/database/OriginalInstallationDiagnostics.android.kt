package com.ukkera.pos.database

internal actual fun jcaDiagInfo(message: String) { android.util.Log.i("UkkeraNativeOwner", message) }
internal actual fun jcaDiagWarn(message: String) { android.util.Log.w("UkkeraNativeOwner", message) }

internal actual fun retainedOriginalReadProfileEnabled(): Boolean = false
internal actual fun reportRetainedOriginalReadProfile(line: String) = Unit
