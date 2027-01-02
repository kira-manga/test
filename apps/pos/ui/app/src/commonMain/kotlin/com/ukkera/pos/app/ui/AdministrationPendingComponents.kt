package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAdministrationController
import com.ukkera.pos.app.LocalAdministrationPhase
import com.ukkera.pos.app.LocalAdministrationWorkspace
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.app.resources.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdministrationPendingContent(
    state: LocalAdministrationWorkspace,
    controller: LocalAdministrationController,
    token: NavigationToken,
) {
    val command = state.displayedOriginal
    val pending = state.pending
    // Keep reviewed state stable across PREPARED -> APPLIED transitions so the operator is never forced to re-check.
    var reviewed by remember(command?.requestId) { mutableStateOf(false) }

    Text(
        posText(Res.string.pos_admin_new_actions_wait_until_your_prior_re_en, Res.string.pos_admin_new_actions_wait_until_your_prior_re_ar),
        style = MaterialTheme.typography.bodySmall,
        color = Muted,
    )
    state.pendingProblem?.let { Notice(localProblem(it), caution = true, code = "POS-ADM-007", screen = "administration.pending.components") }
    state.operationProblem?.let { Notice(localProblem(it), caution = true, code = "POS-ADM-006", screen = "administration.pending.components") }
    if (state.originalDetailsRestricted) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Notice(
                posText(Res.string.pos_admin_access_to_the_saved_request_details_en, Res.string.pos_admin_access_to_the_saved_request_details_ar),
                caution = true,
                code = "POS-ADM-005",
                screen = "administration.pending.components",
                modifier = Modifier.weight(1f),
            )
            state.original?.requestId?.let { requestId ->
                PosInfoDetailsButton(
                    title = posText(Res.string.pos_admin_request_support_details_en, Res.string.pos_admin_request_support_details_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(
                            label = posText(Res.string.pos_admin_request_id_en, Res.string.pos_admin_request_id_ar),
                            value = requestId.value,
                        ),
                    ),
                    closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                    copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
                    copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
                )
            }
        }
    } else if (command == null) {
        if (state.pendingLoaded && state.pendingProblem == null) {
            Text(
                posText(Res.string.pos_admin_no_unacknowledged_request_for_this_e_en, Res.string.pos_admin_no_unacknowledged_request_for_this_e_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        } else {
            Notice(
                posText(Res.string.pos_admin_recovery_has_not_established_a_clear_en, Res.string.pos_admin_recovery_has_not_established_a_clear_ar),
                caution = true, code = "POS-ADM-004", screen = "administration.pending.components")
        }
    } else {
        val targetFallback = defaultAdminTargetFallback(command.action)
        val targetDisplayName = remember(state.view, command.targetId, targetFallback) {
            state.view?.accountDetail?.account?.takeIf { it.actorId == command.targetId }?.login?.value
                ?: state.view?.accounts?.firstOrNull { it.actorId == command.targetId }?.login?.value
                ?: targetFallback
        }
        AdministrationRequest(
            command = command,
            targetDisplayName = targetDisplayName,
            operatorId = controller.operatorId.value,
            receiptDigest = pending?.receipt?.requestDigest?.value,
            resultingAccountRevision = pending?.receipt?.resultingAccountRevision?.value?.toString(),
        )
        Text(
            when (pending?.phase) {
                LocalAdministrationPhase.PREPARED -> posText(Res.string.pos_admin_last_observed_prepared_locally_not_a_en, Res.string.pos_admin_last_observed_prepared_locally_not_a_ar)
                LocalAdministrationPhase.DISPATCHED -> posText(Res.string.pos_admin_dispatch_was_retained_outcome_may_be_en, Res.string.pos_admin_dispatch_was_retained_outcome_may_be_ar)
                LocalAdministrationPhase.APPLIED -> posText(Res.string.pos_admin_original_action_applied_this_is_hist_en, Res.string.pos_admin_original_action_applied_this_is_hist_ar)
                LocalAdministrationPhase.CANCELLED -> posText(Res.string.pos_admin_original_id_cancelled_without_applyi_en, Res.string.pos_admin_original_id_cancelled_without_applyi_ar)
                null -> posText(Res.string.pos_admin_preparation_result_is_unresolved_kee_en, Res.string.pos_admin_preparation_result_is_unresolved_kee_ar)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (pending?.phase == LocalAdministrationPhase.APPLIED && pending.receipt == null) {
            Notice(
                posText(Res.string.pos_admin_the_exact_applied_response_is_retain_en, Res.string.pos_admin_the_exact_applied_response_is_retain_ar),
            )
        }
        if (pending?.cancellationRequested == true && !pending.terminal) {
            Notice(
                posText(Res.string.pos_admin_cancellation_was_requested_not_prove_en, Res.string.pos_admin_cancellation_was_requested_not_prove_ar),
                caution = true, code = "POS-ADM-003", screen = "administration.pending.components")
        }
        if (command.targetId == controller.operatorId) {
            Notice(
                posText(Res.string.pos_admin_you_selected_your_own_account_reset_en, Res.string.pos_admin_you_selected_your_own_account_reset_ar),
                caution = true, code = "POS-ADM-002", screen = "administration.pending.components")
        }
        if (command.action.requiresNewPassword) {
            Notice(
                posText(Res.string.pos_admin_a_dispatched_password_bearing_reques_en, Res.string.pos_admin_a_dispatched_password_bearing_reques_ar),
            )
        }
        AdministrationCheck(
            posText(Res.string.pos_admin_i_reviewed_this_exact_action_target_en, Res.string.pos_admin_i_reviewed_this_exact_action_target_ar),
            reviewed,
            enabled = !state.working,
        ) { reviewed = it }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { controller.recover(token) },
            enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.touchTarget(),
        ) {
            Text(posText(Res.string.pos_admin_recover_reload_saved_request_en, Res.string.pos_admin_recover_reload_saved_request_ar))
        }
        if (command != null) {
            if (state.preparationUncertain) {
                OutlinedButton(
                    onClick = { controller.retryPreparation(token) },
                    enabled = !state.working,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_admin_retry_exact_preparation_only_en, Res.string.pos_admin_retry_exact_preparation_only_ar))
                }
            }
            if (state.canSubmit) {
                PosPrimaryButton(
                    text = if (command.action.requiresNewPassword) {
                        posText(Res.string.pos_admin_enter_new_password_and_confirm_en, Res.string.pos_admin_enter_new_password_and_confirm_ar)
                    } else {
                        posText(Res.string.pos_admin_confirm_original_action_en, Res.string.pos_admin_confirm_original_action_ar)
                    },
                    onClick = {
                        if (command.action.requiresNewPassword) controller.openPasswordEntry(token) else controller.submit(token)
                    },
                    enabled = reviewed && !state.passwordEntryOpen,
                )
            }
            if (pending?.terminal != true) {
                OutlinedButton(
                    onClick = { controller.cancel(token) },
                    enabled = reviewed && !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_admin_cancel_original_id_never_undo_applie_en, Res.string.pos_admin_cancel_original_id_never_undo_applie_ar))
                }
            }
            if (pending?.terminal == true) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_admin_acknowledge_this_outcome_en, Res.string.pos_admin_acknowledge_this_outcome_ar),
                    onClick = { controller.acknowledge(token) },
                    enabled = !state.working && state.operationProblem == null,
                )
            }
        }
    }
}

