package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*

internal val purchaseRequisitionActions: Set<LocalAction> = setOf(
    LocalAction.PURCHASE_REQUISITION_SUBMIT,
    LocalAction.PURCHASE_REQUISITION_REVIEW,
    LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE,
    LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER,
)

internal fun purchaseRequisitionAction(request: LocalPurchaseRequisitionRequestV1): LocalAction = when (request) {
    is LocalPurchaseRequisitionRequestV1.Submit ->
        if (request.lines.any { it.planningBasis != null }) LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER
        else LocalAction.PURCHASE_REQUISITION_SUBMIT
    is LocalPurchaseRequisitionRequestV1.Review -> LocalAction.PURCHASE_REQUISITION_REVIEW
    is LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule -> LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE
}

private data class RequisitionCursorV1(
    val reqAfter: DomainId?,
    val includeRequisitions: Boolean,
    val ruleAfter: DomainId?,
    val includeRules: Boolean,
)

private fun parseRequisitionCursor(raw: String?, canReadInventory: Boolean): RequisitionCursorV1 {
    if (raw == null) {
        return RequisitionCursorV1(
            reqAfter = null,
            includeRequisitions = true,
            ruleAfter = null,
            includeRules = canReadInventory,
        )
    }
    if (raw.startsWith("purchasing-requisitions:")) {
        val after = parseCursor(raw, "purchasing-requisitions")
        return RequisitionCursorV1(reqAfter = after, includeRequisitions = true, ruleAfter = null, includeRules = false)
    }
    if (!raw.startsWith("purchasing-req:")) invalid()
    val body = raw.removePrefix("purchasing-req:")
    val parts = body.split(';')
    if (parts.size != 2 || !parts[0].startsWith("r=") || !parts[1].startsWith("p=")) invalid()
    val rText = parts[0].removePrefix("r=")
    val pText = parts[1].removePrefix("p=")
    val reqAfter = if (rText.isEmpty()) null else try { DomainId(rText) } catch (_: IllegalArgumentException) { invalid() }
    val ruleAfter = if (pText.isEmpty()) null else try { DomainId(pText) } catch (_: IllegalArgumentException) { invalid() }
    if (reqAfter == null && ruleAfter == null) invalid()
    val includeRules = canReadInventory && ruleAfter != null
    val includeReqs = reqAfter != null
    if (!includeReqs && !includeRules) invalid()
    return RequisitionCursorV1(reqAfter, includeReqs, ruleAfter, includeRules)
}

private fun formatRequisitionCursor(nextReqAfter: DomainId?, nextRuleAfter: DomainId?): String? {
    if (nextReqAfter == null && nextRuleAfter == null) return null
    return "purchasing-req:r=${nextReqAfter?.value.orEmpty()};p=${nextRuleAfter?.value.orEmpty()}"
}

