package com.ukkera.pos.app.ui

import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.diagnostics.PosDiag

internal object PosUiDiagnostics {
    private val REASON_REGEX = Regex("[A-Z_]{1,48}")

    enum class Event {
        SCREEN_OPEN, SCREEN_CLOSE, NAVIGATION_REQUESTED, NAVIGATION_COMPLETED, NAVIGATION_BLOCKED,
        BACK_REQUESTED, BACK_CANCELLED, ACTION_TAPPED, ACTION_DISABLED, REFRESH_REQUESTED, REFRESH_COMPLETED,
    }

    fun emit(event: Event, route: AppRoute, reason: String? = null) {
        val fields = buildMap {
            put("screen", route::class.simpleName ?: "destination")
            if (reason != null && reason.matches(REASON_REGEX)) put("reason", reason)
        }
        PosDiag.info("ui.navigation", event.name.lowercase(), fields = fields)
    }
}
