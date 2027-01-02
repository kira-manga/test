package com.ukkera.pos.app

import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import com.ukkera.pos.security.PurchasingEvidencePurposeV1
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.posResolvedText
import kotlin.text.CharacterCodingException

internal enum class LocalPurchasingDocumentKind { PRIMARY, CORRECTION, ATTACHMENT }

internal enum class LocalPurchasingDocumentField(val maximumLength: Int) {
    DOCUMENT_ID(36), SUPPLIER_ID(36), SUPPLIER_REVISION(19), SUPPLIER_REFERENCE(192),
    DOCUMENT_DATE(32), PARENT_ORIGINAL_ID(36), PARENT_ATTACHMENTS_REVISION(19),
    CORRECTION_OF(36), CORRECTION_REASON(256), ORIGINAL_FILE(0), AUTO_TRANSFER_AFTER_SAVE(5),
}

/** Metadata only. The selected original byte buffer remains owned by the entry controller. */
internal data class LocalPurchasingDocumentDraft(
    val kind: LocalPurchasingDocumentKind,
    val documentId: String = "",
    val supplierId: String = "",
    val supplierRevision: String = "",
    val supplierReferenceOriginal: String = "",
    val documentDate: String = "",
    val purpose: PurchasingEvidencePurposeV1? = null,
    val parentOriginalId: String = "",
    val parentAttachmentsRevision: String = "",
    val correctionOf: String = "",
    val correctionReason: String = "",
    /** After a save attempt, retries use these same entered values and chosen original. */
    val saveAttempted: Boolean = false,
    /** Coordinator-owned flag for 1-click Upload (save -> transfer); defaults to false for save-only. */
    val autoTransferAfterSave: Boolean = false,
) {
    fun edit(field: LocalPurchasingDocumentField, value: String): LocalPurchasingDocumentDraft = when (field) {
        LocalPurchasingDocumentField.DOCUMENT_ID -> copy(documentId = value)
        LocalPurchasingDocumentField.SUPPLIER_ID -> copy(supplierId = value)
        LocalPurchasingDocumentField.SUPPLIER_REVISION -> copy(supplierRevision = value)
        LocalPurchasingDocumentField.SUPPLIER_REFERENCE -> copy(supplierReferenceOriginal = value)
        LocalPurchasingDocumentField.DOCUMENT_DATE -> copy(documentDate = value)
        LocalPurchasingDocumentField.PARENT_ORIGINAL_ID -> copy(parentOriginalId = value)
        LocalPurchasingDocumentField.PARENT_ATTACHMENTS_REVISION -> copy(parentAttachmentsRevision = value)
        LocalPurchasingDocumentField.CORRECTION_OF -> copy(correctionOf = value)
        LocalPurchasingDocumentField.CORRECTION_REASON -> copy(correctionReason = value)
        LocalPurchasingDocumentField.ORIGINAL_FILE -> this
        LocalPurchasingDocumentField.AUTO_TRANSFER_AFTER_SAVE -> copy(autoTransferAfterSave = value == "true")
    }

    override fun toString(): String = "LocalPurchasingDocumentDraft([REDACTED])"
}

internal data class LocalPurchasingDocumentSelectedFile(
    val originalFileName: String,
    val media: PurchasingEvidenceMediaV1,
    val byteCount: Int,
) {
    override fun toString(): String = "LocalPurchasingDocumentSelectedFile([REDACTED])"
}

internal data class LocalPurchasingDocumentInputIssue(
    val field: LocalPurchasingDocumentField?,
    val message: LocalText,
)

internal data class LocalPurchasingDocumentCompletionRetryDraft(
    val documentId: DomainId,
    val refusedCompleteOperationId: OperationId,
    val parentAttachmentsRevision: String = "",
    val saveAttempted: Boolean = false,
) {
    override fun toString(): String = "LocalPurchasingDocumentCompletionRetryDraft([REDACTED])"
}

/** Session-scoped media preview display metadata; raw bytes live only in the fenced cache/asset and wipe on exit. */
internal sealed interface LocalPurchasingDocumentMediaPreviewResult {
    data class Loaded(
        val documentId: DomainId,
        val mimeType: String,
        val byteCount: Int,
        val cacheHit: Boolean,
        val thumbnailWidthPx: Int? = null,
        val thumbnailHeightPx: Int? = null,
    ) : LocalPurchasingDocumentMediaPreviewResult

    data class Unavailable(val documentId: DomainId) : LocalPurchasingDocumentMediaPreviewResult
}