/** Pre-PO purchase requisition and reorder proposal lifecycle (#21). No stock, PO, debt, or payment effect. */
internal suspend fun purchaseRequisitionWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    val controls = query.purchasing ?: invalid()
    val reference = query.reference
    if (controls.section != LocalPurchasingSection.REQUISITIONS) invalid()
    if (reference != null && (reference.kind != LocalRecordKind.PURCHASE_REQUISITION || reference.parentId != null || query.cursor != null)) {
        invalid()
    }
    val canReadInventoryQuantities = access.hasHint(Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM))
    val cursorState = if (reference == null) parseRequisitionCursor(query.cursor, canReadInventoryQuantities) else null
    val requested = if (reference != null) {
        LocalPurchaseRequisitionQueryV1(
            requisitionId = reference.id,
            includePlanningSuggestions = canReadInventoryQuantities,
            includeRequisitions = true,
            includePlanningRules = false,
        )
    } else {
        val state = checkNotNull(cursorState)
        LocalPurchaseRequisitionQueryV1(
            after = state.reqAfter,
            limit = 16,
            includePlanningSuggestions = canReadInventoryQuantities,
            includeRequisitions = state.includeRequisitions,
            includePlanningRules = state.includeRules,
            planningRuleAfter = state.ruleAfter,
            planningRuleLimit = 16,
        )
    }
    val reply = access.read(LocalPurchaseRequisitionCodec.read(requested))
    val page = LocalPurchaseRequisitionCodec.decodePage(reply.payload)
    if (page.query != requested) unavailable()
    val items = page.items
    requireSortedPageCoordinates(items.map { it.requisitionId }, requested.after, page.nextAfter, requested.limit, reference?.id)
    val rules = page.planningRules
    requireSortedPageCoordinates(rules.map { it.ruleId }, requested.planningRuleAfter, page.nextPlanningRuleAfter, requested.planningRuleLimit)

    val selected = if (reference == null) null else items.singleOrNull()
    val records = items.filter { item ->
        query.search.isBlank() ||
            item.requisitionId.value == query.search ||
            item.requesterActorId.value == query.search ||
            item.needSummary.contains(query.search, ignoreCase = true) ||
            item.status.name.contains(query.search, ignoreCase = true) ||
            item.kind.name.contains(query.search, ignoreCase = true)
    }.map(::purchaseRequisitionRecord).toMutableList()
    if (selected != null) {
        records += selected.lines.map(::purchaseRequisitionLineRecord)
    }
    if (reference == null && requested.includePlanningRules) {
        page.reorderSuggestions.forEach { suggestion ->
            records += reorderSuggestionRecord(suggestion)
        }
        rules.forEach { rule ->
            records += reorderPlanningRuleRecord(rule)
        }
    }

    val forms = mutableListOf<LocalActionForm>()
    if (reference == null &&
        access.installed.has(LocalPurchaseRequisitionCodec.COMMAND) &&
        access.installed.has(LocalConfigurationProfile.QUERY) &&
        access.allow(LocalAction.PURCHASE_REQUISITION_SUBMIT)
    ) {
        forms += purchaseRequisitionSubmitForm()
    }
    val actionableSuggestions = page.reorderSuggestions.filter { it.belowMinimum && it.suggestedQuantity.scaled > 0L }
    if (reference == null &&
        canReadInventoryQuantities &&
        actionableSuggestions.isNotEmpty() &&
        access.installed.has(LocalPurchaseRequisitionCodec.COMMAND) &&
        access.allow(LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER)
    ) {
        forms += purchaseRequisitionGenerateReorderForm(actionableSuggestions)
    }
    if (reference == null &&
        access.installed.has(LocalPurchaseRequisitionCodec.COMMAND) &&
        access.installed.has(LocalConfigurationProfile.QUERY) &&
        access.allow(LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE)
    ) {
        forms += purchaseRequisitionPlanningRuleForm()
    }
    if (selected != null &&
        selected.status == LocalPurchaseRequisitionStatusV1.PENDING_REVIEW &&
        access.installed.has(LocalPurchaseRequisitionCodec.COMMAND) &&
        access.allow(LocalAction.PURCHASE_REQUISITION_REVIEW, selected.requisitionId)
    ) {
        forms += purchaseRequisitionReviewForm(selected)
    }

    val notice = text(
        "Purchase requisitions, optional min/max & lead-time rules, and Master-generated reorder proposals show sellable stock, reservations, quarantine, confirmed outstanding receipts, and projected demand separately. Expected receipts never increase sellable stock, and proposals never create a PO, stock movement, supplier debt, or payment. ${readCut(reply).english}",
        "تعرض طلبات الشراء وقواعد الحد الأدنى/الأقصى ومدة التوريد ومقترحات إعادة الطلب المولدة من الجهاز الرئيسي المخزون القابل للبيع والحجوزات والحجر الصحي والاستلامات المؤكدة قيد الانتظار والطلب المتوقع بشكل منفصل. لا تزيد الاستلامات المتوقعة المخزون القابل للبيع، ولا تنشئ المقترحات أمر شراء أو حركة مخزون أو دين مورد أو دفعًا. ${readCut(reply).arabic}",
    )
    val nextCursor = if (reference == null) formatRequisitionCursor(page.nextAfter, page.nextPlanningRuleAfter) else null
    return LocalWorkflowPage(LocalWorkflow.PURCHASING, records, forms, notice, nextCursor)
}

private fun purchaseRequisitionSubmitForm(): LocalActionForm = form(
    LocalAction.PURCHASE_REQUISITION_SUBMIT,
    listOf(
        newIdField(LocalField.REQUISITION_ID),
        choiceField(
            LocalField.REQUISITION_KIND,
            listOf(
                LocalChoice(
                    LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION.name,
                    text("Purchase requisition", "طلب شراء"),
                ),
                LocalChoice(
                    LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL.name,
                    text("Reorder proposal", "مقترح إعادة طلب"),
                ),
            ),
            initial = LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION.name,
        ),
        scalar(LocalField.NEED_SUMMARY, LocalInputKind.TEXT, maximum = 256),
        scalar(LocalField.BUSINESS_DATE, LocalInputKind.DATE),
        pagedReferenceField(LocalField.SUPPLIER_ID, LocalRecordKind.SUPPLIER, required = false),
        LocalFormField.Lines(
            LocalField.LINES,
            fieldLabel(LocalField.LINES),
            listOf(
                pagedReferenceField(LocalField.SKU_ID, LocalRecordKind.SKU),
                pagedReferenceField(LocalField.WAREHOUSE_ID, LocalRecordKind.WAREHOUSE),
                idField(LocalField.CONVERSION_ID, required = false).copy(
                    help = text(
                        "Optional published purchase unit conversion ID; leave blank to use the SKU base unit.",
                        "معرف تحويل وحدة شراء منشور اختياري؛ اتركه فارغًا لاستخدام الوحدة الأساسية للصنف.",
                    ),
                ),
                scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
                scalar(LocalField.QUANTITY_SCALE, LocalInputKind.INTEGER, required = false, maximum = 2),
                scalar(LocalField.REQUESTED_DELIVERY, LocalInputKind.DATE, required = false),
                scalar(LocalField.NOTES, LocalInputKind.TEXT, required = false, maximum = 256),
            ),
            maximumLines = 24,
        ),
    ),
    text(
        "Submit a pre-PO purchase requisition or reorder proposal for separate review. The Master stamps your authenticated actor as requester. No purchase order, stock movement, supplier debt, or payment is created.",
        "قدّم طلب شراء أو مقترح إعادة طلب قبل أمر الشراء للمراجعة المنفصلة. يسجل الجهاز الرئيسي هويتك المصادق عليها كمقدم للطلب. لا ينشأ أمر شراء أو حركة مخزون أو دين مورد أو دفع.",
    ),
)

