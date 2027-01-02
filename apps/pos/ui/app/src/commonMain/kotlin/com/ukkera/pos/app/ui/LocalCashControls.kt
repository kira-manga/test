package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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

internal enum class DrawerNoSaleReason(val auditLabel: String) {
    MAKING_CHANGE("Making change"),
    CASH_DROP("Cash drop"),
    COUNT_CHECK("Count check"),
    OTHER("Other"),
}

/** Focused 1-screen modal for opening the physical cash drawer without a sale. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DrawerOpenReasonModal(
    visible: Boolean,
    enabled: Boolean,
    busy: Boolean,
    selectedReason: DrawerNoSaleReason,
    onSelectReason: (DrawerNoSaleReason) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    PosModalSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = posText(
            Res.string.pos_w12_b2_drawer_open_reason_title_en,
            Res.string.pos_w12_b2_drawer_open_reason_title_ar,
        ),
        subtitle = posText(
            Res.string.pos_w12_b2_drawer_open_reason_sub_en,
            Res.string.pos_w12_b2_drawer_open_reason_sub_ar,
        ),
        maxDialogWidth = 480.dp,
        footer = {
            TextButton(onClick = onDismiss, modifier = Modifier.touchTarget()) {
                Text(copy(Copy.CLOSE), color = Muted)
            }
            PosPrimaryButton(
                text = posText(
                    Res.string.pos_w12_b2_drawer_open_now_en,
                    Res.string.pos_w12_b2_drawer_open_now_ar,
                ),
                glyph = Glyph.WALLET,
                enabled = enabled && !busy,
                onClick = onConfirm,
            )
        },
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DrawerNoSaleReason.entries.forEach { reason ->
                val label = when (reason) {
                    DrawerNoSaleReason.MAKING_CHANGE -> posText(
                        Res.string.pos_w12_b2_drawer_reason_change_en,
                        Res.string.pos_w12_b2_drawer_reason_change_ar,
                    )
                    DrawerNoSaleReason.CASH_DROP -> posText(
                        Res.string.pos_w12_b2_drawer_reason_drop_en,
                        Res.string.pos_w12_b2_drawer_reason_drop_ar,
                    )
                    DrawerNoSaleReason.COUNT_CHECK -> posText(
                        Res.string.pos_w12_b2_drawer_reason_count_en,
                        Res.string.pos_w12_b2_drawer_reason_count_ar,
                    )
                    DrawerNoSaleReason.OTHER -> posText(
                        Res.string.pos_w12_b2_drawer_reason_other_en,
                        Res.string.pos_w12_b2_drawer_reason_other_ar,
                    )
                }
                PosChip(
                    selected = selectedReason == reason,
                    enabled = enabled && !busy,
                    onClick = { onSelectReason(reason) },
                    label = label,
                )
            }
        }
    }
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
    val tokens = LocalUkkeraTokens.current
    val scope = rememberCoroutineScope()
    var kicking by remember { mutableStateOf(false) }
    var drawerFeedback by remember { mutableStateOf<LocalReceiptDispatchStatus?>(null) }
    var drawerReasonDialogOpen by remember { mutableStateOf(false) }
    var selectedDrawerReason by remember { mutableStateOf(DrawerNoSaleReason.MAKING_CHANGE) }
    var safesTabSelected by remember(query.section) { mutableStateOf(false) }
    var shiftOptionsExpanded by remember(query.section, query.showCounts, query.closeToSafe) { mutableStateOf(false) }

    val showCountsToggle = query.section in CASH_COUNTS_TOGGLE_SECTIONS
    val showSessionActions = !query.showCounts && query.section in CASH_SESSION_ACTION_SECTIONS
    val hasShiftMenuActions = showCountsToggle ||
        (showSessionActions && (canViewSafeAndTransfers || (peripherals != null && canKickDrawer)))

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

    if (peripherals != null) {
        DrawerOpenReasonModal(
            visible = drawerReasonDialogOpen,
            enabled = enabled,
            busy = kicking,
            selectedReason = selectedDrawerReason,
            onSelectReason = { selectedDrawerReason = it },
            onConfirm = {
                drawerReasonDialogOpen = false
                triggerDrawerKick(peripherals, selectedDrawerReason)
            },
            onDismiss = { drawerReasonDialogOpen = false },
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

    val shiftOptionsMenuButton: @Composable () -> Unit = {
        if (hasShiftMenuActions) {
            Box {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w18_cash_shift_options_en, Res.string.pos_w18_cash_shift_options_ar),
                    onClick = { shiftOptionsExpanded = true },
                    enabled = enabled,
                    glyph = Glyph.CHEVRON_DOWN,
                )
                DropdownMenu(
                    expanded = shiftOptionsExpanded,
                    onDismissRequest = { shiftOptionsExpanded = false },
                ) {
                    if (showCountsToggle) {
                        DropdownMenuItem(
                            text = {
                                Text(posText(Res.string.pos_workflow_count_history_en, Res.string.pos_workflow_count_history_ar))
                            },
                            trailingIcon = if (query.showCounts) ({
                                PosIcon(Glyph.CHECK, tint = tokens.brand.action, size = 16.dp)
                            }) else null,
                            enabled = enabled,
                            onClick = {
                                shiftOptionsExpanded = false
                                select(query.copy(showCounts = !query.showCounts))
                            },
                        )
                    }
                    if (showSessionActions && canViewSafeAndTransfers) {
                        DropdownMenuItem(
                            text = {
                                Text(posText(Res.string.pos_workflow_close_to_safe_en, Res.string.pos_workflow_close_to_safe_ar))
                            },
                            trailingIcon = if (query.closeToSafe) ({
                                PosIcon(Glyph.CHECK, tint = tokens.brand.action, size = 16.dp)
                            }) else null,
                            enabled = enabled,
                            onClick = {
                                shiftOptionsExpanded = false
                                select(query.copy(closeToSafe = !query.closeToSafe))
                            },
                        )
                    }
                    if (showSessionActions && peripherals != null && canKickDrawer) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    posText(
                                        Res.string.pos_workflow_open_cash_drawer_no_sale_en,
                                        Res.string.pos_workflow_open_cash_drawer_no_sale_ar,
                                    ),
                                )
                            },
                            leadingIcon = {
                                PosIcon(Glyph.WALLET, tint = tokens.text.secondary, size = 16.dp)
                            },
                            enabled = enabled && !kicking,
                            onClick = {
                                shiftOptionsExpanded = false
                                drawerReasonDialogOpen = true
                            },
                        )
                    }
                }
            }
        }
    }

    val supportLookupInfoButton: @Composable () -> Unit = {
        PosInfoDetailsButton(
            title = posText(Res.string.pos_w18_drawer_controls_support_lookup_title_en, Res.string.pos_w18_drawer_controls_support_lookup_title_ar),
            subtitle = posText(Res.string.pos_w18_drawer_controls_support_lookup_sub_en, Res.string.pos_w18_drawer_controls_support_lookup_sub_ar),
            entries = emptyList(),
            closeLabel = copy(Copy.CLOSE),
            copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
            copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
            testTag = "cash-support-id-lookup-btn",
            extraContent = {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
        if (showSections && primaryTabs.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                    modifier = Modifier.weight(1f),
                )
                shiftOptionsMenuButton()
                supportLookupInfoButton()
            }
        } else if (hasShiftMenuActions || showSections) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                shiftOptionsMenuButton()
                if (showSections) {
                    supportLookupInfoButton()
                }
            }
        }

        if (query.showCounts || (showSessionActions && canViewSafeAndTransfers && query.closeToSafe)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (query.showCounts) {
                    StatusPill(
                        text = posText(Res.string.pos_workflow_count_history_en, Res.string.pos_workflow_count_history_ar),
                        info = true,
                    )
                    TextButton(
                        onClick = { select(query.copy(showCounts = false)) },
                        enabled = enabled,
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(posText(Res.string.pos_w18_cash_back_to_shift_en, Res.string.pos_w18_cash_back_to_shift_ar))
                    }
                } else if (showSessionActions && canViewSafeAndTransfers && query.closeToSafe) {
                    StatusPill(
                        text = posText(Res.string.pos_w18_cash_close_to_safe_active_en, Res.string.pos_w18_cash_close_to_safe_active_ar),
                        info = true,
                    )
                }
            }
        }

        drawerFeedback?.let { fb ->
            val rawMessage = language.text(fb.message)
            val fallbackMessage = posText(
                Res.string.pos_workflow_open_cash_drawer_no_sale_en,
                Res.string.pos_workflow_open_cash_drawer_no_sale_ar,
            )
            val cleanMessage = sanitizeDisplayTitle(rawMessage, fallbackMessage)
            val hasTechnicalId = containsRawTechnicalId(rawMessage)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Notice(
                    cleanMessage,
                    caution = fb.caution,
                    code = "POS-CSH-001",
                    screen = "cash.controls",
                    modifier = Modifier.weight(1f),
                )
                if (hasTechnicalId) {
                    PosInfoDetailsButton(
                        title = posText(Res.string.pos_w18_drawer_tech_details_drawer_title_en, Res.string.pos_w18_drawer_tech_details_drawer_title_ar),
                        entries = listOf(
                            PosTechnicalDetailEntry(
                                label = posText(Res.string.pos_w18_drawer_tech_record_id_en, Res.string.pos_w18_drawer_tech_record_id_ar),
                                value = rawMessage,
                            ),
                        ),
                        closeLabel = copy(Copy.CLOSE),
                        copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                        copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                        testTag = "cash-controls-feedback-info-btn",
                    )
                }
            }
        }

        val helperCaption = when {
            query.showCounts -> posLocalText(Res.string.pos_workflow_read_only_original_counts_and_reason_en, Res.string.pos_workflow_read_only_original_counts_and_reason_ar)
            query.section in CASH_ID_LOOKUP_SECTIONS -> when (query.section) {
                LocalCashSection.OWN_SESSION -> posLocalText(Res.string.pos_workflow_enter_a_cash_session_id_in_the_searc_en, Res.string.pos_workflow_enter_a_cash_session_id_in_the_searc_ar)
                LocalCashSection.TRANSFER -> posLocalText(Res.string.pos_workflow_enter_a_transfer_id_to_inspect_sende_en, Res.string.pos_workflow_enter_a_transfer_id_to_inspect_sende_ar)
                LocalCashSection.SAFE_BALANCE -> posLocalText(Res.string.pos_workflow_enter_a_safe_id_to_inspect_your_own_en, Res.string.pos_workflow_enter_a_safe_id_to_inspect_your_own_ar)
                else -> null
            }
            else -> null
        }
        helperCaption?.let {
            val rawCaption = language.text(it)
            Text(
                text = sanitizeDisplayTitle(rawCaption, rawCaption),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
    }
}
