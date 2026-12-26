package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.security.LocalInterBranchRouteCodecV1
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision

internal suspend fun stockSetupWorkflow(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage {
    if (query.reference != null || query.cursor != null || query.search.isNotBlank()) invalid()
    val reply = access.read(LocalStockRelationalQueriesV2.profile())
    val active = LocalStockRelationalQueriesV2.normalized(reply.payload)
    val explanation = text(
        "Initialize normalized storage only for a master-proved empty stock estate. The master scans current rows, claims and retained history atomically. " +
            "This does not import stock, migrate existing data, reset balances or bypass recovery. Existing stock/history requires a separately implemented migration. " +
            "Normalized same-branch transfers are available for safe, released, unreserved company stock. Broader custody transfers and linked cost corrections remain unavailable; do not initialize to bypass a held workflow.",
        "تهيئة التخزين المنظم فقط عندما يثبت الجهاز الرئيسي خلو حالة المخزون كاملةً. يفحص السجلات والمطالبات والتاريخ المحفوظ ذريًا. " +
            "لا يستورد هذا مخزونًا ولا يرحّل بيانات قائمة ولا يعيد ضبط الأرصدة أو يتجاوز الاسترداد. المخزون أو التاريخ القائم يتطلب ترحيلًا منفصلًا لم يُنفذ بعد. " +
            "النقل المنظم داخل الفرع متاح لمخزون الشركة الآمن والمفرج عنه وغير المحجوز. نقل العهدة الأوسع وتصحيحات التكلفة المرتبطة غير متاحين؛ لا تستخدم التهيئة لتجاوز إجراء معلق.")
    val forms = if (!active && access.installed.has(LocalStockRelationalProfileV2.COMMAND) && access.allow(LocalAction.STOCK_INITIALIZE))
        listOf(form(LocalAction.STOCK_INITIALIZE, listOf(newIdField(LocalField.DOCUMENT_ID), stockReasonField()), explanation).copy(
            confirmation = text("I understand this is empty-stock initialization, not migration, opening quantities or a reset.",
                "أفهم أن هذا يهيئ مخزونًا فارغًا، وليس ترحيل بيانات أو كميات افتتاحية أو إعادة ضبط."))) else emptyList()
    return LocalWorkflowPage(query.workflow, listOf(LocalRecord(LocalRecordReference(LocalRecordKind.BRANCH, access.view.scope.branchId),
        text("Current stock storage profile", "نمط تخزين المخزون الحالي"),
        if (active) text("Normalized storage is active", "التخزين المنظم نشط")
        else text("Normalized storage is not active — emptiness is not established", "التخزين المنظم غير نشط — لم يثبت خلو المخزون"),
        selectable = false)), forms, text("${explanation.english} ${readCut(reply).english}", "${explanation.arabic} ${readCut(reply).arabic}"))
}

internal suspend fun prepareStockInitialization(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    if (intent.action != LocalAction.STOCK_INITIALIZE || intent.reference != null || intent.lines.isNotEmpty() || intent.lineField != null) invalid()
    val input = InputValues(intent.values)
    val id = input.id(LocalField.DOCUMENT_ID)
    access.requireAction(intent.action, id)
    val reason = input.text(LocalField.REASON)
    input.finish()
    if (LocalStockRelationalQueriesV2.normalized(access.read(LocalStockRelationalQueriesV2.profile()).payload))
        invalid(LocalField.DOCUMENT_ID)
    // Only a fresh intent reaches here. The complete authoritative estate check belongs to
    // the existing atomic handler; this Boolean is not proof that initialization may succeed.
    return LocalStockRelationalCommandsV2.initializeFresh(intent.operationId, id, reason)
}

internal fun stockInitializationRecorded(entry: StoredClientIntentV1, reply: MutationReply.Recorded): LocalOperationResult.Recorded {
    val request = entry.request()
    if (!actionMatches(entry.localAction, request)) unavailable()
    val value = LocalStockRelationalCommandsV2.decodeInitializationResult(request.payload, reply.result)
    if (value.freshEmpty != reply.committed) unavailable()
    val message = if (value.freshEmpty) text("The master initialized an empty stock estate. No quantities, costs or supplier obligations were created.",
        "هيأ الجهاز الرئيسي حالة مخزون فارغة. لم تُنشأ كميات أو تكاليف أو التزامات موردين.")
    else text("Existing stock or retained stock history requires migration. Initialization was durably rejected; nothing was reset or imported.",
        "المخزون القائم أو تاريخه المحفوظ يتطلب ترحيلًا. سُجل رفض التهيئة بشكل دائم؛ لم تتم إعادة ضبط أو استيراد شيء.")
    return LocalOperationResult.Recorded(entry.operationId, if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED,
        message, LocalRecord(LocalRecordReference(LocalRecordKind.BRANCH, entry.owner.scope.branchId), entry.label.ui(),
            values = listOf(recordValue(fieldLabel(LocalField.DOCUMENT_ID), literal(value.initializationId.value))), selectable = false), reply.replayed)
}

internal suspend fun stockCostWorkflow(access: GatewayAccess, query: LocalWorkflowQuery, skuId: DomainId): LocalWorkflowPage {
    val after = parseCursor(query.cursor, "stock-costs")
    val reply = access.read(LocalStockCommands.costs(skuId, after, 25))
    val page = LocalStockQueries.decodeCosts(reply.payload)
    if (page.skuId != skuId || page.rows.size > 25 || page.rows.map { it.poolId }.distinct().size != page.rows.size ||
        page.rows.zipWithNext().any { (a, b) -> a.poolId.value >= b.poolId.value } ||
        after != null && page.rows.any { it.poolId.value <= after.value } ||
        page.nextAfter != null && page.nextAfter != page.rows.lastOrNull()?.poolId ||
        page.itemStorageRevision == null && page.rows.isNotEmpty() ||
        page.itemStorageRevision?.value?.let { it <= 0 } == true ||
        page.rows.any { it.quantity.scaled < 0 || it.carryingValue.currency != Currency.EGP || it.carryingValue.minor < 0 ||
            it.storageRevision.value <= 0 || it.valuationRevision.value < 0 }) unavailable()
    val records = page.rows.map { row -> LocalRecord(LocalRecordReference(LocalRecordKind.STOCK_VALUE_POOL, row.poolId, parentId = skuId),
        text("Company-owned stock value", "قيمة مخزون مملوك للشركة"), values = listOf(
            recordValue(fieldLabel(LocalField.SKU_ID), literal(skuId.value)),
            recordValue(fieldLabel(LocalField.WAREHOUSE_ID), literal(row.warehouseId.value)),
            recordValue(text("Pool quantity", "كمية وعاء التقييم"), quantityText(row.quantity)),
            recordValue(text("Current carrying value", "القيمة الدفترية الحالية"), moneyText(row.carryingValue)),
            recordValue(text("Valuation revision", "مراجعة التقييم"), literal(row.valuationRevision.value.toString())),
            recordValue(text("Pool storage revision", "مراجعة تخزين وعاء التقييم"), literal(row.storageRevision.value.toString()))), selectable = false) }
    val notice = if (page.itemStorageRevision == null) text("No stock item is available at this authorized cost-read cut; no zero balance or zero cost is inferred.",
        "لا يوجد سجل صنف مخزون متاح في مراجعة قراءة التكلفة المصرح بها؛ لا يُستنتج رصيد أو تكلفة صفرية.")
    else text("Current company-owned values only, not supplier-owned custody, a sale price, profit or a cost correction. " +
        "Average cost is the exact carrying-value / quantity ratio; a zero quantity has no average. ${readCut(reply).english}",
        "القيم الحالية للمخزون المملوك للشركة فقط، وليست عهدة المورد أو سعر بيع أو ربحًا أو تصحيح تكلفة. " +
            "متوسط التكلفة هو نسبة القيمة الدفترية إلى الكمية بدقة؛ الكمية الصفرية ليس لها متوسط. ${readCut(reply).arabic}")
    val forms = if (!access.installed.isStockTransfersOnly &&
        page.itemStorageRevision != null &&
        page.rows.isNotEmpty() &&
        access.installed.has(LocalStockRelationalProfileV2.COMMAND) &&
        access.hasHint(Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM)) &&
        access.allow(LocalAction.STOCK_LANDED_COST_CORRECT, skuId)
    ) {
        val defaultPool = page.rows.first()
        listOf(
            form(
                LocalAction.STOCK_LANDED_COST_CORRECT,
                listOf(
                    newIdField(LocalField.ADJUSTMENT_ID),
                    idField(LocalField.SKU_ID, skuId),
                    idField(LocalField.WAREHOUSE_ID, defaultPool.warehouseId, readOnly = page.rows.size == 1),
                    revisionField(LocalField.EXPECTED_ITEM_STORAGE_REVISION, checkNotNull(page.itemStorageRevision)),
                    revisionField(LocalField.EXPECTED_POOL_REVISION, defaultPool.valuationRevision, readOnly = page.rows.size == 1),
                    idField(LocalField.SOURCE_ID, DomainId.random(), readOnly = false),
                    idField(LocalField.RECEIPT_ID, readOnly = false),
                    scalar(
                        LocalField.TARGET_DELTA,
                        LocalInputKind.DECIMAL,
                        maximum = 24,
                        help = text(
                            "Cumulative target cost delta in EGP (negative reduces, 0 cancels prior charge).",
                            "فرق التكلفة التراكمي المستهدف بالجنيه المصري (السالب يخفض والصفر يلغي المصروف السابق).",
                        ),
                    ).copy(allowNegative = true),
                    stockReasonField(),
                ),
                text(
                    "Post a landed-cost correction against an existing company-owned purchase receipt. Recomputes held carrying value and consumed COGS variance without altering historical sale prices or supplier payables.",
                    "ترحيل تصحيح تكلفة واصلة لإذن استلام شراء مملوك للشركة. يعيد حساب القيمة الدفترية وفارق تكلفة المبيعات دون تعديل أسعار البيع التاريخية أو مستحقات الموردين.",
                ),
            ),
        )
    } else emptyList()
    return LocalWorkflowPage(query.workflow, records, forms, notice, cursor("stock-costs", page.nextAfter))
}

