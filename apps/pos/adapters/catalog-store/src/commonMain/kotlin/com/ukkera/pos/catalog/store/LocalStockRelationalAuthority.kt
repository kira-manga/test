package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId

/** One real configuration/PO authority bridge, installed with the SAME stock repository and
 * handler authority. Current and historical reads use production decoders and signature checks;
 * no reusable authority token, fake historical view or alternate stock persistence is created. */
public class LocalStockRelationalAuthority(
    private val configuration: LocalConfigurationRepository,
    private val purchasing: LocalPurchasingReceivingAuthority,
    private val serials: LocalStockRelationalSerialAuthority? = null,
) : LocalStockRelationalAuthorityReader, LocalStockAuthorityReader by configuration {
    override public suspend fun currentPurchaseOrder(view: CommandReadView, orderId: DomainId): LocalStockApprovedPurchaseOrderV1? =
        purchasing.order(view, orderId)
    override public suspend fun currentBulkOpeningBatchState(
        view: CommandReadView,
        basisId: DomainId,
    ): LocalStockBulkOpeningBatchStateAuthority? {
        val batchId = view.claim(LocalBulkOpeningCodec.basisClaim(basisId)) ?: return null
        val row = view.aggregate(LocalBulkOpeningCodec.key(batchId))
            ?: throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
        return decodeBulkOpeningBatchStateAuthority(view.scope, batchId, basisId, row)
    }
    override public suspend fun currentBulkOpeningReceiptOwner(
        view: CommandReadView,
        documentId: DomainId,
    ): DomainId? {
        view.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(documentId))?.let { return it }
        return findLegacyBulkOpeningReceiptOwner(view, documentId)
    }
    override public suspend fun currentBulkOpeningSliceConflictOwner(
        view: CommandReadView,
        sourceIds: Set<DomainId>,
        lineIds: Set<DomainId>,
        serialIds: Set<DomainId>,
        serialCodes: Set<String>,
        skuLots: Set<Pair<DomainId, DomainId>>,
        firstEntrySkuIds: Set<DomainId>,
        excludeBatchId: DomainId?,
    ): DomainId? = findBulkOpeningSliceConflictOwner(
        view = view,
        sourceIds = sourceIds,
        lineIds = lineIds,
        serialIds = serialIds,
        serialCodes = serialCodes,
        skuLots = skuLots,
        firstEntrySkuIds = firstEntrySkuIds,
        excludeBatchId = excludeBatchId,
    )
    override public suspend fun historicalBulkOpeningBatchState(
        command: RuntimeHistoricalCommand,
        basisId: DomainId,
    ): LocalStockBulkOpeningBatchStateAuthority? {
        val batchId = command.claim(LocalBulkOpeningCodec.basisClaim(basisId)) ?: return null
        val source = command.aggregateSource(LocalBulkOpeningCodec.key(batchId))
            ?: throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
        return decodeBulkOpeningBatchStateAuthority(command.scope, batchId, basisId, source.row)
    }
    override public suspend fun historicalBulkOpeningReceiptOwner(
        command: RuntimeHistoricalCommand,
        documentId: DomainId,
    ): DomainId? {
        command.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(documentId))?.let { return it }
        return findLegacyBulkOpeningReceiptOwner(command, documentId)
    }
    override public suspend fun historicalBulkOpeningSliceConflictOwner(
        command: RuntimeHistoricalCommand,
        sourceIds: Set<DomainId>,
        lineIds: Set<DomainId>,
        serialIds: Set<DomainId>,
        serialCodes: Set<String>,
        skuLots: Set<Pair<DomainId, DomainId>>,
        firstEntrySkuIds: Set<DomainId>,
        excludeBatchId: DomainId?,
        allowHistoricalPr561TieConflict: Boolean,
        allowHistoricalPre565SupersededConflict: Boolean,
    ): DomainId? = findBulkOpeningSliceConflictOwner(
        command = command,
        sourceIds = sourceIds,
        lineIds = lineIds,
        serialIds = serialIds,
        serialCodes = serialCodes,
        skuLots = skuLots,
        firstEntrySkuIds = firstEntrySkuIds,
        excludeBatchId = excludeBatchId,
        allowHistoricalPr561TieConflict = allowHistoricalPr561TieConflict,
        allowHistoricalPre565SupersededConflict = allowHistoricalPre565SupersededConflict,
    )
    override public suspend fun serialRegistration(view: CommandReadView, serialId: DomainId): LocalStockSerialRegistration? = serials?.current(view, serialId)
    override public suspend fun retainedItem(original: RetainedStreamedCommand, skuId: DomainId): LocalStockItemAuthority =
        configuration.retainedStockItem(original, skuId)
    override public suspend fun retainedWarehouse(original: RetainedStreamedCommand, warehouseId: DomainId): LocalStockWarehouseAuthority =
        configuration.retainedStockWarehouse(original, warehouseId)
    override public suspend fun historicalWarehouse(command: RuntimeHistoricalCommand, warehouseId: DomainId): LocalStockWarehouseAuthority? =
        configuration.historicalStockWarehouse(command, warehouseId)
    override public suspend fun retainedBasis(original: RetainedStreamedCommand, basisId: DomainId): LocalStockReceivingBasis =
        configuration.retainedStockBasis(original, basisId)
    override public suspend fun retainedSerialRegistration(original: RetainedStreamedCommand, serialId: DomainId): LocalStockSerialRegistration? =
        serials?.retained(original, serialId)
    override public suspend fun retainedCountSurplus(original: RetainedStreamedCommand, basisId: DomainId): LocalCountSurplusBasis =
        retainedLocalCountSurplusBasis(original, basisId)
    override public suspend fun retainedPurchaseOrder(original: RetainedStreamedCommand, orderId: DomainId): LocalStockApprovedPurchaseOrderV1 =
        purchasing.retainedStockOrder(original, orderId)
    override public suspend fun retainedBulkOpeningNextChunk(
        original: RetainedStreamedCommand,
        basisId: DomainId,
    ): LocalStockBulkOpeningChunkAuthority? {
        val claimKey = LocalBulkOpeningCodec.basisClaim(basisId)
        var observed: StreamedSourceObservationV2.Claim? = null
        original.frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Claim
            if (source?.key == claimKey) {
                check(observed == null)
                observed = source
            }
        }
        val batchId = observed?.ownerId ?: return null
        val row = stockReceivingCurrent(original, LocalBulkOpeningCodec.key(batchId))
        return when (val state = decodeBulkOpeningBatchStateAuthority(original.identity.scope, batchId, basisId, row)) {
            is LocalStockBulkOpeningBatchStateAuthority.NextChunk -> state.chunk
            is LocalStockBulkOpeningBatchStateAuthority.Completed ->
                throw LocalStockRejected(LocalStockFailure.OPENING_ALREADY_ESTABLISHED)
        }
    }
    override public fun receivingClaims(basis: LocalStockReceivingBasis, purchase: LocalStockApprovedPurchaseOrderV1?): List<StreamedSourceObservationV2.Claim> {
        val claims = basis.lines.map { StreamedSourceObservationV2.Claim(
            ClaimKey(LocalConfigurationProfile.SOURCE_CLAIM, "allocation/${it.allocationId.value}"), basis.basisId) }.toMutableList()
        if (purchase != null) {
            check(purchase.order.id == basis.basisId && purchase.basis.scope == basis.scope)
            claims += StreamedSourceObservationV2.Claim(purchasingClaim(LocalPurchasingProfile.ORDER, purchase.order.id), purchase.order.id)
            claims += StreamedSourceObservationV2.Claim(purchasingReferenceClaim(basis.scope, "order", purchase.order.supplierId, purchase.order.reference), purchase.order.id)
        }
        check(claims.map { it.key }.distinct().size == claims.size)
        return claims
    }
}

