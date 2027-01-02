package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.InventoryFailure
import com.ukkera.pos.inventory.InventoryRejection
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Finished production batches, WIP, actual yield release, waste, and assembled-output sales
 * without component reconsumption (LF-CAT-08, #28, #164, #166).
 *
 * Key invariants:
 * - Ingredients issue into WIP on production send; estimated yield is NEVER sellable.
 * - Actual finished yield posts/releases ONCE (`RELEASED`), carrying exact cost conservation
 *   between released finished stock and recorded waste.
 * - Assembled output becomes a stocked item whose sale deducts ONLY the assembled output
 *   balance and NEVER reconsumes raw components.
 */
@Serializable
public enum class LocalProductionBatchStateV1 {
    IN_PROGRESS_WIP,
    RELEASED,
}

@Serializable
public data class LocalProductionIngredientIssueV1(
    public val ingredientSkuId: DomainId,
    public val quantity: Quantity,
    public val issuedCost: Money,
) {
    init {
        require(quantity.scaled > 0 && issuedCost.minor >= 0)
    }
}

@Serializable
public data class LocalAssembledSaleRecordV1(
    public val saleId: DomainId,
    public val quantitySold: Quantity,
    public val consumesComponentsOnSale: Boolean = false,
    public val recordedAt: UtcInstant,
) {
    init {
        require(quantitySold.scaled > 0 && !consumesComponentsOnSale)
    }
}

@Serializable
public sealed interface LocalProductionBatchRequestV1 {
    public val batchId: DomainId

    /** Issue ingredients into WIP; estimated yield stays strictly unsellable (`sellableYield = 0`). */
    @Serializable @SerialName("SEND_PRODUCTION")
    public data class SendProduction(
        override val batchId: DomainId,
        public val recipeId: DomainId,
        public val recipeRevision: Revision,
        public val outputSkuId: DomainId,
        public val warehouseId: DomainId,
        public val estimatedYield: Quantity,
        public val issuedIngredients: List<LocalProductionIngredientIssueV1>,
    ) : LocalProductionBatchRequestV1 {
        init {
            require(recipeRevision.value >= 1L && estimatedYield.scaled > 0)
            require(issuedIngredients.size in 1..16 &&
                issuedIngredients.map { it.ingredientSkuId }.distinct().size == issuedIngredients.size)
            require(issuedIngredients.none { it.ingredientSkuId == outputSkuId })
            require(issuedIngredients.map { it.issuedCost.currency }.distinct().size == 1)
        }
    }

    /** Record in-process WIP waste before final yield release. */
    @Serializable @SerialName("RECORD_WIP_WASTE")
    public data class RecordWipWaste(
        override val batchId: DomainId,
        public val expectedRevision: Revision,
        public val wasteQuantity: Quantity,
        public val reason: String,
    ) : LocalProductionBatchRequestV1 {
        init {
            require(wasteQuantity.scaled > 0 && reason.trim().length in 3..160 && reason.none { it.isISOControl() })
        }
    }

    /** Post actual finished yield ONCE, moving stocked output into sellable inventory without component reconsumption. */
    @Serializable @SerialName("POST_FINISHED_YIELD")
    public data class PostFinishedYield(
        override val batchId: DomainId,
        public val expectedRevision: Revision,
        public val actualYield: Quantity,
        public val finalWasteQuantity: Quantity,
        public val wasteCostAllocation: Money,
    ) : LocalProductionBatchRequestV1 {
        init {
            require(actualYield.scaled >= 0 && finalWasteQuantity.scaled >= 0 && wasteCostAllocation.minor >= 0)
            require(actualYield.unitId == finalWasteQuantity.unitId && actualYield.scale == finalWasteQuantity.scale)
            require(actualYield.scaled > 0 || finalWasteQuantity.scaled > 0)
        }
    }

    /** Sell from released assembled output stock ONLY; never reconsumes raw ingredients. */
    @Serializable @SerialName("RECORD_ASSEMBLED_SALE")
    public data class RecordAssembledSale(
        override val batchId: DomainId,
        public val expectedRevision: Revision,
        public val saleId: DomainId,
        public val quantity: Quantity,
    ) : LocalProductionBatchRequestV1 {
        init {
            require(quantity.scaled > 0)
        }
    }
}

@Serializable
public enum class LocalProductionBatchRefusalV1 {
    BATCH_ALREADY_EXISTS,
    BATCH_NOT_FOUND,
    REVISION_CONFLICT,
    YIELD_ALREADY_POSTED,
    ESTIMATED_YIELD_NOT_SELLABLE,
    UNIT_MISMATCH,
    WASTE_COST_EXCEEDS_ISSUED_COST,
    INSUFFICIENT_ASSEMBLED_STOCK,
    DUPLICATE_ASSEMBLED_SALE,
    TOTAL_OVERFLOW,
    ZERO_YIELD_REQUIRES_FULL_WASTE_COST,
    INSUFFICIENT_INGREDIENT_STOCK,
    STOCK_UNAVAILABLE,
}

@Serializable
public data class LocalProductionBatchViewV1(
    public val batchId: DomainId,
    public val revision: Revision,
    public val recipeId: DomainId,
    public val recipeRevision: Revision,
    public val outputSkuId: DomainId,
    public val warehouseId: DomainId,
    public val state: LocalProductionBatchStateV1,
    public val estimatedYield: Quantity,
    public val actualFinishedYield: Quantity?,
    public val totalWasteQuantity: Quantity,
    public val sellableAssembledRemaining: Quantity,
    public val issuedIngredients: List<LocalProductionIngredientIssueV1>,
    public val totalIssuedCost: Money,
    public val releasedFinishedCost: Money,
    public val recordedWasteCost: Money,
    public val componentReconsumptionCount: Int,
    public val assembledSales: List<LocalAssembledSaleRecordV1>,
    public val wasteReasons: List<String>,
    public val sentAt: UtcInstant,
    public val releasedAt: UtcInstant?,
)

@Serializable
public sealed interface LocalProductionBatchResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val batch: LocalProductionBatchViewV1) : LocalProductionBatchResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalProductionBatchRefusalV1) : LocalProductionBatchResultV1
}

