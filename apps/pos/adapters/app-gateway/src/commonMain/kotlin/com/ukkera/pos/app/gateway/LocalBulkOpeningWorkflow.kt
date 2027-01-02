package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*

internal val bulkOpeningActions: Set<LocalAction> = setOf(
    LocalAction.OPENING_BULK_PLAN,
    LocalAction.OPENING_BULK_RECORD_CHUNK,
)

internal fun bulkOpeningAction(request: LocalBulkOpeningRequestV1): LocalAction = when (request) {
    is LocalBulkOpeningRequestV1.PlanBatch -> LocalAction.OPENING_BULK_PLAN
    is LocalBulkOpeningRequestV1.RecordChunkCommitted -> LocalAction.OPENING_BULK_RECORD_CHUNK
}

internal suspend fun bulkOpeningBatchesForBasis(
    access: GatewayAccess,
    basisId: DomainId,
): List<LocalBulkOpeningBatchV1> {
    if (!access.installed.has(LocalBulkOpeningCodec.QUERY)) return emptyList()
    if (!access.hasHint(Permission(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM)) ||
        !access.hasHint(Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM))
    ) return emptyList()
    val includeCosts = access.hasHint(Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM))
    val reply = access.read(
        LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(basisId = basisId, limit = 10, includeCosts = includeCosts)),
    )
    return LocalBulkOpeningCodec.decodePage(reply.payload).items
}

internal suspend fun bulkOpeningBatchWorkflow(
    access: GatewayAccess,
    query: LocalWorkflowQuery,
    batchId: DomainId,
): LocalWorkflowPage {
    if (!access.installed.has(LocalBulkOpeningCodec.QUERY)) unavailable()
    val includeCosts = access.hasHint(Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM))
    val reply = access.read(
        LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = batchId, includeCosts = includeCosts)),
    )
    val page = LocalBulkOpeningCodec.decodePage(reply.payload)
    val batch = page.items.singleOrNull() ?: return LocalWorkflowPage(
        query.workflow,
        emptyList(),
        emptyList(),
        text(
            "No persisted bulk opening batch exists for that exact ID at this read cut.",
            "لا توجد دفعة افتتاحي مجمّعة محفوظة لهذا المعرف المحدد في هذه المراجعة.",
        ),
    )

    val nextChunk = batch.nextChunkOrNull()
    val nextReceiptAlreadyCommitted =
        batch.status == LocalBulkOpeningBatchStatusV1.IN_PROGRESS &&
            nextChunk != null &&
            page.nextChunkReceiptCommitted

    val forms = buildList {
        if (batch.status == LocalBulkOpeningBatchStatusV1.IN_PROGRESS && nextChunk != null && includeCosts) {
            if (!nextReceiptAlreadyCommitted &&
                access.installed.has(LocalStockRelationalProfileV2.COMMAND) &&
                access.allow(LocalAction.OPENING_BULK_COMMIT_NEXT_CHUNK, nextChunk.chunkReceiptId)
            ) {
                add(bulkOpeningCommitChunkForm(batch, nextChunk))
            } else if (nextReceiptAlreadyCommitted &&
                access.installed.has(LocalBulkOpeningCodec.COMMAND) &&
                access.allow(LocalAction.OPENING_BULK_RECORD_CHUNK, batch.batchId)
            ) {
                add(bulkOpeningRecordChunkForm(batch, nextChunk))
            }
        }
    }

    val records = buildList {
        add(bulkOpeningBatchRecord(batch, selectable = false))
        for (chunk in batch.chunks) {
            val committed = batch.committedChunks.firstOrNull { it.chunkIndex == chunk.chunkIndex }
            add(bulkOpeningChunkRecord(batch.batchId, chunk, committed))
        }
    }
    val statusGuidance = when {
        batch.status == LocalBulkOpeningBatchStatusV1.COMPLETED -> text(
            "Resumable bulk opening batch is COMPLETED (${batch.committedChunks.size}/${batch.chunks.size} chunks committed). Every planned slice and owned value is saved and posted.",
            "اكتملت دفعة الافتتاحي المجمّعة القابلة للاستئناف (${batch.committedChunks.size}/${batch.chunks.size} دفعات فرعية مرحلة). تم ترحيل جميع الأجزاء والقيم المملوكة بديمومة.",
        )
        nextReceiptAlreadyCommitted && nextChunk != null -> text(
            "Chunk ${nextChunk.chunkIndex} receipt (${nextChunk.chunkReceiptId.value}) is already committed in SQLite. Confirm the checkpoint now to advance directly to chunk ${nextChunk.chunkIndex + 1} without duplicating stock.",
            "تم ترحيل إيصال الدفعة الفرعية ${nextChunk.chunkIndex} (${nextChunk.chunkReceiptId.value}) بالفعل في سجلات الفرع. أكّد نقطة الاستئناف الآن للانتقال دون تكرار المخزون.",
        )
        nextChunk != null -> text(
            "Resumable bulk opening batch is IN_PROGRESS (${batch.committedChunks.size}/${batch.chunks.size} chunks committed). Submit chunk ${nextChunk.chunkIndex} (${nextChunk.slices.size} slices) next, then confirm its checkpoint.",
            "دفعة الافتتاحي المجمّعة قيد التنفيذ (${batch.committedChunks.size}/${batch.chunks.size} دفعات فرعية مرحلة). رحّل الدفعة الفرعية ${nextChunk.chunkIndex} (${nextChunk.slices.size} أجزاء) التالية ثم أكّد نقطة استئنافها.",
        )
        else -> text("Resumable bulk opening batch read.", "قراءة دفعة الافتتاحي المجمّعة.")
    }
    return LocalWorkflowPage(
        query.workflow,
        records,
        forms,
        text("${statusGuidance.english} ${readCut(reply).english}", "${statusGuidance.arabic} ${readCut(reply).arabic}"),
    )
}

