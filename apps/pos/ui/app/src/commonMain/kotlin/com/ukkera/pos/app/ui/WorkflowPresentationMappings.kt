package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.connectivityReadProblems
import com.ukkera.pos.app.foodUnavailableReason
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.invoiceUiAction
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds

/** Areas are presentation grouping, never a replacement for the service's per-action policy. */
internal fun localWorkflows(
    area: AppArea,
    workspaceMode: LocalSessionWorkspaceMode = LocalSessionWorkspaceMode.POLICY_FILTERED,
    allowedWorkflows: Set<LocalWorkflow>? = null,
): List<LocalWorkflow> =
    if (workspaceMode == LocalSessionWorkspaceMode.SUPPLIER_ONLY || workspaceMode.invoiceUiAction() != null) {
        if (area == AppArea.PURCHASING) listOf(LocalWorkflow.PURCHASING) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.WAREHOUSE_ONLY) {
        if (area == AppArea.SETUP) listOf(LocalWorkflow.SETUP) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.REPORTS_ONLY) {
        if (area == AppArea.REPORTS) listOf(LocalWorkflow.REPORTS) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY) {
        if (area == AppArea.STOCK) listOf(LocalWorkflow.INVENTORY) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.KITCHEN_ONLY) {
        if (area == AppArea.ORDERS) listOf(LocalWorkflow.KITCHEN) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY ||
        workspaceMode == LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY ||
        workspaceMode == LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY) {
        if (area == AppArea.ORDERS) listOf(LocalWorkflow.FOOD) else emptyList()
    } else if (workspaceMode == LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY) {
        when (area) {
            AppArea.CASHIER -> listOf(LocalWorkflow.CHECKOUT)
            AppArea.ORDERS -> listOf(LocalWorkflow.ORDERS, LocalWorkflow.RETURNS)
            else -> emptyList()
        }
    } else if (workspaceMode == LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY ||
        workspaceMode == LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY) {
        when (area) {
            AppArea.CASHIER -> listOf(LocalWorkflow.CHECKOUT)
            AppArea.ORDERS -> listOf(LocalWorkflow.ORDERS)
            else -> emptyList()
        }
    } else {
        val base = when (area) {
            AppArea.CASHIER -> listOf(LocalWorkflow.CHECKOUT)
            AppArea.ORDERS -> listOf(LocalWorkflow.ORDERS, LocalWorkflow.RETURNS, LocalWorkflow.FOOD, LocalWorkflow.KITCHEN, LocalWorkflow.FULFILLMENT, LocalWorkflow.EXCEPTIONS)
            AppArea.DRAWER -> listOf(LocalWorkflow.CASH)
            AppArea.STOCK -> listOf(LocalWorkflow.INVENTORY, LocalWorkflow.RECEIVING)
            AppArea.CATALOG -> listOf(LocalWorkflow.CATALOG)
            AppArea.PURCHASING -> listOf(LocalWorkflow.PURCHASING, LocalWorkflow.RECEIVING)
            AppArea.REPORTS -> listOf(LocalWorkflow.REPORTS)
            AppArea.PEOPLE -> listOf(LocalWorkflow.PEOPLE)
            AppArea.DEVICES -> listOf(LocalWorkflow.DEVICES)
            else -> listOf(LocalWorkflow.SETUP)
        }
        if (allowedWorkflows == null) base else base.filter { it in allowedWorkflows }
    }

