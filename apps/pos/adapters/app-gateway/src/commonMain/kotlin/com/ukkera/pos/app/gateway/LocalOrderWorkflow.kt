package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.LocalConfigurationDetailV1
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalConfigurationQueryV1
import com.ukkera.pos.catalog.store.LocalFulfillmentV1
import com.ukkera.pos.catalog.store.LocalTrackingV1
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.Quantity

internal data class OrderWorkflowCut(val reply: ReadReply.Data, val orders: List<LocalOrderViewV1>,
    val nextAfter: DomainId?, val stockProfiles: Map<DomainId, LocalOrderStockProfileV2>)

/** Old readers remain usable for display, but a missing discriminator cannot select a writer. */
internal suspend fun orderRead(access: GatewayAccess, query: LocalOrderQueryV1): OrderWorkflowCut {
    if (access.installed.has(LocalOrderReadCodecV2.QUERY)) {
        val reply = access.read(LocalOrderReadCodecV2.request(query))
        val result = LocalOrderReadCodecV2.decode(reply.payload)
        if (result.orders.map { it.order.orderId }.distinct().size != result.orders.size) unavailable()
        return OrderWorkflowCut(reply, result.orders.map { it.order }, result.nextAfter,
            result.orders.associate { it.order.orderId to it.stockProfile })
    }
    val reply = access.read(LocalOrderReadCodec.request(query))
    val result = LocalOrderReadCodec.decode(reply.payload)
    return OrderWorkflowCut(reply, result.orders, result.nextAfter, emptyMap())
}

private fun orderFormVersion(access: GatewayAccess, profile: LocalOrderStockProfileV2?): Int? = when (profile) {
    LocalOrderStockProfileV2.NORMALIZED -> 2.takeIf { access.installed.has(LocalCollectionStockCodecV2.COMMAND) }
    LocalOrderStockProfileV2.LEGACY_BOUNDED -> 1.takeIf { access.installed.has(LocalSalesStoreProfile.ORDER_COMMAND) }
    null -> null
}

internal fun requireStockProfile(profile: LocalOrderStockProfileV2?, formVersion: Int) {
    if (profile == null) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    if (formVersion != when (profile) {
        LocalOrderStockProfileV2.LEGACY_BOUNDED -> 1
        LocalOrderStockProfileV2.NORMALIZED -> 2
    }) invalid()
}

