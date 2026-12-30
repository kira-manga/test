package com.ukkera.pos.app

import com.ukkera.pos.types.DomainId

/**
 * The food page Back returns to, or null when [this] is already the destination's own page
 * ([root]) and Back should leave the destination. This only chooses the next protected read;
 * the Master still authorizes it.
 */
internal fun LocalFoodUiQuery.backTarget(
    root: LocalFoodUiQuery,
    workflow: LocalWorkflow,
    floorId: DomainId? = null,
): LocalFoodUiQuery? {
    if (this == root) return null
    val target = when (this) {
        is LocalFoodUiQuery.MyChecks -> root
        is LocalFoodUiQuery.Check -> if (afterPortionId != null) copy(afterPortionId = null) else root
        is LocalFoodUiQuery.Menu -> when {
            after != null -> copy(after = null)
            orderId != null -> LocalFoodUiQuery.Check(checkNotNull(orderId))
            else -> root
        }
        is LocalFoodUiQuery.ConfiguredStations -> if (after != null) copy(after = null) else root
        is LocalFoodUiQuery.StationLabel -> LocalFoodUiQuery.ConfiguredStations()
        is LocalFoodUiQuery.StationTasks -> when {
            afterTaskId != null -> copy(afterTaskId = null)
            root == LocalFoodUiQuery.StationLabel(stationId) -> root
            else -> LocalFoodUiQuery.ConfiguredStations()
        }
        is LocalFoodUiQuery.Task -> LocalFoodUiQuery.StationTasks(stationId)
        is LocalFoodUiQuery.Recipients -> LocalFoodUiQuery.Check(orderId)
        is LocalFoodUiQuery.PaymentAttempt -> LocalFoodUiQuery.Check(orderId)
        is LocalFoodUiQuery.TableAssignment -> LocalFoodUiQuery.Check(orderId)
        is LocalFoodUiQuery.Incoming -> if (cursor != null) copy(cursor = null) else root
        is LocalFoodUiQuery.IncomingKnownOrder -> LocalFoodUiQuery.Incoming()
        is LocalFoodUiQuery.OwnPendingPayments -> if (after != null) copy(after = null) else root
        is LocalFoodUiQuery.OwnClaims -> if (after != null) copy(after = null) else root
        is LocalFoodUiQuery.FloorDirectory -> {
            val targetAssignment = assignment
            when {
                after != null -> copy(after = null)
                targetAssignment != null -> LocalFoodUiQuery.TableAssignment(targetAssignment.orderId, targetAssignment.expectedOrderStorageRevision)
                else -> root
            }
        }
        is LocalFoodUiQuery.FloorTables ->
            if (after != null) copy(after = null) else LocalFoodUiQuery.FloorDirectory(assignment = assignment)
        is LocalFoodUiQuery.TableDefinition ->
            if (floorId != null) LocalFoodUiQuery.FloorTables(floorId, assignment = assignment)
            else LocalFoodUiQuery.FloorDirectory(assignment = assignment)
        is LocalFoodUiQuery.Collection, is LocalFoodUiQuery.Receipt, is LocalFoodUiQuery.PaymentOriginal,
        is LocalFoodUiQuery.Refund, is LocalFoodUiQuery.Claim -> root
    }
    return target.takeIf { it != this && it.canAppearIn(workflow) }
}
