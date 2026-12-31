package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosChip
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalApprovalPolicy
import com.ukkera.pos.security.LocalEmployeeCreationConfigurationV1
import com.ukkera.pos.security.LocalEmployeeCreationAuthenticationProfileV1
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Unsaved complete replacement selections. No current directory or inherited grants are inferred. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalSetupEmployeePolicyInputs(
    review: LocalSetupEmployeePolicyView,
    enabled: Boolean,
    prepare: (DomainId, ActivatedLocalPolicy) -> Unit,
    currency: Currency = Currency.EGP,
    employeeChoices: List<Pair<DomainId, String>> = emptyList(),
    targetChoices: List<Pair<DomainId, String>> = employeeChoices,
    initialHumanFriendlyUnits: Boolean = false,
) {
    var actorText by remember(review.reviewId) { mutableStateOf(review.suggestedTarget?.actorId?.value.orEmpty()) }
    var predecessorText by remember(review.reviewId) {
        mutableStateOf(review.suggestedTarget?.expectedPolicyRevision?.value?.toString().orEmpty())
    }
    val actor = actorText.takeIf { policyTargetUuid.matches(it) }?.let(::DomainId)
    val predecessor = predecessorText.takeIf { it.isNotEmpty() && it.all { char -> char in '0'..'9' } }
        ?.toLongOrNull()?.takeIf { it < Long.MAX_VALUE }
    if (employeeChoices.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            employeeChoices.forEach { (id, label) ->
                PosChip(
                    selected = actorText == id.value,
                    enabled = enabled,
                    onClick = { actorText = id.value },
                    label = label,
                )
            }
        }
    }
    SetupInput(actorText, { actorText = it }, posText(Res.string.pos_setup_exact_existing_employee_uuid_en, Res.string.pos_setup_exact_existing_employee_uuid_ar), enabled, 36,
        if (actorText.isNotEmpty() && actor == null) posText(Res.string.pos_setup_check_the_employee_id_en, Res.string.pos_setup_check_the_employee_id_ar) else null)
    SetupInput(predecessorText, { predecessorText = it }, posText(Res.string.pos_setup_expected_existing_policy_revision_en, Res.string.pos_setup_expected_existing_policy_revision_ar), enabled, 19,
        if (predecessorText.isNotEmpty() && predecessor == null) posText(Res.string.pos_setup_check_the_version_number_en, Res.string.pos_setup_check_the_version_number_ar) else null,
        keyboardType = KeyboardType.Number)
    if (actor == null || predecessor == null) return
    val successor = Revision(predecessor).next()
    ReviewField(posText(Res.string.pos_setup_expected_predecessor_revision_en, Res.string.pos_setup_expected_predecessor_revision_ar), predecessor.toString())
    ReviewField(posText(Res.string.pos_setup_requested_replacement_revision_en, Res.string.pos_setup_requested_replacement_revision_ar), successor.value.toString())
    key(review.reviewId, actor, successor) {
        EmployeePolicySelections(
            scope = review.scope,
            actor = actor,
            revision = successor,
            enabled = enabled,
            currency = currency,
            employeeChoices = employeeChoices,
            targetChoices = targetChoices,
            initialHumanFriendlyUnits = initialHumanFriendlyUnits,
        ) { prepare(review.reviewId, it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmployeePolicySelections(
    scope: BranchScope,
    actor: DomainId,
    revision: Revision,
    enabled: Boolean,
    currency: Currency = Currency.EGP,
    employeeChoices: List<Pair<DomainId, String>> = emptyList(),
    targetChoices: List<Pair<DomainId, String>> = emptyList(),
    initialHumanFriendlyUnits: Boolean = false,
    prepare: (ActivatedLocalPolicy) -> Unit,
) {
    var grants by remember { mutableStateOf<List<PermissionGrant>>(emptyList()) }
    var creationProfiles by remember { mutableStateOf<List<LocalEmployeeCreationAuthenticationProfileV1>>(emptyList()) }
    var useHumanUnits by remember(initialHumanFriendlyUnits) { mutableStateOf(initialHumanFriendlyUnits) }
    var sessions by remember { mutableStateOf("1") }
    var freeFailures by remember { mutableStateOf("3") }
    var initialDelay by remember { mutableStateOf("1000") }
    var maximumDelay by remember { mutableStateOf("900000") }
    var attemptTimeout by remember { mutableStateOf("120000") }
    var approvalEnabled by remember { mutableStateOf(false) }
    var approvalMillis by remember { mutableStateOf("") }
    var selfApprovals by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }

    SectionHeading(posText(Res.string.pos_setup_permissions_en, Res.string.pos_setup_permissions_ar),
        posText(Res.string.pos_setup_this_replaces_all_current_permission_en, Res.string.pos_setup_this_replaces_all_current_permission_ar))
    LocalSetupPermissionSets(scope, actor, grants, enabled, currency = currency) { grants = grants + it; consent = false }
    GrantSwitches(actor, grants, enabled) { grants = it; consent = false }
    SectionHeading(posText(Res.string.pos_setup_custom_permission_en, Res.string.pos_setup_custom_permission_ar))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PosChip(
            selected = useHumanUnits,
            enabled = enabled,
            onClick = { useHumanUnits = true },
            label = posText(Res.string.pos_w12_b1_units_standard_en, Res.string.pos_w12_b1_units_standard_ar),
        )
        PosChip(
            selected = !useHumanUnits,
            enabled = enabled,
            onClick = { useHumanUnits = false },
            label = posText(Res.string.pos_w12_b1_units_minor_en, Res.string.pos_w12_b1_units_minor_ar),
        )
    }
    LocalSetupGrantInput(
        scope = scope,
        actor = actor,
        enabled = enabled && grants.size < 1024,
        humanFriendlyUnits = useHumanUnits,
        currency = currency,
        targetChoices = targetChoices,
    ) { grants = grants + it; consent = false }
    ReviewField(posText(Res.string.pos_admin_complete_grant_count_en, Res.string.pos_admin_complete_grant_count_ar), grants.size.toString())
    if (grants.isEmpty()) Notice(posText(Res.string.pos_setup_the_replacement_contains_no_grants_a_en, Res.string.pos_setup_the_replacement_contains_no_grants_a_ar), info = true)

    SectionHeading(posText(Res.string.pos_setup_complete_session_and_authentication_en, Res.string.pos_setup_complete_session_and_authentication_ar))
    SetupInput(sessions, { sessions = it; consent = false }, posText(Res.string.pos_setup_maximum_concurrent_sessions_1_16_en, Res.string.pos_setup_maximum_concurrent_sessions_1_16_ar), enabled, 2, keyboardType = KeyboardType.Number)
    SetupInput(freeFailures, { freeFailures = it; consent = false }, posText(Res.string.pos_setup_free_failed_attempts_0_5_en, Res.string.pos_setup_free_failed_attempts_0_5_ar), enabled, 1, keyboardType = KeyboardType.Number)
    SetupInput(initialDelay, { initialDelay = it; consent = false }, posText(Res.string.pos_setup_initial_delay_in_ms_1000_60000_en, Res.string.pos_setup_initial_delay_in_ms_1000_60000_ar), enabled, 19, keyboardType = KeyboardType.Number)
    SetupInput(maximumDelay, { maximumDelay = it; consent = false }, posText(Res.string.pos_setup_maximum_delay_in_ms_initial_delay_86_en, Res.string.pos_setup_maximum_delay_in_ms_initial_delay_86_ar), enabled, 19, keyboardType = KeyboardType.Number)
    SetupInput(attemptTimeout, { attemptTimeout = it; consent = false }, posText(Res.string.pos_setup_attempt_timeout_in_ms_1000_300000_en, Res.string.pos_setup_attempt_timeout_in_ms_1000_300000_ar), enabled, 19, keyboardType = KeyboardType.Number)
    Consent(posText(Res.string.pos_setup_include_an_explicit_manager_approval_en, Res.string.pos_setup_include_an_explicit_manager_approval_ar), approvalEnabled, enabled) {
        approvalEnabled = it; consent = false
        if (!it) { approvalMillis = ""; selfApprovals = "" }
        else if (approvalMillis.isBlank()) { approvalMillis = "300000" }
    }
    if (approvalEnabled) {
        SetupInput(approvalMillis, { approvalMillis = it; consent = false }, posText(Res.string.pos_setup_approval_lifetime_in_ms_1_600000_en, Res.string.pos_setup_approval_lifetime_in_ms_1_600000_ar), enabled, 19, keyboardType = KeyboardType.Number)
        SetupLines(selfApprovals, { selfApprovals = it; consent = false }, posText(Res.string.pos_setup_exact_self_approval_action_codes_one_en, Res.string.pos_setup_exact_self_approval_action_codes_one_ar), enabled, 8192)
    } else ReviewField(posText(Res.string.pos_setup_manager_approval_policy_en, Res.string.pos_setup_manager_approval_policy_ar), posText(Res.string.pos_setup_absent_none_inherited_en, Res.string.pos_setup_absent_none_inherited_ar), code = false)
    LocalSetupEmployeeCreationConfigurationInputs(creationProfiles, enabled,
        changed = { creationProfiles = it; consent = false }, editing = { consent = false }, employeeChoices = employeeChoices)
    if (invalid) Notice(posText(Res.string.pos_setup_enter_every_session_throttle_and_app_en, Res.string.pos_setup_enter_every_session_throttle_and_app_ar), info = true)
    Consent(posText(Res.string.pos_setup_prepare_exactly_this_complete_replac_en, Res.string.pos_setup_prepare_exactly_this_complete_replac_ar), consent, enabled) { consent = it }
    Button(onClick = {
        val policy = try {
            val approval = if (approvalEnabled) LocalApprovalPolicy(policyUnsigned(approvalMillis), actionCodes(selfApprovals)) else null
            ActivatedLocalPolicy(scope, actor, revision, grants, LocalSessionPolicy(policyUnsigned(sessions).toInt()),
                ThrottlePolicy(policyUnsigned(freeFailures).toInt(), policyUnsigned(initialDelay), policyUnsigned(maximumDelay),
                    policyUnsigned(attemptTimeout)), approval,
                creationProfiles.takeIf { it.isNotEmpty() }?.let(LocalEmployeeCreationConfigurationV1::capture))
        } catch (_: Exception) { invalid = true; null }
        if (policy != null) { consent = false; invalid = false; prepare(policy) }
    }, enabled = enabled && consent, modifier = Modifier.fillMaxWidth().touchTarget()) {
        Text(posText(Res.string.pos_setup_prepare_and_review_this_complete_rep_en, Res.string.pos_setup_prepare_and_review_this_complete_rep_ar))
    }
}

private fun policyUnsigned(value: String): Long {
    val normalized = com.ukkera.pos.app.ui.normalizeAsciiDigits(value.trim())
    require(normalized.isNotEmpty() && normalized.all { it in '0'..'9' })
    return normalized.toLong()
}

private val policyTargetUuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