internal suspend fun orderWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    if (access.installed.isPaymentCorrectionsOnly || query.reference?.kind in paymentCorrectionRecordKinds || isPaymentCorrectionSearch(query.search)) return paymentCorrectionWorkflow(access, query)
    if (access.installed.isCustomerReceiptsOnly || query.reference?.kind in customerReceiptRecordKinds || isCustomerReceiptSearch(query.search)) return customerReceiptWorkflow(access, query)
    if (query.reference?.kind in immutableDocumentRecordKinds || isImmutableDocumentSearch(query.search)) return immutableDocumentWorkflow(access, query)
    val trimmedSearch = query.search.trim()
    if (trimmedSearch.startsWith("manager:")) return managerOrderWorkflow(access, query.copy(search = trimmedSearch))
    if (trimmedSearch.startsWith("reassign:")) return managerReassignmentWorkflow(access, query.copy(search = trimmedSearch))
    val financialReference = query.reference?.takeIf { it.kind in setOf(LocalRecordKind.COLLECTION, LocalRecordKind.SALE) } ?: when {
        trimmedSearch.startsWith("collection:") -> LocalRecordReference(LocalRecordKind.COLLECTION, searchedId(trimmedSearch.removePrefix("collection:").trim()))
        trimmedSearch.startsWith("sale:") -> LocalRecordReference(LocalRecordKind.SALE, searchedId(trimmedSearch.removePrefix("sale:").trim()))
        else -> null
    }
    if (financialReference != null) return collectionWorkflow(access, query.copy(reference = financialReference))
    val incoming = trimmedSearch.startsWith("handoff:")
    val searchedOrder = when {
        incoming -> searchedId(trimmedSearch.removePrefix("handoff:").trim())
        trimmedSearch.startsWith("order:") -> searchedId(trimmedSearch.removePrefix("order:").trim())
        query.workflow == LocalWorkflow.ORDERS && trimmedSearch.length == 36 -> runCatching { DomainId(trimmedSearch) }.getOrNull()
        else -> null
    }
    val orderId = query.reference?.takeIf { it.kind == LocalRecordKind.ORDER }?.id ?: searchedOrder
    query.reference?.let { if (it.kind !in setOf(LocalRecordKind.ORDER, LocalRecordKind.SKU, LocalRecordKind.COLLECTION)) invalid() }
    if (orderId != null) {
        val result = orderRead(access, if (incoming) LocalOrderQueryV1.Handoff(orderId) else LocalOrderQueryV1.Order(orderId))
        val read = result.reply
        val order = result.orders.singleOrNull() ?: return LocalWorkflowPage(query.workflow, emptyList(), emptyList(),
            text("No order is available to this actor for that request.", "لا يوجد طلب متاح لهذا المستخدم وفق هذا الطلب."))
        if (order.orderId != orderId || !incoming && order.ownerId != access.view.actorId || incoming && order.handoffRecipientId != access.view.actorId) unavailable()
        val forms = mutableListOf<LocalActionForm>()
        val base = listOf(idField(LocalField.ORDER_ID, order.orderId), revisionField(LocalField.EXPECTED_REVISION, order.revision))
        val profile = result.stockProfiles[orderId]
        val version = orderFormVersion(access, profile)
        if (version != null) {
            val handoffInstalled = !access.installed.isLanBusiness || version == 2
            if (handoffInstalled && incoming && query.workflow == LocalWorkflow.ORDERS && order.handoffId != null && access.allow(LocalAction.ORDER_ACCEPT_HANDOFF, orderId))
                forms += form(LocalAction.ORDER_ACCEPT_HANDOFF, base + listOf(idField(LocalField.HANDOFF_ID, order.handoffId), newIdField(LocalField.EVIDENCE_ID), instantField(LocalField.OCCURRED_AT)), version = version)
            else if (!incoming && order.collectionId == null && order.saleId == null) {
                if (order.handoffId == null && access.allow(LocalAction.ORDER_REPLACE, orderId)) orderSelectionForm(access, version, order)?.let(forms::add)
                if (version == 2 && order.handoffId == null && access.allow(LocalAction.ORDER_CANCEL, orderId)) forms += form(
                    LocalAction.ORDER_CANCEL,
                    base,
                    text(
                        "Cancel this unlocked order without collecting money or reserving stock.",
                        "إلغاء هذا الطلب غير المقفل دون تحصيل أموال أو حجز مخزون.",
                    ),
                    version = 2,
                )
                if (query.workflow == LocalWorkflow.ORDERS) {
                    if (handoffInstalled && order.handoffId == null && access.allow(LocalAction.ORDER_OFFER_HANDOFF, orderId)) forms += form(LocalAction.ORDER_OFFER_HANDOFF,
                        base + listOf(newIdField(LocalField.HANDOFF_ID), idField(LocalField.RECIPIENT_ID), newIdField(LocalField.EVIDENCE_ID), instantField(LocalField.OCCURRED_AT)),
                        text("An offer only: the named employee must separately authenticate and accept. Ownership is not silently reassigned.",
                            "عرض فقط: يجب على الموظف المقصود تسجيل الدخول والقبول بشكل منفصل. لا تُنقل الملكية ضمنيًا."), version = version)
                    if (handoffInstalled && order.handoffId != null && access.allow(LocalAction.ORDER_CANCEL_HANDOFF, orderId)) forms += form(LocalAction.ORDER_CANCEL_HANDOFF,
                        base + idField(LocalField.HANDOFF_ID, order.handoffId), version = version)
                }
            }
        }
        if (!incoming) {
            if (query.workflow == LocalWorkflow.CHECKOUT) atomicCounterCheckoutForm(access, order, profile)?.let(forms::add)
            collectionBeginForm(access, order, profile)?.let(forms::add)
        }
        val offset = offsetCursor(query.cursor, "order-lines", order.selection.lines.size)
        val lines = order.selection.lines.drop(offset).take(20)
        val records = mutableListOf(orderRecord(order))
        records += lines.map { line ->
            val price = order.lines.singleOrNull { it.portionId == line.portionId }
            LocalRecord(LocalRecordReference(LocalRecordKind.ORDER_LINE, line.portionId), text("Order portion", "جزء الطلب"), values = buildList {
                add(recordValue(fieldLabel(LocalField.SKU_ID), literal(line.itemId.value)))
                add(recordValue(fieldLabel(LocalField.LINE_ID), literal(line.lineId.value)))
                add(recordValue(fieldLabel(LocalField.QUANTITY), quantityText(line.quantity)))
                price?.let { add(recordValue(text("Recorded payable", "المستحق المسجل"), moneyText(it.payable))) }
                line.variantId?.let { add(recordValue(fieldLabel(LocalField.VARIANT_ID), literal(it.value))) }
                if (line.modifierIds.isNotEmpty()) add(recordValue(fieldLabel(LocalField.MODIFIER_IDS), literal(line.modifierIds.joinToString(", ") { it.value })))
                line.serialId?.let { add(recordValue(fieldLabel(LocalField.SERIAL_ID), literal(it.value))) }
                line.conversionId?.let { add(recordValue(fieldLabel(LocalField.CONVERSION_ID), literal(it.value))) }
            }, selectable = false)
        }
        order.collectionId?.let { records += LocalRecord(LocalRecordReference(LocalRecordKind.COLLECTION, it), text("Prepared collection", "التحصيل المُعد")) }
        order.saleId?.let { records += LocalRecord(LocalRecordReference(LocalRecordKind.SALE, it), text("Recorded paid sale", "البيع المدفوع المسجل")) }
        if (!incoming && order.saleId == null) immutableUnpaidCheckLink(access, order.orderId)?.let(records::add)
        return LocalWorkflowPage(query.workflow, records, forms, text(
            "Ready for counter checkout or collection. An unlocked order or prepared collection is not a completed sale until finalized. ${readCut(read).english}",
            "جاهز لإتمام البيع على الكاشير أو التحصيل. الطلب غير المقفل أو التحصيل المُعد لا يُعد بيعًا مكتملًا حتى يتم تثبيته. ${readCut(read).arabic}"),
            if (offset + lines.size < order.selection.lines.size) "order-lines:${offset + lines.size}" else null)
    }

    if (query.workflow == LocalWorkflow.ORDERS) {
        val result = orderRead(access, LocalOrderQueryV1.OwnOrders(parseCursor(query.cursor, "orders")))
        val read = result.reply
        if (result.orders.any { it.ownerId != access.view.actorId }) unavailable()
        val normalizedOrderSearch = trimmedSearch
            .removePrefix("RCP-")
            .removePrefix("rcp-")
            .trim()
        return LocalWorkflowPage(query.workflow, result.orders.filter {
            normalizedOrderSearch.isEmpty() || it.orderId.value.contains(normalizedOrderSearch, ignoreCase = true)
        }.map(::orderRecord), emptyList(),
            text("Your unsettled orders. Use Incoming handoff or Manager review above to inspect another order. This page is not a historical sales report. ${readCut(read).english}",
                "طلباتك غير المسواة. استخدم خيار التسليم الوارد أو مراجعة المدير أعلاه لفحص طلب آخر. هذه الصفحة ليست تقرير مبيعات تاريخيًا. ${readCut(read).arabic}"), cursor("orders", result.nextAfter))
    }

    val reference = query.reference
    val exactBarcode = if (reference == null) isExactBarcodeQuery(trimmedSearch) else null
    val serverSearch = if (reference == null && exactBarcode == null && trimmedSearch.isNotEmpty() &&
        trimmedSearch.length <= 128 && trimmedSearch.none { it.code < 0x20 || it.code == 0x7f }
    ) trimmedSearch else null
    val cut = configurationRead(access, LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, id = reference?.id,
        after = if (reference == null && exactBarcode == null) parseCursor(query.cursor, "sell-skus") else null,
        limit = 25, barcode = exactBarcode, search = serverSearch))
    val normalizedQuery = normalizeSearchText(trimmedSearch)
    val matchingItems = if (reference == null && exactBarcode == null && normalizedQuery.isNotEmpty()) {
        cut.page.items.filter { row ->
            matchesNormalizedSearch(
                normalizedQuery,
                row.id.value,
                row.code,
                row.names?.english,
                row.names?.arabic,
            ) || row.barcodes.any { matchesNormalizedSearch(normalizedQuery, it) }
        }
    } else {
        cut.page.items
    }
    val records = matchingItems.map { row ->
        val detail = (cut.page.detail as? LocalConfigurationDetailV1.Sku)?.takeIf { it.skuId == row.id }
        LocalRecord(LocalRecordReference(LocalRecordKind.SKU, row.id, row.revision), names(row.names, row.id),
            row.code?.let(::literal), buildList {
                if (detail != null) {
                    add(recordValue(fieldLabel(LocalField.UNIT), literal(detail.baseUnitId.value)))
                    add(recordValue(text("Quantity precision", "دقة الكمية"), literal(detail.quantityScale.toString())))
                    add(recordValue(text("Fulfillment", "التنفيذ"), literal(detail.fulfillment.name)))
                    if (detail.tracking == LocalTrackingV1.SERIAL) {
                        add(recordValue(fieldLabel(LocalField.TRACKING), text("Serial", "تتبع بالرقم التسلسلي")))
                    }
                    if (detail.conversions.isNotEmpty()) {
                        add(recordValue(fieldLabel(LocalField.CONVERSION_ID), literal(
                            detail.conversions.joinToString(",") { "${it.id.value}@${it.revision.value}:${it.rate.canonicalString()}" },
                        )))
                    }
                } else {
                    row.defaultSellingPrice?.let { raw ->
                        val trimmed = raw.trim()
                        val display = formatDefaultSellingPriceDisplay(trimmed, access.branchCurrency)
                        add(recordValue(text("Selling price", "سعر البيع"), display))
                    }
                    row.quantityScale?.let { add(recordValue(text("Quantity precision", "دقة الكمية"), literal(it.toString()))) }
                    row.fulfillment?.let { add(recordValue(text("Fulfillment", "التنفيذ"), literal(it.name))) }
                    val tracking = row.tracking
                    if (tracking == LocalTrackingV1.SERIAL) {
                        add(recordValue(fieldLabel(LocalField.TRACKING), text("Serial", "تتبع بالرقم التسلسلي")))
                    }
                    if (row.conversions.isNotEmpty()) {
                        add(recordValue(fieldLabel(LocalField.CONVERSION_ID), literal(
                            row.conversions.joinToString(",") { "${it.id.value}@${it.revision.value}:${it.rate.canonicalString()}" },
                        )))
                    }
                }
            })
    }
    val version = when {
        access.installed.has(LocalCollectionStockCodecV2.COMMAND) -> 2
        access.installed.has(LocalSalesStoreProfile.ORDER_COMMAND) -> 1
        else -> null
    }
    val forms = if (version != null && access.allow(LocalAction.ORDER_CREATE))
        listOfNotNull(orderSelectionForm(access, version, selectedSku = reference?.id, suppliedCut = cut)) else emptyList()
    val closingCashRecord = if (query.workflow == LocalWorkflow.CHECKOUT && reference == null &&
        query.cursor == null && query.search.isEmpty() &&
        access.installed.has(LocalCashReadCodec.QUERY) &&
        access.hasHint(Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM), access.view.actorId)
    ) {
        val own = LocalCashReadCodec.decode(access.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash)).payload)
        (own as? LocalCashReadResultV1.OwnCash)?.session?.takeIf { it.status == "CLOSING" }?.let { session ->
            LocalRecord(
                LocalRecordReference(LocalRecordKind.CASH_SESSION, session.id, session.revision),
                text("Cash shift closing", "جاري إغلاق الوردية النقدية"),
                literal("CLOSING"),
                emptyList(),
                selectable = false,
            )
        }
    } else null
    val allRecords = if (closingCashRecord != null) records + closingCashRecord else records
    return LocalWorkflowPage(query.workflow, allRecords, forms,
        text("Scan an installed SKU barcode, or use order:ORDER_ID to reopen an owned order. This editor currently submits base-unit retail selections; it does not claim kitchen, recipe or variant authoring. ${readCut(cut.reply).english}",
            "امسح باركود صنف مثبت، أو استخدم order:ORDER_ID لفتح طلب تملكه. يرسل هذا المحرر حاليًا أصناف التجزئة بالوحدة الأساسية؛ ولا يدّعي تحرير المطبخ أو الوصفات أو المتغيرات. ${readCut(cut.reply).arabic}"),
        cursor("sell-skus", cut.page.nextAfter))
}

