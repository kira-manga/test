package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAdministrationController
import com.ukkera.pos.app.LocalAdministrationWorkspace
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.setup.GrantSwitches
import com.ukkera.pos.app.setup.Consent
import com.ukkera.pos.app.setup.LocalSetupGrantInput
import com.ukkera.pos.app.setup.LocalSetupPermissionSets
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalEmployeeCreationConfigurationV1
import com.ukkera.pos.security.LocalEmployeeCreationContextV1
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.app.resources.*

/** Transient definition editing only. The protected service captures canonical bytes and the
 * controller retains the exact original before any journal preparation. Nothing is saveable. */
@Composable
internal fun LocalEmployeeCreationInputs(controller: LocalAdministrationController,
    state: LocalAdministrationWorkspace, token: NavigationToken) {
    val creation = state.creation
    val enabled = !state.working && !state.passwordEntryOpen && !creation.passwordEntryOpen
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        if (creation.context != null) SectionHeading(posText(Res.string.pos_admin_new_employee_en, Res.string.pos_admin_new_employee_ar))
        val context = creation.context
        if (context != null) {
            val targetChoices = remember(state.view, context.admittedDeviceIds) {
                buildList {
                    state.view?.accounts.orEmpty().forEach { add(it.actorId to it.login.value) }
                    state.view?.devices.orEmpty().forEach { add(it.deviceId to it.deviceId.value.takeLast(8)) }
                    context.admittedDeviceIds.sortedBy { it.value }.forEach { add(it to it.value.takeLast(8)) }
                }.distinctBy { it.first }
            }
            EmployeeDefinitionInputs(context, enabled, targetChoices) { definition, withPassword ->
                controller.prepareCreation(token, definition, withPassword)
            }
        } else if (creation.original == null && creation.loaded && !creation.restricted && creation.problem == null) {
            var actor by remember(creation.target) { mutableStateOf("") }
            var invalid by remember(creation.target) { mutableStateOf(false) }
            if (invalid) Notice(posText(Res.string.pos_admin_enter_a_valid_employee_uuid_or_leave_en, Res.string.pos_admin_enter_a_valid_employee_uuid_or_leave_ar), caution = true, code = "POS-ADM-012", screen = "employee.creation.inputs")
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_add_employee_b39b51_en, Res.string.pos_setup_add_employee_b39b51_ar),
                onClick = {
                    try { controller.beginCreation(token, actor.takeIf { it.isNotEmpty() }?.let(::DomainId)) }
                    catch (_: IllegalArgumentException) { invalid = true }
                },
                enabled = enabled && state.original == null,
                glyph = Glyph.PLUS,
            )
            if (creation.target == null) ExpandableDetailsSection(
                title = posText(Res.string.pos_admin_custom_reference_code_en, Res.string.pos_admin_custom_reference_code_ar),
                subtitle = posText(Res.string.pos_admin_leave_blank_auto_generate_en, Res.string.pos_admin_leave_blank_auto_generate_ar),
                initiallyExpanded = false,
            ) {
                OutlinedTextField(
                    value = actor,
                    onValueChange = { if (it.length <= 36) { actor = it; invalid = false } },
                    label = { Text(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar)) },
                    supportingText = { Text(posText(Res.string.pos_admin_leave_blank_auto_generate_en, Res.string.pos_admin_leave_blank_auto_generate_ar)) },
                    enabled = enabled,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PosChip(
                    selected = false,
                    enabled = enabled,
                    onClick = { actor = DomainId.random().value; invalid = false },
                    label = posText(Res.string.pos_admin_generate_reference_en, Res.string.pos_admin_generate_reference_ar),
                )
            }
        }
        if (creation.target != null && creation.original == null) OutlinedButton(
            onClick = { controller.discardCreationInputs(token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_admin_discard_unsaved_definition_en, Res.string.pos_admin_discard_unsaved_definition_ar))
        }
    }
}

