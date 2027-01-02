package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.PurchaseOrderLineV1
import com.ukkera.pos.inventory.PurchaseOrderV1
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.store.LocalStockHydrationCapacityUnavailable
import com.ukkera.pos.inventory.store.LocalStockPlanningPositionSnapshotV1
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.inventory.store.LocalStockStoreProfile
import com.ukkera.pos.inventory.store.StoreJsonProfiles
import com.ukkera.pos.inventory.store.planningPositions
import com.ukkera.pos.inventory.store.purchaseAllowanceFacts
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Distinct pre-PO purchase requisition and reorder proposal lifecycle (#21, Blueprint 4.8).
 * Captures the need, SKU/warehouse/quantity/date lines, authoritative requester, and explicit
 * review outcome (`APPROVED_FOR_PO` or `REJECTED`) without posting stock, purchase orders,
 * supplier debt, or payments.
 */
@Serializable
public enum class LocalPurchaseRequisitionKindV1 {
    PURCHASE_REQUISITION,
    REORDER_PROPOSAL,
}

@Serializable
public enum class LocalPurchaseRequisitionStatusV1 {
    PENDING_REVIEW,
    APPROVED_FOR_PO,
    REJECTED,
}

@Serializable
public enum class LocalPurchaseRequisitionReviewDecisionV1 {
    APPROVE_FOR_PO,
    REJECT,
}

/** Optional per-(SKU, warehouse) min/max & lead-time replenishment rule (#21, LF-PUR-01). */
@Serializable
public data class LocalReorderPlanningRuleV1(
    public val ruleId: DomainId,
    public val revision: Revision,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val minQuantity: Quantity,
    public val maxQuantity: Quantity,
    public val leadTimeDays: Int,
    public val dailyProjectedDemand: Quantity,
    public val active: Boolean,
    public val updatedByActorId: DomainId,
    public val updatedAt: UtcInstant,
) {
    init {
        require(revision.value >= 1L)
        require(leadTimeDays in 0..365)
        require(minQuantity.unitId == maxQuantity.unitId && minQuantity.scale == maxQuantity.scale)
        require(dailyProjectedDemand.unitId == minQuantity.unitId && dailyProjectedDemand.scale == minQuantity.scale)
        require(minQuantity.scaled >= 0L && maxQuantity.scaled > 0L && maxQuantity.scaled >= minQuantity.scaled)
        require(dailyProjectedDemand.scaled >= 0L)
        checkedMulLong(dailyProjectedDemand.scaled, leadTimeDays.toLong())
    }

    public fun projectedDemand(): Quantity = Quantity(
        dailyProjectedDemand.unitId,
        checkedMulLong(dailyProjectedDemand.scaled, leadTimeDays.toLong()),
        dailyProjectedDemand.scale,
    )
}

/**
 * Immutable Master-verified planning basis attached to a generated REORDER_PROPOSAL line.
 * Keeps sellable stock, active reservations, quarantined units, confirmed outstanding receipts,
 * and lead-time projected demand strictly separate (expected receipts never inflate sellable stock).
 */
@Serializable
public data class LocalReorderBasisSnapshotV1(
    public val ruleId: DomainId,
    public val minQuantity: Quantity,
    public val maxQuantity: Quantity,
    public val leadTimeDays: Int,
    public val sellableQuantity: Quantity,
    public val reservedQuantity: Quantity,
    public val quarantinedQuantity: Quantity,
    public val expectedReceiptsQuantity: Quantity,
    public val projectedDemandQuantity: Quantity,
    public val suggestedQuantity: Quantity,
) {
    init {
        require(leadTimeDays in 0..365)
        val unitId = minQuantity.unitId
        val scale = minQuantity.scale
        require(
            listOf(
                maxQuantity, sellableQuantity, reservedQuantity, quarantinedQuantity,
                expectedReceiptsQuantity, projectedDemandQuantity, suggestedQuantity,
            ).all { it.unitId == unitId && it.scale == scale },
        )
        require(minQuantity.scaled >= 0L && maxQuantity.scaled > 0L && maxQuantity.scaled >= minQuantity.scaled)
        require(
            sellableQuantity.scaled >= 0L && reservedQuantity.scaled >= 0L && quarantinedQuantity.scaled >= 0L &&
                expectedReceiptsQuantity.scaled >= 0L && projectedDemandQuantity.scaled >= 0L,
        )
        suggestedQuantity.requirePositive()
        val position = checkedSubLong(checkedAddLong(sellableQuantity.scaled, expectedReceiptsQuantity.scaled), projectedDemandQuantity.scaled)
        require(position < minQuantity.scaled) { "Reorder basis must reflect a below-minimum shortfall" }
        require(suggestedQuantity.scaled == checkedSubLong(maxQuantity.scaled, position)) {
            "Suggested quantity must equal maxQuantity - (sellable + expectedReceipts - projectedDemand)"
        }
    }
}

/** Live Master-computed reorder proposal suggestion showing each planning basis quantity separately. */
@Serializable
public data class LocalReorderProposalSuggestionV1(
    public val ruleId: DomainId,
    public val ruleRevision: Revision,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val minQuantity: Quantity,
    public val maxQuantity: Quantity,
    public val leadTimeDays: Int,
    public val dailyProjectedDemand: Quantity,
    public val sellableQuantity: Quantity,
    public val reservedQuantity: Quantity,
    public val quarantinedQuantity: Quantity,
    public val expectedReceiptsQuantity: Quantity,
    public val projectedDemandQuantity: Quantity,
    public val belowMinimum: Boolean,
    public val suggestedQuantity: Quantity,
) {
    public fun toBasisSnapshot(): LocalReorderBasisSnapshotV1 {
        require(belowMinimum && suggestedQuantity.scaled > 0L) { "No reorder shortfall for rule $ruleId" }
        return LocalReorderBasisSnapshotV1(
            ruleId = ruleId,
            minQuantity = minQuantity,
            maxQuantity = maxQuantity,
            leadTimeDays = leadTimeDays,
            sellableQuantity = sellableQuantity,
            reservedQuantity = reservedQuantity,
            quarantinedQuantity = quarantinedQuantity,
            expectedReceiptsQuantity = expectedReceiptsQuantity,
            projectedDemandQuantity = projectedDemandQuantity,
            suggestedQuantity = suggestedQuantity,
        )
    }
}

@Serializable
public data class LocalPurchaseRequisitionLineV1(
    public val lineId: DomainId,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val quantity: Quantity,
    public val neededByDate: BusinessDate? = null,
    public val note: String? = null,
    public val planningBasis: LocalReorderBasisSnapshotV1? = null,
) {
    init {
        quantity.requirePositive()
        note?.let { require(it.length in 1..256 && it.none(Char::isISOControl)) }
        planningBasis?.let { basis ->
            require(basis.suggestedQuantity == quantity) { "Line quantity must match Master planning basis suggestion" }
        }
    }
}

@Serializable
public data class LocalPurchaseRequisitionV1(
    public val requisitionId: DomainId,
    public val revision: Revision,
    public val kind: LocalPurchaseRequisitionKindV1,
    public val needSummary: String,
    public val requestedDate: BusinessDate,
    public val requesterActorId: DomainId,
    public val preferredSupplierId: DomainId? = null,
    public val lines: List<LocalPurchaseRequisitionLineV1>,
    public val status: LocalPurchaseRequisitionStatusV1,
    public val submittedAt: UtcInstant,
    public val reviewedByActorId: DomainId? = null,
    public val reviewedAt: UtcInstant? = null,
    public val reviewNote: String? = null,
) {
    /** Strips protected stock-quantity snapshots for readers/reviewers without INVENTORY_QUANTITY_READ. */
    public fun withoutPlanningBasis(): LocalPurchaseRequisitionV1 = copy(
        lines = lines.map { it.copy(planningBasis = null) },
    )

    init {
        require(revision.value >= 1L)
        require(needSummary.length in 1..256 && needSummary.isNotBlank() && needSummary.none(Char::isISOControl))
        require(lines.size in 1..24 && lines.map { it.lineId }.distinct().size == lines.size)
        reviewNote?.let { require(it.length in 1..256 && it.isNotBlank() && it.none(Char::isISOControl)) }
        when (status) {
            LocalPurchaseRequisitionStatusV1.PENDING_REVIEW ->
                require(reviewedByActorId == null && reviewedAt == null && reviewNote == null)
            LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO,
            LocalPurchaseRequisitionStatusV1.REJECTED ->
                require(reviewedByActorId != null && reviewedAt != null && reviewNote != null)
        }
    }
}

@Serializable
public sealed interface LocalPurchaseRequisitionRequestV1 {
    public val requisitionId: DomainId

    @Serializable @SerialName("SUBMIT")
    public data class Submit(
        override val requisitionId: DomainId,
        public val kind: LocalPurchaseRequisitionKindV1,
        public val needSummary: String,
        public val requestedDate: BusinessDate,
        public val preferredSupplierId: DomainId? = null,
        public val lines: List<LocalPurchaseRequisitionLineV1>,
    ) : LocalPurchaseRequisitionRequestV1 {
        init {
            require(needSummary.length in 1..256 && needSummary.isNotBlank() && needSummary.none(Char::isISOControl))
            require(lines.size in 1..24 && lines.map { it.lineId }.distinct().size == lines.size)
        }
    }

    @Serializable @SerialName("REVIEW")
    public data class Review(
        override val requisitionId: DomainId,
        public val expectedRevision: Revision,
        public val decision: LocalPurchaseRequisitionReviewDecisionV1,
        public val reviewNote: String,
    ) : LocalPurchaseRequisitionRequestV1 {
        init {
            require(expectedRevision.value >= 1L)
            require(reviewNote.length in 1..256 && reviewNote.isNotBlank() && reviewNote.none(Char::isISOControl))
        }
    }

    @Serializable @SerialName("CONFIGURE_PLANNING_RULE")
    public data class ConfigurePlanningRule(
        override val requisitionId: DomainId,
        public val expectedRevision: Revision? = null,
        public val skuId: DomainId,
        public val warehouseId: DomainId,
        public val minQuantity: Quantity,
        public val maxQuantity: Quantity,
        public val leadTimeDays: Int,
        public val dailyProjectedDemand: Quantity,
        public val active: Boolean = true,
    ) : LocalPurchaseRequisitionRequestV1 {
        init {
            expectedRevision?.let { require(it.value >= 1L) }
            require(leadTimeDays in 0..365)
            require(minQuantity.unitId == maxQuantity.unitId && minQuantity.scale == maxQuantity.scale)
            require(dailyProjectedDemand.unitId == minQuantity.unitId && dailyProjectedDemand.scale == minQuantity.scale)
            require(minQuantity.scaled >= 0L && maxQuantity.scaled > 0L && maxQuantity.scaled >= minQuantity.scaled)
            require(dailyProjectedDemand.scaled >= 0L)
            checkedMulLong(dailyProjectedDemand.scaled, leadTimeDays.toLong())
        }
    }
}

@Serializable
public enum class LocalPurchaseRequisitionRefusalV1 {
    ALREADY_EXISTS,
    NOT_FOUND,
    STALE_REVISION,
    ALREADY_REVIEWED,
    SKU_REQUIRED,
    UNIT_MISMATCH,
    WAREHOUSE_REQUIRED,
    SUPPLIER_REQUIRED,
    PLANNING_RULE_REQUIRED,
    PLANNING_RULE_TARGET_CONFLICT,
    PLANNING_BASIS_MISMATCH,
    CAPACITY_UNAVAILABLE,
}

@Serializable
public sealed interface LocalPurchaseRequisitionResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val requisition: LocalPurchaseRequisitionV1) : LocalPurchaseRequisitionResultV1

    @Serializable @SerialName("PLANNING_RULE_RECORDED")
    public data class PlanningRuleRecorded(public val rule: LocalReorderPlanningRuleV1) : LocalPurchaseRequisitionResultV1

    @Serializable @SerialName("REFUSED")
    public data class Refused(
        public val requisitionId: DomainId,
        public val reason: LocalPurchaseRequisitionRefusalV1,
    ) : LocalPurchaseRequisitionResultV1
}

