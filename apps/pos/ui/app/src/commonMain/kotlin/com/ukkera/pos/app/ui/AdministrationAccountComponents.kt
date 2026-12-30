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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAdministrationController
import com.ukkera.pos.app.LocalAdministrationWorkspace
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.LocalAccountSummary
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalAdministrationView
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalSessionRecord
import com.ukkera.pos.security.SessionStatus
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountDirectoryRow(
    account: LocalAccountSummary,
    enabled: Boolean,
    onOpen: () -> Unit,
) {
    val initial = account.login.value.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val openEmployeeLabel = posText(Res.string.pos_admin_open_employee_en, Res.string.pos_admin_open_employee_ar)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 520.dp) {
            Surface(
                onClick = onOpen,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().touchTarget(),
                color = SurfaceWhite,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Outline),
                shadowElevation = 1.dp,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(36.dp),
                            shape = CircleShape,
                            color = if (account.enabled) Mint else SurfaceSubtle,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = initial,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (account.enabled) OnMint else Muted,
                                )
                            }
                        }
                        Text(
                            text = account.login.value,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        PosIcon(
                            glyph = Glyph.CHEVRON_RIGHT,
                            description = openEmployeeLabel,
                            tint = Muted,
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AccountStatusPills(account)
                    }
                }
            }
        } else {
            PosCard(padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = if (account.enabled) Mint else SurfaceSubtle,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (account.enabled) OnMint else Muted,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = account.login.value,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AccountStatusPills(account)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpen,
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(openEmployeeLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountStatusPills(account: LocalAccountSummary) {
    StatusPill(
        text = if (account.enabled) posText(Res.string.pos_admin_enabled_en, Res.string.pos_admin_enabled_ar) else posText(Res.string.pos_admin_disabled_en, Res.string.pos_admin_disabled_ar),
        caution = !account.enabled,
    )
    StatusPill(
        text = if (account.credentialPresent) {
            posText(Res.string.pos_admin_password_set_en, Res.string.pos_admin_password_set_ar)
        } else {
            posText(Res.string.pos_admin_activation_required_en, Res.string.pos_admin_activation_required_ar)
        },
        info = account.credentialPresent,
        caution = !account.credentialPresent,
    )
    if (account.activeSessionCount > 0) {
        val language = LocalAppLanguage.current
        val count = account.activeSessionCount
        val formattedCount = language.digits(count.toString())
        StatusPill(
            text = when {
                count == 1 -> posText(Res.string.pos_admin_s_1_active_session_en, Res.string.pos_admin_s_1_active_session_ar)
                count == 2 -> posText(Res.string.pos_admin_active_sessions_en, Res.string.pos_admin_active_sessions_ar, formattedCount)
                count % 100 in 3..10 -> posText(Res.string.pos_admin_active_sessions_321614_en, Res.string.pos_admin_active_sessions_321614_ar, formattedCount)
                else -> posText(Res.string.pos_admin_active_sessions_951e68_en, Res.string.pos_admin_active_sessions_951e68_ar, formattedCount)
            },
            info = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountDetailHeader(account: LocalAccountSummary) {
    val initial = account.login.value.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(44.dp),
            shape = CircleShape,
            color = if (account.enabled) Mint else SurfaceSubtle,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (account.enabled) OnMint else Muted,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CardHeading(account.login.value)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(
                    text = if (account.enabled) posText(Res.string.pos_admin_enabled_en, Res.string.pos_admin_enabled_ar) else posText(Res.string.pos_admin_disabled_en, Res.string.pos_admin_disabled_ar),
                    caution = !account.enabled,
                )
                StatusPill(
                    text = if (account.credentialPresent) {
                        posText(Res.string.pos_admin_password_set_en, Res.string.pos_admin_password_set_ar)
                    } else {
                        posText(Res.string.pos_admin_activation_required_en, Res.string.pos_admin_activation_required_ar)
                    },
                    info = account.credentialPresent,
                    caution = !account.credentialPresent,
                )
            }
        }
    }
    ExpandableDetailsSection(
        title = posText(Res.string.pos_admin_account_identifiers_revisions_en, Res.string.pos_admin_account_identifiers_revisions_ar),
        subtitle = posText(Res.string.pos_admin_employee_id_revisions_retained_sessi_en, Res.string.pos_admin_employee_id_revisions_retained_sessi_ar),
        initiallyExpanded = false,
    ) {
        ReviewField(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), account.actorId.value)
        ReviewField(posText(Res.string.pos_admin_account_status_en, Res.string.pos_admin_account_status_ar), if (account.enabled) posText(Res.string.pos_admin_enabled_en, Res.string.pos_admin_enabled_ar) else posText(Res.string.pos_admin_disabled_en, Res.string.pos_admin_disabled_ar), code = false)
        ReviewField(
            posText(Res.string.pos_admin_credential_en, Res.string.pos_admin_credential_ar),
            if (account.credentialPresent) posText(Res.string.pos_admin_present_secret_never_displayed_en, Res.string.pos_admin_present_secret_never_displayed_ar)
            else posText(Res.string.pos_admin_absent_activation_required_en, Res.string.pos_admin_absent_activation_required_ar),
            code = false,
        )
        ReviewField(posText(Res.string.pos_admin_account_revision_en, Res.string.pos_admin_account_revision_ar), account.accountRevision.value.toString())
        ReviewField(posText(Res.string.pos_admin_credential_revision_en, Res.string.pos_admin_credential_revision_ar), account.credentialRevision.value.toString())
        ReviewField(posText(Res.string.pos_admin_policy_revision_en, Res.string.pos_admin_policy_revision_ar), account.policyRevision.value.toString())
        ReviewField(posText(Res.string.pos_admin_authentication_configuration_revisio_en, Res.string.pos_admin_authentication_configuration_revisio_ar), account.configurationRevision.value.toString())
        ReviewField(posText(Res.string.pos_admin_retained_active_session_count_not_to_en, Res.string.pos_admin_retained_active_session_count_not_to_ar), account.activeSessionCount.toString())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceSummary(
    device: LocalDeviceAdmission,
    selected: Boolean,
    index: Int? = null,
) {
    val language = LocalAppLanguage.current
    val shortCode = BilingualRtlFormatting.isolateCode("…${device.deviceId.value.takeLast(6)}")
    val friendlyTitle = if (index != null) {
        posText(
            Res.string.pos_w12_b6_adm_device_numbered_en,
            Res.string.pos_w12_b6_adm_device_numbered_ar,
            language.digits((index + 1).toString()),
            shortCode,
        )
    } else {
        posText(
            Res.string.pos_w12_b6_adm_device_short_en,
            Res.string.pos_w12_b6_adm_device_short_ar,
            shortCode,
        )
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CardHeading(title = friendlyTitle)
        StatusPill(
            text = if (device.admitted) posText(Res.string.pos_admin_admitted_en, Res.string.pos_admin_admitted_ar) else posText(Res.string.pos_admin_revoked_not_admitted_en, Res.string.pos_admin_revoked_not_admitted_ar),
            caution = !device.admitted,
        )
    }
    if (selected) {
        Notice(
            posText(Res.string.pos_admin_admission_and_declared_capabilities_en, Res.string.pos_admin_admission_and_declared_capabilities_ar),
            info = true,
        )
        ExpandableDetailsSection(
            title = posText(Res.string.pos_admin_device_details_en, Res.string.pos_admin_device_details_ar),
            initiallyExpanded = false,
        ) {
            ReviewField(posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar), device.deviceId.value)
            ReviewField(posText(Res.string.pos_admin_admission_revision_en, Res.string.pos_admin_admission_revision_ar), device.revision.value.toString())
            ReviewField(posText(Res.string.pos_admin_public_key_identifier_en, Res.string.pos_admin_public_key_identifier_ar), device.publicKeyIdentifier ?: posText(Res.string.pos_admin_absent_en, Res.string.pos_admin_absent_ar))
            ReviewField(posText(Res.string.pos_admin_public_fingerprint_en, Res.string.pos_admin_public_fingerprint_ar), device.publicFingerprint ?: posText(Res.string.pos_admin_absent_a50ad9_en, Res.string.pos_admin_absent_a50ad9_ar))
            val sortedCapabilities = remember(device.capabilities) { device.capabilities.sorted().joinToString("\n") }
            ReviewField(posText(Res.string.pos_admin_declared_capability_codes_en, Res.string.pos_admin_declared_capability_codes_ar), sortedCapabilities.ifEmpty { posText(Res.string.pos_admin_none_en, Res.string.pos_admin_none_ar) })
        }
    } else {
        ExpandableDetailsSection(
            title = posText(Res.string.pos_admin_device_details_en, Res.string.pos_admin_device_details_ar),
            initiallyExpanded = false,
        ) {
            ReviewField(posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar), device.deviceId.value)
            ReviewField(posText(Res.string.pos_admin_admission_revision_en, Res.string.pos_admin_admission_revision_ar), device.revision.value.toString())
        }
    }
}

@Composable
private fun authenticationPurposeLabel(purpose: AuthenticationPurpose): String = when (purpose) {
    AuthenticationPurpose.INTERACTIVE -> posText(Res.string.pos_w12_b6_adm_purpose_interactive_en, Res.string.pos_w12_b6_adm_purpose_interactive_ar)
    AuthenticationPurpose.PRIVILEGED_APPROVAL -> posText(Res.string.pos_w12_b6_adm_purpose_approval_en, Res.string.pos_w12_b6_adm_purpose_approval_ar)
    AuthenticationPurpose.PREPARED_LOCAL_RECOVERY -> posText(Res.string.pos_w12_b6_adm_purpose_recovery_en, Res.string.pos_w12_b6_adm_purpose_recovery_ar)
    AuthenticationPurpose.SERVICE -> posText(Res.string.pos_w12_b6_adm_purpose_service_en, Res.string.pos_w12_b6_adm_purpose_service_ar)
}

@Composable
internal fun RetainedSession(
    session: LocalSessionRecord,
    view: LocalAdministrationView,
    state: LocalAdministrationWorkspace,
    controller: LocalAdministrationController,
    token: NavigationToken,
    onRevokeSession: ((DomainId) -> Unit)? = null,
) {
    val shortSessionRef = BilingualRtlFormatting.isolateCode("…${session.sessionId.value.takeLast(6)}")
    val sessionTitle = posText(
        Res.string.pos_w12_b6_adm_session_short_en,
        Res.string.pos_w12_b6_adm_session_short_ar,
        shortSessionRef,
    )
    PosCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = sessionTitle,
                subtitle = authenticationPurposeLabel(session.authenticationPurpose),
            )
            StatusPill(
                text = if (session.status == SessionStatus.ACTIVE) {
                    posText(Res.string.pos_admin_retained_active_en, Res.string.pos_admin_retained_active_ar)
                } else {
                    posText(Res.string.pos_admin_revoked_en, Res.string.pos_admin_revoked_ar)
                },
                caution = session.status != SessionStatus.ACTIVE,
            )
        }
        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b6_adm_session_details_en, Res.string.pos_w12_b6_adm_session_details_ar),
            initiallyExpanded = false,
        ) {
            ReviewField(posText(Res.string.pos_admin_session_en, Res.string.pos_admin_session_ar), session.sessionId.value)
            ReviewField(posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar), session.deviceId.value)
            ReviewField(posText(Res.string.pos_admin_original_generation_en, Res.string.pos_admin_original_generation_ar), session.generation.value.toString())
            ReviewField(
                posText(Res.string.pos_admin_authentication_purpose_code_en, Res.string.pos_admin_authentication_purpose_code_ar),
                authenticationPurposeLabel(session.authenticationPurpose),
                code = false,
            )
        }
        if (session.status == SessionStatus.ACTIVE) {
            OutlinedButton(
                onClick = {
                    if (onRevokeSession != null) {
                        onRevokeSession(session.sessionId)
                    } else {
                        controller.prepare(LocalAdministrationAction.REVOKE_SESSION, view, token, session.sessionId)
                    }
                },
                enabled = state.canPrepare,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(posText(Res.string.pos_w12_b6_adm_sign_out_session_en, Res.string.pos_w12_b6_adm_sign_out_session_ar))
            }
        }
    }
}

