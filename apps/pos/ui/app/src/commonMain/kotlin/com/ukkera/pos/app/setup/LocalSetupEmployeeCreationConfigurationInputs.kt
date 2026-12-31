package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosChip
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.CreationAuthenticationProfileDetails
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.LocalApprovalPolicy
import com.ukkera.pos.security.LocalEmployeeCreationAuthenticationProfileV1
import com.ukkera.pos.security.LocalEmployeeCreationConfigurationV1
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Unsaved choices for the COMPLETE replacement. No inherited profiles, role grants or permit. */
@Composable
internal fun LocalSetupEmployeeCreationConfigurationInputs(
    profiles: List<LocalEmployeeCreationAuthenticationProfileV1>, enabled: Boolean,
    changed: (List<LocalEmployeeCreationAuthenticationProfileV1>) -> Unit,
    editing: () -> Unit,
    employeeChoices: List<Pair<DomainId, String>> = emptyList(),
) {
    SectionHeading(posText(Res.string.pos_setup_authentication_choices_for_delegated_en, Res.string.pos_setup_authentication_choices_for_delegated_ar))
    Notice(posText(Res.string.pos_setup_only_the_complete_choices_added_here_en, Res.string.pos_setup_only_the_complete_choices_added_here_ar))
    ReviewField(posText(Res.string.pos_setup_added_choices_en, Res.string.pos_setup_added_choices_ar), profiles.size.toString())
    profiles.forEachIndexed { index, profile ->
        key(profile) {
            CreationAuthenticationProfileDetails(index, profile)
            OutlinedButton(onClick = { changed(profiles.filterIndexed { at, _ -> at != index }) },
                enabled = enabled, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_setup_remove_creation_choice_en, Res.string.pos_setup_remove_creation_choice_ar) + " ${index + 1}")
            }
        }
    }
    if (profiles.isEmpty()) Notice(posText(Res.string.pos_setup_no_authentication_configuration_is_d_en, Res.string.pos_setup_no_authentication_configuration_is_d_ar))
    var adding by remember { mutableStateOf(false) }
    Consent(posText(Res.string.pos_setup_add_an_explicit_complete_authenticat_en, Res.string.pos_setup_add_an_explicit_complete_authenticat_ar), adding,
        enabled && profiles.size < LocalEmployeeCreationConfigurationV1.MAXIMUM_PROFILES) { adding = it; editing() }
    if (adding) CreationAuthenticationChoiceInput(enabled, editing, employeeChoices) { profile ->
        // Canonical capture enforces catalogue size and rejects exact duplicate profiles.
        val proposed = profiles + profile
        LocalEmployeeCreationConfigurationV1.capture(proposed)
        changed(proposed)
        adding = false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreationAuthenticationChoiceInput(
    enabled: Boolean,
    editing: () -> Unit,
    employeeChoices: List<Pair<DomainId, String>> = emptyList(),
    add: (LocalEmployeeCreationAuthenticationProfileV1) -> Unit,
) {
    var recipient by remember { mutableStateOf("") }
    var sessions by remember { mutableStateOf("") }
    var freeFailures by remember { mutableStateOf("") }
    var initialDelay by remember { mutableStateOf("") }
    var maximumDelay by remember { mutableStateOf("") }
    var attemptTimeout by remember { mutableStateOf("") }
    var accessLifetime by remember { mutableStateOf("") }
    var workLifetime by remember { mutableStateOf("") }
    var approvalEnabled by remember { mutableStateOf(false) }
    var approvalLifetime by remember { mutableStateOf("") }
    var selfApprovals by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PosChip(
            selected = recipient.isBlank(),
            enabled = enabled,
            onClick = { recipient = ""; editing() },
            label = posText(Res.string.pos_setup_any_permitted_employee_en, Res.string.pos_setup_any_permitted_employee_ar),
        )
        employeeChoices.forEach { (id, label) ->
            PosChip(
                selected = recipient == id.value,
                enabled = enabled,
                onClick = { recipient = id.value; editing() },
                label = label,
            )
        }
        PosChip(
            selected = false,
            enabled = enabled,
            onClick = {
                sessions = "2"
                freeFailures = "3"
                initialDelay = "1000"
                maximumDelay = "30000"
                attemptTimeout = "30000"
                accessLifetime = "3600000"
                workLifetime = "28800000"
                editing()
            },
            label = posText(Res.string.pos_setup_use_standard_retail_defaults_en, Res.string.pos_setup_use_standard_retail_defaults_ar),
        )
    }
    SetupInput(recipient, { recipient = it; editing() }, posText(Res.string.pos_setup_named_recipient_uuid_empty_allows_re_en, Res.string.pos_setup_named_recipient_uuid_empty_allows_re_ar), enabled, 36)
    SetupInput(sessions, { sessions = it; editing() }, posText(Res.string.pos_setup_maximum_concurrent_sessions_1_16_en, Res.string.pos_setup_maximum_concurrent_sessions_1_16_ar), enabled, 2)
    SetupInput(freeFailures, { freeFailures = it; editing() }, posText(Res.string.pos_setup_free_failed_attempts_0_5_en, Res.string.pos_setup_free_failed_attempts_0_5_ar), enabled, 1)
    ExpandableDetailsSection(
        title = posText(Res.string.pos_setup_sign_in_timing_limits_title_en, Res.string.pos_setup_sign_in_timing_limits_title_ar),
        subtitle = posText(Res.string.pos_setup_sign_in_timing_limits_subtitle_en, Res.string.pos_setup_sign_in_timing_limits_subtitle_ar),
        initiallyExpanded = true,
    ) {
        SetupInput(initialDelay, { initialDelay = it; editing() }, posText(Res.string.pos_setup_initial_delay_in_ms_1000_60000_en, Res.string.pos_setup_initial_delay_in_ms_1000_60000_ar), enabled, 19)
        SetupInput(maximumDelay, { maximumDelay = it; editing() }, posText(Res.string.pos_setup_maximum_delay_in_ms_initial_delay_86_en, Res.string.pos_setup_maximum_delay_in_ms_initial_delay_86_ar), enabled, 19)
        SetupInput(attemptTimeout, { attemptTimeout = it; editing() }, posText(Res.string.pos_setup_attempt_timeout_in_ms_1000_300000_en, Res.string.pos_setup_attempt_timeout_in_ms_1000_300000_ar), enabled, 19)
        SetupInput(accessLifetime, { accessLifetime = it; editing() }, posText(Res.string.pos_setup_access_lifetime_in_ms_en, Res.string.pos_setup_access_lifetime_in_ms_ar), enabled, 19)
        SetupInput(workLifetime, { workLifetime = it; editing() }, posText(Res.string.pos_setup_work_lifetime_in_ms_at_least_access_en, Res.string.pos_setup_work_lifetime_in_ms_at_least_access_ar), enabled, 19)
    }
    Consent(posText(Res.string.pos_setup_include_an_explicit_manager_approval_en, Res.string.pos_setup_include_an_explicit_manager_approval_ar), approvalEnabled, enabled) {
        approvalEnabled = it; editing()
        if (!it) { approvalLifetime = ""; selfApprovals = "" }
    }
    if (approvalEnabled) {
        SetupInput(approvalLifetime, { approvalLifetime = it; editing() }, posText(Res.string.pos_setup_approval_lifetime_in_ms_1_600000_en, Res.string.pos_setup_approval_lifetime_in_ms_1_600000_ar), enabled, 19)
        SetupLines(selfApprovals, { selfApprovals = it; editing() }, posText(Res.string.pos_setup_exact_self_approval_action_codes_one_en, Res.string.pos_setup_exact_self_approval_action_codes_one_ar), enabled, 8192)
        Notice(posText(Res.string.pos_setup_a_self_approval_exception_requires_t_en, Res.string.pos_setup_a_self_approval_exception_requires_t_ar))
    }
    if (invalid) Notice(posText(Res.string.pos_setup_complete_every_field_within_its_stat_en, Res.string.pos_setup_complete_every_field_within_its_stat_ar), info = true)
    Button(onClick = {
        try {
            val named = if (recipient.isEmpty()) null else {
                require(CREATION_RECIPIENT_UUID_REGEX.matches(recipient))
                DomainId(recipient)
            }
            val approval = if (approvalEnabled) LocalApprovalPolicy(creationUnsigned(approvalLifetime), actionCodes(selfApprovals)) else null
            val profile = LocalEmployeeCreationAuthenticationProfileV1(LocalSessionPolicy(creationInt(sessions)),
                ThrottlePolicy(creationInt(freeFailures), creationUnsigned(initialDelay), creationUnsigned(maximumDelay), creationUnsigned(attemptTimeout)),
                LocalTokenPolicy(creationUnsigned(accessLifetime), creationUnsigned(workLifetime)), approval, named)
            add(profile)
            invalid = false
        } catch (_: IllegalArgumentException) { invalid = true }
    }, enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) {
        Text(posText(Res.string.pos_setup_add_this_complete_authentication_cho_en, Res.string.pos_setup_add_this_complete_authentication_cho_ar))
    }
}

private val CREATION_RECIPIENT_UUID_REGEX = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

private fun creationUnsigned(value: String): Long {
    val normalized = com.ukkera.pos.app.ui.normalizeAsciiDigits(value.trim())
    require(normalized.isNotEmpty() && normalized.all { it in '0'..'9' })
    return normalized.toLong()
}

private fun creationInt(value: String): Int {
    val number = creationUnsigned(value)
    require(number <= Int.MAX_VALUE)
    return number.toInt()
}