/** The actual loan-bound retained frame reader performs a full EOF scan. This helper only
 * materializes ONE exact already-observed Current row; missing/Absent is never an empty approval. */
internal suspend fun stockReceivingCurrent(original: RetainedStreamedCommand, key: AggregateKey): StoredAggregate {
    var found: StreamedSourceObservationV2.Current? = null
    original.frames { frame ->
        val value = (frame as? RetainedCommandFrameV2.Source)?.value
        if (value is StreamedSourceObservationV2.Current && value.key == key) { check(found == null); found = value }
        if (value is StreamedSourceObservationV2.CurrentAbsent && value.key == key) error("Required receiving authority was absent")
    }
    val value = found ?: error("Retained literal receiving authority unavailable")
    check(value.generation.value >= 1 && value.payloadHash == sha256(value.payload.copyBytes()))
    val row = original.sourceRow(key) ?: error("Literal receiving authority source unavailable")
    check(row.key == value.key && row.revision == value.generation && row.schema == value.schema && row.payload == value.payload && row.digest == value.payloadHash)
    return row
}

private fun decodeBulkOpeningBatchStateAuthority(
    scope: com.ukkera.pos.security.BranchScope,
    batchId: DomainId,
    basisId: DomainId,
    row: StoredAggregate,
): LocalStockBulkOpeningBatchStateAuthority {
    if (row.key != LocalBulkOpeningCodec.key(batchId) ||
        row.schema != LocalBulkOpeningCodec.SCHEMA ||
        row.digest != sha256(row.payload.copyBytes())
    ) {
        throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
    }
    val stored = try {
        LocalBulkOpeningCodec.decodeRecord(row.payload)
    } catch (_: IllegalArgumentException) {
        throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
    }
    if (stored.scope != scope || stored.batch.batchId != batchId || stored.batch.basisId != basisId) {
        throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
    }
    val stamp = LocalStockSourceStamp(row.key, row.revision, row.digest)
    val nextChunk = stored.batch.nextChunkOrNull()
        ?: return LocalStockBulkOpeningBatchStateAuthority.Completed(stored.batch.batchId, stamp)
    return LocalStockBulkOpeningBatchStateAuthority.NextChunk(
        LocalStockBulkOpeningChunkAuthority(
            scope = stored.scope,
            batchId = stored.batch.batchId,
            basisId = stored.batch.basisId,
            basisRevision = stored.batch.basisRevision,
            reasonCode = stored.batch.reasonCode,
            chunkIndex = nextChunk.chunkIndex,
            chunkReceiptId = nextChunk.chunkReceiptId,
            slices = nextChunk.slices.map { slice ->
                LocalStockBulkOpeningSliceAuthority(
                    sourceId = slice.sourceId,
                    allocationId = slice.allocationId,
                    skuId = slice.skuId,
                    warehouseId = slice.warehouseId,
                    quantity = slice.quantity,
                    ownedValue = slice.ownedValue ?: throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT),
                    lotId = slice.lotId,
                    expiresAt = slice.expiresAt,
                    serialId = slice.serialId,
                    serialCode = slice.serialCode,
                    disposition = slice.disposition,
                )
            },
            source = stamp,
        ),
    )
}
