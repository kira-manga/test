package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import kotlinx.coroutines.delay
import com.ukkera.pos.app.resources.*


private val RETAIL_GOOD_DURABLE_STATES = setOf(
    LocalRetailDurableState.FINANCIALLY_APPLIED,
    LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED,
    LocalRetailDurableState.COLLECTION_PREPARED,
)

/** Only rendered inside the already-active Nav3 entry, never an outgoing animation snapshot. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalRetailPhysicalScreen(controller: LocalRetailPhysicalController,
    parent: LocalWorkspaceState, token: NavigationToken, openCollection: () -> Unit) {
    val state by controller.state.collectAsState()
    if (parent.workflow !in retailWorkflows || state.workflow != parent.workflow ||
        state.reference != parent.reference || !controller.displayCurrent(token)) return
    val language = LocalAppLanguage.current
    val refundOnly = parent.workflow == LocalWorkflow.RETURNS
    val foodRefundLane = parent.workflow == LocalWorkflow.FOOD && state.foodRefundId != null
    val parentReady = !parent.working && parent.form == null && !parent.formFrozen
    val ready = parentReady && state.canPrepare
    LaunchedEffect(controller, token, state.instruction?.operationId) {
        if (state.instruction != null) while (true) {
            delay(200)
            controller.sampleInstruction(token) // Withdraw-only display sampling; never a grant.
        }
    }
    val live = state.instruction
    val hasActiveWork = live != null ||
        state.busy == LocalRetailBusy.STARTING ||
        state.working ||
        state.problem != null ||
        state.inputProblem ||
        state.notice != null ||
        state.capture != null ||
        state.preview != null ||
        state.saved.isNotEmpty() ||
        state.selected != null ||
        state.progress != null ||
        state.payment != null ||
        state.duesLoaded ||
        state.pendingLoaded ||
        state.facts.isNotEmpty() ||
        state.review != null
    val panelTitle = when (parent.workflow) {
        LocalWorkflow.FOOD -> if (foodRefundLane) posText(Res.string.pos_workflow_food_cash_refund_payout_recovery_en, Res.string.pos_workflow_food_cash_refund_payout_recovery_ar)
            else posText(Res.string.pos_workflow_food_cash_collection_reconciliation_en, Res.string.pos_workflow_food_cash_collection_reconciliation_ar)
        LocalWorkflow.RETURNS -> posText(Res.string.pos_workflow_refund_payout_reconciliation_en, Res.string.pos_workflow_refund_payout_reconciliation_ar)
        LocalWorkflow.EXCEPTIONS -> posText(Res.string.pos_workflow_supervisor_payment_refund_reconcilia_en, Res.string.pos_workflow_supervisor_payment_refund_reconcilia_ar)
        else -> posText(Res.string.pos_workflow_retail_collection_refund_reconciliat_en, Res.string.pos_workflow_retail_collection_refund_reconciliat_ar)
    }
    val panelSubtitle = when (parent.workflow) {
        LocalWorkflow.FOOD -> if (foodRefundLane) posText(Res.string.pos_workflow_prepare_or_recover_accepted_food_cas_en, Res.string.pos_workflow_prepare_or_recover_accepted_food_cas_ar)
            else posText(Res.string.pos_workflow_prepare_cash_collections_read_pendin_en, Res.string.pos_workflow_prepare_cash_collections_read_pendin_ar)
        LocalWorkflow.RETURNS -> posText(Res.string.pos_workflow_review_refunds_and_recover_pending_p_en, Res.string.pos_workflow_review_refunds_and_recover_pending_p_ar)
        LocalWorkflow.EXCEPTIONS -> posText(Res.string.pos_workflow_inspect_pending_physical_observation_en, Res.string.pos_workflow_inspect_pending_physical_observation_ar)
        else -> posText(Res.string.pos_workflow_prepare_collections_refund_payouts_o_en, Res.string.pos_workflow_prepare_collections_refund_payouts_o_ar)
    }
    val bodyContent: @Composable ColumnScope.() -> Unit = {
        ExpandableDetailsSection(
            title = posText(Res.string.pos_workflow_physical_payment_audit_rules_en, Res.string.pos_workflow_physical_payment_audit_rules_ar),
            subtitle = posText(Res.string.pos_workflow_separate_instruction_capture_retenti_en, Res.string.pos_workflow_separate_instruction_capture_retenti_ar),
            initiallyExpanded = false,
        ) {
            if (foodRefundLane) Notice(posText(Res.string.pos_workflow_pay_only_genuine_accepted_whole_unse_en, Res.string.pos_workflow_pay_only_genuine_accepted_whole_unse_ar))
            else if (parent.workflow == LocalWorkflow.FOOD) Notice(posText(Res.string.pos_workflow_cash_collection_uses_the_genuine_loc_en, Res.string.pos_workflow_cash_collection_uses_the_genuine_loc_ar))
            if (refundOnly) Notice(posText(Res.string.pos_workflow_payout_only_use_genuine_existing_acc_en, Res.string.pos_workflow_payout_only_use_genuine_existing_acc_ar))
            Notice(posText(Res.string.pos_workflow_an_instruction_a_captured_observatio_en, Res.string.pos_workflow_an_instruction_a_captured_observatio_ar))
        }
        PosFixedProgressSlot(visible = state.working)
        if (state.working) {
            Text(posText(Res.string.pos_workflow_waiting_for_the_original_request_loc_en, Res.string.pos_workflow_waiting_for_the_original_request_loc_ar),
                style = MaterialTheme.typography.bodySmall, color = Muted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        state.problem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-022", screen = "retail.physical.screen") }
        if (state.inputProblem) Notice(posText(Res.string.pos_workflow_choose_an_actual_outcome_complete_it_en, Res.string.pos_workflow_choose_an_actual_outcome_complete_it_ar), caution = true, code = "POS-OPS-021", screen = "retail.physical.screen")
        state.notice?.let { Notice(language.text(it), caution = true, code = "POS-OPS-020", screen = "retail.physical.screen") }
        if (live != null || state.busy == LocalRetailBusy.STARTING) {
            if (live != null && controller.instructionCurrent(token)) {
                Text(if (live.kind == LocalRetailPhysicalKind.PAYMENT)
                    posText(Res.string.pos_workflow_one_live_collection_instruction_en, Res.string.pos_workflow_one_live_collection_instruction_ar)
                else posText(Res.string.pos_workflow_one_live_refund_instruction_en, Res.string.pos_workflow_one_live_refund_instruction_ar),
                    style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
                RetailInstructionDetails(live)
                Notice(posText(Res.string.pos_workflow_perform_only_this_displayed_action_o_en, Res.string.pos_workflow_perform_only_this_displayed_action_o_ar), caution = true, code = "POS-OPS-019", screen = "retail.physical.screen")
                RetailObservationEditor(live, state.observation, parentReady && !state.working, resolution = false,
                    choose = { controller.chooseObservation(it, token) },
                    change = { field, value -> controller.changeInput(field, value, token) },
                    confirm = { controller.confirmObservation(it, token) })
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_capture_this_original_observation_no_en, Res.string.pos_workflow_capture_this_original_observation_no_ar),
                    onClick = { controller.capture(token) },
                    enabled = parentReady && !state.working && state.observation.confirmed,
                )
            } else Notice(posText(Res.string.pos_workflow_no_live_instruction_is_available_her_en, Res.string.pos_workflow_no_live_instruction_is_available_her_ar), caution = true, code = "POS-OPS-018", screen = "retail.physical.screen")
            OutlinedButton(onClick = { controller.endInstruction(token) }, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_workflow_end_instruction_stop_waiting_preserv_en, Res.string.pos_workflow_end_instruction_stop_waiting_preserv_ar))
            }
        } else {
            state.capture?.let { captured ->
                Notice(when (captured) {
                    is LocalRetailPhysicalCapture.CapturedInMemory -> posText(Res.string.pos_workflow_observation_captured_in_process_memo_en, Res.string.pos_workflow_observation_captured_in_process_memo_ar)
                    LocalRetailPhysicalCapture.InvalidInput -> posText(Res.string.pos_workflow_that_capture_accepted_no_valid_body_en, Res.string.pos_workflow_that_capture_accepted_no_valid_body_ar)
                    LocalRetailPhysicalCapture.Rejected -> posText(Res.string.pos_workflow_original_capture_was_not_granted_no_en, Res.string.pos_workflow_original_capture_was_not_granted_no_ar)
                    LocalRetailPhysicalCapture.Uncertain -> posText(Res.string.pos_workflow_capture_disposition_is_uncertain_its_en, Res.string.pos_workflow_capture_disposition_is_uncertain_its_ar)
                }, caution = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-OPS-017", screen = "retail.physical.screen")
                state.operationId?.let { id ->
                    OutlinedButton(onClick = { controller.recover(id, token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_workflow_read_authenticated_sql_progress_only_en, Res.string.pos_workflow_read_authenticated_sql_progress_only_ar))
                    }
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
                        initiallyExpanded = false,
                    ) {
                        IdentifierText(posText(Res.string.pos_workflow_original_observation_operation_en, Res.string.pos_workflow_original_observation_operation_ar), id.value)
                    }
                }
            }
            state.preview?.let { preview ->
                PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                    Text(language.text(preview.title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    RetailValues(preview.summary)
                    Notice(posText(Res.string.pos_workflow_saving_does_not_submit_this_command_en, Res.string.pos_workflow_saving_does_not_submit_this_command_ar))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = if (preview.saveAttempted) posText(Res.string.pos_workflow_retry_saving_same_id_and_body_en, Res.string.pos_workflow_retry_saving_same_id_and_body_ar)
                            else posText(Res.string.pos_workflow_durably_save_this_exact_request_en, Res.string.pos_workflow_durably_save_this_exact_request_ar),
                            onClick = { controller.stage(token) },
                            enabled = parentReady && !state.working,
                        )
                        if (!preview.saveAttempted) OutlinedButton(onClick = { controller.discardPreview(token) }, enabled = !state.working,
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_discard_unsaved_preview_en, Res.string.pos_workflow_discard_unsaved_preview_ar)) }
                    }
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
                        initiallyExpanded = false,
                    ) {
                        IdentifierText(posText(Res.string.pos_workflow_immutable_operation_id_en, Res.string.pos_workflow_immutable_operation_id_ar), preview.operationId.value)
                    }
                }
            }
            val operations = remember(state.selected, state.saved) {
                listOfNotNull(state.selected) + state.saved.filterNot { it.operationId == state.selected?.operationId }
            }
            operations.forEach { saved -> key(saved.operationId.value) {
                if (refundOnly && saved.financialKind == null) Notice(posText(Res.string.pos_workflow_saved_supervisor_review_its_financia_en, Res.string.pos_workflow_saved_supervisor_review_its_financia_ar))
                RetailSavedCard(saved, ready, start = { controller.start(saved.operationId, token) },
                    sql = { controller.continueSql(saved.operationId, token) }, recover = { controller.recover(saved.operationId, token) })
            } }
            state.progress?.let { progress ->
                RetailProgress(progress)
                if (!refundOnly && progress.collectionId != null) OutlinedButton(onClick = openCollection, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_workflow_open_current_collection_separate_sal_en, Res.string.pos_workflow_open_current_collection_separate_sal_ar))
                }
                RetailApplicationAction(progress, controller, token, ready)
                if (state.selected?.recorded == true && state.selected?.operationId == progress.operationId) OutlinedButton(
                    onClick = { controller.acknowledge(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_w12_b2_confirm_and_clear_en, Res.string.pos_w12_b2_confirm_and_clear_ar))
                }
            }
            if (foodRefundLane) {
                FoodRefundPhysicalReadPanel(state, controller, token, ready)
                FoodRefundSupervisorPanel(state, controller, token, ready)
            } else {
                CardHeading(posText(Res.string.pos_workflow_current_authorized_read_controls_en, Res.string.pos_workflow_current_authorized_read_controls_ar))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!refundOnly && parent.reference?.kind == LocalRecordKind.ORDER) OutlinedButton(onClick = { controller.beginCollection(token) }, enabled = ready,
                        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_w12_b2_start_payment_collection_en, Res.string.pos_w12_b2_start_payment_collection_ar)) }
                    if (!refundOnly && (parent.reference?.kind in setOf(LocalRecordKind.COLLECTION, LocalRecordKind.FOOD_COLLECTION) ||
                        parent.workflow == LocalWorkflow.FOOD && parent.foodQuery is LocalFoodUiQuery.Collection || state.progress?.collectionId != null)) OutlinedButton(
                        onClick = { controller.loadPayment(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_workflow_read_remaining_amount_and_current_te_en, Res.string.pos_workflow_read_remaining_amount_and_current_te_ar))
                    }
                    if (parent.workflow != LocalWorkflow.FOOD) OutlinedButton(onClick = { controller.loadRefunds(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_workflow_read_own_accepted_return_dues_en, Res.string.pos_workflow_read_own_accepted_return_dues_ar))
                    }
                    if (refundOnly && parent.reference?.let { it.kind == LocalRecordKind.RETURN_FINANCE && it.parentId != null } == true) OutlinedButton(
                        onClick = { controller.loadAcceptedRefunds(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_workflow_read_this_accepted_return_s_actual_p_en, Res.string.pos_workflow_read_this_accepted_return_s_actual_p_ar))
                    }
                    OutlinedButton(onClick = { controller.loadPending(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_w12_b2_refresh_pending_payments_en, Res.string.pos_w12_b2_refresh_pending_payments_ar))
                    }
                    if (parent.workflow == LocalWorkflow.FOOD) OutlinedButton(
                        onClick = { controller.loadPending(token, resolutions = true) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_workflow_read_own_food_resolution_pending_rep_en, Res.string.pos_workflow_read_own_food_resolution_pending_rep_ar))
                    }
                    if (state.nextFactAfter != null) OutlinedButton(onClick = { controller.loadPending(token, true) }, enabled = ready,
                        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                        Text(if (state.resolutionPendingPage)
                            posText(Res.string.pos_workflow_next_own_food_resolution_page_replac_en, Res.string.pos_workflow_next_own_food_resolution_page_replac_ar)
                        else if (parent.workflow == LocalWorkflow.FOOD)
                            posText(Res.string.pos_workflow_next_own_food_original_pending_page_en, Res.string.pos_workflow_next_own_food_original_pending_page_ar)
                        else if (refundOnly) posText(Res.string.pos_workflow_next_refund_filtered_sql_scan_page_en, Res.string.pos_workflow_next_refund_filtered_sql_scan_page_ar)
                        else posText(Res.string.pos_workflow_next_own_sql_pending_page_en, Res.string.pos_workflow_next_own_sql_pending_page_ar))
                    }
                }
                if (!refundOnly) state.payment?.let { context ->
                    HorizontalDivider(color = Outline)
                    Text(posText(Res.string.pos_workflow_remaining_en, Res.string.pos_workflow_remaining_ar, retailMoney(context.remaining), BilingualRtlFormatting.isolateCode(retailMoney(context.remaining))),
                        style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    RetailInput(state.paymentAmount, posText(Res.string.pos_workflow_this_partial_split_payment_amount_en, Res.string.pos_workflow_this_partial_split_payment_amount_ar), ready, decimal = true) {
                        controller.changeInput(LocalRetailInput.AMOUNT, it, token)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PosChip(
                            selected = state.tenderId == null,
                            onClick = { controller.chooseTender(null, token) },
                            enabled = ready,
                            label = posText(Res.string.pos_workflow_cash_en, Res.string.pos_workflow_cash_ar),
                        )
                        context.externalTenders.forEach { choice ->
                            PosChip(
                                selected = state.tenderId == choice.id,
                                onClick = { controller.chooseTender(choice.id, token) },
                                enabled = ready,
                                label = language.text(choice.label),
                            )
                        }
                    }
                    context.tenderProblem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-016", screen = "retail.physical.screen") }
                    if (context.nextAfter != null) OutlinedButton(onClick = { controller.loadPayment(token, true) }, enabled = ready,
                        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_next_current_tender_page_replaces_ch_en, Res.string.pos_workflow_next_current_tender_page_replaces_ch_ar)) }
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w12_b2_add_payment_en, Res.string.pos_w12_b2_add_payment_ar),
                        onClick = { controller.preparePayment(token) },
                        enabled = ready && context.remaining.minor > 0L,
                    )
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
                        initiallyExpanded = false,
                    ) {
                        IdentifierText(posText(Res.string.pos_workflow_current_collection_en, Res.string.pos_workflow_current_collection_ar), context.collectionId.value)
                    }
                }
                if (state.duesLoaded) RetailRefundReadPage(state, controller, token, ready)
                if (state.pendingLoaded && parent.workflow == LocalWorkflow.FOOD) Text(if (state.resolutionPendingPage)
                    posText(Res.string.pos_workflow_current_page_own_linked_food_resolut_en, Res.string.pos_workflow_current_page_own_linked_food_resolut_ar)
                else posText(Res.string.pos_workflow_current_page_own_food_originals_only_en, Res.string.pos_workflow_current_page_own_food_originals_only_ar),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                if (state.pendingLoaded && refundOnly) Text(posText(Res.string.pos_workflow_current_sql_page_refund_facts_only_w_en, Res.string.pos_workflow_current_sql_page_refund_facts_only_w_ar),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                if (state.pendingLoaded && state.facts.isEmpty()) Text(posText(Res.string.pos_workflow_no_own_pending_sql_facts_in_this_pag_en, Res.string.pos_workflow_no_own_pending_sql_facts_in_this_pag_ar),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                state.facts.forEach { fact ->
                    key(fact.operationId.value) {
                        RetailProgress(fact)
                        RetailApplicationAction(fact, controller, token, ready)
                    }
                }
                ExpandableDetailsSection(
                    title = posText(Res.string.pos_w12_b2_support_id_lookup_en, Res.string.pos_w12_b2_support_id_lookup_ar),
                    subtitle = posText(Res.string.pos_w12_b2_support_id_lookup_sub_en, Res.string.pos_w12_b2_support_id_lookup_sub_ar),
                    initiallyExpanded = state.review != null || state.recoveryId.isNotBlank(),
                    tag = "retail-support-id-lookup-disclosure",
                ) {
                    RetailInput(state.recoveryId, if (refundOnly)
                        posText(Res.string.pos_workflow_existing_refund_observation_id_or_sa_en, Res.string.pos_workflow_existing_refund_observation_id_or_sa_ar)
                    else posText(Res.string.pos_workflow_original_observation_id_or_saved_ope_en, Res.string.pos_workflow_original_observation_id_or_saved_ope_ar), ready) { controller.changeInput(LocalRetailInput.RECOVERY_ID, it, token) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { controller.recoverInput(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(posText(Res.string.pos_workflow_read_own_sql_result_fact_only_en, Res.string.pos_workflow_read_own_sql_result_fact_only_ar))
                        }
                        OutlinedButton(onClick = { controller.reviewOriginal(token) }, enabled = ready, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(if (parent.workflow == LocalWorkflow.FOOD)
                                posText(Res.string.pos_workflow_prepare_audited_food_supervisor_revi_en, Res.string.pos_workflow_prepare_audited_food_supervisor_revi_ar)
                            else posText(Res.string.pos_workflow_prepare_audited_supervisor_review_en, Res.string.pos_workflow_prepare_audited_supervisor_review_ar))
                        }
                        if (parent.workflow == LocalWorkflow.FOOD) OutlinedButton(onClick = { controller.reviewFoodRefundOriginal(token) }, enabled = ready,
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(posText(Res.string.pos_workflow_prepare_audited_food_refund_supervis_en, Res.string.pos_workflow_prepare_audited_food_refund_supervis_ar))
                        }
                        if (state.reviewedOriginalId != null && state.reviewedSubject != null) OutlinedButton(onClick = { controller.reviewOriginal(token, true) }, enabled = ready,
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(if (state.reviewedSubject == LocalPaymentSubject.FOOD)
                                posText(Res.string.pos_workflow_prepare_fresh_audited_food_review_of_en, Res.string.pos_workflow_prepare_fresh_audited_food_review_of_ar)
                            else posText(Res.string.pos_workflow_prepare_fresh_audited_review_of_orig_en, Res.string.pos_workflow_prepare_fresh_audited_review_of_orig_ar))
                        }
                    }
                    state.review?.let { review ->
                        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                            Text(posText(Res.string.pos_workflow_historical_audited_review_not_an_ins_en, Res.string.pos_workflow_historical_audited_review_not_an_ins_ar), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            review.reviewDisplay?.let { RetailInstructionDetails(it) }
                            RetailValues(review.reviewValues)
                            val usable = !refundOnly || review.financialKind == LocalRetailFinancialKind.REFUND &&
                                review.subject == LocalPaymentSubject.RETAIL && review.reviewDisplay?.kind == LocalRetailPhysicalKind.REFUND
                            if (!usable) Notice(posText(Res.string.pos_workflow_the_audited_target_is_not_a_retail_r_en, Res.string.pos_workflow_the_audited_target_is_not_a_retail_r_ar), caution = true, code = "POS-OPS-015", screen = "retail.physical.screen")
                            if (usable && !review.originalApplied) OutlinedButton(onClick = { controller.supervisorApply(LocalRetailObservationPhase.ORIGINAL, token) }, enabled = ready,
                                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_prepare_supervised_original_applicat_en, Res.string.pos_workflow_prepare_supervised_original_applicat_ar)) }
                            if (usable && review.resolutionRecorded && review.originalApplied) OutlinedButton(onClick = { controller.supervisorApply(LocalRetailObservationPhase.RESOLUTION, token) }, enabled = ready,
                                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_prepare_supervised_resolution_applic_en, Res.string.pos_workflow_prepare_supervised_resolution_applic_ar)) }
                            val display = review.reviewDisplay
                            if (usable && review.originalUnknown && !review.resolutionRecorded && display != null) {
                                Notice(posText(Res.string.pos_workflow_resolve_evidence_about_the_old_actio_en, Res.string.pos_workflow_resolve_evidence_about_the_old_actio_ar), caution = true, code = "POS-OPS-014", screen = "retail.physical.screen")
                                RetailObservationEditor(display, state.observation, ready, resolution = true,
                                    choose = { controller.chooseObservation(it, token) }, change = { field, value -> controller.changeInput(field, value, token) },
                                    confirm = { controller.confirmObservation(it, token) })
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_workflow_prepare_this_fixed_id_resolution_no_en, Res.string.pos_workflow_prepare_this_fixed_id_resolution_no_ar),
                                    onClick = { controller.resolve(token) },
                                    enabled = ready && state.observation.confirmed,
                                )
                            }
                            if (review.originalActorId != null || review.recordingActorId != null) {
                                ExpandableDetailsSection(
                                    title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
                                    initiallyExpanded = false,
                                ) {
                                    review.originalActorId?.let { IdentifierText(posText(Res.string.pos_workflow_immutable_original_custodian_en, Res.string.pos_workflow_immutable_original_custodian_ar), it.value) }
                                    review.recordingActorId?.let { IdentifierText(posText(Res.string.pos_workflow_actual_observation_recorder_en, Res.string.pos_workflow_actual_observation_recorder_ar), it.value) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (hasActiveWork) {
        PosCard(padding = PaddingValues(18.dp)) {
            CardHeading(panelTitle, panelSubtitle)
            bodyContent()
        }
    } else {
        ExpandableDetailsSection(
            title = panelTitle,
            subtitle = panelSubtitle,
            initiallyExpanded = false,
            tag = "retail-physical-panel-disclosure",
            content = bodyContent,
        )
    }
}

/** Existing refund evidence only. Current Resolve authority is checked by the Master for each action. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodRefundSupervisorPanel(state: LocalRetailWorkspace, controller: LocalRetailPhysicalController,
    token: NavigationToken, enabled: Boolean) {
    CardHeading(posText(Res.string.pos_workflow_separately_audited_food_refund_recov_en, Res.string.pos_workflow_separately_audited_food_refund_recov_ar))
    RetailInput(state.recoveryId, posText(Res.string.pos_workflow_original_food_refund_observation_id_en, Res.string.pos_workflow_original_food_refund_observation_id_ar), enabled) {
        controller.changeInput(LocalRetailInput.RECOVERY_ID, it, token)
    }
    OutlinedButton(onClick = { controller.reviewFoodRefundOriginal(token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
        Text(posText(Res.string.pos_workflow_review_refund_evidence_en, Res.string.pos_workflow_review_refund_evidence_ar))
    }
    val review = state.review?.takeIf { it.subject == LocalPaymentSubject.FOOD && it.financialKind == LocalRetailFinancialKind.REFUND &&
        it.state == LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED } ?: return
    Text(posText(Res.string.pos_workflow_historical_audited_evidence_no_new_p_en, Res.string.pos_workflow_historical_audited_evidence_no_new_p_ar), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
    review.reviewDisplay?.let { RetailInstructionDetails(it) }
    review.originalActorId?.let { IdentifierText(posText(Res.string.pos_workflow_original_cash_custodian_en, Res.string.pos_workflow_original_cash_custodian_ar), it.value) }
    review.recordingActorId?.let { IdentifierText(posText(Res.string.pos_workflow_actual_observation_recorder_en, Res.string.pos_workflow_actual_observation_recorder_ar), it.value) }
    RetailValues(review.reviewValues)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { controller.reviewFoodRefundOriginal(token, fresh = true) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_workflow_review_again_en, Res.string.pos_workflow_review_again_ar))
        }
        if (!review.originalApplied) OutlinedButton(onClick = { controller.supervisorApply(LocalRetailObservationPhase.ORIGINAL, token) }, enabled = enabled,
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_apply_original_outcome_en, Res.string.pos_workflow_apply_original_outcome_ar)) }
        if (review.originalApplied && review.resolutionRecorded) OutlinedButton(onClick = { controller.supervisorApply(LocalRetailObservationPhase.RESOLUTION, token) },
            enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_apply_resolved_outcome_en, Res.string.pos_workflow_apply_resolved_outcome_ar)) }
    }
    val display = review.reviewDisplay
    if (review.originalUnknown && review.originalApplied && !review.resolutionRecorded && display != null) {
        Notice(posText(Res.string.pos_workflow_use_genuine_evidence_about_the_old_p_en, Res.string.pos_workflow_use_genuine_evidence_about_the_old_p_ar), caution = true, code = "POS-OPS-013", screen = "retail.physical.screen")
        RetailObservationEditor(display, state.observation, enabled, resolution = true,
            choose = { controller.chooseObservation(it, token) }, change = { field, value -> controller.changeInput(field, value, token) },
            confirm = { controller.confirmObservation(it, token) })
        PosPrimaryButton(
            text = posText(Res.string.pos_workflow_record_resolution_evidence_en, Res.string.pos_workflow_record_resolution_evidence_ar),
            onClick = { controller.resolve(token) },
            enabled = enabled && state.observation.confirmed,
        )
    }
}

@Composable
internal fun RetailApplicationAction(value: LocalRetailPhysicalProgress, controller: LocalRetailPhysicalController,
    token: NavigationToken, enabled: Boolean) {
    if (controller.state.value.workflow == LocalWorkflow.RETURNS &&
        (value.financialKind != LocalRetailFinancialKind.REFUND || value.subject != LocalPaymentSubject.RETAIL)) return
    if (value.state !in setOf(LocalRetailDurableState.SQL_ORIGINAL_PENDING, LocalRetailDurableState.SQL_RESOLUTION_PENDING)) return
    if (value.recordingOperationId == null || value.phase == null) return
    val own = controller.canPrepareOwnApplication(value)
    if (!own && value.originalRecordingOperationId == null) return
    OutlinedButton(onClick = { controller.prepareApply(value, token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
        Text(if (own) posText(Res.string.pos_workflow_prepare_own_recorded_observation_app_en, Res.string.pos_workflow_prepare_own_recorded_observation_app_ar)
            else posText(Res.string.pos_workflow_prepare_fresh_audited_review_before_en, Res.string.pos_workflow_prepare_fresh_audited_review_before_ar))
    }
}

@Composable
private fun RetailRefundReadPage(state: LocalRetailWorkspace, controller: LocalRetailPhysicalController,
    token: NavigationToken, enabled: Boolean) {
    CardHeading(if (state.duesForSelectedReturn)
        posText(Res.string.pos_workflow_selected_accepted_return_actual_orig_en, Res.string.pos_workflow_selected_accepted_return_actual_orig_ar)
    else posText(Res.string.pos_workflow_own_accepted_return_dues_current_rep_en, Res.string.pos_workflow_own_accepted_return_dues_current_rep_ar))
    Text(posText(Res.string.pos_workflow_refunds_use_already_accepted_local_r_en, Res.string.pos_workflow_refunds_use_already_accepted_local_r_ar),
        style = MaterialTheme.typography.bodySmall, color = Muted)
    if (state.dues.isEmpty()) Text(posText(Res.string.pos_workflow_no_positive_recorded_due_in_this_suc_en, Res.string.pos_workflow_no_positive_recorded_due_in_this_suc_ar),
        style = MaterialTheme.typography.bodySmall, color = Muted)
    state.dues.forEach { due -> key(due.returnId.value, due.originalPaymentId.value) {
        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
            Text("\u2066${retailMoney(due.amount)} · ${due.tender}\u2069", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            if (due.unresolved) Notice(posText(Res.string.pos_workflow_an_earlier_refund_attempt_is_unresol_en, Res.string.pos_workflow_an_earlier_refund_attempt_is_unresol_ar), caution = true, code = "POS-OPS-012", screen = "retail.physical.screen")
            OutlinedButton(onClick = { controller.prepareRefund(due.returnId, due.originalPaymentId, token) }, enabled = enabled && !due.unresolved,
                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_prepare_refund_of_this_actual_due_en, Res.string.pos_workflow_prepare_refund_of_this_actual_due_ar)) }
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
                initiallyExpanded = false,
            ) {
                IdentifierText(posText(Res.string.pos_workflow_accepted_return_en, Res.string.pos_workflow_accepted_return_ar), due.returnId.value)
                IdentifierText(posText(Res.string.pos_workflow_original_sale_en, Res.string.pos_workflow_original_sale_ar), due.saleId.value)
                IdentifierText(posText(Res.string.pos_workflow_original_payment_en, Res.string.pos_workflow_original_payment_ar), due.originalPaymentId.value)
            }
        }
    } }
    if (state.dues.any { it.unresolved } && state.refundRecoveries.isEmpty()) Notice(posText(Res.string.pos_workflow_this_read_exposes_no_own_unresolved_en, Res.string.pos_workflow_this_read_exposes_no_own_unresolved_ar), caution = true, code = "POS-OPS-011", screen = "retail.physical.screen")
    if (state.refundRecoveries.isNotEmpty()) CardHeading(posText(Res.string.pos_workflow_own_existing_attempts_read_only_same_en, Res.string.pos_workflow_own_existing_attempts_read_only_same_ar))
    state.refundRecoveries.forEach { recovery -> key(recovery.returnId.value, recovery.attemptId.value) {
        PosCard(subtle = true, padding = PaddingValues(14.dp)) {
            Text("\u2066${retailMoney(recovery.amount)} · ${recovery.tender} · ${recovery.status}\u2069", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            if (recovery.protocolVersion == 3 && recovery.recordingOperationId != null) OutlinedButton(
                onClick = { controller.recoverRefund(recovery, token) }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_workflow_read_this_existing_v3_refund_attempt_en, Res.string.pos_workflow_read_this_existing_v3_refund_attempt_ar))
            } else Notice(posText(Res.string.pos_workflow_this_attempt_exposes_legacy_or_no_ge_en, Res.string.pos_workflow_this_attempt_exposes_legacy_or_no_ge_ar), caution = true, code = "POS-OPS-010", screen = "retail.physical.screen")
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
                initiallyExpanded = false,
            ) {
                IdentifierText(posText(Res.string.pos_workflow_existing_refund_attempt_en, Res.string.pos_workflow_existing_refund_attempt_ar), recovery.attemptId.value)
                IdentifierText(posText(Res.string.pos_workflow_original_intent_operation_en, Res.string.pos_workflow_original_intent_operation_ar), recovery.intentOperationId.value)
                IdentifierText(posText(Res.string.pos_workflow_existing_attempt_s_paying_session_en, Res.string.pos_workflow_existing_attempt_s_paying_session_ar), recovery.cashSessionId.value)
                recovery.recordingOperationId?.let { IdentifierText(posText(Res.string.pos_workflow_original_reserved_observation_en, Res.string.pos_workflow_original_reserved_observation_ar), it.value) }
            }
        }
    } }
    if (!state.duesForSelectedReturn && state.nextDueAfter != null) OutlinedButton(onClick = { controller.loadRefunds(token, true) }, enabled = enabled,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_next_accepted_return_replaces_page_en, Res.string.pos_workflow_next_accepted_return_replaces_page_ar)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RetailSavedCard(value: LocalRetailSavedOperation, enabled: Boolean, start: () -> Unit, sql: () -> Unit, recover: () -> Unit) {
    var confirmation by remember(value.operationId) { mutableStateOf(false) }
    val language = LocalAppLanguage.current
    PosCard(subtle = true, padding = PaddingValues(14.dp)) {
        Text(language.text(value.label), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        RetailValues(value.summary)
        Notice(when {
            value.recorded -> posText(Res.string.pos_workflow_result_recorded_read_its_exact_state_en, Res.string.pos_workflow_result_recorded_read_its_exact_state_ar)
            value.dispatched -> posText(Res.string.pos_workflow_previously_dispatched_unresolved_unt_en, Res.string.pos_workflow_previously_dispatched_unresolved_unt_ar)
            else -> posText(Res.string.pos_workflow_request_durably_saved_not_dispatched_en, Res.string.pos_workflow_request_durably_saved_not_dispatched_ar)
        }, caution = value.dispatched && !value.recorded, code = "POS-OPS-009", screen = "retail.physical.screen")
        if (value.requiresNativeRetention && !value.recorded) Notice(posText(Res.string.pos_workflow_this_saved_linked_resolution_input_i_en, Res.string.pos_workflow_this_saved_linked_resolution_input_i_ar), caution = true, code = "POS-OPS-008", screen = "retail.physical.screen")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = recover, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_recover_same_id_only_en, Res.string.pos_workflow_recover_same_id_only_ar)) }
            if (value.isPhysicalStart && !value.dispatched && !value.recorded) Button(onClick = { confirmation = true },
                enabled = enabled && value.summary.isNotEmpty(), shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_w12_b2_start_payment_collection_en, Res.string.pos_w12_b2_start_payment_collection_ar)) }
            if (!value.isPhysicalStart && !value.recorded) Button(onClick = sql, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                Text(if (value.requiresNativeRetention)
                    posText(Res.string.pos_workflow_retain_saved_linked_resolution_no_ne_en, Res.string.pos_workflow_retain_saved_linked_resolution_no_ne_ar)
                else posText(Res.string.pos_workflow_submit_saved_sql_only_command_en, Res.string.pos_workflow_submit_saved_sql_only_command_ar))
            }
        }
        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
            initiallyExpanded = false,
        ) {
            IdentifierText(posText(Res.string.pos_workflow_saved_operation_id_en, Res.string.pos_workflow_saved_operation_id_ar), value.operationId.value)
        }
    }
    if (confirmation) AlertDialog(
        onDismissRequest = { confirmation = false },
        shape = RoundedCornerShape(20.dp),
        containerColor = SurfaceWhite,
        title = { Text(posText(Res.string.pos_workflow_start_this_exact_saved_attempt_once_en, Res.string.pos_workflow_start_this_exact_saved_attempt_once_ar)) },
        text = { Text(posText(Res.string.pos_workflow_this_call_alone_is_not_an_instructio_en, Res.string.pos_workflow_this_call_alone_is_not_an_instructio_ar)) },
        confirmButton = { Button(onClick = { confirmation = false; start() }, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_w12_b2_start_payment_collection_en, Res.string.pos_w12_b2_start_payment_collection_ar))
        } },
        dismissButton = { TextButton(onClick = { confirmation = false }, modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar)) } },
    )
}

@Composable
internal fun RetailInstructionDetails(value: LocalRetailInstructionDisplay) {
    Text("\u2066${retailMoney(value.amount)} · ${value.tender}\u2069", style = MaterialTheme.typography.titleLarge)
    Text(posText(Res.string.pos_workflow_external_payments_are_cashier_attest_en, Res.string.pos_workflow_external_payments_are_cashier_attest_ar))
    ExpandableDetailsSection(
        title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
        initiallyExpanded = false,
    ) {
        IdentifierText(posText(Res.string.pos_workflow_original_start_operation_en, Res.string.pos_workflow_original_start_operation_ar), value.operationId.value)
        IdentifierText(posText(Res.string.pos_workflow_document_attempt_target_en, Res.string.pos_workflow_document_attempt_target_ar), value.documentId.value)
        IdentifierText(posText(Res.string.pos_workflow_original_cash_session_unchanged_en, Res.string.pos_workflow_original_cash_session_unchanged_ar), value.cashSessionId.value)
        IdentifierText(posText(Res.string.pos_food_original_observation_id_en, Res.string.pos_food_original_observation_id_ar), value.recordingOperationId.value)
        IdentifierText(posText(Res.string.pos_workflow_pre_reserved_resolution_id_en, Res.string.pos_workflow_pre_reserved_resolution_id_ar), value.resolutionOperationId.value)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RetailObservationEditor(display: LocalRetailInstructionDisplay, draft: LocalRetailObservationDraft,
    enabled: Boolean, resolution: Boolean, choose: (LocalRetailObserved) -> Unit,
    change: (LocalRetailInput, String) -> Unit, confirm: (Boolean) -> Unit) {
    Text(posText(Res.string.pos_workflow_what_actually_happened_no_default_ou_en, Res.string.pos_workflow_what_actually_happened_no_default_ou_ar), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LocalRetailObserved.entries.filterNot { resolution && it == LocalRetailObserved.UNKNOWN ||
            display.kind == LocalRetailPhysicalKind.PAYMENT && it == LocalRetailObserved.CASH_PAID ||
            display.kind == LocalRetailPhysicalKind.REFUND && it == LocalRetailObserved.CASH_RECEIVED }.forEach { choice ->
            FilterChip(
                selected = draft.selected == choice,
                onClick = { choose(choice) },
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                colors = posFilterChipColors(),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = enabled,
                    selected = draft.selected == choice,
                    borderColor = Outline,
                    selectedBorderColor = PrimaryEmerald,
                    borderWidth = 1.dp,
                    selectedBorderWidth = 1.5.dp,
                ),
                modifier = Modifier.touchTarget(),
                label = { Text(when (choice) {
                LocalRetailObserved.UNKNOWN -> posText(Res.string.pos_workflow_unknown_en, Res.string.pos_workflow_unknown_ar)
                LocalRetailObserved.NOT_PAID -> posText(Res.string.pos_workflow_not_paid_en, Res.string.pos_workflow_not_paid_ar)
                LocalRetailObserved.CASH_RECEIVED -> posText(Res.string.pos_workflow_cash_actually_received_en, Res.string.pos_workflow_cash_actually_received_ar)
                LocalRetailObserved.CASH_PAID -> if (display.subject == LocalPaymentSubject.FOOD)
                    posText(Res.string.pos_workflow_cash_actually_paid_enter_the_actual_en, Res.string.pos_workflow_cash_actually_paid_enter_the_actual_ar)
                    else posText(Res.string.pos_workflow_cash_refund_of_actually_paid_en, Res.string.pos_workflow_cash_refund_of_actually_paid_ar, retailMoney(display.amount), BilingualRtlFormatting.isolateCode(retailMoney(display.amount)))
                LocalRetailObserved.EXTERNAL_ATTESTED -> posText(Res.string.pos_workflow_external_attestation_of_en, Res.string.pos_workflow_external_attestation_of_ar, retailMoney(display.amount), BilingualRtlFormatting.isolateCode(retailMoney(display.amount)))
            }) },
            )
        }
    }
    when (draft.selected) {
        LocalRetailObserved.CASH_RECEIVED -> {
            RetailInput(draft.received, posText(Res.string.pos_workflow_actually_received_en, Res.string.pos_workflow_actually_received_ar, display.amount.currency.name), enabled, true) { change(LocalRetailInput.RECEIVED, it) }
            RetailInput(draft.change, posText(Res.string.pos_workflow_change_actually_given_en, Res.string.pos_workflow_change_actually_given_ar, display.amount.currency.name), enabled, true) { change(LocalRetailInput.CHANGE, it) }
        }
        LocalRetailObserved.NOT_PAID -> {
            val presetCancelled = posText(Res.string.pos_w12_b2_not_paid_customer_cancelled_en, Res.string.pos_w12_b2_not_paid_customer_cancelled_ar)
            val presetDeclined = posText(Res.string.pos_w12_b2_not_paid_card_declined_en, Res.string.pos_w12_b2_not_paid_card_declined_ar)
            val presetInsufficient = posText(Res.string.pos_w12_b2_not_paid_insufficient_cash_en, Res.string.pos_w12_b2_not_paid_insufficient_cash_ar)
            val presetOther = posText(Res.string.pos_w12_b2_not_paid_other_en, Res.string.pos_w12_b2_not_paid_other_ar)
            val presets = listOf(
                "CANCELLED" to presetCancelled,
                "DECLINED" to presetDeclined,
                "INSUFFICIENT" to presetInsufficient,
                "OTHER" to presetOther,
            )
            var selectedNotPaidPreset by remember(display.operationId) {
                mutableStateOf<String?>(
                    when {
                        draft.reason.startsWith(presetCancelled) -> "CANCELLED"
                        draft.reason.startsWith(presetDeclined) -> "DECLINED"
                        draft.reason.startsWith(presetInsufficient) -> "INSUFFICIENT"
                        draft.reason.isNotBlank() -> "OTHER"
                        else -> null
                    },
                )
            }
            var notPaidNote by remember(display.operationId) {
                mutableStateOf(
                    if (selectedNotPaidPreset == "OTHER") draft.reason else "",
                )
            }
            Text(
                posText(Res.string.pos_w12_b2_not_paid_reason_label_en, Res.string.pos_w12_b2_not_paid_reason_label_ar),
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                presets.forEach { (presetKey, presetLabel) ->
                    PosChip(
                        selected = selectedNotPaidPreset == presetKey,
                        enabled = enabled,
                        onClick = {
                            selectedNotPaidPreset = presetKey
                            if (presetKey == "OTHER") {
                                change(LocalRetailInput.REASON, notPaidNote.trim())
                            } else {
                                val combined = if (notPaidNote.isBlank()) presetLabel else "$presetLabel — ${notPaidNote.trim()}"
                                change(LocalRetailInput.REASON, combined.take(256))
                            }
                        },
                        label = presetLabel,
                    )
                }
            }
            RetailInput(
                value = notPaidNote,
                label = if (selectedNotPaidPreset == "OTHER" || selectedNotPaidPreset == null) {
                    posText(Res.string.pos_workflow_reason_for_actual_non_payment_en, Res.string.pos_workflow_reason_for_actual_non_payment_ar)
                } else {
                    posText(Res.string.pos_w12_b2_not_paid_note_optional_en, Res.string.pos_w12_b2_not_paid_note_optional_ar)
                },
                enabled = enabled,
                ltr = false,
            ) { rawNote ->
                notPaidNote = rawNote.take(200)
                val activePresetLabel = presets.firstOrNull { it.first == selectedNotPaidPreset && it.first != "OTHER" }?.second
                val combined = when {
                    activePresetLabel == null -> rawNote
                    rawNote.isBlank() -> activePresetLabel
                    else -> "$activePresetLabel — ${rawNote.trim()}"
                }
                change(LocalRetailInput.REASON, combined.take(256))
            }
        }
        LocalRetailObserved.CASH_PAID -> if (display.subject == LocalPaymentSubject.FOOD) {
            RetailInput(draft.paid, posText(Res.string.pos_workflow_actually_paid_no_default_en, Res.string.pos_workflow_actually_paid_no_default_ar, display.amount.currency.name),
                enabled, decimal = true) { change(LocalRetailInput.PAID, it) }
        }
        LocalRetailObserved.EXTERNAL_ATTESTED -> {
            RetailInput(draft.terminal, if (display.requiresTerminal) posText(Res.string.pos_workflow_actual_terminal_required_by_original_en, Res.string.pos_workflow_actual_terminal_required_by_original_ar)
                else posText(Res.string.pos_workflow_actual_terminal_if_present_en, Res.string.pos_workflow_actual_terminal_if_present_ar), enabled) { change(LocalRetailInput.TERMINAL, it) }
            RetailInput(draft.reference, if (display.requiresReference) posText(Res.string.pos_workflow_actual_reference_required_by_origina_en, Res.string.pos_workflow_actual_reference_required_by_origina_ar)
                else posText(Res.string.pos_workflow_actual_reference_if_present_en, Res.string.pos_workflow_actual_reference_if_present_ar), enabled) { change(LocalRetailInput.REFERENCE, it) }
        }
        else -> Unit
    }
    if (display.subject == LocalPaymentSubject.FOOD && display.kind == LocalRetailPhysicalKind.REFUND) Notice(posText(Res.string.pos_workflow_enter_the_amount_actually_paid_even_en, Res.string.pos_workflow_enter_the_amount_actually_paid_even_ar))
    else Notice(posText(Res.string.pos_workflow_cash_collection_preserves_actual_rec_en, Res.string.pos_workflow_cash_collection_preserves_actual_rec_ar))
    ConfirmRow(if (resolution) posText(Res.string.pos_workflow_i_am_recording_evidence_about_the_ol_en, Res.string.pos_workflow_i_am_recording_evidence_about_the_ol_ar)
        else posText(Res.string.pos_workflow_this_is_my_actual_observation_of_thi_en, Res.string.pos_workflow_this_is_my_actual_observation_of_thi_ar),
        draft.confirmed, enabled, confirm)
}

@Composable
internal fun RetailInput(value: String, label: String, enabled: Boolean, decimal: Boolean = false,
    ltr: Boolean = true, change: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = change, label = { Text(label) }, enabled = enabled, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.let { if (ltr) it.copy(textDirection = TextDirection.Ltr) else it },
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Text), modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun RetailValues(values: List<LocalRecordValue>) {
    val language = LocalAppLanguage.current
    values.forEach { value ->
        Text(language.text(value.label), style = MaterialTheme.typography.labelMedium)
        Text(if (value.value.english == value.value.arabic) "\u2066${value.value.english}\u2069" else language.text(value.value))
    }
}

@Composable
internal fun RetailProgress(value: LocalRetailPhysicalProgress) {
    val language = LocalAppLanguage.current
    val isGoodState = value.state in RETAIL_GOOD_DURABLE_STATES
    PosCard(subtle = true, padding = PaddingValues(14.dp)) {
        StatusPill(
            text = when (value.state) {
                LocalRetailDurableState.SAVED_NOT_DISPATCHED -> posText(Res.string.pos_workflow_saved_not_dispatched_en, Res.string.pos_workflow_saved_not_dispatched_ar)
                LocalRetailDurableState.DISPATCH_UNRESOLVED -> posText(Res.string.pos_workflow_dispatch_unresolved_en, Res.string.pos_workflow_dispatch_unresolved_ar)
                LocalRetailDurableState.START_RECORDED_NO_INSTRUCTION -> posText(Res.string.pos_workflow_start_recorded_no_instruction_here_en, Res.string.pos_workflow_start_recorded_no_instruction_here_ar)
                LocalRetailDurableState.COLLECTION_PREPARED -> posText(Res.string.pos_workflow_collection_prepared_no_money_en, Res.string.pos_workflow_collection_prepared_no_money_ar)
                LocalRetailDurableState.STOCK_HELD_NO_INSTRUCTION -> posText(Res.string.pos_workflow_stock_held_no_instruction_en, Res.string.pos_workflow_stock_held_no_instruction_ar)
                LocalRetailDurableState.SQL_ORIGINAL_PENDING -> posText(Res.string.pos_workflow_sql_original_observation_pending_en, Res.string.pos_workflow_sql_original_observation_pending_ar)
                LocalRetailDurableState.SQL_RESOLUTION_PENDING -> posText(Res.string.pos_workflow_sql_resolution_pending_en, Res.string.pos_workflow_sql_resolution_pending_ar)
                LocalRetailDurableState.OBSERVATION_APPLIED_UNRESOLVED -> posText(Res.string.pos_workflow_unknown_applied_still_unresolved_en, Res.string.pos_workflow_unknown_applied_still_unresolved_ar)
                LocalRetailDurableState.OBSERVATION_APPLIED_NO_MONEY -> posText(Res.string.pos_workflow_not_paid_applied_no_money_movement_en, Res.string.pos_workflow_not_paid_applied_no_money_movement_ar)
                LocalRetailDurableState.OBSERVATION_ALREADY_APPLIED -> posText(Res.string.pos_workflow_already_applied_inspect_original_out_en, Res.string.pos_workflow_already_applied_inspect_original_out_ar)
                LocalRetailDurableState.FINANCIALLY_APPLIED -> posText(Res.string.pos_workflow_recorded_attestation_financially_app_en, Res.string.pos_workflow_recorded_attestation_financially_app_ar)
                LocalRetailDurableState.REJECTED -> posText(Res.string.pos_workflow_this_sql_command_was_refused_en, Res.string.pos_workflow_this_sql_command_was_refused_ar)
                LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED -> posText(Res.string.pos_workflow_supervisor_review_durably_audited_en, Res.string.pos_workflow_supervisor_review_durably_audited_ar)
            },
            caution = !isGoodState && value.state != LocalRetailDurableState.REJECTED,
            error = value.state == LocalRetailDurableState.REJECTED,
        )
        Notice(language.text(value.message), caution = !isGoodState, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, code = "POS-OPS-007", screen = "retail.physical.screen")
        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b2_technical_references_en, Res.string.pos_w12_b2_technical_references_ar),
            initiallyExpanded = false,
        ) {
            IdentifierText(posText(Res.string.pos_workflow_operation_being_viewed_en, Res.string.pos_workflow_operation_being_viewed_ar), value.operationId.value)
            value.originalRecordingOperationId?.let { IdentifierText(posText(Res.string.pos_workflow_immutable_original_observation_opera_en, Res.string.pos_workflow_immutable_original_observation_opera_ar), it.value) }
            value.recordingOperationId?.let { IdentifierText(posText(Res.string.pos_workflow_recorded_observation_operation_en, Res.string.pos_workflow_recorded_observation_operation_ar), it.value) }
            value.resolutionOperationId?.let { IdentifierText(posText(Res.string.pos_workflow_reserved_resolution_operation_en, Res.string.pos_workflow_reserved_resolution_operation_ar), it.value) }
        }
    }
}
