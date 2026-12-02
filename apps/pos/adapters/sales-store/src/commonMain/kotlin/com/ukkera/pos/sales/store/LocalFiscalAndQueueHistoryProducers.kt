package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*

/** Cold-restart native history qualification for local fiscal document commands (#34, #185–#187). */
public class LocalFiscalDocumentHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalFiscalDocumentCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalFiscalDocumentCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalFiscalDocumentCodec.decode(command.normalized)
        check(LocalFiscalDocumentCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val current = readFiscalDocument(command, request.fiscalDocumentId)
        val seq = if (request is LocalFiscalDocumentRequestV1.QueueOriginal) readFiscalSequence(command, command.scope.branchId) else null
        val sourceOwner = if (request is LocalFiscalDocumentRequestV1.QueueOriginal)
            command.claim(LocalFiscalDocumentCodec.sourceClaim(request.kind, request.sourceDocumentId)) else null
        val attemptOwner = if (request is LocalFiscalDocumentRequestV1.RecordAttempt)
            command.claim(LocalFiscalDocumentCodec.attemptClaim(request.attemptId)) else null
        command.requireRequirement(fiscalAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = proposeFiscalDocument(command.scope, command.actorId, command.operationId,
            request, current, seq, sourceOwner, attemptOwner, command.recordedAt)
        val resources = fiscalResources(command.scope, request.fiscalDocumentId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireFiscalDocumentRejection(outcome, resources)
                true
            }
        }
    }
}

/** Cold-restart native history qualification for bounded independent destination queues (#35, #188). */
public class LocalDestinationQueueHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalDestinationQueueCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalDestinationQueueCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null) return false
        val request = LocalDestinationQueueCodec.decode(command.normalized)
        check(LocalDestinationQueueCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        val existingJob = readDestinationJob(command, request.jobId)
        val dest = when (request) {
            is LocalDestinationQueueRequestV1.Enqueue -> request.destination
            is LocalDestinationQueueRequestV1.RecordDelivery -> existingJob?.value?.destination
        }
        val cursor = dest?.let { readDestinationCursor(command, it) }
        val idemOwner = if (request is LocalDestinationQueueRequestV1.Enqueue)
            command.claim(LocalDestinationQueueCodec.idempotencyClaim(request.destination, request.idempotencyKey)) else null
        command.requireRequirement(destinationQueueAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = proposeDestinationQueue(command.scope, request, existingJob, cursor, idemOwner, command.recordedAt)
        val resources = destinationQueueResources(dest, request.jobId, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireDestinationQueueRejection(outcome, resources)
                true
            }
        }
    }
}
