package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.StoredPricingSnapshotCodec
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.Serializable

internal fun foodIssueReference(context: CommandContext, issue: LocalStockIssueHeader): FoodStockIssueReferenceV2 {
    check(issue.revision == Revision(1) && issue.purpose == ValueIssuePurpose.DIRECT_RECIPE && issue.startedStationIds.isEmpty() &&
        issue.disposition == KitchenDisposition.ACTIVE)
    return FoodStockIssueReferenceV2(issue.id, issue.reservationId, context.operationId, context.originalActorId, context.semanticDigest,
        issue.binding.orderId, issue.binding.quoteRevision, issue.binding.collectionId, issue.binding.originalActorId,
        issue.binding.exposure.name, issue.allocationCount, issue.originalValue, checkNotNull(issue.recipeSnapshotId), issue.requiredStationIds)
}
internal fun requireFoodIssueReference(reference: FoodStockIssueReferenceV2, portion: FoodBodyV1.Portion) {
    check(reference.issueId == portion.preparation.issueId && reference.reservationId == portion.preparation.reservationId &&
        reference.issueId == foodIssueId(portion.selection.portionId) && reference.reservationId == foodReservationId(portion.selection.portionId) &&
        reference.lockedQuoteRevision.value >= 1 && reference.allocationCount > 0 &&
        reference.originalValue.currency == Currency.EGP && reference.originalValue.minor >= 0 &&
        reference.recipeSnapshotId == portion.recipe.snapshotId && reference.requiredStationIds == portion.recipe.routes.map { it.stationId } &&
        portion.preparation.tasks.map { it.stationId } == reference.requiredStationIds &&
        (if (portion.financialCollectionId == null) reference.exposure == CollectionExposure.UNCOLLECTED.name &&
            reference.collectionId == foodStockContextId(reference.orderId)
        else reference.exposure == CollectionExposure.UNKNOWN.name && reference.collectionId == portion.financialCollectionId &&
            reference.orderId == portion.orderId))
}
internal fun requireFoodCurrentIssueHeader(portion: FoodBodyV1.Portion, issue: LocalStockIssueHeader) {
    val source = checkNotNull(portion.normalizedIssue) { "food.stock.legacy_issue_migration_required" }
    requireFoodIssueReference(source, portion)
    val disposition = when (portion.preparation.status) {
        FoodPreparationStatus.CANCELLED_BEFORE_START -> KitchenDisposition.CANCELLED_BEFORE_START
        FoodPreparationStatus.WASTE_AFTER_START -> KitchenDisposition.WASTE_AFTER_START
        else -> KitchenDisposition.ACTIVE
    }
    check(issue.id == source.issueId && issue.reservationId == source.reservationId && issue.binding == source.binding() &&
        issue.purpose == ValueIssuePurpose.DIRECT_RECIPE && issue.revision == portion.preparation.issueRevision &&
        issue.allocationCount == source.allocationCount && issue.originalValue == source.originalValue &&
        issue.recipeSnapshotId == source.recipeSnapshotId && issue.requiredStationIds == source.requiredStationIds && issue.disposition == disposition &&
        issue.startedStationIds.toSet() == portion.preparation.tasks.filter { it.startedAt != null }.map { it.stationId }.toSet())
}
internal suspend fun requireFoodFirstIssue(portion: FoodBodyV1.Portion, first: LocalStockIssueOriginal) {
    val source = checkNotNull(portion.normalizedIssue)
    val header = first.header
    check(first.storageGeneration == Revision(1) && first.original.identity.producer == StreamedProducerIdentityV2(source.operationId,
        StockStreamingCommandsV2.FOOD, source.actorId, source.semanticDigest) && first.original.identity.recordedAt == portion.preparation.sentAt &&
        header.id == source.issueId && header.reservationId == source.reservationId && header.binding == source.binding() &&
        header.revision == Revision(1) && header.purpose == ValueIssuePurpose.DIRECT_RECIPE && header.allocationCount == source.allocationCount && header.originalValue == source.originalValue &&
        header.recipeSnapshotId == source.recipeSnapshotId && header.requiredStationIds == source.requiredStationIds &&
        header.startedStationIds.isEmpty() && header.disposition == KitchenDisposition.ACTIVE)
    // The handle came from the owner after exact literal hash/generation and first-slice source
    // crosswalk, not from this scalar DTO. Food's complete original producer is still required.
}

