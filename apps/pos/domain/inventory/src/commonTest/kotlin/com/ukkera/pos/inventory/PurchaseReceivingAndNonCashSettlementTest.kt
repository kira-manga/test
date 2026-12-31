package com.ukkera.pos.inventory

import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitConversionRate
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PurchaseReceivingAndNonCashSettlementTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private fun op(n: Int): OperationId = OperationId(id(n).value)
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private val scope = InventoryScope(id(2), id(3))
    private val unit = id(10)
    private val sku = id(20)
    private val wh = id(30)
    private val supplier = id(40)
    private val validFrom = UtcInstant.parseCanonical("2026-10-01T00:00:00Z")
    private val at = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")

    private fun samplePo(inspectionRequired: Boolean = true): PurchaseOrderV1 {
        val units = PurchaseUnitsV1(id(15), unit, unit, 0, null, null, UnitConversionRate.ratio(1, 1))
        val tax = PurchaseTaxV1(id(16), Revision(1), "VAT14", PercentageRate.parse("14"))
        val goods = PurchaseGoodsV1(
            skuId = sku,
            supplierItemReference = "SUP-SKU-01",
            units = units,
            quantity = Quantity(unit, 10, 0),
            unitPrice = UnitPrice.parse(Currency.EGP, "100"),
            discount = PercentageRate.parse("0"),
            tax = tax,
            net = money(100_000),
            taxAmount = money(14_000),
        )
        return PurchaseOrderV1(
            id = id(100),
            supplierId = supplier,
            reference = "PO-2026-001",
            orderDate = BusinessDate(LocalDate(2026, 10, 25)),
            expectedDelivery = BusinessDate(LocalDate(2026, 11, 2)),
            paymentTerms = "NET30",
            validFrom = validFrom,
            validUntil = null,
            lines = listOf(PurchaseOrderLineV1(id(101), wh, PurchaseReceiptCostBasisV1.NET_GOODS_ONLY, inspectionRequired, null, goods)),
            charges = emptyList(),
        )
    }

    @Test
    fun purchaseReceivingEnforcesMandatoryQuarantineInspectionTransitionsAndPayableEligibility() {
        val po = samplePo(inspectionRequired = true)
        var ledger = PurchaseReceivingLedgerState.initial(po)
        assertEquals(PurchaseOrderReceivingStatus.OPEN, ledger.status())

        // Direct RELEASED receipt fails closed when PO line requires inspection
        val badDirect = assertIs<PurchaseTransitionResult.Rejected>(
            PurchaseReceivingInspectionEngine.receive(
                ledger,
                PurchaseReceiptTransitionRequest(
                    id(200), op(201), po.id, at,
                    listOf(PurchaseReceiptLineInput(id(202), po.lines.single().allocationId, Quantity(unit, 10, 0), ReceivingDisposition.RELEASED)),
                ),
            ),
        )
        assertEquals(PurchaseTransitionFailure.INSPECTION_REQUIRED_MUST_QUARANTINE, badDirect.reason)

        // Receive 10 units into QUARANTINE
        val recReq = PurchaseReceiptTransitionRequest(
            id(210), op(211), po.id, at,
            listOf(PurchaseReceiptLineInput(id(212), po.lines.single().allocationId, Quantity(unit, 10, 0), ReceivingDisposition.QUARANTINE)),
        )
        val afterRecv = assertIs<PurchaseTransitionResult.Applied>(PurchaseReceivingInspectionEngine.receive(ledger, recReq))
        assertFalse(afterRecv.idempotentReplay)
        ledger = afterRecv.state
        assertEquals(PurchaseOrderReceivingStatus.RECEIVED_PENDING_INSPECTION, ledger.status())

        // Idempotent retry of same receipt operation succeeds without duplicating
        assertTrue(assertIs<PurchaseTransitionResult.Applied>(PurchaseReceivingInspectionEngine.receive(ledger, recReq)).idempotentReplay)

        // Over-receipt fails closed
        val over = assertIs<PurchaseTransitionResult.Rejected>(
            PurchaseReceivingInspectionEngine.receive(
                ledger,
                PurchaseReceiptTransitionRequest(
                    id(215), op(216), po.id, at,
                    listOf(PurchaseReceiptLineInput(id(217), po.lines.single().allocationId, Quantity(unit, 1, 0), ReceivingDisposition.QUARANTINE)),
                ),
            ),
        )
        assertEquals(PurchaseTransitionFailure.OVER_RECEIPT_EXCEEDS_ORDER_QUANTITY, over.reason)

        // Invoice for 8 units is NOT payable while still quarantined (0 accepted!)
        val inv8Goods = po.lines.single().goods.copy(quantity = Quantity(unit, 8, 0), net = money(80_000), taxAmount = money(11_200))
        val inv8 = PurchaseInvoiceV1(
            id(300), po.id, supplier, "INV-001", BusinessDate(LocalDate(2026, 11, 1)), BusinessDate(LocalDate(2026, 12, 1)), id(301),
            listOf(PurchaseInvoiceLineV1(id(302), po.lines.single().allocationId, inv8Goods)), emptyList(),
        )
        assertTrue(PurchaseReceivingInspectionEngine.eligiblePayableForInvoice(ledger, inv8).isFailure)

        // Inspect: accept/release 8 units, reject/return 1 unit, scrap 1 unit (exact conservation 8 + 1 + 1 == 10!)
        val ev1 = id(401)
        ledger = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.inspect(
                ledger,
                QuarantineInspectionRequest(id(400), op(410), id(210), id(212), ev1, InspectionDecisionKind.ACCEPT_RELEASE, Quantity(unit, 8, 0), at, "qc.pass"),
            ),
        ).state

        // Reusing same inspection evidence ID fails closed
        val dupEv = assertIs<PurchaseTransitionResult.Rejected>(
            PurchaseReceivingInspectionEngine.inspect(
                ledger,
                QuarantineInspectionRequest(id(402), op(411), id(210), id(212), ev1, InspectionDecisionKind.REJECT_RETURN_TO_SUPPLIER, Quantity(unit, 1, 0), at, "qc.reject"),
            ),
        )
        assertEquals(PurchaseTransitionFailure.DUPLICATE_INSPECTION_EVIDENCE, dupEv.reason)

        ledger = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.inspect(
                ledger,
                QuarantineInspectionRequest(id(403), op(412), id(210), id(212), id(404), InspectionDecisionKind.REJECT_RETURN_TO_SUPPLIER, Quantity(unit, 1, 0), at, "qc.reject"),
            ),
        ).state
        ledger = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.inspect(
                ledger,
                QuarantineInspectionRequest(id(405), op(413), id(210), id(212), id(406), InspectionDecisionKind.SCRAP_LOSS, Quantity(unit, 1, 0), at, "qc.scrap"),
            ),
        ).state
        assertEquals(PurchaseOrderReceivingStatus.FULLY_INSPECTED, ledger.status())
        assertEquals(0L, ledger.quarantinedRemainingTotal())

        // Now inv8 (8 accepted units -> 80,000 net + 11,200 tax = 91,200 minor) IS eligible payable!
        assertEquals(money(91_200), PurchaseReceivingInspectionEngine.eligiblePayableForInvoice(ledger, inv8).getOrThrow())
    }

    @Test
    fun nonCashSupplierSettlementHandlesBankChequeBounceCreditMemoAdvanceAndRefusesUnresolved() {
        val invBlocked = id(500)
        val invReady = id(501)
        val creditId = id(510)
        val advanceId = id(511)
        var state = SupplierSettlementLedgerState(
            scope = scope,
            obligations = mapOf(
                invBlocked to SupplierObligationRecord(invBlocked, supplier, money(50_000), hasUnresolvedCharges = true),
                invReady to SupplierObligationRecord(invReady, supplier, money(100_000)),
            ),
            credits = mapOf(creditId to SupplierCreditMemoRecord(creditId, supplier, invReady, "supplier.return.credit", money(20_000))),
            advances = mapOf(advanceId to SupplierAdvanceRecord(advanceId, supplier, money(15_000))),
            entries = emptyMap(),
            committedOpDigests = emptyMap(),
        )

        // 1. Invoice with unresolved charges fails closed
        val blocked = assertIs<SupplierSettlementResult.Rejected>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(id(600), op(601), scope, supplier, invBlocked, NonCashSettlementInstrument.BANK_TRANSFER, "WIRE-001", id(602), money(10_000), recordedAt = at),
            ),
        )
        assertEquals(SupplierSettlementFailure.UNRESOLVED_CHARGES_BLOCK_SETTLEMENT, blocked.reason)

        // 2. Apply supplier credit memo (20,000) + existing advance (15,000) -> remaining = 65,000
        state = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(id(610), op(611), scope, supplier, invReady, NonCashSettlementInstrument.CREDIT_MEMO_OFFSET, "CM-001", id(612), money(20_000), sourceCreditId = creditId, recordedAt = at),
            ),
        ).state
        state = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(id(620), op(621), scope, supplier, invReady, NonCashSettlementInstrument.ADVANCE_ALLOCATION, "ADV-001", id(622), money(15_000), sourceAdvanceId = advanceId, recordedAt = at),
            ),
        ).state
        assertEquals(money(65_000), state.remainingPayable(invReady))

        // 3. Issue cheque for 40,000 pending clearance -> remaining = 25,000 -> bounce cheque -> remaining returns to 65,000 (audit preserved!)
        val chequeId = id(630)
        state = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(chequeId, op(631), scope, supplier, invReady, NonCashSettlementInstrument.CHEQUE, "CHQ-8891", id(632), money(40_000), requireExternalClearance = true, recordedAt = at),
            ),
        ).state
        assertEquals(SettlementClearanceStatus.PENDING_CLEARANCE, state.entries.getValue(chequeId).status)
        assertEquals(money(25_000), state.remainingPayable(invReady))

        state = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.resolvePendingClearance(state, chequeId, op(633), cleared = false, resolvedAt = at),
        ).state
        assertEquals(SettlementClearanceStatus.BOUNCED_REVERSED, state.entries.getValue(chequeId).status)
        assertEquals(money(65_000), state.remainingPayable(invReady))

        // 4. Unauthorized overpayment fails closed
        val overpay = assertIs<SupplierSettlementResult.Rejected>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(id(640), op(641), scope, supplier, invReady, NonCashSettlementInstrument.BANK_TRANSFER, "WIRE-002", id(642), money(70_000), allowExcessAsAdvance = false, recordedAt = at),
            ),
        )
        assertEquals(SupplierSettlementFailure.OVER_SETTLEMENT_FORBIDDEN, overpay.reason)

        // 5. Authorized bank transfer of 70,000 settles remaining 65,000 + captures explicit 5,000 unapplied advance!
        val excessAdvanceId = id(650)
        val wireReq = NonCashSettlementRequest(
            id(645), op(646), scope, supplier, invReady, NonCashSettlementInstrument.BANK_TRANSFER, "WIRE-002", id(647),
            money(70_000), allowExcessAsAdvance = true, newAdvanceIdForExcess = excessAdvanceId, recordedAt = at,
        )
        val finalSettle = assertIs<SupplierSettlementResult.Updated>(NonCashSupplierSettlementEngine.settle(state, wireReq))
        state = finalSettle.state
        assertEquals(money(0), state.remainingPayable(invReady))
        assertEquals(money(5_000), state.advances.getValue(excessAdvanceId).unappliedAmount)
        // Idempotent retry replay
        assertTrue(assertIs<SupplierSettlementResult.Updated>(NonCashSupplierSettlementEngine.settle(state, wireReq)).idempotentReplay)
    }

    @Test
    fun pendingOverpaymentStaysUnavailableUntilClearedAndBounceFundsZeroCredit() {
        val inv1 = id(700)
        val inv2 = id(701)
        val bouncedChequeId = id(710)
        val bouncedAdvanceId = id(711)
        val clearedChequeId = id(720)
        val clearedAdvanceId = id(721)
        var state = SupplierSettlementLedgerState(
            scope = scope,
            obligations = mapOf(
                inv1 to SupplierObligationRecord(inv1, supplier, money(100)),
                inv2 to SupplierObligationRecord(inv2, supplier, money(100)),
            ),
            credits = emptyMap(),
            advances = emptyMap(),
            entries = emptyMap(),
            committedOpDigests = emptyMap(),
        )

        // Record cheque for 120 requiring clearance with excess 20 designated as bouncedAdvanceId.
        val pendingReq = NonCashSettlementRequest(
            settlementId = bouncedChequeId,
            operationId = op(712),
            scope = scope,
            supplierId = supplier,
            invoiceId = inv1,
            instrument = NonCashSettlementInstrument.CHEQUE,
            documentaryReference = "CHQ-PENDING-120",
            evidenceId = id(713),
            paymentAmount = money(120),
            allowExcessAsAdvance = true,
            newAdvanceIdForExcess = bouncedAdvanceId,
            requireExternalClearance = true,
            recordedAt = at,
        )
        val pendingResult = assertIs<SupplierSettlementResult.Updated>(NonCashSupplierSettlementEngine.settle(state, pendingReq))
        state = pendingResult.state
        assertEquals(SettlementClearanceStatus.PENDING_CLEARANCE, pendingResult.entry.status)
        assertEquals(money(0), state.remainingPayable(inv1))
        assertEquals(null, state.advances[bouncedAdvanceId], "Pending overpayment must NOT be spendable before clearance")
        // Exact replay while pending stays idempotent and creates no advance.
        assertTrue(assertIs<SupplierSettlementResult.Updated>(NonCashSupplierSettlementEngine.settle(state, pendingReq)).idempotentReplay)
        // Attempting to spend the un-cleared advance on inv2 fails closed.
        val spendWhilePending = assertIs<SupplierSettlementResult.Rejected>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(
                    id(714), op(715), scope, supplier, inv2, NonCashSettlementInstrument.ADVANCE_ALLOCATION,
                    "ADV-TRY-PENDING", id(716), money(20), sourceAdvanceId = bouncedAdvanceId, recordedAt = at,
                ),
            ),
        )
        assertEquals(SupplierSettlementFailure.SOURCE_ADVANCE_UNAVAILABLE_OR_INSUFFICIENT, spendWhilePending.reason)

        // Bounce the cheque: inv1 returns to 100 outstanding and bouncedAdvanceId funds ZERO spendable credit.
        val bounceRes = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.resolvePendingClearance(state, bouncedChequeId, op(717), cleared = false, resolvedAt = at),
        )
        state = bounceRes.state
        assertEquals(SettlementClearanceStatus.BOUNCED_REVERSED, bounceRes.entry.status)
        assertEquals(money(100), state.remainingPayable(inv1))
        assertEquals(null, state.advances[bouncedAdvanceId], "Bounced cheque must fund zero spendable advance credit")
        assertTrue(
            assertIs<SupplierSettlementResult.Updated>(
                NonCashSupplierSettlementEngine.resolvePendingClearance(state, bouncedChequeId, op(717), cleared = false, resolvedAt = at),
            ).idempotentReplay,
        )
        val spendAfterBounce = assertIs<SupplierSettlementResult.Rejected>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(
                    id(718), op(719), scope, supplier, inv2, NonCashSettlementInstrument.ADVANCE_ALLOCATION,
                    "ADV-TRY-BOUNCED", id(729), money(20), sourceAdvanceId = bouncedAdvanceId, recordedAt = at,
                ),
            ),
        )
        assertEquals(SupplierSettlementFailure.SOURCE_ADVANCE_UNAVAILABLE_OR_INSUFFICIENT, spendAfterBounce.reason)

        // Submit second pending 120 cheque with clearedAdvanceId, clear it -> releases excess 20 ONCE.
        state = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(
                    clearedChequeId, op(722), scope, supplier, inv1, NonCashSettlementInstrument.CHEQUE,
                    "CHQ-CLEAR-120", id(723), money(120), allowExcessAsAdvance = true,
                    newAdvanceIdForExcess = clearedAdvanceId, requireExternalClearance = true, recordedAt = at,
                ),
            ),
        ).state
        assertEquals(null, state.advances[clearedAdvanceId])
        val clearRes = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.resolvePendingClearance(state, clearedChequeId, op(724), cleared = true, resolvedAt = at),
        )
        state = clearRes.state
        assertEquals(SettlementClearanceStatus.CLEARED, clearRes.entry.status)
        assertEquals(money(20), state.advances.getValue(clearedAdvanceId).unappliedAmount)
        // Exact replay of clearance is idempotent and releases excess only once.
        val clearReplay = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.resolvePendingClearance(state, clearedChequeId, op(724), cleared = true, resolvedAt = at),
        )
        assertTrue(clearReplay.idempotentReplay)
        assertEquals(money(20), clearReplay.state.advances.getValue(clearedAdvanceId).unappliedAmount)
        // Cleared advance is now spendable on inv2.
        state = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(
                    id(725), op(726), scope, supplier, inv2, NonCashSettlementInstrument.ADVANCE_ALLOCATION,
                    "ADV-SPEND-CLEARED", id(727), money(20), sourceAdvanceId = clearedAdvanceId, recordedAt = at,
                ),
            ),
        ).state
        assertEquals(money(80), state.remainingPayable(inv2))
        assertEquals(money(0), state.advances.getValue(clearedAdvanceId).unappliedAmount)
    }

    @Test
    fun conflictingSettlementAndAdvanceIdentitiesAreRejectedWithoutMutatingBalancesOrReplay() {
        val inv = id(800)
        val existingAdvance = id(801)
        val settlementId = id(810)
        val op1 = op(811)
        var state = SupplierSettlementLedgerState(
            scope = scope,
            obligations = mapOf(inv to SupplierObligationRecord(inv, supplier, money(100))),
            credits = emptyMap(),
            advances = mapOf(existingAdvance to SupplierAdvanceRecord(existingAdvance, supplier, money(15))),
            entries = emptyMap(),
            committedOpDigests = emptyMap(),
        )

        val firstReq = NonCashSettlementRequest(
            settlementId = settlementId,
            operationId = op1,
            scope = scope,
            supplierId = supplier,
            invoiceId = inv,
            instrument = NonCashSettlementInstrument.BANK_TRANSFER,
            documentaryReference = "WIRE-40",
            evidenceId = id(812),
            paymentAmount = money(40),
            recordedAt = at,
        )
        state = assertIs<SupplierSettlementResult.Updated>(NonCashSupplierSettlementEngine.settle(state, firstReq)).state
        assertEquals(money(60), state.remainingPayable(inv))

        // Different operationId reusing the same settlementId MUST fail closed without overwriting the 40 entry!
        val conflictingSettlement = assertIs<SupplierSettlementResult.Rejected>(
            NonCashSupplierSettlementEngine.settle(
                state,
                firstReq.copy(operationId = op(813), documentaryReference = "WIRE-10", paymentAmount = money(10)),
            ),
        )
        assertEquals(SupplierSettlementFailure.CONFLICTING_SETTLEMENT_ID, conflictingSettlement.reason)
        assertEquals(money(60), state.remainingPayable(inv))
        assertEquals(money(40), state.entries.getValue(settlementId).amountAppliedToInvoice)
        // Replaying op1 STILL returns the original 40 entry.
        val replayOp1 = assertIs<SupplierSettlementResult.Updated>(NonCashSupplierSettlementEngine.settle(state, firstReq))
        assertTrue(replayOp1.idempotentReplay)
        assertEquals(money(40), replayOp1.entry.amountAppliedToInvoice)

        // Retrying op1 with only newAdvanceIdForExcess changed MUST fail with CONFLICTING_RETRY_DIGEST!
        val changedExcessIdRetry = assertIs<SupplierSettlementResult.Rejected>(
            NonCashSupplierSettlementEngine.settle(state, firstReq.copy(newAdvanceIdForExcess = id(899))),
        )
        assertEquals(SupplierSettlementFailure.CONFLICTING_RETRY_DIGEST, changedExcessIdRetry.reason)

        // Creating excess with an existing advance ID MUST fail closed without replacing its balance!
        val conflictingAdvance = assertIs<SupplierSettlementResult.Rejected>(
            NonCashSupplierSettlementEngine.settle(
                state,
                NonCashSettlementRequest(
                    id(820), op(821), scope, supplier, inv, NonCashSettlementInstrument.BANK_TRANSFER,
                    "WIRE-80", id(822), money(80), allowExcessAsAdvance = true,
                    newAdvanceIdForExcess = existingAdvance, recordedAt = at,
                ),
            ),
        )
        assertEquals(SupplierSettlementFailure.CONFLICTING_ADVANCE_ID, conflictingAdvance.reason)
        assertEquals(money(15), state.advances.getValue(existingAdvance).unappliedAmount)
        assertEquals(money(60), state.remainingPayable(inv))
    }

    @Test
    fun receivingAndInspectionRetriesRejectUnitLotSerialOrTimestampChanges() {
        val po = samplePo(inspectionRequired = true)
        val allocId = po.lines.single().allocationId
        val lot1 = id(901)
        val lot2 = id(902)
        val serial1 = id(903)
        val serial2 = id(904)
        val otherUnit = id(905)

        val recReq = PurchaseReceiptTransitionRequest(
            receiptId = id(910),
            operationId = op(911),
            orderId = po.id,
            receivedAt = at,
            lines = listOf(
                PurchaseReceiptLineInput(
                    receiptLineId = id(912),
                    allocationId = allocId,
                    receivedPurchaseQuantity = Quantity(unit, 10, 0),
                    disposition = ReceivingDisposition.QUARANTINE,
                    lotId = lot1,
                    serialId = serial1,
                ),
            ),
        )
        val ledgerAfterReceive = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.receive(PurchaseReceivingLedgerState.initial(po), recReq),
        ).state

        // Exact retry replays idempotently.
        assertTrue(
            assertIs<PurchaseTransitionResult.Applied>(
                PurchaseReceivingInspectionEngine.receive(ledgerAfterReceive, recReq),
            ).idempotentReplay,
        )

        // Changing quantity unitId, lotId, or serialId under the same operationId MUST conflict!
        val changedUnit = recReq.copy(lines = listOf(recReq.lines.single().copy(receivedPurchaseQuantity = Quantity(otherUnit, 10, 0))))
        assertEquals(
            PurchaseTransitionFailure.CONFLICTING_RETRY_DIGEST,
            assertIs<PurchaseTransitionResult.Rejected>(PurchaseReceivingInspectionEngine.receive(ledgerAfterReceive, changedUnit)).reason,
        )
        val changedLot = recReq.copy(lines = listOf(recReq.lines.single().copy(lotId = lot2)))
        assertEquals(
            PurchaseTransitionFailure.CONFLICTING_RETRY_DIGEST,
            assertIs<PurchaseTransitionResult.Rejected>(PurchaseReceivingInspectionEngine.receive(ledgerAfterReceive, changedLot)).reason,
        )
        val clearedLot = recReq.copy(lines = listOf(recReq.lines.single().copy(lotId = null)))
        assertEquals(
            PurchaseTransitionFailure.CONFLICTING_RETRY_DIGEST,
            assertIs<PurchaseTransitionResult.Rejected>(PurchaseReceivingInspectionEngine.receive(ledgerAfterReceive, clearedLot)).reason,
        )
        val changedSerial = recReq.copy(lines = listOf(recReq.lines.single().copy(serialId = serial2)))
        assertEquals(
            PurchaseTransitionFailure.CONFLICTING_RETRY_DIGEST,
            assertIs<PurchaseTransitionResult.Rejected>(PurchaseReceivingInspectionEngine.receive(ledgerAfterReceive, changedSerial)).reason,
        )
        assertEquals(10L, ledgerAfterReceive.receivedBaseTotal(allocId))

        // Inspection exact retry replays; changing quantity unitId or inspectedAt MUST conflict!
        val inspReq = QuarantineInspectionRequest(
            inspectionId = id(920),
            operationId = op(921),
            receiptId = id(910),
            receiptLineId = id(912),
            evidenceId = id(922),
            decision = InspectionDecisionKind.ACCEPT_RELEASE,
            baseQuantity = Quantity(unit, 4, 0),
            inspectedAt = at,
            reasonCode = "qc.pass",
        )
        val ledgerAfterInspect = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.inspect(ledgerAfterReceive, inspReq),
        ).state
        assertTrue(
            assertIs<PurchaseTransitionResult.Applied>(
                PurchaseReceivingInspectionEngine.inspect(ledgerAfterInspect, inspReq),
            ).idempotentReplay,
        )
        assertEquals(
            PurchaseTransitionFailure.CONFLICTING_RETRY_DIGEST,
            assertIs<PurchaseTransitionResult.Rejected>(
                PurchaseReceivingInspectionEngine.inspect(ledgerAfterInspect, inspReq.copy(baseQuantity = Quantity(otherUnit, 4, 0))),
            ).reason,
        )
        assertEquals(
            PurchaseTransitionFailure.CONFLICTING_RETRY_DIGEST,
            assertIs<PurchaseTransitionResult.Rejected>(
                PurchaseReceivingInspectionEngine.inspect(
                    ledgerAfterInspect,
                    inspReq.copy(inspectedAt = UtcInstant.parseCanonical("2026-11-01T10:05:00Z")),
                ),
            ).reason,
        )
        assertEquals(4L, ledgerAfterInspect.acceptedBaseTotal(allocId))
    }

    @Test
    fun purchaseReceiptRejectsOverflowOverReceiptAndStatusDetectsQuarantineAcrossLargeAllocations() {
        val units = PurchaseUnitsV1(id(950), unit, unit, 0, null, null, UnitConversionRate.ratio(1, 1))
        val tax = PurchaseTaxV1(id(951), Revision(1), "VAT0", PercentageRate.parse("0"))
        val alloc1 = id(952)
        val alloc2 = id(953)
        val hugeGoods = PurchaseGoodsV1(
            skuId = sku,
            supplierItemReference = "SUP-HUGE",
            units = units,
            quantity = Quantity(unit, Long.MAX_VALUE, 0),
            unitPrice = UnitPrice.parse(Currency.EGP, "0"),
            discount = PercentageRate.parse("0"),
            tax = tax,
            net = money(0),
            taxAmount = money(0),
        )
        val po = PurchaseOrderV1(
            id = id(954),
            supplierId = supplier,
            reference = "PO-HUGE-001",
            orderDate = BusinessDate(LocalDate(2026, 10, 25)),
            expectedDelivery = BusinessDate(LocalDate(2026, 11, 2)),
            paymentTerms = "NET30",
            validFrom = validFrom,
            validUntil = null,
            lines = listOf(
                PurchaseOrderLineV1(alloc1, wh, PurchaseReceiptCostBasisV1.NET_GOODS_ONLY, true, null, hugeGoods),
                PurchaseOrderLineV1(alloc2, wh, PurchaseReceiptCostBasisV1.NET_GOODS_ONLY, true, null, hugeGoods),
            ),
            charges = emptyList(),
        )
        var ledger = PurchaseReceivingLedgerState.initial(po)

        // Receive 1 unit on alloc1 into QUARANTINE.
        ledger = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.receive(
                ledger,
                PurchaseReceiptTransitionRequest(
                    id(960), op(961), po.id, at,
                    listOf(PurchaseReceiptLineInput(id(962), alloc1, Quantity(unit, 1, 0), ReceivingDisposition.QUARANTINE)),
                ),
            ),
        ).state

        // Submitting Long.MAX_VALUE on alloc1 MUST reject before addition (never wrap negative!).
        val wrapOver = assertIs<PurchaseTransitionResult.Rejected>(
            PurchaseReceivingInspectionEngine.receive(
                ledger,
                PurchaseReceiptTransitionRequest(
                    id(963), op(964), po.id, at,
                    listOf(PurchaseReceiptLineInput(id(965), alloc1, Quantity(unit, Long.MAX_VALUE, 0), ReceivingDisposition.QUARANTINE)),
                ),
            ),
        )
        assertEquals(PurchaseTransitionFailure.OVER_RECEIPT_EXCEEDS_ORDER_QUANTITY, wrapOver.reason)
        assertEquals(1L, ledger.receivedBaseTotal(alloc1))

        // Complete both allocations into QUARANTINE (Long.MAX_VALUE + Long.MAX_VALUE would wrap if summed).
        ledger = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.receive(
                ledger,
                PurchaseReceiptTransitionRequest(
                    id(966), op(967), po.id, at,
                    listOf(
                        PurchaseReceiptLineInput(id(968), alloc1, Quantity(unit, Long.MAX_VALUE - 1L, 0), ReceivingDisposition.QUARANTINE),
                        PurchaseReceiptLineInput(id(969), alloc2, Quantity(unit, Long.MAX_VALUE, 0), ReceivingDisposition.QUARANTINE),
                    ),
                ),
            ),
        ).state
        assertTrue(ledger.hasPendingQuarantine())
        assertEquals(PurchaseOrderReceivingStatus.RECEIVED_PENDING_INSPECTION, ledger.status())
    }

    @Test
    fun multiLineInvoiceAggregatesPerAllocationAgainstAcceptedQuantityAndInstapayHonorsExternalClearance() {
        val po = samplePo(inspectionRequired = true)
        val alloc = po.lines.single().allocationId
        var ledger = PurchaseReceivingLedgerState.initial(po)
        val recId = id(983)
        val recLineId = id(982)
        ledger = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.receive(
                ledger,
                PurchaseReceiptTransitionRequest(
                    recId, op(984), po.id, at,
                    listOf(PurchaseReceiptLineInput(recLineId, alloc, Quantity(unit, 10, 0), ReceivingDisposition.QUARANTINE)),
                ),
            ),
        ).state
        // Release ONLY 6 of 10 units from quarantine (4 remain quarantined).
        ledger = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.inspect(
                ledger,
                QuarantineInspectionRequest(
                    id(985), op(986), recId, recLineId, id(987),
                    InspectionDecisionKind.ACCEPT_RELEASE, Quantity(unit, 6, 0), at, "qc.partial",
                ),
            ),
        ).state
        // Split invoice into two lines of 5 units each (total 10 > 6 accepted): MUST be rejected!
        val goods5 = po.lines.single().goods.copy(quantity = Quantity(unit, 5, 0), net = money(50_000), taxAmount = money(7_000))
        val splitInvoice = PurchaseInvoiceV1(
            id = id(988),
            orderId = po.id,
            supplierId = supplier,
            reference = "INV-SPLIT-988",
            invoiceDate = BusinessDate(LocalDate(2026, 11, 1)),
            dueDate = BusinessDate(LocalDate(2026, 12, 1)),
            sourceEvidenceId = id(981),
            lines = listOf(
                PurchaseInvoiceLineV1(id(989), alloc, goods5),
                PurchaseInvoiceLineV1(id(990), alloc, goods5),
            ),
            charges = emptyList(),
        )
        assertTrue(
            PurchaseReceivingInspectionEngine.eligiblePayableForInvoice(ledger, splitInvoice).isFailure,
            "Split invoice totaling 10 units must not bypass 6-unit accepted ceiling",
        )

        // INSTAPAY_OR_WALLET_TRANSFER with requireExternalClearance=true must stay PENDING_CLEARANCE
        // and must NOT mint spendable excess advance credit before clearance.
        val invId = id(991)
        val advId = id(992)
        val settlementState = SupplierSettlementLedgerState(
            scope = scope,
            obligations = mapOf(invId to SupplierObligationRecord(invId, supplier, money(100))),
            credits = emptyMap(),
            advances = emptyMap(),
            entries = emptyMap(),
            committedOpDigests = emptyMap(),
        )
        val instapayRes = assertIs<SupplierSettlementResult.Updated>(
            NonCashSupplierSettlementEngine.settle(
                settlementState,
                NonCashSettlementRequest(
                    settlementId = id(993),
                    operationId = op(994),
                    scope = scope,
                    supplierId = supplier,
                    invoiceId = invId,
                    instrument = NonCashSettlementInstrument.INSTAPAY_OR_WALLET_TRANSFER,
                    documentaryReference = "INSTAPAY-993",
                    evidenceId = id(995),
                    paymentAmount = money(150),
                    allowExcessAsAdvance = true,
                    newAdvanceIdForExcess = advId,
                    requireExternalClearance = true,
                    recordedAt = at,
                ),
            ),
        )
        assertEquals(SettlementClearanceStatus.PENDING_CLEARANCE, instapayRes.entry.status)
        assertEquals(null, instapayRes.state.advances[advId], "Pending InstaPay excess must not become spendable before clearance")
    }

    @Test
    fun crossOrderAndCrossSupplierInvoicesFailClosedInDiscrepanciesAndEligiblePayable() {
        val po = samplePo(inspectionRequired = false)
        val alloc = po.lines.single().allocationId
        val ledger = assertIs<PurchaseTransitionResult.Applied>(
            PurchaseReceivingInspectionEngine.receive(
                PurchaseReceivingLedgerState.initial(po),
                PurchaseReceiptTransitionRequest(
                    id(996), op(997), po.id, at,
                    listOf(PurchaseReceiptLineInput(id(998), alloc, Quantity(unit, 10, 0), ReceivingDisposition.RELEASED)),
                ),
            ),
        ).state
        val goods = po.lines.single().goods
        val matchingInvoice = PurchaseInvoiceV1(
            id = id(1001),
            orderId = po.id,
            supplierId = supplier,
            reference = "INV-MATCH-1001",
            invoiceDate = BusinessDate(LocalDate(2026, 11, 1)),
            dueDate = BusinessDate(LocalDate(2026, 12, 1)),
            sourceEvidenceId = id(1002),
            lines = listOf(PurchaseInvoiceLineV1(id(1003), alloc, goods)),
            charges = emptyList(),
        )
        assertEquals(emptySet(), purchaseDiscrepancies(po, matchingInvoice))
        assertEquals(money(114_000), PurchaseReceivingInspectionEngine.eligiblePayableForInvoice(ledger, matchingInvoice).getOrThrow())

        // Cross-order invoice reusing the same allocationId must fail closed in BOTH functions!
        val wrongOrderInvoice = matchingInvoice.copy(id = id(1004), orderId = id(9999))
        assertTrue(runCatching { purchaseDiscrepancies(po, wrongOrderInvoice) }.isFailure)
        assertTrue(PurchaseReceivingInspectionEngine.eligiblePayableForInvoice(ledger, wrongOrderInvoice).isFailure)

        // Cross-supplier invoice reusing the same orderId and allocationId must fail closed in BOTH functions!
        val wrongSupplierInvoice = matchingInvoice.copy(id = id(1005), supplierId = id(8888))
        assertTrue(runCatching { purchaseDiscrepancies(po, wrongSupplierInvoice) }.isFailure)
        assertTrue(PurchaseReceivingInspectionEngine.eligiblePayableForInvoice(ledger, wrongSupplierInvoice).isFailure)
    }
}
