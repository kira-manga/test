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
        val codClaimUsed = when (request) {
            is LocalFulfillmentRequestV1.CollectCod -> command.claim(LocalFulfillmentCodec.codCollectionClaim(request.codCollectionId)) != null
            is LocalFulfillmentRequestV1.RemitCod -> command.claim(LocalFulfillmentCodec.codRemittanceClaim(request.remittanceId)) != null
            else -> false
        }
        command.requireRequirement(
            fulfillmentAuthorizationRequirement(
                command.scope, request, command.actorId, command.operationId, command.semanticDigest, current?.value,
            ),
        )
        val outcome = proposeFulfillment(command.scope, command.actorId, request, current, command.recordedAt, codClaimUsed)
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
        val collectingSession = if (request is LocalSuppliedUnpaidRequestV1.RecordLaterCollection) {
            readSuppliedUnpaidCashSession(command, request.collectingSessionId)
        } else null
        val cashSourceClaimed = if (request is LocalSuppliedUnpaidRequestV1.RecordLaterCollection) {
            command.claim(CashNonSaleStoreProfile.cashSourceClaim(request.collectionId)) != null ||
                command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.MOVEMENT_KIND, request.collectionId)) != null
        } else false
        command.requireRequirement(
            suppliedUnpaidAuthorizationRequirement(
                command.scope, request, command.actorId, command.operationId, command.semanticDigest,
                collectingSession?.value?.custodianId,
            ),
        )
        val outcome = proposeSuppliedUnpaid(
            command.scope, command.actorId, command.operationId, request, current, command.recordedAt,
            collectingSession, cashSourceClaimed,
        )
        val resources = suppliedUnpaidResources(
            request.incidentId, command.actorId,
            (request as? LocalSuppliedUnpaidRequestV1.RecordLaterCollection)?.collectingSessionId,
        )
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
