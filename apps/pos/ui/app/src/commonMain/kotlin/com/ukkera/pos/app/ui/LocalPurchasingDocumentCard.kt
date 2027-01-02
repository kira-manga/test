package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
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

    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val fallbackSupplier = posText(Res.string.pos_w18_sp_fallback_supplier_en, Res.string.pos_w18_sp_fallback_supplier_ar)
    val fallbackDocument = posText(Res.string.pos_w18_sp_fallback_document_en, Res.string.pos_w18_sp_fallback_document_ar)
    val targets = controller.purchasingDocumentDownloadTargets(token)
    val supplierOptions = remember(state.page, language, fallbackSupplier) {
        val fromRecords = state.page?.records.orEmpty()
            .filter { it.reference.kind == LocalRecordKind.SUPPLIER }
            .map { rec ->
                PosPickerOption(
                    id = rec.reference.id.value,
                    value = rec.reference,
                    title = sanitizeDisplayTitle(language.text(rec.title), fallbackSupplier),
                    badge = rec.status?.let { language.text(it) },
                )
            }
        val fromForms = state.page?.forms.orEmpty()
            .flatMap { form -> form.fields.filterIsInstance<LocalFormField.Scalar>() }
            .filter { it.field == LocalField.SUPPLIER_ID }
            .flatMap { it.references }
            .filter { it.reference.kind == LocalRecordKind.SUPPLIER }
            .map { choice ->
                PosPickerOption(
                    id = choice.reference.id.value,
                    value = choice.reference,
                    title = sanitizeDisplayTitle(language.text(choice.label), fallbackSupplier),
                )
            }
        (fromRecords + fromForms).distinctBy { it.id }
    }
    val parentDocOptions = remember(state.page, targets, language, fallbackDocument) {
        val fromRecords = state.page?.records.orEmpty()
            .filter { it.reference.kind == LocalRecordKind.PURCHASING_DOCUMENT }
            .map { rec ->
                PosPickerOption(
                    id = rec.reference.id.value,
                    value = rec.reference,
                    title = sanitizeDisplayTitle(language.text(rec.title), fallbackDocument),
                    badge = rec.status?.let { language.text(it) },
                )
            }
        val fromTargets = targets
            .filter { it.reference.kind == LocalRecordKind.PURCHASING_DOCUMENT }
            .map { rec ->
                PosPickerOption(
                    id = rec.reference.id.value,
                    value = rec.reference,
                    title = sanitizeDisplayTitle(language.text(rec.title), fallbackDocument),
                )
            }
        (fromRecords + fromTargets).distinctBy { it.id }
    }

    PosCard {
        Wave17IconHeader(
            glyph = Glyph.ORDER,
            title = posText(Res.string.pos_w17_cp_doc_title_en, Res.string.pos_w17_cp_doc_title_ar),
            subtitle = posText(Res.string.pos_w17_cp_doc_sub_en, Res.string.pos_w17_cp_doc_sub_ar),
        )
        if (!fileBound) Notice(documentaryFileProblem(LocalPurchasingDocumentFileProblem.NOT_BOUND), caution = true, code = "POS-PUR-008", screen = "purchasing.document.card")
        if (documents.draft == null && documents.completionRetry == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LocalPurchasingDocumentKind.entries.forEach { kind ->
                    if (kind == LocalPurchasingDocumentKind.PRIMARY) {
                        PosPrimaryButton(
                            text = documentaryKind(kind),
                            glyph = Glyph.UPLOAD,
                            onClick = { controller.openPurchasingDocument(kind, token) },
                            enabled = ready && fileBound,
                        )
                    } else {
                        PosSecondaryButton(
                            text = documentaryKind(kind),
                            glyph = Glyph.PLUS,
                            onClick = { controller.openPurchasingDocument(kind, token) },
                            enabled = ready && fileBound,
                        )
                    }
                }
            }
        }
        documents.draft?.let { draft ->
            DocumentaryForm(
                draft = draft,
                documents = documents,
                supplierOptions = supplierOptions,
                parentDocOptions = parentDocOptions,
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
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface.sunken,
                shape = RoundedCornerShape(tokens.radius.xl),
                border = BorderStroke(1.dp, tokens.border.subtle),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CardHeading(
                            title = posText(Res.string.pos_workflow_review_an_attachment_completion_retr_en, Res.string.pos_workflow_review_an_attachment_completion_retr_ar),
                            modifier = Modifier.weight(1f),
                        )
                        PurchasingDocumentInfoButton(
                            entries = listOf(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_workflow_saved_child_document_id_en, Res.string.pos_workflow_saved_child_document_id_ar),
                                    value = retry.documentId.value,
                                ),
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_workflow_immutable_refused_completion_operati_en, Res.string.pos_workflow_immutable_refused_completion_operati_ar),
                                    value = retry.refusedCompleteOperationId.value,
                                ),
                            ),
                        )
                    }
                    Notice(posText(Res.string.pos_workflow_enter_the_parent_s_current_attachmen_en, Res.string.pos_workflow_enter_the_parent_s_current_attachmen_ar), info = true)
                    DocumentaryInput(retry.parentAttachmentsRevision, posText(Res.string.pos_workflow_reviewed_parent_attachments_revision_en, Res.string.pos_workflow_reviewed_parent_attachments_revision_ar),
                        ready && !retry.saveAttempted, integer = true,
                        error = documents.inputIssue?.field == LocalPurchasingDocumentField.PARENT_ATTACHMENTS_REVISION) {
                        controller.editPurchasingDocumentCompletionRevision(it, token)
                    }
                    documents.inputIssue?.let { Notice(language.text(it.message), caution = true, code = "POS-PUR-007", screen = "purchasing.document.card") }
                    if (retry.saveAttempted) Notice(posText(Res.string.pos_workflow_the_reviewed_revision_and_original_r_en, Res.string.pos_workflow_the_reviewed_revision_and_original_r_ar), info = true)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_workflow_save_reviewed_completion_retry_en, Res.string.pos_workflow_save_reviewed_completion_retry_ar),
                            glyph = Glyph.CHECK,
                            onClick = { controller.savePurchasingDocumentCompletionRetry(token) },
                            enabled = ready,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_cp_doc_clear_en, Res.string.pos_w17_cp_doc_clear_ar),
                            onClick = { controller.discardPurchasingDocument(token) },
                            enabled = ready,
                        )
                    }
                }
            }
        }
        documents.saveResult?.let { result -> DocumentaryPrivateSaveStatus(result, completion = false) }
        documents.completionSaveResult?.let { result -> DocumentaryPrivateSaveStatus(result, completion = true) }

        HorizontalDivider(color = tokens.border.subtle)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = posText(Res.string.pos_workflow_saved_private_sources_transfer_resum_en, Res.string.pos_workflow_saved_private_sources_transfer_resum_ar),
                subtitle = posText(Res.string.pos_workflow_at_most_private_sources_can_be_retai_en, Res.string.pos_workflow_at_most_private_sources_can_be_retai_ar, LOCAL_PURCHASING_DOCUMENT_SOURCE_LIMIT),
                modifier = Modifier.weight(1f),
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_workflow_read_saved_private_sources_en, Res.string.pos_workflow_read_saved_private_sources_ar),
                glyph = Glyph.REFRESH,
                onClick = { controller.refreshPurchasingDocumentSources(token) },
                enabled = ready,
            )
        }
        val sources = documents.sources
        when (sources) {
            null -> Text(posText(Res.string.pos_workflow_saved_private_sources_have_not_been_en, Res.string.pos_workflow_saved_private_sources_have_not_been_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
            is LocalPurchasingDocumentSourcesResult.Unavailable -> Notice(localReadProblem(sources.problem, remoteMasterClient), caution = true, code = "POS-PUR-006", screen = "purchasing.document.card")
            is LocalPurchasingDocumentSourcesResult.Available -> {
                if (sources.sources.isEmpty()) Text(posText(Res.string.pos_workflow_no_private_sources_are_available_und_en, Res.string.pos_workflow_no_private_sources_are_available_und_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
                sources.sources.forEach { source -> key(source.documentId.value) {
                    val transfer = documents.transfers[source.documentId]
                    val sourceDetailEntries = buildList {
                        add(
                            PosTechnicalDetailEntry(
                                label = posText(Res.string.pos_workflow_saved_document_id_en, Res.string.pos_workflow_saved_document_id_ar),
                                value = source.documentId.value,
                            ),
                        )
                        source.parentOriginalId?.let { parentId ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_workflow_parent_original_id_en, Res.string.pos_workflow_parent_original_id_ar),
                                    value = parentId.value,
                                ),
                            )
                        }
                        documents.completionOriginalRefusals[source.documentId]?.let { operationId ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_workflow_retained_original_refused_completion_en, Res.string.pos_workflow_retained_original_refused_completion_ar),
                                    value = operationId.value,
                                ),
                            )
                        }
                        if (transfer is LocalPurchasingDocumentTransferResult.Rejected && transfer.code.isNotBlank()) {
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_w18_sp_doc_refusal_code_en, Res.string.pos_w18_sp_doc_refusal_code_ar),
                                    value = transfer.code,
                                ),
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = tokens.surface.sunken,
                        shape = RoundedCornerShape(tokens.radius.xl),
                        border = BorderStroke(1.dp, tokens.border.subtle),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = tokens.surface.card,
                                    shape = RoundedCornerShape(tokens.radius.lg),
                                    border = BorderStroke(1.dp, tokens.border.default),
                                ) {
                                    PosIcon(
                                        glyph = Glyph.ORDER,
                                        tint = tokens.brand.action,
                                        modifier = Modifier.padding(8.dp).size(18.dp),
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        source.originalFileName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = tokens.text.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        posText(
                                            Res.string.pos_w17_cp_doc_saved_size_en,
                                            Res.string.pos_w17_cp_doc_saved_size_ar,
                                            formatStorageBytes(source.originalByteLength.toLong(), language),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.text.secondary,
                                    )
                                }
                                if (transfer == null) {
                                    StatusPill(
                                        text = posText(Res.string.pos_w17_cp_doc_status_local_en, Res.string.pos_w17_cp_doc_status_local_ar),
                                        info = true,
                                    )
                                }
                                PurchasingDocumentInfoButton(entries = sourceDetailEntries)
                            }
                            if (transfer != null) DocumentaryTransferStatus(transfer, showCodeInline = false)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_w17_cp_doc_transfer_btn_en, Res.string.pos_w17_cp_doc_transfer_btn_ar),
                                    glyph = Glyph.UPLOAD,
                                    onClick = { controller.transferPurchasingDocument(source.documentId, token) },
                                    enabled = ready && !documents.hasDraft,
                                )
                                val completionSaved = documents.completionSaveResult.let { it is LocalPurchasingDocumentSourceResult.Saved && it.documentId == source.documentId }
                                if (source.parentOriginalId != null && transfer is LocalPurchasingDocumentTransferResult.Rejected &&
                                    transfer.code == "purchasing.document.stale_revision" && !completionSaved) {
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_workflow_review_current_parent_revision_en, Res.string.pos_workflow_review_current_parent_revision_ar),
                                        onClick = { controller.reviewPurchasingDocumentCompletion(source.documentId, token) },
                                        enabled = ready && !documents.hasDraft,
                                    )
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
                val orphanEntries = buildList {
                    add(
                        PosTechnicalDetailEntry(
                            label = posText(Res.string.pos_reports_document_id_en, Res.string.pos_reports_document_id_ar),
                            value = documentId.value,
                        ),
                    )
                    if (transfer is LocalPurchasingDocumentTransferResult.Rejected && transfer.code.isNotBlank()) {
                        add(
                            PosTechnicalDetailEntry(
                                label = posText(Res.string.pos_w18_sp_doc_refusal_code_en, Res.string.pos_w18_sp_doc_refusal_code_ar),
                                value = transfer.code,
                            ),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DocumentaryTransferStatus(transfer, showCodeInline = false)
                    }
                    PurchasingDocumentInfoButton(entries = orphanEntries)
                }
            }
        }

        HorizontalDivider(color = tokens.border.subtle)

        CardHeading(posText(Res.string.pos_workflow_download_a_captured_original_en, Res.string.pos_workflow_download_a_captured_original_ar))
        if (targets.isEmpty()) Text(posText(Res.string.pos_workflow_select_a_captured_original_in_the_do_en, Res.string.pos_workflow_select_a_captured_original_in_the_do_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
        targets.forEach { target -> key("download-${target.reference.id.value}") {
            val cleanTitle = sanitizeDisplayTitle(language.text(target.title), fallbackDocument)
            val targetIdLabel = if (target.reference.kind == LocalRecordKind.PURCHASING_DOCUMENT_ATTACHMENT) {
                posText(Res.string.pos_workflow_attachment_id_en, Res.string.pos_workflow_attachment_id_ar)
            } else {
                posText(Res.string.pos_workflow_original_id_en, Res.string.pos_workflow_original_id_ar)
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface.sunken,
                shape = RoundedCornerShape(tokens.radius.xl),
                border = BorderStroke(1.dp, tokens.border.subtle),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosIcon(Glyph.ORDER, tint = tokens.brand.action, size = 18.dp)
                        Text(
                            cleanTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.text.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        target.status?.let { st ->
                            StatusPill(text = language.text(st), info = true)
                        }
                        PurchasingDocumentInfoButton(
                            entries = listOf(
                                PosTechnicalDetailEntry(
                                    label = targetIdLabel,
                                    value = target.reference.id.value,
                                ),
                            ),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosSecondaryButton(
                            text = posText(Res.string.pos_workflow_preview_captured_media_en, Res.string.pos_workflow_preview_captured_media_ar),
                            glyph = Glyph.EYE,
                            onClick = { controller.previewPurchasingDocumentMedia(target.reference.id, token) },
                            enabled = ready && !documents.hasDraft,
                        )
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w17_cp_doc_download_btn_en, Res.string.pos_w17_cp_doc_download_btn_ar),
                            glyph = Glyph.DOWNLOAD,
                            onClick = { controller.downloadPurchasingDocument(target.reference.id, token) },
                            enabled = ready && fileBound && !documents.hasDraft,
                        )
                    }
                }
            }
        } }
        documents.mediaPreview?.let { preview ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface.sunken,
                shape = RoundedCornerShape(tokens.radius.xl),
                border = BorderStroke(1.dp, tokens.border.subtle),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (preview) {
                        is LocalPurchasingDocumentMediaPreviewResult.Loaded -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CardHeading(
                                    title = posText(Res.string.pos_workflow_scoped_session_media_preview_en, Res.string.pos_workflow_scoped_session_media_preview_ar),
                                    modifier = Modifier.weight(1f),
                                )
                                PurchasingDocumentInfoButton(
                                    entries = listOf(
                                        PosTechnicalDetailEntry(
                                            label = posText(Res.string.pos_workflow_previewed_document_id_en, Res.string.pos_workflow_previewed_document_id_ar),
                                            value = preview.documentId.value,
                                        ),
                                    ),
                                )
                            }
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
                            Text(
                                posText(Res.string.pos_workflow_verified_media_bytes_en, Res.string.pos_workflow_verified_media_bytes_ar, preview.mimeType, preview.byteCount),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                (if (preview.cacheHit) posText(Res.string.pos_workflow_loaded_from_session_scoped_cache_cle_en, Res.string.pos_workflow_loaded_from_session_scoped_cache_cle_ar) else posText(Res.string.pos_workflow_fetched_from_branch_and_cached_for_t_en, Res.string.pos_workflow_fetched_from_branch_and_cached_for_t_ar)),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                            PosSecondaryButton(
                                text = posText(Res.string.pos_workflow_close_media_preview_en, Res.string.pos_workflow_close_media_preview_ar),
                                glyph = Glyph.CLOSE,
                                onClick = { controller.clearPurchasingDocumentPreview(token) },
                                enabled = ready,
                            )
                        }
                        is LocalPurchasingDocumentMediaPreviewResult.Unavailable -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Notice(
                                    posText(Res.string.pos_workflow_scoped_media_preview_is_unavailable_en, Res.string.pos_workflow_scoped_media_preview_is_unavailable_ar),
                                    caution = true,
                                    code = "POS-PUR-005",
                                    screen = "purchasing.document.card",
                                    modifier = Modifier.weight(1f),
                                )
                                PurchasingDocumentInfoButton(
                                    entries = listOf(
                                        PosTechnicalDetailEntry(
                                            label = posText(Res.string.pos_reports_document_id_en, Res.string.pos_reports_document_id_ar),
                                            value = preview.documentId.value,
                                        ),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
        documents.download?.let { result ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                when (result) {
                    is LocalPurchasingDocumentDownloadResult.Saved -> {
                        Notice(posText(Res.string.pos_workflow_the_original_file_was_saved_to_the_c_en, Res.string.pos_workflow_the_original_file_was_saved_to_the_c_ar))
                    }
                    is LocalPurchasingDocumentDownloadResult.Cancelled -> Text(posText(Res.string.pos_workflow_destination_choice_cancelled_en, Res.string.pos_workflow_destination_choice_cancelled_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
                    is LocalPurchasingDocumentDownloadResult.Unavailable -> {
                        Notice(posText(Res.string.pos_workflow_original_download_was_not_confirmed_en, Res.string.pos_workflow_original_download_was_not_confirmed_ar), caution = true, code = "POS-PUR-004", screen = "purchasing.document.card")
                        Text(localProblem(result.problem), style = MaterialTheme.typography.bodySmall, color = Muted)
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
    supplierOptions: List<PosPickerOption<LocalRecordReference>>,
    parentDocOptions: List<PosPickerOption<LocalRecordReference>>,
    ready: Boolean,
    fileBound: Boolean,
    controller: LocalWorkflowController,
    token: NavigationToken,
    onUploadDocument: (DomainId?) -> Unit,
    onSaveOnly: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val editable = ready && !draft.saveAttempted
    LaunchedEffect(draft.kind, draft.documentId, editable) {
        if (editable && draft.documentId.isEmpty()) {
            controller.newPurchasingDocumentId(token)
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = tokens.surface.sunken,
        shape = RoundedCornerShape(tokens.radius.xl),
        border = BorderStroke(1.dp, tokens.border.subtle),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        CardHeading(documentaryKind(draft.kind))
        val issueField = documents.inputIssue?.field
        val edit: (LocalPurchasingDocumentField, String) -> Unit = { field, value -> controller.editPurchasingDocument(field, value, token) }

        val selectedSupplierOpt = supplierOptions.firstOrNull { it.id == draft.supplierId.trim() }
        if (supplierOptions.isNotEmpty()) {
            PosSearchablePickerField(
                selected = selectedSupplierOpt,
                options = supplierOptions,
                onSelect = { opt ->
                    if (editable) {
                        edit(LocalPurchasingDocumentField.SUPPLIER_ID, opt?.value?.id?.value.orEmpty())
                        opt?.value?.revision?.value?.toString()?.let { rev ->
                            edit(LocalPurchasingDocumentField.SUPPLIER_REVISION, rev)
                        }
                    }
                },
                label = posText(Res.string.pos_w17_cp_doc_supplier_picker_en, Res.string.pos_w17_cp_doc_supplier_picker_ar),
                placeholder = posText(Res.string.pos_w17_cp_doc_supplier_placeholder_en, Res.string.pos_w17_cp_doc_supplier_placeholder_ar),
                enabled = editable,
                clearable = true,
            )
        }

        if (draft.kind != LocalPurchasingDocumentKind.PRIMARY && parentDocOptions.isNotEmpty()) {
            val activeLinkId = if (draft.kind == LocalPurchasingDocumentKind.ATTACHMENT) draft.parentOriginalId else draft.correctionOf
            val selectedParentOpt = parentDocOptions.firstOrNull { it.id == activeLinkId.trim() }
            PosSearchablePickerField(
                selected = selectedParentOpt,
                options = parentDocOptions,
                onSelect = { opt ->
                    if (editable) {
                        val nextId = opt?.value?.id?.value.orEmpty()
                        if (draft.kind == LocalPurchasingDocumentKind.ATTACHMENT) {
                            edit(LocalPurchasingDocumentField.PARENT_ORIGINAL_ID, nextId)
                            opt?.value?.revision?.value?.toString()?.let { rev ->
                                edit(LocalPurchasingDocumentField.PARENT_ATTACHMENTS_REVISION, rev)
                            }
                        } else {
                            edit(LocalPurchasingDocumentField.CORRECTION_OF, nextId)
                        }
                    }
                },
                label = posText(Res.string.pos_w17_cp_doc_parent_picker_en, Res.string.pos_w17_cp_doc_parent_picker_ar),
                placeholder = posText(Res.string.pos_w17_cp_doc_parent_placeholder_en, Res.string.pos_w17_cp_doc_parent_placeholder_ar),
                enabled = editable,
                clearable = true,
            )
        }

        Wave17ResponsivePair(
            first = {
                DocumentaryDraftField(draft.supplierReferenceOriginal, LocalPurchasingDocumentField.SUPPLIER_REFERENCE, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_original_supplier_reference_retained_en, Res.string.pos_workflow_original_supplier_reference_retained_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_original_supplier_reference_retained_en, Res.string.pos_workflow_original_supplier_reference_retained_ar), editable, issueField, edit, ltr = false)
            },
            second = {
                PosDatePickerField(
                    valueIso = draft.documentDate.ifBlank { null },
                    onValueChange = { iso -> edit(LocalPurchasingDocumentField.DOCUMENT_DATE, iso.orEmpty()) },
                    label = posText(Res.string.pos_w12_b4_doc_date_label_en, Res.string.pos_w12_b4_doc_date_label_ar),
                    enabled = editable,
                    clearable = true,
                    errorText = if (issueField == LocalPurchasingDocumentField.DOCUMENT_DATE) {
                        documents.inputIssue.message.let { language.text(it) }
                    } else null,
                )
            },
        )

        Text(posText(Res.string.pos_workflow_declared_purpose_en, Res.string.pos_workflow_declared_purpose_ar), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PurchasingEvidencePurposeV1.entries.forEach { purpose ->
                PosChip(
                    selected = draft.purpose == purpose,
                    enabled = editable,
                    onClick = { controller.choosePurchasingDocumentPurpose(purpose, token) },
                    label = language.text(documentaryPurpose(purpose)),
                )
            }
        }

        if (draft.kind == LocalPurchasingDocumentKind.CORRECTION) {
            DocumentaryDraftField(draft.correctionReason, LocalPurchasingDocumentField.CORRECTION_REASON, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_correction_reason_en, Res.string.pos_workflow_correction_reason_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_correction_reason_en, Res.string.pos_workflow_correction_reason_ar), editable, issueField, edit, ltr = false)
            Text(posText(Res.string.pos_workflow_a_correction_is_a_distinct_linked_or_en, Res.string.pos_workflow_a_correction_is_a_distinct_linked_or_ar),
                style = MaterialTheme.typography.bodySmall, color = Muted)
        }

        // Support lookup / manual record references live in a 1-step modal sheet (zero raw UUID fields inline)
        var showManualLinksSheet by remember(draft.kind) { mutableStateOf(false) }
        PosSecondaryButton(
            text = posText(Res.string.pos_w18_sp_manual_refs_title_en, Res.string.pos_w18_sp_manual_refs_title_ar),
            glyph = Glyph.INFO,
            onClick = { showManualLinksSheet = true },
            enabled = true,
        )
        PosModalSheet(
            visible = showManualLinksSheet,
            onDismissRequest = { showManualLinksSheet = false },
            title = posText(Res.string.pos_w18_sp_manual_refs_title_en, Res.string.pos_w18_sp_manual_refs_title_ar),
            subtitle = posText(Res.string.pos_w18_sp_manual_refs_sub_en, Res.string.pos_w18_sp_manual_refs_sub_ar),
            maxDialogWidth = 560.dp,
            footer = {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w18_sp_done_en, Res.string.pos_w18_sp_done_ar),
                    onClick = { showManualLinksSheet = false },
                )
            },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Wave17ResponsivePair(
                    first = {
                        DocumentaryDraftField(draft.supplierId, LocalPurchasingDocumentField.SUPPLIER_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_exact_supplier_id_en, Res.string.pos_workflow_exact_supplier_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_exact_supplier_id_en, Res.string.pos_workflow_exact_supplier_id_ar), editable, issueField, edit)
                    },
                    second = {
                        DocumentaryDraftField(draft.supplierRevision, LocalPurchasingDocumentField.SUPPLIER_REVISION, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_current_supplier_revision_en, Res.string.pos_workflow_current_supplier_revision_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_current_supplier_revision_en, Res.string.pos_workflow_current_supplier_revision_ar), editable, issueField, edit, integer = true)
                    },
                )
                when (draft.kind) {
                    LocalPurchasingDocumentKind.PRIMARY -> Unit
                    LocalPurchasingDocumentKind.ATTACHMENT -> {
                        Wave17ResponsivePair(
                            first = {
                                DocumentaryDraftField(draft.parentOriginalId, LocalPurchasingDocumentField.PARENT_ORIGINAL_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_captured_parent_original_id_en, Res.string.pos_workflow_captured_parent_original_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_captured_parent_original_id_en, Res.string.pos_workflow_captured_parent_original_id_ar), editable, issueField, edit)
                            },
                            second = {
                                DocumentaryDraftField(draft.parentAttachmentsRevision, LocalPurchasingDocumentField.PARENT_ATTACHMENTS_REVISION, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_current_parent_attachments_revision_en, Res.string.pos_workflow_current_parent_attachments_revision_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_current_parent_attachments_revision_en, Res.string.pos_workflow_current_parent_attachments_revision_ar), editable, issueField, edit, integer = true)
                            },
                        )
                    }
                    LocalPurchasingDocumentKind.CORRECTION -> {
                        DocumentaryDraftField(draft.correctionOf, LocalPurchasingDocumentField.CORRECTION_OF, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_original_document_id_being_corrected_en, Res.string.pos_workflow_original_document_id_being_corrected_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_original_document_id_being_corrected_en, Res.string.pos_workflow_original_document_id_being_corrected_ar), editable, issueField, edit)
                    }
                }
                DocumentaryDraftField(draft.documentId, LocalPurchasingDocumentField.DOCUMENT_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_w18_sp_doc_ref_id_en, Res.string.pos_w18_sp_doc_ref_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_w18_sp_doc_ref_id_en, Res.string.pos_w18_sp_doc_ref_id_ar), editable, issueField, edit)
                if (draft.documentId.isEmpty()) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_workflow_create_a_new_document_id_en, Res.string.pos_workflow_create_a_new_document_id_ar),
                        glyph = Glyph.REFRESH,
                        onClick = { controller.newPurchasingDocumentId(token) },
                        enabled = editable,
                    )
                }
            }
        }

        PosSecondaryButton(
            text = posText(Res.string.pos_w17_cp_doc_choose_file_en, Res.string.pos_w17_cp_doc_choose_file_ar),
            glyph = Glyph.UPLOAD,
            onClick = { controller.importPurchasingDocument(token) },
            enabled = editable && fileBound,
        )
        documents.selectedFile?.let { file ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface.card,
                shape = RoundedCornerShape(tokens.radius.lg),
                border = BorderStroke(1.dp, tokens.border.default),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PosIcon(Glyph.ORDER, tint = tokens.brand.action, size = 18.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(file.originalFileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            posText(
                                Res.string.pos_w17_cp_doc_file_size_en,
                                Res.string.pos_w17_cp_doc_file_size_ar,
                                file.media.name,
                                formatStorageBytes(file.byteCount.toLong(), language),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.text.secondary,
                        )
                    }
                    StatusPill(text = file.media.name, info = true)
                }
            }
        }
        Text((if (draft.kind == LocalPurchasingDocumentKind.ATTACHMENT) posText(Res.string.pos_workflow_attachment_limit_256_kib_the_origina_en, Res.string.pos_workflow_attachment_limit_256_kib_the_origina_ar) else posText(Res.string.pos_workflow_original_file_limit_512_kib_the_orig_en, Res.string.pos_workflow_original_file_limit_512_kib_the_orig_ar)), style = MaterialTheme.typography.bodySmall, color = Muted)
        documents.fileProblem?.let { Notice(documentaryFileProblem(it), caution = true, code = "POS-PUR-003", screen = "purchasing.document.card") }
        if (documents.importCancelled) Text(posText(Res.string.pos_workflow_file_choice_cancelled_no_transfer_wa_en, Res.string.pos_workflow_file_choice_cancelled_no_transfer_wa_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
        documents.inputIssue?.let { Notice(language.text(it.message), caution = true, code = "POS-PUR-002", screen = "purchasing.document.card") }
        if (draft.saveAttempted) Notice(posText(Res.string.pos_workflow_this_save_attempt_fixes_the_metadata_en, Res.string.pos_workflow_this_save_attempt_fixes_the_metadata_ar), info = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PosPrimaryButton(
                text = if (draft.saveAttempted) posText(Res.string.pos_workflow_retry_private_save_of_same_id_and_by_en, Res.string.pos_workflow_retry_private_save_of_same_id_and_by_ar)
                else posText(Res.string.pos_w12_b4_upload_document_en, Res.string.pos_w12_b4_upload_document_ar),
                onClick = { onUploadDocument(runCatching { DomainId(draft.documentId.trim()) }.getOrNull()) },
                enabled = ready && documents.selectedFile != null,
                glyph = Glyph.UPLOAD,
            )
            if (!draft.saveAttempted) PosSecondaryButton(
                text = posText(Res.string.pos_w12_b4_save_only_en, Res.string.pos_w12_b4_save_only_ar),
                onClick = onSaveOnly,
                enabled = ready && documents.selectedFile != null,
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_cp_doc_clear_en, Res.string.pos_w17_cp_doc_clear_ar),
                onClick = { controller.discardPurchasingDocument(token) },
                enabled = ready,
            )
        }
        }
    }
}

