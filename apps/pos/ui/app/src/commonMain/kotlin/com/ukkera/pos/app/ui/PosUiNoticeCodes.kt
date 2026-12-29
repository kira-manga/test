package com.ukkera.pos.app.ui

import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.diagnostics.PosDiag

/**
 * Centralized short UI notice/error codes (`[POS-<AREA>-<NN>]`).
 *
 * Keeps every user-facing warning and error written in simple, non-technical everyday language
 * while giving support and live VPS logs a unique, instantly searchable code.
 */
internal object PosUiNoticeCodes {
    // System & service availability
    const val SYS_NOT_CONFIGURED = "POS-SYS-01"
    const val SYS_NOT_SUPPORTED = "POS-SYS-02"
    const val SYS_BUSY = "POS-SYS-03"
    const val SYS_VIEW_LIMIT = "POS-SYS-04"

    // Authentication & permissions
    const val AUTH_ACCESS_DENIED = "POS-AUTH-01"
    const val AUTH_SESSION_EXPIRED = "POS-AUTH-02"
    const val AUTH_SIGN_IN_UNAVAILABLE = "POS-AUTH-03"

    // Network & Master connectivity
    const val NET_MASTER_UNAVAILABLE = "POS-NET-01"
    const val NET_DISCONNECTED_FROM_MASTER = "POS-NET-02"

    // Storage & data consistency
    const val STR_VERIFY_NEEDED = "POS-STR-01"
    const val SYNC_REFRESH_NEEDED = "POS-SYNC-01"

    // Input validation
    const val INP_CHECK_FIELDS = "POS-INP-01"

    // Catalog & Add Product
    const val CAT_PUBLISHING_UNAVAILABLE = "POS-CAT-01"
    const val CAT_LOADING_BUSY = "POS-CAT-02"
    const val CAT_PENDING_ACTION_BLOCKS = "POS-CAT-03"
    const val CAT_SESSION_REVIEW_REQUIRED = "POS-CAT-04"
    const val CAT_OTHER_FORM_OPEN = "POS-CAT-05"
    const val CAT_MISSING_NAME = "POS-CAT-06"
    const val CAT_INVALID_PRICE = "POS-CAT-07"
    const val CAT_PENDING_RECOVERY = "POS-CAT-08"
    const val CAT_OWNER_CONFIRM_REQUIRED = "POS-CAT-09"
    const val CAT_FULL_FORM_INCOMPLETE = "POS-CAT-10"

    // Branch Setup & Go-Live
    const val SET_SESSION_UNAVAILABLE = "POS-SET-01"
    const val SET_PROVIDER_UNAVAILABLE = "POS-SET-02"
    const val SET_RESULT_UNAVAILABLE = "POS-SET-03"
    const val SET_CHECKPOINTS_UNAVAILABLE = "POS-SET-04"
    const val SET_PREREQUISITES_PENDING = "POS-SET-05"

    // Returns, Purchasing, Food, Reports, Cash
    const val RET_CAPACITY = "POS-RET-01"
    const val RET_CHANGED = "POS-RET-02"
    const val PUR_CAPACITY = "POS-PUR-01"
    const val PUR_SOURCE_UNAVAILABLE = "POS-PUR-02"
    const val FOOD_UNAVAILABLE = "POS-FOD-01"
    const val RPT_REFRESH_NEEDED = "POS-RPT-01"
    const val CSH_REFRESH_NEEDED = "POS-CSH-01"

    fun codeFor(problem: LocalServiceProblem, remoteMasterClient: Boolean = false): String = when (problem) {
        LocalServiceProblem.NOT_CONFIGURED -> SYS_NOT_CONFIGURED
        LocalServiceProblem.NOT_IMPLEMENTED -> SYS_NOT_SUPPORTED
        LocalServiceProblem.DENIED -> AUTH_ACCESS_DENIED
        LocalServiceProblem.SESSION_ENDED -> AUTH_SESSION_EXPIRED
        LocalServiceProblem.UNAVAILABLE -> if (remoteMasterClient) NET_DISCONNECTED_FROM_MASTER else NET_MASTER_UNAVAILABLE
        LocalServiceProblem.STORAGE_UNCERTAIN -> if (remoteMasterClient) NET_DISCONNECTED_FROM_MASTER else STR_VERIFY_NEEDED
        LocalServiceProblem.INVALID_INPUT -> INP_CHECK_FIELDS
        LocalServiceProblem.RETRY_LATER -> SYS_BUSY
        LocalServiceProblem.RETURN_CAPACITY_REQUIRED -> RET_CAPACITY
        LocalServiceProblem.RETURN_RESTART_REQUIRED -> RET_CHANGED
        LocalServiceProblem.PURCHASING_CAPACITY_REQUIRED -> PUR_CAPACITY
        LocalServiceProblem.PURCHASING_MATCH_SOURCE_UNAVAILABLE -> PUR_SOURCE_UNAVAILABLE
        LocalServiceProblem.FOOD_TARGET_UNAVAILABLE,
        LocalServiceProblem.FOOD_CAPACITY_REQUIRED,
        LocalServiceProblem.FOOD_NOT_PRECOLLECTION,
        LocalServiceProblem.FOOD_PAYMENT_UNRESOLVED -> FOOD_UNAVAILABLE
        LocalServiceProblem.REPORT_RESTART_REQUIRED -> RPT_REFRESH_NEEDED
        LocalServiceProblem.CASH_RESTART_REQUIRED -> CSH_REFRESH_NEEDED
        LocalServiceProblem.READ_RESTART_REQUIRED -> SYNC_REFRESH_NEEDED
        LocalServiceProblem.READ_CAPACITY_REQUIRED -> SYS_VIEW_LIMIT
    }

    fun format(message: String, code: String): String =
        if (message.contains("[$code]")) message else "$message [$code]"

    /** Connects [PosNoticeTelemetry] so every displayed warning/error notice streams to [PosDiag]. */
    fun installNoticeTelemetry() {
        PosNoticeTelemetry.onNoticeDisplayed = { code, severity, screen, summary ->
            val fields = buildMap {
                put("severity", severity)
                if (!code.isNullOrBlank()) put("code", code)
                if (!screen.isNullOrBlank()) put("screen", screen)
                // Keep only static sanitized snippet (never secrets/passwords; Notices never carry secrets).
                put("summary", summary.replace(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"), "<id>"))
            }
            if (severity == "ERROR" || severity == "WARN") {
                PosDiag.warn("ui.notice", "shown", fields = fields)
            } else {
                PosDiag.info("ui.notice", "shown", fields = fields)
            }
        }
    }

    fun logDisabledBlocker(screen: String, action: String, codes: List<String>, details: Map<String, String> = emptyMap()) {
        if (codes.isEmpty()) return
        PosDiag.warn(
            component = "ui.blocker",
            event = "disabled",
            fields = buildMap {
                put("screen", screen)
                put("action", action)
                put("codes", codes.joinToString(","))
                putAll(details)
            },
        )
    }
}
