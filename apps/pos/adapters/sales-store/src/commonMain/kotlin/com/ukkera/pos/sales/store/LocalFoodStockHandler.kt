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

/** Only finite food documents are buffered; physical inventory rows stay entirely in the sink. */
private class FoodStockWrites(private val view: CommandReadView, private val context: CommandContext,
    private val sink: StreamedCommandSink) {
    private val writes = CommerceWrites(view, context, sink)
    val foodAfter = linkedMapOf<AggregateKey, FoodEnvelopeV1>()
    val revisions = mutableListOf<LocalFoodStorageRevisionV1>()
    suspend fun food(kind: String, id: DomainId, body: FoodBodyV1, before: FoodRow?,
        schema: String = foodStockSchema(kind)): FoodEnvelopeV1 {
        check((before == null || before.row.key == AggregateKey(kind, id)) && foodStreamedSchema(kind, schema))
        val value = FoodEnvelopeV1(context.scope, kind, id, before?.row?.revision?.next() ?: Revision(1), context.operationId, body)
        requireFoodStoredEnvelope(value, schema)
        put(AggregateKey(kind, id), foodStoredEnvelopeBytes(value, schema), before?.row, schema)
        check(foodAfter.put(AggregateKey(kind, id), value) == null)
        return value
    }
    suspend fun financial(kind: String, id: DomainId, body: FoodFinancialBodyV1, before: FoodFinancialRow?, batches: List<FoodRow> = emptyList()) {
        val revision = before?.row?.revision?.next() ?: Revision(1)
        val encoded = when (body) {
            is FoodFinancialBodyV1.Collection -> FoodFinancialEncodedFrameV2(body.snapshot, body.sources)
            is FoodFinancialBodyV1.Sale -> FoodFinancialEncodedFrameV2(body.snapshot, body.sources)
            is FoodFinancialBodyV1.Entitlement -> FoodFinancialEncodedFrameV2(body.snapshot, body.sources)
            is FoodFinancialBodyV1.Refund -> FoodFinancialEncodedFrameV2(body.snapshot, body.sources)
            else -> null
        }
        val payload = if (encoded == null) {
            val value = FoodFinancialEnvelopeV1(context.scope, kind, id, revision, context.operationId, body)
            requireFoodFinancialEnvelope(value); localSalesEncode(value, FoodFinancialEnvelopeV1.serializer(), 65_536)
        } else {
            check(batches.size in 1..32 && batches.map { it.envelope.id }.distinct().size == batches.size)
            val originals = batches.map { batch -> FoodPriceBatch(batch.envelope.id, batch.row.digest,
                StoredPricingSnapshotCodec.decode((batch.envelope.body as FoodBodyV1.PriceBatch).quote)) }
            requireFoodFinancialEnvelope(FoodFinancialEnvelopeV1(context.scope, kind, id, revision, context.operationId, body, true, originals))
            val literals = listOf(encoded.document) + encoded.sources
            check(literals.size in 2..FoodFinancialFramesV2.MAX_SOURCES + 1)
            var total = 0L
            suspend fun leaf(index: Int, text: String): FoodStockLeafV2 {
                val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
                total += bytes.size; foodCapacity(total <= FoodFinancialFramesV2.MAX_LOGICAL_BYTES && bytes.isNotEmpty())
                val ids = mutableListOf<DomainId>(); var offset = 0
                while (offset < bytes.size) {
                    val chunkId = foodStockChunkId(context.operationId, kind, id, index, ids.size)
                    val chunk = StoredBytes(bytes.copyOfRange(offset, minOf(bytes.size, offset + FOOD_STOCK_CHUNK_V2)))
                    writes.put(AggregateChange(AggregateKey(LocalFoodFinancialProfileV1.FRAME, chunkId), null,
                        foodStockSchema(LocalFoodFinancialProfileV1.FRAME), chunk), null)
                    ids += chunkId; offset += chunk.size
                }
                return FoodStockLeafV2(bytes.size, sha256(bytes), ids)
            }
            val leaves = literals.mapIndexed { index, text -> leaf(index, text) }
            localSalesEncode(FoodStockDocumentV2(context.scope, kind, id, revision, context.operationId,
                batches.map { it.envelope.id }, leaves.first(), leaves.drop(1)), FoodStockDocumentV2.serializer(), 32_768)
        }
        put(AggregateKey(kind, id), payload, before?.row)
    }
    private suspend fun put(key: AggregateKey, payload: StoredBytes, before: StoredAggregate?,
        schema: String = foodStockSchema(key.kind)) {
        check(foodStreamedSchema(key.kind, schema))
        writes.put(AggregateChange(key, before?.revision, schema, payload), before)
        if (before == null) writes.claim(ClaimChange.Acquire(foodSourceClaim(key), key.id))
        revisions += LocalFoodStorageRevisionV1(key.kind, key.id, before?.revision?.next() ?: Revision(1))
    }
    suspend fun claim(key: ClaimKey, owner: DomainId) { check(view.claim(key) == null); writes.claim(ClaimChange.Acquire(key, owner)) }
    suspend fun jobs(jobs: List<JobIntent>) = writes.jobs(jobs)
    suspend fun finish(inventory: LocalStockRelationalTransaction, result: StoredBytes, resources: Set<RecoveryResourceKey>): StreamedMutationDecision.Apply {
        writes.resources(resources); emitCommerceRowResources(sink)
        return inventory.finish(result)
    }
    fun financialResult(code: String, id: DomainId, amount: Money? = null): StoredBytes = localSalesEncode(
        LocalFoodFinancialResultV1(code, id, revisions.toList(), amount), LocalFoodFinancialResultV1.serializer(), 16_384)
}

private class FoodQuotedCurrentOrder(val portions: List<FoodRow>, val batches: List<FoodRow>,
    val resources: Set<RecoveryResourceKey>)
private class FoodQuotedAddCapture(val prepared: PreparedFoodRecipeQuotationBatchV1,
    val resources: Set<RecoveryResourceKey>)