private fun purchaseRequisitionReviewForm(requisition: LocalPurchaseRequisitionV1): LocalActionForm = form(
    LocalAction.PURCHASE_REQUISITION_REVIEW,
    listOf(
        idField(LocalField.REQUISITION_ID, requisition.requisitionId),
        revisionField(LocalField.EXPECTED_STORAGE_REVISION, requisition.revision),
        choiceField(
            LocalField.REVIEW_DECISION,
            listOf(
                LocalChoice(
                    LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO.name,
                    text("Approve for PO planning (does not create a PO)", "اعتماد لتخطيط أمر شراء (لا ينشئ أمر شراء)"),
                ),
                LocalChoice(
                    LocalPurchaseRequisitionReviewDecisionV1.REJECT.name,
                    text("Reject requisition / reorder proposal", "رفض طلب الشراء أو مقترح إعادة الطلب"),
                ),
            ),
        ),
        scalar(LocalField.REASON, LocalInputKind.TEXT, maximum = 256),
    ),
    text(
        "Record an explicit review outcome for this pending requisition. Approving for PO records the planning decision only; creating an actual purchase order remains a separate PO approval workflow.",
        "سجل نتيجة مراجعة صريحة لهذا الطلب المعلق. يسجل الاعتماد لتخطيط أمر الشراء قرار التخطيط فقط؛ ويبقى إنشاء أمر الشراء الفعلي مسار اعتماد مستقلًا.",
    ),
)

