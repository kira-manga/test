package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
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

internal fun LazyListScope.workflowStatusBannerItems(
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    localBusy: Boolean,
    remoteMasterClient: Boolean = false,
) {
    if (state.liveUpdatesDeferred) item {
        Notice(posText(Res.string.pos_workflow_shared_updates_are_ready_your_curren_en, Res.string.pos_workflow_shared_updates_are_ready_your_curren_ar), info = true, screen = "workflow.live")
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
                    screen = "workflow.live", code = "POS-OPS-039")
                OutlinedButton(
                    onClick = { controller.refresh(token) },
                    enabled = !localBusy && !state.formFrozen,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget().testTag(PosTestTags.WORKFLOW_RETRY_BUTTON),
                ) { Text(posText(Res.string.pos_workflow_retry_en, Res.string.pos_workflow_retry_ar)) }
            }
        }
    }
    state.page?.notice?.let { notice ->
        item {
            val language = LocalAppLanguage.current
            Surface(color = SurfaceSubtle, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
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
    if (state.hasConfirmedRecoveryBlocker) Notice(copy(Copy.RECOVERY_BLOCKS_NEW), caution = true, code = "POS-OPS-038", screen = "workflow.results.and.records.section")
    else if (!state.pendingLoaded) Text(copy(Copy.LOADING_LOCAL), style = MaterialTheme.typography.bodySmall, color = Muted)
    state.pendingProblem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-037", screen = "workflow.results.and.records.section") }
    if (invoiceOnly && state.pendingProblem != null) Notice(
        posText(Res.string.pos_workflow_saved_history_availability_is_unreso_en, Res.string.pos_workflow_saved_history_availability_is_unreso_ar),
        caution = true, code = "POS-OPS-036", screen = "workflow.results.and.records.section")
    if (state.pendingLoaded && state.pending.isEmpty() && state.pendingCursor == null && state.pendingPageIsFirst)
        Text(copy(Copy.NO_PENDING), style = MaterialTheme.typography.bodySmall, color = Muted)
    val singleRecordedPending = state.pending.singleOrNull()
        ?.takeIf { it.phase == com.ukkera.pos.app.LocalPendingPhase.RECORDED_UNACKNOWLEDGED && it.recordedDecision != null }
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
        OutlinedButton(
            onClick = { controller.refreshPending(token) },
            enabled = !localBusy && (state.form == null || state.formFrozen),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.touchTarget(),
        ) {
            Text(copy(if (state.pendingPageIsFirst) Copy.PENDING_REFRESH else Copy.PENDING_FIRST))
        }
        if (state.pendingCursor != null) OutlinedButton(
            onClick = { controller.refreshPending(token, nextPage = true) },
            enabled = !localBusy && (state.form == null || state.formFrozen),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.touchTarget(),
        ) {
            Text(copy(Copy.PENDING_NEXT))
        }
    }
    ExpandableDetailsSection(
        title = posText(Res.string.pos_w12_b2_support_details_en, Res.string.pos_w12_b2_support_details_ar),
        initiallyExpanded = remember { state.originalLookupInput.isNotBlank() || state.originalLookupProblem != null },
    ) {
        OutlinedTextField(
            value = state.originalLookupInput,
            onValueChange = { controller.changeOriginalOperationId(it, token) },
            label = { Text(posText(Res.string.pos_workflow_original_operation_id_en, Res.string.pos_workflow_original_operation_id_ar)) },
            enabled = !localBusy,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { controller.lookupOriginal(token) },
            enabled = !localBusy && state.canLookupOriginal,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.touchTarget(),
        ) {
            Text(posText(Res.string.pos_workflow_look_up_original_result_en, Res.string.pos_workflow_look_up_original_result_ar))
        }
        state.originalLookupProblem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-035", screen = "workflow.results.and.records.section") }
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
    if (!state.managerOrderReview && hasActiveSavedOperations) item(key = "workflow-saved-operations-active") {
        PosCard(padding = PaddingValues(18.dp)) {
            CardHeading(copy(Copy.PENDING_OPERATIONS))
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
    val visiblePending = if (state.managerOrderReview) emptyList() else state.pending.filterNot { it.operationId == state.operationId }
    items(
        visiblePending,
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
    state.operation?.takeUnless { state.managerOrderReview }?.let { result ->
        item {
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
                    Notice(
                        if (read?.recorded == true) posText(Res.string.pos_workflow_the_original_outcome_was_recorded_ea_en, Res.string.pos_workflow_the_original_outcome_was_recorded_ea_ar)
                        else copy(Copy.OPERATION_UNKNOWN),
                        caution = true,
                        modifier = Modifier.semantics { liveRegion = if (read?.recorded == true) LiveRegionMode.Polite else LiveRegionMode.Assertive }, code = "POS-OPS-034", screen = "workflow.results.and.records.section")
                    IdentifierText(copy(Copy.OPERATION_ID), result.operationId.value)
                    if (read != null && !read.recorded) Notice(posText(Res.string.pos_workflow_read_the_original_request_with_curre_en, Res.string.pos_workflow_read_the_original_request_with_curre_ar), info = true)
                    if (read == null) Notice(localProblem(result.problem), caution = true, code = "POS-OPS-033", screen = "workflow.results.and.records.section")
                    else read.problem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-032", screen = "workflow.results.and.records.section") }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(text = copy(Copy.CHECK_OUTCOME), onClick = { controller.lookup(result.operationId, token) }, enabled = !localBusy)
                        if (state.stageUncertain && read == null) OutlinedButton(
                            onClick = { controller.retryStage(token) },
                            enabled = !localBusy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) { Text(copy(Copy.SAME_ID_STAGE)) }
                    }
                }
                is LocalOperationResult.Recorded -> PosCard(padding = PaddingValues(18.dp)) {
                    StatusPill(
                        text = recordedStatus(result.decision),
                        error = result.decision == LocalRecordedDecision.REJECTED,
                        caution = result.decision == LocalRecordedDecision.RECORDED_ONLY,
                    )
                    Text(
                        language.text(result.message),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    IdentifierText(copy(Copy.OPERATION_ID), result.operationId.value)
                    if (result.replayed) Text(copy(Copy.RECORDED_REPLAY), style = MaterialTheme.typography.bodySmall, color = Muted)
                    result.result?.let { recorded ->
                        RecordContents(recorded)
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
                    if (state.recordedAcknowledged) Text(copy(Copy.RESULT_ACKNOWLEDGED), style = MaterialTheme.typography.bodySmall, color = Muted)
                    else {
                        Notice(copy(Copy.RESULT_AWAITING_ACK))
                        state.acknowledgementProblem?.let {
                            Notice(copy(Copy.RESULT_ACK_UNKNOWN), caution = true, code = "POS-OPS-031", screen = "workflow.results.and.records.section")
                            Text(localProblem(it), style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        PosPrimaryButton(
                            text = copy(Copy.ACKNOWLEDGE_RESULT),
                            onClick = { controller.acknowledgeRecorded(result.operationId, token) },
                            enabled = !localBusy,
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
            item {
                val language = LocalAppLanguage.current
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeading(
                        if (rights.historical) posText(Res.string.pos_workflow_historical_return_rights_policy_en, Res.string.pos_workflow_historical_return_rights_policy_ar)
                        else posText(Res.string.pos_workflow_current_return_rights_policy_en, Res.string.pos_workflow_current_return_rights_policy_ar),
                    )
                    RecordValues(rights.attribution)
                    Text(language.text(rights.continuingRights))
                }
            }
            items(
                rights.rules,
                key = { "rights-${it.categoryCode}-${it.reasonCode}" },
                contentType = { "rights-rule" },
            ) { rule ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecordValues(rule.values)
                }
            }
        }
        if (availableForms.isNotEmpty() && !hideDefaultActionsCard) item {
            val language = LocalAppLanguage.current
            PosCard(padding = PaddingValues(16.dp)) {
                CardHeading(copy(Copy.LOCAL_ACTIONS))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableForms.forEach { form ->
                        Button(
                            onClick = { controller.openForm(form.action, token) },
                            enabled = state.canStart,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) { Text(language.text(form.title)) }
                    }
                }
            }
        }
        if (!page.workflow.usesFoodQueries) {
            if (state.readProblem == null && !state.working && filteredRecords.isEmpty()) item {
                if (paymentCorrectionsOnly) {
                    PosEmptyState(
                        glyph = Glyph.SEARCH,
                        title = posText(Res.string.pos_workflow_look_up_an_original_sale_en, Res.string.pos_workflow_look_up_an_original_sale_ar),
                        subtitle = posText(Res.string.pos_workflow_enter_payment_correction_sale_uuid_a_en, Res.string.pos_workflow_enter_payment_correction_sale_uuid_a_ar),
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
            itemsIndexed(
                filteredRecords,
                key = { index, it ->
                    if (state.workflow == LocalWorkflow.EXCEPTIONS) "exc-$index-${it.reference.kind}-${it.reference.id.value}"
                    else "record-${it.reference.kind}-${it.reference.id.value}"
                },
                contentType = { _, it -> "workflow-record-${it.reference.kind}" },
            ) { _, record ->
                val language = LocalAppLanguage.current
                val isSelected = state.reference == record.reference
                val actionHint = if (record.selectable) {
                    language.text(when (state.workflow) {
                        LocalWorkflow.RECEIVING, LocalWorkflow.INVENTORY, LocalWorkflow.CASH ->
                            posLocalText(Res.string.pos_workflow_inspect_en, Res.string.pos_workflow_inspect_ar)
                        LocalWorkflow.EXCEPTIONS, LocalWorkflow.RETURNS, LocalWorkflow.ORDERS ->
                            posLocalText(Res.string.pos_workflow_review_en, Res.string.pos_workflow_review_ar)
                        else -> posLocalText(Res.string.pos_admin_open_en, Res.string.pos_admin_open_ar)
                    })
                } else null
                val openRecord: () -> Unit = {
                    if (modePolicy.mode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
                        state.workflow == LocalWorkflow.ORDERS && state.search.isEmpty() &&
                        record.reference.kind == LocalRecordKind.ORDER && state.reference == null
                    ) runtime.navigate(NavigationAction.Push(AppRoute.Order(record.reference.id)), token)
                    else controller.selectRecord(record.reference, token)
                }
                Surface(
                    onClick = openRecord,
                    enabled = record.selectable && !localBusy && !state.formFrozen,
                    color = if (isSelected) Mint else SurfaceWhite,
                    shadowElevation = if (isSelected) 2.dp else 1.dp,
                    modifier = Modifier.fillMaxWidth().visibleKeyboardFocus(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) PrimaryEmerald else Outline,
                    ),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val showOrdersQuickActions = state.workflow == LocalWorkflow.ORDERS &&
                            runtimePresentation.display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED &&
                            !state.managerOrderContext
                        val showReprint = state.workflow in setOf(LocalWorkflow.ORDERS, LocalWorkflow.CHECKOUT) &&
                            record.reference.kind == LocalRecordKind.SALE
                        val collapseStockIds = state.workflow == LocalWorkflow.INVENTORY &&
                            record.reference.kind in setOf(LocalRecordKind.SKU, LocalRecordKind.STOCK_CUT)
                        RecordContents(
                            record = record,
                            selected = isSelected,
                            actionHint = actionHint.takeUnless { showOrdersQuickActions },
                            collapseTechnicalIds = collapseStockIds,
                        )
                        if (showOrdersQuickActions) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (actionHint != null) PosPrimaryButton(
                                    text = actionHint, onClick = openRecord, enabled = !localBusy && !state.formFrozen,
                                )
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
                                    // Keep the print job and its outcome alive when the menu closes.
                                    SaleReprintActionRow(
                                        record = record,
                                        branchName = runtimePresentation.display.branchName,
                                        actorName = runtimePresentation.display.actorName,
                                        peripherals = runtime.dependencies.peripherals,
                                    ) { label, ready, print -> actions(label, print.takeIf { ready }) }
                                } else actions()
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
            if (state.managerOrderReview) page.managerQuoteDetails?.let { details ->
                details.originalQuote?.let { original ->
                    item(key = "manager-original-quote") {
                        PosCard(padding = PaddingValues(18.dp)) {
                            CardHeading(posText(Res.string.pos_workflow_original_pricing_snapshot_en, Res.string.pos_workflow_original_pricing_snapshot_ar))
                            Notice(posText(Res.string.pos_workflow_exact_amounts_are_stored_ratios_not_en, Res.string.pos_workflow_exact_amounts_are_stored_ratios_not_ar))
                            RecordValues(original.values)
                        }
                    }
                    items(
                        original.sections,
                        key = { "manager-original-${it.key}" },
                        contentType = { "manager-original-section" },
                    ) { section ->
                        val language = LocalAppLanguage.current
                        PosCard(padding = PaddingValues(18.dp)) {
                            CardHeading(language.text(section.title))
                            RecordValues(section.values)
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
                        )
                    }
                }
                items(
                    details.components,
                    key = { "manager-component-${it.key}" },
                    contentType = { "manager-component" },
                ) { component ->
                    // No clickable Surface, selectable target, form or operation is attached.
                    PosCard(padding = PaddingValues(18.dp)) {
                        RecordValues(component.values)
                    }
                }
            }
            if (page.nextCursor != null) item {
                OutlinedButton(
                    onClick = { controller.refresh(token, nextPage = true) },
                    enabled = !localBusy && !state.formFrozen,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(copy(Copy.NEXT_PAGE)) }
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
        if (isRegisterRecovery) {
            ExpandableDetailsSection(
                title = copy(Copy.PENDING_OPERATIONS),
                subtitle = posText(Res.string.pos_workflow_check_or_look_up_a_saved_operation_b_en, Res.string.pos_workflow_check_or_look_up_a_saved_operation_b_ar),
                initiallyExpanded = false,
                tag = "workflow-saved-operations-disclosure",
            ) {
                SavedOperationsBody(state, controller, token, invoiceOnly, localBusy, onOpenPendingDrawer = onOpenPendingDrawer)
            }
        } else {
            var showLookup by remember(state.workflow) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { showLookup = !showLookup },
                        modifier = Modifier.touchTarget().testTag("workflow-saved-operations-disclosure"),
                    ) {
                        PosIcon(
                            if (showLookup) Glyph.CHEVRON_DOWN else Glyph.SEARCH,
                            tint = Muted,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            " " + posText(Res.string.pos_workflow_lookup_operation_en, Res.string.pos_workflow_lookup_operation_ar),
                            style = MaterialTheme.typography.labelMedium,
                            color = Muted,
                        )
                    }
                }
                if (showLookup) {
                    PosCard(padding = PaddingValues(16.dp)) {
                        CardHeading(copy(Copy.PENDING_OPERATIONS))
                        SavedOperationsBody(state, controller, token, invoiceOnly, localBusy, onOpenPendingDrawer = onOpenPendingDrawer)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscardFormDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = SurfaceWhite,
        title = { Text(copy(Copy.DISCARD_TITLE)) },
        text = { Text(copy(Copy.LIVE_DISCARD_BODY)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.touchTarget()) {
                Text(copy(Copy.DISCARD_LEAVE))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.touchTarget()) {
                Text(copy(Copy.KEEP_WORKING))
            }
        },
    )
}

@Composable
internal fun ReviewSavedOperationDialog(
    operation: LocalPendingOperation,
    localBusy: Boolean,
    onConfirmSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val language = LocalAppLanguage.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = SurfaceWhite,
        title = { Text(copy(Copy.REVIEW_SAVED)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(language.text(operation.label), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                IdentifierText(copy(Copy.OPERATION_ID), operation.operationId.value)
                RecordValues(operation.summary)
                Text(copy(Copy.NO_RECOLLECT), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirmSubmit,
                enabled = !localBusy,
                modifier = Modifier.touchTarget().testTag(PosTestTags.WORKFLOW_CONFIRM_SUBMIT_BUTTON),
            ) { Text(copy(Copy.CONFIRM_SUBMIT)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.touchTarget()) {
                Text(copy(Copy.CLOSE))
            }
        },
    )
}
