package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.sales.store.LocalSupplierCashSource
import com.ukkera.pos.types.*

/**
 * Ordinary Purchasing workflow adapter for durable non-cash supplier settlements
 * (cheque, bank transfer, InstaPay/wallet transfer) and explicit clearance/bounce decisions (#427).
 */
internal suspend fun supplierNonCashWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    val controls = query.purchasing ?: invalid()
    if (!controls.includeCosts) return LocalWorkflowPage(
        LocalWorkflow.PURCHASING, emptyList(), emptyList(),
        text(
            "Non-cash supplier settlements and pending cheques require an explicit current cost read; no amount was read or inferred as zero.",
            "تتطلب تسويات الموردين غير النقدية والشيكات المعلقة قراءة تكلفة صريحة وسارية؛ لم يُقرأ مبلغ أو يُفترض أنه صفر.",
        ),
    )
    val reference = query.reference
    if (reference != null && (reference.kind != LocalRecordKind.SUPPLIER_NON_CASH_SETTLEMENT ||
            reference.parentId != null || reference.revision != null || query.cursor != null)) invalid()
    val after = parseCursor(query.cursor, "supplier-non-cash")
    val requested = LocalNonCashSupplierSettlementQueryV1(id = reference?.id, after = after)
    val reply = access.read(ReadRequest(LocalSupplierSettlementProfile.READ_NON_CASH, LocalSupplierSettlementCodec.nonCash(requested)))
    val page = LocalSupplierSettlementCodec.nonCash(reply.payload)
    if (page.unavailableCode == "purchasing.capacity_unavailable") throw GatewayFailure(LocalServiceProblem.PURCHASING_CAPACITY_REQUIRED)
    if (page.unavailableCode != null) unavailable()
    val values = page.settlements ?: unavailable()
    requireSortedPageCoordinates(values.map { it.id }, after, page.nextAfter, requested.limit, reference?.id, allowFilteredNextAfter = true)
    values.forEach(::requireSupplierNonCashView)
    val records = values.filter {
        query.search.isBlank() || it.id.value == query.search || it.invoiceId.value == query.search ||
            it.supplierId.value == query.search || it.documentaryReference.contains(query.search, ignoreCase = true)
    }.map(::supplierNonCashRecord)
    val selected = if (reference == null) null else values.singleOrNull()
    val forms = if (selected != null && selected.status == SettlementClearanceStatus.PENDING_CLEARANCE &&
        access.installed.has(LocalSupplierSettlementProfile.RESOLVE_NON_CASH) &&
        access.installed.has(LocalSupplierSettlementProfile.READ_SOURCE) &&
        access.allow(LocalAction.SUPPLIER_NON_CASH_RESOLVE, selected.invoiceId)) {
        listOf(supplierNonCashResolveForm(selected))
    } else emptyList()
    return LocalWorkflowPage(
        LocalWorkflow.PURCHASING, records, forms,
        text(
            "Non-cash supplier settlements (cheque, bank transfer, InstaPay/wallet) never move drawer cash. Pending instruments reserve invoice availability and hold any excess overpayment off spendable advances until explicitly cleared; bouncing releases the reservation and funds zero advance credit. ${readCut(reply).english}",
            "لا تحرك تسويات الموردين غير النقدية (الشيكات والتحويلات البنكية والمحافظ) نقدية الدرج. تحجز الأدوات المعلقة المتاح للفاتورة وتُبقي أي فائض خارج الدفعات المقدمة القابلة للصرف حتى المقاصة الصريحة؛ ويحرر الارتداد الحجز دون تمويل أي رصيد مقدم. ${readCut(reply).arabic}",
        ),
        cursor("supplier-non-cash", page.nextAfter),
    )
}