private suspend fun orderSelectionForm(access: GatewayAccess, version: Int, existing: LocalOrderViewV1? = null,
                                       selectedSku: DomainId? = null, suppliedCut: ConfigurationCut? = null): LocalActionForm? {
    // Never erase a valid variant/modifier/portion split merely because this bounded editor does
    // not yet represent it. Such orders remain read-only until the actual editor is installed.
    if (existing != null && !editableSelection(existing)) return null
    val choices = mutableListOf<LocalReferenceChoice>()
    val initial = mutableListOf<LocalInputLine>()
    val revision: com.ukkera.pos.types.Revision
    if (existing != null && suppliedCut == null) {
        // Every existing order line requires its SKU detail read anyway, and each SKU detail
        // read already returns the pinned catalogRevision at the same coherent cut. Skipping
        // the extra SKU(limit=1) read and deduplicating repeated SKUs eliminates redundant RPCs.
        var observedCatalogRevision: com.ukkera.pos.types.Revision? = null
        val skuDetailCache = HashMap<DomainId, LocalConfigurationDetailV1.Sku>(existing.selection.lines.size * 2)
        for (line in existing.selection.lines) {
            val detail = skuDetailCache[line.itemId] ?: run {
                val page = configurationRead(access, LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, id = line.itemId)).page
                val loadedDetail = page.detail as? LocalConfigurationDetailV1.Sku ?: invalid(LocalField.SKU_ID)
                val row = page.items.singleOrNull() ?: invalid(LocalField.SKU_ID)
                if (row.id != line.itemId || loadedDetail.skuId != line.itemId) unavailable()
                if (observedCatalogRevision == null) observedCatalogRevision = page.catalogRevision
                skuDetailCache[line.itemId] = loadedDetail
                loadedDetail
            }
            val validUnit = if (line.conversionId != null) {
                detail.conversions.any {
                    it.id == line.conversionId && it.revision == line.conversionRevision && it.sourceUnitId == line.quantity.unitId
                }
            } else {
                detail.baseUnitId == line.quantity.unitId && detail.quantityScale == line.quantity.scale
            }
            if (!detail.active || !detail.canSell || detail.fulfillment != LocalFulfillmentV1.RETAIL || !validUnit) return null
            val ref = LocalRecordReference(LocalRecordKind.SKU, detail.skuId, detail.skuRevision)
            choices.removeAll { it.reference.id == detail.skuId }
            choices += LocalReferenceChoice(ref, names(detail.names, detail.skuId))
            val lineScalars = buildList {
                add(LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)))
                add(LocalScalarInput(LocalField.PORTION_ID, LocalScalarValue.Identifier(line.portionId)))
                add(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(fixedDecimal(line.quantity.scaled, line.quantity.scale))))
                line.serialId?.let { add(LocalScalarInput(LocalField.SERIAL_ID, LocalScalarValue.Identifier(it))) }
                line.conversionId?.let { add(LocalScalarInput(LocalField.CONVERSION_ID, LocalScalarValue.Identifier(it))) }
            }
            initial += LocalInputLine(line.lineId, lineScalars)
        }
        revision = observedCatalogRevision
            ?: configurationRead(access, LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, limit = 1)).page.catalogRevision
            ?: return null
    } else {
        val cut = suppliedCut ?: configurationRead(access, LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, limit = 1))
        revision = cut.page.catalogRevision ?: return null
        // Retain only exact initial labels. The line picker reads all authorized pages itself;
        // the editor's catalog revision remains pinned, never silently updated while selecting.
        choices += cut.page.items.filter { it.active == true && it.id == selectedSku }.map {
            LocalReferenceChoice(LocalRecordReference(LocalRecordKind.SKU, it.id, it.revision), names(it.names, it.id))
        }
        if (existing != null) for (line in existing.selection.lines) {
            val detail = skuDetail(access, line.itemId).first
            val validUnit = if (line.conversionId != null) {
                detail.conversions.any {
                    it.id == line.conversionId && it.revision == line.conversionRevision && it.sourceUnitId == line.quantity.unitId
                }
            } else {
                detail.baseUnitId == line.quantity.unitId && detail.quantityScale == line.quantity.scale
            }
            if (!detail.active || !detail.canSell || detail.fulfillment != LocalFulfillmentV1.RETAIL || !validUnit) return null
            val ref = LocalRecordReference(LocalRecordKind.SKU, detail.skuId, detail.skuRevision)
            choices.removeAll { it.reference.id == detail.skuId }
            choices += LocalReferenceChoice(ref, names(detail.names, detail.skuId))
            val lineScalars = buildList {
                add(LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(ref)))
                add(LocalScalarInput(LocalField.PORTION_ID, LocalScalarValue.Identifier(line.portionId)))
                add(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(fixedDecimal(line.quantity.scaled, line.quantity.scale))))
                line.serialId?.let { add(LocalScalarInput(LocalField.SERIAL_ID, LocalScalarValue.Identifier(it))) }
                line.conversionId?.let { add(LocalScalarInput(LocalField.CONVERSION_ID, LocalScalarValue.Identifier(it))) }
            }
            initial += LocalInputLine(line.lineId, lineScalars)
        }
    }
    val selected = selectedSku?.let { id -> choices.singleOrNull { it.reference.id == id } }
    val currency = existing?.selection?.currency ?: access.branchCurrency
    val discountModeChoices = listOf(
        LocalChoice("NONE", text("No discount", "بدون خصم")),
        LocalChoice(
            LocalOrderManualDiscountKindV1.FIXED_MINOR.name,
            if (currency == Currency.EGP) text("Fixed EGP", "مبلغ ثابت") else text("Fixed ${currency.name}", "مبلغ ثابت (${currency.name})"),
        ),
        LocalChoice(LocalOrderManualDiscountKindV1.PERCENT_BPS.name, text("Percentage %", "نسبة مئوية %")),
    )
    val fields = buildList<LocalFormField> {
        add(idField(LocalField.ORDER_ID, existing?.orderId ?: DomainId.random()))
        existing?.let { add(revisionField(LocalField.EXPECTED_REVISION, it.revision)) }
        add(revisionField(LocalField.EXPECTED_CATALOG_REVISION, revision))
        add(choiceField(LocalField.ACTIVITY, activityChoices(), existing?.selection?.activity?.name))
        add(choiceField(LocalField.CHANNEL, channelChoices(), existing?.selection?.channel?.name))
        add(idField(LocalField.SERVICE_CONTEXT_ID, existing?.selection?.serviceContextId, required = false, readOnly = false))
        add(choiceField(LocalField.MANUAL_DISCOUNT_MODE, discountModeChoices, existing?.selection?.manualDiscountKind?.name ?: "NONE")
            .copy(required = false))
        add(scalar(LocalField.MANUAL_DISCOUNT_VALUE, LocalInputKind.DECIMAL,
            existing?.selection?.manualDiscountValue?.let { rawValue ->
                val scale = if (existing.selection.manualDiscountKind == LocalOrderManualDiscountKindV1.FIXED_MINOR) {
                    currency.fractionDigits
                } else {
                    2
                }
                LocalScalarValue.Decimal(fixedDecimal(rawValue, scale))
            },
            required = false, maximum = 16))
        add(scalar(LocalField.PROMO_CODE, LocalInputKind.TEXT,
            existing?.selection?.enteredPromoCodes?.takeIf { it.isNotEmpty() }
                ?.joinToString(", ") { it.original }
                ?.let(LocalScalarValue::Text),
            required = false, maximum = 64))
        add(LocalFormField.Lines(LocalField.LINES, fieldLabel(LocalField.LINES), listOf(
            pagedReferenceField(LocalField.SKU_ID, LocalRecordKind.SKU, initial = selected).copy(references = choices.distinctBy { it.reference.id }),
            idField(LocalField.PORTION_ID, required = false, readOnly = true),
            scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, LocalScalarValue.Decimal("1"), maximum = 32,
                help = text("Exact current SKU base-unit or pinned pack-unit quantity; unit and precision are checked against its actual definition.",
                    "كمية دقيقة بالوحدة الأساسية أو العبوة المثبتة للصنف؛ تُراجع الوحدة والدقة وفق تعريفه الفعلي.")),
            idField(LocalField.SERIAL_ID, required = false, readOnly = false),
            idField(LocalField.CONVERSION_ID, required = false, readOnly = false)), maximumLines = 64, initialLines = initial))
    }
    return form(if (existing == null) LocalAction.ORDER_CREATE else LocalAction.ORDER_REPLACE, fields,
        text("Browse SKU pages or look up an exact ID. No client price or tax is trusted. The master validates the pinned catalog revision and computes the quote; changing pages does not update that revision. Saving this form does not collect money.",
            "تصفح صفحات الأصناف أو ابحث بالمعرف الدقيق. لا يعتمد الجهاز الرئيسي أسعارًا أو ضرائب يحددها العميل. يتحقق من مراجعة الكتالوج المثبتة ويحسب عرض السعر؛ تغيير الصفحة لا يحدّث المراجعة. حفظ هذا النموذج لا يحصّل مالًا."), version = version)
}

