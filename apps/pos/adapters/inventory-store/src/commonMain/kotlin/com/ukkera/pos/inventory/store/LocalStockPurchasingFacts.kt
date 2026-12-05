package com.ukkera.pos.inventory.store

import com.ukkera.pos.catalog.ProductUnitConversion
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.ReservationStatus
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.StockOwnership
import com.ukkera.pos.inventory.StockSafety
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.*
import kotlinx.serialization.KSerializer

/** Literal allowance facts from the actual current loan or native BEFORE cut.
 * They are not a new receiving permission or an unused-right proof. */
public class LocalPurchaseAllowanceFacts internal constructor(
    public val allocationId: DomainId, public val basisId: DomainId, public val supplierId: DomainId?,
    public val skuId: DomainId, public val warehouseId: DomainId,
    public val committedQuantity: Quantity, public val acceptedQuantity: Quantity,
    public val pendingInspectionQuantity: Quantity, public val committedOwnedValue: Money,
    public val source: LocalStockSourceStamp,
)

/**
 * Non-serializable stock facts from a current loan or a core-created native BEFORE cut.
 * Original receipt, observed inspection-release amount, existing allowance and source claims
 * are checked against REAL complete producers. The constructor is not a remote verifier port;
 * these facts alone are not historical-frontier/recovery authority.
 */
public class LocalPurchaseReceiptFacts internal constructor(
    public val scope: BranchScope, public val receiptId: DomainId, public val lineId: DomainId,
    public val sourceId: DomainId, public val receiptRevision: Revision,
    public val basisId: DomainId, public val basisRevision: Revision, public val basisKind: LocalStockBasisKind,
    public val supplierId: DomainId?, public val allocationId: DomainId,
    public val skuId: DomainId, public val warehouseId: DomainId,
    public val purchaseQuantity: Quantity, public val baseQuantity: Quantity,
    public val conversion: ProductUnitConversion?, public val originalOwnedValue: Money?,
    public val disposition: LocalReceiptDisposition, public val acceptedQuantity: Quantity,
    public val lotId: DomainId?, public val serialId: DomainId?, public val receivedAt: UtcInstant,
    public val allowance: LocalPurchaseAllowanceFacts?, public val source: LocalStockSourceStamp,
    public val poValuation: LocalPoReceiptLineValuationV1?,
    resources: Set<RecoveryResourceKey>,
) {
    private val copiedResources: Set<RecoveryResourceKey> = resources.toSet()
    public val recoveryResources: Set<RecoveryResourceKey> get() = copiedResources.toSet()
}

public suspend fun LocalStockRepository.purchaseAllowanceFacts(
    view: CommandReadView, allocationId: DomainId,
): LocalPurchaseAllowanceFacts? = purchaseAllowanceFacts(CurrentPurchasingStockObservation(this, view), allocationId)

/** Only core-created active history reaches this overload; no current row is substituted. */
public suspend fun LocalStockRepository.purchaseAllowanceFacts(
    command: RuntimeHistoricalCommand, allocationId: DomainId,
): LocalPurchaseAllowanceFacts? = purchaseAllowanceFacts(HistoricalPurchasingStockObservation(command), allocationId)

private suspend fun purchaseAllowanceFacts(
    observation: PurchasingStockObservation, allocationId: DomainId,
): LocalPurchaseAllowanceFacts? = observation.document(AggregateKey(LocalStockStoreProfile.ALLOWANCE, allocationId), StockAllowanceWire.serializer())?.let { record ->
    val value = record.value
    requireAllowance(value)
    localStockCheck(value.allocationId == allocationId, LocalStockFailure.STORAGE_INCONSISTENT)
    LocalPurchaseAllowanceFacts(value.allocationId, value.basisId, value.supplierId, value.skuId, value.warehouseId,
        value.committedQuantity, value.acceptedQuantity, value.pendingInspectionQuantity, value.committedOwnedValue,
        LocalStockSourceStamp(record.row.key, record.row.revision, record.row.digest))
}

public suspend fun LocalStockRepository.purchaseReceiptFacts(
    view: CommandReadView, receiptId: DomainId, lineId: DomainId,
): LocalPurchaseReceiptFacts? = purchaseReceiptFacts(CurrentPurchasingStockObservation(this, view), receiptId, lineId)

public suspend fun LocalStockRepository.purchaseReceiptFacts(
    command: RuntimeHistoricalCommand, receiptId: DomainId, lineId: DomainId,
): LocalPurchaseReceiptFacts? = purchaseReceiptFacts(HistoricalPurchasingStockObservation(command), receiptId, lineId)

