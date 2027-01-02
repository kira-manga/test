package com.ukkera.pos.app.training

import androidx.compose.runtime.Immutable
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.PosStringPair
import com.ukkera.pos.app.ui.SpotlightPlacement

public enum class TrainingModuleId {
    M01_GETTING_STARTED,
    M02_MULTI_DEVICE_PAIRING,
    M03_SIGN_IN_NAVIGATION,
    M04_PRODUCTS_AND_STOCK,
    M05_CASH_DRAWER_SHIFT,
    M06_SELLING_AND_CHECKOUT,
    M07_ORDERS_KITCHEN_RETURNS,
    M08_CLOSE_AND_MANAGER_REVIEW,
    M09_PURCHASING_AND_RECEIVING,
    M10_REPORTS_ADMIN_SETTINGS,
}

public enum class TrainingAudience {
    ALL,
    OWNER,
    MANAGER,
    CASHIER,
}

public enum class TrainingVisualKind {
    SINGLE_VS_MULTI_DEVICE,
    PAIRING_FLOW,
    ROLE_ACCESS_MATRIX,
    OWNER_ONBOARDING_FLOW,
}

@Immutable
public data class TrainingStep(
    val id: String,
    val title: PosStringPair,
    val what: PosStringPair,
    val action: PosStringPair,
    val why: PosStringPair,
    val anchorId: String? = null,
    val fallbackAnchorIds: List<String> = emptyList(),
    val targetArea: AppArea? = null,
    val preferredPlacement: SpotlightPlacement = SpotlightPlacement.AUTO,
    val interactiveInSandbox: Boolean = false,
    val visualKind: TrainingVisualKind? = null,
) {
    /** All anchor IDs this step recognizes (primary followed by ordered fallbacks). */
    public val allAnchorIds: List<String>
        get() = buildList(1 + fallbackAnchorIds.size) {
            if (anchorId != null) add(anchorId)
            addAll(fallbackAnchorIds)
        }
}

@Immutable
public data class TrainingModule(
    val id: TrainingModuleId,
    val number: Int,
    val audience: TrainingAudience,
    val glyph: Glyph,
    val badge: PosStringPair,
    val title: PosStringPair,
    val summary: PosStringPair,
    val contextAreas: Set<AppArea>,
    val steps: List<TrainingStep>,
)

/**
 * Complete 10-module interactive Spotlight training curriculum covering every Ukkera POS role
 * and workflow end-to-end in plain English and Arabic.
 */
public object TrainingCurriculum {
    public val modules: List<TrainingModule> = listOf(
        // Module 1 — Getting Started: Master Setup & Store Modes
        TrainingModule(
            id = TrainingModuleId.M01_GETTING_STARTED,
            number = 1,
            audience = TrainingAudience.OWNER,
            glyph = Glyph.COMPASS,
            badge = PosStringPair(Res.string.pos_w17_trn_m01_badge_en, Res.string.pos_w17_trn_m01_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m01_title_en, Res.string.pos_w17_trn_m01_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m01_summary_en, Res.string.pos_w17_trn_m01_summary_ar),
            contextAreas = setOf(AppArea.START, AppArea.SETUP),
            steps = listOf(
                TrainingStep(
                    id = "m01_s01_store_modes",
                    title = PosStringPair(Res.string.pos_w17_trn_m01_s01_title_en, Res.string.pos_w17_trn_m01_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m01_s01_what_en, Res.string.pos_w17_trn_m01_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m01_s01_action_en, Res.string.pos_w17_trn_m01_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m01_s01_why_en, Res.string.pos_w17_trn_m01_s01_why_ar),
                    anchorId = null,
                    targetArea = AppArea.START,
                    preferredPlacement = SpotlightPlacement.CENTER,
                    interactiveInSandbox = false,
                    visualKind = TrainingVisualKind.SINGLE_VS_MULTI_DEVICE,
                ),
                TrainingStep(
                    id = "m01_s02_master_setup",
                    title = PosStringPair(Res.string.pos_w17_trn_m01_s02_title_en, Res.string.pos_w17_trn_m01_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m01_s02_what_en, Res.string.pos_w17_trn_m01_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m01_s02_action_en, Res.string.pos_w17_trn_m01_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m01_s02_why_en, Res.string.pos_w17_trn_m01_s02_why_ar),
                    anchorId = TrainingAnchorIds.ENTRY_MASTER_SETUP,
                    targetArea = AppArea.START,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m01_s03_create_store",
                    title = PosStringPair(Res.string.pos_w17_trn_m01_s03_title_en, Res.string.pos_w17_trn_m01_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m01_s03_what_en, Res.string.pos_w17_trn_m01_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m01_s03_action_en, Res.string.pos_w17_trn_m01_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m01_s03_why_en, Res.string.pos_w17_trn_m01_s03_why_ar),
                    anchorId = TrainingAnchorIds.SETUP_CREATE_STORE,
                    targetArea = AppArea.SETUP,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m01_s04_owner_onboarding",
                    title = PosStringPair(Res.string.pos_w18_trn_m01_s04_title_en, Res.string.pos_w18_trn_m01_s04_title_ar),
                    what = PosStringPair(Res.string.pos_w18_trn_m01_s04_what_en, Res.string.pos_w18_trn_m01_s04_what_ar),
                    action = PosStringPair(Res.string.pos_w18_trn_m01_s04_action_en, Res.string.pos_w18_trn_m01_s04_action_ar),
                    why = PosStringPair(Res.string.pos_w18_trn_m01_s04_why_en, Res.string.pos_w18_trn_m01_s04_why_ar),
                    anchorId = TrainingAnchorIds.ONBOARDING_STEP_MODE,
                    fallbackAnchorIds = listOf(
                        TrainingAnchorIds.ONBOARDING_WIZARD_CARD,
                        TrainingAnchorIds.SETTINGS_STORE_MODE,
                        TrainingAnchorIds.SETUP_OPEN_REGISTER,
                    ),
                    targetArea = AppArea.SETUP,
                    interactiveInSandbox = false,
                    visualKind = TrainingVisualKind.OWNER_ONBOARDING_FLOW,
                ),
                TrainingStep(
                    id = "m01_s05_open_register",
                    title = PosStringPair(Res.string.pos_w17_trn_m01_s04_title_en, Res.string.pos_w17_trn_m01_s04_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m01_s04_what_en, Res.string.pos_w17_trn_m01_s04_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m01_s04_action_en, Res.string.pos_w17_trn_m01_s04_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m01_s04_why_en, Res.string.pos_w17_trn_m01_s04_why_ar),
                    anchorId = TrainingAnchorIds.SETUP_OPEN_REGISTER,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SETUP_STORE_STATUS),
                    targetArea = AppArea.SETUP,
                    interactiveInSandbox = true,
                ),
            ),
        ),

