package com.ukkera.pos.app.navigation

import androidx.navigation3.runtime.NavKey
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalBranchReportSection
import com.ukkera.pos.types.DomainId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SecurityRoot { BOOTSTRAP, BRANCH_SIGN_IN, LOCAL_ENROLLMENT, BRANCH_WORKSPACE, COMPANY_SIGN_IN, COMPANY_WORKSPACE }

@Serializable
enum class AppArea { START, SIGN_IN, CASHIER, ORDERS, DRAWER, STOCK, REPORTS, SETUP, CATALOG, PEOPLE, PURCHASING, DEVICES, COMPANY_SETTINGS, SESSION }

/** Stable, minimal Nav3 keys. No session, token, price, cart or mutable business object is saved. */
@Serializable
sealed interface AppRoute : NavKey {
    /**
     * Device-only utility opened from the shell above the current screen of any area. It reads no
     * branch data and grants nothing, so it is available in every workspace mode.
     */
    @Serializable sealed interface StationUtility : AppRoute { val origin: AppArea }
    @Serializable @SerialName("connection-settings.v1") data class ConnectionSettings(override val origin: AppArea) : StationUtility
    @Serializable @SerialName("station-settings.v1") data class StationSettings(override val origin: AppArea) : StationUtility
    @Serializable sealed interface Task : AppRoute
    @Serializable @SerialName("quick-add-product.v1") data object QuickAddProduct : Task
    @Serializable @SerialName("detailed-product.v1") data object DetailedProduct : Task
    @Serializable @SerialName("price-policy.v1") data object PricePolicy : Task
    @Serializable @SerialName("food-configuration.v1") data object FoodConfiguration : Task
    @Serializable @SerialName("return-rights.v1") data object ReturnRights : Task
    @Serializable @SerialName("catalog-release.v1") data object CatalogRelease : Task
    @Serializable @SerialName("serial-registration.v1") data object SerialRegistration : Task
    @Serializable @SerialName("register-recovery.v1") data object RegisterRecovery : Task
    @Serializable @SerialName("setup-configuration.v1") data object SetupConfiguration : Task
    @Serializable @SerialName("setup-catalog-import.v1") data object SetupCatalogImport : Task
    @Serializable @SerialName("setup-opening.v1") data object SetupOpening : Task
    @Serializable @SerialName("role-templates.v1") data object RoleTemplates : Task
    @Serializable @SerialName("station-hardware.v1") data object StationHardware : Task
    @Serializable @SerialName("kitchen.v1") data object Kitchen : Task
    @Serializable @SerialName("returns.v1") data object Returns : Task
    @Serializable @SerialName("fulfillment.v1") data object Fulfillment : Task
    @Serializable @SerialName("order-exceptions.v1") data object OrderExceptions : Task
    @Serializable @SerialName("food-floor-directory.v1") data object FoodFloorDirectory : Task
    @Serializable @SerialName("food-floor-tables.v1") data class FoodFloorTables(val floorId: DomainId) : Task
    @Serializable @SerialName("food-table.v1") data class FoodTable(val tableId: DomainId) : Task
    @Serializable @SerialName("stock-receiving.v1") data object StockReceiving : Task
    @Serializable @SerialName("stock-section.v1") data class StockSection(val section: LocalInventorySection) : Task
    @Serializable @SerialName("purchasing-receiving.v1") data object PurchasingReceiving : Task
    @Serializable @SerialName("purchase-section.v1") data class PurchaseSection(val section: LocalPurchasingSection, val includeCosts: Boolean) : Task
    @Serializable @SerialName("cash-section.v1") data class CashSection(val section: LocalCashSection, val closeToSafe: Boolean, val showCounts: Boolean) : Task
    @Serializable @SerialName("manager-dashboard.v1") data object ManagerDashboard : Task
    @Serializable @SerialName("report-section.v1") data class ReportSection(val section: LocalBranchReportSection) : Task
    @Serializable @SerialName("start.v1") data object Start : AppRoute
    @Serializable @SerialName("branch-sign-in.v1") data object BranchSignIn : AppRoute
    @Serializable @SerialName("local-enrollment.v1") data object LocalEnrollment : AppRoute
    @Serializable @SerialName("company-sign-in.v1") data object CompanySignIn : AppRoute
    /** Status only after current local policy leaves no operational area; never a grant. */
    @Serializable @SerialName("session-access.v1") data object SessionAccess : AppRoute
    @Serializable @SerialName("cashier.v1") data object Cashier : AppRoute
    @Serializable @SerialName("quote-preview.v1") data object QuotePreview : AppRoute
    @Serializable @SerialName("orders.v1") data object Orders : AppRoute
    @Serializable @SerialName("order.v1") data class Order(val orderId: DomainId) : AppRoute
    @Serializable @SerialName("food.v1") data object Food : AppRoute
    @Serializable @SerialName("food-order.v1") data class FoodOrder(val orderId: DomainId) : AppRoute
    @Serializable @SerialName("food-station.v1") data class FoodStation(val stationId: DomainId) : AppRoute
    @Serializable @SerialName("food-handoff.v1") data class FoodHandoff(val orderId: DomainId) : AppRoute
    @Serializable @SerialName("drawer.v1") data object Drawer : AppRoute
    @Serializable @SerialName("stock.v1") data object Stock : AppRoute
    @Serializable @SerialName("reports.v1") data object Reports : AppRoute
    @Serializable @SerialName("setup.v1") data object Setup : AppRoute
    @Serializable @SerialName("setup-step.v1") data class SetupStep(val step: Int) : AppRoute {
        init { require(step in 0..7) }
    }
    /** Protected installed setup ACK/checkpoint/go-live closure; no route field is authority. */
    @Serializable @SerialName("setup-closure.v1") data object SetupClosure : AppRoute
    @Serializable @SerialName("catalog.v1") data object Catalog : AppRoute
    @Serializable @SerialName("people.v1") data object People : AppRoute
    @Serializable @SerialName("purchasing.v1") data object Purchasing : AppRoute
    @Serializable @SerialName("devices.v1") data object Devices : AppRoute
    @Serializable @SerialName("company-settings.v1") data object CompanySettings : AppRoute
}

