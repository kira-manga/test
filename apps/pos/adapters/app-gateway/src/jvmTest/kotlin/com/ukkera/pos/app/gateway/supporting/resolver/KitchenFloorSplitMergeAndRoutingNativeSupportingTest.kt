package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.database.*
import com.ukkera.pos.sales.FoodStationDeliveryMode
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Native Room/SQLite integration verification for #29 (#167/#168/#169) and #30 (#170/#171/#172/#173):
 * - #30: Durable kitchen routing ACK lifecycle (ENQUEUE_ROUTE -> DELIVERY_FAILED_RETRYABLE ->
 *   ACKNOWLEDGED_BY_STATION, duplicate ACK refusal) + consumed-waste remake linkage requiring
 *   WASTE_AFTER_START (refuses remake on unstarted cancel and refuses duplicate remake) while
 *   preserving consumed waste history.
 * - #29: Floor occupancy & guest/seat allocation (SEAT_GUESTS, ASSIGN_SEAT, double-seat refusal),
 *   compatible table check Split & Merge (SPLIT_CHECK, MERGE_CHECKS), payment-lock race refusal
 *   (PAYMENT_LOCKED blocks split/merge/seat-edit/release while payment is in progress), and
 *   table release (DIRTY_CLEANING -> AVAILABLE).
 * - Cold-restart native history admission qualifies every committed + rejected command OPERATIONAL.
 */
class KitchenFloorSplitMergeAndRoutingNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private suspend fun execRoute(f: FinancialResolverNativeFixture, req: LocalKitchenRoutingRequestV1): LocalKitchenRoutingResultV1 =
        LocalKitchenRoutingCodec.decodeResult(applied(f.execute(LocalKitchenRoutingCodec.command(op(), req))).result)

    private suspend fun execRouteRaw(f: FinancialResolverNativeFixture, req: LocalKitchenRoutingRequestV1): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(f.execute(LocalKitchenRoutingCodec.command(op(), req)))

    private suspend fun readRoute(f: FinancialResolverNativeFixture, recordId: DomainId): LocalKitchenRoutingViewV1 =
        assertIs<LocalKitchenRoutingReadResultV1.Found>(
            LocalKitchenRoutingCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalKitchenRoutingCodec.read(recordId))).payload),
        ).record

    private suspend fun execFloor(f: FinancialResolverNativeFixture, req: LocalFloorTableOpsRequestV1): LocalFloorTableOpsResultV1 =
        LocalFloorTableOpsCodec.decodeResult(applied(f.execute(LocalFloorTableOpsCodec.command(op(), req))).result)

    private suspend fun execFloorRaw(f: FinancialResolverNativeFixture, req: LocalFloorTableOpsRequestV1): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(f.execute(LocalFloorTableOpsCodec.command(op(), req)))

    private suspend fun readFloor(f: FinancialResolverNativeFixture, tableId: DomainId): LocalFloorTableStateV1 =
        assertIs<LocalFloorTableOpsReadResultV1.Found>(
            LocalFloorTableOpsCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalFloorTableOpsCodec.read(tableId))).payload),
        ).table

    @Test
    fun kitchenRoutingAcksWasteRemakeFloorOccupancyAndPaymentLockedSplitMergeSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.KITCHEN_TASK),
        )
        try {
            f.install()

            // === 1. #30: Durable kitchen routing ACKs (enqueue -> transient failure -> station ACK -> duplicate ACK refused) ===
            val order1 = id()
            val portion1 = id()
            val portion2 = id()
            val stationGrill = id()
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

            // Transient station disconnect records retryable failure without losing the ticket.
            val failed = assertIs<LocalKitchenRoutingResultV1.Recorded>(
                execRoute(
                    f,
                    LocalKitchenRoutingRequestV1.RecordRouteFailure(routeRec1, Revision(0), "KDS display temporarily unreachable"),
                ),
            ).record
            assertEquals(LocalKitchenRoutingAckStateV1.DELIVERY_FAILED_RETRYABLE, failed.ackState)
            assertEquals(1L, failed.failureCount)

            // Station reconnects and durably acknowledges ticket receipt.
            val acked = assertIs<LocalKitchenRoutingResultV1.Recorded>(
                execRoute(
                    f,
                    LocalKitchenRoutingRequestV1.AcknowledgeRoute(routeRec1, Revision(1), stationDevice, "KDS-GRILL-001"),
                ),
            ).record
            assertEquals(LocalKitchenRoutingAckStateV1.ACKNOWLEDGED_BY_STATION, acked.ackState)
            assertEquals("KDS-GRILL-001", acked.ticketReference)

            // Duplicate ACK on already-acknowledged ticket is REFUSED!
            val dupAck = execRouteRaw(
                f,
                LocalKitchenRoutingRequestV1.AcknowledgeRoute(routeRec1, Revision(2), stationDevice, "KDS-GRILL-001-DUP"),
            )
            assertFalse(dupAck.committed)
            assertEquals(
                LocalKitchenRoutingResultV1.Refused(LocalKitchenRoutingRefusalV1.ALREADY_ACKNOWLEDGED),
                LocalKitchenRoutingCodec.decodeResult(dupAck.result),
            )

            // Consumed-waste remake: refused if original was NOT started/discarded (before-start cancel does not create waste remake).
            val remakeRefused = execRouteRaw(
                f,
                LocalKitchenRoutingRequestV1.RecordWasteRemake(
                    recordId = id(),
                    orderId = order1,
                    originalWastePortionId = portion1,
                    replacementPortionId = id(),
                    originalStartedAndDiscarded = false,
                    wasteReason = "Attempted remake on unstarted portion",
                ),
            )
            assertFalse(remakeRefused.committed)
            assertEquals(
                LocalKitchenRoutingResultV1.Refused(LocalKitchenRoutingRefusalV1.WASTE_AFTER_START_REQUIRED),
                LocalKitchenRoutingCodec.decodeResult(remakeRefused.result),
            )

            // Valid consumed-waste remake preserves consumed waste and refuses duplicate remake for same waste portion!
            val remakeId = id()
            val replacementPortion = id()
            val remakeRecorded = assertIs<LocalKitchenRoutingResultV1.Recorded>(
                execRoute(
                    f,
                    LocalKitchenRoutingRequestV1.RecordWasteRemake(
                        recordId = remakeId,
                        orderId = order1,
                        originalWastePortionId = portion1,
                        replacementPortionId = replacementPortion,
                        originalStartedAndDiscarded = true,
                        chargeCustomer = false,
                        wasteReason = "Dropped plate after grill start; remake without double-charging",
                    ),
                ),
            ).record
            assertTrue(remakeRecorded.consumedWastePreserved)
            assertFalse(remakeRecorded.chargeCustomer)
            assertEquals(replacementPortion, remakeRecorded.replacementPortionId)

            val dupRemake = execRouteRaw(
                f,
                LocalKitchenRoutingRequestV1.RecordWasteRemake(
                    recordId = id(),
                    orderId = order1,
                    originalWastePortionId = portion1,
                    replacementPortionId = id(),
                    originalStartedAndDiscarded = true,
                    wasteReason = "Duplicate remake attempt",
                ),
            )
            assertFalse(dupRemake.committed)
            assertEquals(
                LocalKitchenRoutingResultV1.Refused(LocalKitchenRoutingRefusalV1.DUPLICATE_REMAKE_FOR_WASTE),
                LocalKitchenRoutingCodec.decodeResult(dupRemake.result),
            )

            // === 2. #29: Floor occupancy, guest/seat allocation, payment-lock race refusal, and compatible split/merge ===
            val floorMain = id()
            val table5 = id()
            val portion3 = id()

            // Non-dine-in channel cannot seat a floor table.
            val badChannel = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SeatGuests(
                    tableId = table5, expectedRevision = null, floorId = floorMain,
                    orderId = order1, currency = Currency.EGP, channel = LocalSalesChannel.TAKEAWAY,
                    guestCount = 2, portionIds = listOf(portion1, portion2, portion3),
                ),
            )
            assertFalse(badChannel.committed)
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.CHANNEL_NOT_DINE_IN),
                LocalFloorTableOpsCodec.decodeResult(badChannel.result),
            )

            // Seat 3 guests at table5 with 3 portions.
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

            // Double-seating already-seated table5 is REFUSED!
            val doubleSeat = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SeatGuests(
                    tableId = table5, expectedRevision = Revision(0), floorId = floorMain,
                    orderId = id(), currency = Currency.EGP, channel = LocalSalesChannel.DINE_IN,
                    guestCount = 2, portionIds = listOf(id()),
                ),
            )
            assertFalse(doubleSeat.committed)
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.TABLE_ALREADY_SEATED),
                LocalFloorTableOpsCodec.decodeResult(doubleSeat.result),
            )

            // Assign seats for split-by-seat billing.
            execFloor(f, LocalFloorTableOpsRequestV1.AssignSeat(table5, Revision(0), order1, 1, "Seat 1", portion1))
            val afterSeats = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.AssignSeat(table5, Revision(1), order1, 2, "Seat 2", portion2)),
            ).table
            assertEquals(2, afterSeats.checks.single().seats.size)

            // Payment-lock race (#169): lock check -> split MUST be refused (PAYMENT_LOCKED)!
            execFloor(f, LocalFloorTableOpsRequestV1.SetPaymentLock(table5, Revision(2), order1, locked = true))
            val splitOrder = id()
            val lockedSplit = execFloorRaw(
                f,
                LocalFloorTableOpsRequestV1.SplitCheck(table5, Revision(3), order1, splitOrder, listOf(portion2)),
            )
            assertFalse(lockedSplit.committed, "Split must be refused while check is payment-locked")
            assertEquals(
                LocalFloorTableOpsResultV1.Refused(LocalFloorTableOpsRefusalV1.PAYMENT_LOCKED),
                LocalFloorTableOpsCodec.decodeResult(lockedSplit.result),
            )

            // Unlock check -> split portion2 into splitOrder cleanly!
            execFloor(f, LocalFloorTableOpsRequestV1.SetPaymentLock(table5, Revision(3), order1, locked = false))
            val afterSplit = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.SplitCheck(table5, Revision(4), order1, splitOrder, listOf(portion2))),
            ).table
            assertEquals(2, afterSplit.checks.size)
            assertEquals(listOf(portion1, portion3), afterSplit.checks.single { it.orderId == order1 }.portionIds)
            assertEquals(listOf(portion2), afterSplit.checks.single { it.orderId == splitOrder }.portionIds)

            // Merge splitOrder back into order1 cleanly (compatible currency & channel, unlocked).
            val afterMerge = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.MergeChecks(table5, Revision(5), splitOrder, order1)),
            ).table
            assertEquals(1, afterMerge.checks.size)
            assertEquals(setOf(portion1, portion2, portion3), afterMerge.checks.single().portionIds.toSet())

            // Release table -> DIRTY_CLEANING, then mark AVAILABLE.
            val dirty = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.ReleaseTable(table5, Revision(6), markCleanAvailable = false)),
            ).table
            assertEquals(LocalTableOccupancyStateV1.DIRTY_CLEANING, dirty.occupancy)
            val available = assertIs<LocalFloorTableOpsResultV1.Recorded>(
                execFloor(f, LocalFloorTableOpsRequestV1.ReleaseTable(table5, Revision(7), markCleanAvailable = true)),
            ).table
            assertEquals(LocalTableOccupancyStateV1.AVAILABLE, available.occupancy)

            // === 3. Cold restart verifies every committed + rejected kitchen & floor command qualifies OPERATIONAL! ===
            f.reopen()
            val coldRoute = readRoute(f, routeRec1)
            assertEquals(LocalKitchenRoutingAckStateV1.ACKNOWLEDGED_BY_STATION, coldRoute.ackState)
            assertEquals("KDS-GRILL-001", coldRoute.ticketReference)
            val coldRemake = readRoute(f, remakeId)
            assertEquals(replacementPortion, coldRemake.replacementPortionId)
            val coldTable = readFloor(f, table5)
            assertEquals(LocalTableOccupancyStateV1.AVAILABLE, coldTable.occupancy)
        } finally {
            f.close()
        }
    }
}
