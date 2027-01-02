package com.ukkera.pos.app.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.BrandContainerBorder
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.formatMoneyGrouped
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.humanGrantEffectLabel
import com.ukkera.pos.app.ui.humanOwnerAccessLabel
import com.ukkera.pos.app.ui.humanSecurityActionLabel
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.app.ui.LocalUkkeraTokens
import com.ukkera.pos.app.ui.Mint
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.OnMint
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.SurfaceSubtle
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.posFilterChipColors
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalApprovalPolicy
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.NoMonetaryCeiling
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.RequiredLimits
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText
import org.jetbrains.compose.resources.StringResource

/** Unsaved, explicit user selections. No automatic grants, account seed, token or native authority. */
@Composable
internal fun LocalSetupFirstAccountInputs(
    native: LocalSetupNativeView,
    headLogin: String,
    enabled: Boolean,
    prepare: (LocalSetupFirstAccountInput) -> Unit,
    currency: Currency = Currency.EGP,
) {
    val scope = remember(native.installationId) { BranchScope(native.organizationId, native.companyId, native.branchId) }
    var epoch by remember(native.installationId) { mutableStateOf("0") }
    var invalidEpoch by remember(native.installationId) { mutableStateOf(false) }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeading(posText(Res.string.pos_setup_first_employee_en, Res.string.pos_setup_first_employee_ar))
            if (invalidEpoch) {
                Notice(
                    posText(Res.string.pos_setup_enter_the_original_nonnegative_autho_en, Res.string.pos_setup_enter_the_original_nonnegative_autho_ar),
                    info = true)
            }
            LocalSetupAccountDefinitionInputs(
                scope = scope,
                actorId = native.firstActorId,
                admittedDeviceIds = setOf(native.deviceId),
                enabled = enabled,
                showStepHeader = true,
                currency = currency,
                technicalDetails = {
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_setup_installation_options_en, Res.string.pos_setup_installation_options_ar),
                        subtitle = posText(Res.string.pos_setup_branch_id_company_id_device_id_and_a_en, Res.string.pos_setup_branch_id_company_id_device_id_and_a_ar),
                        initiallyExpanded = false,
                    ) {
                        ReviewField(posText(Res.string.pos_setup_original_company_head_login_en, Res.string.pos_setup_original_company_head_login_ar), headLogin)
                        ReviewField(posText(Res.string.pos_setup_branch_id_en, Res.string.pos_setup_branch_id_ar), native.branchId.value)
                        ReviewField(posText(Res.string.pos_setup_company_id_en, Res.string.pos_setup_company_id_ar), native.companyId.value)
                        ReviewField(posText(Res.string.pos_setup_first_employee_id_en, Res.string.pos_setup_first_employee_id_ar), native.firstActorId.value)
                        ReviewField(posText(Res.string.pos_setup_only_initially_admitted_device_en, Res.string.pos_setup_only_initially_admitted_device_ar), native.deviceId.value)
                        SetupInput(
                            epoch,
                            { epoch = it; invalidEpoch = false },
                            posText(Res.string.pos_setup_original_authority_epoch_not_replace_en, Res.string.pos_setup_original_authority_epoch_not_replace_ar),
                            enabled,
                            19,
                        )
                    }
                },
            ) { account ->
                val authorityEpoch = try { Revision(epoch.toLong()) } catch (_: Exception) { invalidEpoch = true; null }
                if (authorityEpoch != null) prepare(LocalSetupFirstAccountInput(account, authorityEpoch))
            }
        }
    }
}