        // Module 2 — Multi-Device Setup: Pairing Extra Registers & Approving Staff
        TrainingModule(
            id = TrainingModuleId.M02_MULTI_DEVICE_PAIRING,
            number = 2,
            audience = TrainingAudience.OWNER,
            glyph = Glyph.DEVICES,
            badge = PosStringPair(Res.string.pos_w17_trn_m02_badge_en, Res.string.pos_w17_trn_m02_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m02_title_en, Res.string.pos_w17_trn_m02_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m02_summary_en, Res.string.pos_w17_trn_m02_summary_ar),
            contextAreas = setOf(AppArea.DEVICES, AppArea.SETUP, AppArea.PEOPLE),
            steps = listOf(
                TrainingStep(
                    id = "m02_s01_pairing_flow",
                    title = PosStringPair(Res.string.pos_w17_trn_m02_s01_title_en, Res.string.pos_w17_trn_m02_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m02_s01_what_en, Res.string.pos_w17_trn_m02_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m02_s01_action_en, Res.string.pos_w17_trn_m02_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m02_s01_why_en, Res.string.pos_w17_trn_m02_s01_why_ar),
                    anchorId = null,
                    targetArea = AppArea.DEVICES,
                    preferredPlacement = SpotlightPlacement.CENTER,
                    interactiveInSandbox = false,
                    visualKind = TrainingVisualKind.PAIRING_FLOW,
                ),
                TrainingStep(
                    id = "m02_s02_enable_team_mode",
                    title = PosStringPair(Res.string.pos_w18_trn_m02_s02_title_en, Res.string.pos_w18_trn_m02_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w18_trn_m02_s02_what_en, Res.string.pos_w18_trn_m02_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w18_trn_m02_s02_action_en, Res.string.pos_w18_trn_m02_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w18_trn_m02_s02_why_en, Res.string.pos_w18_trn_m02_s02_why_ar),
                    anchorId = TrainingAnchorIds.SETTINGS_STORE_MODE,
                    fallbackAnchorIds = listOf(
                        TrainingAnchorIds.DEVICES_SOLO_MODE_SWITCH,
                        TrainingAnchorIds.ONBOARDING_STEP_TEAM,
                        TrainingAnchorIds.SHELL_NAV_SETUP,
                    ),
                    targetArea = AppArea.SETUP,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m02_s03_add_device",
                    title = PosStringPair(Res.string.pos_w17_trn_m02_s02_title_en, Res.string.pos_w17_trn_m02_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m02_s02_what_en, Res.string.pos_w17_trn_m02_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m02_s02_action_en, Res.string.pos_w17_trn_m02_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m02_s02_why_en, Res.string.pos_w17_trn_m02_s02_why_ar),
                    anchorId = TrainingAnchorIds.DEVICES_PAIR_NEW,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SETUP_ADD_DEVICE, TrainingAnchorIds.ENTRY_BRANCH_SETUP),
                    targetArea = AppArea.DEVICES,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m02_s04_approve_device",
                    title = PosStringPair(Res.string.pos_w17_trn_m02_s03_title_en, Res.string.pos_w17_trn_m02_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m02_s03_what_en, Res.string.pos_w17_trn_m02_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m02_s03_action_en, Res.string.pos_w17_trn_m02_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m02_s03_why_en, Res.string.pos_w17_trn_m02_s03_why_ar),
                    anchorId = TrainingAnchorIds.SETUP_MANAGE_DEVICES,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_DEVICES, TrainingAnchorIds.SHELL_NAV_PEOPLE),
                    targetArea = AppArea.DEVICES,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m02_s05_staff_accounts",
                    title = PosStringPair(Res.string.pos_w17_trn_m02_s04_title_en, Res.string.pos_w17_trn_m02_s04_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m02_s04_what_en, Res.string.pos_w17_trn_m02_s04_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m02_s04_action_en, Res.string.pos_w17_trn_m02_s04_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m02_s04_why_en, Res.string.pos_w17_trn_m02_s04_why_ar),
                    anchorId = TrainingAnchorIds.PEOPLE_STAFF_TAB,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SETUP_ADD_EMPLOYEE, TrainingAnchorIds.SHELL_NAV_PEOPLE),
                    targetArea = AppArea.PEOPLE,
                    interactiveInSandbox = true,
                ),
            ),
        ),

        // Module 3 — Signing In & Workspace Navigation
        TrainingModule(
            id = TrainingModuleId.M03_SIGN_IN_NAVIGATION,
            number = 3,
            audience = TrainingAudience.ALL,
            glyph = Glyph.PERSON,
            badge = PosStringPair(Res.string.pos_w17_trn_m03_badge_en, Res.string.pos_w17_trn_m03_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m03_title_en, Res.string.pos_w17_trn_m03_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m03_summary_en, Res.string.pos_w17_trn_m03_summary_ar),
            contextAreas = setOf(AppArea.SIGN_IN, AppArea.START, AppArea.SESSION),
            steps = listOf(
                TrainingStep(
                    id = "m03_s01_role_matrix",
                    title = PosStringPair(Res.string.pos_w17_trn_m03_s01_title_en, Res.string.pos_w17_trn_m03_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m03_s01_what_en, Res.string.pos_w17_trn_m03_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m03_s01_action_en, Res.string.pos_w17_trn_m03_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m03_s01_why_en, Res.string.pos_w17_trn_m03_s01_why_ar),
                    anchorId = null,
                    targetArea = AppArea.SIGN_IN,
                    preferredPlacement = SpotlightPlacement.CENTER,
                    interactiveInSandbox = false,
                    visualKind = TrainingVisualKind.ROLE_ACCESS_MATRIX,
                ),
                TrainingStep(
                    id = "m03_s02_sign_in",
                    title = PosStringPair(Res.string.pos_w17_trn_m03_s02_title_en, Res.string.pos_w17_trn_m03_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m03_s02_what_en, Res.string.pos_w17_trn_m03_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m03_s02_action_en, Res.string.pos_w17_trn_m03_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m03_s02_why_en, Res.string.pos_w17_trn_m03_s02_why_ar),
                    anchorId = TrainingAnchorIds.SIGN_IN_ACCOUNT,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SIGN_IN_SUBMIT, TrainingAnchorIds.ENTRY_EMPLOYEE_SIGN_IN),
                    targetArea = AppArea.SIGN_IN,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m03_s03_language_and_tabs",
                    title = PosStringPair(Res.string.pos_w17_trn_m03_s03_title_en, Res.string.pos_w17_trn_m03_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m03_s03_what_en, Res.string.pos_w17_trn_m03_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m03_s03_action_en, Res.string.pos_w17_trn_m03_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m03_s03_why_en, Res.string.pos_w17_trn_m03_s03_why_ar),
                    anchorId = TrainingAnchorIds.SHELL_TOP_LANGUAGE,
                    fallbackAnchorIds = listOf(
                        TrainingAnchorIds.SHELL_LIVE_SYNC_STATUS,
                        TrainingAnchorIds.SHELL_NAV_CASHIER,
                    ),
                    targetArea = AppArea.CASHIER,
                    preferredPlacement = SpotlightPlacement.BOTTOM,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m03_s04_training_and_lock",
                    title = PosStringPair(Res.string.pos_w17_trn_m03_s04_title_en, Res.string.pos_w17_trn_m03_s04_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m03_s04_what_en, Res.string.pos_w17_trn_m03_s04_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m03_s04_action_en, Res.string.pos_w17_trn_m03_s04_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m03_s04_why_en, Res.string.pos_w17_trn_m03_s04_why_ar),
                    anchorId = TrainingAnchorIds.SHELL_TOP_TRAINING,
                    fallbackAnchorIds = listOf(
                        TrainingAnchorIds.SHELL_TECHNICAL_INFO,
                        TrainingAnchorIds.SHELL_TOP_LOCK,
                    ),
                    targetArea = AppArea.CASHIER,
                    preferredPlacement = SpotlightPlacement.BOTTOM,
                    interactiveInSandbox = false,
                ),
            ),
        ),

        // Module 4 — Adding Products & Stock
        TrainingModule(
            id = TrainingModuleId.M04_PRODUCTS_AND_STOCK,
            number = 4,
            audience = TrainingAudience.MANAGER,
            glyph = Glyph.BOX,
            badge = PosStringPair(Res.string.pos_w17_trn_m04_badge_en, Res.string.pos_w17_trn_m04_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m04_title_en, Res.string.pos_w17_trn_m04_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m04_summary_en, Res.string.pos_w17_trn_m04_summary_ar),
            contextAreas = setOf(AppArea.CATALOG, AppArea.STOCK),
            steps = listOf(
                TrainingStep(
                    id = "m04_s01_open_catalog",
                    title = PosStringPair(Res.string.pos_w17_trn_m04_s01_title_en, Res.string.pos_w17_trn_m04_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m04_s01_what_en, Res.string.pos_w17_trn_m04_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m04_s01_action_en, Res.string.pos_w17_trn_m04_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m04_s01_why_en, Res.string.pos_w17_trn_m04_s01_why_ar),
                    anchorId = TrainingAnchorIds.SHELL_NAV_CATALOG,
                    targetArea = AppArea.CATALOG,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m04_s02_quick_add_product",
                    title = PosStringPair(Res.string.pos_w17_trn_m04_s02_title_en, Res.string.pos_w17_trn_m04_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m04_s02_what_en, Res.string.pos_w17_trn_m04_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m04_s02_action_en, Res.string.pos_w17_trn_m04_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m04_s02_why_en, Res.string.pos_w17_trn_m04_s02_why_ar),
                    anchorId = TrainingAnchorIds.CATALOG_QUICK_ADD,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.CATALOG_DETAILED_ADD),
                    targetArea = AppArea.CATALOG,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m04_s03_quick_stock_in",
                    title = PosStringPair(Res.string.pos_w17_trn_m04_s03_title_en, Res.string.pos_w17_trn_m04_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m04_s03_what_en, Res.string.pos_w17_trn_m04_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m04_s03_action_en, Res.string.pos_w17_trn_m04_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m04_s03_why_en, Res.string.pos_w17_trn_m04_s03_why_ar),
                    anchorId = TrainingAnchorIds.STOCK_QUICK_IN,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_STOCK, TrainingAnchorIds.STOCK_SEARCH),
                    targetArea = AppArea.STOCK,
                    interactiveInSandbox = true,
                ),
            ),
        ),

        // Module 5 — Cash Drawer: Opening a Shift & Daily Cash Moves
        TrainingModule(
            id = TrainingModuleId.M05_CASH_DRAWER_SHIFT,
            number = 5,
            audience = TrainingAudience.CASHIER,
            glyph = Glyph.WALLET,
            badge = PosStringPair(Res.string.pos_w17_trn_m05_badge_en, Res.string.pos_w17_trn_m05_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m05_title_en, Res.string.pos_w17_trn_m05_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m05_summary_en, Res.string.pos_w17_trn_m05_summary_ar),
            contextAreas = setOf(AppArea.DRAWER),
            steps = listOf(
                TrainingStep(
                    id = "m05_s01_open_drawer_tab",
                    title = PosStringPair(Res.string.pos_w17_trn_m05_s01_title_en, Res.string.pos_w17_trn_m05_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m05_s01_what_en, Res.string.pos_w17_trn_m05_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m05_s01_action_en, Res.string.pos_w17_trn_m05_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m05_s01_why_en, Res.string.pos_w17_trn_m05_s01_why_ar),
                    anchorId = TrainingAnchorIds.SHELL_NAV_DRAWER,
                    targetArea = AppArea.DRAWER,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m05_s02_open_shift",
                    title = PosStringPair(Res.string.pos_w17_trn_m05_s02_title_en, Res.string.pos_w17_trn_m05_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m05_s02_what_en, Res.string.pos_w17_trn_m05_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m05_s02_action_en, Res.string.pos_w17_trn_m05_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m05_s02_why_en, Res.string.pos_w17_trn_m05_s02_why_ar),
                    anchorId = TrainingAnchorIds.DRAWER_OPEN_SHIFT,
                    targetArea = AppArea.DRAWER,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m05_s03_hero_and_pop",
                    title = PosStringPair(Res.string.pos_w17_trn_m05_s03_title_en, Res.string.pos_w17_trn_m05_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m05_s03_what_en, Res.string.pos_w17_trn_m05_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m05_s03_action_en, Res.string.pos_w17_trn_m05_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m05_s03_why_en, Res.string.pos_w17_trn_m05_s03_why_ar),
                    anchorId = TrainingAnchorIds.DRAWER_HERO,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.DRAWER_ACTION_POP),
                    targetArea = AppArea.DRAWER,
                    interactiveInSandbox = false,
                ),
                TrainingStep(
                    id = "m05_s04_cash_in_and_out",
                    title = PosStringPair(Res.string.pos_w17_trn_m05_s04_title_en, Res.string.pos_w17_trn_m05_s04_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m05_s04_what_en, Res.string.pos_w17_trn_m05_s04_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m05_s04_action_en, Res.string.pos_w17_trn_m05_s04_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m05_s04_why_en, Res.string.pos_w17_trn_m05_s04_why_ar),
                    anchorId = TrainingAnchorIds.DRAWER_ACTION_CASH_IN,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.DRAWER_ACTION_CASH_OUT),
                    targetArea = AppArea.DRAWER,
                    interactiveInSandbox = true,
                ),
            ),
        ),

        // Module 6 — Selling & Checkout: Cart, Payments, Parked Tickets & Receipts
        TrainingModule(
            id = TrainingModuleId.M06_SELLING_AND_CHECKOUT,
            number = 6,
            audience = TrainingAudience.CASHIER,
            glyph = Glyph.BAG,
            badge = PosStringPair(Res.string.pos_w17_trn_m06_badge_en, Res.string.pos_w17_trn_m06_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m06_title_en, Res.string.pos_w17_trn_m06_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m06_summary_en, Res.string.pos_w17_trn_m06_summary_ar),
            contextAreas = setOf(AppArea.CASHIER),
            steps = listOf(
                TrainingStep(
                    id = "m06_s01_search_and_grid",
                    title = PosStringPair(Res.string.pos_w17_trn_m06_s01_title_en, Res.string.pos_w17_trn_m06_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m06_s01_what_en, Res.string.pos_w17_trn_m06_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m06_s01_action_en, Res.string.pos_w17_trn_m06_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m06_s01_why_en, Res.string.pos_w17_trn_m06_s01_why_ar),
                    anchorId = TrainingAnchorIds.CASHIER_SEARCH,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.CASHIER_GRID),
                    targetArea = AppArea.CASHIER,
                    preferredPlacement = SpotlightPlacement.BOTTOM,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m06_s02_live_ticket",
                    title = PosStringPair(Res.string.pos_w17_trn_m06_s02_title_en, Res.string.pos_w17_trn_m06_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m06_s02_what_en, Res.string.pos_w17_trn_m06_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m06_s02_action_en, Res.string.pos_w17_trn_m06_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m06_s02_why_en, Res.string.pos_w17_trn_m06_s02_why_ar),
                    anchorId = TrainingAnchorIds.CASHIER_TICKET,
                    targetArea = AppArea.CASHIER,
                    preferredPlacement = SpotlightPlacement.START,
                    interactiveInSandbox = false,
                ),
                TrainingStep(
                    id = "m06_s03_hold_and_parked",
                    title = PosStringPair(Res.string.pos_w17_trn_m06_s03_title_en, Res.string.pos_w17_trn_m06_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m06_s03_what_en, Res.string.pos_w17_trn_m06_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m06_s03_action_en, Res.string.pos_w17_trn_m06_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m06_s03_why_en, Res.string.pos_w17_trn_m06_s03_why_ar),
                    anchorId = TrainingAnchorIds.CASHIER_HOLD,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.CASHIER_PARKED),
                    targetArea = AppArea.CASHIER,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m06_s04_pay_and_receipt",
                    title = PosStringPair(Res.string.pos_w17_trn_m06_s04_title_en, Res.string.pos_w17_trn_m06_s04_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m06_s04_what_en, Res.string.pos_w17_trn_m06_s04_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m06_s04_action_en, Res.string.pos_w17_trn_m06_s04_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m06_s04_why_en, Res.string.pos_w17_trn_m06_s04_why_ar),
                    anchorId = TrainingAnchorIds.CASHIER_PAY_CASH,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.CASHIER_PAY_CARD, TrainingAnchorIds.CASHIER_PAY_REVIEW),
                    targetArea = AppArea.CASHIER,
                    preferredPlacement = SpotlightPlacement.TOP,
                    interactiveInSandbox = true,
                ),
            ),
        ),

        // Module 7 — Orders, Kitchen (KDS) & Returns
        TrainingModule(
            id = TrainingModuleId.M07_ORDERS_KITCHEN_RETURNS,
            number = 7,
            audience = TrainingAudience.ALL,
            glyph = Glyph.ORDER,
            badge = PosStringPair(Res.string.pos_w17_trn_m07_badge_en, Res.string.pos_w17_trn_m07_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m07_title_en, Res.string.pos_w17_trn_m07_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m07_summary_en, Res.string.pos_w17_trn_m07_summary_ar),
            contextAreas = setOf(AppArea.ORDERS),
            steps = listOf(
                TrainingStep(
                    id = "m07_s01_orders_list",
                    title = PosStringPair(Res.string.pos_w17_trn_m07_s01_title_en, Res.string.pos_w17_trn_m07_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m07_s01_what_en, Res.string.pos_w17_trn_m07_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m07_s01_action_en, Res.string.pos_w17_trn_m07_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m07_s01_why_en, Res.string.pos_w17_trn_m07_s01_why_ar),
                    anchorId = TrainingAnchorIds.ORDERS_LIST,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_ORDERS),
                    targetArea = AppArea.ORDERS,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m07_s02_kitchen_kds",
                    title = PosStringPair(Res.string.pos_w17_trn_m07_s02_title_en, Res.string.pos_w17_trn_m07_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m07_s02_what_en, Res.string.pos_w17_trn_m07_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m07_s02_action_en, Res.string.pos_w17_trn_m07_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m07_s02_why_en, Res.string.pos_w17_trn_m07_s02_why_ar),
                    anchorId = TrainingAnchorIds.ORDERS_KITCHEN_BUMP,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_ORDERS),
                    targetArea = AppArea.ORDERS,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m07_s03_returns_refunds",
                    title = PosStringPair(Res.string.pos_w17_trn_m07_s03_title_en, Res.string.pos_w17_trn_m07_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m07_s03_what_en, Res.string.pos_w17_trn_m07_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m07_s03_action_en, Res.string.pos_w17_trn_m07_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m07_s03_why_en, Res.string.pos_w17_trn_m07_s03_why_ar),
                    anchorId = TrainingAnchorIds.ORDERS_RETURNS,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_ORDERS),
                    targetArea = AppArea.ORDERS,
                    interactiveInSandbox = true,
                ),
            ),
        ),

        // Module 8 — Closing a Shift & Manager Shift Review
        TrainingModule(
            id = TrainingModuleId.M08_CLOSE_AND_MANAGER_REVIEW,
            number = 8,
            audience = TrainingAudience.ALL,
            glyph = Glyph.CHECK_CIRCLE,
            badge = PosStringPair(Res.string.pos_w17_trn_m08_badge_en, Res.string.pos_w17_trn_m08_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m08_title_en, Res.string.pos_w17_trn_m08_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m08_summary_en, Res.string.pos_w17_trn_m08_summary_ar),
            contextAreas = setOf(AppArea.DRAWER),
            steps = listOf(
                TrainingStep(
                    id = "m08_s01_close_shift",
                    title = PosStringPair(Res.string.pos_w17_trn_m08_s01_title_en, Res.string.pos_w17_trn_m08_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m08_s01_what_en, Res.string.pos_w17_trn_m08_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m08_s01_action_en, Res.string.pos_w17_trn_m08_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m08_s01_why_en, Res.string.pos_w17_trn_m08_s01_why_ar),
                    anchorId = TrainingAnchorIds.DRAWER_ACTION_CLOSE,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_DRAWER),
                    targetArea = AppArea.DRAWER,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m08_s02_safe_drop",
                    title = PosStringPair(Res.string.pos_w17_trn_m08_s02_title_en, Res.string.pos_w17_trn_m08_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m08_s02_what_en, Res.string.pos_w17_trn_m08_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m08_s02_action_en, Res.string.pos_w17_trn_m08_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m08_s02_why_en, Res.string.pos_w17_trn_m08_s02_why_ar),
                    anchorId = TrainingAnchorIds.DRAWER_SAFES_TAB,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.DRAWER_TABS),
                    targetArea = AppArea.DRAWER,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m08_s03_manager_review",
                    title = PosStringPair(Res.string.pos_w17_trn_m08_s03_title_en, Res.string.pos_w17_trn_m08_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m08_s03_what_en, Res.string.pos_w17_trn_m08_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m08_s03_action_en, Res.string.pos_w17_trn_m08_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m08_s03_why_en, Res.string.pos_w17_trn_m08_s03_why_ar),
                    anchorId = TrainingAnchorIds.DRAWER_HISTORY_REVIEWS,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.DRAWER_TABS),
                    targetArea = AppArea.DRAWER,
                    interactiveInSandbox = true,
                ),
            ),
        ),

        // Module 9 — Purchasing, Suppliers & Receiving Stock
        TrainingModule(
            id = TrainingModuleId.M09_PURCHASING_AND_RECEIVING,
            number = 9,
            audience = TrainingAudience.MANAGER,
            glyph = Glyph.TRUCK,
            badge = PosStringPair(Res.string.pos_w17_trn_m09_badge_en, Res.string.pos_w17_trn_m09_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m09_title_en, Res.string.pos_w17_trn_m09_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m09_summary_en, Res.string.pos_w17_trn_m09_summary_ar),
            contextAreas = setOf(AppArea.PURCHASING),
            steps = listOf(
                TrainingStep(
                    id = "m09_s01_add_supplier",
                    title = PosStringPair(Res.string.pos_w17_trn_m09_s01_title_en, Res.string.pos_w17_trn_m09_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m09_s01_what_en, Res.string.pos_w17_trn_m09_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m09_s01_action_en, Res.string.pos_w17_trn_m09_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m09_s01_why_en, Res.string.pos_w17_trn_m09_s01_why_ar),
                    anchorId = TrainingAnchorIds.PURCHASING_ADD_SUPPLIER,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_PURCHASING),
                    targetArea = AppArea.PURCHASING,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m09_s02_purchasing_tabs",
                    title = PosStringPair(Res.string.pos_w17_trn_m09_s02_title_en, Res.string.pos_w17_trn_m09_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m09_s02_what_en, Res.string.pos_w17_trn_m09_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m09_s02_action_en, Res.string.pos_w17_trn_m09_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m09_s02_why_en, Res.string.pos_w17_trn_m09_s02_why_ar),
                    anchorId = TrainingAnchorIds.PURCHASING_TABS,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_PURCHASING),
                    targetArea = AppArea.PURCHASING,
                    interactiveInSandbox = false,
                ),
                TrainingStep(
                    id = "m09_s03_receiving_invoices",
                    title = PosStringPair(Res.string.pos_w17_trn_m09_s03_title_en, Res.string.pos_w17_trn_m09_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m09_s03_what_en, Res.string.pos_w17_trn_m09_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m09_s03_action_en, Res.string.pos_w17_trn_m09_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m09_s03_why_en, Res.string.pos_w17_trn_m09_s03_why_ar),
                    anchorId = TrainingAnchorIds.PURCHASING_RECEIVING,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.PURCHASING_TABS),
                    targetArea = AppArea.PURCHASING,
                    interactiveInSandbox = true,
                ),
            ),
        ),

        // Module 10 — Reports, Staff & Devices, Settings & Pending Actions
        TrainingModule(
            id = TrainingModuleId.M10_REPORTS_ADMIN_SETTINGS,
            number = 10,
            audience = TrainingAudience.OWNER,
            glyph = Glyph.CHART,
            badge = PosStringPair(Res.string.pos_w17_trn_m10_badge_en, Res.string.pos_w17_trn_m10_badge_ar),
            title = PosStringPair(Res.string.pos_w17_trn_m10_title_en, Res.string.pos_w17_trn_m10_title_ar),
            summary = PosStringPair(Res.string.pos_w17_trn_m10_summary_en, Res.string.pos_w17_trn_m10_summary_ar),
            contextAreas = setOf(AppArea.REPORTS, AppArea.PEOPLE, AppArea.DEVICES, AppArea.SETUP, AppArea.COMPANY_SETTINGS),
            steps = listOf(
                TrainingStep(
                    id = "m10_s01_reports_dashboard",
                    title = PosStringPair(Res.string.pos_w17_trn_m10_s01_title_en, Res.string.pos_w17_trn_m10_s01_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m10_s01_what_en, Res.string.pos_w17_trn_m10_s01_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m10_s01_action_en, Res.string.pos_w17_trn_m10_s01_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m10_s01_why_en, Res.string.pos_w17_trn_m10_s01_why_ar),
                    anchorId = TrainingAnchorIds.REPORTS_TABS,
                    fallbackAnchorIds = listOf(
                        TrainingAnchorIds.SHELL_NAV_REPORTS,
                        TrainingAnchorIds.REPORTS_DATE_RANGE,
                        TrainingAnchorIds.REPORTS_EXPORT,
                    ),
                    targetArea = AppArea.REPORTS,
                    interactiveInSandbox = false,
                ),
                TrainingStep(
                    id = "m10_s02_staff_and_devices",
                    title = PosStringPair(Res.string.pos_w17_trn_m10_s02_title_en, Res.string.pos_w17_trn_m10_s02_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m10_s02_what_en, Res.string.pos_w17_trn_m10_s02_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m10_s02_action_en, Res.string.pos_w17_trn_m10_s02_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m10_s02_why_en, Res.string.pos_w17_trn_m10_s02_why_ar),
                    anchorId = TrainingAnchorIds.PEOPLE_ROLES_TAB,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SHELL_NAV_PEOPLE, TrainingAnchorIds.SHELL_NAV_DEVICES),
                    targetArea = AppArea.PEOPLE,
                    interactiveInSandbox = false,
                ),
                TrainingStep(
                    id = "m10_s03_store_mode_and_onboarding",
                    title = PosStringPair(Res.string.pos_w18_trn_m10_s03_title_en, Res.string.pos_w18_trn_m10_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w18_trn_m10_s03_what_en, Res.string.pos_w18_trn_m10_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w18_trn_m10_s03_action_en, Res.string.pos_w18_trn_m10_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w18_trn_m10_s03_why_en, Res.string.pos_w18_trn_m10_s03_why_ar),
                    anchorId = TrainingAnchorIds.SETTINGS_STORE_MODE,
                    fallbackAnchorIds = listOf(
                        TrainingAnchorIds.SETTINGS_REOPEN_ONBOARDING,
                        TrainingAnchorIds.SHELL_NAV_SETUP,
                    ),
                    targetArea = AppArea.SETUP,
                    interactiveInSandbox = true,
                ),
                TrainingStep(
                    id = "m10_s04_grace_and_hardware",
                    title = PosStringPair(Res.string.pos_w17_trn_m10_s03_title_en, Res.string.pos_w17_trn_m10_s03_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m10_s03_what_en, Res.string.pos_w17_trn_m10_s03_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m10_s03_action_en, Res.string.pos_w17_trn_m10_s03_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m10_s03_why_en, Res.string.pos_w17_trn_m10_s03_why_ar),
                    anchorId = TrainingAnchorIds.SETTINGS_BACKGROUND_GRACE,
                    fallbackAnchorIds = listOf(TrainingAnchorIds.SETTINGS_HARDWARE, TrainingAnchorIds.SHELL_NAV_SETUP),
                    targetArea = AppArea.SETUP,
                    interactiveInSandbox = false,
                ),
                TrainingStep(
                    id = "m10_s05_pending_actions",
                    title = PosStringPair(Res.string.pos_w17_trn_m10_s04_title_en, Res.string.pos_w17_trn_m10_s04_title_ar),
                    what = PosStringPair(Res.string.pos_w17_trn_m10_s04_what_en, Res.string.pos_w17_trn_m10_s04_what_ar),
                    action = PosStringPair(Res.string.pos_w17_trn_m10_s04_action_en, Res.string.pos_w17_trn_m10_s04_action_ar),
                    why = PosStringPair(Res.string.pos_w17_trn_m10_s04_why_en, Res.string.pos_w17_trn_m10_s04_why_ar),
                    anchorId = TrainingAnchorIds.SHELL_TOP_PENDING,
                    fallbackAnchorIds = listOf(
                        TrainingAnchorIds.SHELL_LIVE_SYNC_STATUS,
                        TrainingAnchorIds.SHELL_TECHNICAL_INFO,
                        TrainingAnchorIds.SHELL_TOP_TRAINING,
                    ),
                    preferredPlacement = SpotlightPlacement.BOTTOM,
                    interactiveInSandbox = true,
                ),
            ),
        ),
    )

    private val modulesById: Map<TrainingModuleId, TrainingModule> = modules.associateBy { it.id }

    public fun moduleById(id: TrainingModuleId): TrainingModule = modulesById.getValue(id)

    public fun nextModuleAfter(id: TrainingModuleId): TrainingModule? {
        val index = modules.indexOfFirst { it.id == id }
        return if (index in 0 until modules.lastIndex) modules[index + 1] else null
    }

    public fun previousModuleBefore(id: TrainingModuleId): TrainingModule? {
        val index = modules.indexOfFirst { it.id == id }
        return if (index > 0) modules[index - 1] else null
    }

    /**
     * Ranks modules matching [area] first (preserving curriculum order within each group) so
     * opening Guided Training from any workspace immediately surfaces the most relevant module.
     */
    public fun modulesForArea(area: AppArea?): List<TrainingModule> {
        if (area == null) return modules
        val matching = modules.filter { area in it.contextAreas }
        if (matching.isEmpty()) return modules
        val remaining = modules.filterNot { area in it.contextAreas }
        return matching + remaining
    }

    /** Returns the highest-priority contextual module for [area], or null when none applies. */
    public fun recommendedModuleForArea(area: AppArea?): TrainingModule? {
        if (area == null) return null
        return modules.firstOrNull { area in it.contextAreas }
    }

    /** Filters [modules] for the given [audience], always preserving modules marked [TrainingAudience.ALL]. */
    public fun filterByAudience(
        modules: List<TrainingModule>,
        audience: TrainingAudience,
    ): List<TrainingModule> = when (audience) {
        TrainingAudience.ALL -> modules
        else -> modules.filter { it.audience == audience || it.audience == TrainingAudience.ALL }
    }
}
