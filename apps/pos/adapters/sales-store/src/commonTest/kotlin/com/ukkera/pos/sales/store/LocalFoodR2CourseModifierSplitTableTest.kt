@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.sales.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlin.test.*

/**
 * #859 Restaurant Food/KDS/Table R2 unit tests:
 * 1. Course Hold/Fire additive wire compatibility & selective Send(portionIds).
 * 2. Multi-serving commercial line split anchor invariant & unchanged total money.
 * 3. TransferTable unified on `sales.food.table.binding` with CAS revision checks.
 * 4. Referential validation in `LocalKitchenRoutingAndRemake`.
 */
class LocalFoodR2CourseModifierSplitTableTest {
    private fun id(suffix: String): DomainId =
        DomainId("019ad62c-b200-7000-8000-${suffix.padStart(12, '0')}")

    private val scope = BranchScope(id("1"), id("2"), id("3"))
    private val actorId = id("10")
    private val sessionId = id("11")
    private val unitEach = id("20")
    private val itemId = id("30")
    private val recipeId = id("31")
    private val choiceId = id("32")
    private val modifierA = id("33")
    private val modifierB = id("34")
    private val orderId = id("40")
    private val otherOrderId = id("41")
    private val floorMain = id("50")
    private val floorPatio = id("51")
    private val tableA = id("60")
    private val tableB = id("61")
    private val stationGrill = id("70")
    private val stationBar = id("71")
    private val stationMissing = id("72")
    private val at = UtcInstant.parseCanonical("2026-12-26T12:00:00Z")

    private fun qty(count: Long = 1L): Quantity = Quantity(unitEach, count, 0)

    private fun selection(
        portionId: DomainId,
        lineId: DomainId? = null,
        course: Int? = null,
        held: Boolean = false,
        modifiers: List<DomainId> = listOf(modifierA),
        itemNote: String = "",
        seatNote: String = "",
    ): LocalFoodPortionSelectionV1 = LocalFoodPortionSelectionV1(
        portionId = portionId,
        itemId = itemId,
        recipeId = recipeId,
        expectedRecipeRevision = Revision(1),
        choiceId = choiceId,
        modifierIds = modifiers,
        quantity = qty(1),
        itemNote = itemNote,
        lineId = lineId,
        seatNote = seatNote,
        course = course,
        held = held,
    )

    // ── 1. Course Hold/Fire Additive JSON Compatibility & Selective Send ──

    @Test
    fun courseHoldFireDefaultFieldsAreOmittedFromWireAndRoundTripIdentically() {
        val p1 = id("101")
        val legacySelection = selection(p1, course = null, held = false)
        val selectionJson = localSalesJson.encodeToString(LocalFoodPortionSelectionV1.serializer(), legacySelection)
        val selectionObj = localSalesJson.parseToJsonElement(selectionJson).jsonObject
        assertFalse("course" in selectionObj, "null course must be omitted from wire JSON")
        assertFalse("held" in selectionObj, "false held must be omitted from wire JSON")
        assertEquals(legacySelection, localSalesJson.decodeFromString(LocalFoodPortionSelectionV1.serializer(), selectionJson))

        val legacyDelivery = FoodDeliveryV1(
            orderId = orderId,
            portionId = p1,
            taskId = id("102"),
            stationId = stationGrill,
            portionRevision = Revision(2),
            mode = FoodStationDeliveryMode.DISPLAY,
            instruction = "PREPARE",
            description = "Ribeye Steak",
            quantity = qty(1),
            itemNote = "Medium rare",
            serviceReference = "T-04",
        )
        val deliveryJson = localSalesJson.encodeToString(FoodDeliveryV1.serializer(), legacyDelivery)
        val deliveryObj = localSalesJson.parseToJsonElement(deliveryJson).jsonObject
        assertFalse("course" in deliveryObj, "null course must be omitted from FoodDeliveryV1")
        assertFalse("held" in deliveryObj, "false held must be omitted from FoodDeliveryV1")
        assertEquals(legacyDelivery, localSalesJson.decodeFromString(FoodDeliveryV1.serializer(), deliveryJson))

        val legacyPortionView = LocalFoodPortionViewV1(
            portionId = p1,
            description = "Ribeye Steak",
            quantity = qty(1),
            modifierIds = listOf(modifierA),
            itemNote = "",
            preparation = FoodPreparationState(p1, Revision(0), FoodPreparationStatus.NOT_SENT),
        )
        val portionViewJson = localSalesJson.encodeToString(LocalFoodPortionViewV1.serializer(), legacyPortionView)
        val portionViewObj = localSalesJson.parseToJsonElement(portionViewJson).jsonObject
        assertFalse("course" in portionViewObj)
        assertFalse("held" in portionViewObj)

        val legacyTaskView = LocalFoodStationTaskViewV1(
            orderId = orderId,
            orderRevision = Revision(2),
            portionId = p1,
            portionRevision = Revision(2),
            taskId = id("103"),
            stationId = stationGrill,
            description = "Ribeye Steak",
            quantity = qty(1),
            itemNote = "",
            serviceReference = "T-04",
            taskStatus = FoodStationStatus.QUEUED,
            preparationStatus = FoodPreparationStatus.QUEUED,
            deliveryMode = FoodStationDeliveryMode.DISPLAY,
        )
        val taskViewJson = localSalesJson.encodeToString(LocalFoodStationTaskViewV1.serializer(), legacyTaskView)
        assertFalse("course" in localSalesJson.parseToJsonElement(taskViewJson).jsonObject)
    }

