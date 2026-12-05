package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.types.*

/*
 * Held settled-writer cut for an ordinary RETAIL Return (profile RetailReturnIssueHistoryProfile
 * SETTLED_WRITER_CUT_HELD, never selected by default). The full-history validator walks every
 * prior restoration of the same issue for every slice; it stays the only path without this
 * profile, without a rooted Return preparation cut, and for every old original.
 *
 * With the profile, one Return proves, independently of the number of earlier Returns:
 *  - the authenticated current issue header and its exact latest writer (the paid Collection at
 *    generation1, otherwise the Return whose retained original wrote it from its literal BEFORE);
 *  - the exact retained paid allocation of the genuine first Collection (all generation1 slices,
 *    count and value against the immutable header);
 *  - for each selected slice, its latest writer, exact restoration valuation and the
 *    cumulative-at-cut crosswalk (BEFORE restored + that writer's own value slice = current).
 * Each earlier writer was itself accepted under its own complete producer validation; this
 * selection never accepts a DATA row, never derives authority and never falls back to a range.
 * The selection is recorded as a typed RetailIssuePredecessor action, so verification uses
 * the same literal records and refuses an original that does not carry them.
 */

/** A cut that does not close is an inconsistent store, never a business refusal or a fallback. */
private fun cutCheck(condition: Boolean, failure: LocalStockFailure = LocalStockFailure.STORAGE_INCONSISTENT) =
    localStockCheck(condition, failure)

internal fun retailIssuePredecessorIntentId(issueId: DomainId): DomainId =
    localStockId("v2.intent", "retail-issue-predecessor/${issueId.value}")

/** Point reads and exact retained originals only. There is deliberately no range here. */
internal interface StockRetailIssueCutAccess : StockPoolHistoryAccess {
    val scope: com.ukkera.pos.security.BranchScope
    suspend fun retained(operationId: OperationId): RetainedStreamedCommand
    override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) { inconsistentStock() }
}

/** Return preparation: rooted current rows and their exact selected originals at the active cut. */
internal fun stockRetailIssueCutAccess(read: LocalStockRelationalRead): StockRetailIssueCutAccess = object : StockRetailIssueCutAccess {
    override val scope: com.ukkera.pos.security.BranchScope get() = read.scope
    override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? = read.record(key)
    override suspend fun claim(key: ClaimKey): DomainId? = read.claim(key)
    override suspend fun retained(operationId: OperationId): RetainedStreamedCommand {
        cutCheck(read.access.requireReturnIssueCut(), LocalStockFailure.PRODUCER_UNAVAILABLE)
        return read.retainedStockOriginal(operationId)
    }
}

/** Verification: literal BEFORE observations and the actual lookup under this same proof. */
internal fun stockRetailIssueCutAccess(stock: LocalStockRelationalInspection): StockRetailIssueCutAccess = object : StockRetailIssueCutAccess {
    override val scope: com.ukkera.pos.security.BranchScope get() = stock.scope
    override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? = stock.before(key)
    override suspend fun claim(key: ClaimKey): DomainId? = stock.observedClaim(key)
    override suspend fun retained(operationId: OperationId): RetainedStreamedCommand =
        (stock.original(operationId) as? RetainedOriginalV2.Streamed)?.evidence ?: unavailableProducer()
}

internal class StockRetailIssueCut(
    val row: StockRelationalRecordV2,
    val header: LocalStockIssueHeader,
    val first: LocalStockIssueOriginal,
)

/** Current authenticated header, genuine first Collection and exact latest header writer. The
 * first Collection is selected from the selected slice's immutable ISSUE event, not a range. */
