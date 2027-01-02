package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*

internal val supplierReturnActions: Set<LocalAction> = setOf(
    LocalAction.SUPPLIER_RETURN_DISPATCH,
    LocalAction.SUPPLIER_RETURN_CLAIM_AGREE,
    LocalAction.SUPPLIER_RETURN_REPLACEMENT,
)

internal fun supplierReturnAction(request: LocalSupplierReturnRequestV1): LocalAction = when (request) {
    is LocalSupplierReturnRequestV1.Dispatch -> LocalAction.SUPPLIER_RETURN_DISPATCH
    is LocalSupplierReturnRequestV1.RecordClaimAgreement -> LocalAction.SUPPLIER_RETURN_CLAIM_AGREE
    is LocalSupplierReturnRequestV1.ReceiveReplacement -> LocalAction.SUPPLIER_RETURN_REPLACEMENT
}

/** Supplier return dispatch, claim/variance agreement, and replacement receipt workflow (PUR-11/PUR-12, #22). */
internal suspend fun supplierReturnWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    val controls = query.purchasing ?: invalid()
    val reference = query.reference
    if (controls.section != LocalPurchasingSection.SUPPLIER_RETURNS) invalid()
    if (reference != null && (reference.kind != LocalRecordKind.SUPPLIER_RETURN || reference.parentId != null || query.cursor != null)) {
        invalid()
    }
    val after = parseCursor(query.cursor, "purchasing-supplier-returns")
    val requested = LocalSupplierReturnQueryV1(
        supplierReturnId = reference?.id,
        after = after,
        includeCosts = controls.includeCosts,
    )
    val reply = access.read(LocalSupplierReturnCodec.read(requested))
    val page = LocalSupplierReturnCodec.decodePage(reply.payload)
    if (page.query != requested) unavailable()
    val items = page.items
    requireSortedPageCoordinates(items.map { it.supplierReturnId }, after, page.nextAfter, requested.limit, reference?.id)
    if (!controls.includeCosts && items.any(::supplierReturnHasCosts)) unavailable()

    val selected = if (reference == null) null else items.singleOrNull()
    val records = items.filter { item ->
        query.search.isBlank() ||
            item.supplierReturnId.value == query.search ||
            item.supplierId.value == query.search ||
            item.originalReceiptId.value == query.search ||
            item.skuId.value == query.search ||
            item.status.name.contains(query.search, ignoreCase = true)
    }.map(::supplierReturnRecord).toMutableList()
    if (selected != null) {
        records += selected.replacements.map(::supplierReturnReplacementRecord)
    }

    val canSeeCosts = access.hasHint(Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM))
    val forms = mutableListOf<LocalActionForm>()
    if (reference == null &&
        canSeeCosts &&
        access.installed.has(LocalSupplierReturnCodec.COMMAND) &&
        access.installed.has(LocalConfigurationProfile.QUERY) &&
        access.allow(LocalAction.SUPPLIER_RETURN_DISPATCH)
    ) {
        forms += supplierReturnDispatchForm(access.branchCurrency)
    }
    if (selected != null && canSeeCosts && access.installed.has(LocalSupplierReturnCodec.COMMAND)) {
        if (selected.claimOutcome == null && access.allow(LocalAction.SUPPLIER_RETURN_CLAIM_AGREE, selected.supplierReturnId)) {
            forms += supplierReturnClaimAgreeForm(selected, access.branchCurrency)
        }
        val canReplace = selected.status != LocalSupplierReturnStatusV1.REPLACED &&
            selected.status != LocalSupplierReturnStatusV1.CLOSED_NO_RECOVERY &&
            selected.claimOutcome != LocalSupplierReturnClaimOutcomeV1.AGREED_CREDIT &&
            selected.claimOutcome != LocalSupplierReturnClaimOutcomeV1.AGREED_REFUND &&
            selected.replacementReceivedQuantity < selected.dispatchedQuantity
        if (canReplace && access.allow(LocalAction.SUPPLIER_RETURN_REPLACEMENT, selected.supplierReturnId)) {
            forms += supplierReturnReplacementForm(selected, access.branchCurrency)
        }
    }

    val notice = text(
        "Supplier return dispatch removes only available original receipt/held-stock quantities (or connects an accepted customer SUPPLIER_RETURN disposition). Carrying value stays distinct from supplier credit claims and purchase-cost variance; replacement arrives as one separate inspected receipt. ${readCut(reply).english}",
        "يزيل إرسال مرتجع المورد الكميات المتاحة فقط من الإذن/العهدة الأصلية (أو يربط تصرف مرتجع المورد المعتمد من مرتجع عميل). تظل القيمة الدفترية منفصلة عن مطالبة خصم المورد وفروق تكلفة الشراء؛ ويُستلم البديل كإذن استلام مفحوص منفصل. ${readCut(reply).arabic}",
    )
    return LocalWorkflowPage(LocalWorkflow.PURCHASING, records, forms, notice, cursor("purchasing-supplier-returns", page.nextAfter))
}

