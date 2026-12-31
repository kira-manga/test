package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money

internal const val EXCHANGE_MAX_SLICES: Int = 16

/**
 * Exchange (RET-05/06/07) from an accepted return's finance page. The Master alone decides
 * eligibility: the replacement collection must be the current actor's normalized collection on
 * their OPEN drawer session and the offset must exactly settle what remains payable. The client
 * form never moves cash and never grants authority. Supports up to 16 obligation slices so
 * mixed-tender original payments can be offset in one atomic Master command.
 */
internal fun exchangeForm(access: GatewayAccess, value: LocalAcceptedReturnViewV1): LocalActionForm? {
    if (!access.installed.has(LocalExchangeCodec.COMMAND) || value.due.minor <= 0L ||
        !access.allow(LocalAction.RETURN_EXCHANGE_APPLY, value.returnId)) return null
    val dues = retailRefundDues(value)
    if (dues.isEmpty() || dues.any { it.unresolved }) return null
    val initialSlices = dues.take(EXCHANGE_MAX_SLICES).map { due ->
        LocalInputLine(
            due.originalPaymentId,
            listOf(
                LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(due.originalPaymentId)),
                LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal(fixedDecimal(due.amount.minor, due.amount.currency.fractionDigits))),
            ),
        )
    }
    val sliceLines = LocalFormField.Lines(
        LocalField.LINES,
        text("Original tender obligation slices (up to 16; set amount to 0 to omit a slice)", "شرائح التزامات وسائل الدفع الأصلية (حتى 16؛ اجعل المبلغ 0 لاستبعاد شريحة)"),
        listOf(
            idField(LocalField.SOURCE_ID, readOnly = false),
            idField(LocalField.PAYMENT_ID, readOnly = false),
            moneyField(LocalField.AMOUNT, currency = value.due.currency),
        ),
        maximumLines = EXCHANGE_MAX_SLICES,
        initialLines = initialSlices,
        allowBlankLines = false,
        allowDuplicateLines = false,
    )
    return form(LocalAction.RETURN_EXCHANGE_APPLY, listOf(
        idField(LocalField.RETURN_ID, value.returnId), idField(LocalField.SALE_ID, value.saleId),
        idField(LocalField.CASE_ID, value.claimId), revisionField(LocalField.EXPECTED_REVISION, value.revision),
        idField(LocalField.COLLECTION_ID, null, readOnly = false),
        scalar(LocalField.EXPECTED_COLLECTION_REVISION, LocalInputKind.INTEGER, maximum = 19),
        sliceLines,
        newIdField(LocalField.TRANSFER_ID), newIdField(LocalField.EVIDENCE_ID),
        instantField(LocalField.OCCURRED_AT)),
        text("Exchange: apply one or more original tender obligation slices (up to 16) of this return's remaining refund to your own open replacement sale. Collect any residual first by the normal payment step; the total offset must exactly cover what is still payable. No cash moves for the offset portion, and a later return of the replacement refunds each slice by its original tender.",
            "استبدال: طبّق شريحة أو أكثر من التزامات وسائل الدفع الأصلية (حتى 16) من مبلغ الرد المتبقي لهذا المرتجع على عملية البيع البديلة المفتوحة لديك. حصّل أي فرق أولًا بخطوة الدفع العادية؛ ويجب أن يغطي إجمالي المقاصة المتبقي المستحق تمامًا. لا تتحرك نقدية لجزء المقاصة، ويُرد لاحقًا عند إرجاع البديل كل جزء بوسيلة الدفع الأصلية."))
}

internal suspend fun prepareExchange(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    if (intent.action != LocalAction.RETURN_EXCHANGE_APPLY) invalid()
    val input = InputValues(intent.values, access.branchCurrency)
    val exchangeId = input.id(LocalField.TRANSFER_ID)
    val saleId = input.id(LocalField.SALE_ID)
    val caseId = input.id(LocalField.CASE_ID)
    val returnId = input.id(LocalField.RETURN_ID)
    val expectedReturnRevision = input.revision(LocalField.EXPECTED_REVISION)
    val collectionId = input.id(LocalField.COLLECTION_ID)
    val expectedCollectionRevision = input.revision(LocalField.EXPECTED_COLLECTION_REVISION)
    val slices: List<LocalExchangeSliceV1> = if (intent.lineField == LocalField.LINES) {
        if (intent.lines.isEmpty() || intent.lines.size > EXCHANGE_MAX_SLICES) invalid(LocalField.LINES)
        val parsed = mutableListOf<LocalExchangeSliceV1>()
        for (line in intent.lines) {
            val lineInput = InputValues(line.values, access.branchCurrency)
            val attemptId = lineInput.id(LocalField.SOURCE_ID)
            val originalPaymentId = lineInput.id(LocalField.PAYMENT_ID)
            val amount = lineInput.money(LocalField.AMOUNT)
            lineInput.finish()
            if (amount.minor < 0L) invalid(LocalField.AMOUNT)
            if (amount.minor == 0L) continue
            parsed += LocalExchangeSliceV1(attemptId, originalPaymentId, amount)
        }
        if (parsed.isEmpty() || parsed.size > EXCHANGE_MAX_SLICES) invalid(LocalField.LINES)
        val attemptIds = parsed.map { it.attemptId }
        val paymentIds = parsed.map { it.originalPaymentId }
        if (attemptIds.distinct().size != attemptIds.size || exchangeId in attemptIds ||
            paymentIds.distinct().size != paymentIds.size ||
            parsed.map { it.amount.currency }.distinct().size != 1) invalid(LocalField.LINES)
        parsed
    } else {
        if (intent.lines.isNotEmpty() || intent.lineField != null) invalid()
        val amount = input.money(LocalField.AMOUNT).also { if (it.minor <= 0L) invalid(LocalField.AMOUNT) }
        val attemptId = input.id(LocalField.SOURCE_ID)
        if (attemptId == exchangeId) invalid(LocalField.SOURCE_ID)
        listOf(LocalExchangeSliceV1(attemptId, input.id(LocalField.PAYMENT_ID), amount))
    }
    val evidence = input.cashEvidence()
    input.finish()
    val value = LocalExchangeRequestV1(
        exchangeId, saleId, caseId, returnId, expectedReturnRevision,
        collectionId, expectedCollectionRevision, slices, evidence,
    )
    access.requireAction(intent.action, value.returnId)
    return MutationRequest(intent.operationId, LocalExchangeCodec.COMMAND, LocalExchangeCodec.encode(value))
}