internal suspend fun requireStockRetailIssueCut(read: StockRetailIssueCutAccess, issueId: DomainId,
    selectedAllocationId: DomainId): StockRetailIssueCut {
    val row = read.normal(LocalStockRelationalProfileV2.issueKey(issueId)) ?: missingStock()
    val header = (row.body as? StockRelationalBody.Issue)?.value ?: inconsistentStock()
    cutCheck(header.id == issueId && header.purpose == ValueIssuePurpose.RETAIL && header.revision == row.generation &&
        header.recipeSnapshotId == null && header.disposition == null && header.requiredStationIds.isEmpty() &&
        header.startedStationIds.isEmpty() && read.claim(LocalStockStoreProfile.sourceClaim(issueId)) == issueId,
        LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE)
    val sliceRow = read.normal(LocalStockRelationalProfileV2.issueSliceKey(issueId, selectedAllocationId)) ?: missingStock()
    val issuedRow = stockOriginalSliceEvent(read, sliceRow)
    val collection = issuedRow.producer
    cutCheck(collection.command == LocalStockRelationalProfileV2.COLLECTION_COMMAND, LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE)
    val firstOriginal = read.retained(collection.operationId)
    cutCheck(firstOriginal.identity.scope == read.scope && firstOriginal.identity.producer == collection)
    val first = stockIssueOriginal(firstOriginal, issueId, header)
    requireStockRetailIssuePaidAllocation(firstOriginal, header) { }
    requireStockRetailIssueWriter(read, row, header, collection)
    return StockRetailIssueCut(row, header, first)
}

/** The exact retained paid allocation: every generation1 slice the genuine first Collection wrote
 * for this issue, closed against the immutable header count and original value. Allocation
 * identity and position never change after issue, so callers may use these SKUs and lines. */
internal suspend fun requireStockRetailIssuePaidAllocation(first: RetainedStreamedCommand, header: LocalStockIssueHeader,
    consume: suspend (InventoryIssueSlice) -> Unit) {
    cutCheck(first.identity.producer.command == LocalStockRelationalProfileV2.COLLECTION_COMMAND &&
        header.purpose == ValueIssuePurpose.RETAIL)
    var count = 0L; var total = Money(header.originalValue.currency, 0)
    first.frames { frame ->
        val write = (frame as? RetainedCommandFrameV2.Write)?.value ?: return@frames
        if (write.key.kind != StockRelationalKindsV2.ISSUE_SLICE) return@frames
        val record = LocalStockRelationalCodecV2.decode(first.identity.scope, write.key, write.storageGeneration,
            write.schema, write.payload, write.payloadDigest)
        val slice = (record.body as? StockRelationalBody.IssueSlice)?.value ?: inconsistentStock()
        if (slice.issueId != header.id) return@frames
        cutCheck(record.generation == Revision(1) && record.previous == null && record.producer == first.identity.producer &&
            record.key == LocalStockRelationalProfileV2.issueSliceKey(header.id, slice.allocation.allocationId) &&
            slice.restoredQuantity.scaled == 0L)
        count = stockCheckedAdd(count, 1); total += slice.originalValue
        consume(slice)
    }
    cutCheck(count > 0 && count == header.allocationCount && total == header.originalValue)
}

/** Same authenticated latest current writer of the header: its retained original wrote exactly
 * this row from its literal BEFORE generation, for exactly one RetailReturn of that revision. */
