package com.ukkera.pos.sales.store

private val observePreparation by lazy { System.getenv("POS_HISTORY_PROFILE") == "1" }
private val firstObservationNanos by lazy { System.nanoTime() }

internal actual fun reportLocalPaymentPreparation(stage: LocalPaymentPreparationStage) {
    try {
        if (!observePreparation) return
        val origin = firstObservationNanos
        val elapsedNanos = System.nanoTime() - origin
        println("POS_PAID_PREPARATION ${stage.name} $elapsedNanos")
    } catch (_: Throwable) { /* Observation cannot change protected decisions or cleanup. */ }
}
