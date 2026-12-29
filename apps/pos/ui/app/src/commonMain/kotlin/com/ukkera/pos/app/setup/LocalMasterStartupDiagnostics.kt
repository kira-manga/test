package com.ukkera.pos.app.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.*

public enum class MasterDiagnosticSeverity {
    OK,
    WARNING,
    BLOCKING,
}

public enum class MasterDiagnosticCategory {
    SERVICE_RUNNING,
    SERVICE_STOPPED,
    SERVICE_NOT_INSTALLED,
    FIREWALL_PUBLIC_NETWORK,
    FIREWALL_OK,
    APP_LOCATION_RESTRICTED,
    PORT_CONFLICT,
    SOCKET_UNREACHABLE,
}

public enum class MasterDiagnosticFixKind {
    NONE,
    START_SERVICE,
    INSTALL_AND_START_SERVICE,
}

public data class MasterDiagnosticCheck(
    val category: MasterDiagnosticCategory,
    val severity: MasterDiagnosticSeverity,
    val fixCommand: String? = null,
)

public data class LocalMasterStartupDiagnostics(
    val platformName: String,
    val checks: List<MasterDiagnosticCheck>,
    val primaryFix: MasterDiagnosticFixKind = MasterDiagnosticFixKind.NONE,
    val repairCommand: String? = null,
    val fixInProgress: Boolean = false,
    val lastFixMessage: String? = null,
) {
    public val hasBlockingIssue: Boolean
        get() = checks.any { it.severity == MasterDiagnosticSeverity.BLOCKING }
}

