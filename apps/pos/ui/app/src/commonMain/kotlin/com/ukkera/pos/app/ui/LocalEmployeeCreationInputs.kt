package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.setup.Consent
import com.ukkera.pos.app.setup.LocalSetupGrantInput
import com.ukkera.pos.app.setup.LocalSetupPermissionSets
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalEmployeeCreationConfigurationV1
import com.ukkera.pos.security.LocalEmployeeCreationContextV1
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/** Transient definition editing only. The protected service captures canonical bytes and the
 * controller retains the exact original before any journal preparation. Nothing is saveable. */
@Composable
internal fun LocalEmployeeCreationInputs(
    controller: LocalAdministrationController,
    state: LocalAdministrationWorkspace,
    token: NavigationToken,
) {
    val creation = state.creation
    val enabled = !state.working && !state.passwordEntryOpen && !creation.passwordEntryOpen
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        val context = creation.context
        if (context != null) {
            if (LocalTopBarOverrideRegistry.current == null) {
                SectionHeading(posText(Res.string.pos_admin_new_employee_en, Res.string.pos_admin_new_employee_ar))
            }
            val targetChoices = remember(state.view, context.admittedDeviceIds) {
                buildList {
                    state.view?.accounts.orEmpty().forEach { add(it.actorId to it.login.value) }
                    state.view?.devices.orEmpty().forEach { add(it.deviceId to it.deviceId.value.takeLast(8)) }
                    context.admittedDeviceIds.sortedBy { it.value }.forEach { add(it to it.value.takeLast(8)) }
                }.distinctBy { it.first }
            }
            EmployeeDefinitionInputs(
                context = context,
                enabled = enabled,
                targetChoices = targetChoices,
                onCreate = { definition, password ->
                    controller.createEmployeeDirect(token, definition, password)
                },
            )
        } else if (creation.original == null && creation.loaded && !creation.restricted && creation.problem == null) {
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_add_employee_b39b51_en, Res.string.pos_setup_add_employee_b39b51_ar),
                onClick = { controller.beginCreation(token) },
                enabled = enabled && state.original == null,
                glyph = Glyph.PLUS,
            )
        }
        if (creation.target != null && creation.original == null) {
            OutlinedButton(
                onClick = { controller.discardCreationInputs(token) },
                enabled = enabled,
                modifier = Modifier.touchTarget(),
            ) {
                Text(posText(Res.string.pos_admin_discard_unsaved_definition_en, Res.string.pos_admin_discard_unsaved_definition_ar))
            }
        }
    }
}

