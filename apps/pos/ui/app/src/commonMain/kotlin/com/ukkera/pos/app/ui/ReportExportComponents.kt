package com.ukkera.pos.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalBranchReportAuditStage
import com.ukkera.pos.app.LocalBranchReportExportProgress
import com.ukkera.pos.app.LocalBranchReportExportRecord
import com.ukkera.pos.app.LocalBranchReportExportResult
import com.ukkera.pos.app.LocalBranchReportFilePhase
import com.ukkera.pos.app.LocalBranchReportFilePresence
import com.ukkera.pos.app.LocalBranchReportFileProblem
import com.ukkera.pos.app.LocalBranchReportSection
import com.ukkera.pos.app.resolveLocalBranchUtcOffsetMinutes
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*

@Composable
internal fun ReportExportResult(result: LocalBranchReportExportResult, enabled: Boolean, recover: (DomainId) -> Unit) {
    when (result) {
        LocalBranchReportExportResult.ChooserCancelled -> Notice(
            posText(Res.string.pos_reports_destination_selection_cancelled_no_r_en, Res.string.pos_reports_destination_selection_cancelled_no_r_ar),
        )
        is LocalBranchReportExportResult.Outcome -> ReportExportRecord(result.record, enabled, recover, detailed = true)
        is LocalBranchReportExportResult.AuditRecovered -> PosCard {
            Notice(
                posText(Res.string.pos_reports_original_audit_acknowledgement_recov_en, Res.string.pos_reports_original_audit_acknowledgement_recov_ar),
            )
            ReportScalar(posText(Res.string.pos_reports_original_export_id_en, Res.string.pos_reports_original_export_id_ar), result.exportId.value)
            result.originals.forEach { original ->
                key(original.operationId.value) {
                    ReportScalar(posText(Res.string.pos_reports_recovered_original_operation_id_en, Res.string.pos_reports_recovered_original_operation_id_ar), original.operationId.value)
                    Text(reportAuditStage(original.acknowledgement.stage), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
            Notice(localProblem(result.serviceProblem), caution = true, code = "POS-RPT-010", screen = "report.export.components")
        }
        is LocalBranchReportExportResult.Unavailable -> PosCard {
            result.serviceProblem?.let { Notice(localProblem(it), caution = true, code = "POS-RPT-009", screen = "report.export.components") }
            result.fileProblem?.let { Notice(reportFileProblem(it), caution = true, code = "POS-RPT-008", screen = "report.export.components") }
            Notice(
                posText(Res.string.pos_reports_a_stopped_or_unavailable_operation_i_en, Res.string.pos_reports_a_stopped_or_unavailable_operation_i_ar),
                caution = true, code = "POS-RPT-007", screen = "report.export.components")
            result.exportId?.let { id ->
                ReportScalar(posText(Res.string.pos_reports_original_export_id_en, Res.string.pos_reports_original_export_id_ar), id.value)
                OutlinedButton(
                    onClick = { recover(id) },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_reports_inspect_reconcile_this_original_expo_en, Res.string.pos_reports_inspect_reconcile_this_original_expo_ar))
                }
            }
        }
    }
}

@Composable
internal fun ReportExportRecord(record: LocalBranchReportExportRecord, enabled: Boolean, recover: (DomainId) -> Unit, detailed: Boolean) {
    val language = LocalAppLanguage.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    val receipt = record.receipt
    val cleanSuccess = receipt.phase == LocalBranchReportFilePhase.PUBLISHED && record.verifiedLocally && record.auditAcknowledged
    PosCard {
        CardHeading(
            title = if (cleanSuccess) {
                posText(
                    Res.string.pos_w12_b6_rpt_saved_file_title_en,
                    Res.string.pos_w12_b6_rpt_saved_file_title_ar,
                    BilingualRtlFormatting.isolateCode(receipt.fileName),
                )
            } else {
                posText(Res.string.pos_reports_local_file_and_audit_outcome_en, Res.string.pos_reports_local_file_and_audit_outcome_ar)
            },
            subtitle = if (cleanSuccess) {
                LocalBranchReportSection.entries
                    .firstOrNull { it.name == receipt.query.section }
                    ?.let { reportSectionTitle(it) }
                    ?: receipt.query.section
            } else {
                receipt.fileName
            },
        )
        Notice(
            reportExportOutcome(record),
            caution = !record.verifiedLocally || !record.auditAcknowledged,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, code = "POS-RPT-006", screen = "report.export.components")
        Text(
            if (receipt.query.selectedSaleId != null) {
                posText(Res.string.pos_reports_requested_coverage_exactly_one_selec_en, Res.string.pos_reports_requested_coverage_exactly_one_selec_ar)
            } else if (receipt.query.coverage == null) {
                posText(Res.string.pos_reports_requested_coverage_one_freshly_read_en, Res.string.pos_reports_requested_coverage_one_freshly_read_ar)
            } else {
                posText(Res.string.pos_reports_requested_coverage_complete_bounded_en, Res.string.pos_reports_requested_coverage_complete_bounded_ar)
            },
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
        Text(reportAuditStage(record.masterStage), style = MaterialTheme.typography.bodySmall, color = Muted)
        record.serviceProblem?.let { Notice(localProblem(it), caution = true, code = "POS-RPT-005", screen = "report.export.components") }
        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b6_rpt_export_details_toggle_en, Res.string.pos_w12_b6_rpt_export_details_toggle_ar),
            initiallyExpanded = false,
        ) {
            ReportScalar(posText(Res.string.pos_reports_chosen_local_csv_name_en, Res.string.pos_reports_chosen_local_csv_name_ar), receipt.fileName)
            ReportScalar(posText(Res.string.pos_reports_original_export_id_en, Res.string.pos_reports_original_export_id_ar), receipt.exportId.value)
            receipt.query.selectedSaleId?.let { ReportScalar(posText(Res.string.pos_reports_retained_selected_paid_sale_id_en, Res.string.pos_reports_retained_selected_paid_sale_id_ar), it.value) }
            if (detailed) {
                ReportScalar(posText(Res.string.pos_reports_native_receipt_id_en, Res.string.pos_reports_native_receipt_id_ar), receipt.receiptId.value)
                val sectionTitle = LocalBranchReportSection.entries
                    .firstOrNull { it.name == receipt.query.section }
                    ?.let { reportSectionTitle(it) }
                    ?: receipt.query.section
                Text(sectionTitle, style = MaterialTheme.typography.bodyMedium)
                receipt.query.after?.let { ReportScalar(posText(Res.string.pos_reports_export_query_after_document_id_en, Res.string.pos_reports_export_query_after_document_id_ar), it.value) }
                receipt.source?.let { source ->
                    HorizontalDivider(color = Outline)
                    Text(
                        posText(Res.string.pos_reports_actual_fresh_export_source_not_the_d_en, Res.string.pos_reports_actual_fresh_export_source_not_the_d_ar),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    ReportScalar(posText(Res.string.pos_reports_export_source_branch_revision_en, Res.string.pos_reports_export_source_branch_revision_ar), language.digits(source.branchRevision.value.toString()))
                    ReportScalar(posText(Res.string.pos_reports_export_source_observed_at_utc_en, Res.string.pos_reports_export_source_observed_at_utc_ar), formatStoreDateTime(source.observedAt, language, localOffsetMinutes))
                    ReportScalar(posText(Res.string.pos_reports_csv_byte_count_en, Res.string.pos_reports_csv_byte_count_ar), language.digits(source.byteCount.toString()))
                    ReportScalar(posText(Res.string.pos_reports_original_csv_sha_256_en, Res.string.pos_reports_original_csv_sha_256_ar), source.contentSha256)
                }
                val audit = receipt.recovery?.acknowledgement ?: receipt.finish?.acknowledgement ?: receipt.begin?.acknowledgement
                audit?.auditRevision?.let {
                    ReportScalar(
                        posText(Res.string.pos_reports_logical_audit_revision_separate_from_en, Res.string.pos_reports_logical_audit_revision_separate_from_ar),
                        language.digits(it.value.toString()),
                    )
                }
            }
        }
        OutlinedButton(
            onClick = { recover(receipt.exportId) },
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.touchTarget(),
        ) {
            Text(posText(Res.string.pos_reports_inspect_original_file_reconcile_audi_en, Res.string.pos_reports_inspect_original_file_reconcile_audi_ar))
        }
    }
}

@Composable
private fun reportExportOutcome(record: LocalBranchReportExportRecord): String = when (record.receipt.phase) {
    LocalBranchReportFilePhase.PUBLISHED -> when {
        record.verifiedLocally && record.auditAcknowledged -> posText(Res.string.pos_reports_csv_saved_locally_the_completion_aud_en, Res.string.pos_reports_csv_saved_locally_the_completion_aud_ar)
        record.verifiedLocally -> posText(Res.string.pos_reports_csv_saved_locally_audit_acknowledgem_en, Res.string.pos_reports_csv_saved_locally_audit_acknowledgem_ar)
        record.presence == LocalBranchReportFilePresence.NOT_VERIFIED -> posText(Res.string.pos_reports_a_prior_local_publication_receipt_is_en, Res.string.pos_reports_a_prior_local_publication_receipt_is_ar)
        else -> posText(Res.string.pos_reports_a_prior_local_publication_receipt_is_046844_en, Res.string.pos_reports_a_prior_local_publication_receipt_is_046844_ar)
    }
    LocalBranchReportFilePhase.CANCELLED -> posText(Res.string.pos_reports_cancelled_before_publication_any_pri_en, Res.string.pos_reports_cancelled_before_publication_any_pri_ar)
    LocalBranchReportFilePhase.SELECTED, LocalBranchReportFilePhase.SPOOLED -> posText(Res.string.pos_reports_an_unfinished_original_destination_s_en, Res.string.pos_reports_an_unfinished_original_destination_s_ar)
    LocalBranchReportFilePhase.PUBLICATION_ATTEMPTED, LocalBranchReportFilePhase.OUTCOME_UNKNOWN -> posText(Res.string.pos_reports_publication_outcome_unknown_a_local_en, Res.string.pos_reports_publication_outcome_unknown_a_local_ar)
}

@Composable
private fun reportAuditStage(stage: LocalBranchReportAuditStage?): String = when (stage) {
    null -> posText(Res.string.pos_reports_master_audit_no_acknowledged_result_en, Res.string.pos_reports_master_audit_no_acknowledged_result_ar)
    LocalBranchReportAuditStage.REQUESTED -> posText(Res.string.pos_reports_master_audit_requested_means_outcome_en, Res.string.pos_reports_master_audit_requested_means_outcome_ar)
    LocalBranchReportAuditStage.CLIENT_ATTESTED_PUBLISHED -> posText(Res.string.pos_reports_master_audit_client_attested_publica_en, Res.string.pos_reports_master_audit_client_attested_publica_ar)
    LocalBranchReportAuditStage.CANCELLED_BEFORE_PUBLICATION -> posText(Res.string.pos_reports_master_audit_cancellation_before_pub_en, Res.string.pos_reports_master_audit_cancellation_before_pub_ar)
    LocalBranchReportAuditStage.PUBLICATION_OUTCOME_UNKNOWN -> posText(Res.string.pos_reports_master_audit_publication_outcome_rep_en, Res.string.pos_reports_master_audit_publication_outcome_rep_ar)
    LocalBranchReportAuditStage.REJECTED -> posText(Res.string.pos_reports_audit_command_rejected_this_alone_sa_en, Res.string.pos_reports_audit_command_rejected_this_alone_sa_ar)
}

@Composable
internal fun reportFileProblem(problem: LocalBranchReportFileProblem): String = when (problem) {
    LocalBranchReportFileProblem.NOT_BOUND -> posText(Res.string.pos_reports_a_current_native_file_host_is_not_bo_en, Res.string.pos_reports_a_current_native_file_host_is_not_bo_ar)
    LocalBranchReportFileProblem.UNSUPPORTED_STORAGE -> posText(Res.string.pos_reports_required_local_storage_ownership_non_en, Res.string.pos_reports_required_local_storage_ownership_non_ar)
    LocalBranchReportFileProblem.DESTINATION_REJECTED -> posText(Res.string.pos_reports_choose_a_permitted_ascii_csv_name_in_en, Res.string.pos_reports_choose_a_permitted_ascii_csv_name_in_ar)
    LocalBranchReportFileProblem.FILE_EXISTS -> posText(Res.string.pos_reports_that_destination_name_already_exists_en, Res.string.pos_reports_that_destination_name_already_exists_ar)
    LocalBranchReportFileProblem.CAPACITY_REACHED -> posText(Res.string.pos_reports_the_bounded_native_receipt_store_is_en, Res.string.pos_reports_the_bounded_native_receipt_store_is_ar)
    LocalBranchReportFileProblem.OWNER_ENDED -> posText(Res.string.pos_reports_the_original_interactive_or_native_h_en, Res.string.pos_reports_the_original_interactive_or_native_h_ar)
    LocalBranchReportFileProblem.RECOVERY_REQUIRED -> posText(Res.string.pos_reports_review_the_original_local_export_rec_en, Res.string.pos_reports_review_the_original_local_export_rec_ar)
    LocalBranchReportFileProblem.STORAGE_UNCERTAIN -> posText(Res.string.pos_reports_native_storage_outcome_is_uncertain_en, Res.string.pos_reports_native_storage_outcome_is_uncertain_ar)
}

@Composable
internal fun reportExportProgress(progress: LocalBranchReportExportProgress?): String = when (progress) {
    LocalBranchReportExportProgress.CHOOSING_DESTINATION -> posText(Res.string.pos_reports_choosing_a_native_local_destination_en, Res.string.pos_reports_choosing_a_native_local_destination_ar)
    LocalBranchReportExportProgress.BEGINNING_AUDIT -> posText(Res.string.pos_reports_recording_the_original_export_audit_en, Res.string.pos_reports_recording_the_original_export_audit_ar)
    LocalBranchReportExportProgress.READING_CURRENT_PAGE -> posText(Res.string.pos_reports_reading_freshly_authorized_export_da_en, Res.string.pos_reports_reading_freshly_authorized_export_da_ar)
    LocalBranchReportExportProgress.WRITING_LOCAL_FILE -> posText(Res.string.pos_reports_writing_the_bounded_local_file_with_en, Res.string.pos_reports_writing_the_bounded_local_file_with_ar)
    LocalBranchReportExportProgress.REPORTING_OUTCOME -> posText(Res.string.pos_reports_reporting_the_client_observed_native_en, Res.string.pos_reports_reporting_the_client_observed_native_ar)
    LocalBranchReportExportProgress.RECOVERING -> posText(Res.string.pos_reports_inspecting_original_export_metadata_en, Res.string.pos_reports_inspecting_original_export_metadata_ar)
    null -> posText(Res.string.pos_reports_retaining_the_original_export_recove_en, Res.string.pos_reports_retaining_the_original_export_recove_ar)
}