@Serializable
public data class LocalPurchaseRequisitionQueryV1(
    public val requisitionId: DomainId? = null,
    public val after: DomainId? = null,
    public val limit: Int = DEFAULT_PAGE_SIZE,
    public val statusFilter: LocalPurchaseRequisitionStatusV1? = null,
    public val includePlanningSuggestions: Boolean = false,
    public val includeRequisitions: Boolean = true,
    public val includePlanningRules: Boolean = true,
    public val planningRuleId: DomainId? = null,
    public val planningRuleAfter: DomainId? = null,
    public val planningRuleLimit: Int = DEFAULT_PLANNING_RULE_PAGE_SIZE,
) {
    init {
        require(limit in 1..MAX_PAGE_SIZE)
        require(planningRuleLimit in 1..MAX_PLANNING_RULE_PAGE_SIZE)
        require(requisitionId == null || (after == null && statusFilter == null && planningRuleId == null && planningRuleAfter == null && includeRequisitions))
        require(planningRuleId == null || (planningRuleAfter == null && includePlanningSuggestions && includePlanningRules))
        require(planningRuleAfter == null || (includePlanningSuggestions && includePlanningRules))
        require(includeRequisitions || (includePlanningSuggestions && includePlanningRules))
    }

    public companion object {
        public const val DEFAULT_PAGE_SIZE: Int = 20
        public const val MAX_PAGE_SIZE: Int = 20
        public const val DEFAULT_PLANNING_RULE_PAGE_SIZE: Int = 16
        public const val MAX_PLANNING_RULE_PAGE_SIZE: Int = 20
    }
}

@Serializable
public data class LocalPurchaseRequisitionPageV1(
    public val query: LocalPurchaseRequisitionQueryV1,
    public val items: List<LocalPurchaseRequisitionV1>,
    public val nextAfter: DomainId? = null,
    public val planningRules: List<LocalReorderPlanningRuleV1> = emptyList(),
    public val reorderSuggestions: List<LocalReorderProposalSuggestionV1> = emptyList(),
    public val nextPlanningRuleAfter: DomainId? = null,
    public val unavailableCode: String? = null,
)

public object LocalPurchaseRequisitionCodec {
    public val COMMAND: CommandKey = CommandKey("local.purchasing.requisition.write", 1)
    public val QUERY: ReadKey = ReadKey("local.purchasing.requisition.read", 1)
    public const val KIND: String = "local.purchasing.requisition"
    public const val SCHEMA: String = "local.purchasing.requisition/v1"
    public const val PLANNING_RULE_KIND: String = "local.purchasing.reorder-rule"
    public const val PLANNING_RULE_SCHEMA: String = "local.purchasing.reorder-rule/v1"
    public const val CLAIM_NAMESPACE: String = "local.purchasing.requisition.id"
    public const val REFUSED_CODE: String = "purchasing.requisition.refused"
    internal const val MAX_REQUEST_BYTES: Int = 16_384
    internal const val MAX_RECORD_BYTES: Int = 32_768
    internal const val MAX_OUTPUT_BYTES: Int = 65_536

    private val json = StoreJsonProfiles.StrictOmitNulls

    public fun command(operationId: OperationId, request: LocalPurchaseRequisitionRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))

    public fun encode(request: LocalPurchaseRequisitionRequestV1): StoredBytes =
        encodeValue(request, LocalPurchaseRequisitionRequestV1.serializer(), MAX_REQUEST_BYTES)

    public fun decode(body: StoredBytes): LocalPurchaseRequisitionRequestV1 =
        decodeValue(body, LocalPurchaseRequisitionRequestV1.serializer(), MAX_REQUEST_BYTES)

    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))

    public fun decodeResult(body: StoredBytes): LocalPurchaseRequisitionResultV1 =
        decodeValue(body, LocalPurchaseRequisitionResultV1.serializer(), MAX_RECORD_BYTES)

    public fun read(query: LocalPurchaseRequisitionQueryV1 = LocalPurchaseRequisitionQueryV1()): ReadRequest =
        ReadRequest(QUERY, encodeQuery(query))

    public fun encodeQuery(query: LocalPurchaseRequisitionQueryV1): StoredBytes =
        encodeValue(query, LocalPurchaseRequisitionQueryV1.serializer(), 1_024)

    public fun decodeQuery(body: StoredBytes): LocalPurchaseRequisitionQueryV1 =
        decodeValue(body, LocalPurchaseRequisitionQueryV1.serializer(), 1_024)

    public fun decodePage(body: StoredBytes): LocalPurchaseRequisitionPageV1 =
        decodeValue(body, LocalPurchaseRequisitionPageV1.serializer(), MAX_OUTPUT_BYTES)

    internal fun encodeResult(result: LocalPurchaseRequisitionResultV1): StoredBytes =
        encodeValue(result, LocalPurchaseRequisitionResultV1.serializer(), MAX_RECORD_BYTES)

    internal fun encodePage(page: LocalPurchaseRequisitionPageV1): StoredBytes =
        encodeValue(page, LocalPurchaseRequisitionPageV1.serializer(), MAX_OUTPUT_BYTES)

    internal fun encodedPageByteSize(page: LocalPurchaseRequisitionPageV1): Int =
        json.encodeToString(LocalPurchaseRequisitionPageV1.serializer(), page).encodeToByteArray(throwOnInvalidSequence = true).size

    internal fun encodeRecord(record: PurchaseRequisitionStoredRecordV1): StoredBytes =
        encodeValue(record, PurchaseRequisitionStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun decodeRecord(body: StoredBytes): PurchaseRequisitionStoredRecordV1 =
        decodeValue(body, PurchaseRequisitionStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun encodePlanningRuleRecord(record: ReorderPlanningRuleStoredRecordV1): StoredBytes =
        encodeValue(record, ReorderPlanningRuleStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun decodePlanningRuleRecord(body: StoredBytes): ReorderPlanningRuleStoredRecordV1 =
        decodeValue(body, ReorderPlanningRuleStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun key(id: DomainId): AggregateKey = AggregateKey(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = ClaimKey(CLAIM_NAMESPACE, id.value)
    internal fun planningRuleKey(id: DomainId): AggregateKey = AggregateKey(PLANNING_RULE_KIND, id)
    internal fun planningRuleIdClaim(id: DomainId): ClaimKey = ClaimKey(CLAIM_NAMESPACE, "rule/${id.value}")
    internal fun planningRuleTargetClaim(skuId: DomainId, warehouseId: DomainId): ClaimKey =
        ClaimKey(CLAIM_NAMESPACE, "rule-target/${skuId.value}/${warehouseId.value}")

    private fun <T> encodeValue(value: T, serializer: KSerializer<T>, maxBytes: Int): StoredBytes {
        val bytes = json.encodeToString(serializer, value).encodeToByteArray(throwOnInvalidSequence = true)
        require(bytes.size <= maxBytes) { "Purchase requisition payload exceeds $maxBytes bytes" }
        return StoredBytes(bytes)
    }

    private fun <T> decodeValue(body: StoredBytes, serializer: KSerializer<T>, maxBytes: Int): T {
        require(body.size in 1..maxBytes) { "Purchase requisition payload out of bounds" }
        val text = body.copyBytes().decodeToString(throwOnInvalidSequence = true)
        return json.decodeFromString(serializer, text)
    }
}

@Serializable
internal data class PurchaseRequisitionStoredRecordV1(
    val scope: BranchScope,
    val requisition: LocalPurchaseRequisitionV1,
    val submitOperationId: OperationId,
    val reviewOperationId: OperationId? = null,
)

@Serializable
internal data class ReorderPlanningRuleStoredRecordV1(
    val scope: BranchScope,
    val rule: LocalReorderPlanningRuleV1,
    val lastOperationId: OperationId,
)

internal data class PurchaseRequisitionRowV1(
    val row: StoredAggregate,
    val record: PurchaseRequisitionStoredRecordV1,
)

internal data class ReorderPlanningRuleRowV1(
    val row: StoredAggregate,
    val record: ReorderPlanningRuleStoredRecordV1,
)

internal data class PurchaseRequisitionSubmitSourcesV1(
    val existing: PurchaseRequisitionRowV1?,
    val skus: Map<DomainId, LocalPublishedSkuV1>,
    val warehouses: Map<DomainId, LocalWarehouseV1>,
    val preferredSupplier: LocalSupplierV1?,
    val planningRules: Map<DomainId, ReorderPlanningRuleRowV1>,
    val planningInputs: Map<DomainId, RulePlanningInputsV1> = emptyMap(),
)

internal data class ConfigurePlanningRuleSourcesV1(
    val existing: ReorderPlanningRuleRowV1?,
    val targetClaimOwner: DomainId?,
    val sku: LocalPublishedSkuV1?,
    val warehouse: LocalWarehouseV1?,
)

internal fun purchaseRequisitionRequirement(
    scope: BranchScope,
    request: LocalPurchaseRequisitionRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement = when (request) {
    is LocalPurchaseRequisitionRequestV1.Submit -> AuthorizationRequirement(
        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.REQUEST),
        scope,
        ActionBinding(request.requisitionId, Revision(0), semanticDigest, operationId, "purchasing.requisition.submit"),
        LimitUse.Monetary(Money(Currency.EGP, 0)),
    )
    is LocalPurchaseRequisitionRequestV1.Review -> AuthorizationRequirement(
        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.requisitionId, request.expectedRevision, semanticDigest, operationId, "purchasing.requisition.review"),
        LimitUse.Monetary(Money(Currency.EGP, 0)),
    )
    is LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule -> AuthorizationRequirement(
        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.PERFORM),
        scope,
        ActionBinding(
            request.requisitionId,
            request.expectedRevision ?: Revision(0),
            semanticDigest,
            operationId,
            "purchasing.requisition.planning_rule",
        ),
        LimitUse.Monetary(Money(Currency.EGP, 0)),
    )
}

internal fun purchaseRequisitionResources(
    request: LocalPurchaseRequisitionRequestV1,
    actorId: DomainId,
): Set<RecoveryResourceKey> = buildSet {
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId))
    add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.requisitionId))
    when (request) {
        is LocalPurchaseRequisitionRequestV1.Submit -> {
            request.preferredSupplierId?.let { add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, it)) }
            request.lines.forEach { line ->
                add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, line.skuId))
                add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, line.warehouseId))
                line.planningBasis?.let { basis ->
                    add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, basis.ruleId))
                }
            }
        }
        is LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule -> {
            add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, request.skuId))
            add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, request.warehouseId))
        }
        is LocalPurchaseRequisitionRequestV1.Review -> Unit
    }
}

