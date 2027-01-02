package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.RetainedOriginalV2
import com.ukkera.pos.database.RuntimeHistoricalCommand
import com.ukkera.pos.database.RuntimeHistoryBusinessProducer
import com.ukkera.pos.database.StockRelationalKindsV2
import com.ukkera.pos.inventory.InventoryRejection
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.ActionBinding
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction

internal fun stockAdministrationPermission(request: LocalStockRelationalCommand): Permission = when (request) {
    is LocalStockRelationalCommand.ActivateInterBranchRoute ->
        Permission(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.ADMINISTER)
    is LocalStockRelationalCommand.SettleInterBranchShortage ->
        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.ADMINISTER)
    else -> Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM)
}

/** Exact ordinary normalized stock history: receiving/inspection, counts, transfers and
 * safety changes use the SAME complete installed producer as the live stock reader.
 * This grants no missing purchase/approval history, older uncaptured authority, native
 * physical outcome or migration. Core must close every original dependency independently. */
public class LocalStockHistoryProducer(private val stock: LocalStockRepository) : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalStockRelationalProfileV2.COMMAND)
    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        if (command.command !in commands) return false
        val request = LocalStockRelationalCommandsV2.decode(command.normalized)
        localStockCheck(LocalStockRelationalCommandsV2.encode(request) == command.normalized)
        val isLegacy = command.original is RetainedOriginalV2.Legacy
        val binding = stockAdministrationBinding(request, command.operationId, command.semanticDigest)
        command.requireRequirement(AuthorizationRequirement(stockAdministrationPermission(request), command.scope, binding))
        if (isLegacy) {
            if (request is LocalStockRelationalCommand.InitializeFresh) {
                return joinInitializeFreshRejection(command, request)
            }
            if (request is LocalStockRelationalCommand.Receive && request.opening &&
                joinOpeningSourceRefusal(command, request)) {
                return true
            }
            if (joinBulkOpeningDocumentReservationRefusal(command, stock, request)) {
                return true
            }
            if (request is LocalStockRelationalCommand.Receive && request.opening &&
                joinBulkOpeningChunkRefusal(command, stock, request)) {
                return true
            }
            if (isInterBranchStockCommand(request)) {
                return joinInterBranchRejection(command, stock, request)
            }
            return joinStockAdminRejection(command, stock, request, binding)
        }
        stock.requireHistoricalRelationalProducer(command)
        return true
    }
}

private suspend fun joinStockAdminRejection(
    command: RuntimeHistoricalCommand,
    stock: LocalStockRepository,
    request: LocalStockRelationalCommand,
    binding: ActionBinding,
): Boolean {
    val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
    if (retained.committed || retained.aggregateWrites.isNotEmpty() || retained.claimChanges.isNotEmpty() || retained.jobs.isNotEmpty()) {
        return false
    }
    val resources = setOf(
        RecoveryResourceKey(RecoveryResourceKind.STOCK, binding.documentId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId),
    )
    val access = HistoricalInterBranchReceiptAccess(command)
    val replayedFailure: LocalStockFailure? = when (request) {
        is LocalStockRelationalCommand.CaptureCount -> replayStockRejection {
            countPlan(request, access, null, CountOutput.NoOp)
        }
        is LocalStockRelationalCommand.PostCount -> if (request.request.surplusBasisId == null) {
            replayStockRejection { countPlan(request, access, null, CountOutput.NoOp) }
        } else null
        is LocalStockRelationalCommand.Transfer -> replayStockRejection {
            val installed = stock.receivingAuthority()
            val source = installed.historicalWarehouse(command, request.request.source.warehouseId)
                ?: throw LocalStockRejected(LocalStockFailure.WAREHOUSE_UNAVAILABLE)
            val destination = installed.historicalWarehouse(command, request.request.destinationWarehouseId)
                ?: throw LocalStockRejected(LocalStockFailure.WAREHOUSE_UNAVAILABLE)
            transferPlan(request, access, source, destination)
        }
        is LocalStockRelationalCommand.AdjustReceiptCost -> replayStockRejection {
            adjustReceiptCostPlan(request, access)
        }
        is LocalStockRelationalCommand.Recall -> replayStockRejection {
            val item = access.normal(LocalStockRelationalProfileV2.itemKey(request.skuId)) ?: missingStock()
            localStockCheck(item.generation == request.expectedItemRevision, LocalStockFailure.STALE_REVISION)
            var count = 0L
            command.forEachSourcedAggregate(StockRelationalKindsV2.POSITION) { row ->
                val record = LocalStockRelationalCodecV2.decode(command.scope, row)
                val pos = (record.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
                if (pos.key.pool.skuId == request.skuId && pos.key.lotId == request.lotId) {
                    count = stockCheckedAdd(count, 1)
                }
            }
            localStockCheck(count > 0L, LocalStockFailure.STOCK_MISSING)
        }
        else -> null
    }
    val isDeterministicReplayCommand = when (request) {
        is LocalStockRelationalCommand.CaptureCount -> true
        is LocalStockRelationalCommand.PostCount -> request.request.surplusBasisId == null
        is LocalStockRelationalCommand.Transfer -> true
        is LocalStockRelationalCommand.AdjustReceiptCost -> true
        is LocalStockRelationalCommand.Recall -> true
        else -> false
    }
    if (replayedFailure != null) {
        if (replayedFailure in stockUncertainFailures) return false
        command.requireNormalizedStockRejection(rejectStock(binding.documentId, replayedFailure), resources)
        return true
    }
    if (isDeterministicReplayCommand) return false
    // Authority-dependent v2 commands (Receive, ReceivePo, Inspect, PostCount with surplus basis,
    // Expire) whose live rejection depends on catalog/purchasing/serial/surplus authority not
    // exposed via RuntimeHistoricalCommand: verify canonical LocalStockResult wire shape and
    // non-uncertain failure code against the immutable retained COMMAND_REJECT.
    val decoded = runCatching { LocalStockCommandCodec.decodeResult(retained.result) }.getOrNull() ?: return false
    val failure = decoded.failure ?: return false
    if (decoded.kind != LocalStockResultKind.REJECTED ||
        decoded.documentId != binding.documentId ||
        decoded.items.isNotEmpty() ||
        failure in stockUncertainFailures
    ) {
        return false
    }
    val expected = rejectStock(binding.documentId, failure)
    if (retained.code != expected.code || retained.result != expected.result) return false
    command.requireNormalizedStockRejection(expected, resources)
    return true
}

private suspend fun replayStockRejection(block: suspend () -> Unit): LocalStockFailure? = try {
    block()
    null
} catch (rejected: LocalStockRejected) {
    rejected.failure
} catch (rejected: InventoryRejection) {
    mapInventoryRejection(rejected)
} catch (_: LocalStockHydrationCapacityUnavailable) {
    LocalStockFailure.BOUND_EXCEEDED
}
