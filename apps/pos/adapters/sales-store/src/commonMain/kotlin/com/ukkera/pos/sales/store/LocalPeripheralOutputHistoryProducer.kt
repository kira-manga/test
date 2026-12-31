package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*

/** Cold-restart native history qualification for durable peripheral output jobs & drawer hardware audit (#41, #202, #204). */
public class LocalPeripheralOutputHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalPeripheralOutputCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalPeripheralOutputCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalPeripheralOutputCodec.decode(command.normalized)
        check(LocalPeripheralOutputCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val currentRecord = readPeripheralOutputRecord(command, request.recordId)
        val routeRecord = when (request) {
            is LocalPeripheralOutputRequestV1.EnqueueOriginalJob -> readPeripheralOutputRecord(command, request.routeId)
            is LocalPeripheralOutputRequestV1.IssueMarkedReprint -> readPeripheralOutputRecord(command, request.routeId)
            is LocalPeripheralOutputRequestV1.TriggerDrawerKick -> readPeripheralOutputRecord(command, request.routeId)
            else -> null
        }
        val parentJobRecord = when (request) {
            is LocalPeripheralOutputRequestV1.IssueMarkedReprint -> readPeripheralOutputRecord(command, request.parentJobId)
            else -> null
        }
        val existingClaimOwner = when (request) {
            is LocalPeripheralOutputRequestV1.EnqueueOriginalJob ->
                command.claim(LocalPeripheralOutputCodec.originalClaim(request.sourceKind, request.sourceDocumentId, request.routeId))
            is LocalPeripheralOutputRequestV1.IssueMarkedReprint ->
                command.claim(LocalPeripheralOutputCodec.reprintClaim(request.parentJobId, request.reprintSequence))
            else -> null
        }
        val targetJobCreator = ((currentRecord?.value ?: parentJobRecord?.value) as? PeripheralOutputStoredBodyV1.Job)?.view?.createdBy
        command.requireRequirement(
            peripheralOutputAuthorizationRequirement(
                command.scope, request, command.actorId, command.operationId, command.semanticDigest, targetJobCreator,
            ),
        )
        val outcome = proposePeripheralOutput(
            command.scope, command.actorId, request,
            currentRecord, routeRecord, parentJobRecord, existingClaimOwner, command.recordedAt,
        )
        val resources = peripheralOutputResources(request.recordId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requirePeripheralOutputRejection(outcome, resources)
                true
            }
        }
    }
}