internal fun supplierNonCashRecordForm(selected: LocalPurchasingDocumentViewV1): LocalActionForm = form(
    LocalAction.SUPPLIER_NON_CASH_RECORD,
    listOf(
        newIdField(LocalField.SETTLEMENT_ID),
        newIdField(LocalField.ALLOCATION_ID),
        idField(LocalField.INVOICE_ID, selected.id),
        idField(LocalField.SUPPLIER_ID, selected.supplierId),
        choiceField(
            LocalField.SETTLEMENT_INSTRUMENT,
            listOf(
                LocalChoice(NonCashSettlementInstrument.CHEQUE.name, text("Cheque", "شيك")),
                LocalChoice(NonCashSettlementInstrument.BANK_TRANSFER.name, text("Bank transfer", "تحويل بنكي")),
                LocalChoice(NonCashSettlementInstrument.INSTAPAY_OR_WALLET_TRANSFER.name, text("InstaPay / wallet transfer", "إنستاباي / تحويل محفظة")),
            ),
            initial = NonCashSettlementInstrument.CHEQUE.name,
        ),
        scalar(LocalField.EXTERNAL_REFERENCE, LocalInputKind.TEXT, maximum = 128),
        newIdField(LocalField.EVIDENCE_ID),
        moneyField(LocalField.AMOUNT, selected.availableToAllocate),
        scalar(LocalField.REQUIRE_EXTERNAL_CLEARANCE, LocalInputKind.CHECKBOX, LocalScalarValue.Flag(true)),
        scalar(LocalField.ALLOW_EXCESS_AS_ADVANCE, LocalInputKind.CHECKBOX, LocalScalarValue.Flag(false)),
        idField(LocalField.ADVANCE_ID, required = false, readOnly = false),
        scalar(LocalField.REASON, LocalInputKind.TEXT, maximum = 128),
    ),
    text(
        "Record a non-cash supplier settlement (cheque, bank transfer, or InstaPay/wallet) against this recognized payable. Save re-reads the exact invoice cut and binds all locked revisions before separate submission.",
        "سجل تسوية غير نقدية للمورد (شيك أو تحويل بنكي أو محفظة) مقابل هذا المستحق المعترف به. يعيد الحفظ قراءة الحالة الدقيقة للفاتورة ويربط جميع المراجعات الثابتة قبل إرسال منفصل.",
    ),
)

private fun supplierNonCashResolveForm(value: LocalNonCashSupplierSettlementViewV1): LocalActionForm = form(
    LocalAction.SUPPLIER_NON_CASH_RESOLVE,
    listOf(
        idField(LocalField.SETTLEMENT_ID, value.id),
        revisionField(LocalField.EXPECTED_SETTLEMENT_REVISION, value.revision),
        idField(LocalField.INVOICE_ID, value.invoiceId),
        idField(LocalField.SUPPLIER_ID, value.supplierId),
        scalar(LocalField.SETTLEMENT_CLEARED, LocalInputKind.CHECKBOX, LocalScalarValue.Flag(true)),
        newIdField(LocalField.EVIDENCE_ID),
        scalar(LocalField.REASON, LocalInputKind.TEXT, maximum = 128),
    ),
    text(
        "Record the explicit external clearance or bounce decision for this pending instrument. Clearing posts the invoice allocation and releases any held overpayment advance once; bouncing releases the reservation and creates zero advance credit.",
        "سجل قرار المقاصة أو الارتداد الصريح لهذه الأداة المعلقة. تُرحّل المقاصة تخصيص الفاتورة وتفرج عن أي فائض مقدم مرة واحدة؛ ويحرر الارتداد الحجز دون إنشاء أي رصيد مقدم.",
    ),
)