private suspend fun requireStockRetailIssueWriter(read: StockRetailIssueCutAccess, row: StockRelationalRecordV2,
    header: LocalStockIssueHeader, collection: StreamedProducerIdentityV2) {
    if (row.generation == Revision(1)) {
        cutCheck(row.previous == null && row.producer == collection)
        return
    }
    val previous = row.previous ?: inconsistentStock()
    cutCheck(row.producer.command == LocalStockRelationalProfileV2.RETURN_COMMAND &&
        previous.revision.next() == row.generation, LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE)
    val writer = read.retained(row.producer.operationId)
    cutCheck(writer.identity.scope == read.scope && writer.identity.producer == row.producer)
    var written = false; var before: LocalStockIssueHeader? = null; var returns = 0L
    writer.frames { frame -> when (frame) {
        is RetainedCommandFrameV2.Write -> if (frame.value.key == row.key) {
            cutCheck(!written)
            requireSameWrite(frame.value, row.key, row.generation, row.schema, row.payload, row.digest)
            written = true
        }
        is RetainedCommandFrameV2.Source -> {
            val source = frame.value as? StreamedSourceObservationV2.Aggregate
            if (source?.key == row.key) {
                cutCheck(before == null)
                val old = LocalStockRelationalCodecV2.decode(read.scope, source.key, source.generation, source.schema,
                    source.payload, source.payloadHash)
                cutCheck(old.producer == source.producer && old.generation == previous.revision &&
                    StockPreviousWire(old.producer.operationId, old.generation, old.digest.value) == previous)
                before = (old.body as? StockRelationalBody.Issue)?.value ?: inconsistentStock()
            }
        }
        is RetainedCommandFrameV2.Effect -> if (frame.value.kind == STOCK_ACTION_EFFECT_V2) {
            val intent = stockDecode(frame.value.payload, StockIntentV2Wire.serializer())
            cutCheck(frame.value.id == stockIntentId(intent))
            if (intent is StockIntentV2Wire.RetailReturn) {
                cutCheck(returns == 0L && intent.issueId == header.id && intent.revision == previous.revision)
                returns = stockCheckedAdd(returns, 1)
            }
        }
        else -> Unit
    } }
    val old = before ?: inconsistentStock()
    cutCheck(written && returns == 1L && old.revision == previous.revision &&
        IssueV2Wire.from(header) == IssueV2Wire.from(copyIssueHeader(old, old.revision.next(), emptyList(), null)))
}

/** Selected slice at the cut: authenticated current row, immutable ISSUE join and, after any
 * restoration, the exact latest writer's BEFORE + own value slice = current cumulative. */
internal suspend fun requireStockRetailSliceCut(read: StockRetailIssueCutAccess, row: StockRelationalRecordV2,
    issueId: DomainId): InventoryIssueSlice {
    val slice = (row.body as? StockRelationalBody.IssueSlice)?.value ?: inconsistentStock()
    // Selection labels (line, ownership, custody, serial, unit, remaining quantity) keep their
    // existing caller-ordered refusals; this proves only the stored lineage at the cut.
    cutCheck(slice.issueId == issueId && row.key == LocalStockRelationalProfileV2.issueSliceKey(issueId, slice.allocation.allocationId))
    stockOriginalSliceEvent(read, row)
    if (row.generation == Revision(1)) return slice
    val previous = row.previous ?: inconsistentStock()
    cutCheck(row.producer.command == LocalStockRelationalProfileV2.RETURN_COMMAND &&
        previous.revision.next() == row.generation, LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE)
    val writer = read.retained(row.producer.operationId)
    cutCheck(writer.identity.scope == read.scope && writer.identity.producer == row.producer)
    var written = false; var before: InventoryIssueSlice? = null
    var restored: StockRelationalBody.ValueSlice? = null; var request: StockIntentV2Wire.RetailReturn? = null
    writer.frames { frame -> when (frame) {
        is RetainedCommandFrameV2.Write -> {
            val write = frame.value
            if (write.key == row.key) {
                cutCheck(!written)
                requireSameWrite(write, row.key, row.generation, row.schema, row.payload, row.digest)
                written = true
            } else if (write.key.kind == StockRelationalKindsV2.VALUE_SLICE) {
                val record = LocalStockRelationalCodecV2.decode(read.scope, write.key, write.storageGeneration,
                    write.schema, write.payload, write.payloadDigest)
                val body = record.body as? StockRelationalBody.ValueSlice ?: inconsistentStock()
                if (body.issueId == issueId && body.allocationId == slice.allocation.allocationId) {
                    cutCheck(restored == null && record.generation == Revision(1) && record.previous == null &&
                        record.producer == row.producer && record.key == stockValueSliceKey(body.eventId, body.allocationId))
                    restored = body
                }
            }
        }
        is RetainedCommandFrameV2.Source -> {
            val source = frame.value as? StreamedSourceObservationV2.Aggregate
            if (source?.key == row.key) {
                cutCheck(before == null)
                val old = LocalStockRelationalCodecV2.decode(read.scope, source.key, source.generation, source.schema,
                    source.payload, source.payloadHash)
                cutCheck(old.producer == source.producer && old.generation == previous.revision &&
                    StockPreviousWire(old.producer.operationId, old.generation, old.digest.value) == previous)
                before = (old.body as? StockRelationalBody.IssueSlice)?.value ?: inconsistentStock()
            }
        }
        is RetainedCommandFrameV2.Effect -> if (frame.value.kind == STOCK_ACTION_EFFECT_V2) {
            val intent = stockDecode(frame.value.payload, StockIntentV2Wire.serializer())
            cutCheck(frame.value.id == stockIntentId(intent))
            if (intent is StockIntentV2Wire.RetailReturn) {
                cutCheck(request == null && intent.issueId == issueId)
                request = intent
            }
        }
        else -> Unit
    } }
    val old = before ?: inconsistentStock()
    val value = restored ?: inconsistentStock()
    val selection = (request ?: inconsistentStock()).selections.singleOrNull { it.allocationId == slice.allocation.allocationId }
        ?: inconsistentStock()
    cutCheck(written && value.sourceId == request?.restorationId && value.sourceId != issueId &&
        value.pool == slice.allocation.position.pool && value.quantity == selection.quantity && value.quantity.scaled > 0 &&
        old == slice.copy(restoredQuantity = old.restoredQuantity) &&
        slice == old.copy(restoredQuantity = old.restoredQuantity + value.quantity) && slice.restoredQuantity <= slice.allocation.quantity &&
        value.originalValue == InventoryValuationProjection.originalRestorationValue(old, value.quantity))
    return slice
}

