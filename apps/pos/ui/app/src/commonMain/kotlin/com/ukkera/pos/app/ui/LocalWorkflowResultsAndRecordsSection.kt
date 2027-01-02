package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalRetailBusy
import com.ukkera.pos.app.LocalRetailWorkspace
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalSupplierBusy
import com.ukkera.pos.app.LocalSupplierCashWorkspace
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.RuntimePresentation
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.WorkspaceModePolicy
import com.ukkera.pos.app.foodSelectionActions
import com.ukkera.pos.app.isInvoiceUiForm
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun LocalRetailWorkspace.hasActiveWork(): Boolean =
    instruction != null || busy == LocalRetailBusy.STARTING || working || problem != null ||
        inputProblem || notice != null || capture != null || preview != null || saved.isNotEmpty() ||
        selected != null || progress != null || payment != null || duesLoaded || pendingLoaded ||
        facts.isNotEmpty() || review != null

internal fun LocalSupplierCashWorkspace.hasActiveWork(): Boolean =
    instruction != null || busy == LocalSupplierBusy.STARTING || working || problem != null ||
        inputProblem || notice != null || capture != null || preview != null || saved.isNotEmpty() ||
        selected != null || progress != null || pendingLoaded || facts.isNotEmpty()

private fun LocalPendingOperation.belongsToWorkflow(activeWorkflow: LocalWorkflow): Boolean = when {
    action.workflow == activeWorkflow -> true
    activeWorkflow == LocalWorkflow.KITCHEN && action in setOf(
        LocalAction.FOOD_STATION_START,
        LocalAction.FOOD_STATION_READY,
        LocalAction.FOOD_CONFIRM_UNSTARTED,
        LocalAction.FOOD_DISCARD_STARTED,
    ) -> true
    activeWorkflow == LocalWorkflow.RETURNS && action in setOf(
        LocalAction.RETURN_CREATE,
        LocalAction.RETURN_REFUND,
        LocalAction.RETURN_DISPOSITION,
        LocalAction.RETAIL_REFUND_START,
        LocalAction.RETAIL_REFUND_APPLY,
        LocalAction.RETAIL_REFUND_RESOLUTION,
    ) -> true
    else -> false
}

private fun actionGlyph(action: LocalAction): Glyph {
    val name = action.name
    return when {
        "CREATE" in name || "ADD" in name || "OPEN" in name || "NEW" in name || "RECORD" in name || "CAPTURE" in name -> Glyph.PLUS
        "UPDATE" in name || "EDIT" in name || "CHANGE" in name || "ADJUST" in name || "SET" in name -> Glyph.EDIT
        "PRINT" in name || "REPRINT" in name -> Glyph.PRINTER
        "DELIVER" in name || "DISPATCH" in name || "RECEIVE" in name || "ARRIVAL" in name || "TRANSFER" in name -> Glyph.TRUCK
        "CASH" in name || "PAY" in name || "REFUND" in name || "SETTLEMENT" in name || "DEPOSIT" in name -> Glyph.WALLET
        "CONFIGURE" in name || "SETUP" in name || "BACKUP" in name -> Glyph.SETTINGS
        "CANCEL" in name || "REMOVE" in name || "DELETE" in name || "DISCARD" in name -> Glyph.TRASH
        "APPROVE" in name || "ACCEPT" in name || "ACTIVATE" in name || "COMPLETE" in name || "FINALIZE" in name -> Glyph.CHECK
        else -> Glyph.PLAY
    }
}

@Composable
private fun OtherWorkflowPendingBanner(
    operations: List<LocalPendingOperation>,
    onOpenPendingDrawer: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val workflows = remember(operations) { operations.map { it.action.workflow }.distinct() }
    val countDigits = language.digits(operations.size.toString())
    val subtitle = if (workflows.size == 1) {
        val wfTitle = workflowTitle(workflows.single())
        posText(
            Res.string.pos_w17_other_area_pending_body_en,
            Res.string.pos_w17_other_area_pending_body_ar,
            countDigits,
            wfTitle,
        )
    } else {
        posText(
            Res.string.pos_w17_other_area_pending_multi_body_en,
            Res.string.pos_w17_other_area_pending_multi_body_ar,
            countDigits,
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = tokens.status.info.surface,
        shape = RoundedCornerShape(tokens.radius.xxl),
        border = BorderStroke(1.dp, tokens.status.info.border),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = tokens.brand.container, shape = RoundedCornerShape(10.dp)) {
                PosIcon(Glyph.PENDING, tint = tokens.brand.action, modifier = Modifier.padding(9.dp).size(18.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    posText(Res.string.pos_w17_other_area_pending_title_en, Res.string.pos_w17_other_area_pending_title_ar),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text.primary,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                )
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_w12_b4_open_pending_actions_en, Res.string.pos_w12_b4_open_pending_actions_ar),
                onClick = onOpenPendingDrawer,
                glyph = Glyph.PENDING,
            )
        }
    }
}

