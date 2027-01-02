package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAdministrationUiGateway
import com.ukkera.pos.app.LocalBranchWholePeriodSummary
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.resolveLocalBranchUtcOffsetMinutes
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal data class ManagerDashboardContext(
    val branchName: String,
    val companyName: String?,
    val actorName: String,
    val allowedAreas: Set<AppArea>,
    val administration: LocalAdministrationUiGateway,
    val onNavigateArea: (AppArea) -> Unit,
    val onOpenExceptions: (() -> Unit)? = null,
)

@Immutable
internal data class ManagerDashboardAccountsSnapshot(
    val activeStaffCount: Int,
    val totalStaffCount: Int,
    val activeSessionsCount: Int,
    val hasMore: Boolean,
)

@Immutable
internal data class ManagerDashboardDevicesSnapshot(
    val pairedDeviceCount: Int,
    val hasMore: Boolean,
)

/**
 * Cross-platform real-time Manager Dashboard rendered identically on Windows, macOS, Linux,
 * Android, and iOS/iPadOS whenever a Manager signs in on any paired terminal or Master.
 *
 * Security invariant: every metric comes directly from live Master-authorized reads; quick-jump
 * controls are filtered strictly by the signed-in session's current `allowedAreas` from Master,
 * and cached snapshots clear immediately upon capability loss or revoked directory access.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalManagerDashboardCard(
    context: ManagerDashboardContext,
    summary: LocalBranchWholePeriodSummary?,
    capabilityCurrent: Boolean = true,
    onViewReports: (() -> Unit)? = null,
) {
    val language = LocalAppLanguage.current
    var accountsSnapshot by remember(context.administration, capabilityCurrent) {
        mutableStateOf<ManagerDashboardAccountsSnapshot?>(null)
    }
    var devicesSnapshot by remember(context.administration, capabilityCurrent) {
        mutableStateOf<ManagerDashboardDevicesSnapshot?>(null)
    }
    var retainedSummary by remember(context.administration, capabilityCurrent) {
        mutableStateOf<LocalBranchWholePeriodSummary?>(null)
    }
    SideEffect {
        if (capabilityCurrent && summary != null) {
            if (retainedSummary != summary) retainedSummary = summary
        } else if (!capabilityCurrent && retainedSummary != null) {
            retainedSummary = null
        }
    }
    val effectiveSummary = if (capabilityCurrent) (summary ?: retainedSummary) else null

    LaunchedEffect(context.administration, context.allowedAreas, capabilityCurrent) {
        if (!capabilityCurrent) {
            accountsSnapshot = null
            devicesSnapshot = null
            return@LaunchedEffect
        }
        val admin = context.administration
        if (!admin.configured) return@LaunchedEffect
        var canReadAccounts = AppArea.PEOPLE in context.allowedAreas
        var canReadDevices = AppArea.DEVICES in context.allowedAreas
        if (!canReadAccounts) accountsSnapshot = null
        if (!canReadDevices) devicesSnapshot = null
        if (!canReadAccounts && !canReadDevices) return@LaunchedEffect
        while (currentCoroutineContext().isActive && (canReadAccounts || canReadDevices)) {
            try {
                if (canReadAccounts) {
                    val accountsResult = admin.read(
                        LocalAdministrationQuery(directory = LocalAdministrationDirectory.ACCOUNTS, pageSize = 32),
                    )
                    if (accountsResult == LocalAdministrationReadResult.Denied) {
                        accountsSnapshot = null
                        canReadAccounts = false
                    } else {
                        accountsSnapshot = (accountsResult as? LocalAdministrationReadResult.Available)?.view?.let { v ->
                            ManagerDashboardAccountsSnapshot(
                                activeStaffCount = v.accounts.count { it.enabled },
                                totalStaffCount = v.accounts.size,
                                activeSessionsCount = v.accounts.sumOf { it.activeSessionCount },
                                hasMore = v.next != null,
                            )
                        }
                    }
                }
                if (canReadDevices) {
                    val devicesResult = admin.read(
                        LocalAdministrationQuery(directory = LocalAdministrationDirectory.DEVICES, pageSize = 32),
                    )
                    if (devicesResult == LocalAdministrationReadResult.Denied) {
                        devicesSnapshot = null
                        canReadDevices = false
                    } else {
                        devicesSnapshot = (devicesResult as? LocalAdministrationReadResult.Available)?.view?.let { v ->
                            ManagerDashboardDevicesSnapshot(
                                pairedDeviceCount = v.devices.size,
                                hasMore = v.next != null,
                            )
                        }
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("ui.manager_dashboard", "LocalManagerDashboardCard_failed", error = failure)
                accountsSnapshot = null
                devicesSnapshot = null
            }
            if (!canReadAccounts && !canReadDevices) break
            delay(15_000)
        }
    }

    val isCachedSnapshot = capabilityCurrent && summary == null && retainedSummary != null
    val isPeriodFiltered = effectiveSummary?.let {
        it.periodFromInclusive != null || it.periodThroughExclusive != null
    } == true
    val attentionCount = effectiveSummary?.let { s ->
        s.unresolvedCollectionAttempts +
            s.pendingSafeTransferCount +
            (if (s.totalClosingVariance.minor != 0L) 1 else 0) +
            (if (s.refundDue.minor > 0L) 1 else 0) +
            (if (s.collectionsRemainingPayable.minor > 0L) 1 else 0)
    } ?: 0
    val quickAreas = remember(context.allowedAreas) {
        listOf(
            AppArea.CASHIER,
            AppArea.ORDERS,
            AppArea.DRAWER,
            AppArea.CATALOG,
            AppArea.STOCK,
            AppArea.PURCHASING,
            AppArea.PEOPLE,
            AppArea.DEVICES,
        ).filter { it in context.allowedAreas }
    }

    PosCard(padding = PaddingValues(18.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val cleanBranch = sanitizeDisplayTitle(context.branchName, context.branchName)
            val cleanCompany = context.companyName?.let { sanitizeDisplayTitle(it, it) }
            val cleanActor = sanitizeDisplayTitle(context.actorName, context.actorName)
            CardHeading(
                title = posText(Res.string.pos_dashboard_title_en, Res.string.pos_dashboard_title_ar),
                subtitle = buildString {
                    append(cleanBranch)
                    if (!cleanCompany.isNullOrBlank() && cleanCompany != cleanBranch) {
                        append(" · ")
                        append(cleanCompany)
                    }
                    if (cleanActor.isNotBlank()) {
                        append(" · ")
                        append(cleanActor)
                    }
                },
            )
            when {
                isCachedSnapshot -> StatusPill(
                    text = posText(Res.string.pos_dashboard_cached_snapshot_badge_en, Res.string.pos_dashboard_cached_snapshot_badge_ar),
                    caution = true,
                )
                isPeriodFiltered -> {
                    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
                    val rangeText = formatStoreInclusiveDateRange(
                        fromInclusive = effectiveSummary.periodFromInclusive,
                        throughExclusive = effectiveSummary.periodThroughExclusive,
                        language = language,
                        utcOffsetMinutes = localOffsetMinutes,
                    )
                    StatusPill(
                        text = posText(Res.string.pos_dashboard_period_badge_en, Res.string.pos_dashboard_period_badge_ar, rangeText),
                        info = true,
                    )
                }
                else -> StatusPill(
                    text = posText(Res.string.pos_dashboard_live_badge_en, Res.string.pos_dashboard_live_badge_ar),
                )
            }
        }

        // Featured Paid Sales KPI (only shows Reports CTA when explicitly requested; no ping-pong loop)
        val canOpenReports = onViewReports != null
        val paidSalesValue = effectiveSummary?.let { formatMoneyGrouped(it.paidSalesTotal, language) } ?: "—"
        val paidSalesCountCaption = effectiveSummary?.let {
            posText(
                Res.string.pos_reports_paid_sale_count_en,
                Res.string.pos_reports_paid_sale_count_ar,
            ) + ": " + BilingualRtlFormatting.isolateCode(language.digits(it.paidSaleCount.toString()))
        }
        Surface(
            color = Mint.copy(alpha = 0.35f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Outline),
            modifier = Modifier.fillMaxWidth().testTag("dashboard-kpi-sales"),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = posText(Res.string.pos_w12_b6_rpt_todays_paid_sales_en, Res.string.pos_w12_b6_rpt_todays_paid_sales_ar),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                    Text(
                        text = paidSalesValue,
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = PrimaryEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!paidSalesCountCaption.isNullOrBlank()) {
                        Text(
                            text = paidSalesCountCaption,
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (canOpenReports) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w12_b6_rpt_view_financial_reports_en, Res.string.pos_w12_b6_rpt_view_financial_reports_ar),
                        glyph = Glyph.CHART,
                        onClick = { onViewReports?.invoke() ?: context.onNavigateArea(AppArea.REPORTS) },
                        modifier = Modifier.testTag("dashboard-view-reports"),
                    )
                }
            }
        }

        // Live Branch Health Pulse (4 tiles desktop / 2 tiles phone)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = when {
                maxWidth >= 760.dp -> 4
                maxWidth >= 340.dp -> 2
                else -> 1
            }
            val staffValue = accountsSnapshot?.let { snap ->
                BilingualRtlFormatting.isolateCode(
                    language.digits(snap.activeStaffCount.toString()) + if (snap.hasMore) "+" else "",
                )
            } ?: "—"
            val staffCaption = accountsSnapshot?.let { snap ->
                val isSingleSession = snap.activeSessionsCount == 1
                val activeDigits = BilingualRtlFormatting.isolateCode(language.digits(snap.activeSessionsCount.toString()))
                val totalDigits = BilingualRtlFormatting.isolateCode(
                    language.digits(snap.totalStaffCount.toString()) + if (snap.hasMore) "+" else "",
                )
                if (columns <= 2) {
                    val sessionsLine = posText(
                        if (isSingleSession) Res.string.pos_dashboard_staff_sessions_one_en else Res.string.pos_dashboard_staff_sessions_en,
                        if (isSingleSession) Res.string.pos_dashboard_staff_sessions_one_ar else Res.string.pos_dashboard_staff_sessions_ar,
                        activeDigits,
                    )
                    val totalLine = posText(
                        Res.string.pos_dashboard_staff_total_en,
                        Res.string.pos_dashboard_staff_total_ar,
                        totalDigits,
                    )
                    "$sessionsLine\n$totalLine"
                } else {
                    posText(
                        if (isSingleSession) Res.string.pos_dashboard_staff_caption_one_en else Res.string.pos_dashboard_staff_caption_en,
                        if (isSingleSession) Res.string.pos_dashboard_staff_caption_one_ar else Res.string.pos_dashboard_staff_caption_ar,
                        activeDigits,
                        totalDigits,
                    )
                }
            }
            val deviceValue = devicesSnapshot?.let { snap ->
                BilingualRtlFormatting.isolateCode(
                    language.digits(snap.pairedDeviceCount.toString()) + if (snap.hasMore) "+" else "",
                )
            } ?: "—"
            val openDrawersValue = effectiveSummary?.let {
                BilingualRtlFormatting.isolateCode(language.digits(it.openCashSessionCount.toString()))
            } ?: "—"
            val openDrawersCaption = effectiveSummary?.let { formatMoneyGrouped(it.totalExpectedCash, language) }
            val attentionValue = if (effectiveSummary == null) {
                "—"
            } else if (attentionCount == 0) {
                posText(Res.string.pos_dashboard_all_clear_en, Res.string.pos_dashboard_all_clear_ar)
            } else {
                language.digits(attentionCount.toString())
            }
            val attentionCaption = if (attentionCount > 0) {
                posText(
                    Res.string.pos_dashboard_attention_items_en,
                    Res.string.pos_dashboard_attention_items_ar,
                    language.digits(attentionCount.toString()),
                )
            } else {
                null
            }

            data class PulseTile(
                val label: String,
                val value: String,
                val caption: String?,
                val accent: Boolean,
                val onClick: (() -> Unit)?,
                val tag: String,
            )

            val canOpenExceptions = attentionCount > 0 && AppArea.ORDERS in context.allowedAreas
            val tiles = listOf(
                PulseTile(
                    label = posText(Res.string.pos_dashboard_active_staff_en, Res.string.pos_dashboard_active_staff_ar),
                    value = staffValue,
                    caption = staffCaption,
                    accent = false,
                    onClick = if (AppArea.PEOPLE in context.allowedAreas) ({ context.onNavigateArea(AppArea.PEOPLE) }) else null,
                    tag = "dashboard-kpi-staff",
                ),
                PulseTile(
                    label = posText(Res.string.pos_dashboard_paired_devices_en, Res.string.pos_dashboard_paired_devices_ar),
                    value = deviceValue,
                    caption = posText(Res.string.pos_dashboard_devices_caption_en, Res.string.pos_dashboard_devices_caption_ar),
                    accent = false,
                    onClick = if (AppArea.DEVICES in context.allowedAreas) ({ context.onNavigateArea(AppArea.DEVICES) }) else null,
                    tag = "dashboard-kpi-devices",
                ),
                PulseTile(
                    label = posText(Res.string.pos_dashboard_open_drawers_en, Res.string.pos_dashboard_open_drawers_ar),
                    value = openDrawersValue,
                    caption = openDrawersCaption,
                    accent = true,
                    onClick = if (AppArea.DRAWER in context.allowedAreas) ({ context.onNavigateArea(AppArea.DRAWER) }) else null,
                    tag = "dashboard-kpi-drawers",
                ),
                PulseTile(
                    label = posText(Res.string.pos_dashboard_attention_en, Res.string.pos_dashboard_attention_ar),
                    value = attentionValue,
                    caption = attentionCaption,
                    accent = attentionCount > 0,
                    onClick = if (canOpenExceptions) ({
                        context.onOpenExceptions?.invoke() ?: context.onNavigateArea(AppArea.ORDERS)
                    }) else null,
                    tag = "dashboard-kpi-attention",
                ),
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(columns).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowTiles.forEach { tile ->
                            Surface(
                                onClick = { tile.onClick?.invoke() },
                                enabled = tile.onClick != null,
                                color = if (tile.accent && attentionCount > 0 && tile.tag == "dashboard-kpi-attention") AmberSurface else SurfaceSubtle,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (tile.accent && attentionCount > 0 && tile.tag == "dashboard-kpi-attention") AmberBorder else Outline,
                                ),
                                modifier = Modifier.weight(1f).fillMaxHeight().touchTarget().testTag(tile.tag),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = tile.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = tile.value,
                                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = if (tile.accent && tile.tag == "dashboard-kpi-drawers") PrimaryEmerald else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!tile.caption.isNullOrBlank()) {
                                        Text(
                                            text = tile.caption,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Muted,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        repeat(columns - rowTiles.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 1-Tap Quick Branch Controls (100% 5-platform parity)
        if (quickAreas.isNotEmpty()) {
            Text(
                text = posText(Res.string.pos_dashboard_quick_actions_en, Res.string.pos_dashboard_quick_actions_ar),
                style = MaterialTheme.typography.labelLarge,
                color = Muted,
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val actionCols = when {
                    maxWidth >= 760.dp -> 4
                    maxWidth >= 340.dp -> 2
                    else -> 1
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickAreas.chunked(actionCols).forEach { rowAreas ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowAreas.forEach { area ->
                                Surface(
                                    onClick = { context.onNavigateArea(area) },
                                    color = SurfaceWhite,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Outline),
                                    modifier = Modifier
                                        .weight(1f)
                                        .touchTarget()
                                        .testTag("dashboard-jump-${area.name}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PosIcon(areaGlyph(area), tint = PrimaryEmerald, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = areaTitle(area),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        PosIcon(Glyph.CHEVRON_RIGHT, tint = Muted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            repeat(actionCols - rowAreas.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact live branch KPI summary strip folded directly into the Reports Overview tab,
 * eliminating the redundant Reports <-> Manager Dashboard ping-pong navigation loop.
 */