@Serializable
public data class LocalProductionBatchQueryV1(public val batchId: DomainId)

@Serializable
public sealed interface LocalProductionBatchReadResultV1 {
    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalProductionBatchReadResultV1
    @Serializable @SerialName("FOUND")
    public data class Found(public val batch: LocalProductionBatchViewV1) : LocalProductionBatchReadResultV1
}

public object LocalProductionBatchCodec {
    public val COMMAND: CommandKey = CommandKey("sales.production-batch.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.production-batch.read", 1)
    public const val KIND: String = "sales.production-batch"
    public const val SCHEMA: String = "sales.production-batch/v1"

    public fun command(operationId: OperationId, request: LocalProductionBatchRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalProductionBatchRequestV1): StoredBytes =
        localSalesEncode(request, LocalProductionBatchRequestV1.serializer(), 8_192)
    public fun decode(body: StoredBytes): LocalProductionBatchRequestV1 =
        localSalesDecode(body, LocalProductionBatchRequestV1.serializer(), 8_192)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun decodeResult(body: StoredBytes): LocalProductionBatchResultV1 =
        localSalesDecode(body, LocalProductionBatchResultV1.serializer(), 16_384)
    public fun read(batchId: DomainId): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(LocalProductionBatchQueryV1(batchId), LocalProductionBatchQueryV1.serializer(), 512))
    public fun decodeRead(body: StoredBytes): LocalProductionBatchReadResultV1 =
        localSalesDecode(body, LocalProductionBatchReadResultV1.serializer(), 16_384)

    internal fun result(value: LocalProductionBatchResultV1): StoredBytes =
        localSalesEncode(value, LocalProductionBatchResultV1.serializer(), 16_384)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("production_batch", id)
    internal fun assembledSaleClaim(batchId: DomainId, saleId: DomainId): ClaimKey =
        ClaimKey(LocalSalesStoreProfile.UNIQUE_NAMESPACE, "production_batch_sale/${batchId.value}/${saleId.value}")
}

@Serializable
internal data class ProductionBatchRecordV1(val scope: LocalSalesScope, val view: LocalProductionBatchViewV1)