internal fun bulkOpeningBatchRecord(
    batch: LocalBulkOpeningBatchV1,
    selectable: Boolean = true,
): LocalRecord {
    val statusText = bulkOpeningStatusLabel(batch.status)
    return LocalRecord(
        LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batch.batchId, batch.revision, parentId = batch.basisId),
        text("Resumable bulk opening batch (${statusText.english})", "دفعة افتتاحي مجمّعة قابلة للاستئناف (${statusText.arabic})"),
        text("${batch.committedChunks.size}/${batch.chunks.size} chunks committed · ${batch.totalPositiveSlices} slices", "${batch.committedChunks.size}/${batch.chunks.size} دفعات فرعية · ${batch.totalPositiveSlices} أجزاء"),
        buildList {
            add(recordValue(fieldLabel(LocalField.BATCH_ID), literal(batch.batchId.value)))
            add(recordValue(fieldLabel(LocalField.BASIS_ID), literal(batch.basisId.value)))
            add(recordValue(fieldLabel(LocalField.STATUS), statusText))
            add(recordValue(text("Committed / total chunks", "الدفعات المرحلة / الإجمالي"), literal("${batch.committedChunks.size}/${batch.chunks.size}")))
            add(recordValue(text("Next chunk index", "فهرس الدفعة التالية"), literal(batch.nextChunkIndex.toString())))
            add(recordValue(text("Total positive slices", "إجمالي الأجزاء الموجبة"), literal(batch.totalPositiveSlices.toString())))
            add(recordValue(text("Explicit ZERO allocations", "التخصيصات الصفرية الصريحة"), literal(batch.explicitZeroAllocations.size.toString())))
            batch.totalOwnedValue?.let { add(recordValue(text("Total planned owned value", "إجمالي القيمة المملوكة المخططة"), moneyText(it))) }
            add(recordValue(text("Plan digest", "بصمة الخطة"), literal(batch.planDigest)))
        },
        selectable = selectable,
    )
}

