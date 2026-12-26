package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CancellationException

/** Legal intake, original receipt lookup and financial visibility are distinct production reads. */
internal suspend fun returnCaseWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    if (query.search.startsWith("manager:")) return managerReturnCaseWorkflow(access, query)
    if (query.search.startsWith("reassign:")) return reassignReturnCaseWorkflow(access, query)
    if (query.reference?.kind in customerReceiptRecordKinds || isCustomerReceiptSearch(query.search)) return customerReceiptWorkflow(access, query)
    if (query.reference?.kind in immutableDocumentRecordKinds || isImmutableDocumentSearch(query.search)) return immutableDocumentWorkflow(access, query)
    val section = query.returns?.section ?: invalid()
    val ref = query.reference
    if (ref?.kind == LocalRecordKind.RETURN_CASE_HISTORY) {
        requireCaseReference(ref)
        return returnCaseHistory(access, query, ref.id)
    }
    if (ref?.kind == LocalRecordKind.RETURN_FINANCE) {
        val caseId = ref.parentId ?: invalid()
        if (ref.revision != null) invalid()
        return returnCaseFinance(access, query, caseId, ref.id)
    }
    if (ref?.kind == LocalRecordKind.RETURN_STOCK) {
        val caseId = ref.parentId ?: invalid()
        if (ref.revision != null) invalid()
        return returnStockWorkflow(access, query, caseId, ref.id)
    }
    if (ref?.kind == LocalRecordKind.DEPOSIT) {
        return depositDetailWorkflow(access, query, ref.id)
    }
    if (ref?.kind in setOf(LocalRecordKind.SALE, LocalRecordKind.RETURN_RECEIPT_PORTION) ||
        ref == null && section == LocalReturnSection.RECEIPTS) return returnReceiptWorkflow(access, query)
    if (ref != null) requireCaseReference(ref)
    val id = ref?.id ?: query.search.trim().takeIf { it.isNotEmpty() }?.let(::searchedId)
    if (id != null) {
        if (query.cursor != null) invalid()
        return returnCaseDetails(access, query, id)
    }
    val page = returnPageCursor(query.cursor, "return-cases")
    val after = page?.after?.let(::searchedId)
    val (reply, value) = returnCaseRead(access, LocalReturnCaseQueryV1.OwnWork(after))
    val work = value as? LocalReturnCaseReadResultV1.Work ?: unavailable()
    val ids = work.cases.map { it.caseId }
    if (work.cases.size > 10 || ids != ids.distinct().sortedBy { it.value } ||
        after != null && ids.any { it.value <= after.value } ||
        work.indexRevision == null && (ids.isNotEmpty() || work.nextAfter != null) ||
        work.nextAfter != null && (ids.isEmpty() || work.nextAfter != ids.last())) unavailable()
    if (page != null && page.revision != work.indexRevision) returnRestart()
    return LocalWorkflowPage(query.workflow, work.cases.map(::returnCaseSummaryRecord),
        listOfNotNull(returnIntakeForm(access)), text(
            "Your retained remedy cases. A pending or ordinary-ineligible assessment does not erase other rights. Intake does not reserve entitlement, receive stock or pay a refund. ${readCut(reply).english}",
            "مطالبات المعالجة المحفوظة الخاصة بك. التقييم المعلق أو عدم أهلية المعالجة العادية لا يمحو الحقوق الأخرى. التسجيل لا يحجز استحقاقًا أو يستلم مخزونًا أو يصرف مبلغًا. ${readCut(reply).arabic}"),
        work.nextAfter?.let { returnPageCursor("return-cases", work.indexRevision ?: unavailable(), it.value) })
}

internal suspend fun returnCaseRead(access: GatewayAccess, query: LocalReturnCaseQueryV1): Pair<ReadReply.Data, LocalReturnCaseReadResultV1> {
    val reply = access.read(LocalReturnCaseReadCodecV1.request(query))
    val value = LocalReturnCaseReadCodecV1.decode(reply.payload)
    if (value == LocalReturnCaseReadResultV1.CapacityRequired) throw GatewayFailure(LocalServiceProblem.RETURN_CAPACITY_REQUIRED)
    return reply to value
}

internal suspend fun returnCaseRead(access: GatewayAccess, id: DomainId): LocalReturnCaseViewV1? {
    val (_, result) = returnCaseRead(access, LocalReturnCaseQueryV1.Case(id))
    return decodeValidatedReturnCaseView(id, result)
}

