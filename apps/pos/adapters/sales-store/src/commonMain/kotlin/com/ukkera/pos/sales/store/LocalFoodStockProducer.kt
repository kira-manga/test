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

/**
 * Required whole commerce half of the normalized stock producer. The stock owner first proves
 * every physical row/value/source transition; this verifier binds that complete posting to the
 * literal food request, immutable quote/recipe, EVERY portion, original money and all companion
 * effects/claims/jobs/results/resources. No stock-only Boolean or fabricated historical grant.
 */
public class LocalFoodStockProducer(private val recipes: TransactionFoodStockSource) : LocalStockRelationalCompositeVerifier {
    override val commands: Set<CommandKey> = setOf(StockStreamingCommandsV2.FOOD)
    override suspend fun requireComplete(original: RetainedStreamedCommand, stock: LocalStockRelationalInspection) {
        LocalFoodProducer.requireNormalizedComplete(original, stock, recipes)
    }
    override suspend fun requireOriginalSource(original: RetainedOriginalV2, observation: StreamedSourceObservationV2.Aggregate) {
        check(observation.key.kind in LocalFoodProfileV1.kinds - setOf(LocalFoodProfileV1.EVENT, LocalFoodProfileV1.BEFORE) ||
            observation.key.kind == FoodQuotationStorageV1.RECIPE_QUOTATION ||
            observation.key.kind in foodFinancialDocumentKinds)
        when (original) {
            // The repository has already required the WHOLE prior streamed producer and literal
            // write identity through this same loan. This is closed profile dispatch, not approval.
            is RetainedOriginalV2.Streamed -> check(original.evidence.identity.producer.command in StockStreamingCommandsV2.foodWriters)
            is RetainedOriginalV2.Legacy -> {
                val snapshots = when (original.evidence.command) {
                    LocalFoodProfileV1.COMMAND -> LocalFoodProducer.requireComplete(original.evidence)
                    LocalFoodFinancialProfileV1.COMMAND -> LocalFoodFinancialProducer.requireComplete(original.evidence)
                    else -> error("food.stock.original_profile_unavailable")
                }
                snapshots.forEach { recipes.requireLegacyRecipe(it, original.evidence.scope) }
            }
        }
    }
    override suspend fun requireOriginalSource(view: CommandReadView, original: RetainedOriginalV2,
        observation: StreamedSourceObservationV2.Aggregate) {
        if (original is RetainedOriginalV2.Legacy && original.evidence.command in foodPaymentCommands) {
            // Only the genuine scalar collection root. Raw/native intake is never money.
            check(observation.key.kind == LocalFoodFinancialProfileV1.COLLECTION &&
                observation.schema == foodFinancialSchemaV2(observation.key.kind) && isFoodPaymentFinancialProducer(original.evidence))
            val bounded = foodReadView(view)
            bounded.withFinancialStockOriginals {
                val actual = bounded.foodProducer(original.evidence.operationId)
                requireSameFoodPaymentOriginal(actual, original.evidence)
                bounded.requireFoodPredecessors(actual)
                check(actual.aggregateWrites.single { it.key == observation.key }.let {
                    it.storageGeneration == observation.generation && it.schema == observation.schema &&
                        it.payload == observation.payload && it.payloadDigest == observation.payloadHash
                })
                foodPaymentInputs(actual).filter { it.kind == LocalFoodProfileV1.PORTION }.forEach {
                    recipes.requireLegacyRecipe((foodPaymentFoodEnvelope(it, actual.scope).body as FoodBodyV1.Portion).recipe, actual.scope)
                }
            }
        } else if (original is RetainedOriginalV2.Legacy && original.evidence.command in foodRefundCommands) {
            // Complete genuine accepted-liability payout root; never raw/native money or stock restoration.
            check(observation.key.kind == LocalFoodFinancialProfileV1.REFUND &&
                observation.schema == foodFinancialSchemaV2(observation.key.kind) && isFoodRefundFinancialProducer(original.evidence))
            val bounded = foodReadView(view)
            bounded.withFinancialStockOriginals {
                val actual = bounded.foodProducer(original.evidence.operationId)
                requireSameFoodRefundOriginal(actual, original.evidence)
                bounded.requireFoodPredecessors(actual)
                check(actual.aggregateWrites.single { it.key == observation.key }.let {
                    it.storageGeneration == observation.generation && it.schema == observation.schema &&
                        it.payload == observation.payload && it.payloadDigest == observation.payloadHash
                })
            }
        } else requireOriginalSource(original, observation)
    }
}

internal suspend fun requireFoodNormalizedProducer(original: RetainedStreamedCommand,
    stock: LocalStockRelationalInspection, recipes: TransactionFoodStockSource) {
    FoodStockOriginalProof(original, stock, recipes).requireComplete()
}

internal enum class FoodPriceBatchProducerProfile { ROUTED_CREATE_OR_ADD, QUOTED_ADD }

/** Exact immutable batch/request classification only. Callers still prove the genuine producer,
 * literal original write and native custody; this does not assert current sidecar absence. */
internal fun foodPriceBatchProducerProfile(priceBatch: FoodEnvelopeV1,
    legacyProducer: RetainedCommandEvidence?, normalizedProducer: RetainedStreamedCommand?): FoodPriceBatchProducerProfile {
    requireFoodEnvelope(priceBatch)
    val priced = priceBatch.body as? FoodBodyV1.PriceBatch ?: error("food.quotation.price_batch_required")
    check((legacyProducer == null) != (normalizedProducer == null))
    if (normalizedProducer != null && normalizedProducer.identity.producer.command == StockStreamingCommandsV2.FLOOR_TABLE_OPS) {
        check(normalizedProducer.identity.scope == priceBatch.scope &&
            normalizedProducer.identity.producer.operationId == priceBatch.operationId &&
            LocalFloorTableOpsCodec.normalize(normalizedProducer.normalized) == normalizedProducer.normalized &&
            semanticDigest(normalizedProducer.identity.scope, normalizedProducer.identity.producer.originalActorId,
                normalizedProducer.identity.producer.command, normalizedProducer.normalized) == normalizedProducer.identity.producer.semanticDigest)
        val floorRequest = LocalFloorTableOpsCodec.decode(normalizedProducer.normalized)
        val validOrder = when (floorRequest) {
            is LocalFloorTableOpsRequestV1.SplitCheck -> priced.orderId == floorRequest.sourceOrderId || priced.orderId == floorRequest.targetOrderId
            is LocalFloorTableOpsRequestV1.MergeChecks -> priced.orderId == floorRequest.targetOrderId
            else -> false
        }
        check(validOrder && priced.floorSplitQuotedOrigin != null) { "food.quotation.floor_batch_origin_invalid" }
        return if (priced.floorSplitQuotedOrigin) FoodPriceBatchProducerProfile.QUOTED_ADD
        else FoodPriceBatchProducerProfile.ROUTED_CREATE_OR_ADD
    }
    if (normalizedProducer != null && normalizedProducer.identity.producer.command == StockStreamingCommandsV2.FOOD) {
        val decoded = LocalFoodStockCodecV2.decode(normalizedProducer.normalized)
        if (decoded is LocalFoodStockRequestV2.SplitCommercialLine) {
            check(normalizedProducer.identity.scope == priceBatch.scope &&
                normalizedProducer.identity.producer.operationId == priceBatch.operationId &&
                LocalFoodStockCodecV2.normalize(normalizedProducer.normalized) == normalizedProducer.normalized &&
                semanticDigest(normalizedProducer.identity.scope, normalizedProducer.identity.producer.originalActorId,
                    normalizedProducer.identity.producer.command, normalizedProducer.normalized) == normalizedProducer.identity.producer.semanticDigest &&
                priced.orderId == decoded.orderId && priced.floorSplitQuotedOrigin != null) {
                "food.quotation.split_line_batch_origin_invalid"
            }
            return if (priced.floorSplitQuotedOrigin) FoodPriceBatchProducerProfile.QUOTED_ADD
            else FoodPriceBatchProducerProfile.ROUTED_CREATE_OR_ADD
        }
    }
    check(priceBatch.id.value == priceBatch.operationId.value && priced.floorSplitQuotedOrigin == null)
    val (profile, request) = if (legacyProducer != null) {
        check(legacyProducer.committed && legacyProducer.scope == priceBatch.scope &&
            legacyProducer.operationId == priceBatch.operationId && legacyProducer.command == LocalFoodProfileV1.COMMAND &&
            LocalFoodCodecV1.normalize(legacyProducer.normalized) == legacyProducer.normalized &&
            semanticDigest(legacyProducer.scope, legacyProducer.originalActorId, legacyProducer.command,
                legacyProducer.normalized) == legacyProducer.semanticDigest)
        FoodPriceBatchProducerProfile.ROUTED_CREATE_OR_ADD to LocalFoodCodecV1.decode(legacyProducer.normalized)
    } else {
        val producer = checkNotNull(normalizedProducer)
        check(producer.identity.scope == priceBatch.scope && producer.identity.producer.operationId == priceBatch.operationId &&
            producer.identity.producer.command == StockStreamingCommandsV2.FOOD &&
            LocalFoodStockCodecV2.normalize(producer.normalized) == producer.normalized &&
            semanticDigest(producer.identity.scope, producer.identity.producer.originalActorId,
                producer.identity.producer.command, producer.normalized) == producer.identity.producer.semanticDigest)
        when (val wrapper = LocalFoodStockCodecV2.decode(producer.normalized)) {
            is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd -> FoodPriceBatchProducerProfile.QUOTED_ADD to wrapper.request
            is LocalFoodStockRequestV2.ActivityProtectedAdd -> FoodPriceBatchProducerProfile.ROUTED_CREATE_OR_ADD to wrapper.request
            is LocalFoodStockRequestV2.Preparation -> FoodPriceBatchProducerProfile.ROUTED_CREATE_OR_ADD to wrapper.request
            else -> error("food.quotation.batch_origin_profile_required")
        }
    }
    val selections = when (request) {
        is LocalFoodRequestV1.Create -> request.portions
        is LocalFoodRequestV1.Add -> request.portions
        else -> error("food.quotation.batch_origin_create_or_add_required")
    }
    LocalFoodSelectionGroups.group(selections)
    val quote = StoredPricingSnapshotCodec.decode(priced.quote)
    check(request.foodOrderId() == priced.orderId && quote.lines.map { Triple(it.lineId, it.portionId, it.quantity) } ==
        selections.sortedBy { it.portionId.value }.map { Triple(it.commercialLineId, it.portionId, it.quantity) })
    return profile
}

private data class FoodOriginalRow(val row: LocalCommerceOriginalRow, val value: FoodEnvelopeV1)
private data class FoodOriginalFinancialRow(val row: LocalCommerceOriginalRow, val value: FoodFinancialEnvelopeV1)
private class FoodOriginalOrder(val row: FoodOriginalRow, val index: FoodOriginalRow) {
    val value: FoodBodyV1.Order get() = row.value.body as FoodBodyV1.Order
}
private class FoodOriginalCollection(val row: FoodOriginalFinancialRow, val order: FoodOriginalOrder,
    val portions: List<FoodOriginalRow>, val batches: List<FoodOriginalRow>) {
    val value: FoodCollection get() = foodFinancialCollection(row.value)
}
private class FoodOriginalQuotationBatch(val portions: List<FoodOriginalRow>, val quotations: List<FoodOriginalRow>,
    val priceBatch: FoodOriginalRow, val batch: LocalFoodRecipeQuotationBatchV1)