private fun bulkOpeningChunkRecord(
    batchId: DomainId,
    chunk: LocalBulkOpeningChunkV1,
    committed: LocalBulkOpeningCommittedChunkV1?,
): LocalRecord = LocalRecord(
    LocalRecordReference(LocalRecordKind.OPENING_BULK_CHUNK, chunk.chunkReceiptId, parentId = batchId),
    text("Chunk #${chunk.chunkIndex} (${if (committed != null) "COMMITTED" else "PENDING"})", "الدفعة الفرعية #${chunk.chunkIndex}"),
    null,
    buildList {
        add(recordValue(fieldLabel(LocalField.CHUNK_INDEX), literal(chunk.chunkIndex.toString())))
        add(recordValue(fieldLabel(LocalField.RECEIPT_ID), literal(chunk.chunkReceiptId.value)))
        add(recordValue(text("Slice count", "عدد الأجزاء"), literal(chunk.slices.size.toString())))
        chunk.chunkTotalValue?.let { add(recordValue(text("Chunk owned value", "قيمة الدفعة الفرعية"), moneyText(it))) }
        add(recordValue(text("Chunk digest", "بصمة الدفعة الفرعية"), literal(chunk.chunkDigest)))
        committed?.let {
            add(recordValue(text("Committed operation ID", "معرف العملية المرحلة"), literal(it.operationId.value)))
            add(recordValue(text("Committed at", "وقت الترحيل"), formatInstantText(it.committedAt)))
        }
    },
    selectable = committed != null,
)

internal fun openingBulkPlanForm(
    access: GatewayAccess,
    approval: LocalReceivingApprovalV1,
    basisRevision: Revision,
): LocalActionForm? {
    if (!access.installed.has(LocalBulkOpeningCodec.COMMAND) ||
        !access.allow(LocalAction.OPENING_BULK_PLAN, approval.id) ||
        !access.hasHint(Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM))
    ) return null
    val sliceTemplate = listOf(
        idField(LocalField.SOURCE_ID),
        idField(LocalField.ALLOCATION_ID),
        idField(LocalField.SKU_ID),
        idField(LocalField.WAREHOUSE_ID),
        scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, required = true, maximum = 32),
        moneyField(LocalField.ORIGINAL_OWNED_VALUE, currency = access.branchCurrency),
        choiceField(
            LocalField.DISPOSITION,
            listOf(
                LocalChoice(LocalReceiptDisposition.RELEASED.name, text("Released", "مفرج عنه")),
                LocalChoice(LocalReceiptDisposition.QUARANTINE.name, text("Quarantine", "محجور للفحص")),
            ),
            initial = LocalReceiptDisposition.RELEASED.name,
        ),
        idField(LocalField.LOT_ID, required = false),
        instantField(LocalField.EXPIRY_AT, required = false),
        idField(LocalField.SERIAL_ID, required = false),
        scalar(LocalField.SERIAL_CODE, LocalInputKind.TEXT, required = false, maximum = 64),
    )
    return form(
        action = LocalAction.OPENING_BULK_PLAN,
        fields = listOf(
            newIdField(LocalField.BATCH_ID),
            idField(LocalField.BASIS_ID, approval.id),
            revisionField(LocalField.EXPECTED_BASIS_REVISION, basisRevision),
            scalar(LocalField.ZERO_ALLOCATION_IDS, LocalInputKind.TEXT, required = false, maximum = 4_096),
            scalar(LocalField.REASON, LocalInputKind.TEXT, value = LocalScalarValue.Text("opening.bulk"), required = true, maximum = 128),
            LocalFormField.Lines(
                LocalField.LINES,
                text("Counted opening slices (partitioned automatically into resumable 16-slice chunks)", "أجزاء الافتتاحي المعدودة (تُقسَّم تلقائيًا إلى دفعات فرعية من 16 جزءًا)"),
                sliceTemplate,
                minimumLines = 0,
                maximumLines = LocalBulkOpeningRequestV1.PlanBatch.MAX_SLICES_PER_BATCH,
                allowBlankLines = false,
            ),
        ),
        explanation = text(
            "Plans a deterministic, ceiling-checked resumable bulk opening batch across one or many SKUs. Every approved allocation must have positive counted slices or be listed in explicit ZERO allocations. Positive slices are partitioned into 16-slice chunks with saved checkpoints surviving restarts.",
            "يخطط دفعة افتتاحي مجمّعة حتمية قابلة للاستئناف عبر صنف واحد أو عدة أصناف مع التحقق من الحدود. يجب أن يكون لكل تخصيص معتمد أجزاء موجبة أو تأكيد صفر صريح.",
        ),
    )
}

