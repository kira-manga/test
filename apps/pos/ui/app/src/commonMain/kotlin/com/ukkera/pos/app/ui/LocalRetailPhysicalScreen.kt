package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import kotlinx.coroutines.delay

private val RETAIL_GOOD_DURABLE_STATES = setOf(
    LocalRetailDurableState.FINANCIALLY_APPLIED,
    LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED,
    LocalRetailDurableState.COLLECTION_PREPARED,
)

/** Flat section container used inside the single outer [PosCard] so there is zero nested card soup. */
@Composable
private fun RetailFlatStepSection(
    accentSurface: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Surface(
        color = if (accentSurface) tokens.surface.card else tokens.surface.sunken,
        shape = RoundedCornerShape(tokens.radius.xl),
        border = BorderStroke(1.dp, if (accentSurface) tokens.border.default else tokens.border.subtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
private fun progressDetailEntries(value: LocalRetailPhysicalProgress): List<PosTechnicalDetailEntry> = buildList {
    add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_operation_being_viewed_en, Res.string.pos_workflow_operation_being_viewed_ar), value.operationId.value))
    value.originalRecordingOperationId?.let {
        add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_reference_label_en, Res.string.pos_w17_food_reference_label_ar), it.value))
    }
    value.recordingOperationId?.let {
        add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_saved_reference_en, Res.string.pos_w17_food_saved_reference_ar), it.value))
    }
    value.resolutionOperationId?.let {
        add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_reserved_resolution_operation_en, Res.string.pos_workflow_reserved_resolution_operation_ar), it.value))
    }
}

@Composable
private fun instructionDetailEntries(value: LocalRetailInstructionDisplay): List<PosTechnicalDetailEntry> = listOf(
    PosTechnicalDetailEntry(posText(Res.string.pos_workflow_original_start_operation_en, Res.string.pos_workflow_original_start_operation_ar), value.operationId.value),
    PosTechnicalDetailEntry(posText(Res.string.pos_workflow_document_attempt_target_en, Res.string.pos_workflow_document_attempt_target_ar), value.documentId.value),
    PosTechnicalDetailEntry(posText(Res.string.pos_workflow_original_cash_session_unchanged_en, Res.string.pos_workflow_original_cash_session_unchanged_ar), value.cashSessionId.value),
    PosTechnicalDetailEntry(posText(Res.string.pos_food_original_observation_id_en, Res.string.pos_food_original_observation_id_ar), value.recordingOperationId.value),
    PosTechnicalDetailEntry(posText(Res.string.pos_workflow_pre_reserved_resolution_id_en, Res.string.pos_workflow_pre_reserved_resolution_id_ar), value.resolutionOperationId.value),
)

