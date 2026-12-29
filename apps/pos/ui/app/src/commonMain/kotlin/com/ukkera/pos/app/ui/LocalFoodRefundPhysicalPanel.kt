package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

/** Separate accepted FOOD liability and same-paying-cashier reads; no supervisor/retail alias. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoodRefundPhysicalReadPanel(state: LocalRetailWorkspace, controller: LocalRetailPhysicalController,
    token: NavigationToken, enabled: Boolean) {
    SectionHeading(posText(Res.string.pos_food_current_accepted_food_liability_en, Res.string.pos_food_current_accepted_food_liability_ar))
    state.foodRefundId?.let { IdentifierText(posText(Res.string.pos_food_accepted_refund_en, Res.string.pos_food_accepted_refund_ar), it.value) }
    OutlinedButton(onClick = { controller.loadFoodRefund(token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
        Text(posText(Res.string.pos_food_read_actual_accepted_dues_and_own_ex_en, Res.string.pos_food_read_actual_accepted_dues_and_own_ex_ar))
    }
    state.foodRefund?.let { context ->
        IdentifierText(posText(Res.string.pos_food_original_food_order_en, Res.string.pos_food_original_food_order_ar), context.orderId.value)
        Text(posText(Res.string.pos_food_original_quoted_total_not_refund_val_en, Res.string.pos_food_original_quoted_total_not_refund_val_ar, retailMoney(context.originalQuotedTotal)))
        Text(posText(Res.string.pos_food_actual_collected_tender_recorded_ref_en, Res.string.pos_food_actual_collected_tender_recorded_ref_ar, retailMoney(context.collected), retailMoney(context.refunded), retailMoney(context.due)))
        if (context.dues.isEmpty()) Notice(posText(Res.string.pos_food_no_actual_tender_due_is_present_in_t_en, Res.string.pos_food_no_actual_tender_due_is_present_in_t_ar))
        context.dues.forEach { due -> key(due.originalPaymentId.value) {
            IdentifierText(posText(Res.string.pos_food_authentic_original_payment_en, Res.string.pos_food_authentic_original_payment_ar), due.originalPaymentId.value)
            Text("\u2066${retailMoney(due.amount)} · ${due.tender}\u2069", style = MaterialTheme.typography.titleMedium)
            if (due.unresolved) Notice(posText(Res.string.pos_food_an_earlier_payout_attempt_is_unresol_en, Res.string.pos_food_an_earlier_payout_attempt_is_unresol_ar), caution = true, code = "POS-FOD-015", screen = "food.refund.physical.panel")
            if (due.tender != "CASH") Notice(posText(Res.string.pos_food_this_first_lane_supports_authentic_o_en, Res.string.pos_food_this_first_lane_supports_authentic_o_ar), info = true)
            OutlinedButton(onClick = { controller.prepareFoodRefund(due.originalPaymentId, token) },
                enabled = enabled && !due.unresolved && due.tender == "CASH", modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_food_prepare_one_refund_of_this_actual_du_en, Res.string.pos_food_prepare_one_refund_of_this_actual_du_ar))
            }
        } }
        context.ownRecoveries.forEach { recovery -> key(recovery.attemptId.value) {
            IdentifierText(posText(Res.string.pos_food_own_existing_payout_attempt_en, Res.string.pos_food_own_existing_payout_attempt_ar), recovery.attemptId.value)
            IdentifierText(posText(Res.string.pos_food_original_paying_session_en, Res.string.pos_food_original_paying_session_ar), recovery.cashSessionId.value)
            IdentifierText(posText(Res.string.pos_food_original_observation_id_en, Res.string.pos_food_original_observation_id_ar), recovery.recordingOperationId.value)
            IdentifierText(posText(Res.string.pos_food_fixed_resolution_id_en, Res.string.pos_food_fixed_resolution_id_ar), recovery.resolutionOperationId.value)
            Text("\u2066${retailMoney(recovery.amount)} · ${recovery.status}\u2069")
            OutlinedButton(onClick = { controller.recoverFoodRefund(recovery, token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_food_read_this_exact_attempt_never_repeat_en, Res.string.pos_food_read_this_exact_attempt_never_repeat_ar))
            }
        } }
        if (context.dues.any { it.unresolved } && context.ownRecoveries.isEmpty()) Notice(posText(Res.string.pos_food_no_genuine_own_native_slot_selector_en, Res.string.pos_food_no_genuine_own_native_slot_selector_ar), caution = true, code = "POS-FOD-014", screen = "food.refund.physical.panel")
    }
    SectionHeading(posText(Res.string.pos_food_own_food_payout_pending_separate_rep_en, Res.string.pos_food_own_food_payout_pending_separate_rep_ar))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { controller.loadPending(token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_food_read_own_original_payout_pending_en, Res.string.pos_food_read_own_original_payout_pending_ar))
        }
        OutlinedButton(onClick = { controller.loadPending(token, resolutions = true) }, enabled = enabled, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_food_read_own_resolution_payout_pending_en, Res.string.pos_food_read_own_resolution_payout_pending_ar))
        }
        if (state.nextFactAfter != null) OutlinedButton(onClick = { controller.loadPending(token, next = true) }, enabled = enabled, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_food_next_page_of_this_same_scan_en, Res.string.pos_food_next_page_of_this_same_scan_ar))
        }
    }
    if (state.pendingLoaded) Text(posText(Res.string.pos_food_these_are_own_payout_facts_only_the_en, Res.string.pos_food_these_are_own_payout_facts_only_the_ar))
    state.facts.forEach { value -> key(value.recordingOperationId?.value ?: value.operationId.value) {
        RetailProgress(value)
        RetailApplicationAction(value, controller, token, enabled)
        OutlinedButton(onClick = { controller.readFoodRefundOriginalOf(value, token) },
            enabled = enabled && controller.canPrepareOwnApplication(value), modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_food_read_its_own_immutable_original_no_s_en, Res.string.pos_food_read_its_own_immutable_original_no_s_ar))
        }
    } }
    SectionHeading(posText(Res.string.pos_food_same_id_recovery_same_paying_cashier_en, Res.string.pos_food_same_id_recovery_same_paying_cashier_ar))
    RetailInput(state.recoveryId, posText(Res.string.pos_food_existing_food_payout_fact_or_saved_o_en, Res.string.pos_food_existing_food_payout_fact_or_saved_o_ar), enabled) {
        controller.changeInput(LocalRetailInput.RECOVERY_ID, it, token)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { controller.recoverInput(token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_food_read_own_payout_sql_progress_only_en, Res.string.pos_food_read_own_payout_sql_progress_only_ar))
        }
        OutlinedButton(onClick = { controller.readFoodRefundOriginal(token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_food_read_own_immutable_original_for_reso_en, Res.string.pos_food_read_own_immutable_original_for_reso_ar))
        }
        if (state.foodRefundOriginalId != null) OutlinedButton(onClick = { controller.readFoodRefundOriginal(token, fresh = true) }, enabled = enabled,
            modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_food_fresh_read_of_the_same_original_en, Res.string.pos_food_fresh_read_of_the_same_original_ar)) }
    }
    state.progress?.takeIf { controller.canPrepareOwnApplication(it) }?.let { value ->
        OutlinedButton(onClick = { controller.readFoodRefundOriginalOf(value, token) }, enabled = enabled, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_food_read_this_progress_s_original_paying_en, Res.string.pos_food_read_this_progress_s_original_paying_ar))
        }
    }
    state.foodRefundOriginal?.let { selected ->
        Notice(posText(Res.string.pos_food_authenticated_own_original_read_data_en, Res.string.pos_food_authenticated_own_original_read_data_ar))
        RetailInstructionDetails(selected.display)
        RetailValues(selected.original.reviewValues)
        RetailApplicationAction(selected.original, controller, token, enabled)
        selected.resolution?.let { resolution ->
            RetailProgress(resolution)
            RetailValues(resolution.reviewValues)
            RetailApplicationAction(resolution, controller, token, enabled)
        }
        if (selected.original.originalUnknown && selected.resolution == null) {
            Notice(posText(Res.string.pos_food_retain_actual_evidence_about_the_old_en, Res.string.pos_food_retain_actual_evidence_about_the_old_ar), info = true)
            RetailObservationEditor(selected.display, state.observation, enabled, resolution = true,
                choose = { controller.chooseObservation(it, token) }, change = { field, value -> controller.changeInput(field, value, token) },
                confirm = { controller.confirmObservation(it, token) })
            Button(onClick = { controller.resolve(token) }, enabled = enabled && state.observation.confirmed, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_food_prepare_same_cashier_fixed_id_resolu_en, Res.string.pos_food_prepare_same_cashier_fixed_id_resolu_ar))
            }
        }
    }
}