private fun supplierReturnHasCosts(item: LocalSupplierReturnV1): Boolean =
    item.originalReceiptTotalValue != null ||
        item.dispatchedCarryingValue != null ||
        item.claimedAmount != null ||
        item.agreedCreditAmount != null ||
        item.purchaseCostVarianceMinor != null ||
        item.replacements.any { it.replacementCost != null }

private fun supplierReturnDispatchForm(currency: Currency): LocalActionForm = form(
    LocalAction.SUPPLIER_RETURN_DISPATCH,
    listOf(
        newIdField(LocalField.SUPPLIER_RETURN_ID),
        pagedReferenceField(LocalField.SUPPLIER_ID, LocalRecordKind.SUPPLIER),
        idField(LocalField.RECEIPT_ID),
        idField(LocalField.RECEIPT_LINE_ID),
        pagedReferenceField(LocalField.SKU_ID, LocalRecordKind.SKU),
        pagedReferenceField(LocalField.WAREHOUSE_ID, LocalRecordKind.WAREHOUSE),
        choiceField(
            LocalField.SUPPLIER_RETURN_CUSTODY_BASIS,
            listOf(
                LocalChoice(
                    LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED.name,
                    text("Company-owned released stock (removes moving-average carrying value)", "مخزون مملوك متاح (يزيل القيمة الدفترية بالمتوسط المتحرك)"),
                ),
                LocalChoice(
                    LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE.name,
                    text("Company-owned quarantined stock (removes moving-average carrying value)", "مخزون مملوك محجوز للفحص (يزيل القيمة الدفترية)"),
                ),
                LocalChoice(
                    LocalSupplierReturnCustodyBasisV1.REJECTED_SUPPLIER_OWNED.name,
                    text("Rejected supplier-held stock (zero company inventory value impact)", "عهدة مرفوضة مملوكة للمورد (دون تأثير على قيمة المخزون المملوك)"),
                ),
                LocalChoice(
                    LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION.name,
                    text("Customer return SUPPLIER_RETURN disposition (requires case + return IDs)", "تصرف مرتجع مورد من مرتجع عميل (يتطلب معرف الحالة والمرتجع)"),
                ),
            ),
            initial = LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED.name,
        ),
        scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
        moneyField(LocalField.AMOUNT, currency = currency),
        idField(LocalField.LOT_ID, required = false),
        idField(LocalField.SERIAL_ID, required = false),
        idField(LocalField.CASE_ID, required = false),
        idField(LocalField.RETURN_ID, required = false),
        scalar(LocalField.REASON, LocalInputKind.TEXT, maximum = 256),
    ),
    text(
        "Dispatch available goods back to the supplier against the original receipt line. Reserved or sold quantities are rejected. Claim resolution and replacement arrival remain separate explicit steps.",
        "أرسل البضاعة المتاحة إلى المورد مرتبطة بسطر الاستلام الأصلي. تُرفض الكميات المحجوزة أو المباعة. تظل تسوية المطالبة واستلام البديل خطوتين منفصلتين وصريحتين.",
    ),
)

