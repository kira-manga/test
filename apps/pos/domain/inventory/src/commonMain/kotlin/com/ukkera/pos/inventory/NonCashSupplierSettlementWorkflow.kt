package com.ukkera.pos.inventory

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import com.ukkera.pos.types.checkedAddNonNegative
import com.ukkera.pos.types.checkedSubSigned

/**
 * Required non-cash supplier settlement, credit/advance allocation, and supplier remedy ledger (#152, #153 / #22).
 *
 * Enforces:
 * - Non-cash supplier settlement instruments (`BANK_TRANSFER`, `CHEQUE`, `INSTAPAY_OR_WALLET_TRANSFER`,
 *   `CREDIT_MEMO_OFFSET`, `ADVANCE_ALLOCATION`) with mandatory documentary instrument/bank reference
 *   and explicit clearance/bounce lifecycle (`PENDING_CLEARANCE` -> `CLEARED` | `BOUNCED_REVERSED`).
 * - Immutable captured-goods invoice obligation: settlement is refused for invoices with unresolved
 *   charges or unmatched/uninspected goods (`eligiblePayable` is strictly bounded).
 * - Strict conservation across payments, credits, advances, and bounces:
 *   `remainingPayable == eligiblePayable - clearedPayments - appliedCredits - allocatedAdvances`
 *   and `unappliedAdvance >= 0` (excess overpayment is explicitly captured as unapplied advance ONLY
 *   when `allowExcessAsAdvance == true`; otherwise over-settlement fails closed!).
 * - Idempotent `operationId` + digest replay; conflicting reuse fails closed.
 */
public enum class NonCashSettlementInstrument {
    BANK_TRANSFER,
    CHEQUE,
    INSTAPAY_OR_WALLET_TRANSFER,
    CREDIT_MEMO_OFFSET,
    ADVANCE_ALLOCATION,
}

public enum class SettlementClearanceStatus {
    PENDING_CLEARANCE,
    CLEARED,
    BOUNCED_REVERSED,
}

public data class SupplierObligationRecord(
    public val invoiceId: DomainId,
    public val supplierId: DomainId,
    public val eligiblePayable: Money,
    public val hasUnresolvedCharges: Boolean = false,
    public val hasUnmatchedGoods: Boolean = false,
) {
    init { require(eligiblePayable.currency == Currency.EGP && eligiblePayable.minor >= 0L) }
}

public data class SupplierCreditMemoRecord(
    public val creditId: DomainId,
    public val supplierId: DomainId,
    public val sourceInvoiceId: DomainId,
    public val reasonCode: String,
    public val totalAmount: Money,
    public val appliedAmount: Money = Money(Currency.EGP, 0L),
) {
    public val remainingAmount: Money get() = totalAmount - appliedAmount
}

public data class SupplierAdvanceRecord(
    public val advanceId: DomainId,
    public val supplierId: DomainId,
    public val totalAmount: Money,
    public val allocatedAmount: Money = Money(Currency.EGP, 0L),
) {
    public val unappliedAmount: Money get() = totalAmount - allocatedAmount
}

public data class NonCashSettlementEntry(
    public val settlementId: DomainId,
    public val operationId: OperationId,
    public val supplierId: DomainId,
    public val invoiceId: DomainId,
    public val instrument: NonCashSettlementInstrument,
    public val documentaryReference: String,
    public val evidenceId: DomainId,
    public val amountAppliedToInvoice: Money,
    public val excessRecordedAsAdvance: Money,
    public val sourceCreditId: DomainId? = null,
    public val sourceAdvanceId: DomainId? = null,
    public val status: SettlementClearanceStatus,
    public val recordedAt: UtcInstant,
    public val resolvedAt: UtcInstant? = null,
    public val excessAdvanceId: DomainId? = null,
)

public data class NonCashSettlementRequest(
    public val settlementId: DomainId,
    public val operationId: OperationId,
    public val scope: InventoryScope,
    public val supplierId: DomainId,
    public val invoiceId: DomainId,
    public val instrument: NonCashSettlementInstrument,
    public val documentaryReference: String,
    public val evidenceId: DomainId,
    public val paymentAmount: Money,
    public val sourceCreditId: DomainId? = null,
    public val sourceAdvanceId: DomainId? = null,
    public val allowExcessAsAdvance: Boolean = false,
    public val newAdvanceIdForExcess: DomainId? = null,
    public val requireExternalClearance: Boolean = false,
    public val recordedAt: UtcInstant,
)

