package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*

internal val documentReprintActions: Set<LocalAction> = setOf(
    LocalAction.DOCUMENT_REPRINT_BEGIN,
    LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME,
)

internal val immutableDocumentRecordKinds: Set<LocalRecordKind> = setOf(
    LocalRecordKind.IMMUTABLE_DOCUMENT,
    LocalRecordKind.IMMUTABLE_UNPAID_CHECK,
    LocalRecordKind.DOCUMENT_REPRINT,
)

internal fun isImmutableDocumentSearch(search: String): Boolean =
    search.startsWith("unpaid-check:") ||
        search.startsWith("paid-receipt:") ||
        search.startsWith("refund-document:")

internal fun documentReprintAction(request: LocalDocumentReprintRequestV1): LocalAction = when (request) {
    is LocalDocumentReprintRequestV1.Begin -> LocalAction.DOCUMENT_REPRINT_BEGIN
    is LocalDocumentReprintRequestV1.RecordOutcome -> LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME
}

internal fun immutablePaidReceiptLink(access: GatewayAccess, saleId: DomainId): LocalRecord? {
    if (!access.installed.has(LocalImmutableDocumentCodec.DOCUMENT_QUERY) ||
        !access.hasHint(Permission(SecurityAction.RETURN_RECEIPT_LOOKUP, PermissionVerb.PERFORM), saleId)
    ) return null
    return LocalRecord(
        reference = LocalRecordReference(LocalRecordKind.IMMUTABLE_DOCUMENT, saleId),
        title = text("Final paid receipt & marked reprints", "إيصال البيع الثابت ونسخ إعادة الطباعة المميزة"),
        status = text("Read original document & issue marked reprints", "قراءة المستند الأصلي وإصدار نسخ إعادة طباعة مميزة"),
        values = listOf(recordValue(fieldLabel(LocalField.SALE_ID), literal(saleId.value))),
        selectable = true,
    )
}

internal fun immutableUnpaidCheckLink(access: GatewayAccess, orderId: DomainId): LocalRecord? {
    if (!access.installed.has(LocalImmutableDocumentCodec.DOCUMENT_QUERY) ||
        !access.hasHint(Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM), orderId)
    ) return null
    return LocalRecord(
        reference = LocalRecordReference(LocalRecordKind.IMMUTABLE_UNPAID_CHECK, orderId),
        title = text("Unpaid check preview (not a paid receipt)", "معاينة الفاتورة غير المدفوعة (ليست إيصال سداد)"),
        status = text("Unpaid check · read only", "فاتورة غير مدفوعة · للقراءة فقط"),
        values = listOf(recordValue(fieldLabel(LocalField.ORDER_ID), literal(orderId.value))),
        selectable = true,
    )
}

private fun parseImmutableDocumentQuery(query: LocalWorkflowQuery): LocalImmutableDocumentQueryV1 {
    val search = query.search.trim()
    return when {
        search.startsWith("unpaid-check:") ->
            LocalImmutableDocumentQueryV1.UnpaidCheck(searchedId(search.removePrefix("unpaid-check:")))
        search.startsWith("paid-receipt:") ->
            LocalImmutableDocumentQueryV1.PaidReceipt(searchedId(search.removePrefix("paid-receipt:")))
        search.startsWith("refund-document:") -> {
            val parts = search.removePrefix("refund-document:").split(':')
            if (parts.size != 3) invalid()
            val saleId = searchedId(parts[0])
            val claimId = searchedId(parts[1])
            val returnId = searchedId(parts[2])
            LocalImmutableDocumentQueryV1.RefundDocument(saleId, claimId, returnId)
        }
        query.reference?.kind == LocalRecordKind.IMMUTABLE_UNPAID_CHECK ->
            LocalImmutableDocumentQueryV1.UnpaidCheck(query.reference!!.id)
        query.reference?.kind == LocalRecordKind.IMMUTABLE_DOCUMENT ->
            LocalImmutableDocumentQueryV1.PaidReceipt(query.reference!!.id)
        else -> invalid()
    }
}

private const val IMMUTABLE_DOCUMENT_REPRINT_PAGE_SIZE: Int = 16
private const val IMMUTABLE_DOCUMENT_TEXT_CHUNK_LIMIT: Int = 2_000
private const val IMMUTABLE_DOCUMENT_MAX_RECORD_VALUES: Int = 32