private fun purchaseRequisitionPlanningRuleForm(): LocalActionForm = form(
    LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE,
    listOf(
        newIdField(LocalField.PLANNING_RULE_ID),
        scalar(LocalField.EXPECTED_STORAGE_REVISION, LocalInputKind.INTEGER, required = false, maximum = 18),
        pagedReferenceField(LocalField.SKU_ID, LocalRecordKind.SKU),
        pagedReferenceField(LocalField.WAREHOUSE_ID, LocalRecordKind.WAREHOUSE),
        scalar(LocalField.MIN_QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
        scalar(LocalField.MAX_QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
        scalar(LocalField.LEAD_TIME_DAYS, LocalInputKind.INTEGER, maximum = 4),
        scalar(LocalField.DAILY_PROJECTED_DEMAND, LocalInputKind.DECIMAL, maximum = 24),
        scalar(LocalField.ACTIVE, LocalInputKind.CHECKBOX, LocalScalarValue.Flag(true)),
    ),
    text(
        "Configure optional min/max stock thresholds and lead-time demand per SKU and warehouse for Master-calculated reorder proposals.",
        "أعدّ حدود المخزون الدنيا/القصوى ومدة التوريد الاختيارية لكل صنف ومخزن لتوليد مقترحات إعادة الطلب من الجهاز الرئيسي.",
    ),
)

private fun purchaseRequisitionGenerateReorderForm(suggestions: List<LocalReorderProposalSuggestionV1>): LocalActionForm = form(
    LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER,
    listOf(
        newIdField(LocalField.REQUISITION_ID),
        choiceField(
            LocalField.PLANNING_RULE_ID,
            suggestions.map { s ->
                LocalChoice(
                    s.ruleId.value,
                    text(
                        "SKU ${s.skuId.value} · Suggested ${fixedDecimal(s.suggestedQuantity.scaled, s.suggestedQuantity.scale)} (sellable ${fixedDecimal(s.sellableQuantity.scaled, s.sellableQuantity.scale)}, reserved ${fixedDecimal(s.reservedQuantity.scaled, s.reservedQuantity.scale)}, quarantine ${fixedDecimal(s.quarantinedQuantity.scaled, s.quarantinedQuantity.scale)}, expected ${fixedDecimal(s.expectedReceiptsQuantity.scaled, s.expectedReceiptsQuantity.scale)}, demand ${fixedDecimal(s.projectedDemandQuantity.scaled, s.projectedDemandQuantity.scale)})",
                        "صنف ${s.skuId.value} · مقترح ${fixedDecimal(s.suggestedQuantity.scaled, s.suggestedQuantity.scale)}",
                    ),
                )
            },
        ),
        scalar(LocalField.NEED_SUMMARY, LocalInputKind.TEXT, maximum = 256),
        scalar(LocalField.BUSINESS_DATE, LocalInputKind.DATE),
        pagedReferenceField(LocalField.SUPPLIER_ID, LocalRecordKind.SUPPLIER, required = false),
        scalar(LocalField.REQUESTED_DELIVERY, LocalInputKind.DATE, required = false),
        scalar(LocalField.NOTES, LocalInputKind.TEXT, required = false, maximum = 256),
    ),
    text(
        "Generate a REORDER_PROPOSAL directly from the Master's computed shortfall and separate stock/receipt/demand basis. No quantity is entered manually and no PO, stock movement, or payable is created.",
        "ولّد مقترح إعادة طلب مباشرةً من العجز المحسوب في الجهاز الرئيسي مع إظهار المخزون والاستلامات المتوقعة والطلب بشكل منفصل دون إنشاء أمر شراء أو حركة مخزون أو مستحق.",
    ),
)

internal suspend fun preparePurchaseRequisition(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    val input = InputValues(intent.values)
    val request = when (intent.action) {
        LocalAction.PURCHASE_REQUISITION_SUBMIT -> preparePurchaseRequisitionSubmit(access, intent, input)
        LocalAction.PURCHASE_REQUISITION_REVIEW -> preparePurchaseRequisitionReview(access, intent, input)
        LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE -> prepareConfigurePlanningRule(access, intent, input)
        LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER -> prepareGenerateReorderProposal(access, intent, input)
        else -> invalid()
    }
    input.finish()
    return MutationRequest(intent.operationId, request.command, normalizeLocalRequest(request.command, request.payload))
}

private suspend fun preparePurchaseRequisitionSubmit(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.reference != null) invalid(LocalField.REQUISITION_ID)
    val id = input.id(LocalField.REQUISITION_ID)
    access.requireAction(intent.action, id)
    val kind = when (input.choice(LocalField.REQUISITION_KIND)) {
        LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION.name -> LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION
        LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL.name -> LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL
        else -> invalid(LocalField.REQUISITION_KIND)
    }
    val needSummary = input.text(LocalField.NEED_SUMMARY)
    if (needSummary.isBlank() || needSummary.length > 256 || needSummary.any(Char::isISOControl)) invalid(LocalField.NEED_SUMMARY)
    val requestedDate = input.date(LocalField.BUSINESS_DATE)
    val preferredSupplier = input.optionalReference(LocalField.SUPPLIER_ID, LocalRecordKind.SUPPLIER)?.let { selected ->
        if (selected.revision == null || selected.parentId != null) invalid(LocalField.SUPPLIER_ID)
        purchasingSupplier(access, selected.id, selected.revision).id
    }
    if (intent.lineField != LocalField.LINES || intent.lines.size !in 1..24) invalid(LocalField.LINES)
    val lines = intent.lines.map { row ->
        val line = InputValues(row.values)
        val sku = line.reference(LocalField.SKU_ID, LocalRecordKind.SKU)
        if (sku.revision == null || sku.parentId != null) invalid(LocalField.SKU_ID)
        val (detail, item) = skuDetail(access, sku.id)
        if ((item.revision != sku.revision && detail.skuRevision != sku.revision) || !detail.active ||
            item.active != true || !detail.canPurchase || detail.tracking == LocalTrackingV1.NONE
        ) invalid(LocalField.SKU_ID)
        val warehouse = line.reference(LocalField.WAREHOUSE_ID, LocalRecordKind.WAREHOUSE)
        if (warehouse.revision == null || warehouse.parentId != null) invalid(LocalField.WAREHOUSE_ID)
        val destination = configurationRead(
            access,
            LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, id = warehouse.id),
        ).page
        val destinationRow = destination.items.singleOrNull() ?: invalid(LocalField.WAREHOUSE_ID)
        val destinationDetail = destination.detail as? LocalConfigurationDetailV1.Warehouse ?: invalid(LocalField.WAREHOUSE_ID)
        if (destinationRow.id != warehouse.id || destinationDetail.value.id != warehouse.id) unavailable()
        if (destinationRow.revision != warehouse.revision || destinationRow.active != true || !destinationDetail.value.active) {
            invalid(LocalField.WAREHOUSE_ID)
        }
        val conversionId = line.optionalId(LocalField.CONVERSION_ID)
        val conversion = conversionId?.let { selected ->
            detail.conversions.singleOrNull { it.id == selected } ?: invalid(LocalField.CONVERSION_ID)
        }
        val unitId = conversion?.sourceUnitId ?: detail.baseUnitId
        val scale = line.optionalInteger(LocalField.QUANTITY_SCALE)?.toInt() ?: detail.quantityScale
        if (scale !in 0..6 || (conversion == null && scale != detail.quantityScale)) invalid(LocalField.QUANTITY_SCALE)
        val quantity = try {
            Quantity.parse(unitId, line.decimal(LocalField.QUANTITY), scale).requirePositive()
        } catch (_: IllegalArgumentException) {
            invalid(LocalField.QUANTITY)
        } catch (_: ArithmeticException) {
            invalid(LocalField.QUANTITY)
        }
        if (conversion == null && detail.tracking == LocalTrackingV1.SERIAL) {
            try { quantity.requireWholeUnits() } catch (_: IllegalArgumentException) { invalid(LocalField.QUANTITY) }
        }
        val neededByDate = line.optionalDate(LocalField.REQUESTED_DELIVERY)
        val note = line.optionalText(LocalField.NOTES)?.takeIf { it.isNotEmpty() }
        if (note != null && (note.length > 256 || note.any(Char::isISOControl))) invalid(LocalField.NOTES)
        line.finish()
        LocalPurchaseRequisitionLineV1(row.lineId, sku.id, warehouse.id, quantity, neededByDate, note)
    }
    return LocalPurchaseRequisitionCodec.command(
        intent.operationId,
        LocalPurchaseRequisitionRequestV1.Submit(id, kind, needSummary, requestedDate, preferredSupplier, lines),
    )
}

