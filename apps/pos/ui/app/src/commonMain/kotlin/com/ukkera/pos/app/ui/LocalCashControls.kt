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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ukkera.pos.app.resources.*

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
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var kicking by remember { mutableStateOf(false) }
    var drawerFeedback by remember { mutableStateOf<LocalReceiptDispatchStatus?>(null) }

    val idLookupSections = setOf(
        LocalCashSection.OWN_SESSION,
        LocalCashSection.TRANSFER,
        LocalCashSection.SAFE_BALANCE,
    )
    var showIdLookups by remember(query.section) { mutableStateOf(query.section in idLookupSections) }
    var showCompactControls by remember(query.section) { mutableStateOf(false) }

    val showCountsToggle = query.section in setOf(
        LocalCashSection.MY_CASH,
        LocalCashSection.OWN_SESSION,
        LocalCashSection.CLOSED_REVIEW,
    )
    val showSessionActions = !query.showCounts && query.section in setOf(
        LocalCashSection.MY_CASH,
        LocalCashSection.OWN_SESSION,
    )
    val activeSectionLabel = when (query.section) {
        LocalCashSection.MY_CASH -> posLocalText(Res.string.pos_workflow_my_cash_en, Res.string.pos_workflow_my_cash_ar)
        LocalCashSection.CLOSED_REVIEW -> posLocalText(Res.string.pos_workflow_closed_review_en, Res.string.pos_workflow_closed_review_ar)
        LocalCashSection.OWN_SESSION -> posLocalText(Res.string.pos_workflow_my_session_by_id_en, Res.string.pos_workflow_my_session_by_id_ar)
        LocalCashSection.TRANSFER -> posLocalText(Res.string.pos_workflow_transfer_by_id_en, Res.string.pos_workflow_transfer_by_id_ar)
        LocalCashSection.SAFE_BALANCE -> posLocalText(Res.string.pos_workflow_my_safe_by_id_en, Res.string.pos_workflow_my_safe_by_id_ar)
    }
    val drawerKickButton: @Composable (LocalPeripheralHardwareGateway) -> Unit = { gateway ->
        OutlinedButton(
            onClick = {
                if (!kicking) {
                    if (!verifySessionCurrent()) {
                        drawerFeedback = LocalReceiptDispatchStatus.HardwareFault(
                            posLocalText(Res.string.pos_workflow_active_cash_session_could_not_be_ver_en, Res.string.pos_workflow_active_cash_session_could_not_be_ver_ar),
                        )
                    } else {
                        kicking = true
                        scope.launch {
                            try {
                                val status = withContext(Dispatchers.Default) {
                                    LocalSaleReceiptPrinter.dispatchDrawerKick(
                                        gateway = gateway,
                                        purpose = "Operator cash-drawer open (Cash workspace)",
                                    )
                                }
                                drawerFeedback = status
                            } finally {
                                kicking = false
                            }
                        }
                    }
                }
            },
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

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
        if (compact) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!showCompactControls) {
                    PosChip(
                        selected = true,
                        enabled = enabled,
                        onClick = { showCompactControls = true },
                        label = language.text(activeSectionLabel),
                    )
                }
                PosChip(
                    selected = showCompactControls,
                    enabled = enabled,
                    onClick = { showCompactControls = !showCompactControls },
                    label = posText(Res.string.pos_workflow_more_filters_sections_en, Res.string.pos_workflow_more_filters_sections_ar),
                    leadingGlyph = if (showCompactControls) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                )
            }
            if (showSessionActions && peripherals != null && canKickDrawer) {
                drawerKickButton(peripherals)
            }
            if (showCompactControls) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PosChip(
                        selected = query.section == LocalCashSection.MY_CASH,
                        enabled = enabled,
                        onClick = {
                            showCompactControls = false
                            select(query.copy(section = LocalCashSection.MY_CASH, showCounts = false))
                        },
                        label = posText(Res.string.pos_workflow_my_cash_en, Res.string.pos_workflow_my_cash_ar),
                    )
                    PosChip(
                        selected = query.section == LocalCashSection.CLOSED_REVIEW,
                        enabled = enabled,
                        onClick = {
                            showCompactControls = false
                            select(query.copy(section = LocalCashSection.CLOSED_REVIEW, showCounts = false))
                        },
                        label = posText(Res.string.pos_workflow_closed_review_en, Res.string.pos_workflow_closed_review_ar),
                    )
                    if (showCountsToggle) {
                        PosChip(
                            selected = query.showCounts,
                            enabled = enabled,
                            onClick = { select(query.copy(showCounts = !query.showCounts)) },
                            label = posText(Res.string.pos_workflow_count_history_en, Res.string.pos_workflow_count_history_ar),
                        )
                    }
                    if (showSessionActions) {
                        PosChip(
                            selected = query.closeToSafe,
                            enabled = enabled,
                            onClick = { select(query.copy(closeToSafe = !query.closeToSafe)) },
                            label = posText(Res.string.pos_workflow_close_to_safe_en, Res.string.pos_workflow_close_to_safe_ar),
                        )
                        OutlinedButton(
                            onClick = destinations,
                            enabled = enabled,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(posText(Res.string.pos_workflow_safe_destinations_en, Res.string.pos_workflow_safe_destinations_ar))
                        }
                    }
                    PosChip(
                        selected = showIdLookups || query.section in idLookupSections,
                        enabled = enabled,
                        onClick = { showIdLookups = !showIdLookups },
                        label = posText(Res.string.pos_workflow_lookup_by_id_en, Res.string.pos_workflow_lookup_by_id_ar),
                        leadingGlyph = Glyph.SEARCH,
                    )
                }
            }
        } else {
            // Compact wrapped bar: everyday shift views, actions, secondary No-Sale drawer trigger, and ID-lookup toggle.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PosChip(
                    selected = query.section == LocalCashSection.MY_CASH,
                    enabled = enabled,
                    onClick = { select(query.copy(section = LocalCashSection.MY_CASH, showCounts = false)) },
                    label = posText(Res.string.pos_workflow_my_cash_en, Res.string.pos_workflow_my_cash_ar),
                )
                PosChip(
                    selected = query.section == LocalCashSection.CLOSED_REVIEW,
                    enabled = enabled,
                    onClick = { select(query.copy(section = LocalCashSection.CLOSED_REVIEW, showCounts = false)) },
                    label = posText(Res.string.pos_workflow_closed_review_en, Res.string.pos_workflow_closed_review_ar),
                )
                if (showCountsToggle) {
                    PosChip(
                        selected = query.showCounts,
                        enabled = enabled,
                        onClick = { select(query.copy(showCounts = !query.showCounts)) },
                        label = posText(Res.string.pos_workflow_count_history_en, Res.string.pos_workflow_count_history_ar),
                    )
                }
                if (showSessionActions) {
                    PosChip(
                        selected = query.closeToSafe,
                        enabled = enabled,
                        onClick = { select(query.copy(closeToSafe = !query.closeToSafe)) },
                        label = posText(Res.string.pos_workflow_close_to_safe_en, Res.string.pos_workflow_close_to_safe_ar),
                    )
                    OutlinedButton(
                        onClick = destinations,
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(posText(Res.string.pos_workflow_safe_destinations_en, Res.string.pos_workflow_safe_destinations_ar))
                    }
                    if (peripherals != null && canKickDrawer) {
                        drawerKickButton(peripherals)
                    }
                }
                PosChip(
                    selected = showIdLookups || query.section in idLookupSections,
                    enabled = enabled,
                    onClick = { showIdLookups = !showIdLookups },
                    label = posText(Res.string.pos_workflow_lookup_by_id_en, Res.string.pos_workflow_lookup_by_id_ar),
                    leadingGlyph = Glyph.SEARCH,
                )
            }
        }

        if (showIdLookups && (!compact || showCompactControls)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            ) {
                listOf(
                    LocalCashSection.OWN_SESSION to posLocalText(Res.string.pos_workflow_my_session_by_id_en, Res.string.pos_workflow_my_session_by_id_ar),
                    LocalCashSection.TRANSFER to posLocalText(Res.string.pos_workflow_transfer_by_id_en, Res.string.pos_workflow_transfer_by_id_ar),
                    LocalCashSection.SAFE_BALANCE to posLocalText(Res.string.pos_workflow_my_safe_by_id_en, Res.string.pos_workflow_my_safe_by_id_ar),
                ).forEach { (section, label) ->
                    PosChip(
                        selected = query.section == section,
                        enabled = enabled,
                        onClick = {
                            showCompactControls = false
                            select(query.copy(section = section, showCounts = false))
                        },
                        label = language.text(label),
                    )
                }
            }
        }

        drawerFeedback?.let { fb ->
            Notice(language.text(fb.message), caution = fb.caution)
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
