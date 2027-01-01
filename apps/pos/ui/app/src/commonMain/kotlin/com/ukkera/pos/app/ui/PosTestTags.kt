package com.ukkera.pos.app.ui

/**
 * Deterministic Compose `Modifier.testTag(...)` constants for key interactive controls across
 * Entry/Sign-In, Cashier Register, Local Workflows, and Device Setup.
 *
 * Tags are language-independent so automated UI tests never depend on translated copy.
 */
public object PosTestTags {
    // Entry & Sign-In
    public const val WELCOME_BRANCH_SIGN_IN_BUTTON: String = "entry-welcome-branch-sign-in"
    public const val WELCOME_DEVICE_SETUP_BUTTON: String = "entry-welcome-device-setup"
    public const val SIGN_IN_ACCOUNT_INPUT: String = "sign-in-account-input"
    public const val SIGN_IN_PASSWORD_INPUT: String = "sign-in-password-input"
    public const val SIGN_IN_SUBMIT_BUTTON: String = "sign-in-submit-button"
    public const val LOCAL_ENTRY_EMPLOYEE_SIGN_IN_BUTTON: String = "local-entry-employee-sign-in"
    public const val ENTRY_GUIDED_TRAINING_BUTTON: String = "entry-guided-training-button"
    public const val TOP_BAR_TRAINING_HELP_BUTTON: String = "top-bar-training-help-button"

    // Cashier Register
    public const val REGISTER_SEARCH_INPUT: String = "register-search-input"
    public const val REGISTER_PAY_CASH_BUTTON: String = "register-pay-cash-button"
    public const val REGISTER_PAY_CARD_BUTTON: String = "register-pay-card-button"
    public const val REGISTER_CONFIRM_PAYMENT_BUTTON: String = "register-confirm-payment-button"
    public const val REGISTER_REVIEW_PAY_BUTTON: String = "register-review-pay-button"
    public const val REGISTER_HOLD_TICKET_BUTTON: String = "register-hold-ticket"
    public const val REGISTER_PARKED_TICKETS_BUTTON: String = "register-parked-tickets"
    public const val REGISTER_PARKED_DIALOG: String = "register-parked-dialog"
    public const val REGISTER_DISCOUNT_TOGGLE: String = "register-discount-toggle"
    public const val REGISTER_DISCOUNT_MODE_NONE: String = "register-discount-mode-none"
    public const val REGISTER_DISCOUNT_MODE_FIXED: String = "register-discount-mode-fixed"
    public const val REGISTER_DISCOUNT_MODE_PERCENT: String = "register-discount-mode-percent"
    public const val REGISTER_DISCOUNT_VALUE_INPUT: String = "register-discount-value-input"
    public const val REGISTER_PROMO_CODE_INPUT: String = "register-promo-code-input"

    // Workflow Screens
    public const val WORKFLOW_SEARCH_INPUT: String = "workflow-search-input"
    public const val WORKFLOW_STAGE_SUBMIT_BUTTON: String = "workflow-stage-submit-button"
    public const val WORKFLOW_CONFIRM_SUBMIT_BUTTON: String = "workflow-confirm-submit-button"
    public const val WORKFLOW_RETRY_BUTTON: String = "workflow-retry-button"

    // Device & Store Setup
    public const val SETUP_CREATE_STORE_BUTTON: String = "setup-create-store-button"
    public const val SETUP_OPEN_REGISTER_BUTTON: String = "setup-open-register-button"
    public const val SETUP_OPEN_MASTER_ADMIN_BUTTON: String = "setup-open-master-admin-button"
    public const val SETUP_REVIEW_FIRST_ACCOUNT_BUTTON: String = "setup-review-first-account-button"

    // Cashier Completed Receipt
    public const val REGISTER_NEW_SALE_BUTTON: String = "register-new-sale-button"
    public const val REGISTER_REPRINT_RECEIPT_BUTTON: String = "register-reprint-receipt-button"

    // Administration
    public const val ADMIN_SCREEN: String = "admin-screen"
    public const val ADMIN_REFRESH_BUTTON: String = "admin-refresh-button"

    // Branch Reports
    public const val REPORTS_SCREEN: String = "reports-screen"
    public const val REPORTS_REFRESH_BUTTON: String = "reports-refresh-button"
    public const val REPORTS_EXPORT_BUTTON: String = "reports-export-button"

    // Food Workflow
    public const val FOOD_SCREEN: String = "food-screen"

    // Setup Closure
    public const val SETUP_CLOSURE_SCREEN: String = "setup-closure-screen"
    public const val SETUP_CLOSURE_REFRESH_BUTTON: String = "setup-closure-refresh-button"

    // Peripherals Settings
    public const val PERIPHERALS_SECTION: String = "peripherals-section"
    public const val PERIPHERALS_SAVE_BUTTON: String = "peripherals-save-button"
    public const val PERIPHERALS_TEST_PRINT_BUTTON: String = "peripherals-test-print-button"
    public const val PERIPHERALS_TEST_DRAWER_BUTTON: String = "peripherals-test-drawer-button"

    // Action Approval Modal
    public const val APPROVAL_DIALOG: String = "action-approval-dialog"
    public const val APPROVAL_CONFIRM_BUTTON: String = "action-approval-confirm-button"
    public const val APPROVAL_DISMISS_BUTTON: String = "action-approval-dismiss-button"

    // Quick Add Product
    public const val QUICK_ADD_PRODUCT_CARD: String = "quick-add-product-card"
    public const val QUICK_ADD_PRODUCT_SUBMIT_BUTTON: String = "quick-add-product-submit-button"

    // Quick Stock In
    public const val QUICK_STOCK_IN_OPEN_BUTTON: String = "quick-stock-in-open-button"
    public const val QUICK_STOCK_IN_CARD: String = "quick-stock-in-card"
    public const val QUICK_STOCK_IN_SUBMIT_BUTTON: String = "quick-stock-in-submit-button"
    public const val QUICK_STOCK_IN_QTY_INPUT: String = "quick-stock-in-qty-input"
    public const val QUICK_STOCK_IN_SEARCH_INPUT: String = "quick-stock-in-search-input"

    // Saved Operations 1-Click Confirm
    public const val SAVED_OP_CONFIRM_CLEAR_BUTTON: String = "saved-op-confirm-clear-button"

    // Pairing & Enrollment
    public const val PAIRING_SCREEN: String = "pairing-screen"
    public const val PAIRING_SUBMIT_BUTTON: String = "pairing-submit-button"
    public const val ENROLLMENT_SCREEN: String = "enrollment-screen"
    public const val ENROLLMENT_SUBMIT_BUTTON: String = "enrollment-submit-button"
}
