package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CancellationException

private enum class ExceptionsCategory { ALL, CASH, PAYMENTS, ORDERS }

private data class BoundedReportOutcome(
    val rows: List<LocalBranchReportRowV1>,
    val truncated: Boolean,
    val branchRevision: Revision?,
    val lastReply: ReadReply.Data?,
)

/**
 * Genuine Master-backed Supervisor Exceptions & Reconciliation workspace.
 * Aggregates authorized branch exception sources without inventing zero counts for denied or
 * unavailable reads, and without replacing physical supervisor review or pending-operation recovery.
 */
internal suspend fun exceptionsWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    if (query.workflow != LocalWorkflow.EXCEPTIONS || query.pricePreview != null ||
        query.branchReport != null || query.food != null || query.returns != null ||
        query.cash != null || query.inventory != null || query.purchasing != null ||
        query.openingAllocations != null) invalid()
    if (query.cursor != null) invalid()

    val trimmedSearch = query.search.trim()
    val loweredSearch = trimmedSearch.lowercase()
    val category = when (loweredSearch) {
        "", "all" -> ExceptionsCategory.ALL
        "cash" -> ExceptionsCategory.CASH
        "payments" -> ExceptionsCategory.PAYMENTS
        "orders" -> ExceptionsCategory.ORDERS
        else -> ExceptionsCategory.ALL
    }
    val freeTextFilter = when (loweredSearch) {
        "", "all", "cash", "payments", "orders" -> null
        else -> loweredSearch
    }

    val records = mutableListOf<LocalRecord>()
    var succeededSources = 0
    val deniedSources = mutableListOf<LocalText>()
    val unavailableSources = mutableListOf<LocalText>()
    var truncatedAny = false
    var latestReply: ReadReply.Data? = null

    suspend fun <T> attemptSource(label: LocalText, block: suspend () -> T): T? = try {
        block().also { succeededSources++ }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: GatewayFailure) {
        when (failure.problem) {
            LocalServiceProblem.SESSION_ENDED,
            LocalServiceProblem.STORAGE_UNCERTAIN -> throw failure
            LocalServiceProblem.DENIED -> {
                deniedSources += label
                null
            }
            else -> {
                unavailableSources += label
                null
            }
        }
    }

    // 1. Whole-period branch exception summary (when installed & authorized)
    if (access.installed.has(LocalBranchSummaryCodec.QUERY)) {
        attemptSource(text("branch summary", "ملخص الفرع")) {
            val reply = access.read(
                LocalBranchSummaryCodec.read(
                    LocalBranchSummaryQueryV1(
                        currency = Currency.EGP,
                        maxDocumentsPerSection = 500,
                        wholePeriod = true,
                    ),
                ),
            )
            val summary = LocalBranchSummaryCodec.decode(reply.payload)
            if (summary.branchId != access.view.scope.branchId || summary.currency != Currency.EGP ||
                !summary.wholePeriod || summary.periodFromInclusive != null || summary.periodThroughExclusive != null) unavailable()
            latestReply = reply
            if (summary.truncated) truncatedAny = true
            val attentionFlags = buildList {
                if (summary.unresolvedCollectionAttempts > 0) add("unresolved collections: ${summary.unresolvedCollectionAttempts}")
                if (summary.totalClosingVariance.minor != 0L) add("cash variance: ${moneyText(summary.totalClosingVariance).english}")
                if (summary.pendingSafeTransferCount > 0) add("pending safe transfers: ${summary.pendingSafeTransferCount}")
                if (summary.refundDue.minor > 0L) add("refunds due: ${moneyText(summary.refundDue).english}")
                if (summary.collectionsRemainingPayable.minor > 0L) add("uncollected payable: ${moneyText(summary.collectionsRemainingPayable).english}")
            }
            records += LocalRecord(
                reference = LocalRecordReference(LocalRecordKind.EXCEPTION, summary.branchId, reply.branchRevision),
                title = text("Branch exceptions overview", "نظرة عامة على استثناءات الفرع"),
                status = if (attentionFlags.isEmpty())
                    text("No summary exceptions observed", "لا توجد استثناءات ملخصة مرصودة")
                else
                    text("Attention required (${attentionFlags.size} indicator(s))", "يتطلب مراجعة (${attentionFlags.size} مؤشر)"),
                values = listOf(
                    recordValue(text("Unresolved payment attempts", "محاولات دفع غير محسومة"), literal(summary.unresolvedCollectionAttempts.toString())),
                    recordValue(text("Total closing cash variance", "إجمالي فروقات إغلاق النقدية"), moneyText(summary.totalClosingVariance)),
                    recordValue(text("Pending safe transfers", "تحويلات خزنة معلقة"), literal(summary.pendingSafeTransferCount.toString())),
                    recordValue(text("Refunds due", "المبالغ المستحقة للرد"), moneyText(summary.refundDue)),
                    recordValue(text("Remaining uncollected payable", "المتبقي غير المحصّل"), moneyText(summary.collectionsRemainingPayable)),
                    recordValue(text("Open cash sessions", "الجلسات النقدية المفتوحة"), literal(summary.openCashSessionCount.toString())),
                    recordValue(text("Container deposits held", "تأمينات العبوات المحتجزة"), moneyText(summary.containerDepositOutstanding)),
                ),
                selectable = false,
            )
        }
    }

    // 2. Cash session variances & pending safe transfers
    if (category == ExceptionsCategory.ALL || category == ExceptionsCategory.CASH) {
        if (access.installed.has(LocalBranchReportReadCodec.QUERY)) {
            attemptSource(text("cash sessions", "الجلسات النقدية")) {
                val cut = readBoundedReportSection(access, LocalBranchReportSectionV1.CASH_SESSIONS)
                cut.lastReply?.let { latestReply = it }
                if (cut.truncated) truncatedAny = true
                cut.rows.forEach { row ->
                    val variance = row.metricAmount(LocalBranchReportMetricV1.VARIANCE)
                    val hasException = (variance != null && variance.minor != 0L) ||
                        row.pendingCount > 0 ||
                        row.status == "CLOSING"
                    if (hasException) {
                        records += LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.EXCEPTION, row.id, row.revision),
                            title = text("Cash session exception", "استثناء جلسة نقدية"),
                            status = reportStatus(LocalBranchReportSectionV1.CASH_SESSIONS, row.status, null),
                            values = buildList {
                                row.businessDate?.let { add(recordValue(text("Business date", "تاريخ العمل"), literal(it.canonicalString()))) }
                                row.metricAmount(LocalBranchReportMetricV1.CLOSING_EXPECTED)?.let {
                                    add(recordValue(text("Expected cash", "النقدية المتوقعة"), moneyText(it)))
                                }
                                row.metricAmount(LocalBranchReportMetricV1.ACTUAL_COUNT)?.let {
                                    add(recordValue(text("Actual count", "العد الفعلي"), moneyText(it)))
                                }
                                variance?.let {
                                    add(recordValue(text("Closing variance", "فرق الإغلاق"), moneyText(it)))
                                }
                                if (row.pendingCount > 0) {
                                    add(recordValue(text("Pending transfers / items", "تحويلات أو بنود معلقة"), literal(row.pendingCount.toString())))
                                }
                            },
                            selectable = false,
                        )
                    }
                }
            }
            attemptSource(text("safe transfers", "تحويلات الخزنة")) {
                val cut = readBoundedReportSection(access, LocalBranchReportSectionV1.SAFE_TRANSFERS)
                cut.lastReply?.let { latestReply = it }
                if (cut.truncated) truncatedAny = true
                cut.rows.forEach { row ->
                    if (row.pendingCount > 0 || row.status != "RECEIVED") {
                        records += LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.EXCEPTION, row.id, row.revision),
                            title = text("Pending safe transfer", "تحويل خزنة معلق"),
                            status = reportStatus(LocalBranchReportSectionV1.SAFE_TRANSFERS, row.status, null),
                            values = buildList {
                                row.cashSessionId?.let { add(recordValue(fieldLabel(LocalField.SESSION_ID), literal(it.value))) }
                                row.metricAmount(LocalBranchReportMetricV1.TRANSFER_AMOUNT)?.let {
                                    add(recordValue(text("Transfer amount", "مبلغ التحويل"), moneyText(it)))
                                }
                                if (row.pendingCount > 0) {
                                    add(recordValue(text("Pending receipt count", "عدد الاستلامات المعلقة"), literal(row.pendingCount.toString())))
                                }
                            },
                            selectable = false,
                        )
                    }
                }
            }
        }
    }

    // 3. Unresolved collections & unpaid refund obligations
    if (category == ExceptionsCategory.ALL || category == ExceptionsCategory.PAYMENTS) {
        if (access.installed.has(LocalBranchReportReadCodec.QUERY)) {
            attemptSource(text("retail collections", "تحصيلات التجزئة")) {
                val cut = readBoundedReportSection(access, LocalBranchReportSectionV1.COLLECTIONS)
                cut.lastReply?.let { latestReply = it }
                if (cut.truncated) truncatedAny = true
                cut.rows.forEach { row ->
                    val remaining = row.metricAmount(LocalBranchReportMetricV1.REMAINING_COLLECTION)
                    if (row.pendingCount > 0 || (remaining != null && remaining.minor > 0L) ||
                        row.status == "OUTCOME_UNKNOWN" || row.status == "COVERED") {
                        records += LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.EXCEPTION, row.id, row.revision),
                            title = text("Unresolved retail collection", "تحصيل تجزئة غير محسوم"),
                            status = reportStatus(LocalBranchReportSectionV1.COLLECTIONS, row.status, null),
                            values = buildList {
                                row.relatedDocumentId?.let { add(recordValue(fieldLabel(LocalField.ORDER_ID), literal(it.value))) }
                                row.metricAmount(LocalBranchReportMetricV1.LOCKED_PAYABLE)?.let {
                                    add(recordValue(text("Locked payable", "المستحق المقفل"), moneyText(it)))
                                }
                                row.metricAmount(LocalBranchReportMetricV1.ACTUAL_COLLECTIONS)?.let {
                                    add(recordValue(text("Collected", "المحصّل"), moneyText(it)))
                                }
                                remaining?.let {
                                    add(recordValue(text("Remaining", "المتبقي"), moneyText(it)))
                                }
                                if (row.pendingCount > 0) {
                                    add(recordValue(text("Unresolved attempts", "محاولات غير محسومة"), literal(row.pendingCount.toString())))
                                }
                            },
                            selectable = false,
                        )
                    }
                }
            }
            attemptSource(text("food collections", "تحصيلات الطعام")) {
                val cut = readBoundedReportSection(access, LocalBranchReportSectionV1.FOOD_COLLECTIONS)
                cut.lastReply?.let { latestReply = it }
                if (cut.truncated) truncatedAny = true
                cut.rows.forEach { row ->
                    val remaining = row.metricAmount(LocalBranchReportMetricV1.REMAINING_COLLECTION)
                    if (row.pendingCount > 0 || (remaining != null && remaining.minor > 0L) ||
                        row.status == "OUTCOME_UNKNOWN" || row.status == "COVERED") {
                        records += LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.EXCEPTION, row.id, row.revision),
                            title = text("Unresolved food collection", "تحصيل طعام غير محسوم"),
                            status = reportStatus(LocalBranchReportSectionV1.FOOD_COLLECTIONS, row.status, null),
                            values = buildList {
                                row.relatedDocumentId?.let { add(recordValue(fieldLabel(LocalField.ORDER_ID), literal(it.value))) }
                                row.metricAmount(LocalBranchReportMetricV1.LOCKED_PAYABLE)?.let {
                                    add(recordValue(text("Locked payable", "المستحق المقفل"), moneyText(it)))
                                }
                                row.metricAmount(LocalBranchReportMetricV1.ACTUAL_COLLECTIONS)?.let {
                                    add(recordValue(text("Collected", "المحصّل"), moneyText(it)))
                                }
                                remaining?.let {
                                    add(recordValue(text("Remaining", "المتبقي"), moneyText(it)))
                                }
                                if (row.pendingCount > 0) {
                                    add(recordValue(text("Unresolved attempts", "محاولات غير محسومة"), literal(row.pendingCount.toString())))
                                }
                            },
                            selectable = false,
                        )
                    }
                }
            }
            attemptSource(text("accepted return refunds", "استردادات المرتجعات المقبولة")) {
                val cut = readBoundedReportSection(access, LocalBranchReportSectionV1.ACCEPTED_RETURNS)
                cut.lastReply?.let { latestReply = it }
                if (cut.truncated) truncatedAny = true
                cut.rows.forEach { row ->
                    val due = row.metricAmount(LocalBranchReportMetricV1.REFUND_DUE)
                    val stockDispositionPending = row.completionStatus != null &&
                        row.completionStatus != "SETTLED" && row.completionStatus != "COMPLETED"
                    if (row.pendingCount > 0 || (due != null && due.minor > 0L) || row.status != "SETTLED" || stockDispositionPending) {
                        records += LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.EXCEPTION, row.id, row.revision),
                            title = text("Open return refund / disposition", "رد مرتجع أو تصرف مخزوني مفتوح"),
                            status = reportStatus(LocalBranchReportSectionV1.ACCEPTED_RETURNS, row.status, null),
                            values = buildList {
                                row.relatedDocumentId?.let { add(recordValue(fieldLabel(LocalField.SALE_ID), literal(it.value))) }
                                row.completionStatus?.let {
                                    add(recordValue(text("Completion", "حالة الإكمال"), literal(it)))
                                }
                                row.metricAmount(LocalBranchReportMetricV1.ACCEPTED_RETURN_AMOUNT)?.let {
                                    add(recordValue(text("Accepted return", "المرتجع المقبول"), moneyText(it)))
                                }
                                due?.let {
                                    add(recordValue(text("Refund due", "المستحق للرد"), moneyText(it)))
                                }
                                if (row.pendingCount > 0) {
                                    add(recordValue(text("Pending payout attempts", "محاولات صرف معلقة"), literal(row.pendingCount.toString())))
                                }
                            },
                            selectable = false,
                        )
                    }
                }
            }
            attemptSource(text("food refund obligations", "التزامات استرداد الطعام")) {
                val cut = readBoundedReportSection(access, LocalBranchReportSectionV1.FOOD_REFUND_OBLIGATIONS)
                cut.lastReply?.let { latestReply = it }
                if (cut.truncated) truncatedAny = true
                cut.rows.forEach { row ->
                    val due = row.metricAmount(LocalBranchReportMetricV1.REFUND_DUE)
                    if (row.pendingCount > 0 || (due != null && due.minor > 0L)) {
                        records += LocalRecord(
                            reference = LocalRecordReference(LocalRecordKind.EXCEPTION, row.id, row.revision),
                            title = text("Food refund obligation", "التزام رد نقدية طعام"),
                            status = reportStatus(
                                LocalBranchReportSectionV1.FOOD_REFUND_OBLIGATIONS,
                                row.status,
                                currentReportProfile(LocalBranchReportSectionV1.FOOD_REFUND_OBLIGATIONS),
                            ),
                            values = buildList {
                                row.relatedDocumentId?.let { add(recordValue(fieldLabel(LocalField.ORDER_ID), literal(it.value))) }
                                due?.let { add(recordValue(text("Refund due", "المستحق للرد"), moneyText(it))) }
                                if (row.pendingCount > 0) {
                                    add(recordValue(text("Pending attempts", "محاولات معلقة"), literal(row.pendingCount.toString())))
                                }
                            },
                            selectable = false,
                        )
                    }
                }
            }
        }
    }

    // 4. Unsettled owned orders & pending return claims
    if (category == ExceptionsCategory.ALL || category == ExceptionsCategory.ORDERS) {
        if (access.installed.has(LocalOrderReadCodecV2.QUERY) || access.installed.has(LocalOrderReadCodec.QUERY)) {
            attemptSource(text("unsettled orders", "الطلبات غير المسواة")) {
                val cut = orderRead(access, LocalOrderQueryV1.OwnOrders(null))
                if (cut.orders.any { it.ownerId != access.view.actorId }) unavailable()
                latestReply = cut.reply
                if (cut.nextAfter != null) truncatedAny = true
                cut.orders.filter { it.saleId == null }.forEach { order ->
                    records += LocalRecord(
                        reference = LocalRecordReference(LocalRecordKind.EXCEPTION, order.orderId, order.revision),
                        title = text("Unsettled order", "طلب غير مسوى"),
                        status = when {
                            order.collectionId != null -> text("Collection locked — awaiting settlement", "التحصيل مقفل — بانتظار التسوية")
                            order.handoffId != null -> text("Handoff offered — awaiting acceptance", "تم عرض التسليم — بانتظار القبول")
                            else -> text("Open unlocked order", "طلب مفتوح غير مقفل")
                        },
                        values = buildList {
                            add(recordValue(fieldLabel(LocalField.ORDER_ID), literal(order.orderId.value)))
                            add(recordValue(text("Exact payable", "المستحق الدقيق"), moneyText(order.payable)))
                            add(recordValue(text("Portions", "الأجزاء"), literal(order.selection.lines.size.toString())))
                            order.collectionId?.let { add(recordValue(fieldLabel(LocalField.COLLECTION_ID), literal(it.value))) }
                            order.handoffId?.let { add(recordValue(fieldLabel(LocalField.HANDOFF_ID), literal(it.value))) }
                        },
                        selectable = false,
                    )
                }
            }
        }
        if (access.installed.has(LocalReturnCaseReadCodecV1.QUERY)) {
            attemptSource(text("return claims", "مطالبات المرتجعات")) {
                val (reply, value) = returnCaseRead(access, LocalReturnCaseQueryV1.OwnWork(null))
                val work = value as? LocalReturnCaseReadResultV1.Work ?: unavailable()
                latestReply = reply
                if (work.nextAfter != null) truncatedAny = true
                work.cases.forEach { item ->
                    records += LocalRecord(
                        reference = LocalRecordReference(LocalRecordKind.EXCEPTION, item.caseId, item.revision),
                        title = text("Open return / remedy claim", "مطالبة مرتجع أو معالجة مفتوحة"),
                        status = returnCaseStage(item.stage),
                        values = buildList {
                            add(recordValue(text("Case ID", "معرف المطالبة"), literal(item.caseId.value)))
                            item.saleId?.let { add(recordValue(fieldLabel(LocalField.SALE_ID), literal(it.value))) }
                            item.ordinaryAssessment?.let {
                                add(recordValue(text("Ordinary assessment", "تقييم المعالجة العادية"), literal(it.name)))
                            }
                            item.route?.let { add(recordValue(text("Review route", "مسار المراجعة"), literal(it))) }
                        },
                        selectable = false,
                    )
                }
            }
        }
    }

    access.checkCurrent()

    if (succeededSources == 0) {
        if (deniedSources.isNotEmpty() && unavailableSources.isEmpty()) {
            throw GatewayFailure(LocalServiceProblem.DENIED)
        }
        if (unavailableSources.isNotEmpty()) {
            throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
        }
        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }

    val selectedId = query.reference?.id
    val filteredRecords = records.filter { record ->
        val matchesRef = selectedId == null || record.reference.id == selectedId
        val matchesText = freeTextFilter == null || record.matchesExceptionSearch(freeTextFilter)
        matchesRef && matchesText
    }

    val noticeEn = buildString {
        append("Supervisor exceptions & reconciliation (")
        append(filteredRecords.size)
        append(" item(s) shown across ")
        append(succeededSources)
        append(" authorized source(s)).")
        if (truncatedAny) {
            append(" Bounded window reached on one or more sources; inspect Reports or the owning workspace for complete pages.")
        }
        if (deniedSources.isNotEmpty()) {
            append(" Not authorized for: ")
            append(deniedSources.joinToString(", ") { it.english })
            append(" (omitted; never treated as zero).")
        }
        if (unavailableSources.isNotEmpty()) {
            append(" Temporarily unavailable: ")
            append(unavailableSources.joinToString(", ") { it.english })
            append(".")
        }
        append(" Use the physical reconciliation panel below for supervisor payment/refund review and pending operation recovery.")
        latestReply?.let { append(" "); append(readCut(it).english) }
    }
    val noticeAr = buildString {
        append("استثناءات المشرف والتسوية (")
        append(filteredRecords.size)
        append(" بند معروض من ")
        append(succeededSources)
        append(" مصدر مصرح به).")
        if (truncatedAny) {
            append(" تم بلوغ الحد المحدد لصفحات أحد المصادر؛ راجع التقارير أو المسار المعني للصفحات الكاملة.")
        }
        if (deniedSources.isNotEmpty()) {
            append(" غير مصرح بقراءة: ")
            append(deniedSources.joinToString("، ") { it.arabic })
            append(" (لم تُعرض ولم تُفترض صفرية).")
        }
        if (unavailableSources.isNotEmpty()) {
            append(" غير متاح مؤقتًا: ")
            append(unavailableSources.joinToString("، ") { it.arabic })
            append(".")
        }
        append(" استخدم لوحة التسوية الفعلية أدناه لمراجعة المشرف للمدفوعات والمرتجعات واسترداد العمليات المعلقة.")
        latestReply?.let { append(" "); append(readCut(it).arabic) }
    }

    return LocalWorkflowPage(
        workflow = LocalWorkflow.EXCEPTIONS,
        records = filteredRecords,
        forms = emptyList(),
        notice = text(noticeEn.take(2048), noticeAr.take(2048)),
    )
}