internal fun stockExpireSweepForm(access: GatewayAccess): LocalActionForm? {
    if (!access.installed.has(LocalStockRelationalProfileV2.COMMAND) ||
        !access.allow(LocalAction.STOCK_EXPIRE_SWEEP)
    ) return null
    return form(
        LocalAction.STOCK_EXPIRE_SWEEP,
        listOf(newIdField(LocalField.SWEEP_ID), stockReasonField()),
        text(
            "Scan all positions and reservations at authoritative master time to mark elapsed lots EXPIRED and hold or release expired reservations.",
            "فحص جميع المواضع والحجوزات وفق وقت الجهاز الرئيسي المعتمد لوسم التشغيلات المنتهية بـ EXPIRED وتقييد أو تحرير الحجوزات المنتهية.",
        ),
    )
}

internal fun interBranchRouteActivateForm(access: GatewayAccess): LocalActionForm? {
    if (!access.installed.has(LocalStockRelationalProfileV2.COMMAND) ||
        !access.installed.has(LocalStockRelationalQueriesV2.INTER_BRANCH_ROUTE) ||
        !access.allow(LocalAction.INTER_BRANCH_ROUTE_ACTIVATE)
    ) return null
    return form(
        LocalAction.INTER_BRANCH_ROUTE_ACTIVATE,
        listOf(
            scalar(LocalField.SIGNED_ROUTE_JSON, LocalInputKind.MULTILINE, maximum = 4096),
            stockReasonField(),
        ),
        text(
            "Activate a company-root-signed inter-branch transfer route on this branch master.",
            "تفعيل مسار نقل بين الفروع موقّع من جذر الشركة على الجهاز الرئيسي لهذا الفرع.",
        ),
    )
}

