package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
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
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.LocalAccountSummary
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalAdministrationView
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalSessionRecord
import com.ukkera.pos.security.SessionStatus
import com.ukkera.pos.types.DomainId

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountDirectoryRow(
    account: LocalAccountSummary,
    enabled: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val staffFallback = posText(Res.string.pos_w17_adm_staff_member_fallback_en, Res.string.pos_w17_adm_staff_member_fallback_ar)
    val displayTitle = sanitizeDisplayTitle(account.login.value, staffFallback)
    val empIdLabel = posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar)
    val statusLabel = posText(Res.string.pos_admin_account_status_en, Res.string.pos_admin_account_status_ar)
    val statusVal = if (account.enabled) {
        posText(Res.string.pos_admin_enabled_en, Res.string.pos_admin_enabled_ar)
    } else {
        posText(Res.string.pos_admin_disabled_en, Res.string.pos_admin_disabled_ar)
    }
    val credLabel = posText(Res.string.pos_admin_credential_en, Res.string.pos_admin_credential_ar)
    val credVal = if (account.credentialPresent) {
        posText(Res.string.pos_admin_password_set_en, Res.string.pos_admin_password_set_ar)
    } else {
        posText(Res.string.pos_admin_activation_required_en, Res.string.pos_admin_activation_required_ar)
    }
    val policyRevLabel = posText(Res.string.pos_admin_policy_revision_en, Res.string.pos_admin_policy_revision_ar)
    val infoEntries = remember(account, language, empIdLabel, statusLabel, statusVal, credLabel, credVal, policyRevLabel) {
        listOf(
            PosTechnicalDetailEntry(empIdLabel, account.actorId.value),
            PosTechnicalDetailEntry(statusLabel, statusVal, monospace = false),
            PosTechnicalDetailEntry(credLabel, credVal, monospace = false),
            PosTechnicalDetailEntry(policyRevLabel, language.digits(account.policyRevision.value.toString()), monospace = false),
        )
    }

    PosListCard(
        title = displayTitle,
        subtitle = BilingualRtlFormatting.isolateCode("@${account.login.value}"),
        titleFallback = staffFallback,
        onClick = onOpen,
        enabled = enabled,
        showChevron = true,
        leadingContent = {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = if (account.enabled) tokens.brand.container else tokens.surface.sunken,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    PosIcon(
                        glyph = Glyph.PERSON,
                        tint = if (account.enabled) tokens.brand.action else tokens.text.secondary,
                        size = 20.dp,
                    )
                }
            }
        },
        infoDetailsTitle = posText(Res.string.pos_w18_adm_account_info_title_en, Res.string.pos_w18_adm_account_info_title_ar),
        infoDetailsSubtitle = displayTitle,
        infoDetailsEntries = infoEntries,
        supportingContent = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AccountStatusPills(account)
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun AccountStatusPills(account: LocalAccountSummary) {
    StatusPill(
        text = if (account.enabled) {
            posText(Res.string.pos_admin_enabled_en, Res.string.pos_admin_enabled_ar)
        } else {
            posText(Res.string.pos_admin_disabled_en, Res.string.pos_admin_disabled_ar)
        },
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
internal fun AccountDetailHeader(
    account: LocalAccountSummary,
    extraDetailEntries: List<PosTechnicalDetailEntry> = emptyList(),
    extraDetailContent: (@Composable ColumnScope.() -> Unit)? = null,
    trailingActions: (@Composable () -> Unit)? = null,
) {
    val language = LocalAppLanguage.current
    val staffFallback = posText(Res.string.pos_w17_adm_staff_member_fallback_en, Res.string.pos_w17_adm_staff_member_fallback_ar)
    val displayName = sanitizeDisplayTitle(account.login.value, staffFallback)
    val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val empIdLabel = posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar)
    val statusLabel = posText(Res.string.pos_admin_account_status_en, Res.string.pos_admin_account_status_ar)
    val statusVal = if (account.enabled) {
        posText(Res.string.pos_admin_enabled_en, Res.string.pos_admin_enabled_ar)
    } else {
        posText(Res.string.pos_admin_disabled_en, Res.string.pos_admin_disabled_ar)
    }
    val credLabel = posText(Res.string.pos_admin_credential_en, Res.string.pos_admin_credential_ar)
    val credVal = if (account.credentialPresent) {
        posText(Res.string.pos_admin_present_secret_never_displayed_en, Res.string.pos_admin_present_secret_never_displayed_ar)
    } else {
        posText(Res.string.pos_admin_absent_activation_required_en, Res.string.pos_admin_absent_activation_required_ar)
    }
    val accRevLabel = posText(Res.string.pos_admin_account_revision_en, Res.string.pos_admin_account_revision_ar)
    val credRevLabel = posText(Res.string.pos_admin_credential_revision_en, Res.string.pos_admin_credential_revision_ar)
    val polRevLabel = posText(Res.string.pos_admin_policy_revision_en, Res.string.pos_admin_policy_revision_ar)
    val cfgRevLabel = posText(Res.string.pos_admin_authentication_configuration_revisio_en, Res.string.pos_admin_authentication_configuration_revisio_ar)
    val sessionsCountLabel = posText(Res.string.pos_admin_retained_active_session_count_not_to_en, Res.string.pos_admin_retained_active_session_count_not_to_ar)
    val detailEntries = remember(
        account,
        extraDetailEntries,
        language,
        empIdLabel,
        statusLabel,
        statusVal,
        credLabel,
        credVal,
        accRevLabel,
        credRevLabel,
        polRevLabel,
        cfgRevLabel,
        sessionsCountLabel,
    ) {
        buildList {
            add(PosTechnicalDetailEntry(empIdLabel, account.actorId.value))
            add(PosTechnicalDetailEntry(statusLabel, statusVal, monospace = false))
            add(PosTechnicalDetailEntry(credLabel, credVal, monospace = false))
            add(PosTechnicalDetailEntry(accRevLabel, language.digits(account.accountRevision.value.toString()), monospace = false))
            add(PosTechnicalDetailEntry(credRevLabel, language.digits(account.credentialRevision.value.toString()), monospace = false))
            add(PosTechnicalDetailEntry(polRevLabel, language.digits(account.policyRevision.value.toString()), monospace = false))
            add(PosTechnicalDetailEntry(cfgRevLabel, language.digits(account.configurationRevision.value.toString()), monospace = false))
            add(PosTechnicalDetailEntry(sessionsCountLabel, language.digits(account.activeSessionCount.toString()), monospace = false))
            addAll(extraDetailEntries)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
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
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CardHeading(
                title = displayName,
                subtitle = posText(
                    Res.string.pos_w18_adm_login_subtitle_en,
                    Res.string.pos_w18_adm_login_subtitle_ar,
                    BilingualRtlFormatting.isolateCode("@${account.login.value}"),
                ),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AccountStatusPills(account)
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosInfoDetailsButton(
                title = posText(Res.string.pos_w18_adm_account_info_title_en, Res.string.pos_w18_adm_account_info_title_ar),
                subtitle = posText(Res.string.pos_w18_adm_account_info_sub_en, Res.string.pos_w18_adm_account_info_sub_ar),
                entries = detailEntries,
                closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
                copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
                extraContent = extraDetailContent,
            )
            trailingActions?.invoke()
        }
    }
}

@Composable
internal fun DeviceSummary(
    device: LocalDeviceAdmission,
    selected: Boolean,
    index: Int? = null,
    extraDetailEntries: List<PosTechnicalDetailEntry> = emptyList(),
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val friendlyTitle = if (index != null) {
        posText(
            Res.string.pos_w17_adm_device_numbered_clean_en,
            Res.string.pos_w17_adm_device_numbered_clean_ar,
            language.digits((index + 1).toString()),
        )
    } else {
        posText(
            Res.string.pos_w17_adm_device_default_name_en,
            Res.string.pos_w17_adm_device_default_name_ar,
        )
    }
    val sortedCapabilities = remember(device.capabilities) { device.capabilities.sorted().joinToString("\n") }
    val devIdLabel = posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar)
    val revLabel = posText(Res.string.pos_admin_admission_revision_en, Res.string.pos_admin_admission_revision_ar)
    val pubKeyLabel = posText(Res.string.pos_admin_public_key_identifier_en, Res.string.pos_admin_public_key_identifier_ar)
    val absentLabel = posText(Res.string.pos_admin_absent_en, Res.string.pos_admin_absent_ar)
    val fpLabel = posText(Res.string.pos_admin_public_fingerprint_en, Res.string.pos_admin_public_fingerprint_ar)
    val absentFpLabel = posText(Res.string.pos_admin_absent_a50ad9_en, Res.string.pos_admin_absent_a50ad9_ar)
    val capLabel = posText(Res.string.pos_admin_declared_capability_codes_en, Res.string.pos_admin_declared_capability_codes_ar)
    val noneLabel = posText(Res.string.pos_admin_none_en, Res.string.pos_admin_none_ar)
    val deviceDetailEntries = remember(
        device,
        selected,
        sortedCapabilities,
        extraDetailEntries,
        language,
        devIdLabel,
        revLabel,
        pubKeyLabel,
        absentLabel,
        fpLabel,
        absentFpLabel,
        capLabel,
        noneLabel,
    ) {
        buildList {
            add(PosTechnicalDetailEntry(devIdLabel, device.deviceId.value))
            add(PosTechnicalDetailEntry(revLabel, language.digits(device.revision.value.toString()), monospace = false))
            if (selected) {
                add(PosTechnicalDetailEntry(pubKeyLabel, device.publicKeyIdentifier ?: absentLabel))
                add(PosTechnicalDetailEntry(fpLabel, device.publicFingerprint ?: absentFpLabel))
                add(PosTechnicalDetailEntry(capLabel, sortedCapabilities.ifEmpty { noneLabel }))
            }
            addAll(extraDetailEntries)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = CircleShape,
            color = if (device.admitted) tokens.brand.container else tokens.surface.sunken,
        ) {
            Box(contentAlignment = Alignment.Center) {
                PosIcon(
                    glyph = Glyph.DEVICES,
                    tint = if (device.admitted) tokens.brand.action else tokens.text.secondary,
                    size = 20.dp,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = friendlyTitle,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusPill(
                text = if (device.admitted) {
                    posText(Res.string.pos_admin_admitted_en, Res.string.pos_admin_admitted_ar)
                } else {
                    posText(Res.string.pos_admin_revoked_not_admitted_en, Res.string.pos_admin_revoked_not_admitted_ar)
                },
                caution = !device.admitted,
            )
        }
        PosInfoDetailsButton(
            title = posText(Res.string.pos_w18_adm_device_info_title_en, Res.string.pos_w18_adm_device_info_title_ar),
            subtitle = friendlyTitle,
            entries = deviceDetailEntries,
            closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
            copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
            copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
        )
    }
    if (selected) {
        Notice(
            posText(Res.string.pos_admin_admission_and_declared_capabilities_en, Res.string.pos_admin_admission_and_declared_capabilities_ar),
            info = true,
        )
    }
}

@Composable
internal fun authenticationPurposeLabel(purpose: AuthenticationPurpose): String = when (purpose) {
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
    val language = LocalAppLanguage.current
    val sessionTitle = authenticationPurposeLabel(session.authenticationPurpose)
    val sessLabel = posText(Res.string.pos_admin_session_en, Res.string.pos_admin_session_ar)
    val devLabel = posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar)
    val genLabel = posText(Res.string.pos_admin_original_generation_en, Res.string.pos_admin_original_generation_ar)
    val purposeLabel = posText(Res.string.pos_admin_authentication_purpose_code_en, Res.string.pos_admin_authentication_purpose_code_ar)
    val sessionEntries = remember(session, sessionTitle, language, sessLabel, devLabel, genLabel, purposeLabel) {
        listOf(
            PosTechnicalDetailEntry(sessLabel, session.sessionId.value),
            PosTechnicalDetailEntry(devLabel, session.deviceId.value),
            PosTechnicalDetailEntry(genLabel, language.digits(session.generation.value.toString()), monospace = false),
            PosTechnicalDetailEntry(purposeLabel, sessionTitle, monospace = false),
        )
    }

    PosCard(subtle = true, padding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CardHeading(title = sessionTitle)
                StatusPill(
                    text = if (session.status == SessionStatus.ACTIVE) {
                        posText(Res.string.pos_admin_retained_active_en, Res.string.pos_admin_retained_active_ar)
                    } else {
                        posText(Res.string.pos_admin_revoked_en, Res.string.pos_admin_revoked_ar)
                    },
                    caution = session.status != SessionStatus.ACTIVE,
                )
            }
            PosInfoDetailsButton(
                title = posText(Res.string.pos_w18_adm_session_info_title_en, Res.string.pos_w18_adm_session_info_title_ar),
                subtitle = sessionTitle,
                entries = sessionEntries,
                closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
                copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
            )
        }
        if (session.status == SessionStatus.ACTIVE) {
            PosSecondaryButton(
                text = posText(Res.string.pos_w12_b6_adm_sign_out_session_en, Res.string.pos_w12_b6_adm_sign_out_session_ar),
                onClick = {
                    if (onRevokeSession != null) {
                        onRevokeSession(session.sessionId)
                    } else {
                        controller.prepare(LocalAdministrationAction.REVOKE_SESSION, view, token, session.sessionId)
                    }
                },
                enabled = state.canPrepare,
                glyph = Glyph.EXIT,
            )
        }
    }
}
