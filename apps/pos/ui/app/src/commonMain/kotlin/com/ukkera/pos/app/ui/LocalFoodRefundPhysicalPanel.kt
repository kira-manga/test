package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

/** Separate accepted FOOD liability and same-paying-cashier reads; no supervisor/retail alias. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoodRefundPhysicalReadPanel(
    state: LocalRetailWorkspace,
    controller: LocalRetailPhysicalController,
    token: NavigationToken,
    enabled: Boolean,
) {
    val tokens = LocalUkkeraTokens.current
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = tokens.brand.container, shape = RoundedCornerShape(10.dp)) {
                PosIcon(Glyph.WALLET, tint = tokens.brand.action, modifier = Modifier.padding(8.dp).size(18.dp))
            }
            CardHeading(
                title = posText(Res.string.pos_w12_b5_refund_heading_en, Res.string.pos_w12_b5_refund_heading_ar),
                modifier = Modifier.weight(1f),
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_w12_b5_refund_refresh_en, Res.string.pos_w12_b5_refund_refresh_ar),
                onClick = { controller.loadFoodRefund(token) },
                enabled = enabled,
                glyph = Glyph.REFRESH,
            )
        }
        state.foodRefund?.let { context ->
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 600.dp
                if (wide) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricTile(
                            label = posText(Res.string.pos_w17_food_refund_collected_en, Res.string.pos_w17_food_refund_collected_ar),
                            value = retailMoney(context.collected),
                            modifier = Modifier.weight(1f),
                        )
                        KpiMetricTile(
                            label = posText(Res.string.pos_w17_food_refund_refunded_en, Res.string.pos_w17_food_refund_refunded_ar),
                            value = retailMoney(context.refunded),
                            modifier = Modifier.weight(1f),
                        )
                        KpiMetricTile(
                            label = posText(Res.string.pos_w17_food_refund_due_en, Res.string.pos_w17_food_refund_due_ar),
                            value = retailMoney(context.due),
                            caption = posText(Res.string.pos_w17_food_refund_quoted_en, Res.string.pos_w17_food_refund_quoted_ar, retailMoney(context.originalQuotedTotal)),
                            accent = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiMetricTile(
                            label = posText(Res.string.pos_w17_food_refund_due_en, Res.string.pos_w17_food_refund_due_ar),
                            value = retailMoney(context.due),
                            caption = posText(Res.string.pos_w17_food_refund_quoted_en, Res.string.pos_w17_food_refund_quoted_ar, retailMoney(context.originalQuotedTotal)),
                            accent = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiMetricTile(
                                label = posText(Res.string.pos_w17_food_refund_collected_en, Res.string.pos_w17_food_refund_collected_ar),
                                value = retailMoney(context.collected),
                                modifier = Modifier.weight(1f),
                            )
                            KpiMetricTile(
                                label = posText(Res.string.pos_w17_food_refund_refunded_en, Res.string.pos_w17_food_refund_refunded_ar),
                                value = retailMoney(context.refunded),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            if (context.dues.isEmpty()) {
                Notice(posText(Res.string.pos_w17_food_refund_no_due_en, Res.string.pos_w17_food_refund_no_due_ar), info = true)
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 640.dp && context.dues.size > 1) 2 else 1
                    val rows = remember(context.dues, columns) { context.dues.chunked(columns) }
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows.forEach { chunk ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                chunk.forEach { due ->
                                    key(due.originalPaymentId.value) {
                                        PosCard(padding = PaddingValues(14.dp), modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    retailMoney(due.amount),
                                                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                                    fontWeight = FontWeight.Bold,
                                                    color = tokens.text.primary,
                                                )
                                                StatusPill(text = due.tender, info = true)
                                            }
                                            if (due.unresolved) {
                                                Notice(
                                                    posText(Res.string.pos_w17_pay_refund_unresolved_en, Res.string.pos_w17_pay_refund_unresolved_ar),
                                                    caution = true,
                                                    code = "POS-FOD-015",
                                                    screen = "food.refund.physical.panel",
                                                )
                                            }
                                            if (due.tender != "CASH") {
                                                Notice(posText(Res.string.pos_w17_food_refund_cash_only_en, Res.string.pos_w17_food_refund_cash_only_ar), info = true)
                                            }
                                            PosSuccessButton(
                                                text = posText(Res.string.pos_w12_b5_refund_prepare_cash_en, Res.string.pos_w12_b5_refund_prepare_cash_ar),
                                                onClick = { controller.prepareFoodRefund(due.originalPaymentId, token) },
                                                enabled = enabled && !due.unresolved && due.tender == "CASH",
                                                glyph = Glyph.WALLET,
                                            )
                                        }
                                    }
                                }
                                repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            context.ownRecoveries.forEach { recovery ->
                key(recovery.attemptId.value) {
                    PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                retailMoney(recovery.amount),
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = tokens.text.primary,
                            )
                            StatusPill(text = recovery.status, caution = true)
                        }
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w12_b5_refund_resume_en, Res.string.pos_w12_b5_refund_resume_ar),
                            onClick = { controller.recoverFoodRefund(recovery, token) },
                            enabled = enabled,
                            glyph = Glyph.REFRESH,
                        )
                    }
                }
            }
            if (context.dues.any { it.unresolved } && context.ownRecoveries.isEmpty()) {
                Notice(
                    posText(Res.string.pos_w17_pay_refund_no_own_recovery_en, Res.string.pos_w17_pay_refund_no_own_recovery_ar),
                    caution = true,
                    code = "POS-FOD-014",
                    screen = "food.refund.physical.panel",
                )
            }
        }
        HorizontalDivider(color = tokens.border.subtle)
        CardHeading(posText(Res.string.pos_w12_b5_pending_payouts_heading_en, Res.string.pos_w12_b5_pending_payouts_heading_ar))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PosSecondaryButton(
                text = posText(Res.string.pos_w12_b5_pending_refunds_en, Res.string.pos_w12_b5_pending_refunds_ar),
                onClick = { controller.loadPending(token) },
                enabled = enabled,
                glyph = Glyph.PENDING,
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_w12_b5_pending_adjustments_en, Res.string.pos_w12_b5_pending_adjustments_ar),
                onClick = { controller.loadPending(token, resolutions = true) },
                enabled = enabled,
                glyph = Glyph.REFRESH,
            )
            if (state.nextFactAfter != null) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b5_next_page_en, Res.string.pos_w12_b5_next_page_ar),
                    onClick = { controller.loadPending(token, next = true) },
                    enabled = enabled,
                    glyph = Glyph.ARROW_FORWARD,
                )
            }
        }
        if (state.pendingLoaded) {
            Text(
                posText(Res.string.pos_w17_food_refund_own_only_en, Res.string.pos_w17_food_refund_own_only_ar),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
            )
        }
        state.facts.forEach { value ->
            key(value.recordingOperationId?.value ?: value.operationId.value) {
                RetailProgress(value)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RetailApplicationAction(value, controller, token, enabled)
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w12_b5_open_saved_refund_en, Res.string.pos_w12_b5_open_saved_refund_ar),
                        onClick = { controller.readFoodRefundOriginalOf(value, token) },
                        enabled = enabled && controller.canPrepareOwnApplication(value),
                        glyph = Glyph.ORDER,
                    )
                }
            }
        }
        state.foodRefundOriginal?.let { selected ->
            PosCard(subtle = true, padding = PaddingValues(16.dp)) {
                Notice(posText(Res.string.pos_w17_food_refund_saved_loaded_en, Res.string.pos_w17_food_refund_saved_loaded_ar), info = true)
                RetailInstructionDetails(selected.display)
                RetailValues(selected.original.reviewValues)
                RetailApplicationAction(selected.original, controller, token, enabled)
                selected.resolution?.let { resolution ->
                    RetailProgress(resolution)
                    RetailValues(resolution.reviewValues)
                    RetailApplicationAction(resolution, controller, token, enabled)
                }
                if (selected.original.originalUnknown && selected.resolution == null) {
                    Notice(posText(Res.string.pos_w17_pay_supervisor_resolve_hint_en, Res.string.pos_w17_pay_supervisor_resolve_hint_ar), info = true)
                    RetailObservationEditor(
                        selected.display,
                        state.observation,
                        enabled,
                        resolution = true,
                        choose = { controller.chooseObservation(it, token) },
                        change = { field, value -> controller.changeInput(field, value, token) },
                        confirm = { controller.confirmObservation(it, token) },
                    )
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w12_b5_prepare_adjustment_en, Res.string.pos_w12_b5_prepare_adjustment_ar),
                        onClick = { controller.resolve(token) },
                        enabled = enabled && state.observation.confirmed,
                        glyph = Glyph.CHECK,
                    )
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
            RetailInput(
                state.recoveryId,
                posText(Res.string.pos_w12_b5_recovery_id_input_label_en, Res.string.pos_w12_b5_recovery_id_input_label_ar),
                enabled,
            ) { controller.changeInput(LocalRetailInput.RECOVERY_ID, it, token) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b5_check_payout_status_en, Res.string.pos_w12_b5_check_payout_status_ar),
                    onClick = { controller.recoverInput(token) },
                    enabled = enabled,
                    glyph = Glyph.SEARCH,
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b5_open_saved_refund_en, Res.string.pos_w12_b5_open_saved_refund_ar),
                    onClick = { controller.readFoodRefundOriginal(token) },
                    enabled = enabled,
                    glyph = Glyph.ORDER,
                )
                if (state.foodRefundOriginalId != null) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w12_b5_refresh_saved_refund_en, Res.string.pos_w12_b5_refresh_saved_refund_ar),
                        onClick = { controller.readFoodRefundOriginal(token, fresh = true) },
                        enabled = enabled,
                        glyph = Glyph.REFRESH,
                    )
                }
            }
            state.progress?.takeIf { controller.canPrepareOwnApplication(it) }?.let { value ->
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b5_open_linked_refund_en, Res.string.pos_w12_b5_open_linked_refund_ar),
                    onClick = { controller.readFoodRefundOriginalOf(value, token) },
                    enabled = enabled,
                    glyph = Glyph.ORDER,
                )
            }
        }
    }
}