internal fun interBranchReceiveForm(access: GatewayAccess, transferId: DomainId? = null, expectedRevision: Revision = Revision(0)): LocalActionForm? {
    if (!access.installed.has(LocalStockRelationalProfileV2.COMMAND) ||
        !access.installed.has(LocalStockRelationalQueriesV2.INTER_BRANCH_TRANSFER) ||
        !access.allow(LocalAction.TRANSFER_RECEIVE, transferId)
    ) return null
    return form(
        LocalAction.TRANSFER_RECEIVE,
        listOf(
            scalar(LocalField.INTER_BRANCH_EVIDENCE_JSON, LocalInputKind.MULTILINE, maximum = 4096),
            newIdField(LocalField.DESTINATION_EVENT_ID),
            revisionField(LocalField.EXPECTED_REVISION, expectedRevision, readOnly = transferId != null),
            scalar(LocalField.EXPECTED_ITEM_STORAGE_REVISION, LocalInputKind.INTEGER, required = false, readOnly = false, maximum = 19),
            idField(LocalField.UNIT, readOnly = false),
            scalar(LocalField.QUANTITY_SCALE, LocalInputKind.INTEGER, readOnly = false, maximum = 1),
            exactQuantityField(LocalField.QUANTITY),
            scalar(LocalField.FINAL_RECEIPT, LocalInputKind.CHECKBOX, LocalScalarValue.Flag(true)),
            stockReasonField(),
        ),
        text(
            "Receive stock dispatched from an authorized source branch using its signed dispatch evidence.",
            "استلام مخزون مرسل من فرع مصدر معتمد باستخدام إثبات الإرسال الموقع.",
        ),
    )
}

