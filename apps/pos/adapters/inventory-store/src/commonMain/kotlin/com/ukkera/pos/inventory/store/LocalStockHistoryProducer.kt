package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.RetainedOriginalV2
import com.ukkera.pos.database.RuntimeHistoricalCommand
import com.ukkera.pos.database.RuntimeHistoryBusinessProducer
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
        if (isLegacy && stockNewDocumentId(request) == null && !isInterBranchStockCommand(request)) return false
        val binding = stockAdministrationBinding(request, command.operationId, command.semanticDigest)
        command.requireRequirement(AuthorizationRequirement(stockAdministrationPermission(request), command.scope, binding))
        if (isLegacy) {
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
            return false
        }
        stock.requireHistoricalRelationalProducer(command)
        return true
    }
}
