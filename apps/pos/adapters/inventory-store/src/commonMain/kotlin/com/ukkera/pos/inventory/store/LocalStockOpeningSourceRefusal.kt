package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.ProposedOutcome
import com.ukkera.pos.database.RetainedOriginalV2
import com.ukkera.pos.database.RuntimeHistoricalCommand
import com.ukkera.pos.database.StreamedProducerIdentityV2
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId

internal suspend fun openingSourceRefusal(
    repository: LocalStockRepository, view: CommandReadView, request: LocalGoodsReceiptRequest,
): ProposedOutcome.Reject? = openingSourceRefusal(request, view::claim) { key ->
    repository.record(view, key, StockReceiptWire.serializer())
}

internal suspend fun joinOpeningSourceRefusal(
    command: RuntimeHistoricalCommand, request: LocalStockRelationalCommand.Receive,
): Boolean {
    if (!request.opening) return false
    val expected = openingSourceRefusal(request.request, command::claim) receipt@{ key ->
        val source = command.aggregateSource(key) ?: return@receipt null
        val envelope = stockRecord(source.row, command.scope)
        val producer = envelope.producer
        val original = when (val retained = source.original) {
            is RetainedOriginalV2.Streamed -> retained.evidence.identity.producer
            is RetainedOriginalV2.Legacy -> with(retained.evidence) {
                StreamedProducerIdentityV2(operationId, this.command, originalActorId, semanticDigest)
            }
        }
        localStockCheck(original == StreamedProducerIdentityV2(producer.operationId, producer.commandKey(),
            producer.actorId, PayloadDigest(producer.digest)))
        LocalStockRecord(source.row, envelope, stockBody(envelope.body, StockReceiptWire.serializer()))
    } ?: return false
    command.requireNormalizedStockRejection(expected, setOf(
        RecoveryResourceKey(RecoveryResourceKind.STOCK, request.request.receiptId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId),
    ))
    return true
}

/** An opening source is permanent. Check its complete earlier receipt before planning
 * a fresh opening, so the already-established item cannot mask a proven source duplicate. */
private suspend fun openingSourceRefusal(
    request: LocalGoodsReceiptRequest,
    claim: suspend (ClaimKey) -> DomainId?,
    receipt: suspend (AggregateKey) -> LocalStockRecord<StockReceiptWire>?,
): ProposedOutcome.Reject? {
    for (line in request.lines) {
        val originalId = claim(LocalStockStoreProfile.receiptLineClaim(line.sourceId)) ?: continue
        val existing = receipt(AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, originalId))
            ?: unavailableProducer()
        val original = existing.value
        val producer = existing.envelope.producer
        localStockCheck(original.receiptId == originalId && original.lines.count { it.request.sourceId == line.sourceId } == 1 &&
            claim(LocalStockStoreProfile.documentClaim(originalId)) == originalId)
        if (producer.commandKey() != LocalStockRelationalProfileV2.COMMAND ||
            original.basisKind != LocalStockBasisKind.OPENING.name) continue
        localStockCheck(claim(LocalStockStoreProfile.sourceClaim(line.sourceId)) == DomainId(producer.operationId.value))
        return rejectStock(request.receiptId, LocalStockFailure.SOURCE_ALREADY_USED)
    }
    return null
}

/** Rejects any stock document creation or count-posting command whose target document ID,
 * source/serial identity, or first-entry SKU conflicts with a persisted bulk-opening batch
 * unless this is an OPENING receipt on that batch's own opening basis. */
internal fun stockNewDocumentId(request: LocalStockRelationalCommand): DomainId? = when (request) {
    is LocalStockRelationalCommand.Receive -> request.request.receiptId
    is LocalStockRelationalCommand.ReceivePo -> request.request.receiptId
    is LocalStockRelationalCommand.Inspect -> request.request.inspectionId
    is LocalStockRelationalCommand.CaptureCount -> request.request.countId
    is LocalStockRelationalCommand.PostCount -> request.request.countId
    is LocalStockRelationalCommand.Transfer -> request.request.transferId
    is LocalStockRelationalCommand.ActivateInterBranchRoute -> request.request.signedRoute.authorization.routeAuthorizationId
    is LocalStockRelationalCommand.DispatchInterBranch -> request.request.transferId
    is LocalStockRelationalCommand.ReceiveInterBranch -> request.request.dispatchEvidence.commit.fact.dispatch.transferId
    is LocalStockRelationalCommand.RecordInterBranchReceipt -> request.request.receiptEvidence.commit.fact.dispatch.transferId
    is LocalStockRelationalCommand.AdjustReceiptCost -> request.request.adjustmentId
    else -> null
}

