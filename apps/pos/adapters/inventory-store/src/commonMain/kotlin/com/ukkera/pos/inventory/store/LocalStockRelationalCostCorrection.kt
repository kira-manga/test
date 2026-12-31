package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.types.*
import kotlinx.serialization.Serializable

internal const val STOCK_COST_CORRECTION_EFFECT_V2: String = "local.stock.v2.cost-correction"

@Serializable
internal data class StockReceiptCostAdjustmentRequestWire(
    val adjustmentId: DomainId,
    val skuId: DomainId,
    val warehouseId: DomainId,
    val expectedItemRevision: Revision,
    val expectedPoolRevision: Revision,
    val sourceId: DomainId,
    val receiptId: DomainId,
    val targetDelta: Money,
    val reasonCode: String,
) {
    fun restore(): LocalReceiptCostAdjustmentRequest = LocalReceiptCostAdjustmentRequest(
        adjustmentId = adjustmentId,
        skuId = skuId,
        warehouseId = warehouseId,
        expectedItemRevision = expectedItemRevision,
        expectedPoolRevision = expectedPoolRevision,
        sourceId = sourceId,
        receiptId = receiptId,
        targetDelta = targetDelta,
        reasonCode = reasonCode,
    )

    companion object {
        fun from(value: LocalReceiptCostAdjustmentRequest): StockReceiptCostAdjustmentRequestWire =
            StockReceiptCostAdjustmentRequestWire(
                adjustmentId = value.adjustmentId,
                skuId = value.skuId,
                warehouseId = value.warehouseId,
                expectedItemRevision = value.expectedItemRevision,
                expectedPoolRevision = value.expectedPoolRevision,
                sourceId = value.sourceId,
                receiptId = value.receiptId,
                targetDelta = value.targetDelta,
                reasonCode = value.reasonCode,
            )
    }
}

@Serializable
internal data class StockAdjustReceiptCostRequestV2Wire(
    val action: Int,
    val operationId: OperationId,
    val request: StockReceiptCostAdjustmentRequestWire,
) {
    fun restore(): LocalStockRelationalCommand.AdjustReceiptCost {
        localStockCheck(action == 16)
        return LocalStockRelationalCommand.AdjustReceiptCost(operationId, request.restore())
    }
}

@Serializable
internal data class StockCostCorrectionWire(
    val request: StockReceiptCostAdjustmentRequestWire,
    val adjustedBy: DomainId,
    val recordedAt: UtcInstant,
    val netDelta: Money,
    val heldDelta: Money,
    val consumedDelta: Money,
    val calculationVersion: String,
)

private class ReconstructedPoolHistory(
    val events: MutableList<Pair<DomainId, StockRelationalBody.ValueEvent>> = mutableListOf(),
    val slicesByEvent: LinkedHashMap<DomainId, MutableList<StockRelationalBody.ValueSlice>> = linkedMapOf(),
    val edgesByEvent: LinkedHashMap<DomainId, StockRelationalBody.TransferEdge> = linkedMapOf(),
    val targetsBySource: LinkedHashMap<DomainId, StockRelationalBody.ValueTarget> = linkedMapOf(),
)

/**
 * Deterministic landed-cost correction on normalized relational stock storage.
 * Reconstructs the complete company-owned valuation frontier for the SKU from verified
 * `PoolValues` rows, delegates calculation to [InventoryPlanner.adjustReceiptCost], and emits
 * [StockValueEventKind.CORRECTION], [StockRelationalBody.ValueTarget], updated [StockRelationalBody.Pool]s,
 * and the immutable [LocalStockStoreProfile.COST_CORRECTION_DOCUMENT].
 */