private fun unicodeScalarSafeEnd(text: String, start: Int, maxLen: Int): Int {
    if (maxLen <= 0) return start
    val limit = (start + maxLen).coerceAtMost(text.length)
    if (limit <= start || limit >= text.length) return limit
    return if (text[limit - 1].isHighSurrogate() && text[limit].isLowSurrogate()) {
        limit - 1
    } else {
        limit
    }
}

private fun chunkLines(raw: String, maxChunkLen: Int): List<String> {
    require(maxChunkLen >= 2) { "maxChunkLen must accommodate a Unicode surrogate pair" }
    val trimmed = raw.trimEnd()
    if (trimmed.length <= maxChunkLen) return listOf(trimmed)
    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    for (line in trimmed.split('\n')) {
        var remaining = line
        if (current.isNotEmpty()) {
            val needed = 1 + remaining.length
            if (current.length + needed <= maxChunkLen) {
                current.append('\n').append(remaining)
                continue
            }
            if (remaining.length <= maxChunkLen) {
                chunks += current.toString()
                current.clear()
                current.append(remaining)
                continue
            }
            // Long line (> maxChunkLen): fill remaining space on current chunk using a Unicode-scalar-safe cut.
            val space = maxChunkLen - current.length - 1
            val cut = unicodeScalarSafeEnd(remaining, 0, space)
            if (cut > 0) {
                current.append('\n').append(remaining.substring(0, cut))
                remaining = remaining.substring(cut)
            }
            chunks += current.toString()
            current.clear()
        }
        var start = 0
        while (remaining.length - start > maxChunkLen) {
            val end = unicodeScalarSafeEnd(remaining, start, maxChunkLen)
            chunks += remaining.substring(start, end)
            start = end
        }
        if (start < remaining.length) {
            current.append(remaining.substring(start))
        }
    }
    if (current.isNotEmpty()) chunks += current.toString()
    return chunks
}

private fun formattedDocumentChunks(
    document: LocalImmutableDocumentViewV1,
    reprint: LocalDocumentReprintViewV1? = null,
): List<LocalText> {
    val enChunks = chunkLines(LocalImmutableDocumentFormatter.formatEnglish(document, reprint), IMMUTABLE_DOCUMENT_TEXT_CHUNK_LIMIT)
    val arChunks = chunkLines(LocalImmutableDocumentFormatter.formatArabicRtl(document, reprint), IMMUTABLE_DOCUMENT_TEXT_CHUNK_LIMIT)
    val count = maxOf(enChunks.size, arChunks.size)
    return List(count) { idx ->
        LocalText(
            enChunks.getOrElse(idx) { "" },
            arChunks.getOrElse(idx) { "" },
        )
    }
}

private fun appendFormattedChunks(
    values: MutableList<LocalRecordValue>,
    baseEnglishLabel: String,
    baseArabicLabel: String,
    chunks: List<LocalText>,
    startIndex: Int = 0,
    totalCount: Int = chunks.size,
) {
    if (totalCount <= 1 && chunks.size == 1 && startIndex == 0) {
        values.add(recordValue(text(baseEnglishLabel, baseArabicLabel), chunks.single()))
    } else {
        chunks.forEachIndexed { localIdx, chunk ->
            val part = startIndex + localIdx + 1
            values.add(
                recordValue(
                    text("$baseEnglishLabel ($part/$totalCount)", "$baseArabicLabel ($part/$totalCount)"),
                    chunk,
                ),
            )
        }
    }
}

private fun deterministicContinuationId(seed: String): DomainId {
    val h = com.ukkera.pos.security.sha256(seed.encodeToByteArray()).value
    return DomainId("${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20, 32)}")
}