internal suspend fun managerReturnCaseRead(access: GatewayAccess, id: DomainId): LocalReturnCaseViewV1? {
    val (_, result) = returnCaseRead(access, LocalReturnCaseQueryV1.ManagerCase(id))
    return decodeValidatedReturnCaseView(id, result)
}

private fun decodeValidatedReturnCaseView(id: DomainId, result: LocalReturnCaseReadResultV1): LocalReturnCaseViewV1? {
    if (result == LocalReturnCaseReadResultV1.NotAvailable) return null
    val value = (result as? LocalReturnCaseReadResultV1.Case)?.value ?: unavailable()
    if (value.summary.caseId != id || value.eventCount !in 1..LocalReturnCaseProfileV1.MAX_EVENTS ||
        value.summary.revision.value != value.eventCount - 1L ||
        value.summary.saleId != value.binding?.saleId || value.summary.portionId != value.binding?.portionId ||
        value.summary.decisionOperationId != value.decision?.operationId ||
        value.summary.ordinaryAssessment != value.decision?.outcome) unavailable()
    when (value.summary.stage) {
        LocalReturnCaseStageV1.PENDING -> if (value.qualifiedClaimRevision != null ||
            value.summary.acceptedReturnId != null || value.decision?.outcome == LocalReturnOrdinaryAssessmentV1.ELIGIBLE) unavailable()
        LocalReturnCaseStageV1.BOUND_UNACCEPTED -> if (value.binding == null || value.qualifiedClaimRevision != Revision(0) ||
            value.summary.acceptedReturnId != null || value.decision?.outcome != LocalReturnOrdinaryAssessmentV1.ELIGIBLE) unavailable()
        LocalReturnCaseStageV1.ACCEPTED_DISPOSITION_PENDING -> if (value.binding == null || value.qualifiedClaimRevision != Revision(1) ||
            value.summary.acceptedReturnId == null || value.decision?.outcome != LocalReturnOrdinaryAssessmentV1.ELIGIBLE) unavailable()
    }
    value.decision?.let { requireOrdinaryDecision(value, it) }
    return value
}

private fun requireOrdinaryDecision(value: LocalReturnCaseViewV1, decision: LocalReturnCaseDecisionViewV1) {
    if (decision.outcome == LocalReturnOrdinaryAssessmentV1.ELIGIBLE &&
        (value.facts.claimedReason != LocalReturnClaimReasonV1.CHANGE_OF_MIND ||
            value.facts.requestedRemedy != LocalReturnRequestedRemedyV1.REFUND ||
            decision.ordinaryInspection?.condition != LocalReturnInspectionConditionV1.UNCHANGED ||
            decision.ordinaryTiming?.status != LocalReturnCommercialWindowStatusV1.WITHIN ||
            decision.policyId == null || decision.policyRevision == null || decision.salePromiseCaptureId == null ||
            decision.applicableRightsIds.isEmpty() || decision.applicableRightsIds.distinct() != decision.applicableRightsIds ||
            decision.customerReceiptIds.size != 1)) unavailable()
    decision.ordinaryTiming?.let { timing ->
        if (value.facts.claimedReason != LocalReturnClaimReasonV1.CHANGE_OF_MIND ||
            value.facts.requestedRemedy != LocalReturnRequestedRemedyV1.REFUND ||
            decision.ordinaryInspection == null || timing.submissionOperationId != value.originalOperationId ||
            timing.submittedAt != value.summary.recordedAt || timing.receiptEventId !in decision.customerReceiptIds ||
            decision.customerReceivedAt != timing.receivedAt || decision.receiptTimeZoneId != timing.receiptTimeZoneId ||
            decision.outcome == LocalReturnOrdinaryAssessmentV1.INELIGIBLE ||
            decision.outcome == LocalReturnOrdinaryAssessmentV1.ELIGIBLE && timing.status != LocalReturnCommercialWindowStatusV1.WITHIN) unavailable()
    }
}

