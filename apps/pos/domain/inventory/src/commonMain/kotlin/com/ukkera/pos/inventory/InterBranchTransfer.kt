package com.ukkera.pos.inventory

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactRational
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.Serializable

/** Exact writer identity in a transfer. A new assignment requires explicit reconciliation. */
@Serializable
public data class InterBranchTransferMaster(
    public val organizationId: DomainId,
    public val companyId: DomainId,
    public val branchId: DomainId,
    public val assignmentId: DomainId,
    public val authorityEpoch: Revision,
)

@Serializable
public data class InterBranchTransferRoute(
    public val source: InterBranchTransferMaster,
    public val destination: InterBranchTransferMaster,
) {
    init {
        guard(
            source.organizationId == destination.organizationId && source.companyId == destination.companyId &&
                source.branchId != destination.branchId && source.assignmentId != destination.assignmentId,
            InventoryFailure.WRONG_SCOPE,
            "Transfer must connect separate authorized writers in the same company",
        )
    }
}

/** Immutable allocation from the source pool's actual dispatch, including its carrying value. */
@Serializable
public data class InterBranchTransferDispatch(
    public val transferId: DomainId,
    public val operationId: OperationId,
    public val route: InterBranchTransferRoute,
    public val sourceWarehouseId: DomainId,
    public val destinationWarehouseId: DomainId,
    public val skuId: DomainId,
    public val lotId: DomainId?,
    public val serialId: DomainId?,
    public val serialRegistrationId: DomainId?,
    public val expiresAt: UtcInstant?,
    public val quantity: Quantity,
    public val carryingValue: Money,
) {
    init {
        positive(quantity)
        guard(carryingValue.minor >= 0, InventoryFailure.NEGATIVE_VALUE, "Negative dispatch value")
        guard((serialId == null) == (serialRegistrationId == null),
            InventoryFailure.UNSAFE_STOCK, "Dispatch requires the original serial registration")
        if (serialId != null) {
            guard(quantity == Quantity.parse(quantity.unitId, "1", quantity.scale),
                InventoryFailure.INVALID_QUANTITY, "Dispatch exactly one unit per serial")
        }
    }
}

/** An append-only destination observation bound to the original dispatch and previous receipt. */
@Serializable
public data class InterBranchTransferReceipt(
    public val transferId: DomainId,
    public val dispatchOperationId: OperationId,
    public val operationId: OperationId,
    public val previousOperationId: OperationId,
    public val revision: Revision,
    public val accepted: Quantity,
    public val acceptedValue: Money,
    public val totalAccepted: Quantity,
    public val totalAcceptedValue: Money,
    public val finalReceipt: Boolean,
)

/** Explicit disposition of a confirmed loss. It never compensates by creating stock or cash. */
@Serializable
public data class InterBranchShortageLoss(
    public val transferId: DomainId,
    public val dispatchOperationId: OperationId,
    public val finalReceiptOperationId: OperationId,
    public val operationId: OperationId,
    public val lossEvidenceId: DomainId,
    public val quantity: Quantity,
    public val carryingValue: Money,
    public val reasonCode: String,
)

/**
 * Deterministic accounting for one allocation. The caller verifies signed originals and the
 * current local authorization before posting. Only the latest confirmed destination receipt
 * advances the source view. Unknown or unacknowledged receipts leave its existing transit intact.
 */
