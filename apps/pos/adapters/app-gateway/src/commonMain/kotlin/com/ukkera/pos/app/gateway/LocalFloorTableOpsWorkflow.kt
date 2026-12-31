package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*

internal val floorTableOpsActions: Set<LocalAction> = setOf(
    LocalAction.FLOOR_SEAT_GUESTS,
    LocalAction.FLOOR_ASSIGN_SEAT,
    LocalAction.FLOOR_SET_PAYMENT_LOCK,
    LocalAction.FLOOR_SPLIT_CHECK,
    LocalAction.FLOOR_MERGE_CHECKS,
    LocalAction.FLOOR_RELEASE_TABLE,
)

internal fun floorTableOpsAction(request: LocalFloorTableOpsRequestV1): LocalAction = when (request) {
    is LocalFloorTableOpsRequestV1.SeatGuests -> LocalAction.FLOOR_SEAT_GUESTS
    is LocalFloorTableOpsRequestV1.AssignSeat -> LocalAction.FLOOR_ASSIGN_SEAT
    is LocalFloorTableOpsRequestV1.SetPaymentLock -> LocalAction.FLOOR_SET_PAYMENT_LOCK
    is LocalFloorTableOpsRequestV1.SplitCheck -> LocalAction.FLOOR_SPLIT_CHECK
    is LocalFloorTableOpsRequestV1.MergeChecks -> LocalAction.FLOOR_MERGE_CHECKS
    is LocalFloorTableOpsRequestV1.ReleaseTable -> LocalAction.FLOOR_RELEASE_TABLE
}

internal suspend fun readFloorTableStateForUi(
    access: GatewayAccess,
    tableId: DomainId,
): LocalFloorTableStateV1? {
    val perm = Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM)
    if (!access.installed.has(LocalFloorTableOpsCodec.QUERY) ||
        !access.hasHint(perm, tableId)
    ) return null
    val scope = access.view.scope
    val matchingGrants = access.view.policy.grants.filter { grant ->
        val scopeMatches = when (val gs = grant.scope) {
            is com.ukkera.pos.security.BranchScope -> gs == scope
            is com.ukkera.pos.security.CompanyScope -> gs == scope.company()
        }
        scopeMatches &&
            (grant.namedSubjectId == null || grant.namedSubjectId == access.view.actorId) &&
            (grant.targetIds == null || tableId in grant.targetIds.orEmpty()) &&
            grant.permission == perm
    }
    val anyOwnerHint = matchingGrants.none { it.effect == com.ukkera.pos.security.GrantEffect.DENY } &&
        matchingGrants.any {
            it.effect == com.ukkera.pos.security.GrantEffect.ALLOW &&
                it.ownerAccess == com.ukkera.pos.security.OwnerAccess.ANY_OWNER
        }
    val reply = try {
        access.read(LocalFloorTableOpsCodec.read(tableId, anyOwnerRead = anyOwnerHint))
    } catch (failure: GatewayFailure) {
        if (failure.problem == LocalServiceProblem.DENIED) return null
        throw failure
    }
    return when (val decoded = LocalFloorTableOpsCodec.decodeRead(reply.payload)) {
        LocalFloorTableOpsReadResultV1.NotFound -> null
        is LocalFloorTableOpsReadResultV1.Found -> decoded.table
    }
}

internal fun floorTableStateUi(
    state: LocalFloorTableStateV1,
    orderRevisions: Map<DomainId, Revision> = emptyMap(),
): LocalFoodUiTableState =
    LocalFoodUiTableState(
        revision = state.revision,
        occupancy = state.occupancy.name,
        guestCount = state.guestCount,
        checks = state.checks.map { check ->
            LocalFoodUiTableCheck(
                orderId = check.orderId,
                currencyCode = check.currency.name,
                portionIds = check.portionIds,
                seats = check.seats.map { seat ->
                    LocalFoodUiTableSeat(seat.seatNumber, seat.guestLabel, seat.portionIds)
                },
                paymentLocked = check.paymentLocked,
                orderStorageRevision = orderRevisions[check.orderId],
            )
        },
    )