private data class StockRequestSliceIdentities(
    val sourceIds: Set<DomainId> = emptySet(),
    val serialIds: Set<DomainId> = emptySet(),
    val serialCodes: Set<String> = emptySet(),
    val firstEntrySkuIds: Set<DomainId> = emptySet(),
)

private fun stockRequestSliceIdentities(request: LocalStockRelationalCommand): StockRequestSliceIdentities = when (request) {
    is LocalStockRelationalCommand.Receive -> StockRequestSliceIdentities(
        sourceIds = request.request.lines.map { it.sourceId }.toSet(),
        serialIds = request.request.lines.mapNotNull { it.serialId }.toSet(),
        serialCodes = request.request.lines.mapNotNull { it.serialCode }.toSet(),
        firstEntrySkuIds = request.request.lines.map { it.skuId }.toSet(),
    )
    is LocalStockRelationalCommand.ReceivePo -> StockRequestSliceIdentities(
        sourceIds = request.request.lines.map { it.sourceId }.toSet(),
        serialIds = request.request.lines.mapNotNull { it.serialId }.toSet(),
        serialCodes = request.request.lines.mapNotNull { it.serialCode }.toSet(),
        firstEntrySkuIds = request.request.lines.map { it.skuId }.toSet(),
    )
    is LocalStockRelationalCommand.Inspect -> StockRequestSliceIdentities(
        sourceIds = setOf(request.request.inspectionId),
    )
    is LocalStockRelationalCommand.CaptureCount -> StockRequestSliceIdentities(
        sourceIds = setOf(request.request.countId),
        firstEntrySkuIds = setOf(request.request.position.skuId),
    )
    is LocalStockRelationalCommand.PostCount -> StockRequestSliceIdentities(
        sourceIds = setOf(request.request.countId),
    )
    is LocalStockRelationalCommand.Transfer -> StockRequestSliceIdentities(
        sourceIds = setOf(request.request.transferId, request.request.sourceEventId, request.request.destinationEventId),
        firstEntrySkuIds = setOf(request.request.source.skuId),
    )
    is LocalStockRelationalCommand.DispatchInterBranch -> StockRequestSliceIdentities(
        sourceIds = setOf(request.request.transferId, request.request.sourceEventId),
        firstEntrySkuIds = setOf(request.request.source.skuId),
    )
    is LocalStockRelationalCommand.ReceiveInterBranch -> StockRequestSliceIdentities(
        sourceIds = setOf(request.request.dispatchEvidence.commit.fact.dispatch.transferId, request.request.destinationEventId),
        firstEntrySkuIds = setOf(request.request.dispatchEvidence.commit.fact.dispatch.skuId),
    )
    is LocalStockRelationalCommand.RecordInterBranchReceipt -> {
        val received = request.request.receiptEvidence.commit.fact as? InterBranchTransferFactV1.Received
        if (received != null) {
            val receiptSourceKey = localStockId("inter-branch-receipt", "${received.dispatch.transferId.value}/${received.receipt.operationId.value}")
            StockRequestSliceIdentities(sourceIds = setOf(receiptSourceKey))
        } else {
            StockRequestSliceIdentities()
        }
    }
    is LocalStockRelationalCommand.AdjustReceiptCost -> StockRequestSliceIdentities(
        sourceIds = setOf(request.request.adjustmentId),
    )
    else -> StockRequestSliceIdentities()
}

private data class BulkOpeningReservationEvaluation(
    val refusal: ProposedOutcome.Reject,
    val fromExplicitReceiptClaim: Boolean,
)