internal suspend fun prepareSupplierNonCashRecord(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.formVersion != 1 || intent.lineField != null || intent.lines.isNotEmpty()) invalid(LocalField.LINES)
    val settlementId = input.id(LocalField.SETTLEMENT_ID)
    val allocationId = input.optionalId(LocalField.ALLOCATION_ID)
    val invoiceId = input.id(LocalField.INVOICE_ID)
    val reference = intent.reference
    if (reference == null || reference.kind !in setOf(LocalRecordKind.PURCHASE_INVOICE, LocalRecordKind.SUPPLIER_PAYABLE) ||
        reference.id != invoiceId || reference.parentId != null) invalid(LocalField.INVOICE_ID)
    val supplierId = input.id(LocalField.SUPPLIER_ID)
    val instrument = NonCashSettlementInstrument.entries.singleOrNull { it.name == input.choice(LocalField.SETTLEMENT_INSTRUMENT) }
        ?: invalid(LocalField.SETTLEMENT_INSTRUMENT)
    if (instrument !in setOf(NonCashSettlementInstrument.CHEQUE, NonCashSettlementInstrument.BANK_TRANSFER,
            NonCashSettlementInstrument.INSTAPAY_OR_WALLET_TRANSFER)) invalid(LocalField.SETTLEMENT_INSTRUMENT)
    val documentaryReference = input.text(LocalField.EXTERNAL_REFERENCE).trim()
    if (documentaryReference.isBlank() || documentaryReference.length > 128) invalid(LocalField.EXTERNAL_REFERENCE)
    val evidenceId = input.id(LocalField.EVIDENCE_ID)
    val amount = input.money(LocalField.AMOUNT)
    if (amount.currency != Currency.EGP || amount.minor <= 0L) invalid(LocalField.AMOUNT)
    val requireClearance = input.flag(LocalField.REQUIRE_EXTERNAL_CLEARANCE)
    if (requireClearance && instrument !in setOf(NonCashSettlementInstrument.CHEQUE, NonCashSettlementInstrument.BANK_TRANSFER)) {
        invalid(LocalField.REQUIRE_EXTERNAL_CLEARANCE)
    }
    val allowExcess = input.flag(LocalField.ALLOW_EXCESS_AS_ADVANCE)
    val excessAdvanceId = input.optionalId(LocalField.ADVANCE_ID)
    if (allowExcess && excessAdvanceId == null) invalid(LocalField.ADVANCE_ID)
    val reason = input.text(LocalField.REASON)
    access.requireAction(intent.action, invoiceId)
    val observed = supplierSettlementSource(access, LocalSupplierSettlementSourceQueryV1(supplierId, invoiceId))
    val invoice = observed.source as? LocalSupplierCashSource.Invoice ?: invalid(LocalField.INVOICE_ID)
    val available = observed.availableToAllocate ?: unavailable()
    if (amount.minor > available.minor && !allowExcess) invalid(LocalField.AMOUNT)
    if (available.minor > 0L && allocationId == null) invalid(LocalField.ALLOCATION_ID)
    return LocalSupplierSettlementCodec.recordNonCash(
        intent.operationId,
        LocalRecordNonCashSupplierSettlementV1(
            settlementId = settlementId,
            allocationId = allocationId,
            invoice = invoice,
            instrument = instrument,
            documentaryReference = documentaryReference,
            evidenceId = evidenceId,
            amount = amount,
            allowExcessAsAdvance = allowExcess,
            newAdvanceIdForExcess = if (allowExcess) excessAdvanceId else null,
            requireExternalClearance = requireClearance,
            reasonCode = reason,
        ),
    )
}

internal suspend fun prepareSupplierNonCashResolve(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.formVersion != 1 || intent.lineField != null || intent.lines.isNotEmpty()) invalid(LocalField.LINES)
    val settlementId = input.id(LocalField.SETTLEMENT_ID)
    val reference = intent.reference
    if (reference == null || reference.kind != LocalRecordKind.SUPPLIER_NON_CASH_SETTLEMENT ||
        reference.id != settlementId || reference.parentId != null) invalid(LocalField.SETTLEMENT_ID)
    val expectedRevision = input.revision(LocalField.EXPECTED_SETTLEMENT_REVISION)
    val invoiceId = input.id(LocalField.INVOICE_ID)
    val supplierId = input.id(LocalField.SUPPLIER_ID)
    val cleared = input.flag(LocalField.SETTLEMENT_CLEARED)
    val evidenceId = input.id(LocalField.EVIDENCE_ID)
    val reason = input.text(LocalField.REASON)
    access.requireAction(intent.action, invoiceId)
    val page = LocalSupplierSettlementCodec.nonCash(
        access.read(ReadRequest(LocalSupplierSettlementProfile.READ_NON_CASH,
            LocalSupplierSettlementCodec.nonCash(LocalNonCashSupplierSettlementQueryV1(id = settlementId)))).payload,
    )
    val current = page.settlements?.singleOrNull() ?: invalid(LocalField.SETTLEMENT_ID)
    if (current.revision != expectedRevision || current.status != SettlementClearanceStatus.PENDING_CLEARANCE ||
        current.invoiceId != invoiceId || current.supplierId != supplierId) invalid(LocalField.SETTLEMENT_ID)
    val observed = supplierSettlementSource(access, LocalSupplierSettlementSourceQueryV1(supplierId, invoiceId))
    val invoice = observed.source as? LocalSupplierCashSource.Invoice ?: invalid(LocalField.INVOICE_ID)
    return LocalSupplierSettlementCodec.resolveNonCash(
        intent.operationId,
        LocalResolveNonCashSupplierSettlementV1(
            settlementId = settlementId,
            expectedSettlementRevision = expectedRevision,
            invoice = invoice,
            cleared = cleared,
            evidenceId = evidenceId,
            reasonCode = reason,
        ),
    )
}

