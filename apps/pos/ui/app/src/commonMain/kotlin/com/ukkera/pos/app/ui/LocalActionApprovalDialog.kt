package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

@Composable
private fun approvalActionHumanLabel(action: LocalAction): String = when (action) {
    LocalAction.ARRIVAL_RECORD -> posText(Res.string.pos_w12_b2_action_arrival_record_en, Res.string.pos_w12_b2_action_arrival_record_ar)
    LocalAction.ARRIVAL_QUALIFY -> posText(Res.string.pos_w12_b2_action_arrival_qualify_en, Res.string.pos_w12_b2_action_arrival_qualify_ar)
    LocalAction.ARRIVAL_REJECT -> posText(Res.string.pos_w12_b2_action_arrival_reject_en, Res.string.pos_w12_b2_action_arrival_reject_ar)
    LocalAction.ARRIVAL_DISPATCH -> posText(Res.string.pos_w12_b2_action_arrival_dispatch_en, Res.string.pos_w12_b2_action_arrival_dispatch_ar)
    else -> posText(Res.string.pos_w12_b2_action_protected_branch_en, Res.string.pos_w12_b2_action_protected_branch_ar)
}

@Composable
private fun approvalRefusalHumanText(reason: LocalActionApprovalRefusal): String = when (reason) {
    LocalActionApprovalRefusal.AUTHORIZATION_REFUSED -> posText(Res.string.pos_w12_b2_approval_refusal_auth_en, Res.string.pos_w12_b2_approval_refusal_auth_ar)
    LocalActionApprovalRefusal.THROTTLED -> posText(Res.string.pos_w12_b2_approval_refusal_throttled_en, Res.string.pos_w12_b2_approval_refusal_throttled_ar)
    LocalActionApprovalRefusal.CONFIRMATION_CHANGED -> posText(Res.string.pos_w12_b2_approval_refusal_changed_en, Res.string.pos_w12_b2_approval_refusal_changed_ar)
}

@Composable
private fun approvalPhaseText(phase: LocalActionApprovalPhase): String = when (phase) {
    LocalActionApprovalPhase.PREVIEW_REQUIRED -> posText(Res.string.pos_workflow_review_required_en, Res.string.pos_workflow_review_required_ar)
    LocalActionApprovalPhase.READY_TO_CONFIRM -> posText(Res.string.pos_workflow_ready_for_explicit_confirmation_en, Res.string.pos_workflow_ready_for_explicit_confirmation_ar)
    LocalActionApprovalPhase.ISSUE_UNRESOLVED -> posText(Res.string.pos_workflow_issuance_unresolved_lookup_only_en, Res.string.pos_workflow_issuance_unresolved_lookup_only_ar)
    LocalActionApprovalPhase.ATTACHED -> posText(Res.string.pos_workflow_issued_separate_business_submission_en, Res.string.pos_workflow_issued_separate_business_submission_ar)
    LocalActionApprovalPhase.CONSUMED -> posText(Res.string.pos_workflow_consumed_recover_the_original_busine_en, Res.string.pos_workflow_consumed_recover_the_original_busine_ar)
    LocalActionApprovalPhase.REFUSED -> posText(Res.string.pos_workflow_approval_refused_en, Res.string.pos_workflow_approval_refused_ar)
    LocalActionApprovalPhase.RETIRE_UNRESOLVED -> posText(Res.string.pos_workflow_retirement_unresolved_lookup_only_en, Res.string.pos_workflow_retirement_unresolved_lookup_only_ar)
    LocalActionApprovalPhase.RETIRED -> posText(Res.string.pos_workflow_permanently_retired_en, Res.string.pos_workflow_permanently_retired_ar)
    LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED -> posText(Res.string.pos_workflow_retirement_request_not_accepted_expl_en, Res.string.pos_workflow_retirement_request_not_accepted_expl_ar)
}

