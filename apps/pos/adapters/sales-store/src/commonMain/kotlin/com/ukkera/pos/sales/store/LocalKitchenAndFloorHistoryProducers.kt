package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*

/** Cold-restart native history qualification for kitchen routing ACKs & consumed-waste remakes (#30). */
public class LocalKitchenRoutingHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalKitchenRoutingCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalKitchenRoutingCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalKitchenRoutingCodec.decode(command.normalized)
        check(LocalKitchenRoutingCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val current = readKitchenRouting(command, request.recordId)
        val existingRemakeOwner = if (request is LocalKitchenRoutingRequestV1.RecordWasteRemake)
            command.claim(LocalKitchenRoutingCodec.wasteRemakeClaim(request.originalWastePortionId)) else null
        command.requireRequirement(kitchenRoutingAuthorizationRequirement(command.scope, request, command.actorId, command.operationId, command.semanticDigest))
        val outcome = proposeKitchenRouting(command.scope, command.actorId, request, current, existingRemakeOwner, command.recordedAt)
        val resources = kitchenRoutingResources(request.recordId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireKitchenRoutingRejection(outcome, resources)
                true
            }
        }
    }
}

/** Cold-restart native history qualification for floor occupancy, seats, and compatible split/merge (#29). */
public class LocalFloorTableOpsHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalFloorTableOpsCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalFloorTableOpsCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalFloorTableOpsCodec.decode(command.normalized)
        check(LocalFloorTableOpsCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val current = readFloorTableState(command, request.tableId)
        command.requireRequirement(floorTableOpsAuthorizationRequirement(command.scope, request, command.actorId, command.operationId, command.semanticDigest))
        val outcome = proposeFloorTableOps(command.scope, command.actorId, request, current, command.recordedAt)
        val resources = floorTableOpsResources(request.tableId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireFloorTableOpsRejection(outcome, resources)
                true
            }
        }
    }
}
