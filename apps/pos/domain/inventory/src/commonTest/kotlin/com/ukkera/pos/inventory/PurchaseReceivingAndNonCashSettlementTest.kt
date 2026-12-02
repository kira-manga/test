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
}
