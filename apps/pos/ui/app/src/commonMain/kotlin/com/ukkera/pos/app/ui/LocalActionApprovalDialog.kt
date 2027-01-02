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
import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import com.ukkera.pos.security.PurchasingEvidencePurposeV1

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
    LocalActionApprovalPhase.PREVIEW_REQUIRED -> posText(Res.string.pos_w17_mod_approval_phase_review_en, Res.string.pos_w17_mod_approval_phase_review_ar)
    LocalActionApprovalPhase.READY_TO_CONFIRM -> posText(Res.string.pos_w17_mod_approval_phase_ready_en, Res.string.pos_w17_mod_approval_phase_ready_ar)
    LocalActionApprovalPhase.ISSUE_UNRESOLVED -> posText(Res.string.pos_w17_mod_approval_phase_checking_en, Res.string.pos_w17_mod_approval_phase_checking_ar)
    LocalActionApprovalPhase.ATTACHED -> posText(Res.string.pos_w17_mod_approval_phase_approved_en, Res.string.pos_w17_mod_approval_phase_approved_ar)
    LocalActionApprovalPhase.CONSUMED -> posText(Res.string.pos_w17_mod_approval_phase_used_en, Res.string.pos_w17_mod_approval_phase_used_ar)
    LocalActionApprovalPhase.REFUSED -> posText(Res.string.pos_w17_mod_approval_phase_declined_en, Res.string.pos_w17_mod_approval_phase_declined_ar)
    LocalActionApprovalPhase.RETIRE_UNRESOLVED -> posText(Res.string.pos_w17_mod_approval_phase_checking_en, Res.string.pos_w17_mod_approval_phase_checking_ar)
    LocalActionApprovalPhase.RETIRED -> posText(Res.string.pos_w17_mod_approval_phase_cancelled_en, Res.string.pos_w17_mod_approval_phase_cancelled_ar)
    LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED -> posText(Res.string.pos_w17_mod_approval_phase_checking_en, Res.string.pos_w17_mod_approval_phase_checking_ar)
}

@Composable
private fun retirementNoAdmissionText(reason: LocalActionApprovalRetirementNoAdmissionReason): String = when (reason) {
    LocalActionApprovalRetirementNoAdmissionReason.QUEUE_FULL -> posText(Res.string.pos_workflow_master_endpoint_queue_full_en, Res.string.pos_workflow_master_endpoint_queue_full_ar)
    LocalActionApprovalRetirementNoAdmissionReason.ENDPOINT_UNAVAILABLE -> posText(Res.string.pos_workflow_master_endpoint_unavailable_en, Res.string.pos_workflow_master_endpoint_unavailable_ar)
}