internal suspend fun readFloorTableCheckRevisionsForTransfer(
    access: GatewayAccess,
    state: LocalFloorTableStateV1?,
): Map<DomainId, Revision> {
    if (state == null || state.checks.isEmpty()) return emptyMap()
    if (!access.installed.has(LocalFoodTableAssignmentProfileV1.COMMAND) ||
        !access.installed.has(LocalFoodTableAssignmentReadCodecV1.QUERY)
    ) return emptyMap()
    return buildMap {
        for (check in state.checks) {
            if (!access.allow(LocalAction.FOOD_ASSIGN_TABLE, check.orderId)) continue
            val rev = try {
                foodRead(access, LocalFoodQueryV1.Order(check.orderId)).result.detail?.summary?.revision
            } catch (failure: GatewayFailure) {
                if (failure.problem in setOf(LocalServiceProblem.DENIED, LocalServiceProblem.FOOD_TARGET_UNAVAILABLE, LocalServiceProblem.NOT_IMPLEMENTED)) null
                else throw failure
            }
            if (rev != null) put(check.orderId, rev)
        }
    }
}

internal suspend fun floorTableOpsForms(
    access: GatewayAccess,
    floorId: DomainId,
    tableId: DomainId,
    tableActive: Boolean,
    state: LocalFloorTableStateV1?,
): List<LocalActionForm> {
    if (!access.installed.has(LocalFloorTableOpsCodec.COMMAND) ||
        !access.allow(LocalAction.FLOOR_SPLIT_CHECK, tableId)
    ) return emptyList()

    val forms = mutableListOf<LocalActionForm>()

    if (tableActive && (state == null || state.occupancy == LocalTableOccupancyStateV1.AVAILABLE)) {
        forms += form(
            LocalAction.FLOOR_SEAT_GUESTS,
            listOf(
                idField(LocalField.TABLE_ID, tableId, readOnly = true),
                idField(LocalField.FLOOR_ID, floorId, readOnly = true),
                scalar(
                    LocalField.EXPECTED_REVISION,
                    LocalInputKind.INTEGER,
                    state?.revision?.let { LocalScalarValue.Integer(it.value) },
                    required = false,
                    readOnly = true,
                    maximum = 19,
                ),
                idField(LocalField.ORDER_ID, null),
                choiceField(
                    LocalField.CURRENCY,
                    Currency.entries.map { LocalChoice(it.name, literal(it.name)) },
                    initial = access.branchCurrency.name,
                ),
                choiceField(
                    LocalField.CHANNEL,
                    listOf(LocalChoice(LocalSalesChannel.DINE_IN.name, text("Dine-in", "صالة"))),
                    initial = LocalSalesChannel.DINE_IN.name,
                ).copy(readOnly = true),
                scalar(LocalField.GUEST_COUNT, LocalInputKind.INTEGER, LocalScalarValue.Integer(2), maximum = 2),
                scalar(LocalField.FOOD_PORTION_IDS, LocalInputKind.TEXT, required = false, maximum = 2048),
            ),
            text(
                "Seat guests on this active dine-in table with your own open DINE_IN check.",
                "تسكين الضيوف على هذه الطاولة المفعّلة مع طلب الصالة المفتوح الخاص بك.",
            ),
        )
    }

    if (state != null && state.occupancy == LocalTableOccupancyStateV1.SEATED && state.checks.isNotEmpty()) {
        val canReadLiveFoodOrder = (
            access.installed.has(LocalFoodCheckKitchenCodecV3.QUERY) ||
                access.installed.has(LocalFoodCheckKitchenCodecV2.QUERY) ||
                access.installed.has(LocalFoodCheckKitchenCodecV1.QUERY) ||
                access.installed.has(LocalFoodProfileV1.QUERY)
            ) && access.hasHint(Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM), tableId)
        val livePortionCounts: Map<DomainId, Int> = state.checks.associate { check ->
            val liveCount = if (canReadLiveFoodOrder) {
                try {
                    foodRead(access, LocalFoodQueryV1.Order(check.orderId)).result.detail?.summary?.portionCount
                } catch (failure: GatewayFailure) {
                    if (failure.problem == LocalServiceProblem.DENIED || failure.problem == LocalServiceProblem.NOT_IMPLEMENTED) null
                    else throw failure
                }
            } else {
                null
            }
            check.orderId to (liveCount ?: check.portionIds.size)
        }
        fun checkChoice(c: LocalTableCheckRecordV1): LocalChoice {
            val count = livePortionCounts[c.orderId] ?: c.portionIds.size
            val shortId = "\u2066${c.orderId.value.take(8)}\u2069"
            return LocalChoice(
                c.orderId.value,
                text("$shortId ($count portions)", "$shortId ($count حصص)"),
            )
        }
        val checkChoices = state.checks.map(::checkChoice)
        val unlockedChecks = state.checks.filterNot { it.paymentLocked }
        val splittable = unlockedChecks.filter { (livePortionCounts[it.orderId] ?: it.portionIds.size) >= 2 }
        val selectedCheck = state.checks.first()

        forms += form(
            LocalAction.FLOOR_ASSIGN_SEAT,
            listOf(
                idField(LocalField.TABLE_ID, tableId, readOnly = true),
                revisionField(LocalField.EXPECTED_REVISION, state.revision),
                choiceField(LocalField.ORDER_ID, checkChoices, initial = selectedCheck.orderId.value),
                scalar(LocalField.SEAT_NUMBER, LocalInputKind.INTEGER, LocalScalarValue.Integer(1), maximum = 2),
                scalar(LocalField.GUEST_LABEL, LocalInputKind.TEXT, maximum = 48),
                idField(LocalField.PORTION_ID, null),
            ),
            text(
                "Assign a portion on a seated check to a seat number and guest label.",
                "تعيين حصة في فاتورة جالسة إلى رقم مقعد واسم ضيف.",
            ),
        )

        forms += form(
            LocalAction.FLOOR_SET_PAYMENT_LOCK,
            listOf(
                idField(LocalField.TABLE_ID, tableId, readOnly = true),
                revisionField(LocalField.EXPECTED_REVISION, state.revision),
                choiceField(LocalField.ORDER_ID, checkChoices, initial = selectedCheck.orderId.value),
                scalar(LocalField.PAYMENT_LOCKED, LocalInputKind.CHECKBOX, LocalScalarValue.Flag(!selectedCheck.paymentLocked), required = false),
            ),
            text(
                "Lock or unlock a seated check for split/merge protection.",
                "قفل أو إلغاء قفل فاتورة جالسة لحمايتها من التقسيم أو الدمج.",
            ),
        )

        if (splittable.isNotEmpty()) {
            val splitSourceChoices = splittable.map(::checkChoice)
            forms += form(
                LocalAction.FLOOR_SPLIT_CHECK,
                listOf(
                    idField(LocalField.TABLE_ID, tableId, readOnly = true),
                    revisionField(LocalField.EXPECTED_REVISION, state.revision),
                    choiceField(LocalField.SOURCE_ORDER_ID, splitSourceChoices, initial = splittable.first().orderId.value),
                    newIdField(LocalField.TARGET_ORDER_ID),
                    scalar(LocalField.FOOD_PORTION_IDS, LocalInputKind.TEXT, maximum = 2048),
                ),
                text(
                    "Atomically split selected unlocked portions into a fresh payable DINE_IN check, conserving original prices, taxes, and kitchen identity.",
                    "تقسيم الحصص غير المقفلة المحددة ذريًا إلى فاتورة صالة قابلة للدفع جديدة مع الحفاظ على الأسعار والضرائب الأصلية وهوية المطبخ.",
                ),
            )
        }

        if (unlockedChecks.size >= 2) {
            val mergeChoices = unlockedChecks.map(::checkChoice)
            forms += form(
                LocalAction.FLOOR_MERGE_CHECKS,
                listOf(
                    idField(LocalField.TABLE_ID, tableId, readOnly = true),
                    revisionField(LocalField.EXPECTED_REVISION, state.revision),
                    choiceField(LocalField.SOURCE_ORDER_ID, mergeChoices, initial = unlockedChecks.last().orderId.value),
                    choiceField(LocalField.TARGET_ORDER_ID, mergeChoices, initial = unlockedChecks.first().orderId.value),
                ),
                text(
                    "Atomically merge a compatible unlocked payable DINE_IN check into the target check, conserving all charges, taxes, and kitchen preparations.",
                    "دمج فاتورة صالة قابلة للدفع غير مقفلة ومتوافقة ذريًا في الفاتورة الوجهة مع الحفاظ على جميع الرسوم والضرائب وتجهيزات المطبخ.",
                ),
            )
        }
    }

    if (state != null && state.occupancy != LocalTableOccupancyStateV1.AVAILABLE) {
        forms += form(
            LocalAction.FLOOR_RELEASE_TABLE,
            listOf(
                idField(LocalField.TABLE_ID, tableId, readOnly = true),
                revisionField(LocalField.EXPECTED_REVISION, state.revision),
                scalar(LocalField.MARK_CLEAN_AVAILABLE, LocalInputKind.CHECKBOX, LocalScalarValue.Flag(false), required = false),
            ),
            text(
                "Release this table to dirty/cleaning or directly back to available.",
                "تحرير هذه الطاولة إلى حالة التنظيف أو مباشرة إلى متاحة.",
            ),
        )
    }

    return forms
}