internal suspend fun adjustReceiptCostPlan(
    command: LocalStockRelationalCommand.AdjustReceiptCost,
    read: StockReceiptAccess,
): StockReceiptPlan {
    localStockCheck(command.operationId == read.operationId)
    val input = command.request
    localStockCheck(StockReceiptCostAdjustmentRequestWire.from(input).restore() == input)
    val activation = read.normal(LocalStockRelationalProfileV2.activationKey(read.scope.branchId)) ?: unavailableProducer()
    localStockCheck(activation.body is StockRelationalBody.Activation && stockActivationShape(activation.body))
    val documentKey = AggregateKey(LocalStockStoreProfile.COST_CORRECTION_DOCUMENT, input.adjustmentId)
    localStockCheck(
        read.document(documentKey) == null &&
            read.claim(LocalStockStoreProfile.documentClaim(input.adjustmentId)) == null &&
            read.claim(LocalStockStoreProfile.sourceClaim(input.adjustmentId)) == null,
        LocalStockFailure.SOURCE_ALREADY_USED,
    )
    if (read.enforcesBulkOpeningReceiptReservation(input.adjustmentId)) {
        localStockCheck(
            read.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(input.adjustmentId)) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
    }
    val item = read.normal(LocalStockRelationalProfileV2.itemKey(input.skuId)) ?: missingStock()
    val metadata = item.body as? StockRelationalBody.Item ?: inconsistentStock()
    localStockCheck(
        item.generation == input.expectedItemRevision &&
            read.claim(LocalStockStoreProfile.itemClaim(input.skuId)) == input.skuId,
        LocalStockFailure.STALE_REVISION,
    )
    val inventoryScope = InventoryScope(read.scope.companyId, read.scope.branchId)
    val targetPoolKey = StockPoolKey(inventoryScope, input.skuId, input.warehouseId, StockOwnership.CompanyOwned)
    val ownedPositions = mutableListOf<StockPosition>()
    val ownedPoolKeys = linkedSetOf<StockPoolKey>()
    read.range(StockQueryV2.SkuPositions(input.skuId)) { row ->
        val position = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
        if (position.key.pool.ownership == StockOwnership.CompanyOwned) {
            ownedPositions += position
            ownedPoolKeys += position.key.pool
        }
    }
    localStockCheck(targetPoolKey in ownedPoolKeys, LocalStockFailure.STOCK_MISSING)
    val orderedPoolKeys = ownedPoolKeys.sortedBy { it.warehouseId.value }
    val currentPools = linkedMapOf<StockPoolKey, InventoryPoolProjection>()
    val poolHistories = linkedMapOf<StockPoolKey, ReconstructedPoolHistory>()
    val unitZero = Quantity(metadata.unitId, 0L, metadata.scale)
    for (poolKey in orderedPoolKeys) {
        val poolRow = read.normal(LocalStockRelationalProfileV2.poolKey(poolKey)) ?: inconsistentStock()
        val proj = (poolRow.body as? StockRelationalBody.Pool)?.value ?: inconsistentStock()
        currentPools[poolKey] = proj
        val history = ReconstructedPoolHistory()
        requireReceiptPoolBefore(read, poolKey, proj, unitZero, observeRow = { row ->
            when (val body = row.body) {
                is StockRelationalBody.ValueEvent -> history.events += row.key.id to body
                is StockRelationalBody.ValueSlice -> history.slicesByEvent.getOrPut(body.eventId) { mutableListOf() } += body
                is StockRelationalBody.TransferEdge -> history.edgesByEvent[body.eventId] = body
                is StockRelationalBody.ValueTarget -> history.targetsBySource[body.sourceId] = body
                else -> Unit
            }
        })
        poolHistories[poolKey] = history
    }
    val targetPoolProj = currentPools.getValue(targetPoolKey)
    localStockCheck(targetPoolProj.revision == input.expectedPoolRevision, LocalStockFailure.STALE_REVISION)
    localStockCheck(input.targetDelta.currency == targetPoolProj.carryingValue.currency, LocalStockFailure.INVALID_QUANTITY)

    val targetHistory = poolHistories.getValue(targetPoolKey)
    val (origReceiptEventId, origReceiptEvent) = targetHistory.events.singleOrNull { it.second.sourceId == input.receiptId }
        ?: throw LocalStockRejected(LocalStockFailure.ORIGINAL_RECEIPT_REQUIRED)
    localStockCheck(origReceiptEvent.event == StockValueEventKind.RECEIVE, LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE)
    val adjustedOriginalMinor = checkedAddSigned(origReceiptEvent.originalValueDelta.minor, input.targetDelta.minor)
    localStockCheck(
        origReceiptEvent.originalValueDelta.currency == input.targetDelta.currency &&
            adjustedOriginalMinor != null && adjustedOriginalMinor >= 0L,
        LocalStockFailure.INVALID_QUANTITY,
    )
    // Verify charge source is not bound to a different pool or receipt.
    for ((poolKey, history) in poolHistories) {
        val existing = history.targetsBySource[input.sourceId] ?: continue
        localStockCheck(
            poolKey == targetPoolKey && existing.originalEventId == origReceiptEventId,
            LocalStockFailure.ORIGINAL_RECEIPT_REQUIRED,
        )
    }

    val states = orderedPoolKeys.associateWith {
        MovingAverageState.empty(metadata.unitId, metadata.scale, targetPoolProj.carryingValue.currency)
    }.toMutableMap()
    val cursors = orderedPoolKeys.associateWith { 0 }.toMutableMap()
    while (orderedPoolKeys.any { cursors.getValue(it) < poolHistories.getValue(it).events.size }) {
        var advanced = false
        for (poolKey in orderedPoolKeys) {
            val history = poolHistories.getValue(poolKey)
            val idx = cursors.getValue(poolKey)
            val (eventId, event) = history.events.getOrNull(idx) ?: continue
            when (event.event) {
                StockValueEventKind.OPENING,
                StockValueEventKind.INTER_BRANCH_IN,
                StockValueEventKind.PRODUCTION_YIELD,
                StockValueEventKind.SUPPLIER_RETURN_REPLACEMENT,
                -> {
                    val cur = states.getValue(poolKey)
                    states[poolKey] = mapCostCorrectionFailure {
                        MovingAveragePlanner.receive(cur, cur.revision, event.sourceId, event.quantityDelta, event.originalValueDelta, ReceiptValueOrigin.OPENING).next
                    }
                    cursors[poolKey] = idx + 1
                    advanced = true
                }
                StockValueEventKind.RECEIVE -> {
                    val cur = states.getValue(poolKey)
                    states[poolKey] = mapCostCorrectionFailure {
                        MovingAveragePlanner.receive(cur, cur.revision, event.sourceId, event.quantityDelta, event.originalValueDelta, ReceiptValueOrigin.PURCHASE).next
                    }
                    cursors[poolKey] = idx + 1
                    advanced = true
                }
                StockValueEventKind.COUNT_SURPLUS -> {
                    val cur = states.getValue(poolKey)
                    states[poolKey] = mapCostCorrectionFailure {
                        MovingAveragePlanner.countSurplus(cur, cur.revision, event.sourceId, event.quantityDelta, event.originalValueDelta).next
                    }
                    cursors[poolKey] = idx + 1
                    advanced = true
                }
                StockValueEventKind.COUNT_SHORTAGE,
                StockValueEventKind.INTER_BRANCH_OUT,
                StockValueEventKind.PRODUCTION_ISSUE,
                StockValueEventKind.PRODUCTION_SALE,
                StockValueEventKind.SUPPLIER_RETURN_OUT,
                -> {
                    val cur = states.getValue(poolKey)
                    val slices = history.slicesByEvent[eventId].orEmpty().map { ValueSliceRequest(it.allocationId, it.quantity) }
                        .ifEmpty {
                            localStockCheck(event.sliceCount == 0L, LocalStockFailure.STORAGE_INCONSISTENT)
                            listOf(ValueSliceRequest(event.sourceId, -event.quantityDelta))
                        }
                    val purpose = when (event.event) {
                        StockValueEventKind.PRODUCTION_ISSUE -> ValueIssuePurpose.DIRECT_RECIPE
                        StockValueEventKind.PRODUCTION_SALE -> ValueIssuePurpose.RETAIL
                        StockValueEventKind.SUPPLIER_RETURN_OUT -> ValueIssuePurpose.SUPPLIER_RETURN
                        else -> ValueIssuePurpose.COUNT_LOSS
                    }
                    states[poolKey] = mapCostCorrectionFailure {
                        MovingAveragePlanner.issue(cur, cur.revision, event.sourceId, slices, purpose).next
                    }
                    cursors[poolKey] = idx + 1
                    advanced = true
                }
                StockValueEventKind.ISSUE -> {
                    val cur = states.getValue(poolKey)
                    val issueId = event.issueId ?: inconsistentStock()
                    val issueHeader = (read.normal(LocalStockRelationalProfileV2.issueKey(issueId))?.body as? StockRelationalBody.Issue)?.value
                        ?: inconsistentStock()
                    val slices = history.slicesByEvent[eventId].orEmpty().map { ValueSliceRequest(it.allocationId, it.quantity) }
                    states[poolKey] = mapCostCorrectionFailure {
                        MovingAveragePlanner.issue(cur, cur.revision, event.sourceId, slices, issueHeader.purpose).next
                    }
                    cursors[poolKey] = idx + 1
                    advanced = true
                }
                StockValueEventKind.RESTORE -> {
                    val cur = states.getValue(poolKey)
                    val restorations = history.slicesByEvent[eventId].orEmpty().map {
                        ValueRestorationRequest(it.issueId ?: inconsistentStock(), it.allocationId, it.quantity)
                    }
                    states[poolKey] = mapCostCorrectionFailure {
                        MovingAveragePlanner.restoreOriginal(cur, cur.revision, event.sourceId, restorations).next
                    }
                    cursors[poolKey] = idx + 1
                    advanced = true
                }
                StockValueEventKind.TRANSFER_OUT -> {
                    val edge = history.edgesByEvent[eventId] ?: inconsistentStock()
                    val destKey = edge.linkedPool
                    val destHistory = poolHistories[destKey] ?: inconsistentStock()
                    val destIdx = cursors.getValue(destKey)
                    val destEntry = destHistory.events.getOrNull(destIdx)
                    if (destEntry != null && destEntry.first == edge.linkedEventId && destEntry.second.event == StockValueEventKind.TRANSFER_IN) {
                        val (outPlan, inPlan) = mapCostCorrectionFailure {
                            LandedCostCorrectionWorkflow.transferOwnedPools(
                                source = OwnedValuationPool(poolKey, states.getValue(poolKey)),
                                destination = OwnedValuationPool(destKey, states.getValue(destKey)),
                                transferId = edge.sourceId,
                                sourceEventId = event.sourceId,
                                destinationEventId = destEntry.second.sourceId,
                                quantity = edge.quantity,
                            )
                        }
                        states[poolKey] = outPlan.next
                        states[destKey] = inPlan.next
                        cursors[poolKey] = idx + 1
                        cursors[destKey] = destIdx + 1
                        advanced = true
                    }
                }
                StockValueEventKind.TRANSFER_IN -> {
                    // Advanced atomically with its paired TRANSFER_OUT event.
                }
                StockValueEventKind.CORRECTION -> {
                    val adjId = event.sourceId
                    val participating = orderedPoolKeys.filter { pk ->
                        poolHistories.getValue(pk).events.any { it.second.event == StockValueEventKind.CORRECTION && it.second.sourceId == adjId }
                    }
                    val allReady = participating.all { pk ->
                        val nxt = poolHistories.getValue(pk).events.getOrNull(cursors.getValue(pk))
                        nxt != null && nxt.second.event == StockValueEventKind.CORRECTION && nxt.second.sourceId == adjId
                    }
                    if (allReady) {
                        val corrRow = read.document(AggregateKey(LocalStockStoreProfile.COST_CORRECTION_DOCUMENT, adjId)) ?: inconsistentStock()
                        val corrDoc = stockBody(stockRecord(corrRow, read.scope).body, StockCostCorrectionWire.serializer())
                        val corrReq = corrDoc.request.restore()
                        val corrPoolKey = StockPoolKey(inventoryScope, corrReq.skuId, corrReq.warehouseId, StockOwnership.CompanyOwned)
                        val corrHistory = poolHistories[corrPoolKey] ?: inconsistentStock()
                        val corrOrig = corrHistory.events.singleOrNull { it.second.sourceId == corrReq.receiptId }?.second
                            ?: inconsistentStock()
                        val replayReq = LandedCostCorrectionRequest(
                            correctionBatchId = adjId,
                            operationId = read.operationId,
                            scope = inventoryScope,
                            chargeSourceId = corrReq.sourceId,
                            chargeKind = LandedCostChargeKind.HANDLING,
                            allocationBasis = LandedCostAllocationBasis.EXPLICIT_LINE_AMOUNTS,
                            cumulativeChargeTotal = corrReq.targetDelta,
                            lines = listOf(
                                LandedCostTargetLine(
                                    lineId = adjId,
                                    poolKey = corrPoolKey,
                                    receiptId = corrReq.receiptId,
                                    originalReceiptQuantity = corrOrig.quantityDelta,
                                    originalReceiptValue = corrOrig.originalValueDelta,
                                    explicitTargetDelta = corrReq.targetDelta,
                                ),
                            ),
                            reasonCode = corrReq.reasonCode,
                            requestedAt = corrDoc.recordedAt,
                        )
                        val applied = LandedCostCorrectionWorkflow.apply(replayReq, states.toMap(), { _, _ -> adjId })
                            as? LandedCostCorrectionResult.Applied ?: inconsistentStock()
                        val affected = applied.lineResults.single().affectedPools.map { it.first }.toSet()
                        localStockCheck(affected == participating.toSet(), LocalStockFailure.STORAGE_INCONSISTENT)
                        for (pk in participating) {
                            states[pk] = applied.updatedPools.getValue(pk)
                            cursors[pk] = cursors.getValue(pk) + 1
                        }
                        advanced = true
                    }
                }
                else -> throw LocalStockRejected(LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE)
            }
        }
        localStockCheck(advanced, LocalStockFailure.STORAGE_INCONSISTENT)
    }

    for (poolKey in orderedPoolKeys) {
        val state = states.getValue(poolKey)
        val proj = currentPools.getValue(poolKey)
        localStockCheck(
            state.onHand == proj.onHand &&
                state.carryingValue == proj.carryingValue &&
                state.revision.value == proj.lastEventOrdinal,
            LocalStockFailure.STORAGE_INCONSISTENT,
        )
    }

    val snapshot = mapCostCorrectionFailure {
        InventoryLocalCut.assemble(
            scope = inventoryScope,
            positions = ownedPositions,
            pools = orderedPoolKeys.map { OwnedValuationPool(it, states.getValue(it)) },
            reservations = emptyList(),
        )
    }
    val plan = mapCostCorrectionFailure {
        InventoryPlanner.adjustReceiptCost(
            snapshot = snapshot,
            expectedRevision = snapshot.revision,
            operationId = command.operationId,
            poolKey = targetPoolKey,
            expectedPoolRevision = states.getValue(targetPoolKey).revision,
            adjustmentId = input.adjustmentId,
            sourceId = input.sourceId,
            receiptId = input.receiptId,
            targetDelta = input.targetDelta,
        )
    }

    val valuations = plan.effects.filterIsInstance<InventoryEffect.Valuation>()
    localStockCheck(valuations.isNotEmpty(), LocalStockFailure.STORAGE_INCONSISTENT)

    val priorTarget = states.getValue(targetPoolKey).costTargets.singleOrNull { it.sourceId == input.sourceId }
    val netDeltaMinor = checkedSubSigned(input.targetDelta.minor, priorTarget?.targetDelta?.minor ?: 0L)
        ?: throw LocalStockRejected(LocalStockFailure.BOUND_EXCEEDED)
    val netDelta = Money(input.targetDelta.currency, netDeltaMinor)
    var totalHeldMinor = 0L
    var totalConsumedMinor = 0L
    val records = linkedMapOf<AggregateKey, StockRelationalBody>()
    records[stockKey(metadata)] = metadata

    for (effect in valuations) {
        val effectPoolKey = effect.pool
        val valuationPlan = effect.plan
        val beforePool = currentPools.getValue(effectPoolKey)
        val afterPool = beforePool.copy(
            revision = beforePool.revision.next(),
            onHand = valuationPlan.next.onHand,
            carryingValue = valuationPlan.next.carryingValue,
            lastEventOrdinal = stockCheckedAdd(beforePool.lastEventOrdinal, 1L),
        )
        localStockCheck(afterPool.onHand == beforePool.onHand, LocalStockFailure.STORAGE_INCONSISTENT)
        val adj = valuationPlan.linkedAdjustment
        if (adj != null) {
            totalHeldMinor = checkedAddSigned(totalHeldMinor, adj.heldDelta.minor)
                ?: throw LocalStockRejected(LocalStockFailure.BOUND_EXCEEDED)
            totalConsumedMinor = checkedAddSigned(totalConsumedMinor, adj.consumedDelta.minor)
                ?: throw LocalStockRejected(LocalStockFailure.BOUND_EXCEEDED)
        }
        val eventOriginalDelta = if (effectPoolKey == targetPoolKey) netDelta else Money(input.targetDelta.currency, 0L)
        val valueEvent = StockRelationalBody.ValueEvent(
            pool = effectPoolKey,
            sourceId = input.adjustmentId,
            ordinal = afterPool.lastEventOrdinal,
            event = StockValueEventKind.CORRECTION,
            before = beforePool,
            after = afterPool,
            quantityDelta = stockZeroQuantity(beforePool.onHand),
            originalValueDelta = eventOriginalDelta,
            carryingValueDelta = valuationPlan.carryingValueDelta,
            sliceCount = 0L,
            issueId = null,
        )
        val eventKey = stockKey(valueEvent)
        localStockCheck(read.normal(eventKey) == null, LocalStockFailure.SOURCE_ALREADY_USED)
        localStockCheck(records.put(stockKey(StockRelationalBody.Pool(afterPool)), StockRelationalBody.Pool(afterPool)) == null)
        localStockCheck(records.put(eventKey, valueEvent) == null)
    }

    val valueTarget = StockRelationalBody.ValueTarget(
        pool = targetPoolKey,
        sourceId = input.sourceId,
        originalEventId = origReceiptEventId,
        eventOrdinal = origReceiptEvent.ordinal,
        originalValue = origReceiptEvent.originalValueDelta,
        targetValue = origReceiptEvent.originalValueDelta + input.targetDelta,
    )
    val valueTargetKey = stockKey(valueTarget)
    // Observe prior ValueTarget when updating an existing charge source (no-op if new).
    read.normal(valueTargetKey)
    localStockCheck(records.put(valueTargetKey, valueTarget) == null)

    val calcVersion = valuations.first().plan.next.calculationVersion
    val document = StockCostCorrectionWire(
        request = StockReceiptCostAdjustmentRequestWire.from(input),
        adjustedBy = read.actorId,
        recordedAt = read.now,
        netDelta = netDelta,
        heldDelta = Money(input.targetDelta.currency, totalHeldMinor),
        consumedDelta = Money(input.targetDelta.currency, totalConsumedMinor),
        calculationVersion = calcVersion,
    )
    val resources = setOf(
        RecoveryResourceKey(RecoveryResourceKind.STOCK, input.adjustmentId),
        RecoveryResourceKey(RecoveryResourceKind.STOCK, input.skuId),
        RecoveryResourceKey(RecoveryResourceKind.STOCK, input.warehouseId),
        RecoveryResourceKey(RecoveryResourceKind.STOCK, input.sourceId),
        RecoveryResourceKey(RecoveryResourceKind.STOCK, input.receiptId),
    )
    return StockReceiptPlan(
        records = records,
        documents = listOf(
            ReceiptDocumentDraft(documentKey, null, stockBody(document, StockCostCorrectionWire.serializer())),
        ),
        claims = mapOf(
            LocalStockStoreProfile.documentClaim(input.adjustmentId) to input.adjustmentId,
            LocalStockStoreProfile.sourceClaim(input.adjustmentId) to input.adjustmentId,
        ),
        companionResources = resources,
        result = stockResult(
            LocalStockResultKind.COST_ADJUSTED,
            input.adjustmentId,
            listOf(LocalStockItemVersion(metadata.skuId, item.generation.next())),
        ),
        deadline = null,
    )
}

