package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

internal fun logSetupUiAction(phase: LocalSetupPhase, action: String) {
    PosDiag.info(
        component = "setup.ui",
        event = "action_tapped",
        fields = mapOf("phase" to phase.name, "action" to action),
    )
}

internal fun shouldShowFreshPcRecoveryActions(view: LocalSetupView): Boolean =
    view.existingLocalRoleState != LocalSetupExistingRoleState.NONE

internal fun isSetupResetEnabled(view: LocalSetupView): Boolean =
    !view.locked && view.work == null &&
        view.phase !in setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED)

internal data class QuickStoreProgressUi(
    val activeStepIndex: Int,
    val stepNumber: Int,
    val totalSteps: Int = 5,
    val progressFraction: Float,
)

internal fun quickStoreProgressUi(step: Int?): QuickStoreProgressUi? {
    val raw = step ?: return null
    val activeIdx = raw.coerceIn(0, 4)
    val stepNumber = activeIdx + 1
    return QuickStoreProgressUi(
        activeStepIndex = activeIdx,
        stepNumber = stepNumber,
        totalSteps = 5,
        progressFraction = (stepNumber / 5f).coerceIn(0.1f, 1f),
    )
}

@Composable
internal fun RecoveryActions(controller: LocalSetupController, view: LocalSetupView, enabled: Boolean,
    clientOnly: Boolean, masterOnly: Boolean, onRequestResetRole: (() -> Unit)? = null) {
    when (view.phase) {
        LocalSetupPhase.CHOOSE_ROUTE -> {
            if (!shouldShowFreshPcRecoveryActions(view)) {
                Notice(
                    posText(
                        Res.string.pos_w14_setup_fresh_pc_no_prior_setup_en,
                        Res.string.pos_w14_setup_fresh_pc_no_prior_setup_ar,
                    ),
                    info = true,
                )
            } else {
                if (!clientOnly) {
                    SetupAction(
                        posText(Res.string.pos_setup_resume_company_setup_en, Res.string.pos_setup_resume_company_setup_ar),
                        enabled,
                    ) {
                        logSetupUiAction(view.phase, "inspect_original_company")
                        controller.inspectOriginalCompany()
                    }
                    SetupAction(
                        posText(Res.string.pos_setup_inspect_installation_en, Res.string.pos_setup_inspect_installation_ar),
                        enabled,
                    ) {
                        logSetupUiAction(view.phase, "inspect_original_installation")
                        controller.inspectOriginalInstallation()
                    }
                    SetupAction(
                        posText(Res.string.pos_setup_continue_first_account_en, Res.string.pos_setup_continue_first_account_ar),
                        enabled,
                    ) {
                        logSetupUiAction(view.phase, "open_original_first_account")
                        controller.openOriginalFirstAccount()
                    }
                }
                if (!masterOnly && controller.compositionProfile != null) {
                    SetupAction(
                        posText(Res.string.pos_setup_restore_device_pairing_en, Res.string.pos_setup_restore_device_pairing_ar),
                        enabled,
                    ) {
                        logSetupUiAction(view.phase, "restore_device_pairing")
                        controller.inspectOriginalFreshDeviceTarget()
                    }
                }
            }
        }
        LocalSetupPhase.ORIGINAL_COMPANY_PENDING ->
            SetupAction(posText(Res.string.pos_setup_resume_company_setup_en, Res.string.pos_setup_resume_company_setup_ar), enabled) {
                logSetupUiAction(view.phase, "resume_original_company")
                controller.resumeOriginalCompany()
            }
        LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED ->
            SetupAction(posText(Res.string.pos_setup_prepare_device_en, Res.string.pos_setup_prepare_device_ar), enabled) {
                logSetupUiAction(view.phase, "prepare_original_target")
                controller.prepareOriginalNativeTarget()
            }
        LocalSetupPhase.ORIGINAL_TARGET_RETAINED, LocalSetupPhase.ORIGINAL_RECEIPT_FOUND ->
            SetupAction(posText(Res.string.pos_setup_continue_first_account_en, Res.string.pos_setup_continue_first_account_ar), enabled) {
                logSetupUiAction(view.phase, "open_original_first_account")
                controller.openOriginalFirstAccount()
            }
        LocalSetupPhase.INSTALLATION_ACK_PENDING ->
            SetupAction(posText(Res.string.pos_setup_confirm_installation_en, Res.string.pos_setup_confirm_installation_ar), enabled) {
                logSetupUiAction(view.phase, "confirm_installation_ack")
                controller.resumeOriginalInstallationAcknowledgement()
            }
        LocalSetupPhase.INSTALLATION_RETAINED -> {
            if (view.firstClientEnrollmentAvailable) SetupAction(posText(Res.string.pos_setup_enroll_register_en, Res.string.pos_setup_enroll_register_ar),
                enabled) {
                logSetupUiAction(view.phase, "enroll_original_local_client")
                controller.enrollOriginalLocalClient()
            }
            if (view.firstClientEnrollmentContinuationAvailable) SetupAction(posText(Res.string.pos_setup_continue_enrollment_en, Res.string.pos_setup_continue_enrollment_ar),
                enabled) {
                logSetupUiAction(view.phase, "continue_original_local_client_enrollment")
                controller.continueOriginalLocalClientEnrollment()
            }
            if (view.localClientConnectionAvailable && !view.localClientConnected) {
                SetupAction(posText(Res.string.pos_setup_reopen_existing_journals_en, Res.string.pos_setup_reopen_existing_journals_ar), enabled) {
                    logSetupUiAction(view.phase, "reconnect_original_local_client")
                    controller.reconnectOriginalLocalClient()
                }
                SetupAction(posText(Res.string.pos_setup_recover_interrupted_write_en, Res.string.pos_setup_recover_interrupted_write_ar), enabled) {
                    logSetupUiAction(view.phase, "recover_original_local_client_writes")
                    controller.recoverOriginalLocalClientWrites()
                }
            }
            if (view.localClientConnected) {
                MasterBackupSection(view, controller, enabled, restore = false)
                StorageMaintenanceSection(view, controller, enabled)
                LifecycleAuthorityForm(posText(Res.string.pos_setup_stop_master_en, Res.string.pos_setup_stop_master_ar), controller::authenticateAndStopLocalMaster, enabled)
            }
        }
        else -> Unit
    }
    if (view.phase !in setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.NEW_COMPANY_DETAILS)) {
        SetupAction(posText(Res.string.pos_setup_check_original_installation_again_en, Res.string.pos_setup_check_original_installation_again_ar), enabled) {
            logSetupUiAction(view.phase, "refresh_original_status")
            controller.refreshOriginalStatus()
        }
    }
    if (view.lifecycleStopPending) LifecycleAuthorityForm(posText(Res.string.pos_setup_recover_stop_request_en, Res.string.pos_setup_recover_stop_request_ar),
        controller::authenticateAndStopLocalMaster, enabled)
    if (view.lifecycleStopped) {
        LifecycleAuthorityForm(posText(Res.string.pos_setup_resume_master_en, Res.string.pos_setup_resume_master_ar), controller::authenticateAndResumeLocalMaster, enabled)
        MasterBackupSection(view, controller, enabled, restore = true)
    }
    if (onRequestResetRole != null && view.phase !in setOf(LocalSetupPhase.CLOSED, LocalSetupPhase.CLOSING)) {
        SetupAction(
            posText(Res.string.pos_setup_reset_device_switch_role_en, Res.string.pos_setup_reset_device_switch_role_ar),
            isSetupResetEnabled(view),
        ) {
            logSetupUiAction(view.phase, "reset_device_role_request")
            onRequestResetRole()
        }
    }
}