private fun supplierReturnClaimAgreeForm(item: LocalSupplierReturnV1, currency: Currency): LocalActionForm = form(
    LocalAction.SUPPLIER_RETURN_CLAIM_AGREE,
    listOf(
        idField(LocalField.SUPPLIER_RETURN_ID, item.supplierReturnId),
        revisionField(LocalField.EXPECTED_STORAGE_REVISION, item.revision),
        choiceField(
            LocalField.CLAIM_OUTCOME,
            listOf(
                LocalChoice(LocalSupplierReturnClaimOutcomeV1.AGREED_CREDIT.name, text("Agreed supplier credit (financial claim only)", "خصم مورد متفق عليه (مطالبة مالية فقط)")),
                LocalChoice(LocalSupplierReturnClaimOutcomeV1.AGREED_REFUND.name, text("Agreed supplier refund (financial claim only)", "رد مالي متفق عليه من المورد (مطالبة مالية فقط)")),
                LocalChoice(LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED.name, text("Replacement expected (no monetary credit)", "بديل منتظر (دون خصم مالي)")),
                LocalChoice(LocalSupplierReturnClaimOutcomeV1.REJECTED_BY_SUPPLIER.name, text("Rejected by supplier (closed, no recovery)", "مرفوض من المورد (مغلق دون استرداد)")),
            ),
        ),
        moneyField(LocalField.AMOUNT, currency = currency),
        scalar(LocalField.REASON, LocalInputKind.TEXT, maximum = 256),
    ),
    text(
        "Record the supplier's explicit claim outcome. Agreed credit/refund changes the financial claim and records purchase-cost variance without moving inventory or rewriting earlier sales.",
        "سجل نتيجة مطالبة المورد الصريحة. يغير الخصم أو الرد المتفق عليه المطالبة المالية ويسجل فرق تكلفة الشراء دون تحريك المخزون أو تعديل المبيعات السابقة.",
    ),
)

private fun supplierReturnReplacementForm(item: LocalSupplierReturnV1, currency: Currency): LocalActionForm = form(
    LocalAction.SUPPLIER_RETURN_REPLACEMENT,
    listOf(
        idField(LocalField.SUPPLIER_RETURN_ID, item.supplierReturnId),
        revisionField(LocalField.EXPECTED_STORAGE_REVISION, item.revision),
        newIdField(LocalField.REPLACEMENT_RECEIPT_ID),
        pagedReferenceField(LocalField.WAREHOUSE_ID, LocalRecordKind.WAREHOUSE),
        scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
        choiceField(
            LocalField.REPLACEMENT_TERMS,
            listOf(
                LocalChoice(
                    LocalSupplierReplacementTermsV1.FREE_REPLACEMENT.name,
                    text("Free replacement (cost must be 0)", "استبدال مجاني (التكلفة ٠)"),
                ),
                LocalChoice(LocalSupplierReplacementTermsV1.CHARGED_REPLACEMENT.name, text("Charged replacement (explicit cost > 0)", "استبدال بتكلفة (تكلفة صريحة أكبر من 0)")),
            ),
            initial = LocalSupplierReplacementTermsV1.FREE_REPLACEMENT.name,
        ),
        moneyField(LocalField.AMOUNT, Money(currency, 0L), currency = currency),
        choiceField(
            LocalField.DISPOSITION,
            listOf(
                LocalChoice(LocalSupplierReplacementDispositionV1.RELEASED.name, text("Passed inspection — released to sellable stock", "اجتاز الفحص — متاح للبيع")),
                LocalChoice(LocalSupplierReplacementDispositionV1.QUARANTINE.name, text("Quarantined — pending inspection", "محجوز — قيد الفحص")),
            ),
            initial = LocalSupplierReplacementDispositionV1.RELEASED.name,
        ),
        idField(LocalField.LOT_ID, required = false),
        instantField(LocalField.EXPIRY_AT, required = false),
        idField(LocalField.SERIAL_ID, required = false),
        scalar(LocalField.SERIAL_CODE, LocalInputKind.TEXT, required = false, maximum = 128),
        scalar(LocalField.REASON, LocalInputKind.TEXT, maximum = 256),
    ),
    text(
        "Post ONE inspected replacement receipt linked to this dispatched supplier return. Never reverses the original dispatch or doubles stock.",
        "ترحيل إذن استلام بديل واحد مفحوص ومرتبط بمرتجع المورد المرسل. لا يعكس الإرسال الأصلي ولا يضاعف المخزون.",
    ),
)

internal suspend fun prepareSupplierReturn(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    val input = InputValues(intent.values)
    val request = when (intent.action) {
        LocalAction.SUPPLIER_RETURN_DISPATCH -> prepareSupplierReturnDispatch(access, intent, input)
        LocalAction.SUPPLIER_RETURN_CLAIM_AGREE -> prepareSupplierReturnClaimAgree(access, intent, input)
        LocalAction.SUPPLIER_RETURN_REPLACEMENT -> prepareSupplierReturnReplacement(access, intent, input)
        else -> invalid()
    }
    input.finish()
    return MutationRequest(intent.operationId, request.command, normalizeLocalRequest(request.command, request.payload))
}