@Composable
private fun defaultAdminTargetFallback(action: LocalAdministrationAction): String =
    if (action == LocalAdministrationAction.REVOKE_DEVICE) {
        posText(Res.string.pos_admin_device_en, Res.string.pos_admin_device_ar)
    } else {
        posText(Res.string.pos_w18_adm_account_fallback_en, Res.string.pos_w18_adm_account_fallback_ar)
    }

@Composable
private fun AdministrationRequest(
    command: LocalAdministrationCommand,
    targetDisplayName: String? = null,
    operatorId: String? = null,
    receiptDigest: String? = null,
    resultingAccountRevision: String? = null,
) {
    val resolvedTargetName = targetDisplayName?.takeIf { it.isNotBlank() }
        ?: defaultAdminTargetFallback(command.action)
    val technicalEntries = buildList {
        add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_request_id_en, Res.string.pos_admin_request_id_ar), command.requestId.value))
        operatorId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_original_operator_id_en, Res.string.pos_admin_original_operator_id_ar), it)) }
        add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_exact_target_id_en, Res.string.pos_admin_exact_target_id_ar), command.targetId.value))
        add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_expected_account_admission_revision_en, Res.string.pos_admin_expected_account_admission_revision_ar), command.expectedRevision.value.toString()))
        command.sessionId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_exact_session_id_en, Res.string.pos_admin_exact_session_id_ar), it.value)) }
        command.expectedCredentialRevision?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_expected_credential_revision_en, Res.string.pos_admin_expected_credential_revision_ar), it.value.toString())) }
        command.activationRevisions?.let { expected ->
            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_expected_activated_policy_revision_en, Res.string.pos_admin_expected_activated_policy_revision_ar), expected.policy.value.toString()))
            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_expected_authentication_configuratio_en, Res.string.pos_admin_expected_authentication_configuratio_ar), expected.configuration.value.toString()))
        }
        command.reactivationRevisions?.let { expected ->
            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_expected_credential_revision_en, Res.string.pos_admin_expected_credential_revision_ar), expected.credential.value.toString()))
            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_expected_activated_policy_revision_en, Res.string.pos_admin_expected_activated_policy_revision_ar), expected.policy.value.toString()))
            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_expected_authentication_configuratio_en, Res.string.pos_admin_expected_authentication_configuratio_ar), expected.configuration.value.toString()))
        }
        receiptDigest?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_original_receipt_digest_en, Res.string.pos_admin_original_receipt_digest_ar), it)) }
        resultingAccountRevision?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_originally_resulting_account_revisio_en, Res.string.pos_admin_originally_resulting_account_revisio_ar), it)) }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ReviewField(
                posText(Res.string.pos_admin_action_en, Res.string.pos_admin_action_ar),
                when (command.action) {
                    LocalAdministrationAction.ACTIVATE_ACCOUNT -> posText(Res.string.pos_admin_establish_first_credential_and_enabl_en, Res.string.pos_admin_establish_first_credential_and_enabl_ar)
                    LocalAdministrationAction.REACTIVATE_ACCOUNT -> posText(Res.string.pos_admin_reactivate_this_branch_account_requi_en, Res.string.pos_admin_reactivate_this_branch_account_requi_ar)
                    LocalAdministrationAction.DISABLE_ACCOUNT -> posText(Res.string.pos_admin_disable_this_branch_account_en, Res.string.pos_admin_disable_this_branch_account_ar)
                    LocalAdministrationAction.REVOKE_SESSION -> posText(Res.string.pos_admin_revoke_the_selected_retained_session_en, Res.string.pos_admin_revoke_the_selected_retained_session_ar)
                    LocalAdministrationAction.RESET_CREDENTIAL -> posText(Res.string.pos_admin_establish_reset_credential_and_revok_en, Res.string.pos_admin_establish_reset_credential_and_revok_ar)
                    LocalAdministrationAction.REVOKE_DEVICE -> posText(Res.string.pos_admin_revoke_this_device_s_branch_admissio_en, Res.string.pos_admin_revoke_this_device_s_branch_admissio_ar)
                },
                code = false,
            )
            ReviewField(
                posText(Res.string.pos_admin_target_account_or_device_en, Res.string.pos_admin_target_account_or_device_ar),
                resolvedTargetName,
                code = false,
            )
        }
        PosInfoDetailsButton(
            title = posText(Res.string.pos_admin_request_support_details_en, Res.string.pos_admin_request_support_details_ar),
            subtitle = resolvedTargetName,
            entries = technicalEntries,
            closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
            copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
            copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
        )
    }
    command.activationRevisions?.let {
        Notice(
            posText(Res.string.pos_admin_this_activates_only_this_disabled_ac_en, Res.string.pos_admin_this_activates_only_this_disabled_ac_ar),
        )
    }
    command.reactivationRevisions?.let {
        Notice(
            posText(Res.string.pos_admin_this_is_a_newer_explicit_resolution_en, Res.string.pos_admin_this_is_a_newer_explicit_resolution_ar),
        )
    }
}