public class InterBranchTransferState private constructor(
    public val dispatch: InterBranchTransferDispatch,
    public val latestReceipt: InterBranchTransferReceipt?,
    public val recordedLoss: InterBranchShortageLoss?,
) {
    public val revision: Revision get() = latestReceipt?.revision ?: Revision(0)
    public val accepted: Quantity get() = latestReceipt?.totalAccepted ?: zeroLike(dispatch.quantity)
    public val acceptedValue: Money get() = latestReceipt?.totalAcceptedValue ?: dispatch.carryingValue.copy(minor = 0)
    public val inTransit: Quantity get() = dispatch.quantity - accepted - (recordedLoss?.quantity ?: zeroLike(dispatch.quantity))
    public val inTransitValue: Money get() = dispatch.carryingValue - acceptedValue -
        (recordedLoss?.carryingValue ?: dispatch.carryingValue.copy(minor = 0))

    /** This is a proposed receipt, to be committed on the destination before it can be signed. */
    public fun receipt(
        destination: InterBranchTransferMaster,
        expectedRevision: Revision,
        operationId: OperationId,
        quantity: Quantity,
        finalReceipt: Boolean,
    ): InterBranchTransferReceipt {
        guard(destination == dispatch.route.destination, InventoryFailure.WRONG_SCOPE, "Wrong receiving writer")
        requireRevision(revision, expectedRevision)
        guard(latestReceipt?.finalReceipt != true, InventoryFailure.INVALID_STATE, "Receiving already closed")
        val predecessor = latestReceipt?.operationId ?: dispatch.operationId
        guard(operationId != dispatch.operationId && operationId != predecessor,
            InventoryFailure.DUPLICATE_SOURCE, "Receipt must have a distinct original operation")
        requireSameUnit(dispatch.quantity, quantity)
        guard(quantity.scaled in 0..inTransit.scaled && (quantity.scaled > 0 || finalReceipt),
            InventoryFailure.INVALID_QUANTITY, "Receipt exceeds available transit or has no observation")
        if (dispatch.serialId != null)
            guard(quantity.scaled == 0L || quantity == dispatch.quantity,
                InventoryFailure.INVALID_QUANTITY, "A serial cannot be split")
        val total = accepted + quantity
        guard(finalReceipt || total < dispatch.quantity, InventoryFailure.INVALID_STATE, "Full receipt must close receiving")
        // Difference of cumulative shares prevents splitting deliveries from changing the source
        // pool's total original value. The last unit receives the exact residual.
        val cumulative = if (total == dispatch.quantity) dispatch.carryingValue else dispatch.carryingValue.copy(
            minor = (minor(dispatch.carryingValue.minor) *
                ExactRational.ratio(total.scaled, dispatch.quantity.scaled)).roundHalfUp(0),
        )
        return InterBranchTransferReceipt(dispatch.transferId, dispatch.operationId, operationId, predecessor,
            revision.next(), quantity, cumulative - acceptedValue, total, cumulative, finalReceipt)
    }

    /** Apply the exact committed receipt in order. Durable operation de-duplication is the writer's job. */
    public fun applyReceipt(
        destination: InterBranchTransferMaster,
        original: InterBranchTransferReceipt,
    ): InterBranchTransferState {
        val expected = receipt(destination, revision, original.operationId, original.accepted, original.finalReceipt)
        guard(original == expected, InventoryFailure.INVALID_ORIGINAL_ALLOCATION, "Receipt does not match this transit cut")
        return InterBranchTransferState(dispatch, original, null)
    }

    /** Only the source's authorized supervisor may submit the exact loss evidence to the writer. */
    public fun confirmLoss(
        source: InterBranchTransferMaster,
        finalReceiptOperationId: OperationId,
        operationId: OperationId,
        lossEvidenceId: DomainId,
        reasonCode: String,
    ): InterBranchTransferState {
        guard(source == dispatch.route.source, InventoryFailure.WRONG_SCOPE, "Wrong shortage writer")
        guard(latestReceipt?.finalReceipt == true && latestReceipt.operationId == finalReceiptOperationId &&
            inTransit.scaled > 0 && recordedLoss == null, InventoryFailure.INVALID_STATE, "No confirmed shortage to resolve")
        guard(operationId != dispatch.operationId && operationId != finalReceiptOperationId,
            InventoryFailure.DUPLICATE_SOURCE, "Loss requires a distinct original operation")
        require(reasonCode.length in 1..128 && reasonCode.all { it in 'a'..'z' || it in '0'..'9' || it in "._-" })
        val loss = InterBranchShortageLoss(dispatch.transferId, dispatch.operationId, finalReceiptOperationId,
            operationId, lossEvidenceId, inTransit, inTransitValue, reasonCode)
        return InterBranchTransferState(dispatch, latestReceipt, loss)
    }

    /** Replay a verified committed settlement against the same final receipt and transit cut. */
    public fun applyLoss(
        source: InterBranchTransferMaster,
        original: InterBranchShortageLoss,
    ): InterBranchTransferState {
        val after = confirmLoss(source, original.finalReceiptOperationId, original.operationId,
            original.lossEvidenceId, original.reasonCode)
        guard(after.recordedLoss == original,
            InventoryFailure.INVALID_ORIGINAL_ALLOCATION, "Settlement does not match this transit cut")
        return after
    }

    public companion object {
        public fun fromDispatch(original: InterBranchTransferDispatch): InterBranchTransferState =
            InterBranchTransferState(original, null, null)
    }
}