@Composable
private fun retirementNoAdmissionText(reason: LocalActionApprovalRetirementNoAdmissionReason): String = when (reason) {
    LocalActionApprovalRetirementNoAdmissionReason.QUEUE_FULL -> posText(Res.string.pos_workflow_master_endpoint_queue_full_en, Res.string.pos_workflow_master_endpoint_queue_full_ar)
    LocalActionApprovalRetirementNoAdmissionReason.ENDPOINT_UNAVAILABLE -> posText(Res.string.pos_workflow_master_endpoint_unavailable_en, Res.string.pos_workflow_master_endpoint_unavailable_ar)
}

/** Separate local authentication, never a manager sign-in or a replacement cashier session. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalActionApprovalDialog(presentation: LocalActionApprovalPresentation, working: Boolean,
    controller: LocalWorkflowController, token: NavigationToken) {
    if (!controller.actionApprovalDisplayCurrent(token)) return
    val approval = presentation.approval
    val review = approval?.review
    val lookupEnabled = !working || controller.canLookupActionApprovalDuringRetirement(token)
    if (presentation.passwordEntry && presentation.confirmed && review != null) {
        ActionApproverPassword(presentation, controller, token)
        return
    }
    AlertDialog(
        modifier = Modifier.testTag(PosTestTags.APPROVAL_DIALOG),
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(20.dp),
        onDismissRequest = { if (!working) controller.closeActionApproval(token) },
        title = {
            Text(
                posText(Res.string.pos_w12_b2_approval_dialog_title_en, Res.string.pos_w12_b2_approval_dialog_title_ar),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PosFixedProgressSlot(visible = working)
                approval?.let { state ->
                    val isWarningPhase = state.phase in setOf(
                        LocalActionApprovalPhase.ISSUE_UNRESOLVED,
                        LocalActionApprovalPhase.RETIRE_UNRESOLVED,
                        LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED,
                        LocalActionApprovalPhase.PREVIEW_REQUIRED,
                    )
                    val isErrorPhase = state.phase == LocalActionApprovalPhase.REFUSED
                    StatusPill(
                        text = approvalPhaseText(state.phase),
                        info = state.phase == LocalActionApprovalPhase.READY_TO_CONFIRM,
                        caution = isWarningPhase,
                        error = isErrorPhase,
                    )
                }
                presentation.problem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-005", screen = "action.approval.dialog") }

                if (approval?.phase == LocalActionApprovalPhase.ATTACHED && !presentation.lookupRequired) {
                    Notice(
                        posText(Res.string.pos_w12_b2_approval_approved_banner_en, Res.string.pos_w12_b2_approval_approved_banner_ar),
                        info = true,
                    )
                }

                // Crisp 3-line plain-language summary: Action, Requested by, Summary values
                review?.let { rev ->
                    Surface(
                        color = SurfaceSubtle,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Outline),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    posText(Res.string.pos_w12_b2_approval_action_label_en, Res.string.pos_w12_b2_approval_action_label_ar),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Muted,
                                )
                                Text(
                                    approvalActionHumanLabel(rev.action),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    posText(Res.string.pos_w12_b2_approval_requested_by_en, Res.string.pos_w12_b2_approval_requested_by_ar),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Muted,
                                )
                                Text(
                                    posText(
                                        Res.string.pos_w12_b2_approval_requester_code_en,
                                        Res.string.pos_w12_b2_approval_requester_code_ar,
                                        BilingualRtlFormatting.isolateCode(rev.requestorId.value.take(8)),
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary,
                                )
                            }
                            HorizontalDivider(color = Outline)
                            Text(
                                posText(Res.string.pos_w12_b2_approval_summary_values_en, Res.string.pos_w12_b2_approval_summary_values_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                            )
                            RecordValues(rev.summary)
                        }
                    }
                    if (presentation.canConfirm) {
                        ConfirmRow(
                            posText(Res.string.pos_workflow_i_reviewed_this_exact_requester_acti_en, Res.string.pos_workflow_i_reviewed_this_exact_requester_acti_ar),
                            presentation.confirmed,
                            !working,
                        ) { checked -> controller.confirmActionApproval(checked, token) }
                    }
                }

                // Important plain-language alerts kept visible
                approval?.let { state ->
                    if (state.phase == LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED) {
                        state.retirementAttempt?.let { attempt ->
                            attempt.noAdmissionReason?.let { reason -> Text(retirementNoAdmissionText(reason), style = MaterialTheme.typography.bodySmall, color = Muted) }
                            Notice(posText(Res.string.pos_workflow_this_retirement_request_was_not_acce_en, Res.string.pos_workflow_this_retirement_request_was_not_acce_ar), caution = true, code = "POS-OPS-004", screen = "action.approval.dialog")
                            if (attempt.sequence == Long.MAX_VALUE) Notice(posText(Res.string.pos_workflow_no_further_retirement_invocation_can_en, Res.string.pos_workflow_no_further_retirement_invocation_can_ar), caution = true, code = "POS-OPS-003", screen = "action.approval.dialog")
                        }
                    }
                    if (state.retirement != null) {
                        Text(
                            posText(Res.string.pos_workflow_this_original_approval_is_permanentl_en, Res.string.pos_workflow_this_original_approval_is_permanentl_ar),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    }
                    if (state.phase == LocalActionApprovalPhase.RETIRED && state.retiredApprovals.size >= 16) {
                        Notice(posText(Res.string.pos_workflow_the_16_previous_approval_limit_has_b_en, Res.string.pos_workflow_the_16_previous_approval_limit_has_b_ar), caution = true, code = "POS-OPS-002", screen = "action.approval.dialog")
                    }
                    state.refusal?.let { reason ->
                        Text(
                            approvalRefusalHumanText(reason),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ErrorText,
                        )
                    }
                }
                if (presentation.lookupRequired) {
                    Notice(posText(Res.string.pos_workflow_the_issuance_or_retirement_outcome_i_en, Res.string.pos_workflow_the_issuance_or_retirement_outcome_i_ar), caution = true, code = "POS-OPS-001", screen = "action.approval.dialog")
                }

                Text(
                    posText(Res.string.pos_workflow_approval_does_not_submit_the_operati_en, Res.string.pos_workflow_approval_does_not_submit_the_operati_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )

                // All cryptographic / technical verification fields tucked inside collapsed disclosure
                ExpandableDetailsSection(
                    title = posText(Res.string.pos_w12_b2_approval_technical_details_en, Res.string.pos_w12_b2_approval_technical_details_ar),
                    subtitle = posText(Res.string.pos_w12_b2_approval_technical_details_sub_en, Res.string.pos_w12_b2_approval_technical_details_sub_ar),
                    initiallyExpanded = false,
                    tag = "action-approval-technical-details",
                ) {
                    IdentifierText(copy(Copy.OPERATION_ID), presentation.operationId.value)
                    approval?.let { state ->
                        state.approvalId?.let { id -> IdentifierText(posText(Res.string.pos_workflow_original_approval_id_en, Res.string.pos_workflow_original_approval_id_ar), id.value) }
                        state.approverId?.let { id -> IdentifierText(posText(Res.string.pos_workflow_actual_approver_en, Res.string.pos_workflow_actual_approver_ar), id.value) }
                        state.issuedAt?.let { time ->
                            IdentifierText(
                                posText(Res.string.pos_workflow_issuing_boot_elapsed_milliseconds_en, Res.string.pos_workflow_issuing_boot_elapsed_milliseconds_ar),
                                "${time.bootId.value} / ${time.elapsedMillis}",
                            )
                        }
                        state.expiresAt?.let { time ->
                            IdentifierText(
                                posText(Res.string.pos_workflow_expiry_boot_elapsed_milliseconds_en, Res.string.pos_workflow_expiry_boot_elapsed_milliseconds_ar),
                                "${time.bootId.value} / ${time.elapsedMillis}",
                            )
                        }
                        state.retirementAttempt?.let { attempt ->
                            IdentifierText(
                                posText(Res.string.pos_workflow_retirement_invocation_sequence_en, Res.string.pos_workflow_retirement_invocation_sequence_ar),
                                "${attempt.attemptId.value} / ${attempt.sequence}",
                            )
                        }
                        state.retirement?.let { retired ->
                            IdentifierText(posText(Res.string.pos_workflow_master_retirement_id_en, Res.string.pos_workflow_master_retirement_id_ar), retired.retirementId.value)
                            IdentifierText(posText(Res.string.pos_workflow_retired_original_digest_en, Res.string.pos_workflow_retired_original_digest_ar), retired.originalApprovalDigest.value)
                        }
                        state.retiredApprovals.forEach { previous ->
                            key(previous.approvalId.value) {
                                IdentifierText(
                                    posText(Res.string.pos_workflow_previous_retired_approval_actual_app_en, Res.string.pos_workflow_previous_retired_approval_actual_app_ar),
                                    "${previous.approvalId.value} / ${previous.approverId.value}",
                                )
                                IdentifierText(posText(Res.string.pos_workflow_previous_retirement_id_en, Res.string.pos_workflow_previous_retirement_id_ar), previous.retirement.retirementId.value)
                                previous.retirementAttempt?.let { attempt ->
                                    IdentifierText(
                                        posText(Res.string.pos_workflow_previous_retirement_invocation_seque_en, Res.string.pos_workflow_previous_retirement_invocation_seque_ar),
                                        "${attempt.attemptId.value} / ${attempt.sequence}",
                                    )
                                }
                            }
                        }
                    }
                    review?.let { rev ->
                        IdentifierText(
                            posText(Res.string.pos_workflow_original_requester_policy_revision_en, Res.string.pos_workflow_original_requester_policy_revision_ar),
                            "${rev.requestorId.value} / ${rev.requestorPolicyRevision.value}",
                        )
                        IdentifierText(posText(Res.string.pos_workflow_exact_action_en, Res.string.pos_workflow_exact_action_ar), rev.requirement.permission.action.name)
                        rev.requirement.binding?.let { binding ->
                            IdentifierText(
                                posText(Res.string.pos_workflow_target_expected_revision_en, Res.string.pos_workflow_target_expected_revision_ar),
                                "${binding.documentId.value} / ${binding.revision.value}",
                            )
                            IdentifierText(posText(Res.string.pos_admin_original_content_digest_en, Res.string.pos_admin_original_content_digest_ar), binding.payloadDigest.value)
                            IdentifierText(posText(Res.string.pos_workflow_reason_code_en, Res.string.pos_workflow_reason_code_ar), binding.reasonCode)
                        }
                        IdentifierText(posText(Res.string.pos_workflow_server_confirmation_digest_en, Res.string.pos_workflow_server_confirmation_digest_ar), rev.confirmationDigest.value)
                        ArrivalApprovalRule(rev.rule)
                    }
                    // Secondary retirement / status lookup controls tucked cleanly out of primary post-approval path
                    if (!presentation.lookupRequired && approval?.phase == LocalActionApprovalPhase.ATTACHED) {
                        HorizontalDivider(color = Outline)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TextButton(
                                onClick = { controller.lookupActionApproval(presentation.operationId, token) },
                                enabled = lookupEnabled,
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posText(Res.string.pos_workflow_look_up_original_approval_en, Res.string.pos_workflow_look_up_original_approval_ar))
                            }
                            TextButton(
                                onClick = { controller.retireActionApproval(token) },
                                enabled = !working,
                                colors = ButtonDefaults.textButtonColors(contentColor = ErrorText),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posText(Res.string.pos_w12_b2_approval_cancel_this_en, Res.string.pos_w12_b2_approval_cancel_this_ar))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (presentation.confirmed) {
                Button(
                    onClick = { controller.openActionApproverPassword(token) },
                    enabled = !working,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryEmerald,
                        contentColor = LocalUkkeraTokens.current.brand.actionOn,
                    ),
                    modifier = Modifier.touchTarget().testTag(PosTestTags.APPROVAL_CONFIRM_BUTTON),
                ) {
                    Text(posText(Res.string.pos_workflow_approver_authentication_en, Res.string.pos_workflow_approver_authentication_ar))
                }
            } else if (!presentation.lookupRequired && approval?.phase == LocalActionApprovalPhase.ATTACHED) {
                Button(
                    onClick = { controller.closeActionApproval(token) },
                    enabled = !working,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryEmerald,
                        contentColor = LocalUkkeraTokens.current.brand.actionOn,
                    ),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_w12_b2_approval_done_continue_en, Res.string.pos_w12_b2_approval_done_continue_ar))
                }
            } else if (!presentation.lookupRequired && approval?.phase == LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED) {
                Column {
                    TextButton(
                        onClick = { controller.retryActionApprovalRetirement(token) },
                        enabled = !working && presentation.canRetryRetirement,
                        modifier = Modifier.touchTarget(),
                    ) { Text(posText(Res.string.pos_workflow_retry_retirement_en, Res.string.pos_workflow_retry_retirement_ar)) }
                    TextButton(
                        onClick = { controller.lookupActionApproval(presentation.operationId, token) },
                        enabled = lookupEnabled,
                        modifier = Modifier.touchTarget(),
                    ) { Text(posText(Res.string.pos_workflow_look_up_original_approval_en, Res.string.pos_workflow_look_up_original_approval_ar)) }
                }
            } else if (!presentation.lookupRequired && approval?.phase == LocalActionApprovalPhase.RETIRED) {
                TextButton(
                    onClick = { controller.beginActionApprovalReplacement(token) },
                    enabled = !working,
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_start_a_separate_replacement_review_en, Res.string.pos_workflow_start_a_separate_replacement_review_ar)) }
            } else if (!presentation.lookupRequired && (approval == null || approval.phase == LocalActionApprovalPhase.REFUSED ||
                    approval.phase == LocalActionApprovalPhase.PREVIEW_REQUIRED ||
                    approval.phase == LocalActionApprovalPhase.READY_TO_CONFIRM && presentation.problem != null)) {
                TextButton(
                    onClick = { controller.refreshActionApproval(token) },
                    enabled = !working,
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_refresh_approval_review_en, Res.string.pos_workflow_refresh_approval_review_ar)) }
            } else if (approval != null || presentation.lookupRequired) {
                TextButton(
                    onClick = { controller.lookupActionApproval(presentation.operationId, token) },
                    enabled = lookupEnabled,
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_look_up_original_approval_en, Res.string.pos_workflow_look_up_original_approval_ar)) }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { controller.closeActionApproval(token) },
                enabled = !working,
                modifier = Modifier.touchTarget().testTag(PosTestTags.APPROVAL_DISMISS_BUTTON),
            ) { Text(copy(Copy.CLOSE)) }
        },
    )
}

@Composable
private fun ArrivalApprovalRule(rule: LocalArrivalRuleOptionV2) {
    IdentifierText(posText(Res.string.pos_workflow_selected_rule_en, Res.string.pos_workflow_selected_rule_ar), rule.ruleId.value)
    rule.ruleDetails?.let { details -> Text(details) }
    val route = rule.approvalRoute ?: return
    Text(posText(Res.string.pos_workflow_approval_mode_en, Res.string.pos_workflow_approval_mode_ar) + ": " + route.mode.name)
    if (route.mode == LocalArrivalApprovalModeV2.NAMED_SELF) Text(posText(Res.string.pos_workflow_requester_approver_equality_is_allow_en, Res.string.pos_workflow_requester_approver_equality_is_allow_ar))
    fun selector(value: LocalArrivalActorSelectionV2): String = when (value.mode) {
        LocalArrivalActorSelectionModeV2.CURRENT_BRANCH_GRANTEES -> "CURRENT_BRANCH_GRANTEES"
        LocalArrivalActorSelectionModeV2.NAMED_EMPLOYEES -> value.employeeIds.joinToString { it.value }
    }
    route.performers?.let { IdentifierText(posText(Res.string.pos_workflow_performers_en, Res.string.pos_workflow_performers_ar), selector(it)) }
    route.requesters?.let { IdentifierText(posText(Res.string.pos_workflow_requesters_en, Res.string.pos_workflow_requesters_ar), selector(it)) }
    route.approvers?.let { IdentifierText(posText(Res.string.pos_workflow_approvers_en, Res.string.pos_workflow_approvers_ar), selector(it)) }
    if (route.namedEmployeeIds.isNotEmpty()) IdentifierText(posText(Res.string.pos_workflow_named_equality_exception_en, Res.string.pos_workflow_named_equality_exception_ar),
        route.namedEmployeeIds.joinToString { it.value })
    Text(posText(Res.string.pos_workflow_document_count_en, Res.string.pos_workflow_document_count_ar) + ": ${rule.minimumDocuments}–${rule.maximumDocuments}")
    Text(posText(Res.string.pos_workflow_allowed_media_purposes_en, Res.string.pos_workflow_allowed_media_purposes_ar) +
        ": ${rule.media.joinToString { it.name }} / ${rule.purposes.joinToString { it.name }}")
    IdentifierText(posText(Res.string.pos_workflow_retention_class_revision_en, Res.string.pos_workflow_retention_class_revision_ar), rule.retention.choiceCode)
}

@Composable
private fun ActionApproverPassword(presentation: LocalActionApprovalPresentation, controller: LocalWorkflowController,
    token: NavigationToken) {
    // Transient, not saveable. OS/IME and immutable String buffers cannot be promised wiped.
    var login by remember(presentation.operationId) { mutableStateOf("") }
    var password by remember(presentation.operationId) { mutableStateOf("") }
    fun clear() { login = ""; password = "" }
    DisposableEffect(presentation.operationId) { onDispose { clear() } }
    AlertDialog(
        modifier = Modifier.testTag(PosTestTags.APPROVAL_DIALOG),
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(20.dp),
        onDismissRequest = { clear(); controller.closeActionApproverPassword(token) },
        title = { Text(posText(Res.string.pos_workflow_approver_s_own_local_account_en, Res.string.pos_workflow_approver_s_own_local_account_ar)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(posText(Res.string.pos_workflow_no_session_or_drawer_is_switched_cre_en, Res.string.pos_workflow_no_session_or_drawer_is_switched_cre_ar))
                OutlinedTextField(
                    value = login,
                    onValueChange = { if (it.length <= 128) login = it },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    label = { Text(posText(Res.string.pos_workflow_exact_local_login_en, Res.string.pos_workflow_exact_local_login_ar)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                PosPasswordField(
                    value = password,
                    onValueChange = { if (it.length <= 1024) password = it },
                    label = posText(Res.string.pos_workflow_password_en, Res.string.pos_workflow_password_ar),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val exactLogin = login
                    val input = password.toCharArray()
                    clear()
                    try { controller.issueActionApproval(exactLogin, input, token) } finally { input.fill('\u0000') }
                },
                enabled = login.isNotEmpty() && password.length in 4..1024,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryEmerald,
                    contentColor = LocalUkkeraTokens.current.brand.actionOn,
                ),
                modifier = Modifier.touchTarget().testTag(PosTestTags.APPROVAL_CONFIRM_BUTTON),
            ) {
                Text(posText(Res.string.pos_workflow_issue_this_approval_en, Res.string.pos_workflow_issue_this_approval_ar))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { clear(); controller.closeActionApproverPassword(token) },
                modifier = Modifier.touchTarget().testTag(PosTestTags.APPROVAL_DISMISS_BUTTON),
            ) {
                Text(copy(Copy.CLOSE))
            }
        },
    )
}
