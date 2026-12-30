package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.resources.*

@Composable
internal fun areaTitle(area: AppArea): String = copy(when (area) {
    AppArea.START -> Copy.CHOOSE_WORKSPACE
    AppArea.SIGN_IN -> Copy.SIGN_IN
    AppArea.SESSION -> Copy.SESSION_ACCESS
    AppArea.CASHIER -> Copy.CASHIER
    AppArea.ORDERS -> Copy.ORDERS
    AppArea.DRAWER -> Copy.DRAWER
    AppArea.STOCK -> Copy.STOCK
    AppArea.REPORTS -> Copy.REPORTS
    AppArea.SETUP -> Copy.SETUP
    AppArea.CATALOG -> Copy.CATALOG
    AppArea.PEOPLE -> Copy.PEOPLE
    AppArea.PURCHASING -> Copy.PURCHASING
    AppArea.DEVICES -> Copy.DEVICES
    AppArea.COMPANY_SETTINGS -> Copy.COMPANY_SETTINGS
})

@Composable
internal fun routeTitle(route: AppRoute): String = when (route) {
    is AppRoute.StationSettings, AppRoute.StationHardware ->
        posText(Res.string.pos_platform_station_hardware_en, Res.string.pos_platform_station_hardware_ar)
    AppRoute.QuickAddProduct ->
        posText(Res.string.pos_nav_route_quick_add_product_en, Res.string.pos_nav_route_quick_add_product_ar)
    AppRoute.DetailedProduct ->
        posText(Res.string.pos_nav_route_detailed_product_en, Res.string.pos_nav_route_detailed_product_ar)
    AppRoute.PricePolicy ->
        posText(Res.string.pos_nav_route_price_policy_en, Res.string.pos_nav_route_price_policy_ar)
    AppRoute.FoodConfiguration ->
        posText(Res.string.pos_nav_route_food_configuration_en, Res.string.pos_nav_route_food_configuration_ar)
    AppRoute.ReturnRights ->
        posText(Res.string.pos_nav_route_return_rights_en, Res.string.pos_nav_route_return_rights_ar)
    AppRoute.CatalogRelease ->
        posText(Res.string.pos_nav_route_catalog_release_en, Res.string.pos_nav_route_catalog_release_ar)
    AppRoute.SerialRegistration ->
        posText(Res.string.pos_nav_route_serial_registration_en, Res.string.pos_nav_route_serial_registration_ar)
    AppRoute.RegisterRecovery ->
        posText(Res.string.pos_nav_route_register_recovery_en, Res.string.pos_nav_route_register_recovery_ar)
    AppRoute.SetupClosure ->
        posText(Res.string.pos_nav_route_setup_closure_en, Res.string.pos_nav_route_setup_closure_ar)
    AppRoute.SetupConfiguration ->
        posText(Res.string.pos_nav_route_setup_configuration_en, Res.string.pos_nav_route_setup_configuration_ar)
    AppRoute.SetupCatalogImport ->
        posText(Res.string.pos_nav_route_setup_catalog_import_en, Res.string.pos_nav_route_setup_catalog_import_ar)
    AppRoute.SetupOpening ->
        posText(Res.string.pos_nav_route_setup_opening_en, Res.string.pos_nav_route_setup_opening_ar)
    AppRoute.RoleTemplates ->
        posText(Res.string.pos_nav_route_role_templates_en, Res.string.pos_nav_route_role_templates_ar)
    AppRoute.Kitchen, is AppRoute.FoodStation -> copy(Copy.KITCHEN_WORKFLOW)
    AppRoute.Returns ->
        posText(Res.string.pos_nav_route_returns_en, Res.string.pos_nav_route_returns_ar)
    AppRoute.Fulfillment, is AppRoute.FoodHandoff -> copy(Copy.FULFILLMENT)
    AppRoute.OrderExceptions -> copy(Copy.EXCEPTIONS)
    AppRoute.Food, is AppRoute.FoodOrder ->
        posText(Res.string.pos_nav_route_food_service_en, Res.string.pos_nav_route_food_service_ar)
    AppRoute.FoodFloorDirectory, is AppRoute.FoodFloorTables ->
        posText(Res.string.pos_nav_route_food_floor_en, Res.string.pos_nav_route_food_floor_ar)
    is AppRoute.FoodTable ->
        posText(Res.string.pos_nav_route_food_table_en, Res.string.pos_nav_route_food_table_ar)
    AppRoute.StockReceiving, AppRoute.PurchasingReceiving -> copy(Copy.RECEIVING)
    is AppRoute.StockSection ->
        posText(Res.string.pos_nav_route_stock_section_en, Res.string.pos_nav_route_stock_section_ar)
    is AppRoute.PurchaseSection ->
        posText(Res.string.pos_nav_route_purchase_section_en, Res.string.pos_nav_route_purchase_section_ar)
    is AppRoute.CashSection ->
        posText(Res.string.pos_nav_route_cash_section_en, Res.string.pos_nav_route_cash_section_ar)
    AppRoute.ManagerDashboard ->
        posText(Res.string.pos_nav_route_manager_dashboard_en, Res.string.pos_nav_route_manager_dashboard_ar)
    is AppRoute.ReportSection ->
        posText(Res.string.pos_nav_route_report_section_en, Res.string.pos_nav_route_report_section_ar)
    AppRoute.QuotePreview -> copy(Copy.QUOTE_TITLE)
    is AppRoute.Order ->
        posText(Res.string.pos_nav_route_order_details_en, Res.string.pos_nav_route_order_details_ar)
    is AppRoute.SetupStep -> copy(Copy.SETUP)
    else -> areaTitle(RouteRegistry.area(route))
}

internal fun areaGlyph(area: AppArea): Glyph = when (area) {
    AppArea.CASHIER -> Glyph.BAG
    AppArea.ORDERS -> Glyph.ORDER
    AppArea.DRAWER -> Glyph.WALLET
    AppArea.STOCK -> Glyph.BOX
    AppArea.CATALOG -> Glyph.GRID
    AppArea.REPORTS -> Glyph.CHART
    AppArea.PEOPLE, AppArea.SIGN_IN -> Glyph.PERSON
    AppArea.SESSION -> Glyph.LOCK
    AppArea.PURCHASING -> Glyph.TRUCK
    AppArea.DEVICES -> Glyph.PRINTER
    else -> Glyph.SETTINGS
}
