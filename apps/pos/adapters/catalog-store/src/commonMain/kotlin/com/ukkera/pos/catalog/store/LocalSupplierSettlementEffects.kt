package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.sales.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.*

internal fun supplierStartEffects(writes: SupplierSettlementWrites, operationId: OperationId,
    request: LocalSupplierCashRequest.StartCash, supplier: PurchasingSupplierCut, cut: PurchasingInvoiceCut?,
    cash: LocalSupplierCashCut, after: CashSession, slot: LocalSupplierCashSlot,
    nativeChanges: List<AggregateChange>, nativeClaims: List<ClaimChange>): ProposedOutcome.Apply {
    val basis = purchasingSupplierCashBasis(supplier.row, cut)
    check(purchasingSupplierSelectionMatches(request.source, basis) && slot.domain.basisDigest == basis.digest() &&
        slot.target == request.target(operationId))
    val eventId = DomainId(operationId.value)
    val sources = cash.rows.map(PurchasingSource::from)
    val attempt = PurchasingSupplierAttempt(slot.target, request.source, request.amount, basis, sources,
        sha256(LocalSupplierCashJournal.slotWrite(slot).payload.copyBytes()), PurchasingSupplierAttemptStatus.AWAITING_ATTESTATION)
    val event = PurchasingSettlementEvent(eventId, PurchasingSettlementEventKind.START_CASH, slot.target.invoiceId,
        basis, null, null, null, sources, null, null, null)
    val changes = listOf(LocalSupplierCashStorage.sessionWrite(cash, after),
        writes.change(LocalSupplierSettlementProfile.ATTEMPT, request.settlementId, null, PurchasingBody.SettlementAttempt(attempt)),
        writes.change(LocalSupplierSettlementProfile.EVENT, eventId, null, PurchasingBody.SettlementEvent(event))) +
        listOfNotNull(cut?.let { writes.change(LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS, it.invoice.value.id, it.settlements.index,
            supplierInvoiceIndex(it, eventId, settlementId = request.settlementId)) }) + nativeChanges
    val claims = listOf(purchasingAcquisition(LocalSupplierSettlementProfile.ATTEMPT, request.settlementId),
        purchasingAcquisition(LocalSupplierSettlementProfile.EVENT, eventId),
        ClaimChange.Acquire(LocalSupplierCashStorage.sourceClaim(request.attemptId), request.sessionId)) +
        listOfNotNull(cut?.takeIf { it.settlements.index == null }?.let {
            purchasingAcquisition(LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS, it.invoice.value.id) }) + nativeClaims
    return ProposedOutcome.Apply(LocalSupplierCashCodec.result(LocalSupplierCashResult.AttemptStarted(slot.target, request.amount,
        sha256(slot.requirement().canonicalBytes.copyBytes()), supplierCashRevisions(changes))), changes, claims)
}

/** Exact observed raw/application rows; no outcome or missing original is manufactured. */
internal data class SupplierApplicationFact(val slot: LocalSupplierCashSlot, val original: LocalSupplierCashRaw,
    val observed: LocalSupplierCashRaw, val originalSource: PurchasingSource, val resolutionSource: PurchasingSource?,
    val applicationBefore: LocalSupplierCashApplication, val applicationBeforeRevision: Revision)

