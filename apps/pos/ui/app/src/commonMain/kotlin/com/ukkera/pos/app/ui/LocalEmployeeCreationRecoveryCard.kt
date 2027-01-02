package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ukkera.pos.app.setup.Consent
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAdministrationController
import com.ukkera.pos.app.LocalAdministrationWorkspace
import com.ukkera.pos.app.LocalEmployeeCreationObservation
import com.ukkera.pos.app.LocalEmployeeCreationPhase
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

/** The navigation entry owns the request and asynchronous work. This card owns no originals,
 * passwords or saved state, and cannot turn an observed absence into a fresh submission. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalEmployeeCreationRecoveryCard(controller: LocalAdministrationController,
    state: LocalAdministrationWorkspace, token: NavigationToken) {
    val creation = state.creation
    val selected = creation.displayed
    val enabled = !state.working && !state.passwordEntryOpen && !creation.passwordEntryOpen && creation.target == null
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SectionHeading(posText(Res.string.pos_admin_employee_creation_recovery_en, Res.string.pos_admin_employee_creation_recovery_ar))
        Text(posText(Res.string.pos_admin_this_device_retains_the_exact_origin_en, Res.string.pos_admin_this_device_retains_the_exact_origin_ar),
            style = MaterialTheme.typography.bodySmall)
        creation.problem?.let { Notice(localProblem(it), caution = true, code = "POS-ADM-018", screen = "employee.creation.recovery.card") }
        when (creation.observation) {
            LocalEmployeeCreationObservation.NOT_OBSERVED -> Notice(posText(Res.string.pos_admin_no_result_was_observed_at_the_protec_en, Res.string.pos_admin_no_result_was_observed_at_the_protec_ar), caution = true, code = "POS-ADM-017", screen = "employee.creation.recovery.card")
            LocalEmployeeCreationObservation.PREPARED_REMOVED -> Notice(posText(Res.string.pos_admin_the_prepared_request_was_removed_loc_en, Res.string.pos_admin_the_prepared_request_was_removed_loc_ar))
            LocalEmployeeCreationObservation.TERMINAL_ACKNOWLEDGED -> Notice(posText(Res.string.pos_admin_the_terminal_local_record_was_acknow_en, Res.string.pos_admin_the_terminal_local_record_was_acknow_ar))
            null -> Unit
        }
        if (selected != null) {
            val original = selected.original
            val requested = remember(original) { original.copyRequestedDefinition() }
            ReviewField(posText(Res.string.pos_admin_requested_login_en, Res.string.pos_admin_requested_login_ar), requested.definition.login.value, code = false)
            ReviewField(posText(Res.string.pos_admin_retained_phase_en, Res.string.pos_admin_retained_phase_ar), creationPhase(selected.phase), code = false)
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b6_adm_technical_details_en, Res.string.pos_w12_b6_adm_technical_details_ar),
                initiallyExpanded = false,
            ) {
                ScopeDetails(original.scope)
                ReviewField(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), original.requestId.value)
                ReviewField(posText(Res.string.pos_admin_original_creator_en, Res.string.pos_admin_original_creator_ar), original.operatorId.value)
                ReviewField(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), original.actorId.value)
                ReviewField(posText(Res.string.pos_admin_original_content_digest_en, Res.string.pos_admin_original_content_digest_ar), original.contentDigest.value)
                ReviewField(
                    posText(Res.string.pos_admin_stop_requested_en, Res.string.pos_admin_stop_requested_ar),
                    if (selected.stopRequested) posText(Res.string.pos_admin_yes_en, Res.string.pos_admin_yes_ar) else posText(Res.string.pos_admin_no_en, Res.string.pos_admin_no_ar),
                    code = false,
                )
            }
            if (selected.phase == LocalEmployeeCreationPhase.PREPARED) {
                val definition = requested.definition
                val sortedAdmittedDevices = remember(definition.admittedDeviceIds) {
                    definition.admittedDeviceIds.sortedBy { it.value }.joinToString("\n") { it.value }
                }
                ReviewField(posText(Res.string.pos_admin_all_admitted_employee_devices_en, Res.string.pos_admin_all_admitted_employee_devices_ar),
                    sortedAdmittedDevices)
                definition.policy.grants.forEachIndexed { index, grant -> GrantDetails(index, grant, humanLabels = true) }
                if (definition.policy.grants.isEmpty()) Notice(posText(Res.string.pos_admin_no_business_grants_requested_en, Res.string.pos_admin_no_business_grants_requested_ar), info = true)
                PolicyConfigurationDetails(definition.policy, definition.tokenPolicy)
                ReviewField(posText(Res.string.pos_admin_initial_password_requested_en, Res.string.pos_admin_initial_password_requested_ar),
                    if (requested.credentialWasProvided) posText(Res.string.pos_admin_yes_transient_entry_at_confirmation_en, Res.string.pos_admin_yes_transient_entry_at_confirmation_ar)
                    else posText(Res.string.pos_admin_no_initial_password_en, Res.string.pos_admin_no_initial_password_ar))
                var confirmed by remember(selected) { mutableStateOf(false) }
                Consent(posText(Res.string.pos_admin_i_reviewed_this_complete_saved_defin_en, Res.string.pos_admin_i_reviewed_this_complete_saved_defin_ar),
                    confirmed, enabled) { confirmed = it }
                Button(onClick = {
                    confirmed = false
                    if (requested.credentialWasProvided) controller.openCreationPasswordEntry(token)
                    else controller.submitCreation(token)
                }, enabled = enabled && creation.canSubmit && confirmed, modifier = Modifier.touchTarget()) {
                    Text(if (requested.credentialWasProvided) posText(Res.string.pos_admin_enter_initial_password_and_confirm_en, Res.string.pos_admin_enter_initial_password_and_confirm_ar)
                    else posText(Res.string.pos_admin_submit_this_original_once_without_a_en, Res.string.pos_admin_submit_this_original_once_without_a_ar))
                }
            }
            when (selected.phase) {
                LocalEmployeeCreationPhase.PREPARED -> Notice(posText(Res.string.pos_admin_this_request_is_prepared_locally_rem_en, Res.string.pos_admin_this_request_is_prepared_locally_rem_ar))
                LocalEmployeeCreationPhase.DISPATCHED -> Notice(posText(Res.string.pos_admin_dispatch_was_attempted_keep_the_orig_en, Res.string.pos_admin_dispatch_was_attempted_keep_the_orig_ar), caution = true, code = "POS-ADM-016", screen = "employee.creation.recovery.card")
                LocalEmployeeCreationPhase.APPLIED -> Notice(posText(Res.string.pos_admin_the_retained_original_was_applied_th_en, Res.string.pos_admin_the_retained_original_was_applied_th_ar))
                LocalEmployeeCreationPhase.CANCELLED -> Notice(posText(Res.string.pos_admin_the_master_retained_a_cancellation_f_en, Res.string.pos_admin_the_master_retained_a_cancellation_f_ar))
                LocalEmployeeCreationPhase.IDENTITY_CONFLICT -> Notice(posText(Res.string.pos_admin_the_original_identity_conflicts_with_en, Res.string.pos_admin_the_original_identity_conflicts_with_ar), caution = true, code = "POS-ADM-015", screen = "employee.creation.recovery.card")
            }
        } else if (creation.loaded && creation.original == null && creation.problem == null) {
            Text(posText(Res.string.pos_admin_no_saved_employee_creation_request_o_en, Res.string.pos_admin_no_saved_employee_creation_request_o_ar))
        } else if (creation.original != null) {
            Notice(posText(Res.string.pos_admin_an_original_is_retained_for_recovery_en, Res.string.pos_admin_an_original_is_retained_for_recovery_ar), caution = true, code = "POS-ADM-014", screen = "employee.creation.recovery.card")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { controller.reloadCreation(token) }, enabled = enabled,
                modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_admin_reload_saved_request_en, Res.string.pos_admin_reload_saved_request_ar)) }
            if (creation.original != null && selected == null) OutlinedButton(
                onClick = { controller.retryCreationPreparation(token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_admin_reconcile_local_preparation_of_this_en, Res.string.pos_admin_reconcile_local_preparation_of_this_ar))
            }
            if (creation.original != null) OutlinedButton(onClick = { controller.recoverCreation(token) }, enabled = enabled,
                modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_admin_look_up_original_result_en, Res.string.pos_admin_look_up_original_result_ar)) }
            if (selected != null && !selected.terminal && !selected.stopRequested) OutlinedButton(
                onClick = { controller.stopCreation(token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
                Text(if (selected.phase == LocalEmployeeCreationPhase.PREPARED)
                    posText(Res.string.pos_admin_remove_prepared_request_locally_en, Res.string.pos_admin_remove_prepared_request_locally_ar)
                else posText(Res.string.pos_admin_save_stop_request_en, Res.string.pos_admin_save_stop_request_ar))
            }
            if (selected != null && selected.phase == LocalEmployeeCreationPhase.DISPATCHED && selected.stopRequested) OutlinedButton(
                onClick = { controller.cancelCreation(token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_admin_request_cancellation_on_master_en, Res.string.pos_admin_request_cancellation_on_master_ar))
            }
            if (selected?.terminal == true) OutlinedButton(onClick = { controller.acknowledgeCreation(token) },
                enabled = enabled, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_admin_acknowledge_terminal_local_record_en, Res.string.pos_admin_acknowledge_terminal_local_record_ar))
            }
        }
    }
}

@Composable
private fun creationPhase(phase: LocalEmployeeCreationPhase): String = when (phase) {
    LocalEmployeeCreationPhase.PREPARED -> posText(Res.string.pos_admin_prepared_locally_en, Res.string.pos_admin_prepared_locally_ar)
    LocalEmployeeCreationPhase.DISPATCHED -> posText(Res.string.pos_admin_dispatch_attempted_original_retained_en, Res.string.pos_admin_dispatch_attempted_original_retained_ar)
    LocalEmployeeCreationPhase.APPLIED -> posText(Res.string.pos_admin_applied_original_en, Res.string.pos_admin_applied_original_ar)
    LocalEmployeeCreationPhase.IDENTITY_CONFLICT -> posText(Res.string.pos_admin_original_identity_conflict_en, Res.string.pos_admin_original_identity_conflict_ar)
    LocalEmployeeCreationPhase.CANCELLED -> posText(Res.string.pos_admin_cancellation_retained_by_master_en, Res.string.pos_admin_cancellation_retained_by_master_ar)
}