/** Exact native-observed financial BEFORE source. Current mutable receipt/allowance rows
 * are never used; each immutable producer is fully qualified on the same actual loan. */
public suspend fun LocalStockRepository.purchaseReceiptFacts(sources: RuntimeHistoricalFinancialSources,
    view: CommandReadView, receiptId: DomainId, lineId: DomainId): LocalPurchaseReceiptFacts? =
    purchaseReceiptFacts(FinancialPurchasingStockObservation(this, sources, view), receiptId, lineId)

private suspend fun purchaseReceiptFacts(
    observation: PurchasingStockObservation, receiptId: DomainId, lineId: DomainId,
): LocalPurchaseReceiptFacts? {
    val receipt = observation.document(AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, receiptId), StockReceiptWire.serializer()) ?: return null
    val header = receipt.value
    localStockCheck(header.receiptId == receiptId, LocalStockFailure.STORAGE_INCONSISTENT)
    val line = header.lines.singleOrNull { it.request.lineId == lineId } ?: return null
    val input = line.request.restore()
    localStockCheck(observation.claim(LocalStockStoreProfile.receiptLineClaim(input.sourceId)) == receiptId, LocalStockFailure.STORAGE_INCONSISTENT)
    val sourceOwner = observation.claim(LocalStockStoreProfile.sourceClaim(input.sourceId))
    if (input.disposition == LocalReceiptDisposition.REFUSED) {
        localStockCheck(sourceOwner == null, LocalStockFailure.STORAGE_INCONSISTENT)
    } else {
        val originId = sourceOwner ?: throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
        val (identity, request) = observation.receiptOriginal(OperationId(originId.value))
        localStockCheck(identity.operationId.value == originId.value, LocalStockFailure.STORAGE_INCONSISTENT)
        localStockCheck(request.receiptId == receiptId && request.basisId == header.basisId &&
            request.lines.singleOrNull { it.lineId == lineId } == input, LocalStockFailure.STORAGE_INCONSISTENT)
    }
    val zero = line.baseQuantity.copy(scaled = 0)
    localStockCheck(line.releasedFromQuarantine.unitId == zero.unitId && line.releasedFromQuarantine.scale == zero.scale &&
        line.releasedFromQuarantine >= zero && line.releasedFromQuarantine <= line.baseQuantity, LocalStockFailure.STORAGE_INCONSISTENT)
    val accepted = when (input.disposition) {
        LocalReceiptDisposition.RELEASED -> { localStockCheck(line.releasedFromQuarantine == zero, LocalStockFailure.STORAGE_INCONSISTENT); line.baseQuantity }
        LocalReceiptDisposition.QUARANTINE -> line.releasedFromQuarantine
        LocalReceiptDisposition.REJECTED_HELD, LocalReceiptDisposition.REFUSED -> {
            localStockCheck(line.releasedFromQuarantine == zero, LocalStockFailure.STORAGE_INCONSISTENT); zero
        }
    }
    val allowance = purchaseAllowanceFacts(observation, input.allocationId)
    if (input.disposition in setOf(LocalReceiptDisposition.RELEASED, LocalReceiptDisposition.QUARANTINE)) {
        val current = allowance ?: throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
        localStockCheck(current.basisId == header.basisId && current.supplierId == header.supplierId && current.skuId == input.skuId &&
            current.warehouseId == input.warehouseId && current.committedQuantity.unitId == zero.unitId &&
            current.committedQuantity.scale == zero.scale && current.committedQuantity >= line.baseQuantity &&
            current.acceptedQuantity >= accepted, LocalStockFailure.STORAGE_INCONSISTENT)
    }
    val resources = buildSet {
        add(RecoveryResourceKey(RecoveryResourceKind.PO_ALLOWANCE, header.basisId))
        add(RecoveryResourceKey(RecoveryResourceKind.PO_ALLOWANCE, input.allocationId))
        listOf(receiptId, lineId, input.sourceId).forEach { add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, it)) }
        listOf(header.recordedBy, header.approvedBy, header.policyId).forEach { add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, it)) }
        header.sources.forEach { add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, it.id)) }
        header.supplierId?.let { add(RecoveryResourceKey(RecoveryResourceKind.SUPPLIER_SETTLEMENT, it)) }
        listOfNotNull(input.skuId, input.warehouseId, input.sourceId, input.lotId, input.serialId).forEach {
            add(RecoveryResourceKey(RecoveryResourceKind.STOCK, it))
        }
        if (input.disposition != LocalReceiptDisposition.REFUSED) {
            val position = receiptPosition(input, header.supplierId).inScope(observation.scope)
            add(RecoveryResourceKey(RecoveryResourceKind.STOCK, LocalStockStoreProfile.positionKey(position).id))
            if (input.disposition != LocalReceiptDisposition.REJECTED_HELD)
                add(RecoveryResourceKey(RecoveryResourceKind.STOCK, LocalStockStoreProfile.poolKey(position.pool).id))
        }
    }
    return LocalPurchaseReceiptFacts(observation.scope, receiptId, lineId, input.sourceId, receipt.row.revision,
        header.basisId, header.basisRevision, LocalStockBasisKind.valueOf(header.basisKind), header.supplierId, input.allocationId,
        input.skuId, input.warehouseId, input.quantity, line.baseQuantity,
        line.conversion?.let { ProductUnitConversion(it.id, it.revision, it.productId, it.sourceUnitId, it.targetUnitId, it.rate, it.massVolumeEvidenceId) },
        input.originalValue, input.disposition, accepted, input.lotId, input.serialId, header.receivedAt, allowance,
        LocalStockSourceStamp(receipt.row.key, receipt.row.revision, receipt.row.digest), poReceiptLineValuation(header, lineId), resources)
}