private suspend fun preparePurchaseRequisitionReview(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.lineField != null || intent.lines.isNotEmpty()) invalid(LocalField.LINES)
    val id = input.id(LocalField.REQUISITION_ID)
    val reference = intent.reference
    if (reference == null || reference.kind != LocalRecordKind.PURCHASE_REQUISITION || reference.id != id || reference.parentId != null) {
        invalid(LocalField.REQUISITION_ID)
    }
    access.requireAction(intent.action, id)
    val expectedRevision = input.revision(LocalField.EXPECTED_STORAGE_REVISION)
    val decision = when (input.choice(LocalField.REVIEW_DECISION)) {
        LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO.name -> LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO
        LocalPurchaseRequisitionReviewDecisionV1.REJECT.name -> LocalPurchaseRequisitionReviewDecisionV1.REJECT
        else -> invalid(LocalField.REVIEW_DECISION)
    }
    val reviewNote = input.text(LocalField.REASON)
    if (reviewNote.isBlank() || reviewNote.length > 256 || reviewNote.any(Char::isISOControl)) invalid(LocalField.REASON)
    return LocalPurchaseRequisitionCodec.command(
        intent.operationId,
        LocalPurchaseRequisitionRequestV1.Review(id, expectedRevision, decision, reviewNote),
    )
}

private suspend fun prepareConfigurePlanningRule(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.reference != null || intent.lineField != null || intent.lines.isNotEmpty()) invalid()
    val ruleId = input.id(LocalField.PLANNING_RULE_ID)
    access.requireAction(intent.action, ruleId)
    val expectedRevision = input.optionalRevision(LocalField.EXPECTED_STORAGE_REVISION)
    val sku = input.reference(LocalField.SKU_ID, LocalRecordKind.SKU)
    if (sku.revision == null || sku.parentId != null) invalid(LocalField.SKU_ID)
    val (detail, item) = skuDetail(access, sku.id)
    if ((item.revision != sku.revision && detail.skuRevision != sku.revision) || !detail.active ||
        item.active != true || !detail.canPurchase || detail.tracking == LocalTrackingV1.NONE
    ) invalid(LocalField.SKU_ID)
    val warehouse = input.reference(LocalField.WAREHOUSE_ID, LocalRecordKind.WAREHOUSE)
    if (warehouse.revision == null || warehouse.parentId != null) invalid(LocalField.WAREHOUSE_ID)
    val destination = configurationRead(
        access,
        LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, id = warehouse.id),
    ).page
    val destinationRow = destination.items.singleOrNull() ?: invalid(LocalField.WAREHOUSE_ID)
    val destinationDetail = destination.detail as? LocalConfigurationDetailV1.Warehouse ?: invalid(LocalField.WAREHOUSE_ID)
    if (destinationRow.id != warehouse.id || destinationDetail.value.id != warehouse.id) unavailable()
    if (destinationRow.revision != warehouse.revision || destinationRow.active != true || !destinationDetail.value.active) {
        invalid(LocalField.WAREHOUSE_ID)
    }
    val minQty = try {
        Quantity.parse(detail.baseUnitId, input.decimal(LocalField.MIN_QUANTITY), detail.quantityScale)
            .also { require(it.scaled >= 0L) }
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.MIN_QUANTITY)
    } catch (_: ArithmeticException) {
        invalid(LocalField.MIN_QUANTITY)
    }
    val maxQty = try {
        Quantity.parse(detail.baseUnitId, input.decimal(LocalField.MAX_QUANTITY), detail.quantityScale)
            .requirePositive()
            .also { require(it.scaled >= minQty.scaled) }
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.MAX_QUANTITY)
    } catch (_: ArithmeticException) {
        invalid(LocalField.MAX_QUANTITY)
    }
    val leadTimeDays = input.integer(LocalField.LEAD_TIME_DAYS).let {
        if (it !in 0L..365L) invalid(LocalField.LEAD_TIME_DAYS)
        it.toInt()
    }
    val dailyDemand = try {
        Quantity.parse(detail.baseUnitId, input.decimal(LocalField.DAILY_PROJECTED_DEMAND), detail.quantityScale)
            .also { require(it.scaled >= 0L) }
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.DAILY_PROJECTED_DEMAND)
    } catch (_: ArithmeticException) {
        invalid(LocalField.DAILY_PROJECTED_DEMAND)
    }
    if (detail.tracking == LocalTrackingV1.SERIAL) {
        try {
            minQty.requireWholeUnits(); maxQty.requireWholeUnits(); dailyDemand.requireWholeUnits()
        } catch (_: IllegalArgumentException) { invalid(LocalField.MIN_QUANTITY) }
    }
    val active = input.flag(LocalField.ACTIVE)
    return LocalPurchaseRequisitionCodec.command(
        intent.operationId,
        LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
            requisitionId = ruleId,
            expectedRevision = expectedRevision,
            skuId = sku.id,
            warehouseId = warehouse.id,
            minQuantity = minQty,
            maxQuantity = maxQty,
            leadTimeDays = leadTimeDays,
            dailyProjectedDemand = dailyDemand,
            active = active,
        ),
    )
}