private fun buildChunkedDocumentRecords(
    primaryRef: LocalRecordReference,
    title: LocalText,
    status: LocalText,
    baseValues: List<LocalRecordValue>,
    englishLabel: String,
    arabicLabel: String,
    chunks: List<LocalText>,
    selectable: Boolean,
): List<LocalRecord> {
    val firstCapacity = (IMMUTABLE_DOCUMENT_MAX_RECORD_VALUES - baseValues.size).coerceAtLeast(1)
    val firstChunks = chunks.take(firstCapacity)
    val primaryValues = baseValues.toMutableList()
    appendFormattedChunks(primaryValues, englishLabel, arabicLabel, firstChunks, startIndex = 0, totalCount = chunks.size)
    val records = mutableListOf(
        LocalRecord(
            reference = primaryRef,
            title = title,
            status = status,
            values = primaryValues,
            selectable = selectable,
        ),
    )
    var offset = firstChunks.size
    var page = 2
    while (offset < chunks.size) {
        val slice = chunks.subList(offset, minOf(offset + IMMUTABLE_DOCUMENT_MAX_RECORD_VALUES, chunks.size))
        val contValues = mutableListOf<LocalRecordValue>()
        appendFormattedChunks(contValues, englishLabel, arabicLabel, slice, startIndex = offset, totalCount = chunks.size)
        val contId = deterministicContinuationId("doc-cont:${primaryRef.kind.name}:${primaryRef.id.value}:$page")
        records += LocalRecord(
            reference = LocalRecordReference(primaryRef.kind, contId, primaryRef.revision, primaryRef.parentId),
            title = text("${title.english} (continued #$page)", "${title.arabic} (تابع #$page)"),
            status = status,
            values = contValues,
            selectable = false,
        )
        offset += slice.size
        page++
    }
    return records
}