internal suspend fun interBranchRouteWorkflow(access: GatewayAccess, query: LocalWorkflowQuery, routeId: DomainId): LocalWorkflowPage {
    val reply = access.read(LocalStockRelationalQueriesV2.interBranchRoute(routeId))
    val route = LocalStockRelationalQueriesV2.decodeInterBranchRoute(reply.payload)
    if (route == null) {
        return LocalWorkflowPage(
            query.workflow,
            emptyList(),
            listOfNotNull(interBranchRouteActivateForm(access)),
            text(
                "No inter-branch route is activated for that ID at this read cut. ${readCut(reply).english}",
                "لا يوجد مسار نقل بين الفروع مفعّل لهذا المعرف في مراجعة القراءة هذه. ${readCut(reply).arabic}",
            ),
        )
    }
    val auth = route.signedRoute.authorization
    val record = LocalRecord(
        LocalRecordReference(LocalRecordKind.INTER_BRANCH_ROUTE, routeId, route.storageRevision),
        text("Activated inter-branch transfer route", "مسار نقل مفعّل بين الفروع"),
        text("Active", "نشط"),
        listOf(
            recordValue(fieldLabel(LocalField.ROUTE_AUTHORIZATION_ID), literal(auth.routeAuthorizationId.value)),
            recordValue(text("Source branch", "الفرع المصدر"), literal(auth.source.branchId.value)),
            recordValue(text("Destination branch", "الفرع الوجهة"), literal(auth.destination.branchId.value)),
            recordValue(text("Activated by", "فُعّل بواسطة"), literal(route.activatedBy.value)),
            recordValue(text("Activated at", "وقت التفعيل"), literal(route.activatedAt.canonicalString())),
            recordValue(fieldLabel(LocalField.EXPECTED_STORAGE_REVISION), literal(route.storageRevision.value.toString())),
        ),
        selectable = false,
    )
    return LocalWorkflowPage(query.workflow, listOf(record), emptyList(), readCut(reply))
}