/** Finite recipe totals, but every physical allocation is consumed through EOF. */
internal suspend fun requireFoodReservationMembers(portion: FoodBodyV1.Portion, header: InventoryReservationHeader,
    each: suspend (suspend (InventoryAllocationRecord) -> Unit) -> Unit) {
    val expectedOrderId = portion.normalizedIssue?.orderId ?: portion.orderId
    check(header.id == foodReservationId(portion.selection.portionId) && header.binding.orderId == expectedOrderId)
    val ingredients = portion.recipe.ingredients.associateBy { foodIngredientLine(portion.selection.portionId, it.componentId) }
    val totals = ingredients.mapValues { Quantity(it.value.requiredBaseQuantity.unitId, 0, it.value.requiredBaseQuantity.scale) }.toMutableMap()
    var count = 0L
    each { member ->
        val a = member.allocation; val ingredient = ingredients[a.lineId] ?: error("food.stock.unrequested_ingredient")
        check(member.reservationId == header.id && a.position.pool.skuId == ingredient.skuId &&
            a.position.pool.warehouseId == portion.recipe.warehouseId && a.position.pool.ownership == StockOwnership.CompanyOwned &&
            a.position.custody == StockCustody.RELEASED && a.position.serialId == null && a.quantity.scaled > 0)
        totals[a.lineId] = totals.getValue(a.lineId) + a.quantity
        check(count < Long.MAX_VALUE); count++
    }
    check(count == header.allocationCount && ingredients.all { (id, ingredient) -> totals.getValue(id) == ingredient.requiredBaseQuantity })
}
internal suspend fun requireFoodIssueMembers(portion: FoodBodyV1.Portion, header: LocalStockIssueHeader,
    each: suspend (suspend (InventoryIssueSlice) -> Unit) -> Unit) {
    val ingredients = portion.recipe.ingredients.associateBy { foodIngredientLine(portion.selection.portionId, it.componentId) }
    val totals = ingredients.mapValues { Quantity(it.value.requiredBaseQuantity.unitId, 0, it.value.requiredBaseQuantity.scale) }.toMutableMap()
    var count = 0L; var value = Money(Currency.EGP, 0)
    each { member ->
        val a = member.allocation; val ingredient = ingredients[a.lineId] ?: error("food.stock.unrequested_issue_ingredient")
        check(member.issueId == header.id && a.position.pool.skuId == ingredient.skuId && a.position.pool.warehouseId == portion.recipe.warehouseId &&
            a.position.pool.ownership == StockOwnership.CompanyOwned && a.position.custody == StockCustody.RELEASED && a.position.serialId == null &&
            a.quantity.scaled > 0 && member.originalValue.currency == Currency.EGP && member.originalValue.minor >= 0 &&
            (if (header.disposition == KitchenDisposition.CANCELLED_BEFORE_START) member.restoredQuantity == a.quantity
            else member.restoredQuantity.scaled == 0L))
        totals[a.lineId] = totals.getValue(a.lineId) + a.quantity; value += member.originalValue
        check(count < Long.MAX_VALUE); count++
    }
    check(count == header.allocationCount && value == header.originalValue && ingredients.all { (id, ingredient) -> totals.getValue(id) == ingredient.requiredBaseQuantity })
}

