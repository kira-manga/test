package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.PosBackHandler
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosTopAppBar
import com.ukkera.pos.app.ui.PosTopBarIconButton
import com.ukkera.pos.app.ui.PosTopBarPillButton
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

@Composable
internal fun SetupAction(label: String, enabled: Boolean, action: () -> Unit) {
    PosSecondaryButton(text = label, onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun SetupToolbar(
    controller: LocalSetupController,
    language: AppLanguage,
    change: (AppLanguage) -> Unit,
    back: (() -> Unit)?,
    locked: Boolean = false,
    title: String? = null,
    statusPill: (@Composable () -> Unit)? = null,
    lockOnBack: Boolean = true,
    backLabel: String? = null,
    onLock: (() -> Unit)? = controller::lockPresentation,
) {
    val goBack: (() -> Unit)? = back?.let { action -> { if (lockOnBack) controller.lockPresentation(); action() } }
    PosBackHandler(goBack)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 600.dp
        val narrowPhone = maxWidth < 460.dp
        PosTopAppBar(
            title = title ?: posText(Res.string.pos_setup_store_setup_en, Res.string.pos_setup_store_setup_ar),
            showBrandMark = back == null,
            compact = compact,
            statusPill = statusPill,
            navigationIcon = goBack?.let { navigateBack ->
                {
                    val resolvedBackLabel = backLabel ?: if (lockOnBack) {
                        posText(Res.string.pos_setup_device_choices_en, Res.string.pos_setup_device_choices_ar)
                    } else {
                        posText(Res.string.pos_setup_back_to_store_ready_en, Res.string.pos_setup_back_to_store_ready_ar)
                    }
                    if (narrowPhone) {
                        PosTopBarIconButton(
                            glyph = Glyph.BACK,
                            contentDescription = resolvedBackLabel,
                            onClick = navigateBack,
                        )
                    } else {
                        PosTopBarPillButton(
                            text = resolvedBackLabel,
                            glyph = Glyph.BACK,
                            onClick = navigateBack,
                        )
                    }
                }
            },
            actions = {
                if (!locked && onLock != null) {
                    val lockLabel = posText(Res.string.pos_setup_lock_setup_en, Res.string.pos_setup_lock_setup_ar)
                    if (narrowPhone && back != null) {
                        PosTopBarIconButton(
                            glyph = Glyph.LOCK,
                            contentDescription = lockLabel,
                            onClick = onLock,
                        )
                    } else {
                        PosTopBarPillButton(
                            text = lockLabel,
                            glyph = if (compact) null else Glyph.LOCK,
                            onClick = onLock,
                        )
                    }
                }
                PosTopBarPillButton(
                    text = posText(Res.string.arabic_en, Res.string.english_en),
                    onClick = { change(language.toggle()) },
                )
            },
        )
    }
}

@Composable
internal fun SetupInput(
    value: String,
    change: (String) -> Unit,
    label: String,
    enabled: Boolean,
    maximum: Int,
    error: String? = null,
    externalLabel: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val focus = LocalFocusManager.current
    val field: @Composable () -> Unit = {
        OutlinedTextField(
            value = value,
            onValueChange = { if (it.length <= maximum) change(it) },
            label = if (externalLabel) null else ({ Text(label) }),
            placeholder = if (externalLabel) ({ Text(label) }) else null,
            isError = error != null,
            supportingText = if (error == null) null else ({ Text(error) }),
            enabled = enabled,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }),
        )
    }
    if (externalLabel) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = Muted)
            field()
        }
    } else {
        field()
    }
}