private suspend fun prepareSupplierReturnDispatch(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.reference != null || intent.lines.isNotEmpty()) invalid()
    val id = input.id(LocalField.SUPPLIER_RETURN_ID)
    access.requireAction(intent.action, id)
    val supplierSel = input.reference(LocalField.SUPPLIER_ID, LocalRecordKind.SUPPLIER)
    if (supplierSel.revision == null || supplierSel.parentId != null) invalid(LocalField.SUPPLIER_ID)
    val supplier = purchasingSupplier(access, supplierSel.id, supplierSel.revision)
    val receiptId = input.id(LocalField.RECEIPT_ID)
    val receiptLineId = input.id(LocalField.RECEIPT_LINE_ID)
    val skuSel = input.reference(LocalField.SKU_ID, LocalRecordKind.SKU)
    if (skuSel.revision == null || skuSel.parentId != null) invalid(LocalField.SKU_ID)
    val (skuDetail, skuItem) = skuDetail(access, skuSel.id)
    if (skuItem.revision != skuSel.revision && skuDetail.skuRevision != skuSel.revision) invalid(LocalField.SKU_ID)
    val whSel = input.reference(LocalField.WAREHOUSE_ID, LocalRecordKind.WAREHOUSE)
    if (whSel.revision == null || whSel.parentId != null) invalid(LocalField.WAREHOUSE_ID)
    val whPage = configurationRead(access, LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, id = whSel.id)).page
    val whRow = whPage.items.singleOrNull() ?: invalid(LocalField.WAREHOUSE_ID)
    val whDetail = whPage.detail as? LocalConfigurationDetailV1.Warehouse ?: invalid(LocalField.WAREHOUSE_ID)
    if (whRow.id != whSel.id || whDetail.value.id != whSel.id) unavailable()
    if (whRow.revision != whSel.revision || whRow.active != true || !whDetail.value.active) invalid(LocalField.WAREHOUSE_ID)

    val custodyBasis = try {
        LocalSupplierReturnCustodyBasisV1.valueOf(input.choice(LocalField.SUPPLIER_RETURN_CUSTODY_BASIS))
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.SUPPLIER_RETURN_CUSTODY_BASIS)
    }
    val quantity = try {
        Quantity.parse(skuDetail.baseUnitId, input.decimal(LocalField.QUANTITY), skuDetail.quantityScale).requirePositive()
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.QUANTITY)
    } catch (_: ArithmeticException) {
        invalid(LocalField.QUANTITY)
    }
    val claimedAmount = input.money(LocalField.AMOUNT)
    val lotId = input.optionalId(LocalField.LOT_ID)
    val serialId = input.optionalId(LocalField.SERIAL_ID)
    val caseId = input.optionalId(LocalField.CASE_ID)
    val returnId = input.optionalId(LocalField.RETURN_ID)
    if (custodyBasis == LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION) {
        if (caseId == null) invalid(LocalField.CASE_ID)
        if (returnId == null) invalid(LocalField.RETURN_ID)
    } else if (caseId != null || returnId != null) {
        invalid(LocalField.CASE_ID)
    }
    val reason = input.text(LocalField.REASON)
    if (reason.isBlank() || reason.length > 256 || reason.any(Char::isISOControl)) invalid(LocalField.REASON)

    return LocalSupplierReturnCodec.command(
        intent.operationId,
        LocalSupplierReturnRequestV1.Dispatch(
            supplierReturnId = id,
            supplierId = supplier.id,
            originalReceiptId = receiptId,
            originalReceiptLineId = receiptLineId,
            skuId = skuSel.id,
            warehouseId = whSel.id,
            custodyBasis = custodyBasis,
            quantity = quantity,
            claimedAmount = claimedAmount,
            lotId = lotId,
            serialId = serialId,
            sourceReturnCaseId = caseId,
            sourceAcceptedReturnId = returnId,
            reason = reason,
        ),
    )
}