internal fun exchangeSummary(request: MutationRequest): List<LocalRecordValue> {
    if (request.command != LocalExchangeCodec.COMMAND) unavailable()
    val value = LocalExchangeCodec.decode(request.payload)
    val total = value.slices.drop(1).fold(value.slices.first().amount) { sum: Money, it -> sum + it.amount }
    return listOf(
        recordValue(fieldLabel(LocalField.RETURN_ID), literal(value.returnId.value)),
        recordValue(fieldLabel(LocalField.COLLECTION_ID), literal(value.collectionId.value)),
        recordValue(fieldLabel(LocalField.TRANSFER_ID), literal(value.exchangeId.value)),
        recordValue(text("Original obligation slices", "شرائح الالتزامات الأصلية"), literal(value.slices.size.toString())),
        recordValue(fieldLabel(LocalField.AMOUNT), moneyText(total)),
        recordValue(fieldLabel(LocalField.EVIDENCE_ID), literal(value.evidence.evidenceId.value)),
        recordValue(fieldLabel(LocalField.OCCURRED_AT), literal(value.evidence.occurredAt.canonicalString())),
        recordValue(text("Effect", "الأثر"), text(
            "Restricted refund-to-replacement offset only; no cash leaves or enters a drawer. Do not repeat after an uncertain reply — keep the original operation ID.",
            "مقاصة مقيدة من الرد إلى البديل فقط؛ لا تخرج نقدية من الدرج ولا تدخله. لا تكرر بعد رد غير محسوم — احتفظ بمعرف العملية الأصلي.")))
}

internal fun exchangeRequestValid(request: MutationRequest, action: LocalAction): Boolean =
    request.actionApprovalId == null && action == LocalAction.RETURN_EXCHANGE_APPLY &&
        LocalExchangeCodec.normalize(request.payload) == request.payload

/** The definite kernel decision survives a failed detail decoder; never replace the saved identity. */
internal fun exchangeRecorded(entry: StoredClientIntentV1, reply: MutationReply.Recorded): LocalOperationResult.Recorded {
    val decision = if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    val message = try {
        val saved = entry.request()
        if (reply.operationId != entry.operationId || !actionMatches(entry.localAction, saved) ||
            entry.localAction != LocalAction.RETURN_EXCHANGE_APPLY) unavailable()
        val request = LocalExchangeCodec.decode(saved.payload)
        when (val result = LocalExchangeCodec.result(reply.result)) {
            is LocalExchangeResultV1.Applied -> {
                if (!reply.committed || result.exchangeId != request.exchangeId || result.returnId != request.returnId ||
                    result.collectionId != request.collectionId) unavailable()
                text("Exchange offset of ${moneyText(result.amount).english} applied. The replacement collection is covered; refund still due on the return: ${moneyText(result.returnDue).english}. Finalize the replacement sale normally.",
                    "طُبقت مقاصة استبدال بقيمة ${moneyText(result.amount).arabic}. اكتمل تحصيل البديل؛ مبلغ الرد المستحق المتبقي على المرتجع: ${moneyText(result.returnDue).arabic}. أنهِ عملية البيع البديلة كالمعتاد.")
            }
            is LocalExchangeResultV1.Refused -> {
                if (reply.committed) unavailable()
                when (result.reason) {
                    LocalExchangeRefusalV1.NOT_AVAILABLE -> text("Refused: the return or replacement collection is unavailable, changed, not yours, or the offset does not exactly cover what remains payable. Nothing changed.",
                        "رُفض: المرتجع أو تحصيل البديل غير متاح أو تغير أو ليس لك، أو المقاصة لا تغطي المتبقي المستحق تمامًا. لم يتغير شيء.")
                    LocalExchangeRefusalV1.DUPLICATE -> text("Refused: that exchange or attempt identity is already used.", "رُفض: معرف الاستبدال أو المحاولة مستخدم بالفعل.")
                }
            }
        }
    } catch (_: Exception) {
        text("The master recorded a ${if (reply.committed) "committed" else "rejected"} exchange operation, but its details cannot be displayed. Keep the original operation ID; do not repeat it.",
            "سجل الجهاز الرئيسي عملية استبدال ${if (reply.committed) "مثبتة" else "مرفوضة"}، لكن لا يمكن عرض تفاصيلها. احتفظ بمعرف العملية الأصلي؛ لا تكررها.")
    }
    return LocalOperationResult.Recorded(reply.operationId, decision, message, null, reply.replayed)
}