private fun editableSelection(order: LocalOrderViewV1): Boolean = order.selection.lines.size in 1..64 &&
    order.selection.lines.none { it.variantId != null || it.modifierIds.isNotEmpty() || it.quantity.scaled <= 0L } &&
    order.selection.lines.map { it.lineId }.distinct().size == order.selection.lines.size

internal suspend fun prepareOrder(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    val input = InputValues(intent.values)
    val id = input.id(LocalField.ORDER_ID)
    access.requireAction(intent.action, id)
    // A form opened before normalized installation may be refreshed, not silently translated.
    // Already-staged legacy requests are recovered before this fresh-intent path is entered.
    if (intent.action == LocalAction.ORDER_CREATE && intent.formVersion == 1 && access.installed.has(LocalCollectionStockCodecV2.COMMAND)) invalid()
    val existing = if (intent.action == LocalAction.ORDER_CREATE) null else {
        val incoming = intent.action == LocalAction.ORDER_ACCEPT_HANDOFF
        val cut = orderRead(access, if (incoming) LocalOrderQueryV1.Handoff(id) else LocalOrderQueryV1.Order(id))
        val order = cut.orders.singleOrNull() ?: invalid(LocalField.ORDER_ID)
        if (order.orderId != id || (if (incoming) order.handoffRecipientId != access.view.actorId else order.ownerId != access.view.actorId))
            throw GatewayFailure(LocalServiceProblem.DENIED)
        requireStockProfile(cut.stockProfiles[id], intent.formVersion)
        order
    }
    if (intent.action == LocalAction.ORDER_CANCEL) {
        if (intent.formVersion != 2 || intent.lines.isNotEmpty() || intent.lineField != null) invalid(LocalField.LINES)
        val expected = input.revision(LocalField.EXPECTED_REVISION)
        if (existing == null || existing.revision != expected || existing.collectionId != null ||
            existing.saleId != null || existing.handoffId != null) invalid(LocalField.EXPECTED_REVISION)
        input.finish()
        return LocalCollectionStockCodecV2.command(intent.operationId, LocalCollectionStockRequestV2.CancelOrder(id, expected))
    }
    val request = when (intent.action) {
        LocalAction.ORDER_CREATE, LocalAction.ORDER_REPLACE -> {
            if (intent.lineField != LocalField.LINES || intent.lines.size !in 1..64) invalid(LocalField.LINES)
            val expected = if (intent.action == LocalAction.ORDER_REPLACE) input.revision(LocalField.EXPECTED_REVISION) else null
            if (existing != null) {
                if (existing.revision != expected || existing.collectionId != null || existing.saleId != null || existing.handoffId != null)
                    invalid(LocalField.EXPECTED_REVISION)
                // Apply the same preservation guard to direct intents, not just visible forms.
                if (!editableSelection(existing)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED, LocalField.LINES)
                for (line in existing.selection.lines) {
                    val detail = skuDetail(access, line.itemId).first
                    val validUnit = if (line.conversionId != null) {
                        detail.conversions.any {
                            it.id == line.conversionId && it.revision == line.conversionRevision && it.sourceUnitId == line.quantity.unitId
                        }
                    } else {
                        detail.baseUnitId == line.quantity.unitId && detail.quantityScale == line.quantity.scale
                    }
                    if (!detail.active || !detail.canSell || detail.fulfillment != LocalFulfillmentV1.RETAIL || !validUnit)
                        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED, LocalField.QUANTITY)
                }
            }
            val revision = input.revision(LocalField.EXPECTED_CATALOG_REVISION)
            val activity = enumChoice<LocalSalesActivity>(input.choice(LocalField.ACTIVITY), LocalField.ACTIVITY)
            val channel = enumChoice<LocalSalesChannel>(input.choice(LocalField.CHANNEL), LocalField.CHANNEL)
            val context = input.optionalId(LocalField.SERVICE_CONTEXT_ID)
            val discountModeRaw = input.optionalChoice(LocalField.MANUAL_DISCOUNT_MODE)
            val discountValueRaw = input.optionalDecimal(LocalField.MANUAL_DISCOUNT_VALUE)
            val promoCodeRaw = input.optionalText(LocalField.PROMO_CODE)?.trim()?.takeIf { it.isNotEmpty() }
            val orderCurrency = existing?.selection?.currency ?: access.branchCurrency
            val (manualDiscountKind, manualDiscountValue) = parseOrderManualDiscount(discountModeRaw, discountValueRaw, orderCurrency)
            val enteredPromoCodes = if (promoCodeRaw == null) {
                emptyList()
            } else {
                val tokens = promoCodeRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                if (tokens.isEmpty() || tokens.size > 8 || tokens.distinct().size != tokens.size) invalid(LocalField.PROMO_CODE)
                tokens.map { token ->
                    try { Code.exact(token) } catch (_: IllegalArgumentException) { invalid(LocalField.PROMO_CODE) }
                }
            }
            val lines = intent.lines.map { row ->
                val line = InputValues(row.values)
                val sku = line.reference(LocalField.SKU_ID, LocalRecordKind.SKU)
                val detail = skuDetail(access, sku.id).first
                if (detail.skuRevision != sku.revision || !detail.active || !detail.canSell || detail.fulfillment != LocalFulfillmentV1.RETAIL) invalid(LocalField.SKU_ID)
                val portionId = line.optionalId(LocalField.PORTION_ID) ?: row.lineId
                val serialId = line.optionalId(LocalField.SERIAL_ID)
                val conversionId = line.optionalId(LocalField.CONVERSION_ID)
                val conversionRevisionInput = line.optionalRevision(LocalField.PURCHASE_CONVERSION_REVISION)
                val qtyStr = line.decimal(LocalField.QUANTITY)
                val orderLine = if (conversionId != null) {
                    if (serialId != null || detail.tracking == LocalTrackingV1.SERIAL) invalid(LocalField.SERIAL_ID)
                    val conversion = detail.conversions.singleOrNull { it.id == conversionId } ?: invalid(LocalField.CONVERSION_ID)
                    if (conversionRevisionInput != null && conversion.revision != conversionRevisionInput) invalid(LocalField.CONVERSION_ID)
                    val fracDigits = qtyStr.substringAfter('.', "").trimEnd('0').length
                    if (fracDigits > 6) invalid(LocalField.QUANTITY)
                    val packQty = try {
                        Quantity.parse(conversion.sourceUnitId, qtyStr, fracDigits)
                    } catch (_: IllegalArgumentException) {
                        invalid(LocalField.QUANTITY)
                    } catch (_: ArithmeticException) {
                        invalid(LocalField.QUANTITY)
                    }
                    LocalOrderLineV1(row.lineId, portionId, sku.id, packQty,
                        serialId = null, conversionId = conversion.id, conversionRevision = conversion.revision)
                } else {
                    if (conversionRevisionInput != null) invalid(LocalField.CONVERSION_ID)
                    if (serialId != null && detail.tracking != LocalTrackingV1.SERIAL) invalid(LocalField.SERIAL_ID)
                    val baseQty = try {
                        Quantity.parse(detail.baseUnitId, qtyStr, detail.quantityScale)
                    } catch (_: IllegalArgumentException) {
                        invalid(LocalField.QUANTITY)
                    } catch (_: ArithmeticException) {
                        invalid(LocalField.QUANTITY)
                    }
                    if (detail.tracking == LocalTrackingV1.SERIAL && (baseQty.scale != 0 || baseQty.scaled != 1L)) {
                        invalid(LocalField.QUANTITY)
                    }
                    LocalOrderLineV1(row.lineId, portionId, sku.id, baseQty, serialId = serialId)
                }
                line.finish()
                orderLine
            }
            val selection = LocalOrderSelectionV1(
                activity = activity,
                channel = channel,
                currency = orderCurrency,
                expectedCatalogRevision = revision,
                lines = lines,
                serviceContextId = context,
                manualDiscountKind = manualDiscountKind,
                manualDiscountValue = manualDiscountValue,
                enteredPromoCodes = enteredPromoCodes,
            )
            if (expected == null) LocalOrderRequestV1.Create(id, selection) else LocalOrderRequestV1.ReplaceUnlocked(id, expected, selection)
        }
        LocalAction.ORDER_OFFER_HANDOFF -> LocalOrderRequestV1.OfferHandoff(id, input.revision(LocalField.EXPECTED_REVISION),
            input.id(LocalField.HANDOFF_ID), input.id(LocalField.RECIPIENT_ID), input.cashEvidence())
        LocalAction.ORDER_CANCEL_HANDOFF -> LocalOrderRequestV1.CancelHandoff(id, input.revision(LocalField.EXPECTED_REVISION), input.id(LocalField.HANDOFF_ID))
        LocalAction.ORDER_ACCEPT_HANDOFF -> LocalOrderRequestV1.AcceptHandoff(id, input.revision(LocalField.EXPECTED_REVISION), input.id(LocalField.HANDOFF_ID), input.cashEvidence())
        else -> throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    if (intent.action !in setOf(LocalAction.ORDER_CREATE, LocalAction.ORDER_REPLACE) && (intent.lines.isNotEmpty() || intent.lineField != null)) invalid(LocalField.LINES)
    input.finish()
    if (intent.formVersion == 2) return LocalCollectionStockCodecV2.command(intent.operationId, when (request) {
        is LocalOrderRequestV1.Create -> LocalCollectionStockRequestV2.CreateOrder(request.orderId, request.selection)
        is LocalOrderRequestV1.ReplaceUnlocked -> LocalCollectionStockRequestV2.ReplaceUnlockedOrder(request.orderId, request.expectedRevision, request.selection)
        is LocalOrderRequestV1.OfferHandoff -> LocalCollectionStockRequestV2.OfferHandoff(request.orderId, request.expectedRevision, request.handoffId, request.recipientId, request.evidence)
        is LocalOrderRequestV1.CancelHandoff -> LocalCollectionStockRequestV2.CancelHandoff(request.orderId, request.expectedRevision, request.handoffId)
        is LocalOrderRequestV1.AcceptHandoff -> LocalCollectionStockRequestV2.AcceptHandoff(request.orderId, request.expectedRevision, request.handoffId, request.evidence)
    })
    return MutationRequest(intent.operationId, LocalSalesStoreProfile.ORDER_COMMAND, LocalOrderCommandCodec.encode(request))
}