public enum class SupplierSettlementFailure {
    WRONG_SCOPE,
    INVOICE_NOT_FOUND_OR_SUPPLIER_MISMATCH,
    UNRESOLVED_CHARGES_BLOCK_SETTLEMENT,
    UNMATCHED_GOODS_BLOCK_SETTLEMENT,
    INVALID_AMOUNT_OR_CURRENCY,
    MISSING_DOCUMENTARY_REFERENCE,
    OVER_SETTLEMENT_FORBIDDEN,
    MISSING_EXCESS_ADVANCE_ID,
    SOURCE_CREDIT_UNAVAILABLE_OR_INSUFFICIENT,
    SOURCE_ADVANCE_UNAVAILABLE_OR_INSUFFICIENT,
    SETTLEMENT_NOT_FOUND_OR_ALREADY_FINAL,
    CONFLICTING_RETRY_DIGEST,
    CONFLICTING_SETTLEMENT_ID,
    CONFLICTING_ADVANCE_ID,
}

public data class SupplierSettlementLedgerState(
    public val scope: InventoryScope,
    public val obligations: Map<DomainId, SupplierObligationRecord>,
    public val credits: Map<DomainId, SupplierCreditMemoRecord>,
    public val advances: Map<DomainId, SupplierAdvanceRecord>,
    public val entries: Map<DomainId, NonCashSettlementEntry>,
    public val committedOpDigests: Map<OperationId, String>,
) {
    /** Active applied amount (PENDING_CLEARANCE reserves against double payment; BOUNCED_REVERSED releases). */
    public fun settledOrPendingMinor(invoiceId: DomainId): Long {
        var total = 0L
        for (entry in entries.values) {
            if (entry.invoiceId == invoiceId && entry.status != SettlementClearanceStatus.BOUNCED_REVERSED) {
                total = checkNotNull(checkedAddNonNegative(total, entry.amountAppliedToInvoice.minor)) {
                    "Settled or pending total overflow for invoice $invoiceId"
                }
            }
        }
        return total
    }

    public fun clearedMinor(invoiceId: DomainId): Long {
        var total = 0L
        for (entry in entries.values) {
            if (entry.invoiceId == invoiceId && entry.status == SettlementClearanceStatus.CLEARED) {
                total = checkNotNull(checkedAddNonNegative(total, entry.amountAppliedToInvoice.minor)) {
                    "Cleared minor total overflow for invoice $invoiceId"
                }
            }
        }
        return total
    }

    public fun remainingPayable(invoiceId: DomainId): Money {
        val ob = obligations.getValue(invoiceId)
        val remaining = checkNotNull(checkedSubSigned(ob.eligiblePayable.minor, settledOrPendingMinor(invoiceId))) {
            "Remaining payable underflow for invoice $invoiceId"
        }
        return Money(Currency.EGP, remaining)
    }
}

public sealed interface SupplierSettlementResult {
    public data class Updated(
        public val state: SupplierSettlementLedgerState,
        public val entry: NonCashSettlementEntry,
        public val idempotentReplay: Boolean,
    ) : SupplierSettlementResult

    public data class Rejected(
        public val reason: SupplierSettlementFailure,
        public val detail: String,
    ) : SupplierSettlementResult
}

