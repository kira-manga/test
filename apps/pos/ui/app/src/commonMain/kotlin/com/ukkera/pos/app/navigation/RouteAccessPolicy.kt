package com.ukkera.pos.app.navigation

import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.customerReceiptUiRoute
import com.ukkera.pos.app.foodCashFinancialUiRoute
import com.ukkera.pos.app.foodCheckUiRoute
import com.ukkera.pos.app.foodTableAssignmentUiRoute
import com.ukkera.pos.app.invoiceCaptureUiRoute
import com.ukkera.pos.app.invoiceMatchingUiRoute
import com.ukkera.pos.app.paymentCorrectionUiRoute
import com.ukkera.pos.app.policy

internal object RouteAccessPolicy {
    fun areas(root: SecurityRoot, display: SessionDisplayContext?): List<AppArea> =
        RouteRegistry.areas(root).filter { area ->
            display == null || area in display.allowedAreas &&
                allows(display.workspaceMode, RouteRegistry.rootRoute(area, root))
        }

    fun allows(mode: LocalSessionWorkspaceMode?, route: AppRoute): Boolean {
        if (route is AppRoute.StationUtility) return true
        if (route is AppRoute.Task && mode != LocalSessionWorkspaceMode.POLICY_FILTERED) return false
        return mode == null || mode.policy.routeAllowed(RouteRegistry.area(route), route)
    }

    /** [allows] plus the narrow single-purpose route list. Used for every push and stack reconcile. */
    fun presents(mode: LocalSessionWorkspaceMode?, route: AppRoute): Boolean = allows(mode, route) &&
        (route is AppRoute.StationUtility || when (mode) {
            LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY -> paymentCorrectionUiRoute(route)
            LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY -> customerReceiptUiRoute(route)
            LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY -> foodCheckUiRoute(route)
            LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY -> foodCashFinancialUiRoute(route)
            LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY -> foodTableAssignmentUiRoute(route)
            LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY -> invoiceCaptureUiRoute(route)
            LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY -> invoiceMatchingUiRoute(route)
            else -> true
        })
}
