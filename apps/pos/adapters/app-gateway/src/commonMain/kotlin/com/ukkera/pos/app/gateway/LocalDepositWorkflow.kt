package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.sales.DepositEntitlement
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import kotlinx.coroutines.CancellationException

/**
 * Receipt-linked refundable container deposits (LF-CAT-11, CAT-10).
 * The Master alone decides eligibility from the exact signed SKU publication captured on the paid
 * sale, the actor's current grant, and their OPEN drawer session. Client state never grants
 * authority; collected cash is a drawer liability (never sales), and container refunds are actual
 * cash payouts with no stored value or credit.
 */
internal fun depositCollectForm(access: GatewayAccess, saleId: DomainId, portionId: DomainId? = null): LocalActionForm? {
    if (!access.installed.has(LocalDepositCodec.COMMAND) || !access.allow(LocalAction.DEPOSIT_COLLECT)) return null
    return form(LocalAction.DEPOSIT_COLLECT, listOf(
        newIdField(LocalField.DEPOSIT_ID),
        idField(LocalField.SALE_ID, saleId),
        idField(LocalField.PORTION_ID, portionId, readOnly = portionId != null),
        idField(LocalField.SESSION_ID, null, readOnly = false),
        scalar(LocalField.EXPECTED_SESSION_REVISION, LocalInputKind.INTEGER, maximum = 19),
        scalar(LocalField.CONTAINERS, LocalInputKind.INTEGER, maximum = 6, help = text(
            "Whole containers leaving with the customer (1–${DepositEntitlement.MAX_CONTAINERS}).",
            "عدد العبوات الكاملة المغادرة مع العميل (1–${DepositEntitlement.MAX_CONTAINERS}).")),
        newIdField(LocalField.EVIDENCE_ID),
        instantField(LocalField.OCCURRED_AT)),
        text("Collect container deposit into your own OPEN drawer session. Deposit terms come solely from the exact signed SKU publication captured on the paid sale; collected cash is a refundable drawer liability, not sales revenue.",
            "حصّل تأمين العبوات إلى جلستك النقدية المفتوحة. تُؤخذ شروط التأمين فقط من منشور الصنف الموقع المحفوظ مع البيع المدفوع؛ والنقدية المحصلة التزام قابل للاسترداد بالدرج وليست إيراد مبيعات."))
}

internal fun depositReturnForm(access: GatewayAccess, deposit: LocalDepositViewV1): LocalActionForm? {
    val remaining = deposit.containers - deposit.returned
    if (!access.installed.has(LocalDepositCodec.COMMAND) || remaining <= 0L ||
        !access.allow(LocalAction.DEPOSIT_RETURN, deposit.id)) return null
    return form(LocalAction.DEPOSIT_RETURN, listOf(
        idField(LocalField.DEPOSIT_ID, deposit.id),
        revisionField(LocalField.EXPECTED_REVISION, deposit.revision),
        idField(LocalField.SESSION_ID, null, readOnly = false),
        scalar(LocalField.EXPECTED_SESSION_REVISION, LocalInputKind.INTEGER, maximum = 19),
        newIdField(LocalField.RETURN_ID),
        scalar(LocalField.CONTAINERS, LocalInputKind.INTEGER, LocalScalarValue.Integer(remaining), maximum = 6, help = text(
            "Whole containers physically returned now (1–$remaining).",
            "عدد العبوات الكاملة المرتجعة فعليًا الآن (1–$remaining).")),
        newIdField(LocalField.EVIDENCE_ID),
        instantField(LocalField.OCCURRED_AT)),
        text("Refund deposit cash from your own OPEN drawer session for physically returned containers. At most the remaining unreturned containers can be refunded; no credit or stored value is created.",
            "اردد نقدية التأمين من جلستك النقدية المفتوحة مقابل العبوات المرتجعة فعليًا. يمكن رد ما لا يتجاوز العبوات المتبقية غير المرتجعة فقط؛ لا يُنشأ رصيد أو ائتمان."))
}