    @Test
    fun courseHoldFireRoundTripsAndSelectiveSendFiresCourseOneWhileKeepingCourseTwoHeld() {
        val c1a = id("111")
        val c1b = id("112")
        val c2Held = id("113")
        val create = LocalFoodRequestV1.Create(
            orderId = orderId,
            activity = LocalSalesActivity.RESTAURANT,
            service = LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 04", "Window"),
            expectedCatalogRevision = Revision(5),
            portions = listOf(
                selection(c1a, course = 1, held = false, seatNote = "Seat 1"),
                selection(c1b, course = 1, held = false, seatNote = "Seat 2"),
                selection(c2Held, course = 2, held = true, modifiers = listOf(modifierA, modifierB), seatNote = "Seat 1"),
            ),
        )
        val encodedCreate = LocalFoodCodecV1.encode(create)
        val decodedCreate = assertIs<LocalFoodRequestV1.Create>(LocalFoodCodecV1.decode(encodedCreate))
        assertEquals(create, decodedCreate)
        assertEquals(1, decodedCreate.portions[0].course)
        assertFalse(decodedCreate.portions[0].held)
        assertEquals(2, decodedCreate.portions[2].course)
        assertTrue(decodedCreate.portions[2].held)

        // Fire Course 1 only using existing Send(orderId, expectedOrderRevision, portionIds):
        val course1Portions = decodedCreate.portions.filter { it.course == 1 }.map { it.portionId }
        assertEquals(listOf(c1a, c1b), course1Portions)
        assertFalse(c2Held in course1Portions)

        val fireCourse1 = LocalFoodRequestV1.Send(orderId, Revision(1), course1Portions)
        val decodedSend = assertIs<LocalFoodRequestV1.Send>(LocalFoodCodecV1.decode(LocalFoodCodecV1.encode(fireCourse1)))
        assertEquals(fireCourse1, decodedSend)

        // Delivery job preserves course when set:
        val course1Delivery = FoodDeliveryV1(
            orderId = orderId,
            portionId = c1a,
            taskId = id("114"),
            stationId = stationGrill,
            portionRevision = Revision(2),
            mode = FoodStationDeliveryMode.DISPLAY,
            instruction = "PREPARE",
            description = "Caesar Salad",
            quantity = qty(1),
            itemNote = "",
            serviceReference = "Table 04",
            course = 1,
            held = false,
        )
        val encodedDelivery = localSalesJson.encodeToString(FoodDeliveryV1.serializer(), course1Delivery)
        assertEquals(course1Delivery, localSalesJson.decodeFromString(FoodDeliveryV1.serializer(), encodedDelivery))

        // Out-of-range courses fail closed:
        for (badCourse in listOf(-1, 0, 9)) {
            assertFailsWith<IllegalArgumentException> { selection(id("115"), course = badCourse) }
        }

        // Grouping rejects mixing incompatible course or held flags on the same commercial line:
        assertFailsWith<IllegalArgumentException> {
            LocalFoodSelectionGroups.group(listOf(
                selection(c1a, lineId = c1a, course = 1, held = false),
                selection(c1b, lineId = c1a, course = 2, held = false),
            ))
        }
        assertFailsWith<IllegalArgumentException> {
            LocalFoodSelectionGroups.group(listOf(
                selection(c1a, lineId = c1a, course = 1, held = false),
                selection(c1b, lineId = c1a, course = 1, held = true),
            ))
        }
    }

