package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalCashUiQuery
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ukkera.pos.app.resources.*

private val CASH_ID_LOOKUP_SECTIONS = setOf(
    LocalCashSection.OWN_SESSION,
    LocalCashSection.TRANSFER,
    LocalCashSection.SAFE_BALANCE,
)

private val CASH_COUNTS_TOGGLE_SECTIONS = setOf(
    LocalCashSection.MY_CASH,
    LocalCashSection.OWN_SESSION,
    LocalCashSection.CLOSED_REVIEW,
)

private val CASH_SESSION_ACTION_SECTIONS = setOf(
    LocalCashSection.MY_CASH,
    LocalCashSection.OWN_SESSION,
)

private enum class DrawerNoSaleReason(val auditLabel: String) {
    MAKING_CHANGE("Making change"),
    CASH_DROP("Cash drop"),
    COUNT_CHECK("Count check"),
    OTHER("Other"),
}

/** Read controls stay under the entry controller's actor, pending-result and leave guards. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCashControls(
    query: LocalCashUiQuery,
    enabled: Boolean,
    select: (LocalCashUiQuery) -> Unit,
    destinations: () -> Unit,
    peripherals: LocalPeripheralHardwareGateway? = null,
    canKickDrawer: Boolean = false,
    verifySessionCurrent: () -> Boolean = { true },
    compact: Boolean = false,
    showSections: Boolean = true,
    canViewClosedReview: Boolean = true,
    canViewSafeAndTransfers: Boolean = true,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var kicking by remember { mutableStateOf(false) }
    var drawerFeedback by remember { mutableStateOf<LocalReceiptDispatchStatus?>(null) }
    var drawerReasonDialogOpen by remember { mutableStateOf(false) }
    var selectedDrawerReason by remember { mutableStateOf(DrawerNoSaleReason.MAKING_CHANGE) }
    var safesTabSelected by remember(query.section) { mutableStateOf(false) }

    val showCountsToggle = query.section in CASH_COUNTS_TOGGLE_SECTIONS
    val showSessionActions = !query.showCounts && query.section in CASH_SESSION_ACTION_SECTIONS

    fun triggerDrawerKick(gateway: LocalPeripheralHardwareGateway, reason: DrawerNoSaleReason) {
        if (kicking) return
        if (!verifySessionCurrent()) {
            drawerFeedback = LocalReceiptDispatchStatus.HardwareFault(
                posLocalText(
                    Res.string.pos_workflow_active_cash_session_could_not_be_ver_en,
                    Res.string.pos_workflow_active_cash_session_could_not_be_ver_ar,
                ),
            )
            return
        }
        kicking = true
        scope.launch {
            try {
                val status = withContext(Dispatchers.Default) {
                    LocalSaleReceiptPrinter.dispatchDrawerKick(
                        gateway = gateway,
                        purpose = "Operator cash-drawer open (${reason.auditLabel})",
                    )
                }
                drawerFeedback = status
            } finally {
                kicking = false
            }
        }
    }

    if (drawerReasonDialogOpen && peripherals != null) {
        AlertDialog(
            onDismissRequest = { drawerReasonDialogOpen = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    posText(Res.string.pos_w12_b2_drawer_open_reason_title_en, Res.string.pos_w12_b2_drawer_open_reason_title_ar),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        posText(Res.string.pos_w12_b2_drawer_open_reason_sub_en, Res.string.pos_w12_b2_drawer_open_reason_sub_ar),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DrawerNoSaleReason.entries.forEach { reason ->
                            val label = when (reason) {
                                DrawerNoSaleReason.MAKING_CHANGE -> posText(Res.string.pos_w12_b2_drawer_reason_change_en, Res.string.pos_w12_b2_drawer_reason_change_ar)
                                DrawerNoSaleReason.CASH_DROP -> posText(Res.string.pos_w12_b2_drawer_reason_drop_en, Res.string.pos_w12_b2_drawer_reason_drop_ar)
                                DrawerNoSaleReason.COUNT_CHECK -> posText(Res.string.pos_w12_b2_drawer_reason_count_en, Res.string.pos_w12_b2_drawer_reason_count_ar)
                                DrawerNoSaleReason.OTHER -> posText(Res.string.pos_w12_b2_drawer_reason_other_en, Res.string.pos_w12_b2_drawer_reason_other_ar)
                            }
                            PosChip(
                                selected = selectedDrawerReason == reason,
                                enabled = enabled && !kicking,
                                onClick = { selectedDrawerReason = reason },
                                label = label,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        drawerReasonDialogOpen = false
                        triggerDrawerKick(peripherals, selectedDrawerReason)
                    },
                    enabled = enabled && !kicking,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryEmerald,
                        contentColor = LocalUkkeraTokens.current.brand.actionOn,
                    ),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_w12_b2_drawer_open_now_en, Res.string.pos_w12_b2_drawer_open_now_ar))
                }
            },
            dismissButton = {
                TextButton(onClick = { drawerReasonDialogOpen = false }, modifier = Modifier.touchTarget()) {
                    Text(copy(Copy.CLOSE), color = Muted)
                }
            },
        )
    }

    val primaryTabs = buildList {
        add(
            PosTabItem(
                id = "my_cash",
                label = posText(Res.string.pos_workflow_my_cash_en, Res.string.pos_workflow_my_cash_ar),
                glyph = Glyph.WALLET,
            ),
        )
        if (canViewClosedReview) {
            add(
                PosTabItem(
                    id = "closed_review",
                    label = posText(Res.string.pos_workflow_closed_review_en, Res.string.pos_workflow_closed_review_ar),
                    glyph = Glyph.CHECK_CIRCLE,
                ),
            )
        }
        if (canViewSafeAndTransfers) {
            add(
                PosTabItem(
                    id = "safes_transfers",
                    label = posText(Res.string.pos_w12_b2_cash_safes_transfers_en, Res.string.pos_w12_b2_cash_safes_transfers_ar),
                    glyph = Glyph.LOCK,
                ),
            )
        }
    }
    val selectedTabId = when {
        safesTabSelected && canViewSafeAndTransfers -> "safes_transfers"
        query.section == LocalCashSection.CLOSED_REVIEW && canViewClosedReview -> "closed_review"
        else -> "my_cash"
    }
    val selectedTabIndex = primaryTabs.indexOfFirst { it.id == selectedTabId }.coerceAtLeast(0)

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
        if (showSections && primaryTabs.size > 1) {
            PosTabBar(
                tabs = primaryTabs,
                selectedIndex = selectedTabIndex,
                onSelect = { idx ->
                    if (!enabled) return@PosTabBar
                    when (primaryTabs.getOrNull(idx)?.id) {
                        "my_cash" -> {
                            safesTabSelected = false
                            select(query.copy(section = LocalCashSection.MY_CASH, showCounts = false))
                        }
                        "closed_review" -> {
                            safesTabSelected = false
                            select(query.copy(section = LocalCashSection.CLOSED_REVIEW, showCounts = false))
                        }
                        "safes_transfers" -> {
                            safesTabSelected = true
                            destinations()
                        }
                    }
                },
                scrollable = compact && primaryTabs.size > 2,
            )
        }

        // Secondary shift actions & distinct No-Sale cash drawer trigger
        val hasSecondaryControls = showCountsToggle ||
            (showSessionActions && (canViewSafeAndTransfers || (peripherals != null && canKickDrawer)))
        if (hasSecondaryControls) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (showCountsToggle) {
                    PosChip(
                        selected = query.showCounts,
                        enabled = enabled,
                        onClick = { select(query.copy(showCounts = !query.showCounts)) },
                        label = posText(Res.string.pos_workflow_count_history_en, Res.string.pos_workflow_count_history_ar),
                    )
                }
                if (showSessionActions && canViewSafeAndTransfers) {
                    PosChip(
                        selected = query.closeToSafe,
                        enabled = enabled,
                        onClick = { select(query.copy(closeToSafe = !query.closeToSafe)) },
                        label = posText(Res.string.pos_workflow_close_to_safe_en, Res.string.pos_workflow_close_to_safe_ar),
                    )
                }
                if (showSessionActions && peripherals != null && canKickDrawer) {
                    OutlinedButton(
                        onClick = { drawerReasonDialogOpen = true },
                        enabled = enabled && !kicking,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, InputOutline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(Glyph.WALLET, tint = Muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(posText(Res.string.pos_workflow_open_cash_drawer_no_sale_en, Res.string.pos_workflow_open_cash_drawer_no_sale_ar))
                    }
                }
            }
        }

        // Raw ID lookup sections tucked cleanly inside a collapsed disclosure (OFF by default)
        if (showSections) {
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b2_cash_support_id_lookup_en, Res.string.pos_w12_b2_cash_support_id_lookup_ar),
                subtitle = posText(Res.string.pos_w12_b2_cash_support_id_lookup_sub_en, Res.string.pos_w12_b2_cash_support_id_lookup_sub_ar),
                initiallyExpanded = query.section in CASH_ID_LOOKUP_SECTIONS,
                tag = "cash-support-id-lookup-disclosure",
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
                ) {
                    buildList {
                        add(LocalCashSection.OWN_SESSION to posLocalText(Res.string.pos_workflow_my_session_by_id_en, Res.string.pos_workflow_my_session_by_id_ar))
                        if (canViewSafeAndTransfers) {
                            add(LocalCashSection.TRANSFER to posLocalText(Res.string.pos_workflow_transfer_by_id_en, Res.string.pos_workflow_transfer_by_id_ar))
                            add(LocalCashSection.SAFE_BALANCE to posLocalText(Res.string.pos_workflow_my_safe_by_id_en, Res.string.pos_workflow_my_safe_by_id_ar))
                        }
                    }.forEach { (section, label) ->
                        PosChip(
                            selected = query.section == section,
                            enabled = enabled,
                            onClick = {
                                safesTabSelected = false
                                select(query.copy(section = section, showCounts = false))
                            },
                            label = language.text(label),
                        )
                    }
                }
            }
        }

        drawerFeedback?.let { fb ->
            Notice(language.text(fb.message), caution = fb.caution, code = "POS-CSH-001", screen = "cash.controls")
        }

        val helperCaption = when {
            query.showCounts -> posLocalText(Res.string.pos_workflow_read_only_original_counts_and_reason_en, Res.string.pos_workflow_read_only_original_counts_and_reason_ar)
            query.section == LocalCashSection.OWN_SESSION -> posLocalText(Res.string.pos_workflow_enter_a_cash_session_id_in_the_searc_en, Res.string.pos_workflow_enter_a_cash_session_id_in_the_searc_ar)
            query.section == LocalCashSection.CLOSED_REVIEW -> posLocalText(Res.string.pos_workflow_enter_a_submitted_session_id_to_revi_en, Res.string.pos_workflow_enter_a_submitted_session_id_to_revi_ar)
            query.section == LocalCashSection.TRANSFER -> posLocalText(Res.string.pos_workflow_enter_a_transfer_id_to_inspect_sende_en, Res.string.pos_workflow_enter_a_transfer_id_to_inspect_sende_ar)
            query.section == LocalCashSection.SAFE_BALANCE -> posLocalText(Res.string.pos_workflow_enter_a_safe_id_to_inspect_your_own_en, Res.string.pos_workflow_enter_a_safe_id_to_inspect_your_own_ar)
            else -> null
        }
        helperCaption?.let {
            Text(text = language.text(it), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}
