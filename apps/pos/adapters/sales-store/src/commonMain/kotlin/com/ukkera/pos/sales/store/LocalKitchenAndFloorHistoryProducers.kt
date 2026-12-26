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
        val originalWastePortion = if (request is LocalKitchenRoutingRequestV1.RecordWasteRemake) {
            command.aggregateSource(LocalFoodProfileV1.key(LocalFoodProfileV1.PORTION, request.originalWastePortionId))?.row
                ?.let { row -> foodStoredEnvelope(row.schema, row.payload).body }
        } else null
        val referential = when (request) {
            is LocalKitchenRoutingRequestV1.EnqueueRoute -> {
                val orderRow = command.aggregateSource(LocalFoodProfileV1.key(LocalFoodProfileV1.ORDER, request.orderId))?.row
                val order = orderRow?.takeIf { it.schema != LocalFoodMergedProfileV1.ORDER_SCHEMA }
                    ?.let { row -> foodStoredEnvelope(row.schema, row.payload).body as? FoodBodyV1.Order }
                val portion = command.aggregateSource(LocalFoodProfileV1.key(LocalFoodProfileV1.PORTION, request.portionId))?.row
                    ?.let { row -> foodStoredEnvelope(row.schema, row.payload).body }
                val stationConfigured = command.aggregateSource(AggregateKey(KITCHEN_STATION_CONFIG_KIND, request.stationId))?.row != null
                val stationIndexed = command.aggregateSource(LocalFoodProfileV1.key(LocalFoodProfileV1.STATION_INDEX, request.stationId))?.row != null
                KitchenRoutingReferentialContext(
                    order = order,
                    portion = portion,
                    stationConfiguredOrIndexed = stationConfigured || stationIndexed,
                )
            }
            is LocalKitchenRoutingRequestV1.RecordWasteRemake -> {
                val orderRow = command.aggregateSource(LocalFoodProfileV1.key(LocalFoodProfileV1.ORDER, request.orderId))?.row
                val order = orderRow?.takeIf { it.schema != LocalFoodMergedProfileV1.ORDER_SCHEMA }
                    ?.let { row -> foodStoredEnvelope(row.schema, row.payload).body as? FoodBodyV1.Order }
                val replacementPortion = command.aggregateSource(LocalFoodProfileV1.key(LocalFoodProfileV1.PORTION, request.replacementPortionId))?.row
                    ?.let { row -> foodStoredEnvelope(row.schema, row.payload).body }
                val existingReplacementOwner = command.claim(LocalKitchenRoutingCodec.replacementRemakeClaim(request.replacementPortionId))
                KitchenRoutingReferentialContext(
                    order = order,
                    portion = originalWastePortion,
                    replacementPortion = replacementPortion,
                    existingReplacementClaimOwner = existingReplacementOwner,
                )
            }
            else -> null
        }
        var observedOrder: FoodBodyV1.Order? = null
        val requiredOwner = kitchenRoutingRequiredOwnerId(
            request = request,
            actorId = command.actorId,
            current = current?.value,
            observeOrder = { orderId ->
                val row = command.aggregateSource(LocalFoodProfileV1.key(LocalFoodProfileV1.ORDER, orderId))?.row
                    ?: return@kitchenRoutingRequiredOwnerId null
                (foodStoredEnvelope(row.schema, row.payload).body as? FoodBodyV1.Order)?.also { observedOrder = it }
            },
        )
        val primaryRequirement = kitchenRoutingAuthorizationRequirement(
            command.scope, request, command.actorId, command.operationId, command.semanticDigest, requiredOwner,
        )
        val allowLegacyCrossActorFallback =
            (request is LocalKitchenRoutingRequestV1.AcknowledgeRoute ||
                request is LocalKitchenRoutingRequestV1.RecordRouteFailure) &&
                observedOrder == null &&
                requiredOwner != command.actorId
        try {
            command.requireRequirement(primaryRequirement)
        } catch (mismatch: IllegalArgumentException) {
            if (!allowLegacyCrossActorFallback) throw mismatch
            command.requireRequirement(
                kitchenRoutingAuthorizationRequirement(
                    command.scope, request, command.actorId, command.operationId, command.semanticDigest, command.actorId,
                ),
            )
        }
        val legacyOmitReplacementClaim = request is LocalKitchenRoutingRequestV1.RecordWasteRemake &&
            retained.committed &&
            retained.claimChanges.none { it.key == LocalKitchenRoutingCodec.replacementRemakeClaim(request.replacementPortionId) }
        val legacyUnchecked = (request is LocalKitchenRoutingRequestV1.RecordWasteRemake && originalWastePortion == null && retained.committed) ||
            (request is LocalKitchenRoutingRequestV1.EnqueueRoute && referential?.order == null && retained.committed)
        val outcome = proposeKitchenRouting(
            scope = command.scope,
            actorId = command.actorId,
            request = request,
            current = current,
            existingRemakeOwner = existingRemakeOwner,
            recordedAt = command.recordedAt,
            originalWastePortion = originalWastePortion,
            legacyUncheckedPortionReplay = legacyUnchecked,
            referential = referential,
            legacyOmitReplacementClaim = legacyOmitReplacementClaim,
        )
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

/** Cold-restart native history qualification for floor occupancy, seats, and atomic payable check split/merge (#29, #431). */
public class LocalFloorTableOpsHistoryProducer(
    private val stock: com.ukkera.pos.inventory.store.LocalStockRepository,
) : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalFloorTableOpsCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        if (command.command != LocalFloorTableOpsCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND) return false
        val request = LocalFloorTableOpsCodec.decode(command.normalized)
        check(LocalFloorTableOpsCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val requiredOwner = floorRequiredOwnerId(
            request = request,
            actorId = command.actorId,
            observeTable = { tableId -> readFloorTableState(command, tableId)?.value },
            observeOrder = { orderId ->
                val row = command.aggregateSource(LocalFoodProfileV1.key(LocalFoodProfileV1.ORDER, orderId))?.row
                    ?: return@floorRequiredOwnerId null
                foodStoredEnvelope(row.schema, row.payload).body as? FoodBodyV1.Order
            },
        )
        command.requireRequirement(
            floorTableOpsAuthorizationRequirement(
                command.scope, request, command.actorId, command.operationId, command.semanticDigest, requiredOwner,
            ),
        )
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
                val access = HistoricalRejectedFloorTableOpsAccess(command)
                val primaryPlan = planFloorTableOps(
                    access,
                    command.actorId, command.operationId, request, command.recordedAt,
                )
                val plan = if ((primaryPlan !is FloorTableOpsPlan.Reject ||
                        primaryPlan.code != retained.code ||
                        primaryPlan.resultBytes != retained.result) &&
                    (request is LocalFloorTableOpsRequestV1.SeatGuests ||
                        request is LocalFloorTableOpsRequestV1.SplitCheck ||
                        request is LocalFloorTableOpsRequestV1.AssignSeat)
                ) {
                    planFloorTableOps(
                        access,
                        command.actorId, command.operationId, request, command.recordedAt,
                        replay = FloorReplayCompatibility(
                            legacyPartialTableProjection = true,
                            legacyPre522OptionalOrder = request is LocalFloorTableOpsRequestV1.SeatGuests,
                        ),
                    )
                } else {
                    primaryPlan
                }
                val rejected = plan as? FloorTableOpsPlan.Reject ?: return false
                val resources = floorTableOpsResources(request.tableId, command.actorId)
                command.requireFloorTableOpsRejection(ProposedOutcome.Reject(rejected.code, rejected.resultBytes), resources)
                true
            }
        }
    }
}