/** Closed factual observation sources. Neither can construct a historical CommandReadView,
 * execute a handler, invent an original, or treat unavailable production history as empty. */
private sealed interface PurchasingStockObservation {
    val scope: BranchScope
    suspend fun <T> document(key: AggregateKey, serializer: KSerializer<T>): LocalStockRecord<T>?
    suspend fun claim(key: ClaimKey): DomainId?
    suspend fun receiptOriginal(operationId: OperationId): Pair<StreamedProducerIdentityV2, LocalGoodsReceiptRequest>
}

private fun purchasingStockClaim(key: AggregateKey): ClaimKey = when (key.kind) {
    LocalStockStoreProfile.RECEIPT_DOCUMENT -> LocalStockStoreProfile.documentClaim(key.id)
    LocalStockStoreProfile.ALLOWANCE -> LocalStockStoreProfile.allowanceClaim(key.id)
    else -> inconsistentStock()
}

private class CurrentPurchasingStockObservation(
    private val repository: LocalStockRepository, private val view: CommandReadView,
) : PurchasingStockObservation {
    override val scope: BranchScope get() = view.scope
    override suspend fun <T> document(key: AggregateKey, serializer: KSerializer<T>): LocalStockRecord<T>? {
        val record = repository.record(view, key, serializer)
        val owner = claim(purchasingStockClaim(key))
        localStockCheck(if (record == null) owner == null else owner == key.id, LocalStockFailure.STORAGE_INCONSISTENT)
        return record
    }
    override suspend fun claim(key: ClaimKey): DomainId? = view.claim(key)
    override suspend fun receiptOriginal(operationId: OperationId): Pair<StreamedProducerIdentityV2, LocalGoodsReceiptRequest> {
        if (repository.isRelationalCurrent(view)) {
            val original = view.requireStockRelational().originals.read(operationId) ?: unavailableProducer()
            when (original) {
                is RetainedOriginalV2.Legacy -> repository.requireProducer(view, original.evidence)
                is RetainedOriginalV2.Streamed -> repository.requireRelationalProducer(view, original.evidence)
            }
            return purchasingStockProducer(original) to purchasingReceiptRequest(original, scope)
        }
        val original = view.retainedCommand(operationId) ?: unavailableProducer()
        repository.requireProducer(view, original)
        // The legacy loan returns its actual retained evidence, not a core-created
        // original-frame capability. Interpret its verified data without minting one.
        return StreamedProducerIdentityV2(original.operationId, original.command, original.originalActorId,
            original.semanticDigest) to purchasingReceiptRequest(original, scope)
    }
}

private class HistoricalPurchasingStockObservation(private val command: RuntimeHistoricalCommand) : PurchasingStockObservation {
    override val scope: BranchScope get() = command.scope
    override suspend fun <T> document(key: AggregateKey, serializer: KSerializer<T>): LocalStockRecord<T>? {
        val source = command.aggregateSource(key)
        val owner = claim(purchasingStockClaim(key))
        localStockCheck(if (source == null) owner == null else owner == key.id, LocalStockFailure.STORAGE_INCONSISTENT)
        if (source == null) return null
        val record = receiptDocument(source.row, scope, serializer)
        val producer = record.envelope.producer
        localStockCheck(purchasingStockProducer(source.original) == StreamedProducerIdentityV2(producer.operationId,
            producer.commandKey(), producer.actorId, com.ukkera.pos.security.PayloadDigest(producer.digest)), LocalStockFailure.STORAGE_INCONSISTENT)
        return record
    }
    override suspend fun claim(key: ClaimKey): DomainId? = command.claim(key)
    override suspend fun receiptOriginal(operationId: OperationId): Pair<StreamedProducerIdentityV2, LocalGoodsReceiptRequest> {
        val original = command.earlierOriginal(operationId) ?: unavailableProducer()
        return purchasingStockProducer(original) to purchasingReceiptRequest(original, scope)
    }
}