@Serializable internal data class FoodStockLeafV2(val byteCount: Int, val digest: PayloadDigest, val chunks: List<DomainId>)
@Serializable internal data class FoodStockDocumentV2(val scope: BranchScope, val kind: String, val id: DomainId,
    val revision: Revision, val operationId: OperationId, val batchIds: List<DomainId>, val document: FoodStockLeafV2,
    val sources: List<FoodStockLeafV2>)
internal const val FOOD_STOCK_CHUNK_V2: Int = 65_536
internal fun foodStockChunkId(operation: OperationId, kind: String, id: DomainId, leaf: Int, chunk: Int): DomainId =
    foodId("financial-stock-chunk-v2", "${operation.value}/$kind/${id.value}/$leaf/$chunk")
internal fun foodStockDocument(bytes: StoredBytes): FoodStockDocumentV2 = localSalesDecode(bytes, FoodStockDocumentV2.serializer(), 32_768).also { root ->
    check(root.revision.value >= 1 && root.kind in setOf(LocalFoodFinancialProfileV1.COLLECTION, LocalFoodFinancialProfileV1.SALE,
        LocalFoodFinancialProfileV1.ENTITLEMENT, LocalFoodFinancialProfileV1.REFUND) && root.batchIds.size in 1..32 &&
        root.batchIds.distinct().size == root.batchIds.size && root.sources.size in 1..FoodFinancialFramesV2.MAX_SOURCES)
    val leaves = listOf(root.document) + root.sources
    check(leaves.sumOf { it.byteCount.toLong() } <= FoodFinancialFramesV2.MAX_LOGICAL_BYTES)
    for ((leafIndex, leaf) in leaves.withIndex()) check(leaf.byteCount in 1..FoodFinancialFramesV2.MAX_LOGICAL_BYTES &&
        leaf.chunks.size == (leaf.byteCount + FOOD_STOCK_CHUNK_V2 - 1) / FOOD_STOCK_CHUNK_V2 &&
        leaf.chunks == leaf.chunks.indices.map { foodStockChunkId(root.operationId, root.kind, root.id, leafIndex, it) })
}
private fun foodStockFrameBody(kind: String, encoded: FoodFinancialEncodedFrameV2): FoodFinancialBodyV1 = when (kind) {
    LocalFoodFinancialProfileV1.COLLECTION -> FoodFinancialBodyV1.Collection(encoded)
    LocalFoodFinancialProfileV1.SALE -> FoodFinancialBodyV1.Sale(encoded)
    LocalFoodFinancialProfileV1.ENTITLEMENT -> FoodFinancialBodyV1.Entitlement(encoded)
    LocalFoodFinancialProfileV1.REFUND -> FoodFinancialBodyV1.Refund(encoded)
    else -> error("food.stock.document_kind")
}
private suspend fun foodStockLiteralWrite(original: RetainedStreamedCommand, key: AggregateKey,
    sources: LocalCommerceOriginalSources? = null): RetainedAggregateWrite {
    var found: RetainedAggregateWrite? = null
    val visit: suspend (suspend (RetainedCommandFrameV2) -> Unit) -> Unit =
        if (sources != null) { consume -> sources.frames(consume) } else { consume -> original.frames(consume) }
    visit { frame -> if (frame is RetainedCommandFrameV2.Write && frame.value.key == key) {
        check(found == null); found = frame.value
    } }
    return found ?: error("food.stock.original_leaf_missing")
}
internal suspend fun foodStockReadDocument(original: RetainedStreamedCommand, bytes: StoredBytes,
    stock: LocalStockRelationalInspection? = null,
    accountChunk: (suspend (AggregateKey, StoredBytes) -> Unit)? = null): FoodFinancialEnvelopeV1 {
    val root = foodStockDocument(bytes)
    check(root.scope == original.identity.scope && root.operationId == original.identity.producer.operationId &&
        original.identity.producer.command == StockStreamingCommandsV2.FOOD)
    val sources = LocalCommerceOriginalSources(original, stock)
    suspend fun leaf(value: FoodStockLeafV2): String {
        val bytes = ByteArray(value.byteCount); var offset = 0
        for (id in value.chunks) {
            val key = AggregateKey(LocalFoodFinancialProfileV1.FRAME, id)
            val write = foodStockLiteralWrite(original, key, sources)
            val chunk = write.payload.copyBytes()
            check(write.storageGeneration == Revision(1) && write.schema == foodStockSchema(key.kind) &&
                sha256(chunk) == write.payloadDigest && chunk.size == minOf(FOOD_STOCK_CHUNK_V2, bytes.size - offset))
            chunk.copyInto(bytes, offset); offset += chunk.size
            accountChunk?.invoke(key, write.payload)
        }
        check(offset == value.byteCount && sha256(bytes) == value.digest)
        return bytes.decodeToString(throwOnInvalidSequence = true)
    }
    val encoded = FoodFinancialEncodedFrameV2(leaf(root.document), root.sources.map { leaf(it) })
    val batches = root.batchIds.map { id ->
        val row = checkNotNull(sources.aggregateOriginal(AggregateKey(LocalFoodProfileV1.PRICE_BATCH, id)))
        check(row.schema in setOf(LocalFoodProfileV1.schema(row.key.kind), foodStockSchema(row.key.kind)))
        val value = foodEnvelope(row.payload)
        check(value.id == id && value.scope == root.scope && value.revision == row.generation)
        FoodPriceBatch(id, row.digest, StoredPricingSnapshotCodec.decode((value.body as FoodBodyV1.PriceBatch).quote))
    }
    return FoodFinancialEnvelopeV1(root.scope, root.kind, root.id, root.revision, root.operationId,
        foodStockFrameBody(root.kind, encoded), true, batches).also(::requireFoodFinancialEnvelope)
}

