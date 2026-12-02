package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.*
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Money

/** Actual positive ordinary cash drop needed to fund a safe before a float. Reuses the
 * existing complete inert drop validator also used by the financial ancestor program.
 * No handler, reconstructed command/grant, source-shape shortcut or new cash effect. */
internal suspend fun joinCashDropHistory(command: RuntimeHistoricalCommand,
    request: LocalCashRequestV1.DropToSafe): Boolean {
    val original = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
    if (!original.committed || original.nativeOriginalProvenance != null ||
        command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND) return false
    val read = LocalCashHistoryRead(command)
    val cut = read.cash(request.sessionId)
    val before = cut.session.value
    val safe = read.safe(request.receivingCustodyId)
    val transferClaim = LocalSalesStoreProfile.unique("safe_transfer", request.transferId)
    val cashClaim = CashNonSaleStoreProfile.cashSourceClaim(request.transferId)
    check(command.claim(transferClaim) == null && command.claim(cashClaim) == null &&
        command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.TRANSFER_KIND, request.transferId)) == null)
    read.requireUnusedFinancialSource(request.transferId)
    check(safe.value.revision == request.expectedSafeRevision && safe.value.received.currency == request.amount.currency &&
        safe.value.custodianId != command.actorId && before.pendingAttemptIds.isEmpty())
    val after = read.afterSession(before.id)
    val transfer = read.afterTransfer(request.transferId)
    CashTransferOriginalHistory.requireDrop(before, after, transfer, command.actorId, request.expectedRevision,
        request.transferId, request.receivingCustodyId, request.amount, request.evidence.domain(command.actorId))
    SalesSnapshotLinks.requireSafeTransfer(transfer, after)
    val zero = Money(request.amount.currency, 0)
    val movement = LocalCashMovementFact(LocalSalesScope.from(command.scope), request.transferId, command.operationId,
        command.actorId, request.sessionId, CashMovementKind.SAFE_DROP.name, -request.amount, zero, zero,
        request.evidence, null, command.recordedAt)
    val outcome = salesApplied(LocalSalesAction.SAFE_TRANSFER_SENT, transfer.id,
        listOf(LocalSalesRevision(CashNonSaleStoreProfile.SESSION_KIND, after.id, after.revision),
            LocalSalesRevision(LocalSalesStoreProfile.TRANSFER_KIND, transfer.id, transfer.revision)),
        listOf(cashWrite(after, cut.session.stored), transferWrite(transfer, null), rootWrite(LocalSalesStoreProfile.MOVEMENT_KIND,
            transfer.id, movement, LocalCashMovementFact.serializer(), null)),
        listOf(ClaimChange.Acquire(transferClaim, after.id), ClaimChange.Acquire(cashClaim, after.id)), transfer.amount)
    command.requireRequirement(salesAuthorizationRequirement(SecurityAction.CASH_TRANSFER, command.scope, request.sessionId,
        request.expectedRevision, command.operationId, command.semanticDigest, "cash.safe.send", before.custodianId, request.amount))
    command.requireLegacyEffects(outcome as ProposedOutcome.Apply, cashResources(cut) + setOf(cashResource(safe.value.id),
        cashResource(safe.value.custodianId), cashResource(request.transferId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)))
    return true
}