/** Entry-private presentation, never included in an attachment continuation. */
internal data class LocalPurchasingDocumentPresentation(
    val draft: LocalPurchasingDocumentDraft? = null,
    val selectedFile: LocalPurchasingDocumentSelectedFile? = null,
    val inputIssue: LocalPurchasingDocumentInputIssue? = null,
    val fileProblem: LocalPurchasingDocumentFileProblem? = null,
    val importCancelled: Boolean = false,
    val sources: LocalPurchasingDocumentSourcesResult? = null,
    val saveResult: LocalPurchasingDocumentSourceResult? = null,
    val transfers: Map<DomainId, LocalPurchasingDocumentTransferResult> = emptyMap(),
    val download: LocalPurchasingDocumentDownloadResult? = null,
    val mediaPreview: LocalPurchasingDocumentMediaPreviewResult? = null,
    val workingDocumentId: DomainId? = null,
    val completionRetry: LocalPurchasingDocumentCompletionRetryDraft? = null,
    val completionSaveResult: LocalPurchasingDocumentSourceResult? = null,
    val completionOriginalRefusals: Map<DomainId, OperationId> = emptyMap(),
    val suppliers: List<LocalReferenceChoice> = emptyList(),
) {
    val hasDraft: Boolean get() = draft != null || completionRetry != null
}

internal const val LOCAL_PURCHASING_DOCUMENT_SOURCE_LIMIT: Int = 4
private const val MAX_LOCAL_DOCUMENT_ATTACHMENT_BYTES: Int = 256 * 1024

