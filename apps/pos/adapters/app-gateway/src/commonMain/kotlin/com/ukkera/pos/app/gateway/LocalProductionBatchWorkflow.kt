package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*

internal val productionBatchActions: Set<LocalAction> = setOf(
    LocalAction.PRODUCTION_SEND,
    LocalAction.PRODUCTION_RECORD_WASTE,
    LocalAction.PRODUCTION_POST_YIELD,
    LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE,
)

internal fun productionBatchAction(request: LocalProductionBatchRequestV1): LocalAction = when (request) {
    is LocalProductionBatchRequestV1.SendProduction -> LocalAction.PRODUCTION_SEND
    is LocalProductionBatchRequestV1.RecordWipWaste -> LocalAction.PRODUCTION_RECORD_WASTE
    is LocalProductionBatchRequestV1.PostFinishedYield -> LocalAction.PRODUCTION_POST_YIELD
    is LocalProductionBatchRequestV1.RecordAssembledSale -> LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE
}

private fun hasProductionCostHint(access: GatewayAccess, targetId: DomainId?): Boolean =
    access.hasHint(Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM), targetId)

internal fun productionBatchSendForm(access: GatewayAccess, batchId: DomainId? = null): LocalActionForm? {
    if (!access.installed.has(LocalProductionBatchCodec.COMMAND) ||
        !access.allow(LocalAction.PRODUCTION_SEND, batchId) ||
        !hasProductionCostHint(access, batchId)
    ) return null
    val ingredientColumns = listOf(
        idField(LocalField.SKU_ID, readOnly = false),
        idField(LocalField.UNIT, readOnly = false),
        scalar(LocalField.QUANTITY_SCALE, LocalInputKind.INTEGER, LocalScalarValue.Integer(0), maximum = 1),
        scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
        moneyField(LocalField.AMOUNT, currency = access.branchCurrency),
    )
    return form(
        LocalAction.PRODUCTION_SEND,
        listOf(
            if (batchId != null) idField(LocalField.BATCH_ID, batchId, readOnly = true) else newIdField(LocalField.BATCH_ID),
            idField(LocalField.RECIPE_ID, readOnly = false),
            scalar(LocalField.EXPECTED_FOOD_RECIPE_REVISION, LocalInputKind.INTEGER, LocalScalarValue.Integer(1), maximum = 19),
            idField(LocalField.SKU_ID, readOnly = false),
            idField(LocalField.WAREHOUSE_ID, readOnly = false),
            idField(LocalField.UNIT, readOnly = false),
            scalar(LocalField.QUANTITY_SCALE, LocalInputKind.INTEGER, LocalScalarValue.Integer(0), maximum = 1),
            scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
            LocalFormField.Lines(
                field = LocalField.LINES,
                label = text("Issued ingredients", "المكونات المصروفة للإنتاج"),
                columns = ingredientColumns,
                minimumLines = 1,
                maximumLines = 16,
            ),
        ),
        text(
            "Issue raw ingredients into work-in-process (WIP) production. Estimated yield stays unsellable until actual finished yield is posted.",
            "صرف المكونات الخام إلى تشغيل قيد الإنتاج. يظل العائد التقديري غير قابل للبيع حتى ترحيل العائد النهائي الفعلي.",
        ),
    )
}

