package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*

/** Cold-restart native history qualification for fulfillment/COD commands (#31, #174, #175, #177). */
public class LocalFulfillmentHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalFulfillmentCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalFulfillmentCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalFulfillmentCodec.decode(command.normalized)
        check(LocalFulfillmentCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val current = readFulfillment(command, request.fulfillmentId)
        command.requireRequirement(fulfillmentAuthorizationRequirement(command.scope, request, command.actorId, command.operationId, command.semanticDigest))
        val outcome = proposeFulfillment(command.scope, command.actorId, request, current, command.recordedAt)
        val resources = fulfillmentResources(request.fulfillmentId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireFulfillmentRejection(outcome, resources)
                true
            }
        }
    }
}

/** Cold-restart native history qualification for supplied-unpaid incidents (#31, #176, #177). */
public class LocalSuppliedUnpaidHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalSuppliedUnpaidCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalSuppliedUnpaidCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalSuppliedUnpaidCodec.decode(command.normalized)
        check(LocalSuppliedUnpaidCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val current = readSuppliedUnpaid(command, request.incidentId)
        command.requireRequirement(suppliedUnpaidAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = proposeSuppliedUnpaid(command.scope, command.actorId, request, current, command.recordedAt)
        val resources = suppliedUnpaidResources(request.incidentId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireSuppliedUnpaidRejection(outcome, resources)
                true
            }
        }
    }
}