private suspend fun prepareGenerateReorderProposal(
    access: GatewayAccess,
    intent: LocalCommandIntent,
    input: InputValues,
): MutationRequest {
    if (intent.reference != null || intent.lineField != null || intent.lines.isNotEmpty()) invalid()
    val requisitionId = input.id(LocalField.REQUISITION_ID)
    access.requireAction(intent.action, requisitionId)
    val ruleId = try { DomainId(input.choice(LocalField.PLANNING_RULE_ID)) } catch (_: IllegalArgumentException) {
        invalid(LocalField.PLANNING_RULE_ID)
    }
    val needSummary = input.text(LocalField.NEED_SUMMARY)
    if (needSummary.isBlank() || needSummary.length > 256 || needSummary.any(Char::isISOControl)) invalid(LocalField.NEED_SUMMARY)
    val requestedDate = input.date(LocalField.BUSINESS_DATE)
    val preferredSupplier = input.optionalReference(LocalField.SUPPLIER_ID, LocalRecordKind.SUPPLIER)?.let { selected ->
        if (selected.revision == null || selected.parentId != null) invalid(LocalField.SUPPLIER_ID)
        purchasingSupplier(access, selected.id, selected.revision).id
    }
    val neededByDate = input.optionalDate(LocalField.REQUESTED_DELIVERY)
    val note = input.optionalText(LocalField.NOTES)?.takeIf { it.isNotEmpty() }
    if (note != null && (note.length > 256 || note.any(Char::isISOControl))) invalid(LocalField.NOTES)

    // Read fresh Master-computed planning basis & suggested quantity for this exact ruleId
    // (works for any rule regardless of page index; requires INVENTORY_QUANTITY_READ + PURCHASING_READ).
    val planningQuery = LocalPurchaseRequisitionQueryV1(
        includePlanningSuggestions = true,
        includeRequisitions = false,
        includePlanningRules = true,
        planningRuleId = ruleId,
    )
    val planningReply = access.read(LocalPurchaseRequisitionCodec.read(planningQuery))
    val planningPage = LocalPurchaseRequisitionCodec.decodePage(planningReply.payload)
    if (planningPage.query != planningQuery) unavailable()
    val suggestion = planningPage.reorderSuggestions.singleOrNull { it.ruleId == ruleId } ?: invalid(LocalField.PLANNING_RULE_ID)
    if (!suggestion.belowMinimum || suggestion.suggestedQuantity.scaled <= 0L) invalid(LocalField.PLANNING_RULE_ID)
    val basis = suggestion.toBasisSnapshot()
    val line = LocalPurchaseRequisitionLineV1(
        lineId = DomainId.random(),
        skuId = suggestion.skuId,
        warehouseId = suggestion.warehouseId,
        quantity = suggestion.suggestedQuantity,
        neededByDate = neededByDate,
        note = note,
        planningBasis = basis,
    )
    return LocalPurchaseRequisitionCodec.command(
        intent.operationId,
        LocalPurchaseRequisitionRequestV1.Submit(
            requisitionId = requisitionId,
            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
            needSummary = needSummary,
            requestedDate = requestedDate,
            preferredSupplierId = preferredSupplier,
            lines = listOf(line),
        ),
    )
}

internal fun purchaseRequisitionSummary(request: MutationRequest): List<LocalRecordValue> {
    if (request.command != LocalPurchaseRequisitionCodec.COMMAND || request.actionApprovalId != null) unavailable()
    return when (val value = LocalPurchaseRequisitionCodec.decode(request.payload)) {
        is LocalPurchaseRequisitionRequestV1.Submit -> buildList {
            add(recordValue(fieldLabel(LocalField.REQUISITION_ID), literal(value.requisitionId.value)))
            add(recordValue(fieldLabel(LocalField.REQUISITION_KIND), when (value.kind) {
                LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION -> text("Purchase requisition", "طلب شراء")
                LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL -> text("Reorder proposal", "مقترح إعادة طلب")
            }))
            add(recordValue(fieldLabel(LocalField.NEED_SUMMARY), literal(value.needSummary)))
            add(recordValue(fieldLabel(LocalField.BUSINESS_DATE), formatBusinessDateText(value.requestedDate)))
            value.preferredSupplierId?.let { add(recordValue(fieldLabel(LocalField.SUPPLIER_ID), literal(it.value))) }
            add(recordValue(text("Requested line count", "عدد السطور المطلوبة"), literal(value.lines.size.toString())))
            value.lines.take(8).forEachIndexed { idx, line ->
                add(
                    recordValue(
                        text("Line ${idx + 1}", "السطر ${idx + 1}"),
                        literal("${line.skuId.value} · ${line.warehouseId.value} · ${fixedDecimal(line.quantity.scaled, line.quantity.scale)}"),
                    ),
                )
            }
        }
        is LocalPurchaseRequisitionRequestV1.Review -> listOf(
            recordValue(fieldLabel(LocalField.REQUISITION_ID), literal(value.requisitionId.value)),
            recordValue(fieldLabel(LocalField.EXPECTED_STORAGE_REVISION), literal(value.expectedRevision.value.toString())),
            recordValue(fieldLabel(LocalField.REVIEW_DECISION), when (value.decision) {
                LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO -> text("Approve for PO", "اعتماد لأمر شراء")
                LocalPurchaseRequisitionReviewDecisionV1.REJECT -> text("Reject", "رفض")
            }),
            recordValue(fieldLabel(LocalField.REASON), literal(value.reviewNote)),
        )
        is LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule -> listOf(
            recordValue(fieldLabel(LocalField.PLANNING_RULE_ID), literal(value.requisitionId.value)),
            recordValue(fieldLabel(LocalField.SKU_ID), literal(value.skuId.value)),
            recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(value.warehouseId.value)),
            recordValue(fieldLabel(LocalField.MIN_QUANTITY), quantityText(value.minQuantity)),
            recordValue(fieldLabel(LocalField.MAX_QUANTITY), quantityText(value.maxQuantity)),
            recordValue(fieldLabel(LocalField.LEAD_TIME_DAYS), literal(value.leadTimeDays.toString())),
            recordValue(fieldLabel(LocalField.DAILY_PROJECTED_DEMAND), quantityText(value.dailyProjectedDemand)),
        )
    }
}