public object NonCashSupplierSettlementEngine {
    public fun settle(
        state: SupplierSettlementLedgerState,
        request: NonCashSettlementRequest,
    ): SupplierSettlementResult {
        if (request.scope != state.scope) {
            return SupplierSettlementResult.Rejected(SupplierSettlementFailure.WRONG_SCOPE, "Settlement scope mismatch")
        }
        val digest = settlementDigest(request)
        val priorDigest = state.committedOpDigests[request.operationId]
        if (priorDigest != null) {
            if (priorDigest != digest) {
                return SupplierSettlementResult.Rejected(SupplierSettlementFailure.CONFLICTING_RETRY_DIGEST, "Operation ${request.operationId} already committed with different settlement payload")
            }
            val existing = state.entries.getValue(request.settlementId)
            return SupplierSettlementResult.Updated(state, existing, idempotentReplay = true)
        }
        if (request.settlementId in state.entries) {
            return SupplierSettlementResult.Rejected(
                SupplierSettlementFailure.CONFLICTING_SETTLEMENT_ID,
                "Settlement ${request.settlementId} already exists",
            )
        }
        if (request.documentaryReference.isBlank() || request.documentaryReference.length > 128) {
            return SupplierSettlementResult.Rejected(SupplierSettlementFailure.MISSING_DOCUMENTARY_REFERENCE, "Non-cash settlement requires an explicit documentary reference")
        }
        if (request.paymentAmount.currency != Currency.EGP || request.paymentAmount.minor <= 0L) {
            return SupplierSettlementResult.Rejected(SupplierSettlementFailure.INVALID_AMOUNT_OR_CURRENCY, "Settlement amount must be positive EGP")
        }
        val obligation = state.obligations[request.invoiceId]
        if (obligation == null || obligation.supplierId != request.supplierId) {
            return SupplierSettlementResult.Rejected(SupplierSettlementFailure.INVOICE_NOT_FOUND_OR_SUPPLIER_MISMATCH, "Invoice ${request.invoiceId} not found for supplier ${request.supplierId}")
        }
        if (obligation.hasUnresolvedCharges) {
            return SupplierSettlementResult.Rejected(SupplierSettlementFailure.UNRESOLVED_CHARGES_BLOCK_SETTLEMENT, "Invoice ${request.invoiceId} has unresolved charges and cannot be settled")
        }
        if (obligation.hasUnmatchedGoods) {
            return SupplierSettlementResult.Rejected(SupplierSettlementFailure.UNMATCHED_GOODS_BLOCK_SETTLEMENT, "Invoice ${request.invoiceId} has unmatched/uninspected goods and cannot be settled")
        }

        val remaining = state.remainingPayable(request.invoiceId)
        val applyMinor: Long
        val excessMinor: Long
        if (request.paymentAmount.minor <= remaining.minor) {
            applyMinor = request.paymentAmount.minor
            excessMinor = 0L
        } else {
            if (!request.allowExcessAsAdvance || request.instrument in setOf(NonCashSettlementInstrument.CREDIT_MEMO_OFFSET, NonCashSettlementInstrument.ADVANCE_ALLOCATION)) {
                return SupplierSettlementResult.Rejected(
                    SupplierSettlementFailure.OVER_SETTLEMENT_FORBIDDEN,
                    "Amount (${request.paymentAmount.minor}) exceeds remaining payable (${remaining.minor})",
                )
            }
            if (request.newAdvanceIdForExcess == null) {
                return SupplierSettlementResult.Rejected(SupplierSettlementFailure.MISSING_EXCESS_ADVANCE_ID, "Excess overpayment requires an explicit newAdvanceIdForExcess")
            }
            applyMinor = remaining.minor
            excessMinor = request.paymentAmount.minor - remaining.minor
        }

        val nextCredits = state.credits.toMutableMap()
        val nextAdvances = state.advances.toMutableMap()
        if (request.instrument == NonCashSettlementInstrument.CREDIT_MEMO_OFFSET) {
            val cid = request.sourceCreditId
            val credit = cid?.let { nextCredits[it] }
            if (credit == null || credit.supplierId != request.supplierId || credit.remainingAmount.minor < applyMinor) {
                return SupplierSettlementResult.Rejected(SupplierSettlementFailure.SOURCE_CREDIT_UNAVAILABLE_OR_INSUFFICIENT, "Insufficient or mismatched supplier credit memo")
            }
            nextCredits[cid] = credit.copy(appliedAmount = Money(Currency.EGP, credit.appliedAmount.minor + applyMinor))
        }
        if (request.instrument == NonCashSettlementInstrument.ADVANCE_ALLOCATION) {
            val aid = request.sourceAdvanceId
            val adv = aid?.let { nextAdvances[it] }
            if (adv == null || adv.supplierId != request.supplierId || adv.unappliedAmount.minor < applyMinor) {
                return SupplierSettlementResult.Rejected(SupplierSettlementFailure.SOURCE_ADVANCE_UNAVAILABLE_OR_INSUFFICIENT, "Insufficient or mismatched supplier advance")
            }
            nextAdvances[aid] = adv.copy(allocatedAmount = Money(Currency.EGP, adv.allocatedAmount.minor + applyMinor))
        }
        val status = if (request.requireExternalClearance && request.instrument in setOf(
                NonCashSettlementInstrument.CHEQUE,
                NonCashSettlementInstrument.BANK_TRANSFER,
                NonCashSettlementInstrument.INSTAPAY_OR_WALLET_TRANSFER,
            )
        ) {
            SettlementClearanceStatus.PENDING_CLEARANCE
        } else {
            SettlementClearanceStatus.CLEARED
        }
        val excessAdvanceId = if (excessMinor > 0L) checkNotNull(request.newAdvanceIdForExcess) else null
        if (excessAdvanceId != null) {
            val alreadyUsed = excessAdvanceId in nextAdvances ||
                state.entries.values.any { it.excessAdvanceId == excessAdvanceId }
            if (alreadyUsed) {
                return SupplierSettlementResult.Rejected(
                    SupplierSettlementFailure.CONFLICTING_ADVANCE_ID,
                    "Advance $excessAdvanceId already exists or is reserved by a settlement",
                )
            }
            // Pending instruments must NOT fund spendable advance credit until cleared (#414).
            if (status == SettlementClearanceStatus.CLEARED) {
                nextAdvances[excessAdvanceId] = SupplierAdvanceRecord(excessAdvanceId, request.supplierId, Money(Currency.EGP, excessMinor))
            }
        }
        val entry = NonCashSettlementEntry(
            settlementId = request.settlementId,
            operationId = request.operationId,
            supplierId = request.supplierId,
            invoiceId = request.invoiceId,
            instrument = request.instrument,
            documentaryReference = request.documentaryReference,
            evidenceId = request.evidenceId,
            amountAppliedToInvoice = Money(Currency.EGP, applyMinor),
            excessRecordedAsAdvance = Money(Currency.EGP, excessMinor),
            sourceCreditId = request.sourceCreditId,
            sourceAdvanceId = request.sourceAdvanceId,
            status = status,
            recordedAt = request.recordedAt,
            resolvedAt = if (status == SettlementClearanceStatus.CLEARED) request.recordedAt else null,
            excessAdvanceId = excessAdvanceId,
        )
        val nextState = state.copy(
            credits = nextCredits.toMap(),
            advances = nextAdvances.toMap(),
            entries = state.entries + (entry.settlementId to entry),
            committedOpDigests = state.committedOpDigests + (request.operationId to digest),
        )
        check(nextState.remainingPayable(request.invoiceId).minor >= 0L) { "Payable balance became negative" }
        return SupplierSettlementResult.Updated(nextState, entry, idempotentReplay = false)
    }