@Composable
internal fun localProblem(problem: LocalServiceProblem): String {
    val base = when (problem) {
        LocalServiceProblem.NOT_CONFIGURED -> copy(Copy.LOCAL_NOT_CONFIGURED)
        LocalServiceProblem.NOT_IMPLEMENTED -> copy(Copy.LOCAL_NOT_IMPLEMENTED)
        LocalServiceProblem.DENIED -> copy(Copy.LOCAL_DENIED)
        LocalServiceProblem.SESSION_ENDED -> copy(Copy.LOCAL_SESSION_ENDED)
        LocalServiceProblem.UNAVAILABLE -> copy(Copy.LOCAL_UNAVAILABLE)
        LocalServiceProblem.STORAGE_UNCERTAIN -> copy(Copy.LOCAL_STORAGE_UNCERTAIN)
        LocalServiceProblem.INVALID_INPUT -> copy(Copy.LOCAL_INVALID_INPUT)
        LocalServiceProblem.RETRY_LATER -> copy(Copy.LOCAL_RETRY_LATER)
        LocalServiceProblem.RETURN_CAPACITY_REQUIRED -> posText(Res.string.pos_workflow_the_complete_return_record_does_not_en, Res.string.pos_workflow_the_complete_return_record_does_not_ar)
        LocalServiceProblem.RETURN_RESTART_REQUIRED -> posText(Res.string.pos_workflow_the_return_history_or_entitlement_ch_en, Res.string.pos_workflow_the_return_history_or_entitlement_ch_ar)
        LocalServiceProblem.PURCHASING_CAPACITY_REQUIRED -> posText(Res.string.pos_workflow_the_complete_purchasing_history_does_en, Res.string.pos_workflow_the_complete_purchasing_history_does_ar)
        LocalServiceProblem.PURCHASING_MATCH_SOURCE_UNAVAILABLE -> posText(Res.string.pos_workflow_the_invoice_match_source_is_unavaila_en, Res.string.pos_workflow_the_invoice_match_source_is_unavaila_ar)
        LocalServiceProblem.FOOD_TARGET_UNAVAILABLE, LocalServiceProblem.FOOD_CAPACITY_REQUIRED,
        LocalServiceProblem.FOOD_NOT_PRECOLLECTION, LocalServiceProblem.FOOD_PAYMENT_UNRESOLVED -> LocalAppLanguage.current.text(foodUnavailableText(checkNotNull(foodUnavailableReason(problem))))
        LocalServiceProblem.REPORT_RESTART_REQUIRED -> posText(Res.string.pos_workflow_the_branch_read_revision_changed_thi_en, Res.string.pos_workflow_the_branch_read_revision_changed_thi_ar)
        LocalServiceProblem.CASH_RESTART_REQUIRED -> posText(Res.string.pos_workflow_the_cash_session_revision_changed_re_en, Res.string.pos_workflow_the_cash_session_revision_changed_re_ar)
        LocalServiceProblem.READ_RESTART_REQUIRED -> posText(Res.string.pos_workflow_the_shared_data_changed_the_view_is_en, Res.string.pos_workflow_the_shared_data_changed_the_view_is_ar)
        LocalServiceProblem.READ_CAPACITY_REQUIRED -> posText(Res.string.pos_workflow_the_complete_view_exceeds_the_suppor_en, Res.string.pos_workflow_the_complete_view_exceeds_the_suppor_ar)
    }
    return PosUiNoticeCodes.format(base, PosUiNoticeCodes.codeFor(problem, remoteMasterClient = false))
}

internal fun isRemoteReadDisconnectCopy(problem: LocalServiceProblem, remoteMasterClient: Boolean): Boolean =
    remoteMasterClient && (problem == LocalServiceProblem.STORAGE_UNCERTAIN || problem == LocalServiceProblem.UNAVAILABLE)

internal fun localReadProblemCopy(problem: LocalServiceProblem, remoteMasterClient: Boolean): Copy? = when {
    isRemoteReadDisconnectCopy(problem, remoteMasterClient) -> Copy.REMOTE_READ_DISCONNECTED
    problem == LocalServiceProblem.NOT_CONFIGURED -> Copy.LOCAL_NOT_CONFIGURED
    problem == LocalServiceProblem.NOT_IMPLEMENTED -> Copy.LOCAL_NOT_IMPLEMENTED
    problem == LocalServiceProblem.DENIED -> Copy.LOCAL_DENIED
    problem == LocalServiceProblem.SESSION_ENDED -> Copy.LOCAL_SESSION_ENDED
    problem == LocalServiceProblem.UNAVAILABLE -> Copy.LOCAL_UNAVAILABLE
    problem == LocalServiceProblem.STORAGE_UNCERTAIN -> Copy.LOCAL_STORAGE_UNCERTAIN
    problem == LocalServiceProblem.INVALID_INPUT -> Copy.LOCAL_INVALID_INPUT
    problem == LocalServiceProblem.RETRY_LATER -> Copy.LOCAL_RETRY_LATER
    else -> null
}