private suspend fun returnCaseDetails(access: GatewayAccess, query: LocalWorkflowQuery, id: DomainId): LocalWorkflowPage {
    val value = returnCaseRead(access, id) ?: return returnNotAvailable(query.workflow)
    val records = mutableListOf(returnCaseRecord(value))
    value.decision?.let { records += returnDecisionRecord(it) }
    records += LocalRecord(LocalRecordReference(LocalRecordKind.RETURN_CASE_HISTORY, id),
        text("Original case event history", "سجل أحداث المطالبة الأصلي"), values = listOf(
            recordValue(text("Retained events", "الأحداث المحفوظة"), literal(value.eventCount.toString()))))
    value.binding?.let { records += LocalRecord(LocalRecordReference(LocalRecordKind.SALE, it.saleId),
        text("Read original receipt / remaining entitlement", "قراءة الإيصال الأصلي والاستحقاق المتبقي")) }
    value.summary.acceptedReturnId?.let { records += LocalRecord(LocalRecordReference(LocalRecordKind.RETURN_FINANCE, it, parentId = id),
        text("Read actual refund obligations and attempts", "قراءة التزامات الرد والمحاولات الفعلية")) }
    value.summary.acceptedReturnId?.let { records += LocalRecord(LocalRecordReference(LocalRecordKind.RETURN_STOCK, it, parentId = id),
        text("Read separate original stock disposition", "قراءة التصرف المستقل بالمخزون الأصلي"),
        status = text("Acceptance and payout do not restock goods", "القبول والصرف لا يعيدان البضاعة للمخزون")) }
    var extra: LocalText? = null
    val forms = mutableListOf<LocalActionForm>()
    returnReceiptEvidenceForm(access, value)?.let(forms::add)
    // A secondary receipt/policy read cannot hide successfully read original legal facts.
    val binding = value.binding
    if (binding != null && value.summary.stage != LocalReturnCaseStageV1.ACCEPTED_DISPOSITION_PENDING) {
        try {
            val receipt = returnReceiptRead(access, binding.saleId, limit = 1)?.second
            if (receipt == null) {
                extra = text("Original receipt unavailable; claim retained without guessed rights.",
                    "الإيصال الأصلي غير متاح؛ تظل المطالبة محفوظة دون افتراض حقوق.")
                returnCaseDecisionForm(access, value, null)?.let(forms::add)
            }
            else returnCaseDecisionForm(access, value, receipt.entitlementRevision)?.let(forms::add)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) {
            if (failure.problem == LocalServiceProblem.SESSION_ENDED) throw failure
            extra = text("Receipt / decision preparation unavailable: ${failure.problem.name}. The case remains retained.",
                "إعداد الإيصال أو القرار غير متاح: ${failure.problem.name}. تظل المطالبة محفوظة.")
        } catch (_: Exception) {
            extra = text("Receipt / decision preparation unavailable. No entitlement or liability is assumed absent.",
                "إعداد الإيصال أو القرار غير متاح. لا يُفترض غياب الاستحقاق أو الالتزام.")
        }
    }
    return LocalWorkflowPage(query.workflow, records, forms, text(
        "Original assertions are immutable. Receipt evidence is not verified customer delivery. Qualification uses retained promises, applicable rights and actual receipt evidence; missing authority stays pending. Acceptance leaves disposition and payout separate. ${extra?.english.orEmpty()}",
        "الإفادات الأصلية ثابتة. إثبات الإيصال ليس تسليمًا مؤكدًا للعميل. يستخدم التأهيل الوعود المحفوظة والحقوق السارية وإثبات الاستلام الفعلي؛ ويظل معلقًا عند غياب المصدر المعتمد. يبقى التصرف بالمخزون والصرف منفصلين عن القبول. ${extra?.arabic.orEmpty()}"))
}

private suspend fun returnCaseHistory(access: GatewayAccess, query: LocalWorkflowQuery, id: DomainId): LocalWorkflowPage {
    val value = returnCaseRead(access, id) ?: return returnNotAvailable(query.workflow)
    val prefix = "return-events:${id.value}"
    val cursor = returnPageCursor(query.cursor, prefix)
    if (cursor != null && cursor.revision != value.summary.revision) returnRestart()
    val after = cursor?.after?.let { returnPageNumber(it, LocalReturnCaseProfileV1.MAX_EVENTS - 1) } ?: -1
    val (reply, result) = returnCaseRead(access, LocalReturnCaseQueryV1.Events(id, after, limit = 4))
    if (result == LocalReturnCaseReadResultV1.NotAvailable) return returnNotAvailable(query.workflow)
    val events = result as? LocalReturnCaseReadResultV1.Events ?: unavailable()
    if (events.caseId != id || events.events.size > 4 || events.events.map { it.operationId }.distinct().size != events.events.size ||
        events.events.withIndex().any { it.value.ordinal != after + it.index + 1 } ||
        events.events.any { it.ordinal >= value.eventCount }) unavailable()
    if (events.caseRevision != value.summary.revision) returnRestart()
    events.events.forEach { event -> event.decision?.let { requireOrdinaryDecision(value, it) } }
    val last = events.events.lastOrNull()?.ordinal
    if (last == null || events.nextAfterOrdinal != (if (last < value.eventCount - 1) last else null)) unavailable()
    return LocalWorkflowPage(query.workflow, listOf(returnCaseSummaryRecord(value.summary)) + events.events.map(::returnCaseEventRecord),
        emptyList(), readCut(reply), events.nextAfterOrdinal?.let { returnPageCursor(prefix, events.caseRevision, it.toString()) })
}

