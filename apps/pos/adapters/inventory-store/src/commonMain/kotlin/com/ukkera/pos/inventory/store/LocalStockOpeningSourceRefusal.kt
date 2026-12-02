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
