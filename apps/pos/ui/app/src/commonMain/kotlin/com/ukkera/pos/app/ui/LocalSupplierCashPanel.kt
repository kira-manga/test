package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.types.Currency
import kotlinx.coroutines.delay
import com.ukkera.pos.app.resources.*

/** Purchasing-only payout and explicitly audited recovery of existing supplier evidence. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalSupplierCashPanel(
    controller: LocalSupplierCashController,
    parent: LocalWorkspaceState,
    token: NavigationToken,
    branchCurrency: Currency = Currency.EGP,
) {
    if (parent.workflow != LocalWorkflow.PURCHASING) return
    val state by controller.state.collectAsState()
    if (state.reference != parent.reference || state.purchasingQuery != parent.purchasingQuery || !controller.displayCurrent(token)) return
    val language = LocalAppLanguage.current
    val parentReady = !parent.working && parent.form == null && !parent.formFrozen
    val ready = parentReady && state.canPrepare
    LaunchedEffect(controller, token, state.instruction?.operationId) {
        if (state.instruction != null) while (true) {
            delay(200)
            controller.sampleInstruction(token) // Withdraw-only sampling, not authority.
        }
    }
    val live = state.instruction
    val hasActiveWork = live != null ||
        state.busy == LocalSupplierBusy.STARTING ||
        state.working ||
        state.problem != null ||
        state.inputProblem ||
        state.notice != null ||
        state.capture != null ||
        state.preview != null ||
        state.saved.isNotEmpty() ||
        state.selected != null ||
        state.progress != null ||
        state.pendingLoaded ||
        state.facts.isNotEmpty()
    val panelTitle = posText(Res.string.pos_workflow_supplier_cash_payouts_recovery_en, Res.string.pos_workflow_supplier_cash_payouts_recovery_ar)
    val bodyContent: @Composable ColumnScope.() -> Unit = {
        Text(
            posText(Res.string.pos_workflow_supplier_cash_payouts_are_recorded_s_en, Res.string.pos_workflow_supplier_cash_payouts_are_recorded_s_ar),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
        PosFixedProgressSlot(visible = state.working)
        if (state.working) {
            Text(posText(Res.string.pos_workflow_waiting_for_the_original_supplier_re_en, Res.string.pos_workflow_waiting_for_the_original_supplier_re_ar), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        state.problem?.let { Notice(localProblem(it), caution = true, code = "POS-PUR-017", screen = "supplier.cash.panel") }
        if (!parent.purchasingQuery.includeCosts) Text(
            posText(Res.string.pos_workflow_enable_include_costs_above_to_prepar_en, Res.string.pos_workflow_enable_include_costs_above_to_prepar_ar),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
        if (state.inputProblem) Notice(posText(Res.string.pos_workflow_complete_the_exact_selector_reason_o_en, Res.string.pos_workflow_complete_the_exact_selector_reason_o_ar), caution = true, code = "POS-PUR-016", screen = "supplier.cash.panel")
        state.notice?.let { Notice(language.text(it), caution = true, code = "POS-PUR-015", screen = "supplier.cash.panel") }
        if (live != null || state.busy == LocalSupplierBusy.STARTING) {
            if (live != null && controller.instructionCurrent(token)) {
                Text(posText(Res.string.pos_workflow_one_live_supplier_cash_out_instructi_en, Res.string.pos_workflow_one_live_supplier_cash_out_instructi_ar),
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
                SupplierInstructionDetails(live, live = true)
                Notice(posText(Res.string.pos_workflow_pay_only_this_exact_instruction_once_en, Res.string.pos_workflow_pay_only_this_exact_instruction_once_ar), caution = true, code = "POS-PUR-014", screen = "supplier.cash.panel")
                SupplierObservationEditor(
                    draft = state.observation,
                    enabled = parentReady && !state.working,
                    resolution = false,
                    branchCurrency = branchCurrency,
                    choose = { controller.chooseObservation(it, token) },
                    change = { field, value -> controller.changeInput(field, value, token) },
                    confirm = { controller.confirmObservation(it, token) },
                )
                Button(onClick = { controller.capture(token) }, enabled = parentReady && !state.working && state.observation.confirmed,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_capture_this_actual_original_now_en, Res.string.pos_workflow_capture_this_actual_original_now_ar)) }
            } else Notice(posText(Res.string.pos_workflow_no_live_supplier_instruction_is_avai_en, Res.string.pos_workflow_no_live_supplier_instruction_is_avai_ar), caution = true, code = "POS-PUR-013", screen = "supplier.cash.panel")
            OutlinedButton(onClick = { controller.endInstruction(token) }, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_workflow_end_instruction_stop_waiting_keep_ev_en, Res.string.pos_workflow_end_instruction_stop_waiting_keep_ev_ar))
            }
        } else {
            state.capture?.let { capture ->
                Notice(when (capture) {
                    is LocalRetailPhysicalCapture.CapturedInMemory -> posText(Res.string.pos_workflow_supplier_observation_is_in_process_m_en, Res.string.pos_workflow_supplier_observation_is_in_process_m_ar)
                    LocalRetailPhysicalCapture.InvalidInput -> posText(Res.string.pos_workflow_no_valid_capture_body_was_accepted_t_en, Res.string.pos_workflow_no_valid_capture_body_was_accepted_t_ar)
                    LocalRetailPhysicalCapture.Rejected -> posText(Res.string.pos_workflow_original_capture_was_not_granted_pre_en, Res.string.pos_workflow_original_capture_was_not_granted_pre_ar)
                    LocalRetailPhysicalCapture.Uncertain -> posText(Res.string.pos_workflow_capture_disposition_is_uncertain_the_en, Res.string.pos_workflow_capture_disposition_is_uncertain_the_ar)
                }, caution = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-PUR-012", screen = "supplier.cash.panel")
            }
            state.preview?.let { preview ->
                Text(language.text(preview.title), style = MaterialTheme.typography.titleMedium)
                IdentifierText(posText(Res.string.pos_workflow_immutable_supplier_operation_id_en, Res.string.pos_workflow_immutable_supplier_operation_id_ar), preview.operationId.value)
                RetailValues(preview.summary)
                Notice(posText(Res.string.pos_workflow_saving_is_not_dispatch_native_retent_en, Res.string.pos_workflow_saving_is_not_dispatch_native_retent_ar))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { controller.stage(token) }, enabled = parentReady && !state.working, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(if (preview.saveAttempted) posText(Res.string.pos_workflow_retry_saving_same_id_body_en, Res.string.pos_workflow_retry_saving_same_id_body_ar)
                            else posText(Res.string.pos_workflow_durably_save_exact_supplier_request_en, Res.string.pos_workflow_durably_save_exact_supplier_request_ar))
                    }
                    if (!preview.saveAttempted) OutlinedButton(onClick = { controller.discardPreview(token) }, enabled = !state.working,
                        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_discard_unsaved_preview_en, Res.string.pos_workflow_discard_unsaved_preview_ar)) }
                }
            }
            state.selected?.let { value -> SupplierSavedCard(value, ready,
                start = { controller.start(value.operationId, token) }, sql = { controller.continueSql(value.operationId, token) },
                recover = { controller.recover(value.operationId, token) }) }
            state.progress?.let { value ->
                SupplierProgressActions(value, controller, token, ready)
                if (value.state == LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED) {
                    value.originalActorId?.let { IdentifierText(posText(Res.string.pos_workflow_original_paying_custodian_en, Res.string.pos_workflow_original_paying_custodian_ar), it.value) }
                    value.recordingActorId?.let { IdentifierText(posText(Res.string.pos_workflow_actual_observation_recorder_en, Res.string.pos_workflow_actual_observation_recorder_ar), it.value) }
                    for (phase in LocalRetailObservationPhase.entries) if (controller.canPrepareSupervisedApplication(phase)) {
                        OutlinedButton(onClick = { controller.supervisorApply(phase, token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(if (phase == LocalRetailObservationPhase.ORIGINAL)
                                posText(Res.string.pos_workflow_apply_original_outcome_en, Res.string.pos_workflow_apply_original_outcome_ar)
                            else posText(Res.string.pos_workflow_apply_resolved_outcome_en, Res.string.pos_workflow_apply_resolved_outcome_ar))
                        }
                    }
                    OutlinedButton(onClick = { controller.reviewOriginal(token, fresh = true) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_workflow_review_again_en, Res.string.pos_workflow_review_again_ar))
                    }
                }
                if (controller.canResolve(value)) {
                    CardHeading(posText(Res.string.pos_workflow_applied_unknown_fixed_resolution_old_en, Res.string.pos_workflow_applied_unknown_fixed_resolution_old_ar))
                    value.reviewDisplay?.let { SupplierInstructionDetails(it, live = false) }
                    Notice(posText(Res.string.pos_workflow_this_historical_review_is_not_a_payo_en, Res.string.pos_workflow_this_historical_review_is_not_a_payo_ar), caution = true, code = "POS-PUR-011", screen = "supplier.cash.panel")
                    SupplierObservationEditor(
                        draft = state.observation,
                        enabled = ready,
                        resolution = true,
                        branchCurrency = branchCurrency,
                        choose = { controller.chooseObservation(it, token) },
                        change = { field, amount -> controller.changeInput(field, amount, token) },
                        confirm = { controller.confirmObservation(it, token) },
                    )
                    Button(onClick = { controller.resolve(token) }, enabled = ready && state.observation.confirmed, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_workflow_prepare_fixed_id_old_payout_resoluti_en, Res.string.pos_workflow_prepare_fixed_id_old_payout_resoluti_ar))
                    }
                }
                if (state.selected?.recorded == true && state.selected?.operationId == value.operationId) OutlinedButton(
                    onClick = { controller.acknowledge(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_workflow_acknowledge_client_result_only_keep_en, Res.string.pos_workflow_acknowledge_client_result_only_keep_ar))
                }
            }
            if (state.preview == null && state.freshPayoutAllowed) {
                CardHeading(
                    posText(Res.string.pos_workflow_prepare_supplier_cash_payout_en, Res.string.pos_workflow_prepare_supplier_cash_payout_ar),
                    posText(Res.string.pos_workflow_verify_supplier_optional_invoice_and_en, Res.string.pos_workflow_verify_supplier_optional_invoice_and_ar),
                )
                RetailInput(state.supplierId, posText(Res.string.pos_workflow_actual_supplier_id_en, Res.string.pos_workflow_actual_supplier_id_ar), ready) { controller.changeInput(LocalSupplierInput.SUPPLIER_ID, it, token) }
                RetailInput(state.invoiceId, posText(Res.string.pos_workflow_posted_invoice_id_leave_empty_for_pa_en, Res.string.pos_workflow_posted_invoice_id_leave_empty_for_pa_ar), ready) {
                    controller.changeInput(LocalSupplierInput.INVOICE_ID, it, token)
                }
                RetailInput(
                    state.payout,
                    posText(
                        Res.string.pos_r2_currency_cash_payout_en,
                        Res.string.pos_r2_currency_cash_payout_ar,
                        language.currencyLabel(branchCurrency),
                    ),
                    ready,
                    decimal = true,
                ) {
                    controller.changeInput(LocalSupplierInput.PAYOUT, it, token)
                }
                RetailInput(state.reason, posText(Res.string.pos_workflow_payout_reason_code_letters_digits_en, Res.string.pos_workflow_payout_reason_code_letters_digits_ar), ready, ltr = false) {
                    controller.changeInput(LocalSupplierInput.REASON, it, token)
                }
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_prepare_payout_en, Res.string.pos_workflow_prepare_payout_ar),
                    onClick = { controller.preparePayout(token) },
                    enabled = ready,
                )
            }
            if (!state.freshPayoutAllowed && parent.purchasingQuery.includeCosts) Text(
                posText(Res.string.pos_workflow_new_supplier_payout_is_unavailable_f_en, Res.string.pos_workflow_new_supplier_payout_is_unavailable_f_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            HorizontalDivider(color = Outline)
            CardHeading(
                posText(Res.string.pos_workflow_pending_payouts_recovery_en, Res.string.pos_workflow_pending_payouts_recovery_ar),
                posText(Res.string.pos_workflow_inspect_saved_supplier_payouts_or_lo_en, Res.string.pos_workflow_inspect_saved_supplier_payouts_or_lo_ar),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { controller.loadPending(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_workflow_read_saved_supplier_payouts_en, Res.string.pos_workflow_read_saved_supplier_payouts_ar))
                }
                if (state.nextFactAfter != null) OutlinedButton(onClick = { controller.loadPending(token, next = true) }, enabled = ready,
                    shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_next_page_en, Res.string.pos_workflow_next_page_ar)) }
            }
            if (state.pendingLoaded) Text(
                posText(Res.string.pos_workflow_scan_cursor_retained_across_pages_re_en, Res.string.pos_workflow_scan_cursor_retained_across_pages_re_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            val otherSaved = remember(state.saved, state.selected?.operationId) {
                state.saved.filterNot { it.operationId == state.selected?.operationId }
            }
            otherSaved.forEach { value -> key(value.operationId.value) {
                SupplierSavedCard(value, ready, start = { controller.start(value.operationId, token) },
                    sql = { controller.continueSql(value.operationId, token) }, recover = { controller.recover(value.operationId, token) })
            } }
            state.facts.forEach { value -> key(value.originalRecordingOperationId?.value ?: value.operationId.value) {
                SupplierProgressActions(value, controller, token, ready)
                if (value.state == LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED) {
                    value.originalActorId?.let { IdentifierText(posText(Res.string.pos_workflow_original_paying_custodian_en, Res.string.pos_workflow_original_paying_custodian_ar), it.value) }
                    value.recordingActorId?.let { IdentifierText(posText(Res.string.pos_workflow_actual_observation_recorder_en, Res.string.pos_workflow_actual_observation_recorder_ar), it.value) }
                    for (phase in LocalRetailObservationPhase.entries) if (controller.canPrepareSupervisedApplication(value, phase)) {
                        OutlinedButton(onClick = { controller.supervisorApply(value, phase, token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(if (phase == LocalRetailObservationPhase.ORIGINAL)
                                posText(Res.string.pos_workflow_apply_original_outcome_en, Res.string.pos_workflow_apply_original_outcome_ar)
                            else posText(Res.string.pos_workflow_apply_resolved_outcome_en, Res.string.pos_workflow_apply_resolved_outcome_ar))
                        }
                    }
                    OutlinedButton(onClick = { controller.reviewOriginal(value, token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_workflow_review_again_en, Res.string.pos_workflow_review_again_ar))
                    }
                }
            } }
            RetailInput(state.recoveryId, posText(Res.string.pos_workflow_existing_supplier_recording_id_or_sa_en, Res.string.pos_workflow_existing_supplier_recording_id_or_sa_ar), ready) {
                controller.changeInput(LocalSupplierInput.RECOVERY_ID, it, token)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { controller.recoverInput(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_workflow_check_recorded_state_en, Res.string.pos_workflow_check_recorded_state_ar))
                }
                OutlinedButton(onClick = { controller.reviewOriginal(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_workflow_review_payout_evidence_en, Res.string.pos_workflow_review_payout_evidence_ar))
                }
            }
        }
    }

    if (hasActiveWork) {
        PosCard(padding = PaddingValues(18.dp)) {
            CardHeading(panelTitle)
            bodyContent()
        }
    } else {
        ExpandableDetailsSection(
            title = panelTitle,
            subtitle = posText(Res.string.pos_workflow_prepare_supplier_cash_payouts_paid_a_en, Res.string.pos_workflow_prepare_supplier_cash_payouts_paid_a_ar),
            initiallyExpanded = false,
            tag = "supplier-cash-payout-disclosure",
            content = bodyContent,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupplierSavedCard(value: LocalRetailSavedOperation, enabled: Boolean, start: () -> Unit, sql: () -> Unit, recover: () -> Unit) {
    var confirmation by remember(value.operationId) { mutableStateOf(false) }
    Text(LocalAppLanguage.current.text(value.label), style = MaterialTheme.typography.titleMedium)
    IdentifierText(posText(Res.string.pos_workflow_saved_supplier_operation_id_en, Res.string.pos_workflow_saved_supplier_operation_id_ar), value.operationId.value)
    RetailValues(value.summary)
    Notice(when {
        value.recorded -> posText(Res.string.pos_workflow_sql_result_recorded_recover_the_exac_en, Res.string.pos_workflow_sql_result_recorded_recover_the_exac_ar)
        value.dispatched -> posText(Res.string.pos_workflow_previously_dispatched_and_unresolved_en, Res.string.pos_workflow_previously_dispatched_and_unresolved_ar)
        else -> posText(Res.string.pos_workflow_durably_saved_not_dispatched_review_en, Res.string.pos_workflow_durably_saved_not_dispatched_review_ar)
    }, caution = value.dispatched && !value.recorded, code = "POS-PUR-010", screen = "supplier.cash.panel")
    if (value.requiresNativeRetention && !value.recorded) Notice(posText(Res.string.pos_workflow_saved_linked_evidence_is_not_native_en, Res.string.pos_workflow_saved_linked_evidence_is_not_native_ar), caution = true, code = "POS-PUR-009", screen = "supplier.cash.panel")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = recover, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_recover_same_id_only_en, Res.string.pos_workflow_recover_same_id_only_ar)) }
        if (value.isPhysicalStart && !value.dispatched && !value.recorded) Button(onClick = { confirmation = true }, enabled = enabled && value.summary.isNotEmpty(),
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_start_once_await_live_supplier_instr_en, Res.string.pos_workflow_start_once_await_live_supplier_instr_ar)) }
        if (!value.isPhysicalStart && !value.recorded) Button(onClick = sql, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(if (value.requiresNativeRetention) posText(Res.string.pos_workflow_retain_saved_old_payout_resolution_en, Res.string.pos_workflow_retain_saved_old_payout_resolution_ar)
                else posText(Res.string.pos_workflow_submit_saved_request_en, Res.string.pos_workflow_submit_saved_request_ar))
        }
    }
    if (confirmation) AlertDialog(onDismissRequest = { confirmation = false },
        title = { Text(posText(Res.string.pos_workflow_start_this_exact_saved_supplier_payo_en, Res.string.pos_workflow_start_this_exact_saved_supplier_payo_ar)) },
        text = { Text(posText(Res.string.pos_workflow_this_call_alone_is_not_a_payout_inst_en, Res.string.pos_workflow_this_call_alone_is_not_a_payout_inst_ar)) },
        confirmButton = { Button(onClick = { confirmation = false; start() }, enabled = enabled, modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_start_exact_saved_request_en, Res.string.pos_workflow_start_exact_saved_request_ar)) } },
        dismissButton = { TextButton(onClick = { confirmation = false }, modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar)) } })
}

@Composable
private fun SupplierInstructionDetails(value: LocalRetailInstructionDisplay, live: Boolean) {
    Text(
        if (live) posText(Res.string.pos_workflow_today_s_actual_instructed_payout_en, Res.string.pos_workflow_today_s_actual_instructed_payout_ar, retailMoney(value.amount))
        else posText(Res.string.pos_workflow_historical_instructed_amount_not_ano_en, Res.string.pos_workflow_historical_instructed_amount_not_ano_ar, retailMoney(value.amount)),
        style = MaterialTheme.typography.titleLarge,
    )
    ExpandableDetailsSection(
        title = posText(Res.string.pos_w12_b4_technical_references_en, Res.string.pos_w12_b4_technical_references_ar),
        subtitle = posText(Res.string.pos_w12_b4_technical_references_sub_en, Res.string.pos_w12_b4_technical_references_sub_ar),
        initiallyExpanded = false,
    ) {
        IdentifierText(posText(Res.string.pos_workflow_original_supplier_start_en, Res.string.pos_workflow_original_supplier_start_ar), value.operationId.value)
        IdentifierText(posText(Res.string.pos_workflow_actual_supplier_invoice_source_en, Res.string.pos_workflow_actual_supplier_invoice_source_ar), value.documentId.value)
        IdentifierText(posText(Res.string.pos_workflow_original_paying_cash_session_unchang_en, Res.string.pos_workflow_original_paying_cash_session_unchang_ar), value.cashSessionId.value)
        IdentifierText(posText(Res.string.pos_workflow_original_observation_id_en, Res.string.pos_workflow_original_observation_id_ar), value.recordingOperationId.value)
        IdentifierText(posText(Res.string.pos_workflow_original_pre_reserved_resolution_id_en, Res.string.pos_workflow_original_pre_reserved_resolution_id_ar), value.resolutionOperationId.value)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupplierProgressActions(value: LocalRetailPhysicalProgress, controller: LocalSupplierCashController, token: NavigationToken, enabled: Boolean) {
    RetailProgress(value)
    RetailValues(value.reviewValues)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (controller.canPrepareOwnApplication(value)) OutlinedButton(onClick = { controller.prepareApply(value, token) }, enabled = enabled,
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(if (value.phase == LocalRetailObservationPhase.RESOLUTION)
                posText(Res.string.pos_workflow_prepare_apply_of_actual_fixed_resolu_en, Res.string.pos_workflow_prepare_apply_of_actual_fixed_resolu_ar)
            else posText(Res.string.pos_workflow_prepare_apply_of_actual_original_sql_en, Res.string.pos_workflow_prepare_apply_of_actual_original_sql_ar)) }
        if (value.originalRecordingOperationId != null && value.state != LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED) OutlinedButton(onClick = { controller.readOriginal(value, token) }, enabled = enabled,
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_read_its_exact_own_original_source_n_en, Res.string.pos_workflow_read_its_exact_own_original_source_n_ar)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupplierObservationEditor(
    draft: LocalSupplierObservationDraft,
    enabled: Boolean,
    resolution: Boolean,
    branchCurrency: Currency,
    choose: (LocalSupplierObserved) -> Unit,
    change: (LocalSupplierInput, String) -> Unit,
    confirm: (Boolean) -> Unit,
) {
    val language = LocalAppLanguage.current
    LaunchedEffect(draft.selected, draft.actualCurrency, enabled, branchCurrency) {
        if (enabled &&
            draft.selected in setOf(LocalSupplierObserved.CASH_PAID, LocalSupplierObserved.EXTERNAL_ATTESTED) &&
            draft.actualCurrency.isBlank()
        ) {
            change(LocalSupplierInput.ACTUAL_CURRENCY, branchCurrency.name)
        }
    }
    Text(posText(Res.string.pos_workflow_what_actually_happened_to_the_old_on_en, Res.string.pos_workflow_what_actually_happened_to_the_old_on_ar), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LocalSupplierObserved.entries.filterNot { resolution && it == LocalSupplierObserved.UNKNOWN }.forEach { choice ->
            PosChip(
                selected = draft.selected == choice,
                onClick = { choose(choice) },
                enabled = enabled,
                label = when (choice) {
                    LocalSupplierObserved.UNKNOWN -> posText(Res.string.pos_workflow_unknown_en, Res.string.pos_workflow_unknown_ar)
                    LocalSupplierObserved.NOT_PAID -> posText(Res.string.pos_workflow_not_paid_en, Res.string.pos_workflow_not_paid_ar)
                    LocalSupplierObserved.CASH_PAID -> posText(Res.string.pos_workflow_cash_actually_paid_enter_literal_amo_en, Res.string.pos_workflow_cash_actually_paid_enter_literal_amo_ar)
                    LocalSupplierObserved.EXTERNAL_ATTESTED -> posText(Res.string.pos_workflow_external_actual_attestation_stays_he_en, Res.string.pos_workflow_external_actual_attestation_stays_he_ar)
                },
            )
        }
    }
    when (draft.selected) {
        LocalSupplierObserved.NOT_PAID -> RetailInput(draft.nonpaymentReason, posText(Res.string.pos_workflow_actual_non_payment_reason_code_en, Res.string.pos_workflow_actual_non_payment_reason_code_ar), enabled, ltr = false) {
            change(LocalSupplierInput.NONPAYMENT_REASON, it)
        }
        LocalSupplierObserved.CASH_PAID, LocalSupplierObserved.EXTERNAL_ATTESTED -> {
            RetailInput(draft.actualAmount, posText(Res.string.pos_workflow_literal_actual_amount_signed_decimal_en, Res.string.pos_workflow_literal_actual_amount_signed_decimal_ar), enabled) {
                change(LocalSupplierInput.ACTUAL_AMOUNT, it)
            }
            val currencyOptions = remember(language, draft.actualCurrency) {
                val base = currencyDropdownOptions(language).map { opt ->
                    PosDropdownOption(value = opt.value.name, label = opt.label)
                }
                if (draft.actualCurrency.isNotBlank() && Currency.entries.none { it.name == draft.actualCurrency }) {
                    listOf(PosDropdownOption(draft.actualCurrency, draft.actualCurrency)) + base
                } else base
            }
            PosDropdownField(
                selected = draft.actualCurrency.ifBlank { branchCurrency.name },
                options = currencyOptions,
                onSelect = { code -> change(LocalSupplierInput.ACTUAL_CURRENCY, code) },
                label = posText(Res.string.pos_w12_b4_currency_label_en, Res.string.pos_w12_b4_currency_label_ar),
                enabled = enabled,
            )
            if (draft.selected == LocalSupplierObserved.EXTERNAL_ATTESTED) RetailInput(draft.externalReference,
                posText(Res.string.pos_workflow_actual_external_reference_if_present_en, Res.string.pos_workflow_actual_external_reference_if_present_ar), enabled) { change(LocalSupplierInput.EXTERNAL_REFERENCE, it) }
        }
        else -> Unit
    }
    Notice(posText(Res.string.pos_workflow_literal_currency_identifier_and_deci_en, Res.string.pos_workflow_literal_currency_identifier_and_deci_ar))
    ConfirmRow(if (resolution) posText(Res.string.pos_workflow_this_is_genuine_evidence_about_the_o_en, Res.string.pos_workflow_this_is_genuine_evidence_about_the_o_ar)
        else posText(Res.string.pos_workflow_this_is_my_literal_actual_observatio_en, Res.string.pos_workflow_this_is_my_literal_actual_observatio_ar), draft.confirmed, enabled, confirm)
}