/** One actual authorized loan, one sink, one final kernel settlement for the whole operation. */
public class LocalFoodStockHandler(private val stock: LocalStockRepository, private val authority: LocalStockAuthorityReader,
    private val recipes: TransactionFoodStockSource,
    private val foodCheckRefusals: LocalFoodCheckRefusalSupport? = null) : MasterStreamingCommandHandler,
    LocalMasterRpcRetainedResultAccessProvider, LocalMasterRpcRetainedResultSourceAccessProvider {
    override val key: CommandKey = StockStreamingCommandsV2.FOOD
    override val writableKinds: Set<String> = (StockRelationalKindsV2.all - StockRelationalKindsV2.ACTIVATION) +
        (LocalFoodProfileV1.kinds - setOf(LocalFoodProfileV1.EVENT, LocalFoodProfileV1.BEFORE)) +
        FoodQuotationStorageV1.RECIPE_QUOTATION + foodFinancialDocumentKinds + LocalFoodFinancialProfileV1.FRAME
    override val claimNamespaces: Set<String> = LocalStockStoreProfile.inventoryClaimNamespaces +
        setOf(LocalFoodProfileV1.CLAIM, LocalFoodFinancialProfileV1.SOURCE_NAMESPACE)
    override fun normalize(input: StoredBytes): StoredBytes = LocalFoodStockCodecV2.normalize(input)
    override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean {
        if (profile != LocalMasterRpcWorkflowProfile.KITCHEN && profile != LocalMasterRpcWorkflowProfile.FOOD_CHECKS &&
            profile != LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL &&
            profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            return false
        if (normalize(normalized) != normalized) return false
        val request = LocalFoodStockCodecV2.decode(normalized)
        return when (profile) {
            LocalMasterRpcWorkflowProfile.FOOD_CHECKS -> request is LocalFoodStockRequestV2.ActivityProtected ||
                request is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd
            LocalMasterRpcWorkflowProfile.KITCHEN ->
                (request as? LocalFoodStockRequestV2.Preparation)?.request?.foodKitchenRpcStation() != null
            LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL -> request is LocalFoodStockRequestV2.Financial &&
                (request.request is LocalFoodFinancialRequestV1.BeginCollection ||
                    request.request is LocalFoodFinancialRequestV1.FinalizePaid)
            LocalMasterRpcWorkflowProfile.LAN_BUSINESS -> when (request) {
                is LocalFoodStockRequestV2.Preparation -> when (val inner = request.request) {
                    is LocalFoodRequestV1.Send, is LocalFoodRequestV1.Serve,
                    is LocalFoodRequestV1.Cancel, is LocalFoodRequestV1.DiscardStarted,
                    is LocalFoodRequestV1.EditServiceDetails -> true
                    is LocalFoodRequestV1.Station -> inner.action == LocalFoodStationActionV1.CONFIRM_UNSTARTED
                    else -> false
                }
                is LocalFoodStockRequestV2.Financial -> when (request.request) {
                    is LocalFoodFinancialRequestV1.SendReserved, is LocalFoodFinancialRequestV1.PaidPickup,
                    is LocalFoodFinancialRequestV1.CancelWholeUnsent, is LocalFoodFinancialRequestV1.CloseResolvedWork,
                    is LocalFoodFinancialRequestV1.RecordQualityClaim -> true
                    else -> false
                }
                is LocalFoodStockRequestV2.SplitCommercialLine -> true
                else -> false
            }
            else -> false
        }
    }
    override fun rpcRetainedResultRequirements(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes,
        context: CommandContext): List<AuthorizationRequirement> {
        check(profile == LocalMasterRpcWorkflowProfile.KITCHEN && context.key == key &&
            normalize(normalized) == normalized &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val preparation = checkNotNull(LocalFoodStockCodecV2.decode(normalized) as? LocalFoodStockRequestV2.Preparation)
        val station = checkNotNull(preparation.request.foodKitchenRpcStation())
        return listOf(foodKitchenRpcStationResultRequirement(station, context))
    }
    override suspend fun rpcRetainedResultRequirements(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes,
        view: CommandReadView, context: CommandContext): List<AuthorizationRequirement>? {
        if (profile == LocalMasterRpcWorkflowProfile.KITCHEN &&
            context.scope == view.scope && context.key == key && normalize(normalized) == normalized &&
            (LocalFoodStockCodecV2.decode(normalized) as? LocalFoodStockRequestV2.Preparation)?.request?.foodKitchenRpcStation() != null)
            return rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.KITCHEN, normalized, context)
        if ((profile != LocalMasterRpcWorkflowProfile.FOOD_CHECKS &&
                profile != LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL &&
                profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS) || context.key != key ||
            context.scope != view.scope || !supportsRpcWorkflow(profile, normalized) ||
            semanticDigest(context.scope, context.originalActorId, key, normalized) != context.semanticDigest) return null
        if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
            val request = LocalFoodStockCodecV2.decode(normalized)
            val admission = foodStockAdmission(request, foodReadView(commerceLoan(view, stock)), context)
            return listOf(
                salesAuthorizationRequirement(
                    admission.action,
                    context.scope,
                    admission.target,
                    admission.revision,
                    context.operationId,
                    context.semanticDigest,
                    admission.reason,
                    admission.owner,
                    admission.amount,
                ),
            )
        }
        if (profile == LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL)
            return foodCashFinancialRetainedStockRequirements(normalized, foodReadView(commerceLoan(view, stock)), context)
        // Original ownership is derived on this same writer loan. The context actor or
        // today's ORDER cannot substitute for the original Add BEFORE owner.
        return foodCheckRefusals?.retainedRequirements(normalized, foodReadView(commerceLoan(view, stock)), context)
    }
    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedStreamingMutation {
        check(context.scope == view.scope && context.key == key && semanticDigest(view.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalFoodStockCodecV2.decode(normalized)
        val preparationView = foodReadView(commerceLoan(view, stock))
        val admission = foodStockAdmission(request, preparationView, context)
        val requestedActivity = when (request) {
            is LocalFoodStockRequestV2.ActivityProtected -> request.request.activity
            is LocalFoodStockRequestV2.ActivityProtectedAdd ->
                (foodObserveRow(preparationView, LocalFoodProfileV1.ORDER, request.request.orderId)?.envelope?.body as? FoodBodyV1.Order)?.activity
            is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd ->
                (foodObserveRow(preparationView, LocalFoodProfileV1.ORDER, request.request.orderId)?.envelope?.body as? FoodBodyV1.Order)?.activity
            else -> null
        }
        val activity = requestedActivity?.let {
            try { recipes.prepareActivity(preparationView, it) }
            catch (_: LocalSalesSourceUnavailable) { null }
            catch (_: LocalStockHydrationCapacityUnavailable) { null }
            catch (rejected: LocalStockRejected) {
                if (rejected.failure.isStorageCorruption()) throw rejected
                null
            }
        }
        val quotationSource = recipes as? TransactionFoodRecipeQuotationVerificationSourceV1
        var refusalPreparationFailure: RuntimeException? = null
        val scalarRefusal = if (request !is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd || quotationSource != null) {
            try {
                foodCheckRefusals?.prepare(request, preparationView, context, activity)
            } catch (failure: SalesRuleViolation) { refusalPreparationFailure = failure; null }
              catch (failure: FoodCapacityExceeded) { refusalPreparationFailure = failure; null }
              catch (failure: LocalStockHydrationCapacityUnavailable) { refusalPreparationFailure = failure; null }
              catch (failure: LocalSalesSourceUnavailable) { refusalPreparationFailure = failure; null }
              catch (failure: LocalSalesWireCapacityExceeded) { refusalPreparationFailure = failure; null }
              catch (failure: LocalSalesQuoteUnavailable) { refusalPreparationFailure = failure; null }
              catch (failure: InventoryRejection) { refusalPreparationFailure = failure; null }
              catch (failure: LocalStockRejected) {
                  if (failure.failure.isStorageCorruption()) throw failure
                  refusalPreparationFailure = failure; null
              }
        } else null
        var quotationPreparationFailure: RuntimeException? = null
        var quotationUnavailable = request is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd && quotationSource == null
        val quotation = if (scalarRefusal == null && refusalPreparationFailure == null && request is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd &&
            activity?.sourceEnabled == true && quotationSource != null) {
            try {
                prepareQuotedAdd(request.request, preparationView, context, quotationSource).also {
                    if (it == null) quotationUnavailable = true
                }
            } catch (failure: SalesRuleViolation) { quotationPreparationFailure = failure; null }
            catch (failure: FoodCapacityExceeded) { quotationPreparationFailure = failure; null }
            catch (failure: LocalStockHydrationCapacityUnavailable) { quotationPreparationFailure = failure; null }
            catch (failure: LocalSalesSourceUnavailable) { quotationPreparationFailure = failure; null }
            catch (failure: LocalSalesWireCapacityExceeded) { quotationPreparationFailure = failure; null }
            catch (failure: LocalSalesQuoteUnavailable) { quotationPreparationFailure = failure; null }
            catch (failure: InventoryRejection) { quotationPreparationFailure = failure; null }
            catch (failure: LocalStockRejected) {
                if (failure.failure.isStorageCorruption()) throw failure
                quotationPreparationFailure = failure; null
            }
        } else null
        // Keep old normalized bytes recoverable, but do not create new unprotected drafts.
        val legacyQuotation = request is LocalFoodStockRequestV2.Preparation &&
            (request.request is LocalFoodRequestV1.Create || request.request is LocalFoodRequestV1.Add)
        // Rich preparation reads can refuse a target or reach a named finite-work
        // limit. Translate those only inside the authorized proposal, as before.
        var kitchenPreparationFailure: RuntimeException? = null
        val kitchen = try { foodStockKitchenExecutionAdmission(request, preparationView, recipes) }
        catch (failure: SalesRuleViolation) { kitchenPreparationFailure = failure; null }
        catch (failure: FoodCapacityExceeded) { kitchenPreparationFailure = failure; null }
        catch (failure: LocalStockHydrationCapacityUnavailable) { kitchenPreparationFailure = failure; null }
        catch (failure: LocalSalesWireCapacityExceeded) { kitchenPreparationFailure = failure; null }
        catch (failure: LocalSalesSourceUnavailable) { kitchenPreparationFailure = failure; null }
        catch (failure: LocalSalesQuoteUnavailable) { kitchenPreparationFailure = failure; null }
        catch (failure: InventoryRejection) { kitchenPreparationFailure = failure; null }
        catch (failure: LocalStockRejected) {
            if (failure.failure.isStorageCorruption()) throw failure
            kitchenPreparationFailure = failure; null
        }
        val restriction = if (request is LocalFoodStockRequestV2.CreateDraft || legacyQuotation || activity?.sourceEnabled == false ||
            ((request is LocalFoodStockRequestV2.ActivityProtectedAdd || request is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd) && requestedActivity == null) ||
            quotationUnavailable)
            PreparedMutationAdmissionRestriction.SOURCE_UNAVAILABLE
        else kitchen?.restriction
        return FoodStockPrepared(context, admission, request is LocalFoodStockRequestV2.Financial,
            activity?.recoveryResources.orEmpty() + kitchen?.resources.orEmpty() + quotation?.resources.orEmpty(), restriction,
            scalarRefusal) foodBody@ { command, at, sink ->
            if (scalarRefusal != null) {
                // Only these newly qualified scalar refusals run early. Current Master
                // authorization has already joined, and native sink/context, exact same-writer
                // sources/claims and enabled activity still qualify below. A proven rejection
                // cannot create or add work, so unrelated downstream inventory/recipe
                // preparation is unnecessary. Every other request keeps its original ordering.
                sink.requireContext(view.requireStockRelational(), context)
                val refusalLoan = FoodReadView(CommerceLoan(view, stock, sink))
                val captured = recipes.prepareActivity(refusalLoan, checkNotNull(requestedActivity))
                check(captured.sourceEnabled && captured.recoveryResources == checkNotNull(activity).recoveryResources)
                return@foodBody scalarRefusal.decide(refusalLoan, context, captured)
            }
            refusalPreparationFailure?.let { throw it }
            quotationPreparationFailure?.let { throw it }
            kitchenPreparationFailure?.let { throw it }
            sink.requireContext(view.requireStockRelational(), context)
            val loan = FoodReadView(CommerceLoan(view, stock, sink))
            // The first read admits resources; this genuine sink-bearing read retains originals.
            val capturedActivity = requestedActivity?.let { selectedActivity ->
                recipes.prepareActivity(loan, selectedActivity).also {
                    check(it.sourceEnabled && it.recoveryResources == checkNotNull(activity).recoveryResources)
                }
            }
            val inventory = stock.streamRelational(loan, context, sink, authority, at)
            val writes = FoodStockWrites(loan, context, sink)
            loan.withRelationalStockOriginals {
                inventory.withCompletedProducerProof {
                    when (request) {
                        is LocalFoodStockRequestV2.ActivityProtected -> createDraft(request.request, loan, context, inventory, writes,
                            checkNotNull(capturedActivity).recoveryResources)
                        is LocalFoodStockRequestV2.ActivityProtectedAdd -> createOrAdd(request.request, loan, context, at, inventory, writes,
                            checkNotNull(capturedActivity).recoveryResources)
                        is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd -> createQuotedAdd(request.request, loan, context, at, inventory, writes,
                            checkNotNull(capturedActivity).recoveryResources, checkNotNull(quotationSource), checkNotNull(quotation))
                        is LocalFoodStockRequestV2.CreateDraft -> error("food.stock.legacy_draft_requires_original")
                        is LocalFoodStockRequestV2.Preparation -> when (val selected = request.request) {
                            is LocalFoodRequestV1.Create -> error("food.stock.legacy_quote_requires_original")
                            is LocalFoodRequestV1.Add -> error("food.stock.legacy_add_requires_original")
                            is LocalFoodRequestV1.EditServiceDetails -> editServiceDetails(selected, loan, context, inventory, writes)
                            is LocalFoodRequestV1.Send -> sendUncollected(selected, loan, context, at, inventory, writes,
                                checkNotNull(kitchen?.binding))
                            else -> changePortion(selected, loan, context, at, inventory, writes)
                        }
                        is LocalFoodStockRequestV2.Financial -> when (val selected = request.request) {
                            is LocalFoodFinancialRequestV1.BeginCollection -> begin(selected, loan, context, command, at, inventory, writes,
                                checkNotNull(kitchen?.binding))
                            is LocalFoodFinancialRequestV1.FinalizePaid -> finalize(selected, loan, context, command, inventory, writes)
                            is LocalFoodFinancialRequestV1.SendReserved -> sendReserved(selected, loan, context, at, inventory, writes)
                            is LocalFoodFinancialRequestV1.PaidPickup -> pickup(selected, loan, context, at, inventory, writes)
                            is LocalFoodFinancialRequestV1.CancelWholeUnsent -> cancel(selected, loan, context, command, at, inventory, writes)
                            is LocalFoodFinancialRequestV1.CloseResolvedWork -> close(selected, loan, context, inventory, writes)
                            is LocalFoodFinancialRequestV1.RecordQualityClaim -> claim(selected, loan, context, at, inventory, writes)
                            else -> error("food.stock.physical_admission_not_installed")
                        }
                        is LocalFoodStockRequestV2.SplitCommercialLine -> splitCommercialLine(request, loan, context, inventory, writes)
                    }
                }
            }
        }
    }

    private suspend fun createDraft(request: LocalFoodDraftCreateV1, view: CommandReadView, context: CommandContext,
        inventory: LocalStockRelationalTransaction, writes: FoodStockWrites,
        activityResources: Set<RecoveryResourceKey>): StreamedMutationDecision {
        foodFinancialRule(foodRead(view, LocalFoodProfileV1.ORDER, request.orderId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        val owner = foodOpenOwnerIndex(view, context.originalActorId)
        val admission = foodWorkAdmission(view, context.originalActorId)
        if (!admission.sourcePresent) {
            return StreamedMutationDecision.Reject("food.stock.unavailable",
                localSalesEncode(LocalFoodResultV1("food.stock.unavailable", null, null), LocalFoodResultV1.serializer()))
        }
        foodFinancialRule(admission.accepting, SalesRule.CLOSING_BLOCKED)
        val priorIds = foodOpenOrderIds(owner)
        foodFinancialRule(request.orderId !in priorIds, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        foodCapacity(priorIds.size < LocalFoodProfileV1.MAX_ACTIVE_INDEX)
        val after = writes.food(LocalFoodProfileV1.ORDER, request.orderId,
            FoodBodyV1.Order(context.originalActorId, context.originalActorId, request.activity, request.service,
                emptyList(), emptyList(), Money(Currency.EGP, 0), deliveryDetails = request.deliveryDetails),
            null, LocalFoodDraftProfileV1.ORDER_SCHEMA)
        writes.food(LocalFoodProfileV1.OWNER_INDEX, context.originalActorId,
            FoodBodyV1.OwnerIndex(priorIds + request.orderId), owner)
        return writes.finish(inventory, localSalesEncode(foodResult(LocalFoodDraftProfileV1.CREATED, after), LocalFoodResultV1.serializer()),
            setOf(orderResource(request.orderId), orderResource(context.originalActorId)) + admission.resources +
                foodActorResource(context.originalActorId) + activityResources)
    }

    private suspend fun editServiceDetails(request: LocalFoodRequestV1.EditServiceDetails, view: CommandReadView,
        context: CommandContext, inventory: LocalStockRelationalTransaction, writes: FoodStockWrites): StreamedMutationDecision {
        val order = foodOrder(view, request.orderId)
        foodFinancialOwner(context, order, request.expectedOrderRevision)
        val after = writes.food(LocalFoodProfileV1.ORDER, request.orderId, order.value.copy(
            service = order.value.service.copy(reference = request.reference, seatNote = request.seatNote)), order.order,
            if (order.order.row.schema == LocalFoodDraftProfileV1.ORDER_SCHEMA) LocalFoodDraftProfileV1.ORDER_SCHEMA else foodStockSchema(LocalFoodProfileV1.ORDER))
        return writes.finish(inventory, localSalesEncode(foodResult(foodResultCode(request), after), LocalFoodResultV1.serializer()),
            foodResources(order) + foodActorResource(context.originalActorId))
    }

    private suspend fun quotedCurrentOrder(view: CommandReadView, order: FoodOrderCut,
        source: TransactionFoodRecipeQuotationVerificationSourceV1): FoodQuotedCurrentOrder {
        val originalMembers = foodOriginalQuotationPortions(view, order, recipes, quotationSource = source)
        val byId = originalMembers.associateBy { it.portion.envelope.id }
        check(byId.size == originalMembers.size)
        val portions = order.value.portionIds.map { id -> byId[id]?.portion ?: foodPortion(view, order, id, recipes) }
        val batches = order.value.batchIds.map { id -> foodRead(view, LocalFoodProfileV1.PRICE_BATCH, id)
            ?: error("food.quotation.price_batch_missing") }
        requireFoodQuotedOrderCommercial(order.order.envelope, portions.map { it.envelope }, batches.map { it.envelope })
        return FoodQuotedCurrentOrder(portions, batches, foodResources(order, portions) + originalMembers.flatMap { it.resources })
    }

    private suspend fun prepareQuotedAdd(request: LocalFoodRequestV1.Add, view: CommandReadView,
        context: CommandContext, source: TransactionFoodRecipeQuotationVerificationSourceV1): FoodQuotedAddCapture? {
        val order = foodOrder(view, request.orderId)
        foodFinancialOwner(context, order, request.expectedOrderRevision)
        foodFinancialRule(order.value.financialCollectionId == null, SalesRule.PAYABLE_LOCKED)
        val admission = foodWorkAdmission(view, context.originalActorId)
        if (!admission.sourcePresent) return null
        foodFinancialRule(admission.accepting, SalesRule.CLOSING_BLOCKED)
        foodCapacity(order.value.portionIds.size + request.portions.size <= LocalFoodProfileV1.MAX_ORDER_PORTIONS)
        val prior = quotedCurrentOrder(view, order, source)
        for (selection in request.portions) foodFinancialRule(
            foodRead(view, LocalFoodProfileV1.PORTION, selection.portionId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        val batchId = DomainId(context.operationId.value)
        foodFinancialRule(foodRead(view, LocalFoodProfileV1.PRICE_BATCH, batchId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        val prepared = source.prepareQuotation(view, order.value.activity, order.value.service,
            request.expectedCatalogRevision, request.portions) ?: return null
        check(prepared.scope == context.scope)
        return FoodQuotedAddCapture(prepared, prior.resources + admission.resources + prepared.recoveryResources +
            orderResource(batchId) + request.portions.map { orderResource(it.portionId) })
    }

    private suspend fun createQuotedAdd(request: LocalFoodRequestV1.Add, view: CommandReadView, context: CommandContext,
        at: UtcInstant, inventory: LocalStockRelationalTransaction, writes: FoodStockWrites,
        activityResources: Set<RecoveryResourceKey>, source: TransactionFoodRecipeQuotationVerificationSourceV1,
        admission: FoodQuotedAddCapture): StreamedMutationDecision {
        // This is the real sink-bearing source loan; the earlier observation is not authority.
        val captured = prepareQuotedAdd(request, view, context, source)
            ?: throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR)
        check(captured.resources == admission.resources)
        val order = foodOrder(view, request.orderId)
        foodFinancialOwner(context, order, request.expectedOrderRevision)
        foodFinancialRule(order.value.financialCollectionId == null, SalesRule.PAYABLE_LOCKED)
        val batchId = DomainId(context.operationId.value)
        val quoted = captured.prepared.quote(batchId, at)
        requireSameFoodQuotationBatch(admission.prepared.quote(batchId, at), quoted)
        val orderedIds = request.portions.map { it.portionId }.sortedBy { it.value }
        check(quoted.quote.snapshotId == batchId && quoted.quote.revision == Revision(0) &&
            quoted.quotations.map { it.portionId } == orderedIds &&
            quoted.quote.lines.map { it.portionId } == orderedIds)
        val quotationByPortion = quoted.quotations.associateBy { it.portionId }
        val priceBody = FoodBodyV1.PriceBatch(request.orderId, StoredPricingSnapshotCodec.encode(quoted.quote), quoted.priceSources)
        val price = FoodEnvelopeV1(context.scope, LocalFoodProfileV1.PRICE_BATCH, batchId, Revision(1), context.operationId, priceBody)
        val quotations = request.portions.map { selection ->
            val quotation = quotationByPortion.getValue(selection.portionId)
            foodFinancialRule(foodRead(view, FoodQuotationStorageV1.RECIPE_QUOTATION, quotation.quotationId) == null,
                SalesRule.DUPLICATE_SOURCE_ALLOCATION)
            FoodEnvelopeV1(context.scope, FoodQuotationStorageV1.RECIPE_QUOTATION, quotation.quotationId, Revision(1),
                context.operationId, FoodBodyV1.RecipeQuotation(request.orderId, batchId, quotation))
        }
        val portions = request.portions.map { selection ->
            val quotation = quotationByPortion.getValue(selection.portionId)
            FoodEnvelopeV1(context.scope, LocalFoodProfileV1.PORTION, selection.portionId, Revision(1), context.operationId,
                FoodBodyV1.QuotedPortion(request.orderId, selection, batchId, quotation.quotationId,
                    FoodPreparationState(selection.portionId, Revision(0), FoodPreparationStatus.NOT_SENT)))
        }
        val body = order.value.copy(portionIds = order.value.portionIds + orderedIds,
            batchIds = order.value.batchIds + batchId, originalQuotedTotal = order.value.originalQuotedTotal + quoted.quote.payable)
        val after = FoodEnvelopeV1(context.scope, LocalFoodProfileV1.ORDER, request.orderId,
            order.order.row.revision.next(), context.operationId, body)
        val portionById = portions.associateBy { it.id }
        val quotationEnvelopeByPortion = quotations.associateBy { (it.body as FoodBodyV1.RecipeQuotation).quotation.portionId }
        requireSameFoodQuotationBatch(quoted, foodQuotationBatch(after,
            orderedIds.map { portionById.getValue(it) },
            orderedIds.map { quotationEnvelopeByPortion.getValue(it) },
            price))
        // Bound/canonical encoding is established for the entire finite write set before emitting it.
        foodStoredEnvelopeBytes(price, foodStockSchema(price.kind))
        quotations.forEach { foodStoredEnvelopeBytes(it, FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA) }
        portions.forEach { foodStoredEnvelopeBytes(it, FoodQuotationStorageV1.QUOTED_PORTION_SCHEMA) }
        foodStoredEnvelopeBytes(after, foodStockSchema(after.kind))
        writes.food(price.kind, price.id, priceBody, null)
        for (index in portions.indices) {
            val quotation = quotations[index]
            val portion = portions[index]
            writes.food(quotation.kind, quotation.id, quotation.body, null, FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA)
            writes.food(portion.kind, portion.id, portion.body, null, FoodQuotationStorageV1.QUOTED_PORTION_SCHEMA)
        }
        val saved = writes.food(after.kind, after.id, body, order.order)
        val quotationResources = portions.indices.flatMap { foodQuotationResources(portions[it], quotations[it], price) }.toSet()
        return writes.finish(inventory, localSalesEncode(foodResult(foodResultCode(request), saved, portions), LocalFoodResultV1.serializer()),
            captured.resources + activityResources + quotationResources + foodActorResource(context.originalActorId))
    }

    private suspend fun createOrAdd(request: LocalFoodRequestV1, view: CommandReadView, context: CommandContext, at: UtcInstant,
        inventory: LocalStockRelationalTransaction, writes: FoodStockWrites,
        activityResources: Set<RecoveryResourceKey> = emptySet()): StreamedMutationDecision {
        val creating = request is LocalFoodRequestV1.Create
        val orderId = request.foodOrderId()
        val order = if (creating) null else foodOrder(view, orderId)
        if (order != null) {
            foodFinancialOwner(context, order, request.foodOrderRevision())
            foodFinancialRule(order.value.financialCollectionId == null, SalesRule.PAYABLE_LOCKED)
        } else foodFinancialRule(foodRead(view, LocalFoodProfileV1.ORDER, orderId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        val owner = order?.ownerIndex ?: foodOpenOwnerIndex(view, context.originalActorId)
        val admission = foodWorkAdmission(view, context.originalActorId)
        if (!admission.sourcePresent) {
            return StreamedMutationDecision.Reject("food.stock.unavailable",
                localSalesEncode(LocalFoodResultV1("food.stock.unavailable", null, null), LocalFoodResultV1.serializer()))
        }
        foodFinancialRule(admission.accepting, SalesRule.CLOSING_BLOCKED)
        val selections = when (request) { is LocalFoodRequestV1.Create -> request.portions; is LocalFoodRequestV1.Add -> request.portions; else -> error("food.stock.create_or_add") }
        foodCapacity((order?.value?.portionIds?.size ?: 0) + selections.size <= LocalFoodProfileV1.MAX_ORDER_PORTIONS)
        if (creating) foodCapacity(foodOpenOrderIds(owner).size < LocalFoodProfileV1.MAX_ACTIVE_INDEX)
        for (selection in selections) foodFinancialRule(foodRead(view, LocalFoodProfileV1.PORTION, selection.portionId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        val batchId = DomainId(context.operationId.value)
        check(foodRead(view, LocalFoodProfileV1.PRICE_BATCH, batchId) == null)
        val activity = if (request is LocalFoodRequestV1.Create) request.activity else checkNotNull(order).value.activity
        val service = if (request is LocalFoodRequestV1.Create) request.service else checkNotNull(order).value.service
        val catalogRevision = if (request is LocalFoodRequestV1.Create) request.expectedCatalogRevision else (request as LocalFoodRequestV1.Add).expectedCatalogRevision
        val prepared = recipes.prepare(view, activity, service, catalogRevision, selections)
            ?: throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR)
        check(prepared.scope == context.scope)
        val orderedIds = selections.map { it.portionId }.sortedBy { it.value }
        val quoted = prepared.quote(batchId, at)
        check(quoted.quote.snapshotId == batchId && quoted.quote.revision == Revision(0) && quoted.snapshots.map { it.portionId } == selections.map { it.portionId } &&
            quoted.quote.lines.map { it.portionId } == orderedIds)
        writes.food(LocalFoodProfileV1.PRICE_BATCH, batchId,
            FoodBodyV1.PriceBatch(orderId, StoredPricingSnapshotCodec.encode(quoted.quote), quoted.priceSources), null)
        val portions = selections.zip(quoted.snapshots).map { (selection, snapshot) -> writes.food(LocalFoodProfileV1.PORTION, selection.portionId,
            FoodBodyV1.Portion(orderId, selection, batchId, snapshot, FoodPreparationState(selection.portionId, Revision(0), FoodPreparationStatus.NOT_SENT)), null) }
        val body = order?.value?.let { it.copy(portionIds = it.portionIds + orderedIds, batchIds = it.batchIds + batchId,
            originalQuotedTotal = it.originalQuotedTotal + quoted.quote.payable) }
            ?: FoodBodyV1.Order(context.originalActorId, context.originalActorId, activity, service, orderedIds, listOf(batchId), quoted.quote.payable)
        val after = writes.food(LocalFoodProfileV1.ORDER, orderId, body, order?.order)
        if (creating) writes.food(LocalFoodProfileV1.OWNER_INDEX, context.originalActorId,
            FoodBodyV1.OwnerIndex(foodOpenOrderIds(owner) + orderId), owner)
        val resources = (order?.let { foodResources(it) } ?: setOf(orderResource(orderId), orderResource(context.originalActorId))) +
            admission.resources + prepared.recoveryResources + activityResources + orderResource(batchId) +
                selections.map { orderResource(it.portionId) } + foodActorResource(context.originalActorId)
        return writes.finish(inventory, localSalesEncode(foodResult(foodResultCode(request), after, portions), LocalFoodResultV1.serializer()), resources)
    }

    private suspend fun begin(request: LocalFoodFinancialRequestV1.BeginCollection, view: CommandReadView, context: CommandContext,
        command: SalesCommand, at: UtcInstant, inventory: LocalStockRelationalTransaction, writes: FoodStockWrites,
        preparation: FoodQuotationBindingPreparation): StreamedMutationDecision {
        val order = foodOrder(view, request.orderId)
        foodFinancialOwner(context, order, request.expectedOrderRevision)
        foodFinancialRule(order.order.row.schema != LocalFoodDraftProfileV1.ORDER_SCHEMA, SalesRule.INVALID_STATE)
        foodFinancialRule(order.value.financialCollectionId == null, SalesRule.PAYABLE_LOCKED)
        val binding = foodPrepareQuotationBinding(view, recipes, order, order.value.portionIds, wholeOrder = true)
        foodFinancialRule(binding.restriction == null, SalesRule.UNSUPPORTED_STOCK_TIMING)
        preparation.requireMatches(binding)
        val portions = binding.members
        val batches = order.value.batchIds.map { foodRead(view, LocalFoodProfileV1.PRICE_BATCH, it) ?: error("food.stock.price_missing") }
        val quote = foodFinancialQuote(request.orderId, batches.map { it.envelope })
        check(quote.portionIds == order.value.portionIds && quote.payable == order.value.originalQuotedTotal)
        foodFinancialRule(portions.none { it.requireRouted().preparation.status in foodChargeDecisionStates }, SalesRule.INVALID_STATE)
        if (!localCashSessionSourcePresent(view, request.sessionId)) {
            return StreamedMutationDecision.Reject("food.stock.unavailable",
                localSalesEncode(LocalFoodFinancialResultV1("food.stock.unavailable", null), LocalFoodFinancialResultV1.serializer(), 16_384))
        }
        val cash = LocalSalesStorage.cash(view, request.sessionId)
        foodFinancialRule(foodFinancialRead(view, LocalFoodFinancialProfileV1.COLLECTION, request.collectionId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        // Only literal routed before rows can carry prior stock. A quoted before is never replaced
        // with a fabricated routed FoodRow to make this native current proof accept it.
        foodFinancialRelationalStock(view, stock, inventory.observations(), binding.before.filter {
            it.envelope.body is FoodBodyV1.Portion
        })
        val unsent = portions.filter { it.requireRouted().preparation.status == FoodPreparationStatus.NOT_SENT }
        for (member in unsent) foodFinancialRule(recipes.currentForSend(view, member.requireRouted().recipe), SalesRule.UNSUPPORTED_STOCK_TIMING)
        val links = portions.map { member ->
            val p = member.requireRouted(); val id = member.before.envelope.id
            FoodFinancialPortion(id, p.priceBatchId, p.recipe.snapshotId, p.selection.quantity, foodReservationId(id),
                if (p.preparation.issueId == null) FoodStockOrigin.RESERVED_FOR_COLLECTION else FoodStockOrigin.ISSUED_BEFORE_COLLECTION, p.preparation.issueId)
        }
        val collection = FoodCollections.begin(command, context.scope, request.orderId, request.expectedOrderRevision,
            order.value.creatorId, order.value.ownerId, cash.session.value, request.expectedSessionRevision, request.collectionId, quote, links)
        val demands = unsent.map { member -> foodDemand(member.requireRouted(),
            foodFinancialStockBinding(collection), request.orderId, request.expectedOrderRevision) }
        val authorityResources = recipes.observeReservationAuthority(view, demands.flatMap { it.lines })
        if (demands.isNotEmpty()) withoutCommerceSourceCapture(view) { inventory.reserveFoodBeforeCollection(demands) }
        // Every unsent portion remains independently reserved. No selected-subset or split commit.
        for (member in unsent) check(inventory.plannedReservation(foodReservationId(member.before.envelope.id)).let {
            it.status == ReservationStatus.RESERVED && it.binding == foodFinancialStockBinding(collection) && it.expiresAtEpochMillis == null
        })
        val bindingResources = mutableSetOf<RecoveryResourceKey>()
        for (member in portions.filter { it.bindsQuotation }) {
            val p = member.requireRouted()
            // One real schema transition. NOT_SENT keeps no issue/tasks; the collection pins
            // the genuine reservation separately until SendReserved issues that allocation.
            val after = writes.food(LocalFoodProfileV1.PORTION, member.before.envelope.id,
                p.copy(preparation = p.preparation.copy(revision = p.preparation.revision.next())), member.before)
            bindingResources += member.afterResources(after)
        }
        writes.food(LocalFoodProfileV1.ORDER, request.orderId, order.value.copy(financialCollectionId = collection.id), order.order)
        writes.financial(LocalFoodFinancialProfileV1.COLLECTION, collection.id,
            FoodFinancialBodyV1.Collection(foodFinancialNewSnapshot { FoodFinancialFramesV2.encodeCollection(collection) }), null, batches)
        return writes.finish(inventory, writes.financialResult("food.collection.locked", collection.id, quote.payable),
            binding.resources + bindingResources + cashResources(cash) + orderResource(collection.id) +
                authorityResources + foodActorResource(context.originalActorId))
    }

    private suspend fun finalize(request: LocalFoodFinancialRequestV1.FinalizePaid, view: CommandReadView, context: CommandContext,
        command: SalesCommand, inventory: LocalStockRelationalTransaction, writes: FoodStockWrites): StreamedMutationDecision {
        val cut = foodFinancialCollectionCut(view, request.collectionId, recipes)
        foodFinancialRelationalStock(view, stock, inventory.observations(), cut.portions, cut.value)
        foodFinancialRule(cut.value.currentOwnerId == context.originalActorId && cut.order.value.ownerId == context.originalActorId, SalesRule.OWNER_REQUIRED)
        foodFinancialRule(cut.portions.none { (it.envelope.body as FoodBodyV1.Portion).preparation.status in foodChargeDecisionStates }, SalesRule.INVALID_STATE)
        foodFinancialRule(foodFinancialRead(view, LocalFoodFinancialProfileV1.SALE, request.saleId) == null &&
            foodFinancialRead(view, LocalFoodFinancialProfileV1.ENTITLEMENT, request.saleId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        val after = FoodCollections.finalize(command, cut.value, request.expectedCollectionRevision, request.saleId)
        writes.financial(LocalFoodFinancialProfileV1.COLLECTION, cut.value.id,
            FoodFinancialBodyV1.Collection(foodFinancialNewSnapshot { FoodFinancialFramesV2.encodeCollection(after.collection) }), cut.row, cut.batches)
        writes.financial(LocalFoodFinancialProfileV1.SALE, request.saleId,
            FoodFinancialBodyV1.Sale(foodFinancialNewSnapshot { FoodFinancialFramesV2.encodeSale(after.sale) }), null, cut.batches)
        writes.financial(LocalFoodFinancialProfileV1.ENTITLEMENT, request.saleId,
            FoodFinancialBodyV1.Entitlement(foodFinancialNewSnapshot { FoodFinancialFramesV2.encodeEntitlement(after.entitlement) }), null, cut.batches)
        // Existing exact payment coverage only. No cash, new tender observation, stock issue or fulfillment.
        return writes.finish(inventory, writes.financialResult("food.sale.finalized", request.saleId, after.sale.quote.payable),
            foodFinancialResources(cut) + entitlementResource(request.saleId) + foodActorResource(context.originalActorId))
    }

    private suspend fun sendUncollected(request: LocalFoodRequestV1.Send, view: CommandReadView, context: CommandContext, at: UtcInstant,
        inventory: LocalStockRelationalTransaction, writes: FoodStockWrites,
        preparation: FoodQuotationBindingPreparation): StreamedMutationDecision {
        val order = foodOrder(view, request.orderId)
        foodFinancialOwner(context, order, request.expectedOrderRevision)
        foodFinancialRule(order.order.row.schema != LocalFoodDraftProfileV1.ORDER_SCHEMA, SalesRule.INVALID_STATE)
        foodFinancialRule(order.value.financialCollectionId == null, SalesRule.PAYABLE_LOCKED)
        foodFinancialRule(request.portionIds.all { it in order.value.portionIds }, SalesRule.INVALID_STATE)
        val selected = foodPrepareQuotationBinding(view, recipes, order, request.portionIds, wholeOrder = false)
        foodFinancialRule(selected.restriction == null, SalesRule.UNSUPPORTED_STOCK_TIMING)
        preparation.requireMatches(selected)
        for (member in selected.members) {
            val p = member.requireRouted()
            foodFinancialRule(p.preparation.status == FoodPreparationStatus.NOT_SENT && recipes.currentForSend(view, p.recipe), SalesRule.INVALID_STATE)
        }
        val binding = CollectionBinding(request.orderId, request.expectedOrderRevision, foodStockContextId(request.orderId),
            context.originalActorId, CollectionExposure.UNCOLLECTED)
        val demands = selected.members.map { foodDemand(it.requireRouted(), binding, request.orderId, request.expectedOrderRevision) }
        val authorityResources = recipes.observeReservationAuthority(view, demands.flatMap { it.lines })
        withoutCommerceSourceCapture(view) { inventory.reserveUncollectedFood(demands) }
        val changed = sendSelected(selected.before, null, view, context, at, inventory, writes,
            selected.members.map { it.requireRouted() })
        writeFoodStations(view, writes, changed.map { it.body as FoodBodyV1.Portion }, true)
        val after = writes.food(LocalFoodProfileV1.ORDER, request.orderId, order.value, order.order)
        writes.jobs(changed.flatMap { foodDeliveryJobs(order.value, it.body as FoodBodyV1.Portion, "PREPARE") })
        return writes.finish(inventory, localSalesEncode(foodResult("food.sent", after, changed), LocalFoodResultV1.serializer()),
            selected.resources + selected.members.zip(changed).flatMap { (member, after) -> member.afterResources(after) } +
                foodSendResources(changed) + authorityResources + foodActorResource(context.originalActorId))
    }
    private suspend fun sendReserved(request: LocalFoodFinancialRequestV1.SendReserved, view: CommandReadView, context: CommandContext,
        at: UtcInstant, inventory: LocalStockRelationalTransaction, writes: FoodStockWrites): StreamedMutationDecision {
        val cut = foodFinancialCollectionCut(view, request.collectionId, recipes)
        foodFinancialOwner(context, cut.order, request.expectedOrderRevision)
        foodFinancialRule(cut.value.orderId == request.orderId && cut.value.revision == request.expectedCollectionRevision &&
            cut.value.cancellationRefundId == null, SalesRule.REVISION_CONFLICT)
        foodFinancialRelationalStock(view, stock, inventory.observations(), cut.portions, cut.value)
        foodFinancialRule(request.portionIds.all { id -> cut.portions.any { it.envelope.id == id } }, SalesRule.INVALID_STATE)
        val selected = request.portionIds.map { id -> cut.portions.single { it.envelope.id == id } }
        for (row in selected) {
            val p = row.envelope.body as FoodBodyV1.Portion
            foodFinancialRule(p.preparation.status == FoodPreparationStatus.NOT_SENT &&
                cut.value.portions.single { it.portionId == row.envelope.id }.stockOrigin == FoodStockOrigin.RESERVED_FOR_COLLECTION &&
                recipes.currentForSend(view, p.recipe), SalesRule.INVALID_STATE)
        }
        val changed = sendSelected(selected, cut.value.id, view, context, at, inventory, writes)
        writeFoodStations(view, writes, changed.map { it.body as FoodBodyV1.Portion }, true)
        writes.food(LocalFoodProfileV1.ORDER, request.orderId, cut.order.value, cut.order.order)
        writes.jobs(changed.flatMap { foodDeliveryJobs(cut.order.value, it.body as FoodBodyV1.Portion, "PREPARE") })
        return writes.finish(inventory, writes.financialResult("food.reserved.sent", request.orderId),
            foodFinancialResources(cut) + foodSendResources(changed) + foodActorResource(context.originalActorId))
    }
    private suspend fun sendSelected(selected: List<FoodRow>, collectionId: DomainId?, view: CommandReadView, context: CommandContext,
        at: UtcInstant, inventory: LocalStockRelationalTransaction, writes: FoodStockWrites,
        routed: List<FoodBodyV1.Portion> = selected.map { it.envelope.body as FoodBodyV1.Portion }): List<FoodEnvelopeV1> {
        check(routed.size == selected.size)
        return selected.mapIndexed { index, row ->
            val p = routed[index]
            check(p.selection.portionId == row.envelope.id)
            val reservation = inventory.plannedReservation(foodReservationId(row.envelope.id))
            inventory.issueReserved(LocalStockReservedIssue(reservation.id, reservation.revision, foodIssueId(row.envelope.id), ValueIssuePurpose.DIRECT_RECIPE,
                RecipeIssueRequest(p.recipe.snapshotId, p.recipe.routes.map { it.stationId })))
            val tasks = p.recipe.routes.map { FoodStationTask(foodTaskId(row.envelope.id, it.stationId), it.stationId, it.mode, FoodStationStatus.QUEUED) }
            for (task in tasks) writes.claim(LocalFoodProfileV1.claim("task", task.taskId), p.orderId)
            val next = FoodPreparation.sent(p.preparation, p.preparation.revision, reservation.id, foodIssueId(row.envelope.id), tasks, at)
            writes.food(LocalFoodProfileV1.PORTION, row.envelope.id, p.copy(preparation = next, originalIssue = null,
                financialCollectionId = collectionId, normalizedIssue = foodIssueReference(context, inventory.plannedIssue(foodIssueId(row.envelope.id)))), row)
        }
    }

    private suspend fun changePortion(request: LocalFoodRequestV1, view: CommandReadView, context: CommandContext, at: UtcInstant,
        inventory: LocalStockRelationalTransaction, writes: FoodStockWrites): StreamedMutationDecision {
        val order = foodOrder(view, request.foodOrderId())
        foodFinancialRule(order.order.envelope.revision == request.foodOrderRevision(), SalesRule.REVISION_CONFLICT)
        val stationAction = request is LocalFoodRequestV1.Station || request is LocalFoodRequestV1.DiscardStarted
        if (!stationAction) foodFinancialOwner(context, order, request.foodOrderRevision())
        foodFinancialRule(order.order.row.schema != LocalFoodDraftProfileV1.ORDER_SCHEMA, SalesRule.INVALID_STATE)
        foodFinancialRule(request.foodPortionId() in order.value.portionIds, SalesRule.INVALID_STATE)
        val observed = foodRead(view, LocalFoodProfileV1.PORTION, request.foodPortionId()) ?: error("food.portion_missing")
        if (observed.envelope.body is FoodBodyV1.QuotedPortion) {
            if (request !is LocalFoodRequestV1.Cancel) throw SalesRuleViolation(SalesRule.INVALID_STATE)
            return cancelQuotedPortion(request, view, context, at, inventory, writes, order)
        }
        val row = foodPortion(view, order, request.foodPortionId(), recipes)
        val p = row.envelope.body as FoodBodyV1.Portion
        val confirming = request is LocalFoodRequestV1.Station && request.action == LocalFoodStationActionV1.CONFIRM_UNSTARTED
        val financial = if (confirming) foodKitchenFinancialCut(view, order, recipes) else null
        val current = foodFinancialRelationalStock(view, stock, inventory.observations(), listOf(row), financial?.value)
        val before = p.preparation
        foodFinancialRule(before.revision == request.foodPortionRevision(), SalesRule.REVISION_CONFLICT)
        if (request is LocalFoodRequestV1.Cancel && before.status == FoodPreparationStatus.NOT_SENT)
            foodFinancialRule(order.value.financialCollectionId == null, SalesRule.PAYABLE_LOCKED)
        val next = when (request) {
            is LocalFoodRequestV1.Station -> {
                foodFinancialRule(before.tasks.any { it.stationId == request.stationId }, SalesRule.PERMISSION_DENIED)
                when (request.action) {
                    LocalFoodStationActionV1.START -> {
                        val value = FoodPreparation.start(before, request.expectedPortionRevision, request.stationId, at)
                        val issue = current.issues.getValue(checkNotNull(before.issueId))
                        inventory.acknowledgeKitchenStart(issue.id, issue.revision, request.stationId); value
                    }
                    LocalFoodStationActionV1.READY -> FoodPreparation.ready(before, request.expectedPortionRevision, request.stationId, at)
                    LocalFoodStationActionV1.CONFIRM_UNSTARTED -> {
                        requireFoodKitchenTaskSources(p) { view.claim(it) }
                        val value = FoodPreparation.confirmUnstarted(before, request.expectedPortionRevision, request.stationId,
                            checkNotNull(request.confirmationId), context.originalActorId, checkNotNull(request.returnDisposition), at)
                        writes.claim(LocalFoodProfileV1.claim("confirmation", checkNotNull(request.confirmationId)), row.envelope.id)
                        if (value.status == FoodPreparationStatus.CANCELLED_BEFORE_START) {
                            val issue = current.issues.getValue(checkNotNull(before.issueId))
                            inventory.restoreRecipeBeforeStart(foodKitchenRestoration(context.operationId, p, value, issue))
                        }
                        value
                    }
                }
            }
            is LocalFoodRequestV1.Cancel -> FoodPreparation.requestCancellation(before, request.expectedPortionRevision, request.reasonId, at)
            is LocalFoodRequestV1.DiscardStarted -> {
                foodFinancialRule(before.tasks.any { it.stationId == request.stationId }, SalesRule.PERMISSION_DENIED)
                val value = FoodPreparation.discardStarted(before, request.expectedPortionRevision)
                val issue = current.issues.getValue(checkNotNull(before.issueId))
                inventory.classifyWasteAfterStart(issue.id, issue.revision, checkNotNull(before.cancellationReasonId)); value
            }
            is LocalFoodRequestV1.Serve -> {
                foodFinancialRule(order.value.service.channel == LocalSalesChannel.DINE_IN, SalesRule.PAYABLE_LOCKED)
                FoodPreparation.serve(before, request.expectedPortionRevision, at)
            }
            else -> error("food.stock.portion_action")
        }
        val changed = writes.food(LocalFoodProfileV1.PORTION, row.envelope.id, p.copy(preparation = next), row)
        val finished = next.status in setOf(FoodPreparationStatus.CANCELLED_BEFORE_START, FoodPreparationStatus.WASTE_AFTER_START) ||
            next.fulfillment != FoodFulfillmentStatus.NOT_HANDED_OVER
        if (finished && before.tasks.isNotEmpty()) writeFoodStations(view, writes, listOf(changed.body as FoodBodyV1.Portion), false)
        else requireFoodCurrentStations(view, p)
        val after = writes.food(LocalFoodProfileV1.ORDER, request.foodOrderId(), order.value, order.order)
        val jobs = if (request is LocalFoodRequestV1.Cancel && before.tasks.isNotEmpty())
            foodDeliveryJobs(order.value, changed.body as FoodBodyV1.Portion, "CANCEL_REQUEST_CONFIRM_REQUIRED") else emptyList()
        writes.jobs(jobs)
        return writes.finish(inventory, localSalesEncode(foodResult(foodResultCode(request), after, listOf(changed)), LocalFoodResultV1.serializer()),
            foodResources(order, listOf(row)) + foodActorResource(context.originalActorId) +
                financial?.let(::foodFinancialResources).orEmpty() +
                if (confirming) foodKitchenConfirmationResources(next) else emptySet())
    }

    private suspend fun cancelQuotedPortion(request: LocalFoodRequestV1.Cancel, view: CommandReadView,
        context: CommandContext, at: UtcInstant, inventory: LocalStockRelationalTransaction,
        writes: FoodStockWrites, order: FoodOrderCut): StreamedMutationDecision {
        foodFinancialOwner(context, order, request.expectedOrderRevision)
        foodFinancialRule(order.value.financialCollectionId == null, SalesRule.PAYABLE_LOCKED)
        val source = recipes as? TransactionFoodRecipeQuotationVerificationSourceV1
            ?: throw SalesRuleViolation(SalesRule.INVALID_STATE)
        val cut = foodQuotedPortion(view, order, request.portionId, source)
        val portion = cut.portion.envelope.body as FoodBodyV1.QuotedPortion
        foodFinancialRule(portion.preparation.revision == request.expectedPortionRevision, SalesRule.REVISION_CONFLICT)
        foodFinancialRule(portion.preparation.status == FoodPreparationStatus.NOT_SENT, SalesRule.INVALID_STATE)
        val next = FoodPreparation.requestCancellation(portion.preparation, request.expectedPortionRevision, request.reasonId, at)
        val changed = writes.food(LocalFoodProfileV1.PORTION, request.portionId,
            portion.copy(preparation = next), cut.portion, FoodQuotationStorageV1.QUOTED_PORTION_SCHEMA)
        val after = writes.food(LocalFoodProfileV1.ORDER, request.orderId, order.value, order.order)
        requireFoodQuotationPair(after, changed, cut.quotation.envelope, cut.priceBatch.envelope, cut.batch)
        return writes.finish(inventory, localSalesEncode(foodResult(foodResultCode(request), after, listOf(changed)), LocalFoodResultV1.serializer()),
            foodResources(order, listOf(cut.portion)) + cut.resources + foodActorResource(context.originalActorId))
    }

    private suspend fun pickup(request: LocalFoodFinancialRequestV1.PaidPickup, view: CommandReadView, context: CommandContext, at: UtcInstant,
        inventory: LocalStockRelationalTransaction, writes: FoodStockWrites): StreamedMutationDecision {
        val cut = foodFinancialCollectionCut(view, request.collectionId, recipes)
        foodFinancialOwner(context, cut.order, request.expectedOrderRevision)
        foodFinancialRule(cut.value.orderId == request.orderId && cut.value.status == FoodCollectionStatus.FINALIZED_PAID &&
            cut.value.cancellationRefundId == null && cut.order.value.service.channel in setOf(LocalSalesChannel.COUNTER, LocalSalesChannel.TAKEAWAY), SalesRule.INSUFFICIENT_COVERAGE)
        foodFinancialRelationalStock(view, stock, inventory.observations(), cut.portions, cut.value)
        val saleId = checkNotNull(cut.value.saleId)
        val sale = requiredFinancial(view, LocalFoodFinancialProfileV1.SALE, saleId)
        val entitlement = requiredFinancial(view, LocalFoodFinancialProfileV1.ENTITLEMENT, saleId)
        val rights = foodFinancialEntitlement(entitlement.envelope)
        requireFoodPaidSource(cut.value, foodFinancialSale(sale.envelope), rights)
        val cursor = rights.cursors.singleOrNull { it.portionId == request.portionId }
            ?: throw SalesRuleViolation(SalesRule.INVALID_STATE)
        foodFinancialRule(cursor.consumedQuantity.scaled == 0L, SalesRule.RETURN_ENTITLEMENT_EXHAUSTED)
        val row = cut.portions.singleOrNull { it.envelope.id == request.portionId }
            ?: throw SalesRuleViolation(SalesRule.INVALID_STATE)
        val p = row.envelope.body as? FoodBodyV1.Portion ?: throw SalesRuleViolation(SalesRule.INVALID_STATE)
        val after = writes.food(LocalFoodProfileV1.PORTION, row.envelope.id,
            p.copy(preparation = FoodPreparation.pickUp(p.preparation, request.expectedPortionRevision, at)), row)
        writeFoodStations(view, writes, listOf(after.body as FoodBodyV1.Portion), false)
        writes.food(LocalFoodProfileV1.ORDER, request.orderId, cut.order.value, cut.order.order)
        return writes.finish(inventory, writes.financialResult("food.paid_pickup.recorded", request.orderId),
            foodFinancialResources(cut) + foodActorResource(context.originalActorId))
    }

    private suspend fun cancel(request: LocalFoodFinancialRequestV1.CancelWholeUnsent, view: CommandReadView, context: CommandContext,
        command: SalesCommand, at: UtcInstant, inventory: LocalStockRelationalTransaction, writes: FoodStockWrites): StreamedMutationDecision {
        val cut = foodFinancialCollectionCut(view, request.collectionId, recipes)
        foodFinancialOwner(context, cut.order, request.expectedOrderRevision)
        val current = foodFinancialRelationalStock(view, stock, inventory.observations(), cut.portions, cut.value)
        foodFinancialRule(foodFinancialRead(view, LocalFoodFinancialProfileV1.REFUND, request.refundId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        val index = foodFinancialRead(view, LocalFoodFinancialProfileV1.REFUND_INDEX, cut.value.orderId)
        val paid = cut.value.saleId?.let { requiredFinancial(view, LocalFoodFinancialProfileV1.SALE, it) }
        val rightsRow = cut.value.saleId?.let { requiredFinancial(view, LocalFoodFinancialProfileV1.ENTITLEMENT, it) }
        val rights = rightsRow?.let { foodFinancialEntitlement(it.envelope) }
        if (paid != null && rights != null) requireFoodPaidSource(cut.value, foodFinancialSale(paid.envelope), rights)
        val after = FoodCollections.cancelWhollyUnsent(command, cut.value, request.expectedCollectionRevision,
            cut.portions.map { (it.envelope.body as FoodBodyV1.Portion).preparation }, request.refundId, request.reasonId, rights)
        val resolution = CollectionResolutionReference(foodCancellationResolutionId(context.operationId), cut.value.orderId, cut.value.id, request.refundId)
        for (link in cut.value.portions) inventory.release(LocalStockRelease(link.reservationId,
            current.reservations.getValue(link.reservationId).revision, resolution))
        writes.financial(LocalFoodFinancialProfileV1.COLLECTION, cut.value.id,
            FoodFinancialBodyV1.Collection(foodFinancialNewSnapshot { FoodFinancialFramesV2.encodeCollection(after.collection) }), cut.row, cut.batches)
        writes.financial(LocalFoodFinancialProfileV1.REFUND, request.refundId,
            FoodFinancialBodyV1.Refund(foodFinancialNewSnapshot { FoodFinancialFramesV2.encodeRefund(after.refund) }), null, cut.batches)
        val ids = (index?.envelope?.body as? FoodFinancialBodyV1.RefundIndex)?.refundIds.orEmpty(); foodCapacity(ids.size < 32)
        writes.financial(LocalFoodFinancialProfileV1.REFUND_INDEX, cut.value.orderId, FoodFinancialBodyV1.RefundIndex(cut.value.orderId, ids + request.refundId), index)
        after.entitlement?.let { writes.financial(LocalFoodFinancialProfileV1.ENTITLEMENT, it.sale.id,
            FoodFinancialBodyV1.Entitlement(foodFinancialNewSnapshot { FoodFinancialFramesV2.encodeEntitlement(it) }), rightsRow, cut.batches) }
        for (row in cut.portions) {
            val p = row.envelope.body as FoodBodyV1.Portion
            writes.food(LocalFoodProfileV1.PORTION, row.envelope.id,
                p.copy(preparation = FoodPreparation.requestCancellation(p.preparation, p.preparation.revision, request.reasonId, at)), row)
        }
        writes.food(LocalFoodProfileV1.ORDER, cut.value.orderId, cut.order.value, cut.order.order)
        writes.claim(LocalFoodFinancialProfileV1.source("unsent-resolution", resolution.resolutionId), request.refundId)
        return writes.finish(inventory, writes.financialResult("food.unsent.cancelled_refund_obligation", request.refundId, after.refund.amount),
            foodFinancialResources(cut) + entitlementResource(request.refundId) + entitlementResource(cut.value.orderId) +
                orderResource(request.reasonId) + orderResource(resolution.resolutionId) + foodActorResource(context.originalActorId))
    }

    private suspend fun close(request: LocalFoodFinancialRequestV1.CloseResolvedWork, view: CommandReadView, context: CommandContext,
        inventory: LocalStockRelationalTransaction, writes: FoodStockWrites): StreamedMutationDecision {
        val cut = foodFinancialCollectionCut(view, request.collectionId, recipes)
        foodFinancialOwner(context, cut.order, request.expectedOrderRevision)
        foodFinancialRule(cut.value.orderId == request.orderId && cut.value.revision == request.expectedCollectionRevision, SalesRule.REVISION_CONFLICT)
        foodFinancialRelationalStock(view, stock, inventory.observations(), cut.portions, cut.value)
        val claimIndexId = foodClaimIndexId(FoodClaimIndexTargetV1.ORDER, request.orderId)
        val claims = foodFinancialRead(view, LocalFoodFinancialProfileV1.CLAIM_INDEX, claimIndexId)
        val index = foodFinancialRead(view, LocalFoodFinancialProfileV1.REFUND_INDEX, request.orderId)
        val ids = (index?.envelope?.body as? FoodFinancialBodyV1.RefundIndex)?.refundIds.orEmpty()
        check(ids == listOfNotNull(cut.value.cancellationRefundId))
        val refunds = ids.map { foodFinancialRefund(requiredFinancial(view, LocalFoodFinancialProfileV1.REFUND, it).envelope) }
        refunds.forEach { requireFoodRefundSource(cut.value, it) }
        foodFinancialRule((claims?.envelope?.body as? FoodFinancialBodyV1.ClaimIndex)?.claimIds.orEmpty().isEmpty() &&
            !cut.value.unresolved && refunds.all { !it.unresolved && it.due.minor == 0L }, SalesRule.CLOSING_BLOCKED)
        cut.value.saleId?.let { id -> requireFoodPaidSource(cut.value, foodFinancialSale(requiredFinancial(view, LocalFoodFinancialProfileV1.SALE, id).envelope),
            foodFinancialEntitlement(requiredFinancial(view, LocalFoodFinancialProfileV1.ENTITLEMENT, id).envelope)) }
        val complete = if (cut.value.cancellationRefundId != null) cut.portions.all { (it.envelope.body as FoodBodyV1.Portion).preparation.let { p ->
            p.status == FoodPreparationStatus.CANCELLED_BEFORE_START && p.issueId == null && p.fulfillment == FoodFulfillmentStatus.NOT_HANDED_OVER
        } } else cut.value.status == FoodCollectionStatus.FINALIZED_PAID && cut.portions.all {
            (it.envelope.body as FoodBodyV1.Portion).preparation.fulfillment != FoodFulfillmentStatus.NOT_HANDED_OVER }
        foodFinancialRule(complete, SalesRule.CLOSING_BLOCKED)
        writes.food(LocalFoodProfileV1.ORDER, request.orderId, cut.order.value.copy(closedByOperationId = context.operationId), cut.order.order)
        writes.food(LocalFoodProfileV1.OWNER_INDEX, cut.order.value.ownerId,
            FoodBodyV1.OwnerIndex(foodOpenOrderIds(cut.order.ownerIndex) - request.orderId), cut.order.ownerIndex)
        return writes.finish(inventory, writes.financialResult("food.work.closed", request.orderId), foodFinancialResources(cut) +
            ids.map(::entitlementResource) + entitlementResource(request.orderId) + entitlementResource(claimIndexId) + foodActorResource(context.originalActorId))
    }

    private suspend fun claim(request: LocalFoodFinancialRequestV1.RecordQualityClaim, view: CommandReadView, context: CommandContext, at: UtcInstant,
        inventory: LocalStockRelationalTransaction, writes: FoodStockWrites): StreamedMutationDecision {
        foodFinancialRule(foodFinancialRead(view, LocalFoodFinancialProfileV1.CLAIM, request.claimId) == null, SalesRule.DUPLICATE_SOURCE_ALLOCATION)
        foodFinancialRule(request.facts.claimedAt <= at && request.facts.evidence.occurredAt <= at, SalesRule.INVALID_EVIDENCE)
        val ownerIndexId = foodClaimIndexId(FoodClaimIndexTargetV1.OWNER, context.originalActorId)
        val owner = foodFinancialRead(view, LocalFoodFinancialProfileV1.CLAIM_INDEX, ownerIndexId)
        val order = request.facts.assertedOrderId?.let { foodFinancialRead(view, LocalFoodFinancialProfileV1.CLAIM_INDEX,
            foodClaimIndexId(FoodClaimIndexTargetV1.ORDER, it)) }
        writes.financial(LocalFoodFinancialProfileV1.CLAIM, request.claimId,
            FoodFinancialBodyV1.Claim(request.facts, context.originalActorId, at, context.originalActorId, null), null)
        suspend fun append(row: FoodFinancialRow?, target: FoodClaimIndexTargetV1, id: DomainId) {
            val ids = (row?.envelope?.body as? FoodFinancialBodyV1.ClaimIndex)?.claimIds.orEmpty(); foodCapacity(ids.size < 64)
            writes.financial(LocalFoodFinancialProfileV1.CLAIM_INDEX, foodClaimIndexId(target, id), FoodFinancialBodyV1.ClaimIndex(target, id, ids + request.claimId), row)
        }
        append(owner, FoodClaimIndexTargetV1.OWNER, context.originalActorId)
        request.facts.assertedOrderId?.let { append(order, FoodClaimIndexTargetV1.ORDER, it) }
        return writes.finish(inventory, writes.financialResult("food.quality_claim.recorded", request.claimId),
            foodClaimResources(request, context.originalActorId) + foodActorResource(context.originalActorId))
    }
    private suspend fun requiredFinancial(view: CommandReadView, kind: String, id: DomainId): FoodFinancialRow =
        foodFinancialRead(view, kind, id) ?: error("food.stock.financial_source_missing")

    /** Splits selected unsent servings off a multi-serving commercial line without repricing. */
    private suspend fun splitCommercialLine(
        request: LocalFoodStockRequestV2.SplitCommercialLine,
        view: CommandReadView,
        context: CommandContext,
        inventory: LocalStockRelationalTransaction,
        writes: FoodStockWrites,
    ): StreamedMutationDecision {
        val order = foodOrder(view, request.orderId)
        foodFinancialOwner(context, order, request.expectedOrderRevision)
        foodFinancialRule(order.order.row.schema != LocalFoodDraftProfileV1.ORDER_SCHEMA, SalesRule.INVALID_STATE)
        foodFinancialRule(order.value.financialCollectionId == null, SalesRule.PAYABLE_LOCKED)
        foodFinancialRule(request.splitPortionIds.all { it in order.value.portionIds }, SalesRule.INVALID_STATE)
        val firstRow = foodCurrentPortionSummary(view, order, request.splitPortionIds.first())
        val batchId = when (val body = firstRow.envelope.body) {
            is FoodBodyV1.Portion -> body.priceBatchId
            is FoodBodyV1.QuotedPortion -> body.priceBatchId
            else -> throw SalesRuleViolation(SalesRule.INVALID_STATE)
        }
        val batchRow = foodRead(view, LocalFoodProfileV1.PRICE_BATCH, batchId) ?: error("food.price_batch_missing")
        val batchBody = batchRow.envelope.body as FoodBodyV1.PriceBatch
        val quote = StoredPricingSnapshotCodec.decode(batchBody.quote)
        val memberIds = quote.lines.map { it.portionId }
        foodFinancialRule(request.splitPortionIds.all { it in memberIds }, SalesRule.INVALID_STATE)
        val memberRows = memberIds.map { id ->
            if (id == firstRow.envelope.id) firstRow else foodCurrentPortionSummary(view, order, id)
        }
        val hasQuotations = foodPriceBatchProducerProfile(
            batchRow.envelope,
            if (batchRow.normalizedProducer == null) batchRow.producer else null,
            batchRow.normalizedProducer,
        ) == FoodPriceBatchProducerProfile.QUOTED_ADD
        val selections = memberRows.map { foodStoredPortionSelection(it.envelope) }
        val lineMembers = memberRows.filter { foodStoredPortionSelection(it.envelope).commercialLineId == request.sourceLineId }
        foodFinancialRule(lineMembers.size >= 2, SalesRule.INVALID_STATE)
        foodFinancialRule(lineMembers.all { row ->
            when (val body = row.envelope.body) {
                is FoodBodyV1.Portion -> body.preparation.status == FoodPreparationStatus.NOT_SENT &&
                    body.originalIssue == null && body.financialCollectionId == null
                is FoodBodyV1.QuotedPortion -> body.preparation.status == FoodPreparationStatus.NOT_SENT
                else -> false
            }
        }, SalesRule.INVALID_STATE)
        val updatedSelections = try {
            LocalFoodSelectionGroups.splitLine(selections, request.sourceLineId, request.splitPortionIds)
        } catch (_: IllegalArgumentException) {
            throw SalesRuleViolation(SalesRule.INVALID_STATE)
        }
        val updatedByPortion = updatedSelections.associateBy { it.portionId }
        val lineIdByPortion = updatedSelections.associate { it.portionId to it.commercialLineId }
        val updatedQuote = StoredPricingSnapshotCodec.reanchorCommercialLines(quote, lineIdByPortion)
        check(updatedQuote.payable == quote.payable && updatedQuote.exactPayable == quote.exactPayable)
        val updatedSources = batchBody.sources.map { it.copy(lineId = lineIdByPortion.getValue(it.portionId)) }
        val quotationRows = if (hasQuotations) {
            memberRows.map { row ->
                val qid = when (val body = row.envelope.body) {
                    is FoodBodyV1.QuotedPortion -> body.quotationId
                    is FoodBodyV1.Portion -> LocalFoodQuotationProfileV1.quotationId(row.envelope.id, body.recipe.publicationId)
                    else -> error("food.portion.body_required")
                }
                foodRead(view, FoodQuotationStorageV1.RECIPE_QUOTATION, qid) ?: error("food.quotation.missing")
            }
        } else emptyList()
        writes.food(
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
        val lineMemberIds = lineMembers.map { it.envelope.id }.toSet()
        val writtenById = linkedMapOf<DomainId, FoodEnvelopeV1>()
        for ((index, row) in memberRows.withIndex()) {
            val nextSelection = updatedByPortion.getValue(row.envelope.id)
            if (hasQuotations) {
                val qRow = quotationRows[index]
                val qBody = qRow.envelope.body as FoodBodyV1.RecipeQuotation
                writes.food(
                    FoodQuotationStorageV1.RECIPE_QUOTATION,
                    qRow.envelope.id,
                    qBody.copy(floorReassignmentCount = (qBody.floorReassignmentCount ?: 0) + 1),
                    qRow,
                    FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA,
                )
            }
            val mustRewrite = row.envelope.id in lineMemberIds || (hasQuotations && row.envelope.body is FoodBodyV1.QuotedPortion)
            if (mustRewrite) {
                val nextBody = when (val body = row.envelope.body) {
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
                writtenById[row.envelope.id] = writes.food(LocalFoodProfileV1.PORTION, row.envelope.id, nextBody, row, row.row.schema)
            }
        }
        val afterOrder = writes.food(LocalFoodProfileV1.ORDER, request.orderId, order.value, order.order)
        val resultPortions = request.splitPortionIds.map { writtenById.getValue(it) }
        val extraResources = setOf(orderResource(batchId)) + quotationRows.map { orderResource(it.envelope.id) }
        return writes.finish(
            inventory,
            localSalesEncode(foodResult("food.commercial_line.split", afterOrder, resultPortions), LocalFoodResultV1.serializer()),
            foodResources(order, memberRows) + extraResources + foodActorResource(context.originalActorId),
        )
    }
}

private fun foodDemand(portion: FoodBodyV1.Portion, binding: CollectionBinding, setId: DomainId, revision: Revision): LocalStockReservationDemand =
    LocalStockReservationDemand(foodReservationId(portion.selection.portionId), binding, setId, revision, portion.recipe.ingredients.map {
        LocalStockAllocationRequest(foodIngredientLine(portion.selection.portionId, it.componentId), it.skuId, portion.recipe.warehouseId, it.requiredBaseQuantity) })
private suspend fun requireFoodCurrentStations(view: CommandReadView, portion: FoodBodyV1.Portion) {
    for (task in portion.preparation.tasks) {
        val row = foodRead(view, LocalFoodProfileV1.STATION_INDEX, task.stationId) ?: error("food.stock.station_index_missing")
        check((row.envelope.body as FoodBodyV1.StationIndex).tasks.single { it.taskId == task.taskId } ==
            FoodTaskLocatorV1(task.taskId, portion.orderId, portion.selection.portionId))
    }
}
private suspend fun writeFoodStations(view: CommandReadView, writes: FoodStockWrites, portions: List<FoodBodyV1.Portion>, adding: Boolean) {
    for (station in portions.flatMap { it.preparation.tasks }.map { it.stationId }.distinct()) {
        val row = foodRead(view, LocalFoodProfileV1.STATION_INDEX, station)
        val prior = (row?.envelope?.body as? FoodBodyV1.StationIndex)?.tasks.orEmpty()
        val selected = portions.filter { p -> p.preparation.tasks.any { it.stationId == station } }.map {
            FoodTaskLocatorV1(foodTaskId(it.selection.portionId, station), it.orderId, it.selection.portionId) }
        check(selected.all { (it !in prior) == adding })
        val after = if (adding) prior + selected else prior.filterNot { old -> selected.any { it.taskId == old.taskId } }
        foodCapacity(after.size <= LocalFoodProfileV1.MAX_ACTIVE_INDEX)
        writes.food(LocalFoodProfileV1.STATION_INDEX, station, FoodBodyV1.StationIndex(after), row)
    }
}

private suspend fun foodStockAdmission(request: LocalFoodStockRequestV2, view: CommandReadView, context: CommandContext): CommerceAdmission {
    if (request is LocalFoodStockRequestV2.ActivityProtected) return CommerceAdmission(SecurityAction.ORDER_CREATE,
        request.request.orderId, Revision(0), context.originalActorId, "food.operation", null)
    if (request is LocalFoodStockRequestV2.CreateDraft) return CommerceAdmission(SecurityAction.ORDER_CREATE,
        request.request.orderId, Revision(0), context.originalActorId, "food.operation", null)
    if (request is LocalFoodStockRequestV2.SplitCommercialLine) {
        val order = foodObserveRow(view, LocalFoodProfileV1.ORDER, request.orderId)?.envelope?.body as? FoodBodyV1.Order
        return CommerceAdmission(SecurityAction.ORDER_EDIT, request.orderId, request.expectedOrderRevision,
            order?.ownerId ?: context.originalActorId, "food.operation", null)
    }
    val preparation = when (request) {
        is LocalFoodStockRequestV2.ActivityProtectedAdd -> request.request
        is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd -> request.request
        is LocalFoodStockRequestV2.Preparation -> request.request
        else -> null
    }
    if (preparation != null) {
        val r = preparation
        val order = if (r is LocalFoodRequestV1.Create) null else foodObserveRow(view, LocalFoodProfileV1.ORDER, r.foodOrderId())?.envelope?.body as? FoodBodyV1.Order
        return CommerceAdmission(foodAction(r), foodTarget(r), r.foodOrderRevision(), order?.ownerId ?: context.originalActorId, "food.operation", null)
    }
    val r = (request as LocalFoodStockRequestV2.Financial).request
    if (r is LocalFoodFinancialRequestV1.RecordQualityClaim) return CommerceAdmission(SecurityAction.RETURN_CLAIM,
        r.claimId, Revision(0), context.originalActorId, "food.quality.claim", null)
    if (r is LocalFoodFinancialRequestV1.FinalizePaid || r is LocalFoodFinancialRequestV1.CancelWholeUnsent) {
        val id = if (r is LocalFoodFinancialRequestV1.FinalizePaid) r.collectionId else (r as LocalFoodFinancialRequestV1.CancelWholeUnsent).collectionId
        val revision = if (r is LocalFoodFinancialRequestV1.FinalizePaid) r.expectedCollectionRevision else (r as LocalFoodFinancialRequestV1.CancelWholeUnsent).expectedCollectionRevision
        val value = foodFinancialObserve(view, LocalFoodFinancialProfileV1.COLLECTION, id)?.second?.let(::foodFinancialCollection)
        val amount = if (r is LocalFoodFinancialRequestV1.CancelWholeUnsent) value?.collected else value?.quote?.payable
        val action = if (r is LocalFoodFinancialRequestV1.CancelWholeUnsent) SecurityAction.COLLECTION_RESOLVE else
            if (amount?.minor == 0L) SecurityAction.COLLECTION_FINALIZE_ZERO else SecurityAction.COLLECTION_FINALIZE
        return CommerceAdmission(action, id, revision, value?.currentOwnerId ?: context.originalActorId,
            if (r is LocalFoodFinancialRequestV1.FinalizePaid) "food.collection.finalize" else "food.cancel_whole_unsent", amount ?: Money(Currency.EGP, 0))
    }
    val (id, revision, reason) = when (r) {
        is LocalFoodFinancialRequestV1.BeginCollection -> Triple(r.orderId, r.expectedOrderRevision, "food.collection.begin")
        is LocalFoodFinancialRequestV1.SendReserved -> Triple(r.orderId, r.expectedOrderRevision, "food.collection.send_reserved")
        is LocalFoodFinancialRequestV1.PaidPickup -> Triple(r.orderId, r.expectedOrderRevision, "food.paid_pickup")
        is LocalFoodFinancialRequestV1.CloseResolvedWork -> Triple(r.orderId, r.expectedOrderRevision, "food.close_resolved_work")
        else -> error("food.stock.financial_action")
    }
    val order = foodObserveRow(view, LocalFoodProfileV1.ORDER, id)?.envelope?.body as? FoodBodyV1.Order
    return CommerceAdmission(if (r is LocalFoodFinancialRequestV1.BeginCollection) SecurityAction.COLLECTION_BEGIN else SecurityAction.ORDER_EDIT,
        id, revision, order?.ownerId ?: context.originalActorId, reason,
        if (r is LocalFoodFinancialRequestV1.BeginCollection) order?.originalQuotedTotal ?: Money(Currency.EGP, 0) else null)
}
private class FoodStockPrepared(private val context: CommandContext, admission: CommerceAdmission, private val financial: Boolean,
    activityResources: Set<RecoveryResourceKey>, override val admissionRestriction: PreparedMutationAdmissionRestriction?,
    private val foodCheckRefusal: LocalFoodCheckPreparedRefusal?,
    private val body: suspend (SalesCommand, UtcInstant, StreamedCommandSink) -> StreamedMutationDecision) : PreparedStreamingMutation() {
    private val reason = admission.reason
    override val requirement: AuthorizationRequirement = salesAuthorizationRequirement(admission.action, context.scope, admission.target,
        admission.revision, context.operationId, context.semanticDigest, reason, admission.owner, admission.amount)
    override val affectedResources: Set<RecoveryResourceKey> = setOf(orderResource(admission.target), orderResource(admission.owner),
        foodActorResource(context.originalActorId)) + activityResources
    override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = if (admission.action == SecurityAction.RETURN_CLAIM)
        setOf(RecoveryResourceKind.AUTHORIZATION) else setOf(RecoveryResourceKind.STOCK, RecoveryResourceKind.AUTHORIZATION)
    override val allowsActionApproval: Boolean = false
    override fun supportsRecordedRejection(decision: StreamedMutationDecision.Reject): Boolean =
        !financial && foodCheckRefusal?.supports(decision, requirement, affectedResources) == true
    override suspend fun propose(authorization: AuthorizedAction, recordedAt: UtcInstant, sink: StreamedCommandSink): StreamedMutationDecision {
        check(admissionRestriction == null && authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            authorization.approvalId == null && authorization.isBoundTo(requirement, context.originalActorId))
        fun refuse(code: String): StreamedMutationDecision = StreamedMutationDecision.Reject(code,
            if (financial) localSalesEncode(LocalFoodFinancialResultV1(code, null), LocalFoodFinancialResultV1.serializer(), 16_384)
            else localSalesEncode(LocalFoodResultV1(code, null, null), LocalFoodResultV1.serializer()))
        return try { body(SalesCommand(context.operationId, authorization, recordedAt.value, context.semanticDigest, reason), recordedAt, sink) }
        catch (_: FoodCapacityExceeded) { refuse("food.stock.capacity_required") }
        catch (_: LocalStockHydrationCapacityUnavailable) { refuse("food.stock.capacity_required") }
        catch (_: LocalSalesWireCapacityExceeded) { refuse("food.stock.capacity_required") }
        catch (_: LocalSalesCapacityExceeded) { refuse("food.stock.capacity_required") }
        catch (_: LocalSalesSourceUnavailable) { refuse("food.stock.unavailable") }
        catch (failure: LocalSalesQuoteUnavailable) { refuse(if (failure.reason == LocalSalesQuoteUnavailableReason.CAPACITY_REQUIRED)
            "food.stock.capacity_required" else "food.stock.current_recipe_required") }
        catch (failure: SalesRuleViolation) { refuse("food.stock.rule.${failure.rule.name.lowercase()}") }
        catch (failure: InventoryRejection) {
            refuse(failure.toFoodCode(
                capacityCode = "food.stock.capacity_required",
                unavailableCode = "food.stock.unavailable",
                duplicateCode = "food.stock.rule.${SalesRule.DUPLICATE_SOURCE_ALLOCATION.name.lowercase()}",
                staleCode = "food.stock.rule.${SalesRule.REVISION_CONFLICT.name.lowercase()}",
            ))
        }
        catch (failure: LocalStockRejected) {
            refuse(failure.toFoodCode(
                capacityCode = "food.stock.capacity_required",
                shortageCode = "food.stock.unavailable",
                unavailableCode = "food.stock.unavailable",
                duplicateCode = "food.stock.rule.${SalesRule.DUPLICATE_SOURCE_ALLOCATION.name.lowercase()}",
                staleCode = "food.stock.rule.${SalesRule.REVISION_CONFLICT.name.lowercase()}",
            ))
        }
        catch (_: ArithmeticException) { refuse("food.stock.rule.${SalesRule.INVALID_AMOUNT.name.lowercase()}") }
        // IO, corrupt storage and unavailable native settlement remain uncertainty.
    }
}
