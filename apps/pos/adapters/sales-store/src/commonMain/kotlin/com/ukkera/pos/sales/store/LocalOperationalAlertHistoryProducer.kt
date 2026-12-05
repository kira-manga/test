package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*

/** Cold-restart native history qualification for operational alert commands (#180). */
public class LocalOperationalAlertHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalOperationalAlertCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalOperationalAlertCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalOperationalAlertCodec.decode(command.normalized)
        check(LocalOperationalAlertCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val current = readStoredAlert(command, request.alertId)
        val dedupOwner = if (request is LocalOperationalAlertRequestV1.Raise) {
            command.claim(LocalOperationalAlertCodec.dedupClaim(request.dedupKey))
        } else null
        command.requireRequirement(alertAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = proposeOperationalAlert(command.scope, command.actorId, command.operationId, request, current, dedupOwner, command.recordedAt)
        val resources = alertResources(request.alertId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireOperationalAlertRejection(outcome, resources)
                true
            }
        }
    }
}
