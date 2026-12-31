package com.ukkera.pos.app.ui

import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.diagnostics.PosDiag

/**
 * Installs process-wide UI warning/error notice telemetry before onboarding/setup composes.
 * Safe to call repeatedly at every platform entry point.
 */
public fun installPosNoticeTelemetry() {
    PosUiNoticeCodes.installNoticeTelemetry()
}

/**
 * Centralized short UI notice/error codes (`[POS-<AREA>-<NN>]`).
 *
 * Keeps every user-facing warning and error written in simple, non-technical everyday language
 * while giving support and live VPS logs a unique, instantly searchable code.
 */
public object PosUiNoticeCodes {
    // System & service availability
    public const val SYS_NOT_CONFIGURED: String = "POS-SYS-01"
    public const val SYS_NOT_SUPPORTED: String = "POS-SYS-02"
    public const val SYS_BUSY: String = "POS-SYS-03"
    public const val SYS_VIEW_LIMIT: String = "POS-SYS-04"
    public const val SYS_ACTION_BLOCKED: String = "POS-SYS-05"

    // Authentication & permissions
    public const val AUTH_ACCESS_DENIED: String = "POS-AUTH-01"
    public const val AUTH_SESSION_EXPIRED: String = "POS-AUTH-02"
    public const val AUTH_SIGN_IN_UNAVAILABLE: String = "POS-AUTH-03"

    // Network & Master connectivity
    public const val NET_MASTER_UNAVAILABLE: String = "POS-NET-01"
    public const val NET_DISCONNECTED_FROM_MASTER: String = "POS-NET-02"
    public const val NET_REMOTE_STORAGE_UNCERTAIN: String = "POS-NET-03"

    // Storage & data consistency
    public const val STR_VERIFY_NEEDED: String = "POS-STR-01"
    public const val SYNC_REFRESH_NEEDED: String = "POS-SYNC-01"

    // Input validation
    public const val INP_CHECK_FIELDS: String = "POS-INP-01"

    // Catalog & Add Product
    public const val CAT_PUBLISHING_UNAVAILABLE: String = "POS-CAT-01"
    public const val CAT_LOADING_BUSY: String = "POS-CAT-02"
    public const val CAT_PENDING_ACTION_BLOCKS: String = "POS-CAT-03"
    public const val CAT_SESSION_REVIEW_REQUIRED: String = "POS-CAT-04"
    public const val CAT_OTHER_FORM_OPEN: String = "POS-CAT-05"
    public const val CAT_MISSING_NAME: String = "POS-CAT-06"
    public const val CAT_INVALID_PRICE: String = "POS-CAT-021"
    public const val CAT_PENDING_RECOVERY: String = "POS-CAT-023"
    public const val CAT_OWNER_CONFIRM_REQUIRED: String = "POS-CAT-09"
    public const val CAT_FULL_FORM_INCOMPLETE: String = "POS-CAT-10"
    public const val CAT_INVALID_SKU_BARCODE: String = "POS-CAT-022"
    public const val CAT_ACK_PENDING: String = "POS-CAT-024"
    public const val CAT_APPROVE_INCOMPLETE: String = "POS-CAT-13"
    public const val CAT_START_BLOCKED: String = "POS-CAT-14"
    public const val CAT_INVALID_INITIAL_STOCK: String = "POS-CAT-016"
    public const val CAT_SUBMIT_REJECTED: String = "POS-CAT-025"
    public const val CAT_INITIAL_STOCK_FAILED: String = "POS-CAT-026"

    // Quick Stock In
    public const val STK_NO_WAREHOUSE: String = "POS-STK-001"
    public const val STK_INVALID_QUANTITY: String = "POS-STK-002"
    public const val STK_INVALID_UNIT_COST: String = "POS-STK-003"
    public const val STK_SERVICE_PROBLEM: String = "POS-STK-004"
    public const val STK_SUBMIT_REJECTED: String = "POS-STK-005"
    public const val STK_SUPPLIER_REQUIRED: String = "POS-STK-006"
    public const val STK_PENDING_RECOVERY: String = "POS-STK-007"
    public const val STK_ACTION_BLOCKED: String = "POS-STK-008"
    public const val STK_CATALOG_LOAD_FAILED: String = "POS-STK-009"
    public const val STK_QUICK_SUPPLIER_PENDING: String = "POS-STK-010"
    public const val STK_QUICK_SUPPLIER_PROBLEM: String = "POS-STK-011"
    public const val STK_QUICK_SUPPLIER_REJECTED: String = "POS-STK-012"

    // Branch Setup & Go-Live
    public const val SET_SESSION_UNAVAILABLE: String = "POS-SET-01"
    public const val SET_PROVIDER_UNAVAILABLE: String = "POS-SET-02"
    public const val SET_RESULT_UNAVAILABLE: String = "POS-SET-03"
    public const val SET_CHECKPOINTS_UNAVAILABLE: String = "POS-SET-04"
    public const val SET_PREREQUISITES_PENDING: String = "POS-SET-05"
    public const val SET_DUPLICATE_OR_FULL: String = "POS-SET-06"