internal fun setupWizardStepIndex(view: LocalSetupView): Int {
    view.quickStoreProgressStep?.let { return it.coerceIn(0, 4) }
    return when (view.phase) {
        LocalSetupPhase.CHOOSE_ROUTE,
        LocalSetupPhase.NEW_COMPANY_DETAILS,
        LocalSetupPhase.COMPANY_REVIEW,
        LocalSetupPhase.ORIGINAL_COMPANY_PENDING -> 0
        LocalSetupPhase.COMPANY_RETAINED,
        LocalSetupPhase.BRANCH_REVIEW,
        LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED,
        LocalSetupPhase.ORIGINAL_TARGET_RETAINED,
        LocalSetupPhase.ORIGINAL_RECEIPT_FOUND -> 1
        LocalSetupPhase.FIRST_ACCOUNT_DETAILS,
        LocalSetupPhase.FIRST_ACCOUNT_REVIEW,
        LocalSetupPhase.INSTALLATION_ACK_PENDING -> 2
        LocalSetupPhase.EMPLOYEE_ENROLLMENT,
        LocalSetupPhase.EMPLOYEE_POLICY,
        LocalSetupPhase.DEVICE_ADMISSION,
        LocalSetupPhase.FRESH_DEVICE_PAIRING -> 3
        LocalSetupPhase.INSTALLATION_RETAINED -> if (view.localClientConnected) 4 else 3
        LocalSetupPhase.ORIGINAL_UNRESOLVED -> when (view.work) {
            LocalSetupWork.INSTALLING_FIRST_ACCOUNT,
            LocalSetupWork.REVIEWING_FIRST_ACCOUNT,
            LocalSetupWork.ACKNOWLEDGING_ORIGINAL_INSTALLATION -> 2
            LocalSetupWork.CONNECTING_ORIGINAL_LOCAL_CLIENT,
            LocalSetupWork.STARTING_LAN_HOST -> 3
            LocalSetupWork.PREPARING_BRANCH,
            LocalSetupWork.RETAINING_PREPARATION,
            LocalSetupWork.PREPARING_ORIGINAL_TARGET,
            LocalSetupWork.OPENING_ORIGINAL_INSTALLATION -> 1
            else -> 0
        }
        LocalSetupPhase.CLOSING,
        LocalSetupPhase.CLOSED -> 0
    }
}