private class FinancialPurchasingStockObservation(private val repository: LocalStockRepository,
    private val sources: RuntimeHistoricalFinancialSources, private val view: CommandReadView) : PurchasingStockObservation {
    override val scope: BranchScope get() = sources.evidence.scope
    override suspend fun <T> document(key: AggregateKey, serializer: KSerializer<T>): LocalStockRecord<T>? {
        check(view.scope == scope)
        val source = sources.aggregateSource(key)
        val owner = claim(purchasingStockClaim(key))
        localStockCheck(if (source == null) owner == null else owner == key.id, LocalStockFailure.STORAGE_INCONSISTENT)
        if (source == null) return null
        requireOriginal(source.original)
        val record = receiptDocument(source.row, scope, serializer)
        val producer = record.envelope.producer
        localStockCheck(purchasingStockProducer(source.original) == StreamedProducerIdentityV2(producer.operationId,
            producer.commandKey(), producer.actorId, com.ukkera.pos.security.PayloadDigest(producer.digest)), LocalStockFailure.STORAGE_INCONSISTENT)
        return record
    }
    override suspend fun claim(key: ClaimKey): DomainId? = sources.claim(key)
    override suspend fun receiptOriginal(operationId: OperationId): Pair<StreamedProducerIdentityV2, LocalGoodsReceiptRequest> {
        val original = view.requireStockRelational().originals.read(operationId) ?: unavailableProducer()
        localStockCheck(purchasingStockProducer(original).operationId == operationId, LocalStockFailure.STORAGE_INCONSISTENT)
        requireOriginal(original)
        return purchasingStockProducer(original) to purchasingReceiptRequest(original, scope)
    }
    private suspend fun requireOriginal(original: RetainedOriginalV2) {
        when (original) {
            is RetainedOriginalV2.Legacy -> {
                val value = original.evidence
                localStockCheck(value.scope == scope && value.assignmentId == sources.evidence.assignmentId &&
                    value.authorityEpoch == sources.evidence.authorityEpoch && value.sequence < sources.evidence.sequence,
                    LocalStockFailure.STORAGE_INCONSISTENT)
                repository.requireProducer(view, value)
            }
            is RetainedOriginalV2.Streamed -> {
                val value = original.evidence
                localStockCheck(value.identity.scope == scope && value.identity.assignmentId == sources.evidence.assignmentId &&
                    value.identity.authorityEpoch == sources.evidence.authorityEpoch && value.identity.sequence < sources.evidence.sequence,
                    LocalStockFailure.STORAGE_INCONSISTENT)
                repository.requireRelationalProducer(view, value)
            }
        }
    }
}

private fun purchasingStockProducer(original: RetainedOriginalV2): StreamedProducerIdentityV2 = when (original) {
    is RetainedOriginalV2.Legacy -> with(original.evidence) { StreamedProducerIdentityV2(operationId, command, originalActorId, semanticDigest) }
    is RetainedOriginalV2.Streamed -> original.evidence.identity.producer
}

/** Data reconstruction only AFTER the actual whole producer passed on its real observation
 * source. The normalized receipt uses the same original PO allocation algorithm as receiving. */