internal suspend fun interBranchTransferWorkflow(access: GatewayAccess, query: LocalWorkflowQuery, transferId: DomainId): LocalWorkflowPage {
    val reply = access.read(LocalStockRelationalQueriesV2.interBranchTransfer(transferId))
    val transfer = LocalStockRelationalQueriesV2.decodeInterBranchTransfer(reply.payload)
        ?: return LocalWorkflowPage(
            query.workflow,
            emptyList(),
            emptyList(),
            text(
                "No inter-branch transfer is available for that exact ID at this authorized read cut. ${readCut(reply).english}",
                "لا يوجد نقل بين الفروع متاح لهذا المعرف المحدد في مراجعة القراءة المصرح بها. ${readCut(reply).arabic}",
            ),
        )
    val record = LocalRecord(
        LocalRecordReference(LocalRecordKind.INTER_BRANCH_TRANSFER, transferId, transfer.storageRevision),
        text("Inter-branch stock transfer", "نقل مخزون بين الفروع"),
        literal(transfer.role.name),
        buildList {
            add(recordValue(fieldLabel(LocalField.TRANSFER_ID), literal(transferId.value)))
            add(recordValue(fieldLabel(LocalField.ROUTE_AUTHORIZATION_ID), literal(transfer.routeAuthorizationId.value)))
            add(recordValue(fieldLabel(LocalField.SKU_ID), literal(transfer.dispatch.skuId.value)))
            add(recordValue(text("Source warehouse", "المخزن المصدر"), literal(transfer.dispatch.sourceWarehouseId.value)))
            add(recordValue(text("Destination warehouse", "المخزن الوجهة"), literal(transfer.dispatch.destinationWarehouseId.value)))
            add(recordValue(text("Dispatched quantity", "الكمية المرسلة"), quantityText(transfer.dispatch.quantity)))
            add(recordValue(text("Dispatched carrying value", "القيمة الدفترية المرسلة"), moneyText(transfer.dispatch.carryingValue)))
            add(recordValue(text("Accepted quantity", "الكمية المستلمة"), quantityText(transfer.accepted)))
            add(recordValue(text("Accepted value", "القيمة المستلمة"), moneyText(transfer.acceptedValue)))
            add(recordValue(text("In transit quantity", "الكمية قيد النقل"), quantityText(transfer.inTransit)))
            add(recordValue(text("In transit value", "القيمة قيد النقل"), moneyText(transfer.inTransitValue)))
            transfer.latestReceipt?.let {
                add(recordValue(text("Latest receipt revision", "أحدث مراجعة استلام"), literal(it.revision.value.toString())))
                add(recordValue(text("Final receipt", "استلام نهائي"), if (it.finalReceipt) text("Yes", "نعم") else text("No", "لا")))
            }
            transfer.recordedLoss?.let {
                add(recordValue(text("Settled shortage quantity", "كمية العجز المسوّى"), quantityText(it.quantity)))
                add(recordValue(text("Settled shortage value", "قيمة العجز المسوّى"), moneyText(it.carryingValue)))
            }
        },
        selectable = false,
    )
    val forms = mutableListOf<LocalActionForm>()
    val currentRev = transfer.latestReceipt?.revision ?: Revision(0)
    if (transfer.role == LocalInterBranchTransferRole.SOURCE && transfer.recordedLoss == null) {
        if (transfer.latestReceipt?.finalReceipt != true && access.allow(LocalAction.INTER_BRANCH_RECEIPT_RECORD, transferId)) {
            forms += form(
                LocalAction.INTER_BRANCH_RECEIPT_RECORD,
                listOf(
                    idField(LocalField.TRANSFER_ID, transferId),
                    revisionField(LocalField.EXPECTED_REVISION, currentRev),
                    scalar(LocalField.INTER_BRANCH_EVIDENCE_JSON, LocalInputKind.MULTILINE, maximum = 4096),
                    stockReasonField(),
                ),
                text(
                    "Record signed destination receipt evidence on the source branch.",
                    "تسجيل إثبات الاستلام الموقع من الوجهة في الفرع المصدر.",
                ),
            )
        }
        val finalReceipt = transfer.latestReceipt?.takeIf { it.finalReceipt }
        if (finalReceipt != null && transfer.inTransit.scaled > 0L && access.allow(LocalAction.INTER_BRANCH_SHORTAGE_SETTLE, transferId)) {
            forms += form(
                LocalAction.INTER_BRANCH_SHORTAGE_SETTLE,
                listOf(
                    idField(LocalField.TRANSFER_ID, transferId),
                    idField(LocalField.FINAL_RECEIPT_OPERATION_ID, DomainId(finalReceipt.operationId.value)),
                    newIdField(LocalField.LOSS_EVIDENCE_ID),
                    stockReasonField(),
                ),
                text(
                    "Settle the final in-transit shortage after final destination receipt.",
                    "تسوية العجز النهائي قيد النقل بعد الاستلام النهائي في الوجهة.",
                ),
            )
        }
    } else if (transfer.role == LocalInterBranchTransferRole.DESTINATION && transfer.latestReceipt?.finalReceipt != true) {
        interBranchReceiveForm(access, transferId, currentRev)?.let(forms::add)
    }
    return LocalWorkflowPage(query.workflow, listOf(record), forms, readCut(reply))
}

