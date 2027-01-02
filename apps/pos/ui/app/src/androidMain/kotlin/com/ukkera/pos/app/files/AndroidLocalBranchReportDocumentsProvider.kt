package com.ukkera.pos.app.files

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import com.ukkera.pos.app.LocalBranchReportFilePhase
import com.ukkera.pos.app.LocalBranchReportFileReceipt
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posCombinedBilingual
import com.ukkera.pos.types.DomainId
import java.io.FileNotFoundException

/**
 * Read-only OS access to ALREADY published files, never the receipt store/private spool. System
 * DocumentsUI/user-granted URI access is declared in the manifest; this provider never launches
 * an intent, uploads, grants a URI itself, or treats metadata lookup as permission to publish.
 * Once explicitly exported, local files do not become unreadable on a POS role/session change.
 */
open class AndroidLocalBranchReportDocumentsProvider : DocumentsProvider() {
    protected open val storage: AndroidLocalBranchReportStorageV1 = AndroidLocalBranchReportStorageV1.LIVE
    protected open val rootId: String = "ukkera-local-published-reports-v1"
    protected open val title: String get() = posCombinedBilingual(Res.string.pos_reports_provider_live_title_en, Res.string.pos_reports_provider_live_title_ar)
    protected open val summary: String get() = posCombinedBilingual(Res.string.pos_reports_provider_live_summary_en, Res.string.pos_reports_provider_live_summary_ar)
    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection ?: ROOT_COLUMNS).apply {
        addRow(columnNames.map { column -> when (column) {
            DocumentsContract.Root.COLUMN_ROOT_ID -> rootId
            DocumentsContract.Root.COLUMN_DOCUMENT_ID -> rootId
            DocumentsContract.Root.COLUMN_TITLE -> title
            DocumentsContract.Root.COLUMN_SUMMARY -> summary
            DocumentsContract.Root.COLUMN_FLAGS -> DocumentsContract.Root.FLAG_LOCAL_ONLY
            DocumentsContract.Root.COLUMN_MIME_TYPES -> "text/csv"
            else -> null
        } }.toTypedArray<Any?>())
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor = MatrixCursor(projection ?: DOCUMENT_COLUMNS).apply {
        if (documentId == rootId) addDocument(null)
        else access { disk -> addDocument(requiredPublished(disk, documentId)) }
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        if (parentDocumentId != rootId) throw FileNotFoundException()
        return MatrixCursor(projection ?: DOCUMENT_COLUMNS).apply {
            access { disk ->
                disk.receipts().filter { it.phase == LocalBranchReportFilePhase.PUBLISHED }.sortedBy { it.exportId.value }.forEach { receipt ->
                    if (isPublishedEntryPresent(disk, receipt)) addDocument(receipt)
                }
            }
        }
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r" || documentId == rootId) throw FileNotFoundException()
        signal?.throwIfCanceled()
        var owned: ParcelFileDescriptor? = null
        try {
            // Retain ownership even if access's post-block custody check fails after open.
            val descriptor = access { disk ->
                disk.openPublished(requiredPublished(disk, documentId)).also { owned = it }
            }
            signal?.throwIfCanceled()
            owned = null
            return descriptor
        } finally { owned?.close() }
    }

    /**
     * Lightweight O(1) lstat + inode-identity check for directory listings so scrolling DocumentsUI
     * never re-reads, re-hashes, or fsyncs every published CSV. Full content + SHA-256 verification
     * remains enforced in [queryDocument] and [openDocument] via [requiredPublished].
     */
    private fun isPublishedEntryPresent(disk: AndroidReportReceiptDisk, receipt: LocalBranchReportFileReceipt): Boolean {
        if (receipt.phase != LocalBranchReportFilePhase.PUBLISHED) return false
        val expectedIdentity = receipt.spoolIdentity ?: return false
        if (receipt.source == null) return false
        return try {
            val path = disk.published(receipt.fileName)
            disk.exists(path) && disk.identity(path) == expectedIdentity
        } catch (_: Exception) {
            false
        }
    }

    private fun requiredPublished(disk: AndroidReportReceiptDisk, documentId: String): LocalBranchReportFileReceipt {
        val id = try { DomainId(documentId) } catch (_: IllegalArgumentException) { throw FileNotFoundException() }
        val receipt = disk.receipt(id)
        if (receipt.phase != LocalBranchReportFilePhase.PUBLISHED || !disk.verifyPublished(receipt)) throw FileNotFoundException()
        return receipt
    }

    private fun MatrixCursor.addDocument(receipt: LocalBranchReportFileReceipt?) {
        addRow(columnNames.map { column -> when (column) {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID -> receipt?.exportId?.value ?: rootId
            DocumentsContract.Document.COLUMN_DISPLAY_NAME -> receipt?.fileName ?: title
            DocumentsContract.Document.COLUMN_MIME_TYPE -> if (receipt == null) DocumentsContract.Document.MIME_TYPE_DIR else "text/csv"
            DocumentsContract.Document.COLUMN_SIZE -> receipt?.source?.byteCount
            DocumentsContract.Document.COLUMN_FLAGS -> 0 // no write/create/delete/rename/thumbnail/search promises
            else -> null
        } }.toTypedArray<Any?>())
    }

    private fun <T> access(block: (AndroidReportReceiptDisk) -> T): T = try {
        AndroidReportFileStorage.access(checkNotNull(context).applicationContext,
            storage, block)
    } catch (_: Exception) { throw FileNotFoundException("Local report file unavailable") }

    private companion object {
        val ROOT_COLUMNS = arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID, DocumentsContract.Root.COLUMN_DOCUMENT_ID,
            DocumentsContract.Root.COLUMN_TITLE, DocumentsContract.Root.COLUMN_SUMMARY, DocumentsContract.Root.COLUMN_FLAGS,
            DocumentsContract.Root.COLUMN_MIME_TYPES)
        val DOCUMENT_COLUMNS = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_FLAGS, DocumentsContract.Document.COLUMN_SIZE)
    }
}

/** Separate authority and root: training exports cannot be enumerated through the LIVE provider. */
class AndroidTrainingBranchReportDocumentsProvider : AndroidLocalBranchReportDocumentsProvider() {
    override val storage: AndroidLocalBranchReportStorageV1 = AndroidLocalBranchReportStorageV1.TRAINING
    override val rootId: String = "ukkera-training-published-reports-v1"
    override val title: String get() = posCombinedBilingual(Res.string.pos_reports_provider_training_title_en, Res.string.pos_reports_provider_training_title_ar)
    override val summary: String get() = posCombinedBilingual(Res.string.pos_reports_provider_training_summary_en, Res.string.pos_reports_provider_training_summary_ar)
}