@Composable
internal fun SetupSecret(
    value: String,
    change: (String) -> Unit,
    label: String,
    enabled: Boolean,
    submit: (() -> Unit)? = null,
    error: String? = null,
    externalLabel: Boolean = false,
) {
    val focus = LocalFocusManager.current
    var passwordVisible by remember { mutableStateOf(false) }
    val toggleDescription = if (passwordVisible) {
        posText(Res.string.pos_w12_b1_hide_password_en, Res.string.pos_w12_b1_hide_password_ar)
    } else {
        posText(Res.string.pos_w12_b1_show_password_en, Res.string.pos_w12_b1_show_password_ar)
    }
    val field: @Composable () -> Unit = {
        OutlinedTextField(
            value = value,
            onValueChange = { if (it.length <= 256) change(it) },
            label = if (externalLabel) null else ({ Text(label) }),
            placeholder = if (externalLabel) ({ Text(label) }) else null,
            isError = error != null,
            supportingText = if (error == null) null else ({ Text(error) }),
            enabled = enabled,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) {
                    PosIcon(
                        glyph = if (passwordVisible) Glyph.EYE_OFF else Glyph.EYE,
                        description = toggleDescription,
                        tint = Muted,
                        size = 20.dp,
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = if (submit == null) ImeAction.Next else ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }, onDone = { submit?.invoke() }),
        )
    }
    if (externalLabel) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = Muted)
            field()
        }
    } else {
        field()
    }
}

@Composable
internal fun Consent(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .touchTarget()
            .clip(RoundedCornerShape(10.dp))
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = change),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, modifier = Modifier.weight(1f).padding(top = 12.dp))
    }
}

@Composable
internal fun protectionText(value: SelfOwnedKeyProtectionV1): String = when (value) {
    SelfOwnedKeyProtectionV1.OS_ISOLATED -> LocalAppLanguage.current.text(localPlatformOsIsolatedCustodyLabel())
    SelfOwnedKeyProtectionV1.SECURE_HARDWARE -> posText(Res.string.pos_setup_secure_hardware_required_en, Res.string.pos_setup_secure_hardware_required_ar)
    SelfOwnedKeyProtectionV1.STRONGBOX -> posText(Res.string.pos_setup_strongbox_required_en, Res.string.pos_setup_strongbox_required_ar)
}