internal fun supplierApplyEffects(writes: SupplierSettlementWrites, operationId: OperationId, fact: SupplierApplicationFact,
    attempt: PurchasingRow, supplier: PurchasingSupplierCut, cut: PurchasingInvoiceCut?, cash: LocalSupplierCashCut,
    cashChange: SupplierCashChange?, movementWrite: AggregateChange?): ProposedOutcome.Apply {
    val before = (attempt.value.body as PurchasingBody.SettlementAttempt).value
    val target = fact.slot.target
    val outcome = when (val request = LocalSupplierCashCodec.decode(fact.observed.body())) {
        is LocalSupplierCashRequest.RecordOriginal -> request.outcome
        is LocalSupplierCashRequest.RecordResolution -> request.outcome
        else -> error("Purchasing physical outcome required")
    }
    val action = checkNotNull(supplierCashKnownAction(outcome, before.amount))
    val paid = action == LocalSupplierCashAction.CASH_PAID
    check(before.target == target && fact.applicationBefore == LocalSupplierCashFacts.initial(fact.observed) &&
        fact.applicationBeforeRevision == Revision(1) && (cashChange == null) == (action == LocalSupplierCashAction.UNKNOWN) &&
        (movementWrite != null) == paid)
    val phase = fact.observed.phase
    val after = before.copy(status = when (action) {
        LocalSupplierCashAction.UNKNOWN -> PurchasingSupplierAttemptStatus.OUTCOME_UNKNOWN
        LocalSupplierCashAction.NOT_PAID -> PurchasingSupplierAttemptStatus.NOT_PAID
        LocalSupplierCashAction.CASH_PAID -> PurchasingSupplierAttemptStatus.CASH_PAID
    }, originalBodyDigest = fact.original.bodyDigest, resolutionBodyDigest = if (phase == LocalSupplierCashPhase.RESOLUTION) fact.observed.bodyDigest else null,
        applicationOperationIds = before.applicationOperationIds + operationId)
    requireSupplierAttemptTransition(before, after, operationId, action, phase)
    val basis = purchasingSupplierCashBasis(supplier.row, cut)
    val eventId = DomainId(operationId.value)
    val event = PurchasingSettlementEvent(eventId, if (phase == LocalSupplierCashPhase.ORIGINAL) PurchasingSettlementEventKind.APPLY_ORIGINAL
        else PurchasingSettlementEventKind.APPLY_RESOLUTION, target.invoiceId, basis, PurchasingSource.from(attempt.row), null, null,
        cash.rows.map(PurchasingSource::from), fact.originalSource, fact.resolutionSource,
        if (phase == LocalSupplierCashPhase.RESOLUTION) before.applicationOperationIds.single() else null)
    val changes = mutableListOf(writes.change(LocalSupplierSettlementProfile.ATTEMPT, target.settlementId, attempt,
        PurchasingBody.SettlementAttempt(after)), writes.change(LocalSupplierSettlementProfile.EVENT, eventId, null, PurchasingBody.SettlementEvent(event)))
    val claims = mutableListOf(purchasingAcquisition(LocalSupplierSettlementProfile.EVENT, eventId))
    cashChange?.let { changes += LocalSupplierCashStorage.sessionWrite(cash, it.session) }
    movementWrite?.let { changes += it }
    if (paid) {
        val payment = PurchasingSupplierPayment(target.settlementId, target.supplierId, target, before.amount, phase,
            fact.original.bodyDigest, fact.observed.bodyDigest, supplierEvidence(outcome), PurchasingSource.from(attempt.row), target.attemptId)
        val paymentWrite = writes.change(LocalSupplierSettlementProfile.PAYMENT, target.settlementId, null, PurchasingBody.SupplierPayment(payment))
        changes += paymentWrite; claims += purchasingAcquisition(LocalSupplierSettlementProfile.PAYMENT, target.settlementId)
        val paymentSource = PurchasingSource(paymentWrite.key.kind, paymentWrite.key.id, Revision(1), sha256(paymentWrite.payload.copyBytes()).value)
        if (cut != null) {
            val allocationId = checkNotNull(target.allocationId)
            val allocation = PurchasingSupplierAllocation(allocationId, checkNotNull(target.invoiceId), target.supplierId, payment.id, null,
                before.amount, basis, paymentSource, null, null, null, fact.slot.domain.reasonCode)
            changes += writes.change(LocalSupplierSettlementProfile.ALLOCATION, allocationId, null, PurchasingBody.SettlementAllocation(allocation))
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ALLOCATION, allocationId)
        } else {
            changes += writes.change(LocalSupplierSettlementProfile.ADVANCE, target.settlementId, null,
                PurchasingBody.SupplierAdvance(PurchasingSupplierAdvance(target.settlementId, target.supplierId, payment.id, paymentSource, before.amount)))
            changes += writes.change(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, target.settlementId, null,
                PurchasingBody.AdvanceAllocations(target.settlementId, emptyList()))
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ADVANCE, target.settlementId)
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, target.settlementId)
        }
    }
    cut?.let { changes += writes.change(LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS, it.invoice.value.id, it.settlements.index,
        supplierInvoiceIndex(it, eventId, allocationId = if (paid) target.allocationId else null)) }
    val revisions = (supplierCashRevisions(changes) + LocalSupplierCashRevision(LocalSupplierCashProfile.APPLICATION,
        DomainId(target.factOperation(phase).value), Revision(2))).sortedWith(compareBy<LocalSupplierCashRevision> { it.kind }.thenBy { it.id.value })
    val result = LocalSupplierCashResult.Applied(target, action, operationId, if (paid) before.amount else null,
        basis.remainingDue?.let { if (paid) it - before.amount else it }, if (paid && cut == null) before.amount else null, revisions, phase)
    changes += LocalSupplierCashFacts.applicationWrite(fact.applicationBefore.copy(applicationOperationId = operationId, result = result), fact.applicationBeforeRevision)
    return ProposedOutcome.Apply(LocalSupplierCashCodec.result(result), changes, claims)
}