internal fun LazyListScope.workflowStatusBannerItems(
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    localBusy: Boolean,
    remoteMasterClient: Boolean = false,
) {
    if (state.liveUpdatesDeferred) item {
        Notice(
            posText(Res.string.pos_workflow_shared_updates_are_ready_your_curren_en, Res.string.pos_workflow_shared_updates_are_ready_your_curren_ar),
            info = true,
            screen = "workflow.live",
        )
    }
    state.readProblem?.let { problem ->
        item {
            val language = LocalAppLanguage.current
            val foodReason = state.foodUnavailable
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Notice(
                    if (state.workflow.usesFoodQueries && foodReason != null) {
                        PosUiNoticeCodes.format(language.text(foodUnavailableText(foodReason)), PosUiNoticeCodes.codeFor(problem))
                    } else {
                        localReadProblem(problem, remoteMasterClient)
                    },
                    caution = true,
                    screen = "workflow.live",
                    code = "POS-OPS-039",
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_workflow_retry_en, Res.string.pos_workflow_retry_ar),
                    onClick = { controller.refresh(token) },
                    enabled = !localBusy && !state.formFrozen,
                    glyph = Glyph.REFRESH,
                    modifier = Modifier.testTag(PosTestTags.WORKFLOW_RETRY_BUTTON),
                )
            }
        }
    }
    state.page?.notice?.let { notice ->
        item {
            val language = LocalAppLanguage.current
            Surface(color = SurfaceSubtle, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    PosIcon(Glyph.INFO, tint = Muted, modifier = Modifier.padding(top = 1.dp).size(16.dp))
                    SyncMetadataNoticeContent(
                        rawText = language.text(notice),
                        language = language,
                        color = Muted,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun CashDrawerKickEffect(
    runtime: UkkeraRuntime,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
) {
    val kickedCashOperations = remember(controller) { mutableSetOf<OperationId>() }
    val recordedCashOp = state.operation as? LocalOperationResult.Recorded
    LaunchedEffect(
        recordedCashOp?.operationId,
        recordedCashOp?.decision,
        recordedCashOp?.replayed,
        state.recordedAcknowledged,
        state.workflow,
    ) {
        val op = recordedCashOp ?: return@LaunchedEffect
        val drawerKickActions = setOf(
            LocalAction.CASH_OPEN,
            LocalAction.CASH_NON_SALE,
            LocalAction.CASH_DROP_TO_SAFE,
            LocalAction.CASH_RECEIVE_SAFE_FLOAT,
        )
        val opAction = op.originalAction
        if (state.workflow == LocalWorkflow.CASH &&
            op.decision == LocalRecordedDecision.APPLIED &&
            !op.replayed &&
            !state.recordedAcknowledged &&
            opAction != null &&
            opAction in drawerKickActions &&
            op.operationId !in kickedCashOperations
        ) {
            val cfg = runtime.dependencies.peripherals.config.value
            if (cfg.printerEnabled && cfg.drawerEnabled &&
                cfg.printerProtocol != LocalPrinterTransportProtocol.LAN_KITCHEN_KDS
            ) {
                kickedCashOperations.add(op.operationId)
                withContext(Dispatchers.Default) {
                    LocalSaleReceiptPrinter.dispatchDrawerKick(
                        runtime.dependencies.peripherals,
                        "Cash workflow recorded (${opAction.name}: ${op.operationId.value.take(8)})",
                    )
                }
            }
        }
    }
}

@Composable
private fun OriginalOperationLookupFields(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    localBusy: Boolean,
) {
    OutlinedTextField(
        value = state.originalLookupInput,
        onValueChange = { controller.changeOriginalOperationId(it, token) },
        label = { Text(posText(Res.string.pos_workflow_original_operation_id_en, Res.string.pos_workflow_original_operation_id_ar)) },
        enabled = !localBusy,
        singleLine = true,
        shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
        modifier = Modifier.fillMaxWidth(),
    )
    PosSecondaryButton(
        text = posText(Res.string.pos_workflow_look_up_original_result_en, Res.string.pos_workflow_look_up_original_result_ar),
        onClick = { controller.lookupOriginal(token) },
        enabled = !localBusy && state.canLookupOriginal,
        glyph = Glyph.SEARCH,
    )
    state.originalLookupProblem?.let {
        Notice(localProblem(it), caution = true, code = "POS-OPS-035", screen = "workflow.results.and.records.section")
    }
}

@Composable
private fun OriginalOperationSupportInfoButton(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    localBusy: Boolean,
) {
    PosInfoDetailsButton(
        title = posText(Res.string.pos_w12_b2_support_details_en, Res.string.pos_w12_b2_support_details_ar),
        entries = emptyList(),
        closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
        copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
        copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
        extraContent = {
            OriginalOperationLookupFields(state, controller, token, localBusy)
        },
    )
}

@Composable
private fun TechnicalValuesInfoButton(
    technicalValues: List<LocalRecordValue>,
    originalTitle: String? = null,
) {
    val language = LocalAppLanguage.current
    val fullRefLabel = posText(Res.string.pos_w18_details_original_title_en, Res.string.pos_w18_details_original_title_ar)
    val entries = remember(technicalValues, originalTitle, language, fullRefLabel) {
        buildList {
            if (!originalTitle.isNullOrBlank()) {
                add(PosTechnicalDetailEntry(label = fullRefLabel, value = originalTitle, monospace = true))
            }
            technicalValues.forEach { entry ->
                val valueText = language.text(entry.value).trim()
                if (valueText.isNotEmpty()) {
                    add(
                        PosTechnicalDetailEntry(
                            label = language.text(entry.label),
                            value = valueText,
                            monospace = entry.value.english == entry.value.arabic || containsRawTechnicalId(valueText),
                        ),
                    )
                }
            }
        }
    }
    if (entries.isEmpty()) return
    PosInfoDetailsButton(
        title = posText(Res.string.pos_w18_details_title_en, Res.string.pos_w18_details_title_ar),
        entries = entries,
        closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
        copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
        copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavedOperationsBody(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    invoiceOnly: Boolean,
    localBusy: Boolean,
    onOpenPendingDrawer: (() -> Unit)? = null,
) {
    if (state.hasConfirmedRecoveryBlocker) {
        Notice(copy(Copy.RECOVERY_BLOCKS_NEW), caution = true, code = "POS-OPS-038", screen = "workflow.results.and.records.section")
    } else if (!state.pendingLoaded) {
        Text(copy(Copy.LOADING_LOCAL), style = MaterialTheme.typography.bodySmall, color = Muted)
    }
    state.pendingProblem?.let {
        Notice(localProblem(it), caution = true, code = "POS-OPS-037", screen = "workflow.results.and.records.section")
    }
    if (invoiceOnly && state.pendingProblem != null) {
        Notice(
            posText(Res.string.pos_workflow_saved_history_availability_is_unreso_en, Res.string.pos_workflow_saved_history_availability_is_unreso_ar),
            caution = true,
            code = "POS-OPS-036",
            screen = "workflow.results.and.records.section",
        )
    }
    if (state.pendingLoaded && state.pending.isEmpty() && state.pendingCursor == null && state.pendingPageIsFirst) {
        Text(copy(Copy.NO_PENDING), style = MaterialTheme.typography.bodySmall, color = Muted)
    }
    val singleRecordedPending = state.pending.singleOrNull()
        ?.takeIf { it.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED && it.recordedDecision != null }
    if (singleRecordedPending != null && state.operation == null) {
        state.acknowledgementProblem?.let {
            Notice(localProblem(it), caution = true, code = "POS-OPS-046", screen = "workflow.results.and.records.section")
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (singleRecordedPending != null && state.operation == null) {
            PosPrimaryButton(
                text = posText(Res.string.pos_workflow_confirm_and_clear_en, Res.string.pos_workflow_confirm_and_clear_ar),
                onClick = { controller.confirmRecordedPending(singleRecordedPending.operationId, token) },
                enabled = !localBusy && (state.form == null || state.formFrozen),
                glyph = Glyph.CHECK,
            )
        }
        if (onOpenPendingDrawer != null && (state.hasConfirmedRecoveryBlocker || (state.recoveryRequired && !state.pendingLoaded))) {
            if (singleRecordedPending != null && state.operation == null) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b4_open_pending_actions_en, Res.string.pos_w12_b4_open_pending_actions_ar),
                    onClick = onOpenPendingDrawer,
                    glyph = Glyph.PENDING,
                )
            } else {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w12_b4_open_pending_actions_en, Res.string.pos_w12_b4_open_pending_actions_ar),
                    onClick = onOpenPendingDrawer,
                    glyph = Glyph.PENDING,
                )
            }
        }
        PosSecondaryButton(
            text = copy(if (state.pendingPageIsFirst) Copy.PENDING_REFRESH else Copy.PENDING_FIRST),
            onClick = { controller.refreshPending(token) },
            enabled = !localBusy && (state.form == null || state.formFrozen),
            glyph = Glyph.REFRESH,
        )
        if (state.pendingCursor != null) {
            PosSecondaryButton(
                text = copy(Copy.PENDING_NEXT),
                onClick = { controller.refreshPending(token, nextPage = true) },
                enabled = !localBusy && (state.form == null || state.formFrozen),
                glyph = Glyph.ARROW_FORWARD,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.workflowSavedAndOperationItems(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    invoiceOnly: Boolean,
    localBusy: Boolean,
    hasActiveSavedOperations: Boolean,
    onReviewOperation: (LocalPendingOperation) -> Unit,
) {
    val allVisiblePending = if (state.managerOrderReview) {
        emptyList()
    } else {
        state.pending.filterNot { it.operationId == state.operationId }
    }
    val (matchingPending, otherWorkflowPending) = allVisiblePending.partition { it.belongsToWorkflow(state.workflow) }
    val onlyOtherWorkflowPending = !state.managerOrderReview &&
        matchingPending.isEmpty() &&
        otherWorkflowPending.isNotEmpty() &&
        state.operation == null &&
        state.pendingProblem == null &&
        state.pendingLoaded

    if (onlyOtherWorkflowPending) {
        // Cross-workflow pending fix (P0-6): never dump POS-OPS-038/045 cards onto unrelated screens.
        item(key = "workflow-other-area-pending-banner") {
            OtherWorkflowPendingBanner(
                operations = otherWorkflowPending,
                onOpenPendingDrawer = { runtime.openPendingDrawer() },
            )
        }
    } else {
        if (!state.managerOrderReview && hasActiveSavedOperations &&
            (matchingPending.isNotEmpty() || state.pendingProblem != null || state.operation != null)
        ) {
            item(key = "workflow-saved-operations-active") {
                PosCard(padding = PaddingValues(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CardHeading(copy(Copy.PENDING_OPERATIONS), modifier = Modifier.weight(1f))
                        OriginalOperationSupportInfoButton(state, controller, token, localBusy)
                    }
                    SavedOperationsBody(
                        state = state,
                        controller = controller,
                        token = token,
                        invoiceOnly = invoiceOnly,
                        localBusy = localBusy,
                        onOpenPendingDrawer = { runtime.openPendingDrawer() },
                    )
                }
            }
        }
        items(
            matchingPending,
            key = { "pending-${it.operationId.value}" },
            contentType = { "pending-op" },
        ) { operation ->
            SavedOperationCard(
                operation,
                canWork = !localBusy && state.form == null && !state.formFrozen,
                canReview = operation.submitAllowed && operation.summary.isNotEmpty(),
                lookup = { controller.lookup(operation.operationId, token) },
                submit = { onReviewOperation(operation) },
                approve = { controller.reviewActionApproval(operation.operationId, token) },
                confirmRecorded = { controller.confirmRecordedPending(operation.operationId, token) },
            )
        }
        if (!state.managerOrderReview && otherWorkflowPending.isNotEmpty()) {
            item(key = "workflow-other-area-pending-banner-secondary") {
                OtherWorkflowPendingBanner(
                    operations = otherWorkflowPending,
                    onOpenPendingDrawer = { runtime.openPendingDrawer() },
                )
            }
        }
    }
    state.operation?.takeUnless { state.managerOrderReview }?.let { result ->
        item(key = "workflow-active-operation-result") {
            val language = LocalAppLanguage.current
            when (result) {
                is LocalOperationResult.Pending -> SavedOperationCard(
                    result.operation,
                    canWork = !localBusy,
                    canReview = result.operation.submitAllowed && (result.operation.summary.isNotEmpty() || state.form != null),
                    lookup = { controller.lookup(result.operation.operationId, token) },
                    submit = { onReviewOperation(result.operation) },
                    approve = { controller.reviewActionApproval(result.operation.operationId, token) },
                    confirmRecorded = { controller.confirmRecordedPending(result.operation.operationId, token) },
                )
                is LocalOperationResult.Unresolved -> PosCard(padding = PaddingValues(18.dp)) {
                    val read = state.operationRead?.takeIf { state.operationId == result.operationId }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Notice(
                            if (read?.recorded == true) posText(Res.string.pos_workflow_the_original_outcome_was_recorded_ea_en, Res.string.pos_workflow_the_original_outcome_was_recorded_ea_ar)
                            else copy(Copy.OPERATION_UNKNOWN),
                            caution = true,
                            modifier = Modifier.weight(1f).semantics { liveRegion = if (read?.recorded == true) LiveRegionMode.Polite else LiveRegionMode.Assertive },
                            code = "POS-OPS-034",
                            screen = "workflow.results.and.records.section",
                        )
                        PosInfoDetailsButton(
                            title = posText(Res.string.pos_w18_details_support_title_en, Res.string.pos_w18_details_support_title_ar),
                            entries = listOf(
                                PosTechnicalDetailEntry(
                                    label = copy(Copy.OPERATION_ID),
                                    value = result.operationId.value,
                                    monospace = true,
                                ),
                            ),
                            closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                            copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                            copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
                            modifier = Modifier.semantics { stateDescription = result.operationId.value },
                        )
                    }
                    if (read != null && !read.recorded) {
                        Notice(posText(Res.string.pos_workflow_read_the_original_request_with_curre_en, Res.string.pos_workflow_read_the_original_request_with_curre_ar), info = true)
                    }
                    if (read == null) {
                        Notice(localProblem(result.problem), caution = true, code = "POS-OPS-033", screen = "workflow.results.and.records.section")
                    } else {
                        read.problem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-032", screen = "workflow.results.and.records.section") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = copy(Copy.CHECK_OUTCOME),
                            onClick = { controller.lookup(result.operationId, token) },
                            enabled = !localBusy,
                            glyph = Glyph.REFRESH,
                        )
                        if (state.stageUncertain && read == null) {
                            PosSecondaryButton(
                                text = copy(Copy.SAME_ID_STAGE),
                                onClick = { controller.retryStage(token) },
                                enabled = !localBusy,
                                glyph = Glyph.REFRESH,
                            )
                        }
                    }
                }
                is LocalOperationResult.Recorded -> PosCard(padding = PaddingValues(18.dp)) {
                    val opIdLabel = copy(Copy.OPERATION_ID)
                    val foodResultCodeLabel = foodCopy(FoodCopy.RESULT_CODE)
                    val foodOrderIdLabel = foodCopy(FoodCopy.ORDER_ID)
                    val foodOrderStorageLabel = foodCopy(FoodCopy.ORDER_STORAGE)
                    val foodPortionIdLabel = foodCopy(FoodCopy.PORTION_ID)
                    val foodPortionDomainLabel = foodCopy(FoodCopy.PORTION_DOMAIN)
                    val foodIssueIdLabel = foodCopy(FoodCopy.ISSUE_ID)
                    val recordedDetailEntries = remember(
                        result.operationId,
                        result.food,
                        opIdLabel,
                        foodResultCodeLabel,
                        foodOrderIdLabel,
                        foodOrderStorageLabel,
                        foodPortionIdLabel,
                        foodPortionDomainLabel,
                        foodIssueIdLabel,
                    ) {
                        buildList {
                            add(PosTechnicalDetailEntry(label = opIdLabel, value = result.operationId.value, monospace = true))
                            result.food?.let { food ->
                                add(PosTechnicalDetailEntry(label = foodResultCodeLabel, value = food.code, monospace = true))
                                food.orderId?.let { id ->
                                    add(PosTechnicalDetailEntry(label = foodOrderIdLabel, value = id.value, monospace = true))
                                }
                                food.orderStorageRevision?.let { rev ->
                                    add(PosTechnicalDetailEntry(label = foodOrderStorageLabel, value = rev.value.toString(), monospace = true))
                                }
                                food.portions.forEach { portion ->
                                    add(PosTechnicalDetailEntry(label = foodPortionIdLabel, value = portion.portionId.value, monospace = true))
                                    add(PosTechnicalDetailEntry(label = foodPortionDomainLabel, value = portion.preparationDomainRevision.value.toString(), monospace = true))
                                    portion.originalIssueId?.let { issueId ->
                                        add(PosTechnicalDetailEntry(label = foodIssueIdLabel, value = issueId.value, monospace = true))
                                    }
                                }
                            }
                        }
                    }
                    val semanticTechnicalIds = remember(result.operationId, result.food) {
                        buildList {
                            add(result.operationId.value)
                            result.food?.orderId?.value?.let(::add)
                            result.food?.portions?.forEach { portion ->
                                add(portion.portionId.value)
                                portion.originalIssueId?.value?.let(::add)
                            }
                        }.joinToString(" ")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = recordedStatus(result.decision),
                            error = result.decision == LocalRecordedDecision.REJECTED,
                            caution = result.decision == LocalRecordedDecision.RECORDED_ONLY,
                        )
                        Spacer(Modifier.weight(1f))
                        PosInfoDetailsButton(
                            title = posText(Res.string.pos_w18_details_support_title_en, Res.string.pos_w18_details_support_title_ar),
                            entries = recordedDetailEntries,
                            closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                            copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                            copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
                            modifier = Modifier.semantics { stateDescription = semanticTechnicalIds },
                        )
                    }
                    Text(
                        language.text(result.message),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (result.replayed) Text(copy(Copy.RECORDED_REPLAY), style = MaterialTheme.typography.bodySmall, color = Muted)
                    result.result?.let { recorded ->
                        RecordContents(recorded, collapseTechnicalIds = true)
                        if (result.decision == LocalRecordedDecision.APPLIED &&
                            recorded.reference.kind == LocalRecordKind.SALE
                        ) {
                            SaleReprintActionRow(
                                record = recorded,
                                branchName = runtimePresentation.display?.branchName,
                                actorName = runtimePresentation.display?.actorName,
                                peripherals = runtime.dependencies.peripherals,
                            )
                        }
                    }
                    result.food?.let { FoodRecordedDetails(it) }
                    Text(copy(Copy.DURABLE_NOTE), style = MaterialTheme.typography.bodySmall, color = Muted)
                    if (state.recordedAcknowledged) {
                        Text(copy(Copy.RESULT_ACKNOWLEDGED), style = MaterialTheme.typography.bodySmall, color = Muted)
                    } else {
                        Notice(copy(Copy.RESULT_AWAITING_ACK), info = true)
                        state.acknowledgementProblem?.let {
                            Notice(copy(Copy.RESULT_ACK_UNKNOWN), caution = true, code = "POS-OPS-031", screen = "workflow.results.and.records.section")
                            Text(localProblem(it), style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        PosPrimaryButton(
                            text = copy(Copy.ACKNOWLEDGE_RESULT),
                            onClick = { controller.acknowledgeRecorded(result.operationId, token) },
                            enabled = !localBusy,
                            glyph = Glyph.CHECK,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.workflowPageRecordsItems(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    area: AppArea,
    modePolicy: WorkspaceModePolicy,
    localBusy: Boolean,
    recordFilter: ((LocalRecord) -> Boolean)? = null,
    hideDefaultActionsCard: Boolean = false,
) {
    val invoiceAction = modePolicy.invoiceAction
    val paymentCorrectionsOnly = modePolicy.mode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY
    state.page?.let { page ->
        val filteredRecords = if (recordFilter != null) page.records.filter(recordFilter) else page.records
        val availableForms = page.forms.filterNot { it.action in foodSelectionActions }
            .filter { form -> invoiceAction?.let { form.isInvoiceUiForm(it, state.reference) } != false }
        page.returnRights?.let { rights ->
            item(key = "return-rights-header") {
                val language = LocalAppLanguage.current
                val (techAttribution, primaryAttribution) = remember(rights.attribution) {
                    rights.attribution.partition { isTechnicalRecordValue(it) }
                }
                PosCard(padding = PaddingValues(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CardHeading(
                            if (rights.historical) posText(Res.string.pos_workflow_historical_return_rights_policy_en, Res.string.pos_workflow_historical_return_rights_policy_ar)
                            else posText(Res.string.pos_workflow_current_return_rights_policy_en, Res.string.pos_workflow_current_return_rights_policy_ar),
                            modifier = Modifier.weight(1f),
                        )
                        TechnicalValuesInfoButton(techAttribution)
                    }
                    if (primaryAttribution.isNotEmpty()) RecordValues(primaryAttribution)
                    Text(language.text(rights.continuingRights), style = MaterialTheme.typography.bodyMedium, color = Muted)
                }
            }
            items(
                rights.rules,
                key = { "rights-${it.categoryCode}-${it.reasonCode}" },
                contentType = { "rights-rule" },
            ) { rule ->
                val (techRuleValues, primaryRuleValues) = remember(rule.values) {
                    rule.values.partition { isTechnicalRecordValue(it) }
                }
                PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (primaryRuleValues.isNotEmpty()) RecordValues(primaryRuleValues)
                        }
                        TechnicalValuesInfoButton(techRuleValues)
                    }
                }
            }
        }
        if (availableForms.isNotEmpty() && !hideDefaultActionsCard) item(key = "workflow-local-actions-bar") {
            val language = LocalAppLanguage.current
            val tokens = LocalUkkeraTokens.current
            PosCard(padding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(color = tokens.brand.container, shape = RoundedCornerShape(10.dp)) {
                        PosIcon(areaGlyph(area), tint = tokens.brand.action, modifier = Modifier.padding(8.dp).size(17.dp))
                    }
                    Text(
                        posText(Res.string.pos_w17_records_actions_heading_en, Res.string.pos_w17_records_actions_heading_ar),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.text.primary,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableForms.forEachIndexed { idx, form ->
                        if (idx == 0) {
                            PosPrimaryButton(
                                text = language.text(form.title),
                                onClick = { controller.openForm(form.action, token) },
                                enabled = state.canStart,
                                glyph = actionGlyph(form.action),
                            )
                        } else {
                            PosSecondaryButton(
                                text = language.text(form.title),
                                onClick = { controller.openForm(form.action, token) },
                                enabled = state.canStart,
                                glyph = actionGlyph(form.action),
                            )
                        }
                    }
                }
            }
        }
        if (!page.workflow.usesFoodQueries) {
            if (state.readProblem == null && !state.working && filteredRecords.isEmpty()) item(key = "workflow-records-empty") {
                if (paymentCorrectionsOnly) {
                    PosEmptyState(
                        glyph = Glyph.SEARCH,
                        title = posText(Res.string.pos_workflow_look_up_an_original_sale_en, Res.string.pos_workflow_look_up_an_original_sale_ar),
                        subtitle = posText(Res.string.pos_w18_payment_correction_sale_prompt_en, Res.string.pos_w18_payment_correction_sale_prompt_ar),
                    )
                } else {
                    val hasTopRefreshButton = state.workflow == LocalWorkflow.RETURNS ||
                        state.workflow == LocalWorkflow.EXCEPTIONS ||
                        (state.workflow == LocalWorkflow.CASH && state.cashQuery.section != com.ukkera.pos.app.LocalCashSection.MY_CASH) ||
                        modePolicy.mode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY
                    PosEmptyState(
                        glyph = areaGlyph(area),
                        title = copy(Copy.NO_RECORDS),
                        subtitle = posText(Res.string.pos_workflow_try_adjusting_your_search_filter_or_en, Res.string.pos_workflow_try_adjusting_your_search_filter_or_ar),
                        actionLabel = if (hasTopRefreshButton) null else copy(Copy.REFRESH),
                        onAction = if (!hasTopRefreshButton && !localBusy && !state.formFrozen) ({ controller.refresh(token) }) else null,
                    )
                }
            }
            if (filteredRecords.isNotEmpty()) {
                item(key = "workflow-records-grid") {
                    val language = LocalAppLanguage.current
                    val tokens = LocalUkkeraTokens.current
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val columns = if (maxWidth >= 720.dp && state.reference == null && filteredRecords.size > 1) 2 else 1
                        val recordRows = remember(filteredRecords, columns) { filteredRecords.chunked(columns) }
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            recordRows.forEachIndexed { rowIdx, rowRecords ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowRecords.forEachIndexed { colIdx, record ->
                                        val index = rowIdx * columns + colIdx
                                        val keyId = if (state.workflow == LocalWorkflow.EXCEPTIONS) {
                                            "exc-$index-${record.reference.kind}-${record.reference.id.value}"
                                        } else {
                                            "record-${record.reference.kind}-${record.reference.id.value}"
                                        }
                                        key(keyId) {
                                            val isSelected = state.reference == record.reference
                                            val actionHint = if (record.selectable) {
                                                language.text(
                                                    when (state.workflow) {
                                                        LocalWorkflow.RECEIVING, LocalWorkflow.INVENTORY, LocalWorkflow.CASH ->
                                                            posLocalText(Res.string.pos_workflow_inspect_en, Res.string.pos_workflow_inspect_ar)
                                                        LocalWorkflow.EXCEPTIONS, LocalWorkflow.RETURNS, LocalWorkflow.ORDERS ->
                                                            posLocalText(Res.string.pos_workflow_review_en, Res.string.pos_workflow_review_ar)
                                                        else -> posLocalText(Res.string.pos_admin_open_en, Res.string.pos_admin_open_ar)
                                                    },
                                                )
                                            } else null
                                            val openRecord: () -> Unit = {
                                                if (modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
                                                    state.workflow == LocalWorkflow.ORDERS && state.search.isEmpty() &&
                                                    record.reference.kind == LocalRecordKind.ORDER && state.reference == null
                                                ) {
                                                    runtime.navigate(NavigationAction.Push(AppRoute.Order(record.reference.id)), token)
                                                } else {
                                                    controller.selectRecord(record.reference, token)
                                                }
                                            }
                                            Surface(
                                                onClick = openRecord,
                                                enabled = record.selectable && !localBusy && !state.formFrozen,
                                                color = if (isSelected) tokens.brand.container else tokens.surface.card,
                                                shadowElevation = if (isSelected) 2.dp else 1.dp,
                                                modifier = Modifier.weight(1f).visibleKeyboardFocus(),
                                                shape = RoundedCornerShape(tokens.radius.xxl),
                                                border = BorderStroke(
                                                    width = if (isSelected) 1.5.dp else 1.dp,
                                                    color = if (isSelected) tokens.brand.action else tokens.border.default,
                                                ),
                                            ) {
                                                Column(
                                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    val showOrdersQuickActions = state.workflow == LocalWorkflow.ORDERS &&
                                                        runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
                                                        !state.managerOrderContext
                                                    val showReprint = state.workflow in setOf(LocalWorkflow.ORDERS, LocalWorkflow.CHECKOUT) &&
                                                        record.reference.kind == LocalRecordKind.SALE
                                                    RecordContents(
                                                        record = record,
                                                        selected = isSelected,
                                                        actionHint = actionHint.takeUnless { showOrdersQuickActions },
                                                        collapseTechnicalIds = true,
                                                    )
                                                    if (showOrdersQuickActions || showReprint) {
                                                        HorizontalDivider(color = tokens.border.subtle)
                                                    }
                                                    if (showOrdersQuickActions) {
                                                        FlowRow(
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                                            itemVerticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            if (actionHint != null) {
                                                                PosPrimaryButton(
                                                                    text = actionHint,
                                                                    onClick = openRecord,
                                                                    enabled = !localBusy && !state.formFrozen,
                                                                )
                                                            }
                                                            @Composable
                                                            fun actions(label: String? = null, print: (() -> Unit)? = null) {
                                                                LocalOrdersRecordQuickActions(
                                                                    record = record,
                                                                    enabled = !localBusy && !state.formFrozen,
                                                                    onApplySelector = { selector -> controller.applyQuickSelector(selector, token) },
                                                                    uiHints = runtimePresentation.display.uiHints,
                                                                    reprintLabel = label,
                                                                    onReprint = print,
                                                                )
                                                            }
                                                            if (showReprint) {
                                                                SaleReprintActionRow(
                                                                    record = record,
                                                                    branchName = runtimePresentation.display.branchName,
                                                                    actorName = runtimePresentation.display.actorName,
                                                                    peripherals = runtime.dependencies.peripherals,
                                                                ) { label, ready, print -> actions(label, print.takeIf { ready }) }
                                                            } else {
                                                                actions()
                                                            }
                                                        }
                                                    } else if (showReprint) {
                                                        SaleReprintActionRow(
                                                            record = record,
                                                            branchName = runtimePresentation.display?.branchName,
                                                            actorName = runtimePresentation.display?.actorName,
                                                            peripherals = runtime.dependencies.peripherals,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    repeat(columns - rowRecords.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
            if (state.managerOrderReview) page.managerQuoteDetails?.let { details ->
                details.originalQuote?.let { original ->
                    item(key = "manager-original-quote") {
                        val (techValues, primaryValues) = remember(original.values) {
                            original.values.partition { isTechnicalRecordValue(it) }
                        }
                        PosCard(padding = PaddingValues(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CardHeading(
                                    posText(Res.string.pos_workflow_original_pricing_snapshot_en, Res.string.pos_workflow_original_pricing_snapshot_ar),
                                    modifier = Modifier.weight(1f),
                                )
                                TechnicalValuesInfoButton(techValues)
                            }
                            Notice(posText(Res.string.pos_workflow_exact_amounts_are_stored_ratios_not_en, Res.string.pos_workflow_exact_amounts_are_stored_ratios_not_ar), info = true)
                            if (primaryValues.isNotEmpty()) RecordValues(primaryValues)
                        }
                    }
                    items(
                        original.sections,
                        key = { "manager-original-${it.key}" },
                        contentType = { "manager-original-section" },
                    ) { section ->
                        val language = LocalAppLanguage.current
                        val rawTitle = language.text(section.title)
                        val cleanTitle = sanitizeDisplayTitle(rawTitle, posText(Res.string.pos_w18_details_record_fallback_en, Res.string.pos_w18_details_record_fallback_ar))
                        val (techValues, primaryValues) = remember(section.values) {
                            section.values.partition { isTechnicalRecordValue(it) }
                        }
                        PosCard(padding = PaddingValues(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CardHeading(cleanTitle, modifier = Modifier.weight(1f))
                                TechnicalValuesInfoButton(
                                    technicalValues = techValues,
                                    originalTitle = rawTitle.takeIf { it != cleanTitle },
                                )
                            }
                            if (primaryValues.isNotEmpty()) RecordValues(primaryValues)
                        }
                    }
                }
                item(key = "manager-quote-components") {
                    val language = LocalAppLanguage.current
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CardHeading(posText(Res.string.pos_workflow_recorded_pricing_components_en, Res.string.pos_workflow_recorded_pricing_components_ar))
                        Notice(
                            language.text(
                                if (details.components.isEmpty()) posLocalText(Res.string.pos_workflow_component_allocations_were_not_suppl_en, Res.string.pos_workflow_component_allocations_were_not_suppl_ar)
                                else if (details.originalQuote != null) posLocalText(Res.string.pos_workflow_original_posted_component_amounts_af_en, Res.string.pos_workflow_original_posted_component_amounts_af_ar)
                                else posLocalText(Res.string.pos_workflow_these_are_the_original_posted_compon_en, Res.string.pos_workflow_these_are_the_original_posted_compon_ar),
                            ),
                            info = true,
                        )
                    }
                }
                items(
                    details.components,
                    key = { "manager-component-${it.key}" },
                    contentType = { "manager-component" },
                ) { component ->
                    val (techValues, primaryValues) = remember(component.values) {
                        component.values.partition { isTechnicalRecordValue(it) }
                    }
                    PosCard(padding = PaddingValues(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (primaryValues.isNotEmpty()) RecordValues(primaryValues)
                            }
                            TechnicalValuesInfoButton(techValues)
                        }
                    }
                }
            }
            if (page.nextCursor != null) item(key = "workflow-records-next-page") {
                PosSecondaryButton(
                    text = copy(Copy.NEXT_PAGE),
                    onClick = { controller.refresh(token, nextPage = true) },
                    enabled = !localBusy && !state.formFrozen,
                    glyph = Glyph.ARROW_FORWARD,
                )
            }
        }
    }
}

internal fun LazyListScope.workflowIdleFooterItems(
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    invoiceOnly: Boolean,
    localBusy: Boolean,
    showRetailPhysical: Boolean,
    retailHasActiveWork: Boolean,
    showSupplierCash: Boolean,
    supplierHasActiveWork: Boolean,
    hasActiveSavedOperations: Boolean,
    isRegisterRecovery: Boolean = false,
    branchCurrency: Currency = Currency.EGP,
    onOpenPendingDrawer: (() -> Unit)? = null,
    hideIdleLookupFooter: Boolean = false,
) {
    if (showRetailPhysical && !retailHasActiveWork) item(key = "retail-physical-idle") {
        LocalRetailPhysicalScreen(controller.retailPhysical, state, token) { controller.openRetailCollection(token) }
    }
    if (showSupplierCash && !supplierHasActiveWork) item(key = "supplier-cash-payout-recovery-idle") {
        LocalSupplierCashPanel(controller.supplierPhysical, state, token, branchCurrency = branchCurrency)
    }
    if (!state.managerOrderReview && !hasActiveSavedOperations && !hideIdleLookupFooter) item(key = "workflow-saved-operations-idle") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosInfoDetailsButton(
                title = copy(Copy.PENDING_OPERATIONS),
                subtitle = posText(Res.string.pos_workflow_check_or_look_up_a_saved_operation_b_en, Res.string.pos_workflow_check_or_look_up_a_saved_operation_b_ar),
                entries = emptyList(),
                closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
                testTag = "workflow-saved-operations-disclosure",
                contentDescription = posText(Res.string.pos_w18_saved_ops_info_desc_en, Res.string.pos_w18_saved_ops_info_desc_ar),
                extraContent = {
                    SavedOperationsBody(
                        state = state,
                        controller = controller,
                        token = token,
                        invoiceOnly = invoiceOnly,
                        localBusy = localBusy,
                        onOpenPendingDrawer = onOpenPendingDrawer,
                    )
                    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                    OriginalOperationLookupFields(state, controller, token, localBusy)
                },
            )
        }
    }
}

@Composable
internal fun DiscardFormDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    PosModalSheet(
        visible = true,
        onDismissRequest = onDismiss,
        title = copy(Copy.DISCARD_TITLE),
        footer = {
            PosSecondaryButton(
                text = copy(Copy.KEEP_WORKING),
                onClick = onDismiss,
            )
            PosPrimaryButton(
                text = copy(Copy.DISCARD_LEAVE),
                onClick = onConfirm,
                glyph = Glyph.TRASH,
            )
        },
    ) {
        Text(
            copy(Copy.LIVE_DISCARD_BODY),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalUkkeraTokens.current.text.primary,
        )
    }
}

@Composable
internal fun ReviewSavedOperationDialog(
    operation: LocalPendingOperation,
    localBusy: Boolean,
    onConfirmSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val (techSummary, primarySummary) = remember(operation.summary) {
        operation.summary.partition { isTechnicalRecordValue(it) }
    }
    val opIdLabel = copy(Copy.OPERATION_ID)
    val reviewDetailEntries = remember(operation.operationId, techSummary, language, opIdLabel) {
        buildList {
            add(PosTechnicalDetailEntry(label = opIdLabel, value = operation.operationId.value, monospace = true))
            techSummary.forEach { entry ->
                val valueText = language.text(entry.value).trim()
                if (valueText.isNotEmpty()) {
                    add(
                        PosTechnicalDetailEntry(
                            label = language.text(entry.label),
                            value = valueText,
                            monospace = entry.value.english == entry.value.arabic || containsRawTechnicalId(valueText),
                        ),
                    )
                }
            }
        }
    }
    PosModalSheet(
        visible = true,
        onDismissRequest = onDismiss,
        title = copy(Copy.REVIEW_SAVED),
        subtitle = sanitizeDisplayTitle(
            language.text(operation.label),
            posText(Res.string.pos_w18_details_record_fallback_en, Res.string.pos_w18_details_record_fallback_ar),
        ),
        headerActions = {
            PosInfoDetailsButton(
                title = posText(Res.string.pos_w18_details_title_en, Res.string.pos_w18_details_title_ar),
                entries = reviewDetailEntries,
                closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
            )
        },
        footer = {
            PosSecondaryButton(
                text = copy(Copy.CLOSE),
                onClick = onDismiss,
            )
            PosPrimaryButton(
                text = copy(Copy.CONFIRM_SUBMIT),
                onClick = onConfirmSubmit,
                enabled = !localBusy,
                glyph = Glyph.CHECK,
                modifier = Modifier.testTag(PosTestTags.WORKFLOW_CONFIRM_SUBMIT_BUTTON),
            )
        },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (primarySummary.isNotEmpty()) RecordValues(primarySummary)
            Text(copy(Copy.NO_RECOLLECT), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}