internal fun orderRecord(order: LocalOrderViewV1): LocalRecord = LocalRecord(LocalRecordReference(LocalRecordKind.ORDER, order.orderId, order.revision),
    text("Local order", "طلب محلي"), when {
        order.saleId != null -> text("Paid sale recorded", "سجل بيع مدفوع")
        order.collectionId != null -> text("Collection locked", "التحصيل مقفل")
        order.handoffId != null -> text("Handoff offered", "تم عرض التسليم")
        else -> text("Unlocked", "غير مقفل")
    }, buildList {
        add(recordValue(fieldLabel(LocalField.ACTIVITY), salesActivityLabel(order.selection.activity)))
        add(recordValue(fieldLabel(LocalField.CHANNEL), salesChannelLabel(order.selection.channel)))
        add(recordValue(text("Before discount", "قبل الخصم"), moneyText(order.beforeDiscount)))
        add(recordValue(text("Advertised discount", "الخصم المعلن"), moneyText(order.discount)))
        add(recordValue(text("Exact payable", "المستحق الدقيق"), moneyText(order.payable)))
        add(recordValue(text("Portions", "الأجزاء"), literal(order.selection.lines.size.toString())))
        add(recordValue(text("Quote revision", "مراجعة عرض السعر"), literal(order.quoteRevision.value.toString())))
        if (order.selection.enteredPromoCodes.isNotEmpty()) {
            add(recordValue(fieldLabel(LocalField.PROMO_CODE), literal(order.selection.enteredPromoCodes.joinToString(", ") { it.original })))
        }
        order.collectionId?.let { add(recordValue(fieldLabel(LocalField.COLLECTION_ID), literal(it.value))) }
        order.saleId?.let { add(recordValue(fieldLabel(LocalField.SALE_ID), literal(it.value))) }
        order.handoffId?.let { add(recordValue(fieldLabel(LocalField.HANDOFF_ID), literal(it.value))) }
    })