@Composable
internal fun ManagerOverviewKpiStrip(
    summary: LocalBranchWholePeriodSummary,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    val attentionCount = summary.unresolvedCollectionAttempts +
        summary.pendingSafeTransferCount +
        (if (summary.totalClosingVariance.minor != 0L) 1 else 0) +
        (if (summary.refundDue.minor > 0L) 1 else 0) +
        (if (summary.collectionsRemainingPayable.minor > 0L) 1 else 0)

    val paidSalesCaption = posText(
        Res.string.pos_reports_paid_sale_count_en,
        Res.string.pos_reports_paid_sale_count_ar,
    ) + ": " + BilingualRtlFormatting.isolateCode(language.digits(summary.paidSaleCount.toString()))

    val openDrawersValue = BilingualRtlFormatting.isolateCode(language.digits(summary.openCashSessionCount.toString()))
    val openDrawersCaption = formatMoneyGrouped(summary.totalExpectedCash, language)

    val safeDropsValue = formatMoneyGrouped(summary.totalSafeDrops, language)
    val safeDropsCaption = if (summary.pendingSafeTransferCount > 0) {
        posText(
            Res.string.pos_w18_rpt_pulse_pending_count_en,
            Res.string.pos_w18_rpt_pulse_pending_count_ar,
            BilingualRtlFormatting.isolateCode(language.digits(summary.pendingSafeTransferCount.toString())),
        )
    } else {
        posText(
            Res.string.pos_w18_rpt_pulse_all_settled_en,
            Res.string.pos_w18_rpt_pulse_all_settled_ar,
        )
    }

    val attentionValue = if (attentionCount == 0) {
        posText(Res.string.pos_dashboard_all_clear_en, Res.string.pos_dashboard_all_clear_ar)
    } else {
        BilingualRtlFormatting.isolateCode(language.digits(attentionCount.toString()))
    }
    val attentionCaption = if (attentionCount > 0) {
        posText(
            Res.string.pos_dashboard_attention_items_en,
            Res.string.pos_dashboard_attention_items_ar,
            BilingualRtlFormatting.isolateCode(language.digits(attentionCount.toString())),
        )
    } else {
        null
    }

    data class OverviewPulseTile(
        val label: String,
        val value: String,
        val caption: String?,
        val emeraldAccent: Boolean,
        val cautionSurface: Boolean,
        val tag: String,
    )

    val tiles = listOf(
        OverviewPulseTile(
            label = posText(Res.string.pos_w12_b6_rpt_todays_paid_sales_en, Res.string.pos_w12_b6_rpt_todays_paid_sales_ar),
            value = formatMoneyGrouped(summary.paidSalesTotal, language),
            caption = paidSalesCaption,
            emeraldAccent = true,
            cautionSurface = false,
            tag = "reports-overview-kpi-sales",
        ),
        OverviewPulseTile(
            label = posText(Res.string.pos_dashboard_open_drawers_en, Res.string.pos_dashboard_open_drawers_ar),
            value = openDrawersValue,
            caption = openDrawersCaption,
            emeraldAccent = true,
            cautionSurface = false,
            tag = "reports-overview-kpi-drawers",
        ),
        OverviewPulseTile(
            label = posText(Res.string.pos_w18_rpt_pulse_safe_drops_en, Res.string.pos_w18_rpt_pulse_safe_drops_ar),
            value = safeDropsValue,
            caption = safeDropsCaption,
            emeraldAccent = false,
            cautionSurface = summary.pendingSafeTransferCount > 0,
            tag = "reports-overview-kpi-safes",
        ),
        OverviewPulseTile(
            label = posText(Res.string.pos_dashboard_attention_en, Res.string.pos_dashboard_attention_ar),
            value = attentionValue,
            caption = attentionCaption,
            emeraldAccent = false,
            cautionSurface = attentionCount > 0,
            tag = "reports-overview-kpi-attention",
        ),
    )

    PosCard(
        padding = PaddingValues(16.dp),
        modifier = modifier.testTag("reports-overview-pulse-strip"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = posText(Res.string.pos_w18_rpt_pulse_title_en, Res.string.pos_w18_rpt_pulse_title_ar),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
            )
            StatusPill(
                text = posText(Res.string.pos_dashboard_live_badge_en, Res.string.pos_dashboard_live_badge_ar),
            )
        }

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = when {
                maxWidth >= 760.dp -> 4
                maxWidth >= 340.dp -> 2
                else -> 1
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(columns).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowTiles.forEach { tile ->
                            Surface(
                                color = if (tile.cautionSurface) AmberSurface else SurfaceSubtle,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, if (tile.cautionSurface) AmberBorder else Outline),
                                modifier = Modifier.weight(1f).fillMaxHeight().testTag(tile.tag),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = tile.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = tile.value,
                                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = if (tile.emeraldAccent) PrimaryEmerald else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!tile.caption.isNullOrBlank()) {
                                        Text(
                                            text = tile.caption,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Muted,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        repeat(columns - rowTiles.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