private suspend fun managerReturnCaseWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    val id = searchedId(query.search.removePrefix("manager:"))
    if (!access.hasHint(Permission(SecurityAction.ORDER_REASSIGN, PermissionVerb.PERFORM), id)) {
        throw GatewayFailure(LocalServiceProblem.DENIED)
    }
    val value = managerReturnCaseRead(access, id) ?: return returnNotAvailable(query.workflow)
    if (query.reference?.kind == LocalRecordKind.RETURN_CASE_HISTORY) {
        if (query.reference.id != id || query.reference.parentId != null || query.reference.revision != null) invalid()
        val prefix = "manager-return-events:${id.value}"
        val cursor = returnPageCursor(query.cursor, prefix)
        if (cursor != null && cursor.revision != value.summary.revision) returnRestart()
        val after = cursor?.after?.let { returnPageNumber(it, LocalReturnCaseProfileV1.MAX_EVENTS - 1) } ?: -1
        val (reply, result) = returnCaseRead(access, LocalReturnCaseQueryV1.ManagerEvents(id, after, limit = 4))
        if (result == LocalReturnCaseReadResultV1.NotAvailable) return returnNotAvailable(query.workflow)
        val events = result as? LocalReturnCaseReadResultV1.Events ?: unavailable()
        if (events.caseId != id || events.events.size > 4 || events.events.map { it.operationId }.distinct().size != events.events.size ||
            events.events.withIndex().any { it.value.ordinal != after + it.index + 1 } ||
            events.events.any { it.ordinal >= value.eventCount }) unavailable()
        if (events.caseRevision != value.summary.revision) returnRestart()
        events.events.forEach { event -> event.decision?.let { requireOrdinaryDecision(value, it) } }
        val last = events.events.lastOrNull()?.ordinal
        if (last == null || events.nextAfterOrdinal != (if (last < value.eventCount - 1) last else null)) unavailable()
        return LocalWorkflowPage(
            query.workflow,
            listOf(returnCaseSummaryRecord(value.summary).copy(selectable = false)) + events.events.map(::returnCaseEventRecord),
            emptyList(),
            readCut(reply),
            events.nextAfterOrdinal?.let { returnPageCursor(prefix, events.caseRevision, it.toString()) },
        )
    }
    if (query.cursor != null) invalid()
    query.reference?.let { if (it.kind != LocalRecordKind.RETURN_CASE || it.id != id) invalid() }
    val caseCard = returnCaseRecord(value).let { card ->
        val ownerVal = value.ownerId?.let { listOf(recordValue(text("Current case owner", "المالك الحالي للمطالبة"), literal(it.value))) }.orEmpty()
        card.copy(selectable = false, values = card.values + ownerVal)
    }
    val records = mutableListOf(caseCard)
    value.decision?.let { records += returnDecisionRecord(it) }
    records += LocalRecord(
        LocalRecordReference(LocalRecordKind.RETURN_CASE_HISTORY, id),
        text("Original case event history", "سجل أحداث المطالبة الأصلي"),
        values = listOf(recordValue(text("Retained events", "الأحداث المحفوظة"), literal(value.eventCount.toString()))),
    )
    return LocalWorkflowPage(
        query.workflow,
        records,
        emptyList(),
        text(
            "Read-only manager inspection of a branch return case. Use reassign:<caseId> to reassign an eligible pending case.",
            "مراجعة مدير للقراءة فقط لمطالبة مرتجع في الفرع. استخدم reassign:<caseId> لإعادة تعيين مطالبة معلقة مؤهلة.",
        ),
    )
}

