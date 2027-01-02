package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.ukkera.pos.app.GlobalPendingItem
import com.ukkera.pos.app.GlobalPendingPhase
import com.ukkera.pos.app.GlobalPendingQueue
import com.ukkera.pos.app.GlobalPendingState
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.resources.*

/**
 * Persistent top-bar badge surfacing global pending operations across all 3 queues.
 */
@Composable
internal fun GlobalPendingBadgeButton(
    count: Int,
    hasUnresolved: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PosPendingBadge(
        count = count,
        hasUrgent = hasUnresolved,
        onClick = onClick,
        modifier = modifier,
    )
}

/**
 * Adaptive Global Pending Operations drawer / bottom sheet accessible from any screen so operators
 * can submit, check, or confirm & clear saved work without hunting through unrelated tabs.
 *
 * Delegates directly to [PosGlobalPendingOperationsDrawer]:
 * - Wide (`>= 840.dp`): end-aligned side sheet drawer.
 * - Compact (`< 840.dp`): Material 3 `ModalBottomSheet`.
 */
@Composable
internal fun GlobalPendingOperationsSheet(
    state: GlobalPendingState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSubmitAndClear: (GlobalPendingItem) -> Unit,
    onConfirmAndClear: (GlobalPendingItem) -> Unit,
    onCheckStatus: (GlobalPendingItem) -> Unit,
    onOpenOrigin: (GlobalPendingItem) -> Unit,
) {
    val language = LocalAppLanguage.current
    val itemsById = remember(state.items) { state.items.associateBy { it.id } }
    val confirmLabel = posText(Res.string.pos_pending_action_confirm_clear_en, Res.string.pos_pending_action_confirm_clear_ar)
    val submitLabel = posText(Res.string.pos_pending_action_submit_clear_en, Res.string.pos_pending_action_submit_clear_ar)
    val checkLabel = posText(Res.string.pos_pending_action_check_status_en, Res.string.pos_pending_action_check_status_ar)
    val openScreenLabel = posText(Res.string.pos_pending_action_open_screen_en, Res.string.pos_pending_action_open_screen_ar)
    val approvalNote = posText(Res.string.pos_pending_needs_approval_note_en, Res.string.pos_pending_needs_approval_note_ar)
    val physicalNote = posText(Res.string.pos_pending_physical_note_en, Res.string.pos_pending_physical_note_ar)
    val stagedExplanation = posText(Res.string.pos_pending_phase_staged_en, Res.string.pos_pending_phase_staged_ar)
    val unresolvedExplanation = posText(Res.string.pos_pending_phase_unresolved_en, Res.string.pos_pending_phase_unresolved_ar)
    val recordedExplanation = posText(Res.string.pos_pending_phase_recorded_en, Res.string.pos_pending_phase_recorded_ar)
    val rejectedExplanation = posText(Res.string.pos_pending_phase_rejected_en, Res.string.pos_pending_phase_rejected_ar)
    val moreItemsNote = if (state.hasMoreWorkflowItems) {
        posText(Res.string.pos_pending_more_items_note_en, Res.string.pos_pending_more_items_note_ar)
    } else {
        null
    }
    val distinctAreas = remember(state.items) {
        state.items.map { it.originArea }.distinct()
    }
    val areaLabelPairs = distinctAreas.map { it to areaTitle(it) }
    val areaLabels = remember(areaLabelPairs) {
        areaLabelPairs.toMap()
    }

    val uiItems = remember(
        state.items,
        state.busyItemId,
        language,
        confirmLabel,
        submitLabel,
        checkLabel,
        openScreenLabel,
        approvalNote,
        physicalNote,
        stagedExplanation,
        unresolvedExplanation,
        recordedExplanation,
        rejectedExplanation,
        areaLabels,
    ) {
        state.items.map { item ->
            val status = when {
                item.phase == GlobalPendingPhase.RECORDED_UNACKNOWLEDGED -> PosPendingItemStatus.NEEDS_CONFIRMATION
                item.phase == GlobalPendingPhase.DISPATCH_UNRESOLVED -> PosPendingItemStatus.UNCERTAIN
                item.isPhysicalAction -> PosPendingItemStatus.PHYSICAL_RECOVERY
                item.requiresApproval -> PosPendingItemStatus.NEEDS_APPROVAL
                else -> PosPendingItemStatus.READY_TO_SUBMIT
            }
            val summaryLine = item.summary.take(3).joinToString(" · ") { entry ->
                "${language.text(entry.label)}: ${language.text(entry.value)}"
            }
            val explanation = when {
                item.requiresApproval -> approvalNote
                item.isPhysicalAction -> physicalNote
                summaryLine.isNotEmpty() -> summaryLine
                item.phase == GlobalPendingPhase.STAGED -> stagedExplanation
                item.phase == GlobalPendingPhase.DISPATCH_UNRESOLVED -> unresolvedExplanation
                item.recordedDecision == LocalRecordedDecision.REJECTED -> rejectedExplanation
                else -> recordedExplanation
            }
            val hasOneClickAction = item.canOneClickConfirm || item.canOneClickSubmit || item.canCheckStatus
            val primaryLabel = when {
                item.canOneClickConfirm -> confirmLabel
                item.canOneClickSubmit -> submitLabel
                item.canCheckStatus -> checkLabel
                else -> openScreenLabel
            }
            val kind = when {
                item.isPhysicalAction -> PosPendingItemKind.PHYSICAL_EVIDENCE
                item.queue != GlobalPendingQueue.WORKFLOW -> PosPendingItemKind.STAFF
                item.originArea == AppArea.CASHIER -> PosPendingItemKind.SALE_CHECKOUT
                item.originArea == AppArea.ORDERS -> PosPendingItemKind.ORDER_ACTION
                item.originArea == AppArea.DRAWER -> PosPendingItemKind.CASH_DRAWER
                item.originArea == AppArea.STOCK -> PosPendingItemKind.INVENTORY
                item.originArea == AppArea.CATALOG -> PosPendingItemKind.CATALOG
                item.originArea == AppArea.SETUP -> PosPendingItemKind.SETTINGS
                item.action == LocalAction.SALE_FINALIZE -> PosPendingItemKind.FISCAL_OR_RECEIPT
                else -> PosPendingItemKind.OTHER
            }
            PosPendingItemUi(
                id = item.id,
                title = language.text(item.label),
                areaLabel = areaLabels[item.originArea].orEmpty(),
                explanation = explanation,
                kind = kind,
                status = status,
                primaryActionLabel = primaryLabel,
                operationId = item.operationId?.value ?: item.requestId?.value,
                busy = state.busyItemId != null,
                showOpenScreenAction = hasOneClickAction,
            )
        }
    }

    PosGlobalPendingOperationsDrawer(
        visible = true,
        items = uiItems,
        onDismissRequest = onDismiss,
        onRefresh = onRefresh,
        onPrimaryAction = { uiItem ->
            val item = itemsById[uiItem.id] ?: return@PosGlobalPendingOperationsDrawer
            when {
                item.canOneClickConfirm -> onConfirmAndClear(item)
                item.canOneClickSubmit -> onSubmitAndClear(item)
                item.canCheckStatus -> onCheckStatus(item)
                else -> onOpenOrigin(item)
            }
        },
        onOpenScreen = { uiItem ->
            val item = itemsById[uiItem.id] ?: return@PosGlobalPendingOperationsDrawer
            onOpenOrigin(item)
        },
        refreshing = state.loading || state.busyItemId != null,
        feedback = state.feedback?.let { language.text(it) },
        feedbackError = state.feedbackError,
        footerNote = moreItemsNote,
    )
}