private fun bulkOpeningCommitChunkForm(
    batch: LocalBulkOpeningBatchV1,
    chunk: LocalBulkOpeningChunkV1,
): LocalActionForm = form(
    action = LocalAction.OPENING_BULK_COMMIT_NEXT_CHUNK,
    fields = listOf(
        idField(LocalField.BATCH_ID, batch.batchId),
        scalar(LocalField.CHUNK_INDEX, LocalInputKind.INTEGER, value = LocalScalarValue.Integer(chunk.chunkIndex.toLong()), readOnly = true, maximum = 10),
        idField(LocalField.RECEIPT_ID, chunk.chunkReceiptId),
    ),
    explanation = text(
        "Posts chunk #${chunk.chunkIndex} (${chunk.slices.size} positive slices) through the protected opening receiving command using deterministic receipt ID ${chunk.chunkReceiptId.value}.",
        "يرحّل الدفعة الفرعية #${chunk.chunkIndex} (${chunk.slices.size} أجزاء موجبة) عبر أمر الاستلام الافتتاحي المحمي باستخدام معرف الإيصال الحتمي ${chunk.chunkReceiptId.value}.",
    ),
)

private fun bulkOpeningRecordChunkForm(
    batch: LocalBulkOpeningBatchV1,
    chunk: LocalBulkOpeningChunkV1,
): LocalActionForm = form(
    action = LocalAction.OPENING_BULK_RECORD_CHUNK,
    fields = listOf(
        idField(LocalField.BATCH_ID, batch.batchId),
        revisionField(LocalField.EXPECTED_STORAGE_REVISION, batch.revision),
        scalar(LocalField.CHUNK_INDEX, LocalInputKind.INTEGER, value = LocalScalarValue.Integer(chunk.chunkIndex.toLong()), readOnly = true, maximum = 10),
        idField(LocalField.RECEIPT_ID, chunk.chunkReceiptId),
    ),
    explanation = text(
        "Verifies committed receipt ${chunk.chunkReceiptId.value} on the Master and advances the saved checkpoint past chunk #${chunk.chunkIndex}.",
        "يتحقق من الإيصال المرحل ${chunk.chunkReceiptId.value} لدى الجهاز الرئيسي ويحدّث نقطة الاستئناف الدائمة لما بعد الدفعة الفرعية #${chunk.chunkIndex}.",
    ),
)

internal suspend fun prepareBulkOpening(
    access: GatewayAccess,
    intent: LocalCommandIntent,
): MutationRequest {
    if (intent.formVersion != 1) invalid()
    val input = InputValues(intent.values, access.branchCurrency)
    return when (intent.action) {
        LocalAction.OPENING_BULK_PLAN -> prepareBulkOpeningPlan(access, intent, input)
        LocalAction.OPENING_BULK_RECORD_CHUNK -> prepareBulkOpeningRecordChunk(access, intent, input)
        else -> invalid()
    }
}

