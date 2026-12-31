package com.ukkera.pos.database

internal actual fun jcaDiagInfo(message: String) = AndroidSelfOwnedMasterDiagnostics.info(message)
internal actual fun jcaDiagWarn(message: String) = AndroidSelfOwnedMasterDiagnostics.warn(message)
internal actual fun jcaDiagFatalSync(message: String) = AndroidSelfOwnedMasterDiagnostics.fatalSync(message)

internal actual fun retainedOriginalReadProfileEnabled(): Boolean = false
internal actual fun reportRetainedOriginalReadProfile(line: String) = Unit