@Composable
private fun nameError(value: String, required: Boolean): String? = when {
    value.isBlank() && (required || value.isNotEmpty()) -> posText(Res.string.pos_setup_enter_a_name_en, Res.string.pos_setup_enter_a_name_ar)
    value.trim().any { it.code < 32 || it.code == 127 } -> posText(Res.string.pos_setup_remove_control_characters_en, Res.string.pos_setup_remove_control_characters_ar)
    else -> null
}

@Composable
internal fun passwordError(value: String, min: Int = 12): String? =
    if (value.isNotEmpty() && value.length < min) posText(Res.string.pos_setup_at_least_characters_en, Res.string.pos_setup_at_least_characters_ar, min) else null

@Composable
internal fun CompanyReview(
    review: LocalSetupCompanyReview,
    enabled: Boolean,
    complete: (DomainId, CharArray, CharArray) -> Unit,
) {
    var installerSecret by remember(review.reviewId) { mutableStateOf("") }
    var headSecret by remember(review.reviewId) { mutableStateOf("") }
    var confirmed by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId) { onDispose { installerSecret = ""; headSecret = ""; confirmed = false } }
    SectionHeading(review.companyName)
    Text(posText(Res.string.pos_setup_installer_en, Res.string.pos_setup_installer_ar) + " · ${review.installerName} (${review.installerLogin})")
    Text(posText(Res.string.pos_setup_company_head_en, Res.string.pos_setup_company_head_ar) + " · ${review.headName} (${review.headLogin})")
    ExpandableDetailsSection(posText(Res.string.pos_setup_company_details_en, Res.string.pos_setup_company_details_ar)) {
        ReviewField(posText(Res.string.pos_setup_organization_en, Res.string.pos_setup_organization_ar), review.organizationId.value)
        ReviewField(posText(Res.string.pos_setup_company_id_en, Res.string.pos_setup_company_id_ar), review.companyId.value)
        ReviewField(posText(Res.string.pos_setup_root_fingerprint_d4b74a_en, Res.string.pos_setup_root_fingerprint_d4b74a_ar), review.rootFingerprint)
        ReviewField(posText(Res.string.pos_setup_head_authority_en, Res.string.pos_setup_head_authority_ar), review.headAuthorityId.value)
        ReviewField(posText(Res.string.pos_setup_head_enrollment_en, Res.string.pos_setup_head_enrollment_ar), review.headEnrollmentId.value)
        Text(protectionText(review.protection))
        val sortedPurposes = remember(review.purposes) { review.purposes.sortedBy { it.name } }
        sortedPurposes.forEach {
            Text(when (it) {
                LocalCompanyHeadPurposeV1.POLICY_PUBLISH -> posText(Res.string.pos_setup_head_purpose_publish_local_policy_en, Res.string.pos_setup_head_purpose_publish_local_policy_ar)
                LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE ->
                    posText(Res.string.pos_setup_head_purpose_approve_the_complete_or_en, Res.string.pos_setup_head_purpose_approve_the_complete_or_ar)
            })
        }
    }
    val samePassword = installerSecret.isNotEmpty() && installerSecret == headSecret
    fun submit() {
        if (!enabled || !confirmed || samePassword || installerSecret.length !in 12..256 || headSecret.length !in 12..256) return
        val installer = installerSecret.toCharArray()
        val head = try { headSecret.toCharArray() }
        catch (failure: Throwable) { installer.fill('\u0000'); throw failure }
        installerSecret = ""; headSecret = ""; confirmed = false
        try { complete(review.reviewId, installer, head) }
        finally { installer.fill('\u0000'); head.fill('\u0000') }
    }
    SetupSecret(installerSecret, { installerSecret = it; confirmed = false },
        posText(Res.string.pos_setup_installer_password_en, Res.string.pos_setup_installer_password_ar), enabled, error = passwordError(installerSecret))
    SetupSecret(headSecret, { headSecret = it; confirmed = false },
        posText(Res.string.pos_admin_company_head_password_en, Res.string.pos_admin_company_head_password_ar), enabled, ::submit,
        if (samePassword) posText(Res.string.pos_setup_must_differ_from_installer_password_en, Res.string.pos_setup_must_differ_from_installer_password_ar)
        else passwordError(headSecret))
    Consent(posText(Res.string.pos_setup_the_company_head_can_approve_install_en, Res.string.pos_setup_the_company_head_can_approve_install_ar), confirmed, enabled) { confirmed = it }
    PosPrimaryButton(posText(Res.string.pos_setup_create_company_en, Res.string.pos_setup_create_company_ar), ::submit, Modifier.fillMaxWidth(),
        enabled && confirmed && !samePassword && installerSecret.length >= 12 && headSecret.length >= 12)
}

