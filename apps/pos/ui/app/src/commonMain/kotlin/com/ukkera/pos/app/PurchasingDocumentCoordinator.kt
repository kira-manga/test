package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posLocalText
import com.ukkera.pos.security.PurchasingEvidencePurposeV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Correlation ticket for an admitted [LocalWorkflowController] request. */
internal data class WorkflowRequestTicket(
    val activation: Long,
    val navigation: NavigationToken,
    val documentEpoch: Long? = null,
    val approvalEpoch: Long? = null,
)

/**
 * Cohesive internal delegate owned by [LocalWorkflowController] for private purchasing-document
 * drafting, OS file import/download, completion retry, and session-fenced media preview.
 */
internal class PurchasingDocumentCoordinator(
    private val runtime: UkkeraRuntime,
    private val session: BranchUiSession,
    private val gateway: LocalWorkflowGateway,
    private val mutableState: MutableStateFlow<LocalWorkspaceState>,
    private val isControllerCurrent: () -> Boolean,
    private val isTicketCurrent: (WorkflowRequestTicket) -> Boolean,
    private val acceptsEntry: (NavigationToken) -> Boolean,
    private val sameEntryBeforeGuard: (NavigationToken) -> Boolean,
    private val blocksDocumentaryActions: () -> Boolean,
    private val syncGuard: () -> Unit,
    private val runWork: (LocalWorkBusy, suspend (WorkflowRequestTicket) -> Unit) -> Unit,
    private val permissionFailure: (LocalServiceProblem) -> Unit,
    private val applyPending: (LocalPendingResult, String?) -> Unit,
    private val currentQuery: () -> LocalWorkflowQuery,
    private val applyPage: (LocalWorkflowQuery, LocalWorkflowPage) -> Unit,
    private val readUnavailable: (LocalServiceProblem) -> Unit,
    private val loadScopedMedia: suspend (String) -> ScopedMediaAsset?,
) {
    var epoch: Long = 0L
        private set
    private var documentInput: LocalPurchasingDocumentFileSelection.Selected? = null
    private var previewAsset: ScopedMediaAsset? = null
    private var previewThumbnail: DecodedScopedMediaThumbnail? = null

    fun documentaryCurrent(): Boolean =
        isControllerCurrent() &&
            session.lifecycle?.value == LocalSessionLifecycle.ACTIVE &&
            mutableState.value.workflow == LocalWorkflow.PURCHASING &&
            mutableState.value.purchasingQuery.section == LocalPurchasingSection.DOCUMENTS

    fun displayCurrent(token: NavigationToken): Boolean = documentaryCurrent() && acceptsEntry(token)

    fun filesBound(): Boolean = runtime.documentFiles.bound

    private fun acceptsDocumentary(token: NavigationToken, editing: Boolean = false): Boolean =
        documentaryCurrent() &&
            !blocksDocumentaryActions() &&
            (acceptsEntry(token) || editing && sameEntryBeforeGuard(token))

    fun ready(token: NavigationToken): Boolean = acceptsDocumentary(token)

    fun open(kind: LocalPurchasingDocumentKind, token: NavigationToken) {
        if (!acceptsDocumentary(token) || mutableState.value.purchasingDocuments.hasDraft) return
        mutableState.update {
            it.copy(
                purchasingDocuments = it.purchasingDocuments.copy(
                    draft = LocalPurchasingDocumentDraft(kind),
                    selectedFile = null,
                    inputIssue = null,
                    fileProblem = null,
                    importCancelled = false,
                    download = null,
                ),
            )
        }
        syncGuard()
    }

    fun edit(field: LocalPurchasingDocumentField, value: String, token: NavigationToken) {
        if (!acceptsDocumentary(token, editing = true) || value.length > field.maximumLength) return
        if (mutableState.value.purchasingDocuments.draft?.takeUnless { it.saveAttempted } == null) return
        mutableState.update { cur ->
            val currentDraft = cur.purchasingDocuments.draft?.takeUnless { it.saveAttempted } ?: return@update cur
            cur.copy(purchasingDocuments = cur.purchasingDocuments.copy(draft = currentDraft.edit(field, value), inputIssue = null))
        }
        syncGuard()
    }

    fun newId(token: NavigationToken) {
        if (!acceptsDocumentary(token) || mutableState.value.purchasingDocuments.draft?.documentId?.isEmpty() != true) return
        edit(LocalPurchasingDocumentField.DOCUMENT_ID, DomainId.random().value, token)
    }

    fun choosePurpose(purpose: PurchasingEvidencePurposeV1, token: NavigationToken) {
        if (!acceptsDocumentary(token, editing = true)) return
        if (mutableState.value.purchasingDocuments.draft?.takeUnless { it.saveAttempted } == null) return
        mutableState.update { cur ->
            val currentDraft = cur.purchasingDocuments.draft?.takeUnless { it.saveAttempted } ?: return@update cur
            cur.copy(purchasingDocuments = cur.purchasingDocuments.copy(draft = currentDraft.copy(purpose = purpose), inputIssue = null))
        }
        syncGuard()
    }

    fun importFile(token: NavigationToken) {
        if (!acceptsDocumentary(token) || mutableState.value.purchasingDocuments.draft?.saveAttempted != false) return
        mutableState.update {
            it.copy(purchasingDocuments = it.purchasingDocuments.copy(fileProblem = null, importCancelled = false))
        }
        runWork(LocalWorkBusy.DOCUMENT_IMPORT) { ticket ->
            val chosen = runtime.documentFiles.importOriginal { isTicketCurrent(ticket) && documentaryCurrent() }
            var adopted = false
            try {
                currentCoroutineContext().ensureActive()
                if (!isTicketCurrent(ticket) || !documentaryCurrent()) return@runWork
                when (chosen) {
                    is LocalPurchasingDocumentFileSelection.Selected -> {
                        val file = LocalPurchasingDocumentSelectedFile(chosen.originalFileName, chosen.media, chosen.byteCount)
                        documentInput?.destroy()
                        documentInput = chosen
                        adopted = true
                        mutableState.update {
                            it.copy(
                                purchasingDocuments = it.purchasingDocuments.copy(
                                    selectedFile = file,
                                    inputIssue = null,
                                    fileProblem = null,
                                    importCancelled = false,
                                ),
                            )
                        }
                    }
                    LocalPurchasingDocumentFileSelection.Cancelled -> mutableState.update {
                        it.copy(purchasingDocuments = it.purchasingDocuments.copy(importCancelled = true))
                    }
                    is LocalPurchasingDocumentFileSelection.Unavailable -> mutableState.update {
                        it.copy(purchasingDocuments = it.purchasingDocuments.copy(fileProblem = chosen.problem))
                    }
                }
            } finally {
                if (chosen is LocalPurchasingDocumentFileSelection.Selected && !adopted) chosen.destroy()
            }
        }
    }

    fun save(token: NavigationToken) {
        if (!acceptsDocumentary(token)) return
        val documents = mutableState.value.purchasingDocuments
        val draft = documents.draft ?: return
        val parsed = draft.capture(documents.selectedFile)
        if (parsed is LocalPurchasingDocumentCaptureInput.Invalid) {
            mutableState.update { it.copy(purchasingDocuments = it.purchasingDocuments.copy(inputIssue = parsed.issue)) }
            return
        }
        val capture = (parsed as LocalPurchasingDocumentCaptureInput.Valid).capture
        if (!draft.saveAttempted && (documents.sources as? LocalPurchasingDocumentSourcesResult.Available)?.sources
                ?.any { it.documentId == capture.documentId } == true
        ) {
            mutableState.update {
                it.copy(
                    purchasingDocuments = it.purchasingDocuments.copy(
                        inputIssue = LocalPurchasingDocumentInputIssue(
                            LocalPurchasingDocumentField.DOCUMENT_ID,
                            posLocalText(
                                Res.string.pos_workflow_this_id_already_has_a_saved_private_en,
                                Res.string.pos_workflow_this_id_already_has_a_saved_private_ar,
                            ),
                        ),
                    ),
                )
            }
            return
        }
        val original = documentInput ?: return
        val shouldAutoTransfer = draft.autoTransferAfterSave
        mutableState.update {
            it.copy(
                purchasingDocuments = it.purchasingDocuments.copy(
                    draft = (it.purchasingDocuments.draft ?: draft).copy(saveAttempted = true),
                    saveResult = null,
                    inputIssue = null,
                    workingDocumentId = capture.documentId,
                ),
            )
        }
        runWork(LocalWorkBusy.DOCUMENT_SAVE) { ticket ->
            val bytes = original.copyBytes()
            val result = try { gateway.savePurchasingDocument(capture, bytes) } finally { bytes.fill(0) }
            currentCoroutineContext().ensureActive()
            if (!isTicketCurrent(ticket) || !documentaryCurrent()) return@runWork
            val actual = when (result) {
                is LocalPurchasingDocumentSourceResult.Saved -> result.takeIf { it.documentId == capture.documentId }
                is LocalPurchasingDocumentSourceResult.Unavailable -> result.takeIf { it.documentId == capture.documentId }
            } ?: LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN, capture.documentId)
            if (actual is LocalPurchasingDocumentSourceResult.Saved) {
                documentInput?.destroy()
                documentInput = null
                mutableState.update {
                    it.copy(
                        purchasingDocuments = it.purchasingDocuments.copy(
                            draft = null,
                            selectedFile = null,
                            inputIssue = null,
                            fileProblem = null,
                            saveResult = actual,
                        ),
                    )
                }
                syncGuard()
            } else {
                mutableState.update { it.copy(purchasingDocuments = it.purchasingDocuments.copy(saveResult = actual)) }
                permissionFailure((actual as LocalPurchasingDocumentSourceResult.Unavailable).problem)
            }
            if (isTicketCurrent(ticket) && documentaryCurrent()) readSources(ticket)
            if (shouldAutoTransfer && actual is LocalPurchasingDocumentSourceResult.Saved &&
                isTicketCurrent(ticket) && documentaryCurrent()
            ) {
                val sourceListed = (mutableState.value.purchasingDocuments.sources as? LocalPurchasingDocumentSourcesResult.Available)
                    ?.sources?.any { it.documentId == capture.documentId } == true
                if (sourceListed) {
                    performTransfer(capture.documentId, ticket)
                }
            }
        }
    }

    /** Discards only current private input; any durable saved original and transfer remain intact. */
    fun discard(token: NavigationToken) {
        if (!acceptsDocumentary(token)) return
        documentInput?.destroy()
        documentInput = null
        mutableState.update {
            it.copy(
                purchasingDocuments = it.purchasingDocuments.copy(
                    draft = null,
                    selectedFile = null,
                    inputIssue = null,
                    fileProblem = null,
                    importCancelled = false,
                    completionRetry = null,
                ),
            )
        }
        syncGuard()
    }

    fun refreshSources(token: NavigationToken) {
        if (!acceptsDocumentary(token)) return
        runWork(LocalWorkBusy.DOCUMENT_SOURCES) { ticket -> readSources(ticket) }
    }

    suspend fun readSources(ticket: WorkflowRequestTicket) {
        val capturedEpoch = epoch
        val result = try {
            gateway.purchasingDocumentSources()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            com.ukkera.pos.diagnostics.PosDiag.warn("ui.purchasing", "readSources_failed", error = failure)
            LocalPurchasingDocumentSourcesResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
        }
        currentCoroutineContext().ensureActive()
        if (!isTicketCurrent(ticket) || !documentaryCurrent() || capturedEpoch != epoch) return
        val actual = if (result is LocalPurchasingDocumentSourcesResult.Available) {
            if (result.sources.size > LOCAL_PURCHASING_DOCUMENT_SOURCE_LIMIT ||
                result.sources.map { it.documentId }.distinct().size != result.sources.size || result.sources.any {
                    it.documentId == it.parentOriginalId || !validLocalPurchasingDocumentFileName(it.originalFileName) ||
                        it.originalByteLength !in 1..if (it.parentOriginalId == null) MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES else 256 * 1024
                }
            ) {
                LocalPurchasingDocumentSourcesResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
            } else {
                LocalPurchasingDocumentSourcesResult.Available(result.sources.toList())
            }
        } else {
            result
        }
        val loadedSuppliers = try {
            val refs = gateway.references(LocalReferenceQuery(LocalReferenceSource(LocalRecordKind.SUPPLIER)))
            (refs as? LocalReferenceResult.Available)?.page?.choices
                ?.filter { it.reference.kind == LocalRecordKind.SUPPLIER }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        currentCoroutineContext().ensureActive()
        if (!isTicketCurrent(ticket) || !documentaryCurrent() || capturedEpoch != epoch) return
        mutableState.update { cur ->
            val documents = cur.purchasingDocuments
            cur.copy(
                purchasingDocuments = documents.copy(
                    sources = actual,
                    suppliers = loadedSuppliers ?: documents.suppliers,
                    transfers = if (actual is LocalPurchasingDocumentSourcesResult.Available) {
                        documents.transfers.filterKeys { id -> actual.sources.any { it.documentId == id } }
                    } else {
                        documents.transfers
                    },
                    completionOriginalRefusals = if (actual is LocalPurchasingDocumentSourcesResult.Available) {
                        documents.completionOriginalRefusals.filterKeys { id -> actual.sources.any { it.documentId == id } }
                    } else {
                        documents.completionOriginalRefusals
                    },
                ),
            )
        }
        if (actual is LocalPurchasingDocumentSourcesResult.Unavailable) permissionFailure(actual.problem)
    }

    fun transfer(documentId: DomainId, token: NavigationToken) {
        if (!acceptsDocumentary(token) || mutableState.value.purchasingDocuments.hasDraft ||
            (mutableState.value.purchasingDocuments.sources as? LocalPurchasingDocumentSourcesResult.Available)?.sources
                ?.singleOrNull { it.documentId == documentId } == null
        ) return
        mutableState.update { cur ->
            cur.copy(
                purchasingDocuments = cur.purchasingDocuments.copy(
                    workingDocumentId = documentId,
                    completionSaveResult = cur.purchasingDocuments.completionSaveResult.takeUnless {
                        it is LocalPurchasingDocumentSourceResult.Saved && it.documentId == documentId
                    },
                ),
            )
        }
        runWork(LocalWorkBusy.DOCUMENT_TRANSFER) { ticket ->
            performTransfer(documentId, ticket)
        }
    }

    private suspend fun performTransfer(documentId: DomainId, ticket: WorkflowRequestTicket) {
        val result = try {
            gateway.transferPurchasingDocument(documentId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            com.ukkera.pos.diagnostics.PosDiag.warn("ui.purchasing", "transfer_failed", error = failure)
            LocalPurchasingDocumentTransferResult.Unresolved(documentId, null, LocalServiceProblem.UNAVAILABLE)
        }
        currentCoroutineContext().ensureActive()
        if (!isTicketCurrent(ticket) || !documentaryCurrent()) return
        val actual = when (result) {
            is LocalPurchasingDocumentTransferResult.Captured -> result.takeIf { it.documentId == documentId }
            is LocalPurchasingDocumentTransferResult.Rejected -> result.takeIf { it.documentId == documentId }
            is LocalPurchasingDocumentTransferResult.Unresolved -> result.takeIf { it.documentId == documentId }
        } ?: LocalPurchasingDocumentTransferResult.Unresolved(documentId, null, LocalServiceProblem.STORAGE_UNCERTAIN)
        mutableState.update {
            it.copy(purchasingDocuments = it.purchasingDocuments.copy(transfers = it.purchasingDocuments.transfers + (documentId to actual)))
        }
        if (actual is LocalPurchasingDocumentTransferResult.Unresolved) permissionFailure(actual.problem)
        if (!isTicketCurrent(ticket) || !documentaryCurrent()) return
        val pending = try {
            gateway.pending()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            com.ukkera.pos.diagnostics.PosDiag.warn("ui.purchasing", "transfer_failed", error = failure)
            LocalPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
        }
        currentCoroutineContext().ensureActive()
        if (!isTicketCurrent(ticket)) return
        applyPending(pending, null)
        if (!isTicketCurrent(ticket) || !documentaryCurrent()) return
        if (actual is LocalPurchasingDocumentTransferResult.Captured) {
            val query = currentQuery()
            val page = try {
                gateway.read(query)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("ui.purchasing", "transfer_failed", error = failure)
                LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            }
            currentCoroutineContext().ensureActive()
            if (!isTicketCurrent(ticket)) return
            when (page) {
                is LocalReadResult.Available -> applyPage(query, page.page)
                is LocalReadResult.Unavailable -> readUnavailable(page.problem)
            }
        }
        if (isTicketCurrent(ticket) && documentaryCurrent()) readSources(ticket)
    }

    fun reviewCompletion(documentId: DomainId, token: NavigationToken) {
        if (!acceptsDocumentary(token) || mutableState.value.purchasingDocuments.hasDraft) return
        val documents = mutableState.value.purchasingDocuments
        val source = (documents.sources as? LocalPurchasingDocumentSourcesResult.Available)?.sources
            ?.singleOrNull { it.documentId == documentId && it.parentOriginalId != null } ?: return
        val refusal = (documents.transfers[source.documentId] as? LocalPurchasingDocumentTransferResult.Rejected)
            ?.takeIf { it.code == "purchasing.document.stale_revision" } ?: return
        if (documents.completionSaveResult is LocalPurchasingDocumentSourceResult.Saved &&
            documents.completionSaveResult.documentId == documentId
        ) return
        mutableState.update { cur ->
            val currentDocuments = cur.purchasingDocuments
            cur.copy(
                purchasingDocuments = currentDocuments.copy(
                    completionRetry = LocalPurchasingDocumentCompletionRetryDraft(documentId, refusal.operationId),
                    completionSaveResult = null,
                    inputIssue = null,
                    download = null,
                    completionOriginalRefusals = currentDocuments.completionOriginalRefusals + (documentId to refusal.operationId),
                ),
            )
        }
        syncGuard()
    }

    fun editCompletionRevision(value: String, token: NavigationToken) {
        if (!acceptsDocumentary(token, editing = true) || value.length > 19) return
        if (mutableState.value.purchasingDocuments.completionRetry?.takeUnless { it.saveAttempted } == null) return
        mutableState.update { cur ->
            val currentRetry = cur.purchasingDocuments.completionRetry?.takeUnless { it.saveAttempted } ?: return@update cur
            cur.copy(purchasingDocuments = cur.purchasingDocuments.copy(completionRetry = currentRetry.copy(parentAttachmentsRevision = value), inputIssue = null))
        }
        syncGuard()
    }

    fun saveCompletionRetry(token: NavigationToken) {
        if (!acceptsDocumentary(token)) return
        val retry = mutableState.value.purchasingDocuments.completionRetry ?: return
        val revision = parsePurchasingDocumentPositiveRevision(retry.parentAttachmentsRevision)
        if (revision == null) {
            mutableState.update {
                it.copy(
                    purchasingDocuments = it.purchasingDocuments.copy(
                        inputIssue = LocalPurchasingDocumentInputIssue(
                            LocalPurchasingDocumentField.PARENT_ATTACHMENTS_REVISION,
                            posLocalText(
                                Res.string.pos_workflow_enter_the_reviewed_current_parent_at_en,
                                Res.string.pos_workflow_enter_the_reviewed_current_parent_at_ar,
                            ),
                        ),
                    ),
                )
            }
            return
        }
        mutableState.update {
            it.copy(
                purchasingDocuments = it.purchasingDocuments.copy(
                    completionRetry = (it.purchasingDocuments.completionRetry ?: retry).copy(saveAttempted = true),
                    completionSaveResult = null,
                    inputIssue = null,
                    workingDocumentId = retry.documentId,
                ),
            )
        }
        runWork(LocalWorkBusy.DOCUMENT_COMPLETION_RETRY) { ticket ->
            val result = gateway.retryPurchasingDocumentCompletion(retry.documentId, retry.refusedCompleteOperationId, revision)
            currentCoroutineContext().ensureActive()
            if (!isTicketCurrent(ticket) || !documentaryCurrent()) return@runWork
            val actual = when (result) {
                is LocalPurchasingDocumentSourceResult.Saved -> result.takeIf { it.documentId == retry.documentId }
                is LocalPurchasingDocumentSourceResult.Unavailable -> result.takeIf { it.documentId == retry.documentId }
            } ?: LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN, retry.documentId)
            mutableState.update { cur ->
                cur.copy(
                    purchasingDocuments = cur.purchasingDocuments.copy(
                        completionSaveResult = actual,
                        completionRetry = cur.purchasingDocuments.completionRetry.takeUnless { actual is LocalPurchasingDocumentSourceResult.Saved },
                    ),
                )
            }
            if (actual is LocalPurchasingDocumentSourceResult.Saved) syncGuard()
            if (actual is LocalPurchasingDocumentSourceResult.Unavailable) permissionFailure(actual.problem)
            if (isTicketCurrent(ticket) && documentaryCurrent()) readSources(ticket)
        }
    }

    /** Only actual current detail records supply primary/attachment download identities. */
    fun downloadTargets(token: NavigationToken): List<LocalRecord> {
        if (!displayCurrent(token)) return emptyList()
        val selected = mutableState.value.reference?.takeIf { it.kind == LocalRecordKind.PURCHASING_DOCUMENT } ?: return emptyList()
        val records = mutableState.value.page?.records ?: return emptyList()
        if (records.singleOrNull { it.reference == selected && it.selectable } == null) return emptyList()
        return records.filter {
            it.reference == selected ||
                (it.reference.kind == LocalRecordKind.PURCHASING_DOCUMENT_ATTACHMENT && it.reference.parentId == selected.id)
        }
    }

    fun download(documentId: DomainId, token: NavigationToken) {
        if (!acceptsDocumentary(token) || mutableState.value.purchasingDocuments.hasDraft ||
            downloadTargets(token).singleOrNull { it.reference.id == documentId } == null
        ) return
        val selected = mutableState.value.reference
        val page = mutableState.value.page
        mutableState.update { it.copy(purchasingDocuments = it.purchasingDocuments.copy(download = null, workingDocumentId = documentId)) }
        runWork(LocalWorkBusy.DOCUMENT_DOWNLOAD) { ticket ->
            val result = gateway.downloadPurchasingDocument(documentId, runtime.documentFiles) {
                isTicketCurrent(ticket) && documentaryCurrent() && mutableState.value.reference == selected && mutableState.value.page === page
            }
            currentCoroutineContext().ensureActive()
            if (!isTicketCurrent(ticket) || !documentaryCurrent()) return@runWork
            val actual = when (result) {
                is LocalPurchasingDocumentDownloadResult.Saved -> result.takeIf { it.documentId == documentId }
                is LocalPurchasingDocumentDownloadResult.Cancelled -> result.takeIf { it.documentId == documentId }
                is LocalPurchasingDocumentDownloadResult.Unavailable -> result.takeIf { it.documentId == documentId }
            } ?: LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.UNAVAILABLE)
            mutableState.update { it.copy(purchasingDocuments = it.purchasingDocuments.copy(download = actual)) }
            if (actual is LocalPurchasingDocumentDownloadResult.Unavailable) permissionFailure(actual.problem)
        }
    }

    /** Loads a captured purchasing document into the session-fenced media cache for in-view preview (#40, #199). */
    fun previewMedia(documentId: DomainId, token: NavigationToken) {
        if (!acceptsDocumentary(token) || mutableState.value.purchasingDocuments.hasDraft ||
            downloadTargets(token).singleOrNull { it.reference.id == documentId } == null
        ) return
        val selected = mutableState.value.reference
        val page = mutableState.value.page
        previewAsset?.wipe()
        previewAsset = null
        previewThumbnail = null
        mutableState.update {
            it.copy(purchasingDocuments = it.purchasingDocuments.copy(mediaPreview = null, workingDocumentId = documentId))
        }
        runWork(LocalWorkBusy.DOCUMENT_MEDIA_PREVIEW) { ticket ->
            val mediaKey = purchasingDocumentMediaKey(documentId)
            val wasCached = runtime.peekScopedMedia(mediaKey)?.let { it.wipe(); true } ?: false
            val asset = loadScopedMedia(mediaKey)
            var adopted = false
            try {
                currentCoroutineContext().ensureActive()
                if (!isTicketCurrent(ticket) || !documentaryCurrent() || mutableState.value.reference != selected || mutableState.value.page !== page) {
                    return@runWork
                }
                if (asset == null) {
                    mutableState.update {
                        it.copy(
                            purchasingDocuments = it.purchasingDocuments.copy(
                                mediaPreview = LocalPurchasingDocumentMediaPreviewResult.Unavailable(documentId),
                            ),
                        )
                    }
                } else {
                    val thumbnail = if (asset.mimeType.startsWith("image/", ignoreCase = true)) {
                        asset.decodedThumbnail ?: withContext(Dispatchers.Default) {
                            decodeBoundedScopedMediaThumbnail(asset.bytes, asset.mimeType)
                        }
                    } else {
                        null
                    }
                    currentCoroutineContext().ensureActive()
                    if (!isTicketCurrent(ticket) || !documentaryCurrent() || mutableState.value.reference != selected || mutableState.value.page !== page) {
                        return@runWork
                    }
                    if (asset.mimeType.startsWith("image/", ignoreCase = true) && thumbnail == null) {
                        previewThumbnail = null
                        mutableState.update {
                            it.copy(
                                purchasingDocuments = it.purchasingDocuments.copy(
                                    mediaPreview = LocalPurchasingDocumentMediaPreviewResult.Unavailable(documentId),
                                ),
                            )
                        }
                        return@runWork
                    }
                    previewAsset?.wipe()
                    previewAsset = asset
                    adopted = true
                    previewThumbnail = thumbnail
                    mutableState.update {
                        it.copy(
                            purchasingDocuments = it.purchasingDocuments.copy(
                                mediaPreview = LocalPurchasingDocumentMediaPreviewResult.Loaded(
                                    documentId = documentId,
                                    mimeType = asset.mimeType,
                                    byteCount = asset.bytes.size,
                                    cacheHit = wasCached,
                                    thumbnailWidthPx = thumbnail?.thumbnailWidthPx,
                                    thumbnailHeightPx = thumbnail?.thumbnailHeightPx,
                                ),
                            ),
                        )
                    }
                }
            } finally {
                if (!adopted) asset?.wipe()
            }
        }
    }

    fun clearPreview(token: NavigationToken) {
        if (!displayCurrent(token)) return
        previewAsset?.wipe()
        previewAsset = null
        previewThumbnail = null
        mutableState.update { it.copy(purchasingDocuments = it.purchasingDocuments.copy(mediaPreview = null)) }
    }

    fun activePreviewBytes(documentId: DomainId, token: NavigationToken): ByteArray? {
        if (!displayCurrent(token)) return null
        val asset = previewAsset ?: return null
        if (asset.mediaKey != purchasingDocumentMediaKey(documentId)) return null
        return asset.bytes.copyOf()
    }

    fun activePreviewThumbnail(documentId: DomainId, token: NavigationToken): DecodedScopedMediaThumbnail? {
        if (!displayCurrent(token)) return null
        val asset = previewAsset ?: return null
        if (asset.mediaKey != purchasingDocumentMediaKey(documentId)) return null
        return previewThumbnail
    }

    fun clearAll() {
        epoch++
        documentInput?.destroy()
        documentInput = null
        previewAsset?.wipe()
        previewAsset = null
        previewThumbnail = null
        mutableState.update { it.copy(purchasingDocuments = LocalPurchasingDocumentPresentation()) }
        syncGuard()
    }

    fun workFailed(kind: LocalWorkBusy, cancelled: Boolean = false) {
        mutableState.update { cur ->
            val documents = cur.purchasingDocuments
            val id = documents.workingDocumentId
            val changed = when (kind) {
                LocalWorkBusy.DOCUMENT_IMPORT -> if (cancelled) documents.copy(importCancelled = true)
                else documents.copy(fileProblem = LocalPurchasingDocumentFileProblem.IO_FAILED)
                LocalWorkBusy.DOCUMENT_SAVE -> if (id == null || documents.saveResult is LocalPurchasingDocumentSourceResult.Saved) documents
                else documents.copy(saveResult = LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN, id))
                LocalWorkBusy.DOCUMENT_COMPLETION_RETRY -> if (id == null) documents
                else documents.copy(completionSaveResult = LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN, id))
                LocalWorkBusy.DOCUMENT_SOURCES -> documents.copy(sources = LocalPurchasingDocumentSourcesResult.Unavailable(LocalServiceProblem.UNAVAILABLE))
                LocalWorkBusy.DOCUMENT_TRANSFER -> if (id == null || documents.transfers[id] is LocalPurchasingDocumentTransferResult.Captured ||
                    (documents.transfers[id] is LocalPurchasingDocumentTransferResult.Rejected && id !in documents.completionOriginalRefusals)
                ) documents else documents.copy(
                    transfers = documents.transfers + (id to LocalPurchasingDocumentTransferResult.Unresolved(id, null, LocalServiceProblem.STORAGE_UNCERTAIN)),
                )
                LocalWorkBusy.DOCUMENT_DOWNLOAD -> if (id == null) documents
                else documents.copy(download = LocalPurchasingDocumentDownloadResult.Unavailable(id, LocalServiceProblem.UNAVAILABLE))
                LocalWorkBusy.DOCUMENT_MEDIA_PREVIEW -> if (id == null) documents
                else documents.copy(mediaPreview = LocalPurchasingDocumentMediaPreviewResult.Unavailable(id))
                else -> documents
            }
            cur.copy(purchasingDocuments = changed)
        }
    }
}
