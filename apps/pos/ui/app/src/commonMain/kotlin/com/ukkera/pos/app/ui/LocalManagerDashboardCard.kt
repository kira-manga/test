package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
)

internal data class ManagerDashboardTeamSnapshot(
    val activeStaffCount: Int,
    val totalStaffCount: Int,
    val activeSessionsCount: Int,
    val pairedDeviceCount: Int,
)

/**
 * Cross-platform real-time Manager Dashboard rendered identically on Windows, macOS, Linux,
 * Android, and iOS/iPadOS whenever a Manager signs in on any paired terminal or Master.
 *
 * Security invariant: every metric comes directly from live Master-authorized reads; quick-jump
 * controls are filtered strictly by the signed-in session's current `allowedAreas` from Master.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalManagerDashboardCard(
    context: ManagerDashboardContext,
    summary: LocalBranchWholePeriodSummary?,
) {
    val language = LocalAppLanguage.current
    var teamSnapshot by remember(context.administration) {
        mutableStateOf<ManagerDashboardTeamSnapshot?>(null)
    }

    LaunchedEffect(context.administration) {
        val admin = context.administration
        if (!admin.configured) return@LaunchedEffect
        while (currentCoroutineContext().isActive) {
            try {
                val accountsResult = admin.read(
                    LocalAdministrationQuery(directory = LocalAdministrationDirectory.ACCOUNTS, pageSize = 32),
                )
                val devicesResult = admin.read(
                    LocalAdministrationQuery(directory = LocalAdministrationDirectory.DEVICES, pageSize = 32),
                )
                val accounts = (accountsResult as? LocalAdministrationReadResult.Available)?.view?.accounts
                val devices = (devicesResult as? LocalAdministrationReadResult.Available)?.view?.devices
                if (accounts != null || devices != null) {
                    teamSnapshot = ManagerDashboardTeamSnapshot(
                        activeStaffCount = accounts?.count { it.enabled } ?: (teamSnapshot?.activeStaffCount ?: 0),
                        totalStaffCount = accounts?.size ?: (teamSnapshot?.totalStaffCount ?: 0),
                        activeSessionsCount = accounts?.sumOf { it.activeSessionCount } ?: (teamSnapshot?.activeSessionsCount ?: 0),
                        pairedDeviceCount = devices?.size ?: (teamSnapshot?.pairedDeviceCount ?: 0),
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                // Non-fatal: keep last known snapshot until next background tick.
            }
            delay(15_000)
        }
    }

    val attentionCount = (summary?.unresolvedCollectionAttempts ?: 0) + (summary?.pendingSafeTransferCount ?: 0)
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
            CardHeading(
                title = posText(Res.string.pos_dashboard_title_en, Res.string.pos_dashboard_title_ar),
                subtitle = buildString {
                    append(context.branchName)
                    if (!context.companyName.isNullOrBlank() && context.companyName != context.branchName) {
                        append(" · ")
                        append(context.companyName)
                    }
                    if (context.actorName.isNotBlank()) {
                        append(" · ")
                        append(context.actorName)
                    }
                },
            )
            StatusPill(
                text = posText(Res.string.pos_dashboard_live_badge_en, Res.string.pos_dashboard_live_badge_ar),
            )
        }

        // Live Branch Health Pulse (4 tiles desktop / 2 tiles phone)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = when {
                maxWidth >= 760.dp -> 4
                maxWidth >= 340.dp -> 2
                else -> 1
            }
            val staffValue = teamSnapshot?.let { language.digits(it.activeStaffCount.toString()) } ?: "—"
            val staffCaption = teamSnapshot?.let {
                posText(
                    Res.string.pos_dashboard_staff_caption_en,
                    Res.string.pos_dashboard_staff_caption_ar,
                    language.digits(it.activeSessionsCount.toString()),
                    language.digits(it.totalStaffCount.toString()),
                )
            }
            val deviceValue = teamSnapshot?.let { language.digits(it.pairedDeviceCount.toString()) } ?: "—"
            val openDrawersValue = summary?.let { language.digits(it.openCashSessionCount.toString()) } ?: "—"
            val openDrawersCaption = summary?.let { formatMoneyGrouped(it.totalExpectedCash, language) }
            val attentionValue = if (summary == null) {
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
                val targetArea: AppArea?,
                val tag: String,
            )

            val tiles = listOf(
                PulseTile(
                    label = posText(Res.string.pos_dashboard_active_staff_en, Res.string.pos_dashboard_active_staff_ar),
                    value = staffValue,
                    caption = staffCaption,
                    accent = false,
                    targetArea = AppArea.PEOPLE.takeIf { it in context.allowedAreas },
                    tag = "dashboard-kpi-staff",
                ),
                PulseTile(
                    label = posText(Res.string.pos_dashboard_paired_devices_en, Res.string.pos_dashboard_paired_devices_ar),
                    value = deviceValue,
                    caption = posText(Res.string.pos_dashboard_devices_caption_en, Res.string.pos_dashboard_devices_caption_ar),
                    accent = false,
                    targetArea = AppArea.DEVICES.takeIf { it in context.allowedAreas },
                    tag = "dashboard-kpi-devices",
                ),
                PulseTile(
                    label = posText(Res.string.pos_dashboard_open_drawers_en, Res.string.pos_dashboard_open_drawers_ar),
                    value = openDrawersValue,
                    caption = openDrawersCaption,
                    accent = true,
                    targetArea = AppArea.DRAWER.takeIf { it in context.allowedAreas },
                    tag = "dashboard-kpi-drawers",
                ),
                PulseTile(
                    label = posText(Res.string.pos_dashboard_attention_en, Res.string.pos_dashboard_attention_ar),
                    value = attentionValue,
                    caption = attentionCaption,
                    accent = attentionCount > 0,
                    targetArea = AppArea.DRAWER.takeIf { attentionCount > 0 && it in context.allowedAreas },
                    tag = "dashboard-kpi-attention",
                ),
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(columns).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowTiles.forEach { tile ->
                            Surface(
                                onClick = { tile.targetArea?.let(context.onNavigateArea) },
                                enabled = tile.targetArea != null,
                                color = if (tile.accent && attentionCount > 0 && tile.tag == "dashboard-kpi-attention") AmberSurface else SurfaceSubtle,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (tile.accent && attentionCount > 0 && tile.tag == "dashboard-kpi-attention") AmberBorder else Outline,
                                ),
                                modifier = Modifier.weight(1f).testTag(tile.tag),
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
                                            maxLines = 1,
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
                                            maxLines = 1,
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
