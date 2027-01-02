package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalBranchReportAmount
import com.ukkera.pos.app.LocalBranchReportAmountGroup
import com.ukkera.pos.app.LocalBranchReportDocument
import com.ukkera.pos.app.LocalBranchReportPage
import com.ukkera.pos.app.LocalBranchReportPaymentCorrection
import com.ukkera.pos.app.LocalBranchReportRetailTenderPayment
import com.ukkera.pos.app.LocalBranchReportSection
import com.ukkera.pos.app.LocalBranchReportTenderBucket
import com.ukkera.pos.app.LocalBranchReportTenderClassification
import com.ukkera.pos.app.resolveLocalBranchUtcOffsetMinutes
import com.ukkera.pos.app.resources.*

@Composable
internal fun ReportReadMetadataContent(page: LocalBranchReportPage) {
    val language = LocalAppLanguage.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    val revDisplay = language.digits(page.branchRevision.value.toString())
    val observedDisplay = formatStoreDateTime(page.observedAt, language, localOffsetMinutes)
    Text(reportSectionTitle(page.section), style = MaterialTheme.typography.bodyMedium)
    ReportScalar(posText(Res.string.pos_reports_branch_read_revision_en, Res.string.pos_reports_branch_read_revision_ar), revDisplay)
    ReportScalar(posText(Res.string.pos_reports_observed_at_the_local_master_utc_en, Res.string.pos_reports_observed_at_the_local_master_utc_ar), observedDisplay)
    ReportScalar(posText(Res.string.pos_reports_branch_id_en, Res.string.pos_reports_branch_id_ar), page.branchId.value)
    ReportScalar(posText(Res.string.pos_reports_authorized_local_actor_id_en, Res.string.pos_reports_authorized_local_actor_id_ar), page.actorId.value)
    val selectedSaleId = page.selectedSaleId
    val pageAfter = page.after
    if (selectedSaleId != null) {
        ReportScalar(posText(Res.string.pos_reports_explicitly_selected_paid_sale_id_en, Res.string.pos_reports_explicitly_selected_paid_sale_id_ar), selectedSaleId.value)
    } else if (pageAfter == null) {
        Text(posText(Res.string.pos_reports_first_document_id_page_en, Res.string.pos_reports_first_document_id_page_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
    } else {
        ReportScalar(posText(Res.string.pos_reports_page_after_document_id_en, Res.string.pos_reports_page_after_document_id_ar), pageAfter.value)
    }
    Text(
        posText(Res.string.pos_reports_these_amounts_describe_the_recorded_en, Res.string.pos_reports_these_amounts_describe_the_recorded_ar),
        style = MaterialTheme.typography.bodySmall,
        color = Muted,
    )
    if (page.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS) {
        Text(
            posText(Res.string.pos_reports_original_and_reconciled_classificati_en, Res.string.pos_reports_original_and_reconciled_classificati_ar),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
    }
    if (page.section == LocalBranchReportSection.PAYMENT_CORRECTIONS) {
        Text(
            posText(Res.string.pos_reports_only_linked_corrections_present_at_t_en, Res.string.pos_reports_only_linked_corrections_present_at_t_ar),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
    }
}

@Composable
private fun reportDocumentCardTitle(section: LocalBranchReportSection): String = when (section) {
    LocalBranchReportSection.CASH_SESSIONS -> posText(Res.string.pos_w19_rpt_doc_title_cash_session_en, Res.string.pos_w19_rpt_doc_title_cash_session_ar)
    LocalBranchReportSection.COLLECTIONS -> posText(Res.string.pos_w19_rpt_doc_title_collection_en, Res.string.pos_w19_rpt_doc_title_collection_ar)
    LocalBranchReportSection.PAID_SALES -> posText(Res.string.pos_w19_rpt_doc_title_paid_sale_en, Res.string.pos_w19_rpt_doc_title_paid_sale_ar)
    LocalBranchReportSection.ACCEPTED_RETURNS -> posText(Res.string.pos_w19_rpt_doc_title_accepted_return_en, Res.string.pos_w19_rpt_doc_title_accepted_return_ar)
    LocalBranchReportSection.SAFE_TRANSFERS -> posText(Res.string.pos_w19_rpt_doc_title_safe_transfer_en, Res.string.pos_w19_rpt_doc_title_safe_transfer_ar)
    LocalBranchReportSection.FOOD_COLLECTIONS -> posText(Res.string.pos_w19_rpt_doc_title_food_collection_en, Res.string.pos_w19_rpt_doc_title_food_collection_ar)
    LocalBranchReportSection.FOOD_PAID_SALES -> posText(Res.string.pos_w19_rpt_doc_title_food_paid_sale_en, Res.string.pos_w19_rpt_doc_title_food_paid_sale_ar)
    LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS -> posText(Res.string.pos_w19_rpt_doc_title_food_refund_en, Res.string.pos_w19_rpt_doc_title_food_refund_ar)
    LocalBranchReportSection.PAYMENT_CORRECTIONS -> posText(Res.string.pos_w19_rpt_doc_title_payment_correction_en, Res.string.pos_w19_rpt_doc_title_payment_correction_ar)
    LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS -> posText(Res.string.pos_w19_rpt_doc_title_tender_breakdown_en, Res.string.pos_w19_rpt_doc_title_tender_breakdown_ar)
    LocalBranchReportSection.CONTAINER_DEPOSITS -> posText(Res.string.pos_w19_rpt_doc_title_container_deposit_en, Res.string.pos_w19_rpt_doc_title_container_deposit_ar)
    LocalBranchReportSection.TIPS -> posText(Res.string.pos_w19_rpt_doc_title_tip_en, Res.string.pos_w19_rpt_doc_title_tip_ar)
    LocalBranchReportSection.WHOLE_PERIOD_SUMMARY -> posText(Res.string.pos_w19_rpt_doc_title_summary_en, Res.string.pos_w19_rpt_doc_title_summary_ar)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportDocumentCard(section: LocalBranchReportSection, document: LocalBranchReportDocument) {
    val language = LocalAppLanguage.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    val docIdLabel = when (section) {
        LocalBranchReportSection.PAYMENT_CORRECTIONS -> posText(Res.string.pos_reports_linked_correction_id_en, Res.string.pos_reports_linked_correction_id_ar)
        LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS -> posText(Res.string.pos_reports_original_paid_sale_id_en, Res.string.pos_reports_original_paid_sale_id_ar)
        else -> posText(Res.string.pos_reports_document_id_en, Res.string.pos_reports_document_id_ar)
    }
    val humanizedStatus = remember(document.status, language) {
        humanizeRecordStatus(language.text(document.status), language)
    }
    PosCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = reportDocumentCardTitle(section),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                document.finalizedAt?.let { finalized ->
                    Text(
                        text = formatStoreDateTime(finalized, language, localOffsetMinutes),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = humanizedStatus.label,
                    caution = humanizedStatus.caution || document.pendingCount > 0 || section == LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS,
                    error = humanizedStatus.error,
                    info = humanizedStatus.info,
                )
                PosInfoDetailsButton(
                    title = posText(Res.string.pos_w19_rpt_doc_info_title_en, Res.string.pos_w19_rpt_doc_info_title_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(label = docIdLabel, value = document.id.value),
                        PosTechnicalDetailEntry(
                            label = posText(Res.string.pos_reports_document_revision_en, Res.string.pos_reports_document_revision_ar),
                            value = language.digits(document.revision.value.toString()),
                        ),
                    ),
                    closeLabel = copy(Copy.CLOSE),
                    copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                    copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                    testTag = "report-doc-info-${document.id.value}",
                )
            }
        }
        document.cashSessionBusinessDate?.let {
            ReportScalar(
                posText(Res.string.pos_reports_original_cash_session_business_date_en, Res.string.pos_reports_original_cash_session_business_date_ar),
                formatStoreDate(it.canonicalString(), language, localOffsetMinutes),
            )
        }
        if (section != LocalBranchReportSection.PAYMENT_CORRECTIONS &&
            section != LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS &&
            (document.pendingCount > 0 ||
                section == LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS ||
                section == LocalBranchReportSection.CONTAINER_DEPOSITS)
        ) {
            ReportScalar(
                when (section) {
                    LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS -> posText(Res.string.pos_reports_unresolved_refund_attempts_en, Res.string.pos_reports_unresolved_refund_attempts_ar)
                    LocalBranchReportSection.CONTAINER_DEPOSITS -> posText(Res.string.pos_reports_unreturned_containers_en, Res.string.pos_reports_unreturned_containers_ar)
                    else -> posText(Res.string.pos_reports_pending_items_in_this_document_en, Res.string.pos_reports_pending_items_in_this_document_ar)
                },
                language.digits(document.pendingCount.toString()),
            )
        }
        if (section == LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS) {
            Text(
                if (document.originalPaidDocumentId == null) {
                    posText(Res.string.pos_reports_no_finalized_paid_document_is_linked_en, Res.string.pos_reports_no_finalized_paid_document_is_linked_ar)
                } else {
                    posText(Res.string.pos_reports_the_original_finalized_paid_document_en, Res.string.pos_reports_the_original_finalized_paid_document_ar)
                },
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
        HorizontalDivider(color = Outline)
        if (section == LocalBranchReportSection.PAYMENT_CORRECTIONS) {
            val originalCloseAmounts = remember(document.amounts) {
                document.amounts.filter { it.group == LocalBranchReportAmountGroup.ORIGINAL_CLOSE }
            }
            val linkedCorrectionAmounts = remember(document.amounts) {
                document.amounts.filter { it.group == LocalBranchReportAmountGroup.LINKED_CORRECTION }
            }
            Text(
                posText(Res.string.pos_reports_original_counted_close_unchanged_en, Res.string.pos_reports_original_counted_close_unchanged_ar),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                posText(Res.string.pos_reports_these_original_figures_are_repeated_en, Res.string.pos_reports_these_original_figures_are_repeated_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            ReportAmountFields(originalCloseAmounts)
            HorizontalDivider(color = Outline)
            Text(
                posText(Res.string.pos_reports_linked_classification_deltas_not_mon_en, Res.string.pos_reports_linked_classification_deltas_not_mon_ar),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            ReportAmountFields(linkedCorrectionAmounts)
            Text(
                posText(Res.string.pos_reports_this_row_explains_its_linked_classif_en, Res.string.pos_reports_this_row_explains_its_linked_classif_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        } else if (section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS) {
            ReportRetailTenderBreakdown(document)
        } else {
            ReportAmountFields(document.amounts)
        }
        ExpandableDetailsSection(
            title = posText(Res.string.pos_reports_document_details_toggle_en, Res.string.pos_reports_document_details_toggle_ar),
            initiallyExpanded = false,
        ) {
            ReportScalar(
                when (section) {
                    LocalBranchReportSection.PAYMENT_CORRECTIONS -> posText(Res.string.pos_reports_linked_correction_id_en, Res.string.pos_reports_linked_correction_id_ar)
                    LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS -> posText(Res.string.pos_reports_original_paid_sale_id_en, Res.string.pos_reports_original_paid_sale_id_ar)
                    else -> posText(Res.string.pos_reports_document_id_en, Res.string.pos_reports_document_id_ar)
                },
                document.id.value,
            )
            ReportScalar(
                if (section == LocalBranchReportSection.PAYMENT_CORRECTIONS) {
                    posText(Res.string.pos_reports_linked_correction_position_not_the_c_en, Res.string.pos_reports_linked_correction_position_not_the_c_ar)
                } else {
                    posText(Res.string.pos_reports_document_revision_en, Res.string.pos_reports_document_revision_ar)
                },
                language.digits(document.revision.value.toString()),
            )
            document.storageRevision?.let {
                ReportScalar(
                    posText(Res.string.pos_reports_food_storage_generation_distinct_fro_en, Res.string.pos_reports_food_storage_generation_distinct_fro_ar),
                    language.digits(it.value.toString()),
                )
            }
            document.relatedDocumentId?.let { ReportScalar(reportRelatedLabel(section), it.value) }
            document.cashSessionId?.let {
                ReportScalar(
                    if (section == LocalBranchReportSection.PAYMENT_CORRECTIONS || section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS) {
                        posText(Res.string.pos_reports_original_collecting_cash_session_id_en, Res.string.pos_reports_original_collecting_cash_session_id_ar)
                    } else {
                        posText(Res.string.pos_reports_cash_session_id_en, Res.string.pos_reports_cash_session_id_ar)
                    },
                    it.value,
                )
            }
            document.originalPaidDocumentId?.let {
                ReportScalar(posText(Res.string.pos_reports_original_paid_document_id_before_foo_en, Res.string.pos_reports_original_paid_document_id_before_foo_ar), it.value)
            }
            document.finalizedAt?.let {
                ReportScalar(
                    posText(Res.string.pos_reports_original_food_paid_document_finaliza_en, Res.string.pos_reports_original_food_paid_document_finaliza_ar),
                    formatStoreDateTime(it, language, localOffsetMinutes),
                )
            }
            document.paymentCorrection?.let { ReportPaymentCorrectionMetadata(it) }
            document.retailTenderBreakdown?.let { detail ->
                ReportScalar(posText(Res.string.pos_reports_original_submitted_close_operation_i_en, Res.string.pos_reports_original_submitted_close_operation_i_ar), detail.originalCloseOperationId.value)
                ReportScalar(posText(Res.string.pos_reports_original_accountable_collector_id_en, Res.string.pos_reports_original_accountable_collector_id_ar), detail.originalCollectorId.value)
            }
        }
    }
}

@Composable
private fun ReportRetailTenderBreakdown(document: LocalBranchReportDocument) {
    val detail = document.retailTenderBreakdown
    if (detail == null) {
        Notice(
            posText(Res.string.pos_reports_required_complete_payment_membership_en, Res.string.pos_reports_required_complete_payment_membership_ar),
            caution = true, code = "POS-RPT-011", screen = "report.tender.and.document.cards")
        return
    }
    val paidSaleAmounts = remember(document.amounts) {
        document.amounts.filter { it.group == LocalBranchReportAmountGroup.PAID_SALE }
    }
    val originalCloseAmounts = remember(document.amounts) {
        document.amounts.filter { it.group == LocalBranchReportAmountGroup.ORIGINAL_CLOSE }
    }
    val physicalMovementAmounts = remember(document.amounts) {
        document.amounts.filter { it.group == LocalBranchReportAmountGroup.PHYSICAL_MOVEMENT }
    }
    Notice(
        posText(Res.string.pos_reports_complete_tender_classification_for_t_en, Res.string.pos_reports_complete_tender_classification_for_t_ar),
    )
    ReportAmountFields(paidSaleAmounts)
    Text(
        posText(Res.string.pos_reports_original_counted_close_unchanged_en, Res.string.pos_reports_original_counted_close_unchanged_ar),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        posText(Res.string.pos_reports_these_original_collecting_session_cl_en, Res.string.pos_reports_these_original_collecting_session_cl_ar),
        style = MaterialTheme.typography.bodySmall,
        color = Muted,
    )
    ReportAmountFields(originalCloseAmounts)
    HorizontalDivider(color = Outline)
    Text(
        posText(Res.string.pos_reports_original_recorded_tender_buckets_thi_en, Res.string.pos_reports_original_recorded_tender_buckets_thi_ar),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    ReportTenderBuckets(detail.originalBuckets)
    Text(
        posText(Res.string.pos_reports_reconciled_tender_buckets_qualified_en, Res.string.pos_reports_reconciled_tender_buckets_qualified_ar),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    ReportTenderBuckets(detail.reconciledBuckets)
    Text(
        posText(Res.string.pos_reports_buckets_group_every_original_payment_en, Res.string.pos_reports_buckets_group_every_original_payment_ar),
        style = MaterialTheme.typography.bodySmall,
        color = Muted,
    )
    ReportAmountFields(physicalMovementAmounts)
    HorizontalDivider(color = Outline)
    Text(
        posText(Res.string.pos_reports_exact_original_payment_links_and_rec_en, Res.string.pos_reports_exact_original_payment_links_and_rec_ar),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    detail.payments.forEach { payment ->
        key(payment.paymentAttemptId.value) {
            ReportRetailTenderPayment(payment)
        }
    }
    if (detail.payments.isEmpty()) {
        Text(
            posText(Res.string.pos_reports_this_qualified_zero_amount_paid_sale_en, Res.string.pos_reports_this_qualified_zero_amount_paid_sale_ar),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
    }
}

@Composable
private fun ReportTenderBuckets(buckets: List<LocalBranchReportTenderBucket>) {
    val language = LocalAppLanguage.current
    buckets.forEach { bucket ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(language.text(bucket.label), style = MaterialTheme.typography.bodyMedium)
            Text(
                posText(Res.string.pos_reports_sale_payment_classification_amount_n_en, Res.string.pos_reports_sale_payment_classification_amount_n_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Text(formatMoneyGrouped(bucket.amount, language), style = MaterialTheme.typography.bodyLarge)
            bucket.tenderId?.let { id ->
                ExpandableDetailsSection(
                    title = posText(Res.string.pos_w12_b6_rpt_payment_ids_toggle_en, Res.string.pos_w12_b6_rpt_payment_ids_toggle_ar),
                    initiallyExpanded = false,
                ) {
                    ReportScalar(posText(Res.string.pos_reports_configured_tender_id_en, Res.string.pos_reports_configured_tender_id_ar), id.value)
                }
            }
        }
    }
    if (buckets.isEmpty()) {
        Text(
            posText(Res.string.pos_reports_no_payment_classification_buckets_ex_en, Res.string.pos_reports_no_payment_classification_buckets_ex_ar),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
    }
}

@Composable
private fun ReportRetailTenderPayment(payment: LocalBranchReportRetailTenderPayment) {
    val language = LocalAppLanguage.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    PosCard(subtle = true, padding = PaddingValues(14.dp)) {
        Text(posText(Res.string.pos_reports_original_payment_amount_unchanged_en, Res.string.pos_reports_original_payment_amount_unchanged_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
        Text(formatMoneyGrouped(payment.amount, language), style = MaterialTheme.typography.bodyLarge)
        ReportClassification(
            posText(Res.string.pos_reports_original_recorded_classification_en, Res.string.pos_reports_original_recorded_classification_ar),
            payment.originalClassification,
            showTechnicalIds = false,
        )
        ReportClassification(
            posText(Res.string.pos_reports_reconciled_historical_classification_en, Res.string.pos_reports_reconciled_historical_classification_ar),
            payment.reconciledClassification,
            showTechnicalIds = false,
        )
        ReportScalar(posText(Res.string.pos_reports_linked_corrections_for_this_payment_en, Res.string.pos_reports_linked_corrections_for_this_payment_ar), language.digits(payment.correctionCount.toString()))
        payment.latestCorrectionRecordedAt?.let {
            ReportScalar(
                posText(Res.string.pos_reports_latest_correction_recorded_at_local_en, Res.string.pos_reports_latest_correction_recorded_at_local_ar),
                formatStoreDateTime(it, language, localOffsetMinutes),
            )
        }
        if (payment.correctionCount == 0L) {
            Text(
                posText(Res.string.pos_reports_no_linked_correction_at_this_local_r_en, Res.string.pos_reports_no_linked_correction_at_this_local_r_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b6_rpt_payment_ids_toggle_en, Res.string.pos_w12_b6_rpt_payment_ids_toggle_ar),
            initiallyExpanded = false,
        ) {
            ReportScalar(posText(Res.string.pos_reports_original_payment_attempt_id_en, Res.string.pos_reports_original_payment_attempt_id_ar), payment.paymentAttemptId.value)
            payment.originalClassification.tenderId?.let {
                ReportScalar(posText(Res.string.pos_reports_tender_configuration_id_en, Res.string.pos_reports_tender_configuration_id_ar), it.value)
            }
            payment.originalClassification.policyRevision?.let {
                ReportScalar(posText(Res.string.pos_reports_tender_policy_revision_en, Res.string.pos_reports_tender_policy_revision_ar), language.digits(it.value.toString()))
            }
            payment.reconciledClassification.tenderId?.let {
                ReportScalar(posText(Res.string.pos_reports_tender_configuration_id_en, Res.string.pos_reports_tender_configuration_id_ar), it.value)
            }
            payment.reconciledClassification.policyRevision?.let {
                ReportScalar(posText(Res.string.pos_reports_tender_policy_revision_en, Res.string.pos_reports_tender_policy_revision_ar), language.digits(it.value.toString()))
            }
            payment.latestCorrectionId?.let {
                ReportScalar(posText(Res.string.pos_reports_latest_qualified_correction_id_en, Res.string.pos_reports_latest_qualified_correction_id_ar), it.value)
            }
        }
    }
}

@Composable
private fun ReportPaymentCorrectionMetadata(detail: LocalBranchReportPaymentCorrection) {
    val language = LocalAppLanguage.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    ReportScalar(posText(Res.string.pos_reports_original_payment_attempt_id_en, Res.string.pos_reports_original_payment_attempt_id_ar), detail.paymentAttemptId.value)
    ReportScalar(posText(Res.string.pos_reports_original_submitted_close_operation_i_en, Res.string.pos_reports_original_submitted_close_operation_i_ar), detail.originalCloseOperationId.value)
    ReportScalar(posText(Res.string.pos_reports_original_accountable_collector_id_en, Res.string.pos_reports_original_accountable_collector_id_ar), detail.originalCollectorId.value)
    ReportScalar(posText(Res.string.pos_reports_correction_actor_id_not_a_cash_recip_en, Res.string.pos_reports_correction_actor_id_not_a_cash_recip_ar), detail.correctionActorId.value)
    ReportScalar(
        posText(Res.string.pos_reports_correction_recorded_at_the_local_mas_en, Res.string.pos_reports_correction_recorded_at_the_local_mas_ar),
        formatStoreDateTime(detail.recordedAt, language, localOffsetMinutes),
    )
    ReportClassification(posText(Res.string.pos_reports_previous_historical_classification_en, Res.string.pos_reports_previous_historical_classification_ar), detail.previousClassification)
    ReportClassification(posText(Res.string.pos_reports_corrected_historical_classification_en, Res.string.pos_reports_corrected_historical_classification_ar), detail.correctedClassification)
}

@Composable
private fun ReportClassification(
    label: String,
    classification: LocalBranchReportTenderClassification,
    showTechnicalIds: Boolean = true,
) {
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
        Text(language.text(classification.label), style = MaterialTheme.typography.bodyMedium)
        if (showTechnicalIds) {
            classification.tenderId?.let { ReportScalar(posText(Res.string.pos_reports_tender_configuration_id_en, Res.string.pos_reports_tender_configuration_id_ar), it.value) }
            classification.policyRevision?.let {
                ReportScalar(posText(Res.string.pos_reports_tender_policy_revision_en, Res.string.pos_reports_tender_policy_revision_ar), language.digits(it.value.toString()))
            }
        }
    }
}

@Composable
private fun ReportAmountFields(amounts: List<LocalBranchReportAmount>) {
    val language = LocalAppLanguage.current
    amounts.forEach { field ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
            Text(language.text(field.label), style = MaterialTheme.typography.bodySmall, color = Muted)
            Text(formatMoneyGrouped(field.amount, language), style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (amounts.isEmpty()) {
        Text(
            posText(Res.string.pos_reports_no_amount_fields_were_returned_for_t_en, Res.string.pos_reports_no_amount_fields_were_returned_for_t_ar),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
    }
}

/** Canonical identifiers and UTC values remain LTR without changing surrounding Arabic layout. */
@Composable
internal fun ReportScalar(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr))
    }
}


@Composable
internal fun reportSectionTitle(section: LocalBranchReportSection): String = when (section) {
    LocalBranchReportSection.CASH_SESSIONS -> posText(Res.string.pos_reports_cash_sessions_en, Res.string.pos_reports_cash_sessions_ar)
    LocalBranchReportSection.COLLECTIONS -> posText(Res.string.pos_reports_retail_collections_en, Res.string.pos_reports_retail_collections_ar)
    LocalBranchReportSection.PAID_SALES -> posText(Res.string.pos_reports_retail_paid_documents_en, Res.string.pos_reports_retail_paid_documents_ar)
    LocalBranchReportSection.ACCEPTED_RETURNS -> posText(Res.string.pos_reports_retail_accepted_returns_en, Res.string.pos_reports_retail_accepted_returns_ar)
    LocalBranchReportSection.SAFE_TRANSFERS -> posText(Res.string.pos_reports_safe_custody_transfers_en, Res.string.pos_reports_safe_custody_transfers_ar)
    LocalBranchReportSection.FOOD_COLLECTIONS -> posText(Res.string.pos_reports_food_collections_en, Res.string.pos_reports_food_collections_ar)
    LocalBranchReportSection.FOOD_PAID_SALES -> posText(Res.string.pos_reports_food_paid_documents_en, Res.string.pos_reports_food_paid_documents_ar)
    LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS -> posText(Res.string.pos_reports_food_cancellation_obligations_en, Res.string.pos_reports_food_cancellation_obligations_ar)
    LocalBranchReportSection.PAYMENT_CORRECTIONS -> posText(Res.string.pos_reports_linked_payment_corrections_en, Res.string.pos_reports_linked_payment_corrections_ar)
    LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS -> posText(Res.string.pos_reports_retail_tender_breakdown_selected_sal_en, Res.string.pos_reports_retail_tender_breakdown_selected_sal_ar)
    LocalBranchReportSection.CONTAINER_DEPOSITS -> posText(Res.string.pos_reports_container_deposits_en, Res.string.pos_reports_container_deposits_ar)
    LocalBranchReportSection.TIPS -> posText(Res.string.pos_reports_voluntary_tips_en, Res.string.pos_reports_voluntary_tips_ar)
    LocalBranchReportSection.WHOLE_PERIOD_SUMMARY -> posText(Res.string.pos_reports_whole_period_summary_en, Res.string.pos_reports_whole_period_summary_ar)
}

@Composable
private fun reportRelatedLabel(section: LocalBranchReportSection): String = when (section) {
    LocalBranchReportSection.CASH_SESSIONS -> posText(Res.string.pos_reports_drawer_id_en, Res.string.pos_reports_drawer_id_ar)
    LocalBranchReportSection.COLLECTIONS, LocalBranchReportSection.PAID_SALES,
    LocalBranchReportSection.FOOD_COLLECTIONS, LocalBranchReportSection.FOOD_PAID_SALES -> posText(Res.string.pos_reports_related_order_id_en, Res.string.pos_reports_related_order_id_ar)
    LocalBranchReportSection.ACCEPTED_RETURNS, LocalBranchReportSection.CONTAINER_DEPOSITS,
    LocalBranchReportSection.TIPS -> posText(Res.string.pos_reports_original_paid_document_id_en, Res.string.pos_reports_original_paid_document_id_ar)
    LocalBranchReportSection.SAFE_TRANSFERS -> posText(Res.string.pos_reports_receiving_custody_id_en, Res.string.pos_reports_receiving_custody_id_ar)
    LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS -> posText(Res.string.pos_reports_original_food_collection_id_en, Res.string.pos_reports_original_food_collection_id_ar)
    LocalBranchReportSection.PAYMENT_CORRECTIONS -> posText(Res.string.pos_reports_original_sale_id_en, Res.string.pos_reports_original_sale_id_ar)
    LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS -> posText(Res.string.pos_reports_original_order_id_en, Res.string.pos_reports_original_order_id_ar)
    LocalBranchReportSection.WHOLE_PERIOD_SUMMARY -> posText(Res.string.pos_reports_branch_id_en, Res.string.pos_reports_branch_id_ar)
}

@Composable
internal fun reportSectionNotice(section: LocalBranchReportSection): String = when (section) {
    LocalBranchReportSection.CASH_SESSIONS -> posText(Res.string.pos_reports_cash_custody_actual_collections_refu_en, Res.string.pos_reports_cash_custody_actual_collections_refu_ar)
    LocalBranchReportSection.COLLECTIONS -> posText(Res.string.pos_reports_retail_kind_documents_including_norm_en, Res.string.pos_reports_retail_kind_documents_including_norm_ar)
    LocalBranchReportSection.PAID_SALES -> posText(Res.string.pos_reports_historical_and_normalized_retail_sha_en, Res.string.pos_reports_historical_and_normalized_retail_sha_ar)
    LocalBranchReportSection.ACCEPTED_RETURNS -> posText(Res.string.pos_reports_accepted_return_amounts_and_original_en, Res.string.pos_reports_accepted_return_amounts_and_original_ar)
    LocalBranchReportSection.SAFE_TRANSFERS -> posText(Res.string.pos_reports_safe_transfers_move_custody_not_sale_en, Res.string.pos_reports_safe_transfers_move_custody_not_sale_ar)
    LocalBranchReportSection.FOOD_COLLECTIONS -> posText(Res.string.pos_reports_original_locked_food_batches_and_act_en, Res.string.pos_reports_original_locked_food_batches_and_act_ar)
    LocalBranchReportSection.FOOD_PAID_SALES -> posText(Res.string.pos_reports_immutable_original_food_batch_values_en, Res.string.pos_reports_immutable_original_food_batch_values_ar)
    LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS -> posText(Res.string.pos_reports_food_refund_payout_v2_durable_whole_en, Res.string.pos_reports_food_refund_payout_v2_durable_whole_ar)
    LocalBranchReportSection.PAYMENT_CORRECTIONS -> posText(Res.string.pos_reports_payment_correction_v2_original_count_en, Res.string.pos_reports_payment_correction_v2_original_count_ar)
    LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS -> posText(Res.string.pos_reports_selected_normalized_retail_paid_sale_en, Res.string.pos_reports_selected_normalized_retail_paid_sale_ar)
    LocalBranchReportSection.CONTAINER_DEPOSITS -> posText(Res.string.pos_reports_receipt_linked_refundable_container_en, Res.string.pos_reports_receipt_linked_refundable_container_ar)
    LocalBranchReportSection.TIPS -> posText(Res.string.pos_reports_voluntary_tips_are_recorded_in_expli_en, Res.string.pos_reports_voluntary_tips_are_recorded_in_expli_ar)
    LocalBranchReportSection.WHOLE_PERIOD_SUMMARY -> posText(Res.string.pos_reports_whole_period_summary_scans_every_mat_en, Res.string.pos_reports_whole_period_summary_scans_every_mat_ar)
}