@Composable
internal fun BranchInputs(enabled: Boolean, prepare: (String) -> Unit) {
    var branch by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { branch = "" } }
    val error = nameError(branch, false)
    SetupInput(branch, { branch = it }, posText(Res.string.pos_setup_branch_name_en, Res.string.pos_setup_branch_name_ar), enabled, 160, error)
    PosPrimaryButton(posText(Res.string.pos_setup_continue_str_en, Res.string.pos_setup_continue_str_ar), { prepare(branch.trim()) }, Modifier.fillMaxWidth(),
        enabled && branch.isNotBlank() && error == null)
}

@Composable
private fun BranchDetails(review: LocalSetupBranchReview) {
    SectionHeading(posText(Res.string.pos_setup_original_branch_allocation_en, Res.string.pos_setup_original_branch_allocation_ar))
    ReviewField(posText(Res.string.pos_setup_branch_name_en, Res.string.pos_setup_branch_name_ar), review.branchName, code = false)
    ReviewField(posText(Res.string.pos_setup_root_fingerprint_d4b74a_en, Res.string.pos_setup_root_fingerprint_d4b74a_ar), review.rootFingerprint)
    ReviewField(posText(Res.string.pos_setup_organization_en, Res.string.pos_setup_organization_ar), review.organizationId.value)
    ReviewField(posText(Res.string.pos_setup_company_en, Res.string.pos_setup_company_ar), review.companyId.value)
    ReviewField(posText(Res.string.pos_setup_branch_en, Res.string.pos_setup_branch_ar), review.branchId.value)
    ReviewField(posText(Res.string.pos_setup_allocation_en, Res.string.pos_setup_allocation_ar), review.allocationId.value)
    ReviewField(posText(Res.string.pos_setup_installation_en, Res.string.pos_setup_installation_ar), review.installationId.value)
    ReviewField(posText(Res.string.pos_admin_device_en, Res.string.pos_admin_device_ar), review.deviceId.value)
    ReviewField(posText(Res.string.pos_setup_first_employee_id_en, Res.string.pos_setup_first_employee_id_ar), review.firstActorId.value)
    Text(protectionText(review.protection))
}

@Composable
internal fun BranchReview(review: LocalSetupBranchReview, installerLogin: String, enabled: Boolean,
    issue: (DomainId, CharArray) -> Unit) {
    var secret by remember(review.reviewId) { mutableStateOf("") }
    var confirmed by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId) { onDispose { secret = ""; confirmed = false } }
    SectionHeading(review.branchName)
    ExpandableDetailsSection(posText(Res.string.pos_setup_branch_details_en, Res.string.pos_setup_branch_details_ar)) { BranchDetails(review) }
    ReviewField(posText(Res.string.pos_setup_installer_login_en, Res.string.pos_setup_installer_login_ar), installerLogin)
    fun submit() {
        if (!enabled || !confirmed || secret.length !in 12..256) return
        val owned = secret.toCharArray()
        secret = ""; confirmed = false
        try { issue(review.reviewId, owned) }
        finally { owned.fill('\u0000') }
    }
    SetupSecret(secret, { secret = it; confirmed = false }, posText(Res.string.pos_setup_installer_password_en, Res.string.pos_setup_installer_password_ar),
        enabled, ::submit, passwordError(secret))
    Consent(posText(Res.string.pos_setup_set_up_this_device_for_this_branch_en, Res.string.pos_setup_set_up_this_device_for_this_branch_ar), confirmed, enabled) { confirmed = it }
    PosPrimaryButton(posText(Res.string.pos_setup_set_up_branch_en, Res.string.pos_setup_set_up_branch_ar), ::submit, Modifier.fillMaxWidth(),
        enabled && confirmed && secret.length >= 12)
}