/** Separate local authentication, never a manager sign-in or a replacement cashier session. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalActionApprovalDialog(
    presentation: LocalActionApprovalPresentation,
    working: Boolean,
    controller: LocalWorkflowController,
    token: NavigationToken,
) {
    if (!controller.actionApprovalDisplayCurrent(token)) return
    val approval = presentation.approval
    val review = approval?.review
    val lookupEnabled = !working || controller.canLookupActionApprovalDuringRetirement(token)
    if (presentation.passwordEntry && presentation.confirmed && review != null) {
        ActionApproverPassword(presentation, controller, token)
        return
    }

    val technicalEntries = buildList {
        add(PosTechnicalDetailEntry(copy(Copy.OPERATION_ID), presentation.operationId.value))
        approval?.let { state ->
            state.approvalId?.let { id ->
                add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_original_approval_id_en, Res.string.pos_workflow_original_approval_id_ar), id.value))
            }
            state.approverId?.let { id ->
                add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_actual_approver_en, Res.string.pos_workflow_actual_approver_ar), id.value))
            }
            state.retirementAttempt?.let { attempt ->
                add(
                    PosTechnicalDetailEntry(
                        posText(Res.string.pos_workflow_retirement_invocation_sequence_en, Res.string.pos_workflow_retirement_invocation_sequence_ar),
                        "${attempt.attemptId.value} / ${attempt.sequence}",
                    ),
                )
            }
            state.retirement?.let { retired ->
                add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_master_retirement_id_en, Res.string.pos_workflow_master_retirement_id_ar), retired.retirementId.value))
                add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_retired_original_digest_en, Res.string.pos_workflow_retired_original_digest_ar), retired.originalApprovalDigest.value))
            }
            state.retiredApprovals.forEach { previous ->
                add(
                    PosTechnicalDetailEntry(
                        posText(Res.string.pos_workflow_previous_retired_approval_actual_app_en, Res.string.pos_workflow_previous_retired_approval_actual_app_ar),
                        "${previous.approvalId.value} / ${previous.approverId.value}",
                    ),
                )
                add(
                    PosTechnicalDetailEntry(
                        posText(Res.string.pos_workflow_previous_retirement_id_en, Res.string.pos_workflow_previous_retirement_id_ar),
                        previous.retirement.retirementId.value,
                    ),
                )
                previous.retirementAttempt?.let { attempt ->
                    add(
                        PosTechnicalDetailEntry(
                            posText(Res.string.pos_workflow_previous_retirement_invocation_seque_en, Res.string.pos_workflow_previous_retirement_invocation_seque_ar),
                            "${attempt.attemptId.value} / ${attempt.sequence}",
                        ),
                    )
                }
            }
        }
        review?.let { rev ->
            add(
                PosTechnicalDetailEntry(
                    posText(Res.string.pos_workflow_original_requester_policy_revision_en, Res.string.pos_workflow_original_requester_policy_revision_ar),
                    "${rev.requestorId.value} / ${rev.requestorPolicyRevision.value}",
                ),
            )
            add(
                PosTechnicalDetailEntry(
                    posText(Res.string.pos_workflow_exact_action_en, Res.string.pos_workflow_exact_action_ar),
                    rev.requirement.permission.action.name,
                ),
            )
            rev.requirement.binding?.let { binding ->
                add(
                    PosTechnicalDetailEntry(
                        posText(Res.string.pos_workflow_target_expected_revision_en, Res.string.pos_workflow_target_expected_revision_ar),
                        "${binding.documentId.value} / ${binding.revision.value}",
                    ),
                )
                add(
                    PosTechnicalDetailEntry(
                        posText(Res.string.pos_admin_original_content_digest_en, Res.string.pos_admin_original_content_digest_ar),
                        binding.payloadDigest.value,
                    ),
                )
                add(
                    PosTechnicalDetailEntry(
                        posText(Res.string.pos_workflow_reason_code_en, Res.string.pos_workflow_reason_code_ar),
                        binding.reasonCode,
                    ),
                )
            }
            add(
                PosTechnicalDetailEntry(
                    posText(Res.string.pos_workflow_server_confirmation_digest_en, Res.string.pos_workflow_server_confirmation_digest_ar),
                    rev.confirmationDigest.value,
                ),
            )
        }
    }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!working) controller.closeActionApproval(token) },
        title = posText(Res.string.pos_w12_b2_approval_dialog_title_en, Res.string.pos_w12_b2_approval_dialog_title_ar),
        modifier = Modifier.testTag(PosTestTags.APPROVAL_DIALOG),
        headerActions = {
            PosInfoDetailsButton(
                title = posText(Res.string.pos_w12_b2_approval_technical_details_en, Res.string.pos_w12_b2_approval_technical_details_ar),
                subtitle = posText(Res.string.pos_w12_b2_approval_technical_details_sub_en, Res.string.pos_w12_b2_approval_technical_details_sub_ar),
                entries = technicalEntries,
                closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
                copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
                testTag = "action-approval-technical-details",
                extraContent = if (review != null || approval?.issuedAt != null || approval?.expiresAt != null) {
                    {
                        review?.let { rev ->
                            ArrivalApprovalRule(rev.rule)
                        }
                        if (approval.issuedAt != null || approval.expiresAt != null) {
                            ExpandableDetailsSection(
                                title = posText(
                                    Res.string.pos_w19_shared_approval_clock_diagnostics_en,
                                    Res.string.pos_w19_shared_approval_clock_diagnostics_ar,
                                ),
                                initiallyExpanded = false,
                            ) {
                                approval.issuedAt?.let { time ->
                                    IdentifierText(
                                        posText(Res.string.pos_workflow_issuing_boot_elapsed_milliseconds_en, Res.string.pos_workflow_issuing_boot_elapsed_milliseconds_ar),
                                        "${time.bootId.value} / ${time.elapsedMillis}",
                                    )
                                }
                                approval.expiresAt?.let { time ->
                                    IdentifierText(
                                        posText(Res.string.pos_workflow_expiry_boot_elapsed_milliseconds_en, Res.string.pos_workflow_expiry_boot_elapsed_milliseconds_ar),
                                        "${time.bootId.value} / ${time.elapsedMillis}",
                                    )
                                }
                            }
                        }
                    }
                } else null,
            )
        },
        footer = {
            PosSecondaryButton(
                text = copy(Copy.CLOSE),
                onClick = { controller.closeActionApproval(token) },
                enabled = !working,
                modifier = Modifier.testTag(PosTestTags.APPROVAL_DISMISS_BUTTON),
            )
            if (presentation.confirmed) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_approver_authentication_en, Res.string.pos_workflow_approver_authentication_ar),
                    onClick = { controller.openActionApproverPassword(token) },
                    enabled = !working,
                    glyph = Glyph.SHIELD,
                    modifier = Modifier.testTag(PosTestTags.APPROVAL_CONFIRM_BUTTON),
                )
            } else if (!presentation.lookupRequired && approval?.phase == LocalActionApprovalPhase.ATTACHED) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w12_b2_approval_done_continue_en, Res.string.pos_w12_b2_approval_done_continue_ar),
                    onClick = { controller.closeActionApproval(token) },
                    enabled = !working,
                    glyph = Glyph.CHECK,
                )
            } else if (!presentation.lookupRequired && approval?.phase == LocalActionApprovalPhase.RETIRE_RETRY_REQUIRED) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_workflow_look_up_original_approval_en, Res.string.pos_workflow_look_up_original_approval_ar),
                    onClick = { controller.lookupActionApproval(presentation.operationId, token) },
                    enabled = lookupEnabled,
                    glyph = Glyph.SEARCH,
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_retry_retirement_en, Res.string.pos_workflow_retry_retirement_ar),
                    onClick = { controller.retryActionApprovalRetirement(token) },
                    enabled = !working && presentation.canRetryRetirement,
                    glyph = Glyph.REFRESH,
                )
            } else if (!presentation.lookupRequired && approval?.phase == LocalActionApprovalPhase.RETIRED) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_start_a_separate_replacement_review_en, Res.string.pos_workflow_start_a_separate_replacement_review_ar),
                    onClick = { controller.beginActionApprovalReplacement(token) },
                    enabled = !working,
                )
            } else if (!presentation.lookupRequired && (approval == null || approval.phase == LocalActionApprovalPhase.REFUSED ||
                    approval.phase == LocalActionApprovalPhase.PREVIEW_REQUIRED ||
                    approval.phase == LocalActionApprovalPhase.READY_TO_CONFIRM && presentation.problem != null)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_workflow_refresh_approval_review_en, Res.string.pos_workflow_refresh_approval_review_ar),
                    onClick = { controller.refreshActionApproval(token) },
                    enabled = !working,
                    glyph = Glyph.REFRESH,
                )
            } else if (approval != null || presentation.lookupRequired) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_workflow_look_up_original_approval_en, Res.string.pos_workflow_look_up_original_approval_ar),
                    onClick = { controller.lookupActionApproval(presentation.operationId, token) },
                    enabled = lookupEnabled,
                    glyph = Glyph.SEARCH,
                )
            }
        },
    ) {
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

            // Crisp plain-language summary: Action, Requested by staff member, Summary values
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
                                    Res.string.pos_w17_mod_requested_by_staff_en,
                                    Res.string.pos_w17_mod_requested_by_staff_ar,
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
}

@Composable
private fun approvalRouteModeText(mode: LocalArrivalApprovalModeV2): String = when (mode) {
    LocalArrivalApprovalModeV2.DIRECT -> posText(Res.string.pos_w18_appr_mode_direct_en, Res.string.pos_w18_appr_mode_direct_ar)
    LocalArrivalApprovalModeV2.SEPARATE -> posText(Res.string.pos_w18_appr_mode_separate_en, Res.string.pos_w18_appr_mode_separate_ar)
    LocalArrivalApprovalModeV2.NAMED_SELF -> posText(Res.string.pos_w18_appr_mode_named_self_en, Res.string.pos_w18_appr_mode_named_self_ar)
}

@Composable
private fun evidenceMediaText(media: PurchasingEvidenceMediaV1): String = when (media) {
    PurchasingEvidenceMediaV1.JPEG -> posText(Res.string.pos_w18_appr_media_jpeg_en, Res.string.pos_w18_appr_media_jpeg_ar, BilingualRtlFormatting.isolateCode("JPEG"))
    PurchasingEvidenceMediaV1.PNG -> posText(Res.string.pos_w18_appr_media_png_en, Res.string.pos_w18_appr_media_png_ar, BilingualRtlFormatting.isolateCode("PNG"))
    PurchasingEvidenceMediaV1.PDF -> posText(Res.string.pos_w18_appr_media_pdf_en, Res.string.pos_w18_appr_media_pdf_ar, BilingualRtlFormatting.isolateCode("PDF"))
}

@Composable
private fun evidencePurposeText(purpose: PurchasingEvidencePurposeV1): String = when (purpose) {
    PurchasingEvidencePurposeV1.SUPPLIER_DELIVERY -> posText(Res.string.pos_w18_appr_purpose_delivery_en, Res.string.pos_w18_appr_purpose_delivery_ar)
    PurchasingEvidencePurposeV1.OWNERSHIP_ATTESTATION -> posText(Res.string.pos_w18_appr_purpose_ownership_en, Res.string.pos_w18_appr_purpose_ownership_ar)
    PurchasingEvidencePurposeV1.INSPECTION -> posText(Res.string.pos_w18_appr_purpose_inspection_en, Res.string.pos_w18_appr_purpose_inspection_ar)
    PurchasingEvidencePurposeV1.PURCHASE_AGREEMENT -> posText(Res.string.pos_w18_appr_purpose_agreement_en, Res.string.pos_w18_appr_purpose_agreement_ar)
    PurchasingEvidencePurposeV1.SUPPLIER_INVOICE -> posText(Res.string.pos_w18_appr_purpose_invoice_en, Res.string.pos_w18_appr_purpose_invoice_ar)
    PurchasingEvidencePurposeV1.SUPPLIER_DISPATCH -> posText(Res.string.pos_w18_appr_purpose_dispatch_en, Res.string.pos_w18_appr_purpose_dispatch_ar)
    PurchasingEvidencePurposeV1.CLAIM_SUPPORT -> posText(Res.string.pos_w18_appr_purpose_claim_en, Res.string.pos_w18_appr_purpose_claim_ar)
}

@Composable
private fun ArrivalApprovalRule(rule: LocalArrivalRuleOptionV2) {
    IdentifierText(posText(Res.string.pos_workflow_selected_rule_en, Res.string.pos_workflow_selected_rule_ar), rule.ruleId.value)
    rule.ruleDetails?.let { details -> Text(details) }
    val route = rule.approvalRoute ?: return
    val branchStaffLabel = posText(Res.string.pos_w18_appr_branch_staff_en, Res.string.pos_w18_appr_branch_staff_ar)
    Text(posText(Res.string.pos_workflow_approval_mode_en, Res.string.pos_workflow_approval_mode_ar) + ": " + approvalRouteModeText(route.mode))
    if (route.mode == LocalArrivalApprovalModeV2.NAMED_SELF) Text(posText(Res.string.pos_workflow_requester_approver_equality_is_allow_en, Res.string.pos_workflow_requester_approver_equality_is_allow_ar))
    fun selector(value: LocalArrivalActorSelectionV2): String = when (value.mode) {
        LocalArrivalActorSelectionModeV2.CURRENT_BRANCH_GRANTEES -> branchStaffLabel
        LocalArrivalActorSelectionModeV2.NAMED_EMPLOYEES -> value.employeeIds.joinToString { it.value }
    }
    route.performers?.let { IdentifierText(posText(Res.string.pos_workflow_performers_en, Res.string.pos_workflow_performers_ar), selector(it)) }
    route.requesters?.let { IdentifierText(posText(Res.string.pos_workflow_requesters_en, Res.string.pos_workflow_requesters_ar), selector(it)) }
    route.approvers?.let { IdentifierText(posText(Res.string.pos_workflow_approvers_en, Res.string.pos_workflow_approvers_ar), selector(it)) }
    if (route.namedEmployeeIds.isNotEmpty()) IdentifierText(
        posText(Res.string.pos_workflow_named_equality_exception_en, Res.string.pos_workflow_named_equality_exception_ar),
        route.namedEmployeeIds.joinToString { it.value },
    )
    val language = LocalAppLanguage.current
    Text(
        posText(Res.string.pos_workflow_document_count_en, Res.string.pos_workflow_document_count_ar) +
            ": ${language.digits(rule.minimumDocuments.toString())}–${language.digits(rule.maximumDocuments.toString())}",
    )
    val mediaLabels = rule.media.map { evidenceMediaText(it) }.joinToString(", ")
    val purposeLabels = rule.purposes.map { evidencePurposeText(it) }.joinToString(", ")
    Text(
        posText(Res.string.pos_workflow_allowed_media_purposes_en, Res.string.pos_workflow_allowed_media_purposes_ar) +
            ": $mediaLabels / $purposeLabels",
    )
    IdentifierText(posText(Res.string.pos_workflow_retention_class_revision_en, Res.string.pos_workflow_retention_class_revision_ar), rule.retention.choiceCode)
}

@Composable
private fun ActionApproverPassword(
    presentation: LocalActionApprovalPresentation,
    controller: LocalWorkflowController,
    token: NavigationToken,
) {
    // Transient, not saveable. OS/IME and immutable String buffers cannot be promised wiped.
    var login by remember(presentation.operationId) { mutableStateOf("") }
    var password by remember(presentation.operationId) { mutableStateOf("") }
    fun clear() { login = ""; password = "" }
    DisposableEffect(presentation.operationId) { onDispose { clear() } }
    PosModalSheet(
        visible = true,
        onDismissRequest = { clear(); controller.closeActionApproverPassword(token) },
        title = posText(Res.string.pos_workflow_approver_s_own_local_account_en, Res.string.pos_workflow_approver_s_own_local_account_ar),
        modifier = Modifier.testTag(PosTestTags.APPROVAL_DIALOG),
        footer = {
            PosSecondaryButton(
                text = copy(Copy.CLOSE),
                onClick = { clear(); controller.closeActionApproverPassword(token) },
                modifier = Modifier.testTag(PosTestTags.APPROVAL_DISMISS_BUTTON),
            )
            PosPrimaryButton(
                text = posText(Res.string.pos_workflow_issue_this_approval_en, Res.string.pos_workflow_issue_this_approval_ar),
                onClick = {
                    val exactLogin = login
                    val input = password.toCharArray()
                    clear()
                    try { controller.issueActionApproval(exactLogin, input, token) } finally { input.fill('\u0000') }
                },
                enabled = login.isNotEmpty() && password.length in 4..1024,
                glyph = Glyph.CHECK,
                modifier = Modifier.testTag(PosTestTags.APPROVAL_CONFIRM_BUTTON),
            )
        },
    ) {
        Text(
            posText(Res.string.pos_workflow_no_session_or_drawer_is_switched_cre_en, Res.string.pos_workflow_no_session_or_drawer_is_switched_cre_ar),
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
        )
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
}