private suspend fun readPurchaseRequisitionFrom(
    scope: BranchScope,
    id: DomainId,
    readAgg: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
): PurchaseRequisitionRowV1? {
    val row = readAgg(LocalPurchaseRequisitionCodec.key(id))
    val claim = readClaim(LocalPurchaseRequisitionCodec.idClaim(id))
    check((row == null) == (claim == null)) { "Purchase requisition row/claim mismatch" }
    if (row == null) return null
    check(row.schema == LocalPurchaseRequisitionCodec.SCHEMA && claim == id &&
        row.digest == sha256(row.payload.copyBytes())) { "Purchase requisition storage integrity mismatch" }
    val record = LocalPurchaseRequisitionCodec.decodeRecord(row.payload)
    check(record.scope == scope && record.requisition.requisitionId == id && record.requisition.revision == row.revision) {
        "Purchase requisition record metadata mismatch"
    }
    return PurchaseRequisitionRowV1(row, record)
}

private suspend fun readPlanningRuleFrom(
    scope: BranchScope,
    ruleId: DomainId,
    readAgg: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
): ReorderPlanningRuleRowV1? {
    val row = readAgg(LocalPurchaseRequisitionCodec.planningRuleKey(ruleId))
    val claim = readClaim(LocalPurchaseRequisitionCodec.planningRuleIdClaim(ruleId))
    check((row == null) == (claim == null)) { "Reorder planning rule row/claim mismatch" }
    if (row == null) return null
    check(row.schema == LocalPurchaseRequisitionCodec.PLANNING_RULE_SCHEMA && claim == ruleId &&
        row.digest == sha256(row.payload.copyBytes())) { "Reorder planning rule storage integrity mismatch" }
    val record = LocalPurchaseRequisitionCodec.decodePlanningRuleRecord(row.payload)
    check(record.scope == scope && record.rule.ruleId == ruleId && record.rule.revision == row.revision) {
        "Reorder planning rule record metadata mismatch"
    }
    val targetOwner = readClaim(LocalPurchaseRequisitionCodec.planningRuleTargetClaim(record.rule.skuId, record.rule.warehouseId))
    check(targetOwner == ruleId) { "Reorder planning rule target claim mismatch" }
    return ReorderPlanningRuleRowV1(row, record)
}

private suspend fun loadConfigurePlanningRuleSourcesFrom(
    scope: BranchScope,
    request: LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule,
    readAgg: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
): ConfigurePlanningRuleSourcesV1 {
    val existing = readPlanningRuleFrom(scope, request.requisitionId, readAgg, readClaim)
    val targetClaimOwner = readClaim(LocalPurchaseRequisitionCodec.planningRuleTargetClaim(request.skuId, request.warehouseId))
    val sku = readAgg(LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, request.skuId))?.let { row ->
        check(row.digest == sha256(row.payload.copyBytes())) { "SKU configuration digest mismatch" }
        val decoded = decodeRecord(scope, row)
        val value = (decoded.body as? ConfigurationBody.Sku)?.value?.definition ?: error("Invalid SKU configuration body")
        check(value.skuId == request.skuId)
        value
    }
    val warehouse = readAgg(LocalConfigurationProfile.key(LocalConfigurationProfile.WAREHOUSE, request.warehouseId))?.let { row ->
        check(row.digest == sha256(row.payload.copyBytes())) { "Warehouse configuration digest mismatch" }
        val decoded = decodeRecord(scope, row)
        val value = (decoded.body as? ConfigurationBody.Warehouse)?.value ?: error("Invalid warehouse configuration body")
        check(value.id == request.warehouseId)
        value
    }
    return ConfigurePlanningRuleSourcesV1(existing, targetClaimOwner, sku, warehouse)
}

private suspend fun loadSubmitSourcesFrom(
    scope: BranchScope,
    request: LocalPurchaseRequisitionRequestV1.Submit,
    readAgg: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
    loadPlanningInputs: suspend (List<LocalReorderPlanningRuleV1>) -> Map<DomainId, RulePlanningInputsV1>,
): PurchaseRequisitionSubmitSourcesV1 {
    val existing = readPurchaseRequisitionFrom(scope, request.requisitionId, readAgg, readClaim)
    val skus = mutableMapOf<DomainId, LocalPublishedSkuV1>()
    val warehouses = mutableMapOf<DomainId, LocalWarehouseV1>()
    val planningRules = mutableMapOf<DomainId, ReorderPlanningRuleRowV1>()
    for (line in request.lines) {
        if (line.skuId !in skus) {
            val row = readAgg(LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, line.skuId))
            if (row != null) {
                check(row.digest == sha256(row.payload.copyBytes())) { "SKU configuration digest mismatch" }
                val decoded = decodeRecord(scope, row)
                val sku = (decoded.body as? ConfigurationBody.Sku)?.value?.definition
                    ?: error("Invalid SKU configuration body")
                check(sku.skuId == line.skuId)
                skus[line.skuId] = sku
            }
        }
        if (line.warehouseId !in warehouses) {
            val row = readAgg(LocalConfigurationProfile.key(LocalConfigurationProfile.WAREHOUSE, line.warehouseId))
            if (row != null) {
                check(row.digest == sha256(row.payload.copyBytes())) { "Warehouse configuration digest mismatch" }
                val decoded = decodeRecord(scope, row)
                val warehouse = (decoded.body as? ConfigurationBody.Warehouse)?.value
                    ?: error("Invalid warehouse configuration body")
                check(warehouse.id == line.warehouseId)
                warehouses[line.warehouseId] = warehouse
            }
        }
        line.planningBasis?.let { basis ->
            if (basis.ruleId !in planningRules) {
                readPlanningRuleFrom(scope, basis.ruleId, readAgg, readClaim)?.let { planningRules[basis.ruleId] = it }
            }
        }
    }
    val supplier = request.preferredSupplierId?.let { supplierId ->
        val row = readAgg(LocalConfigurationProfile.key(LocalConfigurationProfile.SUPPLIER, supplierId))
        if (row == null) null else {
            check(row.digest == sha256(row.payload.copyBytes())) { "Supplier configuration digest mismatch" }
            val decoded = decodeRecord(scope, row)
            val value = (decoded.body as? ConfigurationBody.Supplier)?.value
                ?: error("Invalid supplier configuration body")
            check(value.id == supplierId)
            value
        }
    }
    val activeRulesForBasis = planningRules.values.map { it.record.rule }.filter { it.active }
    val planningInputs = if (activeRulesForBasis.isEmpty()) emptyMap() else loadPlanningInputs(activeRulesForBasis)
    return PurchaseRequisitionSubmitSourcesV1(existing, skus, warehouses, supplier, planningRules, planningInputs)
}

private fun evaluateConfigurePlanningRuleOutcome(
    scope: BranchScope,
    actorId: DomainId,
    operationId: OperationId,
    request: LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule,
    sources: ConfigurePlanningRuleSourcesV1,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalPurchaseRequisitionRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject(
            LocalPurchaseRequisitionCodec.REFUSED_CODE,
            LocalPurchaseRequisitionCodec.encodeResult(LocalPurchaseRequisitionResultV1.Refused(request.requisitionId, reason)),
        )
    val existing = sources.existing
    if (existing == null) {
        if (request.expectedRevision != null) return refuse(LocalPurchaseRequisitionRefusalV1.NOT_FOUND)
        if (sources.targetClaimOwner != null) return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_RULE_TARGET_CONFLICT)
    } else {
        if (request.expectedRevision == null || existing.row.revision != request.expectedRevision) {
            return refuse(LocalPurchaseRequisitionRefusalV1.STALE_REVISION)
        }
        if (existing.record.rule.skuId != request.skuId || existing.record.rule.warehouseId != request.warehouseId) {
            return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_RULE_TARGET_CONFLICT)
        }
    }
    val sku = sources.sku
    if (sku == null || !sku.active || !sku.canPurchase || sku.tracking == LocalTrackingV1.NONE) {
        return refuse(LocalPurchaseRequisitionRefusalV1.SKU_REQUIRED)
    }
    if (request.minQuantity.unitId != sku.baseUnitId || request.minQuantity.scale != sku.quantityScale) {
        return refuse(LocalPurchaseRequisitionRefusalV1.UNIT_MISMATCH)
    }
    if (sku.tracking == LocalTrackingV1.SERIAL) {
        val unitStep = pow10(sku.quantityScale)
        if (request.minQuantity.scaled % unitStep != 0L || request.maxQuantity.scaled % unitStep != 0L ||
            request.dailyProjectedDemand.scaled % unitStep != 0L
        ) return refuse(LocalPurchaseRequisitionRefusalV1.UNIT_MISMATCH)
    }
    val warehouse = sources.warehouse
    if (warehouse == null || !warehouse.active) {
        return refuse(LocalPurchaseRequisitionRefusalV1.WAREHOUSE_REQUIRED)
    }
    val nextRevision = existing?.row?.revision?.next() ?: Revision(1)
    val rule = LocalReorderPlanningRuleV1(
        ruleId = request.requisitionId,
        revision = nextRevision,
        skuId = request.skuId,
        warehouseId = request.warehouseId,
        minQuantity = request.minQuantity,
        maxQuantity = request.maxQuantity,
        leadTimeDays = request.leadTimeDays,
        dailyProjectedDemand = request.dailyProjectedDemand,
        active = request.active,
        updatedByActorId = actorId,
        updatedAt = recordedAt,
    )
    val record = ReorderPlanningRuleStoredRecordV1(scope, rule, operationId)
    val change = AggregateChange(
        LocalPurchaseRequisitionCodec.planningRuleKey(request.requisitionId),
        expectedRevision = existing?.row?.revision,
        schema = LocalPurchaseRequisitionCodec.PLANNING_RULE_SCHEMA,
        payload = LocalPurchaseRequisitionCodec.encodePlanningRuleRecord(record),
    )
    val claims = if (existing == null) listOf(
        ClaimChange.Acquire(LocalPurchaseRequisitionCodec.planningRuleIdClaim(request.requisitionId), request.requisitionId),
        ClaimChange.Acquire(LocalPurchaseRequisitionCodec.planningRuleTargetClaim(request.skuId, request.warehouseId), request.requisitionId),
    ) else emptyList()
    return ProposedOutcome.Apply(
        LocalPurchaseRequisitionCodec.encodeResult(LocalPurchaseRequisitionResultV1.PlanningRuleRecorded(rule)),
        listOf(change),
        claims,
    )
}