internal suspend fun prepareStockR2AdminCommand(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    if (intent.lines.isNotEmpty() || intent.lineField != null) invalid(LocalField.LINES)
    val input = InputValues(intent.values)
    val request = when (intent.action) {
        LocalAction.STOCK_EXPIRE_SWEEP -> {
            val sweepId = input.id(LocalField.SWEEP_ID)
            access.requireAction(intent.action, sweepId)
            val reason = input.text(LocalField.REASON)
            LocalStockRelationalCommandsV2.expire(intent.operationId, sweepId, reason)
        }
        LocalAction.STOCK_LANDED_COST_CORRECT -> {
            val adjustmentId = input.id(LocalField.ADJUSTMENT_ID)
            val skuId = input.id(LocalField.SKU_ID)
            if (!access.hasHint(Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM))) {
                throw GatewayFailure(LocalServiceProblem.DENIED)
            }
            access.requireAction(intent.action, skuId)
            val warehouseId = input.id(LocalField.WAREHOUSE_ID)
            val expectedItemRev = input.revision(LocalField.EXPECTED_ITEM_STORAGE_REVISION)
            val expectedPoolRev = input.revision(LocalField.EXPECTED_POOL_REVISION)
            val sourceId = input.id(LocalField.SOURCE_ID)
            val receiptId = input.id(LocalField.RECEIPT_ID)
            val targetDelta = input.money(LocalField.TARGET_DELTA)
            val reason = input.text(LocalField.REASON)
            LocalStockRelationalCommandsV2.adjustReceiptCost(
                intent.operationId,
                LocalReceiptCostAdjustmentRequest(
                    adjustmentId = adjustmentId,
                    skuId = skuId,
                    warehouseId = warehouseId,
                    expectedItemRevision = expectedItemRev,
                    expectedPoolRevision = expectedPoolRev,
                    sourceId = sourceId,
                    receiptId = receiptId,
                    targetDelta = targetDelta,
                    reasonCode = reason,
                ),
            )
        }
        LocalAction.INTER_BRANCH_ROUTE_ACTIVATE -> {
            val rawJson = input.text(LocalField.SIGNED_ROUTE_JSON)
            val signed = try {
                LocalInterBranchRouteCodecV1.decode(rawJson.encodeToByteArray())
            } catch (_: Exception) {
                invalid(LocalField.SIGNED_ROUTE_JSON)
            }
            access.requireAction(intent.action, signed.authorization.routeAuthorizationId)
            val reason = input.text(LocalField.REASON)
            LocalStockRelationalCommandsV2.activateInterBranchRoute(
                intent.operationId,
                LocalInterBranchRouteActivationRequest(signed, reason),
            )
        }
        LocalAction.TRANSFER_RECEIVE -> {
            val rawJson = input.text(LocalField.INTER_BRANCH_EVIDENCE_JSON)
            val evidence = try {
                InterBranchTransferEvidenceCodecV1.decode(StoredBytes(rawJson.encodeToByteArray()))
            } catch (_: Exception) {
                invalid(LocalField.INTER_BRANCH_EVIDENCE_JSON)
            }
            val transferId = evidence.commit.fact.dispatch.transferId
            access.requireAction(intent.action, transferId)
            val destEventId = input.id(LocalField.DESTINATION_EVENT_ID)
            val expectedRev = input.revision(LocalField.EXPECTED_REVISION)
            val expectedItemRev = input.optionalRevision(LocalField.EXPECTED_ITEM_STORAGE_REVISION)
            val unitId = input.id(LocalField.UNIT)
            val scale = input.integer(LocalField.QUANTITY_SCALE)
            if (scale !in 0L..6L) invalid(LocalField.QUANTITY_SCALE)
            val acceptedQuantity = try {
                Quantity.parse(unitId, input.decimal(LocalField.QUANTITY), scale.toInt())
            } catch (_: Exception) {
                invalid(LocalField.QUANTITY)
            }
            val finalReceipt = input.flag(LocalField.FINAL_RECEIPT)
            val reason = input.text(LocalField.REASON)
            LocalStockRelationalCommandsV2.receiveInterBranch(
                intent.operationId,
                LocalInterBranchReceiveRequest(
                    dispatchEvidence = evidence,
                    destinationEventId = destEventId,
                    expectedRevision = expectedRev,
                    expectedItemRevision = expectedItemRev,
                    acceptedQuantity = acceptedQuantity,
                    finalReceipt = finalReceipt,
                    reasonCode = reason,
                ),
            )
        }
        LocalAction.INTER_BRANCH_RECEIPT_RECORD -> {
            val transferId = input.id(LocalField.TRANSFER_ID)
            access.requireAction(intent.action, transferId)
            val expectedRev = input.revision(LocalField.EXPECTED_REVISION)
            val rawJson = input.text(LocalField.INTER_BRANCH_EVIDENCE_JSON)
            val evidence = try {
                InterBranchTransferEvidenceCodecV1.decode(StoredBytes(rawJson.encodeToByteArray()))
            } catch (_: Exception) {
                invalid(LocalField.INTER_BRANCH_EVIDENCE_JSON)
            }
            if (evidence.commit.fact.dispatch.transferId != transferId) invalid(LocalField.INTER_BRANCH_EVIDENCE_JSON)
            val reason = input.text(LocalField.REASON)
            LocalStockRelationalCommandsV2.recordInterBranchReceipt(
                intent.operationId,
                LocalInterBranchReceiptObservationRequest(evidence, expectedRev, reason),
            )
        }
        LocalAction.INTER_BRANCH_SHORTAGE_SETTLE -> {
            val transferId = input.id(LocalField.TRANSFER_ID)
            access.requireAction(intent.action, transferId)
            val finalReceiptOpId = OperationId(input.id(LocalField.FINAL_RECEIPT_OPERATION_ID).value)
            val lossEvidenceId = input.id(LocalField.LOSS_EVIDENCE_ID)
            val reason = input.text(LocalField.REASON)
            LocalStockRelationalCommandsV2.settleInterBranchShortage(
                intent.operationId,
                LocalInterBranchShortageSettlementRequest(transferId, finalReceiptOpId, lossEvidenceId, reason),
            )
        }
        else -> invalid()
    }
    input.finish()
    return request
}