private suspend fun prepareBulkOpeningPlan(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    val batchId = input.id(LocalField.BATCH_ID)
    val basisId = input.id(LocalField.BASIS_ID)
    val expectedBasisRevision = Revision(input.integer(LocalField.EXPECTED_BASIS_REVISION).also { if (it < 0L) invalid(LocalField.EXPECTED_BASIS_REVISION) })
    access.requireAction(intent.action, batchId)
    val reasonCode = input.text(LocalField.REASON)
    if (reasonCode.isBlank() || reasonCode.length > 128 || reasonCode.any(Char::isISOControl)) invalid(LocalField.REASON)
    val zeroText = input.optionalText(LocalField.ZERO_ALLOCATION_IDS)?.trim().orEmpty()
    input.finish()
    val explicitZeros = if (zeroText.isEmpty()) {
        emptyList()
    } else {
        zeroText.split(',', '\n', ' ', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { token ->
                try { DomainId(token) } catch (_: IllegalArgumentException) { invalid(LocalField.ZERO_ALLOCATION_IDS) }
            }
    }
    if (explicitZeros.distinct().size != explicitZeros.size) invalid(LocalField.ZERO_ALLOCATION_IDS)
    if (intent.lineField != null && intent.lineField != LocalField.LINES) invalid(LocalField.LINES)
    if (intent.lines.size > LocalBulkOpeningRequestV1.PlanBatch.MAX_SLICES_PER_BATCH) invalid(LocalField.LINES)

    val basisCut = configurationRead(access, LocalConfigurationQueryV1(LocalConfigurationProfile.BASIS, id = basisId))
    val approval = (basisCut.page.detail as? LocalConfigurationDetailV1.ReceivingBasis)?.value
        ?: invalid(LocalField.BASIS_ID)
    if (approval.kind != LocalBasisKindV1.OPENING || approval.supplierId != null) invalid(LocalField.BASIS_ID)
    val allocById = approval.lines.associateBy { it.allocationId }

    val slices = intent.lines.map { line ->
        val lv = InputValues(line.values, access.branchCurrency)
        val sourceId = lv.id(LocalField.SOURCE_ID)
        val allocationId = lv.id(LocalField.ALLOCATION_ID)
        val skuId = lv.id(LocalField.SKU_ID)
        val warehouseId = lv.id(LocalField.WAREHOUSE_ID)
        val alloc = allocById[allocationId] ?: invalid(LocalField.ALLOCATION_ID)
        val qty = lv.quantity(LocalField.QUANTITY, alloc.maximumBaseQuantity.unitId, alloc.maximumBaseQuantity.scale)
        val ownedValue = lv.money(LocalField.ORIGINAL_OWNED_VALUE)
        val disposition = try {
            LocalReceiptDisposition.valueOf(lv.choice(LocalField.DISPOSITION))
        } catch (_: IllegalArgumentException) { invalid(LocalField.DISPOSITION) }
        if (disposition != LocalReceiptDisposition.RELEASED && disposition != LocalReceiptDisposition.QUARANTINE) {
            invalid(LocalField.DISPOSITION)
        }
        val lotId = lv.optionalId(LocalField.LOT_ID)
        val expiresAt = lv.optionalText(LocalField.EXPIRY_AT)?.takeIf { it.isNotBlank() }?.let { raw ->
            try { UtcInstant.parseCanonical(raw.trim()) } catch (_: IllegalArgumentException) { invalid(LocalField.EXPIRY_AT) }
        }
        val serialId = lv.optionalId(LocalField.SERIAL_ID)
        val serialCode = lv.optionalText(LocalField.SERIAL_CODE)?.takeIf { it.isNotBlank() }
        if ((serialId == null) != (serialCode == null)) invalid(LocalField.SERIAL_CODE)
        lv.finish()
        LocalBulkOpeningSliceInputV1(
            sourceId = sourceId,
            allocationId = allocationId,
            skuId = skuId,
            warehouseId = warehouseId,
            quantity = qty,
            ownedValue = ownedValue,
            lotId = lotId,
            expiresAt = expiresAt,
            serialId = serialId,
            serialCode = serialCode,
            disposition = disposition,
        )
    }
    return LocalBulkOpeningCodec.command(
        intent.operationId,
        LocalBulkOpeningRequestV1.PlanBatch(
            batchId = batchId,
            basisId = basisId,
            expectedBasisRevision = expectedBasisRevision,
            slices = slices,
            explicitZeroAllocations = explicitZeros,
            reasonCode = reasonCode,
        ),
    )
}

private fun prepareBulkOpeningRecordChunk(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.lineField != null || intent.lines.isNotEmpty()) invalid()
    val batchId = input.id(LocalField.BATCH_ID)
    access.requireAction(intent.action, batchId)
    val expectedRevision = Revision(input.integer(LocalField.EXPECTED_STORAGE_REVISION).also { if (it < 1L) invalid(LocalField.EXPECTED_STORAGE_REVISION) })
    val chunkIndex = input.integer(LocalField.CHUNK_INDEX).let {
        if (it !in 0L..Int.MAX_VALUE.toLong()) invalid(LocalField.CHUNK_INDEX)
        it.toInt()
    }
    val receiptId = input.id(LocalField.RECEIPT_ID)
    input.finish()
    return LocalBulkOpeningCodec.command(
        intent.operationId,
        LocalBulkOpeningRequestV1.RecordChunkCommitted(
            batchId = batchId,
            expectedRevision = expectedRevision,
            chunkIndex = chunkIndex,
            receiptId = receiptId,
        ),
    )
}

