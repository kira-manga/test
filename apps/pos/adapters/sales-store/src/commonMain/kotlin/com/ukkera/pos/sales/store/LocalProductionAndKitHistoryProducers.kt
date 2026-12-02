package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*

/** Cold-restart native history qualification for finished production batches, WIP, yield & waste (#28, #164, #166). */
public class LocalProductionBatchHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalProductionBatchCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalProductionBatchCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalProductionBatchCodec.decode(command.normalized)
        check(LocalProductionBatchCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val current = readProductionBatch(command, request.batchId)
        command.requireRequirement(productionBatchAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = proposeProductionBatch(command.scope, request, current, command.recordedAt)
        val resources = productionBatchResources(request.batchId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireProductionBatchRejection(outcome, resources)
                true
            }
        }
    }
}

/** Cold-restart native history qualification for recipe/kit graph definitions & mixed-fulfillment kit orders (#28, #163, #165, #166). */
public class LocalConfigurableKitHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalConfigurableKitCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalConfigurableKitCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalConfigurableKitCodec.decode(command.normalized)
        check(LocalConfigurableKitCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val current = readConfigurableKitRecord(command, request.recordId)
        val defId = (request as? LocalConfigurableKitRequestV1.AllocateKitOrder)?.kitDefinitionId
        val definitionRow = defId?.let { readConfigurableKitRecord(command, it) }
        command.requireRequirement(configurableKitAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = proposeConfigurableKit(command.scope, request, current, definitionRow, command.recordedAt)
        val resources = configurableKitResources(request.recordId, defId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireConfigurableKitRejection(outcome, resources)
                true
            }
        }
    }
}