/**
 * Read-only query failure copy. For a remote LAN client, [LocalServiceProblem.STORAGE_UNCERTAIN]
 * on a read-only query renders LAN-disconnect guidance rather than local-storage recovery wording.
 * Write, pending, unresolved, acknowledgement, authentication, and physical-custody paths MUST
 * continue calling [localProblem] directly.
 */
@Composable
internal fun localReadProblem(problem: LocalServiceProblem, remoteMasterClient: Boolean): String =
    if (isRemoteReadDisconnectCopy(problem, remoteMasterClient)) {
        PosUiNoticeCodes.format(
            copy(Copy.REMOTE_READ_DISCONNECTED),
            PosUiNoticeCodes.codeFor(problem, remoteMasterClient = true),
        )
    } else {
        localProblem(problem)
    }

internal fun workflowLoadingCopy(remoteMasterClient: Boolean): Copy =
    if (remoteMasterClient) Copy.LOADING_REMOTE_MASTER else Copy.LOADING_LOCAL

internal enum class SyncBadgeStatus {
    AUTO_SYNCING,
    RECONNECTING,
    OFFLINE,
}

internal fun syncBadgeStatus(
    readProblem: LocalServiceProblem?,
    sessionProblem: LocalServiceProblem?,
    working: Boolean,
    wasOffline: Boolean = false,
): SyncBadgeStatus {
    val disconnected = readProblem in connectivityReadProblems || sessionProblem != null
    return when {
        disconnected -> if (working) SyncBadgeStatus.RECONNECTING else SyncBadgeStatus.OFFLINE
        wasOffline && working -> SyncBadgeStatus.RECONNECTING
        else -> SyncBadgeStatus.AUTO_SYNCING
    }
}

@Composable
internal fun LiveSyncStatusPill(
    readProblem: LocalServiceProblem?,
    sessionProblem: LocalServiceProblem?,
    working: Boolean,
    onlineText: String,
    onlineInfo: Boolean = false,
    wasOffline: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val anchorModifier = modifier.spotlightAnchor(TrainingAnchorIds.SHELL_LIVE_SYNC_STATUS)
    when (syncBadgeStatus(readProblem, sessionProblem, working, wasOffline = wasOffline)) {
        SyncBadgeStatus.AUTO_SYNCING -> StatusPill(text = onlineText, info = onlineInfo, modifier = anchorModifier)
        SyncBadgeStatus.RECONNECTING -> StatusPill(text = copy(Copy.SYNC_STATUS_RECONNECTING), caution = true, modifier = anchorModifier)
        SyncBadgeStatus.OFFLINE -> StatusPill(text = copy(Copy.SYNC_STATUS_OFFLINE), error = true, modifier = anchorModifier)
    }
}

internal data class SyncMetadataNoticeParts(
    val leadingBody: String?,
    val syncSummary: String,
    val timestamp: String,
    val formattedTimestamp: String = timestamp,
)

private val SYNC_METADATA_SUFFIX_REGEX = Regex(
    "((?:Synced\\s*·\\s*rev\\s+[0-9\u0660-\u0669\u06F0-\u06F9]+|(?:محدّث|محدث|متزامن)\\s*·\\s*(?:المراجعة|مراجعة)\\s*\u2066?[0-9\u0660-\u0669\u06F0-\u06F9]+\u2069?))\\s*·\\s*(\u2066?\\d{4}-\\d{2}-\\d{2}(?:[ Tt]\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d+)?)?(?: UTC|Z|z|[+-]\\d{2}:?\\d{2})?)?\u2069?)\\s*$",
)

private fun normalizeSyncIsoTimestamp(raw: String): String {
    val clean = raw.trim().removePrefix("\u2066").removeSuffix("\u2069").trim()
    return if (clean.endsWith(" UTC", ignoreCase = true)) {
        clean.dropLast(4).trimEnd() + "Z"
    } else {
        clean
    }
}