@Composable
private fun PurchasingDocumentInfoButton(
    entries: List<PosTechnicalDetailEntry>,
    modifier: Modifier = Modifier,
) {
    PosInfoDetailsButton(
        title = posText(Res.string.pos_w18_sp_doc_details_title_en, Res.string.pos_w18_sp_doc_details_title_ar),
        subtitle = posText(Res.string.pos_w18_sp_doc_details_sub_en, Res.string.pos_w18_sp_doc_details_sub_ar),
        entries = entries,
        closeLabel = posText(Res.string.pos_w18_sp_close_en, Res.string.pos_w18_sp_close_ar),
        copyLabel = posText(Res.string.pos_w18_sp_copy_en, Res.string.pos_w18_sp_copy_ar),
        copiedLabel = posText(Res.string.pos_w18_sp_copied_en, Res.string.pos_w18_sp_copied_ar),
        modifier = modifier,
    )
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
        shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
        modifier = Modifier.fillMaxWidth())
}

@Composable
private fun DocumentaryPrivateSaveStatus(result: LocalPurchasingDocumentSourceResult, completion: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when (result) {
            is LocalPurchasingDocumentSourceResult.Saved -> {
                Notice(if (completion) posText(Res.string.pos_workflow_reviewed_completion_retry_saved_priv_en, Res.string.pos_workflow_reviewed_completion_retry_saved_priv_ar)
                else posText(Res.string.pos_workflow_the_original_source_is_saved_private_en, Res.string.pos_workflow_the_original_source_is_saved_private_ar))
            }
            is LocalPurchasingDocumentSourceResult.Unavailable -> {
                Notice(posText(Res.string.pos_workflow_private_saving_was_not_confirmed_ret_en, Res.string.pos_workflow_private_saving_was_not_confirmed_ret_ar), caution = true, code = "POS-PUR-001", screen = "purchasing.document.card")
                Text(localProblem(result.problem), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
}

@Composable
private fun DocumentaryTransferStatus(
    result: LocalPurchasingDocumentTransferResult,
    showCodeInline: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when (result) {
            is LocalPurchasingDocumentTransferResult.Captured -> {
                StatusPill(posText(Res.string.pos_workflow_captured_at_branch_documentary_only_en, Res.string.pos_workflow_captured_at_branch_documentary_only_ar))
            }
            is LocalPurchasingDocumentTransferResult.Rejected -> {
                StatusPill(posText(Res.string.pos_workflow_recorded_refusal_original_retained_en, Res.string.pos_workflow_recorded_refusal_original_retained_ar), caution = true)
                if (showCodeInline) {
                    Text(result.code, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
            is LocalPurchasingDocumentTransferResult.Unresolved -> {
                StatusPill(posText(Res.string.pos_workflow_transfer_unresolved_resume_same_sour_en, Res.string.pos_workflow_transfer_unresolved_resume_same_sour_ar), caution = true)
                Text(localProblem(result.problem), style = MaterialTheme.typography.bodySmall, color = Muted)
                Text(posText(Res.string.pos_workflow_no_missing_reply_is_treated_as_absen_en, Res.string.pos_workflow_no_missing_reply_is_treated_as_absen_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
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
    LocalPurchasingDocumentFileProblem.ALREADY_USED -> posText(
        com.ukkera.pos.app.resources.Res.string.pos_w18_file_op_failed_en,
        com.ukkera.pos.app.resources.Res.string.pos_w18_file_op_failed_ar,
    )
}