/** Refuses invalid entered metadata without trimming, normalizing, truncating or inventing it. */
internal fun LocalPurchasingDocumentDraft.capture(file: LocalPurchasingDocumentSelectedFile?): LocalPurchasingDocumentCaptureInput {
    fun invalid(field: LocalPurchasingDocumentField?, english: String, arabic: String) =
        LocalPurchasingDocumentCaptureInput.Invalid(LocalPurchasingDocumentInputIssue(field, LocalText(english, arabic)))
    fun identifier(value: String): DomainId? = try { DomainId(value) } catch (_: IllegalArgumentException) { null }

    val id = identifier(documentId) ?: return invalid(LocalPurchasingDocumentField.DOCUMENT_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_enter_an_exact_lowercase_uuid_for_th_en, Res.string.pos_workflow_enter_an_exact_lowercase_uuid_for_th_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_enter_an_exact_lowercase_uuid_for_th_en, Res.string.pos_workflow_enter_an_exact_lowercase_uuid_for_th_ar))
    val supplier = identifier(supplierId) ?: return invalid(LocalPurchasingDocumentField.SUPPLIER_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_enter_the_exact_supplier_id_en, Res.string.pos_workflow_enter_the_exact_supplier_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_enter_the_exact_supplier_id_en, Res.string.pos_workflow_enter_the_exact_supplier_id_ar))
    val supplierVersion = parsePurchasingDocumentPositiveRevision(supplierRevision) ?: return invalid(LocalPurchasingDocumentField.SUPPLIER_REVISION, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_enter_the_current_supplier_revision_en, Res.string.pos_workflow_enter_the_current_supplier_revision_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_enter_the_current_supplier_revision_en, Res.string.pos_workflow_enter_the_current_supplier_revision_ar))
    if (!validDocumentaryText(supplierReferenceOriginal, 192)) return invalid(LocalPurchasingDocumentField.SUPPLIER_REFERENCE, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_enter_the_original_supplier_referenc_en, Res.string.pos_workflow_enter_the_original_supplier_referenc_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_enter_the_original_supplier_referenc_en, Res.string.pos_workflow_enter_the_original_supplier_referenc_ar))
    val date = if (documentDate.isEmpty()) null else try { BusinessDate.parseCanonical(documentDate) }
    catch (_: IllegalArgumentException) { return invalid(LocalPurchasingDocumentField.DOCUMENT_DATE, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_use_the_exact_document_date_in_yyyy_en, Res.string.pos_workflow_use_the_exact_document_date_in_yyyy_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_use_the_exact_document_date_in_yyyy_en, Res.string.pos_workflow_use_the_exact_document_date_in_yyyy_ar)) }
    val evidencePurpose = purpose ?: return invalid(null, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_choose_the_document_s_declared_purpo_en, Res.string.pos_workflow_choose_the_document_s_declared_purpo_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_choose_the_document_s_declared_purpo_en, Res.string.pos_workflow_choose_the_document_s_declared_purpo_ar))
    val original = file ?: return invalid(LocalPurchasingDocumentField.ORIGINAL_FILE, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_choose_the_complete_original_jpeg_pn_en, Res.string.pos_workflow_choose_the_complete_original_jpeg_pn_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_choose_the_complete_original_jpeg_pn_en, Res.string.pos_workflow_choose_the_complete_original_jpeg_pn_ar))
    val byteLimit = if (kind == LocalPurchasingDocumentKind.ATTACHMENT) MAX_LOCAL_DOCUMENT_ATTACHMENT_BYTES
        else MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES
    if (original.byteCount !in 1..byteLimit) return invalid(
        LocalPurchasingDocumentField.ORIGINAL_FILE,
        if (kind == LocalPurchasingDocumentKind.ATTACHMENT) {
            posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_attachment_size_exceeded_256kb_en, Res.string.pos_workflow_attachment_size_exceeded_256kb_ar)
        } else {
            posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_document_size_exceeded_512kb_en, Res.string.pos_workflow_document_size_exceeded_512kb_ar)
        },
        if (kind == LocalPurchasingDocumentKind.ATTACHMENT) {
            posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_attachment_size_exceeded_256kb_en, Res.string.pos_workflow_attachment_size_exceeded_256kb_ar)
        } else {
            posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_document_size_exceeded_512kb_en, Res.string.pos_workflow_document_size_exceeded_512kb_ar)
        },
    )
    if (!validLocalPurchasingDocumentFileName(original.originalFileName)) return invalid(LocalPurchasingDocumentField.ORIGINAL_FILE, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_the_original_filename_is_unavailable_f3562e_en, Res.string.pos_workflow_the_original_filename_is_unavailable_f3562e_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_the_original_filename_is_unavailable_f3562e_en, Res.string.pos_workflow_the_original_filename_is_unavailable_f3562e_ar))

    val parent = if (kind == LocalPurchasingDocumentKind.ATTACHMENT) identifier(parentOriginalId)
        ?: return invalid(LocalPurchasingDocumentField.PARENT_ORIGINAL_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_enter_the_exact_captured_parent_orig_en, Res.string.pos_workflow_enter_the_exact_captured_parent_orig_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_enter_the_exact_captured_parent_orig_en, Res.string.pos_workflow_enter_the_exact_captured_parent_orig_ar)) else null
    val parentRevision = if (kind == LocalPurchasingDocumentKind.ATTACHMENT) parsePurchasingDocumentPositiveRevision(parentAttachmentsRevision)
        ?: return invalid(LocalPurchasingDocumentField.PARENT_ATTACHMENTS_REVISION, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_enter_the_parent_s_current_attachmen_23ac79_en, Res.string.pos_workflow_enter_the_parent_s_current_attachmen_23ac79_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_enter_the_parent_s_current_attachmen_23ac79_en, Res.string.pos_workflow_enter_the_parent_s_current_attachmen_23ac79_ar)) else null
    val corrected = if (kind == LocalPurchasingDocumentKind.CORRECTION) identifier(correctionOf)
        ?: return invalid(LocalPurchasingDocumentField.CORRECTION_OF, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_enter_the_exact_original_id_this_new_en, Res.string.pos_workflow_enter_the_exact_original_id_this_new_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_enter_the_exact_original_id_this_new_en, Res.string.pos_workflow_enter_the_exact_original_id_this_new_ar)) else null
    if (parent == id || corrected == id) return invalid(LocalPurchasingDocumentField.DOCUMENT_ID, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_use_a_distinct_new_document_id_the_p_en, Res.string.pos_workflow_use_a_distinct_new_document_id_the_p_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_use_a_distinct_new_document_id_the_p_en, Res.string.pos_workflow_use_a_distinct_new_document_id_the_p_ar))
    val reason = if (kind == LocalPurchasingDocumentKind.CORRECTION) correctionReason else null
    if (reason != null && !validDocumentaryText(reason, 256)) return invalid(LocalPurchasingDocumentField.CORRECTION_REASON, posResolvedText(AppLanguage.ENGLISH, Res.string.pos_workflow_enter_a_correction_reason_from_1_to_en, Res.string.pos_workflow_enter_a_correction_reason_from_1_to_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_workflow_enter_a_correction_reason_from_1_to_en, Res.string.pos_workflow_enter_a_correction_reason_from_1_to_ar))
    return LocalPurchasingDocumentCaptureInput.Valid(LocalPurchasingDocumentCapture(id, supplier, supplierVersion,
        supplierReferenceOriginal, date, evidencePurpose, original.media, original.originalFileName,
        parent, parentRevision, corrected, reason))
}

internal sealed interface LocalPurchasingDocumentCaptureInput {
    data class Valid(val capture: LocalPurchasingDocumentCapture) : LocalPurchasingDocumentCaptureInput
    data class Invalid(val issue: LocalPurchasingDocumentInputIssue) : LocalPurchasingDocumentCaptureInput
}

internal fun parsePurchasingDocumentPositiveRevision(value: String): Revision? {
    val normalized = normalizeLocalDigits(value)
    return normalized.toLongOrNull()?.takeIf { it >= 1 && it.toString() == normalized }?.let(::Revision)
}

internal fun validDocumentaryText(value: String, maximum: Int): Boolean {
    if (value.length !in 1..maximum || value.isBlank() || value.any { it.code < 0x20 || it.code == 0x7f }) return false
    return try { value.encodeToByteArray(throwOnInvalidSequence = true).fill(0); true }
    catch (_: CharacterCodingException) { false }
    catch (_: IllegalArgumentException) { false }
}
