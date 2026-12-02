package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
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

internal fun proposeProductionBatch(
    scope: BranchScope,
    request: LocalProductionBatchRequestV1,
    current: LocalSalesRow<LocalProductionBatchViewV1>?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalProductionBatchRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject(
            "sales.production-batch.refused",
            LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Refused(reason)),
        )
    fun write(view: LocalProductionBatchViewV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalProductionBatchCodec.key(view.batchId),
            before?.revision,
            LocalProductionBatchCodec.SCHEMA,
            localSalesEncode(ProductionBatchRecordV1(LocalSalesScope.from(scope), view), ProductionBatchRecordV1.serializer(), 16_384),
        )

    return when (request) {
        is LocalProductionBatchRequestV1.SendProduction -> when {
            current != null -> refuse(LocalProductionBatchRefusalV1.BATCH_ALREADY_EXISTS)
            else -> {
                val currency = request.issuedIngredients.first().issuedCost.currency
                val totalCost = Money(currency, request.issuedIngredients.sumOf { it.issuedCost.minor })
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
                    issuedIngredients = request.issuedIngredients,
                    totalIssuedCost = totalCost,
                    releasedFinishedCost = Money(currency, 0L),
                    recordedWasteCost = Money(currency, 0L),
                    componentReconsumptionCount = 0,
                    assembledSales = emptyList(),
                    wasteReasons = emptyList(),
                    sentAt = recordedAt,
                    releasedAt = null,
                )
                ProposedOutcome.Apply(
                    LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Recorded(created)),
                    listOf(write(created, null)),
                    listOf(ClaimChange.Acquire(LocalProductionBatchCodec.idClaim(request.batchId), request.batchId)),
                )
            }
        }
        is LocalProductionBatchRequestV1.RecordWipWaste -> when {
            current == null -> refuse(LocalProductionBatchRefusalV1.BATCH_NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalProductionBatchRefusalV1.REVISION_CONFLICT)
            current.value.state != LocalProductionBatchStateV1.IN_PROGRESS_WIP -> refuse(LocalProductionBatchRefusalV1.YIELD_ALREADY_POSTED)
            request.wasteQuantity.unitId != current.value.estimatedYield.unitId ||
                request.wasteQuantity.scale != current.value.estimatedYield.scale -> refuse(LocalProductionBatchRefusalV1.UNIT_MISMATCH)
            else -> {
                val next = current.value.copy(
                    revision = current.value.revision.next(),
                    totalWasteQuantity = Quantity(
                        current.value.totalWasteQuantity.unitId,
                        current.value.totalWasteQuantity.scaled + request.wasteQuantity.scaled,
                        current.value.totalWasteQuantity.scale,
                    ),
                    wasteReasons = (current.value.wasteReasons + request.reason.trim()).takeLast(16),
                )
                ProposedOutcome.Apply(LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Recorded(next)), listOf(write(next, current.stored)), emptyList())
            }
        }
        is LocalProductionBatchRequestV1.PostFinishedYield -> when {
            current == null -> refuse(LocalProductionBatchRefusalV1.BATCH_NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalProductionBatchRefusalV1.REVISION_CONFLICT)
            current.value.state == LocalProductionBatchStateV1.RELEASED -> refuse(LocalProductionBatchRefusalV1.YIELD_ALREADY_POSTED)
            request.actualYield.unitId != current.value.estimatedYield.unitId ||
                request.actualYield.scale != current.value.estimatedYield.scale -> refuse(LocalProductionBatchRefusalV1.UNIT_MISMATCH)
            request.wasteCostAllocation.currency != current.value.totalIssuedCost.currency ||
                request.wasteCostAllocation.minor > current.value.totalIssuedCost.minor -> refuse(LocalProductionBatchRefusalV1.WASTE_COST_EXCEEDS_ISSUED_COST)
            else -> {
                val releasedCost = Money(current.value.totalIssuedCost.currency, current.value.totalIssuedCost.minor - request.wasteCostAllocation.minor)
                val next = current.value.copy(
                    revision = current.value.revision.next(),
                    state = LocalProductionBatchStateV1.RELEASED,
                    actualFinishedYield = request.actualYield,
                    totalWasteQuantity = Quantity(
                        current.value.totalWasteQuantity.unitId,
                        current.value.totalWasteQuantity.scaled + request.finalWasteQuantity.scaled,
                        current.value.totalWasteQuantity.scale,
                    ),
                    sellableAssembledRemaining = request.actualYield,
                    releasedFinishedCost = releasedCost,
                    recordedWasteCost = request.wasteCostAllocation,
                    releasedAt = recordedAt,
                )
                ProposedOutcome.Apply(LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Recorded(next)), listOf(write(next, current.stored)), emptyList())
            }
        }
        is LocalProductionBatchRequestV1.RecordAssembledSale -> when {
            current == null -> refuse(LocalProductionBatchRefusalV1.BATCH_NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalProductionBatchRefusalV1.REVISION_CONFLICT)
            current.value.state != LocalProductionBatchStateV1.RELEASED -> refuse(LocalProductionBatchRefusalV1.ESTIMATED_YIELD_NOT_SELLABLE)
            request.quantity.unitId != current.value.sellableAssembledRemaining.unitId ||
                request.quantity.scale != current.value.sellableAssembledRemaining.scale -> refuse(LocalProductionBatchRefusalV1.UNIT_MISMATCH)
            current.value.assembledSales.any { it.saleId == request.saleId } -> refuse(LocalProductionBatchRefusalV1.DUPLICATE_ASSEMBLED_SALE)
            request.quantity.scaled > current.value.sellableAssembledRemaining.scaled -> refuse(LocalProductionBatchRefusalV1.INSUFFICIENT_ASSEMBLED_STOCK)
            else -> {
                val next = current.value.copy(
                    revision = current.value.revision.next(),
                    sellableAssembledRemaining = Quantity(
                        current.value.sellableAssembledRemaining.unitId,
                        current.value.sellableAssembledRemaining.scaled - request.quantity.scaled,
                        current.value.sellableAssembledRemaining.scale,
                    ),
                    // Selling assembled stocked output NEVER reconsumes raw components.
                    componentReconsumptionCount = 0,
                    assembledSales = (current.value.assembledSales + LocalAssembledSaleRecordV1(
                        saleId = request.saleId,
                        quantitySold = request.quantity,
                        consumesComponentsOnSale = false,
                        recordedAt = recordedAt,
                    )).takeLast(64),
                )
                ProposedOutcome.Apply(LocalProductionBatchCodec.result(LocalProductionBatchResultV1.Recorded(next)), listOf(write(next, current.stored)), emptyList())
            }
        }
    }
}

public class LocalProductionBatchHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalProductionBatchCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalProductionBatchCodec.KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalProductionBatchCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalProductionBatchCodec.decode(normalized)
        val current = readProductionBatch(view, request.batchId)
        val req = productionBatchAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val resources = productionBatchResources(request.batchId, context.originalActorId)
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return proposeProductionBatch(context.scope, request, current, recordedAt)
            }
        }
    }
}

public class LocalProductionBatchReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalProductionBatchCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalProductionBatchQueryV1.serializer(), 512),
            LocalProductionBatchQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalProductionBatchQueryV1.serializer(), 512)
        val found = readProductionBatch(view, query.batchId)?.value
        val result: LocalProductionBatchReadResultV1 = if (found == null) LocalProductionBatchReadResultV1.NotFound
            else LocalProductionBatchReadResultV1.Found(found)
        val binding = ActionBinding(query.batchId, Revision(0), context.semanticDigest, null, "production.batch.read")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM), context.scope, binding))
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(result, LocalProductionBatchReadResultV1.serializer(), 16_384)
            }
        }
    }
}