internal fun purchaseRequisitionRecorded(
    entry: StoredClientIntentV1,
    reply: MutationReply.Recorded,
): LocalOperationResult.Recorded {
    val decision = if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    val parsed = LocalPurchaseRequisitionCodec.decodeResult(reply.result)
    return when (parsed) {
        is LocalPurchaseRequisitionResultV1.Recorded -> {
            if (!reply.committed) unavailable()
            val req = parsed.requisition
            val kindText = when (req.kind) {
                LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION -> text("Purchase requisition", "طلب شراء")
                LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL -> text("Reorder proposal", "مقترح إعادة طلب")
            }
            val statusText = purchaseRequisitionStatusLabel(req.status)
            LocalOperationResult.Recorded(
                reply.operationId,
                decision,
                text(
                    "Purchase requisition recorded (${kindText.english} · ${statusText.english}). No PO, stock movement, supplier debt, or payment was posted.",
                    "تم تسجيل طلب الشراء (${kindText.arabic} · ${statusText.arabic}). لم يُنشأ أمر شراء أو حركة مخزون أو دين مورد أو دفع.",
                ),
                purchaseRequisitionRecord(req),
                reply.replayed,
            )
        }
        is LocalPurchaseRequisitionResultV1.PlanningRuleRecorded -> {
            if (!reply.committed) unavailable()
            LocalOperationResult.Recorded(
                reply.operationId,
                decision,
                text(
                    "Reorder planning rule saved. Suggestions are read-only planning guidance and create no PO, stock movement, or payable.",
                    "تم حفظ قاعدة تخطيط إعادة الطلب. المقترحات إرشادية للتخطيط فقط ولا تنشئ أمر شراء أو حركة مخزون أو مستحقًا.",
                ),
                reorderPlanningRuleRecord(parsed.rule),
                reply.replayed,
            )
        }
        is LocalPurchaseRequisitionResultV1.Refused -> {
            if (reply.committed) unavailable()
            val reasonText = localizedBackendCodeText(parsed.reason.name)
            LocalOperationResult.Recorded(
                reply.operationId,
                decision,
                text(
                    "Purchase requisition operation refused: ${reasonText.english}",
                    "رُفضت عملية طلب الشراء: ${reasonText.arabic}",
                ),
                null,
                reply.replayed,
                rejectionCode = parsed.reason.name,
            )
        }
    }
}

private fun purchaseRequisitionRecord(value: LocalPurchaseRequisitionV1): LocalRecord {
    val kindText = when (value.kind) {
        LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION -> text("Purchase requisition", "طلب شراء")
        LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL -> text("Reorder proposal", "مقترح إعادة طلب")
    }
    val statusText = purchaseRequisitionStatusLabel(value.status)
    return LocalRecord(
        LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION, value.requisitionId),
        literal(value.needSummary),
        text("${kindText.english} · ${statusText.english}", "${kindText.arabic} · ${statusText.arabic}"),
        buildList {
            add(recordValue(fieldLabel(LocalField.REQUISITION_ID), literal(value.requisitionId.value)))
            add(recordValue(fieldLabel(LocalField.REQUISITION_KIND), kindText))
            add(recordValue(text("Status", "الحالة"), literal(value.status.name)))
            add(recordValue(fieldLabel(LocalField.EXPECTED_STORAGE_REVISION), literal(value.revision.value.toString())))
            add(recordValue(fieldLabel(LocalField.NEED_SUMMARY), literal(value.needSummary)))
            add(recordValue(fieldLabel(LocalField.BUSINESS_DATE), formatBusinessDateText(value.requestedDate)))
            add(recordValue(text("Requester employee", "الموظف مقدم الطلب"), literal(value.requesterActorId.value)))
            add(recordValue(text("Submitted at", "وقت التقديم"), formatInstantText(value.submittedAt)))
            value.preferredSupplierId?.let { add(recordValue(fieldLabel(LocalField.SUPPLIER_ID), literal(it.value))) }
            add(recordValue(text("Requested line count", "عدد السطور المطلوبة"), literal(value.lines.size.toString())))
            value.reviewedByActorId?.let { add(recordValue(text("Reviewed by employee", "الموظف المراجع"), literal(it.value))) }
            value.reviewedAt?.let { add(recordValue(text("Reviewed at", "وقت المراجعة"), formatInstantText(it))) }
            value.reviewNote?.let { add(recordValue(text("Review outcome note", "ملاحظة نتيجة المراجعة"), literal(it))) }
        },
        supplierId = value.preferredSupplierId,
    )
}