/**
 * Built-in, human-readable Master startup self-diagnostics & 1-click guided repair card.
 * Shown automatically whenever a station cannot reach its local Master background service.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun MasterStartupDiagnosticsCard(
    diagnostics: LocalMasterStartupDiagnostics,
    onRunAutoFix: (() -> Unit)? = null,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var copied by remember(diagnostics.repairCommand) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceSubtle,
        border = BorderStroke(1.dp, Outline),
        modifier = Modifier.fillMaxWidth().testTag("master-startup-diagnostics-card"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = posText(Res.string.pos_diag_title_en, Res.string.pos_diag_title_ar),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                    )
                    Text(
                        text = posText(Res.string.pos_diag_subtitle_en, Res.string.pos_diag_subtitle_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
                StatusPill(
                    text = diagnostics.platformName,
                    info = true,
                )
            }

            if (diagnostics.fixInProgress) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = PrimaryEmerald,
                    trackColor = Mint,
                )
                Text(
                    text = posText(Res.string.pos_diag_fix_running_en, Res.string.pos_diag_fix_running_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }

            diagnostics.checks.forEach { check ->
                val isOk = check.severity == MasterDiagnosticSeverity.OK
                val isBlock = check.severity == MasterDiagnosticSeverity.BLOCKING
                val problem = if (isOk) null else diagnosticProblem(check, diagnosticTitle(check.category))
                problem?.let { PosProblemTelemetry(it) }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isBlock -> SurfaceWhite
                        !isOk -> AmberSurface
                        else -> SurfaceWhite
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            isBlock -> ErrorText
                            !isOk -> AmberBorder
                            else -> Outline
                        },
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("diag-check-${check.category.name}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        PosIcon(
                            glyph = if (isOk) Glyph.CHECK else Glyph.WARNING,
                            tint = when {
                                isOk -> PrimaryEmerald
                                isBlock -> ErrorText
                                else -> AmberText
                            },
                            modifier = Modifier.padding(top = 2.dp).size(18.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = diagnosticTitle(check.category),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusPill(
                                    text = when (check.severity) {
                                        MasterDiagnosticSeverity.OK -> posText(Res.string.pos_diag_status_ok_en, Res.string.pos_diag_status_ok_ar)
                                        MasterDiagnosticSeverity.WARNING -> posText(Res.string.pos_diag_status_warn_en, Res.string.pos_diag_status_warn_ar)
                                        MasterDiagnosticSeverity.BLOCKING -> posText(Res.string.pos_diag_status_block_en, Res.string.pos_diag_status_block_ar)
                                    },
                                    error = isBlock,
                                    caution = check.severity == MasterDiagnosticSeverity.WARNING,
                                )
                            }
                            Text(
                                text = diagnosticDetail(check.category),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                            problem?.let {
                                Text("[${it.code}]", style = MaterialTheme.typography.labelSmall, color = Muted)
                            }
                        }
                    }
                }
            }

            if (!diagnostics.lastFixMessage.isNullOrBlank()) {
                Notice(diagnostics.lastFixMessage, caution = true, code = "POS-SET-001", screen = "master.startup.diagnostics")
            }

            if (onRunAutoFix != null && diagnostics.primaryFix != MasterDiagnosticFixKind.NONE) {
                val buttonText = when (diagnostics.primaryFix) {
                    MasterDiagnosticFixKind.START_SERVICE -> posText(
                        Res.string.pos_diag_fix_start_service_en,
                        Res.string.pos_diag_fix_start_service_ar,
                    )
                    MasterDiagnosticFixKind.INSTALL_AND_START_SERVICE -> posText(
                        Res.string.pos_diag_fix_install_start_en,
                        Res.string.pos_diag_fix_install_start_ar,
                    )
                    MasterDiagnosticFixKind.NONE -> ""
                }
                PosPrimaryButton(
                    text = buttonText,
                    onClick = onRunAutoFix,
                    enabled = !diagnostics.fixInProgress,
                    glyph = Glyph.CHECK,
                    modifier = Modifier.fillMaxWidth().testTag("diag-primary-fix-btn"),
                )
            }

            val repairCmd = diagnostics.repairCommand?.takeIf { it.isNotBlank() }
            if (repairCmd != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = posText(Res.string.pos_diag_manual_cmd_label_en, Res.string.pos_diag_manual_cmd_label_ar),
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Surface(
                            color = SurfaceWhite,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Outline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = repairCmd,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    textDirection = TextDirection.Ltr,
                                ),
                                color = TextPrimary,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(repairCmd))
                                copied = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(
                                if (copied) posText(Res.string.pos_diag_copied_en, Res.string.pos_diag_copied_ar)
                                else posText(Res.string.pos_diag_copy_cmd_en, Res.string.pos_diag_copy_cmd_ar),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun diagnosticTitle(category: MasterDiagnosticCategory): String = when (category) {
    MasterDiagnosticCategory.SERVICE_RUNNING -> posText(Res.string.pos_diag_svc_running_title_en, Res.string.pos_diag_svc_running_title_ar)
    MasterDiagnosticCategory.SERVICE_STOPPED -> posText(Res.string.pos_diag_svc_stopped_title_en, Res.string.pos_diag_svc_stopped_title_ar)
    MasterDiagnosticCategory.SERVICE_NOT_INSTALLED -> posText(Res.string.pos_diag_svc_not_installed_title_en, Res.string.pos_diag_svc_not_installed_title_ar)
    MasterDiagnosticCategory.FIREWALL_PUBLIC_NETWORK -> posText(Res.string.pos_diag_firewall_public_title_en, Res.string.pos_diag_firewall_public_title_ar)
    MasterDiagnosticCategory.FIREWALL_OK -> posText(Res.string.pos_diag_firewall_ok_title_en, Res.string.pos_diag_firewall_ok_title_ar)
    MasterDiagnosticCategory.APP_LOCATION_RESTRICTED -> posText(Res.string.pos_diag_app_location_title_en, Res.string.pos_diag_app_location_title_ar)
    MasterDiagnosticCategory.PORT_CONFLICT -> posText(Res.string.pos_diag_port_conflict_title_en, Res.string.pos_diag_port_conflict_title_ar)
    MasterDiagnosticCategory.SOCKET_UNREACHABLE -> posText(Res.string.pos_diag_socket_title_en, Res.string.pos_diag_socket_title_ar)
}

@Composable
private fun diagnosticDetail(category: MasterDiagnosticCategory): String = when (category) {
    MasterDiagnosticCategory.SERVICE_RUNNING -> posText(Res.string.pos_diag_svc_running_detail_en, Res.string.pos_diag_svc_running_detail_ar)
    MasterDiagnosticCategory.SERVICE_STOPPED -> posText(Res.string.pos_diag_svc_stopped_detail_en, Res.string.pos_diag_svc_stopped_detail_ar)
    MasterDiagnosticCategory.SERVICE_NOT_INSTALLED -> posText(Res.string.pos_diag_svc_not_installed_detail_en, Res.string.pos_diag_svc_not_installed_detail_ar)
    MasterDiagnosticCategory.FIREWALL_PUBLIC_NETWORK -> posText(Res.string.pos_diag_firewall_public_detail_en, Res.string.pos_diag_firewall_public_detail_ar)
    MasterDiagnosticCategory.FIREWALL_OK -> posText(Res.string.pos_diag_firewall_ok_detail_en, Res.string.pos_diag_firewall_ok_detail_ar)
    MasterDiagnosticCategory.APP_LOCATION_RESTRICTED -> posText(Res.string.pos_diag_app_location_detail_en, Res.string.pos_diag_app_location_detail_ar)
    MasterDiagnosticCategory.PORT_CONFLICT -> posText(Res.string.pos_diag_port_conflict_detail_en, Res.string.pos_diag_port_conflict_detail_ar)
    MasterDiagnosticCategory.SOCKET_UNREACHABLE -> posText(Res.string.pos_diag_socket_detail_en, Res.string.pos_diag_socket_detail_ar)
}

/** A support code per failing check. A healthy check has no problem and is never reported. */
private fun diagnosticProblem(check: MasterDiagnosticCheck, title: String): PosProblem? {
    val severity = if (check.severity == MasterDiagnosticSeverity.BLOCKING) ProblemSeverity.ERROR else ProblemSeverity.WARNING
    return when (check.category) {
        MasterDiagnosticCategory.SERVICE_RUNNING, MasterDiagnosticCategory.FIREWALL_OK -> null
        MasterDiagnosticCategory.SERVICE_STOPPED ->
            PosProblem(code = "POS-DIA-001", screen = "master.startup.diagnostics", severity = severity, message = title)
        MasterDiagnosticCategory.SERVICE_NOT_INSTALLED ->
            PosProblem(code = "POS-DIA-002", screen = "master.startup.diagnostics", severity = severity, message = title)
        MasterDiagnosticCategory.FIREWALL_PUBLIC_NETWORK ->
            PosProblem(code = "POS-DIA-003", screen = "master.startup.diagnostics", severity = severity, message = title)
        MasterDiagnosticCategory.APP_LOCATION_RESTRICTED ->
            PosProblem(code = "POS-DIA-004", screen = "master.startup.diagnostics", severity = severity, message = title)
        MasterDiagnosticCategory.PORT_CONFLICT ->
            PosProblem(code = "POS-DIA-005", screen = "master.startup.diagnostics", severity = severity, message = title)
        MasterDiagnosticCategory.SOCKET_UNREACHABLE ->
            PosProblem(code = "POS-DIA-006", screen = "master.startup.diagnostics", severity = severity, message = title)
    }
}
