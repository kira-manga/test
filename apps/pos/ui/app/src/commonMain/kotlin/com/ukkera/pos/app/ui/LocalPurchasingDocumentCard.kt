package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.PurchasingEvidencePurposeV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*

/** Uses the existing entry/controller owner; lazy-list disposal never retains a second form. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalPurchasingDocumentCard(
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    remoteMasterClient: Boolean = false,
) {
    if (state.workflow != LocalWorkflow.PURCHASING || state.purchasingQuery.section != LocalPurchasingSection.DOCUMENTS) return
    if (!controller.purchasingDocumentDisplayCurrent(token)) {
        Notice(posText(Res.string.pos_workflow_document_input_needs_a_monitored_cur_en, Res.string.pos_workflow_document_input_needs_a_monitored_cur_ar))
        return
    }
    val documents = state.purchasingDocuments
    val ready = controller.purchasingDocumentReady(token)
    val fileBound = controller.purchasingDocumentFilesBound()
    var autoTransferDocId by remember(controller) { mutableStateOf<DomainId?>(null) }

    // 1-click "Upload document" chains durable private save -> immediate branch transfer once saved.
    LaunchedEffect(
        autoTransferDocId,
        documents.saveResult,
        documents.sources,
        documents.inputIssue,
        documents.hasDraft,
        ready,
    ) {
        val targetId = autoTransferDocId ?: return@LaunchedEffect
        if (documents.inputIssue != null || documents.saveResult is LocalPurchasingDocumentSourceResult.Unavailable) {
            autoTransferDocId = null
            return@LaunchedEffect
        }
        val saved = documents.saveResult as? LocalPurchasingDocumentSourceResult.Saved
        val sourceListed = (documents.sources as? LocalPurchasingDocumentSourcesResult.Available)
            ?.sources?.any { it.documentId == targetId } == true
        if (saved?.documentId == targetId && !documents.hasDraft && ready && sourceListed) {
            autoTransferDocId = null
            controller.transferPurchasingDocument(targetId, token)
        }
    }

    Surface(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(posText(Res.string.pos_workflow_original_supplier_document_intake_en, Res.string.pos_workflow_original_supplier_document_intake_ar))
            Notice(posText(Res.string.pos_workflow_save_the_original_file_privately_the_en, Res.string.pos_workflow_save_the_original_file_privately_the_ar))
            if (!fileBound) Notice(documentaryFileProblem(LocalPurchasingDocumentFileProblem.NOT_BOUND), caution = true, code = "POS-PUR-008", screen = "purchasing.document.card")
            if (documents.draft == null && documents.completionRetry == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocalPurchasingDocumentKind.entries.forEach { kind ->
                        OutlinedButton(onClick = { controller.openPurchasingDocument(kind, token) }, enabled = ready && fileBound,
                            modifier = Modifier.touchTarget()) { Text(documentaryKind(kind)) }
                    }
                }
            }
            documents.draft?.let { draft ->
                DocumentaryForm(
                    draft = draft,
                    documents = documents,
                    ready = ready,
                    fileBound = fileBound,
                    controller = controller,
                    token = token,
                    onUploadDocument = { docId ->
                        autoTransferDocId = docId
                        controller.savePurchasingDocument(token)
                    },
                    onSaveOnly = {
                        autoTransferDocId = null
                        controller.savePurchasingDocument(token)
                    },
                )
            }
            documents.completionRetry?.let { retry ->
                SectionHeading(posText(Res.string.pos_workflow_review_an_attachment_completion_retr_en, Res.string.pos_workflow_review_an_attachment_completion_retr_ar))
                IdentifierText(posText(Res.string.pos_workflow_saved_child_document_id_en, Res.string.pos_workflow_saved_child_document_id_ar), retry.documentId.value)
                IdentifierText(posText(Res.string.pos_workflow_immutable_refused_completion_operati_en, Res.string.pos_workflow_immutable_refused_completion_operati_ar), retry.refusedCompleteOperationId.value)
                Notice(posText(Res.string.pos_workflow_enter_the_parent_s_current_attachmen_en, Res.string.pos_workflow_enter_the_parent_s_current_attachmen_ar))
                DocumentaryInput(retry.parentAttachmentsRevision, posText(Res.string.pos_workflow_reviewed_parent_attachments_revision_en, Res.string.pos_workflow_reviewed_parent_attachments_revision_ar),
                    ready && !retry.saveAttempted, integer = true,
                    error = documents.inputIssue?.field == LocalPurchasingDocumentField.PARENT_ATTACHMENTS_REVISION) {
                    controller.editPurchasingDocumentCompletionRevision(it, token)
                }
                documents.inputIssue?.let { Notice(LocalAppLanguage.current.text(it.message), caution = true, code = "POS-PUR-007", screen = "purchasing.document.card") }
                if (retry.saveAttempted) Notice(posText(Res.string.pos_workflow_the_reviewed_revision_and_original_r_en, Res.string.pos_workflow_the_reviewed_revision_and_original_r_ar))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { controller.savePurchasingDocumentCompletionRetry(token) }, enabled = ready,
                        modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_save_reviewed_completion_retry_en, Res.string.pos_workflow_save_reviewed_completion_retry_ar)) }
                    OutlinedButton(onClick = { controller.discardPurchasingDocument(token) }, enabled = ready,
                        modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_clear_private_retry_form_en, Res.string.pos_workflow_clear_private_retry_form_ar)) }
                }
            }
            documents.saveResult?.let { result -> DocumentaryPrivateSaveStatus(result, completion = false) }
            documents.completionSaveResult?.let { result -> DocumentaryPrivateSaveStatus(result, completion = true) }

            SectionHeading(posText(Res.string.pos_workflow_saved_private_sources_transfer_resum_en, Res.string.pos_workflow_saved_private_sources_transfer_resum_ar))
            Notice(posText(Res.string.pos_workflow_at_most_private_sources_can_be_retai_en, Res.string.pos_workflow_at_most_private_sources_can_be_retai_ar, LOCAL_PURCHASING_DOCUMENT_SOURCE_LIMIT))
            OutlinedButton(onClick = { controller.refreshPurchasingDocumentSources(token) }, enabled = ready,
                modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_read_saved_private_sources_en, Res.string.pos_workflow_read_saved_private_sources_ar)) }
            val sources = documents.sources
            when (sources) {
                null -> Text(posText(Res.string.pos_workflow_saved_private_sources_have_not_been_en, Res.string.pos_workflow_saved_private_sources_have_not_been_ar), style = MaterialTheme.typography.bodySmall)
                is LocalPurchasingDocumentSourcesResult.Unavailable -> Notice(localReadProblem(sources.problem, remoteMasterClient), caution = true, code = "POS-PUR-006", screen = "purchasing.document.card")
                is LocalPurchasingDocumentSourcesResult.Available -> {
                    if (sources.sources.isEmpty()) Text(posText(Res.string.pos_workflow_no_private_sources_are_available_und_en, Res.string.pos_workflow_no_private_sources_are_available_und_ar), style = MaterialTheme.typography.bodySmall)
                    sources.sources.forEach { source -> key(source.documentId.value) {
                        Surface(shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Outline)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                IdentifierText(posText(Res.string.pos_workflow_saved_document_id_en, Res.string.pos_workflow_saved_document_id_ar), source.documentId.value)
                                Text(source.originalFileName)
                                Text(posText(Res.string.pos_workflow_exact_original_size_bytes_en, Res.string.pos_workflow_exact_original_size_bytes_ar, source.originalByteLength),
                                    style = MaterialTheme.typography.bodySmall)
                                source.parentOriginalId?.let { IdentifierText(posText(Res.string.pos_workflow_parent_original_id_en, Res.string.pos_workflow_parent_original_id_ar), it.value) }
                                val transfer = documents.transfers[source.documentId]
                                if (transfer == null) Text(posText(Res.string.pos_workflow_saved_privately_branch_transfer_stat_en, Res.string.pos_workflow_saved_privately_branch_transfer_stat_ar), style = MaterialTheme.typography.bodySmall)
                                else DocumentaryTransferStatus(transfer)
                                documents.completionOriginalRefusals[source.documentId]?.let { operationId ->
                                    IdentifierText(posText(Res.string.pos_workflow_retained_original_refused_completion_en, Res.string.pos_workflow_retained_original_refused_completion_ar), operationId.value)
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { controller.transferPurchasingDocument(source.documentId, token) }, enabled = ready && !documents.hasDraft,
                                        modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_transfer_resume_same_original_en, Res.string.pos_workflow_transfer_resume_same_original_ar)) }
                                    val completionSaved = documents.completionSaveResult.let { it is LocalPurchasingDocumentSourceResult.Saved && it.documentId == source.documentId }
                                    if (source.parentOriginalId != null && transfer is LocalPurchasingDocumentTransferResult.Rejected &&
                                        transfer.code == "purchasing.document.stale_revision" && !completionSaved) {
                                        OutlinedButton(onClick = { controller.reviewPurchasingDocumentCompletion(source.documentId, token) },
                                            enabled = ready && !documents.hasDraft, modifier = Modifier.touchTarget()) {
                                            Text(posText(Res.string.pos_workflow_review_current_parent_revision_en, Res.string.pos_workflow_review_current_parent_revision_ar))
                                        }
                                    }
                                }
                            }
                        }
                    } }
                }
            }
            val orphanTransfers = remember(sources, documents.transfers) {
                val shownIds = (sources as? LocalPurchasingDocumentSourcesResult.Available)
                    ?.sources?.map { it.documentId }.orEmpty().toSet()
                documents.transfers.filterKeys { it !in shownIds }.entries.toList()
            }
            orphanTransfers.forEach { (documentId, transfer) ->
                key("orphan-transfer-${documentId.value}") {
                    DocumentaryTransferStatus(transfer)
                }
            }

            SectionHeading(posText(Res.string.pos_workflow_download_a_captured_original_en, Res.string.pos_workflow_download_a_captured_original_ar))
            val targets = controller.purchasingDocumentDownloadTargets(token)
            if (targets.isEmpty()) Text(posText(Res.string.pos_workflow_select_a_captured_original_in_the_do_en, Res.string.pos_workflow_select_a_captured_original_in_the_do_ar), style = MaterialTheme.typography.bodySmall)
            targets.forEach { target -> key("download-${target.reference.id.value}") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    IdentifierText((if (target.reference.kind == LocalRecordKind.PURCHASING_DOCUMENT_ATTACHMENT) posText(Res.string.pos_workflow_attachment_id_en, Res.string.pos_workflow_attachment_id_ar) else posText(Res.string.pos_workflow_original_id_en, Res.string.pos_workflow_original_id_ar)), target.reference.id.value)
                    Text(LocalAppLanguage.current.text(target.title))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { controller.previewPurchasingDocumentMedia(target.reference.id, token) }, enabled = ready && !documents.hasDraft,
                            modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_preview_captured_media_en, Res.string.pos_workflow_preview_captured_media_ar)) }
                        OutlinedButton(onClick = { controller.downloadPurchasingDocument(target.reference.id, token) }, enabled = ready && fileBound && !documents.hasDraft,
                            modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_choose_destination_and_download_orig_en, Res.string.pos_workflow_choose_destination_and_download_orig_ar)) }
                    }
                }
            } }
            documents.mediaPreview?.let { preview ->
                Surface(shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Outline)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        when (preview) {
                            is LocalPurchasingDocumentMediaPreviewResult.Loaded -> {
                                SectionHeading(posText(Res.string.pos_workflow_scoped_session_media_preview_en, Res.string.pos_workflow_scoped_session_media_preview_ar))
                                val thumbnail = controller.activePurchasingDocumentPreviewThumbnail(preview.documentId, token)
                                if (thumbnail != null) {
                                    Image(
                                        bitmap = thumbnail.bitmap,
                                        contentDescription = posText(Res.string.pos_workflow_scoped_session_media_thumbnail_x_en, Res.string.pos_workflow_scoped_session_media_thumbnail_x_ar, thumbnail.thumbnailWidthPx, thumbnail.thumbnailHeightPx),
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 220.dp),
                                    )
                                }
                                IdentifierText(posText(Res.string.pos_workflow_previewed_document_id_en, Res.string.pos_workflow_previewed_document_id_ar), preview.documentId.value)
                                Text(
                                    posText(Res.string.pos_workflow_verified_media_bytes_en, Res.string.pos_workflow_verified_media_bytes_ar, preview.mimeType, preview.byteCount),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    (if (preview.cacheHit) posText(Res.string.pos_workflow_loaded_from_session_scoped_cache_cle_en, Res.string.pos_workflow_loaded_from_session_scoped_cache_cle_ar) else posText(Res.string.pos_workflow_fetched_from_branch_and_cached_for_t_en, Res.string.pos_workflow_fetched_from_branch_and_cached_for_t_ar)),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                OutlinedButton(onClick = { controller.clearPurchasingDocumentPreview(token) }, enabled = ready,
                                    modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_close_media_preview_en, Res.string.pos_workflow_close_media_preview_ar)) }
                            }
                            is LocalPurchasingDocumentMediaPreviewResult.Unavailable -> {
                                IdentifierText(posText(Res.string.pos_reports_document_id_en, Res.string.pos_reports_document_id_ar), preview.documentId.value)
                                Notice(posText(Res.string.pos_workflow_scoped_media_preview_is_unavailable_en, Res.string.pos_workflow_scoped_media_preview_is_unavailable_ar), caution = true, code = "POS-PUR-005", screen = "purchasing.document.card")
                            }
                        }
                    }
                }
            }
            documents.download?.let { result ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    when (result) {
                        is LocalPurchasingDocumentDownloadResult.Saved -> {
                            IdentifierText(posText(Res.string.pos_workflow_downloaded_document_id_en, Res.string.pos_workflow_downloaded_document_id_ar), result.documentId.value)
                            Notice(posText(Res.string.pos_workflow_the_original_file_was_saved_to_the_c_en, Res.string.pos_workflow_the_original_file_was_saved_to_the_c_ar))
                        }
                        is LocalPurchasingDocumentDownloadResult.Cancelled -> Text(posText(Res.string.pos_workflow_destination_choice_cancelled_en, Res.string.pos_workflow_destination_choice_cancelled_ar))
                        is LocalPurchasingDocumentDownloadResult.Unavailable -> {
                            IdentifierText(posText(Res.string.pos_reports_document_id_en, Res.string.pos_reports_document_id_ar), result.documentId.value)
                            Notice(posText(Res.string.pos_workflow_original_download_was_not_confirmed_en, Res.string.pos_workflow_original_download_was_not_confirmed_ar), caution = true, code = "POS-PUR-004", screen = "purchasing.document.card")
                            Text(localProblem(result.problem), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocumentaryForm(
    draft: LocalPurchasingDocumentDraft,
    documents: LocalPurchasingDocumentPresentation,
    ready: Boolean,
    fileBound: Boolean,
    controller: LocalWorkflowController,
    token: NavigationToken,
    onUploadDocument: (DomainId?) -> Unit,
    onSaveOnly: () -> Unit,
) {
    val editable = ready && !draft.saveAttempted
    LaunchedEffect(draft.kind, draft.documentId, editable) {
        if (editable && draft.documentId.isEmpty()) {
            controller.newPurchasingDocumentId(token)
        }
    }
    SectionHeading(documentaryKind(draft.kind))
    val issueField = documents.inputIssue?.field
    val edit: (LocalPurchasingDocumentField, String) -> Unit = { field, value -> controller.editPurchasingDocument(field, value, token) }
    DocumentaryDraftField(draft.supplierId, LocalPurchasingDocumentField.SUPPLIER_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_exact_supplier_id_en, Res.string.pos_workflow_exact_supplier_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_exact_supplier_id_en, Res.string.pos_workflow_exact_supplier_id_ar), editable, issueField, edit)
    DocumentaryDraftField(draft.supplierRevision, LocalPurchasingDocumentField.SUPPLIER_REVISION, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_current_supplier_revision_en, Res.string.pos_workflow_current_supplier_revision_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_current_supplier_revision_en, Res.string.pos_workflow_current_supplier_revision_ar), editable, issueField, edit, integer = true)
    DocumentaryDraftField(draft.supplierReferenceOriginal, LocalPurchasingDocumentField.SUPPLIER_REFERENCE, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_original_supplier_reference_retained_en, Res.string.pos_workflow_original_supplier_reference_retained_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_original_supplier_reference_retained_en, Res.string.pos_workflow_original_supplier_reference_retained_ar), editable, issueField, edit, ltr = false)
    PosDatePickerField(
        valueIso = draft.documentDate.ifBlank { null },
        onValueChange = { iso -> edit(LocalPurchasingDocumentField.DOCUMENT_DATE, iso.orEmpty()) },
        label = posText(Res.string.pos_w12_b4_doc_date_label_en, Res.string.pos_w12_b4_doc_date_label_ar),
        enabled = editable,
        clearable = true,
        errorText = if (issueField == LocalPurchasingDocumentField.DOCUMENT_DATE) {
            documents.inputIssue.message.let { LocalAppLanguage.current.text(it) }
        } else null,
    )
    Text(posText(Res.string.pos_workflow_declared_purpose_en, Res.string.pos_workflow_declared_purpose_ar), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PurchasingEvidencePurposeV1.entries.forEach { purpose ->
            FilterChip(selected = draft.purpose == purpose, enabled = editable,
                onClick = { controller.choosePurchasingDocumentPurpose(purpose, token) },
                label = { Text(LocalAppLanguage.current.text(documentaryPurpose(purpose))) }, modifier = Modifier.touchTarget())
        }
    }
    when (draft.kind) {
        LocalPurchasingDocumentKind.PRIMARY -> Unit
        LocalPurchasingDocumentKind.ATTACHMENT -> {
            DocumentaryDraftField(draft.parentOriginalId, LocalPurchasingDocumentField.PARENT_ORIGINAL_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_captured_parent_original_id_en, Res.string.pos_workflow_captured_parent_original_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_captured_parent_original_id_en, Res.string.pos_workflow_captured_parent_original_id_ar), editable, issueField, edit)
            DocumentaryDraftField(draft.parentAttachmentsRevision, LocalPurchasingDocumentField.PARENT_ATTACHMENTS_REVISION, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_current_parent_attachments_revision_en, Res.string.pos_workflow_current_parent_attachments_revision_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_current_parent_attachments_revision_en, Res.string.pos_workflow_current_parent_attachments_revision_ar), editable, issueField, edit, integer = true)
        }
        LocalPurchasingDocumentKind.CORRECTION -> {
            DocumentaryDraftField(draft.correctionOf, LocalPurchasingDocumentField.CORRECTION_OF, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_original_document_id_being_corrected_en, Res.string.pos_workflow_original_document_id_being_corrected_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_original_document_id_being_corrected_en, Res.string.pos_workflow_original_document_id_being_corrected_ar), editable, issueField, edit)
            DocumentaryDraftField(draft.correctionReason, LocalPurchasingDocumentField.CORRECTION_REASON, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_correction_reason_en, Res.string.pos_workflow_correction_reason_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_correction_reason_en, Res.string.pos_workflow_correction_reason_ar), editable, issueField, edit, ltr = false)
            Text(posText(Res.string.pos_workflow_a_correction_is_a_distinct_linked_or_en, Res.string.pos_workflow_a_correction_is_a_distinct_linked_or_ar),
                style = MaterialTheme.typography.bodySmall)
        }
    }
    OutlinedButton(onClick = { controller.importPurchasingDocument(token) }, enabled = editable && fileBound,
        modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_choose_original_jpeg_png_or_pdf_en, Res.string.pos_workflow_choose_original_jpeg_png_or_pdf_ar)) }
    documents.selectedFile?.let { file ->
        OutlinedTextField(value = file.originalFileName, onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(posText(Res.string.pos_workflow_original_filename_from_chosen_file_en, Res.string.pos_workflow_original_filename_from_chosen_file_ar)) }, modifier = Modifier.fillMaxWidth())
        Text(posText(Res.string.pos_workflow_chosen_original_exact_bytes_en, Res.string.pos_workflow_chosen_original_exact_bytes_ar, file.media.name, file.byteCount),
            style = MaterialTheme.typography.bodySmall)
    }
    ExpandableDetailsSection(
        title = posText(Res.string.pos_w12_b4_advanced_en, Res.string.pos_w12_b4_advanced_ar),
        initiallyExpanded = issueField == LocalPurchasingDocumentField.DOCUMENT_ID,
    ) {
        DocumentaryDraftField(draft.documentId, LocalPurchasingDocumentField.DOCUMENT_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_document_id_lowercase_uuid_en, Res.string.pos_workflow_document_id_lowercase_uuid_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_document_id_lowercase_uuid_en, Res.string.pos_workflow_document_id_lowercase_uuid_ar), editable, issueField, edit)
        if (draft.documentId.isEmpty()) OutlinedButton(onClick = { controller.newPurchasingDocumentId(token) }, enabled = editable,
            modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_create_a_new_document_id_en, Res.string.pos_workflow_create_a_new_document_id_ar)) }
    }
    Text((if (draft.kind == LocalPurchasingDocumentKind.ATTACHMENT) posText(Res.string.pos_workflow_attachment_limit_256_kib_the_origina_en, Res.string.pos_workflow_attachment_limit_256_kib_the_origina_ar) else posText(Res.string.pos_workflow_original_file_limit_512_kib_the_orig_en, Res.string.pos_workflow_original_file_limit_512_kib_the_orig_ar)), style = MaterialTheme.typography.bodySmall)
    documents.fileProblem?.let { Notice(documentaryFileProblem(it), caution = true, code = "POS-PUR-003", screen = "purchasing.document.card") }
    if (documents.importCancelled) Text(posText(Res.string.pos_workflow_file_choice_cancelled_no_transfer_wa_en, Res.string.pos_workflow_file_choice_cancelled_no_transfer_wa_ar), style = MaterialTheme.typography.bodySmall)
    documents.inputIssue?.let { Notice(LocalAppLanguage.current.text(it.message), caution = true, code = "POS-PUR-002", screen = "purchasing.document.card") }
    if (draft.saveAttempted) Notice(posText(Res.string.pos_workflow_this_save_attempt_fixes_the_metadata_en, Res.string.pos_workflow_this_save_attempt_fixes_the_metadata_ar))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PosPrimaryButton(
            text = if (draft.saveAttempted) posText(Res.string.pos_workflow_retry_private_save_of_same_id_and_by_en, Res.string.pos_workflow_retry_private_save_of_same_id_and_by_ar)
            else posText(Res.string.pos_w12_b4_upload_document_en, Res.string.pos_w12_b4_upload_document_ar),
            onClick = { onUploadDocument(runCatching { DomainId(draft.documentId.trim()) }.getOrNull()) },
            enabled = ready && documents.selectedFile != null,
            glyph = Glyph.UPLOAD,
        )
        if (!draft.saveAttempted) OutlinedButton(
            onClick = onSaveOnly,
            enabled = ready && documents.selectedFile != null,
            modifier = Modifier.touchTarget(),
        ) { Text(posText(Res.string.pos_w12_b4_save_only_en, Res.string.pos_w12_b4_save_only_ar)) }
        OutlinedButton(onClick = { controller.discardPurchasingDocument(token) }, enabled = ready,
            modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_clear_private_form_and_file_en, Res.string.pos_workflow_clear_private_form_and_file_ar)) }
    }
}

@Composable
private fun DocumentaryDraftField(value: String, field: LocalPurchasingDocumentField, english: String, arabic: String,
    enabled: Boolean, issueField: LocalPurchasingDocumentField?, edit: (LocalPurchasingDocumentField, String) -> Unit,
    integer: Boolean = false, ltr: Boolean = true) {
    DocumentaryInput(value, LocalAppLanguage.current.text(LocalText(english, arabic)), enabled, integer = integer, ltr = ltr,
        error = issueField == field) { edit(field, it) }
}

@Composable
private fun DocumentaryInput(value: String, label: String, enabled: Boolean, integer: Boolean = false, ltr: Boolean = true,
    error: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = change, enabled = enabled, singleLine = true, isError = error,
        label = { Text(label) }, textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (integer) KeyboardType.Number else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth())
}

@Composable
private fun DocumentaryPrivateSaveStatus(result: LocalPurchasingDocumentSourceResult, completion: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when (result) {
            is LocalPurchasingDocumentSourceResult.Saved -> {
                IdentifierText(posText(Res.string.pos_workflow_privately_saved_document_id_en, Res.string.pos_workflow_privately_saved_document_id_ar), result.documentId.value)
                Notice(if (completion) posText(Res.string.pos_workflow_reviewed_completion_retry_saved_priv_en, Res.string.pos_workflow_reviewed_completion_retry_saved_priv_ar)
                else posText(Res.string.pos_workflow_the_original_source_is_saved_private_en, Res.string.pos_workflow_the_original_source_is_saved_private_ar))
            }
            is LocalPurchasingDocumentSourceResult.Unavailable -> {
                IdentifierText(posText(Res.string.pos_workflow_original_document_id_en, Res.string.pos_workflow_original_document_id_ar), result.documentId.value)
                Notice(posText(Res.string.pos_workflow_private_saving_was_not_confirmed_ret_en, Res.string.pos_workflow_private_saving_was_not_confirmed_ret_ar), caution = true, code = "POS-PUR-001", screen = "purchasing.document.card")
                Text(localProblem(result.problem), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DocumentaryTransferStatus(result: LocalPurchasingDocumentTransferResult) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when (result) {
            is LocalPurchasingDocumentTransferResult.Captured -> {
                StatusPill(posText(Res.string.pos_workflow_captured_at_branch_documentary_only_en, Res.string.pos_workflow_captured_at_branch_documentary_only_ar))
                IdentifierText(posText(Res.string.pos_workflow_complete_operation_id_en, Res.string.pos_workflow_complete_operation_id_ar), result.completeOperationId.value)
            }
            is LocalPurchasingDocumentTransferResult.Rejected -> {
                StatusPill(posText(Res.string.pos_workflow_recorded_refusal_original_retained_en, Res.string.pos_workflow_recorded_refusal_original_retained_ar), caution = true)
                IdentifierText(posText(Res.string.pos_workflow_immutable_refused_operation_id_en, Res.string.pos_workflow_immutable_refused_operation_id_ar), result.operationId.value)
                Text(result.code, style = MaterialTheme.typography.bodySmall)
            }
            is LocalPurchasingDocumentTransferResult.Unresolved -> {
                StatusPill(posText(Res.string.pos_workflow_transfer_unresolved_resume_same_sour_en, Res.string.pos_workflow_transfer_unresolved_resume_same_sour_ar), caution = true)
                IdentifierText(posText(Res.string.pos_workflow_original_document_id_en, Res.string.pos_workflow_original_document_id_ar), result.documentId.value)
                result.operationId?.let { IdentifierText(posText(Res.string.pos_workflow_original_unresolved_operation_id_en, Res.string.pos_workflow_original_unresolved_operation_id_ar), it.value) }
                Text(localProblem(result.problem), style = MaterialTheme.typography.bodySmall)
                Text(posText(Res.string.pos_workflow_no_missing_reply_is_treated_as_absen_en, Res.string.pos_workflow_no_missing_reply_is_treated_as_absen_ar), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun documentaryKind(kind: LocalPurchasingDocumentKind): String = when (kind) {
    LocalPurchasingDocumentKind.PRIMARY -> posText(Res.string.pos_workflow_doc_kind_primary_en, Res.string.pos_workflow_doc_kind_primary_ar)
    LocalPurchasingDocumentKind.CORRECTION -> posText(Res.string.pos_workflow_doc_kind_correction_en, Res.string.pos_workflow_doc_kind_correction_ar)
    LocalPurchasingDocumentKind.ATTACHMENT -> posText(Res.string.pos_workflow_doc_kind_attachment_en, Res.string.pos_workflow_doc_kind_attachment_ar)
}

private fun documentaryPurpose(purpose: PurchasingEvidencePurposeV1): LocalText = when (purpose) {
    PurchasingEvidencePurposeV1.SUPPLIER_DELIVERY -> posLocalText(Res.string.pos_workflow_supplier_delivery_en, Res.string.pos_workflow_supplier_delivery_ar)
    PurchasingEvidencePurposeV1.OWNERSHIP_ATTESTATION -> posLocalText(Res.string.pos_workflow_ownership_attestation_en, Res.string.pos_workflow_ownership_attestation_ar)
    PurchasingEvidencePurposeV1.INSPECTION -> posLocalText(Res.string.pos_workflow_inspection_en, Res.string.pos_workflow_inspection_ar)
    PurchasingEvidencePurposeV1.PURCHASE_AGREEMENT -> posLocalText(Res.string.pos_workflow_purchase_agreement_en, Res.string.pos_workflow_purchase_agreement_ar)
    PurchasingEvidencePurposeV1.SUPPLIER_INVOICE -> posLocalText(Res.string.pos_workflow_supplier_invoice_en, Res.string.pos_workflow_supplier_invoice_ar)
    PurchasingEvidencePurposeV1.SUPPLIER_DISPATCH -> posLocalText(Res.string.pos_workflow_supplier_dispatch_en, Res.string.pos_workflow_supplier_dispatch_ar)
    PurchasingEvidencePurposeV1.CLAIM_SUPPORT -> posLocalText(Res.string.pos_workflow_claim_support_en, Res.string.pos_workflow_claim_support_ar)
}

@Composable
private fun documentaryFileProblem(problem: LocalPurchasingDocumentFileProblem): String = when (problem) {
    LocalPurchasingDocumentFileProblem.NOT_BOUND -> posText(Res.string.pos_workflow_native_file_selection_and_download_a_en, Res.string.pos_workflow_native_file_selection_and_download_a_ar)
    LocalPurchasingDocumentFileProblem.ACCESS_CHANGED -> posText(Res.string.pos_workflow_current_file_access_ended_before_com_en, Res.string.pos_workflow_current_file_access_ended_before_com_ar)
    LocalPurchasingDocumentFileProblem.BUSY -> posText(Res.string.pos_workflow_a_native_file_choice_is_already_open_en, Res.string.pos_workflow_a_native_file_choice_is_already_open_ar)
    LocalPurchasingDocumentFileProblem.INVALID_FILE_NAME -> posText(Res.string.pos_workflow_the_original_filename_is_unavailable_en, Res.string.pos_workflow_the_original_filename_is_unavailable_ar)
    LocalPurchasingDocumentFileProblem.UNSUPPORTED_MEDIA -> posText(Res.string.pos_workflow_choose_a_complete_original_jpeg_png_en, Res.string.pos_workflow_choose_a_complete_original_jpeg_png_ar)
    LocalPurchasingDocumentFileProblem.TOO_LARGE -> posText(Res.string.pos_workflow_the_chosen_original_exceeds_the_512_en, Res.string.pos_workflow_the_chosen_original_exceeds_the_512_ar)
    LocalPurchasingDocumentFileProblem.EMPTY_FILE -> posText(Res.string.pos_workflow_the_chosen_original_file_is_empty_en, Res.string.pos_workflow_the_chosen_original_file_is_empty_ar)
    LocalPurchasingDocumentFileProblem.PERMISSION_DENIED -> posText(Res.string.pos_workflow_the_native_file_provider_denied_acce_en, Res.string.pos_workflow_the_native_file_provider_denied_acce_ar)
    LocalPurchasingDocumentFileProblem.IO_FAILED, LocalPurchasingDocumentFileProblem.CLOSE_FAILED,
    LocalPurchasingDocumentFileProblem.OUTPUT_MISMATCH, LocalPurchasingDocumentFileProblem.CLEANUP_FAILED,
    LocalPurchasingDocumentFileProblem.ALREADY_USED -> posText(Res.string.pos_workflow_native_file_handling_did_not_complet_en, Res.string.pos_workflow_native_file_handling_did_not_complet_ar, problem.name)
}
