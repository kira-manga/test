package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.posFilterChipColors
import com.ukkera.pos.app.ui.posText
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.delay

private val EMPLOYEE_LOGIN_REGEX = Regex("[a-z][a-z0-9._-]{2,63}")

/**
 * Paired-Client Employee Self-Registration card.
 * Automatically displays the branch info fetched from the connected Master (zero IP/port/company entry),
 * lets the employee choose username, password, and requested role, and waits for 1-click Manager approval.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClientEmployeeRegisterCard(
    controller: LocalSetupController,
    view: LocalSetupView,
    enabled: Boolean,
    onOpenSignIn: (() -> Unit)?,
    onClose: () -> Unit,
) {
    var displayName by remember { mutableStateOf("") }
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(LocalEmployeeRolePreset.CASHIER) }
    var submitted by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    val latestView by rememberUpdatedState(view)

    LaunchedEffect(view.work, view.clientRegistrationStatus, view.clientRegistrationError) {
        if (view.work == null) {
            submitting = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            password = ""
            confirm = ""
        }
    }

    LaunchedEffect(controller, view.clientRegistrationStatus, view.locked) {
        var waitMs = 2_000L
        while (latestView.clientRegistrationStatus == LocalSelfRegistrationStatus.PENDING && !latestView.locked) {
            delay(waitMs)
            val currentView = latestView
            if (currentView.clientRegistrationStatus == LocalSelfRegistrationStatus.PENDING &&
                !currentView.locked &&
                currentView.work == null
            ) {
                controller.refreshPendingEmployeeRegistrations()
            }
            waitMs = (waitMs * 2).coerceAtMost(15_000L)
        }
    }

    val branchTitle = view.clientRegistrationBranchInfo?.branchName
        ?: view.native?.branchName

    PosCard {
        when (view.clientRegistrationStatus) {
            LocalSelfRegistrationStatus.PENDING -> {
                SectionHeading(
                    title = posText(Res.string.pos_setup_waiting_manager_approval_en, Res.string.pos_setup_waiting_manager_approval_ar),
                    subtitle = posText(Res.string.pos_setup_waiting_manager_approval_sub_en, Res.string.pos_setup_waiting_manager_approval_sub_ar),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = PrimaryEmerald,
                    )
                    Text(
                        text = posText(Res.string.pos_w12_b1_checking_approval_en, Res.string.pos_w12_b1_checking_approval_ar),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                    )
                }
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b1_refresh_status_en, Res.string.pos_w12_b1_refresh_status_ar),
                    glyph = Glyph.REFRESH,
                    onClick = controller::refreshPendingEmployeeRegistrations,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_done_en, Res.string.pos_setup_done_ar),
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
            }
            LocalSelfRegistrationStatus.APPROVED -> {
                SectionHeading(
                    title = posText(Res.string.pos_setup_registration_approved_en, Res.string.pos_setup_registration_approved_ar),
                    subtitle = posText(Res.string.pos_setup_registration_approved_sub_en, Res.string.pos_setup_registration_approved_sub_ar),
                )
                onOpenSignIn?.let { signIn ->
                    PosPrimaryButton(
                        text = posText(Res.string.pos_setup_sign_in_as_employee_en, Res.string.pos_setup_sign_in_as_employee_ar),
                        onClick = signIn,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                    )
                }
            }
            LocalSelfRegistrationStatus.REJECTED -> {
                SectionHeading(
                    title = posText(Res.string.pos_setup_registration_rejected_en, Res.string.pos_setup_registration_rejected_ar),
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_submit_new_request_en, Res.string.pos_setup_submit_new_request_ar),
                    onClick = {
                        submitted = false
                        controller.clearClientEmployeeRegistration()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_done_en, Res.string.pos_setup_done_ar),
                    onClick = {
                        controller.clearClientEmployeeRegistration()
                        onClose()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
            }
            LocalSelfRegistrationStatus.EXPIRED -> {
                SectionHeading(
                    title = posText(Res.string.pos_setup_registration_expired_en, Res.string.pos_setup_registration_expired_ar),
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_submit_new_request_en, Res.string.pos_setup_submit_new_request_ar),
                    onClick = {
                        submitted = false
                        controller.clearClientEmployeeRegistration()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_done_en, Res.string.pos_setup_done_ar),
                    onClick = {
                        controller.clearClientEmployeeRegistration()
                        onClose()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
            }
            LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE -> {
                SectionHeading(
                    title = posText(Res.string.pos_w18_onb_solo_refusal_title_en, Res.string.pos_w18_onb_solo_refusal_title_ar),
                    subtitle = branchTitle,
                )
                Notice(
                    text = posText(Res.string.pos_w18_onb_solo_refusal_body_en, Res.string.pos_w18_onb_solo_refusal_body_ar),
                    caution = true,
                    code = "POS-PAIR-011",
                    screen = "client.employee.register.card",
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w18_onb_solo_refusal_retry_en, Res.string.pos_w18_onb_solo_refusal_retry_ar),
                    glyph = Glyph.REFRESH,
                    onClick = {
                        submitted = false
                        controller.clearClientEmployeeRegistration()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_done_en, Res.string.pos_setup_done_ar),
                    onClick = {
                        controller.clearClientEmployeeRegistration()
                        onClose()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                )
            }
            LocalSelfRegistrationStatus.USERNAME_TAKEN, null -> {
                SectionHeading(
                    title = posText(Res.string.pos_setup_register_account_en, Res.string.pos_setup_register_account_ar),
                    subtitle = branchTitle,
                )
                Text(
                    text = posText(Res.string.pos_setup_register_account_sub_en, Res.string.pos_setup_register_account_sub_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                val cleanLogin = login.trim().lowercase()
                val loginValid = EMPLOYEE_LOGIN_REGEX.matches(cleanLogin)
                SetupInput(
                    value = displayName,
                    change = { displayName = it },
                    label = posText(Res.string.pos_setup_employee_full_name_en, Res.string.pos_setup_employee_full_name_ar),
                    enabled = enabled,
                    maximum = 128,
                    error = if ((submitted || displayName.isNotEmpty()) && displayName.isBlank())
                        posText(Res.string.pos_setup_enter_a_name_en, Res.string.pos_setup_enter_a_name_ar) else null,
                )
                SetupInput(
                    value = login,
                    change = {
                        login = it.lowercase()
                        if (view.clientRegistrationError != null ||
                            view.clientRegistrationStatus == LocalSelfRegistrationStatus.USERNAME_TAKEN
                        ) {
                            controller.clearClientEmployeeRegistration()
                        }
                    },
                    label = posText(Res.string.pos_setup_employee_username_en, Res.string.pos_setup_employee_username_ar),
                    enabled = enabled,
                    maximum = 64,
                    error = if ((submitted || login.isNotEmpty()) && !loginValid)
                        posText(Res.string.pos_setup_use_3_64_characters_a_z_0_9_starting_en, Res.string.pos_setup_use_3_64_characters_a_z_0_9_starting_ar) else null,
                )
                SetupSecret(
                    value = password,
                    change = { password = it },
                    label = posText(Res.string.pos_setup_password_en, Res.string.pos_setup_password_ar),
                    enabled = enabled,
                    error = if (submitted && password.length < 6) {
                        posText(Res.string.pos_setup_at_least_characters_en, Res.string.pos_setup_at_least_characters_ar, 6)
                    } else {
                        passwordError(password, min = 6)
                    },
                )
                SetupSecret(
                    value = confirm,
                    change = { confirm = it },
                    label = posText(Res.string.pos_setup_confirm_password_en, Res.string.pos_setup_confirm_password_ar),
                    enabled = enabled,
                    error = if ((submitted || confirm.isNotEmpty()) && confirm != password)
                        posText(Res.string.pos_setup_passwords_must_match_en, Res.string.pos_setup_passwords_must_match_ar) else null,
                )
                Text(
                    text = posText(Res.string.pos_setup_requested_role_en, Res.string.pos_setup_requested_role_ar),
                    style = MaterialTheme.typography.labelLarge,
                    color = Muted,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LocalEmployeeRolePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = role == preset,
                            enabled = enabled,
                            onClick = { role = preset },
                            colors = posFilterChipColors(),
                            label = { Text(rolePresetLabel(preset)) },
                            modifier = Modifier.touchTarget(),
                        )
                    }
                }
                val errorText = view.clientRegistrationError?.let { LocalAppLanguage.current.text(it) }
                    ?: if (view.clientRegistrationStatus == LocalSelfRegistrationStatus.USERNAME_TAKEN) {
                        posText(Res.string.pos_setup_username_already_exists_en, Res.string.pos_setup_username_already_exists_ar)
                    } else null
                errorText?.let { Notice(it, caution = true, code = "POS-ADM-001", screen = "client.employee.register.card") }
                val ready = enabled && !submitting && displayName.isNotBlank() && loginValid && password.length in 6..256 && password == confirm
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_submit_registration_en, Res.string.pos_setup_submit_registration_ar),
                    onClick = {
                        if (submitting) return@PosPrimaryButton
                        submitted = true
                        if (!ready) return@PosPrimaryButton
                        submitting = true
                        val owned = password.toCharArray()
                        password = ""
                        confirm = ""
                        try {
                            controller.submitClientEmployeeRegistration(
                                displayName = displayName.trim(),
                                login = cleanLogin,
                                password = owned,
                                requestedRole = role,
                                requestedActions = emptySet(),
                            )
                        } finally {
                            owned.fill('\u0000')
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled && !submitting,
                )
            }
        }
    }
}

/**
 * 1-Click Manager approval card on Master for pending employee self-registration requests
 * submitted from paired Client devices. Zero Manager password re-prompt required.
 */