internal suspend fun bulkOpeningDocumentReservationRefusal(
    repository: LocalStockRepository,
    view: CommandReadView,
    request: LocalStockRelationalCommand,
): ProposedOutcome.Reject? = evaluateBulkOpeningDocumentReservationRefusal(
    request = request,
    claim = view::claim,
    resolvePostCountSkuId = { countId ->
        view.aggregate(AggregateKey(LocalStockStoreProfile.COUNT_DOCUMENT, countId))?.let { row ->
            stockBody(stockRecord(row, view.scope).body, StockCountWire.serializer()).position.skuId
        }
    },
    resolveReservedBatchOwner = { docId ->
        repository.optionalReceivingAuthority()?.currentBulkOpeningReceiptOwner(view, docId)
            ?: view.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(docId))
    },
    resolveSliceConflictOwner = { ids, excludeBatchId ->
        repository.optionalReceivingAuthority()?.currentBulkOpeningSliceConflictOwner(
            view = view,
            sourceIds = ids.sourceIds,
            serialIds = ids.serialIds,
            serialCodes = ids.serialCodes,
            excludeBatchId = excludeBatchId,
        )
    },
    resolveFirstEntryConflictOwner = { skuIds, excludeBatchId ->
        repository.optionalReceivingAuthority()?.currentBulkOpeningSliceConflictOwner(
            view = view,
            firstEntrySkuIds = skuIds,
            excludeBatchId = excludeBatchId,
        )
    },
)?.refusal

internal suspend fun joinBulkOpeningDocumentReservationRefusal(
    command: RuntimeHistoricalCommand,
    stock: LocalStockRepository,
    request: LocalStockRelationalCommand,
): Boolean {
    val docId = stockNewDocumentId(request) ?: return false
    val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence
    suspend fun evaluateHistorical(
        historicalRule: BulkOpeningHistoricalConflictRule,
    ): BulkOpeningReservationEvaluation? =
        evaluateBulkOpeningDocumentReservationRefusal(
            request = request,
            claim = command::claim,
            resolvePostCountSkuId = { countId ->
                command.aggregateSource(AggregateKey(LocalStockStoreProfile.COUNT_DOCUMENT, countId))?.row?.let { row ->
                    stockBody(stockRecord(row, command.scope).body, StockCountWire.serializer()).position.skuId
                }
            },
            resolveReservedBatchOwner = { id ->
                stock.optionalReceivingAuthority()?.historicalBulkOpeningReceiptOwner(command, id)
                    ?: command.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(id))
            },
            resolveSliceConflictOwner = { ids, excludeBatchId ->
                stock.optionalReceivingAuthority()?.historicalBulkOpeningSliceConflictOwner(
                    command = command,
                    sourceIds = ids.sourceIds,
                    serialIds = ids.serialIds,
                    serialCodes = ids.serialCodes,
                    excludeBatchId = excludeBatchId,
                    historicalRule = historicalRule,
                )
            },
            resolveFirstEntryConflictOwner = { skuIds, excludeBatchId ->
                stock.optionalReceivingAuthority()?.historicalBulkOpeningSliceConflictOwner(
                    command = command,
                    firstEntrySkuIds = skuIds,
                    excludeBatchId = excludeBatchId,
                    historicalRule = historicalRule,
                )
            },
        )
    fun matchesRetained(candidate: BulkOpeningReservationEvaluation?): Boolean =
        candidate != null &&
            (retained == null || (retained.code == candidate.refusal.code && retained.result == candidate.refusal.result))

    // Evaluate under current strict rules first; if a retained non-committed refusal does not match,
    // replay ONLY the exact historical conflict rules that actually applied to this command:
    // - PR #564: unconditional identity/lot matching with superseded-chunk exclusion on SKU matching;
    // - PR #563: (otherHasPosted || !hasItemClaim) SKU matching for Receive/ReceivePo/ReceiveInterBranch/
    //   CaptureCount/PostCount/Transfer/DispatchInterBranch;
    // - PR #561: unposted-first-chunk SKU matching (no itemClaim or tie-break) for Receive/ReceivePo/
    //   ReceiveInterBranch only (never CaptureCount/PostCount/Transfer/DispatchInterBranch).
    val currentEvaluated = evaluateHistorical(BulkOpeningHistoricalConflictRule.CURRENT)
    val evaluated = when {
        currentEvaluated != null && (currentEvaluated.fromExplicitReceiptClaim || matchesRetained(currentEvaluated)) ->
            currentEvaluated
        retained != null && !retained.committed &&
            (retained.code == "stock.opening_already_established" || retained.code == "stock.source_already_used") -> {
            val eligibleRules = buildList {
                add(BulkOpeningHistoricalConflictRule.HISTORICAL_PR564)
                if (retained.code == "stock.opening_already_established") {
                    when (request) {
                        is LocalStockRelationalCommand.Receive,
                        is LocalStockRelationalCommand.ReceivePo,
                        is LocalStockRelationalCommand.ReceiveInterBranch -> {
                            add(BulkOpeningHistoricalConflictRule.HISTORICAL_PR563)
                            add(BulkOpeningHistoricalConflictRule.HISTORICAL_PR561)
                        }
                        is LocalStockRelationalCommand.CaptureCount,
                        is LocalStockRelationalCommand.PostCount,
                        is LocalStockRelationalCommand.Transfer,
                        is LocalStockRelationalCommand.DispatchInterBranch -> {
                            add(BulkOpeningHistoricalConflictRule.HISTORICAL_PR563)
                        }
                        else -> Unit
                    }
                }
            }
            var matched: BulkOpeningReservationEvaluation? = null
            for (rule in eligibleRules) {
                val candidate = evaluateHistorical(rule)
                if (matchesRetained(candidate)) {
                    matched = candidate
                    break
                }
            }
            matched ?: currentEvaluated
        }
        else -> currentEvaluated
    } ?: return false
    // Preserve exact cold-upgrade replay for pre-#557 / pre-#560 refusals (such as a #556
    // competing-batch opening that recorded BASIS_UNAVAILABLE via bulkOpeningChunkRefusal
    // because legacy batch A lacked explicit receipt claims or slice reservations).
    if (!evaluated.fromExplicitReceiptClaim &&
        retained != null &&
        (retained.code != evaluated.refusal.code || retained.result != evaluated.refusal.result)
    ) {
        return false
    }
    command.requireNormalizedStockRejection(
        evaluated.refusal,
        setOf(
            RecoveryResourceKey(RecoveryResourceKind.STOCK, docId),
            RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId),
        ),
    )
    return true
}