private fun parsePortionIdList(raw: String?, required: Boolean): List<DomainId> {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) {
        if (required) invalid(LocalField.FOOD_PORTION_IDS)
        return emptyList()
    }
    val ids = try {
        trimmed.split(',').map { token ->
            val clean = token.trim()
            if (clean.isEmpty()) invalid(LocalField.FOOD_PORTION_IDS)
            DomainId(clean)
        }
    } catch (_: IllegalArgumentException) {
        invalid(LocalField.FOOD_PORTION_IDS)
    }
    if (ids.size > 64 || ids.distinct().size != ids.size) invalid(LocalField.FOOD_PORTION_IDS)
    return ids
}

internal suspend fun prepareFloorTableOps(access: GatewayAccess, intent: LocalCommandIntent): MutationRequest {
    if (!access.installed.has(LocalFloorTableOpsCodec.COMMAND)) {
        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    if (intent.formVersion != 1 || intent.lines.isNotEmpty() || intent.lineField != null) invalid()
    val input = InputValues(intent.values)
    val request: LocalFloorTableOpsRequestV1 = when (intent.action) {
        LocalAction.FLOOR_SEAT_GUESTS -> {
            val tableId = input.id(LocalField.TABLE_ID)
            val floorId = input.id(LocalField.FLOOR_ID)
            val expectedRevision = input.optionalRevision(LocalField.EXPECTED_REVISION)
            val orderId = input.id(LocalField.ORDER_ID)
            val currency = try {
                Currency.valueOf(input.choice(LocalField.CURRENCY))
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.CURRENCY)
            }
            val channel = try {
                LocalSalesChannel.valueOf(input.choice(LocalField.CHANNEL))
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.CHANNEL)
            }
            val guestCount = input.integer(LocalField.GUEST_COUNT)
            if (guestCount !in 1L..64L) invalid(LocalField.GUEST_COUNT)
            val portions = parsePortionIdList(input.optionalText(LocalField.FOOD_PORTION_IDS), required = false)
            input.finish()
            LocalFloorTableOpsRequestV1.SeatGuests(
                tableId = tableId,
                expectedRevision = expectedRevision,
                floorId = floorId,
                orderId = orderId,
                currency = currency,
                channel = channel,
                guestCount = guestCount.toInt(),
                portionIds = portions,
            )
        }
        LocalAction.FLOOR_ASSIGN_SEAT -> {
            val tableId = input.id(LocalField.TABLE_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val orderId = input.idOrChoice(LocalField.ORDER_ID)
            val seatNumber = input.integer(LocalField.SEAT_NUMBER)
            if (seatNumber !in 1L..64L) invalid(LocalField.SEAT_NUMBER)
            val guestLabel = input.text(LocalField.GUEST_LABEL)
            val portionId = input.idOrChoice(LocalField.PORTION_ID)
            input.finish()
            try {
                LocalFloorTableOpsRequestV1.AssignSeat(
                    tableId = tableId,
                    expectedRevision = expectedRevision,
                    orderId = orderId,
                    seatNumber = seatNumber.toInt(),
                    guestLabel = guestLabel,
                    portionId = portionId,
                )
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.GUEST_LABEL)
            }
        }
        LocalAction.FLOOR_SET_PAYMENT_LOCK -> {
            val tableId = input.id(LocalField.TABLE_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val orderId = input.idOrChoice(LocalField.ORDER_ID)
            val locked = input.optionalFlag(LocalField.PAYMENT_LOCKED) ?: false
            input.finish()
            LocalFloorTableOpsRequestV1.SetPaymentLock(tableId, expectedRevision, orderId, locked)
        }
        LocalAction.FLOOR_SPLIT_CHECK -> {
            val tableId = input.id(LocalField.TABLE_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val sourceOrderId = input.idOrChoice(LocalField.SOURCE_ORDER_ID)
            val targetOrderId = input.idOrChoice(LocalField.TARGET_ORDER_ID)
            val movePortionIds = parsePortionIdList(input.text(LocalField.FOOD_PORTION_IDS), required = true)
            input.finish()
            try {
                LocalFloorTableOpsRequestV1.SplitCheck(
                    tableId = tableId,
                    expectedRevision = expectedRevision,
                    sourceOrderId = sourceOrderId,
                    targetOrderId = targetOrderId,
                    movePortionIds = movePortionIds,
                )
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.TARGET_ORDER_ID)
            }
        }
        LocalAction.FLOOR_MERGE_CHECKS -> {
            val tableId = input.id(LocalField.TABLE_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val sourceOrderId = input.idOrChoice(LocalField.SOURCE_ORDER_ID)
            val targetOrderId = input.idOrChoice(LocalField.TARGET_ORDER_ID)
            input.finish()
            try {
                LocalFloorTableOpsRequestV1.MergeChecks(tableId, expectedRevision, sourceOrderId, targetOrderId)
            } catch (_: IllegalArgumentException) {
                invalid(LocalField.TARGET_ORDER_ID)
            }
        }
        LocalAction.FLOOR_RELEASE_TABLE -> {
            val tableId = input.id(LocalField.TABLE_ID)
            val expectedRevision = input.revision(LocalField.EXPECTED_REVISION)
            val markClean = input.optionalFlag(LocalField.MARK_CLEAN_AVAILABLE) ?: false
            input.finish()
            LocalFloorTableOpsRequestV1.ReleaseTable(tableId, expectedRevision, markClean)
        }
        else -> throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    }
    access.requireAction(intent.action, request.tableId)
    return LocalFloorTableOpsCodec.command(intent.operationId, request)
}

internal fun floorTableOpsSummary(request: MutationRequest): List<LocalRecordValue> {
    if (request.command != LocalFloorTableOpsCodec.COMMAND) unavailable()
    return when (val body = LocalFloorTableOpsCodec.decode(request.payload)) {
        is LocalFloorTableOpsRequestV1.SeatGuests -> listOf(
            recordValue(fieldLabel(LocalField.TABLE_ID), literal(body.tableId.value)),
            recordValue(fieldLabel(LocalField.ORDER_ID), literal(body.orderId.value)),
            recordValue(fieldLabel(LocalField.GUEST_COUNT), literal(body.guestCount.toString())),
        )
        is LocalFloorTableOpsRequestV1.AssignSeat -> listOf(
            recordValue(fieldLabel(LocalField.TABLE_ID), literal(body.tableId.value)),
            recordValue(fieldLabel(LocalField.ORDER_ID), literal(body.orderId.value)),
            recordValue(fieldLabel(LocalField.SEAT_NUMBER), literal(body.seatNumber.toString())),
            recordValue(fieldLabel(LocalField.GUEST_LABEL), literal(body.guestLabel)),
            recordValue(fieldLabel(LocalField.PORTION_ID), literal(body.portionId.value)),
        )
        is LocalFloorTableOpsRequestV1.SetPaymentLock -> listOf(
            recordValue(fieldLabel(LocalField.TABLE_ID), literal(body.tableId.value)),
            recordValue(fieldLabel(LocalField.ORDER_ID), literal(body.orderId.value)),
            recordValue(fieldLabel(LocalField.PAYMENT_LOCKED), literal(body.locked.toString())),
        )
        is LocalFloorTableOpsRequestV1.SplitCheck -> listOf(
            recordValue(fieldLabel(LocalField.TABLE_ID), literal(body.tableId.value)),
            recordValue(fieldLabel(LocalField.SOURCE_ORDER_ID), literal(body.sourceOrderId.value)),
            recordValue(fieldLabel(LocalField.TARGET_ORDER_ID), literal(body.targetOrderId.value)),
            recordValue(fieldLabel(LocalField.FOOD_PORTION_IDS), literal(body.movePortionIds.joinToString(",") { it.value })),
        )
        is LocalFloorTableOpsRequestV1.MergeChecks -> listOf(
            recordValue(fieldLabel(LocalField.TABLE_ID), literal(body.tableId.value)),
            recordValue(fieldLabel(LocalField.SOURCE_ORDER_ID), literal(body.sourceOrderId.value)),
            recordValue(fieldLabel(LocalField.TARGET_ORDER_ID), literal(body.targetOrderId.value)),
        )
        is LocalFloorTableOpsRequestV1.ReleaseTable -> listOf(
            recordValue(fieldLabel(LocalField.TABLE_ID), literal(body.tableId.value)),
            recordValue(fieldLabel(LocalField.MARK_CLEAN_AVAILABLE), literal(body.markCleanAvailable.toString())),
        )
    }
}

internal fun floorTableOpsRecorded(entry: StoredClientIntentV1, reply: MutationReply.Recorded): LocalOperationResult.Recorded {
    val decision = if (reply.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    var record: LocalRecord? = null
    val message = try {
        val saved = entry.request()
        if (reply.operationId != entry.operationId || !actionMatches(entry.localAction, saved) ||
            entry.localAction !in floorTableOpsActions
        ) unavailable()
        val request = LocalFloorTableOpsCodec.decode(saved.payload)
        when (val result = LocalFloorTableOpsCodec.decodeResult(reply.result)) {
            is LocalFloorTableOpsResultV1.Recorded -> {
                val state = result.table
                if (!reply.committed || state.tableId != request.tableId) unavailable()
                val occupancyLabel = when (state.occupancy) {
                    LocalTableOccupancyStateV1.AVAILABLE -> text("Available", "متاحة")
                    LocalTableOccupancyStateV1.SEATED -> text("Seated", "مشغولة")
                    LocalTableOccupancyStateV1.DIRTY_CLEANING -> text("Needs cleaning", "تحتاج تنظيف")
                }
                record = LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.FLOOR_TABLE_STATE, state.tableId, state.revision),
                    title = text("Floor table state", "حالة طاولة القاعة"),
                    status = text(
                        "${occupancyLabel.english} · ${state.checks.size} check(s)",
                        "${occupancyLabel.arabic} · ${state.checks.size} فواتير",
                    ),
                    values = listOf(
                        recordValue(fieldLabel(LocalField.TABLE_ID), literal("\u2066${state.tableId.value}\u2069")),
                        recordValue(fieldLabel(LocalField.EXPECTED_REVISION), literal(state.revision.value.toString())),
                        recordValue(fieldLabel(LocalField.GUEST_COUNT), literal(state.guestCount.toString())),
                        recordValue(text("Active checks", "الفواتير النشطة"), literal(state.checks.joinToString(", ") { "\u2066${it.orderId.value}\u2069" })),
                    ),
                    selectable = false,
                )
                val shortTableId = "\u2066${state.tableId.value.take(8)}\u2069"
                when (request) {
                    is LocalFloorTableOpsRequestV1.SeatGuests -> text(
                        "Seated ${state.guestCount} guest(s) on table $shortTableId.",
                        "تم تسكين ${state.guestCount} ضيف على الطاولة $shortTableId.",
                    )
                    is LocalFloorTableOpsRequestV1.AssignSeat -> text(
                        "Assigned portion to seat #${request.seatNumber} (${request.guestLabel}).",
                        "تم تعيين الحصة للمقعد #${request.seatNumber} (${request.guestLabel}).",
                    )
                    is LocalFloorTableOpsRequestV1.SetPaymentLock -> {
                        val lockLabel = if (request.locked) text("locked", "مقفلة") else text("unlocked", "مفتوحة")
                        val shortOrderId = "\u2066${request.orderId.value.take(8)}\u2069"
                        text(
                            "Updated payment lock (${lockLabel.english}) on check $shortOrderId.",
                            "تم تحديث حالة قفل الدفع (${lockLabel.arabic}) للفاتورة $shortOrderId.",
                        )
                    }
                    is LocalFloorTableOpsRequestV1.SplitCheck -> {
                        val srcId = "\u2066${request.sourceOrderId.value.take(8)}\u2069"
                        val dstId = "\u2066${request.targetOrderId.value.take(8)}\u2069"
                        text(
                            "Split check $srcId into payable check $dstId. Open either check to continue or collect payment.",
                            "تم تقسيم الفاتورة $srcId إلى الفاتورة القابلة للدفع $dstId. افتح أيًا منهما للمتابعة أو التحصيل.",
                        )
                    }
                    is LocalFloorTableOpsRequestV1.MergeChecks -> {
                        val srcId = "\u2066${request.sourceOrderId.value.take(8)}\u2069"
                        val dstId = "\u2066${request.targetOrderId.value.take(8)}\u2069"
                        text(
                            "Merged check $srcId into payable check $dstId.",
                            "تم دمج الفاتورة $srcId في الفاتورة القابلة للدفع $dstId.",
                        )
                    }
                    is LocalFloorTableOpsRequestV1.ReleaseTable -> text(
                        "Released table $shortTableId (${occupancyLabel.english}).",
                        "تم تحرير الطاولة $shortTableId (${occupancyLabel.arabic}).",
                    )
                }
            }
            is LocalFloorTableOpsResultV1.Refused -> {
                if (reply.committed) unavailable()
                when (result.reason) {
                    LocalFloorTableOpsRefusalV1.TABLE_ALREADY_SEATED -> text("Table is already seated.", "الطاولة مشغولة بالفعل.")
                    LocalFloorTableOpsRefusalV1.NOT_FOUND -> text("Floor table state not found.", "لم يُعثر على حالة الطاولة.")
                    LocalFloorTableOpsRefusalV1.STALE_REVISION -> text("Table state revision changed; reload before retrying.", "تغيرت مراجعة حالة الطاولة؛ أعد التحميل قبل المحاولة.")
                    LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND -> text("Referenced payable check was not found on this table.", "لم يُعثر على الفاتورة المرجعية على هذه الطاولة.")
                    LocalFloorTableOpsRefusalV1.TARGET_CHECK_ALREADY_EXISTS -> text("Target check ID already exists.", "معرف الفاتورة الوجهة موجود بالفعل.")
                    LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED -> text("Check is payment-locked and cannot be split, merged, or released.", "الفاتورة مقفلة للدفع ولا يمكن تقسيمها أو دمجها أو تحريرها.")
                    LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND -> text("One or more selected portions were not found on the source check.", "لم يُعثر على حصة واحدة أو أكثر في الفاتورة المصدر.")
                    LocalFloorTableOpsRefusalV1.CANNOT_LEAVE_EMPTY_SOURCE -> text("Split must leave at least one portion on the source check.", "يجب أن يبقي التقسيم حصة واحدة على الأقل في الفاتورة المصدر.")
                    LocalFloorTableOpsRefusalV1.INCOMPATIBLE_CHECKS -> text("Checks are incompatible for merge.", "الفاتورتان غير متوافقتين للدمج.")
                    LocalFloorTableOpsRefusalV1.ACTIVE_CHECKS_REMAINING -> text("Active checks remain on this table.", "ما زالت هناك فواتير نشطة على هذه الطاولة.")
                    LocalFloorTableOpsRefusalV1.CHANNEL_NOT_DINE_IN -> text("Only DINE_IN checks can be seated, split, or merged on a floor table.", "فواتير الصالة فقط يمكن تسكينها أو تقسيمها أو دمجها على الطاولة.")
                    LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED -> text("Check is already seated on an active table.", "الفاتورة مسجلة بالفعل على طاولة نشطة.")
                }
            }
        }
    } catch (_: Exception) {
        record = null
        text(
            "The master recorded a ${if (reply.committed) "committed" else "rejected"} floor-table operation, but its details cannot be displayed.",
            "سجل الجهاز الرئيسي عملية طاولة ${if (reply.committed) "مثبتة" else "مرفوضة"}، لكن لا يمكن عرض تفاصيلها.",
        )
    }
    return LocalOperationResult.Recorded(reply.operationId, decision, message, record, reply.replayed)
}