internal suspend fun immutableDocumentWorkflow(
    access: GatewayAccess,
    query: LocalWorkflowQuery,
): LocalWorkflowPage {
    if (!access.installed.has(LocalImmutableDocumentCodec.DOCUMENT_QUERY)) {
        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    if (query.workflow != LocalWorkflow.ORDERS && query.workflow != LocalWorkflow.CHECKOUT && query.workflow != LocalWorkflow.RETURNS) invalid()

    val (lineOffset, reprintOffset) = query.cursor?.let { cursor ->
        when {
            cursor.startsWith("doc-page:") -> {
                val parts = cursor.removePrefix("doc-page:").split(':')
                if (parts.size != 2) invalid()
                val l = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: invalid()
                val r = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: invalid()
                if (l == 0 && r == 0) invalid()
                l to r
            }
            cursor.startsWith("doc-lines:") -> {
                val parsed = cursor.removePrefix("doc-lines:").toIntOrNull()?.takeIf { it > 0 } ?: invalid()
                parsed to 0
            }
            cursor.startsWith("doc-reprints:") -> {
                val parsed = cursor.removePrefix("doc-reprints:").toIntOrNull()?.takeIf { it >= 0 } ?: invalid()
                0 to parsed
            }
            else -> invalid()
        }
    } ?: (0 to 0)

    val docQuery = parseImmutableDocumentQuery(query).withLineOffset(lineOffset)
    val reply = access.read(LocalImmutableDocumentCodec.readDocument(docQuery))
    val docResult = LocalImmutableDocumentCodec.decodeDocumentResult(reply.payload)
    if (docResult is LocalImmutableDocumentReadResultV1.NotAvailable) {
        return LocalWorkflowPage(
            workflow = query.workflow,
            records = emptyList(),
            forms = emptyList(),
            notice = text(
                "No final document is available to this actor at this authorized read cut. ${readCut(reply).english}",
                "لا يوجد مستند ثابت متاح لهذا المستخدم في مراجعة القراءة المصرح بها. ${readCut(reply).arabic}",
            ),
        )
    }
    val document = (docResult as? LocalImmutableDocumentReadResultV1.Document)?.document ?: unavailable()
    if (lineOffset > 0 && (document.lineOffset != lineOffset || document.lines.isEmpty())) invalid()

    val reprintPage: LocalDocumentReprintPageV1? =
        if (document.kind != LocalDocumentKindV1.UNPAID_CHECK &&
            access.installed.has(LocalImmutableDocumentCodec.REPRINT_QUERY)
        ) {
            val reprintReply = access.read(
                LocalImmutableDocumentCodec.readReprints(
                    LocalDocumentReprintQueryV1(
                        documentKind = document.kind,
                        documentId = document.documentId,
                        offset = reprintOffset,
                        limit = IMMUTABLE_DOCUMENT_REPRINT_PAGE_SIZE,
                    ),
                ),
            )
            val page = LocalImmutableDocumentCodec.decodeReprintPage(reprintReply.payload)
            if (page.documentKind != document.kind || page.documentId != document.documentId) unavailable()
            if (reprintOffset > 0 && reprintOffset.toLong() >= page.totalReprints) invalid()
            if (page.offset != reprintOffset) unavailable()
            page
        } else {
            if (reprintOffset > 0) invalid()
            null
        }
    val pageReprints: List<LocalDocumentReprintViewV1> = reprintPage?.reprints.orEmpty()
    val nextPageCursor: String? = when {
        document.nextLineOffset != null -> "doc-page:${document.nextLineOffset}:$reprintOffset"
        reprintPage?.nextOffset != null -> "doc-page:0:${reprintPage.nextOffset}"
        else -> null
    }

    val documentRecords = buildChunkedDocumentRecords(
        primaryRef = LocalRecordReference(
            if (document.kind == LocalDocumentKindV1.UNPAID_CHECK) LocalRecordKind.IMMUTABLE_UNPAID_CHECK
            else LocalRecordKind.IMMUTABLE_DOCUMENT,
            document.documentId,
        ),
        title = when (document.kind) {
            LocalDocumentKindV1.UNPAID_CHECK -> text("Unpaid check — not a paid receipt", "فاتورة غير مدفوعة — ليست إيصال سداد")
            LocalDocumentKindV1.PAID_RECEIPT -> text("Final paid receipt", "إيصال بيع مدفوع ثابت")
            LocalDocumentKindV1.REFUND_DOCUMENT -> text("Final refund document", "مستند استرداد مبلغ ثابت")
        },
        status = literal("${document.documentNumber} · ${document.fiscalStatus.name}"),
        baseValues = listOf(
            recordValue(fieldLabel(LocalField.DOCUMENT_ID), literal(document.documentId.value)),
            recordValue(text("Document number", "رقم المستند"), literal(document.documentNumber)),
            recordValue(fieldLabel(LocalField.DOCUMENT_KIND), literal(document.kind.name)),
            recordValue(text("Fiscal status", "الحالة الضريبية"), literal(document.fiscalStatus.name)),
            recordValue(text("Original payable", "المستحق الأصلي"), moneyText(document.totalPayable)),
            recordValue(text("Recorded reprints", "عدد نسخ إعادة الطباعة"), literal(document.reprintCount.toString())),
            recordValue(text("Legacy finalize profile", "ملف الإنهاء القديم"), yesNoText(document.legacyFinalizeProfile)),
        ),
        englishLabel = "Rendered immutable document",
        arabicLabel = "المستند الثابت المعروض",
        chunks = formattedDocumentChunks(document, null),
        selectable = true,
    )

    val reprintRecords = pageReprints.flatMap { reprint ->
        buildChunkedDocumentRecords(
            primaryRef = LocalRecordReference(LocalRecordKind.DOCUMENT_REPRINT, reprint.reprintId, reprint.revision, document.documentId),
            title = text("Marked reprint #${reprint.reprintSequence}", "نسخة إعادة طباعة مميزة #${reprint.reprintSequence}"),
            status = literal("${reprint.watermarkLabel} · ${reprint.outcome.name}"),
            baseValues = buildList {
                add(recordValue(fieldLabel(LocalField.REPRINT_ID), literal(reprint.reprintId.value)))
                add(recordValue(fieldLabel(LocalField.EXPECTED_REVISION), literal(reprint.revision.value.toString())))
                add(recordValue(text("Copy watermark", "علامة النسخة"), literal(reprint.watermarkLabel)))
                add(recordValue(fieldLabel(LocalField.REASON), literal(reprint.reason)))
                add(recordValue(fieldLabel(LocalField.PRINT_OUTCOME), literal(reprint.outcome.name)))
                reprint.diagnosticCode?.let { add(recordValue(fieldLabel(LocalField.DIAGNOSTIC_CODE), literal(it))) }
            },
            englishLabel = "Rendered marked reprint",
            arabicLabel = "نسخة إعادة الطباعة المميزة المعروضة",
            chunks = formattedDocumentChunks(document, reprint),
            selectable = false,
        )
    }

    val forms = buildList {
        if (document.kind != LocalDocumentKindV1.UNPAID_CHECK &&
            access.installed.has(LocalImmutableDocumentCodec.REPRINT_COMMAND) &&
            access.allow(LocalAction.DOCUMENT_REPRINT_BEGIN, document.documentId)
        ) {
            add(
                form(
                    LocalAction.DOCUMENT_REPRINT_BEGIN,
                    buildList {
                        add(newIdField(LocalField.REPRINT_ID))
                        add(
                            choiceField(
                                LocalField.DOCUMENT_KIND,
                                listOf(
                                    LocalChoice(LocalDocumentKindV1.PAID_RECEIPT.name, text("Paid receipt", "إيصال بيع مدفوع")),
                                    LocalChoice(LocalDocumentKindV1.REFUND_DOCUMENT.name, text("Refund document", "مستند استرداد مبلغ")),
                                ),
                                initial = document.kind.name,
                            ).copy(readOnly = true),
                        )
                        add(idField(LocalField.DOCUMENT_ID, document.documentId, readOnly = true))
                        if (document.kind == LocalDocumentKindV1.REFUND_DOCUMENT) {
                            add(idField(LocalField.SALE_ID, document.relatedSaleId, required = false, readOnly = true))
                            add(idField(LocalField.CLAIM_ID, document.relatedClaimId, required = false, readOnly = true))
                        }
                        add(scalar(LocalField.REASON, LocalInputKind.TEXT, maximum = 128))
                    },
                    text(
                        "Issue a monotonic marked reprint (REPRINT COPY #N). Reprints never reverse, void, or recreate sales, refunds, cash, or stock.",
                        "إصدار نسخة إعادة طباعة مميزة برقم تسلسلي تصاعدي. إعادة الطباعة لا تلغي ولا تعكس ولا تعيد إنشاء البيع أو الاسترداد أو النقدية أو المخزون.",
                    ),
                ),
            )
        }
        val openReprint = pageReprints.lastOrNull { it.outcome == LocalDocumentPrintOutcomeV1.REQUESTED }
        if (openReprint != null &&
            access.installed.has(LocalImmutableDocumentCodec.REPRINT_COMMAND) &&
            access.allow(LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME, openReprint.reprintId)
        ) {
            add(
                form(
                    LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME,
                    listOf(
                        idField(LocalField.REPRINT_ID, openReprint.reprintId, readOnly = true),
                        revisionField(LocalField.EXPECTED_REVISION, openReprint.revision),
                        choiceField(
                            LocalField.PRINT_OUTCOME,
                            listOf(
                                LocalChoice(LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED.name, text("Confirmed printed", "مطبوع مؤكد")),
                                LocalChoice(LocalDocumentPrintOutcomeV1.PRINT_FAILED.name, text("Print failed", "فشلت الطباعة")),
                                LocalChoice(LocalDocumentPrintOutcomeV1.OUTCOME_UNKNOWN.name, text("Outcome unknown", "نتيجة الطباعة غير مؤكدة")),
                            ),
                            initial = LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED.name,
                        ),
                        scalar(LocalField.DIAGNOSTIC_CODE, LocalInputKind.TEXT, required = false, maximum = 64),
                    ),
                    text(
                        "Record the terminal print outcome for marked reprint #${openReprint.reprintSequence}. Failure or unknown print outcome never alters the underlying sale or refund.",
                        "تسجيل نتيجة الطباعة النهائية لنسخة إعادة الطباعة المميزة #${openReprint.reprintSequence}. فشل الطباعة أو عدم تأكدها لا يغير البيع أو الاسترداد الأصلي أبدًا.",
                    ),
                ),
            )
        }
    }

        val totalReprints = reprintPage?.totalReprints ?: 0L
        return LocalWorkflowPage(
        workflow = query.workflow,
        records = documentRecords + reprintRecords,
        forms = forms,
        notice = text(
            "Final original document (${document.kind.name}, ${document.documentNumber}) showing ${pageReprints.size} of $totalReprints recorded marked reprint(s). Fiscal status is tracked separately from payment completion. ${readCut(reply).english}",
            "المستند الأصلي الثابت (${document.kind.name}، ${document.documentNumber}) يعرض ${pageReprints.size} من $totalReprints نسخة إعادة طباعة مميزة مسجلة. تُتابع الحالة الضريبية بشكل منفصل عن إتمام الدفع. ${readCut(reply).arabic}",
        ),
        nextCursor = nextPageCursor,
    )
}

internal suspend fun prepareDocumentReprint(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    if (!access.installed.has(LocalImmutableDocumentCodec.REPRINT_COMMAND)) {
        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    if (intent.lines.isNotEmpty() || intent.lineField != null) invalid()
    val input = InputValues(intent.values)
    val request: LocalDocumentReprintRequestV1 = when (intent.action) {
        LocalAction.DOCUMENT_REPRINT_BEGIN -> {
            val reprintId = input.id(LocalField.REPRINT_ID)
            val kind = try {
                LocalDocumentKindV1.valueOf(input.choice(LocalField.DOCUMENT_KIND))
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.DOCUMENT_KIND)
            }
            val documentId = input.id(LocalField.DOCUMENT_ID)
            val relatedSaleId = input.optionalId(LocalField.SALE_ID)
            val relatedClaimId = input.optionalId(LocalField.CLAIM_ID)
            val reason = input.text(LocalField.REASON)
            input.finish()
            try {
                LocalDocumentReprintRequestV1.Begin(
                    reprintId = reprintId,
                    documentKind = kind,
                    documentId = documentId,
                    relatedSaleId = relatedSaleId,
                    relatedClaimId = relatedClaimId,
                    reason = reason,
                )
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.REASON)
            }
        }
        LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME -> {
            val reprintId = input.id(LocalField.REPRINT_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val outcome = try {
                LocalDocumentPrintOutcomeV1.valueOf(input.choice(LocalField.PRINT_OUTCOME))
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.PRINT_OUTCOME)
            }
            val diagnosticCode = input.optionalText(LocalField.DIAGNOSTIC_CODE)?.takeIf { it.isNotEmpty() }
            input.finish()
            try {
                LocalDocumentReprintRequestV1.RecordOutcome(
                    reprintId = reprintId,
                    expectedRevision = expectedRevision,
                    outcome = outcome,
                    diagnosticCode = diagnosticCode,
                )
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.PRINT_OUTCOME)
            }
        }
        else -> throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    access.requireAction(intent.action, request.reprintId)
    return LocalImmutableDocumentCodec.reprintCommand(intent.operationId, request)
}