private suspend fun evaluateBulkOpeningDocumentReservationRefusal(
    request: LocalStockRelationalCommand,
    claim: suspend (ClaimKey) -> DomainId?,
    resolvePostCountSkuId: suspend (DomainId) -> DomainId?,
    resolveReservedBatchOwner: suspend (DomainId) -> DomainId?,
    resolveSliceConflictOwner: suspend (StockRequestSliceIdentities, DomainId?) -> DomainId?,
    resolveFirstEntryConflictOwner: suspend (Set<DomainId>, DomainId?) -> DomainId?,
): BulkOpeningReservationEvaluation? {
    val docId = stockNewDocumentId(request) ?: return null
    val openingBasisBatchOwner = if (request is LocalStockRelationalCommand.Receive && request.opening) {
        claim(LocalStockStoreProfile.bulkOpeningBasisClaim(request.request.basisId))
    } else null
    val explicitReceiptClaimOwner = claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(docId))
    val reservedBatchId = resolveReservedBatchOwner(docId)
    if (reservedBatchId != null && openingBasisBatchOwner != reservedBatchId) {
        return BulkOpeningReservationEvaluation(
            refusal = rejectStock(docId, LocalStockFailure.SOURCE_ALREADY_USED),
            fromExplicitReceiptClaim = explicitReceiptClaimOwner == reservedBatchId,
        )
    }
    val ids = stockRequestSliceIdentities(request)
    if (ids.sourceIds.isNotEmpty() || ids.serialIds.isNotEmpty() || ids.serialCodes.isNotEmpty()) {
        val sliceConflictBatch = resolveSliceConflictOwner(ids, openingBasisBatchOwner)
        if (sliceConflictBatch != null) {
            return BulkOpeningReservationEvaluation(
                refusal = rejectStock(docId, LocalStockFailure.SOURCE_ALREADY_USED),
                fromExplicitReceiptClaim = false,
            )
        }
    }
    val effectiveFirstEntrySkuIds = if (request is LocalStockRelationalCommand.PostCount) {
        resolvePostCountSkuId(request.request.countId)?.let { setOf(it) } ?: emptySet()
    } else {
        ids.firstEntrySkuIds
    }
    if (effectiveFirstEntrySkuIds.isNotEmpty()) {
        val firstEntryConflictBatch = resolveFirstEntryConflictOwner(effectiveFirstEntrySkuIds, openingBasisBatchOwner)
        if (firstEntryConflictBatch != null) {
            return BulkOpeningReservationEvaluation(
                refusal = rejectStock(docId, LocalStockFailure.OPENING_ALREADY_ESTABLISHED),
                fromExplicitReceiptClaim = false,
            )
        }
    }
    return null
}