    // ── 2. Multi-Serving Commercial Line Split ──

    @Test
    fun multiServingCommercialLineSplitPreservesAnchorInvariantAndExactTotals() {
        val p1 = id("201")
        val p2 = id("202")
        val p3 = id("203")
        val grouped = listOf(
            selection(p1, lineId = p1, course = 2, held = false),
            selection(p2, lineId = p1, course = 2, held = false),
            selection(p3, lineId = p1, course = 2, held = false),
        )
        val initialGroups = LocalFoodSelectionGroups.group(grouped)
        assertEquals(1, initialGroups.size)
        assertEquals(p1, initialGroups.single().lineId)

        // Split off [p2, p3] from anchor p1 -> remaining [p1] (single) and split-off [p2, p3] anchored at p2:
        val splitNonAnchor = LocalFoodSelectionGroups.splitLine(grouped, sourceLineId = p1, splitPortionIds = listOf(p2, p3))
        val groupsAfterNonAnchor = LocalFoodSelectionGroups.group(splitNonAnchor)
        assertEquals(2, groupsAfterNonAnchor.size)
        for (g in groupsAfterNonAnchor) {
            assertTrue(g.portions.any { it.portionId == g.lineId }, "Anchor invariant must hold on every resulting line")
        }
        val remainingOne = splitNonAnchor.single { it.portionId == p1 }
        assertNull(remainingOne.lineId)
        assertEquals(p1, remainingOne.commercialLineId)
        assertEquals(p2, splitNonAnchor.single { it.portionId == p2 }.commercialLineId)
        assertEquals(p2, splitNonAnchor.single { it.portionId == p3 }.commercialLineId)

        // Split off the original anchor [p1] -> remaining [p2, p3] re-anchored at p2, split-off [p1] at p1:
        val splitAnchor = LocalFoodSelectionGroups.splitLine(grouped, sourceLineId = p1, splitPortionIds = listOf(p1))
        val groupsAfterAnchor = LocalFoodSelectionGroups.group(splitAnchor)
        assertEquals(2, groupsAfterAnchor.size)
        for (g in groupsAfterAnchor) {
            assertTrue(g.portions.any { it.portionId == g.lineId })
        }
        assertEquals(p1, splitAnchor.single { it.portionId == p1 }.commercialLineId)
        assertEquals(p2, splitAnchor.single { it.portionId == p2 }.commercialLineId)
        assertEquals(p2, splitAnchor.single { it.portionId == p3 }.commercialLineId)

        // Invalid split attempts fail closed:
        assertFailsWith<IllegalArgumentException> {
            LocalFoodSelectionGroups.splitLine(grouped, sourceLineId = p1, splitPortionIds = listOf(p1, p2, p3))
        }
        assertFailsWith<IllegalArgumentException> {
            LocalFoodSelectionGroups.splitLine(listOf(selection(p1)), sourceLineId = p1, splitPortionIds = listOf(p1))
        }
        assertFailsWith<IllegalArgumentException> {
            LocalFoodSelectionGroups.splitLine(grouped, sourceLineId = p1, splitPortionIds = listOf(id("299")))
        }

        // Verify PricingSnapshot re-anchoring preserves exact commercial money totals without repricing:
        val tax = TaxSnapshot(id("210"), Revision(1), "VAT14", PercentageRate.parse("14"))
        val price = UnitPrice.parse(Currency.EGP, "133.33")
        val originalQuote = OperationalPricingEngine.calculate(
            PricingRequest(
                snapshotId = id("211"),
                revision = Revision(0),
                currency = Currency.EGP,
                lines = listOf(p1, p2, p3).map { pid ->
                    ResolvedPriceLine(
                        lineId = p1,
                        portionId = pid,
                        priceRevision = Revision(1),
                        quantity = qty(1),
                        unitPrice = price,
                        inclusion = TaxInclusion.EXCLUSIVE,
                        tax = tax,
                    )
                },
            ),
        )
        val lineIdByPortion = splitNonAnchor.associate { it.portionId to it.commercialLineId }
        val reanchored = StoredPricingSnapshotCodec.reanchorCommercialLines(originalQuote, lineIdByPortion)
        val roundTripped = StoredPricingSnapshotCodec.decode(StoredPricingSnapshotCodec.encode(reanchored))

        assertEquals(originalQuote.payable, roundTripped.payable)
        assertEquals(originalQuote.beforeDiscountPayable, roundTripped.beforeDiscountPayable)
        assertEquals(originalQuote.exactPayable, roundTripped.exactPayable)
        assertEquals(originalQuote.exactBeforeDiscountPayable, roundTripped.exactBeforeDiscountPayable)
        assertEquals(originalQuote.components.map { it.posted }, roundTripped.components.map { it.posted })
        assertEquals(p1, roundTripped.lines.single { it.portionId == p1 }.lineId)
        assertEquals(p2, roundTripped.lines.single { it.portionId == p2 }.lineId)
        assertEquals(p2, roundTripped.lines.single { it.portionId == p3 }.lineId)
        assertTrue(roundTripped.components.filter { it.portionId == p2 || it.portionId == p3 }.all { it.lineId == p2 })

        // Verify SplitCommercialLine wire codec round-trips cleanly:
        val splitReq = LocalFoodStockRequestV2.SplitCommercialLine(
            orderId = orderId,
            expectedOrderRevision = Revision(3),
            sourceLineId = p1,
            splitPortionIds = listOf(p2, p3),
        )
        assertEquals(splitReq, LocalFoodStockCodecV2.decode(LocalFoodStockCodecV2.encode(splitReq)))
    }