private class FoodStockOriginalProof(private val original: RetainedStreamedCommand,
    private val stock: LocalStockRelationalInspection, private val recipes: TransactionFoodStockSource) {
    private val proof = CommerceProof(original, stock)
    private val legacyCustody = FoodRetainedCustody(original, recipes, stock)
    private val actor: DomainId get() = original.identity.producer.originalActorId
    private val operation: OperationId get() = original.identity.producer.operationId
    private val at: UtcInstant get() = original.identity.recordedAt
    private val foodBefore = mutableMapOf<AggregateKey, FoodOriginalRow?>()
    private val financialBefore = mutableMapOf<AggregateKey, FoodOriginalFinancialRow?>()
    // Literal origins are confined to this active proof. Queued native producers still have to
    // finish in the repository's outer traversal; these maps are not completion certificates.
    private val foodOriginalProducers = mutableMapOf<OperationId, RetainedOriginalV2>()
    private val priceBatchProfiles = mutableMapOf<DomainId, FoodPriceBatchProducerProfile>()
    private val quotationBatches = mutableMapOf<DomainId, FoodOriginalQuotationBatch>()
    private val revisions = mutableListOf<LocalFoodStorageRevisionV1>()
    private val claims = mutableListOf<ClaimChange>()
    private var jobs: List<JobIntent> = emptyList()
    private var result: StoredBytes? = null
    private var expectedRestoration: LocalStockKitchenRestoration? = null
    private val resources = mutableSetOf<RecoveryResourceKey>()

    suspend fun requireComplete() {
        check(original.identity.producer.command == StockStreamingCommandsV2.FOOD && stock.operationId == operation &&
            stock.scope == original.identity.scope && stock.recordedAt == at &&
            LocalFoodStockCodecV2.normalize(original.normalized) == original.normalized &&
            semanticDigest(original.identity.scope, actor, StockStreamingCommandsV2.FOOD, original.normalized) == original.identity.producer.semanticDigest)
        proof.load()
        when (val wrapper = LocalFoodStockCodecV2.decode(original.normalized)) {
            is LocalFoodStockRequestV2.ActivityProtected -> {
                resources += recipes.requireOriginalActivity(proof.sources, wrapper.request.activity)
                createDraft(wrapper.request)
            }
            is LocalFoodStockRequestV2.ActivityProtectedAdd -> createOrAdd(wrapper.request, requireActivity = true)
            is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd -> createQuotedAdd(wrapper.request)
            is LocalFoodStockRequestV2.CreateDraft -> createDraft(wrapper.request)
            is LocalFoodStockRequestV2.Preparation -> when (val request = wrapper.request) {
                is LocalFoodRequestV1.Create, is LocalFoodRequestV1.Add -> createOrAdd(request)
                is LocalFoodRequestV1.EditServiceDetails -> editServiceDetails(request)
                is LocalFoodRequestV1.Send -> sendUncollected(request)
                is LocalFoodRequestV1.Station, is LocalFoodRequestV1.Cancel, is LocalFoodRequestV1.DiscardStarted, is LocalFoodRequestV1.Serve -> changePortion(request)
                else -> error("food.stock.original_handoff_profile_required")
            }
            is LocalFoodStockRequestV2.Financial -> when (val request = wrapper.request) {
                is LocalFoodFinancialRequestV1.BeginCollection -> begin(request)
                is LocalFoodFinancialRequestV1.FinalizePaid -> finalize(request)
                is LocalFoodFinancialRequestV1.SendReserved -> sendReserved(request)
                is LocalFoodFinancialRequestV1.PaidPickup -> pickup(request)
                is LocalFoodFinancialRequestV1.CancelWholeUnsent -> cancel(request)
                is LocalFoodFinancialRequestV1.CloseResolvedWork -> close(request)
                is LocalFoodFinancialRequestV1.RecordQualityClaim -> claim(request)
                else -> error("food.stock.physical_profile_not_installed")
            }
            is LocalFoodStockRequestV2.SplitCommercialLine -> splitCommercialLine(wrapper)
        }
        // Global closure, including every financial/nonstation path. Merely checking the
        // restoration path would let an otherwise valid FOOD command conceal extra stock.
        var restorations = 0
        stock.restorationIntents { actual ->
            val expected = checkNotNull(expectedRestoration) { "food.stock.unrequested_restoration" }
            check(restorations++ == 0 && actual.restorationId == expected.restorationId &&
                actual.issueId == expected.issueId && actual.expectedRevision == expected.expectedRevision &&
                actual.confirmations == expected.confirmations)
        }
        check(restorations == if (expectedRestoration == null) 0 else 1)
        proof.finish(checkNotNull(result), claims, jobs)
        proof.requireSourceComplement(stock)
        stock.requireResources(resources + foodActorResource(actor) + commerceRowResources(proof.sources))
    }
    private suspend fun beforeFood(kind: String, id: DomainId): FoodOriginalRow? {
        val key = AggregateKey(kind, id)
        if (key in foodBefore) return foodBefore[key]
        check(kind in LocalFoodProfileV1.kinds - setOf(LocalFoodProfileV1.EVENT, LocalFoodProfileV1.BEFORE) ||
            kind == FoodQuotationStorageV1.RECIPE_QUOTATION)
        val row = proof.sources.aggregateOriginal(key)
        val owner = proof.sources.claim(foodSourceClaim(key))
        if (row == null) { check(owner == null); foodBefore[key] = null; return null }
        check(owner == id && (row.schema == LocalFoodProfileV1.schema(kind) || foodStreamedSchema(kind, row.schema)))
        val value = foodStoredEnvelope(row.schema, row.payload)
        check(value.scope == proof.sources.scope && value.kind == kind && value.id == id && value.revision == row.generation)
        proof.sources.aggregateOriginal(key, value.operationId)
        if (!foodStreamedSchema(kind, row.schema)) legacyCustody.requireWholeAndDirect(value.operationId)
        return FoodOriginalRow(row, value).also { foodBefore[key] = it }
    }
    private suspend fun requiredFood(kind: String, id: DomainId): FoodOriginalRow =
        beforeFood(kind, id) ?: error("food.stock.required_original_food_missing")
    private suspend fun beforeFinancial(kind: String, id: DomainId): FoodOriginalFinancialRow? {
        val key = AggregateKey(kind, id)
        if (key in financialBefore) return financialBefore[key]
        check(kind in foodFinancialDocumentKinds)
        val row = proof.sources.aggregateOriginal(key)
        val owner = proof.sources.claim(foodSourceClaim(key))
        if (row == null) { check(owner == null); financialBefore[key] = null; return null }
        check(owner == id)
        val value = when (row.schema) {
            foodStockSchema(kind) -> if (kind in foodStockFramedKinds) {
                val root = foodStockDocument(row.payload)
                val source = (proof.sources.original(root.operationId) as? RetainedOriginalV2.Streamed)?.evidence
                    ?: error("food.stock.original_document_missing")
                foodStockReadDocument(source, row.payload)
            } else foodFinancialEnvelope(row.payload)
            foodFinancialSchemaV2(kind) -> {
                val root = foodFinancialRootV2(row.payload)
                val source = (proof.sources.original(root.operationId) as? RetainedOriginalV2.Legacy)?.evidence
                    ?: error("food.stock.original_legacy_bundle_missing")
                if (isFoodPaymentFinancialProducer(source)) {
                    check(kind == LocalFoodFinancialProfileV1.COLLECTION)
                    FoodFinancialBundleReaderV2(source, foodPaymentStoredEvent(source).framing, allowStockInputs = true).document(row.payload)
                } else if (isFoodRefundFinancialProducer(source)) {
                    check(kind == LocalFoodFinancialProfileV1.REFUND)
                    FoodFinancialBundleReaderV2(source, foodRefundStoredEvent(source).framing, allowStockInputs = true).document(row.payload)
                } else if (isPaidFoodHandoffProducer(source)) {
                    FoodFinancialBundleReaderV2(source, paidFoodHandoffEvent(source).framing, allowStockInputs = true).document(row.payload)
                } else {
                    val event = foodFinancialStoredEvent(source)
                    FoodFinancialBundleReaderV2(source, checkNotNull(event.framing)).document(row.payload)
                }
            }
            LocalFoodFinancialProfileV1.schema(kind) -> foodFinancialEnvelope(row.payload)
            else -> error("food.stock.original_document_schema")
        }
        check(value.scope == proof.sources.scope && value.kind == kind && value.id == id && value.revision == row.generation)
        proof.sources.aggregateOriginal(key, value.operationId)
        if (row.schema != foodStockSchema(kind)) legacyCustody.requireWholeAndDirect(value.operationId)
        return FoodOriginalFinancialRow(row, value).also { financialBefore[key] = it }
    }
    private suspend fun requiredFinancial(kind: String, id: DomainId): FoodOriginalFinancialRow =
        beforeFinancial(kind, id) ?: error("food.stock.required_original_financial_missing")
    private fun peekFood(kind: String, id: DomainId): FoodEnvelopeV1 {
        val row = proof.write(AggregateKey(kind, id))
        check(foodStreamedSchema(kind, row.schema))
        return foodStoredEnvelope(row.schema, row.payload)
    }
    private suspend fun afterFood(kind: String, id: DomainId, body: FoodBodyV1, before: FoodOriginalRow?,
        schema: String = foodStockSchema(kind)): FoodEnvelopeV1 {
        val key = AggregateKey(kind, id)
        check(key in foodBefore && foodBefore[key] == before && foodStreamedSchema(kind, schema))
        val value = FoodEnvelopeV1(proof.sources.scope, kind, id, before?.row?.generation?.next() ?: Revision(1), operation, body)
        requireFoodStoredEnvelope(value, schema)
        proof.account(key, foodStoredEnvelopeBytes(value, schema), schema, before?.row)
        noteRoot(key, value.revision, before == null)
        return value
    }
    private suspend fun afterFinancial(kind: String, id: DomainId, before: FoodOriginalFinancialRow?,
        batches: List<FoodOriginalRow> = emptyList()): FoodFinancialEnvelopeV1 {
        val key = AggregateKey(kind, id)
        check(key in financialBefore && financialBefore[key] == before)
        val row = proof.write(key)
        check(row.schema == foodStockSchema(kind))
        val value = if (kind in foodStockFramedKinds) {
            val root = foodStockDocument(row.payload)
            check(root.batchIds == batches.map { it.value.id } && localSalesEncode(root, FoodStockDocumentV2.serializer(), 32_768) == row.payload)
            foodStockReadDocument(original, row.payload, stock) { chunkKey, bytes ->
                proof.account(chunkKey, bytes, foodStockSchema(LocalFoodFinancialProfileV1.FRAME), null)
            }
        } else foodFinancialEnvelope(row.payload)
        check(value.scope == proof.sources.scope && value.kind == kind && value.id == id && value.operationId == operation &&
            value.revision == (before?.row?.generation?.next() ?: Revision(1)))
        proof.account(key, row.payload, foodStockSchema(kind), before?.row)
        noteRoot(key, value.revision, before == null)
        return value
    }
    private fun noteRoot(key: AggregateKey, revision: Revision, new: Boolean) {
        revisions += LocalFoodStorageRevisionV1(key.kind, key.id, revision)
        if (new) claims += ClaimChange.Acquire(foodSourceClaim(key), key.id)
    }
    private suspend fun acquire(key: ClaimKey, owner: DomainId) {
        check(proof.sources.claim(key) == null); claims += ClaimChange.Acquire(key, owner)
    }
    private fun financialResult(code: String, id: DomainId, amount: Money? = null) {
        check(result == null)
        result = localSalesEncode(LocalFoodFinancialResultV1(code, id, revisions.toList(), amount), LocalFoodFinancialResultV1.serializer(), 16_384)
    }
    private fun preparationResult(code: String, order: FoodEnvelopeV1, portions: List<FoodEnvelopeV1>) {
        check(result == null); result = localSalesEncode(foodResult(code, order, portions), LocalFoodResultV1.serializer())
    }
    private suspend fun order(id: DomainId): FoodOriginalOrder {
        val row = requiredFood(LocalFoodProfileV1.ORDER, id); val value = row.value.body as FoodBodyV1.Order
        val index = requiredFood(LocalFoodProfileV1.OWNER_INDEX, value.ownerId)
        check(value.closedByOperationId == null && id in (index.value.body as FoodBodyV1.OwnerIndex).orderIds)
        return FoodOriginalOrder(row, index)
    }
    private fun owner(order: FoodOriginalOrder, revision: Revision) {
        check(order.row.value.revision == revision && order.value.ownerId == actor && order.value.handoff == null && order.value.closedByOperationId == null)
    }
    private suspend fun portion(order: FoodOriginalOrder, id: DomainId): FoodOriginalRow {
        check(id in order.value.portionIds)
        val row = requiredFood(LocalFoodProfileV1.PORTION, id)
        if (row.value.body is FoodBodyV1.QuotedPortion) {
            val batch = quotationBatch(order, row)
            check(batch.portions.single { it.value.id == id }.row == row.row)
            return row
        }
        val p = row.value.body as? FoodBodyV1.Portion ?: error("food.stock.original_portion_required")
        check(p.orderId == order.row.value.id && p.priceBatchId in order.value.batchIds &&
            p.recipe.activity == order.value.activity && p.recipe.channel == order.value.service.channel)
        val priceBatch = requiredFood(LocalFoodProfileV1.PRICE_BATCH, p.priceBatchId)
        if (priceBatchProfile(priceBatch) == FoodPriceBatchProducerProfile.QUOTED_ADD) {
            val batch = quotationBatch(order, row)
            check(batch.portions.single { it.value.id == id }.row == row.row)
            return row
        }
        // Old routed producers have their own complete origin proof. Preserve the selected
        // legacy path: their consumers need not have observed every unselected batch member.
        requireLegacyQuotationObservation(row)
        resources += recipes.requireOriginalHistorical(proof.sources, p.recipe)
        val batch = priceBatch.value.body as FoodBodyV1.PriceBatch
        val priced = StoredPricingSnapshotCodec.decode(batch.quote)
        check(batch.orderId == p.orderId && priced.lines.single { it.portionId == id }.quantity == p.selection.quantity &&
            batch.sources.single { it.portionId == id }.skuId == p.recipe.pricingSkuId)
        return row
    }

    /** Same actual literal Aggregate producer and exact original AFTER write. Every streamed
     * producer is queued once in the native owner's closed proof, not recursively approved here. */
    private suspend fun foodOriginalProducer(row: FoodOriginalRow): RetainedOriginalV2 {
        var observed: StreamedSourceObservationV2.Aggregate? = null
        original.frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Aggregate
            if (source?.key == row.row.key) { check(observed == null); observed = source }
        }
        val source = checkNotNull(observed) { "food.quotation.original_aggregate_source_required" }
        check(source.generation == row.row.generation && source.schema == row.row.schema && source.payload == row.row.payload &&
            source.payloadHash == row.row.digest && source.producer.operationId == row.value.operationId)
        val cached = foodOriginalProducers[row.value.operationId]
        val actual = cached ?: stock.original(row.value.operationId) ?: error("food.quotation.original_producer_missing")
        when (actual) {
            is RetainedOriginalV2.Legacy -> {
                val producer = actual.evidence
                check(!foodStreamedSchema(row.value.kind, row.row.schema) && producer.committed &&
                    producer.scope == row.value.scope && producer.operationId == row.value.operationId &&
                    source.producer == StreamedProducerIdentityV2(producer.operationId, producer.command,
                        producer.originalActorId, producer.semanticDigest))
                val write = producer.aggregateWrites.single { it.key == row.row.key }
                check(write.storageGeneration == row.row.generation && write.schema == row.row.schema &&
                    write.payload == row.row.payload && write.payloadDigest == row.row.digest)
                // beforeFood already required whole/direct legacy custody on this same loan.
            }
            is RetainedOriginalV2.Streamed -> {
                val producer = actual.evidence
                check(foodStreamedSchema(row.value.kind, row.row.schema) && producer.identity.scope == row.value.scope &&
                    producer.identity.producer == source.producer && producer.identity.producer.command in StockStreamingCommandsV2.foodWriters)
                val write = producer.writeRow(row.row.key) ?: error("food.quotation.original_write_missing")
                check(write.revision == row.row.generation && write.schema == row.row.schema &&
                    write.payload == row.row.payload && write.digest == row.row.digest)
                if (cached == null) stock.requireCompleteOriginal(producer)
            }
        }
        if (cached == null) check(foodOriginalProducers.put(row.value.operationId, actual) == null)
        return actual
    }

    private suspend fun priceBatchProfile(priceBatch: FoodOriginalRow): FoodPriceBatchProducerProfile {
        priceBatchProfiles[priceBatch.value.id]?.let { return it }
        val producer = foodOriginalProducer(priceBatch)
        val profile = foodPriceBatchProducerProfile(priceBatch.value,
            (producer as? RetainedOriginalV2.Legacy)?.evidence, (producer as? RetainedOriginalV2.Streamed)?.evidence)
        check(priceBatchProfiles.put(priceBatch.value.id, profile) == null)
        return profile
    }

    /** A proved routed origin is not inferred from a failed sidecar lookup. If this consumer
     * actually retained a sidecar observation, authenticate its real absence and claim too. */
    private suspend fun requireLegacyQuotationObservation(row: FoodOriginalRow) {
        val portion = row.value.body as FoodBodyV1.Portion
        val id = LocalFoodQuotationProfileV1.quotationId(row.value.id, portion.recipe.publicationId)
        val key = AggregateKey(FoodQuotationStorageV1.RECIPE_QUOTATION, id)
        var observed = false
        original.frames { frame -> when (val source = (frame as? RetainedCommandFrameV2.Source)?.value) {
            is StreamedSourceObservationV2.Aggregate -> if (source.key == key) observed = true
            is StreamedSourceObservationV2.Current -> if (source.key == key) observed = true
            is StreamedSourceObservationV2.CurrentAbsent -> if (source.key == key) observed = true
            else -> Unit
        } }
        if (observed) check(beforeFood(key.kind, id) == null) { "food.quotation.legacy_sidecar_unexpected" }
        // No observation is not SQL absence. The exact old batch producer determines this
        // profile; complete native current census and original source complement remain required.
    }

    /** Restrictive callers remain all-quoted even though the literal batch loader is neutral. */
    private suspend fun quotedQuotationBatch(order: FoodOriginalOrder, selected: FoodOriginalRow): FoodOriginalQuotationBatch {
        check(selected.value.body is FoodBodyV1.QuotedPortion) { "food.quotation.portion_required" }
        val batch = quotationBatch(order, selected)
        check(batch.portions.all { it.value.body is FoodBodyV1.QuotedPortion }) { "food.quotation.all_quoted_required" }
        return batch
    }

    private suspend fun quotationBatch(order: FoodOriginalOrder, selected: FoodOriginalRow): FoodOriginalQuotationBatch {
        val (orderId, batchId) = when (val portion = selected.value.body) {
            is FoodBodyV1.QuotedPortion -> portion.orderId to portion.priceBatchId
            is FoodBodyV1.Portion -> portion.orderId to portion.priceBatchId
            else -> error("food.quotation.portion_required")
        }
        check(orderId == order.row.value.id && batchId in order.value.batchIds)
        quotationBatches[batchId]?.let { return it }
        val source = recipes as? TransactionFoodRecipeQuotationVerificationSourceV1
            ?: error("food.quotation.original_source_unavailable")
        val priceBatch = requiredFood(LocalFoodProfileV1.PRICE_BATCH, batchId)
        check(priceBatchProfile(priceBatch) == FoodPriceBatchProducerProfile.QUOTED_ADD) {
            "food.quotation.sidecar_backed_batch_origin_required"
        }
        val price = priceBatch.value.body as? FoodBodyV1.PriceBatch ?: error("food.quotation.price_batch_required")
        val quote = StoredPricingSnapshotCodec.decode(price.quote)
        val memberIds = quote.lines.map { it.portionId }
        val portions = memberIds.map { portionId ->
            check(portionId in order.value.portionIds)
            requiredFood(LocalFoodProfileV1.PORTION, portionId)
        }
        val quotations = portions.map { row ->
            val id = when (val value = row.value.body) {
                is FoodBodyV1.QuotedPortion -> value.quotationId
                is FoodBodyV1.Portion -> LocalFoodQuotationProfileV1.quotationId(row.value.id, value.recipe.publicationId)
                else -> error("food.quotation.portion_required")
            }
            requiredFood(FoodQuotationStorageV1.RECIPE_QUOTATION, id)
        }
        val batch = foodOriginalQuotationBatch(order.row.value, portions.map { it.value }, quotations.map { it.value }, priceBatch.value)
        for (index in portions.indices) {
            foodOriginalProducer(portions[index])
            foodOriginalProducer(quotations[index])
            resources += source.requireOriginalHistoricalQuotation(proof.sources, batch.quotations[index])
            (portions[index].value.body as? FoodBodyV1.Portion)?.let {
                resources += recipes.requireOriginalHistorical(proof.sources, it.recipe)
            }
            resources += foodOriginalQuotationResources(portions[index].value, quotations[index].value, priceBatch.value)
        }
        return FoodOriginalQuotationBatch(portions, quotations, priceBatch, batch).also {
            check(quotationBatches.put(batchId, it) == null)
        }
    }

    /** Authentic routing is proved on this binding operation's literal cut. The quoted before
     * body/schema and genuine producer remain untouched; only the separate projected body is used
     * for demands and the exact after transition. Recovery does not borrow today's kitchen grant. */
    private suspend fun bindingPortions(order: FoodOriginalOrder,
        before: List<FoodOriginalRow>): List<FoodBodyV1.Portion> {
        val quoted = before.any { it.value.body is FoodBodyV1.QuotedPortion }
        val routing = if (quoted) recipes as? TransactionFoodRecipeRoutingVerificationSource
            ?: error("food.quotation.original_routing_source_unavailable") else null
        if (quoted) resources += recipes.requireOriginalActivity(proof.sources, order.value.activity)
        return before.map { row -> when (val body = row.value.body) {
            is FoodBodyV1.Portion -> body
            is FoodBodyV1.QuotedPortion -> {
                check(body.preparation.status == FoodPreparationStatus.NOT_SENT)
                val batch = quotationBatch(order, row)
                val index = batch.portions.indexOfFirst { it.value.id == row.value.id }
                check(index >= 0 && batch.portions[index].row == row.row)
                val quotation = (batch.quotations[index].value.body as FoodBodyV1.RecipeQuotation).quotation
                val actual = peekFood(LocalFoodProfileV1.PORTION, row.value.id).body as? FoodBodyV1.Portion
                    ?: error("food.quotation.routed_after_required")
                val snapshot = FoodRecipeRouting.requireOriginalFacts(quotation, actual.recipe)
                resources += checkNotNull(routing).requireOriginalRouting(proof.sources, quotation, snapshot)
                foodQuotationBindingPortion(row.value, quotation, snapshot)
            }
            else -> error("food.quotation.portion_required")
        } }
    }

    private suspend fun bindingAfterResources(order: FoodOriginalOrder, before: FoodOriginalRow,
        after: FoodEnvelopeV1) {
        val batchId = when (val body = before.value.body) {
            is FoodBodyV1.QuotedPortion -> body.priceBatchId
            is FoodBodyV1.Portion -> body.priceBatchId
            else -> error("food.quotation.portion_required")
        }
        val priceBatch = requiredFood(LocalFoodProfileV1.PRICE_BATCH, batchId)
        if (priceBatchProfile(priceBatch) == FoodPriceBatchProducerProfile.ROUTED_CREATE_OR_ADD) return
        val batch = quotationBatch(order, before)
        val index = batch.portions.indexOfFirst { it.value.id == before.value.id }
        check(index >= 0 && batch.portions[index].row == before.row)
        resources += foodOriginalQuotationResources(after, batch.quotations[index].value, batch.priceBatch.value)
    }
    private suspend fun collection(id: DomainId): FoodOriginalCollection {
        val row = requiredFinancial(LocalFoodFinancialProfileV1.COLLECTION, id)
        val value = foodFinancialCollection(row.value); val order = order(value.orderId)
        check(order.value.financialCollectionId == id && order.value.ownerId == value.currentOwnerId &&
            order.value.creatorId == value.originalCreatorId && order.value.handoff == null && value.currentOwnerId == actor)
        val portions = order.value.portionIds.map { portion(order, it) }
        check(portions.all { it.value.body is FoodBodyV1.Portion }) { "food.stock.quoted_collection_unavailable" }
        val batches = order.value.batchIds.map { requiredFood(LocalFoodProfileV1.PRICE_BATCH, it) }
        requireFoodFinancialQuote(value, order.value, portions.map { it.value }, batches.map { it.value })
        requireBeforeStock(portions, value)
        return FoodOriginalCollection(row, order, portions, batches)
    }
    /** Actual financial source/quote, but no cashier-ownership authorization for a station actor. */
    private suspend fun kitchenCollection(order: FoodOriginalOrder): FoodOriginalCollection? {
        val id = order.value.financialCollectionId ?: return null
        val row = requiredFinancial(LocalFoodFinancialProfileV1.COLLECTION, id)
        val value = foodFinancialCollection(row.value)
        check(value.scope == proof.sources.scope && value.orderId == order.row.value.id &&
            value.currentOwnerId == order.value.ownerId && value.originalCreatorId == order.value.creatorId)
        val portions = order.value.portionIds.map { portion(order, it) }
        check(portions.all { it.value.body is FoodBodyV1.Portion }) { "food.stock.quoted_collection_unavailable" }
        val batches = order.value.batchIds.map { requiredFood(LocalFoodProfileV1.PRICE_BATCH, it) }
        requireFoodFinancialQuote(value, order.value, portions.map { it.value }, batches.map { it.value })
        return FoodOriginalCollection(row, order, portions, batches)
    }
    private fun orderResources(order: FoodOriginalOrder, portions: List<FoodOriginalRow> = emptyList()): Set<RecoveryResourceKey> =
        foodEnvelopeResources(order.row.value, order.index.value, portions.map { it.value })
    private fun collectionResources(cut: FoodOriginalCollection): Set<RecoveryResourceKey> =
        orderResources(cut.order, cut.portions) + orderResource(cut.value.id) + cashResource(cut.value.cashSessionId) +
            cut.value.portions.flatMap { listOf(RecoveryResourceKey(RecoveryResourceKind.STOCK, it.reservationId)) +
                listOfNotNull(it.priorIssueId?.let { id -> RecoveryResourceKey(RecoveryResourceKind.STOCK, id) }) } +
            listOfNotNull(cut.value.saleId?.let(::entitlementResource), cut.value.cancellationRefundId?.let(::entitlementResource))
    private suspend fun workAdmission(owner: DomainId): Set<RecoveryResourceKey> {
        val key = LocalSalesStoreProfile.key(LocalSalesStoreProfile.CUSTODIAN_KIND, owner)
        val row = checkNotNull(proof.sources.aggregate(key))
        val value = localSalesDecode(row.payload, LocalCustodianState.serializer())
        check(row.schema == LocalSalesStoreProfile.schema(key.kind) && value.scope.value() == proof.sources.scope &&
            value.id == owner && value.revision.next() == row.generation &&
            proof.sources.claim(configuredClaim(LocalSalesStoreProfile.CUSTODIAN_KIND, owner)) == owner &&
            proof.sources.claim(LocalSalesStoreProfile.activeCustodian(owner)) == value.activeSessionId)
        var resources: Set<RecoveryResourceKey> = setOf(cashResource(owner), orderResource(owner), foodActorResource(owner))
        value.activeSessionId?.let { id ->
            val cash = originalCash(proof.sources, id)
            check(cash.session.status == CashSessionStatus.OPEN); resources += cash.resources
        }
        return resources
    }
    private suspend fun requireBeforeStock(portions: List<FoodOriginalRow>, collection: FoodCollection? = null) {
        for (row in portions) {
            val p = row.value.body as? FoodBodyV1.Portion ?: error("food.stock.quoted_execution_unavailable")
            val link = collection?.portions?.single { it.portionId == row.value.id }
            val reservationId = link?.reservationId ?: p.preparation.reservationId
            val reservation = reservationId?.let { id ->
                val header = checkNotNull(stock.beforeReservation(id))
                requireFoodReservationMembers(p, header) { stock.beforeAllocations(id, it) }
                // This accessor performs the complete original member/count/claim crosswalk,
                // including nonempty holds. A held reservation is not silently made available.
                var holds = 0L; stock.beforeHolds(id) { check(holds < Long.MAX_VALUE); holds++ }
                check(holds == header.holdCount); header
            }
            val issue = p.preparation.issueId?.let { id ->
                check(p.normalizedIssue != null) { "food.stock.original_legacy_issue_migration_required" }
                val header = checkNotNull(stock.beforeIssue(id))
                requireFoodCurrentIssueHeader(p, header)
                requireFoodIssueMembers(p, header) { stock.beforeIssueSlices(id, it) }
                requireFoodFirstIssue(p, checkNotNull(stock.issueOriginal(id)))
                check(checkNotNull(reservation).status == ReservationStatus.ISSUED && reservation.issueId == id &&
                    reservation.binding == header.binding && reservation.allocationCount == header.allocationCount)
                header
            }
            if (link != null) {
                val header = checkNotNull(reservation)
                if (link.stockOrigin == FoodStockOrigin.RESERVED_FOR_COLLECTION) {
                    check(header.binding == foodFinancialStockBinding(checkNotNull(collection)) && header.expiresAtEpochMillis == null)
                    if (collection.cancellationRefundId != null) check(header.status == ReservationStatus.RELEASED && issue == null &&
                        p.preparation.status == FoodPreparationStatus.CANCELLED_BEFORE_START)
                    else if (issue == null) check(header.retainsStockClaim && p.preparation.status == FoodPreparationStatus.NOT_SENT)
                    else check(p.financialCollectionId == collection.id && issue.reservationId == link.reservationId)
                } else check(issue != null && issue.id == link.priorIssueId && issue.binding.exposure == CollectionExposure.UNCOLLECTED &&
                    issue.binding.collectionId == foodStockContextId(p.normalizedIssue?.orderId ?: collection.orderId))
            }
        }
    }
    private suspend fun reservationIntents(portions: List<FoodOriginalRow>, binding: CollectionBinding,
        setId: DomainId, revision: Revision,
        routed: List<FoodBodyV1.Portion> = portions.map { it.value.body as FoodBodyV1.Portion }) {
        check(routed.size == portions.size)
        val seenOrdinals = mutableSetOf<Int>()
        stock.reservationIntents { intent ->
            val row = portions.getOrNull(intent.ordinal) ?: error("food.stock.extra_reservation")
            val p = routed[intent.ordinal]
            check(seenOrdinals.add(intent.ordinal) && p.selection.portionId == row.value.id)
            check(intent.reservationId == foodReservationId(row.value.id) && intent.binding == binding &&
                intent.allocationSetId == setId && intent.allocationSetRevision == revision && intent.expiresAt == null &&
                intent.lineCount == p.recipe.ingredients.size && stock.beforeReservation(intent.reservationId) == null)
            val seenLines = mutableSetOf<Int>()
            stock.demandLines(intent.reservationId) { line ->
                val ingredient = p.recipe.ingredients.getOrNull(line.ordinal) ?: error("food.stock.extra_ingredient")
                check(seenLines.add(line.ordinal) && line.reservationId == intent.reservationId && line.request == LocalStockAllocationRequest(
                    foodIngredientLine(row.value.id, ingredient.componentId), ingredient.skuId, p.recipe.warehouseId, ingredient.requiredBaseQuantity) &&
                    line.skuRevision == ingredient.skuRevision)
                resources += recipes.requireOriginalReservationAuthority(proof.sources, line)
            }
            check(seenLines.size == p.recipe.ingredients.size)
            val after = checkNotNull(stock.reservation(intent.reservationId))
            check(after.binding == binding && after.holdCount == 0L && after.expiresAtEpochMillis == null)
            requireFoodReservationMembers(p, after) { stock.allocations(after.id, it) }
        }
        check(seenOrdinals.size == portions.size)
    }
    private suspend fun stations(portions: List<FoodBodyV1.Portion>, adding: Boolean) {
        for (id in portions.flatMap { it.preparation.tasks }.map { it.stationId }.distinct()) {
            val row = beforeFood(LocalFoodProfileV1.STATION_INDEX, id)
            val prior = (row?.value?.body as? FoodBodyV1.StationIndex)?.tasks.orEmpty()
            val selected = portions.filter { p -> p.preparation.tasks.any { it.stationId == id } }.map {
                FoodTaskLocatorV1(foodTaskId(it.selection.portionId, id), it.orderId, it.selection.portionId) }
            check(selected.all { (it !in prior) == adding })
            val next = if (adding) prior + selected else prior.filterNot { old -> selected.any { it.taskId == old.taskId } }
            afterFood(LocalFoodProfileV1.STATION_INDEX, id, FoodBodyV1.StationIndex(next), row)
        }
    }
    private suspend fun unchangedStations(portion: FoodBodyV1.Portion) {
        for (task in portion.preparation.tasks) {
            val index = requiredFood(LocalFoodProfileV1.STATION_INDEX, task.stationId).value.body as FoodBodyV1.StationIndex
            check(index.tasks.single { it.taskId == task.taskId } == FoodTaskLocatorV1(task.taskId, portion.orderId, portion.selection.portionId))
        }
    }

    private suspend fun createDraft(request: LocalFoodDraftCreateV1) {
        requireNoStockActions(stock)
        check(beforeFood(LocalFoodProfileV1.ORDER, request.orderId) == null)
        val index = beforeFood(LocalFoodProfileV1.OWNER_INDEX, actor)
        val priorIds = (index?.value?.body as? FoodBodyV1.OwnerIndex)?.orderIds.orEmpty()
        check(request.orderId !in priorIds && priorIds.size < LocalFoodProfileV1.MAX_ACTIVE_INDEX)
        resources += workAdmission(actor)
        val after = afterFood(LocalFoodProfileV1.ORDER, request.orderId,
            FoodBodyV1.Order(actor, actor, request.activity, request.service, emptyList(), emptyList(), Money(Currency.EGP, 0),
                deliveryDetails = request.deliveryDetails),
            null, LocalFoodDraftProfileV1.ORDER_SCHEMA)
        afterFood(LocalFoodProfileV1.OWNER_INDEX, actor, FoodBodyV1.OwnerIndex(priorIds + request.orderId), index)
        resources += setOf(orderResource(request.orderId), orderResource(actor))
        preparationResult(LocalFoodDraftProfileV1.CREATED, after, emptyList())
    }

    private suspend fun editServiceDetails(request: LocalFoodRequestV1.EditServiceDetails) {
        requireNoStockActions(stock)
        val order = order(request.orderId)
        owner(order, request.expectedOrderRevision)
        val after = afterFood(LocalFoodProfileV1.ORDER, request.orderId, order.value.copy(
            service = order.value.service.copy(reference = request.reference, seatNote = request.seatNote)), order.row,
            if (order.row.row.schema == LocalFoodDraftProfileV1.ORDER_SCHEMA) LocalFoodDraftProfileV1.ORDER_SCHEMA else foodStockSchema(LocalFoodProfileV1.ORDER))
        resources += orderResources(order)
        preparationResult(foodResultCode(request), after, emptyList())
    }

    private suspend fun createQuotedAdd(request: LocalFoodRequestV1.Add) {
        requireNoStockActions(stock)
        val source = recipes as? TransactionFoodRecipeQuotationVerificationSourceV1
            ?: error("food.quotation.original_source_unavailable")
        val prior = order(request.orderId)
        owner(prior, request.expectedOrderRevision)
        check(prior.value.financialCollectionId == null)
        resources += recipes.requireOriginalActivity(proof.sources, prior.value.activity)
        resources += workAdmission(actor)
        check(prior.value.portionIds.size + request.portions.size <= LocalFoodProfileV1.MAX_ORDER_PORTIONS)
        val priorPortions = prior.value.portionIds.map { portion(prior, it) }
        val priorBatches = prior.value.batchIds.map { requiredFood(LocalFoodProfileV1.PRICE_BATCH, it) }
        requireFoodQuotedOrderCommercial(prior.row.value, priorPortions.map { it.value }, priorBatches.map { it.value })
        val batchId = DomainId(operation.value)
        check(beforeFood(LocalFoodProfileV1.PRICE_BATCH, batchId) == null)
        val priceBody = peekFood(LocalFoodProfileV1.PRICE_BATCH, batchId).body as? FoodBodyV1.PriceBatch
            ?: error("food.quotation.price_batch_required")
        val quote = StoredPricingSnapshotCodec.decode(priceBody.quote)
        val orderedIds = request.portions.map { it.portionId }.sortedBy { it.value }
        check(priceBody.orderId == request.orderId && quote.snapshotId == batchId && quote.revision == Revision(0) &&
            quote.lines.map { it.portionId } == orderedIds)
        val quotations = request.portions.map { selection ->
            check(beforeFood(LocalFoodProfileV1.PORTION, selection.portionId) == null)
            val portion = peekFood(LocalFoodProfileV1.PORTION, selection.portionId).body as? FoodBodyV1.QuotedPortion
                ?: error("food.quotation.portion_required")
            check(beforeFood(FoodQuotationStorageV1.RECIPE_QUOTATION, portion.quotationId) == null)
            val body = peekFood(FoodQuotationStorageV1.RECIPE_QUOTATION, portion.quotationId).body as? FoodBodyV1.RecipeQuotation
                ?: error("food.quotation.sidecar_required")
            check(body.orderId == request.orderId && body.priceBatchId == batchId && body.quotation.portionId == selection.portionId)
            body.quotation
        }
        val captured = LocalFoodRecipeQuotationBatchV1(quote, quotations.sortedBy { it.portionId.value }, priceBody.sources)
        resources += source.requireOriginalQuotation(proof.sources, prior.value.activity, prior.value.service,
            request.expectedCatalogRevision, request.portions, captured)
        val priceBatch = afterFood(LocalFoodProfileV1.PRICE_BATCH, batchId, priceBody, null)
        val sidecars = mutableListOf<FoodEnvelopeV1>()
        val portions = request.portions.zip(quotations).map { (selection, quotation) ->
            sidecars += afterFood(FoodQuotationStorageV1.RECIPE_QUOTATION, quotation.quotationId,
                FoodBodyV1.RecipeQuotation(request.orderId, batchId, quotation), null, FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA)
            afterFood(LocalFoodProfileV1.PORTION, selection.portionId,
                FoodBodyV1.QuotedPortion(request.orderId, selection, batchId, quotation.quotationId,
                    FoodPreparationState(selection.portionId, Revision(0), FoodPreparationStatus.NOT_SENT)),
                null, FoodQuotationStorageV1.QUOTED_PORTION_SCHEMA)
        }
        val body = prior.value.copy(portionIds = prior.value.portionIds + orderedIds,
            batchIds = prior.value.batchIds + batchId, originalQuotedTotal = prior.value.originalQuotedTotal + quote.payable)
        val after = afterFood(LocalFoodProfileV1.ORDER, request.orderId, body, prior.row)
        val portionById = portions.associateBy { it.id }
        val sidecarByPortion = sidecars.associateBy { (it.body as FoodBodyV1.RecipeQuotation).quotation.portionId }
        val orderedPortions = orderedIds.map { portionById.getValue(it) }
        requireSameFoodQuotationBatch(captured, foodQuotationBatch(after,
            orderedPortions,
            orderedIds.map { sidecarByPortion.getValue(it) },
            priceBatch))
        requireFoodQuotedOrderCommercial(after, priorPortions.map { it.value } + orderedPortions, priorBatches.map { it.value } + priceBatch)
        resources += orderResources(prior, priorPortions) + orderResource(batchId) + request.portions.map { orderResource(it.portionId) }
        for (index in portions.indices) resources += foodQuotationResources(portions[index], sidecars[index], priceBatch)
        preparationResult(foodResultCode(request), after, portions)
    }

    private suspend fun createOrAdd(request: LocalFoodRequestV1, requireActivity: Boolean = false) {
        requireNoStockActions(stock)
        val creating = request is LocalFoodRequestV1.Create
        val orderId = request.foodOrderId()
        val prior = if (creating) { check(beforeFood(LocalFoodProfileV1.ORDER, orderId) == null); null } else order(orderId)
        prior?.let { owner(it, request.foodOrderRevision()); check(it.value.financialCollectionId == null) }
        val index = prior?.index ?: beforeFood(LocalFoodProfileV1.OWNER_INDEX, actor)
        val priorIds = (index?.value?.body as? FoodBodyV1.OwnerIndex)?.orderIds.orEmpty()
        if (creating) check(orderId !in priorIds && priorIds.size < LocalFoodProfileV1.MAX_ACTIVE_INDEX)
        resources += workAdmission(actor)
        val selections = when (request) { is LocalFoodRequestV1.Create -> request.portions; is LocalFoodRequestV1.Add -> request.portions; else -> error("food.stock.create_or_add") }
        check((prior?.value?.portionIds?.size ?: 0) + selections.size <= LocalFoodProfileV1.MAX_ORDER_PORTIONS)
        val activity = if (request is LocalFoodRequestV1.Create) request.activity else checkNotNull(prior).value.activity
        if (requireActivity) resources += recipes.requireOriginalActivity(proof.sources, activity)
        val service = if (request is LocalFoodRequestV1.Create) request.service else checkNotNull(prior).value.service
        val catalogueRevision = if (request is LocalFoodRequestV1.Create) request.expectedCatalogRevision else (request as LocalFoodRequestV1.Add).expectedCatalogRevision
        val batchId = DomainId(operation.value)
        check(beforeFood(LocalFoodProfileV1.PRICE_BATCH, batchId) == null)
        val batch = peekFood(LocalFoodProfileV1.PRICE_BATCH, batchId).body as FoodBodyV1.PriceBatch
        val quote = StoredPricingSnapshotCodec.decode(batch.quote)
        val orderedIds = selections.map { it.portionId }.sortedBy { it.value }
        check(batch.orderId == orderId && quote.snapshotId == batchId && quote.revision == Revision(0) &&
            quote.lines.map { it.portionId } == orderedIds)
        val snapshots = selections.map { selection ->
            check(beforeFood(LocalFoodProfileV1.PORTION, selection.portionId) == null)
            (peekFood(LocalFoodProfileV1.PORTION, selection.portionId).body as FoodBodyV1.Portion).recipe
        }
        resources += recipes.requireOriginalQuote(proof.sources, activity, service, catalogueRevision, selections,
            LocalFoodQuotedBatchV1(quote, snapshots, batch.sources))
        afterFood(LocalFoodProfileV1.PRICE_BATCH, batchId, batch, null)
        val portions = selections.zip(snapshots).map { (selection, snapshot) ->
            afterFood(LocalFoodProfileV1.PORTION, selection.portionId, FoodBodyV1.Portion(orderId, selection, batchId, snapshot,
                FoodPreparationState(selection.portionId, Revision(0), FoodPreparationStatus.NOT_SENT)), null)
        }
        val body = prior?.value?.let { it.copy(portionIds = it.portionIds + orderedIds,
            batchIds = it.batchIds + batchId, originalQuotedTotal = it.originalQuotedTotal + quote.payable) }
            ?: FoodBodyV1.Order(actor, actor, activity, service, orderedIds, listOf(batchId), quote.payable)
        val after = afterFood(LocalFoodProfileV1.ORDER, orderId, body, prior?.row)
        if (creating) afterFood(LocalFoodProfileV1.OWNER_INDEX, actor, FoodBodyV1.OwnerIndex(priorIds + orderId), index)
        resources += (prior?.let { orderResources(it) } ?: setOf(orderResource(orderId), orderResource(actor))) +
            orderResource(batchId) + selections.map { orderResource(it.portionId) }
        preparationResult(foodResultCode(request), after, portions)
    }
    private suspend fun begin(request: LocalFoodFinancialRequestV1.BeginCollection) {
        requireNoStockActions(stock, reserve = true)
        val order = order(request.orderId); owner(order, request.expectedOrderRevision)
        check(order.row.row.schema != LocalFoodDraftProfileV1.ORDER_SCHEMA && order.value.financialCollectionId == null)
        val portions = order.value.portionIds.map { portion(order, it) }
        val batches = order.value.batchIds.map { requiredFood(LocalFoodProfileV1.PRICE_BATCH, it) }
        check(portions.none { foodStoredPortionPreparation(it.value).status in foodChargeDecisionStates })
        // Original quoted preparations carry no physical identities; prove all real prior
        // routed stock without substituting an invented routed original row for a quotation.
        requireBeforeStock(portions.filter { it.value.body is FoodBodyV1.Portion })
        val routed = bindingPortions(order, portions)
        val cash = originalCash(proof.sources, request.sessionId)
        check(cash.session.revision == request.expectedSessionRevision && cash.session.custodianId == actor && cash.session.status == CashSessionStatus.OPEN)
        check(beforeFinancial(LocalFoodFinancialProfileV1.COLLECTION, request.collectionId) == null)
        val unsentIndices = portions.indices.filter { routed[it].preparation.status == FoodPreparationStatus.NOT_SENT }
        val unsent = unsentIndices.map { portions[it] }
        val unsentRouted = unsentIndices.map { routed[it] }
        for (p in unsentRouted) resources += recipes.requireOriginalCurrentForSend(proof.sources, p.recipe)
        val effective = portions.mapIndexed { index, row ->
            if (row.value.body is FoodBodyV1.QuotedPortion) {
                val p = routed[index]
                val after = afterFood(LocalFoodProfileV1.PORTION, row.value.id,
                    p.copy(preparation = p.preparation.copy(revision = p.preparation.revision.next())), row)
                bindingAfterResources(order, row, after)
                after
            } else row.value
        }
        afterFood(LocalFoodProfileV1.ORDER, request.orderId, order.value.copy(financialCollectionId = request.collectionId), order.row)
        val collection = foodFinancialCollection(afterFinancial(LocalFoodFinancialProfileV1.COLLECTION, request.collectionId, null, batches))
        check(collection.revision == Revision(0) && collection.scope == proof.sources.scope && collection.orderId == request.orderId &&
            collection.lockedCommercialRevision == request.expectedOrderRevision && collection.originalCreatorId == order.value.creatorId &&
            collection.collectorId == actor && collection.cashSessionId == request.sessionId && collection.attempts.isEmpty() &&
            collection.saleId == null && collection.cancellationRefundId == null)
        requireFoodFinancialQuote(collection, order.value, effective, batches.map { it.value })
        check(collection.portions == portions.mapIndexed { index, row ->
            val p = routed[index]
            FoodFinancialPortion(row.value.id, p.priceBatchId, p.recipe.snapshotId, p.selection.quantity, foodReservationId(row.value.id),
                if (p.preparation.issueId == null) FoodStockOrigin.RESERVED_FOR_COLLECTION else FoodStockOrigin.ISSUED_BEFORE_COLLECTION, p.preparation.issueId)
        })
        reservationIntents(unsent, foodFinancialStockBinding(collection), request.orderId, request.expectedOrderRevision, unsentRouted)
        for (row in unsent) check(checkNotNull(stock.reservation(foodReservationId(row.value.id))).let {
            it.revision == Revision(1) && it.status == ReservationStatus.RESERVED && it.issueId == null
        })
        resources += orderResources(order, portions) + cash.resources + orderResource(collection.id)
        financialResult("food.collection.locked", collection.id, collection.quote.payable)
    }
    private suspend fun finalize(request: LocalFoodFinancialRequestV1.FinalizePaid) {
        requireNoStockActions(stock)
        val cut = collection(request.collectionId); val before = cut.value
        check(before.revision == request.expectedCollectionRevision && before.saleId == null && before.cancellationRefundId == null &&
            !before.unresolved && before.collected == before.quote.payable &&
            cut.portions.none { (it.value.body as FoodBodyV1.Portion).preparation.status in foodChargeDecisionStates })
        check(beforeFinancial(LocalFoodFinancialProfileV1.SALE, request.saleId) == null && beforeFinancial(LocalFoodFinancialProfileV1.ENTITLEMENT, request.saleId) == null)
        val after = foodFinancialCollection(afterFinancial(LocalFoodFinancialProfileV1.COLLECTION, before.id, cut.row, cut.batches))
        check(after.revision == before.revision.next() && after.saleId == request.saleId && after.cancellationRefundId == null &&
            FoodFinancialSnapshots.sameCollectionSource(before, after))
        val sale = foodFinancialSale(afterFinancial(LocalFoodFinancialProfileV1.SALE, request.saleId, null, cut.batches))
        val rights = foodFinancialEntitlement(afterFinancial(LocalFoodFinancialProfileV1.ENTITLEMENT, request.saleId, null, cut.batches))
        check(FoodFinancialFramesV2.encodeCollection(sale.collection) == FoodFinancialFramesV2.encodeCollection(before) &&
            sale.finalizationOperationId == operation && sale.finalizedAt == at && rights.revision == Revision(0))
        requireFoodPaidSource(after, sale, rights)
        resources += collectionResources(cut) + entitlementResource(request.saleId)
        financialResult("food.sale.finalized", request.saleId, sale.quote.payable)
    }
    private suspend fun sendUncollected(request: LocalFoodRequestV1.Send) {
        requireNoStockActions(stock, reserve = true, issue = true)
        val order = order(request.orderId); owner(order, request.expectedOrderRevision)
        check(order.row.row.schema != LocalFoodDraftProfileV1.ORDER_SCHEMA && order.value.financialCollectionId == null)
        val selected = request.portionIds.map { portion(order, it) }
        check(selected.all { foodStoredPortionPreparation(it.value).status == FoodPreparationStatus.NOT_SENT })
        val routed = bindingPortions(order, selected)
        for (p in routed) {
            check(p.preparation.status == FoodPreparationStatus.NOT_SENT)
            resources += recipes.requireOriginalCurrentForSend(proof.sources, p.recipe)
        }
        val binding = CollectionBinding(request.orderId, request.expectedOrderRevision, foodStockContextId(request.orderId), actor, CollectionExposure.UNCOLLECTED)
        reservationIntents(selected, binding, request.orderId, request.expectedOrderRevision, routed)
        val changed = sendSelected(selected, null, binding, true, routed)
        for ((before, after) in selected.zip(changed)) bindingAfterResources(order, before, after)
        stations(changed.map { it.body as FoodBodyV1.Portion }, true)
        val after = afterFood(LocalFoodProfileV1.ORDER, request.orderId, order.value, order.row)
        jobs = changed.flatMap { foodDeliveryJobs(order.value, it.body as FoodBodyV1.Portion, "PREPARE") }
        resources += orderResources(order, selected) + foodSendResources(changed)
        preparationResult("food.sent", after, changed)
    }
    private suspend fun sendReserved(request: LocalFoodFinancialRequestV1.SendReserved) {
        requireNoStockActions(stock, issue = true)
        val cut = collection(request.collectionId); owner(cut.order, request.expectedOrderRevision)
        check(cut.value.orderId == request.orderId && cut.value.revision == request.expectedCollectionRevision && cut.value.cancellationRefundId == null)
        val selected = request.portionIds.map { id -> cut.portions.single { it.value.id == id } }
        for (row in selected) {
            val p = row.value.body as FoodBodyV1.Portion
            check(p.preparation.status == FoodPreparationStatus.NOT_SENT &&
                cut.value.portions.single { it.portionId == row.value.id }.stockOrigin == FoodStockOrigin.RESERVED_FOR_COLLECTION)
            resources += recipes.requireOriginalCurrentForSend(proof.sources, p.recipe)
        }
        val changed = sendSelected(selected, cut.value.id, foodFinancialStockBinding(cut.value), false)
        stations(changed.map { it.body as FoodBodyV1.Portion }, true)
        afterFood(LocalFoodProfileV1.ORDER, request.orderId, cut.order.value, cut.order.row)
        jobs = changed.flatMap { foodDeliveryJobs(cut.order.value, it.body as FoodBodyV1.Portion, "PREPARE") }
        resources += collectionResources(cut) + foodSendResources(changed)
        financialResult("food.reserved.sent", request.orderId)
    }
    private suspend fun sendSelected(selected: List<FoodOriginalRow>, collectionId: DomainId?, binding: CollectionBinding,
        newlyReserved: Boolean,
        routed: List<FoodBodyV1.Portion> = selected.map { it.value.body as FoodBodyV1.Portion }): List<FoodEnvelopeV1> {
        check(routed.size == selected.size)
        val byReservation = selected.indices.associateBy { foodReservationId(selected[it].value.id) }
        check(byReservation.size == selected.size)
        val afterPortions = arrayOfNulls<FoodBodyV1.Portion>(selected.size)
        val taskClaims = arrayOfNulls<List<FoodStationTask>>(selected.size)
        stock.issueIntents { intent ->
            val index = byReservation[intent.reservationId] ?: error("food.stock.extra_issue")
            check(afterPortions[index] == null)
            val row = selected[index]
            val p = routed[index]
            check(p.selection.portionId == row.value.id)
            val reserved = if (newlyReserved) null else checkNotNull(stock.beforeReservation(foodReservationId(row.value.id)))
            val revision = reserved?.revision ?: Revision(1)
            if (reserved != null) check(reserved.status == ReservationStatus.RESERVED && reserved.holdCount == 0L && reserved.binding == binding &&
                reserved.expiresAtEpochMillis == null && reserved.issueId == null)
            check(intent.reservationId == foodReservationId(row.value.id) && intent.expectedRevision == revision && intent.issueId == foodIssueId(row.value.id) &&
                intent.purpose == ValueIssuePurpose.DIRECT_RECIPE && intent.recipe?.recipeSnapshotId == p.recipe.snapshotId &&
                intent.recipe?.requiredStationIds == p.recipe.routes.map { it.stationId } && stock.beforeIssue(intent.issueId) == null)
            val issue = checkNotNull(stock.issue(intent.issueId)); val afterReservation = checkNotNull(stock.reservation(intent.reservationId))
            check(afterReservation.revision == revision.next() && afterReservation.status == ReservationStatus.ISSUED && afterReservation.holdCount == 0L &&
                afterReservation.binding == binding && afterReservation.expiresAtEpochMillis == null && afterReservation.issueId == issue.id &&
                afterReservation.allocationCount == issue.allocationCount && (reserved == null || reserved.allocationCount == issue.allocationCount) &&
                issue.revision == Revision(1) && issue.binding == binding && issue.reservationId == intent.reservationId &&
                issue.purpose == ValueIssuePurpose.DIRECT_RECIPE && issue.disposition == KitchenDisposition.ACTIVE && issue.startedStationIds.isEmpty())
            val tasks = p.recipe.routes.map { FoodStationTask(foodTaskId(row.value.id, it.stationId), it.stationId, it.mode, FoodStationStatus.QUEUED) }
            val state = FoodPreparation.sent(p.preparation, p.preparation.revision, intent.reservationId, intent.issueId, tasks, at)
            val reference = FoodStockIssueReferenceV2(issue.id, issue.reservationId, operation, actor, original.identity.producer.semanticDigest,
                issue.binding.orderId, issue.binding.quoteRevision, issue.binding.collectionId, issue.binding.originalActorId,
                issue.binding.exposure.name, issue.allocationCount, issue.originalValue, checkNotNull(issue.recipeSnapshotId), issue.requiredStationIds)
            val after = p.copy(preparation = state, originalIssue = null, financialCollectionId = collectionId, normalizedIssue = reference)
            requireFoodCurrentIssueHeader(after, issue)
            requireFoodIssueMembers(after, issue) { stock.issueSlices(issue.id, it) }
            requireFoodFirstIssue(after, checkNotNull(stock.issueOriginal(issue.id)))
            taskClaims[index] = tasks
            afterPortions[index] = after
        }
        check(afterPortions.all { it != null })
        return selected.indices.map { index ->
            val row = selected[index]
            val p = routed[index]
            for (task in checkNotNull(taskClaims[index])) acquire(LocalFoodProfileV1.claim("task", task.taskId), p.orderId)
            afterFood(LocalFoodProfileV1.PORTION, row.value.id, checkNotNull(afterPortions[index]), row)
        }
    }
    private suspend fun changePortion(request: LocalFoodRequestV1) {
        val start = request is LocalFoodRequestV1.Station && request.action == LocalFoodStationActionV1.START
        val waste = request is LocalFoodRequestV1.DiscardStarted
        val confirming = request is LocalFoodRequestV1.Station && request.action == LocalFoodStationActionV1.CONFIRM_UNSTARTED
        val order = order(request.foodOrderId())
        check(order.row.row.schema != LocalFoodDraftProfileV1.ORDER_SCHEMA && order.row.value.revision == request.foodOrderRevision())
        if (request !is LocalFoodRequestV1.Station && request !is LocalFoodRequestV1.DiscardStarted) owner(order, request.foodOrderRevision())
        val row = portion(order, request.foodPortionId())
        if (row.value.body is FoodBodyV1.QuotedPortion) {
            check(request is LocalFoodRequestV1.Cancel) { "food.stock.quoted_execution_unavailable" }
            cancelQuotedPortion(request, order, row)
            return
        }
        val p = row.value.body as? FoodBodyV1.Portion ?: error("food.stock.original_portion_required")
        val financial = if (confirming) kitchenCollection(order) else null
        requireBeforeStock(listOf(row), financial?.value)
        check(p.preparation.revision == request.foodPortionRevision())
        val next = when (request) {
            is LocalFoodRequestV1.Station -> when (request.action) {
                LocalFoodStationActionV1.START -> FoodPreparation.start(p.preparation, request.expectedPortionRevision, request.stationId, at)
                LocalFoodStationActionV1.READY -> FoodPreparation.ready(p.preparation, request.expectedPortionRevision, request.stationId, at)
                LocalFoodStationActionV1.CONFIRM_UNSTARTED -> {
                    requireFoodKitchenTaskSources(p) { proof.sources.claim(it) }
                    val value = FoodPreparation.confirmUnstarted(p.preparation, request.expectedPortionRevision, request.stationId,
                        checkNotNull(request.confirmationId), actor, checkNotNull(request.returnDisposition), at)
                    acquire(LocalFoodProfileV1.claim("confirmation", checkNotNull(request.confirmationId)), row.value.id)
                    if (value.status == FoodPreparationStatus.CANCELLED_BEFORE_START) {
                        check(expectedRestoration == null)
                        expectedRestoration = foodKitchenRestoration(operation, p, value,
                            checkNotNull(stock.beforeIssue(checkNotNull(p.preparation.issueId))))
                    }
                    value
                }
            }
            is LocalFoodRequestV1.Cancel -> {
                check(order.value.financialCollectionId == null || p.preparation.status != FoodPreparationStatus.NOT_SENT)
                FoodPreparation.requestCancellation(p.preparation, request.expectedPortionRevision, request.reasonId, at)
            }
            is LocalFoodRequestV1.DiscardStarted -> {
                check(p.preparation.tasks.any { it.stationId == request.stationId })
                FoodPreparation.discardStarted(p.preparation, request.expectedPortionRevision)
            }
            is LocalFoodRequestV1.Serve -> {
                check(order.value.service.channel == LocalSalesChannel.DINE_IN)
                FoodPreparation.serve(p.preparation, request.expectedPortionRevision, at)
            }
            else -> error("food.stock.portion_action")
        }
        // Only the genuine final all-station transition above may request restoration. The
        // whole-producer census still checks its exact identity and excludes every extra one.
        requireNoStockActions(stock, start = start, waste = waste, restore = expectedRestoration != null)
        if (start) {
            var count = 0
            stock.kitchenStartIntents { intent -> check(count++ == 0 && intent == LocalStockKitchenStart(checkNotNull(p.preparation.issueId),
                checkNotNull(p.preparation.issueRevision), (request as LocalFoodRequestV1.Station).stationId)) }
            check(count == 1)
        }
        if (waste) {
            var count = 0
            stock.wasteIntents { intent -> check(count++ == 0 && intent == LocalStockKitchenWaste(checkNotNull(p.preparation.issueId),
                checkNotNull(p.preparation.issueRevision), checkNotNull(p.preparation.cancellationReasonId))) }
            check(count == 1)
        }
        val afterBody = p.copy(preparation = next)
        if (start || waste || expectedRestoration != null) {
            val issue = checkNotNull(stock.issue(checkNotNull(p.preparation.issueId)))
            requireFoodCurrentIssueHeader(afterBody, issue)
            if (expectedRestoration != null) {
                // Restoration changes every current slice zero-to-full once, at its original
                // cost. The immutable original send/reference and issued reservation survive.
                requireFoodIssueMembers(afterBody, issue) { stock.issueSlices(issue.id, it) }
            } else {
                // Start/waste retain their immutable slices rather than implying an AFTER write.
                requireFoodIssueMembers(afterBody, issue) { stock.beforeIssueSlices(issue.id, it) }
            }
        }
        val after = afterFood(LocalFoodProfileV1.PORTION, row.value.id, afterBody, row)
        val finished = next.status in setOf(FoodPreparationStatus.CANCELLED_BEFORE_START, FoodPreparationStatus.WASTE_AFTER_START) ||
            next.fulfillment != FoodFulfillmentStatus.NOT_HANDED_OVER
        if (finished && p.preparation.tasks.isNotEmpty()) stations(listOf(afterBody), false) else unchangedStations(p)
        val afterOrder = afterFood(LocalFoodProfileV1.ORDER, request.foodOrderId(), order.value, order.row)
        if (request is LocalFoodRequestV1.Cancel && p.preparation.tasks.isNotEmpty()) jobs = foodDeliveryJobs(order.value, afterBody, "CANCEL_REQUEST_CONFIRM_REQUIRED")
        resources += orderResources(order, listOf(row))
        financial?.let { resources += collectionResources(it) }
        if (confirming) resources += foodKitchenConfirmationResources(next)
        preparationResult(foodResultCode(request), afterOrder, listOf(after))
    }

    private suspend fun cancelQuotedPortion(request: LocalFoodRequestV1.Cancel, order: FoodOriginalOrder,
        row: FoodOriginalRow) {
        requireNoStockActions(stock)
        owner(order, request.expectedOrderRevision)
        check(order.value.financialCollectionId == null)
        val portion = row.value.body as? FoodBodyV1.QuotedPortion ?: error("food.quotation.portion_required")
        check(portion.preparation.status == FoodPreparationStatus.NOT_SENT &&
            portion.preparation.revision == request.expectedPortionRevision)
        val batch = quotedQuotationBatch(order, row)
        val quotation = batch.quotations.single { it.value.id == portion.quotationId }
        val next = FoodPreparation.requestCancellation(portion.preparation, request.expectedPortionRevision, request.reasonId, at)
        val changed = afterFood(LocalFoodProfileV1.PORTION, request.portionId, portion.copy(preparation = next), row,
            FoodQuotationStorageV1.QUOTED_PORTION_SCHEMA)
        val after = afterFood(LocalFoodProfileV1.ORDER, request.orderId, order.value, order.row)
        requireFoodQuotationPair(after, changed, quotation.value, batch.priceBatch.value, batch.batch)
        resources += orderResources(order, listOf(row))
        preparationResult(foodResultCode(request), after, listOf(changed))
    }

    private suspend fun pickup(request: LocalFoodFinancialRequestV1.PaidPickup) {
        requireNoStockActions(stock)
        val cut = collection(request.collectionId); owner(cut.order, request.expectedOrderRevision)
        check(cut.value.orderId == request.orderId && cut.value.status == FoodCollectionStatus.FINALIZED_PAID && cut.value.cancellationRefundId == null &&
            cut.order.value.service.channel in setOf(LocalSalesChannel.COUNTER, LocalSalesChannel.TAKEAWAY))
        val id = checkNotNull(cut.value.saleId)
        val sale = foodFinancialSale(requiredFinancial(LocalFoodFinancialProfileV1.SALE, id).value)
        val rights = foodFinancialEntitlement(requiredFinancial(LocalFoodFinancialProfileV1.ENTITLEMENT, id).value)
        requireFoodPaidSource(cut.value, sale, rights)
        check(rights.cursors.single { it.portionId == request.portionId }.consumedQuantity.scaled == 0L)
        val row = cut.portions.single { it.value.id == request.portionId }; val p = row.value.body as FoodBodyV1.Portion
        val next = p.copy(preparation = FoodPreparation.pickUp(p.preparation, request.expectedPortionRevision, at))
        afterFood(LocalFoodProfileV1.PORTION, row.value.id, next, row)
        stations(listOf(next), false)
        afterFood(LocalFoodProfileV1.ORDER, request.orderId, cut.order.value, cut.order.row)
        resources += collectionResources(cut)
        financialResult("food.paid_pickup.recorded", request.orderId)
    }
    private suspend fun cancel(request: LocalFoodFinancialRequestV1.CancelWholeUnsent) {
        requireNoStockActions(stock, release = true)
        val cut = collection(request.collectionId); owner(cut.order, request.expectedOrderRevision)
        val before = cut.value
        check(before.revision == request.expectedCollectionRevision && !before.unresolved && before.cancellationRefundId == null &&
            before.portions.all { it.stockOrigin == FoodStockOrigin.RESERVED_FOR_COLLECTION } && cut.portions.all {
                (it.value.body as FoodBodyV1.Portion).preparation.let { p -> p.status == FoodPreparationStatus.NOT_SENT && p.issueId == null &&
                    p.fulfillment == FoodFulfillmentStatus.NOT_HANDED_OVER }
            })
        check(beforeFinancial(LocalFoodFinancialProfileV1.REFUND, request.refundId) == null)
        val index = beforeFinancial(LocalFoodFinancialProfileV1.REFUND_INDEX, before.orderId)
        val sale = before.saleId?.let { foodFinancialSale(requiredFinancial(LocalFoodFinancialProfileV1.SALE, it).value) }
        val rightsRow = before.saleId?.let { requiredFinancial(LocalFoodFinancialProfileV1.ENTITLEMENT, it) }
        val rights = rightsRow?.let { foodFinancialEntitlement(it.value) }
        if (sale != null && rights != null) {
            requireFoodPaidSource(before, sale, rights)
            check(rights.revision == Revision(0) && rights.cursors.all { it.consumedQuantity.scaled == 0L })
        }
        val after = foodFinancialCollection(afterFinancial(LocalFoodFinancialProfileV1.COLLECTION, before.id, cut.row, cut.batches))
        check(after.revision == before.revision.next() && after.saleId == before.saleId && after.cancellationRefundId == request.refundId &&
            FoodFinancialSnapshots.sameCollectionSource(before, after))
        val refund = foodFinancialRefund(afterFinancial(LocalFoodFinancialProfileV1.REFUND, request.refundId, null, cut.batches))
        check(refund.revision == Revision(0) && refund.attempts.isEmpty() && refund.cancellationOperationId == operation &&
            refund.cancellationReasonId == request.reasonId && refund.acceptingActorId == actor && refund.acceptedAt == at &&
            FoodFinancialFramesV2.encodeCollection(refund.originalCollection) == FoodFinancialFramesV2.encodeCollection(before) && refund.amount == before.collected)
        val ids = (index?.value?.body as? FoodFinancialBodyV1.RefundIndex)?.refundIds.orEmpty()
        check(ids.size < 32 && afterFinancial(LocalFoodFinancialProfileV1.REFUND_INDEX, before.orderId, index).body ==
            FoodFinancialBodyV1.RefundIndex(before.orderId, ids + request.refundId))
        if (rightsRow != null) {
            val next = foodFinancialEntitlement(afterFinancial(LocalFoodFinancialProfileV1.ENTITLEMENT, checkNotNull(before.saleId), rightsRow, cut.batches))
            check(next.revision == checkNotNull(rights).revision.next() &&
                FoodFinancialFramesV2.encodeSale(next.sale) == FoodFinancialFramesV2.encodeSale(checkNotNull(sale)) &&
                next.cursors.all { it.remainingQuantity.scaled == 0L } && next.remainingTenders.all { row -> row.shares.all { it.amount.minor == 0L } })
        }
        for (row in cut.portions) {
            val p = row.value.body as FoodBodyV1.Portion
            afterFood(LocalFoodProfileV1.PORTION, row.value.id,
                p.copy(preparation = FoodPreparation.requestCancellation(p.preparation, p.preparation.revision, request.reasonId, at)), row)
        }
        afterFood(LocalFoodProfileV1.ORDER, before.orderId, cut.order.value, cut.order.row)
        val resolution = CollectionResolutionReference(foodCancellationResolutionId(operation), before.orderId, before.id, request.refundId)
        val releaseByReservation = before.portions.associateBy { it.reservationId }
        check(releaseByReservation.size == before.portions.size)
        val seenReleased = mutableSetOf<DomainId>()
        stock.releaseIntents { intent ->
            val link = releaseByReservation[intent.reservationId] ?: error("food.stock.extra_release")
            check(seenReleased.add(intent.reservationId))
            val previous = checkNotNull(stock.beforeReservation(link.reservationId)); val next = checkNotNull(stock.reservation(link.reservationId))
            check(intent == LocalStockRelease(link.reservationId, previous.revision, resolution) && previous.retainsStockClaim &&
                next.revision == previous.revision.next() && next.status == ReservationStatus.RELEASED && next.binding == previous.binding &&
                next.allocationCount == previous.allocationCount && next.holdCount == previous.holdCount &&
                next.expiresAtEpochMillis == previous.expiresAtEpochMillis && next.issueId == previous.issueId)
            // Release changes only the typed header/claims. All immutable member identities and
            // retained hold rows are already proved by before* and the owner's whole transition.
        }
        check(seenReleased.size == before.portions.size)
        acquire(LocalFoodFinancialProfileV1.source("unsent-resolution", resolution.resolutionId), request.refundId)
        resources += collectionResources(cut) + entitlementResource(request.refundId) + entitlementResource(before.orderId) +
            orderResource(request.reasonId) + orderResource(resolution.resolutionId)
        financialResult("food.unsent.cancelled_refund_obligation", request.refundId, refund.amount)
    }
    private suspend fun close(request: LocalFoodFinancialRequestV1.CloseResolvedWork) {
        requireNoStockActions(stock)
        val cut = collection(request.collectionId); owner(cut.order, request.expectedOrderRevision)
        check(cut.value.orderId == request.orderId && cut.value.revision == request.expectedCollectionRevision && !cut.value.unresolved)
        val claimIndexId = foodClaimIndexId(FoodClaimIndexTargetV1.ORDER, request.orderId)
        val claimIndex = beforeFinancial(LocalFoodFinancialProfileV1.CLAIM_INDEX, claimIndexId)
        check((claimIndex?.value?.body as? FoodFinancialBodyV1.ClaimIndex)?.claimIds.orEmpty().isEmpty())
        val index = beforeFinancial(LocalFoodFinancialProfileV1.REFUND_INDEX, request.orderId)
        val ids = (index?.value?.body as? FoodFinancialBodyV1.RefundIndex)?.refundIds.orEmpty()
        check(ids == listOfNotNull(cut.value.cancellationRefundId))
        val refunds = ids.map { foodFinancialRefund(requiredFinancial(LocalFoodFinancialProfileV1.REFUND, it).value) }
        for (refund in refunds) { requireFoodRefundSource(cut.value, refund); check(!refund.unresolved && refund.due.minor == 0L) }
        cut.value.saleId?.let { id ->
            requireFoodPaidSource(cut.value, foodFinancialSale(requiredFinancial(LocalFoodFinancialProfileV1.SALE, id).value),
                foodFinancialEntitlement(requiredFinancial(LocalFoodFinancialProfileV1.ENTITLEMENT, id).value))
        }
        if (cut.value.cancellationRefundId != null) check(cut.portions.all {
            (it.value.body as FoodBodyV1.Portion).preparation.let { p -> p.status == FoodPreparationStatus.CANCELLED_BEFORE_START &&
                p.issueId == null && p.fulfillment == FoodFulfillmentStatus.NOT_HANDED_OVER }
        }) else check(cut.value.status == FoodCollectionStatus.FINALIZED_PAID && cut.portions.all {
            (it.value.body as FoodBodyV1.Portion).preparation.fulfillment != FoodFulfillmentStatus.NOT_HANDED_OVER
        })
        afterFood(LocalFoodProfileV1.ORDER, request.orderId, cut.order.value.copy(closedByOperationId = operation), cut.order.row)
        afterFood(LocalFoodProfileV1.OWNER_INDEX, cut.order.value.ownerId,
            FoodBodyV1.OwnerIndex((cut.order.index.value.body as FoodBodyV1.OwnerIndex).orderIds - request.orderId), cut.order.index)
        resources += collectionResources(cut) + ids.map(::entitlementResource) + entitlementResource(request.orderId) + entitlementResource(claimIndexId)
        financialResult("food.work.closed", request.orderId)
    }
    private suspend fun claim(request: LocalFoodFinancialRequestV1.RecordQualityClaim) {
        requireNoStockActions(stock)
        check(beforeFinancial(LocalFoodFinancialProfileV1.CLAIM, request.claimId) == null && request.facts.claimedAt <= at && request.facts.evidence.occurredAt <= at)
        val ownerIndex = beforeFinancial(LocalFoodFinancialProfileV1.CLAIM_INDEX, foodClaimIndexId(FoodClaimIndexTargetV1.OWNER, actor))
        val orderIndex = request.facts.assertedOrderId?.let { beforeFinancial(LocalFoodFinancialProfileV1.CLAIM_INDEX, foodClaimIndexId(FoodClaimIndexTargetV1.ORDER, it)) }
        check(afterFinancial(LocalFoodFinancialProfileV1.CLAIM, request.claimId, null).body == FoodFinancialBodyV1.Claim(request.facts, actor, at, actor, null))
        suspend fun append(row: FoodOriginalFinancialRow?, target: FoodClaimIndexTargetV1, id: DomainId) {
            val ids = (row?.value?.body as? FoodFinancialBodyV1.ClaimIndex)?.claimIds.orEmpty()
            check(ids.size < 64 && afterFinancial(LocalFoodFinancialProfileV1.CLAIM_INDEX, foodClaimIndexId(target, id), row).body ==
                FoodFinancialBodyV1.ClaimIndex(target, id, ids + request.claimId))
        }
        append(ownerIndex, FoodClaimIndexTargetV1.OWNER, actor)
        request.facts.assertedOrderId?.let { append(orderIndex, FoodClaimIndexTargetV1.ORDER, it) }
        resources += foodClaimResources(request, actor)
        financialResult("food.quality_claim.recorded", request.claimId)
    }
    private suspend fun splitCommercialLine(request: LocalFoodStockRequestV2.SplitCommercialLine) {
        requireNoStockActions(stock)
        val order = order(request.orderId); owner(order, request.expectedOrderRevision)
        check(order.row.row.schema != LocalFoodDraftProfileV1.ORDER_SCHEMA && order.value.financialCollectionId == null)
        check(request.splitPortionIds.all { it in order.value.portionIds })
        val firstRow = requiredFood(LocalFoodProfileV1.PORTION, request.splitPortionIds.first())
        val batchId = when (val body = firstRow.value.body) {
            is FoodBodyV1.Portion -> body.priceBatchId
            is FoodBodyV1.QuotedPortion -> body.priceBatchId
            else -> error("food.portion.body_required")
        }
        val batchRow = requiredFood(LocalFoodProfileV1.PRICE_BATCH, batchId)
        val batchBody = batchRow.value.body as FoodBodyV1.PriceBatch
        val quote = StoredPricingSnapshotCodec.decode(batchBody.quote)
        val memberIds = quote.lines.map { it.portionId }
        check(request.splitPortionIds.all { it in memberIds })
        val memberRows = memberIds.map { id ->
            if (id == firstRow.value.id) firstRow else requiredFood(LocalFoodProfileV1.PORTION, id)
        }
        val hasQuotations = priceBatchProfile(batchRow) == FoodPriceBatchProducerProfile.QUOTED_ADD
        val selections = memberRows.map { foodStoredPortionSelection(it.value) }
        val lineMembers = memberRows.filter { foodStoredPortionSelection(it.value).commercialLineId == request.sourceLineId }
        check(lineMembers.size >= 2 && lineMembers.all { row ->
            when (val body = row.value.body) {
                is FoodBodyV1.Portion -> body.preparation.status == FoodPreparationStatus.NOT_SENT &&
                    body.originalIssue == null && body.financialCollectionId == null
                is FoodBodyV1.QuotedPortion -> body.preparation.status == FoodPreparationStatus.NOT_SENT
                else -> false
            }
        })
        val updatedSelections = LocalFoodSelectionGroups.splitLine(selections, request.sourceLineId, request.splitPortionIds)
        val updatedByPortion = updatedSelections.associateBy { it.portionId }
        val lineIdByPortion = updatedSelections.associate { it.portionId to it.commercialLineId }
        val updatedQuote = StoredPricingSnapshotCodec.reanchorCommercialLines(quote, lineIdByPortion)
        check(updatedQuote.payable == quote.payable && updatedQuote.exactPayable == quote.exactPayable)
        val updatedSources = batchBody.sources.map { it.copy(lineId = lineIdByPortion.getValue(it.portionId)) }
        val quotationRows = if (hasQuotations) {
            memberRows.map { row ->
                val qid = when (val body = row.value.body) {
                    is FoodBodyV1.QuotedPortion -> body.quotationId
                    is FoodBodyV1.Portion -> LocalFoodQuotationProfileV1.quotationId(row.value.id, body.recipe.publicationId)
                    else -> error("food.portion.body_required")
                }
                requiredFood(FoodQuotationStorageV1.RECIPE_QUOTATION, qid)
            }
        } else emptyList()
        afterFood(
            LocalFoodProfileV1.PRICE_BATCH,
            batchId,
            batchBody.copy(
                quote = StoredPricingSnapshotCodec.encode(updatedQuote),
                sources = updatedSources,
                floorSplitQuotedOrigin = hasQuotations,
                floorReassignmentCount = (batchBody.floorReassignmentCount ?: 0) + 1,
            ),
            batchRow,
        )
        val lineMemberIds = lineMembers.map { it.value.id }.toSet()
        val writtenById = linkedMapOf<DomainId, FoodEnvelopeV1>()
        for ((index, row) in memberRows.withIndex()) {
            val nextSelection = updatedByPortion.getValue(row.value.id)
            if (hasQuotations) {
                val qRow = quotationRows[index]
                val qBody = qRow.value.body as FoodBodyV1.RecipeQuotation
                afterFood(
                    FoodQuotationStorageV1.RECIPE_QUOTATION,
                    qRow.value.id,
                    qBody.copy(floorReassignmentCount = (qBody.floorReassignmentCount ?: 0) + 1),
                    qRow,
                    FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA,
                )
            }
            val mustRewrite = row.value.id in lineMemberIds || (hasQuotations && row.value.body is FoodBodyV1.QuotedPortion)
            if (mustRewrite) {
                val nextBody = when (val body = row.value.body) {
                    is FoodBodyV1.Portion -> body.copy(
                        selection = nextSelection,
                        floorReassignmentCount = (body.floorReassignmentCount ?: 0) + 1,
                    )
                    is FoodBodyV1.QuotedPortion -> body.copy(
                        selection = nextSelection,
                        floorReassignmentCount = (body.floorReassignmentCount ?: 0) + 1,
                    )
                    else -> error("food.portion.body_required")
                }
                writtenById[row.value.id] = afterFood(LocalFoodProfileV1.PORTION, row.value.id, nextBody, row, row.row.schema)
            }
        }
        val afterOrder = afterFood(LocalFoodProfileV1.ORDER, request.orderId, order.value, order.row)
        val resultPortions = request.splitPortionIds.map { writtenById.getValue(it) }
        resources += orderResources(order, memberRows) + orderResource(batchId) + quotationRows.map { orderResource(it.value.id) }
        preparationResult("food.commercial_line.split", afterOrder, resultPortions)
    }
}
private val foodStockFramedKinds: Set<String> = setOf(LocalFoodFinancialProfileV1.COLLECTION,
    LocalFoodFinancialProfileV1.SALE, LocalFoodFinancialProfileV1.ENTITLEMENT, LocalFoodFinancialProfileV1.REFUND)