@Composable
private fun EmployeeDefinitionInputs(
    context: LocalEmployeeCreationContextV1,
    enabled: Boolean,
    targetChoices: List<Pair<DomainId, String>> = emptyList(),
    prepare: (LocalAccountProvisioning, Boolean) -> Unit,
) {
    var login by remember(context) { mutableStateOf("") }
    var grants by remember(context) { mutableStateOf(emptyList<PermissionGrant>()) }
    var profileIndex by remember(context) { mutableStateOf<Int?>(null) }
    var onward by remember(context) { mutableStateOf(emptySet<Int>()) }
    var withPassword by remember(context) { mutableStateOf(false) }
    var consent by remember(context) { mutableStateOf(false) }
    var invalid by remember(context) { mutableStateOf(false) }
    val profiles = remember(context) { context.authenticationChoices.copyProfiles() }
    val sortedAdmittedDevices = remember(context.admittedDeviceIds) {
        context.admittedDeviceIds.sortedBy { it.value }.joinToString("\n") { it.value }
    }
    ExpandableDetailsSection(posText(Res.string.pos_admin_account_details_en, Res.string.pos_admin_account_details_ar)) {
        ScopeDetails(context.scope)
        ReviewField(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), context.target.requestId.value)
        ReviewField(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), context.target.actorId.value)
        ReviewField(posText(Res.string.pos_admin_creator_policy_revision_at_read_en, Res.string.pos_admin_creator_policy_revision_at_read_ar), context.policyRevision.value.toString())
        ReviewField(posText(Res.string.pos_admin_current_admitted_devices_all_are_bou_en, Res.string.pos_admin_current_admitted_devices_all_are_bou_ar),
            sortedAdmittedDevices)
    }
    val loginValid = remember(login) { runCatching { LocalLoginIdentifier(login.trim()) }.isSuccess }
    OutlinedTextField(login, { if (it.length <= 128) { login = it; consent = false; invalid = false } },
        enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text(posText(Res.string.pos_setup_employee_login_en, Res.string.pos_setup_employee_login_ar)) },
        isError = login.isNotEmpty() && !loginValid)
    if (login.isNotEmpty() && !loginValid) Text(posText(Res.string.pos_setup_enter_a_valid_login_en, Res.string.pos_setup_enter_a_valid_login_ar))
    SectionHeading(posText(Res.string.pos_setup_permissions_en, Res.string.pos_setup_permissions_ar))
    LocalSetupPermissionSets(context.scope, context.target.actorId, grants, enabled) { additions ->
        grants = grants + additions.filter { addition -> grants.none { it.permission == addition.permission } }
        consent = false
    }
    GrantSwitches(context.target.actorId, grants, enabled) { grants = it; consent = false }
    ExpandableDetailsSection(posText(Res.string.pos_setup_custom_permission_en, Res.string.pos_setup_custom_permission_ar)) {
        LocalSetupGrantInput(context.scope, context.target.actorId, enabled && grants.size < 1024, targetChoices = targetChoices) {
            grants = grants + it; consent = false
        }
    }
    if (grants.isEmpty()) Notice(posText(Res.string.pos_admin_no_grants_selected_this_employee_has_en, Res.string.pos_admin_no_grants_selected_this_employee_has_ar), info = true)
    SectionHeading(posText(Res.string.pos_admin_choose_one_complete_authentication_p_en, Res.string.pos_admin_choose_one_complete_authentication_p_ar))
    profiles.forEachIndexed { index, profile ->
        key(index) {
            CreationAuthenticationProfileDetails(index, profile)
            if (profile.namedRecipientId == null || profile.namedRecipientId == context.target.actorId) {
                Consent(posText(Res.string.pos_admin_use_this_complete_profile_for_this_e_en, Res.string.pos_admin_use_this_complete_profile_for_this_e_ar),
                    profileIndex == index, enabled) { checked -> profileIndex = if (checked) index else null; consent = false }
            } else Text(posText(Res.string.pos_admin_this_profile_names_a_different_recip_en, Res.string.pos_admin_this_profile_names_a_different_recip_ar))
            Consent(posText(Res.string.pos_admin_include_this_exact_choice_in_the_emp_en, Res.string.pos_admin_include_this_exact_choice_in_the_emp_ar),
                index in onward, enabled) { checked -> onward = if (checked) onward + index else onward - index; consent = false }
        }
    }
    Consent(posText(Res.string.pos_admin_set_a_password_at_confirmation_en, Res.string.pos_admin_set_a_password_at_confirmation_ar),
        withPassword, enabled) { withPassword = it; consent = false }
    if (invalid) Notice(posText(Res.string.pos_admin_check_the_login_and_choose_one_compl_en, Res.string.pos_admin_check_the_login_and_choose_one_compl_ar), info = true)
    Consent(posText(Res.string.pos_admin_i_reviewed_every_requested_grant_com_en, Res.string.pos_admin_i_reviewed_every_requested_grant_com_ar),
        consent, enabled) { consent = it }
    Button(onClick = {
        try {
            val profile = profiles[checkNotNull(profileIndex)]
            val catalogue = onward.takeIf { it.isNotEmpty() }?.sorted()?.map { profiles[it] }?.let { LocalEmployeeCreationConfigurationV1.capture(it) }
            val policy = ActivatedLocalPolicy(context.scope, context.target.actorId, Revision(0), grants,
                profile.sessionPolicy, profile.throttlePolicy, profile.approvalPolicy, catalogue)
            val definition = LocalAccountProvisioning(context.target.actorId, LocalLoginIdentifier(login.trim()), policy,
                profile.tokenPolicy, context.admittedDeviceIds)
            consent = false; invalid = false
            prepare(definition, withPassword)
        } catch (_: IllegalArgumentException) { invalid = true }
        catch (_: IllegalStateException) { invalid = true }
    }, enabled = enabled && loginValid && consent && profileIndex != null, modifier = Modifier.fillMaxWidth().touchTarget()) {
        Text(posText(Res.string.pos_admin_save_for_review_en, Res.string.pos_admin_save_for_review_ar))
    }
}