private fun evaluateSubmitOutcome(
    scope: BranchScope,
    actorId: DomainId,
    operationId: OperationId,
    request: LocalPurchaseRequisitionRequestV1.Submit,
    sources: PurchaseRequisitionSubmitSourcesV1,
    recordedAt: UtcInstant,
    allowPre540DuplicatePlanningTargets: Boolean = false,
    checkDuplicatePlanningTargetsBeforeRule: Boolean = false,
): ProposedOutcome {
    fun refuse(reason: LocalPurchaseRequisitionRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject(
            LocalPurchaseRequisitionCodec.REFUSED_CODE,
            LocalPurchaseRequisitionCodec.encodeResult(LocalPurchaseRequisitionResultV1.Refused(request.requisitionId, reason)),
        )
    if (sources.existing != null) return refuse(LocalPurchaseRequisitionRefusalV1.ALREADY_EXISTS)
    if (request.preferredSupplierId != null && sources.preferredSupplier?.active != true) {
        return refuse(LocalPurchaseRequisitionRefusalV1.SUPPLIER_REQUIRED)
    }
    val earlyTargetCounts = if (!allowPre540DuplicatePlanningTargets && checkDuplicatePlanningTargetsBeforeRule) {
        request.lines.groupingBy { it.skuId to it.warehouseId }.eachCount()
    } else emptyMap()
    val earlySeenBasisRuleIds = HashSet<DomainId>()
    for (line in request.lines) {
        val sku = sources.skus[line.skuId]
        if (sku == null || !sku.active || !sku.canPurchase || sku.tracking == LocalTrackingV1.NONE) {
            return refuse(LocalPurchaseRequisitionRefusalV1.SKU_REQUIRED)
        }
        val unitMatches = if (line.quantity.unitId == sku.baseUnitId) {
            line.quantity.scale == sku.quantityScale &&
                (sku.tracking != LocalTrackingV1.SERIAL || line.quantity.scaled % pow10(line.quantity.scale) == 0L)
        } else {
            val conversion = sku.conversions.singleOrNull {
                it.sourceUnitId == line.quantity.unitId && it.targetUnitId == sku.baseUnitId
            }
            val declaredSourceUnit = sku.unitDefinitions?.singleOrNull { it.id == line.quantity.unitId }
            val scaleAllowed = line.quantity.scale in 0..6 &&
                (declaredSourceUnit == null || line.quantity.scale <= declaredSourceUnit.maximumScale)
            if (conversion == null || !scaleAllowed) {
                false
            } else {
                val baseQty = try {
                    conversion.domain(sku.productId).convertExact(line.quantity, sku.quantityScale)
                } catch (_: ArithmeticException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
                baseQty != null &&
                    baseQty.unitId == sku.baseUnitId &&
                    baseQty.scale == sku.quantityScale &&
                    baseQty.scaled > 0L &&
                    (sku.tracking != LocalTrackingV1.SERIAL || baseQty.scaled % pow10(baseQty.scale) == 0L)
            }
        }
        if (!unitMatches) return refuse(LocalPurchaseRequisitionRefusalV1.UNIT_MISMATCH)
        val warehouse = sources.warehouses[line.warehouseId]
        if (warehouse == null || !warehouse.active) {
            return refuse(LocalPurchaseRequisitionRefusalV1.WAREHOUSE_REQUIRED)
        }
        line.planningBasis?.let { basis ->
            if (request.kind != LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL) {
                return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH)
            }
            if (!allowPre540DuplicatePlanningTargets && checkDuplicatePlanningTargetsBeforeRule) {
                if (!earlySeenBasisRuleIds.add(basis.ruleId) || (earlyTargetCounts[line.skuId to line.warehouseId] ?: 0) > 1) {
                    return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH)
                }
            }
            val rule = sources.planningRules[basis.ruleId]?.record?.rule
            if (rule == null || !rule.active || rule.skuId != line.skuId || rule.warehouseId != line.warehouseId) {
                return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_RULE_REQUIRED)
            }
            if (basis.minQuantity != rule.minQuantity || basis.maxQuantity != rule.maxQuantity ||
                basis.leadTimeDays != rule.leadTimeDays || basis.projectedDemandQuantity != rule.projectedDemand() ||
                basis.suggestedQuantity != line.quantity
            ) {
                return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH)
            }
            val inputs = sources.planningInputs[basis.ruleId]
                ?: return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH)
            val computed = try {
                computeReorderSuggestion(inputs, recordedAt)
            } catch (_: IllegalArgumentException) {
                return refuse(LocalPurchaseRequisitionRefusalV1.CAPACITY_UNAVAILABLE)
            }
            if (!computed.belowMinimum || computed.suggestedQuantity != line.quantity ||
                computed.toBasisSnapshot() != basis
            ) {
                return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH)
            }
        }
    }
    // Check duplicate planning targets AFTER per-line validation so refusal ordering stays byte-exact
    // with pre-#540 rejected records (e.g., an inactive rule still refuses with PLANNING_RULE_REQUIRED)
    // while strictly preventing multiplying one verified shortfall across duplicate lines.
    if (!allowPre540DuplicatePlanningTargets && !checkDuplicatePlanningTargetsBeforeRule) {
        val targetCounts = request.lines.groupingBy { it.skuId to it.warehouseId }.eachCount()
        val seenBasisRuleIds = HashSet<DomainId>()
        for (line in request.lines) {
            val basis = line.planningBasis ?: continue
            if (!seenBasisRuleIds.add(basis.ruleId) || (targetCounts[line.skuId to line.warehouseId] ?: 0) > 1) {
                return refuse(LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH)
            }
        }
    }
    val requisition = LocalPurchaseRequisitionV1(
        requisitionId = request.requisitionId,
        revision = Revision(1),
        kind = request.kind,
        needSummary = request.needSummary,
        requestedDate = request.requestedDate,
        requesterActorId = actorId,
        preferredSupplierId = request.preferredSupplierId,
        lines = request.lines,
        status = LocalPurchaseRequisitionStatusV1.PENDING_REVIEW,
        submittedAt = recordedAt,
    )
    val record = PurchaseRequisitionStoredRecordV1(
        scope = scope,
        requisition = requisition,
        submitOperationId = operationId,
    )
    val change = AggregateChange(
        LocalPurchaseRequisitionCodec.key(request.requisitionId),
        expectedRevision = null,
        schema = LocalPurchaseRequisitionCodec.SCHEMA,
        payload = LocalPurchaseRequisitionCodec.encodeRecord(record),
    )
    val claim = ClaimChange.Acquire(LocalPurchaseRequisitionCodec.idClaim(request.requisitionId), request.requisitionId)
    return ProposedOutcome.Apply(
        LocalPurchaseRequisitionCodec.encodeResult(LocalPurchaseRequisitionResultV1.Recorded(requisition)),
        listOf(change),
        listOf(claim),
    )
}