    // ── 3. TransferTable Unified on sales.food.table.binding with CAS Revision Checks ──

    @Test
    fun transferTableUsesSalesFoodTableBindingCasAndPreventsSplitBrainSeating() = runTest {
        // Preserve all 13 canonical frozen rejection codes:
        assertEquals(13, LocalFoodTableAssignmentProfileV1.REJECTION_CODES.size)
        assertTrue("food.table.assignment.stale" in LocalFoodTableAssignmentProfileV1.REJECTION_CODES)

        val auxOp = OperationId(id("300").value)
        val p1 = id("301")
        val orderEnv = FoodEnvelopeV1(
            scope = scope,
            kind = LocalFoodProfileV1.ORDER,
            id = orderId,
            revision = Revision(4),
            operationId = auxOp,
            body = FoodBodyV1.Order(
                creatorId = actorId,
                ownerId = actorId,
                activity = LocalSalesActivity.RESTAURANT,
                service = LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table A"),
                portionIds = listOf(p1),
                batchIds = listOf(id("302")),
                originalQuotedTotal = Money(Currency.EGP, 15_000),
            ),
        )
        val ownerEnv = FoodEnvelopeV1(
            scope = scope,
            kind = LocalFoodProfileV1.OWNER_INDEX,
            id = actorId,
            revision = Revision(1),
            operationId = auxOp,
            body = FoodBodyV1.OwnerIndex(listOf(orderId)),
        )
        fun foodSrc(env: FoodEnvelopeV1): FoodTableAssignmentFoodSourceV1 {
            val schema = LocalFoodProfileV1.schema(env.kind)
            return FoodTableAssignmentFoodSourceV1(
                env.kind, env.id, env.revision, schema,
                foodTableAssignmentDigest(foodStoredEnvelopeBytes(env, schema)),
                env.operationId, actorId,
            )
        }
        val orderCut = FoodTableAssignmentOrderCutV1(orderEnv, ownerEnv, foodSrc(orderEnv), foodSrc(ownerEnv))
        val directory = LocalFoodTableAssignmentDirectoryV1(listOf(
            LocalFoodTableDefinitionSourceV1(LocalFoodTableDefinitionKindV1.FLOOR, floorMain, Revision(2), auxOp, actorId, PayloadDigest("0".repeat(64)), true, null),
            LocalFoodTableDefinitionSourceV1(LocalFoodTableDefinitionKindV1.FLOOR, floorPatio, Revision(3), auxOp, actorId, PayloadDigest("0".repeat(64)), true, null),
            LocalFoodTableDefinitionSourceV1(LocalFoodTableDefinitionKindV1.TABLE, tableA, Revision(5), auxOp, actorId, PayloadDigest("0".repeat(64)), true, floorMain),
            LocalFoodTableDefinitionSourceV1(LocalFoodTableDefinitionKindV1.TABLE, tableB, Revision(6), auxOp, actorId, PayloadDigest("0".repeat(64)), true, floorPatio),
        ))

        // First assignment onto Table A (binding revision 1):
        val firstReq = LocalFoodTableAssignmentRequestV1(
            orderId = orderId,
            expectedOrderRevision = Revision(4),
            floorId = floorMain,
            expectedFloorRevision = Revision(2),
            tableId = tableA,
            expectedTableRevision = Revision(5),
            expectedAssignmentRevision = null,
        )
        val op1 = OperationId(id("303").value)
        val id1 = FoodTableAssignmentIdentityV1(
            scope, actorId, op1,
            semanticDigest(scope, actorId, LocalFoodTableAssignmentProfileV1.COMMAND, LocalFoodTableAssignmentCodecV1.encode(firstReq)),
        )
        val auth = FoodTableAssignmentAuthorizationV1(actorId, sessionId, SessionGeneration(1), Revision(1))
        val firstOutcome = assertIs<ProposedOutcome.Apply>(
            foodTableAssignmentProduction(id1, firstReq, orderCut, null, directory).propose(at, auth),
        )
        val firstResult = LocalFoodTableAssignmentCodecV1.decodeResult(firstOutcome.result)
        val bindingAtTableA = assertNotNull(firstResult.assignment)
        assertEquals(Revision(1), bindingAtTableA.revision)
        assertEquals(tableA, bindingAtTableA.tableId)

        val bindingChange = firstOutcome.changes.single { it.key.kind == LocalFoodTableAssignmentProfileV1.BINDING }
        val bindingRow = StoredAggregate(
            key = bindingChange.key,
            revision = Revision(1),
            schema = bindingChange.schema,
            payload = bindingChange.payload,
            digest = foodTableAssignmentDigest(bindingChange.payload),
        )
        val beforeCut = FoodTableAssignmentBindingCutV1(
            row = bindingRow,
            value = foodTableAssignmentRecord(scope, bindingRow),
            recoveryResources = emptySet(),
        )

        // Same-table transfer is rejected before emitting any command:
        assertFailsWith<IllegalArgumentException> {
            LocalFoodTableTransferV1.buildTransferRequest(
                orderId = orderId,
                expectedOrderRevision = Revision(4),
                fromBinding = bindingAtTableA,
                targetFloorId = floorMain,
                expectedTargetFloorRevision = Revision(2),
                targetTableId = tableA,
                expectedTargetTableRevision = Revision(5),
            )
        }

        // Unified transfer from Table A -> Table B builds canonical sales.food.table.binding CAS request:
        val op2 = OperationId(id("304").value)
        val transferCmd = LocalFoodTableTransferV1.transferCommand(
            operationId = op2,
            orderId = orderId,
            expectedOrderRevision = Revision(4),
            fromBinding = bindingAtTableA,
            targetFloorId = floorPatio,
            expectedTargetFloorRevision = Revision(3),
            targetTableId = tableB,
            expectedTargetTableRevision = Revision(6),
        )
        assertEquals(LocalFoodTableAssignmentProfileV1.COMMAND, transferCmd.command)
        val transferReq = LocalFoodTableAssignmentCodecV1.decode(transferCmd.payload)
        assertEquals(Revision(1), transferReq.expectedAssignmentRevision)
        assertEquals(tableB, transferReq.tableId)

        val id2 = FoodTableAssignmentIdentityV1(scope, actorId, op2, semanticDigest(scope, actorId, transferCmd.command, transferCmd.payload))
        val transferOutcome = assertIs<ProposedOutcome.Apply>(
            foodTableAssignmentProduction(id2, transferReq, orderCut, beforeCut, directory).propose(at, auth),
        )
        val transferResult = LocalFoodTableAssignmentCodecV1.decodeResult(transferOutcome.result)
        assertEquals(LocalFoodTableAssignmentProfileV1.SAVED, transferResult.code)
        assertEquals(Revision(2), transferResult.assignment?.revision)
        assertEquals(tableB, transferResult.assignment?.tableId)
        assertEquals(floorPatio, transferResult.assignment?.floorId)
        assertEquals(
            Revision(1),
            transferOutcome.changes.single { it.key.kind == LocalFoodTableAssignmentProfileV1.BINDING }.expectedRevision,
        )

        // Stale CAS revision (null or wrong revision) refuses deterministically with food.table.assignment.stale:
        for (staleRev in listOf<Revision?>(null, Revision(2))) {
            val staleReq = transferReq.copy(expectedAssignmentRevision = staleRev)
            val opStale = OperationId(id(if (staleRev == null) "305" else "306").value)
            val idStale = FoodTableAssignmentIdentityV1(
                scope, actorId, opStale,
                semanticDigest(scope, actorId, LocalFoodTableAssignmentProfileV1.COMMAND, LocalFoodTableAssignmentCodecV1.encode(staleReq)),
            )
            val staleOutcome = assertIs<ProposedOutcome.Reject>(
                foodTableAssignmentProduction(idStale, staleReq, orderCut, beforeCut, directory).propose(at, auth),
            )
            assertEquals("food.table.assignment.stale", staleOutcome.code)
            assertEquals("food.table.assignment.stale", LocalFoodTableAssignmentCodecV1.decodeResult(staleOutcome.result).code)
        }

        // Floor SeatGuests refuses split-brain seating onto Table A when sales.food.table.binding already points to Table B:
        val orderBytes = foodStoredEnvelopeBytes(orderEnv, LocalFoodProfileV1.schema(LocalFoodProfileV1.ORDER))
        val orderBefore = FloorFoodBefore(
            key = LocalFoodProfileV1.key(LocalFoodProfileV1.ORDER, orderId),
            revision = orderEnv.revision,
            schema = LocalFoodProfileV1.schema(LocalFoodProfileV1.ORDER),
            digest = foodTableAssignmentDigest(orderBytes),
            envelope = orderEnv,
        )
        val splitBrainAccess = object : FloorTableOpsAccess {
            override val scope: BranchScope = this@LocalFoodR2CourseModifierSplitTableTest.scope
            override suspend fun readTable(tableId: DomainId): FloorTableBefore? = null
            override suspend fun findActiveTableHoldingCheck(orderId: DomainId): DomainId? = null
            override suspend fun readAuthoritativeTableBinding(orderId: DomainId): DomainId? =
                if (orderId == this@LocalFoodR2CourseModifierSplitTableTest.orderId) tableB else null
            override suspend fun readFood(kind: String, id: DomainId): FloorFoodBefore? =
                if (kind == LocalFoodProfileV1.ORDER && id == orderId) orderBefore else null
            override suspend fun readClaim(claim: ClaimKey): DomainId? = null
        }
        val seatPlan = planFloorTableOps(
            access = splitBrainAccess,
            actorId = actorId,
            operationId = OperationId(id("307").value),
            request = LocalFloorTableOpsRequestV1.SeatGuests(
                tableId = tableA,
                expectedRevision = null,
                floorId = floorMain,
                orderId = orderId,
                currency = Currency.EGP,
                channel = LocalSalesChannel.DINE_IN,
                guestCount = 2,
                portionIds = listOf(p1),
            ),
            recordedAt = at,
        )
        assertEquals(FloorTableOpsPlan.Reject(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED), seatPlan)
    }