private suspend fun prepareSupplierReturnClaimAgree(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.lines.isNotEmpty()) invalid(LocalField.LINES)
    val id = input.id(LocalField.SUPPLIER_RETURN_ID)
    val ref = intent.reference
    if (ref == null || ref.kind != LocalRecordKind.SUPPLIER_RETURN || ref.id != id || ref.parentId != null) {
        invalid(LocalField.SUPPLIER_RETURN_ID)
    }
    access.requireAction(intent.action, id)
    val expectedRevision = input.revision(LocalField.EXPECTED_STORAGE_REVISION)
    val outcome = try {
        LocalSupplierReturnClaimOutcomeV1.valueOf(input.choice(LocalField.CLAIM_OUTCOME))
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.CLAIM_OUTCOME)
    }
    val agreed = input.money(LocalField.AMOUNT)
    if ((outcome == LocalSupplierReturnClaimOutcomeV1.REJECTED_BY_SUPPLIER ||
            outcome == LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED) && agreed.minor != 0L
    ) invalid(LocalField.AMOUNT)
    val note = input.text(LocalField.REASON)
    if (note.isBlank() || note.length > 256 || note.any(Char::isISOControl)) invalid(LocalField.REASON)
    return LocalSupplierReturnCodec.command(
        intent.operationId,
        LocalSupplierReturnRequestV1.RecordClaimAgreement(id, expectedRevision, outcome, agreed, note),
    )
}

private suspend fun prepareSupplierReturnReplacement(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.lines.isNotEmpty()) invalid(LocalField.LINES)
    val id = input.id(LocalField.SUPPLIER_RETURN_ID)
    val ref = intent.reference
    if (ref == null || ref.kind != LocalRecordKind.SUPPLIER_RETURN || ref.id != id || ref.parentId != null) {
        invalid(LocalField.SUPPLIER_RETURN_ID)
    }
    access.requireAction(intent.action, id)
    val expectedRevision = input.revision(LocalField.EXPECTED_STORAGE_REVISION)
    val replacementReceiptId = input.id(LocalField.REPLACEMENT_RECEIPT_ID)
    val whSel = input.reference(LocalField.WAREHOUSE_ID, LocalRecordKind.WAREHOUSE)
    if (whSel.revision == null || whSel.parentId != null) invalid(LocalField.WAREHOUSE_ID)
    val whPage = configurationRead(access, LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, id = whSel.id)).page
    val whRow = whPage.items.singleOrNull() ?: invalid(LocalField.WAREHOUSE_ID)
    val whDetail = whPage.detail as? LocalConfigurationDetailV1.Warehouse ?: invalid(LocalField.WAREHOUSE_ID)
    if (whRow.id != whSel.id || whDetail.value.id != whSel.id) unavailable()
    if (whRow.revision != whSel.revision || whRow.active != true || !whDetail.value.active) invalid(LocalField.WAREHOUSE_ID)

    // Read current supplier return to obtain authoritative unit & scale without trusting client fields.
    val currentReply = access.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = id)))
    val current = LocalSupplierReturnCodec.decodePage(currentReply.payload).items.singleOrNull()
        ?: invalid(LocalField.SUPPLIER_RETURN_ID)
    val quantity = try {
        Quantity.parse(current.dispatchedQuantity.unitId, input.decimal(LocalField.QUANTITY), current.dispatchedQuantity.scale).requirePositive()
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.QUANTITY)
    } catch (_: ArithmeticException) {
        invalid(LocalField.QUANTITY)
    }
    val terms = try {
        LocalSupplierReplacementTermsV1.valueOf(input.choice(LocalField.REPLACEMENT_TERMS))
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.REPLACEMENT_TERMS)
    }
    val replacementCost = input.money(LocalField.AMOUNT)
    when (terms) {
        LocalSupplierReplacementTermsV1.FREE_REPLACEMENT -> if (replacementCost.minor != 0L) invalid(LocalField.AMOUNT)
        LocalSupplierReplacementTermsV1.CHARGED_REPLACEMENT -> if (replacementCost.minor <= 0L) invalid(LocalField.AMOUNT)
    }
    val disposition = try {
        LocalSupplierReplacementDispositionV1.valueOf(input.choice(LocalField.DISPOSITION))
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.DISPOSITION)
    }
    val lotId = input.optionalId(LocalField.LOT_ID)
    val expiresAt = input.optionalInstant(LocalField.EXPIRY_AT)
    val serialId = input.optionalId(LocalField.SERIAL_ID)
    val serialCode = input.optionalText(LocalField.SERIAL_CODE)
    if ((serialId == null) != (serialCode == null)) invalid(LocalField.SERIAL_CODE)
    val note = input.text(LocalField.REASON)
    if (note.isBlank() || note.length > 256 || note.any(Char::isISOControl)) invalid(LocalField.REASON)
    return LocalSupplierReturnCodec.command(
        intent.operationId,
        LocalSupplierReturnRequestV1.ReceiveReplacement(
            supplierReturnId = id,
            expectedRevision = expectedRevision,
            replacementReceiptId = replacementReceiptId,
            warehouseId = whSel.id,
            quantity = quantity,
            terms = terms,
            replacementCost = replacementCost,
            disposition = disposition,
            lotId = lotId,
            expiresAt = expiresAt,
            serialId = serialId,
            serialCode = serialCode,
            note = note,
        ),
    )
}