private fun evaluateReviewOutcome(
    scope: BranchScope,
    actorId: DomainId,
    operationId: OperationId,
    request: LocalPurchaseRequisitionRequestV1.Review,
    existing: PurchaseRequisitionRowV1?,
    recordedAt: UtcInstant,
    redactReplyPlanningBasis: Boolean = true,
): ProposedOutcome {
    fun refuse(reason: LocalPurchaseRequisitionRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject(
            LocalPurchaseRequisitionCodec.REFUSED_CODE,
            LocalPurchaseRequisitionCodec.encodeResult(LocalPurchaseRequisitionResultV1.Refused(request.requisitionId, reason)),
        )
    if (existing == null) return refuse(LocalPurchaseRequisitionRefusalV1.NOT_FOUND)
    if (existing.row.revision != request.expectedRevision) return refuse(LocalPurchaseRequisitionRefusalV1.STALE_REVISION)
    if (existing.record.requisition.status != LocalPurchaseRequisitionStatusV1.PENDING_REVIEW) {
        return refuse(LocalPurchaseRequisitionRefusalV1.ALREADY_REVIEWED)
    }
    val nextStatus = when (request.decision) {
        LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO -> LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO
        LocalPurchaseRequisitionReviewDecisionV1.REJECT -> LocalPurchaseRequisitionStatusV1.REJECTED
    }
    val updated = existing.record.requisition.copy(
        revision = existing.row.revision.next(),
        status = nextStatus,
        reviewedByActorId = actorId,
        reviewedAt = recordedAt,
        reviewNote = request.reviewNote,
    )
    val record = existing.record.copy(
        scope = scope,
        requisition = updated,
        reviewOperationId = operationId,
    )
    val change = AggregateChange(
        LocalPurchaseRequisitionCodec.key(request.requisitionId),
        expectedRevision = existing.row.revision,
        schema = LocalPurchaseRequisitionCodec.SCHEMA,
        payload = LocalPurchaseRequisitionCodec.encodeRecord(record),
    )
    // Persist the full requisition (including planningBasis for authorized inventory readers),
    // while redacting planningBasis from new Review command replies so purchasing reviewers lacking
    // INVENTORY_QUANTITY_READ never receive protected stock quantities.
    val replyRequisition = if (redactReplyPlanningBasis) updated.withoutPlanningBasis() else updated
    return ProposedOutcome.Apply(
        LocalPurchaseRequisitionCodec.encodeResult(LocalPurchaseRequisitionResultV1.Recorded(replyRequisition)),
        listOf(change),
        emptyList(),
    )
}

private fun pow10(scale: Int): Long {
    var result = 1L
    repeat(scale) { result *= 10L }
    return result
}

private fun checkedAddLong(a: Long, b: Long): Long {
    val sum = a + b
    require(((a xor sum) and (b xor sum)) >= 0L) { "Planning quantity overflow" }
    return sum
}

private fun checkedSubLong(a: Long, b: Long): Long {
    val diff = a - b
    require(((a xor b) and (a xor diff)) >= 0L) { "Planning quantity overflow" }
    return diff
}

private fun checkedMulLong(a: Long, b: Long): Long {
    require(!((a == Long.MIN_VALUE && b == -1L) || (b == Long.MIN_VALUE && a == -1L))) { "Planning quantity overflow" }
    val prod = a * b
    require(a == 0L || prod / a == b) { "Planning quantity overflow" }
    return prod
}

internal data class ExpectedReceiptSliceV1(
    val skuId: DomainId,
    val warehouseId: DomainId,
    val unitId: DomainId,
    val scale: Int,
    val remainingScaled: Long,
    val validFrom: UtcInstant? = null,
    val validUntil: UtcInstant? = null,
)

internal data class RulePlanningInputsV1(
    val rule: LocalReorderPlanningRuleV1,
    val positions: List<LocalStockPlanningPositionSnapshotV1>,
    val expectedReceipts: List<ExpectedReceiptSliceV1>,
)

private fun computeReorderSuggestion(
    input: RulePlanningInputsV1,
    evaluatedAt: UtcInstant,
): LocalReorderProposalSuggestionV1 {
    val rule = input.rule
    val unitId = rule.minQuantity.unitId
    val scale = rule.minQuantity.scale
    val evaluatedMillis = evaluatedAt.value.toEpochMilliseconds()
    var sellableScaled = 0L
    var reservedScaled = 0L
    var quarantinedScaled = 0L
    for (pos in input.positions) {
        reservedScaled = checkedAddLong(reservedScaled, pos.reserved.scaled)
        if (pos.custody == StockCustody.QUARANTINE) {
            quarantinedScaled = checkedAddLong(quarantinedScaled, pos.onHand.scaled)
        } else {
            sellableScaled = checkedAddLong(sellableScaled, pos.sellableAt(evaluatedMillis).scaled)
        }
    }
    var expectedScaled = 0L
    for (slice in input.expectedReceipts) {
        if (slice.unitId != unitId || slice.scale != scale) continue
        if (slice.validFrom != null && evaluatedAt < slice.validFrom) continue
        if (slice.validUntil != null && evaluatedAt >= slice.validUntil) continue
        expectedScaled = checkedAddLong(expectedScaled, slice.remainingScaled)
    }
    val projectedDemand = rule.projectedDemand()
    val planningPosition = checkedSubLong(checkedAddLong(sellableScaled, expectedScaled), projectedDemand.scaled)
    val belowMin = planningPosition < rule.minQuantity.scaled
    val suggestedScaled = if (belowMin) checkedSubLong(rule.maxQuantity.scaled, planningPosition) else 0L
    return LocalReorderProposalSuggestionV1(
        ruleId = rule.ruleId,
        ruleRevision = rule.revision,
        skuId = rule.skuId,
        warehouseId = rule.warehouseId,
        minQuantity = rule.minQuantity,
        maxQuantity = rule.maxQuantity,
        leadTimeDays = rule.leadTimeDays,
        dailyProjectedDemand = rule.dailyProjectedDemand,
        sellableQuantity = Quantity(unitId, sellableScaled, scale),
        reservedQuantity = Quantity(unitId, reservedScaled, scale),
        quarantinedQuantity = Quantity(unitId, quarantinedScaled, scale),
        expectedReceiptsQuantity = Quantity(unitId, expectedScaled, scale),
        projectedDemandQuantity = projectedDemand,
        belowMinimum = belowMin,
        suggestedQuantity = Quantity(unitId, suggestedScaled, scale),
    )
}

private const val REQUISITION_BATCH_SIZE: Int = 100

private class RequisitionBatchCache(private val delegate: CommandReadView) {
    private val aggregateCache = HashMap<AggregateKey, StoredAggregate?>()
    private val claimCache = HashMap<ClaimKey, DomainId?>()

    suspend fun aggregate(key: AggregateKey): StoredAggregate? {
        if (aggregateCache.containsKey(key)) return aggregateCache[key]
        val row = delegate.aggregate(key)
        aggregateCache[key] = row
        return row
    }

    suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> {
        if (ids.isEmpty()) return emptyMap()
        val uniqueIds = ids.distinct()
        val missing = uniqueIds.filter { !aggregateCache.containsKey(AggregateKey(kind, it)) }
        for (chunk in missing.chunked(REQUISITION_BATCH_SIZE)) {
            val fetched = delegate.aggregates(kind, chunk)
            for (id in chunk) aggregateCache[AggregateKey(kind, id)] = fetched[id]
        }
        val out = LinkedHashMap<DomainId, StoredAggregate>(uniqueIds.size)
        for (id in uniqueIds) aggregateCache[AggregateKey(kind, id)]?.let { out[id] = it }
        return out
    }

    suspend fun claim(key: ClaimKey): DomainId? {
        if (claimCache.containsKey(key)) return claimCache[key]
        val owner = delegate.claim(key)
        claimCache[key] = owner
        return owner
    }

    suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> {
        if (keys.isEmpty()) return emptyMap()
        val uniqueKeys = keys.distinct()
        val missing = uniqueKeys.filter { !claimCache.containsKey(ClaimKey(namespace, it)) }
        for (chunk in missing.chunked(REQUISITION_BATCH_SIZE)) {
            val fetched = delegate.claims(namespace, chunk)
            for (k in chunk) claimCache[ClaimKey(namespace, k)] = fetched[k]
        }
        val out = LinkedHashMap<String, DomainId>(uniqueKeys.size)
        for (k in uniqueKeys) claimCache[ClaimKey(namespace, k)]?.let { out[k] = it }
        return out
    }

    fun clear() {
        aggregateCache.clear()
        claimCache.clear()
    }
}

private class RequisitionPlainBatchReadView(
    private val delegate: CommandReadView,
    val cache: RequisitionBatchCache = RequisitionBatchCache(delegate),
) : CommandReadView by delegate {
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = cache.aggregate(key)
    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = cache.aggregates(kind, ids)
    override suspend fun claim(key: ClaimKey): DomainId? = cache.claim(key)
    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = cache.claims(namespace, keys)
}

private class RequisitionStockRelationalBatchReadView(
    private val delegate: StockRelationalReadView,
    val cache: RequisitionBatchCache = RequisitionBatchCache(delegate),
) : StockRelationalReadView, CommandReadView by delegate {
    override suspend fun stockRelationalAccess(): StockRelationalAccess = delegate.stockRelationalAccess()
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = cache.aggregate(key)
    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = cache.aggregates(kind, ids)
    override suspend fun claim(key: ClaimKey): DomainId? = cache.claim(key)
    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = cache.claims(namespace, keys)
}

private fun requisitionBatchReadView(delegate: CommandReadView): Pair<CommandReadView, RequisitionBatchCache> =
    if (delegate is StockRelationalReadView) {
        val wrapped = RequisitionStockRelationalBatchReadView(delegate)
        wrapped to wrapped.cache
    } else {
        val wrapped = RequisitionPlainBatchReadView(delegate)
        wrapped to wrapped.cache
    }

private suspend fun loadRulePlanningInputsFromView(
    scope: BranchScope,
    view: CommandReadView,
    stock: LocalStockRepository,
    activeRules: List<LocalReorderPlanningRuleV1>,
): Map<DomainId, RulePlanningInputsV1> {
    if (activeRules.isEmpty()) return emptyMap()
    val activeTargets = activeRules.mapTo(HashSet()) { it.skuId to it.warehouseId }
    val slicesByTarget = HashMap<Pair<DomainId, DomainId>, MutableList<ExpectedReceiptSliceV1>>()
    val seenAllocations = HashSet<DomainId>()
    val (batchView, batchCache) = requisitionBatchReadView(view)
    // Keep one PurchasingReader across all PO pages so live hydration bounds (rows/producers/bytes)
    // match loadRulePlanningInputsFromHistory identically and never commit unreopenable requisitions.
    val purchasingReader = PurchasingReader(batchView)
    var poCursor: DomainId? = null
    while (true) {
        val poPage = batchView.aggregateKeys(LocalPurchasingProfile.ORDER, poCursor, 50)
        if (poPage.keys.isEmpty()) break
        batchCache.clear()
        val poIds = poPage.keys.map { it.id }
        batchCache.aggregates(LocalPurchasingProfile.ORDER, poIds)
        batchCache.claims(LocalPurchasingProfile.DOCUMENT_CLAIM, poIds.map { purchasingClaim(LocalPurchasingProfile.ORDER, it).key })
        val pageRawOrders = ArrayList<Pair<DomainId, PurchaseOrderV1>>(poIds.size)
        val pageAllowances = ArrayList<DomainId>()
        for (aggKey in poPage.keys) {
            val rawRow = batchView.aggregate(aggKey) ?: continue
            check(rawRow.payload.size <= 65_536 && rawRow.digest == sha256(rawRow.payload.copyBytes())) {
                "Purchase order digest mismatch"
            }
            check(rawRow.schema == LocalPurchasingProfile.schema(LocalPurchasingProfile.ORDER)) {
                "Purchase order schema mismatch"
            }
            val rawOrder = (decodePurchasingRecord(rawRow.payload).body as? PurchasingBody.Order)?.value ?: continue
            var hasActiveTarget = false
            for (line in rawOrder.lines) {
                seenAllocations += line.allocationId
                if ((line.goods.skuId to line.warehouseId) in activeTargets) {
                    hasActiveTarget = true
                    pageAllowances += line.allocationId
                }
            }
            if (hasActiveTarget) {
                pageRawOrders += aggKey.id to rawOrder
            }
        }
        if (pageAllowances.isNotEmpty()) {
            batchCache.aggregates(LocalStockStoreProfile.ALLOWANCE, pageAllowances)
            batchCache.claims(LocalStockStoreProfile.ALLOWANCE_CLAIM, pageAllowances.map { LocalStockStoreProfile.allowanceClaim(it).key })
        }
        for ((orderId, rawOrder) in pageRawOrders) {
            // Skip closed / fully-received POs before hydrating full producers in PurchasingReader.
            val pendingLines = ArrayList<Pair<PurchaseOrderLineV1, Long>>()
            for (line in rawOrder.lines) {
                val target = line.goods.skuId to line.warehouseId
                if (target !in activeTargets) continue
                val orderedBase = line.goods.baseQuantity()
                val allowance = stock.purchaseAllowanceFacts(batchView, line.allocationId)
                val committed = allowance?.committedQuantity?.scaled ?: 0L
                if (allowance != null) {
                    check(allowance.committedQuantity.unitId == orderedBase.unitId &&
                        allowance.committedQuantity.scale == orderedBase.scale)
                }
                val remaining = orderedBase.scaled - committed
                if (remaining > 0L) {
                    pendingLines += line to remaining
                }
            }
            if (pendingLines.isEmpty()) continue
            val orderRecord = purchasingReader.order(orderId) ?: continue
            val order = (orderRecord.value.body as PurchasingBody.Order).value
            for ((line, remaining) in pendingLines) {
                val orderedBase = line.goods.baseQuantity()
                slicesByTarget.getOrPut(line.goods.skuId to line.warehouseId) { mutableListOf() } += ExpectedReceiptSliceV1(
                    skuId = line.goods.skuId,
                    warehouseId = line.warehouseId,
                    unitId = orderedBase.unitId,
                    scale = orderedBase.scale,
                    remainingScaled = remaining,
                    validFrom = order.validFrom,
                    validUntil = order.validUntil,
                )
            }
        }
        poCursor = poPage.nextAfter ?: break
    }
    var basisCursor: DomainId? = null
    while (true) {
        val basisPage = batchView.aggregateKeys(LocalConfigurationProfile.BASIS, basisCursor, 50)
        if (basisPage.keys.isEmpty()) break
        batchCache.clear()
        val basisIds = basisPage.keys.map { it.id }
        batchCache.aggregates(LocalConfigurationProfile.BASIS, basisIds)
        val pageApprovals = ArrayList<LocalReceivingApprovalV1>(basisIds.size)
        val pageAllowances = ArrayList<DomainId>()
        for (aggKey in basisPage.keys) {
            val row = batchView.aggregate(aggKey) ?: continue
            check(row.digest == sha256(row.payload.copyBytes())) { "Basis configuration digest mismatch" }
            val approval = (decodeRecord(scope, row).body as? ConfigurationBody.Basis)?.value ?: continue
            if (approval.kind != LocalBasisKindV1.LOCAL_PURCHASE) continue
            pageApprovals += approval
            for (line in approval.lines) {
                if (line.allocationId !in seenAllocations && (line.skuId to line.warehouseId) in activeTargets) {
                    pageAllowances += line.allocationId
                }
            }
        }
        if (pageAllowances.isNotEmpty()) {
            batchCache.aggregates(LocalStockStoreProfile.ALLOWANCE, pageAllowances)
            batchCache.claims(LocalStockStoreProfile.ALLOWANCE_CLAIM, pageAllowances.map { LocalStockStoreProfile.allowanceClaim(it).key })
        }
        for (approval in pageApprovals) {
            for (line in approval.lines) {
                if (line.allocationId in seenAllocations) continue
                val target = line.skuId to line.warehouseId
                if (target !in activeTargets) continue
                val approvedBase = line.maximumBaseQuantity
                val allowance = stock.purchaseAllowanceFacts(batchView, line.allocationId)
                val committed = allowance?.committedQuantity?.scaled ?: 0L
                if (allowance != null) {
                    check(allowance.committedQuantity.unitId == approvedBase.unitId &&
                        allowance.committedQuantity.scale == approvedBase.scale)
                }
                val remaining = approvedBase.scaled - committed
                if (remaining > 0L) {
                    slicesByTarget.getOrPut(target) { mutableListOf() } += ExpectedReceiptSliceV1(
                        skuId = line.skuId,
                        warehouseId = line.warehouseId,
                        unitId = approvedBase.unitId,
                        scale = approvedBase.scale,
                        remainingScaled = remaining,
                        validFrom = approval.validFrom,
                        validUntil = approval.validUntil,
                    )
                }
            }
        }
        basisCursor = basisPage.nextAfter ?: break
    }
    batchCache.clear()
    val out = LinkedHashMap<DomainId, RulePlanningInputsV1>(activeRules.size)
    for (rule in activeRules) {
        val positions = stock.planningPositions(
            view, rule.skuId, rule.warehouseId, rule.minQuantity.unitId, rule.minQuantity.scale,
        )
        out[rule.ruleId] = RulePlanningInputsV1(
            rule = rule,
            positions = positions,
            expectedReceipts = slicesByTarget[rule.skuId to rule.warehouseId].orEmpty(),
        )
    }
    return out
}

private suspend fun loadRulePlanningInputsFromHistory(
    scope: BranchScope,
    command: RuntimeHistoricalCommand,
    stock: LocalStockRepository,
    activeRules: List<LocalReorderPlanningRuleV1>,
): Map<DomainId, RulePlanningInputsV1> {
    if (activeRules.isEmpty()) return emptyMap()
    val activeTargets = activeRules.mapTo(HashSet()) { it.skuId to it.warehouseId }
    val slicesByTarget = HashMap<Pair<DomainId, DomainId>, MutableList<ExpectedReceiptSliceV1>>()
    val seenAllocations = HashSet<DomainId>()
    val orderRows = mutableListOf<StoredAggregate>()
    command.forEachSourcedAggregate(LocalPurchasingProfile.ORDER) { row -> orderRows += row }
    val purchasingReader = PurchasingReader(command)
    for (rawRow in orderRows) {
        check(rawRow.payload.size <= 65_536 && rawRow.digest == sha256(rawRow.payload.copyBytes())) {
            "Purchase order digest mismatch"
        }
        check(rawRow.schema == LocalPurchasingProfile.schema(LocalPurchasingProfile.ORDER)) {
            "Purchase order schema mismatch"
        }
        val rawOrder = (decodePurchasingRecord(rawRow.payload).body as? PurchasingBody.Order)?.value ?: continue
        val pendingLines = ArrayList<Pair<PurchaseOrderLineV1, Long>>()
        for (line in rawOrder.lines) {
            seenAllocations += line.allocationId
            val target = line.goods.skuId to line.warehouseId
            if (target !in activeTargets) continue
            val orderedBase = line.goods.baseQuantity()
            val allowance = stock.purchaseAllowanceFacts(command, line.allocationId)
            val committed = allowance?.committedQuantity?.scaled ?: 0L
            if (allowance != null) {
                check(allowance.committedQuantity.unitId == orderedBase.unitId &&
                    allowance.committedQuantity.scale == orderedBase.scale)
            }
            val remaining = orderedBase.scaled - committed
            if (remaining > 0L) {
                pendingLines += line to remaining
            }
        }
        if (pendingLines.isEmpty()) continue
        val orderRecord = purchasingReader.order(rawRow.key.id) ?: continue
        val order = (orderRecord.value.body as PurchasingBody.Order).value
        for ((line, remaining) in pendingLines) {
            val orderedBase = line.goods.baseQuantity()
            slicesByTarget.getOrPut(line.goods.skuId to line.warehouseId) { mutableListOf() } += ExpectedReceiptSliceV1(
                skuId = line.goods.skuId,
                warehouseId = line.warehouseId,
                unitId = orderedBase.unitId,
                scale = orderedBase.scale,
                remainingScaled = remaining,
                validFrom = order.validFrom,
                validUntil = order.validUntil,
            )
        }
    }
    val basisRows = mutableListOf<LocalReceivingApprovalV1>()
    command.forEachSourcedAggregate(LocalConfigurationProfile.BASIS) { row ->
        check(row.digest == sha256(row.payload.copyBytes())) { "Basis configuration digest mismatch" }
        val approval = (decodeRecord(scope, row).body as? ConfigurationBody.Basis)?.value ?: return@forEachSourcedAggregate
        if (approval.kind == LocalBasisKindV1.LOCAL_PURCHASE) basisRows += approval
    }
    for (approval in basisRows) {
        for (line in approval.lines) {
            if (line.allocationId in seenAllocations) continue
            val target = line.skuId to line.warehouseId
            if (target !in activeTargets) continue
            val approvedBase = line.maximumBaseQuantity
            val allowance = stock.purchaseAllowanceFacts(command, line.allocationId)
            val committed = allowance?.committedQuantity?.scaled ?: 0L
            if (allowance != null) {
                check(allowance.committedQuantity.unitId == approvedBase.unitId &&
                    allowance.committedQuantity.scale == approvedBase.scale)
            }
            val remaining = approvedBase.scaled - committed
            if (remaining > 0L) {
                slicesByTarget.getOrPut(target) { mutableListOf() } += ExpectedReceiptSliceV1(
                    skuId = line.skuId,
                    warehouseId = line.warehouseId,
                    unitId = approvedBase.unitId,
                    scale = approvedBase.scale,
                    remainingScaled = remaining,
                    validFrom = approval.validFrom,
                    validUntil = approval.validUntil,
                )
            }
        }
    }
    val out = LinkedHashMap<DomainId, RulePlanningInputsV1>(activeRules.size)
    for (rule in activeRules) {
        val sku = command.aggregateSource(LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, rule.skuId))?.row?.let { row ->
            check(row.digest == sha256(row.payload.copyBytes())) { "SKU configuration digest mismatch" }
            (decodeRecord(scope, row).body as? ConfigurationBody.Sku)?.value?.definition
        }
        val positions = stock.planningPositions(
            command,
            rule.skuId,
            rule.warehouseId,
            rule.minQuantity.unitId,
            rule.minQuantity.scale,
            lotTracked = sku?.tracking == LocalTrackingV1.LOT,
            requiresExpiry = sku?.requiresExpiry == true,
        )
        out[rule.ruleId] = RulePlanningInputsV1(
            rule = rule,
            positions = positions,
            expectedReceipts = slicesByTarget[rule.skuId to rule.warehouseId].orEmpty(),
        )
    }
    return out
}