/** Shared complete employee definition editor. Selection data never grants native authority. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalSetupAccountDefinitionInputs(
    scope: BranchScope,
    actorId: DomainId,
    admittedDeviceIds: Set<DomainId>,
    enabled: Boolean,
    showStepHeader: Boolean = false,
    currency: Currency = Currency.EGP,
    targetChoices: List<Pair<DomainId, String>> = emptyList(),
    technicalDetails: (@Composable () -> Unit)? = null,
    prepare: (LocalAccountProvisioning) -> Unit,
) {
    var login by remember(scope, actorId) { mutableStateOf("") }
    var sessions by remember(scope, actorId) { mutableStateOf("1") }
    var accessMinutes by remember(scope, actorId) { mutableStateOf("60") }
    var workHours by remember(scope, actorId) { mutableStateOf("8") }
    var showAdvancedTiming by remember(scope, actorId) { mutableStateOf(false) }
    var freeFailures by remember(scope, actorId) { mutableStateOf("3") }
    var initialDelaySeconds by remember(scope, actorId) { mutableStateOf("1") }
    var maximumDelayMinutes by remember(scope, actorId) { mutableStateOf("15") }
    var attemptTimeoutSeconds by remember(scope, actorId) { mutableStateOf("120") }
    var approvalEnabled by remember(scope, actorId) { mutableStateOf(false) }
    var approvalMinutes by remember(scope, actorId) { mutableStateOf("5") }
    var selfApprovals by remember(scope, actorId) { mutableStateOf("") }
    var grants by remember(scope, actorId) { mutableStateOf<List<PermissionGrant>>(emptyList()) }
    var consent by remember(scope, actorId) { mutableStateOf(false) }
    var invalid by remember(scope, actorId) { mutableStateOf(false) }

    val cardPadding = PaddingValues(16.dp)

    val validLogin = remember(login) { runCatching { LocalLoginIdentifier(login.trim()) }.isSuccess }
    PosCard(padding = cardPadding) {
        NumberedCardHeading(
            stepNumber = if (showStepHeader) 1 else null,
            title = posText(Res.string.pos_setup_account_en, Res.string.pos_setup_account_ar),
            subtitle = posText(Res.string.pos_setup_enter_the_exact_branch_login_passwor_en, Res.string.pos_setup_enter_the_exact_branch_login_passwor_ar),
            completed = login.isNotBlank(),
        )
        SetupInput(login, { login = it; consent = false }, posText(Res.string.pos_setup_employee_login_79e974_en, Res.string.pos_setup_employee_login_79e974_ar), enabled, 128,
            if (login.isNotEmpty() && !validLogin) posText(Res.string.pos_setup_enter_a_valid_login_en, Res.string.pos_setup_enter_a_valid_login_ar) else null)
    }

    PosCard(padding = cardPadding) {
        NumberedCardHeading(
            stepNumber = if (showStepHeader) 2 else null,
            title = posText(Res.string.pos_setup_permissions_66165a_en, Res.string.pos_setup_permissions_66165a_ar),
            subtitle = posText(Res.string.pos_setup_select_starter_permission_sets_or_ad_en, Res.string.pos_setup_select_starter_permission_sets_or_ad_ar),
            completed = grants.isNotEmpty(),
        )
        FirstAccountPermissionPresets(scope, actorId, grants, enabled, currency) { additions ->
            grants = grants + additions.filter { addition -> grants.none { old -> old.permission == addition.permission } }
            consent = false
        }
        if (grants.isEmpty()) {
            Notice(
                posText(Res.string.pos_setup_no_grants_selected_yet_choose_at_lea_en, Res.string.pos_setup_no_grants_selected_yet_choose_at_lea_ar),
                info = true)
        }
        GrantSwitches(actorId, grants, enabled) { grants = it; consent = false }
        val resolvedTargetChoices = remember(targetChoices, actorId, admittedDeviceIds, login) {
            buildList {
                addAll(targetChoices)
                val actorLabel = login.trim().takeIf { it.isNotEmpty() } ?: actorId.value.takeLast(8)
                add(actorId to actorLabel)
                admittedDeviceIds.sortedBy { it.value }.forEach { deviceId ->
                    add(deviceId to deviceId.value.takeLast(8))
                }
            }.distinctBy { it.first }
        }
        ExpandableDetailsSection(
            title = posText(Res.string.pos_setup_add_an_individual_custom_grant_en, Res.string.pos_setup_add_an_individual_custom_grant_ar),
            subtitle = posText(Res.string.pos_setup_configure_a_single_action_ownership_en, Res.string.pos_setup_configure_a_single_action_ownership_ar),
            initiallyExpanded = false,
        ) {
            LocalSetupGrantInput(
                scope = scope,
                actor = actorId,
                enabled = enabled && grants.size < 1024,
                humanFriendlyUnits = true,
                currency = currency,
                targetChoices = resolvedTargetChoices,
            ) {
                grants = grants + it
                consent = false
            }
        }
    }

    ExpandableDetailsSection(posText(Res.string.pos_setup_sign_in_settings_en, Res.string.pos_setup_sign_in_settings_ar)) {
        SetupInput(sessions, { sessions = it; consent = false }, posText(Res.string.pos_setup_maximum_concurrent_sessions_1_16_en, Res.string.pos_setup_maximum_concurrent_sessions_1_16_ar), enabled, 2)
        SetupInput(accessMinutes, { accessMinutes = it; consent = false }, posText(Res.string.pos_setup_access_session_duration_minutes_e_g_en, Res.string.pos_setup_access_session_duration_minutes_e_g_ar), enabled, 5)
        SetupInput(workHours, { workHours = it; consent = false }, posText(Res.string.pos_setup_work_shift_duration_hours_e_g_8_at_l_en, Res.string.pos_setup_work_shift_duration_hours_e_g_8_at_l_ar), enabled, 3)
        OutlinedButton(
            onClick = { showAdvancedTiming = !showAdvancedTiming },
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.touchTarget(),
        ) {
            Text(
                if (showAdvancedTiming) posText(Res.string.pos_setup_hide_advanced_lockout_timeout_timing_en, Res.string.pos_setup_hide_advanced_lockout_timeout_timing_ar)
                else posText(Res.string.pos_setup_customize_lockout_timeout_timings_ad_en, Res.string.pos_setup_customize_lockout_timeout_timings_ad_ar),
            )
        }
        if (showAdvancedTiming) {
            SetupInput(freeFailures, { freeFailures = it; consent = false }, posText(Res.string.pos_setup_free_failed_attempts_before_lockout_en, Res.string.pos_setup_free_failed_attempts_before_lockout_ar), enabled, 1)
            SetupInput(initialDelaySeconds, { initialDelaySeconds = it; consent = false }, posText(Res.string.pos_setup_initial_lockout_delay_seconds_1_60_en, Res.string.pos_setup_initial_lockout_delay_seconds_1_60_ar), enabled, 3)
            SetupInput(maximumDelayMinutes, { maximumDelayMinutes = it; consent = false }, posText(Res.string.pos_setup_maximum_lockout_delay_minutes_1_1440_en, Res.string.pos_setup_maximum_lockout_delay_minutes_1_1440_ar), enabled, 5)
            SetupInput(attemptTimeoutSeconds, { attemptTimeoutSeconds = it; consent = false }, posText(Res.string.pos_setup_login_attempt_timeout_seconds_1_300_en, Res.string.pos_setup_login_attempt_timeout_seconds_1_300_ar), enabled, 4)
        }
        Consent(posText(Res.string.pos_setup_include_an_explicit_manager_approval_en, Res.string.pos_setup_include_an_explicit_manager_approval_ar), approvalEnabled, enabled) {
            approvalEnabled = it
            consent = false
        }
        if (approvalEnabled) {
            SetupInput(approvalMinutes, { approvalMinutes = it; consent = false }, posText(Res.string.pos_setup_manager_approval_validity_minutes_1_en, Res.string.pos_setup_manager_approval_validity_minutes_1_ar), enabled, 3)
            SetupLines(selfApprovals, { selfApprovals = it; consent = false }, posText(Res.string.pos_setup_named_self_approval_action_codes_one_en, Res.string.pos_setup_named_self_approval_action_codes_one_ar), enabled, 8192)
        }
    }

    technicalDetails?.invoke()

    PosCard(padding = cardPadding) {
        if (showStepHeader) {
            NumberedCardHeading(
                stepNumber = 3,
                title = posText(Res.string.pos_setup_review_en, Res.string.pos_setup_review_ar),
                subtitle = posText(Res.string.pos_setup_confirm_these_exact_selections_befor_en, Res.string.pos_setup_confirm_these_exact_selections_befor_ar),
                completed = consent,
            )
        }
        if (invalid) {
            Notice(
                posText(Res.string.pos_setup_check_the_complete_login_durations_t_en, Res.string.pos_setup_check_the_complete_login_durations_t_ar),
                info = true)
        }
        Consent(
            posText(Res.string.pos_setup_i_confirm_the_selected_permissions_en, Res.string.pos_setup_i_confirm_the_selected_permissions_ar),
            consent,
            enabled,
        ) { consent = it }
        PosPrimaryButton(
            text = posText(Res.string.pos_setup_review_account_en, Res.string.pos_setup_review_account_ar),
            onClick = {
                val input = try {
                    val accessMs = positiveWhole(accessMinutes) * 60_000L
                    val workMs = positiveWhole(workHours) * 3_600_000L
                    val initialMs = positiveWhole(initialDelaySeconds) * 1_000L
                    val maxDelayMs = positiveWhole(maximumDelayMinutes) * 60_000L
                    val timeoutMs = positiveWhole(attemptTimeoutSeconds) * 1_000L
                    val approval = if (approvalEnabled) {
                        LocalApprovalPolicy(positiveWhole(approvalMinutes) * 60_000L, actionCodes(selfApprovals))
                    } else null
                    val policy = ActivatedLocalPolicy(
                        scope,
                        actorId,
                        Revision(0),
                        grants,
                        LocalSessionPolicy(com.ukkera.pos.app.ui.normalizeAsciiDigits(sessions.trim()).toInt()),
                        ThrottlePolicy(com.ukkera.pos.app.ui.normalizeAsciiDigits(freeFailures.trim()).toInt(), initialMs, maxDelayMs, timeoutMs),
                        approval,
                    )
                    LocalAccountProvisioning(
                        actorId,
                        LocalLoginIdentifier(login.trim()),
                        policy,
                        LocalTokenPolicy(accessMs, workMs),
                        admittedDeviceIds,
                    )
                } catch (_: Exception) {
                    invalid = true
                    null
                }
                if (input != null) {
                    invalid = false
                    consent = false
                    prepare(input)
                }
            },
            enabled = enabled && consent && validLogin,
            modifier = Modifier.fillMaxWidth().testTag(PosTestTags.SETUP_REVIEW_FIRST_ACCOUNT_BUTTON),
        )
    }
}

private data class FirstAccountPreset(
    val titleEn: StringResource,
    val titleAr: StringResource,
    val summaryEn: StringResource,
    val summaryAr: StringResource,
    val permissions: List<Permission>,
)

private val firstAccountPresets = listOf(
    FirstAccountPreset(
        titleEn = Res.string.pos_setup_first_account_preset_cashier_title_en,
        titleAr = Res.string.pos_setup_first_account_preset_cashier_title_ar,
        summaryEn = Res.string.pos_setup_first_account_preset_cashier_summary_en,
        summaryAr = Res.string.pos_setup_first_account_preset_cashier_summary_ar,
        permissions = StarterPermissionSet.CASHIER.permissions,
    ),
    FirstAccountPreset(
        titleEn = Res.string.pos_setup_first_account_preset_inventory_title_en,
        titleAr = Res.string.pos_setup_first_account_preset_inventory_title_ar,
        summaryEn = Res.string.pos_setup_first_account_preset_inventory_summary_en,
        summaryAr = Res.string.pos_setup_first_account_preset_inventory_summary_ar,
        permissions = StarterPermissionSet.INVENTORY.permissions,
    ),
    FirstAccountPreset(
        titleEn = Res.string.pos_setup_first_account_preset_returns_title_en,
        titleAr = Res.string.pos_setup_first_account_preset_returns_title_ar,
        summaryEn = Res.string.pos_setup_first_account_preset_returns_summary_en,
        summaryAr = Res.string.pos_setup_first_account_preset_returns_summary_ar,
        permissions = StarterPermissionSet.RETURNS_REFUNDS.permissions,
    ),
    FirstAccountPreset(
        titleEn = Res.string.pos_setup_first_account_preset_manager_title_en,
        titleAr = Res.string.pos_setup_first_account_preset_manager_title_ar,
        summaryEn = Res.string.pos_setup_first_account_preset_manager_summary_en,
        summaryAr = Res.string.pos_setup_first_account_preset_manager_summary_ar,
        permissions = StarterPermissionSet.MANAGER.permissions,
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FirstAccountPermissionPresets(
    scope: BranchScope,
    actor: DomainId,
    grants: List<PermissionGrant>,
    enabled: Boolean,
    currency: Currency = Currency.EGP,
    add: (List<PermissionGrant>) -> Unit,
) {
    var selected by remember(scope, actor) { mutableStateOf<FirstAccountPreset?>(null) }
    var amount by remember(scope, actor) { mutableStateOf("") }
    var noCeiling by remember(scope, actor) { mutableStateOf(false) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        firstAccountPresets.forEach { preset ->
            val complete = preset.permissions.all { p -> grants.any { it.permission == p } }
            FilterChip(
                selected = selected === preset || complete,
                onClick = { selected = preset; amount = ""; noCeiling = false },
                enabled = enabled && !complete,
                colors = posFilterChipColors(),
                label = { Text(posText(preset.titleEn, preset.titleAr)) },
                modifier = Modifier.touchTarget(),
            )
        }
    }

    val choice = selected ?: return
    val missing = choice.permissions.filter { permission -> grants.none { it.permission == permission } }
    val monetary = missing.any { it.action.requiredLimits != RequiredLimits.NONE }
    val maximum = amount.trim().takeIf { it.isNotEmpty() }?.let { runCatching { parseMajorAmountToMinor(it, currency) }.getOrNull() }
    val limitReady = !monetary || (noCeiling && amount.isEmpty()) || (!noCeiling && maximum != null)
    val language = LocalAppLanguage.current
    val currencyLabel = language.currencyLabel(currency)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = SurfaceSubtle,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                posText(choice.titleEn, choice.titleAr),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(posText(choice.summaryEn, choice.summaryAr))
            ExpandableDetailsSection(posText(Res.string.pos_setup_included_permissions_en, Res.string.pos_setup_included_permissions_ar)) {
                choice.permissions.forEach { permission ->
                    Text(permissionLabel(permission.action))
                }
            }
            if (monetary) {
                val quickChips = if (currency == Currency.EGP) {
                    listOf(
                        "1000" to posText(Res.string.pos_setup_s_1_000_egp_en, Res.string.pos_setup_s_1_000_egp_ar),
                        "5000" to posText(Res.string.pos_setup_s_5_000_egp_en, Res.string.pos_setup_s_5_000_egp_ar),
                        "25000" to posText(Res.string.pos_setup_s_25_000_egp_en, Res.string.pos_setup_s_25_000_egp_ar),
                    )
                } else {
                    listOf("1000", "5000", "25000").map { majorText ->
                        val minor = parseMajorAmountToMinor(majorText, currency)
                        majorText to formatMoneyGrouped(Money(currency, minor), language)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickChips.forEach { (majorText, label) ->
                        FilterChip(
                            selected = !noCeiling && amount == majorText,
                            enabled = enabled,
                            onClick = { amount = majorText; noCeiling = false },
                            colors = posFilterChipColors(),
                            label = { Text(label) },
                            modifier = Modifier.touchTarget(),
                        )
                    }
                    FilterChip(
                        selected = noCeiling,
                        enabled = enabled,
                        onClick = { amount = ""; noCeiling = true },
                        colors = posFilterChipColors(),
                        label = { Text(posText(Res.string.pos_setup_no_ceiling_en, Res.string.pos_setup_no_ceiling_ar)) },
                        modifier = Modifier.touchTarget(),
                    )
                }
                val ceilingLabel = if (currency == Currency.EGP) {
                    posText(Res.string.pos_setup_ceiling_for_each_added_monetary_acti_en, Res.string.pos_setup_ceiling_for_each_added_monetary_acti_ar)
                } else {
                    posText(Res.string.pos_r2_currency_preset_ceiling_en, Res.string.pos_r2_currency_preset_ceiling_ar, currencyLabel)
                }
                val noCeilingConsentLabel = if (currency == Currency.EGP) {
                    posText(Res.string.pos_setup_explicitly_no_monetary_ceiling_for_t_en, Res.string.pos_setup_explicitly_no_monetary_ceiling_for_t_ar)
                } else {
                    posText(Res.string.pos_r2_currency_no_ceiling_preset_en, Res.string.pos_r2_currency_no_ceiling_preset_ar, currencyLabel)
                }
                SetupInput(
                    amount,
                    { amount = it; noCeiling = false },
                    ceilingLabel,
                    enabled && !noCeiling,
                    19,
                )
                Consent(
                    noCeilingConsentLabel,
                    noCeiling,
                    enabled,
                ) {
                    noCeiling = it
                    if (it) amount = ""
                }
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (!enabled || selected !== choice || !limitReady || missing.isEmpty() || grants.size + missing.size > 1024) return@OutlinedButton
                        val currentMaximum = amount.trim().takeIf { it.isNotEmpty() }?.let { runCatching { parseMajorAmountToMinor(it, currency) }.getOrNull() }
                        if (monetary && (if (noCeiling) amount.isNotEmpty() else currentMaximum == null)) return@OutlinedButton
                        val additions = buildStarterPermissionGrants(
                            scope = scope,
                            actor = actor,
                            permissions = missing,
                            maximumMinor = if (noCeiling) null else currentMaximum,
                            noCeiling = noCeiling,
                            currency = currency,
                        )
                        add(additions)
                        selected = null
                        amount = ""
                        noCeiling = false
                    },
                    enabled = enabled && limitReady && missing.isNotEmpty() && grants.size + missing.size <= 1024,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    val countText = grantCountLabel(missing.size, language)
                    Text(posText(Res.string.pos_setup_add_to_the_review_en, Res.string.pos_setup_add_to_the_review_ar, countText))
                }
                OutlinedButton(
                    onClick = { selected = null; amount = ""; noCeiling = false },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar))
                }
            }
        }
    }
}

@Composable
private fun NumberedCardHeading(
    stepNumber: Int?,
    title: String,
    subtitle: String? = null,
    completed: Boolean = false,
) {
    if (stepNumber == null) {
        CardHeading(title, subtitle)
        return
    }
    val language = LocalAppLanguage.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            color = if (completed) PrimaryEmerald else Mint,
            shape = CircleShape,
            border = if (completed) null else BorderStroke(1.dp, BrandContainerBorder),
            modifier = Modifier.padding(top = 2.dp).size(26.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (completed) {
                    PosIcon(Glyph.CHECK, tint = LocalUkkeraTokens.current.brand.actionOn, modifier = Modifier.size(14.dp))
                } else {
                    Text(
                        language.digits(stepNumber.toString()),
                        style = MaterialTheme.typography.labelMedium,
                        color = OnMint,
                    )
                }
            }
        }
        CardHeading(title, subtitle, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun grantCountLabel(count: Int, language: AppLanguage): String = when {
    count == 1 -> posText(Res.string.pos_setup_grant_count_one_en, Res.string.pos_setup_grant_count_one_ar)
    count == 2 -> posText(Res.string.pos_setup_grant_count_two_en, Res.string.pos_setup_grant_count_two_ar)
    count % 100 in 3..10 -> posText(
        Res.string.pos_setup_grant_count_few_en,
        Res.string.pos_setup_grant_count_few_ar,
        count.toString(),
        language.digits(count.toString()),
    )
    else -> posText(
        Res.string.pos_setup_grant_count_other_en,
        Res.string.pos_setup_grant_count_other_ar,
        count.toString(),
        language.digits(count.toString()),
    )
}

private fun positiveWhole(text: String): Long {
    val trimmed = com.ukkera.pos.app.ui.normalizeAsciiDigits(text.trim())
    require(trimmed.isNotEmpty() && trimmed.all { it in '0'..'9' })
    return trimmed.toLong().also { require(it > 0L) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun LocalSetupGrantInput(
    scope: BranchScope,
    actor: DomainId,
    enabled: Boolean,
    humanFriendlyUnits: Boolean = false,
    currency: Currency = Currency.EGP,
    targetChoices: List<Pair<DomainId, String>> = emptyList(),
    add: (PermissionGrant) -> Unit,
) {
    var action by remember { mutableStateOf(SecurityAction.ORDER_CREATE) }
    var verb by remember { mutableStateOf(PermissionVerb.PERFORM) }
    var effect by remember { mutableStateOf(GrantEffect.ALLOW) }
    var ownerAccess by remember { mutableStateOf(OwnerAccess.OWN_ONLY) }
    var companyScope by remember { mutableStateOf(false) }
    var named by remember { mutableStateOf(true) }
    var targets by remember { mutableStateOf("") }
    var limits by remember { mutableStateOf(SetupLimitsDraft()) }
    var hasCeiling by remember { mutableStateOf(false) }
    var ceiling by remember { mutableStateOf(SetupLimitsDraft()) }
    var invalid by remember { mutableStateOf(false) }
    val selectedTargets = remember(targets) {
        targets.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeading(posText(Res.string.pos_setup_add_one_complete_grant_en, Res.string.pos_setup_add_one_complete_grant_ar))
        SetupEnumPicker(posText(Res.string.pos_setup_action_code_en, Res.string.pos_setup_action_code_ar), action, firstAccountActions, enabled, humanFriendlyLabels = humanFriendlyUnits) { action = it }
        SetupEnumPicker(posText(Res.string.pos_setup_verb_en, Res.string.pos_setup_verb_ar), verb, PermissionVerb.entries, enabled, humanFriendlyLabels = humanFriendlyUnits) { verb = it }
        SetupEnumPicker(posText(Res.string.pos_setup_effect_en, Res.string.pos_setup_effect_ar), effect, GrantEffect.entries, enabled, humanFriendlyLabels = humanFriendlyUnits) { effect = it }
        SetupEnumPicker(posText(Res.string.pos_setup_owner_access_en, Res.string.pos_setup_owner_access_ar), ownerAccess, OwnerAccess.entries, enabled, humanFriendlyLabels = humanFriendlyUnits) { ownerAccess = it }
        Consent(posText(Res.string.pos_setup_company_scope_instead_of_only_this_b_en, Res.string.pos_setup_company_scope_instead_of_only_this_b_ar), companyScope, enabled) { companyScope = it }
        Consent(posText(Res.string.pos_setup_explicitly_name_only_this_employee_en, Res.string.pos_setup_explicitly_name_only_this_employee_ar), named, enabled) { named = it }
        if (targetChoices.isNotEmpty()) {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                targetChoices.forEach { (id, label) ->
                    val active = id.value in selectedTargets
                    com.ukkera.pos.app.ui.PosChip(
                        selected = active,
                        enabled = enabled,
                        onClick = {
                            val next = if (active) selectedTargets - id.value else selectedTargets + id.value
                            targets = next.sorted().joinToString("\n")
                        },
                        label = label,
                    )
                }
            }
        }
        SetupLines(targets, { targets = it }, posText(Res.string.pos_setup_exact_target_uuids_one_per_line_empt_en, Res.string.pos_setup_exact_target_uuids_one_per_line_empt_ar), enabled, 9472)
        LimitsInputs(limits, enabled, humanFriendlyUnits, currency) { limits = it }
        Consent(posText(Res.string.pos_setup_also_impose_a_delegation_ceiling_en, Res.string.pos_setup_also_impose_a_delegation_ceiling_ar), hasCeiling, enabled) { hasCeiling = it }
        if (hasCeiling) LimitsInputs(ceiling, enabled, humanFriendlyUnits, currency) { ceiling = it }
        if (invalid) Notice(posText(Res.string.pos_setup_check_the_grant_an_allowed_monetary_en, Res.string.pos_setup_check_the_grant_an_allowed_monetary_ar), info = true)
        OutlinedButton(onClick = {
            val grant = try {
                val completeLimits = limits.value(humanFriendlyUnits, currency)
                val completeCeiling = if (hasCeiling) ceiling.value(humanFriendlyUnits, currency) else null
                if (effect == GrantEffect.ALLOW) {
                    requireUsefulLimits(action, completeLimits)
                    completeCeiling?.let { requireUsefulLimits(action, it) }
                }
                PermissionGrant(Permission(action, verb), if (companyScope) scope.company() else scope, effect,
                    completeLimits, ownerAccess, if (named) actor else null, targetIds(targets), completeCeiling)
            } catch (_: Exception) { invalid = true; null }
            if (grant != null) { invalid = false; add(grant) }
        }, enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) {
            Text(posText(Res.string.pos_setup_add_this_grant_to_the_review_en, Res.string.pos_setup_add_this_grant_to_the_review_ar))
        }
    }
}

internal data class SetupLimitsDraft(val amount: String = "", val percentage: String = "", val unlimited: Boolean = false) {
    fun value(humanFriendlyUnits: Boolean = false, currency: Currency = Currency.EGP): PermissionLimits {
        require(!unlimited || amount.isEmpty())
        val money = amount.trim().takeIf { it.isNotEmpty() }?.let { raw ->
            val minor = if (humanFriendlyUnits) {
                parseMajorAmountToMinor(raw, currency)
            } else {
                com.ukkera.pos.app.ui.normalizeAsciiDigits(raw).toLong()
            }
            Money(currency, minor)
        }
        val bps = percentage.trim().takeIf { it.isNotEmpty() }?.let { raw ->
            if (humanFriendlyUnits) {
                parsePercentToBasisPoints(raw)
            } else {
                com.ukkera.pos.app.ui.normalizeAsciiDigits(raw).toInt()
            }
        }
        return PermissionLimits(money, bps, if (unlimited) NoMonetaryCeiling(currency) else null)
    }
}

internal fun parseMajorAmountToMinor(text: String, currency: Currency = Currency.EGP): Long {
    val trimmed = com.ukkera.pos.app.ui.normalizeNumericInput(text)
    require(trimmed.isNotEmpty() && !trimmed.startsWith("-"))
    val scale = currency.fractionDigits
    val minor = ExactDecimal.parse(trimmed, scale).toScaledLongExact(scale)
    require(minor >= 0L)
    return minor
}

internal fun parseEgpMajorToMinor(text: String): Long = parseMajorAmountToMinor(text, Currency.EGP)

private fun parsePercentToBasisPoints(text: String): Int {
    val trimmed = com.ukkera.pos.app.ui.normalizeNumericInput(text).removeSuffix("%").removeSuffix("٪").trim()
    require(trimmed.isNotEmpty() && !trimmed.startsWith("-"))
    val bps = ExactDecimal.parse(trimmed, 2).toScaledLongExact(2)
    require(bps in 0L..10_000L)
    return bps.toInt()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LimitsInputs(
    value: SetupLimitsDraft,
    enabled: Boolean,
    humanFriendlyUnits: Boolean,
    currency: Currency = Currency.EGP,
    change: (SetupLimitsDraft) -> Unit,
) {
    val language = LocalAppLanguage.current
    val currencyLabel = language.currencyLabel(currency)
    val noCeilingLabel = if (currency == Currency.EGP) {
        posText(Res.string.pos_setup_explicitly_no_monetary_ceiling_in_eg_en, Res.string.pos_setup_explicitly_no_monetary_ceiling_in_eg_ar)
    } else {
        posText(Res.string.pos_r2_currency_no_ceiling_only_en, Res.string.pos_r2_currency_no_ceiling_only_ar, currencyLabel)
    }
    if (humanFriendlyUnits) {
        val quickChips = if (currency == Currency.EGP) {
            listOf(
                "1000" to posText(Res.string.pos_setup_s_1_000_egp_en, Res.string.pos_setup_s_1_000_egp_ar),
                "5000" to posText(Res.string.pos_setup_s_5_000_egp_en, Res.string.pos_setup_s_5_000_egp_ar),
                "25000" to posText(Res.string.pos_setup_s_25_000_egp_en, Res.string.pos_setup_s_25_000_egp_ar),
            )
        } else {
            listOf("1000", "5000", "25000").map { majorText ->
                val minor = parseMajorAmountToMinor(majorText, currency)
                majorText to formatMoneyGrouped(Money(currency, minor), language)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            quickChips.forEach { (majorText, label) ->
                FilterChip(
                    selected = !value.unlimited && value.amount == majorText,
                    enabled = enabled,
                    onClick = { change(value.copy(amount = majorText, unlimited = false)) },
                    label = { Text(label) },
                    modifier = Modifier.touchTarget(),
                )
            }
            FilterChip(
                selected = value.unlimited,
                enabled = enabled,
                onClick = { change(value.copy(amount = "", unlimited = true)) },
                label = { Text(posText(Res.string.pos_setup_no_ceiling_en, Res.string.pos_setup_no_ceiling_ar)) },
                modifier = Modifier.touchTarget(),
            )
        }
        val maxAmountLabel = if (currency == Currency.EGP) {
            posText(Res.string.pos_setup_maximum_amount_in_egp_e_g_5000_or_25_en, Res.string.pos_setup_maximum_amount_in_egp_e_g_5000_or_25_ar)
        } else {
            posText(Res.string.pos_r2_currency_max_amount_major_en, Res.string.pos_r2_currency_max_amount_major_ar, currencyLabel)
        }
        SetupInput(value.amount, { change(value.copy(amount = it, unlimited = false)) }, maxAmountLabel, enabled && !value.unlimited, 19)
        SetupInput(value.percentage, { change(value.copy(percentage = it)) }, posText(Res.string.pos_setup_maximum_percentage_0_100_e_g_15_en, Res.string.pos_setup_maximum_percentage_0_100_e_g_15_ar), enabled, 6)
        Consent(noCeilingLabel, value.unlimited, enabled) {
            change(value.copy(unlimited = it, amount = if (it) "" else value.amount))
        }
    } else {
        val maxMinorLabel = if (currency == Currency.EGP) {
            posText(Res.string.pos_setup_maximum_egp_amount_in_piastres_integ_en, Res.string.pos_setup_maximum_egp_amount_in_piastres_integ_ar)
        } else {
            posText(Res.string.pos_r2_currency_max_amount_minor_en, Res.string.pos_r2_currency_max_amount_minor_ar, currencyLabel)
        }
        SetupInput(value.amount, { change(value.copy(amount = it)) }, maxMinorLabel, enabled, 19)
        SetupInput(value.percentage, { change(value.copy(percentage = it)) }, posText(Res.string.pos_setup_maximum_percentage_in_basis_points_0_en, Res.string.pos_setup_maximum_percentage_in_basis_points_0_ar), enabled, 5)
        Consent(noCeilingLabel, value.unlimited, enabled) {
            change(value.copy(unlimited = it))
        }
    }
}

private fun requireUsefulLimits(action: SecurityAction, limits: PermissionLimits) {
    if (action.requiredLimits != RequiredLimits.NONE)
        require(limits.maximumAmount != null || limits.noMonetaryCeiling != null)
    if (action.requiredLimits == RequiredLimits.AMOUNT_AND_PERCENTAGE) require(limits.maximumPercentageBasisPoints != null)
}

private fun targetIds(text: String): Set<DomainId>? {
    if (text.isEmpty()) return null
    val lines = text.split('\n')
    require(lines.size in 1..256 && lines.distinct().size == lines.size)
    return lines.map { require(firstAccountUuid.matches(it)); DomainId(it) }.toSet()
}

internal fun actionCodes(text: String): Set<SecurityAction> {
    if (text.isEmpty()) return emptySet()
    val actions = text.split('\n').map(SecurityAction::valueOf)
    require(actions.distinct().size == actions.size && actions.all { it in firstAccountActions })
    return actions.toSet()
}

@Composable
internal fun SetupLines(value: String, change: (String) -> Unit, label: String, enabled: Boolean, maximum: Int) {
    OutlinedTextField(value, { if (it.length <= maximum) change(it) }, label = { Text(label) },
        enabled = enabled, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun <T : Enum<T>> setupEnumDisplayLabel(value: T): String = when (value) {
    is SecurityAction -> humanSecurityActionLabel(value, PermissionVerb.PERFORM)
    is PermissionVerb -> when (value) {
        PermissionVerb.PERFORM -> posText(Res.string.pos_w19_stp_verb_perform_en, Res.string.pos_w19_stp_verb_perform_ar)
        PermissionVerb.REQUEST -> posText(Res.string.pos_w19_stp_verb_request_en, Res.string.pos_w19_stp_verb_request_ar)
        PermissionVerb.APPROVE -> posText(Res.string.pos_w19_stp_verb_approve_en, Res.string.pos_w19_stp_verb_approve_ar)
        PermissionVerb.ADMINISTER -> posText(Res.string.pos_w19_stp_verb_administer_en, Res.string.pos_w19_stp_verb_administer_ar)
        PermissionVerb.EXPORT -> posText(Res.string.pos_w19_stp_verb_export_en, Res.string.pos_w19_stp_verb_export_ar)
    }
    is GrantEffect -> humanGrantEffectLabel(value)
    is OwnerAccess -> humanOwnerAccessLabel(value)
    else -> value.name.split('_').joinToString(" ") { part ->
        part.lowercase().replaceFirstChar { it.uppercaseChar() }
    }
}

@Composable
private fun <T : Enum<T>> SetupEnumPicker(
    label: String,
    selected: T,
    options: List<T>,
    enabled: Boolean,
    humanFriendlyLabels: Boolean = true,
    select: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = if (humanFriendlyLabels) setupEnumDisplayLabel(selected) else selected.name
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) {
            Text("$label: $selectedLabel")
        }
        DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            options.forEach { option ->
                val optionLabel = if (humanFriendlyLabels) setupEnumDisplayLabel(option) else option.name
                DropdownMenuItem(
                    text = { Text(optionLabel) },
                    onClick = { select(option); expanded = false },
                )
            }
        }
    }
}

/** Secret strings exist only in this visible Compose form, never saved state or the review DTO. */
@Composable
internal fun FirstAccountSubmission(review: LocalSetupDefinitionReview, enabled: Boolean,
    submit: (DomainId, CharArray, CharArray) -> Unit) {
    var head by remember(review.reviewId) { mutableStateOf("") }
    var password by remember(review.reviewId) { mutableStateOf("") }
    var confirmation by remember(review.reviewId) { mutableStateOf("") }
    var consent by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId, enabled) { onDispose { head = ""; password = ""; confirmation = ""; consent = false } }
    SectionHeading(posText(Res.string.pos_setup_confirm_store_setup_en, Res.string.pos_setup_confirm_store_setup_ar))
    SetupSecret(head, { head = it; consent = false }, posText(Res.string.pos_admin_company_head_password_en, Res.string.pos_admin_company_head_password_ar),
        enabled, error = passwordError(head))
    SetupSecret(password, { password = it; consent = false }, posText(Res.string.pos_setup_employee_password_en, Res.string.pos_setup_employee_password_ar),
        enabled, error = passwordError(password, 4))
    SetupSecret(confirmation, { confirmation = it; consent = false }, posText(Res.string.pos_setup_confirm_employee_password_en, Res.string.pos_setup_confirm_employee_password_ar),
        enabled, error = if (confirmation.isNotEmpty() && confirmation != password)
            posText(Res.string.pos_setup_passwords_must_match_en, Res.string.pos_setup_passwords_must_match_ar) else null)
    Consent(posText(Res.string.pos_setup_approve_these_permissions_set_up_the_en, Res.string.pos_setup_approve_these_permissions_set_up_the_ar), consent, enabled) { consent = it }
    Button(onClick = {
        val ownedHead = head.toCharArray()
        var ownedPassword: CharArray? = null
        try {
            val employee = password.toCharArray().also { ownedPassword = it }
            head = ""; password = ""; confirmation = ""; consent = false
            submit(review.reviewId, ownedHead, employee)
        } finally { ownedHead.fill('\u0000'); ownedPassword?.fill('\u0000') }
    }, enabled = enabled && consent && head.length in 12..256 && password.length in 4..256 && password == confirmation,
        modifier = Modifier.fillMaxWidth().touchTarget()) {
        Text(posText(Res.string.pos_setup_set_up_store_en, Res.string.pos_setup_set_up_store_ar))
    }
}

private val firstAccountUuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
// Mirrors the existing local-human realm boundary; this list is only form selection, never authorization.
private val firstAccountActions = SecurityAction.entries.filterNot { it in setOf(
    SecurityAction.COMPANY_STRUCTURE, SecurityAction.COMPANY_PEOPLE, SecurityAction.COMPANY_CATALOG,
    SecurityAction.COMPANY_POLICY, SecurityAction.COMPANY_REPORT, SecurityAction.DEVICE_STATUS,
    SecurityAction.MASTER_COMMIT, SecurityAction.CENTRAL_INGESTION,
) }