internal fun documentReprintSummary(request: MutationRequest): List<LocalRecordValue> {
    if (request.command != LocalImmutableDocumentCodec.REPRINT_COMMAND) unavailable()
    return when (val body = LocalImmutableDocumentCodec.decodeReprint(request.payload)) {
        is LocalDocumentReprintRequestV1.Begin -> listOf(
            recordValue(fieldLabel(LocalField.REPRINT_ID), literal(body.reprintId.value)),
            recordValue(fieldLabel(LocalField.DOCUMENT_KIND), literal(body.documentKind.name)),
            recordValue(fieldLabel(LocalField.DOCUMENT_ID), literal(body.documentId.value)),
            recordValue(fieldLabel(LocalField.REASON), literal(body.reason)),
        )
        is LocalDocumentReprintRequestV1.RecordOutcome -> buildList {
            add(recordValue(fieldLabel(LocalField.REPRINT_ID), literal(body.reprintId.value)))
            add(recordValue(fieldLabel(LocalField.EXPECTED_REVISION), literal(body.expectedRevision.value.toString())))
            add(recordValue(fieldLabel(LocalField.PRINT_OUTCOME), literal(body.outcome.name)))
            body.diagnosticCode?.let { add(recordValue(fieldLabel(LocalField.DIAGNOSTIC_CODE), literal(it))) }
        }
    }
}