internal fun supplierAdvanceAllocationEffects(writes: SupplierSettlementWrites, operationId: OperationId,
    request: LocalAllocateSupplierAdvanceV1, supplier: PurchasingSupplierCut, cut: PurchasingInvoiceCut,
    advance: PurchasingAdvanceCut): ProposedOutcome.Apply {
    val basis = purchasingSupplierCashBasis(supplier.row, cut)
    val advanceValue = (advance.advance.value.body as PurchasingBody.SupplierAdvance).value
    val allocation = PurchasingSupplierAllocation(request.allocationId, request.invoice.invoiceId, request.invoice.supplierId,
        advanceValue.paymentId, request.advanceId, request.amount, basis, PurchasingSource.from(advance.payment.row),
        PurchasingSource.from(advance.advance.row), PurchasingSource.from(advance.index.row), advance.unapplied, request.reasonCode)
    val eventId = DomainId(operationId.value)
    val event = PurchasingSettlementEvent(eventId, PurchasingSettlementEventKind.ALLOCATE_ADVANCE, request.invoice.invoiceId,
        basis, null, PurchasingSource.from(advance.advance.row), PurchasingSource.from(advance.index.row), emptyList(), null, null, null)
    val previous = advance.index.value.body as PurchasingBody.AdvanceAllocations
    val changes = listOf(writes.change(LocalSupplierSettlementProfile.ALLOCATION, request.allocationId, null, PurchasingBody.SettlementAllocation(allocation)),
        writes.change(LocalSupplierSettlementProfile.EVENT, eventId, null, PurchasingBody.SettlementEvent(event)),
        writes.change(LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS, request.invoice.invoiceId, cut.settlements.index,
            supplierInvoiceIndex(cut, eventId, allocationId = request.allocationId)),
        writes.change(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, request.advanceId, advance.index,
            previous.copy(allocationIds = previous.allocationIds + request.allocationId)))
    val claims = listOf(purchasingAcquisition(LocalSupplierSettlementProfile.ALLOCATION, request.allocationId),
        purchasingAcquisition(LocalSupplierSettlementProfile.EVENT, eventId)) + if (cut.settlements.index == null)
        listOf(purchasingAcquisition(LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS, request.invoice.invoiceId)) else emptyList()
    val result = LocalSupplierAdvanceAllocationResultV1(request.allocationId, request.invoice.invoiceId, request.advanceId, request.amount,
        checkNotNull(basis.remainingDue) - request.amount, advance.unapplied - request.amount,
        (cut.settlements.index?.row?.revision ?: Revision(0)).next(), advance.index.row.revision.next())
    return ProposedOutcome.Apply(purchasingEncode(result, LocalSupplierAdvanceAllocationResultV1.serializer()), changes, claims)
}