@Composable
internal fun workText(work: LocalSetupWork): String = when (work) {
    LocalSetupWork.OPENING_LOCAL_AUTHORITY -> posText(Res.string.pos_setup_opening_the_local_authority_owner_en, Res.string.pos_setup_opening_the_local_authority_owner_ar)
    LocalSetupWork.PREPARING_COMPANY -> posText(Res.string.pos_setup_retaining_the_original_company_actio_en, Res.string.pos_setup_retaining_the_original_company_actio_ar)
    LocalSetupWork.RETAINING_COMPANY -> posText(Res.string.pos_setup_retaining_independent_installer_head_en, Res.string.pos_setup_retaining_independent_installer_head_ar)
    LocalSetupWork.READING_ORIGINAL_COMPANY -> posText(Res.string.pos_setup_reading_only_the_original_local_comp_en, Res.string.pos_setup_reading_only_the_original_local_comp_ar)
    LocalSetupWork.RESUMING_ORIGINAL_COMPANY -> posText(Res.string.pos_setup_continuing_only_the_original_company_en, Res.string.pos_setup_continuing_only_the_original_company_ar)
    LocalSetupWork.INSPECTING_LOCAL_AUTHORITY -> posText(Res.string.pos_setup_reading_retained_company_state_en, Res.string.pos_setup_reading_retained_company_state_ar)
    LocalSetupWork.PREPARING_BRANCH -> posText(Res.string.pos_setup_reserving_the_original_branch_ids_en, Res.string.pos_setup_reserving_the_original_branch_ids_ar)
    LocalSetupWork.RETAINING_PREPARATION -> posText(Res.string.pos_setup_retaining_original_native_preparatio_en, Res.string.pos_setup_retaining_original_native_preparatio_ar)
    LocalSetupWork.PREPARING_ORIGINAL_TARGET -> posText(Res.string.pos_setup_preparing_only_the_original_native_t_en, Res.string.pos_setup_preparing_only_the_original_native_t_ar)
    LocalSetupWork.READING_ORIGINAL_RECEIPT -> posText(Res.string.pos_setup_reading_the_original_history_and_rec_en, Res.string.pos_setup_reading_the_original_history_and_rec_ar)
    LocalSetupWork.CLOSING_NATIVE_OWNER -> posText(Res.string.pos_setup_waiting_for_actual_native_close_en, Res.string.pos_setup_waiting_for_actual_native_close_ar)
    LocalSetupWork.OPENING_ORIGINAL_INSTALLATION -> posText(Res.string.pos_setup_opening_only_the_original_installati_en, Res.string.pos_setup_opening_only_the_original_installati_ar)
    LocalSetupWork.REVIEWING_FIRST_ACCOUNT -> posText(Res.string.pos_setup_checking_the_complete_first_account_en, Res.string.pos_setup_checking_the_complete_first_account_ar)
    LocalSetupWork.INSTALLING_FIRST_ACCOUNT -> posText(Res.string.pos_setup_awaiting_original_approval_durable_i_en, Res.string.pos_setup_awaiting_original_approval_durable_i_ar)
    LocalSetupWork.ACKNOWLEDGING_ORIGINAL_INSTALLATION -> posText(Res.string.pos_setup_completing_only_the_original_company_en, Res.string.pos_setup_completing_only_the_original_company_ar)
    LocalSetupWork.CONNECTING_ORIGINAL_LOCAL_CLIENT -> posText(Res.string.pos_setup_opening_protected_original_client_jo_en, Res.string.pos_setup_opening_protected_original_client_jo_ar)
    LocalSetupWork.READING_EMPLOYEE_ENROLLMENT -> posText(Res.string.pos_setup_reading_the_exact_retained_employee_en, Res.string.pos_setup_reading_the_exact_retained_employee_ar)
    LocalSetupWork.RETAINING_EMPLOYEE_ENROLLMENT -> posText(Res.string.pos_setup_retaining_the_employee_s_original_re_en, Res.string.pos_setup_retaining_the_employee_s_original_re_ar)
    LocalSetupWork.REVIEWING_EMPLOYEE_ENROLLMENT -> posText(Res.string.pos_setup_retaining_the_complete_employee_defi_en, Res.string.pos_setup_retaining_the_complete_employee_defi_ar)
    LocalSetupWork.APPROVING_EMPLOYEE_ENROLLMENT -> posText(Res.string.pos_setup_awaiting_approval_of_this_exact_empl_en, Res.string.pos_setup_awaiting_approval_of_this_exact_empl_ar)
    LocalSetupWork.ENROLLING_EMPLOYEE_ACCOUNT -> posText(Res.string.pos_setup_awaiting_the_original_account_result_en, Res.string.pos_setup_awaiting_the_original_account_result_ar)
    LocalSetupWork.CONNECTING_EMPLOYEE_INTENT_JOURNAL -> posText(Res.string.pos_setup_opening_this_employee_s_private_work_en, Res.string.pos_setup_opening_this_employee_s_private_work_ar)
    LocalSetupWork.READING_EMPLOYEE_POLICY -> posText(Res.string.pos_setup_reading_retained_original_employee_p_en, Res.string.pos_setup_reading_retained_original_employee_p_ar)
    LocalSetupWork.PREPARING_EMPLOYEE_POLICY -> posText(Res.string.pos_setup_preparing_this_complete_original_pol_en, Res.string.pos_setup_preparing_this_complete_original_pol_ar)
    LocalSetupWork.APPROVING_EMPLOYEE_POLICY -> posText(Res.string.pos_setup_awaiting_named_head_approval_of_this_en, Res.string.pos_setup_awaiting_named_head_approval_of_this_ar)
    LocalSetupWork.ACTIVATING_EMPLOYEE_POLICY -> posText(Res.string.pos_setup_awaiting_the_original_complete_polic_en, Res.string.pos_setup_awaiting_the_original_complete_polic_ar)
    LocalSetupWork.LOOKING_UP_EMPLOYEE_POLICY -> posText(Res.string.pos_setup_looking_up_only_the_original_policy_en, Res.string.pos_setup_looking_up_only_the_original_policy_ar)
    LocalSetupWork.READING_DEVICE_ADMISSION -> posText(Res.string.pos_setup_reading_retained_original_native_dev_en, Res.string.pos_setup_reading_retained_original_native_dev_ar)
    LocalSetupWork.APPROVING_DEVICE_ADMISSION -> posText(Res.string.pos_setup_awaiting_named_head_approval_of_this_8cbfab_en, Res.string.pos_setup_awaiting_named_head_approval_of_this_8cbfab_ar)
    LocalSetupWork.ADMITTING_DEVICE -> posText(Res.string.pos_setup_awaiting_this_original_device_admiss_en, Res.string.pos_setup_awaiting_this_original_device_admiss_ar)
    LocalSetupWork.LOOKING_UP_DEVICE_ADMISSION -> posText(Res.string.pos_setup_looking_up_only_this_original_device_en, Res.string.pos_setup_looking_up_only_this_original_device_ar)
    LocalSetupWork.READING_FRESH_DEVICE_PAIRING -> posText(Res.string.pos_setup_reading_the_exact_original_pairing_c_en, Res.string.pos_setup_reading_the_exact_original_pairing_c_ar)
    LocalSetupWork.PREPARING_FRESH_DEVICE_TARGET -> posText(Res.string.pos_setup_retaining_intent_and_preparing_the_n_en, Res.string.pos_setup_retaining_intent_and_preparing_the_n_ar)
    LocalSetupWork.ACQUIRING_FRESH_DEVICE_SDK -> posText(Res.string.pos_setup_acquiring_this_target_s_original_sdk_en, Res.string.pos_setup_acquiring_this_target_s_original_sdk_ar)
    LocalSetupWork.PREPARING_FRESH_DEVICE_CHALLENGE -> posText(Res.string.pos_setup_preparing_the_exact_original_master_en, Res.string.pos_setup_preparing_the_exact_original_master_ar)
    LocalSetupWork.RESPONDING_FRESH_DEVICE_CHALLENGE -> posText(Res.string.pos_setup_producing_only_the_original_target_p_en, Res.string.pos_setup_producing_only_the_original_target_p_ar)
    LocalSetupWork.PROVING_FRESH_DEVICE_TARGET -> posText(Res.string.pos_setup_asking_the_original_master_to_verify_en, Res.string.pos_setup_asking_the_original_master_to_verify_ar)
    LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT -> posText(Res.string.pos_setup_reading_the_complete_pairing_documen_en, Res.string.pos_setup_reading_the_complete_pairing_documen_ar)
    LocalSetupWork.RETIRING_UNSIGNED_DEVICE_PAIRING -> posText(Res.string.pos_setup_retiring_the_exact_known_unsigned_pa_en, Res.string.pos_setup_retiring_the_exact_known_unsigned_pa_ar)
    LocalSetupWork.CONTINUING_UNSIGNED_DEVICE_PAIRING -> posText(Res.string.pos_setup_allocating_the_next_original_target_en, Res.string.pos_setup_allocating_the_next_original_target_ar)
    LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT -> posText(Res.string.pos_setup_exporting_the_exact_retained_origina_en, Res.string.pos_setup_exporting_the_exact_retained_origina_ar)
    LocalSetupWork.VERIFYING_APPROVED_PAIRING_MASTER -> posText(Res.string.pos_setup_verifying_the_selected_original_mast_en, Res.string.pos_setup_verifying_the_selected_original_mast_ar)
    LocalSetupWork.STARTING_LAN_HOST -> posText(Res.string.pos_setup_starting_the_retained_master_s_expli_en, Res.string.pos_setup_starting_the_retained_master_s_expli_ar)
    LocalSetupWork.CONNECTING_LAN_CLIENT -> posText(Res.string.pos_setup_transferring_this_original_target_an_en, Res.string.pos_setup_transferring_this_original_target_an_ar)
    LocalSetupWork.READING_LAN_ATTACHMENT -> posText(Res.string.pos_setup_reobserving_only_this_retained_lan_a_en, Res.string.pos_setup_reobserving_only_this_retained_lan_a_ar)
    LocalSetupWork.CLOSING_LAN_ATTACHMENT -> posText(Res.string.pos_setup_waiting_for_this_lan_attachment_s_ac_en, Res.string.pos_setup_waiting_for_this_lan_attachment_s_ac_ar)
    LocalSetupWork.AUTHENTICATING_LOCAL_MASTER_STOP -> posText(Res.string.pos_setup_authenticating_current_authority_for_en, Res.string.pos_setup_authenticating_current_authority_for_ar)
    LocalSetupWork.AUTHENTICATING_LOCAL_MASTER_RESUME -> posText(Res.string.pos_setup_authenticating_current_authority_the_en, Res.string.pos_setup_authenticating_current_authority_the_ar)
    LocalSetupWork.READING_MASTER_BACKUPS -> posText(Res.string.pos_setup_reading_and_authenticating_the_retai_en, Res.string.pos_setup_reading_and_authenticating_the_retai_ar)
    LocalSetupWork.CREATING_MASTER_BACKUP -> posText(Res.string.pos_setup_capturing_a_consistent_encrypted_mas_en, Res.string.pos_setup_capturing_a_consistent_encrypted_mas_ar)
    LocalSetupWork.VERIFYING_MASTER_BACKUP -> posText(Res.string.pos_setup_verifying_the_selected_encrypted_bac_en, Res.string.pos_setup_verifying_the_selected_encrypted_bac_ar)
    LocalSetupWork.RESTORING_MASTER_BACKUP -> posText(Res.string.pos_setup_restoring_the_selected_backup_into_a_en, Res.string.pos_setup_restoring_the_selected_backup_into_a_ar)
    LocalSetupWork.READING_STORAGE_MAINTENANCE -> posText(Res.string.pos_setup_inspecting_90_day_storage_retention_en, Res.string.pos_setup_inspecting_90_day_storage_retention_ar)
    LocalSetupWork.RUNNING_STORAGE_COMPACTION -> posText(Res.string.pos_setup_running_backup_gated_90_day_master_h_en, Res.string.pos_setup_running_backup_gated_90_day_master_h_ar)
    LocalSetupWork.PRUNING_CLIENT_ARCHIVE -> posText(Res.string.pos_setup_pruning_sealed_client_archive_segmen_en, Res.string.pos_setup_pruning_sealed_client_archive_segmen_ar)
}