public class LocalPurchaseRequisitionServices(
    configuration: LocalConfigurationRepository,
    stock: LocalStockRepository,
) {
    public val commands: List<MasterCommandHandler> = listOf(LocalPurchaseRequisitionCommandHandler(configuration, stock))
    public val reads: List<MasterReadHandler> = listOf(LocalPurchaseRequisitionReadHandler(stock))
    public val history: RuntimeHistoryBusinessProducer = LocalPurchaseRequisitionHistoryProducer(configuration, stock)
}

private fun purchaseRequisitionPlanningQuantityRequirement(
    scope: BranchScope,
    base: AuthorizationRequirement,
): AuthorizationRequirement = AuthorizationRequirement(
    Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
    scope,
    checkNotNull(base.binding).copy(reasonCode = "purchasing.requisition.planning_quantity_disclosure"),
)

internal data class PurchaseRequisitionLegacyWriteMode(
    val pre540UnredactedReviewReply: Boolean = false,
    val pre540AllowDuplicatePlanningTargets: Boolean = false,
    val v540EarlyDuplicatePlanningTargetCheck: Boolean = false,
)

public class LocalPurchaseRequisitionCommandHandler internal constructor(
    private val configuration: LocalConfigurationRepository,
    private val stock: LocalStockRepository,
    private val legacyWriteModeProvider: () -> PurchaseRequisitionLegacyWriteMode,
) : MasterCommandHandler,
    LocalMasterRpcRetainedOriginalAccessProvider,
    MasterRetainedResultDisclosureProvider {
    internal constructor(
        configuration: LocalConfigurationRepository,
        stock: LocalStockRepository,
        legacyWriteMode: PurchaseRequisitionLegacyWriteMode,
    ) : this(configuration, stock, { legacyWriteMode })

    public constructor(
        configuration: LocalConfigurationRepository,
        stock: LocalStockRepository,
    ) : this(configuration, stock, { PurchaseRequisitionLegacyWriteMode() })

    override public val key: CommandKey = LocalPurchaseRequisitionCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(
        LocalPurchaseRequisitionCodec.KIND,
        LocalPurchaseRequisitionCodec.PLANNING_RULE_KIND,
    )
    override public val claimNamespaces: Set<String> = setOf(LocalPurchaseRequisitionCodec.CLAIM_NAMESPACE)

    override public fun normalize(input: StoredBytes): StoredBytes = LocalPurchaseRequisitionCodec.normalize(input)

    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    private fun disclosesPlanningBasis(request: LocalPurchaseRequisitionRequestV1): Boolean =
        request is LocalPurchaseRequisitionRequestV1.Submit && request.lines.any { it.planningBasis != null }

    private fun retainedResultDisclosesPlanningBasis(
        request: LocalPurchaseRequisitionRequestV1,
        retainedResult: StoredBytes,
    ): Boolean {
        if (disclosesPlanningBasis(request)) return true
        val decoded = runCatching { LocalPurchaseRequisitionCodec.decodeResult(retainedResult) }.getOrNull() ?: return true
        return decoded is LocalPurchaseRequisitionResultV1.Recorded &&
            decoded.requisition.lines.any { it.planningBasis != null }
    }

    override public fun retainedResultDisclosureRequirements(
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalPurchaseRequisitionCodec.decode(normalized)
        // Without the stored result bytes, treat Review conservatively because pre-#540 Review replies
        // retained the full planningBasis. Callers with stored result bytes use the 3-argument overload.
        if (!disclosesPlanningBasis(request) && request !is LocalPurchaseRequisitionRequestV1.Review) return emptyList()
        val base = purchaseRequisitionRequirement(context.scope, request, context.operationId, context.semanticDigest)
        return listOf(purchaseRequisitionPlanningQuantityRequirement(context.scope, base))
    }

    override public fun retainedResultDisclosureRequirements(
        normalized: StoredBytes,
        retainedResult: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalPurchaseRequisitionCodec.decode(normalized)
        if (!retainedResultDisclosesPlanningBasis(request, retainedResult)) return emptyList()
        val base = purchaseRequisitionRequirement(context.scope, request, context.operationId, context.semanticDigest)
        return listOf(purchaseRequisitionPlanningQuantityRequirement(context.scope, base))
    }

    override public suspend fun rpcRetainedOriginalRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
        original: RetainedOriginalV2,
        view: CommandReadView,
        context: CommandContext,
    ): List<AuthorizationRequirement>? {
        if (!supportsRpcWorkflow(profile, normalized) || context.key != key ||
            semanticDigest(context.scope, context.originalActorId, key, normalized) != context.semanticDigest
        ) return null
        val retainedResult = when (original) {
            is RetainedOriginalV2.Legacy -> original.evidence.result
            is RetainedOriginalV2.Streamed -> original.evidence.result
        }
        val request = LocalPurchaseRequisitionCodec.decode(normalized)
        val base = purchaseRequisitionRequirement(context.scope, request, context.operationId, context.semanticDigest)
        return if (retainedResultDisclosesPlanningBasis(request, retainedResult)) {
            listOf(base, purchaseRequisitionPlanningQuantityRequirement(context.scope, base))
        } else {
            listOf(base)
        }
    }

    override public suspend fun prepare(
        normalized: StoredBytes,
        view: CommandReadView,
        context: CommandContext,
    ): PreparedMutation {
        check(context.scope == view.scope && context.key == key && normalize(normalized) == normalized &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalPurchaseRequisitionCodec.decode(normalized)
        val req = purchaseRequisitionRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val extraReqs = if (disclosesPlanningBasis(request)) {
            listOf(purchaseRequisitionPlanningQuantityRequirement(context.scope, req))
        } else {
            emptyList()
        }
        val resources = purchaseRequisitionResources(request, context.originalActorId)
        var capacityUnavailable = false
        val submitSources = if (request is LocalPurchaseRequisitionRequestV1.Submit) {
            try {
                loadSubmitSourcesFrom(
                    context.scope,
                    request,
                    { view.aggregate(it) },
                    { view.claim(it) },
                    { rules -> loadRulePlanningInputsFromView(context.scope, view, stock, rules) },
                )
            } catch (_: PurchasingHydrationCapacityUnavailable) {
                capacityUnavailable = true
                null
            } catch (_: LocalStockHydrationCapacityUnavailable) {
                capacityUnavailable = true
                null
            }
        } else null
        val reviewExisting = if (request is LocalPurchaseRequisitionRequestV1.Review) {
            readPurchaseRequisitionFrom(context.scope, request.requisitionId, { view.aggregate(it) }, { view.claim(it) })
        } else null
        val ruleSources = if (request is LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule) {
            loadConfigurePlanningRuleSourcesFrom(context.scope, request, { view.aggregate(it) }, { view.claim(it) })
        } else null
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val additionalRequirements: List<AuthorizationRequirement> = extraReqs
            override val allowsActionApproval: Boolean = false
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(
                RecoveryResourceKind.PURCHASE_CUSTODY,
                RecoveryResourceKind.AUTHORIZATION,
            )

            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                if (capacityUnavailable) {
                    return ProposedOutcome.Reject(
                        LocalPurchaseRequisitionCodec.REFUSED_CODE,
                        LocalPurchaseRequisitionCodec.encodeResult(
                            LocalPurchaseRequisitionResultV1.Refused(
                                request.requisitionId,
                                LocalPurchaseRequisitionRefusalV1.CAPACITY_UNAVAILABLE,
                            ),
                        ),
                    )
                }
                val legacyWriteMode = legacyWriteModeProvider()
                return when (request) {
                    is LocalPurchaseRequisitionRequestV1.Submit -> evaluateSubmitOutcome(
                        context.scope, context.originalActorId, context.operationId, request, checkNotNull(submitSources), recordedAt,
                        allowPre540DuplicatePlanningTargets = legacyWriteMode.pre540AllowDuplicatePlanningTargets,
                        checkDuplicatePlanningTargetsBeforeRule = legacyWriteMode.v540EarlyDuplicatePlanningTargetCheck,
                    )
                    is LocalPurchaseRequisitionRequestV1.Review -> evaluateReviewOutcome(
                        context.scope, context.originalActorId, context.operationId, request, reviewExisting, recordedAt,
                        redactReplyPlanningBasis = !legacyWriteMode.pre540UnredactedReviewReply,
                    )
                    is LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule -> evaluateConfigurePlanningRuleOutcome(
                        context.scope, context.originalActorId, context.operationId, request, checkNotNull(ruleSources), recordedAt,
                    )
                }
            }
        }
    }
}