internal suspend fun productionBatchWorkflow(
    access: GatewayAccess,
    query: LocalWorkflowQuery,
    batchId: DomainId,
): LocalWorkflowPage {
    if (!access.installed.has(LocalProductionBatchCodec.QUERY)) {
        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    val reply = access.read(LocalProductionBatchCodec.read(batchId))
    return when (val result = LocalProductionBatchCodec.decodeRead(reply.payload)) {
        LocalProductionBatchReadResultV1.NotFound -> {
            val forms = listOfNotNull(productionBatchSendForm(access, batchId))
            LocalWorkflowPage(
                workflow = query.workflow,
                records = emptyList(),
                forms = forms,
                notice = text(
                    "Production batch ${batchId.value} was not found at this authorized read cut. Use Send production batch to issue ingredients into WIP. ${readCut(reply).english}",
                    "لم يُعثر على دفعة الإنتاج ${batchId.value} في مراجعة القراءة المصرح بها. استخدم إرسال دفعة إنتاج لصرف المكونات إلى التشغيل. ${readCut(reply).arabic}",
                ),
            )
        }
        is LocalProductionBatchReadResultV1.Found -> {
            val batch = result.batch
            if (batch.batchId != batchId) unavailable()
            val forms = buildList {
                if (access.installed.has(LocalProductionBatchCodec.COMMAND)) {
                    if (batch.state == LocalProductionBatchStateV1.IN_PROGRESS_WIP) {
                        if (access.allow(LocalAction.PRODUCTION_RECORD_WASTE, batch.batchId)) {
                            add(
                                form(
                                    LocalAction.PRODUCTION_RECORD_WASTE,
                                    listOf(
                                        idField(LocalField.BATCH_ID, batch.batchId, readOnly = true),
                                        revisionField(LocalField.EXPECTED_REVISION, batch.revision),
                                        idField(LocalField.UNIT, batch.estimatedYield.unitId, readOnly = true),
                                        scalar(
                                            LocalField.QUANTITY_SCALE,
                                            LocalInputKind.INTEGER,
                                            LocalScalarValue.Integer(batch.estimatedYield.scale.toLong()),
                                            readOnly = true,
                                            maximum = 1,
                                        ),
                                        scalar(LocalField.WASTE_QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
                                        scalar(LocalField.REASON, LocalInputKind.MULTILINE, maximum = 160),
                                    ),
                                    text(
                                        "Record in-process WIP waste before posting actual finished yield.",
                                        "تسجيل فاقد أثناء التشغيل قبل ترحيل العائد النهائي الفعلي.",
                                    ),
                                ),
                            )
                        }
                        if (access.allow(LocalAction.PRODUCTION_POST_YIELD, batch.batchId)) {
                            add(
                                form(
                                    LocalAction.PRODUCTION_POST_YIELD,
                                    listOf(
                                        idField(LocalField.BATCH_ID, batch.batchId, readOnly = true),
                                        revisionField(LocalField.EXPECTED_REVISION, batch.revision),
                                        idField(LocalField.UNIT, batch.estimatedYield.unitId, readOnly = true),
                                        scalar(
                                            LocalField.QUANTITY_SCALE,
                                            LocalInputKind.INTEGER,
                                            LocalScalarValue.Integer(batch.estimatedYield.scale.toLong()),
                                            readOnly = true,
                                            maximum = 1,
                                        ),
                                        scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
                                        scalar(
                                            LocalField.WASTE_QUANTITY,
                                            LocalInputKind.DECIMAL,
                                            LocalScalarValue.Decimal(fixedDecimal(0L, batch.estimatedYield.scale)),
                                            maximum = 24,
                                        ),
                                        moneyField(LocalField.WASTE_COST, Money(batch.totalIssuedCost.currency, 0L)),
                                    ),
                                    text(
                                        "Post actual finished yield once and release assembled stock with exact cost conservation between finished output and waste.",
                                        "ترحيل العائد النهائي الفعلي مرة واحدة وإتاحة المخزون المجمع مع حفظ التكلفة بدقة بين المنتج النهائي والفاقد.",
                                    ),
                                ),
                            )
                        }
                    } else if (batch.state == LocalProductionBatchStateV1.RELEASED &&
                        batch.sellableAssembledRemaining.scaled > 0L &&
                        access.allow(LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE, batch.batchId)
                    ) {
                        add(
                            form(
                                LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE,
                                listOf(
                                    idField(LocalField.BATCH_ID, batch.batchId, readOnly = true),
                                    revisionField(LocalField.EXPECTED_REVISION, batch.revision),
                                    newIdField(LocalField.SALE_ID),
                                    idField(LocalField.UNIT, batch.sellableAssembledRemaining.unitId, readOnly = true),
                                    scalar(
                                        LocalField.QUANTITY_SCALE,
                                        LocalInputKind.INTEGER,
                                        LocalScalarValue.Integer(batch.sellableAssembledRemaining.scale.toLong()),
                                        readOnly = true,
                                        maximum = 1,
                                    ),
                                    scalar(LocalField.QUANTITY, LocalInputKind.DECIMAL, maximum = 24),
                                ),
                                text(
                                    "Deduct sold quantity from released assembled stock only; raw ingredients are never reconsumed.",
                                    "خصم الكمية المباعة من المخزون المجمع المتاح فقط؛ لا يُعاد استهلاك المكونات الخام أبدًا.",
                                ),
                            ),
                        )
                    }
                }
            }
            LocalWorkflowPage(
                workflow = query.workflow,
                records = listOf(productionBatchRecord(batch)),
                forms = forms,
                notice = text(
                    "Authoritative production batch state (${batch.state.name}). Estimated yield is never sellable; finished stock releases once on Post finished yield. ${readCut(reply).english}",
                    "حالة دفعة الإنتاج المعتمدة (${batch.state.name}). العائد التقديري غير قابل للبيع؛ يتاح المخزون النهائي مرة واحدة عند ترحيل العائد الفعلي. ${readCut(reply).arabic}",
                ),
            )
        }
    }
}

private fun parseProductionQuantity(
    decimalText: String,
    unitId: DomainId,
    scaleLong: Long,
    field: LocalField,
): Quantity {
    val scale = scaleLong.toInt()
    if (scale !in 0..4 || scale.toLong() != scaleLong) invalid(LocalField.QUANTITY_SCALE)
    val scaled = try {
        ExactDecimal.parse(decimalText, scale).toScaledLongExact(scale)
    } catch (_: Exception) {
        invalid(field)
    }
    return try {
        Quantity(unitId, scaled, scale)
    } catch (_: IllegalArgumentException) {
        invalid(field)
    }
}

internal suspend fun prepareProductionBatch(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    if (!access.installed.has(LocalProductionBatchCodec.COMMAND)) {
        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    val input = InputValues(intent.values, access.branchCurrency)
    val request: LocalProductionBatchRequestV1 = when (intent.action) {
        LocalAction.PRODUCTION_SEND -> {
            if (intent.lineField != LocalField.LINES || intent.lines.size !in 1..16) invalid(LocalField.LINES)
            val batchId = input.id(LocalField.BATCH_ID)
            val recipeId = input.id(LocalField.RECIPE_ID)
            val recipeRevision = input.revision(LocalField.EXPECTED_FOOD_RECIPE_REVISION)
            val outputSkuId = input.id(LocalField.SKU_ID)
            val warehouseId = input.id(LocalField.WAREHOUSE_ID)
            val unitId = input.id(LocalField.UNIT)
            val scale = input.integer(LocalField.QUANTITY_SCALE)
            val estimatedYield = parseProductionQuantity(input.decimal(LocalField.QUANTITY), unitId, scale, LocalField.QUANTITY)
            input.finish()
            val ingredients = intent.lines.map { line ->
                val li = InputValues(line.values, access.branchCurrency)
                val ingredientSkuId = li.id(LocalField.SKU_ID)
                val ingredientUnitId = li.id(LocalField.UNIT)
                val ingredientScale = li.integer(LocalField.QUANTITY_SCALE)
                val qty = parseProductionQuantity(li.decimal(LocalField.QUANTITY), ingredientUnitId, ingredientScale, LocalField.QUANTITY)
                val cost = li.money(LocalField.AMOUNT)
                li.finish()
                try {
                    LocalProductionIngredientIssueV1(ingredientSkuId, qty, cost)
                } catch (_: IllegalArgumentException) {
                    invalid(LocalField.LINES)
                }
            }
            try {
                LocalProductionBatchRequestV1.SendProduction(
                    batchId = batchId,
                    recipeId = recipeId,
                    recipeRevision = recipeRevision,
                    outputSkuId = outputSkuId,
                    warehouseId = warehouseId,
                    estimatedYield = estimatedYield,
                    issuedIngredients = ingredients,
                )
            } catch (_: IllegalArgumentException) {
                invalid()
            }
        }
        LocalAction.PRODUCTION_RECORD_WASTE -> {
            if (intent.lines.isNotEmpty() || intent.lineField != null) invalid()
            val batchId = input.id(LocalField.BATCH_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val unitId = input.id(LocalField.UNIT)
            val scale = input.integer(LocalField.QUANTITY_SCALE)
            val wasteQuantity = parseProductionQuantity(input.decimal(LocalField.WASTE_QUANTITY), unitId, scale, LocalField.WASTE_QUANTITY)
            val reason = input.text(LocalField.REASON)
            input.finish()
            try {
                LocalProductionBatchRequestV1.RecordWipWaste(batchId, expectedRevision, wasteQuantity, reason)
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.REASON)
            }
        }
        LocalAction.PRODUCTION_POST_YIELD -> {
            if (intent.lines.isNotEmpty() || intent.lineField != null) invalid()
            val batchId = input.id(LocalField.BATCH_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val unitId = input.id(LocalField.UNIT)
            val scale = input.integer(LocalField.QUANTITY_SCALE)
            val actualYield = parseProductionQuantity(input.decimal(LocalField.QUANTITY), unitId, scale, LocalField.QUANTITY)
            val finalWaste = parseProductionQuantity(input.decimal(LocalField.WASTE_QUANTITY), unitId, scale, LocalField.WASTE_QUANTITY)
            val wasteCost = input.money(LocalField.WASTE_COST)
            input.finish()
            try {
                LocalProductionBatchRequestV1.PostFinishedYield(batchId, expectedRevision, actualYield, finalWaste, wasteCost)
            } catch (_: IllegalArgumentException) {
                invalid()
            }
        }
        LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE -> {
            if (intent.lines.isNotEmpty() || intent.lineField != null) invalid()
            val batchId = input.id(LocalField.BATCH_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val saleId = input.id(LocalField.SALE_ID)
            val unitId = input.id(LocalField.UNIT)
            val scale = input.integer(LocalField.QUANTITY_SCALE)
            val quantity = parseProductionQuantity(input.decimal(LocalField.QUANTITY), unitId, scale, LocalField.QUANTITY)
            input.finish()
            try {
                LocalProductionBatchRequestV1.RecordAssembledSale(batchId, expectedRevision, saleId, quantity)
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.QUANTITY)
            }
        }
        else -> throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    access.requireAction(intent.action, request.batchId)
    if (!hasProductionCostHint(access, request.batchId)) throw GatewayFailure(LocalServiceProblem.DENIED)
    return LocalProductionBatchCodec.command(intent.operationId, request)
}

internal fun productionBatchSummary(request: MutationRequest): List<LocalRecordValue> {
    if (request.command != LocalProductionBatchCodec.COMMAND) unavailable()
    return when (val body = LocalProductionBatchCodec.decode(request.payload)) {
        is LocalProductionBatchRequestV1.SendProduction -> listOf(
            recordValue(fieldLabel(LocalField.BATCH_ID), literal(body.batchId.value)),
            recordValue(fieldLabel(LocalField.RECIPE_ID), literal(body.recipeId.value)),
            recordValue(fieldLabel(LocalField.SKU_ID), literal(body.outputSkuId.value)),
            recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(body.warehouseId.value)),
            recordValue(text("Estimated yield (unsellable WIP)", "العائد التقديري (غير قابل للبيع)"), literal(fixedDecimal(body.estimatedYield.scaled, body.estimatedYield.scale))),
            recordValue(text("Issued ingredients", "عدد المكونات المصروفة"), literal(body.issuedIngredients.size.toString())),
        )
        is LocalProductionBatchRequestV1.RecordWipWaste -> listOf(
            recordValue(fieldLabel(LocalField.BATCH_ID), literal(body.batchId.value)),
            recordValue(fieldLabel(LocalField.EXPECTED_REVISION), literal(body.expectedRevision.value.toString())),
            recordValue(fieldLabel(LocalField.WASTE_QUANTITY), literal(fixedDecimal(body.wasteQuantity.scaled, body.wasteQuantity.scale))),
            recordValue(fieldLabel(LocalField.REASON), literal(body.reason)),
        )
        is LocalProductionBatchRequestV1.PostFinishedYield -> listOf(
            recordValue(fieldLabel(LocalField.BATCH_ID), literal(body.batchId.value)),
            recordValue(fieldLabel(LocalField.EXPECTED_REVISION), literal(body.expectedRevision.value.toString())),
            recordValue(text("Actual finished yield", "العائد النهائي الفعلي"), literal(fixedDecimal(body.actualYield.scaled, body.actualYield.scale))),
            recordValue(fieldLabel(LocalField.WASTE_QUANTITY), literal(fixedDecimal(body.finalWasteQuantity.scaled, body.finalWasteQuantity.scale))),
            recordValue(fieldLabel(LocalField.WASTE_COST), moneyText(body.wasteCostAllocation)),
        )
        is LocalProductionBatchRequestV1.RecordAssembledSale -> listOf(
            recordValue(fieldLabel(LocalField.BATCH_ID), literal(body.batchId.value)),
            recordValue(fieldLabel(LocalField.EXPECTED_REVISION), literal(body.expectedRevision.value.toString())),
            recordValue(fieldLabel(LocalField.SALE_ID), literal(body.saleId.value)),
            recordValue(fieldLabel(LocalField.QUANTITY), literal(fixedDecimal(body.quantity.scaled, body.quantity.scale))),
        )
    }
}

internal fun productionBatchRecorded(entry: StoredClientIntentV1, reply: MutationReply.Recorded): LocalOperationResult.Recorded {
    val decision = if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    var record: LocalRecord? = null
    val message = try {
        val saved = entry.request()
        if (reply.operationId != entry.operationId || !actionMatches(entry.localAction, saved) ||
            entry.localAction !in productionBatchActions
        ) unavailable()
        val request = LocalProductionBatchCodec.decode(saved.payload)
        when (val result = LocalProductionBatchCodec.decodeResult(reply.result)) {
            is LocalProductionBatchResultV1.Recorded -> {
                val batch = result.batch
                if (!reply.committed || batch.batchId != request.batchId) unavailable()
                record = productionBatchRecord(batch)
                when (request) {
                    is LocalProductionBatchRequestV1.SendProduction -> text(
                        "Production batch started in WIP; ingredients issued and estimated yield remains unsellable.",
                        "بدأت دفعة الإنتاج قيد التشغيل؛ صُرفت المكونات ويبقى العائد التقديري غير قابل للبيع.",
                    )
                    is LocalProductionBatchRequestV1.RecordWipWaste -> text(
                        "WIP waste recorded against the active production batch.",
                        "سُجل فاقد التشغيل على دفعة الإنتاج النشطة.",
                    )
                    is LocalProductionBatchRequestV1.PostFinishedYield -> text(
                        "Actual finished yield posted and released into sellable assembled stock with conserved cost.",
                        "رُحّل العائد النهائي الفعلي وأُتيح في المخزون المجمع القابل للبيع مع حفظ التكلفة.",
                    )
                    is LocalProductionBatchRequestV1.RecordAssembledSale -> text(
                        "Assembled output sale recorded from finished stock without reconsuming raw ingredients.",
                        "سُجل بيع المنتج المجمع من المخزون النهائي دون إعادة استهلاك المكونات الخام.",
                    )
                }
            }
            is LocalProductionBatchResultV1.Refused -> {
                if (reply.committed) unavailable()
                productionBatchRefusal(result.reason)
            }
        }
    } catch (_: Exception) {
        record = null
        text(
            "The master recorded a ${if (reply.committed) "committed" else "rejected"} production batch operation, but its details cannot be displayed. Keep the original operation ID; do not submit a duplicate.",
            "سجل الجهاز الرئيسي عملية دفعة إنتاج ${if (reply.committed) "مثبتة" else "مرفوضة"}، لكن لا يمكن عرض تفاصيلها. احتفظ بمعرف العملية الأصلي ولا ترسل نسخة مكررة.",
        )
    }
    return LocalOperationResult.Recorded(reply.operationId, decision, message, record, reply.replayed)
}

internal fun productionBatchRecord(batch: LocalProductionBatchViewV1): LocalRecord = LocalRecord(
    reference = LocalRecordReference(LocalRecordKind.PRODUCTION_BATCH, batch.batchId, batch.revision),
    title = text("Production batch", "دفعة إنتاج"),
    status = literal(batch.state.name),
    values = listOf(
        recordValue(fieldLabel(LocalField.BATCH_ID), literal(batch.batchId.value)),
        recordValue(fieldLabel(LocalField.EXPECTED_REVISION), literal(batch.revision.value.toString())),
        recordValue(fieldLabel(LocalField.RECIPE_ID), literal(batch.recipeId.value)),
        recordValue(fieldLabel(LocalField.SKU_ID), literal(batch.outputSkuId.value)),
        recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(batch.warehouseId.value)),
        recordValue(text("State", "الحالة"), literal(batch.state.name)),
        recordValue(text("Estimated yield", "العائد التقديري"), literal(fixedDecimal(batch.estimatedYield.scaled, batch.estimatedYield.scale))),
        recordValue(
            text("Actual finished yield", "العائد النهائي الفعلي"),
            batch.actualFinishedYield?.let { literal(fixedDecimal(it.scaled, it.scale)) } ?: text("Not posted yet", "لم يُرحّل بعد"),
        ),
        recordValue(text("Total waste", "إجمالي الفاقد"), literal(fixedDecimal(batch.totalWasteQuantity.scaled, batch.totalWasteQuantity.scale))),
        recordValue(
            text("Sellable assembled remaining", "المتبقي القابل للبيع"),
            literal(fixedDecimal(batch.sellableAssembledRemaining.scaled, batch.sellableAssembledRemaining.scale)),
        ),
        recordValue(text("Total issued cost", "إجمالي تكلفة المكونات"), moneyText(batch.totalIssuedCost)),
        recordValue(text("Released finished cost", "تكلفة المنتج النهائي"), moneyText(batch.releasedFinishedCost)),
        recordValue(text("Recorded waste cost", "تكلفة الفاقد المسجلة"), moneyText(batch.recordedWasteCost)),
        recordValue(text("Component reconsumption count", "عدد مرات إعادة استهلاك المكونات"), literal(batch.componentReconsumptionCount.toString())),
    ),
    selectable = true,
)

private fun productionBatchRefusal(reason: LocalProductionBatchRefusalV1): LocalText = when (reason) {
    LocalProductionBatchRefusalV1.BATCH_ALREADY_EXISTS -> text("A production batch with this ID already exists.", "توجد دفعة إنتاج بهذا المعرف بالفعل.")
    LocalProductionBatchRefusalV1.BATCH_NOT_FOUND -> text("Production batch was not found.", "لم يُعثر على دفعة الإنتاج.")
    LocalProductionBatchRefusalV1.REVISION_CONFLICT -> text("Production batch revision changed; reload before retrying.", "تغيرت مراجعة دفعة الإنتاج؛ أعد التحميل قبل المحاولة.")
    LocalProductionBatchRefusalV1.YIELD_ALREADY_POSTED -> text("Finished yield was already posted once for this batch.", "تم ترحيل العائد النهائي لهذه الدفعة بالفعل.")
    LocalProductionBatchRefusalV1.ESTIMATED_YIELD_NOT_SELLABLE -> text("Estimated WIP yield is not sellable before actual finished yield is posted.", "العائد التقديري غير قابل للبيع قبل ترحيل العائد النهائي الفعلي.")
    LocalProductionBatchRefusalV1.UNIT_MISMATCH -> text("Unit or scale does not match this production batch.", "الوحدة أو المقياس لا يطابق دفعة الإنتاج هذه.")
    LocalProductionBatchRefusalV1.WASTE_COST_EXCEEDS_ISSUED_COST -> text("Waste cost allocation exceeds total issued ingredient cost.", "تخصيص تكلفة الفاقد يتجاوز إجمالي تكلفة المكونات المصروفة.")
    LocalProductionBatchRefusalV1.INSUFFICIENT_ASSEMBLED_STOCK -> text("Insufficient released assembled output stock.", "المخزون المجمع النهائي المتاح غير كافٍ.")
    LocalProductionBatchRefusalV1.DUPLICATE_ASSEMBLED_SALE -> text("This assembled output sale was already recorded for this batch.", "سُجل هذا البيع للمنتج المجمع بالفعل لهذه الدفعة.")
    LocalProductionBatchRefusalV1.TOTAL_OVERFLOW -> text("Production quantity or cost total overflowed safe bounds.", "تجاوزت الكمية أو التكلفة الحدود الآمنة.")
    LocalProductionBatchRefusalV1.ZERO_YIELD_REQUIRES_FULL_WASTE_COST -> text("Zero actual yield requires allocating full issued cost to waste.", "يتطلب العائد الفعلي الصفري تخصيص كامل التكلفة المصروفة للفاقد.")
    LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK -> text("Insufficient raw ingredient stock to issue into production.", "مخزون المكونات الخام غير كافٍ للصرف إلى الإنتاج.")
    LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE -> text("Normalized stock storage is unavailable for this production batch.", "تخزين المخزون المعياري غير متاح لدفعة الإنتاج هذه.")
}