/** Decode the SAME persisted financial root from the core-selected native CURRENT rows.
 * Its original has already passed the whole FOOD/stock/quote/BEFORE-AFTER/resource joins.
 * Streamed originals are inert here: no frames(), CommandReadView or producer replay is
 * reopened. Every requested immutable chunk is a current native row of that exact original;
 * original price batches remain their actual immutable native generation1 documents. */
internal suspend fun foodStockReadCurrentDocument(state: RuntimeHistoricalFoodCurrentState,
    source: RuntimeHistoricalAggregateSource): FoodFinancialEnvelopeV1 {
    val rows = state.sources().associateBy { it.row.key }
    check(rows[source.row.key] === source)
    val original = (source.original as? RetainedOriginalV2.Streamed)?.evidence
        ?: error("food.current_history.financial_original_profile")
    val root = foodStockDocument(source.row.payload)
    check(source.row.schema == foodStockSchema(root.kind) && root.scope == state.scope &&
        root.kind == source.row.key.kind && root.id == source.row.key.id && root.revision == source.row.revision &&
        root.operationId == original.identity.producer.operationId && original.identity.scope == state.scope &&
        original.identity.producer.command == StockStreamingCommandsV2.FOOD)
    fun leaf(value: FoodStockLeafV2): String {
        val bytes = ByteArray(value.byteCount); var offset = 0
        for (id in value.chunks) {
            val key = AggregateKey(LocalFoodFinancialProfileV1.FRAME, id)
            val chunkSource = rows[key] ?: error("food.current_history.financial_chunk_missing")
            val row = chunkSource.row
            val chunk = row.payload.copyBytes()
            check(chunkSource.original === source.original && row.revision == Revision(1) &&
                row.schema == foodStockSchema(key.kind) && sha256(chunk) == row.digest &&
                chunk.size == minOf(FOOD_STOCK_CHUNK_V2, bytes.size - offset))
            chunk.copyInto(bytes, offset); offset += chunk.size
        }
        check(offset == value.byteCount && sha256(bytes) == value.digest)
        return bytes.decodeToString(throwOnInvalidSequence = true)
    }
    val encoded = FoodFinancialEncodedFrameV2(leaf(root.document), root.sources.map(::leaf))
    val batches = root.batchIds.map { id ->
        val row = rows[AggregateKey(LocalFoodProfileV1.PRICE_BATCH, id)]?.row
            ?: error("food.current_history.financial_price_missing")
        check(row.revision.value >= 1 && row.schema == foodStockSchema(row.key.kind))
        val value = foodEnvelope(row.payload)
        check(value.scope == root.scope && value.id == id && value.revision == row.revision)
        FoodPriceBatch(id, row.digest, StoredPricingSnapshotCodec.decode((value.body as FoodBodyV1.PriceBatch).quote))
    }
    return FoodFinancialEnvelopeV1(root.scope, root.kind, root.id, root.revision, root.operationId,
        foodStockFrameBody(root.kind, encoded), true, batches).also(::requireFoodFinancialEnvelope)
}