private suspend fun purchasingReceiptRequest(original: RetainedOriginalV2, scope: BranchScope): LocalGoodsReceiptRequest = when (original) {
    is RetainedOriginalV2.Legacy -> purchasingReceiptRequest(original.evidence, scope)
    is RetainedOriginalV2.Streamed -> {
        val evidence = original.evidence
        localStockCheck(evidence.identity.scope == scope && evidence.identity.producer.command == LocalStockRelationalProfileV2.COMMAND,
            LocalStockFailure.STORAGE_INCONSISTENT)
        val command = LocalStockRelationalCommandsV2.decode(evidence.normalized)
        localStockCheck(LocalStockRelationalCommandsV2.encode(command) == evidence.normalized, LocalStockFailure.STORAGE_INCONSISTENT)
        when (command) {
            is LocalStockRelationalCommand.Receive -> {
                localStockCheck(command.operationId == evidence.identity.producer.operationId, LocalStockFailure.STORAGE_INCONSISTENT)
                command.request
            }
            is LocalStockRelationalCommand.ReceivePo -> {
                val request = command.request
                localStockCheck(command.operationId == evidence.identity.producer.operationId, LocalStockFailure.STORAGE_INCONSISTENT)
                val row = evidence.writeRow(AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, request.receiptId)) ?: inconsistentStock()
                val receipt = receiptDocument(row, scope, StockReceiptWire.serializer()).value
                val proof = receipt.poValuation ?: inconsistentStock()
                localStockCheck(receipt.basisKind == LocalStockBasisKind.LOCAL_PURCHASE.name && receipt.basisId == request.orderId &&
                    receipt.supplierId == proof.order.supplierId && receipt.sources.contains(StockSourceStampWire.from(proof.orderSource.stamp())) &&
                    evidence.identity.recordedAt >= proof.order.validFrom &&
                    (proof.order.validUntil?.let { evidence.identity.recordedAt < it } != false), LocalStockFailure.STORAGE_INCONSISTENT)
                try { derivePoReceipt(request, proof) }
                catch (_: LocalStockRejected) { throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT) }
            }
            else -> inconsistentStock()
        }
    }
}

private fun purchasingReceiptRequest(evidence: RetainedCommandEvidence, scope: BranchScope): LocalGoodsReceiptRequest {
    localStockCheck(evidence.scope == scope && evidence.command in setOf(LocalStockStoreProfile.RECEIVE,
        LocalStockStoreProfile.RECEIVE_SERIAL, LocalStockStoreProfile.OPENING, LocalStockStoreProfile.OPENING_SERIAL,
        LocalStockStoreProfile.RECEIVE_PO), LocalStockFailure.STORAGE_INCONSISTENT)
    return receiptRequestForProducer(evidence)
}

/** Per-position snapshot captured during a Master read cut for reorder planning (#21). */
public data class LocalStockPlanningPositionSnapshotV1(
    public val custody: StockCustody,
    public val safety: StockSafety,
    public val onHand: Quantity,
    public val reserved: Quantity,
    public val expiresAtEpochMillis: Long?,
    public val legacyMalformedReplacement: Boolean = false,
) {
    public fun sellableAt(observedAtEpochMillis: Long): Quantity {
        if (legacyMalformedReplacement) return Quantity(onHand.unitId, 0L, onHand.scale)
        val expired = expiresAtEpochMillis != null && observedAtEpochMillis >= expiresAtEpochMillis
        val sellable = custody == StockCustody.RELEASED && safety == StockSafety.CLEAR && !expired
        return if (sellable && reserved < onHand) onHand - reserved else Quantity(onHand.unitId, 0L, onHand.scale)
    }
}

/**
 * Current relational stock position snapshot for one (SKU, warehouse) pair in company-owned custody.
 * Read-only planning helper; never grants stock mutation authority or folds quarantined/expected units into sellable stock.
 */
public suspend fun LocalStockRepository.planningPositions(
    view: CommandReadView,
    skuId: DomainId,
    warehouseId: DomainId,
    unitId: DomainId,
    scale: Int,
): List<LocalStockPlanningPositionSnapshotV1> {
    val read = observeRelational(view)
    val item = read.record(LocalStockRelationalProfileV2.itemKey(skuId))?.body as? StockRelationalBody.Item ?: return emptyList()
    localStockCheck(item.unitId == unitId && item.scale == scale, LocalStockFailure.STORAGE_INCONSISTENT)
    val positionIds = mutableListOf<DomainId>()
    read.query(StockQueryV2.SkuPositions(skuId)) { index ->
        localStockCheck((index as? StockIndexRecordV2.Position)?.skuId == skuId, LocalStockFailure.STORAGE_INCONSISTENT)
        positionIds += index.identity.key.id
    }
    val authority = optionalReceivingAuthority()
    val skuPolicy = if (positionIds.isNotEmpty()) authority?.skuTrackingPolicy(view, skuId) else null
    val out = ArrayList<LocalStockPlanningPositionSnapshotV1>(positionIds.size)
    for (posId in positionIds) {
        val row = read.record(AggregateKey(StockRelationalKindsV2.POSITION, posId)) ?: inconsistentStock()
        val position = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
        if (position.key.pool.warehouseId != warehouseId || position.key.pool.ownership != StockOwnership.CompanyOwned) continue
        localStockCheck(position.onHand.unitId == unitId && position.onHand.scale == scale, LocalStockFailure.STORAGE_INCONSISTENT)
        val legacyMalformedReplacement = if (skuPolicy != null) {
            val lotValid = skuPolicy.tracking != com.ukkera.pos.catalog.StockTracking.LOT || position.key.lotId != null
            val expiryValid = !skuPolicy.requiresExpiry || position.expiresAtEpochMillis != null
            if (lotValid && expiryValid) {
                false
            } else {
                localStockCheck(
                    isLegacyPre548MalformedSupplierReturnPosition(read, row, position),
                    LocalStockFailure.STORAGE_INCONSISTENT,
                )
                true
            }
        } else {
            if (authority != null &&
                (position.key.lotId == null || position.expiresAtEpochMillis == null) &&
                isLegacyPre548MalformedSupplierReturnPosition(read, row, position)
            ) {
                inconsistentStock()
            }
            false
        }
        var reserved = Quantity(unitId, 0L, scale)
        read.positionMembers(position.key) { reservation, allocation ->
            if (reservation.retainsStockClaim) {
                reserved += allocation.allocation.quantity
            }
        }
        out += LocalStockPlanningPositionSnapshotV1(
            custody = position.key.custody,
            safety = position.safety,
            onHand = position.onHand,
            reserved = reserved,
            expiresAtEpochMillis = position.expiresAtEpochMillis,
            legacyMalformedReplacement = legacyMalformedReplacement,
        )
    }
    return out
}