@Composable
internal fun problemText(problem: LocalSetupProblem): String = when (problem) {
    LocalSetupProblem.BUSY -> posText(Res.string.pos_setup_original_work_is_still_owned_or_busy_en, Res.string.pos_setup_original_work_is_still_owned_or_busy_ar)
    LocalSetupProblem.INVALID_INPUT -> posText(Res.string.pos_setup_check_the_exact_input_invalid_or_mis_en, Res.string.pos_setup_check_the_exact_input_invalid_or_mis_ar)
    LocalSetupProblem.AUTHENTICATION_REFUSED -> posText(Res.string.pos_setup_local_human_authentication_was_refus_en, Res.string.pos_setup_local_human_authentication_was_refus_ar)
    LocalSetupProblem.THROTTLED -> posText(Res.string.pos_setup_the_protected_local_authentication_d_en, Res.string.pos_setup_the_protected_local_authentication_d_ar)
    LocalSetupProblem.UNSUPPORTED_PLATFORM -> posText(Res.string.pos_setup_this_native_engineering_profile_is_u_en, Res.string.pos_setup_this_native_engineering_profile_is_u_ar)
    LocalSetupProblem.INVALID_APPLICATION -> posText(Res.string.pos_setup_installed_application_or_native_cust_en, Res.string.pos_setup_installed_application_or_native_cust_ar)
    LocalSetupProblem.USER_LOCKED -> posText(Res.string.pos_setup_unlock_the_device_s_operating_system_en, Res.string.pos_setup_unlock_the_device_s_operating_system_ar)
    LocalSetupProblem.CAPACITY_EXHAUSTED -> posText(Res.string.pos_setup_required_durable_capacity_is_unavail_en, Res.string.pos_setup_required_durable_capacity_is_unavail_ar)
    LocalSetupProblem.ORIGINAL_ACTION_REQUIRED -> posText(Res.string.pos_setup_the_exact_retained_original_action_i_en, Res.string.pos_setup_the_exact_retained_original_action_i_ar)
    LocalSetupProblem.ISSUANCE_WITHDRAWN -> posText(Res.string.pos_setup_new_issuance_was_disabled_existing_e_en, Res.string.pos_setup_new_issuance_was_disabled_existing_e_ar)
    LocalSetupProblem.STATE_UNCERTAIN -> posText(Res.string.pos_setup_original_state_is_uncertain_do_not_d_en, Res.string.pos_setup_original_state_is_uncertain_do_not_d_ar)
    LocalSetupProblem.NATIVE_UNAVAILABLE -> posText(Res.string.pos_setup_the_native_owner_is_unavailable_no_s_en, Res.string.pos_setup_the_native_owner_is_unavailable_no_s_ar)
    LocalSetupProblem.CLOSE_UNCONFIRMED -> posText(Res.string.pos_setup_actual_native_close_is_unconfirmed_r_en, Res.string.pos_setup_actual_native_close_is_unconfirmed_r_ar)
    LocalSetupProblem.HEAD_ENROLLMENT_REQUIRED -> posText(Res.string.pos_setup_the_original_independent_head_enroll_en, Res.string.pos_setup_the_original_independent_head_enroll_ar)
    LocalSetupProblem.ORIGINAL_TARGET_OWNER_REQUIRED -> posText(Res.string.pos_setup_this_step_requires_the_genuine_origi_en, Res.string.pos_setup_this_step_requires_the_genuine_origi_ar)
    LocalSetupProblem.FULL_INSTALLATION_HELD -> posText(Res.string.pos_setup_full_original_installation_and_opera_en, Res.string.pos_setup_full_original_installation_and_opera_ar)
    LocalSetupProblem.RUNTIME_PUBLICATION_HELD -> posText(Res.string.pos_setup_the_installation_is_retained_but_no_en, Res.string.pos_setup_the_installation_is_retained_but_no_ar)
    LocalSetupProblem.CLIENT_JOURNAL_UNAVAILABLE -> posText(Res.string.pos_setup_client_enrollment_or_existing_journa_en, Res.string.pos_setup_client_enrollment_or_existing_journa_ar)
    LocalSetupProblem.ORIGINAL_KEY_PREPARATION_REQUIRED -> posText(Res.string.pos_setup_the_original_native_key_preparation_en, Res.string.pos_setup_the_original_native_key_preparation_ar)
    LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED -> posText(Res.string.pos_setup_the_local_master_was_explicitly_stop_en, Res.string.pos_setup_the_local_master_was_explicitly_stop_ar)
    LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE -> posText(Res.string.pos_setup_the_saved_startup_or_stop_intent_cou_en, Res.string.pos_setup_the_saved_startup_or_stop_intent_cou_ar)
    LocalSetupProblem.STOP_BINDING_UNSUPPORTED -> posText(Res.string.pos_setup_this_stop_record_predates_exact_orig_en, Res.string.pos_setup_this_stop_record_predates_exact_orig_ar)
    LocalSetupProblem.USERNAME_ALREADY_EXISTS -> posText(Res.string.pos_setup_username_already_exists_en, Res.string.pos_setup_username_already_exists_ar)
}

/** Dedicated setup routes retain the same conspicuous synthetic composition label. */
@Composable
internal fun LocalSetupCompositionNotice(controller: LocalSetupController) {
    if (controller.compositionProfile !is com.ukkera.pos.security.LocalTrainingSdkProfileV1) return
    StatusPill(posText(Res.string.pos_setup_demo_mode_separate_store_en, Res.string.pos_setup_demo_mode_separate_store_ar), caution = true)
}