/** Route registry is exhaustive at compile time and shared by navigation, restore and adapters. */
object RouteRegistry {
    fun area(route: AppRoute): AppArea = when (route) {
        is AppRoute.StationUtility -> route.origin
        AppRoute.ManagerDashboard, is AppRoute.ReportSection -> AppArea.REPORTS
        is AppRoute.CashSection -> AppArea.DRAWER
        AppRoute.PurchasingReceiving, is AppRoute.PurchaseSection -> AppArea.PURCHASING
        AppRoute.StockReceiving, is AppRoute.StockSection -> AppArea.STOCK
        AppRoute.Kitchen, AppRoute.Returns, AppRoute.Fulfillment, AppRoute.OrderExceptions, AppRoute.FoodFloorDirectory, is AppRoute.FoodFloorTables, is AppRoute.FoodTable -> AppArea.ORDERS
        AppRoute.StationHardware -> AppArea.DEVICES
        AppRoute.RoleTemplates -> AppArea.PEOPLE
        AppRoute.SetupConfiguration, AppRoute.SetupCatalogImport, AppRoute.SetupOpening -> AppArea.SETUP
        AppRoute.RegisterRecovery -> AppArea.CASHIER
        AppRoute.QuickAddProduct, AppRoute.DetailedProduct, AppRoute.PricePolicy, AppRoute.FoodConfiguration, AppRoute.ReturnRights, AppRoute.CatalogRelease, AppRoute.SerialRegistration -> AppArea.CATALOG
        AppRoute.Start -> AppArea.START
        AppRoute.BranchSignIn, AppRoute.LocalEnrollment, AppRoute.CompanySignIn -> AppArea.SIGN_IN
        AppRoute.SessionAccess -> AppArea.SESSION
        AppRoute.Cashier, AppRoute.QuotePreview -> AppArea.CASHIER
        AppRoute.Orders, is AppRoute.Order, AppRoute.Food, is AppRoute.FoodOrder, is AppRoute.FoodStation, is AppRoute.FoodHandoff -> AppArea.ORDERS
        AppRoute.Drawer -> AppArea.DRAWER
        AppRoute.Stock -> AppArea.STOCK
        AppRoute.Reports -> AppArea.REPORTS
        AppRoute.Setup, is AppRoute.SetupStep, AppRoute.SetupClosure -> AppArea.SETUP
        AppRoute.Catalog -> AppArea.CATALOG
        AppRoute.People -> AppArea.PEOPLE
        AppRoute.Purchasing -> AppArea.PURCHASING
        AppRoute.Devices -> AppArea.DEVICES
        AppRoute.CompanySettings -> AppArea.COMPANY_SETTINGS
    }