internal suspend fun adjustReceiptCostStock(
    repository: LocalStockRepository,
    view: CommandReadView,
    context: CommandContext,
    sink: StreamedCommandSink,
    now: UtcInstant,
    request: LocalStockRelationalCommand.AdjustReceiptCost,
): StreamedMutationDecision.Apply {
    val read = repository.receivingRelationalRead(view, context, sink)
    return read.withCompletedProducerProof {
        val plan = adjustReceiptCostPlan(request, CurrentReceiptAccess(repository, read, context, now))
        val work = StockPostingBuilder(read, context, sink)
        for (body in plan.records.values) work.put(body)
        for ((key, owner) in plan.claims) work.acquire(key, owner)
        for (document in plan.documents) {
            sink.change(
                AggregateChange(
                    document.key,
                    null,
                    stockSchema(document.key.kind, document.body),
                    stockRecord(context.scope, document.key, null, StockProducerWire.from(context), document.body),
                ),
            )
        }
        sink.effect(
            StreamedEffectV2(
                STOCK_COST_CORRECTION_EFFECT_V2,
                request.request.adjustmentId,
                LocalStockRelationalCommandsV2.encode(request),
            ),
        )
        for (resource in plan.companionResources) sink.resource(resource)
        work.finish(plan.result, plan.deadline)
    }
}

