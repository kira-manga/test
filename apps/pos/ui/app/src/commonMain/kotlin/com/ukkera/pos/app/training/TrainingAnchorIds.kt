package com.ukkera.pos.app.training

import com.ukkera.pos.app.navigation.AppArea

/**
 * Strongly-typed Spotlight anchor IDs shared across every screen and the 10-module
 * Guided Training curriculum so UI targets and coach-mark steps never drift apart.
 */
public object TrainingAnchorIds {
    // Entry & Setup
    public const val ENTRY_EMPLOYEE_SIGN_IN: String = "training.entry.employee_sign_in"
    public const val ENTRY_MASTER_SETUP: String = "training.entry.master_setup"
    public const val ENTRY_BRANCH_SETUP: String = "training.entry.branch_setup"
    public const val ENTRY_GUIDED_TRAINING: String = "training.entry.guided_training"
    public const val SETUP_CREATE_STORE: String = "training.setup.create_store"
    public const val SETUP_STORE_STATUS: String = "training.setup.store_status"
    public const val SETUP_ADD_DEVICE: String = "training.setup.add_device"
    public const val SETUP_ADD_EMPLOYEE: String = "training.setup.add_employee"
    public const val SETUP_MANAGE_DEVICES: String = "training.setup.manage_devices"
    public const val SETUP_OPEN_REGISTER: String = "training.setup.open_register"

    // Wave 18: Owner Onboarding Wizard & Store Mode
    public const val ONBOARDING_WIZARD_CARD: String = "training.onboarding.wizard_card"
    public const val ONBOARDING_STEP_MODE: String = "training.onboarding.step_mode"
    public const val ONBOARDING_STEP_CASH: String = "training.onboarding.step_cash"
    public const val ONBOARDING_STEP_SUPPLIER: String = "training.onboarding.step_supplier"
    public const val ONBOARDING_STEP_TEAM: String = "training.onboarding.step_team"
    public const val SETTINGS_STORE_MODE: String = "training.settings.store_mode"
    public const val SETTINGS_REOPEN_ONBOARDING: String = "training.settings.reopen_onboarding"
    public const val DEVICES_SOLO_MODE_SWITCH: String = "training.devices.solo_mode_switch"
    public const val SHELL_TECHNICAL_INFO: String = "training.shell.technical_info"
    public const val SHELL_LIVE_SYNC_STATUS: String = "training.shell.live_sync_status"

    // Sign-In & Shell
    public const val SIGN_IN_ACCOUNT: String = "training.sign_in.account"
    public const val SIGN_IN_PASSWORD: String = "training.sign_in.password"
    public const val SIGN_IN_SUBMIT: String = "training.sign_in.submit"
    public const val SHELL_NAV_CASHIER: String = "training.shell.nav.cashier"
    public const val SHELL_NAV_ORDERS: String = "training.shell.nav.orders"
    public const val SHELL_NAV_DRAWER: String = "training.shell.nav.drawer"
    public const val SHELL_NAV_CATALOG: String = "training.shell.nav.catalog"
    public const val SHELL_NAV_STOCK: String = "training.shell.nav.stock"
    public const val SHELL_NAV_PURCHASING: String = "training.shell.nav.purchasing"
    public const val SHELL_NAV_REPORTS: String = "training.shell.nav.reports"
    public const val SHELL_NAV_PEOPLE: String = "training.shell.nav.people"
    public const val SHELL_NAV_DEVICES: String = "training.shell.nav.devices"
    public const val SHELL_NAV_SETUP: String = "training.shell.nav.setup"
    public const val SHELL_TOP_LANGUAGE: String = "training.shell.top.language"
    public const val SHELL_TOP_PENDING: String = "training.shell.top.pending"
    public const val SHELL_TOP_TRAINING: String = "training.shell.top.training"
    public const val SHELL_TOP_LOCK: String = "training.shell.top.lock"

    // Catalog & Stock
    public const val CATALOG_QUICK_ADD: String = "training.catalog.quick_add"
    public const val CATALOG_DETAILED_ADD: String = "training.catalog.detailed_add"
    public const val STOCK_QUICK_IN: String = "training.stock.quick_in"
    public const val STOCK_SEARCH: String = "training.stock.search"

    // Cash Drawer
    public const val DRAWER_TABS: String = "training.drawer.tabs"
    public const val DRAWER_OPEN_SHIFT: String = "training.drawer.open_shift"
    public const val DRAWER_HERO: String = "training.drawer.hero"
    public const val DRAWER_ACTION_POP: String = "training.drawer.action.pop"
    public const val DRAWER_ACTION_CASH_IN: String = "training.drawer.action.cash_in"
    public const val DRAWER_ACTION_CASH_OUT: String = "training.drawer.action.cash_out"
    public const val DRAWER_ACTION_CLOSE: String = "training.drawer.action.close"
    public const val DRAWER_HISTORY_REVIEWS: String = "training.drawer.history_reviews"
    public const val DRAWER_SAFES_TAB: String = "training.drawer.safes_tab"

    // Cashier / Sell
    public const val CASHIER_SEARCH: String = "training.cashier.search"
    public const val CASHIER_GRID: String = "training.cashier.grid"
    public const val CASHIER_TICKET: String = "training.cashier.ticket"
    public const val CASHIER_HOLD: String = "training.cashier.hold"
    public const val CASHIER_PARKED: String = "training.cashier.parked"
    public const val CASHIER_PAY_CASH: String = "training.cashier.pay_cash"
    public const val CASHIER_PAY_CARD: String = "training.cashier.pay_card"
    public const val CASHIER_PAY_REVIEW: String = "training.cashier.pay_review"