private suspend fun readBoundedReportSection(
    access: GatewayAccess,
    section: LocalBranchReportSectionV1,
    maxPages: Int = 4,
): BoundedReportOutcome {
    val profile = currentReportProfile(section)
    val rows = mutableListOf<LocalBranchReportRowV1>()
    var after: DomainId? = null
    var expectedRevision: Revision? = null
    var lastReply: ReadReply.Data? = null
    var truncated = false

    for (pageIndex in 0 until maxPages) {
        val reply = access.read(
            LocalBranchReportReadCodec.request(
                LocalBranchReportQueryV1(
                    section = section,
                    after = after,
                    limit = 5,
                    delivery = LocalBranchReportDeliveryV1.VIEW,
                    profile = profile,
                ),
            ),
        )
        if (expectedRevision != null && reply.branchRevision != expectedRevision) {
            // Never combine rows across different branch revisions; keep consistent prefix only.
            truncated = true
            break
        }
        expectedRevision = reply.branchRevision
        lastReply = reply
        val page = LocalBranchReportReadCodec.decode(reply.payload) as? LocalBranchReportResultV1.Page ?: unavailable()
        if (page.section != section || page.profile != profile || page.delivery != LocalBranchReportDeliveryV1.VIEW ||
            page.after != after || page.rows.size > 5) unavailable()
        validateBranchReportRows(section, page.rows, reply.observedAt, profile)
        val ids = page.rows.map { it.id.value }
        if (ids != ids.distinct().sorted()) unavailable()
        if (after != null && ids.any { it <= after.value }) unavailable()
        rows += page.rows
        val next = page.nextAfter
        if (next != null && next != page.rows.lastOrNull()?.id) unavailable()
        if (next == null) {
            truncated = false
            break
        }
        after = next
        if (pageIndex == maxPages - 1) {
            truncated = true
        }
    }
    return BoundedReportOutcome(rows, truncated, expectedRevision, lastReply)
}

private fun LocalBranchReportRowV1.metricAmount(metric: LocalBranchReportMetricV1): Money? =
    amounts.firstOrNull { it.metric == metric }?.amount

private fun LocalRecord.matchesExceptionSearch(needle: String): Boolean {
    if (reference.id.value.lowercase().contains(needle)) return true
    if (title.english.lowercase().contains(needle) || title.arabic.lowercase().contains(needle)) return true
    if (status?.english?.lowercase()?.contains(needle) == true || status?.arabic?.lowercase()?.contains(needle) == true) return true
    return values.any { v ->
        v.label.english.lowercase().contains(needle) ||
            v.label.arabic.lowercase().contains(needle) ||
            v.value.english.lowercase().contains(needle) ||
            v.value.arabic.lowercase().contains(needle)
    }
}
