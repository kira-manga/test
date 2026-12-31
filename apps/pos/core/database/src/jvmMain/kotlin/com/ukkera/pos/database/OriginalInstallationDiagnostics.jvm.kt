package com.ukkera.pos.database

internal actual fun jcaDiagInfo(message: String) = DesktopSelfOwnedMasterDiagnostics.info(message)
internal actual fun jcaDiagWarn(message: String) = DesktopSelfOwnedMasterDiagnostics.warn(message)
internal actual fun jcaDiagFatalSync(message: String) = DesktopSelfOwnedMasterDiagnostics.fatalSync(message)

private val retainedOriginalProfileEnabled = try {
    System.getenv("POS_HISTORY_PROFILE") == "1"
} catch (_: Throwable) { false }

internal actual fun retainedOriginalReadProfileEnabled(): Boolean = retainedOriginalProfileEnabled

internal actual fun reportRetainedOriginalReadProfile(line: String) {
    try { println(line) } catch (_: Throwable) { /* Profile does not change the outcome. */ }
}