@Composable
internal fun MasterPendingEmployeeApprovalsCard(
    pending: List<LocalPendingEmployeeRegistrationView>,
    enabled: Boolean,
    onApprove: (DomainId, Set<SecurityAction>) -> Unit,
    onReject: (DomainId) -> Unit,
    inCard: Boolean = true,
) {
    val activePending = remember(pending) { pending.filter { it.status == LocalSelfRegistrationStatus.PENDING } }
    if (activePending.isEmpty()) return
    var inFlightIds by remember { mutableStateOf<Set<DomainId>>(emptySet()) }
    LaunchedEffect(activePending, enabled) {
        val activeIds = activePending.map { it.requestId }.toSet()
        inFlightIds = if (enabled) emptySet() else inFlightIds.intersect(activeIds)
    }
    val content: @Composable () -> Unit = {
        SectionHeading(
            title = posText(Res.string.pos_setup_pending_staff_approvals_en, Res.string.pos_setup_pending_staff_approvals_ar),
        )
        activePending.forEach { item ->
            key(item.requestId) {
                val itemInFlight = item.requestId in inFlightIds
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${item.displayName} (${item.login})",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(rolePresetLabel(item.requestedRole), info = true)
                    }
                    Text(
                        text = item.sourceDeviceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_setup_approve_1click_en, Res.string.pos_setup_approve_1click_ar),
                            onClick = {
                                if (item.requestId in inFlightIds) return@PosPrimaryButton
                                inFlightIds = inFlightIds + item.requestId
                                onApprove(item.requestId, item.requestedActions)
                            },
                            modifier = Modifier.weight(1f),
                            enabled = enabled && !itemInFlight,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_setup_reject_btn_en, Res.string.pos_setup_reject_btn_ar),
                            onClick = {
                                if (item.requestId in inFlightIds) return@PosSecondaryButton
                                inFlightIds = inFlightIds + item.requestId
                                onReject(item.requestId)
                            },
                            modifier = Modifier.weight(1f),
                            enabled = enabled && !itemInFlight,
                        )
                    }
                }
            }
        }
    }
    if (inCard) {
        PosCard { content() }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
        }
    }
}

@Composable
internal fun rolePresetLabel(role: LocalEmployeeRolePreset): String = when (role) {
    LocalEmployeeRolePreset.CASHIER -> posText(Res.string.pos_setup_preset_cashier_title_en, Res.string.pos_setup_preset_cashier_title_ar)
    LocalEmployeeRolePreset.INVENTORY -> posText(Res.string.pos_setup_preset_inventory_title_en, Res.string.pos_setup_preset_inventory_title_ar)
    LocalEmployeeRolePreset.RETURNS_REFUNDS -> posText(Res.string.pos_setup_preset_returns_title_en, Res.string.pos_setup_preset_returns_title_ar)
    LocalEmployeeRolePreset.MANAGER -> posText(Res.string.pos_setup_preset_manager_title_en, Res.string.pos_setup_preset_manager_title_ar)
}