    // Orders / Kitchen / Returns
    public const val ORDERS_LIST: String = "training.orders.list"
    public const val ORDERS_KITCHEN_BUMP: String = "training.orders.kitchen_bump"
    public const val ORDERS_RETURNS: String = "training.orders.returns"

    // Purchasing
    public const val PURCHASING_ADD_SUPPLIER: String = "training.purchasing.add_supplier"
    public const val PURCHASING_TABS: String = "training.purchasing.tabs"
    public const val PURCHASING_RECEIVING: String = "training.purchasing.receiving"

    // Reports / People / Devices / Settings
    public const val REPORTS_TABS: String = "training.reports.tabs"
    public const val REPORTS_DATE_RANGE: String = "training.reports.date_range"
    public const val REPORTS_EXPORT: String = "training.reports.export"
    public const val PEOPLE_STAFF_TAB: String = "training.people.staff_tab"
    public const val PEOPLE_ROLES_TAB: String = "training.people.roles_tab"
    public const val DEVICES_PAIR_NEW: String = "training.devices.pair_new"
    public const val SETTINGS_BACKGROUND_GRACE: String = "training.settings.background_grace"
    public const val SETTINGS_HARDWARE: String = "training.settings.hardware"

    /** Complete set of every canonical anchor ID for test validation and diagnostics. */
    public val all: Set<String> = setOf(
        ENTRY_EMPLOYEE_SIGN_IN,
        ENTRY_MASTER_SETUP,
        ENTRY_BRANCH_SETUP,
        ENTRY_GUIDED_TRAINING,
        SETUP_CREATE_STORE,
        SETUP_STORE_STATUS,
        SETUP_ADD_DEVICE,
        SETUP_ADD_EMPLOYEE,
        SETUP_MANAGE_DEVICES,
        SETUP_OPEN_REGISTER,
        SIGN_IN_ACCOUNT,
        SIGN_IN_PASSWORD,
        SIGN_IN_SUBMIT,
        SHELL_NAV_CASHIER,
        SHELL_NAV_ORDERS,
        SHELL_NAV_DRAWER,
        SHELL_NAV_CATALOG,
        SHELL_NAV_STOCK,
        SHELL_NAV_PURCHASING,
        SHELL_NAV_REPORTS,
        SHELL_NAV_PEOPLE,
        SHELL_NAV_DEVICES,
        SHELL_NAV_SETUP,
        SHELL_TOP_LANGUAGE,
        SHELL_TOP_PENDING,
        SHELL_TOP_TRAINING,
        SHELL_TOP_LOCK,
        CATALOG_QUICK_ADD,
        CATALOG_DETAILED_ADD,
        STOCK_QUICK_IN,
        STOCK_SEARCH,
        DRAWER_TABS,
        DRAWER_OPEN_SHIFT,
        DRAWER_HERO,
        DRAWER_ACTION_POP,
        DRAWER_ACTION_CASH_IN,
        DRAWER_ACTION_CASH_OUT,
        DRAWER_ACTION_CLOSE,
        DRAWER_HISTORY_REVIEWS,
        DRAWER_SAFES_TAB,
        CASHIER_SEARCH,
        CASHIER_GRID,
        CASHIER_TICKET,
        CASHIER_HOLD,
        CASHIER_PARKED,
        CASHIER_PAY_CASH,
        CASHIER_PAY_CARD,
        CASHIER_PAY_REVIEW,
        ORDERS_LIST,
        ORDERS_KITCHEN_BUMP,
        ORDERS_RETURNS,
        PURCHASING_ADD_SUPPLIER,
        PURCHASING_TABS,
        PURCHASING_RECEIVING,
        REPORTS_TABS,
        REPORTS_DATE_RANGE,
        REPORTS_EXPORT,
        PEOPLE_STAFF_TAB,
        PEOPLE_ROLES_TAB,
        DEVICES_PAIR_NEW,
        SETTINGS_BACKGROUND_GRACE,
        SETTINGS_HARDWARE,
        ONBOARDING_WIZARD_CARD,
        ONBOARDING_STEP_MODE,
        ONBOARDING_STEP_CASH,
        ONBOARDING_STEP_SUPPLIER,
        ONBOARDING_STEP_TEAM,
        SETTINGS_STORE_MODE,
        SETTINGS_REOPEN_ONBOARDING,
        DEVICES_SOLO_MODE_SWITCH,
        SHELL_TECHNICAL_INFO,
        SHELL_LIVE_SYNC_STATUS,
    )

    /** Maps a workspace navigation [AppArea] to its shell navigation item anchor ID. */
    public fun navAnchorForArea(area: AppArea): String? = when (area) {
        AppArea.CASHIER -> SHELL_NAV_CASHIER
        AppArea.ORDERS -> SHELL_NAV_ORDERS
        AppArea.DRAWER -> SHELL_NAV_DRAWER
        AppArea.CATALOG -> SHELL_NAV_CATALOG
        AppArea.STOCK -> SHELL_NAV_STOCK
        AppArea.PURCHASING -> SHELL_NAV_PURCHASING
        AppArea.REPORTS -> SHELL_NAV_REPORTS
        AppArea.PEOPLE -> SHELL_NAV_PEOPLE
        AppArea.DEVICES -> SHELL_NAV_DEVICES
        AppArea.SETUP, AppArea.COMPANY_SETTINGS -> SHELL_NAV_SETUP
        AppArea.START, AppArea.SIGN_IN, AppArea.SESSION -> null
    }
}