internal suspend fun readProductionBatch(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalProductionBatchViewV1>? =
    readProductionBatchFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readProductionBatch(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalProductionBatchViewV1>? =
    readProductionBatchFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readProductionBatchFrom(
    scope: BranchScope,
    id: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claim: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalProductionBatchViewV1>? {
    val row = aggregate(LocalProductionBatchCodec.key(id)) ?: return null
    requireLocalSalesSource(row.schema == LocalProductionBatchCodec.SCHEMA && claim(LocalProductionBatchCodec.idClaim(id)) == id)
    val record = decodeLocalSalesSource(row.payload, ProductionBatchRecordV1.serializer(), 16_384)
    requireLocalSalesSource(record.scope.value() == scope && record.view.batchId == id && record.view.revision == row.domainRevision())
    return LocalSalesRow(row, record.view)
}

internal fun productionBatchAuthorizationRequirement(
    scope: BranchScope,
    request: LocalProductionBatchRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement {
    val (rev, reason) = when (request) {
        is LocalProductionBatchRequestV1.SendProduction -> Revision(0) to "production.batch.send"
        is LocalProductionBatchRequestV1.RecordWipWaste -> request.expectedRevision to "production.batch.record_waste"
        is LocalProductionBatchRequestV1.PostFinishedYield -> request.expectedRevision to "production.batch.post_yield"
        is LocalProductionBatchRequestV1.RecordAssembledSale -> request.expectedRevision to "production.batch.record_assembled_sale"
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.batchId, rev, semanticDigest, operationId, reason),
    )
}

internal fun productionBatchResources(batchId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> = setOf(
    RecoveryResourceKey(RecoveryResourceKind.STOCK, batchId),
    RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
)

internal suspend fun planProductionBatch(
    access: LocalStockProductionAccess,
    request: LocalProductionBatchRequestV1,
): LocalStockProductionPlanOutcome {
    fun refuse(reason: LocalProductionBatchRefusalV1): LocalStockProductionPlanOutcome.Reject =
        LocalStockProductionPlanOutcome.Reject(
            "sales.production-batch.refused",
            LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Refused(reason)),
        )

    fun write(view: LocalProductionBatchViewV1, beforeRevision: Revision?): AggregateChange =
        AggregateChange(
            LocalProductionBatchCodec.key(view.batchId),
            beforeRevision,
            LocalProductionBatchCodec.SCHEMA,
            localSalesEncode(
                ProductionBatchRecordV1(LocalSalesScope.from(access.scope), view),
                ProductionBatchRecordV1.serializer(),
                16_384,
            ),
        )

    fun mapStockFailure(
        failure: LocalStockFailure,
        shortageRefusal: LocalProductionBatchRefusalV1,
        duplicateRefusal: LocalProductionBatchRefusalV1,
    ): LocalProductionBatchRefusalV1 = when (failure) {
        LocalStockFailure.STORAGE_INCONSISTENT -> throw LocalStockRejected(failure)
        LocalStockFailure.INSUFFICIENT_STOCK,
        LocalStockFailure.UNSAFE_STOCK -> shortageRefusal
        LocalStockFailure.INVALID_UNIT,
        LocalStockFailure.INVALID_SERIAL -> LocalProductionBatchRefusalV1.UNIT_MISMATCH
        LocalStockFailure.SOURCE_ALREADY_USED -> duplicateRefusal
        LocalStockFailure.STALE_REVISION -> LocalProductionBatchRefusalV1.REVISION_CONFLICT
        LocalStockFailure.BOUND_EXCEEDED -> LocalProductionBatchRefusalV1.TOTAL_OVERFLOW
        else -> LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE
    }

    fun mapInventoryFailure(
        failure: InventoryFailure,
        shortageRefusal: LocalProductionBatchRefusalV1,
        duplicateRefusal: LocalProductionBatchRefusalV1,
    ): LocalProductionBatchRefusalV1 = when (failure) {
        InventoryFailure.INSUFFICIENT_STOCK,
        InventoryFailure.UNSAFE_STOCK -> shortageRefusal
        InventoryFailure.UNIT_OR_SCALE_MISMATCH -> LocalProductionBatchRefusalV1.UNIT_MISMATCH
        InventoryFailure.DUPLICATE_SOURCE -> duplicateRefusal
        InventoryFailure.STALE_REVISION -> LocalProductionBatchRefusalV1.REVISION_CONFLICT
        InventoryFailure.BOUND_EXCEEDED -> LocalProductionBatchRefusalV1.TOTAL_OVERFLOW
        else -> LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE
    }

    return try {
    if (!access.isStockActivated()) return refuse(LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE)

    val currentRow = access.companionAggregate(LocalProductionBatchCodec.key(request.batchId))
    val idClaimOwner = access.claim(LocalProductionBatchCodec.idClaim(request.batchId))
    val current: Pair<Revision, LocalProductionBatchViewV1>? = if (currentRow == null) {
        requireLocalSalesSource(idClaimOwner == null)
        null
    } else {
        requireLocalSalesSource(
            currentRow.schema == LocalProductionBatchCodec.SCHEMA &&
                idClaimOwner == request.batchId,
        )
        val record = decodeLocalSalesSource(currentRow.payload, ProductionBatchRecordV1.serializer(), 16_384)
        requireLocalSalesSource(
            record.scope.value() == access.scope &&
                record.view.batchId == request.batchId &&
                record.view.revision == currentRow.domainRevision(),
        )
        currentRow.revision to record.view
    }
    val resources = productionBatchResources(request.batchId, access.actorId)

    return when (request) {
        is LocalProductionBatchRequestV1.SendProduction -> when {
            current != null -> refuse(LocalProductionBatchRefusalV1.BATCH_ALREADY_EXISTS)
            else -> {
                val actualIssued = mutableListOf<LocalProductionIngredientIssueV1>()
                for (issue in request.issuedIngredients) {
                    val issuedCost = try {
                        access.debitWarehouseStock(
                            skuId = issue.ingredientSkuId,
                            warehouseId = request.warehouseId,
                            quantity = issue.quantity,
                            sourceEventId = productionStockEventId(
                                "v2.production-issue",
                                "${request.batchId.value}/${issue.ingredientSkuId.value}",
                            ),
                            sliceOwnerId = request.batchId,
                            movement = LocalStockProductionMovementKind.ISSUE_INGREDIENT,
                        )
                    } catch (rejected: LocalStockRejected) {
                        return refuse(mapStockFailure(
                            rejected.failure,
                            LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK,
                            LocalProductionBatchRefusalV1.BATCH_ALREADY_EXISTS,
                        ))
                    } catch (rejected: InventoryRejection) {
                        return refuse(mapInventoryFailure(
                            rejected.failure,
                            LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK,
                            LocalProductionBatchRefusalV1.BATCH_ALREADY_EXISTS,
                        ))
                    }
                    // Authoritative warehouse valuation cost replaces any caller-supplied cost figure.
                    actualIssued += LocalProductionIngredientIssueV1(
                        ingredientSkuId = issue.ingredientSkuId,
                        quantity = issue.quantity,
                        issuedCost = issuedCost,
                    )
                }
                val currency = actualIssued.first().issuedCost.currency
                if (actualIssued.any { it.issuedCost.currency != currency }) {
                    return refuse(LocalProductionBatchRefusalV1.UNIT_MISMATCH)
                }
                var totalCostMinor = 0L
                for (issue in actualIssued) {
                    totalCostMinor = checkedAddProductionNonNegative(totalCostMinor, issue.issuedCost.minor)
                        ?: return refuse(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW)
                }
                val totalCost = Money(currency, totalCostMinor)
                val zeroQty = Quantity(request.estimatedYield.unitId, 0L, request.estimatedYield.scale)
                val created = LocalProductionBatchViewV1(
                    batchId = request.batchId,
                    revision = Revision(0),
                    recipeId = request.recipeId,
                    recipeRevision = request.recipeRevision,
                    outputSkuId = request.outputSkuId,
                    warehouseId = request.warehouseId,
                    state = LocalProductionBatchStateV1.IN_PROGRESS_WIP,
                    estimatedYield = request.estimatedYield,
                    actualFinishedYield = null,
                    totalWasteQuantity = zeroQty,
                    sellableAssembledRemaining = zeroQty,
                    issuedIngredients = actualIssued,
                    totalIssuedCost = totalCost,
                    releasedFinishedCost = Money(currency, 0L),
                    recordedWasteCost = Money(currency, 0L),
                    componentReconsumptionCount = 0,
                    assembledSales = emptyList(),
                    wasteReasons = emptyList(),
                    sentAt = access.now,
                    releasedAt = null,
                )
                LocalStockProductionPlanOutcome.Apply(
                    LocalStockProductionCompanionResult(
                        result = LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Recorded(created)),
                        companionWrites = listOf(write(created, null)),
                        companionClaims = listOf(ClaimChange.Acquire(LocalProductionBatchCodec.idClaim(request.batchId), request.batchId)),
                        companionResources = resources,
                        effectId = request.batchId,
                    ),
                )
            }
        }

        is LocalProductionBatchRequestV1.RecordWipWaste -> when {
            current == null -> refuse(LocalProductionBatchRefusalV1.BATCH_NOT_FOUND)
            current.second.revision != request.expectedRevision -> refuse(LocalProductionBatchRefusalV1.REVISION_CONFLICT)
            current.second.state != LocalProductionBatchStateV1.IN_PROGRESS_WIP -> refuse(LocalProductionBatchRefusalV1.YIELD_ALREADY_POSTED)
            request.wasteQuantity.unitId != current.second.estimatedYield.unitId ||
                request.wasteQuantity.scale != current.second.estimatedYield.scale -> refuse(LocalProductionBatchRefusalV1.UNIT_MISMATCH)
            else -> {
                val nextWasteScaled = checkedAddProductionNonNegative(
                    current.second.totalWasteQuantity.scaled,
                    request.wasteQuantity.scaled,
                ) ?: return refuse(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW)
                val next = current.second.copy(
                    revision = current.second.revision.next(),
                    totalWasteQuantity = Quantity(
                        current.second.totalWasteQuantity.unitId,
                        nextWasteScaled,
                        current.second.totalWasteQuantity.scale,
                    ),
                    wasteReasons = (current.second.wasteReasons + request.reason.trim()).takeLast(16),
                )
                LocalStockProductionPlanOutcome.Apply(
                    LocalStockProductionCompanionResult(
                        result = LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Recorded(next)),
                        companionWrites = listOf(write(next, current.first)),
                        companionClaims = emptyList(),
                        companionResources = resources,
                        effectId = request.batchId,
                    ),
                )
            }
        }

        is LocalProductionBatchRequestV1.PostFinishedYield -> when {
            current == null -> refuse(LocalProductionBatchRefusalV1.BATCH_NOT_FOUND)
            current.second.revision != request.expectedRevision -> refuse(LocalProductionBatchRefusalV1.REVISION_CONFLICT)
            current.second.state == LocalProductionBatchStateV1.RELEASED -> refuse(LocalProductionBatchRefusalV1.YIELD_ALREADY_POSTED)
            request.actualYield.unitId != current.second.estimatedYield.unitId ||
                request.actualYield.scale != current.second.estimatedYield.scale -> refuse(LocalProductionBatchRefusalV1.UNIT_MISMATCH)
            request.wasteCostAllocation.currency != current.second.totalIssuedCost.currency ||
                request.wasteCostAllocation.minor > current.second.totalIssuedCost.minor -> refuse(LocalProductionBatchRefusalV1.WASTE_COST_EXCEEDS_ISSUED_COST)
            request.actualYield.scaled == 0L &&
                request.wasteCostAllocation.minor != current.second.totalIssuedCost.minor -> refuse(LocalProductionBatchRefusalV1.ZERO_YIELD_REQUIRES_FULL_WASTE_COST)
            else -> {
                val nextWasteScaled = checkedAddProductionNonNegative(
                    current.second.totalWasteQuantity.scaled,
                    request.finalWasteQuantity.scaled,
                ) ?: return refuse(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW)
                val releasedCost = Money(
                    current.second.totalIssuedCost.currency,
                    current.second.totalIssuedCost.minor - request.wasteCostAllocation.minor,
                )
                if (request.actualYield.scaled > 0L) {
                    try {
                        access.creditWarehouseStock(
                            skuId = current.second.outputSkuId,
                            warehouseId = current.second.warehouseId,
                            quantity = request.actualYield,
                            value = releasedCost,
                            sourceEventId = productionStockEventId("v2.production-yield", request.batchId.value),
                            sliceOwnerId = request.batchId,
                        )
                    } catch (rejected: LocalStockRejected) {
                        return refuse(mapStockFailure(
                            rejected.failure,
                            LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE,
                            LocalProductionBatchRefusalV1.YIELD_ALREADY_POSTED,
                        ))
                    } catch (rejected: InventoryRejection) {
                        return refuse(mapInventoryFailure(
                            rejected.failure,
                            LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE,
                            LocalProductionBatchRefusalV1.YIELD_ALREADY_POSTED,
                        ))
                    }
                }
                val next = current.second.copy(
                    revision = current.second.revision.next(),
                    state = LocalProductionBatchStateV1.RELEASED,
                    actualFinishedYield = request.actualYield,
                    totalWasteQuantity = Quantity(
                        current.second.totalWasteQuantity.unitId,
                        nextWasteScaled,
                        current.second.totalWasteQuantity.scale,
                    ),
                    sellableAssembledRemaining = request.actualYield,
                    releasedFinishedCost = releasedCost,
                    recordedWasteCost = request.wasteCostAllocation,
                    releasedAt = access.now,
                )
                LocalStockProductionPlanOutcome.Apply(
                    LocalStockProductionCompanionResult(
                        result = LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Recorded(next)),
                        companionWrites = listOf(write(next, current.first)),
                        companionClaims = emptyList(),
                        companionResources = resources,
                        effectId = request.batchId,
                    ),
                )
            }
        }

        is LocalProductionBatchRequestV1.RecordAssembledSale -> {
            val existingSaleClaim = access.claim(LocalProductionBatchCodec.assembledSaleClaim(request.batchId, request.saleId))
            when {
                current == null -> refuse(LocalProductionBatchRefusalV1.BATCH_NOT_FOUND)
                current.second.revision != request.expectedRevision -> refuse(LocalProductionBatchRefusalV1.REVISION_CONFLICT)
                current.second.state != LocalProductionBatchStateV1.RELEASED -> refuse(LocalProductionBatchRefusalV1.ESTIMATED_YIELD_NOT_SELLABLE)
                request.quantity.unitId != current.second.sellableAssembledRemaining.unitId ||
                    request.quantity.scale != current.second.sellableAssembledRemaining.scale -> refuse(LocalProductionBatchRefusalV1.UNIT_MISMATCH)
                existingSaleClaim != null ||
                    current.second.assembledSales.any { it.saleId == request.saleId } -> refuse(LocalProductionBatchRefusalV1.DUPLICATE_ASSEMBLED_SALE)
                request.quantity.scaled > current.second.sellableAssembledRemaining.scaled -> refuse(LocalProductionBatchRefusalV1.INSUFFICIENT_ASSEMBLED_STOCK)
                else -> {
                    try {
                        // Selling assembled stocked output debits ONLY the finished SKU balance and NEVER reconsumes raw components.
                        access.debitWarehouseStock(
                            skuId = current.second.outputSkuId,
                            warehouseId = current.second.warehouseId,
                            quantity = request.quantity,
                            sourceEventId = productionStockEventId(
                                "v2.production-sale",
                                "${request.batchId.value}/${request.saleId.value}",
                            ),
                            sliceOwnerId = request.batchId,
                            movement = LocalStockProductionMovementKind.SALE_ASSEMBLED,
                        )
                    } catch (rejected: LocalStockRejected) {
                        return refuse(mapStockFailure(
                            rejected.failure,
                            LocalProductionBatchRefusalV1.INSUFFICIENT_ASSEMBLED_STOCK,
                            LocalProductionBatchRefusalV1.DUPLICATE_ASSEMBLED_SALE,
                        ))
                    } catch (rejected: InventoryRejection) {
                        return refuse(mapInventoryFailure(
                            rejected.failure,
                            LocalProductionBatchRefusalV1.INSUFFICIENT_ASSEMBLED_STOCK,
                            LocalProductionBatchRefusalV1.DUPLICATE_ASSEMBLED_SALE,
                        ))
                    }
                    val next = current.second.copy(
                        revision = current.second.revision.next(),
                        sellableAssembledRemaining = Quantity(
                            current.second.sellableAssembledRemaining.unitId,
                            current.second.sellableAssembledRemaining.scaled - request.quantity.scaled,
                            current.second.sellableAssembledRemaining.scale,
                        ),
                        componentReconsumptionCount = 0,
                        assembledSales = (current.second.assembledSales + LocalAssembledSaleRecordV1(
                            saleId = request.saleId,
                            quantitySold = request.quantity,
                            consumesComponentsOnSale = false,
                            recordedAt = access.now,
                        )).takeLast(64),
                    )
                    LocalStockProductionPlanOutcome.Apply(
                        LocalStockProductionCompanionResult(
                            result = LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Recorded(next)),
                            companionWrites = listOf(write(next, current.first)),
                            companionClaims = listOf(ClaimChange.Acquire(LocalProductionBatchCodec.assembledSaleClaim(request.batchId, request.saleId), request.batchId)),
                            companionResources = resources,
                            effectId = request.batchId,
                        ),
                    )
                }
            }
        }
    }
    } catch (_: LocalSalesWireCapacityExceeded) {
        refuse(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW)
    } catch (_: LocalSalesCapacityExceeded) {
        refuse(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW)
    } catch (_: LocalStockHydrationCapacityUnavailable) {
        refuse(LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE)
    } catch (_: LocalSalesSourceUnavailable) {
        refuse(LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE)
    } catch (rejected: LocalStockRejected) {
        if (rejected.failure.isStorageCorruption()) throw rejected
        refuse(LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE)
    } catch (_: InventoryRejection) {
        refuse(LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE)
    } catch (_: ArithmeticException) {
        refuse(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW)
    }
}