internal fun nonCashAdvanceReserveClaim(advanceId: DomainId): ClaimKey =
    ClaimKey(LocalSupplierSettlementProfile.NON_CASH_ADVANCE_RESERVE, advanceId.value)

internal fun supplierNonCashRecordEffects(
    writes: SupplierSettlementWrites,
    operationId: OperationId,
    recordedAt: UtcInstant,
    request: LocalRecordNonCashSupplierSettlementV1,
    supplier: PurchasingSupplierCut,
    cut: PurchasingInvoiceCut,
    entry: NonCashSettlementEntry,
): ProposedOutcome.Apply {
    val basis = purchasingSupplierCashBasis(supplier.row, cut)
    check(purchasingSupplierSelectionMatches(request.invoice, basis))
    val cleared = entry.status == SettlementClearanceStatus.CLEARED
    val allocationId = if (entry.amountAppliedToInvoice.minor > 0L) checkNotNull(request.allocationId) else null
    val excessAdvanceId = if (entry.excessRecordedAsAdvance.minor > 0L) checkNotNull(entry.excessAdvanceId) else null
    val record = PurchasingNonCashSettlement(
        id = request.settlementId,
        supplierId = request.invoice.supplierId,
        invoiceId = request.invoice.invoiceId,
        instrument = request.instrument,
        documentaryReference = request.documentaryReference,
        evidenceId = request.evidenceId,
        amount = request.amount,
        amountAppliedToInvoice = entry.amountAppliedToInvoice,
        excessRecordedAsAdvance = entry.excessRecordedAsAdvance,
        allocationId = allocationId,
        excessAdvanceId = excessAdvanceId,
        status = entry.status,
        basisBefore = basis,
        reasonCode = request.reasonCode,
        recordOperationId = operationId,
        recordedAt = recordedAt,
        resolvedAt = if (cleared) recordedAt else null,
    )
    val eventId = DomainId(operationId.value)
    val event = PurchasingSettlementEvent(
        id = eventId,
        kind = PurchasingSettlementEventKind.RECORD_NON_CASH,
        invoiceId = request.invoice.invoiceId,
        basisBefore = basis,
        attemptSource = null,
        advanceSource = null,
        advanceAllocationSource = null,
        cashSourcesBefore = emptyList(),
        originalSource = null,
        resolutionSource = null,
        originalUnknownApplicationOperationId = null,
    )
    val nonCashWrite = writes.change(LocalSupplierSettlementProfile.NON_CASH, request.settlementId, null,
        PurchasingBody.NonCashSettlement(record))
    val nonCashSource = PurchasingSource(nonCashWrite.key.kind, nonCashWrite.key.id, Revision(1),
        sha256(nonCashWrite.payload.copyBytes()).value)
    val changes = mutableListOf(
        nonCashWrite,
        writes.change(LocalSupplierSettlementProfile.EVENT, eventId, null, PurchasingBody.SettlementEvent(event)),
    )
    val claims = mutableListOf<ClaimChange>(
        purchasingAcquisition(LocalSupplierSettlementProfile.NON_CASH, request.settlementId),
        purchasingAcquisition(LocalSupplierSettlementProfile.EVENT, eventId),
    )
    if (cut.settlements.index == null) {
        claims += purchasingAcquisition(LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS, request.invoice.invoiceId)
    }
    if (cleared) {
        if (allocationId != null) {
            val allocation = PurchasingSupplierAllocation(
                id = allocationId,
                invoiceId = request.invoice.invoiceId,
                supplierId = request.invoice.supplierId,
                paymentId = record.id,
                advanceId = null,
                amount = entry.amountAppliedToInvoice,
                basisBefore = basis,
                paymentSource = nonCashSource,
                advanceSource = null,
                advanceAllocationSource = null,
                unappliedAdvanceBefore = null,
                reasonCode = request.reasonCode,
            )
            changes += writes.change(LocalSupplierSettlementProfile.ALLOCATION, allocationId, null,
                PurchasingBody.SettlementAllocation(allocation))
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ALLOCATION, allocationId)
        }
        if (excessAdvanceId != null) {
            changes += writes.change(LocalSupplierSettlementProfile.ADVANCE, excessAdvanceId, null,
                PurchasingBody.SupplierAdvance(PurchasingSupplierAdvance(excessAdvanceId, request.invoice.supplierId,
                    record.id, nonCashSource, entry.excessRecordedAsAdvance)))
            changes += writes.change(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, excessAdvanceId, null,
                PurchasingBody.AdvanceAllocations(excessAdvanceId, emptyList()))
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ADVANCE, excessAdvanceId)
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, excessAdvanceId)
        }
    } else if (excessAdvanceId != null) {
        claims += ClaimChange.Acquire(nonCashAdvanceReserveClaim(excessAdvanceId), request.settlementId)
    }
    changes += writes.change(LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS, request.invoice.invoiceId, cut.settlements.index,
        supplierInvoiceIndex(cut, eventId, allocationId = if (cleared) allocationId else null, nonCashSettlementId = request.settlementId))
    val remainingDueAfter = if (cleared) checkNotNull(basis.remainingDue) - entry.amountAppliedToInvoice else checkNotNull(basis.remainingDue)
    val reservedAfter = if (cleared) checkNotNull(basis.reserved) else checkNotNull(basis.reserved) + entry.amountAppliedToInvoice
    val result = LocalNonCashSupplierSettlementResultV1(
        settlementId = record.id,
        invoiceId = record.invoiceId,
        supplierId = record.supplierId,
        instrument = record.instrument,
        documentaryReference = record.documentaryReference,
        status = record.status,
        amountAppliedToInvoice = record.amountAppliedToInvoice,
        excessRecordedAsAdvance = record.excessRecordedAsAdvance,
        allocationId = if (cleared) allocationId else null,
        excessAdvanceId = if (cleared) excessAdvanceId else null,
        remainingDue = remainingDueAfter,
        reservedTotal = reservedAfter,
        settlementRevision = Revision(1),
        invoiceSettlementRevision = (cut.settlements.index?.row?.revision ?: Revision(0)).next(),
    )
    return ProposedOutcome.Apply(purchasingEncode(result, LocalNonCashSupplierSettlementResultV1.serializer()), changes, claims)
}