    /** True for the first screen of an area, the only place that lists its sibling destinations. */
    fun isAreaRoot(route: AppRoute): Boolean = route == rootRoute(area(route), SecurityRoot.BRANCH_WORKSPACE)

    fun rootRoute(area: AppArea, root: SecurityRoot): AppRoute = when (area) {
        AppArea.START -> AppRoute.Start
        AppArea.SESSION -> AppRoute.SessionAccess
        AppArea.SIGN_IN -> when (root) {
            SecurityRoot.COMPANY_SIGN_IN -> AppRoute.CompanySignIn
            SecurityRoot.LOCAL_ENROLLMENT -> AppRoute.LocalEnrollment
            else -> AppRoute.BranchSignIn
        }
        AppArea.CASHIER -> AppRoute.Cashier
        AppArea.ORDERS -> AppRoute.Orders
        AppArea.DRAWER -> AppRoute.Drawer
        AppArea.STOCK -> AppRoute.Stock
        AppArea.REPORTS -> AppRoute.Reports
        AppArea.SETUP -> AppRoute.Setup
        AppArea.CATALOG -> AppRoute.Catalog
        AppArea.PEOPLE -> AppRoute.People
        AppArea.PURCHASING -> AppRoute.Purchasing
        AppArea.DEVICES -> AppRoute.Devices
        AppArea.COMPANY_SETTINGS -> AppRoute.CompanySettings
    }

    fun areas(root: SecurityRoot): List<AppArea> = when (root) {
        SecurityRoot.BOOTSTRAP -> listOf(AppArea.START)
        SecurityRoot.BRANCH_SIGN_IN, SecurityRoot.LOCAL_ENROLLMENT, SecurityRoot.COMPANY_SIGN_IN -> listOf(AppArea.SIGN_IN)
        // Local administration is filtered by CURRENT local grants, not a central human login.
        SecurityRoot.BRANCH_WORKSPACE -> listOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK,
            AppArea.CATALOG, AppArea.PURCHASING, AppArea.REPORTS, AppArea.PEOPLE, AppArea.DEVICES, AppArea.SETUP)
        SecurityRoot.COMPANY_WORKSPACE -> listOf(AppArea.CATALOG, AppArea.PEOPLE, AppArea.PURCHASING, AppArea.REPORTS, AppArea.DEVICES, AppArea.COMPANY_SETTINGS)
    }

    fun allows(root: SecurityRoot, route: AppRoute): Boolean =
        if (route == AppRoute.SessionAccess) root == SecurityRoot.BRANCH_WORKSPACE
        else area(route) in areas(root) && when (route) {
            is AppRoute.ConnectionSettings -> root == SecurityRoot.BRANCH_SIGN_IN || root == SecurityRoot.BRANCH_WORKSPACE
            is AppRoute.StationSettings -> root == SecurityRoot.BRANCH_WORKSPACE
            AppRoute.BranchSignIn -> root == SecurityRoot.BRANCH_SIGN_IN
            AppRoute.LocalEnrollment -> root == SecurityRoot.LOCAL_ENROLLMENT
            AppRoute.CompanySignIn -> root == SecurityRoot.COMPANY_SIGN_IN
            else -> true
        }

    fun restorable(route: AppRoute): Boolean = when (route) {
        // Quotes and setup edits require durable application state, not a route-only restoration.
        is AppRoute.StationUtility, is AppRoute.Task, AppRoute.QuotePreview, is AppRoute.SetupStep, AppRoute.SessionAccess -> false
        else -> true
    }
}