/** Rejects a bulk-opening receipt cleanly BEFORE any stock/value/allowance/receipt writes when
 * the basis is bound to a persisted bulk-opening batch and the submitted chunk/lines do not match
 * the exact next uncommitted chunk. Recorded refusals are verified identically on cold reopen. */
internal suspend fun bulkOpeningChunkRefusal(
    repository: LocalStockRepository,
    authority: LocalStockAuthorityReader,
    view: CommandReadView,
    request: LocalGoodsReceiptRequest,
): ProposedOutcome.Reject? {
    val installed = repository.optionalReceivingAuthority() ?: return null
    val state = installed.currentBulkOpeningBatchState(view, request.basisId) ?: return null
    return evaluateBulkOpeningChunkRefusal(request, state, view::claim)
}

internal suspend fun joinBulkOpeningChunkRefusal(
    command: RuntimeHistoricalCommand,
    stock: LocalStockRepository,
    request: LocalStockRelationalCommand.Receive,
): Boolean {
    if (!request.opening) return false
    val installed = stock.optionalReceivingAuthority() ?: return false
    val state = installed.historicalBulkOpeningBatchState(command, request.request.basisId) ?: return false
    val expected = evaluateBulkOpeningChunkRefusal(request.request, state, command::claim) ?: return false
    command.requireNormalizedStockRejection(
        expected,
        setOf(
            RecoveryResourceKey(RecoveryResourceKind.STOCK, request.request.receiptId),
            RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId),
        ),
    )
    return true
}

private suspend fun evaluateBulkOpeningChunkRefusal(
    request: LocalGoodsReceiptRequest,
    state: LocalStockBulkOpeningBatchStateAuthority,
    claim: suspend (ClaimKey) -> DomainId?,
): ProposedOutcome.Reject? {
    val expectedChunk = when (state) {
        is LocalStockBulkOpeningBatchStateAuthority.Completed ->
            return rejectStock(request.receiptId, LocalStockFailure.OPENING_ALREADY_ESTABLISHED)
        is LocalStockBulkOpeningBatchStateAuthority.NextChunk -> state.chunk
    }
    if (expectedChunk.basisId != request.basisId ||
        expectedChunk.basisRevision != request.expectedBasisRevision ||
        request.receiptId != expectedChunk.chunkReceiptId ||
        request.reasonCode != expectedChunk.reasonCode ||
        request.items.map { it.skuId }.toSet() != expectedChunk.slices.map { it.skuId }.toSet()
    ) {
        return rejectStock(request.receiptId, LocalStockFailure.BASIS_UNAVAILABLE)
    }
    if (expectedChunk.chunkIndex == 0) {
        if (request.items.any { it.storageRevision != null }) {
            return rejectStock(request.receiptId, LocalStockFailure.OPENING_ALREADY_ESTABLISHED)
        }
    } else if (claim(LocalStockStoreProfile.bulkOpeningContinuationClaim(request.receiptId, request.basisId)) != expectedChunk.batchId) {
        return rejectStock(request.receiptId, LocalStockFailure.OPENING_ALREADY_ESTABLISHED)
    }
    if (request.lines.size != expectedChunk.slices.size) {
        return rejectStock(request.receiptId, LocalStockFailure.BASIS_UNAVAILABLE)
    }
    val actualBySource = request.lines.associateBy { it.sourceId }
    if (actualBySource.size != expectedChunk.slices.size) {
        return rejectStock(request.receiptId, LocalStockFailure.BASIS_UNAVAILABLE)
    }
    for (expectedSlice in expectedChunk.slices) {
        val actual = actualBySource[expectedSlice.sourceId]
            ?: return rejectStock(request.receiptId, LocalStockFailure.BASIS_UNAVAILABLE)
        if (actual.conversion != null ||
            actual.allocationId != expectedSlice.allocationId ||
            actual.skuId != expectedSlice.skuId ||
            actual.warehouseId != expectedSlice.warehouseId ||
            actual.quantity != expectedSlice.quantity ||
            actual.originalValue != expectedSlice.ownedValue ||
            actual.lotId != expectedSlice.lotId ||
            actual.expiresAt != expectedSlice.expiresAt ||
            actual.serialId != expectedSlice.serialId ||
            actual.serialCode != expectedSlice.serialCode ||
            actual.disposition != expectedSlice.disposition
        ) {
            return rejectStock(request.receiptId, LocalStockFailure.BASIS_UNAVAILABLE)
        }
    }
    return null
}