internal suspend fun foodStockObserveFinancial(view: CommandReadView, row: StoredAggregate): FoodFinancialEnvelopeV1 {
    // Simple indexes/claims keep their old body; the explicit storage schema determines dispatch.
    if (row.key.kind !in setOf(LocalFoodFinancialProfileV1.COLLECTION, LocalFoodFinancialProfileV1.SALE,
            LocalFoodFinancialProfileV1.ENTITLEMENT, LocalFoodFinancialProfileV1.REFUND)) return foodFinancialEnvelope(row.payload)
    val root = foodStockDocument(row.payload)
    val original = (view.requireStockRelational().originals.read(root.operationId) as? RetainedOriginalV2.Streamed)?.evidence
        ?: error("food.stock.financial_original_missing")
    requireCommerceWrite(original, row)
    return foodStockReadDocument(original, row.payload)
}

/** Exact literal cross-profile witness, not a substitute for the retained original's whole proof. */
internal fun requireFoodStockFinancialLiteral(bytes: StoredBytes, value: FoodFinancialEnvelopeV1) {
    val root = foodStockDocument(bytes)
    check(value.framed && root.scope == value.scope && root.kind == value.kind && root.id == value.id &&
        root.revision == value.revision && root.operationId == value.operationId &&
        root.batchIds == value.originalBatches.map { it.id })
    val encoded = when (val body = value.body) {
        is FoodFinancialBodyV1.Collection -> FoodFinancialEncodedFrameV2(body.snapshot, body.sources)
        is FoodFinancialBodyV1.Sale -> FoodFinancialEncodedFrameV2(body.snapshot, body.sources)
        is FoodFinancialBodyV1.Entitlement -> FoodFinancialEncodedFrameV2(body.snapshot, body.sources)
        is FoodFinancialBodyV1.Refund -> FoodFinancialEncodedFrameV2(body.snapshot, body.sources)
        else -> error("food.handoff.normalized_financial_kind")
    }
    val literals = listOf(encoded.document) + encoded.sources
    val leaves = listOf(root.document) + root.sources
    check(literals.size == leaves.size)
    for ((literal, leaf) in literals.zip(leaves)) {
        val text = literal.encodeToByteArray(throwOnInvalidSequence = true)
        check(text.size == leaf.byteCount && sha256(text) == leaf.digest)
    }
}

internal fun foodSourceClaim(key: AggregateKey): ClaimKey = if (key.kind in LocalFoodProfileV1.kinds ||
    key.kind == FoodQuotationStorageV1.RECIPE_QUOTATION)
    LocalFoodProfileV1.claim(key.kind, key.id) else LocalFoodFinancialProfileV1.source(key.kind, key.id)