internal fun supplierReturnSummary(request: MutationRequest): List<LocalRecordValue> {
    if (request.command != LocalSupplierReturnCodec.COMMAND || request.actionApprovalId != null) unavailable()
    return when (val v = LocalSupplierReturnCodec.decode(request.payload)) {
        is LocalSupplierReturnRequestV1.Dispatch -> buildList {
            add(recordValue(fieldLabel(LocalField.SUPPLIER_RETURN_ID), literal(v.supplierReturnId.value)))
            add(recordValue(fieldLabel(LocalField.SUPPLIER_ID), literal(v.supplierId.value)))
            add(recordValue(fieldLabel(LocalField.RECEIPT_ID), literal(v.originalReceiptId.value)))
            add(recordValue(fieldLabel(LocalField.RECEIPT_LINE_ID), literal(v.originalReceiptLineId.value)))
            add(recordValue(fieldLabel(LocalField.SKU_ID), literal(v.skuId.value)))
            add(recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(v.warehouseId.value)))
            add(recordValue(fieldLabel(LocalField.SUPPLIER_RETURN_CUSTODY_BASIS), supplierReturnCustodyBasisLabel(v.custodyBasis)))
            add(recordValue(fieldLabel(LocalField.QUANTITY), quantityText(v.quantity)))
            add(recordValue(text("Supplier claim", "مطالبة المورد"), moneyText(v.claimedAmount)))
            v.sourceReturnCaseId?.let { add(recordValue(fieldLabel(LocalField.CASE_ID), literal(it.value))) }
            v.sourceAcceptedReturnId?.let { add(recordValue(fieldLabel(LocalField.RETURN_ID), literal(it.value))) }
            add(recordValue(fieldLabel(LocalField.REASON), literal(v.reason)))
        }
        is LocalSupplierReturnRequestV1.RecordClaimAgreement -> listOf(
            recordValue(fieldLabel(LocalField.SUPPLIER_RETURN_ID), literal(v.supplierReturnId.value)),
            recordValue(fieldLabel(LocalField.EXPECTED_STORAGE_REVISION), literal(v.expectedRevision.value.toString())),
            recordValue(fieldLabel(LocalField.CLAIM_OUTCOME), supplierReturnClaimOutcomeLabel(v.claimOutcome)),
            recordValue(text("Agreed supplier credit / refund", "الخصم أو الرد المتفق عليه"), moneyText(v.agreedCreditAmount)),
            recordValue(fieldLabel(LocalField.REASON), literal(v.note)),
        )
        is LocalSupplierReturnRequestV1.ReceiveReplacement -> buildList {
            add(recordValue(fieldLabel(LocalField.SUPPLIER_RETURN_ID), literal(v.supplierReturnId.value)))
            add(recordValue(fieldLabel(LocalField.EXPECTED_STORAGE_REVISION), literal(v.expectedRevision.value.toString())))
            add(recordValue(fieldLabel(LocalField.REPLACEMENT_RECEIPT_ID), literal(v.replacementReceiptId.value)))
            add(recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(v.warehouseId.value)))
            add(recordValue(fieldLabel(LocalField.QUANTITY), quantityText(v.quantity)))
            add(recordValue(fieldLabel(LocalField.REPLACEMENT_TERMS), when (v.terms) {
                LocalSupplierReplacementTermsV1.FREE_REPLACEMENT -> text("Free replacement", "استبدال مجاني")
                LocalSupplierReplacementTermsV1.CHARGED_REPLACEMENT -> text("Charged replacement", "استبدال بتكلفة")
            }))
            add(recordValue(text("Replacement receipt cost", "تكلفة استلام البديل"), moneyText(v.replacementCost)))
            add(recordValue(fieldLabel(LocalField.DISPOSITION), when (v.disposition) {
                LocalSupplierReplacementDispositionV1.RELEASED -> text("Released", "مفرج عنه")
                LocalSupplierReplacementDispositionV1.QUARANTINE -> text("Quarantine", "محجور للفحص")
            }))
            v.lotId?.let { add(recordValue(fieldLabel(LocalField.LOT_ID), literal(it.value))) }
            v.expiresAt?.let { add(recordValue(fieldLabel(LocalField.EXPIRY_AT), formatInstantText(it))) }
            add(recordValue(fieldLabel(LocalField.REASON), literal(v.note)))
        }
    }
}

