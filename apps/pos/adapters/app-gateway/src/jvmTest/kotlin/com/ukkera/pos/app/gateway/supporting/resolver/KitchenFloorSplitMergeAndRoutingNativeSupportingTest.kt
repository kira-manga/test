package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.FoodCollectionStatus
import com.ukkera.pos.sales.FoodPreparationStatus
import com.ukkera.pos.sales.FoodStationDeliveryMode
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock

/**
 * Native Room/SQLite integration verification for #29 (#167/#168/#169), #30 (#170/#171/#172/#173), and #431:
 * - #30: Durable kitchen routing ACK lifecycle (ENQUEUE_ROUTE -> DELIVERY_FAILED_RETRYABLE ->
 *   ACKNOWLEDGED_BY_STATION, duplicate ACK refusal) + consumed-waste remake linkage requiring
 *   WASTE_AFTER_START (refuses remake on unstarted cancel and refuses duplicate remake) while
 *   preserving consumed waste history.
 * - #29 / #431: Floor occupancy & guest/seat allocation (SEAT_GUESTS, ASSIGN_SEAT, double-seat refusal),
 *   atomic authoritative Split & Merge of real payable DINE_IN food orders alongside floor table projection
 *   (conserving original prices/taxes, mixed sent/unsent preparation & station locators, independent cash
 *   collection & FinalizePaid of both resulting checks, payment-lock race refusals in both orderings,
 *   cross-owner authorization enforcement, and refusal preservation without partial mutation).
 * - Cold-restart native history admission qualifies every committed + rejected command OPERATIONAL.
 */
class KitchenFloorSplitMergeAndRoutingNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(value: Long) = Money(Currency.EGP, value)
    private val time = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun progress(reply: LocalRetailPhysicalReply) = assertIs<LocalRetailPhysicalReply.Progress>(reply, "$reply").value

    private suspend fun stage(s: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
        val prepared = s.retailPhysical.prepare(request)
        val p = assertIs<LocalRetailPhysicalReply.Prepared>(prepared, "$request: $prepared").value
        return assertIs<LocalRetailPhysicalReply.Staged>(s.retailPhysical.stage(p)).value.operationId
    }

    private suspend fun execRoute(f: FoodRefundResolverNativeFixture, req: LocalKitchenRoutingRequestV1): LocalKitchenRoutingResultV1 =
        LocalKitchenRoutingCodec.decodeResult(applied(f.execute(LocalKitchenRoutingCodec.command(op(), req))).result)

    private suspend fun execRouteRaw(f: FoodRefundResolverNativeFixture, req: LocalKitchenRoutingRequestV1): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(f.execute(LocalKitchenRoutingCodec.command(op(), req)))

    private suspend fun readRoute(f: FoodRefundResolverNativeFixture, recordId: DomainId): LocalKitchenRoutingViewV1 =
        assertIs<LocalKitchenRoutingReadResultV1.Found>(
            LocalKitchenRoutingCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalKitchenRoutingCodec.read(recordId))).payload),
        ).record

    private suspend fun execFloor(f: FoodRefundResolverNativeFixture, req: LocalFloorTableOpsRequestV1): LocalFloorTableOpsResultV1 =
        LocalFloorTableOpsCodec.decodeResult(applied(f.execute(LocalFloorTableOpsCodec.command(op(), req))).result)

    private suspend fun execFloorRaw(f: FoodRefundResolverNativeFixture, req: LocalFloorTableOpsRequestV1): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(f.execute(LocalFloorTableOpsCodec.command(op(), req)))

    private suspend fun readFloor(f: FoodRefundResolverNativeFixture, tableId: DomainId): LocalFloorTableStateV1 =
        assertIs<LocalFloorTableOpsReadResultV1.Found>(
            LocalFloorTableOpsCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalFloorTableOpsCodec.read(tableId))).payload),
        ).table

    private suspend fun readOrder(f: FoodRefundResolverNativeFixture, orderId: DomainId): LocalFoodOrderDetailV1 =
        LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail
            ?: error("Expected food order $orderId")

    private suspend fun readCollection(f: FoodRefundResolverNativeFixture, collectionId: DomainId): LocalFoodCollectionViewV1 =
        assertIs<LocalFoodFinancialReadResultV1.Collection>(
            LocalFoodFinancialReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodFinancialReadCodecV1.read(LocalFoodFinancialQueryV1.Collection(collectionId)))).payload),
        ).value

    private data class DineInMenuSetup(
        val each: DomainId,
        val ingredient: DomainId,
        val output: DomainId,
        val warehouse: DomainId,
        val recipeId: DomainId,
        val choice: DomainId,
        val station: DomainId,
        val drawer: DomainId,
        val cash: DomainId,
        val catalogRevision: Revision,
    )

    private suspend fun prepareDineInMenu(f: FoodRefundResolverNativeFixture, station: DomainId): DineInMenuSetup {
        val each = id(); val ingredient = id(); val output = id()
        val warehouse = id(); val recipeId = id(); val choice = id()
        val drawer = id(); val cash = id()
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        suspend fun publish(p: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
            val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(p)).value
            val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
            return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                f.publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()),
            ).value
        }
        suspend fun config(body: LocalConfigurationRequestV1) =
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(body))))

        for (sku in listOf(ingredient, output)) {
            val food = sku == output
            val definition = LocalPublishedSkuV1(
                company, id(), sku, id(), Revision(1), Revision(1),
                LocalNamesV1(if (food) "Synthetic dine-in grill plate" else "Synthetic grill ingredient", "صنف صالة اختباري"),
                if (food) "DINEIN-GRILL" else "DINEIN-ING", emptyList(), each, 0, LocalTrackingV1.QUANTITY,
                if (food) LocalFulfillmentV1.MADE_TO_ORDER else LocalFulfillmentV1.RETAIL,
                false, !food, food, true, emptyList(),
                if (food) listOf(
                    LocalPriceV1(
                        id(), Revision(1), "DINE_IN", 0,
                        Quantity(each, 1, 0), effectiveFrom = time, unitPrice = UnitPrice.parse(Currency.EGP, "100"),
                        inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                    ),
                ) else emptyList(),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signed = publish(
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    definition.publicationId, sku, LocalConfigurationCodec.canonicalPublication(definition),
                ),
            ).readNativeCompanySku()
            config(LocalConfigurationRequestV1.InstallCompanySku(signed))
        }

        val activity = LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.RESTAURANT))
        val signedActivity = publish(activity.toNativeCompanyActivityProposal()).readNativeCompanyActivityProfile()
        applied(
            f.execute(
                LocalBranchActivityCodecV1.activateInitial(
                    op(),
                    LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                ),
            ),
        )
        config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic kitchen warehouse", "مخزن المطبخ"), true)))
        val basis = id(); val allocation = id()
        config(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, time, null,
                    listOf(LocalApprovedStockLineV1(allocation, ingredient, warehouse, Quantity(each, 30, 0), money(120_000), false)),
                ),
            ),
        )
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.floor431.opening")))
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), basis, Revision(0),
                        listOf(LocalStockItemVersion(ingredient, null)),
                        listOf(
                            LocalGoodsReceiptLine(
                                id(), allocation, id(), ingredient, warehouse,
                                Quantity(each, 30, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(120_000),
                            ),
                        ),
                        "synthetic.floor431.opening",
                    ),
                ),
            ),
        )
        val routeKey = id()
        val recipe = LocalPublishedFoodRecipeV1(
            company, id(), recipeId, Revision(1), output, Revision(1), Quantity(each, 1, 0), Quantity(each, 1, 0),
            listOf(
                LocalFoodRecipeChoiceV1(
                    choice, LocalNamesV1("Regular plate", "طبق عادي"), emptyList(),
                    listOf(LocalFoodIngredientDefinitionV1(id(), ingredient, Revision(1), Quantity(each, 1, 0))),
                    listOf(routeKey), output,
                ),
            ),
            true,
        )
        val signedRecipe = publish(
            CompanyBusinessPublicationProposal(
                company, CompanyBusinessPublicationKind.FOOD_RECIPE_V1,
                recipe.publicationId, recipeId, LocalFoodConfigurationCodecV1.canonicalPublication(recipe),
            ),
        ).readNativeCompanyFoodRecipe()
        for (body in listOf(
            LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(station, LocalNamesV1("Grill station", "محطة الشواء"), FoodStationDeliveryMode.DISPLAY, true)),
            LocalFoodConfigurationRequestV1.InstallRecipe(signedRecipe),
            LocalFoodConfigurationRequestV1.Route(
                null,
                LocalFoodRecipeRouteV1(id(), recipeId, Revision(1), LocalSalesActivity.RESTAURANT, LocalSalesChannel.DINE_IN, warehouse, listOf(LocalFoodRouteTargetV1(routeKey, station)), true),
            ),
        )) {
            applied(f.execute(LocalFoodConfigurationCodecV1.command(op(), body)))
        }
        for (body in listOf(
            LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic dine-in drawer", Currency.EGP),
            LocalCashRequestV1.ConfigureCustodian(f.actor),
            LocalCashRequestV1.Open(cash, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), time)),
        )) {
            applied(f.execute(MutationRequest(op(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(body))))
        }
        val menu = LocalFoodMenuCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload)
        assertEquals(output, menu.recipes.single().outputSkuId)
        return DineInMenuSetup(each, ingredient, output, warehouse, recipeId, choice, station, drawer, cash, checkNotNull(menu.catalogRevision))
    }

    private suspend fun collectAndFinalizeCash(
        f: FoodRefundResolverNativeFixture,
        owner: BranchUiSession,
        cash: DomainId,
        orderId: DomainId,
        expectedAmount: Money,
    ): DomainId {
        val orderBefore = readOrder(f, orderId)
        assertEquals(expectedAmount, orderBefore.originalQuotedTotal)
        val ownCash = assertIs<LocalCashReadResultV1.OwnCash>(
            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
        ).session!!
        val collectionId = id()
        applied(
            f.execute(
                LocalFoodStockCodecV2.command(
                    op(),
                    LocalFoodStockRequestV2.Financial(
                        LocalFoodFinancialRequestV1.BeginCollection(orderId, orderBefore.summary.revision, collectionId, cash, ownCash.revision),
                    ),
                ),
            ),
        )
        return payAndFinalizeLockedCollection(f, owner, collectionId, expectedAmount)
    }

    private suspend fun payAndFinalizeLockedCollection(
        f: FoodRefundResolverNativeFixture,
        owner: BranchUiSession,
        collectionId: DomainId,
        expectedAmount: Money,
    ): DomainId {
        val paymentStart = stage(owner, LocalRetailPhysicalRequest.Payment(collectionId, subject = LocalPaymentSubject.FOOD))
        val paymentLifetime = LocalRetailPhysicalLifetime()
        try {
            val payment = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(paymentStart, paymentLifetime)).value
            assertEquals(expectedAmount, payment.display.amount)
            val paymentRecording = payment.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                payment.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), UtcInstant(Clock.System.now())), expectedAmount, money(0))),
            )
            withTimeout(90_000L) {
                while (true) {
                    val value = owner.retailPhysical.recoverFood(paymentRecording)
                    if (value is LocalRetailPhysicalReply.Progress && value.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(100)
                }
            }
            val paymentApply = stage(owner, LocalRetailPhysicalRequest.Apply(paymentRecording, LocalRetailObservationPhase.ORIGINAL, LocalPaymentSubject.FOOD))
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, progress(owner.retailPhysical.continueSql(paymentApply)).state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(paymentStart))
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(paymentApply))
        } finally {
            paymentLifetime.deny()
        }
        val covered = readCollection(f, collectionId)
        assertEquals(expectedAmount, covered.collected)
        val saleId = id()
        applied(
            f.execute(
                LocalFoodStockCodecV2.command(
                    op(),
                    LocalFoodStockRequestV2.Financial(
                        LocalFoodFinancialRequestV1.FinalizePaid(collectionId, covered.collectionDomainRevision, saleId),
                    ),
                ),
            ),
        )
        val finalized = readCollection(f, collectionId)
        assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, finalized.status)
        assertEquals(saleId, finalized.saleId)
        return collectionId
    }

    @Test
    fun kitchenRoutingAcksWasteRemakeFloorOccupancyAndPaymentLockedSplitMergeSurviveColdRestart(): Unit = runBlocking {
        val stationGrill = id()
        val f = FoodRefundResolverNativeFixture(stationGrill)
        try {
            f.install()
            val m = prepareDineInMenu(f, stationGrill)

            // Create a REAL payable DINE_IN food order with 3 portions (3 x 114.00 EGP = 342.00 EGP).
            val order1 = id()
            val (portion1, portion2, portion3) = listOf(id(), id(), id()).sortedBy { it.value }
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(order1, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 5")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                order1, readOrder(f, order1).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(portion1, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(portion2, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(portion3, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(money(34_200), readOrder(f, order1).originalQuotedTotal)

            // === 1. #30: Durable kitchen routing ACKs (enqueue -> transient failure -> station ACK -> duplicate ACK refused) ===
            val stationDevice = id()
            val routeRec1 = id()

            val enqueued = assertIs<LocalKitchenRoutingResultV1.Recorded>(
                execRoute(
                    f,
                    LocalKitchenRoutingRequestV1.EnqueueRoute(
                        recordId = routeRec1,
                        orderId = order1,
                        portionId = portion1,
                        stationId = stationGrill,
                        sendOperationId = op(),
                        deliveryMode = FoodStationDeliveryMode.DISPLAY,
                        incrementalSequence = 1L,
                    ),
                ),
            ).record
            assertEquals(LocalKitchenRoutingAckStateV1.QUEUED_FOR_STATION, enqueued.ackState)
            assertEquals(1L, enqueued.incrementalSequence)

            val failed = assertIs<LocalKitchenRoutingResultV1.Recorded>(
                execRoute(f, LocalKitchenRoutingRequestV1.RecordRouteFailure(routeRec1, Revision(0), "KDS display temporarily unreachable")),
            ).record
            assertEquals(LocalKitchenRoutingAckStateV1.DELIVERY_FAILED_RETRYABLE, failed.ackState)
            assertEquals(1L, failed.failureCount)

            val acked = assertIs<LocalKitchenRoutingResultV1.Recorded>(
                execRoute(f, LocalKitchenRoutingRequestV1.AcknowledgeRoute(routeRec1, Revision(1), stationDevice, "KDS-GRILL-001")),
            ).record
            assertEquals(LocalKitchenRoutingAckStateV1.ACKNOWLEDGED_BY_STATION, acked.ackState)
            assertEquals("KDS-GRILL-001", acked.ticketReference)

            val dupAck = execRouteRaw(f, LocalKitchenRoutingRequestV1.AcknowledgeRoute(routeRec1, Revision(2), stationDevice, "KDS-GRILL-001-DUP"))
            assertFalse(dupAck.committed)
            assertEquals(LocalKitchenRoutingResultV1.Refused(LocalKitchenRoutingRefusalV1.ALREADY_ACKNOWLEDGED), LocalKitchenRoutingCodec.decodeResult(dupAck.result))

            val remakeRefused = execRouteRaw(
                f,
                LocalKitchenRoutingRequestV1.RecordWasteRemake(
                    recordId = id(), orderId = order1, originalWastePortionId = portion1,
                    replacementPortionId = id(), originalStartedAndDiscarded = false, wasteReason = "Attempted remake on unstarted portion",
                ),
            )
            assertFalse(remakeRefused.committed)
            assertEquals(LocalKitchenRoutingResultV1.Refused(LocalKitchenRoutingRefusalV1.WASTE_AFTER_START_REQUIRED), LocalKitchenRoutingCodec.decodeResult(remakeRefused.result))

            // Even with originalStartedAndDiscarded = true, an unstarted QuotedPortion MUST be refused!
            val remakeRefusedUnstartedFlagged = execRouteRaw(
                f,
                LocalKitchenRoutingRequestV1.RecordWasteRemake(
                    recordId = id(), orderId = order1, originalWastePortionId = portion1,
                    replacementPortionId = id(), originalStartedAndDiscarded = true, wasteReason = "Spoofed flag on unstarted portion",
                ),
            )
            assertFalse(remakeRefusedUnstartedFlagged.committed)
            assertEquals(
                LocalKitchenRoutingResultV1.Refused(LocalKitchenRoutingRefusalV1.WASTE_AFTER_START_REQUIRED),
                LocalKitchenRoutingCodec.decodeResult(remakeRefusedUnstartedFlagged.result),
            )

            // Genuinely transition a kitchen portion through Send -> Station(START) -> Cancel -> DiscardStarted -> WASTE_AFTER_START.
            val wasteOrder = id()
            val wastePortion = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(wasteOrder, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 6")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                wasteOrder, readOrder(f, wasteOrder).summary.revision, m.catalogRevision,
                                listOf(LocalFoodPortionSelectionV1(wastePortion, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0))),
                            ),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Send(wasteOrder, readOrder(f, wasteOrder).summary.revision, listOf(wastePortion)),
                        ),
                    ),
                ),
            )
            val wasteBeforeStart = readOrder(f, wasteOrder)
            val wasteQueuedRev = wasteBeforeStart.portions.single { it.portionId == wastePortion }.preparation.revision
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Station(wasteOrder, wasteBeforeStart.summary.revision, wastePortion, wasteQueuedRev, stationGrill, LocalFoodStationActionV1.START),
                        ),
                    ),
                ),
            )
            val wasteBeforeCancel = readOrder(f, wasteOrder)
            val wasteStartedRev = wasteBeforeCancel.portions.single { it.portionId == wastePortion }.preparation.revision
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Cancel(wasteOrder, wasteBeforeCancel.summary.revision, wastePortion, wasteStartedRev, id()),
                        ),
                    ),
                ),
            )
            val wasteBeforeDiscard = readOrder(f, wasteOrder)
            val wasteCancelPendingRev = wasteBeforeDiscard.portions.single { it.portionId == wastePortion }.preparation.revision
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.DiscardStarted(wasteOrder, wasteBeforeDiscard.summary.revision, wastePortion, wasteCancelPendingRev, stationGrill),
                        ),
                    ),
                ),
            )
            assertEquals(
                FoodPreparationStatus.WASTE_AFTER_START,
                readOrder(f, wasteOrder).portions.single { it.portionId == wastePortion }.preparation.status,
            )

            val remakeId = id()
            val replacementPortion = id()
            val remakeRecorded = assertIs<LocalKitchenRoutingResultV1.Recorded>(
                execRoute(
                    f,
                    LocalKitchenRoutingRequestV1.RecordWasteRemake(
                        recordId = remakeId, orderId = wasteOrder, originalWastePortionId = wastePortion,
                        replacementPortionId = replacementPortion, originalStartedAndDiscarded = true,
                        chargeCustomer = false, wasteReason = "Dropped plate after grill start; remake without double-charging",
                    ),
                ),
            ).record
            assertTrue(remakeRecorded.consumedWastePreserved)
            assertFalse(remakeRecorded.chargeCustomer)
            assertEquals(replacementPortion, remakeRecorded.replacementPortionId)

            val dupRemake = execRouteRaw(
                f,
                LocalKitchenRoutingRequestV1.RecordWasteRemake(
                    recordId = id(), orderId = wasteOrder, originalWastePortionId = wastePortion,
                    replacementPortionId = id(), originalStartedAndDiscarded = true, wasteReason = "Duplicate remake attempt",
                ),
            )
            assertFalse(dupRemake.committed)
            assertEquals(LocalKitchenRoutingResultV1.Refused(LocalKitchenRoutingRefusalV1.DUPLICATE_REMAKE_FOR_WASTE), LocalKitchenRoutingCodec.decodeResult(dupRemake.result))

            // === 2. #29 & #431: Floor occupancy, seats, payment-lock refusal, and ATOMIC payable check split/merge ===
            val floorMain = id()
            val table5 = id()

            val badChannel = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SeatGuests(
                    tableId = table5, expectedRevision = null, floorId = floorMain,
                    orderId = order1, currency = Currency.EGP, channel = LocalSalesChannel.TAKEAWAY,
                    guestCount = 2, portionIds = listOf(portion1, portion2, portion3),
                ),
            )
            assertFalse(badChannel.committed)
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHANNEL_NOT_DINE_IN), LocalFloorTableOpsCodec.decodeResult(badChannel.result))

            val seated = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(
                    f,
                    LocalFloorTableOpsRequestV1.SeatGuests(
                        tableId = table5, expectedRevision = null, floorId = floorMain,
                        orderId = order1, currency = Currency.EGP, channel = LocalSalesChannel.DINE_IN,
                        guestCount = 3, portionIds = listOf(portion1, portion2, portion3),
                    ),
                ),
            ).table
            assertEquals(LocalTableOccupancyStateV1.SEATED, seated.occupancy)
            assertEquals(3, seated.guestCount)

            val doubleSeat = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SeatGuests(
                    tableId = table5, expectedRevision = Revision(0), floorId = floorMain,
                    orderId = id(), currency = Currency.EGP, channel = LocalSalesChannel.DINE_IN,
                    guestCount = 2, portionIds = listOf(id()),
                ),
            )
            assertFalse(doubleSeat.committed)
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.TABLE_ALREADY_SEATED), LocalFloorTableOpsCodec.decodeResult(doubleSeat.result))

            execFloor(f, LocalFloorTableOpsRequestV1.AssignSeat(table5, Revision(0), order1, 1, "Seat 1", portion1))
            val afterSeats = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.AssignSeat(table5, Revision(1), order1, 2, "Seat 2", portion2)),
            ).table
            assertEquals(2, afterSeats.checks.single().seats.size)

            // Payment-lock race (#169): lock check -> split MUST be refused without mutating either floor or food order!
            execFloor(f, LocalFloorTableOpsRequestV1.SetPaymentLock(table5, Revision(2), order1, locked = true))
            val splitOrder = id()
            val lockedSplit = execFloorRaw(f, LocalFloorTableOpsRequestV1.SplitCheck(table5, Revision(3), order1, splitOrder, listOf(portion2)))
            assertFalse(lockedSplit.committed, "Split must be refused while check is payment-locked")
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED), LocalFloorTableOpsCodec.decodeResult(lockedSplit.result))
            assertEquals(money(34_200), readOrder(f, order1).originalQuotedTotal)
            assertEquals(3, readOrder(f, order1).portions.size)

            // Unlock check -> ATOMICALLY split portion2 into fresh payable splitOrder!
            execFloor(f, LocalFloorTableOpsRequestV1.SetPaymentLock(table5, Revision(3), order1, locked = false))
            val afterSplit = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.SplitCheck(table5, Revision(4), order1, splitOrder, listOf(portion2))),
            ).table
            assertEquals(2, afterSplit.checks.size)
            assertEquals(listOf(portion1, portion3), afterSplit.checks.single { it.orderId == order1 }.portionIds)
            assertEquals(listOf(portion2), afterSplit.checks.single { it.orderId == splitOrder }.portionIds)

            // Independently read BOTH payable food orders — conserved totals & exact portions!
            val sourceAfterSplit = readOrder(f, order1)
            val targetAfterSplit = readOrder(f, splitOrder)
            assertEquals(listOf(portion1, portion3), sourceAfterSplit.portions.map { it.portionId })
            assertEquals(money(22_800), sourceAfterSplit.originalQuotedTotal)
            assertEquals(listOf(portion2), targetAfterSplit.portions.map { it.portionId })
            assertEquals(money(11_400), targetAfterSplit.originalQuotedTotal)
            assertEquals(money(34_200), sourceAfterSplit.originalQuotedTotal + targetAfterSplit.originalQuotedTotal)

            // ATOMICALLY merge splitOrder back into order1 — conserved total restored and splitOrder closed!
            val afterMerge = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.MergeChecks(table5, Revision(5), splitOrder, order1)),
            ).table
            assertEquals(1, afterMerge.checks.size)
            assertEquals(setOf(portion1, portion2, portion3), afterMerge.checks.single().portionIds.toSet())
            val sourceAfterMerge = readOrder(f, order1)
            assertEquals(setOf(portion1, portion2, portion3), sourceAfterMerge.portions.map { it.portionId }.toSet())
            assertEquals(money(34_200), sourceAfterMerge.originalQuotedTotal)
            // Merged-out splitOrder is closed (cannot add or collect on it).
            val readMergedOut = LocalFoodReadCodecV1.result(
                assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(splitOrder)))).payload,
            ).detail
            assertTrue(readMergedOut == null || readMergedOut.portions.isEmpty())

            // Attempting to release table while unpaid order1 is still open MUST be refused with ACTIVE_CHECKS_REMAINING!
            val blockedRelease = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.ReleaseTable(table5, Revision(6), markCleanAvailable = false),
            )
            assertFalse(blockedRelease.committed, "ReleaseTable must refuse while unpaid check order1 remains open")
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.ACTIVE_CHECKS_REMAINING),
                LocalFloorTableOpsCodec.decodeResult(blockedRelease.result),
            )

            // Collect & finalize payment for order1 so the check is closed before releasing the table.
            val ownerForRelease = f.uiOwner()
            try {
                collectAndFinalizeCash(f, ownerForRelease, m.cash, order1, money(34_200))
            } finally {
                ownerForRelease.close()
            }

            // Release table -> DIRTY_CLEANING, then mark AVAILABLE.
            val dirty = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.ReleaseTable(table5, Revision(6), markCleanAvailable = false)),
            ).table
            assertEquals(LocalTableOccupancyStateV1.DIRTY_CLEANING, dirty.occupancy)
            val available = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.ReleaseTable(table5, Revision(7), markCleanAvailable = true)),
            ).table
            assertEquals(LocalTableOccupancyStateV1.AVAILABLE, available.occupancy)

            // === 3. Cold restart verifies every committed + rejected kitchen, floor & food command qualifies OPERATIONAL! ===
            f.reopen()
            val coldRoute = readRoute(f, routeRec1)
            assertEquals(LocalKitchenRoutingAckStateV1.ACKNOWLEDGED_BY_STATION, coldRoute.ackState)
            assertEquals("KDS-GRILL-001", coldRoute.ticketReference)
            val coldRemake = readRoute(f, remakeId)
            assertEquals(replacementPortion, coldRemake.replacementPortionId)
            val coldTable = readFloor(f, table5)
            assertEquals(LocalTableOccupancyStateV1.AVAILABLE, coldTable.occupancy)
            val coldOrder1 = readOrder(f, order1)
            assertEquals(money(34_200), coldOrder1.originalQuotedTotal)
            assertEquals(setOf(portion1, portion2, portion3), coldOrder1.portions.map { it.portionId }.toSet())
        } finally {
            f.close()
        }
    }

    @Test
    fun atomicFoodCheckSplitCollectsIndependentlyPreservesPreparationAndRacesSafelyWithPaymentAcrossColdRestart(): Unit = runBlocking {
        val stationGrill = id()
        val f = FoodRefundResolverNativeFixture(stationGrill)
        var ownerSession: BranchUiSession? = null
        try {
            f.install()
            val m = prepareDineInMenu(f, stationGrill)
            // Enroll second actor WITH ANY_OWNER ORDER_EDIT + OWN_ONLY ORDER_CREATE grants for cross-owner check operations.
            f.enrollSupervisor(
                extraSupervisorGrants = listOf(
                    PermissionGrant(
                        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
                        f.scope, GrantEffect.ALLOW, PermissionLimits(money(1_000_000), 10_000),
                        OwnerAccess.ANY_OWNER, f.supervisorActor,
                    ),
                    PermissionGrant(
                        Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
                        f.scope, GrantEffect.ALLOW, PermissionLimits(money(1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY, f.supervisorActor,
                    ),
                    PermissionGrant(
                        Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM),
                        f.scope, GrantEffect.ALLOW, PermissionLimits(money(1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY, f.supervisorActor,
                    ),
                ),
            )
            val supervisorCreds = f.supervisorCredentials()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSalesStoreProfile.CASH_COMMAND,
                        LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureCustodian(f.supervisorActor)),
                    ),
                ),
            )

            // 1. Create a real DINE_IN food check with 2 portions (2 x 114.00 = 228.00 EGP), send p1 to kitchen (QUEUED, real stock issue!), leave p2 unsent.
            val orderA = id()
            val (p1, p2) = listOf(id(), id()).sortedBy { it.value }
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderA, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 10")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderA, readOrder(f, orderA).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(p1, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(p2, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            // Send p1 to kitchen station BEFORE split -> p1 has real stock issue + active StationIndex task!
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(LocalFoodRequestV1.Send(orderA, readOrder(f, orderA).summary.revision, listOf(p1))),
                    ),
                ),
            )
            val preSplitOrderA = readOrder(f, orderA)
            val preSplitRev = preSplitOrderA.summary.revision
            assertEquals(money(22_800), preSplitOrderA.originalQuotedTotal)
            assertEquals(FoodPreparationStatus.QUEUED, preSplitOrderA.portions.single { it.portionId == p1 }.preparation.status)
            assertEquals(FoodPreparationStatus.NOT_SENT, preSplitOrderA.portions.single { it.portionId == p2 }.preparation.status)

            val floorMain = id()
            val table10 = id()
            execFloor(
                f,
                LocalFloorTableOpsRequestV1.SeatGuests(
                    table10, null, floorMain, orderA, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(p1, p2),
                ),
            )

            // 2. Seating a nonexistent/mistyped orderId MUST refuse CHECK_NOT_FOUND without occupying the table!
            val fakeTable = id(); val fakeOrder = id(); val fakeP1 = id(); val fakeP2 = id()
            val fakeSeat = execFloorRaw(f, LocalFloorTableOpsRequestV1.SeatGuests(fakeTable, null, floorMain, fakeOrder, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(fakeP1, fakeP2)))
            assertFalse(fakeSeat.committed, "Seating a nonexistent food order must refuse")
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND), LocalFloorTableOpsCodec.decodeResult(fakeSeat.result))
            val fakeTableRead = LocalFloorTableOpsCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalFloorTableOpsCodec.read(fakeTable))).payload)
            assertEquals(LocalFloorTableOpsReadResultV1.NotFound, fakeTableRead, "Mistyped order must leave table unseated")

            // 3. ATOMICALLY split ALREADY-SENT p1 from orderA into fresh payable orderB!
            val orderB = id()
            val splitTable = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.SplitCheck(table10, Revision(0), orderA, orderB, listOf(p1))),
            ).table
            assertEquals(2, splitTable.checks.size)

            // Independently read BOTH orders and verify conserved price/tax AND preserved kitchen preparation!
            val afterSplitA = readOrder(f, orderA)
            val afterSplitB = readOrder(f, orderB)
            assertEquals(listOf(p2), afterSplitA.portions.map { it.portionId })
            assertEquals(FoodPreparationStatus.NOT_SENT, afterSplitA.portions.single().preparation.status)
            assertEquals(money(11_400), afterSplitA.originalQuotedTotal)
            assertEquals(listOf(p1), afterSplitB.portions.map { it.portionId })
            assertEquals(FoodPreparationStatus.QUEUED, afterSplitB.portions.single().preparation.status)
            assertEquals(money(11_400), afterSplitB.originalQuotedTotal)
            assertEquals(money(22_800), afterSplitA.originalQuotedTotal + afterSplitB.originalQuotedTotal)

            // Verify KDS StationIndex task locator moved cleanly to orderB!
            val stationTasks = LocalFoodReadCodecV1.result(
                assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Station(stationGrill)))).payload,
            ).tasks
            assertEquals(orderB, stationTasks.single { it.portionId == p1 }.orderId)

            // 4. Race A (Split beats stale BeginCollection): BeginCollection with pre-split orderA revision MUST fail without partial writes!
            val ownCashNow = assertIs<LocalCashReadResultV1.OwnCash>(
                LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
            ).session!!
            val staleBegin = f.execute(
                LocalFoodStockCodecV2.command(
                    op(),
                    LocalFoodStockRequestV2.Financial(LocalFoodFinancialRequestV1.BeginCollection(orderA, preSplitRev, id(), m.cash, ownCashNow.revision)),
                ),
            )
            assertTrue(staleBegin is MutationReply.Deferred || (staleBegin is MutationReply.Recorded && !staleBegin.committed))
            assertEquals(money(11_400), readOrder(f, orderA).originalQuotedTotal)
            assertEquals(money(11_400), readOrder(f, orderB).originalQuotedTotal)

            // 5. Independently collect & finalize PAID on orderB (the freshly split check with already-sent p1)!
            ownerSession = f.uiOwner()
            val colB = collectAndFinalizeCash(f, ownerSession, m.cash, orderB, money(11_400))
            assertEquals(money(111_400), f.expectedCash(m.cash))

            // 6. Race B (BeginCollection beats SplitCheck): add p3 to orderA (total 22_800), lock orderA via BeginCollection
            // WITHOUT toggling floor paymentLocked flag -> SplitCheck MUST refuse PAYMENT_LOCKED based on real food order!
            val p3 = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderA, readOrder(f, orderA).summary.revision, m.catalogRevision,
                                listOf(LocalFoodPortionSelectionV1(p3, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0))),
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(money(22_800), readOrder(f, orderA).originalQuotedTotal)
            // Single-table occupancy invariant (#29): seating orderA on a second table while table10 still holds it MUST refuse!
            val table11 = id()
            val dualSeat = execFloorRaw(f, LocalFloorTableOpsRequestV1.SeatGuests(table11, null, floorMain, orderA, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(p2, p3)))
            assertFalse(dualSeat.committed, "An already-seated order must never occupy two tables at once")
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED), LocalFloorTableOpsCodec.decodeResult(dualSeat.result))
            assertEquals(
                LocalFloorTableOpsReadResultV1.NotFound,
                LocalFloorTableOpsCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalFloorTableOpsCodec.read(table11))).payload),
            )
            // Live floor read on table10 immediately reflects newly added p3 on orderA!
            assertEquals(listOf(p2, p3), readFloor(f, table10).checks.single { it.orderId == orderA }.portionIds)

            val ownCashForA = assertIs<LocalCashReadResultV1.OwnCash>(
                LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
            ).session!!
            val colA = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Financial(
                            LocalFoodFinancialRequestV1.BeginCollection(orderA, readOrder(f, orderA).summary.revision, colA, m.cash, ownCashForA.revision),
                        ),
                    ),
                ),
            )
            val racedSplit = execFloorRaw(f, LocalFloorTableOpsRequestV1.SplitCheck(table10, Revision(1), orderA, id(), listOf(p3)))
            assertFalse(racedSplit.committed, "Split must refuse when underlying food order has an active collection lock")
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED), LocalFloorTableOpsCodec.decodeResult(racedSplit.result))
            // Table release also refuses while underlying food order has an active unclosed collection!
            val racedRelease = execFloorRaw(f, LocalFloorTableOpsRequestV1.ReleaseTable(table10, Revision(1), markCleanAvailable = false))
            assertFalse(racedRelease.committed)
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED), LocalFloorTableOpsCodec.decodeResult(racedRelease.result))
            // Refusal preserved orderA & table10 completely untouched!
            assertEquals(2, readFloor(f, table10).checks.size)
            assertEquals(money(22_800), readOrder(f, orderA).originalQuotedTotal)

            // Now complete real cash collection & FinalizePaid on orderA (22_800 -> drawer reaches 134_200 = 100_000 + 11_400 + 22_800)!
            payAndFinalizeLockedCollection(f, ownerSession, colA, money(22_800))
            assertEquals(money(134_200), f.expectedCash(m.cash))

            // 7. Cross-owner split/merge using supervisor WITH ANY_OWNER grant on owner's check!
            val orderC = id(); val (p4, p5) = listOf(id(), id()).sortedBy { it.value }
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderC, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 12")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderC, readOrder(f, orderC).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(p4, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(p5, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val table12 = id()
            execFloor(f, LocalFloorTableOpsRequestV1.SeatGuests(table12, null, floorMain, orderC, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(p4, p5)))
            val orderD = id()
            val supSplit = applied(
                f.executeAs(supervisorCreds, LocalFloorTableOpsCodec.command(op(), LocalFloorTableOpsRequestV1.SplitCheck(table12, Revision(0), orderC, orderD, listOf(p5)))),
            )
            assertEquals(2, assertIs<LocalFloorTableOpsResultV1.Recorded>(LocalFloorTableOpsCodec.decodeResult(supSplit.result)).table.checks.size)
            assertEquals(money(11_400), readOrder(f, orderC).originalQuotedTotal)
            assertEquals(money(11_400), readOrder(f, orderD).originalQuotedTotal)

            // Supervisor merges orderD back into orderC!
            val supMerge = applied(
                f.executeAs(supervisorCreds, LocalFloorTableOpsCodec.command(op(), LocalFloorTableOpsRequestV1.MergeChecks(table12, Revision(1), orderD, orderC))),
            )
            assertEquals(1, assertIs<LocalFloorTableOpsResultV1.Recorded>(LocalFloorTableOpsCodec.decodeResult(supMerge.result)).table.checks.size)
            assertEquals(money(22_800), readOrder(f, orderC).originalQuotedTotal)

            // Negative cross-owner check: supervisor owns orderE; owner (OWN_ONLY on ORDER_EDIT) MUST be denied AUTHORIZATION_DENIED!
            val orderE = id(); val (p6, p7) = listOf(id(), id()).sortedBy { it.value }
            applied(
                f.executeAs(
                    supervisorCreds,
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderE, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 13")),
                        ),
                    ),
                ),
            )
            val orderERev = LocalFoodReadCodecV1.result(
                assertIs<ReadReply.Data>(f.readAs(supervisorCreds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderE)))).payload,
            ).detail!!.summary.revision
            applied(
                f.executeAs(
                    supervisorCreds,
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderE, orderERev, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(p6, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(p7, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val table13 = id()
            applied(
                f.executeAs(
                    supervisorCreds,
                    LocalFloorTableOpsCodec.command(
                        op(),
                        LocalFloorTableOpsRequestV1.SeatGuests(table13, null, floorMain, orderE, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(p6, p7)),
                    ),
                ),
            )
            val deniedOp = op()
            val deniedSplit = f.execute(LocalFloorTableOpsCodec.command(deniedOp, LocalFloorTableOpsRequestV1.SplitCheck(table13, Revision(0), orderE, id(), listOf(p7))))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(deniedSplit).reason)
            assertTrue(f.operationCounts(deniedOp).values.all { it == 0L }, "Denied cross-owner split must leave zero writes")
            val orderEAfterDenial = LocalFoodReadCodecV1.result(
                assertIs<ReadReply.Data>(f.readAs(supervisorCreds, LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderE)))).payload,
            ).detail!!
            assertEquals(money(22_800), orderEAfterDenial.originalQuotedTotal)
            assertEquals(2, orderEAfterDenial.portions.size)

            // 8. Cold reopen: verifies ENTIRE history (split, sent-portion split, independent cash collections, races, refusals, cross-owner split/merge) qualifies OPERATIONAL!
            ownerSession.close()
            ownerSession = null
            f.reopen()
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colA).status)
            assertEquals(money(22_800), readCollection(f, colA).collected)
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colB).status)
            assertEquals(money(11_400), readCollection(f, colB).collected)
            assertEquals(money(134_200), f.expectedCash(m.cash))
            assertEquals(money(22_800), readOrder(f, orderC).originalQuotedTotal)
            assertEquals(2, readFloor(f, table10).checks.size)
        } finally {
            ownerSession?.close()
            f.close()
        }
    }

    @Test
    fun employeeFloorWorkflowSplitsMergesAndCollectsBothPayableChecksWithRpcGating(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(
            stationId = station,
            extraOwnerActions = setOf(SecurityAction.FLOOR_CONFIGURE, SecurityAction.FLOOR_READ),
        )
        var ownerSession: BranchUiSession? = null
        var supervisorSession: BranchUiSession? = null
        try {
            f.install()
            f.enrollSupervisor(
                extraSupervisorGrants = listOf(
                    PermissionGrant(Permission(SecurityAction.FLOOR_READ, PermissionVerb.PERFORM), f.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000), OwnerAccess.OWN_ONLY, f.supervisorActor),
                    PermissionGrant(Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM), f.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000), OwnerAccess.OWN_ONLY, f.supervisorActor),
                    PermissionGrant(Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM), f.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000), OwnerAccess.OWN_ONLY, f.supervisorActor),
                    PermissionGrant(Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM), f.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000), OwnerAccess.OWN_ONLY, f.supervisorActor),
                    PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), f.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000), OwnerAccess.OWN_ONLY, f.supervisorActor),
                ),
            )
            val m = prepareDineInMenu(f, station)
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSalesStoreProfile.CASH_COMMAND,
                        LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureCustodian(f.supervisorActor)),
                    ),
                ),
            )
            val owner = f.uiOwner().also { ownerSession = it }
            val workflows = owner.workflows

            suspend fun submitWorkflow(intent: LocalCommandIntent): LocalOperationResult.Recorded {
                val staged = assertIs<LocalStageResult.Staged>(workflows.stage(intent))
                val recorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(staged.operation.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, recorded.decision, recorded.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(staged.operation.operationId))
                return recorded
            }

            // 1. Configure a real floor and table through the employee workflow.
            val floorId = id()
            val tableId = id()
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.FLOOR_ID, LocalScalarValue.Identifier(floorId)),
                        LocalScalarInput(LocalField.NAME_ENGLISH, LocalScalarValue.Text("Main Dining")),
                        LocalScalarInput(LocalField.NAME_ARABIC, LocalScalarValue.Text("القاعة الرئيسية")),
                        LocalScalarInput(LocalField.LAYOUT_ORDER, LocalScalarValue.Integer(1)),
                        LocalScalarInput(LocalField.ACTIVE, LocalScalarValue.Flag(true)),
                    ),
                ),
            )
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.TABLE_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                        LocalScalarInput(LocalField.FLOOR_ID, LocalScalarValue.Identifier(floorId)),
                        LocalScalarInput(LocalField.NAME_ENGLISH, LocalScalarValue.Text("Table 7")),
                        LocalScalarInput(LocalField.NAME_ARABIC, LocalScalarValue.Text("طاولة 7")),
                        LocalScalarInput(LocalField.LAYOUT_ORDER, LocalScalarValue.Integer(7)),
                        LocalScalarInput(LocalField.ACTIVE, LocalScalarValue.Flag(true)),
                    ),
                ),
            )

            // 2. Create a real 1-portion payable DINE_IN food order (114.00 EGP); we will add p2 AFTER seating
            //    to prove live floor reads and Split reflect portions added after SeatGuests!
            val orderA = id()
            val (p1, p2) = listOf(id(), id()).sortedBy { it.value }
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderA, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 7")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderA, readOrder(f, orderA).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(p1, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )

            // 3. Open TableDefinition(tableId) through production employee workflow -> FLOOR_SEAT_GUESTS advertised!
            val emptyTablePage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(tableId))),
            ).page
            assertNull(assertIs<LocalFoodUiBody.Table>(emptyTablePage.food!!.body).tableState)
            assertTrue(emptyTablePage.forms.any { it.action == LocalAction.FLOOR_SEAT_GUESTS })

            // 3a. Mistyped/nonexistent order ID MUST be refused without occupying the table!
            val badOrderStaged = assertIs<LocalStageResult.Staged>(
                workflows.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.FLOOR_SEAT_GUESTS,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                            LocalScalarInput(LocalField.FLOOR_ID, LocalScalarValue.Identifier(floorId)),
                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(id())),
                            LocalScalarInput(LocalField.CURRENCY, LocalScalarValue.Choice(Currency.EGP.name)),
                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.DINE_IN.name)),
                            LocalScalarInput(LocalField.GUEST_COUNT, LocalScalarValue.Integer(2)),
                        ),
                    ),
                ),
            )
            val badOrderRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(badOrderStaged.operation.operationId))
            assertEquals(LocalRecordedDecision.REJECTED, badOrderRecorded.decision)
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(badOrderStaged.operation.operationId))
            val stillEmptyPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(tableId))),
            ).page
            assertNull(assertIs<LocalFoodUiBody.Table>(stillEmptyPage.food!!.body).tableState, "Mistyped order ID must leave table unseated")

            // 3b. Seat orderA with optional FOOD_PORTION_IDS omitted -> derives [p1]; then add p2 AFTER seating
            //     and confirm the live floor UI immediately shows [p1, p2] and advertises FLOOR_SPLIT_CHECK!
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_SEAT_GUESTS,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                        LocalScalarInput(LocalField.FLOOR_ID, LocalScalarValue.Identifier(floorId)),
                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderA)),
                        LocalScalarInput(LocalField.CURRENCY, LocalScalarValue.Choice(Currency.EGP.name)),
                        LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.DINE_IN.name)),
                        LocalScalarInput(LocalField.GUEST_COUNT, LocalScalarValue.Integer(2)),
                    ),
                ),
            )
            val onePortionPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(tableId))),
            ).page
            assertEquals(listOf(p1), assertNotNull(assertIs<LocalFoodUiBody.Table>(onePortionPage.food!!.body).tableState).checks.single().portionIds)
            assertFalse(onePortionPage.forms.any { it.action == LocalAction.FLOOR_SPLIT_CHECK })

            // Add p2 AFTER seating!
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderA, readOrder(f, orderA).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(p2, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )

            val seatedPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(tableId))),
            ).page
            val seatedState = assertNotNull(assertIs<LocalFoodUiBody.Table>(seatedPage.food!!.body).tableState)
            assertEquals("SEATED", seatedState.occupancy)
            assertEquals(Revision(0), seatedState.revision)
            assertEquals(listOf(orderA), seatedState.checks.map { it.orderId })
            assertEquals(listOf(p1, p2), seatedState.checks.single().portionIds)
            assertTrue(seatedPage.forms.any { it.action == LocalAction.FLOOR_ASSIGN_SEAT })
            assertTrue(seatedPage.forms.any { it.action == LocalAction.FLOOR_SPLIT_CHECK })

            // 4. Assign seat #1, toggle payment lock ON then OFF, and SPLIT orderA into orderA + orderB
            //    using the exact LocalScalarValue.Choice values emitted by the UI's choiceField dropdowns!
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_ASSIGN_SEAT,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Choice(orderA.value)),
                        LocalScalarInput(LocalField.SEAT_NUMBER, LocalScalarValue.Integer(1)),
                        LocalScalarInput(LocalField.GUEST_LABEL, LocalScalarValue.Text("Guest 1")),
                        LocalScalarInput(LocalField.PORTION_ID, LocalScalarValue.Identifier(p1)),
                    ),
                ),
            )
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_SET_PAYMENT_LOCK,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(1)),
                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Choice(orderA.value)),
                        LocalScalarInput(LocalField.PAYMENT_LOCKED, LocalScalarValue.Flag(true)),
                    ),
                ),
            )
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_SET_PAYMENT_LOCK,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(2)),
                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Choice(orderA.value)),
                        LocalScalarInput(LocalField.PAYMENT_LOCKED, LocalScalarValue.Flag(false)),
                    ),
                ),
            )

            val orderB = id()
            val splitOp = op()
            submitWorkflow(
                LocalCommandIntent(
                    operationId = splitOp,
                    action = LocalAction.FLOOR_SPLIT_CHECK,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(3)),
                        LocalScalarInput(LocalField.SOURCE_ORDER_ID, LocalScalarValue.Choice(orderA.value)),
                        LocalScalarInput(LocalField.TARGET_ORDER_ID, LocalScalarValue.Identifier(orderB)),
                        LocalScalarInput(LocalField.FOOD_PORTION_IDS, LocalScalarValue.Text(p1.value)),
                    ),
                ),
            )

            // Reload TableDefinition(tableId): BOTH payable checks appear on the floor table UI AND FLOOR_MERGE_CHECKS is advertised!
            val splitPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(tableId))),
            ).page
            val splitState = assertNotNull(assertIs<LocalFoodUiBody.Table>(splitPage.food!!.body).tableState)
            assertEquals(Revision(4), splitState.revision)
            assertEquals(listOf(orderA, orderB), splitState.checks.map { it.orderId })
            assertTrue(splitPage.forms.any { it.action == LocalAction.FLOOR_MERGE_CHECKS })

            // 5. Verify BOTH resulting payable checks through the authorized employee workflow (LocalFoodUiQuery.Check)
            //    and independently collect & finalize PAID on BOTH checks!
            val checkAPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.Check(orderA))),
            ).page
            val checkBPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.Check(orderB))),
            ).page
            val checkADetail = assertIs<LocalFoodUiBody.Check>(checkAPage.food!!.body)
            val checkBDetail = assertIs<LocalFoodUiBody.Check>(checkBPage.food!!.body)
            assertEquals(listOf(p2), checkADetail.portions.map { it.portionId })
            assertEquals(listOf(p1), checkBDetail.portions.map { it.portionId })
            assertEquals(money(11_400), readOrder(f, orderA).originalQuotedTotal)
            assertEquals(money(11_400), readOrder(f, orderB).originalQuotedTotal)

            val colA = collectAndFinalizeCash(f, owner, m.cash, orderA, money(11_400))
            val colB = collectAndFinalizeCash(f, owner, m.cash, orderB, money(11_400))
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colA).status)
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colB).status)

            // 6. Exercise FLOOR_SPLIT_CHECK + FLOOR_MERGE_CHECKS round-trip through the employee workflow on table 8!
            val table8Id = id()
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.TABLE_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(table8Id)),
                        LocalScalarInput(LocalField.FLOOR_ID, LocalScalarValue.Identifier(floorId)),
                        LocalScalarInput(LocalField.NAME_ENGLISH, LocalScalarValue.Text("Table 8")),
                        LocalScalarInput(LocalField.NAME_ARABIC, LocalScalarValue.Text("طاولة 8")),
                        LocalScalarInput(LocalField.LAYOUT_ORDER, LocalScalarValue.Integer(8)),
                        LocalScalarInput(LocalField.ACTIVE, LocalScalarValue.Flag(true)),
                    ),
                ),
            )
            val orderC = id()
            val (p3, p4) = listOf(id(), id()).sortedBy { it.value }
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderC, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 8")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderC, readOrder(f, orderC).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(p3, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(p4, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            // Seat two-portion orderC supplying ONLY one portion (p3) -> Master still tracks full [p3, p4],
            // advertises Split, and allows splitting the omitted portion p4 cleanly!
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_SEAT_GUESTS,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(table8Id)),
                        LocalScalarInput(LocalField.FLOOR_ID, LocalScalarValue.Identifier(floorId)),
                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderC)),
                        LocalScalarInput(LocalField.CURRENCY, LocalScalarValue.Choice(Currency.EGP.name)),
                        LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.DINE_IN.name)),
                        LocalScalarInput(LocalField.GUEST_COUNT, LocalScalarValue.Integer(2)),
                        LocalScalarInput(LocalField.FOOD_PORTION_IDS, LocalScalarValue.Text(p3.value)),
                    ),
                ),
            )
            val partialSeatedPage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(table8Id))),
            ).page
            assertEquals(
                listOf(p3, p4),
                assertNotNull(assertIs<LocalFoodUiBody.Table>(partialSeatedPage.food!!.body).tableState).checks.single().portionIds,
            )
            assertTrue(partialSeatedPage.forms.any { it.action == LocalAction.FLOOR_SPLIT_CHECK })
            val orderD = id()
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_SPLIT_CHECK,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(table8Id)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.SOURCE_ORDER_ID, LocalScalarValue.Choice(orderC.value)),
                        LocalScalarInput(LocalField.TARGET_ORDER_ID, LocalScalarValue.Identifier(orderD)),
                        LocalScalarInput(LocalField.FOOD_PORTION_IDS, LocalScalarValue.Text(p4.value)),
                    ),
                ),
            )
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_MERGE_CHECKS,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(table8Id)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(1)),
                        LocalScalarInput(LocalField.SOURCE_ORDER_ID, LocalScalarValue.Choice(orderD.value)),
                        LocalScalarInput(LocalField.TARGET_ORDER_ID, LocalScalarValue.Choice(orderC.value)),
                    ),
                ),
            )
            val mergedTablePage = assertIs<LocalReadResult.Available>(
                workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(table8Id))),
            ).page
            val mergedState = assertNotNull(assertIs<LocalFoodUiBody.Table>(mergedTablePage.food!!.body).tableState)
            assertEquals(listOf(orderC), mergedState.checks.map { it.orderId })
            assertEquals(money(22_800), readOrder(f, orderC).originalQuotedTotal)
            assertEquals(2, readOrder(f, orderC).portions.size)

            // 6b. Complete & close both finalized paid food checks (SendReserved -> Start -> Ready -> PaidPickup -> CloseResolvedWork)
            //     so Table 7 can be cleanly released back to AVAILABLE (markCleanAvailable=true) for a second employee to seat!
            suspend fun completeAndClosePaidCheck(orderId: DomainId, collectionId: DomainId, portionId: DomainId) {
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Financial(
                                LocalFoodFinancialRequestV1.SendReserved(
                                    orderId, readOrder(f, orderId).summary.revision,
                                    collectionId, readCollection(f, collectionId).collectionDomainRevision,
                                    listOf(portionId),
                                ),
                            ),
                        ),
                    ),
                )
                for (stationAction in listOf(LocalFoodStationActionV1.START, LocalFoodStationActionV1.READY)) {
                    val o = readOrder(f, orderId)
                    val pRev = o.portions.single { it.portionId == portionId }.preparation.revision
                    applied(
                        f.execute(
                            LocalFoodStockCodecV2.command(
                                op(),
                                LocalFoodStockRequestV2.Preparation(
                                    LocalFoodRequestV1.Station(orderId, o.summary.revision, portionId, pRev, m.station, stationAction),
                                ),
                            ),
                        ),
                    )
                }
                val beforeServe = readOrder(f, orderId)
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(
                                LocalFoodRequestV1.Serve(
                                    orderId, beforeServe.summary.revision, portionId,
                                    beforeServe.portions.single { it.portionId == portionId }.preparation.revision,
                                ),
                            ),
                        ),
                    ),
                )
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Financial(
                                LocalFoodFinancialRequestV1.CloseResolvedWork(
                                    orderId, readOrder(f, orderId).summary.revision,
                                    collectionId, readCollection(f, collectionId).collectionDomainRevision,
                                ),
                            ),
                        ),
                    ),
                )
            }
            completeAndClosePaidCheck(orderA, colA, p2)
            completeAndClosePaidCheck(orderB, colB, p1)
            submitWorkflow(
                LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.FLOOR_RELEASE_TABLE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(4)),
                        LocalScalarInput(LocalField.MARK_CLEAN_AVAILABLE, LocalScalarValue.Flag(true)),
                    ),
                ),
            )

            // 7. Cross-owner privacy, second-employee re-seating of AVAILABLE table, & RPC profile gating:
            //    - Another employee (supervisor.two) sees tableState == null on owner's SEATED table8Id (no disclosure!).
            ownerSession?.close(); ownerSession = null
            val supUi = f.uiSupervisor().also { supervisorSession = it }
            val supTablePage = assertIs<LocalReadResult.Available>(
                supUi.workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(table8Id))),
            ).page
            assertNull(
                assertIs<LocalFoodUiBody.Table>(supTablePage.food!!.body).tableState,
                "Another employee must never see owner's seated table state",
            )
            //    - On the RELEASED AVAILABLE tableId, supervisor.two sees AVAILABLE + Revision(5) pre-populated on FLOOR_SEAT_GUESTS
            //      and successfully seats their own DINE_IN order without STALE_REVISION!
            val supAvailPage = assertIs<LocalReadResult.Available>(
                supUi.workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(tableId))),
            ).page
            val supAvailState = assertNotNull(assertIs<LocalFoodUiBody.Table>(supAvailPage.food!!.body).tableState)
            assertEquals("AVAILABLE", supAvailState.occupancy)
            assertEquals(Revision(5), supAvailState.revision)
            val supSeatForm = assertNotNull(supAvailPage.forms.singleOrNull { it.action == LocalAction.FLOOR_SEAT_GUESTS })
            val prefilledRev = assertIs<LocalScalarValue.Integer>(
                supSeatForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.EXPECTED_REVISION }.initialValue,
            ).value
            assertEquals(5L, prefilledRev)
            val supCreds = f.supervisorCredentials()
            val supOrder = id()
            val supPortion = id()
            applied(
                f.executeAs(
                    supCreds,
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(supOrder, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 7")),
                        ),
                    ),
                ),
            )
            applied(
                f.executeAs(
                    supCreds,
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                supOrder, Revision(1), m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(supPortion, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val supSeatStaged = assertIs<LocalStageResult.Staged>(
                supUi.workflows.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.FLOOR_SEAT_GUESTS,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.TABLE_ID, LocalScalarValue.Identifier(tableId)),
                            LocalScalarInput(LocalField.FLOOR_ID, LocalScalarValue.Identifier(floorId)),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(prefilledRev)),
                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(supOrder)),
                            LocalScalarInput(LocalField.CURRENCY, LocalScalarValue.Choice(Currency.EGP.name)),
                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.DINE_IN.name)),
                            LocalScalarInput(LocalField.GUEST_COUNT, LocalScalarValue.Integer(3)),
                            LocalScalarInput(LocalField.FOOD_PORTION_IDS, LocalScalarValue.Text(supPortion.value)),
                        ),
                    ),
                ),
            )
            val supSeatRecorded = assertIs<LocalOperationResult.Recorded>(supUi.workflows.submit(supSeatStaged.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, supSeatRecorded.decision, supSeatRecorded.message.english)
            assertIs<LocalAcknowledgementResult.Acknowledged>(supUi.workflows.acknowledgeRecorded(supSeatStaged.operation.operationId))
            val supSeatedPage = assertIs<LocalReadResult.Available>(
                supUi.workflows.read(LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.TableDefinition(tableId))),
            ).page
            val supSeatedState = assertNotNull(assertIs<LocalFoodUiBody.Table>(supSeatedPage.food!!.body).tableState)
            assertEquals("SEATED", supSeatedState.occupancy)
            assertEquals(Revision(6), supSeatedState.revision)
            assertEquals(listOf(supOrder), supSeatedState.checks.map { it.orderId })

            //    - LAN_BUSINESS permits authorized floor table read, execute, and retained-result lookup; narrow profiles deny!
            val floorReadReq = LocalFloorTableOpsCodec.read(table8Id)
            val floorSplitProbe = LocalFloorTableOpsCodec.command(
                op(),
                LocalFloorTableOpsRequestV1.SplitCheck(table8Id, Revision(2), orderC, id(), listOf(p4)),
            )
            val canonicalSplit = LocalFloorTableOpsCodec.normalize(
                LocalFloorTableOpsCodec.command(
                    splitOp,
                    LocalFloorTableOpsRequestV1.SplitCheck(tableId, Revision(3), orderA, orderB, listOf(p1)),
                ).payload,
            )
            val splitIdentity = OperationIdentity(
                f.scope.branchId,
                splitOp,
                f.actor,
                1,
                semanticDigest(f.scope, f.actor, LocalFloorTableOpsCodec.COMMAND, canonicalSplit).value,
            )
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(floorReadReq, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Execute(floorSplitProbe, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Lookup(splitIdentity, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            for (narrow in listOf(
                LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
                LocalMasterRpcWorkflowProfile.KITCHEN,
                LocalMasterRpcWorkflowProfile.WAREHOUSES,
            )) {
                assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(floorReadReq, narrow)))
                assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Execute(floorSplitProbe, narrow)))
                assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Lookup(splitIdentity, narrow)))
            }

            // 8. Cold reopen confirms full workflow split/merge/payment history qualifies OPERATIONAL!
            supervisorSession?.close(); supervisorSession = null
            ownerSession?.close(); ownerSession = null
            f.reopen()
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colA).status)
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colB).status)
            assertEquals(money(22_800), readOrder(f, orderC).originalQuotedTotal)
        } finally {
            supervisorSession?.close()
            ownerSession?.close()
            f.close()
        }
    }

    @Test
    fun pre524FormatSeatAndSplitSurviveReopenAndRefuseDualTableSeating(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(station)
        try {
            f.install()
            val m = prepareDineInMenu(f, station)
            val floorId = id()
            val tableA = id()
            val tableB = id()
            val order1 = id()
            val order2 = id()
            val (p1, p2) = listOf(id(), id()).sortedBy { it.value }

            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(order1, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table A")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                order1, readOrder(f, order1).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(p1, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(p2, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )

            // 1. Seat & split using the exact pre-#524 table-row + Food-row write format (zero separate check-assignment rows/claims).
            val seatOp = op()
            val seatReply = applied(
                f.execute(
                    LocalFloorTableOpsCodec.command(
                        seatOp,
                        LocalFloorTableOpsRequestV1.SeatGuests(tableA, null, floorId, order1, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(p1, p2)),
                    ),
                ),
            )
            assertEquals(
                listOf(order1),
                assertIs<LocalFloorTableOpsResultV1.Recorded>(LocalFloorTableOpsCodec.decodeResult(seatReply.result)).table.checks.map { it.orderId },
            )
            assertEquals(1L, f.aggregateKindCount(LocalFloorTableOpsCodec.KIND), "Expected exactly one floor-table aggregate row")
            assertEquals(0L, f.aggregateKindCount("sales.floor-check-assignment"), "Pre-#524 compatible writes must not require a separate check-assignment index row")

            val splitOp = op()
            val splitReply = applied(
                f.execute(
                    LocalFloorTableOpsCodec.command(
                        splitOp,
                        LocalFloorTableOpsRequestV1.SplitCheck(tableA, Revision(0), order1, order2, listOf(p2)),
                    ),
                ),
            )
            assertEquals(
                listOf(order1, order2),
                assertIs<LocalFloorTableOpsResultV1.Recorded>(LocalFloorTableOpsCodec.decodeResult(splitReply.result)).table.checks.map { it.orderId },
            )
            assertEquals(0L, f.aggregateKindCount("sales.floor-check-assignment"))

            // Add a third portion after seating and assign it to Seat 2 to verify live-portion AssignSeat + replay compatibility.
            val p3 = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                order1, readOrder(f, order1).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(p3, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val assignAdded = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.AssignSeat(tableA, Revision(1), order1, 2, "Guest 2", p3)),
            ).table
            assertEquals(listOf(p1, p3).sortedBy { it.value }, assignAdded.checks.single { it.orderId == order1 }.portionIds.sortedBy { it.value })

            // 2. Cold reopen verifies every committed pre-#524-format SeatGuests/SplitCheck/AssignSeat with zero assignment index rows.
            f.reopen()
            val reopenedTableA = readFloor(f, tableA)
            assertEquals(LocalTableOccupancyStateV1.SEATED, reopenedTableA.occupancy)
            assertEquals(listOf(order1, order2), reopenedTableA.checks.map { it.orderId })
            assertEquals(listOf(p1, p3).sortedBy { it.value }, reopenedTableA.checks.single { it.orderId == order1 }.portionIds.sortedBy { it.value })
            assertEquals(listOf(p2), reopenedTableA.checks.single { it.orderId == order2 }.portionIds)

            // 3. Reopened store with zero check-assignment rows MUST still refuse seating either order1 or split order2 on tableB!
            val dualOriginal = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SeatGuests(tableB, null, floorId, order1, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(p1, p3)),
            )
            assertFalse(dualOriginal.committed, "Pre-upgrade seated check must be refused on a second table")
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED),
                LocalFloorTableOpsCodec.decodeResult(dualOriginal.result),
            )
            val dualSplit = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SeatGuests(tableB, null, floorId, order2, Currency.EGP, LocalSalesChannel.DINE_IN, 1, listOf(p2)),
            )
            assertFalse(dualSplit.committed, "Pre-upgrade split check must be refused on a second table")
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED),
                LocalFloorTableOpsCodec.decodeResult(dualSplit.result),
            )
            assertEquals(
                LocalFloorTableOpsReadResultV1.NotFound,
                LocalFloorTableOpsCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalFloorTableOpsCodec.read(tableB))).payload),
            )

            // 4. Second cold reopen confirms recorded CHECK_ALREADY_SEATED rejections also pass historical rejection verification!
            f.reopen()
            assertEquals(listOf(order1, order2), readFloor(f, tableA).checks.map { it.orderId })
            assertEquals(
                LocalFloorTableOpsReadResultV1.NotFound,
                LocalFloorTableOpsCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalFloorTableOpsCodec.read(tableB))).payload),
            )
        } finally {
            f.close()
        }
    }

    @Test
    fun pre524PartialSeatAndSplitUpgradeSurvivesReopenAndHydratesLivePortions(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(station)
        try {
            // Seed database with exact pre-#522/#524 historical writer: optional order on SeatGuests
            // (as exercised by #520), partial seating subset, and split removing moved portion from the table subset.
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalFloorTableOpsCodec.COMMAND) {
                            LocalFloorTableOpsHandler(
                                registry.stock,
                                FloorReplayCompatibility(
                                    legacyPartialTableProjection = true,
                                    legacyPre522OptionalOrder = true,
                                ),
                            )
                        } else handler
                    }
                },
            )
            val m = prepareDineInMenu(f, station)
            val floorId = id()
            val tableA = id()
            val tableB = id()
            val order1 = id()
            val order2 = id()
            val order3 = id()
            val (pA, pB, pC) = listOf(id(), id(), id()).sortedBy { it.value }

            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(order1, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table A")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                order1, readOrder(f, order1).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(pA, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(pB, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                    LocalFoodPortionSelectionV1(pC, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )

            // Pre-#524 partial seating [A, B] of 3-portion order [A, B, C] -> stored table check has [A, B].
            val legacySeat = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.SeatGuests(tableA, null, floorId, order1, Currency.EGP, LocalSalesChannel.DINE_IN, 3, listOf(pA, pB))),
            ).table
            assertEquals(listOf(pA, pB), legacySeat.checks.single().portionIds)

            // Pre-#524 split moving [B] -> stored table check has [A], while Food order has [A, C]!
            val legacySplit = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.SplitCheck(tableA, Revision(0), order1, order2, listOf(pB))),
            ).table
            assertEquals(listOf(pA), legacySplit.checks.single { it.orderId == order1 }.portionIds)
            assertEquals(listOf(pB), legacySplit.checks.single { it.orderId == order2 }.portionIds)
            assertEquals(listOf(pA, pC), readOrder(f, order1).portions.map { it.portionId })
            assertEquals(0L, f.aggregateKindCount("sales.floor-check-assignment"))

            // Pre-#524 rejected split: omitted portion [C] + existing Food order target -> recorded PORTION_NOT_FOUND
            // (not TARGET_CHECK_ALREADY_EXISTS). Must verify identically on cold reopen!
            val existingOtherOrder = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(existingOtherOrder, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table X")),
                        ),
                    ),
                ),
            )
            val pre524RejectedSplit = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SplitCheck(tableA, Revision(1), order1, existingOtherOrder, listOf(pC)),
            )
            assertFalse(pre524RejectedSplit.committed)
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.PORTION_NOT_FOUND),
                LocalFloorTableOpsCodec.decodeResult(pre524RejectedSplit.result),
            )

            // Exact pre-#522 (#520) sequence: SeatGuests commits for a nonexistent orderId (recording CurrentAbsent
            // order evidence and no orderResource), followed by rejected SplitCheck returning CHECK_NOT_FOUND.
            val fakeTable = id(); val fakeOrder = id(); val fakeP1 = id(); val fakeP2 = id()
            val pre522FakeSeat = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.SeatGuests(fakeTable, null, floorId, fakeOrder, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(fakeP1, fakeP2))),
            ).table
            assertEquals(listOf(fakeP1, fakeP2), pre522FakeSeat.checks.single().portionIds)
            val pre522ProjOnlySplit = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SplitCheck(fakeTable, Revision(0), fakeOrder, id(), listOf(fakeP2)),
            )
            assertFalse(pre522ProjOnlySplit.committed)
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND),
                LocalFloorTableOpsCodec.decodeResult(pre522ProjOnlySplit.result),
            )

            // Cold reopen on UNMODIFIED production handlers + LocalFloorTableOpsCompositeVerifier!
            f.reopen()
            // Live read hydrates authoritative Food order portions [A, C] on order1, and preserves the pre-#522 table!
            val upgradedTableA = readFloor(f, tableA)
            assertEquals(listOf(order1, order2), upgradedTableA.checks.map { it.orderId })
            assertEquals(listOf(pA, pC), upgradedTableA.checks.single { it.orderId == order1 }.portionIds)
            assertEquals(listOf(pB), upgradedTableA.checks.single { it.orderId == order2 }.portionIds)
            assertEquals(listOf(fakeOrder), readFloor(f, fakeTable).checks.map { it.orderId })

            // Live SeatGuests against a nonexistent order MUST still be REFUSED with CHECK_NOT_FOUND!
            val liveMissingOrderSeat = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SeatGuests(id(), null, floorId, id(), Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(id())),
            )
            assertFalse(liveMissingOrderSeat.committed)
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_NOT_FOUND),
                LocalFloorTableOpsCodec.decodeResult(liveMissingOrderSeat.result),
            )

            // Releasing the pre-#522 table works cleanly on the upgraded store and survives another cold reopen!
            assertEquals(
                LocalTableOccupancyStateV1.AVAILABLE,
                assertIs<LocalFloorTableOpsResultV1.Recorded>(
                    execFloor(f, LocalFloorTableOpsRequestV1.ReleaseTable(fakeTable, Revision(0), markCleanAvailable = true)),
                ).table.occupancy,
            )

            // Upgraded store refuses dual-table seating of BOTH pre-#524 seated check and split check!
            val dual1 = execFloorRaw(f, LocalFloorTableOpsRequestV1.SeatGuests(tableB, null, floorId, order1, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(pA, pC)))
            assertFalse(dual1.committed)
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED), LocalFloorTableOpsCodec.decodeResult(dual1.result))
            val dual2 = execFloorRaw(f, LocalFloorTableOpsRequestV1.SeatGuests(tableB, null, floorId, order2, Currency.EGP, LocalSalesChannel.DINE_IN, 1, listOf(pB)))
            assertFalse(dual2.committed)
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED), LocalFloorTableOpsCodec.decodeResult(dual2.result))

            // Splitting the omitted portion [C] off order1 works cleanly after upgrade and survives another reopen!
            val postUpgradeSplit = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.SplitCheck(tableA, Revision(1), order1, order3, listOf(pC))),
            ).table
            assertEquals(listOf(order1, order2, order3), postUpgradeSplit.checks.map { it.orderId })
            assertEquals(listOf(pA), postUpgradeSplit.checks.single { it.orderId == order1 }.portionIds)
            assertEquals(listOf(pC), postUpgradeSplit.checks.single { it.orderId == order3 }.portionIds)
            f.reopen()
            assertEquals(listOf(order1, order2, order3), readFloor(f, tableA).checks.map { it.orderId })
        } finally {
            f.close()
        }
    }

    @Test
    fun pr524CheckAssignmentHistoryUpgradeSurvivesReopenAndRefusesDualTableSeating(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(station)
        try {
            // Seed database with exact merged PR #524 (bb6b6a7ef) historical writer emitting sales.floor-check-assignment rows & claims
            // AND hydrating Food order portions + orderResource on every AssignSeat!
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalFloorTableOpsCodec.COMMAND) {
                            LocalFloorTableOpsHandler(
                                registry.stock,
                                FloorReplayCompatibility(
                                    legacyPr524CheckAssignment = true,
                                    legacyPr524AssignSeatOrderHydration = true,
                                ),
                            )
                        } else handler
                    }
                },
            )
            val m = prepareDineInMenu(f, station)
            val floorId = id()
            val tableA = id()
            val tableB = id()
            val order1 = id()
            val order2 = id()
            val (pA, pB) = listOf(id(), id()).sortedBy { it.value }

            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(order1, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table A")),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                order1, readOrder(f, order1).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(pA, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )

            // #524 SeatGuests with [pA], then add pB to Food order, then #524 AssignSeat(pA) -> writes [pA, pB] + orderResource!
            execFloor(f, LocalFloorTableOpsRequestV1.SeatGuests(tableA, null, floorId, order1, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(pA)))
            assertEquals(1L, f.aggregateKindCount("sales.floor-check-assignment"))
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                order1, readOrder(f, order1).summary.revision, m.catalogRevision,
                                listOf(
                                    LocalFoodPortionSelectionV1(pB, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val pr524Assign = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.AssignSeat(tableA, Revision(0), order1, 1, "Guest 1", pA)),
            ).table
            assertEquals(listOf(pA, pB), pr524Assign.checks.single().portionIds.sortedBy { it.value })
            execFloor(f, LocalFloorTableOpsRequestV1.SplitCheck(tableA, Revision(1), order1, order2, listOf(pB)))
            assertEquals(2L, f.aggregateKindCount("sales.floor-check-assignment"))

            // Cold reopen on UNMODIFIED production handlers + LocalFloorTableOpsCompositeVerifier!
            f.reopen()
            val upgradedTableA = readFloor(f, tableA)
            assertEquals(listOf(order1, order2), upgradedTableA.checks.map { it.orderId })

            // Upgraded store refuses dual-table seating of BOTH #524-seated checks on tableB!
            val dual1 = execFloorRaw(f, LocalFloorTableOpsRequestV1.SeatGuests(tableB, null, floorId, order1, Currency.EGP, LocalSalesChannel.DINE_IN, 2, listOf(pA)))
            assertFalse(dual1.committed)
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED), LocalFloorTableOpsCodec.decodeResult(dual1.result))
            val dual2 = execFloorRaw(f, LocalFloorTableOpsRequestV1.SeatGuests(tableB, null, floorId, order2, Currency.EGP, LocalSalesChannel.DINE_IN, 1, listOf(pB)))
            assertFalse(dual2.committed)
            assertEquals(LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHECK_ALREADY_SEATED), LocalFloorTableOpsCodec.decodeResult(dual2.result))

            // Post-upgrade MergeChecks on unmodified production code succeeds without emitting new check-assignment rows, and survives another reopen!
            val merged = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.MergeChecks(tableA, Revision(2), order2, order1)),
            ).table
            assertEquals(listOf(order1), merged.checks.map { it.orderId })
            assertEquals(listOf(pA, pB), merged.checks.single().portionIds.sortedBy { it.value })
            assertEquals(2L, f.aggregateKindCount("sales.floor-check-assignment"))

            f.reopen()
            assertEquals(listOf(order1), readFloor(f, tableA).checks.map { it.orderId })
            assertEquals(
                LocalFloorTableOpsReadResultV1.NotFound,
                LocalFloorTableOpsCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalFloorTableOpsCodec.read(tableB))).payload),
            )
        } finally {
            f.close()
        }
    }

    /**
     * Regression test for multi-portion `SendReserved` original-proof revision ordering:
     * `FoodStockOriginalProof.sendSelected` receives retained `stock.issueIntents` in `stockIntentId`
     * SHA-256 hash order, which differs from `request.portionIds` order with probability `1 - 1/n!`.
     * Calling `afterFood(...)` (and `acquire(...)`) in `selected` order ensures `SendReserved`
     * re-verification reproduces the exact writer `financialResult` revision list and result hash.
     */
    @Test
    fun multiPortionSendReservedProofMatchesWriterRevisionOrderAcrossHashOrderings(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(stationId = station)
        var ownerSession: BranchUiSession? = null
        try {
            f.install()
            val m = prepareDineInMenu(f, station)
            val owner = f.uiOwner().also { ownerSession = it }

            suspend fun createCollectAndSendReservedSixPortions(label: String, reversePortionOrder: Boolean): Pair<DomainId, List<DomainId>> {
                val orderId = id()
                val portions = List(6) { id() }.let { list ->
                    if (reversePortionOrder) list.sortedByDescending { it.value } else list.sortedBy { it.value }
                }
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtected(
                                LocalFoodDraftCreateV1(orderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, label)),
                            ),
                        ),
                    ),
                )
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                                LocalFoodRequestV1.Add(
                                    orderId, readOrder(f, orderId).summary.revision, m.catalogRevision,
                                    portions.sortedBy { it.value }.map { portionId ->
                                        LocalFoodPortionSelectionV1(portionId, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0))
                                    },
                                ),
                            ),
                        ),
                    ),
                )
                val collectionId = collectAndFinalizeCash(f, owner, m.cash, orderId, money(6L * 11_400L))
                assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, collectionId).status)

                val sendReply = applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Financial(
                                LocalFoodFinancialRequestV1.SendReserved(
                                    orderId,
                                    readOrder(f, orderId).summary.revision,
                                    collectionId,
                                    readCollection(f, collectionId).collectionDomainRevision,
                                    portions,
                                ),
                            ),
                        ),
                    ),
                )
                val decoded = LocalFoodFinancialCodecV1.result(sendReply.result)
                assertEquals("food.reserved.sent", decoded.code)
                val portionRevisions = decoded.revisions.filter { it.kind == LocalFoodProfileV1.PORTION }.map { it.id }
                assertEquals(portions, portionRevisions, "$label: SendReserved result revisions must preserve request.portionIds order")
                return orderId to portions
            }

            val (order1, portions1) = createCollectAndSendReservedSixPortions("Table SR-1", reversePortionOrder = false)
            val (order2, portions2) = createCollectAndSendReservedSixPortions("Table SR-2", reversePortionOrder = true)

            // Cold reopen + post-reopen read and station START forces FoodStockOriginalProof.sendReserved verification!
            ownerSession?.close()
            ownerSession = null
            f.reopen()

            for ((orderId, portions) in listOf(order1 to portions1, order2 to portions2)) {
                val detail = readOrder(f, orderId)
                assertEquals(6, detail.portions.size)
                assertTrue(detail.portions.all { it.preparation.status == FoodPreparationStatus.QUEUED })
                val firstPortion = portions.first()
                val pRev = detail.portions.single { it.portionId == firstPortion }.preparation.revision
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Preparation(
                                LocalFoodRequestV1.Station(
                                    orderId, detail.summary.revision, firstPortion, pRev, m.station, LocalFoodStationActionV1.START,
                                ),
                            ),
                        ),
                    ),
                )
                val afterStart = readOrder(f, orderId)
                assertEquals(
                    FoodPreparationStatus.PREPARING,
                    afterStart.portions.single { it.portionId == firstPortion }.preparation.status,
                )
            }
        } finally {
            runCatching { ownerSession?.close() }
            f.close()
        }
    }

    @Test
    fun unsortedMultiPortionQuotedAndRoutedAddCollectAndReopenCleanly(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(stationId = station)
        var ownerSession: BranchUiSession? = null
        try {
            f.install()
            val m = prepareDineInMenu(f, station)
            val owner = f.uiOwner().also { ownerSession = it }

            fun unsortedPair(): Pair<DomainId, DomainId> {
                val sorted = listOf(id(), id()).sortedBy { it.value }
                return sorted[1] to sorted[0] // (high, low) strictly descending
            }

            fun selection(portionId: DomainId): LocalFoodPortionSelectionV1 =
                LocalFoodPortionSelectionV1(portionId, m.output, m.recipeId, Revision(1), m.choice, emptyList(), Quantity(m.each, 1, 0))

            // 1. Unsorted ActivityProtectedQuotedAdd -> Send -> BeginCollection -> FinalizePaid
            val orderA = id()
            val (aHigh, aLow) = unsortedPair()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderA, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table U-A")),
                        ),
                    ),
                ),
            )
            val addAReply = applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderA, readOrder(f, orderA).summary.revision, m.catalogRevision,
                                listOf(selection(aHigh), selection(aLow)),
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(
                listOf(aHigh, aLow),
                LocalFoodCodecV1.result(addAReply.result).portions.map { it.portionId },
                "FQADD2-004: typed result must retain request.portions input order",
            )
            assertEquals(
                listOf(aLow, aHigh),
                readOrder(f, orderA).portions.map { it.portionId },
                "Stored order portionIds must use canonical ascending batch order matching FoodFinancialQuote.portionIds",
            )
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Send(orderA, readOrder(f, orderA).summary.revision, listOf(aHigh, aLow)),
                        ),
                    ),
                ),
            )
            val colA = collectAndFinalizeCash(f, owner, m.cash, orderA, money(22_800))
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colA).status)

            // 2. Unsorted ActivityProtectedQuotedAdd (unsent) -> BeginCollection -> FinalizePaid -> SendReserved
            val orderB = id()
            val (bHigh, bLow) = unsortedPair()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderB, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table U-B")),
                        ),
                    ),
                ),
            )
            val addBReply = applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderB, readOrder(f, orderB).summary.revision, m.catalogRevision,
                                listOf(selection(bHigh), selection(bLow)),
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(listOf(bHigh, bLow), LocalFoodCodecV1.result(addBReply.result).portions.map { it.portionId })
            val colB = collectAndFinalizeCash(f, owner, m.cash, orderB, money(22_800))
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colB).status)
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Financial(
                            LocalFoodFinancialRequestV1.SendReserved(
                                orderB, readOrder(f, orderB).summary.revision, colB,
                                readCollection(f, colB).collectionDomainRevision, listOf(bHigh, bLow),
                            ),
                        ),
                    ),
                ),
            )

            // 3. Multi-batch unsorted routed ActivityProtectedAdd (two unsorted batches) -> BeginCollection -> FinalizePaid
            val orderC = id()
            val (cHigh1, cLow1) = unsortedPair()
            val (cHigh2, cLow2) = unsortedPair()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderC, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table U-C")),
                        ),
                    ),
                ),
            )
            val addC1Reply = applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedAdd(
                            LocalFoodRequestV1.Add(
                                orderC, readOrder(f, orderC).summary.revision, m.catalogRevision,
                                listOf(selection(cHigh1), selection(cLow1)),
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(listOf(cHigh1, cLow1), LocalFoodCodecV1.result(addC1Reply.result).portions.map { it.portionId })
            val addC2Reply = applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedAdd(
                            LocalFoodRequestV1.Add(
                                orderC, readOrder(f, orderC).summary.revision, m.catalogRevision,
                                listOf(selection(cHigh2), selection(cLow2)),
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(listOf(cHigh2, cLow2), LocalFoodCodecV1.result(addC2Reply.result).portions.map { it.portionId })
            val expectedOrderCReadOrder = listOf(cLow1, cHigh1, cLow2, cHigh2).sortedBy { it.value }
            assertEquals(expectedOrderCReadOrder, readOrder(f, orderC).portions.map { it.portionId })
            val colC = collectAndFinalizeCash(f, owner, m.cash, orderC, money(45_600))
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colC).status)

            // 4. Cold native reopen proves every unsorted-portion order, collection, and SendReserved history event!
            ownerSession?.close()
            ownerSession = null
            f.reopen()

            for ((orderId, expectedIds, colId) in listOf(
                Triple(orderA, listOf(aLow, aHigh), colA),
                Triple(orderB, listOf(bLow, bHigh), colB),
                Triple(orderC, expectedOrderCReadOrder, colC),
            )) {
                val detail = readOrder(f, orderId)
                assertEquals(expectedIds, detail.portions.map { it.portionId })
                assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, readCollection(f, colId).status)
            }
        } finally {
            runCatching { ownerSession?.close() }
            f.close()
        }
    }
}