internal fun supplierNonCashRecordSummary(value: LocalRecordNonCashSupplierSettlementV1): List<LocalRecordValue> = buildList {
    val invoice = value.invoice
    val clearanceText = yesNoText(value.requireExternalClearance)
    add(recordValue(
        text("Non-cash supplier settlement — NO drawer cash movement", "تسوية مورد غير نقدية — دون حركة نقدية بالدرج"),
        text(
            "Instrument ${value.instrument.name} (${value.documentaryReference}). External clearance required: ${clearanceText.english}.",
            "الأداة ${value.instrument.name} (${value.documentaryReference}). تتطلب مقاصة خارجية: ${clearanceText.arabic}.",
        ),
    ))
    add(recordValue(fieldLabel(LocalField.SETTLEMENT_ID), literal(value.settlementId.value)))
    add(recordValue(fieldLabel(LocalField.ALLOCATION_ID), value.allocationId?.let { literal(it.value) } ?: absentText()))
    add(recordValue(fieldLabel(LocalField.SUPPLIER_ID), literal(invoice.supplierId.value)))
    add(recordValue(fieldLabel(LocalField.INVOICE_ID), literal(invoice.invoiceId.value)))
    add(recordValue(fieldLabel(LocalField.SETTLEMENT_INSTRUMENT), literal(value.instrument.name)))
    add(recordValue(fieldLabel(LocalField.EXTERNAL_REFERENCE), literal(value.documentaryReference)))
    add(recordValue(fieldLabel(LocalField.EVIDENCE_ID), literal(value.evidenceId.value)))
    add(recordValue(fieldLabel(LocalField.AMOUNT), moneyText(value.amount)))
    add(recordValue(fieldLabel(LocalField.REQUIRE_EXTERNAL_CLEARANCE), yesNoText(value.requireExternalClearance)))
    add(recordValue(fieldLabel(LocalField.ALLOW_EXCESS_AS_ADVANCE), yesNoText(value.allowExcessAsAdvance)))
    add(recordValue(fieldLabel(LocalField.ADVANCE_ID), value.newAdvanceIdForExcess?.let { literal(it.value) } ?: absentText()))
    add(recordValue(fieldLabel(LocalField.EXPECTED_REMAINING_DUE), moneyText(invoice.expectedRemainingDue)))
    add(recordValue(fieldLabel(LocalField.EXPECTED_RESERVED_CASH), moneyText(invoice.expectedReservedCash)))
    add(recordValue(fieldLabel(LocalField.REASON), literal(value.reasonCode)))
}

