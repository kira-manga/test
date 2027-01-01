package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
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

private enum class SupplierPayoutReasonPreset(val code: String) {
    INVOICE_PAYMENT("invoice_payment"),
    ADVANCE("supplier_advance"),
    DELIVERY_FEE("delivery_fee"),
    OTHER(""),
}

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
    val supplierOptions = remember(parent.page, language) {
        val fromRecords = parent.page?.records.orEmpty()
            .filter { it.reference.kind == LocalRecordKind.SUPPLIER }
            .map { rec ->
                PosPickerOption(
                    id = rec.reference.id.value,
                    value = rec.reference,
                    title = language.text(rec.title),
                    badge = rec.status?.let { language.text(it) },
                )
            }
        val fromForms = parent.page?.forms.orEmpty()
            .flatMap { form -> form.fields.filterIsInstance<LocalFormField.Scalar>() }
            .filter { it.field == LocalField.SUPPLIER_ID }
            .flatMap { it.references }
            .filter { it.reference.kind == LocalRecordKind.SUPPLIER }
            .map { choice ->
                PosPickerOption(
                    id = choice.reference.id.value,
                    value = choice.reference,
                    title = language.text(choice.label),
                )
            }
        (fromRecords + fromForms).distinctBy { it.id }
    }
    val invoiceOptions = remember(parent.page, language) {
        parent.page?.records.orEmpty()
            .filter { it.reference.kind in setOf(LocalRecordKind.PURCHASE_INVOICE, LocalRecordKind.SUPPLIER_PAYABLE) }
            .map { rec ->
                PosPickerOption(
                    id = rec.reference.id.value,
                    value = rec.reference,
                    title = language.text(rec.title),
                    badge = rec.status?.let { language.text(it) },
                )
            }
            .distinctBy { it.id }
    }
    var customReasonMode by remember(state.reference, state.purchasingQuery) { mutableStateOf(false) }

    val panelTitle = posText(Res.string.pos_w17_cp_payout_title_en, Res.string.pos_w17_cp_payout_title_ar)
    val bodyContent: @Composable ColumnScope.() -> Unit = {
        PosFixedProgressSlot(visible = state.working)
        if (state.working) {
            Text(posText(Res.string.pos_workflow_waiting_for_the_original_supplier_re_en, Res.string.pos_workflow_waiting_for_the_original_supplier_re_ar), style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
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
                PosCard(subtle = true) {
                    Text(posText(Res.string.pos_workflow_one_live_supplier_cash_out_instructi_en, Res.string.pos_workflow_one_live_supplier_cash_out_instructi_ar),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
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
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w17_cp_payout_capture_btn_en, Res.string.pos_w17_cp_payout_capture_btn_ar),
                            glyph = Glyph.CHECK,
                            onClick = { controller.capture(token) },
                            enabled = parentReady && !state.working && state.observation.confirmed,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_cp_payout_end_btn_en, Res.string.pos_w17_cp_payout_end_btn_ar),
                            onClick = { controller.endInstruction(token) },
                        )
                    }
                }
            } else {
                Notice(posText(Res.string.pos_workflow_no_live_supplier_instruction_is_avai_en, Res.string.pos_workflow_no_live_supplier_instruction_is_avai_ar), caution = true, code = "POS-PUR-013", screen = "supplier.cash.panel")
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_cp_payout_end_btn_en, Res.string.pos_w17_cp_payout_end_btn_ar),
                    onClick = { controller.endInstruction(token) },
                )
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
                PosCard(subtle = true) {
                    Text(language.text(preview.title), style = MaterialTheme.typography.titleMedium)
                    RetailValues(preview.summary)
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_w12_b4_technical_references_en, Res.string.pos_w12_b4_technical_references_ar),
                        initiallyExpanded = false,
                    ) {
                        IdentifierText(posText(Res.string.pos_workflow_immutable_supplier_operation_id_en, Res.string.pos_workflow_immutable_supplier_operation_id_ar), preview.operationId.value)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = if (preview.saveAttempted) posText(Res.string.pos_workflow_retry_saving_same_id_body_en, Res.string.pos_workflow_retry_saving_same_id_body_ar)
                            else posText(Res.string.pos_w17_cp_payout_save_btn_en, Res.string.pos_w17_cp_payout_save_btn_ar),
                            glyph = Glyph.CHECK,
                            onClick = { controller.stage(token) },
                            enabled = parentReady && !state.working,
                        )
                        if (!preview.saveAttempted) PosSecondaryButton(
                            text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                            onClick = { controller.discardPreview(token) },
                            enabled = !state.working,
                        )
                    }
                }
            }
            state.selected?.let { value ->
                SupplierSavedCard(
                    value = value,
                    enabled = ready,
                    start = { controller.start(value.operationId, token) },
                    sql = { controller.continueSql(value.operationId, token) },
                    recover = { controller.recover(value.operationId, token) },
                )
            }
            state.progress?.let { value ->
                SupplierProgressActions(value, controller, token, ready)
                if (value.state == LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED) {
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_w12_b4_technical_references_en, Res.string.pos_w12_b4_technical_references_ar),
                        initiallyExpanded = false,
                    ) {
                        value.originalActorId?.let { IdentifierText(posText(Res.string.pos_workflow_original_paying_custodian_en, Res.string.pos_workflow_original_paying_custodian_ar), it.value) }
                        value.recordingActorId?.let { IdentifierText(posText(Res.string.pos_workflow_actual_observation_recorder_en, Res.string.pos_workflow_actual_observation_recorder_ar), it.value) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (phase in LocalRetailObservationPhase.entries) if (controller.canPrepareSupervisedApplication(phase)) {
                            PosPrimaryButton(
                                text = if (phase == LocalRetailObservationPhase.ORIGINAL)
                                    posText(Res.string.pos_workflow_apply_original_outcome_en, Res.string.pos_workflow_apply_original_outcome_ar)
                                else posText(Res.string.pos_workflow_apply_resolved_outcome_en, Res.string.pos_workflow_apply_resolved_outcome_ar),
                                glyph = Glyph.CHECK,
                                onClick = { controller.supervisorApply(phase, token) },
                                enabled = ready,
                            )
                        }
                        PosSecondaryButton(
                            text = posText(Res.string.pos_workflow_review_again_en, Res.string.pos_workflow_review_again_ar),
                            onClick = { controller.reviewOriginal(token, fresh = true) },
                            enabled = ready,
                        )
                    }
                }
                if (controller.canResolve(value)) {
                    PosCard(subtle = true) {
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
                        PosPrimaryButton(
                            text = posText(Res.string.pos_workflow_prepare_fixed_id_old_payout_resoluti_en, Res.string.pos_workflow_prepare_fixed_id_old_payout_resoluti_ar),
                            glyph = Glyph.CHECK,
                            onClick = { controller.resolve(token) },
                            enabled = ready && state.observation.confirmed,
                        )
                    }
                }
                if (state.selected?.recorded == true && state.selected?.operationId == value.operationId) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_workflow_acknowledge_client_result_only_keep_en, Res.string.pos_workflow_acknowledge_client_result_only_keep_ar),
                        onClick = { controller.acknowledge(token) },
                        enabled = ready,
                    )
                }
            }
            if (state.preview == null && state.freshPayoutAllowed) {
                PosCard(subtle = true) {
                    CardHeading(
                        posText(Res.string.pos_workflow_prepare_supplier_cash_payout_en, Res.string.pos_workflow_prepare_supplier_cash_payout_ar),
                        posText(Res.string.pos_workflow_verify_supplier_optional_invoice_and_en, Res.string.pos_workflow_verify_supplier_optional_invoice_and_ar),
                    )
                    val selectedSupplierOpt = supplierOptions.firstOrNull { it.id == state.supplierId.trim() }
                    val selectedInvoiceOpt = invoiceOptions.firstOrNull { it.id == state.invoiceId.trim() }
                    if (supplierOptions.isNotEmpty() || invoiceOptions.isNotEmpty()) {
                        if (supplierOptions.isNotEmpty() && invoiceOptions.isNotEmpty()) {
                            Wave17ResponsivePair(
                                first = {
                                    PosSearchablePickerField(
                                        selected = selectedSupplierOpt,
                                        options = supplierOptions,
                                        onSelect = { opt -> controller.changeInput(LocalSupplierInput.SUPPLIER_ID, opt?.value?.id?.value.orEmpty(), token) },
                                        label = posText(Res.string.pos_w17_cp_payout_supplier_en, Res.string.pos_w17_cp_payout_supplier_ar),
                                        placeholder = posText(Res.string.pos_w17_cp_payout_supplier_placeholder_en, Res.string.pos_w17_cp_payout_supplier_placeholder_ar),
                                        enabled = ready,
                                        clearable = true,
                                    )
                                },
                                second = {
                                    PosSearchablePickerField(
                                        selected = selectedInvoiceOpt,
                                        options = invoiceOptions,
                                        onSelect = { opt -> controller.changeInput(LocalSupplierInput.INVOICE_ID, opt?.value?.id?.value.orEmpty(), token) },
                                        label = posText(Res.string.pos_w17_cp_payout_invoice_en, Res.string.pos_w17_cp_payout_invoice_ar),
                                        placeholder = posText(Res.string.pos_w17_cp_payout_invoice_placeholder_en, Res.string.pos_w17_cp_payout_invoice_placeholder_ar),
                                        enabled = ready,
                                        clearable = true,
                                    )
                                },
                            )
                        } else if (supplierOptions.isNotEmpty()) {
                            PosSearchablePickerField(
                                selected = selectedSupplierOpt,
                                options = supplierOptions,
                                onSelect = { opt -> controller.changeInput(LocalSupplierInput.SUPPLIER_ID, opt?.value?.id?.value.orEmpty(), token) },
                                label = posText(Res.string.pos_w17_cp_payout_supplier_en, Res.string.pos_w17_cp_payout_supplier_ar),
                                placeholder = posText(Res.string.pos_w17_cp_payout_supplier_placeholder_en, Res.string.pos_w17_cp_payout_supplier_placeholder_ar),
                                enabled = ready,
                                clearable = true,
                            )
                        } else {
                            PosSearchablePickerField(
                                selected = selectedInvoiceOpt,
                                options = invoiceOptions,
                                onSelect = { opt -> controller.changeInput(LocalSupplierInput.INVOICE_ID, opt?.value?.id?.value.orEmpty(), token) },
                                label = posText(Res.string.pos_w17_cp_payout_invoice_en, Res.string.pos_w17_cp_payout_invoice_ar),
                                placeholder = posText(Res.string.pos_w17_cp_payout_invoice_placeholder_en, Res.string.pos_w17_cp_payout_invoice_placeholder_ar),
                                enabled = ready,
                                clearable = true,
                            )
                        }
                    }

                    Wave17ResponsivePair(
                        first = {
                            PosMoneyField(
                                value = state.payout,
                                onValueChange = { controller.changeInput(LocalSupplierInput.PAYOUT, it, token) },
                                label = posText(
                                    Res.string.pos_r2_currency_cash_payout_en,
                                    Res.string.pos_r2_currency_cash_payout_ar,
                                    language.currencyLabel(branchCurrency),
                                ),
                                currency = branchCurrency,
                                enabled = ready,
                            )
                        },
                        second = {
                            val currentReason = state.reason.trim()
                            val matchedPreset = SupplierPayoutReasonPreset.entries.firstOrNull {
                                it != SupplierPayoutReasonPreset.OTHER && it.code.equals(currentReason, ignoreCase = true)
                            }
                            val otherSelected = customReasonMode || (currentReason.isNotEmpty() && matchedPreset == null)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    posText(Res.string.pos_w17_cp_payout_reason_label_en, Res.string.pos_w17_cp_payout_reason_label_ar),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Muted,
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    PosChip(
                                        selected = !otherSelected && matchedPreset == SupplierPayoutReasonPreset.INVOICE_PAYMENT,
                                        onClick = {
                                            customReasonMode = false
                                            controller.changeInput(LocalSupplierInput.REASON, SupplierPayoutReasonPreset.INVOICE_PAYMENT.code, token)
                                        },
                                        enabled = ready,
                                        label = posText(Res.string.pos_w17_cp_payout_reason_invoice_en, Res.string.pos_w17_cp_payout_reason_invoice_ar),
                                    )
                                    PosChip(
                                        selected = !otherSelected && matchedPreset == SupplierPayoutReasonPreset.ADVANCE,
                                        onClick = {
                                            customReasonMode = false
                                            controller.changeInput(LocalSupplierInput.REASON, SupplierPayoutReasonPreset.ADVANCE.code, token)
                                        },
                                        enabled = ready,
                                        label = posText(Res.string.pos_w17_cp_payout_reason_advance_en, Res.string.pos_w17_cp_payout_reason_advance_ar),
                                    )
                                    PosChip(
                                        selected = !otherSelected && matchedPreset == SupplierPayoutReasonPreset.DELIVERY_FEE,
                                        onClick = {
                                            customReasonMode = false
                                            controller.changeInput(LocalSupplierInput.REASON, SupplierPayoutReasonPreset.DELIVERY_FEE.code, token)
                                        },
                                        enabled = ready,
                                        label = posText(Res.string.pos_w17_cp_payout_reason_delivery_en, Res.string.pos_w17_cp_payout_reason_delivery_ar),
                                    )
                                    PosChip(
                                        selected = otherSelected,
                                        onClick = {
                                            customReasonMode = true
                                            if (matchedPreset != null) {
                                                controller.changeInput(LocalSupplierInput.REASON, "", token)
                                            }
                                        },
                                        enabled = ready,
                                        label = posText(Res.string.pos_w17_cp_payout_reason_other_en, Res.string.pos_w17_cp_payout_reason_other_ar),
                                    )
                                }
                                if (otherSelected) {
                                    PosTextField(
                                        value = state.reason,
                                        label = posText(Res.string.pos_w17_cp_payout_reason_custom_label_en, Res.string.pos_w17_cp_payout_reason_custom_label_ar),
                                        placeholder = posText(Res.string.pos_w17_cp_payout_reason_custom_placeholder_en, Res.string.pos_w17_cp_payout_reason_custom_placeholder_ar),
                                        onChange = { controller.changeInput(LocalSupplierInput.REASON, it, token) },
                                        enabled = ready,
                                    )
                                }
                            }
                        },
                    )

                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_w17_cp_enter_id_manually_en, Res.string.pos_w17_cp_enter_id_manually_ar),
                        subtitle = posText(Res.string.pos_w17_cp_enter_id_manually_sub_en, Res.string.pos_w17_cp_enter_id_manually_sub_ar),
                        initiallyExpanded = state.inputProblem && state.supplierId.isBlank(),
                    ) {
                        Wave17ResponsivePair(
                            first = {
                                RetailInput(state.supplierId, posText(Res.string.pos_workflow_actual_supplier_id_en, Res.string.pos_workflow_actual_supplier_id_ar), ready) { controller.changeInput(LocalSupplierInput.SUPPLIER_ID, it, token) }
                            },
                            second = {
                                RetailInput(state.invoiceId, posText(Res.string.pos_workflow_posted_invoice_id_leave_empty_for_pa_en, Res.string.pos_workflow_posted_invoice_id_leave_empty_for_pa_ar), ready) {
                                    controller.changeInput(LocalSupplierInput.INVOICE_ID, it, token)
                                }
                            },
                        )
                    }

                    PosPrimaryButton(
                        text = posText(Res.string.pos_workflow_prepare_payout_en, Res.string.pos_workflow_prepare_payout_ar),
                        glyph = Glyph.WALLET,
                        onClick = { controller.preparePayout(token) },
                        enabled = ready,
                    )
                }
            }
            if (!state.freshPayoutAllowed && parent.purchasingQuery.includeCosts) Text(
                posText(Res.string.pos_workflow_new_supplier_payout_is_unavailable_f_en, Res.string.pos_workflow_new_supplier_payout_is_unavailable_f_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardHeading(
                    posText(Res.string.pos_workflow_pending_payouts_recovery_en, Res.string.pos_workflow_pending_payouts_recovery_ar),
                    posText(Res.string.pos_workflow_inspect_saved_supplier_payouts_or_lo_en, Res.string.pos_workflow_inspect_saved_supplier_payouts_or_lo_ar),
                    modifier = Modifier.weight(1f),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_workflow_read_saved_supplier_payouts_en, Res.string.pos_workflow_read_saved_supplier_payouts_ar),
                        glyph = Glyph.REFRESH,
                        onClick = { controller.loadPending(token) },
                        enabled = ready,
                    )
                    if (state.nextFactAfter != null) PosSecondaryButton(
                        text = posText(Res.string.pos_workflow_next_page_en, Res.string.pos_workflow_next_page_ar),
                        onClick = { controller.loadPending(token, next = true) },
                        enabled = ready,
                    )
                }
            }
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
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_w12_b4_technical_references_en, Res.string.pos_w12_b4_technical_references_ar),
                        initiallyExpanded = false,
                    ) {
                        value.originalActorId?.let { IdentifierText(posText(Res.string.pos_workflow_original_paying_custodian_en, Res.string.pos_workflow_original_paying_custodian_ar), it.value) }
                        value.recordingActorId?.let { IdentifierText(posText(Res.string.pos_workflow_actual_observation_recorder_en, Res.string.pos_workflow_actual_observation_recorder_ar), it.value) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (phase in LocalRetailObservationPhase.entries) if (controller.canPrepareSupervisedApplication(value, phase)) {
                            PosPrimaryButton(
                                text = if (phase == LocalRetailObservationPhase.ORIGINAL)
                                    posText(Res.string.pos_workflow_apply_original_outcome_en, Res.string.pos_workflow_apply_original_outcome_ar)
                                else posText(Res.string.pos_workflow_apply_resolved_outcome_en, Res.string.pos_workflow_apply_resolved_outcome_ar),
                                glyph = Glyph.CHECK,
                                onClick = { controller.supervisorApply(value, phase, token) },
                                enabled = ready,
                            )
                        }
                        PosSecondaryButton(
                            text = posText(Res.string.pos_workflow_review_again_en, Res.string.pos_workflow_review_again_ar),
                            onClick = { controller.reviewOriginal(value, token) },
                            enabled = ready,
                        )
                    }
                }
            } }
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w17_cp_payout_lookup_section_en, Res.string.pos_w17_cp_payout_lookup_section_ar),
                subtitle = posText(Res.string.pos_w17_cp_payout_lookup_section_sub_en, Res.string.pos_w17_cp_payout_lookup_section_sub_ar),
                initiallyExpanded = state.recoveryId.isNotBlank(),
            ) {
                RetailInput(state.recoveryId, posText(Res.string.pos_workflow_existing_supplier_recording_id_or_sa_en, Res.string.pos_workflow_existing_supplier_recording_id_or_sa_ar), ready) {
                    controller.changeInput(LocalSupplierInput.RECOVERY_ID, it, token)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_workflow_check_recorded_state_en, Res.string.pos_workflow_check_recorded_state_ar),
                        glyph = Glyph.SEARCH,
                        onClick = { controller.recoverInput(token) },
                        enabled = ready,
                    )
                    PosSecondaryButton(
                        text = posText(Res.string.pos_workflow_review_payout_evidence_en, Res.string.pos_workflow_review_payout_evidence_ar),
                        glyph = Glyph.EYE,
                        onClick = { controller.reviewOriginal(token) },
                        enabled = ready,
                    )
                }
            }
        }
    }

    if (hasActiveWork) {
        PosCard(padding = PaddingValues(18.dp)) {
            Wave17IconHeader(
                glyph = Glyph.WALLET,
                title = panelTitle,
                subtitle = posText(Res.string.pos_w17_cp_payout_sub_en, Res.string.pos_w17_cp_payout_sub_ar),
            )
            bodyContent()
        }
    } else {
        ExpandableDetailsSection(
            title = panelTitle,
            subtitle = posText(Res.string.pos_w17_cp_payout_sub_en, Res.string.pos_w17_cp_payout_sub_ar),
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
    PosCard(subtle = true) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(LocalAppLanguage.current.text(value.label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            StatusPill(
                text = when {
                    value.recorded -> posText(Res.string.pos_w17_cp_payout_status_recorded_en, Res.string.pos_w17_cp_payout_status_recorded_ar)
                    value.dispatched -> posText(Res.string.pos_w17_cp_payout_status_in_progress_en, Res.string.pos_w17_cp_payout_status_in_progress_ar)
                    else -> posText(Res.string.pos_w17_cp_payout_status_saved_en, Res.string.pos_w17_cp_payout_status_saved_ar)
                },
                caution = value.dispatched && !value.recorded,
                info = !value.dispatched && !value.recorded,
            )
        }
        RetailValues(value.summary)
        if (value.requiresNativeRetention && !value.recorded) Notice(posText(Res.string.pos_workflow_saved_linked_evidence_is_not_native_en, Res.string.pos_workflow_saved_linked_evidence_is_not_native_ar), caution = true, code = "POS-PUR-009", screen = "supplier.cash.panel")
        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b4_technical_references_en, Res.string.pos_w12_b4_technical_references_ar),
            initiallyExpanded = false,
        ) {
            IdentifierText(posText(Res.string.pos_workflow_saved_supplier_operation_id_en, Res.string.pos_workflow_saved_supplier_operation_id_ar), value.operationId.value)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (value.isPhysicalStart && !value.dispatched && !value.recorded) PosPrimaryButton(
                text = posText(Res.string.pos_w17_cp_payout_start_btn_en, Res.string.pos_w17_cp_payout_start_btn_ar),
                glyph = Glyph.PLAY,
                onClick = { confirmation = true },
                enabled = enabled && value.summary.isNotEmpty(),
            )
            if (!value.isPhysicalStart && !value.recorded) PosPrimaryButton(
                text = posText(Res.string.pos_w17_cp_payout_submit_btn_en, Res.string.pos_w17_cp_payout_submit_btn_ar),
                glyph = Glyph.CHECK,
                onClick = sql,
                enabled = enabled,
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_cp_payout_check_status_btn_en, Res.string.pos_w17_cp_payout_check_status_btn_ar),
                glyph = Glyph.REFRESH,
                onClick = recover,
                enabled = enabled,
            )
        }
    }
    if (confirmation) AlertDialog(onDismissRequest = { confirmation = false },
        title = { Text(posText(Res.string.pos_workflow_start_this_exact_saved_supplier_payo_en, Res.string.pos_workflow_start_this_exact_saved_supplier_payo_ar)) },
        text = { Text(posText(Res.string.pos_workflow_this_call_alone_is_not_a_payout_inst_en, Res.string.pos_workflow_this_call_alone_is_not_a_payout_inst_ar)) },
        confirmButton = { PosPrimaryButton(text = posText(Res.string.pos_w17_cp_payout_start_btn_en, Res.string.pos_w17_cp_payout_start_btn_ar), onClick = { confirmation = false; start() }, enabled = enabled) },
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
    PosCard(subtle = true) {
        RetailProgress(value)
        RetailValues(value.reviewValues)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (controller.canPrepareOwnApplication(value)) PosPrimaryButton(
                text = if (value.phase == LocalRetailObservationPhase.RESOLUTION)
                    posText(Res.string.pos_workflow_prepare_apply_of_actual_fixed_resolu_en, Res.string.pos_workflow_prepare_apply_of_actual_fixed_resolu_ar)
                else posText(Res.string.pos_workflow_prepare_apply_of_actual_original_sql_en, Res.string.pos_workflow_prepare_apply_of_actual_original_sql_ar),
                glyph = Glyph.CHECK,
                onClick = { controller.prepareApply(value, token) },
                enabled = enabled,
            )
            if (value.originalRecordingOperationId != null && value.state != LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED) PosSecondaryButton(
                text = posText(Res.string.pos_workflow_read_its_exact_own_original_source_n_en, Res.string.pos_workflow_read_its_exact_own_original_source_n_ar),
                glyph = Glyph.REFRESH,
                onClick = { controller.readOriginal(value, token) },
                enabled = enabled,
            )
        }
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