internal suspend fun saleDepositsRecords(access: GatewayAccess, saleId: DomainId, maxRecords: Int = 16): List<LocalRecord> {
    if (!access.installed.has(LocalDepositCodec.QUERY) ||
        !access.hasHint(Permission(SecurityAction.RETURN_RECEIPT_LOOKUP, PermissionVerb.PERFORM), saleId)) return emptyList()
    val deposits = mutableListOf<LocalDepositViewV1>()
    var after: DomainId? = null
    try {
        repeat(maxRecords) {
            val reply = access.read(LocalDepositCodec.request(LocalDepositQueryV1.Sale(saleId, after)))
            val page = LocalDepositCodec.page(reply.payload)
            if (page == LocalDepositPageV1.NotAvailable) return deposits.map(::depositSummaryRecord)
            val salePage = page as? LocalDepositPageV1.Sale ?: unavailable()
            if (salePage.saleId != saleId) unavailable()
            val next = salePage.deposits.singleOrNull() ?: return deposits.map(::depositSummaryRecord)
            if (next.saleId != saleId || after != null && next.id.value <= after.value) unavailable()
            deposits += next
            after = salePage.nextAfter ?: return deposits.map(::depositSummaryRecord)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: GatewayFailure) {
        if (failure.problem == LocalServiceProblem.SESSION_ENDED) throw failure
        return deposits.map(::depositSummaryRecord)
    } catch (_: Exception) {
        return deposits.map(::depositSummaryRecord)
    }
    return deposits.map(::depositSummaryRecord)
}

internal suspend fun depositDetailWorkflow(access: GatewayAccess, query: LocalWorkflowQuery, depositId: DomainId): LocalWorkflowPage {
    if (!access.installed.has(LocalDepositCodec.QUERY)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    if (query.cursor != null) invalid()
    val reply = access.read(LocalDepositCodec.request(LocalDepositQueryV1.Deposit(depositId)))
    val page = LocalDepositCodec.page(reply.payload)
    if (page == LocalDepositPageV1.NotAvailable) return returnNotAvailable(query.workflow)
    val value = (page as? LocalDepositPageV1.Deposit)?.deposit ?: unavailable()
    if (value.id != depositId || value.containers !in 1..DepositEntitlement.MAX_CONTAINERS ||
        value.returned !in 0..value.containers) unavailable()
    val records = listOf(
        LocalRecord(LocalRecordReference(LocalRecordKind.SALE, value.saleId), text("Original receipt", "الإيصال الأصلي")),
        depositDetailRecord(value),
    ) + value.refunds.map(::depositRefundRecord)
    return LocalWorkflowPage(query.workflow, records, listOfNotNull(depositReturnForm(access, value)), text(
        "Container deposit liability record only, never sales revenue. Refunds pay actual cash from an OPEN drawer for physically returned containers. ${readCut(reply).english}",
        "سجل التزام تأمين عبوات فقط، وليس إيراد مبيعات. تصرف عمليات الرد نقدية فعلية من درج مفتوح مقابل العبوات المرتجعة فعليًا. ${readCut(reply).arabic}"))
}

internal suspend fun prepareDeposit(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    if (intent.lines.isNotEmpty() || intent.lineField != null) invalid()
    val input = InputValues(intent.values)
    val containers = input.integer(LocalField.CONTAINERS)
    if (containers !in 1..DepositEntitlement.MAX_CONTAINERS) invalid(LocalField.CONTAINERS)
    val request: LocalDepositRequestV1 = when (intent.action) {
        LocalAction.DEPOSIT_COLLECT -> LocalDepositRequestV1.Collect(
            depositId = input.id(LocalField.DEPOSIT_ID),
            saleId = input.id(LocalField.SALE_ID),
            portionId = input.id(LocalField.PORTION_ID),
            sessionId = input.id(LocalField.SESSION_ID),
            expectedSessionRevision = input.revision(LocalField.EXPECTED_SESSION_REVISION),
            containers = containers,
            evidence = input.cashEvidence(),
        )
        LocalAction.DEPOSIT_RETURN -> LocalDepositRequestV1.Refund(
            depositId = input.id(LocalField.DEPOSIT_ID),
            expectedDepositRevision = input.revision(LocalField.EXPECTED_REVISION),
            sessionId = input.id(LocalField.SESSION_ID),
            expectedSessionRevision = input.revision(LocalField.EXPECTED_SESSION_REVISION),
            refundId = input.id(LocalField.RETURN_ID),
            containers = containers,
            evidence = input.cashEvidence(),
        )
        else -> invalid()
    }
    input.finish()
    access.requireAction(intent.action, depositActionTarget(request))
    return MutationRequest(intent.operationId, LocalDepositCodec.COMMAND, LocalDepositCodec.encode(request))
}

internal fun depositActionTarget(request: LocalDepositRequestV1): DomainId = when (request) {
    is LocalDepositRequestV1.Collect -> request.sessionId
    is LocalDepositRequestV1.Refund -> request.depositId
}

internal fun depositSummary(request: MutationRequest): List<LocalRecordValue> {
    if (request.command != LocalDepositCodec.COMMAND) unavailable()
    return when (val value = LocalDepositCodec.decode(request.payload)) {
        is LocalDepositRequestV1.Collect -> listOf(
            recordValue(fieldLabel(LocalField.DEPOSIT_ID), literal(value.depositId.value)),
            recordValue(fieldLabel(LocalField.SALE_ID), literal(value.saleId.value)),
            recordValue(fieldLabel(LocalField.PORTION_ID), literal(value.portionId.value)),
            recordValue(fieldLabel(LocalField.SESSION_ID), literal(value.sessionId.value)),
            recordValue(fieldLabel(LocalField.CONTAINERS), literal(value.containers.toString())),
            recordValue(fieldLabel(LocalField.EVIDENCE_ID), literal(value.evidence.evidenceId.value)),
            recordValue(fieldLabel(LocalField.OCCURRED_AT), literal(value.evidence.occurredAt.canonicalString())),
            recordValue(text("Effect", "الأثر"), text(
                "Drawer deposit liability collection only — never sales revenue. Keep the original operation ID after any uncertain reply.",
                "تحصيل التزام تأمين بالدرج فقط — ليس إيراد مبيعات أبدًا. احتفظ بمعرف العملية الأصلي بعد أي رد غير محسوم.")))
        is LocalDepositRequestV1.Refund -> listOf(
            recordValue(fieldLabel(LocalField.DEPOSIT_ID), literal(value.depositId.value)),
            recordValue(fieldLabel(LocalField.RETURN_ID), literal(value.refundId.value)),
            recordValue(fieldLabel(LocalField.SESSION_ID), literal(value.sessionId.value)),
            recordValue(fieldLabel(LocalField.CONTAINERS), literal(value.containers.toString())),
            recordValue(fieldLabel(LocalField.EVIDENCE_ID), literal(value.evidence.evidenceId.value)),
            recordValue(fieldLabel(LocalField.OCCURRED_AT), literal(value.evidence.occurredAt.canonicalString())),
            recordValue(text("Effect", "الأثر"), text(
                "Actual cash payout for physically returned containers from your OPEN drawer. Do not repeat after an uncertain reply — keep the original operation ID.",
                "صرف نقدي فعلي مقابل العبوات المرتجعة فعليًا من درحك المفتوح. لا تكرر بعد رد غير محسوم — احتفظ بمعرف العملية الأصلي.")))
    }
}

internal fun depositRequestValid(request: MutationRequest, action: LocalAction): Boolean {
    if (request.actionApprovalId != null || LocalDepositCodec.normalize(request.payload) != request.payload) return false
    return when (LocalDepositCodec.decode(request.payload)) {
        is LocalDepositRequestV1.Collect -> action == LocalAction.DEPOSIT_COLLECT
        is LocalDepositRequestV1.Refund -> action == LocalAction.DEPOSIT_RETURN
    }
}

/** The definite kernel decision survives a failed detail decoder; never replace the saved identity. */
internal fun depositRecorded(entry: StoredClientIntentV1, reply: MutationReply.Recorded): LocalOperationResult.Recorded {
    val decision = if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    var record: LocalRecord? = null
    val message = try {
        val saved = entry.request()
        if (reply.operationId != entry.operationId || !actionMatches(entry.localAction, saved) ||
            entry.localAction !in depositActions) unavailable()
        val request = LocalDepositCodec.decode(saved.payload)
        when (val result = LocalDepositCodec.result(reply.result)) {
            is LocalDepositResultV1.Recorded -> {
                if (!reply.committed) unavailable()
                val deposit = result.deposit
                when (request) {
                    is LocalDepositRequestV1.Collect -> {
                        if (deposit.id != request.depositId || deposit.saleId != request.saleId || deposit.portionId != request.portionId) unavailable()
                        record = depositSummaryRecord(deposit)
                        val collected = depositMoney(deposit.amountPerContainer, deposit.containers)
                        text("Collected container deposit of ${moneyText(collected).english} for ${deposit.containers} container(s). Drawer session revision is now ${result.sessionRevision.value}.",
                            "تم تحصيل تأمين عبوات بقيمة ${moneyText(collected).arabic} لعدد ${deposit.containers} عبوة. مراجعة الجلسة النقدية الآن ${result.sessionRevision.value}.")
                    }
                    is LocalDepositRequestV1.Refund -> {
                        if (deposit.id != request.depositId) unavailable()
                        record = depositSummaryRecord(deposit)
                        val refunded = depositMoney(deposit.amountPerContainer, request.containers)
                        val remaining = deposit.containers - deposit.returned
                        text("Refunded ${moneyText(refunded).english} for ${request.containers} returned container(s). Remaining unreturned containers: $remaining. Drawer session revision is now ${result.sessionRevision.value}.",
                            "تم رد ${moneyText(refunded).arabic} مقابل ${request.containers} عبوة مرتجعة. العبوات المتبقية غير المرتجعة: $remaining. مراجعة الجلسة النقدية الآن ${result.sessionRevision.value}.")
                    }
                }
            }
            is LocalDepositResultV1.Refused -> {
                if (reply.committed) unavailable()
                depositRefusalText(result.reason)
            }
        }
    } catch (_: Exception) {
        record = null
        text("The master recorded a ${if (reply.committed) "committed" else "rejected"} container-deposit operation, but its details cannot be displayed. Keep the original operation ID; do not repeat it.",
            "سجل الجهاز الرئيسي عملية تأمين عبوات ${if (reply.committed) "مثبتة" else "مرفوضة"}، لكن لا يمكن عرض تفاصيلها. احتفظ بمعرف العملية الأصلي؛ لا تكررها.")
    }
    return LocalOperationResult.Recorded(reply.operationId, decision, message, record, reply.replayed)
}

internal fun depositRefusalText(reason: LocalDepositRefusalV1): LocalText = when (reason) {
    LocalDepositRefusalV1.NOT_AVAILABLE -> text(
        "Refused: the sale, portion, deposit or cash session is not available. Nothing changed.",
        "رُفض: البيع أو الجزء أو التأمين أو الجلسة النقدية غير متاحة. لم يتغير شيء.")
    LocalDepositRefusalV1.NO_DEPOSIT_TERMS -> text(
        "Refused: the signed SKU publication captured on this sale carries no container deposit terms. Nothing changed.",
        "رُفض: منشور الصنف الموقع المحفوظ مع هذا البيع لا يتضمن شروط تأمين عبوات. لم يتغير شيء.")
    LocalDepositRefusalV1.STALE -> text(
        "Refused: the deposit or cash session changed since it was read. Reload before trying a new operation.",
        "رُفض: تغير التأمين أو الجلسة النقدية منذ القراءة. أعد التحميل قبل محاولة عملية جديدة.")
    LocalDepositRefusalV1.DUPLICATE -> text(
        "Refused: that deposit, portion deposit or refund identity is already recorded.",
        "رُفض: معرف التأمين أو تأمين هذا الجزء أو معرف الرد مسجل بالفعل.")
    LocalDepositRefusalV1.NOT_CUSTODIAN -> text(
        "Refused: only the custodian of the OPEN drawer session may collect or refund this container deposit.",
        "رُفض: لا يجوز إلا لأمين الجلسة النقدية المفتوحة تحصيل تأمين العبوات أو رده.")
    LocalDepositRefusalV1.SESSION_NOT_OPEN -> text(
        "Refused: the selected cash session is not OPEN. Open your drawer session first.",
        "رُفض: الجلسة النقدية المختارة ليست مفتوحة. افتح جلستك النقدية أولًا.")
    LocalDepositRefusalV1.CONTAINERS_EXCEEDED -> text(
        "Refused: requested containers exceed the eligible sold or remaining unreturned count. Nothing changed.",
        "رُفض: عدد العبوات المطلوب يتجاوز العدد المؤهل المبيع أو المتبقي غير المرتجع. لم يتغير شيء.")
    LocalDepositRefusalV1.INSUFFICIENT_DRAWER_CASH -> text(
        "Refused: insufficient available cash in the drawer session to refund those containers.",
        "رُفض: النقدية المتاحة في الجلسة النقدية غير كافية لرد قيمة هذه العبوات.")
    LocalDepositRefusalV1.CURRENCY_MISMATCH -> text(
        "Refused: the deposit currency does not match the drawer session currency.",
        "رُفض: عملة التأمين لا تطابق عملة الجلسة النقدية.")
    LocalDepositRefusalV1.CAPACITY_REQUIRED -> text(
        "Refused: the bounded deposit or refund history capacity for this record has been reached.",
        "رُفض: تم بلوغ السعة المحدودة لسجل التأمينات أو عمليات الرد لهذا المستند.")
    LocalDepositRefusalV1.NOT_AUTHORIZED -> text(
        "Refused: current master authorization is required for this container-deposit action.",
        "رُفض: تتطلب عملية تأمين العبوات هذه صلاحية حالية من الجهاز الرئيسي.")
    LocalDepositRefusalV1.INVALID -> text(
        "Refused: invalid container-deposit input or state. Nothing changed.",
        "رُفض: مدخلات أو حالة غير صالحة لتأمين العبوات. لم يتغير شيء.")
}

private fun depositSummaryRecord(deposit: LocalDepositViewV1): LocalRecord {
    val remaining = deposit.containers - deposit.returned
    val collected = depositMoney(deposit.amountPerContainer, deposit.containers)
    val refunded = depositMoney(deposit.amountPerContainer, deposit.returned)
    val outstanding = depositMoney(deposit.amountPerContainer, remaining)
    return LocalRecord(
        LocalRecordReference(LocalRecordKind.DEPOSIT, deposit.id, deposit.revision, deposit.saleId),
        text("Container deposit", "تأمين عبوات"),
        depositStatusLabel(deposit),
        listOf(
            recordValue(fieldLabel(LocalField.PORTION_ID), literal(deposit.portionId.value)),
            recordValue(text("Containers (collected / returned / remaining)", "العبوات (محصل / مرتجع / متبقي)"),
                literal("${deposit.containers} / ${deposit.returned} / $remaining")),
            recordValue(text("Amount per container", "القيمة لكل عبوة"), moneyText(deposit.amountPerContainer)),
            recordValue(text("Deposit collected · liability", "التأمين المحصل · التزام"), moneyText(collected)),
            recordValue(text("Deposit refunded", "التأمين المردود"), moneyText(refunded)),
            recordValue(text("Deposit outstanding", "التأمين القائم"), moneyText(outstanding)),
        ),
        selectable = true,
    )
}

private fun depositDetailRecord(deposit: LocalDepositViewV1): LocalRecord {
    val remaining = deposit.containers - deposit.returned
    val collected = depositMoney(deposit.amountPerContainer, deposit.containers)
    val refunded = depositMoney(deposit.amountPerContainer, deposit.returned)
    val outstanding = depositMoney(deposit.amountPerContainer, remaining)
    return LocalRecord(
        LocalRecordReference(LocalRecordKind.DEPOSIT, deposit.id, deposit.revision, deposit.saleId),
        text("Recorded container deposit", "تأمين العبوات المسجل"),
        depositStatusLabel(deposit),
        listOf(
            recordValue(fieldLabel(LocalField.DEPOSIT_ID), literal(deposit.id.value)),
            recordValue(fieldLabel(LocalField.SALE_ID), literal(deposit.saleId.value)),
            recordValue(fieldLabel(LocalField.PORTION_ID), literal(deposit.portionId.value)),
            recordValue(fieldLabel(LocalField.SKU_ID), literal(deposit.skuId.value)),
            recordValue(fieldLabel(LocalField.SESSION_ID), literal(deposit.sessionId.value)),
            recordValue(text("Containers (collected / returned / remaining)", "العبوات (محصل / مرتجع / متبقي)"),
                literal("${deposit.containers} / ${deposit.returned} / $remaining")),
            recordValue(text("Amount per container", "القيمة لكل عبوة"), moneyText(deposit.amountPerContainer)),
            recordValue(text("Deposit collected · liability, not sales", "التأمين المحصل · التزام وليس مبيعات"), moneyText(collected)),
            recordValue(text("Deposit refunded · actual cash payout", "التأمين المردود · صرف نقدي فعلي"), moneyText(refunded)),
            recordValue(text("Deposit outstanding · refundable liability", "التأمين القائم · التزام قابل للاسترداد"), moneyText(outstanding)),
        ),
        selectable = false,
    )
}

private fun depositRefundRecord(refund: LocalDepositRefundV1): LocalRecord = LocalRecord(
    LocalRecordReference(LocalRecordKind.PAYMENT, refund.refundId),
    text("Container deposit refund", "رد تأمين عبوات"),
    moneyText(refund.amount),
    listOf(
        recordValue(fieldLabel(LocalField.CONTAINERS), literal(refund.containers.toString())),
        recordValue(fieldLabel(LocalField.SESSION_ID), literal(refund.sessionId.value)),
        recordValue(fieldLabel(LocalField.OCCURRED_AT), literal(refund.recordedAt.canonicalString())),
    ),
    selectable = false,
)

private fun depositStatusLabel(deposit: LocalDepositViewV1): LocalText = when {
    deposit.returned == 0L -> text("Held · unreturned containers", "محتجز · عبوات غير مرتجعة")
    deposit.returned < deposit.containers -> text("Partially returned", "مرتجع جزئيًا")
    else -> text("Fully returned · refunded", "مرتجع بالكامل · تم الرد")
}

private fun depositMoney(perContainer: Money, count: Long): Money =
    Money(perContainer.currency, perContainer.minor * count)