internal fun supplierReturnRecorded(
    entry: StoredClientIntentV1,
    reply: MutationReply.Recorded,
): LocalOperationResult.Recorded {
    val decision = if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    val parsed = LocalSupplierReturnCodec.decodeResult(reply.result)
    return when (parsed) {
        is LocalSupplierReturnResultV1.Recorded -> {
            if (!reply.committed) unavailable()
            val sr = parsed.supplierReturn
            val basisText = supplierReturnCustodyBasisLabel(sr.custodyBasis)
            val statusText = supplierReturnStatusLabel(sr.status)
            LocalOperationResult.Recorded(
                reply.operationId,
                decision,
                text(
                    "Supplier return recorded (${basisText.english} · ${statusText.english}).",
                    "تم تسجيل مرتجع المورد (${basisText.arabic} · ${statusText.arabic}).",
                ),
                supplierReturnRecord(sr),
                reply.replayed,
            )
        }
        is LocalSupplierReturnResultV1.Refused -> {
            if (reply.committed) unavailable()
            val reasonText = localizedBackendCodeText(parsed.reason.name)
            LocalOperationResult.Recorded(
                reply.operationId,
                decision,
                text(
                    "Supplier return operation refused: ${reasonText.english}",
                    "رُفضت عملية مرتجع المورد: ${reasonText.arabic}",
                ),
                null,
                reply.replayed,
                rejectionCode = parsed.reason.name,
            )
        }
    }
}