public class LocalPurchaseRequisitionReadHandler(
    private val stock: LocalStockRepository,
) : MasterReadHandler {
    override public val key: ReadKey = LocalPurchaseRequisitionCodec.QUERY

    override public fun normalize(input: StoredBytes): StoredBytes =
        LocalPurchaseRequisitionCodec.encodeQuery(LocalPurchaseRequisitionCodec.decodeQuery(input))

    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    override public suspend fun prepare(
        normalized: StoredBytes,
        view: CommandReadView,
        context: ReadContext,
    ): PreparedRead {
        check(context.scope == view.scope && context.key == key &&
            queryDigest(context.scope, context.actorId, key, normalized) == context.semanticDigest)
        val query = LocalPurchaseRequisitionCodec.decodeQuery(normalized)
        val targetId = query.requisitionId ?: query.planningRuleId ?: context.scope.branchId
        val req = AuthorizationRequirement(
            Permission(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM),
            context.scope,
            ActionBinding(targetId, Revision(0), context.semanticDigest, null, "purchasing.requisition.read"),
        )
        val stockReq = if (query.includePlanningSuggestions) AuthorizationRequirement(
            Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
            context.scope,
            ActionBinding(targetId, Revision(0), context.semanticDigest, null, "purchasing.requisition.planning.read"),
        ) else null
        val requiredAuths = listOfNotNull(req, stockReq)

        val rawPlanningRules = mutableListOf<LocalReorderPlanningRuleV1>()
        var rawNextPlanningRuleAfter: DomainId? = null
        val ruleInputsById = LinkedHashMap<DomainId, RulePlanningInputsV1>()
        var unavailableCode: String? = null
        if (query.includePlanningSuggestions && query.includePlanningRules && query.requisitionId == null) {
            if (query.planningRuleId != null) {
                readPlanningRuleFrom(context.scope, query.planningRuleId, { view.aggregate(it) }, { view.claim(it) })?.let {
                    rawPlanningRules += it.record.rule
                }
            } else {
                val rulePage = view.aggregateKeys(
                    LocalPurchaseRequisitionCodec.PLANNING_RULE_KIND,
                    query.planningRuleAfter,
                    query.planningRuleLimit,
                )
                for (aggKey in rulePage.keys) {
                    val loaded = readPlanningRuleFrom(context.scope, aggKey.id, { view.aggregate(it) }, { view.claim(it) })
                        ?: error("Reorder planning rule vanished during read")
                    rawPlanningRules += loaded.record.rule
                }
                rawNextPlanningRuleAfter = rulePage.nextAfter
            }
            val activeRules = rawPlanningRules.filter { it.active }
            if (activeRules.isNotEmpty()) {
                try {
                    ruleInputsById.putAll(loadRulePlanningInputsFromView(context.scope, view, stock, activeRules))
                } catch (_: PurchasingHydrationCapacityUnavailable) {
                    unavailableCode = "purchasing.capacity_unavailable"
                } catch (_: LocalStockHydrationCapacityUnavailable) {
                    unavailableCode = "purchasing.capacity_unavailable"
                }
            }
        }

        val rawItems = mutableListOf<LocalPurchaseRequisitionV1>()
        var rawNextAfter: DomainId? = null
        if (query.requisitionId != null) {
            val found = readPurchaseRequisitionFrom(context.scope, query.requisitionId, { view.aggregate(it) }, { view.claim(it) })
            found?.record?.requisition?.let { raw ->
                rawItems += if (query.includePlanningSuggestions) raw else raw.withoutPlanningBasis()
            }
        } else if (query.includeRequisitions) {
            var cursor = query.after
            var scanned = 0
            while (rawItems.size < query.limit && scanned < 500) {
                val batchLimit = if (query.statusFilter == null) query.limit - rawItems.size else 32
                val keyPage = view.aggregateKeys(LocalPurchaseRequisitionCodec.KIND, cursor, batchLimit)
                if (keyPage.keys.isEmpty()) {
                    rawNextAfter = null
                    break
                }
                var hitLimit = false
                for (index in keyPage.keys.indices) {
                    val aggKey = keyPage.keys[index]
                    scanned++
                    val loaded = readPurchaseRequisitionFrom(context.scope, aggKey.id, { view.aggregate(it) }, { view.claim(it) })
                        ?: error("Purchase requisition aggregate vanished during read")
                    val rawReq = loaded.record.requisition
                    val reqItem = if (query.includePlanningSuggestions) rawReq else rawReq.withoutPlanningBasis()
                    if (query.statusFilter == null || reqItem.status == query.statusFilter) {
                        rawItems += reqItem
                        if (rawItems.size == query.limit) {
                            val hasMoreInBatch = index + 1 < keyPage.keys.size
                            rawNextAfter = if (hasMoreInBatch || keyPage.nextAfter != null) aggKey.id else null
                            hitLimit = true
                            break
                        }
                    }
                    if (scanned >= 500) {
                        val hasMoreInBatch = index + 1 < keyPage.keys.size
                        rawNextAfter = if (hasMoreInBatch || keyPage.nextAfter != null) aggKey.id else null
                        hitLimit = true
                        break
                    }
                }
                if (hitLimit) break
                cursor = keyPage.nextAfter
                rawNextAfter = cursor
                if (cursor == null) break
            }
        }
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = requiredAuths
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == requiredAuths.size &&
                    authorizations.zip(requiredAuths).all { (auth, expected) ->
                        auth.principalKind == PrincipalKind.LOCAL_EMPLOYEE && auth.isBoundTo(expected, context.actorId)
                    })
                val computedByRuleId = LinkedHashMap<DomainId, LocalReorderProposalSuggestionV1>(ruleInputsById.size)
                var readUnavailableCode = unavailableCode
                for ((ruleId, input) in ruleInputsById) {
                    try {
                        computedByRuleId[ruleId] = computeReorderSuggestion(input, observedAt)
                    } catch (_: IllegalArgumentException) {
                        readUnavailableCode = "purchasing.capacity_unavailable"
                    }
                }
                // Bound the COMPLETE encoded page (including items, planningRules, and reorderSuggestions)
                // within MAX_OUTPUT_BYTES, advancing nextAfter and nextPlanningRuleAfter deterministically.
                val reserveForRules = if (rawPlanningRules.isNotEmpty()) LocalPurchaseRequisitionCodec.MAX_OUTPUT_BYTES / 2 else 0
                val itemsBudget = LocalPurchaseRequisitionCodec.MAX_OUTPUT_BYTES - reserveForRules
                val finalItems = mutableListOf<LocalPurchaseRequisitionV1>()
                var finalNextAfter: DomainId? = rawNextAfter
                for (index in rawItems.indices) {
                    val item = rawItems[index]
                    val candidateItems = finalItems + item
                    val candidateNext = if (index + 1 < rawItems.size) item.requisitionId else rawNextAfter
                    val candidateSize = LocalPurchaseRequisitionCodec.encodedPageByteSize(
                        LocalPurchaseRequisitionPageV1(query, candidateItems, candidateNext, emptyList(), emptyList(), rawNextPlanningRuleAfter),
                    )
                    if (finalItems.isNotEmpty() && candidateSize > itemsBudget) {
                        finalNextAfter = finalItems.last().requisitionId
                        break
                    }
                    finalItems += item
                }
                val finalRules = mutableListOf<LocalReorderPlanningRuleV1>()
                val finalSuggestions = mutableListOf<LocalReorderProposalSuggestionV1>()
                var finalNextRuleAfter: DomainId? = rawNextPlanningRuleAfter
                for (index in rawPlanningRules.indices) {
                    val rule = rawPlanningRules[index]
                    val suggestion = computedByRuleId[rule.ruleId]
                    val candidateRules = finalRules + rule
                    val candidateSuggestions = if (suggestion != null) finalSuggestions + suggestion else finalSuggestions
                    val candidateNextRule = if (index + 1 < rawPlanningRules.size) rule.ruleId else rawNextPlanningRuleAfter
                    val candidateSize = LocalPurchaseRequisitionCodec.encodedPageByteSize(
                        LocalPurchaseRequisitionPageV1(query, finalItems, finalNextAfter, candidateRules, candidateSuggestions, candidateNextRule),
                    )
                    if (finalRules.isNotEmpty() && candidateSize > LocalPurchaseRequisitionCodec.MAX_OUTPUT_BYTES) {
                        finalNextRuleAfter = finalRules.last().ruleId
                        break
                    }
                    finalRules += rule
                    if (suggestion != null) finalSuggestions += suggestion
                }
                return LocalPurchaseRequisitionCodec.encodePage(
                    LocalPurchaseRequisitionPageV1(query, finalItems, finalNextAfter, finalRules, finalSuggestions, finalNextRuleAfter, readUnavailableCode),
                )
            }
        }
    }
}