internal fun splitSyncMetadataNotice(
    rawText: String,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): SyncMetadataNoticeParts? {
    val match = SYNC_METADATA_SUFFIX_REGEX.find(rawText) ?: return null
    val summary = match.groupValues[1].trim().trimEnd('·').trim()
    val rawTime = match.groupValues[2].trim()
    if (summary.isEmpty() || rawTime.isEmpty()) return null
    val cleanTime = rawTime.removePrefix("\u2066").removeSuffix("\u2069")
    val legacyTimestamp = if (language == AppLanguage.ARABIC) "\u2066$cleanTime\u2069" else cleanTime
    val normalizedIso = normalizeSyncIsoTimestamp(cleanTime)
    val localizedTime = formatStoreDateTime(
        isoOrDate = normalizedIso,
        language = language,
        utcOffsetMinutes = utcOffsetMinutes,
    )
    val leading = rawText.substring(0, match.range.first).trim().ifEmpty { null }
    return SyncMetadataNoticeParts(
        leadingBody = leading,
        syncSummary = summary,
        timestamp = legacyTimestamp,
        formattedTimestamp = localizedTime,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SyncMetadataNoticeContent(
    rawText: String,
    language: AppLanguage,
    color: Color = Muted,
    modifier: Modifier = Modifier,
) {
    val parts = splitSyncMetadataNotice(rawText, language)
    if (parts == null) {
        Text(
            isolateIdentifiersInRtl(formatIsoTimestampsInText(rawText, language), language),
            style = MaterialTheme.typography.bodySmall,
            color = color,
            modifier = modifier,
        )
    } else {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            parts.leadingBody?.let { body ->
                Text(
                    isolateIdentifiersInRtl(formatIsoTimestampsInText(body, language), language),
                    style = MaterialTheme.typography.bodySmall,
                    color = color,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    parts.syncSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = color,
                    maxLines = 1,
                )
                Text(
                    parts.formattedTimestamp,
                    style = MaterialTheme.typography.bodySmall,
                    color = color,
                    maxLines = 1,
                )
            }
        }
    }
}

internal fun localizedProblemText(problem: LocalServiceProblem): LocalText = when (problem) {
    LocalServiceProblem.NOT_CONFIGURED -> posLocalText(Copy.LOCAL_NOT_CONFIGURED.en, Copy.LOCAL_NOT_CONFIGURED.ar)
    LocalServiceProblem.NOT_IMPLEMENTED -> posLocalText(Copy.LOCAL_NOT_IMPLEMENTED.en, Copy.LOCAL_NOT_IMPLEMENTED.ar)
    LocalServiceProblem.DENIED -> posLocalText(Copy.LOCAL_DENIED.en, Copy.LOCAL_DENIED.ar)
    LocalServiceProblem.SESSION_ENDED -> posLocalText(Copy.LOCAL_SESSION_ENDED.en, Copy.LOCAL_SESSION_ENDED.ar)
    LocalServiceProblem.UNAVAILABLE -> posLocalText(Copy.LOCAL_UNAVAILABLE.en, Copy.LOCAL_UNAVAILABLE.ar)
    LocalServiceProblem.STORAGE_UNCERTAIN -> posLocalText(Copy.LOCAL_STORAGE_UNCERTAIN.en, Copy.LOCAL_STORAGE_UNCERTAIN.ar)
    LocalServiceProblem.INVALID_INPUT -> posLocalText(Copy.LOCAL_INVALID_INPUT.en, Copy.LOCAL_INVALID_INPUT.ar)
    LocalServiceProblem.RETRY_LATER -> posLocalText(Copy.LOCAL_RETRY_LATER.en, Copy.LOCAL_RETRY_LATER.ar)
    LocalServiceProblem.RETURN_CAPACITY_REQUIRED -> posLocalText(Res.string.pos_workflow_the_complete_return_record_does_not_en, Res.string.pos_workflow_the_complete_return_record_does_not_ar)
    LocalServiceProblem.RETURN_RESTART_REQUIRED -> posLocalText(Res.string.pos_workflow_the_return_history_or_entitlement_ch_en, Res.string.pos_workflow_the_return_history_or_entitlement_ch_ar)
    LocalServiceProblem.PURCHASING_CAPACITY_REQUIRED -> posLocalText(Res.string.pos_workflow_the_complete_purchasing_history_does_en, Res.string.pos_workflow_the_complete_purchasing_history_does_ar)
    LocalServiceProblem.PURCHASING_MATCH_SOURCE_UNAVAILABLE -> posLocalText(Res.string.pos_workflow_the_invoice_match_source_is_unavaila_en, Res.string.pos_workflow_the_invoice_match_source_is_unavaila_ar)
    LocalServiceProblem.FOOD_TARGET_UNAVAILABLE, LocalServiceProblem.FOOD_CAPACITY_REQUIRED,
    LocalServiceProblem.FOOD_NOT_PRECOLLECTION, LocalServiceProblem.FOOD_PAYMENT_UNRESOLVED -> foodUnavailableText(checkNotNull(foodUnavailableReason(problem)))
    LocalServiceProblem.REPORT_RESTART_REQUIRED -> posLocalText(Res.string.pos_workflow_the_branch_read_revision_changed_thi_en, Res.string.pos_workflow_the_branch_read_revision_changed_thi_ar)
    LocalServiceProblem.CASH_RESTART_REQUIRED -> posLocalText(Res.string.pos_workflow_the_cash_session_revision_changed_re_en, Res.string.pos_workflow_the_cash_session_revision_changed_re_ar)
    LocalServiceProblem.READ_RESTART_REQUIRED -> posLocalText(Res.string.pos_workflow_the_shared_data_changed_the_view_is_en, Res.string.pos_workflow_the_shared_data_changed_the_view_is_ar)
    LocalServiceProblem.READ_CAPACITY_REQUIRED -> posLocalText(Res.string.pos_workflow_the_complete_view_exceeds_the_suppor_en, Res.string.pos_workflow_the_complete_view_exceeds_the_suppor_ar)
}

@Composable
internal fun workflowTitle(workflow: LocalWorkflow): String = when (workflow) {
    LocalWorkflow.CHECKOUT -> copy(Copy.CASHIER)
    LocalWorkflow.ORDERS -> copy(Copy.ORDERS)
    LocalWorkflow.CASH -> copy(Copy.DRAWER)
    LocalWorkflow.CATALOG -> copy(Copy.CATALOG)
    LocalWorkflow.RECEIVING -> copy(Copy.RECEIVING)
    LocalWorkflow.INVENTORY -> copy(Copy.STOCK)
    LocalWorkflow.PURCHASING -> copy(Copy.PURCHASING)
    LocalWorkflow.KITCHEN -> copy(Copy.KITCHEN_WORKFLOW)
    LocalWorkflow.FULFILLMENT -> copy(Copy.FULFILLMENT)
    LocalWorkflow.EXCEPTIONS -> copy(Copy.EXCEPTIONS)
    LocalWorkflow.REPORTS -> copy(Copy.REPORTS)
    LocalWorkflow.PEOPLE -> copy(Copy.PEOPLE)
    LocalWorkflow.DEVICES -> copy(Copy.DEVICES)
    LocalWorkflow.SETUP -> copy(Copy.SETUP)
    LocalWorkflow.FOOD -> foodCopy(FoodCopy.TITLE)
    LocalWorkflow.RETURNS -> posText(Res.string.pos_workflow_returns_refunds_en, Res.string.pos_workflow_returns_refunds_ar)
}

/** Title of the section a pushed stock, purchasing or drawer destination owns; null elsewhere. */
@Composable
internal fun destinationSectionTitle(state: LocalWorkspaceState): String? = when (state.workflow) {
    LocalWorkflow.INVENTORY -> inventorySectionTitle(state.inventorySection)
    LocalWorkflow.PURCHASING -> purchasingSectionTitle(state.purchasingQuery.section)
    LocalWorkflow.CASH -> cashSectionTitle(state.cashQuery.section)
    else -> null
}

@Composable
internal fun inventorySectionTitle(section: LocalInventorySection): String = when (section) {
    LocalInventorySection.QUANTITIES -> posText(Res.string.pos_workflow_quantities_en, Res.string.pos_workflow_quantities_ar)
    LocalInventorySection.COSTS -> posText(Res.string.pos_workflow_costs_en, Res.string.pos_workflow_costs_ar)
    LocalInventorySection.SETUP -> posText(Res.string.pos_workflow_setup_en, Res.string.pos_workflow_setup_ar)
    LocalInventorySection.OPENING -> posText(Res.string.pos_workflow_opening_count_en, Res.string.pos_workflow_opening_count_ar)
}

@Composable
internal fun purchasingSectionTitle(section: LocalPurchasingSection): String = when (section) {
    LocalPurchasingSection.SUPPLIERS -> posText(Res.string.pos_workflow_suppliers_en, Res.string.pos_workflow_suppliers_ar)
    LocalPurchasingSection.RECEIVING_ALLOWANCES -> posText(Res.string.pos_workflow_allowances_en, Res.string.pos_workflow_allowances_ar)
    LocalPurchasingSection.REQUISITIONS -> posText(Res.string.pos_workflow_requisitions_en, Res.string.pos_workflow_requisitions_ar)
    LocalPurchasingSection.ORDERS -> posText(Res.string.pos_workflow_purchase_orders_en, Res.string.pos_workflow_purchase_orders_ar)
    LocalPurchasingSection.INVOICES -> posText(Res.string.pos_workflow_supplier_invoices_en, Res.string.pos_workflow_supplier_invoices_ar)
    LocalPurchasingSection.PAYABLES -> posText(Res.string.pos_workflow_payables_en, Res.string.pos_workflow_payables_ar)
    LocalPurchasingSection.NON_CASH_SETTLEMENTS -> posText(Res.string.pos_workflow_bank_cheques_en, Res.string.pos_workflow_bank_cheques_ar)
    LocalPurchasingSection.ADVANCES -> posText(Res.string.pos_workflow_advances_en, Res.string.pos_workflow_advances_ar)
    LocalPurchasingSection.OPENING_OBLIGATIONS -> posText(Res.string.pos_workflow_opening_debt_en, Res.string.pos_workflow_opening_debt_ar)
    LocalPurchasingSection.SUPPLIER_RETURNS -> posText(Res.string.pos_workflow_supplier_returns_en, Res.string.pos_workflow_supplier_returns_ar)
    LocalPurchasingSection.DOCUMENTS -> posText(Res.string.pos_workflow_original_supplier_documents_en, Res.string.pos_workflow_original_supplier_documents_ar)
}

@Composable
internal fun cashSectionTitle(section: LocalCashSection): String = when (section) {
    LocalCashSection.MY_CASH -> posText(Res.string.pos_workflow_my_cash_en, Res.string.pos_workflow_my_cash_ar)
    LocalCashSection.CLOSED_REVIEW -> posText(Res.string.pos_workflow_closed_review_en, Res.string.pos_workflow_closed_review_ar)
    LocalCashSection.OWN_SESSION -> posText(Res.string.pos_workflow_my_session_by_id_en, Res.string.pos_workflow_my_session_by_id_ar)
    LocalCashSection.TRANSFER -> posText(Res.string.pos_workflow_transfer_by_id_en, Res.string.pos_workflow_transfer_by_id_ar)
    LocalCashSection.SAFE_BALANCE -> posText(Res.string.pos_workflow_my_safe_by_id_en, Res.string.pos_workflow_my_safe_by_id_ar)
}

@Composable
internal fun recordedStatus(decision: LocalRecordedDecision): String = when (decision) {
    LocalRecordedDecision.APPLIED -> copy(Copy.RECORDED_APPLIED)
    LocalRecordedDecision.REJECTED -> copy(Copy.RECORDED_REJECTED)
    LocalRecordedDecision.RECORDED_ONLY -> posText(Res.string.pos_workflow_recorded_review_the_exact_workflow_s_en, Res.string.pos_workflow_recorded_review_the_exact_workflow_s_ar)
}