internal fun documentReprintRecorded(entry: StoredClientIntentV1, reply: MutationReply.Recorded): LocalOperationResult.Recorded {
    val decision = if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    var record: LocalRecord? = null
    var rejectionCode: String? = null
    val message = try {
        val saved = entry.request()
        if (reply.operationId != entry.operationId || !actionMatches(entry.localAction, saved) ||
            entry.localAction !in documentReprintActions
        ) unavailable()
        val request = LocalImmutableDocumentCodec.decodeReprint(saved.payload)
        when (val result = LocalImmutableDocumentCodec.decodeReprintResult(reply.result)) {
            is LocalDocumentReprintResultV1.Recorded -> {
                val reprint = result.reprint
                if (!reply.committed || reprint.reprintId != request.reprintId) unavailable()
                record = LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.DOCUMENT_REPRINT, reprint.reprintId, reprint.revision, reprint.documentId),
                    title = text("Marked reprint #${reprint.reprintSequence}", "نسخة إعادة طباعة مميزة #${reprint.reprintSequence}"),
                    status = literal("${reprint.watermarkLabel} · ${reprint.outcome.name}"),
                    values = buildList {
                        add(recordValue(fieldLabel(LocalField.REPRINT_ID), literal(reprint.reprintId.value)))
                        add(recordValue(fieldLabel(LocalField.DOCUMENT_KIND), literal(reprint.documentKind.name)))
                        add(recordValue(fieldLabel(LocalField.DOCUMENT_ID), literal(reprint.documentId.value)))
                        add(recordValue(text("Copy watermark", "علامة النسخة"), literal(reprint.watermarkLabel)))
                        add(recordValue(fieldLabel(LocalField.REASON), literal(reprint.reason)))
                        add(recordValue(fieldLabel(LocalField.PRINT_OUTCOME), literal(reprint.outcome.name)))
                        reprint.diagnosticCode?.let { add(recordValue(fieldLabel(LocalField.DIAGNOSTIC_CODE), literal(it))) }
                    },
                    selectable = false,
                )
                when (request) {
                    is LocalDocumentReprintRequestV1.Begin -> text(
                        "Marked reprint ${reprint.watermarkLabel} recorded. Reopen the final document to view the formatted marked copy.",
                        "سُجلت نسخة إعادة الطباعة المميزة ${reprint.watermarkLabel}. أعد فتح المستند الثابت لعرض النسخة المنسقة المميزة.",
                    )
                    is LocalDocumentReprintRequestV1.RecordOutcome -> text(
                        "Marked reprint ${reprint.watermarkLabel} print outcome recorded as ${reprint.outcome.name}; underlying sale/refund is unchanged.",
                        "سُجلت نتيجة طباعة النسخة المميزة ${reprint.watermarkLabel} كـ ${reprint.outcome.name}؛ دون أي تغيير في البيع أو الاسترداد الأصلي.",
                    )
                }
            }
            is LocalDocumentReprintResultV1.Refused -> {
                if (reply.committed) unavailable()
                rejectionCode = result.reason.name
                when (result.reason) {
                    LocalDocumentReprintRefusalV1.REPRINT_ID_EXISTS -> text("A marked reprint with this ID already exists.", "توجد نسخة إعادة طباعة بهذا المعرف بالفعل.")
                    LocalDocumentReprintRefusalV1.DOCUMENT_NOT_FOUND -> text("The referenced final document was not found.", "لم يُعثر على المستند الثابت المرجعي.")
                    LocalDocumentReprintRefusalV1.UNSUPPORTED_DOCUMENT_KIND -> text("Marked reprints are only supported for paid receipts and refund documents, not unpaid checks.", "إعادة الطباعة المميزة متاحة فقط لإيصالات البيع المدفوعة ومستندات الاسترداد.")
                    LocalDocumentReprintRefusalV1.REPRINT_NOT_FOUND -> text("The marked reprint record was not found.", "لم يُعثر على سجل إعادة الطباعة المميزة.")
                    LocalDocumentReprintRefusalV1.STALE_REVISION -> text("Marked reprint revision changed; reload before recording outcome.", "تغيرت مراجعة سجل إعادة الطباعة؛ أعد التحميل قبل تسجيل النتيجة.")
                    LocalDocumentReprintRefusalV1.OUTCOME_ALREADY_TERMINAL -> text("This marked reprint already has a terminal print outcome.", "تم تسجيل نتيجة طباعة نهائية لهذه النسخة بالفعل.")
                }
            }
        }
    } catch (_: Exception) {
        record = null
        text(
            "The master recorded a ${if (reply.committed) "committed" else "rejected"} marked-reprint operation, but its details cannot be displayed.",
            "سجل الجهاز الرئيسي عملية إعادة طباعة مميزة ${if (reply.committed) "مثبتة" else "مرفوضة"}، لكن لا يمكن عرض تفاصيلها.",
        )
    }
    return LocalOperationResult.Recorded(
        reply.operationId,
        decision,
        message,
        record,
        reply.replayed,
        rejectionCode = if (decision == LocalRecordedDecision.REJECTED) rejectionCode ?: reply.code.takeIf { it.isNotBlank() } else null,
    )
}
