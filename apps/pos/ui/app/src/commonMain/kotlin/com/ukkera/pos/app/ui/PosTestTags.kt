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

    // Cashier Register
    public const val REGISTER_SEARCH_INPUT: String = "register-search-input"
    public const val REGISTER_PAY_CASH_BUTTON: String = "register-pay-cash-button"
    public const val REGISTER_PAY_CARD_BUTTON: String = "register-pay-card-button"
    public const val REGISTER_CONFIRM_PAYMENT_BUTTON: String = "register-confirm-payment-button"
    public const val REGISTER_REVIEW_PAY_BUTTON: String = "register-review-pay-button"

    // Workflow Screens
    public const val WORKFLOW_SEARCH_INPUT: String = "workflow-search-input"
    public const val WORKFLOW_STAGE_SUBMIT_BUTTON: String = "workflow-stage-submit-button"
    public const val WORKFLOW_CONFIRM_SUBMIT_BUTTON: String = "workflow-confirm-submit-button"
    public const val WORKFLOW_RETRY_BUTTON: String = "workflow-retry-button"

    // Device & Store Setup
    public const val SETUP_MODE_LIVE_BUTTON: String = "setup-mode-live-button"
    public const val SETUP_MODE_DEMO_BUTTON: String = "setup-mode-demo-button"
    public const val SETUP_CREATE_STORE_BUTTON: String = "setup-create-store-button"
    public const val SETUP_OPEN_REGISTER_BUTTON: String = "setup-open-register-button"
    public const val SETUP_OPEN_MASTER_ADMIN_BUTTON: String = "setup-open-master-admin-button"
    public const val SETUP_REVIEW_FIRST_ACCOUNT_BUTTON: String = "setup-review-first-account-button"
}
