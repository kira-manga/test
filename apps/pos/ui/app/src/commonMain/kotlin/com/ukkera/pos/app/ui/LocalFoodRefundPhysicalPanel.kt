package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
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
    SectionHeading(posText(Res.string.pos_w12_b5_refund_heading_en, Res.string.pos_w12_b5_refund_heading_ar))
    OutlinedButton(onClick = { controller.loadFoodRefund(token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
        Text(posText(Res.string.pos_w12_b5_refund_refresh_en, Res.string.pos_w12_b5_refund_refresh_ar))
    }
    state.foodRefund?.let { context ->
        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
            Text(posText(Res.string.pos_food_original_quoted_total_not_refund_val_en, Res.string.pos_food_original_quoted_total_not_refund_val_ar, retailMoney(context.originalQuotedTotal)), style = MaterialTheme.typography.bodySmall, color = Muted)
            Text(posText(Res.string.pos_food_actual_collected_tender_recorded_ref_en, Res.string.pos_food_actual_collected_tender_recorded_ref_ar, retailMoney(context.collected), retailMoney(context.refunded), retailMoney(context.due)), style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
        if (context.dues.isEmpty()) Notice(posText(Res.string.pos_food_no_actual_tender_due_is_present_in_t_en, Res.string.pos_food_no_actual_tender_due_is_present_in_t_ar))
        context.dues.forEach { due -> key(due.originalPaymentId.value) {
            PosCard(padding = PaddingValues(14.dp)) {
                Text("\u2066${retailMoney(due.amount)} · ${due.tender}\u2069", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                if (due.unresolved) Notice(posText(Res.string.pos_food_an_earlier_payout_attempt_is_unresol_en, Res.string.pos_food_an_earlier_payout_attempt_is_unresol_ar), caution = true, code = "POS-FOD-015", screen = "food.refund.physical.panel")
                if (due.tender != "CASH") Notice(posText(Res.string.pos_food_this_first_lane_supports_authentic_o_en, Res.string.pos_food_this_first_lane_supports_authentic_o_ar), info = true)
                Button(onClick = { controller.prepareFoodRefund(due.originalPaymentId, token) },
                    enabled = enabled && !due.unresolved && due.tender == "CASH", shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_w12_b5_refund_prepare_cash_en, Res.string.pos_w12_b5_refund_prepare_cash_ar))
                }
            }
        } }
        context.ownRecoveries.forEach { recovery -> key(recovery.attemptId.value) {
            PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                Text("\u2066${retailMoney(recovery.amount)} · ${recovery.status}\u2069", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                OutlinedButton(onClick = { controller.recoverFoodRefund(recovery, token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_w12_b5_refund_resume_en, Res.string.pos_w12_b5_refund_resume_ar))
                }
            }
        } }
        if (context.dues.any { it.unresolved } && context.ownRecoveries.isEmpty()) Notice(posText(Res.string.pos_food_no_genuine_own_native_slot_selector_en, Res.string.pos_food_no_genuine_own_native_slot_selector_ar), caution = true, code = "POS-FOD-014", screen = "food.refund.physical.panel")
    }
    SectionHeading(posText(Res.string.pos_w12_b5_pending_payouts_heading_en, Res.string.pos_w12_b5_pending_payouts_heading_ar))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { controller.loadPending(token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_w12_b5_pending_refunds_en, Res.string.pos_w12_b5_pending_refunds_ar))
        }
        OutlinedButton(onClick = { controller.loadPending(token, resolutions = true) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_w12_b5_pending_adjustments_en, Res.string.pos_w12_b5_pending_adjustments_ar))
        }
        if (state.nextFactAfter != null) OutlinedButton(onClick = { controller.loadPending(token, next = true) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_w12_b5_next_page_en, Res.string.pos_w12_b5_next_page_ar))
        }
    }
    if (state.pendingLoaded) Text(posText(Res.string.pos_food_these_are_own_payout_facts_only_the_en, Res.string.pos_food_these_are_own_payout_facts_only_the_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
    state.facts.forEach { value -> key(value.recordingOperationId?.value ?: value.operationId.value) {
        RetailProgress(value)
        RetailApplicationAction(value, controller, token, enabled)
        OutlinedButton(onClick = { controller.readFoodRefundOriginalOf(value, token) },
            enabled = enabled && controller.canPrepareOwnApplication(value), shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_w12_b5_open_saved_refund_en, Res.string.pos_w12_b5_open_saved_refund_ar))
        }
    } }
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
            Button(onClick = { controller.resolve(token) }, enabled = enabled && state.observation.confirmed, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w12_b5_prepare_adjustment_en, Res.string.pos_w12_b5_prepare_adjustment_ar))
            }
        }
    }
    ExpandableDetailsSection(
        title = posText(Res.string.pos_w12_b5_support_reconciliation_recovery_en, Res.string.pos_w12_b5_support_reconciliation_recovery_ar),
        subtitle = posText(Res.string.pos_w12_b5_support_reconciliation_recovery_sub_en, Res.string.pos_w12_b5_support_reconciliation_recovery_sub_ar),
        initiallyExpanded = false,
    ) {
        state.foodRefundId?.let { IdentifierText(posText(Res.string.pos_food_accepted_refund_en, Res.string.pos_food_accepted_refund_ar), it.value) }
        state.foodRefund?.let { context ->
            IdentifierText(posText(Res.string.pos_food_original_food_order_en, Res.string.pos_food_original_food_order_ar), context.orderId.value)
            context.dues.forEach { due ->
                IdentifierText(posText(Res.string.pos_food_authentic_original_payment_en, Res.string.pos_food_authentic_original_payment_ar), due.originalPaymentId.value)
            }
            context.ownRecoveries.forEach { recovery ->
                IdentifierText(posText(Res.string.pos_food_own_existing_payout_attempt_en, Res.string.pos_food_own_existing_payout_attempt_ar), recovery.attemptId.value)
                IdentifierText(posText(Res.string.pos_food_original_paying_session_en, Res.string.pos_food_original_paying_session_ar), recovery.cashSessionId.value)
                IdentifierText(posText(Res.string.pos_food_original_observation_id_en, Res.string.pos_food_original_observation_id_ar), recovery.recordingOperationId.value)
                IdentifierText(posText(Res.string.pos_food_fixed_resolution_id_en, Res.string.pos_food_fixed_resolution_id_ar), recovery.resolutionOperationId.value)
            }
        }
        RetailInput(state.recoveryId, posText(Res.string.pos_w12_b5_recovery_id_input_label_en, Res.string.pos_w12_b5_recovery_id_input_label_ar), enabled) {
            controller.changeInput(LocalRetailInput.RECOVERY_ID, it, token)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { controller.recoverInput(token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w12_b5_check_payout_status_en, Res.string.pos_w12_b5_check_payout_status_ar))
            }
            OutlinedButton(onClick = { controller.readFoodRefundOriginal(token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w12_b5_open_saved_refund_en, Res.string.pos_w12_b5_open_saved_refund_ar))
            }
            if (state.foodRefundOriginalId != null) OutlinedButton(onClick = { controller.readFoodRefundOriginal(token, fresh = true) }, enabled = enabled,
                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w12_b5_refresh_saved_refund_en, Res.string.pos_w12_b5_refresh_saved_refund_ar))
            }
        }
        state.progress?.takeIf { controller.canPrepareOwnApplication(it) }?.let { value ->
            OutlinedButton(onClick = { controller.readFoodRefundOriginalOf(value, token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w12_b5_open_linked_refund_en, Res.string.pos_w12_b5_open_linked_refund_ar))
            }
        }
    }
}