private fun purchaseRequisitionLineRecord(line: LocalPurchaseRequisitionLineV1): LocalRecord = LocalRecord(
    LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION_LINE, line.lineId),
    literal(line.skuId.value),
    quantityText(line.quantity),
    buildList {
        add(recordValue(fieldLabel(LocalField.SKU_ID), literal(line.skuId.value)))
        add(recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(line.warehouseId.value)))
        add(recordValue(fieldLabel(LocalField.QUANTITY), quantityText(line.quantity)))
        line.neededByDate?.let { add(recordValue(fieldLabel(LocalField.REQUESTED_DELIVERY), formatBusinessDateText(it))) }
        line.note?.let { add(recordValue(fieldLabel(LocalField.NOTES), literal(it))) }
        line.planningBasis?.let { basis ->
            add(recordValue(fieldLabel(LocalField.PLANNING_RULE_ID), literal(basis.ruleId.value)))
            add(recordValue(text("Sellable stock", "المخزون القابل للبيع"), quantityText(basis.sellableQuantity)))
            add(recordValue(text("Active reservations", "الحجوزات النشطة"), quantityText(basis.reservedQuantity)))
            add(recordValue(text("Quarantined units", "الوحدات بالحجر الصحي"), quantityText(basis.quarantinedQuantity)))
            add(recordValue(text("Confirmed outstanding receipts", "الاستلامات المؤكدة قيد الانتظار"), quantityText(basis.expectedReceiptsQuantity)))
            add(recordValue(text("Projected lead-time demand", "الطلب المتوقع خلال مدة التوريد"), quantityText(basis.projectedDemandQuantity)))
            add(recordValue(text("Suggested order quantity", "كمية الطلب المقترحة"), quantityText(basis.suggestedQuantity)))
        }
    },
    selectable = false,
)

private fun reorderPlanningRuleRecord(rule: LocalReorderPlanningRuleV1): LocalRecord = LocalRecord(
    LocalRecordReference(LocalRecordKind.REORDER_PLANNING_RULE, rule.ruleId, rule.revision),
    text("Reorder planning rule", "قاعدة تخطيط إعادة الطلب"),
    if (rule.active) text("${rule.skuId.value} · Active", "${rule.skuId.value} · نشط")
    else text("${rule.skuId.value} · Inactive", "${rule.skuId.value} · غير نشط"),
    listOf(
        recordValue(fieldLabel(LocalField.PLANNING_RULE_ID), literal(rule.ruleId.value)),
        recordValue(fieldLabel(LocalField.SKU_ID), literal(rule.skuId.value)),
        recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(rule.warehouseId.value)),
        recordValue(fieldLabel(LocalField.MIN_QUANTITY), quantityText(rule.minQuantity)),
        recordValue(fieldLabel(LocalField.MAX_QUANTITY), quantityText(rule.maxQuantity)),
        recordValue(fieldLabel(LocalField.LEAD_TIME_DAYS), literal(rule.leadTimeDays.toString())),
        recordValue(fieldLabel(LocalField.DAILY_PROJECTED_DEMAND), quantityText(rule.dailyProjectedDemand)),
        recordValue(text("Active", "نشط"), yesNoText(rule.active)),
    ),
    selectable = false,
)

private fun reorderSuggestionRecord(s: LocalReorderProposalSuggestionV1): LocalRecord = LocalRecord(
    LocalRecordReference(LocalRecordKind.REORDER_SUGGESTION, s.ruleId, s.ruleRevision),
    text(
        if (s.belowMinimum) "Reorder suggestion (below minimum)" else "Reorder status (at/above minimum)",
        if (s.belowMinimum) "مقترح إعادة طلب (أقل من الحد الأدنى)" else "حالة إعادة الطلب (عند أو أعلى من الحد الأدنى)",
    ),
    quantityText(s.suggestedQuantity),
    listOf(
        recordValue(fieldLabel(LocalField.PLANNING_RULE_ID), literal(s.ruleId.value)),
        recordValue(fieldLabel(LocalField.SKU_ID), literal(s.skuId.value)),
        recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(s.warehouseId.value)),
        recordValue(text("Sellable stock", "المخزون القابل للبيع"), quantityText(s.sellableQuantity)),
        recordValue(text("Active reservations", "الحجوزات النشطة"), quantityText(s.reservedQuantity)),
        recordValue(text("Quarantined units", "الوحدات بالحجر الصحي"), quantityText(s.quarantinedQuantity)),
        recordValue(text("Confirmed outstanding receipts", "الاستلامات المؤكدة قيد الانتظار"), quantityText(s.expectedReceiptsQuantity)),
        recordValue(text("Projected lead-time demand", "الطلب المتوقع خلال مدة التوريد"), quantityText(s.projectedDemandQuantity)),
        recordValue(fieldLabel(LocalField.MIN_QUANTITY), quantityText(s.minQuantity)),
        recordValue(fieldLabel(LocalField.MAX_QUANTITY), quantityText(s.maxQuantity)),
        recordValue(fieldLabel(LocalField.LEAD_TIME_DAYS), literal(s.leadTimeDays.toString())),
        recordValue(text("Suggested order quantity", "كمية الطلب المقترحة"), quantityText(s.suggestedQuantity)),
    ),
    selectable = false,
)
