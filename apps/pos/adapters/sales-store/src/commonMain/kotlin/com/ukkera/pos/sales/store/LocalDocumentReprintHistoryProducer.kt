package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*

/** Cold-restart native history qualification for marked document reprint commands (#33, #184). */
public class LocalDocumentReprintHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalImmutableDocumentCodec.REPRINT_COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalImmutableDocumentCodec.REPRINT_COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalImmutableDocumentCodec.decodeReprint(command.normalized)
        check(LocalImmutableDocumentCodec.encodeReprint(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val existingReprint = readReprintRecord(command, request.reprintId)
        val docId = when (request) {
            is LocalDocumentReprintRequestV1.Begin -> request.documentId
            is LocalDocumentReprintRequestV1.RecordOutcome -> existingReprint?.value?.documentId
        }
        val head = docId?.let { readReprintHead(command, it) }
        val targetExists = if (request is LocalDocumentReprintRequestV1.Begin) reprintTargetExists(command, request) else true
        val ownerActorId = if (request is LocalDocumentReprintRequestV1.RecordOutcome)
            existingReprint?.value?.requestedByActorId ?: command.actorId else null
        command.requireRequirement(reprintAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest, ownerActorId))
        val outcome = proposeDocumentReprint(command.scope, command.actorId, command.operationId,
            request, existingReprint, head, targetExists, command.recordedAt)
        val resources = reprintResources(request.reprintId, docId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireDocumentReprintRejection(outcome, resources)
                true
            }
        }
    }
}