@Composable
private fun EmployeeDefinitionInputs(
    context: LocalEmployeeCreationContextV1,
    enabled: Boolean,
    targetChoices: List<Pair<DomainId, String>> = emptyList(),
    onCreate: (LocalAccountProvisioning, CharArray?) -> Boolean,
) {
    val profiles = remember(context) { context.authenticationChoices.copyProfiles() }
    val defaultProfileIndex = remember(profiles, context.target.actorId) {
        profiles.indexOfFirst { it.namedRecipientId == null || it.namedRecipientId == context.target.actorId }
            .takeIf { it >= 0 }
    }
    var login by remember(context) { mutableStateOf("") }
    var grants by remember(context) { mutableStateOf(emptyList<PermissionGrant>()) }
    var knownGrants by remember(context) { mutableStateOf(emptyList<PermissionGrant>()) }
    var customGrantSheetOpen by remember(context) { mutableStateOf(false) }
    var profileIndex by remember(context) { mutableStateOf(defaultProfileIndex) }
    var onward by remember(context) { mutableStateOf(emptySet<Int>()) }
    var withPassword by remember(context) { mutableStateOf(true) }
    // Transient Compose password strings; cleared on dispose and immediately after accepted submission.
    var password by remember(context) { mutableStateOf("") }
    var confirmPassword by remember(context) { mutableStateOf("") }
    var invalid by remember(context) { mutableStateOf(false) }

    val activeGrants = remember(grants) { grants.distinct() }
    val activeGrantSet = remember(activeGrants) { activeGrants.toSet() }
    val mergedKnownGrants = remember(knownGrants, activeGrants) {
        val knownSet = knownGrants.toSet()
        knownGrants + activeGrants.filter { it !in knownSet }
    }
    LaunchedEffect(context, activeGrants) {
        if (mergedKnownGrants != knownGrants) knownGrants = mergedKnownGrants
    }

    fun clearSecrets() {
        password = ""
        confirmPassword = ""
    }
    DisposableEffect(context) { onDispose { clearSecrets() } }

    val loginValid = remember(login) { runCatching { LocalLoginIdentifier(login.trim()) }.isSuccess }
    val passwordValid = !withPassword || (password.length in 4..1024 && password == confirmPassword)
    val denyBadge = posText(Res.string.pos_admin_deny_en, Res.string.pos_admin_deny_ar)

    PosCard {
        OutlinedTextField(
            value = login,
            onValueChange = { if (it.length <= 128) { login = it; invalid = false } },
            enabled = enabled,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(posText(Res.string.pos_setup_employee_login_en, Res.string.pos_setup_employee_login_ar)) },
            isError = login.isNotEmpty() && !loginValid,
        )
        if (login.isNotEmpty() && !loginValid) {
            Text(posText(Res.string.pos_setup_enter_a_valid_login_en, Res.string.pos_setup_enter_a_valid_login_ar))
        }

        SectionHeading(posText(Res.string.pos_setup_permissions_en, Res.string.pos_setup_permissions_ar))
        LocalSetupPermissionSets(context.scope, context.target.actorId, grants, enabled) { additions ->
            grants = grants + additions.filter { addition -> grants.none { it.permission == addition.permission } }
        }
        if (mergedKnownGrants.isNotEmpty()) {
            val toggleItems = remember(mergedKnownGrants, activeGrantSet, grants.size, denyBadge) {
                mergedKnownGrants.map { grant ->
                    val checked = grant in activeGrantSet
                    PermissionToggleItem(
                        id = grant,
                        action = grant.permission.action,
                        verb = grant.permission.verb,
                        checked = checked,
                        enabled = checked || grants.size < 1024,
                        badge = if (grant.effect == GrantEffect.DENY) denyBadge else null,
                        payload = grant,
                    )
                }
            }
            GroupedPermissionsToggleGrid(
                items = toggleItems,
                enabled = enabled,
                onToggle = { grant, checked ->
                    grants = if (checked) {
                        (grants + grant).distinct()
                    } else {
                        grants.filterNot { it == grant }
                    }
                },
                onToggleCategory = { categoryGrants, checkAll ->
                    grants = if (checkAll) {
                        (grants + categoryGrants).distinct().take(1024)
                    } else {
                        val removeSet = categoryGrants.toSet()
                        grants.filterNot { it in removeSet }
                    }
                },
                showSearch = mergedKnownGrants.size > 10,
            )
            if (grants.isNotEmpty()) {
                ExpandableDetailsSection(
                    posText(Res.string.pos_setup_permission_limits_and_scope_en, Res.string.pos_setup_permission_limits_and_scope_ar),
                ) {
                    GroupedPermissionsSummary(grants = grants)
                }
            }
        }
        PosSecondaryButton(
            text = posText(Res.string.pos_w19_adm_add_custom_perm_btn_en, Res.string.pos_w19_adm_add_custom_perm_btn_ar),
            glyph = Glyph.PLUS,
            enabled = enabled && grants.size < 1024,
            onClick = { customGrantSheetOpen = true },
        )
        if (grants.isEmpty()) {
            Notice(posText(Res.string.pos_admin_no_grants_selected_this_employee_has_en, Res.string.pos_admin_no_grants_selected_this_employee_has_ar), info = true)
        }

        Consent(
            label = posText(Res.string.pos_w12_b6_adm_set_password_now_en, Res.string.pos_w12_b6_adm_set_password_now_ar),
            checked = withPassword,
            enabled = enabled,
        ) { checked ->
            withPassword = checked
            if (!checked) clearSecrets()
        }
        if (withPassword) {
            PosPasswordField(
                value = password,
                onValueChange = { if (it.length <= 1024) { password = it; invalid = false } },
                label = posText(Res.string.pos_admin_initial_password_4_1024_characters_en, Res.string.pos_admin_initial_password_4_1024_characters_ar),
                enabled = enabled,
            )
            PosPasswordField(
                value = confirmPassword,
                onValueChange = { if (it.length <= 1024) { confirmPassword = it; invalid = false } },
                label = posText(Res.string.pos_admin_repeat_initial_password_en, Res.string.pos_admin_repeat_initial_password_ar),
                errorText = if (confirmPassword.isNotEmpty() && password != confirmPassword) {
                    posText(Res.string.pos_admin_passwords_do_not_match_en, Res.string.pos_admin_passwords_do_not_match_ar)
                } else {
                    null
                },
                enabled = enabled,
            )
        }

        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b6_adm_advanced_security_profile_en, Res.string.pos_w12_b6_adm_advanced_security_profile_ar),
            subtitle = posText(Res.string.pos_w12_b6_adm_advanced_security_profile_sub_en, Res.string.pos_w12_b6_adm_advanced_security_profile_sub_ar),
            initiallyExpanded = false,
        ) {
            val sortedAdmittedDevices = remember(context.admittedDeviceIds) {
                context.admittedDeviceIds.sortedBy { it.value }.joinToString("\n") { it.value }
            }
            ScopeDetails(context.scope)
            ReviewField(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), context.target.requestId.value)
            ReviewField(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), context.target.actorId.value)
            ReviewField(posText(Res.string.pos_admin_creator_policy_revision_at_read_en, Res.string.pos_admin_creator_policy_revision_at_read_ar), context.policyRevision.value.toString())
            ReviewField(
                posText(Res.string.pos_admin_current_admitted_devices_all_are_bou_en, Res.string.pos_admin_current_admitted_devices_all_are_bou_ar),
                sortedAdmittedDevices,
            )
            profiles.forEachIndexed { index, profile ->
                key(index) {
                    CreationAuthenticationProfileDetails(index, profile)
                    if (profile.namedRecipientId == null || profile.namedRecipientId == context.target.actorId) {
                        Consent(
                            posText(Res.string.pos_admin_use_this_complete_profile_for_this_e_en, Res.string.pos_admin_use_this_complete_profile_for_this_e_ar),
                            profileIndex == index,
                            enabled,
                        ) { checked -> profileIndex = if (checked) index else null }
                    } else {
                        Text(posText(Res.string.pos_admin_this_profile_names_a_different_recip_en, Res.string.pos_admin_this_profile_names_a_different_recip_ar))
                    }
                    Consent(
                        posText(Res.string.pos_admin_include_this_exact_choice_in_the_emp_en, Res.string.pos_admin_include_this_exact_choice_in_the_emp_ar),
                        index in onward,
                        enabled,
                    ) { checked -> onward = if (checked) onward + index else onward - index }
                }
            }
        }

        if (invalid) {
            Notice(posText(Res.string.pos_admin_check_the_login_and_choose_one_compl_en, Res.string.pos_admin_check_the_login_and_choose_one_compl_ar), info = true)
        }

        PosPrimaryButton(
            text = posText(Res.string.pos_w12_b6_adm_create_employee_cta_en, Res.string.pos_w12_b6_adm_create_employee_cta_ar),
            glyph = Glyph.CHECK,
            enabled = enabled && loginValid && passwordValid && profileIndex != null,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                try {
                    val profile = profiles[checkNotNull(profileIndex)]
                    val catalogue = onward.takeIf { it.isNotEmpty() }?.sorted()?.map { profiles[it] }
                        ?.let { LocalEmployeeCreationConfigurationV1.capture(it) }
                    val policy = ActivatedLocalPolicy(
                        context.scope,
                        context.target.actorId,
                        Revision(0),
                        grants,
                        profile.sessionPolicy,
                        profile.throttlePolicy,
                        profile.approvalPolicy,
                        catalogue,
                    )
                    val definition = LocalAccountProvisioning(
                        context.target.actorId,
                        LocalLoginIdentifier(login.trim()),
                        policy,
                        profile.tokenPolicy,
                        context.admittedDeviceIds,
                    )
                    invalid = false
                    if (withPassword) {
                        val chars = password.toCharArray()
                        val accepted = try {
                            onCreate(definition, chars)
                        } finally {
                            chars.fill('\u0000')
                        }
                        if (accepted) {
                            clearSecrets()
                        }
                    } else {
                        if (onCreate(definition, null)) {
                            clearSecrets()
                        }
                    }
                } catch (_: IllegalArgumentException) {
                    invalid = true
                } catch (_: IllegalStateException) {
                    invalid = true
                }
            },
        )
    }

    if (customGrantSheetOpen) {
        PosModalSheet(
            visible = true,
            onDismissRequest = { customGrantSheetOpen = false },
            title = posText(Res.string.pos_w19_adm_add_custom_perm_btn_en, Res.string.pos_w19_adm_add_custom_perm_btn_ar),
            subtitle = posText(Res.string.pos_w19_adm_add_custom_perm_sub_en, Res.string.pos_w19_adm_add_custom_perm_sub_ar),
            maxDialogWidth = 680.dp,
            footer = {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                    onClick = { customGrantSheetOpen = false },
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LocalSetupGrantInput(
                    scope = context.scope,
                    actor = context.target.actorId,
                    enabled = enabled && grants.size < 1024,
                    targetChoices = targetChoices,
                ) { addedGrant ->
                    grants = grants + addedGrant
                    customGrantSheetOpen = false
                }
            }
        }
    }
}
