package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId

/** Null line means a source-only partition selection, not an invented receipt-line alias. */
internal data class ArrivalOrdinaryReceiptIdentityV2(val sourceId: DomainId, val lineId: DomainId?)
internal data class ArrivalOrdinaryReceiptCutV2(val used: Boolean, val resources: Set<RecoveryResourceKey>)

/**
 * Bounded point claim lookups for ordinary receiving collisions on candidate `sourceId`/`lineId`.
 * Avoids scanning the entire branch's `RECEIPT_DOCUMENT` table (which previously created a
 * permanent 512-receipt branch capacity cliff). When a `receiptLineClaim` hits, the owning
 * receipt document is loaded, validated fail-closed, and its custody resources are attached.
 */
internal suspend fun observeArrivalOrdinaryReceiptsV2(stock: LocalStockRepository, view: CommandReadView,
    identities: List<ArrivalOrdinaryReceiptIdentityV2>): ArrivalOrdinaryReceiptCutV2 {
    require(identities.isNotEmpty())
    val loadedReceipts = linkedMapOf<DomainId, StockReceiptWire>()
    val resources = linkedSetOf<RecoveryResourceKey>()
    suspend fun loadReceiptByClaim(candidateId: DomainId): StockReceiptWire? {
        val owner = view.claim(LocalStockStoreProfile.receiptLineClaim(candidateId)) ?: return null
        loadedReceipts[owner]?.let { return it }
        val key = AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, owner)
        val receipt = checkNotNull(stock.record(view, key, StockReceiptWire.serializer())) {
            "Selected receipt source has no genuine receipt document"
        }
        requireArrivalReceiptIdentityV2(key, receipt.value)
        check(view.claim(LocalStockStoreProfile.documentClaim(key.id)) == key.id)
        for (line in receipt.value.lines) {
            check(view.claim(LocalStockStoreProfile.receiptLineClaim(line.request.sourceId)) == key.id)
        }
        loadedReceipts[owner] = receipt.value
        resources += arrivalOrdinaryReceiptResourcesV2(receipt.value)
        return receipt.value
    }
    var used = false
    for (identity in identities) {
        val sourceOwner = loadReceiptByClaim(identity.sourceId)
        if (sourceOwner != null) {
            check(sourceOwner.lines.any { it.request.sourceId == identity.sourceId }) {
                "Selected receipt source has no genuine receipt line owner"
            }
            used = true
        }
        identity.lineId?.let { lineId ->
            if (lineId != identity.sourceId) {
                val lineOwner = loadReceiptByClaim(lineId)
                if (lineOwner != null) {
                    used = true
                }
            }
        }
    }
    return ArrivalOrdinaryReceiptCutV2(used, resources.toSet())
}

/**
 * Core-authenticated bounded native BEFORE claim verification matching [observeArrivalOrdinaryReceiptsV2].
 * Present sources must already have completed their own whole stock producer join; no historical
 * `CommandReadView` or branch-wide receipt scan is performed.
 */
internal suspend fun observeArrivalOrdinaryReceiptsBeforeV2(command: RuntimeHistoricalCommand,
    identities: List<ArrivalOrdinaryReceiptIdentityV2>): ArrivalOrdinaryReceiptCutV2 {
    require(identities.isNotEmpty())
    val loadedReceipts = linkedMapOf<DomainId, StockReceiptWire>()
    val resources = linkedSetOf<RecoveryResourceKey>()
    suspend fun loadReceiptByClaim(candidateId: DomainId): StockReceiptWire? {
        val owner = command.claim(LocalStockStoreProfile.receiptLineClaim(candidateId)) ?: return null
        loadedReceipts[owner]?.let { return it }
        val key = AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, owner)
        val source = checkNotNull(command.aggregateSource(key)) {
            "Original selected receipt source has no genuine receipt document"
        }
        check(sha256(source.row.payload.copyBytes()) == source.row.digest)
        val envelope = stockRecord(source.row, command.scope)
        val receipt = stockBody(envelope.body, StockReceiptWire.serializer())
        requireArrivalReceiptIdentityV2(key, receipt)
        check(command.claim(LocalStockStoreProfile.documentClaim(key.id)) == key.id)
        for (line in receipt.lines) {
            check(command.claim(LocalStockStoreProfile.receiptLineClaim(line.request.sourceId)) == key.id)
        }
        loadedReceipts[owner] = receipt
        resources += arrivalOrdinaryReceiptResourcesV2(receipt)
        return receipt
    }
    var used = false
    for (identity in identities) {
        val sourceOwner = loadReceiptByClaim(identity.sourceId)
        if (sourceOwner != null) {
            check(sourceOwner.lines.any { it.request.sourceId == identity.sourceId }) {
                "Original selected receipt source has no genuine receipt line owner"
            }
            used = true
        }
        identity.lineId?.let { lineId ->
            if (lineId != identity.sourceId) {
                val lineOwner = loadReceiptByClaim(lineId)
                if (lineOwner != null) {
                    used = true
                }
            }
        }
    }
    return ArrivalOrdinaryReceiptCutV2(used, resources.toSet())
}

private fun requireArrivalReceiptIdentityV2(key: AggregateKey, receipt: StockReceiptWire) {
    check(key.kind == LocalStockStoreProfile.RECEIPT_DOCUMENT && receipt.receiptId == key.id &&
        receipt.lines.isNotEmpty() && receipt.lines.size <= LocalStockStoreProfile.MAX_LINES_PER_COMMAND &&
        receipt.lines.map { it.request.lineId }.distinct().size == receipt.lines.size &&
        receipt.lines.map { it.request.sourceId }.distinct().size == receipt.lines.size)
    receipt.lines.forEach { it.request.restore() }
}

private fun arrivalOrdinaryReceiptResourcesV2(receipt: StockReceiptWire): Set<RecoveryResourceKey> = buildSet {
    add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, receipt.receiptId))
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, receipt.recordedBy))
    for (line in receipt.lines) {
        add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, line.request.lineId))
        add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, line.request.sourceId))
    }
}
