package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*

/** Cold-restart native history qualification for branch authority handover, fencing & old-device return reconciliation (#37). */
public class LocalAuthorityHandoverHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalAuthorityHandoverCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalAuthorityHandoverCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalAuthorityHandoverCodec.decode(command.normalized)
        check(LocalAuthorityHandoverCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val currentRecord = readAuthorityHandoverRecord(command, request.recordId)
        command.requireRequirement(authorityHandoverAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = proposeAuthorityHandover(command.scope, command.actorId, request, currentRecord, command.recordedAt)
        val resources = authorityHandoverResources(request.recordId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireAuthorityHandoverRejection(outcome, resources)
                true
            }
        }
    }
}