internal suspend fun requireAdjustReceiptCostStockProducer(
    original: RetainedStreamedCommand,
    stock: LocalStockRelationalInspection,
    request: LocalStockRelationalCommand.AdjustReceiptCost,
) {
    localStockCheck(
        original.identity.producer.command == LocalStockRelationalProfileV2.COMMAND &&
            original.normalized == LocalStockRelationalCommandsV2.encode(request),
    )
    val observedSources = HashSet<StreamedSourceObservationV2>()
    val plan = adjustReceiptCostPlan(request, RetainedReceiptAccess(stock) { observedSources += it })
    requireScalarStockPlan(original, stock, plan, STOCK_COST_CORRECTION_EFFECT_V2, request.request.adjustmentId)
    original.frames { frame ->
        val actual = (frame as? RetainedCommandFrameV2.Source)?.value ?: return@frames
        localStockCheck(actual in observedSources)
    }
    stock.requireResources(plan.companionResources)
}

private inline fun <T> mapCostCorrectionFailure(block: () -> T): T = try {
    block()
} catch (rejected: InventoryRejection) {
    val mapped = when (rejected.failure) {
        InventoryFailure.WRONG_SCOPE -> LocalStockFailure.WRONG_SCOPE
        InventoryFailure.STALE_REVISION -> LocalStockFailure.STALE_REVISION
        InventoryFailure.DUPLICATE_SOURCE -> LocalStockFailure.SOURCE_ALREADY_USED
        InventoryFailure.INVALID_QUANTITY, InventoryFailure.NEGATIVE_VALUE -> LocalStockFailure.INVALID_QUANTITY
        InventoryFailure.UNIT_OR_SCALE_MISMATCH -> LocalStockFailure.INVALID_UNIT
        InventoryFailure.UNSUPPORTED_LINEAGE, InventoryFailure.WRONG_OWNERSHIP -> LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE
        InventoryFailure.INVALID_ORIGINAL_ALLOCATION -> LocalStockFailure.ORIGINAL_RECEIPT_REQUIRED
        InventoryFailure.BOUND_EXCEEDED -> LocalStockFailure.BOUND_EXCEEDED
        InventoryFailure.UNSAFE_STOCK -> LocalStockFailure.UNSAFE_STOCK
        InventoryFailure.INSUFFICIENT_STOCK -> LocalStockFailure.INSUFFICIENT_STOCK
        else -> LocalStockFailure.STORAGE_INCONSISTENT
    }
    throw LocalStockRejected(mapped)
}