internal fun supplierNonCashResolveSummary(value: LocalResolveNonCashSupplierSettlementV1): List<LocalRecordValue> = buildList {
    val invoice = value.invoice
    add(recordValue(
        text("Non-cash clearance decision", "قرار مقاصة التسوية غير النقدية"),
        if (value.cleared) text("Cleared — post invoice allocation and release any held overpayment advance once.",
            "تمت المقاصة — ترحيل تخصيص الفاتورة والإفراج عن أي فائض مقدم مرة واحدة.")
        else text("Bounced / reversed — release reservation and fund zero spendable advance credit.",
            "مرتد — تحرير الحجز وعدم تمويل أي رصيد مقدم قابل للصرف."),
    ))
    add(recordValue(fieldLabel(LocalField.SETTLEMENT_ID), literal(value.settlementId.value)))
    add(recordValue(fieldLabel(LocalField.EXPECTED_SETTLEMENT_REVISION), literal(value.expectedSettlementRevision.value.toString())))
    add(recordValue(fieldLabel(LocalField.SUPPLIER_ID), literal(invoice.supplierId.value)))
    add(recordValue(fieldLabel(LocalField.INVOICE_ID), literal(invoice.invoiceId.value)))
    add(recordValue(fieldLabel(LocalField.SETTLEMENT_CLEARED), yesNoText(value.cleared)))
    add(recordValue(fieldLabel(LocalField.EVIDENCE_ID), literal(value.evidenceId.value)))
    add(recordValue(fieldLabel(LocalField.EXPECTED_REMAINING_DUE), moneyText(invoice.expectedRemainingDue)))
    add(recordValue(fieldLabel(LocalField.EXPECTED_RESERVED_CASH), moneyText(invoice.expectedReservedCash)))
    add(recordValue(fieldLabel(LocalField.REASON), literal(value.reasonCode)))
}

internal fun supplierNonCashRecorded(entry: StoredClientIntentV1, reply: MutationReply.Recorded): Pair<LocalText, LocalRecord?> {
    val request = entry.request()
    if (reply.operationId != entry.operationId || reply.originalActorId != entry.owner.actorId) unavailable()
    val expectedInvoiceId = purchasingTarget(request)
    if (!reply.committed) {
        val rejection = LocalPurchasingCodec.result(reply.result)
        if (rejection.id != expectedInvoiceId || rejection.code != reply.code) unavailable()
        val codeText = localizedBackendCodeText(rejection.code)
        return text(
            "Non-cash supplier settlement refused: ${codeText.english} No invoice allocation or advance was modified.",
            "رُفضت تسوية المورد غير النقدية بشكل دائم: ${codeText.arabic} لم يتغير تخصيص الفاتورة أو الدفعة المقدمة.",
        ) to null
    }
    val value = LocalSupplierSettlementCodec.nonCashResult(reply.result)
    if (value.invoiceId != expectedInvoiceId) unavailable()
    val statusBadge = when (value.status) {
        SettlementClearanceStatus.PENDING_CLEARANCE -> text("Pending external clearance", "بانتظار المقاصة الخارجية")
        SettlementClearanceStatus.CLEARED -> text("Cleared and posted", "تمت المقاصة والترحيل")
        SettlementClearanceStatus.BOUNCED_REVERSED -> text("Bounced / reversed", "مرتد / ملغى")
    }
    val statusText = when (value.status) {
        SettlementClearanceStatus.PENDING_CLEARANCE -> text(
            "Non-cash settlement recorded as pending clearance. Invoice availability is reserved; excess overpayment stays unavailable until cleared.",
            "سُجلت التسوية غير النقدية بحالة معلقة للمقاصة. حُجز المتاح للفاتورة ويبقى أي فائض غير متاح حتى المقاصة.",
        )
        SettlementClearanceStatus.CLEARED -> text(
            "Non-cash settlement cleared and posted to the Master branch records.",
            "تمت مقاصة التسوية غير النقدية وترحيلها في السجل الدائم للجهاز الرئيسي.",
        )
        SettlementClearanceStatus.BOUNCED_REVERSED -> text(
            "Non-cash settlement marked bounced / reversed. Reservation released and zero spendable advance credit created.",
            "وُسمت التسوية غير النقدية بأنها مرتدة. تحرر الحجز ولم يُنشأ أي رصيد مقدم قابل للصرف.",
        )
    }
    return statusText to LocalRecord(
        LocalRecordReference(LocalRecordKind.SUPPLIER_NON_CASH_SETTLEMENT, value.settlementId),
        literal("${value.instrument.name} · ${value.documentaryReference}"),
        statusBadge,
        listOf(
            recordValue(fieldLabel(LocalField.INVOICE_ID), literal(value.invoiceId.value)),
            recordValue(fieldLabel(LocalField.SUPPLIER_ID), literal(value.supplierId.value)),
            recordValue(text("Applied to invoice", "المخصص للفاتورة"), moneyText(value.amountAppliedToInvoice)),
            recordValue(text("Excess overpayment", "الفائض كدفعة مقدمة"), moneyText(value.excessRecordedAsAdvance)),
            recordValue(fieldLabel(LocalField.ALLOCATION_ID), value.allocationId?.let { literal(it.value) } ?: absentText()),
            recordValue(fieldLabel(LocalField.ADVANCE_ID), value.excessAdvanceId?.let { literal(it.value) } ?: absentText()),
            recordValue(text("Remaining invoice due", "المتبقي على الفاتورة"), moneyText(value.remainingDue)),
            recordValue(text("Reserved total", "إجمالي المحجوز"), moneyText(value.reservedTotal)),
        ),
        supplierId = value.supplierId,
    )
}