public class LocalProductionBatchHandler(
    private val stock: LocalStockRepository,
) : MasterStreamingCommandHandler,
    LocalMasterRpcRetainedResultAccessProvider,
    MasterRetainedResultDisclosureProvider {
    override public val key: CommandKey = LocalProductionBatchCodec.COMMAND
    override public val writableKinds: Set<String> =
        StockRelationalKindsV2.all - StockRelationalKindsV2.ACTIVATION + setOf(LocalProductionBatchCodec.KIND)
    override public val claimNamespaces: Set<String> =
        LocalStockStoreProfile.inventoryClaimNamespaces + setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalProductionBatchCodec.normalize(input)
    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { LocalProductionBatchCodec.normalize(normalized) == normalized }.getOrDefault(false)

    private fun costDisclosureRequirement(scope: BranchScope, base: AuthorizationRequirement): AuthorizationRequirement =
        AuthorizationRequirement(
            Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM),
            scope,
            checkNotNull(base.binding).copy(reasonCode = "production.batch.cost_disclosure"),
        )

    override public fun retainedResultDisclosureRequirements(
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalProductionBatchCodec.decode(normalized)
        val base = productionBatchAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest)
        return listOf(costDisclosureRequirement(context.scope, base))
    }

    override public fun rpcRetainedResultRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(supportsRpcWorkflow(profile, normalized) && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalProductionBatchCodec.decode(normalized)
        val base = productionBatchAuthorizationRequirement(
            context.scope,
            request,
            context.operationId,
            context.semanticDigest,
        )
        // Retained LocalProductionBatchResultV1.Recorded contains ingredient and batch costs;
        // enforce separate INVENTORY_COST_READ authority before disclosing retained results.
        return listOf(base, costDisclosureRequirement(context.scope, base))
    }

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedStreamingMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalProductionBatchCodec.decode(normalized)
        val req = productionBatchAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest)
        // Fresh execute() replies also return LocalProductionBatchResultV1.Recorded containing
        // authoritative ingredient costs and issued/released/waste totals; enforce separate
        // INVENTORY_COST_READ authority at the Master before executing or returning the reply.
        val costReq = costDisclosureRequirement(context.scope, req)
        val resources = productionBatchResources(request.batchId, context.originalActorId)
        return object : PreparedStreamingMutation() {
            override val requirement: AuthorizationRequirement = req
            override val additionalRequirements: List<AuthorizationRequirement> = listOf(costReq)
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(RecoveryResourceKind.STOCK, RecoveryResourceKind.AUTHORIZATION)
            override val allowsActionApproval: Boolean = false
            override suspend fun propose(
                authorization: AuthorizedAction,
                recordedAt: UtcInstant,
                sink: StreamedCommandSink,
            ): StreamedMutationDecision {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return try {
                    stock.executeProductionBatch(view, context, normalized, sink, recordedAt) { access ->
                        planProductionBatch(access, request)
                    }
                } catch (_: LocalSalesWireCapacityExceeded) {
                    StreamedMutationDecision.Reject("sales.production-batch.refused",
                        LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Refused(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW)))
                } catch (_: LocalStockHydrationCapacityUnavailable) {
                    StreamedMutationDecision.Reject("sales.production-batch.refused",
                        LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Refused(LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE)))
                } catch (_: LocalSalesSourceUnavailable) {
                    StreamedMutationDecision.Reject("sales.production-batch.refused",
                        LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Refused(LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE)))
                } catch (rejected: LocalStockRejected) {
                    if (rejected.failure.isStorageCorruption()) throw rejected
                    StreamedMutationDecision.Reject("sales.production-batch.refused",
                        LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Refused(
                            if (rejected.failure == LocalStockFailure.BOUND_EXCEEDED) LocalProductionBatchRefusalV1.TOTAL_OVERFLOW
                            else LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE,
                        )))
                } catch (_: InventoryRejection) {
                    StreamedMutationDecision.Reject("sales.production-batch.refused",
                        LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Refused(LocalProductionBatchRefusalV1.STOCK_UNAVAILABLE)))
                }
            }
        }
    }
}

