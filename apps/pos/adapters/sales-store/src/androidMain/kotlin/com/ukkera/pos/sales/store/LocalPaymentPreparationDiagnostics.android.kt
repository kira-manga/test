package com.ukkera.pos.sales.store

internal actual fun reportLocalPaymentPreparation(stage: LocalPaymentPreparationStage) {
    val enabled = try { java.lang.Boolean.getBoolean("ukkera.lan.verifierDiagnostics") } catch (_: Throwable) { false }
    if (!enabled) return
    try { android.util.Log.i("UkkeraNativeOwner", "Normalized payment preparation: ${stage.name}") }
    catch (_: Throwable) { /* Observation cannot change protected decisions or cleanup. */ }
}