internal fun searchedId(value: String): DomainId = try { DomainId(value) } catch (_: IllegalArgumentException) { invalid() }

internal fun parseOrderManualDiscount(
    modeRaw: String?,
    valueRaw: String?,
    currency: Currency = Currency.EGP,
): Pair<LocalOrderManualDiscountKindV1?, Long?> {
    val trimmedValue = valueRaw?.trim()?.takeIf { it.isNotEmpty() }
    if (modeRaw == null || modeRaw == "NONE") {
        if (trimmedValue != null) invalid(LocalField.MANUAL_DISCOUNT_VALUE)
        return null to null
    }
    val kind = when (modeRaw) {
        LocalOrderManualDiscountKindV1.FIXED_MINOR.name, "FIXED" -> LocalOrderManualDiscountKindV1.FIXED_MINOR
        LocalOrderManualDiscountKindV1.PERCENT_BPS.name, "PERCENT" -> LocalOrderManualDiscountKindV1.PERCENT_BPS
        else -> invalid(LocalField.MANUAL_DISCOUNT_MODE)
    }
    if (trimmedValue == null) invalid(LocalField.MANUAL_DISCOUNT_VALUE)
    val scale = when (kind) {
        LocalOrderManualDiscountKindV1.FIXED_MINOR -> currency.fractionDigits
        LocalOrderManualDiscountKindV1.PERCENT_BPS -> 2
    }
    val scaled = try {
        ExactDecimal.parse(trimmedValue, scale).toScaledLongExact(scale)
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.MANUAL_DISCOUNT_VALUE)
    } catch (_: ArithmeticException) {
        invalid(LocalField.MANUAL_DISCOUNT_VALUE)
    }
    when (kind) {
        LocalOrderManualDiscountKindV1.FIXED_MINOR -> if (scaled <= 0L) invalid(LocalField.MANUAL_DISCOUNT_VALUE)
        LocalOrderManualDiscountKindV1.PERCENT_BPS -> if (scaled !in 1L..10_000L) invalid(LocalField.MANUAL_DISCOUNT_VALUE)
    }
    return kind to scaled
}
internal fun offsetCursor(value: String?, family: String, maximum: Int): Int {
    if (value == null) return 0
    if (!value.startsWith("$family:")) invalid()
    return value.removePrefix("$family:").toIntOrNull()?.takeIf { it in 0..maximum } ?: invalid()
}