    /** Clears or bounces a pending cheque/bank-transfer settlement without erasing audit history. */
    public fun resolvePendingClearance(
        state: SupplierSettlementLedgerState,
        settlementId: DomainId,
        operationId: OperationId,
        cleared: Boolean,
        resolvedAt: UtcInstant,
    ): SupplierSettlementResult {
        val digest = purchasingInventorySha256Hex("resolve|${settlementId.value}|$cleared")
        val existingDigest = state.committedOpDigests[operationId]
        if (existingDigest != null) {
            if (existingDigest != digest) {
                return SupplierSettlementResult.Rejected(SupplierSettlementFailure.CONFLICTING_RETRY_DIGEST, "Resolution operation already committed with different outcome")
            }
            return SupplierSettlementResult.Updated(state, state.entries.getValue(settlementId), idempotentReplay = true)
        }
        val current = state.entries[settlementId]
            ?: return SupplierSettlementResult.Rejected(SupplierSettlementFailure.SETTLEMENT_NOT_FOUND_OR_ALREADY_FINAL, "Settlement $settlementId not found")
        if (current.status != SettlementClearanceStatus.PENDING_CLEARANCE) {
            return SupplierSettlementResult.Rejected(SupplierSettlementFailure.SETTLEMENT_NOT_FOUND_OR_ALREADY_FINAL, "Settlement $settlementId is already ${current.status}")
        }
        val nextStatus = if (cleared) SettlementClearanceStatus.CLEARED else SettlementClearanceStatus.BOUNCED_REVERSED
        val nextAdvances = state.advances.toMutableMap()
        if (cleared && current.excessRecordedAsAdvance.minor > 0L) {
            val excessId = checkNotNull(current.excessAdvanceId) {
                "Pending overpayment settlement $settlementId missing excessAdvanceId"
            }
            if (excessId in nextAdvances) {
                return SupplierSettlementResult.Rejected(
                    SupplierSettlementFailure.CONFLICTING_ADVANCE_ID,
                    "Advance $excessId already exists",
                )
            }
            nextAdvances[excessId] = SupplierAdvanceRecord(
                advanceId = excessId,
                supplierId = current.supplierId,
                totalAmount = current.excessRecordedAsAdvance,
            )
        }
        val updated = current.copy(status = nextStatus, resolvedAt = resolvedAt)
        val nextState = state.copy(
            advances = nextAdvances.toMap(),
            entries = state.entries + (settlementId to updated),
            committedOpDigests = state.committedOpDigests + (operationId to digest),
        )
        return SupplierSettlementResult.Updated(nextState, updated, idempotentReplay = false)
    }

    private fun settlementDigest(r: NonCashSettlementRequest): String {
        val text = "${r.scope.companyId.value}|${r.scope.branchId.value}|${r.settlementId.value}|${r.supplierId.value}|${r.invoiceId.value}|${r.instrument.name}|${r.documentaryReference}|${r.evidenceId.value}|${r.paymentAmount.currency.name}|${r.paymentAmount.minor}|${r.sourceCreditId?.value ?: ""}|${r.sourceAdvanceId?.value ?: ""}|${r.allowExcessAsAdvance}|${r.newAdvanceIdForExcess?.value ?: ""}|${r.requireExternalClearance}"
        return purchasingInventorySha256Hex(text)
    }
}