internal suspend fun prepareBulkOpeningCommitNextChunk(
    access: GatewayAccess,
    intent: LocalCommandIntent,
): MutationRequest {
    if (intent.formVersion != 1 || intent.lineField != null || intent.lines.isNotEmpty()) invalid()
    val input = InputValues(intent.values)
    val batchId = input.id(LocalField.BATCH_ID)
    val chunkIndex = input.integer(LocalField.CHUNK_INDEX).let {
        if (it !in 0L..Int.MAX_VALUE.toLong()) invalid(LocalField.CHUNK_INDEX)
        it.toInt()
    }
    val receiptId = input.id(LocalField.RECEIPT_ID)
    input.finish()
    access.requireAction(intent.action, receiptId)

    val reply = access.read(
        LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = batchId, includeCosts = true)),
    )
    val batch = LocalBulkOpeningCodec.decodePage(reply.payload).items.singleOrNull()
        ?: invalid(LocalField.BATCH_ID)
    if (batch.status != LocalBulkOpeningBatchStatusV1.IN_PROGRESS) invalid(LocalField.BATCH_ID)
    val chunk = batch.nextChunkOrNull() ?: invalid(LocalField.CHUNK_INDEX)
    if (chunk.chunkIndex != chunkIndex) invalid(LocalField.CHUNK_INDEX)
    if (chunk.chunkReceiptId != receiptId) invalid(LocalField.RECEIPT_ID)

    val itemVersions = chunk.slices.map { it.skuId }.distinct().sortedBy { it.value }.map { skuId ->
        val quantities = stockQuantities(access, skuId, limit = 1)
        LocalStockItemVersion(skuId, quantities.page.itemStorageRevision)
    }
    val receiptLines = chunk.slices.map { slice ->
        val lineId = productionStockEventId("opening-batch-line", "${batch.batchId.value}/${chunk.chunkIndex}/${slice.sourceId.value}")
        LocalGoodsReceiptLine(
            lineId = lineId,
            allocationId = slice.allocationId,
            sourceId = slice.sourceId,
            skuId = slice.skuId,
            warehouseId = slice.warehouseId,
            quantity = slice.quantity,
            conversion = null,
            lotId = slice.lotId,
            expiresAt = slice.expiresAt,
            disposition = slice.disposition,
            originalValue = checkNotNull(slice.ownedValue),
            serialId = slice.serialId,
            serialCode = slice.serialCode,
        )
    }
    return LocalStockRelationalCommandsV2.opening(
        intent.operationId,
        LocalGoodsReceiptRequest(
            receiptId = chunk.chunkReceiptId,
            basisId = batch.basisId,
            expectedBasisRevision = batch.basisRevision,
            items = itemVersions,
            lines = receiptLines,
            reasonCode = batch.reasonCode,
        ),
    )
}