internal fun normalizeArabicDigits(raw: String): String {
    if (raw.isEmpty()) return raw
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        when (ch) {
            in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - 0x0660)).toChar())
            in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - 0x06F0)).toChar())
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

internal fun isExactBarcodeQuery(raw: String): String? {
    val digits = normalizeArabicDigits(raw.trim())
    return digits.takeIf { it.length in 4..128 && it.all { ch -> ch in '0'..'9' } }
}

internal fun normalizeSearchText(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val sb = StringBuilder(trimmed.length)
    for (ch in trimmed) {
        when (ch) {
            in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - 0x0660)).toChar())
            in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - 0x06F0)).toChar())
            '\u0622', '\u0623', '\u0625', '\u0671' -> sb.append('\u0627') // آ أ إ ٱ -> ا
            '\u0629' -> sb.append('\u0647') // ة -> ه
            '\u0649' -> sb.append('\u064A') // ى -> ي
            '\u0640', in '\u064B'..'\u065F', '\u0670' -> Unit // strip tatweel and tashkeel
            else -> sb.append(ch.lowercaseChar())
        }
    }
    return sb.toString()
}

internal fun matchesNormalizedSearch(normalizedQuery: String, vararg candidates: String?): Boolean {
    if (normalizedQuery.isEmpty()) return true
    return candidates.any { candidate ->
        candidate != null && normalizeSearchText(candidate).contains(normalizedQuery)
    }
}

internal fun formatDefaultSellingPriceDisplay(raw: String, currency: Currency = Currency.EGP): LocalText {
    val clean = raw.trim()
    if (clean.isEmpty()) return literal(raw)
    val parts = clean.split('.')
    val numericOnly = when (parts.size) {
        1 -> parts[0].isNotEmpty() && parts[0].all { it in '0'..'9' }
        2 -> parts[0].isNotEmpty() && parts[0].all { it in '0'..'9' } && parts[1].isNotEmpty() && parts[1].all { it in '0'..'9' }
        else -> false
    }
    if (!numericOnly) return literal(clean)
    val digits = currency.fractionDigits
    val normalized = when (parts.size) {
        1 -> "${parts[0]}.${"0".repeat(digits)}"
        else -> if (parts[1].length < digits) "${parts[0]}.${parts[1].padEnd(digits, '0')}" else clean
    }
    return if (currency == Currency.EGP) {
        text("$normalized EGP", "$normalized ج.م")
    } else {
        text("$normalized ${currency.name}", "$normalized ${currency.name}")
    }
}