    // Returns, Purchasing, Food, Reports, Cash, Cashier
    public const val RET_CAPACITY: String = "POS-RET-01"
    public const val RET_CHANGED: String = "POS-RET-02"
    public const val PUR_CAPACITY: String = "POS-PUR-01"
    public const val PUR_SOURCE_UNAVAILABLE: String = "POS-PUR-02"
    public const val FOOD_TARGET_UNAVAILABLE: String = "POS-FOD-01"
    public const val FOOD_CAPACITY: String = "POS-FOD-02"
    public const val FOOD_NOT_PRECOLLECTION: String = "POS-FOD-03"
    public const val FOOD_PAYMENT_UNRESOLVED: String = "POS-FOD-04"
    public const val RPT_REFRESH_NEEDED: String = "POS-RPT-01"
    public const val CSH_REFRESH_NEEDED: String = "POS-CSH-01"
    public const val CSH_ORDER_RECOVERY: String = "POS-CSH-02"
    public const val CSH_CANCEL_RECOVERY: String = "POS-CSH-03"
    public const val CSH_PAYMENT_RECOVERY: String = "POS-CSH-04"
    public const val CSH_PENDING_BANNER: String = "POS-CSH-05"

    private val NOTICE_CODE = Regex("POS-[A-Z]{2,8}-[0-9]{2,3}")
    private val SCREEN_NAME = Regex("[a-zA-Z0-9_.-]{1,96}")
    private val EXISTING_CODE_REGEX = Regex("\\[(POS-[A-Z]{2,8}-\\d{2,3})\\]")
    private val DETAIL_KEY_REGEX = Regex("[a-zA-Z]{1,40}")

    public fun codeFor(problem: LocalServiceProblem, remoteMasterClient: Boolean = false): String = when (problem) {
        LocalServiceProblem.NOT_CONFIGURED -> SYS_NOT_CONFIGURED
        LocalServiceProblem.NOT_IMPLEMENTED -> SYS_NOT_SUPPORTED
        LocalServiceProblem.DENIED -> AUTH_ACCESS_DENIED
        LocalServiceProblem.SESSION_ENDED -> AUTH_SESSION_EXPIRED
        LocalServiceProblem.UNAVAILABLE -> if (remoteMasterClient) NET_DISCONNECTED_FROM_MASTER else NET_MASTER_UNAVAILABLE
        LocalServiceProblem.STORAGE_UNCERTAIN -> if (remoteMasterClient) NET_REMOTE_STORAGE_UNCERTAIN else STR_VERIFY_NEEDED
        LocalServiceProblem.INVALID_INPUT -> INP_CHECK_FIELDS
        LocalServiceProblem.RETRY_LATER -> SYS_BUSY
        LocalServiceProblem.RETURN_CAPACITY_REQUIRED -> RET_CAPACITY
        LocalServiceProblem.RETURN_RESTART_REQUIRED -> RET_CHANGED
        LocalServiceProblem.PURCHASING_CAPACITY_REQUIRED -> PUR_CAPACITY
        LocalServiceProblem.PURCHASING_MATCH_SOURCE_UNAVAILABLE -> PUR_SOURCE_UNAVAILABLE
        LocalServiceProblem.FOOD_TARGET_UNAVAILABLE -> FOOD_TARGET_UNAVAILABLE
        LocalServiceProblem.FOOD_CAPACITY_REQUIRED -> FOOD_CAPACITY
        LocalServiceProblem.FOOD_NOT_PRECOLLECTION -> FOOD_NOT_PRECOLLECTION
        LocalServiceProblem.FOOD_PAYMENT_UNRESOLVED -> FOOD_PAYMENT_UNRESOLVED
        LocalServiceProblem.REPORT_RESTART_REQUIRED -> RPT_REFRESH_NEEDED
        LocalServiceProblem.CASH_RESTART_REQUIRED -> CSH_REFRESH_NEEDED
        LocalServiceProblem.READ_RESTART_REQUIRED -> SYNC_REFRESH_NEEDED
        LocalServiceProblem.READ_CAPACITY_REQUIRED -> SYS_VIEW_LIMIT
    }

    public fun format(message: String, code: String): String =
        if (EXISTING_CODE_REGEX.containsMatchIn(message)) message else "$message [$code]"

    /** Connects [PosNoticeTelemetry] so every displayed warning/error notice streams structured fields to [PosDiag] without leaking dynamic free text. */
    public fun installNoticeTelemetry() {
        PosNoticeTelemetry.onControl = { control, enabled ->
            if (control in setOf("primary", "secondary")) PosDiag.info(
                "ui.control", if (enabled) "action_tapped" else "action_disabled",
                fields = mapOf("action" to control),
            )
        }
        PosNoticeTelemetry.onNoticeDisplayed = notice@{ code, severity, screen, _ ->
            if (code == null || !code.matches(NOTICE_CODE) ||
                screen == null || !screen.matches(SCREEN_NAME)) return@notice
            val fields = buildMap {
                put("severity", severity)
                put("code", code)
                put("screen", screen)
            }
            when (severity) {
                "RESOLVED" -> PosDiag.info("ui.notice", "notice_resolved", fields = fields)
                "ERROR" -> PosDiag.error("ui.notice", "notice_displayed", fields = fields)
                "WARN" -> PosDiag.warn("ui.notice", "notice_displayed", fields = fields)
                else -> PosDiag.info("ui.notice", "notice_displayed", fields = fields)
            }
        }
    }

    public fun logDisabledBlocker(screen: String, action: String, codes: List<String>, details: Map<String, String> = emptyMap()) {
        val resolvedCodes = codes.filter { it.matches(NOTICE_CODE) }.ifEmpty { listOf(SYS_ACTION_BLOCKED) }
        PosDiag.warn(
            component = "ui.blocker",
            event = "action_disabled",
            fields = buildMap {
                put("screen", screen.takeIf { it.matches(SCREEN_NAME) } ?: "invalid")
                put("action", action.takeIf { it.matches(SCREEN_NAME) } ?: "invalid")
                put("codes", resolvedCodes.joinToString(","))
                putAll(details.filter { (key, value) -> key.matches(DETAIL_KEY_REGEX) && value in setOf("true", "false") })
            },
        )
    }
}