/** Only rendered inside the already-active Nav3 entry, never an outgoing animation snapshot. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalRetailPhysicalScreen(
    controller: LocalRetailPhysicalController,
    parent: LocalWorkspaceState,
    token: NavigationToken,
    openCollection: () -> Unit,
) {
    val state by controller.state.collectAsState()
    if (parent.workflow !in retailWorkflows || state.workflow != parent.workflow ||
        state.reference != parent.reference || !controller.displayCurrent(token)
    ) return
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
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
    var controlsExpanded by remember(parent.workflow, parent.reference) { mutableStateOf(false) }

    val panelTitle = when (parent.workflow) {
        LocalWorkflow.FOOD -> if (foodRefundLane) posText(Res.string.pos_w17_pay_card_title_food_refund_en, Res.string.pos_w17_pay_card_title_food_refund_ar)
        else posText(Res.string.pos_w17_pay_card_title_food_collect_en, Res.string.pos_w17_pay_card_title_food_collect_ar)
        LocalWorkflow.RETURNS -> posText(Res.string.pos_w17_pay_card_title_refund_en, Res.string.pos_w17_pay_card_title_refund_ar)
        LocalWorkflow.EXCEPTIONS -> posText(Res.string.pos_w17_pay_card_title_supervisor_en, Res.string.pos_w17_pay_card_title_supervisor_ar)
        else -> posText(Res.string.pos_w17_pay_card_title_retail_en, Res.string.pos_w17_pay_card_title_retail_ar)
    }
    val panelSubtitle = when (parent.workflow) {
        LocalWorkflow.FOOD -> if (foodRefundLane) posText(Res.string.pos_w17_pay_card_sub_food_refund_en, Res.string.pos_w17_pay_card_sub_food_refund_ar)
        else posText(Res.string.pos_w17_pay_card_sub_food_collect_en, Res.string.pos_w17_pay_card_sub_food_collect_ar)
        LocalWorkflow.RETURNS -> posText(Res.string.pos_w17_pay_card_sub_refund_en, Res.string.pos_w17_pay_card_sub_refund_ar)
        LocalWorkflow.EXCEPTIONS -> posText(Res.string.pos_w17_pay_card_sub_supervisor_en, Res.string.pos_w17_pay_card_sub_supervisor_ar)
        else -> posText(Res.string.pos_w17_pay_card_sub_retail_en, Res.string.pos_w17_pay_card_sub_retail_ar)
    }
    val panelGlyph = when {
        foodRefundLane || refundOnly -> Glyph.REFRESH
        parent.workflow == LocalWorkflow.EXCEPTIONS -> Glyph.SHIELD
        else -> Glyph.WALLET
    }

    val operations = remember(state.selected, state.saved) {
        listOfNotNull(state.selected) + state.saved.filterNot { it.operationId == state.selected?.operationId }
    }
    // Progressive active-step focus: determine whether a past completed progress notice can fold into header ⓘ.
    val hasLiveOrStagedStep = live != null || state.busy == LocalRetailBusy.STARTING || state.capture != null || state.preview != null
    val progressHasActionableCta = state.progress?.let { progress ->
        (!refundOnly && progress.collectionId != null) ||
            (progress.state in setOf(LocalRetailDurableState.SQL_ORIGINAL_PENDING, LocalRetailDurableState.SQL_RESOLUTION_PENDING) &&
                progress.recordingOperationId != null && progress.phase != null) ||
            (state.selected?.recorded == true && state.selected?.operationId == progress.operationId)
    } == true
    val foldPastProgressIntoHeader = state.progress != null &&
        (hasLiveOrStagedStep || state.payment != null) &&
        !progressHasActionableCta &&
        state.progress?.state in RETAIL_GOOD_DURABLE_STATES

    val headerInfoEntries = buildList {
        if (foldPastProgressIntoHeader) {
            state.progress?.let { addAll(progressDetailEntries(it)) }
        }
        state.payment?.let { ctx ->
            add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_reference_label_en, Res.string.pos_w17_food_reference_label_ar), ctx.collectionId.value))
        }
    }

    val bodyContent: @Composable ColumnScope.() -> Unit = {
        PosFixedProgressSlot(visible = state.working)
        if (state.working) {
            Text(
                posText(Res.string.pos_w17_pay_working_en, Res.string.pos_w17_pay_working_ar),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        state.problem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-022", screen = "retail.physical.screen") }
        if (state.inputProblem) {
            Notice(
                posText(Res.string.pos_w17_pay_input_problem_en, Res.string.pos_w17_pay_input_problem_ar),
                caution = true,
                code = "POS-OPS-021",
                screen = "retail.physical.screen",
            )
        }
        state.notice?.let { Notice(language.text(it), caution = true, code = "POS-OPS-020", screen = "retail.physical.screen") }

        if (live != null || state.busy == LocalRetailBusy.STARTING) {
            if (live != null && controller.instructionCurrent(token)) {
                RetailFlatStepSection(accentSurface = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(color = tokens.brand.container, shape = RoundedCornerShape(10.dp)) {
                            PosIcon(
                                if (live.kind == LocalRetailPhysicalKind.PAYMENT) Glyph.WALLET else Glyph.REFRESH,
                                tint = tokens.brand.action,
                                modifier = Modifier.padding(9.dp).size(18.dp),
                            )
                        }
                        Text(
                            if (live.kind == LocalRetailPhysicalKind.PAYMENT) {
                                posText(Res.string.pos_w17_pay_live_collect_title_en, Res.string.pos_w17_pay_live_collect_title_ar)
                            } else {
                                posText(Res.string.pos_w17_pay_live_refund_title_en, Res.string.pos_w17_pay_live_refund_title_ar)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.text.primary,
                            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Assertive },
                        )
                        StatusPill(
                            text = posText(Res.string.pos_w18_food_pay_active_step_en, Res.string.pos_w18_food_pay_active_step_ar),
                            info = true,
                        )
                    }
                    RetailInstructionDetails(live)
                    Notice(
                        posText(Res.string.pos_w17_pay_live_guidance_en, Res.string.pos_w17_pay_live_guidance_ar),
                        caution = true,
                        code = "POS-OPS-019",
                        screen = "retail.physical.screen",
                    )
                    RetailObservationEditor(
                        live,
                        state.observation,
                        parentReady && !state.working,
                        resolution = false,
                        choose = { controller.chooseObservation(it, token) },
                        change = { field, value -> controller.changeInput(field, value, token) },
                        confirm = { controller.confirmObservation(it, token) },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosSuccessButton(
                            text = posText(Res.string.pos_w17_pay_live_confirm_cta_en, Res.string.pos_w17_pay_live_confirm_cta_ar),
                            onClick = { controller.capture(token) },
                            enabled = parentReady && !state.working && state.observation.confirmed,
                            glyph = Glyph.CHECK,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_pay_live_close_en, Res.string.pos_w17_pay_live_close_ar),
                            onClick = { controller.endInstruction(token) },
                            glyph = Glyph.CLOSE,
                        )
                    }
                }
            } else {
                Notice(
                    posText(Res.string.pos_w17_pay_live_unavailable_en, Res.string.pos_w17_pay_live_unavailable_ar),
                    caution = true,
                    code = "POS-OPS-018",
                    screen = "retail.physical.screen",
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_pay_live_close_en, Res.string.pos_w17_pay_live_close_ar),
                    onClick = { controller.endInstruction(token) },
                    glyph = Glyph.CLOSE,
                )
            }
        } else {
            state.capture?.let { captured ->
                RetailFlatStepSection(accentSurface = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = posText(Res.string.pos_w18_food_pay_active_step_en, Res.string.pos_w18_food_pay_active_step_ar),
                            caution = true,
                        )
                        Spacer(Modifier.weight(1f))
                        state.operationId?.let { id ->
                            PosLocalizedInfoButton(
                                title = posText(Res.string.pos_w18_food_info_payment_ref_en, Res.string.pos_w18_food_info_payment_ref_ar),
                                entries = listOf(
                                    PosTechnicalDetailEntry(
                                        posText(Res.string.pos_w17_food_reference_label_en, Res.string.pos_w17_food_reference_label_ar),
                                        id.value,
                                    ),
                                ),
                            )
                        }
                    }
                    Notice(
                        when (captured) {
                            is LocalRetailPhysicalCapture.CapturedInMemory -> posText(Res.string.pos_w17_pay_capture_saved_en, Res.string.pos_w17_pay_capture_saved_ar)
                            LocalRetailPhysicalCapture.InvalidInput -> posText(Res.string.pos_w17_pay_capture_invalid_en, Res.string.pos_w17_pay_capture_invalid_ar)
                            LocalRetailPhysicalCapture.Rejected -> posText(Res.string.pos_w17_pay_capture_rejected_en, Res.string.pos_w17_pay_capture_rejected_ar)
                            LocalRetailPhysicalCapture.Uncertain -> posText(Res.string.pos_w17_pay_capture_uncertain_en, Res.string.pos_w17_pay_capture_uncertain_ar)
                        },
                        caution = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                        code = "POS-OPS-017",
                        screen = "retail.physical.screen",
                    )
                    state.operationId?.let { id ->
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w17_pay_check_status_en, Res.string.pos_w17_pay_check_status_ar),
                            onClick = { controller.recover(id, token) },
                            enabled = ready,
                            glyph = Glyph.REFRESH,
                        )
                    }
                }
            }
            state.preview?.let { preview ->
                RetailFlatStepSection(accentSurface = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CardHeading(language.text(preview.title), modifier = Modifier.weight(1f))
                        PosLocalizedInfoButton(
                            title = posText(Res.string.pos_w18_food_info_payment_ref_en, Res.string.pos_w18_food_info_payment_ref_ar),
                            entries = listOf(
                                PosTechnicalDetailEntry(
                                    posText(Res.string.pos_w17_food_reference_label_en, Res.string.pos_w17_food_reference_label_ar),
                                    preview.operationId.value,
                                ),
                            ),
                        )
                    }
                    RetailValues(preview.summary)
                    Notice(posText(Res.string.pos_w17_pay_preview_note_en, Res.string.pos_w17_pay_preview_note_ar), info = true)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = if (preview.saveAttempted) posText(Res.string.pos_w17_pay_preview_retry_save_en, Res.string.pos_w17_pay_preview_retry_save_ar)
                            else posText(Res.string.pos_w17_pay_preview_save_en, Res.string.pos_w17_pay_preview_save_ar),
                            onClick = { controller.stage(token) },
                            enabled = parentReady && !state.working,
                            glyph = Glyph.CHECK,
                        )
                        if (!preview.saveAttempted) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_pay_preview_discard_en, Res.string.pos_w17_pay_preview_discard_ar),
                                onClick = { controller.discardPreview(token) },
                                enabled = !state.working,
                                glyph = Glyph.CLOSE,
                            )
                        }
                    }
                }
            }
            if (state.preview == null) {
                operations.forEach { saved ->
                    key(saved.operationId.value) {
                        if (refundOnly && saved.financialKind == null) {
                            Notice(posText(Res.string.pos_w17_pay_supervisor_saved_note_en, Res.string.pos_w17_pay_supervisor_saved_note_ar), info = true)
                        }
                        RetailSavedCard(
                            saved,
                            ready,
                            start = { controller.start(saved.operationId, token) },
                            sql = { controller.continueSql(saved.operationId, token) },
                            recover = { controller.recover(saved.operationId, token) },
                        )
                    }
                }
            }
            if (!foldPastProgressIntoHeader) {
                state.progress?.let { progress ->
                    RetailProgress(progress)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!refundOnly && progress.collectionId != null) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_pay_open_collection_en, Res.string.pos_w17_pay_open_collection_ar),
                                onClick = openCollection,
                                enabled = ready,
                                glyph = Glyph.WALLET,
                            )
                        }
                        RetailApplicationAction(progress, controller, token, ready)
                        if (state.selected?.recorded == true && state.selected?.operationId == progress.operationId) {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w12_b2_confirm_and_clear_en, Res.string.pos_w12_b2_confirm_and_clear_ar),
                                onClick = { controller.acknowledge(token) },
                                enabled = ready,
                                glyph = Glyph.CHECK,
                            )
                        }
                    }
                }
            }
            if (foodRefundLane) {
                FoodRefundPhysicalReadPanel(state, controller, token, ready)
                FoodRefundSupervisorPanel(state, controller, token, ready)
            } else {
                if (!hasLiveOrStagedStep) {
                    HorizontalDivider(color = tokens.border.subtle)
                    Text(
                        posText(Res.string.pos_w17_pay_controls_heading_en, Res.string.pos_w17_pay_controls_heading_ar),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.text.primary,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!refundOnly && parent.reference?.kind == LocalRecordKind.ORDER) {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w12_b2_start_payment_collection_en, Res.string.pos_w12_b2_start_payment_collection_ar),
                                onClick = { controller.beginCollection(token) },
                                enabled = ready,
                                glyph = Glyph.WALLET,
                            )
                        }
                        if (!refundOnly && (parent.reference?.kind in setOf(LocalRecordKind.COLLECTION, LocalRecordKind.FOOD_COLLECTION) ||
                                parent.workflow == LocalWorkflow.FOOD && parent.foodQuery is LocalFoodUiQuery.Collection || state.progress?.collectionId != null)
                        ) {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w17_pay_check_balance_en, Res.string.pos_w17_pay_check_balance_ar),
                                onClick = { controller.loadPayment(token) },
                                enabled = ready,
                                glyph = Glyph.WALLET,
                            )
                        }
                        if (parent.workflow != LocalWorkflow.FOOD) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_pay_view_return_dues_en, Res.string.pos_w17_pay_view_return_dues_ar),
                                onClick = { controller.loadRefunds(token) },
                                enabled = ready,
                                glyph = Glyph.REFRESH,
                            )
                        }
                        if (refundOnly && parent.reference?.let { it.kind == LocalRecordKind.RETURN_FINANCE && it.parentId != null } == true) {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w17_pay_view_this_return_due_en, Res.string.pos_w17_pay_view_this_return_due_ar),
                                onClick = { controller.loadAcceptedRefunds(token) },
                                enabled = ready,
                                glyph = Glyph.WALLET,
                            )
                        }
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w12_b2_refresh_pending_payments_en, Res.string.pos_w12_b2_refresh_pending_payments_ar),
                            onClick = { controller.loadPending(token) },
                            enabled = ready,
                            glyph = Glyph.PENDING,
                        )
                        if (parent.workflow == LocalWorkflow.FOOD) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_pay_pending_adjustments_en, Res.string.pos_w17_pay_pending_adjustments_ar),
                                onClick = { controller.loadPending(token, resolutions = true) },
                                enabled = ready,
                                glyph = Glyph.REFRESH,
                            )
                        }
                        if (state.nextFactAfter != null) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_pay_next_page_en, Res.string.pos_w17_pay_next_page_ar),
                                onClick = { controller.loadPending(token, true) },
                                enabled = ready,
                                glyph = Glyph.ARROW_FORWARD,
                            )
                        }
                    }
                }
                if (!refundOnly && state.preview == null && state.capture == null) state.payment?.let { context ->
                    RetailFlatStepSection(accentSurface = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = tokens.status.success.surface,
                                shape = RoundedCornerShape(tokens.radius.xl),
                                border = BorderStroke(1.dp, tokens.status.success.border),
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        posText(Res.string.pos_w17_pay_remaining_label_en, Res.string.pos_w17_pay_remaining_label_ar),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = tokens.status.success.text,
                                    )
                                    Text(
                                        formatMoneyGrouped(context.remaining, language),
                                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.status.success.text,
                                    )
                                }
                            }
                            PosLocalizedInfoButton(
                                title = posText(Res.string.pos_w18_food_info_payment_ref_en, Res.string.pos_w18_food_info_payment_ref_ar),
                                entries = listOf(
                                    PosTechnicalDetailEntry(
                                        posText(Res.string.pos_w17_food_reference_label_en, Res.string.pos_w17_food_reference_label_ar),
                                        context.collectionId.value,
                                    ),
                                ),
                            )
                        }
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val wide = maxWidth >= 640.dp
                            val amountControl: @Composable (Modifier) -> Unit = { m ->
                                PosMoneyField(
                                    value = state.paymentAmount,
                                    onValueChange = { controller.changeInput(LocalRetailInput.AMOUNT, it, token) },
                                    label = posText(Res.string.pos_w17_pay_amount_label_en, Res.string.pos_w17_pay_amount_label_ar),
                                    currency = context.remaining.currency,
                                    enabled = ready,
                                    modifier = m,
                                )
                            }
                            val methodControl: @Composable (Modifier) -> Unit = { m ->
                                Column(modifier = m, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        posText(Res.string.pos_w17_pay_method_label_en, Res.string.pos_w17_pay_method_label_ar),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tokens.text.primary,
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        PosChip(
                                            selected = state.tenderId == null,
                                            onClick = { controller.chooseTender(null, token) },
                                            enabled = ready,
                                            label = posText(Res.string.pos_workflow_cash_en, Res.string.pos_workflow_cash_ar),
                                            leadingGlyph = Glyph.WALLET,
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
                                }
                            }
                            if (wide) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    amountControl(Modifier.weight(1f))
                                    methodControl(Modifier.weight(1f))
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    amountControl(Modifier.fillMaxWidth())
                                    methodControl(Modifier.fillMaxWidth())
                                }
                            }
                        }
                        context.tenderProblem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-016", screen = "retail.physical.screen") }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PosSuccessButton(
                                text = posText(Res.string.pos_w12_b2_add_payment_en, Res.string.pos_w12_b2_add_payment_ar),
                                onClick = { controller.preparePayment(token) },
                                enabled = ready && context.remaining.minor > 0L,
                                glyph = Glyph.CHECK,
                            )
                            if (context.nextAfter != null) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_w17_pay_more_methods_en, Res.string.pos_w17_pay_more_methods_ar),
                                    onClick = { controller.loadPayment(token, true) },
                                    enabled = ready,
                                    glyph = Glyph.ARROW_FORWARD,
                                )
                            }
                        }
                    }
                }
                if (state.duesLoaded) RetailRefundReadPage(state, controller, token, ready)
                if (state.pendingLoaded && parent.workflow == LocalWorkflow.FOOD) {
                    Text(
                        if (state.resolutionPendingPage) posText(Res.string.pos_w17_pay_showing_adjustments_en, Res.string.pos_w17_pay_showing_adjustments_ar)
                        else posText(Res.string.pos_w17_pay_showing_originals_en, Res.string.pos_w17_pay_showing_originals_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary,
                    )
                }
                if (state.pendingLoaded && refundOnly) {
                    Text(
                        posText(Res.string.pos_w17_pay_showing_refunds_en, Res.string.pos_w17_pay_showing_refunds_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary,
                    )
                }
                if (state.pendingLoaded && state.facts.isEmpty()) {
                    Text(
                        posText(Res.string.pos_w17_pay_no_pending_en, Res.string.pos_w17_pay_no_pending_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary,
                    )
                }
                state.facts.forEach { fact ->
                    key(fact.operationId.value) {
                        RetailProgress(fact)
                        RetailApplicationAction(fact, controller, token, ready)
                    }
                }
                state.review?.let { review ->
                    val reviewActorEntries = buildList {
                        review.originalActorId?.let {
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_cashier_reference_en, Res.string.pos_w17_food_cashier_reference_ar), it.value))
                        }
                        review.recordingActorId?.let {
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_recorder_reference_en, Res.string.pos_w17_food_recorder_reference_ar), it.value))
                        }
                    }
                    RetailFlatStepSection(accentSurface = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CardHeading(
                                posText(Res.string.pos_w17_pay_supervisor_card_title_en, Res.string.pos_w17_pay_supervisor_card_title_ar),
                                modifier = Modifier.weight(1f),
                            )
                            if (reviewActorEntries.isNotEmpty()) {
                                PosLocalizedInfoButton(
                                    title = posText(Res.string.pos_w17_records_reference_details_en, Res.string.pos_w17_records_reference_details_ar),
                                    entries = reviewActorEntries,
                                )
                            }
                        }
                        review.reviewDisplay?.let { RetailInstructionDetails(it) }
                        RetailValues(review.reviewValues)
                        val usable = !refundOnly || (review.financialKind == LocalRetailFinancialKind.REFUND &&
                            review.subject == LocalPaymentSubject.RETAIL &&
                            review.reviewDisplay?.kind == LocalRetailPhysicalKind.REFUND)
                        if (!usable) {
                            Notice(
                                posText(Res.string.pos_w17_pay_supervisor_wrong_type_en, Res.string.pos_w17_pay_supervisor_wrong_type_ar),
                                caution = true,
                                code = "POS-OPS-015",
                                screen = "retail.physical.screen",
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (usable && !review.originalApplied) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_w17_pay_supervisor_apply_original_en, Res.string.pos_w17_pay_supervisor_apply_original_ar),
                                    onClick = { controller.supervisorApply(LocalRetailObservationPhase.ORIGINAL, token) },
                                    enabled = ready,
                                    glyph = Glyph.CHECK,
                                )
                            }
                            if (usable && review.resolutionRecorded && review.originalApplied) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_w17_pay_supervisor_apply_resolution_en, Res.string.pos_w17_pay_supervisor_apply_resolution_ar),
                                    onClick = { controller.supervisorApply(LocalRetailObservationPhase.RESOLUTION, token) },
                                    enabled = ready,
                                    glyph = Glyph.CHECK,
                                )
                            }
                        }
                        val display = review.reviewDisplay
                        if (usable && review.originalUnknown && !review.resolutionRecorded && display != null) {
                            Notice(
                                posText(Res.string.pos_w17_pay_supervisor_resolve_hint_en, Res.string.pos_w17_pay_supervisor_resolve_hint_ar),
                                caution = true,
                                code = "POS-OPS-014",
                                screen = "retail.physical.screen",
                            )
                            RetailObservationEditor(
                                display,
                                state.observation,
                                ready,
                                resolution = true,
                                choose = { controller.chooseObservation(it, token) },
                                change = { field, value -> controller.changeInput(field, value, token) },
                                confirm = { controller.confirmObservation(it, token) },
                            )
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w17_pay_supervisor_save_resolution_en, Res.string.pos_w17_pay_supervisor_save_resolution_ar),
                                onClick = { controller.resolve(token) },
                                enabled = ready && state.observation.confirmed,
                                glyph = Glyph.CHECK,
                            )
                        }
                    }
                }
            }
        }
    }

    val panelHeaderInfoButton: @Composable () -> Unit = {
        PosLocalizedInfoButton(
            title = posText(Res.string.pos_w18_food_info_support_lookup_en, Res.string.pos_w18_food_info_support_lookup_ar),
            subtitle = posText(Res.string.pos_w12_b2_support_id_lookup_sub_en, Res.string.pos_w12_b2_support_id_lookup_sub_ar),
            entries = headerInfoEntries,
            testTag = "retail-support-id-lookup-disclosure",
            extraContent = {
                if (foldPastProgressIntoHeader) {
                    state.progress?.let { past ->
                        Text(
                            posText(Res.string.pos_w18_food_pay_recent_status_en, Res.string.pos_w18_food_pay_recent_status_ar),
                            style = MaterialTheme.typography.labelLarge,
                            color = tokens.text.primary,
                        )
                        Text(
                            language.text(past.message),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.text.secondary,
                        )
                        HorizontalDivider(color = tokens.border.subtle)
                    }
                }
                if (!foodRefundLane) {
                    RetailInput(
                        state.recoveryId,
                        posText(Res.string.pos_w17_pay_supervisor_lookup_label_en, Res.string.pos_w17_pay_supervisor_lookup_label_ar),
                        ready,
                    ) { controller.changeInput(LocalRetailInput.RECOVERY_ID, it, token) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_pay_supervisor_check_status_en, Res.string.pos_w17_pay_supervisor_check_status_ar),
                            onClick = { controller.recoverInput(token) },
                            enabled = ready,
                            glyph = Glyph.SEARCH,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_pay_supervisor_review_en, Res.string.pos_w17_pay_supervisor_review_ar),
                            onClick = { controller.reviewOriginal(token) },
                            enabled = ready,
                            glyph = Glyph.SHIELD,
                        )
                        if (parent.workflow == LocalWorkflow.FOOD) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_pay_supervisor_review_food_refund_en, Res.string.pos_w17_pay_supervisor_review_food_refund_ar),
                                onClick = { controller.reviewFoodRefundOriginal(token) },
                                enabled = ready,
                                glyph = Glyph.SHIELD,
                            )
                        }
                        if (state.reviewedOriginalId != null && state.reviewedSubject != null) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_pay_supervisor_refresh_review_en, Res.string.pos_w17_pay_supervisor_refresh_review_ar),
                                onClick = { controller.reviewOriginal(token, true) },
                                enabled = ready,
                                glyph = Glyph.REFRESH,
                            )
                        }
                    }
                    HorizontalDivider(color = tokens.border.subtle)
                }
                Text(
                    posText(Res.string.pos_w17_pay_how_it_works_title_en, Res.string.pos_w17_pay_how_it_works_title_ar),
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.text.primary,
                )
                Text(
                    posText(Res.string.pos_w17_pay_how_it_works_body_en, Res.string.pos_w17_pay_how_it_works_body_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                )
            },
        )
    }

    PosCard(padding = PaddingValues(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = tokens.brand.container, shape = RoundedCornerShape(12.dp)) {
                PosIcon(panelGlyph, tint = tokens.brand.action, modifier = Modifier.padding(10.dp).size(20.dp))
            }
            CardHeading(panelTitle, panelSubtitle, modifier = Modifier.weight(1f))
            panelHeaderInfoButton()
            if (!hasActiveWork) {
                PosSecondaryButton(
                    text = if (controlsExpanded) {
                        posText(Res.string.pos_w18_food_pay_hide_controls_en, Res.string.pos_w18_food_pay_hide_controls_ar)
                    } else {
                        posText(Res.string.pos_w18_food_pay_open_controls_en, Res.string.pos_w18_food_pay_open_controls_ar)
                    },
                    onClick = { controlsExpanded = !controlsExpanded },
                    glyph = if (controlsExpanded) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                    modifier = Modifier.testTag("retail-physical-panel-disclosure"),
                )
            }
        }
        if (hasActiveWork || controlsExpanded) {
            bodyContent()
        }
    }
}

/** Existing refund evidence only. Current Resolve authority is checked by the Master for each action. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodRefundSupervisorPanel(
    state: LocalRetailWorkspace,
    controller: LocalRetailPhysicalController,
    token: NavigationToken,
    enabled: Boolean,
) {
    val review = state.review?.takeIf {
        it.subject == LocalPaymentSubject.FOOD &&
            it.financialKind == LocalRetailFinancialKind.REFUND &&
            it.state == LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED
    }
    val actorEntries = buildList {
        review?.originalActorId?.let {
            add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_cashier_reference_en, Res.string.pos_w17_food_cashier_reference_ar), it.value))
        }
        review?.recordingActorId?.let {
            add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_recorder_reference_en, Res.string.pos_w17_food_recorder_reference_ar), it.value))
        }
    }
    RetailFlatStepSection {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            CardHeading(
                posText(Res.string.pos_w17_pay_supervisor_food_heading_en, Res.string.pos_w17_pay_supervisor_food_heading_ar),
                posText(Res.string.pos_w17_pay_supervisor_food_summary_en, Res.string.pos_w17_pay_supervisor_food_summary_ar),
                modifier = Modifier.weight(1f),
            )
            if (actorEntries.isNotEmpty()) {
                PosLocalizedInfoButton(
                    title = posText(Res.string.pos_w17_records_reference_details_en, Res.string.pos_w17_records_reference_details_ar),
                    entries = actorEntries,
                )
            }
        }
        RetailInput(
            state.recoveryId,
            posText(Res.string.pos_w17_pay_supervisor_lookup_label_en, Res.string.pos_w17_pay_supervisor_lookup_label_ar),
            enabled,
        ) { controller.changeInput(LocalRetailInput.RECOVERY_ID, it, token) }
        PosSecondaryButton(
            text = posText(Res.string.pos_w17_pay_supervisor_review_food_refund_en, Res.string.pos_w17_pay_supervisor_review_food_refund_ar),
            onClick = { controller.reviewFoodRefundOriginal(token) },
            enabled = enabled,
            glyph = Glyph.SHIELD,
        )
        if (review == null) return@RetailFlatStepSection
        HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
        review.reviewDisplay?.let { RetailInstructionDetails(it) }
        RetailValues(review.reviewValues)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_pay_supervisor_refresh_review_en, Res.string.pos_w17_pay_supervisor_refresh_review_ar),
                onClick = { controller.reviewFoodRefundOriginal(token, fresh = true) },
                enabled = enabled,
                glyph = Glyph.REFRESH,
            )
            if (!review.originalApplied) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w17_pay_supervisor_apply_original_en, Res.string.pos_w17_pay_supervisor_apply_original_ar),
                    onClick = { controller.supervisorApply(LocalRetailObservationPhase.ORIGINAL, token) },
                    enabled = enabled,
                    glyph = Glyph.CHECK,
                )
            }
            if (review.originalApplied && review.resolutionRecorded) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w17_pay_supervisor_apply_resolution_en, Res.string.pos_w17_pay_supervisor_apply_resolution_ar),
                    onClick = { controller.supervisorApply(LocalRetailObservationPhase.RESOLUTION, token) },
                    enabled = enabled,
                    glyph = Glyph.CHECK,
                )
            }
        }
        val display = review.reviewDisplay
        if (review.originalUnknown && review.originalApplied && !review.resolutionRecorded && display != null) {
            Notice(
                posText(Res.string.pos_w17_pay_supervisor_resolve_hint_en, Res.string.pos_w17_pay_supervisor_resolve_hint_ar),
                caution = true,
                code = "POS-OPS-013",
                screen = "retail.physical.screen",
            )
            RetailObservationEditor(
                display,
                state.observation,
                enabled,
                resolution = true,
                choose = { controller.chooseObservation(it, token) },
                change = { field, value -> controller.changeInput(field, value, token) },
                confirm = { controller.confirmObservation(it, token) },
            )
            PosPrimaryButton(
                text = posText(Res.string.pos_w17_pay_supervisor_save_resolution_en, Res.string.pos_w17_pay_supervisor_save_resolution_ar),
                onClick = { controller.resolve(token) },
                enabled = enabled && state.observation.confirmed,
                glyph = Glyph.CHECK,
            )
        }
    }
}

@Composable
internal fun RetailApplicationAction(
    value: LocalRetailPhysicalProgress,
    controller: LocalRetailPhysicalController,
    token: NavigationToken,
    enabled: Boolean,
) {
    if (controller.state.value.workflow == LocalWorkflow.RETURNS &&
        (value.financialKind != LocalRetailFinancialKind.REFUND || value.subject != LocalPaymentSubject.RETAIL)
    ) return
    if (value.state !in setOf(LocalRetailDurableState.SQL_ORIGINAL_PENDING, LocalRetailDurableState.SQL_RESOLUTION_PENDING)) return
    if (value.recordingOperationId == null || value.phase == null) return
    val own = controller.canPrepareOwnApplication(value)
    if (!own && value.originalRecordingOperationId == null) return
    PosPrimaryButton(
        text = if (own) posText(Res.string.pos_w17_pay_apply_own_en, Res.string.pos_w17_pay_apply_own_ar)
        else posText(Res.string.pos_w17_pay_review_before_apply_en, Res.string.pos_w17_pay_review_before_apply_ar),
        onClick = { controller.prepareApply(value, token) },
        enabled = enabled,
        glyph = Glyph.CHECK,
    )
}

@Composable
private fun RetailRefundReadPage(
    state: LocalRetailWorkspace,
    controller: LocalRetailPhysicalController,
    token: NavigationToken,
    enabled: Boolean,
) {
    val tokens = LocalUkkeraTokens.current
    CardHeading(
        if (state.duesForSelectedReturn) posText(Res.string.pos_w17_pay_refunds_selected_title_en, Res.string.pos_w17_pay_refunds_selected_title_ar)
        else posText(Res.string.pos_w17_pay_refunds_list_title_en, Res.string.pos_w17_pay_refunds_list_title_ar),
        posText(Res.string.pos_w17_pay_refunds_list_sub_en, Res.string.pos_w17_pay_refunds_list_sub_ar),
    )
    if (state.dues.isEmpty()) {
        PosEmptyState(
            glyph = Glyph.WALLET,
            title = posText(Res.string.pos_w17_pay_refunds_empty_en, Res.string.pos_w17_pay_refunds_empty_ar),
        )
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 640.dp && state.dues.size > 1) 2 else 1
            val rows = remember(state.dues, columns) { state.dues.chunked(columns) }
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { chunk ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        chunk.forEach { due ->
                            key(due.returnId.value, due.originalPaymentId.value) {
                                Surface(
                                    color = tokens.surface.sunken,
                                    shape = RoundedCornerShape(tokens.radius.xl),
                                    border = BorderStroke(1.dp, tokens.border.subtle),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                formatMoneyGrouped(due.amount, LocalAppLanguage.current),
                                                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold,
                                                color = tokens.text.primary,
                                                modifier = Modifier.weight(1f),
                                            )
                                            StatusPill(text = localizedTenderLabel(due.tender, LocalAppLanguage.current), info = true)
                                            PosLocalizedInfoButton(
                                                title = posText(Res.string.pos_w18_food_info_refund_ref_en, Res.string.pos_w18_food_info_refund_ref_ar),
                                                entries = listOf(
                                                    PosTechnicalDetailEntry(posText(Res.string.pos_workflow_accepted_return_en, Res.string.pos_workflow_accepted_return_ar), due.returnId.value),
                                                    PosTechnicalDetailEntry(posText(Res.string.pos_workflow_original_sale_en, Res.string.pos_workflow_original_sale_ar), due.saleId.value),
                                                    PosTechnicalDetailEntry(posText(Res.string.pos_workflow_original_payment_en, Res.string.pos_workflow_original_payment_ar), due.originalPaymentId.value),
                                                ),
                                            )
                                        }
                                        if (due.unresolved) {
                                            Notice(
                                                posText(Res.string.pos_w17_pay_refund_unresolved_en, Res.string.pos_w17_pay_refund_unresolved_ar),
                                                caution = true,
                                                code = "POS-OPS-012",
                                                screen = "retail.physical.screen",
                                            )
                                        }
                                        PosPrimaryButton(
                                            text = posText(Res.string.pos_w17_pay_refund_prepare_cta_en, Res.string.pos_w17_pay_refund_prepare_cta_ar),
                                            onClick = { controller.prepareRefund(due.returnId, due.originalPaymentId, token) },
                                            enabled = enabled && !due.unresolved,
                                            glyph = Glyph.WALLET,
                                        )
                                    }
                                }
                            }
                        }
                        repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    if (state.dues.any { it.unresolved } && state.refundRecoveries.isEmpty()) {
        Notice(
            posText(Res.string.pos_w17_pay_refund_no_own_recovery_en, Res.string.pos_w17_pay_refund_no_own_recovery_ar),
            caution = true,
            code = "POS-OPS-011",
            screen = "retail.physical.screen",
        )
    }
    if (state.refundRecoveries.isNotEmpty()) {
        CardHeading(posText(Res.string.pos_w17_pay_refund_attempts_title_en, Res.string.pos_w17_pay_refund_attempts_title_ar))
    }
    state.refundRecoveries.forEach { recovery ->
        key(recovery.returnId.value, recovery.attemptId.value) {
            RetailFlatStepSection {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        formatMoneyGrouped(recovery.amount, LocalAppLanguage.current),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = tokens.text.primary,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(text = localizedTenderLabel(recovery.tender, LocalAppLanguage.current), info = true)
                    StatusPill(text = localizedRecoveryStatusLabel(recovery.status, LocalAppLanguage.current), caution = true)
                    PosLocalizedInfoButton(
                        title = posText(Res.string.pos_w18_food_info_refund_ref_en, Res.string.pos_w18_food_info_refund_ref_ar),
                        entries = buildList {
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_existing_refund_attempt_en, Res.string.pos_workflow_existing_refund_attempt_ar), recovery.attemptId.value))
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_reference_label_en, Res.string.pos_w17_food_reference_label_ar), recovery.intentOperationId.value))
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_existing_attempt_s_paying_session_en, Res.string.pos_workflow_existing_attempt_s_paying_session_ar), recovery.cashSessionId.value))
                            recovery.recordingOperationId?.let {
                                add(PosTechnicalDetailEntry(posText(Res.string.pos_w17_food_saved_reference_en, Res.string.pos_w17_food_saved_reference_ar), it.value))
                            }
                        },
                    )
                }
                if (recovery.protocolVersion == 3 && recovery.recordingOperationId != null) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w17_pay_refund_resume_cta_en, Res.string.pos_w17_pay_refund_resume_cta_ar),
                        onClick = { controller.recoverRefund(recovery, token) },
                        enabled = enabled,
                        glyph = Glyph.REFRESH,
                    )
                } else {
                    Notice(
                        posText(Res.string.pos_w17_pay_refund_legacy_attempt_en, Res.string.pos_w17_pay_refund_legacy_attempt_ar),
                        caution = true,
                        code = "POS-OPS-010",
                        screen = "retail.physical.screen",
                    )
                }
            }
        }
    }
    if (!state.duesForSelectedReturn && state.nextDueAfter != null) {
        PosSecondaryButton(
            text = posText(Res.string.pos_w17_pay_refund_next_page_en, Res.string.pos_w17_pay_refund_next_page_ar),
            onClick = { controller.loadRefunds(token, true) },
            enabled = enabled,
            glyph = Glyph.ARROW_FORWARD,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RetailSavedCard(
    value: LocalRetailSavedOperation,
    enabled: Boolean,
    start: () -> Unit,
    sql: () -> Unit,
    recover: () -> Unit,
) {
    var confirmation by remember(value.operationId) { mutableStateOf(false) }
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    RetailFlatStepSection(accentSurface = !value.recorded) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                language.text(value.label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.text.primary,
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                text = when {
                    value.recorded -> posText(Res.string.pos_w17_pay_status_completed_en, Res.string.pos_w17_pay_status_completed_ar)
                    value.dispatched -> posText(Res.string.pos_w17_pay_status_pending_en, Res.string.pos_w17_pay_status_pending_ar)
                    else -> posText(Res.string.pos_w17_pay_status_saved_en, Res.string.pos_w17_pay_status_saved_ar)
                },
                caution = value.dispatched && !value.recorded,
                info = !value.dispatched && !value.recorded,
            )
            PosLocalizedInfoButton(
                title = posText(Res.string.pos_w18_food_info_payment_ref_en, Res.string.pos_w18_food_info_payment_ref_ar),
                entries = listOf(
                    PosTechnicalDetailEntry(
                        posText(Res.string.pos_w17_food_saved_reference_en, Res.string.pos_w17_food_saved_reference_ar),
                        value.operationId.value,
                    ),
                ),
            )
        }
        RetailValues(value.summary)
        Notice(
            when {
                value.recorded -> posText(Res.string.pos_w17_pay_saved_recorded_en, Res.string.pos_w17_pay_saved_recorded_ar)
                value.dispatched -> posText(Res.string.pos_w17_pay_saved_dispatched_en, Res.string.pos_w17_pay_saved_dispatched_ar)
                else -> posText(Res.string.pos_w17_pay_saved_ready_en, Res.string.pos_w17_pay_saved_ready_ar)
            },
            caution = value.dispatched && !value.recorded,
            code = "POS-OPS-009",
            screen = "retail.physical.screen",
        )
        if (value.requiresNativeRetention && !value.recorded) {
            Notice(
                posText(Res.string.pos_w17_pay_saved_resolution_hint_en, Res.string.pos_w17_pay_saved_resolution_hint_ar),
                caution = true,
                code = "POS-OPS-008",
                screen = "retail.physical.screen",
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (value.isPhysicalStart && !value.dispatched && !value.recorded) {
                PosSuccessButton(
                    text = posText(Res.string.pos_w12_b2_start_payment_collection_en, Res.string.pos_w12_b2_start_payment_collection_ar),
                    onClick = { confirmation = true },
                    enabled = enabled && value.summary.isNotEmpty(),
                    glyph = Glyph.PLAY,
                )
            }
            if (!value.isPhysicalStart && !value.recorded) {
                PosPrimaryButton(
                    text = if (value.requiresNativeRetention) {
                        posText(Res.string.pos_w17_pay_saved_save_resolution_en, Res.string.pos_w17_pay_saved_save_resolution_ar)
                    } else {
                        posText(Res.string.pos_w17_pay_saved_submit_en, Res.string.pos_w17_pay_saved_submit_ar)
                    },
                    onClick = sql,
                    enabled = enabled,
                    glyph = Glyph.CHECK,
                )
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_pay_saved_check_en, Res.string.pos_w17_pay_saved_check_ar),
                onClick = recover,
                enabled = enabled,
                glyph = Glyph.REFRESH,
            )
        }
    }
    PosModalSheet(
        visible = confirmation,
        onDismissRequest = { confirmation = false },
        title = posText(Res.string.pos_w17_pay_start_confirm_title_en, Res.string.pos_w17_pay_start_confirm_title_ar),
        footer = {
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                onClick = { confirmation = false },
            )
            PosSuccessButton(
                text = posText(Res.string.pos_w12_b2_start_payment_collection_en, Res.string.pos_w12_b2_start_payment_collection_ar),
                onClick = {
                    confirmation = false
                    start()
                },
                enabled = enabled,
                glyph = Glyph.PLAY,
            )
        },
    ) {
        Text(
            posText(Res.string.pos_w17_pay_start_confirm_body_en, Res.string.pos_w17_pay_start_confirm_body_ar),
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.text.primary,
        )
    }
}

@Composable
internal fun RetailInstructionDetails(value: LocalRetailInstructionDisplay) {
    val tokens = LocalUkkeraTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            color = tokens.surface.card,
            shape = RoundedCornerShape(tokens.radius.xl),
            border = BorderStroke(1.dp, tokens.border.default),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    formatMoneyGrouped(value.amount, LocalAppLanguage.current),
                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = tokens.text.primary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(text = localizedTenderLabel(value.tender, LocalAppLanguage.current), info = true)
                PosLocalizedInfoButton(
                    title = posText(Res.string.pos_w18_food_info_payment_ref_en, Res.string.pos_w18_food_info_payment_ref_ar),
                    entries = instructionDetailEntries(value),
                )
            }
        }
        Text(
            posText(Res.string.pos_w17_pay_obs_external_hint_en, Res.string.pos_w17_pay_obs_external_hint_ar),
            style = MaterialTheme.typography.bodySmall,
            color = tokens.text.secondary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RetailObservationEditor(
    display: LocalRetailInstructionDisplay,
    draft: LocalRetailObservationDraft,
    enabled: Boolean,
    resolution: Boolean,
    choose: (LocalRetailObserved) -> Unit,
    change: (LocalRetailInput, String) -> Unit,
    confirm: (Boolean) -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            posText(Res.string.pos_w17_pay_obs_question_en, Res.string.pos_w17_pay_obs_question_ar),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = tokens.text.primary,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LocalRetailObserved.entries.filterNot {
                (resolution && it == LocalRetailObserved.UNKNOWN) ||
                    (display.kind == LocalRetailPhysicalKind.PAYMENT && it == LocalRetailObserved.CASH_PAID) ||
                    (display.kind == LocalRetailPhysicalKind.REFUND && it == LocalRetailObserved.CASH_RECEIVED)
            }.forEach { choice ->
                val chipLabel = when (choice) {
                    LocalRetailObserved.UNKNOWN -> posText(Res.string.pos_w17_pay_obs_unsure_en, Res.string.pos_w17_pay_obs_unsure_ar)
                    LocalRetailObserved.NOT_PAID -> posText(Res.string.pos_w17_pay_obs_not_paid_en, Res.string.pos_w17_pay_obs_not_paid_ar)
                    LocalRetailObserved.CASH_RECEIVED -> posText(Res.string.pos_w17_pay_obs_cash_received_en, Res.string.pos_w17_pay_obs_cash_received_ar)
                    LocalRetailObserved.CASH_PAID -> if (display.subject == LocalPaymentSubject.FOOD) {
                        posText(Res.string.pos_w17_pay_obs_cash_paid_en, Res.string.pos_w17_pay_obs_cash_paid_ar)
                    } else {
                        posText(Res.string.pos_w17_pay_obs_cash_paid_amount_en, Res.string.pos_w17_pay_obs_cash_paid_amount_ar, formatMoneyGrouped(display.amount, LocalAppLanguage.current))
                    }
                    LocalRetailObserved.EXTERNAL_ATTESTED -> posText(
                        Res.string.pos_w17_pay_obs_card_confirmed_en,
                        Res.string.pos_w17_pay_obs_card_confirmed_ar,
                        formatMoneyGrouped(display.amount, LocalAppLanguage.current),
                    )
                }
                PosChip(
                    selected = draft.selected == choice,
                    onClick = { choose(choice) },
                    enabled = enabled,
                    label = chipLabel,
                )
            }
        }
        when (draft.selected) {
            LocalRetailObserved.CASH_RECEIVED -> {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= 640.dp
                    val receivedField: @Composable (Modifier) -> Unit = { m ->
                        PosMoneyField(
                            value = draft.received,
                            onValueChange = { change(LocalRetailInput.RECEIVED, it) },
                            label = posText(Res.string.pos_w17_pay_obs_received_label_en, Res.string.pos_w17_pay_obs_received_label_ar),
                            currency = display.amount.currency,
                            enabled = enabled,
                            modifier = m,
                        )
                    }
                    val changeField: @Composable (Modifier) -> Unit = { m ->
                        PosMoneyField(
                            value = draft.change,
                            onValueChange = { change(LocalRetailInput.CHANGE, it) },
                            label = posText(Res.string.pos_w17_pay_obs_change_label_en, Res.string.pos_w17_pay_obs_change_label_ar),
                            currency = display.amount.currency,
                            enabled = enabled,
                            modifier = m,
                        )
                    }
                    if (wide) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            receivedField(Modifier.weight(1f))
                            changeField(Modifier.weight(1f))
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            receivedField(Modifier.fillMaxWidth())
                            changeField(Modifier.fillMaxWidth())
                        }
                    }
                }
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
                    mutableStateOf(if (selectedNotPaidPreset == "OTHER") draft.reason else "")
                }
                Text(
                    posText(Res.string.pos_w12_b2_not_paid_reason_label_en, Res.string.pos_w12_b2_not_paid_reason_label_ar),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.text.primary,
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
                PosMoneyField(
                    value = draft.paid,
                    onValueChange = { change(LocalRetailInput.PAID, it) },
                    label = posText(Res.string.pos_w17_pay_obs_paid_label_en, Res.string.pos_w17_pay_obs_paid_label_ar),
                    currency = display.amount.currency,
                    enabled = enabled,
                )
            }
            LocalRetailObserved.EXTERNAL_ATTESTED -> {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= 640.dp
                    val terminalLabel = if (display.requiresTerminal) {
                        posText(Res.string.pos_w17_pay_obs_terminal_req_en, Res.string.pos_w17_pay_obs_terminal_req_ar)
                    } else {
                        posText(Res.string.pos_w17_pay_obs_terminal_opt_en, Res.string.pos_w17_pay_obs_terminal_opt_ar)
                    }
                    val refLabel = if (display.requiresReference) {
                        posText(Res.string.pos_w17_pay_obs_ref_req_en, Res.string.pos_w17_pay_obs_ref_req_ar)
                    } else {
                        posText(Res.string.pos_w17_pay_obs_ref_opt_en, Res.string.pos_w17_pay_obs_ref_opt_ar)
                    }
                    if (wide) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PosTextField(draft.terminal, terminalLabel, { change(LocalRetailInput.TERMINAL, it) }, enabled = enabled, ltr = true, modifier = Modifier.weight(1f))
                            PosTextField(draft.reference, refLabel, { change(LocalRetailInput.REFERENCE, it) }, enabled = enabled, ltr = true, modifier = Modifier.weight(1f))
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PosTextField(draft.terminal, terminalLabel, { change(LocalRetailInput.TERMINAL, it) }, enabled = enabled, ltr = true)
                            PosTextField(draft.reference, refLabel, { change(LocalRetailInput.REFERENCE, it) }, enabled = enabled, ltr = true)
                        }
                    }
                }
            }
            else -> Unit
        }
        Notice(
            if (display.subject == LocalPaymentSubject.FOOD && display.kind == LocalRetailPhysicalKind.REFUND) {
                posText(Res.string.pos_w17_pay_obs_food_refund_hint_en, Res.string.pos_w17_pay_obs_food_refund_hint_ar)
            } else {
                posText(Res.string.pos_w17_pay_obs_cash_hint_en, Res.string.pos_w17_pay_obs_cash_hint_ar)
            },
            info = true,
        )
        ConfirmRow(
            if (resolution) posText(Res.string.pos_w17_pay_obs_confirm_resolution_en, Res.string.pos_w17_pay_obs_confirm_resolution_ar)
            else posText(Res.string.pos_w17_pay_obs_confirm_en, Res.string.pos_w17_pay_obs_confirm_ar),
            draft.confirmed,
            enabled,
            confirm,
        )
    }
}

@Composable
internal fun RetailInput(
    value: String,
    label: String,
    enabled: Boolean,
    decimal: Boolean = false,
    ltr: Boolean = true,
    change: (String) -> Unit,
) {
    PosTextField(
        value = value,
        label = label,
        onChange = change,
        keyboard = if (decimal) KeyboardType.Decimal else KeyboardType.Text,
        enabled = enabled,
        ltr = ltr,
    )
}

@Composable
internal fun RetailValues(values: List<LocalRecordValue>) {
    val (tech, primary) = remember(values) { values.partition { isTechnicalRecordValue(it) } }
    val techEntries = recordValuesToDetailEntries(tech)
    if (primary.isNotEmpty() || techEntries.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (primary.isNotEmpty()) {
                Column(modifier = Modifier.weight(1f)) {
                    RecordValues(primary)
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (techEntries.isNotEmpty()) {
                PosLocalizedInfoButton(
                    title = posText(Res.string.pos_w17_records_reference_details_en, Res.string.pos_w17_records_reference_details_ar),
                    entries = techEntries,
                )
            }
        }
    }
}

@Composable
internal fun RetailProgress(value: LocalRetailPhysicalProgress) {
    val language = LocalAppLanguage.current
    val isGoodState = value.state in RETAIL_GOOD_DURABLE_STATES
    RetailFlatStepSection {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                text = when (value.state) {
                    LocalRetailDurableState.SAVED_NOT_DISPATCHED -> posText(Res.string.pos_w17_pay_status_saved_en, Res.string.pos_w17_pay_status_saved_ar)
                    LocalRetailDurableState.DISPATCH_UNRESOLVED -> posText(Res.string.pos_w17_pay_status_pending_en, Res.string.pos_w17_pay_status_pending_ar)
                    LocalRetailDurableState.START_RECORDED_NO_INSTRUCTION -> posText(Res.string.pos_w17_pay_status_started_en, Res.string.pos_w17_pay_status_started_ar)
                    LocalRetailDurableState.COLLECTION_PREPARED -> posText(Res.string.pos_w17_pay_status_prepared_en, Res.string.pos_w17_pay_status_prepared_ar)
                    LocalRetailDurableState.STOCK_HELD_NO_INSTRUCTION -> posText(Res.string.pos_w17_pay_status_stock_held_en, Res.string.pos_w17_pay_status_stock_held_ar)
                    LocalRetailDurableState.SQL_ORIGINAL_PENDING -> posText(Res.string.pos_w17_pay_status_needs_apply_en, Res.string.pos_w17_pay_status_needs_apply_ar)
                    LocalRetailDurableState.SQL_RESOLUTION_PENDING -> posText(Res.string.pos_w17_pay_status_resolution_pending_en, Res.string.pos_w17_pay_status_resolution_pending_ar)
                    LocalRetailDurableState.OBSERVATION_APPLIED_UNRESOLVED -> posText(Res.string.pos_w17_pay_status_unresolved_en, Res.string.pos_w17_pay_status_unresolved_ar)
                    LocalRetailDurableState.OBSERVATION_APPLIED_NO_MONEY -> posText(Res.string.pos_w17_pay_status_not_paid_en, Res.string.pos_w17_pay_status_not_paid_ar)
                    LocalRetailDurableState.OBSERVATION_ALREADY_APPLIED -> posText(Res.string.pos_w17_pay_status_already_applied_en, Res.string.pos_w17_pay_status_already_applied_ar)
                    LocalRetailDurableState.FINANCIALLY_APPLIED -> posText(Res.string.pos_w17_pay_status_completed_en, Res.string.pos_w17_pay_status_completed_ar)
                    LocalRetailDurableState.REJECTED -> posText(Res.string.pos_w17_pay_status_declined_en, Res.string.pos_w17_pay_status_declined_ar)
                    LocalRetailDurableState.SUPERVISOR_REVIEW_RECORDED -> posText(Res.string.pos_w17_pay_status_reviewed_en, Res.string.pos_w17_pay_status_reviewed_ar)
                },
                caution = !isGoodState && value.state != LocalRetailDurableState.REJECTED,
                error = value.state == LocalRetailDurableState.REJECTED,
            )
            Spacer(Modifier.weight(1f))
            PosLocalizedInfoButton(
                title = posText(Res.string.pos_w17_records_reference_details_en, Res.string.pos_w17_records_reference_details_ar),
                entries = progressDetailEntries(value),
            )
        }
        Notice(
            language.text(value.message),
            caution = !isGoodState,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            code = "POS-OPS-007",
            screen = "retail.physical.screen",
        )
    }
}
