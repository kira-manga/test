package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.LocalStockFailure
import com.ukkera.pos.inventory.store.LocalStockProductionPlanOutcome
import com.ukkera.pos.inventory.store.LocalStockRejected
import com.ukkera.pos.inventory.store.LocalStockRepository

/** Cold-restart native history qualification for finished production batches, WIP, yield & waste (#28, #164, #166, #423). */
public class LocalProductionBatchHistoryProducer(
    private val stock: LocalStockRepository,
) : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalProductionBatchCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        if (command.command != LocalProductionBatchCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND) return false
        val request = LocalProductionBatchCodec.decode(command.normalized)
        check(LocalProductionBatchCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        command.requireRequirement(productionBatchAuthorizationRequirement(command.scope, request, command.operationId, command.semanticDigest))
        return when (val original = command.original) {
            is RetainedOriginalV2.Streamed -> {
                stock.requireHistoricalRelationalProducer(command)
                true
            }
            is RetainedOriginalV2.Legacy -> {
                val retained = original.evidence
                if (retained.nativeOriginalProvenance != null || retained.committed) return false
                check(retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
                    retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
                    retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
                    retained.normalized == command.normalized && retained.recordedAt == command.recordedAt &&
                    retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                val strictOutcome = try {
                    planProductionBatch(stock.historicalProductionAccess(command), request)
                } catch (rejected: LocalStockRejected) {
                    // Under #564, an earlier ingredient in SendProduction could refuse on a superseded
                    // losing opening chunk's source ID before a later ingredient's permanent sourceClaim
                    // (SOURCE_ALREADY_USED) was reached. Fall through to the historical rule below while
                    // keeping integrity (STORAGE_INCONSISTENT) and cancellation failures fail-closed.
                    if (rejected.failure == LocalStockFailure.SOURCE_ALREADY_USED &&
                        request is LocalProductionBatchRequestV1.SendProduction
                    ) {
                        null
                    } else {
                        throw rejected
                    }
                }
                val rejected = when {
                    strictOutcome is LocalStockProductionPlanOutcome.Reject &&
                        strictOutcome.code == retained.code &&
                        strictOutcome.result == retained.result -> strictOutcome
                    else -> {
                        val pre565Outcome = planProductionBatch(
                            stock.historicalProductionAccess(
                                command,
                                allowHistoricalPre565SupersededConflict = true,
                            ),
                            request,
                        )
                        (pre565Outcome as? LocalStockProductionPlanOutcome.Reject)?.takeIf {
                            it.code == retained.code && it.result == retained.result
                        } ?: return false
                    }
                }
                val resources = productionBatchResources(request.batchId, command.actorId)
                command.requireProductionBatchRejection(ProposedOutcome.Reject(rejected.code, rejected.result), resources)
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