internal fun supplierNonCashResolveEffects(
    writes: SupplierSettlementWrites,
    operationId: OperationId,
    resolvedAt: UtcInstant,
    request: LocalResolveNonCashSupplierSettlementV1,
    supplier: PurchasingSupplierCut,
    cut: PurchasingInvoiceCut,
    existingRow: PurchasingRow,
): ProposedOutcome.Apply {
    val before = (existingRow.value.body as PurchasingBody.NonCashSettlement).value
    val basis = purchasingSupplierCashBasis(supplier.row, cut)
    check(purchasingSupplierSelectionMatches(request.invoice, basis))
    val nextStatus = if (request.cleared) SettlementClearanceStatus.CLEARED else SettlementClearanceStatus.BOUNCED_REVERSED
    val after = before.copy(
        status = nextStatus,
        resolutionOperationId = operationId,
        resolutionEvidenceId = request.evidenceId,
        resolutionReasonCode = request.reasonCode,
        resolvedAt = resolvedAt,
    )
    requireNonCashTransition(before, after, operationId, request.cleared, request.evidenceId, request.reasonCode, resolvedAt)
    val eventId = DomainId(operationId.value)
    val event = PurchasingSettlementEvent(
        id = eventId,
        kind = PurchasingSettlementEventKind.RESOLVE_NON_CASH,
        invoiceId = request.invoice.invoiceId,
        basisBefore = basis,
        attemptSource = null,
        advanceSource = null,
        advanceAllocationSource = null,
        cashSourcesBefore = emptyList(),
        originalSource = null,
        resolutionSource = null,
        originalUnknownApplicationOperationId = null,
        nonCashSource = PurchasingSource.from(existingRow.row),
    )
    val nonCashWrite = writes.change(LocalSupplierSettlementProfile.NON_CASH, before.id, existingRow,
        PurchasingBody.NonCashSettlement(after))
    val nonCashSource = PurchasingSource(nonCashWrite.key.kind, nonCashWrite.key.id, existingRow.row.revision.next(),
        sha256(nonCashWrite.payload.copyBytes()).value)
    val changes = mutableListOf(
        nonCashWrite,
        writes.change(LocalSupplierSettlementProfile.EVENT, eventId, null, PurchasingBody.SettlementEvent(event)),
    )
    val claims = mutableListOf<ClaimChange>(
        purchasingAcquisition(LocalSupplierSettlementProfile.EVENT, eventId),
    )
    val allocationId = if (request.cleared && after.amountAppliedToInvoice.minor > 0L) checkNotNull(after.allocationId) else null
    val excessAdvanceId = after.excessAdvanceId
    if (excessAdvanceId != null) {
        claims += ClaimChange.Release(nonCashAdvanceReserveClaim(excessAdvanceId), before.id)
    }
    if (request.cleared) {
        if (allocationId != null) {
            val allocation = PurchasingSupplierAllocation(
                id = allocationId,
                invoiceId = after.invoiceId,
                supplierId = after.supplierId,
                paymentId = after.id,
                advanceId = null,
                amount = after.amountAppliedToInvoice,
                basisBefore = basis,
                paymentSource = nonCashSource,
                advanceSource = null,
                advanceAllocationSource = null,
                unappliedAdvanceBefore = null,
                reasonCode = request.reasonCode,
            )
            changes += writes.change(LocalSupplierSettlementProfile.ALLOCATION, allocationId, null,
                PurchasingBody.SettlementAllocation(allocation))
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ALLOCATION, allocationId)
        }
        if (excessAdvanceId != null) {
            changes += writes.change(LocalSupplierSettlementProfile.ADVANCE, excessAdvanceId, null,
                PurchasingBody.SupplierAdvance(PurchasingSupplierAdvance(excessAdvanceId, after.supplierId,
                    after.id, nonCashSource, after.excessRecordedAsAdvance)))
            changes += writes.change(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, excessAdvanceId, null,
                PurchasingBody.AdvanceAllocations(excessAdvanceId, emptyList()))
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ADVANCE, excessAdvanceId)
            claims += purchasingAcquisition(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, excessAdvanceId)
        }
    }
    changes += writes.change(LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS, request.invoice.invoiceId, cut.settlements.index,
        supplierInvoiceIndex(cut, eventId, allocationId = allocationId))
    val remainingDueAfter = if (request.cleared) checkNotNull(basis.remainingDue) - after.amountAppliedToInvoice else checkNotNull(basis.remainingDue)
    val reservedAfter = checkNotNull(basis.reserved) - before.amountAppliedToInvoice
    val result = LocalNonCashSupplierSettlementResultV1(
        settlementId = after.id,
        invoiceId = after.invoiceId,
        supplierId = after.supplierId,
        instrument = after.instrument,
        documentaryReference = after.documentaryReference,
        status = after.status,
        amountAppliedToInvoice = after.amountAppliedToInvoice,
        excessRecordedAsAdvance = after.excessRecordedAsAdvance,
        allocationId = allocationId,
        excessAdvanceId = if (request.cleared) excessAdvanceId else null,
        remainingDue = remainingDueAfter,
        reservedTotal = reservedAfter,
        settlementRevision = existingRow.row.revision.next(),
        invoiceSettlementRevision = checkNotNull(cut.settlements.index).row.revision.next(),
    )
    return ProposedOutcome.Apply(purchasingEncode(result, LocalNonCashSupplierSettlementResultV1.serializer()), changes, claims)
}