public class LocalPurchaseRequisitionHistoryProducer(
    private val configuration: LocalConfigurationRepository,
    private val stock: LocalStockRepository,
) : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalPurchaseRequisitionCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalPurchaseRequisitionCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null
        ) return false
        val request = LocalPurchaseRequisitionCodec.decode(command.normalized)
        check(LocalPurchaseRequisitionCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        command.requireRequirement(purchaseRequisitionRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = when (request) {
            is LocalPurchaseRequisitionRequestV1.Submit -> {
                val sources = try {
                    loadSubmitSourcesFrom(
                        command.scope,
                        request,
                        { command.aggregateSource(it)?.row },
                        { command.claim(it) },
                        { rules -> loadRulePlanningInputsFromHistory(command.scope, command, stock, rules) },
                    )
                } catch (_: PurchasingHydrationCapacityUnavailable) {
                    null
                } catch (_: LocalStockHydrationCapacityUnavailable) {
                    null
                }
                if (sources == null) {
                    ProposedOutcome.Reject(
                        LocalPurchaseRequisitionCodec.REFUSED_CODE,
                        LocalPurchaseRequisitionCodec.encodeResult(
                            LocalPurchaseRequisitionResultV1.Refused(
                                request.requisitionId,
                                LocalPurchaseRequisitionRefusalV1.CAPACITY_UNAVAILABLE,
                            ),
                        ),
                    )
                } else {
                    val strict = evaluateSubmitOutcome(command.scope, command.actorId, command.operationId, request, sources, command.recordedAt)
                    fun matchesRetained(candidate: ProposedOutcome): Boolean = when (candidate) {
                        is ProposedOutcome.Apply -> retained.committed && candidate.result == retained.result
                        is ProposedOutcome.Reject -> !retained.committed && candidate.code == retained.code && candidate.result == retained.result
                    }
                    if (matchesRetained(strict)) {
                        strict
                    } else {
                        val hasLegacyMalformedPosition = sources.planningInputs.values.any { input ->
                            input.positions.any { it.legacyMalformedReplacement }
                        }
                        val preEligibilitySources = if (hasLegacyMalformedPosition) {
                            sources.copy(
                                planningInputs = sources.planningInputs.mapValues { (_, input) ->
                                    input.copy(positions = input.positions.map { it.copy(legacyMalformedReplacement = false) })
                                },
                            )
                        } else null
                        val fallbacks = buildList {
                            if (preEligibilitySources != null) {
                                add(evaluateSubmitOutcome(command.scope, command.actorId, command.operationId, request, preEligibilitySources, command.recordedAt))
                            }
                            if (retained.committed) {
                                // Genuine pre-#540 committed Submit could contain duplicate planning targets while still
                                // matching every rule, stock quantity, expected receipt, and basis snapshot.
                                add(
                                    evaluateSubmitOutcome(
                                        command.scope, command.actorId, command.operationId, request, sources, command.recordedAt,
                                        allowPre540DuplicatePlanningTargets = true,
                                    ),
                                )
                                if (preEligibilitySources != null) {
                                    add(
                                        evaluateSubmitOutcome(
                                            command.scope, command.actorId, command.operationId, request, preEligibilitySources, command.recordedAt,
                                            allowPre540DuplicatePlanningTargets = true,
                                        ),
                                    )
                                }
                            } else {
                                // Genuine #540-#543 refused Submit checked duplicate planning targets before the per-line
                                // planning-rule check, recording PLANNING_BASIS_MISMATCH where pre-#540 and #544+ record
                                // PLANNING_RULE_REQUIRED (or another per-line refusal).
                                add(
                                    evaluateSubmitOutcome(
                                        command.scope, command.actorId, command.operationId, request, sources, command.recordedAt,
                                        checkDuplicatePlanningTargetsBeforeRule = true,
                                    ),
                                )
                                if (preEligibilitySources != null) {
                                    add(
                                        evaluateSubmitOutcome(
                                            command.scope, command.actorId, command.operationId, request, preEligibilitySources, command.recordedAt,
                                            checkDuplicatePlanningTargetsBeforeRule = true,
                                        ),
                                    )
                                }
                            }
                        }
                        fallbacks.firstOrNull(::matchesRetained) ?: strict
                    }
                }
            }
            is LocalPurchaseRequisitionRequestV1.Review -> {
                val existing = readPurchaseRequisitionFrom(
                    command.scope, request.requisitionId, { command.aggregateSource(it)?.row }, { command.claim(it) },
                )
                val redacted = evaluateReviewOutcome(
                    command.scope, command.actorId, command.operationId, request, existing, command.recordedAt,
                    redactReplyPlanningBasis = true,
                )
                if (retained.committed && redacted is ProposedOutcome.Apply && redacted.result != retained.result) {
                    // Genuine pre-#540 Review stored the full planningBasis in its retained reply while
                    // writing the exact same requisition aggregate.
                    val legacy = evaluateReviewOutcome(
                        command.scope, command.actorId, command.operationId, request, existing, command.recordedAt,
                        redactReplyPlanningBasis = false,
                    )
                    if (legacy is ProposedOutcome.Apply && legacy.result == retained.result) legacy else redacted
                } else {
                    redacted
                }
            }
            is LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule -> {
                val sources = loadConfigurePlanningRuleSourcesFrom(
                    command.scope, request, { command.aggregateSource(it)?.row }, { command.claim(it) },
                )
                evaluateConfigurePlanningRuleOutcome(command.scope, command.actorId, command.operationId, request, sources, command.recordedAt)
            }
        }
        val resources = purchaseRequisitionResources(request, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requirePurchaseRequisitionRejection(outcome, resources)
                true
            }
        }
    }
}