private fun supplierReturnRecord(value: LocalSupplierReturnV1): LocalRecord {
    val basisText = supplierReturnCustodyBasisLabel(value.custodyBasis)
    val statusText = supplierReturnStatusLabel(value.status)
    return LocalRecord(
        LocalRecordReference(LocalRecordKind.SUPPLIER_RETURN, value.supplierReturnId),
        literal(value.supplierReturnId.value),
        text("${basisText.english} · ${statusText.english}", "${basisText.arabic} · ${statusText.arabic}"),
        buildList {
            add(recordValue(fieldLabel(LocalField.SUPPLIER_RETURN_ID), literal(value.supplierReturnId.value)))
            add(recordValue(fieldLabel(LocalField.EXPECTED_STORAGE_REVISION), literal(value.revision.value.toString())))
            add(recordValue(text("Status", "الحالة"), statusText))
            add(recordValue(fieldLabel(LocalField.SUPPLIER_RETURN_CUSTODY_BASIS), basisText))
            add(recordValue(fieldLabel(LocalField.SUPPLIER_ID), literal(value.supplierId.value)))
            add(recordValue(fieldLabel(LocalField.RECEIPT_ID), literal(value.originalReceiptId.value)))
            add(recordValue(fieldLabel(LocalField.RECEIPT_LINE_ID), literal(value.originalReceiptLineId.value)))
            value.sourceReturnCaseId?.let { add(recordValue(fieldLabel(LocalField.CASE_ID), literal(it.value))) }
            value.sourceAcceptedReturnId?.let { add(recordValue(fieldLabel(LocalField.RETURN_ID), literal(it.value))) }
            add(recordValue(fieldLabel(LocalField.SKU_ID), literal(value.skuId.value)))
            add(recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(value.warehouseId.value)))
            value.lotId?.let { add(recordValue(fieldLabel(LocalField.LOT_ID), literal(it.value))) }
            value.serialId?.let { add(recordValue(fieldLabel(LocalField.SERIAL_ID), literal(it.value))) }
            add(recordValue(text("Dispatched quantity", "الكمية المرسلة"), quantityText(value.dispatchedQuantity)))
            add(recordValue(text("Replacement received quantity", "كمية البديل المستلمة"), quantityText(value.replacementReceivedQuantity)))
            value.originalReceiptTotalValue?.let { add(recordValue(text("Original receipt value", "قيمة الإذن الأصلي"), moneyText(it))) }
            value.dispatchedCarryingValue?.let { add(recordValue(text("Dispatched carrying value", "القيمة الدفترية المرسلة"), moneyText(it))) }
            value.claimedAmount?.let { add(recordValue(text("Supplier claim amount", "مبلغ مطالبة المورد"), moneyText(it))) }
            value.claimOutcome?.let { add(recordValue(fieldLabel(LocalField.CLAIM_OUTCOME), supplierReturnClaimOutcomeLabel(it))) }
            value.agreedCreditAmount?.let { add(recordValue(text("Agreed supplier credit / refund", "الخصم أو الرد المتفق عليه"), moneyText(it))) }
            value.purchaseCostVarianceMinor?.let {
                val varianceCurrency = value.agreedCreditAmount?.currency
                    ?: value.claimedAmount?.currency
                    ?: value.originalReceiptTotalValue?.currency
                    ?: Currency.EGP
                add(recordValue(text("Explicit purchase-cost variance", "فرق تكلفة الشراء الصريح"), moneyText(Money(varianceCurrency, it))))
            }
            add(recordValue(text("Dispatched by employee", "أرسل بواسطة الموظف"), literal(value.dispatchedByActorId.value)))
            add(recordValue(text("Dispatched at", "وقت الإرسال"), formatInstantText(value.dispatchedAt)))
            value.claimResolvedByActorId?.let { add(recordValue(text("Claim resolved by", "تمت تسوية المطالبة بواسطة"), literal(it.value))) }
            value.claimResolutionNote?.let { add(recordValue(text("Claim resolution note", "ملاحظة تسوية المطالبة"), literal(it))) }
        },
        supplierId = value.supplierId,
    )
}

private fun supplierReturnReplacementRecord(entry: LocalSupplierReturnReplacementReceiptV1): LocalRecord {
    val termsText = when (entry.terms) {
        LocalSupplierReplacementTermsV1.FREE_REPLACEMENT -> text("Free replacement", "استبدال مجاني")
        LocalSupplierReplacementTermsV1.CHARGED_REPLACEMENT -> text("Charged replacement", "استبدال بتكلفة")
    }
    val dispositionText = when (entry.disposition) {
        LocalSupplierReplacementDispositionV1.RELEASED -> text("Released", "مفرج عنه")
        LocalSupplierReplacementDispositionV1.QUARANTINE -> text("Quarantine", "محجور للفحص")
    }
    return LocalRecord(
        LocalRecordReference(LocalRecordKind.SUPPLIER_RETURN_REPLACEMENT, entry.replacementReceiptId),
        literal(entry.replacementReceiptId.value),
        text("${termsText.english} · ${dispositionText.english}", "${termsText.arabic} · ${dispositionText.arabic}"),
        buildList {
            add(recordValue(fieldLabel(LocalField.REPLACEMENT_RECEIPT_ID), literal(entry.replacementReceiptId.value)))
            add(recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(entry.warehouseId.value)))
            add(recordValue(fieldLabel(LocalField.QUANTITY), quantityText(entry.quantity)))
            add(recordValue(fieldLabel(LocalField.REPLACEMENT_TERMS), termsText))
            entry.replacementCost?.let { add(recordValue(text("Replacement receipt cost", "تكلفة استلام البديل"), moneyText(it))) }
            add(recordValue(fieldLabel(LocalField.DISPOSITION), dispositionText))
            entry.lotId?.let { add(recordValue(fieldLabel(LocalField.LOT_ID), literal(it.value))) }
            entry.serialId?.let { add(recordValue(fieldLabel(LocalField.SERIAL_ID), literal(it.value))) }
            entry.serialCode?.let { add(recordValue(fieldLabel(LocalField.SERIAL_CODE), literal(it))) }
            add(recordValue(fieldLabel(LocalField.REASON), literal(entry.note)))
        },
        selectable = false,
    )
}