internal fun bulkOpeningSummary(request: MutationRequest): List<LocalRecordValue> {
    if (request.command != LocalBulkOpeningCodec.COMMAND || request.actionApprovalId != null) unavailable()
    return when (val v = LocalBulkOpeningCodec.decode(request.payload)) {
        is LocalBulkOpeningRequestV1.PlanBatch -> listOf(
            recordValue(fieldLabel(LocalField.BATCH_ID), literal(v.batchId.value)),
            recordValue(fieldLabel(LocalField.BASIS_ID), literal(v.basisId.value)),
            recordValue(fieldLabel(LocalField.EXPECTED_BASIS_REVISION), literal(v.expectedBasisRevision.value.toString())),
            recordValue(text("Planned positive slices", "الأجزاء الموجبة المخططة"), literal(v.slices.size.toString())),
            recordValue(text("Explicit ZERO allocations", "التخصيصات الصفرية الصريحة"), literal(v.explicitZeroAllocations.size.toString())),
            recordValue(fieldLabel(LocalField.REASON), literal(v.reasonCode)),
        )
        is LocalBulkOpeningRequestV1.RecordChunkCommitted -> listOf(
            recordValue(fieldLabel(LocalField.BATCH_ID), literal(v.batchId.value)),
            recordValue(fieldLabel(LocalField.EXPECTED_STORAGE_REVISION), literal(v.expectedRevision.value.toString())),
            recordValue(fieldLabel(LocalField.CHUNK_INDEX), literal(v.chunkIndex.toString())),
            recordValue(fieldLabel(LocalField.RECEIPT_ID), literal(v.receiptId.value)),
        )
    }
}

internal fun bulkOpeningRecorded(
    entry: StoredClientIntentV1,
    reply: MutationReply.Recorded,
): LocalOperationResult.Recorded {
    if (reply.operationId != entry.operationId || !actionMatches(entry.localAction, entry.request())) unavailable()
    val decision = if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    return when (val parsed = LocalBulkOpeningCodec.decodeResult(reply.result)) {
        is LocalBulkOpeningResultV1.Recorded -> {
            if (!reply.committed) unavailable()
            val batch = parsed.batch
            val statusText = bulkOpeningStatusLabel(batch.status)
            LocalOperationResult.Recorded(
                reply.operationId,
                decision,
                text(
                    "Resumable bulk opening batch recorded: ${statusText.english} (${batch.committedChunks.size}/${batch.chunks.size} chunks committed).",
                    "تم تسجيل دفعة الافتتاحي المجمّعة: ${statusText.arabic} (${batch.committedChunks.size}/${batch.chunks.size} دفعات فرعية مرحلة).",
                ),
                result = bulkOpeningBatchRecord(batch, selectable = true),
                replayed = reply.replayed,
            )
        }
        is LocalBulkOpeningResultV1.Refused -> {
            if (reply.committed) unavailable()
            val reasonText = bulkOpeningRefusalText(parsed.reason)
            LocalOperationResult.Recorded(
                reply.operationId,
                decision,
                reasonText,
                result = LocalRecord(
                    LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, parsed.batchId),
                    text("Bulk opening refusal", "رفض دفعة افتتاحي"),
                    values = listOf(recordValue(text("Refusal", "الرفض"), reasonText)),
                    selectable = false,
                ),
                replayed = reply.replayed,
                rejectionCode = parsed.reason.name,
            )
        }
    }
}