public class LocalProductionBatchCompositeVerifier : LocalStockRelationalCompositeVerifier {
    override public val commands: Set<CommandKey> = setOf(LocalProductionBatchCodec.COMMAND)
    override public val requiresStandardStockTransitions: Boolean = false

    override public suspend fun requireOriginalSource(
        original: RetainedOriginalV2,
        observation: StreamedSourceObservationV2.Aggregate,
    ) {
        error("sales.production-batch.unexpected_aggregate_source")
    }

    override public suspend fun requireComplete(
        original: RetainedStreamedCommand,
        stock: LocalStockRelationalInspection,
    ) {
        check(original.identity.producer.command == LocalProductionBatchCodec.COMMAND &&
            LocalProductionBatchCodec.normalize(original.normalized) == original.normalized)
        val request = LocalProductionBatchCodec.decode(original.normalized)
        requireProductionBatchStockProducer(original, stock) { access ->
            planProductionBatch(access, request)
        }
    }
}

public class LocalProductionBatchReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalProductionBatchCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalProductionBatchQueryV1.serializer(), 512),
            LocalProductionBatchQueryV1.serializer(), 512)
    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalProductionBatchQueryV1.serializer(), 512)
        val found = readProductionBatch(view, query.batchId)?.value
        val result: LocalProductionBatchReadResultV1 = if (found == null) LocalProductionBatchReadResultV1.NotFound
            else LocalProductionBatchReadResultV1.Found(found)
        val binding = ActionBinding(query.batchId, Revision(0), context.semanticDigest, null, "production.batch.read")
        // LocalProductionBatchViewV1 carries ingredient costs plus issued/released/waste totals;
        // enforce both INVENTORY_QUANTITY_READ and separate INVENTORY_COST_READ at the Master.
        val required = listOf(
            SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.INVENTORY_COST_READ,
        ).map { action ->
            AuthorizationRequirement(Permission(action, PermissionVerb.PERFORM), context.scope, binding)
        }
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(
                    authorizations.size == required.size &&
                        authorizations.zip(required).all { (auth, req) ->
                            auth.principalKind == PrincipalKind.LOCAL_EMPLOYEE && auth.isBoundTo(req, context.actorId)
                        },
                )
                return localSalesEncode(result, LocalProductionBatchReadResultV1.serializer(), 16_384)
            }
        }
    }
}

private fun checkedAddProductionNonNegative(a: Long, b: Long): Long? {
    if (a < 0L || b < 0L || a > Long.MAX_VALUE - b) return null
    return a + b
}