@Composable
internal fun AdministrationPassword(
    command: LocalAdministrationCommand,
    dismiss: () -> Unit,
    submit: (CharArray) -> Unit,
    targetDisplayName: String? = null,
) {
    // Transient Compose strings, not saveable state. JVM/OS input buffers cannot be promised wiped.
    var password by remember(command.requestId) { mutableStateOf("") }
    var confirmation by remember(command.requestId) { mutableStateOf("") }
    val first = remember(command.requestId) { FocusRequester() }
    val valid = password.length in 4..1024 && password == confirmation
    fun clear() { password = ""; confirmation = "" }
    fun confirm() {
        if (!valid) return
        val input = password.toCharArray()
        clear()
        try { submit(input) } finally { input.fill('\u0000') }
    }
    DisposableEffect(command.requestId) { onDispose { clear() } }
    LaunchedEffect(command.requestId) { first.requestFocus() }
    AlertDialog(
        onDismissRequest = { clear(); dismiss() },
        title = { Text(posText(Res.string.pos_admin_confirm_credential_reset_activation_en, Res.string.pos_admin_confirm_credential_reset_activation_ar)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AdministrationRequest(command, targetDisplayName = targetDisplayName)
                Text(
                    if (command.action == LocalAdministrationAction.ACTIVATE_ACCOUNT) {
                        posText(Res.string.pos_admin_the_transient_password_establishes_t_en, Res.string.pos_admin_the_transient_password_establishes_t_ar)
                    } else {
                        posText(Res.string.pos_admin_the_new_password_is_transient_and_no_en, Res.string.pos_admin_the_new_password_is_transient_and_no_ar)
                    },
                )
                PosPasswordField(
                    value = password,
                    onValueChange = { if (it.length <= 1024) password = it },
                    label = posText(Res.string.pos_admin_new_password_4_1024_characters_en, Res.string.pos_admin_new_password_4_1024_characters_ar),
                    modifier = Modifier.fillMaxWidth().focusRequester(first),
                )
                PosPasswordField(
                    value = confirmation,
                    onValueChange = { if (it.length <= 1024) confirmation = it },
                    label = posText(Res.string.pos_admin_repeat_new_password_en, Res.string.pos_admin_repeat_new_password_ar),
                    errorText = if (confirmation.isNotEmpty() && password != confirmation) {
                        posText(Res.string.pos_admin_passwords_do_not_match_en, Res.string.pos_admin_passwords_do_not_match_ar)
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { confirm() }, enabled = valid, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_admin_confirm_this_reset_once_en, Res.string.pos_admin_confirm_this_reset_once_ar))
            }
        },
        dismissButton = {
            TextButton(onClick = { clear(); dismiss() }, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_admin_close_password_entry_keep_prepared_r_en, Res.string.pos_admin_close_password_entry_keep_prepared_r_ar))
            }
        },
    )
}

@Composable
internal fun AdministrationCheck(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    PosCheckboxRow(label = label, checked = checked, onCheckedChange = change, enabled = enabled)
}
