package com.ukkera.pos.inventory

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Self-authored domain checks, NOT independent. R-IVT-03 numbers remain unchanged. */
class InterBranchTransferTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private fun operation(n: Int) = OperationId(id(n).value)
    private val source = InterBranchTransferMaster(id(1), id(2), id(3), id(4), Revision(1))
    private val destination = source.copy(branchId = id(5), assignmentId = id(6))
    private val route = InterBranchTransferRoute(source, destination)
    private fun units(n: Long, scale: Int = 0) = Quantity(id(7), n, scale)
    private fun egp(minor: Long) = Money(Currency.EGP, minor)
    private val dispatch = InterBranchTransferDispatch(id(8), operation(9), route, id(10), id(11),
        id(12), null, null, null, null, units(10), egp(25_000))

    @Test
    fun partialReceiptsKeepTheExactShortageInTransitUntilSourceResolution() {
        val origin = InterBranchTransferState.fromDispatch(dispatch)
        val first = origin.receipt(destination, Revision(0), operation(20), units(3), finalReceipt = false)
        val destinationCut = origin.applyReceipt(destination, first)
        val final = destinationCut.receipt(destination, Revision(1), operation(21), units(5), finalReceipt = true)
        val sourceCut = InterBranchTransferState.fromDispatch(dispatch)
            .applyReceipt(destination, first)
            .applyReceipt(destination, final)
        assertEquals(egp(7_500), first.acceptedValue)
        assertEquals(egp(12_500), final.acceptedValue)
        assertEquals(units(8), sourceCut.accepted)
        assertEquals(egp(20_000), sourceCut.acceptedValue)
        assertEquals(units(2), sourceCut.inTransit)
        assertEquals(egp(5_000), sourceCut.inTransitValue)
        assertNull(sourceCut.recordedLoss)

        val settled = sourceCut.confirmLoss(source, final.operationId, operation(22), id(23), "transfer.confirmed_loss")
        assertEquals(units(0), settled.inTransit)
        assertEquals(egp(0), settled.inTransitValue)
        assertEquals(units(2), settled.recordedLoss?.quantity)
        assertEquals(egp(5_000), settled.recordedLoss?.carryingValue)
        assertEquals(egp(20_000), settled.acceptedValue)
        assertFailsWith<InventoryRejection> {
            settled.confirmLoss(source, final.operationId, operation(24), id(25), "transfer.confirmed_loss")
        }
    }

    @Test
    fun committedShortageReplaysOnlyAgainstItsExactFinalReceiptAndTransit() {
        val originalDispatch = InterBranchTransferState.fromDispatch(dispatch)
        val receipt = originalDispatch.receipt(destination, Revision(0), operation(20), units(8), finalReceipt = true)
        val received = originalDispatch.applyReceipt(destination, receipt)
        val original = checkNotNull(
            received.confirmLoss(source, receipt.operationId, operation(21), id(22), "transfer.confirmed_loss").recordedLoss,
        )

        val reopened = InterBranchTransferState.fromDispatch(dispatch).applyReceipt(destination, receipt)
        val settled = reopened.applyLoss(source, original)
        assertEquals(original, settled.recordedLoss)
        assertEquals(receipt, settled.latestReceipt)
        assertEquals(units(8), settled.accepted)
        assertEquals(egp(20_000), settled.acceptedValue)
        assertEquals(units(0), settled.inTransit)
        assertEquals(egp(0), settled.inTransitValue)
        assertEquals(units(2), reopened.inTransit)
        assertEquals(egp(5_000), reopened.inTransitValue)

        for (changed in listOf(
            original.copy(transferId = id(30)),
            original.copy(dispatchOperationId = operation(30)),
            original.copy(quantity = units(1)),
            original.copy(carryingValue = egp(4_999)),
        )) {
            assertEquals(InventoryFailure.INVALID_ORIGINAL_ALLOCATION, assertFailsWith<InventoryRejection> {
                reopened.applyLoss(source, changed)
            }.failure)
        }
        assertEquals(InventoryFailure.WRONG_SCOPE, assertFailsWith<InventoryRejection> {
            reopened.applyLoss(destination, original)
        }.failure)
        for (state in listOf(originalDispatch, settled)) {
            assertEquals(InventoryFailure.INVALID_STATE, assertFailsWith<InventoryRejection> {
                state.applyLoss(source, original)
            }.failure)
        }
    }

    @Test
    fun partitionOrDuplicateObservationCannotAdvanceAnUnconfirmedPredecessor() {
        val origin = InterBranchTransferState.fromDispatch(dispatch)
        val first = origin.receipt(destination, Revision(0), operation(20), units(3), finalReceipt = false)
        val next = origin.applyReceipt(destination, first)
        val second = next.receipt(destination, Revision(1), operation(21), units(5), finalReceipt = true)
        assertFailsWith<InventoryRejection> { origin.applyReceipt(destination, second) }
        assertFailsWith<InventoryRejection> { next.applyReceipt(destination, first) }
        assertFailsWith<InventoryRejection> {
            next.applyReceipt(destination, second.copy(acceptedValue = egp(12_501)))
        }
        assertFailsWith<InventoryRejection> {
            next.receipt(destination, Revision(0), operation(22), units(5), finalReceipt = true)
        }
        assertFailsWith<InventoryRejection> {
            next.receipt(destination, Revision(1), operation(22), units(8), finalReceipt = true)
        }
        assertEquals(units(10), origin.inTransit)
        assertEquals(units(7), next.inTransit)
    }

    @Test
    fun foreignMasterCannotReceiveAndDestinationCannotSettle() {
        assertFailsWith<InventoryRejection> {
            InterBranchTransferRoute(source, destination.copy(companyId = id(30)))
        }
        assertFailsWith<InventoryRejection> {
            InterBranchTransferRoute(source, destination.copy(organizationId = id(30)))
        }
        val state = InterBranchTransferState.fromDispatch(dispatch)
        for (wrong in listOf(source, destination.copy(assignmentId = id(30)), destination.copy(authorityEpoch = Revision(2)))) {
            assertFailsWith<InventoryRejection> {
                state.receipt(wrong, Revision(0), operation(20), units(8), finalReceipt = true)
            }
        }
        val final = state.receipt(destination, Revision(0), operation(20), units(8), finalReceipt = true)
        val closed = state.applyReceipt(destination, final)
        assertFailsWith<InventoryRejection> {
            closed.confirmLoss(destination, final.operationId, operation(22), id(23), "transfer.confirmed_loss")
        }
        assertFailsWith<InventoryRejection> {
            closed.confirmLoss(source, operation(24), operation(22), id(23), "transfer.confirmed_loss")
        }
        assertFailsWith<InventoryRejection> {
            closed.receipt(destination, Revision(1), operation(22), units(2), finalReceipt = true)
        }
    }

    @Test
    fun fractionalValueConservesTheFinalMinorUnitAndWholeSerialCannotSplit() {
        var state = InterBranchTransferState.fromDispatch(dispatch.copy(quantity = units(3, 1), carryingValue = egp(100)))
        val shares = (1..3).map { part ->
            val next = state.receipt(destination, Revision(part.toLong() - 1), operation(20 + part),
                units(1, 1), finalReceipt = part == 3)
            state = state.applyReceipt(destination, next)
            next.acceptedValue
        }
        assertEquals(listOf(egp(33), egp(34), egp(33)), shares)
        assertEquals(egp(100), state.acceptedValue)
        assertEquals(egp(0), state.inTransitValue)
        val serial = InterBranchTransferState.fromDispatch(dispatch.copy(quantity = units(10, 1), serialId = id(26), serialRegistrationId = id(27)))
        assertFailsWith<InventoryRejection> {
            serial.receipt(destination, Revision(0), operation(20), units(5, 1), finalReceipt = true)
        }
    }
    @Test
    fun carryingValueMovesFromSourcePoolToDestinationPoolAndRemainsConserved() {
        val now = UtcInstant.parseCanonical("2026-10-28T13:00:00Z")
        val sourcePoolKey = StockPoolKey(InventoryScope(source.companyId, source.branchId), dispatch.skuId, dispatch.sourceWarehouseId)
        val sourcePool = InventoryPoolProjection(sourcePoolKey, Revision(1), units(20), egp(50_000), 1)
        val sourcePosition = StockPosition(StockPositionKey(sourcePoolKey, null), units(20))
        val posted = InterBranchTransferPosting.dispatch(route, source, dispatch.transferId, dispatch.operationId,
            dispatch.destinationWarehouseId, InventoryPositionAvailability(sourcePosition, units(3)), sourcePool, Revision(1), units(10), now)
        assertEquals(dispatch, posted.dispatch)
        assertEquals(units(10), posted.sourcePositionAfter.onHand)
        assertEquals(units(10), posted.valuation.after.onHand)
        assertEquals(egp(25_000), posted.valuation.after.carryingValue)

        val receiving = InterBranchTransferState.fromDispatch(posted.dispatch)
        val receipt = receiving.receipt(destination, Revision(0), operation(20), units(8), finalReceipt = true)
        val destinationPoolKey = StockPoolKey(InventoryScope(destination.companyId, destination.branchId),
            dispatch.skuId, dispatch.destinationWarehouseId)
        val destinationPool = InventoryPoolProjection(destinationPoolKey, Revision(1), units(10), egp(40_000), 1)
        val destinationPosition = StockPosition(StockPositionKey(destinationPoolKey, null), units(10))
        val accepted = InterBranchTransferPosting.receive(receiving, destination, receipt, destinationPosition, destinationPool, now)
        val destinationAfter = checkNotNull(accepted.valuation).after
        assertEquals(units(18), accepted.destinationPositionAfter?.onHand)
        assertEquals(egp(60_000), destinationAfter.carryingValue)
        assertEquals(egp(5_000), accepted.stateAfter.inTransitValue)
        assertEquals(egp(90_000), posted.valuation.after.carryingValue + destinationAfter.carryingValue + accepted.stateAfter.inTransitValue)
        assertEquals(units(30), posted.valuation.after.onHand + destinationAfter.onHand + accepted.stateAfter.inTransit)
    }

    @Test
    fun reservedStockAndUnsafeDestinationsAreRefusedWithoutAPosting() {
        val now = UtcInstant.parseCanonical("2026-10-28T13:00:00Z")
        val sourceKey = StockPoolKey(InventoryScope(source.companyId, source.branchId), dispatch.skuId, dispatch.sourceWarehouseId)
        val sourcePool = InventoryPoolProjection(sourceKey, Revision(1), units(20), egp(50_000), 1)
        val selected = InventoryPositionAvailability(StockPosition(StockPositionKey(sourceKey, null), units(20)), units(11))
        assertEquals(InventoryFailure.INSUFFICIENT_STOCK, assertFailsWith<InventoryRejection> {
            InterBranchTransferPosting.dispatch(route, source, dispatch.transferId, dispatch.operationId, dispatch.destinationWarehouseId,
                selected, sourcePool, Revision(1), units(10), now)
        }.failure)
        val state = InterBranchTransferState.fromDispatch(dispatch)
        val receipt = state.receipt(destination, Revision(0), operation(20), units(8), finalReceipt = true)
        val destKey = StockPoolKey(InventoryScope(destination.companyId, destination.branchId), dispatch.skuId, dispatch.destinationWarehouseId)
        val destPool = InventoryPoolProjection(destKey, Revision(1), units(2), egp(5_000), 1)
        val recalled = StockPosition(StockPositionKey(destKey, null), units(2), StockSafety.RECALLED)
        assertEquals(InventoryFailure.UNSAFE_STOCK, assertFailsWith<InventoryRejection> {
            InterBranchTransferPosting.receive(state, destination, receipt, recalled, destPool, now)
        }.failure)
        val allShort = state.receipt(destination, Revision(0), operation(21), units(0), finalReceipt = true)
        val held = InterBranchTransferPosting.receive(state, destination, allShort, recalled, destPool, now)
        assertNull(held.valuation)
        assertNull(held.destinationPositionAfter)
        assertEquals(dispatch.quantity, held.stateAfter.inTransit)
    }

}