/**
 * Historical BEFORE-cut relational stock position snapshot for one (SKU, warehouse) pair in
 * company-owned custody. Used by Master history replay to deterministically verify reorder
 * planning basis snapshots without reading mutable current state.
 */
public suspend fun LocalStockRepository.planningPositions(
    command: RuntimeHistoricalCommand,
    skuId: DomainId,
    warehouseId: DomainId,
    unitId: DomainId,
    scale: Int,
    lotTracked: Boolean = false,
    requiresExpiry: Boolean = false,
): List<LocalStockPlanningPositionSnapshotV1> {
    val itemRow = command.aggregateSource(LocalStockRelationalProfileV2.itemKey(skuId))?.row ?: return emptyList()
    val item = LocalStockRelationalCodecV2.decode(command.scope, itemRow).body as? StockRelationalBody.Item
        ?: inconsistentStock()
    localStockCheck(item.unitId == unitId && item.scale == scale, LocalStockFailure.STORAGE_INCONSISTENT)
    val positions = mutableMapOf<com.ukkera.pos.inventory.StockPositionKey, Pair<com.ukkera.pos.inventory.StockPosition, Boolean>>()
    command.forEachSourcedAggregate(StockRelationalKindsV2.POSITION) { row ->
        val decoded = LocalStockRelationalCodecV2.decode(command.scope, row)
        val pos = (decoded.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
        if (pos.key.pool.skuId == skuId && pos.key.pool.warehouseId == warehouseId &&
            pos.key.pool.ownership == StockOwnership.CompanyOwned
        ) {
            localStockCheck(pos.onHand.unitId == unitId && pos.onHand.scale == scale, LocalStockFailure.STORAGE_INCONSISTENT)
            val lotValid = !lotTracked || pos.key.lotId != null
            val expiryValid = !requiresExpiry || pos.expiresAtEpochMillis != null
            val legacyMalformed = if (lotValid && expiryValid) {
                false
            } else {
                val source = command.aggregateSource(row.key) ?: inconsistentStock()
                localStockCheck(
                    isLegacyPre548MalformedSupplierReturnPosition(source, decoded, pos),
                    LocalStockFailure.STORAGE_INCONSISTENT,
                )
                true
            }
            positions[pos.key] = pos to legacyMalformed
        }
    }
    if (positions.isEmpty()) return emptyList()
    val reservingIds = HashSet<DomainId>()
    command.forEachSourcedAggregate(StockRelationalKindsV2.RESERVATION) { row ->
        val decoded = LocalStockRelationalCodecV2.decode(command.scope, row)
        val header = (decoded.body as? StockRelationalBody.Reservation)?.value ?: inconsistentStock()
        if (header.retainsStockClaim) reservingIds += header.id
    }
    val reservedByPosition = HashMap<com.ukkera.pos.inventory.StockPositionKey, Quantity>()
    if (reservingIds.isNotEmpty()) {
        command.forEachSourcedAggregate(StockRelationalKindsV2.ALLOCATION) { row ->
            val decoded = LocalStockRelationalCodecV2.decode(command.scope, row)
            val alloc = (decoded.body as? StockRelationalBody.Allocation)?.value ?: inconsistentStock()
            if (alloc.reservationId in reservingIds && alloc.allocation.position in positions) {
                val current = reservedByPosition[alloc.allocation.position] ?: Quantity(unitId, 0L, scale)
                reservedByPosition[alloc.allocation.position] = current + alloc.allocation.quantity
            }
        }
    }
    return positions.values.map { (pos, legacyMalformed) ->
        LocalStockPlanningPositionSnapshotV1(
            custody = pos.key.custody,
            safety = pos.safety,
            onHand = pos.onHand,
            reserved = reservedByPosition[pos.key] ?: Quantity(unitId, 0L, scale),
            expiresAtEpochMillis = pos.expiresAtEpochMillis,
            legacyMalformedReplacement = legacyMalformed,
        )
    }
}

/** Verified line snapshot from a persisted OPENING receipt document (#141/#18). */
public data class LocalStockOpeningReceiptLineSnapshotV1(
    public val lineId: DomainId,
    public val sourceId: DomainId,
    public val allocationId: DomainId,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val baseQuantity: Quantity,
    public val originalValue: Money?,
    public val lotId: DomainId?,
    public val expiresAt: UtcInstant?,
    public val serialId: DomainId?,
    public val serialCode: String?,
    public val disposition: LocalReceiptDisposition,
)

/** Verified OPENING receipt document snapshot used to confirm resumable bulk opening chunks (#141/#18). */
public data class LocalStockOpeningReceiptSnapshotV1(
    public val receiptId: DomainId,
    public val basisId: DomainId,
    public val basisRevision: Revision,
    public val basisKind: LocalStockBasisKind,
    public val producerOperationId: OperationId,
    public val receivedAt: UtcInstant,
    public val lines: List<LocalStockOpeningReceiptLineSnapshotV1>,
)

public suspend fun LocalStockRepository.isStockActivated(view: CommandReadView): Boolean {
    val row = view.aggregate(LocalStockRelationalProfileV2.activationKey(view.scope.branchId)) ?: return false
    val decoded = LocalStockRelationalCodecV2.decode(view.scope, row)
    return decoded.body is StockRelationalBody.Activation && stockActivationShape(decoded.body)
}

public suspend fun LocalStockRepository.isStockActivated(command: RuntimeHistoricalCommand): Boolean {
    val row = command.aggregateSource(LocalStockRelationalProfileV2.activationKey(command.scope.branchId))?.row ?: return false
    val decoded = LocalStockRelationalCodecV2.decode(command.scope, row)
    return decoded.body is StockRelationalBody.Activation && stockActivationShape(decoded.body)
}

public suspend fun LocalStockRepository.hasStockItem(view: CommandReadView, skuId: DomainId): Boolean {
    val row = view.aggregate(LocalStockRelationalProfileV2.itemKey(skuId))
    val claim = view.claim(LocalStockStoreProfile.itemClaim(skuId))
    localStockCheck((row == null) == (claim == null), LocalStockFailure.STORAGE_INCONSISTENT)
    return row != null
}

public suspend fun LocalStockRepository.hasStockItem(command: RuntimeHistoricalCommand, skuId: DomainId): Boolean {
    val row = command.aggregateSource(LocalStockRelationalProfileV2.itemKey(skuId))?.row
    val claim = command.claim(LocalStockStoreProfile.itemClaim(skuId))
    localStockCheck((row == null) == (claim == null), LocalStockFailure.STORAGE_INCONSISTENT)
    return row != null
}

/** Checks every V1 and V2 unpriced-arrival source, line, serial, and lot identity enforced by
 * `requireReceiptArrivalAbsence` so bulk-opening planning refuses conflicts before claiming a basis. */
public suspend fun LocalStockRepository.hasUnpricedArrivalConflict(
    view: CommandReadView,
    sourceId: DomainId,
    lineId: DomainId?,
    skuId: DomainId,
    lotId: DomainId?,
    serialId: DomainId?,
    serialCode: String?,
): Boolean = hasUnpricedArrivalConflictInternal(
    readAggregate = { view.aggregate(it) },
    readClaim = { view.claim(it) },
    sourceId = sourceId,
    lineId = lineId,
    skuId = skuId,
    lotId = lotId,
    serialId = serialId,
    serialCode = serialCode,
)

public suspend fun LocalStockRepository.hasUnpricedArrivalConflict(
    command: RuntimeHistoricalCommand,
    sourceId: DomainId,
    lineId: DomainId?,
    skuId: DomainId,
    lotId: DomainId?,
    serialId: DomainId?,
    serialCode: String?,
): Boolean = hasUnpricedArrivalConflictInternal(
    readAggregate = { command.aggregateSource(it)?.row },
    readClaim = { command.claim(it) },
    sourceId = sourceId,
    lineId = lineId,
    skuId = skuId,
    lotId = lotId,
    serialId = serialId,
    serialCode = serialCode,
)

private suspend fun hasUnpricedArrivalConflictInternal(
    readAggregate: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
    sourceId: DomainId,
    lineId: DomainId?,
    skuId: DomainId,
    lotId: DomainId?,
    serialId: DomainId?,
    serialCode: String?,
): Boolean {
    if (readAggregate(arrivalKey(LocalUnpricedArrivalProfileV1.SOURCE_IDENTITY, sourceId)) != null ||
        readClaim(arrivalSourceClaim(sourceId)) != null ||
        readAggregate(arrivalKeyV2(LocalUnpricedArrivalProfileV2.SOURCE_IDENTITY, sourceId)) != null ||
        readClaim(arrivalSourceClaimV2(sourceId)) != null
    ) return true
    if (lineId != null && readClaim(arrivalLineClaim(lineId)) != null) return true
    if (serialId != null && (
            readAggregate(arrivalSerialIdKey(serialId)) != null ||
                readClaim(arrivalSerialIdClaim(serialId)) != null ||
                readAggregate(arrivalSerialIdKeyV2(serialId)) != null ||
                readClaim(arrivalSerialIdClaimV2(serialId)) != null
            )
    ) return true
    if (serialCode != null &&
        serialCode.isNotEmpty() &&
        serialCode.length <= 128 &&
        serialCode.encodeToByteArray(throwOnInvalidSequence = true).size <= 256 &&
        serialCode == serialCode.trim() &&
        serialCode.none { it.code < 32 || it.code == 127 }
    ) {
        if (readAggregate(arrivalSerialCodeKey(serialCode)) != null ||
            readClaim(arrivalSerialCodeClaim(serialCode)) != null ||
            readAggregate(arrivalSerialCodeKeyV2(serialCode)) != null ||
            readClaim(arrivalSerialCodeClaimV2(serialCode)) != null
        ) return true
    }
    if (lotId != null) {
        val v1Lot = arrivalLotKey(skuId, lotId)
        val v2Lot = arrivalLotKeyV2(skuId, lotId)
        if (readAggregate(v1Lot) != null ||
            readClaim(arrivalLotClaim(v1Lot)) != null ||
            readAggregate(v2Lot) != null ||
            readClaim(arrivalLotClaimV2(v2Lot)) != null
        ) return true
    }
    return false
}

public suspend fun LocalStockRepository.openingReceiptSnapshot(
    view: CommandReadView,
    receiptId: DomainId,
): LocalStockOpeningReceiptSnapshotV1? =
    openingReceiptSnapshot(CurrentPurchasingStockObservation(this, view), receiptId)

public suspend fun LocalStockRepository.openingReceiptSnapshot(
    command: RuntimeHistoricalCommand,
    receiptId: DomainId,
): LocalStockOpeningReceiptSnapshotV1? =
    openingReceiptSnapshot(HistoricalPurchasingStockObservation(command), receiptId)

private suspend fun openingReceiptSnapshot(
    observation: PurchasingStockObservation,
    receiptId: DomainId,
): LocalStockOpeningReceiptSnapshotV1? {
    val record = observation.document(AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, receiptId), StockReceiptWire.serializer())
        ?: return null
    val header = record.value
    localStockCheck(header.receiptId == receiptId, LocalStockFailure.STORAGE_INCONSISTENT)
    val lines = header.lines.map { line ->
        val input = line.request.restore()
        localStockCheck(observation.claim(LocalStockStoreProfile.receiptLineClaim(input.sourceId)) == receiptId, LocalStockFailure.STORAGE_INCONSISTENT)
        LocalStockOpeningReceiptLineSnapshotV1(
            lineId = input.lineId,
            sourceId = input.sourceId,
            allocationId = input.allocationId,
            skuId = input.skuId,
            warehouseId = input.warehouseId,
            baseQuantity = line.baseQuantity,
            originalValue = input.originalValue,
            lotId = input.lotId,
            expiresAt = input.expiresAt,
            serialId = input.serialId,
            serialCode = input.serialCode,
            disposition = input.disposition,
        )
    }
    return LocalStockOpeningReceiptSnapshotV1(
        receiptId = header.receiptId,
        basisId = header.basisId,
        basisRevision = header.basisRevision,
        basisKind = LocalStockBasisKind.valueOf(header.basisKind),
        producerOperationId = record.envelope.producer.operationId,
        receivedAt = header.receivedAt,
        lines = lines,
    )
}