/** Complete commercial membership, using the saved economics of both routed and quoted work. */
internal fun requireFoodQuotedOrderCommercial(order: FoodEnvelopeV1, portions: List<FoodEnvelopeV1>,
    batches: List<FoodEnvelopeV1>) {
    val body = order.body as FoodBodyV1.Order
    check(portions.map { it.id } == body.portionIds && batches.map { it.id } == body.batchIds)
    var total = Money(Currency.EGP, 0)
    for (batch in batches) {
        val price = batch.body as? FoodBodyV1.PriceBatch ?: error("food.quotation.price_batch_required")
        check(batch.scope == order.scope && batch.revision.value >= 1 && price.orderId == order.id)
        val quote = StoredPricingSnapshotCodec.decode(price.quote)
        val members = portions.filter { row -> when (val portion = row.body) {
            is FoodBodyV1.Portion -> portion.priceBatchId == batch.id
            is FoodBodyV1.QuotedPortion -> portion.priceBatchId == batch.id
            else -> error("food.quotation.portion_required")
        } }
        check(members.isNotEmpty() && quote.snapshotId == batch.id && quote.revision == Revision(0) &&
            quote.lines.map { it.portionId } == members.map { it.id } &&
            price.sources.map { it.portionId } == members.map { it.id })
        for ((index, member) in members.withIndex()) {
            val selection = when (val portion = member.body) {
                is FoodBodyV1.Portion -> { check(portion.orderId == order.id); portion.selection }
                is FoodBodyV1.QuotedPortion -> { check(portion.orderId == order.id); portion.selection }
                else -> error("food.quotation.portion_required")
            }
            check(member.scope == order.scope && quote.lines[index].quantity == selection.quantity &&
                quote.lines[index].lineId == selection.commercialLineId &&
                price.sources[index].lineId == selection.commercialLineId && price.sources[index].scope == order.scope)
        }
        total += quote.payable
    }
    check(total == body.originalQuotedTotal)
}

internal fun requireSameFoodQuotationBatch(expected: LocalFoodRecipeQuotationBatchV1,
    actual: LocalFoodRecipeQuotationBatchV1) {
    check(StoredPricingSnapshotCodec.encode(expected.quote) == StoredPricingSnapshotCodec.encode(actual.quote) &&
        expected.priceSources == actual.priceSources && expected.quotations.size == actual.quotations.size)
    for ((before, after) in expected.quotations.zip(actual.quotations)) check(
        localSalesEncode(before, LocalFoodRecipeQuotationV1.serializer(), FoodQuotationStorageV1.MAX_BYTES) ==
            localSalesEncode(after, LocalFoodRecipeQuotationV1.serializer(), FoodQuotationStorageV1.MAX_BYTES))
}

internal fun foodActorResource(id: DomainId): RecoveryResourceKey = RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, id)
internal fun foodSendResources(portions: List<FoodEnvelopeV1>): Set<RecoveryResourceKey> = portions.flatMap { row ->
    val p = row.body as FoodBodyV1.Portion
    listOf(RecoveryResourceKey(RecoveryResourceKind.STOCK, foodIssueId(row.id)), RecoveryResourceKey(RecoveryResourceKind.STOCK, foodReservationId(row.id))) +
        p.preparation.tasks.flatMap { listOf(orderResource(it.stationId), orderResource(it.taskId)) }
}.toSet()
internal fun foodClaimResources(request: LocalFoodFinancialRequestV1.RecordQualityClaim, actor: DomainId): Set<RecoveryResourceKey> =
    setOf(entitlementResource(request.claimId), entitlementResource(foodClaimIndexId(FoodClaimIndexTargetV1.OWNER, actor)), orderResource(actor)) +
        listOfNotNull(request.facts.assertedOrderId?.let { entitlementResource(foodClaimIndexId(FoodClaimIndexTargetV1.ORDER, it)) },
            request.facts.assertedOrderId?.let(::orderResource), request.facts.assertedSaleId?.let(::entitlementResource),
            request.facts.assertedPortionId?.let(::orderResource), request.facts.evidence.evidenceId.let(::orderResource))