    // ── 4. Referential Validation in LocalKitchenRoutingAndRemake ──

    @Test
    fun kitchenRoutingAndRemakeEnforcesReferentialValidationAndForbidsCustomerDoubleCharge() {
        val pActive = id("401")
        val pWaste = id("402")
        val pReplacement = id("403")
        val pServed = id("404")
        val openOrder = FoodBodyV1.Order(
            creatorId = actorId,
            ownerId = actorId,
            activity = LocalSalesActivity.RESTAURANT,
            service = LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 08"),
            portionIds = listOf(pActive, pWaste, pReplacement, pServed),
            batchIds = listOf(id("405")),
            originalQuotedTotal = Money(Currency.EGP, 25_000),
        )
        val closedOrder = openOrder.copy(
            financialCollectionId = id("406"),
            closedByOperationId = OperationId(id("407").value),
        )
        val activePortion = FoodBodyV1.QuotedPortion(
            orderId = orderId,
            selection = selection(pActive, course = 1),
            priceBatchId = id("405"),
            quotationId = id("408"),
            preparation = FoodPreparationState(pActive, Revision(0), FoodPreparationStatus.NOT_SENT),
        )
        val foreignPortion = activePortion.copy(orderId = otherOrderId)
        val servedPortion = FoodBodyV1.QuotedPortion(
            orderId = orderId,
            selection = selection(pServed, course = 1),
            priceBatchId = id("405"),
            quotationId = id("409"),
            preparation = FoodPreparationState(
                portionId = pServed,
                revision = Revision(3),
                status = FoodPreparationStatus.READY,
                fulfillment = FoodFulfillmentStatus.SERVED,
                tasks = listOf(
                    FoodStationTask(
                        taskId = id("410"),
                        stationId = stationGrill,
                        deliveryMode = FoodStationDeliveryMode.DISPLAY,
                        status = FoodStationStatus.READY,
                        startedAt = at,
                        readyAt = at,
                    ),
                ),
                reservationId = id("411"),
                issueId = id("412"),
                issueRevision = Revision(2),
                sentAt = at,
                servedAt = at,
            ),
        )
        val wastePortion = FoodBodyV1.QuotedPortion(
            orderId = orderId,
            selection = selection(pWaste, course = 2),
            priceBatchId = id("405"),
            quotationId = id("413"),
            preparation = FoodPreparationState(
                portionId = pWaste,
                revision = Revision(3),
                status = FoodPreparationStatus.WASTE_AFTER_START,
                fulfillment = FoodFulfillmentStatus.NOT_HANDED_OVER,
                tasks = listOf(
                    FoodStationTask(
                        taskId = id("414"),
                        stationId = stationGrill,
                        deliveryMode = FoodStationDeliveryMode.DISPLAY,
                        status = FoodStationStatus.CANCELLED,
                        startedAt = at,
                    ),
                ),
                reservationId = id("415"),
                issueId = id("416"),
                issueRevision = Revision(3),
                sentAt = at,
                cancellationReasonId = id("417"),
                cancellationRequestedAt = at,
            ),
        )
        val replacementPortion = FoodBodyV1.QuotedPortion(
            orderId = orderId,
            selection = selection(pReplacement, course = 2),
            priceBatchId = id("405"),
            quotationId = id("418"),
            preparation = FoodPreparationState(pReplacement, Revision(0), FoodPreparationStatus.NOT_SENT),
        )

        fun assertRefused(outcome: ProposedOutcome, expected: LocalKitchenRoutingRefusalV1) {
            val rejected = assertIs<ProposedOutcome.Reject>(outcome)
            val decoded = assertIs<LocalKitchenRoutingResultV1.Refused>(LocalKitchenRoutingCodec.decodeResult(rejected.result))
            assertEquals(expected, decoded.reason)
        }

        val enqueueReq = LocalKitchenRoutingRequestV1.EnqueueRoute(
            recordId = id("420"),
            orderId = orderId,
            portionId = pActive,
            stationId = stationGrill,
            sendOperationId = OperationId(id("421").value),
            deliveryMode = FoodStationDeliveryMode.DISPLAY,
            incrementalSequence = 1L,
        )

        // EnqueueRoute accepts valid open order + owned active portion + configured station:
        val enqueueOk = assertIs<ProposedOutcome.Apply>(
            proposeKitchenRouting(
                scope = scope,
                actorId = actorId,
                request = enqueueReq,
                current = null,
                existingRemakeOwner = null,
                recordedAt = at,
                referential = KitchenRoutingReferentialContext(
                    order = openOrder,
                    portion = activePortion,
                    stationConfiguredOrIndexed = true,
                ),
            ),
        )
        val recordedRoute = assertIs<LocalKitchenRoutingResultV1.Recorded>(LocalKitchenRoutingCodec.decodeResult(enqueueOk.result)).record
        assertEquals(LocalKitchenRoutingAckStateV1.QUEUED_FOR_STATION, recordedRoute.ackState)

        // EnqueueRoute rejects missing/closed order, missing/foreign portion, served portion, and unconfigured station:
        assertRefused(
            proposeKitchenRouting(scope, actorId, enqueueReq, null, null, at,
                referential = KitchenRoutingReferentialContext(order = null, portion = activePortion, stationConfiguredOrIndexed = true)),
            LocalKitchenRoutingRefusalV1.ORDER_NOT_FOUND,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, enqueueReq, null, null, at,
                referential = KitchenRoutingReferentialContext(order = closedOrder, portion = activePortion, stationConfiguredOrIndexed = true)),
            LocalKitchenRoutingRefusalV1.ORDER_NOT_FOUND,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, enqueueReq, null, null, at,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = null, stationConfiguredOrIndexed = true)),
            LocalKitchenRoutingRefusalV1.PORTION_NOT_FOUND,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, enqueueReq, null, null, at,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = foreignPortion, stationConfiguredOrIndexed = true)),
            LocalKitchenRoutingRefusalV1.PORTION_NOT_FOUND,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, enqueueReq.copy(portionId = pServed), null, null, at,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = servedPortion, stationConfiguredOrIndexed = true)),
            LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, enqueueReq.copy(stationId = stationMissing), null, null, at,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = activePortion, stationConfiguredOrIndexed = false)),
            LocalKitchenRoutingRefusalV1.STATION_NOT_FOUND,
        )

        // RecordWasteRemake refuses customer double-charging (chargeCustomer = true):
        val remakeReq = LocalKitchenRoutingRequestV1.RecordWasteRemake(
            recordId = id("430"),
            orderId = orderId,
            originalWastePortionId = pWaste,
            replacementPortionId = pReplacement,
            originalStartedAndDiscarded = true,
            chargeCustomer = false,
            wasteReason = "Dropped on pass",
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, remakeReq.copy(chargeCustomer = true), null, null, at,
                originalWastePortion = wastePortion,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = wastePortion, replacementPortion = replacementPortion)),
            LocalKitchenRoutingRefusalV1.CUSTOMER_DOUBLE_CHARGE_FORBIDDEN,
        )

        // RecordWasteRemake rejects missing order, missing portion, non-waste portion, ineligible replacement, and duplicate claims:
        assertRefused(
            proposeKitchenRouting(scope, actorId, remakeReq, null, null, at,
                originalWastePortion = wastePortion,
                referential = KitchenRoutingReferentialContext(order = closedOrder, portion = wastePortion, replacementPortion = replacementPortion)),
            LocalKitchenRoutingRefusalV1.ORDER_NOT_FOUND,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, remakeReq, null, null, at,
                originalWastePortion = null,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = null, replacementPortion = replacementPortion)),
            LocalKitchenRoutingRefusalV1.PORTION_NOT_FOUND,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, remakeReq.copy(originalWastePortionId = pActive), null, null, at,
                originalWastePortion = activePortion,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = activePortion, replacementPortion = replacementPortion)),
            LocalKitchenRoutingRefusalV1.WASTE_AFTER_START_REQUIRED,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, remakeReq, null, null, at,
                originalWastePortion = wastePortion,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = wastePortion, replacementPortion = wastePortion)),
            LocalKitchenRoutingRefusalV1.PORTION_INELIGIBLE,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, remakeReq, null, existingRemakeOwner = id("499"), recordedAt = at,
                originalWastePortion = wastePortion,
                referential = KitchenRoutingReferentialContext(order = openOrder, portion = wastePortion, replacementPortion = replacementPortion)),
            LocalKitchenRoutingRefusalV1.DUPLICATE_REMAKE_FOR_WASTE,
        )
        assertRefused(
            proposeKitchenRouting(scope, actorId, remakeReq, null, existingRemakeOwner = null, recordedAt = at,
                originalWastePortion = wastePortion,
                referential = KitchenRoutingReferentialContext(
                    order = openOrder,
                    portion = wastePortion,
                    replacementPortion = replacementPortion,
                    existingReplacementClaimOwner = id("498"),
                )),
            LocalKitchenRoutingRefusalV1.DUPLICATE_REMAKE_FOR_WASTE,
        )

        // Valid waste remake succeeds, preserves waste attribution, never charges customer, and acquires all 3 claims:
        val remakeOk = assertIs<ProposedOutcome.Apply>(
            proposeKitchenRouting(scope, actorId, remakeReq, null, null, at,
                originalWastePortion = wastePortion,
                referential = KitchenRoutingReferentialContext(
                    order = openOrder,
                    portion = wastePortion,
                    replacementPortion = replacementPortion,
                )),
        )
        val recordedRemake = assertIs<LocalKitchenRoutingResultV1.Recorded>(LocalKitchenRoutingCodec.decodeResult(remakeOk.result)).record
        assertEquals("WASTE_REMAKE", recordedRemake.kind)
        assertTrue(recordedRemake.consumedWastePreserved)
        assertFalse(recordedRemake.chargeCustomer)
        assertEquals(pReplacement, recordedRemake.replacementPortionId)
        assertEquals(
            setOf(
                LocalKitchenRoutingCodec.idClaim(remakeReq.recordId),
                LocalKitchenRoutingCodec.wasteRemakeClaim(pWaste),
                LocalKitchenRoutingCodec.replacementRemakeClaim(pReplacement),
            ),
            remakeOk.claims.filterIsInstance<ClaimChange.Acquire>().map { it.key }.toSet(),
        )
    }
}