private suspend fun reassignReturnCaseWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    if (query.cursor != null) invalid()
    val id = searchedId(query.search.removePrefix("reassign:"))
    query.reference?.let { if (it.kind != LocalRecordKind.RETURN_CASE || it.id != id) invalid() }
    access.requireAction(LocalAction.RETURN_CASE_REASSIGN, id)
    val value = managerReturnCaseRead(access, id)
    val ownerId = value?.ownerId
    if (value == null || ownerId == null || value.summary.stage != LocalReturnCaseStageV1.PENDING) {
        return LocalWorkflowPage(
            query.workflow,
            emptyList(),
            emptyList(),
            text(
                "No eligible pending return case is available for this authorized manager reassignment. No ownership has changed.",
                "لا تتوفر مطالبة مرتجع معلقة مؤهلة لهذا النقل المصرح به للمدير. لم تتغير الملكية.",
            ),
        )
    }
    val summary = returnCaseRecord(value).let { card ->
        card.copy(selectable = false, values = card.values + recordValue(fieldLabel(LocalField.PREVIOUS_OWNER_ID), literal(ownerId.value)))
    }
    val forms = if (access.allow(LocalAction.RETURN_CASE_REASSIGN, id)) {
        listOf(
            form(
                LocalAction.RETURN_CASE_REASSIGN,
                listOf(
                    idField(LocalField.CASE_ID, value.summary.caseId),
                    revisionField(LocalField.EXPECTED_CASE_REVISION, value.summary.revision),
                    idField(LocalField.PREVIOUS_OWNER_ID, ownerId),
                    idField(LocalField.RECIPIENT_ID),
                    scalar(
                        LocalField.REASON,
                        LocalInputKind.TEXT,
                        maximum = 128,
                        help = text(
                            "Explicit reassignment reason code: letters, digits, dot, underscore or hyphen. No spaces.",
                            "رمز صريح لسبب إعادة التعيين: حروف أو أرقام أو نقطة أو شرطة سفلية أو شرطة. دون مسافات.",
                        ),
                    ),
                    newIdField(LocalField.EVIDENCE_ID),
                    instantField(LocalField.OCCURRED_AT),
                ),
                text(
                    "The Master rechecks this exact return case, manager permission and active recipient before committing. Only current case ownership moves; original facts and intake timestamp never change.",
                    "يعيد الجهاز الرئيسي التحقق من مطالبة المرتجع وصلاحية المدير والموظف المستلم النشط قبل الحفظ. تنتقل ملكية المطالبة الحالية فقط؛ ولا تتغير الحقائق الأصلية أو وقت التسجيل.",
                ),
            ),
        )
    } else emptyList()
    return LocalWorkflowPage(
        query.workflow,
        listOf(summary),
        forms,
        text(
            "Explicit manager reassignment for a stuck pending return case only. Bound or accepted return cases retain their existing disposition and refund workflows.",
            "إعادة تعيين صريحة بواسطة المدير لمطالبة مرتجع معلقة فقط. تحتفظ المطالبات المربوطة أو المقبولة بمسارات التصرف والرد الخاصة بها.",
        ),
    )
}

internal fun returnNotAvailable(workflow: LocalWorkflow): LocalWorkflowPage = LocalWorkflowPage(workflow, emptyList(), emptyList(),
    text("This original record is not available to the current actor. This does not prove no claim, entitlement or refund is owed.",
        "هذا السجل الأصلي غير متاح للمستخدم الحالي. لا يثبت ذلك عدم وجود مطالبة أو استحقاق أو مبلغ واجب الرد."))

private fun requireCaseReference(ref: LocalRecordReference) {
    if (ref.kind !in setOf(LocalRecordKind.RETURN_CASE, LocalRecordKind.RETURN_CASE_HISTORY) || ref.parentId != null || ref.revision != null) invalid()
}

internal data class ReturnPageCursor(val revision: Revision, val after: String)
internal fun returnPageCursor(value: String?, prefix: String): ReturnPageCursor? {
    if (value == null) return null
    if (!value.startsWith("$prefix:")) invalid()
    val parts = value.removePrefix("$prefix:").split(':')
    if (parts.size != 2 || parts[1].isEmpty()) invalid()
    val revision = parts[0].toLongOrNull()?.takeIf { it >= 0 && it.toString() == parts[0] } ?: invalid()
    return ReturnPageCursor(Revision(revision), parts[1])
}
internal fun returnPageCursor(prefix: String, revision: Revision, after: String): String = "$prefix:${revision.value}:$after"
internal fun returnPageNumber(value: String, maximum: Int): Int = value.toIntOrNull()
    ?.takeIf { it in 0..maximum && it.toString() == value } ?: invalid()
internal fun returnRestart(): Nothing = throw GatewayFailure(LocalServiceProblem.RETURN_RESTART_REQUIRED)