private fun requireSupplierNonCashView(value: LocalNonCashSupplierSettlementViewV1) {
    if (value.revision.value !in 1L..2L || value.documentaryReference.isBlank() ||
        listOf(value.amount, value.amountAppliedToInvoice, value.excessRecordedAsAdvance).any { it.minor < 0L } ||
        value.amountAppliedToInvoice.currency != value.amount.currency ||
        value.excessRecordedAsAdvance.currency != value.amount.currency ||
        value.amount.minor <= 0L || value.amountAppliedToInvoice.minor + value.excessRecordedAsAdvance.minor != value.amount.minor) {
        unavailable()
    }
}

private fun supplierNonCashRecord(value: LocalNonCashSupplierSettlementViewV1): LocalRecord = LocalRecord(
    LocalRecordReference(LocalRecordKind.SUPPLIER_NON_CASH_SETTLEMENT, value.id),
    literal("${value.instrument.name} · ${value.documentaryReference}"),
    when (value.status) {
        SettlementClearanceStatus.PENDING_CLEARANCE -> text("Pending external clearance", "بانتظار المقاصة الخارجية")
        SettlementClearanceStatus.CLEARED -> text("Cleared and posted", "تمت المقاصة والترحيل")
        SettlementClearanceStatus.BOUNCED_REVERSED -> text("Bounced / reversed", "مرتد / ملغى")
    },
    listOf(
        recordValue(fieldLabel(LocalField.SUPPLIER_ID), literal(value.supplierId.value)),
        recordValue(fieldLabel(LocalField.INVOICE_ID), literal(value.invoiceId.value)),
        recordValue(fieldLabel(LocalField.SETTLEMENT_INSTRUMENT), literal(value.instrument.name)),
        recordValue(fieldLabel(LocalField.EXTERNAL_REFERENCE), literal(value.documentaryReference)),
        recordValue(fieldLabel(LocalField.AMOUNT), moneyText(value.amount)),
        recordValue(text("Applied to invoice", "المخصص للفاتورة"), moneyText(value.amountAppliedToInvoice)),
        recordValue(text("Excess overpayment", "الفائض كدفعة مقدمة"), moneyText(value.excessRecordedAsAdvance)),
        recordValue(fieldLabel(LocalField.ALLOCATION_ID), value.allocationId?.let { literal(it.value) } ?: absentText()),
        recordValue(fieldLabel(LocalField.ADVANCE_ID), value.excessAdvanceId?.let { literal(it.value) } ?: absentText()),
        recordValue(fieldLabel(LocalField.EXPECTED_SETTLEMENT_REVISION), literal(value.revision.value.toString())),
        recordValue(text("Recorded at", "وقت التسجيل"), formatInstantText(value.recordedAt)),
    ) + listOfNotNull(
        value.resolvedAt?.let { recordValue(text("Resolved at", "وقت القرار"), formatInstantText(it)) },
    ),
    supplierId = value.supplierId,
)