/** Verifier: the typed selection is bound to this Return's one RetailReturn and its literal BEFORE
 * header, and every selected BEFORE slice closes the same bounded crosswalk. */
internal suspend fun requireRetailIssuePredecessor(stock: LocalStockRelationalInspection,
    intent: StockIntentV2Wire.RetailIssuePredecessor): StockRetailIssueCut {
    cutCheck(stock.original.identity.producer.command == LocalStockRelationalProfileV2.RETURN_COMMAND)
    val retail = stockRetailReturnForIssue(stock, intent.issueId) ?: inconsistentStock()
    var returns = 0L
    stock.intents { if (it is StockIntentV2Wire.RetailReturn) returns = stockCheckedAdd(returns, 1) }
    cutCheck(returns == 1L && retail.selections.isNotEmpty() &&
        retail.selections.map { it.allocationId }.distinct().size == retail.selections.size)
    val access = stockRetailIssueCutAccess(stock)
    val cut = requireStockRetailIssueCut(access, intent.issueId, retail.selections.first().allocationId)
    cutCheck(cut.row.generation == intent.revision && cut.row.producer.operationId == intent.writerId &&
        cut.first.original.identity.producer.operationId == intent.firstId && cut.header.revision == retail.revision)
    for (selection in retail.selections) {
        val row = stock.before(LocalStockRelationalProfileV2.issueSliceKey(intent.issueId, selection.allocationId)) ?: inconsistentStock()
        requireStockRetailSliceCut(access, row, intent.issueId)
    }
    return cut
}

/** The bounded selection recorded by this exact Return original, if any. */
internal suspend fun stockRetailIssueCutIntent(stock: LocalStockRelationalInspection,
    issueId: DomainId): StockIntentV2Wire.RetailIssuePredecessor? {
    val found = stock.intent(retailIssuePredecessorIntentId(issueId)) ?: return null
    return (found as? StockIntentV2Wire.RetailIssuePredecessor)?.also { cutCheck(it.issueId == issueId) } ?: inconsistentStock()
}

/** Public result of the held settled-writer cut for the sales Return pre-check. */
public class LocalStockSettledRetailReturnIssue internal constructor(
    public val header: LocalStockIssueHeader,
    public val first: LocalStockIssueOriginal,
    /** Present selected slices only, in the IssueValues index order (allocation ID). */
    public val slices: List<InventoryIssueSlice>,
)
